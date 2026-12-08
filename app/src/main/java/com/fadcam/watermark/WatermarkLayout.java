package com.fadcam.watermark;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.FLog;
import com.fadcam.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lays out the FadCam watermark text into a bitmap.
 *
 * <p>This is the single source of truth for how the watermark looks: font size, word
 * wrapping, inline icon sizing and line spacing. Both the video pipeline
 * ({@code GLWatermarkRenderer}, which uploads the result as a GL texture) and the still
 * pipeline ({@code PhotoStorageHelper}, which composites it onto a captured photo) render
 * through this class, so a change here can never make videos and photos disagree.
 *
 * <p>Callers pass {@code refWidth}, the pixel dimension the watermark should be scaled
 * against: the encoder width for video, the shorter side for a photo. Text size and the
 * wrapping budget are both derived from it, which is what keeps the watermark proportional
 * on every surface.
 */
public class WatermarkLayout {

    private static final String TAG = "WatermarkLayout";

    /** Placeholder for the FadRec camera mark inside watermark text. */
    public static final String TOKEN_ICON = "<ICON>";
    /** Placeholder for the FadCam wordmark inside watermark text. */
    public static final String TOKEN_BRAND = "<FADCAM_ICON>";

    private static final int MAX_BITMAP_WIDTH = 2048;
    private static final int MAX_BITMAP_HEIGHT = 1024;

    /**
     * Fraction of {@code refWidth} the watermark may occupy.
     *
     * <p>Used by BOTH the wrap stage here and the display stage in
     * {@code GLWatermarkRenderer}. When those two disagreed, text was laid out wider than it
     * was ever allowed to appear and the quad scaler then shrank the whole watermark — font
     * size included — instead of flowing a long line (a full street address) onto another
     * line. Keeping one constant is what guarantees a long address grows downward at a fixed
     * size instead of shrinking.
     */
    public static final float DISPLAY_WIDTH_FRACTION = 0.72f;

    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private Typeface typeface;

    private Bitmap cachedBitmap;
    private int lineCount;

