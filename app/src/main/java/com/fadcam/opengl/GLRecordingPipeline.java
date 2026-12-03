package com.fadcam.opengl;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;

import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.RandomAccessFile;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.DiagnosticsStore;
import com.fadcam.VideoCodec;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.FragmentedMp4MuxerWrapper;
import com.fadcam.media.MuxerTee;
import com.fadcam.utils.VideoEncoderCapabilities;

/**
 * GLRecordingPipeline manages the OpenGL pipeline for real-time watermarking
 * and video encoding.
 *
 * This pipeline always uses the fixed videoWidth/videoHeight for recording
 * output,
 * and ignores device rotation. Only the preview may use letterboxing for user
 * experience.
 */
public class GLRecordingPipeline {
    private static final String TAG = "GLRecordingPipeline";
    private static final String VIDEO_MIME_TYPE = "video/avc";
    private static final int VIDEO_IFRAME_INTERVAL = 1; // 1 second between I-frames (Android MediaFormat KEY_I_FRAME_INTERVAL is in seconds, not frames)
    private static final int PREVIEW_RENDER_INTERVAL_MS = 33; // Safer 30fps instead of 60fps
    private static final int RENDER_RETRY_DELAY_MS = 33; // Match with preview render interval

    private final Context context;
    private final WatermarkInfoProvider watermarkInfoProvider;
    private GLWatermarkRenderer glRenderer;
    private MediaCodec videoEncoder;
    // Use FragmentedMp4MuxerWrapper for fMP4 streaming
    private MuxerTee mediaMuxer;
    private Surface encoderInputSurface;
    private Surface cameraInputSurface;
    private boolean isRecording = false;
    private volatile boolean previewOnlyRendering = false;
    private boolean isStopped = false;
    private HandlerThread renderThread;
    private Handler handler;
    /** Dedicated thread for draining encoder output and writing to muxer.
     *  Decoupled from the GL render thread so slow muxer I/O never blocks frame delivery. */
    private HandlerThread drainThread;
    private Handler drainHandler;
    /** Dedicated thread for segment rollover I/O (SAF file ops) — keeps the drain loop unblocked. */
    private HandlerThread rolloverIoThread;
    private Handler rolloverIoHandler;
    private final Object drainLock = new Object();
    private final AtomicBoolean renderRunnableQueued = new AtomicBoolean(false);
    private final int videoWidth;
    private final int videoHeight;
    private int videoBitrate;
    private final int videoFramerate;
    private final String outputFilePath;
    private final FileDescriptor outputFd;
    /** SAF content URI for fd-based outputs — used to re-open a fresh channel on stale-fd finalization. */
    private String outputUri;
    /** Keeps the SAF re-open ParcelFileDescriptor referenced so GC cannot close it mid-finalization. */
    private android.os.ParcelFileDescriptor reopenPfd;
    private Surface previewSurface;
    // Pending preview apply support to debounce rapid preview surface changes
    private Surface pendingPreviewToApply = null;
    private Runnable pendingPreviewApplyRunnable = null;
    private final Object previewApplyLock = new Object();
    private final Object timestampLock = new Object();  // Synchronization lock for timestamp fields
    private final String orientation;
    private volatile int sensorOrientation;

    // Surface dimensions for aspect ratio calculations
    private int mSurfaceWidth;
    private int mSurfaceHeight;

    // Target aspect ratio (width/height) for maintaining consistent dimensions
    private float targetAspectRatio;

    // Callback interface for segment rollover
    public interface SegmentCallback {
        /**
         * Called when a new segment is needed. Should provide a new file path or
         * FileDescriptor.
         * 
         * @param nextSegmentNumber The next segment number (1-based)
         */
        void onSegmentRollover(int nextSegmentNumber);
    }

    /**
     * Gets a synchronized timestamp for audio frames based on the video timeline.
     * This ensures audio and video timestamps are properly aligned.
     * Accounts for pause durations to maintain sync during camera switch.
     */
    private long getSynchronizedAudioTimestamp() {
        // Audio timestamp is calculated based on sample count, which naturally
        // excludes pause periods (no samples recorded during pause)
        // So we don't need to do anything special here
        return -1; // Indicates: use the PTS calculated in audio thread
    }

    private void initializeVideoTimestamp(long cameraTimestampNanos) {
        // Not needed anymore - PTS is calculated from frame counter
        // Keeping this method for compatibility with existing code
    }

    /**
     * Gets a synchronized timestamp for video frames that aligns with audio.
     * Returns -1 during pause to skip frames, preserving the existing timestamp logic.
     * 
     * CRITICAL FIX: Use SYSTEM CLOCK elapsed time (same as audio thread),
     * not camera timestamps. This ensures audio and video use the SAME timing base.
     */
    public long getSynchronizedVideoTimestamp(long cameraTimestampNanos) {
        // If paused, return -1 to signal frame skip in renderToEncoder
        if (isPaused) {
            return -1;  // Skip this frame
        }

        // Video PTS = camera frame time relative to the first frame of the session.
        //
        // This used to be System.nanoTime() sampled at render time, which is not a
        // per-frame clock: a queued/burst render of N cached frames produced N identical
        // presentation times. The muxer wrote stts delta = 0 for them, players showed
        // one frame per burst, and the saved file looked like it was dropping most
        // frames even though all of them were in the mdat.
        //
        // SurfaceTexture#getTimestamp() is the camera's own per-frame timestamp: unique
        // per frame, monotonic, and the real capture instant (so exposure jitter shows
        // up as normal variable frame duration rather than as duplicate timestamps).
        if (cameraTimestampNanos <= 0L) {
            // No camera clock available (e.g. preview-only): fall back to elapsed time.
            if (recordingStartSystemTimeNanos == -1L) {
                synchronized (timestampLock) {
                    if (recordingStartSystemTimeNanos == -1L) {
                        recordingStartSystemTimeNanos = System.nanoTime();
                    }
                }
            }
            long elapsed = System.nanoTime() - recordingStartSystemTimeNanos - totalPauseDurationNanos;
            return Math.max(0L, elapsed / 1000L);
        }

        if (recordingStartCameraTimeNanos == -1L) {
            synchronized (timestampLock) {
                if (recordingStartCameraTimeNanos == -1L) {
                    recordingStartCameraTimeNanos = cameraTimestampNanos;
                    FLog.d(TAG, "[VIDEO_TIMESTAMP] Camera clock reference initialized");
                }
            }
        }

        long elapsedNanos = cameraTimestampNanos - recordingStartCameraTimeNanos;
        long ptsUs = Math.max(0L, elapsedNanos / 1000L);
        long removedUs = totalPauseDurationNanos / 1000L;
        ptsUs = Math.max(0L, ptsUs - removedUs);

        // Some camera HALs freeze SurfaceTexture#getTimestamp() while the pipeline is
        // busy and then jump forward by the whole burst (observed on this device:
        // ~20 frames delivered with one identical timestamp, then a 0.6-0.8s jump).
        // Feeding those through verbatim creates N samples with a 0 tick delta, and a
        // player then renders one frame per burst — the "saved video drops most
        // frames" symptom.
        //
        // While the camera clock is frozen/unwound, continue the timeline at the
        // encoder's frame interval instead of repeating the same time. When the camera
        // clock resumes ahead of the synthetic timeline we simply continue from there,
        // so no extra frames are inserted and the real capture rate is preserved.
        long frameIntervalUs = encoderFramerate > 0
                ? Math.max(1L, 1_000_000L / encoderFramerate)
                : 33_333L;
        if (lastVideoPtsUs >= 0L) {
            if (ptsUs <= lastVideoPtsUs) {
                ptsUs = lastVideoPtsUs + frameIntervalUs;
            } else if (ptsUs - lastVideoPtsUs < Math.max(1L, frameIntervalUs / 4L)) {
                // Duplicate/near-duplicate timestamp inside the same burst.
                ptsUs = lastVideoPtsUs + frameIntervalUs;
            }
        }
        lastVideoPtsUs = ptsUs;
        return ptsUs;
    }

    private long maxFileSizeBytes = Long.MAX_VALUE;
    private int segmentNumber = 1;
    private SegmentCallback segmentCallback;
    private String currentOutputFilePath;
    private FileDescriptor currentOutputFd;
    private boolean muxerStarted = false;
    /** Snapshot taken when the muxer is released, for post-stop session cleanup. */
    private int lastWrittenFileFragmentCount = -1;
    /**
     * When true, the file sink starts suspended. Set by the service for a
     * motion-armed session so no samples reach the file before the first trigger.
     */
    private volatile boolean suspendFileRecordingOnStart = false;
    // --- Dashcam splitting additions ---
    private long segmentBytesWritten = 0L; // Bytes written in current segment (video+audio)
    private static final double ROLLOVER_PREEMPT_THRESHOLD_RATIO = 0.95; // Request keyframe early
    private boolean pendingRollover = false; // Threshold near, waiting for keyframe
    private boolean awaitingKeyframeForRollover = false; // Sync frame requested, waiting to hit size at keyframe
    private boolean rolloverInProgress = false; // Guard against concurrent rollovers
    private volatile boolean rolloverRequestedByDrain = false; // Set inside drain loop post keyframe write

    private int encoderWidth;
    private int encoderHeight;
    /** The frame rate actually accepted by the encoder (may be clamped from the request). */
    private int encoderFramerate;
    /** Last encoder-init report — shown in the "Recording Failed" dialog and the dossier. */
    private volatile String lastEncoderDiagnostics = "";
    private int deviceOrientation = android.view.Surface.ROTATION_0;
    private volatile boolean frontVideoMirrorEnabled;

    // Audio recording/encoding fields
    private android.media.AudioRecord audioRecord;
    private MediaCodec audioEncoder;
    private Thread audioThread;
    private int audioTrackIndex = -1;
    private int videoTrackIndex = -1; // Track index for video in the muxer
    private boolean audioEncoderStarted = false;
    private boolean audioRecordingEnabled = false;
    private boolean audioThreadRunning = false;
    /** Realtime mute: when true, captured mic frames are zeroed so the AAC track
     *  stays continuous (no desync) but silent. Toggled live from the home UI. */
    private volatile boolean audioMuted = false;
    private final Object audioLock = new Object();
    private android.media.AudioManager audioManager;
    private android.media.AudioManager.OnAudioFocusChangeListener audioFocusListener;
    private int originalAudioMode = -1; // Store original mode to restore on stop
    private boolean originalSpeakerphoneOn = false; // Store original speakerphone state to restore on stop
    private int consecutive512Count = 0; // Track consecutive 512-byte AAC frames (silence detection)
    
    // Debug counters for tracking sample writing
    private long audioSamplesWritten = 0;
    private long videoSamplesWritten = 0;
    private long lastAudioPts = 0;
    private long lastVideoPts = 0;
    
    // Cached formats so we can recreate muxer for segment rollover without
    // waiting for INFO_OUTPUT_FORMAT_CHANGED (only fired once per encoder start)
    private MediaFormat cachedVideoFormat;
    private volatile MediaFormat cachedAudioFormat;
    private MediaFormat pendingHevcFormat;
    private ByteBuffer capturedHevcCsd0;
    private ByteBuffer capturedHevcCsd1;
    private MediaFormat pendingAvcFormat;
    private ByteBuffer capturedAvcCsd0;
    private ByteBuffer capturedAvcCsd1;
    // Audio settings (always set from preferences or app defaults)
    private int audioSource;
    private android.media.AudioDeviceInfo preferredAudioDevice;
    private boolean isBtSco;
    private android.media.AudioManager savedAudioManager;
    private int audioSampleRate;
    private int audioBitrate;
    private int audioChannelCount;

    private boolean released = false;

    private final VideoCodec videoCodec;

    // Pre-muxer video frame buffer: stores encoded video frames that arrive before the muxer
    // is started (while waiting for audio track to be registered). Flushed when muxer starts.
    private static final int MAX_PRE_MUXER_BUFFER_FRAMES = 60; // ~2 seconds at 30fps
    private final java.util.List<PendingVideoFrame> preMuxerVideoFrameBuffer = new java.util.ArrayList<>();

    /** Holds a copy of an encoded video frame produced before the muxer was ready. */
    private static final class PendingVideoFrame {
        final ByteBuffer data;
        final MediaCodec.BufferInfo info;

        PendingVideoFrame(ByteBuffer data, MediaCodec.BufferInfo info) {
            this.data = data;
            this.info = info;
        }
    }

    /** Optional dual camera config — when non-null, enables PiP rendering in the GL pipeline. */
    @Nullable
    private DualCameraConfig dualCameraConfig;

    /** Secondary camera input surface, lazily obtained from GLWatermarkRenderer after PiP init. */
    private Surface secondaryCameraInputSurface;

    // Location metadata fields
    private Float locationLatitude = null;
    private Float locationLongitude = null;
    
    // Location update tracking - SEPARATE from watermark update frequency
    private long lastLocationUpdateMs = 0;
    private long locationUpdateIntervalMs = 5000; // Default 5 seconds, will be read from preferences

    // Timestamp synchronization fields
    private long recordingStartTimeNanos = -1;       // System.nanoTime() when recording starts (VIDEO reference)
    private long recordingStartSystemTimeNanos = -1; // System.nanoTime() for audio thread reference (same as video!)
    private volatile boolean isPaused = false;       // Track pause state for audio thread
    
    // Pause/resume tracking fields
    private long pauseStartTimeNanos = -1;           // System.nanoTime() when pause starts
    private volatile long recordingStartCameraTimeNanos = -1L;
    /** Previous video PTS, so a frozen camera clock cannot emit duplicate sample times. */
    private long lastVideoPtsUs = -1L;
    private long ptsDupSuppressed = 0L;

    private long ptsLogCount = 0L;
    private long totalPauseDurationNanos = 0;        // Accumulated pause duration
    private volatile long currentPauseOffsetUs = 0;  // µs to subtract from sample PTS so timeline is contiguous after pause/resume
    private long lastVideoPtsBeforePauseUs = 0;      // Last video PTS before pause
    private long lastAudioPtsBeforePauseUs = 0;      // Last audio PTS before pause
    private boolean isCameraSwitchPause = false;     // Flag to indicate if pause is due to camera switch

    // scheduler-----------
    // Update watermark on a low-frequency handler to avoid per-frame overhead and
    // sustain 60fps
    private final android.os.Handler watermarkUpdateHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable updateWatermarkRunnable;
    // Queue for GL-thread-safe renderer operations (processed in render loop)
    private final java.util.concurrent.ConcurrentLinkedQueue<Runnable> rendererActions = new java.util.concurrent.ConcurrentLinkedQueue<>();
    // scheduler-----------

    public interface PhotoCaptureCallback {
        void onCaptured(@Nullable android.graphics.Bitmap bitmap);
    }

    public void capturePhotoFrame(@Nullable PhotoCaptureCallback callback) {
        if (handler == null || glRenderer == null || (!isRecording && !previewOnlyRendering)) {
            if (callback != null) callback.onCaptured(null);
            return;
        }
        rendererActions.offer(() -> {
            android.graphics.Bitmap bitmap = null;
            try {
                // Capture raw camera frame from GL path (without GL watermark),
                // then let PhotoStorageHelper apply the exact normal FadShot watermark style.
                glRenderer.setSuppressWatermarkForSnapshot(true);
                // Render and discard enough frames to flush any previously-watermarked
                // frames from the encoder pipeline. 6 frames ensures the encoder's
                // input-to-output latency is fully drained.
                for (int i = 0; i < 6; i++) {
                    glRenderer.renderToEncoderAllowStaleFrame();
                    // Preview-only mode runs no drain thread (startDrainLoop() is only
                    // reached from startRecording()/resumeRecording()), so nothing would
                    // ever release the encoder's output buffers. Once that finite pool
                    // fills, eglSwapBuffers() blocks forever on the GL thread and the
                    // preview freezes. Release them here instead.
                    discardEncoderOutput();
                    bitmap = glRenderer.captureEncoderFrameBitmap();
                    if (!isClearlyBlankFrame(bitmap) && i >= 2) {
                        break;
                    }
                    if (bitmap != null) {
                        bitmap.recycle();
                        bitmap = null;
                    }
                }
                if (isClearlyBlankFrame(bitmap)) {
                    if (bitmap != null) {
                        bitmap.recycle();
                    }
                    bitmap = null;
                }
            } catch (Exception e) {
                FLog.w(TAG, "capturePhotoFrame failed", e);
            } finally {
                try {
                    glRenderer.setSuppressWatermarkForSnapshot(false);
                } catch (Exception ignored) {
                }
            }
            if (callback != null) {
                callback.onCaptured(bitmap);
            }
        });
        // Go through the CAS gate like every other render trigger. Posting bare here
        // could queue the runnable twice and leave the gate out of sync with the queue.
        if (renderRunnableQueued.compareAndSet(false, true)) {
            handler.post(renderRunnable);
        }
    }

