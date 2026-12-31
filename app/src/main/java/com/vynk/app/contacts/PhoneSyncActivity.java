package com.vynk.app.contacts;

import android.Manifest;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.SyncStore;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.profiles.UserListAdapter;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Json;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Optional phone contact discovery. Raw numbers never leave the device: only SHA-256
 * hashes are sent to the backend, which matches users who saved their own number.
 */
public class PhoneSyncActivity extends ShellActivity {
    private static final int REQ_CONTACTS = 72;
    private EditText etPhone;
    private TextView status;
    private UserListAdapter adapter;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Phone sync");
        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        TextView intro = new TextView(this);
        intro.setText("Find friends from your phone book. Only scrambled (hashed) numbers are sent — never the numbers themselves. To let friends find you, save your own number below.");
        intro.setTextColor(colors.textSecondary);
        intro.setTextSize(13);
        intro.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (4 * d));
        root.addView(intro);

        etPhone = new EditText(this);
        etPhone.setHint("Your phone number (with country code)");
        etPhone.setSingleLine(true);
        etPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        etPhone.setTextSize(15);
        etPhone.setTextColor(colors.textPrimary);
        etPhone.setHintTextColor(colors.textSecondary);
        etPhone.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        etPhone.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.setMargins((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (4 * d));
        root.addView(etPhone, plp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (4 * d));
        android.widget.Button saveMine = Ui.button(this, colors, "Save my number", "ghost");
        saveMine.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveMyNumber();
            }
        });
        android.widget.Button find = Ui.button(this, colors, "Find friends", "primary");
        find.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                findFriends();
            }
        });
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        r2.leftMargin = (int) (8 * d);
        row.addView(saveMine, r1);
        row.addView(find, r2);
        root.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        status = new TextView(this);
        status.setText(SyncStore.kvGet(this, "my_phone_hash") != null ? "Your number is saved. Friends can find you with phone sync." : "");
        status.setTextColor(colors.textSecondary);
        status.setTextSize(12.5f);
        status.setGravity(Gravity.CENTER);
        status.setPadding((int) (14 * d), (int) (6 * d), (int) (14 * d), (int) (6 * d));
        root.addView(status);

        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        adapter = new UserListAdapter(this, colors, new UserListAdapter.Listener() {
            public void onClick(Profile p) {
                com.vynk.app.profiles.ProfileActivity.open(PhoneSyncActivity.this, p.id);
            }
        });
        list.setAdapter(adapter);
        container.addView(root, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }

    private void saveMyNumber() {
        final String raw = etPhone.getText().toString();
        final String hash = PhoneHash.hashPhone(raw);
        if (hash == null) {
            showBanner("Enter a valid phone number with country code (at least 6 digits).", true);
            return;
        }
        showBanner("Saving…", false);
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_hash", hash);
                VynkApi.rpcVoid("update_phone_hash", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                SyncStore.kvPut(PhoneSyncActivity.this, "my_phone_hash", hash);
                etPhone.setText("");
                status.setText("Your number is saved. Friends can find you with phone sync.");
                showBanner(null, false);
                toast("Phone number saved");
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void findFriends() {
        if (!hasContactsPermission()) {
            if (Build.VERSION.SDK_INT >= 23) {
                requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
            } else {
                showBanner("Allow contacts permission for Vynk in Android Settings, then try again.", true);
            }
            return;
        }
        showBanner("Reading phone contacts…", false);
        Task.run(new Task.Work<ArrayList<Profile>>() {
            public ArrayList<Profile> run() throws Exception {
                LinkedHashSet<String> hashes = new LinkedHashSet<String>();
                Cursor cur = null;
                try {
                    cur = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
                    if (cur != null) {
                        while (cur.moveToNext() && hashes.size() < 300) {
                            String h = PhoneHash.hashPhone(cur.getString(0));
                            if (h != null) hashes.add(h);
                        }
                    }
                } catch (SecurityException se) {
                    throw new Exception("Contacts permission is needed to read your phone book.");
                } finally {
                    if (cur != null) try {
                        cur.close();
                    } catch (Throwable ignored) {
                    }
                }
                if (hashes.isEmpty()) throw new Exception("No phone numbers found on this device.");
                JSONArray arr = new JSONArray();
                for (String h : hashes) arr.put(h);
                JSONObject args = new JSONObject();
                args.put("p_hashes", arr);
                JSONArray res = VynkApi.rpcArray("discover_by_phone_hashes", args);
                ArrayList<Profile> out = new ArrayList<Profile>();
                for (int i = 0; i < res.length(); i++) {
                    JSONObject o = res.optJSONObject(i);
                    if (o == null) continue;
                    Profile p = new Profile();
                    p.id = Json.str(o, "id");
                    p.username = Json.str(o, "username");
                    p.displayName = Json.str(o, "display_name");
                    p.avatarUrl = Json.str(o, "avatar_url");
                    p.bio = Json.str(o, "bio");
                    p.isOnline = Json.boolObj(o, "is_online");
                    p.lastSeenAt = Json.ts(o, "last_seen_at");
                    p.isContact = "contact".equals(Json.str(o, "relation"));
                    out.add(p);
                }
                return out;
            }
        }, new Task.Done<ArrayList<Profile>>() {
            public void onSuccess(ArrayList<Profile> value) {
                if (isFinishing()) return;
                showBanner(null, false);
                for (Profile p : value) ProfileStore.upsertPublic(PhoneSyncActivity.this, p);
                adapter.setItems(value);
                if (value.isEmpty()) {
                    status.setText("No Vynk users matched your phone book yet. Ask friends to save their number in the app.");
                } else {
                    status.setText(value.size() + (value.size() == 1 ? " friend found on Vynk" : " friends found on Vynk"));
                }
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private boolean hasContactsPermission() {
        try {
            return checkCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return true;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_CONTACTS) {
            if (grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                findFriends();
            } else {
                showBanner("Allow contacts permission for Vynk in Android Settings, then try again.", true);
            }
        }
    }
}
