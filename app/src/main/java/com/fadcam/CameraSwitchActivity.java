package com.fadcam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import com.fadcam.services.RecordingService;

/**
 * No-UI entry point that flips the active camera. Mirrors the behaviour of the
 * Quick Settings tile's double-tap (see {@code RecordingTileService#switchCamera}):
 *
 * <ul>
 *   <li>Idle — persists the opposite camera so the next recording uses it.</li>
 *   <li>Recording — asks {@link RecordingService} to swap live, without
 *       interrupting the file being written.</li>
 *   <li>Dual (PiP) — refuses, because live camera switching is not supported
 *       while two cameras are streaming at once.</li>
 * </ul>
 *
 * Exported so launcher shortcuts and automation apps (MacroDroid, Tasker,
 * KeyMapper) can trigger it without opening the app.
 */
public class CameraSwitchActivity extends Activity {
    private static final String TAG = "CameraSwitchActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(this);
            CameraType current = prefs.getCameraSelection();

            if (current != null && current.isDual()) {
                // Dual mode streams both cameras at once; there is no "other"
                // camera to flip to. Tell the user instead of failing silently.
                FLog.w(TAG, "Camera switch ignored: Dual mode cannot switch");
                Utils.showQuickToast(this, R.string.camera_switch_dual_unsupported);
                return;
            }

            CameraType target = (current == CameraType.FRONT)
                    ? CameraType.BACK
                    : CameraType.FRONT;

            if (prefs.isRecordingInProgress()) {
                FLog.i(TAG, "Recording active, switching live " + current + " -> " + target);
                Intent switchIntent = new Intent(this, RecordingService.class);
                switchIntent.setAction(Constants.INTENT_ACTION_SWITCH_CAMERA);
                switchIntent.putExtra(
                        Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH,
                        target.name());
                startService(switchIntent);
            } else {
                FLog.i(TAG, "Idle, persisting camera selection " + current + " -> " + target);
                prefs.sharedPreferences
                        .edit()
                        .putString(Constants.PREF_CAMERA_SELECTION, target.name())
                        .apply();
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error switching camera via shortcut", e);
            Toast.makeText(this, R.string.camera_switch_failed, Toast.LENGTH_SHORT).show();
        } finally {
            // Stay entirely in the background: this activity exists only to
            // dispatch the switch, never to show UI.
            finish();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        finish();
    }
}
