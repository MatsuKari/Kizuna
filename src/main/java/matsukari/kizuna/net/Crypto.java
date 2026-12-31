package matsukari.kizuna.net;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Everything here is plain JCA, so it works on the old Java 8 of the vanilla launcher and on Java 25. */
public final class Crypto {
    public static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    /** Characters of a friend code, without the dashes. */
    public static final int ID_LENGTH = 16;

    private Crypto() {}

    public static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
        return g.generateKeyPair();
    }

    public static PublicKey publicKey(byte[] x509) throws GeneralSecurityException {
        if (x509.length > 120) throw new GeneralSecurityException("key too long");
        PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(x509));
        if (((ECPublicKey) key).getParams().getOrder().bitLength() != 256) throw new GeneralSecurityException("wrong curve");
        return key;
    }

    public static byte[] agree(PrivateKey mine, PublicKey theirs) throws GeneralSecurityException {
        KeyAgreement a = KeyAgreement.getInstance("ECDH");
        a.init(mine);
        a.doPhase(theirs, true);
        return a.generateSecret();
    }

    /** HKDF-SHA256. */
    public static byte[] derive(byte[] secret, byte[] salt, String info, int length) throws GeneralSecurityException {
        byte[] prk = hmac("HmacSHA256", salt.length == 0 ? new byte[32] : salt, secret);
        byte[] out = new byte[length];
        byte[] block = new byte[0];
        byte[] tag = info.getBytes(StandardCharsets.UTF_8);
        for (int pos = 0, i = 1; pos < length; i++) {
            block = hmac("HmacSHA256", prk, concat(block, tag, new byte[] {(byte) i}));
            int n = Math.min(block.length, length - pos);
            System.arraycopy(block, 0, out, pos, n);
            pos += n;
        }
        return out;
    }

    public static byte[] hmac(String algorithm, byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(algorithm);
        mac.init(new SecretKeySpec(key, algorithm));
        return mac.doFinal(data);
    }

    public static byte[] gcm(int mode, byte[] key, byte[] nonce, byte[] aad, byte[] in, int off, int len) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        if (aad != null) c.updateAAD(aad);
        return c.doFinal(in, off, len);
    }

    /** Friend code of a public key: the first 80 bits of its SHA-256. */
    public static String id(byte[] x509) {
        try {
            byte[] h = Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(x509), 10);
            StringBuilder s = new StringBuilder();
            java.math.BigInteger n = new java.math.BigInteger(1, h);
            for (int i = ID_LENGTH - 1; i >= 0; i--) s.append(ALPHABET.charAt(n.shiftRight(i * 5).intValue() & 31));
            return s.toString();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String pretty(String id) {
        return id.replaceAll("(.{4})(?=.)", "$1-");
    }

    /** Reads a code as typed by a person; null if it can not be one. */
    public static String parseId(String typed) {
        String s = typed.toUpperCase(Locale.ROOT).replaceAll("[\\s\\-]", "").replace('O', '0').replace('I', '1').replace('L', '1');
        if (s.length() != ID_LENGTH) return null;
        for (char c : s.toCharArray()) if (ALPHABET.indexOf(c) < 0) return null;
        return s;
    }

    public static byte[] random(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    public static byte[] concat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n];
        n = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, n, p.length);
            n += p.length;
        }
        return out;
    }
}
