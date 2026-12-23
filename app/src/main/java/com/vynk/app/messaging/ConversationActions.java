package com.vynk.app.messaging;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.groups.GroupInfoActivity;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;

import org.json.JSONObject;

import java.util.ArrayList;

/** Shared conversation operations: pin, mute, archive, read state and leaving groups. */
public final class ConversationActions {
    public interface Done {
        void onDone(boolean ok, String error);
    }

    private ConversationActions() {
    }

    public static void setFlags(final Context c, final String convId, final Boolean muted, final Boolean pinned,
                                final Boolean archived, final Boolean markedUnread, final Done done) {
        final Context app = c.getApplicationContext();
        ConversationStore.setFlagsLocal(app, convId, muted, pinned, archived, markedUnread);
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject a = new JSONObject();
                    a.put("p_conversation", convId);
                    a.put("p_muted", muted == null ? JSONObject.NULL : muted);
                    a.put("p_pinned", pinned == null ? JSONObject.NULL : pinned);
                    a.put("p_archived", archived == null ? JSONObject.NULL : archived);
                    a.put("p_marked_unread", markedUnread == null ? JSONObject.NULL : markedUnread);
                    VynkApi.rpcVoid("set_conversation_flags", a);
                    if (done != null) {
                        Task.post(new Runnable() {
                            public void run() {
                                done.onDone(true, null);
                            }
                        });
                    }
                } catch (final Throwable t) {
                    final String err = Errors.friendly(t);
                    Task.post(new Runnable() {
                        public void run() {
                            if (done != null) done.onDone(false, err);
                        }
                    });
                }
                SyncManager.kick(app);
            }
        });
    }

    /** Marks a conversation as read on the server and clears the local unread counter. */
    public static void ackRead(final Context c, final String convId) {
        final Context app = c.getApplicationContext();
        ConversationStore.clearUnreadLocal(app, convId);
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject a = new JSONObject();
                    a.put("p_conversation", convId);
                    a.put("p_read", true);
                    VynkApi.rpcVoid("ack_conversation", a);
                } catch (Throwable ignored) {
                }
                SyncManager.kick(app);
            }
        });
    }

    public static void leaveGroup(final Context c, final String convId, final Done done) {
        final Context app = c.getApplicationContext();
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject a = new JSONObject();
                    a.put("p_conversation", convId);
                    VynkApi.rpcVoid("leave_group", a);
                    ConversationStore.deleteLocal(app, convId);
                    if (done != null) {
                        Task.post(new Runnable() {
                            public void run() {
                                done.onDone(true, null);
                            }
                        });
                    }
                } catch (final Throwable t) {
                    final String err = Errors.friendly(t);
                    Task.post(new Runnable() {
                        public void run() {
                            if (done != null) done.onDone(false, err);
                        }
                    });
                }
                SyncManager.kick(app);
            }
        });
    }

    /** Long-press menu for a conversation row. */
    public static void showMenu(final Activity activity, final Conversation conv, final Runnable onChanged) {
        final String myId = AuthManager.get().userId();
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Integer> actions = new ArrayList<Integer>();
        // 1 pin, 2 mute, 3 archive, 4 read/unread, 5 group info, 6 leave group
        labels.add(conv.pinned ? "Unpin chat" : "Pin chat");
        actions.add(Integer.valueOf(1));
        labels.add(conv.muted ? "Unmute notifications" : "Mute notifications");
        actions.add(Integer.valueOf(2));
        labels.add(conv.archived ? "Unarchive chat" : "Archive chat");
        actions.add(Integer.valueOf(3));
        final boolean unread = conv.markedUnread || conv.unreadCount > 0;
        labels.add(unread ? "Mark as read" : "Mark as unread");
        actions.add(Integer.valueOf(4));
        if (conv.isGroup()) {
            labels.add("Group info");
            actions.add(Integer.valueOf(5));
            labels.add("Leave group");
            actions.add(Integer.valueOf(6));
        }
        AlertDialog.Builder b = new AlertDialog.Builder(activity);
        b.setTitle(conv.isGroup() ? (conv.name == null ? "Group" : conv.name) : "Chat options");
        b.setItems(labels.toArray(new String[labels.size()]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                int action = actions.get(which).intValue();
                if (action == 1) {
                    setFlags(activity, conv.id, null, Boolean.valueOf(!conv.pinned), null, null, null);
                } else if (action == 2) {
                    setFlags(activity, conv.id, Boolean.valueOf(!conv.muted), null, null, null, null);
                } else if (action == 3) {
                    setFlags(activity, conv.id, null, null, Boolean.valueOf(!conv.archived), null, null);
                } else if (action == 4) {
                    if (unread) ackRead(activity, conv.id);
                    else setFlags(activity, conv.id, null, null, null, Boolean.TRUE, null);
                } else if (action == 5) {
                    GroupInfoActivity.open(activity, conv.id);
                } else if (action == 6) {
                    confirmLeave(activity, conv, onChanged);
                }
                if (onChanged != null) onChanged.run();
                SyncManager.kick(activity);
            }
        });
        b.show();
    }

    private static void confirmLeave(final Activity activity, final Conversation conv, final Runnable onChanged) {
        new AlertDialog.Builder(activity)
                .setTitle("Leave group?")
                .setMessage("You will stop receiving messages from this group.")
                .setPositiveButton("Leave", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        leaveGroup(activity, conv.id, new Done() {
                            public void onDone(boolean ok, String error) {
                                if (!ok) com.vynk.app.ui.Ui.toast(activity, error);
                                if (onChanged != null) onChanged.run();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
