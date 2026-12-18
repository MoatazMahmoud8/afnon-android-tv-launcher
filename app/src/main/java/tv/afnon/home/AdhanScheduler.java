package tv.afnon.home;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;
import java.util.Date;

/**
 * Exact alarms for the call to prayer and for Friday's Surat al-Kahf, so both sound even when the TV is off
 * and the remote buttons service is not running to notice the time — it polls every 15 s, and deep standby
 * can stop it, which is how a call used to be missed with the TV off. An alarm wakes the TV and opens the
 * call screen (or the Kahf screen) through {@link AdhanReceiver}. The alarms are put back after every
 * firing, on boot, when the clock or the time zone changes, and whenever Home or the service starts.
 *
 * <p>Volume (the TV's music stream runs 0–100): a call the alarm woke the TV for plays at
 * {@link #ADHAN_WAKE_VOLUME} and the volume goes back afterwards; with the TV already on, the volume is
 * left alone. Friday's Kahf always plays at {@link #KAHF_VOLUME}, the volume restored after it too.
 */
final class AdhanScheduler {
    private AdhanScheduler() {}

    /** The adhan's volume when the alarm woke the TV for it (build-12: Mo set it to 3 of 100 — a call
     * the house can sleep through the start of, never a shock at Fajr). */
    static final int ADHAN_WAKE_VOLUME = 3;
    /** Friday's Kahf volume, with the TV on or off (build-12: the same gentle 3 as the adhan). */
    static final int KAHF_VOLUME = 3;
    /** Friday's Kahf hour: 8 in the morning, the TV's own time. */
    static final int KAHF_HOUR = 8;

    private static final int REQ_ADHAN = 1, REQ_KAHF = 2;

    /** The alarms, each re-set only when its saved time no longer matches; safe to call often. */
    static void sync(Context c) {
        scheduleAdhan(c);
        scheduleReminder(c);
        scheduleKahf(c);
    }

    // ---------------------------------------------------------------- the one-shot mute (build-12)

    /**
     * Whether this prayer's occurrence at {@code at} is muted once, from its card on Home: the pref
     * "mute_once_<index>" holds the muted occurrence's own epoch, so the mute survives reboots and
     * clears itself by never matching again once that time has passed.
     */
    static boolean muted(Context c, int prayer, long at) {
        return at > 0 && Prefs.of(c).getLong("mute_once_" + prayer, 0) == at;
    }

    // ---------------------------------------------------------------- the adhan

