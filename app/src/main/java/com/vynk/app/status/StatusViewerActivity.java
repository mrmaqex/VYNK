package com.vynk.app.status;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.StatusStore;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Full-screen status viewer with progress segments, tap navigation, view receipts and delete. */
public class StatusViewerActivity extends BaseActivity {
    public static final String EXTRA_USER_ID = "user_id";

    private String ownerId;
    private boolean own;
    private List<Status> items = new ArrayList<Status>();
    private int index = 0;

    private FrameLayout root;
    private LinearLayout segments;
    private LinearLayout contentBox;
    private TextView tvCounter;
    private AvatarView avatar;
    private TextView tvName;
    private TextView tvTime;
    private TextView tvSeen;
    private ImageView btnDelete;
    private VideoView videoView;
    private ProgressBar loading;
    private View captionView;

    public static void open(Activity a, String userId) {
        Intent i = new Intent(a, StatusViewerActivity.class);
        i.putExtra(EXTRA_USER_ID, userId);
        a.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ownerId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_USER_ID);
        own = ownerId != null && ownerId.equals(AuthManager.get().userId());
        loadItems();
        buildUi();
        if (items.isEmpty()) {
            finish();
            return;
        }
        index = own ? items.size() - 1 : 0;
        showCurrent();
    }

    private void loadItems() {
        items.clear();
        for (Status s : StatusStore.listActive(this)) {
            if (ownerId != null && ownerId.equals(s.userId)) items.add(s);
        }
        Collections.sort(items, new Comparator<Status>() {
            public int compare(Status a, Status b) {
                return a.createdAt < b.createdAt ? -1 : (a.createdAt > b.createdAt ? 1 : 0);
            }
        });
    }

    private void buildUi() {
        float d = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(contentBox, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        // Top overlay: progress + header
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (6 * d));
        top.setBackgroundColor(0x66000000);
        segments = new LinearLayout(this);
        segments.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(segments, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, (int) (3 * d)));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, (int) (8 * d), 0, 0);
        avatar = new AvatarView(this);
        avatar.setSizeDp(34);
        header.addView(avatar, new LinearLayout.LayoutParams((int) (34 * d), (int) (34 * d)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = (int) (8 * d);
        header.addView(names, nlp);
        tvName = new TextView(this);
        tvName.setTextColor(0xFFFFFFFF);
        tvName.setTextSize(15);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(tvName);
        tvTime = new TextView(this);
        tvTime.setTextColor(0xCCFFFFFF);
        tvTime.setTextSize(11.5f);
        names.addView(tvTime);
        tvSeen = new TextView(this);
        tvSeen.setTextColor(0xCCFFFFFF);
        tvSeen.setTextSize(11.5f);
        tvSeen.setPadding((int) (6 * d), 0, (int) (6 * d), 0);
        header.addView(tvSeen);
        btnDelete = new ImageView(this);
        btnDelete.setImageResource(R.drawable.ic_trash);
        btnDelete.setColorFilter(0xFFFFFFFF);
        btnDelete.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
        btnDelete.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmDelete();
            }
        });
        header.addView(btnDelete, new LinearLayout.LayoutParams((int) (38 * d), (int) (38 * d)));
        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        close.setColorFilter(0xFFFFFFFF);
        close.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(close, new LinearLayout.LayoutParams((int) (38 * d), (int) (38 * d)));
        top.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        root.addView(top, tlp);

        tvCounter = new TextView(this);
        tvCounter.setTextColor(0x99FFFFFF);
        tvCounter.setTextSize(11.5f);
        tvCounter.setGravity(Gravity.CENTER);
        tvCounter.setPadding(0, (int) (10 * d), 0, (int) (10 * d));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.BOTTOM;
        root.addView(tvCounter, clp);

        loading = new ProgressBar(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        root.addView(loading, plp);
        loading.setVisibility(View.GONE);

        setContentView(root);
        findViewById(android.R.id.content).setBackgroundColor(0xFF000000);

        Profile p = ProfileStore.get(this, ownerId);
        String name = own ? "My status" : (p == null ? "Vynk user" : p.nameOrUsername());
        avatar.setAvatar(p == null ? null : p.avatarUrl, name, false, colors);
        tvName.setText(name);
        tvSeen.setVisibility(own ? View.VISIBLE : View.GONE);
        btnDelete.setVisibility(own ? View.VISIBLE : View.GONE);
    }

    private void buildSegments() {
        segments.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < items.size(); i++) {
            View seg = new View(this);
            seg.setBackgroundDrawable(Ui.roundRect(i <= index ? 0xFFFFFFFF : 0x66FFFFFF, 2, this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (3 * d), 1f);
            lp.rightMargin = i < items.size() - 1 ? (int) (3 * d) : 0;
            segments.addView(seg, lp);
        }
    }

    private void stopVideo() {
        if (videoView != null) {
            try {
                videoView.stopPlayback();
            } catch (Throwable ignored) {
            }
            videoView = null;
        }
    }

    private void showCurrent() {
        if (items.isEmpty()) {
            finish();
            return;
        }
        if (index < 0) index = 0;
        if (index >= items.size()) {
            finish();
            return;
        }
        final Status s = items.get(index);
        stopVideo();
        if (captionView != null) {
            root.removeView(captionView);
            captionView = null;
        }
        buildSegments();
        tvTime.setText(TimeUtils.timeAgo(s.createdAt) + " · " + TimeUtils.formatTime(s.createdAt));
        tvCounter.setText((index + 1) + " / " + items.size() + "  ·  Tap left or right to move");
        tvSeen.setText("");
        contentBox.removeAllViews();
        loading.setVisibility(View.GONE);

        if ("text".equals(s.kind)) {
            int bg = 0xFF176BFF;
            try {
                bg = Color.parseColor(s.background == null ? "#176BFF" : s.background);
            } catch (Throwable ignored) {
            }
            contentBox.setBackgroundColor(bg);
            contentBox.setGravity(Gravity.CENTER);
            TextView body = new TextView(this);
            body.setText(s.body == null ? "" : s.body);
            body.setTextColor(Color.WHITE);
            body.setTextSize(26);
            body.setTypeface(Typeface.DEFAULT_BOLD);
            body.setGravity(Gravity.CENTER);
            body.setLineSpacing(4f, 1.15f);
            int pad = Ui.dp(this, 30);
            body.setPadding(pad, Ui.dp(this, 120), pad, Ui.dp(this, 70));
            contentBox.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.FILL_PARENT));
        } else if ("image".equals(s.kind)) {
            contentBox.setBackgroundColor(0xFF000000);
            contentBox.setGravity(Gravity.CENTER);
            final ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            contentBox.addView(image, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.FILL_PARENT));
            if (s.caption != null && s.caption.trim().length() > 0) {
                TextView cap = new TextView(this);
                cap.setText(s.caption);
                cap.setTextColor(Color.WHITE);
                cap.setTextSize(15);
                cap.setGravity(Gravity.CENTER);
                cap.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 40));
                cap.setBackgroundColor(0x99000000);
                FrameLayout.LayoutParams caplp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                caplp.gravity = Gravity.BOTTOM;
                captionView = cap;
                root.addView(cap, caplp);
            }
            loading.setVisibility(View.VISIBLE);
            final String path = s.mediaPath;
            if (path != null) {
                ImageLoader.loadBitmap(this, image, 1280, "statuses", path, new ImageLoader.OnBitmap() {
                    public void onBitmap(boolean ok) {
                        if (isFinishing()) return;
                        loading.setVisibility(View.GONE);
                        if (!ok) toast("Could not load this photo.");
                    }
                });
            } else {
                loading.setVisibility(View.GONE);
            }
        } else if ("video".equals(s.kind)) {
            contentBox.setBackgroundColor(0xFF000000);
            contentBox.setGravity(Gravity.CENTER);
            videoView = new VideoView(this);
            contentBox.addView(videoView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.FILL_PARENT));
            if (s.caption != null && s.caption.trim().length() > 0) {
                TextView cap = new TextView(this);
                cap.setText(s.caption);
                cap.setTextColor(Color.WHITE);
                cap.setTextSize(14);
                cap.setGravity(Gravity.CENTER);
                cap.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 36));
                cap.setBackgroundColor(0x99000000);
                FrameLayout.LayoutParams caplp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                caplp.gravity = Gravity.BOTTOM;
                captionView = cap;
                root.addView(cap, caplp);
            }
            loading.setVisibility(View.VISIBLE);
            if (s.mediaPath != null) {
                ImageLoader.loadFile(this, "statuses", s.mediaPath, new ImageLoader.OnFile() {
                    public void onFile(File file) {
                        if (isFinishing() || videoView == null || index >= items.size() || items.get(index) != s) return;
                        loading.setVisibility(View.GONE);
                        if (file == null) {
                            toast("Could not download this video.");
                            return;
                        }
                        try {
                            videoView.setVideoPath(file.getAbsolutePath());
                            videoView.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                                public void onPrepared(MediaPlayer mp) {
                                    loading.setVisibility(View.GONE);
                                    videoView.start();
                                }
                            });
                            videoView.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                                public boolean onError(MediaPlayer mp, int what, int extra) {
                                    loading.setVisibility(View.GONE);
                                    toast("This device cannot play this video.");
                                    return true;
                                }
                            });
                        } catch (Throwable t) {
                            loading.setVisibility(View.GONE);
                            toast("This device cannot play this video.");
                        }
                    }
                });
            } else {
                loading.setVisibility(View.GONE);
            }
        }

        if (!own) {
            if (!s.viewed) {
                StatusStore.markViewed(this, s.id);
                s.viewed = true;
                Task.runBackground(new Runnable() {
                    public void run() {
                        try {
                            JSONObject a = new JSONObject();
                            a.put("p_status", s.id);
                            VynkApi.rpcVoid("view_status", a);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        } else {
            loadViewerCount(s.id);
        }
    }

    private void loadViewerCount(final String statusId) {
        Task.run(new Task.Work<Integer>() {
            public Integer run() throws Exception {
                JSONArray arr = VynkApi.select("status_views?select=viewer_id&status_id=eq." + statusId);
                return Integer.valueOf(arr.length());
            }
        }, new Task.Done<Integer>() {
            public void onSuccess(Integer value) {
                if (!isFinishing() && index < items.size() && items.get(index).id.equals(statusId)) {
                    tvSeen.setText(value.intValue() + (value.intValue() == 1 ? " view" : " views"));
                }
            }

            public void onError(String message) {
            }
        });
    }

    private void confirmDelete() {
        if (items.isEmpty()) return;
        final Status s = items.get(index);
        new AlertDialog.Builder(this)
                .setTitle("Delete status?")
                .setMessage("This status will be removed for everyone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        deleteStatus(s);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteStatus(final Status s) {
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_status", s.id);
                VynkApi.rpcVoid("delete_my_status", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                StatusStore.deleteLocal(StatusViewerActivity.this, s.id);
                items.remove(index);
                if (items.isEmpty()) {
                    finish();
                } else {
                    if (index >= items.size()) index = items.size() - 1;
                    showCurrent();
                }
            }

            public void onError(String message) {
                toast(Errors.friendly(new Exception(message)));
            }
        });
    }

    private void next() {
        if (index < items.size() - 1) {
            index++;
            showCurrent();
        } else {
            finish();
        }
    }

    private void previous() {
        if (index > 0) {
            index--;
            showCurrent();
        } else if (!own) {
            finish();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_UP && videoView == null) {
            int w = root.getWidth();
            if (w > 0) {
                if (ev.getX() > w * 0.66f) next();
                else if (ev.getX() < w * 0.34f) previous();
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onPause() {
        stopVideo();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}
