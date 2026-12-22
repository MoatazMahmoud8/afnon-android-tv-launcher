package com.jsm.callproto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * v0.12-mic (Track A, 23 Dec 2026): room-mic endpoint channel on TCP
 * 8901 (same pairing key). A spare Android device at the TV streams
 * its own mic; while it is live (roomLive) its bytes replace the TV
 * recorder's bytes toward the phone. Streaming follows the listen
 * state exactly (STREAM_ON iff inCall && micOn). Everything else —
 * LEAKGUARD, gate recovery, test lock, BT lifecycle, volume cap 7 —
 * is untouched from v0.11-c2.2.
 *
 * v0.9: two changes on top of v0.8.
 *
 * (1) SYSTEM-LEVEL output switching (SYSROUTE). Mo's live v0.8 test
 * proved per-track routing alone does NOT reproduce the 15:50
 * condition: the track verifiably sat on the BT sink in listen
 * windows, yet GATE_OPEN stayed 0 and MIC peak=1 in every listen
 * sample — at 15:50 the A2DP device was the SYSTEM output and the
 * HAL muted the speaker device itself (audio_hw_tcl: SPK volume==0,
 * mute:1). So OUT_BT/OUT_SPK now ALSO switch the system
 * communication route: LISTEN = MODE_IN_COMMUNICATION +
 * setCommunicationDevice(BT sink); TALK = setCommunicationDevice
 * (built-in speaker). Call end clears the comm device and restores
 * MODE_NORMAL + the saved volume, exactly the pre-call state.
 * Three LISTEN variants are selectable at runtime with the control
 * command SYSV1|SYSV2|SYSV3 so each lever can be measured against
 * the HAL without a rebuild:
 *   V1: comm mode + setCommunicationDevice(BT)
 *   V2 (DEFAULT — measured winner): comm mode only
 *       (clearCommunicationDevice); TALK = NORMAL. On this TV the
 *       system's own comm routing picks the active A2DP device and
 *       the HAL mutes the speaker (see SPEC v0.9 measurements).
 *   V3: V1 + the call track is fully RELEASED in LISTEN (no media
 *       stream exists anywhere) and recreated on return to TALK
 * Every switch logs: SYSROUTE state=listen|talk|off variant=<n>
 * device=<framework comm-device readback> mode=<n> spkMuted=unknown
 * (the HAL mute itself is judged from the audio_hw_tcl log lines).
 *
 * (2) ONE permanent pairing key, generated once and stored in the
 * app's SharedPreferences (survives relaunches and install -r). The
 * phone saves it after its first successful connect and never asks
 * again — Mo's firm one-button UX.
 *
 * v0.8 base: Mo's A2DP-sink design on the v0.7 phone-orchestrated
 * executor. The phone conducts over the control channel (port 8900):
 *   SPK_ON / SPK_OFF  — create+play / fully release the speaker track
 *   MIC_ON / MIC_OFF  — create+forward / fully release the mic stream
 *   OUT_SPK / OUT_BT  — route the call track to the TV speakers / to
 *                       the Bluetooth A2DP sink (Sahar's kitchen
 *                       Display, 1C:F2:9A:38:77:74)
 *   SYSV1 / SYSV2 / SYSV3 — select the SYSROUTE listen variant
 * and status replies: "STATE spk=.. mic=.. gate=.. out=.. routed=.."
 * plus a pushed "GATE_OPEN latency=<ms>" the first time the mic
 * delivers real audio after a MIC_ON. Control commands execute ONLY
 * while an authenticated audio call (port 8899, pairing key) is active.
 *
 * The v0.8 map (Mo's design, firm): Mo talks -> output on the TV
 * SPEAKERS + MIC_OFF. Mo silent/listening -> output routed to the
 * Bluetooth sink + MIC_ON, manufacturing the 15:50 condition (speaker
 * device out of the output path, gate opened 3/3). Mo's voice must
 * NEVER play on the Bluetooth device: OUT_BT flushes the pending
 * speech queue and the track buffer BEFORE re-routing, and the drain
 * thread drops (never writes) call audio while the target is BT.
 *
 * Routing mechanism: AudioTrack.setPreferredDevice(). Measured on
 * this TV: re-routing a live track speaker->BT takes effect (<1 s);
 * BT->speaker does NOT take effect while the A2DP device is the
 * system's active device (route stuck on BT for a full 10 s), while
 * a FRESH track created with the speaker preference lands on the
 * speaker reliably. So OUT_BT re-routes the live track, and OUT_SPK
 * RECREATES the track. The track's actual routed device
 * (getRoutedDevice()) is logged at every switch and once per second,
 * and the drain thread writes audio only when the track is
 * verifiably routed to the built-in speaker — so the log itself
 * proves where every frame went.
 *
 * The service still owns the call volume: saved at call start, raised
 * to CALL_VOLUME, restored at call end.
 *
 * v0.10 — two fixes from Mo's v0.9 LIVE test failure (18:11 call,
 * switch-test7.log), plus Mo's standing order (22 Dec 18:14): the
 * testing team verifies BEFORE Mo ever receives a build.
 *
 * (A) LEAK-PROOF TALK. In v0.9 the drainer trusted the track's
 * self-reported routed device; in Mo's call the SYSROUTE talk
 * readback still showed the BT sink as the communication device and
 * his voice physically played on the kitchen display (PLAY windows
 * with speech peaks up to 21634 attributed out=bt). v0.10 judges the
 * EFFECTIVE output from SYSTEM state only: a speech chunk is written
 * ONLY when sysState==talk AND AudioManager mode==MODE_NORMAL AND
 * the communication-device readback is null/built-in-speaker AND
 * the track's routed device is the built-in speaker. Speech is
 * NEVER written in MODE_IN_COMMUNICATION. Chunks that arrive before
 * talk is confirmed at system level are held in the bounded queue
 * or dropped; every guard drop is counted and logged per switch as
 * "LEAKGUARD seg=<from>-><to> drops=N speechDrops=M". If the comm
 * readback stays on BT 800 ms into a talk window, the speaker is
 * pinned explicitly with setCommunicationDevice(speaker). Every
 * PLAY line carries eff=<spk|bt|unknown> + mode + comm readback so
 * the log itself proves where written audio was allowed to go.
 *
 * (B) GATE RELIABILITY. v0.9's self-checks (short, clean calls)
 * opened the gate reliably, but Mo's long rapid-flipping call got
 * GATE OPEN once in ~3 min. v0.10 tracks every listen window: if
 * GATE OPEN has not fired within 1500 ms of MIC_ON, a recovery
 * cycle runs (mode NORMAL -> re-enter COMM); if still closed at
 * 3200 ms, a BT disconnect/reconnect cycle runs. Every step logs
 * GATE_MISS / RECOVERY, and every window closes with
 * "GATE_WINDOW n=N result=open|miss latency=L recoveries=R" so a
 * success rate is computable from the log. GATE OPEN detection
 * gains a variance discriminator for quiet rooms: the HAL's closed
 * signature is a constant digital silence (per-second MIC lines of
 * exactly peak=1 rms=0 across all of v0.9's logs); a chunk whose
 * sample range (max-min) >= 5 is live mic noise, i.e. the gate is
 * open even with nobody speaking.
 *
 * (C) TEST LOCK (Mo, 22 Dec 18:24, standing test-procedure rule):
 * every test run locks the TV first — LockActivity in front for the
 * whole session (between calls included), keys swallowed, neutral
 * screen — released by the LOCK_OFF control command at run end or
 * a 15-minute hard failsafe. See LockActivity.
 */
public class CallService extends Service {
    static final String TAG = "CallProto";
    static final int PORT = 8899;
    static final int CTRL_PORT = 8900;
    static final int MIC_PORT = 8901; // v0.12-mic: room-mic endpoint channel
    static final int RATE = 16000;
    static final int CALL_VOLUME = 7; // HARD CAP 7 (Mo, 22 Dec 22:58) - was 10, originally 40. NEVER raise above 7.
    static final int SPEECH_PEAK = 800;
    static final String BT_ADDR = "1C:F2:9A:38:77:74"; // Sahar's kitchen Display
    static final String PREFS = "callproto";
    static final String PREF_KEY = "pair_key";

    static volatile boolean inCall = false;
    static volatile int lastMicPeak = 0;
    static volatile String key = "";

    private volatile boolean running = false;
    private ServerSocket serverSocket;
    private ServerSocket ctrlSocket;
    private ServerSocket micSocket;
    private AudioManager am;

    // ---- ROOM-MIC ENDPOINT state (v0.12-mic, Track A) ---------------------
    // A spare Android device at the TV (package com.jsm.callprotomic)
    // connects on MIC_PORT with the same pairing key and streams its
    // own mic to us — the TV's built-in mic gives apps digital zero in
    // every posture (CONTENT-TEST.md), so the TV->phone leg needs this
    // real mic. While roomLive, endpoint bytes REPLACE the TV
    // recorder's bytes on callOut (recLoop keeps running/logging for
    // gate observability but does not forward). Streaming is gated on
    // the conductor's listen state (inCall && micOn): STREAM_ON is
    // sent exactly then, STREAM_OFF on MIC_OFF / call end — so room
    // audio can only ever flow in listen windows and Mo's own speaker
    // playback (talk windows, MIC_OFF) is never picked up / echoed.
    private volatile Socket micEpSocket = null;
    private volatile OutputStream micEpOut = null;
    private volatile boolean micEpConnected = false;
    private volatile boolean roomLive = false;
    private final Object micLock = new Object();

    // ---- executor state -------------------------------------------------
    private final java.util.ArrayDeque<byte[]> playQueue = new java.util.ArrayDeque<>();
    private volatile AudioTrack track = null;
    private volatile boolean spkOn = false;
    private volatile boolean micOn = false;
    private volatile boolean gateOpen = false;
    private volatile long micOnAt = 0;
    private volatile String outTarget = "spk"; // "spk" | "bt"
    private AudioRecord recorder = null;
    private Thread recThread = null;
    private volatile boolean recRun = false;
    private volatile OutputStream callOut = null;
    private volatile OutputStream ctrlOut = null;
    private final Object ctrlLock = new Object();

    // ---- SYSROUTE state (v0.9) -------------------------------------------
    private volatile String sysState = "off"; // off | listen | talk
    // DEFAULT = V2, the measured winner (22 Dec, switch-test7.log):
    // MODE_IN_COMMUNICATION alone made the HAL mute the speaker
    // device (OUT_SPEAKER mute:1, A2DP mute:0 at 18:00:34.596) and
    // the gate opened 911 ms after MIC_ON. V1/V3 (setCommunication-
    // Device(BT)) throw IllegalArgumentException "invalid device
    // type 8" on this TV and never muted the speaker.
    private volatile int sysVariant = 2;      // LISTEN lever: 1|2|3

    // ---- LEAKGUARD state (v0.10, fix A) -----------------------------------
    // Chunks the guard refused to write (output not confirmed as the
    // built-in speaker at system level), counted per state segment
    // and logged at every switch. guardSpeechDrops counts the subset
    // carrying real speech energy — the chunks that would have leaked.
    private volatile int guardDrops = 0;
    private volatile int guardSpeechDrops = 0;
    private volatile long talkSince = 0;      // when the current talk window began
    private volatile boolean talkPinned = false; // speaker comm-pin already tried
    private volatile int playPeakShared = 0;  // drainer PLAY accumulator (shared for flush)
    private volatile boolean playReset = false; // drainer: log+reset PLAY window now

    // ---- GATE RECOVERY state (v0.10, fix B) --------------------------------
    private volatile int gateWin = 0;         // listen-window index (per MIC_ON)
    private volatile int gateStage = 0;       // recoveries run in current window
    private volatile long gateOpenAtMs = 0;   // when the gate opened in this window
    static final long GATE_MISS1_MS = 1500;   // -> mode-cycle recovery
    static final long GATE_MISS2_MS = 3200;   // -> BT-cycle recovery

    // ---- TEST LOCK state (v0.10, Mo 22 Dec 18:24) ---------------------------
    // Standing test-procedure rule: during a test run the TV is
    // locked (LockActivity in front, keys swallowed) from before the
    // first test call until after the last one. Engaged by the lock
    // activity; released by the LOCK_OFF control command (honoured
    // even outside a call — releasing a lock is the fail-safe
    // direction) or by this 15-minute hard failsafe, whichever first.
    static volatile boolean lockEngaged = false;
    static volatile long lockEngagedAt = 0;
    static final long LOCK_FAILSAFE_MS = 15 * 60 * 1000L;

    public static void engageLock() {
        if (lockEngaged) return;
        lockEngaged = true;
        lockEngagedAt = System.currentTimeMillis();
        Log.i(TAG, "LOCK ENGAGED");
        new Thread(() -> {
            while (lockEngaged) {
                if (System.currentTimeMillis() - lockEngagedAt > LOCK_FAILSAFE_MS) {
                    releaseLock("failsafe_15min");
                    break;
                }
                try { Thread.sleep(1000); } catch (Exception ignored) {}
            }
        }, "callproto-lockfailsafe").start();
    }

    public static void releaseLock(String reason) {
        if (!lockEngaged) return;
        lockEngaged = false;
        Log.i(TAG, "LOCK RELEASED reason=" + reason);
    }

    // ---- CALL LOCK state (v0.9, Mo 22 Dec 17:51) --------------------------
    // While a call is active it ends ONLY from the phone (END / socket
    // close). If the phone vanishes silently, a watchdog ends the call
    // after ~20 s without data so the mic never stays open on a dead
    // line: CALL END reason=phone_lost.
    private volatile Socket callSocket = null;
    private volatile long lastDataAt = 0;
    private volatile String endReason = "phone_end";
    static final long LOST_MS = 20000;

    // ---- BT SINK LIFECYCLE (v0.9, Mo 22 Dec 18:00) -------------------------
    // The kitchen display must NOT stay the TV's output after a call:
    // at CALL END the A2DP connection to the sink is dropped (bonding
    // kept); at CALL START it is re-connected automatically if needed.
    // No manual steps for Mo, ever. Connect/disconnect are hidden
    // BluetoothA2dp APIs — reflection, results logged plainly.
    private volatile BluetoothA2dp a2dpProxy = null;
    private final BluetoothProfile.ServiceListener a2dpListener =
            new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    a2dpProxy = (BluetoothA2dp) proxy;
                    Log.i(TAG, "BT_LIFECYCLE: A2DP profile proxy connected");
                }
                @Override public void onServiceDisconnected(int profile) {
                    a2dpProxy = null;
                }
            };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        // Permanent pairing key (v0.9): load the stored key so a
        // system-restarted service (START_STICKY, null intent) still
        // authenticates with the same key MainActivity displays.
        if (key == null || key.isEmpty()) {
            try {
                SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
                String k = sp.getString(PREF_KEY, "");
                if (k != null && !k.isEmpty()) key = k;
            } catch (Exception ignored) {}
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(
                "callproto", "CallProto", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "callproto")
                .setContentTitle("CallProto")
                .setContentText("في انتظار الاتصال")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();
        startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        Log.i(TAG, "foreground service started (microphone type)");
        // BT sink lifecycle: grab the A2DP profile proxy once.
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            if (ad != null) {
                ad.getProfileProxy(this, a2dpListener, BluetoothProfile.A2DP);
            } else {
                Log.i(TAG, "BT_LIFECYCLE: no Bluetooth adapter");
            }
        } catch (Exception e) {
            Log.e(TAG, "BT_LIFECYCLE getProfileProxy: " + e);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra("key")) key = intent.getStringExtra("key");
        if (!running) {
            running = true;
            new Thread(this::serveLoop, "callproto-server").start();
            new Thread(this::ctrlLoop, "callproto-ctrl-server").start();
            new Thread(this::micLoop, "callproto-mic-server").start();
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        // Safety: never leave the TV in a call audio state.
        if (!"off".equals(sysState)) {
            try { applySysRoute("off"); } catch (Exception ignored) {}
        }
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            if (ad != null && a2dpProxy != null) {
                ad.closeProfileProxy(BluetoothProfile.A2DP, a2dpProxy);
            }
        } catch (Exception ignored) {}
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        try { if (ctrlSocket != null) ctrlSocket.close(); } catch (Exception ignored) {}
        try { if (micSocket != null) micSocket.close(); } catch (Exception ignored) {}
        try { if (micEpSocket != null) micEpSocket.close(); } catch (Exception ignored) {}
        Log.i(TAG, "foreground service destroyed");
        super.onDestroy();
    }

    // ---- audio channel (8899) -------------------------------------------
    private void serveLoop() {
        while (running) {
            try (ServerSocket ss = new ServerSocket(PORT)) {
                serverSocket = ss;
                Log.i(TAG, "listening on " + PORT);
                Socket s = ss.accept();
                Log.i(TAG, "connection from " + s.getInetAddress());
                handle(s);
            } catch (Exception e) {
                if (running) Log.e(TAG, "serve: " + e);
            }
        }
    }

    private void handle(Socket s) {
        try {
            String line = readKeyLine(s.getInputStream());
            if (line == null || !line.equals("KEY " + key)) {
                Log.i(TAG, "bad key: " + line);
                s.close();
                return;
            }
            OutputStream out = s.getOutputStream();
            out.write("OK\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            duplex(s, out);
            s.close();
        } catch (Exception e) {
            Log.e(TAG, "handle: " + e);
        }
    }

    private static String readKeyLine(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            sb.append((char) b);
            if (sb.length() > 64) break;
        }
        return sb.toString().trim();
    }

    private void duplex(Socket s, OutputStream out) throws Exception {
        inCall = true;
        callSocket = s;
        endReason = "phone_end";
        lastDataAt = System.currentTimeMillis();
        outTarget = "spk";
        int savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, CALL_VOLUME, 0);
        Log.i(TAG, "call start (v0.12-mic leakguard+gaterecovery+roommic): volume " + savedVolume + " -> " + CALL_VOLUME);
        // Layer attribution (23:20): enumerate app-visible input devices per call.
        try {
            StringBuilder sb = new StringBuilder("INPUTS");
            for (android.media.AudioDeviceInfo d
                    : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                sb.append(" [id=").append(d.getId()).append(" type=").append(d.getType())
                  .append(" name=").append(d.getProductName())
                  .append(" addr=").append(d.getAddress()).append("]");
            }
            Log.i(TAG, sb.toString());
        } catch (Exception ignored) {}
        synchronized (playQueue) { playQueue.clear(); }
        callOut = out;
        // BT sink lifecycle: auto-connect the kitchen display if it
        // is not connected (Mo never does this by hand).
        new Thread(this::ensureSinkConnected, "callproto-btconnect").start();
        Thread net = new Thread(() -> {
            try {
                InputStream in = s.getInputStream();
                byte[] buf = new byte[3200];
                int n;
                while (inCall && (n = in.read(buf)) > 0) {
                    lastDataAt = System.currentTimeMillis();
                    byte[] chunk = new byte[n];
                    System.arraycopy(buf, 0, chunk, 0, n);
                    synchronized (playQueue) {
                        playQueue.add(chunk);
                        // Hold at most ~2 s of unplayed audio. Overflow
                        // drops are guard drops too (v0.10): count them.
                        while (playQueue.size() > 20) { playQueue.poll(); guardDrops++; }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "net: " + e);
            }
            inCall = false;
        }, "callproto-net");
        net.start();
        // Drainer (v0.10 LEAKGUARD): a chunk is written ONLY when the
        // EFFECTIVE output is the built-in speaker judged from SYSTEM
        // state — sysState==talk AND mode==MODE_NORMAL AND comm-device
        // readback null/speaker AND track routed device == speaker.
        // The track's self-report alone is never trusted (v0.9 leak),
        // and nothing is ever written in MODE_IN_COMMUNICATION. Any
        // other chunk is held by the bounded queue or dropped and
        // counted (LEAKGUARD). PLAY windows are flushed at every state
        // switch so a window never straddles two output states.
        Thread drain = new Thread(() -> {
            long winStart = System.currentTimeMillis();
            while (inCall) {
                if (playReset) {
                    logPlay(playPeakShared);
                    playPeakShared = 0;
                    winStart = System.currentTimeMillis();
                    playReset = false;
                    continue;
                }
                AudioTrack t = track;
                byte[] chunk = null;
                synchronized (playQueue) { chunk = playQueue.poll(); }
                if (chunk != null) {
                    if (t != null && spkOn && effectiveSpeaker()) {
                        int cp = 0;
                        for (int i = 0; i + 1 < chunk.length; i += 2) {
                            int v = (short) ((chunk[i] & 0xff) | (chunk[i + 1] << 8));
                            int a = Math.abs(v);
                            if (a > cp) cp = a;
                        }
                        if (cp > playPeakShared) {
                            playPeakShared = cp;
                            if (cp > 0) {
                                // Judge state at THIS write — the
                                // truthful annotation for the window.
                                playAnnEff = effName();
                                playAnnMode = am.getMode();
                                playAnnComm = commName();
                            }
                        }
                        try { t.write(chunk, 0, chunk.length); } catch (Exception ignored) {}
                    } else {
                        guardDrops++;
                        if (chunkPeakOf(chunk) > SPEECH_PEAK) guardSpeechDrops++;
                    }
                } else {
                    try { Thread.sleep(30); } catch (Exception ignored) {}
                }
                // Talk-confirm fallback: if the comm readback is still
                // parked on the BT sink 800 ms into a talk window, pin
                // the speaker as communication device explicitly.
                if ("talk".equals(sysState) && !talkPinned
                        && System.currentTimeMillis() - talkSince > 800 && commIsBt()) {
                    talkPinned = true;
                    pinSpeakerComm();
                }
                if (System.currentTimeMillis() - winStart >= 1000) {
                    logPlay(playPeakShared);
                    playPeakShared = 0;
                    winStart = System.currentTimeMillis();
                }
            }
        }, "callproto-drain");
        drain.start();
        // GATE RECOVERY monitor (v0.10 fix B): per listen window, if
        // the gate has not opened by GATE_MISS1_MS run a mode-cycle
        // recovery; if still closed by GATE_MISS2_MS run a BT
        // disconnect/reconnect cycle. All steps logged.
        Thread gateMon = new Thread(() -> {
            while (inCall) {
                try { Thread.sleep(120); } catch (Exception ignored) {}
                if (!inCall || !micOn || gateOpen || !recoveryEnabled) continue;
                int w = gateWin;
                long el = System.currentTimeMillis() - micOnAt;
                if (el > GATE_MISS1_MS && gateStage == 0) {
                    gateStage = 1;
                    Log.i(TAG, "GATE_MISS window=" + w + " after=" + el + "ms recovery=mode_cycle");
                    try {
                        am.setMode(AudioManager.MODE_NORMAL);
                        Thread.sleep(300);
                    } catch (Exception ignored) {}
                    if (inCall && micOn && gateWin == w && !gateOpen) {
                        applySysRoute("listen");
                        Log.i(TAG, "RECOVERY window=" + w + " step=mode_cycle applied");
                    }
                } else if (el > GATE_MISS2_MS && gateStage == 1) {
                    gateStage = 2;
                    Log.i(TAG, "GATE_MISS window=" + w + " after=" + el + "ms recovery=bt_cycle");
                    invokeA2dp("disconnect");
                    for (int i = 0; i < 8; i++) {
                        if (sinkConnState() == BluetoothProfile.STATE_DISCONNECTED) break;
                        try { Thread.sleep(250); } catch (Exception ignored) {}
                    }
                    if (inCall && micOn && gateWin == w) {
                        new Thread(this::ensureSinkConnected, "callproto-bt-recovery").start();
                        for (int i = 0; i < 16; i++) {
                            if (sinkConnState() == BluetoothProfile.STATE_CONNECTED) break;
                            try { Thread.sleep(250); } catch (Exception ignored) {}
                        }
                        if (micOn && gateWin == w && !gateOpen) applySysRoute("listen");
                    }
                    Log.i(TAG, "RECOVERY window=" + w + " step=bt_cycle done conn=" + sinkConnState());
                }
            }
        }, "callproto-gatemon");
        gateMon.start();
        // CALL LOCK watchdog: if the phone goes silent WITHOUT closing
        // (app frozen, network stall), end the call ourselves after
        // ~20 s without data — the mic must never stay open with
        // nobody on the line. Closing the socket unblocks the net
        // thread, and the normal teardown below restores everything.
        Thread watchdog = new Thread(() -> {
            while (inCall) {
                try { Thread.sleep(2000); } catch (Exception ignored) {}
                if (inCall && System.currentTimeMillis() - lastDataAt > LOST_MS) {
                    endReason = "phone_lost";
                    Log.i(TAG, "CALL END reason=phone_lost (no data for "
                            + (System.currentTimeMillis() - lastDataAt) + " ms)");
                    try { s.close(); } catch (Exception ignored) {}
                    break;
                }
            }
        }, "callproto-watchdog");
        watchdog.start();
        net.join();
        inCall = false;
        execSpkOff();
        execMicOff();
        updateRoomStream(); // v0.12-mic safety: call end always stops the room stream
        logGuardSegment("off");
        // Return the system audio state EXACTLY to pre-call: clear the
        // communication device and the mode BEFORE restoring volume.
        applySysRoute("off");
        callOut = null;
        callSocket = null;
        am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0);
        Log.i(TAG, "call end: volume restored to " + savedVolume + " reason=" + endReason);
        // BT sink lifecycle: release the kitchen display on EVERY end
        // path (phone_end / phone_lost / error) — the TV's output is
        // its own speakers again; the bond stays for the next call.
        disconnectSink();
        sendState();
    }

    // ---- control channel (8900) ------------------------------------------
    private void ctrlLoop() {
        while (running) {
            try (ServerSocket ss = new ServerSocket(CTRL_PORT)) {
                ctrlSocket = ss;
                Log.i(TAG, "control listening on " + CTRL_PORT);
                Socket c = ss.accept();
                Log.i(TAG, "control connection from " + c.getInetAddress());
                handleCtrl(c);
            } catch (Exception e) {
                if (running) Log.e(TAG, "ctrl serve: " + e);
            }
        }
    }

    private void handleCtrl(Socket c) {
        try {
            ctrlOut = c.getOutputStream();
            sendState();
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while (running && (line = r.readLine()) != null) {
                line = line.trim();
                // TEST LOCK exception (v0.10): LOCK_OFF is honoured
                // even with no call active — releasing the lock is
                // the fail-safe direction, and the gate harness ends
                // every run with it (between calls included).
                if ("LOCK_OFF".equals(line)) {
                    Log.i(TAG, "ctrl cmd: LOCK_OFF");
                    releaseLock("control_LOCK_OFF");
                    sendState();
                    continue;
                }
                // CONDITION SWEEP exception (v0.10 mandate expansion):
                // EXP_START is honoured outside a call — it runs the
                // condition matrix on the service thread, under the
                // TEST LOCK, and logs CONDITION lines to logcat.
                if ("EXP_START".equals(line)) {
                    Log.i(TAG, "ctrl cmd: EXP_START");
                    startExpSweep();
                    sendState();
                    continue;
                }
                if ("EXP2_START".equals(line)) {
                    Log.i(TAG, "ctrl cmd: EXP2_START");
                    startExpSweep2();
                    sendState();
                    continue;
                }
                // Sink-availability test hooks (22 Dec 18:53 arm).
                if ("EXP3_START".equals(line)) {
                    Log.i(TAG, "ctrl cmd: EXP3_START");
                    startExpSweep3();
                    sendState();
                    continue;
                }
                if ("BT_POLICY0".equals(line)) {
                    Log.i(TAG, "ctrl cmd: BT_POLICY0");
                    new Thread(this::expPolicy0, "callproto-exp-pol0").start();
                    sendState();
                    continue;
                }
                if ("BT_BLOCK_CONNECT".equals(line)) {
                    expBlockBtConnect = true;
                    Log.i(TAG, "ctrl cmd: BT_BLOCK_CONNECT armed (one-shot)");
                    sendState();
                    continue;
                }
                // Campaign-2 hooks (22 Dec 23:01): sequence-audit + app-driven arming.
                if ("FOCUS".equals(line)) {
                    // Software-state probe: audio-focus gain/abandon cycle.
                    new Thread(() -> {
                        try {
                            android.media.AudioFocusRequest req =
                                new android.media.AudioFocusRequest.Builder(
                                    AudioManager.AUDIOFOCUS_GAIN)
                                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                        .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build())
                                    .setOnAudioFocusChangeListener(fc -> {})
                                    .build();
                            int rc = am.requestAudioFocus(req);
                            Log.i(TAG, "FOCUS request rc=" + rc + " (1=GRANTED)");
                            Thread.sleep(2000);
                            int rc2 = am.abandonAudioFocusRequest(req);
                            Log.i(TAG, "FOCUS abandon rc=" + rc2);
                        } catch (Exception e) {
                            Log.e(TAG, "FOCUS failed: " + e);
                        }
                    }, "focusprobe").start();
                    continue;
                }
                if ("SPEC_BASE".equals(line) || "SPEC_LE".equals(line) || "SPEC_ML".equals(line) || "SPEC_VC".equals(line)) {
                    if ("SPEC_LE".equals(line)) { specSource = 1; specRate = 44100; specName = "LE"; }
                    else if ("SPEC_ML".equals(line)) { specSource = 1; specRate = 48000; specName = "ML"; }
                    else if ("SPEC_VC".equals(line)) { specSource = 7; specRate = 16000; specName = "VC"; }
                    else { specSource = 6; specRate = 16000; specName = "BASE"; }
                    Log.i(TAG, "ctrl cmd: " + line + " (src=" + specSource + " rate=" + specRate + ")");
                    sendState();
                    continue;
                }
                if ("RECOVERY_OFF".equals(line)) {
                    recoveryEnabled = false;
                    Log.i(TAG, "ctrl cmd: RECOVERY_OFF (gate recovery disabled)");
                    sendState();
                    continue;
                }
                if ("RECOVERY_ON".equals(line)) {
                    recoveryEnabled = true;
                    Log.i(TAG, "ctrl cmd: RECOVERY_ON (gate recovery enabled)");
                    sendState();
                    continue;
                }
                if (line.startsWith("SETVOL")) {
                    // SETVOL n — set STREAM_MUSIC to n, clamped to the
                    // hard cap 7 (Mo, 22 Dec 22:58). Used by the
                    // volume-level-at-MIC_ON matrix (22 Dec 23:10).
                    int sv = -1;
                    try { sv = Integer.parseInt(line.trim().split("\\s+")[1]); } catch (Exception ignored) {}
                    if (sv >= 0) {
                        if (sv > CALL_VOLUME) sv = CALL_VOLUME;
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, sv, 0);
                        Log.i(TAG, "ctrl cmd: SETVOL applied vol=" + sv);
                    }
                    sendState();
                    continue;
                }
                if (line.startsWith("RAMP")) {
                    Log.i(TAG, "ctrl cmd: " + line);
                    // RAMP [steps] [intervalMs] [up|down|updown] — defaults 7/220/up.
                    int rSteps = 7; int rInterval = 220; String rDir = "up";
                    try {
                        String[] p = line.trim().split("\\s+");
                        if (p.length > 1) rSteps = Integer.parseInt(p[1]);
                        if (p.length > 2) rInterval = Integer.parseInt(p[2]);
                        if (p.length > 3) rDir = p[3];
                    } catch (Exception ignored) {}
                    final int fSteps = rSteps, fInterval = rInterval;
                    final String fDir = rDir;
                    new Thread(() -> execAppRamp(fSteps, fInterval, fDir), "callproto-ramp").start();
                    sendState();
                    continue;
                }
                Log.i(TAG, "ctrl cmd: " + line + (inCall ? "" : " (no call — ignored)"));
                if (inCall) {
                    switch (line) {
                        case "SPK_ON": execSpkOn(); break;
                        case "SPK_OFF": execSpkOff(); break;
                        case "MIC_ON": execMicOn(); break;
                        case "MIC_OFF": execMicOff(); break;
                        case "OUT_SPK": execOutSpk(); break;
                        case "OUT_BT": execOutBt(); break;
                        case "SYSV1": sysVariant = 1; Log.i(TAG, "SYSROUTE variant=1 (comm+BT device)"); break;
                        case "SYSV2": sysVariant = 2; Log.i(TAG, "SYSROUTE variant=2 (comm mode only)"); break;
                        case "SYSV3": sysVariant = 3; Log.i(TAG, "SYSROUTE variant=3 (comm+BT device, track released in listen)"); break;
                        default: break;
                    }
                }
                sendState();
            }
        } catch (Exception e) {
            Log.e(TAG, "ctrl: " + e);
        } finally {
            ctrlOut = null;
            try { c.close(); } catch (Exception ignored) {}
            // CALL LOCK: the phone closing the control channel mid-call
            // is a phone-side end — close the audio socket so the call
            // tears down through the normal path.
            if (inCall && callSocket != null) {
                Log.i(TAG, "control channel closed by phone during call — ending call");
                try { callSocket.close(); } catch (Exception ignored) {}
            }
        }
    }

    private void sendCtrl(String line) {
        OutputStream co = ctrlOut;
        if (co == null) return;
        synchronized (ctrlLock) {
            try {
                co.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                co.flush();
            } catch (Exception ignored) {}
        }
    }

    private void sendState() {
        sendCtrl("STATE spk=" + (spkOn ? "on" : "off")
                + " mic=" + (micOn ? "on" : "off")
                + " gate=" + (gateOpen ? "open" : "closed")
                + " out=" + outTarget
                + " room=" + (micEpConnected ? "on" : "off")
                + " routed=" + routedName().replace(' ', '_'));
    }

    // ---- room-mic endpoint channel (8901, v0.12-mic) -----------------------
    private void micLoop() {
        while (running) {
            try (ServerSocket ss = new ServerSocket(MIC_PORT)) {
                micSocket = ss;
                Log.i(TAG, "mic endpoint listening on " + MIC_PORT);
                Socket s = ss.accept();
                Log.i(TAG, "MICEND connect from " + s.getInetAddress());
                handleMicEndpoint(s);
            } catch (Exception e) {
                if (running) Log.e(TAG, "mic serve: " + e);
            }
        }
    }

    private void handleMicEndpoint(Socket s) {
        try {
            String line = readKeyLine(s.getInputStream());
            if (line == null || !line.equals("KEY " + key)) {
                Log.i(TAG, "MICEND auth reject (bad key) from " + s.getInetAddress());
                try { s.close(); } catch (Exception ignored) {}
                return;
            }
            // One endpoint at a time: a fresh authenticated endpoint
            // replaces any previous (stale) one.
            Socket old = micEpSocket;
            if (old != null && old != s) {
                try { old.close(); } catch (Exception ignored) {}
            }
            OutputStream out = s.getOutputStream();
            out.write("OK\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            synchronized (micLock) {
                micEpSocket = s;
                micEpOut = out;
                micEpConnected = true;
            }
            Log.i(TAG, "MICEND auth ok (endpoint paired)");
            sendState();
            // If a listen window is already live, start streaming now.
            updateRoomStream();
            micReaderLoop(s);
        } catch (Exception e) {
            Log.e(TAG, "MICEND handle: " + e);
        } finally {
            if (micEpSocket == s) {
                synchronized (micLock) {
                    micEpSocket = null;
                    micEpOut = null;
                    micEpConnected = false;
                    roomLive = false;
                }
                Log.i(TAG, "MICEND disconnect");
                sendState();
            }
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    /** Endpoint -> TV raw PCM reader. Bytes arrive only while the
     *  endpoint is streaming (after STREAM_ON); they are forwarded to
     *  the phone call's callOut ONLY while roomLive — the gate that
     *  keeps talk-window audio out even if an endpoint misbehaves. */
    private void micReaderLoop(Socket s) {
        byte[] buf = new byte[3200];
        long winStart = System.currentTimeMillis();
        int peak = 0; long sumSq = 0; int samples = 0;
        try {
            InputStream in = s.getInputStream();
            int n;
            while (running && (n = in.read(buf)) > 0) {
                if (roomLive) {
                    OutputStream co = callOut;
                    if (co != null) {
                        try { co.write(buf, 0, n); co.flush(); }
                        catch (Exception e) { Log.e(TAG, "MICEND forward: " + e); }
                    }
                    for (int i = 0; i + 1 < n; i += 2) {
                        int v = (short) ((buf[i] & 0xff) | (buf[i + 1] << 8));
                        int a = Math.abs(v);
                        if (a > peak) peak = a;
                        sumSq += (long) v * v; samples++;
                    }
                    if (System.currentTimeMillis() - winStart >= 1000) {
                        int rms = samples > 0 ? (int) Math.sqrt(sumSq / (double) samples) : 0;
                        Log.i(TAG, "ROOM peak=" + peak + " rms=" + rms);
                        winStart = System.currentTimeMillis();
                        peak = 0; sumSq = 0; samples = 0;
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "MICEND read: " + e);
        }
    }

    private void sendMicLine(String line) {
        OutputStream o = micEpOut;
        if (o == null) return;
        synchronized (micLock) {
            try {
                o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                o.flush();
            } catch (Exception ignored) {}
        }
    }

    /** STREAM_ON exactly when (call active AND micOn/listen); else
     *  STREAM_OFF. Called from execMicOn/execMicOff, call teardown and
     *  endpoint connect. Idempotent — only transitions are sent. */
    private void updateRoomStream() {
        if (!micEpConnected) { roomLive = false; return; }
        boolean want = inCall && micOn;
        if (want && !roomLive) {
            roomLive = true;
            sendMicLine("STREAM_ON");
            Log.i(TAG, "MICEND stream_on");
            sendState();
        } else if (!want && roomLive) {
            roomLive = false;
            sendMicLine("STREAM_OFF");
            Log.i(TAG, "MICEND stream_off");
            sendState();
        }
    }

    // ---- BT sink lifecycle helpers -----------------------------------------
    private BluetoothDevice sinkDevice() {
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            return ad == null ? null : ad.getRemoteDevice(BT_ADDR);
        } catch (Exception e) {
            return null;
        }
    }

    private int sinkConnState() {
        BluetoothA2dp proxy = a2dpProxy;
        BluetoothDevice dev = sinkDevice();
        if (proxy == null || dev == null) return -1;
        try { return proxy.getConnectionState(dev); }
        catch (Exception e) { return -1; }
    }

    /** Reflection on the hidden BluetoothA2dp connect/disconnect. */
    private boolean invokeA2dp(String method) {
        BluetoothA2dp proxy = a2dpProxy;
        BluetoothDevice dev = sinkDevice();
        if (proxy == null || dev == null) {
            Log.i(TAG, "BT_" + method.toUpperCase() + " skipped: proxy/device unavailable");
            return false;
        }
        try {
            java.lang.reflect.Method m =
                    proxy.getClass().getMethod(method, BluetoothDevice.class);
            Object r = m.invoke(proxy, dev);
            boolean ok = !(r instanceof Boolean) || (Boolean) r;
            Log.i(TAG, "BT_" + method.toUpperCase() + " invoked, result=" + ok);
            return ok;
        } catch (Exception e) {
            Log.e(TAG, "BT_" + method.toUpperCase() + " reflection FAILED: " + e);
            return false;
        }
    }

    /**
     * Call start: if the sink is not A2DP-connected, connect it and
     * wait for CONNECTED so the first LISTEN switch can rely on it.
     * Runs on its own thread; re-routes the call track when the sink
     * arrives mid-listen.
     */
    private void ensureSinkConnected() {
        // Test hook (22 Dec 18:53 arm): simulate an unreachable sink
        // for exactly one call — the call must still run gracefully,
        // never leak, and attempt its listen windows without the sink.
        if (expBlockBtConnect) {
            expBlockBtConnect = false; // one-shot
            Log.i(TAG, "BT_CONNECT blocked by test hook (sink-unreachable simulation)");
            return;
        }
        int st = sinkConnState();
        if (st == BluetoothProfile.STATE_CONNECTED) {
            Log.i(TAG, "BT_CONNECT already connected");
            return;
        }
        long t0 = System.currentTimeMillis();
        Log.i(TAG, "BT_CONNECT start (state=" + st + ")");
        // The TV stack flips this sink's A2DP connection policy to 0
        // (UNKNOWN) whenever the connection drops (measured 17:43 and
        // 18:01), which blocks auto-reconnect. Restore ALLOWED (100)
        // first — the same hidden call the Settings app makes when
        // the user taps Connect.
        try {
            BluetoothA2dp proxy = a2dpProxy;
            BluetoothDevice dev = sinkDevice();
            if (proxy != null && dev != null) {
                java.lang.reflect.Method mp = proxy.getClass().getMethod(
                        "setConnectionPolicy", BluetoothDevice.class, int.class);
                Object rp = mp.invoke(proxy, dev, 100);
                Log.i(TAG, "BT_CONNECT setConnectionPolicy(100) result=" + rp);
            }
        } catch (Exception e) {
            Log.e(TAG, "BT_CONNECT setConnectionPolicy FAILED: " + e);
        }
        boolean invoked = invokeA2dp("connect");
        if (!invoked) {
            Log.i(TAG, "BT_CONNECT FAILED latency=" + (System.currentTimeMillis() - t0)
                    + "ms (reflection route failed — sink must be connected manually)");
            return;
        }
        for (int i = 0; i < 40 && inCall; i++) {
            if (sinkConnState() == BluetoothProfile.STATE_CONNECTED) {
                Log.i(TAG, "BT_CONNECT ok latency=" + (System.currentTimeMillis() - t0) + "ms");
                // If we are already in LISTEN, point the track at the
                // sink now that it exists (SYSROUTE V2 needs no call —
                // the system picks the device itself in comm mode).
                if ("bt".equals(outTarget)) {
                    AudioTrack t = track;
                    if (t != null) applyRoute(t, "BT_CONNECT");
                }
                return;
            }
            try { Thread.sleep(300); } catch (Exception ignored) {}
        }
        Log.i(TAG, "BT_CONNECT timeout latency=" + (System.currentTimeMillis() - t0)
                + "ms state=" + sinkConnState());
    }

    /** Call end: drop the A2DP connection (bonding kept). */
    private void disconnectSink() {
        int st = sinkConnState();
        if (st == BluetoothProfile.STATE_DISCONNECTED) {
            Log.i(TAG, "BT_DISCONNECT already disconnected");
            return;
        }
        boolean ok = invokeA2dp("disconnect");
        for (int i = 0; i < 16 && ok; i++) {
            if (sinkConnState() == BluetoothProfile.STATE_DISCONNECTED) break;
            try { Thread.sleep(250); } catch (Exception ignored) {}
        }
        Log.i(TAG, "BT_DISCONNECT done state=" + sinkConnState());
    }

    // ---- SYSROUTE: system-level output switching (v0.9) --------------------
    /** Find a communication device: the BT sink or the built-in speaker. */
    private AudioDeviceInfo findCommDevice(boolean wantBt) {
        if (Build.VERSION.SDK_INT < 31) return null;
        try {
            java.util.List<AudioDeviceInfo> devs = am.getAvailableCommunicationDevices();
            AudioDeviceInfo firstBt = null;
            for (AudioDeviceInfo d : devs) {
                if (wantBt) {
                    if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
                        if (BT_ADDR.equalsIgnoreCase(d.getAddress())) return d;
                        if (firstBt == null) firstBt = d;
                    }
                } else if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    return d;
                }
            }
            if (wantBt && firstBt != null) return firstBt;
        } catch (Exception e) {
            Log.e(TAG, "SYSROUTE getAvailableCommunicationDevices: " + e);
        }
        // Fallback: the plain output list (same matching as per-track).
        return findOutput(wantBt);
    }

    private String commDeviceName() {
        if (Build.VERSION.SDK_INT < 31) return "unsupported";
        try {
            AudioDeviceInfo d = am.getCommunicationDevice();
            return d == null ? "null" : devName(d);
        } catch (Exception e) {
            return "err";
        }
    }

    /**
     * Switch the SYSTEM communication route. LISTEN makes the A2DP
     * sink the TV's actual communication output (the 15:50 condition);
     * TALK pins the built-in speaker; OFF restores the pre-call state
     * (clearCommunicationDevice + MODE_NORMAL). The HAL speaker-mute
     * is the judge and is read from the audio_hw_tcl log lines; the
     * SYSROUTE line records the framework readback per switch.
     */
    private void applySysRoute(String state) {
        sysState = state;
        boolean ok = false;
        try {
            if ("listen".equals(state)) {
                am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                if (sysVariant == 2) {
                    if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
                } else {
                    AudioDeviceInfo bt = findCommDevice(true);
                    if (bt != null && Build.VERSION.SDK_INT >= 31) {
                        ok = am.setCommunicationDevice(bt);
                    } else {
                        Log.i(TAG, "SYSROUTE listen: no BT comm device available");
                    }
                }
            } else if ("talk".equals(state)) {
                if (sysVariant == 2) {
                    if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
                    am.setMode(AudioManager.MODE_NORMAL);
                } else {
                    am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    AudioDeviceInfo spk = findCommDevice(false);
                    if (spk != null && Build.VERSION.SDK_INT >= 31) {
                        ok = am.setCommunicationDevice(spk);
                    } else {
                        Log.i(TAG, "SYSROUTE talk: no speaker comm device available");
                    }
                }
            } else { // off — exact pre-call restore
                if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
                am.setMode(AudioManager.MODE_NORMAL);
            }
        } catch (Exception e) {
            Log.e(TAG, "SYSROUTE " + state + ": " + e);
        }
        Log.i(TAG, "SYSROUTE state=" + state + " variant=" + sysVariant
                + " device=" + commDeviceName().replace(' ', '_')
                + " setOk=" + ok
                + " mode=" + am.getMode()
                + " spkMuted=unknown");
        sendState();
    }

    // ---- LEAKGUARD helpers (v0.10, fix A) -----------------------------------
    private static int chunkPeakOf(byte[] b) {
        int p = 0;
        for (int i = 0; i + 1 < b.length; i += 2) {
            int v = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
            int a = Math.abs(v);
            if (a > p) p = a;
        }
        return p;
    }

    private AudioDeviceInfo commDevice() {
        if (Build.VERSION.SDK_INT < 31) return null;
        try { return am.getCommunicationDevice(); } catch (Exception e) { return null; }
    }

    private boolean commIsBt() {
        AudioDeviceInfo d = commDevice();
        return d != null && d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP;
    }

    private boolean commIsSpeakerOrNull() {
        AudioDeviceInfo d = commDevice();
        return d == null || d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
    }

    /**
     * THE v0.10 judge: is the EFFECTIVE system output the built-in
     * speaker right now? All four conditions must hold. This — never
     * the track's self-report alone — decides whether speech may be
     * written. MODE_IN_COMMUNICATION always fails the judge.
     */
    private boolean effectiveSpeaker() {
        if (!"talk".equals(sysState)) return false;
        if (am.getMode() != AudioManager.MODE_NORMAL) return false;
        if (!commIsSpeakerOrNull()) return false;
        AudioTrack t = track;
        if (t == null) return false;
        try {
            AudioDeviceInfo rd = t.getRoutedDevice();
            return rd != null && rd.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
        } catch (Exception e) {
            return false;
        }
    }

    /** Effective-output verdict from system state alone (PLAY annotation). */
    private String effName() {
        if (am.getMode() == AudioManager.MODE_IN_COMMUNICATION) return "bt";
        if (commIsBt()) return "bt";
        AudioTrack t = track;
        if (t != null) {
            try {
                AudioDeviceInfo rd = t.getRoutedDevice();
                if (rd != null) {
                    if (rd.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return "spk";
                    if (rd.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return "bt";
                }
            } catch (Exception ignored) {}
        }
        return "unknown";
    }

    private String commName() {
        AudioDeviceInfo d = commDevice();
        return d == null ? "null" : String.valueOf(d.getType());
    }

    // Write-time PLAY annotation (v0.10 gate-run-1 fix): the peak
    // chunk's OWN system state, captured in the drainer at the moment
    // that chunk was written. Run 1's log-time annotation mislabelled
    // talk-written peaks with the listen state that followed them.
    private volatile String playAnnEff = null;
    private volatile int playAnnMode = 0;
    private volatile String playAnnComm = null;

    private void logPlay(int peak) {
        if (!spkOn && peak == 0) return;
        if (peak > 0 && playAnnEff != null) {
            Log.i(TAG, "PLAY peak=" + peak
                    + " eff=" + playAnnEff
                    + " mode=" + playAnnMode
                    + " comm=" + playAnnComm
                    + " out=" + outTarget
                    + " routed=" + routedName());
        } else {
            Log.i(TAG, "PLAY peak=" + peak
                    + " eff=" + effName()
                    + " mode=" + am.getMode()
                    + " comm=" + commName()
                    + " out=" + outTarget
                    + " routed=" + routedName());
        }
        playAnnEff = null;
        playAnnComm = null;
    }

    /** Ask the drainer to close the current PLAY window NOW (switch boundary). */
    private void flushPlayWindow() {
        if (!inCall) return;
        playReset = true;
        for (int i = 0; i < 40 && playReset && inCall; i++) {
            try { Thread.sleep(10); } catch (Exception ignored) {}
        }
    }

    /** Log and reset the guard-drop counters for the ending state segment. */
    private void logGuardSegment(String next) {
        Log.i(TAG, "LEAKGUARD seg=" + sysState + "->" + next
                + " drops=" + guardDrops + " speechDrops=" + guardSpeechDrops);
        guardDrops = 0;
        guardSpeechDrops = 0;
    }

    /** Pin the built-in speaker as the communication device (talk confirm). */
    private void pinSpeakerComm() {
        if (Build.VERSION.SDK_INT < 31) return;
        AudioDeviceInfo spk = findCommDevice(false);
        if (spk == null) {
            Log.i(TAG, "SYSROUTE talk pin: no speaker comm device available");
            return;
        }
        try {
            boolean ok = am.setCommunicationDevice(spk);
            Log.i(TAG, "SYSROUTE talk pin: setCommunicationDevice(speaker) ok=" + ok
                    + " commNow=" + commDeviceName().replace(' ', '_'));
        } catch (Exception e) {
            Log.e(TAG, "SYSROUTE talk pin: " + e);
        }
    }

    // ---- output device routing (v0.8) --------------------------------------
    private AudioDeviceInfo findOutput(boolean wantBt) {
        AudioDeviceInfo[] devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        AudioDeviceInfo firstBt = null;
        for (AudioDeviceInfo d : devs) {
            if (wantBt) {
                if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
                    if (BT_ADDR.equalsIgnoreCase(d.getAddress())) return d;
                    if (firstBt == null) firstBt = d;
                }
            } else if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                return d;
            }
        }
        return wantBt ? firstBt : null;
    }

    private static String devName(AudioDeviceInfo d) {
        if (d == null) return "null";
        String addr = d.getAddress();
        return d.getProductName() + "/" + d.getType() + (addr == null || addr.isEmpty() ? "" : "@" + addr);
    }

    private String routedName() {
        AudioTrack t = track;
        if (t == null) return "none";
        try { return devName(t.getRoutedDevice()); } catch (Exception e) { return "err"; }
    }

    /** Point the live track at the device for the current outTarget. */
    private void applyRoute(AudioTrack t, String why) {
        AudioDeviceInfo d = findOutput("bt".equals(outTarget));
        if (d == null) {
            Log.i(TAG, "ROUTE " + why + ": no " + outTarget + " output device found");
            return;
        }
        boolean ok = false;
        try { ok = t.setPreferredDevice(d); } catch (Exception e) {
            Log.e(TAG, "ROUTE setPreferredDevice: " + e);
        }
        Log.i(TAG, "ROUTE " + why + " -> target=" + outTarget
                + " pref=" + devName(d) + " setOk=" + ok
                + " routedNow=" + routedName());
    }

    /** Create a fresh track routed at the current outTarget. */
    private AudioTrack createTrack() {
        int min = AudioTrack.getMinBufferSize(RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(min, 6400))
                .build();
        applyRoute(t, "create");
        t.play();
        return t;
    }

    private synchronized void execOutSpk() {
        flushPlayWindow();
        logGuardSegment("talk");
        talkSince = System.currentTimeMillis();
        talkPinned = false;
        outTarget = "spk";
        // Measured on this TV (22 Dec, self-checks in switch-test6.log):
        // setPreferredDevice() on the LIVE track moves speaker->BT but
        // does NOT move BT->speaker while the A2DP device is the
        // system's active device (route stayed on BT for a full 10 s).
        // A FRESH track created with the speaker preference lands on
        // the speaker reliably — so OUT_SPK recreates the track.
        AudioTrack t = track;
        if (t != null) {
            try { t.pause(); t.flush(); } catch (Exception ignored) {}
            try { t.stop(); t.release(); } catch (Exception ignored) {}
            track = createTrack();
        } else if (spkOn) {
            // SYSROUTE V3 released the track in LISTEN — recreate it.
            track = createTrack();
        }
        Log.i(TAG, "EXEC OUT_SPK (track recreated) routed=" + routedName());
        applySysRoute("talk");
        sendState();
    }

    private synchronized void execOutBt() {
        logGuardSegment("listen");
        // v0.10 gate-run-1 fix: close the LEAKGUARD judge FIRST
        // (MODE_IN_COMMUNICATION fails effectiveSpeaker() at once),
        // before any queue/track manipulation — run 1 left sysState
        // at "talk" for ~0.8 s while the track was re-routed to BT.
        applySysRoute("listen");
        flushPlayWindow();
        outTarget = "bt";
        // Mo's voice must NEVER land on the sink: stop consumption,
        // drop every queued frame, flush the track buffer — all BEFORE
        // the route moves. The drain thread also drops chunks while
        // outTarget == "bt" (defence in depth).
        AudioTrack t = track;
        synchronized (playQueue) { playQueue.clear(); }
        if (t != null && sysVariant == 3) {
            // V3 lever: no media stream exists anywhere in LISTEN.
            try { t.pause(); t.flush(); } catch (Exception ignored) {}
            try { t.stop(); t.release(); } catch (Exception ignored) {}
            track = null;
            Log.i(TAG, "EXEC OUT_BT (queue flushed, track RELEASED for V3) routed=none");
        } else if (t != null) {
            try { t.pause(); } catch (Exception ignored) {}
            try { t.flush(); } catch (Exception ignored) {}
            applyRoute(t, "OUT_BT");
            try { t.flush(); } catch (Exception ignored) {}
            try { t.play(); } catch (Exception ignored) {}
            Log.i(TAG, "EXEC OUT_BT (queue flushed) routed=" + routedName());
        } else {
            Log.i(TAG, "EXEC OUT_BT (queue flushed) routed=" + routedName());
        }
        // applySysRoute("listen") already ran at the top (judge-first).
        sendState();
    }

    // ---- command executors ------------------------------------------------
    private synchronized void execSpkOn() {
        if (track != null) { spkOn = true; return; }
        track = createTrack();
        spkOn = true;
        Log.i(TAG, "EXEC SPK_ON (track created) routed=" + routedName());
    }

    private synchronized void execSpkOff() {
        if (track != null) {
            try { track.pause(); track.flush(); } catch (Exception ignored) {}
            try { track.stop(); track.release(); } catch (Exception ignored) {}
            track = null;
        }
        spkOn = false;
        Log.i(TAG, "EXEC SPK_OFF (track released)");
    }

    private synchronized void execMicOn() {
        if (micOn) return;
        int min = AudioRecord.getMinBufferSize(specRate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        recorder = new AudioRecord(specSource,
                specRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(min, 8192));
        Log.i(TAG, "EXEC MIC_ON spec=" + specName + " src=" + specSource + " rate=" + specRate);
        Log.i(TAG, "EXEC MIC_ON recorder state=" + recorder.getState() + " routed="
                + (recorder.getRoutedDevice() != null
                    ? recorder.getRoutedDevice().getProductName() + "/" + recorder.getRoutedDevice().getType()
                    : "null"));
        recorder.startRecording();
        micOn = true;
        gateOpen = false;
        micOnAt = System.currentTimeMillis();
        // v0.10 gate-window bookkeeping (fix B).
        gateWin++;
        gateStage = 0;
        gateOpenAtMs = 0;
        Log.i(TAG, "GATE_WINDOW_OPEN n=" + gateWin);
        recRun = true;
        recThread = new Thread(this::recLoop, "callproto-rec");
        recThread.start();
        sendState();
        updateRoomStream(); // v0.12-mic: listen window open -> room endpoint streams
    }

    private synchronized void execMicOff() {
        if (!micOn) return;
        // v0.10: close out the gate window before tearing the mic down.
        Log.i(TAG, "GATE_WINDOW n=" + gateWin
                + " result=" + (gateOpen ? "open" : "miss")
                + " latency=" + (gateOpen ? (gateOpenAtMs - micOnAt) : -1)
                + " recoveries=" + gateStage);
        recRun = false;
        micOn = false;
        updateRoomStream(); // v0.12-mic: listen window closed -> STREAM_OFF first
        if (recThread != null) {
            try { recThread.join(600); } catch (Exception ignored) {}
            recThread = null;
        }
        Log.i(TAG, "EXEC MIC_OFF (recorder released)");
        sendState();
    }

    // Campaign-2 arm A: app-driven volume ramp (Mo's ramp-shape matrix,
    // 22 Dec 23:03). Steps STREAM_MUSIC via AudioManager only (no
    // remote-service key events — that absence IS the variable under
    // test), never above the hard cap 7, then restores the volume found
    // at ramp start. Shape parameters: steps = number of setStreamVolume
    // moves, interval = ms between moves, dir = up | down | updown.
    // up: sweeps 0->7 repeatedly until the step count is spent.
    // down: sweeps 7->0. updown: 0->7->0->... turning at the rails.
    // Every move is logged so the log shows the exact shape delivered.
    private void execAppRamp(int steps, int intervalMs, String dir) {
        try {
            int v0 = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            Log.i(TAG, "APP_RAMP start from=" + v0 + " steps=" + steps
                    + " interval=" + intervalMs + " dir=" + dir);
            int cur;
            if ("down".equals(dir)) {
                cur = CALL_VOLUME;
            } else {
                cur = 0;
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, cur, 0);
            Log.i(TAG, "APP_RAMP rail vol=" + cur);
            Thread.sleep(Math.max(30, intervalMs));
            int delta = "down".equals(dir) ? -1 : 1;
            for (int s = 1; s <= steps; s++) {
                int next = cur + delta;
                if (next > CALL_VOLUME || next < 0) {
                    if ("updown".equals(dir)) {
                        delta = -delta;
                        next = cur + delta;
                    } else {
                        // up/down beyond the rail: wrap to the far rail
                        // and keep sweeping (step count is the variable).
                        next = delta > 0 ? 0 : CALL_VOLUME;
                    }
                }
                am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                cur = next;
                Log.i(TAG, "APP_RAMP step=" + s + " vol=" + cur);
                Thread.sleep(Math.max(30, intervalMs));
            }
            Thread.sleep(300);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v0, 0);
            Log.i(TAG, "APP_RAMP end restored=" + v0);
        } catch (Exception e) {
            Log.e(TAG, "APP_RAMP: " + e);
        }
    }

    private void recLoop() {
        AudioRecord ar = recorder;
        byte[] buf = new byte[3200];
        long winStart = System.currentTimeMillis();
        int peak = 0; long sumSq = 0; int samples = 0;
        while (recRun && ar != null) {
            int n;
            try { n = ar.read(buf, 0, buf.length); }
            catch (Exception e) { Log.e(TAG, "rec read: " + e); break; }
            if (n < 0) { Log.e(TAG, "rec read error " + n); break; }
            if (n == 0) continue;
            // v0.12-mic: while the room-mic endpoint is live, ITS bytes
            // go to the phone instead of the TV recorder's (the mic
            // reader thread writes them). recLoop keeps running and
            // logging (MIC peak lines / gate observability) either way.
            OutputStream co = callOut;
            if (co != null && !roomLive) {
                try { co.write(buf, 0, n); co.flush(); }
                catch (Exception e) { Log.e(TAG, "rec forward: " + e); }
            }
            int chunkPeak = 0;
            int chunkMin = Integer.MAX_VALUE, chunkMax = Integer.MIN_VALUE;
            for (int i = 0; i + 1 < n; i += 2) {
                int v = (short) ((buf[i] & 0xff) | (buf[i + 1] << 8));
                int a = Math.abs(v);
                if (a > chunkPeak) chunkPeak = a;
                if (a > peak) peak = a;
                if (v < chunkMin) chunkMin = v;
                if (v > chunkMax) chunkMax = v;
                sumSq += (long) v * v; samples++;
            }
            if (!gateOpen) {
                // v0.10 discriminator: speech (peak) OR live-noise
                // variance (range). The HAL's closed signature is a
                // constant digital silence — range <= 2, per-second
                // peak=1 rms=0 in every v0.9 log. An open mic in a
                // quiet room still produces varying samples.
                int range = chunkMax - chunkMin;
                boolean viaPeak = chunkPeak > SPEECH_PEAK;
                boolean viaRange = range >= 5;
                if (viaPeak || viaRange) {
                    gateOpen = true;
                    gateOpenAtMs = System.currentTimeMillis();
                    long lat = gateOpenAtMs - micOnAt;
                    Log.i(TAG, "GATE OPEN latency=" + lat + "ms (from MIC_ON)"
                            + " via=" + (viaPeak ? "peak" : "range")
                            + " range=" + range + " peak=" + chunkPeak
                            + " window=" + gateWin + " recoveries=" + gateStage);
                    sendCtrl("GATE_OPEN latency=" + lat);
                    sendState();
                }
            }
            if (System.currentTimeMillis() - winStart >= 1000) {
                int rms = samples > 0 ? (int) Math.sqrt(sumSq / (double) samples) : 0;
                Log.i(TAG, "MIC peak=" + peak + " rms=" + rms + (micOn ? " [MIC_ON]" : ""));
                lastMicPeak = peak;
                winStart = System.currentTimeMillis();
                peak = 0; sumSq = 0; samples = 0;
                // Layer attribution (23:20): is the framework silencing us?
                try {
                    int sid = ar.getAudioSessionId();
                    for (android.media.AudioRecordingConfiguration cfg
                            : am.getActiveRecordingConfigurations()) {
                        if (cfg.getClientAudioSessionId() == sid) {
                            boolean sil = cfg.isClientSilenced();
                            if (sil != lastSilenced) {
                                lastSilenced = sil;
                                Log.i(TAG, "SILENCED state=" + sil + " spec=" + specName);
                            }
                            break;
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
        try { ar.stop(); ar.release(); } catch (Exception ignored) {}
        if (recorder == ar) recorder = null;
    }

    // ---- Sink-availability test hooks (22 Dec 18:53 arm) -----------------
    private volatile boolean expBlockBtConnect = false;
    // Campaign-2 (22 Dec 23:01): recovery toggle for sequence-audit variant C.
    private volatile boolean recoveryEnabled = true;
    // Campaign-2 capture-spec variants (23:22): BASE = VOICE_RECOGNITION/16000
    // (all prior versions); LE = LocalEar config (MIC/44100, buffer
    // max(min,8192)); ML = MicLoop config (MIC/48000).
    private volatile int specSource = 6;   // MediaRecorder.AudioSource.VOICE_RECOGNITION
    private volatile int specRate = 16000;
    private volatile String specName = "BASE";
    private volatile boolean lastSilenced = false;

    /**
     * Force the sink's A2DP connection policy to 0 (the state the TV
     * stack itself drops into when the link dies spontaneously —
     * measured 17:43 and 18:01), disconnect, then attempt a RAW
     * connect WITHOUT the policy-100 restore ensureSinkConnected()
     * performs. Logs whether the stack refuses the connect at
     * policy 0.
     */
    private void expPolicy0() {
        try {
            BluetoothA2dp proxy = a2dpProxy;
            BluetoothDevice dev = sinkDevice();
            if (proxy == null || dev == null) {
                Log.i(TAG, "EXP BT_POLICY0 skipped: proxy/device unavailable");
                return;
            }
            java.lang.reflect.Method mp = proxy.getClass().getMethod(
                    "setConnectionPolicy", BluetoothDevice.class, int.class);
            Object r = mp.invoke(proxy, dev, 0);
            Log.i(TAG, "EXP BT_POLICY0 setConnectionPolicy(0) result=" + r);
            invokeA2dp("disconnect");
            for (int i = 0; i < 16; i++) {
                if (sinkConnState() == BluetoothProfile.STATE_DISCONNECTED) break;
                Thread.sleep(250);
            }
            Log.i(TAG, "EXP BT_POLICY0 state after disconnect=" + sinkConnState());
            boolean ok = invokeA2dp("connect"); // raw — no policy restore first
            Thread.sleep(3000);
            Log.i(TAG, "EXP BT_POLICY0 raw connect invoked=" + ok
                    + " state=" + sinkConnState());
        } catch (Exception e) {
            Log.e(TAG, "EXP BT_POLICY0: " + e);
        }
    }

    // ---- CONDITION SWEEP (v0.10 mandate expansion, Mo 22 Dec 18:31) ----
    // Systematic one-factor-at-a-time search for the exact conditions
    // under which the TV's built-in mic gate opens — "THE CASE" the
    // product will apply automatically in listen windows. Triggered
    // by the EXP_START control command (honoured outside a call, like
    // LOCK_OFF); runs on its own thread under the TEST LOCK. Fixed
    // protocol: ~8 s listen window per condition, one comparable
    // CONDITION line per run (full parameter set + verdict + latency
    // + peak/range profile, judged by the same variance discriminator
    // as the call path: closed = hard peak=1/rms=0 constant; live =
    // chunk peak > 800 OR sample range >= 5). The first condition
    // that opens is re-run 3x consecutively (REPRO lines).
    private volatile boolean expRunning = false;
    private AudioTrack expTrack = null;
    private Thread expWriter = null;
    private volatile boolean expWriterRun = false;

    private void startExpSweep() {
        if (expRunning || inCall) {
            Log.i(TAG, "EXP_START refused expRunning=" + expRunning + " inCall=" + inCall);
            return;
        }
        expRunning = true;
        new Thread(this::expSweep, "callproto-exp").start();
    }

    private static class RecStats {
        int maxPeak = 0; int maxRange = 0; int live = 0; int total = 0; long firstLiveMs = -1;
    }

    private AudioRecord expCreateRec(int src) {
        int min = AudioRecord.getMinBufferSize(RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord ar = new AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 6400));
        Log.i(TAG, "EXP recorder src=" + src + " state=" + ar.getState() + " routed="
                + (ar.getRoutedDevice() != null
                    ? ar.getRoutedDevice().getProductName() + "/" + ar.getRoutedDevice().getType()
                    : "null"));
        try { ar.startRecording(); } catch (Exception e) { Log.e(TAG, "EXP recorder start: " + e); }
        return ar;
    }

    /** Read from ar for durMs, filling stats; t0 = latency reference. */
    private RecStats expCollect(AudioRecord ar, long durMs, long t0) {
        RecStats st = new RecStats();
        byte[] buf = new byte[3200];
        long start = System.currentTimeMillis();
        while (System.currentTimeMillis() - start < durMs) {
            int n;
            try { n = ar.read(buf, 0, buf.length); }
            catch (Exception e) { Log.e(TAG, "EXP read: " + e); break; }
            if (n <= 0) continue;
            int cp = 0, mn = Integer.MAX_VALUE, mx = Integer.MIN_VALUE;
            for (int i = 0; i + 1 < n; i += 2) {
                int v = (short) ((buf[i] & 0xff) | (buf[i + 1] << 8));
                int a = Math.abs(v);
                if (a > cp) cp = a;
                if (v < mn) mn = v;
                if (v > mx) mx = v;
            }
            int range = mx - mn;
            st.total++;
            if (cp > st.maxPeak) st.maxPeak = cp;
            if (range > st.maxRange) st.maxRange = range;
            if (cp > SPEECH_PEAK || range >= 5) {
                st.live++;
                if (st.firstLiveMs < 0) st.firstLiveMs = System.currentTimeMillis() - t0;
            }
        }
        return st;
    }

    private void expReleaseRec(AudioRecord ar) {
        if (ar == null) return;
        try { ar.stop(); } catch (Exception ignored) {}
        try { ar.release(); } catch (Exception ignored) {}
    }

    /** Tone (440 Hz) or silent stream, pinned to speaker or BT sink. */
    private void expToneStart(boolean silent, boolean toBt, int amp) {
        expToneStop();
        int min = AudioTrack.getMinBufferSize(RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(min, 6400))
                .build();
        AudioDeviceInfo dev = findOutput(toBt);
        if (dev != null) { try { t.setPreferredDevice(dev); } catch (Exception ignored) {} }
        t.play();
        expTrack = t;
        expWriterRun = true;
        final boolean sil = silent;
        final int a = amp;
        expWriter = new Thread(() -> {
            byte[] buf = new byte[3200];
            if (!sil) {
                for (int i = 0; i < 1600; i++) {
                    short v = (short) (a * Math.sin(2 * Math.PI * 440 * i / (double) RATE));
                    buf[2 * i] = (byte) (v & 0xff);
                    buf[2 * i + 1] = (byte) ((v >> 8) & 0xff);
                }
            }
            while (expWriterRun) {
                try { t.write(buf, 0, buf.length); } catch (Exception e) { break; }
            }
        }, "callproto-exp-tone");
        expWriter.start();
        Log.i(TAG, "EXP tone start silent=" + sil + " toBt=" + toBt + " amp=" + a + " routed="
                + (t.getRoutedDevice() != null ? devName(t.getRoutedDevice()) : "null"));
    }

    /** track selector: 0=none 1=tone->speaker 2=silent->speaker 3=silent->BT 4=tone->BT */
    private void expTrackStart(int track) {
        switch (track) {
            case 1: expToneStart(false, false, 8000); break;
            case 2: expToneStart(true, false, 0); break;
            case 3: expToneStart(true, true, 0); break;
            case 4: expToneStart(false, true, 2500); break;
            default: break;
        }
    }

    private void expToneStop() {
        expWriterRun = false;
        if (expWriter != null) {
            try { expWriter.join(400); } catch (Exception ignored) {}
            expWriter = null;
        }
        AudioTrack t = expTrack;
        if (t != null) {
            try { t.pause(); t.flush(); } catch (Exception ignored) {}
            try { t.stop(); t.release(); } catch (Exception ignored) {}
            expTrack = null;
        }
    }

    private void expBt(boolean connect) {
        int want = connect ? BluetoothProfile.STATE_CONNECTED : BluetoothProfile.STATE_DISCONNECTED;
        if (sinkConnState() == want) {
            Log.i(TAG, "EXP bt already state=" + want);
            return;
        }
        if (connect) {
            try {
                BluetoothA2dp proxy = a2dpProxy;
                BluetoothDevice dev = sinkDevice();
                if (proxy != null && dev != null) {
                    java.lang.reflect.Method mp = proxy.getClass().getMethod(
                            "setConnectionPolicy", BluetoothDevice.class, int.class);
                    mp.invoke(proxy, dev, 100);
                }
            } catch (Exception e) {
                Log.e(TAG, "EXP bt setConnectionPolicy: " + e);
            }
        }
        invokeA2dp(connect ? "connect" : "disconnect");
        for (int i = 0; i < 28; i++) {
            if (sinkConnState() == want) break;
            try { Thread.sleep(250); } catch (Exception ignored) {}
        }
        Log.i(TAG, "EXP bt connect=" + connect + " state=" + sinkConnState());
    }

    /** comm: 0 = clear/none, 1 = built-in speaker, 2 = BT sink. */
    private void expSetModeComm(int mode, int comm) {
        try { am.setMode(mode); } catch (Exception e) { Log.e(TAG, "EXP setMode: " + e); }
        try {
            if (comm == 0) {
                if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
            } else {
                AudioDeviceInfo d = findCommDevice(comm == 2);
                if (d != null && Build.VERSION.SDK_INT >= 31) {
                    boolean ok = am.setCommunicationDevice(d);
                    Log.i(TAG, "EXP setCommunicationDevice(" + (comm == 2 ? "bt" : "speaker")
                            + ") ok=" + ok);
                } else {
                    Log.i(TAG, "EXP setCommunicationDevice: device not found comm=" + comm);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "EXP setCommunicationDevice: " + e);
        }
        Log.i(TAG, "EXP mode=" + am.getMode() + " commNow=" + commDeviceName().replace(' ', '_'));
    }

    private static class ExpCfg {
        String label; int mode; int comm; boolean bt; int track; int src;
        long settle; boolean recFirst; boolean micCycle; int vol; boolean streamMute; int special;
        long dur = 8000;
        ExpCfg(String label, int mode, int comm, boolean bt, int track, int src,
               long settle, boolean recFirst, boolean micCycle, int vol,
               boolean streamMute, int special) {
            this.label = label; this.mode = mode; this.comm = comm; this.bt = bt;
            this.track = track; this.src = src; this.settle = settle;
            this.recFirst = recFirst; this.micCycle = micCycle; this.vol = vol;
            this.streamMute = streamMute; this.special = special;
        }
        String params() {
            return "mode=" + mode + " comm=" + comm + " bt=" + (bt ? "conn" : "disc")
                    + " track=" + track + " src=" + src + " settle=" + settle
                    + " order=" + (recFirst ? "recFirst" : "modeFirst")
                    + " micCycle=" + micCycle + " vol=" + vol
                    + " streamMute=" + streamMute + " special=" + special
                    + " dur=" + dur;
        }
    }

    /** special=1: recorder created while tone plays, tone stops, same recorder judged. */
    private RecStats expWarmRecorder(ExpCfg c) throws Exception {
        AudioRecord ar = expCreateRec(c.src);
        expCollect(ar, 3000, System.currentTimeMillis()); // during tone — discarded
        expToneStop();
        expSetModeComm(c.mode, c.comm);
        if (c.settle > 0) Thread.sleep(c.settle);
        long t0 = System.currentTimeMillis();
        RecStats st = expCollect(ar, 8000, t0);
        expReleaseRec(ar);
        return st;
    }

    /** special=2: 15 s of speaker playback first (warm DSP state), then the cfg as usual. */
    private RecStats expWarmState(ExpCfg c) throws Exception {
        Thread.sleep(15000); // tone (started by expRunCfg) playing, no recorder
        expToneStop();
        expSetModeComm(c.mode, c.comm);
        if (c.settle > 0) Thread.sleep(c.settle);
        AudioRecord ar = expCreateRec(c.src);
        long t0 = System.currentTimeMillis();
        RecStats st = expCollect(ar, 8000, t0);
        expReleaseRec(ar);
        return st;
    }

    /** special=3: same recorder, verdict on the SECOND consecutive 8 s window. */
    private RecStats expPersistentSecond(ExpCfg c) throws Exception {
        expSetModeComm(c.mode, c.comm);
        if (c.settle > 0) Thread.sleep(c.settle);
        AudioRecord ar = expCreateRec(c.src);
        expCollect(ar, 8000, System.currentTimeMillis()); // window 1 — discarded
        long t0 = System.currentTimeMillis();
        RecStats st = expCollect(ar, 8000, t0);            // window 2 — judged
        expReleaseRec(ar);
        return st;
    }

    private RecStats expRunCfg(ExpCfg c) throws Exception {
        expToneStop();
        if (Build.VERSION.SDK_INT >= 31) {
            try { am.clearCommunicationDevice(); } catch (Exception ignored) {}
        }
        am.setMode(AudioManager.MODE_NORMAL);
        try { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0); }
        catch (Exception ignored) {}
        expBt(c.bt);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, c.vol, 0);
        if (c.streamMute) {
            try { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0); }
            catch (Exception ignored) {}
        }
        Log.i(TAG, "EXP streamMute readback=" + am.isStreamMute(AudioManager.STREAM_MUSIC)
                + " micMute readback=" + am.isMicrophoneMute());
        if (c.track > 0 && c.special != 4) expTrackStart(c.track);
        if (c.micCycle) {
            try {
                am.setMicrophoneMute(true);
                Log.i(TAG, "EXP micMute set true readback=" + am.isMicrophoneMute());
            } catch (Exception e) { Log.e(TAG, "EXP micMute true: " + e); }
            Thread.sleep(300);
            try {
                am.setMicrophoneMute(false);
                Log.i(TAG, "EXP micMute set false readback=" + am.isMicrophoneMute());
            } catch (Exception e) { Log.e(TAG, "EXP micMute false: " + e); }
        }
        if (c.special == 1) return expWarmRecorder(c);
        if (c.special == 2) return expWarmState(c);
        if (c.special == 3) return expPersistentSecond(c);
        if (c.special == 4) return expStreamOrder(c);
        if (c.recFirst) {
            AudioRecord ar = expCreateRec(c.src);
            expSetModeComm(c.mode, c.comm);
            if (c.settle > 0) Thread.sleep(c.settle);
            long t0 = System.currentTimeMillis();
            RecStats st = expCollect(ar, c.dur, t0);
            expReleaseRec(ar);
            return st;
        }
        expSetModeComm(c.mode, c.comm);
        if (c.settle > 0) Thread.sleep(c.settle);
        if (c.special == 6) {
            // Re-apply the stream volume AFTER the route/stream exist,
            // so the BT device's own volume index is non-zero.
            am.setStreamVolume(AudioManager.STREAM_MUSIC, c.vol, 0);
            Log.i(TAG, "EXP vol re-applied after route vol=" + c.vol);
            Thread.sleep(300);
        }
        if (c.special == 7) {
            // Dummy block T01: software mic mute HELD ON for the window.
            try {
                am.setMicrophoneMute(true);
                Log.i(TAG, "EXP micMute HELD true readback=" + am.isMicrophoneMute());
            } catch (Exception e) { Log.e(TAG, "EXP micMute hold: " + e); }
        }
        if (c.special == 8) {
            // Dummy block T02: mic mute explicitly OFF for the window.
            try {
                am.setMicrophoneMute(false);
                Log.i(TAG, "EXP micMute explicit false readback=" + am.isMicrophoneMute());
            } catch (Exception e) { Log.e(TAG, "EXP micMute false: " + e); }
        }
        AudioRecord ar = expCreateRec(c.src);
        long t0 = System.currentTimeMillis();
        RecStats st = expCollect(ar, c.dur, t0);
        expReleaseRec(ar);
        if (c.special == 7) {
            try {
                am.setMicrophoneMute(false);
                Log.i(TAG, "EXP micMute released readback=" + am.isMicrophoneMute());
            } catch (Exception e) { Log.e(TAG, "EXP micMute release: " + e); }
        }
        return st;
    }

    /** Dummy block T06: route requests aimed at the DISCONNECTED sink. */
    private RecStats expDummyBtRequests(ExpCfg c) throws Exception {
        expBt(false);
        AudioDeviceInfo d = findCommDevice(true);
        Log.i(TAG, "EXP DUMMYBT findCommDevice(bt) while disconnected -> "
                + (d == null ? "null (device not exposed)" : devName(d)));
        if (d != null && Build.VERSION.SDK_INT >= 31) {
            try {
                boolean ok = am.setCommunicationDevice(d);
                Log.i(TAG, "EXP DUMMYBT setCommunicationDevice(disconnected bt) ok=" + ok);
            } catch (Exception e) {
                Log.i(TAG, "EXP DUMMYBT setCommunicationDevice exception=" + e);
            }
        }
        AudioDeviceInfo o = findOutput(true);
        Log.i(TAG, "EXP DUMMYBT findOutput(bt) while disconnected -> "
                + (o == null ? "null (device not exposed)" : devName(o)));
        if (o != null) {
            int min = AudioTrack.getMinBufferSize(RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(min, 6400))
                    .build();
            try {
                boolean ok = t.setPreferredDevice(o);
                Log.i(TAG, "EXP DUMMYBT setPreferredDevice(disconnected bt) ok=" + ok
                        + " routed=" + (t.getRoutedDevice() != null
                            ? devName(t.getRoutedDevice()) : "null"));
            } catch (Exception e) {
                Log.i(TAG, "EXP DUMMYBT setPreferredDevice exception=" + e);
            }
            try { t.release(); } catch (Exception ignored) {}
        }
        if (Build.VERSION.SDK_INT >= 31) {
            try { am.clearCommunicationDevice(); } catch (Exception ignored) {}
        }
        expSetModeComm(c.mode, c.comm);
        if (c.settle > 0) Thread.sleep(c.settle);
        AudioRecord ar = expCreateRec(c.src);
        long t0 = System.currentTimeMillis();
        RecStats st = expCollect(ar, c.dur, t0);
        expReleaseRec(ar);
        return st;
    }

    /** Dummy block T07: raw A2DP connect() while disconnected, then listen. */
    private RecStats expDummyBtConnect(ExpCfg c) throws Exception {
        expBt(false);
        boolean ok = invokeA2dp("connect");
        for (int i = 0; i < 24; i++) {
            if (sinkConnState() == BluetoothProfile.STATE_CONNECTED) break;
            Thread.sleep(250);
        }
        Log.i(TAG, "EXP DUMMYBT raw connect invoked=" + ok
                + " resulting sink state=" + sinkConnState());
        expSetModeComm(c.mode, c.comm);
        if (c.settle > 0) Thread.sleep(c.settle);
        AudioRecord ar = expCreateRec(c.src);
        long t0 = System.currentTimeMillis();
        RecStats st = expCollect(ar, c.dur, t0);
        expReleaseRec(ar);
        return st;
    }

    /** Dummy block T08: try to obtain a local A2DP-SINK profile proxy. */
    private String expDummyProfile() {
        String summary;
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            int st = ad.getProfileConnectionState(11); // HEADSET=1 A2DP=2 ... A2DP_SINK=11
            Log.i(TAG, "EXP DUMMYPROFILE getProfileConnectionState(A2DP_SINK=11)=" + st);
            final boolean[] got = {false};
            boolean reg = ad.getProfileProxy(this, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    got[0] = true;
                    Log.i(TAG, "EXP DUMMYPROFILE A2DP_SINK proxy CONNECTED profile=" + profile
                            + " proxy=" + (proxy == null ? "null" : proxy.getClass().getName()));
                    try { ad.closeProfileProxy(11, proxy); } catch (Exception ignored) {}
                }
                @Override public void onServiceDisconnected(int profile) {
                    Log.i(TAG, "EXP DUMMYPROFILE A2DP_SINK proxy DISCONNECTED profile=" + profile);
                }
            }, 11);
            Log.i(TAG, "EXP DUMMYPROFILE getProfileProxy(A2DP_SINK) accepted=" + reg);
            Thread.sleep(3000);
            if (!got[0]) {
                Log.i(TAG, "EXP DUMMYPROFILE A2DP_SINK proxy never connected within 3 s");
            }
            summary = "getProfileConnectionState(11)=" + st
                    + " getProfileProxy accepted=" + reg + " proxyConnected=" + got[0];
        } catch (Exception e) {
            Log.i(TAG, "EXP DUMMYPROFILE exception=" + e);
            summary = "exception=" + e;
        }
        return summary;
    }

    /** Dispatch for sweep rounds 2/3 (bespoke conditions live here). */
    private RecStats expDispatch(ExpCfg c) throws Exception {
        if (c.special == 9) return expDummyBtRequests(c);
        if (c.special == 10) return expDummyBtConnect(c);
        return expRunCfg(c);
    }

    /** special=4: mode set, recorder created, THEN the BT stream starts. */
    private RecStats expStreamOrder(ExpCfg c) throws Exception {
        expSetModeComm(c.mode, c.comm);
        AudioRecord ar = expCreateRec(c.src);
        long t0 = System.currentTimeMillis();
        expTrackStart(c.track);
        if (c.settle > 0) Thread.sleep(c.settle);
        RecStats st = expCollect(ar, c.dur, t0);
        expReleaseRec(ar);
        return st;
    }

    private void expTeardown() {
        try {
            expToneStop();
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
            am.setMode(AudioManager.MODE_NORMAL);
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
        } catch (Exception ignored) {}
    }

    private void expSweep() {
        Log.i(TAG, "EXP_SWEEP begin");
        int savedVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        // Sources: DEFAULT=0 MIC=1 CAMCORDER=5 VOICE_RECOGNITION=6 VOICE_COMMUNICATION=7
        // Modes: NORMAL=0 IN_CALL=2 IN_COMMUNICATION=3. track: 0=released 1=tone 2=silent-open
        java.util.List<ExpCfg> cfgs = new java.util.ArrayList<>();
        cfgs.add(new ExpCfg("C01", 0, 0, true,  0, 6, 500,  false, false, 40, false, 0)); // REF 15:50: BT conn, NORMAL, VR, fresh, settle 500
        cfgs.add(new ExpCfg("C02", 3, 0, true,  0, 6, 500,  false, false, 40, false, 0)); // V2 (comm mode only) + settle 500
        cfgs.add(new ExpCfg("C03", 3, 0, true,  0, 6, 1500, false, false, 40, false, 0)); // V2 + settle 1500
        cfgs.add(new ExpCfg("C04", 3, 0, true,  0, 6, 0,    false, false, 40, false, 0)); // V2 + settle 0
        cfgs.add(new ExpCfg("C05", 3, 0, true,  0, 6, 500,  true,  false, 40, false, 0)); // recorder created BEFORE mode set
        cfgs.add(new ExpCfg("C06", 0, 0, true,  0, 6, 1500, false, false, 40, false, 0)); // NORMAL + settle 1500
        cfgs.add(new ExpCfg("C07", 0, 0, false, 0, 6, 500,  false, false, 40, false, 0)); // BT disconnected, NORMAL (15:22-like)
        cfgs.add(new ExpCfg("C08", 3, 0, false, 0, 6, 500,  false, false, 40, false, 0)); // BT disconnected, COMM
        cfgs.add(new ExpCfg("C09", 3, 1, false, 0, 6, 500,  false, false, 40, false, 0)); // BT disc, COMM, comm=speaker
        cfgs.add(new ExpCfg("C10", 3, 2, true,  0, 6, 500,  false, false, 40, false, 0)); // COMM + comm=BT (V1)
        cfgs.add(new ExpCfg("C11", 3, 1, true,  0, 6, 500,  false, false, 40, false, 0)); // COMM + comm=speaker, BT conn
        cfgs.add(new ExpCfg("C12", 2, 0, true,  0, 6, 500,  false, false, 40, false, 0)); // IN_CALL
        cfgs.add(new ExpCfg("C13", 3, 0, true,  0, 1, 500,  false, false, 40, false, 0)); // src MIC
        cfgs.add(new ExpCfg("C14", 3, 0, true,  0, 7, 500,  false, false, 40, false, 0)); // src VOICE_COMMUNICATION
        cfgs.add(new ExpCfg("C15", 3, 0, true,  0, 0, 500,  false, false, 40, false, 0)); // src DEFAULT
        cfgs.add(new ExpCfg("C16", 3, 0, true,  0, 5, 500,  false, false, 40, false, 0)); // src CAMCORDER
        cfgs.add(new ExpCfg("C17", 0, 0, true,  0, 1, 500,  false, false, 40, false, 0)); // NORMAL + src MIC
        cfgs.add(new ExpCfg("C18", 3, 0, true,  1, 6, 500,  false, false, 40, false, 0)); // tone PLAYING on speakers (control)
        cfgs.add(new ExpCfg("C19", 3, 0, true,  1, 6, 500,  false, false, 0,  false, 0)); // tone playing, stream volume 0
        cfgs.add(new ExpCfg("C20", 3, 0, true,  1, 6, 500,  false, false, 40, true,  0)); // tone playing, stream mute flag
        cfgs.add(new ExpCfg("C21", 3, 0, true,  2, 6, 500,  false, false, 40, false, 0)); // silent track open on speakers
        cfgs.add(new ExpCfg("C22", 3, 0, true,  1, 6, 500,  false, false, 40, false, 1)); // warm recorder across tone-stop
        cfgs.add(new ExpCfg("C23", 3, 0, true,  1, 6, 500,  false, false, 40, false, 2)); // warm state: 15 s playback, then C02
        cfgs.add(new ExpCfg("C24", 3, 0, true,  0, 6, 500,  false, true,  40, false, 0)); // mic-mute cycle, then C02
        cfgs.add(new ExpCfg("C25", 0, 1, true,  0, 6, 500,  false, false, 40, false, 0)); // BT conn NOT routed (comm=speaker)
        cfgs.add(new ExpCfg("C26", 3, 0, true,  0, 6, 500,  false, false, 40, false, 3)); // persistent recorder, 2nd window
        cfgs.add(new ExpCfg("C27", 3, 0, true,  0, 6, 60,   false, false, 40, false, 0)); // gate-run-1 replica (settle ~60)
        ExpCfg winner = null;
        for (ExpCfg c : cfgs) {
            if (!expRunning) break;
            Log.i(TAG, "CONDITION_BEGIN " + c.label);
            try {
                RecStats st = expRunCfg(c);
                boolean open = st.firstLiveMs >= 0;
                Log.i(TAG, "CONDITION " + c.label + " " + c.params()
                        + " verdict=" + (open ? "open" : "closed")
                        + " latency=" + st.firstLiveMs
                        + " maxPeak=" + st.maxPeak + " maxRange=" + st.maxRange
                        + " live=" + st.live + "/" + st.total);
                if (open && winner == null) winner = c;
            } catch (Exception e) {
                Log.e(TAG, "CONDITION " + c.label + " ERROR " + e);
            }
            expTeardown();
            try { Thread.sleep(600); } catch (Exception ignored) {}
        }
        if (winner != null) {
            Log.i(TAG, "EXP winner=" + winner.label + " repro x3");
            for (int i = 1; i <= 3; i++) {
                try {
                    RecStats st = expRunCfg(winner);
                    Log.i(TAG, "REPRO " + i + " " + winner.label
                            + " verdict=" + (st.firstLiveMs >= 0 ? "open" : "closed")
                            + " latency=" + st.firstLiveMs
                            + " maxPeak=" + st.maxPeak + " maxRange=" + st.maxRange
                            + " live=" + st.live + "/" + st.total);
                } catch (Exception e) {
                    Log.e(TAG, "REPRO " + i + " ERROR " + e);
                }
                expTeardown();
                try { Thread.sleep(600); } catch (Exception ignored) {}
            }
        } else {
            Log.i(TAG, "EXP winner=NONE");
        }
        expTeardown();
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVol, 0); } catch (Exception ignored) {}
        expRunning = false;
        Log.i(TAG, "EXP_SWEEP end");
    }

    // ---- CONDITION SWEEP ROUND 2 (EXP2): the ACTIVE-STREAM family ----
    // Round 1 (C01–C27) closed 27/27 with hard digital silence. Its
    // HAL evidence exposed a design gap: with NO playback stream in
    // existence, mode/comm/BT settings never physically re-route
    // anything (no OUT_SPEAKER mute lines inside C02's window at
    // all). Every historical success (15:50, 16:17, v0.9 D/E) had an
    // ACTIVE stream on the output device during listen. Round 2
    // varies exactly that: a live stream (silent or tone) routed to
    // the BT sink while the recorder runs on the built-in mic.
    // track: 3 = silent stream -> BT, 4 = tone stream -> BT.
    private void startExpSweep2() {
        if (expRunning || inCall) {
            Log.i(TAG, "EXP2_START refused expRunning=" + expRunning + " inCall=" + inCall);
            return;
        }
        expRunning = true;
        new Thread(this::expSweep2, "callproto-exp2").start();
    }

    private void expSweep2() {
        Log.i(TAG, "EXP2_SWEEP begin");
        int savedVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        java.util.List<ExpCfg> cfgs = new java.util.ArrayList<>();
        cfgs.add(new ExpCfg("D01", 3, 0, true, 3, 6, 500,  false, false, 40, false, 0)); // V2 + silent stream on BT
        cfgs.add(new ExpCfg("D02", 3, 0, true, 4, 6, 500,  false, false, 40, false, 0)); // V2 + tone stream on BT
        cfgs.add(new ExpCfg("D03", 0, 0, true, 3, 6, 500,  false, false, 40, false, 0)); // NORMAL + silent stream on BT
        cfgs.add(new ExpCfg("D04", 3, 0, true, 3, 6, 1500, false, false, 40, false, 0)); // D01 + settle 1500
        cfgs.add(new ExpCfg("D05", 3, 0, true, 3, 6, 500,  false, false, 40, false, 4)); // recorder BEFORE the BT stream starts
        cfgs.add(new ExpCfg("D06", 3, 2, true, 3, 6, 500,  false, false, 40, false, 0)); // comm=BT + stream on BT
        cfgs.add(new ExpCfg("D07", 3, 0, true, 3, 1, 500,  false, false, 40, false, 0)); // D01 + src MIC
        ExpCfg d08 = new ExpCfg("D08", 3, 0, true, 3, 6, 500, false, false, 40, false, 0);
        d08.dur = 30000; cfgs.add(d08);                                                     // D01 held 30 s
        cfgs.add(new ExpCfg("D09", 3, 0, true, 3, 6, 500,  false, false, 40, false, 6)); // D01 + volume re-applied after route
        ExpCfg winner = null;
        for (ExpCfg c : cfgs) {
            if (!expRunning) break;
            Log.i(TAG, "CONDITION_BEGIN " + c.label);
            try {
                RecStats st = expRunCfg(c);
                boolean open = st.firstLiveMs >= 0;
                Log.i(TAG, "CONDITION " + c.label + " " + c.params()
                        + " verdict=" + (open ? "open" : "closed")
                        + " latency=" + st.firstLiveMs
                        + " maxPeak=" + st.maxPeak + " maxRange=" + st.maxRange
                        + " live=" + st.live + "/" + st.total);
                if (open && winner == null) winner = c;
            } catch (Exception e) {
                Log.e(TAG, "CONDITION " + c.label + " ERROR " + e);
            }
            expTeardown();
            try { Thread.sleep(600); } catch (Exception ignored) {}
        }
        if (winner != null) {
            Log.i(TAG, "EXP2 winner=" + winner.label + " repro x3");
            for (int i = 1; i <= 3; i++) {
                try {
                    RecStats st = expRunCfg(winner);
                    Log.i(TAG, "REPRO " + i + " " + winner.label
                            + " verdict=" + (st.firstLiveMs >= 0 ? "open" : "closed")
                            + " latency=" + st.firstLiveMs
                            + " maxPeak=" + st.maxPeak + " maxRange=" + st.maxRange
                            + " live=" + st.live + "/" + st.total);
                } catch (Exception e) {
                    Log.e(TAG, "REPRO " + i + " ERROR " + e);
                }
                expTeardown();
                try { Thread.sleep(600); } catch (Exception ignored) {}
            }
        } else {
            Log.i(TAG, "EXP2 winner=NONE");
        }
        expTeardown();
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVol, 0); } catch (Exception ignored) {}
        expRunning = false;
        Log.i(TAG, "EXP2_SWEEP end");
    }

    // ---- CONDITION SWEEP ROUND 3 (EXP3): the DUMMY / SOFTWARE-TRICK block ----
    // Mo, 22 Dec 18:56: every software-only manufacture attempt,
    // executed on-device under the sweep protocol, each with its own
    // CONDITION line and measured verdict (or exact failure).
    private void startExpSweep3() {
        if (expRunning || inCall) {
            Log.i(TAG, "EXP3_START refused expRunning=" + expRunning + " inCall=" + inCall);
            return;
        }
        expRunning = true;
        new Thread(this::expSweep3, "callproto-exp3").start();
    }

    private void expSweep3() {
        Log.i(TAG, "EXP3_SWEEP begin");
        int savedVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        java.util.List<ExpCfg> cfgs = new java.util.ArrayList<>();
        cfgs.add(new ExpCfg("T01", 3, 0, true,  0, 6, 500, false, false, 40, false, 7));  // mic mute HELD ON during listen
        cfgs.add(new ExpCfg("T02", 3, 0, true,  0, 6, 500, false, false, 40, false, 8));  // mic mute explicitly OFF (pair of T01)
        cfgs.add(new ExpCfg("T03", 3, 0, true,  2, 6, 500, false, false, 40, false, 0));  // silent track open on speakers (E4b re-run)
        cfgs.add(new ExpCfg("T04", 3, 0, true,  0, 6, 500, false, false, 40, true,  0));  // stream-mute flag, no track
        cfgs.add(new ExpCfg("T05", 3, 0, true,  1, 6, 500, false, false, 0,  false, 0));  // tone playing, stream volume 0
        cfgs.add(new ExpCfg("T06", 3, 0, false, 0, 6, 500, false, false, 40, false, 9));  // route requests at DISCONNECTED sink
        cfgs.add(new ExpCfg("T07", 3, 0, false, 0, 6, 500, false, false, 40, false, 10)); // raw A2DP connect(), then listen
        cfgs.add(new ExpCfg("T08", 0, 0, false, 0, 6, 0,   false, false, 40, false, 11)); // local A2DP-SINK profile attempt
        ExpCfg winner = null;
        for (ExpCfg c : cfgs) {
            if (!expRunning) break;
            Log.i(TAG, "CONDITION_BEGIN " + c.label);
            if (c.special == 11) {
                String detail = expDummyProfile();
                Log.i(TAG, "CONDITION " + c.label + " dummy=local-a2dp-sink-profile"
                        + " verdict=api_result detail=" + detail);
                expTeardown();
                try { Thread.sleep(600); } catch (Exception ignored) {}
                continue;
            }
            try {
                RecStats st = expDispatch(c);
                boolean open = st.firstLiveMs >= 0;
                Log.i(TAG, "CONDITION " + c.label + " " + c.params()
                        + " verdict=" + (open ? "open" : "closed")
                        + " latency=" + st.firstLiveMs
                        + " maxPeak=" + st.maxPeak + " maxRange=" + st.maxRange
                        + " live=" + st.live + "/" + st.total);
                if (open && winner == null) winner = c;
            } catch (Exception e) {
                Log.e(TAG, "CONDITION " + c.label + " ERROR " + e);
            }
            expTeardown();
            try { Thread.sleep(600); } catch (Exception ignored) {}
        }
        // Item 4 of Mo's dummy block: documented, NOT attempted —
        // phantom A2DP registration is not exposed to apps on this
        // production build (Bluetooth stack owns connection state;
        // evaluated and sourced 22 Dec 17:05).
        Log.i(TAG, "CONDITION T09 dummy=phantom-a2dp-registration verdict=NOT_EXECUTABLE"
                + " reason=no app API exists on this production (user) build;"
                + " A2DP connection state is owned by the Bluetooth stack"
                + " and requires a real ACL/profile handshake with a real peer");
        if (winner != null) {
            Log.i(TAG, "EXP3 winner=" + winner.label + " repro x3");
            for (int i = 1; i <= 3; i++) {
                try {
                    RecStats st = expDispatch(winner);
                    Log.i(TAG, "REPRO " + i + " " + winner.label
                            + " verdict=" + (st.firstLiveMs >= 0 ? "open" : "closed")
                            + " latency=" + st.firstLiveMs
                            + " maxPeak=" + st.maxPeak + " maxRange=" + st.maxRange
                            + " live=" + st.live + "/" + st.total);
                } catch (Exception e) {
                    Log.e(TAG, "REPRO " + i + " ERROR " + e);
                }
                expTeardown();
                try { Thread.sleep(600); } catch (Exception ignored) {}
            }
        } else {
            Log.i(TAG, "EXP3 winner=NONE");
        }
        expTeardown();
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVol, 0); } catch (Exception ignored) {}
        expRunning = false;
        Log.i(TAG, "EXP3_SWEEP end");
    }
}
