package com.vynk.app.groups;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vynk.app.database.ProfileStore;
import com.vynk.app.messaging.ChatActivity;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;

/** Create a group: pick a name and members. The creator becomes the group admin. */
public class NewGroupActivity extends ShellActivity {
    private EditText etName;
    private TextView tvCount;
    private MemberPicker picker;
    private boolean creating;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("New group");
        float d = getResources().getDisplayMetrics().density;
        setAction("Create", new View.OnClickListener() {
            public void onClick(View v) {
                create();
            }
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        etName = new EditText(this);
        etName.setHint("Group name");
        etName.setSingleLine(true);
        etName.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        etName.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etName.setTextSize(16);
        etName.setTextColor(colors.textPrimary);
        etName.setHintTextColor(colors.textSecondary);
        etName.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        etName.setPadding((int) (12 * d), (int) (11 * d), (int) (12 * d), (int) (11 * d));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.setMargins((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (4 * d));
        root.addView(etName, nlp);

        tvCount = new TextView(this);
        tvCount.setText("Members: 0 selected");
        tvCount.setTextColor(colors.primary);
        tvCount.setTextSize(12.5f);
        tvCount.setTypeface(Typeface.DEFAULT_BOLD);
        tvCount.setPadding((int) (14 * d), (int) (6 * d), (int) (14 * d), (int) (2 * d));
        root.addView(tvCount);

        picker = new MemberPicker(this, colors, new HashSet<String>(), new MemberPicker.Listener() {
            public void onSelectionChanged(int count) {
                tvCount.setText("Members: " + count + " selected");
            }
        });
        root.addView(picker.getView(), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        container.addView(root, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }

    private void create() {
        if (creating) return;
        final String name = etName.getText().toString().trim();
        if (name.length() < 1 || name.length() > 60) {
            showBanner("Enter a group name (1 to 60 characters).", true);
            return;
        }
        final List<String> ids = picker.selectedIds();
        if (ids.isEmpty()) {
            showBanner("Choose at least one member for the group.", true);
            return;
        }
        creating = true;
        showBanner("Creating group…", false);
        final List<Profile> profiles = picker.selectedProfiles();
        Task.run(new Task.Work<String>() {
            public String run() throws Exception {
                JSONArray arr = new JSONArray();
                for (String id : ids) arr.put(id);
                JSONObject args = new JSONObject();
                args.put("p_name", name);
                args.put("p_member_ids", arr);
                args.put("p_avatar_url", JSONObject.NULL);
                String convId = VynkApi.rpcString("create_group", args);
                if (convId == null || convId.length() == 0) throw new Exception("Group was not created");
                // Save known member profiles so names show immediately.
                for (Profile p : profiles) {
                    if (p.id != null) ProfileStore.upsertPublic(NewGroupActivity.this, p);
                }
                return convId;
            }
        }, new Task.Done<String>() {
            public void onSuccess(String convId) {
                creating = false;
                if (isFinishing()) return;
                SyncManager.kick(NewGroupActivity.this);
                ChatActivity.open(NewGroupActivity.this, convId);
                finish();
            }

            public void onError(String message) {
                creating = false;
                showBanner(message, true);
            }
        });
    }
}
