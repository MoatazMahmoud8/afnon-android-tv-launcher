package com.jsm.mictest3;

import android.app.Activity;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;

/**
 * E3 dual-recorder test (23 Dec 2026).
 * While a source-6 recorder (rec1) holds the AudioBridgeX bridge open,
 * does a SECOND recorder pinned to the Built-In Mic device hear the room?
 *   Phase 1: rec2 = MIC source + setPreferredDevice(built-in mic)
 *   Phase 2: rec2 = VOICE_RECOGNITION source + setPreferredDevice(built-in mic)
 * Each recorder drains to its own PCM file; routed devices are logged
 * after start (did rec2 stay on the built-in mic or get migrated?).
 */
public class MainActivity extends Activity {
    static final String TAG = "MicTest3";
    static final int RATE = 16000;
    static final long PHASE_MS = 25000;

    TextView tv;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        tv = new TextView(this);
        tv.setText("MicTest3 running…");
        tv.setTextSize(28);
        setContentView(tv);
        new Thread(this::runTest, "mictest3").start();
    }

    private AudioDeviceInfo findBuiltinMic() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioDeviceInfo best = null;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            Log.i(TAG, "INPUT id=" + d.getId() + " type=" + d.getType()
                    + " name=" + d.getProductName() + " addr=" + d.getAddress());
            if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC) best = d;
        }
        return best;
    }

    private static class Rec implements Runnable {
        final AudioRecord ar;
        final File file;
        volatile boolean run = true;
        Rec(AudioRecord ar, File file) { this.ar = ar; this.file = file; }
        @Override public void run() {
            byte[] buf = new byte[3200];
            try (FileOutputStream fos = new FileOutputStream(file)) {
                while (run) {
                    int n = ar.read(buf, 0, buf.length);
                    if (n > 0) fos.write(buf, 0, n);
                }
            } catch (Exception e) {
                Log.e(TAG, "drain " + file.getName() + ": " + e);
            }
        }
    }

    private AudioRecord makeRec(int source, AudioDeviceInfo pref, String label) {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord ar = new AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 8192));
        if (pref != null) {
            boolean ok = ar.setPreferredDevice(pref);
            Log.i(TAG, label + " setPreferredDevice(builtin id=" + pref.getId() + ") -> " + ok);
        }
        ar.startRecording();
        AudioDeviceInfo rd = ar.getRoutedDevice();
        Log.i(TAG, label + " STARTED state=" + ar.getState() + " routed="
                + (rd == null ? "null" : ("id=" + rd.getId() + " type=" + rd.getType()
                    + " name=" + rd.getProductName() + " addr=" + rd.getAddress())));
        return ar;
    }

    private void phase(int phaseNo, int rec2Source, AudioDeviceInfo builtin) throws Exception {
        File dir = getExternalFilesDir(null);
        Log.i(TAG, "PHASE " + phaseNo + " begin rec2Source=" + rec2Source + " t=" + System.currentTimeMillis());
        AudioRecord rec1 = makeRec(MediaRecorder.AudioSource.VOICE_RECOGNITION, null, "rec1(src6)");
        Thread.sleep(1200); // let rec1's config-add register the bridge first
        AudioRecord rec2 = makeRec(rec2Source, builtin, "rec2(phase" + phaseNo + ")");
        Rec d1 = new Rec(rec1, new File(dir, "rec1-p" + phaseNo + ".pcm"));
        Rec d2 = new Rec(rec2, new File(dir, "rec2-p" + phaseNo + ".pcm"));
        Thread t1 = new Thread(d1), t2 = new Thread(d2);
        t1.start(); t2.start();
        Thread.sleep(PHASE_MS);
        d1.run = false; d2.run = false;
        try { rec2.stop(); } catch (Exception ignored) {}
        try { rec1.stop(); } catch (Exception ignored) {}
        t1.join(800); t2.join(800);
        rec1.release(); rec2.release();
        Log.i(TAG, "PHASE " + phaseNo + " end");
    }

    private void runTest() {
        try {
            AudioDeviceInfo builtin = findBuiltinMic();
            Log.i(TAG, "builtin mic = " + (builtin == null ? "NOT FOUND"
                    : ("id=" + builtin.getId() + " name=" + builtin.getProductName())));
            phase(1, MediaRecorder.AudioSource.MIC, builtin);
            Thread.sleep(3000);
            phase(2, MediaRecorder.AudioSource.VOICE_RECOGNITION, builtin);
            Log.i(TAG, "ALL DONE");
            runOnUiThread(() -> tv.setText("MicTest3 DONE"));
        } catch (Exception e) {
            Log.e(TAG, "runTest: " + e);
        }
    }
}
