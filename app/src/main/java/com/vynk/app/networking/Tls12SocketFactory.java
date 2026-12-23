package com.vynk.app.networking;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Enables TLS 1.2 on Android 4.1 - 4.4 (API 16-19), where the platform supports it
 * but leaves it disabled by default. Certificate and hostname verification stay on.
 *
 * Note: Android 4.1 - 4.4 only offer CBC cipher suites, while the Supabase endpoint
 * requires AES-GCM. Those versions therefore use the VYNK HTTPS gateway when one is
 * configured (see SupabaseConfig), with this factory making the device side TLS 1.2.
 */
public class Tls12SocketFactory extends SSLSocketFactory {
    private final SSLSocketFactory delegate;

    public Tls12SocketFactory(SSLSocketFactory delegate) {
        this.delegate = delegate;
    }

    public static SSLSocketFactory create() {
        if (android.os.Build.VERSION.SDK_INT < 16 || android.os.Build.VERSION.SDK_INT >= 21) return null;
        try {
            SSLContext ctx;
            try {
                ctx = SSLContext.getInstance("TLSv1.2");
            } catch (Throwable no12) {
                ctx = SSLContext.getInstance("TLS");
            }
            ctx.init(null, null, null);
            return new Tls12SocketFactory(ctx.getSocketFactory());
        } catch (NoSuchAlgorithmException e) {
            return null;
        } catch (KeyManagementException e) {
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private Socket enable(Socket s) {
        if (s instanceof SSLSocket) {
            try {
                SSLSocket ssl = (SSLSocket) s;
                String[] supported = ssl.getSupportedProtocols();
                if (supported != null) {
                    ArrayList<String> use = new ArrayList<String>();
                    for (int i = 0; i < supported.length; i++) {
                        String p = supported[i];
                        if ("TLSv1.2".equals(p) || "TLSv1.1".equals(p) || "TLSv1".equals(p)) use.add(p);
                    }
                    // Newest first; the negotiated version still depends on the server.
                    Collections.reverse(use);
                    if (use.size() > 0) {
                        ssl.setEnabledProtocols(use.toArray(new String[use.size()]));
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return s;
    }

    @Override
    public String[] getDefaultCipherSuites() {
        return delegate.getDefaultCipherSuites();
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return delegate.getSupportedCipherSuites();
    }

    @Override
    public Socket createSocket() throws IOException {
        return enable(delegate.createSocket());
    }

    @Override
    public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
        return enable(delegate.createSocket(s, host, port, autoClose));
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        return enable(delegate.createSocket(host, port));
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        return enable(delegate.createSocket(host, port, localHost, localPort));
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        return enable(delegate.createSocket(host, port));
    }

    @Override
    public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
        return enable(delegate.createSocket(address, port, localAddress, localPort));
    }
}
