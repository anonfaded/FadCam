package com.fadcam.assets;

/**
 * Live state of one {@link Asset}.
 *
 * <p>State is computed on every read by {@link AssetRegistry}. Nothing caches a
 * boolean, so a file the user deletes in a file manager, or an OS cleaner removes,
 * shows up as {@link #MISSING} immediately instead of leaving a stale "Ready" row.
 */
public enum AssetState {

    /** Present inside the APK. Legacy builds keep working with no download. */
    BUNDLED,

    /** Installed in app storage, every file present, hash verified at install time. */
    READY,

    /** Not installed. A download is needed before the feature can run. */
    MISSING,

    /** A download is in flight. */
    DOWNLOADING,

    /**
     * A download the user paused. Distinct from MISSING because the partial file is still on
     * disk and the notice must offer Resume rather than Download.
     */
    PAUSED,

    /** Installed, but a file is missing or its size no longer matches. */
    CORRUPT,

    /** A download or install failed. Reason is surfaced separately. */
    FAILED,

    /** Installed, but the bundled manifest expects a newer asset set. */
    OUTDATED;

    /**
     * True when the asset can be used right now without a download.
     *
     * <p>This is the <b>only</b> definition of "available" in the app. Every surface — the
     * manager row, the in-feature notice, the status field, {@code AssetRegistry.isUsable} —
     * asks this, so a bundled build and a downloaded build cannot disagree about whether a
     * feature works. An earlier status view compared against {@code READY} directly and
     * therefore drew a bundled engine as missing while its row said "included in the app".
     */
    public boolean isUsable() {
        return this == BUNDLED || this == READY;
    }

    /** True when the component is present but arrived with the APK rather than by download. */
    public boolean isBundled() {
        return this == BUNDLED;
    }

    /** True when the user can retry or repair from this state. */
    public boolean needsDownload() {
        return this == MISSING || this == CORRUPT || this == FAILED || this == OUTDATED
                || this == PAUSED;
    }
}
