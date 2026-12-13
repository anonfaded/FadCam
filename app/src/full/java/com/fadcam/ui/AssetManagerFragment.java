package com.fadcam.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.assets.Asset;
import com.fadcam.assets.AssetDownloadService;
import com.fadcam.assets.AssetException;
import com.fadcam.assets.AssetImporter;
import com.fadcam.assets.AssetRegistry;
import com.fadcam.assets.AssetState;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Download manager for the optional engines and models.
 *
 * <p>The list is deliberately spare: icon, name, version and size, and a state label. All the
 * explanation, the licence, the fingerprint and the actions live in {@link AssetDetailSheet},
 * so the list stays scannable instead of turning into a wall of text.
 *
 * <p>Full builds only.
 */
public class AssetManagerFragment extends BaseFragment
        implements com.fadcam.assets.AssetEvents.Listener, AssetDetailSheet.Host {

    private static final String TAG = "AssetManager";

    @Nullable
    private LinearLayout rowsContainer;
    @Nullable
    private TextView totalLabel;

    /** Live download percentage per asset, cleared once it settles. */
    private final Map<Asset, Integer> progress = new ConcurrentHashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_asset_manager, container, false);
        rowsContainer = view.findViewById(R.id.asset_rows);
        totalLabel = view.findViewById(R.id.asset_total);

        TextView intro = view.findViewById(R.id.assets_intro);
        if (intro != null) {
            renderLinkedText(intro, getString(R.string.assets_intro));
        }
        View back = view.findViewById(R.id.back_button);
        if (back != null) {
            back.setOnClickListener(v -> OverlayNavUtil.dismissWithBackFeedback(getActivity(), v));
        }
        View source = view.findViewById(R.id.row_asset_source);
        if (source != null) {
            source.setOnClickListener(v -> openPublishedPage());
        }
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        // Registered for the lifetime of the view, so a download started from any other
        // screen still updates this one, and a delete from a sheet updates instantly.
        com.fadcam.assets.AssetEvents.register(this);
        render();
    }

    @Override
    public void onStop() {
        com.fadcam.assets.AssetEvents.unregister(this);
        super.onStop();
    }

    @Override
    public void onAssetChanged(@NonNull Asset asset) {
        if (isAdded()) {
            render();
        }
    }

    @Override
    public void onAssetProgress(@NonNull Asset asset, int percent) {
        progress.put(asset, percent);
        if (isAdded()) {
            render();
        }
    }

    // Called by the detail sheet. The sheet invokes this from its Download row, which is a
    // click listener, so a download still only ever follows a user tap.
    @Override
    public void onAssetDetailChanged(@NonNull Asset asset) {
        render();
    }

    /**
     * Invoked by {@link AssetDetailSheet} from its Download row's click listener.
     *
     * <p>Tagged {@code download-entry-point} so the audit rule can tell this apart from an
     * automatic call: the matching test proves a click listener invokes it.
     */
    // download-entry-point
    @Override
    public void onAssetDetailDownload(@NonNull Asset asset) {
        // Reached only from AssetDetailSheet's Download row, which attaches the tap.
        if (!com.fadcam.Utils.hasNetworkConnection(requireContext())) {
            // Say what is actually wrong instead of announcing a download that cannot start.
            Toast.makeText(requireContext(), R.string.assets_toast_offline,
                    Toast.LENGTH_LONG).show();
            return;
        }
        AssetDownloadService.start(requireContext(), asset);
        Toast.makeText(requireContext(),
                getString(R.string.assets_toast_started, asset.title),
                Toast.LENGTH_SHORT).show();
        render();
    }

    /** Renders text that may contain Markdown links, using the app's shared helper. */
    private void renderLinkedText(@NonNull TextView target, @NonNull String text) {
        int linkColor = attrColor(R.attr.homeRailAccent, 0xFFE8C77B);
        com.fadcam.utils.LinkText.apply(target, text, linkColor);
    }

    // ------------------------------------------------------------------ render

    /**
     * Rebuilds the row list only when its structure changes; otherwise updates in place.
     *
     * <p>The previous version called {@code removeAllViews()} on every notification. A
     * percentage arriving four times a second therefore destroyed and re-inflated every row
     * each time, which restarted the progress ring's indeterminate animation — the "white
     * 0% circle that flickers then jumps" the user saw. Rows are now created once and their
     * contents are reassigned, so the ring animates continuously across updates.
     */
    private void render() {
        if (!isAdded() || rowsContainer == null) {
            return;
        }
        AssetRegistry registry = AssetRegistry.get(requireContext());

        if (rowsContainer.getChildCount() == 0) {
            buildRows(registry);
        }

        long total = 0L;
        for (Asset asset : Asset.values()) {
            AssetState state = registry.state(asset);
            if (state != AssetState.DOWNLOADING && state != AssetState.PAUSED) {
                progress.remove(asset);
            }
            if (state.isUsable()) {
                total += installedBytes(registry, asset);
            }
            bindRow(asset, state);
        }

        if (totalLabel != null) {
            totalLabel.setText(total > 0L
                    ? getString(R.string.assets_total, AssetImporter.mb(total))
                    : getString(R.string.assets_total_none));
        }
    }

    /** One-time row construction. Order matches {@link Asset#values()}. */
    private void buildRows(@NonNull AssetRegistry registry) {
        Asset[] assets = Asset.values();
        for (int i = 0; i < assets.length; i++) {
            Asset asset = assets[i];
            if (i > 0) {
                // Built explicitly: a style's layout_width/height do not survive addView(),
                // which is why the divider was invisible before.
                View divider = new View(requireContext());
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        Math.max(1, Math.round(getResources().getDisplayMetrics().density)));
                dlp.setMargins(Math.round(14 * getResources().getDisplayMetrics().density), 0,
                        Math.round(12 * getResources().getDisplayMetrics().density), 0);
                divider.setLayoutParams(dlp);
                divider.setBackgroundColor(com.fadcam.ui.utils.ThemeDivider.color(requireContext()));
                rowsContainer.addView(divider);
            }
            View row = LayoutInflater.from(requireContext())
                    .inflate(R.layout.item_asset_row, rowsContainer, false);
            row.setTag(R.id.asset_row_tag, asset);
            row.setOnClickListener(v -> openDetail(asset));
            rowsContainer.addView(row);
        }
    }

    /** Re-reads one row's views from live state. Never re-inflates. */
    private void bindRow(@NonNull Asset asset, @NonNull AssetState state) {
        // Rows are interleaved with dividers, so search by the row's tag rather than index.
        View row = findRowView(asset);
        if (row == null) {
            return;
        }
        AssetRegistry registry = AssetRegistry.get(requireContext());
        TextView title = row.findViewById(R.id.asset_title);
        TextView subtitle = row.findViewById(R.id.asset_subtitle);
        TextView action = row.findViewById(R.id.asset_action);
        TextView icon = row.findViewById(R.id.asset_icon);
        View actionCheck = row.findViewById(R.id.asset_action_check);
        com.google.android.material.progressindicator.CircularProgressIndicator ring =
                row.findViewById(R.id.asset_progress);

        title.setText(asset.title);
        // A drawable if the component has one, else the ligature.
        //
        // setCompoundDrawables keeps the icon inside the 24dp box the row already reserves.
        // Setting it as a background would stretch the vector across the whole row, which is
        // what "the icon is still old" looked like: the glyph was there but scaled unusably.
        icon.setText(null);
        icon.setCompoundDrawables(null, null, null, null);
        int grey = requireContext().getResources()
                .getColor(android.R.color.darker_gray, requireContext().getTheme());
        if (asset.iconRes != 0) {
            android.graphics.drawable.Drawable d =
                    requireContext().getDrawable(asset.iconRes);
            if (d != null) {
                d = d.mutate();
                d.setTint(grey);
                int px = Math.round(24 * getResources().getDisplayMetrics().density);
                d.setBounds(0, 0, px, px);
                icon.setCompoundDrawables(d, null, null, null);
            }
        } else {
            icon.setText(asset.iconLigature);
            icon.setTextColor(grey);
        }

        // Size here is the download size only: this is a download manager, and that is the
        // number that matters. What it occupies once installed is on the detail sheet, where
        // the difference is worth understanding rather than confusing the list.
        subtitle.setText(getString(R.string.assets_row_meta, asset.displayVersion(),
                getString(R.string.assets_size_download,
                        AssetImporter.mb(registry.downloadSize(asset))),
                asset.license));

        int green = requireContext().getResources().getColor(R.color.green,
                requireContext().getTheme());
        int accent = attrColor(R.attr.homeRailAccent, 0xFFE8C77B);
        int amber = 0xFFE8A33D;
        int muted = requireContext().getResources().getColor(R.color.pro_text_secondary,
                requireContext().getTheme());

        ring.setVisibility(View.GONE);
        action.setVisibility(View.VISIBLE);
        // The check belongs to the state label, not the leading icon. Replacing the icon
        // with "check_circle" made the row stop saying which component it was.
        actionCheck.setVisibility(View.GONE);

        switch (state) {
            case READY:
                action.setText(R.string.assets_ready);
                action.setTextColor(green);
                actionCheck.setVisibility(View.VISIBLE);
                break;
            case BUNDLED:
                action.setText(R.string.assets_in_apk);
                action.setTextColor(muted);
                actionCheck.setVisibility(View.VISIBLE);
                break;
            case DOWNLOADING: {
                Integer pct = progress.get(asset);
                // Ring replaces the word while it runs; percentage sits beside it in the
                // subtitle so the row keeps one line of text.
                ring.setVisibility(View.VISIBLE);
                ring.setIndeterminate(pct == null);
                if (pct != null) {
                    ring.setProgressCompat(pct, true);
                    action.setText(getString(R.string.assets_pending_progress, pct));
                    action.setTextColor(accent);
                } else {
                    action.setText(R.string.assets_installing);
                    action.setTextColor(accent);
                }
                break;
            }
            case CORRUPT:
                // Files are missing or damaged. There is no repair routine, so the honest
                // action is to fetch it again; that is labelled as such and it works.
                action.setText(R.string.assets_repair);
                action.setTextColor(amber);
                icon.setText("error");
                break;
            case FAILED:
                action.setText(R.string.assets_retry);
                action.setTextColor(amber);
                icon.setText("error");
                break;
            case PAUSED:
                // Distinct from downloading: the ring stops sweeping and the row offers Resume.
                ring.setVisibility(View.VISIBLE);
                ring.setIndeterminate(false);
                Integer pausedPct = progress.get(asset);
                if (pausedPct != null) {
                    ring.setProgressCompat(pausedPct, false);
                }
                action.setText(R.string.asset_download_resume);
                action.setTextColor(accent);
                break;
            default:
                action.setText(R.string.assets_download);
                action.setTextColor(accent);
                break;
        }
    }

    /** Finds a row by its asset tag, since dividers sit between them. */
    @Nullable
    private View findRowView(@NonNull Asset asset) {
        if (rowsContainer == null) {
            return null;
        }
        for (int i = 0; i < rowsContainer.getChildCount(); i++) {
            View child = rowsContainer.getChildAt(i);
            if (asset.equals(child.getTag(R.id.asset_row_tag))) {
                return child;
            }
        }
        return null;
    }

    private static long installedBytes(@NonNull AssetRegistry registry, @NonNull Asset asset) {
        List<com.fadcam.assets.AssetManifest.Entry> entries = registry.entriesFor(asset);
        if (entries == null) {
            return 0L;
        }
        long onDisk = registry.store().installedSize(asset, entries);
        if (onDisk > 0L) {
            return onDisk;
        }
        return registry.isBundled(asset) ? registry.installedSize(asset) : 0L;
    }

    /** Resolves a theme attribute colour so light and dark both work. */
    private int attrColor(int attr, int fallback) {
        android.util.TypedValue value = new android.util.TypedValue();
        if (requireContext().getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return fallback;
    }

    /** Material icon ligature for this component, so rows are identifiable at a glance. */

    private void openDetail(@NonNull Asset asset) {
        AssetDetailSheet sheet = AssetDetailSheet.newInstance(asset);
        sheet.show(getChildFragmentManager(), "asset_detail");
    }

    // ----------------------------------------------------------------- actions

    private void openPublishedPage() {
        String url = AssetImporter.publishedUrl(requireContext());
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(requireContext(), url, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Human sentence for an import attempt. Shared with the detail sheet so both surfaces say
     * the same thing.
     */
    @NonNull
    static String messageForImport(@NonNull Context context,
                                   @NonNull AssetImporter.Result result) {
        switch (result.outcome) {
            case INSTALLED:
                return context.getString(R.string.assets_import_installed,
                        result.asset != null ? result.asset.title : "");
            case WRONG_ASSET:
                return context.getString(R.string.assets_import_wrong_asset,
                        result.actualAsset != null ? result.actualAsset.title : "",
                        result.asset != null ? result.asset.title : "");
            case INCOMPLETE:
                return context.getString(R.string.assets_import_incomplete,
                        joinNames(result.missing),
                        result.asset != null ? result.asset.title : "");
            case TOO_MANY:
                return context.getString(R.string.assets_import_too_many);
            case WRONG_ABI:
                return context.getString(R.string.assets_import_wrong_abi,
                        String.valueOf(result.detectedAbi),
                        android.os.Build.SUPPORTED_ABIS[0]);
            case NO_MATCH:
                return context.getString(R.string.assets_import_no_match);
            case TOO_LARGE:
                return context.getString(R.string.assets_import_too_large);
            case UNREADABLE:
                return context.getString(R.string.assets_import_unreadable);
            default:
                return context.getString(R.string.assets_import_failed,
                        result.detail == null ? "" : result.detail);
        }
    }

    /** Reads as a sentence: "a.tflite and b.tflite", not a raw list dump. */
    @NonNull
    private static String joinNames(@NonNull List<String> names) {
        if (names.isEmpty()) {
            return "";
        }
        if (names.size() == 1) {
            return names.get(0);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                sb.append(i == names.size() - 1 ? " and " : ", ");
            }
            sb.append(names.get(i));
        }
        return sb.toString();
    }
}
