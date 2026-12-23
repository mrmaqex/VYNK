package com.vynk.app.messaging;

import android.database.Cursor;

import com.vynk.app.util.Json;

import org.json.JSONObject;

/** Private (direct) or group conversation with per-user settings. */
public class Conversation {
    public String id;
    public String type = "direct";
    public String name;
    public String description;
    public String avatarUrl;
    public String createdBy;
    public String peerId;
    public String role = "member";
    public int membersCount = 2;
    public boolean muted;
    public boolean pinned;
    public boolean archived;
    public boolean markedUnread;
    public int unreadCount;
    public long joinedAt;
    public long lastReadAt;
    public long updatedAt;

    public String lastMessageId;
    public String lastMessageSenderId;
    public String lastMessageKind;
    public String lastMessageBody;
    public String lastMessageMediaName;
    public int lastMessageDuration;
    public long lastMessageAt;

    public boolean isGroup() {
        return "group".equals(type);
    }

    public boolean isAdmin() {
        return "admin".equals(role);
    }

    public Message lastMessagePreview() {
        if (lastMessageAt <= 0) return null;
        Message m = new Message();
        m.id = lastMessageId;
        m.senderId = lastMessageSenderId;
        m.kind = lastMessageKind == null ? Message.KIND_TEXT : lastMessageKind;
        m.body = lastMessageBody;
        m.mediaName = lastMessageMediaName;
        m.mediaDurationMs = lastMessageDuration;
        m.createdAt = lastMessageAt;
        return m;
    }

    public static Conversation fromSync(JSONObject o) {
        Conversation c = new Conversation();
        c.id = Json.str(o, "id");
        String t = Json.str(o, "type");
        c.type = t == null ? "direct" : t;
        c.name = Json.str(o, "name");
        c.description = Json.str(o, "description");
        c.avatarUrl = Json.str(o, "avatar_url");
        c.createdBy = Json.str(o, "created_by");
        c.peerId = Json.str(o, "peer_id");
        String r = Json.str(o, "role");
        c.role = r == null ? "member" : r;
        c.membersCount = Json.integer(o, "members_count", 2);
        c.muted = Json.bool(o, "muted", false);
        c.pinned = Json.bool(o, "pinned", false);
        c.archived = Json.bool(o, "archived", false);
        c.markedUnread = Json.bool(o, "marked_unread", false);
        c.unreadCount = Json.integer(o, "unread_count", 0);
        c.joinedAt = Json.ts(o, "joined_at");
        c.lastReadAt = Json.ts(o, "last_read_at");
        c.updatedAt = Json.ts(o, "updated_at");
        JSONObject lm = Json.obj(o, "last_message");
        if (lm != null) {
            c.lastMessageId = Json.str(lm, "id");
            c.lastMessageSenderId = Json.str(lm, "sender_id");
            c.lastMessageKind = Json.str(lm, "kind");
            c.lastMessageBody = Json.str(lm, "body");
            c.lastMessageMediaName = Json.str(lm, "media_name");
            c.lastMessageDuration = Json.integer(lm, "media_duration_ms", 0);
            c.lastMessageAt = Json.ts(lm, "created_at");
        }
        return c;
    }

    public static final String[] COLUMNS = {
            "id", "type", "name", "description", "avatar_url", "created_by", "peer_id", "role",
            "members_count", "muted", "pinned", "archived", "marked_unread", "unread_count", "joined_at",
            "last_read_at", "updated_at", "last_message_id", "last_message_sender_id", "last_message_kind",
            "last_message_body", "last_message_media_name", "last_message_duration", "last_message_at"
    };

    public static Conversation fromCursor(Cursor c) {
        Conversation o = new Conversation();
        o.id = c.getString(0);
        o.type = c.getString(1);
        o.name = c.isNull(2) ? null : c.getString(2);
        o.description = c.isNull(3) ? null : c.getString(3);
        o.avatarUrl = c.isNull(4) ? null : c.getString(4);
        o.createdBy = c.isNull(5) ? null : c.getString(5);
        o.peerId = c.isNull(6) ? null : c.getString(6);
        o.role = c.isNull(7) ? "member" : c.getString(7);
        o.membersCount = c.getInt(8);
        o.muted = c.getInt(9) == 1;
        o.pinned = c.getInt(10) == 1;
        o.archived = c.getInt(11) == 1;
        o.markedUnread = c.getInt(12) == 1;
        o.unreadCount = c.getInt(13);
        o.joinedAt = c.getLong(14);
        o.lastReadAt = c.getLong(15);
        o.updatedAt = c.getLong(16);
        o.lastMessageId = c.isNull(17) ? null : c.getString(17);
        o.lastMessageSenderId = c.isNull(18) ? null : c.getString(18);
        o.lastMessageKind = c.isNull(19) ? null : c.getString(19);
        o.lastMessageBody = c.isNull(20) ? null : c.getString(20);
        o.lastMessageMediaName = c.isNull(21) ? null : c.getString(21);
        o.lastMessageDuration = c.getInt(22);
        o.lastMessageAt = c.getLong(23);
        return o;
    }
}
