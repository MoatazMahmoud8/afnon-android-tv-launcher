package tv.afnon.home;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import java.util.Date;

/**
 * Five-prayer colour grading (Settings → Display → Prayer-time colours): a soft gradient wash over the top of
 * the ground, shifting with the prayer period — Fajr soft gold, the day clear blue, Asr warm, Maghrib amber,
 * Isha deep night. A tint only: every text colour stays as the tokens have it, so contrast never changes.
 */
final class Grade {
    private Grade() {}

    static final int FAJR = 0, DAY = 1, ASR = 2, MAGHRIB = 3, ISHA = 4;

    /** The period a moment falls in, from the day's own times (after Isha the Fajr slot holds tomorrow's). */
    static int period(PrayerDay day, Date now) {
        if (!now.before(day.times[PrayerDay.ISHA])) return ISHA;
        if (!now.before(day.times[PrayerDay.MAGHRIB])) return MAGHRIB;
        if (!now.before(day.times[PrayerDay.ASR])) return ASR;
        if (!now.before(day.times[PrayerDay.DHUHR])) return DAY;
        if (!now.before(day.times[PrayerDay.SUNRISE])) return DAY;
        if (!now.before(day.times[PrayerDay.FAJR])) return FAJR;
        return ISHA;
    }

    /** The period's wash: strongest at the top of the screen, gone by the middle. */
    private static int tint(int period) {
        switch (period) {
            case FAJR: return 0x59C9A227;
            case DAY: return 0x333A6EA5;
            case ASR: return 0x47E08A3C;
            case MAGHRIB: return 0x5CD96C33;
            default: return 0x66051024;
        }
    }

    /** A full-screen, non-interactive view carrying the period's wash, to sit behind a screen's content. */
    static View view(Context c, PrayerDay day, Date now) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {tint(period(day, now)), 0x00000000});
        v.setBackground(g);
        v.setFocusable(false);
        v.setClickable(false);
        return v;
    }
}
