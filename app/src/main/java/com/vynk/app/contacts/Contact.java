package com.vynk.app.contacts;

/** A saved contact joined with its cached profile. */
public class Contact {
    public String id;
    public String username;
    public String displayName;
    public String avatarUrl;
    public Boolean isOnline;
    public long lastSeenAt;
    public String bio;
    public boolean favorite;

    public String nameOrUsername() {
        if (displayName != null && displayName.length() > 0) return displayName;
        if (username != null && username.length() > 0) return username;
        return "Vynk user";
    }
}
