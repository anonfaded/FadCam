package com.fadcam.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.view.ContextThemeWrapper;

import com.fadcam.R;
import com.fadcam.theme.FadCamTheme;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/**
 * The viewfinder is intentionally neutral-dark in every application theme. These
 * checks inflate the real screen under all eight themes so a themed colour cannot
 * leak back into the camera chrome.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 31, qualifiers = "w411dp-h891dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class FullscreenPreviewThemeTest {

    private View inflate(Application app, FadCamTheme theme) {
        Context themed = new ContextThemeWrapper(app, theme.styleRes());
        return LayoutInflater.from(themed).inflate(
                R.layout.activity_fullscreen_preview, null, false);
    }

    @Test
    public void everyThemeKeepsTheViewfinderNeutralDark() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            View root = inflate(app, theme);
            assertNotNull("root must inflate for " + theme.id(), root);

            assertEquals("canvas must stay black for " + theme.id(), Color.BLACK,
                    ((ColorDrawable) root.getBackground()).getColor());

            TextView cameraInfo = root.findViewById(R.id.textCameraInfo);
            assertEquals("primary on-media ink for " + theme.id(), Color.WHITE,
                    cameraInfo.getCurrentTextColor());

            TextView focus = root.findViewById(R.id.ivToolFocus);
            assertEquals("tool ink must stay white for " + theme.id(), Color.WHITE,
                    focus.getCurrentTextColor());

            TextView immersive = root.findViewById(R.id.btnImmersive);
            assertEquals("immersive glyph must stay white for " + theme.id(), Color.WHITE,
                    immersive.getCurrentTextColor());

            assertNotNull("one stable shutter for " + theme.id(),
                    root.findViewById(R.id.btnShutter));
        }
    }
}
