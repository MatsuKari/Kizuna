package matsukari.kizuna.net;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;

/** STUN messages (RFC 8489) with the attributes that ICE (RFC 8445) and TURN (RFC 8656) need. */
final class Stun {
    static final int COOKIE = 0x2112A442;
    static final int BINDING = 0x001, ALLOCATE = 0x003, REFRESH = 0x004, PERMISSION = 0x008;
    static final int REQUEST = 0, INDICATION = 0x010, SUCCESS = 0x100, ERROR = 0x110;
    static final int SEND = 0x016, DATA_IND = 0x017;

    static final int USERNAME = 0x0006, INTEGRITY = 0x0008, ERROR_CODE = 0x0009, LIFETIME = 0x000D, XOR_PEER = 0x0012, DATA = 0x0013,
        REALM = 0x0014, NONCE = 0x0015, XOR_RELAYED = 0x0016, TRANSPORT = 0x0019, XOR_MAPPED = 0x0020, MAPPED = 0x0001,
        PRIORITY = 0x0024, USE_CANDIDATE = 0x0025, FINGERPRINT = 0x8028, CONTROLLED = 0x8029, CONTROLLING = 0x802A;

    final int type;
    final byte[] tx;
    private final List<Object[]> attrs = new ArrayList<>();
    private byte[] raw;
    private int integrityAt = -1;

    Stun(int type, byte[] tx) {
        this.type = type;
        this.tx = tx;
    }

    static boolean looksLike(byte[] b, int n) {
        return n >= 20 && (b[0] & 0xC0) == 0 && ByteBuffer.wrap(b, 4, 4).getInt() == COOKIE;
    }

    int method() { return type & ~0x110; }

    int kind() { return type & 0x110; }

    Stun add(int attr, byte... value) {
        attrs.add(new Object[] {attr, value});
        return this;
    }

    Stun addInt(int attr, int v) {
        return add(attr, ByteBuffer.allocate(4).putInt(v).array());
    }

    Stun addAddress(int attr, InetSocketAddress a) {
        byte[] ip = a.getAddress().getAddress();
        ByteBuffer b = ByteBuffer.allocate(4 + ip.length);
        b.put((byte) 0).put((byte) (ip.length == 4 ? 1 : 2)).putShort((short) (a.getPort() ^ COOKIE >>> 16));
        b.put(xor(ip));
        return add(attr, b.array());
    }

    private byte[] xor(byte[] ip) {
        byte[] mask = ByteBuffer.allocate(16).putInt(COOKIE).put(tx).array(), out = ip.clone();
        for (int i = 0; i < out.length; i++) out[i] ^= mask[i];
        return out;
    }

    byte[] get(int attr) {
        for (Object[] a : attrs) if ((Integer) a[0] == attr) return (byte[]) a[1];
        return null;
    }

    InetSocketAddress getAddress(int attr) {
        byte[] v = get(attr);
        if (v == null || v.length != 8 && v.length != 20) return null;
        int port = (v[2] & 255) << 8 | v[3] & 255;
        byte[] ip = Arrays.copyOfRange(v, 4, v.length);
        if (attr != MAPPED) {
            port ^= COOKIE >>> 16;
            ip = xor(ip);
        }
        try {
            return new InetSocketAddress(InetAddress.getByAddress(ip), port & 0xFFFF);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    int errorCode() {
        byte[] v = get(ERROR_CODE);
        return v == null || v.length < 4 ? 0 : (v[2] & 7) * 100 + v[3];
    }

    /** @param key signs the message when not null; the fingerprint is always added */
    byte[] encode(byte[] key) {
        int n = 20;
        for (Object[] a : attrs) n += 4 + (((byte[]) a[1]).length + 3 & ~3);
        ByteBuffer b = ByteBuffer.allocate(n + 32);
        b.putShort((short) type).putShort((short) 0).putInt(COOKIE).put(tx);
        for (Object[] a : attrs) {
            byte[] v = (byte[]) a[1];
            b.putShort((short) (int) (Integer) a[0]).putShort((short) v.length).put(v);
            b.position(b.position() + (-v.length & 3));
        }
        if (key != null) {
            b.putShort(2, (short) (b.position() + 24 - 20));
            byte[] mac = sha1(key, Arrays.copyOf(b.array(), b.position()));
            b.putShort((short) INTEGRITY).putShort((short) 20).put(mac);
        }
        b.putShort(2, (short) (b.position() + 8 - 20));
        CRC32 crc = new CRC32();
        crc.update(b.array(), 0, b.position());
        b.putShort((short) FINGERPRINT).putShort((short) 4).putInt((int) crc.getValue() ^ 0x5354554E);
        return Arrays.copyOf(b.array(), b.position());
    }

    static Stun decode(byte[] d, int n) {
        ByteBuffer b = ByteBuffer.wrap(d, 0, n);
        int type = b.getShort() & 0xFFFF, len = b.getShort() & 0xFFFF;
        if (len + 20 > n) return null;
        b.getInt();
        byte[] tx = new byte[12];
        b.get(tx);
        Stun m = new Stun(type, tx);
        m.raw = Arrays.copyOf(d, len + 20);
        while (b.position() + 4 <= len + 20) {
            int at = b.position(), attr = b.getShort() & 0xFFFF, l = b.getShort() & 0xFFFF;
            if (b.position() + l > len + 20) return null;
            byte[] v = new byte[l];
            b.get(v);
            if (attr == INTEGRITY && m.integrityAt < 0) m.integrityAt = at;
            // whatever comes after the signature is not signed, except the fingerprint, which nobody reads here
            if (m.integrityAt < 0 || attr == INTEGRITY) m.attrs.add(new Object[] {attr, v});
            b.position(Math.min(len + 20, b.position() + (-l & 3)));
        }
        return m;
    }

    boolean verify(byte[] key) {
        byte[] mac = get(INTEGRITY);
        if (mac == null || raw == null) return false;
        byte[] part = Arrays.copyOf(raw, integrityAt);
        ByteBuffer.wrap(part).putShort(2, (short) (integrityAt + 24 - 20));
        return MessageDigest.isEqual(mac, sha1(key, part));
    }

    private static byte[] sha1(byte[] key, byte[] data) {
        try {
            return Crypto.hmac("HmacSHA1", key, data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
