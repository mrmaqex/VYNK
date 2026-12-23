package com.vynk.app.networking.tls;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.security.SecureRandom;
import java.util.ArrayList;

import javax.net.ssl.HandshakeCompletedEvent;
import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;

/**
 * SSLSocket backed by {@link Tls12Engine}. Lets HttpsURLConnection on Android 2.2 - 4.4
 * use TLS 1.2 with AES-GCM and the pinned Supabase CA, without any helper server.
 */
public final class LegacyTlsSocket extends SSLSocket {
    private static final String[] CIPHERS = {Tls12Engine.SUITE_NAME};
    private static final String[] PROTOCOLS = {Tls12Engine.PROTOCOL};

    private Socket raw;
    private String host;
    private int port;
    private boolean autoClose;
    private boolean ownsRaw;
    private Tls12Engine tls;
    private LegacySession session;
    private LegacySession placeholder;
    private boolean closed;
    private boolean handshakeFailed;
    private final ArrayList<HandshakeCompletedListener> listeners = new ArrayList<HandshakeCompletedListener>();
    private final byte[] sessionId = new byte[32];

    public LegacyTlsSocket() {
        new SecureRandom().nextBytes(sessionId);
    }

    public LegacyTlsSocket(String host, int port) {
        this();
        this.host = host;
        this.port = port;
    }

    public LegacyTlsSocket(Socket raw, String host, int port, boolean autoClose) {
        this();
        if (raw == null) throw new IllegalArgumentException("socket is null");
        this.raw = raw;
        this.host = host;
        this.port = port;
        this.autoClose = autoClose;
        this.ownsRaw = autoClose;
    }

    // ------------------------------------------------------------------
    // Socket basics (delegated to the TCP socket)
    // ------------------------------------------------------------------

    @Override
    public void connect(SocketAddress endpoint) throws IOException {
        connect(endpoint, 0);
    }

    @Override
    public void connect(SocketAddress endpoint, int timeout) throws IOException {
        if (endpoint == null) throw new IllegalArgumentException("endpoint is null");
        if (raw == null) {
            raw = new Socket();
            ownsRaw = true;
            autoClose = true;
        }
        raw.connect(endpoint, timeout);
        if (host == null || host.length() == 0) {
            if (endpoint instanceof InetSocketAddress) {
                InetSocketAddress isa = (InetSocketAddress) endpoint;
                host = isa.getHostName();
                if (port <= 0) port = isa.getPort();
            }
        }
    }

    @Override
    public void bind(SocketAddress bindpoint) throws IOException {
        if (raw == null) {
            raw = new Socket();
            ownsRaw = true;
            autoClose = true;
        }
        raw.bind(bindpoint);
    }

    @Override
    public boolean isConnected() {
        return raw != null && raw.isConnected();
    }

    @Override
    public boolean isBound() {
        return raw != null && raw.isBound();
    }

    @Override
    public boolean isClosed() {
        return closed || (raw != null && raw.isClosed());
    }

    @Override
    public boolean isInputShutdown() {
        return raw != null && raw.isInputShutdown();
    }

    @Override
    public boolean isOutputShutdown() {
        return raw != null && raw.isOutputShutdown();
    }

    @Override
    public InetAddress getInetAddress() {
        return raw == null ? null : raw.getInetAddress();
    }

    @Override
    public InetAddress getLocalAddress() {
        return raw == null ? null : raw.getLocalAddress();
    }

    @Override
    public int getPort() {
        return raw == null ? 0 : raw.getPort();
    }

    @Override
    public int getLocalPort() {
        return raw == null ? -1 : raw.getLocalPort();
    }

    @Override
    public SocketAddress getRemoteSocketAddress() {
        return raw == null ? null : raw.getRemoteSocketAddress();
    }

    @Override
    public SocketAddress getLocalSocketAddress() {
        return raw == null ? null : raw.getLocalSocketAddress();
    }

    @Override
    public void setSoTimeout(int timeout) throws SocketException {
        if (raw != null) raw.setSoTimeout(timeout);
    }

    @Override
    public int getSoTimeout() throws SocketException {
        return raw == null ? 0 : raw.getSoTimeout();
    }

    @Override
    public void setTcpNoDelay(boolean on) throws SocketException {
        if (raw != null) raw.setTcpNoDelay(on);
    }

    @Override
    public boolean getTcpNoDelay() throws SocketException {
        return raw != null && raw.getTcpNoDelay();
    }

    @Override
    public void setKeepAlive(boolean on) throws SocketException {
        if (raw != null) raw.setKeepAlive(on);
    }

    @Override
    public boolean getKeepAlive() throws SocketException {
        return raw != null && raw.getKeepAlive();
    }

    @Override
    public void setReuseAddress(boolean on) throws SocketException {
        if (raw != null) raw.setReuseAddress(on);
    }

    @Override
    public boolean getReuseAddress() throws SocketException {
        return raw != null && raw.getReuseAddress();
    }

    @Override
    public void setSendBufferSize(int size) throws SocketException {
        if (raw != null) raw.setSendBufferSize(size);
    }

    @Override
    public int getSendBufferSize() throws SocketException {
        return raw == null ? 0 : raw.getSendBufferSize();
    }

