package tv.afnon.home;

import android.content.Context;
import android.content.SharedPreferences;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * The bottom ticker's headlines (build-12): ABC Australia's Just In RSS, titles only, English only.
 * The last good set is cached, so the bar shows at once on launch and survives a dead network; the
 * feed refreshes on the weather's rhythm (half an hour) and never blocks the screen — a fetch that
 * fails with nothing cached leaves the bar hidden, by the caller's choice.
 */
final class News {

    private News() {}

    /** ABC's Just In feed: the latest headlines across the newsroom. */
    private static final String FEED = "https://www.abc.net.au/news/feed/51120/rss.xml";

    private static final long REFRESH_MS = 30 * 60_000L;
    private static final int MAX_TITLES = 12;

    private static volatile boolean fetching;

    /** The cached headlines, newest first; empty when nothing has ever been fetched. */
    static List<String> titles(Context c) {
        String saved = Prefs.of(c).getString("news_titles", null);
        List<String> out = new ArrayList<>();
        if (saved == null) return out;
        for (String t : saved.split("\n")) if (!t.trim().isEmpty()) out.add(t);
        return out;
    }

    /** Fetch when the cache is older than half an hour, on a background thread; safe to call often. */
    static void refresh(Context c) {
        if (fetching) return;
        SharedPreferences p = Prefs.of(c);
        if (System.currentTimeMillis() - p.getLong("news_at", 0) < REFRESH_MS) return;
        fetching = true;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                List<String> fresh = fetch();
                if (!fresh.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (String t : fresh) {
                        if (sb.length() > 0) sb.append('\n');
                        sb.append(t);
                    }
                    Prefs.of(app).edit().putString("news_titles", sb.toString())
                        .putLong("news_at", System.currentTimeMillis()).apply();
                }
            } catch (Exception ignored) {
                // The cache, if any, is what the bar keeps showing.
            } finally {
                fetching = false;
            }
        }, "afnon-news").start();
    }

    /** The feed's item titles, capped; entities resolved by the parser, markup never survives it. */
    private static List<String> fetch() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(FEED).openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(15_000);
        conn.setRequestProperty("User-Agent", "AfnounTV/1.0");
        try {
            if (conn.getResponseCode() != 200) throw new java.io.IOException("news " + conn.getResponseCode());
            List<String> out = new ArrayList<>();
            try (InputStream in = conn.getInputStream()) {
                XmlPullParser xpp = XmlPullParserFactory.newInstance().newPullParser();
                xpp.setInput(in, null);
                boolean inItem = false;
                for (int ev = xpp.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = xpp.next()) {
                    if (ev == XmlPullParser.START_TAG && "item".equals(xpp.getName())) {
                        inItem = true;
                    } else if (ev == XmlPullParser.END_TAG && "item".equals(xpp.getName())) {
                        inItem = false;
                    } else if (inItem && ev == XmlPullParser.START_TAG && "title".equals(xpp.getName())) {
                        String title = xpp.nextText().replaceAll("<[^>]+>", "").trim();
                        if (!title.isEmpty()) out.add(title);
                        if (out.size() >= MAX_TITLES) break;
                    }
                }
            }
            return out;
        } finally {
            conn.disconnect();
        }
    }
}
