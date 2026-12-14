package com.fadcam.ui.widgets;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * iOS-camera-style zoom control.
 *
 * <p>At rest it is one dark capsule containing the lens presets. A light circle
 * marks the selected preset and slides between slots. Pressing and deliberately
 * dragging expands the same capsule into a scrolling ruler: the value appears in
 * a light bubble above, the ticks and labels move under a fixed centre marker,
 * and the ends fade into the capsule's rounded edges.</p>
 */
public class ZoomRulerView extends View {

    public interface Listener {
        void onZoomChanged(float zoom, boolean fromUser);

        void onZoomSettled(float zoom);
    }

    /** Low-range milestones; high values are generated from the camera max. */
    private static final float[] LOW_RULER_LABELS = {
            0.5f, 1.0f, 2.0f, 3.0f, 5.0f, 6.0f, 8.0f, 10.0f,
            12.0f, 15.0f, 20.0f, 30.0f, 50.0f
    };

    private static final int PILL_COLOR = 0xD9121417;
    private static final int LIGHT_COLOR = 0xFFE9E4DA;
    private static final int INK_COLOR = 0xFF111214;
    private static final float VISIBLE_DECADES = 1.6f;
    private static final float MAGNET_DP = 4f;
    private static final float RELEASE_DP = 12f;
    private static final float REST_SLOT_DP = 38f;
    private static final float REST_PADDING_DP = 9f;

    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF bubbleRect = new RectF();
    private final Path pillPath = new Path();

    private float minZoom = 1f;
    private float maxZoom = 5f;
    private float currentZoom = 1f;
    private final List<Float> presetTicks = new ArrayList<>();
    private final List<Float> rulerTicks = new ArrayList<>();

    private Listener listener;
    private ValueAnimator snapAnimator;
    private ValueAnimator modeAnimator;
    private ValueAnimator selectionAnimator;
    private boolean dragging;
    private boolean moved;
    private boolean interacting;
    private float downX;
    private float downY;
    private float dragStartZoom = 1f;
    private Float pendingPreset;
    private Float lastSnappedMajor;
    private float modeProgress;
    private float circleCenterX = Float.NaN;
    private float density;
    private int touchSlop;
    private float dragThreshold;
    private final Runnable collapseRunnable = () -> setInteracting(false);

    public ZoomRulerView(Context context) {
        super(context);
        init();
    }

    public ZoomRulerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ZoomRulerView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        dragThreshold = Math.max(touchSlop, dp(12f));

        pillPaint.setStyle(Paint.Style.FILL);
        pillPaint.setColor(PILL_COLOR);

        circlePaint.setStyle(Paint.Style.FILL);
        circlePaint.setColor(LIGHT_COLOR);

        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setColor(0xFFFFFFFF);

