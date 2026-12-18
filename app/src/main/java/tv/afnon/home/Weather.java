package tv.afnon.home;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Home's weather (Settings → Display → Today's weather), from Open-Meteo (no key): the current temperature
 * and today's rain chance in the week panel's header, the seven-day panel (each day's rain chance and amount,
 * and its warmest and coldest), and the hourly strip (each hour's temperature and rain chance, and the hours
 * the rain runs) for whichever of the seven days has the viewer's eye — the strip follows the focused day
 * card, so every day's hours are cached, not only today's. Fetched at most once every three hours and cached
 * in the settings — except that a cache with no week in it (an older build's, or a first run) is fetched again
 * at once, so the panel never waits out the three hours for its first week. Offline it fails silently and the
 * last reading stays on screen.
 *
 * <p>The feed is a single method ({@link #forecastUrl}) answering in Open-Meteo's JSON shape, so a Bureau of
 * Meteorology feed can take its place later by being read into the same shape; Open-Meteo is the source that
 * works today.
 */
final class Weather {
    private Weather() {}

    private static final long CACHE_MS = 3 * 3_600_000L;
    /**
     * An hour counts as rainy when its chance of rain reaches this. Open-Meteo's hourly
     * precipitation_probability is the chance of at least 0.1 mm in that hour, so 50 is "more likely than
     * not". Where the feed gives no probabilities, any precipitation in the hour counts instead.
     */
    static final int RAIN_PROBABILITY = 50;

    private static boolean fetching;

    /** One day of the week bar. prob is -1 when the feed gave no chance for that day. */
    static final class Day {
        final String date;
        final int max, min, prob;
        final double mm;

        Day(String date, int max, int min, int prob, double mm) {
            this.date = date;
            this.max = max;
            this.min = min;
            this.prob = prob;
            this.mm = mm;
        }
    }

    /** One hour of today's strip. prob is -1 when the feed gave no chance for that hour. */
    static final class Hour {
        final int hour, temp, prob;

        Hour(int hour, int temp, int prob) {
            this.hour = hour;
            this.temp = temp;
            this.prob = prob;
        }
    }

    static boolean has(Context c) {
        return Prefs.of(c).contains("wx_temp");
    }

    /** The cached temperature, rounded. */
    static int temp(Context c) {
        return Math.round(Prefs.of(c).getFloat("wx_temp", 0));
    }

    /** The cached rain chance for today, or -1 when Open-Meteo gave none. */
    static int rain(Context c) {
        return Prefs.of(c).getInt("wx_rain", -1);
    }

    /** The seven cached days, today first, or null before the first successful fetch. */
    static List<Day> week(Context c) {
        String saved = Prefs.of(c).getString("wx_week", null);
        if (saved == null) return null;
        List<Day> out = new ArrayList<>();
        for (String row : saved.split(";")) {
            String[] f = row.split("\\|");
            if (f.length != 5) continue;
            try {
                out.add(new Day(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                    Integer.parseInt(f[3]), Double.parseDouble(f[4])));
            } catch (NumberFormatException ignored) {
                // A half-written cache entry: skip the day rather than the week.
            }
        }
        return out.isEmpty() ? null : out;
    }

    /** Today's cached hours (0–23, in order), or null before the first successful fetch that brought them. */
    static List<Hour> hours(Context c) {
        return parseHours(Prefs.of(c).getString("wx_hours", null));
    }

    /**
     * One of the week's cached hours: day 0 is today (the same reading as {@link #hours}), 1 is tomorrow,
     * and so on to 6. Null before a fetch has brought that day's hours — a cache from before build-9 holds
     * only today's, and {@link #refresh} fetches again at once to fill the rest.
     */
    static List<Hour> hoursFor(Context c, int day) {
        if (day <= 0) return hours(c);
        return parseHours(Prefs.of(c).getString("wx_hours_" + day, null));
    }

    private static List<Hour> parseHours(String saved) {
        if (saved == null) return null;
        List<Hour> out = new ArrayList<>();
        for (String row : saved.split(";")) {
            String[] f = row.split("\\|");
            if (f.length != 3) continue;
            try {
                out.add(new Hour(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2])));
            } catch (NumberFormatException ignored) {
                // A half-written cache entry: skip the hour rather than the day.
            }
        }
        return out.isEmpty() ? null : out;
    }

    /** The hour today's rain starts (0–23), or -1 when no hour today is rainy (see {@link #RAIN_PROBABILITY}). */
    static int rainFrom(Context c) {
        return Prefs.of(c).getInt("wx_rain_from", -1);
    }

    /** The hour today's rain stops (1–24): the hour after its last rainy one. */
    static int rainTo(Context c) {
        return Prefs.of(c).getInt("wx_rain_to", -1);
    }

    /** One day's rain window, {the hour the rain starts, the hour after it stops}; {-1, -1} on a dry day. */
    static int[] rainWindowFor(Context c, int day) {
        if (day <= 0) return new int[] {rainFrom(c), rainTo(c)};
        SharedPreferences p = Prefs.of(c);
        return new int[] {p.getInt("wx_rain_from_" + day, -1), p.getInt("wx_rain_to_" + day, -1)};
    }

    /**
     * Starts a fetch when the cache is stale, or at once when it holds no week (or no hours, or only today's
     * hours) yet — an older build's cache, or a first run: the panel must not wait out the three hours for
     * its first week, nor the strip for the other days' hours.
     * A no-op while one runs or the weather is off.
     */
    static void refresh(Context c) {
        if (!Prefs.weather(c) || fetching) return;
        SharedPreferences p = Prefs.of(c);
        boolean fresh = System.currentTimeMillis() - p.getLong("wx_at", 0) < CACHE_MS;
        if (fresh && p.contains("wx_week") && p.contains("wx_hours") && p.contains("wx_hours_6")) return;
        fetching = true;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                fetch(app);
            } finally {
                fetching = false;
            }
        }, "afnon-weather").start();
    }

    /** Open-Meteo for the saved city's coordinates: the current reading, seven days, and every day's hours. */
    private static String forecastUrl(Prefs.City city) {
        return String.format(Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                + "&current=temperature_2m"
                + "&hourly=temperature_2m,precipitation_probability,precipitation"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum"
                + "&forecast_days=7&timezone=auto",
            city.lat, city.lng);
    }

    private static void fetch(Context c) {
        SharedPreferences p = Prefs.of(c);
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(forecastUrl(Prefs.city(c))).openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(15_000);
            try {
                if (conn.getResponseCode() != 200) throw new java.io.IOException("weather " + conn.getResponseCode());
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                JSONObject json = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                SharedPreferences.Editor edit = p.edit();
                edit.putFloat("wx_temp", (float) json.getJSONObject("current").getDouble("temperature_2m"));
                JSONObject daily = json.getJSONObject("daily");
                JSONArray dates = daily.getJSONArray("time");
                JSONArray max = daily.getJSONArray("temperature_2m_max");
                JSONArray min = daily.getJSONArray("temperature_2m_min");
                JSONArray probs = daily.optJSONArray("precipitation_probability_max");
                JSONArray sums = daily.optJSONArray("precipitation_sum");
                StringBuilder week = new StringBuilder();
                int rain = -1;
                for (int i = 0; i < dates.length(); i++) {
                    int prob = probs != null && !probs.isNull(i) ? probs.getInt(i) : -1;
                    double mm = sums != null && !sums.isNull(i) ? sums.getDouble(i) : 0;
                    if (i == 0) rain = prob;
                    if (week.length() > 0) week.append(';');
                    week.append(String.format(Locale.ROOT, "%s|%d|%d|%d|%.1f", dates.getString(i),
                        Math.round(max.getDouble(i)), Math.round(min.getDouble(i)), prob, mm));
                }
                edit.putInt("wx_rain", rain);
                edit.putString("wx_week", week.toString());
                JSONObject hourly = json.optJSONObject("hourly");
                // Every day's hours and rain window, not only today's: the hourly feed already carries the
                // whole week, and Home's strip follows whichever day card has the focus.
                for (int i = 0; i < dates.length(); i++) {
                    String date = dates.getString(i);
                    int[] window = rainWindow(hourly, date);
                    String dayHours = hours(hourly, date);
                    edit.putInt("wx_rain_from_" + i, window[0]);
                    edit.putInt("wx_rain_to_" + i, window[1]);
                    if (dayHours == null) edit.remove("wx_hours_" + i);
                    else edit.putString("wx_hours_" + i, dayHours);
                    if (i == 0) {
                        edit.putInt("wx_rain_from", window[0]);
                        edit.putInt("wx_rain_to", window[1]);
                        edit.putString("wx_hours", dayHours);
                    }
                }
                edit.putLong("wx_at", System.currentTimeMillis()).apply();
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            // Offline or a bad answer: try again in 15 minutes, and keep any older reading on screen.
            if (!has(c) || week(c) == null || hours(c) == null || hoursFor(c, 6) == null) {
                p.edit().putLong("wx_at", System.currentTimeMillis() - CACHE_MS + 900_000L).apply();
            }
        }
    }

    /**
     * One day's hours for the strip, cached as "hour|temperature|chance" rows: every hour the feed gives for
     * that date (its times are the city's own, "2026-12-19T14:00"), or null when it gave none.
     */
    private static String hours(JSONObject hourly, String today) {
        try {
            if (hourly == null) return null;
            JSONArray times = hourly.optJSONArray("time");
            JSONArray temps = hourly.optJSONArray("temperature_2m");
            JSONArray probs = hourly.optJSONArray("precipitation_probability");
            if (times == null || temps == null) return null;
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < times.length() && i < temps.length(); i++) {
                String at = times.optString(i, "");
                if (!at.startsWith(today) || at.length() < 13 || temps.isNull(i)) continue;
                int prob = probs != null && i < probs.length() && !probs.isNull(i) ? probs.getInt(i) : -1;
                if (out.length() > 0) out.append(';');
                out.append(String.format(Locale.ROOT, "%d|%d|%d",
                    Integer.parseInt(at.substring(11, 13)), Math.round(temps.getDouble(i)), prob));
            }
            return out.length() == 0 ? null : out.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * One day's first and last rainy hours in the hourly feed (its times are the city's own,
     * "2026-12-19T14:00"): {the hour the rain starts, the hour after it stops}, or {-1, -1} when no hour
     * that day is rainy.
     */
    private static int[] rainWindow(JSONObject hourly, String today) {
        int[] none = {-1, -1};
        try {
            if (hourly == null) return none;
            JSONArray times = hourly.optJSONArray("time");
            JSONArray probs = hourly.optJSONArray("precipitation_probability");
            JSONArray amounts = hourly.optJSONArray("precipitation");
            if (times == null) return none;
            int first = -1, last = -1;
            for (int i = 0; i < times.length(); i++) {
                String at = times.optString(i, "");
                if (!at.startsWith(today) || at.length() < 13) continue;
                int hour = Integer.parseInt(at.substring(11, 13));
                boolean rainy;
                if (probs != null && i < probs.length() && !probs.isNull(i)) {
                    rainy = probs.getInt(i) >= RAIN_PROBABILITY;
                } else if (amounts != null && i < amounts.length() && !amounts.isNull(i)) {
                    rainy = amounts.getDouble(i) > 0;
                } else {
                    rainy = false;
                }
                if (rainy) {
                    if (first < 0) first = hour;
                    last = hour;
                }
            }
            return first < 0 ? none : new int[] {first, last + 1};
        } catch (Exception e) {
            return none;
        }
    }
}
