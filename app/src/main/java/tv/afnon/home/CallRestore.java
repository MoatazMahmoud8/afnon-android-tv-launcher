package tv.afnon.home;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.view.KeyEvent;

/**
 * Putting the TV back as a call found it (build-14). Before {@link AdhanReceiver} wakes anything it
 * notes whether the TV was off and whether something was playing, in the intent and here in prefs;
 * when the call screen closes, {@link #back} acts on the note: a TV the call woke goes back to sleep,
 * and a video the call interrupted is told to play again, so nobody has to find it and press
 * anything. {@link AdhanReceiver} records under "call" for the adhan and "kahf" for Friday's surah.
 */
final class CallRestore {

    private CallRestore() {}

    /** The receiver's note, written before the TV is woken. */
    static void record(Context c, String kind, boolean wasOff, boolean wasPlaying) {
        Prefs.of(c).edit()
            .putBoolean(kind + "_was_off", wasOff)
            .putBoolean(kind + "_was_playing", wasPlaying)
            .putLong(kind + "_found_at", System.currentTimeMillis())
            .apply();
    }

    /**
     * What the call that opened this screen found: the intent's extras, or the prefs note while it is
     * fresh — written for this very call (the call window is {@link Reminders#CALL_WINDOW_MS}). Null
     * when the screen was opened by hand (the remote watch, a test): nothing to put back.
     *
     * @return {wasOff, wasPlaying}, or null
     */
    static boolean[] found(Activity a, String kind) {
        Intent i = a.getIntent();
        if (i != null && i.hasExtra("was_off")) {
            return new boolean[] {
                i.getBooleanExtra("was_off", false), i.getBooleanExtra("was_playing", false)};
        }
        SharedPreferences p = Prefs.of(a);
        long at = p.getLong(kind + "_found_at", 0);
        if (at > 0 && System.currentTimeMillis() - at < Reminders.CALL_WINDOW_MS) {
            return new boolean[] {
                p.getBoolean(kind + "_was_off", false), p.getBoolean(kind + "_was_playing", false)};
        }
        return null;
    }

    /** The call is over: back to sleep if it woke the TV, the interrupted video playing again if not. */
    static void back(Context c, String kind, boolean wasOff, boolean wasPlaying) {
        Prefs.of(c).edit()
            .remove(kind + "_was_off")
            .remove(kind + "_was_playing")
            .remove(kind + "_found_at")
            .apply();
        if (wasOff) {
            lockNow(c);
        } else if (wasPlaying) {
            AudioManager am = c.getSystemService(AudioManager.class);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY));
            }
        }
    }

    /**
     * Sleep, through the device admin ({@link AdminReceiver}) once it has been switched on; silently
     * nothing until then, and the TV dozes on its own timer instead.
     */
    static void lockNow(Context c) {
        try {
            DevicePolicyManager dpm = c.getSystemService(DevicePolicyManager.class);
            if (dpm != null && dpm.isAdminActive(new ComponentName(c, AdminReceiver.class))) {
                dpm.lockNow();
            }
        } catch (RuntimeException ignored) {
            // No admin: nothing to put the TV back to sleep with.
        }
    }
}
