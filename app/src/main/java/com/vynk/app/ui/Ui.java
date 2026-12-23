package com.vynk.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** Small UI helpers that work on every supported Android version. */
public final class Ui {
    private Ui() {
    }

    public static int dp(Context c, float value) {
        return (int) (value * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable roundRect(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable roundRectStroke(int color, float radiusDp, int strokeColor, Context c) {
        GradientDrawable g = roundRect(color, radiusDp, c);
        g.setStroke(Math.max(1, dp(c, 1)), strokeColor);
        return g;
    }

    /** Rounded box with a stroke; uses the system density (safe to call without a Context). */
    public static GradientDrawable roundRectStroke(int color, float radiusDp, int strokeColor) {
        float density = android.content.res.Resources.getSystem().getDisplayMetrics().density;
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(radiusDp * density + 0.5f);
        g.setStroke(Math.max(1, (int) (density + 0.5f)), strokeColor);
        return g;
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    public interface OnDone {
        void run();
    }

    public interface OnText {
        void run(String text);
    }

    /** Applies the active palette to a view tree using simple tags. */
    public static void applyTheme(View root, Palette p, Context c) {
        if (root == null) return;
        Object tagObj = root.getTag();
        String tag = tagObj instanceof String ? (String) tagObj : null;

        if (root instanceof EditText) {
            GradientDrawable g = roundRect(p.inputBg, 10, c);
            g.setStroke(Math.max(1, dp(c, 1)), p.divider);
            root.setBackgroundDrawable(g);
            ((EditText) root).setTextColor(p.textPrimary);
            ((EditText) root).setHintTextColor(p.textSecondary);
        } else if (root instanceof Button) {
            Button b = (Button) root;
            if ("ghost".equals(tag)) {
                b.setBackgroundDrawable(roundRectStroke(0x00000000, 10, p.divider, c));
                b.setTextColor(p.textPrimary);
            } else if ("danger".equals(tag)) {
                b.setBackgroundDrawable(roundRectStroke(0x00000000, 10, p.error, c));
                b.setTextColor(p.error);
            } else if ("link".equals(tag)) {
                b.setBackgroundDrawable(null);
                b.setTextColor(p.primary);
            } else if ("small".equals(tag)) {
                b.setBackgroundDrawable(roundRect(p.bgSecondary, 8, c));
                b.setTextColor(p.primary);
            } else {
                b.setTextColor(0xFFFFFFFF);
            }
        } else if (root instanceof TextView) {
            int color = p.textPrimary;
            if ("secondary".equals(tag)) color = p.textSecondary;
            else if ("error".equals(tag)) color = p.error;
            else if ("accent".equals(tag)) color = p.primary;
            else if ("muted".equals(tag)) color = p.tick;
            else if ("success".equals(tag)) color = p.online;
            else if ("onprimary".equals(tag)) color = 0xFFFFFFFF;
            ((TextView) root).setTextColor(color);
        } else if (root instanceof ImageView) {
            if ("tint".equals(tag)) {
                if (p.dark) ((ImageView) root).clearColorFilter();
                else ((ImageView) root).setColorFilter(p.textSecondary);
            }
        }

        if (tag != null && tag.startsWith("bg:")) {
            String kind = tag.substring(3);
            if ("card".equals(kind)) {
                root.setBackgroundDrawable(roundRect(p.card, 12, c));
            } else if ("bg2".equals(kind)) {
                root.setBackgroundDrawable(roundRect(p.bgSecondary, 12, c));
            } else if ("bg".equals(kind)) {
                root.setBackgroundColor(p.bg);
            } else if ("input".equals(kind)) {
                root.setBackgroundDrawable(roundRectStroke(p.inputBg, 10, p.divider, c));
            } else if ("chip".equals(kind)) {
                root.setBackgroundDrawable(roundRect(p.inputBg, 14, c));
            }
        }

        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                applyTheme(g.getChildAt(i), p, c);
            }
        }
    }

    public static void toast(Context c, String msg) {
        if (c == null || msg == null) return;
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }

    public static void visible(View v, boolean show) {
        if (v != null) v.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /**
     * View.setAlpha(float) exists from Android 4.0 (API 11) only. On Android 2.2 - 2.3 the
     * alpha is applied to the image or background drawable instead, so old phones do not crash.
     */
    public static void setAlpha(View v, float alpha) {
        if (v == null) return;
        float clamped = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
        if (Build.VERSION.SDK_INT >= 11) {
            v.setAlpha(clamped);
            return;
        }
        int a = Math.round(clamped * 255f);
        if (v instanceof ImageView) {
            Drawable d = ((ImageView) v).getDrawable();
            if (d != null) d.setAlpha(a);
        } else if (v.getBackground() != null) {
            v.getBackground().setAlpha(a);
        }
    }

    public static String initialOf(String name) {
        if (name == null) return "?";
        String t = name.trim();
        if (t.length() == 0) return "?";
        return t.substring(0, 1).toUpperCase();
    }

    private static final int[] AVATAR_COLORS = {
            0xFF2D6CDF, 0xFF1F8A70, 0xFF8E5BD9, 0xFFC25E2A, 0xFFB03A5B, 0xFF2A7F9E, 0xFF6B7A2E, 0xFF39558C
    };

    public static int avatarColor(String seed) {
        if (seed == null || seed.length() == 0) return AVATAR_COLORS[0];
        int h = 0;
        for (int i = 0; i < seed.length(); i++) h = 31 * h + seed.charAt(i);
        return AVATAR_COLORS[Math.abs(h) % AVATAR_COLORS.length];
    }

    /** Creates a themed button after the content view was themed: primary, ghost or danger. */
    public static Button button(Context c, Palette p, String text, String style) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextSize(14);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setGravity(android.view.Gravity.CENTER);
        b.setPadding(dp(c, 12), dp(c, 11), dp(c, 12), dp(c, 11));
        b.setMinHeight(dp(c, 44));
        b.setMinWidth(dp(c, 44));
        if ("primary".equals(style)) {
            b.setBackgroundDrawable(roundRect(p.primary, 10, c));
            b.setTextColor(0xFFFFFFFF);
        } else if ("danger".equals(style)) {
            b.setBackgroundDrawable(roundRectStroke(0x00000000, 10, p.error, c));
            b.setTextColor(p.error);
        } else if ("accent".equals(style)) {
            b.setBackgroundDrawable(roundRectStroke(0x00000000, 10, p.primary, c));
            b.setTextColor(p.primary);
        } else {
            b.setBackgroundDrawable(roundRectStroke(0x00000000, 10, p.divider, c));
            b.setTextColor(p.textPrimary);
        }
        return b;
    }

    /** Chat wallpaper tint chosen in Settings > Appearance. */
    public static int wallpaperColor(Palette p, int index) {
        if (p.dark) {
            if (index == 1) return 0xFF0A1B33;
            if (index == 2) return 0xFF0D2238;
            if (index == 3) return 0xFF141F3A;
            return p.bg;
        }
        if (index == 1) return 0xFFE8F1EC;
        if (index == 2) return 0xFFF3EDF8;
        if (index == 3) return 0xFFFAF2E6;
        return p.bg;
    }

    public static String[] wallpaperNames() {
        return new String[]{"Midnight (default)", "Deep ocean", "Soft teal", "Warm dusk"};
    }

    public static int mixColor(int color, int background, float amount) {
        int r = (int) (Color.red(color) * amount + Color.red(background) * (1 - amount));
        int g = (int) (Color.green(color) * amount + Color.green(background) * (1 - amount));
        int b = (int) (Color.blue(color) * amount + Color.blue(background) * (1 - amount));
        return Color.rgb(r, g, b);
    }
}
