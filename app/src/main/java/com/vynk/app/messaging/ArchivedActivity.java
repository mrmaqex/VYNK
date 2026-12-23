package com.vynk.app.messaging;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.database.ConversationStore;
import com.vynk.app.ui.ShellActivity;

/** Chats the user archived. Long-press to unarchive or change other options. */
public class ArchivedActivity extends ShellActivity implements SyncManager.Listener {
    private ChatListAdapter adapter;
    private TextView empty;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Archived chats");
        FrameLayout wrap = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        wrap.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        empty = new TextView(this);
        empty.setText("No archived chats.");
        empty.setTextColor(colors.textSecondary);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER;
        wrap.addView(empty, elp);
        container.addView(wrap, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        adapter = new ChatListAdapter(this, colors, new ChatListAdapter.Listener() {
            public void onClick(Conversation c) {
                ChatActivity.open(ArchivedActivity.this, c.id);
            }

            public void onLongClick(Conversation c) {
                ConversationActions.showMenu(ArchivedActivity.this, c, new Runnable() {
                    public void run() {
                        refresh();
                    }
                });
            }
        });
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Conversation c = (Conversation) adapter.getItem(position);
                if (c != null) ChatActivity.open(ArchivedActivity.this, c.id);
            }
        });
        refresh();
    }

    private void refresh() {
        if (adapter == null) return;
        java.util.List<Conversation> list = ConversationStore.list(this, true);
        adapter.setItems(list);
        empty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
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
        refresh();
    }
}
