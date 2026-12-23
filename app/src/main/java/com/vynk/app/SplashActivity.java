package com.vynk.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.auth.LoginActivity;
import com.vynk.app.auth.Session;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.util.Task;

/** Shows the VYNK mark and restores an existing session before opening the app. */
public class SplashActivity extends BaseActivity {
    private boolean routed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        TextView version = (TextView) findViewById(R.id.tvVersion);
        version.setText("Version " + BuildConfig.VYNK_VERSION);
        final ProgressBar progress = (ProgressBar) findViewById(R.id.progress);
        progress.setVisibility(View.VISIBLE);

        Task.run(new Task.Work<Boolean>() {
            public Boolean run() {
                AuthManager auth = AuthManager.get();
                Session s = auth.getSession();
                if (s == null) return Boolean.FALSE;
                if (s.isExpiredSoon() && s.refreshToken != null) {
                    auth.forceRefresh();
                }
                return Boolean.valueOf(auth.isLoggedIn());
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean loggedIn) {
                route(loggedIn.booleanValue());
            }

            public void onError(String message) {
                route(AuthManager.get().isLoggedIn());
            }
        });
        // Never leave the user on the splash screen if a request hangs.
        new Handler().postDelayed(new Runnable() {
            public void run() {
                route(AuthManager.get().isLoggedIn());
            }
        }, 6000);
    }

    private void route(boolean loggedIn) {
        if (routed || isFinishing()) return;
        routed = true;
        Intent i = new Intent(this, loggedIn ? MainActivity.class : LoginActivity.class);
        startActivity(i);
        finish();
    }
}
