package com.vynk.app.groups;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.vynk.app.messaging.SyncManager;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.util.Task;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;

/** Add one or more users to an existing group (admin only, checked by the backend). */
public class AddMemberActivity extends ShellActivity {
    public static final String EXTRA_CONVERSATION_ID = "conversation_id";
    public static final String EXTRA_EXISTING_IDS = "existing_ids";

    private String convId;
    private MemberPicker picker;
    private boolean adding;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        convId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (convId == null) {
            finish();
            return;
        }
        setTitle("Add members");
        setAction("Add", new View.OnClickListener() {
            public void onClick(View v) {
                add();
            }
        });
        HashSet<String> exclude = new HashSet<String>();
        String[] existing = getIntent().getStringArrayExtra(EXTRA_EXISTING_IDS);
        if (existing != null) {
            for (String id : existing) exclude.add(id);
        }
        picker = new MemberPicker(this, colors, exclude, null);
        container.addView(picker.getView(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }

    private void add() {
        if (adding) return;
        final List<String> ids = picker.selectedIds();
        if (ids.isEmpty()) {
            showBanner("Select at least one person first.", true);
            return;
        }
        adding = true;
        showBanner("Adding members…", false);
        Task.run(new Task.Work<String>() {
            public String run() throws Exception {
                int added = 0;
                String firstError = null;
                for (String uid : ids) {
                    try {
                        JSONObject a = new JSONObject();
                        a.put("p_conversation", convId);
                        a.put("p_user", uid);
                        VynkApi.rpcVoid("add_group_member", a);
                        added++;
                    } catch (Throwable t) {
                        if (firstError == null) firstError = com.vynk.app.util.Errors.friendly(t);
                    }
                }
                if (added == 0 && firstError != null) throw new Exception(firstError);
                return added + " added";
            }
        }, new Task.Done<String>() {
            public void onSuccess(String value) {
                adding = false;
                if (isFinishing()) return;
                SyncManager.kick(AddMemberActivity.this);
                toast(value);
                finish();
            }

            public void onError(String message) {
                adding = false;
                showBanner(message, true);
            }
        });
    }
}