        labelPaint.setColor(0xFFFFFFFF);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(sp(11.5f));
        labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));

        selectedLabelPaint.setColor(INK_COLOR);
        selectedLabelPaint.setTextAlign(Paint.Align.CENTER);
        selectedLabelPaint.setTextSize(sp(12.5f));
        selectedLabelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        bubblePaint.setStyle(Paint.Style.FILL);
        bubblePaint.setColor(LIGHT_COLOR);

        bubbleTextPaint.setColor(INK_COLOR);
        bubbleTextPaint.setTextAlign(Paint.Align.CENTER);
        bubbleTextPaint.setTextSize(sp(12f));
        bubbleTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        indicatorPaint.setStyle(Paint.Style.FILL);
        indicatorPaint.setColor(0xFFFFFFFF);

        setClickable(true);
        setFocusable(true);
        setHapticFeedbackEnabled(true);
        updateContentDescription();
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void setRange(float min, float max, @NonNull List<Float> presets) {
        minZoom = Math.max(0.1f, min);
        maxZoom = Math.max(minZoom + 0.01f, max);

        presetTicks.clear();
        for (Float value : presets) {
            if (value == null) continue;
            float rounded = Math.round(value * 100f) / 100f;
            if (rounded >= minZoom - 0.001f && rounded <= maxZoom + 0.001f
                    && !containsValue(presetTicks, rounded, 0.02f)) {
                presetTicks.add(rounded);
            }
        }
        if (presetTicks.isEmpty()) presetTicks.add(clamp(1f));
        Collections.sort(presetTicks);

        rulerTicks.clear();
        rulerTicks.addAll(presetTicks);
        for (float candidate : LOW_RULER_LABELS) {
            if (candidate >= minZoom - 0.001f && candidate <= maxZoom + 0.001f
                    && !containsValue(rulerTicks, candidate, 0.02f)) {
                rulerTicks.add(candidate);
            }
        }
        // Do not stop at 100x. Generate the 1/2/3/5 family for every further
        // decade the camera actually exposes.
        double base = 100d;
        while (base <= maxZoom + 0.001d && base < 1e9d) {
            for (double factor : new double[]{1d, 2d, 3d, 5d}) {
                double candidate = base * factor;
                if (candidate <= maxZoom + 0.001d
                        && !containsValue(rulerTicks, (float) candidate, 0.02f)) {
                    rulerTicks.add((float) candidate);
                }
            }
            base *= 10d;
        }
        float last = rulerTicks.get(rulerTicks.size() - 1);
        float roundedMax = Math.round(maxZoom * 10f) / 10f;
        if (roundedMax - last >= 0.4f && last / roundedMax < 0.96f) {
            rulerTicks.add(roundedMax);
        }
        Collections.sort(rulerTicks);

        currentZoom = clamp(currentZoom);
        pendingPreset = null;
        lastSnappedMajor = null;
        circleCenterX = Float.NaN;
        updateContentDescription();
        invalidate();
    }

    public void setZoomRatio(float zoom) {
        currentZoom = clamp(zoom);
        if (!interacting) {
            cancelSelectionAnimator();
            circleCenterX = Float.NaN;
        }
        updateContentDescription();
        invalidate();
    }

    public float getZoomRatio() {
        return currentZoom;
    }

    private boolean containsValue(List<Float> values, float target, float tolerance) {
        for (float value : values) {
            if (Math.abs(value - target) <= tolerance) return true;
        }
        return false;
    }

    private boolean isPreset(float value) {
        return containsValue(presetTicks, value, 0.06f);
    }

    /**
     * The nearest preset slot. A non-preset zoom replaces that slot's label
     * with the live value, so the capsule shows the exact state without a
     * floating bubble (e.g. 3.2x appears in the 2x slot, 18x in the 5x slot).
     */
    private int activePresetSlot(float zoom) {
        if (presetTicks.isEmpty()) return -1;
        int slot = 0;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < presetTicks.size(); i++) {
            float distance = Math.abs(zoom - presetTicks.get(i));
            if (distance < best) {
                best = distance;
                slot = i;
            }
        }
        return slot;
    }

    private boolean nearAny(float x, List<Float> others, float threshold) {
        for (float other : others) {
            if (Math.abs(x - other) <= threshold) return true;
        }
        return false;
    }

    private float clamp(float value) {
        return Math.max(minZoom, Math.min(maxZoom, value));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0 || presetTicks.isEmpty()) return;

        float p = Math.max(0f, Math.min(1f, modeProgress));
        RectF rest = restRect();
        RectF active = activeRect();
        pillRect.set(
                lerp(rest.left, active.left, p),
                lerp(rest.top, active.top, p),
                lerp(rest.right, active.right, p),
                lerp(rest.bottom, active.bottom, p));
        float radius = pillRect.height() / 2f;
        canvas.drawRoundRect(pillRect, radius, radius, pillPaint);

        if (p < 0.999f) drawRest(canvas, 1f - p, rest);
        if (p > 0.001f) drawRuler(canvas, p, active);
    }

    private void drawRest(Canvas canvas, float alpha, RectF rest) {
        if (alpha <= 0.01f) return;
        int alphaInt = (int) (255 * alpha);
        List<Float> values = presetTicks;
        int count = values.size();
        float padding = dp(REST_PADDING_DP);
        float slot = (rest.width() - padding * 2f) / Math.max(1, count);
        int selectedIndex = activePresetSlot(currentZoom);

        if (selectedIndex >= 0) {
            float targetCenter = rest.left + padding + slot * (selectedIndex + 0.5f);
            if (selectionAnimator == null || !selectionAnimator.isRunning()
                    || Float.isNaN(circleCenterX)) {
                circleCenterX = targetCenter;
            }
            float diameter = rest.height() - dp(2f);
            circlePaint.setAlpha(alphaInt);
            canvas.drawCircle(circleCenterX, rest.centerY(), diameter / 2f, circlePaint);
        }

        for (int i = 0; i < count; i++) {
            float centerX = rest.left + padding + slot * (i + 0.5f);
            boolean selected = i == selectedIndex;
            boolean live = selected && !isPreset(currentZoom);
            String text = live ? formatRest(currentZoom) : format(values.get(i));
            Paint paint = selected ? selectedLabelPaint : labelPaint;
            paint.setAlpha(alphaInt);
            float textSize = selected
                    ? (live && text.length() >= 5 ? 10.5f : 12.5f)
                    : 11.5f;
            paint.setTextSize(sp(textSize));
            paint.setTypeface(Typeface.create(Typeface.DEFAULT,
                    selected ? Typeface.BOLD : Typeface.NORMAL));
            canvas.drawText(text, centerX,
                    rest.centerY() + dp(selected ? 4.4f : 4f), paint);
        }
    }

    private void drawRuler(Canvas canvas, float alpha, RectF active) {
        int alphaInt = (int) (255 * alpha);
        float centerX = active.centerX();
        float halfWidth = active.width() / 2f;
        float ppu = active.width() / VISIBLE_DECADES;
        double logCurrent = Math.log(currentZoom);
        double logMin = Math.log(minZoom);
        double logMax = Math.log(maxZoom);

        float tickTop = active.top + active.height() * 0.26f;
        float labelBaseline = active.top + active.height() * 0.78f;

        pillPath.reset();
        // Clip to the currently morphed capsule, not the final active bounds, so
        // the ruler cannot leak outside the dark pill while it expands.
        pillPath.addRoundRect(pillRect, pillRect.height() / 2f, pillRect.height() / 2f,
                Path.Direction.CW);
        canvas.save();
        canvas.clipPath(pillPath);

        // One unified ruler: every tooth is generated and drawn in the same
        // pass, with the same top edge. Only the labelled milestones are taller.
        float stepPx = dp(6f);
        double stepLog = stepPx / ppu;
        double visibleLogMin = Math.max(logMin, logCurrent - halfWidth / ppu);
        double visibleLogMax = Math.min(logMax, logCurrent + halfWidth / ppu);
        long startIndex = (long) Math.floor(visibleLogMin / stepLog);
        TreeMap<Float, Boolean> ticks = new TreeMap<>();
        for (long i = startIndex; ; i++) {
            double logValue = i * stepLog;
            if (logValue > visibleLogMax) break;
            if (logValue < visibleLogMin) continue;
            float value = (float) Math.exp(logValue);
            if (value < minZoom - 0.001f || value > maxZoom + 0.001f) continue;
            ticks.put(Math.round(value * 1000f) / 1000f, Boolean.FALSE);
        }
        for (float value : rulerTicks) {
            if (value < minZoom - 0.001f || value > maxZoom + 0.001f) continue;
            ticks.put(Math.round(value * 1000f) / 1000f, Boolean.TRUE);
        }

        List<Float> majorXs = new ArrayList<>();
        for (Map.Entry<Float, Boolean> entry : ticks.entrySet()) {
            if (!entry.getValue()) continue;
            majorXs.add(centerX + (float) ((Math.log(entry.getKey()) - logCurrent) * ppu));
        }

        labelPaint.setTextSize(sp(9.5f));
        List<Float> majorValues = new ArrayList<>();
        for (Map.Entry<Float, Boolean> entry : ticks.entrySet()) {
            float value = entry.getKey();
            float x = centerX + (float) ((Math.log(value) - logCurrent) * ppu);
            float fade = edgeFade(x, centerX, halfWidth);
            if (fade <= 0.01f) continue;
            boolean major = entry.getValue();
            if (!major && nearAny(x, majorXs, dp(3f))) continue;
            tickPaint.setStrokeWidth(major ? dp(2f) : dp(1.2f));
            tickPaint.setAlpha((int) (alphaInt * fade * (major ? 1f : 0.62f)));
            float length = major ? dp(11f) : dp(6f);
            canvas.drawLine(x, tickTop, x, tickTop + length, tickPaint);
            if (major) majorValues.add(value);
        }

        // Labels are painted highest-value first so the real maximum stays
        // visible (12.9x must win over a crowded 12x, not the other way round).
        float lastLabelLeft = Float.MAX_VALUE;
        for (int i = majorValues.size() - 1; i >= 0; i--) {
            float value = majorValues.get(i);
            float x = centerX + (float) ((Math.log(value) - logCurrent) * ppu);
            float fade = edgeFade(x, centerX, halfWidth);
            if (fade <= 0.01f) continue;
            String text = format(value);
            float halfText = labelPaint.measureText(text) / 2f;
            if (x + halfText > lastLabelLeft - dp(7f)) continue;
            labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            labelPaint.setAlpha((int) (alphaInt * fade));
            canvas.drawText(text, x, labelBaseline, labelPaint);
            lastLabelLeft = x - halfText;
        }

        // Fixed centre marker.
        indicatorPaint.setAlpha(alphaInt);
        float indicatorW = dp(2f);
        float indicatorTop = tickTop - dp(3f);
        float indicatorBottom = tickTop + dp(12f);
        RectF indicator = new RectF(centerX - indicatorW / 2f, indicatorTop,
                centerX + indicatorW / 2f, indicatorBottom);
        canvas.drawRoundRect(indicator, indicatorW / 2f, indicatorW / 2f, indicatorPaint);
        canvas.restore();

        drawValueBubble(canvas, currentZoom, active.top - dp(4f), alpha);
    }

    private void drawValueBubble(Canvas canvas, float value, float bottom, float alpha) {
        if (alpha <= 0.01f || bottom <= dp(6f)) return;
        String text = format(value);
        bubbleTextPaint.setTextSize(sp(12f));
        float width = bubbleTextPaint.measureText(text) + dp(22f);
        float height = Math.min(dp(24f), Math.max(dp(18f), getHeight() * 0.30f));
        float centerX = getWidth() / 2f;
        float top = Math.max(0f, bottom - height);
        bubbleRect.set(centerX - width / 2f, top, centerX + width / 2f, bottom);
        int alphaInt = (int) (255 * alpha);
        bubblePaint.setAlpha(alphaInt);
        canvas.drawRoundRect(bubbleRect, height / 2f, height / 2f, bubblePaint);
        bubbleTextPaint.setAlpha(alphaInt);
        canvas.drawText(text, centerX, bubbleRect.centerY() + dp(4.2f), bubbleTextPaint);
    }

    private float edgeFade(float x, float centerX, float halfWidth) {
        if (halfWidth <= 0f) return 1f;
        float t = Math.abs(x - centerX) / halfWidth;
        if (t <= 0.68f) return 1f;
        if (t >= 1f) return 0f;
        float u = (t - 0.68f) / 0.32f;
        return 1f - (u * u * (3f - 2f * u));
    }

    private RectF restRect() {
        float height = Math.min(dp(36f), Math.max(dp(28f), getHeight() * 0.44f));
        float width = restPillWidth();
        float bottom = getHeight() - dp(4f);
        return new RectF((getWidth() - width) / 2f, bottom - height,
                (getWidth() + width) / 2f, bottom);
    }

    private float restPillWidth() {
        int count = Math.max(1, presetTicks.size());
        float wanted = Math.max(dp(120f),
                count * dp(REST_SLOT_DP) + dp(REST_PADDING_DP * 2f));
        float max = Math.max(dp(120f), getWidth() - dp(16f));
        return Math.min(wanted, max);
    }

    private RectF activeRect() {
        float height = Math.min(dp(48f), restRect().height() + dp(10f));
        float width = Math.max(dp(180f), getWidth() - dp(24f));
        float bottom = getHeight() - dp(4f);
        return new RectF((getWidth() - width) / 2f, bottom - height,
                (getWidth() + width) / 2f, bottom);
    }

    private float pixelsPerLog() {
        return Math.max(1f, (getWidth() - dp(24f)) / VISIBLE_DECADES);
    }

    private String format(float zoom) {
        if (Math.abs(zoom - Math.round(zoom)) < 0.04f) {
            return String.format(Locale.US, "%d×", Math.round(zoom));
        }
        return String.format(Locale.US, "%.1f×", zoom);
    }

    private String formatRest(float zoom) {
        if (zoom >= 100f) {
            return String.format(Locale.US, "%d×", Math.round(zoom));
        }
        return format(zoom);
    }

    private float lerp(float start, float end, float t) {
        return start + (end - start) * t;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        if (maxZoom - minZoom <= 0.02f || presetTicks.size() <= 0) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelSnap();
                cancelCollapse();
                dragging = true;
                moved = false;
                downX = event.getX();
                downY = event.getY();
                dragStartZoom = currentZoom;
                pendingPreset = modeProgress < 0.1f ? hitRestPreset(event.getX(), event.getY()) : null;
                setPressed(true);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return true;
                if (!moved
                        && (Math.abs(event.getX() - downX) > dragThreshold
                        || Math.abs(event.getY() - downY) > dragThreshold)) {
                    moved = true;
                    pendingPreset = null;
                    setInteracting(true);
                }
                if (moved) {
                    float dx = event.getX() - downX;
                    // The ruler follows the finger: drag left to move the ticks
                    // left and increase zoom under the fixed centre marker.
                    float target = (float) (dragStartZoom * Math.exp(-dx / pixelsPerLog()));
                    updateFromDrag(target);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragging) return true;
                dragging = false;
                setPressed(false);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!moved) {
                    if (pendingPreset != null) directSnapTo(pendingPreset);
                    pendingPreset = null;
                    performClick();
                    return true;
                }
                pendingPreset = null;
                snapToNearest();
                scheduleCollapse();
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                setPressed(false);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (moved) {
                    snapToNearest();
                    scheduleCollapse();
                }
                pendingPreset = null;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private Float hitRestPreset(float x, float y) {
        RectF rest = restRect();
        if (y < rest.top - dp(4f) || y > rest.bottom + dp(4f)) return null;
        float padding = dp(REST_PADDING_DP);
        float slot = (rest.width() - padding * 2f) / Math.max(1, presetTicks.size());
        for (int i = 0; i < presetTicks.size(); i++) {
            float center = rest.left + padding + slot * (i + 0.5f);
            if (Math.abs(x - center) <= slot / 2f) return presetTicks.get(i);
        }
        return null;
    }

    private void updateFromDrag(float raw) {
        float next = clamp(raw);
        float ppu = pixelsPerLog();
        float nearest = Float.NaN;
        float bestDistance = Float.MAX_VALUE;
        for (float candidate : rulerTicks) {
            float distance = Math.abs((float) Math.log(candidate / next)) * ppu;
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = candidate;
            }
        }
        if (bestDistance <= dp(MAGNET_DP)) {
            next = nearest;
            if (lastSnappedMajor == null
                    || Math.abs(lastSnappedMajor - nearest) > 0.001f) {
                lastSnappedMajor = nearest;
                hapticTick();
            }
        } else {
            lastSnappedMajor = null;
        }
        if (Math.abs(next - currentZoom) < 0.0005f) return;
        currentZoom = next;
        updateContentDescription();
        invalidate();
        if (listener != null) listener.onZoomChanged(currentZoom, true);
    }

    private void directSnapTo(float target) {
        hapticTick();
        animateCircleTo(target);
        if (Math.abs(target - currentZoom) < 0.001f) {
            invalidate();
            return;
        }
        animateTo(target);
    }

    private void snapToNearest() {
        if (rulerTicks.isEmpty()) {
            if (listener != null) listener.onZoomSettled(currentZoom);
            return;
        }
        float ppu = pixelsPerLog();
        float nearest = currentZoom;
        float bestDistance = Float.MAX_VALUE;
        for (float candidate : rulerTicks) {
            float distance = Math.abs((float) Math.log(candidate / currentZoom)) * ppu;
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = candidate;
            }
        }
        if (bestDistance <= dp(RELEASE_DP)
                && Math.abs(nearest - currentZoom) > 0.001f) {
            animateTo(nearest);
        } else {
            setZoomRatio(currentZoom);
            if (listener != null) listener.onZoomSettled(currentZoom);
        }
    }

    private void animateTo(float target) {
        cancelSnap();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && !ValueAnimator.areAnimatorsEnabled()) {
            currentZoom = target;
            updateContentDescription();
            invalidate();
            if (listener != null) {
                listener.onZoomChanged(currentZoom, true);
                listener.onZoomSettled(currentZoom);
            }
            return;
        }
        snapAnimator = ValueAnimator.ofFloat(currentZoom, target);
        snapAnimator.setDuration(170L);
        snapAnimator.setInterpolator(new DecelerateInterpolator(1.5f));
        snapAnimator.addUpdateListener(animator -> {
            currentZoom = (float) animator.getAnimatedValue();
            updateContentDescription();
            invalidate();
            if (listener != null) listener.onZoomChanged(currentZoom, true);
        });
        snapAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                currentZoom = target;
                updateContentDescription();
                invalidate();
                hapticTick();
                if (listener != null) listener.onZoomSettled(currentZoom);
            }
        });
        snapAnimator.start();
    }

    private void animateCircleTo(float target) {
        if (getWidth() <= 0) return;
        int index = activePresetSlot(target);
        if (index < 0) return;
        RectF rest = restRect();
        float padding = dp(REST_PADDING_DP);
        float slot = (rest.width() - padding * 2f) / Math.max(1, presetTicks.size());
        float targetX = rest.left + padding + slot * (index + 0.5f);
        if (Float.isNaN(circleCenterX)) {
            circleCenterX = targetX;
            return;
        }
        if (Math.abs(circleCenterX - targetX) < 0.5f) return;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && !ValueAnimator.areAnimatorsEnabled()) {
            circleCenterX = targetX;
            invalidate();
            return;
        }
        cancelSelectionAnimator();
        selectionAnimator = ValueAnimator.ofFloat(circleCenterX, targetX);
        selectionAnimator.setDuration(190L);
        selectionAnimator.setInterpolator(new DecelerateInterpolator(1.7f));
        selectionAnimator.addUpdateListener(animator -> {
            circleCenterX = (float) animator.getAnimatedValue();
            invalidate();
        });
        selectionAnimator.start();
    }

    private void setInteracting(boolean interact) {
        if (interacting == interact) return;
        interacting = interact;
        cancelModeAnimator();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && !ValueAnimator.areAnimatorsEnabled()) {
            modeProgress = interact ? 1f : 0f;
            circleCenterX = Float.NaN;
            invalidate();
            return;
        }
        modeAnimator = ValueAnimator.ofFloat(modeProgress, interact ? 1f : 0f);
        modeAnimator.setDuration(170L);
        modeAnimator.setInterpolator(new DecelerateInterpolator(1.5f));
        modeAnimator.addUpdateListener(animator -> {
            modeProgress = (float) animator.getAnimatedValue();
            invalidate();
        });
        modeAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (!interact) circleCenterX = Float.NaN;
            }
        });
        modeAnimator.start();
    }

    private void scheduleCollapse() {
        cancelCollapse();
        postDelayed(collapseRunnable, 1400L);
    }

    private void cancelCollapse() {
        removeCallbacks(collapseRunnable);
    }

    private void cancelSnap() {
        if (snapAnimator != null) {
            snapAnimator.cancel();
            snapAnimator = null;
        }
    }

    private void cancelModeAnimator() {
        if (modeAnimator != null) {
            modeAnimator.cancel();
            modeAnimator = null;
        }
    }

    private void cancelSelectionAnimator() {
        if (selectionAnimator != null) {
            selectionAnimator.cancel();
            selectionAnimator = null;
        }
    }

    private void hapticTick() {
        try {
            if (com.fadcam.Utils.hapticsAllowedForUi(getContext())) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelSnap();
        cancelModeAnimator();
        cancelSelectionAnimator();
        cancelCollapse();
        super.onDetachedFromWindow();
    }

    private void updateContentDescription() {
        setContentDescription("Zoom " + format(currentZoom));
    }

    private float dp(float value) {
        return value * density;
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
