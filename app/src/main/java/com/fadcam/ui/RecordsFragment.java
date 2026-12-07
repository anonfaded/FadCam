package com.fadcam.ui;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.UriPermission;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.DocumentsContract;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.RadioButton;
import android.widget.Toast;
import android.widget.CheckBox;
// Import ImageView
import android.widget.TextView; // Import TextView
import android.view.animation.DecelerateInterpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog; // Import AlertDialog
import android.widget.ProgressBar;
// Import Toolbar

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager; // Import your manager
import com.fadcam.Utils;
import com.fadcam.utils.RecordingStoragePaths;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;
import com.fadcam.service.RecordsDeletionRequestItem;
import com.fadcam.service.RecordsDeletionService;
import com.fadcam.service.RecordsDeletionSessionSnapshot;
import com.fadcam.service.RecordsDeletionSessionStore;
import com.fadcam.service.BatchOperationSessionSnapshot;
import com.fadcam.service.BatchOperationSessionStore;
import com.fadcam.service.BatchOperationConstants;
// Import the new VideoItem class
// Ensure adapter import is correct
import com.fadcam.utils.TrashManager; // <<< ADD IMPORT FOR TrashManager
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import android.graphics.Rect;

import android.content.BroadcastReceiver; // ** ADD **
// ** ADD **
// ** ADD **
import android.content.IntentFilter; // ** ADD **
// Use this for app-internal
import androidx.core.content.ContextCompat; // ** ADD **
// Use ContextCompat for receiver reg

import java.util.Set; // Need Set import
import java.util.HashSet; // Need HashSet import
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout; // ADD THIS IMPORT

import androidx.appcompat.widget.SearchView;
import com.bumptech.glide.Glide;
import java.util.concurrent.TimeUnit;

// Import additional classes for optimization
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.RequestOptions;
import com.fadcam.utils.DebouncedRunnable;
import com.fadcam.utils.RealtimeMediaInvalidationCoordinator;
import android.util.SparseArray;
import android.content.res.ColorStateList;
import android.graphics.Color;

