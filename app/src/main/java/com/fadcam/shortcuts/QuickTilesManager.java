package com.fadcam.shortcuts;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.io.File;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Describes the Quick Settings tiles bundled with FadCam and applies the same
 * label/icon customization that app shortcuts support (via ShortcutsPreferences).
 */
public final class QuickTilesManager {

    public static final String ID_RECORDING_TILE = "qs_recording_tile";
    public static final String ID_SCREEN_RECORDING_TILE = "qs_screen_recording_tile";

    private static final String CLASS_RECORDING_TILE =
            "com.fadcam.services.RecordingTileService";
    private static final String CLASS_SCREEN_RECORDING_TILE =
            "com.fadcam.fadrec.services.ScreenRecordingTileService";

    /** Mirrors StatusBarManager TILE_ADD_REQUEST_RESULT_* values. */
    public static final int RESULT_TILE_NOT_ADDED = 0;
    public static final int RESULT_TILE_ALREADY_ADDED = 1;
    public static final int RESULT_TILE_ADDED = 2;
    public static final int ERROR_BASE = 1000;
    public static final int ERROR_NO_SERVICE = 1005;

    private QuickTilesManager() {
    }

    public static ComponentName componentFor(@NonNull Context context, @NonNull String tileId) {
        String className = ID_SCREEN_RECORDING_TILE.equals(tileId)
                ? CLASS_SCREEN_RECORDING_TILE
                : CLASS_RECORDING_TILE;
        return new ComponentName(context.getPackageName(), className);
    }

