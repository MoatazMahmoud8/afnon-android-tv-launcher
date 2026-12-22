package com.jsm.callprotomic;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * Room-mic endpoint UI (Track A, v0.12-mic).
 *
 * Pairing pattern copied from the phone app: TV IP + pairing key are
 * shown ONCE, saved to SharedPreferences after the first successful
 * connect, and hidden forever after; an auth rejection un-pairs.
 * (Prototype scaffolding: the activity also accepts tv_ip / pair_key
 * intent extras and saves them — used by the test harness to pair
 * without typing on a TV screen.)
 *
 * The screen is deliberately plain and loud about state:
 *   غير متصل            (grey)
 *   متصل — واقف          (dark green)
 *   بيبث دلوقتي          (RED background — an open mic is always
 *                         unmistakably visible, Mo's standing rule)
 * plus a live level meter (last chunk peak) for placement testing.
 */
public class MainActivity extends Activity {
    EditText ipEt, keyEt;
    TextView status, level;
    ProgressBar meter;
    LinearLayout root;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private SharedPreferences prefs() {
        return getSharedPreferences(MicService.PREFS, MODE_PRIVATE);
    }

    private boolean paired() {
        String k = prefs().getString(MicService.PREF_KEY, null);
        return k != null && !k.isEmpty();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String st = MicService.state;
            if (MicService.authFailed) {
                status.setText("الرمز اتغير — اكتب الرمز الجديد من شاشة التلفزيون");
                root.setBackgroundColor(Color.WHITE);
                ipEt.setVisibility(View.VISIBLE);
                keyEt.setVisibility(View.VISIBLE);
            } else if ("streaming".equals(st)) {
                status.setText("مايك الأوضة\n🔴 بيبث دلوقتي");
                root.setBackgroundColor(Color.rgb(200, 30, 30));
                status.setTextColor(Color.WHITE);
            } else if ("idle".equals(st)) {
                status.setText("مايك الأوضة\nمتصل — واقف");
                root.setBackgroundColor(Color.rgb(20, 80, 40));
                status.setTextColor(Color.WHITE);
            } else {
                status.setText("مايك الأوضة\nغير متصل");
                root.setBackgroundColor(Color.rgb(60, 60, 60));
                status.setTextColor(Color.WHITE);
            }
            int p = MicService.lastPeak;
            meter.setProgress(p);
            level.setText("مستوى الصوت: " + p + " / 32767");
            level.setTextColor(Color.WHITE);
            ui.postDelayed(this, 200);
        }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Prototype scaffolding: seed pairing from intent extras.
        Intent in = getIntent();
        if (in != null && in.hasExtra("tv_ip") && in.hasExtra("pair_key")) {
            prefs().edit()
                    .putString(MicService.PREF_IP, in.getStringExtra("tv_ip"))
                    .putString(MicService.PREF_KEY, in.getStringExtra("pair_key"))
                    .apply();
            MicService.authFailed = false;
        }

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 48);
        root.setGravity(Gravity.CENTER);

        status = new TextView(this);
        status.setTextSize(40);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        meter = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        meter.setMax(32767);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 60);
        mp.setMargins(0, 48, 0, 8);
        root.addView(meter, mp);
        level = new TextView(this);
        level.setTextSize(22);
        level.setGravity(Gravity.CENTER);
        root.addView(level);

        boolean isPaired = paired();
        ipEt = new EditText(this);
        ipEt.setHint("عنوان التلفزيون");
        ipEt.setText(prefs().getString(MicService.PREF_IP, "192.168.86.187"));
        ipEt.setTextSize(22);
        ipEt.setVisibility(isPaired ? View.GONE : View.VISIBLE);
        root.addView(ipEt);
        keyEt = new EditText(this);
        keyEt.setHint("رمز الاقتران من شاشة التلفزيون — مرة واحدة بس");
        keyEt.setTextSize(22);
        keyEt.setVisibility(isPaired ? View.GONE : View.VISIBLE);
        root.addView(keyEt);
        Button pairBtn = new Button(this);
        pairBtn.setText("اقتران");
        pairBtn.setTextSize(24);
        pairBtn.setVisibility(isPaired ? View.GONE : View.VISIBLE);
        root.addView(pairBtn);
        pairBtn.setOnClickListener(v -> {
            String ip = ipEt.getText().toString().trim();
            String key = keyEt.getText().toString().trim();
            if (ip.isEmpty() || key.isEmpty()) return;
            prefs().edit().putString(MicService.PREF_IP, ip)
                    .putString(MicService.PREF_KEY, key).apply();
            MicService.authFailed = false;
            ipEt.setVisibility(View.GONE);
            keyEt.setVisibility(View.GONE);
            pairBtn.setVisibility(View.GONE);
            startService(new Intent(this, MicService.class));
        });

        setContentView(root);
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);
        }
        startService(new Intent(this, MicService.class));
        ui.post(tick);
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(tick);
        super.onDestroy();
    }
}
