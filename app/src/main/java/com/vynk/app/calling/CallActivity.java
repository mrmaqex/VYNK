package com.vynk.app.calling;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.CallStore;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.notifications.VynkNotificationManager;
import com.vynk.app.profiles.Profile;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;

/** Voice and video call screen: signaling via Supabase, media via RTP (PCMU) through the gateway. */
public class CallActivity extends BaseActivity implements RtpSession.Listener, CameraPreview.Listener {
    public static final String EXTRA_CALL_ID = "call_id";
    public static final String EXTRA_INCOMING = "incoming";
    public static final String EXTRA_PEER_ID = "peer_id";
    public static final String EXTRA_PEER_NAME = "peer_name";
    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_OUTGOING = "outgoing";

    /** Non-null while a CallActivity owns a call; used by CallManager and notifications. */
    public static volatile String activeCallId;

    private static final String ST_PREPARING = "preparing";
    private static final String ST_RINGING = "ringing";
    private static final String ST_INCOMING = "incoming";
    private static final String ST_CONNECTING = "connecting";
    private static final String ST_CONNECTED = "connected";
    private static final String ST_ENDED = "ended";

    private String state = ST_PREPARING;
    private String endMessage = "";
    private String callId;
    private boolean incoming;
    private boolean outgoing;
    private String peerId;
    private String peerName;
    private String peerAvatar;
    private boolean videoCall;
    private Call call;
    private RtpSession session;
    private CameraPreview cameraPreview;
    private boolean speaker;
    private boolean muted;
    private boolean audioConnected;
    private long connectedAt;
    private boolean polling;
    private boolean pollBusy;
    private boolean endSent;
    private boolean vibrating;
    private long lastVibrateCheck;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private FrameLayout previewHost;
    private LinearLayout centerCard;
    private AvatarView avatar;
    private TextView tvName;
    private TextView tvState;
    private TextView tvNote;
    private LinearLayout controlsRow;
    private LinearLayout incomingRow;

    private Ctrl ctrlMute;
    private Ctrl ctrlSpeaker;
    private Ctrl ctrlSwitch;
    private Ctrl ctrlEnd;
    private Ctrl ctrlAccept;
    private Ctrl ctrlDecline;

    private static class Ctrl {
        LinearLayout view;
        View circle;
        ImageView icon;
        TextView label;
    }

    private static class PeerResult {
        String name;
        String avatar;
    }

    public static void startOutgoing(Activity a, String peerId, String peerName, String kind) {
        Intent i = new Intent(a, CallActivity.class);
        i.putExtra(EXTRA_PEER_ID, peerId);
        i.putExtra(EXTRA_PEER_NAME, peerName);
        i.putExtra(EXTRA_KIND, kind);
        i.putExtra(EXTRA_OUTGOING, true);
        a.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Intent intent = getIntent();
        callId = intent == null ? null : intent.getStringExtra(EXTRA_CALL_ID);
        incoming = intent != null && intent.getBooleanExtra(EXTRA_INCOMING, false);
        outgoing = intent != null && intent.getBooleanExtra(EXTRA_OUTGOING, false);
        peerId = intent == null ? null : intent.getStringExtra(EXTRA_PEER_ID);
        peerName = intent == null ? null : intent.getStringExtra(EXTRA_PEER_NAME);
        String kind = intent == null ? "voice" : intent.getStringExtra(EXTRA_KIND);
        videoCall = "video".equals(kind);
        buildUi();
        VynkNotificationManager.cancelIncomingCall(this);

        if (incoming && callId != null) {
            activeCallId = callId;
            setupIncoming();
        } else if (outgoing && peerId != null) {
            startOutgoingCall();
        } else {
            finish();
        }
    }

    // ------------------------------------------------------------------
    // UI construction
    // ------------------------------------------------------------------

    private void buildUi() {
        float d = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF071426);

