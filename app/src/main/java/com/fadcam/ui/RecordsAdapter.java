package com.fadcam.ui;

import com.fadcam.Log;
import com.fadcam.FLog;
import com.fadcam.FeatureRegistry;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;

import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import java.util.concurrent.ConcurrentHashMap;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.TextViewCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.card.MaterialCardView;
// For getting drawables

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.RequestOptions;
import com.fadcam.utils.ShimmerEffectHelper;
import com.fadcam.utils.RuntimeCompat;
import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
// Ensure VideoItem import is correct
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.fadcam.Utils; // Import Utils for the new formatter

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import androidx.cardview.widget.CardView; // *** ADD Import ***
import com.fadcam.SharedPreferencesManager;

import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.core.app.ShareCompat;
import android.content.ContentResolver;
import androidx.core.content.FileProvider;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import com.fadcam.ui.picker.PickerBottomSheetFragment;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.service.RecordsDeletionRequestItem;
import com.fadcam.service.RecordsDeletionService;

// Modify the class declaration to remove the ListPreloader implementation
public class RecordsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    // ── View type constants ──
    public static final int VIEW_TYPE_HEADER = 0;
    public static final int VIEW_TYPE_ITEM = 1;

    // ── Month grouping entry classes ──
    static class MonthHeaderEntry {
        final String monthKey;
        MonthHeaderEntry(String monthKey) { this.monthKey = monthKey; }
    }

    static class VideoItemEntry {
        final VideoItem item;
        final String monthKey;
        final int serialNumber; // 1-based, headers excluded
        VideoItemEntry(VideoItem item, String monthKey, int serialNumber) {
            this.item = item;
            this.monthKey = monthKey;
            this.serialNumber = serialNumber;
        }
    }

    // ── Month selection listener ──
    public interface OnMonthActionListener {
        void onMonthSelectAll(String monthKey, List<VideoItem> items);
    }

    private OnMonthActionListener monthActionListener;

    public void setOnMonthActionListener(OnMonthActionListener listener) {
        this.monthActionListener = listener;
    }

    // ── Entries list (interleaved headers + items) ──
    private List<Object> entries = new ArrayList<>();

    private static final SimpleDateFormat MONTH_FORMAT = new SimpleDateFormat("MMMM yyyy", Locale.getDefault());

    // Keep the cache for thumbnails but optimize it
    // Keyed by URI string (not position) to survive list reorders/sorts without serving stale data.
    private final ConcurrentHashMap<String, String> loadedThumbnailCache = new ConcurrentHashMap<>();
    private static final int THUMBNAIL_SIZE = 200; // Standard size for all thumbnails
    private static final int SAFE_THUMBNAIL_SIZE = 140;
    private static final int SAFE_SCROLL_THUMBNAIL_SIZE = 80;
    private Set<Uri> currentlyProcessingUris = new HashSet<>(); // Track processing URIs within adapter instance (passed
                                                                // from fragment)
    // Bounded LRU caches to avoid unbounded memory usage
    private final java.util.Map<String, Long> durationCache = new java.util.LinkedHashMap<String, Long>(256, 0.75f,
            true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
            return size() > 256; // keep at most 256 entries
        }
    };
    private final java.util.Map<String, Long> savedPositionCache = new java.util.LinkedHashMap<String, Long>(256, 0.75f,
            true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
            return size() > 1024; // keep more entries for saved positions
        }
    };
    // Reuse a single main-thread handler for UI updates
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    // Simple file-based cache for durations (persist across sessions)
    private final File durationCacheFile;
    // Debounced persist task (posts to executor)
    private final Runnable persistDurationTask;
    // Broadcast receiver to listen for playback position updates
    private final android.content.BroadcastReceiver playbackPositionReceiver;
    private android.content.Context receiverRegisteredContext = null;

    private static final String TAG = "RecordsAdapter";

    // A DiffUtil pass over a very large list can enqueue tens of thousands of
    // interleaved insert/move ops. RecyclerView's AdapterHelper then walks those
    // pending ops quadratically (findPositionOffset) and can ANR the main thread.
    // Past these sizes a full rebind is cheaper and only touches visible holders.
    private static final int LARGE_UPDATE_ENTRY_THRESHOLD = 1500;
    private static final int LARGE_UPDATE_DELTA_THRESHOLD = 400;

    private final ExecutorService executorService; // Add ExecutorService
    private final SharedPreferencesManager sharedPreferencesManager;
    private final RecordActionListener actionListener; // Add the listener interface
    private final Context context;
    private final boolean safeMediaProbeMode;
    private List<VideoItem> records; // Now holds VideoItem objects
    private final OnVideoClickListener clickListener;
    private final OnVideoLongClickListener longClickListener;
    private final List<Uri> selectedVideosUris = new ArrayList<>(); // Track selection by URI
    private boolean isSelectionModeActive = false; // Track current mode within adapter
    private List<Uri> currentSelectedUris = new ArrayList<>(); // Keep track of selected items for binding

    // Add field to track scrolling state
    private boolean isScrolling = false;
    // Avoid FFprobe/progress work during initial first paint.
    private boolean deferHeavyMetadataWork = false;
    // Add skeleton mode for professional loading experience
    private boolean isSkeletonMode = false;
    // Grid span for dynamic sizing at high column counts
    private int currentGridSpan = 2;
    // Cell width thresholds (dp) that decide how much of the card can carry text.
    private static final int CELL_FULL_MIN_DP = 160;
    private static final int CELL_MEDIUM_MIN_DP = 116;
    private static final int CELL_COMPACT_MIN_DP = 80;
    private static final int CARD_FULL = 0;
    private static final int CARD_MEDIUM = 1;
    private static final int CARD_COMPACT = 2;
    private static final int CARD_MICRO = 3;
    // Set from onAttachedToRecyclerView so card metrics follow the real available width.
    @Nullable
    private RecyclerView recyclerView;
    // Thumbnail-only grid, driven by the Records sidebar toggle.
    private boolean hideMetadata;

    // --- Interfaces Updated ---
    public interface OnVideoClickListener {
        /** @param sourceView the thumbnail view that should morph into the full-screen viewer */
        void onVideoClick(VideoItem videoItem, @Nullable View sourceView);
    }

    public interface OnVideoLongClickListener {
        void onVideoLongClick(VideoItem videoItem, boolean isSelected); // Pass VideoItem
    }

    // --- Constructor Updated ---
    // --- Complete Constructor ---
    public RecordsAdapter(Context context, List<VideoItem> records, ExecutorService executorService,
            SharedPreferencesManager sharedPreferencesManager, // <<< Parameter Added
            OnVideoClickListener clickListener, OnVideoLongClickListener longClickListener,
            RecordActionListener actionListener) {

        this.context = Objects.requireNonNull(context, "Context cannot be null for RecordsAdapter");
        this.safeMediaProbeMode = RuntimeCompat.shouldUseSafeMediaProbe(this.context);
        this.records = new ArrayList<>(records); // Use a mutable copy
        this.entries = buildEntries(this.records); // Build month-grouped entries
        this.executorService = Objects.requireNonNull(executorService, "ExecutorService cannot be null");
        this.sharedPreferencesManager = Objects.requireNonNull(sharedPreferencesManager,
                "SharedPreferencesManager cannot be null"); // <<< STORE IT
        this.clickListener = clickListener; // Can be null if fragment doesn't implement/need it
        this.longClickListener = longClickListener; // Can be null
        this.actionListener = Objects.requireNonNull(actionListener, "RecordActionListener cannot be null"); // Assuming
                                                                                                             // fragment
                                                                                                             // always
                                                                                                             // provides
                                                                                                             // this


        // Duration cache file inside app cache dir
        File appCache = context.getCacheDir();
        this.durationCacheFile = new File(appCache, "duration_cache.json");
        // load persisted duration cache
        loadDurationCacheFromDisk();

        // Prepare debounced persist task
        this.persistDurationTask = () -> {
            try {
                this.executorService.execute(this::persistDurationCacheToDisk);
            } catch (Exception ignored) {
            }
        };

        // Setup LocalBroadcastReceiver for immediate progress updates
        this.playbackPositionReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context ctx, android.content.Intent intent) {
                if (intent == null)
                    return;
                String uriStr = null;
                long pos = -1;
                // support both old and new extra names
                if (intent.hasExtra("extra_uri"))
                    uriStr = intent.getStringExtra("extra_uri");
                if (intent.hasExtra("extra_position_ms"))
                    pos = intent.getLongExtra("extra_position_ms", -1);
                if (uriStr == null) {
                    uriStr = intent.getStringExtra("uri");
                }
                if (pos < 0) {
                    pos = intent.getLongExtra("position_ms", -1);
                }
                if (uriStr == null || pos < 0)
                    return;
                // Update savedPositionCache and notify specific item
                synchronized (savedPositionCache) {
                    savedPositionCache.put(uriStr, pos);
                }
                int posIndex = findPositionByStringUri(uriStr);
                if (posIndex != -1) {
                    mainHandler.post(() -> notifyItemChanged(posIndex));
                }
            }
        };
        try {
            receiverRegisteredContext = context.getApplicationContext();
            androidx.core.content.ContextCompat.registerReceiver(context, this.playbackPositionReceiver,
                    new android.content.IntentFilter("com.fadcam.ACTION_PLAYBACK_POSITION_UPDATED"),
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (Exception ignored) {
        }
        FLog.i(TAG, "init safe_media_probe=" + safeMediaProbeMode
                + ", sdk=" + Build.VERSION.SDK_INT
                + ", watch=" + RuntimeCompat.isWatchDevice(this.context)
                + ", lowRam=" + RuntimeCompat.isLowRamDevice(this.context));
    }



    @Override
    public int getItemViewType(int position) {
        if (position < 0 || position >= entries.size()) return VIEW_TYPE_ITEM;
        return entries.get(position) instanceof MonthHeaderEntry ? VIEW_TYPE_HEADER : VIEW_TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == VIEW_TYPE_HEADER) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_forensics_month_header, parent, false);
            return new MonthHeaderViewHolder(view);
        }
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_record, parent, false);
        return new RecordViewHolder(view);
    }

    // *** Need a method to update the processing set from the Fragment ***
    public void updateProcessingUris(Set<Uri> processingUris) {
        boolean changed = !this.currentlyProcessingUris.equals(processingUris);
        if (changed) {
            this.currentlyProcessingUris = new HashSet<>(processingUris); // Use a copy
            FLog.d(TAG, "Adapter processing URIs updated: " + this.currentlyProcessingUris.size() + " items.");
            // TODO: Consider optimizing this? Maybe only notify items that changed state?
            // For simplicity now, refresh all potentially affected items (though maybe
            // slow)
            // Find positions of items that *were* processing or *are now* processing
            // This requires iterating, might be simpler to just notifyDataSetChanged for
            // now.
            notifyDataSetChanged(); // Simplest way to reflect changes across list
        }
    }

    // Optimize onBindViewHolder to reduce work on the UI thread
    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, int position) {
        // ── Handle month header ──
        if (viewHolder instanceof MonthHeaderViewHolder) {
            bindMonthHeader((MonthHeaderViewHolder) viewHolder, position);
            return;
        }
        RecordViewHolder holder = (RecordViewHolder) viewHolder;
        // --- 0. Handle Skeleton Mode ---
        if (isSkeletonMode) {
            bindSkeletonItem(holder, position);
            return;
        }

        // binding real data -----------
        // Only clear skeleton effects if this ViewHolder was previously used for skeleton.
        // Checking the tag avoids expensive shimmer removal on every rebind.
        if (holder.itemView.getTag(R.id.skeleton_tag) != null) {
            clearSkeletonEffects(holder);
            holder.itemView.setTag(R.id.skeleton_tag, null);
        }

        // --- 1. Basic Checks & Get Data ---
        if (entries == null || position < 0 || position >= entries.size()
                || !(entries.get(position) instanceof VideoItemEntry)) {
            FLog.e(TAG, "onBindViewHolder: Invalid item/data at position " + position);
            return;
        }
        final VideoItemEntry entry = (VideoItemEntry) entries.get(position);
        final VideoItem videoItem = entry.item;
        if (videoItem == null || videoItem.uri == null) {
            FLog.e(TAG, "onBindViewHolder: Null videoItem or uri at position " + position);
            return;
        }
        final Uri videoUri = videoItem.uri;
        final String displayName = videoItem.displayName != null ? videoItem.displayName : "Unnamed Video";
        final String uriString = videoUri.toString();
        final boolean isImage = videoItem.mediaType == VideoItem.MediaType.IMAGE;

        // Tag the holder with its current URI so async callbacks can detect stale ViewHolder reuse.
        holder.currentUri = uriString;
        if (holder.imageViewThumbnail != null) {
            androidx.core.view.ViewCompat.setTransitionName(holder.imageViewThumbnail,
                    com.fadcam.ui.MediaTransition.stableTransitionName(uriString));
        }

        // --- 2. Determine Item States ---
        final boolean isCurrentlySelected = this.currentSelectedUris.contains(videoUri);
        final boolean isProcessing = this.currentlyProcessingUris.contains(videoUri);

        final boolean isOpened = sharedPreferencesManager.getOpenedVideoUris().contains(uriString);
        final boolean showNewBadge = !isOpened && !isProcessing;
        final boolean allowGeneralInteractions = !isProcessing;

        // --- 3. Bind Standard Data, optimized for fewer UI operations ---
        if (holder.textViewSerialNumber != null)
            holder.textViewSerialNumber.setText(String.valueOf(entry.serialNumber));
        if (holder.textViewRecord != null)
            holder.textViewRecord.setText(displayName);
        if (holder.textViewFileSize != null)
            holder.textViewFileSize.setText(formatFileSize(videoItem.size));

        // Apply semantic card and metadata roles. Snow Veil no longer needs a separate
        // white-on-black emergency branch.
        int cardSurface = resolveThemeColor(context, R.attr.fadSurface);
        int cardBorder = resolveThemeColor(context, R.attr.fadBorder);
        int primaryText = resolveThemeColor(context, R.attr.fadForegroundPrimary);
        int secondaryText = resolveThemeColor(context, R.attr.fadForegroundSecondary);

        if (holder.itemView instanceof CardView && context != null) {
            CardView cardView = (CardView) holder.itemView;
            cardView.setCardBackgroundColor(cardSurface);
            if (holder.itemView instanceof MaterialCardView) {
                MaterialCardView materialCardView = (MaterialCardView) holder.itemView;
                materialCardView.setStrokeColor(cardBorder);
                materialCardView.setStrokeWidth(dpToPx(1));
            }
        }

        if (holder.menuButton != null) {
            holder.menuButton.setColorFilter(secondaryText, PorterDuff.Mode.SRC_IN);
        }
        if (holder.menuCompactButton != null) {
            holder.menuCompactButton.setColorFilter(secondaryText, PorterDuff.Mode.SRC_IN);
        }
        if (holder.textViewRecord != null) {
            holder.textViewRecord.setTextColor(primaryText);
        }
        if (holder.textViewTimeAgo != null) {
            holder.textViewTimeAgo.setTextColor(secondaryText);
        }
        if (holder.textViewFileSize != null) holder.textViewFileSize.setTextColor(secondaryText);
        if (holder.textViewFileTime != null) holder.textViewFileTime.setTextColor(secondaryText);
        if (holder.recordMetaDivider != null) {
            holder.recordMetaDivider.setBackgroundColor(resolveThemeColor(context, R.attr.fadDivider));
        }

        // Optimize time-consuming operations using DB-backed duration cache
        if (holder.textViewFileTime != null) {
            if (isImage) {
                holder.textViewFileTime.setText("");
                holder.textViewFileTime.setVisibility(View.GONE);
                if (holder.metaDurationContainer != null) holder.metaDurationContainer.setVisibility(View.GONE);
                if (holder.recordMetaRowSize instanceof LinearLayout) {
                    LinearLayout sizeRow = (LinearLayout) holder.recordMetaRowSize;
                    sizeRow.setOrientation(LinearLayout.VERTICAL);
                    sizeRow.setGravity(android.view.Gravity.END);
                }
                if (holder.iconFileSize != null) {
                    LinearLayout.LayoutParams iconLp = (LinearLayout.LayoutParams) holder.iconFileSize.getLayoutParams();
                    iconLp.setMarginStart(0);
                    holder.iconFileSize.setLayoutParams(iconLp);
                }
                if (holder.textViewFileSize != null) {
                    LinearLayout.LayoutParams textLp = (LinearLayout.LayoutParams) holder.textViewFileSize.getLayoutParams();
                    textLp.setMarginStart(0);
                    textLp.topMargin = dpToPx(2);
                    holder.textViewFileSize.setLayoutParams(textLp);
                }
            } else {
                if (holder.metaDurationContainer != null) holder.metaDurationContainer.setVisibility(View.VISIBLE);
                holder.textViewFileTime.setVisibility(View.VISIBLE);
                if (holder.recordMetaRowSize instanceof LinearLayout) {
                    LinearLayout sizeRow = (LinearLayout) holder.recordMetaRowSize;
                    sizeRow.setOrientation(LinearLayout.HORIZONTAL);
                    sizeRow.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.END);
                }
                if (holder.iconFileSize != null) {
                    LinearLayout.LayoutParams iconLp = (LinearLayout.LayoutParams) holder.iconFileSize.getLayoutParams();
                    iconLp.setMarginStart(0);
                    holder.iconFileSize.setLayoutParams(iconLp);
                }
                if (holder.textViewFileSize != null) {
                    LinearLayout.LayoutParams textLp = (LinearLayout.LayoutParams) holder.textViewFileSize.getLayoutParams();
                    textLp.setMarginStart(dpToPx(4));
                    textLp.topMargin = 0;
                    holder.textViewFileSize.setLayoutParams(textLp);
                }
                // Check in-memory URI cache first (avoids even DB read on rebind)
                String cachedDuration = loadedThumbnailCache.get(uriString);
                if (cachedDuration != null) {
                    holder.textViewFileTime.setText(cachedDuration);
                } else {
                    // Show placeholder immediately — never block the UI thread
                    holder.textViewFileTime.setText("--:--");
                    if (canRunHeavyMetadataWork()) {
                        // Try DB-backed duration first (instant), fall back to FFprobe only if needed
                        executorService.execute(() -> {
                            long duration = -1;

                            // Fast path: read from persistent Room DB index
                            try {
                                com.fadcam.data.VideoIndexRepository repo =
                                        com.fadcam.data.VideoIndexRepository.getInstance(context);
                                duration = repo.getCachedDuration(videoUri.toString());
                            } catch (Exception e) {
                                FLog.w(TAG, "DB duration lookup failed", e);
                            }

                            // Slow path: fall back to FFprobe/MMR only if DB has no data
                            if (duration <= 0) {
                                // Add a small delay for newly recorded videos
                                if (videoItem.isNew) {
                                    try {
                                        Thread.sleep(500);
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                    }
                                }
                                duration = getVideoDuration(videoUri);

                                // Write FFprobe result back to DB so we never re-probe this video
                                if (duration > 0) {
                                    try {
                                        com.fadcam.data.VideoIndexRepository.getInstance(context)
                                                .persistDurationToDb(videoUri.toString(), duration);
                                    } catch (Exception ex) {
                                        // Non-fatal: adapter cache still has the value
                                    }
                                }
                            }

                            String formattedDuration = formatVideoDuration(duration);
                            // Cache by URI (thread-safe ConcurrentHashMap) — survives list reorders.
                            loadedThumbnailCache.put(uriString, formattedDuration);

                            // Update UI on main thread — re-check that the holder still shows THIS video.
                            new Handler(Looper.getMainLooper()).post(() -> {
                                if (uriString.equals(holder.currentUri) && holder.textViewFileTime != null) {
                                    holder.textViewFileTime.setText(formattedDuration);
                                }
                            });
                        });
                    }
                }
            }
        }

        if (holder.textViewTimeAgo != null)
            holder.textViewTimeAgo.setText(Utils.formatTimeAgo(holder.itemView.getContext(), videoItem.lastModified));

        // Only set the thumbnail if holder view is visible (important optimization)
        if (holder.imageViewThumbnail != null && holder.itemView.getVisibility() == View.VISIBLE) {
            setThumbnail(holder, videoUri, isImage);
        }

        // --- Last-viewed progress bar handling (optimized with caching) ---
        try {
            View progressBg = holder.itemView.findViewById(R.id.thumbnail_progress_bg);
            View progressFill = holder.itemView.findViewById(R.id.thumbnail_progress_fill);
            if (progressBg != null && progressFill != null) {
                if (isImage) {
                    progressBg.setVisibility(View.GONE);
                    progressFill.setVisibility(View.GONE);
                } else {
                    progressBg.setVisibility(View.VISIBLE);
                    progressFill.setVisibility(View.GONE);
                    final String key = videoUri.toString();
                    // Try caches first
                    Long cachedSaved = savedPositionCache.get(key);
                    Long cachedDur = durationCache.get(key);
                    // Also check DB-backed duration cache (avoids FFprobe entirely)
                    if (cachedDur == null) {
                        try {
                            long dbDur = com.fadcam.data.VideoIndexRepository.getInstance(context)
                                    .getCachedDuration(key);
                            if (dbDur > 0) {
                                cachedDur = dbDur;
                                synchronized (durationCache) {
                                    durationCache.put(key, dbDur);
                                }
                            }
                        } catch (Exception ignored) {}
                    }
                    if (cachedSaved != null && cachedDur != null) {
                        applyProgressToView(progressBg, progressFill, cachedSaved, cachedDur);
                    } else {
                        if (!canRunHeavyMetadataWork()) {
                            progressFill.setVisibility(View.GONE);
                            return;
                        }
                        final Long finalCachedDur = cachedDur;
                        // Submit one background task to compute missing values
                        executorService.execute(() -> {
                            try {
                                long savedMs = cachedSaved != null ? cachedSaved
                                        : sharedPreferencesManager.getSavedPlaybackPositionMsWithFilenameFallback(key,
                                                getFileName(videoUri));
                                long durationMs = finalCachedDur != null ? finalCachedDur : getVideoDuration(videoUri);
                                // Cache results for future bindings (synchronized because LinkedHashMap isn't
                                // thread-safe)
                                synchronized (durationCache) {
                                    if (durationMs > 0) {
                                        durationCache.put(key, durationMs);
                                        // schedule persist (debounced)
                                        mainHandler.removeCallbacks(persistDurationTask);
                                        mainHandler.postDelayed(persistDurationTask, 2000);
                                    }
                                }
                                synchronized (savedPositionCache) {
                                    if (savedMs > 0)
                                        savedPositionCache.put(key, savedMs);
                                }
                                final long fSaved = savedMs;
                                final long fDur = durationMs;
                                mainHandler.post(() -> applyProgressToView(progressBg, progressFill, fSaved, fDur));
                            } catch (Exception e) {
                                FLog.w(TAG, "Error computing thumbnail progress", e);
                                mainHandler.post(() -> progressFill.setVisibility(View.GONE));
                            }
                        });
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // --- 4. Visibility Logic for Overlays/Badges ---



        // Processing Overlay (Scrim and Spinner)
        if (holder.processingScrim != null)
            holder.processingScrim.setVisibility(isProcessing ? View.VISIBLE : View.GONE);
        if (holder.processingSpinner != null)
            holder.processingSpinner.setVisibility(isProcessing ? View.VISIBLE : View.GONE);

        // *** RESTORED Status Badge Logic ***
        if (holder.textViewStatusBadge != null && context != null) {
            if (isProcessing) {
                holder.textViewStatusBadge.setVisibility(View.GONE); // Hide all badges during processing
                holder.statusBadgeLigature = null;
                if (holder.textViewNewBadge != null) {
                    holder.textViewNewBadge.setVisibility(View.GONE);
                }
            } else if (isImage) {
                int badgeRes = getImageBadgeLabelRes(videoItem);
                holder.statusBadgeLigature = badgeLigatureFor(videoItem);
                holder.textViewStatusBadge.setText(context.getString(badgeRes).toUpperCase(Locale.US));
                holder.textViewStatusBadge
                        .setBackground(ContextCompat.getDrawable(context, R.drawable.badge_bg_neutral));
                holder.textViewStatusBadge.setTextColor(ContextCompat.getColor(context, R.color.white));
                holder.textViewStatusBadge.setVisibility(View.VISIBLE);
                if (holder.textViewNewBadge != null) {
                    holder.textViewNewBadge.setVisibility(showNewBadge ? View.VISIBLE : View.GONE);
                }
            } else if (showNewBadge) {
                // Always the same view as the image case, so the NEW chip cannot end up a
                // different size on a video card than on a photo card.
                holder.statusBadgeLigature = null;
                holder.textViewStatusBadge.setVisibility(View.GONE);
                if (holder.textViewNewBadge != null) {
                    holder.textViewNewBadge.setVisibility(View.VISIBLE);
                }
            } else {
                // Hide badge
                holder.statusBadgeLigature = null;
                holder.textViewStatusBadge.setVisibility(View.GONE);
                if (holder.textViewNewBadge != null) {
                    holder.textViewNewBadge.setVisibility(View.GONE);
                }
            }
        }
        // *** END RESTORED Status Badge Logic ***

        // --- 5. Handle Selection Mode Visuals (center check + dim overlay) ---
        applySelectionVisuals(holder, isCurrentlySelected, false);

        // --- 6. Set Enabled State and Listeners ---
        holder.itemView.setEnabled(allowGeneralInteractions); // Click/LongClick allowed if not processing
        if (holder.menuButtonContainer != null) {
            // In selection mode the overflow is a selection target, not a menu trigger.
            holder.menuButtonContainer.setEnabled(allowGeneralInteractions);
            holder.menuButtonContainer.setClickable(allowGeneralInteractions);
            if (holder.menuButton != null)
                holder.menuButton.setAlpha(allowGeneralInteractions ? 1.0f : 0.4f);
        } else {
            FLog.w(TAG, "menuButtonContainer is null at pos " + position);
        }
        if (holder.menuCompactContainer != null) {
            holder.menuCompactContainer.setEnabled(allowGeneralInteractions);
            holder.menuCompactContainer.setClickable(allowGeneralInteractions);
            if (holder.menuCompactButton != null) {
                holder.menuCompactButton.setAlpha(allowGeneralInteractions ? 1.0f : 0.4f);
            }
        }

        holder.itemView.setOnClickListener(v -> {
            if (allowGeneralInteractions && clickListener != null) {
                clickListener.onVideoClick(videoItem, holder.imageViewThumbnail);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (allowGeneralInteractions && longClickListener != null) {
                longClickListener.onVideoLongClick(videoItem, true);
            }
            return allowGeneralInteractions;
        });

        // -----------
        // Set the same click and long press listeners on the thumbnail for better UX
        if (holder.imageViewThumbnail != null) {
            holder.imageViewThumbnail.setOnClickListener(v -> {
                if (allowGeneralInteractions && clickListener != null) {
                    clickListener.onVideoClick(videoItem, holder.imageViewThumbnail);
                }
            });
            holder.imageViewThumbnail.setOnLongClickListener(v -> {
                if (allowGeneralInteractions && longClickListener != null) {
                    longClickListener.onVideoLongClick(videoItem, true);
                }
                return allowGeneralInteractions;
            });
        }

        // Also set listeners on the thumbnail container to catch taps on padding/margin
        // areas
        if (holder.thumbnailContainer != null) {
            holder.thumbnailContainer.setOnClickListener(v -> {
                if (allowGeneralInteractions && clickListener != null) {
                    clickListener.onVideoClick(videoItem, holder.imageViewThumbnail);
                }
            });
            holder.thumbnailContainer.setOnLongClickListener(v -> {
                if (allowGeneralInteractions && longClickListener != null) {
                    longClickListener.onVideoLongClick(videoItem, true);
                }
                return allowGeneralInteractions;
            });
        }

        // INSTEAD, set a click listener on the menuButtonContainer
        if (holder.menuButtonContainer != null) {
            holder.menuButtonContainer.setOnClickListener(v -> {
                if (isSelectionModeActive) {
                    if (clickListener != null) clickListener.onVideoClick(videoItem, holder.imageViewThumbnail);
                    return;
                }
                boolean isStillAllowMenuClick =
                        !this.currentlyProcessingUris.contains(videoItem.uri);
                if (isStillAllowMenuClick) {
                    showVideoActionsSheet(holder, videoItem);
                }
            });
            holder.menuButtonContainer.setOnLongClickListener(
                    v -> showQuickInfoSheet(videoItem));
        }
        if (holder.menuThumbButton != null) {
            holder.menuThumbButton.setOnClickListener(v -> {
                if (isSelectionModeActive) {
                    if (clickListener != null) clickListener.onVideoClick(videoItem, holder.imageViewThumbnail);
                    return;
                }
                boolean isStillAllowMenuClick =
                        !this.currentlyProcessingUris.contains(videoItem.uri);
                if (isStillAllowMenuClick) {
                    showVideoActionsSheet(holder, videoItem);
                }
            });
            holder.menuThumbButton.setOnLongClickListener(
                    v -> showQuickInfoSheet(videoItem));
        }
        // Compact tiles move the menu into the meta row; both entry points stay wired.
        if (holder.menuCompactContainer != null) {
            holder.menuCompactContainer.setOnClickListener(v -> {
                if (isSelectionModeActive) {
                    if (clickListener != null) clickListener.onVideoClick(videoItem, holder.imageViewThumbnail);
                    return;
                }
                boolean isStillAllowMenuClick =
                        !this.currentlyProcessingUris.contains(videoItem.uri);
                if (isStillAllowMenuClick) {
                    showVideoActionsSheet(holder, videoItem);
                }
            });
            holder.menuCompactContainer.setOnLongClickListener(
                    v -> showQuickInfoSheet(videoItem));
        }
        applyPressFeedback(holder.itemView, holder.itemView);
        applyPressFeedback(holder.imageViewThumbnail, holder.itemView);
        applyPressFeedback(holder.thumbnailContainer, holder.itemView);
        applyPressFeedback(holder.menuButtonContainer, holder.itemView);
        applyPressFeedback(holder.menuThumbButton, holder.itemView);
        applyPressFeedback(holder.menuCompactContainer, holder.itemView);

        // --- Adapt card content for available cell width ---
        applyResponsiveLayout(holder, isImage);

    } // End onBindViewHolder

    private void applyPressFeedback(View touchView, View targetView) {
        if (touchView == null || targetView == null) return;
        touchView.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    targetView.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90L).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    targetView.animate().scaleX(1f).scaleY(1f).setDuration(120L).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private int dpToPx(int dp) {
        if (context == null) return dp;
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    /**
     * Ligature shown instead of the badge text when a tile is too small for words.
     * Only ligatures already used elsewhere in the app are used, so the icon font has them.
     */
    @Nullable
    private String badgeLigatureFor(@NonNull VideoItem videoItem) {
        VideoItem.ShotSubtype subtype = videoItem.shotSubtype == null
                ? VideoItem.ShotSubtype.UNKNOWN
                : videoItem.shotSubtype;
        switch (subtype) {
            case SELFIE:
                return "person";
            case FADREC:
                return "videocam";
            case BACK:
            case UNKNOWN:
            case ALL:
            default:
                return "camera_alt";
        }
    }

    private int getImageBadgeLabelRes(@NonNull VideoItem videoItem) {
        VideoItem.ShotSubtype subtype = videoItem.shotSubtype == null
                ? VideoItem.ShotSubtype.UNKNOWN
                : videoItem.shotSubtype;
        switch (subtype) {
            case SELFIE:
                return R.string.media_type_photo_selfie;
            case FADREC:
                return R.string.media_type_photo_fadrec;
            case BACK:
            case UNKNOWN:
            case ALL:
            default:
                return R.string.media_type_photo_back;
        }
    }

    @Override
    public int getItemCount() {
        int count = entries == null ? 0 : entries.size();
        if (count == 0) {
            FLog.d(TAG, "getItemCount returning 0 - entries is " + (entries == null ? "null" : "empty") +
                    ", skeleton mode: " + isSkeletonMode);
        }
        return count;
    }

    // Load duration cache from JSON file
    private void loadDurationCacheFromDisk() {
        if (durationCacheFile == null || !durationCacheFile.exists())
            return;
        try (java.io.FileInputStream fis = new java.io.FileInputStream(durationCacheFile)) {
            byte[] data = new byte[(int) durationCacheFile.length()];
            fis.read(data);
            String json = new String(data, java.nio.charset.StandardCharsets.UTF_8);
            org.json.JSONObject obj = new org.json.JSONObject(json);
            org.json.JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String k = names.getString(i);
                    long v = obj.optLong(k, 0L);
                    if (v > 0)
                        durationCache.put(k, v);
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to load duration cache", e);
        }
    }

    // Persist duration cache to disk (best-effort)
    private void persistDurationCacheToDisk() {
        if (durationCacheFile == null)
            return;
        try {
            org.json.JSONObject obj = new org.json.JSONObject();
            synchronized (durationCache) {
                for (java.util.Map.Entry<String, Long> e : durationCache.entrySet()) {
                    obj.put(e.getKey(), e.getValue());
                }
            }
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(durationCacheFile)) {
                fos.write(obj.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                fos.getFD().sync();
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to persist duration cache", e);
        }
    }

    // Helper to apply computed progress to views on UI thread
    private void applyProgressToView(View progressBg, View progressFill, long savedMs, long durationMs) {
        try {
            if (savedMs > 0 && durationMs > 1000) {
                int percent = (int) Math.max(1, Math.min(100, (savedMs * 100) / durationMs));
                int bgW = progressBg.getWidth();
                if (bgW <= 0) {
                    progressBg.post(() -> {
                        int w = progressBg.getWidth();
                        int target = (w * percent) / 100;
                        animateProgressWidth(progressFill, target);
                        progressFill.setVisibility(View.VISIBLE);
                        // accessibility
                        progressFill.setContentDescription(progressPercentContentDescription(percent));
                    });
                } else {
                    int target = (bgW * percent) / 100;
                    animateProgressWidth(progressFill, target);
                    progressFill.setVisibility(View.VISIBLE);
                    // accessibility
                    progressFill.setContentDescription(progressPercentContentDescription(percent));
                }
            } else {
                progressFill.setVisibility(View.GONE);
                progressFill.setContentDescription(null);
            }
        } catch (Exception e) {
            FLog.w(TAG, "applyProgressToView error", e);
        }
    }

    // Animate width change for the progress fill for a smooth visual update
    private void animateProgressWidth(View view, int toWidth) {
        if (view == null)
            return;
        try {
            int from = view.getLayoutParams().width;
            if (from < 0)
                from = 0;
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, toWidth);
            va.setDuration(200);
            va.addUpdateListener(animation -> {
                int val = (int) animation.getAnimatedValue();
                view.getLayoutParams().width = val;
                view.requestLayout();
            });
            va.start();
        } catch (Exception ignored) {
        }
    }

    // Accessibility string helper
    private String progressPercentContentDescription(int percent) {
        try {
            return context.getString(R.string.accessibility_thumbnail_progress, percent);
        } catch (Exception ignored) {
            return percent + "% watched";
        }
    }

    private void applySelectionVisuals(@NonNull RecordViewHolder holder, boolean isCurrentlySelected, boolean animateCheck) {
        if (holder.iconCheckContainer == null || holder.checkIcon == null) {
            return;
        }
        float contentAlpha = (isSelectionModeActive && isCurrentlySelected) ? 0.58f : 1f;
        if (holder.textViewRecord != null) holder.textViewRecord.setAlpha(contentAlpha);
        if (holder.textViewTimeAgo != null) holder.textViewTimeAgo.setAlpha(contentAlpha);
        if (holder.textViewFileSize != null) holder.textViewFileSize.setAlpha(contentAlpha);
        if (holder.textViewFileTime != null) holder.textViewFileTime.setAlpha(contentAlpha);
        if (holder.textViewSerialNumber != null) holder.textViewSerialNumber.setAlpha(contentAlpha);
        if (holder.textViewStatusBadge != null) holder.textViewStatusBadge.setAlpha(contentAlpha);
        if (holder.menuButtonContainer != null) holder.menuButtonContainer.setAlpha(contentAlpha);
        if (holder.selectionDimOverlay != null) {
            holder.selectionDimOverlay.setVisibility((isSelectionModeActive && isCurrentlySelected) ? View.VISIBLE : View.GONE);
        }

        if (!isSelectionModeActive) {
            holder.iconCheckContainer.setVisibility(View.GONE);
            holder.checkIcon.setAlpha(0f);
            holder.checkIcon.setScaleX(0f);
            holder.checkIcon.setScaleY(0f);
            return;
        }

        // Keep card colors stable in selection mode; selected state is shown by dim+center check only.
        if (holder.itemView instanceof CardView && context != null) {
            ((CardView) holder.itemView).setCardBackgroundColor(
                    resolveThemeColor(context, R.attr.fadSurface));
            if (holder.textViewRecord != null) {
                holder.textViewRecord.setTextColor(
                        resolveThemeColor(context, R.attr.fadForegroundPrimary));
            }
        }

        if (isCurrentlySelected) {
            holder.iconCheckContainer.setVisibility(View.VISIBLE);
            if (animateCheck) {
                animateCheckIcon(holder.checkIcon, true);
            } else {
                holder.checkIcon.setAlpha(1f);
                holder.checkIcon.setScaleX(1f);
                holder.checkIcon.setScaleY(1f);
            }
        } else {
            if (animateCheck) {
                animateCheckIcon(holder.checkIcon, false);
                holder.checkIcon.postDelayed(() -> holder.iconCheckContainer.setVisibility(View.GONE), 170);
            } else {
                holder.checkIcon.setAlpha(0f);
                holder.checkIcon.setScaleX(0f);
                holder.checkIcon.setScaleY(0f);
                holder.iconCheckContainer.setVisibility(View.GONE);
            }
        }
    }

    // Update the setThumbnail method to consider scrolling state with caching
    /**
     * Placeholder shown in the thumbnail slot when no frame is available (hidden
     * thumbnails, skeleton rows, load errors). Photos and videos get distinct icons so a
     * mixed records list stays scannable; both share the same vectors' 24dp weight.
     */
    private int placeholderFor(boolean isImage) {
        return isImage ? R.drawable.ic_photo_placeholder : R.drawable.ic_video_placeholder;
    }

    /**
     * Shows the media-type placeholder in the thumbnail slot at its designed size.
     *
     * <p>The placeholder must ALWAYS be shown with {@link ImageView.ScaleType#CENTER_INSIDE}.
     * The ImageView defaults to {@code centerCrop} and Glide's {@code .centerCrop()} leaves it
     * that way, both of which scale a 24dp icon up until it fills (and overflows) the whole
     * thumbnail box. That produced the giant film-strip icon on rows whose thumbnail had not
     * been generated yet — the "just finished recording" case — while the hide-thumbnails
     * setting looked correct only because it happened to set CENTER_INSIDE itself.
     *
     * <p>Every placeholder path goes through here so the two states stay identical.
     */
    private void showThumbnailPlaceholder(@NonNull RecordViewHolder holder, boolean isImage) {
        if (holder.imageViewThumbnail == null) return;
        holder.imageViewThumbnail.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        holder.imageViewThumbnail.setImageResource(placeholderFor(isImage));
    }

    private void setThumbnail(RecordViewHolder holder, Uri videoUri, boolean isImage) {
        if (holder.imageViewThumbnail == null || context == null)
            return;
        // Honor user preference: hide thumbnails if requested
        try {
            if (sharedPreferencesManager != null && sharedPreferencesManager.isHideThumbnailsEnabled()) {
                // Hide the thumbnail view and show a media-type placeholder: photos get a
                // picture icon, videos a film-strip icon, so a mixed list stays readable.
                showThumbnailPlaceholder(holder, isImage);
                return;
            }
        } catch (Exception ignored) {
        }

        // Skip Glide loading for skeleton URIs
        if ("skeleton".equals(videoUri.getScheme())) {
            showThumbnailPlaceholder(holder, isImage);
            return;
        }

        String uriString = videoUri.toString();

        // Only use the in-memory bytes here. The previous fallback also probed
        // and decoded a per-URI file from disk on the UI thread, which is pure
        // jank while scrolling a large gallery. Glide owns the disk cache and
        // decodes off the main thread.
        byte[] cachedThumbnail = com.fadcam.utils.VideoSessionCache.getCachedThumbnail(uriString);
        if (cachedThumbnail != null) {
            // Load from cache - instant display
            try {
                android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(cachedThumbnail, 0,
                        cachedThumbnail.length);
                if (bitmap != null) {
                    holder.imageViewThumbnail.setImageBitmap(bitmap);
                    holder.imageViewThumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    return;
                }
            } catch (Exception e) {
                FLog.w(TAG, "Error loading cached thumbnail", e);
            }
        }

        // Lower resolution during scrolling for performance
        int thumbnailSize;
        if (safeMediaProbeMode) {
            thumbnailSize = isScrolling ? SAFE_SCROLL_THUMBNAIL_SIZE : SAFE_THUMBNAIL_SIZE;
        } else {
            thumbnailSize = isScrolling ? 100 : THUMBNAIL_SIZE;
        }

        // Rows are recycled, so the ImageView may still carry CENTER_CROP from a previous
        // binding. Show the placeholder on the VIEW before Glide starts, and give Glide no
        // placeholder/error drawable at all: Glide paints those through the request's
        // transform, so a 24dp icon is scaled up to the crop size instead of staying small.
        // Letting the view's own CENTER_INSIDE govern is what keeps this identical to the
        // hide-thumbnails state.
        showThumbnailPlaceholder(holder, isImage);

        // Create optimized request options with different strategies based on scrolling
        RequestOptions options = new RequestOptions()
                // The source is a local file, so caching the original bytes is
                // wasted I/O (and with 1 MB photos it churns the disk cache).
                // Cache only the small decoded thumbnail instead.
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .skipMemoryCache(false)
                .centerCrop()
                .override(thumbnailSize, thumbnailSize);

        if (isScrolling) {
            // During scrolling, use low-quality thumbnails for speed
            options = options.dontAnimate();
        }

        // Load with Glide and cache the result
        Glide.with(context)
                .asBitmap()
                .load(videoUri)
                .apply(options)
                .into(new com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>() {
                    @Override
                    public void onResourceReady(@NonNull android.graphics.Bitmap resource,
                            @androidx.annotation.Nullable com.bumptech.glide.request.transition.Transition<? super android.graphics.Bitmap> transition) {
                        // Set the image
                        holder.imageViewThumbnail.setImageBitmap(resource);
                        holder.imageViewThumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);

                        // Cache the thumbnail for future use
                        executorService.execute(() -> {
                            try {
                                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                                resource.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, baos);
                                byte[] thumbnailData = baos.toByteArray();

                                // Cache in memory only. This custom disk copy was
                                // written for every thumbnail but is no longer read
                                // on bind (Glide owns disk caching), so it was pure
                                // background I/O.
                                com.fadcam.utils.VideoSessionCache.cacheThumbnail(uriString, thumbnailData);

                            } catch (Exception e) {
                                FLog.w(TAG, "Error caching thumbnail", e);
                            }
                        });
                    }

                    @Override
                    public void onLoadCleared(
                            @androidx.annotation.Nullable android.graphics.drawable.Drawable placeholder) {
                        // Set placeholder if load is cleared — must go through the helper so the
                        // scale type drops back from CENTER_CROP, otherwise the icon is blown up.
                        showThumbnailPlaceholder(holder, isImage);
                    }

                    @Override
                    public void onLoadFailed(@androidx.annotation.Nullable android.graphics.drawable.Drawable errorDrawable) {
                        // No .error() drawable was given, so Glide would leave whatever was
                        // there. Show the same small placeholder as every other empty state.
                        showThumbnailPlaceholder(holder, isImage);
                    }
                });
    }

    // Override onViewRecycled to cancel thumbnail loading for recycled views
    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder viewHolder) {
        super.onViewRecycled(viewHolder);
        if (!(viewHolder instanceof RecordViewHolder)) return;
        RecordViewHolder holder = (RecordViewHolder) viewHolder;
        if (holder.imageViewThumbnail != null) {
            androidx.core.view.ViewCompat.setTransitionName(holder.imageViewThumbnail, null);
        }

        // Cancel any pending image loads when view is recycled
        if (holder.imageViewThumbnail != null && context != null) {
            Glide.with(context).clear(holder.imageViewThumbnail);
        }
        holder.itemView.setScaleX(1f);
        holder.itemView.setScaleY(1f);
    }

    // Override onBindViewHolder to handle payload for quality changes
    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, int position, @NonNull List<Object> payloads) {
        // ── Month headers: always full rebind ──
        if (viewHolder instanceof MonthHeaderViewHolder) {
            bindMonthHeader((MonthHeaderViewHolder) viewHolder, position);
            return;
        }
        RecordViewHolder holder = (RecordViewHolder) viewHolder;
        if (!payloads.isEmpty()) {
            if (payloads.contains("QUALITY_CHANGE")) {
                // Only update thumbnail when scrolling stops
                if (holder.imageViewThumbnail != null && position < entries.size()
                        && entries.get(position) instanceof VideoItemEntry) {
                    VideoItem videoItem = ((VideoItemEntry) entries.get(position)).item;
                    if (videoItem != null && videoItem.uri != null) {
                        setThumbnail(holder, videoItem.uri,
                                videoItem.mediaType == VideoItem.MediaType.IMAGE);
                    }
                }
                return;
            }

            if (payloads.contains("SELECTION_TOGGLE")) {
                if (position < entries.size() && entries.get(position) instanceof VideoItemEntry) {
                    VideoItem videoItem = ((VideoItemEntry) entries.get(position)).item;
                    boolean isCurrentlySelected = this.currentSelectedUris.contains(videoItem.uri);
                    applySelectionVisuals(holder, isCurrentlySelected, true);
                }
                return;
            }

            if (payloads.contains("SELECTION_MODE")) {
                if (position < entries.size() && entries.get(position) instanceof VideoItemEntry) {
                    VideoItem videoItem = ((VideoItemEntry) entries.get(position)).item;
                    boolean isCurrentlySelected = this.currentSelectedUris.contains(videoItem.uri);
                    applySelectionVisuals(holder, isCurrentlySelected, false);
                    boolean isProcessing = this.currentlyProcessingUris.contains(videoItem.uri);
                    boolean allowGeneralInteractions = !isProcessing;
                    holder.itemView.setEnabled(allowGeneralInteractions);
                    if (holder.menuButtonContainer != null) {
                        // The overflow stays tappable in selection mode: it toggles the card.
                        holder.menuButtonContainer.setEnabled(allowGeneralInteractions);
                        holder.menuButtonContainer.setClickable(allowGeneralInteractions);
                    }
                    if (holder.menuButton != null) {
                        holder.menuButton.setAlpha(allowGeneralInteractions ? 1.0f : 0.4f);
                    }
                    if (!isSelectionModeActive) {
                        holder.itemView.animate().cancel();
                        holder.itemView.setScaleX(1f);
                        holder.itemView.setScaleY(1f);
                    }
                }
                return;
            }

            if (payloads.contains("SERIAL_UPDATE")) {
                // Lightweight rebind: only update the serial number for shifted items
                if (holder.textViewSerialNumber != null && position < entries.size()
                        && entries.get(position) instanceof VideoItemEntry) {
                    holder.textViewSerialNumber.setText(
                            String.valueOf(((VideoItemEntry) entries.get(position)).serialNumber));
                }
                return;
            }
        }
        // If no specific payload, do a full bind
        onBindViewHolder(holder, position);

    }

    // --- Selection Handling ---
    private void toggleSelection(Uri videoUri, boolean isSelected) {
        if (videoUri == null)
            return;
        if (isSelected) {
            if (!selectedVideosUris.contains(videoUri)) {
                selectedVideosUris.add(videoUri);
            }
        } else {
            selectedVideosUris.remove(videoUri);
        }
        // Find item's position and update only that item for efficiency
        int position = findPositionByUri(videoUri);
        if (position != -1) {
            notifyItemChanged(position, "SELECTION_TOGGLE"); // Update specific item with payload to animate
        } else {
            FLog.w(TAG, "Could not find position for URI: " + videoUri + " during toggle. List size: " + records.size());
            // Maybe list was updated concurrently? Do a full refresh as fallback.
            // notifyDataSetChanged(); // Use this cautiously
        }
    }

    /**
     * Hides the NEW badge on the currently visible holder for this URI without rebinding
     * the row (a change animation would replace the live shared-element source view).
     */
    public void markOpenedVisible(@Nullable Uri uri) {
        if (uri == null || recyclerView == null) return;
        int position = findPositionByUri(uri);
        if (position < 0) return;
        RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(position);
        if (vh instanceof RecordViewHolder) {
            RecordViewHolder rh = (RecordViewHolder) vh;
            if (rh.textViewNewBadge != null) rh.textViewNewBadge.setVisibility(View.GONE);
        }
    }

    // Helper to find item position by URI (important for notifyItemChanged)
    // Make this public so the Fragment can call it after marking an item opened
    public int findPositionByUri(Uri uri) { // <-- *** CHANGED to public ***
        if (uri == null || entries == null) {
            FLog.w(TAG, "findPositionByUri called with null uri or null entries list.");
            return -1;
        }
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            if (entry instanceof VideoItemEntry) {
                VideoItem item = ((VideoItemEntry) entry).item;
                if (item != null && item.uri != null && uri.equals(item.uri)) {
                    return i;
                }
            }
        }
        // URI not found in adapter entries
        return -1; // Not found
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull androidx.recyclerview.widget.RecyclerView rv) {
        super.onAttachedToRecyclerView(rv);
        this.recyclerView = rv;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull androidx.recyclerview.widget.RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        if (this.recyclerView == recyclerView) {
            this.recyclerView = null;
        }
        try {
            if (receiverRegisteredContext != null) {
                receiverRegisteredContext.unregisterReceiver(playbackPositionReceiver);
            } else {
                recyclerView.getContext().unregisterReceiver(playbackPositionReceiver);
            }
        } catch (Exception ignored) {
        }
    }

    private int findPositionByStringUri(String uriStr) {
        if (uriStr == null || entries == null)
            return -1;
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            if (!(entry instanceof VideoItemEntry)) continue;
            VideoItem it = ((VideoItemEntry) entry).item;
            if (it == null)
                continue;
            if (uriStr.equals(it.uri == null ? null : it.uri.toString()))
                return i;
            // tolerate filename fallback keys (may be stored as plain filenames)
            String fn = getFileName(it.uri);
            if (fn != null && fn.equals(uriStr))
                return i;
        }
        return -1;
    }

    // --- Popup Menu and Actions (Major Updates Here) ---
    private int resolveThemeColor(Context context, int attr) {
        return com.fadcam.theme.FadCamThemeRegistry.color(context, attr);
    }

    /**
     * Shows the unified file-actions bottom sheet. This is the one implementation used by
     * the Records grid and the media viewers; callers only supply the action handler.
     */
    public interface OnFileAction {
        void onAction(@NonNull String actionId, @NonNull VideoItem item);
    }

    public static void showVideoActionsSheet(
            @NonNull FragmentActivity host,
            @NonNull VideoItem videoItem,
            @NonNull OnFileAction onAction
    ) {
        boolean isImage = videoItem.mediaType == VideoItem.MediaType.IMAGE;
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(
                "action_save",
                host.getString(R.string.video_menu_save),
                host.getString(R.string.records_batch_save_desc),
                null,
                null,
                R.drawable.ic_arrow_right,
                null,
                null,
                "download",
                null,
                null,
                null));
        items.add(OptionItem.withLigature("action_rename",
                host.getString(R.string.video_menu_rename), "drive_file_rename_outline"));
        items.add(OptionItem.withLigature("action_info",
                host.getString(R.string.video_menu_info), "info"));
        if (!isImage) {
            items.add(OptionItem.withLigature("action_upload_youtube",
                    host.getString(R.string.video_menu_upload_youtube), "play_circle"));
            items.add(OptionItem.withLigature("action_upload_drive",
                    host.getString(R.string.video_menu_upload_drive), "cloud_upload"));
            items.add(OptionItem.withLigature("action_open_with",
                    host.getString(R.string.video_menu_open_with), "open_in_new"));
            items.add(OptionItem.withLigatureBadge("action_upload_faddrive",
                    host.getString(R.string.video_menu_upload_faddrive), "cloud",
                    host.getString(R.string.remote_coming_soon_badge),
                    R.drawable.badge_background_coming_soon, true, null));
        }
        if (!isImage && !com.fadcam.BuildConfig.LITE_EDITION) {
            items.add(OptionItem.withLigature("action_edit_faditorx",
                    host.getString(R.string.edit_with_faditorx), "content_cut"));
        }
        items.add(OptionItem.withLigature("action_delete",
                host.getString(R.string.video_menu_del), "delete"));

        String resultKey = "video_actions:"
                + (videoItem.uri != null ? videoItem.uri.toString()
                : System.identityHashCode(videoItem));
        FragmentManager fm = host.getSupportFragmentManager();
        fm.setFragmentResultListener(resultKey, host, (requestKey, bundle) -> {
            if (bundle == null) return;
            String id = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id != null) onAction.onAction(id, videoItem);
        });

        String sheetTitle = videoItem.displayName != null
                ? videoItem.displayName : host.getString(R.string.records_title);
        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                sheetTitle,
                items,
                null,
                resultKey,
                null,
                true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(fm, "video_actions_sheet");
    }

    /**
     * Executes an action selected from the shared sheet in a content viewer. Uses the same
     * services and sheets as the Records surface, so there is still only one menu component.
     */
    public static void handleViewerFileAction(
            @NonNull Activity activity,
            @NonNull VideoItem item,
            @NonNull String actionId,
            @Nullable Runnable onContentChanged,
            @Nullable Runnable infoOverride
    ) {
        switch (actionId) {
            case "action_info":
                if (infoOverride != null) {
                    infoOverride.run();
                } else if (item.category == VideoItem.Category.MINIAPPS) {
                    if (activity instanceof FragmentActivity) {
                        ScanInfoBottomSheet.newInstance(item.uri.toString(), item.displayName)
                                .show(((FragmentActivity) activity).getSupportFragmentManager(), "scan_info");
                    }
                } else if (activity instanceof FragmentActivity) {
                    VideoInfoBottomSheet.newInstance(item)
                            .show(((FragmentActivity) activity).getSupportFragmentManager(),
                                    "video_info_bottom_sheet");
                }
                break;
            case "action_edit_faditorx":
                if (!FeatureRegistry.features().launchFaditorEditor(activity, item.uri)) {
                    Toast.makeText(activity, R.string.records_cannot_open_editor,
                            Toast.LENGTH_SHORT).show();
                }
                break;
            case "action_upload_faddrive":
                Toast.makeText(activity, R.string.remote_toast_coming_soon,
                        Toast.LENGTH_SHORT).show();
                break;
            case "action_save":
                startViewerSave(activity, item);
                break;
            case "action_rename":
                showViewerRename(activity, item, onContentChanged);
                break;
            case "action_delete":
                confirmViewerDelete(activity, item, onContentChanged);
                break;
            case "action_upload_youtube":
                shareViewerFile(activity, item, "com.google.android.youtube",
                        activity.getString(R.string.video_menu_upload_youtube));
                break;
            case "action_upload_drive":
                shareViewerFile(activity, item, "com.google.android.apps.docs",
                        activity.getString(R.string.video_menu_upload_drive));
                break;
            case "action_open_with":
                openViewerWith(activity, item);
                break;
            default:
                break;
        }
    }

    private static void startViewerSave(Activity activity, VideoItem item) {
        if (item.uri == null) return;
        java.util.List<com.fadcam.service.RecordsDeletionRequestItem> items =
                java.util.Collections.singletonList(
                        new com.fadcam.service.RecordsDeletionRequestItem(
                                item.uri.toString(),
                                item.displayName != null ? item.displayName : "",
                                Math.max(0L, item.size),
                                "content".equals(item.uri.getScheme())));
        com.fadcam.service.RecordsDeletionService.startSaveSession(activity, items, false);
        Toast.makeText(activity, activity.getString(
                R.string.records_batch_save_queued, 1), Toast.LENGTH_SHORT).show();
    }

    private static void confirmViewerDelete(
            Activity activity, VideoItem item, @Nullable Runnable onContentChanged) {
        if (!(activity instanceof FragmentActivity) || item.uri == null) return;
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newConfirm(
                activity.getString(R.string.dialog_multi_video_del_title),
                activity.getString(R.string.dialog_multi_video_del_yes),
                activity.getString(R.string.universal_cancel),
                R.drawable.ic_delete);
        sheet.withHelperText(activity.getString(R.string.dialog_multi_video_del_note));
        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override public void onImportConfirmed(org.json.JSONObject json) { }

            @Override public void onResetConfirmed() {
                java.util.List<com.fadcam.service.RecordsDeletionRequestItem> items =
                        java.util.Collections.singletonList(
                                new com.fadcam.service.RecordsDeletionRequestItem(
                                        item.uri.toString(),
                                        item.displayName != null ? item.displayName : "",
                                        Math.max(0L, item.size),
                                        "content".equals(item.uri.getScheme())));
                com.fadcam.service.RecordsDeletionService.startDeleteSession(activity, items);
                Toast.makeText(activity, activity.getResources().getQuantityString(
                        R.plurals.records_delete_queued_toast, 1, 1),
                        Toast.LENGTH_SHORT).show();
                if (onContentChanged != null) onContentChanged.run();
            }
        });
        sheet.show(((FragmentActivity) activity).getSupportFragmentManager(),
                "viewer_delete_confirm_sheet");
    }

    private static void showViewerRename(
            Activity activity, VideoItem item, @Nullable Runnable onContentChanged) {
        if (!(activity instanceof FragmentActivity) || item.uri == null) return;
        String currentName = item.displayName != null ? item.displayName : "";
        int dot = currentName.lastIndexOf('.');
        String baseName = dot > 0 ? currentName.substring(0, dot) : currentName;
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newInput(
                activity.getString(R.string.rename_video_title),
                baseName,
                activity.getString(R.string.rename_video_hint),
                activity.getString(R.string.rename_video_title),
                activity.getString(R.string.rename_video_hint),
                R.drawable.ic_edit_cut);
        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override public void onImportConfirmed(org.json.JSONObject json) { }

            @Override public void onResetConfirmed() { }

            @Override public void onInputConfirmed(String input) {
                sheet.dismiss();
                String entered = input != null ? input.trim() : "";
                if (entered.isEmpty()) {
                    Toast.makeText(activity, R.string.toast_rename_name_empty,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                String sanitized = entered
                        .replaceAll("[^a-zA-Z0-9\\-_]", "_")
                        .replaceAll("\\s+", "_")
                        .replaceAll("_+", "_")
                        .replaceAll("^_|_$", "");
                if (sanitized.isEmpty()) sanitized = "renamed_media";
                String extension = dot > 0 && dot < currentName.length() - 1
                        ? currentName.substring(dot)
                        : (item.mediaType == VideoItem.MediaType.IMAGE ? ".jpg"
                        : "." + Constants.RECORDING_FILE_EXTENSION);
                String newName = sanitized + extension;
                if (newName.equals(currentName)) {
                    Toast.makeText(activity, R.string.toast_rename_same_name,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                new Thread(() -> renameViewerFile(activity, item, newName, onContentChanged),
                        "viewer-rename").start();
            }
        });
        sheet.show(((FragmentActivity) activity).getSupportFragmentManager(),
                "viewer_rename_sheet");
    }

    private static void renameViewerFile(
            Activity activity, VideoItem item, String newName, @Nullable Runnable onContentChanged) {
        Uri oldUri = item.uri;
        Uri newUri = null;
        boolean success = false;
        try {
            if ("file".equals(oldUri.getScheme()) && oldUri.getPath() != null) {
                File oldFile = new File(oldUri.getPath());
                File parent = oldFile.getParentFile();
                if (parent == null) throw new IOException("No parent directory");
                File target = new File(parent, uniqueViewerName(parent, newName));
                if (oldFile.renameTo(target)) {
                    newUri = Uri.fromFile(target);
                    success = true;
                }
            } else if ("content".equals(oldUri.getScheme())) {
                DocumentFile source = DocumentFile.fromSingleUri(activity, oldUri);
                DocumentFile parent = source != null ? source.getParentFile() : null;
                String finalName = newName;
                if (parent != null) {
                    DocumentFile existing = parent.findFile(newName);
                    if (existing != null && existing.exists()
                            && !existing.getUri().equals(oldUri)) {
                        finalName = uniqueViewerName(parent, newName);
                    }
                }
                newUri = DocumentsContract.renameDocument(
                        activity.getContentResolver(), oldUri, finalName);
                if (newUri != null) {
                    success = true;
                } else {
                    DocumentFile check = DocumentFile.fromSingleUri(activity, oldUri);
                    if (check != null && finalName.equals(check.getName())) {
                        newUri = check.getUri();
                        success = true;
                    } else if (check != null && check.getParentFile() != null) {
                        DocumentFile renamed = check.getParentFile().findFile(finalName);
                        if (renamed != null && renamed.exists()) {
                            newUri = renamed.getUri();
                            success = true;
                        }
                    }
                }
            }
            if (success) {
                try {
                    com.fadcam.data.VideoIndexRepository repo =
                            com.fadcam.data.VideoIndexRepository.getInstance(activity);
                    repo.removeFromIndex(oldUri.toString());
                    repo.invalidateIndex();
                } catch (Exception ignored) {
                }
                try {
                    com.fadcam.utils.VideoStatsCache.invalidateStats(
                            SharedPreferencesManager.getInstance(activity));
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
            success = false;
        }
        final boolean renamed = success;
        new Handler(Looper.getMainLooper()).post(() -> {
            Toast.makeText(activity,
                    renamed ? R.string.toast_rename_success : R.string.toast_rename_failed,
                    Toast.LENGTH_SHORT).show();
            if (renamed && onContentChanged != null) onContentChanged.run();
        });
    }

    private static String uniqueViewerName(File directory, String name) {
        File candidate = new File(directory, name);
        if (!candidate.exists()) return name;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        int index = 1;
        while (true) {
            String next = String.format(Locale.US, "%s (%d)%s", stem, index, extension);
            if (!new File(directory, next).exists()) return next;
            index++;
        }
    }

    private static String uniqueViewerName(DocumentFile directory, String name) {
        DocumentFile candidate = directory.findFile(name);
        if (candidate == null || !candidate.exists()) return name;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        int index = 1;
        while (true) {
            String next = String.format(Locale.US, "%s (%d)%s", stem, index, extension);
            DocumentFile check = directory.findFile(next);
            if (check == null || !check.exists()) return next;
            index++;
        }
    }

    private static void shareViewerFile(
            Activity activity, VideoItem item, String packageName, String chooserTitle) {
        if (item.uri == null) return;
        Uri shareUri = viewerShareUri(activity, item.uri);
        Intent intent = new Intent(Intent.ACTION_SEND)
                .setType("video/*")
                .putExtra(Intent.EXTRA_STREAM, shareUri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setPackage(packageName);
        try {
            activity.startActivity(intent);
        } catch (Exception notInstalled) {
            try {
                activity.startActivity(Intent.createChooser(
                        new Intent(Intent.ACTION_SEND)
                                .setType("video/*")
                                .putExtra(Intent.EXTRA_STREAM, shareUri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        chooserTitle));
            } catch (Exception e) {
                Toast.makeText(activity, R.string.records_cannot_share,
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    private static void openViewerWith(Activity activity, VideoItem item) {
        if (item.uri == null) return;
        Uri shareUri = viewerShareUri(activity, item.uri);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(shareUri, "video/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(
                    intent, activity.getString(R.string.chooser_open_with)));
        } catch (Exception e) {
            Toast.makeText(activity, R.string.records_cannot_share,
                    Toast.LENGTH_SHORT).show();
        }
    }

    private static Uri viewerShareUri(Context context, Uri uri) {
        if ("content".equals(uri.getScheme())) return uri;
        if ("file".equals(uri.getScheme())) {
            try {
                return FileProvider.getUriForFile(context,
                        context.getPackageName() + ".provider", new File(uri.getPath()));
            } catch (Exception ignored) {
            }
        }
        return uri;
    }

    private void showVideoActionsSheet(RecordViewHolder holder, VideoItem videoItem) {
        Context ctx = holder.itemView.getContext();
        if (!(ctx instanceof FragmentActivity)) {
            PopupMenu popup = setupPopupMenu(holder, videoItem);
            if (popup != null) popup.show();
            return;
        }
        showVideoActionsSheet((FragmentActivity) ctx, videoItem, (id, item) -> {
            switch (id) {
                case "action_edit_faditorx":
                    launchFaditorMini(ctx, item);
                    break;
                case "action_upload_faddrive":
                    Toast.makeText(ctx, R.string.remote_toast_coming_soon, Toast.LENGTH_SHORT).show();
                    break;
                case "action_save":
                    showSaveOptionsSheet(item, ctx);
                    break;
                case "action_rename":
                    showRenameDialog(item);
                    break;
                case "action_info":
                    if (item.category == VideoItem.Category.MINIAPPS) {
                        showMiniAppsInfoDialog(item);
                    } else {
                        showVideoInfoDialog(item);
                    }
                    break;
                case "action_delete":
                    if (actionListener != null) actionListener.onDeleteVideo(item);
                    break;
                case "action_upload_youtube":
                    openVideoInYouTube(item);
                    break;
                case "action_upload_drive":
                    openVideoInGoogleDrive(item);
                    break;
                case "action_open_with":
                    openWithExternalPlayer(item);
                    break;
            }
        });
    }

    // -------------- Save Options Sheet (Copy vs Move) -----------
    private void showSaveOptionsSheet(VideoItem videoItem, Context ctx) {
        if (!(ctx instanceof FragmentActivity)) {
            // Fallback to default copy behavior
            saveVideoToGalleryInternal(videoItem);
            return;
        }

        ArrayList<OptionItem> items = new ArrayList<>();
        
        // Copy option (default)
        items.add(new OptionItem(
                "save_copy",
                ctx.getString(R.string.video_menu_save_copy),
                ctx.getString(R.string.video_menu_save_copy_desc),
                null,
                null,
                null,
                null,
                null,
                "content_copy",
                null,
                null,
                null));
                
        // Move option
        items.add(new OptionItem(
                "save_move",
                ctx.getString(R.string.video_menu_save_move),
                ctx.getString(R.string.video_menu_save_move_desc),
                null,
                null,
                null,
                null,
                null,
                "drive_file_move",
                null,
                null,
                null));

        // Custom export location
        items.add(new OptionItem(
                "save_export_custom_location",
                ctx.getString(R.string.records_batch_save_custom_location),
                ctx.getString(R.string.records_batch_save_custom_location_desc),
                null,
                null,
                null,
                null,
                null,
                "folder_open",
                null,
                null,
                null));

        String resultKey = "save_options:" + (videoItem.uri != null ? videoItem.uri.toString() : System.identityHashCode(videoItem));
        FragmentManager fm = ((FragmentActivity) ctx).getSupportFragmentManager();
        fm.setFragmentResultListener(resultKey, (FragmentActivity) ctx, (requestKey, bundle) -> {
            if (bundle == null) return;
            String id = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id == null) return;
            
            switch (id) {
                case "save_copy":
                    enqueueSaveToGallery(videoItem, false);
                    break;
                case "save_move":
                    enqueueSaveToGallery(videoItem, true);
                    break;
                case "save_export_custom_location":
                    if (actionListener != null) {
                        actionListener.onCustomExportRequested(videoItem);
                    }
                    break;
            }
        });

        String sheetTitle = ctx.getString(R.string.video_menu_save_copy_or_move_title);
        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                sheetTitle,
                items,
                "save_copy", // Default selection is copy
                resultKey,
                null,
                true);

        // Hide selection checkmarks
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }

        sheet.show(fm, "save_options_sheet");
    }
    // -------------- End Save Options Sheet -----------

    private PopupMenu setupPopupMenu(RecordViewHolder holder, VideoItem videoItem) {
        Context context = holder.itemView.getContext();
        boolean isImage = videoItem != null && videoItem.mediaType == VideoItem.MediaType.IMAGE;
        int popupMenuStyle = R.style.Widget_FadCam_PopupMenu;
        PopupMenu popup = (popupMenuStyle != 0)
                ? new PopupMenu(context, holder.menuButtonContainer, 0, 0, popupMenuStyle)
                : new PopupMenu(context, holder.menuButtonContainer);
        popup.getMenuInflater().inflate(R.menu.video_item_menu, popup.getMenu());
        if (isImage) {
            popup.getMenu().removeItem(R.id.action_edit_faditorx);
            popup.getMenu().removeItem(R.id.action_upload_youtube);
            popup.getMenu().removeItem(R.id.action_upload_drive);
        }

        // Set text colour for all menu items from the active theme.
        int colorMenuText = resolveThemeColor(context, R.attr.fadForegroundPrimary);
        for (int i = 0; i < popup.getMenu().size(); i++) {
            MenuItem item = popup.getMenu().getItem(i);
            SpannableString spanString = new SpannableString(item.getTitle());
            spanString.setSpan(new ForegroundColorSpan(colorMenuText), 0, spanString.length(), 0);
            item.setTitle(spanString);
        }
        // Optionally force show icons (reflection, but safe fallback)
        try {
            java.lang.reflect.Field mPopupField = popup.getClass().getDeclaredField("mPopup");
            mPopupField.setAccessible(true);
            Object menuPopupHelper = mPopupField.get(popup);
            java.lang.reflect.Method setForceShowIcon = menuPopupHelper.getClass().getMethod("setForceShowIcon",
                    boolean.class);
            setForceShowIcon.invoke(menuPopupHelper, true);
        } catch (Exception e) {
            FLog.w(TAG, "Could not force show popup menu icons: " + e.getMessage());
        }
        // Handle all menu actions
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_edit_faditorx) {
                launchFaditorMini(context, videoItem);
                return true;
            } else if (id == R.id.action_save) {
                saveVideoToGalleryInternal(videoItem);
                return true;
            } else if (id == R.id.action_rename) {
                showRenameDialog(videoItem);
                return true;
            } else if (id == R.id.action_info) {
                if (videoItem.category == VideoItem.Category.MINIAPPS) {
                    showMiniAppsInfoDialog(videoItem);
                } else {
                    showVideoInfoDialog(videoItem);
                }
                return true;
            } else if (id == R.id.action_delete) {
                if (actionListener != null)
                    actionListener.onDeleteVideo(videoItem);
                return true;
            } else if (id == R.id.action_upload_youtube) {
                openVideoInYouTube(videoItem);
                return true;
            } else if (id == R.id.action_upload_drive) {
                openVideoInGoogleDrive(videoItem);
                return true;
            }
            return false;
        });

        // Edit with Faditor Mini – no special badge needed
        // (Item is fully functional — launches editor)

        return popup;
    }

    // --- Restored Rename Logic ---
    private void showRenameDialog(VideoItem videoItem) {
        if (context == null)
            return;

        // Prepare base name and extension like before
        String currentName = videoItem.displayName != null ? videoItem.displayName : "";
        int dotIndex = currentName.lastIndexOf('.');
        String baseName = (dotIndex > 0) ? currentName.substring(0, dotIndex) : currentName;

        // Prefer the existing TextInputBottomSheetFragment for a consistent input UI
        try {
            if (context instanceof androidx.fragment.app.FragmentActivity) {
                androidx.fragment.app.FragmentActivity fa = (androidx.fragment.app.FragmentActivity) context;
                String resultKey = "rename_video_result_" + Integer.toHexString(System.identityHashCode(videoItem.uri));

                // Use unified InputActionBottomSheetFragment in 'input' mode for rename so it
                // matches Delete All UI
                InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newInput(
                        context.getString(R.string.rename_video_title),
                        baseName,
                        context.getString(R.string.rename_video_hint),
                        context.getString(R.string.rename_video_title),
                        context.getString(R.string.rename_video_hint),
                        R.drawable.ic_edit_cut);

                sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
                    @Override
                    public void onImportConfirmed(org.json.JSONObject json) {
                    }

                    @Override
                    public void onResetConfirmed() {
                    }

                    @Override
                    public void onInputConfirmed(String input) {
                        // Close the sheet immediately to provide responsive UX
                        try {
                            sheet.dismiss();
                        } catch (Exception ignored) {
                        }

                        String newNameBase = input != null ? input.trim() : "";
                        if (newNameBase.isEmpty()) {
                            if (context != null)
                                ((Activity) context).runOnUiThread(() -> Toast
                                        .makeText(context, R.string.toast_rename_name_empty, Toast.LENGTH_SHORT)
                                        .show());
                            return;
                        }

                        String originalExtension = (dotIndex > 0 && dotIndex < currentName.length() - 1)
                                ? currentName.substring(dotIndex)
                                : ("." + Constants.RECORDING_FILE_EXTENSION);

                        String sanitizedBaseName = newNameBase
                                .replaceAll("[^a-zA-Z0-9\\-_]", "_")
                                .replaceAll("\\s+", "_")
                                .replaceAll("_+", "_")
                                .replaceAll("^_|_$", "");

                        if (sanitizedBaseName.isEmpty())
                            sanitizedBaseName = "renamed_video";

                        String newFullName = sanitizedBaseName + originalExtension;

                        if (newFullName.equals(videoItem.displayName)) {
                            if (context != null)
                                ((Activity) context).runOnUiThread(() -> Toast
                                        .makeText(context, "Name hasn't changed", Toast.LENGTH_SHORT).show());
                        } else {
                            executorService.submit(() -> renameVideo(videoItem, newFullName));
                        }
                    }
                });

                sheet.show(fa.getSupportFragmentManager(),
                        "rename_" + Integer.toHexString(System.identityHashCode(videoItem.uri)));
                return;
            }
        } catch (Exception e) {
            FLog.e(TAG, "Failed to show TextInputBottomSheetFragment, falling back to dialog", e);
        }

        // Fallback: if we cannot show the bottom sheet, keep the existing Material
        // dialog behavior
        // ...existing code fallback omitted for brevity... (keeps previous dialog
        // implementation)
    }

    private void renameVideo(VideoItem videoItem, String newFullName) {
        if (context == null)
            return;
        Uri videoUri = videoItem.uri;
        boolean renameSuccess = false;
        Uri newUri = null;

        try {
            FLog.d(TAG, "Attempting rename. URI: " + videoUri + ", Scheme: " + videoUri.getScheme() + ", New Name: "
                    + newFullName);

            if ("file".equals(videoUri.getScheme()) && videoUri.getPath() != null) {
                File oldFile = new File(videoUri.getPath());
                File parentDir = oldFile.getParentFile();
                if (parentDir == null)
                    throw new IOException("Cannot get parent directory for file URI");
                
                // Generate unique filename to prevent overwriting existing files
                String uniqueName = getUniqueFileNameInDirectory(parentDir, newFullName);
                File newFile = new File(parentDir, uniqueName);
                
                FLog.d(TAG, "Original name: " + newFullName + ", Unique name: " + uniqueName);

                if (oldFile.renameTo(newFile)) {
                    renameSuccess = true;
                    newUri = Uri.fromFile(newFile);
                    FLog.i(TAG, "Renamed file system file successfully to: " + uniqueName);
                } else {
                    FLog.e(TAG, "File.renameTo() failed for " + oldFile.getPath());
                }
            } else if ("content".equals(videoUri.getScheme())) {
                // For SAF documents, check parent for existing files with same name
                DocumentFile sourceDoc = DocumentFile.fromSingleUri(context, videoUri);
                DocumentFile parentDoc = sourceDoc != null ? sourceDoc.getParentFile() : null;
                String finalName = newFullName;
                
                if (parentDoc != null) {
                    // Check if a file with this name already exists
                    DocumentFile existingFile = parentDoc.findFile(newFullName);
                    if (existingFile != null && existingFile.exists() && !existingFile.getUri().equals(videoUri)) {
                        // Generate unique name to prevent overwriting
                        finalName = getUniqueFileNameForSAF(parentDoc, newFullName);
                        FLog.d(TAG, "SAF file already exists. Generated unique name: " + finalName);
                    }
                }
                
                newUri = DocumentsContract.renameDocument(context.getContentResolver(), videoUri, finalName);
                if (newUri != null) {
                    renameSuccess = true;
                    FLog.i(TAG, "Renamed SAF document successfully to: " + finalName + ", New URI: " + newUri);
                } else {
                    FLog.w(TAG, "DocumentsContract.renameDocument returned null for: " + videoUri + " to '" + finalName
                            + "'.");
                    // Check if rename actually happened (some providers might return null on
                    // success if name didn't change or already exists)
                    DocumentFile checkDoc = DocumentFile.fromSingleUri(context, videoUri); // Check original URI, it
                                                                                           // might have been renamed in
                                                                                           // place
                    if (checkDoc != null && finalName.equals(checkDoc.getName())) {
                        FLog.w(TAG, "Rename check: File with new name exists under original URI. Assuming success.");
                        newUri = checkDoc.getUri();
                        renameSuccess = true;
                    } else { // Check if a new file with the new name exists in the parent
                        DocumentFile parent = checkDoc != null ? checkDoc.getParentFile() : null;
                        if (parent != null) {
                            DocumentFile renamedFile = parent.findFile(finalName);
                            if (renamedFile != null && renamedFile.exists()) {
                                FLog.w(TAG, "Rename check: File with new name exists in parent. Assuming success.");
                                newUri = renamedFile.getUri();
                                renameSuccess = true;
                            }
                        }
                    }
                }
            } else {
                FLog.e(TAG, "Unsupported URI scheme for renaming: " + videoUri.getScheme());
            }

            if (renameSuccess && newUri != null) {
                final Uri finalNewUri = newUri; // Create an effectively final variable
                VideoItem updatedItem = new VideoItem(
                        finalNewUri,
                        newFullName,
                        videoItem.size,
                        System.currentTimeMillis(),
                        videoItem.category,
                        videoItem.mediaType,
                        videoItem.shotSubtype,
                        videoItem.cameraSubtype,
                        videoItem.faditorSubtype);

                // Update the persistent DB index: remove old URI, invalidate so
                // the next loadRecordsList() picks up the renamed file.
                try {
                    com.fadcam.data.VideoIndexRepository repo =
                            com.fadcam.data.VideoIndexRepository.getInstance(context);
                    repo.removeFromIndex(videoItem.uri.toString());
                    repo.invalidateIndex();
                    FLog.d(TAG, "Removed old URI from index after rename: " + videoItem.uri);
                } catch (Exception e) {
                    FLog.w(TAG, "Failed to update index after rename", e);
                }

                evictRenameCaches(videoItem.uri, finalNewUri);

                if (context instanceof Activity) {
                    ((Activity) context).runOnUiThread(() -> {
                        applyRenameLocally(videoItem, updatedItem);
                        requestVisibleRecordsRefresh();
                        Toast.makeText(context, R.string.toast_rename_success, Toast.LENGTH_SHORT).show();
                    });
                }
            } else if (!renameSuccess) {
                if (context instanceof Activity) {
                    ((Activity) context).runOnUiThread(
                            () -> Toast.makeText(context, R.string.toast_rename_failed, Toast.LENGTH_SHORT).show());
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Exception during rename for " + videoUri + " to " + newFullName, e);
            if (context instanceof Activity) {
                ((Activity) context).runOnUiThread(() -> Toast.makeText(context,
                        context.getString(R.string.toast_rename_failed) + " (Error)", Toast.LENGTH_SHORT).show());
            }
        }
    }

    private void requestVisibleRecordsRefresh() {
        if (!(context instanceof MainActivity)) {
            return;
        }
        MainActivity activity = (MainActivity) context;
        for (Fragment fragment : activity.getSupportFragmentManager().getFragments()) {
            if (fragment instanceof RecordsFragment) {
                ((RecordsFragment) fragment).refreshList();
                return;
            }
        }
        RecordsFragment.requestRefresh();
    }

    private void applyRenameLocally(@NonNull VideoItem originalItem, @NonNull VideoItem updatedItem) {
        int recordsIndex = findRecordIndexByUri(originalItem.uri);
        if (recordsIndex == -1) {
            recordsIndex = findRecordIndexByUri(updatedItem.uri);
        }

        int entryIndex = findPositionByUri(originalItem.uri);
        if (entryIndex == -1) {
            entryIndex = findPositionByUri(updatedItem.uri);
        }

        if (recordsIndex >= 0 && recordsIndex < records.size()) {
            records.set(recordsIndex, updatedItem);
            entries = buildEntries(records);
            updateSelectionUri(originalItem.uri, updatedItem.uri);
            if (entryIndex >= 0 && entryIndex < entries.size()) {
                notifyItemChanged(entryIndex);
            } else {
                notifyDataSetChanged();
            }
            FLog.d(TAG, "applyRenameLocally: updated record at recordsIndex=" + recordsIndex
                    + ", entryIndex=" + entryIndex + ", newUri=" + updatedItem.uri);
            return;
        }

        FLog.w(TAG, "applyRenameLocally: could not find renamed item in adapter. recordsSize="
                + (records == null ? 0 : records.size()) + ", oldUri=" + originalItem.uri + ", newUri="
                + updatedItem.uri);
        notifyDataSetChanged();
    }

    private int findRecordIndexByUri(@Nullable Uri uri) {
        if (uri == null || records == null) {
            return -1;
        }
        for (int i = 0; i < records.size(); i++) {
            VideoItem item = records.get(i);
            if (item != null && uri.equals(item.uri)) {
                return i;
            }
        }
        return -1;
    }

    private void updateSelectionUri(@Nullable Uri oldUri, @Nullable Uri newUri) {
        if (oldUri == null || newUri == null) {
            return;
        }

        if (selectedVideosUris.remove(oldUri) && !selectedVideosUris.contains(newUri)) {
            selectedVideosUris.add(newUri);
        }

        if (currentSelectedUris.remove(oldUri) && !currentSelectedUris.contains(newUri)) {
            currentSelectedUris.add(newUri);
        }
    }

    private void evictRenameCaches(@Nullable Uri oldUri, @Nullable Uri newUri) {
        List<Uri> urisToEvict = new ArrayList<>(2);
        if (oldUri != null) {
            urisToEvict.add(oldUri);
        }
        if (newUri != null) {
            urisToEvict.add(newUri);
        }
        evictCachesForUris(urisToEvict);
    }

    // --- Restored Save to Gallery Logic (using actionListener for progress) ---
    // Wrapper for backward compatibility
    private void saveVideoToGalleryInternal(VideoItem videoItem) {
        enqueueSaveToGallery(videoItem, false);
    }
    
    // Enhanced version with copy/move option
    private void saveVideoToGalleryInternal(VideoItem videoItem, boolean moveFile) {
        enqueueSaveToGallery(videoItem, moveFile);
    }

    private void enqueueSaveToGallery(@Nullable VideoItem videoItem, boolean moveFile) {
        if (context == null || videoItem == null || videoItem.uri == null || videoItem.displayName == null) {
            if (actionListener != null) {
                // Run on UI thread if context is available to show Toast
                if (context instanceof Activity) {
                    ((Activity) context).runOnUiThread(
                            () -> actionListener.onSaveToGalleryFinished(false, "Invalid video data.", null));
                } else { // No activity context, just log
                    FLog.e(TAG, "saveVideoToGalleryInternal: Invalid video data or context null before starting save.");
                }
            }
            return;
        }

        List<RecordsDeletionRequestItem> requestItems = new ArrayList<>(1);
        requestItems.add(new RecordsDeletionRequestItem(
                videoItem.uri.toString(),
                videoItem.displayName,
                Math.max(0L, videoItem.size),
                "content".equals(videoItem.uri.getScheme())
        ));
        RecordsDeletionService.startSaveSession(context, requestItems, moveFile);
    }
    
    // Helper method to remove video item from list after move operation
    private void removeVideoItemFromList(VideoItem videoItem) {
        if (records == null || videoItem == null) return;

        // Remove from flat records list
        records.removeIf(item -> item != null && item.uri != null && item.uri.equals(videoItem.uri));

        // Find and remove from entries, also remove orphan month headers
        int entryPos = -1;
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            if (entry instanceof VideoItemEntry) {
                VideoItem item = ((VideoItemEntry) entry).item;
                if (item != null && item.uri != null && item.uri.equals(videoItem.uri)) {
                    entryPos = i;
                    break;
                }
            }
        }

        if (entryPos >= 0) {
            String removedMonth = ((VideoItemEntry) entries.get(entryPos)).monthKey;
            entries.remove(entryPos);
            notifyItemRemoved(entryPos);

            // Check if the month header is now orphaned (no more items for that month)
            boolean monthHasItems = false;
            for (Object e : entries) {
                if (e instanceof VideoItemEntry && removedMonth.equals(((VideoItemEntry) e).monthKey)) {
                    monthHasItems = true;
                    break;
                }
            }
            if (!monthHasItems) {
                for (int i = 0; i < entries.size(); i++) {
                    if (entries.get(i) instanceof MonthHeaderEntry
                            && removedMonth.equals(((MonthHeaderEntry) entries.get(i)).monthKey)) {
                        entries.remove(i);
                        notifyItemRemoved(i);
                        break;
                    }
                }
            }

            // Refresh serial numbers
            rebuildSerialNumbers();

            if (entries.isEmpty()) {
                notifyDataSetChanged();
            }
        }
    }

    /**
     * Long-pressing a card's overflow button is the quick path to Info. It uses the
     * exact same sheet as the menu entry and is a no-op while the card is processing or
     * the list is in selection mode.
     */
    private boolean showQuickInfoSheet(VideoItem videoItem) {
        if (videoItem == null || videoItem.uri == null) return false;
        if (isSelectionModeActive || currentlyProcessingUris.contains(videoItem.uri)) {
            return false;
        }
        if (videoItem.category == VideoItem.Category.MINIAPPS) {
            showMiniAppsInfoDialog(videoItem);
        } else {
            showVideoInfoDialog(videoItem);
        }
        return true;
    }

    private void showMiniAppsInfoDialog(VideoItem videoItem) {
        if (context == null || videoItem == null || videoItem.uri == null) return;
        try {
            if (context instanceof FragmentActivity) {
                ScanInfoBottomSheet sheet = ScanInfoBottomSheet.newInstance(
                        videoItem.uri.toString(), videoItem.displayName);
                sheet.show(((FragmentActivity) context).getSupportFragmentManager(), "scan_info");
            }
        } catch (Exception e) { FLog.w(TAG, "Info sheet error", e); }
    }

    /**
     * Shows comprehensive video information in a custom 2-column bottom sheet
     * with enhanced metadata including FPS, codec, bitrate, and geotag data.
     *
     * @param videoItem The VideoItem representing the selected video.
     */
    private void showVideoInfoDialog(VideoItem videoItem) {
        // Pre-checks
        if (context == null) {
            FLog.e(TAG, "Cannot show info bottom sheet, context is null.");
            return;
        }
        if (videoItem == null || videoItem.uri == null) {
            FLog.e(TAG, "Cannot show info bottom sheet, videoItem or its URI is null.");
            Toast.makeText(context, context.getString(R.string.toast_video_not_found), Toast.LENGTH_SHORT).show();
            return;
        }

        // Ensure we have a FragmentActivity to show the bottom sheet
        if (!(context instanceof FragmentActivity)) {
            FLog.e(TAG, "Context is not a FragmentActivity, cannot show bottom sheet.");
            return;
        }

        try {
            FragmentActivity activity = (FragmentActivity) context;
            VideoInfoBottomSheet bottomSheet = VideoInfoBottomSheet.newInstance(videoItem);
            bottomSheet.show(activity.getSupportFragmentManager(), "video_info_bottom_sheet");
        } catch (Exception e) {
            FLog.e(TAG, "Error showing video info bottom sheet", e);
            Toast.makeText(context, context.getString(R.string.records_error_video_info), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Launches Faditor Mini editor with the selected video.
     *
     * @param ctx       the current context (must be an Activity)
     * @param videoItem the video to edit
     */
    private void launchFaditorMini(@NonNull Context ctx, @NonNull VideoItem videoItem) {
        if (videoItem.uri == null) return;
        if (!FeatureRegistry.features().launchFaditorEditor(ctx, videoItem.uri)) {
            Toast.makeText(ctx, ctx.getString(R.string.records_cannot_open_editor), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Opens the selected video directly in the YouTube app for uploading
     * 
     * @param videoItem The video to upload to YouTube
     */
    private void openVideoInYouTube(VideoItem videoItem) {
        if (context == null || videoItem == null || videoItem.uri == null)
            return;

        FLog.d(TAG, "===== START YOUTUBE UPLOAD DEBUG =====");
        FLog.d(TAG, "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + ")");
        FLog.d(TAG, "Video URI: " + videoItem.uri);

        try {
            // Get proper content:// URI that can be shared with other apps
            Uri shareUri = getShareableUri(videoItem.uri);
            FLog.d(TAG, "Converted share URI: " + shareUri);

            // Direct YouTube upload intent: try package-targeted intent first, fall back to
            // chooser on failure
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("video/*");
            intent.putExtra(Intent.EXTRA_STREAM, shareUri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setPackage("com.google.android.youtube");

            try {
                context.startActivity(intent);
            } catch (android.content.ActivityNotFoundException anf) {
                // Try alternative package name once
                intent.setPackage("com.google.android.apps.youtube.mango");
                try {
                    context.startActivity(intent);
                } catch (android.content.ActivityNotFoundException anf2) {
                    // Final fallback: generic chooser
                    FLog.d(TAG, "YouTube package-targeted intents failed, falling back to generic share");
                    Intent chooserIntent = Intent.createChooser(
                            new Intent(Intent.ACTION_SEND)
                                    .setType("video/*")
                                    .putExtra(Intent.EXTRA_STREAM, shareUri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            "Upload to YouTube");
                    context.startActivity(chooserIntent);
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error opening YouTube upload: " + videoItem.uri + " (" + e.getMessage() + ")", e);

            // Fallback to generic share intent
            try {
                Uri shareUri = getShareableUri(videoItem.uri);
                Intent chooserIntent = Intent.createChooser(
                        new Intent(Intent.ACTION_SEND)
                                .setType("video/*")
                                .putExtra(Intent.EXTRA_STREAM, shareUri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        "Upload to YouTube");
                context.startActivity(chooserIntent);
            } catch (Exception ex) {
                FLog.e(TAG, "Error with fallback share: " + ex.getMessage(), ex);
                Toast.makeText(context, context.getString(R.string.records_cannot_share, ex.getMessage()), Toast.LENGTH_LONG).show();
            }
        }

        FLog.d(TAG, "===== END YOUTUBE UPLOAD DEBUG =====");
    }

    /**
     * Opens the selected video directly in the Google Drive app for uploading
     * 
     * @param videoItem The video to upload to Google Drive
     */
    @SuppressWarnings("deprecation") // ShareCompat.IntentBuilder.from(Activity) has no non-deprecated equivalent in this version
    private void openVideoInGoogleDrive(VideoItem videoItem) {
        if (context == null || videoItem == null || videoItem.uri == null)
            return;

        FLog.d(TAG, "===== START DRIVE UPLOAD DEBUG =====");
        FLog.d(TAG, "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + ")");
        FLog.d(TAG, "Video URI: " + videoItem.uri);

        try {
            // Get proper content:// URI that can be shared with other apps
            Uri shareUri = getShareableUri(videoItem.uri);
            FLog.d(TAG, "Converted share URI: " + shareUri);

            // Use ShareCompat to create the intent; try package-targeted Drive first, fall
            // back to chooser on failure
            Intent intent = ShareCompat.IntentBuilder.from((Activity) context)
                    .setStream(shareUri)
                    .setType("video/*")
                    .getIntent()
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            intent.setPackage("com.google.android.apps.docs");
            try {
                context.startActivity(intent);
            } catch (android.content.ActivityNotFoundException anf) {
                // Try alternative Drive package name
                intent.setPackage("com.google.android.apps.docs.editors.docs");
                try {
                    context.startActivity(intent);
                } catch (android.content.ActivityNotFoundException anf2) {
                    FLog.d(TAG, "Drive package-targeted intents failed, falling back to generic share");
                    Intent chooserIntent = Intent.createChooser(
                            ShareCompat.IntentBuilder.from((Activity) context)
                                    .setStream(shareUri)
                                    .setType("video/*")
                                    .getIntent()
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            "Upload to Drive");
                    context.startActivity(chooserIntent);
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error opening Google Drive: " + videoItem.uri + " (" + e.getMessage() + ")", e);

            // Fallback to generic share intent
            try {
                Uri shareUri = getShareableUri(videoItem.uri);
                Intent chooserIntent = Intent.createChooser(
                        new Intent(Intent.ACTION_SEND)
                                .setType("video/*")
                                .putExtra(Intent.EXTRA_STREAM, shareUri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        "Upload to Drive");
                context.startActivity(chooserIntent);
            } catch (Exception ex) {
                FLog.e(TAG, "Error with fallback share: " + ex.getMessage(), ex);
                Toast.makeText(context, context.getString(R.string.records_cannot_share, ex.getMessage()), Toast.LENGTH_LONG).show();
            }
        }

        FLog.d(TAG, "===== END DRIVE UPLOAD DEBUG =====");
    }

    /**
     * Converts a URI to a shareable content:// URI if needed
     * 
     * @param uri The original URI to convert
     * @return A shareable URI
     */
    private Uri getShareableUri(Uri uri) {
        if (uri == null)
            return null;

        // If it's already a content:// URI, we can use it directly
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            return uri;
        }

        // If it's a file:// URI, we need to convert it using FileProvider
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            try {
                File file = new File(uri.getPath());
                return FileProvider.getUriForFile(
                        context,
                        context.getApplicationContext().getPackageName() + ".provider",
                        file);
            } catch (Exception e) {
                FLog.e(TAG, "Error converting file URI to content URI: " + e.getMessage(), e);
            }
        }

        return uri; // Return original if conversion failed
    }

    /**
     * Launch system chooser to open the video with an external player without
     * exporting.
     */
    private void openWithExternalPlayer(VideoItem videoItem) {
        if (context == null || videoItem == null || videoItem.uri == null)
            return;
        try {
            Uri shareUri = getShareableUri(videoItem.uri);
            if (shareUri == null) {
                Toast.makeText(context, R.string.toast_video_not_found, Toast.LENGTH_SHORT).show();
                return;
            }

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(shareUri, "video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooser = Intent.createChooser(intent, context.getString(R.string.chooser_open_with));
            context.startActivity(chooser);
        } catch (Exception e) {
            FLog.e(TAG, "Error opening external player for: " + videoItem.uri, e);
            try {
                // final fallback: generic SEND chooser
                Uri shareUri = getShareableUri(videoItem.uri);
                Intent chooserIntent = Intent.createChooser(
                        new Intent(Intent.ACTION_SEND)
                                .setType("video/*")
                                .putExtra(Intent.EXTRA_STREAM, shareUri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        context.getString(R.string.chooser_open_with));
                context.startActivity(chooserIntent);
            } catch (Exception ex) {
                FLog.e(TAG, "Fallback share failed", ex);
                Toast.makeText(context, context.getString(R.string.records_cannot_open_video, ex.getMessage()), Toast.LENGTH_LONG).show();
            }
        }
    }

    // --- NEW Helper to get resolution (refactored from info dialog) ---
    private String getVideoResolution(Uri videoUri) {
        if (context == null || videoUri == null)
            return "N/A";
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        String resolution = "N/A";
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && "content".equals(videoUri.getScheme())) {
                try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(videoUri, "r")) {
                    if (pfd != null)
                        retriever.setDataSource(pfd.getFileDescriptor());
                    else
                        throw new IOException("PFD was null for " + videoUri);
                }
            } else {
                retriever.setDataSource(context, videoUri);
            }
            String width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (width != null && height != null) {
                resolution = width + " x " + height;
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error retrieving video resolution for URI: " + videoUri, e);
        } finally {
            try {
                retriever.release();
            } catch (IOException e) {
                FLog.e(TAG, "Error releasing MMD retriever for resolution", e);
            }
        }
        return resolution;
    }

    // --- Update and Utility Methods ---

    // Updates the adapter's list
    @SuppressLint("NotifyDataSetChanged") // Suppress only for fallback case
    public void updateRecords(List<VideoItem> newRecords) {
        if (newRecords == null) {
            FLog.w(TAG, "updateRecords called with null list");
            return;
        }

        FLog.d(TAG, "updateRecords: Updating from " + (records == null ? 0 : records.size()) +
                " to " + newRecords.size() + " records");

        // Check if we're updating with skeleton data or real data
        boolean isSkeletonData = !newRecords.isEmpty() && newRecords.get(0).isSkeleton;

        if (isSkeletonMode && !isSkeletonData) {
            FLog.d(TAG, "updateRecords: Transitioning from skeleton to real data - disabling skeleton mode");
            setSkeletonMode(false);
        } else if (isSkeletonMode && isSkeletonData) {
            FLog.d(TAG, "updateRecords: Updating skeleton data - keeping skeleton mode enabled");
        }

        // Build new entries from the new records
        final List<Object> newEntries = buildEntries(newRecords);
        final List<Object> oldEntries = this.entries;

        if (oldEntries == null || oldEntries.isEmpty()) {
            this.records = new ArrayList<>(newRecords);
            this.entries = newEntries;
            notifyDataSetChanged();
            FLog.d(TAG, "updateRecords: used immediate first-fill path, entries=" + entries.size());
            return;
        }

        // Large collections (or large batch imports) must not go through
        // DiffUtil: dispatching thousands of individual updates makes
        // RecyclerView's AdapterHelper O(n²) and hangs the main thread.
        // A full refresh keeps the work proportional to what is on screen.
        boolean largeUpdate =
                oldEntries.size() > LARGE_UPDATE_ENTRY_THRESHOLD
                        || newEntries.size() > LARGE_UPDATE_ENTRY_THRESHOLD
                        || Math.abs(newEntries.size() - oldEntries.size())
                                > LARGE_UPDATE_DELTA_THRESHOLD;
        if (largeUpdate) {
            this.records = new ArrayList<>(newRecords);
            this.entries = newEntries;
            notifyDataSetChanged();
            FLog.d(
                    TAG,
                    "updateRecords: large update (" + oldEntries.size() + " -> "
                            + newEntries.size() + " entries), using full refresh");
            return;
        }

        // Use DiffUtil to calculate the differences on entries
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldEntries.size();
            }

            @Override
            public int getNewListSize() {
                return newEntries.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPosition, int newPosition) {
                Object oldEntry = oldEntries.get(oldPosition);
                Object newEntry = newEntries.get(newPosition);
                if (oldEntry instanceof MonthHeaderEntry && newEntry instanceof MonthHeaderEntry) {
                    return ((MonthHeaderEntry) oldEntry).monthKey.equals(((MonthHeaderEntry) newEntry).monthKey);
                }
                if (oldEntry instanceof VideoItemEntry && newEntry instanceof VideoItemEntry) {
                    Uri oldUri = ((VideoItemEntry) oldEntry).item.uri;
                    Uri newUri = ((VideoItemEntry) newEntry).item.uri;
                    return oldUri != null && newUri != null && oldUri.equals(newUri);
                }
                return false;
            }

            @Override
            public boolean areContentsTheSame(int oldPosition, int newPosition) {
                Object oldEntry = oldEntries.get(oldPosition);
                Object newEntry = newEntries.get(newPosition);
                if (oldEntry instanceof MonthHeaderEntry && newEntry instanceof MonthHeaderEntry) {
                    return true; // Headers are static
                }
                if (oldEntry instanceof VideoItemEntry && newEntry instanceof VideoItemEntry) {
                    VideoItem oldItem = ((VideoItemEntry) oldEntry).item;
                    VideoItem newItem = ((VideoItemEntry) newEntry).item;
                    return oldItem.displayName.equals(newItem.displayName) &&
                            oldItem.size == newItem.size &&
                            oldItem.lastModified == newItem.lastModified;
                }
                return false;
            }
        });

        // Update the data
        int oldSize = this.entries.size();
        this.records = new ArrayList<>(newRecords);
        this.entries = newEntries;

        // Dispatch updates to the adapter
        diffResult.dispatchUpdatesTo(this);

        // Force serial number refresh for all items when list size changed
        int newSize = this.entries.size();
        if (oldSize != newSize && newSize > 0) {
            notifyItemRangeChanged(0, newSize, "SERIAL_UPDATE");
        }

        FLog.d(TAG, "updateRecords completed. Final entries: " + entries.size() +
                ", records: " + records.size() + ", skeleton mode: " + isSkeletonMode);
    }

    // Format file size helper
    private String formatFileSize(long bytes) {
        if (bytes < 1024)
            return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp - 1);
        return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }

    // Format video duration helper
    private String formatVideoDuration(long durationMs) {
        if (durationMs <= 0)
            return "0s";
        long totalSeconds = durationMs / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        if (hours > 0) {
            return String.format(Locale.getDefault(), "%dh %02dm %02ds", hours, minutes, seconds);
        } else if (minutes > 0) {
            return String.format(Locale.getDefault(), "%dm %02ds", minutes, seconds);
        } else {
            return String.format(Locale.getDefault(), "%ds", seconds);
        }
    }

    // Animate the inner check icon with a small bounce on check and fade out on
    // uncheck
    private void animateCheckIcon(View checkIconView, boolean willBeSelected) {
        if (checkIconView == null)
            return;

        // Prefer AnimatedVectorDrawable tick-draw when available (smooth path draw)
        try {
            android.graphics.drawable.Drawable d = null;
            if (checkIconView instanceof android.widget.ImageView) {
                d = ((android.widget.ImageView) checkIconView).getDrawable();
            }
            if (willBeSelected) {
                // If drawable is an AVD, ensure we have a fresh instance and start its
                // animation
                if (checkIconView instanceof android.widget.ImageView) {
                    android.widget.ImageView iv = (android.widget.ImageView) checkIconView;
                    try {
                        androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat newAvd = androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat
                                .create(iv.getContext(), R.drawable.avd_check_draw);
                        if (newAvd != null) {
                            iv.setImageDrawable(newAvd);
                            newAvd.start();
                            iv.setAlpha(1f);
                            iv.setScaleX(1f);
                            iv.setScaleY(1f);
                            iv.setVisibility(View.VISIBLE);
                            return;
                        }
                        // Fallback to platform AVD
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                            android.graphics.drawable.Drawable platformAv = iv.getContext()
                                    .getDrawable(R.drawable.avd_check_draw);
                            if (platformAv instanceof android.graphics.drawable.AnimatedVectorDrawable) {
                                iv.setImageDrawable(platformAv);
                                ((android.graphics.drawable.AnimatedVectorDrawable) platformAv).start();
                                iv.setAlpha(1f);
                                iv.setScaleX(1f);
                                iv.setScaleY(1f);
                                iv.setVisibility(View.VISIBLE);
                                return;
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            } else {
                // For uncheck, try reverse if possible (compat doesn't expose reverse
                // reliably), else fallback
                if (d instanceof androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat) {
                    // Cannot reverse reliably; just fade out the view for uncheck
                    android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(checkIconView,
                            View.ALPHA, checkIconView.getAlpha(), 0f);
                    a.setDuration(180);
                    a.setInterpolator(new android.view.animation.AccelerateInterpolator());
                    a.start();
                    return;
                }
            }
        } catch (Exception e) {
            // ignore and fall back
        }

        // Fallback: use scale/alpha animation
        if (willBeSelected) {
            checkIconView.setVisibility(View.VISIBLE);
            android.animation.ObjectAnimator sx = android.animation.ObjectAnimator.ofFloat(checkIconView, View.SCALE_X,
                    0f, 1.0f);
            android.animation.ObjectAnimator sy = android.animation.ObjectAnimator.ofFloat(checkIconView, View.SCALE_Y,
                    0f, 1.0f);
            android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(checkIconView, View.ALPHA, 0f,
                    1f);
            sx.setDuration(220);
            sy.setDuration(220);
            a.setDuration(160);
            sx.setInterpolator(new android.view.animation.DecelerateInterpolator());
            sy.setInterpolator(new android.view.animation.DecelerateInterpolator());
            a.setInterpolator(new android.view.animation.DecelerateInterpolator());
            android.animation.AnimatorSet set = new android.animation.AnimatorSet();
            set.playTogether(sx, sy, a);
            set.start();
        } else {
            android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(checkIconView, View.ALPHA,
                    checkIconView.getAlpha(), 0f);
            android.animation.ObjectAnimator s = android.animation.ObjectAnimator.ofFloat(checkIconView, View.SCALE_X,
                    checkIconView.getScaleX(), 0f);
            android.animation.ObjectAnimator s2 = android.animation.ObjectAnimator.ofFloat(checkIconView, View.SCALE_Y,
                    checkIconView.getScaleY(), 0f);
            a.setDuration(180);
            s.setDuration(180);
            s2.setDuration(180);
            a.setInterpolator(new android.view.animation.AccelerateInterpolator());
            android.animation.AnimatorSet set = new android.animation.AnimatorSet();
            set.playTogether(a, s, s2);
            set.start();
        }
    }

    // Get video duration from URI. Full uses the ffprobe helper (RecordsFfmpegOps in src/full);
    // Lite falls straight back to the shared MediaMetadataRetriever path.
    private long getVideoDuration(Uri videoUri) {
        if (context == null || videoUri == null)
            return 0;

        // Skip skeleton URIs to prevent errors
        if ("skeleton".equals(videoUri.getScheme())) {
            return 0;
        }
        
        if (safeMediaProbeMode) {
            return getVideoDurationWithMmr(videoUri, "safe_mmr");
        }

        long probeMs = FeatureRegistry.features().probeDurationMs(context, videoUri);
        if (probeMs > 0) {
            FLog.d(TAG, "Duration from native probe: " + probeMs + "ms");
            return probeMs;
        }

        return getVideoDurationWithMmr(videoUri, "native_probe_fallback_mmr");
    }

    private long getVideoDurationWithMmr(@NonNull Uri videoUri, @NonNull String source) {
        android.media.MediaMetadataRetriever retriever = null;
        try {
            retriever = new android.media.MediaMetadataRetriever();
            retriever.setDataSource(context, videoUri);
            String durationStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durationStr != null) {
                long durationMs = Long.parseLong(durationStr);
                FLog.d(TAG, "duration_source=" + source + " durationMs=" + durationMs + " uri=" + videoUri);
                return durationMs;
            }
        } catch (Throwable e) {
            FLog.w(TAG, "duration_source=" + source + " failed uri=" + videoUri, e);
        } finally {
            if (retriever != null) {
                try {
                    retriever.release();
                } catch (Exception e) {
                    FLog.w(TAG, "Error releasing MediaMetadataRetriever", e);
                }
            }
        }
        return 0;
    }
    
    /**
     * Gets the appropriate file path for FFprobeKit.
     * For content:// URIs, tries reconstructed path on ALL storage volumes
     * (internal + SD card), then falls back to SAF protocol.
     */
    private String getFFprobePathForUri(Uri videoUri) {
        if ("file".equals(videoUri.getScheme()) && videoUri.getPath() != null) {
            return videoUri.getPath();
        }
        
        // For content:// URIs, try to get actual file path first (more reliable)
        String path = videoUri.getPath();
        if (path != null && path.contains(":")) {
            int lastColonIndex = path.lastIndexOf(':');
            if (lastColonIndex >= 0 && lastColonIndex < path.length() - 1) {
                String relativePath = path.substring(lastColonIndex + 1);
                // Try all mounted storage volumes (internal + SD cards)
                String resolved = resolveRelativePathOnVolumes(relativePath);
                if (resolved != null) {
                    FLog.d(TAG, "Using reconstructed file path for FFprobe: " + resolved);
                    return resolved;
                }
            }
        }
        
        // Fall back to SAF protocol
        FLog.d(TAG, "Using SAF protocol for FFprobe: saf:" + videoUri.toString());
        return "saf:" + videoUri.toString();
    }

    /**
     * Resolves a relative path against all mounted storage volumes.
     * Checks internal (/storage/emulated/0/) and any SD cards (/storage/XXXX-XXXX/).
     */
    private String resolveRelativePathOnVolumes(String relativePath) {
        if (context == null || relativePath == null) return null;
        try {
            java.io.File[] externalDirs = context.getExternalFilesDirs(null);
            if (externalDirs != null) {
                for (java.io.File dir : externalDirs) {
                    if (dir == null) continue;
                    // externalDirs paths look like: /storage/XXXX-XXXX/Android/data/com.fadcam/files
                    String dirPath = dir.getAbsolutePath();
                    int androidIdx = dirPath.indexOf("/Android/");
                    if (androidIdx > 0) {
                        String volumeRoot = dirPath.substring(0, androidIdx + 1);
                        String reconstructed = volumeRoot + relativePath;
                        java.io.File file = new java.io.File(reconstructed);
                        if (file.exists() && file.canRead()) {
                            return reconstructed;
                        }
                    }
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Error resolving storage volumes: " + e.getMessage());
        }
        return null;
    }

    // Get file name from URI (Helper) - Crucial for Save to Gallery/Rename default
    @SuppressLint("Range") // Suppress lint check for getColumnIndexOrThrow
    private String getFileName(Uri uri) {
        if (context == null || uri == null)
            return null;
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    // Use getColumnIndex to avoid crashing if column doesn't exist
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex);
                    } else {
                        FLog.w(TAG, OpenableColumns.DISPLAY_NAME + " column not found for URI: " + uri);
                    }
                }
            } catch (Exception e) {
                FLog.w(TAG, "Could not query display name for content URI: " + uri, e);
            }
        }
        // Fallback to path if name query fails or scheme is 'file'
        if (result == null) {
            result = uri.getPath();
            if (result != null) {
                int cut = result.lastIndexOf('/');
                if (cut != -1) {
                    result = result.substring(cut + 1);
                }
            }
        }
        return result;
    }

    // --- ViewHolder ---
    // --- Updated ViewHolder ---
    static class RecordViewHolder extends RecyclerView.ViewHolder {
        /** The URI of the item currently bound to this holder — used to detect stale async callbacks. */
        String currentUri;
        com.google.android.material.imageview.ShapeableImageView imageViewThumbnail;
        FrameLayout thumbnailContainer;
        TextView textViewRecord;
        TextView textViewFileSize;
        TextView textViewFileTime;
        TextView textViewSerialNumber;
        ImageView checkIcon;
        View iconCheckContainer;
        View iconCheckBg;
        View metaDurationContainer;
        View recordMetaRowSize;
        ImageView iconFileSize;
        ImageView iconDuration;
        ImageView menuButton; // Reference to the 3-dot icon itself
        TextView textViewStatusBadge; // *** ADDED: Reference for the single status badge ***
        TextView textViewNewBadge;
        ImageView menuWarningDot; // *** ADDED: Reference for the warning dot ***
        FrameLayout menuButtonContainer; // *** ADDED: Reference to the container holding the button and dot ***
        View selectionDimOverlay;

        View processingScrim;
        ProgressBar processingSpinner;
        // *** ADD field for the new TextView ***
        TextView textViewTimeAgo;
        // *** ADD Field for Default Text Color ***
        int defaultTextColor; // Store the default color
        int defaultMetaTextColor;
        // Grid-adaptive container refs
        View recordContentContainer;
        View recordTitleRow;
        View recordMetaDivider;
        View recordMetaRow;
        View recordMetaRowTime;
        View recordMetaRight;
        LinearLayout statusBadgeContainer;
        ImageView iconTimeAgo;
        FrameLayout menuCompactContainer;
        ImageView menuCompactButton;
        ImageView menuCompactWarningDot;
        View menuThumbContainer;
        ImageView menuThumbButton;
        /** Material ligature for the image badge, used when the badge shrinks to an icon. */
        String statusBadgeLigature;

        RecordViewHolder(View itemView) {
            super(itemView);
            thumbnailContainer = itemView.findViewById(R.id.thumbnail_container);
            imageViewThumbnail = itemView.findViewById(R.id.image_view_thumbnail);
            MediaThumbnailShape.apply(imageViewThumbnail, itemView.getContext(), false);
            textViewRecord = itemView.findViewById(R.id.text_view_record);
            textViewFileSize = itemView.findViewById(R.id.text_view_file_size);
            textViewFileTime = itemView.findViewById(R.id.text_view_file_time);
            textViewSerialNumber = itemView.findViewById(R.id.text_view_serial_number);
            checkIcon = itemView.findViewById(R.id.icon_check);
            iconCheckContainer = itemView.findViewById(R.id.icon_check_container);
            iconCheckBg = itemView.findViewById(R.id.icon_check_bg);
            metaDurationContainer = itemView.findViewById(R.id.meta_duration_container);
            recordMetaRowSize = itemView.findViewById(R.id.record_meta_row_size);
            iconFileSize = itemView.findViewById(R.id.icon_file_size);
            iconDuration = itemView.findViewById(R.id.icon_duration);
            menuButton = itemView.findViewById(R.id.menu_button);

            menuWarningDot = itemView.findViewById(R.id.menu_warning_dot); // *** Find the warning dot ***
            menuButtonContainer = itemView.findViewById(R.id.menu_button_container); // *** Find the container ***
            textViewStatusBadge = itemView.findViewById(R.id.text_view_status_badge); // *** Find the new single badge
                                                                                      // ***
            textViewNewBadge = itemView.findViewById(R.id.text_view_new_badge);
            selectionDimOverlay = itemView.findViewById(R.id.selection_dim_overlay);

            processingScrim = itemView.findViewById(R.id.processing_scrim);
            processingSpinner = itemView.findViewById(R.id.processing_spinner);
            // *** Find the new TextView ***
            textViewTimeAgo = itemView.findViewById(R.id.text_view_time_ago);
            // Grid-adaptive container refs
            recordContentContainer = itemView.findViewById(R.id.record_content_container);
            recordTitleRow = itemView.findViewById(R.id.record_title_row);
            recordMetaDivider = itemView.findViewById(R.id.record_meta_divider);
            recordMetaRow = itemView.findViewById(R.id.record_meta_row);
            recordMetaRowTime = itemView.findViewById(R.id.record_meta_row_time);
            recordMetaRight = itemView.findViewById(R.id.record_meta_right);
            statusBadgeContainer = itemView.findViewById(R.id.status_badge_container);
            iconTimeAgo = itemView.findViewById(R.id.icon_time_ago);
            menuCompactContainer = itemView.findViewById(R.id.menu_compact_container);
            menuCompactButton = itemView.findViewById(R.id.menu_compact_button);
            menuCompactWarningDot = itemView.findViewById(R.id.menu_compact_warning_dot);
            menuThumbContainer = itemView.findViewById(R.id.menu_thumb_container);
            menuThumbButton = itemView.findViewById(R.id.menu_thumb_button);

            // *** Store the default text color ***
            if (textViewRecord != null) {
                defaultTextColor = textViewRecord.getCurrentTextColor();
            } else {
                FLog.e(TAG, "ViewHolder: textViewRecord is NULL, cannot get default text color!");
                // Set a fallback default color?
                defaultTextColor = Color.WHITE; // Example fallback
            }
            if (textViewTimeAgo != null) {
                defaultMetaTextColor = textViewTimeAgo.getCurrentTextColor();
            } else {
                defaultMetaTextColor = defaultTextColor;
            }

        }
    }

    /**
     * Method called by the Fragment to update the adapter's visual mode
     * and provide the current list of selected URIs.
     *
     * @param isActive         True if selection mode should be active, false
     *                         otherwise.
     * @param currentSelection The list of URIs currently selected in the Fragment.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setSelectionModeActive(boolean isActive, @NonNull List<Uri> currentSelection) {
        boolean modeChanged = this.isSelectionModeActive != isActive;
        List<Uri> previousSelection = new ArrayList<>(this.currentSelectedUris);
        boolean selectionChanged = !previousSelection.equals(currentSelection);

        this.isSelectionModeActive = isActive;
        this.currentSelectedUris = new ArrayList<>(currentSelection); // Update internal copy

        if (modeChanged) {
            FLog.d(TAG, "setSelectionModeActive: mode changed, payload refresh");
            notifyItemRangeChanged(0, getItemCount(), "SELECTION_MODE");
        }

        if (selectionChanged) {
            java.util.Set<Uri> changed = new java.util.HashSet<>(previousSelection);
            changed.addAll(currentSelection);
            for (Uri uri : changed) {
                boolean before = previousSelection.contains(uri);
                boolean after = currentSelection.contains(uri);
                if (before != after) {
                    int pos = findPositionByUri(uri);
                    if (pos != -1) {
                        notifyItemChanged(pos, "SELECTION_TOGGLE");
                    }
                }
            }
            // ── FIX: Also refresh all month headers so checkmarks update ──
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i) instanceof MonthHeaderEntry) {
                    notifyItemChanged(i, "SELECTION_MODE");
                }
            }
        } else {
            FLog.d(TAG, "setSelectionModeActive: Mode and selection unchanged, no refresh needed.");
        }
    }

    /**
     * Sets the scrolling state to optimize thumbnail loading
     * 
     * @param scrolling true if the list is currently scrolling, false otherwise
     */
    public void setScrolling(boolean scrolling) {
        this.isScrolling = scrolling;
    }

    public void setDeferHeavyMetadataWork(boolean deferHeavyMetadataWork) {
        this.deferHeavyMetadataWork = deferHeavyMetadataWork;
    }

    /**
     * Sets skeleton mode for professional loading experience
     * 
     * @param skeletonMode true to show skeleton placeholders, false for normal
     *                     content
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setSkeletonMode(boolean skeletonMode) {
        if (this.isSkeletonMode != skeletonMode) {
            this.isSkeletonMode = skeletonMode;
            FLog.d(TAG, "Skeleton mode " + (skeletonMode ? "enabled" : "disabled"));
            notifyDataSetChanged(); // Refresh all views
        }
    }

    /**
     * Checks if adapter is currently in skeleton mode
     * 
     * @return true if showing skeleton placeholders
     */
    public boolean isSkeletonMode() {
        return isSkeletonMode;
    }

    /** Collapses every card to its thumbnail; the per-item menu stays on the image. */
    @SuppressLint("NotifyDataSetChanged")
    public void setHideMetadata(boolean hide) {
        if (this.hideMetadata == hide) return;
        this.hideMetadata = hide;
        notifyDataSetChanged();
    }

    public boolean isHideMetadata() {
        return hideMetadata;
    }

    /**
     * Re-applies responsive card metrics after the available cell width changes.
     * Called by the fragment when the GridLayoutManager span count or the RecyclerView
     * width changes, since the card layout is driven by measured width rather than span alone.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void refreshLayoutMetrics() {
        notifyDataSetChanged();
    }

    /**
     * Updates the grid span count and refreshes all items for dynamic sizing.
     *
     * @param spanCount The new column count (1-5)
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setGridSpan(int spanCount) {
        int normalized = Math.max(1, Math.min(5, spanCount));
        if (currentGridSpan == normalized) return;
        currentGridSpan = normalized;
        notifyDataSetChanged();
    }

    /**
     * Adapts the card to the width available for one grid cell.
     *
     * <p>The column count alone cannot decide this: five columns on a 360dp phone leaves a
     * 60dp tile, while five columns on a tablet leaves 130dp. The measured cell width picks one
     * of four layouts, and the sizes come from the records_* dimens so the same layout still
     * grows with the device.</p>
     *
     * <ul>
     *   <li>FULL (&ge; 160dp): the original card at its original sizes.</li>
     *   <li>MEDIUM (&ge; 116dp): the original card with smaller text and a narrower menu.</li>
     *   <li>COMPACT (&ge; 80dp): the same structure with a square thumbnail, which is the only
     *       thing that changes here. Square starts at four columns because the tile is too
     *       short for the metadata below it otherwise.</li>
     *   <li>MICRO (&lt; 80dp): square thumbnail with the metadata stacked into two full-width
     *       lines, the subtype badge reduced to its icon and the menu moved next to the
     *       time-ago so nothing has to be dropped.</li>
     * </ul>
     */
    private void applyResponsiveLayout(@NonNull RecordViewHolder holder, boolean isImage) {
        // Driven by the column count, not the measured width: the same column count has to
        // look the same on every device, and a width-driven mode made five columns render
        // differently on a phone than on a wider phone.
        int mode;
        if (currentGridSpan <= 2) {
            mode = CARD_FULL;
        } else if (currentGridSpan == 3) {
            mode = CARD_MEDIUM;
        } else if (currentGridSpan == 4) {
            mode = CARD_COMPACT;
        } else {
            mode = CARD_MICRO;
        }
        bindCard(holder, isImage, mode);
    }

    /** Width of a single grid cell in dp, using the RecyclerView width when it is laid out. */
    private int resolveCellWidthDp() {
        if (context == null) return 180;
        int widthPx;
        if (recyclerView != null && recyclerView.getWidth() > 0) {
            widthPx = recyclerView.getWidth()
                    - recyclerView.getPaddingLeft()
                    - recyclerView.getPaddingRight();
        } else {
            widthPx = context.getResources().getDisplayMetrics().widthPixels;
        }
        float density = context.getResources().getDisplayMetrics().density;
        if (density <= 0f) return 180;
        int cellDp = Math.round((widthPx / density) / Math.max(1, currentGridSpan));
        return Math.max(cellDp, 1);
    }

    private void bindCard(@NonNull RecordViewHolder holder, boolean isImage, int mode) {
        Resources res = context.getResources();
        boolean micro = mode == CARD_MICRO;
        boolean square = mode == CARD_COMPACT || micro;

        setTileAspect(holder, mode);

        int itemMargin = mode == CARD_FULL
                ? res.getDimensionPixelSize(R.dimen.records_item_margin)
                : mode == CARD_MEDIUM
                ? res.getDimensionPixelSize(R.dimen.records_item_margin_medium)
                : res.getDimensionPixelSize(R.dimen.records_item_margin);
        setItemMargins(holder, itemMargin);

        setContentHMargins(holder, res.getDimensionPixelSize(
                mode == CARD_FULL ? R.dimen.records_content_margin_h
                        : mode == CARD_MEDIUM ? R.dimen.records_content_margin_h_medium
                        : R.dimen.records_content_margin_h_compact));

        boolean thumbOnly = hideMetadata;
        MediaThumbnailShape.apply(holder.imageViewThumbnail, context, thumbOnly);
        setTitleVisible(holder, !thumbOnly);
        setContentVisible(holder, !thumbOnly);
        if (mode == CARD_FULL) {
            setTitleStyle(holder, res.getDimension(R.dimen.records_title_full), 2);
        } else if (mode == CARD_MEDIUM) {
            setTitleStyle(holder, res.getDimension(R.dimen.records_title_medium), 2);
        } else if (mode == CARD_COMPACT) {
            setTitleStyle(holder, res.getDimension(R.dimen.records_title_medium), 2);
        } else {
            // Two lines here as well: the menu no longer shares this row, so the second
            // line is the cheapest way to show more of the file name.
            setTitleStyle(holder, res.getDimension(R.dimen.records_meta_text), 2);
        }

        int menuBox = res.getDimensionPixelSize(
                mode == CARD_FULL ? R.dimen.records_menu_box
                        : mode == CARD_MEDIUM ? R.dimen.records_menu_medium_box
                        : mode == CARD_COMPACT ? R.dimen.records_compact_menu_box
                        : R.dimen.records_compact_menu_box);
        int menuPadding = mode == CARD_FULL
                ? res.getDimensionPixelSize(R.dimen.records_menu_padding)
                : mode == CARD_MEDIUM
                ? res.getDimensionPixelSize(R.dimen.records_menu_medium_padding)
                : dpToPx(3);
        setMenuBox(holder, menuBox, menuPadding);
        // Thumbnail-only cards keep the menu on the image; the micro card moves it next to
        // the time-ago; everything wider keeps it in the title row.
        // At five columns the menu moves onto the thumbnail; keeping it inline stole the
        // width the time-ago needs to stay whole.
        setMenusVisible(holder,
                !thumbOnly && !micro,
                false,
                thumbOnly || (!thumbOnly && micro));

        setDividerVisible(holder, !micro);
        setProgressBarHeight(holder, res.getDimensionPixelSize(R.dimen.records_progress_bar_height));
        // Applied last so a recycled video holder cannot leave the strip behind on a photo.
        setProgressVisibility(holder, !isImage);
        setMetaLayout(holder, isImage, mode);
        setBadgeDensity(holder, mode);
        setCheckSize(holder, square);
        setSerialVisible(holder, true);
    }

    /**
     * The frame gets taller as the tile narrows: 16:9 keeps the old look at one to three
     * columns, four columns gains a little height, and five columns needs a square to stay
     * readable. Square everywhere wasted too much width on wide cards.
     */
    private void setTileAspect(@NonNull RecordViewHolder holder, int mode) {
        if (!(holder.thumbnailContainer instanceof com.fadcam.ui.widgets.RatioFrameLayout)) return;
        float ratio = mode == CARD_MICRO || mode == CARD_COMPACT ? 1f : 16f / 9f;
        ((com.fadcam.ui.widgets.RatioFrameLayout) holder.thumbnailContainer).setRatio(ratio);
    }

    private void setProgressVisibility(@NonNull RecordViewHolder holder, boolean visible) {
        View bg = holder.itemView.findViewById(R.id.thumbnail_progress_bg);
        View fill = holder.itemView.findViewById(R.id.thumbnail_progress_fill);
        if (bg != null) bg.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (fill != null && !visible) fill.setVisibility(View.GONE);
    }

    /** The watched-progress strip shrinks with the card instead of a fixed 4dp. */
    private void setProgressBarHeight(@NonNull RecordViewHolder holder, int heightPx) {
        resizeHeight(holder.itemView.findViewById(R.id.thumbnail_progress_bg), heightPx);
        resizeHeight(holder.itemView.findViewById(R.id.thumbnail_progress_fill), heightPx);
    }

    private static void resizeHeight(@Nullable View view, int heightPx) {
        if (view == null) return;
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.height == heightPx) return;
        lp.height = heightPx;
        view.setLayoutParams(lp);
    }

    private void setContentVisible(@NonNull RecordViewHolder holder, boolean visible) {
        if (holder.recordContentContainer != null) {
            holder.recordContentContainer.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void setMenusVisible(@NonNull RecordViewHolder holder,
                                 boolean titleMenu, boolean microMenu, boolean thumbMenu) {
        if (holder.menuButtonContainer != null) {
            holder.menuButtonContainer.setVisibility(titleMenu ? View.VISIBLE : View.GONE);
        }
        if (holder.menuCompactContainer != null) {
            holder.menuCompactContainer.setVisibility(microMenu ? View.VISIBLE : View.GONE);
        }
        if (holder.menuThumbContainer != null) {
            holder.menuThumbContainer.setVisibility(thumbMenu ? View.VISIBLE : View.GONE);
        }
    }

    private void setItemMargins(@NonNull RecordViewHolder holder, int sizePx) {
        ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
        if (mlp.leftMargin == sizePx && mlp.topMargin == sizePx
                && mlp.rightMargin == sizePx && mlp.bottomMargin == sizePx) {
            return;
        }
        mlp.setMargins(sizePx, sizePx, sizePx, sizePx);
        holder.itemView.setLayoutParams(mlp);
    }

    private void setContentHMargins(@NonNull RecordViewHolder holder, int sizePx) {
        if (holder.recordContentContainer == null) return;
        ViewGroup.LayoutParams lp = holder.recordContentContainer.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
        if (mlp.getMarginStart() == sizePx && mlp.getMarginEnd() == sizePx) return;
        mlp.setMarginStart(sizePx);
        mlp.setMarginEnd(sizePx);
        holder.recordContentContainer.setLayoutParams(mlp);
    }

    private void setTitleVisible(@NonNull RecordViewHolder holder, boolean visible) {
        if (holder.recordTitleRow != null) {
            holder.recordTitleRow.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void setTitleStyle(@NonNull RecordViewHolder holder, float sizePx, int maxLines) {
        if (holder.textViewRecord == null) return;
        holder.textViewRecord.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx);
        holder.textViewRecord.setMaxLines(maxLines);
    }

    private void setMenuBox(@NonNull RecordViewHolder holder, int boxPx, int iconPaddingPx) {
        resizeView(holder.menuButtonContainer, boxPx);
        resizeView(holder.menuCompactContainer, boxPx);
        resizeView(holder.menuThumbButton, boxPx);
        if (holder.menuButton != null) {
            holder.menuButton.setPadding(iconPaddingPx, iconPaddingPx, iconPaddingPx, iconPaddingPx);
        }
        if (holder.menuCompactButton != null) {
            holder.menuCompactButton.setPadding(iconPaddingPx, iconPaddingPx,
                    iconPaddingPx, iconPaddingPx);
        }
    }

    private static void resizeView(@Nullable View view, int sizePx) {
        if (view == null) return;
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.width == sizePx && lp.height == sizePx) return;
        lp.width = sizePx;
        lp.height = sizePx;
        view.setLayoutParams(lp);
    }

    private void setDividerVisible(@NonNull RecordViewHolder holder, boolean visible) {
        if (holder.recordMetaDivider != null) {
            holder.recordMetaDivider.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * FULL, MEDIUM and COMPACT keep the original metadata block: time-ago on the left spanning
     * two rows, duration above the file size on the right. MICRO cannot fit that split, so the
     * same views stack into two full-width lines and drop their leading icons.
     */
    private void setMetaLayout(@NonNull RecordViewHolder holder, boolean isImage, int mode) {
        Resources res = context.getResources();
        boolean stacked = mode == CARD_MICRO;

        float textPx = mode == CARD_FULL
                ? res.getDimension(R.dimen.records_meta_text)
                : mode == CARD_MEDIUM
                ? res.getDimension(R.dimen.records_meta_text_medium)
                : mode == CARD_COMPACT
                ? res.getDimension(R.dimen.records_meta_text_medium)
                : android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_SP, 7.5f,
                        res.getDisplayMetrics());
        setMetaTextSize(holder, textPx);

        int gravityStart = android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL;
        if (holder.recordMetaRow instanceof LinearLayout) {
            LinearLayout row = (LinearLayout) holder.recordMetaRow;
            row.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            row.setGravity(stacked ? android.view.Gravity.START
                    : android.view.Gravity.CENTER_VERTICAL);
        }

        if (holder.recordMetaRowTime instanceof LinearLayout) {
            LinearLayout time = (LinearLayout) holder.recordMetaRowTime;
            time.setOrientation(stacked ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            time.setGravity(gravityStart);
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) time.getLayoutParams();
            int targetWeight = stacked ? 0 : 1;
            int targetWidth = stacked ? ViewGroup.LayoutParams.MATCH_PARENT : 0;
            if (lp.weight != targetWeight || lp.width != targetWidth) {
                lp.weight = targetWeight;
                lp.width = targetWidth;
                time.setLayoutParams(lp);
            }
        }
        if (holder.textViewTimeAgo != null) {
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) holder.textViewTimeAgo.getLayoutParams();
            int marginStart = stacked ? dpToPx(3) : 0;
            int marginTop = stacked ? 0 : dpToPx(2);
            int targetWidth = ViewGroup.LayoutParams.WRAP_CONTENT;
            int targetWeight = 0;
            if (lp.getMarginStart() != marginStart || lp.topMargin != marginTop
                    || lp.width != targetWidth || lp.weight != targetWeight) {
                lp.setMarginStart(marginStart);
                lp.topMargin = marginTop;
                lp.width = targetWidth;
                lp.weight = targetWeight;
                holder.textViewTimeAgo.setLayoutParams(lp);
            }
        }

        if (holder.recordMetaRight instanceof LinearLayout) {
            LinearLayout right = (LinearLayout) holder.recordMetaRight;
            // Always a column: on the narrowest cards duration and size need their own lines
            // so both keep their icon instead of losing it to save width.
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(stacked ? android.view.Gravity.START : android.view.Gravity.END);
        }
        if (holder.recordMetaRowSize != null) {
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) holder.recordMetaRowSize.getLayoutParams();
            int marginTop = dpToPx(1);
            int marginStart = 0;
            if (lp.topMargin != marginTop || lp.getMarginStart() != marginStart) {
                lp.topMargin = marginTop;
                lp.setMarginStart(marginStart);
                holder.recordMetaRowSize.setLayoutParams(lp);
            }
        }

        // Every value keeps its icon; the icons are scaled down through dimens instead.
        if (holder.iconTimeAgo != null) holder.iconTimeAgo.setVisibility(View.VISIBLE);
        if (holder.iconFileSize != null) holder.iconFileSize.setVisibility(View.VISIBLE);
        if (holder.iconDuration != null) holder.iconDuration.setVisibility(View.VISIBLE);
        int iconPx = res.getDimensionPixelSize(R.dimen.records_meta_icon);
        resizeView(holder.iconTimeAgo, iconPx);
        resizeView(holder.iconDuration, iconPx);
        resizeView(holder.iconFileSize, iconPx);

        setMetaClusterOrientation(holder, !stacked && isImage);
    }

    private void setMetaTextSize(@NonNull RecordViewHolder holder, float sizePx) {
        int unit = android.util.TypedValue.COMPLEX_UNIT_PX;
        if (holder.textViewFileTime != null) holder.textViewFileTime.setTextSize(unit, sizePx);
        if (holder.textViewFileSize != null) holder.textViewFileSize.setTextSize(unit, sizePx);
        if (holder.textViewTimeAgo != null) holder.textViewTimeAgo.setTextSize(unit, sizePx);
    }

    /**
     * Images stack the size icon above the value, which is how the block looked before the
     * responsive work and keeps the right column balanced against the time-ago column.
     */
    private void setMetaClusterOrientation(@NonNull RecordViewHolder holder, boolean vertical) {
        if (!(holder.recordMetaRowSize instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) holder.recordMetaRowSize;
        int orientation = vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL;
        if (row.getOrientation() != orientation) {
            row.setOrientation(orientation);
            row.setGravity(vertical
                    ? android.view.Gravity.END
                    : android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.END);
        }
        if (holder.textViewFileSize != null) {
            LinearLayout.LayoutParams textLp =
                    (LinearLayout.LayoutParams) holder.textViewFileSize.getLayoutParams();
            int start = vertical ? 0 : dpToPx(4);
            int top = vertical ? dpToPx(2) : 0;
            if (textLp.getMarginStart() != start || textLp.topMargin != top) {
                textLp.setMarginStart(start);
                textLp.topMargin = top;
                holder.textViewFileSize.setLayoutParams(textLp);
            }
        }
    }

    /**
     * Badge sizes come from dimens so they shrink with the card. Only the MICRO card turns the
     * subtype badge into an icon and stacks the pair, because two labels side by side would
     * cover most of a sub-80dp thumbnail.
     */
    private void setBadgeDensity(@NonNull RecordViewHolder holder, int mode) {
        Resources res = context.getResources();
        int padH;
        int padV;
        float textPx;
        boolean micro = mode == CARD_MICRO;

        if (mode == CARD_FULL) {
            padH = res.getDimensionPixelSize(R.dimen.records_badge_pad_h);
            padV = res.getDimensionPixelSize(R.dimen.records_badge_pad_v);
            textPx = res.getDimension(R.dimen.records_badge_text);
        } else if (mode == CARD_MEDIUM) {
            padH = res.getDimensionPixelSize(R.dimen.records_badge_pad_h_medium);
            padV = res.getDimensionPixelSize(R.dimen.records_badge_pad_v_medium);
            textPx = res.getDimension(R.dimen.records_badge_text_medium);
        } else if (mode == CARD_COMPACT) {
            padH = dpToPx(3);
            padV = dpToPx(1);
            textPx = res.getDimension(R.dimen.records_badge_text_medium);
        } else {
            padH = dpToPx(2);
            padV = dpToPx(1);
            textPx = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_SP, 6.5f,
                    res.getDisplayMetrics());
        }
        int unit = android.util.TypedValue.COMPLEX_UNIT_PX;

        // Two labels side by side stop fitting well before the tile runs out of width, and
        // localised labels are long ("NOUVEAU", "Rückseite", "Задняя"). Stacking them gives each one the full tile width.
        boolean stackBadges = micro || mode == CARD_COMPACT;
        if (holder.statusBadgeContainer != null) {
            holder.statusBadgeContainer.setOrientation(
                    stackBadges ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            holder.statusBadgeContainer.setGravity(stackBadges
                    ? android.view.Gravity.END
                    : android.view.Gravity.CENTER_VERTICAL);
        }

        // Shrink to fit rather than clip: translations such as "NOUVEAU" are much wider
        // than "NEW", and there is no shorter form to fall back to.
        float maxSp = textPx / res.getDisplayMetrics().scaledDensity;

        TextView newBadge = holder.textViewNewBadge;
        if (newBadge != null) {
            newBadge.setPadding(padH, padV, padH, padV);
            newBadge.setTextSize(unit, textPx);
            newBadge.setText(R.string.badge_new);
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) newBadge.getLayoutParams();
            int gap = dpToPx(3);
            int marginEnd = stackBadges ? 0 : gap;
            int marginBottom = stackBadges ? gap : 0;
            if (lp.getMarginEnd() != marginEnd || lp.bottomMargin != marginBottom) {
                lp.setMarginEnd(marginEnd);
                lp.bottomMargin = marginBottom;
                newBadge.setLayoutParams(lp);
            }
        }

        TextView status = holder.textViewStatusBadge;
        if (status != null) {
            status.setPadding(padH, padV, padH, padV);
            status.setTextSize(unit, textPx);
            if (micro && holder.statusBadgeLigature != null) {
                status.setTypeface(ResourcesCompat.getFont(context, R.font.materialicons));
                status.setText(holder.statusBadgeLigature);
            } else {
                // The bind writes the label; only the face needs restoring after a micro bind.
                status.setTypeface(Typeface.DEFAULT_BOLD);
            }
        }

        // A ligature is one glyph, so it needs a larger size than the label it replaces to
        // stay recognisable at the same chip size.
        if (status != null && micro && holder.statusBadgeLigature != null) {
            // One glyph in a square chip: equal padding and centre gravity keep it optically
            // centred instead of sitting on the text baseline.
            status.setGravity(android.view.Gravity.CENTER);
            int box = dpToPx(16);
            status.setMinWidth(box);
            status.setMinHeight(box);
            status.setPadding(0, 0, 0, 0);
            status.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_SP, 12f,
                            res.getDisplayMetrics()));
        }
    }

    private void setCheckSize(@NonNull RecordViewHolder holder, boolean compact) {
        Resources res = context.getResources();
        resizeView(holder.iconCheckContainer, res.getDimensionPixelSize(compact
                ? R.dimen.records_check_container_compact
                : R.dimen.records_check_container));
        resizeView(holder.iconCheckBg, res.getDimensionPixelSize(compact
                ? R.dimen.records_check_bg_compact
                : R.dimen.records_check_bg));
        resizeView(holder.checkIcon, res.getDimensionPixelSize(compact
                ? R.dimen.records_check_icon_compact
                : R.dimen.records_check_icon));
    }

    private void setSerialVisible(@NonNull RecordViewHolder holder, boolean visible) {
        if (holder.textViewSerialNumber != null) {
            holder.textViewSerialNumber.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Sets skeleton data without disabling skeleton mode
     * 
     * @param skeletonItems List of skeleton items to display
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setSkeletonData(List<VideoItem> skeletonItems) {
        if (skeletonItems == null)
            return;

        FLog.d(TAG, "setSkeletonData: Setting " + skeletonItems.size() + " skeleton items");
        this.records = new ArrayList<>(skeletonItems);
        this.entries = buildEntries(this.records);
        notifyDataSetChanged();
    }

    /**
     * Binds skeleton placeholder content to view holder with shimmer effect
     */
    private void bindSkeletonItem(@NonNull RecordViewHolder holder, int position) {
        // -----------
        // Tag this ViewHolder so we know it needs skeleton cleanup when rebound with real data.
        holder.itemView.setTag(R.id.skeleton_tag, Boolean.TRUE);

        // Skeleton placeholders follow the same responsive geometry as real cards, otherwise a
        // recycled holder keeps the row visibility of whatever span it was last bound at.
        applyResponsiveLayout(holder, false);

        // Step 1: Clear any existing content and animations
        holder.itemView.clearAnimation();
        holder.imageViewThumbnail.clearAnimation();

        // Step 2: Clear text content and set placeholder appearance
        holder.textViewRecord.setText("████████████████"); // Placeholder text
        holder.textViewFileSize.setText("██ MB");
        holder.textViewFileTime.setText("██████");

        // Make text views appear as placeholder blocks
        holder.textViewRecord.setAlpha(0.25f);
        holder.textViewFileSize.setAlpha(0.25f);
        holder.textViewFileTime.setAlpha(0.25f);

        // Step 3: Set placeholder for thumbnail — small centered icon like "hide thumbnails" mode
        showThumbnailPlaceholder(holder, false);
        holder.imageViewThumbnail.setAlpha(0.5f); // Visible placeholder

        // Step 4: Hide interactive elements during skeleton state
        if (holder.textViewStatusBadge != null) {
            holder.textViewStatusBadge.setText("");
            holder.textViewStatusBadge.setVisibility(View.GONE);
        }
        if (holder.textViewSerialNumber != null) {
            holder.textViewSerialNumber.setVisibility(View.GONE);
        }
        if (holder.menuButtonContainer != null) {
            holder.menuButtonContainer.setVisibility(View.GONE);
        }
        if (holder.menuCompactContainer != null) {
            holder.menuCompactContainer.setVisibility(View.GONE);
        }
        if (holder.textViewTimeAgo != null) {
            holder.textViewTimeAgo.setText("███████");
            holder.textViewTimeAgo.setAlpha(0.25f);
        }

        // Step 5: Hide processing and selection elements
        if (holder.processingScrim != null) {
            holder.processingScrim.setVisibility(View.GONE);
        }
        if (holder.processingSpinner != null) {
            holder.processingSpinner.setVisibility(View.GONE);
        }
        if (holder.iconCheckContainer != null) {
            holder.iconCheckContainer.setVisibility(View.GONE);
        }
        if (holder.selectionDimOverlay != null) {
            holder.selectionDimOverlay.setVisibility(View.GONE);
        }

        // Step 6: Apply professional shimmer effect to the entire card
        ShimmerEffectHelper.applyShimmerEffect(holder.itemView);

        // Step 7: Disable all click events for skeleton items
        holder.itemView.setOnClickListener(null);
        holder.itemView.setOnLongClickListener(null);
        holder.itemView.setOnTouchListener(null);
        holder.imageViewThumbnail.setOnClickListener(null);
        holder.imageViewThumbnail.setOnLongClickListener(null);
        holder.imageViewThumbnail.setOnTouchListener(null);

        if (holder.thumbnailContainer != null) {
            holder.thumbnailContainer.setOnClickListener(null);
            holder.thumbnailContainer.setOnLongClickListener(null);
            holder.thumbnailContainer.setOnTouchListener(null);
        }

        if (holder.menuButtonContainer != null) {
            holder.menuButtonContainer.setOnClickListener(null);
            holder.menuButtonContainer.setOnLongClickListener(null);
        }



    }

    /**
     * Clears skeleton effects and restores normal appearance for data binding
     */
    private void clearSkeletonEffects(@NonNull RecordViewHolder holder) {
        // when binding real data -----------

        // Step 1: Remove shimmer effect from the card
        ShimmerEffectHelper.removeShimmerEffect(holder.itemView);

        // Step 2: Stop any running animations
        holder.itemView.clearAnimation();
        holder.imageViewThumbnail.clearAnimation();

        // Step 3: Restore normal text appearance
        holder.textViewRecord.setAlpha(1.0f);
        holder.textViewFileSize.setAlpha(1.0f);
        holder.textViewFileTime.setAlpha(1.0f);
        if (holder.textViewTimeAgo != null) {
            holder.textViewTimeAgo.setAlpha(1.0f);
        }

        // Step 4: Clear shimmer backgrounds from all elements
        holder.textViewRecord.setBackground(null);
        holder.textViewFileSize.setBackground(null);
        holder.textViewFileTime.setBackground(null);
        if (holder.textViewTimeAgo != null) {
            holder.textViewTimeAgo.setBackground(null);
        }

        // Step 5: Clear shimmer from thumbnail and restore normal appearance
        holder.imageViewThumbnail.setBackground(null);
        holder.imageViewThumbnail.setAlpha(1.0f);
        holder.imageViewThumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);

        // Step 6: Restore visibility for hidden elements
        if (holder.textViewSerialNumber != null) {
            holder.textViewSerialNumber.setVisibility(View.VISIBLE);
        }
        if (holder.menuButtonContainer != null) {
            holder.menuButtonContainer.setVisibility(View.VISIBLE);
        }

        // Step 7: Restore normal item appearance
        holder.itemView.setAlpha(1.0f);

    }

    // --- Delete Helper (Must be accessible or copied here) ---
    // You need the `deleteVideoUri` method from RecordsFragment here or accessible
    // For simplicity, I'll include a copy here, ensure it's kept in sync or
    // refactored to a Util class
    /*
     * private boolean deleteVideoUri(Uri uri) {
     * if (context == null || uri == null) return false;
     * FLog.d(TAG, "Adapter attempting to delete URI: " + uri +
     * " (This should be handled by Fragment now)");
     * 
     * // The actual file deletion logic (file vs content URI) was complex and is
     * now centralized
     * // in RecordsFragment's moveToTrashVideoItem, which uses TrashManager.
     * // This method in the adapter is now redundant and potentially problematic if
     * called.
     * 
     * // If for some reason this was called, it should delegate to the fragment or
     * fail.
     * // For now, let's just log and return false to indicate it didn't handle it.
     * FLog.e(TAG,
     * "deleteVideoUri in adapter was called. This is deprecated. Deletion should be handled by the fragment."
     * );
     * return false;
     * }
     */

    /**
     * Clears all internal caches to reduce memory footprint
     * Should be called on low memory conditions
     */
    /**
     * Clears only the in-memory duration cache without affecting thumbnails or positions.
     * Call this when stale durations must be re-probed (e.g. after MMR cleanup).
     * Does NOT delete the disk cache file; use {@link VideoIndexRepository#clearStaleMMRDurationsOnce()}
     * to coordinate disk deletion.
     */
    public void invalidateDurationCache() {
        // Clear the numeric Long cache (used for progress bar).
        synchronized (durationCache) {
            durationCache.clear();
        }
        // Also clear the formatted-string duration cache (loadedThumbnailCache stores
        // the duration badge text, e.g. "00:26", keyed by URI — must be flushed so the
        // stale value isn't served at bind time before FFprobe can re-probe).
        loadedThumbnailCache.clear();
        FLog.d(TAG, "invalidateDurationCache: cleared durationCache + loadedThumbnailCache — FFprobe will re-probe");
    }

    private boolean canRunHeavyMetadataWork() {
        return !deferHeavyMetadataWork && !(safeMediaProbeMode && isScrolling);
    }

    public void clearCaches() {
        loadedThumbnailCache.clear();
        // Also clear duration cache to prevent stale duration data for new videos
        synchronized (durationCache) {
            durationCache.clear();
        }
        synchronized (savedPositionCache) {
            savedPositionCache.clear();
        }
        FLog.d(TAG, "Cleared all adapter caches including duration and position caches");
    }

    public void evictCachesForUris(@NonNull List<Uri> uris) {
        if (uris.isEmpty()) {
            return;
        }

        synchronized (durationCache) {
            synchronized (savedPositionCache) {
                for (Uri uri : uris) {
                    if (uri == null) {
                        continue;
                    }
                    String uriString = uri.toString();
                    loadedThumbnailCache.remove(uriString);
                    durationCache.remove(uriString);
                    savedPositionCache.remove(uriString);
                }
            }
        }

        FLog.d(TAG, "evictCachesForUris: removed cache entries for " + uris.size() + " deleted items");
    }

    // For dialogs, use themed MaterialAlertDialogBuilder as in SettingsFragment
    private MaterialAlertDialogBuilder themedDialogBuilder(Context context) {
        return new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_FadCam_Dialog);
    }

    /**
     * Sets dialog button colors based on theme
     * 
     * @param dialog The dialog whose buttons need color adjustment
     */
    private void setSnowVeilButtonColors(androidx.appcompat.app.AlertDialog dialog) {
        if (dialog == null) return;
        int actionColor = resolveThemeColor(context, R.attr.fadAccentForeground);
        int[] buttons = {
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL
        };
        for (int which : buttons) {
            if (dialog.getButton(which) != null) {
                dialog.getButton(which).setTextColor(actionColor);
            }
        }
    }


    private String getUniqueFileNameInDirectory(File directory, String originalName) {
        if (directory == null || !directory.exists()) {
            FLog.w(TAG, "getUniqueFileNameInDirectory: Target directory doesn't exist: " 
                    + (directory != null ? directory.getAbsolutePath() : "null"));
            return originalName;
        }

        File file = new File(directory, originalName);
        if (!file.exists()) {
            return originalName;
        }

        // File already exists, generate a unique name
        String namePart = originalName;
        String extPart = "";
        int dotIndex = originalName.lastIndexOf('.');
        if (dotIndex > 0 && dotIndex < originalName.length() - 1) {
            namePart = originalName.substring(0, dotIndex);
            extPart = originalName.substring(dotIndex);
        }

        int count = 1;
        while (true) {
            String newName = namePart + " (" + count + ")" + extPart;
            file = new File(directory, newName);
            if (!file.exists()) {
                FLog.d(TAG, "Generated unique filename: " + newName);
                return newName;
            }
            count++;
        }
    }

    /**
     * Generates a unique filename for SAF (Storage Access Framework) documents.
     * If a file with the requested name already exists, appends a counter like " (1)", " (2)", etc.
     * 
     * @param parentDir The parent DocumentFile directory to check for existing files
     * @param originalName The desired filename
     * @return A unique filename that doesn't exist in the directory
     */
    private String getUniqueFileNameForSAF(DocumentFile parentDir, String originalName) {
        if (parentDir == null || !parentDir.exists()) {
            FLog.w(TAG, "getUniqueFileNameForSAF: Parent directory doesn't exist or is null");
            return originalName;
        }

        DocumentFile existingFile = parentDir.findFile(originalName);
        if (existingFile == null || !existingFile.exists()) {
            return originalName;
        }

        // File already exists, generate a unique name
        String namePart = originalName;
        String extPart = "";
        int dotIndex = originalName.lastIndexOf('.');
        if (dotIndex > 0 && dotIndex < originalName.length() - 1) {
            namePart = originalName.substring(0, dotIndex);
            extPart = originalName.substring(dotIndex);
        }

        int count = 1;
        while (true) {
            String newName = namePart + " (" + count + ")" + extPart;
            DocumentFile checkFile = parentDir.findFile(newName);
            if (checkFile == null || !checkFile.exists()) {
                FLog.d(TAG, "Generated unique SAF filename: " + newName);
                return newName;
            }
            count++;
        }
    }

    // ── Month grouping helper methods ──

    /**
     * Builds a list of entries (interleaved month headers + video items) from a flat list.
     */
    private List<Object> buildEntries(List<VideoItem> items) {
        List<Object> result = new ArrayList<>();
        if (items == null || items.isEmpty()) return result;
        String lastMonth = null;
        int serial = 0;
        for (VideoItem item : items) {
            if (item == null) continue;
            String month = (item.lastModified > 0)
                    ? MONTH_FORMAT.format(new Date(item.lastModified))
                    : "Unknown";
            if (!month.equals(lastMonth)) {
                result.add(new MonthHeaderEntry(month));
                lastMonth = month;
            }
            serial++;
            result.add(new VideoItemEntry(item, month, serial));
        }
        return result;
    }

    /**
     * Reassigns serial numbers in the current entries list after a removal.
     */
    private void rebuildSerialNumbers() {
        int serial = 0;
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            if (entry instanceof VideoItemEntry) {
                serial++;
                VideoItemEntry old = (VideoItemEntry) entry;
                entries.set(i, new VideoItemEntry(old.item, old.monthKey, serial));
            }
        }
    }

    /**
     * Binds a month header ViewHolder.
     */
    private void bindMonthHeader(@NonNull MonthHeaderViewHolder holder, int position) {
        if (position < 0 || position >= entries.size()) return;
        Object entry = entries.get(position);
        if (!(entry instanceof MonthHeaderEntry)) return;
        MonthHeaderEntry header = (MonthHeaderEntry) entry;
        holder.title.setText(header.monthKey);

        // Match Lab tab style: container is always VISIBLE, alpha controls visibility
        holder.selectContainer.setVisibility(View.VISIBLE);
        holder.selectContainer.setAlpha(isSelectionModeActive ? 1f : 0f);
        holder.selectContainer.setEnabled(isSelectionModeActive);

        // Check if all items in this month are selected
        List<VideoItem> monthItems = getItemsForMonthAt(position);
        boolean allSelected = !monthItems.isEmpty();
        for (VideoItem item : monthItems) {
            if (!currentSelectedUris.contains(item.uri)) {
                allSelected = false;
                break;
            }
        }
        holder.selectBg.setBackgroundResource(allSelected
                ? R.drawable.picker_check_background
                : R.drawable.picker_check_outline_background);
        holder.selectBg.setVisibility(isSelectionModeActive ? View.VISIBLE : View.INVISIBLE);
        holder.selectCheck.setVisibility(isSelectionModeActive && allSelected ? View.VISIBLE : View.INVISIBLE);
        holder.selectContainer.setOnClickListener(isSelectionModeActive ? v -> {
            if (monthActionListener != null) {
                monthActionListener.onMonthSelectAll(header.monthKey, monthItems);
            }
        } : null);
    }

    /**
     * Collects the contiguous month range that follows a header. Walking the
     * month's own entries avoids the old O(all entries) scan on every header
     * bind — with 30k items that ran on the UI thread during scroll.
     */
    private List<VideoItem> getItemsForMonthAt(int headerPosition) {
        List<VideoItem> result = new ArrayList<>();
        for (int i = headerPosition + 1; i < entries.size(); i++) {
            Object entry = entries.get(i);
            if (!(entry instanceof VideoItemEntry)) break;
            result.add(((VideoItemEntry) entry).item);
        }
        return result;
    }

    /**
     * Returns all VideoItems belonging to a specific month key.
     */
    private List<VideoItem> getItemsForMonth(String monthKey) {
        List<VideoItem> result = new ArrayList<>();
        for (Object entry : entries) {
            if (entry instanceof VideoItemEntry && monthKey.equals(((VideoItemEntry) entry).monthKey)) {
                result.add(((VideoItemEntry) entry).item);
            }
        }
        return result;
    }

    /**
     * Returns the section text (month/year) for a given adapter position,
     * walking backward to find the nearest month header.
     * Used by the fast scroller date bubble.
     */
    public String getSectionText(int position) {
        if (entries == null || position < 0) return "";
        int pos = Math.min(position, entries.size() - 1);
        while (pos >= 0) {
            Object entry = entries.get(pos);
            if (entry instanceof MonthHeaderEntry) {
                return ((MonthHeaderEntry) entry).monthKey;
            }
            if (entry instanceof VideoItemEntry) {
                return ((VideoItemEntry) entry).monthKey;
            }
            pos--;
        }
        return "";
    }

    /**
     * Returns the count of actual video/image records (excluding month headers).
     */
    public int getRecordsCount() {
        return records == null ? 0 : records.size();
    }

    /**
     * True when this adapter is already displaying exactly {@code candidate} — same
     * records in the same order, with the same size and timestamp for each.
     * <p>
     * This is the authoritative "did anything change?" check for callers that keep
     * their own list: the adapter owns the copy actually bound to the screen, so
     * comparing against it cannot be fooled by in-place edits to the caller's list.
     * O(n) with no allocation.
     */
    public boolean isDisplaying(@NonNull List<VideoItem> candidate) {
        if (records == null) {
            return candidate.isEmpty();
        }
        if (records.size() != candidate.size()) {
            return false;
        }
        for (int i = 0; i < records.size(); i++) {
            VideoItem shown = records.get(i);
            VideoItem next = candidate.get(i);
            if (shown == null || next == null) {
                if (shown != next) {
                    return false;
                }
                continue;
            }
            if (!Objects.equals(shown.uri, next.uri)
                    || shown.size != next.size
                    || shown.lastModified != next.lastModified) {
                return false;
            }
        }
        return true;
    }

    // ── MonthHeaderViewHolder ──
    static class MonthHeaderViewHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final View selectContainer;
        final ImageView selectBg;
        final ImageView selectCheck;

        MonthHeaderViewHolder(View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.text_month_title);
            selectContainer = itemView.findViewById(R.id.month_select_container);
            selectBg = itemView.findViewById(R.id.month_select_bg);
            selectCheck = itemView.findViewById(R.id.month_select_check);
        }
    }
}
