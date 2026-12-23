package com.vynk.app.messaging;

import android.content.Context;
import android.database.Cursor;

import com.vynk.app.util.Json;
import com.vynk.app.util.TimeUtils;

import org.json.JSONObject;

/** One chat message (text, media, voice, file or system notice). */
public class Message {
    public static final String KIND_TEXT = "text";
    public static final String KIND_IMAGE = "image";
    public static final String KIND_VIDEO = "video";
    public static final String KIND_VOICE = "voice";
    public static final String KIND_AUDIO = "audio";
    public static final String KIND_FILE = "file";
    public static final String KIND_SYSTEM = "system";

    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_SENDING = "sending";
    public static final String STATUS_SENT = "sent";
    public static final String STATUS_FAILED = "failed";

    public long localId;
    public String id;
    public String clientUuid;
    public String conversationId;
    public String senderId;
    public String kind = KIND_TEXT;
    public String body;
    public String replyToId;
    public String mediaPath;
    public String mediaMime;
    public long mediaSize;
    public String mediaName;
    public int mediaDurationMs;
    public int mediaWidth;
    public int mediaHeight;
    public String thumbPath;
    public long editedAt;
    public long deletedAt;
    public long createdAt;
    public long updatedAt;
    public String status = STATUS_SENT;
    public String localMediaPath;
    public boolean receiptDelivered;
    public boolean receiptRead;
    public String error;

    public boolean isMine(String myId) {
        return myId != null && myId.equals(senderId);
    }

    public boolean isDeleted() {
        return deletedAt > 0;
    }

    public boolean isSystem() {
        return KIND_SYSTEM.equals(kind);
    }

    public boolean isMedia() {
        return !KIND_TEXT.equals(kind) && !KIND_SYSTEM.equals(kind);
    }

    /** Tick state for own messages: pending, failed, sent, delivered or read. */
    public String tickState(String myId) {
        if (!isMine(myId)) return "";
        if (STATUS_FAILED.equals(status)) return "failed";
        if (STATUS_PENDING.equals(status) || STATUS_SENDING.equals(status)) return "pending";
        if (receiptRead) return "read";
        if (receiptDelivered) return "delivered";
        return "sent";
    }

    public static String previewText(Context c, Message m) {
        if (m == null) return "";
        if (m.isDeleted()) return "This message was deleted";
        if (KIND_TEXT.equals(m.kind)) return m.body == null ? "" : m.body;
        if (KIND_IMAGE.equals(m.kind)) return "Photo" + (m.body != null && m.body.length() > 0 ? " · " + m.body : "");
        if (KIND_VIDEO.equals(m.kind)) return "Video" + (m.body != null && m.body.length() > 0 ? " · " + m.body : "");
        if (KIND_VOICE.equals(m.kind) || KIND_AUDIO.equals(m.kind)) return "Voice message " + TimeUtils.duration(m.mediaDurationMs);
        if (KIND_FILE.equals(m.kind)) return "Document: " + (m.mediaName == null ? "file" : m.mediaName);
        return m.body == null ? "" : m.body;
    }

    public static String senderNameOfKind(Message m) {
        return m == null ? "" : m.kind;
    }

    public static Message fromServer(JSONObject o) {
        Message m = new Message();
        m.id = Json.str(o, "id");
        m.clientUuid = Json.str(o, "client_uuid");
        m.conversationId = Json.str(o, "conversation_id");
        m.senderId = Json.str(o, "sender_id");
        String k = Json.str(o, "kind");
        m.kind = k == null ? KIND_TEXT : k;
        m.body = Json.str(o, "body");
        m.replyToId = Json.str(o, "reply_to_id");
        m.mediaPath = Json.str(o, "media_path");
        m.mediaMime = Json.str(o, "media_mime");
        m.mediaSize = Json.lng(o, "media_size", 0L);
        m.mediaName = Json.str(o, "media_name");
        m.mediaDurationMs = Json.integer(o, "media_duration_ms", 0);
        m.mediaWidth = Json.integer(o, "media_width", 0);
        m.mediaHeight = Json.integer(o, "media_height", 0);
        m.thumbPath = Json.str(o, "thumb_path");
        m.editedAt = Json.ts(o, "edited_at");
        m.deletedAt = Json.ts(o, "deleted_at");
        m.createdAt = Json.ts(o, "created_at");
        m.updatedAt = Json.ts(o, "updated_at");
        return m;
    }

    public static final String[] COLUMNS = {
            "local_id", "id", "client_uuid", "conversation_id", "sender_id", "kind", "body", "reply_to_id",
            "media_path", "media_mime", "media_size", "media_name", "media_duration_ms", "media_width",
            "media_height", "thumb_path", "edited_at", "deleted_at", "created_at", "updated_at", "status",
            "local_media_path", "receipt_delivered", "receipt_read", "error"
    };

    public static Message fromCursor(Cursor c) {
        Message m = new Message();
        m.localId = c.getLong(0);
        m.id = c.isNull(1) ? null : c.getString(1);
        m.clientUuid = c.isNull(2) ? null : c.getString(2);
        m.conversationId = c.isNull(3) ? null : c.getString(3);
        m.senderId = c.isNull(4) ? null : c.getString(4);
        m.kind = c.isNull(5) ? KIND_TEXT : c.getString(5);
        m.body = c.isNull(6) ? null : c.getString(6);
        m.replyToId = c.isNull(7) ? null : c.getString(7);
        m.mediaPath = c.isNull(8) ? null : c.getString(8);
        m.mediaMime = c.isNull(9) ? null : c.getString(9);
        m.mediaSize = c.getLong(10);
        m.mediaName = c.isNull(11) ? null : c.getString(11);
        m.mediaDurationMs = c.getInt(12);
        m.mediaWidth = c.getInt(13);
        m.mediaHeight = c.getInt(14);
        m.thumbPath = c.isNull(15) ? null : c.getString(15);
        m.editedAt = c.getLong(16);
        m.deletedAt = c.getLong(17);
        m.createdAt = c.getLong(18);
        m.updatedAt = c.getLong(19);
        m.status = c.isNull(20) ? STATUS_SENT : c.getString(20);
        m.localMediaPath = c.isNull(21) ? null : c.getString(21);
        m.receiptDelivered = c.getInt(22) == 1;
        m.receiptRead = c.getInt(23) == 1;
        m.error = c.isNull(24) ? null : c.getString(24);
        return m;
    }
}
