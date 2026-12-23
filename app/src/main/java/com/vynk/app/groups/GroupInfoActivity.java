package com.vynk.app.groups;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.messaging.Conversation;
import com.vynk.app.messaging.ConversationActions;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.media.MediaCompressor;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.profiles.ProfileActivity;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Json;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Group details: picture, description, members and admin controls. */
public class GroupInfoActivity extends ShellActivity implements SyncManager.Listener {
    public static final String EXTRA_CONVERSATION_ID = "conversation_id";
    private static final int REQ_PHOTO = 61;

    private String convId;
    private Conversation conv;
    private final List<Profile> members = new ArrayList<Profile>();
    private AvatarView avatar;
    private TextView tvName;
    private TextView tvDesc;
    private TextView tvCount;
    private LinearLayout membersBox;
    private Button btnPhoto;
    private Button btnEdit;
    private Button btnAdd;
    private Button btnLeave;
    private boolean changingPhoto;

    public static void open(Activity a, String conversationId) {
        Intent i = new Intent(a, GroupInfoActivity.class);
        i.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        a.startActivity(i);
    }

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        convId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (convId == null) {
            finish();
            return;
        }
        setTitle("Group info");
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (18 * d), (int) (18 * d), (int) (18 * d), (int) (30 * d));

        avatar = new AvatarView(this);
        avatar.setSizeDp(92);
        root.addView(avatar);

        tvName = new TextView(this);
        tvName.setTextSize(21);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setTextColor(colors.textPrimary);
        tvName.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = (int) (10 * d);
        root.addView(tvName, nlp);

        tvCount = new TextView(this);
        tvCount.setTextSize(12.5f);
        tvCount.setTextColor(colors.textSecondary);
        tvCount.setGravity(Gravity.CENTER);
        root.addView(tvCount);

        tvDesc = new TextView(this);
        tvDesc.setTextSize(14);
        tvDesc.setTextColor(colors.textSecondary);
        tvDesc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = (int) (8 * d);
        root.addView(tvDesc, dlp);

        // Admin action buttons
        LinearLayout adminRow = new LinearLayout(this);
        adminRow.setOrientation(LinearLayout.HORIZONTAL);
        adminRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = (int) (14 * d);
        btnPhoto = Ui.button(this, colors, "Change photo", "accent");
        btnEdit = Ui.button(this, colors, "Edit info", "accent");
        btnAdd = Ui.button(this, colors, "Add members", "accent");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = (int) (6 * d);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp3.leftMargin = (int) (6 * d);
        adminRow.addView(btnPhoto, lp);
        adminRow.addView(btnEdit, lp2);
        adminRow.addView(btnAdd, lp3);
        root.addView(adminRow, arlp);

        btnPhoto.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickPhoto();
            }
        });
        btnEdit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showEditDialog();
            }
        });
        btnAdd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ArrayList<String> ids = new ArrayList<String>();
                for (Profile p : members) ids.add(p.id);
                Intent i = new Intent(GroupInfoActivity.this, AddMemberActivity.class);
                i.putExtra(AddMemberActivity.EXTRA_CONVERSATION_ID, convId);
                i.putExtra(AddMemberActivity.EXTRA_EXISTING_IDS, ids.toArray(new String[ids.size()]));
                startActivity(i);
            }
        });

        TextView header = new TextView(this);
        header.setText("MEMBERS");
        header.setTextSize(11.5f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(colors.textSecondary);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = (int) (22 * d);
        hlp.bottomMargin = (int) (6 * d);
        root.addView(header, hlp);

        membersBox = new LinearLayout(this);
        membersBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(membersBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        btnLeave = Ui.button(this, colors, "Leave group", "danger");
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = (int) (26 * d);
        btnLeave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmLeave();
            }
        });
        root.addView(btnLeave, llp);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        conv = ConversationStore.get(this, convId);
        render();
        loadMembers();
    }

    private void confirmLeave() {
        new AlertDialog.Builder(this)
                .setTitle("Leave group?")
                .setMessage("You will stop receiving messages from this group.")
                .setPositiveButton("Leave", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        ConversationActions.leaveGroup(GroupInfoActivity.this, convId, new ConversationActions.Done() {
                            public void onDone(boolean ok, String error) {
                                if (!ok) showBanner(error, true);
                                else finish();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void render() {
        boolean admin = conv != null && "admin".equals(conv.role);
        btnPhoto.setVisibility(admin ? View.VISIBLE : View.GONE);
        btnEdit.setVisibility(admin ? View.VISIBLE : View.GONE);
        btnAdd.setVisibility(admin ? View.VISIBLE : View.GONE);
        String name = conv == null || conv.name == null || conv.name.length() == 0 ? "Group" : conv.name;
        avatar.setAvatar(conv == null ? null : conv.avatarUrl, name, false, colors);
        tvName.setText(name);
        String desc = conv == null || conv.description == null ? "" : conv.description.trim();
        tvDesc.setText(desc.length() == 0 ? (admin ? "No description yet. Tap Edit info to add one." : "") : desc);
        int count = members.isEmpty() ? (conv == null ? 0 : conv.membersCount) : members.size();
        tvCount.setText(count + (count == 1 ? " member" : " members") + (admin ? " · You are an admin" : ""));
    }

    private void loadMembers() {
        Task.run(new Task.Work<ArrayList<Profile>>() {
            public ArrayList<Profile> run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_conversation", convId);
                JSONArray arr = VynkApi.rpcArray("get_conversation_members", a);
                ArrayList<Profile> out = new ArrayList<Profile>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Profile p = new Profile();
                    p.id = Json.str(o, "user_id");
                    p.username = Json.str(o, "username");
                    p.displayName = Json.str(o, "display_name");
                    p.avatarUrl = Json.str(o, "avatar_url");
                    p.isContact = "admin".equals(Json.str(o, "role")); // role marker, shown as Admin badge
                    out.add(p);
                }
                return out;
            }
        }, new Task.Done<ArrayList<Profile>>() {
            public void onSuccess(ArrayList<Profile> value) {
                if (isFinishing()) return;
                members.clear();
                members.addAll(value);
                render();
                rebuildMemberRows();
            }

            public void onError(String message) {
                if (!isFinishing()) showBanner(message, true);
            }
        });
    }

    private void rebuildMemberRows() {
        float d = getResources().getDisplayMetrics().density;
        membersBox.removeAllViews();
        final String myId = AuthManager.get().userId();
        final boolean admin = conv != null && "admin".equals(conv.role);
        for (final Profile p : members) {
            final boolean isAdmin = p.isContact; // role marker from loadMembers
            final boolean isSelf = p.id != null && p.id.equals(myId);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, (int) (7 * d), 0, (int) (7 * d));
            AvatarView av = new AvatarView(this);
            av.setSizeDp(40);
            av.setAvatar(p.avatarUrl, p.nameOrUsername(), false, colors);
            row.addView(av, new LinearLayout.LayoutParams((int) (40 * d), (int) (40 * d)));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = (int) (10 * d);
            row.addView(texts, tlp);
            TextView name = new TextView(this);
            name.setText(p.nameOrUsername() + (isSelf ? " (you)" : ""));
            name.setTextColor(colors.textPrimary);
            name.setTextSize(15);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            TextView handle = new TextView(this);
            handle.setText(p.username == null ? "" : "@" + p.username);
            handle.setTextColor(colors.textSecondary);
            handle.setTextSize(12.5f);
            texts.addView(handle);
            if (isAdmin) {
                TextView badge = new TextView(this);
                badge.setText("Admin");
                badge.setTextSize(11);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setTextColor(colors.primary);
                badge.setPadding((int) (8 * d), (int) (3 * d), (int) (8 * d), (int) (3 * d));
                badge.setBackgroundDrawable(Ui.roundRect(colors.inputBg, 8, this));
                row.addView(badge);
            }
            if (!isSelf) {
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        ProfileActivity.open(GroupInfoActivity.this, p.id);
                    }
                });
            }
            if (admin && !isSelf) {
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View v) {
                        showMemberMenu(p, isAdmin);
                        return true;
                    }
                });
            }
            membersBox.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private void showMemberMenu(final Profile p, final boolean currentlyAdmin) {
        final String[] items = {currentlyAdmin ? "Remove admin role" : "Make group admin", "Remove from group"};
        new AlertDialog.Builder(this)
                .setTitle(p.nameOrUsername())
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            setAdmin(p, !currentlyAdmin);
                        } else {
                            confirmRemove(p);
                        }
                    }
                })
                .show();
    }

    private void setAdmin(final Profile p, final boolean makeAdmin) {
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_conversation", convId);
                a.put("p_user", p.id);
                a.put("p_is_admin", makeAdmin);
                VynkApi.rpcVoid("set_group_admin", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                toast(makeAdmin ? p.nameOrUsername() + " is now an admin" : "Admin role removed");
                loadMembers();
                SyncManager.kick(GroupInfoActivity.this);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void confirmRemove(final Profile p) {
        new AlertDialog.Builder(this)
                .setTitle("Remove " + p.nameOrUsername() + "?")
                .setMessage("They will no longer receive messages from this group.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Task.run(new Task.Work<Boolean>() {
                            public Boolean run() throws Exception {
                                JSONObject a = new JSONObject();
                                a.put("p_conversation", convId);
                                a.put("p_user", p.id);
                                VynkApi.rpcVoid("remove_group_member", a);
                                return Boolean.TRUE;
                            }
                        }, new Task.Done<Boolean>() {
                            public void onSuccess(Boolean ok) {
                                if (isFinishing()) return;
                                toast("Member removed");
                                loadMembers();
                                SyncManager.kick(GroupInfoActivity.this);
                            }

                            public void onError(String message) {
                                showBanner(message, true);
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showEditDialog() {
        if (conv == null) return;
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (20 * d), (int) (10 * d), (int) (20 * d), 0);
        final EditText name = new EditText(this);
        name.setHint("Group name");
        name.setSingleLine(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        name.setText(conv.name == null ? "" : conv.name);
        name.setTextColor(colors.textPrimary);
        name.setHintTextColor(colors.textSecondary);
        box.addView(name);
        final EditText desc = new EditText(this);
        desc.setHint("Description (optional, max 200 characters)");
        desc.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(200)});
        desc.setMaxLines(3);
        desc.setText(conv.description == null ? "" : conv.description);
        desc.setTextColor(colors.textPrimary);
        desc.setHintTextColor(colors.textSecondary);
        box.addView(desc);
        new AlertDialog.Builder(this)
                .setTitle("Edit group info")
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface di, int w) {
                        saveInfo(name.getText().toString().trim(), desc.getText().toString().trim());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveInfo(final String newName, final String newDesc) {
        if (newName.length() < 1 || newName.length() > 60) {
            showBanner("Group name must be 1 to 60 characters.", true);
            return;
        }
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_conversation", convId);
                a.put("p_name", newName);
                a.put("p_description", newDesc.length() == 0 ? JSONObject.NULL : newDesc);
                a.put("p_avatar_url", JSONObject.NULL);
                VynkApi.rpcVoid("update_group_info", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                ConversationStore.updateGroupLocal(GroupInfoActivity.this, convId, newName, newDesc, null);
                conv = ConversationStore.get(GroupInfoActivity.this, convId);
                render();
                hideBanner();
                toast("Group updated");
                SyncManager.kick(GroupInfoActivity.this);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        try {
            startActivityForResult(Intent.createChooser(i, "Choose a group photo"), REQ_PHOTO);
        } catch (Throwable t) {
            toast("No gallery app found on this device.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PHOTO || resultCode != RESULT_OK || data == null || data.getData() == null || changingPhoto) return;
        final Uri uri = data.getData();
        changingPhoto = true;
        showBanner("Uploading group photo…", false);
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                InputStream in = "content".equals(uri.getScheme()) ? getContentResolver().openInputStream(uri) : new java.io.FileInputStream(uri.getPath());
                byte[] raw;
                try {
                    raw = MediaCompressor.readLimited(in, 12 * 1024 * 1024);
                } finally {
                    if (in != null) try {
                        in.close();
                    } catch (Throwable ignored) {
                    }
                }
                byte[] jpg = MediaCompressor.compressAvatar(raw);
                String path = "groups/" + convId + "/avatar.jpg";
                VynkApi.upload("avatars", path, jpg, "image/jpeg", true);
                JSONObject a = new JSONObject();
                a.put("p_conversation", convId);
                a.put("p_name", JSONObject.NULL);
                a.put("p_description", JSONObject.NULL);
                a.put("p_avatar_url", path);
                VynkApi.rpcVoid("update_group_info", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                changingPhoto = false;
                if (isFinishing()) return;
                hideBanner();
                toast("Group photo updated");
                com.vynk.app.media.ImageLoader.clearCache(GroupInfoActivity.this);
                ConversationStore.updateGroupLocal(GroupInfoActivity.this, convId, null, null, "groups/" + convId + "/avatar.jpg");
                conv = ConversationStore.get(GroupInfoActivity.this, convId);
                render();
                SyncManager.kick(GroupInfoActivity.this);
            }

            public void onError(String message) {
                changingPhoto = false;
                if (!isFinishing()) showBanner(message, true);
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        SyncManager.addListener(this);
        SyncManager.kick(this);
    }

    @Override
    protected void onStop() {
        SyncManager.removeListener(this);
        super.onStop();
    }

    @Override
    public void onSyncFinished(boolean ok, String error) {
        if (isFinishing()) return;
        Conversation fresh = ConversationStore.get(this, convId);
        if (fresh == null) {
            finish();
            return;
        }
        conv = fresh;
        render();
        rebuildMemberRows();
    }
}
