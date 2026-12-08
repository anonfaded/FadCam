package com.fadcam.watermark;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.TimeZone;

/**
 * The wording and timezone formatting shared by every watermark surface.
 *
 * <p>Watermark text is produced in four places — {@link WatermarkManager} (camera + screen
 * recording video), {@code PhotoStorageHelper} (FadShot, selfie, dual-camera, FadRec
 * screenshots), {@code DigitalForensicsEventRecorder} (lab snapshots) and
 * {@code WatermarkSettingsFragment} (the live preview). Each used to carry its own copy of
 * the base wording and its own timezone formatter, so they could silently drift out of step
 * — and did: screen-recording photos once said "Captured by" instead of "Recorded by".
 *
 * <p>This class holds only the text. Rendering stays with {@link WatermarkLayout}, and the
 * settings preview keeps using a TextView, so nothing here constrains how a caller draws.
 */
public final class WatermarkText {

    private WatermarkText() {
    }

    /**
     * The base watermark line for a given recording mode.
     *
     * <p>Screen recording says "Recorded by" with the FadRec mark; everything else says
     * "Captured by" with the FadCam wordmark.
     *
     * @param screenRecording true for FadRec wording and mark
     * @param brandToken      the token to embed after "by" — callers pass the token their
     *                        renderer understands, or the plain name when tokens are not
     *                        supported (the settings preview uses {@code [ICON]} markers)
     */
    @NonNull
    public static String brandedBy(boolean screenRecording, @NonNull String brandToken) {
        return (screenRecording ? "Recorded by " : "Captured by ") + brandToken;
    }

    /**
     * The same wording but as plain text with no mark, for renderers that cannot inline an
     * icon.
     */
    @NonNull
    public static String brandedByPlain(boolean screenRecording) {
        return screenRecording ? "Recorded by FadRec" : "Captured by FadCam";
    }

    /**
     * The base line for the selected watermark option.
     *
     * @param option          one of "timestamp_fadcam", "badge_fadcam", "timestamp",
     *                        "no_watermark" or anything else (treated as the plain default)
     * @param screenRecording true for FadRec wording
     * @param brandToken      token embedded after "by"
     * @param timestamp       the already-formatted timestamp
     * @param timezoneSuffix  already-formatted suffix including its leading space, or ""
     */
    @NonNull
    public static String baseLine(@Nullable String option,
                                  boolean screenRecording,
                                  @NonNull String brandToken,
                                  @NonNull String timestamp,
                                  @NonNull String timezoneSuffix) {
        if ("no_watermark".equals(option)) {
            return "";
        }
        switch (option) {
            case "badge_fadcam":
                return brandedBy(screenRecording, brandToken);
            case "timestamp":
                return timestamp + timezoneSuffix;
            case "timestamp_fadcam":
                return brandedBy(screenRecording, brandToken) + " - " + timestamp + timezoneSuffix;
            default:
                return brandedByPlain(screenRecording) + " - " + timestamp + timezoneSuffix;
        }
    }

    /**
     * Formats an offset like {@code GMT+5} or {@code GMT+5:30}, optionally appending the
     * zone id.
     *
     * @param includeZoneName append " (Europe/Paris)" when true
     * @return the label with no leading space
     */
    @NonNull
    public static String timezoneLabel(@NonNull TimeZone tz, long atEpochMs,
                                       boolean includeZoneName) {
        int offsetMs = tz.getOffset(atEpochMs);
        int totalMinutes = offsetMs / 60000;
        int hours = totalMinutes / 60;
        int minutes = Math.abs(totalMinutes % 60);
        String sign = offsetMs >= 0 ? "+" : "";
        String gmt = (minutes == 0)
                ? "GMT" + sign + hours
                : "GMT" + sign + hours + ":" + String.format(Locale.US, "%02d", minutes);
        if (includeZoneName) {
            gmt += " (" + tz.getID() + ")";
        }
        return gmt;
    }

    /**
     * Convenience overload using the current instant.
     *
     * @return the suffix including its leading space, or "" when disabled
     */
    @NonNull
    public static String timezoneSuffix(boolean enabled, @Nullable String format) {
        if (!enabled) {
            return "";
        }
        TimeZone tz = TimeZone.getDefault();
        return " " + timezoneLabel(tz, System.currentTimeMillis(), "gmt_name".equals(format));
    }
}
