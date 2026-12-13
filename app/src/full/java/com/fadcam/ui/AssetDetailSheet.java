package com.fadcam.ui;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.assets.Asset;
import com.fadcam.assets.AssetImporter;
import com.fadcam.assets.AssetManifest;
import com.fadcam.assets.AssetRegistry;
import com.fadcam.assets.AssetState;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.List;

/**
 * Detail sheet for one asset: what it is, what needs it, its size, licence, fingerprint, and
 * the actions.
 *
 * <p>Split out of the list so the list stays scannable. Actions are rendered as the app's own
 * picker rows rather than a bespoke design, so ripple, row height and text colours match every
 * other sheet in the app.
 */
public class AssetDetailSheet extends BottomSheetDialogFragment {

    private static final String ARG_ID = "asset_id";

    /** Lets the parent screen re-render after an action. */
    public interface Host {
        void onAssetDetailChanged(@NonNull Asset asset);

        void onAssetDetailDownload(@NonNull Asset asset);
    }

    private ActivityResultLauncher<String[]> filePicker;

    @NonNull
    public static AssetDetailSheet newInstance(@NonNull Asset asset) {
        AssetDetailSheet f = new AssetDetailSheet();
        Bundle b = new Bundle();
        b.putString(ARG_ID, asset.id);
        f.setArguments(b);
        return f;
    }

    @Override
    public int getTheme() {
        // The app's themed bottom sheet, matching every other sheet here.
        return R.style.CustomBottomSheetDialogTheme;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // OpenMultipleDocuments, not OpenDocument: the models are two graphs that only work
        // together, so the whole set has to be selectable in one go. A single-file asset
        // simply returns a list of one.
        filePicker = registerForActivityResult(
                new ActivityResultContracts.OpenMultipleDocuments(), this::onFilesPicked);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_asset_detail, container, false);

        // Apply the app's sheet background explicitly, the same way PickerBottomSheetFragment
        // does. The style alone does not resolve the themed gradient attributes because
        // CustomBottomSheetDialogTheme is parented to Theme.MaterialComponents rather than the
        // app theme, which is what makes the sheet look flat and square instead of matching
        // every other sheet here.
        view.setBackgroundResource(R.drawable.picker_bottom_sheet_gradient_bg_dynamic);

        Asset asset = asset();
        if (asset == null) {
            return view;
        }
        AssetRegistry registry = AssetRegistry.get(requireContext());
        AssetState state = registry.state(asset);

        View close = view.findViewById(R.id.detail_close);
        if (close != null) {
            close.setOnClickListener(v -> dismiss());
        }

        TextView title = view.findViewById(R.id.detail_title);
        TextView purpose = view.findViewById(R.id.detail_purpose);
        TextView usedBy = view.findViewById(R.id.detail_used_by);
        TextView meta = view.findViewById(R.id.detail_meta);
        TextView hash = view.findViewById(R.id.detail_hash);

        title.setText(asset.title);
        purpose.setText(asset.purpose);
        usedBy.setText(getString(R.string.assets_detail_used_by, join(asset.usedBy)));

        // Version, size and licence. The list shows only the download size; here the installed
        // size is added once it is on disk, because that is where the difference matters.
        long downloadSize = registry.downloadSize(asset);
        long installedSize = registry.installedSize(asset);
        String sizes = installedSize > downloadSize
                ? getString(R.string.assets_size_both, AssetImporter.mb(downloadSize),
                        AssetImporter.mb(installedSize))
                : getString(R.string.assets_size_download, AssetImporter.mb(downloadSize));
        String text = getString(R.string.assets_detail_meta, asset.displayVersion(), sizes,
                asset.license);
        if (state == AssetState.READY || state == AssetState.BUNDLED) {
            text = text + "  \u00b7  " + getString(R.string.assets_detail_installed_size,
                    AssetImporter.mb(installedSize));
        }
        meta.setText(text);

        List<AssetManifest.Entry> entries = registry.entriesFor(asset);
        if (entries != null && !entries.isEmpty()) {
            // Full value: a truncated fingerprint cannot be compared with the published one,
            // which defeats showing it.
            hash.setText("SHA-256  " + entries.get(0).sha256);
            hash.setVisibility(View.VISIBLE);
        } else {
            hash.setVisibility(View.GONE);
        }

