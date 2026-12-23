package com.vynk.app.calling;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.Random;

/**
 * Real-time voice engine: 8 kHz mono PCMU (G.711) RTP packets, 20 ms frames, over UDP.
 * Packets travel through the VYNK UDP relay (gateway) or directly when reachable.
 */
public class RtpSession {
    public interface Listener {
        void onRemoteAudio();

        void onError(String message);
    }

    private static final int SAMPLE_RATE = 8000;
    private static final int FRAME_SAMPLES = 160;
    private static final int PCM_FRAME_BYTES = FRAME_SAMPLES * 2;
    private static final int ULAW_BYTES = FRAME_SAMPLES;

    private final Context app;
    private final String host;
    private final int remotePort;
    private final Listener listener;
    private volatile boolean running;
    private volatile boolean muted;
    private boolean speakerOn;

    private DatagramSocket socket;
    private AudioRecord record;
    private AudioTrack track;
    private AudioManager audioManager;
    private Thread sendThread;
    private Thread recvThread;
    private InetAddress remoteAddress;
    private int seq;
    private int timestamp;
    private final int ssrc = new Random().nextInt() & 0x7FFFFFFF;
    private boolean trackReady;
    private boolean remoteNotified;
    private volatile boolean hasRecord;

    public RtpSession(Context context, String host, int remotePort, boolean speakerOn, Listener listener) {
        this.app = context.getApplicationContext();
        this.host = host;
        this.remotePort = remotePort;
        this.speakerOn = speakerOn;
        this.listener = listener;
        this.seq = new Random().nextInt() & 0xFFFF;
        this.timestamp = new Random().nextInt() & 0x7FFFFFFF;
    }

