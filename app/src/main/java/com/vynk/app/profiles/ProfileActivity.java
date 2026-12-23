package com.vynk.app.profiles;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.calling.CallActivity;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.SyncStore;
import com.vynk.app.messaging.ChatActivity;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONObject;

import java.util.List;

/** Full profile with contact, favorite, blocking, reporting and calling actions. */
public class ProfileActivity extends ShellActivity implements SyncManager.Listener {
    public static final String EXTRA_USER_ID = "user_id";

    private String userId;
    private Profile profile;
    private boolean blocked;
    private boolean loading;
    private AvatarView avatar;
    private TextView tvName;
    private TextView tvUsername;
    private TextView tvPresence;
    private TextView tvBio;
    private TextView tvMeta;
    private LinearLayout buttons;

    public static void open(Activity a, String userId) {
        Intent i = new Intent(a, ProfileActivity.class);
        i.putExtra(EXTRA_USER_ID, userId);
        a.startActivity(i);
    }

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        userId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_USER_ID);
        if (userId == null || userId.length() == 0) {
            finish();
            return;
        }
        setTitle("Profile");
        float d = getResources().getDisplayMetrics().density;

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (22 * d), (int) (22 * d), (int) (22 * d), (int) (28 * d));

        avatar = new AvatarView(this);
        avatar.setSizeDp(96);
        root.addView(avatar);

        tvName = new TextView(this);
        tvName.setTextSize(22);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setTextColor(colors.textPrimary);
        tvName.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = (int) (14 * d);
        root.addView(tvName, nlp);

        tvUsername = new TextView(this);
        tvUsername.setTextSize(14);
        tvUsername.setTextColor(colors.textSecondary);
        tvUsername.setGravity(Gravity.CENTER);
        root.addView(tvUsername);

        tvPresence = new TextView(this);
        tvPresence.setTextSize(13);
        tvPresence.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = (int) (4 * d);
        root.addView(tvPresence, plp);

        tvBio = new TextView(this);
        tvBio.setTextSize(14.5f);
        tvBio.setTextColor(colors.textPrimary);
        tvBio.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = (int) (14 * d);
        root.addView(tvBio, blp);

        tvMeta = new TextView(this);
        tvMeta.setTextSize(12);
        tvMeta.setTextColor(colors.textSecondary);
        tvMeta.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = (int) (8 * d);
        root.addView(tvMeta, mlp);

        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btlp.topMargin = (int) (20 * d);
        root.addView(buttons, btlp);

        sv.addView(root);
        container.addView(sv, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.FILL_PARENT, android.widget.FrameLayout.LayoutParams.FILL_PARENT));

        Profile cached = ProfileStore.get(this, userId);
        if (cached != null) {
            profile = cached;
            blocked = SyncStore.isBlockedLocal(this, userId) && !cached.isContact;
            render();
        } else {
            showBanner("Loading profile…", false);
        }
        loadFromServer(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (profile != null && profile.isSelf) {
            Profile fresh = ProfileStore.getOwn(this);
            if (fresh != null) {
                profile = fresh;
                render();
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        SyncManager.addListener(this);
    }

    @Override
    protected void onStop() {
        SyncManager.removeListener(this);
        super.onStop();
    }

    @Override
    public void onSyncFinished(boolean ok, String error) {
        if (profile != null && userId != null && !profile.isSelf) {
            Profile fresh = ProfileStore.get(this, userId);
            if (fresh != null) {
                boolean keepContact = profile.isContact;
                boolean keepFav = profile.isFavorite;
                profile = fresh;
                if (!fresh.isContact && keepContact) {
                    profile.isContact = true;
                    profile.isFavorite = keepFav;
                }
                render();
            }
        }
    }

    private void loadFromServer(final boolean showErrors) {
        if (loading) return;
        loading = true;
        Task.run(new Task.Work<JSONObject>() {
            public JSONObject run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_user", userId);
                return VynkApi.rpcObject("get_public_profile", args);
            }
        }, new Task.Done<JSONObject>() {
            public void onSuccess(JSONObject j) {
                loading = false;
                if (isFinishing() || j == null) return;
                boolean self = j.optBoolean("is_self", false);
                if (self) {
                    Profile p = ProfileStore.getOwn(ProfileActivity.this);
                    Profile fresh = new Profile();
                    fresh.id = userId;
                    fresh.username = j.optString("username", p == null ? null : p.username);
                    fresh.displayName = j.optString("display_name", p == null ? null : p.displayName);
                    fresh.bio = j.isNull("bio") ? null : j.optString("bio", null);
                    fresh.avatarUrl = j.isNull("avatar_url") ? null : j.optString("avatar_url", null);
                    fresh.createdAt = com.vynk.app.util.Json.ts(j, "created_at");
                    fresh.isSelf = true;
                    if (p != null) {
                        fresh.privacyLastSeen = p.privacyLastSeen;
                        fresh.privacyOnline = p.privacyOnline;
                        fresh.privacyProfile = p.privacyProfile;
                        fresh.privacyReadReceipts = p.privacyReadReceipts;
                    }
                    ProfileStore.saveOwn(ProfileActivity.this, fresh);
                    profile = fresh;
                } else {
                    Profile p = Profile.fromPublic(j);
                    ProfileStore.upsertPublic(ProfileActivity.this, p);
                    profile = p;
                    if (p.canMessage) blocked = false;
                }
                showBanner(null, false);
                render();
            }

            public void onError(String message) {
                loading = false;
                if (isFinishing()) return;
                if (SyncStore.isBlockedLocal(ProfileActivity.this, userId)) {
                    blocked = true;
                    showBanner(null, false);
                    render();
                    return;
                }
                if (profile == null) {
                    showBanner(message, true);
                }
            }
        });
    }

    private void render() {
        if (profile == null) return;
        boolean self = profile.isSelf || userId.equals(AuthManager.get().userId());
        String name = profile.nameOrUsername();
        avatar.setAvatar(profile.avatarUrl, name, !self && !blocked && Boolean.TRUE.equals(profile.isOnline), colors);
        setTitle(self ? "My profile" : name);
        tvName.setText(name);
        tvUsername.setText(profile.username == null ? "" : "@" + profile.username);

        if (self) {
            tvPresence.setText("This is you");
            tvPresence.setTextColor(colors.textSecondary);
        } else if (blocked) {
            tvPresence.setText("Blocked");
            tvPresence.setTextColor(colors.error);
        } else if (Boolean.TRUE.equals(profile.isOnline)) {
            tvPresence.setText("online");
            tvPresence.setTextColor(colors.online);
        } else if (Boolean.FALSE.equals(profile.isOnline) && profile.lastSeenAt > 0) {
            tvPresence.setText(TimeUtils.lastSeen(profile.lastSeenAt));
            tvPresence.setTextColor(colors.textSecondary);
        } else {
            tvPresence.setText("");
        }

        String bio = profile.bio == null ? "" : profile.bio.trim();
        if (bio.length() == 0) {
            tvBio.setVisibility(self ? View.VISIBLE : View.GONE);
            if (self) tvBio.setText("No bio yet. Tap Edit profile to add one.");
            tvBio.setTextColor(colors.textSecondary);
            tvBio.setTypeface(Typeface.DEFAULT);
        } else {
            tvBio.setVisibility(View.VISIBLE);
            tvBio.setText(bio);
            tvBio.setTextColor(colors.textPrimary);
        }

        StringBuilder meta = new StringBuilder();
        if (profile.createdAt > 0) meta.append("Joined ").append(TimeUtils.createdDate(profile.createdAt));
        if (!self) {
            if (meta.length() > 0) meta.append("  ·  ");
            meta.append(profile.isFavorite ? "Favorite contact" : (profile.isContact ? "Contact" : "Not in your contacts"));
        }
        tvMeta.setText(meta.toString());

        rebuildButtons(self, name);
    }

    private void rebuildButtons(final boolean self, final String name) {
        float d = getResources().getDisplayMetrics().density;
        buttons.removeAllViews();
        if (self) {
            Button edit = Ui.button(this, colors, "Edit profile", "primary");
            edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    startActivity(new Intent(ProfileActivity.this, EditProfileActivity.class));
                }
            });
            addButton(edit, d, 0);
            return;
        }
        if (blocked) {
            Button unblock = Ui.button(this, colors, "Unblock user", "primary");
            unblock.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    unblockUser();
                }
            });
            addButton(unblock, d, 0);
            return;
        }

        // Primary actions row: Message, Voice call, Video call
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button msg = Ui.button(this, colors, "Message", "primary");
        boolean can = profile.canMessage;
        msg.setEnabled(can);
        Ui.setAlpha(msg, can ? 1f : 0.45f);
        msg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startChat();
            }
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(msg, lp1);

        Button voice = Ui.button(this, colors, "Voice", "accent");
        voice.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                CallActivity.startOutgoing(ProfileActivity.this, userId, name, "voice");
            }
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = (int) (8 * d);
        row.addView(voice, lp2);

        Button video = Ui.button(this, colors, "Video", "accent");
        video.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                CallActivity.startOutgoing(ProfileActivity.this, userId, name, "video");
            }
        });
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp3.leftMargin = (int) (8 * d);
        row.addView(video, lp3);
        addButton(row, d, 0);

        if (!can) {
            TextView note = new TextView(this);
            note.setText("Messaging and calls are not available for this account.");
            note.setTextColor(colors.textSecondary);
            note.setTextSize(12.5f);
            note.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = (int) (8 * d);
            buttons.addView(note, nlp);
        }

        final Button contactBtn = Ui.button(this, colors, profile.isContact ? "Remove contact" : "Add contact", "ghost");
        contactBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleContact(profile.isContact, profile.isFavorite, contactBtn);
            }
        });
        addButton(contactBtn, d, 10);

        if (profile.isContact) {
            final Button fav = Ui.button(this, colors, profile.isFavorite ? "★ Remove from favorites" : "☆ Add to favorites", "ghost");
            fav.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    toggleContact(true, !profile.isFavorite, fav);
                }
            });
            addButton(fav, d, 8);
        }

        Button block = Ui.button(this, colors, "Block user", "danger");
        block.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmBlock(name);
            }
        });
        addButton(block, d, 8);

        Button report = Ui.button(this, colors, "Report user", "danger");
        report.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showReportDialog();
            }
        });
        addButton(report, d, 8);
    }

    private void addButton(View v, float d, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (topDp * d);
        buttons.addView(v, lp);
    }

    private void startChat() {
        showBanner("Opening chat…", false);
        Task.run(new Task.Work<String>() {
            public String run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_other", userId);
                return VynkApi.rpcString("get_or_create_direct_conversation", args);
            }
        }, new Task.Done<String>() {
            public void onSuccess(String convId) {
                showBanner(null, false);
                if (convId == null || isFinishing()) return;
                SyncManager.kick(ProfileActivity.this);
                ChatActivity.open(ProfileActivity.this, convId);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void toggleContact(final boolean add, final boolean favorite, final Button from) {
        from.setEnabled(false);
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_contact", userId);
                args.put("p_add", add);
                args.put("p_favorite", add ? (Object) Boolean.valueOf(favorite) : JSONObject.NULL);
                VynkApi.rpcVoid("set_contact", args);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                SyncStore.upsertContactLocal(ProfileActivity.this, userId, favorite);
                if (profile != null) {
                    profile.isContact = true;
                    profile.isFavorite = favorite;
                    render();
                }
                SyncManager.kick(ProfileActivity.this);
                toast(add ? (favorite ? "Added to favorites" : "Contact saved") : "Contact removed");
            }

            public void onError(String message) {
                from.setEnabled(true);
                showBanner(message, true);
            }
        });
    }

    private void confirmBlock(final String name) {
        new AlertDialog.Builder(this)
                .setTitle("Block " + name + "?")
                .setMessage("Blocked users cannot message you, call you or see your status. They also disappear from your search results.")
                .setPositiveButton("Block", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        blockUser();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void blockUser() {
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_user", userId);
                VynkApi.rpcVoid("block_user", args);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                if (profile != null) {
                    profile.isContact = false;
                    profile.isFavorite = false;
                    SyncStore.upsertBlockedLocal(ProfileActivity.this, profile);
                }
                blocked = true;
                showBanner(null, false);
                render();
                SyncManager.kick(ProfileActivity.this);
                toast("User blocked");
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void unblockUser() {
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_user", userId);
                VynkApi.rpcVoid("unblock_user", args);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                SyncStore.removeBlockedLocal(ProfileActivity.this, userId);
                blocked = false;
                toast("User unblocked");
                loadFromServer(false);
                SyncManager.kick(ProfileActivity.this);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void showReportDialog() {
        final String[] labels = {"Spam", "Abuse", "Impersonation", "Harassment", "Something else"};
        final String[] values = {"spam", "abuse", "impersonation", "harassment", "other"};
        new AlertDialog.Builder(this)
                .setTitle("Report user")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        askReportDetails(values[which]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void askReportDetails(final String category) {
        final EditText input = new EditText(this);
        input.setHint("Add details (optional)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMaxLines(4);
        input.setTextColor(colors.textPrimary);
        input.setHintTextColor(colors.textSecondary);
        new AlertDialog.Builder(this)
                .setTitle("Report details")
                .setView(input)
                .setPositiveButton("Send report", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        sendReport(category, input.getText().toString());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void sendReport(String category, String details) {
        try {
            final JSONObject args = new JSONObject();
            args.put("p_reported", userId);
            args.put("p_category", category);
            args.put("p_details", details == null ? "" : details.trim());
            final String finalDetails = args.optString("p_details");
            Task.run(new Task.Work<Boolean>() {
                public Boolean run() throws Exception {
                    VynkApi.rpcVoid("report_user", args);
                    return Boolean.TRUE;
                }
            }, new Task.Done<Boolean>() {
                public void onSuccess(Boolean ok) {
                    toast("Report sent. Thank you.");
                }

                public void onError(String message) {
                    showBanner(message, true);
                }
            });
        } catch (Throwable t) {
            showBanner(Errors.friendly(t), true);
        }
    }
}
