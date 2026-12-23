package com.vynk.app.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.vynk.app.MainActivity;
import com.vynk.app.R;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.util.Task;

import org.json.JSONObject;

/** Email + password sign in with automatic session save. */
public class LoginActivity extends BaseActivity {
    private EditText etEmail, etPassword;
    private Button btnLogin;
    private TextView tvError;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (AuthManager.get().isLoggedIn()) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_login);
        etEmail = (EditText) findViewById(R.id.etEmail);
        etPassword = (EditText) findViewById(R.id.etPassword);
        btnLogin = (Button) findViewById(R.id.btnLogin);
        tvError = (TextView) findViewById(R.id.tvError);

        btnLogin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doLogin();
            }
        });
        // Hardware keyboards (common on old phones) and some IMEs: ENTER in the password field signs in.
        etPassword.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        etPassword.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_UNSPECIFIED
                        || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                    doLogin();
                    return true;
                }
                return false;
            }
        });
        findViewById(R.id.tvForgot).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(LoginActivity.this, ForgotPasswordActivity.class));
            }
        });
        findViewById(R.id.btnRegister).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(LoginActivity.this, RegisterActivity.class));
            }
        });
    }

    private void showError(String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    private void doLogin() {
        final String email = etEmail.getText().toString().trim();
        final String password = etPassword.getText().toString();
        if (email.length() == 0 || !email.contains("@")) {
            showError("Enter a valid email address.");
            return;
        }
        if (password.length() == 0) {
            showError("Enter your password.");
            return;
        }
        tvError.setVisibility(View.GONE);
        btnLogin.setEnabled(false);
        btnLogin.setText("Signing in…");
        Task.run(new Task.Work<Session>() {
            public Session run() throws Exception {
                return AuthManager.get().login(email, password);
            }
        }, new Task.Done<Session>() {
            public void onSuccess(Session session) {
                btnLogin.setEnabled(true);
                btnLogin.setText(R.string.login);
                Task.runBackground(new Runnable() {
                    public void run() {
                        try {
                            JSONObject res = com.vynk.app.networking.VynkApi.rpcObject("vynk_sync", new JSONObject().put("p_since", "1970-01-01T00:00:00Z"));
                            JSONObject p = res.optJSONObject("profile");
                            if (p != null) {
                                AuthManager.get().updateCachedProfile(p.optString("username", null), p.optString("display_name", null));
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
                com.vynk.app.notifications.SyncService.start(LoginActivity.this);
                Intent i = new Intent(LoginActivity.this, MainActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                finish();
            }

            public void onError(String message) {
                btnLogin.setEnabled(true);
                btnLogin.setText(R.string.login);
                showError(message);
            }
        });
    }
}
