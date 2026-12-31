package com.vynk.app.notifications;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.vynk.app.BuildConfig;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.util.Prefs;

/** AlarmManager fallback: wakes the sync service if the process was killed. */
public class SyncAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!AuthManager.get().isLoggedIn() || !Prefs.syncEnabled(context)) return;
        if (BuildConfig.MODERN && android.os.Build.VERSION.SDK_INT >= 26) {
            SyncJobService.scheduleNow(context);
            return;
        }
        try {
            Intent i = new Intent(context, SyncService.class);
            i.setAction(SyncService.ACTION_NOW);
            context.startService(i);
        } catch (Throwable ignored) {
            SyncManagerBridgeKick(context);
        }
    }

    private void SyncManagerBridgeKick(Context context) {
        try {
            com.vynk.app.messaging.SyncManager.kick(context.getApplicationContext());
        } catch (Throwable ignored) {
        }
    }
}
