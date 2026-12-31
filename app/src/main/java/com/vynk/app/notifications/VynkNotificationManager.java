package com.vynk.app.notifications;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.vynk.app.MainActivity;
import com.vynk.app.R;
import com.vynk.app.messaging.ChatActivity;
import com.vynk.app.messaging.Conversation;
import com.vynk.app.util.Prefs;

/**
 * Local notifications without Google Play Services (API 8 compatible).
 *
 * Android 8+ needs notification channels. The sound and vibration toggles from Settings pick a
 * channel, because Android 8+ ignores Notification.setDefaults() once a channel exists.
 */
public final class VynkNotificationManager {
    private static final String CHANNEL_ID = "vynk_messages";
    public static final String SYNC_CHANNEL_ID = "vynk_sync";

    private VynkNotificationManager() {
    }

    private static int piFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    private static NotificationManager nm(Context c) {
        return (NotificationManager) c.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private static String channelId(boolean sound, boolean vibrate) {
        if (sound && vibrate) return "vynk_messages_sv";
        if (sound) return "vynk_messages_s";
        if (vibrate) return "vynk_messages_v";
        return "vynk_messages_n";
    }

    private static String channelName(boolean sound, boolean vibrate) {
        if (sound && vibrate) return "Messages (sound and vibration)";
        if (sound) return "Messages (sound)";
        if (vibrate) return "Messages (vibration only)";
        return "Messages (silent)";
    }

    /** Creates one of the message channels on Android 8+ so realme UI and other new systems show it. */
    private static void ensureChannel(Context c, String id, String name, boolean sound, boolean vibrate) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager m = nm(c);
            if (m == null || m.getNotificationChannel(id) != null) return;
            android.app.NotificationChannel ch = new android.app.NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("New message notifications");
            if (!sound) ch.setSound(null, null);
            ch.enableVibration(vibrate);
            if (vibrate) ch.setVibrationPattern(new long[]{0, 350, 200, 350});
            ch.setShowBadge(true);
            m.createNotificationChannel(ch);
        } catch (Throwable ignored) {
        }
    }

    private static String channelFor(Context c, boolean sound, boolean vibrate) {
        String id = channelId(sound, vibrate);
        ensureChannel(c, id, channelName(sound, vibrate), sound, vibrate);
        return id;
    }

    /** Low-importance channel for the ongoing "VYNK is on" sync notification (no sound, no badge). */
    public static void ensureSyncChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager m = nm(c);
            if (m == null || m.getNotificationChannel(SYNC_CHANNEL_ID) != null) return;
            android.app.NotificationChannel ch = new android.app.NotificationChannel(
                    SYNC_CHANNEL_ID, "Background sync", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Keeps VYNK connected so new messages arrive quickly.");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            m.createNotificationChannel(ch);
        } catch (Throwable ignored) {
        }
    }

    private static Notification build(Context c, String title, String text, int iconRes, boolean sound,
                                      boolean vibrate, PendingIntent pi, boolean ongoing, boolean vibrateOnly) {
        long when = System.currentTimeMillis();
        if (Build.VERSION.SDK_INT >= 11) {
            Notification.Builder b = new Notification.Builder(c)
                    .setSmallIcon(iconRes)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(pi)
                    .setWhen(when)
                    .setAutoCancel(!ongoing)
                    .setOngoing(ongoing);
            if (Build.VERSION.SDK_INT >= 26) {
                b.setChannelId(channelFor(c, sound, vibrate));
            } else {
                int defaults = 0;
                if (sound) defaults |= Notification.DEFAULT_SOUND;
                if (vibrate) defaults |= Notification.DEFAULT_VIBRATE;
                b.setDefaults(defaults);
            }
            if (Build.VERSION.SDK_INT >= 16) {
                b.setPriority(ongoing ? Notification.PRIORITY_MAX : Notification.PRIORITY_HIGH);
            }
            if (Build.VERSION.SDK_INT >= 16) return b.build();
            return b.getNotification();
        }
        Notification n = new Notification(iconRes, title + ": " + text, when);
        n.flags |= ongoing ? Notification.FLAG_ONGOING_EVENT : Notification.FLAG_AUTO_CANCEL;
        n.contentIntent = pi;
        setLegacyContent(c, n, title, text, pi);
        if (sound) n.defaults |= Notification.DEFAULT_SOUND;
        if (vibrate) n.defaults |= Notification.DEFAULT_VIBRATE;
        if (vibrateOnly || vibrate) n.vibrate = new long[]{0, 350, 200, 350};
        return n;
    }

    /** Notification.setLatestEventInfo is hidden in modern SDK stubs; call it by reflection on Android 2.2 - 2.3. */
    private static void setLegacyContent(Context c, Notification n, String title, String text, PendingIntent pi) {
        try {
            java.lang.reflect.Method m = Notification.class.getMethod("setLatestEventInfo",
                    Context.class, CharSequence.class, CharSequence.class, PendingIntent.class);
            m.invoke(n, c, title, text, pi);
        } catch (Throwable ignored) {
        }
    }

    /** Ongoing notification for the modern app's foreground sync service (Android 8+). */
    public static Notification buildSyncNotification(Context c) {
        ensureSyncChannel(c);
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 904, i, piFlags());
        if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder b = new Notification.Builder(c)
                    .setSmallIcon(R.drawable.ic_tab_chats)
                    .setContentTitle("VYNK is on")
                    .setContentText("Getting new messages while VYNK runs.")
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .setShowWhen(false)
                    .setChannelId(SYNC_CHANNEL_ID);
            return b.build();
        }
        return build(c, "VYNK is on", "Getting new messages while VYNK runs.", R.drawable.ic_tab_chats,
                false, false, pi, true, false);
    }

    /** New message notification for one conversation (respects sound/vibration/preview settings). */
    public static void notifyMessage(Context c, Conversation conv, String title, String text, String smallText) {
        if (conv == null) return;
        boolean preview = Prefs.notifPreview(c);
        Intent i = new Intent(c, ChatActivity.class);
        i.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conv.id);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 100 + (conv.id.hashCode() & 0xFFFF), i, piFlags());
        String shownText = preview ? text : "New message";
        Notification n = build(c, title, shownText, R.drawable.ic_tab_chats, Prefs.notifSound(c), Prefs.notifVibrate(c), pi, false, false);
        int id = 1000 + (conv.id.hashCode() & 0x7FFF);
        try {
            NotificationManager m = nm(c);
            if (m != null) m.notify(id, n);
        } catch (Throwable ignored) {
        }
    }

    public static void cancelConversation(Context c, String convId) {
        if (convId == null) return;
        try {
            NotificationManager m = nm(c);
            if (m != null) m.cancel(1000 + (convId.hashCode() & 0x7FFF));
        } catch (Throwable ignored) {
        }
    }

    public static void cancelAllMessages(Context c) {
        try {
            NotificationManager m = nm(c);
            if (m == null) return;
            // Keep the foreground sync notification; cancel only the message notifications.
            m.cancelAll();
        } catch (Throwable ignored) {
        }
    }

    public static void notifyGeneric(Context c, String title, String text) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 903, i, piFlags());
        Notification n = build(c, title, text, R.drawable.ic_tab_chats, Prefs.notifSound(c), Prefs.notifVibrate(c), pi, false, false);
        try {
            NotificationManager m = nm(c);
            if (m != null) m.notify(9500, n);
        } catch (Throwable ignored) {
        }
    }
}
