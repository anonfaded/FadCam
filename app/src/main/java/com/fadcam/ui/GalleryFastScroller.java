package com.fadcam.ui;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;

/**
 * Gallery-style fast scroller with a draggable thumb and date bubble popup.
 * Attach to any RecyclerView via {@link #attachTo(RecyclerView)}.
 * Provide section text via {@link SectionIndexer}.
 *
 * <p>Features:
 * <ul>
 *     <li>Thumb grows on touch/hold</li>
 *     <li>Date bubble appears while dragging</li>
 *     <li>Auto-hides after inactivity</li>
 *     <li>Silky smooth, lag-free scrolling</li>
 * </ul>
 */
public class GalleryFastScroller extends View {

    /** Provides the section/date text for a given adapter position. */
    public interface SectionIndexer {
        @NonNull
        String getSectionText(int position);
    }

    // ── Dimensions (dp → px at init) ──
    private float density;
    private float thumbWidth;
    private float thumbWidthExpanded;
    private float thumbHeight;
    private float trackWidth;

    private float bubblePaddingH;
    private float bubblePaddingV;
    private float bubbleRadius;
    private float bubbleMarginEnd;
    private float bubbleTextSize;
    private float thumbMarginEnd;

    // ── Paints ──
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // ── State ──
    private float thumbCenterY;
    private float currentThumbWidth;
    private float dragOffsetY;
    private boolean isDragging;
    private boolean isVisible;
    private String currentSectionText = "";

    private final RectF thumbRect = new RectF();
    private final RectF bubbleRect = new RectF();

    private RecyclerView recyclerView;
    private ScrollView scrollView;
    private String scrollViewSectionText = "";
    private SectionIndexer sectionIndexer;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final long AUTO_HIDE_DELAY_MS = 1500L;
    private ValueAnimator thumbWidthAnimator;

    private final Runnable hideRunnable = () -> animateVisibility(false);

