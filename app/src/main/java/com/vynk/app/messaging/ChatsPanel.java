package com.vynk.app.messaging;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.groups.NewGroupActivity;
import com.vynk.app.ui.MainPanel;
import com.vynk.app.ui.Palette;

import java.util.List;

/** Chats tab: conversation list with archived row, empty state and long-press options. */
public class ChatsPanel extends MainPanel {
    private ChatListAdapter adapter;
    private LinearLayout root;
    private View archivedRow;
    private TextView archivedText;
    private ListView listView;
    private TextView emptyView;
    private FrameLayout listWrap;

    public ChatsPanel(com.vynk.app.ui.BaseActivity activity, Palette colors) {
        super(activity, colors);
    }

    @Override
    protected View build() {
        final float d = activity.getResources().getDisplayMetrics().density;
        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        // Archived row
        archivedRow = new LinearLayout(activity);
        ((LinearLayout) archivedRow).setOrientation(LinearLayout.HORIZONTAL);
        ((LinearLayout) archivedRow).setGravity(Gravity.CENTER_VERTICAL);
        ((LinearLayout) archivedRow).setPadding((int) (16 * d), (int) (10 * d), (int) (16 * d), (int) (10 * d));
        archivedRow.setBackgroundColor(colors.bgSecondary);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_clock);
        icon.setColorFilter(colors.textSecondary);
        ((LinearLayout) archivedRow).addView(icon, new LinearLayout.LayoutParams((int) (18 * d), (int) (18 * d)));
        archivedText = new TextView(activity);
        archivedText.setTextColor(colors.textPrimary);
        archivedText.setTextSize(14);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        atlp.leftMargin = (int) (10 * d);
        ((LinearLayout) archivedRow).addView(archivedText, atlp);
        archivedRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                activity.startActivity(new Intent(activity, ArchivedActivity.class));
            }
        });
        root.addView(archivedRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        listWrap = new FrameLayout(activity);
        root.addView(listWrap, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        listView = new ListView(activity);
        listView.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        listView.setDividerHeight(1);
        listView.setCacheColorHint(0x00000000);
        listView.setSelector(android.R.color.transparent);
        listView.setVerticalScrollBarEnabled(false);
        listWrap.addView(listView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        emptyView = new TextView(activity);
        emptyView.setText(R.string.no_chats);
        emptyView.setTextColor(colors.textSecondary);
        emptyView.setTextSize(14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding((int) (32 * d), (int) (32 * d), (int) (32 * d), (int) (32 * d));
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER;
        listWrap.addView(emptyView, elp);

        adapter = new ChatListAdapter(activity, colors, new ChatListAdapter.Listener() {
            public void onClick(Conversation c) {
                ChatActivity.open(activity, c.id);
            }

            public void onLongClick(Conversation c) {
                ConversationActions.showMenu(activity, c, new Runnable() {
                    public void run() {
                        refresh();
                    }
                });
            }
        });
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Conversation c = (Conversation) adapter.getItem(position);
                if (c != null) ChatActivity.open(activity, c.id);
            }
        });
        return root;
    }

    @Override
    public void refresh() {
        if (!isBuilt()) return;
        List<Conversation> list = ConversationStore.list(activity, false);
        adapter.setItems(list);
        emptyView.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        int archived = ConversationStore.archivedCount(activity);
        archivedRow.setVisibility(archived > 0 ? View.VISIBLE : View.GONE);
        archivedText.setText("Archived (" + archived + ")");
        activity.updateBadge();
    }

    @Override
    public boolean hasAdd() {
        return true;
    }

    @Override
    public boolean hasSearch() {
        return true;
    }

    @Override
    public void onAddAction() {
        new AlertDialog.Builder(activity)
                .setTitle("Start something new")
                .setItems(new String[]{"New chat", "New group"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            activity.startActivity(new Intent(activity, NewChatActivity.class));
                        } else {
                            activity.startActivity(new Intent(activity, NewGroupActivity.class));
                        }
                    }
                })
                .show();
    }

    @Override
    public void onSearchAction() {
        activity.startActivity(new Intent(activity, NewChatActivity.class));
    }
}
