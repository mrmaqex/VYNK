package com.vynk.app.networking;

import android.os.Build;

import com.vynk.app.BuildConfig;

/** Build-time backend configuration. */
public final class SupabaseConfig {
    private SupabaseConfig() {
    }

    public static String directUrl() {
        return trimSlash(BuildConfig.SUPABASE_URL);
    }

    public static String gatewayUrl() {
        return trimSlash(BuildConfig.GATEWAY_URL);
    }

    public static String rtcGatewayUrl() {
        return trimSlash(BuildConfig.RTC_GATEWAY_URL);
    }

    public static String anonKey() {
        return BuildConfig.SUPABASE_ANON_KEY;
    }

    /**
     * Android 2.2 - 4.0 (API 8-15) has no TLS 1.2 at all, and Android 4.1 - 4.4 (API 16-19)
     * only offers CBC cipher suites while Supabase requires AES-GCM. Both ranges therefore talk
     * to the Vynk HTTPS gateway when one is configured. The gateway terminates HTTPS with a
     * valid certificate and forwards to Supabase over TLS 1.2+.
     */
    public static String baseUrl() {
        if (Build.VERSION.SDK_INT < 20) {
            String gw = gatewayUrl();
            if (gw.length() > 0) return gw;
        }
        return directUrl();
    }

    public static boolean needsLegacyGateway() {
        return Build.VERSION.SDK_INT < 20 && gatewayUrl().length() == 0;
    }

    public static boolean isUsingGateway() {
        return Build.VERSION.SDK_INT < 20 && gatewayUrl().length() > 0;
    }

    public static String rtcBaseUrl() {
        return rtcGatewayUrl();
    }

    private static String trimSlash(String s) {
        if (s == null) return "";
        s = s.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
