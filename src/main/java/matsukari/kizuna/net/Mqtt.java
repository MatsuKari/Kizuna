package matsukari.kizuna.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;

/**
 * Small MQTT 3.1.1 client (QoS 0 only) that keeps one broker connected.
 * Addresses: {@code ssl://host:port}, {@code tcp://host:port}, or {@code host}, which tries TLS and then plain TCP.
 */
public final class Mqtt {
    public interface Listener {
        void onConnected(Mqtt client);

        void onMessage(Mqtt client, String topic, byte[] payload);
    }

    private static final int KEEP_ALIVE = 45, MAX_PACKET = 64 * 1024;

    private final String address;
    private final Listener listener;
    private final Set<String> topics = ConcurrentHashMap.newKeySet();
    private final Object writeLock = new Object();
    private volatile boolean closed, connected;
    private volatile String lastError = "";
    private volatile Socket socket;
    private volatile OutputStream out;

    public Mqtt(String address, Listener listener) {
        this.address = address.trim();
        this.listener = listener;
    }

    public void start() {
        Threads.daemon("Kizuna broker " + address, this::loop).start();
    }

    public String address() { return address; }

    public boolean isConnected() { return connected; }

    public String lastError() { return lastError; }

    public void close() {
        closed = true;
        drop();
    }

    private void drop() {
        connected = false;
        Socket s = socket;
        if (s != null) Threads.closeQuietly(s);
    }

    private void loop() {
        int wait = 2;
        while (!closed) {
            long start = System.nanoTime();
            for (String a : candidates()) {
                if (closed) return;
                try {
                    session(a);
                } catch (Exception e) {
                    lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
                boolean worked = connected;
                drop();
                if (worked) break;
            }
            wait = System.nanoTime() - start > 60_000_000_000L ? 2 : Math.min(wait * 2, 120);
            Threads.sleep(wait * 1000L + Crypto.RANDOM.nextInt(1000));
        }
    }

    private String[] candidates() {
        return address.contains("://") ? new String[] {address} : new String[] {"ssl://" + address, "tcp://" + address};
    }

    private void session(String url) throws IOException {
        boolean tls = !url.startsWith("tcp://");
        String host = url.substring(url.indexOf("://") + 3);
        int port = tls ? 8883 : 1883;
        int colon = host.lastIndexOf(':');
        if (colon > 0) {
            port = Integer.parseInt(host.substring(colon + 1));
            host = host.substring(0, colon);
        }
        Socket raw = new Socket();
        socket = raw;
        raw.connect(new InetSocketAddress(host, port), 8000);
        raw.setSoTimeout(KEEP_ALIVE * 1000);
        raw.setTcpNoDelay(true);
        Socket s = raw;
        if (tls) {
            SSLSocket ssl = (SSLSocket) Tls.factory().createSocket(raw, host, port, true);
            SSLParameters p = ssl.getSSLParameters();
            p.setEndpointIdentificationAlgorithm("HTTPS");
            ssl.setSSLParameters(p);
            socket = s = ssl;
            ssl.startHandshake();
            if (!ssl.getSession().isValid()) throw new SSLException("handshake failed");
        }
        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
        out = s.getOutputStream();

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(body);
        d.writeUTF("MQTT");
        d.writeByte(4);
        d.writeByte(2); // clean session
        d.writeShort(KEEP_ALIVE * 2);
        d.writeUTF("kz" + Long.toHexString(Crypto.RANDOM.nextLong()));
        send(0x10, body.toByteArray());
        if (in.readUnsignedByte() != 0x20 || in.readUnsignedByte() != 2) throw new IOException("not an MQTT broker");
        in.readUnsignedByte();
        int code = in.readUnsignedByte();
        if (code != 0) throw new IOException("broker refused the connection, code " + code);
        connected = true;
        lastError = "";
        for (String t : topics) sendSubscribe(t);
        listener.onConnected(this);

        boolean pinged = false;
        while (!closed) {
            int type;
            try {
                type = in.readUnsignedByte();
            } catch (java.net.SocketTimeoutException e) {
                if (pinged) throw new IOException("broker stopped answering");
                pinged = true;
                send(0xC0, new byte[0]);
                continue;
            }
            pinged = false;
            int length = 0, shift = 0, b;
            do {
                b = in.readUnsignedByte();
                length |= (b & 127) << shift;
                shift += 7;
            } while ((b & 128) != 0 && shift < 28);
            if (length > MAX_PACKET) throw new IOException("packet too big: " + length);
            byte[] data = new byte[length];
            in.readFully(data);
            if (type >> 4 == 3 && length >= 2) {
                int n = (data[0] & 255) << 8 | data[1] & 255, start = 2 + n + ((type & 6) != 0 ? 2 : 0);
                if (start > length) continue;
                byte[] payload = java.util.Arrays.copyOfRange(data, start, length);
                try {
                    listener.onMessage(this, new String(data, 2, n, StandardCharsets.UTF_8), payload);
                } catch (RuntimeException e) {
                    Threads.LOG.warn("Bad message from the network", e);
                }
            }
        }
    }

    private void send(int header, byte[] body) throws IOException {
        ByteArrayOutputStream p = new ByteArrayOutputStream(body.length + 5);
        p.write(header);
        int n = body.length;
        do {
            int b = n & 127;
            n >>= 7;
            p.write(n > 0 ? b | 128 : b);
        } while (n > 0);
        p.write(body);
        synchronized (writeLock) {
            out.write(p.toByteArray());
            out.flush();
        }
    }

    private void sendSubscribe(String topic) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(body);
        d.writeShort(1);
        d.writeUTF(topic);
        d.writeByte(0);
        send(0x82, body.toByteArray());
    }

    public void subscribe(String topic) {
        if (topics.add(topic) && connected) {
            try {
                sendSubscribe(topic);
            } catch (IOException e) {
                drop();
            }
        }
    }

    public void unsubscribe(String topic) {
        if (topics.remove(topic) && connected) {
            try {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                DataOutputStream d = new DataOutputStream(body);
                d.writeShort(2);
                d.writeUTF(topic);
                send(0xA2, body.toByteArray());
            } catch (IOException e) {
                drop();
            }
        }
    }

    public void publish(String topic, byte[] payload, boolean retain) {
        if (!connected) return;
        try {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            DataOutputStream d = new DataOutputStream(body);
            d.writeUTF(topic);
            d.write(payload);
            send(retain ? 0x31 : 0x30, body.toByteArray());
        } catch (IOException e) {
            drop();
        }
    }
}
