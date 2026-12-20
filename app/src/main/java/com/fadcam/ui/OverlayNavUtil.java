package com.fadcam.ui;

import android.view.View;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.widget.ViewPager2;
import com.fadcam.R;

/**
 * OverlayNavUtil
 * Centralizes logic for showing & dismissing overlay fragments (settings style) reusing
 * the proven TrashFragment fade-out pattern. This avoids duplicated animation and state bugs.
 */
public final class OverlayNavUtil {
    private OverlayNavUtil() {}

    public static void show(FragmentActivity activity, Fragment fragment, String tag){
        if(activity==null) return;
        View container = activity.findViewById(R.id.overlay_fragment_container);
        if(container==null) return;
        androidx.fragment.app.FragmentManager fm = activity.getSupportFragmentManager();
        boolean nested = container.getVisibility() == View.VISIBLE
                && fm.getBackStackEntryCount() > 0;
        if (activity instanceof com.fadcam.MainActivity) {
            com.fadcam.MainActivity main = (com.fadcam.MainActivity) activity;
            if (nested) {
                // Capture the outgoing overlay page asynchronously so swipe-back can show
                // the real parent screen underneath while the child follows the finger.
                if (main.prepareNestedOverlayShow(
                        () -> performShow(activity, fragment, tag, true))) {
                    return;
                }
            } else {
                main.clearOverlaySnapshotsForRootShow();
            }
        }
        performShow(activity, fragment, tag, nested);
    }

    private static void performShow(FragmentActivity activity, Fragment fragment, String tag,
                                    boolean nested) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        View container = activity.findViewById(R.id.overlay_fragment_container);
        if (container == null) return;
        container.setVisibility(View.VISIBLE);
        if (nested) {
            // Keep the parent page visible while the child inflates; fading the whole
            // container to transparent here flashes the underlying tab on slow screens.
            container.setAlpha(1f);
        } else {
            container.setAlpha(0f);
        }
        // Fragment container doesn't use swipe gestures, no need to disable input
        activity.getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.overlay_fragment_container, fragment, tag)
                .addToBackStack(tag)
                .commitAllowingStateLoss();
        if (!nested) {
            container.animate().alpha(1f).setDuration(160).start();
        }
    }

    /** Dismiss overlay with fade and restore state. */
    public static void dismiss(FragmentActivity activity){
        if(activity==null) return;
        View container = activity.findViewById(R.id.overlay_fragment_container);
        if(container==null || container.getVisibility()!=View.VISIBLE){
            return;
        }
        androidx.fragment.app.FragmentManager fm = activity.getSupportFragmentManager();
        final int beforeBackStackCount = fm.getBackStackEntryCount();
        if (beforeBackStackCount > 1) {
            // Nested screen: pop straight back to the parent overlay. Fading the whole
            // container to transparent here would expose the underlying tab (e.g. Settings)
            // for a frame before the parent overlay is restored.
            container.animate().cancel();
            container.setAlpha(1f);
            fm.popBackStack();
            container.setVisibility(View.VISIBLE);
            return;
        }
        // Capture the current top fragment; only pop/hide if it is still the same when the
        // animation finishes to avoid dismissing a newly opened overlay.
        final androidx.fragment.app.Fragment beforeTop = fm.findFragmentById(R.id.overlay_fragment_container);
        // Fragment container doesn't use swipe gestures, no need to re-enable input
        container.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            androidx.fragment.app.Fragment currentTop = activity.getSupportFragmentManager()
                    .findFragmentById(R.id.overlay_fragment_container);
            boolean sameInstance = currentTop == beforeTop; // instance equality
            if(sameInstance){
                boolean hadParent = beforeBackStackCount > 1;
                container.setAlpha(1f);
                if(activity.getSupportFragmentManager().getBackStackEntryCount()>0){
                    activity.getSupportFragmentManager().popBackStack();
                }
                container.setVisibility(hadParent ? View.VISIBLE : View.GONE);
            } else {
                // A new overlay was shown during animation; keep container visible and do not pop.
                container.setAlpha(1f);
            }
        }).start();
    }

    /** Light haptic for an in-header back button. */
    public static void backFeedback(View source) {
        if (source != null) {
            source.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    /** Dismiss the overlay after a back-button haptic. */
    public static void dismissWithBackFeedback(FragmentActivity activity, View source) {
        backFeedback(source);
        dismiss(activity);
    }

    /** Navigate one level back inside overlay stack; dismiss only if no parent overlay exists. */
    public static void popLevel(FragmentActivity activity) {
        if (activity == null) return;
        androidx.fragment.app.FragmentManager fm = activity.getSupportFragmentManager();
        if (fm.getBackStackEntryCount() > 1) {
            fm.popBackStack();
        } else {
            dismiss(activity);
        }
    }

    /**
     * Completes an edge swipe-back: the swipe animation already slid the page off-screen and
     * showed the previous screen underneath, so pop one overlay level immediately without
     * starting the fade transition again.
     */
    public static void completeSwipeBack(FragmentActivity activity) {
        if (activity == null) return;
        View container = activity.findViewById(R.id.overlay_fragment_container);
        if (container == null) return;
        androidx.fragment.app.FragmentManager fm = activity.getSupportFragmentManager();
        int count = fm.getBackStackEntryCount();
        if (count > 0) {
            fm.popBackStackImmediate();
        }
        int remaining = fm.getBackStackEntryCount();
        container.setAlpha(1f);
        container.setVisibility(count > 1 && remaining > 0 ? View.VISIBLE : View.GONE);
    }
}
