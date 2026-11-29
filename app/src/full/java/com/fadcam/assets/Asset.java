package com.fadcam.assets;

import androidx.annotation.NonNull;

/**
 * A heavy payload that can live either inside the APK or in app-private storage.
 *
 * <p>Full builds only. Lite never compiles or references any of this.
 */
public enum Asset {

    /** Native OpenCV runtime, needed by MOG2 motion detection. */
    OPENCV("opencv", "OpenCV", "5.1.0", "Apache-2.0", true,
            "directions_walk", 0,
            "Learns what the background looks like frame by frame, then flags what changes. "
                    + "Far more reliable than comparing raw pixels, which trips on light and "
                    + "shadow.",
            "Motion Lab"),

    /** Native ffmpeg runtime, needed by Faditor, remux, repair and batch export. */
    FFMPEG("ffmpeg", "ffmpeg-kit", "6.0.2 LTS", "GPL-3.0", true,
            "movie_edit", com.fadcam.R.drawable.movie_edit_24px,
            "Reads and rewrites video files: cutting, re-encoding, merging and fixing "
                    + "container metadata.",
            "Faditor editor", "Records batch merge", "Video info", "Video player"),

    /** RF-DETR Nano detection graphs, needed by Motion Lab object detection. */
    MODELS("models", "RF-DETR Nano", "1.0", "Apache-2.0", true,
            "biotech", com.fadcam.R.drawable.biotech_24px,
            "Recognises people, vehicles and animals in a single frame and reports where they "
                    + "are, so recordings can react to what is in the scene.",
            "Motion Lab object filtering", "Digital Forensics");

    /** Stable key used in the manifest and on disk. */
    public final String id;
    /** Real project name, shown as the row title. */
    public final String title;
    /** Component version, shown beside the name. */
    public final String version;

    /**
     * The version as displayed, always prefixed with "v" so it reads as a version rather than
     * as part of the name. One place, so no surface can render it differently.
     */
    @NonNull
    public String displayVersion() {
        return "v" + version;
    }
    /** SPDX identifier, shown in the UI. */
    public final String license;
    /**
     * Material Icons ligature for this component, shared by every surface that shows it.
     *
     * <p>The download manager row, the status panel and the detail sheet must show the same
     * glyph, or a user cannot map a column to a row to a sheet. Keeping it on the enum makes
     * that impossible to get wrong.
     *
     * <p>A ligature rather than a drawable, deliberately: "directions_walk" already exists as
     * a ligature in the sidebar and has no drawable equivalent, while ffmpeg and models have
     * both. One representation for all three keeps every caller free of branches.
     */
    /** Material ligature, for surfaces that draw text on a canvas. Always present. */
    @androidx.annotation.NonNull
    public final String iconLigature;

    /**
     * Vector drawable, for ImageView surfaces. Zero when the component has no drawable and the
     * ligature must be used instead — OpenCV is in that position today.
     */
    @androidx.annotation.DrawableRes
    public final int iconRes;
    /** One sentence on what the component actually does for the user. */
    public final String purpose;
    /**
     * The FadCam features that stop working without this component, in the app's own wording.
     * Verified against the call sites, not guessed: see the classes named in each comment.
     */
    public final String[] usedBy;
    /**
     * True when the download is a single zip that must be unpacked.
     *
     * <p>Shared libraries compress by 50-63%, so they ship zipped. The detection models
     * are two graphs that only work together, so they ship as one zip: a user selecting
     * them has one file to obtain, and the registry can never see a half-installed set.
     * Zipping them gains almost nothing in size (~9.5%), which is the price of that
     * correctness.
     */
    public final boolean zipped;

    Asset(String id, String title, String version, String license, boolean zipped,
          String iconLigature, int iconRes, String purpose, String... usedBy) {
        this.id = id;
        this.title = title;
        this.version = version;
        this.license = license;
        this.zipped = zipped;
        this.iconLigature = iconLigature;
        this.iconRes = iconRes;
        this.purpose = purpose;
        this.usedBy = usedBy;
    }

    /** Returns the asset with this manifest id, or null when unknown. */
    public static Asset fromId(String id) {
        if (id == null) {
            return null;
        }
        for (Asset a : values()) {
            if (a.id.equals(id)) {
                return a;
            }
        }
        return null;
    }
}
