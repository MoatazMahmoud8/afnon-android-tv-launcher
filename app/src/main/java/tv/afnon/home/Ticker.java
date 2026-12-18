package tv.afnon.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.List;

/**
 * The news ticker (build-12; build-13 made it a size a couch can read — at 36px tall with 20px
 * headlines Mo could not make it out across the room): a bar under the home content — a solid
 * "ABC NEWS" tag at the start side and the headlines drifting past it the other way. The drift is
 * measured once from the joined headline string and advanced by elapsed time on a 50ms invalidate,
 * never by layout; nothing here takes focus or a press.
 *
 * <p>Geometry is the caller's: the bar is 72px tall and its top sits 6px clear of the MORE row's
 * focus ring. In RTL the tag takes the right side and the drift runs right-to-left.
 */
final class Ticker extends View {

    private static final float SPEED = 60f; // px per second at 34px text: brisk, still easy to follow
    private static final String SEP = " \u2022 ";

    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tagRect = new RectF();

    private String joined;
    private float textWidth;
    private float tagWidth;
    private long startedAt;
    private boolean rtl;

    Ticker(Context c, Typeface face, boolean rtl) {
        super(c);
        this.rtl = rtl;
        setFocusable(false);
        setClickable(false);
        text.setTypeface(face);
        text.setTextSize(34);
        text.setColor(Color.WHITE);
        tagBg.setColor(Tokens.GOLD_400);
        tagText.setTypeface(face);
        tagText.setTextSize(26);
        tagText.setColor(Tokens.LAPIS_950);
        tagText.setFakeBoldText(true);
        tagWidth = tagText.measureText("ABC NEWS") + 34;
    }

    /** New headlines: remeasure once, restart the drift from the tag. A no-op when nothing changed. */
    void setTitles(List<String> titles) {
        String j = titles == null || titles.isEmpty() ? null : String.join(SEP, titles) + SEP;
        if (j == null ? joined == null : j.equals(joined)) return;
        joined = j;
        textWidth = j == null ? 0 : text.measureText(j);
        startedAt = System.currentTimeMillis();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        super.onDraw(cv);
        if (joined == null || getWidth() == 0) return;
        float w = getWidth(), h = getHeight();
        float zone = w - tagWidth - 8;
        if (zone <= 0) return;
        // Where the text has drifted to: it enters from the far edge, crosses, and loops. The cycle
        // length is the zone plus the text, so a long string never jumps mid-sentence.
        float span = zone + textWidth;
        float off = (System.currentTimeMillis() - startedAt) / 1000f * SPEED % span;
        float baseline = h / 2f - (text.ascent() + text.descent()) / 2f;
        cv.save();
        if (rtl) {
            cv.clipRect(tagWidth + 8, 0, w, h);
            cv.drawText(joined, w - zone + off, baseline, text);
            cv.restore();
            tagRect.set(w - tagWidth, 0, w, h);
        } else {
            cv.clipRect(0, 0, zone, h);
            cv.drawText(joined, zone - off, baseline, text);
            cv.restore();
            tagRect.set(0, 0, tagWidth, h);
        }
        cv.drawRect(tagRect, tagBg);
        float tagBaseline = h / 2f - (tagText.ascent() + tagText.descent()) / 2f;
        cv.drawText("ABC NEWS", tagRect.left + 17, tagBaseline, tagText);
        postInvalidateDelayed(50);
    }
}
