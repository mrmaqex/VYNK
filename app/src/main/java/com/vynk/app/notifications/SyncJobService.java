package com.vynk.app.notifications;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.util.Prefs;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Background sync for the modern Android app (Android 8 and newer).
 *
 * The old-phone app uses a plain Service + AlarmManager, which Android 8+ stops when the app is
 * in the background. This JobService runs one sync cycle under JobScheduler instead:
 * a periodic job every 15 minutes (the smallest period Android allows) with the network
 * constraint "any network", plus an on-demand job when a connection or alarm asks for one.
 * New messages found by the sync are posted as normal notifications by SyncManager.
 */
public class SyncJobService extends JobService {
    private static final int JOB_PERIODIC = 7101;
    private static final int JOB_NOW = 7102;

    public static void schedulePeriodic(Context c) {
        try {
            if (c == null) return;
            JobScheduler js = (JobScheduler) c.getApplicationContext().getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            if (android.os.Build.VERSION.SDK_INT >= 24 && js.getPendingJob(JOB_PERIODIC) != null) return;
            ComponentName cn = new ComponentName(c.getApplicationContext(), SyncJobService.class);
            JobInfo job = new JobInfo.Builder(JOB_PERIODIC, cn)
                    .setPeriodic(15L * 60L * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } catch (Throwable ignored) {
        }
    }

    public static void scheduleNow(Context c) {
        try {
            if (c == null) return;
            JobScheduler js = (JobScheduler) c.getApplicationContext().getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            ComponentName cn = new ComponentName(c.getApplicationContext(), SyncJobService.class);
            JobInfo job = new JobInfo.Builder(JOB_NOW, cn)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(1000L)
                    .build();
            js.schedule(job);
        } catch (Throwable ignored) {
        }
    }

    public static void cancel(Context c) {
        try {
            if (c == null) return;
            JobScheduler js = (JobScheduler) c.getApplicationContext().getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) js.cancelAll();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context app = getApplicationContext();
        try {
            AuthManager.init(app);
            if (!AuthManager.get().isLoggedIn() || !Prefs.syncEnabled(app) || !NetworkState.isOnline(app)) {
                return false;
            }
        } catch (Throwable t) {
            return false;
        }
        final CountDownLatch done = new CountDownLatch(1);
        final SyncManager.Listener listener = new SyncManager.Listener() {
            public void onSyncFinished(boolean ok, String error) {
                done.countDown();
            }
        };
        SyncManager.addListener(listener);
        SyncManager.kick(app);
        Thread worker = new Thread(new Runnable() {
            public void run() {
                try {
                    done.await(25L, TimeUnit.SECONDS);
                } catch (Throwable ignored) {
                }
                SyncManager.removeListener(listener);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    public void run() {
                        try {
                            jobFinished(params, false);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        }, "vynk-job-sync");
        worker.setDaemon(true);
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        // A new sync is requested as soon as the conditions are met again.
        return false;
    }
}
