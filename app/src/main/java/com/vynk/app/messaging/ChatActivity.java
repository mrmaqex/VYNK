package com.vynk.app.messaging;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.database.MessageStore;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.SyncStore;
import com.vynk.app.groups.GroupInfoActivity;
import com.vynk.app.media.FileActions;
import com.vynk.app.media.ImageViewerActivity;
import com.vynk.app.media.MediaCompressor;
import com.vynk.app.media.VideoPlayerActivity;
import com.vynk.app.media.VoicePlayer;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.notifications.VynkNotificationManager;
import com.vynk.app.profiles.Profile;
import com.vynk.app.profiles.ProfileActivity;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Prefs;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Conversation screen: messages, replies, editing, media, voice notes and typing. */
public class ChatActivity extends BaseActivity implements SyncManager.Listener, VoicePlayer.Listener, MessageAdapter.Callbacks {
    public static final String EXTRA_CONVERSATION_ID = "conversation_id";
    /** Optional text put into the input box when the chat opens (status replies). */
    public static final String EXTRA_DRAFT = "draft";
    /** Conversation currently visible on screen; SyncManager skips its notifications. */
    public static String activeConversationId;

    private static final int PAGE = 30;
    private static final int REQ_IMAGE = 51;
    private static final int REQ_VIDEO = 52;
    private static final int REQ_FILE = 53;
    private static final int REQ_MIC = 71;
    private static final int MAX_MEDIA_BYTES = 20 * 1024 * 1024;

    private String convId;
    private String myId;
    private Conversation conv;
    private boolean isGroup;
    private boolean peerBlocked;
    private boolean hasOlder;
    private boolean loadingOlder;
    private boolean scrolledOnce;
    private boolean recording;

    private MessageAdapter adapter;
    private ListView list;
    private EditText etMessage;
    private ImageView btnSend;
    private ImageView btnAttach;
    private ImageView btnChatMore;
    private ImageView btnChatSearch;
    private ImageView btnChatBack;
    private LinearLayout searchBar;
    private EditText etChatSearch;
    private TextView tvSearchCount;
    /** True while the user searches saved messages of this chat. */
    private boolean searchActive;
    private LinearLayout replyBar;
    private LinearLayout inputBar;
    private LinearLayout recordBar;
    private TextView tvReplyName;
    private TextView tvReplyText;
    private TextView tvChatTitle;
    private TextView tvChatSubtitle;
    private TextView tvChatBanner;
    private TextView tvChatEmpty;
    private TextView tvRecTime;
    private AvatarView headerAvatar;

    private Message replyTo;
    private Message editing;
    /** True while the app itself changes the input text, so it is not saved as a draft or sent as typing. */
    private boolean programmaticText;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaRecorder recorder;
    private File recFile;
    private long recStartAt;

    private final Runnable ticker = new Runnable() {
        public void run() {
            updateSubtitle();
            handler.postDelayed(this, 2500);
        }
    };

    private final Runnable recTicker = new Runnable() {
        public void run() {
            if (!recording) return;
            long elapsed = System.currentTimeMillis() - recStartAt;
            tvRecTime.setText("● " + TimeUtils.clockDuration(elapsed / 1000));
            if (elapsed >= 300000L) {
                finishRecording(true);
            } else {
                handler.postDelayed(this, 500);
            }
        }
    };

    public static void open(Activity a, String conversationId) {
        open(a, conversationId, null);
    }

    public static void open(Activity a, String conversationId, String draft) {
        Intent i = new Intent(a, ChatActivity.class);
        i.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        if (draft != null && draft.length() > 0) i.putExtra(EXTRA_DRAFT, draft);
        a.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);
        convId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (convId == null) {
            finish();
            return;
        }
        myId = AuthManager.get().userId();
        findViewById(R.id.chatRoot).setBackgroundColor(Ui.wallpaperColor(colors, Prefs.getWallpaper(this)));

        list = (ListView) findViewById(R.id.listMessages);
        etMessage = (EditText) findViewById(R.id.etMessage);
        btnSend = (ImageView) findViewById(R.id.btnSend);
        btnAttach = (ImageView) findViewById(R.id.btnAttach);
        btnChatMore = (ImageView) findViewById(R.id.btnChatMore);
        btnChatSearch = (ImageView) findViewById(R.id.btnChatSearch);
        btnChatBack = (ImageView) findViewById(R.id.btnChatBack);
        searchBar = (LinearLayout) findViewById(R.id.searchBar);
        etChatSearch = (EditText) findViewById(R.id.etChatSearch);
        tvSearchCount = (TextView) findViewById(R.id.tvSearchCount);
        btnChatSearch.setColorFilter(colors.textSecondary);
        ((ImageView) findViewById(R.id.btnSearchClose)).setColorFilter(colors.textSecondary);
        etChatSearch.setTextColor(colors.textPrimary);
        etChatSearch.setHintTextColor(colors.textSecondary);
        tvSearchCount.setTextColor(colors.textSecondary);
        searchBar.setBackgroundColor(colors.bgSecondary);
        replyBar = (LinearLayout) findViewById(R.id.replyBar);
        inputBar = (LinearLayout) findViewById(R.id.inputBar);
        recordBar = (LinearLayout) findViewById(R.id.recordBar);
        tvReplyName = (TextView) findViewById(R.id.tvReplyName);
        tvReplyText = (TextView) findViewById(R.id.tvReplyText);
        tvChatTitle = (TextView) findViewById(R.id.tvChatTitle);
        tvChatSubtitle = (TextView) findViewById(R.id.tvChatSubtitle);
        tvChatBanner = (TextView) findViewById(R.id.tvChatBanner);
        tvChatEmpty = (TextView) findViewById(R.id.tvChatEmpty);
        tvRecTime = (TextView) findViewById(R.id.tvRecTime);

