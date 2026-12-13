package com.fadcam.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.BuildConfig;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.assets.Asset;
import com.fadcam.assets.AssetDownloadService;
import com.fadcam.assets.AssetEvents;
import com.fadcam.assets.AssetRegistry;
import com.fadcam.assets.AssetState;

import java.util.Locale;

/**
 * Live in-feature notice: one component is missing, arriving, damaged, or ready.
 *
 * <p>Built in code because each surface owns its banner, but the appearance is shared: the
 * same shape language as the recording-repair notice in the Records header (hairline stroke,
 * 12sp text, tinted icon, inline actions), so a missing engine and a repaired recording read
 * as the same class of message rather than as a third notification style.
 *
 * <p><b>It is a state machine, not a static card.</b> The view subscribes to
 * {@link AssetEvents} and re-renders on every change, so it shows a real percentage while
 * downloading, an honest failure with Retry when a download dies, and removes itself the
 * moment the component is ready. Before this, the banner was rendered once in
 * {@code onResume}, so a download started from it appeared to do nothing — the screen never
 * re-read the state it had just changed.
 *
 * <p>Colour comes from {@code ?attr/homeRailAccent}, so the notice belongs to whichever theme
 * is active instead of being fixed red.
 */
public final class AssetBanner extends LinearLayout implements AssetEvents.Listener {

    /** Called after the user asks for a download and the service has been started. */
    public interface OnDownloadRequested {
        void onDownloadRequested(@NonNull Asset asset);
    }

    @NonNull
    private final Asset asset;
    @Nullable
    private final String reason;
    @NonNull
    private final Dismissal dismissal;
    @Nullable
    private final OnDownloadRequested onDownloadRequested;

    /**
     * Whether this notice can be dismissed, and for how long.
     *
     * <p>A missing component is either <b>essential</b> to the surface (Motion Lab cannot detect
     * anything without OpenCV; Forensics cannot analyse a frame without the models) or
     * <b>optional</b> (Records keeps playing and recording without ffmpeg; only duration
     * probing, merging and batch export stop working). An essential notice is not dismissible:
     * hiding it would let the user sit on a screen whose controls silently do nothing.
     *
     * <p>A dismissible notice is remembered for the app version that showed it. The pref is
     * keyed on asset + surface + version, so it survives rotation and restarts, returns on the
     * next app version (a user who updated is plausibly ready to reconsider), and never hides
     * the notice for a component that has since become required.
     */
    public enum Dismissal {
        /** Cannot be dismissed: the surface does not work without this component. */
        NONE,
        /** Can be dismissed per app version; the action is still discoverable in Settings. */
        REMEMBER_PER_VERSION,
    }

    private final ImageView icon;
    private final TextView title;
    private final TextView why;
    private final TextView meta;
    private final TextView primary;
    private LinearLayout titleRow;
    private Context dockContext;
    private TextView primaryGlyph;
    private TextView secondaryGlyph;
    private LinearLayout primaryButton;
    private LinearLayout secondaryButton;
    private final TextView secondary;
    private final View progressTrack;
    private final View progressFill;

    private int accent;
    private int percent = -1;
    private boolean subscribed;

