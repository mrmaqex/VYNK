package com.vynk.app.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.vynk.app.R;

/** Secondary screen with a back arrow, title, optional text action and banner. */
public abstract class ShellActivity extends BaseActivity {
    protected FrameLayout container;
    protected TextView titleView;
    protected TextView actionView;
    protected TextView banner;
    private ImageView backButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_shell);
        container = (FrameLayout) findViewById(R.id.shellContainer);
        titleView = (TextView) findViewById(R.id.tvScreenTitle);
        actionView = (TextView) findViewById(R.id.tvScreenAction);
        banner = (TextView) findViewById(R.id.shellBanner);
        backButton = (ImageView) findViewById(R.id.btnBack);
        findViewById(R.id.shellDivider).setBackgroundColor(colors.divider);
        backButton.setColorFilter(colors.textPrimary);
        titleView.setTextColor(colors.textPrimary);
        actionView.setTextColor(colors.primary);
        backButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        onCreateShell(savedInstanceState);
    }

    protected abstract void onCreateShell(Bundle savedInstanceState);

    protected void setTitle(String title) {
        titleView.setText(title);
    }

    protected void setAction(String label, View.OnClickListener listener) {
        if (label == null) {
            actionView.setVisibility(View.GONE);
            return;
        }
        actionView.setText(label);
        actionView.setVisibility(View.VISIBLE);
        actionView.setOnClickListener(listener);
    }

    protected void hideBanner() {
        banner.setVisibility(View.GONE);
    }

    protected void showBanner(String text, boolean error) {
        if (text == null || text.length() == 0) {
            banner.setVisibility(View.GONE);
            return;
        }
        int bg = error ? (colors.dark ? 0xFF3A1A1A : 0xFFFDE8E8) : (colors.dark ? 0xFF12304F : 0xFFE3F0FF);
        banner.setBackgroundDrawable(Ui.roundRect(bg, 8, this));
        banner.setTextColor(error ? colors.error : colors.primary);
        banner.setText(text);
        banner.setVisibility(View.VISIBLE);
    }
}
