package com.vynk.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.messaging.Message;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Message cache and offline outbox storage. */
public final class MessageStore {
    private MessageStore() {
    }

    private static SQLiteDatabase db(Context c) {
        return VynkDatabase.db(c);
    }

    private static ContentValues serverValues(Message m) {
        ContentValues v = new ContentValues();
        v.put("id", m.id);
        v.put("client_uuid", m.clientUuid);
        v.put("conversation_id", m.conversationId);
        v.put("sender_id", m.senderId);
        v.put("kind", m.kind);
        v.put("body", m.body);
        v.put("reply_to_id", m.replyToId);
        v.put("media_path", m.mediaPath);
        v.put("media_mime", m.mediaMime);
        v.put("media_size", m.mediaSize);
        v.put("media_name", m.mediaName);
        v.put("media_duration_ms", m.mediaDurationMs);
        v.put("media_width", m.mediaWidth);
        v.put("media_height", m.mediaHeight);
        v.put("thumb_path", m.thumbPath);
        v.put("edited_at", m.editedAt);
        v.put("deleted_at", m.deletedAt);
        v.put("created_at", m.createdAt);
        v.put("updated_at", m.updatedAt);
        return v;
    }

    /** Saves or updates a message row that came from the server. */
    public static void upsertServer(Context c, JSONObject o) {
        Message m = Message.fromServer(o);
        if (m.clientUuid == null && m.id == null) return;
        Message existing = null;
        if (m.clientUuid != null) existing = getByClientUuid(c, m.clientUuid);
        if (existing == null && m.id != null) existing = getById(c, m.id);
        String myId = AuthManager.get().userId();
        ContentValues v = serverValues(m);
        if (existing != null) {
            if (existing.localMediaPath != null) v.put("local_media_path", existing.localMediaPath);
            v.put("receipt_delivered", existing.receiptDelivered ? 1 : 0);
            v.put("receipt_read", existing.receiptRead ? 1 : 0);
            String status = existing.status;
            if (m.isMine(myId)) {
                if (Message.STATUS_PENDING.equals(status) || Message.STATUS_SENDING.equals(status) || Message.STATUS_FAILED.equals(status)) {
                    status = Message.STATUS_SENT;
                }
            } else {
                status = Message.STATUS_SENT;
            }
            v.put("status", status);
            v.put("error", (String) null);
            db(c).update("messages", v, "local_id=?", new String[]{String.valueOf(existing.localId)});
        } else {
            v.put("status", Message.STATUS_SENT);
            v.put("receipt_delivered", 0);
            v.put("receipt_read", 0);
            db(c).insert("messages", null, v);
        }
    }

    /** Stores a new outgoing message in the offline queue. */
    public static Message insertPending(Context c, String conversationId, String senderId, String kind, String body,
                                        String replyToId, String mediaPath, String mediaMime, long mediaSize,
                                        String mediaName, int durationMs, int width, int height, String thumbPath,
                                        String localMediaPath) {
        Message m = new Message();
        m.clientUuid = UUID.randomUUID().toString();
        m.conversationId = conversationId;
        m.senderId = senderId;
        m.kind = kind;
        m.body = body;
        m.replyToId = replyToId;
        m.mediaPath = mediaPath;
        m.mediaMime = mediaMime;
        m.mediaSize = mediaSize;
        m.mediaName = mediaName;
        m.mediaDurationMs = durationMs;
        m.mediaWidth = width;
        m.mediaHeight = height;
        m.thumbPath = thumbPath;
        m.localMediaPath = localMediaPath;
        long now = System.currentTimeMillis();
        m.createdAt = now;
        m.updatedAt = now;
        m.status = Message.STATUS_PENDING;
        ContentValues v = serverValues(m);
        v.put("status", m.status);
        v.put("local_media_path", m.localMediaPath);
        v.put("receipt_delivered", 0);
        v.put("receipt_read", 0);
        long id = db(c).insert("messages", null, v);
        m.localId = id;
        ConversationStore.touchLastMessage(c, conversationId, m);
        return m;
    }

    public static List<Message> latest(Context c, String convId, int limit) {
        Cursor cur = db(c).query("messages", Message.COLUMNS, "conversation_id=?", new String[]{convId},
                null, null, "created_at DESC, local_id DESC", String.valueOf(limit));
        List<Message> list = new ArrayList<Message>();
        while (cur.moveToNext()) list.add(Message.fromCursor(cur));
        cur.close();
        Collections.reverse(list);
        return list;
    }

    public static List<Message> older(Context c, String convId, long beforeCreatedAt, int limit) {
        Cursor cur = db(c).query("messages", Message.COLUMNS, "conversation_id=? AND created_at < ?",
                new String[]{convId, String.valueOf(beforeCreatedAt)}, null, null, "created_at DESC, local_id DESC", String.valueOf(limit));
        List<Message> list = new ArrayList<Message>();
        while (cur.moveToNext()) list.add(Message.fromCursor(cur));
        cur.close();
        Collections.reverse(list);
        return list;
    }

    public static int count(Context c, String convId) {
        Cursor cur = db(c).rawQuery("SELECT COUNT(*) FROM messages WHERE conversation_id=?", new String[]{convId});
        int n = 0;
        if (cur.moveToFirst()) n = cur.getInt(0);
        cur.close();
        return n;
    }