public class RecordsFragment extends BaseFragment implements
        RecordsAdapter.OnVideoClickListener,
        RecordsAdapter.OnVideoLongClickListener,
        RecordActionListener {

    /**
     * Static flag set by other components (e.g. Faditor export) to signal
     * that the records list should refresh on next resume.
     */
    private static volatile boolean sPendingRefresh = false;

    /**
     * Request a refresh of the records list on next resume.
     * Safe to call from any thread.
     */
    public static void requestRefresh() {
        sPendingRefresh = true;
    }

    private BroadcastReceiver recordingCompleteReceiver; // ** ADD field for the receiver **
    private boolean isReceiverRegistered = false; // Track registration status
    // ** NEW: Fields for storage change receiver **
    private BroadcastReceiver storageLocationChangedReceiver;
    private boolean isStorageReceiverRegistered = false;
    // ** NEW: Set to track URIs currently being processed **
    private Set<Uri> currentlyProcessingUris = new HashSet<>();
    private static final String TAG = "RecordsFragment";

    // Video index is now backed by Room DB via VideoIndexRepository
    // (Replaced com.fadcam.utils.VideoSessionCache with persistent SQLite index)


    /**
     * Shows skeleton loading placeholders immediately for professional UX
     */
    private void showSkeletonLoading(int estimatedCount) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                if (!isAdded())
                    return;

                FLog.d(TAG, "Showing skeleton loading with " + estimatedCount + " items");

                // Create skeleton items
                List<VideoItem> skeletonItems = new ArrayList<>();
                for (int i = 0; i < estimatedCount; i++) {
                    skeletonItems.add(VideoItem.createSkeleton());
                }

                // -----------

                // Show skeleton items immediately without triggering updateRecords
                if (recordsAdapter != null) {
                    recordsAdapter.setSkeletonMode(true);
                    allLoadedItems.clear();
                    allLoadedItems.addAll(skeletonItems);
                    videoItems.clear();
                    videoItems.addAll(skeletonItems);

                    // Directly set skeleton data without calling updateRecords to preserve skeleton
                    // mode
                    recordsAdapter.setSkeletonData(skeletonItems);
                }


                // CRITICAL: Show RecyclerView immediately to prevent empty flash
                if (recyclerView != null) {
                    recyclerView.setVisibility(View.VISIBLE);
                }
                if (emptyStateContainer != null) {
                    emptyStateContainer.setVisibility(View.GONE);
                }
                if (loadingIndicator != null) {
                    loadingIndicator.setVisibility(View.GONE);
                }
            });
        }
    }

    /**
     * Replaces skeleton items with actual video data in one smooth transition
     */
    private void replaceSkeletonsWithData(List<VideoItem> actualItems) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                if (!isAdded())
                    return;

                FLog.d(TAG, "Replacing " + allLoadedItems.size() + " skeletons with " + actualItems.size()
                        + " actual videos");

                // ordering -----------

                // Disable skeleton mode
                if (recordsAdapter != null) {
                    recordsAdapter.setSkeletonMode(false);
                }

                // Replace source data, then apply active filter to visible list.
                allLoadedItems.clear();
                allLoadedItems.addAll(normalizeVideoCategories(actualItems));
                applyActiveFilterToUi();
                FLog.d(TAG, "Applied active filter to " + actualItems.size() + " loaded videos");

                // Update UI visibility
                isLoading = false;
                updateUiVisibility();
                isInitialLoad = false;
                drainPendingRealtimeRefresh();

                // Hide progress indicator
                if (progressHandler != null && showProgressRunnable != null) {
                    progressHandler.removeCallbacks(showProgressRunnable);
                }
                if (loadingProgress != null) {
                    loadingProgress.setVisibility(View.GONE);
                }

                // Ensure refresh indicator is stopped
                if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                    swipeRefreshLayout.setRefreshing(false);
                    FLog.d(TAG, "Refresh indicator stopped in replaceSkeletonsWithData");
                }

                FLog.d(TAG, "Skeleton replacement complete - proper positioning and ordering achieved");


            });
        }
    }

    /**
     * Hides skeleton loading and shows error or empty state
     */
    private void hideSkeletonLoading() {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                if (!isAdded())
                    return;

                // -----------

                if (recordsAdapter != null) {
                    recordsAdapter.setSkeletonMode(false);
                }

                allLoadedItems.clear();
                videoItems.clear();
                if (recordsAdapter != null) {
                    recordsAdapter.notifyDataSetChanged();
                }

                updateUiVisibility();
                isLoading = false;
                drainPendingRealtimeRefresh();

                // Hide progress indicator on error
                if (progressHandler != null && showProgressRunnable != null) {
                    progressHandler.removeCallbacks(showProgressRunnable);
                }
                if (loadingProgress != null) {
                    loadingProgress.setVisibility(View.GONE);
                }

                // Ensure refresh indicator is stopped on error/empty state
                if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                    swipeRefreshLayout.setRefreshing(false);
                    FLog.d(TAG, "Refresh indicator stopped in hideSkeletonLoading");
                }

            });
        }
    }

    /**
     * Gets primary video files without progressive callbacks for silent background
     * loading
     */
    private List<VideoItem> getPrimaryVideoFiles() {
        String safUriString = sharedPreferencesManager.getCustomStorageUri();

        if (safUriString != null) {
            try {
                Uri treeUri = Uri.parse(safUriString);
                if (hasSafPermission(treeUri)) {
                    // Use progressive method but without callbacks for silent loading
                    return getSafRecordsListProgressive(treeUri, null);
                } else {
                    FLog.w(TAG, "No persistent permission for SAF URI: " + safUriString);
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error processing SAF URI", e);
            }
        }

        // Fallback to internal storage
        return getInternalRecordsList();
    }


    private AlertDialog progressDialog; // Field to hold the dialog for Save to Gallery
    private AlertDialog moveTrashProgressDialog; // Changed from ProgressDialog to AlertDialog
    private RecyclerView recyclerView;
    private SwipeRefreshLayout swipeRefreshLayout; // ADD THIS FIELD
    private LinearLayout emptyStateContainer; // Add field for the empty state layout
    private RecordsAdapter recordsAdapter;
    private GalleryFastScroller fastScroller;
    private int currentGridSpan = 2;
    private ExtendedFloatingActionButton fabDeleteSelected;
    private FloatingActionButton fabScrollNavigation; // Navigation FAB for scroll to top/bottom
    private boolean isScrollingDown = true; // Track scroll direction for FAB icon
    private ObjectAnimator currentRotationAnimator; // Smooth rotation animation for FAB icon

    // Use VideoItem and store Uris for selection
    private List<VideoItem> videoItems = new ArrayList<>();
    private List<Uri> selectedVideosUris = new ArrayList<>();

    private ExecutorService executorService = Executors.newSingleThreadExecutor();
    /** Separate executor for background delta scans — never blocks the main executor. */
    private volatile ExecutorService deltaExecutor = Executors.newSingleThreadExecutor();
    private SortOption currentSortOption = SortOption.LATEST_FIRST;

    /** Loads the persisted sort option (falls back to LATEST_FIRST). */
    private SortOption loadPersistedSortOption() {
        try {
            if (sharedPreferencesManager != null) {
                String saved = sharedPreferencesManager.getRecordsSortOption();
                if (saved != null) {
                    for (SortOption o : SortOption.values()) {
                        if (o.name().equals(saved)) return o;
                    }
                }
            }
        } catch (Exception ignored) {}
        return SortOption.LATEST_FIRST;
    }

    /** Loads the persisted grid span (falls back to 2). */
    private int loadPersistedGridSpan() {
        try {
            if (sharedPreferencesManager != null) {
                int span = sharedPreferencesManager.getRecordsGridSpan();
                if (span >= 1 && span <= 5) return span;
            }
        } catch (Exception ignored) {}
        return 2;
    }
    private SharedPreferencesManager sharedPreferencesManager;
    private SpacesItemDecoration itemDecoration; // Keep a reference
    private ProgressBar loadingIndicator; // *** ADD field for ProgressBar ***
    private ProgressBar loadingProgress; // Thin progress bar for data loading feedback
    private Handler progressHandler; // Handler for delayed progress show
    private Runnable showProgressRunnable; // Runnable to show progress after delay
    private Runnable deferredRecordsWarmupRunnable;
    private Runnable deferredRecordsDeltaScanRunnable;
    /** Coalesces delta scans — each one walks every file on disk. */
    private final java.util.concurrent.atomic.AtomicBoolean deltaScanInFlight =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicBoolean deltaScanPending =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final long RECORDS_INITIAL_METADATA_DELAY_MS = 350L;
    private static final long RECORDS_INITIAL_DELTA_SCAN_DELAY_MS = 1200L;
    /** Rows painted before the full index read completes. */
    private static final int RECORDS_FIRST_PAGE_SIZE = 120;
    private TextView titleText;
    private TextView statsPhotosText;
    private TextView statsVideosText;
    private TextView statsSizeText;
    private ImageView menuButton;
    private ImageView closeButton;
    private View selectAllContainer;
    private android.widget.ImageView selectAllCheck;
    private CharSequence originalToolbarTitle;
    private com.fadcam.ui.utils.AnimatedChip chipFilterAll;
    private com.fadcam.ui.utils.AnimatedChip chipFilterMiniApps;
    private ChipGroup chipGroupMiniAppsFilter;
    private com.fadcam.ui.utils.AnimatedChip chipMiniAppsAll;
    private com.fadcam.ui.utils.AnimatedChip chipMiniAppsQR;
    private com.fadcam.ui.utils.AnimatedChip chipFilterCamera;
    private com.fadcam.ui.utils.AnimatedChip chipFilterScreen;
    private com.fadcam.ui.utils.AnimatedChip chipFilterFaditor;
    private com.fadcam.ui.utils.AnimatedChip chipFilterStream;
    private com.fadcam.ui.utils.AnimatedChip chipFilterShot;
    private ChipGroup chipGroupRecordsFilter;
    private View cameraFilterRow;
    private ChipGroup chipGroupCameraFilter;
    private com.fadcam.ui.utils.AnimatedChip chipCameraAll;
    private com.fadcam.ui.utils.AnimatedChip chipCameraBack;
    private com.fadcam.ui.utils.AnimatedChip chipCameraFront;
    private com.fadcam.ui.utils.AnimatedChip chipCameraDual;
    private View faditorFilterRow;
    private ChipGroup chipGroupFaditorFilter;
    private com.fadcam.ui.utils.AnimatedChip chipFaditorAll;
    private com.fadcam.ui.utils.AnimatedChip chipFaditorConverted;
    private com.fadcam.ui.utils.AnimatedChip chipFaditorMerge;
    private View shotFilterRow;
    private View miniappsFilterRow;
    private ChipGroup chipGroupShotFilter;
    private com.fadcam.ui.utils.AnimatedChip chipShotAll;
    private com.fadcam.ui.utils.AnimatedChip chipShotBack;
    private com.fadcam.ui.utils.AnimatedChip chipShotSelfie;
    private com.fadcam.ui.utils.AnimatedChip chipShotFadrec;
    private TextView filterHelperText;
    private TextView filterChecklistButton;
    private View selectionActionsRow;
    private TextView btnActionSelectAll;
    private TextView btnActionBatchSave;
    private TextView btnActionBatchFaditor;
    private TextView btnActionBatchDelete;
    private VideoItem.Category activeFilter = VideoItem.Category.ALL;
    private VideoItem.CameraSubtype activeCameraSubtype = VideoItem.CameraSubtype.ALL;
    private VideoItem.FaditorSubtype activeFaditorSubtype = VideoItem.FaditorSubtype.ALL;
    private VideoItem.ShotSubtype activeShotSubtype = VideoItem.ShotSubtype.ALL;
    private String activeMiniAppsSubtype = null; // null=ALL, "QR"=QRScanner
    private ActivityResultLauncher<Uri> customExportTreePickerLauncher;
    private List<Uri> pendingCustomExportUris = new ArrayList<>();
    private BroadcastReceiver batchMediaCompletedReceiver;
    private boolean isBatchMediaReceiverRegistered = false;
    private BroadcastReceiver recordsDeletionUpdateReceiver;
    private boolean isRecordsDeletionReceiverRegistered = false;
    private BroadcastReceiver batchOperationUpdateReceiver;
    private BroadcastReceiver repairScanReceiver;
    private boolean isRepairScanReceiverRegistered;
    private boolean isBatchOperationReceiverRegistered = false;
    private RecordsDeletionSessionStore deletionSessionStore;
    private BatchOperationSessionStore batchOperationSessionStore;
    private RecordsDeletionSessionSnapshot deletionSnapshot;
    private BatchOperationSessionSnapshot batchOperationSnapshot;
    private View deletionDock;
    private ImageView deletionDockIcon;
    private com.fadcam.ui.utils.AnimatedTextView deletionDockTitle;
    private LinearProgressIndicator deletionDockProgress;
    private TextView deletionDockCurrentItem;
    private TextView deletionDockEta;
    private TextView deletionDockSummary;
    private com.fadcam.ui.utils.AnimatedTextView deletionDockOk;
    private boolean isDeletionDockVisible = false;
    private ValueAnimator deletionDockHeightAnimator;

    // --- Selection State ---
    private boolean isInSelectionMode = false;
    private List<Uri> selectedUris = new ArrayList<>(); // Manage the actual selected URIs here
    // *** IMPLEMENT THE NEW INTERFACE METHOD ***

    @Override
    public void onDeletionFinishedCheckEmptyState() {
        FLog.d(TAG, "Adapter signaled deletion finished. Checking empty state...");
        // This method is called AFTER the adapter has removed the item
        // and notified itself. Now, we update the Fragment's overall UI visibility.
        if (getView() != null) { // Ensure view is available
            getActivity().runOnUiThread(this::updateUiVisibility); // Use the existing helper
        } else {
            FLog.w(TAG, "onDeletionFinishedCheckEmptyState called but view is null.");
        }
    }

    // --- NEW: Implement onMoveToTrashRequested from RecordActionListener ---
    @Override
    public void onMoveToTrashRequested(VideoItem videoItem) {
        if (videoItem == null || videoItem.uri == null) {
            FLog.e(TAG, "onMoveToTrashRequested: Received null videoItem or URI.");
            if (getContext() != null) {
                Toast.makeText(getContext(), getString(R.string.delete_video_error_null_toast), Toast.LENGTH_SHORT)
                        .show();
            }
            onMoveToTrashFinished(false, "Error: Null item provided.");
            return;
        }

        FLog.i(TAG, "Delete requested for: " + videoItem.displayName);

        // Show confirm-only bottom sheet (no typing). Proceed on confirm.
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newConfirm(
                getString(R.string.delete_video_dialog_title),
                getString(R.string.video_menu_del),
                getString(R.string.delete_single_video_subtitle),
                R.drawable.ic_delete,
                getString(R.string.delete_video_dialog_message, videoItem.displayName)
        );
        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override public void onImportConfirmed(org.json.JSONObject json) { /* not used */ }
            @Override public void onResetConfirmed() {
                enqueueRecordsDeletion(Collections.singletonList(videoItem));
                if (isInSelectionMode && selectedUris.contains(videoItem.uri)) {
                    selectedUris.remove(videoItem.uri);
                    if (selectedUris.isEmpty()) {
                        exitSelectionMode();
                    } else {
                        updateUiForSelectionMode();
                    }
                }
            }
        });
        sheet.show(getParentFragmentManager(), "delete_single_confirm_sheet");
    }

    @Override
    public void onMoveToTrashStarted(String videoName) {
        syncDeletionUiFromStore(false);
    }

    @Override
    public void onMoveToTrashFinished(boolean success, String message) {
        syncDeletionUiFromStore(false);
    }

    private void applyDeletedItemsToUi(@NonNull List<Uri> deletedUris) {
        if (deletedUris.isEmpty()) {
            updateUiVisibility();
            return;
        }

        HashSet<String> deletedUriStrings = new HashSet<>(deletedUris.size());
        for (Uri uri : deletedUris) {
            if (uri != null) {
                deletedUriStrings.add(uri.toString());
            }
        }

        if (deletedUriStrings.isEmpty()) {
            updateUiVisibility();
            return;
        }

        // allLoadedItems is the single source of truth for the data set. videoItems is a
        // DERIVED view (allLoadedItems filtered by the active chip) and is written only by
        // applyActiveFilterToUi(). Removing from videoItems here as well made that method's
        // "is this the same list?" check compare the already-pruned list against itself, so
        // it concluded nothing had changed and skipped recordsAdapter.updateRecords(). The
        // deleted row then stayed on screen while the file and DB row were already gone.
        allLoadedItems.removeIf(item ->
                item == null || item.uri == null || deletedUriStrings.contains(item.uri.toString()));
        selectedUris.removeIf(uri -> uri != null && deletedUriStrings.contains(uri.toString()));

        totalItems = allLoadedItems.size();

        if (recordsAdapter != null) {
            recordsAdapter.evictCachesForUris(deletedUris);
        }

        com.fadcam.utils.VideoSessionCache.updateSessionCache(allLoadedItems);
        applyActiveFilterToUi();
        FLog.d(TAG, "applyDeletedItemsToUi: removed " + deletedUriStrings.size()
                + " items without forcing a full records reload");
    }

    /**
     * True only for operations that actually remove the file from its source location.
     *
     * <p>Copy-to-gallery and export-to-custom-tree leave the original in place, so their
     * completed URIs describe work that finished, not rows that should disappear.
     */
    private static boolean removesSourceFile(@Nullable String operationKindStr) {
        return RecordsDeletionSessionSnapshot.OperationKind.DELETE.name().equals(operationKindStr)
                || RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY.name().equals(operationKindStr);
    }

    /**
     * Apply completed items to the UI based on operation kind.
     *
     * <p>Must be used for every replay of a session's completed URIs. A copy reports the
     * same completed URIs as a move and a delete, so pruning the list without checking the
     * kind made a successful copy look like the file had been moved out of FadCam.
     */
    private void applyDeletedItemsToUi(@NonNull List<Uri> deletedUris, @Nullable String operationKindStr) {
        if (removesSourceFile(operationKindStr)) {
            applyDeletedItemsToUi(deletedUris);
        } else {
            // Copy and export keep the original; nothing leaves the list.
            updateUiVisibility();
        }
    }

    private void syncDeletionUiFromStore(boolean immediate) {
        if (deletionSessionStore == null) {
            return;
        }
        RecordsDeletionSessionSnapshot snapshot = deletionSessionStore.read();
        deletionSnapshot = snapshot;
        if (snapshot != null && !snapshot.completedUriStrings.isEmpty()) {
            // Replays a persisted session — on fragment attach, receiver registration and
            // trash callbacks. It must stay kind-aware like the live broadcast path,
            // otherwise every resume re-prunes rows a copy never removed.
            applyDeletedItemsToUi(parseUriList(snapshot.completedUriStrings),
                    snapshot.operationKind.name());
        }
        renderDeletionSnapshot(snapshot, immediate);
    }

    @NonNull
    private List<Uri> parseUriList(@Nullable List<String> uriStrings) {
        if (uriStrings == null || uriStrings.isEmpty()) {
            return Collections.emptyList();
        }
        List<Uri> uris = new ArrayList<>(uriStrings.size());
        for (String uriString : uriStrings) {
            if (uriString == null || uriString.trim().isEmpty()) {
                continue;
            }
            try {
                uris.add(Uri.parse(uriString));
            } catch (Exception ignored) {
            }
        }
        return uris;
    }

    private void renderDeletionSnapshot(
            @Nullable RecordsDeletionSessionSnapshot snapshot,
            boolean immediate
    ) {
        if (deletionDock == null || deletionDockTitle == null || deletionDockProgress == null
                || deletionDockCurrentItem == null || deletionDockEta == null
                || deletionDockSummary == null || deletionDockOk == null || deletionDockIcon == null) {
            return;
        }

        boolean showDock = snapshot != null && (!snapshot.completionAcknowledged)
                && (snapshot.isActive() || snapshot.isFinished());
        if (!showDock) {
            animateDeletionDock(false, immediate);
            return;
        }

        if (snapshot.isFinished()) {
            if (snapshot.state == RecordsDeletionSessionSnapshot.State.CANCELLED) {
                deletionDockTitle.animateSlot(getFinishedCancelledTitle(snapshot), 300);
                deletionDockIcon.setImageResource(R.drawable.ic_error);
                deletionDockCurrentItem.setText(getFinishedBodyPartial(snapshot));
            } else if (snapshot.state == RecordsDeletionSessionSnapshot.State.COMPLETED_SUCCESS) {
                deletionDockTitle.animateSlot(getFinishedSuccessTitle(snapshot), 300);
                deletionDockIcon.setImageResource(R.drawable.ic_check_circle);
                deletionDockCurrentItem.setText(getFinishedBodySuccess(snapshot));
            } else if (snapshot.state == RecordsDeletionSessionSnapshot.State.COMPLETED_PARTIAL) {
                deletionDockTitle.animateSlot(getFinishedPartialTitle(snapshot), 300);
                deletionDockIcon.setImageResource(R.drawable.ic_error);
                deletionDockCurrentItem.setText(getFinishedBodyPartial(snapshot));
            } else {
                deletionDockTitle.animateSlot(getFinishedFailedTitle(snapshot), 300);
                deletionDockIcon.setImageResource(R.drawable.ic_error);
                deletionDockCurrentItem.setText(getFinishedBodyFailed(snapshot));
            }
            deletionDockProgress.setProgress(100);
            deletionDockEta.setText(getString(R.string.records_delete_header_dismiss_hint));
            deletionDockSummary.setText(getString(
                    R.string.records_delete_header_summary,
                    snapshot.completedItemCount,
                    snapshot.totalItemCount,
                    snapshot.failedItemCount
            ));
            if (!snapshot.errorSummaries.isEmpty()) {
                String firstError = snapshot.errorSummaries.get(0);
                String issueText = snapshot.errorSummaries.size() > 1
                        ? firstError + " +" + (snapshot.errorSummaries.size() - 1)
                        : firstError;
                deletionDockCurrentItem.setText(getString(R.string.records_delete_header_issue_prefix, issueText));
            }
            showDeletionDockActionButton(true, false, immediate);
            animateDeletionDock(true, immediate);
            return;
        }

        // Use completedItemCount + 1 for progress display (shows items completed + current being processed)
        // This updates more reliably than currentItemIndex and gives accurate live progress
        int progressIndex = Math.min(snapshot.completedItemCount + 1, snapshot.totalItemCount);
        deletionDockTitle.animateSlot(getRunningTitle(snapshot, progressIndex), 300);
        deletionDockIcon.setImageResource(getRunningIcon(snapshot));
        deletionDockProgress.setProgress(snapshot.getProgressPercent());
        deletionDockCurrentItem.setText(snapshot.currentItemName == null || snapshot.currentItemName.trim().isEmpty()
                ? getPreparingText(snapshot)
                : snapshot.currentItemName);
        String eta = buildDeletionEta(snapshot);
        deletionDockEta.setText(eta == null ? getString(R.string.records_delete_header_working) : eta);
        deletionDockSummary.setText(getString(
                R.string.records_delete_header_running_summary,
                snapshot.completedItemCount,
                snapshot.failedItemCount
        ));
        showDeletionDockActionButton(true, true, immediate);
        animateDeletionDock(true, immediate);
    }

    @NonNull
    private String getRunningTitle(@NonNull RecordsDeletionSessionSnapshot snapshot, int activeIndex) {
        int total = Math.max(1, snapshot.totalItemCount);
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY) {
            return getResources().getQuantityString(
                    R.plurals.records_save_copy_header_progress_title,
                    total,
                    activeIndex,
                    total
            );
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY) {
            return getResources().getQuantityString(
                    R.plurals.records_save_move_header_progress_title,
                    total,
                    activeIndex,
                    total
            );
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getResources().getQuantityString(
                    R.plurals.records_save_export_header_progress_title,
                    total,
                    activeIndex,
                    total
            );
        }
        return getResources().getQuantityString(
                R.plurals.records_delete_header_progress_title,
                total,
                activeIndex,
                total
        );
    }

    private int getRunningIcon(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY) {
            return R.drawable.ic_content_copy;
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY) {
            return R.drawable.ic_drive;
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return R.drawable.ic_export_video;
        }
        return R.drawable.ic_delete_white;
    }

    @NonNull
    private String getPreparingText(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY) {
            return getString(R.string.records_save_header_preparing_copy);
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY) {
            return getString(R.string.records_save_header_preparing_move);
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(R.string.records_save_header_preparing_export);
        }
        return getString(R.string.records_delete_header_preparing);
    }

    @NonNull
    private String getFinishedSuccessTitle(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY) {
            return getString(R.string.records_save_header_done_success_copy);
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY) {
            return getString(R.string.records_save_header_done_success_move);
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(R.string.records_save_header_done_success_export);
        }
        return getString(R.string.records_delete_header_done_success);
    }

    @NonNull
    private String getFinishedPartialTitle(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(R.string.records_save_header_done_partial);
        }
        return getString(R.string.records_delete_header_done_partial);
    }

    @NonNull
    private String getFinishedFailedTitle(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(R.string.records_save_header_done_failed);
        }
        return getString(R.string.records_delete_header_done_failed);
    }

    @NonNull
    private String getFinishedCancelledTitle(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY) {
            return getString(R.string.records_save_notification_cancelled);
        }
        return getString(R.string.records_delete_notification_cancelled);
    }

    @NonNull
    private String getFinishedBodySuccess(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY) {
            return getString(R.string.records_save_header_done_body_success_copy, snapshot.completedItemCount);
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY) {
            return getString(R.string.records_save_header_done_body_success_move, snapshot.completedItemCount);
        }
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(R.string.records_save_header_done_body_success_export, snapshot.completedItemCount);
        }
        return getString(R.string.records_delete_header_done_body_success, snapshot.completedItemCount);
    }

    @NonNull
    private String getFinishedBodyPartial(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(
                    R.string.records_save_header_done_body_partial,
                    snapshot.completedItemCount,
                    snapshot.failedItemCount
            );
        }
        return getString(
                R.string.records_delete_header_done_body_partial,
                snapshot.completedItemCount,
                snapshot.failedItemCount
        );
    }

    @NonNull
    private String getFinishedBodyFailed(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_MOVE_TO_GALLERY
                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE) {
            return getString(R.string.records_save_header_done_body_failed, snapshot.failedItemCount);
        }
        return getString(R.string.records_delete_header_done_body_failed, snapshot.failedItemCount);
    }

    @Nullable
    private String buildDeletionEta(@NonNull RecordsDeletionSessionSnapshot snapshot) {
        if (snapshot.totalBytes <= 0L || snapshot.processedBytes <= 0L || snapshot.startedAtMs <= 0L) {
            return null;
        }
        long elapsedMs = System.currentTimeMillis() - snapshot.startedAtMs;
        if (elapsedMs < 1500L) {
            return null;
        }
        long remainingBytes = snapshot.totalBytes - snapshot.processedBytes;
        if (remainingBytes <= 0L) {
            return getString(R.string.records_delete_header_finishing);
        }
        double bytesPerMs = snapshot.processedBytes / (double) Math.max(1L, elapsedMs);
        if (bytesPerMs <= 0d) {
            return null;
        }
        long remainingMs = (long) (remainingBytes / bytesPerMs);
        long totalSeconds = Math.max(1L, remainingMs / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if (minutes > 0L) {
            return getString(R.string.records_delete_header_eta_minutes, minutes, seconds);
        }
        return getString(R.string.records_delete_header_eta_seconds, seconds);
    }

    private void animateDeletionDock(boolean show, boolean immediate) {
        if (deletionDock == null) {
            return;
        }
        if (deletionDockHeightAnimator != null) {
            deletionDockHeightAnimator.cancel();
            deletionDockHeightAnimator = null;
        }
        if (immediate) {
            deletionDock.setVisibility(show ? View.VISIBLE : View.GONE);
            deletionDock.setAlpha(show ? 1f : 0f);
            deletionDock.setTranslationY(show ? 0f : -16f);
            deletionDock.setScaleX(show ? 1f : 0.96f);
            deletionDock.setScaleY(show ? 1f : 0.96f);
            ViewGroup.LayoutParams params = deletionDock.getLayoutParams();
            if (params != null) {
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                deletionDock.setLayoutParams(params);
            }
            isDeletionDockVisible = show;
            return;
        }
        if (show == isDeletionDockVisible && deletionDock.getVisibility() == (show ? View.VISIBLE : View.GONE)) {
            return;
        }

        deletionDock.measure(
                View.MeasureSpec.makeMeasureSpec(((View) deletionDock.getParent()).getWidth(), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int targetHeight = deletionDock.getMeasuredHeight();
        if (targetHeight <= 0) {
            targetHeight = deletionDock.getHeight();
        }
        if (show) {
            deletionDock.setVisibility(View.VISIBLE);
            deletionDock.setAlpha(0f);
            deletionDock.setTranslationY(-14f);
            deletionDock.setScaleX(0.97f);
            deletionDock.setScaleY(0.92f);
            ViewGroup.LayoutParams params = deletionDock.getLayoutParams();
            params.height = 0;
            deletionDock.setLayoutParams(params);
            ValueAnimator animator = ValueAnimator.ofInt(0, Math.max(1, targetHeight));
            deletionDockHeightAnimator = animator;
            animator.setDuration(320L);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(valueAnimator -> {
                ViewGroup.LayoutParams lp = deletionDock.getLayoutParams();
                lp.height = (int) valueAnimator.getAnimatedValue();
                deletionDock.setLayoutParams(lp);
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    ViewGroup.LayoutParams lp = deletionDock.getLayoutParams();
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    deletionDock.setLayoutParams(lp);
                    deletionDockHeightAnimator = null;
                }
            });
            deletionDock.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(300L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            animator.start();
        } else {
            int startHeight = Math.max(1, deletionDock.getHeight());
            ValueAnimator animator = ValueAnimator.ofInt(startHeight, 0);
            deletionDockHeightAnimator = animator;
            animator.setDuration(280L);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(valueAnimator -> {
                ViewGroup.LayoutParams lp = deletionDock.getLayoutParams();
                lp.height = (int) valueAnimator.getAnimatedValue();
                deletionDock.setLayoutParams(lp);
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    deletionDock.setVisibility(View.GONE);
                    ViewGroup.LayoutParams lp = deletionDock.getLayoutParams();
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    deletionDock.setLayoutParams(lp);
                    deletionDockHeightAnimator = null;
                }
            });
            deletionDock.animate()
                    .alpha(0f)
                    .translationY(-18f)
                    .scaleX(0.98f)
                    .scaleY(0.90f)
                    .setDuration(250L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            animator.start();
        }
        isDeletionDockVisible = show;
    }

    private void showDeletionDockActionButton(boolean show, boolean activeSession, boolean immediate) {
        if (deletionDockOk == null) {
            return;
        }
        deletionDockOk.animate().cancel();
        deletionDockOk.animateSlot(getString(activeSession
                ? R.string.records_delete_header_action_cancel
                : R.string.records_delete_header_action_ok), 300);
        deletionDockOk.setOnClickListener(v -> {
            if (activeSession) {
                cancelDeletionSession();
            } else {
                // Check which operation is finished
                if (deletionSnapshot != null && deletionSnapshot.isFinished() && !deletionSnapshot.completionAcknowledged) {
                    acknowledgeDeletionCompletion();
                } else if (batchOperationSnapshot != null && batchOperationSnapshot.isFinished() && !batchOperationSnapshot.completionAcknowledged) {
                    acknowledgeBatchOperationCompletion();
                }
            }
        });
        if (immediate) {
            deletionDockOk.setVisibility(show ? View.VISIBLE : View.GONE);
            deletionDockOk.setAlpha(show ? 1f : 0f);
            deletionDockOk.setScaleX(show ? 1f : 0.92f);
            deletionDockOk.setScaleY(show ? 1f : 0.92f);
            return;
        }
        if (show) {
            if (deletionDockOk.getVisibility() != View.VISIBLE) {
                deletionDockOk.setVisibility(View.VISIBLE);
                deletionDockOk.setAlpha(0f);
                deletionDockOk.setScaleX(0.88f);
                deletionDockOk.setScaleY(0.88f);
                deletionDockOk.setTranslationY(6f);
            }
            deletionDockOk.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setDuration(220L)
                    .setStartDelay(60L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } else {
            if (deletionDockOk.getVisibility() != View.VISIBLE) {
                return;
            }
            deletionDockOk.animate()
                    .alpha(0f)
                    .scaleX(0.92f)
                    .scaleY(0.92f)
                    .translationY(4f)
                    .setDuration(140L)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (deletionDockOk != null) {
                            deletionDockOk.setVisibility(View.GONE);
                        }
                    })
                    .start();
        }
    }

    private void cancelDeletionSession() {
        if (!isAdded() || deletionSnapshot == null || !deletionSnapshot.isActive()) {
            return;
        }
        RecordsDeletionService.cancelSession(requireContext(), deletionSnapshot.sessionId);
    }

    private void acknowledgeDeletionCompletion() {
        if (!isAdded() || deletionSnapshot == null || !deletionSnapshot.isFinished()) {
            return;
        }
        final String sessionId = deletionSnapshot.sessionId;
        deletionSnapshot = null;
        renderDeletionSnapshot(null, false);
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> {
                    if (isAdded()) {
                        RecordsDeletionService.acknowledgeCompletion(requireContext(), sessionId);
                    }
                },
                260L
        );
    }

    private void acknowledgeBatchOperationCompletion() {
        if (!isAdded() || batchOperationSnapshot == null || !batchOperationSnapshot.isFinished()) {
            return;
        }
        // Mark as acknowledged
        batchOperationSnapshot.completionAcknowledged = true;
        batchOperationSessionStore.write(batchOperationSnapshot);
        batchOperationSnapshot = null;
        renderBatchOperationSnapshot(null, false);
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> {
                    if (isAdded() && batchOperationSessionStore != null) {
                        batchOperationSessionStore.clear();
                    }
                },
                260L
        );
    }

    private void syncBatchOperationUiFromStore(boolean immediate) {
        if (batchOperationSessionStore == null) {
            return;
        }
        BatchOperationSessionSnapshot snapshot = batchOperationSessionStore.read();
        batchOperationSnapshot = snapshot;
        renderBatchOperationSnapshot(snapshot, immediate);
    }

    private void renderBatchOperationSnapshot(
            @Nullable BatchOperationSessionSnapshot snapshot,
            boolean immediate
    ) {
        if (deletionDock == null || deletionDockTitle == null || deletionDockProgress == null
                || deletionDockCurrentItem == null || deletionDockEta == null
                || deletionDockSummary == null || deletionDockOk == null || deletionDockIcon == null) {
            return;
        }

        // Don't show dock if we already have a deletion session active
        if (deletionSnapshot != null && deletionSnapshot.isActive()) {
            return;
        }

        boolean showDock = snapshot != null && (!snapshot.completionAcknowledged)
                && (snapshot.isActive() || snapshot.isFinished());
        if (!showDock) {
            animateDeletionDock(false, immediate);
            return;
        }

        if (snapshot.isFinished()) {
            // Finished state
            if (snapshot.getState() == BatchOperationSessionSnapshot.State.COMPLETED_SUCCESS) {
                deletionDockTitle.animateSlot(
                        getOperationTypeName(snapshot.getOperationType()) + " completed", 300);
                deletionDockIcon.setImageResource(R.drawable.ic_check_circle);
                deletionDockCurrentItem.setText(getString(R.string.records_dock_processed, snapshot.getCompletedItemCount()));
            } else if (snapshot.getState() == BatchOperationSessionSnapshot.State.COMPLETED_PARTIAL) {
                deletionDockTitle.animateSlot(
                        getOperationTypeName(snapshot.getOperationType()) + " completed",
                        300);
                deletionDockIcon.setImageResource(R.drawable.ic_error);
                deletionDockCurrentItem.setText(getString(R.string.records_dock_processed_skipped, snapshot.getCompletedItemCount(), snapshot.getSkippedItemCount()));
            } else {
                deletionDockTitle.animateSlot(
                        getOperationTypeName(snapshot.getOperationType()) + " failed", 300);
                deletionDockIcon.setImageResource(R.drawable.ic_error);
                deletionDockCurrentItem.setText(getString(R.string.records_dock_failed, snapshot.getFailedItemCount()));
            }
            deletionDockProgress.setProgress(100);
            deletionDockEta.setText(getString(R.string.records_delete_header_dismiss_hint));
            deletionDockSummary.setText(getString(R.string.records_dock_completed, snapshot.getCompletedItemCount(), snapshot.getTotalItemCount(), snapshot.getFailedItemCount()));
            showDeletionDockActionButton(true, false, immediate);
            animateDeletionDock(true, immediate);
            return;
        }

        // Active/running state
        int progressIndex = Math.min(snapshot.getCompletedItemCount() + 1, snapshot.getTotalItemCount());
        deletionDockTitle.animateSlot(
                getOperationTypeName(snapshot.getOperationType()) + " " + progressIndex + "/" + snapshot.getTotalItemCount(), 300);
        deletionDockIcon.setImageResource(getOperationTypeIcon(snapshot.getOperationType()));
        deletionDockProgress.setProgress(snapshot.getProgressPercent());
        deletionDockCurrentItem.setText(snapshot.getCurrentItemName() == null || snapshot.getCurrentItemName().trim().isEmpty()
                ? getString(R.string.records_processing)
                : snapshot.getCurrentItemName());
        String eta = buildBatchOperationEta(snapshot);
        deletionDockEta.setText(eta == null ? getString(R.string.records_delete_header_working) : eta);
        deletionDockSummary.setText(getString(R.string.records_dock_completed_short, snapshot.getCompletedItemCount(), snapshot.getFailedItemCount()));
        showDeletionDockActionButton(true, true, immediate);
        animateDeletionDock(true, immediate);
    }

    @NonNull
    private String getOperationTypeName(@NonNull BatchOperationSessionSnapshot.OperationType type) {
        switch (type) {
            case MERGE_VIDEOS:
                return getString(R.string.records_merge_label);
            case EXPORT_STANDARD_MP4:
                return getString(R.string.records_export_label);
            case EXPORT_CUSTOM:
                return getString(R.string.records_export_custom_label);
            default:
                return getString(R.string.records_batch_operation);
        }
    }

    private int getOperationTypeIcon(@NonNull BatchOperationSessionSnapshot.OperationType type) {
        switch (type) {
            case MERGE_VIDEOS:
            case EXPORT_STANDARD_MP4:
            case EXPORT_CUSTOM:
                return R.drawable.ic_drive;
            default:
                return R.drawable.ic_delete_white;
        }
    }

    @Nullable
    private String buildBatchOperationEta(@NonNull BatchOperationSessionSnapshot snapshot) {
        if (snapshot.getTotalBytes() <= 0L || snapshot.getProcessedBytes() <= 0L || snapshot.getStartedAtMs() <= 0L) {
            return null;
        }
        long elapsedMs = System.currentTimeMillis() - snapshot.getStartedAtMs();
        if (elapsedMs < 1500L) {
            return null;
        }
        long remainingBytes = snapshot.getTotalBytes() - snapshot.getProcessedBytes();
        if (remainingBytes <= 0L) {
            return getString(R.string.records_delete_header_finishing);
        }
        double bytesPerMs = snapshot.getProcessedBytes() / (double) Math.max(1L, elapsedMs);
        if (bytesPerMs <= 0d) {
            return null;
        }
        long remainingMs = (long) (remainingBytes / bytesPerMs);
        long totalSeconds = Math.max(1L, remainingMs / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if (minutes > 0L) {
            return getString(R.string.records_delete_header_eta_minutes, minutes, seconds);
        }
        return getString(R.string.records_delete_header_eta_seconds, seconds);
    }

    // *** Register in onStart (except recordingCompleteReceiver — stays until onDestroyView) ***
    @Override
    public void onStart() {
        super.onStart();
        registerStorageLocationChangedReceiver();
        registerProcessingStateReceivers();
        registerSegmentCompleteReceiver();
        registerBatchMediaCompletedReceiver();
        registerRecordsDeletionReceiver();
        registerBatchOperationReceiver();
        registerRepairScanReceiver();
        if (invalidationCoordinator == null && getContext() != null) {
            invalidationCoordinator = new RealtimeMediaInvalidationCoordinator(requireContext());
            invalidationCoordinator.addListener(reason -> requestRealtimeRefresh("coordinator:" + reason));
        }
        if (invalidationCoordinator != null) {
            invalidationCoordinator.start();
        }
        // Subscribe to asset changes. Records mounts its notice once in onViewCreated, so
        // without this an engine installed while the user was in Settings never reached this
        // tab: the notice stayed until the fragment was recreated.
        //
        // Reflective because this fragment is shared with Lite, which does not compile
        // com.fadcam.assets at all — a direct reference is a compilation error there, not just
        // a runtime one. Proxy is a java.lang.reflect type, so it survives both flavors.
        registerAssetListener();
    }

    /** The AssetEvents.Listener proxy, or null in Lite. */
    @Nullable
    private Object assetListenerProxy;

    /**
     * Registers a listener that re-mounts the notice, via a dynamic proxy.
     *
     * <p>A proxy rather than a lambda: the listener interface is Full-only, so the class cannot
     * be named in this file at all. The proxy is created against the interface by reflection
     * and dispatches onAssetChanged back to {@link #mountAssetBanner}.
     */
    private void registerAssetListener() {
        try {
            Class<?> events = Class.forName("com.fadcam.assets.AssetEvents");
            Class<?> listenerClass = Class.forName("com.fadcam.assets.AssetEvents$Listener");
            assetListenerProxy = java.lang.reflect.Proxy.newProxyInstance(
                    listenerClass.getClassLoader(),
                    new Class<?>[]{listenerClass},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("onAssetChanged".equals(name)) {
                            if (getView() != null) {
                                mountAssetBanner(getView());
                            }
                            return null;
                        }
                        // The proxy also receives the methods of java.lang.Object, and
                        // AssetEvents stores listeners in a CopyOnWriteArrayList, which calls
                        // equals() and indexOf(). Returning null there threw inside
                        // addIfAbsent and the listener was never added — the registration
                        // failed silently, which is why the notice still did not update.
                        switch (name) {
                            case "equals":
                                return proxy == args[0];
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "toString":
                                return "RecordsFragment:assetListener";
                            default:
                                // onAssetProgress and any future optional method.
                                return null;
                        }
                    });
            events.getMethod("register", listenerClass).invoke(null, assetListenerProxy);
        } catch (ClassNotFoundException e) {
            // Lite: no asset UI, nothing to listen to.
            assetListenerProxy = null;
        } catch (Exception e) {
            FLog.w(TAG, "could not register asset listener", e);
            assetListenerProxy = null;
        }
    }

    private void unregisterAssetListener() {
        if (assetListenerProxy == null) {
            return;
        }
        try {
            Class<?> events = Class.forName("com.fadcam.assets.AssetEvents");
            Class<?> listenerClass = Class.forName("com.fadcam.assets.AssetEvents$Listener");
            events.getMethod("unregister", listenerClass).invoke(null, assetListenerProxy);
        } catch (Exception e) {
            FLog.w(TAG, "could not unregister asset listener", e);
        }
        assetListenerProxy = null;
    }

    // *** Unregister in onStop ***
    @Override
    public void onStop() {
        unregisterAssetListener();
        super.onStop();
        if (progressHandler != null) {
            if (deferredRecordsWarmupRunnable != null) {
                progressHandler.removeCallbacks(deferredRecordsWarmupRunnable);
            }
            if (deferredRecordsDeltaScanRunnable != null) {
                progressHandler.removeCallbacks(deferredRecordsDeltaScanRunnable);
            }
        }
        if (invalidationCoordinator != null) {
            invalidationCoordinator.stop();
        }
        unregisterStorageLocationChangedReceiver();
        unregisterProcessingStateReceivers();
        unregisterSegmentCompleteReceiver();
        unregisterBatchMediaCompletedReceiver();
        unregisterRecordsDeletionReceiver();
        unregisterBatchOperationReceiver();
        unregisterRepairScanReceiver();
    }

    /**
     * Listens for self-healing scans finishing in the background (issue #332):
     * the InvalidationTracker-triggered scan runs with a null onDone callback,
     * so the repair banner needs this broadcast to appear without a manual
     * refresh.
     */
    private void registerRepairScanReceiver() {
        if (isRepairScanReceiverRegistered || getContext() == null) return;
        if (repairScanReceiver == null) {
            repairScanReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!isAdded() || intent == null) return;
                    if (!com.fadcam.services.RecordingService.ACTION_SELF_HEAL_REPAIRED
                            .equals(intent.getAction())) return;
                    FLog.d(TAG, "Self-heal scan finished — refreshing repair banner");
                    showRepairBannerIfNeeded();
                }
            };
        }
        ContextCompat.registerReceiver(
                requireContext(),
                repairScanReceiver,
                new IntentFilter(com.fadcam.services.RecordingService.ACTION_SELF_HEAL_REPAIRED),
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
        isRepairScanReceiverRegistered = true;
    }

    private void unregisterRepairScanReceiver() {
        if (!isRepairScanReceiverRegistered || repairScanReceiver == null || getContext() == null) return;
        try {
            requireContext().unregisterReceiver(repairScanReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        isRepairScanReceiverRegistered = false;
    }

    private void registerBatchMediaCompletedReceiver() {
        if (isBatchMediaReceiverRegistered || getContext() == null) return;
        if (batchMediaCompletedReceiver == null) {
            batchMediaCompletedReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!isAdded() || intent == null) return;
                    if (!Constants.ACTION_BATCH_MEDIA_COMPLETED.equals(intent.getAction())) return;
                    String message = intent.getStringExtra(Constants.EXTRA_BATCH_COMPLETED_MESSAGE);
                    if (message == null || message.trim().isEmpty()) {
                        message = getString(R.string.records_batch_completed);
                    }
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                    // Delta scan will pick up new/changed files automatically
                    loadRecordsList();
                }
            };
        }
        ContextCompat.registerReceiver(
                requireContext(),
                batchMediaCompletedReceiver,
                new IntentFilter(Constants.ACTION_BATCH_MEDIA_COMPLETED),
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
        isBatchMediaReceiverRegistered = true;
    }

    private void unregisterBatchMediaCompletedReceiver() {
        if (!isBatchMediaReceiverRegistered || batchMediaCompletedReceiver == null || getContext() == null) return;
        try {
            requireContext().unregisterReceiver(batchMediaCompletedReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        isBatchMediaReceiverRegistered = false;
    }

    private void registerRecordsDeletionReceiver() {
        if (isRecordsDeletionReceiverRegistered || getContext() == null) {
            return;
        }
        if (recordsDeletionUpdateReceiver == null) {
            recordsDeletionUpdateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!isAdded() || intent == null) {
                        return;
                    }
                    String action = intent.getAction();
                    if (Constants.ACTION_RECORDS_DELETE_ITEM_COMPLETED.equals(action)) {
                        ArrayList<String> completedUris = intent.getStringArrayListExtra(
                                Constants.EXTRA_RECORDS_DELETE_COMPLETED_URIS);
                        // Get operation kind from intent, default to DELETE if not provided
                        String operationKind = intent.getStringExtra(Constants.EXTRA_RECORDS_DELETE_OPERATION_KIND);
                        if (operationKind == null) {
                            operationKind = RecordsDeletionSessionSnapshot.OperationKind.DELETE.name();
                        }
                        applyDeletedItemsToUi(parseUriList(completedUris), operationKind);
                    }
                    if (Constants.ACTION_RECORDS_DELETE_SESSION_UPDATED.equals(action)
                            || Constants.ACTION_RECORDS_DELETE_SESSION_FINISHED.equals(action)) {
                        RecordsDeletionSessionSnapshot snapshot = RecordsDeletionSessionSnapshot.fromJson(
                                intent.getStringExtra(Constants.EXTRA_RECORDS_DELETE_SESSION_JSON));
                        deletionSnapshot = snapshot;
                        renderDeletionSnapshot(snapshot, false);
                        
                        // For COPY and EXPORT operations, trigger delta scan to refresh records list
                        if (Constants.ACTION_RECORDS_DELETE_SESSION_FINISHED.equals(action)
                                && snapshot != null
                                && (snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_COPY_TO_GALLERY
                                || snapshot.operationKind == RecordsDeletionSessionSnapshot.OperationKind.SAVE_EXPORT_TO_CUSTOM_TREE)) {
                            triggerRecordsDeltaScanWithDelay(200);
                        }
                    }
                }
            };
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Constants.ACTION_RECORDS_DELETE_SESSION_UPDATED);
        filter.addAction(Constants.ACTION_RECORDS_DELETE_ITEM_COMPLETED);
        filter.addAction(Constants.ACTION_RECORDS_DELETE_SESSION_FINISHED);
        ContextCompat.registerReceiver(
                requireContext(),
                recordsDeletionUpdateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
        isRecordsDeletionReceiverRegistered = true;
        syncDeletionUiFromStore(true);
    }

    private void unregisterRecordsDeletionReceiver() {
        if (!isRecordsDeletionReceiverRegistered || recordsDeletionUpdateReceiver == null || getContext() == null) {
            return;
        }
        try {
            requireContext().unregisterReceiver(recordsDeletionUpdateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        isRecordsDeletionReceiverRegistered = false;
    }

    private void registerBatchOperationReceiver() {
        if (isBatchOperationReceiverRegistered || getContext() == null) {
            return;
        }
        if (batchOperationUpdateReceiver == null) {
            batchOperationUpdateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!isAdded() || intent == null) {
                        return;
                    }
                    String action = intent.getAction();
                    if (BatchOperationConstants.ACTION_BATCH_OPERATION_UPDATED.equals(action)
                            || BatchOperationConstants.ACTION_BATCH_OPERATION_FINISHED.equals(action)) {
                        BatchOperationSessionSnapshot snapshot = BatchOperationSessionSnapshot.fromJson(
                                intent.getStringExtra(BatchOperationConstants.EXTRA_SESSION_SNAPSHOT_JSON));
                        batchOperationSnapshot = snapshot;
                        renderBatchOperationSnapshot(snapshot, false);
                    }
                }
            };
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(BatchOperationConstants.ACTION_BATCH_OPERATION_UPDATED);
        filter.addAction(BatchOperationConstants.ACTION_BATCH_OPERATION_FINISHED);
        ContextCompat.registerReceiver(
                requireContext(),
                batchOperationUpdateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
        isBatchOperationReceiverRegistered = true;
        syncBatchOperationUiFromStore(true);
    }

    private void unregisterBatchOperationReceiver() {
        if (!isBatchOperationReceiverRegistered || batchOperationUpdateReceiver == null || getContext() == null) {
            return;
        }
        try {
            requireContext().unregisterReceiver(batchOperationUpdateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        isBatchOperationReceiverRegistered = false;
    }

    // ** NEW: Method to register the storage location change receiver **
    private void registerStorageLocationChangedReceiver() {
        if (!isStorageReceiverRegistered && getContext() != null) {
            if (storageLocationChangedReceiver == null) {
                storageLocationChangedReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        // Ensure we are attached and context is valid
                        if (intent == null || !isAdded() || getContext() == null) {
                            return;
                        }

                        if (Constants.ACTION_STORAGE_LOCATION_CHANGED.equals(intent.getAction())) {
                            FLog.i(TAG, "Received ACTION_STORAGE_LOCATION_CHANGED broadcast. Refreshing records list.");
                            // Wipe index since storage location changed — completely different files
                            com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
                            if (recordsAdapter != null) {
                                recordsAdapter.clearCaches();
                            }
                            // If storage location changed, we should definitely reload the list.
                            loadRecordsList();
                        } else if (Constants.ACTION_FILES_RESTORED.equals(intent.getAction())) {
                            FLog.i(TAG, "Received ACTION_FILES_RESTORED broadcast. Invalidating index and refreshing.");
                            // Invalidate index so restored files are discovered on full re-scan
                            com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
                            if (recordsAdapter != null) {
                                recordsAdapter.clearCaches();
                            }
                            // Files were restored from trash, refresh the list to show them
                            loadRecordsList();
                        }
                    }
                };
            }
            IntentFilter filter = new IntentFilter();
            filter.addAction(Constants.ACTION_STORAGE_LOCATION_CHANGED);
            filter.addAction(Constants.ACTION_FILES_RESTORED);
            ContextCompat.registerReceiver(requireContext(), storageLocationChangedReceiver, filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            isStorageReceiverRegistered = true;
            FLog.d(TAG, "Storage and file restore broadcast receiver registered for actions: " + 
                  Constants.ACTION_STORAGE_LOCATION_CHANGED + ", " + Constants.ACTION_FILES_RESTORED);
        }
    }

    // ** NEW: Method to unregister the storage location change receiver **
    private void unregisterStorageLocationChangedReceiver() {
        if (isStorageReceiverRegistered && storageLocationChangedReceiver != null && getContext() != null) {
            try {
                requireContext().unregisterReceiver(storageLocationChangedReceiver);
                isStorageReceiverRegistered = false;
                FLog.d(TAG, "Storage and file restore broadcast receiver unregistered.");
            } catch (IllegalArgumentException e) {
                FLog.w(TAG, "Attempted to unregister storage receiver but it wasn't registered?");
                isStorageReceiverRegistered = false;
            }
        }
        // Optional: Nullify receiver instance here if desired
        // storageLocationChangedReceiver = null;
    }

    // --- Method to register the new receiver ---
    private void registerRecordingCompleteReceiver() {
        if (!isReceiverRegistered && getContext() != null) {
            if (recordingCompleteReceiver == null) {
                recordingCompleteReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null || !Constants.ACTION_RECORDING_COMPLETE.equals(intent.getAction())) {
                            return;
                        }
                        FLog.d(TAG, "Received ACTION_RECORDING_COMPLETE broadcast. Current items: " + videoItems.size());
                        boolean success = intent.getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, false);
                        String finalUriString = intent.getStringExtra(Constants.EXTRA_RECORDING_URI_STRING);
                        String originalTempSafUriString = intent
                                .getStringExtra(Constants.EXTRA_ORIGINAL_TEMP_SAF_URI_STRING);

                        FLog.d(TAG, "  Success: " + success + ", Final URI: " + finalUriString + ", OriginalTempSAF: "
                                + originalTempSafUriString);

                        if (originalTempSafUriString != null) {
                            Uri originalTempSafUri = Uri.parse(originalTempSafUriString);
                            boolean foundAndRemoved = false;
                            // Only allLoadedItems (the source of truth) is edited here.
                            // applyActiveFilterToUi() below rebuilds videoItems from it
                            // and rebinds the adapter, so touching videoItems too would
                            // only desynchronise the two lists.
                            for (int i = allLoadedItems.size() - 1; i >= 0; i--) {
                                if (allLoadedItems.get(i).uri.equals(originalTempSafUri)) {
                                    allLoadedItems.remove(i);
                                    foundAndRemoved = true;
                                    FLog.d(TAG, "Removed temporary SAF VideoItem: " + originalTempSafUri);
                                    break;
                                }
                            }

                            if (success && finalUriString != null) {
                                Uri finalUri = Uri.parse(finalUriString);
                                DocumentFile finalDocFile = DocumentFile.fromSingleUri(context, finalUri);
                                if (finalDocFile != null && finalDocFile.exists()) {
                                    VideoItem newItem = new VideoItem(
                                            finalUri,
                                            finalDocFile.getName(),
                                            finalDocFile.length(),
                                            finalDocFile.lastModified());
                                    newItem.isNew = true;
                                    allLoadedItems.add(0, newItem);
                                    FLog.d(TAG, "Added final SAF VideoItem: " + finalUriString);
                                } else {
                                    FLog.w(TAG, "Final SAF DocumentFile does not exist or is null: " + finalUriString);
                                }
                            } else if (!success) {
                                FLog.w(TAG, "Processing failed for original temp SAF URI: " + originalTempSafUriString
                                        + ". It was removed from list if present.");
                                // If processing failed, the temp SAF item (if it was ever added) is removed.
                                // The actual temp file on disk might still be there if deletion in service
                                // failed.
                            }

                            if (foundAndRemoved || (success && finalUriString != null)) {
                                // Sort source list and re-apply current filter.
                                sortItems(allLoadedItems, currentSortOption);
                                applyActiveFilterToUi();
                                updateUiVisibility();
                            }
                            return; // Handled SAF replacement case
                        }

                        // Existing logic for non-SAF replacement (mostly internal storage)
                        if (success && finalUriString != null) {
                            FLog.d(TAG, "ACTION_RECORDING_COMPLETE: Success, URI: " + finalUriString
                                    + ". Refreshing list.");
                            // Clear adapter caches to prevent stale duration data
                            if (recordsAdapter != null) {
                                recordsAdapter.clearCaches();
                                FLog.d(TAG, "Cleared adapter caches for new recording");
                            }
                            // A new file is on disk, so the index is stale by definition.
                            // Invalidate and force the reload: loadRecordsList() without
                            // forceReload returns immediately when the list already has
                            // items, which left freshly recorded files invisible until the
                            // next cold start.
                            reloadAfterNewFile("recording complete");
                        } else if (!success) {
                            FLog.w(TAG, "ACTION_RECORDING_COMPLETE: Failed or no URI. URI: " + finalUriString
                                    + ". Refreshing list.");
                            // Clear adapter caches to prevent stale data
                            if (recordsAdapter != null) {
                                recordsAdapter.clearCaches();
                                FLog.d(TAG, "Cleared adapter caches for failed recording");
                            }
                            FLog.d(TAG, "Failed recording, refreshing via delta scan");
                            // Still refresh, as a temp file might need its processing state cleared
                            reloadAfterNewFile("failed recording");
                        } else if (success && finalUriString == null) {
                            // Recording was successful but no specific URI provided - refresh anyway
                            FLog.d(TAG, "ACTION_RECORDING_COMPLETE: Success without URI. Refreshing list to detect new video.");
                            // Clear adapter caches to prevent stale duration data
                            if (recordsAdapter != null) {
                                recordsAdapter.clearCaches();
                                FLog.d(TAG, "Cleared adapter caches for successful recording without URI");
                            }
                            FLog.d(TAG, "Successful recording without URI, delta scan will find it");
                            reloadAfterNewFile("recording complete (no URI)");
                        }
                    }
                };
            }
            // LocalBroadcastManager.getInstance(getContext()).registerReceiver(recordingCompleteReceiver,
            // new IntentFilter(Constants.ACTION_RECORDING_COMPLETE));
            ContextCompat.registerReceiver(getContext(), recordingCompleteReceiver,
                    new IntentFilter(Constants.ACTION_RECORDING_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED);

            isReceiverRegistered = true;
            FLog.d(TAG, "RecordingCompleteReceiver registered.");
        }
    }

    private void unregisterRecordingCompleteReceiver() {
        if (isReceiverRegistered && recordingCompleteReceiver != null && getContext() != null) {
            try {
                requireContext().unregisterReceiver(recordingCompleteReceiver);
                isReceiverRegistered = false; // Mark as unregistered
                FLog.d(TAG, "ACTION_RECORDING_COMPLETE receiver unregistered.");
            } catch (IllegalArgumentException e) {
                FLog.w(TAG, "Attempted to unregister recording complete receiver but it wasn't registered?");
                isReceiverRegistered = false; // Ensure flag is reset even on error
            }
        }
        // Don't nullify receiver here, just ensure it's not registered
        // recordingCompleteReceiver = null;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Now perform other fragment setup
        // Options menu is registered via addMenuProvider in onViewCreated.

        // Initialize SharedPreferencesManager (can be done here or later if needed)
        // If it's definitely needed before onCreateView, initialize here.
        // Ensure context is available - using requireContext() is safe within/after
        // onCreate.
        if (sharedPreferencesManager == null) {
            try {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
                currentSortOption = loadPersistedSortOption();
                currentGridSpan = loadPersistedGridSpan();
                FLog.d(TAG, "SharedPreferencesManager initialized in onCreate; sort=" + currentSortOption + ", gridSpan=" + currentGridSpan);
            } catch (IllegalStateException e) {
                FLog.e(TAG, "Error getting context in onCreate: Fragment not attached?", e);
                // Handle error appropriately - maybe defer init to onViewCreated?
            }
        }

        // Initialize ExecutorService if needed early
        if (executorService == null || executorService.isShutdown()) {
            executorService = Executors.newSingleThreadExecutor();
            FLog.d(TAG, "ExecutorService initialized in onCreate.");
        }

        if (customExportTreePickerLauncher == null) {
            customExportTreePickerLauncher = registerForActivityResult(
                    new ActivityResultContracts.OpenDocumentTree(),
                    uri -> {
                        if (uri == null) {
                            pendingCustomExportUris.clear();
                            return;
                        }
                        if (getContext() == null) return;
                        try {
                            final int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION |
                                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                            requireContext().getContentResolver().takePersistableUriPermission(uri, flags);
                        } catch (Exception ignored) {
                        }
                        exportSelectedToCustomTree(uri);
                    });
        }

        // --- Back Press Handling ---
        requireActivity().getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isInSelectionMode)
                    exitSelectionMode();
                else {
                    if (isEnabled()) {
                        setEnabled(false);
                        requireActivity().getOnBackPressedDispatcher().onBackPressed();
                    }
                }
            }
        });
        // *** Other initialization code specific to the fragment's creation ***
        // (like setting arguments, retaining instance, etc., if applicable)
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        FLog.d(TAG, "onCreateView: Inflating layout R.layout.fragment_records");
        // --- ONLY INFLATE AND RETURN ---
        View view = inflater.inflate(R.layout.fragment_records, container, false);
        return view;
        // --- REMOVE findViewByid and setup calls from here ---
    }

    // Inside RecordsFragment.java

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        FLog.d(TAG, "onViewCreated: View hierarchy created. Finding views and setting up.");

        // Modern options-menu handling (the Fragment menu methods are deprecated).
        requireActivity().addMenuProvider(new androidx.core.view.MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                menu.clear(); // Always clear previous items first
                menuInflater.inflate(R.menu.records_menu, menu); // Only inflate the correct menu for Records
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                int itemId = menuItem.getItemId();
                if (itemId == R.id.action_more_options) {
                    showRecordsSidebar();
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner());

        sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
        deletionSessionStore = new RecordsDeletionSessionStore(requireContext());
        batchOperationSessionStore = new BatchOperationSessionStore(requireContext());

        // Initialize header elements
        titleText = view.findViewById(R.id.title_text);
        statsPhotosText = view.findViewById(R.id.text_records_stat_photos);
        statsVideosText = view.findViewById(R.id.text_records_stat_videos);
        statsSizeText = view.findViewById(R.id.text_records_stat_size);
        menuButton = view.findViewById(R.id.action_more_options);
        closeButton = view.findViewById(R.id.action_close);
        selectAllContainer = view.findViewById(R.id.action_select_all_container);
        selectAllCheck = view.findViewById(R.id.action_select_all_check);
        deletionDock = view.findViewById(R.id.records_header_delete_dock);
        deletionDockIcon = view.findViewById(R.id.records_header_delete_icon);
        deletionDockTitle = view.findViewById(R.id.records_header_delete_title);
        deletionDockProgress = view.findViewById(R.id.records_header_delete_progress);
        deletionDockCurrentItem = view.findViewById(R.id.records_header_delete_current);
        deletionDockEta = view.findViewById(R.id.records_header_delete_eta);
        deletionDockSummary = view.findViewById(R.id.records_header_delete_summary);
        deletionDockOk = view.findViewById(R.id.records_header_delete_ok);
        chipFilterAll = view.findViewById(R.id.chip_filter_all);
        chipFilterCamera = view.findViewById(R.id.chip_filter_camera);
        chipFilterScreen = view.findViewById(R.id.chip_filter_screen);
        chipFilterFaditor = view.findViewById(R.id.chip_filter_faditor);
        chipFilterStream = view.findViewById(R.id.chip_filter_stream);
        chipFilterShot = view.findViewById(R.id.chip_filter_shot);
        chipGroupRecordsFilter = view.findViewById(R.id.chip_group_records_filter);
        cameraFilterRow = view.findViewById(R.id.records_camera_filter_row);
        chipGroupCameraFilter = view.findViewById(R.id.chip_group_camera_filter);
        chipCameraAll = view.findViewById(R.id.chip_camera_all);
        chipCameraBack = view.findViewById(R.id.chip_camera_back);
        chipCameraFront = view.findViewById(R.id.chip_camera_front);
        chipCameraDual = view.findViewById(R.id.chip_camera_dual);
        faditorFilterRow = view.findViewById(R.id.records_faditor_filter_row);
        chipGroupFaditorFilter = view.findViewById(R.id.chip_group_faditor_filter);
        chipFaditorAll = view.findViewById(R.id.chip_faditor_all);
        chipFaditorConverted = view.findViewById(R.id.chip_faditor_converted);
        chipFaditorMerge = view.findViewById(R.id.chip_faditor_merge);
        shotFilterRow = view.findViewById(R.id.records_shot_filter_row);
        miniappsFilterRow = view.findViewById(R.id.records_miniapps_filter_row);
        chipGroupShotFilter = view.findViewById(R.id.chip_group_shot_filter);
        chipShotAll = view.findViewById(R.id.chip_shot_all);
        chipShotBack = view.findViewById(R.id.chip_shot_back);
        chipShotSelfie = view.findViewById(R.id.chip_shot_selfie);
        chipShotFadrec = view.findViewById(R.id.chip_shot_fadrec);

        chipFilterMiniApps = view.findViewById(R.id.chip_filter_miniapps);
        chipGroupMiniAppsFilter = view.findViewById(R.id.chip_group_miniapps_filter);
        chipMiniAppsAll = view.findViewById(R.id.chip_miniapps_all);
        chipMiniAppsQR = view.findViewById(R.id.chip_miniapps_qr);
        filterHelperText = view.findViewById(R.id.filter_helper_text);
        filterChecklistButton = view.findViewById(R.id.btn_filter_checklist);
        selectionActionsRow = view.findViewById(R.id.selection_actions_row);
        btnActionSelectAll = view.findViewById(R.id.btn_action_select_all);
        btnActionBatchSave = view.findViewById(R.id.btn_action_batch_save);
        btnActionBatchFaditor = view.findViewById(R.id.btn_action_batch_faditor);
        btnActionBatchDelete = view.findViewById(R.id.btn_action_batch_delete);

        // Setup menu button click listener
        if (menuButton != null) {
            menuButton.setOnClickListener(v -> showRecordsSidebar());
        }
        if (closeButton != null) {
            closeButton.setOnClickListener(v -> exitSelectionMode());
        }
        if (deletionDockOk != null) {
            deletionDockOk.setOnClickListener(v -> acknowledgeDeletionCompletion());
        }
        if (selectAllContainer != null) {
            selectAllContainer.setVisibility(View.GONE);
        }
        if (selectAllContainer != null && selectAllCheck != null) {
            selectAllContainer.setOnClickListener(v -> {
                if (!isInSelectionMode)
                    return; // ignore when not selecting
                boolean willSelectAll = selectedUris.size() != videoItems.size() || videoItems.isEmpty();
                if (willSelectAll) {
                    selectedUris.clear();
                    for (VideoItem item : videoItems) {
                        if (item != null && item.uri != null)
                            selectedUris.add(item.uri);
                    }
                } else {
                    selectedUris.clear();
                }
                if (recordsAdapter != null)
                    recordsAdapter.setSelectionModeActive(true, selectedUris);
                // animate the header check like picker does
                boolean allSelected = !videoItems.isEmpty() && selectedUris.size() == videoItems.size();
                // Use unified bounce+fade animation for header check
                if (allSelected) {
                    selectAllContainer.setVisibility(View.VISIBLE);
                    selectAllCheck.setVisibility(View.VISIBLE);
                    try {
                        android.graphics.drawable.Drawable d = selectAllCheck.getDrawable();
                        if (d instanceof androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat) {
                            androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat avd = (androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat) d;
                            avd.stop();
                            avd.start();
                        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP
                                && d instanceof android.graphics.drawable.AnimatedVectorDrawable) {
                            android.graphics.drawable.AnimatedVectorDrawable av = (android.graphics.drawable.AnimatedVectorDrawable) d;
                            av.stop();
                            av.start();
                        } else {
                            // fallback to a quick fade in
                            selectAllCheck.setAlpha(0f);
                            selectAllCheck.setScaleX(0f);
                            selectAllCheck.setScaleY(0f);
                            android.animation.ObjectAnimator sx = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.SCALE_X, 0f, 1f);
                            android.animation.ObjectAnimator sy = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.SCALE_Y, 0f, 1f);
                            android.animation.ObjectAnimator a = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.ALPHA, 0f, 1f);
                            sx.setDuration(200);
                            sy.setDuration(200);
                            a.setDuration(160);
                            android.animation.AnimatorSet set = new android.animation.AnimatorSet();
                            set.playTogether(sx, sy, a);
                            set.start();
                        }
                    } catch (Exception e) {
                        /* ignore and fallback */ }
                } else {
                    // uncheck: fade/erase fallback; if AVD present, just fade out
                    try {
                        android.graphics.drawable.Drawable d = selectAllCheck.getDrawable();
                        if (d instanceof androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat) {
                            // can't reliably reverse; fade out the view
                            android.animation.ObjectAnimator a = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.ALPHA, selectAllCheck.getAlpha(), 0f);
                            a.setDuration(180);
                            a.setInterpolator(new android.view.animation.AccelerateInterpolator());
                            a.start();
                        } else {
                            android.animation.ObjectAnimator a = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.ALPHA, selectAllCheck.getAlpha(), 0f);
                            android.animation.ObjectAnimator sx = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.SCALE_X, selectAllCheck.getScaleX(), 0f);
                            android.animation.ObjectAnimator sy = android.animation.ObjectAnimator
                                    .ofFloat(selectAllCheck, View.SCALE_Y, selectAllCheck.getScaleY(), 0f);
                            a.setDuration(180);
                            sx.setDuration(180);
                            sy.setDuration(180);
                            android.animation.AnimatorSet set = new android.animation.AnimatorSet();
                            set.playTogether(a, sx, sy);
                            set.start();
                        }
                    } catch (Exception e) {
                        /* ignore */ }
                    selectAllContainer.setVisibility(View.VISIBLE);
                }
                updateUiForSelectionMode();
            });
        }
        setupFilterUi();
        setupSelectionActionsUi();
        syncDeletionUiFromStore(true);

        originalToolbarTitle = getString(R.string.records_title);

        loadingIndicator = view.findViewById(R.id.loading_indicator);
        loadingProgress = view.findViewById(R.id.loading_progress);
        progressHandler = new Handler(Looper.getMainLooper());
        recyclerView = view.findViewById(R.id.recycler_view_records);
        swipeRefreshLayout = view.findViewById(R.id.swipe_refresh_layout);
        emptyStateContainer = view.findViewById(R.id.empty_state_container);
        fabDeleteSelected = view.findViewById(R.id.fab_delete_selected);
        fabScrollNavigation = view.findViewById(R.id.fab_scroll_navigation);

        setupRecyclerView();
        setupFabListeners();
        mountAssetBanner(view);

        // Setup SwipeRefreshLayout
        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setOnRefreshListener(() -> {
                FLog.d(TAG, "Swipe to refresh — keep list, sync in background");
                // Self-healing scan alongside the refresh (issue #332) — DB-driven,
                // only touches pending rows, then refreshes the banner.
                try {
                    com.fadcam.services.RecordingService.runSelfHealingScan(requireContext(),
                            this::showRepairBannerIfNeeded);
                } catch (Exception e) {
                    FLog.w(TAG, "Self-healing scan on refresh failed", e);
                }

                com.fadcam.utils.VideoStatsCache.invalidateStats(sharedPreferencesManager);

                if (isLoading) {
                    if (swipeRefreshLayout != null) swipeRefreshLayout.setRefreshing(false);
                    return;
                }
                if (videoItems.isEmpty()) {
                    // Nothing on screen yet — fall back to the normal first load.
                    loadRecordsList(true);
                    return;
                }

                // The list is already on screen. Do not block the refresh spinner
                // on a full 7–10s disk walk: start the coalesced delta scan and
                // stop the spinner immediately. The thin progress bar tracks sync.
                // An explicit pull-to-refresh is the user asking for fresh data, so the
                // index must be invalidated first — otherwise isIndexFresh() sees the
                // unchanged directory signature and skips the scan entirely, making the
                // gesture a no-op.
                try {
                    com.fadcam.data.VideoIndexRepository.getInstance(requireContext())
                            .invalidateIndex();
                } catch (Exception e) {
                    FLog.w(TAG, "Swipe refresh: invalidateIndex failed", e);
                }
                if (loadingProgress != null) loadingProgress.setVisibility(View.VISIBLE);
                scheduleRecordsDeltaScan(
                        com.fadcam.data.VideoIndexRepository.getInstance(requireContext()), 0L);
                if (swipeRefreshLayout != null) {
                    swipeRefreshLayout.postDelayed(() -> {
                        if (swipeRefreshLayout != null) swipeRefreshLayout.setRefreshing(false);
                    }, 300);
                }
            });
        } else {
            FLog.e(TAG, "SwipeRefreshLayout is null after findViewById!");
        }

        // --- Initial Data Load ---
        // Load data *after* adapter is set up
        if (videoItems == null || videoItems.isEmpty()) { // videoItems might be retained across config changes
            if (videoItems == null)
                videoItems = new ArrayList<>(); // Ensure list exists

            // -------------- CRITICAL FIX: Only load when fragment is actually visible
            // -----------
            boolean isCurrentlyVisible = false;
            if (getActivity() instanceof com.fadcam.MainActivity) {
                com.fadcam.MainActivity mainActivity = (com.fadcam.MainActivity) getActivity();
                isCurrentlyVisible = mainActivity.getCurrentFragmentPosition() == 1 && isVisible();
            }

            if (!isCurrentlyVisible) {
                int currentPos = -1;
                if (getActivity() instanceof com.fadcam.MainActivity) {
                    currentPos = ((com.fadcam.MainActivity) getActivity()).getCurrentFragmentPosition();
                }
                FLog.d(TAG,
                        "onViewCreated: Fragment not currently visible, deferring load until user navigates here. Fragment position: "
                                + currentPos);
                return; // Don't load anything yet
            }

            FLog.d(TAG, "onViewCreated: Fragment is visible, initiating loadRecordsList.");

            // loadRecordsList() handles everything:
            // - If DB has data → synchronous fast path (~26ms), no skeleton
            // - If DB empty → shows skeleton, runs async SAF scan
            // No need to show skeleton here — it causes a wasteful
            // skeleton→data transition (800ms+ Davey frame drop).

            isInitialLoad = true; // Mark as initial load
            loadRecordsList();
        } else {
            FLog.d(TAG, "onViewCreated: Existing data found (" + videoItems.size() + " items), updating UI visibility.");
            // If data exists (e.g., fragment recreated), ensure source list + active filter are applied.
            if (allLoadedItems.isEmpty()) {
                allLoadedItems.addAll(videoItems);
            }
            applyActiveFilterToUi();
            updateUiVisibility();
        }

        // RecordsFragment -----
        // Apply theme to top bar - header bar background is handled by
        // ?attr/colorTopBar in XML
        // No need to set background color programmatically
        // Apply theme to FABs
        int colorButton = resolveThemeColor(R.attr.colorToggle);
        if (fabDeleteSelected != null) {
            fabDeleteSelected.setBackgroundTintList(android.content.res.ColorStateList.valueOf(colorButton));
            fabDeleteSelected.setIconTint(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
            fabDeleteSelected.setTextColor(android.graphics.Color.WHITE);
        }
        // RecordsFragment -----
        registerRecordingCompleteReceiver();

        // Pending repairs are persisted, so a banner must never depend on a scan
        // finishing after this view exists: a rotation destroys and rebuilds the view
        // while the scan is still running, and its callback then hits a null view.
        showRepairBannerIfNeeded();

        // Fit the filter pill on first layout too, before any data arrives.
        fitFilterPillToChips();
    } // End onViewCreated

    /**
     * Shows the repair-notice banner when an interrupted recording was automatically
     * repaired (issue #332). Only fires when a repair event was actually recorded —
     * i.e. the file conversion genuinely succeeded — so there are no false positives.
     */
    private void showRepairBannerIfNeeded() {
        try {
            if (getView() == null || sharedPreferencesManager == null) return;
            final View banner = getView().findViewById(R.id.records_repair_banner);
            if (banner == null) return;
            final TextView message = getView().findViewById(R.id.text_records_repair_message);
            final View dismiss = getView().findViewById(R.id.btn_dismiss_records_repair);

            java.util.List<String[]> events = sharedPreferencesManager.getRecordingRepairEvents();
            if (events.isEmpty()) {
                banner.setVisibility(View.GONE);
                return;
            }

            final String[] event = events.get(0); // {time, reason, file}
            final long eventId = Long.parseLong(event[0]);
            String file = event[2];
            int slash = file.lastIndexOf('/');
            if (slash >= 0) file = file.substring(slash + 1);
            String msg = "finalize".equals(event[1])
                    ? getString(R.string.records_repair_banner_message_finalize, file)
                    : getString(R.string.records_repair_banner_message_interrupted, file);
            if (message != null) message.setText(msg);
            TextView timeView = getView().findViewById(R.id.text_records_repair_time);
            if (timeView != null) {
                java.util.Date d = new java.util.Date(eventId);
                timeView.setText(android.text.format.DateFormat.getTimeFormat(getContext()).format(d));
            }
            banner.setVisibility(View.VISIBLE);

            if (dismiss != null) {
                dismiss.setOnClickListener(v -> {
                    sharedPreferencesManager.removeRecordingRepairEvent(eventId);
                    banner.setVisibility(View.GONE);
                    showRepairBannerIfNeeded(); // show next event if any
                });
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to show repair banner", e);
        }
    }

    /**
     * Shows a download prompt when the optional video engine is missing.
     *
     * <p>Created reflectively because RecordsFragment is shared with Lite, which does not
     * compile the Full-only asset UI. Lite simply finds no class and shows nothing.
     */
    private void mountAssetBanner(@Nullable android.view.View root) {
        if (root == null) {
            return;
        }
        android.widget.LinearLayout host = root.findViewById(R.id.records_asset_banner);
        if (host == null) {
            return;
        }
        // Reuse the existing banner instead of recreating it. A fresh view starts at -1
        // percent, so a download in flight briefly rendered 0% again on every refresh.
        if (host.getChildCount() > 0) {
            try {
                android.view.View existing = host.getChildAt(0);
                existing.getClass().getMethod("refresh").invoke(existing);
                host.setVisibility(existing.getVisibility() == android.view.View.VISIBLE
                        ? android.view.View.VISIBLE : android.view.View.GONE);
                return;
            } catch (Exception ignored) {
                // Fall through and rebuild once if the cached view cannot refresh.
            }
        }
        host.removeAllViews();
        host.setVisibility(android.view.View.GONE);
        try {
            Class<?> banner = Class.forName("com.fadcam.ui.AssetBanner");
            Class<?> assetClass = Class.forName("com.fadcam.assets.Asset");
            Object ffmpeg = Enum.valueOf((Class) assetClass, "FFMPEG");
            String reason = getString(R.string.assets_reason_records);
            // Records is the one surface where the engine is optional: playback, recording and
            // deletion all work without ffmpeg. Only duration probing, merging and batch export
            // need it, so the notice can be hidden per version.
            Object dismissal = Enum.valueOf(
                    (Class) Class.forName("com.fadcam.ui.AssetBanner$Dismissal"),
                    "REMEMBER_PER_VERSION");
            android.view.View v = (android.view.View) banner
                    .getMethod("create", android.content.Context.class, assetClass,
                            String.class,
                            Class.forName("com.fadcam.ui.AssetBanner$Dismissal"),
                            Class.forName("com.fadcam.ui.AssetBanner$OnDownloadRequested"))
                    .invoke(null, requireContext(), ffmpeg, reason, dismissal, null);
            if (v != null) {
                host.addView(v);
                host.setVisibility(v.getVisibility() == android.view.View.VISIBLE
                        ? android.view.View.VISIBLE : android.view.View.GONE);
                // The banner hides itself once ffmpeg arrives; keep the host in step or an
                // empty gap stays in the header.
                v.addOnLayoutChangeListener((vv, l, t, r, b, ol, ot, or, ob) ->
                        host.setVisibility(vv.getVisibility() == android.view.View.VISIBLE
                                ? android.view.View.VISIBLE : android.view.View.GONE));
            }
        } catch (ClassNotFoundException e) {
            // Lite: no asset UI compiled in. Nothing to show.
        } catch (Exception e) {
            FLog.w("RecordsFragment", "could not mount asset banner: " + e.getMessage());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        FLog.d(TAG, "lifecycle onResume: activeFilter=" + activeFilter + ", loadedItems=" + allLoadedItems.size());
        FLog.i(TAG, "LOG_LIFECYCLE: onResume called.");
        // Self-healing scan (issue #332): repairs any recording left as an
        // unfinalized fMP4, then shows the repair banner. Background thread —
        // DB-driven (only pending rows), never touches live files. Additional
        // triggers are native: Room invalidation fires the scan the instant a
        // new file is indexed (registered once in FadCamApplication).
        try {
            com.fadcam.services.RecordingService.runSelfHealingScan(requireContext(),
                    this::showRepairBannerIfNeeded);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to start self-healing scan", e);
            showRepairBannerIfNeeded();
        }

        // Check if an external event (e.g. Faditor export, FadShot capture) requested a refresh
        boolean needsForceReload = false;
        if (sPendingRefresh) {
            sPendingRefresh = false;
            needsForceReload = true;
            FLog.i(TAG, "onResume: Pending refresh flag set, invalidating index and forcing reload");
            com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
            if (recordsAdapter != null) {
                recordsAdapter.clearCaches();
            }
        }

        // Always update toolbar/menu state
        // Update title text
        if (titleText != null) {
            CharSequence normalTitle = originalToolbarTitle != null ? originalToolbarTitle : getString(R.string.records_title);
            if (titleText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) titleText).animateSlot(normalTitle, 300);
            } else {
                titleText.setText(normalTitle);
            }
            FLog.d(TAG, "Title text updated in onResume.");
        } else {
            FLog.w(TAG, "Could not update title in onResume - titleText is null.");
        }
        if (sharedPreferencesManager == null && getContext() != null) {
            sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
        }
        syncDeletionUiFromStore(true);

        if (recordsAdapter != null && sharedPreferencesManager != null) {
            String currentTheme = sharedPreferencesManager.sharedPreferences
                    .getString(com.fadcam.Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME);
            boolean isSnowVeilTheme = "Snow Veil".equals(currentTheme);
            recordsAdapter.setSnowVeilTheme(isSnowVeilTheme);
            FLog.d(TAG, "onResume: Updated Snow Veil theme flag on adapter: " + isSnowVeilTheme);
        }

        // -----------

        // -------------- CRITICAL FIX: Only load when fragment is actually visible to
        // user -----------
        boolean isCurrentlyVisible = false;
        int currentPos = -1;
        if (getActivity() instanceof com.fadcam.MainActivity) {
            com.fadcam.MainActivity mainActivity = (com.fadcam.MainActivity) getActivity();
            currentPos = mainActivity.getCurrentFragmentPosition();
            isCurrentlyVisible = currentPos == 1 && isVisible();
        }

        if (!isCurrentlyVisible) {
            FLog.d(TAG, "onResume: Fragment not currently visible to user, skipping load. Fragment position: "
                    + currentPos + ", isVisible: " + isVisible());
            return;
        }

        FLog.d(TAG, "onResume: Fragment is visible to user, proceeding with load check");


        // Only reload if we actually need to (no data or cache invalidated)
        boolean hasData = recordsAdapter != null && recordsAdapter.getItemCount() > 0 && !videoItems.isEmpty();
        boolean hasDbIndex = com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).getIndexedCount() > 0;

        if (needsForceReload && !isLoading) {
            FLog.i(TAG, "LOG_REFRESH: Force reload from onResume (pending refresh consumed)");
            loadRecordsList(true);
        } else if (hasData && (hasDbIndex || !videoItems.isEmpty()) && !isLoading) {
            FLog.d(TAG, "onResume: Already have " + videoItems.size() + " videos loaded, skipping duplicate load");
            updateUiVisibility(); // Just update visibility state
        } else if (!isLoading) {
            FLog.i(TAG, "LOG_REFRESH: Loading from onResume - hasData: " + hasData + ", hasDbIndex: " + hasDbIndex);
            loadRecordsList();
        } else {
            FLog.d(TAG, "onResume: Already loading, skipping duplicate request");
        }


        // no-op: view mode toggle is in Records Options side sheet
        // Records tab -----
        requireActivity().invalidateOptionsMenu();
        // Records tab -----
    }

    /**
     * Handle visibility changes from hide/show navigation.
     * With hide/show, onResume is NOT called on tab switches — only onHiddenChanged is.
     * This ensures data refresh and UI updates happen when the tab becomes visible.
     */
    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        FLog.d(TAG, "onHiddenChanged: hidden=" + hidden + ", isResumed=" + isResumed());
        
        if (!hidden && isResumed() && isAdded() && getContext() != null) {
            FLog.d(TAG, "onHiddenChanged: Fragment shown, checking for data refresh");

            boolean pendingRefresh = false;
            // Check pending refresh (e.g., Faditor export)
            if (sPendingRefresh) {
                sPendingRefresh = false;
                pendingRefresh = true;
                FLog.i(TAG, "onHiddenChanged: Pending refresh flag set, invalidating index");
                com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
                if (recordsAdapter != null) {
                    recordsAdapter.clearCaches();
                }
            }
            
            // Update title
            if (titleText != null) {
                CharSequence normalTitle = originalToolbarTitle != null ? originalToolbarTitle : getString(R.string.records_title);
                if (titleText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                    ((com.fadcam.ui.utils.AnimatedTextView) titleText).animateSlot(normalTitle, 300);
                } else {
                    titleText.setText(normalTitle);
                }
            }
            syncDeletionUiFromStore(true);
            
            // Refresh in the background on tab re-entry. Do NOT invalidate the
            // whole index here: that forced the next load down the cold-start
            // path and made every visit block on a full 30s+ disk scan even
            // though the DB already had the list.
            if (!isLoading && recordsAdapter != null && recordsAdapter.getItemCount() > 0) {
                if (pendingRefresh) {
                    FLog.d(TAG, "onHiddenChanged: running reload after pending refresh");
                    loadRecordsList(true);
                } else {
                    FLog.d(TAG, "onHiddenChanged: scheduling background delta scan");
                    scheduleRecordsDeltaScan(
                            com.fadcam.data.VideoIndexRepository.getInstance(requireContext()));
                }
            } else if (!isLoading) {
                FLog.i(TAG, "onHiddenChanged: Need to refresh data");
                loadRecordsList();
            }
        }
    }

    /**
     * Call this method when the fragment becomes visible to the user for the first
     * time
     * or when they navigate back to it. This handles lazy loading.
     */
    public void onFragmentBecameVisible() {
        FLog.d(TAG, "onFragmentBecameVisible: Fragment is now visible to user");
        boolean shouldLoadData = (videoItems == null || videoItems.isEmpty()) && !isLoading;
        FLog.d(TAG, "visibility_event: shouldLoadData=" + shouldLoadData + ", currentCount="
                + (videoItems == null ? 0 : videoItems.size()));

        // Check if we need to load data for the first time
        if ((videoItems == null || videoItems.isEmpty()) && !isLoading) {
            FLog.d(TAG, "onFragmentBecameVisible: No data loaded yet, starting initial load");

            if (videoItems == null) {
                videoItems = new ArrayList<>();
            }

            // loadRecordsList() handles skeleton display internally:
            // - DB has data → synchronous fast path, no skeleton needed
            // - DB empty → shows skeleton, runs async SAF scan
            isInitialLoad = true;
            loadRecordsList();
        } else {
            FLog.d(TAG, "onFragmentBecameVisible: Data already loaded (" + videoItems.size() + " items), re-applying filter");
            applyActiveFilterToUi(); // Sync adapter with videoItems — it was created empty
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        // Reset unlock state when leaving the fragment
        // isUnlocked = false;

        // ... existing code ...
    }

    @Override
    public void onSaveToGalleryStarted(String fileName) {
        if (getContext() == null)
            return; // Check context
        if (progressDialog != null && progressDialog.isShowing()) {
            progressDialog.dismiss(); // Dismiss any previous dialog
        }

        // Check for Snow Veil theme
        String currentTheme = sharedPreferencesManager.sharedPreferences.getString(com.fadcam.Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME);
        boolean isSnowVeilTheme = "Snow Veil".equals(currentTheme);
        int dialogTheme = isSnowVeilTheme ? R.style.ThemeOverlay_FadCam_SnowVeil_Dialog
                : R.style.ThemeOverlay_FadCam_Dialog;

        // Create and show the progress dialog
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(getContext(), dialogTheme);
        LayoutInflater inflater = LayoutInflater.from(getContext());
        View dialogView = inflater.inflate(R.layout.dialog_progress, null);

        TextView progressText = dialogView.findViewById(R.id.progress_text);
        if (progressText != null) {
            progressText.setText(getString(R.string.dialog_saving_file, fileName)); // Indicate which file
            // Set text color based on theme
            progressText.setTextColor(ContextCompat.getColor(requireContext(),
                    isSnowVeilTheme ? android.R.color.black : android.R.color.white));
        }

        builder.setView(dialogView);
        builder.setCancelable(false); // Prevent user from dismissing during save

        progressDialog = builder.create();
        progressDialog.show();
        FLog.d(TAG, "Showing progress dialog for saving: " + fileName);
    }

    @Override
    public void onSaveToGalleryFinished(boolean success, String message, Uri outputUri) {
        // Dismiss the dialog
        if (progressDialog != null && progressDialog.isShowing()) {
            progressDialog.dismiss();
            progressDialog = null; // Clear reference
        }
        FLog.d(TAG, "Save finished. Success: " + success + ", Message: " + message);

        // Show result Toast
        if (getContext() != null) {
            Toast.makeText(getContext(), message, success ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
        }

        // Optional: Refresh the list if needed, e.g., if saving could somehow affect
        // displayed items,
        // though usually not necessary for 'Save to Gallery' which is a copy operation.
        // if (success) { loadRecordsList(); }
    }

    // --- End Implementation of RecordActionListener ---

    // ** In RecordsFragment.java **

    private void setupRecyclerView() {
        FLog.d(TAG, "Setting up RecyclerView...");

        // Initialize view components
        emptyStateContainer = getView().findViewById(R.id.empty_state_container);
        recyclerView = getView().findViewById(R.id.recycler_view_records);
        loadingIndicator = getView().findViewById(R.id.loading_indicator);

        // Apply optimized layout settings
        recyclerView.setItemViewCacheSize(24);
        // The list itself is match_parent; adapter changes never resize the
        // RecyclerView. Treating it as fixed skips whole-layout passes on every
        // data swap (month headers are still allowed — this flag is about the
        // RecyclerView's own size, not item heights).
        recyclerView.setHasFixedSize(true);

        recyclerView.addItemDecoration(itemDecoration = new SpacesItemDecoration(4)); // Default spacing

        // Create RecordsAdapter and setup
        recordsAdapter = new RecordsAdapter(
                getContext(),
                videoItems,
                executorService,
                sharedPreferencesManager,
                this, // OnVideoClickListener
                this, // OnVideoLongClickListener
                this // RecordActionListener
        );

        // Set any theme preferences the adapter needs
        String currentTheme = sharedPreferencesManager.sharedPreferences.getString(
                com.fadcam.Constants.PREF_APP_THEME, com.fadcam.Constants.DEFAULT_APP_THEME);
        recordsAdapter.setSnowVeilTheme("Snow Veil".equals(currentTheme));
        recordsAdapter.setGridSpan(currentGridSpan);
        recordsAdapter.setHideMetadata(sharedPreferencesManager.isRecordsHideMetadataEnabled());

        // Set the layout manager
        setLayoutManager();

        // Set adapter
        recyclerView.setAdapter(recordsAdapter);

        // Card metrics follow the measured cell width, so a width change (rotation, split
        // screen) has to rebind even though the span count did not change.
        recyclerView.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                oldLeft, oldTop, oldRight, oldBottom) -> {
            boolean widthChanged = (right - left) != (oldRight - oldLeft);
            if (!widthChanged || recordsAdapter == null) return;
            recyclerView.post(recordsAdapter::refreshLayoutMetrics);
        });

        // Set up month selection listener
        recordsAdapter.setOnMonthActionListener((monthKey, items) -> {
            if (items == null || items.isEmpty()) return;
            // Enter selection mode if not already
            if (!isInSelectionMode) {
                isInSelectionMode = true;
            }
            // Check if all items in the month are already selected
            boolean allSelected = true;
            for (VideoItem item : items) {
                if (!selectedUris.contains(item.uri)) {
                    allSelected = false;
                    break;
                }
            }
            // Toggle: if all selected → deselect all; otherwise → select all
            for (VideoItem item : items) {
                if (allSelected) {
                    selectedUris.remove(item.uri);
                } else {
                    if (!selectedUris.contains(item.uri)) {
                        selectedUris.add(item.uri);
                    }
                }
            }
            if (selectedUris.isEmpty()) {
                exitSelectionMode();
            } else {
                updateUiForSelectionMode();
                recordsAdapter.setSelectionModeActive(true, selectedUris);
            }
        });

        // Setup fast scroller
        fastScroller = getView().findViewById(R.id.fast_scroller);
        if (fastScroller != null) {
            fastScroller.attachTo(recyclerView);
            fastScroller.setSectionIndexer(position -> recordsAdapter.getSectionText(position));
        }

        // Setup RecyclerView scroll listener for optimized loading
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);
                boolean wasScrolling = isScrolling;

                // Update scrolling state for efficient thumbnail loading
                isScrolling = newState != RecyclerView.SCROLL_STATE_IDLE;
                if (recordsAdapter != null) {
                    recordsAdapter.setScrolling(isScrolling);
                }

                // When scrolling stops, refresh visible items for better quality thumbnails
                if (wasScrolling && !isScrolling) {
                    refreshVisibleItems();
                }

                // Show FAB when user starts scrolling from the top downward; pin until we
                // return to top
                if (isScrolling) {
                    // Will be made visible in onScrolled when necessary
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);

                // direction tracking -----------

                // Track scroll direction based on dy parameter
                if (dy > 0) {
                    isScrollingDown = true; // User is scrolling down
                } else if (dy < 0) {
                    isScrollingDown = false; // User is scrolling up
                }

                // Update navigation FAB based on current scroll position and direction
                updateNavigationFab();

                // Determine whether to show/pin/hide FAB: if user has scrolled down from top
                // (firstVisible>0) and not at end
                RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
                int firstVisible = 0;
                int lastVisibleItemPosition = 0;
                int totalItemCount = 0;
                if (layoutManager instanceof GridLayoutManager) {
                    firstVisible = ((GridLayoutManager) layoutManager).findFirstVisibleItemPosition();
                    lastVisibleItemPosition = ((GridLayoutManager) layoutManager).findLastVisibleItemPosition();
                    totalItemCount = layoutManager.getItemCount();
                } else if (layoutManager instanceof LinearLayoutManager) {
                    firstVisible = ((LinearLayoutManager) layoutManager).findFirstVisibleItemPosition();
                    lastVisibleItemPosition = ((LinearLayoutManager) layoutManager).findLastVisibleItemPosition();
                    totalItemCount = layoutManager.getItemCount();
                }
                if (firstVisible > 0 && lastVisibleItemPosition < totalItemCount - 1) {
                    // Pinned visible
                    showNavigationFab();
                } else {
                    // At top or at end: hide FAB
                    if (fabScrollNavigation != null) {
                        fabScrollNavigation.animate().alpha(0f).setDuration(180)
                                .withEndAction(() -> fabScrollNavigation.setVisibility(View.GONE)).start();
                    }
                }


                // Don't do any loading if we're in selection mode or search mode
                if (isInSelectionMode() || isSearchActive() || isLoading) {
                    return;
                }

                // ...existing code...
            }
        });

        // Make sure spinner is visible during initial load
        if (loadingIndicator != null) {
            loadingIndicator.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Refreshes the thumbnails of currently visible items for better quality
     * when scrolling stops
     */
    private void refreshVisibleItems() {
        if (recyclerView == null || recordsAdapter == null || getContext() == null)
            return;

        RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
        if (layoutManager == null)
            return;

        int firstVisible, lastVisible;
        if (layoutManager instanceof GridLayoutManager) {
            GridLayoutManager gridLayoutManager = (GridLayoutManager) layoutManager;
            firstVisible = gridLayoutManager.findFirstVisibleItemPosition();
            lastVisible = gridLayoutManager.findLastVisibleItemPosition();
        } else {
            LinearLayoutManager linearLayoutManager = (LinearLayoutManager) layoutManager;
            firstVisible = linearLayoutManager.findFirstVisibleItemPosition();
            lastVisible = linearLayoutManager.findLastVisibleItemPosition();
        }

        // Limit the range to valid indices
        if (firstVisible < 0)
            firstVisible = 0;
        if (lastVisible >= recordsAdapter.getItemCount())
            lastVisible = recordsAdapter.getItemCount() - 1;

        // Notify these items to refresh their thumbnails
        if (lastVisible >= firstVisible) {
            recordsAdapter.notifyItemRangeChanged(firstVisible, lastVisible - firstVisible + 1, "refreshThumbnail");
        }
    }

    // --- End Implementation of RecordActionListener ---

    // ** In RecordsFragment.java **

    private void setupFabListeners() {
        FLog.d(TAG, "Setting up FAB listeners.");
        // Ensure FABs are not null before setting listeners
        // removed FAB toggle; use side sheet's View mode row

        if (fabDeleteSelected != null) {
            fabDeleteSelected.setOnClickListener(v -> {
                // *** ADD LOGGING to confirm click registration ***
                FLog.d(TAG, "fabDeleteSelected CLICKED!");
                // Check fragment state and context just before acting
                if (!isAdded() || getContext() == null) {
                    FLog.e(TAG, "fabDeleteSelected clicked but fragment not ready!");
                    return;
                }
                showBatchActionsSheet();
            });
            FLog.d(TAG, "FAB Delete listener set.");
        } else {
            FLog.w(TAG, "fabDeleteSelected is null in setupFabListeners (Might be initially GONE).");
        }

        // -----------

        if (fabScrollNavigation != null) {
            fabScrollNavigation.setOnClickListener(v -> {
                FLog.d(TAG, "fabScrollNavigation CLICKED!");
                if (!isAdded() || getContext() == null || recyclerView == null) {
                    FLog.e(TAG, "fabScrollNavigation clicked but fragment/view not ready!");
                    return;
                }
                handleNavigationFabClick();
            });
            FLog.d(TAG, "FAB Navigation listener set.");
        } else {
            FLog.w(TAG, "fabScrollNavigation is null in setupFabListeners.");
        }

    }

    private void applyGridSpan(int newSpan) {
        vibrate();
        currentGridSpan = newSpan;
        // Persist so the choice survives cold starts.
        try {
            if (sharedPreferencesManager != null) {
                sharedPreferencesManager.setRecordsGridSpan(currentGridSpan);
            }
        } catch (Exception ignored) {}
        // Reuse the existing GridLayoutManager: replacing it detaches every view and throws the
        // scroll position away, which made changing columns jump back to the top.
        RecyclerView.LayoutManager existing = recyclerView != null ? recyclerView.getLayoutManager() : null;
        if (existing instanceof GridLayoutManager) {
            ((GridLayoutManager) existing).setSpanCount(currentGridSpan);
        } else {
            setLayoutManager();
        }
        if (recordsAdapter != null) {
            recordsAdapter.setGridSpan(currentGridSpan);
            // Card metrics depend on the resulting cell width, so every item must rebind.
            recordsAdapter.refreshLayoutMetrics();
        }
        updateFabIcons();
    }

    private void updateFabIcons() {
        /* removed FAB */ }

    // Load records from Internal or SAF based on preference

    // ** In RecordsFragment.java **

    // --- Remove the paging related fields ---
    private static final int PAGE_SIZE = 30; // Number of videos to load per page
    private static final int PRELOAD_DISTANCE = 10; // Number of items to preload ahead
    private boolean isLoadingMore = false;
    private boolean hasMoreItems = true;
    private int currentPage = 0;
    private final List<VideoItem> allLoadedItems = new ArrayList<>();
    private final SparseArray<String> videoItemPositionCache = new SparseArray<>();
    private DebouncedRunnable loadMoreDebouncer;

    // --- Replace with lazy loading related fields ---
    private static final int BATCH_SIZE = 15; // Load items in smaller batches
    private static final int SCROLL_THRESHOLD = 8; // Load more when user is this many items from the end
    private boolean isLoading = false;
    /** True while only the first DB page is painted; totals are not real yet. */
    private boolean firstPagePartial = false;
    private boolean isInitialLoad = true;
    private boolean pendingForcedRealtimeReload = false;
    @Nullable
    private RealtimeMediaInvalidationCoordinator invalidationCoordinator;
    private int totalItems = 0; // Track the total number of items
    private final List<VideoItem> cachedInternalItems = new ArrayList<>(); // Cache internal items
    private final List<VideoItem> cachedSafItems = new ArrayList<>(); // Cache SAF items
    private final List<VideoItem> cachedTempItems = new ArrayList<>(); // Cache temp items

    private static final class SafCandidate {
        final DocumentFile file;
        final VideoItem.Category category;
        final VideoItem.ShotSubtype shotSubtype;
        final VideoItem.CameraSubtype cameraSubtype;
        final VideoItem.FaditorSubtype faditorSubtype;

        SafCandidate(@NonNull DocumentFile file, @NonNull VideoItem.Category category) {
            this(
                    file,
                    category,
                    VideoItem.ShotSubtype.UNKNOWN,
                    VideoItem.CameraSubtype.UNKNOWN,
                    VideoItem.FaditorSubtype.UNKNOWN);
        }

        SafCandidate(
                @NonNull DocumentFile file,
                @NonNull VideoItem.Category category,
                @NonNull VideoItem.ShotSubtype shotSubtype
        ) {
            this(file, category, shotSubtype, VideoItem.CameraSubtype.UNKNOWN, VideoItem.FaditorSubtype.UNKNOWN);
        }

        SafCandidate(
                @NonNull DocumentFile file,
                @NonNull VideoItem.Category category,
                @NonNull VideoItem.ShotSubtype shotSubtype,
                @NonNull VideoItem.CameraSubtype cameraSubtype
        ) {
            this(file, category, shotSubtype, cameraSubtype, VideoItem.FaditorSubtype.UNKNOWN);
        }

        SafCandidate(
                @NonNull DocumentFile file,
                @NonNull VideoItem.Category category,
                @NonNull VideoItem.ShotSubtype shotSubtype,
                @NonNull VideoItem.CameraSubtype cameraSubtype,
                @NonNull VideoItem.FaditorSubtype faditorSubtype
        ) {
            this.file = file;
            this.category = category;
            this.shotSubtype = shotSubtype;
            this.cameraSubtype = cameraSubtype;
            this.faditorSubtype = faditorSubtype;
        }
    }

    // --- Listing Helpers ---

    // Helper to combine lists, avoiding duplicates
    private List<VideoItem> combineVideoLists(List<VideoItem> primary, List<VideoItem> temp) {
        List<VideoItem> combined = new ArrayList<>();
        java.util.Set<Uri> existingUris = new java.util.HashSet<>();

        for (VideoItem item : primary) {
            if (item != null && item.uri != null && existingUris.add(item.uri)) {
                combined.add(item);
            }
        }
        for (VideoItem item : temp) {
            if (item != null && item.uri != null && existingUris.add(item.uri)) {
                combined.add(item);
            }
        }
        return combined;
    }

    private List<VideoItem> getInternalRecordsList() {
        FLog.d(TAG, "LOG_GET_INTERNAL: getInternalRecordsList START.");
        List<VideoItem> items = new ArrayList<>();
        File recordsDir = getContext() != null ? getContext().getExternalFilesDir(null) : null;
        if (recordsDir == null) {
            FLog.e(TAG, "LOG_GET_INTERNAL: Could not get ExternalFilesDir for internal storage.");
            return items;
        }
        
        File baseDir = new File(recordsDir, Constants.RECORDING_DIRECTORY);
        if (!baseDir.exists() || !baseDir.isDirectory()) {
            FLog.i(TAG, "LOG_GET_INTERNAL: Base directory does not exist yet: " + baseDir.getAbsolutePath());
            return items;
        }

        // Preferred folder-based categorization.
        scanCategoryDirectoryInternal(items, new File(baseDir, Constants.RECORDING_SUBDIR_CAMERA), VideoItem.Category.CAMERA);
        // Legacy dual root folder support (mapped under CAMERA category)
        scanCategoryDirectoryInternal(items, new File(baseDir, Constants.RECORDING_SUBDIR_DUAL), VideoItem.Category.CAMERA);
        scanCategoryDirectoryInternal(items, new File(baseDir, Constants.RECORDING_SUBDIR_SCREEN), VideoItem.Category.SCREEN);
        scanCategoryDirectoryInternal(items, new File(baseDir, Constants.RECORDING_SUBDIR_FADITOR), VideoItem.Category.FADITOR);
        scanCategoryDirectoryInternal(items, new File(baseDir, Constants.RECORDING_SUBDIR_STREAM), VideoItem.Category.STREAM);
        scanCategoryDirectoryInternal(items, new File(baseDir, Constants.RECORDING_SUBDIR_SHOT), VideoItem.Category.SHOT);

        // Backward compatibility: include legacy root-level files under FadCam.
        scanLegacyRootInternal(items, baseDir);
        
        FLog.i(TAG, "LOG_GET_INTERNAL: Found " + items.size() + " total internal records. END.");
        return items;
    }
    
    /**
     * Helper method to scan a directory for video files.
     */
    private void scanCategoryDirectoryInternal(List<VideoItem> out, File directory, VideoItem.Category category) {
        FLog.d(TAG, "LOG_GET_INTERNAL: Checking category dir: " + directory.getAbsolutePath() + " (" + category + ")");
        if (!directory.exists() || !directory.isDirectory()) {
            return;
        }
        if (category == VideoItem.Category.SHOT) {
            scanShotDirectoryInternal(out, directory);
            return;
        }
        if (category == VideoItem.Category.CAMERA) {
            scanCameraDirectoryInternal(out, directory);
            return;
        }
        if (category == VideoItem.Category.FADITOR) {
            scanFaditorDirectoryInternal(out, directory);
            return;
        }
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (!file.isFile()) continue;
            VideoItem item = buildVideoItemFromInternalFile(
                    file,
                    category,
                    VideoItem.ShotSubtype.UNKNOWN,
                    VideoItem.CameraSubtype.UNKNOWN,
                    VideoItem.FaditorSubtype.UNKNOWN);
            if (item != null) out.add(item);
        }
    }

    private void scanFaditorDirectoryInternal(@NonNull List<VideoItem> out, @NonNull File faditorRoot) {
        File[] children = faditorRoot.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child == null) continue;
            if (child.isFile()) {
                VideoItem item = buildVideoItemFromInternalFile(
                        child,
                        VideoItem.Category.FADITOR,
                        VideoItem.ShotSubtype.UNKNOWN,
                        VideoItem.CameraSubtype.UNKNOWN,
                        inferFaditorSubtypeFromName(child.getName()));
                if (item != null) out.add(item);
                continue;
            }
            if (!child.isDirectory()) continue;
            VideoItem.FaditorSubtype subtype = inferFaditorSubtypeFromFolder(child.getName());
            File[] nested = child.listFiles();
            if (nested == null) continue;
            for (File nestedFile : nested) {
                if (nestedFile != null && nestedFile.isFile()) {
                    VideoItem item = buildVideoItemFromInternalFile(
                            nestedFile,
                            VideoItem.Category.FADITOR,
                            VideoItem.ShotSubtype.UNKNOWN,
                            VideoItem.CameraSubtype.UNKNOWN,
                            subtype);
                    if (item != null) out.add(item);
                }
            }
        }
    }

    private void scanCameraDirectoryInternal(@NonNull List<VideoItem> out, @NonNull File cameraRoot) {
        File[] children = cameraRoot.listFiles();
        if (children == null) return;

        for (File child : children) {
            if (child == null) continue;
            if (child.isFile()) {
                VideoItem item = buildVideoItemFromInternalFile(
                        child,
                        VideoItem.Category.CAMERA,
                        VideoItem.ShotSubtype.UNKNOWN,
                        inferCameraSubtypeFromName(child.getName()),
                        VideoItem.FaditorSubtype.UNKNOWN);
                if (item != null) out.add(item);
                continue;
            }
            if (!child.isDirectory()) continue;
            VideoItem.CameraSubtype subtype = inferCameraSubtypeFromFolder(child.getName());
            File[] nested = child.listFiles();
            if (nested == null) continue;
            for (File nestedFile : nested) {
                if (nestedFile != null && nestedFile.isFile()) {
                    VideoItem item = buildVideoItemFromInternalFile(
                            nestedFile,
                            VideoItem.Category.CAMERA,
                            VideoItem.ShotSubtype.UNKNOWN,
                            subtype,
                            VideoItem.FaditorSubtype.UNKNOWN);
                    if (item != null) out.add(item);
                }
            }
        }
    }

    private void scanShotDirectoryInternal(@NonNull List<VideoItem> out, @NonNull File shotRoot) {
        File[] children = shotRoot.listFiles();
        if (children == null) return;

        for (File child : children) {
            if (child == null) continue;
            if (child.isFile()) {
                VideoItem item = buildVideoItemFromInternalFile(
                        child,
                        VideoItem.Category.SHOT,
                        inferShotSubtypeFromName(child.getName()),
                        VideoItem.CameraSubtype.UNKNOWN,
                        VideoItem.FaditorSubtype.UNKNOWN);
                if (item != null) out.add(item);
                continue;
            }
            if (!child.isDirectory()) continue;
            VideoItem.ShotSubtype subtype = inferShotSubtypeFromFolder(child.getName());
            File[] nested = child.listFiles();
            if (nested == null) continue;
            for (File nestedFile : nested) {
                if (nestedFile != null && nestedFile.isFile()) {
                    VideoItem item = buildVideoItemFromInternalFile(
                            nestedFile,
                            VideoItem.Category.SHOT,
                            subtype,
                            VideoItem.CameraSubtype.UNKNOWN,
                            VideoItem.FaditorSubtype.UNKNOWN);
                    if (item != null) out.add(item);
                }
            }
        }
    }

    @Nullable
    private VideoItem buildVideoItemFromInternalFile(
            @NonNull File file,
            @NonNull VideoItem.Category category,
            @NonNull VideoItem.ShotSubtype explicitShotSubtype,
            @NonNull VideoItem.CameraSubtype explicitCameraSubtype,
            @NonNull VideoItem.FaditorSubtype explicitFaditorSubtype
    ) {
        String name = file.getName();
        VideoItem.MediaType mediaType = inferMediaTypeFromName(name);
        if (mediaType == null || name.startsWith("temp_")) {
            return null;
        }
        long lastModifiedMeta = file.lastModified();
        long timestampFromFile = Utils.parseTimestampFromFilename(name);
        long finalTimestamp = lastModifiedMeta > 0
                ? lastModifiedMeta
                : (timestampFromFile > 0 ? timestampFromFile : System.currentTimeMillis());
        VideoItem.ShotSubtype shotSubtype = category == VideoItem.Category.SHOT
                ? resolveShotSubtype(explicitShotSubtype, name)
                : VideoItem.ShotSubtype.UNKNOWN;
        VideoItem.CameraSubtype cameraSubtype = category == VideoItem.Category.CAMERA
                ? resolveCameraSubtype(explicitCameraSubtype, name)
                : VideoItem.CameraSubtype.UNKNOWN;
        VideoItem.FaditorSubtype faditorSubtype = category == VideoItem.Category.FADITOR
                ? resolveFaditorSubtype(explicitFaditorSubtype, name)
                : VideoItem.FaditorSubtype.UNKNOWN;
        VideoItem newItem = new VideoItem(
                Uri.fromFile(file),
                name,
                file.length(),
                finalTimestamp,
                category,
                mediaType,
                shotSubtype,
                cameraSubtype,
                faditorSubtype);
        newItem.isNew = Utils.isVideoConsideredNew(finalTimestamp);
        return newItem;
    }

    private void scanLegacyRootInternal(List<VideoItem> out, File baseDir) {
        File[] files = baseDir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (!file.isFile()) {
                continue;
            }
            String name = file.getName();
            VideoItem.MediaType mediaType = inferMediaTypeFromName(name);
            if (mediaType == null || name.startsWith("temp_")) {
                continue;
            }
            VideoItem.Category inferred = inferCategoryFromLegacyName(name);
            long lastModifiedMeta = file.lastModified();
            long timestampFromFile = Utils.parseTimestampFromFilename(name);
            long finalTimestamp = lastModifiedMeta > 0
                    ? lastModifiedMeta
                    : (timestampFromFile > 0 ? timestampFromFile : System.currentTimeMillis());
            VideoItem item = new VideoItem(
                    Uri.fromFile(file),
                    name,
                    file.length(),
                    finalTimestamp,
                    inferred,
                    mediaType,
                    inferred == VideoItem.Category.SHOT
                            ? resolveShotSubtype(VideoItem.ShotSubtype.UNKNOWN, name)
                            : VideoItem.ShotSubtype.UNKNOWN,
                    inferred == VideoItem.Category.CAMERA
                            ? resolveCameraSubtype(VideoItem.CameraSubtype.UNKNOWN, name)
                            : VideoItem.CameraSubtype.UNKNOWN,
                    inferred == VideoItem.Category.FADITOR
                            ? resolveFaditorSubtype(VideoItem.FaditorSubtype.UNKNOWN, name)
                            : VideoItem.FaditorSubtype.UNKNOWN);
            item.isNew = Utils.isVideoConsideredNew(finalTimestamp);
            out.add(item);
        }
    }

    private List<VideoItem> getSafRecordsList(Uri treeUri) {
        return getSafRecordsListProgressive(treeUri, null);
    }

    /**
     * Progressive SAF loading with chunked processing to avoid main thread blocking
     */
    private List<VideoItem> getSafRecordsListProgressive(Uri treeUri, ProgressCallback callback) {
        FLog.d(TAG, "LOG_GET_SAF: getSafRecordsList START for URI: " + treeUri);
        List<VideoItem> safVideoItems = new ArrayList<>();
        if (getContext() == null || treeUri == null) {
            FLog.w(TAG, "LOG_GET_SAF: Context or Tree URI is null, returning empty list.");
            return safVideoItems;
        }

        DocumentFile targetDir = DocumentFile.fromTreeUri(getContext(), treeUri);
        if (targetDir == null || !targetDir.isDirectory() || !targetDir.canRead()) {
            FLog.e(TAG, "LOG_GET_SAF: Cannot access or read from SAF directory: " + treeUri);
            return safVideoItems;
        }
        FLog.d(TAG, "LOG_GET_SAF: SAF Directory " + targetDir.getName() + " is accessible. Listing files.");

        List<SafCandidate> bucketedFiles = new ArrayList<>();
        addSafCategoryFiles(bucketedFiles, targetDir, Constants.RECORDING_SUBDIR_CAMERA, VideoItem.Category.CAMERA);
        // Legacy dual root folder support (mapped under CAMERA category)
        addSafCategoryFiles(bucketedFiles, targetDir, Constants.RECORDING_SUBDIR_DUAL, VideoItem.Category.CAMERA);
        addSafCategoryFiles(bucketedFiles, targetDir, Constants.RECORDING_SUBDIR_SCREEN, VideoItem.Category.SCREEN);
        addSafCategoryFiles(bucketedFiles, targetDir, Constants.RECORDING_SUBDIR_FADITOR, VideoItem.Category.FADITOR);
        addSafCategoryFiles(bucketedFiles, targetDir, Constants.RECORDING_SUBDIR_STREAM, VideoItem.Category.STREAM);
        addSafCategoryFiles(bucketedFiles, targetDir, Constants.RECORDING_SUBDIR_SHOT, VideoItem.Category.SHOT);

        // Backward compatibility: include root files and infer category by filename prefix.
        DocumentFile[] rootFiles = targetDir.listFiles();
        if (rootFiles != null) {
            for (DocumentFile rootFile : rootFiles) {
                if (rootFile == null || !rootFile.isFile()) {
                    continue;
                }
                bucketedFiles.add(new SafCandidate(rootFile, VideoItem.Category.UNKNOWN));
            }
        }

        final int CHUNK_SIZE = 12;
        int totalFiles = bucketedFiles.size();
        for (int i = 0; i < totalFiles; i += CHUNK_SIZE) {
            int endIndex = Math.min(i + CHUNK_SIZE, totalFiles);
            for (int j = i; j < endIndex; j++) {
                SafCandidate candidate = bucketedFiles.get(j);
                addSafMediaItem(
                        safVideoItems,
                        candidate.file,
                        candidate.category,
                        candidate.shotSubtype,
                        candidate.cameraSubtype,
                        candidate.faditorSubtype);
            }
            if (callback != null && !safVideoItems.isEmpty()) {
                int progress = totalFiles == 0 ? 100 : Math.round(((float) endIndex / totalFiles) * 100);
                callback.onProgress(new ArrayList<>(safVideoItems), progress, endIndex < totalFiles);
            }
            if (endIndex < totalFiles) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    FLog.w(TAG, "LOG_GET_SAF: Progressive loading interrupted");
                    break;
                }
            }
        }

        FLog.d(TAG, "LOG_GET_SAF: Found " + safVideoItems.size() + " SAF records. END.");
        return safVideoItems;
    }

    /**
     * Callback interface for progressive loading updates
     */
    public interface ProgressCallback {
        void onProgress(List<VideoItem> currentItems, int progressPercent, boolean hasMore);
    }

    // --- Permission Check ---

    private boolean hasSafPermission(Uri treeUri) {
        Context context = getContext();
        if (context == null || treeUri == null)
            return false;

        try {
            // Check if we still have persistent permission
            List<UriPermission> persistedUris = context.getContentResolver().getPersistedUriPermissions();
            boolean permissionFound = false;
            for (UriPermission uriPermission : persistedUris) {
                if (uriPermission.getUri().equals(treeUri) && uriPermission.isReadPermission()
                        && uriPermission.isWritePermission()) {
                    permissionFound = true;
                    break;
                }
            }

            if (!permissionFound) {
                FLog.w(TAG, "No persisted R/W permission found for URI: " + treeUri);
                return false;
            }

            // Additionally, try a quick read check via DocumentFile
            DocumentFile docDir = DocumentFile.fromTreeUri(context, treeUri);
            if (docDir != null && docDir.canRead()) {
                return true; // Both permission entry exists and basic read check passes
            } else {
                FLog.w(TAG, "Persisted permission found, but DocumentFile check failed (cannot read or null). URI: "
                        + treeUri);
                return false;
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error checking SAF permission for URI: " + treeUri, e);
            return false;
        }
    }

    // --- Click Listeners & Selection ---

    // In RecordsFragment.java

    @Override
    public void onVideoClick(VideoItem videoItem) {
        if (videoItem == null || videoItem.uri == null)
            return;

        if (isInSelectionMode) {
            // Mode ACTIVE: Click toggles selection
            FLog.d(TAG, "Fragment onVideoClick: Toggling selection for " + videoItem.displayName);
            toggleSelection(videoItem.uri); // Toggle the item
        } else {
            // Mode INACTIVE: Click opens media
            FLog.d(TAG, "Fragment onVideoClick: Opening media " + videoItem.displayName);
            String uriString = videoItem.uri.toString();
            sharedPreferencesManager.addOpenedVideoUri(uriString);
            if (recordsAdapter != null) {
                int pos = recordsAdapter.findPositionByUri(videoItem.uri);
                if (pos != -1)
                    recordsAdapter.notifyItemChanged(pos);
            }
            Intent intent = videoItem.mediaType == VideoItem.MediaType.IMAGE
                    ? new Intent(getActivity(), ImageViewerActivity.class)
                    : new Intent(getActivity(), VideoPlayerActivity.class);
            intent.setData(videoItem.uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.putExtra("item_category", videoItem.category.name());
            intent.putExtra("item_display_name", videoItem.displayName);
            try {
                startActivity(intent);
            } catch (Exception e) {
                FLog.e(TAG, "Failed to start player", e);
                Toast.makeText(getContext(), getString(R.string.records_error_opening_media), Toast.LENGTH_SHORT).show();
            }
        }
    }

    // *** NEW: Receiver for Processing Start/End ***
    private BroadcastReceiver processingStateReceiver;
    private boolean isProcessingReceiverRegistered = false;

    private void registerProcessingStateReceivers() {
        if (!isProcessingReceiverRegistered && getContext() != null) {
            processingStateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent != null && intent.getAction() != null) {
                        String uriString = intent.getStringExtra(Constants.EXTRA_PROCESSING_URI_STRING);
                        if (uriString == null) {
                            FLog.w(TAG, "Received processing broadcast without URI.");
                            return;
                        }
                        Uri fileUri = Uri.parse(uriString);
                        boolean changed = false;

                        if (Constants.ACTION_PROCESSING_STARTED.equals(intent.getAction())) {
                            FLog.i(TAG, "Processing started for: " + fileUri);
                            changed = currentlyProcessingUris.add(fileUri);
                        } else if (Constants.ACTION_PROCESSING_FINISHED.equals(intent.getAction())) {
                            FLog.i(TAG, "Processing finished for: " + fileUri);
                            changed = currentlyProcessingUris.remove(fileUri);

                            // Clear our current cache and force a complete refresh of the view
                            if (recordsAdapter != null) {
                                recordsAdapter.clearCaches();
                            }

                            // Force a full refresh of the data
                            currentPage = 0;
                            allLoadedItems.clear();
                            videoItems.clear();

                            // Perform complete data reload from scratch
                            loadRecordsList();

                            // Also update the adapter to ensure the processing indicator is gone
                            if (recordsAdapter != null) {
                                recordsAdapter.updateProcessingUris(currentlyProcessingUris);
                                recordsAdapter.notifyDataSetChanged();
                            }

                            // If using SwipeRefreshLayout, ensure it's not showing refresh state
                            if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                                swipeRefreshLayout.setRefreshing(false);
                            }

                            return; // Exit early, we've handled everything
                        }

                        // If processing started/stopped and the set changed, update adapter state
                        if (changed && recordsAdapter != null) {
                            FLog.d(TAG, "Updating adapter processing state. Processing count: "
                                    + currentlyProcessingUris.size());
                            recordsAdapter.updateProcessingUris(currentlyProcessingUris);
                            // Note: updateProcessingUris in adapter calls notifyDataSetChanged,
                            // which might be slightly inefficient but ensures consistency for now.
                            // A targeted notifyItemChanged would be better if performance becomes an issue.
                        }
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(Constants.ACTION_PROCESSING_STARTED);
            filter.addAction(Constants.ACTION_PROCESSING_FINISHED);
            ContextCompat.registerReceiver(requireContext(), processingStateReceiver, filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            isProcessingReceiverRegistered = true;
            FLog.d(TAG, "Processing state receivers registered.");
        }
    }

    private void unregisterProcessingStateReceivers() {
        if (isProcessingReceiverRegistered && processingStateReceiver != null && getContext() != null) {
            try {
                requireContext().unregisterReceiver(processingStateReceiver);
            } catch (Exception e) {
                /* ignore */}
            isProcessingReceiverRegistered = false;
            FLog.d(TAG, "Processing state receivers unregistered.");
        }
    }

    @Override
    public void onVideoLongClick(VideoItem videoItem, boolean isSelectedIntention) { // isSelectedIntention is less
                                                                                     // relevant here
        if (videoItem == null || videoItem.uri == null)
            return;
        FLog.d(TAG, "Fragment onVideoLongClick: " + videoItem.displayName);

        if (!isInSelectionMode) {
            enterSelectionMode(); // Enter selection mode on the FIRST long press
        }
        // Whether entering or already in, toggle the long-pressed item
        toggleSelection(videoItem.uri);
        vibrate(); // Haptic feedback
    }

    // --- Selection Management ---
    /** Enters selection mode and updates adapter/UI. */
    private void enterSelectionMode() {
        if (isInSelectionMode) return;
        isInSelectionMode = true;
        if (recordsAdapter != null) {
            recordsAdapter.setSelectionModeActive(true, selectedUris);
        }
        updateUiForSelectionMode();
    }

    /** Exits selection mode, clears selections, and updates adapter/UI. */
    private void exitSelectionMode() {
        if (!isInSelectionMode) return;
        isInSelectionMode = false;
        selectedUris.clear();
        if (recordsAdapter != null) {
            recordsAdapter.setSelectionModeActive(false, selectedUris);
        }
        updateUiForSelectionMode();
    }

    /** Toggles a single item's selection state and refreshes adapter/UI. */
    private void toggleSelection(@Nullable Uri uri) {
        if (uri == null) return;
        if (selectedUris.contains(uri)) {
            selectedUris.remove(uri);
        } else {
            selectedUris.add(uri);
        }
        if (recordsAdapter != null) {
            recordsAdapter.setSelectionModeActive(true, selectedUris);
        }
        updateUiForSelectionMode();
    }

    private void confirmDeleteSelected() {
        vibrate();
        if (!isAdded() || getContext() == null || selectedUris.isEmpty()) {
            FLog.w(TAG, "confirmDeleteSelected called but cannot proceed (not attached, context null, or selection empty).");
            return;
        }
        int count = selectedUris.size();
        FLog.d(TAG, "Showing confirm delete bottom sheet for " + count + " items.");

        // Title reflects count; helper contains the previous note text.
        String title = getResources().getString(R.string.dialog_multi_video_del_title) + " (" + count + ")";
        String helper = getResources().getString(R.string.dialog_multi_video_del_note);

        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newConfirm(
                title,
                getString(R.string.dialog_multi_video_del_yes),
                getString(R.string.dialog_multi_video_del_no),
                R.drawable.ic_delete
        ).withHelperText(helper);

        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override public void onImportConfirmed(org.json.JSONObject json) { /* not used */ }
            @Override public void onResetConfirmed() {
                deleteSelectedVideos();
            }
        });
        sheet.show(getParentFragmentManager(), "delete_multi_confirm_sheet");
    }

    // --- UI Updates ---
    /** Calculates total size of selected items */
    private String getSelectedItemsSizeText() {
        long totalBytes = 0;
        for (Uri selectedUri : selectedUris) {
            for (VideoItem item : videoItems) {
                if (item.uri.equals(selectedUri)) {
                    totalBytes += item.size;
                    break;
                }
            }
        }
        return formatFileSize(totalBytes);
    }

    /** Format file size helper */
    private String formatFileSize(long bytes) {
        if (bytes < 1024)
            return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp - 1);
        return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }

    /** Updates Title, FABs based on whether selection mode is active */
    private void updateUiForSelectionMode() {
        if (!isAdded() || titleText == null || getActivity() == null) {
            FLog.w(TAG, "Cannot update selection UI - not ready");
            return;
        }

        if (isInSelectionMode) {
            int count = selectedUris.size();
            String sizeText = count > 0 ? " • " + getSelectedItemsSizeText() : "";
            String newTitle = count > 0 ? count + " selected" + sizeText : "Select items";
            if (titleText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) titleText).animateSlot(newTitle, 300);
            } else {
                titleText.setText(newTitle);
            }
            showBatchFabAnimated();
            if (filterChecklistButton != null) {
                filterChecklistButton.setTextColor(resolveThemeColor(R.attr.colorToggle));
            }
            // FAB removed
            // Show left-side close button and hide more-options
            if (closeButton != null) {
                closeButton.setVisibility(View.VISIBLE);
                closeButton.setImageResource(R.drawable.ic_close);
                closeButton.setContentDescription(getString(R.string.universal_close));
            }
            if (menuButton != null) {
                menuButton.setVisibility(View.GONE);
            }
            if (selectAllContainer != null) {
                selectAllContainer.setVisibility(View.GONE);
            }
        } else {
            CharSequence normalTitle = originalToolbarTitle != null ? originalToolbarTitle : getString(R.string.records_title);
            if (titleText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) titleText).animateSlot(normalTitle, 300);
            } else {
                titleText.setText(normalTitle);
            }
            hideBatchFabAnimated();
            if (filterChecklistButton != null) {
                filterChecklistButton.setTextColor(0xFF666666);
            }
            // FAB removed
            // Restore more-options icon and hide close button
            if (menuButton != null) {
                menuButton.setVisibility(View.VISIBLE);
                menuButton.setImageResource(R.drawable.ic_two_line_hamburger);
                menuButton.setOnClickListener(v -> showRecordsSidebar());
                menuButton.setContentDescription(getString(R.string.more_options));
            }
            if (closeButton != null) {
                closeButton.setVisibility(View.GONE);
            }
            if (selectAllContainer != null) {
                selectAllContainer.setVisibility(View.GONE);
            }
        }
        updateSelectionActionRow();
        // Refresh the options menu (to show/hide "More Options")
        if (getActivity() != null) {
            getActivity().invalidateOptionsMenu();
        }
    }

    private void showBatchFabAnimated() {
        if (fabDeleteSelected == null) return;
        if (fabDeleteSelected.getVisibility() == View.VISIBLE && fabDeleteSelected.getAlpha() >= 0.99f) {
            return;
        }
        fabDeleteSelected.setVisibility(View.VISIBLE);
        fabDeleteSelected.setAlpha(0f);
        fabDeleteSelected.setScaleX(0.88f);
        fabDeleteSelected.setScaleY(0.88f);
        fabDeleteSelected.setTranslationY(dpToPx(16));
        fabDeleteSelected.extend();
        fabDeleteSelected.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
        fabDeleteSelected.postDelayed(() -> {
            if (fabDeleteSelected != null && fabDeleteSelected.getVisibility() == View.VISIBLE) {
                fabDeleteSelected.shrink();
            }
        }, 1300L);
    }

    private void hideBatchFabAnimated() {
        if (fabDeleteSelected == null) return;
        if (fabDeleteSelected.getVisibility() != View.VISIBLE) return;
        fabDeleteSelected.extend();
        fabDeleteSelected.animate()
                .alpha(0f)
                .scaleX(0.9f)
                .scaleY(0.9f)
                .translationY(dpToPx(14))
                .setDuration(170)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    if (fabDeleteSelected != null) {
                        fabDeleteSelected.setVisibility(View.GONE);
                        fabDeleteSelected.setAlpha(1f);
                        fabDeleteSelected.setScaleX(1f);
                        fabDeleteSelected.setScaleY(1f);
                        fabDeleteSelected.setTranslationY(0f);
                    }
                })
                .start();
    }

    private void setupFilterUi() {
        styleFilterChips();
        if (com.fadcam.BuildConfig.LITE_EDITION) {
            // Lite has no FadRec, Faditor, streaming or mini-apps recordings
            if (chipFilterScreen != null) chipFilterScreen.setVisibility(View.GONE);
            if (chipFilterFaditor != null) chipFilterFaditor.setVisibility(View.GONE);
            if (chipFilterStream != null) chipFilterStream.setVisibility(View.GONE);
            if (chipFilterMiniApps != null) chipFilterMiniApps.setVisibility(View.GONE);
            // FadRec is absent from Lite, so its shot sub-chip has nothing to filter.
            if (chipShotFadrec != null) chipShotFadrec.setVisibility(View.GONE);
        }
        if (chipFilterAll != null) {
            chipFilterAll.setOnClickListener(v -> setActiveFilter(VideoItem.Category.ALL));
        }
        if (chipFilterCamera != null) {
            chipFilterCamera.setOnClickListener(v -> setActiveFilter(VideoItem.Category.CAMERA));
        }
        if (chipFilterScreen != null) {
            chipFilterScreen.setOnClickListener(v -> setActiveFilter(VideoItem.Category.SCREEN));
        }
        if (chipFilterFaditor != null) {
            chipFilterFaditor.setOnClickListener(v -> setActiveFilter(VideoItem.Category.FADITOR));
        }
        if (chipFilterStream != null) {
            chipFilterStream.setOnClickListener(v -> setActiveFilter(VideoItem.Category.STREAM));
        }
        if (chipFilterShot != null) {
            chipFilterShot.setOnClickListener(v -> setActiveFilter(VideoItem.Category.SHOT));
        }
        if (chipFilterMiniApps != null) {
            chipFilterMiniApps.setOnClickListener(v -> setActiveFilter(VideoItem.Category.MINIAPPS));
        }
        if (chipCameraAll != null) {
            chipCameraAll.setOnClickListener(v -> setActiveCameraSubtype(VideoItem.CameraSubtype.ALL));
        }
        if (chipCameraBack != null) {
            chipCameraBack.setOnClickListener(v -> setActiveCameraSubtype(VideoItem.CameraSubtype.BACK));
        }
        if (chipCameraFront != null) {
            chipCameraFront.setOnClickListener(v -> setActiveCameraSubtype(VideoItem.CameraSubtype.FRONT));
        }
        if (chipCameraDual != null) {
            chipCameraDual.setOnClickListener(v -> setActiveCameraSubtype(VideoItem.CameraSubtype.DUAL));
        }
        if (chipFaditorAll != null) {
            chipFaditorAll.setOnClickListener(v -> setActiveFaditorSubtype(VideoItem.FaditorSubtype.ALL));
        }
        if (chipFaditorConverted != null) {
            chipFaditorConverted.setOnClickListener(v -> setActiveFaditorSubtype(VideoItem.FaditorSubtype.CONVERTED));
        }
        if (chipFaditorMerge != null) {
            chipFaditorMerge.setOnClickListener(v -> setActiveFaditorSubtype(VideoItem.FaditorSubtype.MERGE));
        }
        if (chipShotAll != null) {
            chipShotAll.setOnClickListener(v -> setActiveShotSubtype(VideoItem.ShotSubtype.ALL));
        }
        if (chipShotBack != null) {
            chipShotBack.setOnClickListener(v -> setActiveShotSubtype(VideoItem.ShotSubtype.BACK));
        }
        if (chipShotSelfie != null) {
            chipShotSelfie.setOnClickListener(v -> setActiveShotSubtype(VideoItem.ShotSubtype.SELFIE));
        }
        if (chipShotFadrec != null) {
            chipShotFadrec.setOnClickListener(v -> setActiveShotSubtype(VideoItem.ShotSubtype.FADREC));
        }
        if (chipMiniAppsAll != null) {
            chipMiniAppsAll.setOnClickListener(v -> setActiveMiniAppsSubtype(null));
        }
        if (chipMiniAppsQR != null) {
            chipMiniAppsQR.setOnClickListener(v -> setActiveMiniAppsSubtype("QR"));
        }
        if (filterChecklistButton != null) {
            filterChecklistButton.setOnClickListener(v -> {
                if (isInSelectionMode) {
                    exitSelectionMode();
                } else {
                    enterSelectionMode();
                }
            });
        }
        updateFilterChipLabels();
        updateFilterChipUi();
        updateCameraFilterRowVisibility();
        updateCameraFilterChipLabels();
        updateCameraFilterChipUi();
        updateFaditorFilterRowVisibility();
        updateFaditorFilterChipLabels();
        updateFaditorFilterChipUi();
        updateShotFilterRowVisibility();
        updateShotFilterChipLabels();
        updateShotFilterChipUi();
        updateMiniAppsFilterRowVisibility();
        updateMiniAppsFilterChipLabels();
        updateMiniAppsFilterChipUi();
        updateFilterHelperText();
    }

    private void setupSelectionActionsUi() {
        if (btnActionSelectAll != null) {
            btnActionSelectAll.setOnClickListener(v -> toggleSelectAllVisibleItems());
        }
        if (btnActionBatchSave != null) {
            btnActionBatchSave.setOnClickListener(v -> Toast.makeText(requireContext(),
                    getString(R.string.records_batch_coming_soon), Toast.LENGTH_SHORT).show());
        }
        if (btnActionBatchFaditor != null) {
            btnActionBatchFaditor.setOnClickListener(v -> Toast.makeText(requireContext(),
                    getString(R.string.records_batch_coming_soon), Toast.LENGTH_SHORT).show());
        }
        if (btnActionBatchDelete != null) {
            btnActionBatchDelete.setOnClickListener(v -> {
                if (selectedUris.isEmpty()) {
                    Toast.makeText(requireContext(), getString(R.string.records_batch_select_items_first), Toast.LENGTH_SHORT)
                            .show();
                    return;
                }
                confirmDeleteSelected();
            });
        }
        updateSelectionActionRow();
    }

    private void setActiveFilter(@NonNull VideoItem.Category filter) {
        if (activeFilter == filter) return;
        activeFilter = filter;
        if (activeFilter != VideoItem.Category.CAMERA) {
            activeCameraSubtype = VideoItem.CameraSubtype.ALL;
        }
        if (activeFilter != VideoItem.Category.FADITOR) {
            activeFaditorSubtype = VideoItem.FaditorSubtype.ALL;
        }
        if (activeFilter != VideoItem.Category.SHOT) {
            activeShotSubtype = VideoItem.ShotSubtype.ALL;
        }
        // Prevent hidden selections when the visible set changes.
        if (isInSelectionMode) {
            exitSelectionMode();
        }
        applyActiveFilterToUi();
    }

    private void setActiveCameraSubtype(@NonNull VideoItem.CameraSubtype cameraSubtype) {
        if (activeCameraSubtype == cameraSubtype) return;
        activeCameraSubtype = cameraSubtype;
        if (isInSelectionMode) {
            exitSelectionMode();
        }
        applyActiveFilterToUi();
    }

    private void setActiveMiniAppsSubtype(@Nullable String subtype) {
        if (Objects.equals(activeMiniAppsSubtype, subtype)) return;
        activeMiniAppsSubtype = subtype;
        if (isInSelectionMode) exitSelectionMode();
        applyActiveFilterToUi();
    }

    private void setActiveShotSubtype(@NonNull VideoItem.ShotSubtype shotSubtype) {
        if (activeShotSubtype == shotSubtype) return;
        activeShotSubtype = shotSubtype;
        if (isInSelectionMode) {
            exitSelectionMode();
        }
        applyActiveFilterToUi();
    }

    private void setActiveFaditorSubtype(@NonNull VideoItem.FaditorSubtype faditorSubtype) {
        if (activeFaditorSubtype == faditorSubtype) return;
        activeFaditorSubtype = faditorSubtype;
        if (isInSelectionMode) {
            exitSelectionMode();
        }
        applyActiveFilterToUi();
    }

    private void applyActiveFilterToUi() {
        List<VideoItem> filteredItems = new ArrayList<>();
        for (VideoItem item : allLoadedItems) {
            if (activeFilter == VideoItem.Category.ALL || item.category == activeFilter) {
                if (activeFilter == VideoItem.Category.CAMERA && !matchesCameraSubtype(item, activeCameraSubtype)) {
                    continue;
                }
                if (activeFilter == VideoItem.Category.FADITOR && !matchesFaditorSubtype(item, activeFaditorSubtype)) {
                    continue;
                }
                if (activeFilter == VideoItem.Category.SHOT && !matchesShotSubtype(item, activeShotSubtype)) {
                    continue;
                }
                if (activeFilter == VideoItem.Category.MINIAPPS && "QR".equals(activeMiniAppsSubtype)
                        && !item.uri.toString().contains("QRScanner")) {
                    continue;
                }
                filteredItems.add(item);
            }
        }
        // Re-applying the same filter on tab re-entry should not tear down and
        // rebind the whole adapter (with 30k items that is a visible hitch).
        // Ask the ADAPTER what it is showing rather than comparing against
        // videoItems: callers used to prune videoItems before calling this, which
        // made the two lists agree by construction and silently skipped rebinds
        // that were genuinely needed (deleted rows lingered on screen).
        // isDisplaying() is O(n) with no allocation and is the only reliable
        // source of truth, because the adapter owns the copy bound to the view.
        boolean sameItems = recordsAdapter != null
                && recordsAdapter.isDisplaying(filteredItems);
        if (!sameItems) {
            videoItems.clear();
            videoItems.addAll(filteredItems);
            if (recordsAdapter != null) {
                recordsAdapter.updateRecords(videoItems);
            }
        }
        updateFilterChipLabels();
        updateFilterChipUi();
        updateCameraFilterRowVisibility();
        updateCameraFilterChipLabels();
        updateCameraFilterChipUi();
        updateFaditorFilterRowVisibility();
        updateFaditorFilterChipLabels();
        updateFaditorFilterChipUi();
        updateShotFilterRowVisibility();
        updateShotFilterChipLabels();
        updateShotFilterChipUi();
        updateMiniAppsFilterRowVisibility();
        updateMiniAppsFilterChipLabels();
        updateMiniAppsFilterChipUi();
        updateFilterHelperText();
        updateUiVisibility();
        updateSelectionActionRow();
    }

    private void updateFilterChipUi() {
        if (chipFilterAll != null) chipFilterAll.setChecked(activeFilter == VideoItem.Category.ALL);
        if (chipFilterCamera != null) chipFilterCamera.setChecked(activeFilter == VideoItem.Category.CAMERA);
        if (chipFilterScreen != null) chipFilterScreen.setChecked(activeFilter == VideoItem.Category.SCREEN);
        if (chipFilterFaditor != null) chipFilterFaditor.setChecked(activeFilter == VideoItem.Category.FADITOR);
        if (chipFilterStream != null) chipFilterStream.setChecked(activeFilter == VideoItem.Category.STREAM);
        if (chipFilterShot != null) chipFilterShot.setChecked(activeFilter == VideoItem.Category.SHOT);
        if (chipFilterMiniApps != null) chipFilterMiniApps.setChecked(activeFilter == VideoItem.Category.MINIAPPS);
    }

    private void updateCameraFilterRowVisibility() {
        if (cameraFilterRow == null) return;
        
        boolean shouldShow = activeFilter == VideoItem.Category.CAMERA;
        boolean isCurrentlyVisible = cameraFilterRow.getVisibility() == View.VISIBLE;
        
        if (shouldShow && !isCurrentlyVisible) {
            // Show with fluid amoeba-like animation
            cameraFilterRow.setVisibility(View.VISIBLE);
            cameraFilterRow.setAlpha(0f);
            cameraFilterRow.setScaleY(0.3f);
            cameraFilterRow.setTranslationY(-20f);
            
            cameraFilterRow.animate()
                .alpha(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f))
                .start();
        } else if (!shouldShow && isCurrentlyVisible) {
            // Hide with smooth collapse animation - completes fully before hiding
            cameraFilterRow.animate()
                .alpha(0f)
                .scaleY(0f)
                .translationY(-30f)
                .setDuration(250)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    cameraFilterRow.setVisibility(View.GONE);
                    // Reset for next animation
                    cameraFilterRow.setScaleY(0.3f);
                    cameraFilterRow.setTranslationY(-20f);
                })
                .start();
        }
    }

    private void updateFaditorFilterRowVisibility() {
        if (faditorFilterRow == null) return;
        
        boolean shouldShow = activeFilter == VideoItem.Category.FADITOR;
        boolean isCurrentlyVisible = faditorFilterRow.getVisibility() == View.VISIBLE;
        
        if (shouldShow && !isCurrentlyVisible) {
            // Show with fluid amoeba-like animation
            faditorFilterRow.setVisibility(View.VISIBLE);
            faditorFilterRow.setAlpha(0f);
            faditorFilterRow.setScaleY(0.3f);
            faditorFilterRow.setTranslationY(-20f);
            
            faditorFilterRow.animate()
                .alpha(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f))
                .start();
        } else if (!shouldShow && isCurrentlyVisible) {
            // Hide with smooth collapse animation - completes fully before hiding
            faditorFilterRow.animate()
                .alpha(0f)
                .scaleY(0f)
                .translationY(-30f)
                .setDuration(250)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    faditorFilterRow.setVisibility(View.GONE);
                    // Reset for next animation
                    faditorFilterRow.setScaleY(0.3f);
                    faditorFilterRow.setTranslationY(-20f);
                })
                .start();
        }
    }

    private void updateCameraFilterChipUi() {
        if (chipCameraAll != null) chipCameraAll.setChecked(activeCameraSubtype == VideoItem.CameraSubtype.ALL);
        if (chipCameraBack != null) chipCameraBack.setChecked(activeCameraSubtype == VideoItem.CameraSubtype.BACK);
        if (chipCameraFront != null) chipCameraFront.setChecked(activeCameraSubtype == VideoItem.CameraSubtype.FRONT);
        if (chipCameraDual != null) chipCameraDual.setChecked(activeCameraSubtype == VideoItem.CameraSubtype.DUAL);
    }

    private boolean matchesCameraSubtype(@NonNull VideoItem item, @NonNull VideoItem.CameraSubtype filterSubtype) {
        if (item.category != VideoItem.Category.CAMERA && item.category != VideoItem.Category.DUAL) return false;
        if (filterSubtype == VideoItem.CameraSubtype.ALL) return true;
        VideoItem.CameraSubtype itemSubtype = item.cameraSubtype == null
                ? VideoItem.CameraSubtype.UNKNOWN
                : item.cameraSubtype;
        if (itemSubtype == VideoItem.CameraSubtype.UNKNOWN) {
            itemSubtype = VideoItem.CameraSubtype.BACK;
        }
        return itemSubtype == filterSubtype;
    }

    private void updateFaditorFilterChipUi() {
        if (chipFaditorAll != null) chipFaditorAll.setChecked(activeFaditorSubtype == VideoItem.FaditorSubtype.ALL);
        if (chipFaditorConverted != null)
            chipFaditorConverted.setChecked(activeFaditorSubtype == VideoItem.FaditorSubtype.CONVERTED);
        if (chipFaditorMerge != null) chipFaditorMerge.setChecked(activeFaditorSubtype == VideoItem.FaditorSubtype.MERGE);
    }

    private boolean matchesFaditorSubtype(@NonNull VideoItem item, @NonNull VideoItem.FaditorSubtype filterSubtype) {
        if (item.category != VideoItem.Category.FADITOR) return false;
        if (filterSubtype == VideoItem.FaditorSubtype.ALL) return true;
        VideoItem.FaditorSubtype itemSubtype = item.faditorSubtype == null
                ? VideoItem.FaditorSubtype.UNKNOWN
                : item.faditorSubtype;
        if (itemSubtype == VideoItem.FaditorSubtype.UNKNOWN) {
            itemSubtype = VideoItem.FaditorSubtype.OTHER;
        }
        return itemSubtype == filterSubtype;
    }

    private void updateShotFilterRowVisibility() {
        if (shotFilterRow == null) return;
        
        boolean shouldShow = activeFilter == VideoItem.Category.SHOT;
        boolean isCurrentlyVisible = shotFilterRow.getVisibility() == View.VISIBLE;
        
        if (shouldShow && !isCurrentlyVisible) {
            // Show with fluid amoeba-like animation
            shotFilterRow.setVisibility(View.VISIBLE);
            shotFilterRow.setAlpha(0f);
            shotFilterRow.setScaleY(0.3f);
            shotFilterRow.setTranslationY(-20f);
            
            shotFilterRow.animate()
                .alpha(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f))
                .start();
        } else if (!shouldShow && isCurrentlyVisible) {
            // Hide with smooth collapse animation - completes fully before hiding
            shotFilterRow.animate()
                .alpha(0f)
                .scaleY(0f)
                .translationY(-30f)
                .setDuration(250)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    shotFilterRow.setVisibility(View.GONE);
                    // Reset for next animation
                    shotFilterRow.setScaleY(0.3f);
                    shotFilterRow.setTranslationY(-20f);
                })
                .start();
        }
    }

    private void updateShotFilterChipUi() {
        if (chipShotAll != null) chipShotAll.setChecked(activeShotSubtype == VideoItem.ShotSubtype.ALL);
        if (chipShotBack != null) chipShotBack.setChecked(activeShotSubtype == VideoItem.ShotSubtype.BACK);
        if (chipShotSelfie != null) chipShotSelfie.setChecked(activeShotSubtype == VideoItem.ShotSubtype.SELFIE);
        if (chipShotFadrec != null) chipShotFadrec.setChecked(activeShotSubtype == VideoItem.ShotSubtype.FADREC);
    }

    private void updateMiniAppsFilterRowVisibility() {
        if (miniappsFilterRow == null) return;
        boolean shouldShow = activeFilter == VideoItem.Category.MINIAPPS;
        if (shouldShow) {
            miniappsFilterRow.setVisibility(View.VISIBLE);
            miniappsFilterRow.setAlpha(0f); miniappsFilterRow.setScaleY(0.3f); miniappsFilterRow.setTranslationY(-20f);
            miniappsFilterRow.animate().alpha(1f).scaleY(1f).translationY(0f).setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f)).start();
        } else {
            miniappsFilterRow.setVisibility(View.GONE);
        }
    }

    private void updateMiniAppsFilterChipUi() {
        if (chipMiniAppsAll != null) chipMiniAppsAll.setChecked(activeMiniAppsSubtype == null);
        if (chipMiniAppsQR != null) chipMiniAppsQR.setChecked("QR".equals(activeMiniAppsSubtype));
    }

    private void updateMiniAppsFilterChipLabels() {
        int all = getMiniAppsSubtypeCount(null);
        int qr = getMiniAppsSubtypeCount("QR");
        setChipLabelWithCount(chipMiniAppsAll, R.string.records_filter_miniapps_all, all);
        if (chipMiniAppsQR != null) {
            chipMiniAppsQR.animateSlot(makeChipLabel("QR", qr), 300);
        }
    }

    private int getMiniAppsSubtypeCount(@Nullable String subtype) {
        int count = 0;
        for (VideoItem item : allLoadedItems) {
            if (item.category != VideoItem.Category.MINIAPPS) continue;
            if (subtype == null) {
                count++;
            } else if ("QR".equals(subtype) && item.uri.toString().contains("QRScanner")) {
                count++;
            }
        }
        return count;
    }

    private boolean matchesShotSubtype(@NonNull VideoItem item, @NonNull VideoItem.ShotSubtype filterSubtype) {
        if (item.category != VideoItem.Category.SHOT) return false;
        if (filterSubtype == VideoItem.ShotSubtype.ALL) return true;
        VideoItem.ShotSubtype itemSubtype = item.shotSubtype == null
                ? VideoItem.ShotSubtype.UNKNOWN
                : item.shotSubtype;
        if (itemSubtype == VideoItem.ShotSubtype.UNKNOWN) {
            itemSubtype = VideoItem.ShotSubtype.BACK; // legacy fallback
        }
        return itemSubtype == filterSubtype;
    }

    private void styleFilterChips() {
        applyChipIcon(chipFilterAll, R.drawable.ic_list);
        applyChipIcon(chipFilterCamera, R.drawable.ic_chip_videocam);
        applyChipIcon(chipFilterScreen, R.drawable.screen_recorder);
        applyChipIcon(chipFilterFaditor, R.drawable.ic_edit_cut);
        applyChipIcon(chipFilterStream, R.drawable.ic_wifi);
        applyChipIcon(chipFilterShot, R.drawable.ic_chip_add_a_photo);
        applyChipIcon(chipFilterMiniApps, R.drawable.ic_settings);
        applyChipIcon(chipCameraAll, R.drawable.ic_list);
        applyChipIcon(chipCameraBack, R.drawable.ic_chip_video_camera_back);
        applyChipIcon(chipCameraFront, R.drawable.ic_chip_video_camera_front);
        applyChipIcon(chipCameraDual, R.drawable.ic_chip_switch_camera);
        applyChipIcon(chipFaditorAll, R.drawable.ic_list);
        applyChipIcon(chipFaditorConverted, R.drawable.ic_update);
        applyChipIcon(chipFaditorMerge, R.drawable.ic_split_file);
        applyChipIcon(chipMiniAppsAll, R.drawable.ic_list);
        applyChipIcon(chipMiniAppsQR, R.drawable.ic_settings);
        applyChipIcon(chipShotAll, R.drawable.ic_list);
        applyChipIcon(chipShotBack, R.drawable.ic_chip_photo_camera);
        applyChipIcon(chipShotSelfie, R.drawable.ic_chip_photo_camera_front);
        applyChipIcon(chipShotFadrec, R.drawable.ic_chip_mobile_camera);
        styleFilterChip(chipFilterAll);
        styleFilterChip(chipFilterCamera);
        styleFilterChip(chipFilterScreen);
        styleFilterChip(chipFilterFaditor);
        styleFilterChip(chipFilterStream);
        styleFilterChip(chipFilterShot);
        styleFilterChip(chipFilterMiniApps);
        styleFilterChip(chipCameraAll);
        styleFilterChip(chipCameraBack);
        styleFilterChip(chipCameraFront);
        styleFilterChip(chipCameraDual);
        styleFilterChip(chipFaditorAll);
        styleFilterChip(chipFaditorConverted);
        styleFilterChip(chipFaditorMerge);
        styleFilterChip(chipMiniAppsAll);
        styleFilterChip(chipMiniAppsQR);
        styleFilterChip(chipShotAll);
        styleFilterChip(chipShotBack);
        styleFilterChip(chipShotSelfie);
        styleFilterChip(chipShotFadrec);
    }

    private void applyChipIcon(@Nullable Chip chip, int drawableRes) {
        if (chip == null) return;
        chip.setChipIconResource(drawableRes);
        chip.setChipIconVisible(true);
        chip.setIconStartPadding(dpToPx(2));
        chip.setChipIconSize(dpToPx(16));
    }

    private void styleFilterChip(@Nullable Chip chip) {
        if (chip == null || getContext() == null) return;
        int checkedBg = resolveThemeColor(R.attr.colorButton);
        int uncheckedBg = androidx.core.graphics.ColorUtils.setAlphaComponent(checkedBg, 77);
        int checkedText = isDarkColor(checkedBg) ? Color.WHITE : Color.BLACK;
        int uncheckedText = Color.WHITE;
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        chip.setChipBackgroundColor(new ColorStateList(states, new int[]{checkedBg, uncheckedBg}));
        chip.setTextColor(new ColorStateList(states, new int[]{checkedText, uncheckedText}));
        chip.setChipIconTint(new ColorStateList(states, new int[]{checkedText, uncheckedText}));
        chip.setChipStrokeWidth(0f);
        chip.setEnsureMinTouchTargetSize(false);
    }

    private boolean isDarkColor(int color) {
        double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255;
        return luminance < 0.55;
    }

    private float dpToPx(int dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    private int getCategoryCount(@NonNull VideoItem.Category category) {
        if (category == VideoItem.Category.ALL) return allLoadedItems.size();
        int count = 0;
        for (VideoItem item : allLoadedItems) {
            if (category == VideoItem.Category.CAMERA) {
                if (item.category == VideoItem.Category.CAMERA || item.category == VideoItem.Category.DUAL) {
                    count++;
                }
            } else if (item.category == category) {
                count++;
            }
        }
        return count;
    }

    private void updateFilterChipLabels() {
        int all = getCategoryCount(VideoItem.Category.ALL);
        int camera = getCategoryCount(VideoItem.Category.CAMERA);
        int screen = getCategoryCount(VideoItem.Category.SCREEN);
        int faditor = getCategoryCount(VideoItem.Category.FADITOR);
        int stream = getCategoryCount(VideoItem.Category.STREAM);
        int shot = getCategoryCount(VideoItem.Category.SHOT);
        int miniapps = getCategoryCount(VideoItem.Category.MINIAPPS);

        setChipLabelWithCount(chipFilterAll, R.string.records_filter_all, all);
        setChipLabelWithCount(chipFilterCamera, R.string.records_filter_camera, camera);
        setChipLabelWithCount(chipFilterScreen, R.string.records_filter_screen, screen);
        setChipLabelWithCount(chipFilterFaditor, R.string.records_filter_faditor, faditor);
        setChipLabelWithCount(chipFilterStream, R.string.records_filter_stream, stream);
        setChipLabelWithCount(chipFilterShot, R.string.records_filter_shot, shot);
        if (chipFilterMiniApps != null) {
            chipFilterMiniApps.animateSlot(makeChipLabel("Mini Apps", miniapps), 300);
        }

        reorderFilterChipsByCount(camera, screen, faditor, stream, shot, miniapps);
    }

    private void updateCameraFilterChipLabels() {
        int all = getCameraSubtypeCount(VideoItem.CameraSubtype.ALL);
        int back = getCameraSubtypeCount(VideoItem.CameraSubtype.BACK);
        int front = getCameraSubtypeCount(VideoItem.CameraSubtype.FRONT);
        int dual = getCameraSubtypeCount(VideoItem.CameraSubtype.DUAL);

        setChipLabelWithCount(chipCameraAll, R.string.records_filter_camera_all, all);
        setChipLabelWithCount(chipCameraBack, R.string.records_filter_camera_back, back);
        setChipLabelWithCount(chipCameraFront, R.string.records_filter_camera_front, front);
        setChipLabelWithCount(chipCameraDual, R.string.records_filter_camera_dual, dual);
    }

    private void updateShotFilterChipLabels() {
        int all = getShotSubtypeCount(VideoItem.ShotSubtype.ALL);
        int back = getShotSubtypeCount(VideoItem.ShotSubtype.BACK);
        int selfie = getShotSubtypeCount(VideoItem.ShotSubtype.SELFIE);
        int fadrec = getShotSubtypeCount(VideoItem.ShotSubtype.FADREC);

        setChipLabelWithCount(chipShotAll, R.string.records_filter_shot_all, all);
        setChipLabelWithCount(chipShotBack, R.string.records_filter_shot_back, back);
        setChipLabelWithCount(chipShotSelfie, R.string.records_filter_shot_selfie, selfie);
        setChipLabelWithCount(chipShotFadrec, R.string.records_filter_shot_fadrec, fadrec);
    }

    private void updateFaditorFilterChipLabels() {
        int all = getFaditorSubtypeCount(VideoItem.FaditorSubtype.ALL);
        int converted = getFaditorSubtypeCount(VideoItem.FaditorSubtype.CONVERTED);
        int merge = getFaditorSubtypeCount(VideoItem.FaditorSubtype.MERGE);
        setChipLabelWithCount(chipFaditorAll, R.string.records_filter_faditor_all, all);
        setChipLabelWithCount(chipFaditorConverted, R.string.records_filter_faditor_converted, converted);
        setChipLabelWithCount(chipFaditorMerge, R.string.records_filter_faditor_merge, merge);
    }

    private void setChipLabelWithCount(@Nullable com.fadcam.ui.utils.AnimatedChip chip, int baseLabelRes, int count) {
        if (chip == null) return;
        chip.animateSlot(makeChipLabel(getString(baseLabelRes), count), 300);
    }

    /**
     * First-page state: show chip names without counts instead of flashing
     * "0" for every category until the full 31k list arrives.
     */
    private void showFilterChipsPending() {
        setChipLabelPending(chipFilterAll, R.string.records_filter_all);
        setChipLabelPending(chipFilterCamera, R.string.records_filter_camera);
        setChipLabelPending(chipFilterScreen, R.string.records_filter_screen);
        setChipLabelPending(chipFilterFaditor, R.string.records_filter_faditor);
        setChipLabelPending(chipFilterStream, R.string.records_filter_stream);
        setChipLabelPending(chipFilterShot, R.string.records_filter_shot);
        if (chipFilterMiniApps != null) {
            chipFilterMiniApps.animateSlot("Mini Apps", 0);
        }
    }

    private void setChipLabelPending(
            @Nullable com.fadcam.ui.utils.AnimatedChip chip, int baseLabelRes) {
        if (chip == null) return;
        chip.animateSlot(getString(baseLabelRes), 0);
    }

    /** Builds a SpannableString with pill badge for any chip label + count. */
    private SpannableString makeChipLabel(String label, int count) {
        SpannableString ss = new SpannableString(label + "  " + count);
        int accent = resolveThemeColor(R.attr.colorButton);
        int shade = android.graphics.Color.rgb(
                android.graphics.Color.red(accent) + (255 - android.graphics.Color.red(accent)) / 8,
                android.graphics.Color.green(accent) + (255 - android.graphics.Color.green(accent)) / 8,
                android.graphics.Color.blue(accent) + (255 - android.graphics.Color.blue(accent)) / 8);
        float density = getResources().getDisplayMetrics().density;
        ss.setSpan(new com.fadcam.ui.utils.PillBadgeSpan(shade, 0xFFFFFFFF, density),
                label.length() + 2, ss.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    private int getShotSubtypeCount(@NonNull VideoItem.ShotSubtype subtype) {
        int count = 0;
        for (VideoItem item : allLoadedItems) {
            if (item.category != VideoItem.Category.SHOT) continue;
            if (matchesShotSubtype(item, subtype)) {
                count++;
            }
        }
        return count;
    }

    private int getCameraSubtypeCount(@NonNull VideoItem.CameraSubtype subtype) {
        int count = 0;
        for (VideoItem item : allLoadedItems) {
            if (item.category != VideoItem.Category.CAMERA && item.category != VideoItem.Category.DUAL) continue;
            if (matchesCameraSubtype(item, subtype)) {
                count++;
            }
        }
        return count;
    }

    private int getFaditorSubtypeCount(@NonNull VideoItem.FaditorSubtype subtype) {
        int count = 0;
        for (VideoItem item : allLoadedItems) {
            if (item.category != VideoItem.Category.FADITOR) continue;
            if (matchesFaditorSubtype(item, subtype)) {
                count++;
            }
        }
        return count;
    }

    private void reorderFilterChipsByCount(int camera, int screen, int faditor, int stream, int shot, int miniapps) {
        if (chipGroupRecordsFilter == null || chipFilterAll == null) return;
        List<ChipOrderItem> ordered = new ArrayList<>();
        ordered.add(new ChipOrderItem(chipFilterCamera, camera));
        ordered.add(new ChipOrderItem(chipFilterScreen, screen));
        ordered.add(new ChipOrderItem(chipFilterFaditor, faditor));
        ordered.add(new ChipOrderItem(chipFilterStream, stream));
        ordered.add(new ChipOrderItem(chipFilterShot, shot));
        ordered.add(new ChipOrderItem(chipFilterMiniApps, miniapps));
        Collections.sort(ordered, (a, b) -> Integer.compare(b.count, a.count));

        chipGroupRecordsFilter.removeAllViews();
        chipGroupRecordsFilter.addView(chipFilterAll);
        for (ChipOrderItem item : ordered) {
            if (item.chip != null) {
                chipGroupRecordsFilter.addView(item.chip);
            }
        }
        chipGroupRecordsFilter.check(getChipIdForActiveFilter(activeFilter));
        fitFilterPillToChips();
    }

    /**
     * Sizes the filter pill to the chips it actually holds, instead of stretching it to
     * the whole row. The FrameLayout centres the pill, so a short rail reads as centred
     * rather than left-aligned with a dead strip on the right. When the chips are wider
     * than the row, the pill takes the maximum width that keeps clear of the checklist
     * toggle and the rail scrolls as before.
     */
    private void fitFilterPillToChips() {
        if (chipGroupRecordsFilter == null) return;
        final View card = getView() != null
                ? getView().findViewById(R.id.records_filter_card) : null;
        final View row = getView() != null
                ? getView().findViewById(R.id.records_filter_row) : null;
        final View checklist = getView() != null
                ? getView().findViewById(R.id.btn_filter_checklist) : null;
        if (card == null || row == null) return;

        chipGroupRecordsFilter.post(() -> {
            if (getView() == null) return;
            // Measure the chips unconstrained. getMeasuredWidth() is useless here: the
            // group lives inside a scroll view whose width we keep changing, so the
            // clamped layout width would feed back in and the pill could never grow
            // back out to its natural size.
            int natural = measureUnconstrained(chipGroupRecordsFilter);
            // The HSV adds its own 8dp side padding around the rail.
            View hsv = card instanceof android.view.ViewGroup
                    && ((android.view.ViewGroup) card).getChildCount() > 0
                    ? ((android.view.ViewGroup) card).getChildAt(0) : null;
            int chrome = 0;
            if (hsv != null) {
                chrome = hsv.getPaddingLeft() + hsv.getPaddingRight();
            }
            int rowWidth = row.getWidth() - row.getPaddingLeft() - row.getPaddingRight();
            if (rowWidth <= 0) return;
            // The checklist sits at the end of the row, so reserve only its own width
            // plus one gap; reserving it twice on both sides starved the rail and made
            // chips clip long before they had to.
            int toggle = checklist != null && checklist.getVisibility() == View.VISIBLE
                    ? checklist.getWidth() + Math.round(dpToPx(8)) : 0;
            int available = Math.max(Math.round(dpToPx(120)), rowWidth - toggle);
            int target = Math.min(natural + chrome, available);

            // Centre the pill in the space the toggle leaves, not in the raw row: a
            // pill centred on the row would slide under the toggle once it fills up.
            // In RTL the toggle is on the left, so the free space shifts the other way.
            boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float shift = rtl ? toggle / 2f : -toggle / 2f;
            if (card.getTranslationX() != shift) card.setTranslationX(shift);

            android.view.ViewGroup.LayoutParams lp = card.getLayoutParams();
            if (lp.width != target) {
                lp.width = target;
                card.setLayoutParams(lp);
            }
        });
    }

    /**
     * Width the view wants if nothing constrained it. Used for the filter pill, which
     * must hug its chips rather than inherit whatever width the previous pass gave it.
     */
    private int measureUnconstrained(@NonNull View view) {
        int widthSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        view.measure(widthSpec, heightSpec);
        return view.getMeasuredWidth();
    }

    private int getChipIdForActiveFilter(@NonNull VideoItem.Category filter) {
        switch (filter) {
            case CAMERA:
                return R.id.chip_filter_camera;
            case SCREEN:
                return R.id.chip_filter_screen;
            case FADITOR:
                return R.id.chip_filter_faditor;
            case STREAM:
                return R.id.chip_filter_stream;
            case SHOT:
                return R.id.chip_filter_shot;
            case MINIAPPS:
                return R.id.chip_filter_miniapps;
            case UNKNOWN:
            case ALL:
            default:
                return R.id.chip_filter_all;
        }
    }

    private static final class ChipOrderItem {
        final Chip chip;
        final int count;

        ChipOrderItem(Chip chip, int count) {
            this.chip = chip;
            this.count = count;
        }
    }

    private List<VideoItem> normalizeVideoCategories(@NonNull List<VideoItem> input) {
        List<VideoItem> normalized = new ArrayList<>(input.size());
        for (VideoItem item : input) {
            if (item == null || item.uri == null) {
                continue;
            }
            VideoItem.Category category = item.category;
            if (category == null || category == VideoItem.Category.UNKNOWN) {
                category = inferCategoryForVideoItem(item);
            }
            VideoItem.ShotSubtype shotSubtype = item.shotSubtype;
            if (category == VideoItem.Category.SHOT) {
                shotSubtype = resolveShotSubtypeFromItem(item);
            } else {
                shotSubtype = VideoItem.ShotSubtype.UNKNOWN;
            }
            VideoItem.CameraSubtype cameraSubtype = item.cameraSubtype;
            if (category == VideoItem.Category.CAMERA || category == VideoItem.Category.DUAL) {
                cameraSubtype = resolveCameraSubtypeFromItem(item);
                category = VideoItem.Category.CAMERA;
            } else {
                cameraSubtype = VideoItem.CameraSubtype.UNKNOWN;
            }
            VideoItem.FaditorSubtype faditorSubtype = item.faditorSubtype;
            if (category == VideoItem.Category.FADITOR) {
                faditorSubtype = resolveFaditorSubtypeFromItem(item);
            } else {
                faditorSubtype = VideoItem.FaditorSubtype.UNKNOWN;
            }
            VideoItem copy = new VideoItem(
                    item.uri,
                    item.displayName,
                    item.size,
                    item.lastModified,
                    category,
                    resolveMediaTypeFromItem(item),
                    shotSubtype,
                    cameraSubtype,
                    faditorSubtype);
            copy.isNew = item.isNew;
            copy.isProcessingUri = item.isProcessingUri;
            copy.isSkeleton = item.isSkeleton;
            normalized.add(copy);
        }
        return normalized;
    }

    @NonNull
    private VideoItem.MediaType resolveMediaTypeFromItem(@NonNull VideoItem item) {
        VideoItem.MediaType inferred = inferMediaTypeFromName(item.displayName);
        if (inferred == null && item.uri != null) {
            inferred = inferMediaTypeFromName(item.uri.toString());
        }
        return inferred != null ? inferred : (item.mediaType != null ? item.mediaType : VideoItem.MediaType.VIDEO);
    }

    private VideoItem.Category inferCategoryForVideoItem(@NonNull VideoItem item) {
        String uri = item.uri.toString();
        if (uri.contains("/" + Constants.RECORDING_SUBDIR_CAMERA + "/")
                || uri.contains("%2F" + Constants.RECORDING_SUBDIR_CAMERA + "%2F")) {
            return VideoItem.Category.CAMERA;
        }
        if (uri.contains("/" + Constants.RECORDING_SUBDIR_DUAL + "/")
                || uri.contains("%2F" + Constants.RECORDING_SUBDIR_DUAL + "%2F")) {
            return VideoItem.Category.CAMERA;
        }
        if (uri.contains("/" + Constants.RECORDING_SUBDIR_SCREEN + "/")
                || uri.contains("%2F" + Constants.RECORDING_SUBDIR_SCREEN + "%2F")) {
            return VideoItem.Category.SCREEN;
        }
        if (uri.contains("/" + Constants.RECORDING_SUBDIR_FADITOR + "/")
                || uri.contains("%2F" + Constants.RECORDING_SUBDIR_FADITOR + "%2F")) {
            return VideoItem.Category.FADITOR;
        }
        if (uri.contains("/" + Constants.RECORDING_SUBDIR_STREAM + "/")
                || uri.contains("%2F" + Constants.RECORDING_SUBDIR_STREAM + "%2F")) {
            return VideoItem.Category.STREAM;
        }
        if (uri.contains("/" + Constants.RECORDING_SUBDIR_SHOT + "/")
                || uri.contains("%2F" + Constants.RECORDING_SUBDIR_SHOT + "%2F")) {
            return VideoItem.Category.SHOT;
        }
        return inferCategoryFromLegacyName(item.displayName);
    }

    private void updateFilterHelperText() {
        if (filterHelperText == null) return;
        if (activeFilter == VideoItem.Category.ALL) {
            filterHelperText.setVisibility(View.GONE);
            filterHelperText.setText("");
            return;
        }
        String helper;
        switch (activeFilter) {
            case CAMERA:
                switch (activeCameraSubtype) {
                    case BACK:
                        helper = getString(R.string.records_filter_helper_camera_back);
                        break;
                    case FRONT:
                        helper = getString(R.string.records_filter_helper_camera_front);
                        break;
                    case DUAL:
                        helper = getString(R.string.records_filter_helper_camera_dual);
                        break;
                    case UNKNOWN:
                    case ALL:
                    default:
                        helper = getString(R.string.records_filter_helper_camera_all);
                        break;
                }
                break;
            case SCREEN:
                helper = getString(R.string.records_filter_helper_screen);
                break;
            case FADITOR:
                switch (activeFaditorSubtype) {
                    case CONVERTED:
                        helper = getString(R.string.records_filter_helper_faditor_converted);
                        break;
                    case MERGE:
                        helper = getString(R.string.records_filter_helper_faditor_merge);
                        break;
                    case OTHER:
                    case UNKNOWN:
                    case ALL:
                    default:
                        helper = getString(R.string.records_filter_helper_faditor_all);
                        break;
                }
                break;
            case STREAM:
                helper = getString(R.string.records_filter_helper_stream);
                break;
            case SHOT:
                switch (activeShotSubtype) {
                    case BACK:
                        helper = getString(R.string.records_filter_helper_shot_back);
                        break;
                    case SELFIE:
                        helper = getString(R.string.records_filter_helper_shot_selfie);
                        break;
                    case FADREC:
                        helper = getString(R.string.records_filter_helper_shot_fadrec);
                        break;
                    case UNKNOWN:
                    case ALL:
                    default:
                        helper = getString(R.string.records_filter_helper_shot_all);
                        break;
                }
                break;
            case UNKNOWN:
            case ALL:
            default:
                filterHelperText.setVisibility(View.GONE);
                filterHelperText.setText("");
                return;
        }
        helper = helper + " • "
                + getString(R.string.records_location_format, getStorageLocationLabel(), getCategoryFolderLabel(activeFilter));
        filterHelperText.setText(helper);
        filterHelperText.setVisibility(View.VISIBLE);
    }

    private String getStorageLocationLabel() {
        if (getContext() == null || sharedPreferencesManager == null) {
            return "Internal/" + Constants.RECORDING_DIRECTORY;
        }
        String customUri = sharedPreferencesManager.getCustomStorageUri();
        if (customUri == null || customUri.trim().isEmpty()) {
            return "Internal/" + Constants.RECORDING_DIRECTORY;
        }
        try {
            Uri uri = Uri.parse(customUri);
            DocumentFile dir = DocumentFile.fromTreeUri(requireContext(), uri);
            if (dir != null && dir.getName() != null && !dir.getName().trim().isEmpty()) {
                return dir.getName();
            }
        } catch (Exception ignored) {
        }
        return "Custom";
    }

    private String getCategoryFolderLabel(@NonNull VideoItem.Category category) {
        switch (category) {
            case CAMERA:
                if (activeCameraSubtype == VideoItem.CameraSubtype.BACK) {
                    return Constants.RECORDING_SUBDIR_CAMERA + "/" + Constants.RECORDING_SUBDIR_CAMERA_BACK;
                }
                if (activeCameraSubtype == VideoItem.CameraSubtype.FRONT) {
                    return Constants.RECORDING_SUBDIR_CAMERA + "/" + Constants.RECORDING_SUBDIR_CAMERA_FRONT;
                }
                if (activeCameraSubtype == VideoItem.CameraSubtype.DUAL) {
                    return Constants.RECORDING_SUBDIR_CAMERA + "/" + Constants.RECORDING_SUBDIR_CAMERA_DUAL;
                }
                return Constants.RECORDING_SUBDIR_CAMERA;
            case SCREEN:
                return Constants.RECORDING_SUBDIR_SCREEN;
            case FADITOR:
                if (activeFaditorSubtype == VideoItem.FaditorSubtype.CONVERTED) {
                    return Constants.RECORDING_SUBDIR_FADITOR + "/" + Constants.RECORDING_SUBDIR_FADITOR_CONVERTED;
                }
                if (activeFaditorSubtype == VideoItem.FaditorSubtype.MERGE) {
                    return Constants.RECORDING_SUBDIR_FADITOR + "/" + Constants.RECORDING_SUBDIR_FADITOR_MERGE;
                }
                return Constants.RECORDING_SUBDIR_FADITOR;
            case STREAM:
                return Constants.RECORDING_SUBDIR_STREAM;
            case SHOT:
                if (activeShotSubtype == VideoItem.ShotSubtype.SELFIE) {
                    return Constants.RECORDING_SUBDIR_SHOT + "/" + Constants.RECORDING_SUBDIR_SHOT_SELFIE;
                }
                if (activeShotSubtype == VideoItem.ShotSubtype.FADREC) {
                    return Constants.RECORDING_SUBDIR_SHOT + "/" + Constants.RECORDING_SUBDIR_SHOT_FADREC;
                }
                if (activeShotSubtype == VideoItem.ShotSubtype.BACK) {
                    return Constants.RECORDING_SUBDIR_SHOT + "/" + Constants.RECORDING_SUBDIR_SHOT_BACK;
                }
                return Constants.RECORDING_SUBDIR_SHOT;
            case ALL:
            case UNKNOWN:
            default:
                return Constants.RECORDING_DIRECTORY;
        }
    }

    private void updateSelectionActionRow() {
        if (selectionActionsRow != null) selectionActionsRow.setVisibility(View.GONE);
    }

    private void toggleSelectAllVisibleItems() {
        if (!isInSelectionMode) return;
        boolean allSelected = !videoItems.isEmpty() && selectedUris.size() == videoItems.size();
        selectedUris.clear();
        if (!allSelected) {
            for (VideoItem item : videoItems) {
                if (item != null && item.uri != null) {
                    selectedUris.add(item.uri);
                }
            }
        }
        if (recordsAdapter != null) {
            recordsAdapter.setSelectionModeActive(true, selectedUris);
        }
        updateUiForSelectionMode();
    }

    private void showBatchActionsSheet() {
        if (!isAdded() || getContext() == null || getActivity() == null) return;
        if (!(getActivity() instanceof FragmentActivity)) return;

        int selectedCount = selectedUris.size();
        String suffix = selectedCount > 0 ? " (" + selectedCount + ")" : "";
        boolean hasSelection = selectedCount > 0;

        ArrayList<OptionItem> items = new ArrayList<>();
        boolean allSelected = !videoItems.isEmpty() && selectedUris.size() == videoItems.size();
        items.add(new OptionItem(
                "batch_select_all",
                getString(allSelected ? R.string.records_batch_deselect_all : R.string.records_batch_select_all) + suffix,
                getString(R.string.records_batch_select_all_desc),
                null, null, null, null, null, "select_all"));
        items.add(new OptionItem(
                "batch_save_gallery",
                getString(R.string.records_batch_save) + suffix,
                getString(R.string.records_batch_save_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "download"));
        items.add(new OptionItem(
                "batch_faditor_actions",
                getString(R.string.records_batch_faditor) + suffix,
                getString(R.string.records_batch_faditor_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "auto_awesome"));
        items.add(new OptionItem(
                "batch_delete",
                getString(R.string.records_batch_delete) + suffix,
                getString(R.string.records_batch_delete_desc),
                null, null, null, null, null, "delete"));

        FragmentActivity activity = (FragmentActivity) getActivity();
        String resultKey = "records_batch_actions";
        activity.getSupportFragmentManager().setFragmentResultListener(resultKey, activity, (requestKey, bundle) -> {
            if (bundle == null) return;
            String id = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id == null) return;
            switch (id) {
                case "batch_select_all":
                    toggleSelectAllVisibleItems();
                    break;
                case "batch_save_gallery":
                    if (selectedUris.isEmpty()) {
                        Toast.makeText(requireContext(), getString(R.string.records_batch_select_items_first), Toast.LENGTH_SHORT).show();
                    } else {
                        showBatchSaveOptionsSheet();
                    }
                    break;
                case "batch_faditor_actions":
                    if (selectedUris.isEmpty()) {
                        Toast.makeText(requireContext(), getString(R.string.records_batch_select_items_first), Toast.LENGTH_SHORT).show();
                    } else {
                        showBatchFaditorOptionsSheet();
                    }
                    break;
                case "batch_delete":
                    if (selectedUris.isEmpty()) {
                        Toast.makeText(requireContext(), getString(R.string.records_batch_select_items_first), Toast.LENGTH_SHORT).show();
                    } else {
                        confirmDeleteSelected();
                    }
                    break;
                default:
                    break;
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.records_batch_actions_title),
                items,
                null,
                resultKey,
                null,
                true
        );
        Bundle args = sheet.getArguments();
        if (args != null) args.putBoolean(PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        sheet.show(activity.getSupportFragmentManager(), "records_batch_actions_sheet");
    }

    private void showBatchSaveOptionsSheet() {
        if (!isAdded() || getContext() == null || getActivity() == null) return;
        if (!(getActivity() instanceof FragmentActivity)) return;

        String destinationLabel = getGalleryDestinationLabel();
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(
                "save_copy",
                getString(R.string.video_menu_save_copy),
                getString(R.string.records_batch_save_copy_helper, destinationLabel),
                null, null, null, null, null, "content_copy"));
        items.add(new OptionItem(
                "save_move",
                getString(R.string.video_menu_save_move),
                getString(R.string.records_batch_save_move_helper, destinationLabel),
                null, null, null, null, null, "drive_file_move"));
        items.add(new OptionItem(
                "save_export_custom_location",
                getString(R.string.records_batch_save_custom_location),
                getString(R.string.records_batch_save_custom_location_desc),
                null, null, null, null, null, "folder_open"));

        FragmentActivity activity = (FragmentActivity) getActivity();
        String resultKey = "records_batch_save_options";
        activity.getSupportFragmentManager().setFragmentResultListener(resultKey, activity, (requestKey, bundle) -> {
            if (bundle == null) return;
            String id = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id == null) return;
            if ("save_copy".equals(id)) {
                queueBatchSaveToGallery(false);
            } else if ("save_move".equals(id)) {
                queueBatchSaveToGallery(true);
            } else if ("save_export_custom_location".equals(id)) {
                if (customExportTreePickerLauncher != null) {
                    pendingCustomExportUris = new ArrayList<>(selectedUris);
                    customExportTreePickerLauncher.launch(null);
                }
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.video_menu_save_copy_or_move_title),
                items,
                "save_copy",
                resultKey,
                null,
                true
        );
        Bundle args = sheet.getArguments();
        if (args != null) args.putBoolean(PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        sheet.show(activity.getSupportFragmentManager(), "records_batch_save_sheet");
    }

    private void showBatchFaditorOptionsSheet() {
        if (!isAdded() || getContext() == null || getActivity() == null) return;
        if (!(getActivity() instanceof FragmentActivity)) return;

        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(
                "faditor_export_standard_mp4",
                getString(R.string.records_batch_faditor_export_standard),
                getString(R.string.records_batch_faditor_export_standard_desc),
                null, null, null, null, null, "movie_edit"));
        items.add(new OptionItem(
                "faditor_merge_selected",
                getString(R.string.records_batch_faditor_merge),
                getString(R.string.records_batch_faditor_merge_desc),
                null, null, null, null, null, "merge_type"));

        FragmentActivity activity = (FragmentActivity) getActivity();
        String resultKey = "records_batch_faditor_options";
        activity.getSupportFragmentManager().setFragmentResultListener(resultKey, activity, (requestKey, bundle) -> {
            if (bundle == null) return;
            String id = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if ("faditor_export_standard_mp4".equals(id)) {
                startBatchMediaAction(Constants.INTENT_ACTION_BATCH_EXPORT_STANDARD_MP4);
            } else if ("faditor_merge_selected".equals(id)) {
                startBatchMediaAction(Constants.INTENT_ACTION_BATCH_MERGE_VIDEOS);
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.records_batch_faditor_sheet_title),
                items,
                null,
                resultKey,
                null,
                true
        );
        Bundle args = sheet.getArguments();
        if (args != null) args.putBoolean(PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        sheet.show(activity.getSupportFragmentManager(), "records_batch_faditor_sheet");
    }

    private void startBatchMediaAction(@NonNull String action) {
        if (selectedUris.isEmpty() || getContext() == null) {
            Toast.makeText(requireContext(), getString(R.string.records_batch_select_items_first), Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(requireContext(), com.fadcam.service.BatchMediaActionService.class);
        intent.setAction(action);
        ArrayList<String> uriStrings = new ArrayList<>();
        for (Uri uri : selectedUris) {
            uriStrings.add(uri.toString());
        }
        intent.putStringArrayListExtra(Constants.EXTRA_BATCH_INPUT_URIS, uriStrings);
        intent.putExtra(Constants.EXTRA_BATCH_OUTPUT_MODE, Constants.BATCH_OUTPUT_MODE_DEFAULT_FADITOR);
        ContextCompat.startForegroundService(requireContext(), intent);
        Toast.makeText(requireContext(), getString(R.string.records_batch_faditor_queued, uriStrings.size()), Toast.LENGTH_SHORT).show();
    }

    @NonNull
    private String getGalleryDestinationLabel() {
        return "Downloads/" + Constants.RECORDING_DIRECTORY;
    }

    private void queueBatchSaveToGallery(boolean moveFiles) {
        if (selectedUris.isEmpty() || getContext() == null) {
            Toast.makeText(requireContext(), getString(R.string.records_batch_select_items_first), Toast.LENGTH_SHORT).show();
            return;
        }
        List<VideoItem> itemsToSave = new ArrayList<>();
        for (Uri uri : new ArrayList<>(selectedUris)) {
            VideoItem item = findVideoItemByUri(allLoadedItems, uri);
            if (item != null) {
                itemsToSave.add(item);
            }
        }
        enqueueRecordsSaveToGallery(itemsToSave, moveFiles);
        exitSelectionMode();
    }

    private void enqueueRecordsSaveToGallery(@NonNull List<VideoItem> items, boolean moveToGallery) {
        if (!isAdded() || items.isEmpty()) {
            return;
        }
        List<RecordsDeletionRequestItem> requestItems = new ArrayList<>(items.size());
        for (VideoItem item : items) {
            if (item == null || item.uri == null || item.displayName == null) {
                continue;
            }
            requestItems.add(new RecordsDeletionRequestItem(
                    item.uri.toString(),
                    item.displayName,
                    Math.max(0L, item.size),
                    "content".equals(item.uri.getScheme())
            ));
        }
        if (requestItems.isEmpty()) {
            Toast.makeText(requireContext(), R.string.records_delete_error_invalid_item, Toast.LENGTH_SHORT).show();
            return;
        }
        RecordsDeletionService.startSaveSession(requireContext(), requestItems, moveToGallery);
        syncDeletionUiFromStore(false);
        Toast.makeText(requireContext(),
                getString(R.string.records_batch_save_queued, requestItems.size()),
                Toast.LENGTH_SHORT).show();
    }

    private void exportSelectedToCustomTree(@NonNull Uri treeUri) {
        if (pendingCustomExportUris == null || pendingCustomExportUris.isEmpty()) {
            return;
        }
        if (getContext() == null) return;

        // Convert URIs to RecordsDeletionRequestItem list
        List<RecordsDeletionRequestItem> requestItems = new ArrayList<>(pendingCustomExportUris.size());
        for (Uri uri : pendingCustomExportUris) {
            VideoItem item = findVideoItemByUri(allLoadedItems, uri);
            if (item != null && item.displayName != null) {
                requestItems.add(new RecordsDeletionRequestItem(
                        uri.toString(),
                        item.displayName,
                        Math.max(0L, item.size),
                        "content".equals(uri.getScheme())
                ));
            }
        }
        pendingCustomExportUris.clear();

        if (requestItems.isEmpty()) {
            Toast.makeText(requireContext(), R.string.records_delete_error_invalid_item, Toast.LENGTH_SHORT).show();
            return;
        }

        // Use RecordsDeletionService for consistent dock UI and progress tracking
        RecordsDeletionService.startExportSession(requireContext(), requestItems, treeUri);
        syncDeletionUiFromStore(false);
        Toast.makeText(requireContext(),
                getString(R.string.records_batch_save_queued, requestItems.size()),
                Toast.LENGTH_SHORT).show();
    }

    // --- Deletion Logic ---

    private void enqueueRecordsDeletion(@NonNull List<VideoItem> itemsToDelete) {
        if (!isAdded() || itemsToDelete.isEmpty()) {
            return;
        }
        List<RecordsDeletionRequestItem> requestItems = new ArrayList<>(itemsToDelete.size());
        for (VideoItem item : itemsToDelete) {
            if (item == null || item.uri == null || item.displayName == null) {
                continue;
            }
            requestItems.add(new RecordsDeletionRequestItem(
                    item.uri.toString(),
                    item.displayName,
                    Math.max(0L, item.size),
                    "content".equals(item.uri.getScheme())
            ));
        }
        if (requestItems.isEmpty()) {
            Toast.makeText(requireContext(), R.string.records_delete_error_invalid_item, Toast.LENGTH_SHORT).show();
            return;
        }
        RecordsDeletionService.startDeleteSession(requireContext(), requestItems);
        syncDeletionUiFromStore(false);
        Toast.makeText(
                requireContext(),
                getResources().getQuantityString(
                        R.plurals.records_delete_queued_toast,
                        requestItems.size(),
                        requestItems.size()
                ),
                Toast.LENGTH_SHORT
        ).show();
    }

    // --- deleteSelectedVideos (Corrected version from previous step) ---
    /** Handles deletion of selected videos */
    private void deleteSelectedVideos() {
        final List<Uri> itemsToDeleteUris = new ArrayList<>(selectedUris);
        if (itemsToDeleteUris.isEmpty()) {
            FLog.d(TAG, "Deletion requested but selectedUris is empty.");
            exitSelectionMode();
            return;
        }

        FLog.i(TAG, getString(R.string.delete_videos_log, itemsToDeleteUris.size()));
        exitSelectionMode();
        List<VideoItem> itemsToDelete = new ArrayList<>();
        for (Uri uri : itemsToDeleteUris) {
            VideoItem item = findVideoItemByUri(new ArrayList<>(videoItems), uri);
            if (item != null) {
                itemsToDelete.add(item);
            }
        }
        enqueueRecordsDeletion(itemsToDelete);
    }

    private void confirmDeleteAll() {
        vibrate();
        int totalVideoCount = videoItems.size();
        if (totalVideoCount == 0) {
            Toast.makeText(requireContext(), getString(R.string.records_no_videos_delete), Toast.LENGTH_SHORT).show();
            return;
        }
        // Use the typed-confirmation bottom sheet (same as Reset All Preferences)
        // Require the user to type the exact word "DELETE" to proceed.
        InputActionBottomSheetFragment confirm = InputActionBottomSheetFragment.newReset(
                getString(R.string.delete_all_videos_title),
                "DELETE",
                getString(R.string.delete_all_videos_title),
                getString(R.string.delete_all_videos_subtitle_short),
                R.drawable.ic_delete_all);
        confirm.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override
            public void onImportConfirmed(org.json.JSONObject json) {
                /* not used */ }

            @Override
            public void onResetConfirmed() {
                deleteAllVideos();
            }
        });
        confirm.show(getParentFragmentManager(), "delete_sheet_confirm");
    }

    // Inside RecordsFragment.java
    private void deleteAllVideos() {
        // Check if videoItems has content, if not show toast
        if (videoItems.isEmpty()) {
            if (getContext() != null)
                Toast.makeText(requireContext(), getString(R.string.records_no_videos_trash), Toast.LENGTH_SHORT).show();
            return;
        }

        List<VideoItem> itemsToTrash = new ArrayList<>(videoItems);
        FLog.i(TAG, "Queueing delete for all " + itemsToTrash.size() + " visible videos");
        enqueueRecordsDeletion(itemsToTrash);
    }

    // Helper to find VideoItem by URI from a list
    private VideoItem findVideoItemByUri(List<VideoItem> items, Uri uri) {
        if (uri == null || items == null)
            return null;
        for (VideoItem item : items) {
            if (item != null && uri.equals(item.uri)) {
                return item;
            }
        }
        return null;
    }

    /**
     * Moves a single VideoItem to the trash.
     * This replaces the old deleteVideoUri functionality.
     *
     * @param videoItem The VideoItem to move to trash.
     * @return true if the video was successfully moved to trash, false otherwise.
     */
    private boolean moveToTrashVideoItem(VideoItem videoItem) {
        Context context = getContext();
        if (context == null || videoItem == null || videoItem.uri == null || videoItem.displayName == null) {
            FLog.e(TAG, "moveToTrashVideoItem: Invalid arguments (context, videoItem, URI, or displayName is null).");
            return false;
        }

        Uri uri = videoItem.uri;
        String originalDisplayName = videoItem.displayName;
        // Determine if it's an SAF source. Content URIs are typically from SAF.
        boolean isSafSource = "content".equals(uri.getScheme());

        FLog.i(TAG, "Attempting to move to trash: " + originalDisplayName + " (URI: " + uri + ", isSAF: " + isSafSource
                + ")");

        if (TrashManager.moveToTrash(context, uri, originalDisplayName, isSafSource)) {
            FLog.i(TAG, "Successfully moved to trash: " + originalDisplayName);
            return true;
        } else {
            FLog.e(TAG, "Failed to move to trash: " + originalDisplayName);
            // Optionally, show a specific toast for this failure if needed,
            // but batch operations will show a summary.
            // if(getActivity() != null) getActivity().runOnUiThread(() ->
            // Toast.makeText(context, "Failed to move '" + originalDisplayName + "' to
            // trash.", Toast.LENGTH_SHORT).show());
            return false;
        }
    }

    // --- Options Menu & Sorting ---

    private void showRecordsSidebar() {
        if (getActivity() == null)
            return;
        // Use unified overlay: open a sidebar-style fragment to host row-based options.
        RecordsSidebarFragment sidebar = RecordsSidebarFragment.newInstance(mapSortToId(currentSortOption), currentGridSpan);
        // Listen for result events from rows (sort picker, delete all, etc.)
        final String resultKey = "records_sidebar_result";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (key, bundle) -> {
            if (!resultKey.equals(key))
                return;
            String action = bundle.getString("action");
            if (action == null)
                return;
            switch (action) {
                case "sort": {
                    String sortId = bundle.getString("sort_id");
                    if (sortId != null) {
                        SortOption newOption = mapIdToSort(sortId);
                        if (newOption != currentSortOption) {
                            currentSortOption = newOption;
                            // Persist so the choice survives cold starts.
                            try {
                                if (sharedPreferencesManager != null) {
                                    sharedPreferencesManager.setRecordsSortOption(newOption.name());
                                }
                            } catch (Exception ignored) {}
                            performVideoSort();
                        }
                    }
                    break;
                }
                case "delete_all":
                    confirmDeleteAll();
                    break;
                case "toggle_view_mode":
                    // Legacy: cycle to next span
                    applyGridSpan(currentGridSpan >= 5 ? 1 : currentGridSpan + 1);
                    break;
                case "set_view_mode":
                    int span = bundle.getInt("grid_span", currentGridSpan);
                    if (span != currentGridSpan) {
                        applyGridSpan(span);
                    }
                    break;
                case "hide_thumbnails_toggled":
                    boolean hide = false;
                    if (bundle.containsKey("hide_thumbnails"))
                        hide = bundle.getBoolean("hide_thumbnails", false);
                    FLog.d(TAG, "Records sidebar: hide_thumbnails_toggled = " + hide);
                    if (recordsAdapter != null) {
                        // Adapter will read prefs but force refresh
                        recordsAdapter.notifyDataSetChanged();
                    }
                    break;
                case "hide_details_toggled":
                    boolean hideDetails = bundle.getBoolean("hide_details", false);
                    FLog.d(TAG, "Records sidebar: hide_details_toggled = " + hideDetails);
                    if (recordsAdapter != null) {
                        recordsAdapter.setHideMetadata(hideDetails);
                    }
                    break;
            }
        });
        sidebar.setResultKey(resultKey);
        // Show as a Material side sheet dialog instead of full-screen overlay
        sidebar.show(getParentFragmentManager(), "RecordsSidebar");
    }

    private String mapSortToId(SortOption opt) {
        switch (opt) {
            case LATEST_FIRST:
                return "latest";
            case OLDEST_FIRST:
                return "oldest";
            case SMALLEST_FILES:
                return "smallest";
            case LARGEST_FILES:
                return "largest";
        }
        return "latest";
    }

    private SortOption mapIdToSort(String id) {
        if ("oldest".equals(id))
            return SortOption.OLDEST_FIRST;
        if ("smallest".equals(id))
            return SortOption.SMALLEST_FILES;
        if ("largest".equals(id))
            return SortOption.LARGEST_FILES;
        return SortOption.LATEST_FIRST;
    }

    // Updated sorting logic to work with List<VideoItem>
    private void performVideoSort() {
        if (videoItems == null || videoItems.isEmpty()) {
            FLog.w(TAG, "No items to sort.");
            return;
        }
        sortItems(videoItems, currentSortOption);

        // Update adapter on the main thread
        if (getActivity() != null && recordsAdapter != null) {
            getActivity().runOnUiThread(() -> {
                recordsAdapter.updateRecords(videoItems); // Update with the sorted list
                recyclerView.scrollToPosition(0); // Scroll to top after sorting
                FLog.i(TAG, "Video list sorted by: " + currentSortOption);
            });
        }
    }

    // Centralized sorting logic
    private void sortItems(List<VideoItem> items, SortOption sortOption) {
        if (items == null)
            return;
        try {
            switch (sortOption) {
                case LATEST_FIRST:
                    Collections.sort(items, (a, b) -> Long.compare(b.lastModified, a.lastModified));
                    break;
                case OLDEST_FIRST:
                    Collections.sort(items, (a, b) -> Long.compare(a.lastModified, b.lastModified));
                    break;
                case SMALLEST_FILES:
                    Collections.sort(items, Comparator.comparingLong(item -> item.size));
                    break;
                case LARGEST_FILES:
                    Collections.sort(items, (a, b) -> Long.compare(b.size, a.size));
                    break;
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error during sorting", e);
        }
    }

    // Enum for sort options
    private enum SortOption {
        LATEST_FIRST, OLDEST_FIRST, SMALLEST_FILES, LARGEST_FILES
    }

    // --- Utility ---

    private void vibrate() {
        Context context = getContext();
        if (context == null)
            return;
        if (!com.fadcam.Utils.hapticsAllowedForUi(context))
            return;
        Vibrator vibrator = androidx.core.content.ContextCompat.getSystemService(context, Vibrator.class);
        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                // noinspection deprecation
                // VibrationEffect needs API 26; this branch exists precisely for older devices.
                vibrator.vibrate(50);
            }
        }
    }

    // -----
    private BroadcastReceiver segmentCompleteReceiver;
    private boolean isSegmentReceiverRegistered = false;

    // -----
    private void registerSegmentCompleteReceiver() {
        if (getContext() == null || isSegmentReceiverRegistered) {
            return;
        }
        segmentCompleteReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null && Constants.ACTION_RECORDING_SEGMENT_COMPLETE.equals(intent.getAction())) {
                    String fileUriString = intent.getStringExtra(Constants.INTENT_EXTRA_FILE_URI);
                    String filePath = intent.getStringExtra(Constants.INTENT_EXTRA_FILE_PATH);
                    int segmentNumber = intent.getIntExtra(Constants.INTENT_EXTRA_SEGMENT_NUMBER, -1);

                    FLog.i(TAG, "Received ACTION_RECORDING_SEGMENT_COMPLETE for segment " + segmentNumber);
                    if (fileUriString != null) {
                        FLog.d(TAG, "Segment URI: " + fileUriString);
                    } else if (filePath != null) {
                        FLog.d(TAG, "Segment Path: " + filePath);
                    }

                    // Refresh the list of recordings to show the new segment
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            FLog.d(TAG, "Segment complete, reloading records list...");
                            loadRecordsList();
                            // Optionally, you could scroll to the new item if identifiable
                        });
                    }
                }
            }
        };
        IntentFilter filter = new IntentFilter(Constants.ACTION_RECORDING_SEGMENT_COMPLETE);
        ContextCompat.registerReceiver(requireContext(), segmentCompleteReceiver, filter,
                ContextCompat.RECEIVER_NOT_EXPORTED);
        isSegmentReceiverRegistered = true;
        FLog.d(TAG, "SegmentCompleteReceiver registered.");
    }

    private void unregisterSegmentCompleteReceiver() {
        if (getContext() != null && isSegmentReceiverRegistered && segmentCompleteReceiver != null) {
            try {
                requireContext().unregisterReceiver(segmentCompleteReceiver);
                isSegmentReceiverRegistered = false;
                FLog.d(TAG, "SegmentCompleteReceiver unregistered.");
            } catch (IllegalArgumentException e) {
                FLog.w(TAG, "Error unregistering SegmentCompleteReceiver: " + e.getMessage());
            }
        }
    }
    // -----

    private SearchView searchView;
    private boolean isSearchViewActive = false;

    /**
     * Checks if search functionality is currently active
     * 
     * @return true if search is active, false otherwise
     */
    private boolean isSearchActive() {
        return isSearchViewActive && searchView != null && !searchView.isIconified();
    }

    /**
     * Clears the current search and resets the search view
     */
    private void clearSearch() {
        if (searchView != null) {
            searchView.setQuery("", false);
            searchView.setIconified(true);
            isSearchViewActive = false;
            // Reload original data without filter
            loadRecordsList();
        }
    }

    /**
     * Checks if the fragment is currently in selection mode
     * 
     * @return true if in selection mode, false otherwise
     */
    private boolean isInSelectionMode() {
        return isInSelectionMode;
    }

    // Override the onBackPressed method from BaseFragment
    @Override
    protected boolean onBackPressed() {
        // If search is active, clear it instead of navigating back
        if (isSearchActive()) {
            clearSearch();
            return true;
        }

        // If in selection mode, exit selection mode instead of navigating back
        if (isInSelectionMode()) {
            exitSelectionMode();
            return true;
        }

        // Handle any other specific cases here

        // For normal cases, let the default implementation handle it
        return false;
    }

    /**
     * Public method to refresh the records list
     * Can be called from other fragments when they need to update this fragment
     */
    public void refreshList() {
        if (isAdded()) {
            // Invalidate persistent index to force full re-scan
            com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
            com.fadcam.utils.VideoSessionCache.invalidateOnNextAccess(sharedPreferencesManager);
            if (recordsAdapter != null) {
                recordsAdapter.clearCaches();
            }
            FLog.i(TAG, "refreshList: Invalidated index, reloading records list.");
            loadRecordsList(true);
        }
    }

    private void clearResources() {
        // Shutdown the executor service properly
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
            try {
                // Wait a bit for tasks to complete
                if (!executorService.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                    executorService.shutdownNow();
                }
            } catch (InterruptedException e) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        // Shutdown delta executor
        if (deltaExecutor != null && !deltaExecutor.isShutdown()) {
            deltaExecutor.shutdownNow();
        }

        // Clear video lists to free memory
        if (videoItems != null)
            videoItems.clear();
        if (allLoadedItems != null)
            allLoadedItems.clear();
        if (selectedUris != null)
            selectedUris.clear();

        // Clear thumbnail caches
        if (getContext() != null) {
            Glide.get(getContext()).clearMemory();
            // Schedule disk cache clearing on a background thread
            new Thread(() -> {
                try {
                    Glide.get(getContext()).clearDiskCache();
                } catch (Exception e) {
                    FLog.e(TAG, "Error clearing Glide disk cache", e);
                }
            }).start();
        }

        // Release references
        recordsAdapter = null;
        FLog.d(TAG, "Resources cleared in onDestroy");
    }

    // Restore this important method that was removed
    private void setLayoutManager() {
        if (recyclerView != null) {
            GridLayoutManager grid = new GridLayoutManager(getContext(), currentGridSpan);
            // Pre-bind a few rows offscreen during the first layout so the
            // initial paint does not bind everything in the viewport serially.
            grid.setInitialPrefetchItemCount(Math.max(6, currentGridSpan * 4));
            grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                @Override
                public int getSpanSize(int position) {
                    if (recordsAdapter != null && recordsAdapter.getItemViewType(position) == 0) {
                        return currentGridSpan; // Month headers span full width
                    }
                    return 1;
                }
            });
            recyclerView.setLayoutManager(grid);
            FLog.d(TAG, "LayoutManager set to GridLayout with " + currentGridSpan + " columns");
        }
    }

    // Restore and optimize the getNextPage method
    private List<VideoItem> getNextPage(int page) {
        int startIndex = page * PAGE_SIZE;
        if (startIndex >= allLoadedItems.size()) {
            hasMoreItems = false;
            return new ArrayList<>();
        }

        int endIndex = Math.min(startIndex + PAGE_SIZE, allLoadedItems.size());
        List<VideoItem> pageItems = new ArrayList<>(allLoadedItems.subList(startIndex, endIndex));

        // If this is the last page, set hasMoreItems to false
        if (endIndex >= allLoadedItems.size()) {
            hasMoreItems = false;
        }

        return pageItems;
    }

    // Restore this important method
    private void updateUiVisibility() {
        if (getView() == null) {
            FLog.w(TAG, "LOG_UI_VISIBILITY: getView() is null. Cannot update UI visibility.");
            return;
        }
        updateHeaderStats();

        boolean isEmpty;
        if (recordsAdapter != null) {
            isEmpty = recordsAdapter.getItemCount() == 0;
            FLog.d(TAG, "LOG_UI_VISIBILITY: Adapter found. Item count: " + recordsAdapter.getItemCount() + ". Is empty: "
                    + isEmpty);
        } else {
            isEmpty = videoItems.isEmpty();
            FLog.d(TAG, "LOG_UI_VISIBILITY: Adapter is NULL. videoItems list size: " + videoItems.size() + ". Is empty: "
                    + isEmpty);
        }

        // While data is loading, don't flash empty state — keep recyclerView visible and
        // empty state hidden. The background thread will deliver data shortly.
        if (isEmpty && isLoading) {
            FLog.d(TAG, "LOG_UI_VISIBILITY: Adapter empty but still loading — suppressing empty state flash");
            if (recyclerView != null) recyclerView.setVisibility(View.VISIBLE);
            if (emptyStateContainer != null) emptyStateContainer.setVisibility(View.GONE);
            return;
        }

        FLog.i(TAG, "LOG_UI_VISIBILITY: updateUiVisibility called. Final decision: isEmpty = " + isEmpty);

        if (isEmpty) {
            if (recyclerView != null)
                recyclerView.setVisibility(View.GONE);
            if (emptyStateContainer != null)
                emptyStateContainer.setVisibility(View.VISIBLE);
            // Hide navigation FAB when empty
            if (fabScrollNavigation != null)
                fabScrollNavigation.setVisibility(View.GONE);
            FLog.d(TAG, "LOG_UI_VISIBILITY: Showing empty state (Recycler GONE, Empty VISIBLE).");
        } else {
            if (emptyStateContainer != null)
                emptyStateContainer.setVisibility(View.GONE);
            if (recyclerView != null)
                recyclerView.setVisibility(View.VISIBLE);
            // Update navigation FAB when videos are visible
            updateNavigationFab();
            FLog.d(TAG, "LOG_UI_VISIBILITY: Showing recycler view (Empty GONE, Recycler VISIBLE).");
        }
        if (loadingIndicator != null && loadingIndicator.getVisibility() == View.VISIBLE) {
            loadingIndicator.setVisibility(View.GONE);
            FLog.d(TAG, "LOG_UI_VISIBILITY: Loading indicator was visible, set to GONE.");
        }
    }

    private void updateHeaderStats() {
        // The first page only knows the newest 120 rows; showing its split
        // would flash wrong totals (e.g. 9 videos / 111 photos instead of
        // 1,304 / 30,001). Keep the last known totals until the full load.
        if (firstPagePartial) {
            return;
        }
        if (getContext() == null) return;
        List<VideoItem> source = allLoadedItems == null || allLoadedItems.isEmpty() ? videoItems : allLoadedItems;
        int photos = 0;
        int videos = 0;
        long totalBytes = 0L;
        if (source != null) {
            for (VideoItem item : source) {
                if (item == null) continue;
                if (item.mediaType == VideoItem.MediaType.IMAGE) {
                    photos++;
                } else {
                    videos++;
                }
                totalBytes += Math.max(0L, item.size);
            }
        }
        String photosStr = String.valueOf(photos);
        String videosStr = String.valueOf(videos);
        String sizeStr   = Formatter.formatShortFileSize(requireContext(), totalBytes);

        if (statsVideosText != null) {
            if (statsVideosText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) statsVideosText).animateSlotFull(videosStr, 350);
            } else {
                statsVideosText.setText(videosStr);
            }
        }
        if (statsPhotosText != null) {
            if (statsPhotosText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) statsPhotosText).animateSlotFull(photosStr, 350);
            } else {
                statsPhotosText.setText(photosStr);
            }
        }
        if (statsSizeText != null) {
            if (statsSizeText instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) statsSizeText).animateSlotFull(sizeStr, 350);
            } else {
                statsSizeText.setText(sizeStr);
            }
        }
    }

    // Add the missing SpacesItemDecoration class back into the RecordsFragment
    // Inner class for simple ItemDecoration
    public static class SpacesItemDecoration extends RecyclerView.ItemDecoration {
        private final int space;

        public SpacesItemDecoration(int space) {
            this.space = space;
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {

            // Apply consistent spacing to all sides for simplicity here
            // More complex logic needed for perfect grid edge spacing
            outRect.left = space / 2;
            outRect.right = space / 2;
            outRect.bottom = space;
            outRect.top = 0; // Add space mostly at the bottom and sides
        }
    }

    // Add scroll state detection for better performance
    private boolean isScrolling = false;

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        // Clear glide memory cache when memory is low
        if (getContext() != null) {
            Glide.get(getContext()).clearMemory();
        }

        // Clear adapter cache
        if (recordsAdapter != null) {
            recordsAdapter.clearCaches();
        }
    }

    private int resolveThemeColor(int attr) {
        android.util.TypedValue typedValue = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(attr, typedValue, true);
        return typedValue.data;
    }

    @Override
    public void onDeleteVideo(VideoItem videoItem) {
        // Delegate to the existing move-to-trash logic to avoid duplication
        onMoveToTrashRequested(videoItem);
    }

    @Override
    public void onCustomExportRequested(VideoItem videoItem) {
        if (!isAdded() || videoItem == null || videoItem.uri == null) return;
        if (customExportTreePickerLauncher == null) return;
        pendingCustomExportUris = new ArrayList<>();
        pendingCustomExportUris.add(videoItem.uri);
        customExportTreePickerLauncher.launch(null);
    }

    // Helper to set text colors recursively for all TextViews and RadioButtons
    private void setTextColorsRecursive(View view, int primary, int secondary) {
        if (view instanceof TextView) {
            // Use primary for main titles, secondary for descriptions
            TextView tv = (TextView) view;
            CharSequence text = tv.getText();
            if (text != null && text.length() > 0 && (tv.getTextSize() >= 16f)) {
                tv.setTextColor(primary);
            } else {
                tv.setTextColor(secondary);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                setTextColorsRecursive(vg.getChildAt(i), primary, secondary);
            }
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        unregisterRecordingCompleteReceiver();
        if (fastScroller != null) {
            fastScroller.detach();
        }
        clearResources();
    }

    /**
     * Updates only the visible area of the RecyclerView
     * This is more efficient than notifying the entire dataset changed
     */
    private void updateVisibleArea() {
        if (recyclerView == null || recordsAdapter == null)
            return;

        RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
        if (layoutManager == null)
            return;

        int firstVisible, lastVisible;
        if (layoutManager instanceof GridLayoutManager) {
            GridLayoutManager gridLayoutManager = (GridLayoutManager) layoutManager;
            firstVisible = gridLayoutManager.findFirstVisibleItemPosition();
            lastVisible = gridLayoutManager.findLastVisibleItemPosition();
        } else {
            LinearLayoutManager linearLayoutManager = (LinearLayoutManager) layoutManager;
            firstVisible = linearLayoutManager.findFirstVisibleItemPosition();
            lastVisible = linearLayoutManager.findLastVisibleItemPosition();
        }

        // Extend the range slightly to preload adjacent items
        firstVisible = Math.max(0, firstVisible - 2);
        lastVisible = Math.min(recordsAdapter.getItemCount() - 1, lastVisible + 2);

        if (lastVisible >= firstVisible) {
            recordsAdapter.notifyItemRangeChanged(firstVisible, lastVisible - firstVisible + 1);
            FLog.d(TAG, "updateVisibleArea: Updated items " + firstVisible + " to " + lastVisible);
        }
    }

    /**
     * Creates optimized Glide options for efficient thumbnail loading
     * 
     * @return RequestOptions for Glide
     */
    public RequestOptions getOptimizedGlideOptions() {
        return new RequestOptions()
                .diskCacheStrategy(DiskCacheStrategy.ALL) // Cache both original & resized images
                .skipMemoryCache(false) // Use memory cache for faster loading
                .centerCrop() // Crop images to fit the view
                .override(200, 200) // Standardized thumbnail size for all items
                .placeholder(R.drawable.ic_video_placeholder); // Show placeholder while loading
    }

    /**
     * Loads the list of videos using the persistent Room DB index.
     * <p>
     * Flow:
     * <ol>
     *   <li>If DB has data → return instantly (< 50 ms) → delta-scan in background</li>
     *   <li>If DB empty (first launch / after wipe) → full scan → bulk insert → return</li>
     *   <li>Background enrichment resolves durations without blocking the UI</li>
     * </ol>
     */
    @SuppressLint("NotifyDataSetChanged")
    private void requestRealtimeRefresh(@NonNull String reason) {
        if (!isAdded()) return;
        loadRecordsList(true);
    }

    private void triggerRecordsDeltaScanWithDelay(long delayMs) {
        if (progressHandler == null) {
            return;
        }
        if (deferredRecordsDeltaScanRunnable != null) {
            progressHandler.removeCallbacks(deferredRecordsDeltaScanRunnable);
        }
        if (deferredRecordsDeltaScanRunnable != null) {
            progressHandler.postDelayed(deferredRecordsDeltaScanRunnable, delayMs);
        }
    }

    private void drainPendingRealtimeRefresh() {
        if (pendingForcedRealtimeReload && !isLoading) {
            pendingForcedRealtimeReload = false;
            loadRecordsList(true);
        }
    }

    private void prepareRecordsFirstPaint() {
        if (recordsAdapter != null) {
            recordsAdapter.setDeferHeavyMetadataWork(true);
        }
        if (progressHandler != null && deferredRecordsWarmupRunnable != null) {
            progressHandler.removeCallbacks(deferredRecordsWarmupRunnable);
        }
        if (progressHandler != null && deferredRecordsDeltaScanRunnable != null) {
            progressHandler.removeCallbacks(deferredRecordsDeltaScanRunnable);
        }
    }

    private void scheduleRecordsPostFirstPaintWork(@NonNull com.fadcam.data.VideoIndexRepository repository) {
        if (progressHandler == null) {
            return;
        }

        if (deferredRecordsWarmupRunnable != null) {
            progressHandler.removeCallbacks(deferredRecordsWarmupRunnable);
        }
        deferredRecordsWarmupRunnable = () -> {
            if (!isAdded()) {
                return;
            }
            if (recordsAdapter != null) {
                recordsAdapter.setDeferHeavyMetadataWork(false);
            }
            refreshVisibleItems();
            repository.startBackgroundEnrichment((uriString, durationMs) ->
                    FLog.d(TAG, "Duration enriched: " + uriString + " → " + durationMs + "ms"));
        };

        scheduleRecordsDeltaScan(repository);

        progressHandler.postDelayed(deferredRecordsWarmupRunnable, RECORDS_INITIAL_METADATA_DELAY_MS);
    }

    /**
     * Called whenever a new media file has just landed on disk (recording finished, photo
     * captured). Invalidates the index and forces a reload — a plain loadRecordsList()
     * bails out early when the list already has items, so new files stayed invisible
     * until the next cold start.
     */
    private void reloadAfterNewFile(@NonNull String reason) {
        FLog.i(TAG, "reloadAfterNewFile: " + reason);
        try {
            com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
        } catch (Exception e) {
            FLog.w(TAG, "reloadAfterNewFile: invalidateIndex failed", e);
        }
        if (recordsAdapter != null) {
            recordsAdapter.clearCaches();
        }
        loadRecordsList(true);
    }

    /**
     * Schedules one background delta scan. Scans are coalesced: if one is
     * already running, a single follow-up is queued instead of stacking
     * multiple full walks of the storage tree.
     */
    private void scheduleRecordsDeltaScan(@NonNull com.fadcam.data.VideoIndexRepository repository) {
        scheduleRecordsDeltaScan(repository, RECORDS_INITIAL_DELTA_SCAN_DELAY_MS);
    }

    private void scheduleRecordsDeltaScan(
            @NonNull com.fadcam.data.VideoIndexRepository repository, long delayMs) {
        if (progressHandler == null) {
            return;
        }
        if (deferredRecordsDeltaScanRunnable != null) {
            progressHandler.removeCallbacks(deferredRecordsDeltaScanRunnable);
        }
        deferredRecordsDeltaScanRunnable = () -> {
            if (!isAdded()) {
                return;
            }
            if (deltaExecutor == null || deltaExecutor.isShutdown()) {
                deltaExecutor = Executors.newSingleThreadExecutor();
            }
            final ExecutorService currentDeltaExec = deltaExecutor;
            currentDeltaExec.submit(() -> {
                if (!deltaScanInFlight.compareAndSet(false, true)) {
                    deltaScanPending.set(true);
                    FLog.d(TAG, "Delta scan already running — coalescing");
                    return;
                }
                try {
                    if (repository.isIndexFresh(sharedPreferencesManager)) {
                        FLog.d(TAG, "Delta scan skipped: storage signature unchanged");
                        return;
                    }
                    do {
                        deltaScanPending.set(false);
                        try {
                            List<VideoItem> deltaItems = repository.deltaScan(sharedPreferencesManager);
                            // Always publish the scan result. Detecting change by comparing
                            // counts is unreliable in both directions: a delete lowers the
                            // count, but applyDeletedItemsToUi() already lowered totalItems to
                            // match, so the two agree and the refresh looks like a no-op; and
                            // one delete plus one add keeps the count identical. The real
                            // comparison happens in applyActiveFilterToUi(), which walks the
                            // list once, allocates nothing extra, and skips the adapter rebind
                            // when the content genuinely matches.
                            List<VideoItem> deltaNormalized = normalizeVideoCategories(deltaItems);
                            sortItems(deltaNormalized, currentSortOption);
                            totalItems = deltaNormalized.size();
                            FLog.i(TAG, "Delta scan applied: " + deltaNormalized.size() + " items");
                            com.fadcam.utils.VideoSessionCache.updateSessionCache(deltaNormalized);
                            new Handler(Looper.getMainLooper()).post(() -> {
                                if (!isAdded()) {
                                    return;
                                }
                                allLoadedItems.clear();
                                allLoadedItems.addAll(deltaNormalized);
                                applyActiveFilterToUi();
                            });
                        } catch (Exception e) {
                            FLog.w(TAG, "Delta scan failed (non-fatal): " + e.getMessage());
                        }
                    } while (deltaScanPending.get());
                } finally {
                    deltaScanInFlight.set(false);
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (loadingProgress != null && !isLoading) {
                            loadingProgress.setVisibility(View.GONE);
                        }
                    });
                }
            });
        };
        progressHandler.postDelayed(deferredRecordsDeltaScanRunnable, delayMs);
    }

    private void loadRecordsList() {
        loadRecordsList(false);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void loadRecordsList(boolean forceReload) {
        FLog.d(TAG, "loadRecordsList: start, storageMode=" + sharedPreferencesManager.getStorageMode()
                + ", activeFilter=" + activeFilter + ", forceReload=" + forceReload);

        // Guard against duplicate loads
        if (isLoading) {
            if (forceReload) {
                pendingForcedRealtimeReload = true;
            }
            FLog.d(TAG, "loadRecordsList: already loading, skipping duplicate request");
            return;
        }

        // Skip reload if we already have data and this is not the initial load
        if (!forceReload && !videoItems.isEmpty() && !isInitialLoad) {
            FLog.d(TAG, "loadRecordsList: already have " + videoItems.size() + " items, skipping");
            isLoading = false;
            updateUiVisibility();
            drainPendingRealtimeRefresh();
            return;
        }

        isLoading = true;

        final com.fadcam.data.VideoIndexRepository repository =
                com.fadcam.data.VideoIndexRepository.getInstance(requireContext());
        prepareRecordsFirstPaint();

        final int indexedCount = repository.getIndexedCount();

        // ═══════════════════════════════════════════════════════════════════════
        //  PRODUCTION FAST PATH: DB has indexed data (~26ms to read).
        //  NO skeleton — the DB read is so fast that showing skeleton for 26ms
        //  then replacing it costs MORE (800ms+ Davey) than the actual data load.
        //  Run DB read on background thread (Room requirement), deliver data
        //  directly to adapter. RecyclerView stays invisible for ~26ms = imperceptible.
        // ═══════════════════════════════════════════════════════════════════════
        if (indexedCount > 0) {
            FLog.d(TAG, "loadRecordsList: DB fast path — " + indexedCount + " indexed, skipping skeleton");

            // Ensure RecyclerView is visible but adapter is empty (no skeleton flash)
            if (recyclerView != null) recyclerView.setVisibility(View.VISIBLE);
            if (emptyStateContainer != null) emptyStateContainer.setVisibility(View.GONE);
            if (loadingIndicator != null) loadingIndicator.setVisibility(View.GONE);

            if (executorService == null || executorService.isShutdown()) {
                executorService = Executors.newSingleThreadExecutor();
            }

            executorService.submit(() -> {
                try {
                    long loadStart = System.currentTimeMillis();

                    // Paint a small newest-first page immediately (tens of ms)
                    // instead of leaving the tab blank for the full ~2s read of
                    // 30k rows. Only safe for the default unfiltered view.
                    if (activeFilter == VideoItem.Category.ALL) {
                        long pageStart = System.currentTimeMillis();
                        List<VideoItem> firstPage =
                                repository.getVideosFirstPage(RECORDS_FIRST_PAGE_SIZE);
                        if (!firstPage.isEmpty()) {
                            List<VideoItem> firstNormalized =
                                    normalizeVideoCategories(firstPage);
                            sortItems(firstNormalized, currentSortOption);
                            FLog.i(TAG, "loadRecordsList: first page "
                                    + firstNormalized.size() + " items in "
                                    + (System.currentTimeMillis() - pageStart) + "ms");
                            final List<VideoItem> firstSnapshot = firstNormalized;
                            new Handler(Looper.getMainLooper()).post(() -> {
                                if (!isAdded() || !allLoadedItems.isEmpty()) return;
                                firstPagePartial = true;
                                allLoadedItems.clear();
                                allLoadedItems.addAll(firstSnapshot);
                                videoItems.clear();
                                videoItems.addAll(firstSnapshot);
                                totalItems = indexedCount;
                                showFilterChipsPending();
                                if (recordsAdapter != null) {
                                    recordsAdapter.updateRecords(videoItems);
                                }
                                updateUiVisibility();
                            });
                        }
                    }

                    // DB read on background thread (Room requires this)
                    List<VideoItem> items = repository.getVideos(sharedPreferencesManager);
                    List<VideoItem> normalized = normalizeVideoCategories(items);
                    sortItems(normalized, currentSortOption);
                    totalItems = normalized.size();

                    long loadElapsed = System.currentTimeMillis() - loadStart;
                    FLog.i(TAG, "loadRecordsList: DB fast path — " + normalized.size() + " items in " + loadElapsed + "ms (no skeleton)");

                    // Keep caches in sync
                    com.fadcam.utils.VideoSessionCache.updateSessionCache(normalized);

                    // Digital forensics indexing (Full-only; no-op in Lite)
                    com.fadcam.FeatureRegistry.features().enqueueForensicsIndex(requireContext(), normalized);

                    // Deliver directly to UI — no skeleton transition
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (!isAdded()) return;

                        if (recordsAdapter != null && recordsAdapter.isSkeletonMode()) {
                            recordsAdapter.setSkeletonMode(false);
                        }
                        allLoadedItems.clear();
                        allLoadedItems.addAll(normalized);
                        isLoading = false;
                        firstPagePartial = false;
                        applyActiveFilterToUi();
                        updateUiVisibility();
                        isInitialLoad = false;
                        drainPendingRealtimeRefresh();

                        // Hide any lingering progress UI
                        if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                        if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                            swipeRefreshLayout.setRefreshing(false);
                        }
                        scheduleRecordsPostFirstPaintWork(repository);
                    });

                } catch (Exception e) {
                    FLog.e(TAG, "Error in loadRecordsList fast path", e);
                    new Handler(Looper.getMainLooper()).post(() -> handleLoadingError());
                }
            });
            return;
        }

        // ═══════════════════════════════════════════════════════════════════════
        //  COLD START PATH: DB is empty (first launch or after wipe).
        //  Show skeleton while full SAF scan runs in background.
        // ═══════════════════════════════════════════════════════════════════════
        FLog.d(TAG, "loadRecordsList: Cold start — DB empty, showing skeleton");
        int estimatedCount = 12;
        if (recordsAdapter == null || !recordsAdapter.isSkeletonMode()) {
            showSkeletonLoading(estimatedCount);
        }

        // Show progress indicator after 200ms if still loading
        showProgressRunnable = () -> {
            if (isLoading && loadingProgress != null) {
                loadingProgress.setVisibility(View.VISIBLE);
            }
        };
        if (progressHandler != null) {
            progressHandler.postDelayed(showProgressRunnable, 200);
        }

        if (executorService == null || executorService.isShutdown()) {
            executorService = Executors.newSingleThreadExecutor();
        }

        executorService.submit(() -> {
            try {
                long loadStart = System.currentTimeMillis();

                // Full scan — DB is empty so getVideos() will do a full SAF scan
                List<VideoItem> items = repository.getVideos(sharedPreferencesManager);
                List<VideoItem> normalized = normalizeVideoCategories(items);
                sortItems(normalized, currentSortOption);
                totalItems = normalized.size();

                long loadElapsed = System.currentTimeMillis() - loadStart;
                FLog.i(TAG, "loadRecordsList: Cold start — " + normalized.size() + " items ready in " + loadElapsed + "ms");

                // Digital forensics indexing (Full-only; no-op in Lite)
                com.fadcam.FeatureRegistry.features().enqueueForensicsIndex(requireContext(), normalized);

                // Deliver results to UI — replaces skeleton
                new Handler(Looper.getMainLooper()).post(() -> {
                    replaceSkeletonsWithData(normalized);
                    scheduleRecordsPostFirstPaintWork(repository);
                });

                // Keep VideoSessionCache in sync
                com.fadcam.utils.VideoSessionCache.updateSessionCache(normalized);

            } catch (Exception e) {
                FLog.e(TAG, "Error in loadRecordsList", e);
                handleLoadingError();
            }
        });
    }

    /**
     * Load primary videos with progressive updates to UI
     */
    private List<VideoItem> loadPrimaryVideosProgressively() {
        String safUriString = sharedPreferencesManager.getCustomStorageUri();

        if (safUriString != null) {
            try {
                Uri treeUri = Uri.parse(safUriString);
                if (hasSafPermission(treeUri)) {
                    return getSafRecordsListProgressive(treeUri, null);
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error loading SAF videos", e);
            }
        }

        // Fallback to internal storage
        return getInternalRecordsList();
    }

    /**
     * Remove duplicate videos from combined list
     */
    private List<VideoItem> removeDuplicateVideos(List<VideoItem> videos) {
        List<VideoItem> uniqueItems = new ArrayList<>();
        Set<Uri> uniqueUris = new HashSet<>();

        for (VideoItem item : videos) {
            if (item != null && item.uri != null && uniqueUris.add(item.uri)) {
                uniqueItems.add(item);
            }
        }

        return uniqueItems;
    }

    /**
     * Handle loading errors gracefully
     */
    private void handleLoadingError() {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                hideSkeletonLoading();
                updateUiVisibility();

                if (loadingIndicator != null) {
                    loadingIndicator.setVisibility(View.GONE);
                }
                if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                    swipeRefreshLayout.setRefreshing(false);
                }

                isLoading = false;
                drainPendingRealtimeRefresh();
            });
        }
    }

    /**
     * Updates the UI with a list of videos, either completely replacing the current
     * list
     * or appending to it.
     * 
     * @param newVideos The list of videos to display
     * @param isPartial Whether this is a partial update (true) or complete update
     *                  (false)
     */
    private void updateUiWithVideos(final List<VideoItem> newVideos, boolean isPartial) {
        if (getActivity() == null)
            return;

        FLog.d(TAG, "updateUiWithVideos: Updating UI with " + newVideos.size() + " videos, isPartial=" + isPartial);

        getActivity().runOnUiThread(() -> {
            if (isPartial) {
                // For partial updates (e.g., just temp videos), we want to show them right away
                allLoadedItems.clear();
                allLoadedItems.addAll(normalizeVideoCategories(newVideos));
                applyActiveFilterToUi();
                if (recyclerView != null) recyclerView.setVisibility(View.VISIBLE);
                // Don't hide loading indicator yet for partial updates
            } else {
                // For complete updates, replace everything
                allLoadedItems.clear();
                allLoadedItems.addAll(normalizeVideoCategories(newVideos));
                applyActiveFilterToUi();

                updateUiVisibility();
                if (loadingIndicator != null) {
                    loadingIndicator.setVisibility(View.GONE);
                }
                if (swipeRefreshLayout != null) {
                    swipeRefreshLayout.setRefreshing(false);
                }
                if (recyclerView != null) {
                    recyclerView.setVisibility(View.VISIBLE);
                }
            }

            isLoading = false;
            isInitialLoad = false;
            drainPendingRealtimeRefresh();
        });
    }

    private boolean isSupportedVideoFile(@Nullable String fileName) {
        return inferMediaTypeFromName(fileName) == VideoItem.MediaType.VIDEO;
    }

    @Nullable
    private VideoItem.MediaType inferMediaTypeFromName(@Nullable String fileName) {
        if (fileName == null) return null;
        String lower = fileName.toLowerCase();
        String expectedExt = "." + Constants.RECORDING_FILE_EXTENSION.toLowerCase();
        if (lower.endsWith(expectedExt)) {
            return VideoItem.MediaType.VIDEO;
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
            return VideoItem.MediaType.IMAGE;
        }
        return null;
    }

    @NonNull
    private VideoItem.ShotSubtype inferShotSubtypeFromFolder(@Nullable String folderName) {
        if (folderName == null) return VideoItem.ShotSubtype.UNKNOWN;
        if (Constants.RECORDING_SUBDIR_SHOT_SELFIE.equalsIgnoreCase(folderName)) {
            return VideoItem.ShotSubtype.SELFIE;
        }
        if (Constants.RECORDING_SUBDIR_SHOT_FADREC.equalsIgnoreCase(folderName)) {
            return VideoItem.ShotSubtype.FADREC;
        }
        if (Constants.RECORDING_SUBDIR_SHOT_BACK.equalsIgnoreCase(folderName)) {
            return VideoItem.ShotSubtype.BACK;
        }
        return VideoItem.ShotSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.ShotSubtype inferShotSubtypeFromName(@Nullable String fileName) {
        if (fileName == null) return VideoItem.ShotSubtype.UNKNOWN;
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADSHOT + "Selfie_")) {
            return VideoItem.ShotSubtype.SELFIE;
        }
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADSHOT + "FadRec_")) {
            return VideoItem.ShotSubtype.FADREC;
        }
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADSHOT + "Back_")) {
            return VideoItem.ShotSubtype.BACK;
        }
        return VideoItem.ShotSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.ShotSubtype resolveShotSubtype(
            @NonNull VideoItem.ShotSubtype explicitSubtype,
            @Nullable String fileName
    ) {
        if (explicitSubtype != VideoItem.ShotSubtype.UNKNOWN) {
            return explicitSubtype;
        }
        VideoItem.ShotSubtype byName = inferShotSubtypeFromName(fileName);
        if (byName != VideoItem.ShotSubtype.UNKNOWN) {
            return byName;
        }
        return VideoItem.ShotSubtype.BACK;
    }

    @NonNull
    private VideoItem.ShotSubtype resolveShotSubtypeFromItem(@NonNull VideoItem item) {
        if (item.shotSubtype != null && item.shotSubtype != VideoItem.ShotSubtype.UNKNOWN) {
            return item.shotSubtype;
        }
        VideoItem.ShotSubtype byUri = inferShotSubtypeFromUri(item.uri);
        if (byUri != VideoItem.ShotSubtype.UNKNOWN) {
            return byUri;
        }
        return resolveShotSubtype(VideoItem.ShotSubtype.UNKNOWN, item.displayName);
    }

    @NonNull
    private VideoItem.ShotSubtype inferShotSubtypeFromUri(@Nullable Uri uri) {
        if (uri == null) return VideoItem.ShotSubtype.UNKNOWN;
        String value = uri.toString();
        if (value.contains("/" + Constants.RECORDING_SUBDIR_SHOT + "/" + Constants.RECORDING_SUBDIR_SHOT_SELFIE + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_SHOT + "%2F" + Constants.RECORDING_SUBDIR_SHOT_SELFIE + "%2F")) {
            return VideoItem.ShotSubtype.SELFIE;
        }
        if (value.contains("/" + Constants.RECORDING_SUBDIR_SHOT + "/" + Constants.RECORDING_SUBDIR_SHOT_FADREC + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_SHOT + "%2F" + Constants.RECORDING_SUBDIR_SHOT_FADREC + "%2F")) {
            return VideoItem.ShotSubtype.FADREC;
        }
        if (value.contains("/" + Constants.RECORDING_SUBDIR_SHOT + "/" + Constants.RECORDING_SUBDIR_SHOT_BACK + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_SHOT + "%2F" + Constants.RECORDING_SUBDIR_SHOT_BACK + "%2F")) {
            return VideoItem.ShotSubtype.BACK;
        }
        return VideoItem.ShotSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.CameraSubtype inferCameraSubtypeFromFolder(@Nullable String folderName) {
        if (folderName == null) return VideoItem.CameraSubtype.UNKNOWN;
        if (Constants.RECORDING_SUBDIR_CAMERA_FRONT.equalsIgnoreCase(folderName)) {
            return VideoItem.CameraSubtype.FRONT;
        }
        if (Constants.RECORDING_SUBDIR_CAMERA_DUAL.equalsIgnoreCase(folderName)) {
            return VideoItem.CameraSubtype.DUAL;
        }
        if (Constants.RECORDING_SUBDIR_CAMERA_BACK.equalsIgnoreCase(folderName)) {
            return VideoItem.CameraSubtype.BACK;
        }
        return VideoItem.CameraSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.CameraSubtype inferCameraSubtypeFromName(@Nullable String fileName) {
        if (fileName == null) return VideoItem.CameraSubtype.UNKNOWN;
        if (fileName.startsWith("DualCam_")) {
            return VideoItem.CameraSubtype.DUAL;
        }
        return VideoItem.CameraSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.CameraSubtype resolveCameraSubtype(
            @NonNull VideoItem.CameraSubtype explicitSubtype,
            @Nullable String fileName
    ) {
        if (explicitSubtype != VideoItem.CameraSubtype.UNKNOWN) {
            return explicitSubtype;
        }
        VideoItem.CameraSubtype byName = inferCameraSubtypeFromName(fileName);
        if (byName != VideoItem.CameraSubtype.UNKNOWN) {
            return byName;
        }
        return VideoItem.CameraSubtype.BACK;
    }

    @NonNull
    private VideoItem.CameraSubtype resolveCameraSubtypeFromItem(@NonNull VideoItem item) {
        if (item.cameraSubtype != null && item.cameraSubtype != VideoItem.CameraSubtype.UNKNOWN) {
            return item.cameraSubtype;
        }
        VideoItem.CameraSubtype byUri = inferCameraSubtypeFromUri(item.uri);
        if (byUri != VideoItem.CameraSubtype.UNKNOWN) {
            return byUri;
        }
        return resolveCameraSubtype(VideoItem.CameraSubtype.UNKNOWN, item.displayName);
    }

    @NonNull
    private VideoItem.CameraSubtype inferCameraSubtypeFromUri(@Nullable Uri uri) {
        if (uri == null) return VideoItem.CameraSubtype.UNKNOWN;
        String value = uri.toString();
        if (value.contains("/" + Constants.RECORDING_SUBDIR_CAMERA + "/" + Constants.RECORDING_SUBDIR_CAMERA_FRONT + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_CAMERA + "%2F" + Constants.RECORDING_SUBDIR_CAMERA_FRONT + "%2F")) {
            return VideoItem.CameraSubtype.FRONT;
        }
        if (value.contains("/" + Constants.RECORDING_SUBDIR_CAMERA + "/" + Constants.RECORDING_SUBDIR_CAMERA_DUAL + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_CAMERA + "%2F" + Constants.RECORDING_SUBDIR_CAMERA_DUAL + "%2F")
                || value.contains("/" + Constants.RECORDING_SUBDIR_DUAL + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_DUAL + "%2F")) {
            return VideoItem.CameraSubtype.DUAL;
        }
        if (value.contains("/" + Constants.RECORDING_SUBDIR_CAMERA + "/" + Constants.RECORDING_SUBDIR_CAMERA_BACK + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_CAMERA + "%2F" + Constants.RECORDING_SUBDIR_CAMERA_BACK + "%2F")) {
            return VideoItem.CameraSubtype.BACK;
        }
        return VideoItem.CameraSubtype.UNKNOWN;
    }

    private VideoItem.Category inferCategoryFromLegacyName(@Nullable String fileName) {
        if (fileName == null) return VideoItem.Category.UNKNOWN;
        if (fileName.startsWith(Constants.RECORDING_DIRECTORY + "_")) return VideoItem.Category.CAMERA;
        if (fileName.startsWith("DualCam_")) return VideoItem.Category.CAMERA;
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADREC)) return VideoItem.Category.SCREEN;
        if (fileName.startsWith("Faditor_")) return VideoItem.Category.FADITOR;
        if (fileName.startsWith("Stream_")) return VideoItem.Category.STREAM;
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADSHOT)) return VideoItem.Category.SHOT;
        return VideoItem.Category.UNKNOWN;
    }

    @NonNull
    private VideoItem.FaditorSubtype inferFaditorSubtypeFromFolder(@Nullable String folderName) {
        if (folderName == null) return VideoItem.FaditorSubtype.UNKNOWN;
        if (Constants.RECORDING_SUBDIR_FADITOR_CONVERTED.equalsIgnoreCase(folderName)) {
            return VideoItem.FaditorSubtype.CONVERTED;
        }
        if (Constants.RECORDING_SUBDIR_FADITOR_MERGE.equalsIgnoreCase(folderName)) {
            return VideoItem.FaditorSubtype.MERGE;
        }
        return VideoItem.FaditorSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.FaditorSubtype inferFaditorSubtypeFromName(@Nullable String fileName) {
        if (fileName == null) return VideoItem.FaditorSubtype.UNKNOWN;
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADITOR_STANDARD)) {
            return VideoItem.FaditorSubtype.CONVERTED;
        }
        if (fileName.startsWith(Constants.RECORDING_FILE_PREFIX_FADITOR_MERGE)) {
            return VideoItem.FaditorSubtype.MERGE;
        }
        return VideoItem.FaditorSubtype.UNKNOWN;
    }

    @NonNull
    private VideoItem.FaditorSubtype resolveFaditorSubtype(
            @NonNull VideoItem.FaditorSubtype explicitSubtype,
            @Nullable String fileName
    ) {
        if (explicitSubtype != VideoItem.FaditorSubtype.UNKNOWN) {
            return explicitSubtype;
        }
        VideoItem.FaditorSubtype byName = inferFaditorSubtypeFromName(fileName);
        if (byName != VideoItem.FaditorSubtype.UNKNOWN) {
            return byName;
        }
        return VideoItem.FaditorSubtype.OTHER;
    }

    @NonNull
    private VideoItem.FaditorSubtype resolveFaditorSubtypeFromItem(@NonNull VideoItem item) {
        if (item.faditorSubtype != null && item.faditorSubtype != VideoItem.FaditorSubtype.UNKNOWN) {
            return item.faditorSubtype;
        }
        VideoItem.FaditorSubtype byUri = inferFaditorSubtypeFromUri(item.uri);
        if (byUri != VideoItem.FaditorSubtype.UNKNOWN) {
            return byUri;
        }
        return resolveFaditorSubtype(VideoItem.FaditorSubtype.UNKNOWN, item.displayName);
    }

    @NonNull
    private VideoItem.FaditorSubtype inferFaditorSubtypeFromUri(@Nullable Uri uri) {
        if (uri == null) return VideoItem.FaditorSubtype.UNKNOWN;
        String value = uri.toString();
        if (value.contains("/" + Constants.RECORDING_SUBDIR_FADITOR + "/" + Constants.RECORDING_SUBDIR_FADITOR_CONVERTED + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_FADITOR + "%2F" + Constants.RECORDING_SUBDIR_FADITOR_CONVERTED + "%2F")) {
            return VideoItem.FaditorSubtype.CONVERTED;
        }
        if (value.contains("/" + Constants.RECORDING_SUBDIR_FADITOR + "/" + Constants.RECORDING_SUBDIR_FADITOR_MERGE + "/")
                || value.contains("%2F" + Constants.RECORDING_SUBDIR_FADITOR + "%2F" + Constants.RECORDING_SUBDIR_FADITOR_MERGE + "%2F")) {
            return VideoItem.FaditorSubtype.MERGE;
        }
        return VideoItem.FaditorSubtype.UNKNOWN;
    }

    private void addSafCategoryFiles(
            @NonNull List<SafCandidate> out,
            @NonNull DocumentFile baseDir,
            @NonNull String childFolderName,
            @NonNull VideoItem.Category category
    ) {
        DocumentFile childDir = RecordingStoragePaths.findOrCreateChildDirectory(baseDir, childFolderName, false);
        if (childDir == null || !childDir.isDirectory() || !childDir.canRead()) {
            return;
        }
        if (category == VideoItem.Category.CAMERA) {
            addSafCameraFiles(out, childDir);
            return;
        }
        if (category == VideoItem.Category.SHOT) {
            addSafShotFiles(out, childDir);
            return;
        }
        if (category == VideoItem.Category.FADITOR) {
            addSafFaditorFiles(out, childDir);
            return;
        }
        DocumentFile[] files = childDir.listFiles();
        if (files == null) {
            return;
        }
        for (DocumentFile file : files) {
            if (file != null && file.isFile()) {
                out.add(new SafCandidate(file, category));
            }
        }
    }

    private void addSafCameraFiles(@NonNull List<SafCandidate> out, @NonNull DocumentFile cameraRoot) {
        DocumentFile[] entries = cameraRoot.listFiles();
        if (entries == null) return;
        for (DocumentFile entry : entries) {
            if (entry == null) continue;
            if (entry.isFile()) {
                out.add(new SafCandidate(
                        entry,
                        VideoItem.Category.CAMERA,
                        VideoItem.ShotSubtype.UNKNOWN,
                        inferCameraSubtypeFromName(entry.getName())));
                continue;
            }
            if (!entry.isDirectory()) continue;
            VideoItem.CameraSubtype subtype = inferCameraSubtypeFromFolder(entry.getName());
            DocumentFile[] nested = entry.listFiles();
            if (nested == null) continue;
            for (DocumentFile nestedFile : nested) {
                if (nestedFile != null && nestedFile.isFile()) {
                    out.add(new SafCandidate(
                            nestedFile,
                            VideoItem.Category.CAMERA,
                            VideoItem.ShotSubtype.UNKNOWN,
                            subtype));
                }
            }
        }
    }

    private void addSafShotFiles(@NonNull List<SafCandidate> out, @NonNull DocumentFile shotRoot) {
        DocumentFile[] entries = shotRoot.listFiles();
        if (entries == null) return;
        for (DocumentFile entry : entries) {
            if (entry == null) continue;
            if (entry.isFile()) {
                out.add(new SafCandidate(entry, VideoItem.Category.SHOT, inferShotSubtypeFromName(entry.getName())));
                continue;
            }
            if (!entry.isDirectory()) continue;
            VideoItem.ShotSubtype subtype = inferShotSubtypeFromFolder(entry.getName());
            DocumentFile[] nested = entry.listFiles();
            if (nested == null) continue;
            for (DocumentFile nestedFile : nested) {
                if (nestedFile != null && nestedFile.isFile()) {
                    out.add(new SafCandidate(nestedFile, VideoItem.Category.SHOT, subtype));
                }
            }
        }
    }

    private void addSafFaditorFiles(@NonNull List<SafCandidate> out, @NonNull DocumentFile faditorRoot) {
        DocumentFile[] entries = faditorRoot.listFiles();
        if (entries == null) return;
        for (DocumentFile entry : entries) {
            if (entry == null) continue;
            if (entry.isFile()) {
                out.add(new SafCandidate(
                        entry,
                        VideoItem.Category.FADITOR,
                        VideoItem.ShotSubtype.UNKNOWN,
                        VideoItem.CameraSubtype.UNKNOWN,
                        inferFaditorSubtypeFromName(entry.getName())));
                continue;
            }
            if (!entry.isDirectory()) continue;
            VideoItem.FaditorSubtype subtype = inferFaditorSubtypeFromFolder(entry.getName());
            DocumentFile[] nested = entry.listFiles();
            if (nested == null) continue;
            for (DocumentFile nestedFile : nested) {
                if (nestedFile != null && nestedFile.isFile()) {
                    out.add(new SafCandidate(
                            nestedFile,
                            VideoItem.Category.FADITOR,
                            VideoItem.ShotSubtype.UNKNOWN,
                            VideoItem.CameraSubtype.UNKNOWN,
                            subtype));
                }
            }
        }
    }

    private void addSafMediaItem(
            @NonNull List<VideoItem> out,
            @NonNull DocumentFile docFile,
            @NonNull VideoItem.Category explicitCategory,
            @NonNull VideoItem.ShotSubtype explicitShotSubtype,
            @NonNull VideoItem.CameraSubtype explicitCameraSubtype,
            @NonNull VideoItem.FaditorSubtype explicitFaditorSubtype
    ) {
        String fileName = docFile.getName();
        VideoItem.MediaType mediaType = inferMediaTypeFromName(fileName);
        if (mediaType == null) {
            return;
        }
        if (fileName != null && fileName.startsWith("temp_")) {
            // Skip temp_ files — OpenGL pipeline no longer uses them
            return;
        }

        VideoItem.Category category = explicitCategory != VideoItem.Category.UNKNOWN
                ? explicitCategory
                : inferCategoryFromLegacyName(fileName);
        long lastModified = docFile.lastModified();
        VideoItem.ShotSubtype shotSubtype = category == VideoItem.Category.SHOT
                ? resolveShotSubtype(explicitShotSubtype, fileName)
                : VideoItem.ShotSubtype.UNKNOWN;
        VideoItem.CameraSubtype cameraSubtype = category == VideoItem.Category.CAMERA
                ? resolveCameraSubtype(explicitCameraSubtype, fileName)
                : VideoItem.CameraSubtype.UNKNOWN;
        VideoItem.FaditorSubtype faditorSubtype = category == VideoItem.Category.FADITOR
                ? resolveFaditorSubtype(explicitFaditorSubtype, fileName)
                : VideoItem.FaditorSubtype.UNKNOWN;
        VideoItem item = new VideoItem(
                docFile.getUri(),
                fileName,
                docFile.length(),
                lastModified,
                category,
                mediaType,
                shotSubtype,
                cameraSubtype,
                faditorSubtype);
        item.isNew = Utils.isVideoConsideredNew(lastModified);
        out.add(item);
    }

    // functionality -----------

    /**
     * Updates navigation FAB visibility and icon based on scroll direction
     */
    private void updateNavigationFab() {
        if (fabScrollNavigation == null || recyclerView == null)
            return;

        RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
        if (layoutManager == null)
            return;

        int totalItemCount = layoutManager.getItemCount();
        if (totalItemCount <= 5) {
            // Hide FAB if there are too few items to need scrolling
            fabScrollNavigation.setVisibility(View.GONE);
            return;
        }

        // Show FAB (actual visibility controlled by animation helpers)
        // Use single drawable and flip based on scroll direction with smooth animation
        fabScrollNavigation.setVisibility(View.VISIBLE);

        // Cancel any running rotation animation
        if (currentRotationAnimator != null && currentRotationAnimator.isRunning()) {
            currentRotationAnimator.cancel();
        }
        float targetRotation;
        String contentDescription;
        if (isScrollingDown) {
            targetRotation = 90f;
            contentDescription = getString(R.string.scroll_to_bottom);
        } else {
            targetRotation = -90f;
            contentDescription = getString(R.string.scroll_to_top);
        }
        float currentRotation = fabScrollNavigation.getRotation();
        if (Math.abs(currentRotation - targetRotation) > 1f) {
            currentRotationAnimator = ObjectAnimator.ofFloat(fabScrollNavigation, "rotation", currentRotation,
                    targetRotation);
            currentRotationAnimator.setDuration(300);
            currentRotationAnimator.setInterpolator(new android.view.animation.OvershootInterpolator(0.3f));
            currentRotationAnimator.start();
        } else {
            fabScrollNavigation.setRotation(targetRotation);
        }
        fabScrollNavigation.setContentDescription(contentDescription);
    }

    /**
     * Handles navigation FAB click - scrolls based on current scroll direction
     */
    private void handleNavigationFabClick() {
        if (recyclerView == null)
            return;

        RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
        if (layoutManager == null)
            return;

        int totalItemCount = layoutManager.getItemCount();
        if (totalItemCount == 0)
            return;

        // Vibrate for feedback
        vibrate();

        // Scroll based on current scroll direction (what the icon is indicating)
        if (isScrollingDown) {
            // FAB shows down arrow - scroll to bottom
            recyclerView.smoothScrollToPosition(totalItemCount - 1);
            FLog.d(TAG, "Navigation FAB: Scrolling to bottom (user was scrolling down)");
        } else {
            // FAB shows up arrow - scroll to top
            recyclerView.smoothScrollToPosition(0);
            FLog.d(TAG, "Navigation FAB: Scrolling to top (user was scrolling up)");
        }

        // Update FAB icon after a short delay to reflect new position
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            updateNavigationFab();
        }, 500);
    }

    // (No delayed hide) Fade animation helper
    private void showNavigationFab() {
        if (fabScrollNavigation == null)
            return;
        // Ensure fully visible
        if (fabScrollNavigation.getVisibility() != View.VISIBLE) {
            fabScrollNavigation.setAlpha(0f);
            fabScrollNavigation.setVisibility(View.VISIBLE);
            // Apply dark gray background color
            try {
                int darkGrayColor = ContextCompat.getColor(requireContext(), R.color.gray_button_filled);
                fabScrollNavigation.setBackgroundTintList(android.content.res.ColorStateList.valueOf(darkGrayColor));
            } catch (Exception ignored) {
            }
            fabScrollNavigation.animate().alpha(1f).setDuration(200).start();
        } else {
            fabScrollNavigation.animate().alpha(1f).setDuration(150).start();
        }
    }

}
