package com.fadcam.ui;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.view.ViewCompat;

import com.fadcam.FLog;
import com.google.android.material.transition.platform.MaterialContainerTransform;
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Native Material container-transform transition between a media thumbnail and its
 * full-screen viewer (Activity enter/return transitions + platform shared elements).
 *
 * <p>Opening expands the tapped thumbnail into the viewer; any back/close runs the exact
 * reverse transform so the media shrinks back into the originating grid thumbnail. No
 * bitmap snapshots or custom cross-activity slide animations are used.</p>
 */
public final class MediaTransition {

    public static final String EXTRA_TRANSITION_NAME =
            "com.fadcam.media.TRANSITION_NAME";

    private static final long ENTER_DURATION_MS = 420L;
    private static final long RETURN_DURATION_MS = 360L;
    private static final AtomicLong FALLBACK_COUNTER = new AtomicLong();

    private MediaTransition() {
    }

    /** Must be called before super.onCreate() to enable platform activity transitions. */
    public static void requestActivityTransitions(@NonNull Activity activity) {
        try {
            Window window = activity.getWindow();
            if (window != null) window.requestFeature(Window.FEATURE_ACTIVITY_TRANSITIONS);
        } catch (Throwable ignored) {
        }
    }

    /** Installs the exit shared-element callback on the caller activity (MainActivity). */
    public static void configureCallerActivity(@NonNull Activity activity) {
        try {
            Window window = activity.getWindow();
            if (window == null) return;
            activity.setExitSharedElementCallback(
                    new MaterialContainerTransformSharedElementCallback());
            window.setSharedElementsUseOverlay(false);
        } catch (Throwable t) {
            FLog.w("MediaTransition", "caller transition setup failed: " + t.getMessage());
        }
    }

    /** Installs enter/return container transforms on the destination viewer window. */
    public static void installViewerTransitions(@NonNull Activity activity) {
        try {
            Window window = activity.getWindow();
            if (window == null) return;
            activity.setEnterSharedElementCallback(
                    new MaterialContainerTransformSharedElementCallback());
            MaterialContainerTransform enter = new MaterialContainerTransform();
            enter.addTarget(android.R.id.content);
            enter.setDuration(ENTER_DURATION_MS);
            enter.setScrimColor(Color.TRANSPARENT);
            MaterialContainerTransform ret = new MaterialContainerTransform();
            ret.addTarget(android.R.id.content);
            ret.setDuration(RETURN_DURATION_MS);
            ret.setScrimColor(Color.TRANSPARENT);
            final Interpolator curve = new FastOutSlowInInterpolator();
            enter.setInterpolator(curve);
            ret.setInterpolator(curve);
            enter.setElevationShadowEnabled(false);
            ret.setElevationShadowEnabled(false);
            window.setSharedElementsUseOverlay(false);
            window.setSharedElementEnterTransition(enter);
            window.setSharedElementReturnTransition(ret);
            window.setAllowEnterTransitionOverlap(true);
            window.setAllowReturnTransitionOverlap(true);
        } catch (Throwable t) {
            FLog.w("MediaTransition", "viewer transition setup failed: " + t.getMessage());
        }
    }

    /** Stable per-item transition name so a rebound/recycled thumbnail keeps the same name. */
    @NonNull
    public static String stableTransitionName(@Nullable String key) {
        String safe = key == null ? "unknown" : key;
        return "fadcam_media_" + Integer.toUnsignedString(safe.hashCode(), 36);
    }

    /**
     * Starts the viewer from {@code caller} with the native shared-element container
     * transform when the tapped thumbnail is live and has a transition name.
     */
    public static void launch(@NonNull Activity caller, @NonNull Intent intent,
                              @Nullable View sourceView) {
        if (caller.isFinishing() || caller.isDestroyed()) return;
        boolean attached = sourceView != null
                && ViewCompat.isAttachedToWindow(sourceView)
                && sourceView.getWidth() > 0
                && sourceView.getHeight() > 0;
        String name = attached ? ViewCompat.getTransitionName(sourceView) : null;
        if (attached && (name == null || name.isEmpty())) {
            name = "fadcam_media_" + SystemClock.uptimeMillis() + "_"
                    + FALLBACK_COUNTER.incrementAndGet();
            ViewCompat.setTransitionName(sourceView, name);
        }
        final boolean canTransform = attached && name != null && !name.isEmpty();
        try {
            if (canTransform) {
                intent.putExtra(EXTRA_TRANSITION_NAME, name);
                ActivityOptions options = ActivityOptions.makeSceneTransitionAnimation(
                        caller, sourceView, name);
                caller.startActivity(intent, options.toBundle());
            } else {
                caller.startActivity(intent);
            }
        } catch (Throwable t) {
            FLog.w("MediaTransition", "shared-element launch failed: " + t.getMessage());
            try {
                caller.startActivity(intent);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean hasSharedTransition(@Nullable Intent intent) {
        return intent != null && intent.getStringExtra(EXTRA_TRANSITION_NAME) != null;
    }

    @Nullable
    public static String transitionName(@Nullable Intent intent) {
        return intent != null ? intent.getStringExtra(EXTRA_TRANSITION_NAME) : null;
    }

    /** Matches the destination root's transition name to the caller's source thumbnail. */
    public static void applyTransitionName(@NonNull Activity activity) {
        String name = transitionName(activity.getIntent());
        if (name == null) return;
        View content = activity.findViewById(android.R.id.content);
        if (content != null) {
            ViewCompat.setTransitionName(content, name);
        }
    }

    /** Runs the native reverse container transform back to the originating thumbnail. */
    public static void finishWithReturnTransition(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        ActivityCompat.finishAfterTransition(activity);
    }

}
