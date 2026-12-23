package com.vynk.app.status;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import com.vynk.app.groups.MemberPicker;
import com.vynk.app.ui.ShellActivity;

import java.util.List;

/** Pick contacts for a status that is limited to (or hidden from) specific people. */
public class StatusAudienceActivity extends ShellActivity {
    public static final String EXTRA_IDS = "ids";
    public static final String EXTRA_PRIVACY = "privacy";

    private MemberPicker picker;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        String privacy = getIntent() == null ? "selected" : getIntent().getStringExtra(EXTRA_PRIVACY);
        setTitle("excluded".equals(privacy) ? "Hide status from" : "Share status with");
        setAction("Done", new View.OnClickListener() {
            public void onClick(View v) {
                List<String> ids = picker.selectedIds();
                Intent out = new Intent();
                out.putExtra(EXTRA_IDS, ids.toArray(new String[ids.size()]));
                setResult(RESULT_OK, out);
                finish();
            }
        });
        picker = new MemberPicker(this, colors, null, null);
        container.addView(picker.getView(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }
}
