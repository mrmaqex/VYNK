package com.vynk.app.settings;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.BuildConfig;
import com.vynk.app.MainActivity;
import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.auth.LoginActivity;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.notifications.SyncService;
import com.vynk.app.profiles.Profile;
import com.vynk.app.profiles.ProfileActivity;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.MainPanel;
import com.vynk.app.ui.Palette;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;

import org.json.JSONObject;

/** Settings tab: account card, app settings and log out. */
public class SettingsPanel extends MainPanel {
    private AvatarView avatar;
    private TextView tvName;
    private TextView tvHandle;
    private TextView tvEmail;

    public SettingsPanel(BaseActivity activity, Palette colors) {
        super(activity, colors);
    }

    @Override
    protected View build() {
        float d = activity.getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(activity);
        sv.setBackgroundColor(colors.bg);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (26 * d));

        // Profile card
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding((int) (14 * d), (int) (14 * d), (int) (14 * d), (int) (14 * d));
        card.setBackgroundDrawable(Ui.roundRect(colors.card, 14, activity));
        avatar = new AvatarView(activity);
        avatar.setSizeDp(56);
        card.addView(avatar, new LinearLayout.LayoutParams((int) (56 * d), (int) (56 * d)));
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = (int) (12 * d);
        card.addView(texts, tlp);
        tvName = new TextView(activity);
        tvName.setTextColor(colors.textPrimary);
        tvName.setTextSize(17);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tvName);
        tvHandle = new TextView(activity);
        tvHandle.setTextColor(colors.textSecondary);
        tvHandle.setTextSize(13);
        texts.addView(tvHandle);
        tvEmail = new TextView(activity);
        tvEmail.setTextColor(colors.textSecondary);
        tvEmail.setTextSize(12);
        tvEmail.setSingleLine(true);
        tvEmail.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(tvEmail);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String myId = AuthManager.get().userId();
                if (myId != null) ProfileActivity.open(activity, myId);
            }
        });
        root.addView(card, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView section1 = sectionLabel("SETTINGS", d);
        root.addView(section1);
        root.addView(row("Appearance", "Dark or light theme, chat wallpaper", d, 0));
        root.addView(row("Notifications", "Sounds, vibration, message previews, sync", d, 1));
        root.addView(row("Privacy", "Last seen, online status, read receipts", d, 2));
        root.addView(row("Blocked users", "Manage accounts you blocked", d, 3));

        root.addView(sectionLabel("STORAGE & ACCOUNT", d));
        root.addView(row("Storage", "Cached photos and media", d, 4));
        root.addView(row("Change password", "Update your account password", d, 5));
        root.addView(row("About VYNK", "Version " + BuildConfig.VYNK_VERSION, d, 6));

        TextView logout = new TextView(activity);
        logout.setText("Log out");
        logout.setTextSize(15);
        logout.setTypeface(Typeface.DEFAULT_BOLD);
        logout.setTextColor(colors.error);
        logout.setGravity(Gravity.CENTER);
        logout.setPadding(0, (int) (14 * d), 0, (int) (14 * d));
        logout.setBackgroundDrawable(Ui.roundRect(colors.card, 12, activity));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = (int) (10 * d);
        logout.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmLogout();
            }
        });
        root.addView(logout, llp);

        TextView footer = new TextView(activity);
        footer.setText("VYNK " + BuildConfig.VYNK_VERSION + " · STAY CONNECTED.");
        footer.setTextColor(colors.textSecondary);
        footer.setTextSize(11.5f);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, (int) (20 * d), 0, 0);
        root.addView(footer);

        sv.addView(root);
        return sv;
    }

    private TextView sectionLabel(String text, float d) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(colors.textSecondary);
        tv.setPadding((int) (6 * d), (int) (18 * d), 0, (int) (8 * d));
        return tv;
    }

    private View row(String title, String subtitle, float d, final int action) {
        LinearLayout r = new LinearLayout(activity);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        r.setBackgroundDrawable(Ui.roundRect(colors.card, 12, activity));
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        r.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextColor(colors.textPrimary);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(t);
        TextView s = new TextView(activity);
        s.setText(subtitle);
        s.setTextColor(colors.textSecondary);
        s.setTextSize(12.5f);
        texts.addView(s);
        TextView arrow = new TextView(activity);
        arrow.setText("›");
        arrow.setTextSize(22);
        arrow.setTextColor(colors.textSecondary);
        arrow.setPadding((int) (8 * d), 0, 0, 0);
        r.addView(arrow);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (8 * d);
        r.setLayoutParams(lp);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (action == 0) activity.startActivity(new Intent(activity, AppearanceActivity.class));
                else if (action == 1) activity.startActivity(new Intent(activity, NotificationsActivity.class));
                else if (action == 2) activity.startActivity(new Intent(activity, PrivacyActivity.class));
                else if (action == 3) activity.startActivity(new Intent(activity, BlockedActivity.class));
                else if (action == 4) activity.startActivity(new Intent(activity, StorageActivity.class));
                else if (action == 5) activity.startActivity(new Intent(activity, ChangePasswordActivity.class));
                else if (action == 6) activity.startActivity(new Intent(activity, AboutActivity.class));
            }
        });
        return r;
    }

    @Override
    public void refresh() {
        if (!isBuilt()) return;
        Profile own = ProfileStore.getOwn(activity);
        String myId = AuthManager.get().userId();
        String name = own == null ? "Vynk user" : own.nameOrUsername();
        String username = own == null ? null : own.username;
        if ((username == null || username.length() == 0) && AuthManager.get().getSession() != null) {
            username = AuthManager.get().getSession().username;
        }
        avatar.setAvatar(own == null ? null : own.avatarUrl, name, false, colors);
        tvName.setText(name);
        tvHandle.setText(username == null ? "" : "@" + username);
        String email = AuthManager.get().getSession() == null ? "" : AuthManager.get().getSession().email;
        tvEmail.setText(email == null ? "" : email);
    }

    public void confirmLogout() {
        new AlertDialog.Builder(activity)
                .setTitle("Log out of VYNK?")
                .setMessage("Your chats stay safely on the server. You will need to log in again on this phone.")
                .setPositiveButton("Log out", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        doLogout();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doLogout() {
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() {
                try {
                    SyncService.stop(activity);
                } catch (Throwable ignored) {
                }
                try {
                    JSONObject a = new JSONObject();
                    a.put("p_online", false);
                    com.vynk.app.networking.VynkApi.rpcVoid("heartbeat", a);
                } catch (Throwable ignored) {
                }
                AuthManager.get().logoutBlocking();
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (activity.isFinishing()) return;
                MainActivity.wipeLocalData(activity);
                Intent i = new Intent(activity, LoginActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                activity.startActivity(i);
                activity.finish();
            }

            public void onError(String message) {
                Ui.toast(activity, Errors.friendly(new Exception(message)));
            }
        });
    }
}
