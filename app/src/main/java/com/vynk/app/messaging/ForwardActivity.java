package com.vynk.app.messaging;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.FrameLayout;
import android.widget.ListView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.database.MessageStore;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.util.Task;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Pick a conversation to forward a message to. Media is copied into the target chat folder. */
public class ForwardActivity extends ShellActivity {
    private static final String EXTRA_KIND = "kind";
    private static final String EXTRA_BODY = "body";
    private static final String EXTRA_MEDIA_PATH = "media_path";
    private static final String EXTRA_MIME = "mime";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_DURATION = "duration";
    private static final String EXTRA_WIDTH = "width";
    private static final String EXTRA_HEIGHT = "height";
    private static final String EXTRA_LOCAL_PATH = "local_path";

    private ChatListAdapter adapter;
    private boolean forwarding;

    public static void open(Activity a, Message m) {
        Intent i = new Intent(a, ForwardActivity.class);
        i.putExtra(EXTRA_KIND, m.kind);
        i.putExtra(EXTRA_BODY, m.body);
        i.putExtra(EXTRA_MEDIA_PATH, m.mediaPath);
        i.putExtra(EXTRA_MIME, m.mediaMime);
        i.putExtra(EXTRA_NAME, m.mediaName);
        i.putExtra(EXTRA_DURATION, m.mediaDurationMs);
        i.putExtra(EXTRA_WIDTH, m.mediaWidth);
        i.putExtra(EXTRA_HEIGHT, m.mediaHeight);
        i.putExtra(EXTRA_LOCAL_PATH, m.localMediaPath);
        a.startActivity(i);
    }

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("Forward to…");
        FrameLayout wrap = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        wrap.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        container.addView(wrap, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        List<Conversation> all = new ArrayList<Conversation>();
        all.addAll(ConversationStore.list(this, false));
        all.addAll(ConversationStore.list(this, true));
        adapter = new ChatListAdapter(this, colors, new ChatListAdapter.Listener() {
            public void onClick(Conversation c) {
                forwardTo(c);
            }

            public void onLongClick(Conversation c) {
            }
        });
        adapter.setItems(all);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Conversation c = (Conversation) adapter.getItem(position);
                if (c != null) forwardTo(c);
            }
        });
        if (all.isEmpty()) showBanner("Start a chat first, then forward your message.", false);
    }

    private void forwardTo(final Conversation target) {
        if (forwarding) return;
        final String kind = getIntent().getStringExtra(EXTRA_KIND);
        final String body = getIntent().getStringExtra(EXTRA_BODY);
        final String mediaPath = getIntent().getStringExtra(EXTRA_MEDIA_PATH);
        final String mime = getIntent().getStringExtra(EXTRA_MIME);
        final String name = getIntent().getStringExtra(EXTRA_NAME);
        final int duration = getIntent().getIntExtra(EXTRA_DURATION, 0);
        final int width = getIntent().getIntExtra(EXTRA_WIDTH, 0);
        final int height = getIntent().getIntExtra(EXTRA_HEIGHT, 0);
        final String localPath = getIntent().getStringExtra(EXTRA_LOCAL_PATH);
        final String myId = AuthManager.get().userId();

        boolean isText = kind == null || Message.KIND_TEXT.equals(kind);
        if (isText || ((mediaPath == null || mediaPath.length() == 0) && (localPath == null || localPath.length() == 0))) {
            MessageStore.insertPending(this, target.id, myId, Message.KIND_TEXT, body == null ? "" : body, null,
                    null, null, 0, null, 0, 0, 0, null, null);
            SyncManager.kick(this);
            toast("Forwarded");
            finish();
            return;
        }
        forwarding = true;
        showBanner("Forwarding…", false);
        Task.run(new Task.Work<File>() {
            public File run() throws Exception {
                File dir = new File(getCacheDir(), "out");
                if (!dir.exists()) dir.mkdirs();
                File dest = new File(dir, "fwd_" + System.currentTimeMillis() + ".bin");
                byte[] data;
                if (localPath != null && new File(localPath).exists()) {
                    data = ImageLoader.readFile(new File(localPath));
                } else {
                    data = VynkApi.download("media", mediaPath);
                }
                ImageLoader.writeFile(dest, data);
                return dest;
            }
        }, new Task.Done<File>() {
            public void onSuccess(File file) {
                if (isFinishing()) return;
                if (file == null) {
                    forwarding = false;
                    showBanner("Could not forward this attachment.", true);
                    return;
                }
                MessageStore.insertPending(ForwardActivity.this, target.id, myId, kind, null, null,
                        null, mime, file.length(), name, duration, width, height, null, file.getAbsolutePath());
                SyncManager.kick(ForwardActivity.this);
                toast("Forwarded");
                finish();
            }

            public void onError(String message) {
                forwarding = false;
                showBanner(message, true);
            }
        });
    }
}
