package com.fadcam.assets;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The one place that tells the UI when an asset's availability changed.
 *
 * <p>This exists because state is computed from disk on every read (see
 * {@link AssetState}) — which is correct, but means nothing re-reads it unless it is told to.
 * Before this class, four separate surfaces each guessed: the manager registered a listener
 * on the download service, the feature banners re-read only in {@code onResume}, and delete
 * notified nobody. So deleting ffmpeg left the Faditor banner hidden, and downloading an
 * engine only updated the one screen that happened to be listening.
 *
 * <p>Every mutation — download started, download finished, install, import, delete — calls
 * {@link #notifyChanged(Asset)}. Every surface that renders asset state registers here in
 * {@code onStart} and unregisters in {@code onStop}. The write and the read can be far apart
 * without either knowing about the other.
 *
 * <p>Callbacks are always delivered on the main thread, so listeners may touch views
 * directly. Registration is idempotent per listener instance.
 */
public final class AssetEvents {

    /** Called on the main thread whenever an asset became available or stopped being so. */
    public interface Listener {
        /** The asset's state or progress changed. Re-read it; do not assume which way. */
        void onAssetChanged(@NonNull Asset asset);

        /**
         * Progress for one asset, while it downloads. Optional: a listener that only shows
         * availability can ignore it.
         */
        default void onAssetProgress(@NonNull Asset asset, int percent) {
            // Optional.
        }
    }

    private static final CopyOnWriteArrayList<Listener> listeners =
            new CopyOnWriteArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AssetEvents() {
    }

    /** Registers a listener. Safe to call twice; the same instance is only added once. */
    public static void register(@NonNull Listener listener) {
        listeners.addIfAbsent(listener);
    }

    /** Unregisters. Safe to call for a listener that was never added. */
    public static void unregister(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    /**
     * Announces that this asset changed. Call after any mutation: install, import, delete,
     * download finished, download failed.
     *
     * <p>Listeners are notified even if they are not currently visible — they re-read state
     * and render nothing when off-screen, which is cheaper than tracking visibility twice.
     */
    public static void notifyChanged(@NonNull Asset asset) {
        if (listeners.isEmpty()) {
            return;
        }
        MAIN.post(() -> {
            for (Listener l : listeners) {
                try {
                    l.onAssetChanged(asset);
                } catch (RuntimeException e) {
                    // One broken listener must not stop the others from updating.
                    com.fadcam.FLog.w("AssetEvents",
                            "listener failed for " + asset.id + ": " + e.getMessage());
                }
            }
        });
    }

    /** Announces live download progress, on the main thread. */
    public static void notifyProgress(@NonNull Asset asset, int percent) {
        if (listeners.isEmpty()) {
            return;
        }
        MAIN.post(() -> {
            for (Listener l : listeners) {
                try {
                    l.onAssetProgress(asset, percent);
                } catch (RuntimeException e) {
                    com.fadcam.FLog.w("AssetEvents",
                            "progress listener failed for " + asset.id + ": " + e.getMessage());
                }
            }
        });
    }

    /**
     * Convenience for a listener that wants the current state of everything whenever any one
     * asset changes. Returns every asset's state, computed live.
     */
    @NonNull
    public static AssetState[] snapshot(@NonNull Context context) {
        AssetRegistry registry = AssetRegistry.get(context.getApplicationContext());
        Asset[] all = Asset.values();
        AssetState[] states = new AssetState[all.length];
        for (int i = 0; i < all.length; i++) {
            states[i] = registry.state(all[i]);
        }
        return states;
    }

    /** Test-only: drops every listener so one test cannot leak into the next. */
    static void clearForTesting() {
        listeners.clear();
    }

    /** Test-only: true when this listener is registered. */
    static boolean isRegisteredForTesting(@Nullable Listener listener) {
        return listener != null && listeners.contains(listener);
    }
}