    public WatermarkLayout(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** Number of lines produced by the most recent {@link #render} call. */
    public int getLineCount() {
        return lineCount;
    }

    /**
     * Renders {@code text} into a bitmap laid out for {@code refWidth}.
     *
     * <p>Returns null when there is nothing to draw. The returned bitmap is owned by this
     * instance and may be reused by a later call — callers must not recycle it, and should
     * copy it only if they need to keep it beyond the next render.
     */
    @Nullable
    public Bitmap render(@Nullable String text, int refWidth) {
        String content = text == null ? "" : text.trim();
        if (content.isEmpty()) {
            lineCount = 0;
            return null;
        }
        int ref = Math.max(1, refWidth);

        // Text size grows with resolution: 480p→16px (floor), 1440p→28.8px, 4K→48px (ceiling).
        float textSize = Math.max(16f, Math.min(48f, ref * 0.020f));
        paint.setTextSize(textSize);
        paint.setAntiAlias(true);
        paint.setARGB(255, 255, 255, 255);
        paint.setShadowLayer(2.5f, 0f, 1.5f, Color.BLACK);
        paint.setFakeBoldText(true);
        paint.setLetterSpacing(0.0f);
        paint.setTypeface(typeface());

        int padding = Math.max(14, Math.round(ref * 0.012f));
        Paint.FontMetrics fm = paint.getFontMetrics();
        float lineHeight = (fm.descent - fm.ascent) + Math.max(4f, textSize * 0.12f);
        // Icons sit at 2.7× the text size: visible without inflating plain line spacing.
        float iconLineH = textSize * 2.7f;

        // Wrap to what the watermark may actually DISPLAY, not to the texture limit.
        float displayBudget = DISPLAY_WIDTH_FRACTION * ref;
        float textureBudget = MAX_BITMAP_WIDTH - (padding * 2f);
        float maxContentWidth =
                Math.max(64f, Math.min(displayBudget, textureBudget) - (padding * 2f));

        List<String> layoutLines = wrapLines(content, maxContentWidth, iconLineH, padding);
        lineCount = layoutLines.size();
        String[] lines = layoutLines.toArray(new String[0]);

        // Lines carrying an icon need the taller icon row; plain lines keep the text rhythm.
        float[] lineHeights = new float[lines.length];
        float totalTextHeight = 0f;
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            boolean hasIcon = l != null && (l.contains(TOKEN_ICON) || l.contains(TOKEN_BRAND));
            lineHeights[i] = hasIcon ? Math.max(lineHeight, iconLineH) : lineHeight;
            totalTextHeight += lineHeights[i];
        }

        float maxLineWidth = 0f;
        for (String line : lines) {
            maxLineWidth = Math.max(maxLineWidth, measureLineWidth(line, iconLineH, padding));
        }
        float topPadding = Math.max(6f, padding * 0.5f);

        int width = Math.max(256, Math.min(MAX_BITMAP_WIDTH,
                Math.round(maxLineWidth + (padding * 2f))));
        int height = Math.max(64, Math.min(MAX_BITMAP_HEIGHT,
                Math.round(totalTextHeight + topPadding + padding)));

        if (cachedBitmap == null || cachedBitmap.getWidth() != width
                || cachedBitmap.getHeight() != height) {
            cachedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        }
        Canvas canvas = new Canvas(cachedBitmap);
        // Clear first: a reused bitmap would otherwise show the previous text through
        // transparent regions.
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);

        float textY = topPadding + padding - fm.ascent;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line == null || line.isEmpty()) {
                textY += lineHeights[i];
                continue;
            }
            if (line.contains(TOKEN_ICON) || line.contains(TOKEN_BRAND)) {
                drawLineWithIcons(canvas, line, textY, padding, fm, iconLineH);
            } else {
                canvas.drawText(line, padding, textY, paint);
            }
            textY += lineHeights[i];
        }
        return cachedBitmap;
    }

    /** Releases cached bitmaps. Safe to call more than once. */
    public void release() {
        for (Bitmap bmp : iconCache.values()) {
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
        }
        iconCache.clear();
        if (cachedBitmap != null && !cachedBitmap.isRecycled()) {
            cachedBitmap.recycle();
        }
        cachedBitmap = null;
    }

    private Typeface typeface() {
        if (typeface == null) {
            try {
                typeface = ResourcesCompat.getFont(context, R.font.ubuntu_regular);
            } catch (Exception e) {
                FLog.w(TAG, "Ubuntu font not found, using default bold");
                typeface = Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD);
            }
        }
        return typeface;
    }

    @Nullable
    private Bitmap iconBitmap(@NonNull String drawableName) {
        if (!iconCache.containsKey(drawableName)) {
            try {
                int resId = context.getResources().getIdentifier(
                        drawableName, "drawable", context.getPackageName());
                if (resId == 0 && TOKEN_BRAND.equals(drawableName)) {
                    // The brand wordmark is resolved by id so Lite ships its own art.
                    resId = com.fadcam.utils.BrandAssets.logo();
                }
                Bitmap bmp = (resId != 0)
                        ? android.graphics.BitmapFactory.decodeResource(context.getResources(), resId)
                        : null;
                iconCache.put(drawableName, bmp);
            } catch (Exception e) {
                FLog.w(TAG, "Failed to load icon bitmap: " + drawableName, e);
                iconCache.put(drawableName, null);
            }
        }
        return iconCache.get(drawableName);
    }

    private float measureIconWidth(@NonNull String drawableName, float targetH) {
        Bitmap bmp = iconBitmap(drawableName);
        if (bmp != null) {
            return targetH * ((float) bmp.getWidth() / (float) bmp.getHeight());
        }
        return 0f;
    }

    /** Width of one laid-out line, accounting for inline icon placeholders. */
    private float measureLineWidth(@Nullable String line, float iconLineH, int padding) {
        if (line == null || line.isEmpty()) {
            return 0f;
        }
        float width = paint.measureText(line.replace(TOKEN_ICON, "").replace(TOKEN_BRAND, ""));
        if (line.contains(TOKEN_ICON)) {
            width += measureIconWidth("fadrec", iconLineH) + (padding * 0.25f);
        }
        if (line.contains(TOKEN_BRAND)) {
            width += measureIconWidth(TOKEN_BRAND, iconLineH) + (padding * 0.25f);
        }
        return width;
    }

    /**
     * Flows the text into lines that fit {@code maxContentWidth}, breaking at word
     * boundaries. Explicit newlines are honoured, icon tokens are never split, and a single
     * word wider than the limit is hard-wrapped by glyph so nothing is ever clipped.
     */
    private List<String> wrapLines(@Nullable String text, float maxContentWidth,
                                   float iconLineH, int padding) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        for (String rawLine : text.split("\n")) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty()) {
                out.add("");
                continue;
            }
            if (measureLineWidth(line, iconLineH, padding) <= maxContentWidth) {
                out.add(line);
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (String word : line.split(" ")) {
                if (word.isEmpty()) {
                    continue;
                }
                String candidate = current.length() == 0 ? word : current + " " + word;
                if (measureLineWidth(candidate, iconLineH, padding) <= maxContentWidth) {
                    current.setLength(0);
                    current.append(candidate);
                    continue;
                }
                if (current.length() > 0) {
                    out.add(current.toString());
                    current.setLength(0);
                }
                String remainder = word;
                while (measureLineWidth(remainder, iconLineH, padding) > maxContentWidth) {
                    int fit = paint.breakText(remainder, true, maxContentWidth, null);
                    if (fit <= 0 || fit >= remainder.length()) {
                        break;
                    }
                    out.add(remainder.substring(0, fit));
                    remainder = remainder.substring(fit);
                }
                current.append(remainder);
            }
            if (current.length() > 0) {
                out.add(current.toString());
            }
        }
        return out;
    }

    /**
     * Draws a line that may contain {@code <ICON>} (FadRec) and/or {@code <FADCAM_ICON>}
     * inline with the text. Icons are scaled to the icon line height and centred on the text
     * baseline so they stay flush with the glyphs.
     */
    private void drawLineWithIcons(Canvas canvas, String line, float textY, int padding,
                                   Paint.FontMetrics fm, float iconH) {
        List<String> tokens = new ArrayList<>();
        List<Boolean> tokenIsFadrec = new ArrayList<>(); // true = <ICON>, false = <FADCAM_ICON>
        String remaining = line;
        while (!remaining.isEmpty()) {
            int idx1 = remaining.indexOf(TOKEN_ICON);
            int idx2 = remaining.indexOf(TOKEN_BRAND);
            boolean hasIcon = idx1 >= 0;
            boolean hasBrand = idx2 >= 0;
            if (!hasIcon && !hasBrand) {
                tokens.add(remaining);
                tokenIsFadrec.add(null);
                break;
            }
            int first = hasIcon && hasBrand ? Math.min(idx1, idx2) : (hasIcon ? idx1 : idx2);
            boolean firstIsFadrec = hasIcon && (!hasBrand || idx1 <= idx2);
            if (first > 0) {
                tokens.add(remaining.substring(0, first));
                tokenIsFadrec.add(null);
            }
            String token = firstIsFadrec ? TOKEN_ICON : TOKEN_BRAND;
            tokens.add(token);
            tokenIsFadrec.add(firstIsFadrec);
            remaining = remaining.substring(first + token.length());
        }

        float textHeight = fm.descent - fm.ascent;
        float textVertCenter = textY + fm.ascent + (textHeight / 2f);
        float iconTop = textVertCenter - (iconH / 2f);
        float currentX = padding;
        for (int i = 0; i < tokens.size(); i++) {
            String tok = tokens.get(i);
            Boolean isFadrec = tokenIsFadrec.get(i);
            if (isFadrec == null) {
                if (!tok.isEmpty()) {
                    canvas.drawText(tok, currentX, textY, paint);
                    currentX += paint.measureText(tok);
                }
            } else {
                String drawableName = isFadrec ? "fadrec" : TOKEN_BRAND;
                Bitmap iconBmp = iconBitmap(drawableName);
                if (iconBmp != null) {
                    float iconW = iconH * ((float) iconBmp.getWidth() / (float) iconBmp.getHeight());
                    android.graphics.Rect src =
                            new android.graphics.Rect(0, 0, iconBmp.getWidth(), iconBmp.getHeight());
                    android.graphics.Rect dst = new android.graphics.Rect(
                            Math.round(currentX), Math.round(iconTop),
                            Math.round(currentX + iconW), Math.round(iconTop + iconH));
                    canvas.drawBitmap(iconBmp, src, dst, null);
                    currentX += iconW + (padding * 0.25f);
                } else {
                    FLog.w(TAG, "Icon not available: " + drawableName);
                }
            }
        }
    }
}
