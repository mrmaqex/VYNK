package com.vynk.app.media;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import java.io.FileInputStream;

/**
 * Small video surface built on SurfaceView + MediaPlayer.
 *
 * The player always gets an open file descriptor instead of a path. On Android 2.2 - 2.3 the
 * media server opens path-based sources itself and cannot read files in the app's private cache
 * (owner-only permissions), so VideoView.setVideoPath() failed there with error (1, -2147483648).
 * A descriptor opened by the app works on every version from API 8 to API 22.
 */
public class VideoSurface extends FrameLayout implements SurfaceHolder.Callback {
    public interface Listener {
        void onPrepared(MediaPlayer mp);
        void onCompletion();
        void onError();
    }

    private final SurfaceView surface;
    private SurfaceHolder holder;
    private MediaPlayer player;
    private String pendingPath;
    private Listener listener;
    private boolean prepared;

    public VideoSurface(Context c) {
        super(c);
        surface = new SurfaceView(c);
        addView(surface, new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));
        SurfaceHolder h = surface.getHolder();
        h.addCallback(this);
        try {
            h.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
        } catch (Throwable ignored) {
        }
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /** The view to anchor a MediaController to. */
    public View getControllerAnchor() {
        return surface;
    }

    public MediaPlayer getPlayer() {
        return player;
    }

    public boolean isPrepared() {
        return player != null && prepared;
    }

    /** Starts a local video file as soon as the surface is ready. */
    public void play(String path) {
        pendingPath = path;
        if (holder != null) open();
    }

    public void pause() {
        try {
            if (player != null && prepared && player.isPlaying()) player.pause();
        } catch (Throwable ignored) {
        }
    }

    /** Stops playback and forgets the current file. */
    public void release() {
        pendingPath = null;
        releasePlayer();
    }

    private void releasePlayer() {
        prepared = false;
        if (player != null) {
            try {
                player.reset();
            } catch (Throwable ignored) {
            }
            try {
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
    }

    private void open() {
        releasePlayer();
        if (pendingPath == null || holder == null) return;
        final MediaPlayer mp = new MediaPlayer();
        player = mp;
        try {
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer m) {
                    if (m != player) return;
                    prepared = true;
                    if (listener != null) listener.onPrepared(m);
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer m) {
                    if (m == player && listener != null) listener.onCompletion();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer m, int what, int extra) {
                    if (m == player) {
                        releasePlayer();
                        if (listener != null) listener.onError();
                    }
                    return true;
                }
            });
            FileInputStream fis = new FileInputStream(pendingPath);
            try {
                mp.setDataSource(fis.getFD());
                mp.setDisplay(holder);
            } finally {
                try {
                    fis.close();
                } catch (Throwable ignored) {
                }
            }
            mp.prepareAsync();
        } catch (Throwable t) {
            releasePlayer();
            if (listener != null) listener.onError();
        }
    }

    public void surfaceCreated(SurfaceHolder h) {
        holder = h;
        if (pendingPath != null) open();
    }

    public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
    }

    public void surfaceDestroyed(SurfaceHolder h) {
        holder = null;
        releasePlayer();
    }
}
