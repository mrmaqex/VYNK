package com.vynk.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.vynk.app.messaging.Conversation;
import com.vynk.app.messaging.Message;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Local conversation cache and per-user settings. */
public final class ConversationStore {
    private ConversationStore() {
    }

    public static void upsertFromSync(Context c, JSONObject o) {
        Conversation n = Conversation.fromSync(o);
        if (n.id == null) return;
        Conversation existing = get(c, n.id);
        ContentValues v = new ContentValues();
        v.put("id", n.id);
        v.put("type", n.type);
        v.put("name", n.name);
        v.put("description", n.description);
        v.put("avatar_url", n.avatarUrl);
        v.put("created_by", n.createdBy);
        v.put("peer_id", n.peerId);
        v.put("role", n.role);
        v.put("members_count", n.membersCount);
        v.put("muted", n.muted ? 1 : 0);
        v.put("pinned", n.pinned ? 1 : 0);
        v.put("archived", n.archived ? 1 : 0);
        v.put("marked_unread", n.markedUnread ? 1 : 0);
        v.put("unread_count", n.unreadCount);
        v.put("joined_at", n.joinedAt);
        v.put("last_read_at", n.lastReadAt);
        v.put("updated_at", n.updatedAt);
        boolean useServerPreview = existing == null || n.lastMessageAt >= existing.lastMessageAt || n.lastMessageId != null;
        if (useServerPreview) {
            v.put("last_message_id", n.lastMessageId);
            v.put("last_message_sender_id", n.lastMessageSenderId);
            v.put("last_message_kind", n.lastMessageKind);
            v.put("last_message_body", n.lastMessageBody);
            v.put("last_message_media_name", n.lastMessageMediaName);
            v.put("last_message_duration", n.lastMessageDuration);
            if (n.lastMessageAt > 0) v.put("last_message_at", n.lastMessageAt);
        }
        if (existing != null) {
            db(c).update("conversations", v, "id=?", new String[]{n.id});
        } else {
            db(c).insert("conversations", null, v);
        }
    }

    public static Conversation get(Context c, String id) {
        if (id == null) return null;
        Cursor cur = db(c).query("conversations", Conversation.COLUMNS, "id=?", new String[]{id}, null, null, null, "1");
        Conversation conv = null;
        if (cur.moveToFirst()) conv = Conversation.fromCursor(cur);
        cur.close();
        return conv;
    }

    public static List<Conversation> list(Context c, boolean archived) {
        List<Conversation> list = new ArrayList<Conversation>();
        Cursor cur = db(c).query("conversations", Conversation.COLUMNS, "archived=?", new String[]{archived ? "1" : "0"},
                null, null, "pinned DESC, CASE WHEN last_message_at > 0 THEN last_message_at ELSE updated_at END DESC", null);
        while (cur.moveToNext()) list.add(Conversation.fromCursor(cur));
        cur.close();
        return list;
    }

    public static int archivedCount(Context c) {
        Cursor cur = db(c).rawQuery("SELECT COUNT(*) FROM conversations WHERE archived=1", null);
        int n = 0;
        if (cur.moveToFirst()) n = cur.getInt(0);
        cur.close();
        return n;
    }

    public static int totalUnread(Context c) {
        Cursor cur = db(c).rawQuery("SELECT COALESCE(SUM(unread_count),0) FROM conversations WHERE archived=0 AND muted=0", null);
        int n = 0;
        if (cur.moveToFirst()) n = cur.getInt(0);
        cur.close();
        return n;
    }

    public static void setFlagsLocal(Context c, String id, Boolean muted, Boolean pinned, Boolean archived, Boolean markedUnread) {
        ContentValues v = new ContentValues();
        if (muted != null) v.put("muted", muted.booleanValue() ? 1 : 0);
        if (pinned != null) v.put("pinned", pinned.booleanValue() ? 1 : 0);
        if (archived != null) v.put("archived", archived.booleanValue() ? 1 : 0);
        if (markedUnread != null) v.put("marked_unread", markedUnread.booleanValue() ? 1 : 0);
        if (v.size() > 0) db(c).update("conversations", v, "id=?", new String[]{id});
    }

    public static void updateGroupLocal(Context c, String id, String name, String description, String avatarUrl) {
        ContentValues v = new ContentValues();
        if (name != null) v.put("name", name);
        if (description != null) v.put("description", description);
        if (avatarUrl != null) v.put("avatar_url", avatarUrl);
        if (v.size() > 0) db(c).update("conversations", v, "id=?", new String[]{id});
    }

    public static void clearUnreadLocal(Context c, String id) {
        ContentValues v = new ContentValues();
        v.put("unread_count", 0);
        v.put("marked_unread", 0);
        db(c).update("conversations", v, "id=?", new String[]{id});
    }

    public static void touchLastMessage(Context c, String convId, Message m) {
        if (convId == null || m == null) return;
        ContentValues v = new ContentValues();
        v.put("last_message_id", m.id);
        v.put("last_message_sender_id", m.senderId);
        v.put("last_message_kind", m.kind);
        v.put("last_message_body", m.body);
        v.put("last_message_media_name", m.mediaName);
        v.put("last_message_duration", m.mediaDurationMs);
        v.put("last_message_at", m.createdAt);
        db(c).update("conversations", v, "id=?", new String[]{convId});
    }

    public static void deleteLocal(Context c, String id) {
        SQLiteDatabase d = db(c);
        d.delete("messages", "conversation_id=?", new String[]{id});
        d.delete("typing", "conversation_id=?", new String[]{id});
        d.delete("conversations", "id=?", new String[]{id});
    }

    public static void clearAll(Context c) {
        SQLiteDatabase d = db(c);
        d.delete("conversations", null, null);
        d.delete("messages", null, null);
        d.delete("typing", null, null);
        d.delete("calls", null, null);
    }

    private static SQLiteDatabase db(Context c) {
        return VynkDatabase.db(c);
    }
}
