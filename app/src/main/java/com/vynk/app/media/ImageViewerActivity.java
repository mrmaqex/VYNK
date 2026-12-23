package com.vynk.app.media;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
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

/** Full-screen photo and GIF viewer. */
public class ImageViewerActivity extends BaseActivity {
    private static final String EXTRA_MEDIA_PATH = "media_path";
    private static final String EXTRA_LOCAL_PATH = "local_path";
    private static final String EXTRA_MIME = "mime";
    private static final String EXTRA_CAPTION = "caption";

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
        String mediaPath = getIntent().getStringExtra(EXTRA_MEDIA_PATH);
        String localPath = getIntent().getStringExtra(EXTRA_LOCAL_PATH);
        String mime = getIntent().getStringExtra(EXTRA_MIME);
        String caption = getIntent().getStringExtra(EXTRA_CAPTION);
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
            final GifView gif = new GifView(this);
            center.addView(gif, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
            loadBytes(localPath, mediaPath, new MessageAdapterBytes() {
                public void onBytes(byte[] data) {
                    progress.setVisibility(View.GONE);
                    if (data != null && gif.setGifBytes(data)) return;
                    Ui.toast(ImageViewerActivity.this, "Could not open this GIF.");
                }
            });
            return;
        }

        final ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        center.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        if (localPath != null && new File(localPath).exists()) {
            final String lp = localPath;
            Task.run(new Task.Work<Bitmap>() {
                public Bitmap run() throws Exception {
                    return ImageLoader.decodeSampled(ImageLoader.readFile(new File(lp)), 1280);
                }
            }, new Task.Done<Bitmap>() {
                public void onSuccess(Bitmap value) {
                    progress.setVisibility(View.GONE);
                    if (value != null) image.setImageBitmap(value);
                }

                public void onError(String message) {
                    progress.setVisibility(View.GONE);
                    toast("Could not open this photo.");
                }
            });
        } else if (mediaPath != null) {
            ImageLoader.loadBitmap(this, image, 1280, "media", mediaPath, new ImageLoader.OnBitmap() {
                public void onBitmap(boolean ok) {
                    progress.setVisibility(View.GONE);
                    if (!ok) toast("Could not download this photo.");
                }
            });
        } else {
            progress.setVisibility(View.GONE);
            toast("Photo is not available yet.");
        }
    }

    private interface MessageAdapterBytes {
        void onBytes(byte[] data);
    }

    private void loadBytes(final String localPath, final String mediaPath, final MessageAdapterBytes cb) {
        Task.run(new Task.Work<byte[]>() {
            public byte[] run() throws Exception {
                if (localPath != null && new File(localPath).exists()) return ImageLoader.readFile(new File(localPath));
                if (mediaPath == null) return null;
                File cached = ImageLoader.cachedFile(ImageViewerActivity.this, "media/" + mediaPath);
                if (cached.exists() && cached.length() > 0) return ImageLoader.readFile(cached);
                byte[] data = VynkApi.download("media", mediaPath);
                ImageLoader.writeFile(cached, data);
                return data;
            }
        }, new Task.Done<byte[]>() {
            public void onSuccess(byte[] value) {
                cb.onBytes(value);
            }

            public void onError(String message) {
                cb.onBytes(null);
            }
        });
    }
}
