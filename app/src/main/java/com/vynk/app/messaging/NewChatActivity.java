package com.vynk.app.messaging;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.database.ProfileStore;
import com.vynk.app.groups.NewGroupActivity;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.profiles.ProfileActivity;
import com.vynk.app.profiles.UserListAdapter;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Json;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/** Find people by username or display name, then open their profile to start a chat. */
public class NewChatActivity extends ShellActivity {
    private EditText searchBox;
    private UserListAdapter adapter;
    private TextView hint;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private int requestSeq = 0;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Find people");
        setAction("New group", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(NewChatActivity.this, NewGroupActivity.class));
            }
        });
        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        searchBox = new EditText(this);
        searchBox.setHint("Search username or display name");
        searchBox.setSingleLine(true);
        searchBox.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        searchBox.setTextSize(15);
        searchBox.setTextColor(colors.textPrimary);
        searchBox.setHintTextColor(colors.textSecondary);
        searchBox.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        searchBox.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMargins((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (6 * d));
        root.addView(searchBox, slp);

        FrameLayout wrap = new FrameLayout(this);
        root.addView(wrap, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        wrap.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        hint = new TextView(this);
        hint.setText("Search for people by username or display name.");
        hint.setTextColor(colors.textSecondary);
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding((int) (28 * d), (int) (28 * d), (int) (28 * d), (int) (28 * d));
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        hlp.gravity = Gravity.CENTER;
        wrap.addView(hint, hlp);

        adapter = new UserListAdapter(this, colors, new UserListAdapter.Listener() {
            public void onClick(Profile p) {
                ProfileActivity.open(NewChatActivity.this, p.id);
            }
        });
        adapter.setShowRelation(false);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Profile p = (Profile) adapter.getItem(position);
                if (p != null) ProfileActivity.open(NewChatActivity.this, p.id);
            }
        });

        container.addView(root, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        searchBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                scheduleSearch(s.toString());
            }
        });
    }

    private void scheduleSearch(final String query) {
        if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
        pendingSearch = new Runnable() {
            public void run() {
                doSearch(query);
            }
        };
        handler.postDelayed(pendingSearch, 350);
    }

    private void doSearch(final String raw) {
        final String q = raw == null ? "" : raw.trim();
        final int seq = ++requestSeq;
        if (q.length() == 0) {
            adapter.setItems(new ArrayList<Profile>());
            hint.setText("Search for people by username or display name.");
            hint.setVisibility(View.VISIBLE);
            return;
        }
        hint.setText("Searching…");
        hint.setVisibility(View.VISIBLE);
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
                    p.bio = Json.str(o, "bio");
                    p.isOnline = Json.boolObj(o, "is_online");
                    p.lastSeenAt = Json.ts(o, "last_seen_at");
                    p.isContact = "contact".equals(Json.str(o, "relation"));
                    out.add(p);
                }
                return out;
            }
        }, new Task.Done<ArrayList<Profile>>() {
            public void onSuccess(ArrayList<Profile> value) {
                if (seq != requestSeq || isFinishing()) return;
                for (Profile p : value) ProfileStore.upsertPublic(NewChatActivity.this, p);
                adapter.setItems(value);
                if (value.isEmpty()) {
                    hint.setText("No users found for \u201C" + q + "\u201D.");
                    hint.setVisibility(View.VISIBLE);
                } else {
                    hint.setVisibility(View.GONE);
                }
            }

            public void onError(String message) {
                if (seq != requestSeq || isFinishing()) return;
                hint.setText(message);
                hint.setVisibility(View.VISIBLE);
            }
        });
    }
}
