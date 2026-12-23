package com.vynk.app.messaging;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Palette;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.TimeUtils;

import java.util.ArrayList;
import java.util.List;

/** Conversation rows: avatar, name, last message preview, time, pin and unread badge. */
public class ChatListAdapter extends BaseAdapter {
    public interface Listener {
        void onClick(Conversation c);

        void onLongClick(Conversation c);
    }

    private final BaseActivity activity;
    private final Palette colors;
    private final Listener listener;
    private final List<Conversation> items = new ArrayList<Conversation>();

    public ChatListAdapter(BaseActivity activity, Palette colors, Listener listener) {
        this.activity = activity;
        this.colors = colors;
        this.listener = listener;
    }

    public void setItems(List<Conversation> list) {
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
        final Conversation conv = items.get(position);
        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        row.setBackgroundColor(0x00000000);

        String myId = AuthManager.get().userId();
        String name;
        String avatarPath;
        boolean online = false;
        String avatarBucket = "avatars";
        if (conv.isGroup()) {
            name = conv.name == null || conv.name.length() == 0 ? "Group" : conv.name;
            avatarPath = conv.avatarUrl;
        } else {
            Profile peer = ProfileStore.get(activity, conv.peerId);
            name = peer == null ? "Vynk user" : peer.nameOrUsername();
            avatarPath = peer == null ? null : peer.avatarUrl;
            online = peer != null && Boolean.TRUE.equals(peer.isOnline);
        }

        AvatarView avatar = new AvatarView(activity);
        avatar.setSizeDp(50);
        avatar.setAvatar(avatarPath, name, online, colors);
        row.addView(avatar);

        LinearLayout middle = new LinearLayout(activity);
        middle.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = (int) (12 * d);
        row.addView(middle, mlp);

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView tvName = new TextView(activity);
        tvName.setText(name);
        tvName.setTextColor(colors.textPrimary);
        tvName.setTextSize(16);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setSingleLine(true);
        tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(tvName, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvTime = new TextView(activity);
        tvTime.setText(TimeUtils.listTime(conv.lastMessageAt > 0 ? conv.lastMessageAt : conv.updatedAt));
        tvTime.setTextColor(conv.unreadCount > 0 && !conv.muted ? colors.primary : colors.textSecondary);
        tvTime.setTextSize(11);
        tvTime.setPadding((int) (8 * d), 0, 0, 0);
        top.addView(tvTime);
        middle.addView(top);

        LinearLayout bottom = new LinearLayout(activity);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, (int) (3 * d), 0, 0);

        Message last = conv.lastMessagePreview();
        String preview = "";
        if (last != null) {
            String txt = Message.previewText(activity, last);
            if (last.isSystem()) {
                preview = txt;
            } else if (last.isMine(myId)) {
                preview = "You: " + txt;
            } else if (conv.isGroup() && last.senderId != null) {
                preview = ProfileStore.name(activity, last.senderId) + ": " + txt;
            } else {
                preview = txt;
            }
        }
        TextView tvPreview = new TextView(activity);
        tvPreview.setText(preview);
        tvPreview.setTextColor(conv.unreadCount > 0 && !conv.muted ? colors.textPrimary : colors.textSecondary);
        tvPreview.setTextSize(13.5f);
        tvPreview.setSingleLine(true);
        tvPreview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bottom.addView(tvPreview, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (conv.muted) {
            ImageView muteIcon = new ImageView(activity);
            muteIcon.setImageResource(R.drawable.ic_clock);
            muteIcon.setColorFilter(colors.textSecondary);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams((int) (14 * d), (int) (14 * d));
            ilp.leftMargin = (int) (6 * d);
            bottom.addView(muteIcon, ilp);
        }
        if (conv.pinned) {
            ImageView pinIcon = new ImageView(activity);
            pinIcon.setImageResource(R.drawable.ic_star);
            pinIcon.setColorFilter(colors.textSecondary);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams((int) (14 * d), (int) (14 * d));
            ilp.leftMargin = (int) (6 * d);
            bottom.addView(pinIcon, ilp);
        }
        boolean showBadge = conv.unreadCount > 0 || conv.markedUnread;
        if (showBadge) {
            TextView badge = new TextView(activity);
            badge.setGravity(Gravity.CENTER);
            badge.setTextSize(11);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setTextColor(0xFFFFFFFF);
            badge.setPadding((int) (6 * d), (int) (2 * d), (int) (6 * d), (int) (2 * d));
            badge.setMinWidth((int) (20 * d));
            badge.setBackgroundDrawable(Ui.roundRect(conv.muted ? 0xFF5A6E8C : colors.primary, 10, activity));
            badge.setText(conv.unreadCount > 0 ? String.valueOf(conv.unreadCount) : "•");
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = (int) (8 * d);
            bottom.addView(badge, blp);
        }
        middle.addView(bottom);

        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (listener != null) listener.onClick(conv);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                if (listener != null) listener.onLongClick(conv);
                return true;
            }
        });
        return row;
    }
}
