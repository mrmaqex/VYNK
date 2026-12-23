package com.vynk.app.networking;

import com.vynk.app.BuildConfig;

/**
 * Build-time backend configuration.
 *
 * All Android versions talk to Supabase directly. Android 2.2 - 4.4 cannot negotiate
 * the TLS 1.2 / AES-GCM connection that Supabase requires, so LegacyTls gives those
 * versions an in-app TLS 1.2 client (see LegacyTlsSocket). No helper server is needed.
 */
public final class SupabaseConfig {
    private SupabaseConfig() {
    }

    public static String directUrl() {
        return trimSlash(BuildConfig.SUPABASE_URL);
    }

    /** Base URL for Supabase REST/Auth/Storage calls (always the direct Supabase URL). */
    public static String baseUrl() {
        return directUrl();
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

    /** Base URL of the optional audio relay used for voice calls (not needed for messaging). */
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