    @Override
    public void setReceiveBufferSize(int size) throws SocketException {
        if (raw != null) raw.setReceiveBufferSize(size);
    }

    @Override
    public int getReceiveBufferSize() throws SocketException {
        return raw == null ? 0 : raw.getReceiveBufferSize();
    }

    @Override
    public void setTrafficClass(int tc) throws SocketException {
        if (raw != null) raw.setTrafficClass(tc);
    }

    @Override
    public int getTrafficClass() throws SocketException {
        return raw == null ? 0 : raw.getTrafficClass();
    }

    @Override
    public void shutdownInput() throws IOException {
        if (raw != null) raw.shutdownInput();
    }

    @Override
    public void shutdownOutput() throws IOException {
        if (raw != null) raw.shutdownOutput();
    }

    @Override
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        boolean closeRaw = ownsRaw || autoClose;
        if (tls != null) {
            closeRaw = true; // the TLS engine closes the underlying socket with close_notify
            tls.close();
        }
        if (raw != null && closeRaw && !raw.isClosed()) {
            try {
                raw.close();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public String toString() {
        return "LegacyTlsSocket[" + host + ":" + port + "]";
    }

    // ------------------------------------------------------------------
    // TLS
    // ------------------------------------------------------------------

    @Override
    public synchronized void startHandshake() throws IOException {
        if (closed) throw new IOException("Socket is closed");
        if (tls != null) return;
        if (handshakeFailed) throw new IOException("TLS handshake already failed");
        if (raw == null || !raw.isConnected()) throw new IOException("Socket is not connected");
        if (host == null || host.length() == 0) host = raw.getInetAddress().getHostName();
        if (port <= 0) port = raw.getPort();
        try {
            Tls12Engine engine = new Tls12Engine(raw, host, port);
            engine.handshake();
            tls = engine;
            session = new LegacySession(sessionId, engine, host, port);
        } catch (IOException e) {
            handshakeFailed = true;
            closeQuietly();
            throw e;
        } catch (RuntimeException e) {
            handshakeFailed = true;
            closeQuietly();
            throw new IOException("TLS handshake failed: " + e.getMessage());
        }
        ArrayList<HandshakeCompletedListener> copy;
        synchronized (listeners) {
            copy = new ArrayList<HandshakeCompletedListener>(listeners);
        }
        for (int i = 0; i < copy.size(); i++) {
            copy.get(i).handshakeCompleted(new HandshakeCompletedEvent(this, session));
        }
    }

    private void closeQuietly() {
        try {
            if (raw != null) raw.close();
        } catch (Throwable ignored) {
        }
    }

    private void ensureHandshake() throws IOException {
        if (tls == null) startHandshake();
    }

    @Override
    public InputStream getInputStream() throws IOException {
        return new InputStream() {
            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                int n = read(one, 0, 1);
                return n < 0 ? -1 : (one[0] & 0xff);
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                ensureHandshake();
                return tls.read(b, off, len);
            }

            @Override
            public int available() {
                return 0;
            }
        };
    }

    @Override
    public OutputStream getOutputStream() throws IOException {
        return new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                write(new byte[]{(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                ensureHandshake();
                tls.write(b, off, len);
            }

            @Override
            public void flush() {
            }
        };
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return CIPHERS.clone();
    }

    @Override
    public String[] getEnabledCipherSuites() {
        return CIPHERS.clone();
    }

    @Override
    public void setEnabledCipherSuites(String[] suites) {
        // Only TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256 is available in this implementation.
    }

    @Override
    public String[] getSupportedProtocols() {
        return PROTOCOLS.clone();
    }

    @Override
    public String[] getEnabledProtocols() {
        return PROTOCOLS.clone();
    }

    @Override
    public void setEnabledProtocols(String[] protocols) {
        // Only TLS 1.2 is available in this implementation.
    }

    @Override
    public SSLSession getSession() {
        if (session != null) return session;
        if (placeholder == null) {
            placeholder = new LegacySession(sessionId, null, host == null ? "" : host, port);
        }
        return placeholder;
    }

    @Override
    public void addHandshakeCompletedListener(HandshakeCompletedListener listener) {
        if (listener == null) throw new IllegalArgumentException("listener is null");
        synchronized (listeners) {
            listeners.add(listener);
        }
    }

    @Override
    public void removeHandshakeCompletedListener(HandshakeCompletedListener listener) {
        synchronized (listeners) {
            listeners.remove(listener);
        }
    }

    @Override
    public void setUseClientMode(boolean mode) {
        if (!mode) throw new IllegalArgumentException("Only client mode is supported");
    }

    @Override
    public boolean getUseClientMode() {
        return true;
    }

    @Override
    public void setNeedClientAuth(boolean need) {
    }

    @Override
    public boolean getNeedClientAuth() {
        return false;
    }

    @Override
    public void setWantClientAuth(boolean want) {
    }

    @Override
    public boolean getWantClientAuth() {
        return false;
    }

    @Override
    public void setEnableSessionCreation(boolean flag) {
    }

    @Override
    public boolean getEnableSessionCreation() {
        return false;
    }
}
