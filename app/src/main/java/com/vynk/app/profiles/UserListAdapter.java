package com.vynk.app.profiles;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Palette;

import java.util.ArrayList;
import java.util.List;

/** Reusable user rows for search results and member pickers. */
public class UserListAdapter extends BaseAdapter {
    public interface Listener {
        void onClick(Profile p);
    }

    private final BaseActivity activity;
    private final Palette colors;
    private final Listener listener;
    private final List<Profile> items = new ArrayList<Profile>();
    private boolean showRelation = true;

    public UserListAdapter(BaseActivity activity, Palette colors, Listener listener) {
        this.activity = activity;
        this.colors = colors;
        this.listener = listener;
    }

    public void setShowRelation(boolean show) {
        this.showRelation = show;
    }

    public void setItems(List<Profile> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public int getCount() {
        return items.size();
    }

    public Object getItem(int position) {
        return items.get(position);
    }

    public long getItemId(int position) {
        return position;
    }

    public View getView(int position, View convertView, ViewGroup parent) {
        final Profile p = items.get(position);
        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (16 * d), (int) (10 * d), (int) (16 * d), (int) (10 * d));
        row.setBackgroundColor(0x00000000);

        AvatarView avatar = new AvatarView(activity);
        avatar.setSizeDp(46);
        avatar.setAvatar(p.avatarUrl, p.nameOrUsername(), p.isOnline != null && p.isOnline.booleanValue(), colors);
        row.addView(avatar);

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = (int) (12 * d);
        row.addView(text, tlp);

        TextView name = new TextView(activity);
        name.setText(p.nameOrUsername());
        name.setTextColor(colors.textPrimary);
        name.setTextSize(15);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(name);

        TextView handle = new TextView(activity);
        StringBuilder sb = new StringBuilder();
        if (p.username != null) sb.append("@").append(p.username);
        if (showRelation) {
            if (p.isSelf) sb.append("  ·  You");
            else if (p.isContact) sb.append(p.isFavorite ? "  ·  ★ Favorite" : "  ·  Contact");
        }
        handle.setText(sb.toString());
        handle.setTextColor(colors.textSecondary);
        handle.setTextSize(12.5f);
        handle.setSingleLine(true);
        handle.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(handle);

        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (listener != null) listener.onClick(p);
            }
        });
        return row;
    }
}
