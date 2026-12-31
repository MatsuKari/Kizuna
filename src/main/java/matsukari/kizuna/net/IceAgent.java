package matsukari.kizuna.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * One ICE session (RFC 8445) with a single component over a single UDP socket: gathers host, server reflexive and
 * relayed (TURN) candidates, checks every pair, and settles on the best one that works.
 */
public final class IceAgent {
    public enum State { NEW, CHECKING, CONNECTED, FAILED, CLOSED }

    /** A candidate, written as {@code type,priority,address,port}. */
    public static final class Candidate {
        public final String type;
        public final long priority;
        public final InetSocketAddress address;

        Candidate(String type, long priority, InetSocketAddress address) {
            this.type = type;
            this.priority = priority;
            this.address = address;
        }

        @Override
        public String toString() {
            String ip = address.getAddress().getHostAddress();
            int scope = ip.indexOf('%');
            return type + "," + priority + "," + (scope < 0 ? ip : ip.substring(0, scope)) + "," + address.getPort();
        }

        static Candidate parse(String s) throws IOException {
            String[] p = s.split(",");
            // literal addresses only: a friend must not make us look names up
            if (p.length != 4 || !p[2].matches("[0-9a-fA-F:.]+") || !p[2].matches(".*[:.].*")) throw new IOException("bad candidate");
            InetAddress ip = InetAddress.getByName(p[2]);
            int port = Integer.parseInt(p[3]);
            if (port <= 0 || port > 65535 || ip.isLoopbackAddress() && !LOOPBACK || ip.isMulticastAddress() || ip.isAnyLocalAddress()) throw new IOException("bad candidate");
            return new Candidate(p[0], Long.parseLong(p[1]), new InetSocketAddress(ip, port));
        }
    }

    /** Tests on a single machine need loopback candidates. */
    static final boolean LOOPBACK = Boolean.getBoolean("kizuna.loopback");
    private static final long MS = 1_000_000L;

    /** Local side of a pair: straight from the socket, or through the TURN relay. */
    private static final class Pair {
        final boolean relayed;
        final InetSocketAddress remote;
        final long priority;
        long nextCheck;
        int checks;
        boolean valid, nominated, nominating;

        Pair(boolean relayed, InetSocketAddress remote, long priority) {
            this.relayed = relayed;
            this.remote = remote;
            this.priority = priority;
        }
    }

    public final boolean controlling;
    public final String ufrag = hex(4), password = hex(12);
    private final long tieBreaker = Crypto.RANDOM.nextLong();
    private final DatagramSocket socket;
    private final Turn turn;
    private final Map<String, Candidate> local = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, InetSocketAddress> stunTx = new ConcurrentHashMap<>();
    private final Set<Integer> mappedPorts = ConcurrentHashMap.newKeySet();
    private final Map<String, Pair> checkTx = new ConcurrentHashMap<>();
    private final List<Pair> pairs = new ArrayList<>();
    private volatile String remoteUfrag, remotePassword;
    private volatile Pair selected;
    private volatile State state = State.NEW;
    private volatile String remoteTypes = "";
    private volatile int stunAnswers;
    private volatile BiConsumer<byte[], Integer> receiver = (b, n) -> {};
    private long started;

    public IceAgent(boolean controlling, String turnUrl, String turnUser, String turnPassword) throws IOException {
        this.controlling = controlling;
        socket = new DatagramSocket(new InetSocketAddress(0));
        try {
            socket.setReceiveBufferSize(1 << 20);
            socket.setSendBufferSize(1 << 20);
            socket.setTrafficClass(0x10);
        } catch (SocketException ignored) {
        }
        turn = turnUrl == null || turnUrl.trim().isEmpty() ? null : new Turn(turnUrl.trim(), turnUser, turnPassword, this::raw);
        Threads.daemon("Kizuna ICE receiver", this::receive).start();
    }

    private static String hex(int n) {
        StringBuilder s = new StringBuilder();
        for (byte b : Crypto.random(n)) s.append(String.format("%02x", b));
        return s.toString();
    }

    private static String key(byte[] tx) {
        return new String(tx, StandardCharsets.ISO_8859_1);
    }

    private static long priority(int typePref, InetAddress ip, int index) {
        return ((long) typePref << 24) + ((long) ((ip instanceof Inet6Address ? 40000 : 30000) - index) << 8) + 255;
    }

    public State state() { return state; }

    public void onData(BiConsumer<byte[], Integer> r) { receiver = r; }

