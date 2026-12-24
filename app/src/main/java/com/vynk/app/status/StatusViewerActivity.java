package com.vynk.app.status;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.StatusStore;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.media.VideoSurface;
import com.vynk.app.messaging.ChatActivity;
import com.vynk.app.messaging.SyncManager;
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

/**
 * Full-screen status viewer. Text and photo statuses move on by themselves; a tap on the left or
 * right side moves back or forward, and video statuses move on when they finish. The top bar and
 * the Reply button keep their own taps. The owner can see who viewed a status and delete it.
 */
public class StatusViewerActivity extends BaseActivity {
    public static final String EXTRA_USER_ID = "user_id";

    private static final int IMAGE_MS = 6000;
    private static final int TEXT_MS = 7000;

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
    private TextView btnReply;
    private View topBar;
    private VideoSurface videoView;
    private ProgressBar loading;
    private View captionView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean paused;
    private boolean deleting;
    private boolean replying;

    // Tap tracking: the top bar and the Reply button must not move to another status.
    private boolean downOnContent;
    private float downX;
    private float downY;

    // People who viewed the owner's current status.
    private List<String> currentViewers = new ArrayList<String>();
    private String viewersForStatusId;

    private final Runnable autoNext = new Runnable() {
        public void run() {
            if (isFinishing() || paused || items.isEmpty()) return;
            next();
        }
    };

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
        tvSeen.setPadding((int) (8 * d), (int) (6 * d), (int) (8 * d), (int) (6 * d));
        tvSeen.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showViewers();
            }
        });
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
        topBar = top;

        // Bottom bar: counter plus a Reply button for other people's statuses.
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding((int) (10 * d), 0, (int) (10 * d), (int) (10 * d));
        tvCounter = new TextView(this);
        tvCounter.setTextColor(0x99FFFFFF);
        tvCounter.setTextSize(11.5f);
        tvCounter.setGravity(Gravity.CENTER);
        tvCounter.setPadding(0, (int) (10 * d), 0, (int) (10 * d));
        bottom.addView(tvCounter, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        btnReply = new TextView(this);
        btnReply.setText("Reply");
        btnReply.setTextColor(0xFFFFFFFF);
        btnReply.setTextSize(13);
        btnReply.setTypeface(Typeface.DEFAULT_BOLD);
        btnReply.setGravity(Gravity.CENTER);
        btnReply.setBackgroundDrawable(Ui.roundRect(0x66000000, 18, this));
        btnReply.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
        btnReply.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openReply();
            }
        });
        bottom.addView(btnReply, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        root.addView(bottom, blp);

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
        btnReply.setVisibility(own ? View.GONE : View.VISIBLE);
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
                videoView.release();
            } catch (Throwable ignored) {
            }
            videoView = null;
        }
    }

    private void cancelAuto() {
        handler.removeCallbacks(autoNext);
    }

    private void scheduleAuto(long delayMs) {
        cancelAuto();
        if (delayMs <= 0 || paused) return;
        handler.postDelayed(autoNext, delayMs);
    }

    private void showCurrent() {
        cancelAuto();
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
        currentViewers = new ArrayList<String>();
        viewersForStatusId = null;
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
                        if (isFinishing() || index >= items.size() || items.get(index) != s) return;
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
            videoView = new VideoSurface(this);
            contentBox.addView(videoView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.FILL_PARENT));
            videoView.setListener(new VideoSurface.Listener() {
                public void onPrepared(MediaPlayer mp) {
                    if (isFinishing() || videoView == null || paused) return;
                    loading.setVisibility(View.GONE);
                    try {
                        mp.start();
                    } catch (Throwable ignored) {
                    }
                }

                public void onCompletion() {
                    if (isFinishing() || videoView == null || paused) return;
                    if (index >= items.size() || items.get(index) != s) return;
                    next();
                }

                public void onError() {
                    if (isFinishing() || videoView == null || index >= items.size() || items.get(index) != s) return;
                    loading.setVisibility(View.GONE);
                    toast("This device cannot play this video.");
                }
            });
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
                            videoView.play(file.getAbsolutePath());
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
            loadViewers(s.id);
        }

        // Text and photo statuses advance on their own; a video advances when it ends.
        if ("text".equals(s.kind)) scheduleAuto(TEXT_MS);
        else if ("image".equals(s.kind)) scheduleAuto(IMAGE_MS);
    }

    private void loadViewers(final String statusId) {
        if (!own) return;
        Task.run(new Task.Work<List<String>>() {
            public List<String> run() throws Exception {
                JSONArray arr = VynkApi.select("status_views?select=viewer_id&status_id=eq." + statusId + "&order=viewed_at.desc");
                List<String> ids = new ArrayList<String>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String uid = o.optString("viewer_id", null);
                    if (uid != null && uid.length() > 0 && !ids.contains(uid)) ids.add(uid);
                }
                if (!ids.isEmpty()) ProfileStore.refreshProfiles(StatusViewerActivity.this, ids);
                return ids;
            }
        }, new Task.Done<List<String>>() {
            public void onSuccess(List<String> ids) {
                if (isFinishing() || ids == null) return;
                if (index >= items.size() || !items.get(index).id.equals(statusId)) return;
                currentViewers = ids;
                viewersForStatusId = statusId;
                tvSeen.setText(ids.size() + (ids.size() == 1 ? " view" : " views"));
            }

            public void onError(String message) {
            }
        });
    }

    private void showViewers() {
        if (!own || items.isEmpty()) return;
        Status s = items.get(index);
        if (s == null) return;
        if (!s.id.equals(viewersForStatusId) || currentViewers.isEmpty()) {
            toast("No views yet.");
            return;
        }
        String[] names = new String[currentViewers.size()];
        for (int i = 0; i < currentViewers.size(); i++) {
            names[i] = ProfileStore.name(this, currentViewers.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle(currentViewers.size() == 1 ? "Seen by 1 person" : "Seen by " + currentViewers.size() + " people")
                .setItems(names, null)
                .setNegativeButton("Close", null)
                .show();
    }

    private void openReply() {
        if (replying || own || ownerId == null) return;
        replying = true;
        btnReply.setEnabled(false);
        btnReply.setText("Opening…");
        Task.run(new Task.Work<String>() {
            public String run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_other", ownerId);
                return VynkApi.rpcString("get_or_create_direct_conversation", a);
            }
        }, new Task.Done<String>() {
            public void onSuccess(String convId) {
                replying = false;
                if (isFinishing()) return;
                btnReply.setEnabled(true);
                btnReply.setText("Reply");
                if (convId == null || convId.length() == 0) {
                    toast("Could not open a chat with this person.");
                    return;
                }
                SyncManager.kick(StatusViewerActivity.this);
                ChatActivity.open(StatusViewerActivity.this, convId, "Replied to your status");
            }

            public void onError(String message) {
                replying = false;
                if (isFinishing()) return;
                btnReply.setEnabled(true);
                btnReply.setText("Reply");
                toast(Errors.friendly(new Exception(message)));
            }
        });
    }

    private void confirmDelete() {
        if (deleting || !own || items.isEmpty()) return;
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
        if (deleting || s == null) return;
        deleting = true;
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_status", s.id);
                VynkApi.rpcVoid("delete_my_status", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                deleting = false;
                if (isFinishing()) return;
                StatusStore.deleteLocal(StatusViewerActivity.this, s.id);
                // Remove this exact status, not whatever happens to be at the old index now.
                int pos = items.indexOf(s);
                if (pos < 0) return;
                boolean showingDeleted = index == pos;
                items.remove(pos);
                if (items.isEmpty()) {
                    finish();
                    return;
                }
                if (showingDeleted) index = Math.min(pos, items.size() - 1);
                else if (index > pos) index--;
                showCurrent();
            }

            public void onError(String message) {
                deleting = false;
                if (!isFinishing()) toast(Errors.friendly(new Exception(message)));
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

    private boolean pointIn(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE || root == null) return false;
        int[] loc = new int[2];
        v.getLocationInWindow(loc);
        int[] rootLoc = new int[2];
        root.getLocationInWindow(rootLoc);
        float left = loc[0] - rootLoc[0];
        float top = loc[1] - rootLoc[1];
        return x >= left && x <= left + v.getWidth() && y >= top && y <= top + v.getHeight();
    }

    private boolean isOnContent(float x, float y) {
        // Header buttons (Seen, Delete, Close) and the Reply button keep their own clicks.
        return !pointIn(topBar, x, y) && !pointIn(btnReply, x, y);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getAction();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            downY = ev.getY();
            downOnContent = isOnContent(downX, downY);
        } else if (action == MotionEvent.ACTION_UP) {
            if (downOnContent && isOnContent(ev.getX(), ev.getY())) {
                float slop = 24 * getResources().getDisplayMetrics().density;
                if (Math.abs(ev.getX() - downX) < slop && Math.abs(ev.getY() - downY) < slop) {
                    int w = root.getWidth();
                    if (w > 0) {
                        if (ev.getX() > w * 0.66f) {
                            next();
                            return true;
                        } else if (ev.getX() < w * 0.34f) {
                            previous();
                            return true;
                        }
                    }
                }
            }
            downOnContent = false;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            downOnContent = false;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paused) {
            paused = false;
            // Returning from the chat opened by Reply: start the current status again.
            if (!items.isEmpty()) showCurrent();
        }
    }

    @Override
    protected void onPause() {
        paused = true;
        cancelAuto();
        stopVideo();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelAuto();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}
