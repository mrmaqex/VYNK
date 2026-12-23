package com.vynk.app.settings;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.database.SyncStore;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Json;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Blocked accounts with one-tap unblock (enforced by the backend). */
public class BlockedActivity extends ShellActivity {
    private BlockedAdapter adapter;
    private TextView empty;
    private boolean loading;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Blocked users");
        float d = getResources().getDisplayMetrics().density;
        FrameLayout wrap = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        wrap.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        empty = new TextView(this);
        empty.setText("You have not blocked anyone.\nBlocked users cannot message or call you, and you will not see their statuses.");
        empty.setTextColor(colors.textSecondary);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding((int) (30 * d), (int) (30 * d), (int) (30 * d), (int) (30 * d));
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER;
        wrap.addView(empty, elp);
        container.addView(wrap, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        adapter = new BlockedAdapter();
        list.setAdapter(adapter);
        adapter.setItems(SyncStore.listBlocked(this));
        load();
    }

    private void load() {
        if (loading) return;
        loading = true;
        final android.content.Context app = getApplicationContext();
        Task.run(new Task.Work<ArrayList<Profile>>() {
            public ArrayList<Profile> run() throws Exception {
                JSONArray arr = VynkApi.rpcArray("list_blocked_users", new JSONObject());
                ArrayList<Profile> out = new ArrayList<Profile>();
                JSONArray ids = new JSONArray();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Profile p = new Profile();
                    p.id = Json.str(o, "user_id");
                    p.username = Json.str(o, "username");
                    p.displayName = Json.str(o, "display_name");
                    p.avatarUrl = Json.str(o, "avatar_url");
                    out.add(p);
                    JSONObject b = new JSONObject();
                    b.put("blocked_id", p.id);
                    ids.put(b);
                }
                SyncStore.replaceBlocked(app, ids);
                return out;
            }
        }, new Task.Done<ArrayList<Profile>>() {
            public void onSuccess(ArrayList<Profile> value) {
                loading = false;
                if (isFinishing()) return;
                adapter.setItems(value);
            }

            public void onError(String message) {
                loading = false;
                if (isFinishing()) return;
                adapter.setItems(SyncStore.listBlocked(BlockedActivity.this));
                showBanner(message + " Showing saved list.", true);
            }
        });
    }

    private void unblock(final Profile p, final Button button) {
        button.setEnabled(false);
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_user", p.id);
                VynkApi.rpcVoid("unblock_user", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                SyncStore.removeBlockedLocal(BlockedActivity.this, p.id);
                adapter.setItems(SyncStore.listBlocked(BlockedActivity.this));
                toast(p.nameOrUsername() + " unblocked");
                SyncManager.kick(BlockedActivity.this);
            }

            public void onError(String message) {
                button.setEnabled(true);
                showBanner(message, true);
            }
        });
    }

    private class BlockedAdapter extends BaseAdapter {
        private final List<Profile> items = new ArrayList<Profile>();

        public void setItems(List<Profile> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
            empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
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
            final Profile p = items.get(position);
            float d = getResources().getDisplayMetrics().density;
            LinearLayout row = new LinearLayout(BlockedActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (14 * d), (int) (10 * d), (int) (14 * d), (int) (10 * d));
            AvatarView av = new AvatarView(BlockedActivity.this);
            av.setSizeDp(44);
            av.setAvatar(p.avatarUrl, p.nameOrUsername(), false, colors);
            row.addView(av, new LinearLayout.LayoutParams((int) (44 * d), (int) (44 * d)));
            LinearLayout texts = new LinearLayout(BlockedActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = (int) (12 * d);
            row.addView(texts, tlp);
            TextView name = new TextView(BlockedActivity.this);
            name.setText(p.nameOrUsername());
            name.setTextColor(colors.textPrimary);
            name.setTextSize(15);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name);
            TextView handle = new TextView(BlockedActivity.this);
            handle.setText(p.username == null ? "" : "@" + p.username);
            handle.setTextColor(colors.textSecondary);
            handle.setTextSize(12.5f);
            texts.addView(handle);
            final Button btn = Ui.button(BlockedActivity.this, colors, "Unblock", "accent");
            btn.setTextSize(13);
            btn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    unblock(p, btn);
                }
            });
            row.addView(btn);
            return row;
        }
    }
}
