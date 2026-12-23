package com.vynk.app.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import com.vynk.app.R;
import com.vynk.app.VynkApp;
import com.vynk.app.util.Prefs;

/** Base for all VYNK screens. Applies the dark (default) or light theme before inflation. */
public abstract class BaseActivity extends Activity {
    protected Palette colors;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Prefs.isDark(this) ? R.style.Theme_Vynk : R.style.Theme_Vynk_Light);
        super.onCreate(savedInstanceState);
        colors = Palette.of(this);
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        View content = findViewById(android.R.id.content);
        // XML layouts use the dark palette as their default background; override it for the active theme.
        if (content instanceof android.view.ViewGroup && ((android.view.ViewGroup) content).getChildCount() > 0) {
            ((android.view.ViewGroup) content).getChildAt(0).setBackgroundColor(colors.bg);
        }
        themeRoot(content);
        onThemedContentView();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        themeRoot(view);
        onThemedContentView();
    }

    protected void themeRoot(View root) {
        if (root == null) return;
        root.setBackgroundColor(colors.bg);
        Ui.applyTheme(root, colors, this);
    }

    /** Called after the content view has been themed. */
    protected void onThemedContentView() {
    }

    protected void toast(String message) {
        if (message != null && message.length() > 0) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        VynkApp.activityStarted();
    }

    @Override
    protected void onStop() {
        super.onStop();
        VynkApp.activityStopped();
    }

    protected void refreshPalette() {
        colors = Palette.of(this);
    }

    /** Overridden by MainActivity to refresh the bottom bar unread badge. */
    public void updateBadge() {
    }
}
