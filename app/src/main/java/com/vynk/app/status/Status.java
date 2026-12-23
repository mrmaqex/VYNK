package com.vynk.app.status;

import com.vynk.app.util.Json;

import org.json.JSONObject;

/** A 24-hour status update (text, picture or video). */
public class Status {
    public String id;
    public String userId;
    public String kind = "text";
    public String body;
    public String caption;
    public String background = "#176BFF";
    public String mediaPath;
    public String mediaMime;
    public String thumbPath;
    public String privacy = "contacts";
    public long createdAt;
    public long expiresAt;
    public boolean viewed;

    public static Status fromJson(JSONObject o) {
        if (o == null) return null;
        Status s = new Status();
        s.id = Json.str(o, "id");
        s.userId = Json.str(o, "user_id");
        s.kind = Json.str(o, "kind") == null ? "text" : Json.str(o, "kind");
        s.body = Json.str(o, "body");
        s.caption = Json.str(o, "caption");
        s.background = Json.str(o, "background") == null ? "#176BFF" : Json.str(o, "background");
        s.mediaPath = Json.str(o, "media_path");
        s.mediaMime = Json.str(o, "media_mime");
        s.thumbPath = Json.str(o, "thumb_path");
        s.privacy = Json.str(o, "privacy") == null ? "contacts" : Json.str(o, "privacy");
        s.createdAt = Json.ts(o, "created_at");
        s.expiresAt = Json.ts(o, "expires_at");
        return s;
    }
}
