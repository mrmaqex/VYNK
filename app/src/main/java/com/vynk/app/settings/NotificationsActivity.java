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

import com.vynk.app.notifications.SyncService;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Prefs;

/** Notification sounds, vibration, previews and background sync interval. */
public class NotificationsActivity extends ShellActivity {
    private TextView tvInterval;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Notifications");
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (26 * d));

        root.addView(sectionLabel("ALERTS", d));
        root.addView(checkRow("Notification sound", "Play a sound for new messages and calls", Prefs.notifSound(this), new Toggle() {
            public void set(boolean value) {
                Prefs.settings(NotificationsActivity.this).edit().putBoolean(Prefs.KEY_NOTIF_SOUND, value).commit();
            }
        }, d));
        root.addView(checkRow("Vibration", "Vibrate for new messages and calls", Prefs.notifVibrate(this), new Toggle() {
            public void set(boolean value) {
                Prefs.settings(NotificationsActivity.this).edit().putBoolean(Prefs.KEY_NOTIF_VIBRATE, value).commit();
            }
        }, d));
        root.addView(checkRow("Message previews", "Show message text in notifications", Prefs.notifPreview(this), new Toggle() {
            public void set(boolean value) {
                Prefs.settings(NotificationsActivity.this).edit().putBoolean(Prefs.KEY_NOTIF_PREVIEW, value).commit();
            }
        }, d));

        root.addView(sectionLabel("BACKGROUND SYNC", d));
        root.addView(checkRow("Keep messages up to date", "Check for new messages while VYNK is closed", Prefs.syncEnabled(this), new Toggle() {
            public void set(boolean value) {
                Prefs.settings(NotificationsActivity.this).edit().putBoolean(Prefs.KEY_SYNC_ENABLED, value).commit();
                if (value) SyncService.start(NotificationsActivity.this);
                else SyncService.stop(NotificationsActivity.this);
            }
        }, d));

        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.HORIZONTAL);
        intervalRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        intervalRow.setPadding((int) (14 * d), (int) (13 * d), (int) (14 * d), (int) (13 * d));
        intervalRow.setBackgroundDrawable(Ui.roundRect(colors.card, 12, this));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.bottomMargin = (int) (8 * d);
        intervalRow.setLayoutParams(ilp);
        LinearLayout itexts = new LinearLayout(this);
        itexts.setOrientation(LinearLayout.VERTICAL);
        intervalRow.addView(itexts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView it = new TextView(this);
        it.setText("Check for new messages");
        it.setTextColor(colors.textPrimary);
        it.setTextSize(15);
        it.setTypeface(Typeface.DEFAULT_BOLD);
        itexts.addView(it);
        TextView isub = new TextView(this);
        isub.setText("Shorter intervals feel faster but use more battery and data");
        isub.setTextColor(colors.textSecondary);
        isub.setTextSize(12.5f);
        itexts.addView(isub);
        tvInterval = new TextView(this);
        tvInterval.setTextSize(13);
        tvInterval.setTypeface(Typeface.DEFAULT_BOLD);
        tvInterval.setTextColor(colors.primary);
        tvInterval.setText(Prefs.syncIntervalSeconds(this) + " sec");
        tvInterval.setPadding((int) (8 * d), (int) (6 * d), 0, (int) (6 * d));
        intervalRow.addView(tvInterval);
        intervalRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                chooseInterval();
            }
        });
        root.addView(intervalRow);

        TextView note = new TextView(this);
        note.setText("VYNK checks for new messages without Google Play Services, using a small background service and Android alarm timers. Opening a chat syncs immediately.");
        note.setTextColor(colors.textSecondary);
        note.setTextSize(12.5f);
        note.setPadding((int) (4 * d), (int) (14 * d), (int) (4 * d), 0);
        root.addView(note);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }

    private interface Toggle {
        void set(boolean value);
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

    private View checkRow(String title, String subtitle, boolean checked, final Toggle toggle, float d) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding((int) (14 * d), (int) (11 * d), (int) (14 * d), (int) (11 * d));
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
        CheckBox cb = new CheckBox(this);
        cb.setChecked(checked);
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                toggle.set(isChecked);
            }
        });
        row.addView(cb);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                CheckBox box = (CheckBox) ((android.view.ViewGroup) v).getChildAt(1);
                box.setChecked(!box.isChecked());
            }
        });
        return row;
    }

    private void chooseInterval() {
        final int[] values = {5, 8, 15, 30, 60};
        String[] labels = {"Every 5 seconds", "Every 8 seconds (balanced)", "Every 15 seconds", "Every 30 seconds", "Every minute (best battery)"};
        int checked = 1;
        int cur = Prefs.syncIntervalSeconds(this);
        for (int i = 0; i < values.length; i++) if (values[i] == cur) checked = i;
        new AlertDialog.Builder(this)
                .setTitle("Check for new messages")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        Prefs.settings(NotificationsActivity.this).edit().putInt(Prefs.KEY_SYNC_INTERVAL, values[which]).commit();
                        tvInterval.setText(values[which] + " sec");
                        if (Prefs.syncEnabled(NotificationsActivity.this)) SyncService.start(NotificationsActivity.this);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
