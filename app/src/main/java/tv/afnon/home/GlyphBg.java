package tv.afnon.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/**
 * A card's ground with a glyph drawn on it: a gradient (the wrapped drawable) plus one of {@link Glyphs}
 * at the card's end side — the side the text does not start from, so the two never meet. The glyph rides
 * in the background rather than in the layout, so the card's budgeted lines keep their exact boxes.
 */
final class GlyphBg extends Drawable {
    /** The glyph sits at the end side, centred vertically (the prayer cards). */
    static final int END_CENTRE = 0;
    /** The glyph sits at the end side, up by the card's top (the weather cards). */
    static final int END_TOP = 1;

    private final GradientDrawable base;
    private final int kind, color, anchor;
    private final float frac;
    private final boolean rtl;

    /**
     * @param frac the glyph's size as a fraction of the card's height
     * @param rtl  the screen's direction: in Arabic the end side is the left
     */
    GlyphBg(GradientDrawable base, int kind, int color, float frac, int anchor, boolean rtl) {
        this.base = base;
        this.kind = kind;
        this.color = color;
        this.frac = frac;
        this.anchor = anchor;
        this.rtl = rtl;
    }

    @Override
    public void draw(Canvas canvas) {
        base.draw(canvas);
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float size = b.height() * frac;
        float inset = size * 0.30f;
        float cx = rtl ? b.left + inset + size / 2 : b.right - inset - size / 2;
        float cy = anchor == END_TOP ? b.top + size * 0.66f : b.centerY();
        Glyphs.draw(canvas, kind, cx, cy, size, color);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        base.setBounds(bounds);
    }

    @Override
    public void setAlpha(int alpha) {
        base.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        base.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
