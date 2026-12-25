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
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Friday's Surat al-Kahf (Settings → Reminders &amp; adhan → Surat al-Kahf on Friday morning): opened by
 * {@link AdhanReceiver} at 8 on Friday, waking the TV when it is off, and plays the whole surah from
 * {@link #DEFAULT_URL} — or the "kahf_url" setting that replaces it — at the gentle volume the alarm
 * brought ("wake_volume": {@link AdhanScheduler#KAHF_VOLUME}), putting the volume back when it ends. The
 * focused button stops or plays it again; Back or Dismiss closes, and so does leaving the screen. When it
 * ends it also puts the TV back as the alarm found it (build-14, CallRestore), like the call screen.
 */
public class KahfActivity extends Screen {

    /** Mishary Rashid Alafasy's complete Surat al-Kahf (33½ minutes at 128 kbps), hosted by QuranicAudio. */
    static final String DEFAULT_URL = "https://download.quranicaudio.com/quran/mishaari_raashid_al_3afaasee/018.mp3";

    private MediaPlayer player;
    private AudioFocusRequest focus;
    private FocusTile playButton, dismissButton;
    private TextView playLabel;
    /** The volume to put back when the surah ends, or -1 while nothing was changed. */
    private int restoreVolume = -1;
    private boolean restoreMute;
    private int wakeVolume = AdhanScheduler.KAHF_VOLUME;
    private boolean started;

    /** Held from onCreate to onDestroy, as the call screen's (build-14). */
    private PowerManager.WakeLock cpuLock;
    /** How the alarm found the TV: off, and whether something was playing (CallRestore). */
    private boolean wasOff, wasPlaying;
    /** The surah has actually begun to play (its prepare finished). */
    private boolean surahStarted;
    /** The put-back (CallRestore.back) has run. */
    private boolean endHandled;
    /** The surah player has had its one retry after an error (build-15); it is never retried twice. */
    private boolean surahRetried;
    /** The one retry of a failed surah, a moment after its error (build-15); see startSurah. */
    private final Runnable surahRetry = () -> {
        if (isFinishing()) return;
        startSurah();
    };

    /**
     * The wake treatment, the call screen's own (build-14): shown over the keyguard with the screen
     * turned on and kept on, and a wake lock held while the surah plays — the receiver's deprecated
     * screen wake lock never lit this TCL's panel, and a stopped screen finished itself unheard.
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
            cpuLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "afnon:kahf");
            cpuLock.acquire();
        }
        super.onCreate(state);
    }

    @Override
    void build() {
        wakeVolume = getIntent().getIntExtra("wake_volume", AdhanScheduler.KAHF_VOLUME);
        boolean[] found = CallRestore.found(this, "kahf");
        if (found != null) {
            wasOff = found[0];
            wasPlaying = found[1];
        }
        readClockFormat();
        newRoot();
        root.setBackgroundColor(Tokens.SCRIM);

        ArchView frame = new ArchView(this);
        frame.setState(ArchView.APPROACHING);
        place(frame, 600, 110, 720, 900);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);

        TextView verse = text(sacred, 54, Tokens.GOLD_400);
        verse.setText("سُورَةُ الْكَهْفِ");
        verse.setTextDirection(android.view.View.TEXT_DIRECTION_RTL);
        TextView label = caps(text(ui400, 22, Tokens.MIST_400));
        label.setText(t.kahfRow());
        TextView name = text(displayBold, 110, Tokens.PLASTER_100);
        name.setText(t.kahfTitle());
        TextView reciter = text(ui400, 30, Tokens.GOLD_400);
        reciter.setText(t.kahfReciter());
        for (TextView v : new TextView[] {verse, label, name, reciter}) {
            v.setGravity(Gravity.CENTER_HORIZONTAL);
            col.addView(v, new LinearLayout.LayoutParams(-2, -2));
        }
        lineHeight(verse, 1.4f);
        ((LinearLayout.LayoutParams) label.getLayoutParams()).topMargin = Ui.ipx(32);
        lineHeight(name, 1.1f);
        ((LinearLayout.LayoutParams) reciter.getLayoutParams()).topMargin = Ui.ipx(16);

        playButton = pill(Tokens.GOLD_400, 0);
        playLabel = (TextView) playButton.getChildAt(0);
        playButton.setOnClickListener(v -> {
            if (player != null) stopSurah();
            else startSurah();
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

        place(col, 640, 260, 640, ViewGroup.LayoutParams.WRAP_CONTENT);
        setContentView(root);
        updatePlayLabel();
        playButton.requestFocus();

        if (!started) {
            started = true;
            startSurah();
        }
    }

    /** A 420×76 pill, as the call screen's (NowActivity). */
    private FocusTile pill(int restFill, float border) {
        FocusTile b = new FocusTile(this, 38);
        b.setRest(restFill == 0 ? 0 : Tokens.LAPIS_800, Tokens.LINE_SOFT, border);
        TextView v = text(ui500, 28, Tokens.PLASTER_100);
        v.setGravity(Gravity.CENTER);
        b.addView(v, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> v.setTextColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        return b;
    }

    /** See-through over what was playing, like the call screen. */
    @Override
    int nightTheme() {
        return 0;
    }

    @Override
    void onTick() {
        // Nothing counts down here; the surah's end closes the screen.
    }

    // ---------------------------------------------------------------- playback

    private void startSurah() {
        tick.removeCallbacks(surahRetry);
        stopSurah();
        surahStarted = false;
        AudioManager am = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .build();
        if (am != null) {
            am.requestAudioFocus(focus);
            pausePlaying(am);
            forceVolume(am);
        }
        MediaPlayer mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build());
        // The surah keeps playing if the screen dozes while it plays.
        mp.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        mp.setOnPreparedListener(p -> {
            surahStarted = true;
            p.start();
            updatePlayLabel();
        });
        mp.setOnCompletionListener(p -> finish());
        mp.setOnErrorListener((p, what, extra) -> {
            // An error is not the surah's end (build-15): consume it and try once more with a fresh
            // player, as the call screen does with the adhan; a second failure closes the screen.
            Log.e("AfnonKahf", "player error what=" + what + " extra=" + extra);
            if (!surahRetried) {
                surahRetried = true;
                tick.postDelayed(surahRetry, 1500);
            } else {
                finish();
            }
            return true;
        });
        try {
            mp.setDataSource(Prefs.kahfUrl(this));
            mp.prepareAsync();
        } catch (java.io.IOException | RuntimeException e) {
            mp.release();
            finish();
            return;
        }
        player = mp;
        updatePlayLabel();
    }

    private void stopSurah() {
        if (player != null) {
            try {
                player.stop();
            } catch (IllegalStateException ignored) {
                // Not started yet (still preparing): releasing it is enough.
            }
            player.release();
            player = null;
        }
        AudioManager am = getSystemService(AudioManager.class);
        if (am != null && focus != null) am.abandonAudioFocusRequest(focus);
        focus = null;
        if (am != null) restoreAfter(am);
        updatePlayLabel();
    }

    /**
     * The explicit pause, as on the call screen (build-16, defect 95): the transient focus request
     * only pauses a player that listens for its loss; a session-owning player is told directly
     * here, and CallRestore's play puts it back when the surah's screen closes. A player with
     * neither a session nor a listener (Smarters Player Lite) cannot be paused by an app at all.
     */
    private void pausePlaying(AudioManager am) {
        if (!am.isMusicActive()) return;
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE));
    }

    /** The alarm's gentle volume, whatever the TV was at; how it was is remembered for {@link #restoreAfter}. */
    private void forceVolume(AudioManager am) {
        int stream = AudioManager.STREAM_MUSIC;
        restoreVolume = am.getStreamVolume(stream);
        restoreMute = am.isStreamMute(stream);
        if (restoreMute) am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0);
        am.setStreamVolume(stream, Math.min(wakeVolume, am.getStreamMaxVolume(stream)), 0);
    }

    /** The surah ended, was stopped or the screen closed: back to the volume and mute it had. */
    private void restoreAfter(AudioManager am) {
        if (restoreVolume < 0) return;
        int stream = AudioManager.STREAM_MUSIC;
        am.setStreamVolume(stream, restoreVolume, 0);
        if (restoreMute) am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0);
        restoreVolume = -1;
    }

    private void updatePlayLabel() {
        if (playLabel != null) playLabel.setText(player != null ? t.radioStop() : t.radioPlay());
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
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                (k == KeyEvent.KEYCODE_DPAD_UP ? playButton : dismissButton).requestFocus();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        return super.dispatchKeyEvent(e);
    }

    /**
     * Leaving the screen ends the surah: no recitation playing behind something else. But a stop that
     * lands before the surah has begun — the pause a sleeping TV deals a screen it has only half
     * woken, while the recording is still preparing — does not finish it (build-14, as the call
     * screen's): the surah starts, and its end closes the screen.
     */
    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && surahStarted) finish();
    }

    @Override
    protected void onDestroy() {
        tick.removeCallbacks(surahRetry);
        stopSurah();
        if (cpuLock != null && cpuLock.isHeld()) cpuLock.release();
        cpuLock = null;
        // The TV back as the alarm found it (build-14, CallRestore), like the call screen.
        if (!endHandled) {
            endHandled = true;
            CallRestore.back(this, "kahf", wasOff, wasPlaying);
        }
        super.onDestroy();
    }
}
