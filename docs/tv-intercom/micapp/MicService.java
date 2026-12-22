package com.jsm.callprotomic;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.IBinder;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Room-mic endpoint service (Track A, v0.12-mic).
 *
 * Keeps a TCP connection to the TV app's mic channel (port 8901),
 * authenticated with the same permanent pairing key as the phone app.
 * While idle it reads text lines; on "STREAM_ON" it captures this
 * device's own microphone (VOICE_COMMUNICATION, 16000 Hz mono PCM16)
 * and streams raw PCM to the TV; on "STREAM_OFF" it stops capture and
 * goes back to line-reading. The TV only sends STREAM_ON during a
 * call's listen windows, so this mic is never live while Mo is
 * speaking on the TV speakers.
 *
 * Auto-reconnect with backoff (1s -> 15s cap). On auth rejection the
 * service un-pairs (clears the saved key) and stops, so the UI shows
 * the pairing fields once more — same pattern as the phone app.
 */
public class MicService extends Service {
    static final String TAG = "CallProtoMic";
    static final int MIC_PORT = 8901;
    static final int RATE = 16000;
    static final String PREFS = "callprotomic";
    static final String PREF_IP = "tv_ip";
    static final String PREF_KEY = "pair_key";

    // UI-visible state (polled by MainActivity).
    static volatile String state = "disconnected"; // disconnected | idle | streaming
    static volatile int lastPeak = 0;
    static volatile boolean authFailed = false;

    private volatile boolean running = false;
    private volatile Socket socket = null;
    private volatile OutputStream sockOut = null;
    private volatile boolean streaming = false;
    private Thread connThread = null;
    private Thread capThread = null;

    @Override public IBinder onBind(Intent intent) { return null; }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(
                "callprotomic", "RoomMic", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "callprotomic")
                .setContentTitle("مايك الأوضة")
                .setContentText("متصل بالتلفزيون")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();
        startForeground(11, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        Log.i(TAG, "foreground service started (microphone type)");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!running) {
            running = true;
            connThread = new Thread(this::connectionLoop, "roommic-conn");
            connThread.start();
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        stopCapture();
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        state = "disconnected";
        Log.i(TAG, "service destroyed");
        super.onDestroy();
    }

    private void connectionLoop() {
        long backoff = 1000;
        while (running) {
            String ip = prefs().getString(PREF_IP, "");
            String key = prefs().getString(PREF_KEY, "");
            if (ip == null || ip.isEmpty() || key == null || key.isEmpty()) {
                state = "disconnected";
                try { Thread.sleep(1000); } catch (Exception ignored) {}
                continue;
            }
            try {
                Log.i(TAG, "connecting to " + ip + ":" + MIC_PORT);
                Socket s = new Socket(ip, MIC_PORT);
                socket = s;
                OutputStream out = s.getOutputStream();
                sockOut = out;
                out.write(("KEY " + key + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                BufferedReader r = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                String resp = r.readLine();
                if (!"OK".equals(resp)) {
                    Log.i(TAG, "auth rejected by TV: " + resp + " — un-pairing");
                    authFailed = true;
                    prefs().edit().remove(PREF_KEY).apply();
                    state = "disconnected";
                    try { s.close(); } catch (Exception ignored) {}
                    running = false; // stop: a human must re-pair
                    break;
                }
                backoff = 1000;
                state = "idle";
                Log.i(TAG, "connected + authenticated; waiting for STREAM_ON");
                String line;
                while (running && (line = r.readLine()) != null) {
                    line = line.trim();
                    Log.i(TAG, "tv -> " + line);
                    if ("STREAM_ON".equals(line)) {
                        startCapture();
                    } else if ("STREAM_OFF".equals(line)) {
                        stopCapture();
                    }
                }
                Log.i(TAG, "connection closed by TV / EOF");
            } catch (Exception e) {
                Log.e(TAG, "connection: " + e);
            }
            stopCapture();
            state = "disconnected";
            sockOut = null;
            try { if (socket != null) socket.close(); } catch (Exception ignored) {}
            socket = null;
            if (!running) break;
            try { Thread.sleep(backoff); } catch (Exception ignored) {}
            backoff = Math.min(backoff * 2, 15000);
        }
    }

    private synchronized void startCapture() {
        if (streaming) return; // STREAM_ON while already streaming: no-op
        streaming = true;
        state = "streaming";
        capThread = new Thread(this::captureLoop, "roommic-capture");
        capThread.start();
        Log.i(TAG, "STREAM_ON -> capture started");
    }

    private synchronized void stopCapture() {
        if (!streaming) return;
        streaming = false;
        if ("streaming".equals(state)) state = (socket != null && !socket.isClosed()) ? "idle" : "disconnected";
        Log.i(TAG, "STREAM_OFF -> capture stopping");
        // captureLoop notices streaming==false and releases the recorder.
    }

    private void captureLoop() {
        AudioRecord ar = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min, 6400));
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord NOT_INITIALIZED state=" + ar.getState());
                return;
            }
            ar.startRecording();
            byte[] buf = new byte[3200]; // 100 ms
            while (streaming && running) {
                int n = ar.read(buf, 0, buf.length);
                if (n <= 0) continue;
                int peak = 0;
                for (int i = 0; i + 1 < n; i += 2) {
                    int v = (short) ((buf[i] & 0xff) | (buf[i + 1] << 8));
                    int a = Math.abs(v);
                    if (a > peak) peak = a;
                }
                lastPeak = peak;
                OutputStream o = sockOut;
                if (o == null) break; // socket died mid-stream
                try {
                    o.write(buf, 0, n);
                    o.flush();
                } catch (Exception e) {
                    Log.e(TAG, "stream write failed (socket death): " + e);
                    break;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "capture: " + e);
        } finally {
            if (ar != null) {
                try { ar.stop(); } catch (Exception ignored) {}
                try { ar.release(); } catch (Exception ignored) {}
            }
            lastPeak = 0;
            Log.i(TAG, "capture loop ended");
        }
    }
}