    /** Blocks for up to {@code millis}, less when every server answers. */
    public List<String> gather(Collection<String> stunServers, long millis) {
        addHostCandidates();
        long end = System.nanoTime() + millis * MS;
        List<InetSocketAddress> servers = new ArrayList<>();
        Thread dns = Threads.daemon("Kizuna STUN lookup", () -> {
            for (String s : stunServers) {
                try {
                    int c = s.lastIndexOf(':');
                    for (InetAddress a : InetAddress.getAllByName(c < 0 ? s : s.substring(0, c))) {
                        synchronized (servers) {
                            servers.add(new InetSocketAddress(a, c < 0 ? 3478 : Integer.parseInt(s.substring(c + 1))));
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    Threads.LOG.debug("STUN server {} not found", s);
                }
            }
        });
        dns.start();
        if (turn != null) turn.start();
        Set<InetSocketAddress> answered = ConcurrentHashMap.newKeySet();
        stunAnswered = answered;
        long next = 0, firstAnswer = 0;
        while (System.nanoTime() < end && state == State.NEW) {
            if (System.nanoTime() >= next) {
                next = System.nanoTime() + 400 * MS;
                List<InetSocketAddress> copy;
                synchronized (servers) {
                    copy = new ArrayList<>(servers);
                }
                for (InetSocketAddress s : copy) {
                    if (answered.contains(s)) continue;
                    Stun m = new Stun(Stun.BINDING, Crypto.random(12));
                    stunTx.put(key(m.tx), s);
                    raw(m.encode(null), s);
                }
                if (turn != null) turn.tick();
            }
            Threads.sleep(20);
            synchronized (servers) {
                boolean v4 = false;
                int got = 0;
                for (InetSocketAddress s : answered) {
                    got++;
                    v4 |= s.getAddress() instanceof Inet4Address;
                }
                // two IPv4 answers already tell which kind of NAT this is
                if (!dns.isAlive() && (got >= servers.size() || v4 && got >= 3) && (turn == null || turn.settled())) break;
                // someone answered: the slow ones get a little longer, no more
                if (v4 && firstAnswer == 0) firstAnswer = System.nanoTime();
                if (v4 && System.nanoTime() - firstAnswer > 600 * MS && (turn == null || turn.settled())) break;
            }
        }
        if (turn != null && turn.relayed() != null) add("relay", 0, turn.relayed(), 0);
        List<String> out = new ArrayList<>();
        synchronized (local) {
            for (Candidate c : local.values()) out.add(c.toString());
        }
        return out;
    }

    private volatile Set<InetSocketAddress> stunAnswered = Collections.emptySet();

    private void add(String type, int pref, InetSocketAddress a, int index) {
        String k = a.getAddress().getHostAddress() + "/" + a.getPort();
        synchronized (local) {
            if (!local.containsKey(k) && local.size() < 24) local.put(k, new Candidate(type, priority(pref, a.getAddress(), index), a));
        }
    }

    private void addHostCandidates() {
        int i = 0;
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback() && !LOOPBACK) continue;
                for (InetAddress a : Collections.list(nif.getInetAddresses())) {
                    if (a.isLinkLocalAddress() || a.isMulticastAddress()) continue;
                    add("host", 126, new InetSocketAddress(a, socket.getLocalPort()), i++);
                }
            }
        } catch (SocketException e) {
            Threads.LOG.warn("Could not list the network interfaces", e);
        }
    }

    /** Starts the connectivity checks. */
    public void connect(String ufrag, String password, List<String> candidates) {
        remotePassword = password;
        remoteUfrag = ufrag;
        Set<String> types = new HashSet<>();
        synchronized (pairs) {
            int n = 0;
            for (String s : candidates) {
                if (n++ >= 32) break;
                try {
                    Candidate c = Candidate.parse(s);
                    types.add(c.type);
                    addPairs(c.address, c.priority);
                } catch (IOException | RuntimeException e) {
                    Threads.LOG.debug("Ignoring candidate {}", s);
                }
            }
        }
        remoteTypes = types.toString();
        started = System.nanoTime();
        state = State.CHECKING;
        Threads.daemon("Kizuna ICE checks", this::checks).start();
    }

    private Pair addPairs(InetSocketAddress remote, long remotePriority) {
        Pair direct = null;
        for (int r = 0; r < (turn != null && turn.relayed() != null ? 2 : 1); r++) {
            boolean relayed = r == 1, known = false;
            for (Pair p : pairs) {
                if (p.relayed == relayed && p.remote.equals(remote)) {
                    known = true;
                    if (!relayed) direct = p;
                }
            }
            // a relay on the internet can not reach a home network
            if (relayed && remote.getAddress().isSiteLocalAddress()) continue;
            if (known || relayed && remote.getAddress() instanceof Inet6Address != turn.relayed().getAddress() instanceof Inet6Address) continue;
            long mine = priority(relayed ? 0 : 126, remote.getAddress(), 0);
            long g = controlling ? mine : remotePriority, d = controlling ? remotePriority : mine;
            Pair p = new Pair(relayed, remote, (Math.min(g, d) << 32) + 2 * Math.max(g, d) + (g > d ? 1 : 0));
            pairs.add(p);
            if (!relayed) direct = p;
            if (relayed) turn.permit(remote);
        }
        pairs.sort((a, b) -> Long.compare(b.priority, a.priority));
        return direct;
    }

    private void checks() {
        long firstValid = 0;
        while (state == State.CHECKING || state == State.CONNECTED) {
            long now = System.nanoTime();
            if (turn != null) turn.tick();
            if (state == State.CONNECTED) {
                check(selected, false); // keeps the NAT mapping alive
                Threads.sleep(5000);
                continue;
            }
            if (now - started > 20_000 * MS) {
                state = State.FAILED;
                return;
            }
            Pair next = null, best = null;
            synchronized (pairs) {
                for (Pair p : pairs) {
                    if (p.valid && best == null) best = p;
                    if (!p.valid && p.nextCheck <= now && next == null) next = p;
                }
            }
            if (best != null && controlling) {
                if (firstValid == 0) firstValid = now;
                boolean top;
                synchronized (pairs) {
                    top = pairs.get(0) == best;
                }
                // give better pairs a moment before settling
                if ((top || now - firstValid > (best.relayed ? 1500 : 400) * MS) && best.nextCheck <= now) {
                    best.nominating = true;
                    best.nextCheck = now + 200 * MS;
                    check(best, true);
                }
            }
            if (next != null) {
                next.nextCheck = now + Math.min(1600, 200L << Math.min(next.checks++, 3)) * MS;
                check(next, false);
            }
            Threads.sleep(20);
        }
    }

    private void check(Pair p, boolean nominate) {
        Stun m = new Stun(Stun.BINDING, Crypto.random(12));
        m.add(Stun.USERNAME, (remoteUfrag + ":" + ufrag).getBytes(StandardCharsets.UTF_8));
        m.addInt(Stun.PRIORITY, (int) priority(110, p.remote.getAddress(), 0));
        m.add(controlling ? Stun.CONTROLLING : Stun.CONTROLLED, ByteBuffer.allocate(8).putLong(tieBreaker).array());
        if (nominate) m.add(Stun.USE_CANDIDATE);
        if (checkTx.size() > 4000) checkTx.clear();
        checkTx.put(key(m.tx), p);
        send(m.encode(remotePassword.getBytes(StandardCharsets.UTF_8)), p.relayed, p.remote);
    }

    private void send(byte[] data, boolean relayed, InetSocketAddress to) {
        if (relayed) turn.send(data, to);
        else raw(data, to);
    }

    private void raw(byte[] data, InetSocketAddress to) {
        try {
            socket.send(new DatagramPacket(data, data.length, to));
        } catch (IOException | IllegalArgumentException e) {
            // unreachable networks are expected while checking
        }
    }

    /** Sends one packet of application data; its first byte must be 0x80 or above. */
    public void send(byte[] data) {
        Pair p = selected;
        if (p != null) send(data, p.relayed, p.remote);
    }

    private void receive() {
        byte[] buf = new byte[2048];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        while (state != State.CLOSED) {
            try {
                packet.setLength(buf.length);
                socket.receive(packet);
                handle(buf, packet.getLength(), (InetSocketAddress) packet.getSocketAddress(), false);
            } catch (IOException e) {
                if (socket.isClosed()) return;
                Threads.sleep(1);
            } catch (RuntimeException e) {
                Threads.LOG.debug("Bad packet", e);
            }
        }
    }

    private void handle(byte[] b, int n, InetSocketAddress from, boolean relayed) {
        if (n == 0) return;
        if (!Stun.looksLike(b, n)) {
            Pair p = selected;
            // the payload is authenticated later, so any known path will do
            if ((b[0] & 0x80) != 0 && (p != null || state == State.CHECKING)) receiver.accept(b, n);
            return;
        }
        Stun m = Stun.decode(b, n);
        if (m == null) return;
        if (!relayed && turn != null && turn.server() != null && from.equals(turn.server())) {
            if (m.type == Stun.DATA_IND) {
                byte[] d = m.get(Stun.DATA);
                InetSocketAddress peer = m.getAddress(Stun.XOR_PEER);
                if (d != null && peer != null) handle(d, d.length, peer, true);
                return;
            }
            if (turn.handle(m)) return;
        }
        if (m.method() != Stun.BINDING) return;
        if (m.kind() == Stun.SUCCESS) {
            InetSocketAddress server = stunTx.remove(key(m.tx));
            if (server != null) {
                InetSocketAddress a = m.getAddress(Stun.XOR_MAPPED);
                if (a == null) a = m.getAddress(Stun.MAPPED);
                if (a == null) return;
                stunAnswers++;
                if (a.getAddress() instanceof Inet4Address) mappedPorts.add(a.getPort());
                add("srflx", 100, a, stunAnswers);
                stunAnswered.add(server);
                return;
            }
            Pair p = checkTx.remove(key(m.tx));
            if (p == null || !m.verify(remotePassword.getBytes(StandardCharsets.UTF_8))) return;
            if (!p.remote.equals(from)) return; // RFC 8445 7.2.5.2.1: the answer must come from where the check went
            p.valid = true;
            if (controlling && p.nominating || !controlling && p.nominated) select(p);
        } else if (m.kind() == Stun.REQUEST) {
            byte[] user = m.get(Stun.USERNAME);
            if (user == null || !new String(user, StandardCharsets.UTF_8).startsWith(ufrag + ":")
                || !m.verify(password.getBytes(StandardCharsets.UTF_8))) return;
            Stun r = new Stun(Stun.BINDING | Stun.SUCCESS, m.tx).addAddress(Stun.XOR_MAPPED, from);
            send(r.encode(password.getBytes(StandardCharsets.UTF_8)), relayed, from);
            if (state != State.CHECKING && state != State.CONNECTED) return;
            Pair p = null;
            synchronized (pairs) {
                byte[] prio = m.get(Stun.PRIORITY);
                Pair direct = addPairs(from, prio == null ? 0 : ByteBuffer.wrap(prio).getInt() & 0xFFFFFFFFL);
                for (Pair q : pairs) if (q.relayed == relayed && q.remote.equals(from)) p = q;
                if (p == null) p = direct;
            }
            if (p == null) return;
            if (!controlling && m.get(Stun.USE_CANDIDATE) != null) {
                p.nominated = true;
                if (p.valid) select(p);
            }
            if (!p.valid) check(p, false); // triggered check
        }
    }

    private synchronized void select(Pair p) {
        if (state != State.CHECKING && state != State.CONNECTED) return;
        if (state == State.CHECKING) {
            Threads.LOG.info("Direct connection ready after {} ms ({})", (System.nanoTime() - started) / MS, p.relayed ? "relayed" : "peer to peer");
        }
        selected = p;
        state = State.CONNECTED;
    }

    public boolean isRelayed() {
        Pair p = selected;
        return p != null && p.relayed;
    }

    /** Different ports for different servers: the kind of NAT that hole punching can not cross on its own. */
    public boolean behindSymmetricNat() { return mappedPorts.size() > 1; }

    public boolean stunWorked() { return stunAnswers > 0; }

    public String describe() {
        return "state=" + state + " stunAnswers=" + stunAnswers + " symmetric=" + behindSymmetricNat() + " remote=" + remoteTypes
            + " relay=" + (turn != null && turn.relayed() != null);
    }

    public void close() {
        state = State.CLOSED;
        if (turn != null) turn.close();
        socket.close();
    }

    /** Client side of one TURN allocation, sharing the socket of the agent. */
    private static final class Turn {
        private final String url, user, password;
        private final BiConsumer<byte[], InetSocketAddress> out;
        private final Map<InetAddress, Long> permissions = new ConcurrentHashMap<>();
        private volatile InetSocketAddress server, relayed;
        private volatile byte[] realm, nonce, key;
        private volatile boolean failed;
        private volatile long nextRefresh;

        Turn(String url, String user, String password, BiConsumer<byte[], InetSocketAddress> out) {
            this.url = url.replaceFirst("^turn:(//)?", "").replaceFirst("\\?.*$", "");
            this.user = user;
            this.password = password;
            this.out = out;
        }

        InetSocketAddress server() { return server; }

        InetSocketAddress relayed() { return relayed; }

        boolean settled() { return failed || relayed != null; }

        void start() {
            try {
                int c = url.lastIndexOf(':');
                server = new InetSocketAddress(InetAddress.getByName(c < 0 ? url : url.substring(0, c)), c < 0 ? 3478 : Integer.parseInt(url.substring(c + 1)));
            } catch (IOException | RuntimeException e) {
                failed = true;
                Threads.LOG.warn("TURN server {} not found", url);
            }
        }

        void tick() {
            if (failed || server == null) return;
            long now = System.nanoTime();
            if (relayed == null) {
                request(Stun.ALLOCATE, null);
                return;
            }
            if (now > nextRefresh) {
                nextRefresh = now + 240_000 * MS;
                request(Stun.REFRESH, null);
            }
            for (Map.Entry<InetAddress, Long> e : permissions.entrySet()) {
                if (now > e.getValue()) {
                    e.setValue(now + 500 * MS);
                    request(Stun.PERMISSION, e.getKey());
                }
            }
        }

        void permit(InetSocketAddress peer) {
            if (permissions.size() < 32) permissions.putIfAbsent(peer.getAddress(), System.nanoTime() - 1);
        }

        private final Map<String, InetAddress> permTx = new ConcurrentHashMap<>();

        private void request(int method, InetAddress peer) {
            Stun m = new Stun(method, Crypto.random(12));
            if (method == Stun.ALLOCATE) m.add(Stun.TRANSPORT, (byte) 17, (byte) 0, (byte) 0, (byte) 0);
            if (method == Stun.REFRESH) m.addInt(Stun.LIFETIME, 600);
            if (peer != null) {
                m.addAddress(Stun.XOR_PEER, new InetSocketAddress(peer, 0));
                permTx.put(key(m.tx), peer);
            }
            sign(m);
        }

        private void sign(Stun m) {
            byte[] k = key;
            if (k != null) {
                m.add(Stun.USERNAME, user.getBytes(StandardCharsets.UTF_8)).add(Stun.REALM, realm).add(Stun.NONCE, nonce);
            }
            out.accept(m.encode(k), server);
        }

        boolean handle(Stun m) {
            if (m.kind() == Stun.ERROR) {
                int code = m.errorCode();
                byte[] r = m.get(Stun.REALM), n = m.get(Stun.NONCE);
                if ((code == 401 && key == null || code == 438) && n != null) {
                    if (r != null) realm = r;
                    nonce = n;
                    try {
                        key = MessageDigest.getInstance("MD5").digest(Crypto.concat((user + ":").getBytes(StandardCharsets.UTF_8), realm,
                            (":" + password).getBytes(StandardCharsets.UTF_8)));
                    } catch (java.security.GeneralSecurityException e) {
                        failed = true;
                    }
                    nextRefresh = Math.min(nextRefresh, System.nanoTime());
                    if (relayed == null) request(Stun.ALLOCATE, null);
                } else if (m.method() == Stun.ALLOCATE && relayed == null && code != 437) {
                    Threads.LOG.warn("TURN server refused the allocation, code {}", code);
                    failed = true;
                }
                return true;
            }
            if (m.kind() == Stun.SUCCESS && m.method() == Stun.ALLOCATE) {
                InetSocketAddress a = m.getAddress(Stun.XOR_RELAYED);
                if (a != null && key != null && m.verify(key)) {
                    relayed = a;
                    nextRefresh = System.nanoTime() + 240_000 * MS;
                }
                return true;
            }
            if (m.kind() == Stun.SUCCESS && m.method() == Stun.PERMISSION) {
                InetAddress a = permTx.remove(key(m.tx));
                if (a != null) permissions.put(a, System.nanoTime() + 200_000 * MS);
                return true;
            }
            return m.method() == Stun.REFRESH;
        }

        void send(byte[] data, InetSocketAddress peer) {
            out.accept(new Stun(Stun.SEND, Crypto.random(12)).addAddress(Stun.XOR_PEER, peer).add(Stun.DATA, data).encode(null), server);
        }

        void close() {
            if (relayed != null) sign(new Stun(Stun.REFRESH, Crypto.random(12)).addInt(Stun.LIFETIME, 0));
        }

        private static String key(byte[] tx) { return IceAgent.key(tx); }
    }
}
