package com.vynk.app.settings;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;

/** Change the account password through the Supabase Auth API. */
public class ChangePasswordActivity extends ShellActivity {
    private EditText etNew;
    private EditText etConfirm;
    private Button btnSave;
    private boolean saving;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Change password");
        float d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (18 * d), (int) (16 * d), (int) (18 * d), (int) (26 * d));

        TextView info = new TextView(this);
        info.setText("Choose a new password. Use at least 8 characters.");
        info.setTextColor(colors.textSecondary);
        info.setTextSize(13.5f);
        root.addView(info);

        root.addView(label("New password", d));
        etNew = input();
        etNew.setHint("At least 8 characters");
        root.addView(etNew);

        root.addView(label("Repeat new password", d));
        etConfirm = input();
        etConfirm.setHint("Type it again");
        root.addView(etConfirm);

        btnSave = Ui.button(this, colors, "Update password", "primary");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (20 * d);
        btnSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
            }
        });
        root.addView(btnSave, lp);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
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

    private EditText input() {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setSingleLine(true);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        et.setTextColor(colors.textPrimary);
        et.setHintTextColor(colors.textSecondary);
        et.setTextSize(15);
        et.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        int pad = Ui.dp(this, 12);
        et.setPadding(pad, pad, pad, pad);
        return et;
    }

    private void save() {
        if (saving) return;
        final String p1 = etNew.getText().toString();
        String p2 = etConfirm.getText().toString();
        if (p1.length() < 8) {
            showBanner("Password must have at least 8 characters.", true);
            return;
        }
        if (!p1.equals(p2)) {
            showBanner("The two passwords do not match.", true);
            return;
        }
        saving = true;
        btnSave.setEnabled(false);
        btnSave.setText("Updating…");
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                AuthManager.get().changePassword(p1);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                saving = false;
                if (isFinishing()) return;
                toast("Password updated");
                finish();
            }

            public void onError(String message) {
                saving = false;
                btnSave.setEnabled(true);
                btnSave.setText("Update password");
                showBanner(message, true);
            }
        });
    }
}
