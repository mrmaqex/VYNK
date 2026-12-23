package com.vynk.app;

import android.app.Application;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.calling.CallManager;

/** VYNK application entry point. */
public class VynkApp extends Application {
    private static VynkApp instance;
    private int startedActivities = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        AuthManager.init(this);
        CallManager.init(this);
    }

    public static VynkApp get() {
        return instance;
    }

    public static boolean isAppVisible() {
        return instance != null && instance.startedActivities > 0;
    }

    public static void activityStarted() {
        if (instance != null) instance.startedActivities++;
    }

    public static void activityStopped() {
        if (instance != null && instance.startedActivities > 0) instance.startedActivities--;
    }
}
