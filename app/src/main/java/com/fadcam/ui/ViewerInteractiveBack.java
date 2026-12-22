package com.fadcam.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.fadcam.R;
import com.fadcam.ui.widgets.BottomRoundedFrameLayout;

import java.util.ArrayList;

/**
 * Native shared-thumbnail transition for the photo/video viewers.
 *
 * <p>The viewer window is translucent and the source card stays underneath. While the
 * viewer opens, the source view is hidden and a full-screen overlay draws the same media
 * bitmap: it starts as the exact centered-crop thumbnail filling the source slot (with
 * the source shape's rounded corners) and morphs continuously to fit-center full screen.
 * No image alpha fade is used — only the canvas background fades in behind it. Closing
 * (back button, system back, or live back-swipe scrubbing) runs the exact reverse: the
 * image shrinks into the source thumbnail slot with the same crop/rounding and, on the
 * final frame, the real source card thumbnail is restored under it before the viewer
 * finishes. The source view is never left blank/disappearing mid-flight.</p>
 */
public final class ViewerInteractiveBack {

    private static final long ENTER_MS = 420L;
    private static final long RETURN_MS = 320L;
    private static final long FULL_EXIT_MS = 360L;

    private final Activity activity;
    private final View root;
    private final RectF targetBounds = new RectF();
    private final float[] sourceRadii = new float[4];
    private final float sourceThumbAspect;
    private final boolean hasTarget;
    private final TransitionLayer layer;
    @Nullable private final Drawable background;
    private final int backgroundBaseAlpha;
    @Nullable private Bitmap fallbackBitmap;
    @Nullable private Bitmap transitionBitmap;
    @Nullable private View mediaContent;

    private final int[] startLoc = new int[2];
    private boolean startCaptured;
    private final RectF sourceLocal = new RectF();

    private final ArrayList<View> hiddenChildren = new ArrayList<>();
    private final ArrayList<Float> hiddenChildAlphas = new ArrayList<>();

    private ValueAnimator animator;
    private float progress = 0f;
    private boolean active = false;
    private boolean enterSettling = false;
    private boolean exitSettling = false;
    private boolean enterPlayed = false;
    private boolean completed = false;

    public ViewerInteractiveBack(@NonNull Activity activity, @NonNull View root) {
        this.activity = activity;
        this.root = root;
        Rect bounds = MediaTransition.sourceBounds(activity.getIntent());
        this.hasTarget = bounds != null && bounds.width() > 0 && bounds.height() > 0;
        if (hasTarget) targetBounds.set(bounds);
        float fallbackRadius = activity.getResources().getDimension(R.dimen.fad_corner_radius);
        float[] radii = MediaTransition.sourceRadii(activity.getIntent());
        // Keep the same rounded corner value (24 dp) on all four corners throughout the
        // shared-thumbnail motion — never morphing/growing the radius with progress.
        float roundedCorner = fallbackRadius;
        if (radii != null && radii.length == 4) {
            for (float r : radii) roundedCorner = Math.max(roundedCorner, r);
        }
        sourceRadii[0] = roundedCorner;
        sourceRadii[1] = roundedCorner;
        sourceRadii[2] = roundedCorner;
        sourceRadii[3] = roundedCorner;
        this.sourceThumbAspect = MediaTransition.sourceThumbAspect(activity.getIntent());
        this.fallbackBitmap = MediaTransition.sourceBitmap();
        Drawable bg = root.getBackground();
        this.background = bg != null ? bg.mutate() : null;
        this.backgroundBaseAlpha = background != null ? background.getAlpha() : 255;
        if (root instanceof BottomRoundedFrameLayout) {
            // The moving shape carries its own rounded clipping; the root stays full-screen.
            ((BottomRoundedFrameLayout) root).setCornerRadiiXY(0f, 0f, 0f, 0f);
        }
        TransitionLayer createdLayer = null;
        if (root instanceof ViewGroup) {
            createdLayer = new TransitionLayer(root.getContext());
            createdLayer.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            createdLayer.setVisibility(View.GONE);
            createdLayer.setClickable(false);
            createdLayer.setFocusable(false);
            ((ViewGroup) root).addView(createdLayer);
            createdLayer.bringToFront();
        }
        this.layer = createdLayer;
    }

    /** Sets the actual viewer media view whose bitmap drives the shared transform. */
    public void setMediaContent(@Nullable View mediaContent) {
        this.mediaContent = mediaContent;
    }

    public boolean hasTarget() {
        return hasTarget && layer != null;
    }

    public boolean isBusy() {
        return active || enterSettling || exitSettling || completed;
    }

    public boolean isExitSettlingOrCompleted() {
        return exitSettling || completed;
    }

