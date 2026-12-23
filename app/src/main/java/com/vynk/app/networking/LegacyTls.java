package com.vynk.app.networking;

import android.os.Build;

import com.vynk.app.networking.tls.LegacySession;
import com.vynk.app.networking.tls.LegacyTlsSocketFactory;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSession;

/**
 * Makes HttpsURLConnection work on Android 2.2 - 4.4 without any helper server:
 * the platform cannot negotiate TLS 1.2 with AES-GCM (or TLS 1.2 at all) and does not
 * trust the current Supabase root CA, so those versions use the in-app TLS 1.2 client
 * with the pinned GTS Root R4 certificate. Android 5.0+ keeps the platform TLS stack.
 */
public final class LegacyTls {
    private LegacyTls() {
    }

    private static final HostnameVerifier VERIFIER = new HostnameVerifier() {
        public boolean verify(String hostname, SSLSession session) {
            return session instanceof LegacySession && ((LegacySession) session).hostMatches(hostname);
        }
    };

    public static void configure(HttpsURLConnection https) {
        if (Build.VERSION.SDK_INT < 20) {
            https.setSSLSocketFactory(new LegacyTlsSocketFactory());
            https.setHostnameVerifier(VERIFIER);
        }
    }

    /** True when the in-app TLS client is used on this device. */
    public static boolean isActive() {
        return Build.VERSION.SDK_INT < 20;
    }
}
