package tv.afnon.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.icu.util.IslamicCalendar;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.batoulapps.adhan.CalculationMethod;
import com.batoulapps.adhan.Coordinates;
import com.batoulapps.adhan.Madhab;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Afnon Home (build-9's layout, painted to Mo's approved drawing in build-11): the clock and the big
 * date block, the world clocks and the header pills, the prayer cards in their own colours, the week
 * weather panel whose hourly strip follows the focused day card, the apps, and the important-dates rail
 * down the end side — no arch, no wordmark.
 * The stack is budgeted line by line so every element fits the 1080p screen whole: build-8 let the header
 * run under the prayer cards and the bottom rows fall off the screen's edge. Build-11 changed only the
 * paint — gradient grounds, gradient cards with a glyph on each, the apps in their own colours — over
 * build-9's geometry and build-10's focus road, untouched. */
public class MainActivity extends Screen {

    // The stack's geometry: side margin, the main column's width, and the dates rail's width, in design px.
    // The rail takes the end side; the main column keeps the rest (1920 − 2×64 − 288 − 16 between them).
    private static final float MX = 64, CW = 1488, RAIL_W = 288;
    /** The world clocks at the header's end, west to east (Text.worldNames has the labels). Madinah keeps
     * Riyadh's zone — the whole kingdom is on UTC+3 — and Amman is UTC+3 all year. */
    private static final String[] WORLD_ZONES = {"Africa/Cairo", "Asia/Riyadh", "Asia/Amman", "Asia/Dubai", "Australia/Perth"};
    // The prayer cards' gradients (build-11): each prayer its own pair, a vivid top melting into a deep
    // bottom, every stop dark enough for plaster text (4.5:1 against white, and at or better than the
    // flat tints build-9 shipped against plaster). Night pairs are the same hues at half light.
    private static final int[][] PRAYER_GRAD = {
        {0xFF7950C8, 0xFF4A2A96}, {0xFF1F63BC, 0xFF123C7A}, {0xFF0C6E7C, 0xFF064A56},
        {0xFF2A7531, 0xFF17481C}, {0xFFA8500D, 0xFF6E3406}, {0xFFBA3E72, 0xFF7A224C}};
    private static final int[][] PRAYER_GRAD_NIGHT = {
        {0xFF3C2864, 0xFF25154B}, {0xFF10325E, 0xFF091E3D}, {0xFF06373E, 0xFF03252B},
        {0xFF153A18, 0xFF0C240E}, {0xFF542806, 0xFF371A03}, {0xFF5D1F39, 0xFF3D1126}};
    /** The glyph on each prayer card, Fajr to Isha: crescent and star, sunrise, sun, sun behind cloud, sunset, crescent. */
    private static final int[] PRAYER_GLYPHS = {Glyphs.CRESCENT_STAR, Glyphs.SUNRISE, Glyphs.SUN,
        Glyphs.SUN_CLOUD, Glyphs.SUNSET, Glyphs.CRESCENT};
    // The weather cards' gradients by condition (see wxBucket): heavy rain, rain, storm, partly cloudy, sunny.
    private static final int[][] WX_GRAD = {
        {0xFF2A5DA8, 0xFF14386E}, {0xFF2868BE, 0xFF1A4E96}, {0xFF8456C8, 0xFF4A2A85},
        {0xFF446EA4, 0xFF2E4C74}, {0xFF96620E, 0xFF6E4506}};
    private static final int[][] WX_GRAD_NIGHT = {
        {0xFF152E54, 0xFF0A1C37}, {0xFF14345F, 0xFF0D274B}, {0xFF422B64, 0xFF251542},
        {0xFF223752, 0xFF17263A}, {0xFF4B3107, 0xFF372203}};
    private static final int[] WX_GLYPHS = {Glyphs.HEAVY_RAIN, Glyphs.RAIN, Glyphs.STORM,
        Glyphs.SUN_CLOUD, Glyphs.SUN};
    private static final int WX_HEAVY = 0, WX_RAIN = 1, WX_STORM = 2, WX_PARTLY = 3, WX_SUNNY = 4;

    // Build-12 removed the Today & Qibla pill: ARCH stays a permanently empty slot so no other node
    // id ever moves (the tiles' saved order is by id).
    private static final int ARCH = 0, WIFI = 1, SETTINGS = 2, F0 = 3, M0 = 7, ALL = 12, RADIO = 13, NIGHT = 14, INPUTS = 15,
        STARS = 16, NODES = 17;

    private final View[] nodes = new View[NODES];
    private final TextView[] cellTag = new TextView[6], cellName = new TextView[6], cellTime = new TextView[6];
    private final View[] cell = new View[6];
    private final String[] nodeLabel = new String[NODES];

    private TextView clock, date1, date2, wifiName, weather, rainPill, nextText, hourlyLabel;
    private LinearLayout hints;
    /** The week panel's day cards and the hourly blocks, filled by renderMinute and renderHours. */
    private final TextView[] wxName = new TextView[7], wxTemps = new TextView[7],
        wxRain = new TextView[7], wxUv = new TextView[7];
    private final View[] wxCard = new View[7];
    private final TextView[] hrHour = new TextView[12], hrBody = new TextView[12];
    private final View[] hrBlock = new View[12];
    /** Build-13: the bold bar under the strip's rainy stretches (see RainBar). */
    private RainBar rainBar;
    /** The day the hourly strip shows (0 = today) and the week's cached days and day names behind the cards. */
    private int wxDay;
    private boolean wxFocused;
    private java.util.List<Weather.Day> wxWeek;
    private final String[] wxDayNames = new String[7];
    /** The dates rail's nine entries: a name over one line with its date and countdown, filled by renderDates. */
    private final TextView[] occName = new TextView[9], occLine = new TextView[9];
    private final View[] occBlock = new View[9];
    /** Where D-pad Down from a day card lands among the favourites, and Up from a favourite among the days. */
    private static final int[] WX_DOWN = {0, 0, 1, 1, 2, 3, 3}, WX_UP = {0, 2, 4, 6};
    private final TextView[] worldTime = new TextView[5];
    /** The next prayer's line: composed in renderMinute, counted down every second in render. */
    private String nextLabel = "", nextName = "", nextSub = "", nextSub2 = "";
    private PrayerDay day;
    private long lastMinute = -1;
    private int lastFav = F0;
    /** Build-12: the six prayer cards' mute marks (muted bell + word), by prayer index; the cards
     * themselves are {@link #cell}. OK on a card mutes that prayer's next call once. */
    private final View[] cellNext = new View[6];
    private int focusedCell = -1;

    /** Build-12: the dates rail's place in its full list — the selection, the window's top row, the
     * top row actually shown, and the list itself, all kept for the session. */
    private int railSel, railTop, railShownTop;
    private boolean railFocused;
    private java.util.List<Occasion> railList;

    /** Build-13: where the rail was entered from, and the hint line that stood there — Left or Back
     * out of the rail returns the viewer to that tile and its hints, not always to Prayer stars.
     * The real focus never leaves the tile (the rail is a region, as build-12 made it); only the
     * hints are the rail's while it lasts. */
    private View railFrom;
    private java.util.List<String> railHints;

    /** Build-12: the dates rail's box and its two scroll chips. */
    private FrameLayout railBox;
    private TextView chipUp, chipDown;

    /** Build-12: the news ticker in the spare band under the content, and its rain-glyph drawable. */
    private Ticker ticker;
    private android.graphics.drawable.Drawable rainGlyph;

    /** Build-13: the severe-weather warning pill beside the Prayer stars button (see renderMinute). */
    private TextView stormWarn;

    /** Build-12: the 15-minute reminder's overlay, shown over Home and dismissed by any key. */
    private View preReminder;
    private long preReminderShownAt;
    /** What Home was built with, so it rebuilds when All apps changes favourites or apps come and go. */
    private String builtApps = "";
    /**
     * The apps of the last build, with their names and icons: a night-mode switch rebuilds with them instead of
     * asking the package manager again, which is slow on this TV.
     */
    private List<String> favApps, moreApps;
    private int appCount;
    private final java.util.Map<String, Drawable> icons = new java.util.HashMap<>();
    private final java.util.Map<String, String> names = new java.util.HashMap<>();
    private boolean sameApps;
    /** The reminder card (design/Home.dc.html, mode "approach") and the prayer it is for. */
    private LinearLayout card;
    private FocusTile cardOk, cardDay;
    private Date cardFor;
    /** The radio's header pill and, while open, its card. */
    private Icon radioIcon, playIcon;
    private RadioBars pillBars, cardBars;
    private TextView radioLabel, cardTitle, cardStatus, playLabel;
    private LinearLayout radioCard;
    /** The card's buttons from the start side: Play/Stop, Station, Screen off. */
    private FocusTile cardPlay, cardStation, cardDark;
    /** The Inputs side panel (design/Inputs.dc.html) while open, and its rows top to bottom. */
    private FrameLayout inputsPanel;
    private final List<FocusTile> inputRows = new ArrayList<>();
    private final Radio.Listener onRadio = state -> styleRadio();
    /** Test only (shiftTo): how far Home's clock is moved. */
    private long shift;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        runTest(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        boolean changed = loadSettings(intent);
        if (changed) build();
        // Home key from anywhere: back to Home with focus on Prayer stars (FocusMap: Home key). Posted,
        // because the window puts back its previously focused view when it regains focus after onNewIntent.
        root.post(() -> nodes[STARS].requestFocus());
        runTest(intent);
    }

    /**
     * Checking reminders on the TV without waiting for a prayer: `--es test reminder` shows Home's card now, with
     * the spoken reminder if it is on; `banner`, `call` and `announce` come from the remote buttons service 8 s
     * later, time enough to open another app. `inputs` presses the Inputs button; `inputs-panel` opens Afnon's
     * panel even where the TV has its own inputs screen.
     * `--es station <id>` (ids in Radio.STATIONS) picks a radio station as Settings does, before any test runs.
     */
    private void runTest(Intent i) {
        // The 15-minute reminder arriving (AdhanReceiver brings Home forward with it): show the overlay.
        if (i != null && i.getIntExtra("pre_reminder", -1) >= 0) {
            int prayer = i.getIntExtra("pre_reminder", -1);
            long at = i.getLongExtra("pre_reminder_time", 0);
            i.removeExtra("pre_reminder");
            root.post(() -> showPreReminder(prayer, at));
            return;
        }
        // Source on a TV without its own inputs screen (RemoteKeys): Afnon's panel. After onNewIntent's focus post.
        if (i != null && i.getBooleanExtra(Inputs.EXTRA_PANEL, false)) {
            i.removeExtra(Inputs.EXTRA_PANEL);
            root.post(() -> showInputsPanel(Inputs.list(this)));
        }
        String station = i == null ? null : i.getStringExtra("station");
        if (station != null) {
            i.removeExtra("station");
            for (int k = 0; k < Radio.STATIONS.length; k++) if (Radio.STATIONS[k].id.equals(station)) Radio.switchTo(this, k);
        }
        String kind = i == null ? null : i.getStringExtra("test");
        if (kind == null) return;
        i.removeExtra("test");
        if ("reminder".equals(kind)) root.post(() -> {
            showReminder();
            if (Prefs.remindVoice(this)) Announce.before(this, day.nextIndex, day.friday);
        });
        else if ("prereminder".equals(kind)) root.post(() -> showPreReminder(PrayerDay.MAGHRIB,
            System.currentTimeMillis() + AdhanScheduler.REMINDER_LEAD_MS));
        else if ("friday".equals(kind) || "ramadan".equals(kind) || "now".equals(kind)) shiftTo(kind);
        else if ("radio".equals(kind)) Radio.toggle(this);
        else if ("inputs".equals(kind)) root.post(() -> { if (nodes[INPUTS] != null) nodes[INPUTS].performClick(); });
        else if ("inputs-panel".equals(kind)) root.post(() -> {
            List<Inputs.Source> sources = Inputs.list(this);
            if (!sources.isEmpty()) showInputsPanel(sources);
        });
        else if (RemoteKeys.watch != null) RemoteKeys.watch.test(kind, 8000);
    }

    /**
     * Test only: Home's clock jumps to the coming Friday at 10:30 (Jumu'ah next) or to 15 Ramadan at 16:30
     * (iftar next) and keeps ticking from there; "now" puts it back. Nothing else in Afnon is shifted.
     */
    private void shiftTo(String kind) {
        Calendar c = Calendar.getInstance();
        if ("friday".equals(kind)) {
            while (c.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY) c.add(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, 10);
            c.set(Calendar.MINUTE, 30);
        } else if ("ramadan".equals(kind)) {
            IslamicCalendar h = new IslamicCalendar();
            h.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            if (h.get(IslamicCalendar.MONTH) > IslamicCalendar.RAMADAN) h.add(IslamicCalendar.YEAR, 1);
            h.set(IslamicCalendar.MONTH, IslamicCalendar.RAMADAN);
            h.set(IslamicCalendar.DAY_OF_MONTH, 15);
            c.setTime(h.getTime());
            c.set(Calendar.HOUR_OF_DAY, 16);
            c.set(Calendar.MINUTE, 30);
        }
        shift = "now".equals(kind) ? 0 : c.getTimeInMillis() - System.currentTimeMillis();
        lastMinute = -1;
        day = null;
    }

    private Date now() {
        return new Date(System.currentTimeMillis() + shift);
    }

    @Override
    protected void onResume() {
        RemoteKeys.ensureOn(this);
        AdhanScheduler.sync(this);
        if (!builtApps.equals(appsKey())) build();
        lastMinute = -1;
        updateWifi();
        super.onResume();
        Reminders.home = this::showReminder;
        Radio.listen(onRadio);
        styleRadio();
    }

    @Override
    protected void onPause() {
        Reminders.home = null;
        Radio.unlisten(onRadio);
        super.onPause();
    }

    @Override
    void onTick() {
        // The 15-minute reminder (build-12) clears itself after about 25 seconds on screen.
        if (preReminder != null && System.currentTimeMillis() - preReminderShownAt > 25_000) dismissPreReminder();
        render(false);
        // The prayer the card was about has arrived (the call takes over) or the card outlived its prayer.
        if (card != null && day != null && !day.nextTime.equals(cardFor)) dismissReminder();
    }

