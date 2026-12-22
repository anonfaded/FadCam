package com.fadcam.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.lang.ref.WeakReference;

/**
 * Hands a media thumbnail's exact screen geometry and appearance to the full-screen
 * viewer. The viewer runs a native shared-thumbnail transform from/to those bounds:
 * the same media image starts as the exact centered-crop thumbnail (including the
 * source shape's rounded corners), morphs to fit-center full screen and back without
 * fading or disappearing, and the underlying source view is hidden only while the
 * matching overlay bitmap is travelling.
 */
public final class MediaTransition {

    public static final String EXTRA_TRANSITION_NAME =
            "com.fadcam.media.TRANSITION_NAME";
    public static final String EXTRA_SOURCE_BOUNDS =
            "com.fadcam.media.SOURCE_BOUNDS";
    /** Source corner radii in pixels: [topLeft, topRight, bottomRight, bottomLeft]. */
    public static final String EXTRA_SOURCE_RADII =
            "com.fadcam.media.SOURCE_RADII";
    /**
     * Aspect ratio of the intermediate source thumbnail bitmap. Records loads square
     * (center-cropped) thumbnails into the ImageView, so reproducing that two-stage
     * centered crop makes the viewer's first/last frame pixel-match the card.
     */
    public static final String EXTRA_SOURCE_THUMB_ASPECT =
            "com.fadcam.media.SOURCE_THUMB_ASPECT";

    private static WeakReference<View> sSourceView;
    private static Bitmap sSourceBitmap;
    private static boolean sSourceWasVisible;
    private static boolean sSourceHidden;

    private MediaTransition() {
    }

    /** No-op retained for callers; activity transitions are not used by the viewer. */
    public static void requestActivityTransitions(@NonNull Activity activity) {
    }

    /** No-op retained for callers; activity transitions are not used by the viewer. */
    public static void configureCallerActivity(@NonNull Activity activity) {
    }

    /** No-op retained for callers; activity transitions are not used by the viewer. */
    public static void installViewerTransitions(@NonNull Activity activity) {
    }

    /** Stable per-item transition name so a rebound/recycled thumbnail keeps the same name. */
    @NonNull
    public static String stableTransitionName(@Nullable String key) {
        String safe = key == null ? "unknown" : key;
        return "fadcam_media_" + Integer.toUnsignedString(safe.hashCode(), 36);
    }

    /**
     * Starts the viewer from {@code caller}, passing the tapped thumbnail's screen
     * bounds and shape so the viewer can run its native shared-thumbnail transform.
     */
    public static void launch(@NonNull Activity caller, @NonNull Intent intent,
                              @Nullable View sourceView) {
        if (caller.isFinishing() || caller.isDestroyed()) return;
        releaseSource();
        boolean attached = sourceView != null
                && ViewCompat.isAttachedToWindow(sourceView)
                && sourceView.getWidth() > 0
                && sourceView.getHeight() > 0;
        if (attached) {
            int[] loc = new int[2];
            sourceView.getLocationOnScreen(loc);
            Rect bounds = new Rect(loc[0], loc[1],
                    loc[0] + sourceView.getWidth(), loc[1] + sourceView.getHeight());
            intent.putExtra(EXTRA_SOURCE_BOUNDS, bounds);
            intent.putExtra(EXTRA_SOURCE_RADII, extractCornerRadii(sourceView));
            float thumbAspect = extractThumbnailAspect(sourceView);
            if (thumbAspect > 0f) {
                intent.putExtra(EXTRA_SOURCE_THUMB_ASPECT, thumbAspect);
            }
            sSourceView = new WeakReference<>(sourceView);
            sSourceBitmap = extractBitmap(sourceView);
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            caller.startActivity(intent);
            try {
                caller.overridePendingTransition(0, 0);
            } catch (Throwable ignored) {
            }
        } catch (Throwable t) {
            releaseSource();
            FLog.w("MediaTransition", "viewer launch failed: " + t.getMessage());
        }
    }

