package com.vynk.app.status;

import android.content.Intent;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.StatusStore;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.MainPanel;
import com.vynk.app.ui.Palette;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Status tab: my status card plus recent updates grouped by person. */
public class StatusPanel extends MainPanel {
    private LinearLayout myRow;
    private AvatarView myAvatar;
    private TextView myTitle;
    private TextView mySub;
    private TextView empty;
    private ListView list;
    private StatusAdapter adapter;
    private boolean loading;
    /** A refresh was asked for while a server load was still running. */
    private boolean reloadPending;

    public StatusPanel(BaseActivity activity, Palette colors) {
        super(activity, colors);
    }

    @Override
    protected View build() {
        float d = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        myRow = new LinearLayout(activity);
        myRow.setOrientation(LinearLayout.HORIZONTAL);
        myRow.setGravity(Gravity.CENTER_VERTICAL);
        myRow.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        myRow.setBackgroundColor(colors.bgSecondary);
        myAvatar = new AvatarView(activity);
        myAvatar.setSizeDp(50);
        myRow.addView(myAvatar, new LinearLayout.LayoutParams((int) (50 * d), (int) (50 * d)));
        LinearLayout myTexts = new LinearLayout(activity);
        myTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mtlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        mtlp.leftMargin = (int) (12 * d);
        myRow.addView(myTexts, mtlp);
        myTitle = new TextView(activity);
        myTitle.setText("My status");
        myTitle.setTextColor(colors.textPrimary);
        myTitle.setTextSize(16);
        myTitle.setTypeface(Typeface.DEFAULT_BOLD);
        myTexts.addView(myTitle);
        mySub = new TextView(activity);
        mySub.setTextSize(12.5f);
        mySub.setTextColor(colors.textSecondary);
        myTexts.addView(mySub);
        myRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String myId = AuthManager.get().userId();
                if (myId == null) return;
                if (ownStatuses().isEmpty()) {
                    activity.startActivity(new Intent(activity, StatusComposeActivity.class));
                } else {
                    StatusViewerActivity.open(activity, myId);
                }
            }
        });
        root.addView(myRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView header = new TextView(activity);
        header.setText("RECENT UPDATES");
        header.setTextSize(11.5f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(colors.textSecondary);
        header.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (6 * d));
        root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout wrap = new FrameLayout(activity);
        root.addView(wrap, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        list = new ListView(activity);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        wrap.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        empty = new TextView(activity);
        empty.setText("No status updates from your contacts yet.\nShare a text, photo or video that disappears after 24 hours.");
        empty.setTextColor(colors.textSecondary);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding((int) (30 * d), (int) (30 * d), (int) (30 * d), (int) (30 * d));
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER;
        wrap.addView(empty, elp);

        adapter = new StatusAdapter();
        list.setAdapter(adapter);
        return root;
    }

    private List<Status> ownStatuses() {
        String myId = AuthManager.get().userId();
        List<Status> out = new ArrayList<Status>();
        for (Status s : StatusStore.listActive(activity)) {
            if (s.userId != null && s.userId.equals(myId)) out.add(s);
        }
        return out;
    }

    @Override
    public void refresh() {
        if (!isBuilt()) return;
        Profile own = ProfileStore.getOwn(activity);
        String myId = AuthManager.get().userId();
        String myName = own == null ? "You" : own.nameOrUsername();
        myAvatar.setAvatar(own == null ? null : own.avatarUrl, myName, false, colors);
        updateMySubtitle();
        rebuildFromCache();
        loadFromServer();
    }

    private void updateMySubtitle() {
        List<Status> mine = ownStatuses();
        if (mine.isEmpty()) {
            mySub.setText("Tap to add a status update");
            mySub.setTextColor(colors.textSecondary);
        } else {
            Status last = mine.get(mine.size() - 1);
            mySub.setText(mine.size() + (mine.size() == 1 ? " update" : " updates") + " · " + TimeUtils.timeAgo(last.createdAt) + " · Tap to view");
            mySub.setTextColor(colors.primary);
        }
    }

    private void rebuildFromCache() {
        String myId = AuthManager.get().userId();
        List<Status> all = StatusStore.listActive(activity);
        LinkedHashMap<String, List<Status>> grouped = new LinkedHashMap<String, List<Status>>();
        for (Status s : all) {
            if (s.userId == null || s.userId.equals(myId)) continue;
            List<Status> g = grouped.get(s.userId);
            if (g == null) {
                g = new ArrayList<Status>();
                grouped.put(s.userId, g);
            }
            g.add(s);
        }
        List<Group> groups = new ArrayList<Group>();
        for (Map.Entry<String, List<Status>> e : grouped.entrySet()) {
            Group g = new Group();
            g.userId = e.getKey();
            g.items = e.getValue();
            g.allViewed = true;
            long latest = 0;
            for (Status s : g.items) {
                if (!s.viewed) g.allViewed = false;
                if (s.createdAt > latest) latest = s.createdAt;
            }
            g.latest = latest;
            groups.add(g);
            if (ProfileStore.get(activity, g.userId) == null) ProfileStore.refreshProfiles(activity, java.util.Collections.singletonList(g.userId));
        }
        // People with new updates come first, then the most recent update on top.
        java.util.Collections.sort(groups, new java.util.Comparator<Group>() {
            public int compare(Group a, Group b) {
                if (a.allViewed != b.allViewed) return a.allViewed ? 1 : -1;
                if (a.latest == b.latest) return 0;
                return a.latest < b.latest ? 1 : -1;
            }
        });
        adapter.setItems(groups);
        empty.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(ownStatuses().isEmpty()
                ? "No status updates from your contacts yet.\nShare a text, photo or video that disappears after 24 hours."
                : "No status updates from your contacts yet.\nTap My status above to see or delete your update.");
    }

    private void loadFromServer() {
        if (loading) {
            reloadPending = true;
            return;
        }
        loading = true;
        final String myId = AuthManager.get().userId();
        if (myId == null) {
            loading = false;
            return;
        }
        final BaseActivity act = activity;
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONArray statuses = VynkApi.select("statuses?select=*&order=created_at.desc");
                Set<String> viewed = new HashSet<String>();
                try {
                    JSONArray views = VynkApi.select("status_views?select=status_id&viewer_id=eq." + myId);
                    for (int i = 0; i < views.length(); i++) {
                        JSONObject v = views.optJSONObject(i);
                        if (v != null) viewed.add(v.optString("status_id"));
                    }
                } catch (Throwable ignored) {
                }
                StatusStore.replaceFromServer(act, statuses, viewed);
                // Refresh profiles of people who posted statuses
                List<String> owners = new ArrayList<String>();
                for (int i = 0; i < statuses.length(); i++) {
                    JSONObject s = statuses.optJSONObject(i);
                    if (s == null) continue;
                    String uid = s.optString("user_id", null);
                    if (uid != null && !owners.contains(uid)) owners.add(uid);
                }
                ProfileStore.refreshProfiles(act, owners);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                loading = false;
                if (activity.isFinishing() || !isBuilt()) return;
                updateMySubtitle();
                rebuildFromCache();
                if (reloadPending) {
                    reloadPending = false;
                    loadFromServer();
                }
            }

            public void onError(String message) {
                loading = false;
                if (reloadPending && !activity.isFinishing() && isBuilt()) {
                    reloadPending = false;
                    loadFromServer();
                }
            }
        });
    }

    @Override
    public boolean hasAdd() {
        return true;
    }

    @Override
    public boolean hasSearch() {
        return true;
    }

    @Override
    public void onAddAction() {
        activity.startActivity(new Intent(activity, StatusComposeActivity.class));
    }

    @Override
    public void onSearchAction() {
        activity.startActivity(new Intent(activity, com.vynk.app.messaging.NewChatActivity.class));
    }

    private static class Group {
        String userId;
        List<Status> items;
        boolean allViewed;
        long latest;
    }

    private class StatusAdapter extends BaseAdapter {
        private final List<Group> items = new ArrayList<Group>();

        public void setItems(List<Group> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
        }

        public int getCount() {
            return items.size();
        }

        public Object getItem(int position) {
            return items.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            final Group g = items.get(position);
            float d = activity.getResources().getDisplayMetrics().density;
            Profile p = ProfileStore.get(activity, g.userId);
            String name = p == null ? "Vynk user" : p.nameOrUsername();

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (14 * d), (int) (10 * d), (int) (14 * d), (int) (10 * d));

            FrameLayout avWrap = new FrameLayout(activity);
            AvatarView avatar = new AvatarView(activity);
            avatar.setSizeDp(50);
            avatar.setAvatar(p == null ? null : p.avatarUrl, name, false, colors);
            avWrap.addView(avatar, new FrameLayout.LayoutParams((int) (50 * d), (int) (50 * d)));
            View dot = new View(activity);
            dot.setBackgroundDrawable(Ui.circle(g.allViewed ? colors.textSecondary : colors.primary));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams((int) (13 * d), (int) (13 * d));
            dlp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
            avWrap.addView(dot, dlp);
            row.addView(avWrap, new FrameLayout.LayoutParams((int) (50 * d), (int) (50 * d)));

            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = (int) (12 * d);
            row.addView(texts, tlp);
            TextView tvName = new TextView(activity);
            tvName.setText(name);
            tvName.setTextColor(colors.textPrimary);
            tvName.setTextSize(15.5f);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            tvName.setSingleLine(true);
            tvName.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(tvName);
            TextView tvSub = new TextView(activity);
            tvSub.setText((g.allViewed ? "Viewed · " : "") + g.items.size() + (g.items.size() == 1 ? " update" : " updates") + " · " + TimeUtils.timeAgo(g.latest));
            tvSub.setTextColor(g.allViewed ? colors.textSecondary : colors.primary);
            tvSub.setTextSize(12.5f);
            texts.addView(tvSub);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    StatusViewerActivity.open(activity, g.userId);
                }
            });
            return row;
        }
    }
}