        previewHost = new FrameLayout(this);
        root.addView(previewHost, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        centerCard = new LinearLayout(this);
        centerCard.setOrientation(LinearLayout.VERTICAL);
        centerCard.setGravity(Gravity.CENTER_HORIZONTAL);
        centerCard.setPadding((int) (22 * d), (int) (20 * d), (int) (22 * d), (int) (20 * d));
        centerCard.setBackgroundDrawable(Ui.roundRect(0x99071426, 20, this));
        avatar = new AvatarView(this);
        avatar.setSizeDp(92);
        centerCard.addView(avatar, new LinearLayout.LayoutParams((int) (92 * d), (int) (92 * d)));
        tvName = new TextView(this);
        tvName.setTextColor(0xFFFFFFFF);
        tvName.setTextSize(24);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setGravity(Gravity.CENTER);
        tvName.setSingleLine(true);
        tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = (int) (12 * d);
        centerCard.addView(tvName, nlp);
        tvState = new TextView(this);
        tvState.setTextColor(0xFFC7D2E5);
        tvState.setTextSize(14.5f);
        tvState.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = (int) (4 * d);
        centerCard.addView(tvState, slp);
        tvNote = new TextView(this);
        tvNote.setTextColor(0xFF8FA3BF);
        tvNote.setTextSize(12);
        tvNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ntlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ntlp.topMargin = (int) (8 * d);
        centerCard.addView(tvNote, ntlp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        root.addView(centerCard, clp);

        // Bottom control rows
        controlsRow = new LinearLayout(this);
        controlsRow.setOrientation(LinearLayout.HORIZONTAL);
        controlsRow.setGravity(Gravity.CENTER);
        ctrlMute = makeCtrl(R.drawable.ic_mic, "Mute", new View.OnClickListener() {
            public void onClick(View v) {
                toggleMute();
            }
        });
        ctrlSpeaker = makeCtrl(R.drawable.ic_speaker, "Speaker", new View.OnClickListener() {
            public void onClick(View v) {
                toggleSpeaker();
            }
        });
        ctrlSwitch = makeCtrl(R.drawable.ic_switch_camera, "Flip camera", new View.OnClickListener() {
            public void onClick(View v) {
                if (cameraPreview != null) cameraPreview.toggleCamera();
            }
        });
        ctrlEnd = makeCtrl(R.drawable.ic_end, "End", new View.OnClickListener() {
            public void onClick(View v) {
                hangup();
            }
        });
        controlsRow.addView(ctrlMute.view);
        controlsRow.addView(ctrlSpeaker.view);
        controlsRow.addView(ctrlSwitch.view);
        controlsRow.addView(ctrlEnd.view);
        FrameLayout.LayoutParams ctlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        ctlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        ctlp.bottomMargin = (int) (34 * d);
        root.addView(controlsRow, ctlp);

        incomingRow = new LinearLayout(this);
        incomingRow.setOrientation(LinearLayout.HORIZONTAL);
        incomingRow.setGravity(Gravity.CENTER);
        ctrlDecline = makeCtrl(R.drawable.ic_end, "Decline", new View.OnClickListener() {
            public void onClick(View v) {
                declineIncoming();
            }
        });
        ctrlAccept = makeCtrl(R.drawable.ic_call, "Accept", new View.OnClickListener() {
            public void onClick(View v) {
                acceptIncoming();
            }
        });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = (int) (34 * d);
        gap.rightMargin = (int) (34 * d);
        incomingRow.addView(ctrlDecline.view, gap);
        incomingRow.addView(ctrlAccept.view, gap);
        FrameLayout.LayoutParams irlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        irlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        irlp.bottomMargin = (int) (44 * d);
        root.addView(incomingRow, irlp);

        setContentView(root);
        findViewById(android.R.id.content).setBackgroundColor(0xFF071426);
        render();
    }

    private Ctrl makeCtrl(int iconRes, String label, View.OnClickListener click) {
        float d = getResources().getDisplayMetrics().density;
        Ctrl c = new Ctrl();
        c.view = new LinearLayout(this);
        c.view.setOrientation(LinearLayout.VERTICAL);
        c.view.setGravity(Gravity.CENTER_HORIZONTAL);
        c.view.setPadding((int) (9 * d), (int) (4 * d), (int) (9 * d), (int) (4 * d));
        c.view.setClickable(true);
        FrameLayout circleWrap = new FrameLayout(this);
        c.circle = circleWrap;
        circleWrap.setBackgroundDrawable(Ui.circle(0x33FFFFFF));
        c.icon = new ImageView(this);
        c.icon.setImageResource(iconRes);
        c.icon.setColorFilter(0xFFFFFFFF);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (28 * d), (int) (28 * d));
        ilp.gravity = Gravity.CENTER;
        circleWrap.addView(c.icon, ilp);
        c.view.addView(circleWrap, new LinearLayout.LayoutParams((int) (62 * d), (int) (62 * d)));
        c.label = new TextView(this);
        c.label.setText(label);
        c.label.setTextColor(0xFFFFFFFF);
        c.label.setTextSize(11.5f);
        c.label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = (int) (6 * d);
        c.view.addView(c.label, llp);
        c.view.setOnClickListener(click);
        return c;
    }

