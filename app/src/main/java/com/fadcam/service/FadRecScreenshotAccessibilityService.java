package com.fadcam.service;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.utils.PhotoStorageHelper;

import java.util.concurrent.Executors;

public class FadRecScreenshotAccessibilityService extends AccessibilityService {
    private static final String TAG = "FadRecScreenshotSvc";
    private static final String PREFS_NAME = "fadrec_screenshot_shortcut";
    private static final String KEY_PENDING_CAPTURE = "pending_capture";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver triggerReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !Constants.ACTION_TRIGGER_FADREC_SCREENSHOT.equals(intent.getAction())) {
                return;
            }
            FLog.d(TAG, "Trigger broadcast received in accessibility service.");
            captureNow();
        }
    };
    private boolean receiverRegistered = false;

    @Override
    public void onCreate() {
        super.onCreate();
        FLog.d(TAG, "Accessibility screenshot service created.");
        ensureReceiverRegistered();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        ensureReceiverRegistered();
        if (consumePendingCapture()) {
            FLog.d(TAG, "Pending screenshot request consumed on service connected.");
            captureNow();
        }
    }

    // Lint cannot see that the Android 14 requirement is met below: the 3-argument
    // registerReceiver() with an explicit RECEIVER_NOT_EXPORTED flag is used on
    // TIRAMISU+, and the 2-argument form is only reached on older versions where
    // the flag is not required.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void ensureReceiverRegistered() {
        if (receiverRegistered) {
            return;
        }
        try {
            IntentFilter filter = new IntentFilter(Constants.ACTION_TRIGGER_FADREC_SCREENSHOT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(triggerReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(triggerReceiver, filter);
            }
            receiverRegistered = true;
            FLog.d(TAG, "Screenshot trigger receiver registered.");
        } catch (Exception e) {
            FLog.w(TAG, "Failed to register screenshot trigger receiver", e);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // No-op. This service is only used for screenshot automation.
    }

    @Override
    public void onInterrupt() {
        // No-op.
    }

    @Override
    public void onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(triggerReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }
        super.onDestroy();
        FLog.d(TAG, "Accessibility screenshot service destroyed.");
    }

    private void captureNow() {
        FLog.d(TAG, "captureNow invoked");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            FLog.d(TAG, "Using takeScreenshot API (R+).");
            takeScreenshot(Display.DEFAULT_DISPLAY, Executors.newSingleThreadExecutor(),
                    new TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(@NonNull ScreenshotResult screenshotResult) {
                            FLog.d(TAG, "takeScreenshot success callback.");
                            saveScreenshotResult(screenshotResult);
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            FLog.e(TAG, "takeScreenshot failed. errorCode=" + errorCode);
                            showToast(R.string.screenshot_capture_failed);
                        }
                    });
            return;
        }

        // API 28-29 fallback: system screenshot action without direct bitmap callback.
        boolean triggered = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
        FLog.d(TAG, "Using GLOBAL_ACTION_TAKE_SCREENSHOT fallback. triggered=" + triggered);
        showToast(triggered ? R.string.screenshot_capture_system_saved : R.string.screenshot_capture_failed);
    }

    /**
     * Only reachable from the {@code Build.VERSION_CODES.R} branch of {@link #captureNow()};
     * ScreenshotResult and wrapHardwareBuffer do not exist below API 29/30.
     */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.R)
    private void saveScreenshotResult(@NonNull ScreenshotResult screenshotResult) {
        Bitmap hardwareBitmap = null;
        Bitmap copyBitmap = null;
        @Nullable HardwareBuffer hardwareBuffer = screenshotResult.getHardwareBuffer();
        try {
            if (hardwareBuffer == null) {
                showToast(R.string.screenshot_capture_failed);
                return;
            }
            hardwareBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshotResult.getColorSpace());
            if (hardwareBitmap == null) {
                showToast(R.string.screenshot_capture_failed);
                return;
            }
            copyBitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (copyBitmap == null) {
                showToast(R.string.screenshot_capture_failed);
                return;
            }
            // FadRec has its own watermark preference set (WatermarkPrefs.forScreenRecording),
            // independent of camera recording. A screen capture is a FadRec artefact, so it
            // must follow that set — not the camera one, and not be permanently unwatermarked.
            // PhotoStorageHelper resolves the same pref set again when building the text, so
            // the two stay in step; this flag only decides whether to attempt it.
            boolean watermarkFromScreenPrefs =
                    !"no_watermark".equals(
                            com.fadcam.watermark.WatermarkPrefs
                                    .forScreenRecording(
                                            com.fadcam.SharedPreferencesManager.getInstance(
                                                    getApplicationContext()))
                                    .getWatermarkOption());
            Uri savedUri = PhotoStorageHelper.saveJpegBitmap(
                    getApplicationContext(),
                    copyBitmap,
                    watermarkFromScreenPrefs,
                    PhotoStorageHelper.ShotSource.FADREC);
            if (savedUri != null) {
                FLog.i(TAG, "Screenshot saved successfully. uri=" + savedUri);
                clearPendingCapture();
                Intent updateIntent = new Intent(Constants.ACTION_RECORDING_COMPLETE);
                updateIntent.putExtra(Constants.EXTRA_RECORDING_SUCCESS, true);
                updateIntent.putExtra(Constants.EXTRA_RECORDING_URI_STRING, savedUri.toString());
                updateIntent.setPackage(getPackageName());
                sendBroadcast(updateIntent);
                showToast(R.string.screenshot_capture_saved);
            } else {
                FLog.e(TAG, "Screenshot save failed: PhotoStorageHelper returned null URI.");
                showToast(R.string.screenshot_capture_failed);
            }
        } catch (Exception e) {
            FLog.e(TAG, "saveScreenshotResult exception", e);
            showToast(R.string.screenshot_capture_failed);
        } finally {
            if (copyBitmap != null && !copyBitmap.isRecycled()) {
                copyBitmap.recycle();
            }
            if (hardwareBitmap != null && !hardwareBitmap.isRecycled()) {
                hardwareBitmap.recycle();
            }
            if (hardwareBuffer != null) {
                hardwareBuffer.close();
            }
        }
    }

    private void showToast(int messageResId) {
        mainHandler.post(() -> android.widget.Toast.makeText(
                getApplicationContext(),
                messageResId,
                android.widget.Toast.LENGTH_SHORT
        ).show());
    }

    public static boolean isServiceEnabled(@NonNull Context context) {
        try {
            int enabled = Settings.Secure.getInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED
            );
            if (enabled != 1) {
                return false;
            }
            String enabledServices = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            if (enabledServices == null) {
                return false;
            }
            ComponentName componentName = new ComponentName(context, FadRecScreenshotAccessibilityService.class);
            boolean enabledForApp = enabledServices.contains(componentName.flattenToString());
            FLog.d(TAG, "isServiceEnabled=" + enabledForApp + ", enabledServices=" + enabledServices);
            return enabledForApp;
        } catch (Exception e) {
            FLog.w(TAG, "isServiceEnabled check failed", e);
            return false;
        }
    }

    private boolean consumePendingCapture() {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            boolean pending = prefs.getBoolean(KEY_PENDING_CAPTURE, false);
            if (pending) {
                prefs.edit().putBoolean(KEY_PENDING_CAPTURE, false).apply();
            }
            return pending;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void clearPendingCapture() {
        try {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_PENDING_CAPTURE, false)
                    .apply();
        } catch (Exception ignored) {
        }
    }

    public static void markPendingCapture(@NonNull Context context) {
        try {
            context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_PENDING_CAPTURE, true)
                    .apply();
        } catch (Exception ignored) {
        }
    }
}
