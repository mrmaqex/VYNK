package com.vynk.app.auth;

/** Logged-in session data kept in SharedPreferences. */
public class Session {
    public String accessToken;
    public String refreshToken;
    public long expiresAt; // epoch seconds
    public String userId;
    public String email;
    public String username;
    public String displayName;

    public boolean isExpiredSoon() {
        return System.currentTimeMillis() / 1000L + 60L >= expiresAt;
    }
}
