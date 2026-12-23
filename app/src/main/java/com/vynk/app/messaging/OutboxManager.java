package com.vynk.app.messaging;

import android.content.Context;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.database.MessageStore;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.media.MediaCompressor;
import com.vynk.app.networking.ApiException;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.notifications.NetworkState;
import com.vynk.app.util.Errors;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.List;

/**
 * Sends queued outgoing messages. Pending messages survive app restarts and are retried
 * automatically. Duplicate sends are prevented by the unique (sender_id, client_uuid) key.
 */
public final class OutboxManager {
    private OutboxManager() {
    }

    public static void doFlush(Context context) {
        Context app = context.getApplicationContext();
        AuthManager auth = AuthManager.get();
        String myId = auth.userId();
        if (myId == null) return;
        MessageStore.resetSending(app);
        List<Message> pending = MessageStore.pendingOnly(app);
        for (Message m : pending) {
            if (!NetworkState.isOnline(app)) break;
            MessageStore.updateStatus(app, m.clientUuid, Message.STATUS_SENDING, null);
            try {
                // 1. Upload media (if any) into the private conversation folder
                if (m.isMedia() && (m.mediaPath == null || m.mediaPath.length() == 0)) {
                    uploadMedia(app, m);
                }
                // 2. Insert the message row
                JSONObject row = buildRow(m, myId);
                JSONArray rows = new JSONArray();
                rows.put(row);
                JSONObject server = null;
                try {
                    server = VynkApi.insert("messages", rows, true);
                } catch (ApiException e) {
                    if (e.code == 409) {
                        JSONArray found = VynkApi.select("messages?client_uuid=eq." + VynkApi.enc(m.clientUuid) + "&select=*");
                        if (found.length() > 0) server = found.getJSONObject(0);
                    } else {
                        throw e;
                    }
                }
                if (server == null || server.optString("id", "").length() == 0) {
                    JSONArray found = VynkApi.select("messages?client_uuid=eq." + VynkApi.enc(m.clientUuid) + "&select=*");
                    if (found.length() > 0) server = found.getJSONObject(0);
                }
                if (server == null) throw new ApiException(500, "Message was not saved");
                MessageStore.upsertServer(app, server);
                ConversationStore.touchLastMessage(app, m.conversationId, Message.fromServer(server));
            } catch (Throwable t) {
                String friendly = Errors.friendly(t);
                if (t instanceof ApiException) {
                    ApiException ae = (ApiException) t;
                    if (ae.isNetwork() || ae.code >= 500 || ae.code == 429) {
                        MessageStore.updateStatus(app, m.clientUuid, Message.STATUS_PENDING, friendly);
                        break;
                    }
                    MessageStore.updateStatus(app, m.clientUuid, Message.STATUS_FAILED, friendly);
                } else {
                    MessageStore.updateStatus(app, m.clientUuid, Message.STATUS_FAILED, friendly);
                }
            }
        }
    }

    private static void uploadMedia(Context app, Message m) throws Exception {
        if (m.localMediaPath == null) throw new Exception("Attachment is missing");
        File f = new File(m.localMediaPath);
        if (!f.exists()) throw new Exception("Attachment file is missing");
        byte[] data = ImageLoader.readFile(f);
        String name = sanitizeName(m.mediaName != null ? m.mediaName : ("media_" + m.clientUuid + extFor(m)));
        String path = m.conversationId + "/" + m.clientUuid + "/" + name;
        String mime = allowedMediaMime(m.mediaMime);
        VynkApi.upload("media", path, data, mime, false);
        String thumbPath = m.thumbPath;
        if (thumbPath == null) {
            File tf = new File(m.localMediaPath + ".thumb.jpg");
            if (tf.exists() && tf.length() > 0) {
                thumbPath = m.conversationId + "/" + m.clientUuid + "/thumb.jpg";
                VynkApi.upload("media", thumbPath, ImageLoader.readFile(tf), "image/jpeg", false);
            }
        }
        m.mediaPath = path;
        m.thumbPath = thumbPath;
        m.mediaSize = data.length;
        m.mediaMime = mime;
        MessageStore.setMediaUploaded(app, m.clientUuid, path, thumbPath, data.length);
    }

    /** The media bucket only accepts a fixed list of MIME types; anything else is stored as binary. */
    private static String allowedMediaMime(String mime) {
        if (mime == null) return "application/octet-stream";
        String m = mime.toLowerCase();
        if (m.equals("image/jpeg") || m.equals("image/png") || m.equals("image/gif") || m.equals("image/webp")
                || m.equals("audio/mp4") || m.equals("audio/3gpp") || m.equals("audio/amr") || m.equals("audio/mpeg")
                || m.equals("audio/aac") || m.equals("audio/ogg") || m.equals("audio/x-wav")
                || m.equals("video/mp4") || m.equals("video/3gpp") || m.equals("video/webm")
                || m.equals("application/pdf") || m.equals("text/plain") || m.equals("application/msword")
                || m.equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                || m.equals("application/vnd.ms-excel")
                || m.equals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                || m.equals("application/zip") || m.equals("application/octet-stream")) {
            return m;
        }
        return "application/octet-stream";
    }

    private static JSONObject buildRow(Message m, String myId) throws Exception {
        JSONObject row = new JSONObject();
        row.put("conversation_id", m.conversationId);
        row.put("sender_id", myId);
        row.put("client_uuid", m.clientUuid);
        row.put("kind", m.kind);
        if (m.isDeleted() || m.deletedAt > 0) row.put("deleted_at", JSONObject.NULL);
        if (m.body != null) row.put("body", m.body);
        if (m.replyToId != null && m.replyToId.length() > 0) row.put("reply_to_id", m.replyToId);
        if (m.isMedia()) {
            row.put("media_path", m.mediaPath);
            if (m.mediaMime != null) row.put("media_mime", m.mediaMime);
            if (m.mediaSize > 0) row.put("media_size", m.mediaSize);
            if (m.mediaName != null) row.put("media_name", m.mediaName);
            if (m.mediaDurationMs > 0) row.put("media_duration_ms", m.mediaDurationMs);
            if (m.mediaWidth > 0) row.put("media_width", m.mediaWidth);
            if (m.mediaHeight > 0) row.put("media_height", m.mediaHeight);
            if (m.thumbPath != null) row.put("thumb_path", m.thumbPath);
        }
        return row;
    }

    private static String sanitizeName(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < 60; i++) {
            char ch = name.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '_' || ch == '-') {
                sb.append(ch);
            } else {
                sb.append('_');
            }
        }
        String s = sb.toString();
        if (s.length() == 0) s = "file";
        return s;
    }

    public static String extFor(Message m) {
        if (Message.KIND_IMAGE.equals(m.kind)) {
            if ("image/gif".equals(m.mediaMime)) return ".gif";
            if ("image/png".equals(m.mediaMime)) return ".png";
            return ".jpg";
        }
        if (Message.KIND_VIDEO.equals(m.kind)) return ".mp4";
        if (Message.KIND_VOICE.equals(m.kind)) return ".amr";
        if (Message.KIND_AUDIO.equals(m.kind)) return ".m4a";
        return ".bin";
    }
}
