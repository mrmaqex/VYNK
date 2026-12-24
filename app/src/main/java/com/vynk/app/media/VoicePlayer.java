package com.vynk.app.media;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;

import java.io.File;

/** Single shared audio player for voice messages and audio attachments. */
public final class VoicePlayer {
    public interface Listener {
        void onVoiceState(String key, boolean playing, int positionMs, int durationMs, boolean completed, String error);
    }

    private static MediaPlayer player;
    private static String currentKey;
    private static Listener listener;
    private static boolean ready = false;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private static final Runnable TICKER = new Runnable() {
        public void run() {
            try {
                if (player == null || currentKey == null) return;
                if (!ready) return;
                int pos = player.getCurrentPosition();
                int dur = player.getDuration();
                if (listener != null) listener.onVoiceState(currentKey, player.isPlaying(), pos, dur, false, null);
                HANDLER.postDelayed(this, 300);
            } catch (Throwable ignored) {
            }
        }
    };

    private VoicePlayer() {
    }

    public static String currentKey() {
        return currentKey;
    }

    public static boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void stop() {
        HANDLER.removeCallbacks(TICKER);
        if (player != null) {
            try {
                player.stop();
            } catch (Throwable ignored) {
            }
            try {
                player.release();
            } catch (Throwable ignored) {
            }
        }
        player = null;
        ready = false;
        currentKey = null;
        listener = null;
    }

    /** Plays a voice message stored in Supabase Storage. */
    public static void toggle(final Context c, final String key, final String bucket, final String path, Listener l) {
        if (key == null || path == null) return;
        if (toggleExisting(key, l)) return;
        stop();
        currentKey = key;
        listener = l;
        if (l != null) l.onVoiceState(key, true, 0, 0, false, null);
        final Context app = c.getApplicationContext();
        ImageLoader.loadFile(app, bucket, path, new ImageLoader.OnFile() {
            public void onFile(final File file) {
                if (!key.equals(currentKey)) return;
                if (file == null) {
                    fail(key, "Could not download this voice message.");
                    return;
                }
                prepareAndStart(key, file.getAbsolutePath());
            }
        });
    }

    /** Plays a voice message that is still only on this device (pending upload). */
    public static void toggleLocal(String key, String filePath, Listener l) {
        if (key == null || filePath == null) return;
        if (toggleExisting(key, l)) return;
        stop();
        currentKey = key;
        listener = l;
        if (l != null) l.onVoiceState(key, true, 0, 0, false, null);
        prepareAndStart(key, filePath);
    }

    private static boolean toggleExisting(String key, Listener l) {
        if (!key.equals(currentKey) || player == null || !ready) return false;
        listener = l;
        try {
            if (player.isPlaying()) {
                player.pause();
                HANDLER.removeCallbacks(TICKER);
                if (l != null) l.onVoiceState(key, false, player.getCurrentPosition(), player.getDuration(), false, null);
            } else {
                player.start();
                HANDLER.removeCallbacks(TICKER);
                HANDLER.post(TICKER);
                if (l != null) l.onVoiceState(key, true, player.getCurrentPosition(), player.getDuration(), false, null);
            }
        } catch (Throwable t) {
            if (l != null) l.onVoiceState(key, false, 0, 0, false, Errors.friendly(t));
        }
        return true;
    }

    private static void prepareAndStart(final String key, final String filePath) {
        Task.run(new Task.Work<MediaPlayer>() {
            public MediaPlayer run() throws Exception {
                MediaPlayer mp = new MediaPlayer();
                try {
                    mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                        public boolean onError(MediaPlayer m, int what, int extra) {
                            // May run on a worker thread on old Android: always answer on the main thread,
                            // because the listener updates views and shows a toast.
                            HANDLER.post(new Runnable() {
                                public void run() {
                                    fail(key, "Could not play this voice message.");
                                }
                            });
                            return true;
                        }
                    });
                    // Pass an open file descriptor, not the path. On Android 2.2 - 2.3 the media
                    // server opens path-based sources itself, and it cannot read files in the
                    // app's private cache (owner-only permissions), so prepare() failed there.
                    java.io.FileInputStream fis = new java.io.FileInputStream(filePath);
                    try {
                        mp.setDataSource(fis.getFD());
                        mp.prepare();
                    } finally {
                        try {
                            fis.close();
                        } catch (Throwable ignored) {
                        }
                    }
                    return mp;
                } catch (Throwable t) {
                    try {
                        mp.release();
                    } catch (Throwable ignored) {
                    }
                    // Local playback problems are not network errors (previously an IOException
                    // from prepare() was reported as "Network error").
                    android.util.Log.w("VoicePlayer", "Could not prepare audio file", t);
                    throw new Exception("Could not play this voice message.");
                }
            }
        }, new Task.Done<MediaPlayer>() {
            public void onSuccess(MediaPlayer mp) {
                if (!key.equals(currentKey)) {
                    try {
                        mp.release();
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                player = mp;
                ready = true;
                mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    public void onCompletion(MediaPlayer m) {
                        HANDLER.removeCallbacks(TICKER);
                        try {
                            m.seekTo(0);
                        } catch (Throwable ignored) {
                        }
                        if (listener != null) listener.onVoiceState(key, false, 0, m.getDuration(), true, null);
                    }
                });
                try {
                    mp.start();
                    HANDLER.removeCallbacks(TICKER);
                    HANDLER.post(TICKER);
                    if (listener != null) listener.onVoiceState(key, true, 0, mp.getDuration(), false, null);
                } catch (Throwable t) {
                    fail(key, Errors.friendly(t));
                }
            }

            public void onError(String message) {
                fail(key, message);
            }
        });
    }

    private static void fail(String key, String message) {
        if (key.equals(currentKey)) {
            if (player != null) {
                try {
                    player.release();
                } catch (Throwable ignored) {
                }
            }
            player = null;
            ready = false;
            HANDLER.removeCallbacks(TICKER);
        }
        if (listener != null) listener.onVoiceState(key, false, 0, 0, false, message);
    }

    public static void seekTo(String key, int positionMs) {
        if (key == null || !key.equals(currentKey) || player == null || !ready) return;
        try {
            player.seekTo(positionMs);
            if (listener != null) listener.onVoiceState(key, player.isPlaying(), positionMs, player.getDuration(), false, null);
        } catch (Throwable ignored) {
        }
    }
}
