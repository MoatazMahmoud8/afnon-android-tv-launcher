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
import java.util.Locale;

/**
 * The weather strip beside Home's clock (Settings → Display → Today's weather): the current temperature and
 * today's rain chance for the saved city's coordinates, from Open-Meteo (no key). Fetched at most once every
 * three hours and cached in the settings; offline it fails silently and the strip simply stays hidden.
 */
final class Weather {
    private Weather() {}

    private static final long CACHE_MS = 3 * 3_600_000L;
    private static boolean fetching;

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

    /** Starts a fetch when the cache is stale; a no-op while one runs or the strip is off. */
    static void refresh(Context c) {
        if (!Prefs.weather(c) || fetching) return;
        SharedPreferences p = Prefs.of(c);
        if (System.currentTimeMillis() - p.getLong("wx_at", 0) < CACHE_MS) return;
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

    private static void fetch(Context c) {
        SharedPreferences p = Prefs.of(c);
        Prefs.City city = Prefs.city(c);
        String url = String.format(Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                + "&current=temperature_2m&daily=precipitation_probability_max&timezone=auto",
            city.lat, city.lng);
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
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
                double temp = json.getJSONObject("current").getDouble("temperature_2m");
                int rain = -1;
                JSONArray probs = json.getJSONObject("daily").optJSONArray("precipitation_probability_max");
                if (probs != null && probs.length() > 0 && !probs.isNull(0)) rain = probs.getInt(0);
                p.edit().putFloat("wx_temp", (float) temp).putInt("wx_rain", rain)
                    .putLong("wx_at", System.currentTimeMillis()).apply();
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            // Offline or a bad answer: try again in 15 minutes, and keep any older reading on screen.
            if (!has(c)) p.edit().putLong("wx_at", System.currentTimeMillis() - CACHE_MS + 900_000L).apply();
        }
    }
}