        renderActions(view, registry, asset, state);
        return view;
    }

    /**
     * Builds the action rows in one container with dividers between them, mirroring how
     * PickerBottomSheetFragment lays out its list: rows share one surface and are separated by
     * a 1dp line, rather than each being its own card.
     */
    private void renderActions(@NonNull View view, @NonNull AssetRegistry registry,
                               @NonNull Asset asset, @NonNull AssetState state) {
        LinearLayout actions = view.findViewById(R.id.detail_actions);
        actions.removeAllViews();
        boolean usable = state.isUsable();
        boolean paused = state == AssetState.PAUSED;
        boolean downloading = state == AssetState.DOWNLOADING;

        // The action row reflects live state, not just "installed or not". Showing Download
        // while a transfer was running or paused described three situations with one label,
        // which is exactly the confusion this screen exists to remove.
        if (downloading) {
            addRow(actions, R.drawable.ic_close,
                    getString(R.string.asset_download_cancel),
                    getString(R.string.assets_cancel_hint),
                    true, v -> {
                        com.fadcam.assets.AssetDownloadService.cancel(requireContext(), asset);
                        dismiss();
                    });
        } else if (paused) {
            addRow(actions, R.drawable.ic_play_arrow_24,
                    getString(R.string.asset_download_resume),
                    getString(R.string.assets_resume_hint),
                    false, v -> {
                        com.fadcam.assets.AssetDownloadService.resume(requireContext(), asset);
                        dismiss();
                    });
            addRow(actions, R.drawable.ic_close,
                    getString(R.string.asset_download_cancel),
                    getString(R.string.assets_cancel_hint),
                    true, v -> {
                        com.fadcam.assets.AssetDownloadService.cancel(requireContext(), asset);
                        dismiss();
                    });
        } else if (!usable) {
            addRow(actions, R.drawable.ic_download_small,
                    getString(R.string.assets_download),
                    getString(R.string.assets_download_hint,
                            AssetImporter.mb(registry.downloadSize(asset))),
                    false, v -> {
                        Host host = host();
                        if (host != null) {
                            host.onAssetDetailDownload(asset);
                        }
                        dismiss();
                    });
        }

        // Between download and import: an OR divider INSTEAD of the plain one.
        //
        // The two rows are alternatives, not a sequence, and a plain divider made them look
        // like "do both". addRow always appends a divider, so it is removed here and the
        // labelled one takes its place — otherwise both would show, one above the other.
        // Not shown during a transfer: import is not an alternative to resuming.
        if (!usable && !paused && !downloading) {
            replaceLastDividerWithOr(actions);
        }

        // Offline path. Offered when there is no transfer in flight, because picking a local
        // file is an alternative to downloading, not to resuming one.
        if (!downloading && !paused) {
            addRow(actions, R.drawable.ic_folder_open,
                    getString(R.string.assets_import), getString(R.string.assets_import_hint),
                    false, v -> filePicker.launch(new String[]{"*/*"}));
        }

        if (usable && !registry.isBundled(asset)) {
            addRow(actions, R.drawable.ic_delete,
                    getString(R.string.assets_remove),
                    getString(R.string.assets_remove_hint,
                            AssetImporter.mb(registry.installedSize(asset))),
                    true, v -> confirmRemove(asset));
        }

        // No trailing divider regardless of which rows were added: drop the last child if it
        // is a divider. Cheaper than threading a "last" flag through every call site.
        if (actions.getChildCount() > 0) {
            View last = actions.getChildAt(actions.getChildCount() - 1);
            if (last instanceof View && !(last instanceof LinearLayout)) {
                actions.removeViewAt(actions.getChildCount() - 1);
            }
        }

        com.fadcam.Utils.attachPressScaleToClickableRows(actions);
    }

    /**
     * Swaps the divider just added by {@code addRow} for a labelled OR rule.
     *
     * <p>Two dividers in a row looked like a mistake and wasted a row of height.
     */
    private void replaceLastDividerWithOr(@NonNull LinearLayout parent) {
        if (parent.getChildCount() > 0) {
            View last = parent.getChildAt(parent.getChildCount() - 1);
            if (!(last instanceof LinearLayout)) {
                parent.removeViewAt(parent.getChildCount() - 1);
            }
        }
        addOrDivider(parent);
    }

    /**
     * A divider with "OR" centred in it, for two mutually exclusive actions.
     *
     * <p>Built from three views rather than a drawable so the label picks up the theme's
     * secondary text colour and scales with the user's font size.
     */
    private void addOrDivider(@NonNull LinearLayout parent) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int padV = Math.round(6 * getResources().getDisplayMetrics().density);
        row.setPadding(0, padV, 0, padV);

        float d = getResources().getDisplayMetrics().density;
        int hair = Math.max(1, Math.round(d));

        View left = new View(requireContext());
        left.setLayoutParams(new LinearLayout.LayoutParams(0, hair, 1f));
        left.setBackgroundColor(com.fadcam.ui.utils.ThemeDivider.color(requireContext()));
        row.addView(left);

        TextView label = new TextView(requireContext());
        label.setText(getString(R.string.assets_or));
        label.setTextSize(11f);
        label.setTextColor(requireContext().getResources()
                .getColor(R.color.pro_text_secondary, requireContext().getTheme()));
        label.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        int margin = Math.round(10 * d);
        labelLp.setMargins(margin, 0, margin, 0);
        label.setLayoutParams(labelLp);
        row.addView(label);

        View right = new View(requireContext());
        right.setLayoutParams(new LinearLayout.LayoutParams(0, hair, 1f));
        right.setBackgroundColor(com.fadcam.ui.utils.ThemeDivider.color(requireContext()));
        row.addView(right);

        parent.addView(row);
    }

    /** Adds one row followed by a divider; a trailing divider is removed by the caller. */
    private void addRow(@NonNull LinearLayout parent, int iconRes, @NonNull String title,
                        @Nullable String subtitle, boolean destructive,
                        @NonNull View.OnClickListener click) {
        parent.addView(SheetRowBuilder.build(requireContext(), iconRes, title, subtitle,
                destructive, click));
        parent.addView(SheetRowBuilder.divider(requireContext()));
    }

    /**
     * Two-step removal. The confirmation names the features that will stop working, taken from
     * the same list this sheet shows, so the consequence is concrete.
     */
    private void confirmRemove(@NonNull Asset asset) {
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newConfirm(
                getString(R.string.assets_remove_title, asset.title),
                getString(R.string.assets_remove),
                getString(R.string.assets_remove_body, join(asset.usedBy)),
                R.drawable.ic_delete_red);
        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override
            public void onResetConfirmed() {
                AssetRegistry.get(requireContext()).delete(asset);
                Host host = host();
                if (host != null) {
                    host.onAssetDetailChanged(asset);
                }
                dismiss();
            }

            @Override
            public void onImportConfirmed(org.json.JSONObject json) {
                // Not used in confirm mode.
            }
        });
        sheet.show(getParentFragmentManager(), "asset_remove_confirm");
    }

    private void onFilesPicked(@Nullable List<Uri> uris) {
        Asset asset = asset();
        if (uris == null || uris.isEmpty() || asset == null || !isAdded()) {
            return;
        }
        final android.content.Context appContext =
                requireContext().getApplicationContext();
        final Host host = host();

        // Close first, then import.
        //
        // The sheet is not the place to watch a 48 MB hash: it covers the very row that shows
        // progress, and holding it open made the app look frozen. The picker is done, so the
        // sheet goes immediately and the manager (already subscribed to AssetEvents) shows the
        // in-flight state where the row lives.
        dismiss();

        // Hashing must not block the UI thread.
        new Thread(() -> {
            AssetImporter.Result result = AssetImporter.importFrom(appContext, asset, uris);

            // Everything below touches UI and must run on the main thread.
            //
            // This is not defensive: calling onAssetDetailChanged from this thread made the
            // manager re-render off-main, and setVisibility() from a worker throws
            // CalledFromWrongThreadException. That crash is why this hop exists.
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.post(() -> {
                if (result.outcome != AssetImporter.Outcome.INSTALLED) {
                    try {
                        Toast.makeText(appContext,
                                AssetManagerFragment.messageForImport(appContext, result),
                                Toast.LENGTH_LONG).show();
                    } catch (RuntimeException ignored) {
                        // A toast failing must not take the app down.
                    }
                }
                if (host != null) {
                    host.onAssetDetailChanged(asset);
                }
            });
        }, "asset-import").start();
    }

    @NonNull
    private static String join(@NonNull String[] values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(values[i]);
        }
        return sb.toString();
    }

    @Nullable
    private Asset asset() {
        Bundle args = getArguments();
        return args == null ? null : Asset.fromId(args.getString(ARG_ID));
    }

    @Nullable
    private Host host() {
        return getParentFragment() instanceof Host ? (Host) getParentFragment() : null;
    }
}