    static void scheduleAdhan(Context c) {
        Context app = c.getApplicationContext();
        AlarmManager am = app.getSystemService(AlarmManager.class);
        if (am == null) return;
        // A mute whose moment has passed is spent: take it off the shelf so the shelf stays honest.
        long nowMs = System.currentTimeMillis();
        android.content.SharedPreferences.Editor edit = Prefs.of(app).edit();
        boolean dirty = false;
        for (int i = 0; i < 6; i++) {
            long m = Prefs.of(app).getLong("mute_once_" + i, 0);
            if (m > 0 && m <= nowMs) { edit.remove("mute_once_" + i); dirty = true; }
        }
        if (dirty) edit.apply();
        int[] prayer = new int[1];
        Date next = nextAdhan(app, prayer);
        if (next == null) {
            cancel(app, am, AdhanReceiver.ACTION_ADHAN, REQ_ADHAN);
            Prefs.of(app).edit().remove("alarm_at").remove("alarm_prayer").apply();
            return;
        }
        // A matching saved time means the pending intent already carries this prayer; making it again here
        // (without its extras) would strip them.
        if (Prefs.of(app).getLong("alarm_at", 0) == next.getTime()
            && Prefs.of(app).getInt("alarm_prayer", -1) == prayer[0]) return;
        Intent i = new Intent(app, AdhanReceiver.class).setAction(AdhanReceiver.ACTION_ADHAN)
            .putExtra("prayer", prayer[0]).putExtra("time", next.getTime());
        PendingIntent pi = PendingIntent.getBroadcast(app, REQ_ADHAN, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        setExact(am, next.getTime(), pi);
        Prefs.of(app).edit().putLong("alarm_at", next.getTime()).putInt("alarm_prayer", prayer[0]).apply();
    }

    /**
     * The next prayer whose adhan is on (the adhan itself, and that prayer's bell), today or the days after;
     * its index goes into {@code prayerOut}. Noon stands for each day, so the day's times are its own —
     * PrayerDay's Fajr slot holds tomorrow's only when it is asked after Isha.
     */
    private static Date nextAdhan(Context c, int[] prayerOut) {
        if (!Prefs.adhan(c)) return null;
        Date now = new Date();
        Calendar cal = Calendar.getInstance();
        for (int day = 0; day < 3; day++) {
            cal.setTime(now);
            cal.add(Calendar.DAY_OF_MONTH, day);
            cal.set(Calendar.HOUR_OF_DAY, 12);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            PrayerDay pd = new PrayerDay(c, cal.getTime());
            for (int i = 0; i < 6; i++) {
                if (i == PrayerDay.SUNRISE || !Prefs.bell(c, i)) continue;
                // A muted-once occurrence does not call and does not wake the TV: the following
                // prayer is armed in its place, as usual.
                if (muted(c, i, pd.times[i].getTime())) continue;
                if (pd.times[i].after(now)) {
                    prayerOut[0] = i;
                    return pd.times[i];
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- the 15-minute reminder (build-12)

    private static final int REQ_REMINDER = 3;

    /** How long before a prayer its reminder shows: a quarter of an hour. */
    static final long REMINDER_LEAD_MS = 15 * 60_000L;

    /**
     * The next prayer's reminder, armed in the same pass as the call itself. The alarm is exact but
     * never a wakeup (RTC, not RTC_WAKEUP): a reminder may only appear while the TV is already on —
     * a sleeping TV is left asleep, and the receiver checks again before showing anything.
     */
    static void scheduleReminder(Context c) {
        Context app = c.getApplicationContext();
        AlarmManager am = app.getSystemService(AlarmManager.class);
        if (am == null) return;
        long[] prayer = new long[2];
        Date at = nextReminder(app, prayer);
        if (at == null) {
            cancel(app, am, AdhanReceiver.ACTION_REMINDER, REQ_REMINDER);
            Prefs.of(app).edit().remove("reminder_at").remove("reminder_prayer").apply();
            return;
        }
        if (Prefs.of(app).getLong("reminder_at", 0) == at.getTime()
            && Prefs.of(app).getInt("reminder_prayer", -1) == (int) prayer[0]) return;
        Intent i = new Intent(app, AdhanReceiver.class).setAction(AdhanReceiver.ACTION_REMINDER)
            .putExtra("prayer", (int) prayer[0]).putExtra("time", prayer[1]);
        PendingIntent pi = PendingIntent.getBroadcast(app, REQ_REMINDER, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        setExactIdle(am, at.getTime(), pi);
        Prefs.of(app).edit().putLong("reminder_at", at.getTime())
            .putInt("reminder_prayer", (int) prayer[0]).apply();
    }

    /**
     * The next reminder moment — 15 minutes before a prayer whose call is on and not muted once —
     * with the prayer's index and its own epoch in {@code prayerOut}. A prayer whose reminder moment
     * has already passed (we are inside its quarter hour) does not fire late: the scan moves on.
     */
    private static Date nextReminder(Context c, long[] prayerOut) {
        if (!Prefs.adhan(c)) return null;
        long nowMs = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        for (int day = 0; day < 3; day++) {
            cal.setTimeInMillis(nowMs);
            cal.add(Calendar.DAY_OF_MONTH, day);
            cal.set(Calendar.HOUR_OF_DAY, 12);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            PrayerDay pd = new PrayerDay(c, cal.getTime());
            for (int i = 0; i < 6; i++) {
                if (i == PrayerDay.SUNRISE || !Prefs.bell(c, i)) continue;
                long at = pd.times[i].getTime();
                if (muted(c, i, at)) continue;
                if (at - REMINDER_LEAD_MS > nowMs) {
                    prayerOut[0] = i;
                    prayerOut[1] = at;
                    return new Date(at - REMINDER_LEAD_MS);
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- Friday's Kahf

    static void scheduleKahf(Context c) {
        Context app = c.getApplicationContext();
        AlarmManager am = app.getSystemService(AlarmManager.class);
        if (am == null) return;
        if (!Prefs.kahf(app)) {
            cancel(app, am, AdhanReceiver.ACTION_KAHF, REQ_KAHF);
            Prefs.of(app).edit().remove("kahf_alarm_at").apply();
            return;
        }
        long at = nextKahf().getTime();
        if (Prefs.of(app).getLong("kahf_alarm_at", 0) == at) return;
        Intent i = new Intent(app, AdhanReceiver.class).setAction(AdhanReceiver.ACTION_KAHF);
        PendingIntent pi = PendingIntent.getBroadcast(app, REQ_KAHF, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        setExact(am, at, pi);
        Prefs.of(app).edit().putLong("kahf_alarm_at", at).apply();
    }

    /** The coming Friday at {@link #KAHF_HOUR}:00 — today's, while it is still ahead. */
    private static Date nextKahf() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, KAHF_HOUR);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY
            || cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return cal.getTime();
    }

    // ---------------------------------------------------------------- plumbing

    /** Cancels an alarm that is no longer wanted, without touching the other's pending intent. */
    private static void cancel(Context c, AlarmManager am, String action, int request) {
        Intent i = new Intent(c, AdhanReceiver.class).setAction(action);
        PendingIntent pi = PendingIntent.getBroadcast(c, request, i,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            am.cancel(pi);
            pi.cancel();
        }
    }

    /**
     * Exact, and allowed to fire out of standby. Where the TV withholds exact alarms from Afnon (the
     * SCHEDULE_EXACT_ALARM appop; Afnon's setup can allow it), the same alarm goes in inexact: it still
     * wakes the TV, a few minutes late at worst, and the receiver's window keeps it from calling later.
     */
    /** Exact, but it may not wake the TV: for the reminder, which only ever shows on a TV already on. */
    private static void setExactIdle(AlarmManager am, long at, PendingIntent pi) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC, at, pi);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, pi);
        }
    }

    private static void setExact(AlarmManager am, long at, PendingIntent pi) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }
}
