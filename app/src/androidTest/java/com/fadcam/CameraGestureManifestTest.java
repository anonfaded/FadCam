package com.fadcam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class CameraGestureManifestTest {
    @Test
    public void resolvesBothSystemCameraActions() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertCameraHandler(context, MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        assertCameraHandler(context, MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE);
    }

    private void assertCameraHandler(Context context, String action) {
        Intent intent = new Intent(action).setPackage(context.getPackageName());
        List<ResolveInfo> handlers = context.getPackageManager()
                .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        assertEquals(1, handlers.size());
        assertEquals(CameraGestureActivity.class.getName(), handlers.get(0).activityInfo.name);
        assertTrue(handlers.get(0).activityInfo.exported);
    }
}
