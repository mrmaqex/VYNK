package com.vynk.app.notifications;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.util.Prefs;

/**
 * Foreground-free background sync service using a Handler loop and AlarmManager fallback.
 * Works without Google Play Services on Android 2.2 - 5.1.
 */
public class SyncService extends Service {
    public static final String ACTION_START = "com.vynk.app.action.SYNC_START";
    public static final String ACTION_STOP = "com.vynk.app.action.SYNC_STOP";
    public static final String ACTION_NOW = "com.vynk.app.action.SYNC_NOW";
    public static final long ALARM_INTERVAL_MS = 60000L;

    private Handler handler;
    private boolean loopScheduled = false;
    private BroadcastReceiver connectivityReceiver;
    private final Runnable loop = new Runnable() {
        public void run() {
            loopScheduled = false;
            tick();
            scheduleNext();
        }
    };

    public static void start(Context c) {
        try {
            Context app = c.getApplicationContext();
            Intent i = new Intent(app, SyncService.class);
            i.setAction(ACTION_START);
            app.startService(i);
            scheduleAlarm(app);
        } catch (Throwable ignored) {
        }
    }

    public static void stop(Context c) {
        try {
            Context app = c.getApplicationContext();
            Intent i = new Intent(app, SyncService.class);
            i.setAction(ACTION_STOP);
            app.startService(i);
            cancelAlarm(app);
        } catch (Throwable ignored) {
        }
    }

    public static void syncNow(Context c) {
        if (!AuthManager.get().isLoggedIn()) return;
        SyncManager.kick(c.getApplicationContext());
    }

    private static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, SyncAlarmReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 7001, i, flags);
    }

    public static void scheduleAlarm(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long trigger = System.currentTimeMillis() + ALARM_INTERVAL_MS;
            am.setRepeating(AlarmManager.RTC_WAKEUP, trigger, ALARM_INTERVAL_MS, alarmIntent(c));
        } catch (Throwable ignored) {
        }
    }

    public static void cancelAlarm(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(alarmIntent(c));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!AuthManager.get().isLoggedIn()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (connectivityReceiver == null) {
            connectivityReceiver = new BroadcastReceiver() {
                public void onReceive(Context context, Intent i) {
                    if (NetworkState.isOnline(context)) {
                        triggerNow();
                    }
                }
            };
            try {
                registerReceiver(connectivityReceiver, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
            } catch (Throwable ignored) {
            }
        }
        if (ACTION_NOW.equals(action)) {
            triggerNow();
        } else if (!loopScheduled) {
            triggerNow();
        }
        return START_STICKY;
    }

    private void triggerNow() {
        if (handler == null) return;
        handler.removeCallbacks(loop);
        loopScheduled = false;
        handler.post(loop);
    }

    private void tick() {
        if (!AuthManager.get().isLoggedIn()) {
            stopSelf();
            return;
        }
        if (!Prefs.syncEnabled(this)) return;
        if (!NetworkState.isOnline(this)) return;
        SyncManager.kick(getApplicationContext());
    }

    private void scheduleNext() {
        if (handler == null) return;
        loopScheduled = true;
        handler.postDelayed(loop, Prefs.syncIntervalSeconds(this) * 1000L);
    }

    @Override
    public void onDestroy() {
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (connectivityReceiver != null) {
            try {
                unregisterReceiver(connectivityReceiver);
            } catch (Throwable ignored) {
            }
            connectivityReceiver = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
