package com.fadcam.utils;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class PhotoStorageHelper {
    private static final String TAG = "PhotoStorageHelper";
    private static final int JPEG_QUALITY = 88;

    public enum ShotSource {
        BACK,
        SELFIE,
        FADREC
    }

    private PhotoStorageHelper() {
    }

    @Nullable
    public static Uri saveJpegBitmap(
            @NonNull Context context,
            @NonNull Bitmap bitmap
    ) {
        return saveJpegBitmap(context, bitmap, false, ShotSource.BACK);
    }

    @Nullable
    public static Uri saveJpegBitmap(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            boolean applyWatermarkFromPreferences
    ) {
        return saveJpegBitmap(context, bitmap, applyWatermarkFromPreferences, ShotSource.BACK);
    }

    @Nullable
    public static Uri saveJpegBitmap(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            boolean applyWatermarkFromPreferences,
            @NonNull ShotSource shotSource
    ) {
        return saveJpegBitmap(context, bitmap, applyWatermarkFromPreferences, shotSource, null);
    }

    @Nullable
    public static Uri saveJpegBitmap(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            boolean applyWatermarkFromPreferences,
            @NonNull ShotSource shotSource,
            @Nullable String extraWatermarkData
    ) {
        String fileName = buildShotFileName(shotSource);
        FLog.d(TAG, "saveJpegBitmap: source=" + shotSource + ", fileName=" + fileName
                + ", applyWatermark=" + applyWatermarkFromPreferences);

        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(context);
        Bitmap prepared = prepareBitmapForSave(context, bitmap, prefs, applyWatermarkFromPreferences,
                shotSource, extraWatermarkData);
        if (prepared == null) {
            return null;
        }
        String customTreeUri = prefs != null ? prefs.getCustomStorageUri() : null;

        Uri result = null;
        if (customTreeUri != null && !customTreeUri.trim().isEmpty()) {
            FLog.d(TAG, "saveJpegBitmap: attempting SAF save. treeUri=" + customTreeUri);
            Uri safUri = saveToSaf(context, customTreeUri, fileName, prepared, shotSource);
            if (safUri != null) {
                FLog.d(TAG, "saveJpegBitmap: saved via SAF uri=" + safUri);
                result = safUri;
            } else {
                FLog.w(TAG, "saveJpegBitmap: SAF save failed, falling back to internal.");
            }
        }
        if (result == null) {
            result = saveToInternal(context, fileName, prepared, shotSource);
            FLog.d(TAG, "saveJpegBitmap: internal save result uri=" + result);
        }
        if (prepared != bitmap && !prepared.isRecycled()) {
            prepared.recycle();
        }
        return result;
    }

    @Nullable
    private static Uri saveToInternal(
            @NonNull Context context,
            @NonNull String fileName,
            @NonNull Bitmap bitmap,
            @NonNull ShotSource shotSource
    ) {
        File shotDir = RecordingStoragePaths.getInternalShotSourceDir(
                context,
                toStorageShotSource(shotSource),
                true);
        if (shotDir == null) {
            FLog.e(TAG, "saveToInternal: shotDir is null for source=" + shotSource);
            return null;
        }
        File outputFile = new File(shotDir, fileName);
        FLog.d(TAG, "saveToInternal: outputPath=" + outputFile.getAbsolutePath());
        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            boolean ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos);
            if (!ok) {
                FLog.e(TAG, "saveToInternal: bitmap.compress returned false");
                return null;
            }
            fos.flush();
            return Uri.fromFile(outputFile);
        } catch (Exception e) {
            FLog.e(TAG, "saveToInternal: exception", e);
            return null;
        }
    }

    @Nullable
    private static Uri saveToSaf(
            @NonNull Context context,
            @NonNull String customTreeUri,
            @NonNull String fileName,
            @NonNull Bitmap bitmap,
            @NonNull ShotSource shotSource
    ) {
        DocumentFile shotDir = RecordingStoragePaths.getSafShotSourceDir(
                context,
                customTreeUri,
                toStorageShotSource(shotSource),
                true);
        if (shotDir == null || !shotDir.canWrite()) {
            FLog.e(TAG, "saveToSaf: shotDir unavailable or not writable. source=" + shotSource
                    + ", treeUri=" + customTreeUri);
            return null;
        }

        DocumentFile doc = shotDir.createFile("image/jpeg", fileName);
        if (doc == null) {
            FLog.e(TAG, "saveToSaf: createFile returned null for fileName=" + fileName);
            return null;
        }
        try (OutputStream os = context.getContentResolver().openOutputStream(doc.getUri(), "w")) {
            if (os == null) {
                FLog.e(TAG, "saveToSaf: openOutputStream returned null uri=" + doc.getUri());
                return null;
            }
            boolean ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, os);
            if (!ok) {
                FLog.e(TAG, "saveToSaf: bitmap.compress returned false");
                return null;
            }
            os.flush();
            FLog.d(TAG, "saveToSaf: saved uri=" + doc.getUri());
            return doc.getUri();
        } catch (Exception e) {
            FLog.e(TAG, "saveToSaf: exception", e);
            return null;
        }
    }

    @NonNull
    private static String buildShotFileName(@NonNull ShotSource shotSource) {
        return Constants.RECORDING_FILE_PREFIX_FADSHOT
                + shotSourceLabel(shotSource)
                + "_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                + "."
                + Constants.RECORDING_IMAGE_EXTENSION;
    }

    @NonNull
    private static String shotSourceLabel(@NonNull ShotSource shotSource) {
        switch (shotSource) {
            case SELFIE:
                return "Selfie";
            case FADREC:
                return "FadRec";
            case BACK:
            default:
                return "Back";
        }
    }

    @NonNull
    private static RecordingStoragePaths.ShotSource toStorageShotSource(@NonNull ShotSource shotSource) {
        switch (shotSource) {
            case SELFIE:
                return RecordingStoragePaths.ShotSource.SELFIE;
            case FADREC:
                return RecordingStoragePaths.ShotSource.FADREC;
            case BACK:
            default:
                return RecordingStoragePaths.ShotSource.BACK;
        }
    }

    @Nullable
    private static Bitmap prepareBitmapForSave(
            @NonNull Context context,
            @NonNull Bitmap source,
            @Nullable SharedPreferencesManager prefs,
            boolean applyWatermarkFromPreferences
    ) {
        return prepareBitmapForSave(context, source, prefs, applyWatermarkFromPreferences, null);
    }

    @Nullable
    private static Bitmap prepareBitmapForSave(
            @NonNull Context context,
            @NonNull Bitmap source,
            @Nullable SharedPreferencesManager prefs,
            boolean applyWatermarkFromPreferences,
            @Nullable String extraWatermarkData
    ) {
        return prepareBitmapForSave(context, source, prefs, applyWatermarkFromPreferences,
                ShotSource.BACK, extraWatermarkData);
    }

    @Nullable
    private static Bitmap prepareBitmapForSave(
            @NonNull Context context,
            @NonNull Bitmap source,
            @Nullable SharedPreferencesManager prefs,
            boolean applyWatermarkFromPreferences,
            @NonNull ShotSource shotSource,
            @Nullable String extraWatermarkData
    ) {
        Bitmap working = source;
        if (applyWatermarkFromPreferences) {
            String watermarkText = buildWatermarkText(prefs, shotSource, extraWatermarkData);
            if (!watermarkText.isEmpty()) {
                Bitmap watermarked = applyWatermark(context, working, watermarkText);
                if (watermarked != null) {
                    if (working != source && !working.isRecycled()) {
                        working.recycle();
                    }
                    working = watermarked;
                }
            }
        }
        return working;
    }

    private static String buildWatermarkText(@Nullable SharedPreferencesManager prefs,
                                             @NonNull ShotSource shotSource,
                                             @Nullable String extraWatermarkData) {
        if (prefs == null) {
            return "";
        }
        // FadRec owns a separate watermark preference set. A screen capture is a FadRec
        // artefact, so it must read THAT set (and carry FadRec wording), not the camera one.
        boolean isScreenRecordingShot = shotSource == ShotSource.FADREC;
        com.fadcam.watermark.WatermarkPrefs wmPrefs = isScreenRecordingShot
                ? com.fadcam.watermark.WatermarkPrefs.forScreenRecording(prefs)
                : com.fadcam.watermark.WatermarkPrefs.forCamera(prefs);
        String option = wmPrefs.getWatermarkOption();
        if ("no_watermark".equals(option)) {
            return "";
        }
        String timestamp = com.fadcam.watermark.WatermarkTimestamp.now(
                wmPrefs.isDayEnabled());

        String custom = wmPrefs.getCustomText();
        String customLine = (custom != null && !custom.trim().isEmpty()) ? ("\n" + custom.trim()) : "";

        // Shared wording: screen captures say "Recorded by" with the FadRec mark, camera
        // shots say "Captured by" with the FadCam wordmark — identical to video.
        String brandToken = isScreenRecordingShot
                ? com.fadcam.watermark.WatermarkLayout.TOKEN_ICON
                : com.fadcam.watermark.WatermarkLayout.TOKEN_BRAND;
        String base = com.fadcam.watermark.WatermarkText.baseLine(
                option,
                isScreenRecordingShot,
                brandToken,
                timestamp,
                com.fadcam.watermark.WatermarkText.timezoneSuffix(
                        wmPrefs.isTimezoneEnabled(), wmPrefs.getTimezoneFormat()));

        // Append the live location/sensor block exactly the way the video pipeline does:
        // location first, then the user's custom line. WatermarkManager emits the block with
        // its own leading "\n" on every line, so it is concatenated directly — the old code
        // added "\n\n" and put the custom line before the block, which produced a blank line
        // under "Captured by …" that the recording never has.
        if (extraWatermarkData != null && !extraWatermarkData.isEmpty()) {
            base += extraWatermarkData.startsWith("\n")
                    ? extraWatermarkData
                    : "\n" + extraWatermarkData;
        }
        base += customLine;

        return base;
    }

    @Nullable
    private static Bitmap applyWatermark(@NonNull Context context, @NonNull Bitmap source, @NonNull String text) {
        try {
            // Render through the SAME layout engine the video pipeline uses, so a FadShot,
            // a selfie, a dual-camera still and a recorded frame all share one typeface,
            // one wrap budget and one inline-icon treatment. The previous bespoke painter
            // here sized text from the photo's short side and never wrapped, so a long
            // address ran off the edge and looked nothing like the video watermark.
            com.fadcam.watermark.WatermarkLayout layout =
                    new com.fadcam.watermark.WatermarkLayout(context);
            int refWidth = Math.min(source.getWidth(), source.getHeight());
            Bitmap stamp = layout.render(text, refWidth);
            if (stamp == null) {
                return null;
            }

            Bitmap result = source.copy(Bitmap.Config.ARGB_8888, true);
            Canvas canvas = new Canvas(result);
            // The stamp already carries its own padding on every side, so it is drawn flush
            // with the corner — adding padding again would double the inset and push the
            // watermark noticeably away from the edge compared with the video.
            canvas.drawBitmap(stamp, 0f, 0f, null);
            layout.release();
            return result;
        } catch (Exception e) {
            com.fadcam.FLog.w("PhotoStorageHelper", "applyWatermark failed", e);
            return null;
        }
    }
}