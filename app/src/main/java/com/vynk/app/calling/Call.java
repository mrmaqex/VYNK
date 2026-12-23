package com.vynk.app.calling;

import com.vynk.app.util.Json;

import org.json.JSONObject;

/** Voice or video call record and its signaling state. */
public class Call {
    public String id;
    public String callerId;
    public String calleeId;
    public String kind = "voice";
    public String status = "ringing";
    public String relayJson;
    public long createdAt;
    public long answeredAt;
    public long endedAt;
    public String endReason;
    public long updatedAt;

    public boolean isVideo() {
        return "video".equals(kind);
    }

    public boolean isActive() {
        return "ringing".equals(status) || "accepted".equals(status);
    }

    public static Call fromJson(JSONObject o) {
        if (o == null) return null;
        Call c = new Call();
        c.id = Json.str(o, "id");
        c.callerId = Json.str(o, "caller_id");
        c.calleeId = Json.str(o, "callee_id");
        c.kind = Json.str(o, "kind") == null ? "voice" : Json.str(o, "kind");
        c.status = Json.str(o, "status") == null ? "ringing" : Json.str(o, "status");
        JSONObject relay = Json.obj(o, "relay");
        c.relayJson = relay == null ? null : relay.toString();
        c.createdAt = Json.ts(o, "created_at");
        c.answeredAt = Json.ts(o, "answered_at");
        c.endedAt = Json.ts(o, "ended_at");
        c.endReason = Json.str(o, "end_reason");
        c.updatedAt = Json.ts(o, "updated_at");
        return c;
    }
}
