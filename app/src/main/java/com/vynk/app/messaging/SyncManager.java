package com.vynk.app.messaging;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.vynk.app.VynkApp;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.CallStore;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.database.MessageStore;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.SyncStore;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.notifications.NetworkState;
import com.vynk.app.notifications.VynkNotificationManager;
import com.vynk.app.profiles.Profile;
import com.vynk.app.util.Prefs;
import com.vynk.app.util.Task;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Lightweight sync: one vynk_sync RPC returns every change (conversations, messages, receipts,
 * typing, calls), then the outbox sends queued messages. All jobs run on one serial thread.
 */
public final class SyncManager {
    public static final String ACTION_SYNC_DONE = "com.vynk.app.ACTION_SYNC_DONE";
    public static final String ACTION_SESSION_ENDED = "com.vynk.app.ACTION_SESSION_ENDED";

    public interface Listener {
        void onSyncFinished(boolean ok, String error);
    }

    public interface CallEvents {
        void onRingingCall(String callId);
        void onCallUpdated(String callId);
        void onCallSignal(JSONObject signal);
        void onMissedCall(String callId);
    }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<Listener>();
    private static volatile CallEvents callEvents;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean rerun = false;
    private static boolean running = false;

    private SyncManager() {
    }

    public static void addListener(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    public static void setCallEvents(CallEvents events) {
        callEvents = events;
    }

    /** Requests one full cycle: pull changes, send queued messages, update presence. */
    public static void kick(final Context context) {
        final Context app = context.getApplicationContext();
        synchronized (SyncManager.class) {
            if (running) {
                rerun = true;
                return;
            }
            running = true;
        }
        Task.runSerial(new Runnable() {
            public void run() {
                boolean ok = false;
                String error = null;
                try {
                    if (AuthManager.get().isLoggedIn() && Prefs.syncEnabled(app)) {
                        // Send queued messages first so the user's new message does not wait for the sync pull.
                        try {
                            OutboxManager.doFlush(app);
                        } catch (Throwable t) {
                            error = com.vynk.app.util.Errors.friendly(t);
                        }
                        try {
                            doSync(app);
                        } catch (Throwable t) {
                            if (error == null) error = com.vynk.app.util.Errors.friendly(t);
                        }
                        try {
                            VynkApi.rpcVoid("heartbeat", new JSONObject().put("p_online", true));
                        } catch (Throwable ignored) {
                        }
                        ok = error == null;
                    }
                } catch (Throwable t) {
                    error = com.vynk.app.util.Errors.friendly(t);
                }
                final boolean fOk = ok;
                final String fErr = error;
                MAIN.post(new Runnable() {
                    public void run() {
                        for (Listener l : LISTENERS) {
                            try {
                                l.onSyncFinished(fOk, fErr);
                            } catch (Throwable ignored) {
                            }
                        }
                        try {
                            app.sendBroadcast(new android.content.Intent(ACTION_SYNC_DONE).setPackage(app.getPackageName()));
                        } catch (Throwable ignored) {
                        }
                    }
                });
                boolean again;
                synchronized (SyncManager.class) {
                    running = false;
                    again = rerun;
                    rerun = false;
                }
                if (again) kick(app);
            }
        });
    }

    private static void doSync(Context app) throws Exception {
        AuthManager auth = AuthManager.get();
        String myId = auth.userId();
        if (myId == null) return;
        String cursor = SyncStore.kvGet(app, "sync_cursor");
        boolean initial = cursor == null;
        JSONObject args = new JSONObject();
        args.put("p_since", initial ? "1970-01-01T00:00:00Z" : cursor);
        final JSONObject res = VynkApi.rpcObject("vynk_sync", args);

        // 1. Own profile
        JSONObject ownJson = res.optJSONObject("profile");
        Profile own = Profile.fromOwn(ownJson);
        if (own != null) {
            ProfileStore.saveOwn(app, own);
            auth.updateCachedProfile(own.username, own.displayName);
        }

        // 2. Conversations
        JSONArray convs = res.optJSONArray("conversations");
        Set<String> needProfiles = new HashSet<String>();
        if (convs != null) {
            for (int i = 0; i < convs.length(); i++) {
                JSONObject c = convs.optJSONObject(i);
                if (c == null) continue;
                ConversationStore.upsertFromSync(app, c);
                String peer = c.optString("peer_id", null);
                if (peer != null && peer.length() > 0) needProfiles.add(peer);
            }
        }

        // 3. Messages: save + detect new incoming ones for notifications
        JSONArray msgs = res.optJSONArray("messages");
        long now = System.currentTimeMillis();
        Map<String, List<Message>> newByConv = new HashMap<String, List<Message>>();
        Set<String> deliverAck = new HashSet<String>();
        if (msgs != null) {
            for (int i = 0; i < msgs.length(); i++) {
                JSONObject o = msgs.optJSONObject(i);
                if (o == null) continue;
                Message m = Message.fromServer(o);
                boolean existed = false;
                if (m.clientUuid != null) existed = MessageStore.getByClientUuid(app, m.clientUuid) != null;
                if (!existed && m.id != null) existed = MessageStore.getById(app, m.id) != null;
                MessageStore.upsertServer(app, o);
                if (m.isSystem()) continue;
                if (m.isMine(myId)) continue;
                if (!existed) {
                    deliverAck.add(m.conversationId);
                    boolean recent = m.createdAt > now - 90000L;
                    Conversation conv = ConversationStore.get(app, m.conversationId);
                    if (!initial && recent && conv != null && !conv.muted) {
                        List<Message> list = newByConv.get(m.conversationId);
                        if (list == null) {
                            list = new ArrayList<Message>();
                            newByConv.put(m.conversationId, list);
                        }
                        list.add(m);
                    }
                }
            }
        }

        // 4. Receipts
        JSONArray receipts = res.optJSONArray("receipts");
        if (receipts != null) {
            for (int i = 0; i < receipts.length(); i++) {
                JSONObject r = receipts.optJSONObject(i);
                if (r == null) continue;
                MessageStore.applyReceipt(app, r.optString("message_id", null),
                        !r.isNull("delivered_at") && r.optString("delivered_at", "").length() > 0,
                        !r.isNull("read_at") && r.optString("read_at", "").length() > 0);
            }
        }

        // 5. Typing indicators
        SyncStore.replaceTyping(app, res.optJSONArray("typing"));

        // 6. Calls + signals
        JSONArray calls = res.optJSONArray("calls");
        String ringingId = null;
        String missedId = null;
        Set<String> updatedCalls = new HashSet<String>();
        if (calls != null) {
            for (int i = 0; i < calls.length(); i++) {
                JSONObject o = calls.optJSONObject(i);
                if (o == null) continue;
                com.vynk.app.calling.Call call = CallStore.upsert(app, o);
                if (call == null) continue;
                updatedCalls.add(call.id);
                if (myId.equals(call.calleeId) && "ringing".equals(call.status) && call.createdAt > now - 60000L) {
                    String seen = SyncStore.kvGet(app, "call_seen_" + call.id);
                    if (seen == null) {
                        SyncStore.kvPut(app, "call_seen_" + call.id, "1");
                        ringingId = call.id;
                    }
                }
                if (myId.equals(call.calleeId) && "missed".equals(call.status) && call.endedAt > now - 300000L) {
                    String seen = SyncStore.kvGet(app, "missed_seen_" + call.id);
                    if (seen == null) {
                        SyncStore.kvPut(app, "missed_seen_" + call.id, "1");
                        missedId = call.id;
                    }
                }
            }
        }
        JSONArray signals = res.optJSONArray("call_signals");
        if (signals != null) {
            long lastSignal = 0L;
            try {
                String ls = SyncStore.kvGet(app, "last_signal_id");
                if (ls != null) lastSignal = Long.parseLong(ls);
            } catch (Throwable ignored) {
            }
            long maxId = lastSignal;
            for (int i = 0; i < signals.length(); i++) {
                JSONObject s = signals.optJSONObject(i);
                if (s == null) continue;
                long sid = s.optLong("id", 0L);
                if (sid > maxId) maxId = sid;
                if (sid > lastSignal && callEvents != null) {
                    try {
                        callEvents.onCallSignal(s);
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (maxId > lastSignal) SyncStore.kvPut(app, "last_signal_id", String.valueOf(maxId));
        }

        // 7. Contacts and blocks
        SyncStore.replaceContacts(app, res.optJSONArray("contacts"), myId);
        SyncStore.replaceBlocked(app, res.optJSONArray("blocks"));
        for (com.vynk.app.contacts.Contact ct : SyncStore.listContacts(app)) {
            needProfiles.add(ct.id);
        }
        for (Profile b : SyncStore.listBlocked(app)) needProfiles.add(b.id);
        if (!needProfiles.isEmpty()) {
            // Refresh peer presence and contact profiles (single batched request, failures ignored).
            // Old phones use the in-app TLS client, so this is done at most every 90 seconds.
            boolean due;
            if (android.os.Build.VERSION.SDK_INT >= 20) {
                due = true;
            } else {
                due = false;
                try {
                    String last = SyncStore.kvGet(app, "profiles_sync_at");
                    long lastAt = last == null ? 0L : Long.parseLong(last);
                    due = now - lastAt > 90000L;
                } catch (Throwable ignored) {
                    due = true;
                }
            }
            if (due) {
                ProfileStore.refreshProfiles(app, needProfiles);
                if (android.os.Build.VERSION.SDK_INT < 20) {
                    try {
                        SyncStore.kvPut(app, "profiles_sync_at", String.valueOf(now));
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        // 8. Advance the cursor
        String serverTime = res.optString("server_time", null);
        if (serverTime != null && serverTime.length() > 0) {
            SyncStore.kvPut(app, "sync_cursor", serverTime);
        }

        // 9. Delivery receipts for newly received messages
        for (String convId : deliverAck) {
            try {
                JSONObject a = new JSONObject();
                a.put("p_conversation", convId);
                a.put("p_read", false);
                VynkApi.rpcVoid("ack_conversation", a);
            } catch (Throwable ignored) {
            }
        }

        // 10. Message notifications
        for (Map.Entry<String, List<Message>> e : newByConv.entrySet()) {
            String convId = e.getKey();
            List<Message> list = e.getValue();
            if (list.isEmpty()) continue;
            if (convId.equals(ChatActivity.activeConversationId) && VynkApp.isAppVisible()) continue;
            Conversation conv = ConversationStore.get(app, convId);
            if (conv == null) continue;
            Message last = list.get(list.size() - 1);
            String title;
            if (conv.isGroup()) {
                title = conv.name == null ? "Vynk group" : conv.name;
                Profile sender = ProfileStore.get(app, last.senderId);
                String senderName = sender == null ? "Vynk user" : sender.nameOrUsername();
                String preview = list.size() > 1 ? (list.size() + " new messages") : senderName + ": " + Message.previewText(app, last);
                VynkNotificationManager.notifyMessage(app, conv, title, preview, null);
            } else {
                Profile peer = ProfileStore.get(app, conv.peerId);
                title = peer == null ? "Vynk" : peer.nameOrUsername();
                String preview = list.size() > 1 ? (list.size() + " new messages") : Message.previewText(app, last);
                VynkNotificationManager.notifyMessage(app, conv, title, preview, null);
            }
        }

        // 11. Call events (UI / CallManager reacts)
        final CallEvents ce = callEvents;
        if (ce != null) {
            for (String id : updatedCalls) {
                try {
                    ce.onCallUpdated(id);
                } catch (Throwable ignored) {
                }
            }
            if (ringingId != null) {
                final String rid = ringingId;
                try {
                    ce.onRingingCall(rid);
                } catch (Throwable ignored) {
                }
            }
            if (missedId != null) {
                try {
                    ce.onMissedCall(missedId);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
