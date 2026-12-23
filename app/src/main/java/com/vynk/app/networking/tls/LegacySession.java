package com.vynk.app.networking.tls;

import java.io.ByteArrayInputStream;
import java.security.Principal;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Hashtable;

import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;

/** Minimal SSLSession for connections made by {@link LegacyTlsSocket}. */
public final class LegacySession implements SSLSession {
    private final byte[] id;
    private final Tls12Engine engine;
    private final String host;
    private final int port;
    private final long created;
    private long accessed;
    private volatile boolean valid;
    private final Hashtable<String, Object> values = new Hashtable<String, Object>();
    private Certificate[] peerCerts;

    LegacySession(byte[] id, Tls12Engine engine, String host, int port) {
        this.id = id == null ? new byte[32] : id.clone();
        this.engine = engine;
        this.host = host == null ? "" : host;
        this.port = port;
        this.created = System.currentTimeMillis();
        this.accessed = this.created;
        this.valid = engine != null && engine.isHandshakeDone();
    }

    public boolean hostMatches(String hostname) {
        return engine != null && engine.hostMatches(hostname);
    }

    public byte[] getId() {
        return id.clone();
    }

    public SSLSessionContext getSessionContext() {
        return null;
    }

    public long getCreationTime() {
        return created;
    }

    public long getLastAccessedTime() {
        accessed = System.currentTimeMillis();
        return accessed;
    }

    public void invalidate() {
        valid = false;
    }

    public boolean isValid() {
        return valid;
    }

    public void putValue(String name, Object value) {
        if (name == null) throw new IllegalArgumentException("name is null");
        if (value == null) {
            values.remove(name);
        } else {
            values.put(name, value);
        }
    }

    public Object getValue(String name) {
        if (name == null) throw new IllegalArgumentException("name is null");
        return values.get(name);
    }

    public void removeValue(String name) {
        if (name == null) throw new IllegalArgumentException("name is null");
        values.remove(name);
    }

    public String[] getValueNames() {
        return values.keySet().toArray(new String[values.size()]);
    }

    public Certificate[] getPeerCertificates() throws SSLPeerUnverifiedException {
        if (engine == null) throw new SSLPeerUnverifiedException("Peer is not verified");
        if (peerCerts == null) {
            byte[][] chain = engine.getChainRaw();
            if (chain == null || chain.length == 0) throw new SSLPeerUnverifiedException("No peer certificate");
            try {
                CertificateFactory cf = CertificateFactory.getInstance("X.509");
                Certificate[] out = new Certificate[chain.length];
                for (int i = 0; i < chain.length; i++) {
                    out[i] = cf.generateCertificate(new ByteArrayInputStream(chain[i]));
                }
                peerCerts = out;
            } catch (Exception e) {
                throw new SSLPeerUnverifiedException("Peer certificate could not be read");
            }
        }
        return peerCerts.clone();
    }

    public Certificate[] getLocalCertificates() {
        return null;
    }

    @SuppressWarnings("deprecation")
    public javax.security.cert.X509Certificate[] getPeerCertificateChain() throws SSLPeerUnverifiedException {
        if (engine == null) throw new SSLPeerUnverifiedException("Peer is not verified");
        byte[][] chain = engine.getChainRaw();
        if (chain == null || chain.length == 0) throw new SSLPeerUnverifiedException("No peer certificate");
        try {
            javax.security.cert.X509Certificate[] out = new javax.security.cert.X509Certificate[chain.length];
            for (int i = 0; i < chain.length; i++) {
                out[i] = javax.security.cert.X509Certificate.getInstance(chain[i]);
            }
            return out;
        } catch (Exception e) {
            throw new SSLPeerUnverifiedException("Peer certificate could not be read");
        }
    }

    public Principal getPeerPrincipal() throws SSLPeerUnverifiedException {
        Certificate[] certs = getPeerCertificates();
        try {
            return ((java.security.cert.X509Certificate) certs[0]).getSubjectX500Principal();
        } catch (Throwable t) {
            return null;
        }
    }

    public Principal getLocalPrincipal() {
        return null;
    }

    public String getCipherSuite() {
        return Tls12Engine.SUITE_NAME;
    }

    public String getProtocol() {
        return Tls12Engine.PROTOCOL;
    }

    public String getPeerHost() {
        return host;
    }

    public int getPeerPort() {
        return port;
    }

    public int getPacketBufferSize() {
        return 5 + 16384 + 2048 + 512;
    }

    public int getApplicationBufferSize() {
        return 16384;
    }
}