        findViewById(R.id.chatDivider).setBackgroundColor(colors.divider);
        findViewById(R.id.replyBar).setBackgroundColor(colors.bgSecondary);
        tvChatTitle.setTextColor(colors.textPrimary);
        tvChatSubtitle.setTextColor(colors.textSecondary);
        tvChatEmpty.setTextColor(colors.textSecondary);
        tvRecTime.setTextColor(colors.error);
        tvReplyText.setTextColor(colors.textSecondary);
        btnChatBack.setColorFilter(colors.textPrimary);
        btnChatMore.setColorFilter(colors.textSecondary);
        btnAttach.setColorFilter(colors.textSecondary);
        ((ImageView) findViewById(R.id.btnRecCancel)).setColorFilter(colors.error);
        ((ImageView) findViewById(R.id.btnRecSend)).setColorFilter(colors.primary);
        ((ImageView) findViewById(R.id.btnReplyClose)).setColorFilter(colors.textSecondary);
        etMessage.setTextColor(colors.textPrimary);
        etMessage.setHintTextColor(colors.textSecondary);
        etMessage.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 12, colors.divider));
        updateSendIcon();

        FrameLayout avatarWrap = (FrameLayout) findViewById(R.id.chatAvatarWrap);
        headerAvatar = new AvatarView(this);
        headerAvatar.setSizeDp(38);
        avatarWrap.addView(headerAvatar, new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));

        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setCacheColorHint(0x00000000);
        list.setVerticalScrollBarEnabled(false);
        list.setStackFromBottom(true);
        list.setTranscriptMode(AbsListView.TRANSCRIPT_MODE_NORMAL);

        adapter = new MessageAdapter(this, colors, false, this);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (firstVisibleItem == 0 && hasOlder && !loadingOlder && totalItemCount > 0 && list.getChildCount() > 0) {
                    loadOlder();
                }
            }
        });

        btnChatBack.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.chatTitleWrap).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openDetails();
            }
        });
        btnChatMore.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (conv != null) ConversationActions.showMenu(ChatActivity.this, conv, null);
            }
        });
        btnChatSearch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (searchActive) closeSearch();
                else openSearch();
            }
        });
        findViewById(R.id.btnSearchClose).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeSearch();
            }
        });
        etChatSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                runSearch();
            }
        });
        btnAttach.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (peerBlocked) {
                    toast("You blocked this user.");
                    return;
                }
                showAttachMenu();
            }
        });
        btnSend.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onSendTapped();
            }
        });
        // Restore an unsent draft (or a draft passed by another screen) before watching for edits.
        String startDraft = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_DRAFT);
        if (startDraft == null || startDraft.length() == 0) startDraft = Prefs.getDraft(this, convId);
        if (startDraft != null && startDraft.length() > 0) {
            setInputText(startDraft);
            Prefs.setDraft(this, convId, startDraft);
        }
        etMessage.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                updateSendIcon();
                if (programmaticText) return;
                // The draft is saved in onPause (and cleared on send) so typing does no disk writes.
                if (s.toString().trim().length() > 0 && !recording) {
                    TypingHelper.typing(ChatActivity.this, convId);
                }
            }
        });
        findViewById(R.id.btnReplyClose).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                replyTo = null;
                if (editing != null) exitEditMode();
                editing = null;
                updateReplyBar();
            }
        });
        findViewById(R.id.btnRecCancel).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finishRecording(false);
            }
        });
        findViewById(R.id.btnRecSend).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finishRecording(true);
            }
        });

        loadConversation();
        loadMessages(true);
    }

    private void loadConversation() {
        conv = ConversationStore.get(this, convId);
        if (conv == null) return;
        isGroup = conv.isGroup();
        adapter.setGroup(isGroup);
        synchronized (ChatActivity.class) {
            if (!isGroup) {
                peerBlocked = SyncStore.isBlockedLocal(this, conv.peerId);
            } else {
                peerBlocked = false;
            }
        }
        renderHeader();
        updateInputState();
    }

    private void renderHeader() {
        if (conv == null) return;
        if (isGroup) {
            String name = conv.name == null || conv.name.length() == 0 ? "Group" : conv.name;
            tvChatTitle.setText(name);
            headerAvatar.setAvatar(conv.avatarUrl, name, false, colors);
        } else {
            Profile peer = ProfileStore.get(this, conv.peerId);
            String name = peer == null ? "Chat" : peer.nameOrUsername();
            tvChatTitle.setText(name);
            headerAvatar.setAvatar(peer == null ? null : peer.avatarUrl, name, peer != null && Boolean.TRUE.equals(peer.isOnline) && !peerBlocked, colors);
        }
        updateSubtitle();
    }

    private void updateSubtitle() {
        if (conv == null) return;
        List<String> typing = SyncStore.typingUserIds(this, convId);
        ArrayList<String> names = new ArrayList<String>();
        for (String uid : typing) {
            if (uid != null && !uid.equals(myId)) names.add(ProfileStore.name(this, uid));
        }
        if (!names.isEmpty()) {
            String text;
            if (isGroup) {
                text = names.get(0) + (names.size() > 1 ? " and " + (names.size() - 1) + " more are typing…" : " is typing…");
            } else {
                text = "typing…";
            }
            tvChatSubtitle.setText(text);
            tvChatSubtitle.setTextColor(colors.primary);
            return;
        }
        if (isGroup) {
            String t = conv.membersCount + (conv.membersCount == 1 ? " member" : " members") + " · tap for info";
            tvChatSubtitle.setText(t);
            tvChatSubtitle.setTextColor(colors.textSecondary);
            return;
        }
        Profile peer = ProfileStore.get(this, conv.peerId);
        if (peerBlocked) {
            tvChatSubtitle.setText("blocked");
            tvChatSubtitle.setTextColor(colors.error);
        } else if (peer != null && Boolean.TRUE.equals(peer.isOnline)) {
            tvChatSubtitle.setText("online");
            tvChatSubtitle.setTextColor(colors.online);
        } else if (peer != null && peer.lastSeenAt > 0) {
            tvChatSubtitle.setText(TimeUtils.lastSeen(peer.lastSeenAt));
            tvChatSubtitle.setTextColor(colors.textSecondary);
        } else {
            tvChatSubtitle.setText("");
        }
    }

    private void updateInputState() {
        if (peerBlocked) {
            etMessage.setEnabled(false);
            etMessage.setHint("You blocked this user. Unblock to message.");
            btnAttach.setEnabled(false);
            Ui.setAlpha(btnAttach, 0.4f);
            showBanner("You blocked this user. Tap to view profile.", true);
            tvChatBanner.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (conv != null) ProfileActivity.open(ChatActivity.this, conv.peerId);
                }
            });
        } else {
            etMessage.setEnabled(true);
            etMessage.setHint(R.string.message_hint);
            btnAttach.setEnabled(true);
            Ui.setAlpha(btnAttach, 1f);
            hideBanner();
        }
    }

    private void showBanner(String text, boolean error) {
        int bg = error ? (colors.dark ? 0xFF3A1A1A : 0xFFFDE8E8) : (colors.dark ? 0xFF12304F : 0xFFE3F0FF);
        tvChatBanner.setBackgroundDrawable(Ui.roundRect(bg, 8, this));
        tvChatBanner.setTextColor(error ? colors.error : colors.primary);
        tvChatBanner.setText(text);
        tvChatBanner.setVisibility(View.VISIBLE);
    }

    private void hideBanner() {
        tvChatBanner.setVisibility(View.GONE);
        tvChatBanner.setOnClickListener(null);
    }

    /** Changes the input text without saving it as a draft or sending a typing signal. */
    private void setInputText(String text) {
        String value = text == null ? "" : text;
        programmaticText = true;
        try {
            etMessage.setText(value);
            etMessage.setSelection(etMessage.getText().length());
        } finally {
            programmaticText = false;
        }
    }

    /** Leaves edit mode and puts the saved draft (if any) back in the input box. */
    private void exitEditMode() {
        editing = null;
        setInputText("");
        String draft = Prefs.getDraft(this, convId);
        if (draft != null && draft.length() > 0) setInputText(draft);
    }

    private void updateSendIcon() {
        boolean hasText = etMessage.getText().toString().trim().length() > 0;
        if (hasText) {
            btnSend.setImageResource(R.drawable.ic_send);
            btnSend.setColorFilter(colors.primary);
        } else {
            btnSend.setImageResource(R.drawable.ic_mic);
            btnSend.setColorFilter(colors.textSecondary);
        }
    }

    // ------------------------------------------------------------------
    // In-chat search (saved messages of this conversation)
    // ------------------------------------------------------------------

    private void openSearch() {
        if (searchActive) return;
        searchActive = true;
        searchBar.setVisibility(View.VISIBLE);
        etChatSearch.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(etChatSearch, InputMethodManager.SHOW_IMPLICIT);
        runSearch();
    }

    private void closeSearch() {
        if (!searchActive) return;
        searchActive = false;
        searchBar.setVisibility(View.GONE);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && etChatSearch.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(etChatSearch.getWindowToken(), 0);
        }
        etChatSearch.setText("");
        tvSearchCount.setText("");
        loadMessages(true);
    }

    private void runSearch() {
        if (!searchActive) return;
        String q = etChatSearch.getText().toString().trim();
        if (q.length() == 0) {
            tvSearchCount.setText("Type a word to find messages saved on this phone.");
            List<Message> recent = MessageStore.latest(this, convId, Math.max(PAGE, adapter.getCount() + 12));
            adapter.setItems(recent);
            hasOlder = MessageStore.count(this, convId) > recent.size();
            tvChatEmpty.setVisibility(recent.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }
        List<Message> found = MessageStore.searchLocal(this, convId, q, 100);
        adapter.setItems(found);
        tvChatEmpty.setVisibility(View.GONE);
        if (found.isEmpty()) {
            tvSearchCount.setText("No messages match \"" + q + "\". Only messages saved on this phone are searched.");
        } else if (found.size() >= 100) {
            tvSearchCount.setText("Showing the newest 100 matches.");
        } else {
            tvSearchCount.setText(found.size() == 1 ? "1 message found" : found.size() + " messages found");
        }
    }

    private void loadMessages(boolean scrollToBottom) {
        if (searchActive) return;
        int target = Math.max(PAGE, adapter.getCount() + 12);
        final List<Message> msgs = MessageStore.latest(this, convId, target);
        adapter.setItems(msgs);
        hasOlder = MessageStore.count(this, convId) > msgs.size();
        tvChatEmpty.setVisibility(msgs.isEmpty() ? View.VISIBLE : View.GONE);
        if (scrollToBottom && msgs.size() > 0) {
            list.post(new Runnable() {
                public void run() {
                    if (!isFinishing() && adapter.getCount() > 0) {
                        list.setSelection(adapter.getCount() - 1);
                    }
                }
            });
        }
    }

    private void loadOlder() {
        loadingOlder = true;
        Message first = adapter.getCount() > 0 ? (Message) adapter.getItem(0) : null;
        if (first == null) {
            loadingOlder = false;
            return;
        }
        List<Message> older = MessageStore.older(this, convId, first.createdAt, PAGE);
        if (older.isEmpty()) {
            hasOlder = false;
            loadingOlder = false;
            return;
        }
        int prevFirst = list.getFirstVisiblePosition();
        View v = list.getChildAt(0);
        int top = v == null ? 0 : v.getTop();
        ArrayList<Message> merged = new ArrayList<Message>(older);
        for (int i = 0; i < adapter.getCount(); i++) merged.add((Message) adapter.getItem(i));
        adapter.setItems(merged);
        list.setSelectionFromTop(prevFirst + older.size(), top);
        hasOlder = older.size() == PAGE;
        loadingOlder = false;
    }

    private void openDetails() {
        if (conv == null) return;
        if (isGroup) GroupInfoActivity.open(this, convId);
        else ProfileActivity.open(this, conv.peerId);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        activeConversationId = convId;
        VynkNotificationManager.cancelConversation(this, convId);
        SyncManager.addListener(this);
        loadConversation();
        if (!scrolledOnce) {
            scrolledOnce = true;
            loadMessages(true);
        } else {
            loadMessages(false);
        }
        maybeAck();
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, 1500);
        SyncManager.kick(this);
    }

    @Override
    protected void onPause() {
        activeConversationId = null;
        SyncManager.removeListener(this);
        handler.removeCallbacks(ticker);
        if (editing == null && etMessage != null) Prefs.setDraft(this, convId, etMessage.getText().toString());
        if (recording) finishRecording(false);
        TypingHelper.stopTyping(this, convId);
        VoicePlayer.stop();
        adapter.setPlayback(null, false, 0, 0);
        super.onPause();
    }

    private void maybeAck() {
        Conversation c = ConversationStore.get(this, convId);
        if (c != null && (c.unreadCount > 0 || c.markedUnread)) {
            ConversationActions.ackRead(this, convId);
        }
    }

    @Override
    public void onSyncFinished(boolean ok, final String error) {
        if (isFinishing()) return;
        boolean hadConv = conv != null;
        loadConversation();
        if (searchActive) {
            runSearch();
            return;
        }
        if (hadConv != (conv != null)) loadMessages(true);
        int oldCount = adapter.getCount();
        boolean atBottom = list.getLastVisiblePosition() >= oldCount - 2;
        loadMessages(false);
        if (atBottom && adapter.getCount() != oldCount) {
            list.post(new Runnable() {
                public void run() {
                    if (adapter.getCount() > 0) list.setSelection(adapter.getCount() - 1);
                }
            });
        }
        if (!ok && error != null && !peerBlocked) {
            showBanner(error, true);
        } else if (ok && !peerBlocked) {
            hideBanner();
        }
        maybeAck();
    }

    @Override
    public void onBackPressed() {
        if (searchActive) {
            closeSearch();
            return;
        }
        finish();
    }

    // ------------------------------------------------------------------
    // Sending text / editing / deleting
    // ------------------------------------------------------------------

    private void onSendTapped() {
        String text = etMessage.getText().toString().trim();
        if (text.length() == 0) {
            if (editing != null) {
                toast("Type the new message or cancel editing.");
                return;
            }
            if (peerBlocked || conv == null) return;
            if (!hasMicPermission()) {
                askMicPermission();
                return;
            }
            startRecording();
            return;
        }
        if (editing != null) {
            submitEdit(text);
        } else {
            sendText(text);
        }
    }

    private void sendText(String text) {
        if (conv == null) return;
        String replyId = replyTo != null && !replyTo.isDeleted() ? replyTo.id : null;
        ConversationStore.get(this, convId);
        Message m = MessageStore.insertPending(this, convId, myId, Message.KIND_TEXT, text, replyId,
                null, null, 0, null, 0, 0, 0, null, null);
        etMessage.setText("");
        Prefs.setDraft(this, convId, "");
        replyTo = null;
        editing = null;
        updateReplyBar();
        adapter.setItems(MessageStore.latest(this, convId, Math.max(PAGE, adapter.getCount() + 1)));
        list.post(new Runnable() {
            public void run() {
                if (adapter.getCount() > 0) list.setSelection(adapter.getCount() - 1);
            }
        });
        TypingHelper.stopTyping(this, convId);
        SyncManager.kick(this);
    }

    private void submitEdit(final String text) {
        final Message target = editing;
        if (target == null || target.id == null) {
            exitEditMode();
            updateReplyBar();
            return;
        }
        if (text.equals(target.body)) {
            exitEditMode();
            updateReplyBar();
            return;
        }
        showBanner("Saving edit…", false);
        Task.run(new Task.Work<JSONObject>() {
            public JSONObject run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_message", target.id);
                a.put("p_body", text);
                a.put("p_delete", false);
                return VynkApi.rpcObject("update_message", a);
            }
        }, new Task.Done<JSONObject>() {
            public void onSuccess(JSONObject row) {
                if (isFinishing()) return;
                if (row != null && row.optString("id", "").length() > 0) MessageStore.upsertServer(ChatActivity.this, row);
                exitEditMode();
                updateReplyBar();
                hideBanner();
                loadMessages(false);
                SyncManager.kick(ChatActivity.this);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void confirmDelete(final Message m) {
        if (m.id == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete message?")
                .setMessage("This message will be deleted for everyone in the chat.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        deleteMessage(m);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteMessage(final Message m) {
        Task.run(new Task.Work<JSONObject>() {
            public JSONObject run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_message", m.id);
                a.put("p_body", JSONObject.NULL);
                a.put("p_delete", true);
                return VynkApi.rpcObject("update_message", a);
            }
        }, new Task.Done<JSONObject>() {
            public void onSuccess(JSONObject row) {
                if (isFinishing()) return;
                if (row != null && row.optString("id", "").length() > 0) {
                    MessageStore.upsertServer(ChatActivity.this, row);
                } else {
                    MessageStore.setDeletedLocal(ChatActivity.this, m.id, System.currentTimeMillis(), System.currentTimeMillis());
                }
                loadMessages(false);
                SyncManager.kick(ChatActivity.this);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private void updateReplyBar() {
        if (replyTo == null && editing == null) {
            replyBar.setVisibility(View.GONE);
            return;
        }
        replyBar.setVisibility(View.VISIBLE);
        if (editing != null) {
            tvReplyName.setText("Edit message");
            tvReplyText.setText(editing.body == null ? "" : editing.body);
            etMessage.requestFocus();
        } else {
            String name = replyTo.isMine(myId) ? "yourself" : ProfileStore.name(this, replyTo.senderId);
            tvReplyName.setText("Reply to " + name);
            tvReplyText.setText(Message.previewText(this, replyTo));
        }
    }

    // ------------------------------------------------------------------
    // MessageAdapter.Callbacks
    // ------------------------------------------------------------------

    @Override
    public void onMessageClick(Message m) {
        if (m.isDeleted() || m.isSystem()) return;
        if (Message.KIND_IMAGE.equals(m.kind)) {
            ImageViewerActivity.open(this, m);
        } else if (Message.KIND_VIDEO.equals(m.kind)) {
            VideoPlayerActivity.open(this, m);
        } else if (Message.KIND_VOICE.equals(m.kind) || Message.KIND_AUDIO.equals(m.kind)) {
            onVoiceToggle(m);
        } else if (Message.KIND_FILE.equals(m.kind)) {
            openFile(m);
        }
    }

    @Override
    public void onMessageLongClick(final Message m) {
        if (m.isDeleted() || m.isSystem()) return;
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Integer> ids = new ArrayList<Integer>();
        boolean hasBody = m.body != null && m.body.trim().length() > 0;
        if (hasBody) {
            labels.add("Copy text");
            ids.add(Integer.valueOf(1));
        }
        labels.add("Reply");
        ids.add(Integer.valueOf(2));
        if (m.isMine(myId) && Message.KIND_TEXT.equals(m.kind) && m.id != null) {
            labels.add("Edit message");
            ids.add(Integer.valueOf(3));
        }
        if (m.isMine(myId) && m.id != null) {
            labels.add("Delete for everyone");
            ids.add(Integer.valueOf(4));
        }
        labels.add("Forward");
        ids.add(Integer.valueOf(5));
        new AlertDialog.Builder(this)
                .setItems(labels.toArray(new String[labels.size()]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        int id = ids.get(which).intValue();
                        if (id == 1) {
                            copyText(m.body);
                        } else if (id == 2) {
                            if (editing != null) exitEditMode();
                            editing = null;
                            replyTo = m;
                            updateReplyBar();
                        } else if (id == 3) {
                            replyTo = null;
                            editing = m;
                            setInputText(m.body == null ? "" : m.body);
                            updateReplyBar();
                        } else if (id == 4) {
                            confirmDelete(m);
                        } else if (id == 5) {
                            ForwardActivity.open(ChatActivity.this, m);
                        }
                    }
                })
                .show();
    }

    private void copyText(String body) {
        if (body == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 11) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Vynk message", body));
            } else {
                android.text.ClipboardManager cm = (android.text.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setText(body);
            }
            toast("Copied to clipboard");
        } catch (Throwable t) {
            toast("Could not copy text");
        }
    }

    @Override
    public void onVoiceToggle(Message m) {
        String key = m.clientUuid != null ? m.clientUuid : m.id;
        if (key == null) return;
        if (m.localMediaPath != null && new File(m.localMediaPath).exists() && (m.mediaPath == null || m.mediaPath.length() == 0)) {
            VoicePlayer.toggleLocal(key, m.localMediaPath, this);
        } else if (m.mediaPath != null) {
            VoicePlayer.toggle(this, key, "media", m.mediaPath, this);
        } else if (m.localMediaPath != null) {
            VoicePlayer.toggleLocal(key, m.localMediaPath, this);
        } else {
            toast("Voice message is not available yet.");
        }
    }

    @Override
    public void onVoiceSeek(Message m, int positionMs) {
        String key = m.clientUuid != null ? m.clientUuid : m.id;
        VoicePlayer.seekTo(key, positionMs);
    }

    @Override
    public void onVoiceState(final String key, final boolean playing, final int positionMs, final int durationMs, final boolean completed, final String error) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(new Runnable() {
                public void run() {
                    onVoiceState(key, playing, positionMs, durationMs, completed, error);
                }
            });
            return;
        }
        if (isFinishing()) return;
        try {
            if (adapter != null) adapter.setPlayback(key, playing, positionMs, durationMs);
            if (error != null) toast(error);
        } catch (Throwable ignored) {
            // Never let a playback update crash the chat screen.
        }
    }

    @Override
    public void onFailedClick(final Message m) {
        String msg = m.error == null || m.error.length() == 0 ? "Check your connection and try again." : m.error;
        new AlertDialog.Builder(this)
                .setTitle("Message not sent")
                .setMessage(msg)
                .setPositiveButton("Try again", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        MessageStore.updateStatus(ChatActivity.this, m.clientUuid, Message.STATUS_PENDING, null);
                        loadMessages(false);
                        SyncManager.kick(ChatActivity.this);
                    }
                })
                .setNegativeButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        MessageStore.deleteByLocalId(ChatActivity.this, m.localId);
                        loadMessages(false);
                    }
                })
                .show();
    }

    @Override
    public void onAvatarClick(Message m) {
        ProfileActivity.open(this, m.senderId);
    }

    // ------------------------------------------------------------------
    // Attachments
    // ------------------------------------------------------------------

    private void showAttachMenu() {
        new AlertDialog.Builder(this)
                .setTitle("Send attachment")
                .setItems(new String[]{"Photo", "Video", "Document or audio"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) pick(REQ_IMAGE, "image/*");
                        else if (which == 1) pick(REQ_VIDEO, "video/*");
                        else pick(REQ_FILE, "*/*");
                    }
                })
                .show();
    }

    private void pick(int req, String mime) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType(mime);
        if (req == REQ_FILE) i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, "Choose"), req);
        } catch (Throwable t) {
            toast("No app found to pick files on this device.");
        }
    }

    private static class Prepared {
        String kind;
        File file;
        String mime;
        String name;
        int durationMs;
        int width;
        int height;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode != REQ_IMAGE && requestCode != REQ_VIDEO && requestCode != REQ_FILE) return;
        final Uri uri = data.getData();
        final int req = requestCode;
        final String resolvedMime = getContentResolver().getType(uri);
        final String resolvedName = queryDisplayName(uri);
        showBanner("Preparing attachment…", false);
        Task.run(new Task.Work<Prepared>() {
            public Prepared run() throws Exception {
                // Photos are held in memory as one byte[] while they are resized, so keep the cap
                // low enough for old phones (8 MB file -> about 12 MB peak during the read).
                byte[] raw = readUri(uri, req == REQ_IMAGE ? 8 * 1024 * 1024 : MAX_MEDIA_BYTES);
                if (raw == null || raw.length == 0) throw new Exception("Could not read the file");
                File dir = new File(getCacheDir(), "out");
                if (!dir.exists()) dir.mkdirs();
                long stamp = System.currentTimeMillis();
                Prepared p = new Prepared();
                if (req == REQ_IMAGE) {
                    return prepareImage(raw, resolvedMime, resolvedName, dir, stamp);
                } else if (req == REQ_VIDEO) {
                    return prepareVideo(raw, resolvedMime, resolvedName, dir, stamp);
                } else {
                    return prepareFile(raw, resolvedMime, resolvedName, dir, stamp);
                }
            }
        }, new Task.Done<Prepared>() {
            public void onSuccess(Prepared p) {
                if (isFinishing()) return;
                hideBanner();
                if (p == null) return;
                String replyId = replyTo != null && replyTo.id != null ? replyTo.id : null;
                MessageStore.insertPending(ChatActivity.this, convId, myId, p.kind, null, replyId,
                        null, p.mime, p.file.length(), p.name, p.durationMs, p.width, p.height, null, p.file.getAbsolutePath());
                replyTo = null;
                updateReplyBar();
                loadMessages(true);
                SyncManager.kick(ChatActivity.this);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private Prepared prepareImage(byte[] raw, String mime, String originalName, File dir, long stamp) throws Exception {
        Prepared p = new Prepared();
        p.kind = Message.KIND_IMAGE;
        boolean isGif = "image/gif".equals(mime) || (originalName != null && originalName.toLowerCase().endsWith(".gif"));
        if (isGif) {
            if (raw.length > 4 * 1024 * 1024) throw new Exception("This GIF is too large to send (max 4 MB).");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) throw new Exception("Could not read this GIF.");
            p.width = o.outWidth;
            p.height = o.outHeight;
            File f = new File(dir, "img_" + stamp + ".gif");
            ImageLoader_write(f, raw);
            p.file = f;
            p.mime = "image/gif";
            p.name = makeName(originalName, "photo.gif");
            return p;
        }
        byte[] jpg;
        File rawFile = new File(dir, "raw_" + stamp + ".img");
        try {
            ImageLoader_write(rawFile, raw);
            // The temp file lets the compressor read the camera rotation from the EXIF header.
            jpg = MediaCompressor.compressChatImage(raw, rawFile.getAbsolutePath());
        } finally {
            try {
                rawFile.delete();
            } catch (Throwable ignored) {
            }
        }
        if (jpg == null || jpg.length == 0) throw new Exception("Could not read this image.");
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpg, 0, jpg.length, o);
        p.width = Math.max(0, o.outWidth);
        p.height = Math.max(0, o.outHeight);
        File f = new File(dir, "img_" + stamp + ".jpg");
        ImageLoader_write(f, jpg);
        p.file = f;
        p.mime = "image/jpeg";
        p.name = "photo.jpg";
        // Thumbnail for fast bubbles on slow connections
        try {
            Bitmap thumb = MediaCompressor.decodeScaled(jpg, 320);
            if (thumb != null) {
                FileOutputStream out = new FileOutputStream(f.getAbsolutePath() + ".thumb.jpg");
                thumb.compress(Bitmap.CompressFormat.JPEG, 72, out);
                out.close();
                thumb.recycle();
            }
        } catch (Throwable ignored) {
        }
        return p;
    }

    private Prepared prepareVideo(byte[] raw, String mime, String originalName, File dir, long stamp) throws Exception {
        Prepared p = new Prepared();
        p.kind = Message.KIND_VIDEO;
        File f = new File(dir, "vid_" + stamp + ".mp4");
        ImageLoader_write(f, raw);
        p.file = f;
        p.mime = mime == null ? "video/mp4" : mime;
        p.name = makeName(originalName, "video.mp4");
        if (Build.VERSION.SDK_INT >= 10) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(f.getAbsolutePath());
                String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (d != null) p.durationMs = Integer.parseInt(d);
                Bitmap frame = mmr.getFrameAtTime(1000000L);
                if (frame != null) {
                    p.width = frame.getWidth();
                    p.height = frame.getHeight();
                    int max = Math.max(p.width, p.height);
                    Bitmap small = frame;
                    if (max > 480) {
                        float sc = 480f / max;
                        small = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(p.width * sc)), Math.max(1, Math.round(p.height * sc)), true);
                    }
                    FileOutputStream out = new FileOutputStream(f.getAbsolutePath() + ".thumb.jpg");
                    small.compress(Bitmap.CompressFormat.JPEG, 72, out);
                    out.close();
                    if (small != frame) small.recycle();
                    frame.recycle();
                }
            } catch (Throwable ignored) {
            } finally {
                try {
                    mmr.release();
                } catch (Throwable ignored) {
                }
            }
        }
        return p;
    }

    private Prepared prepareFile(byte[] raw, String mime, String originalName, File dir, long stamp) throws Exception {
        Prepared p = new Prepared();
        String m = mime == null ? "" : mime;
        if (m.startsWith("audio/")) p.kind = Message.KIND_AUDIO;
        else p.kind = Message.KIND_FILE;
        if (m.length() == 0 && originalName != null) {
            int dot = originalName.lastIndexOf('.');
            if (dot >= 0) {
                m = FileActions.mimeOf(this, originalName, "application/octet-stream");
            }
        }
        p.mime = m.length() == 0 ? "application/octet-stream" : m;
        String name = makeName(originalName, "file_" + stamp + ".bin");
        File f = new File(dir, "file_" + stamp + "_" + name.replaceAll("[^A-Za-z0-9._-]", "_"));
        ImageLoader_write(f, raw);
        p.file = f;
        p.name = name;
        if (p.kind.equals(Message.KIND_AUDIO)) {
            if (Build.VERSION.SDK_INT >= 10) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(f.getAbsolutePath());
                    String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    if (d != null) p.durationMs = Integer.parseInt(d);
                } catch (Throwable ignored) {
                } finally {
                    try {
                        mmr.release();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return p;
    }

    private static void ImageLoader_write(File f, byte[] data) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(data);
            out.flush();
        } finally {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String makeName(String original, String fallback) {
        if (original == null || original.trim().length() == 0) return fallback;
        String s = original.trim().replace('/', '_').replace('\\', '_');
        if (s.length() > 80) s = s.substring(s.length() - 80);
        return s;
    }

    private byte[] readUri(Uri uri, int maxBytes) throws Exception {
        InputStream in;
        if ("content".equals(uri.getScheme())) {
            in = getContentResolver().openInputStream(uri);
        } else {
            in = new java.io.FileInputStream(uri.getPath());
        }
        if (in == null) throw new Exception("Could not open the file");
        try {
            return MediaCompressor.readLimited(in, maxBytes);
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("too large")) {
                throw new Exception("File is too large. Maximum size is " + TimeUtils.fileSize(maxBytes) + ".");
            }
            throw e;
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private String queryDisplayName(Uri uri) {
        Cursor cur = null;
        try {
            cur = getContentResolver().query(uri, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return cur.getString(idx);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cur != null) try {
                cur.close();
            } catch (Throwable ignored) {
            }
        }
        String last = uri.getLastPathSegment();
        return last == null ? null : last;
    }

    private void openFile(final Message m) {
        if (m.localMediaPath != null && new File(m.localMediaPath).exists()) {
            FileActions.openLocal(this, new File(m.localMediaPath), m.mediaName, m.mediaMime);
            return;
        }
        if (m.mediaPath == null) {
            toast("This file is still uploading.");
            return;
        }
        showBanner("Downloading " + (m.mediaName == null ? "file" : m.mediaName) + "…", false);
        final Activity act = this;
        Task.run(new Task.Work<File>() {
            public File run() throws Exception {
                return FileActions.downloadToDownloads(act, "media", m.mediaPath, m.mediaName == null ? "file.bin" : m.mediaName);
            }
        }, new Task.Done<File>() {
            public void onSuccess(File value) {
                if (isFinishing()) return;
                hideBanner();
                if (value != null) FileActions.openFile(act, value, m.mediaName, m.mediaMime);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    // ------------------------------------------------------------------
    // Voice recording
    // ------------------------------------------------------------------

    private boolean hasMicPermission() {
        try {
            return checkCallingOrSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return true;
        }
    }

    private void askMicPermission() {
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        } else {
            toast("Allow microphone permission for Vynk in Android Settings, then try again.");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_MIC) {
            if (grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (peerBlocked || conv == null) return;
                startRecording();
            } else {
                toast("Allow microphone permission for Vynk in Android Settings to record voice messages.");
            }
        }
    }

    private void startRecording() {
        if (recording) return;
        try {
            File dir = new File(getCacheDir(), "voices");
            if (!dir.exists()) dir.mkdirs();
            recFile = new File(dir, "rec_" + System.currentTimeMillis() + ".amr");
            recorder = new MediaRecorder();
            recorder.setOnErrorListener(new MediaRecorder.OnErrorListener() {
                public void onError(MediaRecorder mr, int what, int extra) {
                    if (recording) {
                        try {
                            finishRecording(false);
                        } catch (Throwable ignored) {
                        }
                        toast("Recording stopped because of a microphone error.");
                    }
                }
            });
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.AMR_NB);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
            recorder.setOutputFile(recFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recStartAt = System.currentTimeMillis();
            recording = true;
            etMessage.setText("");
            inputBar.setVisibility(View.GONE);
            recordBar.setVisibility(View.VISIBLE);
            tvRecTime.setText("● 0:00");
            handler.post(recTicker);
            TypingHelper.stopTyping(this, convId);
        } catch (Throwable t) {
            releaseRecorder();
            recording = false;
            inputBar.setVisibility(View.VISIBLE);
            recordBar.setVisibility(View.GONE);
            toast("Could not start recording. Check that the microphone is available.");
        }
    }

    private void finishRecording(boolean send) {
        if (!recording) return;
        recording = false;
        handler.removeCallbacks(recTicker);
        long elapsed = System.currentTimeMillis() - recStartAt;
        try {
            recorder.stop();
        } catch (Throwable t) {
            elapsed = 0; // recording was too short to produce a valid file
        }
        releaseRecorder();
        inputBar.setVisibility(View.VISIBLE);
        recordBar.setVisibility(View.GONE);
        if (!send) {
            if (recFile != null) recFile.delete();
            return;
        }
        if (elapsed < 700 || recFile == null || !recFile.exists() || recFile.length() < 200) {
            if (recFile != null) recFile.delete();
            toast("Recording was too short");
            return;
        }
        final File voiceFile = recFile;
        try {
            int duration = (int) Math.min(elapsed, 300000L);
            MessageStore.insertPending(this, convId, myId, Message.KIND_VOICE, null, null,
                    null, "audio/amr", voiceFile.length(), "voice_" + System.currentTimeMillis() + ".amr", duration,
                    0, 0, null, voiceFile.getAbsolutePath());
            adapter.setItems(MessageStore.latest(this, convId, Math.max(PAGE, adapter.getCount() + 1)));
            list.post(new Runnable() {
                public void run() {
                    if (!isFinishing() && adapter.getCount() > 0) list.setSelection(adapter.getCount() - 1);
                }
            });
            SyncManager.kick(this);
        } catch (Throwable t) {
            toast("Could not save the voice message. Please try again.");
        }
    }

    private void releaseRecorder() {
        if (recorder != null) {
            try {
                recorder.reset();
            } catch (Throwable ignored) {
            }
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            recorder = null;
        }
    }
}
