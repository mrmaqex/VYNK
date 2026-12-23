package com.vynk.app.profiles;

import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.media.MediaCompressor;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Edit display name, bio and profile picture. The username is permanent. */
public class EditProfileActivity extends ShellActivity {
    private static final int REQ_PICK = 41;
    private AvatarView avatar;
    private EditText etName;
    private EditText etBio;
    private Button btnSave;
    private byte[] pickedAvatar;
    private Profile own;
    private boolean saving;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Edit profile");
        own = ProfileStore.getOwn(this);
        float d = getResources().getDisplayMetrics().density;

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (28 * d));

        avatar = new AvatarView(this);
        avatar.setSizeDp(96);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(avatar, alp);

        Button change = Ui.button(this, colors, "Change photo", "accent");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER_HORIZONTAL;
        clp.topMargin = (int) (10 * d);
        change.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickPhoto();
            }
        });
        root.addView(change, clp);

        TextView username = new TextView(this);
        String uname = own != null && own.username != null ? own.username : (AuthManager.get().getSession() == null ? "" : AuthManager.get().getSession().username);
        username.setText(uname == null ? "" : "@" + uname + "  ·  username cannot be changed");
        username.setTextColor(colors.textSecondary);
        username.setTextSize(12);
        username.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = (int) (8 * d);
        root.addView(username, ulp);

        root.addView(label("Display name", d));
        etName = input(false);
        etName.setHint("Your name");
        etName.setMaxLines(1);
        etName.setSingleLine(true);
        etName.setText(own == null || own.displayName == null ? "" : own.displayName);
        root.addView(etName);

        root.addView(label("Bio", d));
        etBio = input(true);
        etBio.setHint("A few words about you (optional)");
        etBio.setMaxLines(4);
        etBio.setText(own == null || own.bio == null ? "" : own.bio);
        root.addView(etBio);

        btnSave = Ui.button(this, colors, "Save changes", "primary");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = (int) (22 * d);
        btnSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
            }
        });
        root.addView(btnSave, slp);

        sv.addView(root);
        container.addView(sv, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.FILL_PARENT, android.widget.FrameLayout.LayoutParams.FILL_PARENT));
        updateAvatarPreview();
    }

    private TextView label(String text, float d) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(colors.textSecondary);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (16 * d);
        lp.bottomMargin = (int) (6 * d);
        tv.setLayoutParams(lp);
        return tv;
    }

    private EditText input(boolean multiline) {
        EditText et = new EditText(this);
        et.setTextColor(colors.textPrimary);
        et.setHintTextColor(colors.textSecondary);
        et.setTextSize(15);
        et.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        et.setPadding((int) (12 * getResources().getDisplayMetrics().density), (int) (10 * getResources().getDisplayMetrics().density),
                (int) (12 * getResources().getDisplayMetrics().density), (int) (10 * getResources().getDisplayMetrics().density));
        et.setInputType(multiline ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE) : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        return et;
    }

    private void updateAvatarPreview() {
        String name = etName.getText().toString().trim();
        if (pickedAvatar != null) {
            Bitmap bmp = com.vynk.app.media.ImageLoader.decodeSampled(pickedAvatar, 320);
            avatar.setLocalBitmap(bmp, name.length() == 0 ? "?" : name);
        } else {
            avatar.setAvatar(own == null ? null : own.avatarUrl, own == null ? "?" : own.nameOrUsername(), false, colors);
        }
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        try {
            startActivityForResult(Intent.createChooser(i, "Choose a photo"), REQ_PICK);
        } catch (Throwable t) {
            showBanner("No gallery app found on this device.", true);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        Task.run(new Task.Work<byte[]>() {
            public byte[] run() throws Exception {
                byte[] raw;
                InputStream in = null;
                if ("content".equals(uri.getScheme())) {
                    in = getContentResolver().openInputStream(uri);
                } else {
                    in = new java.io.FileInputStream(uri.getPath());
                }
                try {
                    raw = MediaCompressor.readLimited(in, 12 * 1024 * 1024);
                } finally {
                    if (in != null) try {
                        in.close();
                    } catch (Throwable ignored) {
                    }
                }
                return MediaCompressor.compressAvatar(raw);
            }
        }, new Task.Done<byte[]>() {
            public void onSuccess(byte[] value) {
                if (value == null || isFinishing()) return;
                pickedAvatar = value;
                updateAvatarPreview();
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void save() {
        if (saving) return;
        final String name = etName.getText().toString().trim();
        final String bio = etBio.getText().toString().trim();
        if (name.length() < 1 || name.length() > 60) {
            showBanner("Display name must be 1 to 60 characters.", true);
            return;
        }
        if (bio.length() > 200) {
            showBanner("Bio must be 200 characters or fewer.", true);
            return;
        }
        saving = true;
        btnSave.setEnabled(false);
        btnSave.setText("Saving…");
        final String uid = AuthManager.get().userId();
        final byte[] avatarBytes = pickedAvatar;
        Task.run(new Task.Work<Profile>() {
            public Profile run() throws Exception {
                String avatarUrl = null;
                if (avatarBytes != null) {
                    avatarUrl = uid + "/avatar.jpg";
                    VynkApi.upload("avatars", avatarUrl, avatarBytes, "image/jpeg", true);
                }
                JSONObject args = new JSONObject();
                args.put("p_display_name", name);
                args.put("p_bio", bio.length() == 0 ? JSONObject.NULL : bio);
                args.put("p_avatar_url", avatarUrl == null ? JSONObject.NULL : avatarUrl);
                args.put("p_privacy_last_seen", JSONObject.NULL);
                args.put("p_privacy_online", JSONObject.NULL);
                args.put("p_privacy_profile", JSONObject.NULL);
                args.put("p_privacy_read_receipts", JSONObject.NULL);
                JSONObject row = VynkApi.rpcObject("update_my_profile", args);
                Profile p = Profile.fromOwn(row);
                Profile cached = ProfileStore.getOwn(EditProfileActivity.this);
                if (p.id == null) {
                    p.id = uid;
                    p.username = cached == null ? null : cached.username;
                }
                if (cached != null) {
                    if (!row.has("privacy_last_seen")) p.privacyLastSeen = cached.privacyLastSeen;
                    if (!row.has("privacy_online")) p.privacyOnline = cached.privacyOnline;
                    if (!row.has("privacy_profile")) p.privacyProfile = cached.privacyProfile;
                    if (!row.has("privacy_read_receipts")) p.privacyReadReceipts = cached.privacyReadReceipts;
                }
                if (p.username == null && cached != null) p.username = cached.username;
                p.isSelf = true;
                return p;
            }
        }, new Task.Done<Profile>() {
            public void onSuccess(Profile value) {
                saving = false;
                if (isFinishing()) return;
                ProfileStore.saveOwn(EditProfileActivity.this, value);
                AuthManager.get().updateCachedProfile(value.username, value.displayName);
                com.vynk.app.media.ImageLoader.clearCache(EditProfileActivity.this);
                com.vynk.app.messaging.SyncManager.kick(EditProfileActivity.this);
                toast("Profile updated");
                finish();
            }

            public void onError(String message) {
                saving = false;
                btnSave.setEnabled(true);
                btnSave.setText("Save changes");
                showBanner(message, true);
            }
        });
    }
}
