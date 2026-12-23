package com.vynk.app.networking;

import android.os.Build;

import com.vynk.app.auth.AuthManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Small HTTPS client built on HttpURLConnection.
 * Works from Android 2.2 (API 8) to Android 5.1 (API 22) and uses only GET/POST/PUT/DELETE.
 */
public final class ApiClient {
    public static final int CONNECT_TIMEOUT = 15000;
    public static final int READ_TIMEOUT = 30000;

    private ApiClient() {
    }

    public static ApiResponse request(String method, String path, String jsonBody, boolean auth,
                                      byte[] rawBody, String contentType) {
        return request(method, path, jsonBody, auth, rawBody, contentType, null);
    }

    public static ApiResponse request(String method, String path, String jsonBody, boolean auth,
                                      byte[] rawBody, String contentType, Map<String, String> extraHeaders) {
        ApiResponse r = execute(method, path, jsonBody, auth, rawBody, contentType, extraHeaders);
        if (r.code == 401 && auth) {
            boolean refreshed = AuthManager.get().forceRefresh();
            if (refreshed) {
                r = execute(method, path, jsonBody, auth, rawBody, contentType, extraHeaders);
            } else {
                AuthManager.get().handleSessionExpired();
            }
        }
        return r;
    }

    public static ApiResponse execute(String method, String path, String jsonBody, boolean auth,
                                       byte[] rawBody, String contentType, Map<String, String> extraHeaders) {
        ApiResponse out = new ApiResponse();
        if (SupabaseConfig.needsLegacyGateway()) {
            out.networkError = true;
            out.code = 0;
            out.error = "Android 2.2 - 4.4 needs the VYNK HTTPS gateway. This build has no gateway address (VYNK_GATEWAY_URL). See README.";
            return out;
        }
        HttpURLConnection conn = null;
        try {
            String base = SupabaseConfig.baseUrl();
            if (base.length() == 0) {
                out.networkError = true;
                out.code = 0;
                out.error = "Backend is not configured.";
                return out;
            }
            URL url = new URL(base + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("apikey", SupabaseConfig.anonKey());
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("X-Client-Info", "vynk-android/0.1.0");
            if (auth) {
                String token = AuthManager.get().tokenForRequest();
                if (token != null && token.length() > 0) {
                    conn.setRequestProperty("Authorization", "Bearer " + token);
                }
            }
            if (extraHeaders != null) {
                for (Map.Entry<String, String> e : extraHeaders.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            if (conn instanceof HttpsURLConnection) {
                HttpsURLConnection https = (HttpsURLConnection) conn;
                if (Build.VERSION.SDK_INT >= 16 && Build.VERSION.SDK_INT < 21) {
                    SSLSocketFactory factory = Tls12SocketFactory.create();
                    if (factory != null) https.setSSLSocketFactory(factory);
                }
            }
            byte[] payload = rawBody;
            if (payload == null && jsonBody != null) {
                payload = jsonBody.getBytes("UTF-8");
            }
            if (payload != null) {
                conn.setDoOutput(true);
                if (rawBody != null) {
                    conn.setRequestProperty("Content-Type", contentType != null ? contentType : "application/octet-stream");
                } else {
                    conn.setRequestProperty("Content-Type", contentType != null ? contentType : "application/json; charset=utf-8");
                }
                conn.setFixedLengthStreamingMode(payload.length);
                OutputStream os = conn.getOutputStream();
                os.write(payload);
                os.flush();
                os.close();
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            byte[] bytes = readAll(is);
            out.code = code;
            out.bytes = bytes;
            out.body = bytes == null ? "" : new String(bytes, "UTF-8");
            if (code >= 400) {
                out.error = out.body;
            }
            return out;
        } catch (Throwable t) {
            android.util.Log.w("VynkApi", "Request failed: " + method + " " + path, t);
            out.networkError = true;
            out.code = 0;
            String msg = t.getMessage();
            String cls = t.getClass().getName();
            if (cls.indexOf("ssl") >= 0 || cls.indexOf("SSL") >= 0 || cls.indexOf("Certificate") >= 0 || cls.indexOf("certificate") >= 0) {
                out.error = "Secure connection failed. Check the device date and time. On Android 4.4 and older, the VYNK HTTPS gateway must be configured.";
            } else if (msg == null || msg.length() == 0) {
                out.error = "Network error. Check your connection and try again.";
            } else {
                out.error = "Network error: " + msg;
            }
            return out;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public static byte[] readAll(InputStream is) throws IOException {
        if (is == null) return new byte[0];
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        is.close();
        return bos.toByteArray();
    }
}
