package com.fadcam.ui;

import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Toast;
import android.graphics.Color;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.security.TabLock;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

public class ImageViewerActivity extends AppCompatActivity {

    private static final int OVERLAY_ANIM_DURATION = 200;

    public static final String EXTRA_SOURCE_VIDEO_URI = "com.fadcam.extra.SOURCE_VIDEO_URI";
    public static final String EXTRA_OPEN_AT_MS = "com.fadcam.extra.OPEN_AT_MS";
    public static final String EXTRA_EVENT_TYPE = "com.fadcam.extra.EVENT_TYPE";
    public static final String EXTRA_CLASS_NAME = "com.fadcam.extra.CLASS_NAME";
    public static final String EXTRA_CONFIDENCE = "com.fadcam.extra.CONFIDENCE";
    public static final String EXTRA_CAPTURED_AT = "com.fadcam.extra.CAPTURED_AT";
    public static final String EXTRA_SOURCE_LABEL = "com.fadcam.extra.SOURCE_LABEL";

    @Nullable private String itemCategory;
    @Nullable private String itemDisplayName;

    @Nullable
    private View topDock;
    @Nullable
    private View bottomDock;
    private boolean overlayVisible = true;

    @Nullable
    private Uri sourceVideoUri;
    private long openAtMs = 0L;
    @Nullable
    private String eventType;
    @Nullable
    private String className;
    private float confidence = 0f;
    private long capturedAt = 0L;
    @Nullable
    private String sourceLabel;

