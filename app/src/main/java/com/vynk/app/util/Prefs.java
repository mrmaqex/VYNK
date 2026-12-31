package com.vynk.app.util;

import android.content.Context;
import android.content.SharedPreferences;

/** SharedPreferences wrapper for settings and session information. */
public final class Prefs {
    private static final String SETTINGS = "vynk_prefs";
    private static final String SESSION = "vynk_session";
    private static final String DRAFTS = "vynk_drafts";

    public static final String KEY_THEME = "theme";
    public static final String KEY_WALLPAPER = "wallpaper";
    public static final String KEY_NOTIF_SOUND = "notif_sound";
    public static final String KEY_NOTIF_VIBRATE = "notif_vibrate";
    public static final String KEY_NOTIF_PREVIEW = "notif_preview";
    public static final String KEY_SYNC_INTERVAL = "sync_interval";
    public static final String KEY_SYNC_ENABLED = "sync_enabled";
    public static final String KEY_DEFAULT_STATUS_PRIVACY = "status_privacy";

    private Prefs() {
    }

    public static SharedPreferences settings(Context c) {
        return c.getApplicationContext().getSharedPreferences(SETTINGS, Context.MODE_PRIVATE);
    }

    public static SharedPreferences session(Context c) {
        return c.getApplicationContext().getSharedPreferences(SESSION, Context.MODE_PRIVATE);
    }

    public static boolean isDark(Context c) {
        return !"light".equals(settings(c).getString(KEY_THEME, "dark"));
    }

    public static void setDark(Context c, boolean dark) {
        settings(c).edit().putString(KEY_THEME, dark ? "dark" : "light").commit();
    }

    public static int getWallpaper(Context c) {
        return settings(c).getInt(KEY_WALLPAPER, 0);
    }

    public static void setWallpaper(Context c, int value) {
        settings(c).edit().putInt(KEY_WALLPAPER, value).commit();
    }

    public static boolean notifSound(Context c) {
        return settings(c).getBoolean(KEY_NOTIF_SOUND, true);
    }

    public static boolean notifVibrate(Context c) {
        return settings(c).getBoolean(KEY_NOTIF_VIBRATE, true);
    }

    public static boolean notifPreview(Context c) {
        return settings(c).getBoolean(KEY_NOTIF_PREVIEW, true);
    }

    public static int syncIntervalSeconds(Context c) {
        int v = settings(c).getInt(KEY_SYNC_INTERVAL, 8);
        if (v < 5) v = 5;
        if (v > 60) v = 60;
        return v;
    }

    public static boolean syncEnabled(Context c) {
        return settings(c).getBoolean(KEY_SYNC_ENABLED, true);
    }

    public static String defaultStatusPrivacy(Context c) {
        return settings(c).getString(KEY_DEFAULT_STATUS_PRIVACY, "contacts");
    }

    public static void setDefaultStatusPrivacy(Context c, String privacy) {
        settings(c).edit().putString(KEY_DEFAULT_STATUS_PRIVACY, privacy).commit();
    }

    public static void putSession(Context c, String accessToken, String refreshToken, long expiresAt,
                                  String userId, String email, String username, String displayName) {
        session(c).edit()
                .putString("access_token", accessToken)
                .putString("refresh_token", refreshToken)
                .putLong("expires_at", expiresAt)
                .putString("user_id", userId)
                .putString("email", email)
                .putString("username", username)
                .putString("display_name", displayName)
                .commit();
    }

    public static void clearSession(Context c) {
        session(c).edit().clear().commit();
    }

    /** Unsent text per conversation, kept when the user leaves a chat. */
    public static String getDraft(Context c, String conversationId) {
        if (conversationId == null || conversationId.length() == 0) return "";
        String d = drafts(c).getString("d_" + conversationId, "");
        return d == null ? "" : d;
    }

    public static void setDraft(Context c, String conversationId, String text) {
        if (conversationId == null || conversationId.length() == 0) return;
        SharedPreferences.Editor e = drafts(c).edit();
        if (text == null || text.length() == 0) e.remove("d_" + conversationId);
        else e.putString("d_" + conversationId, text);
        e.commit();
    }

    /** Removes every saved draft (used on logout and account switch). */
    public static void clearDrafts(Context c) {
        drafts(c).edit().clear().commit();
    }

    private static SharedPreferences drafts(Context c) {
        return c.getApplicationContext().getSharedPreferences(DRAFTS, Context.MODE_PRIVATE);
    }
}