    /** Called once after the root is inflated: keep it invisible until media is ready. */
    public void prepareEnter() {
        if (hasTarget() && layer != null) {
            root.setAlpha(0f);
            layer.setVisibility(View.GONE);
        } else {
            root.setAlpha(1f);
        }
    }

    /** Expands the actual thumbnail image from the source slot to fit-center full screen. */
    public void playEnter() {
        if (!hasTarget() || layer == null) {
            root.setAlpha(1f);
            return;
        }
        if (!enterPlayed && (root.getWidth() <= 0 || root.getHeight() <= 0)) {
            root.post(this::playEnter);
            return;
        }
        if (exitSettling || completed) return;
        cancelAnimator();
        active = false;
        enterSettling = true;
        if (!startCaptured) captureStartLocation();
        Bitmap bitmap = captureMediaBitmap();
        if (bitmap == null) {
            // No drawable/frame available yet: reveal normally; a later back can still
            // capture and transform if the media is ready.
            enterPlayed = false;
            enterSettling = false;
            root.setAlpha(1f);
            return;
        }
        enterPlayed = true;
        startTransitionFor(bitmap);
        applyProgress(1f);
        animateProgress(1f, 0f, ENTER_MS, () -> {
            if (closingGuard()) return;
            finishTransformToFull();
            enterSettling = false;
        });
    }

    /** Called when the finger crosses touch slop and owns a back swipe. */
    public void beginSwipe() {
        if (!hasTarget() || layer == null) return;
        cancelAnimator();
        enterSettling = false;
        exitSettling = false;
        completed = false;
        if (!startCaptured) captureStartLocation();
        Bitmap bitmap = captureMediaBitmap();
        if (bitmap == null) bitmap = transitionBitmap;
        if (bitmap == null) {
            active = false;
            return;
        }
        startTransitionFor(bitmap);
        active = true;
        applyProgress(0f);
    }

    /** Live finger progress 0..1. */
    public void updateProgress(float value) {
        if (!hasTarget() || !active) return;
        applyProgress(value);
    }

    /** Release before the commit threshold (or system cancel): animate back to full. */
    public void cancelSwipe() {
        if (!hasTarget() || !active) return;
        active = false;
        exitSettling = true;
        float from = progress;
        if (from <= 0.001f) {
            applyProgress(0f);
            finishTransformToFull();
            exitSettling = false;
            return;
        }
        long duration = Math.max(150L, Math.round(260f * from));
        animateProgress(from, 0f, duration, () -> {
            if (completed) return;
            finishTransformToFull();
            exitSettling = false;
        });
    }

    /** Release past threshold: complete the reverse transform then invoke onComplete. */
    public void commitSwipe(@NonNull Runnable onComplete) {
        if (!hasTarget() || layer == null || transitionBitmap == null) {
            onComplete.run();
            return;
        }
        active = false;
        exitSettling = true;
        float from = progress;
        long duration = Math.max(140L, Math.round(RETURN_MS * (1f - from)));
        animateProgress(from, 1f, duration, () -> {
            applyProgress(1f);
            MediaTransition.setSourceHidden(false);
            exitSettling = false;
            completed = true;
            onComplete.run();
        });
    }

    /** Back button / system back: play the full reverse transform into the thumbnail. */
    public void completeAndFinish(@NonNull Runnable onComplete) {
        if (!hasTarget() || layer == null) {
            onComplete.run();
            return;
        }
        if (completed) {
            onComplete.run();
            return;
        }
        if (exitSettling) return; // an existing exit settle will finish the activity
        cancelAnimator();
        enterSettling = false;
        boolean wasActive = active;
        active = false;
        if (!wasActive) {
            if (!enterPlayed && progress <= 0.001f && layer.getVisibility() != View.VISIBLE) {
                onComplete.run();
                return;
            }
            if (!startCaptured) captureStartLocation();
            Bitmap bitmap = captureMediaBitmap();
            if (bitmap == null) bitmap = transitionBitmap;
            if (bitmap == null) {
                onComplete.run();
                return;
            }
            startTransitionFor(bitmap);
            applyProgress(0f);
        }
        exitSettling = true;
        final float from = progress;
        long duration = Math.max(140L,
                Math.round(FULL_EXIT_MS * Math.max(0.25f, 1f - from)));
        animateProgress(from, 1f, duration, () -> {
            applyProgress(1f);
            MediaTransition.setSourceHidden(false);
            exitSettling = false;
            completed = true;
            onComplete.run();
        });
    }

