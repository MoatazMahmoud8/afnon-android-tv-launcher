package tv.afnon.home;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Filled glyphs on a 24-unit grid, drawn straight onto a card's ground (see {@link GlyphBg}): a crescent
 * for the night prayers, a rising and a setting sun for the day's edges, and the week's weather — sun,
 * sun behind cloud, cloud, rain, heavy rain and a storm bolt. One colour per glyph, set by the caller;
 * the shapes are simple enough to read from the couch and cheap enough to draw once per repaint.
 */
final class Glyphs {
    private Glyphs() {}

    static final int CRESCENT_STAR = 0, SUNRISE = 1, SUN = 2, SUN_CLOUD = 3, SUNSET = 4, CRESCENT = 5,
        CLOUD = 6, RAIN = 7, HEAVY_RAIN = 8, STORM = 9;

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF RECT = new RectF();

    static {
        FILL.setStyle(Paint.Style.FILL);
        STROKE.setStyle(Paint.Style.STROKE);
        STROKE.setStrokeCap(Paint.Cap.ROUND);
        STROKE.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Draws the glyph centred at (cx, cy) inside a square of the given size, in the given colour. */
    static void draw(Canvas c, int kind, float cx, float cy, float size, int color) {
        float k = size / 24f;
        float ox = cx - 12 * k, oy = cy - 12 * k;
        FILL.setColor(color);
        STROKE.setColor(color);
        switch (kind) {
            case CRESCENT: crescent(c, ox, oy, k); break;
            case CRESCENT_STAR:
                crescent(c, ox, oy, k);
                star4(c, ox + 17.6f * k, oy + 5.6f * k, 2.6f * k);
                break;
            case SUN: sun(c, ox + 12 * k, oy + 12 * k, k, 4.6f, 8.8f); break;
            case SUNRISE: halfSun(c, ox, oy, k, true); break;
            case SUNSET: halfSun(c, ox, oy, k, false); break;
            case SUN_CLOUD:
                sun(c, ox + 8.6f * k, oy + 8.6f * k, k, 3.1f, 6.1f);
                cloud(c, ox + 13.8f * k, oy + 15.2f * k, 13.5f * k);
                break;
            case CLOUD: cloud(c, ox + 12 * k, oy + 12.5f * k, 17f * k); break;
            case RAIN:
                cloud(c, ox + 12 * k, oy + 9.5f * k, 16f * k);
                drops(c, ox, oy, k, new float[] {7.5f, 12f, 16.5f}, 15.8f, 19.6f);
                break;
            case HEAVY_RAIN:
                cloud(c, ox + 12 * k, oy + 9f * k, 16.5f * k);
                drops(c, ox, oy, k, new float[] {5.5f, 9.2f, 12.9f, 16.6f, 20.3f}, 15.2f, 19.8f);
                break;
            case STORM:
                cloud(c, ox + 12 * k, oy + 9f * k, 16.5f * k);
                bolt(c, ox, oy, k);
                break;
            default: break;
        }
    }

    /** A crescent: a full disc with a second disc bitten out of its upper end side. */
    private static void crescent(Canvas c, float ox, float oy, float k) {
        PATH.reset();
        PATH.addCircle(ox + 11f * k, oy + 12.5f * k, 8.2f * k, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(ox + 15.2f * k, oy + 9.4f * k, 6.9f * k, Path.Direction.CW);
        PATH.op(cut, Path.Op.DIFFERENCE);
        c.drawPath(PATH, FILL);
    }

    /** A four-point star (a diamond with pinched sides), filled. */
    private static void star4(Canvas c, float cx, float cy, float r) {
        float w = r * 0.24f;
        PATH.reset();
        PATH.moveTo(cx, cy - r);
        PATH.lineTo(cx + w, cy - w);
        PATH.lineTo(cx + r, cy);
        PATH.lineTo(cx + w, cy + w);
        PATH.lineTo(cx, cy + r);
        PATH.lineTo(cx - w, cy + w);
        PATH.lineTo(cx - r, cy);
        PATH.lineTo(cx - w, cy - w);
        PATH.close();
        c.drawPath(PATH, FILL);
    }

    /** A filled sun: a disc and eight round-capped rays, the longest ray reaching r2 (grid units). */
    private static void sun(Canvas c, float cx, float cy, float k, float disc, float r2) {
        c.drawCircle(cx, cy, disc * k, FILL);
        STROKE.setStrokeWidth(1.7f * k);
        float r1 = disc + 1.7f;
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            c.drawLine(cx + (float) (r1 * Math.cos(a)) * k, cy + (float) (r1 * Math.sin(a)) * k,
                cx + (float) (r2 * Math.cos(a)) * k, cy + (float) (r2 * Math.sin(a)) * k, STROKE);
        }
    }

    /**
     * A half sun on a horizon line: three rays above it when it rises; a small downward chevron under
     * the line when it sets. A second, shorter line sits under the horizon, as in the approved drawing.
     */
    private static void halfSun(Canvas c, float ox, float oy, float k, boolean rising) {
        float cx = ox + 12 * k, horizon = oy + 16.8f * k;
        PATH.reset();
        RECT.set(cx - 5.6f * k, horizon - 5.6f * k, cx + 5.6f * k, horizon + 5.6f * k);
        PATH.arcTo(RECT, 180, 180);
        PATH.close();
        c.drawPath(PATH, FILL);
        STROKE.setStrokeWidth(1.8f * k);
        if (rising) {
            float[][] rays = {{12, 6.4f, 12, 8.8f}, {6.1f, 8.9f, 7.8f, 10.6f}, {17.9f, 8.9f, 16.2f, 10.6f}};
            for (float[] r : rays) c.drawLine(ox + r[0] * k, oy + r[1] * k, ox + r[2] * k, oy + r[3] * k, STROKE);
        }
        c.drawLine(ox + 2.6f * k, horizon, ox + 21.4f * k, horizon, STROKE);
        if (rising) {
            c.drawLine(ox + 7f * k, oy + 20.6f * k, ox + 17f * k, oy + 20.6f * k, STROKE);
        } else {
            c.drawLine(ox + 9.6f * k, oy + 20f * k, ox + 12f * k, oy + 22.2f * k, STROKE);
            c.drawLine(ox + 14.4f * k, oy + 20f * k, ox + 12f * k, oy + 22.2f * k, STROKE);
        }
    }

    /** A cloud: three circles and a flat-bottomed base, unioned into one path so the fill has no seams. */
    private static void cloud(Canvas c, float cx, float cy, float w) {
        float h = w * 0.62f;
        PATH.reset();
        PATH.addCircle(cx - w * 0.24f, cy + h * 0.10f, w * 0.27f, Path.Direction.CW);
        Path p2 = new Path();
        p2.addCircle(cx + w * 0.04f, cy - h * 0.18f, w * 0.31f, Path.Direction.CW);
        PATH.op(p2, Path.Op.UNION);
        p2.reset();
        p2.addCircle(cx + w * 0.29f, cy + h * 0.12f, w * 0.22f, Path.Direction.CW);
        PATH.op(p2, Path.Op.UNION);
        p2.reset();
        RECT.set(cx - w * 0.51f, cy - h * 0.02f, cx + w * 0.51f, cy + h * 0.40f);
        p2.addRoundRect(RECT, h * 0.20f, h * 0.20f, Path.Direction.CW);
        PATH.op(p2, Path.Op.UNION);
        c.drawPath(PATH, FILL);
    }

    /** Rain: short slanted strokes under the cloud, in grid coordinates. */
    private static void drops(Canvas c, float ox, float oy, float k, float[] xs, float y1, float y2) {
        STROKE.setStrokeWidth(1.8f * k);
        for (float x : xs) c.drawLine(ox + x * k, oy + y1 * k, ox + (x - 1.1f) * k, oy + y2 * k, STROKE);
    }

    /** A lightning bolt under the cloud, filled. */
    private static void bolt(Canvas c, float ox, float oy, float k) {
        float[][] pts = {{13.6f, 13.8f}, {9.9f, 19.2f}, {12.2f, 19.2f}, {10.7f, 22.6f}, {15.4f, 16.9f}, {13f, 16.9f}};
        PATH.reset();
        PATH.moveTo(ox + pts[0][0] * k, oy + pts[0][1] * k);
        for (int i = 1; i < pts.length; i++) PATH.lineTo(ox + pts[i][0] * k, oy + pts[i][1] * k);
        PATH.close();
        c.drawPath(PATH, FILL);
    }
}
