package com.fadcam.ui.utils;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.drawable.HeaderContentMaskDrawable;

/**
 * Installs the reference-style rounded content top below a header.
 *
 * <p>The mask is added to the root's {@link android.view.ViewGroupOverlay} so it does
 * not participate in layout and always paints above the content. The header itself
 * stays a solid rectangle; the mask supplies the inverted corner wedges.</p>
 */
public final class HeaderContentMask {

    private HeaderContentMask() {
    }

    public static void install(@NonNull View root, @NonNull View header) {
        install(root, header, 0);
    }

    public static void install(@NonNull View root, @NonNull View header, int fixedColor) {
        if (!(root instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) root;

        Object tagged = root.getTag(R.id.header_content_mask);
        View overlay;
        if (tagged instanceof View) {
            overlay = (View) tagged;
            if (overlay.getBackground() instanceof HeaderContentMaskDrawable) {
                ((HeaderContentMaskDrawable) overlay.getBackground())
                        .setColorFor(root.getContext(), fixedColor);
            }
        } else {
            overlay = new View(root.getContext());
            overlay.setBackground(new HeaderContentMaskDrawable(root.getContext(), fixedColor));
            overlay.setClickable(false);
            overlay.setFocusable(false);
            overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            group.getOverlay().add(overlay);
            root.setTag(R.id.header_content_mask, overlay);

            final View mask = overlay;
            View.OnLayoutChangeListener listener =
                    (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                            position(root, header, mask);
            header.addOnLayoutChangeListener(listener);
            root.addOnLayoutChangeListener(listener);
        }
        position(root, header, overlay);
    }

    private static void position(@NonNull View root, @NonNull View header, @NonNull View overlay) {
        if (root.getWidth() <= 0 || header.getHeight() <= 0) return;

        int[] rootLocation = new int[2];
        int[] headerLocation = new int[2];
        root.getLocationInWindow(rootLocation);
        header.getLocationInWindow(headerLocation);
        int headerBottom = headerLocation[1] - rootLocation[1] + header.getHeight();
        int maskHeight = Math.round(24f * root.getResources().getDisplayMetrics().density);
        overlay.layout(0, headerBottom, root.getWidth(), headerBottom + maskHeight);
    }
}
