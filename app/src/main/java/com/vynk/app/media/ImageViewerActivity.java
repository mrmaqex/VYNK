package com.vynk.app.media;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.messaging.Message;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;

import java.io.File;

/**
 * Full-screen photo and GIF viewer.
 *
 * Photos are always decoded from disk (never held as a full byte[] next to the bitmap) with
 * power-of-two sampling for the screen size and RGB_565 colour. That keeps a 5+ megapixel
 * camera photo under ~1 MB of heap, which old phones with a 16 MB heap can handle.
 */
public class ImageViewerActivity extends BaseActivity {
    private static final String EXTRA_MEDIA_PATH = "media_path";
    private static final String EXTRA_LOCAL_PATH = "local_path";
    private static final String EXTRA_MIME = "mime";
    private static final String EXTRA_CAPTION = "caption";

    private volatile boolean alive = true;
    private GifView gif;

    public static void open(Activity a, Message m) {
        Intent i = new Intent(a, ImageViewerActivity.class);
        i.putExtra(EXTRA_MEDIA_PATH, m.mediaPath);
        i.putExtra(EXTRA_LOCAL_PATH, m.localMediaPath);
        i.putExtra(EXTRA_MIME, m.mediaMime);
        i.putExtra(EXTRA_CAPTION, m.body);
        a.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            buildView();
        } catch (Throwable t) {
            // Never let the viewer take the whole app down (for example on a corrupt message).
            alive = false;
            toast("Could not open this photo.");
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        alive = false;
        if (gif != null) gif.stop();
        super.onDestroy();
    }

    private void buildView() {
        String mediaPath = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_MEDIA_PATH);
        String localPath = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_LOCAL_PATH);
        String mime = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_MIME);
        String caption = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CAPTION);
        boolean isGif = "image/gif".equals(mime);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        final FrameLayout center = new FrameLayout(this);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT);
        root.addView(center, clp);

        final ProgressBar progress = new ProgressBar(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        center.addView(progress, plp);

        if (caption != null && caption.trim().length() > 0) {
            TextView cap = new TextView(this);
            cap.setText(caption);
            cap.setTextColor(0xFFFFFFFF);
            cap.setTextSize(14);
            cap.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 18));
            cap.setBackgroundColor(0x99000000);
            FrameLayout.LayoutParams caplp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            caplp.gravity = Gravity.BOTTOM;
            root.addView(cap, caplp);
        }

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(0xFFFFFFFF);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        back.setBackgroundDrawable(Ui.circle(0x66000000));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
        blp.gravity = Gravity.TOP | Gravity.LEFT;
        blp.setMargins(Ui.dp(this, 12), Ui.dp(this, 16), 0, 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        root.addView(back, blp);

        setContentView(root);
        findViewById(android.R.id.content).setBackgroundColor(0xFF000000);

        if (isGif) {
            gif = new GifView(this);
            center.addView(gif, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
            loadGifBytes(localPath, mediaPath, progress);
            return;
        }

        final ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        center.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        if ((localPath == null || !new File(localPath).exists()) && mediaPath == null) {
            progress.setVisibility(View.GONE);
            toast("Photo is not available yet.");
            return;
        }

        final String lp = localPath;
        final String mp = mediaPath;
        final int reqSize = decodeSize();
        Task.run(new Task.Work<Bitmap>() {
            public Bitmap run() throws Exception {
                File src = resolvePhotoFile(lp, mp);
                if (src == null) return null;
                Bitmap b = decodeFile(src, reqSize, 1);
                if (b == null) {
                    // Out of memory even at screen size: clear caches and decode one step smaller.
                    ImageLoader.clearMemory();
                    b = decodeFile(src, reqSize, 2);
                }
                return b;
            }
        }, new Task.Done<Bitmap>() {
            public void onSuccess(Bitmap value) {
                if (!alive || isFinishing()) return;
                progress.setVisibility(View.GONE);
                if (value != null) {
                    image.setImageBitmap(value);
                } else {
                    toast("Could not open this photo.");
                }
            }

            public void onError(String message) {
                if (!alive || isFinishing()) return;
                progress.setVisibility(View.GONE);
                toast("Could not open this photo.");
            }
        });
    }

    /** Screen-sized decode target: sharp on the phone, but never more than 1280 px. */
    private int decodeSize() {
        int max = 480;
        try {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            max = Math.max(dm.widthPixels, dm.heightPixels);
        } catch (Throwable ignored) {
        }
        return Math.min(1280, Math.max(480, max));
    }

    /**
     * Returns a local file with the full photo: the sent original, the shared download cache,
     * or a fresh download saved into that cache. Runs on a worker thread.
     */
    private File resolvePhotoFile(String localPath, String mediaPath) throws Exception {
        if (localPath != null) {
            File local = new File(localPath);
            if (local.exists() && local.length() > 0) return local;
        }
        if (mediaPath == null) return null;
        File cached = ImageLoader.mediaFile(this, "media", mediaPath);
        if (cached.exists() && cached.length() > 0) return cached;
        byte[] data = VynkApi.download("media", mediaPath);
        if (data == null || data.length == 0) return null;
        try {
            ImageLoader.writeFile(cached, data);
        } catch (Throwable ignored) {
        }
        return cached.exists() && cached.length() > 0 ? cached : null;
    }

    private static Bitmap decodeFile(File file, int reqSize, int sampleMul) {
        Bitmap bmp = null;
        try {
            String path = file.getAbsolutePath();
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            int sample = 1;
            if (reqSize > 0 && bounds.outWidth > 0 && bounds.outHeight > 0) {
                while (bounds.outWidth / sample > reqSize || bounds.outHeight / sample > reqSize) {
                    sample *= 2;
                }
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, sample * Math.max(1, sampleMul));
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            bmp = BitmapFactory.decodeFile(path, opts);
        } catch (OutOfMemoryError e) {
            bmp = null;
        } catch (Throwable t) {
            bmp = null;
        }
        return bmp;
    }

    private interface BytesCallback {
        void onBytes(byte[] data);
    }

    private void loadGifBytes(final String localPath, final String mediaPath, final ProgressBar progress) {
        Task.run(new Task.Work<byte[]>() {
            public byte[] run() throws Exception {
                if (localPath != null && new File(localPath).exists()) return ImageLoader.readFile(new File(localPath));
                if (mediaPath == null) return null;
                File cached = ImageLoader.mediaFile(ImageViewerActivity.this, "media", mediaPath);
                if (cached.exists() && cached.length() > 0) return ImageLoader.readFile(cached);
                byte[] data = VynkApi.download("media", mediaPath);
                try {
                    ImageLoader.writeFile(cached, data);
                } catch (Throwable ignored) {
                }
                return data;
            }
        }, new Task.Done<byte[]>() {
            public void onSuccess(byte[] value) {
                if (!alive || isFinishing()) return;
                progress.setVisibility(View.GONE);
                if (value != null && gif != null && gif.setGifBytes(value)) return;
                toast("Could not open this GIF.");
            }

            public void onError(String message) {
                if (!alive || isFinishing()) return;
                progress.setVisibility(View.GONE);
                toast("Could not open this GIF.");
            }
        });
    }
}
