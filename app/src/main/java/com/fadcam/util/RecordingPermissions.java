package com.fadcam.util;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Shared camera/microphone permission gate for recording entry points. */
public final class RecordingPermissions {

    private RecordingPermissions() {
    }

    public static boolean has(Context context) {
        if (context == null) return false;
        boolean camera = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        boolean audio = ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean storage = true;
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            storage = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return camera && audio && storage;
    }

    public static void showDialog(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.recording_permissions_required_title)
                .setMessage(R.string.recording_permissions_required_message)
                .setPositiveButton(R.string.recording_permissions_open_settings, (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    intent.setData(Uri.parse("package:" + activity.getPackageName()));
                    activity.startActivity(intent);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
