package tv.afnon.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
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
        String key = prayer + ":" + at;
        if (key.equals(Prefs.of(c).getString("called", ""))) return;
        Prefs.of(c).edit().putString("called", key).apply();
        boolean off = wake(c);
        Intent open = new Intent(c, NowActivity.class)
            .putExtra("prayer", prayer)
            .putExtra("time", at)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (off) open.putExtra("wake_volume", AdhanScheduler.ADHAN_WAKE_VOLUME);
        try {
            c.startActivity(open);
        } catch (RuntimeException ignored) {
            // Blocked on this firmware; the watch's own check opens the call when the screen next comes on.
        }
    }

    private void kahf(Context c) {
        if (!Prefs.kahf(c)) return;
        wake(c);
        Intent open = new Intent(c, KahfActivity.class)
            .putExtra("wake_volume", AdhanScheduler.KAHF_VOLUME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(open);
        } catch (RuntimeException ignored) {
            // Blocked on this firmware; Friday's Kahf then waits for a hand on the remote.
        }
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
