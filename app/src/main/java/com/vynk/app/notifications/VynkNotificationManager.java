package com.vynk.app.notifications;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.vynk.app.MainActivity;
import com.vynk.app.R;
import com.vynk.app.calling.CallActivity;
import com.vynk.app.messaging.ChatActivity;
import com.vynk.app.messaging.Conversation;
import com.vynk.app.messaging.Message;
import com.vynk.app.util.Prefs;

/** Local notifications without Google Play Services (API 8 compatible). */
public final class VynkNotificationManager {
    public static final int CALL_NOTIFICATION_ID = 9001;
    public static final int MISSED_CALL_NOTIFICATION_ID = 9002;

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
            if (Build.VERSION.SDK_INT >= 16) {
                b.setPriority(ongoing ? Notification.PRIORITY_MAX : Notification.PRIORITY_HIGH);
            }
            int defaults = 0;
            if (sound) defaults |= Notification.DEFAULT_SOUND;
            if (vibrate) defaults |= Notification.DEFAULT_VIBRATE;
            b.setDefaults(defaults);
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
        if (smallText != null && Build.VERSION.SDK_INT >= 11) {
            try {
                // ticker text is only used on very old devices; title + text is enough here
            } catch (Throwable ignored) {
            }
        }
        int id = 1000 + (conv.id.hashCode() & 0x7FFF);
        try {
            nm(c).notify(id, n);
        } catch (Throwable ignored) {
        }
    }

    public static void cancelConversation(Context c, String convId) {
        if (convId == null) return;
        try {
            nm(c).cancel(1000 + (convId.hashCode() & 0x7FFF));
        } catch (Throwable ignored) {
        }
    }

    public static void cancelAllMessages(Context c) {
        try {
            nm(c).cancelAll();
        } catch (Throwable ignored) {
        }
    }

    /** High priority incoming call notification that opens the call screen. */
    public static void notifyIncomingCall(Context c, String callId, String callerName, boolean video) {
        Intent i = new Intent(c, CallActivity.class);
        i.putExtra(CallActivity.EXTRA_CALL_ID, callId);
        i.putExtra(CallActivity.EXTRA_INCOMING, true);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 901, i, piFlags());
        String title = video ? "Incoming video call" : "Incoming voice call";
        String text = callerName == null ? "Vynk user" : callerName;
        Notification n = build(c, title, text, R.drawable.ic_call, true, true, pi, true, false);
        n.flags |= Notification.FLAG_INSISTENT;
        try {
            nm(c).notify(CALL_NOTIFICATION_ID, n);
        } catch (Throwable ignored) {
        }
    }

    public static void cancelIncomingCall(Context c) {
        try {
            nm(c).cancel(CALL_NOTIFICATION_ID);
        } catch (Throwable ignored) {
        }
    }

    public static void notifyMissedCall(Context c, String callerName, boolean video) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 902, i, piFlags());
        String title = video ? "Missed video call" : "Missed voice call";
        Notification n = build(c, title, callerName == null ? "Vynk user" : callerName, R.drawable.ic_call,
                Prefs.notifSound(c), Prefs.notifVibrate(c), pi, false, false);
        try {
            nm(c).notify(MISSED_CALL_NOTIFICATION_ID, n);
        } catch (Throwable ignored) {
        }
    }

    public static void notifyGeneric(Context c, String title, String text) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 903, i, piFlags());
        Notification n = build(c, title, text, R.drawable.ic_tab_chats, Prefs.notifSound(c), Prefs.notifVibrate(c), pi, false, false);
        try {
            nm(c).notify(9500, n);
        } catch (Throwable ignored) {
        }
    }
}
