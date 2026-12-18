package tv.afnon.home;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Prayer stars (Home's ★ pill): a gentle chart for the children — three rows (their names are the
 * "stars_name_&lt;child&gt;" settings, Jumana, Jacinda and Jamila by default), the five prayers of today
 * across, a gold star tapped in with OK on a cell. Marks are kept per day in the settings, so the week
 * row underneath and past days survive. Back returns Home.
 */
public class KidsStarsActivity extends Screen {

    private static final int CHILDREN = 3;
    /** The five prayers, as PrayerDay indices (Sunrise is a marker, not a prayer). */
    private static final int[] PRAYERS = {PrayerDay.FAJR, PrayerDay.DHUHR, PrayerDay.ASR, PrayerDay.MAGHRIB, PrayerDay.ISHA};
    private static final float GRID_X = 520, COL_W = 216, COL_GAP = 16, ROW_Y = 280, ROW_H = 150, ROW_GAP = 20;

    private final FocusTile[][] cell = new FocusTile[CHILDREN][PRAYERS.length];
    private final TextView[][] star = new TextView[CHILDREN][PRAYERS.length];
    private final TextView[] badge = new TextView[CHILDREN];
    private final TextView[] week = new TextView[CHILDREN];
    private TextView strip;
    private PrayerDay day;
    private String today;

    @Override
    void build() {
        newRoot();
        day = new PrayerDay(this, new Date());
        today = dateKey(0);
        if (Prefs.grading(this)) {
            root.addView(Grade.view(this, day, new Date()), new FrameLayout.LayoutParams(-1, -1));
        }

        TextView title = text(displayBold, 60, Tokens.PLASTER_100);
        title.setText(t.starsTitle());
        place(title, 96, 52, 1200, ViewGroup.LayoutParams.WRAP_CONTENT);

        String[] names = t.prayerNames();
        if (day.friday) names[PrayerDay.DHUHR] = t.jumuah();
        for (int c = 0; c < PRAYERS.length; c++) {
            TextView head = text(ui500, 28, Tokens.MIST_400);
            head.setText(names[PRAYERS[c]]);
            head.setGravity(Gravity.CENTER_HORIZONTAL);
            place(head, GRID_X + c * (COL_W + COL_GAP), ROW_Y - 56, COL_W, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        for (int r = 0; r < CHILDREN; r++) {
            float y = ROW_Y + r * (ROW_H + ROW_GAP);
            TextView name = text(ui500, 40, Tokens.PLASTER_100);
            name.setText(Prefs.starsName(this, r));
            name.setGravity(Gravity.CENTER_VERTICAL);
            place(name, 96, y, 400, ROW_H);
            for (int c = 0; c < PRAYERS.length; c++) cell[r][c] = starCell(r, c, GRID_X + c * (COL_W + COL_GAP), y);
            badge[r] = text(ui600, 34, Tokens.GOLD_400);
            badge[r].setGravity(Gravity.CENTER_VERTICAL);
            place(badge[r], 1700, y, 124, ROW_H);
        }
        // Directional focus stays inside the grid: each cell names its neighbours.
        for (int r = 0; r < CHILDREN; r++) {
            for (int c = 0; c < PRAYERS.length; c++) {
                if (c > 0) cell[r][c].setNextFocusLeftId(cell[r][c - 1].getId());
                if (c < PRAYERS.length - 1) cell[r][c].setNextFocusRightId(cell[r][c + 1].getId());
                if (r > 0) cell[r][c].setNextFocusUpId(cell[r - 1][c].getId());
                if (r < CHILDREN - 1) cell[r][c].setNextFocusDownId(cell[r + 1][c].getId());
            }
        }

        TextView weekTitle = caps(text(ui400, 22, Tokens.MIST_400));
        weekTitle.setText(t.starsWeek());
        place(weekTitle, 96, 806, 600, ViewGroup.LayoutParams.WRAP_CONTENT);
        for (int r = 0; r < CHILDREN; r++) {
            TextView name = text(ui400, 26, Tokens.MIST_400);
            name.setText(Prefs.starsName(this, r));
            place(name, 96, 852 + r * 44, 400, ViewGroup.LayoutParams.WRAP_CONTENT);
            week[r] = text(ui400, 26, Tokens.PLASTER_100);
            place(week[r], GRID_X, 852 + r * 44, 1300, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        strip = text(ui400, 28, Tokens.GOLD_200);
        place(strip, 96, 1004, 1728, ViewGroup.LayoutParams.WRAP_CONTENT);

        setContentView(root);
        refresh();
        cell[0][0].requestFocus();
    }

    private FocusTile starCell(int r, int c, float x, float y) {
        FocusTile b = new FocusTile(this, Tokens.RADIUS_CELL);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        TextView s = text(ui400, 72, Tokens.GOLD_400);
        s.setGravity(Gravity.CENTER);
        star[r][c] = s;
        b.addView(s, new FrameLayout.LayoutParams(-1, -1));
        b.setId(View.generateViewId());
        b.setOnClickListener(v -> {
            int mask = Prefs.starsMask(this, r, today) ^ (1 << PRAYERS[c]);
            Prefs.setStarsMask(this, r, today, mask);
            refresh();
            cell[r][c].requestFocus();
        });
        placeTile(b, x, y, COL_W, ROW_H);
        return b;
    }

    /** Stars, badges and the week row, from the saved marks. */
    private void refresh() {
        for (int r = 0; r < CHILDREN; r++) {
            int mask = Prefs.starsMask(this, r, today);
            int count = 0;
            for (int c = 0; c < PRAYERS.length; c++) {
                boolean on = (mask & (1 << PRAYERS[c])) != 0;
                if (on) count++;
                star[r][c].setText(on ? "★" : "☆");
                star[r][c].setTextColor(on ? Tokens.GOLD_400 : Tokens.DISABLED_TEXT);
            }
            badge[r].setText(t.d(t.starsCount(count)));
            StringBuilder w = new StringBuilder();
            for (int back = 6; back >= 0; back--) {
                int m = Prefs.starsMask(this, r, dateKey(back));
                int n = 0;
                for (int p : PRAYERS) if ((m & (1 << p)) != 0) n++;
                if (w.length() > 0) w.append("   ");
                w.append("★ ").append(n);
            }
            week[r].setText(t.d(w.toString()));
        }
        renderStrip();
    }

    private void renderStrip() {
        Date now = new Date();
        day = new PrayerDay(this, now);
        String[] names = t.prayerNames();
        if (day.friday) names[PrayerDay.DHUHR] = t.jumuah();
        long secs = Screen.secondsUntil(day.nextTime, now);
        strip.setText(t.d(names[day.nextIndex] + " " + time(day.nextTime, 1f) + t.sep()
            + t.inMinutes((secs + 59) / 60, Screen.duration(secs, false))));
    }

    @Override
    void onTick() {
        // The strip's countdown; a new day rebuilds the chart on its own day.
        if (!dateKey(0).equals(today)) {
            build();
            return;
        }
        renderStrip();
    }

    /** "yyyy-MM-dd" of the day {@code back} days before today. */
    private String dateKey(int back) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, -back);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(c.getTime());
    }
}
