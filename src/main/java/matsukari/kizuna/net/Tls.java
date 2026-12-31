package matsukari.kizuna.net;

import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * The Java 8 that ships with the vanilla launcher is so old that it does not know the certificate authorities used
 * today. On Windows its list is completed with the one of the system.
 */
public final class Tls {
    private static SSLSocketFactory factory;

    private Tls() {}

    public static synchronized SSLSocketFactory factory() {
        if (factory != null) return factory;
        try {
            List<X509TrustManager> all = new ArrayList<>();
            all.add(manager(null));
            if (System.getProperty("os.name", "").startsWith("Windows")) {
                try {
                    KeyStore ks = KeyStore.getInstance("Windows-ROOT");
                    ks.load(null, null);
                    all.add(manager(ks));
                } catch (Exception e) {
                    Threads.LOG.warn("The certificates of Windows are not available", e);
                }
            }
            SSLContext c = SSLContext.getInstance("TLS");
            c.init(null, all.size() == 1 ? null : new TrustManager[] {new Any(all)}, null);
            factory = c.getSocketFactory();
        } catch (Exception e) {
            Threads.LOG.warn("Using the default TLS settings", e);
            factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
        return factory;
    }

    private static X509TrustManager manager(KeyStore ks) throws Exception {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(ks);
        for (TrustManager m : f.getTrustManagers()) if (m instanceof X509TrustManager) return (X509TrustManager) m;
        throw new IllegalStateException("no trust manager");
    }

    /** Trusts what at least one of the lists trusts. Host names are checked by whoever opens the connection. */
    private static final class Any implements X509TrustManager {
        private final List<X509TrustManager> managers;

        Any(List<X509TrustManager> managers) {
            this.managers = managers;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
            CertificateException last = null;
            for (X509TrustManager m : managers) {
                try {
                    m.checkServerTrusted(chain, type);
                    return;
                } catch (CertificateException e) {
                    last = e;
                }
            }
            throw last;
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> out = new ArrayList<>();
            for (X509TrustManager m : managers) out.addAll(java.util.Arrays.asList(m.getAcceptedIssuers()));
            return out.toArray(new X509Certificate[0]);
        }
    }
}
