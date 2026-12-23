package com.vynk.app.profiles;

import com.vynk.app.util.Json;

import org.json.JSONObject;

/** User profile shown in contacts, search results and profile screens. */
public class Profile {
    public String id;
    public String username;
    public String displayName;
    public String bio;
    public String avatarUrl;
    public Boolean isOnline;
    public long lastSeenAt;
    public long createdAt;
    public boolean isSelf;
    public boolean isContact;
    public boolean isFavorite;
    public boolean canMessage = true;

    // Own profile privacy settings (only filled for the logged-in user)
    public String privacyLastSeen = "contacts";
    public String privacyOnline = "contacts";
    public String privacyProfile = "everyone";
    public boolean privacyReadReceipts = true;

    public static Profile fromPublic(JSONObject o) {
        if (o == null) return null;
        Profile p = new Profile();
        p.id = Json.str(o, "id");
        p.username = Json.str(o, "username");
        p.displayName = Json.str(o, "display_name");
        p.bio = Json.str(o, "bio");
        p.avatarUrl = Json.str(o, "avatar_url");
        p.isOnline = Json.boolObj(o, "is_online");
        p.lastSeenAt = Json.ts(o, "last_seen_at");
        p.createdAt = Json.ts(o, "created_at");
        p.isSelf = Json.bool(o, "is_self", false);
        p.isContact = Json.bool(o, "is_contact", false);
        p.isFavorite = Json.bool(o, "is_favorite", false);
        p.canMessage = Json.bool(o, "can_message", true);
        return p;
    }

    public static Profile fromOwn(JSONObject o) {
        if (o == null) return null;
        Profile p = new Profile();
        p.id = Json.str(o, "id");
        p.username = Json.str(o, "username");
        p.displayName = Json.str(o, "display_name");
        p.bio = Json.str(o, "bio");
        p.avatarUrl = Json.str(o, "avatar_url");
        p.lastSeenAt = Json.ts(o, "last_seen_at");
        p.createdAt = Json.ts(o, "created_at");
        p.isSelf = true;
        p.privacyLastSeen = orDefault(Json.str(o, "privacy_last_seen"), "contacts");
        p.privacyOnline = orDefault(Json.str(o, "privacy_online"), "contacts");
        p.privacyProfile = orDefault(Json.str(o, "privacy_profile"), "everyone");
        p.privacyReadReceipts = Json.bool(o, "privacy_read_receipts", true);
        return p;
    }

    private static String orDefault(String v, String def) {
        return v == null ? def : v;
    }

    public String nameOrUsername() {
        if (displayName != null && displayName.length() > 0) return displayName;
        if (username != null && username.length() > 0) return username;
        return "Vynk user";
    }
}
