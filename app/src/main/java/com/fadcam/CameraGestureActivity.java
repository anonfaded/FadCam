package com.fadcam;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.WindowManager;

/**
 * Android's camera-app entry point. Keep the normal FadCam UI behind the
 * keyguard: it also contains existing recordings, settings and remote controls.
 */
public class CameraGestureActivity extends Activity {
    static final String ACTION_OPEN_CAMERA = "com.fadcam.action.OPEN_CAMERA";
    private boolean unlockRequested;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String action = getIntent().getAction();
        if (!MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA.equals(action)
                && !MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE.equals(action)) {
            finish();
            return;
        }

        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null) {
            finish();
            return;
        }

        if (keyguard.isKeyguardLocked() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Only this empty, opaque entry activity may appear on the lock screen,
            // so Android can show its own authentication prompt.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true);
            } else {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing() || unlockRequested) {
            return;
        }

        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null) {
            finish();
            return;
        }

        if (!keyguard.isKeyguardLocked()) {
            openCamera();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            unlockRequested = true;
            keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override
                public void onDismissSucceeded() {
                    if (!isFinishing() && !isDestroyed()) {
                        openCamera();
                    }
                }

                @Override
                public void onDismissCancelled() {
                    finish();
                }

                @Override
                public void onDismissError() {
                    finish();
                }
            });
        } else {
            // On older Android versions, MainActivity remains behind the keyguard.
            openCamera();
        }
    }

    private void openCamera() {
        // Do not forward extras from an exported intent or start a recording
        // merely because another app asked to open the camera.
        Intent intent = new Intent(this, MainActivity.class)
                .setAction(ACTION_OPEN_CAMERA)
                .putExtra("navigate_to_tab", 0)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
        finish();
    }
}
