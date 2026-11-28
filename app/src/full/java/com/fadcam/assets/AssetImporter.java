package com.fadcam.assets;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Installs an asset the user supplied themselves, instead of downloading it.
 *
 * <p>Motivation: someone on a metered connection, offline, or with a mirror can put the same
 * file on the device and have it accepted. Nothing is trusted: every file is hashed and must
 * match the manifest entry bundled in the APK byte for byte. Files that merely have the right
 * name are rejected.
 *
 * <p>The import is <b>scoped to one asset</b>. A caller passes the asset it is importing into,
 * and a file that belongs to a different component is refused with a message naming that
 * component, rather than silently installing into the wrong place. This matters because the
 * picker is a system file browser: it has no idea which row the user tapped, so a user who taps
 * "Install from a file" on the OpenCV row can perfectly well select the detection models.
 *
 * <p>An asset is installed as a <b>whole set or not at all</b>. The models are two graphs that
 * only work together, and installing one left the registry reporting a damaged asset that
 * looked half-installed. Requiring the complete set in a single selection means a partial
 * state can never be created in the first place.
 */
public final class AssetImporter {

    private static final String TAG = "AssetImporter";
    /** Guard against copying an enormous file that cannot be a real asset. */
    private static final long MAX_IMPORT_BYTES = 512L * 1024 * 1024;
    /** An asset never has more entries than this; stops a whole-folder selection. */
    private static final int MAX_FILES = 16;

    /** What happened, for the UI to render a precise message. */
    public enum Outcome {
        /** Installed successfully. */
        INSTALLED,
        /** The bytes are genuine, but belong to a different component. */
        WRONG_ASSET,
        /** The bytes are genuine for this component, but not for this device's ABI. */
        WRONG_ABI,
        /** Nothing in the manifest has these bytes. */
        NO_MATCH,
        /** Some of the component's files are genuine, but the set is incomplete. */
        INCOMPLETE,
        /** The hash matches but installing failed. */
        INSTALL_FAILED,
        /** Could not read the selected file. */
        UNREADABLE,
        /** File is implausibly large. */
        TOO_LARGE,
        /** More files selected than any asset is made of. */
        TOO_MANY
    }

    /** Result of an import attempt. */
    public static final class Result {
        @NonNull
        public final Outcome outcome;
        /** The asset that was installed, or the one the files belong to. */
        @Nullable
        public final Asset asset;
        /** The asset the supplied files actually belong to, when that is not {@link #asset}. */
        @Nullable
        public final Asset actualAsset;
        /** The ABI of the file the user supplied, when it was recognised. */
        @Nullable
        public final String detectedAbi;
        /** File names still needed to complete the set, for {@link Outcome#INCOMPLETE}. */
        @NonNull
        public final List<String> missing;
        /** Extra detail for logs and the failure message. */
        @Nullable
        public final String detail;

        Result(@NonNull Outcome outcome, @Nullable Asset asset, @Nullable Asset actualAsset,
               @Nullable String detectedAbi, @NonNull List<String> missing,
               @Nullable String detail) {
            this.outcome = outcome;
            this.asset = asset;
            this.actualAsset = actualAsset;
            this.detectedAbi = detectedAbi;
            this.missing = missing;
            this.detail = detail;
        }
    }

    private AssetImporter() {
    }

    /**
     * Hashes the selected files and installs the given asset, if the selection is its whole set.
     *
     * <p>Runs on the calling thread and does file IO; call it from a background thread.
     *
     * @param asset   the component the user opened "Install from a file" on
     * @param sources what the system picker returned, in any order
     */
    @NonNull
    public static Result importFrom(@NonNull Context context, @NonNull Asset asset,
                                    @NonNull List<Uri> sources) {
        return importFrom(context, asset, sources, null, null);
    }

    /** Progress of a manual import, reported so the UI can show it. */
    public interface Progress {
        /** Hashing/copying: indeterminate, this is CPU and IO bound with no total known. */
        void onVerifying(@NonNull Asset asset);
        /** Writing files into place: also indeterminate, but a distinct step. */
        void onInstalling(@NonNull Asset asset);
    }

