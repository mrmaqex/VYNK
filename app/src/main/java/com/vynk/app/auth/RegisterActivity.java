package com.vynk.app.auth;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.vynk.app.MainActivity;
import com.vynk.app.R;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.media.MediaCompressor;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.util.Task;
import com.vynk.app.util.Validators;

import org.json.JSONObject;

import java.io.InputStream;

/** Creates a Vynk account: email, username, display name, password and optional profile picture. */
public class RegisterActivity extends BaseActivity {
    private static final int REQ_PICK_AVATAR = 41;

    private EditText etDisplayName, etUsername, etEmail, etPassword, etConfirm;
    private Button btnCreate;
    private TextView tvError;
    private AvatarView avatarPreview;
    private byte[] avatarBytes;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        etDisplayName = (EditText) findViewById(R.id.etDisplayName);
        etUsername = (EditText) findViewById(R.id.etUsername);
        etEmail = (EditText) findViewById(R.id.etEmail);
        etPassword = (EditText) findViewById(R.id.etPassword);
        etConfirm = (EditText) findViewById(R.id.etConfirm);
        btnCreate = (Button) findViewById(R.id.btnCreate);
        tvError = (TextView) findViewById(R.id.tvError);
        avatarPreview = (AvatarView) findViewById(R.id.avatarPreview);
        avatarPreview.setAvatar(null, "V", false, colors);

        findViewById(R.id.btnPickAvatar).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    startActivityForResult(Intent.createChooser(i, "Choose a profile picture"), REQ_PICK_AVATAR);
                } catch (Throwable t) {
                    toast("No gallery app found.");
                }
            }
        });
        findViewById(R.id.btnLoginLink).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        btnCreate.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doRegister();
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_AVATAR && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            Task.run(new Task.Work<byte[]>() {
                public byte[] run() throws Exception {
                    InputStream in = getContentResolver().openInputStream(uri);
                    try {
                        byte[] raw = MediaCompressor.readLimited(in, 12 * 1024 * 1024);
                        return MediaCompressor.compressAvatar(raw);
                    } finally {
                        try {
                            in.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }, new Task.Done<byte[]>() {
                public void onSuccess(byte[] value) {
                    if (value == null) {
                        toast("Could not read that picture.");
                        return;
                    }
                    avatarBytes = value;
                    Bitmap bmp = ImageLoader.decodeSampled(value, 256);
                    avatarPreview.setLocalBitmap(bmp, etDisplayName.getText().toString().trim().length() > 0 ? etDisplayName.getText().toString().trim() : "V");
                }

                public void onError(String message) {
                    toast(message);
                }
            });
        }
    }

    private void showError(String msg) {
        tvError.setText(msg);
        tvError.setVisibility(View.VISIBLE);
    }

    private void doRegister() {
        final String displayName = etDisplayName.getText().toString().trim();
        final String username = etUsername.getText().toString().trim().toLowerCase();
        final String email = etEmail.getText().toString().trim();
        final String password = etPassword.getText().toString();
        final String confirm = etConfirm.getText().toString();

        if (displayName.length() < 1 || displayName.length() > 50) {
            showError("Display name must be 1 to 50 characters.");
            return;
        }
        if (!Validators.isValidUsername(username)) {
            showError("Username must be 3-20 characters: a-z, 0-9 and underscore.");
            return;
        }
        if (email.length() == 0 || !Validators.isValidEmail(email)) {
            showError("Enter a valid email address.");
            return;
        }
        if (password.length() < 6) {
            showError("Password must be at least 6 characters.");
            return;
        }
        if (!password.equals(confirm)) {
            showError("Passwords do not match.");
            return;
        }
        tvError.setVisibility(View.GONE);
        btnCreate.setEnabled(false);
        btnCreate.setText("Creating account…");

        Task.run(new Task.Work<AuthManager.SignUpResult>() {
            public AuthManager.SignUpResult run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_username", username);
                String available = VynkApi.rpcRaw("check_username_available", args);
                if (!"true".equalsIgnoreCase(available.trim())) {
                    throw new Exception("That username is already taken.");
                }
                AuthManager.SignUpResult res = AuthManager.get().signUp(email, username, displayName, password);
                if (res.session != null && avatarBytes != null) {
                    try {
                        String uid = res.session.userId;
                        String path = uid + "/avatar.jpg";
                        VynkApi.upload("avatars", path, avatarBytes, "image/jpeg", true);
                        JSONObject up = new JSONObject();
                        up.put("p_avatar_url", path);
                        up.put("p_display_name", displayName);
                        VynkApi.rpcRaw("update_my_profile", up);
                    } catch (Throwable ignored) {
                        // The account exists; the avatar can be uploaded again from Edit profile.
                    }
                }
                return res;
            }
        }, new Task.Done<AuthManager.SignUpResult>() {
            public void onSuccess(AuthManager.SignUpResult res) {
                btnCreate.setEnabled(true);
                btnCreate.setText(R.string.register);
                if (res.session != null) {
                    com.vynk.app.notifications.SyncService.start(RegisterActivity.this);
                    Intent i = new Intent(RegisterActivity.this, MainActivity.class);
                    i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                    finish();
                } else {
                    showError("Account created. Check " + res.email + " for the confirmation link, then log in.");
                }
            }

            public void onError(String message) {
                btnCreate.setEnabled(true);
                btnCreate.setText(R.string.register);
                showError(message);
            }
        });
    }
}
