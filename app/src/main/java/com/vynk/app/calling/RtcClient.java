package com.vynk.app.calling;

import android.os.Build;

import com.vynk.app.BuildConfig;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.networking.ApiClient;
import com.vynk.app.networking.ApiException;
import com.vynk.app.networking.ApiResponse;
import com.vynk.app.networking.SupabaseConfig;
import com.vynk.app.networking.Tls12SocketFactory;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/** Talks to the self-hosted VYNK RTC gateway to reserve a UDP relay pair for a call. */
public final class RtcClient {
    private RtcClient() {
    }

    public static final String NOT_CONFIGURED = "Calls need the VYNK media gateway. This build has no gateway URL (VYNK_RTC_GATEWAY_URL) configured. See gateway/README.md.";

    /** Returns the RTC gateway base URL or an empty string when none is configured. */
    public static String baseUrl() {
        String rtc = SupabaseConfig.rtcBaseUrl();
        if (rtc.length() == 0) {
            String gw = SupabaseConfig.gatewayUrl();
            if (gw.endsWith("/sb")) rtc = gw.substring(0, gw.length() - 3);
        }
        while (rtc.endsWith("/")) rtc = rtc.substring(0, rtc.length() - 1);
        return rtc;
    }

    public static boolean isConfigured() {
        return baseUrl().length() > 0;
    }

    /** Asks the gateway for a relay session: host, caller_port, callee_port and tokens. */
    public static JSONObject prepare() throws Exception {
        String base = baseUrl();
        if (base.length() == 0) throw new ApiException(503, NOT_CONFIGURED);
        if (base.startsWith("http://")) {
            String lower = base.toLowerCase();
            boolean loopback = lower.contains("://10.0.2.2") || lower.contains("://127.0.0.1") || lower.contains("://localhost");
            if (!loopback) throw new ApiException(0, "The call gateway must use HTTPS.");
        }
        String token = AuthManager.get().tokenForRequest();
        if (token == null || token.length() == 0) throw new ApiException(401, "not_authenticated");
        HttpURLConnection conn = null;
        try {
            URL url = new URL(base + "/rtc/prepare");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setUseCaches(false);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("apikey", SupabaseConfig.anonKey());
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("X-Client-Info", "vynk-android/" + BuildConfig.VYNK_VERSION);
            if (conn instanceof HttpsURLConnection) {
                if (Build.VERSION.SDK_INT >= 16 && Build.VERSION.SDK_INT < 21) {
                    SSLSocketFactory factory = Tls12SocketFactory.create();
                    if (factory != null) ((HttpsURLConnection) conn).setSSLSocketFactory(factory);
                }
            }
            byte[] body = "{}".getBytes("UTF-8");
            conn.setFixedLengthStreamingMode(body.length);
            OutputStream os = conn.getOutputStream();
            os.write(body);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            java.io.InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            byte[] bytes = ApiClient.readAll(is);
            String text = bytes == null ? "" : new String(bytes, "UTF-8");
            if (code == 401 || code == 403) throw new ApiException(401, "The call gateway rejected your session. Log in again.");
            if (code >= 400) {
                String msg = text;
                try {
                    JSONObject j = new JSONObject(text);
                    msg = j.optString("error", text);
                } catch (Throwable ignored) {
                }
                if (code == 404) msg = "The call gateway is missing the /rtc/prepare endpoint.";
                throw new ApiException(code, msg == null || msg.length() == 0 ? "Call gateway error (" + code + ")" : msg);
            }
            JSONObject out = new JSONObject(text);
            if (!out.has("host") || !out.has("caller_port") || !out.has("callee_port")) {
                throw new ApiException(500, "Bad response from the call gateway");
            }
            return out;
        } catch (ApiException e) {
            throw e;
        } catch (Throwable t) {
            String m = t.getMessage();
            throw new ApiException(0, "Could not reach the call gateway." + (m == null || m.length() == 0 ? "" : " (" + m + ")"));
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