    private void styleCtrl(Ctrl c, int circleColor, int iconColor, String label) {
        c.circle.setBackgroundDrawable(Ui.circle(circleColor));
        c.icon.setColorFilter(iconColor);
        c.label.setText(label);
    }

    // ------------------------------------------------------------------
    // Peer info
    // ------------------------------------------------------------------

    private void resolvePeerAsync() {
        if (peerId == null) return;
        final String pid = peerId;
        Task.run(new Task.Work<PeerResult>() {
            public PeerResult run() {
                Profile p = ProfileStore.get(CallActivity.this, pid);
                if (p == null) {
                    ProfileStore.refreshProfiles(CallActivity.this, Collections.singletonList(pid));
                    p = ProfileStore.get(CallActivity.this, pid);
                }
                PeerResult r = new PeerResult();
                if (p != null) {
                    r.name = p.nameOrUsername();
                    r.avatar = p.avatarUrl;
                }
                return r;
            }
        }, new Task.Done<PeerResult>() {
            public void onSuccess(PeerResult value) {
                if (isFinishing() || value == null) return;
                if (value.name != null && (peerName == null || peerName.equals("Vynk user") || peerName.equals("Chat"))) peerName = value.name;
                if (value.avatar != null) peerAvatar = value.avatar;
                render();
            }

            public void onError(String message) {
            }
        });
    }

    // ------------------------------------------------------------------
    // Outgoing call
    // ------------------------------------------------------------------

    private void startOutgoingCall() {
        state = ST_PREPARING;
        activeCallId = "pending";
        render();
        resolvePeerAsync();
        final String useKind = videoCall ? "video" : "voice";
        Task.run(new Task.Work<JSONObject>() {
            public JSONObject run() throws Exception {
                JSONObject relay = RtcClient.prepare();
                JSONObject args = new JSONObject();
                args.put("p_callee", peerId);
                args.put("p_kind", useKind);
                args.put("p_relay", relay);
                return VynkApi.rpcObject("start_call", args);
            }
        }, new Task.Done<JSONObject>() {
            public void onSuccess(JSONObject row) {
                if (isFinishing()) return;
                Call c = Call.fromJson(row);
                if (c == null || c.id == null) {
                    endWithMessage("The call could not be started.", true);
                    return;
                }
                call = c;
                callId = c.id;
                activeCallId = c.id;
                CallStore.upsert(CallActivity.this, row);
                state = ST_RINGING;
                render();
                startPolling();
            }

            public void onError(String message) {
                if (isFinishing()) return;
                endWithMessage(message, false);
            }
        });
    }

    // ------------------------------------------------------------------
    // Incoming call
    // ------------------------------------------------------------------

    private void setupIncoming() {
        state = ST_INCOMING;
        call = CallStore.get(this, callId);
        if (call != null) {
            peerId = call.callerId;
            videoCall = call.isVideo();
            resolvePeerAsync();
        }
        startVibrating();
        render();
        startPolling();
    }

