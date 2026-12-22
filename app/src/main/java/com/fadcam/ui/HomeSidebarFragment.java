package com.fadcam.ui;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.fadcam.ui.AvatarToggleView;
import androidx.fragment.app.DialogFragment;
import com.fadcam.R;
import com.fadcam.MainActivity;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;
import com.fadcam.ui.OverlayNavUtil;

/**
 * HomeSidebarFragment
 * Side overlay with settings-style grouped rows for Home options (tips, etc).
 * Based on RecordsSidebarFragment pattern.
 */
public class HomeSidebarFragment extends DialogFragment {

    /** Tap state of the app-age row: false = age, true = exact install moment. */
    private boolean usageShowsInstallDate;

    private String resultKey = "home_sidebar_result";
    private boolean sidebarOpenHapticSent;
    private boolean sidebarMotionStarted;

    /** Currently open sidebar instance, so the reorder sheet can refresh it directly. */
    private static HomeSidebarFragment sActiveInstance;

    /**
     * Cached mini app views. Captured once from the first inflated view; the
     * references stay valid even when rows are detached/re-attached during
     * reordering (findViewById cannot find detached views, so we must cache).
     */
    private View[] miniAppRows;
    private View[] miniAppDividers;
    private View miniAppSeeAllDivider;
    private View miniAppSeeAllRow;

    /**
     * Re-applies mini app visibility on the currently open sidebar in real time.
     * Called by MiniAppsReorderBottomSheet when it closes (direct call — no
     * FragmentResult lifecycle subtleties).
     */
    public static void refreshMiniApps() {
        HomeSidebarFragment f = sActiveInstance;
        if (f == null) return;
        try {
            View v = f.getView();
            if (v != null) f.applyMiniAppVisibility(v);
        } catch (Exception e) {
            FLog.w("HomeSidebar", "Failed to refresh mini apps", e);
        }
    }

    public static HomeSidebarFragment newInstance() {
        return new HomeSidebarFragment();
    }

    public void setResultKey(String key) {
        this.resultKey = key;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        SideSheet.DrawerSideSheetDialog dialog =
                SideSheet.createDrawerDialog(requireContext(), true);
        dialog.setCloseRequest(this::dismiss);
        return dialog;
    }
    
