package com.vynk.app.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.vynk.app.MainActivity;
import com.vynk.app.R;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.util.Task;

/** Password recovery using the one-time code from the Supabase Reset Password email. */
public class ForgotPasswordActivity extends BaseActivity {
    private EditText etRecoverEmail, etCode, etRecoverPassword, etRecoverConfirm;
    private Button btnSendCode, btnResetPassword;
    private TextView tvError, tvSentInfo;
    private View panelStep1, panelStep2;
    private String email;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_forgot);
        etRecoverEmail = (EditText) findViewById(R.id.etRecoverEmail);
        etCode = (EditText) findViewById(R.id.etCode);
        etRecoverPassword = (EditText) findViewById(R.id.etRecoverPassword);
        etRecoverConfirm = (EditText) findViewById(R.id.etRecoverConfirm);
        btnSendCode = (Button) findViewById(R.id.btnSendCode);
        btnResetPassword = (Button) findViewById(R.id.btnResetPassword);
        tvError = (TextView) findViewById(R.id.tvError);
        tvSentInfo = (TextView) findViewById(R.id.tvSentInfo);
        panelStep1 = findViewById(R.id.panelStep1);
        panelStep2 = findViewById(R.id.panelStep2);

        btnSendCode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendCode();
            }
        });
        btnResetPassword.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                resetPassword();
            }
        });
        findViewById(R.id.btnBackToLogin).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void showError(String msg) {
        tvError.setText(msg);
        tvError.setVisibility(View.VISIBLE);
    }

    private void sendCode() {
        final String value = etRecoverEmail.getText().toString().trim();
        if (value.length() == 0 || !value.contains("@")) {
            showError("Enter a valid email address.");
            return;
        }
        tvError.setVisibility(View.GONE);
        btnSendCode.setEnabled(false);
        Task.run(new Task.Work<Void>() {
            public Void run() throws Exception {
                AuthManager.get().recover(value);
                return null;
            }
        }, new Task.Done<Void>() {
            public void onSuccess(Void value) {
                btnSendCode.setEnabled(true);
                email = value0();
                panelStep1.setVisibility(View.GONE);
                panelStep2.setVisibility(View.VISIBLE);
                tvSentInfo.setText("If an account exists for " + email + ", a recovery code was sent. Enter the code from the email and choose a new password.");
            }

            private String value0() {
                return etRecoverEmail.getText().toString().trim();
            }

            public void onError(String message) {
                btnSendCode.setEnabled(true);
                showError(message);
            }
        });
    }

    private void resetPassword() {
        final String code = etCode.getText().toString().trim();
        final String pass = etRecoverPassword.getText().toString();
        final String confirm = etRecoverConfirm.getText().toString();
        if (code.length() < 4) {
            showError("Enter the recovery code from the email.");
            return;
        }
        if (pass.length() < 6) {
            showError("Password must be at least 6 characters.");
            return;
        }
        if (!pass.equals(confirm)) {
            showError("Passwords do not match.");
            return;
        }
        tvError.setVisibility(View.GONE);
        btnResetPassword.setEnabled(false);
        Task.run(new Task.Work<Session>() {
            public Session run() throws Exception {
                return AuthManager.get().completeRecovery(email, code, pass);
            }
        }, new Task.Done<Session>() {
            public void onSuccess(Session session) {
                btnResetPassword.setEnabled(true);
                com.vynk.app.notifications.SyncService.start(ForgotPasswordActivity.this);
                Intent i = new Intent(ForgotPasswordActivity.this, MainActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                finish();
            }

            public void onError(String message) {
                btnResetPassword.setEnabled(true);
                showError(message);
            }
        });
    }
}