    // ── Scroll listener ──
    private final View.OnScrollChangeListener scrollViewListener =
            (v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                if (isDragging) return;
                updateThumbPositionFromScrollView();
                if (!isVisible) animateThumbWidth(thumbWidth);
                showAndScheduleHide();
            };

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
            if (!isDragging) {
                updateThumbPositionFromRecyclerView();
                if (!isVisible) {
                    animateThumbWidth(thumbWidth);
                }
                showAndScheduleHide();
            }
        }

        @Override
        public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
            // Scrolling never resizes the thumb: it stays the thin idle pill. Only
            // holding/dragging the thumb itself expands it (handled in onTouchEvent).
        }
    };

    public GalleryFastScroller(Context context) {
        super(context);
        init();
    }

    public GalleryFastScroller(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public GalleryFastScroller(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;

        // Thin idle pill hugging the screen edge; grows inward while scrolling/holding.
        thumbWidth = 3 * density;
        thumbWidthExpanded = 7 * density;
        thumbHeight = 48 * density;
        trackWidth = 2 * density;
        thumbMarginEnd = 2 * density;

        bubblePaddingH = 16 * density;
        bubblePaddingV = 10 * density;
        bubbleRadius = 12 * density;
        bubbleMarginEnd = 16 * density;
        bubbleTextSize = 14 * density;

        currentThumbWidth = thumbWidth;

        int fg = com.fadcam.theme.FadCamThemeRegistry.color(
                getContext(), R.attr.fadForegroundPrimary);
        trackPaint.setColor((fg & 0x00FFFFFF) | 0x1A000000);
        thumbPaint.setColor((fg & 0x00FFFFFF) | 0xCC000000);
        boolean light = com.fadcam.theme.FadCamThemeRegistry.current(getContext()).isLightTheme();
        bubblePaint.setColor(light ? 0xE617212D : 0xE6333333);
        bubbleTextPaint.setColor(0xFFFFFFFF);
        bubbleTextPaint.setTextSize(bubbleTextSize);
        bubbleTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        bubbleTextPaint.setTextAlign(Paint.Align.RIGHT);

        setAlpha(0f);
        isVisible = false;
    }

    /**
     * Attaches this scroller to the given RecyclerView.
     * Call this from the fragment's onViewCreated.
     */
    public void attachTo(@NonNull RecyclerView rv) {
        if (recyclerView != null) {
            recyclerView.removeOnScrollListener(scrollListener);
        }
        if (scrollView != null) {
            scrollView.setOnScrollChangeListener(null);
            scrollView = null;
        }
        recyclerView = rv;
        recyclerView.addOnScrollListener(scrollListener);
    }

    /** Attaches the same pill scroller style to a plain ScrollView (sidebar panels). */
    public void attachTo(@NonNull ScrollView sv) {
        if (recyclerView != null) {
            recyclerView.removeOnScrollListener(scrollListener);
            recyclerView = null;
        }
        if (scrollView != null) {
            scrollView.setOnScrollChangeListener(null);
        }
        scrollView = sv;
        sv.setOnScrollChangeListener(scrollViewListener);
        sv.post(() -> {
            if (scrollView == sv) updateThumbPositionFromScrollView();
        });
    }

    /**
     * Sets the section indexer that provides date text for positions.
     */
    public void setSectionIndexer(@NonNull SectionIndexer indexer) {
        this.sectionIndexer = indexer;
    }

    /**
     * Detaches from the RecyclerView. Call from onDestroyView.
     */
    public void detach() {
        handler.removeCallbacks(hideRunnable);
        if (thumbWidthAnimator != null) {
            thumbWidthAnimator.cancel();
            thumbWidthAnimator = null;
        }
        if (recyclerView != null) {
            recyclerView.removeOnScrollListener(scrollListener);
            recyclerView = null;
        }
        if (scrollView != null) {
            scrollView.setOnScrollChangeListener(null);
            scrollView = null;
        }
    }

    private float getTrackTop() {
        return thumbHeight / 2f;
    }

    private float getTrackBottom(int h) {
        return Math.max(getTrackTop(), h - thumbHeight / 2f);
    }

    private float getLaneCenterX(int w) {
        // Fixed lane so the thumb grows inward while its right edge hugs the screen edge.
        return w - thumbMarginEnd - thumbWidthExpanded / 2f;
    }

    private float clampThumbCenterY(float y, int h) {
        return Math.max(getTrackTop(), Math.min(y, getTrackBottom(h)));
    }

    /** Recomputes the live thumb bounds from current width/position state. */
    private boolean updateThumbRect() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return false;
        float centerX = getLaneCenterX(w);
        float clampedY = clampThumbCenterY(thumbCenterY, h);
        thumbRect.set(
                centerX - currentThumbWidth / 2f,
                clampedY - thumbHeight / 2f,
                centerX + currentThumbWidth / 2f,
                clampedY + thumbHeight / 2f);
        return true;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (recyclerView == null && scrollView == null) return;

        int w = getWidth();
        int h = getHeight();
        if (h <= 0 || w <= 0) return;

        // ── Track ──
        float centerX = getLaneCenterX(w);
        float trackTop = getTrackTop();
        float trackBottom = getTrackBottom(h);
        canvas.drawRoundRect(
                centerX - trackWidth / 2f, trackTop,
                centerX + trackWidth / 2f, trackBottom,
                trackWidth / 2f, trackWidth / 2f,
                trackPaint);

        // ── Thumb (pill radius tracks its animated width) ──
        if (!updateThumbRect()) return;
        float radius = currentThumbWidth / 2f;
        canvas.drawRoundRect(thumbRect, radius, radius, thumbPaint);

        // ── Bubble (only while dragging) ──
        if (isDragging && currentSectionText != null && !currentSectionText.isEmpty()) {
            float clampedY = clampThumbCenterY(thumbCenterY, h);
            float textWidth = bubbleTextPaint.measureText(currentSectionText);
            Paint.FontMetrics fm = bubbleTextPaint.getFontMetrics();
            float textHeight = fm.descent - fm.ascent;
            float bubbleWidth = textWidth + bubblePaddingH * 2;
            float bubbleHeight = textHeight + bubblePaddingV * 2;

            float bubbleRight = thumbRect.left - bubbleMarginEnd;
            float bubbleLeft = bubbleRight - bubbleWidth;
            float bubbleTop = clampedY - bubbleHeight / 2f;
            float bubbleBottom = clampedY + bubbleHeight / 2f;

            // Clamp to view bounds
            if (bubbleTop < 0) {
                bubbleTop = 0;
                bubbleBottom = bubbleHeight;
            }
            if (bubbleBottom > h) {
                bubbleBottom = h;
                bubbleTop = h - bubbleHeight;
            }

            bubbleRect.set(bubbleLeft, bubbleTop, bubbleRight, bubbleBottom);
            canvas.drawRoundRect(bubbleRect, bubbleRadius, bubbleRadius, bubblePaint);

            float textX = bubbleRight - bubblePaddingH;
            float textY = bubbleTop + bubblePaddingV - fm.ascent;
            canvas.drawText(currentSectionText, textX, textY, bubbleTextPaint);
        }
    }

    /**
     * True only when a touch lands on the visible thumb itself (with a small grab slop).
     * Empty track taps and the rest of the right lane pass through to the list.
     */
    public boolean isThumbTouchTarget(float localX, float localY) {
        if ((recyclerView == null && scrollView == null) || !isVisible || getAlpha() < 0.1f) return false;
        if (!updateThumbRect()) return false;
        float slop = 12 * density;
        return localX >= thumbRect.left - slop
                && localX <= thumbRect.right + slop
                && localY >= thumbRect.top - slop
                && localY <= thumbRect.bottom + slop;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (recyclerView == null && scrollView == null) return false;
        // Don't intercept touches while hidden or while fading out.
        if (!isVisible || getAlpha() < 0.1f) return false;

        int h = getHeight();
        float trackTop = getTrackTop();
        float trackBottom = getTrackBottom(h);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float x = event.getX();
                float y = event.getY();
                if (!isThumbTouchTarget(x, y)) return false;

                isDragging = true;
                dragOffsetY = y - clampThumbCenterY(thumbCenterY, h);
                handler.removeCallbacks(hideRunnable);
                animateThumbWidth(thumbWidthExpanded);
                updateSectionText();
                invalidate();
                // Request parent not to intercept touch (e.g., SwipeRefreshLayout)
                ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!isDragging) return false;
                float target = event.getY() - dragOffsetY;
                thumbCenterY = Math.max(trackTop, Math.min(target, trackBottom));
                scrollRecyclerViewToThumb(trackTop, trackBottom);
                updateSectionText();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!isDragging) return false;
                isDragging = false;
                dragOffsetY = 0f;
                animateThumbWidth(thumbWidth);
                scheduleHide();
                invalidate();
                ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
                return true;
            }
        }
        return false;
    }

    // ── Scroll ↔ Thumb mapping ──

    private void updateThumbPositionFromRecyclerView() {
        if (recyclerView == null || getHeight() <= 0) return;

        int h = getHeight();
        float trackTop = thumbHeight / 2f;
        float trackBottom = h - thumbHeight / 2f;
        float trackRange = trackBottom - trackTop;
        if (trackRange <= 0) return;

        float scrollFraction = computeScrollFraction();
        thumbCenterY = trackTop + scrollFraction * trackRange;
        updateSectionText();
        invalidate();
    }

    private void updateThumbPositionFromScrollView() {
        if (scrollView == null) return;
        int h = getHeight();
        if (h <= 0) return;
        float trackTop = thumbHeight / 2f;
        float trackBottom = h - thumbHeight / 2f;
        float trackRange = trackBottom - trackTop;
        if (trackRange <= 0) return;
        float scrollFraction = computeScrollFraction();
        thumbCenterY = trackTop + scrollFraction * trackRange;
        updateSectionText();
        invalidate();
    }

    private float computeScrollFraction() {
        if (scrollView != null) {
            View child = scrollView.getChildCount() > 0 ? scrollView.getChildAt(0) : null;
            if (child == null) return 0f;
            int range = child.getHeight()
                    - (scrollView.getHeight() - scrollView.getPaddingTop()
                    - scrollView.getPaddingBottom());
            if (range <= 0) return 0f;
            return Math.max(0f, Math.min(1f, (float) scrollView.getScrollY() / range));
        }
        if (recyclerView == null) return 0f;
        int offset = recyclerView.computeVerticalScrollOffset();
        int range = recyclerView.computeVerticalScrollRange() - recyclerView.computeVerticalScrollExtent();
        return range > 0 ? Math.max(0f, Math.min(1f, (float) offset / range)) : 0f;
    }

    private void scrollRecyclerViewToThumb(float trackTop, float trackBottom) {
        if (recyclerView == null && scrollView == null) return;
        float trackRange = trackBottom - trackTop;
        if (trackRange <= 0) return;

        float fraction = (thumbCenterY - trackTop) / trackRange;
        fraction = Math.max(0f, Math.min(1f, fraction));

        if (scrollView != null) {
            View child = scrollView.getChildCount() > 0 ? scrollView.getChildAt(0) : null;
            if (child == null) return;
            int maxScroll = Math.max(0, child.getHeight()
                    - (scrollView.getHeight() - scrollView.getPaddingTop()
                    - scrollView.getPaddingBottom()));
            scrollView.scrollTo(0, Math.round(fraction * maxScroll));
            return;
        }

        RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
        if (adapter == null) return;

        int itemCount = adapter.getItemCount();
        if (itemCount <= 0) return;

        int targetPos = Math.round(fraction * (itemCount - 1));
        targetPos = Math.max(0, Math.min(targetPos, itemCount - 1));

        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (lm instanceof LinearLayoutManager) {
            ((LinearLayoutManager) lm).scrollToPositionWithOffset(targetPos, 0);
        } else {
            recyclerView.scrollToPosition(targetPos);
        }
    }

    private void updateSectionText() {
        if (scrollView != null || sectionIndexer == null || recyclerView == null) {
            currentSectionText = "";
            return;
        }
        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (lm instanceof LinearLayoutManager) {
            int firstVisible = ((LinearLayoutManager) lm).findFirstVisibleItemPosition();
            if (firstVisible >= 0) {
                currentSectionText = sectionIndexer.getSectionText(firstVisible);
                return;
            }
        }
        currentSectionText = "";
    }

    // ── Animations ──

    private void animateThumbWidth(float targetWidth) {
        if (Math.abs(currentThumbWidth - targetWidth) < 0.5f) return;
        if (thumbWidthAnimator != null) {
            thumbWidthAnimator.cancel();
        }
        thumbWidthAnimator = ValueAnimator.ofFloat(currentThumbWidth, targetWidth);
        thumbWidthAnimator.setDuration(180);
        thumbWidthAnimator.setInterpolator(new DecelerateInterpolator(1.6f));
        thumbWidthAnimator.addUpdateListener(animation -> {
            currentThumbWidth = (float) animation.getAnimatedValue();
            invalidate();
        });
        thumbWidthAnimator.start();
    }

    private void animateVisibility(boolean show) {
        if (show == isVisible) return;
        isVisible = show;
        if (!show) {
            animateThumbWidth(thumbWidth);
        }
        animate().cancel();
        animate()
                .alpha(show ? 1f : 0f)
                .setDuration(show ? 150 : 300)
                .setListener(null)
                .start();
    }

    private void showAndScheduleHide() {
        handler.removeCallbacks(hideRunnable);
        if (!isVisible) {
            animateVisibility(true);
        }
        scheduleHide();
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideRunnable);
        handler.postDelayed(hideRunnable, AUTO_HIDE_DELAY_MS);
    }
}
