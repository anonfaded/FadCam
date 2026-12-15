package com.fadcam.ui;

import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.R;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.FLog;

/**
 * SettingsHomeFragment
 * Lightweight entry point replacing the monolithic SettingsFragment.
 * Shows grouped navigation rows with a mode selector popup to filter
 * settings between FadCam, FadRec (Screen Recording), FadMic, or All.
 */
public class SettingsHomeFragment extends BaseFragment {

    /** Set by the home sidebar "See all mini apps" row; consumed on next show to scroll to the Mini Apps section. */
    public static volatile boolean sScrollToMiniApps = false;

    public enum SettingsMode { ALL, FADCAM, FADREC }

    private SettingsMode currentMode = SettingsMode.ALL;
    private android.content.SharedPreferences.OnSharedPreferenceChangeListener prefListener;
    private com.fadcam.SharedPreferencesManager prefManager;

    // View references for mode-specific groups
    private View dividerAfterVideo;
    private View dividerAfterAudio;
    private View dividerAfterWatermark;

    private View groupVideoQuick;
    private View groupAudioQuick;
    private View groupWatermarkFrame;   // the FrameLayout wrapping watermark row + badge
    private View groupScreenRecording;
    private View dividerBeforeScreenRec;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_settings_home, container, false);
        configureLiteHides(root);
        bindCrossPromo(root);

        setupModeSelector(root);
        setupRowHandlers(root);
        wireAppInlineRows(root);
        cacheGroupReferences(root);

        // Apply initial filter
        applyModeFilter(SettingsMode.ALL, root);
        refreshAppInlineValues(root);

        // Request focus on first settings row for D-pad navigation (TV support)
        root.post(() -> {
            View firstFocusable = findFirstFocusableView(root.findViewById(R.id.group_readme));
            if (firstFocusable != null) {
                firstFocusable.requestFocus();
            }
        });

        return root;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        prefManager = prefs;
        prefListener = (sp, key) -> {
            if (!"show_trash_in_settings".equals(key)) return;
            FLog.d("TrashDebug", "prefListener fired: show=" + (prefManager != null && prefManager.isShowTrashInSettings()));
            View sectionTrash = getView() != null ? getView().findViewById(R.id.section_trash) : null;
            if (sectionTrash != null) {
                sectionTrash.setVisibility(shouldShowTrashSection() ? View.VISIBLE : View.GONE);
            }
        };
        prefs.sharedPreferences.registerOnSharedPreferenceChangeListener(prefListener);
        FLog.d("TrashDebug", "listener registered, initial show=" + prefs.isShowTrashInSettings());
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        FLog.d("TrashDebug", "onHiddenChanged hidden=" + hidden + " pref=" + (prefManager != null ? prefManager.isShowTrashInSettings() : "null"));
        if (!hidden && getView() != null && prefManager != null) {
            View sectionTrash = getView().findViewById(R.id.section_trash);
            FLog.d("TrashDebug", "onHiddenChanged sectionTrash=" + (sectionTrash != null) + " show=" + shouldShowTrashSection());
            if (sectionTrash != null) {
                sectionTrash.setVisibility(shouldShowTrashSection() ? View.VISIBLE : View.GONE);
            }
        }
        if (!hidden) {
            maybeScrollToMiniApps();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // The App Lock session can become locked while this tab is in the
        // background. Recompute the Trash row so it is not advertised while
        // Records is locked.
        if (getView() != null) {
            View sectionTrash = getView().findViewById(R.id.section_trash);
            if (sectionTrash != null) {
                sectionTrash.setVisibility(shouldShowTrashSection() ? View.VISIBLE : View.GONE);
            }
        }
        maybeScrollToMiniApps();
    }

    /**
     * The Trash screen is part of the Records tab's protected area. While that
     * area is locked, Settings must not advertise that Trash exists; after the
     * session is unlocked the normal preference takes over again.
     */
    private boolean shouldShowTrashSection() {
        if (prefManager == null && getContext() != null) {
            prefManager = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        }
        if (prefManager == null || !prefManager.isShowTrashInSettings()) {
            return false;
        }
        return !com.fadcam.security.TabLock.isLocked(
                requireContext(), com.fadcam.security.TabLock.TAB_RECORDS);
    }

    /** Scrolls the settings content to the Mini Apps section when requested by the home sidebar. */
    private void maybeScrollToMiniApps() {
        if (!sScrollToMiniApps) return;
        sScrollToMiniApps = false;
        View view = getView();
        if (view == null) return;
        androidx.core.widget.NestedScrollView scroll = view.findViewById(R.id.content_scroll);
        View header = view.findViewById(R.id.header_mini_apps);
        if (scroll == null || header == null) return;
        // Post so the layout is measured before scrolling (fresh fragment attach case)
        view.post(() -> {
            if (getView() == null) return;
            androidx.core.widget.NestedScrollView s = getView().findViewById(R.id.content_scroll);
            View h = getView().findViewById(R.id.header_mini_apps);
            if (s != null && h != null) {
                s.smoothScrollTo(0, h.getTop());
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (prefListener != null && prefManager != null) {
            prefManager.sharedPreferences.unregisterOnSharedPreferenceChangeListener(prefListener);
        }
        prefListener = null;
        prefManager = null;
    }

    /** Setup the mode selector button that opens a custom popup. */
    private void setupModeSelector(View root) {
        View modeBtn = root.findViewById(R.id.mode_selector_btn);
        if (modeBtn == null) return;

        modeBtn.setOnClickListener(v -> showModePopup(v));
    }

    /** Show the custom mode selector popup anchored below the header button. */
    private void showModePopup(View anchor) {
        View popupView = LayoutInflater.from(requireContext())
                .inflate(R.layout.mode_selector_popup, null);

        // A popup with a wrap-content root measured under UNSPECIFIED expands to the
        // screen width because the inner rows use match_parent. Pin the compact width
        // explicitly so the menu stays a small anchored panel.
        int popupWidth = getResources().getDimensionPixelSize(
                R.dimen.settings_mode_popup_width);

        PopupWindow popup = new PopupWindow(
                popupView,
                popupWidth,
                LayoutParams.WRAP_CONTENT,
                true
        );
        popup.setBackgroundDrawable(new ColorDrawable(0x00000000));
        popup.setOutsideTouchable(true);
        popup.setElevation(4f);

        // Set check states
        updatePopupChecks(popupView, currentMode);

        // Click handlers
        popupView.findViewById(R.id.mode_all).setOnClickListener(v -> {
            currentMode = SettingsMode.ALL;
            updatePopupChecks(popupView, currentMode);
            animatePopupDismiss(popup, popupView);
            updateModeSelectorUI();
            applyModeFilter(currentMode);
        });
        popupView.findViewById(R.id.mode_fadcam).setOnClickListener(v -> {
            currentMode = SettingsMode.FADCAM;
            updatePopupChecks(popupView, currentMode);
            animatePopupDismiss(popup, popupView);
            updateModeSelectorUI();
            applyModeFilter(currentMode);
        });
        if (com.fadcam.BuildConfig.LITE_EDITION) {
            android.view.View fadRecOption = popupView.findViewById(R.id.mode_fadrec);
            if (fadRecOption != null) fadRecOption.setVisibility(android.view.View.GONE);
        } else {
            popupView.findViewById(R.id.mode_fadrec).setOnClickListener(v -> {
            currentMode = SettingsMode.FADREC;
            updatePopupChecks(popupView, currentMode);
            animatePopupDismiss(popup, popupView);
            updateModeSelectorUI();
            applyModeFilter(currentMode);
        });
        }

        // Position popup below the anchor button, centred on its compact width.
        int[] anchorPos = new int[2];
        anchor.getLocationOnScreen(anchorPos);
        popupView.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(
                        popupWidth, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(
                        0, android.view.View.MeasureSpec.UNSPECIFIED));
        int x = anchorPos[0] + anchor.getWidth() / 2 - popupWidth / 2;
        int y = anchorPos[1] + anchor.getHeight() + 4;

        popup.showAtLocation(anchor, android.view.Gravity.TOP | android.view.Gravity.START, x, y);

        // Animate popup entrance
        animatePopupEnter(popupView);
    }

    /** Animate the popup entrance with scale + fade */
    private void animatePopupEnter(View popupView) {
        popupView.setAlpha(0f);
        popupView.setScaleX(0.9f);
        popupView.setScaleY(0.9f);
        popupView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    /** Animate the popup dismissal with scale + fade */
    private void animatePopupDismiss(PopupWindow popup, View popupView) {
        popupView.animate()
                .alpha(0f)
                .scaleX(0.95f)
                .scaleY(0.95f)
                .setDuration(120)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> popup.dismiss())
                .start();
    }

    private void updatePopupChecks(View popupView, SettingsMode mode) {
        TextView checkAll = popupView.findViewById(R.id.check_all);
        TextView checkFadCam = popupView.findViewById(R.id.check_fadcam);
        TextView checkFadRec = popupView.findViewById(R.id.check_fadrec);

        if (checkAll != null)
            checkAll.setText(mode == SettingsMode.ALL ? "check_circle" : "radio_button_unchecked");
        if (checkFadCam != null)
            checkFadCam.setText(mode == SettingsMode.FADCAM ? "check_circle" : "radio_button_unchecked");
        if (checkFadRec != null)
            checkFadRec.setText(mode == SettingsMode.FADREC ? "check_circle" : "radio_button_unchecked");

        int accent = com.fadcam.theme.FadCamThemeRegistry.color(
                requireContext(), R.attr.fadAccentForeground);
        int grey = com.fadcam.theme.FadCamThemeRegistry.color(
                requireContext(), R.attr.fadForegroundTertiary);
        if (checkAll != null) checkAll.setTextColor(mode == SettingsMode.ALL ? accent : grey);
        if (checkFadCam != null) checkFadCam.setTextColor(mode == SettingsMode.FADCAM ? accent : grey);
        if (checkFadRec != null) checkFadRec.setTextColor(mode == SettingsMode.FADREC ? accent : grey);
    }

    /** Update the header button text/icon to reflect current mode. */
    private void updateModeSelectorUI() {
        View root = getView();
        if (root == null) return;

        TextView modeText = root.findViewById(R.id.mode_selector_text);
        android.widget.TextView modeIconText = root.findViewById(R.id.mode_selector_icon_text);
        ImageView modeIconImage = root.findViewById(R.id.mode_selector_icon_image);

        if (modeText != null) {
            switch (currentMode) {
                case ALL: modeText.setText(getString(R.string.settings_tab_all)); break;
                case FADCAM: modeText.setText(getString(R.string.settings_tab_fadcam)); break;
                case FADREC: modeText.setText(getString(R.string.settings_tab_fadrec)); break;
            }
        }
        // Toggle between material icon text (All/FadCam) and drawable image (FadRec)
        // so the header button always shows the exact same icon as the popup dropdown.
        if (modeIconText != null && modeIconImage != null) {
            if (currentMode == SettingsMode.FADREC) {
                modeIconText.setVisibility(View.GONE);
                modeIconImage.setVisibility(View.VISIBLE);
            } else {
                modeIconImage.setVisibility(View.GONE);
                modeIconText.setVisibility(View.VISIBLE);
                switch (currentMode) {
                    case ALL: modeIconText.setText("apps"); break;
                    case FADCAM: modeIconText.setText("videocam"); break;

                }
            }
        }
    }

    /** Filter visibility of settings groups based on selected mode, with smooth animations. */
    void applyModeFilter(SettingsMode mode) {
        applyModeFilter(mode, getView());
    }

    /** Filter with explicit root view — use this from onCreateView. */
    private void applyModeFilter(SettingsMode mode, View rootView) {
        if (rootView == null) return;

        boolean showVideo = (mode == SettingsMode.ALL || mode == SettingsMode.FADCAM);
        boolean showAudio = (mode == SettingsMode.ALL || mode == SettingsMode.FADCAM);
        boolean showWatermark = (mode == SettingsMode.ALL || mode == SettingsMode.FADCAM);
        boolean showScreenRec = (mode == SettingsMode.ALL || mode == SettingsMode.FADREC);

        // Collect all animatable views with their target visibility
        java.util.List<ViewAnim> viewAnims = new java.util.ArrayList<>();
        addViewAnim(viewAnims, groupVideoQuick, showVideo);
        addViewAnim(viewAnims, dividerAfterVideo, showVideo);
        addViewAnim(viewAnims, groupAudioQuick, showAudio);
        addViewAnim(viewAnims, dividerAfterAudio, showAudio);
        addViewAnim(viewAnims, groupWatermarkFrame, showWatermark);
        addViewAnim(viewAnims, dividerAfterWatermark, showWatermark);
        addViewAnim(viewAnims, groupScreenRecording, showScreenRec);
        addViewAnim(viewAnims, dividerBeforeScreenRec, showScreenRec);

        // Animate items together: hide all first, then show all
        // This creates a unified transition instead of cascading row-by-row
        final java.util.List<View> toHide = new java.util.ArrayList<>();
        final java.util.List<View> toShow = new java.util.ArrayList<>();

        for (ViewAnim va : viewAnims) {
            if (va.view == null) continue;
            if (va.targetVisible && va.view.getVisibility() == View.VISIBLE) continue;
            if (!va.targetVisible && va.view.getVisibility() == View.GONE) continue;

            if (va.targetVisible) {
                toShow.add(va.view);
            } else {
                toHide.add(va.view);
            }
        }

        // Hide views first — all together with same duration
        for (View v : toHide) {
            v.animate()
                    .alpha(0f)
                    .setDuration(140)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> v.setVisibility(View.GONE))
                    .start();
        }

        // Show views after hide animations complete — all fade in together
        int showDelay = 100;
        for (View v : toShow) {
            v.setVisibility(View.VISIBLE);
            v.setAlpha(0f);
            v.animate()
                    .alpha(1f)
                    .setStartDelay(showDelay)
                    .setDuration(180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        }

        // Remove trailing dividers after animations complete
        int totalDuration = showDelay + 220;
        rootView.postDelayed(this::fixTrailingDividers, totalDuration);
    }

    private static class ViewAnim {
        final View view;
        final boolean targetVisible;
        ViewAnim(View view, boolean targetVisible) {
            this.view = view;
            this.targetVisible = targetVisible;
        }
    }

    private void addViewAnim(java.util.List<ViewAnim> list, View v, boolean visible) {
        if (v != null) list.add(new ViewAnim(v, visible));
    }

    /** Hide any divider that is immediately followed by GONE rows or is the last visible item. */
    private void fixTrailingDividers() {
        fixTrailingDividerInGroup(dividerAfterVideo, groupAudioQuick);
        fixTrailingDividerInGroup(dividerAfterAudio, groupWatermarkFrame);
        fixTrailingDividerInGroup(dividerAfterWatermark, groupScreenRecording);
        fixTrailingDividerInGroup(dividerBeforeScreenRec, groupScreenRecording);
    }

    private void fixTrailingDividerInGroup(View divider, View nextRow) {
        if (divider == null || divider.getVisibility() != View.VISIBLE) return;
        // Hide divider if next row is also GONE
        if (nextRow != null && nextRow.getVisibility() == View.GONE) {
            divider.setVisibility(View.GONE);
        }
    }

    /** Cache references to groups and their dividers for filtering. */
    private void cacheGroupReferences(View root) {
        groupVideoQuick = root.findViewById(R.id.group_video_quick);
        groupAudioQuick = root.findViewById(R.id.group_audio_quick);

        // Watermark is wrapped in FrameLayout — find the parent FrameLayout
        View watermarkRow = root.findViewById(R.id.group_watermark_quick);
        if (watermarkRow != null && watermarkRow.getParent() instanceof ViewGroup) {
            groupWatermarkFrame = (View) watermarkRow.getParent();
        }
        groupScreenRecording = root.findViewById(R.id.group_screen_recording);

        // Find dividers by position: they are View elements between rows inside the card
        LinearLayout card = root.findViewById(R.id.group_card_quick_access);
        if (card != null) {
            int childCount = card.getChildCount();
            for (int i = 0; i < childCount - 1; i++) {
                View child = card.getChildAt(i);
                if (child instanceof View && !(child instanceof LinearLayout) && child.getId() == View.NO_ID) {
                    // This is a divider — identify which one by what comes before/after
                    View prev = i > 0 ? card.getChildAt(i - 1) : null;
                    View next = i + 1 < childCount ? card.getChildAt(i + 1) : null;

                    if (prev instanceof FrameLayout) {
                        // Divider after watermark FrameLayout
                        if (dividerAfterWatermark == null) dividerAfterWatermark = child;
                    } else if (next != null && next.getId() == R.id.group_screen_recording) {
                        dividerBeforeScreenRec = child;
                    } else if (prev instanceof LinearLayout && prev.getId() == R.id.group_video_quick) {
                        dividerAfterVideo = child;
                    } else if (prev instanceof LinearLayout && prev.getId() == R.id.group_audio_quick) {
                        dividerAfterAudio = child;
                    }
                }
            }
        }
    }

    /** Wire click handlers for all settings rows. */
    private void setupRowHandlers(View root) {
        View searchBtn = root.findViewById(R.id.settings_search_btn);
        if (searchBtn != null) {
            searchBtn.setOnClickListener(v ->
                    android.widget.Toast.makeText(requireContext(),
                            R.string.settings_search_coming_soon, android.widget.Toast.LENGTH_SHORT).show());
        }
        bindRow(root, R.id.row_haptics_settings,
                () -> openSubFragment(new HapticsSettingsFragment()));

        // Downloadable assets manager. Full-only: Lite has no downloadable components, so the
        // row is hidden rather than opening an empty screen.
        android.view.View assetRow = root.findViewById(R.id.row_asset_manager);
        if (assetRow != null) {
            if (com.fadcam.BuildConfig.LITE_EDITION) {
                assetRow.setVisibility(android.view.View.GONE);
            } else {
                bindRow(root, R.id.row_asset_manager,
                        () -> openSubFragment(createAssetManager()));
            }
        }

        bindRow(root, R.id.group_appearance, () -> openSubFragment(new AppearanceSettingsFragment()));
        bindRow(root, R.id.group_video_quick, () -> openSubFragment(new VideoSettingsFragment()));
        bindRow(root, R.id.group_video_player_settings, () -> openSubFragment(new VideoPlayerSettingsFragment()));
        bindRow(root, R.id.group_audio_quick, () -> openSubFragment(new AudioSettingsFragment()));
        if (com.fadcam.BuildConfig.LITE_EDITION) {
            // Screen recording (FadRec) is Full-only in Lite
            android.view.View screenRecRow = root.findViewById(R.id.group_screen_recording);
            if (screenRecRow != null) screenRecRow.setVisibility(android.view.View.GONE);
        } else {
            bindRow(root, R.id.group_screen_recording, () -> {
                androidx.fragment.app.Fragment f = com.fadcam.FeatureRegistry.features()
                        .createScreenRecordingSettingsFragment();
                if (f != null) openSubFragment(f);
            });
        }
        bindRow(root, R.id.group_storage, () -> openSubFragment(new StorageSettingsFragment()));
        bindRow(root, R.id.group_security, () -> openSubFragment(new SecuritySettingsFragment()));
        bindRow(root, R.id.group_motion_lab, () -> {
            // Full-only screen; Lite already hides this row.
            androidx.fragment.app.Fragment f =
                    com.fadcam.FeatureRegistry.features().createMotionLabFragment();
            if (f != null) {
                openSubFragment(f);
            }
        });
        if (com.fadcam.BuildConfig.LITE_EDITION) {
            // Motion Lab + Digital Forensics depend on the Full-only OpenCV/AI
            // stack, so both rows are hidden. Haptics and Automation stay visible.
            android.view.View motionRow = root.findViewById(R.id.group_motion_lab);
            if (motionRow != null) motionRow.setVisibility(android.view.View.GONE);
            android.view.View motionDivider = root.findViewById(R.id.divider_motion_lab);
            if (motionDivider != null) motionDivider.setVisibility(android.view.View.GONE);
            android.view.View forensicsRow = root.findViewById(R.id.group_digital_forensics);
            if (forensicsRow != null) forensicsRow.setVisibility(android.view.View.GONE);
            android.view.View forensicsDivider = root.findViewById(R.id.divider_digital_forensics);
            if (forensicsDivider != null) forensicsDivider.setVisibility(android.view.View.GONE);
        } else {
            bindRow(root, R.id.group_digital_forensics, () -> {
                androidx.fragment.app.Fragment f = com.fadcam.FeatureRegistry.features()
                        .createForensicsSettingsFragment();
                if (f != null) openSubFragment(f);
            });
        }
        bindRow(root, R.id.group_thermal_guardian, () -> {
            android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show();
        });
        bindRow(root, R.id.group_audio_vision, () -> {
            android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show();
        });
        bindRow(root, R.id.group_scheduled_recording, () -> {
            android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show();
        });
        bindRow(root, R.id.group_profiles, () -> {
            android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show();
        });
        bindRow(root, R.id.group_automation, () -> openSubFragment(new AutomationSettingsFragment()));
        bindRow(root, R.id.group_widgets, () -> openSubFragment(new ShortcutsSettingsFragment()));
        bindRow(root, R.id.group_notifications, () -> openSubFragment(new NotificationSettingsFragment()));
        bindRow(root, R.id.group_prefs_backup, () -> {
            new PrefsBackupBottomSheetFragment().show(
                getParentFragmentManager(), "prefs_backup");
        });
        // App section rows (onboarding/auto-update/debug) are wired in wireAppInlineRows()
        setupMiniAppCards(root);
        equalizeMiniCardRows(root);
        bindRow(root, R.id.group_watermark_quick, () -> openSubFragment(new WatermarkSettingsFragment()));
        bindRow(root, R.id.group_about, () -> openSubFragment(new AboutFragment()));
        bindRow(root, R.id.group_review, () -> launchReview());
        bindRow(root, R.id.group_report_issue, () -> openIssueTracker());
        bindRow(root, R.id.group_follow_x, () -> openUrl("https://x.com/anon_faded"));
        bindRow(root, R.id.group_discord, () -> openUrl("https://discord.gg/kvAZvdkuuN"));
        bindRow(root, R.id.group_readme, () -> openReadmeDialog());

        // Tutorial YouTube CTA
        View tutorialYt = root.findViewById(R.id.group_tutorials_youtube);
        if (tutorialYt != null) {
            tutorialYt.setOnClickListener(v -> {
                try {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://www.youtube.com/@fadseclab")));
                } catch (Exception e) {
                    FLog.w("SettingsHome", "Could not open YouTube", e);
                }
            });
        }

        // Trash section
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        prefManager = prefs;
        View sectionTrash = root.findViewById(R.id.section_trash);
        if (sectionTrash != null) {
            sectionTrash.setVisibility(shouldShowTrashSection() ? View.VISIBLE : View.GONE);
        }

        bindRow(root, R.id.group_trash, () -> {
            try {
                OverlayNavUtil.show(requireActivity(),
                    new com.fadcam.ui.TrashFragment(), "trash_from_settings");
            } catch (Exception e) {
                FLog.w("SettingsHome", "Failed to open Trash", e);
            }
        });

        View hideTrashBtn = root.findViewById(R.id.group_trash_hide);
        if (hideTrashBtn != null) {
            hideTrashBtn.setOnClickListener(v -> {
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.trash_settings_hide_dialog_title)
                        .setMessage(R.string.trash_settings_hide_dialog_message)
                        .setPositiveButton(R.string.trash_settings_hide_dialog_confirm, (d, w) -> {
                            prefs.setShowTrashInSettings(false);
                            if (sectionTrash != null) sectionTrash.setVisibility(View.GONE);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        }

        // Promo card — whole card opens App Store
        bindRow(root, R.id.group_ios_promo, () -> openUrl("https://apps.apple.com/app/id6778121848"));
    }

    private void openUrl(String url) {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url)));
        } catch (Exception e) {
            FLog.w("SettingsHome", "Could not open URL", e);
        }
    }

    /** Hides Full-only settings surfaces in the Lite edition. */
    /**
     * Points the promo card at the OTHER edition.
     *
     * <p>The card previously advertised the full app inside the full app, and the Lite build
     * inherited that same copy and the full app's icon. Each edition now advertises the other:
     * the full build points at FadCam Lite, and Lite points at the full app.</p>
     */
    private void bindCrossPromo(View root) {
        final boolean lite = com.fadcam.BuildConfig.LITE_EDITION;

        View card = root.findViewById(R.id.group_full_promo);
        if (card != null) {
            final String url = lite
                    ? "https://github.com/anonfaded/FadCam"
                    : "https://github.com/anonfaded/FadCam-Lite";
            card.setOnClickListener(v -> {
                try {
                    android.content.Intent i = new android.content.Intent(
                            android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url));
                    startActivity(i);
                } catch (Exception e) {
                    FLog.w("SettingsHome", "Failed to open cross-promo link", e);
                }
            });
        }

        android.widget.TextView header = root.findViewById(R.id.tv_full_promo_header);
        if (header != null) {
            header.setText(lite ? R.string.fadcam_full_title : R.string.lite_promo_header);
        }
        android.widget.TextView title = root.findViewById(R.id.tv_full_promo_title);
        if (title != null) {
            title.setText(lite ? R.string.fadcam_card_title : R.string.lite_promo_title);
        }
        android.widget.TextView subtitle = root.findViewById(R.id.tv_full_promo_subtitle);
        if (subtitle != null) {
            subtitle.setText(lite ? R.string.fadcam_full_subtitle : R.string.lite_promo_subtitle);
        }

        // Each edition advertises the OTHER app, using that app's launcher icon.
        android.widget.ImageView icon = root.findViewById(R.id.iv_full_promo_icon);
        if (icon != null) {
            // Lite build -> advertise Full (mipmap/ic_launcher is flavour-overridden, so it is
            // already the Full artwork there). Full build -> advertise Lite, using the Lite
            // app icon from design-assets (the only Lite launcher art visible to a Full build).
            icon.setImageResource(lite
                    ? com.fadcam.R.mipmap.ic_launcher
                    : R.drawable.ic_lite_app_icon);
        }
    }

    private void configureLiteHides(View root) {
        if (!com.fadcam.BuildConfig.LITE_EDITION) return;
        // The screen-recording row can be re-shown by the settings-mode animation later
        root.post(() -> {
            android.view.View screenRec = root.findViewById(R.id.group_screen_recording);
            if (screenRec != null) screenRec.setVisibility(android.view.View.GONE);
        });
        int[] ids = {R.id.mode_selector_btn, R.id.group_screen_recording,
                // Downloadable assets manager is Full-only: hide its section header too,
                // otherwise an empty "Download manager" heading is left behind.
                R.id.header_downloads, R.id.group_card_downloads,
                // Full-only advanced rows; Lite keeps Advanced for Haptics + Automation.
                R.id.group_motion_lab, R.id.divider_motion_lab,
                R.id.group_digital_forensics, R.id.divider_digital_forensics,
                // Placeholder "Coming soon" rows and the dividers above them.
                R.id.group_thermal_guardian, R.id.divider_thermal_guardian,
                R.id.group_audio_vision, R.id.divider_audio_vision,
                R.id.group_scheduled_recording, R.id.divider_scheduled_recording,
                R.id.group_profiles, R.id.divider_profiles,
                R.id.header_mini_apps,
                R.id.group_mini_torch, R.id.group_mini_compass, R.id.group_mini_sound_meter,
                R.id.group_mini_sensor, R.id.group_mini_speedometer, R.id.group_mini_clinometer,
                R.id.group_mini_qr_scanner, R.id.group_mini_pedometer, R.id.group_mini_metal_detector,
                R.id.group_mini_parking_marker, R.id.group_mini_qr_generator};
        int[] miniIds = {R.id.group_mini_torch, R.id.group_mini_compass, R.id.group_mini_sound_meter,
                R.id.group_mini_sensor, R.id.group_mini_speedometer, R.id.group_mini_clinometer,
                R.id.group_mini_qr_scanner, R.id.group_mini_pedometer, R.id.group_mini_metal_detector,
                R.id.group_mini_parking_marker, R.id.group_mini_qr_generator};
        java.util.Set<android.view.View> miniParents = new java.util.HashSet<>();
        for (int id : ids) {
            android.view.View v = root.findViewById(id);
            if (v == null) continue;
            v.setVisibility(android.view.View.GONE);
        }
        // Only mini-app CARD includes hide their row container (so no empty boxes remain);
        // regular rows just hide themselves to avoid collapsing larger sections.
        for (int id : miniIds) {
            android.view.View v = root.findViewById(id);
            if (v == null) continue;
            android.view.ViewParent p = v.getParent();
            if (p instanceof android.view.ViewGroup) {
                miniParents.add((android.view.View) p);
            }
        }
        for (android.view.View p : miniParents) {
            p.setVisibility(android.view.View.GONE);
        }
    }

    private void setupMiniAppCards(View root) {
        // Mini apps are Full-only in Lite
        if (com.fadcam.BuildConfig.LITE_EDITION) {
            android.view.View header = root.findViewById(R.id.header_mini_apps);
            if (header != null) header.setVisibility(android.view.View.GONE);
            int[] miniCardIds = {R.id.group_mini_torch, R.id.group_mini_compass, R.id.group_mini_sound_meter,
                    R.id.group_mini_sensor, R.id.group_mini_speedometer, R.id.group_mini_clinometer,
                    R.id.group_mini_qr_scanner, R.id.group_mini_pedometer, R.id.group_mini_metal_detector};
            for (int id : miniCardIds) {
                android.view.View card = root.findViewById(id);
                if (card != null) card.setVisibility(android.view.View.GONE);
            }
            return;
        }
        setupMiniCard(root, R.id.group_mini_torch, R.string.mini_app_torch_title,
                R.string.mini_app_torch_desc, "flashlight_on", 0, () -> {
            try {
                com.fadcam.FeatureRegistry.features().openTorchTool(requireActivity());
            } catch (Exception e) {
                FLog.w("SettingsHome", "Failed to open torch", e);
            }
        });
        setupMiniCard(root, R.id.group_mini_compass, R.string.mini_app_compass_title,
                R.string.mini_app_compass_desc, "explore", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "compass"));
        setupMiniCard(root, R.id.group_mini_sound_meter, R.string.mini_app_sound_meter_title,
                R.string.mini_app_sound_meter_desc, "graphic_eq", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "sound_meter"));
        setupMiniCard(root, R.id.group_mini_sensor, R.string.mini_app_sensor_dashboard_title,
                R.string.mini_app_sensor_dashboard_desc, "sensors", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "sensor_dashboard"));
        setupMiniCard(root, R.id.group_mini_speedometer, R.string.mini_app_speedometer_title,
                R.string.mini_app_speedometer_desc, "speed", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "speedometer"));
        setupMiniCard(root, R.id.group_mini_clinometer, R.string.mini_app_clinometer_title,
                R.string.mini_app_clinometer_desc, "architecture", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "clinometer"));
        setupMiniCard(root, R.id.group_mini_qr_scanner, R.string.mini_app_qr_scanner_title,
                R.string.mini_app_qr_scanner_desc, "qr_code_scanner", 0, // no "Soon" badge — it's ready
                () -> {
                    com.fadcam.FeatureRegistry.features().openQrScanner(requireContext());
                });
        setupMiniCard(root, R.id.group_mini_pedometer, R.string.mini_app_pedometer_title,
                R.string.mini_app_pedometer_desc, "directions_walk", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "pedometer"));
        setupMiniCard(root, R.id.group_mini_metal_detector, R.string.mini_app_metal_detector_title,
                R.string.mini_app_metal_detector_desc, "travel_explore", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "metal_detector"));
        setupMiniCard(root, R.id.group_mini_parking_marker, R.string.mini_app_parking_marker_title,
                R.string.mini_app_parking_marker_desc, "location_on", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "parking_marker"));
        setupMiniCard(root, R.id.group_mini_qr_generator, R.string.mini_app_qr_generator_title,
                R.string.mini_app_qr_generator_desc, "qr_code_2", R.string.mini_app_coming_soon,
                () -> HomeSidebarFragment.showMiniAppComingSoon(this, "qr_generator"));
    }

    private void bindRow(View root, int id, Runnable action) {
        View v = root.findViewById(id);
        if (v != null) v.setOnClickListener(x -> action.run());
    }

    private void setupMiniCard(View root, int cardId, int titleRes, int descRes, String icon, int badgeRes, Runnable action) {
        View card = root.findViewById(cardId);
        if (card == null) return;
        TextView iconTv = card.findViewById(R.id.mini_card_icon);
        if (iconTv != null) iconTv.setText(icon);
        TextView titleTv = card.findViewById(R.id.mini_card_title);
        if (titleTv != null) titleTv.setText(titleRes);
        TextView descTv = card.findViewById(R.id.mini_card_desc);
        if (descTv != null) descTv.setText(descRes);
        TextView badgeTv = card.findViewById(R.id.mini_card_badge);
        if (badgeTv != null) {
            if (badgeRes != 0) {
                badgeTv.setText(badgeRes);
                badgeTv.setVisibility(View.VISIBLE);
            } else {
                badgeTv.setVisibility(View.GONE);
            }
        }
        card.setOnClickListener(v -> action.run());
    }

    private void equalizeMiniCardRows(View root) {
        root.post(() -> {
            int[][] rows = {
                {R.id.group_mini_torch, R.id.group_mini_qr_scanner, R.id.group_mini_sound_meter},
                {R.id.group_mini_sensor, R.id.group_mini_speedometer, R.id.group_mini_clinometer},
                {R.id.group_mini_compass, R.id.group_mini_pedometer, R.id.group_mini_metal_detector},
                {R.id.group_mini_parking_marker, R.id.group_mini_qr_generator}
            };
            for (int[] row : rows) {
                int maxHeight = 0;
                View[] cards = new View[row.length];
                for (int i = 0; i < row.length; i++) {
                    cards[i] = root.findViewById(row[i]);
                    if (cards[i] != null) {
                        maxHeight = Math.max(maxHeight, cards[i].getMeasuredHeight());
                    }
                }
                if (maxHeight == 0) continue;
                for (View card : cards) {
                    if (card != null) {
                        ViewGroup.LayoutParams lp = card.getLayoutParams();
                        lp.height = maxHeight;
                        card.setLayoutParams(lp);
                    }
                }
            }
        });
    }

    /**
     * Instantiates the Full-only download manager without naming it here, so Lite compiles
     * and links this file without pulling in a class it does not ship.
     */
    private Fragment createAssetManager() {
        try {
            return (Fragment) Class.forName("com.fadcam.ui.AssetManagerFragment")
                    .getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            throw new IllegalStateException("asset manager unavailable in this build", e);
        }
    }

    private void openSubFragment(Fragment fragment) {
        OverlayNavUtil.show(requireActivity(), fragment, fragment.getClass().getSimpleName());
    }

    /**
     * FadCam is not distributed on Google Play, so there is no store listing to rate. The
     * review row opens the project's Google Form inside the app, in {@link WebViewActivity},
     * so the user never leaves FadCam unless they choose to via the overflow menu.
     */
    private void launchReview() {
        ConfirmLinkBottomSheet.newInstance(
                getString(R.string.review_dialog_title),
                getString(R.string.review_confirm_message),
                "https://forms.gle/DvUoc1v9kB2bkFiS6")
                .show(getChildFragmentManager(), "confirm_review");
    }

    /**
     * Issues live in the repo that matches this build: Lite reports to the Lite repo so its
     * board stays about Lite, everything else reports to the main FadCam repo.
     */
    private void openIssueTracker() {
        String url = com.fadcam.BuildConfig.LITE_EDITION
                ? "https://github.com/anonfaded/FadCam-Lite/issues"
                : "https://github.com/anonfaded/FadCam/issues";
        ConfirmLinkBottomSheet.newInstance(
                getString(R.string.report_dialog_title),
                getString(R.string.report_confirm_message),
                url)
                .show(getChildFragmentManager(), "confirm_report");
    }

    /**
     * Opens a FadCam-owned link inside the app. These pages are part of the product
     * (feedback form, issue tracker), so an in-app browser is less jarring than handing
     * the user off to whichever browser is installed. {@link WebViewActivity} exposes an
     * overflow action for the user who does want the real browser.
     */
    private void openInAppBrowser(String title, String url) {
        android.content.Intent intent =
                new android.content.Intent(requireContext(), WebViewActivity.class);
        intent.putExtra(WebViewActivity.EXTRA_URL, url);
        intent.putExtra(WebViewActivity.EXTRA_TITLE, title);
        startActivity(intent);
    }


    /** Open the README dialog. */
    private void openReadmeDialog() {
        new ReadmeBottomSheetFragment().show(getChildFragmentManager(), "readme");
    }

    /** Refresh inline value TextViews in settings rows (e.g. resolution subtitle). */
    private void refreshAppInlineValues(View root) {
        android.widget.TextView vOn = root.findViewById(R.id.value_onboarding);
        android.widget.TextView vAuto = root.findViewById(R.id.value_auto_update);
        android.widget.TextView vDebug = root.findViewById(R.id.value_debug_logging);
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        if (vOn != null) { vOn.setText(prefs.isShowOnboarding() ? getString(R.string.universal_enable) : getString(R.string.universal_disable)); }
        boolean auto = prefs.sharedPreferences.getBoolean("auto_update_check_enabled", true);
        if (vAuto != null) { vAuto.setText(auto ? getString(R.string.universal_enable) : getString(R.string.universal_disable)); }
        if (vDebug != null) { vDebug.setText(prefs.isDebugLoggingEnabled() ? getString(R.string.universal_enable) : getString(R.string.universal_disable)); }
    }

    private void wireAppInlineRows(View root) {
        View rowOnboarding = root.findViewById(R.id.group_onboarding);
        if (rowOnboarding != null) { rowOnboarding.setOnClickListener(v -> showOnboardingSwitchSheet()); }
        View rowAutoUpdate = root.findViewById(R.id.group_auto_update);
        if (rowAutoUpdate != null) { rowAutoUpdate.setOnClickListener(v -> showAutoUpdateSwitchSheet()); }
        View rowDebug = root.findViewById(R.id.group_debug_logging);
        if (rowDebug != null) {
            rowDebug.setOnClickListener(v -> {
                DebugLogBottomSheetFragment sheet = DebugLogBottomSheetFragment.newInstance();
                sheet.show(getParentFragmentManager(), "debug_log_tools");
            });
        }
    }

    private void showOnboardingSwitchSheet() {
        final String resultKey = "picker_result_onboarding";
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        boolean enabled = prefs.isShowOnboarding();
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)) {
                boolean state = b.getBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE);
                if (state) { prefs.sharedPreferences.edit().putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, false).apply(); }
                prefs.setShowOnboarding(state);
                refreshAppInlineValues(requireView());
            }
        });
        String helper = getString(R.string.note_onboarding);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceWithSwitch(
                getString(R.string.setting_onboarding_title), new java.util.ArrayList<>(), null, resultKey, helper,
                getString(R.string.setting_onboarding_title), enabled);
        sheet.show(getParentFragmentManager(), "onboarding_switch_sheet");
    }

    private void showAutoUpdateSwitchSheet() {
        final String resultKey = "picker_result_auto_update";
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        boolean enabled = prefs.sharedPreferences.getBoolean("auto_update_check_enabled", true);
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)) {
                boolean state = b.getBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE);
                prefs.sharedPreferences.edit().putBoolean("auto_update_check_enabled", state).apply();
                refreshAppInlineValues(requireView());
            }
        });
        // Name the exact repo this build reads, so the link in the note is the real feed
        // rather than a hardcoded guess that could drift from BuildConfig.
        String helper = getString(R.string.note_auto_update_check,
                com.fadcam.BuildConfig.UPDATE_REPO);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceWithSwitch(
                getString(R.string.setting_auto_update_check_title), new java.util.ArrayList<>(), null, resultKey, helper,
                getString(R.string.setting_auto_update_check_title), enabled);
        sheet.show(getParentFragmentManager(), "auto_update_switch_sheet");
    }

    private void showDebugLoggingSwitchSheet() {
        final String resultKey = "picker_result_debug_logging";
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(requireContext());
        boolean enabled = prefs.isDebugLoggingEnabled();
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)) {
                boolean state = b.getBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE);
                prefs.sharedPreferences.edit().putBoolean(com.fadcam.Constants.PREF_DEBUG_DATA, state).apply();
                refreshAppInlineValues(requireView());
            }
        });
        String helper = getString(R.string.note_debug_detailed);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceWithSwitch(
                getString(R.string.setting_debug_title), new java.util.ArrayList<>(), null, resultKey, helper,
                getString(R.string.setting_debug_title), enabled);
        sheet.show(getParentFragmentManager(), "debug_logging_switch_sheet");
    }

    /**
     * Handle D-pad/remote control key events for TV/Remote support.
     * Provides navigation for settings rows on TV devices.
     */
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        View view = getView();
        if (view == null) return false;
        
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_UP: {
                View currentFocus = view.findFocus();
                if (currentFocus == null) {
                    return view.requestFocus();
                }
                View next = currentFocus.focusSearch(android.view.View.FOCUS_UP);
                if (next != null && next != currentFocus) {
                    return next.requestFocus();
                }
                return false;
            }
            
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN: {
                View currentFocus = view.findFocus();
                if (currentFocus == null) {
                    return view.requestFocus();
                }
                View next = currentFocus.focusSearch(android.view.View.FOCUS_DOWN);
                if (next != null && next != currentFocus) {
                    return next.requestFocus();
                }
                return false;
            }
            
            case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
            case android.view.KeyEvent.KEYCODE_ENTER: {
                View focused = view.findFocus();
                if (focused != null && focused.isClickable()) {
                    focused.performClick();
                    return true;
                }
                return false;
            }
            
            default:
                return false;
        }
    }

    /**
     * Find first focusable view in hierarchy (for D-pad support).
     */
    private View findFirstFocusableView(View view) {
        if (view == null) return null;
        if (view.isFocusable() && view.getVisibility() == android.view.View.VISIBLE) {
            return view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findFirstFocusableView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