    /** De-duplicates the Tab Lock prompt while the image is resumed. */
    private boolean tabLockPromptShowing;
    private boolean transitionPostponed;
    private boolean transitionStarted;
    @Nullable private ZoomableImageView imageView;
    @Nullable private ViewerSwipeBack viewerSwipeBack;
    @Nullable private ViewerInteractiveBack viewerInteractiveBack;
    private boolean viewerClosing;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (viewerSwipeBack != null && viewerSwipeBack.handle(ev)) {
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        com.fadcam.ui.utils.ImmersiveMode.applyViewer(this);
        // Photos and extracted frames belong to the Records area. If the viewer
        // survived in the task while the app session re-locked, hide it until the
        // credential is verified. Cancelling closes the viewer.
        if (tabLockPromptShowing) return;
        if (!TabLock.isLocked(this, TabLock.TAB_RECORDS)) return;
        tabLockPromptShowing = true;
        TabLock.unlockDialog(this,
                () -> {
                    tabLockPromptShowing = false;
                    TabLock.markUnlocked(this, TabLock.TAB_RECORDS);
                },
                () -> {
                    tabLockPromptShowing = false;
                    finishViewerWithReturnTransition();
                })
                .show();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        com.fadcam.theme.FadCamThemeRegistry.apply(this);
        getTheme().applyStyle(R.style.ThemeOverlay_FadCam_ViewerTranslucent, true);
        super.onCreate(savedInstanceState);
        try {
            Window window = getWindow();
            window.setFormat(PixelFormat.TRANSLUCENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        } catch (Throwable ignored) {
        }
        com.fadcam.ui.utils.ImmersiveDialogs.install(this);
        enableEdgeToEdge();
        setContentView(R.layout.activity_image_viewer);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishViewerWithReturnTransition();
            }
        });

        ImageView back = findViewById(R.id.imageViewerBack);
        ImageView more = findViewById(R.id.imageViewerMore);
        ImageView actions = findViewById(R.id.imageViewerActions);
        imageView = findViewById(R.id.imageViewerImage);
        TextView metaView = findViewById(R.id.imageViewerMeta);
        topDock = findViewById(R.id.imageViewerTopDock);
        bottomDock = findViewById(R.id.imageViewerBottomDock);
        applySystemInsets();
        if (back != null) {
            back.setOnClickListener(v -> finishViewerWithReturnTransition());
        }
        View viewerRoot = findViewById(R.id.viewer_root);
        viewerInteractiveBack = viewerRoot != null
                ? new ViewerInteractiveBack(this, viewerRoot) : null;
        if (viewerInteractiveBack != null) {
            viewerInteractiveBack.setMediaContent(imageView);
            viewerInteractiveBack.prepareEnter();
        }
        if (imageView != null) {
            imageView.setOnSingleTapListener(this::toggleOverlay);
        }
        viewerSwipeBack = new ViewerSwipeBack(this, new ViewerSwipeBack.Host() {
            @Override
            public boolean canSwipeBack() {
                return !isFinishing() && !isDestroyed() && !viewerClosing
                        && viewerInteractiveBack != null
                        && viewerInteractiveBack.hasTarget()
                        && !viewerInteractiveBack.isBusy()
                        && (imageView == null || !imageView.isZoomed());
            }

            @Override
            public void onSwipeStart() {
                if (viewerInteractiveBack != null) viewerInteractiveBack.beginSwipe();
            }

            @Override
            public void onSwipeProgress(float progress) {
                if (viewerInteractiveBack != null) {
                    viewerInteractiveBack.updateProgress(progress);
                }
            }

            @Override
            public void onSwipeCancel() {
                if (viewerInteractiveBack != null) viewerInteractiveBack.cancelSwipe();
            }

            @Override
            public void onSwipeBack() {
                finishViewerAfterInteractiveSwipe();
            }
        });

        Uri uri = getIntent() != null ? getIntent().getData() : null;
        if (uri == null) {
            Toast.makeText(this, R.string.photo_capture_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        sourceVideoUri = parseUri(getIntent().getStringExtra(EXTRA_SOURCE_VIDEO_URI));
        openAtMs = Math.max(0L, getIntent().getLongExtra(EXTRA_OPEN_AT_MS, 0L));
        eventType = getIntent().getStringExtra(EXTRA_EVENT_TYPE);
        className = getIntent().getStringExtra(EXTRA_CLASS_NAME);
        confidence = getIntent().getFloatExtra(EXTRA_CONFIDENCE, 0f);
        capturedAt = getIntent().getLongExtra(EXTRA_CAPTURED_AT, 0L);
        sourceLabel = getIntent().getStringExtra(EXTRA_SOURCE_LABEL);
        itemCategory = getIntent().getStringExtra("item_category");
        itemDisplayName = getIntent().getStringExtra("item_display_name");

        if (metaView != null) {
            metaView.setText(buildInlineMeta());
        }
        if (more != null) {
            more.setOnClickListener(v -> showInfoSheet(uri));
        }
        if (actions != null) {
            actions.setOnClickListener(v -> showContentActions(v, uri));
        }

        postponeEnterForSharedMedia();
        Glide.with(this)
                .load(uri)
                .error(R.drawable.ic_video_placeholder)
                .listener(new RequestListener<android.graphics.drawable.Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<android.graphics.drawable.Drawable> target, boolean isFirstResource) {
                        Toast.makeText(ImageViewerActivity.this, R.string.photo_capture_failed, Toast.LENGTH_SHORT).show();
                        scheduleStartPostponedTransition();
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(android.graphics.drawable.Drawable resource, Object model, Target<android.graphics.drawable.Drawable> target, com.bumptech.glide.load.DataSource dataSource, boolean isFirstResource) {
                        // Let Glide apply the decoded drawable first so the first transition
                        // frame already has the photo instead of an empty canvas.
                        scheduleStartPostponedTransition();
                        return false;
                    }
                })
                .into(imageView);
    }

    /** Delays the enter transform until the photo is decoded so it never lands on a blank canvas. */
    private void postponeEnterForSharedMedia() {
        try {
            transitionPostponed = true;
            View decor = getWindow() != null ? getWindow().getDecorView() : null;
            if (decor != null) {
                decor.postDelayed(this::startPostponedTransitionNow, 1000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void scheduleStartPostponedTransition() {
        android.view.View decor = getWindow() != null ? getWindow().getDecorView() : null;
        if (decor != null) {
            decor.post(this::startPostponedTransitionNow);
        } else {
            startPostponedTransitionNow();
        }
    }

    private void startPostponedTransitionNow() {
        if (!transitionPostponed || transitionStarted || viewerClosing) return;
        transitionStarted = true;
        if (viewerInteractiveBack != null) {
            viewerInteractiveBack.playEnter();
        } else {
            View root = findViewById(R.id.viewer_root);
            if (root != null) root.setAlpha(1f);
        }
    }

    private void finishViewerWithReturnTransition() {
        if (viewerClosing) return;
        if (viewerInteractiveBack != null && viewerInteractiveBack.hasTarget()) {
            viewerClosing = true;
            if (viewerInteractiveBack.isExitSettlingOrCompleted()) return;
            viewerInteractiveBack.completeAndFinish(this::finishViewerPlain);
            return;
        }
        viewerClosing = true;
        finishViewerPlain();
    }

    private void finishViewerAfterInteractiveSwipe() {
        if (viewerClosing) return;
        viewerClosing = true;
        if (viewerInteractiveBack == null) {
            finishViewerPlain();
            return;
        }
        viewerInteractiveBack.commitSwipe(this::finishViewerPlain);
    }

    private void finishViewerPlain() {
        if (isFinishing() || isDestroyed()) return;
        finish();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0);
            }
            overridePendingTransition(0, 0);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        if (viewerInteractiveBack != null) viewerInteractiveBack.detach();
        super.onDestroy();
    }

    /**
     * Toggles the visibility of the top and bottom overlay docks with a fade animation.
     * Called on single-tap of the image.
     */
    private void toggleOverlay() {
        overlayVisible = !overlayVisible;
        if (overlayVisible) {
            showDock(topDock);
            showDock(bottomDock);
        } else {
            hideDock(topDock);
            hideDock(bottomDock);
        }
    }

    private void showDock(@Nullable View dock) {
        if (dock == null) return;
        dock.setVisibility(View.VISIBLE);
        dock.setAlpha(0f);
        dock.animate()
                .alpha(1f)
                .setDuration(OVERLAY_ANIM_DURATION)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(null)
                .start();
    }

    private void hideDock(@Nullable View dock) {
        if (dock == null) return;
        dock.animate()
                .alpha(0f)
                .setDuration(OVERLAY_ANIM_DURATION)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> dock.setVisibility(View.GONE))
                .start();
    }

    private void enableEdgeToEdge() {
        Window window = getWindow();
        if (window == null) return;
        WindowCompat.setDecorFitsSystemWindows(window, false);
        com.fadcam.util.SystemBarUtil.setStatusBarColor(window, Color.TRANSPARENT);
        com.fadcam.util.SystemBarUtil.setNavigationBarColor(window, Color.TRANSPARENT);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(false);
        }
    }

    private void applySystemInsets() {
        final View root = findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        final View top = topDock;
        final View bottom = bottomDock;
        final int topBaseTopMargin = getTopMargin(top);
        final int topBaseStartMargin = getStartMargin(top);
        final int topBaseEndMargin = getEndMargin(top);
        final int bottomBaseBottomMargin = getBottomMargin(bottom);
        final int bottomBaseStartMargin = getStartMargin(bottom);
        final int bottomBaseEndMargin = getEndMargin(bottom);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (top != null && top.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams) {
                android.widget.FrameLayout.LayoutParams lp =
                        (android.widget.FrameLayout.LayoutParams) top.getLayoutParams();
                lp.topMargin = topBaseTopMargin + systemBars.top;
                lp.leftMargin = topBaseStartMargin + systemBars.left;
                lp.rightMargin = topBaseEndMargin + systemBars.right;
                top.setLayoutParams(lp);
            }
            if (bottom != null && bottom.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams) {
                android.widget.FrameLayout.LayoutParams lp =
                        (android.widget.FrameLayout.LayoutParams) bottom.getLayoutParams();
                lp.bottomMargin = bottomBaseBottomMargin + systemBars.bottom;
                lp.leftMargin = bottomBaseStartMargin + systemBars.left;
                lp.rightMargin = bottomBaseEndMargin + systemBars.right;
                bottom.setLayoutParams(lp);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private int getTopMargin(@Nullable View view) {
        if (view == null) return 0;
        if (view.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            return ((android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams()).topMargin;
        }
        return 0;
    }

    private int getBottomMargin(@Nullable View view) {
        if (view == null) return 0;
        if (view.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            return ((android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams()).bottomMargin;
        }
        return 0;
    }

    private int getStartMargin(@Nullable View view) {
        if (view == null) return 0;
        if (view.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            return ((android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams()).leftMargin;
        }
        return 0;
    }

    private int getEndMargin(@Nullable View view) {
        if (view == null) return 0;
        if (view.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            return ((android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams()).rightMargin;
        }
        return 0;
    }

    @Nullable
    private Uri parseUri(@Nullable String value) {
        if (TextUtils.isEmpty(value)) {
            return null;
        }
        try {
            return Uri.parse(value);
        } catch (Throwable t) {
            return null;
        }
    }

    @NonNull
    private String buildInlineMeta() {
        String classLabel = !TextUtils.isEmpty(className)
                ? className
                : (!TextUtils.isEmpty(eventType) ? eventType : "Evidence");
        String when = capturedAt > 0L
                ? DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
                .format(new Date(capturedAt))
                : getString(R.string.forensics_unknown_time);
        return String.format(
                Locale.US,
                "%s • conf %.2f • %s",
                classLabel.toUpperCase(Locale.US),
                confidence,
                when
        );
    }

    /**
     * Opens the same file menu used by the Records tab while the photo is on screen.
     * Info keeps the forensic evidence sheet that this viewer already uses.
     */
    private void showContentActions(@NonNull View anchor, @NonNull Uri uri) {
        VideoItem.Category category = VideoItem.Category.UNKNOWN;
        if (itemCategory != null) {
            try {
                category = VideoItem.Category.valueOf(itemCategory);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String name = itemDisplayName != null ? itemDisplayName : uri.getLastPathSegment();
        VideoItem item = new VideoItem(
                uri,
                name != null ? name : "",
                0L,
                System.currentTimeMillis(),
                category,
                VideoItem.MediaType.IMAGE);
        RecordsAdapter.showVideoActionsSheet(this, item, (actionId, actionItem) ->
                RecordsAdapter.handleViewerFileAction(
                        this,
                        actionItem,
                        actionId,
                        () -> finishViewerWithReturnTransition(),
                        () -> showInfoSheet(uri)));
    }

    private void showInfoSheet(@NonNull Uri snapshotUri) {
        if ("MINIAPPS".equals(itemCategory)) {
            String name = itemDisplayName != null ? itemDisplayName
                    : snapshotUri.getLastPathSegment();
            ScanInfoBottomSheet.newInstance(snapshotUri.toString(), name)
                    .show(getSupportFragmentManager(), "scan_info");
            return;
        }
        // Forensics evidence sheet is Full-only (src/full)
        com.fadcam.FeatureRegistry.features().showForensicsEvidenceSheet(
                this, className, eventType, confidence, capturedAt, openAtMs,
                sourceLabel, sourceVideoUri != null ? sourceVideoUri.toString() : null,
                snapshotUri.toString());
    }

}
