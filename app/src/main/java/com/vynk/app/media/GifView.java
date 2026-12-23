package com.vynk.app.media;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Movie;
import android.os.Handler;
import android.os.SystemClock;
import android.view.View;

/** Animated GIF view built on android.graphics.Movie (available since Android 2.2, API 1). */
public class GifView extends View {
    private Movie movie;
    private long startAt;
    private boolean running;
    private final Handler handler = new Handler();
    private final Runnable ticker = new Runnable() {
        public void run() {
            if (movie != null && running) {
                invalidate();
                handler.postDelayed(this, 60);
            }
        }
    };

    public GifView(Context context) {
        super(context);
        setBackgroundColor(Color.TRANSPARENT);
    }

    /** Returns true when the bytes contain a decodable GIF. */
    public boolean setGifBytes(byte[] data) {
        if (data == null) return false;
        try {
            Movie m = Movie.decodeByteArray(data, 0, data.length);
            if (m == null) return false;
            movie = m;
            startAt = SystemClock.uptimeMillis();
            running = true;
            handler.removeCallbacks(ticker);
            handler.post(ticker);
            requestLayout();
            invalidate();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(ticker);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (movie != null && running) handler.post(ticker);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = 0;
        if (movie != null) {
            int mw = Math.max(1, movie.width());
            int mh = Math.max(1, movie.height());
            if (w <= 0) w = mw;
            h = (int) ((long) w * mh / mw);
        }
        if (h == 0) h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (movie == null || movie.width() <= 0 || movie.height() <= 0) return;
        long now = SystemClock.uptimeMillis();
        int dur = movie.duration();
        if (dur <= 0) dur = 1000;
        int rel = (int) ((now - startAt) % dur);
        movie.setTime(rel);
        float sx = (float) getWidth() / movie.width();
        float sy = (float) getHeight() / movie.height();
        canvas.save();
        canvas.scale(sx, sy);
        movie.draw(canvas, 0, 0);
        canvas.restore();
    }
}