    // ---------------------------------------------------------------- layout

    @Override
    void build() {
        newRoot();
        // Home's own ground (build-11): the indigo-to-teal wash with the lattice over it, in place of
        // the flat lapis every other screen keeps.
        root.setBackground(Ui.homeGround(this));
        // Prayer-time colours: the period's wash behind everything (Settings → Display).
        if (Prefs.grading(this)) {
            root.addView(Grade.view(this, new PrayerDay(this, now()), now()),
                new FrameLayout.LayoutParams(-1, -1));
        }
        card = null;   // a reminder card went with the old root
        radioCard = null;
        preReminder = null;   // build-12: the 15-minute reminder's overlay went with it too
        focusedCell = -1;
        railFocused = false;
        // The package manager is slow on this TV; a palette switch keeps the apps (and icons) it already has.
        if (!sameApps || favApps == null) {
            favApps = Apps.slots(this, t);
            moreApps = Apps.more(this, t, 5);
            appCount = Apps.installed(this).size();
            builtApps = appsKey();
            icons.clear();
            names.clear();
        }
        sameApps = false;
        inputsPanel = null;
        // The stack itself. Header: the clock and the two big date lines at the start side; the world
        // clocks, the round header buttons and the Radio and Wi-Fi pills at the end side.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        clock = text(numbers, 88, Tokens.PLASTER_100);
        clock.setIncludeFontPadding(false);
        clock.setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        clock.setFontFeatureSettings("tnum");
        // One date block, big enough to read from the couch and never shrunk to fit: the Gregorian date in
        // big white — its weekday is always the Gregorian day's own — and the Hijri date in big gold under
        // it, with the city. (Build-7 stacked the Hijri first with its own weekday, which turns at Maghrib:
        // on a Friday evening it read "Saturday", and Mo read the pair as the date written twice.)
        // Every line's box is fixed with lineHeight, so the block's height is known to the pixel: the prayer
        // row starts below it with room to spare (build-8 left the boxes to the font and the Hijri line
        // ended up behind the cards).
        date1 = text(ui600, 44, Tokens.PLASTER_100);
        date2 = text(ui600, 40, Tokens.GOLD_400);
        head.addView(clock);
        head.addView(date1);
        head.addView(date2);
        ((LinearLayout.LayoutParams) date1.getLayoutParams()).topMargin = Ui.ipx(6);
        ((LinearLayout.LayoutParams) date2.getLayoutParams()).topMargin = Ui.ipx(4);
        lineHeight(clock, 1f);
        lineHeight(date1, 1.15f);
        lineHeight(date2, 1.15f);
        head.setClipChildren(false);
        place(head, MX, 28, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        buildWorldChip();

        // Radio and Wi-Fi side by side under the world clocks; then the night button and Settings.
        nodes[INPUTS] = inputsButton();
        nodes[RADIO] = radioPill();
        nodes[WIFI] = wifiPill();
        LinearLayout pills = new LinearLayout(this);
        pills.setClipChildren(false);
        float reach = FocusTile.REACH;
        pills.addView(nodes[RADIO], new LinearLayout.LayoutParams(-2, Ui.ipx(72 + 2 * reach)));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, Ui.ipx(72 + 2 * reach));
        wlp.setMarginStart(Ui.ipx(20 - 2 * reach));
        pills.addView(nodes[WIFI], wlp);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        plp.setMarginEnd(Ui.ipx(360 - reach));
        plp.topMargin = Ui.ipx(140 - reach);
        root.addView(pills, plp);
        nodes[NIGHT] = nightButton();
        nodes[SETTINGS] = settingsButton();

        // The prayer cards (build-12: focusable — OK on one mutes that prayer's next call once, and the
        // muted mark stands at the tag row's end). Each prayer has its own colour (paintCell paints
        // them); the next prayer carries the gold ring. Their three lines are budgeted at 1.1 line
        // boxes inside the 118 height: 20 (tag) + 30 (name) + 42 (time) + 24 of padding = 116.
        float cw = (CW - 5 * 12) / 6f;
        for (int i = 0; i < 6; i++) {
            LinearLayout v = new LinearLayout(this);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setPadding(Ui.ipx(18), Ui.ipx(12), Ui.ipx(18), Ui.ipx(12));
            cellTag[i] = text(ui400, 18, Tokens.PLASTER_100);
            // The one-shot mute's mark: a slashed bell and the word, gold at the tag row's end side.
            LinearLayout muteTag = new LinearLayout(this);
            muteTag.setOrientation(LinearLayout.HORIZONTAL);
            muteTag.setGravity(Gravity.CENTER_VERTICAL);
            Icon muteBell = new Icon(this, Icon.BELL_MUTED, 1.6f);
            muteBell.setColor(Tokens.GOLD_400);
            muteTag.addView(muteBell, new LinearLayout.LayoutParams(Ui.ipx(22), Ui.ipx(22)));
            TextView muteWord = text(ui500, 16, Tokens.GOLD_200);
            muteWord.setText(t.mutedTag());
            muteWord.setSingleLine(true);
            LinearLayout.LayoutParams mwp = new LinearLayout.LayoutParams(-2, -2);
            mwp.setMarginStart(Ui.ipx(6));
            muteTag.addView(muteWord, mwp);
            muteTag.setVisibility(View.GONE);
            cellNext[i] = muteTag;
            cellName[i] = text(ui400, 27, Tokens.PLASTER_100);
            cellTime[i] = text(ui400, 38, Tokens.PLASTER_100);
            cellTime[i].setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
            cellTime[i].setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            cellTime[i].setFontFeatureSettings("tnum");
            cellTime[i].setSingleLine(true);
            LinearLayout tagRow = new LinearLayout(this);
            tagRow.setOrientation(LinearLayout.HORIZONTAL);
            tagRow.setGravity(Gravity.CENTER_VERTICAL);
            tagRow.addView(cellTag[i], new LinearLayout.LayoutParams(0, -2, 1));
            tagRow.addView(muteTag, new LinearLayout.LayoutParams(-2, -2));
            v.addView(tagRow, new LinearLayout.LayoutParams(-1, 0, 1));
            v.addView(cellName[i], new LinearLayout.LayoutParams(-1, -2));
            v.addView(cellTime[i], new LinearLayout.LayoutParams(-1, -2));
            lineHeight(cellTag[i], 1.1f);
            lineHeight(cellName[i], 1.1f);
            lineHeight(cellTime[i], 1.1f);
            v.setClipChildren(false);
            cell[i] = v;
            final int cellIndex = i;
            v.setFocusable(true);
            v.setOnClickListener(x -> toggleMute(cellIndex));
            v.setOnFocusChangeListener((x, has) -> {
                focusedCell = has ? cellIndex : (focusedCell == cellIndex ? -1 : focusedCell);
                x.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f)
                    .setDuration(Tokens.DUR_FOCUS_MS).setInterpolator(Ui.EASE).start();
                paintCell(cellIndex, now());
                if (has) {
                    String[] names = t.prayerNames();
                    if (day != null && day.friday) names[PrayerDay.DHUHR] = t.jumuah();
                    List<String> h = new ArrayList<>();
                    h.add(t.hintOk(cellIndex == PrayerDay.SUNRISE ? names[cellIndex]
                        : t.muteHint(names[cellIndex],
                            AdhanScheduler.muted(this, cellIndex, muteTarget(cellIndex)))));
                    setHints(hints, h);
                }
            });
            place(v, MX + i * (cw + 12), 236, cw, 118);
        }

        // The next-prayer line, with the Prayer stars pill at its end (build-12 removed the Today &
        // Qibla pill: it only opened a page the cards already tell). The line's box is 44 for 26px
        // text on purpose: build-8 gave it 32, less
        // than the font's own line box, and the tail of the "j" in "Fajr" was cut at the box's edge, so the
        // line read "Fair" while the card beside it spelled the name right.
        nextText = text(ui500, 26, Tokens.PLASTER_100);
        nextText.setIncludeFontPadding(false);
        nextText.setSingleLine(true);
        nextText.setGravity(Gravity.CENTER_VERTICAL);
        place(nextText, MX, 364, 832, 44);
        nodes[STARS] = starsButton();

        // The severe-weather warning (build-13): a deep-red pill in the one stretch of the
        // next-prayer row nothing else uses, between the line's box and the Prayer stars pill.
        // Hidden unless the forecast's own codes call for it (renderMinute decides, every minute).
        stormWarn = text(ui600, 24, Tokens.PLASTER_100);
        stormWarn.setSingleLine(true);
        stormWarn.setGravity(Gravity.CENTER);
        stormWarn.setPadding(Ui.ipx(14), 0, Ui.ipx(14), 0);
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setColor(0xFF8E2323);
        warnBg.setCornerRadius(Ui.px(14));
        stormWarn.setBackground(warnBg);
        stormWarn.setVisibility(View.GONE);
        stormWarn.setFocusable(false);
        place(stormWarn, 904, 368, 368, 36);

        buildWeatherPanel();
        buildDatesRail();

        // The favourites' label row, with the key hints at its end — inside the main column now, since the
        // dates rail holds the screen's end side.
        LinearLayout favRow = new LinearLayout(this);
        favRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView fav = caps(text(ui400, 22, Tokens.MIST_400));
        fav.setText(t.fav());
        favRow.addView(fav);
        favRow.addView(new View(this), new LinearLayout.LayoutParams(0, -2, 1));
        hints = new LinearLayout(this);
        hints.setOrientation(LinearLayout.HORIZONTAL);
        favRow.addView(hints);
        place(favRow, MX, 748, CW, 28);
        float fw = (CW - 3 * 20) / 4f;
        for (int i = 0; i < 4; i++) {
            nodes[F0 + i] = favouriteTile(i < favApps.size() ? favApps.get(i) : null, F0 + i, MX + i * (fw + 20), 782, fw);
        }

        // The More row as a slim strip under the favourites: every pick still one press away.
        float mw = (CW - 5 * 16) / 6f;
        for (int i = 0; i < 5; i++) {
            nodes[M0 + i] = moreTile(i < moreApps.size() ? moreApps.get(i) : null, M0 + i, MX + i * (mw + 16), 906, mw);
        }
        nodes[ALL] = allAppsTile(MX + 5 * (mw + 16), 906, mw);

        // The remote's road through the weather (the day cards carry ids 2000+day): Down from the pills
        // over the panel lands on the day being browsed, Down from a day lands on the favourite under it,
        // and Up from a favourite returns to the day over it. Without the wiring the system's own search
        // skipped the panel altogether, from the header rows straight to the apps.
        wxFocused = false;   // the fresh cards hold no focus yet, whatever the last build's did
        for (int n = 0; n < NODES; n++) if (nodes[n] != null) nodes[n].setId(1000 + n);
        if (nodes[STARS] != null) nodes[STARS].setNextFocusDownId(2000 + wxDay);
        for (int j = 0; j < 4; j++) if (nodes[F0 + j] != null) nodes[F0 + j].setNextFocusUpId(2000 + WX_UP[j]);


        for (int i = 0; i < NODES; i++) {
            final int n = i;
            if (nodes[i] == null) continue;
            nodes[i].setOnFocusChangeListener((v, has) -> { if (has) onNodeFocused(n); });
        }

        // The news ticker (build-12; build-13 grew it past the size a couch can read — Mo asked
        // twice for the news bigger): the stack above gives back its spare gaps — the next-prayer
        // line rides 8 higher, the week panel 22, the favourites 26 and the MORE row 36 — so the
        // MORE tiles end at 990, their focus ring at 998, and the bar lives at 1004..1076, 72 tall,
        // clear of the ring and the screen's edge. Nothing shrinks: every tile, card and font keeps
        // its build-12 size; only gaps narrow. The bar runs the main column's width only — the
        // dates rail keeps its full 790 beside it and ends at 1026, over the empty corner under
        // the bar's end.
        ticker = new Ticker(this, ui500, rtl);
        ticker.setBackgroundColor(0xCC0A1730);
        place(ticker, MX, 1004, CW + 16, 72);
        ticker.setTitles(News.titles(this));

