package com.vynk.app.auth;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.vynk.app.networking.ApiClient;
import com.vynk.app.networking.ApiException;
import com.vynk.app.networking.ApiResponse;
import com.vynk.app.networking.SupabaseConfig;
import com.vynk.app.util.Prefs;

import org.json.JSONObject;

/** Account, session and token handling on top of the Supabase Auth REST API. */
public final class AuthManager {
    public static final String ACTION_SESSION_EXPIRED = "com.vynk.app.ACTION_SESSION_EXPIRED";

    private static AuthManager instance;
    private final Context ctx;
    private Session session;

    public static class SignUpResult {
        public Session session;
        public boolean needsEmailConfirmation;
        public String email;
    }

    private AuthManager(Context context) {
        this.ctx = context.getApplicationContext();
        loadFromPrefs();
    }

    public static synchronized AuthManager get() {
        if (instance == null) {
            throw new IllegalStateException("AuthManager.init() was not called");
        }
        return instance;
    }

    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new AuthManager(context);
        }
    }

    public Context context() {
        return ctx;
    }

    public synchronized void loadFromPrefs() {
        SharedPreferences p = Prefs.session(ctx);
        String token = p.getString("access_token", null);
        if (token == null || token.length() == 0) {
            session = null;
            return;
        }
        Session s = new Session();
        s.accessToken = token;
        s.refreshToken = p.getString("refresh_token", null);
        s.expiresAt = p.getLong("expires_at", 0L);
        s.userId = p.getString("user_id", null);
        s.email = p.getString("email", null);
        s.username = p.getString("username", null);
        s.displayName = p.getString("display_name", null);
        session = s;
    }

    public synchronized Session getSession() {
        return session;
    }

    public synchronized boolean isLoggedIn() {
        return session != null && session.accessToken != null;
    }

    public synchronized String userId() {
        return session == null ? null : session.userId;
    }

    private void saveFromJson(JSONObject json) throws Exception {
        Session s = new Session();
        s.accessToken = json.getString("access_token");
        s.refreshToken = json.optString("refresh_token", null);
        long expiresAt = json.optLong("expires_at", 0L);
        if (expiresAt == 0L) {
            long expiresIn = json.optLong("expires_in", 3600L);
            expiresAt = System.currentTimeMillis() / 1000L + expiresIn;
        }
        s.expiresAt = expiresAt;
        JSONObject user = json.optJSONObject("user");
        if (user != null) {
            s.userId = user.optString("id", null);
            s.email = user.optString("email", null);
            JSONObject meta = user.optJSONObject("user_metadata");
            if (meta != null) {
                s.username = meta.optString("username", null);
                s.displayName = meta.optString("display_name", null);
            }
        }
        if (s.username == null && session != null && s.userId != null && s.userId.equals(session.userId)) {
            s.username = session.username;
            s.displayName = session.displayName;
        }
        synchronized (this) {
            this.session = s;
            Prefs.putSession(ctx, s.accessToken, s.refreshToken, s.expiresAt, s.userId, s.email, s.username, s.displayName);
        }
    }

    public synchronized void updateCachedProfile(String username, String displayName) {
        if (session == null) return;
        if (username != null) session.username = username;
        if (displayName != null) session.displayName = displayName;
        Prefs.putSession(ctx, session.accessToken, session.refreshToken, session.expiresAt, session.userId, session.email, session.username, session.displayName);
    }

    /** Returns a valid access token, refreshing it first when it is about to expire. */
    public synchronized String tokenForRequest() {
        if (session == null) return null;
        if (session.isExpiredSoon() && session.refreshToken != null) {
            refreshBlocking();
        }
        return session == null ? null : session.accessToken;
    }

    public synchronized boolean forceRefresh() {
        if (session == null || session.refreshToken == null) return false;
        return refreshBlocking();
    }

    private boolean refreshBlocking() {
        String refresh;
        synchronized (this) {
            if (session == null || session.refreshToken == null) return false;
            refresh = session.refreshToken;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("refresh_token", refresh);
            ApiResponse r = ApiClient.request("POST", "/auth/v1/token?grant_type=refresh_token", body.toString(), false, null, null);
            if (!r.ok()) return false;
            JSONObject json = new JSONObject(r.text());
            if (!json.has("access_token")) return false;
            saveFromJson(json);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public void handleSessionExpired() {
        boolean hadSession;
        synchronized (this) {
            hadSession = session != null;
            session = null;
        }
        Prefs.clearSession(ctx);
        try {
            Intent i = new Intent(ACTION_SESSION_EXPIRED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Blocking auth calls (run them with Task.run)
    // ------------------------------------------------------------------

    public Session login(String email, String password) throws Exception {
        JSONObject body = new JSONObject();
        body.put("email", email);
        body.put("password", password);
        ApiResponse r = ApiClient.request("POST", "/auth/v1/token?grant_type=password", body.toString(), false, null, null);
        if (!r.ok()) throw new ApiException(r.code, extractError(r));
        JSONObject json = new JSONObject(r.text());
        saveFromJson(json);
        return getSession();
    }

    public SignUpResult signUp(String email, String username, String displayName, String password) throws Exception {
        JSONObject data = new JSONObject();
        data.put("username", username);
        data.put("display_name", displayName);
        JSONObject body = new JSONObject();
        body.put("email", email);
        body.put("password", password);
        body.put("data", data);
        ApiResponse r = ApiClient.request("POST", "/auth/v1/signup", body.toString(), false, null, null);
        if (!r.ok()) throw new ApiException(r.code, extractError(r));
        JSONObject json = new JSONObject(r.text());
        SignUpResult res = new SignUpResult();
        res.email = email;
        if (json.has("access_token") && json.optString("access_token", "").length() > 0) {
            saveFromJson(json);
            res.session = getSession();
            res.needsEmailConfirmation = false;
        } else {
            res.needsEmailConfirmation = true;
        }
        return res;
    }

    public void logoutBlocking() {
        String token;
        synchronized (this) {
            token = session == null ? null : session.accessToken;
            session = null;
        }
        Prefs.clearSession(ctx);
        if (token != null) {
            try {
                ApiClient.execute("POST", "/auth/v1/logout", "{}", false, null, "application/json", tokenHeader(token));
            } catch (Throwable ignored) {
            }
        }
    }

    private java.util.Map<String, String> tokenHeader(String token) {
        java.util.HashMap<String, String> m = new java.util.HashMap<String, String>();
        m.put("Authorization", "Bearer " + token);
        return m;
    }

    public void recover(String email) throws Exception {
        JSONObject body = new JSONObject();
        body.put("email", email);
        ApiResponse r = ApiClient.request("POST", "/auth/v1/recover", body.toString(), false, null, null);
        if (!r.ok()) throw new ApiException(r.code, extractError(r));
    }

    /** Completes password recovery with the email code ({{ .Token }} in the Reset Password template). */
    public Session completeRecovery(String email, String code, String newPassword) throws Exception {
        JSONObject body = new JSONObject();
        body.put("type", "recovery");
        body.put("email", email);
        body.put("token", code);
        ApiResponse r = ApiClient.request("POST", "/auth/v1/verify", body.toString(), false, null, null);
        if (!r.ok()) throw new ApiException(r.code, extractError(r));
        JSONObject json = new JSONObject(r.text());
        saveFromJson(json);
        changePassword(newPassword);
        return getSession();
    }

    public void changePassword(String newPassword) throws Exception {
        JSONObject body = new JSONObject();
        body.put("password", newPassword);
        ApiResponse r = ApiClient.request("PUT", "/auth/v1/user", body.toString(), true, null, null);
        if (!r.ok()) throw new ApiException(r.code, extractError(r));
    }

    public static String extractError(ApiResponse r) {
        if (r == null) return "Request failed";
        if (r.networkError) return r.error == null ? "Network error" : r.error;
        String text = r.text();
        try {
            JSONObject j = new JSONObject(text);
            String[] keys = {"msg", "message", "error_description", "error", "hint"};
            for (String k : keys) {
                String v = j.optString(k, "");
                if (v.length() > 0) {
                    String code = j.optString("error_code", "");
                    if (code.length() > 0 && !v.contains(code)) return v + " (" + code + ")";
                    return v;
                }
            }
        } catch (Throwable ignored) {
        }
        if (text != null && text.length() > 0 && text.length() < 300) return text;
        return "HTTP " + r.code;
    }
}