    /**
     * Releases every immediately-available encoder output buffer without muxing it.
     *
     * <p>Only safe while no drain thread is running, which in practice means
     * preview-only mode and paused rollover work. During a real recording the drain
     * thread owns dequeueOutputBuffer, and calling this would steal its buffers.</p>
     */
    private void discardEncoderOutput() {
        if (videoEncoder == null) {
            return;
        }
        // During a real recording the drain thread owns dequeueOutputBuffer. Stealing
        // its buffers here would drop recorded frames, so only drain when it is idle.
        if (isRecording && drainHandler != null) {
            return;
        }
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int index;
            try {
                index = videoEncoder.dequeueOutputBuffer(info, 0);
            } catch (IllegalStateException e) {
                // Encoder torn down concurrently; nothing left to release.
                return;
            }
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return;
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED
                    || index == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                continue;
            }
            if (index >= 0) {
                try {
                    videoEncoder.releaseOutputBuffer(index, false);
                } catch (IllegalStateException e) {
                    return;
                }
            }
        }
    }

    private boolean isClearlyBlankFrame(@Nullable android.graphics.Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return true;
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= 0 || height <= 0) {
            return true;
        }
        int sampleGrid = 10;
        int stepX = Math.max(1, width / sampleGrid);
        int stepY = Math.max(1, height / sampleGrid);
        int firstPixel = Integer.MIN_VALUE;
        boolean allSame = true;
        int totalSamples = 0;
        for (int y = stepY / 2; y < height; y += stepY) {
            for (int x = stepX / 2; x < width; x += stepX) {
                int pixel = bitmap.getPixel(x, y);
                if (firstPixel == Integer.MIN_VALUE) {
                    firstPixel = pixel;
                } else if (pixel != firstPixel) {
                    allSame = false;
                }
                totalSamples++;
            }
        }
        if (totalSamples == 0 || !allSame) {
            return false;
        }
        int r = (firstPixel >> 16) & 0xff;
        int g = (firstPixel >> 8) & 0xff;
        int b = firstPixel & 0xff;
        int luma = (r * 299 + g * 587 + b * 114) / 1000;
        return luma <= 3;
    }

    /**
     * Ensures periodic watermark updates are running.
     * Called on start/resume because the updater intentionally stops when paused.
     */
    private void ensureWatermarkUpdaterRunning() {
        if (updateWatermarkRunnable == null) {
            updateWatermarkRunnable = new Runnable() {
                @Override
                public void run() {
                    if ((isRecording || previewOnlyRendering) && !released) {
                        try {
                            updateWatermark();
                        } catch (Exception e) {
                            FLog.w(TAG, "Watermark update failed", e);
                        }
                        watermarkUpdateHandler.postDelayed(this, 1000); // 1 second constant
                    }
                }
            };
        }
        watermarkUpdateHandler.removeCallbacks(updateWatermarkRunnable);
        watermarkUpdateHandler.post(updateWatermarkRunnable);
    }

    // Updated constructor for file path (internal storage)
    public GLRecordingPipeline(Context context, WatermarkInfoProvider watermarkInfoProvider, int videoWidth,
            int videoHeight, int videoFramerate, String outputFilePath, long maxFileSizeBytes, int segmentNumber,
            SegmentCallback segmentCallback, Surface previewSurface, String orientation, int sensorOrientation,
            VideoCodec videoCodec, Float latitude, Float longitude) {
        this(context, watermarkInfoProvider, videoWidth, videoHeight, videoFramerate, outputFilePath, maxFileSizeBytes,
                segmentNumber, segmentCallback, orientation, sensorOrientation, videoCodec, latitude, longitude);
        this.previewSurface = previewSurface;
        initAudioSettings();
    }

    // Updated constructor for FileDescriptor (SAF)
    public GLRecordingPipeline(Context context, WatermarkInfoProvider watermarkInfoProvider, int videoWidth,
            int videoHeight, int videoFramerate, FileDescriptor outputFd, long maxFileSizeBytes, int segmentNumber,
            SegmentCallback segmentCallback, Surface previewSurface, String orientation, int sensorOrientation,
            VideoCodec videoCodec, Float latitude, Float longitude) {
        this(context, watermarkInfoProvider, videoWidth, videoHeight, videoFramerate, outputFd, maxFileSizeBytes,
                segmentNumber, segmentCallback, orientation, sensorOrientation, videoCodec, latitude, longitude);
        this.previewSurface = previewSurface;
        initAudioSettings();
    }

    // Updated constructor for file path (internal storage)
    public GLRecordingPipeline(Context context, WatermarkInfoProvider watermarkInfoProvider, int videoWidth,
            int videoHeight, int videoFramerate, String outputFilePath, long maxFileSizeBytes, int segmentNumber,
            SegmentCallback segmentCallback, String orientation, int sensorOrientation, VideoCodec videoCodec,
            Float latitude, Float longitude) {
        this.context = context;
        this.watermarkInfoProvider = watermarkInfoProvider;
        this.videoWidth = videoWidth;
        this.videoHeight = videoHeight;
        this.videoFramerate = videoFramerate;
        this.outputFilePath = outputFilePath;
        this.outputFd = null;
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.segmentNumber = segmentNumber;
        this.segmentCallback = segmentCallback;
        this.currentOutputFilePath = outputFilePath;
        this.currentOutputFd = null;
        this.orientation = orientation;
        this.sensorOrientation = sensorOrientation;
        this.videoCodec = videoCodec;
        this.locationLatitude = latitude;
        this.locationLongitude = longitude;
        this.frontVideoMirrorEnabled = com.fadcam.SharedPreferencesManager
                .getInstance(context)
                .isFrontVideoMirrorEnabled();
        this.videoBitrate = getEffectiveVideoBitrate(context);
        // Initialize surface dimensions with video dimensions as default
        this.mSurfaceWidth = videoWidth;
        this.mSurfaceHeight = videoHeight;
        // Calculate target aspect ratio based on the fixed dimensions
        this.targetAspectRatio = (float) videoWidth / videoHeight;
        initAudioSettings();
    }

    // Updated constructor for FileDescriptor (SAF)
    public GLRecordingPipeline(Context context, WatermarkInfoProvider watermarkInfoProvider, int videoWidth,
            int videoHeight, int videoFramerate, FileDescriptor outputFd, long maxFileSizeBytes, int segmentNumber,
            SegmentCallback segmentCallback, String orientation, int sensorOrientation, VideoCodec videoCodec,
            Float latitude, Float longitude) {
        this.context = context;
        this.watermarkInfoProvider = watermarkInfoProvider;
        this.videoWidth = videoWidth;
        this.videoHeight = videoHeight;
        this.videoFramerate = videoFramerate;
        this.outputFilePath = null;
        this.outputFd = outputFd;
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.segmentNumber = segmentNumber;
        this.segmentCallback = segmentCallback;
        this.currentOutputFilePath = null;
        this.currentOutputFd = outputFd;
        this.orientation = orientation;
        this.sensorOrientation = sensorOrientation;
        this.videoCodec = videoCodec;
        this.locationLatitude = latitude;
        this.locationLongitude = longitude;
        this.frontVideoMirrorEnabled = com.fadcam.SharedPreferencesManager
                .getInstance(context)
                .isFrontVideoMirrorEnabled();
        this.videoBitrate = getEffectiveVideoBitrate(context);
        // Initialize surface dimensions with video dimensions as default
        this.mSurfaceWidth = videoWidth;
        this.mSurfaceHeight = videoHeight;
        // Calculate target aspect ratio based on the fixed dimensions
        this.targetAspectRatio = (float) videoWidth / videoHeight;
        initAudioSettings();
    }

    // ════════════════════════════════════════════════════════════════════
    // DUAL CAMERA CONSTRUCTORS
    // ════════════════════════════════════════════════════════════════════

    private int getEffectiveVideoBitrate(Context context) {
        boolean isStreaming = com.fadcam.FeatureRegistry.streaming().isStreamingEnabled();
        if (isStreaming) {
            android.content.SharedPreferences fadcamPrefs =
                    context.getSharedPreferences("FadCamPrefs", Context.MODE_PRIVATE);
            int streamBitrate = fadcamPrefs.getInt("stream_bitrate", -1);
            if (streamBitrate > 0) {
                FLog.i(TAG, "[STREAM PRESET] GL encoder bitrate enforced: " + (streamBitrate / 1_000_000)
                        + " Mbps");
                return streamBitrate;
            }
            FLog.w(TAG, "[STREAM PRESET] GL encoder missing stream_bitrate, using default HIGH (5 Mbps)");
            return 5_000_000;
        }

        return com.fadcam.SharedPreferencesManager.getInstance(context).getCurrentBitrate();
    }

    /**
     * Dual camera constructor for file path (internal storage).
     * Creates a pipeline with PiP support enabled via the DualCameraConfig.
     */
    public GLRecordingPipeline(Context context, WatermarkInfoProvider watermarkInfoProvider,
            int videoWidth, int videoHeight, int videoFramerate, String outputFilePath,
            long maxFileSizeBytes, int segmentNumber, SegmentCallback segmentCallback,
            Surface previewSurface, String orientation, int sensorOrientation,
            VideoCodec videoCodec, Float latitude, Float longitude,
            @NonNull DualCameraConfig dualCameraConfig) {
        this(context, watermarkInfoProvider, videoWidth, videoHeight, videoFramerate,
                outputFilePath, maxFileSizeBytes, segmentNumber, segmentCallback,
                previewSurface, orientation, sensorOrientation, videoCodec, latitude, longitude);
        this.dualCameraConfig = dualCameraConfig;
    }

    /**
     * Dual camera constructor for FileDescriptor (SAF storage).
     * Creates a pipeline with PiP support enabled via the DualCameraConfig.
     */
    public GLRecordingPipeline(Context context, WatermarkInfoProvider watermarkInfoProvider,
            int videoWidth, int videoHeight, int videoFramerate, FileDescriptor outputFd,
            long maxFileSizeBytes, int segmentNumber, SegmentCallback segmentCallback,
            Surface previewSurface, String orientation, int sensorOrientation,
            VideoCodec videoCodec, Float latitude, Float longitude,
            @NonNull DualCameraConfig dualCameraConfig) {
        this(context, watermarkInfoProvider, videoWidth, videoHeight, videoFramerate,
                outputFd, maxFileSizeBytes, segmentNumber, segmentCallback,
                previewSurface, orientation, sensorOrientation, videoCodec, latitude, longitude);
        this.dualCameraConfig = dualCameraConfig;
    }

    // ════════════════════════════════════════════════════════════════════
    // DUAL CAMERA PUBLIC API
    // ════════════════════════════════════════════════════════════════════

    /**
     * Returns the primary camera input surface (alias for getCameraInputSurface).
     * For consistency with the dual camera API nomenclature.
     */
    @NonNull
    public Surface getPrimaryCameraInputSurface() {
        Surface s = getCameraInputSurface();
        if (s == null) throw new IllegalStateException("Call prepareSurfaces() first");
        return s;
    }

    /**
     * Returns the secondary (PiP) camera input surface.
     * Only available after {@link #prepareSurfaces()} when dual camera mode is enabled.
     *
     * @return Secondary camera Surface, or null if not in dual camera mode.
     */
    @Nullable
    public Surface getSecondaryCameraInputSurface() {
        return secondaryCameraInputSurface;
    }

    /**
     * Swaps primary ↔ PiP camera rendering without changing camera sessions.
     * Thread-safe — can be called from any thread.
     */
    public void swapCameras() {
        if (glRenderer != null) {
            glRenderer.swapCameras();
        }
    }

    public void setFullscreenCameraIsFront(boolean front) {
        if (glRenderer != null) {
            glRenderer.setFullscreenCameraIsFront(front);
        }
    }

    /**
     * Live-updates the PiP configuration (position, size, border, corners).
     * Thread-safe — can be called from any thread.
     *
     * @param newConfig Updated PiP configuration.
     */
    public void updateConfig(@NonNull DualCameraConfig newConfig) {
        this.dualCameraConfig = newConfig;
        if (glRenderer != null) {
            glRenderer.updatePipConfig(newConfig);
        }
    }

    /**
     * The per-attempt encoder report from the last {@link #initializeEncoder()} run. Empty until
     * encoder setup has been attempted; safe to read from the service thread after a failure.
     */
    public String getEncoderDiagnostics() {
        return lastEncoderDiagnostics;
    }

    /**
     * The frame rate the encoder actually accepted (after any capability clamp). The camera
     * session must follow this, otherwise a 4K60 camera feeds a 30 fps encoder.
     */
    public int getEncoderFramerate() {
        return encoderFramerate > 0 ? encoderFramerate : videoFramerate;
    }

    /**
     * Prepares the GL renderer and camera input surface for the camera session.
     * Call this after constructing the pipeline, before creating the camera
     * session.
     * Does NOT start encoding or the render loop.
     */
    public void prepareSurfaces() {
        final long startedMs = SystemClock.elapsedRealtime();
        String stage = "start";
        if (Log.isEnabled()) {
            FLog.i(TAG, "[GL_INIT] ===== prepareSurfaces START ===== codec=" + videoCodec
                    + " requested=" + videoWidth + "x" + videoHeight + " fps=" + videoFramerate
                    + " orientation=" + orientation + " previewSurface="
                    + (previewSurface != null && previewSurface.isValid()));
            DiagnosticsStore.appendRecordingJournal(context, "[GL_INIT] prepareSurfaces start codec="
                    + videoCodec + " requested=" + videoWidth + "x" + videoHeight
                    + " fps=" + videoFramerate + " orientation=" + orientation);
        }
        try {
            stage = "release-previous";

            // Make sure any previous resources are fully released
            if (glRenderer != null) {
                try {
                    glRenderer.release();
                } catch (Exception e) {
                    FLog.e(TAG, "Error releasing previous renderer", e);
                }
                glRenderer = null;
            }

            stage = "setup-encoder";
            if (encoderInputSurface == null) {
                setupEncoder();
                if (encoderInputSurface == null) {
                    FLog.e(TAG, "[GL_INIT] CRITICAL: setupEncoder() failed to create encoderInputSurface");
                    throw new RuntimeException("Failed to create encoder input surface");
                }
            }
            if (Log.isEnabled()) {
                FLog.i(TAG, "[GL_INIT] stage=setup-encoder OK in "
                        + (SystemClock.elapsedRealtime() - startedMs) + "ms encoder="
                        + encoderWidth + "x" + encoderHeight + " fps=" + encoderFramerate);
            }

            stage = "renderer-create";
            if (glRenderer == null) {
                glRenderer = new GLWatermarkRenderer(context, encoderInputSurface, orientation, sensorOrientation,
                        videoWidth, videoHeight, false);
                glRenderer.setUserOrientationSetting(orientation);
                glRenderer.setRecordingPipeline(this); // Set reference for timestamp synchronization
                glRenderer.setFrontVideoMirrorEnabled(frontVideoMirrorEnabled);
                // Propagate encoder dimensions that were computed during initializeEncoder().
                // initializeEncoder() runs BEFORE the renderer is created, so its
                // setEncoderDimensions() call hits null and is silently skipped.
                // We must forward them now so the renderer uses the correct
                // (post-orientation-swap) dimensions for viewport and aspect ratio.
                if (encoderWidth > 0 && encoderHeight > 0) {
                    glRenderer.setEncoderDimensions(encoderWidth, encoderHeight);
                }
                // Create EGL context and camera surface strictly on the GL render thread
                // Ensure render thread exists
                if (renderThread == null || handler == null) {
                    startRenderLoop(); // Only starts thread/handler; does not start frame loop
                }
                final java.util.concurrent.CountDownLatch initLatch = new java.util.concurrent.CountDownLatch(1);
                final Throwable[] initError = new Throwable[1];
                stage = "egl-init";
                handler.post(() -> {
                    try {
                        glRenderer.initializeEGL();
                        // Request camera input surface now that GL is initialized
                        Surface camSurf = glRenderer.getCameraInputSurface();
                        cameraInputSurface = camSurf;

                        // Initialize PiP if dual camera mode is enabled
                        if (dualCameraConfig != null) {
                            glRenderer.initializePiP(dualCameraConfig);
                            secondaryCameraInputSurface = glRenderer.getSecondaryCameraInputSurface();
                            if (secondaryCameraInputSurface == null || !secondaryCameraInputSurface.isValid()) {
                                FLog.e(TAG, "Secondary camera input surface is invalid after PiP init");
                            }
                        }

                        if (previewSurface != null && previewSurface.isValid()) {
                            glRenderer.setPreviewSurface(previewSurface);
                        } else {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                try {
                                    android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
                                    int w = Math.min(metrics.widthPixels, 320);
                                    int h = Math.min(metrics.heightPixels, 240);
                                    android.media.ImageReader ir = android.media.ImageReader.newInstance(
                                            w, h, android.graphics.PixelFormat.RGBA_8888, 1);
                                    Surface dummy = ir.getSurface();
                                    try {
                                        glRenderer.initializePreviewSurfaceOnly(dummy);
                                    } finally {
                                        try {
                                            if (dummy != null)
                                                dummy.release();
                                        } catch (Exception ignore) {
                                        }
                                        try {
                                            ir.close();
                                        } catch (Exception ignore) {
                                        }
                                    }
                                } catch (Exception warmEx) {
                                    FLog.w(TAG, "Preview warm-up failed; continuing without", warmEx);
                                }
                            }
                        }
                    } catch (Throwable t) {
                        FLog.e(TAG, "[GL_INIT] Exception during EGL initialization on GL thread", t);
                        initError[0] = t;
                    } finally {
                        initLatch.countDown();
                    }
                });
                // Wait for GL init to complete so we can return a valid camera surface for
                // Camera2 session
                try {
                    if (!initLatch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        FLog.e(TAG, "[GL_INIT] CRITICAL: Timed out waiting for GL renderer initialization on GL thread");
                        throw new RuntimeException("Timed out initializing GL renderer on GL thread");
                    }
                } catch (InterruptedException ie) {
                    FLog.e(TAG, "[GL_INIT] Interrupted while waiting for EGL init", ie);
                    Thread.currentThread().interrupt();
                }
                if (initError[0] != null) {
                    FLog.e(TAG, "[GL_INIT] CRITICAL: GL initialization failed with exception", initError[0]);
                    throw new RuntimeException("GL initialization failed", initError[0]);
                }
                // Validate camera surface
                if (cameraInputSurface == null || !cameraInputSurface.isValid()) {
                    FLog.e(TAG, "[GL_INIT] CRITICAL: Camera input surface is invalid after GL init (null=" + (cameraInputSurface == null) + ")");
                    throw new RuntimeException("Camera input surface invalid");
                }
                if (Log.isEnabled()) {
                    FLog.i(TAG, "[GL_INIT] stage=egl-init OK in "
                            + (SystemClock.elapsedRealtime() - startedMs) + "ms cameraSurface=valid");
                }
                stage = "frame-listener";
                // Set up the frame listener to trigger rendering when new frames arrive
                glRenderer.setOnFrameAvailableListener(new GLWatermarkRenderer.OnFrameAvailableListener() {
                    long lastFrameNs = -1;
                    int frameLogCount = 0;
                    @Override
                    public void onFrameAvailable() {
                        final long now = System.nanoTime();
                        if (lastFrameNs > 0) {
                            long deltaMs = (now - lastFrameNs) / 1_000_000L;
                            // KEY diag: camera cadence — a ~2s gap here means the
                            // camera session (not the muxer) stopped delivering frames.
                            if (deltaMs > 500) {
                                FLog.w(TAG, "[FRAME-GAP] camera frame gap of " + deltaMs
                                        + "ms (frame#" + (frameLogCount + 1) + ")");
                            }
                        }
                        lastFrameNs = now;
                        frameLogCount++;
                        if (frameLogCount <= 20 || frameLogCount % 300 == 0) {
                            FLog.d(TAG, "[FRAME] camera frame #" + frameLogCount
                                    + " at " + (now / 1_000_000L) + "ms");
                        }
                        if (isRecording || previewOnlyRendering) {
                            if (handler == null) return;
                            if (!renderRunnableQueued.compareAndSet(false, true)) {
                                // Diag: if this fires constantly while render cadence is
                                // ~1/2s, the render gate is stuck (runnable removed from
                                // the GL handler queue before executing).
                                if (frameLogCount <= 20 || frameLogCount % 300 == 0) {
                                    FLog.d(TAG, "[FRAME] render gate busy — skipping post (frame#"
                                            + frameLogCount + ")");
                                }
                                return;
                            }
                            handler.post(renderRunnable);
                        }
                    }
                });

                try {
                    if (watermarkInfoProvider != null) {
                        String initial = watermarkInfoProvider.getWatermarkText();
                        glRenderer.setWatermarkText(initial != null ? initial : "");
                    }
                } catch (Exception e) {
                    FLog.w(TAG, "Failed to apply initial watermark", e);
                }

            }

            if (Log.isEnabled()) {
                FLog.i(TAG, "[GL_INIT] ===== prepareSurfaces OK in "
                        + (SystemClock.elapsedRealtime() - startedMs) + "ms encoder="
                        + encoderWidth + "x" + encoderHeight + " fps=" + encoderFramerate + " =====");
                DiagnosticsStore.appendRecordingJournal(context,
                        "[GL_INIT] prepareSurfaces OK in "
                                + (SystemClock.elapsedRealtime() - startedMs) + "ms encoder="
                                + encoderWidth + "x" + encoderHeight + " fps=" + encoderFramerate);
            }
        } catch (Exception e) {
            long elapsed = SystemClock.elapsedRealtime() - startedMs;
            if (Log.isEnabled()) {
                FLog.e(TAG, "[GL_INIT] prepareSurfaces FAILED stage=" + stage
                        + " after " + elapsed + "ms | " + describeException(e), e);
            }
            DiagnosticsStore.appendRecordingJournal(context,
                    "[GL_INIT] prepareSurfaces FAILED stage=" + stage + " after " + elapsed
                            + "ms | " + describeException(e));
            Log.flushNow();
            // Clean up any resources we may have created
            if (glRenderer != null) {
                try {
                    glRenderer.release();
                } catch (Exception ex) {
                    FLog.e(TAG, "Error releasing renderer during error cleanup", ex);
                }
                glRenderer = null;
            }
            throw new RuntimeException("Failed to prepare recording surfaces", e);
        }
    }

    /**
     * Starts the recording pipeline.
     */
    public void startRecording() {
        try {
            if (!isRecording) {
                try {
                    // pipeline starting
                } catch (Throwable ignore) {
                }
                
                // Reset timestamp tracking at recording start — only on the very
                // first start.  During a camera-switch reconfiguration,
                // startRecording() may be called again while isRecording is
                // temporarily false, but the timestamp base must NOT change
                // or audio/video PTS values will jump by hours.
                recordingStartTimeNanos = -1;
                synchronized (timestampLock) {
                    if (recordingStartSystemTimeNanos == -1) {
                        recordingStartSystemTimeNanos = System.nanoTime();
                    }
                }

                // Make sure we have a valid renderer and surfaces
                if (glRenderer == null || encoderInputSurface == null) {
                    prepareSurfaces();
                }

                if (glRenderer == null) {
                    throw new RuntimeException("Failed to create renderer");
                }

                if (encoderInputSurface == null) {
                    throw new RuntimeException("Failed to create encoder input surface");
                }

                // Initialize audio settings
                initAudioSettings();

                // Mark as recording and set up audio first
                isRecording = true;
                if (suspendFileRecordingOnStart && mediaMuxer != null) {
                    mediaMuxer.setFileRecordingEnabled(false, currentRecordingClockUs());
                    FLog.i(TAG, "[IDLE-STREAM] file sink starts suspended (motion-armed session)");
                }
                setupAudio();
                if (audioRecordingEnabled) {
                    startAudioThread();
                    // Give audio encoder time to initialize and produce output format
                    // This is critical - the audio encoder needs data flowing through it
                    // before INFO_OUTPUT_FORMAT_CHANGED is signaled
                    try {
                        Thread.sleep(150); // Slightly longer initial wait for audio thread to start
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    
                    // Aggressively drain audio encoder to get format early
                    // The encoder needs some input before it produces output format
                    // Try for up to 2 seconds (40 iterations * 50ms)
                    for (int i = 0; i < 40 && audioTrackIndex == -1; i++) {
                        drainAudioEncoder();
                        if (audioTrackIndex != -1) {
                            // audio setup log removed  " + (i + 1) + " drain attempts");
                            break;
                        }
                        try {
                            Thread.sleep(50);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    
                    // If audio track still not added after 2 seconds, log warning
                    // The muxer will start when video format is ready and we'll continue
                    // to try adding audio in the drainAudioEncoder loop
                    if (audioTrackIndex == -1) {
                        FLog.w(TAG, "Audio track not yet ready after initialization - will continue trying in render loop");
                        
                        // Add a delayed safety check: if muxer hasn't started after 5 seconds,
                        // start it without audio to prevent recording from hanging
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                synchronized (GLRecordingPipeline.this) {
                                    if (!muxerStarted && videoTrackIndex != -1 && isRecording) {
                                        FLog.w(TAG, "SAFETY FALLBACK: Starting muxer without audio after 5 second timeout");
                                        try {
                                            if (mediaMuxer != null) {
                                                mediaMuxer.start();
                                                muxerStarted = true;
                                                flushPreMuxerVideoBuffer();
                                            }
                                        } catch (Exception e) {
                                            FLog.e(TAG, "Failed to start muxer via safety fallback", e);
                                        }
                                    }
                                }
                            }
                        }, 5000); // 5 second safety timeout
                    }
                }

                // Start/refresh low-frequency watermark updater (once per second).
                ensureWatermarkUpdaterRunning();

                // Start the render loop (which will trigger video encoder format change)
                startRenderLoop();

                // Start the drain loop on a dedicated thread — decoupled from GL rendering
                // so slow muxer I/O never blocks the camera frame delivery pipeline.
                startDrainLoop();
            }
        } catch (Exception e) {
            FLog.e(TAG, "Failed to start recording pipeline", e);
            stopRecording();
        }
    }

    // Tracks whether video/audio EOS has been received from encoders
    private volatile boolean videoEosReceived = false;
    private volatile boolean audioEosReceived = false;

    /**
     * PRODUCTION-GRADE encoder drain that waits for actual EOS from encoders.
     * This is the ONLY correct way to finalize fMP4 files for VLC/FFmpeg compatibility.
     * 
     * CRITICAL: We drain UNTIL EOS is received, NOT until a timeout expires.
     * Timeout-based draining causes truncated files that only ExoPlayer can play.
     * 
     * IMPORTANT FIX: We must signal video EOS FIRST, drain video fully, THEN stop audio.
     * This ensures audio and video have the same duration.
     */
    private void emergencyDrainEncoders() {
        // drain log removed

        videoEosReceived = false;
        audioEosReceived = !audioRecordingEnabled; // If no audio, mark as done

        // Step 1: Signal EOS to video encoder FIRST
        // Video must signal EOS before we stop audio to ensure synchronized duration
        if (videoEncoder != null) {
            try {
                videoEncoder.signalEndOfInputStream();
                // eos log removed
            } catch (Exception e) {
                FLog.e(TAG, "Error signaling video EOS", e);
                videoEosReceived = true; // Mark as done to prevent infinite loop
            }
        } else {
            videoEosReceived = true;
        }

        // Step 2: Drain video encoder FIRST until EOS
        // This ensures we know exactly when video ends
        long safetyTimeoutMs = 10000; // 10 seconds safety timeout
        long startTime = System.currentTimeMillis();
        
        while (!videoEosReceived && (System.currentTimeMillis() - startTime < safetyTimeoutMs)) {
            try {
                videoEosReceived = drainEncoderUntilEos();
                if (!videoEosReceived) {
                    Thread.sleep(1);
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error draining video encoder", e);
                videoEosReceived = true;
            }
        }
        
        if (videoEosReceived) {
            // eos log removed
        } else {
            FLog.w(TAG, "Video drain timeout - proceeding with audio stop");
        }

        // Step 3: NOW stop audio recording (after video is done)
        // This ensures audio records for at least as long as video
        if (audioRecordingEnabled) {
            try {
                // Stop the audio thread - this will trigger EOS signaling
                audioThreadRunning = false;
                
                // Wait for audio thread to signal EOS and exit
                if (audioThread != null) {
                    try {
                        audioThread.join(3000); // Wait up to 3s for audio thread
                        // audio log removed
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        FLog.w(TAG, "Interrupted waiting for audio thread");
                    }
                }
                
                // Now stop AudioRecord if still running
                if (audioRecord != null
                        && audioRecord.getRecordingState() == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                    // audio log removed
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping audio input", e);
            }
        }

        // Step 4: Drain audio encoder until EOS
        startTime = System.currentTimeMillis();
        while (!audioEosReceived && (System.currentTimeMillis() - startTime < safetyTimeoutMs)) {
            try {
                audioEosReceived = drainAudioEncoderUntilEos();
                if (!audioEosReceived) {
                    Thread.sleep(1);
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error draining audio encoder", e);
                audioEosReceived = true;
            }
        }

        if (audioEosReceived) {
            // audio log removed
        } else {
            FLog.w(TAG, "Audio drain timeout");
        }

        // audio log removed
    }

    /**
     * Drains video encoder until EOS flag is received.
     * @return true if EOS was received, false if more draining needed
     */
    private boolean drainEncoderUntilEos() {
        if (videoEncoder == null || mediaMuxer == null) {
            return true; // Nothing to drain
        }

        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        
        // Process all available buffers
        while (true) {
            int outputBufferIndex = videoEncoder.dequeueOutputBuffer(bufferInfo, 10000); // 10ms timeout
            
            if (outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return false; // No buffer available, need to try again
            } else if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                // Handle format change (should have happened during recording)
                MediaFormat newFormat = videoEncoder.getOutputFormat();
                if (!muxerStarted && videoTrackIndex == -1) {
                    cachedVideoFormat = newFormat;
                    videoTrackIndex = mediaMuxer.addTrack(newFormat);
                    if (!audioRecordingEnabled || audioTrackIndex != -1) {
                        mediaMuxer.start();
                        muxerStarted = true;
                    }
                }
            } else if (outputBufferIndex >= 0) {
                ByteBuffer encodedData = videoEncoder.getOutputBuffer(outputBufferIndex);
                
                if (encodedData != null && bufferInfo.size > 0 && muxerStarted && videoTrackIndex != -1) {
                    // Skip codec config data
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        try {
                            encodedData.position(bufferInfo.offset);
                            encodedData.limit(bufferInfo.offset + bufferInfo.size);
                            // PTS is already contiguous — getSynchronizedVideoTimestamp() subtracts
                            // totalPauseDurationNanos before feeding frames to the encoder, so no
                            // additional correction is needed here.
                            mediaMuxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo);
                            if (mediaMuxer.isFileFeedActive()) {
                                segmentBytesWritten += bufferInfo.size;
                            }
                        } catch (Exception e) {
                            FLog.e(TAG, "Error writing final video frame", e);
                        }
                    }
                }

                videoEncoder.releaseOutputBuffer(outputBufferIndex, false);

                // Check for EOS flag
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    // eos log removed
                    return true;
                }
            } else {
                // Unexpected return value
                FLog.w(TAG, "Unexpected dequeueOutputBuffer result: " + outputBufferIndex);
                return false;
            }
        }
    }

    /**
     * Drains audio encoder until EOS flag is received.
     * @return true if EOS was received, false if more draining needed
     */
    private boolean drainAudioEncoderUntilEos() {
        if (!audioRecordingEnabled || audioEncoder == null || !audioEncoderStarted) {
            return true; // Nothing to drain
        }
        if (mediaMuxer == null) {
            return true;
        }

        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        
        while (true) {
            int outputBufferIndex = audioEncoder.dequeueOutputBuffer(bufferInfo, 10000); // 10ms timeout
            
            if (outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return false; // No buffer available, need to try again
            } else if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat newFormat = audioEncoder.getOutputFormat();
                if (!muxerStarted && audioTrackIndex == -1) {
                    cachedAudioFormat = newFormat;
                    audioTrackIndex = mediaMuxer.addTrack(newFormat);
                    if (videoTrackIndex != -1) {
                        mediaMuxer.start();
                        muxerStarted = true;
                        flushPreMuxerVideoBuffer();
                    }
                }
            } else if (outputBufferIndex >= 0) {
                ByteBuffer encodedData = audioEncoder.getOutputBuffer(outputBufferIndex);
                
                if (encodedData != null && bufferInfo.size > 0 && muxerStarted && audioTrackIndex != -1) {
                    // Skip codec config data
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        try {
                            encodedData.position(bufferInfo.offset);
                            encodedData.limit(bufferInfo.offset + bufferInfo.size);
                            // PTS is already contiguous — the audio thread subtracts
                            // totalPauseDurationNanos when computing ptsUs, so no
                            // additional correction is needed here.
                            mediaMuxer.writeSampleData(audioTrackIndex, encodedData, bufferInfo);
                            
                            audioSamplesWritten++;
                            lastAudioPts = bufferInfo.presentationTimeUs;
                            // Per-sample logging removed — summary logged at EOS below
                        } catch (Exception e) {
                            FLog.e(TAG, "Error writing final audio frame", e);
                        }
                    }
                }

                audioEncoder.releaseOutputBuffer(outputBufferIndex, false);

                // Check for EOS flag
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    FLog.d(TAG, String.format(java.util.Locale.US,
                            "[AUDIO-FINAL] drain complete: %d samples, final pts=%dus (%.2fs)",
                            audioSamplesWritten, lastAudioPts, lastAudioPts / 1_000_000.0));
                    // audio log removed
                    return true;
                }
            } else {
                FLog.w(TAG, "Unexpected audio dequeueOutputBuffer result: " + outputBufferIndex);
                return false;
            }
        }
    }

    /**
     * Emergency finalization of MediaMuxer to ensure file is always playable.
     * Uses multiple fallback strategies if normal stop() fails.
     */
    private void emergencyFinalizeMuxer() {
        // muxer log removed

        boolean muxerStopped = false;

        // Strategy 1: Normal stop (preferred)
        try {
            // muxer log removed
            FLog.d(TAG, String.format("═══ FINAL RECORDING STATS ═══\n" +
                "  Video: %d samples, last pts=%.2fs\n" +
                "  Audio: %d samples, last pts=%.2fs\n" +
                "  Duration diff: %.2fs\n" +
                "═══════════════════════════════",
                videoSamplesWritten, lastVideoPts / 1000000.0,
                audioSamplesWritten, lastAudioPts / 1000000.0,
                Math.abs(lastVideoPts - lastAudioPts) / 1000000.0));
            
            mediaMuxer.stop();
            muxerStopped = true;
            // muxer log removed
        } catch (Exception e) {
            FLog.w(TAG, "Normal muxer stop failed, trying emergency strategies", e);
        }

        // Strategy 2: Force stop with small delay (if normal failed)
        if (!muxerStopped) {
            try {
                Thread.sleep(50); // Small delay to let pending operations complete
                mediaMuxer.stop();
                muxerStopped = true;
            } catch (Exception e) {
                FLog.w(TAG, "Force muxer stop failed, trying final strategy", e);
            }
        }

        // Strategy 3: Release without stop (last resort to prevent app crash)
        if (!muxerStopped) {
            FLog.w(TAG, "All muxer stop strategies failed, releasing without stop (file may have issues)");
        }

        // Always release the muxer (even if stop failed)
        try {
            lastWrittenFileFragmentCount = mediaMuxer.getFileFragmentCount();
            mediaMuxer.release();
            // muxer log removed
        } catch (Exception e) {
            FLog.e(TAG, "Error releasing muxer", e);
        } finally {
            mediaMuxer = null;
            muxerStarted = false;
        }

        // Release the SAF re-open PFD (kept referenced so GC didn't close it mid-finalization).
        try {
            if (reopenPfd != null) reopenPfd.close();
        } catch (Exception ignored) {}
        reopenPfd = null;

        // BULLETPROOF: If file exists but may be corrupted, log for user awareness
        if (!muxerStopped) {
            FLog.w(TAG, "WARNING: Video file may have playback issues due to muxer stop failure");
            // Note: With our progressive MP4 implementation, even failed stops often result
            // in playable files
        }
    }

    /**
     * Builds the encoder format from an explicit, auditable key set.
     *
     * <p>{@code KEY_CAPTURE_RATE} is only included in the first (legacy) rung. It describes
     * the capture (slow-motion) rate, not constant-frame-rate encoding, and strict OEM
     * encoders can reject a format that carries it.
     *
     * <p>{@code KEY_PREPEND_HEADER_TO_SYNC_FRAMES} is optional and API 29+ documents that
     * "a video encoder may not support this feature; the component will fail to configure in
     * that case." It is therefore passed as a rung of the configure ladder, never forced.
     */
    private MediaFormat buildEncoderFormat(String mime, int width, int height, int framerate,
            int bitrate, int bitrateMode, boolean captureRate, boolean prependHeader,
            boolean realtimePriority) {
        MediaFormat format = MediaFormat.createVideoFormat(mime, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, framerate);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, VIDEO_IFRAME_INTERVAL);
        if (captureRate) {
            format.setFloat(MediaFormat.KEY_CAPTURE_RATE, (float) framerate);
        }
        if (bitrateMode >= 0) {
            format.setInteger(MediaFormat.KEY_BITRATE_MODE, bitrateMode);
        }
        if (prependHeader) {
            format.setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1);
        }
        if (realtimePriority && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            format.setInteger(MediaFormat.KEY_PRIORITY, 0); // real-time hint
        }
        return format;
    }

    /**
     * Encoder name for OEM-specific quirks and diagnostics.
     *
     * <p>{@code MediaCodec#getCanonicalName()} only exists from API 29. On older devices the call
     * throws {@link NoSuchMethodError} — an {@link Error}, so a surrounding {@code catch
     * (Exception)} does not stop it and the recording would die. Returns {@code null} when the
     * name is unavailable.
     */
    private static String safeCodecName(MediaCodec codec) {
        if (codec == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            return null;
        }
        try {
            return codec.getCanonicalName();
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Initializes the encoder and input surface once at the beginning.
     *
     * <p>When the debug log is enabled, every step is logged with an {@code [ENC]} prefix and
     * mirrored into the durable recording journal. The configure path is a small ladder because
     * an OEM encoder may reject an optional MediaFormat key. Issue #176 is the canonical
     * example: Android documents that {@code KEY_PREPEND_HEADER_TO_SYNC_FRAMES} makes a
     * non-supporting encoder fail {@code configure()}, and the reported device is a Huawei
     * EMUI 10 handset. We no longer force that key; we try it first, then retry without it, and
     * log exactly which rung died.
     *
     * <p>We also stop blindly trusting the requested size/rate/bitrate: on failure, the final
     * rung clamps to what the encoder actually advertises instead of failing the recording.
     */
    private void initializeEncoder() throws IOException {
        // Use app's orientation setting, not device rotation.
        // Must be shape-classified, not compared to "portrait": an inverted portrait value
        // would fail that comparison and silently produce a landscape file.
        boolean appWantsPortrait =
                !com.fadcam.SharedPreferencesManager.isLandscapeOrientation(orientation);
        boolean isSensorPortrait = videoHeight > videoWidth;
        boolean needsSwap = appWantsPortrait != isSensorPortrait;

        // Store the original dimensions before any swapping
        int originalWidth = videoWidth;
        int originalHeight = videoHeight;

        // Calculate encoder dimensions based on orientation
        encoderWidth = needsSwap ? videoHeight : videoWidth;
        encoderHeight = needsSwap ? videoWidth : videoHeight;

        int requestedFps = videoFramerate > 0 ? videoFramerate : 30;
        int requestedBitrate = videoBitrate > 0
                ? videoBitrate
                : com.fadcam.Utils.estimateBitrate(
                        new android.util.Size(originalWidth, originalHeight), requestedFps);
        if (requestedBitrate <= 0) {
            requestedBitrate = 8_000_000;
        }
        boolean streaming = com.fadcam.FeatureRegistry.streaming().isStreamingEnabled();
        int desiredMode = streaming
                ? MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                : MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR;

        String originalMimeType = videoCodec.getMimeType();
        String currentMimeType = originalMimeType;

        StringBuilder diag = new StringBuilder(2048);
        diag.append("requested mime=").append(originalMimeType)
                .append(" camera=").append(originalWidth).append('x').append(originalHeight)
                .append(" encoder=").append(encoderWidth).append('x').append(encoderHeight)
                .append(" fps=").append(requestedFps)
                .append(" bitrate=").append(requestedBitrate)
                .append(" mode=").append(modeLabel(desiredMode))
                .append(" streaming=").append(streaming)
                .append(" orientation=").append(orientation)
                .append('\n');

        if (Log.isEnabled()) {
            FLog.i(TAG, "[ENC] ===== ENCODER INIT =====");
            FLog.i(TAG, "[ENC] " + diag.toString().trim());
            DiagnosticsStore.appendRecordingJournal(context, "[ENC] init " + diag.toString().trim());
        }

        ConfiguredEncoder configured = null;
        // Requested size first. The final rung of each codec's ladder clamps to what the
        // encoder actually advertises, so a 4K60 request on a 4K30 device becomes 4K30 (or a
        // supported 1080p-class size) instead of failing the recording.
        for (String mime : mimesToTry(originalMimeType)) {
            configured = tryConfigureMime(mime, encoderWidth, encoderHeight, requestedFps,
                    requestedBitrate, desiredMode, diag);
            if (configured != null) {
                currentMimeType = mime;
                break;
            }
        }

        lastEncoderDiagnostics = diag.toString();
        if (configured == null) {
            if (Log.isEnabled()) {
                FLog.e(TAG, "[ENC] CRITICAL: no encoder accepted the format.\n" + lastEncoderDiagnostics);
            }
            DiagnosticsStore.appendRecordingJournal(context, "[ENC] FAILED\n" + lastEncoderDiagnostics);
            Log.flushNow();
            throw new IOException(
                    "Failed to configure any video encoder. Device may not support video recording.\n\n"
                            + lastEncoderDiagnostics);
        }

        videoEncoder = configured.codec;
        encoderInputSurface = configured.surface;
        encoderWidth = configured.width;
        encoderHeight = configured.height;
        encoderFramerate = configured.framerate;
        videoBitrate = configured.bitrate;

        if (!currentMimeType.equals(originalMimeType)) {
            if (Log.isEnabled()) {
                FLog.i(TAG, "[ENC] codec changed " + originalMimeType + " -> " + currentMimeType);
            }
            diag.append("codec-changed=").append(originalMimeType).append("->").append(currentMimeType).append('\n');
            lastEncoderDiagnostics = diag.toString();
        }

        if (Log.isEnabled()) {
            FLog.i(TAG, "[ENC] start codec=" + safeCodecName(videoEncoder)
                    + " mime=" + currentMimeType + " " + encoderWidth + "x" + encoderHeight
                    + " fps=" + encoderFramerate + " bitrate=" + videoBitrate);
            DiagnosticsStore.appendRecordingJournal(context, "[ENC] start codec=" + safeCodecName(videoEncoder)
                    + " mime=" + currentMimeType + " " + encoderWidth + "x" + encoderHeight
                    + " fps=" + encoderFramerate + " bitrate=" + videoBitrate);
        }

        videoEncoder.start();

        if (glRenderer != null) {
            glRenderer.setEncoderDimensions(encoderWidth, encoderHeight);
        }
    }

    /** Selected codec first, then H.264 only when the selection was HEVC (as before). */
    private static String[] mimesToTry(String selected) {
        if (MediaFormat.MIMETYPE_VIDEO_HEVC.equals(selected)) {
            return new String[]{selected, MediaFormat.MIMETYPE_VIDEO_AVC};
        }
        return new String[]{selected};
    }

    /**
     * Tries the encoder {@code createEncoderByType()} would pick first, with the requested
     * values and the exact optional keys the previous code used. Only if that fails do we
     * enumerate the rest and start dropping keys / clamping capabilities. On a healthy device
     * this is the same one-codec, one-configure path as before.
     */
    private ConfiguredEncoder tryConfigureMime(String mime, int width, int height, int requestedFps,
            int requestedBitrate, int desiredMode, StringBuilder diag) {
        if (Log.isEnabled()) {
            FLog.i(TAG, "[ENC] --- " + VideoEncoderCapabilities.mimeLabel(mime)
                    + " " + width + "x" + height + " ---");
        }
        diag.append("  ").append(VideoEncoderCapabilities.mimeLabel(mime))
                .append(' ').append(width).append('x').append(height).append('\n');
        boolean verbose = Log.isEnabled();

        MediaCodec defaultCodec = null;
        String defaultName = null;
        VideoEncoderCapabilities.EncoderInfo defaultInfo = null;
        boolean defaultAttempted = false;
        try {
            defaultCodec = MediaCodec.createEncoderByType(mime);
            MediaCodecInfo codecInfo = defaultCodec.getCodecInfo();
            defaultName = codecInfo == null ? null : codecInfo.getName();
            // Capability inspection costs several OEM JNI calls. Only do it when the user
            // explicitly enabled the debug log; the normal path must stay as cheap as before.
            if (verbose && codecInfo != null) {
                defaultInfo = VideoEncoderCapabilities.inspect(codecInfo, mime, width, height);
                FLog.i(TAG, "[ENC] default codec " + defaultInfo.describe());
                diag.append("    default ").append(defaultInfo.describe()).append('\n');
            }
        } catch (Exception e) {
            if (Log.isEnabled()) {
                FLog.w(TAG, "[ENC] createEncoderByType(" + mime + ") failed: " + describeException(e));
            }
            diag.append("    createEncoderByType failed: ").append(describeException(e)).append('\n');
            releaseEncoder(defaultCodec);
            defaultCodec = null;
        }

        if (defaultName != null) {
            defaultAttempted = true;
            ConfiguredEncoder result = tryLadder(defaultCodec, defaultName, defaultInfo, mime,
                    width, height, requestedFps, requestedBitrate, desiredMode, diag);
            if (result != null) {
                if (Log.isEnabled()) {
                    FLog.i(TAG, "[ENC] selected codec=" + result.name + " mime=" + mime
                            + " " + result.width + "x" + result.height + " fps=" + result.framerate
                            + " bitrate=" + result.bitrate + " rung=" + result.rung);
                }
                diag.append("    SELECTED ").append(result.name).append(" mime=").append(mime)
                        .append(" size=").append(result.width).append('x').append(result.height)
                        .append(" fps=").append(result.framerate)
                        .append(" bitrate=").append(result.bitrate)
                        .append(" rung=").append(result.rung).append('\n');
                return result;
            }
        } else if (defaultCodec != null) {
            // Could not inspect the default codec; release it and let the name list try it.
            releaseEncoder(defaultCodec);
        }

        // The default failed. Enumerate every advertised encoder and try the same ladder.
        List<VideoEncoderCapabilities.EncoderInfo> infos =
                VideoEncoderCapabilities.inspectAll(mime, width, height);
        if (verbose) {
            String report = VideoEncoderCapabilities.buildReport(mime, width, height);
            FLog.i(TAG, "[ENC] capability report:\n" + report);
            diag.append("  capability report:\n").append(report);
        }
        if (infos.isEmpty()) {
            diag.append("    no encoder advertised this MIME\n");
            return null;
        }
        for (VideoEncoderCapabilities.EncoderInfo info : infos) {
            if (info.name == null || (defaultAttempted && info.name.equals(defaultName))) {
                continue;
            }
            if (!info.surfaceSupported && info.error == null) {
                diag.append("    ").append(info.name).append(": no COLOR_FormatSurface; skipping\n");
                continue;
            }
            ConfiguredEncoder result = tryLadder(null, info.name, info, mime, width, height,
                    requestedFps, requestedBitrate, desiredMode, diag);
            if (result != null) {
                if (Log.isEnabled()) {
                    FLog.i(TAG, "[ENC] selected fallback codec=" + result.name + " mime=" + mime
                            + " " + result.width + "x" + result.height + " fps=" + result.framerate
                            + " bitrate=" + result.bitrate + " rung=" + result.rung);
                }
                diag.append("    SELECTED ").append(result.name).append(" mime=").append(mime)
                        .append(" size=").append(result.width).append('x').append(result.height)
                        .append(" fps=").append(result.framerate)
                        .append(" bitrate=").append(result.bitrate)
                        .append(" rung=").append(result.rung).append('\n');
                return result;
            }
        }
        return null;
    }

    /**
     * The compatibility ladder for one encoder. Rungs are ordered from the exact legacy format
     * to the most conservative one, so a healthy encoder only ever runs rung A.
     */
    private ConfiguredEncoder tryLadder(MediaCodec precreated, String name,
            VideoEncoderCapabilities.EncoderInfo info, String mime, int width, int height,
            int requestedFps, int requestedBitrate, int desiredMode, StringBuilder diag) {
        boolean qcomAvc = MediaFormat.MIMETYPE_VIDEO_AVC.equals(mime)
                && name.toLowerCase(Locale.US).contains("qcom");
        boolean prepend = !qcomAvc;

        // A: exact legacy format (requested values + capture-rate + priority + prepend).
        ConfiguredEncoder result = tryConfigure(precreated, name, mime, width, height,
                requestedFps, requestedBitrate, desiredMode, true, prepend, true, 1, diag);
        if (result != null) {
            return result;
        }

        // B: Android documents that a non-supporting encoder fails configure() for the optional
        // prepend key (Huawei/EMUI 10, issue #176). Drop it.
        if (prepend) {
            result = tryConfigure(null, name, mime, width, height, requestedFps, requestedBitrate,
                    desiredMode, true, false, true, 2, diag);
            if (result != null) {
                return result;
            }
        }

        // C: also drop the capture-rate and realtime-priority hints.
        result = tryConfigure(null, name, mime, width, height, requestedFps, requestedBitrate,
                desiredMode, false, false, false, 3, diag);
        if (result != null) {
            return result;
        }

        // D: drop the bitrate mode as well.
        result = tryConfigure(null, name, mime, width, height, requestedFps, requestedBitrate,
                -1, false, false, false, 4, diag);
        if (result != null) {
            return result;
        }

        // E: capability-clamped minimal format. This is the last resort for a genuine
        // resolution/fps/bitrate mismatch (e.g. 4K60 on a 4K30 Kirin 980).
        VideoEncoderCapabilities.EncoderInfo capsInfo = info;
        if (capsInfo == null) {
            capsInfo = inspectByName(name, mime, width, height);
        }
        if (capsInfo == null) {
            return null;
        }
        if (capsInfo.softwareOnly
                && !Boolean.TRUE.equals(capsInfo.sizeSupported)
                && !Boolean.TRUE.equals(capsInfo.sizeSupportedSwapped)) {
            // Never silently downscale to a postage-stamp software encoder. If the hardware
            // path failed, a tiny software fallback is worse than a clear error.
            if (Log.isEnabled()) {
                FLog.w(TAG, "[ENC] " + name + ": software encoder cannot handle "
                        + width + "x" + height + "; not downscaling");
            }
            return null;
        }
        int[] size = VideoEncoderCapabilities.clampSize(capsInfo.codecInfo, mime, width, height);
        int fps = VideoEncoderCapabilities.clampFps(capsInfo.frameRates, requestedFps);
        int bitrate = VideoEncoderCapabilities.clampBitrate(capsInfo.bitrateRange, requestedBitrate);
        int mode = VideoEncoderCapabilities.chooseBitrateMode(capsInfo.codecInfo, mime, desiredMode);
        boolean changed = size[0] != width || size[1] != height || fps != requestedFps
                || bitrate != requestedBitrate;
        if (changed) {
            String note = "capability clamp " + width + "x" + height + "/" + requestedFps
                    + "fps/" + requestedBitrate + "bps -> " + size[0] + "x" + size[1] + "/"
                    + fps + "fps/" + bitrate + "bps mode=" + modeLabel(mode);
            if (Log.isEnabled()) {
                FLog.w(TAG, "[ENC] " + name + ": " + note);
            }
            diag.append("    ").append(name).append(": ").append(note).append('\n');
        }
        return tryConfigure(null, name, mime, size[0], size[1], fps, bitrate, mode,
                false, false, false, 5, diag);
    }

    private ConfiguredEncoder tryConfigure(MediaCodec precreated, String name, String mime,
            int width, int height, int fps, int bitrate, int mode, boolean captureRate,
            boolean prepend, boolean priority, int attemptNo, StringBuilder diag) {
        MediaCodec codec = precreated;
        boolean ownsCodec = precreated != null;
        long started = SystemClock.elapsedRealtime();
        MediaFormat format = buildEncoderFormat(mime, width, height, fps, bitrate, mode,
                captureRate, prepend, priority);
        String label = "rung " + attemptNo + " " + VideoEncoderCapabilities.mimeLabel(mime)
                + " " + name + " " + width + "x" + height
                + " fps=" + fps + " bitrate=" + bitrate + " mode=" + modeLabel(mode)
                + " capture=" + captureRate + " prepend=" + prepend + " priority=" + priority;
        if (Log.isEnabled()) {
            FLog.i(TAG, "[ENC-TRY] " + label + " format=" + format);
        }
        diag.append("    ").append(label).append('\n');
        // Written BEFORE configure(): if the codec kills the process, the journal still names
        // the exact codec/format we were configuring.
        DiagnosticsStore.appendRecordingJournal(context, "[ENC-TRY] START " + label);
        try {
            if (codec == null) {
                codec = MediaCodec.createByCodecName(name);
                ownsCodec = true;
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            Surface surface = codec.createInputSurface();
            long ms = SystemClock.elapsedRealtime() - started;
            if (Log.isEnabled()) {
                FLog.i(TAG, "[ENC-TRY] OK " + label + " in " + ms + "ms");
            }
            diag.append("      OK in ").append(ms).append("ms\n");
            DiagnosticsStore.appendRecordingJournal(context, "[ENC-TRY] OK " + label);
            return new ConfiguredEncoder(codec, surface, name, mime, width, height, fps, bitrate, attemptNo);
        } catch (Exception e) {
            long ms = SystemClock.elapsedRealtime() - started;
            String detail = describeException(e);
            if (Log.isEnabled()) {
                FLog.e(TAG, "[ENC-TRY] FAILED " + label + " in " + ms + "ms | " + detail, e);
            }
            diag.append("      FAILED in ").append(ms).append("ms | ").append(detail).append('\n');
            DiagnosticsStore.appendRecordingJournal(context,
                    "[ENC-TRY] FAILED " + label + " | " + detail);
            if (ownsCodec) {
                releaseEncoder(codec);
            }
            return null;
        }
    }

    /** Inspects an encoder by name without configuring it. Used only on a failed fast path. */
    private VideoEncoderCapabilities.EncoderInfo inspectByName(String name, String mime,
            int width, int height) {
        MediaCodec codec = null;
        try {
            codec = MediaCodec.createByCodecName(name);
            MediaCodecInfo info = codec.getCodecInfo();
            return info == null ? null
                    : VideoEncoderCapabilities.inspect(info, mime, width, height);
        } catch (Exception e) {
            return null;
        } finally {
            releaseEncoder(codec);
        }
    }

    /** Best-effort, human-readable exception detail. Never throws. */
    private static String describeException(Throwable t) {
        if (t == null) {
            return "unknown";
        }
        StringBuilder sb = new StringBuilder(180);
        sb.append(t.getClass().getName());
        if (t.getMessage() != null) {
            sb.append(": ").append(t.getMessage());
        }
        if (t instanceof MediaCodec.CodecException) {
            MediaCodec.CodecException ce = (MediaCodec.CodecException) t;
            sb.append(" [codecError=").append(ce.getErrorCode())
                    .append(" recoverable=").append(ce.isRecoverable())
                    .append(" transient=").append(ce.isTransient());
            String diagnostic = ce.getDiagnosticInfo();
            if (diagnostic != null && !diagnostic.isEmpty()) {
                sb.append(" diagnostic=").append(diagnostic);
            }
            sb.append(']');
        }
        Throwable cause = t.getCause();
        if (cause != null && cause != t) {
            sb.append(" causedBy=").append(cause.getClass().getSimpleName())
                    .append(": ").append(cause.getMessage());
        }
        return sb.toString();
    }

    private static String modeLabel(int mode) {
        if (mode == MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) {
            return "CBR";
        }
        if (mode == MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) {
            return "VBR";
        }
        if (mode == MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) {
            return "CQ";
        }
        return mode < 0 ? "omit" : String.valueOf(mode);
    }

    private static void releaseEncoder(MediaCodec codec) {
        if (codec == null) {
            return;
        }
        try {
            codec.release();
        } catch (Throwable ignored) {
        }
    }

    private static final class ConfiguredEncoder {
        final MediaCodec codec;
        final Surface surface;
        final String name;
        final String mime;
        final int width;
        final int height;
        final int framerate;
        final int bitrate;
        final int rung;

        ConfiguredEncoder(MediaCodec codec, Surface surface, String name, String mime,
                int width, int height, int framerate, int bitrate, int rung) {
            this.codec = codec;
            this.surface = surface;
            this.name = name;
            this.mime = mime;
            this.width = width;
            this.height = height;
            this.framerate = framerate;
            this.bitrate = bitrate;
            this.rung = rung;
        }
    }

    /**
     * Sets up the media muxer for the current output file.
     * Uses FragmentedMp4MuxerWrapper for fMP4 streaming (Media3).
     * This is called for each segment.
     */
    private void setupMuxer() throws IOException {
        // Use FragmentedMp4MuxerWrapper for fMP4 streaming
        // Native Android MediaMuxer does NOT support fragmented MP4 output!
        // We must use Media3's FragmentedMp4Muxer.
        //
        // The muxer is wrapped in a MuxerTee so a dedicated in-memory sink can
        // feed the live HLS view independently of recording-to-disk. With no
        // stream sink the tee is a pure pass-through (unchanged behaviour).
        FragmentedMp4MuxerWrapper newFileMuxer;
        if (currentOutputFd != null) {
            newFileMuxer = new FragmentedMp4MuxerWrapper(currentOutputFd);
        } else {
            newFileMuxer = new FragmentedMp4MuxerWrapper(currentOutputFilePath);
        }
        // Diagnostic: let the wrapper know the output path even for fd-based
        // construction, so finalization failures can report exists()/length().
        try {
            if (currentOutputFilePath != null) {
                newFileMuxer.setOutputPath(currentOutputFilePath);
            }
        } catch (Exception ignored) {}

        // ROOT-CAUSE FIX (issue #332): when the output is an fd (SAF/FUSE), the
        // long-lived fd can go stale after process-death/recovery churn on
        // aggressive OEMs (Xiaomi HyperOS) — finalization then fails with
        // ENOENT and the recording data is lost on close. Provide a re-opener
        // that re-resolves the content URI with a FRESH fd so hybrid
        // finalization can complete against the on-disk data.
        try {
            if (currentOutputFd != null && outputUri != null) {
                final String uri = outputUri;
                newFileMuxer.setFileReopener(new com.fadcam.media.FragmentedMp4MuxerWrapper.FileReopener() {
                    @Override
                    public java.io.FileOutputStream reopen() throws IOException {
                        if (reopenPfd != null) {
                            try { reopenPfd.close(); } catch (Exception ignored) {}
                        }
                        reopenPfd = context.getContentResolver().openFileDescriptor(
                                android.net.Uri.parse(uri), "rw");
                        if (reopenPfd == null) return null;
                        return new java.io.FileOutputStream(reopenPfd.getFileDescriptor());
                    }

                    @Override
                    public java.io.FileInputStream reopenRead() throws IOException {
                        android.os.ParcelFileDescriptor readPfd = context.getContentResolver()
                                .openFileDescriptor(android.net.Uri.parse(uri), "r");
                        if (readPfd == null) return null;
                        return new java.io.FileInputStream(readPfd.getFileDescriptor());
                    }
                });
                FLog.d(TAG, "[STORAGE] SAF re-opener registered for finalization: " + uri);
            }
        } catch (Exception e) {
            FLog.w(TAG, "[STORAGE] Failed to register SAF re-opener", e);
        }

        // Set location metadata if available
        if (locationLatitude != null && locationLongitude != null) {
            newFileMuxer.setLocation(locationLatitude.floatValue(), locationLongitude.floatValue());
        }

        if (mediaMuxer == null) {
            mediaMuxer = new MuxerTee(newFileMuxer);
            // Streaming already on when the session starts: keep the stream sink
            // ready so fragments flow even while the file is idle-paused.
            if (com.fadcam.FeatureRegistry.streaming().isStreamingEnabled()) {
                mediaMuxer.prepareStreamSink();
            }
        } else {
            // Segment rollover: swap only the file sink; the stream sink keeps
            // running so the live view never restarts.
            mediaMuxer.replaceFileMuxer(newFileMuxer);
        }

        // Reset track indices
        audioTrackIndex = -1;
        videoTrackIndex = -1;

        // Only reset timestamps for very first segment; maintain monotonic PTS across segments
        if (segmentNumber == 1) {
            synchronized (timestampLock) {
                recordingStartTimeNanos = -1;
                recordingStartSystemTimeNanos = -1;
            }
            lastWrittenFileFragmentCount = -1;
        }

        // DO NOT start muxer here - wait for encoder formats to be available
        // This prevents the format change issue that causes muxer restarts
    muxerStarted = false;
    // Clear any pre-muxer buffered frames from the previous segment
    preMuxerVideoFrameBuffer.clear();
    // Reset per-segment state
    segmentBytesWritten = 0L;
    pendingRollover = false;
    awaitingKeyframeForRollover = false;
    rolloverRequestedByDrain = false;
    }

    private void setupEncoder() throws IOException {
        // Initialize encoder if not already done
        if (videoEncoder == null || encoderInputSurface == null) {
            initializeEncoder();
        }

        // Set up the muxer
        setupMuxer();

        if (Log.isEnabled()) {
            FLog.i(TAG, "[GL_INIT] setupEncoder done: encoder=" + safeCodecName(videoEncoder)
                    + " inputSurface=" + (encoderInputSurface != null && encoderInputSurface.isValid())
                    + " muxer=" + (mediaMuxer != null)
                    + " size=" + encoderWidth + "x" + encoderHeight);
        }
    }

    private void startRenderLoop() {
        if (renderThread == null) {
            renderThread = new HandlerThread("GLRenderThread");
            renderThread.start();
            handler = new Handler(renderThread.getLooper());
        }
        // Do not kick off render loop immediately; wait for first camera frame
    }

    /**
     * Starts the independent encoder drain loop on a dedicated handler thread.
     * This decouples muxer writes (which can block on SAF I/O for 10-100ms+)
     * from the GL render thread so camera frame delivery never stalls.
     */
    private void startDrainLoop() {
        if (drainThread != null) {
            drainHandler.removeCallbacksAndMessages(null);
            drainThread.quitSafely();
            drainThread = null;
            drainHandler = null;
        }
        drainThread = new HandlerThread("GLDrainThread");
        drainThread.start();
        drainHandler = new Handler(drainThread.getLooper());

        if (rolloverIoThread != null) { rolloverIoThread.quitSafely(); }
        rolloverIoThread = new HandlerThread("GLRolloverIO");
        rolloverIoThread.start();
        rolloverIoHandler = new Handler(rolloverIoThread.getLooper());

        drainHandler.post(new DrainRunnable());
    }

    /**
     * Attaches the in-memory stream sink if the remote server was enabled after
     * this recording session started. Runs on the drain thread, once formats are
     * known, and only while streaming is actually enabled.
     */
    private void maybeAttachStreamSink() {
        if (mediaMuxer == null || mediaMuxer.hasStreamSink()) {
            return;
        }
        if (!com.fadcam.FeatureRegistry.streaming().isStreamingEnabled()) {
            return;
        }
        MediaFormat videoFormat = cachedVideoFormat;
        MediaFormat audioFormat = cachedAudioFormat;
        if (videoFormat == null || (audioRecordingEnabled && audioFormat == null)) {
            return;
        }
        mediaMuxer.ensureStreamSink(videoFormat, audioRecordingEnabled ? audioFormat : null);
    }

    private final class DrainRunnable implements Runnable {
        @Override
        public void run() {
            if (isStopped || !isRecording) return;
            // The remote server can be enabled after this session already started;
            // attach the stream sink as soon as both encoder formats are known.
            maybeAttachStreamSink();
            // Drain audio FIRST — audio encoder has finite input buffers.
            // If the drain thread spends too much time on video (especially
            // at 4K+ max quality), audio output backs up, blocking EOS at
            // stop time and causing A/V timestamp drift (player stutter).
            if (audioRecordingEnabled && audioEncoder != null && muxerStarted) {
                drainAudioEncoderWithBudget(16L, false); // doubled budget for audio priority
            }
            drainEncoder();
            if (shouldSplitSegment()) {
                // Stop writing to old muxer; handle I/O asynchronously so the
                // drain loop keeps consuming encoder output.
                muxerStarted = false;
                rolloverRequestedByDrain = true;
                rolloverIoHandler.post(() -> performAsyncRolloverIO());
            }
            if (isRecording && !isStopped && drainHandler != null) {
                drainHandler.postDelayed(this, 2); // 2ms instead of 10ms
            }
        }
    }

    /**
     * Phase 2 of async rollover: runs on the rollover I/O thread.
     * Calls the SegmentCallback (SAF file creation), then posts Phase 3
     * back to the drain handler to finalise the muxer.
     */
    private void performAsyncRolloverIO() {
        try {
            if (isStopped || !isRecording) {
                rolloverRequestedByDrain = false;
                return;
            }
            segmentNumber++;
            if (segmentCallback == null) {
                FLog.e(TAG, "Segment callback is null, cannot continue rollover");
                rolloverRequestedByDrain = false;
                return;
            }
            segmentCallback.onSegmentRollover(segmentNumber);

            if (currentOutputFilePath == null && currentOutputFd == null) {
                FLog.e(TAG, "Segment callback did not set new output");
                rolloverRequestedByDrain = false;
                return;
            }
            // Post Phase 3 back to the drain handler
            drainHandler.post(this::completeAsyncRollover);
        } catch (Exception e) {
            FLog.e(TAG, "Error during async rollover I/O", e);
            rolloverRequestedByDrain = false;
        }
    }

    /**
     * Phase 3 of async rollover: runs on the drain handler.
     * Stops old muxer, creates new, re-adds cached tracks, starts.
     */
    private void completeAsyncRollover() {
        try {
            if (isStopped || !isRecording) {
                rolloverRequestedByDrain = false;
                return;
            }

            if (mediaMuxer != null) {
                try {
                    // Stop/release only the file sink. The in-memory stream sink
                    // stays alive so a size rollover never restarts the live view.
                    mediaMuxer.stopFileSinkForSwap();
                } catch (Exception e) { FLog.e(TAG, "Error releasing muxer during async rollover", e); }
                muxerStarted = false;
            }

            audioTrackIndex = -1;
            videoTrackIndex = -1;

            // Reset byte counters
            segmentBytesWritten = 0L;

            setupMuxer();

            if (cachedVideoFormat != null) {
                videoTrackIndex = mediaMuxer.addTrack(cachedVideoFormat);
            }
            if (audioRecordingEnabled && cachedAudioFormat != null) {
                audioTrackIndex = mediaMuxer.addTrack(cachedAudioFormat);
            }

            if (!audioRecordingEnabled && videoTrackIndex != -1 && !muxerStarted) {
                mediaMuxer.start();
                muxerStarted = true;
            } else if (videoTrackIndex != -1 && audioTrackIndex != -1 && !muxerStarted) {
                mediaMuxer.start();
                muxerStarted = true;
            }

        } catch (Exception e) {
            FLog.e(TAG, "Error during async rollover muxer setup", e);
        } finally {
            rolloverRequestedByDrain = false;
            rolloverInProgress = false;
        }
    }

    // Render when a new frame is available (signaled by renderer)
    private final Runnable renderRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                if ((!isRecording && !previewOnlyRendering) || released) {
                    return;
                }

                if (previewOnlyRendering && !isRecording) {
                    Runnable action;
                    while ((action = rendererActions.poll()) != null) {
                        try { action.run(); } catch (Throwable t) { FLog.w(TAG, "Renderer action failed", t); }
                    }
                    if (glRenderer != null) glRenderer.renderPreviewOnlyFrame();
                    return;
                }

                // NOTE: Audio drain is done ONLY on the drain thread (DrainRunnable).
                // Running it here on the GL render thread causes contention with
                // the drain thread for the same audioEncoder.dequeueOutputBuffer(),
                // blocking the GL handler and dropping video frames every ~2s.
                // Audio is drained in full on the drain thread — no need here.

                // Drain queued GL operations on the GL thread.
                Runnable action;
                while ((action = rendererActions.poll()) != null) {
                    try { action.run(); } catch (Throwable t) { FLog.w(TAG, "Renderer action failed", t); }
                }

                // Render camera frame to encoder surface (non-blocking —
                // encoder drain + muxer write happen on the separate drainHandler).
                long renderStartNs = System.nanoTime();

                if (glRenderer != null) {
                    boolean dualMode = (dualCameraConfig != null);
                    glRenderer.renderFrame(dualMode);
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error in render loop", e);
            } finally {
                renderRunnableQueued.set(false);
            }
        }
    };

    private void drainEncoder() {
        if (videoEncoder == null) {
            FLog.d(TAG, "Encoder is null, skipping drainEncoder");
            return;
        }
        if (mediaMuxer == null) {
            FLog.d(TAG, "Muxer is null, skipping drainEncoder");
            return;
        }

        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        try {
            while (true) {
                int outputBufferIndex = videoEncoder.dequeueOutputBuffer(bufferInfo, 0); // non-blocking — drain all available
                if (outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    break;
                } else if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat newFormat = videoEncoder.getOutputFormat();
                    
                    // Inject frame rate and bitrate into output format for proper metadata
                    // The encoder's output format often doesn't include these values
                    if (!newFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        newFormat.setInteger(MediaFormat.KEY_FRAME_RATE,
                                encoderFramerate > 0 ? encoderFramerate : videoFramerate);
                    }
                    if (!newFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        newFormat.setInteger(MediaFormat.KEY_BIT_RATE, videoBitrate);
                    }

                    // Cache for future segment rollovers
                    cachedVideoFormat = newFormat;

                    // Log all format keys for diagnostic purposes
                    String mimeType = newFormat.containsKey(MediaFormat.KEY_MIME) 
                        ? newFormat.getString(MediaFormat.KEY_MIME) : "unknown";
                    boolean hasCsd0 = newFormat.containsKey("csd-0");
                    boolean hasCsd1 = newFormat.containsKey("csd-1");
                    FLog.i(TAG, "[CODEC-FORMAT] MIME=" + mimeType + " | csd-0=" + hasCsd0 + " | csd-1=" + hasCsd1);

                    boolean needHevcCsd = MediaFormat.MIMETYPE_VIDEO_HEVC.equals(mimeType) && !hasCsd0;
                    if (needHevcCsd) {
                        FLog.w(TAG, "[HEVC-CSD] HEVC encoder output format missing csd-0 — deferring track registration until codec config buffers arrive");
                        pendingHevcFormat = newFormat;
                        capturedHevcCsd0 = null;
                        capturedHevcCsd1 = null;
                        continue; // Skip normal addTrack; wait for CODEC_CONFIG buffers
                    }
                    // AVC (H.264) requires BOTH csd-0 (SPS) and csd-1 (PPS) for the
                    // avcC box. Some encoders omit them from the output format —
                    // defer registration and capture/extract them (same pattern
                    // as the HEVC fix).
                    boolean needAvcCsd = MediaFormat.MIMETYPE_VIDEO_AVC.equals(mimeType)
                            && (!hasCsd0 || !hasCsd1);
                    if (needAvcCsd) {
                        FLog.w(TAG, "[AVC-CSD] AVC encoder output format missing csd-0/csd-1 — deferring track registration until codec config buffers arrive");
                        pendingAvcFormat = newFormat;
                        capturedAvcCsd0 = null;
                        capturedAvcCsd1 = null;
                        continue; // Skip normal addTrack; wait for CODEC_CONFIG buffers
                    }

                    if (muxerStarted) {
                        FLog.e(TAG, "CRITICAL: Format changed after muxer started - timing issue, continuing");
                    } else {
                        videoTrackIndex = mediaMuxer.addTrack(newFormat);

                        if (!audioRecordingEnabled) {
                            mediaMuxer.start();
                            muxerStarted = true;
                            flushPreMuxerVideoBuffer();
                        } else {
                            if (audioTrackIndex != -1) {
                                mediaMuxer.start();
                                muxerStarted = true;
                                flushPreMuxerVideoBuffer();
                            } else {
                                FLog.d(TAG, "Video track added, waiting for audio track before starting muxer");
                            }
                        }
                    }
                } else if (outputBufferIndex >= 0) {
                    ByteBuffer encodedData = videoEncoder.getOutputBuffer(outputBufferIndex);
                    if (encodedData == null) {
                        FLog.e(TAG, "encoderOutputBuffer " + outputBufferIndex + " was null");
                        videoEncoder.releaseOutputBuffer(outputBufferIndex, false);
                        continue;
                    }

                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        // Capture csd-0/csd-1 from codec config buffers if the format was missing them.
                        // AVC config buffers are parsed as Annex-B NALs and split into SPS/PPS
                        // (robust for encoders that deliver SPS+PPS in one buffer).
                        if (pendingAvcFormat != null && bufferInfo.size > 0) {
                            try {
                                byte[] csdData = new byte[bufferInfo.size];
                                encodedData.position(bufferInfo.offset);
                                encodedData.get(csdData, 0, bufferInfo.size);
                                byte[][] spsPps = splitAvcSpsPps(csdData);
                                if (spsPps != null) {
                                    if (capturedAvcCsd0 == null) {
                                        capturedAvcCsd0 = ByteBuffer.wrap(spsPps[0]);
                                        FLog.i(TAG, "[AVC-CSD] Captured SPS from CODEC_CONFIG buffer (" + spsPps[0].length + " bytes)");
                                    }
                                    if (spsPps[1] != null && capturedAvcCsd1 == null) {
                                        capturedAvcCsd1 = ByteBuffer.wrap(spsPps[1]);
                                        FLog.i(TAG, "[AVC-CSD] Captured PPS from CODEC_CONFIG buffer (" + spsPps[1].length + " bytes)");
                                    }
                                } else if (capturedAvcCsd0 == null) {
                                    // splitAvcSpsPps found no type-7/8 Annex-B NALs — wrap the raw config buffer as-is.
                                    // MediaCodec CODEC_CONFIG buffers are Annex-B, so this should keep start codes.
                                    capturedAvcCsd0 = ByteBuffer.wrap(csdData);
                                    FLog.w(TAG, "[AVC-CSD] No SPS/PPS NALs found in CODEC_CONFIG buffer — wrapping raw buffer as csd-0 (" + bufferInfo.size + " bytes)");
                                } else if (capturedAvcCsd1 == null) {
                                    capturedAvcCsd1 = ByteBuffer.wrap(csdData);
                                    FLog.w(TAG, "[AVC-CSD] No SPS/PPS NALs found in CODEC_CONFIG buffer — wrapping raw buffer as csd-1 (" + bufferInfo.size + " bytes)");
                                }
                                if (capturedAvcCsd0 != null && capturedAvcCsd1 != null) {
                                    ByteBuffer csd0Final = capturedAvcCsd0.duplicate();
                                    csd0Final.position(0);
                                    pendingAvcFormat.setByteBuffer("csd-0", csd0Final);
                                    ByteBuffer csd1Final = capturedAvcCsd1.duplicate();
                                    csd1Final.position(0);
                                    pendingAvcFormat.setByteBuffer("csd-1", csd1Final);
                                    videoTrackIndex = mediaMuxer.addTrack(pendingAvcFormat);
                                    FLog.i(TAG, "[AVC-CSD] Registered AVC video track with csd captured from codec config buffers"
                                            + " | csd-0: " + describeCsd(csd0Final) + " | csd-1: " + describeCsd(csd1Final));
                                    pendingAvcFormat = null;
                                    capturedAvcCsd0 = null;
                                    capturedAvcCsd1 = null;
                                    if (!audioRecordingEnabled) {
                                        mediaMuxer.start();
                                        muxerStarted = true;
                                        flushPreMuxerVideoBuffer();
                                    } else if (audioTrackIndex != -1) {
                                        mediaMuxer.start();
                                        muxerStarted = true;
                                        flushPreMuxerVideoBuffer();
                                    }
                                }
                            } catch (Exception e) {
                                FLog.e(TAG, "[AVC-CSD] Failed to capture csd from CODEC_CONFIG", e);
                            }
                        }
                        // Capture HEVC csd-0/csd-1 from codec config buffers if format was missing them
                        if (pendingHevcFormat != null && bufferInfo.size > 0) {
                            try {
                                byte[] csdData = new byte[bufferInfo.size];
                                encodedData.position(bufferInfo.offset);
                                encodedData.get(csdData, 0, bufferInfo.size);
                                if (capturedHevcCsd0 == null) {
                                    capturedHevcCsd0 = ByteBuffer.wrap(csdData);
                                    FLog.i(TAG, "[HEVC-CSD] Captured csd-0 from CODEC_CONFIG buffer (" + bufferInfo.size + " bytes)");
                                } else if (capturedHevcCsd1 == null) {
                                    capturedHevcCsd1 = ByteBuffer.wrap(csdData);
                                    FLog.i(TAG, "[HEVC-CSD] Captured csd-1 from CODEC_CONFIG buffer (" + bufferInfo.size + " bytes)");
                                }
                                // Inject csd into the pending format and register track
                                ByteBuffer csd0Final = capturedHevcCsd0 != null ? capturedHevcCsd0.duplicate() : null;
                                if (csd0Final != null) {
                                    csd0Final.position(0);
                                    pendingHevcFormat.setByteBuffer("csd-0", csd0Final);
                                }
                                if (capturedHevcCsd1 != null) {
                                    ByteBuffer csd1Final = capturedHevcCsd1.duplicate();
                                    csd1Final.position(0);
                                    pendingHevcFormat.setByteBuffer("csd-1", csd1Final);
                                }
                                // Register the track now that csd-0 is available
                                videoTrackIndex = mediaMuxer.addTrack(pendingHevcFormat);
                                FLog.i(TAG, "[HEVC-CSD] Registered HEVC video track with csd-0 captured from codec config buffers");
                                pendingHevcFormat = null;
                                capturedHevcCsd0 = null;
                                capturedHevcCsd1 = null;
                                // Start muxer if ready
                                if (!audioRecordingEnabled) {
                                    mediaMuxer.start();
                                    muxerStarted = true;
                                    flushPreMuxerVideoBuffer();
                                } else if (audioTrackIndex != -1) {
                                    mediaMuxer.start();
                                    muxerStarted = true;
                                    flushPreMuxerVideoBuffer();
                                }
                            } catch (Exception e) {
                                FLog.e(TAG, "[HEVC-CSD] Failed to capture csd-0 from CODEC_CONFIG", e);
                            }
                        }
                        // Codec config data - we don't write this to the muxer (or already captured above)
                        bufferInfo.size = 0;
                    }

                    // Check for valid data before writing to muxer
                    boolean isKeyframe = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;

                    // Preemptive keyframe request when near threshold (only once)
                    if (!pendingRollover && maxFileSizeBytes > 0 && segmentBytesWritten >= (long) (maxFileSizeBytes * ROLLOVER_PREEMPT_THRESHOLD_RATIO)) {
                        try {
                            if (android.os.Build.VERSION.SDK_INT >= 19) {
                                android.os.Bundle params = new android.os.Bundle();
                                params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                                videoEncoder.setParameters(params);
                                FLog.d(TAG, "Requested sync frame pre-rollover at ~95% threshold");
                            }
                        } catch (Exception ex) {
                            FLog.w(TAG, "Failed requesting sync frame", ex);
                        }
                        pendingRollover = true;
                        awaitingKeyframeForRollover = true;
                    }

                    if (bufferInfo.size > 0 && muxerStarted) {
                        if (videoSamplesWritten % 60 == 0) {
                            FLog.d(TAG, "[DRAIN] video sample#" + videoSamplesWritten
                                    + " pts=" + (bufferInfo.presentationTimeUs / 1000L)
                                    + "ms size=" + bufferInfo.size);
                        }
                        // Ensure we have valid data in the buffer
                        if (encodedData.remaining() < bufferInfo.size) {
                            FLog.w(TAG, "Buffer size mismatch: remaining=" + encodedData.remaining() +
                                    ", bufferInfo.size=" + bufferInfo.size +
                                    " - adjusting size to prevent error");
                            bufferInfo.size = encodedData.remaining();
                        }

                        // Only write if we have valid data and muxer is still valid
                        if (bufferInfo.size > 0 && mediaMuxer != null && muxerStarted && videoTrackIndex != -1) {
                            try {
                                encodedData.position(bufferInfo.offset);
                                encodedData.limit(bufferInfo.offset + bufferInfo.size);
                                // PTS is already contiguous — getSynchronizedVideoTimestamp() subtracts
                                // totalPauseDurationNanos before feeding frames to the encoder, so no
                                // additional correction is needed here.
                                mediaMuxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo);
                                
                                videoSamplesWritten++;
                                if (videoSamplesWritten <= 5) {
                                    // Full framing trace (AVC + HEVC): flags + head bytes of the
                                    // raw encoder sample as fed to the muxer, classified as
                                    // Annex-B (start code) or AVCC (length prefix). Mixed
                                    // framing across samples would be visible here.
                                    String framing = classifySampleFraming(encodedData,
                                            bufferInfo.offset, bufferInfo.size);
                                    String traceTag = MediaFormat.MIMETYPE_VIDEO_HEVC.equals(
                                            videoCodec.getMimeType()) ? "[HEVC-TRACE]" : "[AVC-TRACE]";
                                    FLog.i(TAG, traceTag + " sample#" + videoSamplesWritten
                                            + " flags=0x" + Integer.toHexString(bufferInfo.flags)
                                            + " size=" + bufferInfo.size
                                            + " framing=" + framing
                                            + " head=" + hexHead(encodedData,
                                            bufferInfo.offset, bufferInfo.size, 32));
                                    if (videoSamplesWritten == 1) {
                                        FLog.i(TAG, "[" + (traceTag.contains("HEVC") ? "HEVC" : "AVC") + "-CSD] First video sample written OK — muxer header built, samples flowing");
                                    }
                                }
                                lastVideoPts = bufferInfo.presentationTimeUs;
                                
                                if (mediaMuxer.isFileFeedActive()) {
                                    segmentBytesWritten += bufferInfo.size;
                                }
                                if (!rolloverRequestedByDrain && awaitingKeyframeForRollover && isKeyframe && maxFileSizeBytes > 0 && segmentBytesWritten >= maxFileSizeBytes) {
                                    FLog.i(TAG, "Keyframe boundary reached with size >= limit (" + segmentBytesWritten + "); scheduling rollover");
                                    awaitingKeyframeForRollover = false;
                                    pendingRollover = false;
                                    rolloverRequestedByDrain = true; // Will execute after draining
                                }
                            } catch (Exception e) {
                                FLog.e(TAG, "Error writing video frame to muxer", e);
                                try {
                                    FLog.e(TAG, "Error writing video frame to muxer", e);
                                } catch (Throwable ignore) {
                                }
                                // BULLETPROOF: Continue processing but mark potential corruption
                                if (e.getMessage() != null && e.getMessage().contains("muxer")) {
                                    FLog.w(TAG, "Muxer error detected - file may need emergency finalization");
                                    try {
                                        FLog.w(TAG,
                                                "Muxer error detected - will attempt emergency finalize if needed");
                                    } catch (Throwable ignore) {
                                    }
                                }
                            }
                        }
                    } else if (bufferInfo.size > 0 && !muxerStarted) {
                        // Buffer the frame instead of dropping — will be flushed when muxer starts.
                        // Only buffer non-codec-config frames; discard codec config (not writeable to muxer after start).
                        if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                                && preMuxerVideoFrameBuffer.size() < MAX_PRE_MUXER_BUFFER_FRAMES) {
                            try {
                                // Emergency: if still waiting for AVC csd, extract SPS/PPS from the keyframe
                                if (pendingAvcFormat != null && isKeyframe) {
                                    byte[][] spsPps = extractAvcCsdFromBitstream(encodedData, bufferInfo.offset, bufferInfo.size);
                                    if (spsPps != null) {
                                        FLog.i(TAG, "[AVC-CSD] Extracted SPS/PPS from keyframe bitstream (" + spsPps[0].length + "+" + spsPps[1].length + " bytes) — CODEC_CONFIG buffer never arrived");
                                        // Full SPS/PPS dump: catches start-code-like patterns
                                        // inside the SPS payload that could trip the NAL scanner,
                                        // and validates the SPS header (profile/level).
                                        FLog.i(TAG, "[AVC-CSD] SPS full=" + fullHex(spsPps[0])
                                                + " | profile=" + avcProfileFromSps(spsPps[0])
                                                + " | level=" + avcLevelFromSps(spsPps[0]));
                                        FLog.i(TAG, "[AVC-CSD] PPS full=" + fullHex(spsPps[1]));
                                        pendingAvcFormat.setByteBuffer("csd-0", ByteBuffer.wrap(spsPps[0]));
                                        pendingAvcFormat.setByteBuffer("csd-1", ByteBuffer.wrap(spsPps[1]));
                                        videoTrackIndex = mediaMuxer.addTrack(pendingAvcFormat);
                                        FLog.i(TAG, "[AVC-CSD] Registered AVC video track with csd extracted from keyframe"
                                                + " | csd-0: " + describeCsd(ByteBuffer.wrap(spsPps[0]))
                                                + " | csd-1: " + describeCsd(ByteBuffer.wrap(spsPps[1])));
                                        pendingAvcFormat = null;
                                        capturedAvcCsd0 = null;
                                        capturedAvcCsd1 = null;
                                        if (!audioRecordingEnabled) {
                                            mediaMuxer.start();
                                            muxerStarted = true;
                                            flushPreMuxerVideoBuffer();
                                        } else if (audioTrackIndex != -1) {
                                            mediaMuxer.start();
                                            muxerStarted = true;
                                            flushPreMuxerVideoBuffer();
                                        }
                                    } else {
                                        FLog.e(TAG, "[AVC-CSD] CRITICAL: Cannot extract SPS/PPS from keyframe — recording will fail");
                                    }
                                }
                                // Emergency: if still waiting for HEVC csd-0, extract from keyframe bitstream
                                if (pendingHevcFormat != null && isKeyframe) {
                                    ByteBuffer csdFromKeyframe = extractHevcCsdFromBitstream(encodedData, bufferInfo.offset, bufferInfo.size);
                                    if (csdFromKeyframe != null) {
                                        FLog.i(TAG, "[HEVC-CSD] Extracted csd-0 from keyframe bitstream (" + csdFromKeyframe.remaining() + " bytes) — CODEC_CONFIG buffer never arrived");
                                        pendingHevcFormat.setByteBuffer("csd-0", csdFromKeyframe);
                                        videoTrackIndex = mediaMuxer.addTrack(pendingHevcFormat);
                                        FLog.i(TAG, "[HEVC-CSD] Registered HEVC video track with csd-0 extracted from keyframe");
                                        pendingHevcFormat = null;
                                        capturedHevcCsd0 = null;
                                        capturedHevcCsd1 = null;
                                        if (!audioRecordingEnabled) {
                                            mediaMuxer.start();
                                            muxerStarted = true;
                                            flushPreMuxerVideoBuffer();
                                        } else if (audioTrackIndex != -1) {
                                            mediaMuxer.start();
                                            muxerStarted = true;
                                            flushPreMuxerVideoBuffer();
                                        }
                                    } else {
                                        FLog.e(TAG, "[HEVC-CSD] CRITICAL: Cannot extract csd-0 from keyframe — recording will fail");
                                    }
                                }
                                if (pendingHevcFormat == null && pendingAvcFormat == null) {
                                    if (muxerStarted && videoTrackIndex != -1) {
                                        encodedData.position(bufferInfo.offset);
                                        encodedData.limit(bufferInfo.offset + bufferInfo.size);
                                        mediaMuxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo);
                                        videoSamplesWritten++;
                                        lastVideoPts = bufferInfo.presentationTimeUs;
                                        if (mediaMuxer.isFileFeedActive()) {
                                            segmentBytesWritten += bufferInfo.size;
                                        }
                                        FLog.d(TAG, "[HEVC-CSD] Wrote extraction-source keyframe directly (pts=" + bufferInfo.presentationTimeUs + ")");
                                    } else {
                                        ByteBuffer copy = ByteBuffer.allocateDirect(bufferInfo.size);
                                        encodedData.position(bufferInfo.offset);
                                        encodedData.limit(bufferInfo.offset + bufferInfo.size);
                                        copy.put(encodedData);
                                        copy.flip();
                                        MediaCodec.BufferInfo infoCopy = new MediaCodec.BufferInfo();
                                        infoCopy.set(0, bufferInfo.size, bufferInfo.presentationTimeUs, bufferInfo.flags);
                                        preMuxerVideoFrameBuffer.add(new PendingVideoFrame(copy, infoCopy));
                                        FLog.d(TAG, "Buffered pre-muxer video frame (total=" + preMuxerVideoFrameBuffer.size() + ", pts=" + bufferInfo.presentationTimeUs + ")");
                                    }
                                } else {
                                    FLog.w(TAG, "Still waiting for codec csd (HEVC/AVC), frame not keyframe — dropping");
                                }
                            } catch (Exception e) {
                                FLog.w(TAG, "Failed to buffer pre-muxer frame, will be lost", e);
                            }
                        }
                    }

                    videoEncoder.releaseOutputBuffer(outputBufferIndex, false);
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        FLog.d(TAG, "End of stream reached in video encoder");
                        break;
                    }
                }
            }

            // NOTE: Audio draining is now done at the START of render loop (renderRunnable)
            // This ensures audio samples are queued BEFORE video creates fragments

            // Perform rollover after draining to ensure clean boundary
            if (rolloverRequestedByDrain && !rolloverInProgress) {
                rolloverRequestedByDrain = false;
                try {
                    rolloverSegment();
                } catch (Exception ex) {
                    FLog.e(TAG, "Deferred rollover failed", ex);
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error draining encoder", e);
        }
    }

    /**
     * Writes all video frames buffered before the muxer was started (pre-muxer buffer)
     * to the muxer. Must be called immediately after {@code mediaMuxer.start()} while
     * still holding the pipeline lock, so frames are written in presentation order with
     * no gap at the start of the recording.
     */
    private void flushPreMuxerVideoBuffer() {
        if (preMuxerVideoFrameBuffer.isEmpty()) return;
        FLog.d(TAG, "Flushing " + preMuxerVideoFrameBuffer.size() + " pre-muxer buffered video frames");
        for (PendingVideoFrame frame : preMuxerVideoFrameBuffer) {
            try {
                mediaMuxer.writeSampleData(videoTrackIndex, frame.data, frame.info);
                videoSamplesWritten++;
                lastVideoPts = frame.info.presentationTimeUs;
            } catch (Exception e) {
                FLog.w(TAG, "Error writing buffered pre-muxer video frame", e);
            }
        }
        preMuxerVideoFrameBuffer.clear();
    }

    private boolean shouldSplitSegment() {
        if (maxFileSizeBytes <= 0) return false; // disabled
        // Avoid repeated triggers during pending states
        if (pendingRollover || awaitingKeyframeForRollover || rolloverInProgress || rolloverRequestedByDrain) return false;

        if (segmentBytesWritten >= maxFileSizeBytes) {
            // Force sync-frame rollover if we somehow exceeded without preemption
            FLog.i(TAG, "Segment bytes exceeded limit before keyframe; requesting sync frame now");
            try {
                if (android.os.Build.VERSION.SDK_INT >= 19) {
                    android.os.Bundle params = new android.os.Bundle();
                    params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                    videoEncoder.setParameters(params);
                }
            } catch (Exception e) {
                FLog.w(TAG, "Failed to request sync frame in force path", e);
            }
            pendingRollover = true;
            awaitingKeyframeForRollover = true;
            return false;
        }
        return false; // Actual rollover scheduled inside drainEncoder after keyframe
    }

    private void rolloverSegment() {
        try {
            FLog.i(TAG, "Auto-splitting: segment size limit reached, rolling over to next segment");
            FLog.d(TAG, "Current segment number: " + segmentNumber + ", rolling over to " + (segmentNumber + 1));
            if (rolloverInProgress) {
                FLog.w(TAG, "Rollover already in progress; skipping");
                return;
            }
            rolloverInProgress = true;

            segmentNumber++;
            FLog.d(TAG, "Increment segment number to: " + segmentNumber);

            // Stop and release the current muxer BEFORE invoking the segment callback.
            //
            // SAMSUNG SAF FIX: On Samsung Galaxy devices, the SAF ExternalStorageProvider
            // invalidates a newly-opened ParcelFileDescriptor ("w") when any other fd for
            // the same storage volume is concurrently open. The old segment's PFD cannot be
            // closed until the old muxer has fully flushed its final fragment (muxer.close()
            // is synchronous — all handleProcessedSegment() writes complete before it returns).
            //
            // By fully stopping and releasing the old muxer HERE, the callback can safely
            // close the old PFD and then open the new PFD with no concurrent-open conflict,
            // guaranteeing the new fd is valid for the very first write.
            if (mediaMuxer != null) {
                try {
                    if (muxerStarted) {
                        FLog.d(TAG, "Stopping current muxer before segment callback");
                    }
                    // Stop/release only the file sink. The live-stream sink keeps
                    // running across the rollover.
                    mediaMuxer.stopFileSinkForSwap();
                } catch (Exception e) {
                    FLog.e(TAG, "Error releasing muxer during rollover", e);
                }
                muxerStarted = false;
            }

            // Reset track indices
            audioTrackIndex = -1;

            // Now invoke the callback. The old muxer is fully stopped, so the callback
            // may safely close the old PFD and open a fresh one without any concurrent-open
            // conflict on Samsung (or any other SAF provider).
            if (segmentCallback != null) {
                FLog.d(TAG, "Calling segment callback for next segment");
                segmentCallback.onSegmentRollover(segmentNumber);
            } else {
                FLog.e(TAG, "Segment callback is null, cannot continue rollover");
                throw new IllegalStateException("Segment callback is null");
            }

            // Check if callback set the new output
            if (currentOutputFilePath == null && currentOutputFd == null) {
                FLog.e(TAG, "Segment callback did not set new output path or descriptor");
                throw new IllegalStateException("No output path or descriptor set after callback");
            }

            try {
                // Create new muxer for the next segment
                setupMuxer();

                // Re-add cached tracks because encoder will NOT emit format changed again
                if (cachedVideoFormat != null) {
                    try {
                        videoTrackIndex = mediaMuxer.addTrack(cachedVideoFormat);
                        FLog.d(TAG, "Added cached video track to new muxer. index=" + videoTrackIndex);
                    } catch (Exception e) {
                        FLog.e(TAG, "Failed adding cached video track to new muxer", e);
                        throw e;
                    }
                } else {
                    FLog.w(TAG, "Video format not cached; new segment will wait for format change (unlikely)");
                }

                if (audioRecordingEnabled) {
                    if (cachedAudioFormat != null) {
                        try {
                            audioTrackIndex = mediaMuxer.addTrack(cachedAudioFormat);
                            FLog.d(TAG, "Added cached audio track to new muxer. index=" + audioTrackIndex);
                        } catch (Exception e) {
                            FLog.e(TAG, "Failed adding cached audio track to new muxer", e);
                            // Continue without audio for this segment
                        }
                    } else {
                        FLog.w(TAG, "Audio format not cached; audio may be missing in new segment");
                    }
                }

                // Start muxer if conditions met (mirror initial logic)
                if (!audioRecordingEnabled) {
                    if (videoTrackIndex != -1 && !muxerStarted) {
                        mediaMuxer.start();
                        muxerStarted = true;
                        FLog.d(TAG, "Started new muxer (video-only) for segment " + segmentNumber);
                    }
                } else {
                    if (videoTrackIndex != -1 && audioTrackIndex != -1 && !muxerStarted) {
                        mediaMuxer.start();
                        muxerStarted = true;
                        FLog.d(TAG, "Started new muxer (audio+video) for segment " + segmentNumber);
                    } else {
                        FLog.d(TAG, "Deferred starting new muxer: videoTrackIndex=" + videoTrackIndex +
                                ", audioTrackIndex=" + audioTrackIndex + ", muxerStarted=" + muxerStarted);
                    }
                }

                // Ask the GL loop for a frame ASYNCHRONOUSLY (never block the drain
                // thread on the render): a synchronous renderFrame() here deadlocks
                // when the encoder input surface is full — the GL loop is stuck in
                // eglSwapBuffers waiting for the encoder, and the encoder waits for
                // the drain, which is this thread. This was the root cause of empty
                // split segments (parts 2+ = 68KB) at 2GB/4GB splits.
                if (glRenderer != null) {
                    glRenderer.requestRenderAsync();
                    FLog.d(TAG, "Requested async frame render for the new segment");
                }

                FLog.i(TAG, "Started new segment: " + segmentNumber +
                        (currentOutputFilePath != null ? " at path: " + currentOutputFilePath
                                : " with file descriptor"));
                rolloverInProgress = false;
            } catch (Exception e) {
                FLog.e(TAG, "Error setting up muxer for new segment", e);
                throw e; // Re-throw to be caught by outer try-catch
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error during segment rollover", e);
            stopRecording();
            rolloverInProgress = false;
        }
    }

    /**
     * Diagnostic: "len=NN hex=00 00 00 01 67.." for a csd buffer.
     * First 4 bytes MUST be the Annex-B start code 00 00 00 01 (or 00 00 01) for media3.
     */
    private String describeCsd(ByteBuffer csd) {
        try {
            ByteBuffer b = csd.duplicate();
            b.position(0);
            int len = b.remaining();
            StringBuilder hex = new StringBuilder();
            int shown = Math.min(8, len);
            for (int i = 0; i < shown; i++) {
                hex.append(String.format("%02X ", b.get(i)));
            }
            return "len=" + len + " head=" + hex.toString().trim();
        } catch (Exception e) {
            return "len=? unreadable";
        }
    }

    /** Full hex dump of a small byte array (SPS/PPS are tiny — diagnostics). */
    private String fullHex(byte[] data) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : data) {
                hex.append(String.format("%02X ", b));
            }
            return hex.toString().trim();
        } catch (Exception e) {
            return "unreadable";
        }
    }

    /**
     * AVC profile_idc from an SPS byte array (Annex-B: [start code][NAL header][profile...]).
     * Returns -1 when the layout is unexpected — the SPS would then be invalid for avcC.
     */
    private int avcProfileFromSps(byte[] sps) {
        try {
            int nalStart = (sps.length > 4 && sps[0] == 0 && sps[1] == 0 && sps[2] == 0 && sps[3] == 1)
                    ? 4 : (sps.length > 3 && sps[0] == 0 && sps[1] == 0 && sps[2] == 1) ? 3 : 0;
            // NAL header (1) + profile_idc (1) + constraints (1) + level_idc (1)
            if (nalStart + 4 <= sps.length) {
                return sps[nalStart + 1] & 0xFF;
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private int avcLevelFromSps(byte[] sps) {
        try {
            int nalStart = (sps.length > 4 && sps[0] == 0 && sps[1] == 0 && sps[2] == 0 && sps[3] == 1)
                    ? 4 : (sps.length > 3 && sps[0] == 0 && sps[1] == 0 && sps[2] == 1) ? 3 : 0;
            if (nalStart + 4 <= sps.length) {
                return sps[nalStart + 3] & 0xFF;
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    /** Hex of the first {@code maxBytes} bytes of a sample (diagnostics). */
    private String hexHead(ByteBuffer data, int offset, int size, int maxBytes) {
        try {
            StringBuilder hex = new StringBuilder();
            int shown = Math.min(maxBytes, Math.max(0, size));
            for (int i = 0; i < shown; i++) {
                hex.append(String.format("%02X ", data.get(offset + i)));
            }
            return hex.toString().trim();
        } catch (Exception e) {
            return "unreadable";
        }
    }

    /**
     * Classifies a sample's NAL framing (diagnostics): "ANNEX_B" when it starts
     * with a start code (00 00 01 / 00 00 00 01), "LENGTH_PREFIXED" when it starts
     * with a plausible 4-byte NAL length, else "UNKNOWN". Mixed framing across
     * samples from one encoder is a red flag for the Annex-B→AVCC converter.
     */
    private String classifySampleFraming(ByteBuffer data, int offset, int size) {
        try {
            if (size < 3) return "UNKNOWN(short)";
            int b0 = data.get(offset) & 0xFF;
            int b1 = data.get(offset + 1) & 0xFF;
            int b2 = data.get(offset + 2) & 0xFF;
            boolean startCode3 = b0 == 0 && b1 == 0 && b2 == 1;
            boolean startCode4 = size >= 4 && b0 == 0 && b1 == 0 && b2 == 0
                    && (data.get(offset + 3) & 0xFF) == 1;
            if (startCode3 || startCode4) return "ANNEX_B";
            if (size >= 5 && b0 == 0 && b1 == 0 && b2 == 0) {
                int len = data.get(offset + 3) & 0xFF;
                int nalHeader = data.get(offset + 4) & 0xFF;
                if (len > 0 && len < 250 && (nalHeader & 0x80) != 0) return "LENGTH_PREFIXED";
            }
            return "UNKNOWN";
        } catch (Exception e) {
            return "UNKNOWN(err)";
        }
    }


    private ByteBuffer extractHevcCsdFromBitstream(ByteBuffer data, int offset, int size) {
        try {
            java.util.List<byte[]> nalUnits = new java.util.ArrayList<>();
            int pos = offset;
            int end = offset + size;
            while (pos < end - 3) {
                int startCodeLen;
                if (data.get(pos) == 0 && data.get(pos + 1) == 0 && data.get(pos + 2) == 0 && data.get(pos + 3) == 1) {
                    startCodeLen = 4;
                } else if (data.get(pos) == 0 && data.get(pos + 1) == 0 && data.get(pos + 2) == 1) {
                    startCodeLen = 3;
                } else {
                    pos++;
                    continue;
                }
                int nalStart = pos + startCodeLen;
                int nalEnd = nalStart;
                while (nalEnd < end - 2) {
                    if (data.get(nalEnd) == 0 && data.get(nalEnd + 1) == 0) {
                        if (nalEnd + 2 < end && data.get(nalEnd + 2) == 1) break;
                        if (nalEnd + 3 < end && data.get(nalEnd + 2) == 0 && data.get(nalEnd + 3) == 1) break;
                    }
                    nalEnd++;
                }
                if (nalEnd >= end - 2) nalEnd = end;
                if (nalStart < nalEnd) {
                    byte nalType = (byte) ((data.get(nalStart) >> 1) & 0x3F);
                    if (nalType == 32 || nalType == 33 || nalType == 34) {
                        byte[] nalu = new byte[nalEnd - pos];
                        for (int i = 0; i < nalu.length; i++) {
                            nalu[i] = data.get(pos + i);
                        }
                        nalUnits.add(nalu);
                    }
                }
                pos = nalEnd;
            }
            if (nalUnits.isEmpty()) return null;
            int totalLen = 0;
            for (byte[] nalu : nalUnits) totalLen += nalu.length;
            FLog.i(TAG, "[HEVC-CSD] Extracted " + nalUnits.size() + " NAL units from keyframe (" + totalLen + " bytes total)");
            ByteBuffer result = ByteBuffer.allocate(totalLen);
            for (byte[] nalu : nalUnits) result.put(nalu);
            result.flip();
            return result;
        } catch (Exception e) {
            FLog.w(TAG, "[HEVC-CSD] Failed to extract csd from bitstream", e);
            return null;
        }
    }

    /**
     * Extracts SPS (NAL type 7) and PPS (NAL type 8) from an AVC keyframe's
     * Annex-B bitstream for the avcC box. Returns {sps, pps} or null.
     */
    private byte[][] extractAvcCsdFromBitstream(ByteBuffer data, int offset, int size) {
        try {
            byte[] sps = null;
            byte[] pps = null;
            int pos = offset;
            int end = offset + size;
            while (pos < end - 3 && (sps == null || pps == null)) {
                int startCodeLen;
                if (data.get(pos) == 0 && data.get(pos + 1) == 0 && data.get(pos + 2) == 0 && data.get(pos + 3) == 1) {
                    startCodeLen = 4;
                } else if (data.get(pos) == 0 && data.get(pos + 1) == 0 && data.get(pos + 2) == 1) {
                    startCodeLen = 3;
                } else {
                    pos++;
                    continue;
                }
                int nalStart = pos + startCodeLen;
                int nalEnd = nalStart;
                while (nalEnd < end - 2) {
                    if (data.get(nalEnd) == 0 && data.get(nalEnd + 1) == 0) {
                        if (nalEnd + 2 < end && data.get(nalEnd + 2) == 1) break;
                        if (nalEnd + 3 < end && data.get(nalEnd + 2) == 0 && data.get(nalEnd + 3) == 1) break;
                    }
                    nalEnd++;
                }
                if (nalEnd >= end - 2) nalEnd = end;
                if (nalStart < nalEnd) {
                    // AVC NAL header byte: forbidden_zero_bit(1) | nal_ref_idc(2) | nal_unit_type(5)
                    byte nalType = (byte) (data.get(nalStart) & 0x1F);
                    // CRITICAL: Preserve the Annex-B start code (copy from `pos`, not `nalStart`).
                    // Media3's avcC box parser (AnnexBUtils.findNalUnits) requires csd-0/csd-1 to be
                    // Annex-B formatted (start code + NAL). Stripping the start code made Samsung
                    // AVC recordings fail with "Invalid Nal units" while HEVC worked (HEVC path
                    // already copied from `pos`).
                    byte[] nalu = new byte[nalEnd - pos];
                    for (int i = 0; i < nalu.length; i++) nalu[i] = data.get(pos + i);
                    if (nalType == 7 && sps == null) {
                        sps = nalu;
                    } else if (nalType == 8 && pps == null) {
                        pps = nalu;
                    }
                }
                pos = nalEnd;
            }
            if (sps == null || pps == null) return null;
            return new byte[][]{sps, pps};
        } catch (Exception e) {
            FLog.w(TAG, "[AVC-CSD] Failed to extract SPS/PPS from bitstream", e);
            return null;
        }
    }

    /** Splits an AVC CODEC_CONFIG buffer (Annex-B or raw) into {SPS, PPS}. */
    private byte[][] splitAvcSpsPps(byte[] data) {
        try {
            byte[] sps = null;
            byte[] pps = null;
            int pos = 0;
            int end = data.length;
            while (pos < end - 3 && (sps == null || pps == null)) {
                int startCodeLen;
                if (pos + 3 < end && data[pos] == 0 && data[pos + 1] == 0 && data[pos + 2] == 0 && data[pos + 3] == 1) {
                    startCodeLen = 4;
                } else if (pos + 2 < end && data[pos] == 0 && data[pos + 1] == 0 && data[pos + 2] == 1) {
                    startCodeLen = 3;
                } else {
                    pos++;
                    continue;
                }
                int nalStart = pos + startCodeLen;
                int nalEnd = nalStart;
                while (nalEnd < end - 2) {
                    if (data[nalEnd] == 0 && data[nalEnd + 1] == 0) {
                        if (nalEnd + 2 < end && data[nalEnd + 2] == 1) break;
                        if (nalEnd + 3 < end && data[nalEnd + 2] == 0 && data[nalEnd + 3] == 1) break;
                    }
                    nalEnd++;
                }
                if (nalEnd >= end - 2) nalEnd = end;
                if (nalStart < nalEnd) {
                    byte nalType = (byte) (data[nalStart] & 0x1F);
                    // CRITICAL: Preserve the Annex-B start code (copy from `pos`, not `nalStart`).
                    // Media3's avcC box parser requires csd-0/csd-1 in Annex-B format.
                    byte[] nalu = new byte[nalEnd - pos];
                    System.arraycopy(data, pos, nalu, 0, nalu.length);
                    if (nalType == 7 && sps == null) sps = nalu;
                    else if (nalType == 8 && pps == null) pps = nalu;
                }
                pos = nalEnd;
            }
            if (sps == null && pps == null) return null; // no Annex-B NALs found
            return new byte[][]{sps, pps};
        } catch (Exception e) {
            FLog.w(TAG, "[AVC-CSD] Failed to split config buffer", e);
            return null;
        }
    }

    /**
     * Stops recording and releases all resources with bulletproof error handling.
     * Ensures recorded files are always playable even when errors occur.
     * 
     * CRITICAL FIX: Proper stop order for VLC/FFmpeg compatibility:
     * 1. Stop render thread (no more video frames)
     * 2. Signal and drain encoders until EOS (NOT timeout-based!)
     * 3. THEN finalize muxer
     * 4. THEN release all resources
     */
    @SuppressWarnings("deprecation") // legacy BT SCO / speakerphone APIs for older devices
    public void stopRecording() {
        // stop log removed
        try {
            // stop log removed
        } catch (Throwable ignore) {
        }
        if (isStopped || released) {
            // stop log removed
            return;
        }
        pendingHevcFormat = null;
        capturedHevcCsd0 = null;
        capturedHevcCsd1 = null;
        boolean wasPreviewOnly = previewOnlyRendering && !isRecording;
        isStopped = true;
        released = true;
        isRecording = false;
        previewOnlyRendering = false;

        if (glRenderer != null) {
            FLog.i(TAG, "[RENDER-STATS] " + glRenderer.getRenderStats());
        }

        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
            // Removing a posted-but-not-run renderRunnable leaves the CAS gate
            // stuck true forever; frames then never post again. Reset it.
            renderRunnableQueued.set(false);
        }

        // Proactively release preview EGL on the GL thread to ensure native disconnect
        if (handler != null && glRenderer != null) {
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            try {
                handler.post(() -> {
                    try {
                        glRenderer.releasePreviewEGL();
                    } catch (Throwable t) {
                        FLog.w(TAG, "releasePreviewEGL on GL thread failed", t);
                    } finally {
                        latch.countDown();
                    }
                });
                // Wait briefly; don't block shutdown too long
                latch.await(200, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        // Stop watermark updates
        try {
            watermarkUpdateHandler.removeCallbacksAndMessages(null);
            updateWatermarkRunnable = null;
        } catch (Exception e) {
            FLog.w(TAG, "Error stopping watermark updater", e);
            try {
                FLog.w(TAG, "Error stopping watermark updater: " + e.getMessage());
            } catch (Throwable ignore) {
            }
        }

        if (wasPreviewOnly) {
            quickReleaseForPreviewOnly();
            FLog.d(TAG, "GLRecordingPipeline preview-only stopped and released.");
            // Reset flags so a new preview-only/recording session can start cleanly.
            isStopped = false;
            released = false;
            isRecording = false;
            recordingStartTimeNanos = -1;
            recordingStartSystemTimeNanos = -1;
            return;
        }

        // CRITICAL: Stop drain thread BEFORE emergency drain.
        // Two threads must never call dequeueOutputBuffer on the same MediaCodec.
        // Drain thread cleanup is done here, then emergency drain runs on the caller thread.
        if (drainThread != null) {
            if (drainHandler != null) drainHandler.removeCallbacksAndMessages(null);
            drainThread.quitSafely();
            try {
                drainThread.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            drainThread = null;
            drainHandler = null;
        }
        if (rolloverIoThread != null) {
            rolloverIoThread.quitSafely();
            rolloverIoThread = null;
            rolloverIoHandler = null;
        }

        // CRITICAL FIX: Drain encoders FIRST while GL thread is still alive
        // The video encoder's input surface uses the GL thread's SurfaceTexture
        // If we stop the render thread first, the SurfaceTexture handler dies
        // and we get "Handler sending message to a dead thread" errors
        // This is the production-grade EOS-based drain that waits for actual EOS flags
        emergencyDrainEncoders();

        // NOW stop render thread after encoders are fully drained
        // No more video frames will be encoded after this
        if (renderThread != null) {
            try {
                renderThread.quitSafely();
                renderThread.join(300); // Wait for render thread to exit
            } catch (InterruptedException e) {
                FLog.w(TAG, "Interrupted while waiting for render thread to exit", e);
                Thread.currentThread().interrupt();
            }
            renderThread = null;
        }

        // Drain thread already stopped above — clean up rollover I/O thread here.
        if (rolloverIoThread != null) {
            rolloverIoThread.quitSafely();
            rolloverIoThread = null;
            rolloverIoHandler = null;
        }

        // Now stop and release the video encoder
        if (videoEncoder != null) {
            try {
                // video log removed
                videoEncoder.stop();
                videoEncoder.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping video encoder", e);
                // BULLETPROOF: Force release even if stop() fails
                try {
                    videoEncoder.release();
                } catch (Exception releaseEx) {
                    FLog.e(TAG, "Error force-releasing video encoder", releaseEx);
                }
            } finally {
                videoEncoder = null;
            }
        }

        // BULLETPROOF: Stop and release the media muxer with emergency finalization
        if (mediaMuxer != null && muxerStarted) {
            // File-state snapshot BEFORE finalization — tells us if the output
            // survived process churn (Xiaomi HyperOS stale-fd diagnosis, #332).
            try {
                StringBuilder st = new StringBuilder("[STORAGE] stopRecording output state:");
                if (currentOutputFilePath != null) {
                    java.io.File f = new java.io.File(currentOutputFilePath);
                    st.append(" path=").append(currentOutputFilePath)
                      .append(" exists=").append(f.exists())
                      .append(" length=").append(f.exists() ? f.length() : -1);
                } else {
                    st.append(" path=null (fd mode) uri=").append(outputUri);
                }
                String msg = st.toString();
                FLog.i(TAG, msg);
            } catch (Exception ignored) {}
            emergencyFinalizeMuxer();
        }

        // Release encoder input surface
        if (encoderInputSurface != null) {
            try {
                encoderInputSurface.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing encoder input surface", e);
            } finally {
                encoderInputSurface = null;
            }
        }

        // Release GL renderer last to ensure proper cleanup of OpenGL resources
        if (glRenderer != null) {
            try {
                // gl log removed
                glRenderer.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing renderer", e);
            } finally {
                glRenderer = null;
            }
        }

        // Clear references to other surfaces
        handler = null;
        previewSurface = null;
        cameraInputSurface = null;

        // Clean up audio encoder (already drained in emergencyDrainEncoders)
        if (audioEncoder != null) {
            try {
                audioEncoder.stop();
                audioEncoder.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping audio encoder", e);
            } finally {
                audioEncoder = null;
            }
        }
        
        // Clean up audio record (stopped in emergencyDrainEncoders, but need to release)
        if (audioRecord != null) {
            try {
                // Make sure it's stopped first
                if (audioRecord.getRecordingState() == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
                audioRecord.release();
            } catch (Exception ignored) {
            }
            audioRecord = null;
        }

        // Release audio focus to allow other apps to use audio
        if (audioManager != null) {
            try {
                // Restore original audio mode and speakerphone state
                if (originalAudioMode != -1) {
                    setAudioModeCompat(audioManager, originalAudioMode);
                    FLog.i(TAG, "AudioManager mode restored to: " + originalAudioMode);
                }
                setSpeakerphoneOnCompat(audioManager, originalSpeakerphoneOn);
                // Stop BT SCO if it was started
                if (isBtSco) {
                    try {
                        audioManager.stopBluetoothSco();
                        audioManager.setBluetoothScoOn(false);
                        FLog.i(TAG, "BT SCO stopped and released");
                    } catch (Exception e) {
                        FLog.w(TAG, "Error stopping BT SCO", e);
                    }
                }
                FLog.i(TAG, "Speakerphone restored to: " + originalSpeakerphoneOn);
                
                // Release audio focus
                if (audioFocusListener != null) {
                    audioManager.abandonAudioFocus(audioFocusListener);
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing audio resources", e);
            }
            audioManager = null;
            audioFocusListener = null;
            originalAudioMode = -1;
            originalSpeakerphoneOn = false;
        }
        
        // Join audio thread if still running (should have exited after EOS)
        if (audioThread != null) {
            try {
                audioThread.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            audioThread = null;
        }
        
        audioTrackIndex = -1;
        audioEncoderStarted = false;
        // Reset EOS tracking flags for next recording
        videoEosReceived = false;
        audioEosReceived = false;

        // stop log removed
        // Reset flags so a new recording can be started cleanly
        isStopped = false;
        released = false;
        isRecording = false;
        // Clear retry/time bases
        recordingStartTimeNanos = -1;
        recordingStartSystemTimeNanos = -1;
    }

    private void quickReleaseForPreviewOnly() {
        if (renderThread != null) {
            try {
                renderThread.quitSafely();
                renderThread.join(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            renderThread = null;
        }

        if (videoEncoder != null) {
            try {
                videoEncoder.stop();
            } catch (Exception ignore) {
            }
            try {
                videoEncoder.release();
            } catch (Exception ignore) {
            }
            videoEncoder = null;
        }

        if (audioEncoder != null) {
            try {
                audioEncoder.stop();
            } catch (Exception ignore) {
            }
            try {
                audioEncoder.release();
            } catch (Exception ignore) {
            }
            audioEncoder = null;
        }

        if (audioRecord != null) {
            try {
                if (audioRecord.getRecordingState() == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
                audioRecord.release();
            } catch (Exception ignore) {
            }
            audioRecord = null;
        }

        if (encoderInputSurface != null) {
            try {
                encoderInputSurface.release();
            } catch (Exception ignore) {
            }
            encoderInputSurface = null;
        }

        if (glRenderer != null) {
            try {
                glRenderer.release();
            } catch (Exception ignore) {
            }
            glRenderer = null;
        }

        handler = null;
        previewSurface = null;
        cameraInputSurface = null;
        mediaMuxer = null;
        muxerStarted = false;
        audioTrackIndex = -1;
        videoTrackIndex = -1;
        audioEncoderStarted = false;
    }

    /**
     * Updates the watermark text in real time.
     */
    public void updateWatermark() {
        if (glRenderer == null || watermarkInfoProvider == null)
            return;
        final String text = watermarkInfoProvider.getWatermarkText();
        // Ensure the GL texture update runs on the render thread with EGL context
        // current
        if (handler != null) {
            handler.post(() -> {
                try {
                    glRenderer.updateWatermarkTextOnGlThread(text != null ? text : "");
                } catch (Exception e) {
                    FLog.w(TAG, "updateWatermark: GL thread update failed", e);
                }
            });
        }
    }

    /**
     * Returns the Surface to be used as the camera output target.
     */
    public Surface getCameraInputSurface() {
        return cameraInputSurface;
    }

    /** True while the pipeline is encoding frames (live view or file recording). */
    public boolean isRecording() {
        return isRecording && !isStopped;
    }

    /**
     * Current position on the recording timeline in microseconds. This is the
     * same clock the encoder samples use for PTS, excluding real encoder pauses
     * but including live-idle periods.
     */
    private long currentRecordingClockUs() {
        if (recordingStartSystemTimeNanos == -1L) {
            return 0L;
        }
        long elapsedNanos = System.nanoTime() - recordingStartSystemTimeNanos - totalPauseDurationNanos;
        return Math.max(0L, elapsedNanos / 1000L);
    }

    /**
     * Requests that the file sink starts suspended once the pipeline starts.
     * Used for a motion-armed session so the idle arm period never writes any
     * samples (the live stream still runs).
     */
    public void suspendFileRecordingOnStart() {
        suspendFileRecordingOnStart = true;
    }

    /**
     * Suspends writes to the recording file only. The camera, encoder and audio
     * keep running, so the live-stream sink stays continuous. On resume the file
     * timeline is compressed by the idle duration, keeping one contiguous file
     * per session with no blank lead-in.
     */
    public boolean suspendFileRecording() {
        if (mediaMuxer == null) {
            FLog.w(TAG, "suspendFileRecording: muxer not ready");
            return false;
        }
        mediaMuxer.setFileRecordingEnabled(false, currentRecordingClockUs());
        return true;
    }

    /**
     * Resumes writes to the recording file after {@link #suspendFileRecording()}.
     * A keyframe is requested so the first written frame is self-contained.
     */
    public void resumeFileRecording() {
        if (mediaMuxer == null) {
            FLog.w(TAG, "resumeFileRecording: muxer not ready");
            return;
        }
        mediaMuxer.setFileRecordingEnabled(true, currentRecordingClockUs());
        requestVideoSyncFrame("file-resume");
    }

    /** True while the encoder is running but the recording file is paused. */
    public boolean isFileRecordingSuspended() {
        return mediaMuxer != null && !mediaMuxer.isFileRecordingEnabled();
    }

    /**
     * Seconds of already-encoded video to keep before a motion trigger, so the
     * clip starts just before the person appears.
     */
    public void setPreRollSeconds(int seconds) {
        if (mediaMuxer != null) {
            mediaMuxer.setPreRollSeconds(seconds);
        }
    }

    /** Media fragments written to the current file (0 means no usable media). */
    public int getWrittenFileFragmentCount() {
        return mediaMuxer != null ? mediaMuxer.getFileFragmentCount() : lastWrittenFileFragmentCount;
    }

    /** Forces the next encoded video frame to be an IDR keyframe. */
    private void requestVideoSyncFrame(String reason) {
        if (videoEncoder == null) {
            return;
        }
        try {
            android.os.Bundle params = new android.os.Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            videoEncoder.setParameters(params);
            FLog.i(TAG, "[SYNC-FRAME] IDR requested (" + reason + ")");
        } catch (Exception e) {
            FLog.w(TAG, "[SYNC-FRAME] request failed (" + reason + ")", e);
        }
    }

    /**
     * Pauses the recording pipeline with proper timestamp tracking.
     * During pause, we record the last known PTS values to maintain
     * timeline continuity when resuming (especially important for camera switch).
     */
    public void pauseRecording() {
        if (!isRecording || isStopped) {
            FLog.w(TAG, "Cannot pause recording - recording is not active");
            return;
        }

        FLog.i(TAG, "========== PAUSE RECORDING ===========");

        synchronized (timestampLock) {
            // Record pause start time for duration tracking
            pauseStartTimeNanos = System.nanoTime();
            isPaused = true;
            
            // Save last known PTS values before pause
            lastVideoPtsBeforePauseUs = lastVideoPts;
            lastAudioPtsBeforePauseUs = lastAudioPts;
            
            FLog.i(TAG, "[PAUSE] Pause started at " + (pauseStartTimeNanos / 1_000_000L) + "ms");
            FLog.i(TAG, "[PAUSE] Last video PTS: " + lastVideoPtsBeforePauseUs + "us (" + (lastVideoPtsBeforePauseUs / 1000.0) + "ms)");
            FLog.i(TAG, "[PAUSE] Last audio PTS: " + lastAudioPtsBeforePauseUs + "us (" + (lastAudioPtsBeforePauseUs / 1000.0) + "ms)");
            FLog.i(TAG, "[PAUSE] Total pause duration so far: " + (totalPauseDurationNanos / 1_000_000L) + "ms");
            FLog.i(TAG, "[PAUSE] Video samples written: " + videoSamplesWritten);
            FLog.i(TAG, "[PAUSE] Audio samples written: " + audioSamplesWritten);
        }

        // Set recording flag to false to stop encoding new frames
        isRecording = false;
        if (updateWatermarkRunnable != null) {
            watermarkUpdateHandler.removeCallbacks(updateWatermarkRunnable);
        }

        // Pause audio recording if enabled
        if (audioRecordingEnabled && audioRecord != null) {
            try {
                if (audioRecord.getRecordingState() == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error pausing audio recording", e);
            }
        }

    }
    
    /**
     * Prepares for a camera switch by setting the appropriate flags.
     * Call this before pauseRecording() when switching cameras.
     */
    public void prepareCameraSwitch() {
        synchronized (timestampLock) {
            isCameraSwitchPause = true;
            FLog.i(TAG, "========== PREPARE CAMERA SWITCH ===========");
            FLog.i(TAG, "[CAMERA_SWITCH] Prepared - timestamps will be adjusted on resume");
            FLog.i(TAG, "[CAMERA_SWITCH] Current video PTS: " + lastVideoPts + "us");
            FLog.i(TAG, "[CAMERA_SWITCH] Current audio PTS: " + lastAudioPts + "us");
        }
    }

    /**
     * Resumes the recording pipeline (no-op, for API compatibility).
     */
    public void resumeRecording() {
        if (isRecording || isStopped) {
            FLog.w(TAG, "Cannot resume recording - recording is either already active or has been stopped");
            return;
        }

        FLog.i(TAG, "========== RESUME RECORDING ===========");
        
        synchronized (timestampLock) {
            // Calculate pause duration — getSynchronizedVideoTimestamp() and the audio thread
            // BOTH already subtract totalPauseDurationNanos from System.nanoTime(), producing
            // a correct contiguous timeline without any extra correction at write time.
            // We only accumulate totalPauseDurationNanos here so those timestamp computations
            // remain accurate. Do NOT set currentPauseOffsetUs — that would double-subtract.
            if (pauseStartTimeNanos > 0) {
                long pauseDuration = System.nanoTime() - pauseStartTimeNanos;
                totalPauseDurationNanos += pauseDuration;
                FLog.i(TAG, "[RESUME] This pause duration: " + (pauseDuration / 1_000_000L) + "ms");
                FLog.i(TAG, "[RESUME] Total pause duration: " + (totalPauseDurationNanos / 1_000_000L) + "ms");
                FLog.i(TAG, "[RESUME] PTS are self-correcting — no extra write-time offset needed");
            }
            
            isPaused = false;
            pauseStartTimeNanos = -1;
        }

        // Resume audio recording if enabled
        if (audioRecordingEnabled && audioRecord != null) {
            try {
                if (audioRecord.getRecordingState() != android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.startRecording();
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error resuming audio recording", e);
            }
        }

        // Set recording flag to true to resume encoding frames
        isRecording = true;

        // CRITICAL: Restart the drain loop.  During pause the DrainRunnable
        // stops re-posting itself (line 1489: !isRecording → return without
        // postDelayed).  Without this, audio/video encoder output buffers
        // back up, the audio encoder stops accepting input, and all new audio
        // data after resume is silently lost — the recorded file has audio
        // only up to the pause point.
        if (drainHandler != null) {
            startDrainLoop();
        }

        // Force an IDR (keyframe) on the very next video frame so that ExoPlayer
        // can seek into the post-resume segment without showing a still frame.
        requestVideoSyncFrame("resume");

        // Resume periodic watermark updates and force an immediate refresh.
        ensureWatermarkUpdaterRunning();
        updateWatermark();

        // Force a frame render to ensure we have a valid frame after resuming
        if (glRenderer != null && handler != null) {
            handler.post(() -> {
                try {
                    glRenderer.renderFrame();
                } catch (Exception e) {
                    FLog.e(TAG, "Error rendering frame after resume", e);
                }
            });
        }

    }

    /**
     * Sets the next output file or FileDescriptor for segment rollover.
     * Call this from the segment callback to update the output destination before
     * calling setupEncoder().
     * 
     * @param filePath The file path for the next segment (internal storage), or
     *                 null if using SAF
     * @param fd       The FileDescriptor for the next segment (SAF), or null if
     *                 using internal storage
     */
    public void setNextOutput(String filePath, FileDescriptor fd) {
        this.currentOutputFilePath = filePath;
        this.currentOutputFd = fd;
    }

    /**
     * Sets the SAF content URI for fd-based outputs, enabling hybrid
     * finalization to re-open the file with a fresh fd if the original
     * FUSE fd went stale (Xiaomi HyperOS process-death churn, issue #332).
     */
    public void setOutputUri(String uri) {
        this.outputUri = uri;
    }

    /**
     * Updates the device orientation for the renderer to adjust the preview.
     * 
     * @param deviceOrientation The current orientation of the device (e.g.,
     *                          Surface.ROTATION_0).
     */
    public void setDeviceOrientation(int deviceOrientation) {
        this.deviceOrientation = deviceOrientation;
        if (glRenderer != null) {
            glRenderer.setDeviceOrientation(deviceOrientation);
        }
    }

    /**
     * Sets the exposure compensation for the GL shader.
     * This applies exposure changes in the OpenGL pipeline, affecting both preview
     * and recording.
     * 
     * @param evStops Exposure compensation in EV stops (e.g., -2.0 to +2.0)
     */
    public void setExposureCompensation(float evStops) {
        if (glRenderer != null) {
            glRenderer.setExposureCompensation(evStops);
        }
    }

    /** Realtime audio mute for the LIVE recording (thread-safe, volatile flag). */
    public void setAudioMuted(boolean muted) {
        this.audioMuted = muted;
        FLog.i(TAG, "Realtime audio mute = " + muted);
    }

    public boolean isAudioMuted() {
        return audioMuted;
    }

    /** Records which physical camera is live so front/back logic is never stale. */
    public void setLiveLensFacing(@Nullable Integer lensFacing) {
        handler.post(() -> {
            try {
                if (glRenderer != null) {
                    glRenderer.setLiveLensFacing(lensFacing);
                }
            } catch (Exception e) {
                FLog.w(TAG, "setLiveLensFacing failed", e);
            }
        });
    }

    /** Forwards a new sensor angle to the renderer after a camera switch. */
    public void setSensorOrientation(int degrees) {
        this.sensorOrientation = degrees;
        handler.post(() -> {
            try {
                if (glRenderer != null) {
                    glRenderer.setSensorOrientation(degrees);
                }
            } catch (Exception e) {
                FLog.w(TAG, "setSensorOrientation failed", e);
            }
        });
    }

    public void setFrontVideoMirrorEnabled(boolean enabled) {
        frontVideoMirrorEnabled = enabled;
        if (glRenderer != null) {
            rendererActions.offer(() -> {
                if (glRenderer != null) {
                    glRenderer.setFrontVideoMirrorEnabled(enabled);
                }
            });
            if (handler != null) {
                handler.post(renderRunnable);
            }
        }
    }

    /**
     * Sets the preview surface with IMMEDIATE application (no debounce).
     * Use this for critical transitions like fullscreen where delay causes stuck preview.
     * 
     * @param surface The Surface to render the preview on.
     */
    public void setPreviewSurfaceImmediate(Surface surface) {
        // Skip if surface unchanged — multiple rapid change-surface intents
        // flood the GL handler with redundant operations.
        if (this.previewSurface == surface) return;
        this.previewSurface = surface;
        
        if (glRenderer != null) {
            synchronized (previewApplyLock) {
                // Cancel any pending debounced apply
                if (pendingPreviewApplyRunnable != null && handler != null) {
                    try {
                        handler.removeCallbacks(pendingPreviewApplyRunnable);
                    } catch (Throwable ignore) {}
                    pendingPreviewApplyRunnable = null;
                    pendingPreviewToApply = null;
                }
            }
            
            // Apply IMMEDIATELY via rendererActions queue
            final Surface s = surface;
            rendererActions.offer(() -> {
                try {
                    if (s == null || !s.isValid()) {
                        FLog.d(TAG, "Releasing preview EGL (immediate)");
                        glRenderer.releasePreviewEGL();
                    } else {
                        glRenderer.setPreviewSurface(s);
                        // Force a re-render by requesting next frame
                    }
                } catch (Throwable t) {
                    FLog.e(TAG, "Immediate preview apply failed", t);
                }
            });
            // Only force a render in preview-only mode (not during active recording).
            // During recording, camera frames drive the render loop via onFrameAvailable;
            // posting renderRunnable here without a fresh frame causes frame-wait timeouts.
            if (handler != null && previewOnlyRendering && !isRecording) {
                if (renderRunnableQueued.compareAndSet(false, true)) {
                    handler.post(renderRunnable);
                }
            }
        } else {
            FLog.w(TAG, "setPreviewSurfaceImmediate called but glRenderer is null");
        }
    }

    /**
     * Sets the preview surface for rendering the camera feed.
     * 
     * @param surface The Surface to render the preview on.
     */
    public void setPreviewSurface(Surface surface) {
        this.previewSurface = surface;
        // Debounce rapid preview surface swaps to avoid EGL create/destroy churn
        if (glRenderer != null) {
            // If we have a GL-thread handler, schedule a delayed apply so multiple
            // quick changes are coalesced into a single create/destroy operation.
            if (handler != null) {
                synchronized (previewApplyLock) {
                    // Cancel any previously scheduled apply
                    if (pendingPreviewApplyRunnable != null) {
                        try {
                            handler.removeCallbacks(pendingPreviewApplyRunnable);
                        } catch (Throwable ignore) {
                        }
                    }
                    // Store the latest surface to apply
                    pendingPreviewToApply = surface;
                    pendingPreviewApplyRunnable = () -> {
                        final Surface s = pendingPreviewToApply;
                        try {
                            if (s == null || !s.isValid()) {
                                glRenderer.releasePreviewEGL();
                            } else {
                                glRenderer.setPreviewSurface(s);
                            }
                        } catch (Throwable t) {
                            FLog.w(TAG, "Deferred preview apply failed", t);
                        } finally {
                            synchronized (previewApplyLock) {
                                pendingPreviewApplyRunnable = null;
                                pendingPreviewToApply = null;
                            }
                        }
                    };
                    // Small debounce delay: 200ms (coalesce frequent toggles)
                    handler.postDelayed(pendingPreviewApplyRunnable, 200);
                }
            } else {
                // No handler yet - fall back to immediate apply via rendererActions
                final Surface s = surface;
                rendererActions.offer(() -> {
                    if (s == null || !s.isValid()) {
                        glRenderer.releasePreviewEGL();
                    } else {
                        glRenderer.setPreviewSurface(s);
                    }
                });
            }
        }
        // Only force a render in preview-only mode (not during active recording).
        // During recording, camera frames drive the render loop via onFrameAvailable;
        // posting renderRunnable here without a fresh frame causes frame-wait timeouts.
        if (handler != null && previewOnlyRendering && !isRecording) {
            if (renderRunnableQueued.compareAndSet(false, true)) {
                handler.post(renderRunnable);
            }
        }
    }

    public void startPreviewOnlyRendering() {
        if (released || isStopped) return;
        previewOnlyRendering = true;
        if (renderThread == null || handler == null) {
            startRenderLoop();
        }
        ensureWatermarkUpdaterRunning();
        updateWatermark();
        if (handler != null) {
            handler.post(renderRunnable);
        }
    }

    public void stopPreviewOnlyRendering() {
        previewOnlyRendering = false;
        watermarkUpdateHandler.removeCallbacks(updateWatermarkRunnable);
    }

    /**
     * Updates the surface dimensions and informs the renderer.
     * This should be called whenever the preview surface size changes.
     *
     * @param width  The width of the surface
     * @param height The height of the surface
     */
    public void updateSurfaceDimensions(int width, int height) {
        if (width > 0 && height > 0 && (mSurfaceWidth != width || mSurfaceHeight != height)) {
            FLog.d(TAG, "Surface dimensions changed: " + width + "x" + height);
            mSurfaceWidth = width;
            mSurfaceHeight = height;

            if (glRenderer != null) {
                glRenderer.setSurfaceDimensions(width, height);
            }
        }
    }

    public String getOrientation() {
        return orientation;
    }

    public int getSensorOrientation() {
        return sensorOrientation;
    }

    /**
     * Forces a consistent aspect ratio and dimensions by setting the
     * camera's default buffer size to match our target dimensions.
     */
    private void forceFixedDimensions() {
        if (glRenderer != null) {
            // Update the camera screen nail size to match our fixed dimensions
            glRenderer.setSurfaceDimensions(videoWidth, videoHeight);

            // Debug aspect ratio information
            float recordingAspectRatio = (float) videoWidth / videoHeight;
        }
    }

    /**
     * setSpeakerphoneOn is deprecated in API 31 in favor of setCommunicationDevice.
     * This keeps the legacy behavior with a modern path where available.
     */
    /**
     * Applies an AudioManager mode that was previously read from getMode(). Lint cannot
     * narrow the -1 sentinel through a field, so the constant check is expressed here.
     */
    @android.annotation.SuppressLint("WrongConstant")
    private void setAudioModeCompat(android.media.AudioManager am, int mode) {
        if (am == null || mode == -1) return;
        am.setMode(mode);
    }

    @SuppressWarnings("deprecation")
    private void setSpeakerphoneOnCompat(android.media.AudioManager am, boolean on) {        if (am == null) return;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            try {
                java.util.List<android.media.AudioDeviceInfo> devices = am.getAvailableCommunicationDevices();
                android.media.AudioDeviceInfo speaker = null;
                for (android.media.AudioDeviceInfo d : devices) {
                    if (d.getType() == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                        speaker = d;
                        break;
                    }
                }
                if (speaker != null) {
                    if (on) {
                        am.setCommunicationDevice(speaker);
                    } else {
                        android.media.AudioDeviceInfo earpiece = null;
                        for (android.media.AudioDeviceInfo d : devices) {
                            if (d.getType() == android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
                                earpiece = d;
                                break;
                            }
                        }
                        am.setCommunicationDevice(earpiece);
                    }
                    return;
                }
            } catch (Exception ignored) {}
        }
        am.setSpeakerphoneOn(on);
    }

    /**
     * Initializes audio settings from SharedPreferencesManager.
     * This should be called before starting audio recording/encoding.
     */
    private void initAudioSettings() {
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(context);
        this.audioRecordingEnabled = prefs.isRecordAudioEnabled();
        this.audioBitrate = prefs.getAudioBitrate();
        this.audioSampleRate = prefs.getAudioSamplingRate();
        this.audioChannelCount = 2;

        String audioInputSource = prefs.getAudioInputSource();
        this.preferredAudioDevice = null;
        this.isBtSco = false;
        this.savedAudioManager = null;

        if (com.fadcam.SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED.equals(audioInputSource)) {
            int savedDeviceType = prefs.getAudioInputDeviceType();
            android.media.AudioManager am = (android.media.AudioManager)
                    context.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                android.media.AudioDeviceInfo[] devices = am.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS);
                if (devices != null) {
                    for (android.media.AudioDeviceInfo device : devices) {
                        if (device == null) continue;
                        int type = device.getType();
                        if (isExternalInputDevice(type)) {
                            if (savedDeviceType == -1 || type == savedDeviceType) {
                                this.preferredAudioDevice = device;
                                this.isBtSco = (type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                                        || type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                                        || type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET);
                                FLog.i(TAG, "External audio device matched: " + device.getProductName()
                                        + " (type=" + type + ", btSco=" + this.isBtSco + ")");
                                break;
                            }
                        }
                    }
                }
                // Fallback: if saved type not found, pick first available external device
                if (this.preferredAudioDevice == null && devices != null) {
                    for (android.media.AudioDeviceInfo device : devices) {
                        if (device != null && isExternalInputDevice(device.getType())) {
                            this.preferredAudioDevice = device;
                            this.isBtSco = (device.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                                    || device.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                                    || device.getType() == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET);
                            FLog.i(TAG, "External audio device (fallback): " + device.getProductName()
                                    + " (type=" + device.getType() + ")");
                            break;
                        }
                    }
                }
            }
        }

        if (this.preferredAudioDevice != null) {
            this.audioSource = android.media.MediaRecorder.AudioSource.MIC;
            FLog.i(TAG, "Audio source: MIC (external device route)");
        } else if (com.fadcam.SharedPreferencesManager.getInstance(context).isRawAudioEnabled()) {
            // Raw audio: bypass platform processing (noise suppression + AGC).
            //
            // UNPROCESSED is the true raw source; VOICE_RECOGNITION is the officially
            // documented fallback (developer.android.com: "If unavailable, consider
            // VOICE_RECOGNITION"). Per AOSP, VOICE_RECOGNITION disables noise suppression
            // and AGC but MAY still apply echo cancellation (AEC) if the device has it —
            // so it's "no NS, no AGC, possibly AEC", not perfectly raw. That's inherent
            // to the platform, not a bug. On devices advertising UNPROCESSED we never
            // reach this branch.
            boolean unprocessedSupported = false;
            try {
                android.media.AudioManager am = (android.media.AudioManager)
                        context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    String prop = am.getProperty(
                            android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED);
                    unprocessedSupported = "true".equalsIgnoreCase(prop);
                }
            } catch (Exception e) {
                FLog.w(TAG, "UNPROCESSED support check failed: " + e.getMessage());
            }
            this.audioSource = unprocessedSupported
                    ? android.media.MediaRecorder.AudioSource.UNPROCESSED
                    : android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION;
            FLog.i(TAG, "Audio source (RAW): " + this.audioSource
                    + " (unprocessedSupported=" + unprocessedSupported + ")");
        } else {
            this.audioSource = android.media.MediaRecorder.AudioSource.CAMCORDER;
            FLog.i(TAG, "Audio source: CAMCORDER (default device mic, platform-processed)");
        }
    }

    private boolean isExternalInputDevice(int type) {
        return type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
                || type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE
                || type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET
                || type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET;
    }

    /**
     * Sets up the audio encoder and AudioRecord for AAC audio capture.
     * Call before starting audio thread.
     */
    @SuppressWarnings("deprecation") // legacy BT SCO / speakerphone APIs for older devices
    private void setupAudio() {
        if (!audioRecordingEnabled) {
            return;
        }
        
        try {
            // Configure MediaCodec for AAC
            MediaFormat audioFormat = MediaFormat.createAudioFormat(
                    android.media.MediaFormat.MIMETYPE_AUDIO_AAC,
                    audioSampleRate,
                    audioChannelCount);
            audioFormat.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            audioFormat.setInteger(MediaFormat.KEY_BIT_RATE, audioBitrate);
            // Increase input size to avoid starvation and crackling under load
            // Empirically validated values from user report
            int desiredMaxInput = 262144; // 256 KiB
            try {
                audioFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, desiredMaxInput);
            } catch (Exception e) {
                FLog.w(TAG, "KEY_MAX_INPUT_SIZE not supported as integer?", e);
            }
            // Explicitly declare PCM encoding when available (API 24+)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                try {
                    audioFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT);
                } catch (Exception e) {
                    FLog.w(TAG, "KEY_PCM_ENCODING not supported", e);
                }
            }
            
            // Disable SBR mode to avoid corruption on some devices (e.g. certain Codec2 builds)
            // SBR (Spectral Band Replication) mode 3 can cause "Reserved bit set" errors
            try {
                audioFormat.setInteger("aac-sbr-mode", 0); // Disable SBR
            } catch (Exception e) {
                FLog.w(TAG, "aac-sbr-mode not supported (harmless, Codec2 may override)", e);
            }
            
            audioEncoder = MediaCodec.createEncoderByType(android.media.MediaFormat.MIMETYPE_AUDIO_AAC);
            audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            audioEncoder.start();
            audioEncoderStarted = true;

            // Setup AudioRecord
            int channelConfig = audioChannelCount == 2 ? android.media.AudioFormat.CHANNEL_IN_STEREO
                    : android.media.AudioFormat.CHANNEL_IN_MONO;
            int minBufferSize = android.media.AudioRecord.getMinBufferSize(
                    audioSampleRate,
                    channelConfig,
                    android.media.AudioFormat.ENCODING_PCM_16BIT);
            // Use 2x the minimum buffer size for best reliability
            int bufferSize = Math.max(minBufferSize * 2, audioSampleRate * audioChannelCount);

            // Check for RECORD_AUDIO permission before creating AudioRecord
            if (androidx.core.content.ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                throw new SecurityException("RECORD_AUDIO permission not granted");
            }

            // Use AudioRecord.Builder with AudioFormat to prevent Android from silencing
            // audio when app goes to background (Android 9+ privacy feature)
            android.media.AudioFormat recordFormat = new android.media.AudioFormat.Builder()
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audioSampleRate)
                    .setChannelMask(channelConfig)
                    .build();

            // Builder approach works on API 23+ and helps prevent background audio silencing
            audioRecord = new android.media.AudioRecord.Builder()
                    .setAudioSource(audioSource)
                    .setAudioFormat(recordFormat)
                    .setBufferSizeInBytes(bufferSize)
                    .build();

            if (preferredAudioDevice != null) {
                boolean routed = audioRecord.setPreferredDevice(preferredAudioDevice);
                FLog.i(TAG, "setPreferredDevice -> " + preferredAudioDevice.getProductName() + ": " + (routed ? "SUCCESS" : "FAILED"));
            }

            if (audioRecord.getState() != android.media.AudioRecord.STATE_INITIALIZED) {
                throw new RuntimeException("AudioRecord initialization failed");
            }

            // CRITICAL: Set AudioManager mode for recording
            audioManager = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            savedAudioManager = audioManager;
            if (audioManager != null) {
                originalAudioMode = audioManager.getMode();
                originalSpeakerphoneOn = audioManager.isSpeakerphoneOn();

                if (isBtSco) {
                    // BT SCO requires special setup: start SCO connection and set mode
                    audioManager.startBluetoothSco();
                    audioManager.setBluetoothScoOn(true);
                    audioManager.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
                    setSpeakerphoneOnCompat(audioManager, false);
                    FLog.i(TAG, "AudioManager: BT SCO started, mode=MODE_IN_COMMUNICATION");
                } else {
                    audioManager.setMode(android.media.AudioManager.MODE_NORMAL);
                    setSpeakerphoneOnCompat(audioManager, true);
                    FLog.i(TAG, "AudioManager mode set to MODE_NORMAL for camcorder recording (was: " + originalAudioMode + "), speakerphone enabled");
                }
                
                // Request audio focus with USAGE_MEDIA for camcorder recording
                audioFocusListener = focusChange -> {
                    if (focusChange == android.media.AudioManager.AUDIOFOCUS_LOSS || focusChange == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        FLog.w(TAG, "⚠️ AUDIO FOCUS LOST: " + focusChange);
                    } else if (focusChange == android.media.AudioManager.AUDIOFOCUS_GAIN) {
                        FLog.i(TAG, "Audio focus regained");
                    }
                };

                // Use modern AudioFocusRequest for Android O+ with MEDIA usage for camcorder
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    android.media.AudioAttributes audioAttrs = new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build();

                    android.media.AudioFocusRequest focusRequest = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(audioAttrs)
                            .setAcceptsDelayedFocusGain(false)
                            .setWillPauseWhenDucked(false)
                            .setOnAudioFocusChangeListener(audioFocusListener)
                            .build();

                    int result = audioManager.requestAudioFocus(focusRequest);
                    FLog.w(TAG, "🎤 AudioFocusRequest result: " + (result == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "GRANTED" : "DENIED"));
                } else {
                    int result = audioManager.requestAudioFocus(
                            audioFocusListener,
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.AUDIOFOCUS_GAIN);
                    FLog.w(TAG, "🎤 AudioFocus (legacy) result: " + (result == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "GRANTED" : "DENIED"));
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Audio setup failed", e);
            audioRecordingEnabled = false;
        }
    }

    /**
     * Starts the audio thread to read PCM and feed the encoder.
     * Handles pause/resume for camera switch scenarios.
     */
    private void startAudioThread() {
        if (!audioRecordingEnabled || audioThreadRunning)
            return;
        audioThreadRunning = true;
        audioThread = new Thread(() -> {
            try {
                audioRecord.startRecording();
                // Use a large byte[] buffer and feed encoder in sane chunks aligned to frames
                final int bytesPerFrame = audioChannelCount * 2; // 16-bit PCM
                final int aacFrameSize = 1024 * bytesPerFrame; // 1024 PCM frames per AAC frame
                final int readBufferSize = Math.max(aacFrameSize * 4, 131072); // >= 128 KiB
                byte[] readBuffer = new byte[readBufferSize];
                long lastPtsUs = 0L;
                
                while (audioThreadRunning) {
                    // Check if we're paused - wait for resume
                    if (isPaused) {
                        // During pause, don't read audio - just wait
                        try {
                            Thread.sleep(10);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        continue;
                    }
                    
                    // Check if audioRecord is actually recording
                    if (audioRecord.getRecordingState() != android.media.AudioRecord.RECORDSTATE_RECORDING) {
                        // AudioRecord is stopped (during pause), wait a bit
                        try {
                            Thread.sleep(10);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        continue;
                    }
                    
                    int read = audioRecord.read(readBuffer, 0, readBuffer.length);
                    if (read > 0) {
                        if (audioMuted) {
                            // Realtime mute: encode silence (track stays continuous).
                            java.util.Arrays.fill(readBuffer, 0, read, (byte) 0);
                        }
                        int offset = 0;
                        while (offset < read && audioThreadRunning && !isPaused) {
                            int inputBufferIndex = audioEncoder.dequeueInputBuffer(10000);
                            if (inputBufferIndex < 0) {
                                // Encoder busy; break and try next loop iteration
                                break;
                            }
                            ByteBuffer codecInput = audioEncoder.getInputBuffer(inputBufferIndex);
                            if (codecInput == null) {
                                break;
                            }
                            codecInput.clear();
                            int toCopy = Math.min(codecInput.remaining(), read - offset);
                            codecInput.put(readBuffer, offset, toCopy);
                            
                            // CRITICAL FIX: Audio PTS must sync with video PTS!
                            // Both use elapsed time from recordingStartSystemTimeNanos reference point
                            // This ensures they use the SAME timing base (system clock, not frame count)
                            synchronized (timestampLock) {
                                long elapsedNanos = System.nanoTime() - recordingStartSystemTimeNanos - totalPauseDurationNanos;
                                long ptsUs = Math.max(0, elapsedNanos / 1000L); // Convert to microseconds
                                
                                // Ensure monotonically increasing PTS
                                if (ptsUs <= lastPtsUs && lastPtsUs > 0) {
                                    ptsUs = lastPtsUs + 1; // Ensure at least 1us increment
                                }
                                
                                audioEncoder.queueInputBuffer(inputBufferIndex, 0, toCopy, ptsUs, 0);
                                lastPtsUs = ptsUs;
                            }
                            
                            // Advance counters
                            offset += toCopy;
                        }
                    } else if (read < 0) {
                        // Error or AudioRecord stopped
                        FLog.w(TAG, "AudioRecord.read returned " + read + " - likely paused or error");
                        try {
                            Thread.sleep(10);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }
                // CRITICAL: Signal EOS to audio encoder before exiting
                // This is mandatory for proper fMP4 finalization
                // audio log removed
                int eosRetries = 3;
                boolean eosQueued = false;
                while (eosRetries > 0 && !eosQueued) {
                    int inputBufferIndex = audioEncoder.dequeueInputBuffer(50000); // 50ms timeout per retry
                    if (inputBufferIndex >= 0) {
                        // Use system time for EOS PTS too, to match monotonic timeline
                        synchronized (timestampLock) {
                            long eosPtsUs = Math.max(0, (System.nanoTime() - recordingStartSystemTimeNanos - totalPauseDurationNanos) / 1000L);
                            if (eosPtsUs < lastPtsUs)
                                eosPtsUs = lastPtsUs; // monotonic safeguard
                            audioEncoder.queueInputBuffer(inputBufferIndex, 0, 0, eosPtsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            // audio log removed
                            eosQueued = true;
                        }
                    } else {
                        eosRetries--;
                        FLog.w(TAG, "Failed to get input buffer for audio EOS, retries left: " + eosRetries);
                    }
                }
                if (!eosQueued) {
                    FLog.e(TAG, "CRITICAL: Failed to queue audio EOS - file duration may be incorrect!");
                }
            } catch (Exception e) {
                FLog.e(TAG, "Audio thread error", e);
            }
            // NOTE: Do NOT stop/release audioRecord here - let stopRecording() handle it
            // This prevents race conditions and ensures proper cleanup order
            // audio log removed
        }, "AudioThread");
        audioThread.start();
    }

    /**
     * Drains the audio encoder and writes samples to the muxer.
     * Call this regularly from the render loop or a timer.
     */
    private void drainAudioEncoder() {
        drainAudioEncoderWithBudget(Long.MAX_VALUE, false);
    }

    private void drainAudioEncoderWithBudget(long maxDurationMs, boolean prioritizeVideoStartup) {
        if (!audioRecordingEnabled || audioEncoder == null || !audioEncoderStarted) {
            return;
        }
        if (mediaMuxer == null) {
            return; // Skip if muxer is not available
        }

        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        final long startMs = System.nanoTime() / 1_000_000L;
        try {
            while (true) {
                if (maxDurationMs != Long.MAX_VALUE) {
                    long elapsedMs = (System.nanoTime() / 1_000_000L) - startMs;
                    if (elapsedMs >= maxDurationMs) {
                        break;
                    }
                }

                int outputBufferIndex = audioEncoder.dequeueOutputBuffer(bufferInfo, 0);
                if (outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    break;
                } else if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat newFormat = audioEncoder.getOutputFormat();
                    
                    // Log CSD data for debugging audio issues
                    try {
                        if (newFormat.containsKey("csd-0")) {
                            java.nio.ByteBuffer csd0 = newFormat.getByteBuffer("csd-0");
                            if (csd0 != null) {
                        } else {
                                FLog.w(TAG, "Audio CSD-0 key present but null!");
                            }
                        } else {
                            FLog.w(TAG, "Audio format MISSING csd-0 - this may cause playback issues!");
                        }
                    } catch (Exception e) {
                        FLog.e(TAG, "Error checking audio CSD", e);
                    }

                    // Cache audio format for future segment rollovers
                    cachedAudioFormat = newFormat;

                    if (audioTrackIndex != -1) {
                        FLog.w(TAG, "Audio format changed after track was added - continuing with existing track");
                        // Don't restart or replace tracks - this causes duration issues
                    } else if (muxerStarted) {
                        FLog.w(TAG, "Audio format changed after muxer started - cannot add track now");
                        // Don't try to add tracks after muxer has started
                    } else {
                        // Normal case - add audio track only if muxer hasn't started yet
                        try {
                            audioTrackIndex = mediaMuxer.addTrack(newFormat);

                            // Check if we can start the muxer now (video track should already be added)
                            if (!muxerStarted && videoTrackIndex != -1) {
                                // Both tracks are ready - start muxer
                                mediaMuxer.start();
                                muxerStarted = true;
                                flushPreMuxerVideoBuffer();
                            } else if (!muxerStarted) {
                            }
                        } catch (Exception e) {
                            FLog.e(TAG, "Failed to add audio track to muxer", e);
                        }
                    }
                } else if (outputBufferIndex >= 0) {
                    if (prioritizeVideoStartup && !muxerStarted && audioTrackIndex != -1 && bufferInfo.size > 0) {
                        // Leave queued encoded audio in the codec until the first video frame has
                        // started the muxer. Releasing all of it here causes a 200-300ms startup
                        // stall before the first video frame is rendered.
                        break;
                    }

                    ByteBuffer encodedData = audioEncoder.getOutputBuffer(outputBufferIndex);
                    if (encodedData == null) {
                        FLog.e(TAG, "audioEncoderOutputBuffer " + outputBufferIndex + " was null");
                        audioEncoder.releaseOutputBuffer(outputBufferIndex, false);
                        continue;
                    }

                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        // Codec config data - we don't write this to the muxer
                        bufferInfo.size = 0;
                    }

                    // Check for valid data before writing to muxer
                    if (bufferInfo.size > 0 && muxerStarted && audioTrackIndex != -1) {
                        // Ensure we have valid data in the buffer
                        if (encodedData.remaining() < bufferInfo.size) {
                            FLog.w(TAG, "Audio buffer size mismatch: remaining=" + encodedData.remaining() +
                                    ", bufferInfo.size=" + bufferInfo.size +
                                    " - adjusting size to prevent error");
                            bufferInfo.size = encodedData.remaining();
                        }

                        // Only write if we have valid data and muxer is still valid
                        if (bufferInfo.size > 0 && mediaMuxer != null && muxerStarted) {
                            try {
                                encodedData.position(bufferInfo.offset);
                                encodedData.limit(bufferInfo.offset + bufferInfo.size);
                                // PTS is already contiguous — the audio thread subtracts
                                // totalPauseDurationNanos when computing ptsUs, so no
                                // additional correction is needed here.
                                mediaMuxer.writeSampleData(audioTrackIndex, encodedData, bufferInfo);
                                
                                audioSamplesWritten++;
                                lastAudioPts = bufferInfo.presentationTimeUs;
                                // Track consecutive silence frames (512-byte AAC = silence on this device)
                                if (bufferInfo.size == 512) {
                                    consecutive512Count++;
                                } else {
                                    consecutive512Count = 0;
                                }
                            } catch (Exception e) {
                                FLog.e(TAG, "Error writing audio frame to muxer", e);
                                // Continue processing other frames
                            }
                        }
                    } else if (bufferInfo.size > 0 && !muxerStarted) {
                        FLog.d(TAG, "Dropping audio frame because muxer isn't started yet");
                    } else if (bufferInfo.size > 0 && audioTrackIndex == -1) {
                        FLog.d(TAG, "Dropping audio frame because audio track is not added yet");
                    }

                    audioEncoder.releaseOutputBuffer(outputBufferIndex, false);
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        FLog.d(TAG, "End of stream reached in audio encoder");
                        break;
                    }
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error draining audio encoder", e);
        }
    }

    /**
     * Call this method when the app comes back to the foreground to ensure the
     * preview is properly set up.
     * This should be called from the activity's onResume or when the app becomes
     * visible again.
     * Recording should continue uninterrupted regardless of app
     * foreground/background state.
     */
    public void handleAppForeground() {
        if (!isRecording)
            return;

        FLog.d(TAG, "App returned to foreground, updating preview surface");

        // If we have a valid preview surface, make sure it's set on the renderer
        if (previewSurface != null && previewSurface.isValid() && glRenderer != null) {
            // Enqueue on GL thread to avoid cross-thread GL calls
            final Surface s = previewSurface;
            rendererActions.offer(() -> {
                try {
                    glRenderer.setPreviewSurface(s);
                    if (mSurfaceWidth > 0 && mSurfaceHeight > 0) {
                        glRenderer.setSurfaceDimensions(mSurfaceWidth, mSurfaceHeight);
                    }
                    FLog.d(TAG, "Preview surface updated successfully");
                } catch (Exception e) {
                    FLog.e(TAG, "Failed to update preview surface", e);
                }
            });
        }
    }

    /**
     * Renders a black frame to keep the recording going when camera is unavailable.
     * This ensures the recording pipeline stays active even when camera input is
     * lost.
     * 
     * Note: We do NOT attempt to recreate the renderer or EGL context if it's lost.
     * We simply use the existing renderer if it's available, and rely on the
     * encoder
     * to handle gaps in frames gracefully.
     */
    public void renderBlackFrame() {
        if (!isRecording || released) {
            // Don't try to render if we're not recording or after release
            return;
        }

        // Only use the existing renderer, don't try to recreate it
        if (glRenderer != null && encoderInputSurface != null && encoderInputSurface.isValid()) {
            try {
                FLog.d(TAG, "Rendering black frame to maintain recording pipeline");
                glRenderer.renderBlackFrame();
                try {
                    drainEncoder();
                } catch (Exception e) {
                    FLog.d(TAG, "Error draining encoder after black frame - continuing");
                }
            } catch (Exception e) {
                FLog.d(TAG, "Could not render black frame - this is expected during camera disconnection");
            }
        } else {
            FLog.d(TAG, "Cannot render black frame - renderer or surface is null/invalid");
        }
    }

    /**
     * Releases only the preview EGL/GL resources (not the encoder or recording
     * pipeline).
     */
    public void releasePreviewResources() {
        if (glRenderer != null) {
            glRenderer.releasePreviewEGL();
        }
    }
}
