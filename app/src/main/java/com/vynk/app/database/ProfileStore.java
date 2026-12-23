package com.vynk.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;

/** Cached profiles (own profile, contacts, search results). */
public final class ProfileStore {
    private ProfileStore() {
    }

    private static SQLiteDatabase db(Context c) {
        return VynkDatabase.db(c);
    }

    private static ContentValues values(Profile p, boolean own) {
        ContentValues v = new ContentValues();
        v.put("id", p.id);
        v.put("username", p.username);
        v.put("display_name", p.displayName);
        v.put("bio", p.bio);
        v.put("avatar_url", p.avatarUrl);
        if (p.isOnline != null) v.put("is_online", p.isOnline.booleanValue() ? 1 : 0);
        else v.putNull("is_online");
        v.put("last_seen_at", p.lastSeenAt);
        v.put("created_at", p.createdAt);
        v.put("is_self", (own || p.isSelf) ? 1 : 0);
        if (own) {
            v.put("privacy_last_seen", p.privacyLastSeen);
            v.put("privacy_online", p.privacyOnline);
            v.put("privacy_profile", p.privacyProfile);
            v.put("privacy_read_receipts", p.privacyReadReceipts ? 1 : 0);
        }
        v.put("updated_at", System.currentTimeMillis());
        return v;
    }

    public static void saveOwn(Context c, Profile p) {
        if (p == null || p.id == null) return;
        p.isSelf = true;
        SQLiteDatabase db = VynkDatabase.db(c);
        db.insertWithOnConflict("profiles", null, values(p, true), SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static void upsertPublic(Context c, Profile p) {
        if (p == null || p.id == null) return;
        Profile existing = get(c, p.id);
        ContentValues v = values(p, false);
        if (existing != null) {
            v.put("is_self", existing.isSelf ? 1 : 0);
            v.put("privacy_last_seen", existing.privacyLastSeen);
            v.put("privacy_online", existing.privacyOnline);
            v.put("privacy_profile", existing.privacyProfile);
            v.put("privacy_read_receipts", existing.privacyReadReceipts ? 1 : 0);
            if (p.isOnline == null && existing.isOnline != null) {
                v.put("is_online", existing.isOnline.booleanValue() ? 1 : 0);
            }
            if (p.lastSeenAt == 0 && existing.lastSeenAt > 0) v.put("last_seen_at", existing.lastSeenAt);
        }
        db(c).insertWithOnConflict("profiles", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static void upsertPublicJson(Context c, JSONObject o) {
        Profile p = Profile.fromPublic(o);
        if (p != null) upsertPublic(c, p);
    }

    public static Profile get(Context c, String id) {
        if (id == null) return null;
        Cursor cur = VynkDatabase.db(c).query("profiles", null, "id=?", new String[]{id}, null, null, null, "1");
        Profile p = null;
        if (cur.moveToFirst()) p = fromCursor(cur);
        cur.close();
        return p;
    }

    public static Profile getOwn(Context c) {
        Cursor cur = VynkDatabase.db(c).query("profiles", null, "is_self=1", null, null, null, "updated_at DESC", "1");
        Profile p = null;
        if (cur.moveToFirst()) p = fromCursor(cur);
        cur.close();
        return p;
    }

    private static Profile fromCursor(Cursor c) {
        Profile p = new Profile();
        p.id = c.getString(c.getColumnIndexOrThrow("id"));
        p.username = c.getString(c.getColumnIndexOrThrow("username"));
        p.displayName = c.getString(c.getColumnIndexOrThrow("display_name"));
        p.bio = c.getString(c.getColumnIndexOrThrow("bio"));
        p.avatarUrl = c.getString(c.getColumnIndexOrThrow("avatar_url"));
        int io = c.getColumnIndexOrThrow("is_online");
        p.isOnline = c.isNull(io) ? null : Boolean.valueOf(c.getInt(io) == 1);
        p.lastSeenAt = c.getLong(c.getColumnIndexOrThrow("last_seen_at"));
        p.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        p.isSelf = c.getInt(c.getColumnIndexOrThrow("is_self")) == 1;
        p.privacyLastSeen = c.getString(c.getColumnIndexOrThrow("privacy_last_seen"));
        p.privacyOnline = c.getString(c.getColumnIndexOrThrow("privacy_online"));
        p.privacyProfile = c.getString(c.getColumnIndexOrThrow("privacy_profile"));
        int prr = c.getColumnIndexOrThrow("privacy_read_receipts");
        p.privacyReadReceipts = c.isNull(prr) || c.getInt(prr) == 1;
        return p;
    }

    public static String name(Context c, String id) {
        Profile p = get(c, id);
        return p == null ? "Vynk user" : p.nameOrUsername();
    }

    public static String avatar(Context c, String id) {
        Profile p = get(c, id);
        return p == null ? null : p.avatarUrl;
    }

    public static void setPresence(Context c, String id, Boolean online, long lastSeen) {
        if (id == null) return;
        ContentValues v = new ContentValues();
        if (online != null) v.put("is_online", online.booleanValue() ? 1 : 0);
        if (lastSeen > 0) v.put("last_seen_at", lastSeen);
        if (v.size() > 0) VynkDatabase.db(c).update("profiles", v, "id=?", new String[]{id});
    }

    /** Downloads public profiles for the given user ids and caches them. */
    public static void refreshProfiles(Context c, Collection<String> ids) {
        if (ids == null || ids.isEmpty()) return;
        ArrayList<String> unique = new ArrayList<String>();
        for (String id : ids) {
            if (id != null && id.length() > 0 && !unique.contains(id)) unique.add(id);
        }
        int index = 0;
        while (index < unique.size()) {
            StringBuilder in = new StringBuilder();
            int end = Math.min(unique.size(), index + 80);
            for (int i = index; i < end; i++) {
                if (in.length() > 0) in.append(",");
                in.append(unique.get(i));
            }
            try {
                JSONArray arr = VynkApi.select("public_profiles?id=in.(" + in.toString() + ")&select=*");
                for (int i = 0; i < arr.length(); i++) {
                    upsertPublicJson(c, arr.optJSONObject(i));
                }
            } catch (Throwable ignored) {
            }
            index = end;
        }
    }

    public static void clearAll(Context c) {
        VynkDatabase.db(c).delete("profiles", null, null);
    }
}