    /** Toggles the age row between "using it for …" and the exact install moment. */
    private void updateAppUsageRow(android.view.View view, boolean animate) {
        android.widget.TextView title = view.findViewById(R.id.tv_app_usage_title);
        android.widget.TextView value = view.findViewById(R.id.tv_app_usage);
        if (title == null || value == null) return;
        boolean crossfade = animate
                && title instanceof com.fadcam.ui.utils.AnimatedTextView
                && value instanceof com.fadcam.ui.utils.AnimatedTextView;
        CharSequence titleText;
        CharSequence valueText;
        android.widget.TextView updated = view.findViewById(R.id.tv_app_updated);
        android.view.ViewGroup card = view.findViewById(R.id.card_app_usage);
        if (usageShowsInstallDate) {
            titleText = getString(R.string.app_usage_installed_on);
            valueText = com.fadcam.utils.AppUsageAge.installedAt(requireContext());
            if (updated != null) {
                updated.setText(getString(R.string.app_usage_updated_on) + "\n"
                        + com.fadcam.utils.AppUsageAge.updatedAt(requireContext()));
            }
            setUpdatedLineVisible(card, updated, true, crossfade);
        } else {
            titleText = com.fadcam.utils.AppUsageAge.title(requireContext());
            valueText = com.fadcam.utils.AppUsageAge.value(requireContext());
            setUpdatedLineVisible(card, updated, false, crossfade);
        }
        android.widget.TextView icon = view.findViewById(R.id.tv_app_usage_icon);
        CharSequence iconGlyph = usageShowsInstallDate ? "download" : "history";
        if (crossfade) {
            // Cross-fade, not the slot roll: the label swap changes the header's width (so a
            // slot roll re-centred the icon/title pair only at the end), and the value is
            // multi-line, which the slot animation clips to its first line. A cross-fade sets
            // the new text while the view is invisible, so both the re-centre and the re-wrap
            // happen out of sight.
            ((com.fadcam.ui.utils.AnimatedTextView) title).animateCrossfade(titleText, CROSSFADE_MS);
            ((com.fadcam.ui.utils.AnimatedTextView) value).animateCrossfade(valueText, CROSSFADE_MS);
            // The icon fades too: it sits beside the label, so a slot roll next to a fading
            // label read as two unrelated animations.
            if (icon instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) icon).animateCrossfade(iconGlyph, CROSSFADE_MS);
            }
        } else {
            title.setText(titleText);
            value.setText(valueText);
            if (icon != null) icon.setText(iconGlyph);
        }
    }

    /** Full cross-fade length; each half (out, in) is therefore half of this. */
    private static final long CROSSFADE_MS = 260;
    /** The fade-in half of {@link #CROSSFADE_MS}, when the value's new text appears. */
    private static final long CROSSFADE_IN_HALF_MS = CROSSFADE_MS / 2;

    /**
     * Fades the last-update line in step with the value above it and animates the card's height
     * at the same moment the line is added or removed.
     *
     * <p>The transition must be opened right before the visibility change — opening it at tap
     * time made the grow work (visibility flipped in the same pass) but the collapse snap, since
     * the {@code GONE} landed 130 ms later in an animation callback, outside the captured frame.
     */
    private void setUpdatedLineVisible(android.view.ViewGroup card, android.widget.TextView updated,
                                       boolean visible, boolean animate) {
        if (updated == null) return;
        updated.animate().cancel();
        if (visible) {
            if (updated.getVisibility() == android.view.View.VISIBLE) {
                updated.setAlpha(1f);
                return;
            }
            beginCardResize(card, animate, true);
            updated.setVisibility(android.view.View.VISIBLE);
            updated.setAlpha(0f);
            if (animate) {
                updated.animate().alpha(1f)
                        .setStartDelay(CROSSFADE_IN_HALF_MS)
                        .setDuration(CROSSFADE_IN_HALF_MS)
                        .start();
            } else {
                updated.setAlpha(1f);
            }
            return;
        }
        if (updated.getVisibility() != android.view.View.VISIBLE) return;
        if (animate) {
            updated.animate().alpha(0f)
                    .setDuration(CROSSFADE_IN_HALF_MS)
                    .withEndAction(() -> {
                        beginCardResize(card, true, false);
                        updated.setVisibility(android.view.View.GONE);
                    })
                    .start();
        } else {
            beginCardResize(card, false, false);
            updated.setAlpha(1f);
            updated.setVisibility(android.view.View.GONE);
        }
    }

    /**
     * Opens a delayed transition on the card so its height change animates rather than jumps.
     * Runs for the fade-in half; when growing it is also delayed by the other half, so the extra
     * line never appears in a card that has not made room for it yet. The text targets are
     * excluded: the crossfade owns them and the two animations would otherwise fight.
     */
    private void beginCardResize(android.view.ViewGroup card, boolean animate, boolean growing) {
        if (card == null || !animate) return;
        android.transition.AutoTransition resize = new android.transition.AutoTransition();
        resize.setDuration(CROSSFADE_IN_HALF_MS);
        resize.setInterpolator(new android.view.animation.DecelerateInterpolator());
        if (growing) resize.setStartDelay(CROSSFADE_IN_HALF_MS);
        resize.excludeTarget(R.id.tv_app_usage_title, true);
        resize.excludeTarget(R.id.tv_app_usage, true);
        resize.excludeTarget(R.id.tv_app_updated, true);
        resize.excludeTarget(R.id.tv_app_usage_icon, true);
        android.transition.TransitionManager.beginDelayedTransition(card, resize);
    }

    private void clearMaterialBackgrounds(android.view.ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            // Skip the actual content (ScrollView with our gradient drawable)
            if (child.getId() != R.id.home_sidebar_root_scroll) {
                child.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                if (child instanceof android.view.ViewGroup) {
                    clearMaterialBackgrounds((android.view.ViewGroup) child);
                }
            }
        }
    }

    @Nullable
    @Override
    public View onCreateView(
        @NonNull LayoutInflater inflater,
        @Nullable ViewGroup container,
        @Nullable Bundle savedInstanceState
    ) {
        // Inflate the side sheet content (modal side sheet provided by Material components)
        return inflater.inflate(
            R.layout.fragment_home_sidebar,
            container,
            false
        );
    }

    @Override
    public void onViewCreated(
        @NonNull View view,
        @Nullable Bundle savedInstanceState
    ) {
        super.onViewCreated(view, savedInstanceState);
        sActiveInstance = this;
        View sidebarScroll = view.findViewById(R.id.home_sidebar_root_scroll);
        if (sidebarScroll != null) {
            SideSheet.configureSidebarContent(sidebarScroll);
        }

        // Handle close button
        ImageView closeButton = view.findViewById(R.id.home_sidebar_close_btn);
        if (closeButton != null) {
            // Tiny 14dp icon: bigger press scale so the animation is visible.
            com.fadcam.Utils.attachPressScale(closeButton, 1.2f);
            closeButton.setOnClickListener(v -> dismiss());
        }

        // Profiles row (coming soon) — hidden in Lite edition
        View profilesRow = view.findViewById(R.id.row_profiles);
        if (profilesRow != null) {
            if (com.fadcam.BuildConfig.LITE_EDITION) {
                profilesRow.setVisibility(android.view.View.GONE);
            } else {
                profilesRow.setOnClickListener(v -> {
                    showProfilesComingSoon();
                    dismiss();
                });
            }
        }

        // What's New row
        View whatsNewRow = view.findViewById(R.id.row_whats_new);
        if (whatsNewRow != null) {
            whatsNewRow.setOnClickListener(v -> {
                openWhatsNew();
                dismiss();
            });
        }

        // Tips row
        View tipsRow = view.findViewById(R.id.row_tips);
        if (tipsRow != null) {
            tipsRow.setOnClickListener(v -> {
                openTipsPicker();
                dismiss();
            });
        }

        // Preview control row - bind to existing layout elements and use centralized strings/prefs.
        try {
            final SharedPreferencesManager sp =
                SharedPreferencesManager.getInstance(requireContext());

            View previewRow = view.findViewById(R.id.row_preview_toggle);
            if (previewRow != null) {
                TextView tvTitle = previewRow.findViewById(R.id.tv_preview_toggle_title);
                TextView tvSub   = previewRow.findViewById(R.id.tv_preview_toggle_sub);
                AvatarToggleView swPreview = previewRow.findViewById(R.id.iv_preview_toggle);

                if (tvTitle != null) tvTitle.setText(R.string.ui_preview_area);

                boolean current = Boolean.TRUE.equals(sp.isPreviewEnabled());
                if (tvSub != null) {
                    tvSub.setText(current
                        ? getString(R.string.setting_enabled_msg)
                        : getString(R.string.setting_disabled_msg));
                }
                if (swPreview != null) {
                    swPreview.setChecked(current);
                    swPreview.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        sp.setPreviewEnabled(isChecked);
                        if (tvSub != null) {
                            tvSub.setText(isChecked
                                ? getString(R.string.setting_enabled_msg)
                                : getString(R.string.setting_disabled_msg));
                        }
                        try {
                            Bundle b = new Bundle();
                            b.putBoolean("preview_enabled", isChecked);
                            getParentFragmentManager().setFragmentResult(resultKey, b);
                        } catch (Exception ignored) {}
                    });
                    previewRow.setOnClickListener(v -> swPreview.performClick());
                }
            }

            View quickActionsRow = view.findViewById(R.id.row_preview_quick_actions_toggle);
            if (quickActionsRow != null) {
                TextView tvSub = quickActionsRow.findViewById(R.id.tv_preview_quick_actions_sub);
                AvatarToggleView sw = quickActionsRow.findViewById(R.id.switch_preview_quick_actions_toggle);
                if (sw != null) {
                    boolean current = sp.isPreviewQuickActionsAlwaysVisible();
                    sw.setChecked(current);
                    if (tvSub != null) {
                        tvSub.setText(current
                            ? getString(R.string.preview_quick_actions_state_always)
                            : getString(R.string.preview_quick_actions_state_recording_only));
                    }
                    sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        sp.setPreviewQuickActionsAlwaysVisible(isChecked);
                        if (tvSub != null) {
                            tvSub.setText(isChecked
                                ? getString(R.string.preview_quick_actions_state_always)
                                : getString(R.string.preview_quick_actions_state_recording_only));
                        }
                        try {
                            Bundle b = new Bundle();
                            b.putBoolean("preview_quick_actions_always_visible", isChecked);
                            getParentFragmentManager().setFragmentResult(resultKey, b);
                        } catch (Exception ignored) {}
                    });
                    quickActionsRow.setOnClickListener(v -> sw.performClick());
                }
            }

            View gridRow = view.findViewById(R.id.row_grid_lines);
            if (gridRow != null) {
                TextView tvGridSub = gridRow.findViewById(R.id.tv_grid_lines_sub);
                AvatarToggleView swGrid = gridRow.findViewById(R.id.switch_grid_lines);
                if (swGrid != null) {
                    boolean gridEnabled = sp.isGridLinesEnabled();
                    swGrid.setChecked(gridEnabled);
                    if (tvGridSub != null) {
                        tvGridSub.setText(gridEnabled
                            ? getString(R.string.setting_enabled_msg)
                            : getString(R.string.setting_disabled_msg));
                    }
                    swGrid.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        sp.setGridLinesEnabled(isChecked);
                        if (tvGridSub != null) {
                            tvGridSub.setText(isChecked
                                ? getString(R.string.setting_enabled_msg)
                                : getString(R.string.setting_disabled_msg));
                        }
                        try {
                            Bundle b = new Bundle();
                            b.putBoolean("grid_lines_enabled", isChecked);
                            getParentFragmentManager().setFragmentResult(resultKey, b);
                        } catch (Exception ignored) {}
                    });
                    gridRow.setOnClickListener(v -> swGrid.performClick());
                }
            }
        } catch (Exception e) {
            FLog.w(
                "HomeSidebar",
                "Failed to bind preview control",
                e
            );
        }

        // X (Twitter) branding row
        View xRow = view.findViewById(R.id.row_x_branding);
        if (xRow != null) {
            com.fadcam.Utils.attachPressScale(xRow);
            xRow.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://x.com/anon_faded"));
                    startActivity(intent);
                } catch (Exception e) {
                    FLog.w("HomeSidebar", "Failed to open X link", e);
                }
            });
        }

        // Discord branding row
        View discordRow = view.findViewById(R.id.row_discord_branding);
        if (discordRow != null) {
            com.fadcam.Utils.attachPressScale(discordRow);
            discordRow.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://discord.gg/kvAZvdkuuN"));
                    startActivity(intent);
                } catch (Exception e) {
                    FLog.w("HomeSidebar", "Failed to open Discord link", e);
                }
            });
        }

        android.view.View rowAppUsage = view.findViewById(R.id.row_app_usage);
        if (rowAppUsage != null) {
            updateAppUsageRow(view, false);
            rowAppUsage.setOnClickListener(v -> {
                usageShowsInstallDate = !usageShowsInstallDate;
                updateAppUsageRow(view, true);
            });
        }

        // App info footer: package + version name + version code (long-press to copy)
        android.widget.TextView tvAppInfo = view.findViewById(R.id.tv_app_info);
        android.view.View rowAppInfo = view.findViewById(R.id.row_app_info);
        if (tvAppInfo != null && rowAppInfo != null) {
            String pkg = "";
            String ver = "";
            long code = 0L;
            try {
                android.content.pm.PackageManager pm = requireContext().getPackageManager();
                String packageName = requireContext().getPackageName();
                android.content.pm.PackageInfo pi = pm.getPackageInfo(packageName, 0);
                pkg = packageName;
                ver = pi.versionName != null ? pi.versionName : "";
                code = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P
                        ? pi.getLongVersionCode() : pi.versionCode;
            } catch (Exception e) {
                FLog.w("HomeSidebar", "Failed to read app info", e);
            }
            final String infoText = pkg + "\nv" + ver + " (" + code + ")";
            tvAppInfo.setText(infoText);
            rowAppInfo.setOnLongClickListener(v -> {
                try {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) requireContext()
                                    .getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("FadCam app info", infoText));
                    }
                    android.widget.Toast.makeText(requireContext(), getString(R.string.copied_to_clipboard), android.widget.Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    FLog.w("HomeSidebar", "Copy failed", e);
                }
                return true;
            });
        }

        // Copyright: prefix + year on separate lines
        android.widget.TextView tvCopyLine1 = view.findViewById(R.id.tv_copyright_line1);
        android.widget.TextView tvCopyYear = view.findViewById(R.id.tv_copyright_year);
        if (tvCopyLine1 != null && tvCopyYear != null) {
            String copyright = getString(R.string.home_sidebar_copyright);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("([^0-9]*)(20\\d{2}\\s*–\\s*20\\d{2}|20\\d{4}).*")
                    .matcher(copyright);
            if (m.matches()) {
                tvCopyLine1.setText(m.group(1).trim());
                tvCopyYear.setText(m.group(2).trim());
            } else {
                tvCopyLine1.setText(copyright);
                tvCopyYear.setText("");
            }
        }

        // Website link (red, no underline, opens in browser)
        android.widget.TextView tvWebsite = view.findViewById(R.id.tv_fadseclab_link);
        if (tvWebsite != null) {
            tvWebsite.setOnClickListener(v -> {
                try {
                    android.content.Intent intent = new android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://fadseclab.com"));
                    startActivity(intent);
                } catch (Exception e) {
                    FLog.w("HomeSidebar", "Failed to open website", e);
                }
            });
        }

        // Mini Apps Section
        setupMiniAppRows(view);
        setupUpdateCards(view);

        // Mini Apps Info Button
        View btnMiniAppsInfo = view.findViewById(R.id.btn_mini_apps_info);
        if (btnMiniAppsInfo != null) {
            // Small 20dp icon: slightly bigger press scale so it's perceptible.
            com.fadcam.Utils.attachPressScale(btnMiniAppsInfo, 1.15f);
            btnMiniAppsInfo.setOnClickListener(v -> {
                MiniAppsInfoBottomSheet infoBS = MiniAppsInfoBottomSheet.newInstance();
                infoBS.show(getParentFragmentManager(), "mini_apps_info");
            });
        }

        // Mini Apps Edit/Reorder Button
        View btnMiniAppsEdit = view.findViewById(R.id.btn_mini_apps_edit);
        if (btnMiniAppsEdit != null) {
            com.fadcam.Utils.attachPressScale(btnMiniAppsEdit, 1.15f);
            btnMiniAppsEdit.setOnClickListener(v -> {
                MiniAppsReorderBottomSheet reorderBS = MiniAppsReorderBottomSheet.newInstance();
                reorderBS.show(getParentFragmentManager(), "mini_apps_reorder");
            });
        }

        // Re-apply mini app visibility in real time when the reorder sheet closes
        getParentFragmentManager().setFragmentResultListener(
                MiniAppsReorderBottomSheet.RESULT_KEY, this, (key, bundle) -> {
                    View v = getView();
                    if (v != null) applyMiniAppVisibility(v);
                });

        // See all mini apps -> Settings tab, scrolled to the Mini Apps section
        View seeAllRow = view.findViewById(R.id.row_mini_apps_see_all);
        if (seeAllRow != null) {
            seeAllRow.setOnClickListener(v -> {
                try {
                    SettingsHomeFragment.sScrollToMiniApps = true;
                    dismiss();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).switchFragment(4, true);
                    }
                } catch (Exception e) {
                    FLog.w("HomeSidebar", "Failed to open mini apps section", e);
                }
            });
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (sActiveInstance == this) sActiveInstance = null;
        // Drop cached mini app views — they belong to the destroyed view
        miniAppRows = null;
        miniAppDividers = null;
        miniAppSeeAllDivider = null;
        miniAppSeeAllRow = null;
        // AvatarToggleView handles its own animation cleanup via onDetachedFromWindow().
    }

    private void setupMiniAppRows(View view) {
        // Mini apps are Full-only in Lite — hide the whole section (title + container)
        if (com.fadcam.BuildConfig.LITE_EDITION) {
            int[] miniAppViews = {R.id.mini_apps_group_title, R.id.btn_mini_apps_info,
                    R.id.btn_mini_apps_edit, R.id.mini_apps_list_container};
            for (int id : miniAppViews) {
                View v = view.findViewById(id);
                if (v != null) v.setVisibility(android.view.View.GONE);
            }
            return;
        }
        // Torch Mini App - open full screen tool
        View torchRow = view.findViewById(R.id.row_mini_app_torch);
        if (torchRow != null) {
            torchRow.setOnClickListener(v -> {
                try {
                    if (com.fadcam.FeatureRegistry.features().openTorchTool(requireActivity())) {
                        dismiss();
                    }
                } catch (Exception e) {
                    FLog.w("HomeSidebar", "Failed to open torch tool", e);
                }
            });
        }

        // Compass Mini App - Coming Soon
        View compassRow = view.findViewById(R.id.row_mini_app_compass);
        if (compassRow != null) {
            compassRow.setOnClickListener(v -> {
                showMiniAppComingSoon(this, "compass");
            });
        }

        // Sound Meter Mini App - Coming Soon
        View soundMeterRow = view.findViewById(R.id.row_mini_app_sound_meter);
        if (soundMeterRow != null) {
            soundMeterRow.setOnClickListener(v -> {
                showMiniAppComingSoon(this, "sound_meter");
            });
        }

        // Sensor Dashboard Mini App - Coming Soon
        View sensorDashboardRow = view.findViewById(R.id.row_mini_app_sensor_dashboard);
        if (sensorDashboardRow != null) {
            sensorDashboardRow.setOnClickListener(v -> {
                showMiniAppComingSoon(this, "sensor_dashboard");
            });
        }
        // Speedometer Mini App - Coming Soon
        View speedometerRow = view.findViewById(R.id.row_mini_app_speedometer);
        if (speedometerRow != null) speedometerRow.setOnClickListener(v -> showMiniAppComingSoon(this, "speedometer"));
        // Clinometer Mini App - Coming Soon
        View clinometerRow = view.findViewById(R.id.row_mini_app_clinometer);
        if (clinometerRow != null) clinometerRow.setOnClickListener(v -> showMiniAppComingSoon(this, "clinometer"));
        // QR Scanner Mini App - ready to use
        View qrScannerRow = view.findViewById(R.id.row_mini_app_qr_scanner);
        if (qrScannerRow != null) qrScannerRow.setOnClickListener(v -> {
            if (com.fadcam.FeatureRegistry.features().openQrScanner(getContext())) {
                dismiss();
            }
        });
        // Pedometer Mini App - Coming Soon
        View pedometerRow = view.findViewById(R.id.row_mini_app_pedometer);
        if (pedometerRow != null) pedometerRow.setOnClickListener(v -> showMiniAppComingSoon(this, "pedometer"));
        // Metal Detector Mini App - Coming Soon
        View metalDetectorRow = view.findViewById(R.id.row_mini_app_metal_detector);
        if (metalDetectorRow != null) metalDetectorRow.setOnClickListener(v -> showMiniAppComingSoon(this, "metal_detector"));
        // Parking Marker Mini App - Coming Soon
        View parkingMarkerRow = view.findViewById(R.id.row_mini_app_parking_marker);
        if (parkingMarkerRow != null) parkingMarkerRow.setOnClickListener(v -> showMiniAppComingSoon(this, "parking_marker"));
        View qrGeneratorRow = view.findViewById(R.id.row_mini_app_qr_generator);
        if (qrGeneratorRow != null) qrGeneratorRow.setOnClickListener(v -> showMiniAppComingSoon(this, "qr_generator"));

        applyMiniAppVisibility(view);
    }

    /**
     * Shows only the top-N mini apps (per user prefs) in the sidebar, in the
     * user's saved order. Rows are physically reordered inside the container so
     * the sidebar matches the reorder sheet exactly; a divider follows every
     * visible row (the last one sits above the "See all" row).
     */
    private void applyMiniAppVisibility(View view) {
        try {
            SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(requireContext());
            String orderStr = prefs.getSidebarMiniAppsOrder();
            int count = prefs.getSidebarMiniAppsCount();

            // Parse stored order, dedupe, keep only known ids
            List<String> order = new ArrayList<>();
            if (orderStr != null) {
                for (String id : orderStr.split("\\|")) {
                    if (!id.isEmpty() && !order.contains(id)) order.add(id);
                }
            }
            // Safety: append any known ids missing from the stored order
            for (String id : MiniAppsReorderBottomSheet.ALL_MINI_APP_IDS) {
                if (!order.contains(id)) order.add(id);
            }
            // Clamp count to [1, total apps]
            count = Math.max(1, Math.min(count, order.size()));

            int[] rowIds = {
                R.id.row_mini_app_torch, R.id.row_mini_app_qr_scanner,
                R.id.row_mini_app_compass, R.id.row_mini_app_sound_meter,
                R.id.row_mini_app_sensor_dashboard, R.id.row_mini_app_speedometer,
                R.id.row_mini_app_clinometer, R.id.row_mini_app_pedometer,
                R.id.row_mini_app_metal_detector, R.id.row_mini_app_parking_marker,
                R.id.row_mini_app_qr_generator
            };
            int[] dividerIds = {
                R.id.divider_mini_app_1, R.id.divider_mini_app_2,
                R.id.divider_mini_app_3, R.id.divider_mini_app_4,
                R.id.divider_mini_app_5, R.id.divider_mini_app_6,
                R.id.divider_mini_app_7, R.id.divider_mini_app_8,
                R.id.divider_mini_app_9, R.id.divider_mini_app_10
            };

            android.widget.LinearLayout container = view.findViewById(R.id.mini_apps_list_container);
            if (container == null) return;

            // Capture views once — cached references stay valid even when rows
            // are detached/re-attached (findViewById cannot find detached views).
            if (miniAppRows == null) {
                miniAppRows = new View[rowIds.length];
                for (int i = 0; i < rowIds.length; i++) miniAppRows[i] = view.findViewById(rowIds[i]);
                miniAppDividers = new View[dividerIds.length];
                for (int i = 0; i < dividerIds.length; i++) miniAppDividers[i] = view.findViewById(dividerIds[i]);
                miniAppSeeAllDivider = view.findViewById(R.id.divider_mini_app_see_all);
                miniAppSeeAllRow = view.findViewById(R.id.row_mini_apps_see_all);
            }

            // Rebuild: top-N rows in saved order, a divider after every row
            // (the 10 row dividers first, then the see-all divider after the last row)
            container.removeAllViews();
            int dividerCursor = 0;
            for (int i = 0; i < count && i < order.size(); i++) {
                String appId = order.get(i);
                int rowIndex = -1;
                for (int j = 0; j < MiniAppsReorderBottomSheet.ALL_MINI_APP_IDS.length; j++) {
                    if (MiniAppsReorderBottomSheet.ALL_MINI_APP_IDS[j].equals(appId)) {
                        rowIndex = j;
                        break;
                    }
                }
                if (rowIndex < 0 || miniAppRows[rowIndex] == null) continue;
                container.addView(miniAppRows[rowIndex]);
                View divider = dividerCursor < miniAppDividers.length ? miniAppDividers[dividerCursor] : miniAppSeeAllDivider;
                if (divider != null) container.addView(divider);
                dividerCursor++;
            }
            // "See all" row always sits at the bottom of the mini apps group
            if (miniAppSeeAllRow != null) container.addView(miniAppSeeAllRow);
        } catch (Exception e) {
            FLog.w("HomeSidebar", "Failed to apply mini app visibility", e);
        }
    }

    private void showProfilesComingSoon() {
        try {
            ArrayList<OptionItem> items = new ArrayList<>();
            items.add(new OptionItem("profiles",
                    "Set up multiple profiles with different configurations and switch between them instantly.\n\n"
                    + "Example use cases:\n"
                    + "• Low storage mode — reduced resolution & bitrate\n"
                    + "• High quality mode — max resolution & FPS\n"
                    + "• Night mode — optimized exposure settings\n"
                    + "• Share profiles across devices", (String) null));
            PickerBottomSheetFragment picker = PickerBottomSheetFragment.newInstance(
                    "Profiles", items, "profiles", "profile_coming_soon",
                    "Coming in a future update", true);
            picker.show(getParentFragmentManager(), "profiles_coming_soon");
        } catch (Exception e) {
            FLog.w("HomeSidebar", "Failed to show profiles info", e);
        }
    }

    public static void showMiniAppComingSoon(Fragment fragment, String appId) {
        try {
            String title = null;
            String desc = null;
            
            switch (appId) {
                case "compass":
                    title = fragment.getString(R.string.mini_app_compass_title);
                    desc = fragment.getString(R.string.mini_app_compass_desc);
                    break;
                case "sound_meter":
                    title = fragment.getString(R.string.mini_app_sound_meter_title);
                    desc = fragment.getString(R.string.mini_app_sound_meter_desc);
                    break;
                case "sensor_dashboard":
                    title = fragment.getString(R.string.mini_app_sensor_dashboard_title);
                    desc = fragment.getString(R.string.mini_app_sensor_dashboard_desc);
                    break;
                case "speedometer":
                    title = fragment.getString(R.string.mini_app_speedometer_title);
                    desc = fragment.getString(R.string.mini_app_speedometer_desc);
                    break;
                case "clinometer":
                    title = fragment.getString(R.string.mini_app_clinometer_title);
                    desc = fragment.getString(R.string.mini_app_clinometer_desc);
                    break;
                case "qr_scanner":
                    title = fragment.getString(R.string.mini_app_qr_scanner_title);
                    desc = fragment.getString(R.string.mini_app_qr_scanner_desc);
                    break;
                case "pedometer":
                    title = fragment.getString(R.string.mini_app_pedometer_title);
                    desc = fragment.getString(R.string.mini_app_pedometer_desc);
                    break;
                case "metal_detector":
                    title = fragment.getString(R.string.mini_app_metal_detector_title);
                    desc = fragment.getString(R.string.mini_app_metal_detector_desc);
                    break;
                case "parking_marker":
                    title = fragment.getString(R.string.mini_app_parking_marker_title);
                    desc = fragment.getString(R.string.mini_app_parking_marker_desc);
                    break;
                case "qr_generator":
                    title = fragment.getString(R.string.mini_app_qr_generator_title);
                    desc = fragment.getString(R.string.mini_app_qr_generator_desc);
                    break;
            }
            
            if (title == null) return;
            
            ArrayList<OptionItem> items = new ArrayList<>();
            items.add(new OptionItem(appId, desc, (String) null));
            
            PickerBottomSheetFragment picker = PickerBottomSheetFragment.newInstance(
                title,
                items,
                appId,
                "mini_app_" + appId,
                fragment.getString(R.string.mini_app_coming_soon_desc),
                true
            );
            picker.show(fragment.getParentFragmentManager(), "mini_app_coming_soon_" + appId);
        } catch (Exception e) {
            FLog.w("HomeSidebar", "Failed to show mini app coming soon", e);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!sidebarOpenHapticSent) {
            sidebarOpenHapticSent = true;
            if (!SideSheet.isInteractiveOpenPending()) {
                com.fadcam.Utils.vibrateSidebarOpenClose(requireContext());
            }
        }
        if (!sidebarMotionStarted) {
            sidebarMotionStarted = true;
            SideSheet.openDrawer(getActivity(), getDialog());
        }

        // Clear any default container backgrounds from the SideSheet host views to avoid gray edges around rounded corners
        View root = getView();
        if (root != null) {
            View p = (View) root.getParent();
            int guard = 0;
            while (p != null && guard < 5) {
                // climb a few levels safely
                try {
                    if (p.getBackground() != null) {
                        p.setBackgroundColor(
                            android.graphics.Color.TRANSPARENT
                        );
                    }
                } catch (Exception ignored) {}
                if (!(p.getParent() instanceof View)) break;
                p = (View) p.getParent();
                guard++;
            }
        }
    }

    private void openWhatsNew() {
        // WhatsNewActivity uses WebView which is not supported on Wear OS — skip on watch.
        try {
            if (com.fadcam.utils.RuntimeCompat.isWatchDevice(requireContext())) return;
        } catch (Exception ignored) {}
        android.content.Intent intent = new android.content.Intent(requireContext(), com.fadcam.ui.WhatsNewActivity.class);
        startActivity(intent);
    }

    private void openTipsPicker() {
        // Use the new TipsCarouselFragment for better tips display
        TipsCarouselFragment tipsCarousel = TipsCarouselFragment.newInstance();
        tipsCarousel.show(getParentFragmentManager(), "tips_carousel");
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        SideSheet.onDrawerDismissed(
                dialog instanceof android.app.Dialog ? (android.app.Dialog) dialog : getDialog());
        android.app.Dialog rawDialog = dialog instanceof android.app.Dialog
                ? (android.app.Dialog) dialog : getDialog();
        if (!SideSheet.consumeSuppressedCloseHaptic(rawDialog)) {
            try {
                com.fadcam.Utils.vibrateSidebarOpenClose(requireContext());
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void dismiss() {
        if (SideSheet.closeDrawerAnimated(getDialog(), this::finishDismiss)) return;
        super.dismiss();
    }

    @Override
    public void dismissAllowingStateLoss() {
        if (SideSheet.closeDrawerAnimated(getDialog(), this::finishDismissAllowingStateLoss)) return;
        super.dismissAllowingStateLoss();
    }

    private void finishDismiss() {
        super.dismiss();
    }

    private void finishDismissAllowingStateLoss() {
        super.dismissAllowingStateLoss();
    }

    @Override
    public int getTheme() {
        return R.style.FadCamDrawerDialogTheme;
    }

    private void setupUpdateCards(@NonNull View view) {
        android.widget.LinearLayout section = view.findViewById(R.id.update_available_section);
        if (section == null) return;
        com.fadcam.services.UpdateCheckService.UpdateCheckResult r =
                com.fadcam.services.UpdateCheckService.getLastResult();
        FLog.d("UpdateSidebar", "setupUpdateCards r=" + (r == null ? "null"
                : ("stable=" + r.hasStable + " beta=" + r.hasBeta + " pro=" + r.hasPro)));
        if (r == null) {
            // Fresh process / check not run yet: run it now (off UI thread) and rebuild.
            section.setVisibility(View.GONE);
            new Thread(() -> {
                try {
                    com.fadcam.services.UpdateCheckService.checkForUpdate(getAppVersion());
                } catch (Exception e) {
                    FLog.w("UpdateSidebar", "fallback check failed", e);
                }
                if (getView() != null) {
                    getView().post(() -> {
                        if (getView() != null) setupUpdateCards(getView());
                    });
                }
            }).start();
            return;
        }
        if (!r.hasAnyUpdate()) { section.setVisibility(View.GONE); return; }
        section.setVisibility(View.VISIBLE);

        String cur = getAppVersion();

        if (r.hasStable) setupCard(view, R.id.card_update_stable, R.id.tv_stable_version,
                cur, r.stableVersion, () -> {
                    UpdateAvailableBottomSheet.newInstance(r.stableVersion, "", r.stableUrl)
                            .show(getParentFragmentManager(), "UpdateSheet");
                    dismiss();
                });
        else hideCard(view, R.id.card_update_stable);

        if (r.hasBeta) setupCard(view, R.id.card_update_beta, R.id.tv_beta_version,
                cur, r.betaVersion, () -> {
                    BetaUpdateBottomSheet.newInstance(r.betaVersion, r.betaUrl, cur)
                            .show(getParentFragmentManager(), "BetaSheet");
                    dismiss();
                });
        else hideCard(view, R.id.card_update_beta);

        if (r.hasPro) setupCard(view, R.id.card_update_pro, R.id.tv_pro_version,
                cur, r.proVersion, () -> {
                    ProUpdateBottomSheet.newInstance(r.proVersion, r.proUrl, cur)
                            .show(getParentFragmentManager(), "ProSheet");
                    dismiss();
                });
        else hideCard(view, R.id.card_update_pro);
    }

    private void setupCard(View v, int cardId, int verId, String cur, String latest, Runnable onClick) {
        View c = v.findViewById(cardId);
        android.widget.TextView t = v.findViewById(verId);
        if (c == null || t == null) return;
        String text = "v" + cur + "  >>  v" + latest;
        android.text.SpannableString sp = new android.text.SpannableString(text);
        int curEnd = ("v" + cur).length();
        
        // Determine colors based on card type
        int currentColor = com.fadcam.theme.FadCamThemeRegistry.color(
                requireContext(), R.attr.fadStatusError);
        int newColor = com.fadcam.theme.FadCamThemeRegistry.color(
                requireContext(), R.attr.fadStatusSuccess);
        
        if (cardId == R.id.card_update_pro) {
            currentColor = 0xFFFFFFFF;  // White for Pro current version
            newColor = 0xFFFFD700;      // Gold for Pro new version
        }
        
        sp.setSpan(new android.text.style.ForegroundColorSpan(currentColor), 0, curEnd, 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(newColor), curEnd, text.length(), 0);
        t.setText(sp);
        c.setVisibility(View.VISIBLE);
        c.setOnClickListener(ignored -> onClick.run());
        if (c instanceof android.view.ViewGroup && ((android.view.ViewGroup)c).getChildCount() > 0) {
            com.fadcam.utils.ShimmerEffectHelper.applyShimmerEffect(((android.view.ViewGroup)c).getChildAt(0));
        }
    }

    private void hideCard(View v, int cardId) { View c = v.findViewById(cardId); if (c != null) c.setVisibility(View.GONE); }

    private String getAppVersion() {
        try { return requireActivity().getPackageManager().getPackageInfo(requireActivity().getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }
}
