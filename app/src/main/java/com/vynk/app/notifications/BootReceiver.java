package com.vynk.app.notifications;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.util.Prefs;

/** Restarts background sync after the phone boots, if a session is saved. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        AuthManager.init(context.getApplicationContext());
        if (AuthManager.get().isLoggedIn() && Prefs.syncEnabled(context)) {
            SyncService.start(context);
        }
    }
}
