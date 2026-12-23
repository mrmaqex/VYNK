package com.vynk.app.settings;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.database.ProfileStore;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;

import org.json.JSONObject;

/** Privacy settings enforced by the Supabase backend. */
public class PrivacyActivity extends ShellActivity {
    private static final String[] VALUES = {"everyone", "contacts", "nobody"};
    private static final String[] LABELS = {"Everyone", "My contacts", "Nobody"};

    private Profile own;
    private TextView tvLastSeen;
    private TextView tvOnline;
    private TextView tvProfile;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Privacy");
        own = ProfileStore.getOwn(this);
        if (own == null) {
            own = new Profile();
            own.id = com.vynk.app.auth.AuthManager.get().userId();
        }
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (26 * d));

        root.addView(sectionLabel("WHO CAN SEE", d));
        tvLastSeen = optionRow(root, "Last seen", "Show when you were last online", d, new Runnable() {
            public void run() {
                choose(0);
            }
        });
        tvOnline = optionRow(root, "Online status", "Show the green online dot", d, new Runnable() {
            public void run() {
                choose(1);
            }
        });
        tvProfile = optionRow(root, "Profile photo & bio", "Who can view your profile details", d, new Runnable() {
            public void run() {
                choose(2);
            }
        });

        root.addView(sectionLabel("MESSAGES", d));
        LinearLayout readRow = new LinearLayout(this);
        readRow.setOrientation(LinearLayout.HORIZONTAL);
        readRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        readRow.setPadding((int) (14 * d), (int) (11 * d), (int) (14 * d), (int) (11 * d));
        readRow.setBackgroundDrawable(Ui.roundRect(colors.card, 12, this));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        readRow.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView rt = new TextView(this);
        rt.setText("Read receipts");
        rt.setTextColor(colors.textPrimary);
        rt.setTextSize(15);
        rt.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(rt);
        TextView rs = new TextView(this);
        rs.setText("When off, others will not see blue ticks when you read their messages");
        rs.setTextColor(colors.textSecondary);
        rs.setTextSize(12.5f);
        texts.addView(rs);
        CheckBox cb = new CheckBox(this);
        cb.setChecked(own.privacyReadReceipts);
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                own.privacyReadReceipts = isChecked;
                savePrivacy();
            }
        });
        readRow.addView(cb);
        root.addView(readRow);

        TextView note = new TextView(this);
        note.setText("These settings are stored on the server and enforced for every request, so other apps cannot bypass them. Blocked users and reporting are under Settings > Blocked users; each profile also has Block and Report actions.");
        note.setTextColor(colors.textSecondary);
        note.setTextSize(12.5f);
        note.setPadding((int) (4 * d), (int) (16 * d), (int) (4 * d), 0);
        root.addView(note);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        render();
    }

    private TextView sectionLabel(String text, float d) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(colors.textSecondary);
        tv.setPadding((int) (6 * d), (int) (14 * d), 0, (int) (8 * d));
        return tv;
    }

    private TextView optionRow(LinearLayout parent, String title, String subtitle, float d, final Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        row.setBackgroundDrawable(Ui.roundRect(colors.card, 12, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (8 * d);
        row.setLayoutParams(lp);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(colors.textPrimary);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(t);
        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(colors.textSecondary);
        s.setTextSize(12.5f);
        texts.addView(s);
        TextView value = new TextView(this);
        value.setTextSize(13);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setTextColor(colors.primary);
        value.setPadding((int) (8 * d), (int) (6 * d), 0, (int) (6 * d));
        row.addView(value);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onClick.run();
            }
        });
        parent.addView(row);
        return value;
    }

    private void render() {
        tvLastSeen.setText(labelOf(own.privacyLastSeen) + " ▾");
        tvOnline.setText(labelOf(own.privacyOnline) + " ▾");
        tvProfile.setText(labelOf(own.privacyProfile) + " ▾");
    }

    private static String labelOf(String value) {
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(value)) return LABELS[i];
        return LABELS[0];
    }

    private void choose(final int which) {
        String current = which == 0 ? own.privacyLastSeen : (which == 1 ? own.privacyOnline : own.privacyProfile);
        int checked = 1;
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(current)) checked = i;
        String[] titles = {"Last seen", "Online status", "Profile photo & bio"};
        new AlertDialog.Builder(this)
                .setTitle(titles[which])
                .setSingleChoiceItems(LABELS, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int pos) {
                        d.dismiss();
                        if (which == 0) own.privacyLastSeen = VALUES[pos];
                        else if (which == 1) own.privacyOnline = VALUES[pos];
                        else own.privacyProfile = VALUES[pos];
                        render();
                        savePrivacy();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void savePrivacy() {
        ProfileStore.saveOwn(this, own);
        final String lastSeen = own.privacyLastSeen;
        final String online = own.privacyOnline;
        final String profile = own.privacyProfile;
        final boolean receipts = own.privacyReadReceipts;
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject a = new JSONObject();
                    a.put("p_display_name", JSONObject.NULL);
                    a.put("p_bio", JSONObject.NULL);
                    a.put("p_avatar_url", JSONObject.NULL);
                    a.put("p_privacy_last_seen", lastSeen);
                    a.put("p_privacy_online", online);
                    a.put("p_privacy_profile", profile);
                    a.put("p_privacy_read_receipts", receipts);
                    JSONObject row = VynkApi.rpcObject("update_my_profile", a);
                    Profile fresh = Profile.fromOwn(row);
                    if (fresh != null && fresh.id != null) {
                        Profile cached = ProfileStore.getOwn(PrivacyActivity.this);
                        if (cached != null) {
                            if (fresh.username == null) fresh.username = cached.username;
                            if (!row.has("privacy_last_seen")) fresh.privacyLastSeen = cached.privacyLastSeen;
                            if (!row.has("privacy_online")) fresh.privacyOnline = cached.privacyOnline;
                            if (!row.has("privacy_profile")) fresh.privacyProfile = cached.privacyProfile;
                            if (!row.has("privacy_read_receipts")) fresh.privacyReadReceipts = cached.privacyReadReceipts;
                        }
                        ProfileStore.saveOwn(PrivacyActivity.this, fresh);
                    }
                    SyncManager.kick(PrivacyActivity.this);
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
