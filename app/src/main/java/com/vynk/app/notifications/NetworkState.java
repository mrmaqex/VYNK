package com.vynk.app.notifications;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

/** Network availability check that works on every Android version from 2.2. */
public final class NetworkState {
    private NetworkState() {
    }

    public static boolean isOnline(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Throwable t) {
            return true;
        }
    }
}
