package matsukari.kizuna.net;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Carries the TCP connections of Minecraft across a {@link ReliableLink}. The game only ever sees 127.0.0.1. */
public final class Tunnel {
    private static final int OPEN = 0, DATA = 1, CLOSE = 2, HEADER = 5, MAX_STREAMS = 8;

    private final IceAgent agent;
    private final ReliableLink link;
    private final int hostPort;
    private final ServerSocket listener;
    private final Map<Integer, Socket> streams = new ConcurrentHashMap<>();
    private final Runnable onClose;
    private volatile long idleSince = System.nanoTime();

    /** @param hostPort port of the shared world, or 0 on the side of the guest */
    public Tunnel(IceAgent agent, byte[] sendKey, byte[] receiveKey, int hostPort, Runnable onClose) throws IOException {
        this.agent = agent;
        this.hostPort = hostPort;
        this.onClose = onClose;
        listener = hostPort == 0 ? new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")) : null;
        link = new ReliableLink(agent, sendKey, receiveKey, this::receive, this::closed);
        if (listener != null) Threads.daemon("Kizuna tunnel listener", this::accept).start();
    }

    /** Port the guest connects the game to. */
    public int port() { return listener.getLocalPort(); }

    public int ping() { return link.ping(); }

    public boolean isRelayed() { return agent.isRelayed(); }

    public boolean isOpen() { return !link.isClosed(); }

    /** Milliseconds without any game connection. */
    public long idle() { return streams.isEmpty() ? (System.nanoTime() - idleSince) / 1_000_000L : 0; }

    public void close() { link.close(); }

    private void closed() {
        Threads.closeQuietly(listener);
        for (Socket s : streams.values()) Threads.closeQuietly(s);
        streams.clear();
        agent.close();
        onClose.run();
    }

    private void accept() {
        int id = 0;
        while (isOpen()) {
            try {
                Socket s = listener.accept();
                if (streams.size() >= MAX_STREAMS) {
                    s.close();
                    continue;
                }
                open(++id, s);
                link.send(message(id, OPEN, null, 0, 0));
                pump(id, s);
            } catch (IOException e) {
                if (listener.isClosed()) return;
            }
        }
    }

    private void open(int id, Socket s) throws IOException {
        s.setTcpNoDelay(true);
        streams.put(id, s);
        if (!isOpen()) Threads.closeQuietly(s);
    }

    private void pump(int id, Socket s) {
        Threads.daemon("Kizuna tunnel stream " + id, () -> {
            byte[] buf = new byte[32 * 1024];
            int max = ReliableLink.MAX_MESSAGE - HEADER;
            try {
                InputStream in = s.getInputStream();
                for (int n; (n = in.read(buf)) > 0; ) {
                    for (int at = 0; at < n; at += max) link.send(message(id, DATA, buf, at, Math.min(max, n - at)));
                }
            } catch (IOException ignored) {
                // the game closed it
            }
            link.send(message(id, CLOSE, null, 0, 0));
            drop(id);
        }).start();
    }

    private void drop(int id) {
        Socket s = streams.remove(id);
        Threads.closeQuietly(s);
        idleSince = System.nanoTime();
    }

    private static byte[] message(int id, int op, byte[] data, int off, int len) {
        ByteBuffer b = ByteBuffer.allocate(HEADER + len).putInt(id).put((byte) op);
        if (len > 0) b.put(data, off, len);
        return b.array();
    }

    private void receive(byte[] m) {
        if (m.length < HEADER) return;
        int id = ByteBuffer.wrap(m).getInt(), op = m[4];
        if (op == OPEN && hostPort != 0 && !streams.containsKey(id) && streams.size() < MAX_STREAMS) {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), hostPort), 5000);
                open(id, s);
                pump(id, s);
            } catch (IOException e) {
                Threads.LOG.warn("The shared world does not answer on port {}", hostPort);
                link.send(message(id, CLOSE, null, 0, 0));
            }
        } else if (op == DATA) {
            Socket s = streams.get(id);
            if (s == null) return;
            try {
                s.getOutputStream().write(m, HEADER, m.length - HEADER);
            } catch (IOException e) {
                drop(id);
            }
        } else if (op == CLOSE) {
            drop(id);
        }
    }

    @Override
    public String toString() { return link.toString(); }
}