    public static boolean hasSharedTransition(@Nullable Intent intent) {
        return intent != null && intent.getStringExtra(EXTRA_TRANSITION_NAME) != null;
    }

    @Nullable
    public static Rect sourceBounds(@Nullable Intent intent) {
        if (intent == null) return null;
        try {
            return intent.getParcelableExtra(EXTRA_SOURCE_BOUNDS);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Corner radii in pixels keyed topLeft / topRight / bottomRight / bottomLeft. */
    @Nullable
    public static float[] sourceRadii(@Nullable Intent intent) {
        if (intent == null) return null;
        try {
            float[] radii = intent.getFloatArrayExtra(EXTRA_SOURCE_RADII);
            if (radii != null && radii.length == 4) return radii;
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static float sourceThumbAspect(@Nullable Intent intent) {
        if (intent == null) return 0f;
        try {
            return intent.getFloatExtra(EXTRA_SOURCE_THUMB_ASPECT, 0f);
        } catch (Throwable ignored) {
            return 0f;
        }
    }

    /** Fallback thumbnail bitmap of the tapped card, used if a live frame is unavailable. */
    @Nullable
    public static Bitmap sourceBitmap() {
        return sSourceBitmap != null && !sSourceBitmap.isRecycled() ? sSourceBitmap : null;
    }

    /** Hides/restores the source card thumbnail while the viewer owns its visuals. */
    public static void setSourceHidden(boolean hidden) {
        View view = sSourceView != null ? sSourceView.get() : null;
        if (hidden) {
            if (view == null) return;
            if (!sSourceHidden) {
                sSourceWasVisible = view.getVisibility() == View.VISIBLE;
                if (sSourceWasVisible) view.setVisibility(View.INVISIBLE);
                sSourceHidden = sSourceWasVisible;
            }
            return;
        }
        if (sSourceHidden && view != null && sSourceWasVisible) {
            view.setVisibility(View.VISIBLE);
        }
        sSourceHidden = false;
        sSourceWasVisible = false;
    }

    /** Restores the source view (if hidden) and drops the transition references. */
    public static void releaseSource() {
        setSourceHidden(false);
        sSourceView = null;
        sSourceBitmap = null;
    }

    private static float[] extractCornerRadii(@NonNull View view) {
        float fallback = view.getContext().getResources().getDimension(R.dimen.fad_corner_radius);
        float[] radii = new float[]{fallback, fallback, fallback, fallback};
        if (view instanceof ShapeableImageView) {
            try {
                ShapeAppearanceModel model = ((ShapeableImageView) view).getShapeAppearanceModel();
                if (model != null) {
                    RectF bounds = new RectF(0, 0,
                            Math.max(1, view.getWidth()), Math.max(1, view.getHeight()));
                    radii[0] = Math.max(0f, model.getTopLeftCornerSize().getCornerSize(bounds));
                    radii[1] = Math.max(0f, model.getTopRightCornerSize().getCornerSize(bounds));
                    radii[2] = Math.max(0f, model.getBottomRightCornerSize().getCornerSize(bounds));
                    radii[3] = Math.max(0f, model.getBottomLeftCornerSize().getCornerSize(bounds));
                }
            } catch (Throwable ignored) {
            }
        }
        return radii;
    }

    private static float extractThumbnailAspect(@NonNull View view) {
        if (view instanceof ImageView) {
            Drawable d = ((ImageView) view).getDrawable();
            if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                return d.getIntrinsicWidth() / (float) d.getIntrinsicHeight();
            }
        }
        return 0f;
    }

    @Nullable
    private static Bitmap extractBitmap(@NonNull View view) {
        if (view instanceof ImageView) {
            Drawable d = ((ImageView) view).getDrawable();
            if (d instanceof BitmapDrawable) {
                return ((BitmapDrawable) d).getBitmap();
            }
        }
        return null;
    }

    /** No-op retained for callers. */
    public static void applyTransitionName(@NonNull Activity activity) {
    }

    /** No-op retained for callers; the viewer finishes with its own already-played transform. */
    public static void finishWithReturnTransition(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        activity.finish();
    }
}
