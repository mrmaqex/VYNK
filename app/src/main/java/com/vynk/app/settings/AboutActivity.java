package com.vynk.app.settings;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.BuildConfig;
import com.vynk.app.R;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;

/** About screen: logo, version, repository link and legal notes. */
public class AboutActivity extends ShellActivity {
    private static final String GITHUB = "https://github.com/mrmaqex/VYNK";

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("About VYNK");
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (22 * d), (int) (22 * d), (int) (22 * d), (int) (30 * d));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        root.addView(logo, new LinearLayout.LayoutParams((int) (120 * d), (int) (120 * d)));

        TextView name = new TextView(this);
        name.setText("VYNK");
        name.setTextColor(colors.textPrimary);
        name.setTextSize(30);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = (int) (10 * d);
        root.addView(name, nlp);

        TextView tag = new TextView(this);
        tag.setText("STAY CONNECTED.");
        tag.setTextColor(colors.primary);
        tag.setTextSize(12);
        tag.setTypeface(Typeface.DEFAULT_BOLD);
        tag.setGravity(Gravity.CENTER);
        root.addView(tag);

        TextView version = new TextView(this);
        version.setText("Version " + BuildConfig.VYNK_VERSION);
        version.setTextColor(colors.textSecondary);
        version.setTextSize(13.5f);
        version.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = (int) (4 * d);
        root.addView(version, vlp);

        TextView desc = new TextView(this);
        desc.setText("VYNK is a lightweight messaging app made for the old Android community. It brings private chats, groups, photos, voice messages, statuses and calls back to phones that can no longer run modern messengers.\n\nSupported Android versions: 2.2 Froyo (API 8) to 5.1 Lollipop (API 22).\nBuilt with Java and native Android views. No Google Play Services required.");
        desc.setTextColor(colors.textPrimary);
        desc.setTextSize(14.5f);
        desc.setLineSpacing(3f, 1.15f);
        desc.setPadding(0, (int) (18 * d), 0, 0);
        root.addView(desc);

        TextView github = new TextView(this);
        github.setText("github.com/mrmaqex/VYNK");
        github.setTextColor(colors.primary);
        github.setTextSize(14.5f);
        github.setTypeface(Typeface.DEFAULT_BOLD);
        github.setGravity(Gravity.CENTER);
        github.setPadding(0, (int) (18 * d), 0, (int) (8 * d));
        github.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB)));
                } catch (Throwable t) {
                    toast("No browser found. The repository is " + GITHUB);
                }
            }
        });
        root.addView(github);

        TextView legal = new TextView(this);
        legal.setText("Legal\n\nVYNK is free and open-source software released under the MIT License. Copyright (c) 2026 VYNK contributors.\n\nVYNK is an independent project. It is not affiliated with, endorsed by, or connected to WhatsApp, Meta, Google or Supabase.\n\nMessages, media, statuses and profiles are stored on the VYNK Supabase backend and protected with HTTPS and row level security. VYNK does not use end-to-end encryption: the server can read message content to deliver it. Do not use VYNK for secrets that need end-to-end protection.\n\nPackage: " + BuildConfig.APPLICATION_ID + " · Build " + BuildConfig.VYNK_VERSION);
        legal.setTextColor(colors.textSecondary);
        legal.setTextSize(12.5f);
        legal.setLineSpacing(2f, 1.12f);
        legal.setPadding(0, (int) (18 * d), 0, 0);
        root.addView(legal);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }
}
