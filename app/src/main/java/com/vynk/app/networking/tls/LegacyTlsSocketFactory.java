package com.vynk.app.networking.tls;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

import javax.net.ssl.SSLSocketFactory;

/** Socket factory for {@link LegacyTlsSocket}, used on Android below 5.0 (API 20). */
public final class LegacyTlsSocketFactory extends SSLSocketFactory {
    private static final String[] CIPHERS = {Tls12Engine.SUITE_NAME};

    @Override
    public String[] getDefaultCipherSuites() {
        return CIPHERS.clone();
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return CIPHERS.clone();
    }

    @Override
    public Socket createSocket() throws IOException {
        return new LegacyTlsSocket();
    }

    @Override
    public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
        return new LegacyTlsSocket(s, host, port, autoClose);
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        LegacyTlsSocket s = new LegacyTlsSocket(host, port);
        s.connect(new InetSocketAddress(host, port));
        return s;
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        LegacyTlsSocket s = new LegacyTlsSocket(host, port);
        s.bind(new InetSocketAddress(localHost, localPort));
        s.connect(new InetSocketAddress(host, port));
        return s;
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        LegacyTlsSocket s = new LegacyTlsSocket(host.getHostName(), port);
        s.connect(new InetSocketAddress(host, port));
        return s;
    }

    @Override
    public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
            throws IOException {
        LegacyTlsSocket s = new LegacyTlsSocket(address.getHostName(), port);
        s.bind(new InetSocketAddress(localAddress, localPort));
        s.connect(new InetSocketAddress(address, port));
        return s;
    }
}