    /**
     * Imports with progress reporting.
     *
     * <p>A 48 MB model takes seconds to hash; doing that with no feedback looked like the app
     * had frozen, and the sheet stayed open the whole time. Callers now close their picker
     * immediately and let the shared progress surface report what is happening.
     */
    @NonNull
    public static Result importFrom(@NonNull Context context, @NonNull Asset asset,
                                    @NonNull List<Uri> sources,
                                    @Nullable Progress progress,
                                    @Nullable Runnable onStarted) {
        AssetRegistry registry0 = AssetRegistry.get(context.getApplicationContext());
        // Report the in-flight state through the same channel a download uses, so every
        // surface that already shows download progress shows this too.
        registry0.onDownloadStarted(asset);
        AssetEvents.notifyChanged(asset);
        if (onStarted != null) {
            onStarted.run();
        }
        try {
            return importFromInner(context, asset, sources, progress, registry0);
        } finally {
            registry0.onDownloadFinished(asset);
            AssetEvents.notifyChanged(asset);
        }
    }

    @NonNull
    private static Result importFromInner(@NonNull Context context, @NonNull Asset asset,
                                          @NonNull List<Uri> sources,
                                          @Nullable Progress progress,
                                          @NonNull AssetRegistry registry0) {
        if (sources.isEmpty()) {
            return fail(Outcome.UNREADABLE, asset, "nothing was selected");
        }
        if (sources.size() > MAX_FILES) {
            return fail(Outcome.TOO_MANY, asset, sources.size() + " files selected");
        }

        AssetRegistry registry = registry0;
        AssetManifest manifest = registry.manifest();
        if (manifest == null) {
            return fail(Outcome.NO_MATCH, asset, "manifest missing from the app");
        }
        AssetStore store = registry.store();
        if (progress != null) {
            progress.onVerifying(asset);
        }

        List<AssetManifest.Entry> required = registry.entriesFor(asset);
        if (required == null || required.isEmpty()) {
            return fail(Outcome.NO_MATCH, asset, "no manifest entries for " + asset.id);
        }

        // Staged copies, deleted in the finally block. Copying first matters because a
        // content:// Uri may be a stream that can only be read once, and the installer needs
        // the hash and the bytes.
        List<File> staged = new ArrayList<>();
        try {
            // Identify every selected file by hash, across the whole manifest. Identifying
            // globally is what lets us say "this is the ffmpeg package" instead of a useless
            // "no match" when the user picked the wrong row.
            Map<String, AssetManifest.Entry> matchedByName = new HashMap<>();
            Map<String, File> fileByEntry = new HashMap<>();
            Asset foreignOwner = null;
            AssetManifest.Entry foreignEntry = null;
            AssetManifest.Entry matchedAny = null;

            for (int i = 0; i < sources.size(); i++) {
                Uri uri = sources.get(i);
                File dest = new File(store.tmpDir(), "import.staged." + i);
                staged.add(dest);

                long copied = copy(context, uri, dest);
                if (copied <= 0L) {
                    return fail(Outcome.UNREADABLE, asset, "empty or unreadable file");
                }
                if (copied > MAX_IMPORT_BYTES) {
                    return fail(Outcome.TOO_LARGE, asset, copied + " bytes");
                }

                String hash = AssetStore.sha256(dest);
                FLog.i(TAG, "imported file " + copied + " bytes sha256=" + hash);

                AssetManifest.Entry entry = findByHash(manifest, hash, copied);
                if (entry == null) {
                    // Genuinely unknown bytes. Report by name so the message can name the file.
                    return fail(Outcome.NO_MATCH, asset,
                            "no manifest entry matches sha256 " + hash + " (" + copied
                                    + " bytes)");
                }

                matchedAny = entry;
                if (!entry.assetId.equals(asset.id)) {
                    // Real release file, wrong row. Remember the owner so the message can point
                    // at the right row instead of shrugging.
                    foreignOwner = Asset.fromId(entry.assetId);
                    foreignEntry = entry;
                    continue;
                }

                // Genuine and belongs to this component. Now check this device can run it: an
                // arm64 phone must not install an armeabi-v7a bundle.
                String deviceAbi = android.os.Build.SUPPORTED_ABIS[0];
                boolean abiOk = "universal".equals(entry.abi) || entry.abi.equals(deviceAbi);
                if (!abiOk) {
                    return new Result(Outcome.WRONG_ABI, asset, asset, entry.abi,
                            java.util.Collections.emptyList(),
                            "file is " + entry.abi + ", device is " + deviceAbi);
                }
                matchedByName.put(entry.file, entry);
                fileByEntry.put(entry.file, dest);
            }

            if (foreignOwner != null) {
                return new Result(Outcome.WRONG_ASSET, asset, foreignOwner,
                        foreignEntry == null ? null : foreignEntry.abi,
                        java.util.Collections.emptyList(),
                        "file belongs to " + foreignOwner.id);
            }
            if (matchedByName.isEmpty()) {
                return new Result(Outcome.NO_MATCH, asset, matchedAny == null
                        ? null : Asset.fromId(matchedAny.assetId), null,
                        java.util.Collections.emptyList(), "nothing matched " + asset.id);
            }

            // The set must be complete. Installing one graph of a two-graph model left a
            // directory behind that the registry then reported as damaged.
            List<String> missing = new ArrayList<>();
            for (AssetManifest.Entry entry : required) {
                if (!matchedByName.containsKey(entry.file)) {
                    missing.add(entry.file);
                }
            }
            if (!missing.isEmpty()) {
                return new Result(Outcome.INCOMPLETE, asset, null, null, missing,
                        "missing " + missing.size() + " of " + required.size());
            }

            // Order the files the way the manifest orders the entries, which installAll needs.
            List<File> ordered = new ArrayList<>(required.size());
            for (AssetManifest.Entry entry : required) {
                ordered.add(fileByEntry.get(entry.file));
            }

            if (progress != null) {
                progress.onInstalling(asset);
            }
            AssetInstaller.installAll(asset, store, required, ordered);
            registry.notifyAssetChanged(asset);
            return new Result(Outcome.INSTALLED, asset, null, required.get(0).abi,
                    java.util.Collections.emptyList(), required.size() + " file(s)");
        } catch (AssetException e) {
            return new Result(Outcome.INSTALL_FAILED, asset, null, null,
                    java.util.Collections.emptyList(), e.getMessage());
        } catch (Exception e) {
            FLog.e(TAG, "import failed", e);
            return new Result(Outcome.UNREADABLE, asset, null, null,
                    java.util.Collections.emptyList(), e.getMessage());
        } finally {
            for (File file : staged) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    /** Finds the manifest entry with these exact bytes, or null. */
    @Nullable
    private static AssetManifest.Entry findByHash(@NonNull AssetManifest manifest,
                                                  @NonNull String hash, long size) {
        for (Asset a : Asset.values()) {
            List<AssetManifest.Entry> entries = manifest.entries(a);
            if (entries == null) {
                continue;
            }
            for (AssetManifest.Entry e : entries) {
                if (e.size == size && e.sha256.equalsIgnoreCase(hash)) {
                    return e;
                }
            }
        }
        return null;
    }

    @NonNull
    private static Result fail(@NonNull Outcome outcome, @NonNull Asset asset,
                               @Nullable String detail) {
        return new Result(outcome, asset, null, null, java.util.Collections.emptyList(), detail);
    }

    /**
     * Copies one selected document into the scratch directory.
     *
     * @return bytes copied, or -1 when it is too large to be an asset
     */
    private static long copy(@NonNull Context context, @NonNull Uri source, @NonNull File target)
            throws java.io.IOException {
        File parent = target.getParentFile();
        if (parent != null) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            if (in == null) {
                return 0L;
            }
            long total = 0L;
            try (FileOutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[1 << 16];
                int read;
                while ((read = in.read(buf)) != -1) {
                    total += read;
                    if (total > MAX_IMPORT_BYTES) {
                        return -1L;
                    }
                    out.write(buf, 0, read);
                }
                out.getFD().sync();
            }
            return total;
        }
    }

    /**
     * Human-readable name of what the user should obtain, for the guidance text.
     * Example: {@code opencv-5.1.0-arm64-v8a.zip}.
     */
    @NonNull
    public static String expectedFileName(@NonNull Context context, @NonNull Asset asset) {
        AssetRegistry registry = AssetRegistry.get(context.getApplicationContext());
        List<AssetManifest.Entry> entries = registry.entriesFor(asset);
        if (entries == null || entries.isEmpty()) {
            return asset.title;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(entries.get(i).file);
        }
        return sb.toString();
    }

    /** Where the published files come from, shown to the user. */
    @NonNull
    public static String publishedUrl(@NonNull Context context) {
        AssetRegistry registry = AssetRegistry.get(context.getApplicationContext());
        AssetManifest m = registry.manifest();
        if (m == null) {
            return "https://github.com/fadsec-lab/fadcam-assets";
        }
        // Strip the tag path so the link opens the human-readable repo, not a raw download.
        String base = m.baseUrl();
        int idx = base.indexOf("/releases/");
        return idx > 0 ? base.substring(0, idx) : base;
    }

    /** Size in bytes of the file the user needs for this asset. */
    public static long expectedSize(@NonNull Context context, @NonNull Asset asset) {
        return AssetRegistry.get(context.getApplicationContext()).downloadSize(asset);
    }

    /** Formats a byte count for display. */
    @NonNull
    public static String mb(long bytes) {
        return String.format(Locale.US, "%.1f", bytes / 1048576.0);
    }
}
