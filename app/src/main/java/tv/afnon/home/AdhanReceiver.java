package tv.afnon.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.PowerManager;

/**
 * What {@link AdhanScheduler}'s alarms ring: the call to prayer and Friday's Surat al-Kahf, each waking the
 * TV first when it is off — and the boot and clock-change broadcasts that put the alarms back. The call
 * goes through the same "called" setting as the remote buttons service's own watch, so the two never open
 * it twice; the watch still brings the reminder and the banner, which need the screen on anyway.
 */
public class AdhanReceiver extends BroadcastReceiver {

    static final String ACTION_ADHAN = "tv.afnon.home.ADHAN_ALARM";
    static final String ACTION_KAHF = "tv.afnon.home.KAHF_ALARM";
    static final String ACTION_REMINDER = "tv.afnon.home.REMINDER_ALARM";

    @Override
    public void onReceive(Context c, Intent i) {
        String action = i == null ? null : i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)
            || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            AdhanScheduler.sync(c);
        } else if (ACTION_KAHF.equals(action)) {
            kahf(c);
            AdhanScheduler.scheduleKahf(c);
        } else if (ACTION_ADHAN.equals(action)) {
            adhan(c, i);
            AdhanScheduler.scheduleAdhan(c);
            AdhanScheduler.scheduleReminder(c);
        } else if (ACTION_REMINDER.equals(action)) {
            reminder(c, i);
            AdhanScheduler.scheduleReminder(c);
        }
    }

    private void adhan(Context c, Intent i) {
        int prayer = i.getIntExtra("prayer", -1);
        long at = i.getLongExtra("time", 0);
        if (prayer < 0 || at <= 0) return;
        // A stale alarm (the clock moved, a setting changed under it) never calls early or late: the
        // schedule made in its place rings instead. The window is the call screen's own (Reminders).
        long late = System.currentTimeMillis() - at;
        if (late < -60_000 || late > Reminders.CALL_WINDOW_MS) return;
        // Muted once from the prayer's card after this alarm was armed: it does not call after all.
        if (AdhanScheduler.muted(c, prayer, at)) return;
        String key = prayer + ":" + at;
        if (key.equals(Prefs.of(c).getString("called", ""))) return;
        Prefs.of(c).edit().putString("called", key).apply();
        // How the TV is found, noted before anything is woken (build-14): the call screen puts it
        // back this way when the call ends — asleep again, or the interrupted video playing again
        // (CallRestore). In the intent, and in prefs in case the screen is remade without it.
        boolean playing = playing(c);
        // The screen's own last word (build-15), read before anything is woken: this alarm has
        // already made the set interactive by the time the receiver runs, so wake()'s answer alone
        // would call a sleeping TV awake. RemoteKeys keeps the setting from the screen broadcasts.
        boolean screenOff = Prefs.of(c).getBoolean("screen_off", false);
        boolean off = wake(c) || screenOff;
        CallRestore.record(c, "call", off, playing);
        Intent open = new Intent(c, NowActivity.class)
            .putExtra("prayer", prayer)
            .putExtra("time", at)
            .putExtra("was_off", off)
            .putExtra("was_playing", playing)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (off) open.putExtra("wake_volume", AdhanScheduler.ADHAN_WAKE_VOLUME);
        try {
            c.startActivity(open);
        } catch (RuntimeException ignored) {
            // Blocked on this firmware; the watch's own check opens the call when the screen next comes on.
        }
    }

    /**
     * The 15-minute reminder (build-12): it brings Home forward with the reminder on it — but only
     * while the TV is awake. Asleep, it skips silently (its alarm is no wakeup, so a sleeping TV is
     * never stirred for it), and a prayer muted once after the alarm was armed is skipped too.
     */
    private void reminder(Context c, Intent i) {
        int prayer = i.getIntExtra("prayer", -1);
        long at = i.getLongExtra("time", 0);
        if (prayer < 0 || at <= 0) return;
        if (AdhanScheduler.muted(c, prayer, at)) return;
        // Its moment is the quarter hour before the prayer: early or (nearly) at the prayer, it is
        // not a reminder any more — a deferred alarm let go by a waking TV lands here and is dropped.
        long left = at - System.currentTimeMillis();
        if (left <= 60_000 || left > AdhanScheduler.REMINDER_LEAD_MS + 120_000) return;
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm == null || !pm.isInteractive()) return;
        String key = prayer + ":" + at;
        if (key.equals(Prefs.of(c).getString("reminded", ""))) return;
        Prefs.of(c).edit().putString("reminded", key).apply();
        Intent open = new Intent(c, MainActivity.class)
            .putExtra("pre_reminder", prayer)
            .putExtra("pre_reminder_time", at)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(open);
        } catch (RuntimeException ignored) {
            // Blocked on this firmware; the reminder is a garnish and the call itself still rings.
        }
    }

    private void kahf(Context c) {
        if (!Prefs.kahf(c)) return;
        // Found as the adhan finds it, and put back the same way when the surah ends (CallRestore).
        boolean playing = playing(c);
        // As the adhan finds it (build-15): the screen's last word counts too, read before the wake.
        boolean screenOff = Prefs.of(c).getBoolean("screen_off", false);
        boolean off = wake(c) || screenOff;
        CallRestore.record(c, "kahf", off, playing);
        Intent open = new Intent(c, KahfActivity.class)
            .putExtra("wake_volume", AdhanScheduler.KAHF_VOLUME)
            .putExtra("was_off", off)
            .putExtra("was_playing", playing)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(open);
        } catch (RuntimeException ignored) {
            // Blocked on this firmware; Friday's Kahf then waits for a hand on the remote.
        }
    }

    /** Whether anything is playing as the alarm rings: the call takes its sound, and gives it back. */
    private boolean playing(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        return am != null && am.isMusicActive();
    }

    /**
     * Turns the screen on when it is off (the call screen's own wake lock) and holds the processor until
     * the screen is up.
     *
     * @return whether the TV was off, so the caller knows the quiet volume applies
     */
    private boolean wake(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm == null) return false;
        boolean off = !pm.isInteractive();
        try {
            PowerManager.WakeLock cpu = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "afnon:alarm");
            cpu.acquire(60_000);
            if (off) {
                @SuppressWarnings("deprecation")
                PowerManager.WakeLock screen = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                    | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "afnon:alarm-screen");
                screen.acquire(10_000);
            }
        } catch (RuntimeException ignored) {
            // No wake lock; the screen comes on with the activity where the firmware allows it.
        }
        return off;
    }
}
