package com.fadcam.ui.widgets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Inline exposure-compensation slider for the fullscreen viewfinder. It uses the
 * same visual language as the zoom capsule: a dark rounded track, fine ticks, and
 * a light thumb carrying the live EV value.
 */
public class EvSliderView extends View {

    public interface Listener {
        void onEvChanged(int index, boolean fromUser);

        void onEvSettled(int index);
    }

    private static final int PILL_COLOR = 0xD9121417;
    private static final int LIGHT_COLOR = 0xFFE9E4DA;
    private static final int INK_COLOR = 0xFF111214;

    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    private int minIndex = -4;
    private int maxIndex = 4;
    private int currentIndex = 0;
    private float evStep = 1f;
    private float density;
    private boolean dragging;
    private Listener listener;

    public EvSliderView(Context context) {
        super(context);
        init();
    }

    public EvSliderView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public EvSliderView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        pillPaint.setStyle(Paint.Style.FILL);
        pillPaint.setColor(PILL_COLOR);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setColor(0xFFFFFFFF);
        thumbPaint.setStyle(Paint.Style.FILL);
        thumbPaint.setColor(LIGHT_COLOR);
        textPaint.setColor(INK_COLOR);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        setClickable(true);
        setFocusable(true);
        setHapticFeedbackEnabled(true);
        updateContentDescription();
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void setRange(int min, int max, float step, int current) {
        minIndex = min;
        maxIndex = Math.max(min, max);
        evStep = step > 0f ? step : 1f;
        currentIndex = clamp(current);
        updateContentDescription();
        invalidate();
    }

    public void setEvIndex(int index) {
        currentIndex = clamp(index);
        updateContentDescription();
        invalidate();
    }

    public int getEvIndex() {
        return currentIndex;
    }

    private int clamp(int index) {
        return Math.max(minIndex, Math.min(maxIndex, index));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float inset = dp(2f);
        pillRect.set(inset, inset, getWidth() - inset, getHeight() - inset);
        float radius = pillRect.height() / 2f;
        canvas.drawRoundRect(pillRect, radius, radius, pillPaint);

        int count = maxIndex - minIndex;
        float left = pillRect.left + dp(14f);
        float right = pillRect.right - dp(14f);
        float usable = Math.max(1f, right - left);
        float centerY = pillRect.centerY();

        tickPaint.setStrokeWidth(dp(1.2f));
        for (int index = minIndex; index <= maxIndex; index++) {
            float x = left + (count == 0 ? 0.5f : (index - minIndex) / (float) count) * usable;
            boolean zero = Math.abs(index * evStep) < 0.001f;
            boolean whole = Math.abs(index * evStep - Math.round(index * evStep)) < 0.001f;
            tickPaint.setAlpha(zero ? 235 : (whole ? 150 : 90));
            float half = zero ? dp(8f) : (whole ? dp(6f) : dp(4f));
            canvas.drawLine(x, centerY - half, x, centerY + half, tickPaint);
        }

        float rawX = left + (count == 0 ? 0.5f
                : (currentIndex - minIndex) / (float) count) * usable;
        float thumbRadius = Math.min(dp(18f), pillRect.height() / 2f - dp(3f));
        float thumbX = Math.max(pillRect.left + thumbRadius,
                Math.min(pillRect.right - thumbRadius, rawX));
        canvas.drawCircle(thumbX, centerY, thumbRadius, thumbPaint);

        String label = formatEv(currentIndex * evStep);
        textPaint.setTextSize(sp(label.length() >= 5 ? 10f : 11.5f));
        canvas.drawText(label, thumbX, centerY + dp(4f), textPaint);
    }

    private String formatEv(float ev) {
        if (Math.abs(ev) < 0.001f) return "0.0";
        return String.format(Locale.US, "%+.1f", ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || maxIndex <= minIndex) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromTouch(event.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) updateFromTouch(event.getX());
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    if (listener != null) listener.onEvSettled(currentIndex);
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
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

    private void updateFromTouch(float x) {
        float inset = dp(2f);
        float left = inset + dp(14f);
        float right = getWidth() - inset - dp(14f);
        if (right <= left) return;
        int count = maxIndex - minIndex;
        float t = Math.max(0f, Math.min(1f, (x - left) / (right - left)));
        int next = clamp(Math.round(minIndex + t * count));
        if (next == currentIndex) return;
        currentIndex = next;
        updateContentDescription();
        invalidate();
        hapticTick();
        if (listener != null) listener.onEvChanged(currentIndex, true);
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

    private void updateContentDescription() {
        setContentDescription("Exposure " + formatEv(currentIndex * evStep));
    }

    private float dp(float value) {
        return value * density;
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
