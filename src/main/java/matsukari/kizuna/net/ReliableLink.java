package matsukari.kizuna.net;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import javax.crypto.Cipher;

/**
 * Encrypted, ordered and reliable messages over the unreliable packets of an {@link IceAgent}: selective
 * acknowledgements, time based loss detection, paced sending and a congestion window that forgives stray losses.
 */
final class ReliableLink {
    /** Keeps every packet under 1280 bytes, headers included, so nothing on the way has to fragment it. */
    static final int MAX_MESSAGE = 1120;
    private static final int WINDOW = 4096, MAX_SACKS = 12, QUEUE = 1024;
    private static final int DATA = 1, FIN = 2;
    private static final long TIMEOUT_MS = 25_000;

    private static final class Segment {
        final int seq;
        final byte[] data;
        long sentAt = -1;
        int sends;
        boolean lost;

        Segment(int seq, byte[] data) {
            this.seq = seq;
            this.data = data;
        }
    }

    private final Object lock = new Object();
    private final IceAgent agent;
    private final byte[] sendKey, receiveKey;
    private final Consumer<byte[]> consumer;
    private final Runnable onClose;
    private final long epoch = System.nanoTime();

    // sending
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private final TreeMap<Integer, Segment> flight = new TreeMap<>();
    private int nextSeq, inFlight, peerWindow = 64;
    private long counter, rackTime = -1, recoveryEnd = -1;
    private double cwnd = 32, ssthresh = WINDOW, tokens = 16;
    private double srtt = 200, rttVar = 100, minRtt = 10_000;
    private int roundSent, roundLost;
    private long lastRefill;
    private int backoff;

    // receiving
    private final TreeMap<Integer, byte[]> reorder = new TreeMap<>();
    private final ArrayDeque<byte[]> inbox = new ArrayDeque<>();
    private int expected, ackPending;
    private long highestCounter = -1, lastHeard, lastSent, lastPeerTime = -1, lastPeerTimeAt;
    private volatile boolean closed;

    ReliableLink(IceAgent agent, byte[] sendKey, byte[] receiveKey, Consumer<byte[]> consumer, Runnable onClose) {
        this.agent = agent;
        this.sendKey = sendKey;
        this.receiveKey = receiveKey;
        this.consumer = consumer;
        this.onClose = onClose;
        lastHeard = lastRefill = lastSent = now();
        agent.onData(this::receive);
        Threads.daemon("Kizuna link sender", this::sendLoop).start();
        Threads.daemon("Kizuna link delivery", this::deliverLoop).start();
    }

    private long now() {
        return (System.nanoTime() - epoch) / 1_000_000L;
    }

    int ping() {
        synchronized (lock) {
            return (int) srtt;
        }
    }

    boolean isClosed() { return closed; }

