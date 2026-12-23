package com.vynk.app.settings;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.ui.Palette;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Prefs;

/** Theme (dark default / light) and chat wallpaper selection. */
public class AppearanceActivity extends ShellActivity {
    private LinearLayout themeBox;
    private LinearLayout wallBox;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Appearance");
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (26 * d));

        root.addView(label("THEME", d));
        themeBox = new LinearLayout(this);
        themeBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(themeBox);

        root.addView(label("CHAT WALLPAPER", d));
        wallBox = new LinearLayout(this);
        wallBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(wallBox);

        TextView note = new TextView(this);
        note.setText("Dark mode is the default. The light theme keeps the same cobalt blue accents.");
        note.setTextColor(colors.textSecondary);
        note.setTextSize(12.5f);
        note.setPadding((int) (4 * d), (int) (14 * d), (int) (4 * d), 0);
        root.addView(note);

        sv.addView(root);
        container.addView(sv, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.FILL_PARENT, android.widget.FrameLayout.LayoutParams.FILL_PARENT));
        renderOptions();
    }

    private TextView label(String text, float d) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setTextColor(colors.textSecondary);
        tv.setPadding((int) (6 * d), (int) (14 * d), 0, (int) (8 * d));
        return tv;
    }

    private void renderOptions() {
        float d = getResources().getDisplayMetrics().density;
        themeBox.removeAllViews();
        String[] themes = {"Dark (default)", "Light"};
        for (int i = 0; i < 2; i++) {
            boolean selected = (i == 1) != Prefs.isDark(this);
            themeBox.addView(optionRow(themes[i], selected, d, new View.OnClickListener() {
                public void onClick(View v) {
                    Prefs.setDark(AppearanceActivity.this, true);
                    restartScreen();
                }
            }, new View.OnClickListener() {
                public void onClick(View v) {
                    Prefs.setDark(AppearanceActivity.this, false);
                    restartScreen();
                }
            }, -1));
        }

        wallBox.removeAllViews();
        String[] names = Ui.wallpaperNames();
        final Palette p = Palette.of(this);
        int current = Prefs.getWallpaper(this);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            final boolean selected = i == current;
            View swatch = new View(this);
            swatch.setBackgroundDrawable(Ui.roundRect(Ui.wallpaperColor(p, i), 8, this));
            final String name = names[i];
            wallBox.addView(optionRow(name, selected, d, null, null, i));
        }
    }

    /** Rebuilds this screen with the new theme. recreate() does not exist on Android 2.2 - 2.3. */
    private void restartScreen() {
        if (android.os.Build.VERSION.SDK_INT >= 11) {
            recreate();
            return;
        }
        android.content.Intent i = getIntent();
        finish();
        startActivity(i);
    }

    private View optionRow(String text, boolean selected, float d, View.OnClickListener dark, View.OnClickListener light, final int wallIndex) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (14 * d), (int) (13 * d), (int) (14 * d), (int) (13 * d));
        row.setBackgroundDrawable(selected ? Ui.roundRectStroke(colors.card, 12, colors.primary, this) : Ui.roundRect(colors.card, 12, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (8 * d);
        row.setLayoutParams(lp);

        if (wallIndex > 0) {
            View swatch = new View(this);
            swatch.setBackgroundDrawable(Ui.roundRect(Ui.wallpaperColor(colors, wallIndex), 8, this));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams((int) (30 * d), (int) (30 * d));
            slp.rightMargin = (int) (10 * d);
            row.addView(swatch, slp);
        }

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(colors.textPrimary);
        tv.setTextSize(15);
        tv.setTypeface(selected ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView mark = new TextView(this);
        mark.setText(selected ? "●" : "○");
        mark.setTextSize(16);
        mark.setTextColor(selected ? colors.primary : colors.textSecondary);
        row.addView(mark);

        if (wallIndex >= 0) {
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Prefs.setWallpaper(AppearanceActivity.this, wallIndex);
                    renderOptions();
                }
            });
        } else {
            boolean wantDark = text.startsWith("Dark");
            row.setOnClickListener(wantDark ? dark : light);
        }
        return row;
    }
}
