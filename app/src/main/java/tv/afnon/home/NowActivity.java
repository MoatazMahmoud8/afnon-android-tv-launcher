package tv.afnon.home;

import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;

/**
 * The call to prayer (design/Home.dc.html, mode "now"): over whatever was on, the arch, حي على الصلاة, the prayer
 * and its time, and the adhan, which starts by itself (Settings → Adhan). The focused button stops or plays it
 * again; Back or Dismiss closes, and so does leaving the screen — except a call the alarm opened, which leaving
 * no longer ends (build-14: the sleep pause of a half-woken TV stopped it, and it finished itself before it
 * could sound). It closes by itself 1, 5 or 10 minutes after it opens, or when the adhan ends (Settings →
 * Reminders → Close the call screen; 10 minutes by default). It runs in its own task, so closing returns to
 * the app that was playing; a call the alarm opened also puts the TV back as it found it (CallRestore).
 */
public class NowActivity extends Screen {

    /** A muted TV (or one at 0) still calls the adhan, at this volume on the TV's own 0–100 scale. */
    private static final int MUTED_VOLUME = 13;

    private int prayer;
    private Date time;
    private FocusTile playButton, dismissButton;
    private TextView playLabel;
    /** After the adhan: the iqama countdown, then the adhkar (Settings → Reminders → Iqama). */
    private LinearLayout col;
    private TextView phaseText, adhkarTitle, adhkarText, adhkarEn;
    private static final int PHASE_NONE = 0, PHASE_IQAMA = 1, PHASE_ADHKAR = 2;
    private int phase = PHASE_NONE;
    private long phaseEnd, adhkarStart;
    private int adhkarShown = -1;

    /** The after-prayer adhkar, as commonly transmitted: Arabic, then English. One page every 30 seconds. */
    private static final String[][] ADHKAR = {
        {"أَسْتَغْفِرُ اللَّهَ، أَسْتَغْفِرُ اللَّهَ، أَسْتَغْفِرُ اللَّهَ",
         "I seek Allah's forgiveness — three times."},
        {"اللَّهُمَّ أَنْتَ السَّلَامُ وَمِنْكَ السَّلَامُ، تَبَارَكْتَ يَا ذَا الْجَلَالِ وَالْإِكْرَامِ",
         "O Allah, You are Peace and from You comes all peace. Blessed are You, O Owner of majesty and honour."},
        {"اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَّهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ ۗ مَن ذَا الَّذِي يَشْفَعُ عِندَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِّنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ الْعَلِيُّ الْعَظِيمُ",
         "Allah — there is no deity except Him, the Ever-Living, the Sustainer of existence. Neither drowsiness overtakes Him nor sleep. To Him belongs whatever is in the heavens and whatever is on the earth. Who can intercede with Him except by His permission? He knows what is before them and what will be after them, and they encompass not a thing of His knowledge except for what He wills. His Kursi extends over the heavens and the earth, and their preservation tires Him not. And He is the Most High, the Most Great. (Ayat al-Kursi, 2:255)"},
        {"لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، اللَّهُمَّ لَا مَانِعَ لِمَا أَعْطَيْتَ، وَلَا مُعْطِيَ لِمَا مَنَعْتَ، وَلَا يَنْفَعُ ذَا الْجَدِّ مِنْكَ الْجَدُّ",
         "There is no god but Allah alone, with no partner. His is the dominion and His is the praise, and He is over all things capable. O Allah, none can withhold what You give, none can give what You withhold, and the fortune of the fortunate avails nothing against You."},
        {"سُبْحَانَ اللَّهِ (٣٣)، وَالْحَمْدُ لِلَّهِ (٣٣)، وَاللَّهُ أَكْبَرُ (٣٣)",
         "Glory be to Allah (33 times), praise be to Allah (33 times), Allah is the Greatest (33 times)."},
    };
    private MediaPlayer player;
    private AudioFocusRequest focus;
    /** The volume to put back when the adhan ends, or -1 if the TV wasn't muted and nothing was changed. */
    private int restoreVolume = -1;
    /** The volume the alarm that woke the TV asked this call to play at ("wake_volume"), or -1 to leave it. */
    private int wakeVolume = -1;
    private boolean restoreMute;
    private boolean started;

