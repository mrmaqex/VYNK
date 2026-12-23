package com.vynk.app.util;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Runs blocking work on a background pool and delivers the result on the UI thread. */
public final class Task {
    private static final ExecutorService POOL = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService SINGLE = Executors.newSingleThreadExecutor();

    public interface Work<T> {
        T run() throws Exception;
    }

    public interface Done<T> {
        void onSuccess(T value);
        void onError(String message);
    }

    private Task() {
    }

    public static <T> void run(final Work<T> work, final Done<T> done) {
        POOL.execute(new Runnable() {
            public void run() {
                try {
                    final T value = work.run();
                    if (done != null) {
                        MAIN.post(new Runnable() {
                            public void run() {
                                done.onSuccess(value);
                            }
                        });
                    }
                } catch (final Throwable t) {
                    if (done != null) {
                        // An OutOfMemoryError can leave too little heap for logging or formatting,
                        // so the error text and the post are guarded: a second OOM must not crash the app.
                        String text = "Something went wrong.";
                        try {
                            text = Errors.friendly(t);
                        } catch (Throwable ignored) {
                        }
                        final String msg = text;
                        try {
                            MAIN.post(new Runnable() {
                                public void run() {
                                    try {
                                        done.onError(msg);
                                    } catch (Throwable ignored) {
                                    }
                                }
                            });
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
    }

    /** Serialises background jobs (sync, outbox) so they never overlap. */
    public static void runSerial(final Runnable job) {
        SINGLE.execute(job);
    }

    public static void runBackground(final Runnable job) {
        POOL.execute(job);
    }

    public static void post(final Runnable job) {
        MAIN.post(job);
    }

    public static void postDelayed(final Runnable job, long delayMs) {
        MAIN.postDelayed(job, delayMs);
    }
}
