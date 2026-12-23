package com.vynk.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.vynk.app.calling.Call;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Cache of call records and their signaling state. */
public final class CallStore {
    private CallStore() {
    }

    private static SQLiteDatabase db(Context c) {
        return VynkDatabase.db(c);
    }

    public static Call upsert(Context c, JSONObject o) {
        Call call = Call.fromJson(o);
        if (call == null || call.id == null) return null;
        ContentValues v = new ContentValues();
        v.put("id", call.id);
        v.put("caller_id", call.callerId);
        v.put("callee_id", call.calleeId);
        v.put("kind", call.kind);
        v.put("status", call.status);
        v.put("relay", call.relayJson);
        v.put("created_at", call.createdAt);
        v.put("answered_at", call.answeredAt);
        v.put("ended_at", call.endedAt);
        v.put("end_reason", call.endReason);
        v.put("updated_at", call.updatedAt);
        db(c).insertWithOnConflict("calls", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        return call;
    }

    public static Call get(Context c, String id) {
        if (id == null) return null;
        Cursor cur = db(c).query("calls", null, "id=?", new String[]{id}, null, null, null, "1");
        Call call = null;
        if (cur.moveToFirst()) call = fromCursor(cur);
        cur.close();
        return call;
    }

    public static List<Call> recent(Context c, int limit) {
        List<Call> list = new ArrayList<Call>();
        Cursor cur = db(c).query("calls", null, null, null, null, null, "created_at DESC", String.valueOf(limit));
        while (cur.moveToNext()) list.add(fromCursor(cur));
        cur.close();
        return list;
    }

    private static Call fromCursor(Cursor c) {
        Call call = new Call();
        call.id = c.getString(c.getColumnIndexOrThrow("id"));
        call.callerId = c.getString(c.getColumnIndexOrThrow("caller_id"));
        call.calleeId = c.getString(c.getColumnIndexOrThrow("callee_id"));
        call.kind = c.getString(c.getColumnIndexOrThrow("kind"));
        call.status = c.getString(c.getColumnIndexOrThrow("status"));
        call.relayJson = c.getString(c.getColumnIndexOrThrow("relay"));
        call.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        call.answeredAt = c.getLong(c.getColumnIndexOrThrow("answered_at"));
        call.endedAt = c.getLong(c.getColumnIndexOrThrow("ended_at"));
        call.endReason = c.getString(c.getColumnIndexOrThrow("end_reason"));
        call.updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"));
        return call;
    }

    public static void clearAll(Context c) {
        db(c).delete("calls", null, null);
    }
}
