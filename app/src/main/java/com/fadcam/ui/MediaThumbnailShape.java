package com.fadcam.ui;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.shape.ShapeAppearanceModel;

/**
 * Gives grid thumbnails the same rounded outline as the material card they sit in.
 * {@code ShapeableImageView} exposes that shape to Material's container-transform
 * shared-element callback, so a returning viewer morphs into the already-clipped
 * rounded thumbnail instead of landing square and being clipped a frame later.
 */
public final class MediaThumbnailShape {

    private MediaThumbnailShape() {
    }

    public static void apply(@Nullable ShapeableImageView view,
                             @NonNull Context context,
                             boolean bottomRounded) {
        if (view == null) return;
        float radius = context.getResources().getDimension(R.dimen.records_corner);
        ShapeAppearanceModel model = ShapeAppearanceModel.builder()
                .setTopLeftCornerSize(radius)
                .setTopRightCornerSize(radius)
                .setBottomLeftCornerSize(bottomRounded ? radius : 0f)
                .setBottomRightCornerSize(bottomRounded ? radius : 0f)
                .build();
        view.setShapeAppearanceModel(model);
    }
}
