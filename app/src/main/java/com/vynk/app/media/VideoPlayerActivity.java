package com.vynk.app.media;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.messaging.Message;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Ui;

import java.io.File;

/** Plays received and sent videos with a file-descriptor based player (works on Android 2.2 - 5.1). */
public class VideoPlayerActivity extends BaseActivity {
    private static final String EXTRA_MEDIA_PATH = "media_path";
    private static final String EXTRA_LOCAL_PATH = "local_path";
    private static final String EXTRA_NAME = "name";

    private VideoSurface video;
    private ProgressBar progress;
    private MediaController controller;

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

        video = new VideoSurface(this);
        stage.addView(video, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        progress = new ProgressBar(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        stage.addView(progress, plp);

        setContentView(root);
        findViewById(android.R.id.content).setBackgroundColor(0xFF000000);

        video.setListener(new VideoSurface.Listener() {
            public void onPrepared(MediaPlayer mp) {
                if (isFinishing()) return;
                progress.setVisibility(View.GONE);
                setupController();
                try {
                    mp.start();
                    if (controller != null) controller.show(0);
                } catch (Throwable t) {
                    toast("This device cannot play this video.");
                }
            }

            public void onCompletion() {
                if (controller != null) {
                    try {
                        controller.show(0);
                    } catch (Throwable ignored) {
                    }
                }
            }

            public void onError() {
                if (isFinishing()) return;
                progress.setVisibility(View.GONE);
                toast("This device cannot play this video.");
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
            video.play(path);
        } catch (Throwable t) {
            progress.setVisibility(View.GONE);
            toast("This device cannot play this video.");
        }
    }

    private void setupController() {
        try {
            controller = new MediaController(this);
            controller.setAnchorView(video.getControllerAnchor());
            controller.setMediaPlayer(new MediaController.MediaPlayerControl() {
                public boolean canPause() {
                    return true;
                }

                public boolean canSeekBackward() {
                    return true;
                }

                public boolean canSeekForward() {
                    return true;
                }

                public int getAudioSessionId() {
                    try {
                        return video.getPlayer() == null ? 0 : video.getPlayer().getAudioSessionId();
                    } catch (Throwable t) {
                        return 0;
                    }
                }

                public int getBufferPercentage() {
                    return 100;
                }

                public int getCurrentPosition() {
                    try {
                        return video.getPlayer() == null ? 0 : video.getPlayer().getCurrentPosition();
                    } catch (Throwable t) {
                        return 0;
                    }
                }

                public int getDuration() {
                    try {
                        return video.getPlayer() == null ? 0 : video.getPlayer().getDuration();
                    } catch (Throwable t) {
                        return 0;
                    }
                }

                public boolean isPlaying() {
                    try {
                        return video.isPrepared() && video.getPlayer().isPlaying();
                    } catch (Throwable t) {
                        return false;
                    }
                }

                public void pause() {
                    try {
                        if (video.getPlayer() != null) video.getPlayer().pause();
                    } catch (Throwable ignored) {
                    }
                }

                public void seekTo(int pos) {
                    try {
                        if (video.getPlayer() != null) video.getPlayer().seekTo(pos);
                    } catch (Throwable ignored) {
                    }
                }

                public void start() {
                    try {
                        if (video.getPlayer() != null) video.getPlayer().start();
                    } catch (Throwable ignored) {
                    }
                }
            });
            controller.setEnabled(true);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onPause() {
        try {
            if (video != null) video.pause();
        } catch (Throwable ignored) {
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try {
            if (video != null) video.release();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
