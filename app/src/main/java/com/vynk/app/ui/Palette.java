package com.vynk.app.ui;

import android.content.Context;

import com.vynk.app.util.Prefs;

/** Colour palette for the dark (default) and light themes. */
public final class Palette {
    public int primary = 0xFF176BFF;
    public int primaryDark = 0xFF0F55D6;
    public int bg;
    public int bgSecondary;
    public int card;
    public int textPrimary;
    public int textSecondary;
    public int divider;
    public int bubbleMine = 0xFF176BFF;
    public int bubbleMineText = 0xFFFFFFFF;
    public int bubbleOther;
    public int bubbleOtherText;
    public int inputBg;
    public int tick;
    public int tickRead;
    public int online = 0xFF22C55E;
    public int error = 0xFFEF4444;
    public int warning = 0xFFF59E0B;
    public int overlay = 0xE6071426;
    public boolean dark;

    public static Palette of(Context c) {
        Palette p = new Palette();
        boolean dark = Prefs.isDark(c);
        p.dark = dark;
        if (dark) {
            p.bg = 0xFF071426;
            p.bgSecondary = 0xFF10243E;
            p.card = 0xFF142B49;
            p.textPrimary = 0xFFFFFFFF;
            p.textSecondary = 0xFFA9B7CC;
            p.divider = 0xFF1E3A5F;
            p.bubbleOther = 0xFF142B49;
            p.bubbleOtherText = 0xFFFFFFFF;
            p.inputBg = 0xFF10243E;
            p.tick = 0xFF8FA3BF;
            p.tickRead = 0xFF53B6FF;
        } else {
            p.bg = 0xFFF2F5FA;
            p.bgSecondary = 0xFFFFFFFF;
            p.card = 0xFFFFFFFF;
            p.textPrimary = 0xFF0B1B33;
            p.textSecondary = 0xFF5A6B85;
            p.divider = 0xFFDCE4EF;
            p.bubbleOther = 0xFFFFFFFF;
            p.bubbleOtherText = 0xFF0B1B33;
            p.inputBg = 0xFFE8EEF7;
            p.tick = 0xFF8A9BB5;
            p.tickRead = 0xFF176BFF;
        }
        return p;
    }
}
