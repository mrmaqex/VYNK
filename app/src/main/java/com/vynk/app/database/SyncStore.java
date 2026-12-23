package com.vynk.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.vynk.app.contacts.Contact;
import com.vynk.app.profiles.Profile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Sync bookkeeping: key/value cursor, contacts, blocks and typing indicators. */
public final class SyncStore {
    private SyncStore() {
    }

    private static SQLiteDatabase db(Context c) {
        return VynkDatabase.db(c);
    }

    // ------------------------------------------------------------------
    // Key / value (sync cursor and other small sync state)
    // ------------------------------------------------------------------
    public static String kvGet(Context c, String key) {
        Cursor cur = db(c).rawQuery("SELECT value FROM kv WHERE key=?", new String[]{key});
        String v = null;
        if (cur.moveToFirst()) v = cur.getString(0);
        cur.close();
        return v;
    }

    public static void kvPut(Context c, String key, String value) {
        ContentValues v = new ContentValues();
        v.put("key", key);
        v.put("value", value);
        db(c).insertWithOnConflict("kv", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static void clearAll(Context c) {
        SQLiteDatabase d = db(c);
        d.delete("kv", null, null);
        d.delete("contacts", null, null);
        d.delete("blocked", null, null);
        d.delete("typing", null, null);
        d.delete("statuses", null, null);
    }

    // ------------------------------------------------------------------
    // Contacts
    // ------------------------------------------------------------------
    public static void replaceContacts(Context c, JSONArray contacts, String myId) {
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            HashSet<String> keep = new HashSet<String>();
            long now = System.currentTimeMillis();
            for (int i = 0; i < contacts.length(); i++) {
                JSONObject o = contacts.optJSONObject(i);
                if (o == null) continue;
                String cid = o.optString("contact_id", null);
                if (cid == null || cid.length() == 0 || cid.equals(myId)) continue;
                keep.add(cid);
                ContentValues v = new ContentValues();
                v.put("contact_id", cid);
                v.put("favorite", o.optBoolean("favorite", false) ? 1 : 0);
                v.put("created_at", now);
                d.insertWithOnConflict("contacts", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            }
            Cursor cur = d.query("contacts", new String[]{"contact_id"}, null, null, null, null, null);
            ArrayList<String> remove = new ArrayList<String>();
            while (cur.moveToNext()) {
                String cid = cur.getString(0);
                if (!keep.contains(cid)) remove.add(cid);
            }
            cur.close();
            for (String cid : remove) d.delete("contacts", "contact_id=?", new String[]{cid});
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public static void upsertContactLocal(Context c, String contactId, boolean favorite) {
        ContentValues v = new ContentValues();
        v.put("contact_id", contactId);
        v.put("favorite", favorite ? 1 : 0);
        v.put("created_at", System.currentTimeMillis());
        db(c).insertWithOnConflict("contacts", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static void setFavoriteLocal(Context c, String contactId, boolean favorite) {
        ContentValues v = new ContentValues();
        v.put("favorite", favorite ? 1 : 0);
        db(c).update("contacts", v, "contact_id=?", new String[]{contactId});
    }

    public static void removeContactLocal(Context c, String contactId) {
        db(c).delete("contacts", "contact_id=?", new String[]{contactId});
    }

    public static boolean isContactLocal(Context c, String contactId) {
        return isContact(c, contactId);
    }

    public static boolean isContact(Context c, String contactId) {
        Cursor cur = db(c).rawQuery("SELECT 1 FROM contacts WHERE contact_id=? LIMIT 1", new String[]{contactId});
        boolean found = cur.moveToFirst();
        cur.close();
        return found;
    }

    public static List<Contact> listContacts(Context c) {
        List<Contact> list = new ArrayList<Contact>();
        Cursor cur = db(c).rawQuery(
                "SELECT ct.contact_id, ct.favorite, p.username, p.display_name, p.avatar_url, p.is_online, p.last_seen_at, p.bio " +
                        "FROM contacts ct LEFT JOIN profiles p ON p.id = ct.contact_id " +
                        "ORDER BY ct.favorite DESC, COALESCE(p.display_name, p.username, '') COLLATE NOCASE ASC", null);
        while (cur.moveToNext()) {
            Contact ct = new Contact();
            ct.id = cur.getString(0);
            ct.favorite = cur.getInt(1) == 1;
            ct.username = cur.isNull(2) ? null : cur.getString(2);
            ct.displayName = cur.isNull(3) ? null : cur.getString(3);
            ct.avatarUrl = cur.isNull(4) ? null : cur.getString(4);
            ct.isOnline = cur.isNull(5) ? null : Boolean.valueOf(cur.getInt(5) == 1);
            ct.lastSeenAt = cur.getLong(6);
            ct.bio = cur.isNull(7) ? null : cur.getString(7);
            list.add(ct);
        }
        cur.close();
        return list;
    }

    // ------------------------------------------------------------------
    // Blocks
    // ------------------------------------------------------------------
    public static void replaceBlocked(Context c, JSONArray blocks) {
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            HashSet<String> keep = new HashSet<String>();
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject o = blocks.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("blocked_id", null);
                if (id == null || id.length() == 0) continue;
                keep.add(id);
                Cursor cur = d.rawQuery("SELECT 1 FROM blocked WHERE user_id=? LIMIT 1", new String[]{id});
                boolean exists = cur.moveToFirst();
                cur.close();
                if (!exists) {
                    ContentValues v = new ContentValues();
                    v.put("user_id", id);
                    v.put("blocked_at", System.currentTimeMillis());
                    d.insert("blocked", null, v);
                }
            }
            Cursor cur = d.query("blocked", new String[]{"user_id"}, null, null, null, null, null);
            ArrayList<String> remove = new ArrayList<String>();
            while (cur.moveToNext()) {
                String id = cur.getString(0);
                if (!keep.contains(id)) remove.add(id);
            }
            cur.close();
            for (String id : remove) d.delete("blocked", "user_id=?", new String[]{id});
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public static void upsertBlockedLocal(Context c, Profile p) {
        ContentValues v = new ContentValues();
        v.put("user_id", p.id);
        v.put("username", p.username);
        v.put("display_name", p.displayName);
        v.put("avatar_url", p.avatarUrl);
        v.put("blocked_at", System.currentTimeMillis());
        db(c).insertWithOnConflict("blocked", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static void removeBlockedLocal(Context c, String userId) {
        db(c).delete("blocked", "user_id=?", new String[]{userId});
    }

    public static boolean isBlockedLocal(Context c, String userId) {
        Cursor cur = db(c).rawQuery("SELECT 1 FROM blocked WHERE user_id=? LIMIT 1", new String[]{userId});
        boolean found = cur.moveToFirst();
        cur.close();
        return found;
    }

    public static List<Profile> listBlocked(Context c) {
        List<Profile> list = new ArrayList<Profile>();
        Cursor cur = db(c).rawQuery(
                "SELECT b.user_id, b.username, b.display_name, b.avatar_url FROM blocked b ORDER BY b.blocked_at DESC", null);
        while (cur.moveToNext()) {
            Profile p = new Profile();
            p.id = cur.getString(0);
            p.username = cur.isNull(1) ? null : cur.getString(1);
            p.displayName = cur.isNull(2) ? null : cur.getString(2);
            p.avatarUrl = cur.isNull(3) ? null : cur.getString(3);
            list.add(p);
        }
        cur.close();
        return list;
    }

    // ------------------------------------------------------------------
    // Typing indicators
    // ------------------------------------------------------------------
    public static void replaceTyping(Context c, JSONArray typing) {
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            d.delete("typing", null, null);
            long now = System.currentTimeMillis();
            for (int i = 0; i < typing.length(); i++) {
                JSONObject o = typing.optJSONObject(i);
                if (o == null) continue;
                ContentValues v = new ContentValues();
                v.put("conversation_id", o.optString("conversation_id", null));
                v.put("user_id", o.optString("user_id", null));
                v.put("updated_at", now);
                d.insertWithOnConflict("typing", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public static List<String> typingUserIds(Context c, String conversationId) {
        List<String> ids = new ArrayList<String>();
        long cutoff = System.currentTimeMillis() - 9000L;
        Cursor cur = db(c).query("typing", new String[]{"user_id"}, "conversation_id=? AND updated_at>?",
                new String[]{conversationId, String.valueOf(cutoff)}, null, null, null);
        while (cur.moveToNext()) ids.add(cur.getString(0));
        cur.close();
        return ids;
    }
}
