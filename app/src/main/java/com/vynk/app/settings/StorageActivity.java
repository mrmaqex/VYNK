package com.vynk.app.settings;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.database.Cursor;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.database.VynkDatabase;
import com.vynk.app.media.FileActions;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

/** Shows local storage use and lets the user clear cached photos, media and downloads. */
public class StorageActivity extends ShellActivity {
    private TextView tvCache;
    private TextView tvDownloads;
    private TextView tvDatabase;
    private TextView tvMessages;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Storage");
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (26 * d));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        card.setBackgroundDrawable(Ui.roundRect(colors.card, 14, this));
        tvCache = statRow(card, "Cached photos and media", d);
        tvDownloads = statRow(card, "Downloaded files", d);
        tvDatabase = statRow(card, "Local database", d);
        tvMessages = statRow(card, "Cached messages (offline access)", d);
        root.addView(card, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Button clearCache = Ui.button(this, colors, "Clear cached media", "primary");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp1.topMargin = (int) (16 * d);
        clearCache.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmClearCache();
            }
        });
        root.addView(clearCache, lp1);

        Button clearDownloads = Ui.button(this, colors, "Delete downloaded files", "ghost");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = (int) (8 * d);
        clearDownloads.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmClearDownloads();
            }
        });
        root.addView(clearDownloads, lp2);

        TextView note = new TextView(this);
        note.setText("Cached photos make chats open faster on slow connections. Clearing the cache does not delete your messages or any media stored on the server. Your pending (not yet sent) messages are kept.");
        note.setTextColor(colors.textSecondary);
        note.setTextSize(12.5f);
        note.setPadding((int) (4 * d), (int) (14 * d), (int) (4 * d), 0);
        root.addView(note);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        refresh();
    }

    private TextView statRow(LinearLayout parent, String label, float d) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, (int) (7 * d), 0, (int) (7 * d));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(colors.textPrimary);
        l.setTextSize(14.5f);
        row.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(this);
        v.setText("…");
        v.setTextColor(colors.primary);
        v.setTextSize(14.5f);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(v);
        parent.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return v;
    }

    private void refresh() {
        Task.runBackground(new Runnable() {
            public void run() {
                final long cache = ImageLoader.cacheSize(StorageActivity.this);
                final long dl = dirSize(FileActions.downloadsDir(StorageActivity.this));
                java.io.File dbFile = StorageActivity.this.getDatabasePath("vynk.db");
                final long dbSize = dbFile == null ? 0 : dbFile.length();
                int count = 0;
                try {
                    Cursor c = VynkDatabase.db(StorageActivity.this).rawQuery("SELECT COUNT(*) FROM messages", null);
                    if (c.moveToFirst()) count = c.getInt(0);
                    c.close();
                } catch (Throwable ignored) {
                }
                final int msgCount = count;
                Task.post(new Runnable() {
                    public void run() {
                        if (isFinishing() || tvCache == null) return;
                        tvCache.setText(TimeUtils.fileSize(cache));
                        tvDownloads.setText(TimeUtils.fileSize(dl));
                        tvDatabase.setText(TimeUtils.fileSize(dbSize));
                        tvMessages.setText(String.valueOf(msgCount));
                    }
                });
            }
        });
    }

    private static long dirSize(java.io.File dir) {
        if (dir == null || !dir.exists()) return 0;
        long total = 0;
        java.io.File[] files = dir.listFiles();
        if (files != null) for (java.io.File f : files) total += f.length();
        return total;
    }

    private void confirmClearCache() {
        new AlertDialog.Builder(this)
                .setTitle("Clear cached media?")
                .setMessage("Downloaded photos and media will be removed from this phone. They will download again when you open them.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        ImageLoader.clearCache(StorageActivity.this);
                        toast("Cache cleared");
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmClearDownloads() {
        new AlertDialog.Builder(this)
                .setTitle("Delete downloaded files?")
                .setMessage("Documents and media saved to the VYNK downloads folder will be deleted from this phone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        java.io.File dir = FileActions.downloadsDir(StorageActivity.this);
                        java.io.File[] files = dir.listFiles();
                        if (files != null) for (java.io.File f : files) f.delete();
                        toast("Downloads deleted");
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
