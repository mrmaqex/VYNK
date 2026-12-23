package com.vynk.app.messaging;

import android.content.Context;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.MessageStore;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.util.Task;

import org.json.JSONObject;

/** Sends the current user's typing heartbeat so the other side can show "typing...". */
public final class TypingHelper {
    private static String lastSentConv;
    private static long lastSentAt;

    private TypingHelper() {
    }

    public static void typing(final Context c, final String convId) {
        if (convId == null) return;
        // Old Android versions (below 5.0) use the in-app TLS client; skip these optional
        // requests there so typing does not slow down sending real messages.
        if (android.os.Build.VERSION.SDK_INT < 20) return;
        long now = System.currentTimeMillis();
        if (convId.equals(lastSentConv) && now - lastSentAt < 3000L) return;
        lastSentConv = convId;
        lastSentAt = now;
        final Context app = c.getApplicationContext();
        final String uid = AuthManager.get().userId();
        if (uid == null) return;
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject row = new JSONObject();
                    row.put("conversation_id", convId);
                    row.put("user_id", uid);
                    VynkApi.upsert("typing_status", "conversation_id,user_id", row, false);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static void stopTyping(final Context c, final String convId) {
        if (convId == null) return;
        if (android.os.Build.VERSION.SDK_INT < 20) return;
        lastSentConv = null;
        lastSentAt = 0;
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    VynkApi.delete("typing_status", "conversation_id=eq." + convId + "&user_id=eq." + AuthManager.get().userId());
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