    /** Cancels any pending animator when the activity is torn down. */
    public void detach() {
        cancelAnimator();
        active = false;
        enterSettling = false;
        exitSettling = false;
        if (layer != null) layer.setVisibility(View.GONE);
        restoreRootChildren();
        restoreBackground();
        root.setAlpha(1f);
        MediaTransition.releaseSource();
    }

    private boolean closingGuard() {
        return completed || exitSettling || active;
    }

    private void captureStartLocation() {
        root.getLocationOnScreen(startLoc);
        sourceLocal.set(targetBounds.left - startLoc[0],
                targetBounds.top - startLoc[1],
                targetBounds.right - startLoc[0],
                targetBounds.bottom - startLoc[1]);
        startCaptured = true;
    }

    private void startTransitionFor(@NonNull Bitmap bitmap) {
        cancelAnimator();
        transitionBitmap = bitmap;
        MediaTransition.setSourceHidden(true);
        root.setAlpha(1f);
        hideRootChildren();
        if (!startCaptured) captureStartLocation();
        if (layer != null) {
            layer.setTransition(bitmap, sourceLocal, sourceRadii, sourceThumbAspect);
            layer.setVisibility(View.VISIBLE);
            layer.bringToFront();
        }
    }

    private void hideRootChildren() {
        if (!hiddenChildren.isEmpty() || !(root instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == layer) continue;
            hiddenChildren.add(child);
            hiddenChildAlphas.add(child.getAlpha());
            child.setAlpha(0f);
        }
    }

    private void restoreRootChildren() {
        for (int i = 0; i < hiddenChildren.size(); i++) {
            View child = hiddenChildren.get(i);
            if (child != null) child.setAlpha(hiddenChildAlphas.get(i));
        }
        hiddenChildren.clear();
        hiddenChildAlphas.clear();
    }

    private void finishTransformToFull() {
        applyProgress(0f);
        if (layer != null) layer.setVisibility(View.GONE);
        restoreRootChildren();
        restoreBackground();
        transitionBitmap = null;
    }

    private void restoreBackground() {
        if (background != null) background.setAlpha(backgroundBaseAlpha);
    }