        setContentView(root);
        lastMinute = -1;
        render(true);
        // A rebuild in front (night mode, language) gets no onResume to fill in the network's name.
        updateWifi();
        nodes[STARS].requestFocus();
    }

    /** The world clocks at the header's end: Cairo, Riyadh, Dubai and Perth, each name over its time. */
    private void buildWorldChip() {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = panelGradient();
        chip.setBackground(bg);
        String[] names = t.worldNames();
        for (int i = 0; i < WORLD_ZONES.length; i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView name = text(ui400, 20, Tokens.MIST_400);
            name.setText(names[i]);
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            name.setSingleLine(true);
            worldTime[i] = text(numbers, 30, Tokens.PLASTER_100);
            worldTime[i].setGravity(Gravity.CENTER_HORIZONTAL);
            worldTime[i].setFontFeatureSettings("tnum");
            col.addView(name);
            col.addView(worldTime[i]);
            chip.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        place(chip, 940, 40, 620, 84);
    }

    /**
     * The week weather panel: its header (the title and the current reading), seven day cards tinted by
     * their weather, and the hourly strip with the rain pill beside its label. The day cards take the
     * remote's focus — Left and Right walk the week, and the hourly strip and the rain pill follow the
     * focused day (build-9; before, the panel was information only and the remote jumped over it).
     * Filled by renderMinute from Weather's cache, with dashes until the first fetch lands.
     *
     * <p>The panel's inside is budgeted to its 322 height: 18 pad + 36 header + 10 + 148 cards + 8 +
     * 32 label row + 6 + 46 hours + 6 rain bar + 12 pad. Each card's four lines sit in 1.15 line boxes (25 + 38 + 23
     * + 23) inside 148 with its padding, so no line is cut at a card's edge as build-8 cut the rain amount.
     * Build-13 gave the strip's last 6 to the rain bar under the blocks (see renderHours): the blocks
     * ride 6 shorter for it, their two lines (40 of line boxes in 43 of room) still whole.
     */
    private void buildWeatherPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.ipx(20), Ui.ipx(18), Ui.ipx(20), Ui.ipx(12));
        panel.setBackground(panelGradient());
        panel.setClipChildren(false);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(ui600, 29, Tokens.PLASTER_100);
        title.setText(t.weekTitle(weatherPlace()));
        title.setSingleLine(true);
        header.addView(title);
        weather = text(ui500, 24, Tokens.GOLD_200);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
        wlp.setMarginStart(Ui.ipx(22));
        header.addView(weather, wlp);
        panel.addView(header, new LinearLayout.LayoutParams(-1, 36));

        LinearLayout cards = new LinearLayout(this);
        cards.setClipChildren(false);
        for (int i = 0; i < 7; i++) {
            final int dayIndex = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
            card.setPadding(Ui.ipx(10), Ui.ipx(10), Ui.ipx(10), Ui.ipx(8));
            card.setFocusable(true);
            card.setId(2000 + i);
            wxName[i] = text(ui600, 22, Tokens.PLASTER_100);
            wxTemps[i] = text(numbers, 33, Tokens.PLASTER_100);
            wxRain[i] = text(ui400, 20, Tokens.PLASTER_100);
            wxUv[i] = text(ui400, 20, Tokens.PLASTER_100);
            for (TextView v : new TextView[] {wxName[i], wxTemps[i], wxRain[i], wxUv[i]}) {
                v.setGravity(Gravity.CENTER_HORIZONTAL);
                v.setSingleLine(true);
                card.addView(v, new LinearLayout.LayoutParams(-1, -2));
            }
            lineHeight(wxName[i], 1.15f);
            lineHeight(wxTemps[i], 1.15f);
            lineHeight(wxRain[i], 1.15f);
            lineHeight(wxUv[i], 1.15f);
            // The remote's road along the week and out of it: Left and Right stay in the row (the ends
            // point at themselves, so the focus rests there), Up returns to the pills over the panel,
            // Down lands on the favourite under the card. build() points the pills' Down here.
            card.setNextFocusLeftId(2000 + Math.max(0, i - 1));
            card.setNextFocusRightId(2000 + Math.min(6, i + 1));
            card.setNextFocusUpId(1000 + STARS);
            card.setNextFocusDownId(1000 + F0 + WX_DOWN[i]);
            card.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    wxDay = dayIndex;
                    wxFocused = true;
                    if (nodes[STARS] != null) nodes[STARS].setNextFocusDownId(2000 + dayIndex);
                    v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(Tokens.DUR_FOCUS_MS)
                        .setInterpolator(Ui.EASE).start();
                    paintWxCards();
                    renderHours();
                } else {
                    wxFocused = false;
                    v.animate().scaleX(1f).scaleY(1f).setDuration(Tokens.DUR_FOCUS_MS)
                        .setInterpolator(Ui.EASE).start();
                    paintWxCards();
                }
            });
            wxCard[i] = card;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) clp.setMarginStart(Ui.ipx(12));
            cards.addView(card, clp);
        }
        LinearLayout.LayoutParams cardsLp = new LinearLayout.LayoutParams(-1, Ui.ipx(148));
        cardsLp.topMargin = Ui.ipx(10);
        panel.addView(cards, cardsLp);

        LinearLayout labelRow = new LinearLayout(this);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        hourlyLabel = caps(text(ui400, 20, Tokens.MIST_400));
        hourlyLabel.setText(t.hourlyTitle());
        labelRow.addView(hourlyLabel);
        // Build-12: the rain window is a line of gold text with a rain glyph at its start, no pill
        // behind it — it reads at a glance beside the strip's label.
        rainPill = text(ui500, 20, Tokens.GOLD_200);
        rainPill.setSingleLine(true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.setMarginStart(Ui.ipx(20));
        labelRow.addView(rainPill, rlp);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, 32);
        labelLp.topMargin = Ui.ipx(8);
        panel.addView(labelRow, labelLp);

        LinearLayout cols = new LinearLayout(this);
        cols.setClipChildren(false);
        for (int i = 0; i < 12; i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
            col.setPadding(Ui.ipx(4), Ui.ipx(2), Ui.ipx(4), Ui.ipx(1));
            hrHour[i] = text(ui400, 16, Tokens.MIST_400);
            hrBody[i] = text(ui500, 19, Tokens.PLASTER_100);
            for (TextView v : new TextView[] {hrHour[i], hrBody[i]}) {
                v.setGravity(Gravity.CENTER_HORIZONTAL);
                v.setSingleLine(true);
                col.addView(v, new LinearLayout.LayoutParams(-1, -2));
            }
            lineHeight(hrHour[i], 1.15f);
            lineHeight(hrBody[i], 1.15f);
            hrBlock[i] = col;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) clp.setMarginStart(Ui.ipx(8));
            cols.addView(col, clp);
        }
        LinearLayout.LayoutParams colsLp = new LinearLayout.LayoutParams(-1, Ui.ipx(46));
        colsLp.topMargin = Ui.ipx(6);
        panel.addView(cols, colsLp);

        // The rain bar (build-13): a bold underline under each rainy stretch of the strip, drawn
        // by RainBar from the same wet flags renderHours paints the blocks with.
        rainBar = new RainBar(this);
        panel.addView(rainBar, new LinearLayout.LayoutParams(-1, Ui.ipx(6)));

        place(panel, MX, 420, CW, 322);
    }

    /**
     * The panels' ground (build-11): lapis-700 melting into lapis-800 with the soft line around it —
     * the world chip, the week panel and the dates rail share it, so the three read as one family over
     * the gradient ground. Both stops keep mist text at 5.6:1 or better.
     */
    private GradientDrawable panelGradient() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {Tokens.LAPIS_700, Tokens.LAPIS_800});
        g.setCornerRadius(Ui.px(28));
        g.setStroke(Ui.ipx(1), Tokens.LINE_SOFT);
        return g;
    }

    /**
     * A day card's ground (build-11): its weather's gradient with the weather's glyph at the top end,
     * today's gold ring, and the focus ring while it is held. Until the first fetch lands the card is
     * plain lapis, as before.
     */
    private void paintWxCard(int i) {
        Weather.Day d = wxWeek != null && i < wxWeek.size() ? wxWeek.get(i) : null;
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.px(22));
        // Build-13: while the dates rail holds the remote, the held card's ring steps aside —
        // one thing on the screen wears the focus dress at a time (see enterRail).
        if (wxFocused && !railFocused && wxDay == i) g.setStroke(Ui.ipx(4), Tokens.FOCUS_RING_COLOR);
        else if (i == 0 && d != null) g.setStroke(Ui.ipx(3), Tokens.GOLD_400);
        if (d == null) {
            g.setColor(Tokens.LAPIS_700);
            wxCard[i].setBackground(g);
            return;
        }
        int bucket = wxBucket(d.prob, d.mm);
        int[] pair = (Tokens.night ? WX_GRAD_NIGHT : WX_GRAD)[bucket];
        g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        g.setColors(pair);
        int glyph = d.prob < 0 ? Glyphs.CLOUD : WX_GLYPHS[bucket];
        wxCard[i].setBackground(new GlyphBg(g, glyph, 0xD9FFFFFF, 0.34f, GlyphBg.END_TOP, rtl));
    }

    private void paintWxCards() {
        for (int i = 0; i < 7; i++) paintWxCard(i);
    }

    /** The forecast's place: the saved city is Brisbane, and its weather is Greenbank's, where the TV lives. */
    private String weatherPlace() {
        if ("brisbane".equals(Prefs.city(this).id)) return t.ar ? "غرينبانك" : "Greenbank";
        return t.city();
    }

    /** "Friday · 18 December 2026": the weekday is the Gregorian day's own, never the Hijri day's. */
    private String gregorianLine(Date now) {
        Locale loc = t.ar ? Locale.forLanguageTag("ar-EG-u-nu-latn") : Locale.UK;
        return t.d(new SimpleDateFormat("EEEE \u00b7 d MMMM yyyy", loc).format(now));
    }

    /** "10 Rajab 1448 AH": the Hijri date without a weekday (the Gregorian line carries the day's name). */
    private String hijriLine() {
        return t.d(day.hijriDay + " " + t.hijriMonths()[day.hijriMonth] + " " + day.hijriYear + t.hijriSuffix())
            + t.sep() + t.city();
    }

    /** A prayer card's gradient pair (day and night palettes above). */
    private int[] prayerGrad(int i) {
        return (Tokens.night ? PRAYER_GRAD_NIGHT : PRAYER_GRAD)[i];
    }

    /**
     * A day's weather bucket, from the two numbers the forecast caches (rain chance and amount — the
     * cache carries no condition code, so the buckets are read from them): a near-certain soaking is
     * heavy rain; a heavy fall the odds are unsure of is a storm; the app's own rain line (50% or a
     * millimetre) is rain; a damp chance with something in it is partly cloudy; the rest is sunny.
     * An unknown chance (prob under 0) reads as partly cloudy rather than inventing sun.
     */
    private static int wxBucket(int prob, double mm) {
        if (prob < 0) return WX_PARTLY;
        if (prob >= 90) return WX_HEAVY;
        if (mm >= 15) return WX_STORM;
        if (prob >= Weather.RAIN_PROBABILITY || mm >= 1) return WX_RAIN;
        if (prob >= 30 && mm >= 0.1) return WX_PARTLY;
        return WX_SUNNY;
    }

    private int rainBlue() {
        return Tokens.night ? 0xFF174A7A : 0xFF2470C2;
    }

    /** The rainy hours' gradient (build-11; build-13 brightened a full step, so a wet hour reads
     * against its dry lapis neighbours from across the room). */
    private int[] rainGradient() {
        return Tokens.night ? new int[] {0xFF2E74CC, 0xFF1D5590} : new int[] {0xFF4A97E0, 0xFF2E74CC};
    }

    /** c1 moved toward c2 by frac (0 keeps c1, 1 gives c2): a past prayer's card, dimmed toward the ground. */
    private static int blend(int c1, int c2, float frac) {
        int r = (int) (android.graphics.Color.red(c1) + (android.graphics.Color.red(c2) - android.graphics.Color.red(c1)) * frac);
        int g = (int) (android.graphics.Color.green(c1) + (android.graphics.Color.green(c2) - android.graphics.Color.green(c1)) * frac);
        int b = (int) (android.graphics.Color.blue(c1) + (android.graphics.Color.blue(c2) - android.graphics.Color.blue(c1)) * frac);
        return android.graphics.Color.rgb(r, g, b);
    }

    /** One upcoming occasion for the dates rail: its name, its day, the days left, and whether it is expected. */
    private static final class Occasion {
        final String name;
        final Calendar when;
        final int days;
        /** A Hijri occasion: from the calendar, so the moon has the last word on the exact day. */
        final boolean expected;

        Occasion(String name, Calendar when, int days, boolean expected) {
            this.name = name;
            this.when = when;
            this.days = days;
            this.expected = expected;
        }
    }

    /**
     * Every upcoming occasion for the dates rail, nearest first: the Islamic year from the Hijri calendar
     * (Ramadan's first day, the two Eids — expected dates, marked as such), and the saved "important_dates"
     * entries, which come in two shapes: "Name|MM-dd" recurs every year (birthdays), and "Name|yyyy-MM-dd"
     * happens once (a school term's first or last day); a one-off date that has passed does not come again.
     * A bad entry is skipped, never the list.
     */
    private java.util.List<Occasion> occasions(Date now) {
        java.util.List<Occasion> out = new ArrayList<>();
        Calendar today = Calendar.getInstance();
        today.setTime(now);
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);

        int[][] hijriTargets = {
            {IslamicCalendar.RAMADAN, 1}, {IslamicCalendar.SHAWWAL, 1}, {IslamicCalendar.DHU_AL_HIJJAH, 10}};
        String[] hijriNames = {t.ramadanBegins(), t.eidFitr(), t.eidAdha()};
        int hijriOffset = Prefs.hijriOffset(this);
        IslamicCalendar hijri = new IslamicCalendar();
        hijri.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
        for (int k = 0; k < hijriTargets.length; k++) {
            for (int d = 0; d <= 380; d++) {
                Calendar g = (Calendar) today.clone();
                g.add(Calendar.DAY_OF_MONTH, d);
                g.set(Calendar.HOUR_OF_DAY, 12);
                hijri.setTime(g.getTime());
                // The saved Hijri adjustment moves the occasion with the date Home shows (PrayerDay's rule).
                if (hijriOffset != 0) hijri.add(IslamicCalendar.DAY_OF_MONTH, hijriOffset);
                if (hijri.get(IslamicCalendar.MONTH) == hijriTargets[k][0]
                    && hijri.get(IslamicCalendar.DAY_OF_MONTH) == hijriTargets[k][1]) {
                    out.add(new Occasion(hijriNames[k], g, d, true));
                    break;
                }
            }
        }

        String saved = Prefs.of(this).getString("important_dates", "");
        if (saved != null) {
            for (String entry : saved.split(";")) {
                String[] f = entry.split("\\|");
                if (f.length != 2) continue;
                String spec = f[1].trim();
                try {
                    Calendar when = (Calendar) today.clone();
                    if (spec.matches("\\d{4}-\\d{2}-\\d{2}")) {
                        String[] ymd = spec.split("-");
                        when.set(Integer.parseInt(ymd[0]), Integer.parseInt(ymd[1]) - 1,
                            Integer.parseInt(ymd[2]));
                        if (when.before(today)) continue;
                    } else {
                        String[] md = spec.split("-");
                        if (md.length != 2) continue;
                        when.set(Calendar.MONTH, Integer.parseInt(md[0]) - 1);
                        when.set(Calendar.DAY_OF_MONTH, Integer.parseInt(md[1]));
                        if (when.before(today)) when.add(Calendar.YEAR, 1);
                    }
                    int days = (int) ((when.getTimeInMillis() - today.getTimeInMillis()) / 86_400_000L);
                    out.add(new Occasion(f[0].trim(), when, days, false));
                } catch (NumberFormatException ignored) {
                    // A bad entry: skip it, not the list.
                }
            }
        }
        out.sort((a, b) -> a.days != b.days ? Integer.compare(a.days, b.days) : a.name.compareTo(b.name));
        return out;
    }

    /**
     * The important-dates rail down the screen's end side: the next nine occasions, each a name over one
     * line carrying its day and its countdown. Information only — it never takes the remote's focus. It
     * stands where the wider layout's More strip used to reach; the strip keeps the main column, and the
     * rail outranks the room it took.
     *
     * <p>Build-11 made the entries compact at Mo's word — he asked for as many as ten in the column.
     * Ten do not fit the rail's 790 at sizes a couch can read: a name at 20 whose second line costs
     * Alexandria's full span (1.22 of the size, from the font's own metrics), the date line at 18, a
     * rule over each entry — ten of those sum past the rail before any gap is left. Nine ride with room
     * to spare: 28 of padding + the 23 title + 10 + 9 blocks of 76 + 8 gaps of 4 = 777. A block's worst
     * case — the rule and its 4, a two-line name (48), the date line (21) — sums to 73 inside its 76, so
     * no line is cut; a one-line name leaves its block airier, centred.
     */
    private void buildDatesRail() {
        FrameLayout box = new FrameLayout(this);
        railBox = box;
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setPadding(Ui.ipx(20), Ui.ipx(14), Ui.ipx(20), Ui.ipx(14));
        rail.setBackground(panelGradient());
        box.addView(rail, new FrameLayout.LayoutParams(-1, -1));
        TextView title = caps(text(ui600, 20, Tokens.GOLD_200));
        title.setText(t.datesTitle());
        title.setSingleLine(true);
        rail.addView(title, new LinearLayout.LayoutParams(-1, -2));
        lineHeight(title, 1.15f);
        for (int i = 0; i < 9; i++) {
            LinearLayout block = new LinearLayout(this);
            block.setOrientation(LinearLayout.VERTICAL);
            block.setGravity(Gravity.CENTER_VERTICAL);
            if (i > 0) {
                View rule = new View(this);
                rule.setBackgroundColor(Tokens.LINE_SOFT);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Ui.ipx(1));
                rlp.bottomMargin = Ui.ipx(4);
                block.addView(rule, rlp);
            }
            occName[i] = text(ui600, 20, Tokens.PLASTER_100);
            occName[i].setMaxLines(2);
            occName[i].setEllipsize(TextUtils.TruncateAt.END);
            // A wrapped name's second line in the same 1.15 box as every other line on the rail:
            // Alexandria's own line span is 1.22 of the size, so the spacing between the two lines is
            // scaled by 1.15 / 1.22 (0.94) to land on it.
            occName[i].setLineSpacing(0f, 0.94f);
            occLine[i] = text(ui500, 18, Tokens.GOLD_200);
            occLine[i].setSingleLine(true);
            occLine[i].setEllipsize(TextUtils.TruncateAt.END);
            block.addView(occName[i], new LinearLayout.LayoutParams(-1, -2));
            block.addView(occLine[i], new LinearLayout.LayoutParams(-1, -2));
            lineHeight(occName[i], 1.15f);
            lineHeight(occLine[i], 1.15f);
            occBlock[i] = block;
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Ui.ipx(76));
            blp.topMargin = Ui.ipx(i == 0 ? 10 : 4);
            rail.addView(block, blp);
        }
        // The scroll chips (build-12): a gold arrow at the rail's end-side corners while the window
        // is scrolled — up at the top when entries hide above, down at the bottom when more wait
        // below. Shown and hidden by paintRail; never focusable.
        chipUp = scrollChip("\u25b2");
        FrameLayout.LayoutParams cup = new FrameLayout.LayoutParams(Ui.ipx(36), Ui.ipx(26),
            Gravity.TOP | Gravity.END);
        cup.topMargin = Ui.ipx(8);
        cup.setMarginEnd(Ui.ipx(8));
        box.addView(chipUp, cup);
        chipDown = scrollChip("\u25bc");
        FrameLayout.LayoutParams cdn = new FrameLayout.LayoutParams(Ui.ipx(36), Ui.ipx(26),
            Gravity.BOTTOM | Gravity.END);
        cdn.bottomMargin = Ui.ipx(8);
        cdn.setMarginEnd(Ui.ipx(8));
        box.addView(chipDown, cdn);
        place(box, MX + CW + 16, 236, RAIL_W, 790);
    }

    /** One of the rail's scroll chips: a small gold arrow on a dark plate, hidden until paintRail shows it. */
    private TextView scrollChip(String arrow) {
        TextView v = text(ui600, 16, Tokens.GOLD_400);
        v.setText(arrow);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tokens.LAPIS_900);
        g.setCornerRadius(Ui.px(6));
        v.setBackground(g);
        v.setVisibility(View.GONE);
        v.setFocusable(false);
        return v;
    }

    /**
     * Fills the rail from {@link #occasions}: nine at a time, day and countdown together on one line.
     * Build-12: the rail scrolls — while it holds the remote it shows the window around the selection
     * ({@link #railTop}); at rest it shows the list from the top, as build-11 did. An expected
     * (Hijri) entry's line is "<date> · in <N> days" with "(expected)" small and soft after it.
     *
     * <p>Build-13 re-measured the English expected line against Alexandria Medium's own advances,
     * because build-12's still ended in an ellipsis on the real TV: its weekday format ("Mon 8 Feb
     * in 51 days" plus the suffix at 0.7) truly measures 256 of the 248 the rail leaves — the suffix
     * alone costs 70 at that size, not the ~52 build-12's sums allowed it. So the weekday gives way
     * too and the suffix drops to 0.65: the worst line the calendar can make, "30 Sep in 364 days"
     * with its suffix, measures 234 of 248.
     */
    private void renderDates(Date now) {
        java.util.List<Occasion> list = occasions(now);
        railList = list;
        if (railSel >= list.size()) railSel = Math.max(0, list.size() - 1);
        if (railTop > railSel) railTop = railSel;
        if (railTop < railSel - 8) railTop = railSel - 8;
        int maxTop = Math.max(0, list.size() - 9);
        if (railTop > maxTop) railTop = maxTop;
        int top = railFocused ? railTop : 0;
        railShownTop = top;
        Locale loc = t.ar ? Locale.forLanguageTag("ar-EG-u-nu-latn") : Locale.UK;
        SimpleDateFormat withDay = new SimpleDateFormat("EEE d MMM", loc);
        SimpleDateFormat noDay = new SimpleDateFormat("d MMM", loc);
        SimpleDateFormat withYear = new SimpleDateFormat("d MMM yyyy", loc);
        Calendar thisYear = Calendar.getInstance();
        thisYear.setTime(now);
        for (int r = 0; r < 9; r++) {
            int i = top + r;
            if (i >= list.size()) {
                occBlock[r].setVisibility(View.GONE);
                continue;
            }
            Occasion o = list.get(i);
            occBlock[r].setVisibility(View.VISIBLE);
            occName[r].setText(t.d(o.name));
            if (o.expected && !t.ar) {
                // English expected entries drop the year, the middle dot and the weekday, and the
                // suffix rides at 0.65 (see the note above): the only shape that fits the rail.
                String main = noDay.format(o.when.getTime()) + " " + t.countdown(o.days);
                String suffix = " (" + t.expectedTag() + ")";
                String full = t.d(main + suffix);
                SpannableString span = new SpannableString(full);
                int start = full.length() - suffix.length();
                span.setSpan(new RelativeSizeSpan(0.65f), start, full.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                span.setSpan(new ForegroundColorSpan(Tokens.MIST_400), start, full.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                occLine[r].setText(span);
            } else if (o.expected) {
                String main = (o.when.get(Calendar.YEAR) != thisYear.get(Calendar.YEAR) ? withYear : withDay)
                    .format(o.when.getTime()) + t.sep() + t.countdown(o.days);
                String suffix = " (" + t.expectedTag() + ")";
                String full = t.d(main + suffix);
                SpannableString span = new SpannableString(full);
                int start = full.length() - suffix.length();
                span.setSpan(new RelativeSizeSpan(0.7f), start, full.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                span.setSpan(new ForegroundColorSpan(Tokens.MIST_400), start, full.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                occLine[r].setText(span);
            } else {
                String date = (o.when.get(Calendar.YEAR) != thisYear.get(Calendar.YEAR) ? withYear : withDay)
                    .format(o.when.getTime());
                occLine[r].setText(t.d(date + t.sep() + t.countdown(o.days)));
            }
        }
        paintRail();
    }

    /** The rail's selection dress and scroll chips (build-12), in the focus tiles' own language. */
    private void paintRail() {
        for (int r = 0; r < 9; r++) {
            boolean sel = railFocused && railShownTop + r == railSel;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.px(14));
            if (sel) {
                g.setColor(Tokens.FOCUS_FILL);
                g.setStroke(Ui.ipx(3), Tokens.FOCUS_RING_COLOR);
            } else {
                g.setColor(0);
            }
            occBlock[r].setBackground(g);
            occName[r].setTextColor(sel ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100);
            occLine[r].setTextColor(sel ? Tokens.FOCUS_TEXT : Tokens.GOLD_200);
        }
        if (chipUp != null) chipUp.setVisibility(railShownTop > 0 ? View.VISIBLE : View.GONE);
        if (chipDown != null) chipDown.setVisibility(
            railList != null && railShownTop + 9 < railList.size() ? View.VISIBLE : View.GONE);
    }

    /**
     * The hourly strip and its rain pill, for the day the viewer is on ({@link #wxDay}): today's twelve
     * blocks run from the current hour, another day's from 7:00; the rainy blocks are blue, the current
     * hour is ringed (today only), and the pill says when that day's rain starts and stops. Called by
     * renderMinute and again whenever the focus moves to another day card.
     */
    private void renderHours() {
        if (hourlyLabel == null) return;
        boolean showWeather = Prefs.weather(this) && Weather.has(this);
        java.util.List<Weather.Hour> hours = Prefs.weather(this) ? Weather.hoursFor(this, wxDay) : null;
        Calendar cal = Calendar.getInstance();
        cal.setTime(now());
        int nowHour = cal.get(Calendar.HOUR_OF_DAY);
        int start = wxDay == 0 ? Math.min(nowHour, 12) : 7;
        // Build-13: the strip's wet flags first — the blocks, the stretch-start chances and the
        // rain bar under the strip all read the same twelve.
        boolean[] wet = new boolean[12];
        for (int i = 0; i < 12; i++) {
            if (hours != null) for (Weather.Hour h : hours)
                if (h.hour == start + i && h.prob >= Weather.RAIN_PROBABILITY) wet[i] = true;
        }
        if (rainBar != null) rainBar.setWet(wet);
        for (int i = 0; i < 12; i++) {
            Weather.Hour hr = null;
            if (hours != null) for (Weather.Hour h : hours) if (h.hour == start + i) { hr = h; break; }
            boolean rainy = wet[i];
            hrHour[i].setText(hr == null ? "" : t.d(t.hourName(hr.hour, h24)));
            hrHour[i].setTextColor(rainy ? Tokens.PLASTER_100 : Tokens.MIST_400);
            // Build-12: the block carries the hour and its temperature only — the chances left the
            // blocks. Build-13 makes the wet hours stand out from across the room, as Mo asked:
            // the brighter blue and a pale sky frame (the glow), the rain glyph at the top end,
            // the bold bar under the whole stretch (RainBar), and — the one chance allowed back
            // into the strip — the stretch's first block carries its probability, small and bold
            // after the temperature. Taller wet blocks were the first idea; the strip's 46 cannot
            // hold two line boxes in less, so the emphasis rides light and the bar instead.
            if (hr == null) {
                hrBody[i].setText("");
            } else if (rainy && (i == 0 || !wet[i - 1])) {
                String pct = " \u00b7 " + hr.prob + "%";
                String full = t.d(hr.temp + "\u00b0" + pct);
                SpannableString span = new SpannableString(full);
                int at = full.length() - pct.length();
                span.setSpan(new RelativeSizeSpan(0.78f), at, full.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                span.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    at, full.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                hrBody[i].setText(span);
            } else {
                hrBody[i].setText(t.d(hr.temp + "\u00b0"));
            }
            GradientDrawable g = new GradientDrawable();
            if (rainy) {
                g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
                g.setColors(rainGradient());
            } else {
                g.setColor(Tokens.LAPIS_700);
            }
            g.setCornerRadius(Ui.px(14));
            if (wxDay == 0 && hr != null && hr.hour == nowHour) g.setStroke(Ui.ipx(2), Tokens.GOLD_400);
            else if (rainy) g.setStroke(Ui.ipx(2), 0xFF8FC7FF);
            hrBlock[i].setBackground(rainy
                ? new GlyphBg(g, Glyphs.RAIN, 0xB3FFFFFF, 0.5f, GlyphBg.END_TOP, rtl) : g);
        }
        String dayName = wxDay >= 0 && wxDay < wxDayNames.length ? wxDayNames[wxDay] : "";
        hourlyLabel.setText(wxDay == 0 || dayName == null || dayName.isEmpty()
            ? t.hourlyTitle() : t.hourlyTitle(dayName));
        // The day's rainy stretches, end-exclusive: a wet hour at h covers h:00 to h+1:00.
        java.util.List<int[]> spans = new ArrayList<>();
        if (hours != null) {
            int from = -1, last = -1;
            for (Weather.Hour h : hours) {
                if (h.prob >= Weather.RAIN_PROBABILITY) {
                    if (from < 0) from = h.hour;
                    last = h.hour;
                } else if (from >= 0) {
                    spans.add(new int[] {from, last + 1});
                    from = -1;
                }
            }
            if (from >= 0) spans.add(new int[] {from, last + 1});
        }
        if (spans.isEmpty() && Prefs.weather(this)) {
            int[] window = Weather.rainWindowFor(this, wxDay);
            if (window[0] >= 0 && window[1] > window[0]) spans.add(window);
        }
        rainPill.setBackground(null);
        if (!spans.isEmpty()) {
            String line = t.rainSpan(spans.get(0)[0], spans.get(0)[1] % 24, h24);
            if (spans.size() > 1) line += t.sep() + t.rainSpanMore(spans.get(1)[0], spans.get(1)[1] % 24, h24);
            if (spans.size() > 2) line += " +";
            rainPill.setText(t.d(line));
            rainPill.setTextColor(Tokens.GOLD_200);
            rainPill.setCompoundDrawablesRelativeWithIntrinsicBounds(rainGlyphDrawable(), null, null, null);
            rainPill.setCompoundDrawablePadding(Ui.ipx(8));
        } else if (showWeather) {
            rainPill.setText(t.d(t.noRainExpected()));
            rainPill.setTextColor(Tokens.MIST_400);
            rainPill.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null);
        } else {
            rainPill.setText("");
            rainPill.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null);
        }
    }

    /**
     * The rainy stretches' underline (build-13): one bold bright bar under each run of wet blocks
     * in the hourly strip, spanning the run's whole width — the gaps between its blocks included —
     * so the rain window reads as a single object from across the room. Fed by renderHours with
     * the strip's twelve wet flags; draws nothing on a dry day. Never focusable.
     */
    private static final class RainBar extends View {
        private final boolean[] wet = new boolean[12];
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        RainBar(Context c) {
            super(c);
            paint.setColor(0xFF4EA3E8);
            setFocusable(false);
        }

        void setWet(boolean[] flags) {
            boolean changed = false;
            for (int i = 0; i < 12; i++) if (wet[i] != flags[i]) { wet[i] = flags[i]; changed = true; }
            if (changed) invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas cv) {
            super.onDraw(cv);
            float w = getWidth();
            if (w == 0) return;
            // The strip's own geometry: twelve blocks, an 8px gap between neighbours.
            float blockW = (w - 11 * Ui.px(8)) / 12f;
            float pitch = blockW + Ui.px(8);
            float mid = getHeight() / 2f, half = Ui.px(2.5f);
            int i = 0;
            while (i < 12) {
                if (!wet[i]) { i++; continue; }
                int j = i;
                while (j + 1 < 12 && wet[j + 1]) j++;
                cv.drawRoundRect(i * pitch, mid - half, j * pitch + blockW, mid + half, half, half, paint);
                i = j + 1;
            }
        }
    }

    /** The rain line's glyph (build-12): Glyphs' rain mark drawn once onto a small bitmap. */
    private android.graphics.drawable.Drawable rainGlyphDrawable() {
        if (rainGlyph == null) {
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(30, 30,
                android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(b);
            Glyphs.draw(cv, Glyphs.RAIN, 15, 15, 26, Tokens.GOLD_200);
            rainGlyph = new android.graphics.drawable.BitmapDrawable(getResources(), b);
        }
        return rainGlyph;
    }

    /** The next-prayer line, counted down every second: label, name, the time left, and when the adhan is. */
    private void updateNext(Date now) {
        if (day == null || nextText == null) return;
        long left = secondsUntil(day.nextTime, now);
        String line = nextLabel + " " + nextName + t.sep() + duration(left, true) + t.sep() + nextSub;
        if (!nextSub2.isEmpty()) line += t.sep() + nextSub2;
        nextText.setText(t.d(line));
    }

    /** The prayer stars pill: the children's star chart (KidsStarsActivity). */
    private View starsButton() {
        FocusTile b = new FocusTile(this, 36);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        TextView star = text(ui400, 30, Tokens.GOLD_400);
        star.setText("★");
        TextView label = text(ui400, 26, Tokens.PLASTER_100);
        label.setText(t.starsRow());
        row.addView(star, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.ipx(12));
        row.addView(label, lp);
        b.addView(row, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> {
            int c = f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100;
            label.setTextColor(c);
            star.setTextColor(f ? Tokens.FOCUS_TEXT : Tokens.GOLD_400);
        });
        b.setOnClickListener(v -> startActivity(new Intent(this, KidsStarsActivity.class)));
        nodeLabel[STARS] = t.starsRow();
        placeTile(b, 1288, 358, 264, 56);
        return b;
    }

    private View wifiPill() {
        FocusTile b = new FocusTile(this, 36);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.ipx(28), 0, Ui.ipx(28), 0);
        Icon icon = new Icon(this, Icon.WIFI, 2f);
        wifiName = text(ui400, 24, Tokens.PLASTER_100);
        wifiName.setTextDirection(View.TEXT_DIRECTION_LTR);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.ipx(30), Ui.ipx(30)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.ipx(14));
        row.addView(wifiName, lp);
        b.addView(row, new FrameLayout.LayoutParams(-2, -1));
        b.setLook(f -> {
            int c = f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100;
            wifiName.setTextColor(c);
            icon.setColor(c);
        });
        b.setOnClickListener(v -> startSafely(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        nodeLabel[WIFI] = t.network();
        return b;
    }

    private View settingsButton() {
        FocusTile b = new FocusTile(this, 36);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        Icon gear = new Icon(this, Icon.GEAR, 1.8f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.ipx(34), Ui.ipx(34), Gravity.CENTER);
        b.addView(gear, lp);
        b.setContentDescription(t.settings());
        b.setLook(f -> gear.setColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        b.setOnClickListener(v -> startSafely(new Intent(this, SettingsActivity.class)));
        nodeLabel[SETTINGS] = t.settings();
        placeEnd(b, 64, 44, 72, 72);
        return b;
    }

    /**
     * Night mode, beside Settings: a full moon with a star while it is off, a sun while it is on. OK switches at
     * once: every colour comes from {@link Tokens}, so Home is built again in the new palette (with the apps it
     * already has) and focus stays here.
     */
    private View nightButton() {
        FocusTile b = new FocusTile(this, 36);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        Icon icon = new Icon(this, Tokens.night ? Icon.SUN : Icon.NIGHT, 1.8f);
        b.addView(icon, new FrameLayout.LayoutParams(Ui.ipx(34), Ui.ipx(34), Gravity.CENTER));
        String label = Tokens.night ? t.nightOff() : t.nightOn();
        b.setContentDescription(label);
        b.setLook(f -> icon.setColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        b.setOnClickListener(v -> {
            Prefs.setNight(this, !Tokens.night);
            loadSettings(null);
            // Back to day: the icons kept for the rebuild drop night mode's filter (each was mutated for it).
            if (!Tokens.night) for (Drawable d : icons.values()) if (d != null) d.setColorFilter(null);
            sameApps = true;
            build();
            nodes[NIGHT].requestFocus();
        });
        nodeLabel[NIGHT] = label;
        placeEnd(b, 64 + 72 + 20, 44, 72, 72);
        return b;
    }

    /**
     * The round Inputs button before the night button, for remotes without a Source button. Opens what the Source button
     * opens, the TV's own inputs screen; where the firmware has none (the stock launcher gone, say), Afnon's panel
     * of the TV's sources. Null (no button) where it has neither.
     */
    private View inputsButton() {
        if (Inputs.list(this).isEmpty() && Inputs.screen(this) == null) return null;
        FocusTile b = new FocusTile(this, 36);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        Icon icon = new Icon(this, Icon.INPUT, 1.8f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.ipx(34), Ui.ipx(34), Gravity.CENTER);
        b.addView(icon, lp);
        b.setContentDescription(t.inputs());
        b.setLook(f -> icon.setColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        b.setOnClickListener(v -> {
            Intent screen = Inputs.screen(this);
            if (screen != null) startSafely(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else showInputsPanel(Inputs.list(this));
        });
        nodeLabel[INPUTS] = t.inputs();
        placeEnd(b, 64 + 2 * (72 + 20), 44, 72, 72);
        return b;
    }

    private View favouriteTile(String pkg, int node, float x, float y, float w) {
        if (!icons.containsKey(pkg)) icons.put(pkg, Apps.icon(this, pkg));
        // Build-11: the tile wears the app's own colour — a gradient taken from its icon (see TileTint),
        // darkened until the plaster label keeps its contrast; an icon with no colour to give keeps the
        // lapis pair. Build-12: the four favourites Mo keeps take TileTint's curated pairs instead —
        // their icons all read red, so the sampled row came out one maroon family where the approved
        // drawing gives each app its own colour. The icon and label sit centred in the tile, as in the
        // approved drawing; the tile's box, padding and icon size do not move.
        FocusTile b = new FocusTile(this, 22);
        int[] pair = TileTint.pairFor(pkg, icons.get(pkg), Tokens.night);
        if (pair != null) b.setRestGradient(pair[0], pair[1]);
        else b.setRestGradient(Tokens.LAPIS_700, Tokens.LAPIS_800);
        b.setLifted(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        // Icon over label inside 118: 16 + 44 + the label's 34 + 12 = 106 (build-8's padding and icon
        // summed to more than its tile, and the labels were cut at the tile's bottom edge).
        col.setPadding(Ui.ipx(24), Ui.ipx(16), Ui.ipx(24), Ui.ipx(12));
        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Apps.showIcon(icon, icons.get(pkg));
        String name = appName(pkg);
        TextView label = text(ui500, Apps.isLatin(name) ? 28 : 30, Tokens.PLASTER_100);
        label.setText(name);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(icon, new LinearLayout.LayoutParams(Ui.ipx(44), Ui.ipx(44)));
        col.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        col.addView(label, new LinearLayout.LayoutParams(-1, -2));
        b.addView(col, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> label.setTextColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        b.setOnClickListener(v -> { if (pkg != null) Apps.launch(this, pkg); });
        nodeLabel[node] = name;
        placeTile(b, x, y, w, 118);
        return b;
    }

    /** A rain amount for the week bar: "4" or "4.5". */
    private static String mm(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.US, "%.1f", v);
    }

    private String appName(String pkg) {
        if (pkg == null) return "";
        if (!names.containsKey(pkg)) names.put(pkg, Apps.name(this, t, pkg));
        return names.get(pkg);
    }

    private View moreTile(String pkg, int node, float x, float y, float w) {
        // The More strip stays quieter than the favourites (build-11): the lapis gradient and the same
        // soft shadow and corners, no colour of its own.
        FocusTile b = new FocusTile(this, 18);
        b.setRestGradient(Tokens.LAPIS_700, Tokens.LAPIS_800);
        b.setLifted(true);
        String name = appName(pkg);
        TextView label = text(ui400, 22, Tokens.PLASTER_100);
        label.setText(name);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        // Two lines at 22px (54) plus 12 over and under = 78, inside the strip's 84: a wrapped name used
        // to lean on the gutter over the tile's top edge.
        label.setPadding(Ui.ipx(18), Ui.ipx(12), Ui.ipx(18), Ui.ipx(12));
        label.setGravity(Gravity.BOTTOM | Gravity.START);
        b.addView(label, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> label.setTextColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        b.setOnClickListener(v -> { if (pkg != null) Apps.launch(this, pkg); });
        nodeLabel[node] = name;
        placeTile(b, x, y, w, 84);
        return b;
    }

    private View allAppsTile(float x, float y, float w) {
        FocusTile b = new FocusTile(this, 18);
        b.setRest(0, Tokens.LINE_DASH, 2).setDashed();
        TextView label = text(ui400, 22, Tokens.PLASTER_100);
        // Two lines: the dashed tile is too narrow for "All apps · N" on one.
        label.setText(t.all(appCount));
        label.setPadding(Ui.ipx(12), Ui.ipx(12), Ui.ipx(12), Ui.ipx(12));
        label.setGravity(Gravity.BOTTOM | Gravity.START);
        b.addView(label, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> label.setTextColor(f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100));
        b.setOnClickListener(v -> startActivity(new Intent(this, AllAppsActivity.class)));
        nodeLabel[ALL] = t.allTitle();
        placeTile(b, x, y, w, 84);
        return b;
    }

    // ---------------------------------------------------------------- live content

    /** Called every second. Recomputes the prayer day once a minute; the countdown changes every call. */
    private void render(boolean force) {
        Date now = now();
        long minute = now.getTime() / 60000;
        if (force || minute != lastMinute || day == null) {
            lastMinute = minute;
            day = new PrayerDay(this, now);
            renderMinute(now);
        }
        if (secondsUntil(day.nextTime, now) == 0) {
            // The prayer time has arrived: move on to the next one at once.
            day = new PrayerDay(this, new Date(now.getTime() + 1000));
            renderMinute(now);
        }
        updateNext(now);
    }

    private void renderMinute(Date now) {
        readClockFormat();
        clock.setText(displayTime(now, 0.4f));
        date1.setText(gregorianLine(now));
        date2.setText(hijriLine());
        // The world clocks in the header chip: each city's own time, always 24-hour.
        SimpleDateFormat world = new SimpleDateFormat("HH:mm", Locale.US);
        for (int i = 0; i < WORLD_ZONES.length; i++) {
            world.setTimeZone(java.util.TimeZone.getTimeZone(WORLD_ZONES[i]));
            worldTime[i].setText(t.d(world.format(now)));
        }
        // The weather: the cached Open-Meteo reading, refreshed in the background (Weather).
        Weather.refresh(this);
        News.refresh(this);
        if (ticker != null) ticker.setTitles(News.titles(this));
        boolean showWeather = Prefs.weather(this) && Weather.has(this);
        weather.setVisibility(showWeather ? View.VISIBLE : View.GONE);
        if (showWeather) {
            // Build-12: today's sun and air ride the same line — the current UV and the air's word,
            // each only when the feed gave one. Build-13: the air's feel rides it too — the current
            // humidity and wind, from the same fetch's new cache keys.
            String line = t.weatherLine(Weather.temp(this), Weather.rain(this));
            int uv = Weather.uvNow(this);
            if (uv >= 0) line += t.sep() + t.uvNow(uv);
            int aqi = Weather.aqiNow(this);
            if (aqi >= 0) line += t.sep() + t.airNow(aqi);
            int hum = Weather.humNow(this);
            if (hum >= 0) line += t.sep() + t.humNow(hum);
            int wind = Weather.windNow(this);
            if (wind >= 0) line += t.sep() + t.windNow(wind, Weather.windDir(this));
            weather.setText(t.d(line));
        }
        // The week panel: seven days from the same cached forecast, each card in its weather's colour,
        // today ringed in gold; dashes until the first fetch lands.
        java.util.List<Weather.Day> week = Prefs.weather(this) ? Weather.week(this) : null;
        wxWeek = week;
        SimpleDateFormat dayNames = new SimpleDateFormat("EEE",
            t.ar ? Locale.forLanguageTag("ar-EG-u-nu-latn") : Locale.UK);
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (int i = 0; i < 7; i++) {
            Weather.Day d = week != null && i < week.size() ? week.get(i) : null;
            String name = "\u2014", temps = "\u2014", rainLine = "", uvLine = "";
            wxDayNames[i] = "";
            if (d != null) {
                name = d.date;
                try {
                    name = dayNames.format(iso.parse(d.date));
                } catch (java.text.ParseException ignored) {
                    // The cached date as it stands.
                }
                wxDayNames[i] = name;
                temps = d.max + "\u00b0 / " + d.min + "\u00b0";
                // Build-12: chance and amount share the rain line, and the line under it is the day's
                // strongest sun — same boxes, same sizes as build-11's four lines. Build-13: when the
                // amount rides along, the word for rain gives way — measured against Alexandria
                // Regular at the card's 20px, the full "Rain 98% · 15.3 mm" runs to 194 of the ~176
                // the card leaves, and the unit was cut on the real TV ("0.7 mn"); the bare
                // "98% · 15.3 mm" measures 143, and the worst the feed can make ("100% · 99.9 mm")
                // 160. A chance with no amount keeps its word, as build-11 had it.
                rainLine = d.prob < 0 ? "\u2014" : (t.ar ? "\u0627\u0644\u0645\u0637\u0631 " : "Rain ") + d.prob + (t.ar ? "\u066a" : "%");
                if (d.mm >= 0.1) rainLine = d.prob + (t.ar ? "\u066a" : "%") + t.sep() + mm(d.mm) + (t.ar ? " \u0645\u0645" : " mm");
                if (d.uv >= 0) uvLine = t.uvDay(d.uv);
            }
            wxName[i].setText(t.d(name));
            wxName[i].setTextColor(i == 0 && d != null ? Tokens.GOLD_200 : Tokens.PLASTER_100);
            wxTemps[i].setText(t.d(temps));
            wxRain[i].setText(t.d(rainLine));
            wxUv[i].setText(t.d(uvLine));
            paintWxCard(i);
        }
        // The severe-weather warning (build-13): the feed's own daily codes — 95 thunderstorm,
        // 96/99 thunderstorm with hail — over today first, then tomorrow (the week now leads with
        // the real today, build-13, so its first two rows are the two days meant). Benign codes,
        // no warning; the pill stands beside the Prayer stars button.
        if (stormWarn != null) {
            String warn = null;
            if (week != null) {
                for (int i = 0; i < Math.min(2, week.size()) && warn == null; i++) {
                    int code = week.get(i).wcode;
                    if (code == 96 || code == 99) warn = i == 0 ? t.hailToday() : t.hailTomorrow();
                    else if (code == 95) warn = i == 0 ? t.stormToday() : t.stormTomorrow();
                }
            }
            stormWarn.setVisibility(warn == null ? View.GONE : View.VISIBLE);
            if (warn != null) stormWarn.setText(t.d(warn));
        }
        // The focused day's hours under the cards, and the dates rail down the side.
        renderHours();
        renderDates(now);


        String[] names = t.prayerNames();
        if (day.friday) names[PrayerDay.DHUHR] = t.jumuah();
        String nextTime = time(day.nextTime, 1f).toString();
        String label = t.nextPrayer(), name = names[day.nextIndex];
        String sub = t.adhanAt() + " " + nextTime + t.sep() + t.city(), sub2 = "";
        if (day.friday && day.nextIndex == PrayerDay.DHUHR) label = t.jumuahLabel();
        if (day.kahf) sub2 = t.kahf();
        if (day.ramadan) {
            sub2 = t.suhoorEnds(time(day.suhoorEnd, 1f).toString());
            if (day.nextIndex == PrayerDay.MAGHRIB) {
                label = t.iftarIn();
                name = t.iftar();
                sub = t.prayerNames()[PrayerDay.MAGHRIB] + " " + nextTime + t.sep() + t.city();
            }
        }
        // Build-12: a next prayer muted once from its card says so on this line.
        if (day.nextIndex != PrayerDay.SUNRISE
            && AdhanScheduler.muted(this, day.nextIndex, day.nextTime.getTime()))
            sub2 = sub2.isEmpty() ? t.mutedTag() : sub2 + t.sep() + t.mutedTag();
        nextLabel = label;
        nextName = name;
        nextSub = sub;
        nextSub2 = sub2;

        for (int i = 0; i < 6; i++) paintCell(i, now);
    }

    /**
     * One prayer card's paint (build-12: its own method, because focus and the mute mark repaint a
     * single card between minutes). Build-11's paint: the current prayer keeps its plaster card; every
     * other card wears its prayer's gradient (a past prayer dimmed toward the ground, as the flat tint
     * was), and the prayer's glyph stands at the card's end side in the text's own colour. A held card
     * takes the focus ring over the next prayer's gold one, and a card whose next call is muted once
     * shows the slashed bell at its tag row's end.
     */
    private void paintCell(int i, Date now) {
        if (day == null || cell[i] == null) return;
        String[] names = t.prayerNames();
        if (day.friday) names[PrayerDay.DHUHR] = t.jumuah();
        {
            String tag = i == day.nowIndex ? t.nowTag() : (i == day.nextIndex ? t.nextTag() : "");
            if (day.ramadan && i == PrayerDay.FAJR) tag = t.suhoorTag();
            if (day.ramadan && i == PrayerDay.MAGHRIB) tag = t.iftarTag();
            boolean past = i != day.nextIndex && !day.times[i].after(now);
            int fg, ring = 0;
            boolean bold;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.px(20));
            int glyphColor;
            if (i == day.nowIndex) {
                fg = Tokens.CURRENT_TEXT;
                bold = true;
                g.setColor(Tokens.CURRENT_FILL);
                glyphColor = (0x59 << 24) | (Tokens.CURRENT_TEXT & 0xFFFFFF);
            } else {
                fg = Tokens.PLASTER_100;
                bold = i == day.nextIndex;
                if (bold) ring = Tokens.GOLD_400;
                int[] pair = prayerGrad(i);
                int top = pair[0], bottom = pair[1];
                if (past) {
                    top = blend(top, Tokens.LAPIS_900, 0.45f);
                    bottom = blend(bottom, Tokens.LAPIS_900, 0.45f);
                }
                g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
                g.setColors(new int[] {top, bottom});
                glyphColor = ((past ? 0x73 : 0xE6) << 24) | (Tokens.PLASTER_100 & 0xFFFFFF);
            }
            // Build-13: the held card's focus ring steps aside while the dates rail holds the
            // remote, like the tiles' dress (see enterRail); the next prayer's gold ring stays.
            boolean cellFocus = i == focusedCell && !railFocused;
            if (cellFocus) ring = Tokens.FOCUS_RING_COLOR;
            if (ring != 0) g.setStroke(Ui.ipx(cellFocus ? 4 : 3), ring);
            cell[i].setBackground(new GlyphBg(g, PRAYER_GLYPHS[i], glyphColor, 0.52f, GlyphBg.END_CENTRE, rtl));
            cellTag[i].setText(tag);
            cellName[i].setText(names[i]);
            // English 12-hour ("12:41 PM") is too wide for a cell at 34px; Arabic's ص/م is narrow enough.
            float timeSize = Ui.px(!h24 && !t.ar ? 34 : 38);
            if (cellTime[i].getTextSize() != timeSize) {
                cellTime[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, timeSize);
                lineHeight(cellTime[i], 1.1f);
            }
            cellTime[i].setText(time(day.times[i], 0.55f));
            Typeface tf = bold ? ui600 : ui400;
            for (TextView v : new TextView[] {cellTag[i], cellName[i], cellTime[i]}) v.setTextColor(fg);
            cellTag[i].setTypeface(ui400);
            cellName[i].setTypeface(tf);
            cellTime[i].setTypeface(tf);
            if (!t.ar) cellTag[i].setLetterSpacing(0.2f);
        }
        boolean muted = i != PrayerDay.SUNRISE && AdhanScheduler.muted(this, i, muteTarget(i));
        cellNext[i].setVisibility(muted ? View.VISIBLE : View.GONE);
    }

    /**
     * The occurrence a card's OK would mute (build-12): this prayer's next one — today's where it is
     * still ahead, tomorrow's where today's has passed. Noon anchors the other day's PrayerDay, the
     * same trick the scheduler uses, so the two always name the same moment.
     */
    private long muteTarget(int i) {
        Date n = now();
        PrayerDay today = new PrayerDay(this, n);
        if (today.times[i].after(n)) return today.times[i].getTime();
        Calendar cal = Calendar.getInstance();
        cal.setTime(n);
        cal.add(Calendar.DAY_OF_MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return new PrayerDay(this, cal.getTime()).times[i].getTime();
    }

    /** OK on a prayer card (build-12): mute its next call once, or give the call back. Sunrise has no call. */
    private void toggleMute(int i) {
        if (i == PrayerDay.SUNRISE) return;
        long target = muteTarget(i);
        SharedPreferences p = Prefs.of(this);
        if (AdhanScheduler.muted(this, i, target)) p.edit().remove("mute_once_" + i).apply();
        else p.edit().putLong("mute_once_" + i, target).apply();
        AdhanScheduler.sync(this);
        lastMinute = -1;
        render(true);
    }

    private void updateWifi() {
        if (wifiName == null) return;
        String ssid = ssid();
        wifiName.setText(ssid == null ? "Wi-Fi" : ssid);
    }

    // ---------------------------------------------------------------- focus

    private void onNodeFocused(int n) {
        if (n >= F0 && n < M0) lastFav = n;
        List<String> h = new ArrayList<>();
        if (n == RADIO || n == NIGHT || n == INPUTS) {
            h.add(t.hintOk(nodeLabel[n]));
        } else if (n >= F0 && n < M0) {
            h.add(t.hintOk(t.open(nodeLabel[n])));
            h.add(t.hintMore());
        } else if (n >= M0) {
            h.add(t.hintOk(n == ALL ? nodeLabel[n] : t.open(nodeLabel[n])));
            h.add(t.hintFavs());
        } else {
            h.add(t.hintOk(nodeLabel[n]));
        }
        setHints(hints, h);
    }

    // ---------------------------------------------------------------- radio

    /** The header pill: "Radio" with a broadcast icon when off; level bars and "On air" (gold outline) when on. */
    private View radioPill() {
        FocusTile b = new FocusTile(this, 36);
        b.setRest(Tokens.LAPIS_800, Tokens.LINE_SOFT, 2);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.ipx(28), 0, Ui.ipx(28), 0);
        FrameLayout glyph = new FrameLayout(this);
        radioIcon = new Icon(this, Icon.RADIO, 2f);
        glyph.addView(radioIcon, new FrameLayout.LayoutParams(-1, -1));
        pillBars = new RadioBars(this, 3);
        glyph.addView(pillBars, new FrameLayout.LayoutParams(Ui.ipx(22), Ui.ipx(22), Gravity.CENTER));
        radioLabel = text(ui400, 24, Tokens.PLASTER_100);
        radioLabel.setSingleLine(true);
        row.addView(glyph, new LinearLayout.LayoutParams(Ui.ipx(30), Ui.ipx(30)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.ipx(14));
        row.addView(radioLabel, lp);
        b.addView(row, new FrameLayout.LayoutParams(-2, -1));
        nodes[RADIO] = b;
        b.setLook(f -> styleRadio());
        b.setOnClickListener(v -> showRadioCard());
        nodeLabel[RADIO] = t.station(Radio.station(this));
        return b;
    }

    /** Puts the pill and the open card in step with the radio. */
    private void styleRadio() {
        if (radioLabel == null || nodes[RADIO] == null) return;
        nodeLabel[RADIO] = t.station(Radio.station(this));
        int state = Radio.state();
        boolean on = Radio.on(), playing = state == Radio.PLAYING;
        boolean focused = nodes[RADIO].isFocused();
        // The pill keeps to a short word; "retrying" reads as connecting there, the card says more.
        int shown = state == Radio.RETRYING ? Radio.CONNECTING : state;
        radioLabel.setText(on ? t.radioStatus(shown) : t.radio());
        radioIcon.setVisibility(on ? View.GONE : View.VISIBLE);
        pillBars.setVisibility(on ? View.VISIBLE : View.GONE);
        pillBars.setLive(playing);
        int fg = focused ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100;
        radioLabel.setTextColor(fg);
        radioIcon.setColor(fg);
        pillBars.setColor(focused ? Tokens.FOCUS_TEXT : Tokens.GOLD_400);
        ((FocusTile) nodes[RADIO]).setRest(Tokens.LAPIS_800, on ? Tokens.GOLD_400_60 : Tokens.LINE_SOFT, 2);
        if (radioCard != null) {
            cardTitle.setText(t.station(Radio.station(this)));
            cardStatus.setText(t.stationWhere(Radio.station(this)) + t.sep() + t.radioStatus(state));
            cardBars.setLive(playing);
            playLabel.setText(on ? t.radioStop() : t.radioPlay());
            playIcon.setKind(on ? Icon.STOP : Icon.PLAY);
        }
    }

    /**
     * The card under the pill: the station, its state and live bars; Play/Stop (focused), Station and Screen off.
     * Station opens Settings' station list over Home (groups, then stations); playing radio moves to the pick. Back
     * closes the card and the radio carries on. Built like the reminder card, in the lapis of the header.
     */
    private void showRadioCard() {
        if (radioCard != null || card != null || inputsPanel != null) return;
        radioCard = new LinearLayout(this);
        radioCard.setOrientation(LinearLayout.VERTICAL);
        radioCard.setPadding(Ui.ipx(36), Ui.ipx(30), Ui.ipx(36), Ui.ipx(30));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Tokens.LAPIS_700);
        bg.setCornerRadius(Ui.px(24));
        bg.setStroke(Ui.ipx(2), Tokens.GOLD_400_60);
        radioCard.setBackground(bg);
        radioCard.setClipChildren(false);
        radioCard.setClipToPadding(false);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        cardBars = new RadioBars(this, 5);
        cardBars.setColor(Tokens.GOLD_400);
        top.addView(cardBars, new LinearLayout.LayoutParams(Ui.ipx(72), Ui.ipx(64)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView label = caps(text(ui400, 20, Tokens.MIST_400));
        label.setText(t.radio());
        cardTitle = text(displayBold, 48, Tokens.PLASTER_100);
        cardTitle.setText(t.station(Radio.station(this)));
        cardStatus = text(ui400, 24, Tokens.GOLD_400);
        words.addView(label);
        words.addView(cardTitle);
        words.addView(cardStatus);
        lineHeight(cardTitle, 1.15f);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, -2, 1);
        wlp.setMarginStart(Ui.ipx(28));
        top.addView(words, wlp);
        radioCard.addView(top);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setClipChildren(false);
        playIcon = new Icon(this, Icon.PLAY, 2f);
        playLabel = text(ui400, 24, Tokens.PLASTER_100);
        cardPlay = radioButton(playIcon, playLabel, t.radioPlay());
        cardPlay.setOnClickListener(v -> Radio.toggle(this));
        cardStation = radioButton(new Icon(this, Icon.RADIO, 2f), text(ui400, 24, Tokens.PLASTER_100), t.stationRow());
        cardStation.setOnClickListener(v -> chooseStation(this::styleRadio));
        cardDark = radioButton(new Icon(this, Icon.MOON, 2f), text(ui400, 24, Tokens.PLASTER_100), t.screenOff());
        cardDark.setOnClickListener(v -> {
            closeRadioCard(true);
            ScreenOffActivity.start(this);
        });
        float r = FocusTile.REACH;
        buttons.addView(cardPlay, new LinearLayout.LayoutParams(-2, Ui.ipx(68 + 2 * r)));
        for (FocusTile b : new FocusTile[] {cardStation, cardDark}) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, Ui.ipx(68 + 2 * r));
            blp.setMarginStart(Ui.ipx(16 - 2 * r));
            buttons.addView(b, blp);
        }
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.topMargin = Ui.ipx(28 - r);
        blp.setMarginStart(-Ui.ipx(r));
        radioCard.addView(buttons, blp);

        TextView note = text(ui400, 20, Tokens.MIST_400);
        note.setText(t.radioNote());
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.topMargin = Ui.ipx(20 - r);
        radioCard.addView(note, nlp);

        // Hangs from the header, end-aligned with the Settings button, over the dates and the prayer strip.
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.ipx(720), -2, Gravity.TOP | Gravity.END);
        lp.setMarginEnd(Ui.ipx(64));
        lp.topMargin = Ui.ipx(44 + 72 + 24);
        root.addView(radioCard, lp);
        for (View n : nodes) if (n != null) n.setFocusable(false);
        styleRadio();
        cardPlay.requestFocus();
        cardHints(cardPlay);
    }

    private void cardHints(View focused) {
        if (radioCard == null || hints == null) return;
        List<String> h = new ArrayList<>();
        h.add(t.hintOk(focused == cardDark ? t.screenOff() : focused == cardStation ? t.stationRow()
            : (Radio.on() ? t.radioStop() : t.radioPlay())));
        h.add(t.hintClose());
        setHints(hints, h);
    }

    @Override
    LinearLayout hintLine() {
        return hints;
    }

    /** The station list over the card: the card's buttons step aside, then Station takes focus back. */
    @Override
    void onChooser(boolean open) {
        if (radioCard == null) return;
        for (View b : new View[] {cardPlay, cardStation, cardDark}) b.setFocusable(!open);
        if (!open) cardStation.requestFocus();
    }

    /** A 68px pill on the card with an icon: lapis at rest, gold when focused. */
    private FocusTile radioButton(Icon icon, TextView v, String label) {
        FocusTile b = new FocusTile(this, 34);
        b.setRest(Tokens.LAPIS_900, Tokens.LINE_SOFT, 2);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.ipx(28), 0, Ui.ipx(32), 0);
        v.setText(label);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.ipx(26), Ui.ipx(26)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.ipx(12));
        row.addView(v, lp);
        b.addView(row, new FrameLayout.LayoutParams(-2, -1));
        b.setLook(f -> {
            int c = f ? Tokens.FOCUS_TEXT : Tokens.PLASTER_100;
            v.setTextColor(c);
            icon.setColor(c);
            if (f) cardHints(b);
        });
        return b;
    }

    private void closeRadioCard(boolean focusPill) {
        if (radioCard == null) return;
        if (chooser != null) closeChooser();
        root.removeView(radioCard);
        radioCard = null;
        for (View n : nodes) if (n != null) n.setFocusable(true);
        if (focusPill) nodes[RADIO].requestFocus();
    }

    // ---------------------------------------------------------------- inputs

    /**
     * design/Inputs.dc.html: a 600px panel on the end side over a scrim, one row per source with its badge, name
     * and whether something is plugged in. OK switches to it, Back closes; the first row takes focus.
     */
    private void showInputsPanel(List<Inputs.Source> sources) {
        // The button can outlive the sources it was made for (none listed now): nothing to show.
        if (inputsPanel != null || card != null || sources.isEmpty()) return;
        closeRadioCard(false);
        inputsPanel = new FrameLayout(this);
        inputsPanel.setBackgroundColor(Tokens.SCRIM_PANEL);
        inputsPanel.setClipChildren(false);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPaddingRelative(Ui.ipx(56), Ui.ipx(56), Ui.ipx(48), Ui.ipx(56));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Tokens.LAPIS_800);
        bg.setStroke(Ui.ipx(2), Tokens.GOLD_400_60);
        panel.setBackground(bg);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Icon mihrab = new Icon(this, Icon.MIHRAB, 1.4f);
        mihrab.setColor(Tokens.GOLD_400);
        head.addView(mihrab, new LinearLayout.LayoutParams(Ui.ipx(56), Ui.ipx(56)));
        TextView title = text(displayBold, 56, Tokens.PLASTER_100);
        title.setText(t.inputs());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMarginStart(Ui.ipx(18));
        head.addView(title, tlp);
        lineHeight(title, 1.1f);
        panel.addView(head);

        // The rows scroll if a TV lists more than fit; moving focus to a row brings it into view.
        float r = FocusTile.REACH;
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        inputRows.clear();
        for (Inputs.Source s : sources) {
            FocusTile row = inputRow(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.ipx(104 + 2 * r));
            if (!inputRows.isEmpty()) lp.topMargin = Ui.ipx(14 - 2 * r);
            rows.addView(row, lp);
            inputRows.add(row);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(rows);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 0, 1);
        slp.topMargin = Ui.ipx(32 - r);
        slp.setMarginStart(-Ui.ipx(r));
        slp.setMarginEnd(-Ui.ipx(r));
        panel.addView(scroll, slp);

        LinearLayout panelHints = new LinearLayout(this);
        List<String> h = new ArrayList<>();
        h.add(t.hintOk(t.inputSwitch()));
        h.add(t.hintClose());
        setHints(panelHints, h);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = Ui.ipx(24);
        panel.addView(panelHints, hlp);

        inputsPanel.addView(panel, new FrameLayout.LayoutParams(Ui.ipx(600), -1, Gravity.END));
        root.addView(inputsPanel, new FrameLayout.LayoutParams(-1, -1));
        for (View n : nodes) if (n != null) n.setFocusable(false);
        inputRows.get(0).requestFocus();
    }

    /**
     * One source: a badge (H1, AV…), its name over Connected / Not connected, and a dot that is filled when on.
     * Where the TV doesn't report it, just the badge and the name.
     */
    private FocusTile inputRow(Inputs.Source s) {
        FocusTile b = new FocusTile(this, Tokens.RADIUS_ROW);
        b.setRest(0, 0, 0).setFocusScale(Tokens.FOCUS_SCALE_ROW);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.ipx(24), 0, Ui.ipx(24), 0);

        TextView badge = text(ui600, 16, Tokens.PLASTER_100);
        badge.setText(s.badge);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setTextDirection(View.TEXT_DIRECTION_LTR);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Tokens.LAPIS_900);
        badgeBg.setCornerRadius(Ui.px(Tokens.RADIUS_BADGE));
        badge.setBackground(badgeBg);
        row.addView(badge, new LinearLayout.LayoutParams(Ui.ipx(60), Ui.ipx(44)));

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        boolean known = s.connected != null, on = !known || s.connected;
        int rest = on ? Tokens.PLASTER_100 : Tokens.MIST_400;
        TextView name = text(ui500, 30, rest);
        name.setText(s.tuner ? t.inputChannels() : s.name);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView status = text(ui400, 20, rest);
        status.setText(on ? t.inputOn() : t.inputOff());
        status.setAlpha(0.8f);
        words.addView(name);
        if (known) words.addView(status);
        lineHeight(name, 1.2f);
        if (known) ((LinearLayout.LayoutParams) status.getLayoutParams()).topMargin += Ui.ipx(4);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, -2, 1);
        wlp.setMarginStart(Ui.ipx(20));
        wlp.setMarginEnd(Ui.ipx(20));
        row.addView(words, wlp);

        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dot.setBackground(dotBg);
        if (known) row.addView(dot, new LinearLayout.LayoutParams(Ui.ipx(14), Ui.ipx(14)));

        b.addView(row, new FrameLayout.LayoutParams(-1, -1));
        b.setLook(f -> {
            int fg = f ? Tokens.LAPIS_900 : rest;
            name.setTextColor(fg);
            status.setTextColor(fg);
            badge.setTextColor(f ? Tokens.GOLD_400 : Tokens.PLASTER_100);
            badgeBg.setStroke(f ? 0 : Ui.ipx(1), Tokens.LINE_SOFT);
            if (on) {
                dotBg.setColor(f ? Tokens.LAPIS_900 : Tokens.GOLD_400);
                dotBg.setStroke(0, 0);
            } else {
                dotBg.setColor(0);
                dotBg.setStroke(Ui.ipx(2), f ? Tokens.LAPIS_900 : Tokens.MIST_400);
            }
        });
        b.setOnClickListener(v -> {
            closeInputsPanel(true);
            startSafely(new Intent(s.open).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        return b;
    }

    private void closeInputsPanel(boolean focusButton) {
        if (inputsPanel == null) return;
        root.removeView(inputsPanel);
        inputsPanel = null;
        inputRows.clear();
        for (View n : nodes) if (n != null) n.setFocusable(true);
        if (focusButton && nodes[INPUTS] != null) nodes[INPUTS].requestFocus();
    }

    // ---------------------------------------------------------------- reminder card

    /** "Asr in 13 minutes" at the bottom end, over the apps; it takes focus until Got it, Today's prayers or Back. */
    private void showReminder() {
        if (card != null) dismissReminder();
        closeRadioCard(false);
        closeInputsPanel(false);
        Date now = new Date();
        day = new PrayerDay(this, now);
        cardFor = day.nextTime;
        readClockFormat();

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.ipx(36), Ui.ipx(32), Ui.ipx(36), Ui.ipx(32));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Tokens.CARD_FILL);
        bg.setCornerRadius(Ui.px(24));
        bg.setStroke(Ui.ipx(6), Tokens.ON_PLASTER_BORDER);
        card.setBackground(bg);
        card.setClipChildren(false);
        card.setClipToPadding(false);

        String[] names = t.prayerNames();
        if (day.friday) names[PrayerDay.DHUHR] = t.jumuah();
        TextView label = caps(text(ui400, 20, Tokens.ON_PLASTER_LABEL));
        label.setText(t.apLabel());
        TextView title = text(displayBold, 52, Tokens.CARD_TEXT);
        title.setText(t.apTitle(names[day.nextIndex], Reminders.minutesLeft(day, now), duration(secondsUntil(day.nextTime, now), false)));
        TextView sub = text(ui400, 24, Tokens.ON_PLASTER_SECONDARY);
        sub.setText(t.apSub(time(day.nextTime, 1f)));
        card.addView(label);
        card.addView(title);
        card.addView(sub);
        lineHeight(title, 1.15f);
        ((LinearLayout.LayoutParams) sub.getLayoutParams()).topMargin += Ui.ipx(6);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setClipChildren(false);
        cardOk = cardButton(t.apOk(), true);
        cardOk.setOnClickListener(v -> dismissReminder());
        cardDay = cardButton(t.dayTitle(), false);
        cardDay.setOnClickListener(v -> {
            dismissReminder();
            startSafely(new Intent(this, PrayerDayActivity.class));
        });
        float r = FocusTile.REACH;
        buttons.addView(cardOk, new LinearLayout.LayoutParams(-2, Ui.ipx(68 + 2 * r)));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, Ui.ipx(68 + 2 * r));
        dlp.setMarginStart(Ui.ipx(16 - 2 * r));
        buttons.addView(cardDay, dlp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.topMargin = Ui.ipx(24 - r);
        blp.setMarginStart(-Ui.ipx(r));
        card.addView(buttons, blp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.ipx(680), -2, Gravity.BOTTOM | Gravity.END);
        lp.setMarginEnd(Ui.ipx(96));
        lp.bottomMargin = Ui.ipx(56);
        root.addView(card, lp);
        for (View n : nodes) if (n != null) n.setFocusable(false);
        cardOk.requestFocus();
        List<String> h = new ArrayList<>();
        h.add(t.hintOk(t.apOk()));
        h.add(t.hintBackHome().replace(t.home(), t.dismiss()));
        setHints(hints, h);
    }

    /** A 68px pill on the cream card: lapis (Got it) or outlined; gold when focused. */
    private FocusTile cardButton(String label, boolean filled) {
        FocusTile b = new FocusTile(this, 34);
        b.setRest(filled ? Tokens.LAPIS_900 : 0, Tokens.ON_PLASTER_BUTTON_BORDER, filled ? 0 : 2);
        TextView v = text(ui400, 24, filled ? Tokens.PLASTER_100 : Tokens.CARD_TEXT);
        v.setText(label);
        v.setGravity(Gravity.CENTER);
        v.setPadding(Ui.ipx(32), 0, Ui.ipx(32), 0);
        b.addView(v, new FrameLayout.LayoutParams(-2, -1));
        b.setLook(f -> v.setTextColor(f ? Tokens.FOCUS_TEXT : (filled ? Tokens.PLASTER_100 : Tokens.CARD_TEXT)));
        return b;
    }

    private void dismissReminder() {
        if (card == null) return;
        root.removeView(card);
        card = null;
        for (View n : nodes) if (n != null) n.setFocusable(true);
        nodes[STARS].requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        // Source, where the firmware leaves it to the app in front (CVTE) and nothing else opens the source menu.
        if (k == KeyEvent.KEYCODE_TV_INPUT) {
            Intent source = FirmwareKeys.sourceMenu(this);
            if (source != null) {
                if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
                    try {
                        startActivity(source.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (RuntimeException ignored) {
                        // Not exported or gone after all; the key just does nothing.
                    }
                }
                return true;
            }
        }
        // The 15-minute reminder (build-12) stands over everything: any key takes it down.
        if (preReminder != null) {
            if (e.getAction() == KeyEvent.ACTION_UP) dismissPreReminder();
            return true;
        }
        // The station list (from the radio card): Back steps back, Up/Down move through it.
        if (chooser != null) return chooserKey(e);
        if (inputsPanel != null) {
            if (k == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) closeInputsPanel(true);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                int i = inputRows.indexOf(getCurrentFocus());
                int to = i < 0 ? 0 : i + (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
                if (e.getAction() == KeyEvent.ACTION_DOWN && to >= 0 && to < inputRows.size()) inputRows.get(to).requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return super.dispatchKeyEvent(e);
        }
        if (radioCard != null) {
            if (k == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) closeRadioCard(true);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                // Play, Station, Screen off from the start side; toward the end is Left in Arabic.
                boolean toEnd = (k == KeyEvent.KEYCODE_DPAD_RIGHT) != rtl;
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    View[] row = {cardPlay, cardStation, cardDark};
                    int i = java.util.Arrays.asList(row).indexOf(getCurrentFocus());
                    row[i < 0 ? 0 : Math.max(0, Math.min(row.length - 1, i + (toEnd ? 1 : -1)))].requestFocus();
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) return true;
            return super.dispatchKeyEvent(e);
        }
        if (card != null) {
            if (k == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) dismissReminder();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                // Got it sits at the start; toward the end is Today's prayers (Left in Arabic).
                boolean toEnd = (k == KeyEvent.KEYCODE_DPAD_RIGHT) != rtl;
                if (e.getAction() == KeyEvent.ACTION_DOWN) (toEnd ? cardDay : cardOk).requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) return true;
            return super.dispatchKeyEvent(e);
        }
        if (k == KeyEvent.KEYCODE_BACK) {
            // Back out of the dates rail returns to where it was entered from (build-12: Prayer
            // stars; build-13: any right-edge tile); elsewhere on Home, Back returns focus to
            // Prayer stars and never leaves Home.
            if (railFocused) {
                if (e.getAction() == KeyEvent.ACTION_UP) exitRail();
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP) nodes[STARS].requestFocus();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) move(k);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** design/FocusMap.dc.html, written for LTR; in Arabic every Left/Right swaps. */
    private void move(int key) {
        if (rtl && key == KeyEvent.KEYCODE_DPAD_LEFT) key = KeyEvent.KEYCODE_DPAD_RIGHT;
        else if (rtl && key == KeyEvent.KEYCODE_DPAD_RIGHT) key = KeyEvent.KEYCODE_DPAD_LEFT;
        boolean left = key == KeyEvent.KEYCODE_DPAD_LEFT, right = key == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean up = key == KeyEvent.KEYCODE_DPAD_UP, down = key == KeyEvent.KEYCODE_DPAD_DOWN;
        // The dates rail (build-12) holds the remote while it is in it: Up and Down walk its whole
        // list, Left steps back out to wherever it was entered from (build-13), Right rests. It is
        // read first (build-13): the rail can now be entered from a day card or a prayer card, and
        // the real focus stays on that card — its own branch below would steal the keys back.
        if (railFocused) {
            if (up) moveRail(-1);
            else if (down) moveRail(1);
            else if (left) exitRail();
            return;
        }
        // The day cards are not nodes, and this map is the only road the remote travels: dispatchKeyEvent
        // takes every D-pad press, so the framework's focus search — the only thing that reads the cards'
        // nextFocus ids — never runs. Build-9 wired those ids and the panel stayed unreachable, Down from
        // the pills still landing on the first favourite. So the road along the week and out of it is drawn
        // here like every other road: Left and Right walk the cards and rest at the ends, Up returns to the
        // pills over the panel, Down lands on the favourite under the card — the targets the ids name.
        int day = currentWxCard();
        if (day >= 0) {
            // Build-13: the week's last card is the main column's right edge — Right there steps
            // into the dates rail instead of resting, like every other right edge on the screen.
            if (right && day == 6) { enterRail(wxCard[6]); return; }
            View to = left ? wxCard[Math.max(0, day - 1)] : right ? wxCard[Math.min(6, day + 1)]
                : up ? nodes[STARS] : nodes[F0 + WX_DOWN[day]];
            if (to != null) to.requestFocus();
            return;
        }
        // The prayer cards (build-12): Left and Right walk the six and rest at the ends, Down returns
        // to Prayer stars, and Up leaves by the nearest header pill — Maghrib to the radio, Isha to
        // Wi-Fi; the other cards have nothing over them and rest.
        int cellI = currentCell();
        if (cellI >= 0) {
            if (left) { if (cellI > 0) cell[cellI - 1].requestFocus(); }
            else if (right) { if (cellI < 5) cell[cellI + 1].requestFocus(); else enterRail(cell[5]); }
            else if (down) nodes[STARS].requestFocus();
            else if (up) {
                if (cellI == 4) nodes[RADIO].requestFocus();
                else if (cellI == 5) nodes[WIFI].requestFocus();
            }
            return;
        }
        int from = currentNode();
        if (from < 0) { nodes[STARS].requestFocus(); return; }
        int to = -1;
        switch (from) {
            case STARS:
                if (right) { enterRail(nodes[STARS]); return; }
                to = up ? WIFI : -1;
                break;
            case RADIO: to = right ? WIFI : down ? STARS : -1; break;
            case WIFI: to = left ? RADIO : right ? (nodes[INPUTS] != null ? INPUTS : NIGHT) : down ? STARS : -1; break;
            case INPUTS: to = left ? WIFI : right ? NIGHT : down ? F0 + 3 : -1; break;
            case NIGHT: to = left ? (nodes[INPUTS] != null ? INPUTS : WIFI) : right ? SETTINGS : down ? F0 + 3 : -1; break;
            case SETTINGS:
                // The header's last tile: Right has nowhere further to go but the rail (build-13).
                if (right) { enterRail(nodes[SETTINGS]); return; }
                to = left ? NIGHT : down ? F0 + 3 : -1;
                break;
            default:
                if (from >= F0 && from < M0) {
                    int i = from - F0;
                    if (left) to = i == 0 ? -1 : from - 1;
                    else if (right) { if (i == 3) { enterRail(nodes[from]); return; } to = from + 1; }
                    else if (up) { wxCard[WX_UP[i]].requestFocus(); return; }
                    else to = M0 + new int[] {0, 1, 3, 4}[i];
                } else {
                    int i = from - M0;
                    if (left) to = i == 0 ? -1 : from - 1;
                    else if (right) { if (from == ALL) { enterRail(nodes[ALL]); return; } to = from + 1; }
                    else if (up) to = lastFav;
                    else to = -1;
                }
        }
        // Down from the pill over the panel lands on the day being browsed (today until a card is held).
        if (down && from == STARS) { wxCard[wxDay].requestFocus(); return; }
        if (to >= 0 && nodes[to] != null) nodes[to].requestFocus();
    }

    private int currentNode() {
        View f = getCurrentFocus();
        for (int i = 0; i < NODES; i++) if (nodes[i] == f) return i;
        return -1;
    }

    /** The prayer card holding the remote's focus, or -1: the cards are not nodes either. */
    private int currentCell() {
        View f = getCurrentFocus();
        for (int i = 0; i < 6; i++) if (cell[i] == f) return i;
        return -1;
    }

    /**
     * Into the dates rail (build-12: Right from Prayer stars; build-13: Right at any right edge of
     * the screen — the last prayer card, the week's last day card, the header's Settings tile, the
     * last favourite and the All apps tile — because Mo could only reach the rail from the one pill).
     * The remote stays on the tile it came from — the rail is a region, not a view — and move() reads
     * railFocused while it lasts. From Prayer stars the selection resumes where the session left it,
     * as build-12 had it; from anywhere else the rail opens on the entry nearest the tile's height,
     * so a press Right from the bottom rows lands near the bottom of the list, not back at its top.
     */
    private void enterRail(View from) {
        if (railList == null || railList.isEmpty()) return;
        railFrom = from;
        railHints = new ArrayList<>();
        if (hints != null) for (int i = 0; i < hints.getChildCount(); i++)
            railHints.add(((TextView) hints.getChildAt(i)).getText().toString());
        if (from != nodes[STARS]) railSel = nearestRailRow(from);
        railFocused = true;
        // Build-13: the tile the rail was entered from gives up its focus dress while the rail
        // holds the remote — its ring beside the rail's gold selection read as two focuses at
        // once on the real TV (the Prayer stars pill above all). The real focus never moves;
        // exitRail hands the dress back.
        if (from instanceof FocusTile) ((FocusTile) from).setRingHidden(true);
        paintWxCards();
        if (focusedCell >= 0) paintCell(focusedCell, now());
        renderDates(now());
        List<String> h = new ArrayList<>();
        h.add(t.hintBackHome());
        setHints(hints, h);
    }

    /** The rail entry nearest a view's vertical centre, among the rows the rail shows at rest. */
    private int nearestRailRow(View from) {
        if (from == null || railList == null || railList.isEmpty()) return railSel;
        int[] loc = new int[2];
        from.getLocationInWindow(loc);
        int centre = loc[1] + from.getHeight() / 2;
        int best = 0, bestOff = Integer.MAX_VALUE;
        for (int r = 0; r < 9 && r < railList.size(); r++) {
            if (occBlock[r] == null) continue;
            occBlock[r].getLocationInWindow(loc);
            int off = Math.abs(loc[1] + occBlock[r].getHeight() / 2 - centre);
            if (off < bestOff) { bestOff = off; best = r; }
        }
        return best;
    }

    /**
     * Out of the rail (build-12: back to Prayer stars; build-13: back to the tile it was entered
     * from, with that tile's hints — the real focus never left it). The rail renders from the top
     * again, selection kept; Prayer stars keeps its build-12 road home.
     */
    private void exitRail() {
        railFocused = false;
        renderDates(now());
        View back = railFrom;
        railFrom = null;
        // The entered-from tile takes its focus dress back (build-13; see enterRail).
        if (back instanceof FocusTile) ((FocusTile) back).setRingHidden(false);
        paintWxCards();
        if (focusedCell >= 0) paintCell(focusedCell, now());
        if (back != null && back != nodes[STARS]) {
            if (railHints != null) setHints(hints, railHints);
            railHints = null;
            return;
        }
        railHints = null;
        onNodeFocused(STARS);
    }

    /** One step along the rail's full list; the window follows the selection (renderDates). */
    private void moveRail(int d) {
        if (railList == null || railList.isEmpty()) return;
        railSel = Math.max(0, Math.min(railList.size() - 1, railSel + d));
        renderDates(now());
    }

    /**
     * The 15-minute reminder over Home (build-12): the prayer's name large over its "in 15 minutes",
     * on a lapis card with a gold edge, centred. Any key takes it down (dispatchKeyEvent), and the
     * tick takes it down after about 25 seconds; either way focus returns to Prayer stars.
     */
    private void showPreReminder(int prayer, long at) {
        if (prayer < 0 || prayer > 5 || prayer == PrayerDay.SUNRISE || root == null) return;
        if (preReminder != null) dismissPreReminder();
        String[] names = t.prayerNames();
        PrayerDay d = new PrayerDay(this, now());
        if (d.friday) names[PrayerDay.DHUHR] = t.jumuah();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.ipx(56), Ui.ipx(40), Ui.ipx(56), Ui.ipx(40));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {Tokens.LAPIS_700, Tokens.LAPIS_800});
        g.setCornerRadius(Ui.px(28));
        g.setStroke(Ui.ipx(3), Tokens.GOLD_400);
        box.setBackground(g);
        TextView name = text(ui600, 64, Tokens.PLASTER_100);
        name.setText(t.d(names[prayer]));
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        name.setSingleLine(true);
        box.addView(name, new LinearLayout.LayoutParams(-2, -2));
        TextView sub = text(ui500, 34, Tokens.GOLD_200);
        sub.setText(t.d(t.reminderIn()));
        sub.setGravity(Gravity.CENTER_HORIZONTAL);
        sub.setSingleLine(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.topMargin = Ui.ipx(12);
        box.addView(sub, slp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.ipx(760),
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(box, lp);
        preReminder = box;
        preReminderShownAt = System.currentTimeMillis();
    }

    /** The reminder down again, focus back on Prayer stars. */
    private void dismissPreReminder() {
        if (preReminder == null) return;
        root.removeView(preReminder);
        preReminder = null;
        if (nodes[STARS] != null) nodes[STARS].requestFocus();
    }

    /** The day card holding the remote's focus, or -1: the cards are not nodes, so currentNode misses them. */
    private int currentWxCard() {
        View f = getCurrentFocus();
        for (int i = 0; i < 7; i++) if (wxCard[i] == f) return i;
        return -1;
    }

    // ---------------------------------------------------------------- apps

    private String appsKey() {
        return Apps.favourites(this) + "|" + Apps.installed(this).size();
    }
}
