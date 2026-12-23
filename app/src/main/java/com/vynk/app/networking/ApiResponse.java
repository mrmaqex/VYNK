package com.vynk.app.networking;

/** Raw result of one HTTP request. */
public class ApiResponse {
    public int code;
    public String body;
    public byte[] bytes;
    public boolean networkError;
    public String error;

    public boolean ok() {
        return !networkError && code >= 200 && code < 300;
    }

    public String text() {
        if (body != null) return body;
        if (bytes != null) {
            try {
                body = new String(bytes, "UTF-8");
                return body;
            } catch (Exception ignored) {
            }
        }
        return "";
    }
}
