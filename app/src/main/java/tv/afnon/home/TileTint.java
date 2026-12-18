package tv.afnon.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

/**
 * A favourite tile's colours, taken from the app's own icon: the icon is sampled small, its saturated
 * pixels are averaged into one colour, and that colour becomes a gradient — a little lighter at the top,
 * deeper at the bottom — darkened until plaster text on it keeps the contrast the design promises
 * (4.5:1 or better, day and night). A plain or missing icon gets no pair, and the caller falls back to
 * the lapis ground. The sampling runs once per build, on a 24px copy, so it costs nothing per frame.
 */
final class TileTint {
    private TileTint() {}

    /** {top, bottom} for the tile behind this icon, or null when the icon has no colour worth using. */
    static int[] pair(Drawable icon, boolean night) {
        int base = dominant(icon);
        if (base == 0) return null;
        float target = night ? 0.016f : 0.125f;
        base = clamp(base, target);
        int top = clamp(lighten(base, 0.20f), night ? 0.020f : 0.140f);
        int bottom = scale(base, 0.70f);
        return new int[] {top, bottom};
    }

    /** The icon's dominant saturated colour (opaque), or 0 when it has none. */
    private static int dominant(Drawable icon) {
        if (icon == null || icon.getConstantState() == null) return 0;
        Drawable copy = icon.getConstantState().newDrawable();
        Bitmap b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        copy.setBounds(0, 0, 24, 24);
        copy.draw(new Canvas(b));
        double wr = 0, wg = 0, wb = 0, total = 0;
        int[] px = new int[24 * 24];
        b.getPixels(px, 0, 24, 0, 0, 24, 24);
        b.recycle();
        for (int p : px) {
            if (Color.alpha(p) < 160) continue;
            int r = Color.red(p), g = Color.green(p), bl = Color.blue(p);
            int mx = Math.max(r, Math.max(g, bl)), mn = Math.min(r, Math.min(g, bl));
            if (mx < 36) continue;
            double sat = (double) (mx - mn) / mx;
            double w = sat * sat;
            wr += r * w;
            wg += g * w;
            wb += bl * w;
            total += w;
        }
        if (total < 8) return 0;
        int r = (int) (wr / total), g = (int) (wg / total), bl = (int) (wb / total);
        int mx = Math.max(r, Math.max(g, bl)), mn = Math.min(r, Math.min(g, bl));
        if (mx == 0 || (double) (mx - mn) / mx < 0.18) return 0;
        return Color.rgb(r, g, bl);
    }

    /** Darkens a colour until its relative luminance is at or under the target. */
    private static int clamp(int color, float target) {
        int out = color;
        for (int i = 0; i < 14 && luminance(out) > target; i++) out = scale(out, 0.84f);
        return out;
    }

    private static int lighten(int color, float frac) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        return Color.rgb(r + (int) ((255 - r) * frac), g + (int) ((255 - g) * frac), b + (int) ((255 - b) * frac));
    }

    private static int scale(int color, float f) {
        return Color.rgb(Math.round(Color.red(color) * f), Math.round(Color.green(color) * f),
            Math.round(Color.blue(color) * f));
    }

    /** WCAG relative luminance of an opaque colour. */
    private static float luminance(int color) {
        return 0.2126f * linear(Color.red(color)) + 0.7152f * linear(Color.green(color))
            + 0.0722f * linear(Color.blue(color));
    }

    private static float linear(int channel) {
        float c = channel / 255f;
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