    public static boolean isAvailable(@NonNull Context context, @NonNull String tileId) {
        try {
            return context.getPackageManager().getServiceInfo(
                    componentFor(context, tileId), 0) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    public static String getCustomLabel(@NonNull Context context, @NonNull String tileId) {
        return new ShortcutsPreferences(context).getCustomLabel(tileId);
    }

    /** Null = service default, "" = explicitly hidden, otherwise custom subtitle text. */
    @Nullable
    public static String getCustomSubtitle(@NonNull Context context, @NonNull String tileId) {
        return new ShortcutsPreferences(context).getCustomSubtitle(tileId);
    }

    public static void setCustomSubtitle(@NonNull Context context, @NonNull String tileId,
                                         @NonNull String subtitle) {
        new ShortcutsPreferences(context).setCustomSubtitle(tileId, subtitle);
        requestTileRefresh(context, tileId);
    }

    public static void clearCustomSubtitle(@NonNull Context context, @NonNull String tileId) {
        new ShortcutsPreferences(context).clearCustomSubtitle(tileId);
        requestTileRefresh(context, tileId);
    }

    /**
     * Applies the user's optional tile subtitle (Android 10+) without ever passing an empty
     * CharSequence: hidden subtitles are cleared with setSubtitle(null) so SystemUI removes
     * the subtitle row entirely instead of reserving a blank line.
     */
    public static void applyTileSubtitle(@NonNull Context context, @Nullable Tile tile,
                                         @NonNull String tileId,
                                         @Nullable CharSequence defaultSubtitle) {
        if (tile == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        String custom = getCustomSubtitle(context, tileId);
        if (custom != null) {
            tile.setSubtitle(custom.isEmpty() ? null : custom);
        } else {
            tile.setSubtitle(defaultSubtitle);
        }
    }

    @NonNull
    public static CharSequence resolveLabel(@NonNull Context context, @NonNull String tileId,
                                            @NonNull CharSequence defaultLabel) {
        String custom = getCustomLabel(context, tileId);
        return custom != null && !custom.isEmpty() ? custom : defaultLabel;
    }

    @NonNull
    public static Icon resolveIcon(@NonNull Context context, @NonNull String tileId,
                                   @DrawableRes int defaultIcon) {
        ShortcutsPreferences prefs = new ShortcutsPreferences(context);
        int resId = prefs.getCustomIconRes(tileId);
        if (resId != 0) {
            try {
                return Icon.createWithResource(context, resId);
            } catch (Throwable ignored) {
            }
        }
        String path = prefs.getCustomIconPath(tileId);
        if (path != null) {
            File file = new File(path);
            if (file.exists()) {
                Bitmap bmp = BitmapFactory.decodeFile(path);
                if (bmp != null) {
                    try {
                        return Icon.createWithBitmap(bmp);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return Icon.createWithResource(context, defaultIcon);
    }

    public static void applyTileAppearance(@NonNull Context context, @Nullable Tile tile,
                                           @NonNull String tileId,
                                           @NonNull CharSequence defaultLabel,
                                           @DrawableRes int defaultIcon) {
        if (tile == null) return;
        tile.setLabel(resolveLabel(context, tileId, defaultLabel));
        applyTileIcon(context, tile, tileId, defaultIcon);
    }

    public static void applyTileIcon(@NonNull Context context, @Nullable Tile tile,
                                     @NonNull String tileId, @DrawableRes int defaultIcon) {
        if (tile == null) return;
        tile.setIcon(resolveIcon(context, tileId, defaultIcon));
    }

    public static void setCustomLabel(@NonNull Context context, @NonNull String tileId,
                                      @Nullable String label) {
        new ShortcutsPreferences(context).setCustomLabel(tileId, label);
        requestTileRefresh(context, tileId);
    }

    public static boolean setCustomIconFromResId(@NonNull Context context, @NonNull String tileId,
                                                 @DrawableRes int resId) {
        try {
            new ShortcutsPreferences(context).setCustomIconRes(tileId, resId);
            requestTileRefresh(context, tileId);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean setCustomIconFromUri(@NonNull Context context, @NonNull String tileId,
                                               @NonNull Uri uri) {
        String path = new ShortcutsPreferences(context).setCustomIconFromUri(tileId, uri);
        if (path == null) return false;
        requestTileRefresh(context, tileId);
        return true;
    }

    public static void reset(@NonNull Context context, @NonNull String tileId) {
        new ShortcutsPreferences(context).reset(tileId);
        requestTileRefresh(context, tileId);
    }

    public static void requestTileRefresh(@NonNull Context context, @NonNull String tileId) {
        if (!isAvailable(context, tileId)) return;
        try {
            TileService.requestListeningState(context, componentFor(context, tileId));
        } catch (Throwable ignored) {
        }
    }

    public static boolean canRequestAddTile() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    /**
     * Android 7-12 has no public tile placement API. The next best thing is to expand
     * Quick Settings directly so the user only has to tap Edit and drag the tile in.
     * Returns true when the status bar accepted the expand request.
     */
    public static boolean openQuickSettingsPanel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return false;
        try {
            Object service = context.getSystemService(Context.STATUS_BAR_SERVICE);
            if (service == null) return false;
            try {
                Method expand = service.getClass().getMethod("expandSettingsPanel");
                expand.invoke(service);
                return true;
            } catch (Throwable ignored) {
            }
            try {
                Method expand = service.getClass().getMethod("expandNotificationsPanel");
                expand.invoke(service);
                return true;
            } catch (Throwable ignored) {
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Asks the system to offer adding this tile to Quick Settings (Android 13+).
     * The callback receives one of the RESULT_* or ERROR_BASE+ values above.
     * See https://developer.android.com/develop/ui/views/quicksettings-tiles
     */
    public static void requestAddTile(@NonNull Activity activity, @NonNull String tileId,
                                      @NonNull CharSequence label, @DrawableRes int defaultIcon,
                                      @Nullable Consumer<Integer> callback) {
        if (!canRequestAddTile()) {
            if (callback != null) callback.accept(ERROR_NO_SERVICE);
            return;
        }
        requestAddTileApi33(activity, tileId, label, defaultIcon, callback);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static void requestAddTileApi33(@NonNull Activity activity, @NonNull String tileId,
                                            @NonNull CharSequence label,
                                            @DrawableRes int defaultIcon,
                                            @Nullable Consumer<Integer> callback) {
        try {
            StatusBarManager manager = activity.getSystemService(StatusBarManager.class);
            if (manager == null) {
                if (callback != null) callback.accept(ERROR_NO_SERVICE);
                return;
            }
            Icon icon = resolveIcon(activity, tileId, defaultIcon);
            Consumer<Integer> resultCallback = callback != null ? callback : r -> { };
            manager.requestAddTileService(componentFor(activity, tileId), label, icon,
                    activity.getMainExecutor(), resultCallback);
        } catch (Throwable ignored) {
            if (callback != null) callback.accept(ERROR_NO_SERVICE);
        }
    }
}