    @Nullable
    private Bitmap captureMediaBitmap() {
        if (mediaContent instanceof ImageView) {
            Drawable drawable = ((ImageView) mediaContent).getDrawable();
            if (drawable instanceof BitmapDrawable) {
                Bitmap bmp = ((BitmapDrawable) drawable).getBitmap();
                if (bmp != null && !bmp.isRecycled()) return bmp;
            }
            if (drawable != null) {
                int w = drawable.getIntrinsicWidth();
                int h = drawable.getIntrinsicHeight();
                if (w > 0 && h > 0) {
                    try {
                        Bitmap rendered = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(rendered);
                        drawable.setBounds(0, 0, w, h);
                        drawable.draw(canvas);
                        return rendered;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        View source = mediaContent != null ? mediaContent : root;
        android.view.TextureView texture = findTextureView(source);
        if (texture != null && texture.isAvailable()
                && texture.getWidth() > 0 && texture.getHeight() > 0) {
            try {
                Bitmap frame = texture.getBitmap(texture.getWidth(), texture.getHeight());
                if (frame != null && !frame.isRecycled()) return frame;
            } catch (Throwable ignored) {
            }
        }
        if (fallbackBitmap != null && !fallbackBitmap.isRecycled()) return fallbackBitmap;
        return null;
    }

    @Nullable
    private static android.view.TextureView findTextureView(@Nullable View view) {
        if (view == null) return null;
        if (view instanceof android.view.TextureView) {
            return (android.view.TextureView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.view.TextureView found = findTextureView(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void applyProgress(float value) {
        float p = Math.max(0f, Math.min(1f, value));
        progress = p;
        if (!hasTarget || layer == null || transitionBitmap == null) return;
        if (!startCaptured) captureStartLocation();
        int rootW = root.getWidth();
        int rootH = root.getHeight();
        if (rootW <= 0 || rootH <= 0) return;
        layer.setProgress(p, rootW, rootH);
        float bgAlpha = 1f - smoothstep(p);
        if (background != null) {
            background.setAlpha(Math.round(backgroundBaseAlpha * Math.max(0f, Math.min(1f, bgAlpha))));
        }
    }

    private static float smoothstep(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        return c * c * (3f - 2f * c);
    }

    private void animateProgress(float from, float to, long duration,
                                 @Nullable Runnable endAction) {
        cancelAnimator();
        ValueAnimator anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration(Math.max(1L, duration));
        anim.setInterpolator(new FastOutSlowInInterpolator());
        anim.addUpdateListener(a -> applyProgress((float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animator != animation) return;
                animator = null;
                if (cancelled) return;
                if (endAction != null) endAction.run();
            }
        });
        animator = anim;
        anim.start();
    }

    private void cancelAnimator() {
        if (animator != null) {
            ValueAnimator running = animator;
            animator = null;
            running.cancel();
        }
    }

    /**
     * Full-screen transparent overlay that draws the media bitmap with an interpolated
     * matrix (center-crop thumbnail → fit-center full screen) clipped to a moving rounded
     * frame. No alpha fade is applied to the bitmap itself.
     */
    private static final class TransitionLayer extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG
                | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Path clipPath = new Path();
        private final RectF frame = new RectF();
        private final RectF sourceRect = new RectF();
        private final float[] radii = new float[4];
        private final float[] radii8 = new float[8];
        private final Matrix matrix = new Matrix();
        private final float[] startValues = new float[9];
        private final float[] endValues = new float[9];
        private final float[] values = new float[9];
        @Nullable private Bitmap bitmap;
        private float thumbAspect;
        private float progress;
        private boolean geometryReady;

        TransitionLayer(@NonNull Context context) {
            super(context);
            setWillNotDraw(false);
        }

        void setTransition(@NonNull Bitmap bitmap, @NonNull RectF source,
                           @NonNull float[] cornerRadii, float sourceThumbAspect) {
            this.bitmap = bitmap;
            sourceRect.set(source);
            System.arraycopy(cornerRadii, 0, radii, 0, Math.min(4, cornerRadii.length));
            radii8[0] = radii[0];
            radii8[1] = radii[0];
            radii8[2] = radii[1];
            radii8[3] = radii[1];
            radii8[4] = radii[2];
            radii8[5] = radii[2];
            radii8[6] = radii[3];
            radii8[7] = radii[3];
            thumbAspect = sourceThumbAspect;
            geometryReady = false;
        }

        void setProgress(float p, int rootW, int rootH) {
            if (bitmap == null || bitmap.isRecycled() || rootW <= 0 || rootH <= 0) return;
            if (!geometryReady) buildGeometry(rootW, rootH);
            progress = p;
            for (int i = 0; i < 9; i++) {
                values[i] = endValues[i] + (startValues[i] - endValues[i]) * p;
            }
            matrix.setValues(values);
            frame.set(sourceRect.left * p,
                    sourceRect.top * p,
                    rootW + (sourceRect.right - rootW) * p,
                    rootH + (sourceRect.bottom - rootH) * p);
            clipPath.reset();
            clipPath.addRoundRect(frame, radii8, Path.Direction.CW);
            invalidate();
        }

        private void buildGeometry(int rootW, int rootH) {
            float w = bitmap.getWidth();
            float h = bitmap.getHeight();
            float srcW = Math.max(1f, sourceRect.width());
            float srcH = Math.max(1f, sourceRect.height());
            float viewAspect = srcW / srcH;
            float firstAspect = thumbAspect > 0f ? thumbAspect : viewAspect;
            float rw = w;
            float rh = h;
            // First centered crop: the source thumbnail bitmap's own crop (e.g. square).
            if (rw / rh > firstAspect) {
                rw = rh * firstAspect;
            } else {
                rh = rw / firstAspect;
            }
            // Second centered crop: the ImageView centerCrop into the source slot aspect.
            if (rw / rh > viewAspect) {
                rw = rh * viewAspect;
            } else {
                rh = rw / viewAspect;
            }
            float scaleStart = srcW / Math.max(1f, rw);
            float left = (w - rw) * 0.5f;
            float top = (h - rh) * 0.5f;
            startValues[0] = scaleStart;
            startValues[1] = 0f;
            startValues[2] = sourceRect.left - left * scaleStart;
            startValues[3] = 0f;
            startValues[4] = scaleStart;
            startValues[5] = sourceRect.top - top * scaleStart;
            startValues[6] = 0f;
            startValues[7] = 0f;
            startValues[8] = 1f;

            float scaleEnd = Math.min(rootW / w, rootH / h);
            endValues[0] = scaleEnd;
            endValues[1] = 0f;
            endValues[2] = (rootW - w * scaleEnd) * 0.5f;
            endValues[3] = 0f;
            endValues[4] = scaleEnd;
            endValues[5] = (rootH - h * scaleEnd) * 0.5f;
            endValues[6] = 0f;
            endValues[7] = 0f;
            endValues[8] = 1f;
            geometryReady = true;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (bitmap == null || bitmap.isRecycled() || !geometryReady) return;
            int save = canvas.save();
            canvas.clipPath(clipPath);
            canvas.drawBitmap(bitmap, matrix, paint);
            canvas.restoreToCount(save);
        }
    }
}