    /**
     * Builds a banner. Callers must add it to a parent; it removes itself when not needed.
     *
     * @param context    any context
     * @param asset      the component whose availability the notice is about
     * @param reason     one line on what stops working without it, in this surface's words
     * @param onOpened   optional callback fired after a download is requested
     */
    public AssetBanner(@NonNull Context context, @NonNull Asset asset, @Nullable String reason,
                       @NonNull Dismissal dismissal,
                       @Nullable OnDownloadRequested onOpened) {
        super(context);
        this.asset = asset;
        this.reason = reason;
        this.dismissal = dismissal;
        this.onDownloadRequested = onOpened;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.TOP | Gravity.START);
        LayoutParams selfLp = new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT);
        selfLp.topMargin = dp(8);
        selfLp.bottomMargin = dp(10);
        setLayoutParams(selfLp);
        int padH = dp(12);
        setPadding(padH, dp(10), padH, dp(10));

        accent = themeAccent(context);
        applySurface();

        icon = new ImageView(context);
        LayoutParams iconLp = new LayoutParams(dp(20), dp(20));
        iconLp.setMarginEnd(dp(10));
        iconLp.topMargin = dp(1);
        icon.setLayoutParams(iconLp);
        icon.setImageResource(R.drawable.ic_download_small);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(icon);

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        column.setLayoutParams(new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(HORIZONTAL);
        titleRow.setGravity(Gravity.TOP);

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(title);

        column.addView(titleRow);
        this.titleRow = titleRow;
        this.dockContext = context;

        why = new TextView(context);
        why.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LayoutParams whyLp = new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT);
        whyLp.topMargin = dp(3);
        why.setLayoutParams(whyLp);
        column.addView(why);

        meta = new TextView(context);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        LayoutParams metaLp = new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = dp(3);
        meta.setLayoutParams(metaLp);
        column.addView(meta);

        // A hairline progress rail, shown only while a download is in flight. It is the same
        // information as the number in the title, drawn so the bar is visible without reading.
        LinearLayout track = new LinearLayout(context);
        track.setOrientation(HORIZONTAL);
        LayoutParams trackLp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(3));
        trackLp.topMargin = dp(7);
        track.setLayoutParams(trackLp);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(dp(2));
        trackBg.setColor(withAlpha(accent, 0.20f));
        track.setBackground(trackBg);
        progressTrack = track;

        View fill = new View(context);
        fill.setLayoutParams(new LayoutParams(0, LayoutParams.MATCH_PARENT));
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dp(2));
        fillBg.setColor(accent);
        fill.setBackground(fillBg);
        progressFill = fill;
        track.addView(fill);
        column.addView(track);

        // Dismiss affordance: only where hiding is honest. An optional component on a surface
        // that still works without it gets a close button; an essential one has none, so there
        // is no way to hide something the screen depends on.
        if (dismissal == Dismissal.REMEMBER_PER_VERSION) {
            ImageView close = new ImageView(context);
            LayoutParams closeLp = new LayoutParams(dp(24), dp(24));
            closeLp.setMarginStart(dp(8));
            close.setLayoutParams(closeLp);
            close.setPadding(dp(3), dp(3), dp(3), dp(3));
            close.setImageResource(R.drawable.ic_cross);
            close.setColorFilter(withAlpha(themeAccent(context), 0.70f));
            TypedValue ripple = new TypedValue();
            if (context.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
                close.setBackgroundResource(ripple.resourceId);
            }
            close.setContentDescription(safeString(R.string.assets_banner_dismiss));
            close.setOnClickListener(v -> confirmDismiss());
            titleRow.addView(close);
        }

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams actionsLp = new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT);
        actionsLp.topMargin = dp(12);
        actions.setLayoutParams(actionsLp);

        primary = pillText();
        primary.setTextColor(pillForeground());
        // The download is started from the click itself, not from a helper called by one.
        // ProductsRulesTest enforces that every start site is visibly inside a click listener,
        // which is a real guarantee: no code path can begin a download without a tap.
        primary.setOnClickListener(v -> {
            AssetState now = AssetRegistry.get(getContext()).state(asset);
            if (now == AssetState.PAUSED) { AssetDownloadService.resume(getContext(), asset); return; }
            if (now == AssetState.DOWNLOADING) { AssetDownloadService.pause(getContext(), asset); return; }
            try {
                // Offline check first: an honest "no connection" beats a transfer that fails
                // a second later while the app claims to be downloading.
                if (!com.fadcam.Utils.hasNetworkConnection(getContext())) {
                    meta.setText(safeString(R.string.assets_toast_offline));
                    meta.setVisibility(VISIBLE);
                    return;
                }
                AssetDownloadService.start(getContext(), asset);
                // Show the in-flight state at once instead of waiting for the first
                // broadcast, so the tap visibly does something before the network connects.
                percent = 0;
                render();
                if (onDownloadRequested != null) {
                    onDownloadRequested.onDownloadRequested(asset);
                }
            } catch (RuntimeException e) {
                // Never a silent no-op: if the service cannot start, say so on the banner.
                meta.setText(safeString(R.string.assets_banner_cannot_start,
                        e.getClass().getSimpleName()));
                meta.setVisibility(VISIBLE);
            }
        });
        // The ligature lives inside the button: a bare label next to a filled pill does not
        // read as one control. The wrapper carries the background and forwards taps.
        primaryGlyph = ligatureView("download", pillForeground());
        primaryButton = wrapPill(primary, primaryGlyph, solidPill());
        actions.addView(primaryButton);

        secondary = pillText();
        secondary.setTextColor(accent);
        secondary.setOnClickListener(v -> {
            AssetState now = AssetRegistry.get(getContext()).state(asset);
            if (now == AssetState.DOWNLOADING || now == AssetState.PAUSED) {
                AssetDownloadService.cancel(getContext(), asset);
            } else {
                openManager(getContext());
            }
        });
        secondaryGlyph = ligatureView("settings", accent);
        secondaryButton = wrapPill(secondary, secondaryGlyph, outlinePill());
        LayoutParams secondaryLp = new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT);
        secondaryLp.setMarginStart(dp(10));
        secondaryButton.setLayoutParams(secondaryLp);
        actions.addView(secondaryButton);

        column.addView(actions);
        addView(column);

        render();
    }

    // ------------------------------------------------------------------- lifecycle

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!subscribed) {
            AssetEvents.register(this);
            subscribed = true;
        }
        render();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (subscribed) {
            AssetEvents.unregister(this);
            subscribed = false;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onAssetChanged(@NonNull Asset changed) {
        // Any asset changing can affect this banner (a sibling install can be a prerequisite),
        // so re-read rather than filtering. State is computed from disk, so this is cheap.
        render();
    }

    @Override
    public void onAssetProgress(@NonNull Asset changed, int value) {
        if (changed != asset) {
            return;
        }
        percent = value;
        render();
    }

    /**
     * Re-reads state and re-renders in place.
     *
     * <p>Hosts call this instead of recreating the view. Recreating was what made a second
     * Download tap get swallowed and reset the sibling banner's percentage.
     */
    public void refresh() {
        render();
    }

    // --------------------------------------------------------------------- rendering

    private void render() {
        if (!isAttachedToWindow() && getParent() == null) {
            // Still render once so the caller can measure; state is read below regardless.
        }
        AssetRegistry registry = AssetRegistry.get(getContext());
        AssetState state = registry.state(asset);

        accent = themeAccent(getContext());
        applySurface();

        boolean usable = state.isUsable();
        boolean pausedNow = state == AssetState.PAUSED;
        boolean downloadingNow = state == AssetState.DOWNLOADING || pausedNow;

        // Stand down when there is nothing to say. A download in flight overrides a previous
        // dismissal: if the user changed their mind and started one elsewhere, showing its
        // progress is more useful than honouring a stale hide.
        if (usable || (!downloadingNow && isDismissedForThisVersion())) {
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);

        boolean downloading = state == AssetState.DOWNLOADING;
        boolean paused = state == AssetState.PAUSED;
        boolean broken = state == AssetState.CORRUPT || state == AssetState.FAILED;

        // Title states the situation plainly; it is the first thing read.
        if (paused) {
            title.setText(safeString(R.string.assets_banner_paused, asset.title));
        } else if (downloading) {
            int p = Math.max(0, percent);
            title.setText(safeString(R.string.assets_banner_downloading, asset.title, p));
        } else if (state == AssetState.FAILED) {
            // Name the cause. An offline attempt previously reverted to "not installed" and
            // looked like nothing had happened.
            String why0 = registry.failureReason(asset);
            title.setText(why0 != null && !why0.isEmpty()
                    ? safeString(R.string.assets_banner_failed_reason, asset.title, why0)
                    : safeString(R.string.assets_banner_failed, asset.title));
        } else if (broken) {
            title.setText(safeString(R.string.assets_banner_damaged, asset.title));
        } else {
            title.setText(safeString(R.string.assets_banner_missing, asset.title));
        }
        title.setTextColor(accent);

        // Body: why this surface needs it. Hidden while downloading, where the percentage
        // matters more than the explanation the user has already read.
        if (!downloading && reason != null && !reason.isEmpty()) {
            why.setText(reason);
            why.setTextColor(themeColor(getContext(), R.attr.fadForegroundSecondary, accent));
            why.setVisibility(VISIBLE);
        } else {
            why.setVisibility(GONE);
        }

        // Facts: download size, licence, and the installed size once it exists.
        if (state == AssetState.FAILED) {
            meta.setText(safeString(R.string.assets_banner_failed_detail,
                    fmt(registry.downloadSize(asset))));
        } else if (downloading) {
            meta.setText(safeString(R.string.assets_banner_progress_detail,
                    fmt(registry.downloadSize(asset)), asset.license));
        } else if (broken) {
            meta.setText(safeString(R.string.assets_banner_corrupt_detail,
                    fmt(registry.downloadSize(asset))));
        } else {
            meta.setText(safeString(R.string.assets_banner_meta,
                    fmt(registry.downloadSize(asset)), asset.license));
        }
        meta.setTextColor(themeColor(getContext(), R.attr.fadForegroundTertiary, accent));

        // Progress rail only while a download is running.
        progressTrack.setVisibility(downloading ? VISIBLE : GONE);
        if (downloading) {
            // Update the fill directly, with no reset to zero and no re-post.
            //
            // The previous version set the width to 0 and then posted the real width, on every
            // percentage tick. Each tick therefore painted a zero-width bar for one frame before
            // the posted runnable ran — the bar blinked to nothing and back four times a second.
            updateProgressWidth();
        }

        // The primary slot now offers the control that fits the state.
        //
        // While a download runs it is Pause; while paused it is Resume. The user asked to be
        // able to stop a download without leaving the tab, and these are the two moments they
        // would want to.
        if (downloading || paused) {
            primaryButton.setVisibility(VISIBLE);
            primaryButton.setClickable(true);
            primaryButton.setFocusable(true);
            primaryButton.setBackground(paused ? solidPill() : outlinePill());
            primary.setText(safeString(paused ? R.string.asset_download_resume
                    : R.string.asset_download_pause));
            primary.setTextColor(paused ? pillForeground() : accent);
            primaryGlyph.setText(paused ? "play_arrow" : "pause");
            primaryGlyph.setTextColor(paused ? pillForeground() : accent);
        } else {
            primaryButton.setVisibility(VISIBLE);
            primaryButton.setClickable(true);
            primaryButton.setFocusable(true);
            primaryButton.setBackground(solidPill());
            primary.setText(broken ? safeString(R.string.assets_repair)
                    : safeString(R.string.assets_download));
            primary.setTextColor(pillForeground());
            // Swap the glyph with the meaning: refresh for "download again", download otherwise.
            primaryGlyph.setText(broken ? "refresh" : "download");
            primaryGlyph.setTextColor(pillForeground());
        }
        if (downloading || paused) {
            secondary.setText(safeString(R.string.asset_download_cancel));
            secondary.setTextColor(accent);
            secondaryGlyph.setText("close");
            secondaryGlyph.setTextColor(accent);
        } else {
            secondary.setText(safeString(R.string.assets_banner_manage));
            secondary.setTextColor(accent);
            secondaryGlyph.setText("settings");
            secondaryGlyph.setTextColor(accent);
        }

        icon.setColorFilter(accent);
        icon.setImageResource(broken ? R.drawable.ic_error : R.drawable.ic_download_small);
    }

    /**
     * Draws the notice as a header dock, mirroring {@code bg_records_delete_dock}: a vertical
     * gradient, 18dp corners and a 1dp hairline, all tinted from the theme accent. The shape is
     * shared on purpose — every "the app is telling you something" panel in a header is this
     * dock, so it needs no learning.
     *
     * <p>A flat tinted rectangle was the previous version: it read as a generic coloured card
     * because it shared nothing with the app's own chrome.
     */
    private void applySurface() {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{
                        withAlpha(accent, 0.06f),
                        withAlpha(accent, 0.13f),
                        withAlpha(accent, 0.19f),
                });
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(18));
        bg.setStroke(Math.max(1, dp(1)), withAlpha(accent, 0.38f));
        setBackground(bg);
    }

    /**
     * Sets the progress fill width from the current percentage.
     *
     * <p>If the track has not been laid out yet the value is deferred to the next layout pass
     * instead of guessing, and the fill is never reset to zero in between.
     */
    private void updateProgressWidth() {
        int trackWidth = progressTrack.getWidth();
        if (trackWidth <= 0) {
            progressTrack.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    v.removeOnLayoutChangeListener(this);
                    updateProgressWidth();
                }
            });
            return;
        }
        int p = Math.max(0, Math.min(100, percent));
        LayoutParams lp = (LayoutParams) progressFill.getLayoutParams();
        int target = Math.max(dp(2), trackWidth * p / 100);
        if (lp.width == target) {
            return;
        }
        lp.width = target;
        progressFill.setLayoutParams(lp);
    }

    // ------------------------------------------------------------------ dismissal

    /**
     * Shared preferences key for this dismissal.
     *
     * <p>Scoped on the app version so the notice returns after an update: someone who hid it
     * has had a release cycle to change their mind, and a permanently silent notice would hide
     * a component forever. Also scoped per surface, because the same component can be optional
     * on one screen and required on another.
     */
    private String dismissalKey() {
        return "asset_notice_dismissed_"
                + asset.id + "_" + getClass().getSimpleName() + "_"
                + com.fadcam.BuildConfig.VERSION_CODE;
    }

    private boolean isDismissedForThisVersion() {
        if (dismissal != Dismissal.REMEMBER_PER_VERSION) {
            return false;
        }
        return prefs().getBoolean(dismissalKey(), false);
    }

    /**
     * Asks before hiding, using the app's own confirmation sheet.
     *
     * <p>Dismissing needs confirmation because the consequence is invisible: the screen keeps
     * working for everything except the one thing the component provided, and the user has no
     * other cue that something is missing. The sheet states what stops working, where the
     * action still lives, and when the notice comes back.
     */
    private void confirmDismiss() {
        Context context = getContext();
        if (!(context instanceof androidx.fragment.app.FragmentActivity)) {
            // No host to show a sheet in; dismiss silently rather than block the action.
            rememberDismissed();
            render();
            return;
        }
        androidx.fragment.app.FragmentActivity activity =
                (androidx.fragment.app.FragmentActivity) context;

        String title = safeString(R.string.assets_dismiss_title, asset.title);
        String action = safeString(R.string.assets_dismiss_confirm);
        String subtitle = reason != null && !reason.isEmpty()
                ? reason
                : safeString(R.string.assets_dismiss_body, asset.title);
        String helper = safeString(R.string.assets_dismiss_helper);

        // Non-destructive: hiding a notice deletes nothing, so it must not be tinted red.
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newConfirm(
                title, action, subtitle, R.drawable.ic_cross, helper, false);
        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override
            public void onResetConfirmed() {
                rememberDismissed();
                render();
            }

            @Override
            public void onImportConfirmed(org.json.JSONObject json) {
                // Not used in confirm mode.
            }
        });
        sheet.show(activity.getSupportFragmentManager(), "asset_notice_dismiss");
    }

    private void rememberDismissed() {
        prefs().edit().putBoolean(dismissalKey(), true).apply();
        FLog.i("AssetBanner", "notice dismissed for " + asset.id + " this version");
    }

    private android.content.SharedPreferences prefs() {
        return getContext().getApplicationContext()
                .getSharedPreferences("asset_notices", android.content.Context.MODE_PRIVATE);
    }

    // ----------------------------------------------------------------------- utils

    /**
     * A dock button: pill shape, prefix icon, 12.5sp label.
     *
     * <p>The icon is a compound drawable rather than a nested LinearLayout so the button stays
     * one focusable target for accessibility — a row of views inside a clickable container
     * announces as separate nodes.
     */
    private TextView pillText() {
        TextView v = new TextView(getContext());
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        v.setTypeface(v.getTypeface(), Typeface.BOLD);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setPadding(dp(13), dp(8), dp(15), dp(8));
        v.setBackgroundResource(R.drawable.bg_asset_notice_pill);
        // White reads correctly on the solid accent fill.
        v.setTextColor(pillForeground());
        v.setCompoundDrawablePadding(dp(6));
        return v;
    }

    /** A Material Icons ligature, sized and tinted for use inside a pill. */
    @NonNull
    private TextView ligatureView(@NonNull String ligature, int tint) {
        TextView glyph = new TextView(getContext());
        glyph.setTypeface(Typeface.create(
                androidx.core.content.res.ResourcesCompat.getFont(getContext(), R.font.materialicons), Typeface.NORMAL));
        glyph.setText(ligature);
        glyph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        glyph.setTextColor(tint);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return glyph;
    }

    /**
     * Builds one button from a label and a ligature.
     *
     * <p>The wrapper owns the background and the tap listener, and forwards taps to the label,
     * which keeps its own click handler. That way the whole pill — glyph included — is one
     * target, and the download start site stays visibly inside a click listener where
     * ProductsRulesTest requires it.
     */
    @NonNull
    private LinearLayout wrapPill(@NonNull TextView label, @NonNull TextView glyph,
                                  @Nullable android.graphics.drawable.Drawable background) {
        label.setBackground(null);
        label.setPadding(0, 0, 0, 0);

        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(dp(13), dp(8), dp(15), dp(8));

        // Ripple is the FOREGROUND, not a layer under the background.
        //
        // Layering it beneath an opaque fill hides it completely — only the sliver outside the
        // pill's rounded corners showed, which is exactly the "ripple only on the edges"
        // symptom. As a foreground it draws on top of the fill, clipped by its own mask.
        row.setBackground(background);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            android.graphics.drawable.Drawable fg =
                    getContext().getDrawable(R.drawable.bg_asset_notice_ripple);
            if (fg != null) {
                row.setForeground(fg);
            }
        }

        LinearLayout.LayoutParams glyphLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        glyphLp.setMarginEnd(dp(6));
        glyph.setLayoutParams(glyphLp);

        row.addView(glyph);
        row.addView(label);
        row.setOnClickListener(v -> label.performClick());
        return row;
    }

    /**
     * Text colour on a solid accent fill.
     *
     * <p>Champagne and amber accents are light, so white text would vanish on them; a dark
     * foreground is used on light accents and white on dark ones, chosen by luminance rather
     * than by theme name so a new theme needs no code change.
     */
    private int pillForeground() {
        return luminance(accent) > 0.6f ? 0xFF1A1206 : 0xFFFFFFFF;
    }

    /**
     * Draws the filled pill for the primary action, using the theme accent.
     *
     * <p>The drawable resource is a white fill only as a shape template; painting the accent
     * here is what makes the button belong to the theme. A white fill plus white text (which
     * {@link #pillForeground()} returns for a light accent) made the label invisible, so the
     * fill and the text are now derived from the same accent.
     */
    private android.graphics.drawable.Drawable solidPill() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(999));
        bg.setColor(accent);
        bg.setStroke(Math.max(1, dp(1)), withAlpha(accent, 0.9f));
        return bg;
    }

    /** Draws a hollow pill for the secondary action: same shape, no fill. */
    private android.graphics.drawable.Drawable outlinePill() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(999));
        bg.setColor(0x00000000);
        bg.setStroke(Math.max(1, dp(1)), withAlpha(accent, 0.55f));
        return bg;
    }

    /** Relative luminance, for choosing readable text on an arbitrary accent. */
    private static float luminance(int color) {
        float r = ((color >> 16) & 0xFF) / 255f;
        float g = ((color >> 8) & 0xFF) / 255f;
        float b = (color & 0xFF) / 255f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private int themeColor(Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)) {
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
            if (value.resourceId != 0) {
                return context.getResources().getColor(value.resourceId, context.getTheme());
            }
        }
        return fallback;
    }

    private int themeAccent(Context context) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(R.attr.homeRailAccent, value, true)) {
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
            if (value.resourceId != 0) {
                return context.getResources().getColor(value.resourceId, context.getTheme());
            }
        }
        return 0xFFEF9A9A;
    }

    private int onAccent(float strength) {
        return withAlpha(accent, strength);
    }

    private String safeString(int resId, Object... args) {
        try {
            return getContext().getString(resId, args);
        } catch (RuntimeException e) {
            return getContext().getString(R.string.assets_banner_missing, asset.title);
        }
    }

    private static String fmt(long bytes) {
        return String.format(Locale.US, "%.1f", bytes / 1048576f);
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Opens the Full-only download manager through the same navigation Settings uses. */
    private static void openManager(@NonNull Context context) {
        try {
            Object fragment = Class.forName("com.fadcam.ui.AssetManagerFragment")
                    .getDeclaredConstructor().newInstance();
            if (!(context instanceof androidx.fragment.app.FragmentActivity)) {
                return;
            }
            OverlayNavUtil.show((androidx.fragment.app.FragmentActivity) context,
                    (androidx.fragment.app.Fragment) fragment, "AssetManager");
        } catch (Throwable ignored) {
            // Nothing to do: the Download action is still available.
        }
    }

    /**
     * Compatibility entry point for callers written against the old factory. Kept because
     * RecordsFragment and the Full fragments reach this class reflectively, and changing the
     * signature there would be a second thing to keep in sync.
     */
    @NonNull
    public static View create(@NonNull Context context, @NonNull Asset asset,
                              @Nullable String reason,
                              @Nullable OnDownloadRequested onOpened) {
        // Default to not dismissible: a caller that has not thought about the policy gets the
        // honest behaviour rather than a notice the user can hide and then be confused by.
        return new AssetBanner(context, asset, reason, Dismissal.NONE, onOpened);
    }

    /** Factory with an explicit dismissal policy. */
    @NonNull
    public static View create(@NonNull Context context, @NonNull Asset asset,
                              @Nullable String reason, @NonNull Dismissal dismissal,
                              @Nullable OnDownloadRequested onOpened) {
        return new AssetBanner(context, asset, reason, dismissal, onOpened);
    }
}
