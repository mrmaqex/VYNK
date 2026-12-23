package com.vynk.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.vynk.app.status.Status;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Cache of 24-hour status updates. */
public final class StatusStore {
    private StatusStore() {
    }

    private static SQLiteDatabase db(Context c) {
        return VynkDatabase.db(c);
    }

    public static void replaceFromServer(Context c, JSONArray statuses, Set<String> viewedIds) {
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            HashSet<String> keep = new HashSet<String>();
            for (int i = 0; i < statuses.length(); i++) {
                JSONObject o = statuses.optJSONObject(i);
                if (o == null) continue;
                ContentValues v = fromStatus(Status.fromJson(o), viewedIds != null && viewedIds.contains(o.optString("id")));
                d.insertWithOnConflict("statuses", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                keep.add(o.optString("id"));
            }
            Cursor cur = d.query("statuses", new String[]{"id"}, null, null, null, null, null);
            ArrayList<String> remove = new ArrayList<String>();
            while (cur.moveToNext()) {
                if (!keep.contains(cur.getString(0))) remove.add(cur.getString(0));
            }
            cur.close();
            for (String id : remove) d.delete("statuses", "id=?", new String[]{id});
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    private static ContentValues fromStatus(Status s, boolean viewed) {
        ContentValues v = new ContentValues();
        v.put("id", s.id);
        v.put("user_id", s.userId);
        v.put("kind", s.kind);
        v.put("body", s.body);
        v.put("caption", s.caption);
        v.put("background", s.background);
        v.put("media_path", s.mediaPath);
        v.put("media_mime", s.mediaMime);
        v.put("thumb_path", s.thumbPath);
        v.put("privacy", s.privacy);
        v.put("created_at", s.createdAt);
        v.put("expires_at", s.expiresAt);
        v.put("viewed", viewed || s.viewed ? 1 : 0);
        return v;
    }

    public static void upsertLocal(Context c, Status s) {
        if (s == null || s.id == null) return;
        db(c).insertWithOnConflict("statuses", null, fromStatus(s, s.viewed), SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static List<Status> listActive(Context c) {
        List<Status> list = new ArrayList<Status>();
        long now = System.currentTimeMillis();
        Cursor cur = db(c).query("statuses", null, "expires_at>?", new String[]{String.valueOf(now)}, null, null, "created_at ASC");
        while (cur.moveToNext()) list.add(fromCursor(cur));
        cur.close();
        return list;
    }

    public static Status get(Context c, String id) {
        Cursor cur = db(c).query("statuses", null, "id=?", new String[]{id}, null, null, null, "1");
        Status s = null;
        if (cur.moveToFirst()) s = fromCursor(cur);
        cur.close();
        return s;
    }

    private static Status fromCursor(Cursor c) {
        Status s = new Status();
        s.id = c.getString(c.getColumnIndexOrThrow("id"));
        s.userId = c.getString(c.getColumnIndexOrThrow("user_id"));
        s.kind = c.getString(c.getColumnIndexOrThrow("kind"));
        s.body = c.getString(c.getColumnIndexOrThrow("body"));
        s.caption = c.getString(c.getColumnIndexOrThrow("caption"));
        s.background = c.getString(c.getColumnIndexOrThrow("background"));
        s.mediaPath = c.getString(c.getColumnIndexOrThrow("media_path"));
        s.mediaMime = c.getString(c.getColumnIndexOrThrow("media_mime"));
        s.thumbPath = c.getString(c.getColumnIndexOrThrow("thumb_path"));
        s.privacy = c.getString(c.getColumnIndexOrThrow("privacy"));
        s.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        s.expiresAt = c.getLong(c.getColumnIndexOrThrow("expires_at"));
        s.viewed = c.getInt(c.getColumnIndexOrThrow("viewed")) == 1;
        return s;
    }

    public static void markViewed(Context c, String statusId) {
        ContentValues v = new ContentValues();
        v.put("viewed", 1);
        db(c).update("statuses", v, "id=?", new String[]{statusId});
    }

    public static void deleteLocal(Context c, String statusId) {
        db(c).delete("statuses", "id=?", new String[]{statusId});
    }

    public static void purgeExpired(Context c) {
        db(c).delete("statuses", "expires_at<=?", new String[]{String.valueOf(System.currentTimeMillis())});
    }

    public static void clearAll(Context c) {
        db(c).delete("statuses", null, null);
    }
}