    public boolean start() {
        try {
            remoteAddress = InetAddress.getByName(host);
        } catch (Throwable t) {
            notifyError("Could not find the call relay address.");
            return false;
        }
        try {
            socket = new DatagramSocket();
            socket.setSoTimeout(1500);
        } catch (Throwable t) {
            notifyError("Could not open a network port for the call.");
            return false;
        }
        try {
            audioManager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (audioManager != null) {
                try {
                    if (Build.VERSION.SDK_INT >= 11) audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    else audioManager.setMode(AudioManager.MODE_IN_CALL);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        setSpeakerphone(speakerOn);

        // AudioRecord: microphone capture
        try {
            int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_CONFIGURATION_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (minBuf < PCM_FRAME_BYTES * 4) minBuf = PCM_FRAME_BYTES * 4;
            record = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_CONFIGURATION_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, minBuf);
            hasRecord = record.getState() == AudioRecord.STATE_INITIALIZED;
        } catch (Throwable t) {
            hasRecord = false;
        }
        if (!hasRecord && record != null) {
            try {
                record.release();
            } catch (Throwable ignored) {
            }
            record = null;
        }

        // AudioTrack: playback
        try {
            int minTrack = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_CONFIGURATION_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int trackBuf = Math.max(minTrack, PCM_FRAME_BYTES * 8);
            track = new AudioTrack(AudioManager.STREAM_VOICE_CALL, SAMPLE_RATE, AudioFormat.CHANNEL_CONFIGURATION_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, trackBuf, AudioTrack.MODE_STREAM);
            trackReady = track.getState() == AudioTrack.STATE_INITIALIZED;
            if (trackReady) track.play();
        } catch (Throwable t) {
            trackReady = false;
        }
        if (!trackReady && track != null) {
            try {
                track.release();
            } catch (Throwable ignored) {
            }
            track = null;
        }
        if (!hasRecord && !trackReady) {
            notifyError("Audio hardware is not available on this device.");
            cleanup();
            return false;
        }
        if (!hasRecord) {
            // Keep receiving audio even if the microphone is busy or missing.
            notifyError("Microphone is not available. You can hear the other person, but they cannot hear you.");
        }
        running = true;
        recvThread = new Thread(new Runnable() {
            public void run() {
                receiveLoop();
            }
        }, "vynk-rtp-rx");
        recvThread.start();
        if (hasRecord) {
            sendThread = new Thread(new Runnable() {
                public void run() {
                    sendLoop();
                }
            }, "vynk-rtp-tx");
            sendThread.start();
        }
        return true;
    }

    private void sendLoop() {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Throwable ignored) {
        }
        byte[] pcm = new byte[PCM_FRAME_BYTES];
        byte[] frame = new byte[12 + ULAW_BYTES];
        byte[] silence = new byte[ULAW_BYTES];
        Arrays.fill(silence, (byte) 0xFF);
        DatagramPacket packet = new DatagramPacket(frame, frame.length, remoteAddress, remotePort);
        try {
            record.startRecording();
        } catch (Throwable t) {
            notifyError("Could not start the microphone.");
            return;
        }
        int filled = 0;
        // Pace to one 20 ms frame per packet even if the audio HAL returns data too fast
        // (emulators) or without blocking.
        long nextFrameAt = android.os.SystemClock.elapsedRealtime();
        while (running) {
            int n;
            try {
                n = record.read(pcm, filled, PCM_FRAME_BYTES - filled);
            } catch (Throwable t) {
                break;
            }
            if (n < 0) break;
            filled += n;
            if (filled < PCM_FRAME_BYTES) continue;
            filled = 0;
            if (muted) {
                System.arraycopy(silence, 0, frame, 12, ULAW_BYTES);
            } else {
                PcmuCodec.encodeFrame(pcm, frame, 12);
            }
            frame[0] = (byte) 0x80; // V=2, P=0, X=0, CC=0
            frame[1] = (byte) 0x00; // M=0, PT=0 (PCMU)
            frame[2] = (byte) ((seq >> 8) & 0xFF);
            frame[3] = (byte) (seq & 0xFF);
            frame[4] = (byte) ((timestamp >> 24) & 0xFF);
            frame[5] = (byte) ((timestamp >> 16) & 0xFF);
            frame[6] = (byte) ((timestamp >> 8) & 0xFF);
            frame[7] = (byte) (timestamp & 0xFF);
            frame[8] = (byte) ((ssrc >> 24) & 0xFF);
            frame[9] = (byte) ((ssrc >> 16) & 0xFF);
            frame[10] = (byte) ((ssrc >> 8) & 0xFF);
            frame[11] = (byte) (ssrc & 0xFF);
            seq = (seq + 1) & 0xFFFF;
            timestamp += FRAME_SAMPLES;
            try {
                socket.send(packet);
            } catch (Throwable t) {
                if (!running) break;
            }
            nextFrameAt += 20;
            long now = android.os.SystemClock.elapsedRealtime();
            long wait = nextFrameAt - now;
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ie) {
                    break;
                }
            } else if (wait < -500) {
                nextFrameAt = now;
            }
        }
    }

    private void receiveLoop() {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Throwable ignored) {
        }
        byte[] buf = new byte[1500];
        byte[] pcmOut = new byte[PCM_FRAME_BYTES];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        while (running) {
            int len;
            try {
                packet.setLength(buf.length);
                socket.receive(packet);
                len = packet.getLength();
            } catch (SocketTimeoutException ste) {
                continue;
            } catch (Throwable t) {
                if (running) continue;
                break;
            }
            if (len < 13) continue;
            int b0 = buf[0] & 0xFF;
            if ((b0 >> 6) != 2) continue; // not RTP version 2
            int cc = b0 & 0x0F;
            int headerLen = 12 + cc * 4;
            if ((b0 & 0x10) != 0) {
                if (headerLen + 4 > len) continue;
                int extWords = ((buf[headerLen + 2] & 0xFF) << 8) | (buf[headerLen + 3] & 0xFF);
                headerLen += 4 + extWords * 4;
            }
            if ((b0 & 0x20) != 0) {
                // padding: last byte holds padding length
                if (headerLen >= len) continue;
                int pad = buf[len - 1] & 0xFF;
                len -= pad;
            }
            if (headerLen >= len) continue;
            int pt = buf[1] & 0x7F;
            if (pt != 0) continue; // PCMU only
            int payload = len - headerLen;
            int pcmLen = PcmuCodec.decodeFrame(buf, headerLen, payload, pcmOut);
            if (trackReady && pcmLen > 0) {
                try {
                    track.write(pcmOut, 0, pcmLen);
                } catch (Throwable ignored) {
                }
            }
            if (!remoteNotified) {
                remoteNotified = true;
                if (listener != null) {
                    try {
                        listener.onRemoteAudio();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private void setSpeakerphone(boolean on) {
        try {
            if (audioManager != null) audioManager.setSpeakerphoneOn(on);
        } catch (Throwable ignored) {
        }
    }

    public void setSpeaker(boolean on) {
        speakerOn = on;
        setSpeakerphone(on);
    }

    public void setMuted(boolean m) {
        muted = m;
    }

    public boolean isMuted() {
        return muted;
    }

    public boolean isSpeaker() {
        return speakerOn;
    }

    public void stop() {
        running = false;
        if (socket != null) {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
        if (sendThread != null) {
            try {
                sendThread.join(700);
            } catch (Throwable ignored) {
            }
            sendThread = null;
        }
        if (recvThread != null) {
            try {
                recvThread.join(700);
            } catch (Throwable ignored) {
            }
            recvThread = null;
        }
        cleanup();
    }

    private void cleanup() {
        if (record != null) {
            try {
                record.stop();
            } catch (Throwable ignored) {
            }
            try {
                record.release();
            } catch (Throwable ignored) {
            }
            record = null;
        }
        if (track != null) {
            try {
                if (trackReady) track.stop();
            } catch (Throwable ignored) {
            }
            try {
                track.release();
            } catch (Throwable ignored) {
            }
            track = null;
        }
        trackReady = false;
        hasRecord = false;
        if (audioManager != null) {
            try {
                audioManager.setSpeakerphoneOn(false);
            } catch (Throwable ignored) {
            }
            try {
                audioManager.setMode(AudioManager.MODE_NORMAL);
            } catch (Throwable ignored) {
            }
        }
        if (socket != null) {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
            socket = null;
        }
    }

    private void notifyError(final String message) {
        if (listener == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            public void run() {
                try {
                    listener.onError(message);
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
