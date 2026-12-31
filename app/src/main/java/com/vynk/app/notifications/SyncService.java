package com.vynk.app.notifications;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.vynk.app.BuildConfig;
import com.vynk.app.VynkApp;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.util.Prefs;

/**
 * Background sync without Google Play Services.
 *
 * Old-phone app (Android 2.2 - 5.1): a plain Service with a Handler loop and an AlarmManager
 * fallback. Modern app (Android 6 - 17): a foreground service while VYNK is open, plus
 * SyncJobService (JobScheduler) so sync still runs when the app is closed.
 */
public class SyncService extends Service {
    public static final String ACTION_START = "com.vynk.app.action.SYNC_START";
    public static final String ACTION_STOP = "com.vynk.app.action.SYNC_STOP";
    public static final String ACTION_NOW = "com.vynk.app.action.SYNC_NOW";
    public static final long ALARM_INTERVAL_MS = 60000L;
    private static final int SYNC_NOTIFICATION_ID = 9001;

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
            final Context app = c.getApplicationContext();
            Intent i = new Intent(app, SyncService.class);
            i.setAction(ACTION_START);
            if (BuildConfig.MODERN && Build.VERSION.SDK_INT >= 26) {
                if (!Prefs.syncEnabled(app) || !AuthManager.get().isLoggedIn()) return;
                SyncJobService.schedulePeriodic(app);
                // The foreground service is only started from the visible app; when VYNK is in
                // the background the periodic job does the work.
                if (VynkApp.isAppVisible()) {
                    try {
                        app.startForegroundService(i);
                    } catch (Throwable ignored) {
                    }
                }
                return;
            }
            app.startService(i);
            scheduleAlarm(app);
        } catch (Throwable ignored) {
            if (BuildConfig.MODERN && Build.VERSION.SDK_INT >= 26) {
                try {
                    SyncJobService.schedulePeriodic(c.getApplicationContext());
                } catch (Throwable ignored2) {
                }
            }
        }
    }

    public static void stop(Context c) {
        try {
            final Context app = c.getApplicationContext();
            Intent i = new Intent(app, SyncService.class);
            if (BuildConfig.MODERN && Build.VERSION.SDK_INT >= 26) {
                try {
                    app.stopService(i);
                } catch (Throwable ignored) {
                }
                SyncJobService.cancel(app);
                return;
            }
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
            if (BuildConfig.MODERN && Build.VERSION.SDK_INT >= 26) return;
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
        if (!AuthManager.get().isLoggedIn() || !Prefs.syncEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (BuildConfig.MODERN && Build.VERSION.SDK_INT >= 26) {
            try {
                Notification n = VynkNotificationManager.buildSyncNotification(this);
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(SYNC_NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                } else {
                    startForeground(SYNC_NOTIFICATION_ID, n);
                }
            } catch (Throwable ignored) {
            }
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
        if (BuildConfig.MODERN && Build.VERSION.SDK_INT >= 26) {
            try {
                stopForeground(true);
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
