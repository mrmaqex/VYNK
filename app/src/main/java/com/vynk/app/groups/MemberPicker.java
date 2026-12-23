package com.vynk.app.groups;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.contacts.Contact;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.SyncStore;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Palette;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Json;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** Search box + checklist of contacts / users, used to create groups and add members. */
public class MemberPicker {
    public interface Listener {
        void onSelectionChanged(int count);
    }

    private final BaseActivity activity;
    private final Palette colors;
    private final Listener listener;
    private final Set<String> excludeIds;
    private final LinkedHashMap<String, Profile> selected = new LinkedHashMap<String, Profile>();
    private final List<Profile> shown = new ArrayList<Profile>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private int seq = 0;
    private boolean searchMode = false;
    private PickerAdapter adapter;
    private LinearLayout root;

    public MemberPicker(BaseActivity activity, Palette colors, Set<String> excludeIds, Listener listener) {
        this.activity = activity;
        this.colors = colors;
        this.excludeIds = excludeIds == null ? new HashSet<String>() : excludeIds;
        this.listener = listener;
    }

    public View getView() {
        if (root != null) return root;
        float d = activity.getResources().getDisplayMetrics().density;
        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        EditText search = new EditText(activity);
        search.setHint("Search all Vynk users to add");
        search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setTextSize(15);
        search.setTextColor(colors.textPrimary);
        search.setHintTextColor(colors.textSecondary);
        search.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        search.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMargins((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (6 * d));
        root.addView(search, slp);

        ListView list = new ListView(activity);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        adapter = new PickerAdapter();
        list.setAdapter(adapter);
        showContacts();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                schedule(s.toString());
            }
        });
        return root;
    }

    private void showContacts() {
        searchMode = false;
        shown.clear();
        for (Contact ct : SyncStore.listContacts(activity)) {
            if (excludeIds.contains(ct.id) || ct.id.equals(AuthManager.get().userId())) continue;
            Profile p = new Profile();
            p.id = ct.id;
            p.username = ct.username;
            p.displayName = ct.displayName;
            p.avatarUrl = ct.avatarUrl;
            p.isOnline = ct.isOnline;
            p.isContact = true;
            p.isFavorite = ct.favorite;
            shown.add(p);
        }
        adapter.notifyDataSetChanged();
    }

    private void schedule(final String query) {
        if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
        pendingSearch = new Runnable() {
            public void run() {
                doSearch(query == null ? "" : query.trim());
            }
        };
        handler.postDelayed(pendingSearch, 350);
    }

    private void doSearch(final String q) {
        final int mySeq = ++seq;
        if (q.length() == 0) {
            showContacts();
            return;
        }
        searchMode = true;
        Task.run(new Task.Work<ArrayList<Profile>>() {
            public ArrayList<Profile> run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_query", q);
                args.put("p_limit", 25);
                args.put("p_offset", 0);
                JSONArray arr = VynkApi.rpcArray("search_users", args);
                ArrayList<Profile> out = new ArrayList<Profile>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Profile p = new Profile();
                    p.id = Json.str(o, "id");
                    p.username = Json.str(o, "username");
                    p.displayName = Json.str(o, "display_name");
                    p.avatarUrl = Json.str(o, "avatar_url");
                    p.isOnline = Json.boolObj(o, "is_online");
                    p.isContact = "contact".equals(Json.str(o, "relation"));
                    out.add(p);
                }
                return out;
            }
        }, new Task.Done<ArrayList<Profile>>() {
            public void onSuccess(ArrayList<Profile> value) {
                if (mySeq != seq || activity.isFinishing()) return;
                shown.clear();
                for (Profile p : value) {
                    if (excludeIds.contains(p.id) || p.id.equals(AuthManager.get().userId())) continue;
                    ProfileStore.upsertPublic(activity, p);
                    shown.add(p);
                }
                adapter.notifyDataSetChanged();
            }

            public void onError(String message) {
                if (mySeq != seq || activity.isFinishing()) return;
                Ui.toast(activity, message);
            }
        });
    }

    private void toggle(Profile p) {
        if (p == null || p.id == null) return;
        if (selected.containsKey(p.id)) selected.remove(p.id);
        else selected.put(p.id, p);
        adapter.notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged(selected.size());
    }

    public int selectedCount() {
        return selected.size();
    }

    public List<Profile> selectedProfiles() {
        return new ArrayList<Profile>(selected.values());
    }

    public List<String> selectedIds() {
        return new ArrayList<String>(selected.keySet());
    }

    private class PickerAdapter extends BaseAdapter {
        public int getCount() {
            return shown.size();
        }

        public Object getItem(int position) {
            return shown.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            final Profile p = shown.get(position);
            float d = activity.getResources().getDisplayMetrics().density;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (12 * d), (int) (9 * d), (int) (16 * d), (int) (9 * d));

            CheckBox cb = new CheckBox(activity);
            cb.setChecked(selected.containsKey(p.id));
            cb.setClickable(false);
            cb.setFocusable(false);
            cb.setButtonDrawable(new android.graphics.drawable.StateListDrawable());
            cb.setBackgroundDrawable(Ui.roundRectStroke(selected.containsKey(p.id) ? colors.primary : 0x00000000, 6, selected.containsKey(p.id) ? colors.primary : colors.divider, activity));
            cb.setLayoutParams(new LinearLayout.LayoutParams((int) (22 * d), (int) (22 * d)));
            row.addView(cb);

            AvatarView avatar = new AvatarView(activity);
            avatar.setSizeDp(42);
            avatar.setAvatar(p.avatarUrl, p.nameOrUsername(), false, colors);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams((int) (42 * d), (int) (42 * d));
            alp.leftMargin = (int) (10 * d);
            row.addView(avatar, alp);

            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = (int) (10 * d);
            row.addView(texts, tlp);
            android.widget.TextView name = new android.widget.TextView(activity);
            name.setText(p.nameOrUsername());
            name.setTextColor(colors.textPrimary);
            name.setTextSize(15);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name);
            android.widget.TextView handle = new android.widget.TextView(activity);
            handle.setText((p.username == null ? "" : "@" + p.username) + (p.isContact ? "  ·  Contact" : ""));
            handle.setTextColor(colors.textSecondary);
            handle.setTextSize(12.5f);
            handle.setSingleLine(true);
            texts.addView(handle);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    toggle(p);
                }
            });
            return row;
        }
    }
}