    private void acceptIncoming() {
        if (ST_CONNECTED.equals(state) || ST_CONNECTING.equals(state) || ST_ENDED.equals(state)) return;
        if (!RtcClient.isConfigured()) {
            new AlertDialog.Builder(this)
                    .setTitle("Calling is not configured")
                    .setMessage("This build has no VYNK call gateway configured (VYNK_RTC_GATEWAY_URL), so live audio cannot start. You can only decline this call. See gateway/README.md for setup.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        stopVibrating();
        state = ST_CONNECTING;
        render();
        final String cid = callId;
        Task.run(new Task.Work<JSONObject>() {
            public JSONObject run() throws Exception {
                JSONObject args = new JSONObject();
                args.put("p_call", cid);
                args.put("p_accept", true);
                args.put("p_relay", JSONObject.NULL);
                return VynkApi.rpcObject("respond_call", args);
            }
        }, new Task.Done<JSONObject>() {
            public void onSuccess(JSONObject row) {
                if (isFinishing()) return;
                Call c = Call.fromJson(row);
                if (c == null || !"accepted".equals(c.status)) {
                    endWithMessage("The call is no longer available.", true);
                    return;
                }
                call = c;
                connectMedia(c);
            }

            public void onError(String message) {
                if (isFinishing()) return;
                endWithMessage(message, true);
            }
        });
    }

    private void declineIncoming() {
        stopVibrating();
        polling = false;
        handler.removeCallbacks(pollRunnable);
        final String cid = callId;
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject args = new JSONObject();
                    args.put("p_call", cid);
                    args.put("p_accept", false);
                    args.put("p_relay", JSONObject.NULL);
                    VynkApi.rpcVoid("respond_call", args);
                } catch (Throwable ignored) {
                }
            }
        });
        endSent = true;
        state = ST_ENDED;
        finish();
    }

    // ------------------------------------------------------------------
    // Media
    // ------------------------------------------------------------------

    private void connectMedia(Call c) {
        JSONObject relay = null;
        try {
            if (c.relayJson != null) relay = new JSONObject(c.relayJson);
        } catch (Throwable ignored) {
        }
        if (relay == null) {
            endWithMessage("Call audio was not set up by the caller.", true);
            return;
        }
        String host = relay.optString("host", null);
        String myId = AuthManager.get().userId();
        int port = relay.optInt(myId != null && myId.equals(c.callerId) ? "caller_port" : "callee_port", 0);
        if (host == null || host.length() == 0 || port <= 0) {
            endWithMessage("The call relay information is incomplete.", true);
            return;
        }
        videoCall = c.isVideo();
        speaker = videoCall;
        muted = false;
        audioConnected = false;
        connectedAt = System.currentTimeMillis();
        state = ST_CONNECTED;
        if (videoCall) showCameraPreview();
        session = new RtpSession(this, host, port, speaker, this);
        if (!session.start()) {
            endWithMessage("Could not start call audio on this device.", true);
            return;
        }
        handler.removeCallbacks(tickRunnable);
        handler.post(tickRunnable);
        render();
    }

    private void showCameraPreview() {
        if (cameraPreview != null) return;
        cameraPreview = new CameraPreview(this);
        cameraPreview.setListener(this);
        previewHost.addView(cameraPreview, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }

    private void toggleMute() {
        muted = !muted;
        if (session != null) session.setMuted(muted);
        render();
    }

    private void toggleSpeaker() {
        speaker = !speaker;
        if (session != null) session.setSpeaker(speaker);
        render();
    }

    private void hangup() {
        if (ST_INCOMING.equals(state)) {
            declineIncoming();
            return;
        }
        if (ST_ENDED.equals(state)) return;
        sendEndCall();
        endWithMessage(ST_RINGING.equals(state) || ST_PREPARING.equals(state) ? "Call cancelled" : "Call ended", true);
    }

    private void sendEndCall() {
        if (endSent || callId == null || "pending".equals(callId)) return;
        endSent = true;
        final String cid = callId;
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    JSONObject a = new JSONObject();
                    a.put("p_call", cid);
                    a.put("p_reason", "hangup");
                    VynkApi.rpcVoid("end_call", a);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void stopSession() {
        if (session != null) {
            try {
                session.stop();
            } catch (Throwable ignored) {
            }
            session = null;
        }
        if (cameraPreview != null) {
            try {
                cameraPreview.release();
            } catch (Throwable ignored) {
            }
            previewHost.removeView(cameraPreview);
            cameraPreview = null;
        }
    }

    private void endWithMessage(String message, boolean notifyServer) {
        if (ST_ENDED.equals(state) || isFinishing()) return;
        endMessage = message == null ? "Call ended" : message;
        state = ST_ENDED;
        polling = false;
        stopVibrating();
        handler.removeCallbacks(pollRunnable);
        handler.removeCallbacks(tickRunnable);
        stopSession();
        if (notifyServer) sendEndCall();
        render();
        handler.postDelayed(new Runnable() {
            public void run() {
                if (!isFinishing()) finish();
            }
        }, 1500);
    }

    // ------------------------------------------------------------------
    // Polling the calls row
    // ------------------------------------------------------------------

    private final Runnable pollRunnable = new Runnable() {
        public void run() {
            if (!polling || callId == null || pollBusy) return;
            pollBusy = true;
            final String cid = callId;
            Task.run(new Task.Work<Call>() {
                public Call run() throws Exception {
                    JSONArray arr = VynkApi.select("calls?id=eq." + cid + "&select=*");
                    if (arr.length() == 0) return null;
                    JSONObject o = arr.getJSONObject(0);
                    Call c = Call.fromJson(o);
                    CallStore.upsert(CallActivity.this, o);
                    return c;
                }
            }, new Task.Done<Call>() {
                public void onSuccess(Call c) {
                    pollBusy = false;
                    if (isFinishing() || !polling) return;
                    if (c != null) handleCallUpdate(c);
                    if (polling) handler.postDelayed(pollRunnable, 1000);
                }

                public void onError(String message) {
                    pollBusy = false;
                    if (polling && !isFinishing()) handler.postDelayed(pollRunnable, 1500);
                }
            });
        }
    };

    private void startPolling() {
        polling = true;
        pollBusy = false;
        handler.removeCallbacks(pollRunnable);
        handler.postDelayed(pollRunnable, 700);
    }

    private void handleCallUpdate(Call c) {
        call = c;
        if (peerId == null) {
            peerId = AuthManager.get().userId() != null && AuthManager.get().userId().equals(c.callerId) ? c.calleeId : c.callerId;
            videoCall = c.isVideo();
            resolvePeerAsync();
        }
        if (ST_RINGING.equals(state) || ST_PREPARING.equals(state)) {
            if ("accepted".equals(c.status)) {
                polling = false;
                connectMedia(c);
            } else if ("declined".equals(c.status)) {
                endWithMessage("Call declined", true);
            } else if ("cancelled".equals(c.status)) {
                endWithMessage("Call cancelled", true);
            } else if ("missed".equals(c.status)) {
                endWithMessage("No answer", true);
            } else if ("ended".equals(c.status)) {
                endWithMessage("Call ended", true);
            }
        } else if (ST_INCOMING.equals(state)) {
            if ("accepted".equals(c.status)) {
                endWithMessage("Call answered on another device", true);
            } else if ("cancelled".equals(c.status) || "missed".equals(c.status)) {
                endWithMessage("Missed call", true);
            } else if ("declined".equals(c.status) || "ended".equals(c.status)) {
                endWithMessage("Missed call", true);
            }
        } else if (ST_CONNECTED.equals(state)) {
            if ("ended".equals(c.status) || "declined".equals(c.status) || "missed".equals(c.status) || "cancelled".equals(c.status)) {
                endWithMessage("Call ended", true);
            }
        }
    }

    private final Runnable tickRunnable = new Runnable() {
        public void run() {
            if (!ST_CONNECTED.equals(state) || isFinishing()) return;
            render();
            handler.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void render() {
        if (tvName == null) return;
        boolean videoActive = videoCall && ST_CONNECTED.equals(state) && cameraPreview != null;
        tvName.setText(peerName == null || peerName.length() == 0 ? "Vynk user" : peerName);
        String name = peerName == null || peerName.length() == 0 ? "Vynk user" : peerName;
        avatar.setAvatar(peerAvatar, name, false, colors);

        String stateText;
        String note = "";
        if (ST_PREPARING.equals(state)) {
            stateText = "Preparing call…";
        } else if (ST_RINGING.equals(state)) {
            stateText = "Calling…";
        } else if (ST_INCOMING.equals(state)) {
            stateText = videoCall ? "Incoming video call" : "Incoming voice call";
        } else if (ST_CONNECTING.equals(state)) {
            stateText = "Connecting…";
        } else if (ST_CONNECTED.equals(state)) {
            stateText = (audioConnected ? "Connected · " : "Connecting audio · ") + TimeUtils.clockDuration((System.currentTimeMillis() - connectedAt) / 1000);
            if (videoCall) note = "Camera preview is local. Live voice is sent through the VYNK relay.";
        } else {
            stateText = endMessage;
        }
        tvState.setText(stateText);
        tvNote.setText(note);
        tvNote.setVisibility(note.length() == 0 ? View.GONE : View.VISIBLE);
        centerCard.setBackgroundDrawable(Ui.roundRect(videoActive ? 0x99071426 : 0x00000000, 20, this));

        boolean connected = ST_CONNECTED.equals(state);
        boolean showIncoming = ST_INCOMING.equals(state);
        incomingRow.setVisibility(showIncoming ? View.VISIBLE : View.GONE);
        controlsRow.setVisibility(showIncoming ? View.GONE : View.VISIBLE);
        ctrlMute.view.setVisibility(connected ? View.VISIBLE : View.GONE);
        ctrlSpeaker.view.setVisibility(connected ? View.VISIBLE : View.GONE);
        ctrlSwitch.view.setVisibility(connected && videoCall && CameraPreview.hasMultipleCameras() ? View.VISIBLE : View.GONE);

        styleCtrl(ctrlDecline, 0xFFE53935, 0xFFFFFFFF, "Decline");
        styleCtrl(ctrlAccept, 0xFF22C55E, 0xFFFFFFFF, "Accept");
        styleCtrl(ctrlEnd, 0xFFE53935, 0xFFFFFFFF, ST_RINGING.equals(state) || ST_PREPARING.equals(state) ? "Cancel" : "End");
        if (muted) styleCtrl(ctrlMute, 0xFFFFFFFF, 0xFF071426, "Unmute");
        else styleCtrl(ctrlMute, 0x33FFFFFF, 0xFFFFFFFF, "Mute");
        if (speaker) styleCtrl(ctrlSpeaker, 0xFFFFFFFF, 0xFF071426, "Speaker on");
        else styleCtrl(ctrlSpeaker, 0x33FFFFFF, 0xFFFFFFFF, "Speaker");
        styleCtrl(ctrlSwitch, 0x33FFFFFF, 0xFFFFFFFF, "Flip camera");
    }

    // ------------------------------------------------------------------
    // RtpSession / Camera callbacks
    // ------------------------------------------------------------------

    @Override
    public void onRemoteAudio() {
        audioConnected = true;
        render();
    }

    @Override
    public void onError(String message) {
        if (isFinishing()) return;
        if (ST_ENDED.equals(state)) return;
        tvNote.setText(message);
        tvNote.setVisibility(View.VISIBLE);
    }

    @Override
    public void onCameraError(String message) {
        if (isFinishing()) return;
        tvNote.setText(message);
        tvNote.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------
    // Vibration + lifecycle
    // ------------------------------------------------------------------

    private void startVibrating() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) {
                v.vibrate(new long[]{0, 900, 700}, 0);
                vibrating = true;
            }
        } catch (Throwable ignored) {
        }
    }

    private void stopVibrating() {
        if (!vibrating) return;
        vibrating = false;
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.cancel();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
    }

    @Override
    public void onBackPressed() {
        if (ST_ENDED.equals(state)) {
            finish();
            return;
        }
        hangup();
    }

    @Override
    protected void onDestroy() {
        polling = false;
        handler.removeCallbacksAndMessages(null);
        stopVibrating();
        stopSession();
        if (callId != null && callId.equals(activeCallId)) activeCallId = null;
        if ("pending".equals(activeCallId)) activeCallId = null;
        super.onDestroy();
    }
}