    /** Held from onCreate to onDestroy, so the processor stays up for the whole call (build-14). */
    private PowerManager.WakeLock cpuLock;
    /** Opened by the standby alarm (AdhanReceiver), not by hand: it carries how the TV was found. */
    private boolean alarmCall;
    /** How the alarm found the TV: off, and whether something was playing (CallRestore). */
    private boolean wasOff, wasPlaying;
    /** The adhan has actually begun to play, and the call has run its course (or was stopped by hand). */
    private boolean adhanStarted, callDone;
    /** The put-back (CallRestore.back) has run for this call. */
    private boolean endHandled;
    /** The adhan player has had its one retry after an error (build-15); it is never retried twice. */
    private boolean adhanRetried;
    /** The one retry of a failed adhan, a moment after its error (build-15); see startAdhan. */
    private final Runnable adhanRetry = () -> {
        if (isFinishing()) return;
        startAdhan();
    };

    private final Runnable autoClose = this::finish;

    /**
     * The wake treatment (build-14): shown over the keyguard with the screen turned on and kept on, and
     * a wake lock held for the whole call. Build-13 leaned on the receiver's deprecated screen wake
     * lock, which never lit this TCL's panel: the sleeping set paused the call screen within a moment
     * and it finished itself, unheard.
     */
    @Override
    protected void onCreate(Bundle state) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null) {
            cpuLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "afnon:call");
            cpuLock.acquire();
        }
        super.onCreate(state);
    }

    @Override
    void build() {
        prayer = getIntent().getIntExtra("prayer", PrayerDay.DHUHR);
        wakeVolume = getIntent().getIntExtra("wake_volume", -1);
        boolean[] found = CallRestore.found(this, "call");
        alarmCall = found != null;
        if (found != null) {
            wasOff = found[0];
            wasPlaying = found[1];
        }
        time = new Date(getIntent().getLongExtra("time", System.currentTimeMillis()));
        readClockFormat();
        newRoot();
        root.setBackgroundColor(Tokens.SCRIM);

        ArchView frame = new ArchView(this);
        frame.setState(ArchView.APPROACHING);
        place(frame, 600, 110, 720, 900);

        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);

        TextView verse = text(sacred, 54, Tokens.GOLD_400);
        verse.setText("حَيَّ عَلَى الصَّلَاةِ");
        verse.setTextDirection(View.TEXT_DIRECTION_RTL);
        TextView label = caps(text(ui400, 22, Tokens.MIST_400));
        label.setText(t.nowLabel());
        String[] names = t.prayerNames();
        if (prayer == PrayerDay.DHUHR && new PrayerDay(this, time).friday) names[PrayerDay.DHUHR] = t.jumuah();
        TextView name = text(displayBold, 128, Tokens.PLASTER_100);
        name.setText(names[prayer]);
        TextView when = text(numbers, 64, Tokens.GOLD_400);
        when.setText(displayTime(time, 0.5f));
        when.setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        for (TextView v : new TextView[] {verse, label, name, when}) {
            v.setGravity(Gravity.CENTER_HORIZONTAL);
            col.addView(v, new LinearLayout.LayoutParams(-2, -2));
        }
        lineHeight(verse, 1.4f);
        ((LinearLayout.LayoutParams) label.getLayoutParams()).topMargin = Ui.ipx(32);
        lineHeight(name, 1.1f);
        lineHeight(when, 1.2f);

        playButton = pill(Tokens.GOLD_400, 0);
        playLabel = (TextView) playButton.getChildAt(0);
        playButton.setOnClickListener(v -> {
            if (player != null) stopAdhan();
            else startAdhan();
            // Stopped by hand (or failed to start), the call itself is done; played again, it is not.
            callDone = player == null;
            // Stopped by hand, the adhan has ended: the iqama countdown takes over when it is on; otherwise
            // "when the adhan ends" — the silent close, or the played-again adhan's own end.
            if (player == null && phase == PHASE_NONE && Prefs.iqamaMinutes(this) > 0) startIqama();
            else if (Prefs.callCloseMinutes(this) == 0) scheduleClose();
        });
        dismissButton = pill(0, 2);
        ((TextView) dismissButton.getChildAt(0)).setText(t.dismiss());
        dismissButton.setOnClickListener(v -> finish());
        float r = FocusTile.REACH;
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.ipx(420 + 2 * r), Ui.ipx(76 + 2 * r));
        plp.topMargin = Ui.ipx(36 - r);
        col.addView(playButton, plp);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.ipx(420 + 2 * r), Ui.ipx(76 + 2 * r));
        dlp.topMargin = Ui.ipx(18 - 2 * r);
        col.addView(dismissButton, dlp);

        TextView hint = text(ui400, 22, Tokens.MIST_400);
        hint.setText(t.nowHint(Prefs.callCloseMinutes(this)));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = Ui.ipx(20 - r);
        col.addView(hint, hlp);

        place(col, 640, 230, 640, ViewGroup.LayoutParams.WRAP_CONTENT);

        // The iqama countdown under the column, and the adhkar pages over the whole screen; all hidden until
        // the adhan ends. The dismiss button stays: Back or Dismiss leaves at any point.
        phaseText = caps(text(ui500, 34, Tokens.GOLD_400));
        phaseText.setGravity(Gravity.CENTER_HORIZONTAL);
        phaseText.setVisibility(View.GONE);
        place(phaseText, 560, 908, 800, ViewGroup.LayoutParams.WRAP_CONTENT);
        adhkarTitle = caps(text(ui500, 30, Tokens.GOLD_400));
        adhkarTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        adhkarTitle.setText(t.adhkarTitle());
        adhkarTitle.setVisibility(View.GONE);
        place(adhkarTitle, 560, 190, 800, ViewGroup.LayoutParams.WRAP_CONTENT);
        adhkarText = text(sacred, 46, Tokens.PLASTER_100);
        adhkarText.setGravity(Gravity.CENTER_HORIZONTAL);
        adhkarText.setTextDirection(View.TEXT_DIRECTION_RTL);
        adhkarText.setVisibility(View.GONE);
        place(adhkarText, 260, 300, 1400, ViewGroup.LayoutParams.WRAP_CONTENT);
        lineHeight(adhkarText, 1.6f);
        adhkarEn = text(ui400, 27, Tokens.MIST_400);
        adhkarEn.setGravity(Gravity.CENTER_HORIZONTAL);
        adhkarEn.setVisibility(View.GONE);
        place(adhkarEn, 360, 720, 1200, ViewGroup.LayoutParams.WRAP_CONTENT);
        lineHeight(adhkarEn, 1.4f);

        setContentView(root);
        updatePlayLabel();
        playButton.requestFocus();

        if (!started) {
            started = true;
            if (Prefs.adhan(this)) startAdhan();
            scheduleClose();
        }
    }

    /**
     * The auto-close from Settings: so many minutes after the screen opened, or as the adhan ends (the player's
     * completion closes it); with no adhan playing then, after {@link Tokens#MOTION_CALL_SILENT_DISMISS_MS}.
     */
    private void scheduleClose() {
        tick.removeCallbacks(autoClose);
        int minutes = Prefs.callCloseMinutes(this);
        if (minutes > 0) tick.postDelayed(autoClose, minutes * 60_000L);
        else if (player == null) tick.postDelayed(autoClose, Tokens.MOTION_CALL_SILENT_DISMISS_MS);
    }

    /** A 420×76 pill: gold when focused; at rest the given fill, or a soft outline. */
    private FocusTile pill(int restFill, float border) {
        FocusTile b = new FocusTile(this, 38);
        b.setRest(restFill == 0 ? 0 : Tokens.LAPIS_800, Tokens.LINE_SOFT, border);
        TextView v = text(ui500, 28, Tokens.PLASTER_100);
        v.setGravity(Gravity.CENTER);
        b.addView(v, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> v.setTextColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        return b;
    }

    /** See-through over what was playing, by day or night: its dimmed ground is the scrim token. */
    @Override
    int nightTheme() {
        return 0;
    }

    @Override
    void onTick() {
        // The iqama countdown and the adhkar pages; without them nothing counts down here (the auto-close
        // is its own timer).
        if (phase == PHASE_IQAMA) {
            long left = phaseEnd - System.currentTimeMillis();
            if (left <= 0) {
                startAdhkar();
                return;
            }
            long secs = (left + 999) / 1000;
            phaseText.setText(t.d(t.iqamaIn() + " " + String.format(java.util.Locale.ROOT, "%d:%02d", secs / 60, secs % 60)));
        } else if (phase == PHASE_ADHKAR) {
            int idx = (int) ((System.currentTimeMillis() - adhkarStart) / 30_000);
            if (idx >= ADHKAR.length) {
                finish();
                return;
            }
            if (idx != adhkarShown) {
                adhkarShown = idx;
                adhkarText.setText(ADHKAR[idx][0]);
                adhkarEn.setText(ADHKAR[idx][1]);
            }
        }
    }

    /** The adhan ended (or was stopped): the iqama countdown when it is on, else the screen's usual close. */
    private void afterAdhan() {
        if (phase == PHASE_NONE && Prefs.iqamaMinutes(this) > 0) {
            startIqama();
            return;
        }
        if (Prefs.callCloseMinutes(this) == 0) finish();
    }

    private void startIqama() {
        phase = PHASE_IQAMA;
        tick.removeCallbacks(autoClose);
        phaseEnd = time.getTime() + Prefs.iqamaMinutes(this) * 60_000L;
        playButton.setVisibility(View.GONE);
        phaseText.setVisibility(View.VISIBLE);
        onTick();
    }

    private void startAdhkar() {
        phase = PHASE_ADHKAR;
        adhkarStart = System.currentTimeMillis();
        adhkarShown = -1;
        col.setVisibility(View.GONE);
        phaseText.setVisibility(View.GONE);
        adhkarTitle.setVisibility(View.VISIBLE);
        adhkarText.setVisibility(View.VISIBLE);
        adhkarEn.setVisibility(View.VISIBLE);
        onTick();
    }

    // ---------------------------------------------------------------- adhan

    private void startAdhan() {
        tick.removeCallbacks(adhanRetry);
        stopAdhan();
        AudioManager am = getSystemService(AudioManager.class);
        // Takes the sound from the video underneath: the focus request pauses a player that listens
        // for its loss, and pausePlaying tells a session-owning player directly (build-16, defect 95).
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .build();
        if (am != null) {
            am.requestAudioFocus(focus);
            pausePlaying(am);
            unmuteForAdhan(am);
        }
        player = Adhans.play(this, Prefs.voice(this, prayer == PrayerDay.FAJR));
        adhanStarted = player != null;
        callDone = false;
        if (player != null) {
            player.setOnCompletionListener(mp -> {
                callDone = true;
                stopAdhan();
                afterAdhan();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                // An error is not the adhan's end (build-15): on this firmware the player dies
                // seconds in, and with no error listener the framework passed the error to the
                // completion listener, so the call was marked done and a following stop finished
                // the screen, unheard. Consume the error, and try once more with a fresh player;
                // a second failure ends the call the way a completion would.
                Log.e("AfnonAdhan", "player error what=" + what + " extra=" + extra);
                if (!adhanRetried) {
                    adhanRetried = true;
                    stopAdhan();
                    tick.postDelayed(adhanRetry, 1500);
                } else {
                    callDone = true;
                    stopAdhan();
                    afterAdhan();
                }
                return true;
            });
        }
        updatePlayLabel();
    }

    private void stopAdhan() {
        Adhans.stop(player);
        player = null;
        AudioManager am = getSystemService(AudioManager.class);
        if (am != null && focus != null) am.abandonAudioFocusRequest(focus);
        focus = null;
        if (am != null) restoreAfterAdhan(am);
        updatePlayLabel();
    }

    /**
     * The explicit pause (build-16, defect 95): taking transient focus only *asks* — a player pauses
     * if it listens for the loss, as SmartTube does. A player that owns a media session but does not
     * listen is told directly here; the matching play is CallRestore's, sent when the call closes.
     * A player with neither a session nor a listener (Smarters Player Lite, 25 Dec 2026) cannot be
     * paused by anything an app may send — it plays on under the call, and no code here pretends
     * otherwise. Sent only while something is actually playing.
     */
    private void pausePlaying(AudioManager am) {
        if (!am.isMusicActive()) return;
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE));
    }

    /** Muted or at 0: unmute and set {@link #MUTED_VOLUME}, remembering how it was. Otherwise leave the volume alone. */
    private void unmuteForAdhan(AudioManager am) {
        int stream = AudioManager.STREAM_MUSIC;
        boolean muted = am.isStreamMute(stream);
        int volume = am.getStreamVolume(stream);
        // Woken by the alarm for this call (AdhanReceiver): the quiet volume, whatever the TV was at, and
        // back to it afterwards — a Fajr call never starts the house awake.
        if (wakeVolume >= 0) {
            restoreVolume = volume;
            restoreMute = muted;
            if (muted) am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0);
            am.setStreamVolume(stream, Math.min(wakeVolume, am.getStreamMaxVolume(stream)), 0);
            return;
        }
        if (!muted && volume > 0) return;
        restoreVolume = volume;
        restoreMute = muted;
        if (muted) am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0);
        am.setStreamVolume(stream, Math.min(MUTED_VOLUME, am.getStreamMaxVolume(stream)), 0);
    }

    /** The adhan ended, was stopped or the screen closed: back to the volume and mute it had. */
    private void restoreAfterAdhan(AudioManager am) {
        if (restoreVolume < 0) return;
        int stream = AudioManager.STREAM_MUSIC;
        am.setStreamVolume(stream, restoreVolume, 0);
        if (restoreMute) am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0);
        restoreVolume = -1;
    }

    private void updatePlayLabel() {
        if (playLabel != null) playLabel.setText(player != null ? t.stop() : t.play());
    }

    // ---------------------------------------------------------------- keys and lifetime

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) finish();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) (k == KeyEvent.KEYCODE_DPAD_UP ? playButton : dismissButton).requestFocus();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        return super.dispatchKeyEvent(e);
    }

    /**
     * Leaving the screen (Home, another app) ends the call: no adhan playing behind something else.
     * A call the alarm opened is the exception, and (build-15) it never finishes from here at all: it
     * ends only by Back or Dismiss, by the auto-close timer, or by running its full course (the
     * adhan, the iqama countdown, the adhkar). A transient stop — the pause a half-woken TV deals a
     * screen, another screen passing over — must never kill it, not even after the adhan has ended:
     * the put-back (CallRestore.back) runs in onDestroy and must happen at the call's proper end, not
     * when the firmware happens to stop the screen. Build-14 still let a call marked done finish
     * here, and a player error had marked the standby call done, so it died on the pause after all.
     */
    @Override
    protected void onStop() {
        super.onStop();
        if (isChangingConfigurations()) return;
        if (!alarmCall) finish();
    }

    @Override
    protected void onDestroy() {
        tick.removeCallbacks(autoClose);
        tick.removeCallbacks(adhanRetry);
        stopAdhan();
        if (cpuLock != null && cpuLock.isHeld()) cpuLock.release();
        cpuLock = null;
        // A call the alarm opened puts the TV back as it found it (build-14, CallRestore): asleep
        // again if the call woke it, the interrupted video playing again if it did not.
        if (alarmCall && !endHandled) {
            endHandled = true;
            CallRestore.back(this, "call", wasOff, wasPlaying);
        }
        super.onDestroy();
    }
}
