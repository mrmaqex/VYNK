package com.vynk.app.media;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import com.vynk.app.R;
import com.vynk.app.messaging.Message;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Ui;

import java.io.File;

/** Plays received and sent videos with the built-in VideoView. */
public class VideoPlayerActivity extends BaseActivity {
    private static final String EXTRA_MEDIA_PATH = "media_path";
    private static final String EXTRA_LOCAL_PATH = "local_path";
    private static final String EXTRA_NAME = "name";

    private VideoView videoView;
    private ProgressBar progress;

    public static void open(Activity a, Message m) {
        Intent i = new Intent(a, VideoPlayerActivity.class);
        i.putExtra(EXTRA_MEDIA_PATH, m.mediaPath);
        i.putExtra(EXTRA_LOCAL_PATH, m.localMediaPath);
        i.putExtra(EXTRA_NAME, m.mediaName);
        a.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String mediaPath = getIntent().getStringExtra(EXTRA_MEDIA_PATH);
        String localPath = getIntent().getStringExtra(EXTRA_LOCAL_PATH);
        String name = getIntent().getStringExtra(EXTRA_NAME);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(0xFFFFFFFF);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        TextView title = new TextView(this);
        title.setText(name == null ? "Video" : name);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 6);
        top.addView(title, tlp);
        root.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout stage = new FrameLayout(this);
        root.addView(stage, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        videoView = new VideoView(this);
        stage.addView(videoView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        progress = new ProgressBar(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        stage.addView(progress, plp);

        setContentView(root);
        findViewById(android.R.id.content).setBackgroundColor(0xFF000000);

        videoView.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
            public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                progress.setVisibility(View.GONE);
                toast("This device cannot play this video.");
                return true;
            }
        });

        if (localPath != null && new File(localPath).exists()) {
            startVideo(localPath);
        } else if (mediaPath != null) {
            ImageLoader.loadFile(this, "media", mediaPath, new ImageLoader.OnFile() {
                public void onFile(File file) {
                    if (isFinishing()) return;
                    if (file == null) {
                        progress.setVisibility(View.GONE);
                        toast("Could not download this video.");
                        return;
                    }
                    startVideo(file.getAbsolutePath());
                }
            });
        } else {
            progress.setVisibility(View.GONE);
            toast("Video is not available yet.");
        }
    }

    private void startVideo(String path) {
        try {
            MediaController controller = new MediaController(this);
            controller.setAnchorView(videoView);
            videoView.setMediaController(controller);
            videoView.setVideoPath(path);
            videoView.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                public void onPrepared(android.media.MediaPlayer mp) {
                    progress.setVisibility(View.GONE);
                    videoView.start();
                }
            });
            videoView.requestFocus();
        } catch (Throwable t) {
            progress.setVisibility(View.GONE);
            toast("This device cannot play this video.");
        }
    }

    @Override
    protected void onPause() {
        try {
            if (videoView != null && videoView.isPlaying()) videoView.pause();
        } catch (Throwable ignored) {
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try {
            if (videoView != null) videoView.stopPlayback();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
