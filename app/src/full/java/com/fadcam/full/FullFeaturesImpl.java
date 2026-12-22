package com.fadcam.full;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.fadcam.FullFeatures;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.FaditorMiniFragment;
import com.fadcam.ui.RecordsFfmpegOps;
import com.fadcam.ui.VideoInfoBottomSheet;
import com.fadcam.ui.VideoItem;
import com.fadcam.ui.faditor.FaditorEditorActivity;

/**
 * Full-only implementation of FullFeatures (src/full). Loaded once by
 * FeatureRegistry; all calls are direct typed references — no reflection.
 */
public final class FullFeaturesImpl implements FullFeatures {

    @Override
    public boolean hasFaditor() {
        return true;
    }

    @Override
    public Fragment createFaditorFragment() {
        return new FaditorMiniFragment();
    }

    @Override
    public boolean launchFaditorEditor(Context ctx, Uri videoUri) {
        try {
            Intent intent = new Intent(ctx, FaditorEditorActivity.class);
            intent.setData(videoUri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(intent);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public long probeDurationMs(Context ctx, Uri videoUri) {
        return RecordsFfmpegOps.probeDurationMs(ctx, videoUri);
    }

    @Override
    @androidx.annotation.NonNull
    public com.fadcam.videoinfo.VideoInfoProbe createVideoInfoProbe(
            android.content.Context ctx) {
        return new com.fadcam.videoinfo.FullVideoInfoProbe(ctx);
    }

    @Override
    public com.fadcam.motion.domain.detector.AiObjectDetector createAiDetector(Context ctx) {
        try {
            return new com.fadcam.motion.domain.detector.RfDetrNanoDetector(ctx);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public com.fadcam.motion.domain.detector.MotionDetector createOpenCvMotionDetector(
            android.content.Context ctx) {
        // Deliberately no catch: a Full build must use MOG2 or report the failure.
        // Silently degrading to frame-diff produced inconsistent, less accurate
        // behaviour without telling anyone. A missing download surfaces as
        // AssetException, which the UI turns into a download prompt.
        return new com.fadcam.motion.domain.detector.OpenCvMog2MotionDetector(ctx);
    }

    @Override
    public androidx.fragment.app.Fragment createMotionLabFragment() {
        try {
            return new com.fadcam.motion.ui.MotionLabSettingsFragment();
        } catch (Throwable t) {
            com.fadcam.FLog.e("FullFeatures", "Unable to create Motion Lab fragment", t);
            return null;
        }
    }


    @Override
    public boolean hasOpenCvMotionBackend() {
        return true;
    }

    @Override
    public Fragment createFadRecHomeFragment() {
        try {
            return com.fadcam.fadrec.ui.FadRecHomeFragment.newInstance();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Fragment createWatchRemoteFragment() {
        try {
            return new com.fadcam.ui.WatchRemoteFragment();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Fragment createRemoteFragment() {
        try {
            return new com.fadcam.ui.RemoteFragment();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Fragment createScreenRecordingSettingsFragment() {
        try {
            return new com.fadcam.fadrec.ui.ScreenRecordingSettingsFragment();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean openTorchTool(FragmentActivity activity) {
        try {
            com.fadcam.ui.OverlayNavUtil.show(
                    activity,
                    com.fadcam.ui.miniapps.TorchToolFragment.newInstance(),
                    "torch_tool");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean openQrScanner(Context ctx) {
        try {
            ctx.startActivity(new android.content.Intent(ctx, com.fadcam.ui.miniapps.QRScannerActivity.class));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public com.fadcam.service.ForensicsRecorder createForensicsRecorder(Context ctx) {
        try {
            return new com.fadcam.forensics.service.DigitalForensicsEventRecorder(ctx);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Fragment createLabFragment() {
        try {
            return new com.fadcam.forensics.ui.ForensicIntelligenceFragment();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Fragment showLabSidebarNow(Fragment labTabFragment) {
        if (!(labTabFragment instanceof com.fadcam.forensics.ui.ForensicIntelligenceFragment)) {
            return null;
        }
        try {
            return ((com.fadcam.forensics.ui.ForensicIntelligenceFragment) labTabFragment)
                    .showLabSidebarNow();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Fragment createForensicsSettingsFragment() {
        try {
            return new com.fadcam.ui.DigitalForensicsSettingsFragment();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean showForensicsEvidenceSheet(FragmentActivity activity, String className,
                                              String eventType, float confidence, long capturedAt,
                                              long timelineMs, String sourceLabel,
                                              String sourceVideoUri, String snapshotUri) {
        try {
            com.fadcam.forensics.ui.ForensicsEvidenceInfoBottomSheet.newInstance(
                    className, eventType, confidence, capturedAt, timelineMs,
                    sourceLabel, sourceVideoUri, snapshotUri
            ).show(activity.getSupportFragmentManager(), "ForensicsEvidenceInfoBottomSheet");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void enqueueForensicsIndex(Context ctx, java.util.List<com.fadcam.ui.VideoItem> items) {
        try {
            com.fadcam.forensics.service.DigitalForensicsIndexCoordinator.getInstance(ctx)
                    .enqueueIndex(items);
        } catch (Throwable t) {
            // Non-fatal: indexing is best-effort
        }
    }
}
