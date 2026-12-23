package com.vynk.app.calling;

import android.content.Context;
import android.content.Intent;

import com.vynk.app.VynkApp;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.CallStore;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.notifications.VynkNotificationManager;
import com.vynk.app.profiles.Profile;

import org.json.JSONObject;

/** Turns call state from sync into incoming call screens or notifications, and missed call alerts. */
public final class CallManager implements SyncManager.CallEvents {
    private static CallManager instance;
    private final Context app;

    private CallManager(Context c) {
        this.app = c.getApplicationContext();
    }

    public static synchronized void init(Context c) {
        if (instance == null) {
            instance = new CallManager(c);
            SyncManager.setCallEvents(instance);
        }
    }

    @Override
    public void onRingingCall(String callId) {
        if (callId == null) return;
        Call call = CallStore.get(app, callId);
        if (call == null || !"ringing".equals(call.status)) return;
        String myId = AuthManager.get().userId();
        if (myId == null || !myId.equals(call.calleeId)) return;
        if (callId.equals(CallActivity.activeCallId)) return;
        if (CallActivity.activeCallId != null) {
            // Already in another call: show a notification only (the calls table stays ringing until it times out or is cancelled)
            Profile callerBusy = ProfileStore.get(app, call.callerId);
            VynkNotificationManager.notifyIncomingCall(app, callId, callerBusy == null ? "Vynk user" : callerBusy.nameOrUsername(), call.isVideo());
            return;
        }
        Profile caller = ProfileStore.get(app, call.callerId);
        String name = caller == null ? "Vynk user" : caller.nameOrUsername();
        if (VynkApp.isAppVisible()) {
            VynkNotificationManager.cancelIncomingCall(app);
            Intent i = new Intent(app, CallActivity.class);
            i.putExtra(CallActivity.EXTRA_CALL_ID, callId);
            i.putExtra(CallActivity.EXTRA_INCOMING, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                app.startActivity(i);
            } catch (Throwable t) {
                VynkNotificationManager.notifyIncomingCall(app, callId, name, call.isVideo());
            }
        } else {
            VynkNotificationManager.notifyIncomingCall(app, callId, name, call.isVideo());
        }
    }

    @Override
    public void onCallUpdated(String callId) {
        Call call = CallStore.get(app, callId);
        if (call != null && !"ringing".equals(call.status) && !callId.equals(CallActivity.activeCallId)) {
            VynkNotificationManager.cancelIncomingCall(app);
        }
    }

    @Override
    public void onCallSignal(JSONObject signal) {
        // Call state is polled from the calls row while a call is active; signals are reserved for future use.
    }

    @Override
    public void onMissedCall(String callId) {
        Call call = CallStore.get(app, callId);
        if (call == null) return;
        VynkNotificationManager.cancelIncomingCall(app);
        if (callId.equals(CallActivity.activeCallId)) return;
        Profile caller = ProfileStore.get(app, call.callerId);
        VynkNotificationManager.notifyMissedCall(app, caller == null ? "Vynk user" : caller.nameOrUsername(), call.isVideo());
    }
}