    /** Queues one message; blocks while the network can not keep up. */
    void send(byte[] message) {
        if (message.length > MAX_MESSAGE) throw new IllegalArgumentException("message too long");
        synchronized (lock) {
            while (queue.size() >= QUEUE && !closed) {
                try {
                    lock.wait(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            if (closed) return;
            queue.add(message);
            lock.notifyAll();
        }
    }

    void close() {
        synchronized (lock) {
            if (closed) return;
            for (int i = 0; i < 3; i++) transmit(null, FIN);
        }
        shutdown();
    }

    private void shutdown() {
        synchronized (lock) {
            if (closed) return;
            closed = true;
            lock.notifyAll();
        }
        onClose.run();
    }

    private void sendLoop() {
        while (!closed) {
            boolean dead;
            synchronized (lock) {
                long now = now();
                dead = now - lastHeard > TIMEOUT_MS;
                if (!dead) {
                    detectLoss(now);
                    double rate = Math.max(cwnd / Math.max(srtt, 1) * (cwnd < ssthresh ? 2 : 1.25), 0.5);
                    tokens = Math.min(tokens + (now - lastRefill) * rate, Math.max(16, rate * 10));
                    lastRefill = now;
                    fill(now);
                    if (ackPending > 0 || now - lastSent > 1000) transmit(null, 0);
                    try {
                        boolean busy = !flight.isEmpty() || !queue.isEmpty();
                        lock.wait(busy ? 2 : 50);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
            if (dead) {
                Threads.LOG.info("The other side of the connection stopped answering");
                shutdown();
            }
        }
    }

    private void detectLoss(long now) {
        if (flight.isEmpty()) return;
        long reorderTime = (long) Math.max(srtt / 4, 4);
        long rto = (long) Math.min((srtt + Math.max(4 * rttVar, 60)) * (1 << Math.min(backoff, 5)), 4000);
        boolean timeout = false, loss = false;
        for (Segment s : flight.values()) {
            if (s.sentAt < 0 || s.lost) continue;
            if (s.sentAt + reorderTime < rackTime) {
                s.lost = true;
                loss = true;
                roundLost++;
                inFlight--;
            } else if (now - s.sentAt > rto) {
                s.lost = true;
                timeout = true;
                roundLost++;
                inFlight--;
            }
        }
        if (now > recoveryEnd) {
            // once per round trip. A few stray losses with a normal ping are bad Wi-Fi, not congestion
            boolean congested = roundLost > 2 && (roundLost > roundSent * 0.06 || srtt > minRtt * 1.5 + 20);
            if (congested || timeout && backoff > 0) {
                ssthresh = Math.max(cwnd * 0.75, 8);
                cwnd = timeout && !loss ? Math.max(cwnd / 2, 8) : ssthresh;
            }
            recoveryEnd = now + (long) srtt;
            roundSent = roundLost = 0;
        }
        if (timeout) backoff++;
    }

    private void fill(long now) {
        for (Segment s : flight.values()) {
            if (tokens < 1 || inFlight >= cwnd) return;
            if (s.lost) transmit(s, DATA);
        }
        while (!queue.isEmpty() && tokens >= 1 && inFlight < cwnd && flight.size() < Math.min(peerWindow, WINDOW)) {
            Segment s = new Segment(nextSeq++, queue.poll());
            flight.put(s.seq, s);
            transmit(s, DATA);
            if (queue.size() == QUEUE / 2) lock.notifyAll();
        }
    }

    private void transmit(Segment s, int flags) {
        long now = now();
        int[][] sacks = new int[MAX_SACKS][];
        int n = 0;
        for (int seq : reorder.keySet()) {
            if (n > 0 && sacks[n - 1][1] == seq) {
                sacks[n - 1][1]++;
            } else {
                if (n == MAX_SACKS) break;
                sacks[n++] = new int[] {seq, seq + 1};
            }
        }
        // plenty of ranges only fit when there is no data in the packet
        if (s != null) n = Math.min(n, 3);
        ByteBuffer b = ByteBuffer.allocate(20 + n * 8 + (s == null ? 0 : 4 + s.data.length));
        b.put((byte) flags).putInt(expected).putShort((short) Math.max(0, WINDOW - reorder.size() - inbox.size()));
        b.putInt((int) now).putInt(lastPeerTime < 0 ? -1 : (int) lastPeerTime);
        b.putShort((short) Math.min(now - lastPeerTimeAt, 60000)).put((byte) n);
        b.putShort((short) 0);
        for (int i = 0; i < n; i++) b.putInt(sacks[i][0]).putInt(sacks[i][1]);
        if (s != null) {
            b.putInt(s.seq).put(s.data);
            s.sentAt = now;
            s.sends++;
            s.lost = false;
            inFlight++;
            roundSent++;
            tokens--;
        }
        ackPending = 0;
        lastSent = now;
        long c = counter++;
        try {
            byte[] body = Crypto.gcm(Cipher.ENCRYPT_MODE, sendKey, nonce(c), null, b.array(), 0, b.position());
            agent.send(ByteBuffer.allocate(9 + body.length).put((byte) 0x80).putLong(c).put(body).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] nonce(long c) {
        return ByteBuffer.allocate(12).putInt(0).putLong(c).array();
    }

    private void receive(byte[] raw, int length) {
        if (length < 9 + 16 + 20 || raw[0] != (byte) 0x80 || closed) return;
        long c = ByteBuffer.wrap(raw, 1, 8).getLong();
        byte[] plain;
        try {
            plain = Crypto.gcm(Cipher.DECRYPT_MODE, receiveKey, nonce(c), null, raw, 9, length - 9);
        } catch (GeneralSecurityException e) {
            return; // not from our friend
        }
        ByteBuffer b = ByteBuffer.wrap(plain);
        int flags = b.get(), ack = b.getInt(), window = b.getShort() & 0xFFFF;
        long peerTime = b.getInt() & 0xFFFFFFFFL, echo = b.getInt() & 0xFFFFFFFFL;
        int held = b.getShort() & 0xFFFF, n = b.get();
        b.getShort();
        boolean fin = false;
        synchronized (lock) {
            long now = now();
            boolean newest = c > highestCounter;
            if (newest) {
                highestCounter = c;
                lastHeard = now;
                peerWindow = window;
                if ((flags & DATA) != 0) {
                    lastPeerTime = peerTime;
                    lastPeerTimeAt = now;
                }
                fin = (flags & FIN) != 0;
            }
            int acked = 0;
            while (!flight.isEmpty() && flight.firstKey() < ack) acked += acknowledge(flight.pollFirstEntry().getValue());
            for (int i = 0; i < n; i++) {
                int from = b.getInt(), to = b.getInt();
                Map<Integer, Segment> range = from < to ? flight.subMap(from, to) : new TreeMap<>();
                for (Segment s : range.values()) acked += acknowledge(s);
                range.clear();
            }
            if (acked > 0) {
                backoff = 0;
                if (newest && echo != 0xFFFFFFFFL) {
                    double rtt = now - echo - held;
                    if (rtt >= 0 && rtt < 10_000) {
                        rttVar += (Math.abs(rtt - srtt) - rttVar) / 4;
                        srtt += (rtt - srtt) / 8;
                        minRtt = Math.min(minRtt + 0.01, rtt);
                    }
                }
                // grows only when the window is what holds us back
                if (inFlight + acked >= cwnd * 0.7) cwnd = Math.min(WINDOW, cwnd < ssthresh ? cwnd + acked : cwnd + (srtt < minRtt * 1.25 + 10 ? Math.max(2, cwnd / 12) : 1) * acked / cwnd);
                lock.notifyAll();
            }
            if ((flags & DATA) != 0) {
                int seq = b.getInt();
                boolean ordered = seq == expected;
                if (seq >= expected && seq < expected + WINDOW) {
                    byte[] data = new byte[b.remaining()];
                    b.get(data);
                    reorder.put(seq, data);
                    while (!reorder.isEmpty() && reorder.firstKey() == expected) {
                        inbox.add(reorder.pollFirstEntry().getValue());
                        expected++;
                    }
                    lock.notifyAll();
                }
                if (++ackPending >= 2 || !ordered || !reorder.isEmpty()) transmit(null, 0);
            }
        }
        if (fin) shutdown();
    }

    private int acknowledge(Segment s) {
        if (!s.lost) inFlight--;
        if (s.sends == 1 || s.sentAt + srtt / 2 < now()) rackTime = Math.max(rackTime, s.sentAt);
        return 1;
    }

    private void deliverLoop() {
        while (true) {
            byte[] m;
            synchronized (lock) {
                while (inbox.isEmpty()) {
                    if (closed) return;
                    try {
                        lock.wait(200);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                m = inbox.poll();
                if (inbox.size() == WINDOW / 2) transmit(null, 0); // tells the sender that there is room again
            }
            try {
                consumer.accept(m);
            } catch (RuntimeException e) {
                Threads.LOG.warn("Bad tunnel message", e);
            }
        }
    }

    @Override
    public String toString() {
        synchronized (lock) {
            return String.format("rtt=%.0f cwnd=%.0f ssthresh=%.0f inFlight=%d queue=%d", srtt, cwnd, ssthresh, inFlight, queue.size());
        }
    }

    static byte[][] splitKeys(byte[] material) {
        return new byte[][] {Arrays.copyOfRange(material, 0, 16), Arrays.copyOfRange(material, 16, 32)};
    }
}
