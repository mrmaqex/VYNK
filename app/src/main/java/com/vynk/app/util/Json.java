package com.vynk.app.util;

import org.json.JSONObject;

/** Null-safe JSON helpers. */
public final class Json {
    private Json() {
    }

    public static String str(JSONObject o, String k) {
        if (o == null || !o.has(k) || o.isNull(k)) return null;
        return o.optString(k, null);
    }

    public static long ts(JSONObject o, String k) {
        String s = str(o, k);
        return s == null ? 0L : TimeUtils.parseIso(s);
    }

    public static boolean bool(JSONObject o, String k, boolean def) {
        if (o == null || !o.has(k) || o.isNull(k)) return def;
        return o.optBoolean(k, def);
    }

    public static Boolean boolObj(JSONObject o, String k) {
        if (o == null || !o.has(k) || o.isNull(k)) return null;
        return Boolean.valueOf(o.optBoolean(k));
    }

    public static int integer(JSONObject o, String k, int def) {
        if (o == null || !o.has(k) || o.isNull(k)) return def;
        return o.optInt(k, def);
    }

    public static long lng(JSONObject o, String k, long def) {
        if (o == null || !o.has(k) || o.isNull(k)) return def;
        return o.optLong(k, def);
    }

    public static JSONObject obj(JSONObject o, String k) {
        if (o == null || !o.has(k) || o.isNull(k)) return null;
        return o.optJSONObject(k);
    }
}