    public static Message getByClientUuid(Context c, String clientUuid) {
        if (clientUuid == null) return null;
        return one(c, "client_uuid=?", new String[]{clientUuid});
    }

    public static Message getById(Context c, String id) {
        if (id == null) return null;
        return one(c, "id=?", new String[]{id});
    }

    public static Message getByLocalId(Context c, long localId) {
        return one(c, "local_id=?", new String[]{String.valueOf(localId)});
    }

    private static Message one(Context c, String where, String[] args) {
        Cursor cur = db(c).query("messages", Message.COLUMNS, where, args, null, null, null, "1");
        Message m = null;
        if (cur.moveToFirst()) m = Message.fromCursor(cur);
        cur.close();
        return m;
    }

    public static List<Message> pending(Context c) {
        Cursor cur = db(c).query("messages", Message.COLUMNS, "status IN (?,?,?)",
                new String[]{Message.STATUS_PENDING, Message.STATUS_SENDING, Message.STATUS_FAILED}, null, null, "local_id ASC", null);
        List<Message> list = new ArrayList<Message>();
        while (cur.moveToNext()) list.add(Message.fromCursor(cur));
        cur.close();
        return list;
    }

    public static List<Message> pendingOnly(Context c) {
        Cursor cur = db(c).query("messages", Message.COLUMNS, "status IN (?,?)",
                new String[]{Message.STATUS_PENDING, Message.STATUS_SENDING}, null, null, "local_id ASC", null);
        List<Message> list = new ArrayList<Message>();
        while (cur.moveToNext()) list.add(Message.fromCursor(cur));
        cur.close();
        return list;
    }

    public static void resetSending(Context c) {
        ContentValues v = new ContentValues();
        v.put("status", Message.STATUS_PENDING);
        db(c).update("messages", v, "status=?", new String[]{Message.STATUS_SENDING});
    }

    public static void updateStatus(Context c, String clientUuid, String status, String error) {
        ContentValues v = new ContentValues();
        v.put("status", status);
        v.put("error", error);
        v.put("updated_at", System.currentTimeMillis());
        db(c).update("messages", v, "client_uuid=?", new String[]{clientUuid});
    }

    public static void setLocalMediaPath(Context c, String clientUuid, String localMediaPath) {
        ContentValues v = new ContentValues();
        v.put("local_media_path", localMediaPath);
        db(c).update("messages", v, "client_uuid=?", new String[]{clientUuid});
    }

    public static void setMediaUploaded(Context c, String clientUuid, String mediaPath, String thumbPath, long size) {
        ContentValues v = new ContentValues();
        v.put("media_path", mediaPath);
        v.put("thumb_path", thumbPath);
        v.put("media_size", size);
        db(c).update("messages", v, "client_uuid=?", new String[]{clientUuid});
    }

    public static void applyReceipt(Context c, String messageId, boolean delivered, boolean read) {
        if (messageId == null) return;
        ContentValues v = new ContentValues();
        if (read) {
            v.put("receipt_read", 1);
            v.put("receipt_delivered", 1);
        } else if (delivered) {
            v.put("receipt_delivered", 1);
        } else {
            return;
        }
        db(c).update("messages", v, "id=?", new String[]{messageId});
    }

    public static void setBodyLocal(Context c, String id, String body, long editedAt, long updatedAt) {
        ContentValues v = new ContentValues();
        v.put("body", body);
        v.put("edited_at", editedAt);
        v.put("updated_at", updatedAt);
        db(c).update("messages", v, "id=?", new String[]{id});
    }

    public static void setBodyByClientUuid(Context c, String clientUuid, String body) {
        ContentValues v = new ContentValues();
        v.put("body", body);
        db(c).update("messages", v, "client_uuid=?", new String[]{clientUuid});
    }

    public static void setDeletedLocal(Context c, String id, long deletedAt, long updatedAt) {
        ContentValues v = new ContentValues();
        v.putNull("body");
        v.put("deleted_at", deletedAt);
        v.put("updated_at", updatedAt);
        db(c).update("messages", v, "id=?", new String[]{id});
    }

    public static void deleteByLocalId(Context c, long localId) {
        db(c).delete("messages", "local_id=?", new String[]{String.valueOf(localId)});
    }

    public static void deleteLocalConversationMessages(Context c, String convId) {
        db(c).delete("messages", "conversation_id=?", new String[]{convId});
    }

    public static List<Message> searchLocal(Context c, String convId, String query, int limit) {
        List<Message> list = new ArrayList<Message>();
        String like = "%" + query.replace("%", "\\%").replace("_", "\\_") + "%";
        Cursor cur = db(c).query("messages", Message.COLUMNS,
                "conversation_id=? AND deleted_at=0 AND body LIKE ? ESCAPE '\\'",
                new String[]{convId, like}, null, null, "created_at DESC", String.valueOf(limit));
        while (cur.moveToNext()) list.add(Message.fromCursor(cur));
        cur.close();
        return list;
    }

    public static void clearAll(Context c) {
        db(c).delete("messages", null, null);
    }
}
