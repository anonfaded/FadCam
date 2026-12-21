package com.fadcam.ui;

import android.content.Context;
import android.content.Intent;
import android.app.PendingIntent;
import android.content.IntentSender;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.R;
import com.fadcam.shortcuts.QuickTilesManager;
import com.fadcam.shortcuts.ShortcutsManager;
import com.fadcam.shortcuts.ShortcutsPreferences;

import org.json.JSONObject;

/**
 * ShortcutsSettingsFragment
 * Full-screen settings screen listing Start/Stop/Torch shortcuts. Clicking the
 * icon pins to home.
 * Row click uses the unified PickerBottomSheetFragment to confirm pin.
 */
public class ShortcutsSettingsFragment extends Fragment {

    private View widgetPreviewContainer;
    private Handler previewUpdateHandler = new Handler(Looper.getMainLooper());
    private Runnable previewUpdateRunnable;

    private static final class TileSpec {
        final String id;
        final int titleRes;
        final int descRes;
        final int iconRes;
        /** 0 when the tile has no default subtitle (video recording). */
        final int defaultSubtitleRes;

        TileSpec(String id, int titleRes, int descRes, int iconRes, int defaultSubtitleRes) {
            this.id = id;
            this.titleRes = titleRes;
            this.descRes = descRes;
            this.iconRes = iconRes;
            this.defaultSubtitleRes = defaultSubtitleRes;
        }
    }

    private final TileSpec recordingTileSpec = new TileSpec(
            com.fadcam.shortcuts.QuickTilesManager.ID_RECORDING_TILE,
            R.string.quick_tile_video_title,
            R.string.quick_tile_video_desc,
            R.drawable.ic_qs_tile_videocam_back,
            R.string.qs_tile_recording_subtitle);
    private final TileSpec screenRecordingTileSpec = new TileSpec(
            com.fadcam.shortcuts.QuickTilesManager.ID_SCREEN_RECORDING_TILE,
            R.string.quick_tile_screen_title,
            R.string.quick_tile_screen_desc,
            R.drawable.screen_recorder,
            R.string.qs_tile_fadrec_subtitle);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_shortcuts, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        // Init image picker for custom shortcut icons
        initImagePicker();
        View back = view.findViewById(R.id.back_button);
        if (back != null) {
            back.setOnClickListener(v -> OverlayNavUtil.dismissWithBackFeedback(requireActivity(), v));
        }

        TextView helper = view.findViewById(R.id.shortcuts_helper);
        if (helper != null) {
            // The MacroDroid template belongs to the footer, not as a separate floating row.
            android.text.SpannableString footer = new android.text.SpannableString(
                    getString(R.string.shortcuts_helper_text)
                            + "\n\n"
                            + getString(R.string.shortcuts_macrodroid_template));
            android.text.util.Linkify.addLinks(footer, android.text.util.Linkify.WEB_URLS);
            helper.setText(footer);
            helper.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            helper.setLinkTextColor(com.fadcam.theme.FadCamThemeRegistry.color(
                    requireContext(), R.attr.fadAccentForeground));
            helper.setHighlightColor(android.graphics.Color.TRANSPARENT);
        }
        // Ensure dynamic shortcuts reflect current customization when opening screen
        try {
            new ShortcutsManager(requireContext()).publishAllDynamic();
        } catch (Throwable ignored) {
        }

        wireShortcutRow(view, R.id.cell_toggle, R.id.icon_toggle, R.drawable.toggle_recording_shortcut,
                getString(R.string.shortcut_toggle_recording),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingToggleActivity"),
                ShortcutsManager.ID_TOGGLE);
        wireShortcutRow(view, R.id.cell_start, R.id.icon_start, R.drawable.start_back_shortcut,
                getString(R.string.shortcut_start_back),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_BACK),
                ShortcutsManager.ID_START);
        wireShortcutRow(view, R.id.cell_start_front, R.id.icon_start_front, R.drawable.start_front_shortcut,
                getString(R.string.shortcut_start_front),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_FRONT),
                ShortcutsManager.ID_START_FRONT);
        wireShortcutRow(view, R.id.cell_start_current, R.id.icon_start_current, R.drawable.start_current_shortcut,
                getString(R.string.shortcut_start_current),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_CURRENT),
                ShortcutsManager.ID_START_CURRENT);
        wireShortcutRow(view, R.id.cell_start_dual, R.id.icon_start_dual, R.drawable.start_dual_shortcut,
                getString(R.string.shortcut_start_dual),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_DUAL),
                ShortcutsManager.ID_START_DUAL);
        wireShortcutRow(view, R.id.cell_stop, R.id.icon_stop, R.drawable.stop_shortcut,
                getString(R.string.stop_recording),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.RecordingStopActivity"),
                ShortcutsManager.ID_STOP);
        wireShortcutRow(view, R.id.cell_torch, R.id.icon_torch, R.drawable.flashlight_shortcut,
                getString(R.string.torch_shortcut_short_label),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.TorchToggleActivity"),
                ShortcutsManager.ID_TORCH);
        wireShortcutRow(view, R.id.cell_camera_switch, R.id.icon_camera_switch, R.drawable.camera_switch_shortcut,
                getString(R.string.shortcut_camera_switch),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.CameraSwitchActivity"),
                ShortcutsManager.ID_CAMERA_SWITCH);
        wireShortcutRow(view, R.id.cell_photo, R.id.icon_photo, R.drawable.fadshot_shortcut,
                getString(R.string.shortcut_take_photo),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.PhotoCaptureActivity"),
                ShortcutsManager.ID_SHOT);
        wireShortcutRow(view, R.id.cell_photo_front, R.id.icon_photo_front, R.drawable.fadshot_front_shortcut,
                getString(R.string.shortcut_take_photo_front),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.PhotoCaptureActivity")
                        .putExtra(com.fadcam.PhotoCaptureActivity.EXTRA_SHORTCUT_PHOTO_CAMERA_MODE,
                                com.fadcam.PhotoCaptureActivity.PHOTO_CAMERA_MODE_FRONT),
                ShortcutsManager.ID_SHOT_FRONT);
        wireShortcutRow(view, R.id.cell_screenshot, R.id.icon_screenshot, R.drawable.fadrec_screenshot_shortcut,
                getString(R.string.shortcut_take_screenshot),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.ScreenShotCaptureActivity"),
                ShortcutsManager.ID_SCREENSHOT);

        // Quick Settings tiles share the same customization model as shortcuts.
        bindTileRows(view);

        // Unify ripple/click: handle click on parent container only
        View widgetCell = view.findViewById(R.id.cell_widget_clock);
        View.OnClickListener widgetClick = v -> showClockWidgetSheet();
        if (widgetCell != null)
            widgetCell.setOnClickListener(widgetClick);

        // Initialize preview with current preferences
        updatePreview();
    }

    private void wireShortcutRow(View root, int rowId, int iconId, int iconRes, String title, Intent intent,
            String shortcutId) {
        LinearLayout row = root.findViewById(rowId);
        ImageView icon = root.findViewById(iconId);
        TextView label = root.findViewById(titleIdFor(rowId));
        // Also show immutable codename/purpose under the label if a dedicated subtitle
        // view exists
        TextView subtitle = null;
        if (rowId == R.id.cell_toggle) {
            subtitle = root.findViewById(R.id.subtitle_toggle);
        } else if (rowId == R.id.cell_start) {
            subtitle = root.findViewById(R.id.subtitle_start);
        } else if (rowId == R.id.cell_start_front) {
            subtitle = root.findViewById(R.id.subtitle_start_front);
        } else if (rowId == R.id.cell_start_current) {
            subtitle = root.findViewById(R.id.subtitle_start_current);
        } else if (rowId == R.id.cell_start_dual) {
            subtitle = root.findViewById(R.id.subtitle_start_dual);
        } else if (rowId == R.id.cell_stop) {
            subtitle = root.findViewById(R.id.subtitle_stop);
        } else if (rowId == R.id.cell_torch) {
            subtitle = root.findViewById(R.id.subtitle_torch);
        } else if (rowId == R.id.cell_camera_switch) {
            subtitle = root.findViewById(R.id.subtitle_camera_switch);
        } else if (rowId == R.id.cell_photo) {
            subtitle = root.findViewById(R.id.subtitle_photo);
        } else if (rowId == R.id.cell_photo_front) {
            subtitle = root.findViewById(R.id.subtitle_photo_front);
        } else if (rowId == R.id.cell_screenshot) {
            subtitle = root.findViewById(R.id.subtitle_screenshot);
        }
        // Apply custom label/icon if present
        ShortcutsPreferences sp = new ShortcutsPreferences(requireContext());
        String custom = sp.getCustomLabel(shortcutId);
        if (label != null)
            label.setText(custom != null ? custom : title);
        if (subtitle != null) {
            // Descriptive 1-2 word badge (title case, never full caps), distinct
            // from the row title so users instantly see what the shortcut does.
            String badgeText = badgeTextFor(shortcutId);
            subtitle.setText(badgeText);
            subtitle.setVisibility(View.VISIBLE);
            // Badge color matches the shortcut's icon color (consistency rule).
            if (ShortcutsManager.ID_TOGGLE.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_white);
            } else if (ShortcutsManager.ID_START.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_blue);
            } else if (ShortcutsManager.ID_START_FRONT.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_purple);
            } else if (ShortcutsManager.ID_START_CURRENT.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_green);
            } else if (ShortcutsManager.ID_START_DUAL.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_cyan);
            } else if (ShortcutsManager.ID_STOP.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_red);
            } else if (ShortcutsManager.ID_TORCH.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_orange);
            } else if (ShortcutsManager.ID_SHOT.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_white);
            } else if (ShortcutsManager.ID_SHOT_FRONT.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_teal);
            } else if (ShortcutsManager.ID_SCREENSHOT.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_orange);
            } else if (ShortcutsManager.ID_CAMERA_SWITCH.equals(shortcutId)) {
                subtitle.setBackgroundResource(R.drawable.badge_pink);
            }
        }
        if (icon != null)
            loadShortcutIconInto(icon, shortcutId, iconRes);

        // NOTE: NO click listener on the icon itself. A clickable child consumes
        // the touch, so the parent cell never enters the pressed state and its
        // ripple never shows (the "no visual feedback" bug). Taps on the icon
        // fall through to the row, which shows the ripple and opens the sheet.
        if (row != null) {
            row.setOnClickListener(v -> showShortcutSheet(title, shortcutId, iconRes, intent));
        }
    }

    private int titleIdFor(int rowId) {
        if (rowId == R.id.cell_toggle)
            return R.id.title_toggle;
        if (rowId == R.id.cell_start)
            return R.id.title_start;
        if (rowId == R.id.cell_start_front)
            return R.id.title_start_front;
        if (rowId == R.id.cell_start_current)
            return R.id.title_start_current;
        if (rowId == R.id.cell_start_dual)
            return R.id.title_start_dual;
        if (rowId == R.id.cell_stop)
            return R.id.title_stop;
        if (rowId == R.id.cell_torch)
            return R.id.title_torch;
        if (rowId == R.id.cell_camera_switch)
            return R.id.title_camera_switch;
        if (rowId == R.id.cell_photo_front)
            return R.id.title_photo_front;
        if (rowId == R.id.cell_screenshot)
            return R.id.title_screenshot;
        return R.id.title_photo;
    }

    // Removed codename display; using concise badges instead.

    private void requestPin(String shortcutId, String defaultLabel, int iconRes, Intent intent) {
        Context ctx = requireContext();
        ShortcutsManager sm = new ShortcutsManager(ctx);
        if (!sm.isPinSupported()) {
            android.widget.Toast.makeText(ctx, R.string.widgets_pin_unsupported, android.widget.Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        ShortcutInfoCompat infoPin = sm.buildShortcutForPin(shortcutId, intent, iconRes, defaultLabel);
        ShortcutInfoCompat infoBase = sm.buildShortcut(shortcutId, intent, iconRes, defaultLabel);
        // Push both base and pin ids as dynamic to override any static fallback paths
        try {
            java.util.List<ShortcutInfoCompat> list = new java.util.ArrayList<>();
            list.add(infoBase);
            list.add(infoPin);
            for (ShortcutInfoCompat s : list) {
                androidx.core.content.pm.ShortcutManagerCompat.pushDynamicShortcut(ctx, s);
            }
            // Update too, so pinned shortcuts refresh immediately on some launchers
            androidx.core.content.pm.ShortcutManagerCompat.updateShortcuts(ctx, list);
        } catch (Throwable ignored) {
        }
        sm.requestPin(infoPin);
    }

    private void showShortcutSheet(String title, String shortcutId, int iconRes, Intent intent) {
        final String resultKey = "picker_result_pin_" + shortcutId;
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("pin".equals(selected)) {
                    requestPin(shortcutId, title, iconRes, intent);
                } else if ("customize".equals(selected)) {
                    showCustomizeShortcutSheet(shortcutId, title, iconRes, intent);
                }
            }
        });
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        // Leading icon is the shortcut icon; trailing is external-link indicator
        items.add(new com.fadcam.ui.picker.OptionItem("pin", getString(R.string.shortcuts_add_to_home), (String) null,
                null, iconRes, R.drawable.ic_open_in_new));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "customize",
                getString(R.string.shortcuts_customize_title),
                getString(R.string.shortcuts_customize_subtitle),
                null,
                R.drawable.ic_settings,
                R.drawable.ic_arrow_right));
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        title, items, null, resultKey,
                        getString(R.string.shortcuts_sheet_helper) + "\n" + getShortcutPurposeLine(shortcutId));
        // Hide selection check; we only show trailing external-link icon
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        // Pass grid mode false, but we want to show the shortcut icon prominently in
        // the title area by setting header icon view if supported
        // As a simple approach, we prefix title with an inline space and rely on icon
        // in option; alternative is to extend picker layout (deferred)
        sheet.show(getParentFragmentManager(), "pin_sheet_" + shortcutId);
    }

    // method(showCustomizeShortcutSheet)-----------
    private void showCustomizeShortcutSheet(String shortcutId, String defaultLabel, int defaultIconRes, Intent intent) {
        final String resultKey = "picker_result_customize_" + shortcutId;
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("rename".equals(selected)) {
                    promptRename(shortcutId, defaultLabel);
                } else if ("change_icon".equals(selected)) {
                    // Show source picker: choose from app icons or from gallery
                    showChangeIconSourceSheet(shortcutId);
                } else if ("reset".equals(selected)) {
                    ShortcutsManager sm = new ShortcutsManager(requireContext());
                    sm.reset(shortcutId);
                    sm.publishAllDynamic();
                    refreshShortcutRows();
                }
            }
        });
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        // We avoid unknown drawable ids by passing null leading icons
        items.add(new com.fadcam.ui.picker.OptionItem("rename", getString(R.string.shortcuts_customize_action_rename),
                null, null, null, R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem("change_icon",
                getString(R.string.shortcuts_customize_action_change_icon), null, null, null,
                R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem("reset", getString(R.string.shortcuts_customize_action_reset),
                null, null, null, null));
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        getString(R.string.shortcuts_customize_title), items, null, resultKey,
                        getString(R.string.shortcuts_customize_sheet_desc));
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "customize_" + shortcutId);
    }
    // method(showCustomizeShortcutSheet)-----------

    // method(showChangeIconSourceSheet)-----------
    private void showChangeIconSourceSheet(String shortcutId) {
        final String resultKey = "picker_result_icon_source_" + shortcutId;
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String sel = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("from_app_icons".equals(sel)) {
                    // Open grid of app icons and save selected as shortcut icon
                    ShortcutIconGridBottomSheet sheet = new ShortcutIconGridBottomSheet(iconResId -> {
                        ShortcutsManager sm = new ShortcutsManager(requireContext());
                        if (sm.setCustomIconFromResId(shortcutId, iconResId)) {
                            sm.publishAllDynamic();
                            refreshShortcutRows();
                        }
                    });
                    sheet.show(getParentFragmentManager(), "shortcut_icon_grid_" + shortcutId);
                } else if ("from_gallery".equals(sel)) {
                    pendingIconShortcutId = shortcutId;
                    pendingIconIsTile = false;
                    if (imagePickerLauncher != null) {
                        imagePickerLauncher.launch(new String[] { "image/*" });
                    }
                }
            }
        });
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem("from_app_icons",
                getString(R.string.shortcuts_choose_from_app_icons), null, null, R.drawable.ic_theme, null));
        items.add(new com.fadcam.ui.picker.OptionItem("from_gallery", getString(R.string.shortcuts_choose_from_gallery),
                null, null, R.drawable.ic_open_in_new, null));
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        getString(R.string.shortcuts_choose_icon_title), items, null, resultKey,
                        getString(R.string.shortcuts_choose_icon_desc));
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "icon_source_" + shortcutId);
    }
    // method(showChangeIconSourceSheet)-----------

    private void promptRename(String shortcutId, String defaultLabel) {
        ShortcutsPreferences sp = new ShortcutsPreferences(requireContext());
        String current = sp.getCustomLabel(shortcutId);

        // Use unified InputActionBottomSheetFragment instead of
        // TextInputBottomSheetFragment
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newInput(
                getString(R.string.shortcuts_customize_dialog_title),
                current != null ? current : defaultLabel,
                defaultLabel,
                getString(R.string.shortcuts_rename_action_title),
                getString(R.string.shortcuts_rename_action_subtitle),
                R.drawable.ic_edit_cut,
                getString(R.string.shortcuts_rename_helper) + "\n" + getShortcutPurposeLine(shortcutId));

        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override
            public void onInputConfirmed(String input) {
                // Persist empty as clearing customization to fall back to default
                ShortcutsManager sm = new ShortcutsManager(requireContext());
                sm.setCustomLabel(shortcutId, (input != null && !input.trim().isEmpty()) ? input.trim() : null);
                sm.publishAllDynamic();
                refreshShortcutRows();
                sheet.dismiss();
            }

            @Override
            public void onResetConfirmed() {
                // Not used in this context, but required by interface
            }

            @Override
            public void onImportConfirmed(JSONObject json) {
                // Not used in this context, but required by interface
            }
        });

        sheet.show(getParentFragmentManager(), "rename_" + shortcutId);
    }

    /** Descriptive 1-2 word badge per shortcut (title case, consistent with icons). */
    private String badgeTextFor(String shortcutId) {
        if (ShortcutsManager.ID_TOGGLE.equals(shortcutId)) {
            return "Rec";
        } else if (ShortcutsManager.ID_START.equals(shortcutId)) {
            return "Back";
        } else if (ShortcutsManager.ID_START_FRONT.equals(shortcutId)) {
            return "Front";
        } else if (ShortcutsManager.ID_START_CURRENT.equals(shortcutId)) {
            return "Current";
        } else if (ShortcutsManager.ID_START_DUAL.equals(shortcutId)) {
            return "Dual";
        } else if (ShortcutsManager.ID_STOP.equals(shortcutId)) {
            return "Stop";
        } else if (ShortcutsManager.ID_TORCH.equals(shortcutId)) {
            return "Torch";
        } else if (ShortcutsManager.ID_SHOT.equals(shortcutId)) {
            return "FadShot Back";
        } else if (ShortcutsManager.ID_SHOT_FRONT.equals(shortcutId)) {
            return "FadShot Front";
        } else if (ShortcutsManager.ID_SCREENSHOT.equals(shortcutId)) {
            return "Screen Rec";
        } else if (ShortcutsManager.ID_CAMERA_SWITCH.equals(shortcutId)) {
            return "Switch";
        }
        return "Shortcut";
    }

    private String getShortcutPurposeLine(String shortcutId) {
        if (ShortcutsManager.ID_TOGGLE.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_toggle);
        } else if (ShortcutsManager.ID_START.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_start);
        } else if (ShortcutsManager.ID_START_FRONT.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_start_front);
        } else if (ShortcutsManager.ID_START_CURRENT.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_start_current);
        } else if (ShortcutsManager.ID_START_DUAL.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_start_dual);
        } else if (ShortcutsManager.ID_CAMERA_SWITCH.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_camera_switch);
        } else if (ShortcutsManager.ID_STOP.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_stop);
        } else if (ShortcutsManager.ID_SHOT.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_photo);
        } else if (ShortcutsManager.ID_SHOT_FRONT.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_photo_front);
        } else if (ShortcutsManager.ID_SCREENSHOT.equals(shortcutId)) {
            return getString(R.string.shortcut_purpose_screenshot);
        } else {
            return getString(R.string.shortcut_purpose_torch);
        }
    }

    // ── Quick Settings tiles ─────────────────────────────────────────────

    private void bindTileRows(@Nullable View root) {
        if (root == null) root = getView();
        if (root == null) return;

        wireTileRow(root, R.id.cell_tile_record, R.id.icon_tile_record,
                R.id.title_tile_record, recordingTileSpec);

        boolean screenAvailable = QuickTilesManager.isAvailable(
                requireContext(), QuickTilesManager.ID_SCREEN_RECORDING_TILE);
        View screenRow = root.findViewById(R.id.cell_tile_screen);
        if (screenRow != null) {
            screenRow.setVisibility(screenAvailable ? View.VISIBLE : View.GONE);
        }
        if (screenAvailable) {
            wireTileRow(root, R.id.cell_tile_screen, R.id.icon_tile_screen,
                    R.id.title_tile_screen, screenRecordingTileSpec);
        }
    }

    private void wireTileRow(View root, int rowId, int iconId, int titleId, TileSpec spec) {
        LinearLayout row = root.findViewById(rowId);
        ImageView icon = root.findViewById(iconId);
        TextView title = root.findViewById(titleId);
        if (row == null) return;

        String custom = QuickTilesManager.getCustomLabel(requireContext(), spec.id);
        String titleText = custom != null && !custom.trim().isEmpty()
                ? custom : getString(spec.titleRes);
        if (title != null) {
            title.setText(titleText);
        }
        row.setContentDescription(titleText + ". " + getString(spec.descRes));
        if (icon != null) {
            loadTileIconInto(icon, spec);
        }
        row.setOnClickListener(v -> showTileSheet(spec));
    }

    private void loadTileIconInto(ImageView imageView, TileSpec spec) {
        ShortcutsPreferences prefs = new ShortcutsPreferences(requireContext());
        boolean custom = prefs.getCustomIconRes(spec.id) != 0
                || prefs.getCustomIconPath(spec.id) != null;
        if (custom) {
            loadShortcutIconInto(imageView, spec.id, spec.iconRes);
        } else {
            int tint = com.fadcam.theme.FadCamThemeRegistry.color(
                    requireContext(), R.attr.fadForegroundPrimary);
            ShortcutIconUtils.setRoundedIcon(requireContext(), imageView, spec.iconRes, tint);
        }
    }

    private void showTileSheet(TileSpec spec) {
        final String resultKey = "picker_result_tile_" + spec.id;
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("add".equals(selected)) {
                    addTileToQuickSettings(spec);
                } else if ("customize".equals(selected)) {
                    showCustomizeTileSheet(spec);
                }
            }
        });

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "add",
                getString(R.string.quick_tile_add_action),
                getString(R.string.quick_tile_add_action_subtitle),
                null,
                spec.iconRes,
                R.drawable.ic_open_in_new,
                null,
                null,
                null,
                null,
                null,
                null,
                true));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "customize",
                getString(R.string.shortcuts_customize_title),
                getString(R.string.shortcuts_customize_subtitle),
                null,
                R.drawable.ic_settings,
                R.drawable.ic_arrow_right));

        String title = QuickTilesManager.resolveLabel(
                requireContext(), spec.id, getString(spec.titleRes)).toString();
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                        title, items, null, resultKey,
                        getString(R.string.quick_tile_sheet_helper) + "\n" + getString(spec.descRes));
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "tile_sheet_" + spec.id);
    }

    private void addTileToQuickSettings(TileSpec spec) {
        Context ctx = requireContext();
        if (!QuickTilesManager.isAvailable(ctx, spec.id)) return;
        if (!QuickTilesManager.canRequestAddTile()) {
            if (QuickTilesManager.openQuickSettingsPanel(ctx)) {
                // Let the shade finish expanding, then show the short next step over it.
                Context app = ctx.getApplicationContext();
                new Handler(Looper.getMainLooper()).postDelayed(() ->
                        android.widget.Toast.makeText(app,
                                R.string.quick_tile_add_legacy_opened,
                                android.widget.Toast.LENGTH_LONG).show(), 350);
            } else {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                        .setTitle(R.string.quick_tile_add_action)
                        .setMessage(R.string.quick_tile_add_legacy_instructions)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
            }
            return;
        }
        CharSequence label = QuickTilesManager.resolveLabel(
                ctx, spec.id, getString(spec.titleRes));
        QuickTilesManager.requestAddTile(requireActivity(), spec.id, label, spec.iconRes, result -> {
            if (!isAdded()) return;
            int messageRes = 0;
            if (result == QuickTilesManager.RESULT_TILE_ADDED) {
                messageRes = R.string.quick_tile_added;
            } else if (result == QuickTilesManager.RESULT_TILE_ALREADY_ADDED) {
                messageRes = R.string.quick_tile_already_added;
            } else if (result >= QuickTilesManager.ERROR_BASE) {
                messageRes = R.string.quick_tile_add_failed;
            }
            if (messageRes != 0) {
                android.widget.Toast.makeText(requireContext(), messageRes,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showCustomizeTileSheet(TileSpec spec) {
        final String resultKey = "picker_result_customize_tile_" + spec.id;
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("rename".equals(selected)) {
                    promptRenameTile(spec);
                } else if ("subtitle".equals(selected)) {
                    promptRenameTileSubtitle(spec);
                } else if ("change_icon".equals(selected)) {
                    showChangeTileIconSourceSheet(spec);
                } else if ("reset".equals(selected)) {
                    QuickTilesManager.reset(requireContext(), spec.id);
                    refreshTileRows();
                }
            }
        });

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "rename", getString(R.string.shortcuts_customize_action_rename),
                null, null, null, R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "subtitle", getString(R.string.quick_tile_customize_action_subtitle),
                tileSubtitleSummary(spec), null, null, R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "change_icon", getString(R.string.shortcuts_customize_action_change_icon),
                null, null, null, R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "reset", getString(R.string.shortcuts_customize_action_reset),
                null, null, null, null));

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                        getString(R.string.shortcuts_customize_title), items, null, resultKey,
                        getString(R.string.quick_tile_customize_sheet_desc));
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "customize_tile_" + spec.id);
    }

    private void promptRenameTile(TileSpec spec) {
        String current = QuickTilesManager.getCustomLabel(requireContext(), spec.id);
        String defaultLabel = getString(spec.titleRes);
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newInput(
                getString(R.string.quick_tile_rename_dialog_title),
                current != null ? current : defaultLabel,
                defaultLabel,
                getString(R.string.shortcuts_rename_action_title),
                getString(R.string.shortcuts_rename_action_subtitle),
                R.drawable.ic_edit_cut,
                getString(R.string.quick_tile_rename_helper) + "\n" + getString(spec.descRes));

        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override
            public void onInputConfirmed(String input) {
                QuickTilesManager.setCustomLabel(requireContext(), spec.id,
                        (input != null && !input.trim().isEmpty()) ? input.trim() : null);
                refreshTileRows();
                sheet.dismiss();
            }

            @Override
            public void onResetConfirmed() {
            }

            @Override
            public void onImportConfirmed(JSONObject json) {
            }
        });
        sheet.show(getParentFragmentManager(), "rename_tile_" + spec.id);
    }

    private String tileSubtitleSummary(TileSpec spec) {
        String custom = QuickTilesManager.getCustomSubtitle(requireContext(), spec.id);
        if (custom != null) {
            return custom.isEmpty()
                    ? getString(R.string.quick_tile_subtitle_none) : custom;
        }
        if (spec.defaultSubtitleRes != 0) {
            return getString(spec.defaultSubtitleRes);
        }
        return getString(R.string.quick_tile_subtitle_none);
    }

    private void promptRenameTileSubtitle(TileSpec spec) {
        String defaultText = spec.defaultSubtitleRes != 0
                ? getString(spec.defaultSubtitleRes) : "";
        String custom = QuickTilesManager.getCustomSubtitle(requireContext(), spec.id);
        String initial = custom != null ? custom : defaultText;
        InputActionBottomSheetFragment sheet = InputActionBottomSheetFragment.newInput(
                getString(R.string.quick_tile_subtitle_dialog_title),
                initial,
                defaultText,
                getString(R.string.quick_tile_subtitle_action_title),
                getString(R.string.quick_tile_subtitle_action_subtitle),
                R.drawable.ic_edit_cut,
                getString(R.string.quick_tile_subtitle_helper) + "\n" + getString(spec.descRes));

        sheet.setCallbacks(new InputActionBottomSheetFragment.Callbacks() {
            @Override
            public void onInputConfirmed(String input) {
                String trimmed = input != null ? input.trim() : "";
                if (trimmed.isEmpty()) {
                    // Stored empty marker = explicitly hide the SystemUI subtitle row.
                    QuickTilesManager.setCustomSubtitle(requireContext(), spec.id, "");
                } else if (!defaultText.isEmpty() && trimmed.equals(defaultText)) {
                    // Typing the default back restores the service's own default subtitle.
                    QuickTilesManager.clearCustomSubtitle(requireContext(), spec.id);
                } else {
                    QuickTilesManager.setCustomSubtitle(requireContext(), spec.id, trimmed);
                }
                refreshTileRows();
                sheet.dismiss();
            }

            @Override
            public void onResetConfirmed() {
            }

            @Override
            public void onImportConfirmed(JSONObject json) {
            }
        });
        sheet.show(getParentFragmentManager(), "subtitle_tile_" + spec.id);
    }

    private void showChangeTileIconSourceSheet(TileSpec spec) {
        final String resultKey = "picker_result_tile_icon_source_" + spec.id;
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String sel = b.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("from_app_icons".equals(sel)) {
                    ShortcutIconGridBottomSheet sheet = new ShortcutIconGridBottomSheet(iconResId -> {
                        if (QuickTilesManager.setCustomIconFromResId(
                                requireContext(), spec.id, iconResId)) {
                            refreshTileRows();
                        }
                    }, R.string.quick_tile_choose_icon_title, R.string.quick_tile_choose_icon_desc);
                    sheet.show(getParentFragmentManager(), "tile_icon_grid_" + spec.id);
                } else if ("from_gallery".equals(sel)) {
                    pendingIconShortcutId = spec.id;
                    pendingIconIsTile = true;
                    if (imagePickerLauncher != null) {
                        // Tiles are monochrome masks, so offer only PNG (transparent icons).
                        imagePickerLauncher.launch(new String[] { "image/png" });
                    }
                }
            }
        });

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "from_app_icons", getString(R.string.shortcuts_choose_from_app_icons),
                null, null, R.drawable.ic_theme, null));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "from_gallery", getString(R.string.shortcuts_choose_from_gallery),
                null, null, R.drawable.ic_open_in_new, null));
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                        getString(R.string.quick_tile_choose_icon_title), items, null, resultKey,
                        getString(R.string.quick_tile_choose_icon_desc));
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "tile_icon_source_" + spec.id);
    }

    private void refreshTileRows() {
        bindTileRows(getView());
    }

    private void refreshShortcutRows() {
        View view = getView();
        if (view == null)
            return;
        // Toggle recording
        wireShortcutRow(view, R.id.cell_toggle, R.id.icon_toggle, R.drawable.toggle_recording_shortcut,
                getString(R.string.shortcut_toggle_recording),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingToggleActivity"),
                ShortcutsManager.ID_TOGGLE);
        // Start
        wireShortcutRow(view, R.id.cell_start, R.id.icon_start, R.drawable.start_back_shortcut,
                getString(R.string.shortcut_start_back),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_BACK),
                ShortcutsManager.ID_START);
        wireShortcutRow(view, R.id.cell_start_front, R.id.icon_start_front, R.drawable.start_front_shortcut,
                getString(R.string.shortcut_start_front),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_FRONT),
                ShortcutsManager.ID_START_FRONT);
        wireShortcutRow(view, R.id.cell_start_current, R.id.icon_start_current, R.drawable.start_current_shortcut,
                getString(R.string.shortcut_start_current),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_CURRENT),
                ShortcutsManager.ID_START_CURRENT);
        wireShortcutRow(view, R.id.cell_start_dual, R.id.icon_start_dual, R.drawable.start_dual_shortcut,
                getString(R.string.shortcut_start_dual),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.RecordingStartActivity")
                        .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE,
                                com.fadcam.RecordingStartActivity.CAMERA_MODE_DUAL),
                ShortcutsManager.ID_START_DUAL);
        // Stop
        wireShortcutRow(view, R.id.cell_stop, R.id.icon_stop, R.drawable.stop_shortcut,
                getString(R.string.stop_recording),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.RecordingStopActivity"),
                ShortcutsManager.ID_STOP);
        // Torch
        wireShortcutRow(view, R.id.cell_torch, R.id.icon_torch, R.drawable.flashlight_shortcut,
                getString(R.string.torch_shortcut_short_label),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.TorchToggleActivity"),
                ShortcutsManager.ID_TORCH);
        // Camera switch
        wireShortcutRow(view, R.id.cell_camera_switch, R.id.icon_camera_switch, R.drawable.camera_switch_shortcut,
                getString(R.string.shortcut_camera_switch),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.CameraSwitchActivity"),
                ShortcutsManager.ID_CAMERA_SWITCH);
        // Photo
        wireShortcutRow(view, R.id.cell_photo, R.id.icon_photo, R.drawable.fadshot_shortcut,
                getString(R.string.shortcut_take_photo),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.PhotoCaptureActivity"),
                ShortcutsManager.ID_SHOT);
        wireShortcutRow(view, R.id.cell_photo_front, R.id.icon_photo_front, R.drawable.fadshot_front_shortcut,
                getString(R.string.shortcut_take_photo_front),
                new Intent(Intent.ACTION_VIEW)
                        .setClassName(requireContext(), "com.fadcam.PhotoCaptureActivity")
                        .putExtra(com.fadcam.PhotoCaptureActivity.EXTRA_SHORTCUT_PHOTO_CAMERA_MODE,
                                com.fadcam.PhotoCaptureActivity.PHOTO_CAMERA_MODE_FRONT),
                ShortcutsManager.ID_SHOT_FRONT);
        wireShortcutRow(view, R.id.cell_screenshot, R.id.icon_screenshot, R.drawable.fadrec_screenshot_shortcut,
                getString(R.string.shortcut_take_screenshot),
                new Intent(Intent.ACTION_VIEW).setClassName(requireContext(), "com.fadcam.ScreenShotCaptureActivity"),
                ShortcutsManager.ID_SCREENSHOT);
    }

    private void loadShortcutIconInto(ImageView imageView, String shortcutId, int defaultIconRes) {
        ShortcutsPreferences sp = new ShortcutsPreferences(requireContext());
        int res = sp.getCustomIconRes(shortcutId);
        if (res != 0) {
            ShortcutIconUtils.setRoundedIcon(requireContext(), imageView, res, null);
            return;
        }
        String path = sp.getCustomIconPath(shortcutId);
        if (path != null) {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(path);
            if (bmp != null) {
                ShortcutIconUtils.setRoundedBitmap(requireContext(), imageView, bmp);
                return;
            }
        }
        ShortcutIconUtils.setRoundedIcon(requireContext(), imageView, defaultIconRes, null);
    }

    private ActivityResultLauncher<String[]> imagePickerLauncher;
    private String pendingIconShortcutId;
    private boolean pendingIconIsTile;

    private void initImagePicker() {
        imagePickerLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null || pendingIconShortcutId == null)
                return;
            String targetId = pendingIconShortcutId;
            boolean isTile = pendingIconIsTile;
            pendingIconShortcutId = null;
            pendingIconIsTile = false;
            if (isTile) {
                boolean ok = com.fadcam.shortcuts.QuickTilesManager
                        .setCustomIconFromUri(requireContext(), targetId, uri);
                if (ok) refreshTileRows();
                return;
            }
            // Persist a copy into app storage via ShortcutsPreferences
            ShortcutsManager sm = new ShortcutsManager(requireContext());
            boolean ok = sm.setCustomIconFromUri(targetId, uri);
            if (ok) {
                sm.publishAllDynamic();
                refreshShortcutRows();
            }
        });
    }

    private void showClockWidgetSheet() {
        final String resultKey = "picker_result_pin_widget_clock";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if ("pin_widget".equals(selected)) {
                    // Delay to allow bottom sheet to dismiss completely before showing system
                    // dialog
                    getView().postDelayed(() -> requestPinClockWidget(), 300);
                } else if ("customize".equals(selected)) {
                    showCustomizeSheet();
                }
            }
        });
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "pin_widget",
                getString(R.string.shortcuts_add_to_home),
                (String) null,
                null,
                R.drawable.ic_clock_widget,
                R.drawable.ic_open_in_new));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "customize",
                getString(R.string.widget_customize_action_label),
                getString(R.string.widget_customize_action_subtitle),
                null,
                R.drawable.ic_settings,
                R.drawable.ic_arrow_right));
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        getString(R.string.widget_clock_title),
                        items,
                        null,
                        resultKey,
                        getString(R.string.shortcuts_sheet_helper));
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "pin_sheet_widget_clock");
    }

    private void showCustomizeSheet() {
        final String resultKey = "picker_result_customize_widget";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());

                if ("time_format".equals(selected)) {
                    showTimeFormatSheet();
                } else if ("date_format".equals(selected)) {
                    showDateFormatSheet();
                } else if ("show_date".equals(selected)) {
                    // Handle switch toggle for show_date
                    prefs.setShowDate(!prefs.showDate());
                    updateAllWidgets();
                    updatePreview();
                } else if ("black_background".equals(selected)) {
                    // Handle switch toggle for black_background
                    prefs.setBlackBackground(!prefs.hasBlackBackground());
                    updateAllWidgets();
                    updatePreview();
                } else if ("arabic_date".equals(selected)) {
                    // Handle switch toggle for arabic_date
                    prefs.setShowArabicDate(!prefs.showArabicDate());
                    updateAllWidgets();
                    updatePreview();
                } else if ("arabic_date_format".equals(selected)) {
                    // Only show Arabic date format if Arabic date is enabled
                    if (prefs.showArabicDate()) {
                        showArabicDateFormatSheet();
                    }
                } else if ("branding".equals(selected)) {
                    // Handle switch toggle for branding (independent of background)
                    prefs.setBranding(!prefs.showBranding());
                    updateAllWidgets();
                    updatePreview();
                }
            }
        });

        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();

        items.add(new com.fadcam.ui.picker.OptionItem(
                "time_format",
                getString(R.string.widget_time_format_title),
                prefs.is24HourFormat() ? getString(R.string.widget_time_format_24h)
                        : getString(R.string.widget_time_format_12h),
                null,
                R.drawable.ic_clock_widget,
                R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "show_date",
                getString(R.string.widget_show_date_title),
                R.drawable.ic_calendar,
                prefs.showDate()));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "date_format",
                getString(R.string.widget_date_format_title),
                prefs.showDate() ? getString(R.string.widget_date_format_sample)
                        : getString(R.string.widget_option_disabled),
                null,
                R.drawable.ic_calendar,
                R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "arabic_date",
                getString(R.string.widget_arabic_date_title),
                R.drawable.ic_language,
                prefs.showArabicDate()));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "arabic_date_format",
                getString(R.string.widget_arabic_date_format_title),
                prefs.showArabicDate() ? getArabicDateFormatDescription(prefs.getArabicDateFormat())
                        : getString(R.string.widget_option_disabled),
                null,
                R.drawable.ic_language,
                R.drawable.ic_arrow_right));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "black_background",
                getString(R.string.widget_black_background_title),
                R.drawable.ic_theme,
                prefs.hasBlackBackground()));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "branding",
                getString(R.string.widget_branding_title),
                R.drawable.fadseclab_flag,
                prefs.showBranding()));

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        getString(R.string.widget_customize_title),
                        items,
                        null,
                        resultKey,
                        getString(R.string.widget_customize_description));
        // Hide checkboxes for all customize options since they are switches/arrows only
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean("hide_check", true);
        }
        sheet.show(getParentFragmentManager(), "customize_widget");
    }

    private void showTimeFormatSheet() {
        final String resultKey = "picker_result_time_format";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
                prefs.setTimeFormat("24h".equals(selected));
                updateAllWidgets();
                updatePreview();
                // Show customize sheet again after selection
                new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
            }
        });

        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        String current = prefs.is24HourFormat() ? "24h" : "12h";

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem("12h", "12-hour format", "3:30 PM", null, null, null));
        items.add(new com.fadcam.ui.picker.OptionItem("24h", "24-hour format", "15:30", null, null, null));

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        "Time Format", items, current, resultKey, null);
        sheet.show(getParentFragmentManager(), "time_format");
    }

    private void showDateFormatSheet() {
        final String resultKey = "picker_result_date_format";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
                prefs.setDateFormat(selected);
                updateAllWidgets();
                updatePreview();
                // Show customize sheet again after selection
                new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
            }
        });

        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        String current = prefs.getDateFormat();

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(com.fadcam.widgets.WidgetPreferences.DATE_FORMAT_DAY_MONTH_YEAR,
                "13 Aug 2025", "day month year", null, null, null));
        items.add(new com.fadcam.ui.picker.OptionItem(com.fadcam.widgets.WidgetPreferences.DATE_FORMAT_MONTH_DAY_YEAR,
                "Aug 13, 2025", "month day year", null, null, null));
        items.add(new com.fadcam.ui.picker.OptionItem(com.fadcam.widgets.WidgetPreferences.DATE_FORMAT_DMY_NUMERIC,
                "13/08/2025", "day/month/year", null, null, null));
        items.add(new com.fadcam.ui.picker.OptionItem(com.fadcam.widgets.WidgetPreferences.DATE_FORMAT_MDY_NUMERIC,
                "08/13/2025", "month/day/year", null, null, null));
        items.add(new com.fadcam.ui.picker.OptionItem(com.fadcam.widgets.WidgetPreferences.DATE_FORMAT_FULL_DAY_NO_YEAR,
                "Wednesday, 13 Aug", "full day name", null, null, null));
        items.add(
                new com.fadcam.ui.picker.OptionItem(com.fadcam.widgets.WidgetPreferences.DATE_FORMAT_SHORT_DAY_NO_YEAR,
                        "Wed, 13 Aug", "short day name", null, null, null));

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        "Date Format", items, current, resultKey, null);
        sheet.show(getParentFragmentManager(), "date_format");
    }

    private void toggleArabicDate() {
        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        prefs.setShowArabicDate(!prefs.showArabicDate());
        updateAllWidgets();
        updatePreview();
        // Show customize sheet again after toggle
        new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
    }

    private void toggleShowDate() {
        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        prefs.setShowDate(!prefs.showDate());
        updateAllWidgets();
        updatePreview();
        // Show customize sheet again after toggle
        new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
    }

    private void toggleBlackBackground() {
        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        prefs.setBlackBackground(!prefs.hasBlackBackground());
        updateAllWidgets();
        updatePreview();
        // Show customize sheet again after toggle
        new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
    }

    private void updateAllWidgets() {
        com.fadcam.widgets.ClockWidgetProvider.requestUpdate(requireContext());
        updatePreview();
    }

    private void showArabicDateFormatSheet() {
        final String resultKey = "picker_result_arabic_date_format";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k, b) -> {
            if (b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                String selected = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
                prefs.setArabicDateFormat(selected);
                updateAllWidgets();
                updatePreview();
                // Show customize sheet again after selection
                new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
            }
        });

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "FULL_ARABIC",
                getString(R.string.arabic_date_full_arabic),
                getString(R.string.arabic_date_sample_full_arabic),
                null,
                R.drawable.ic_language,
                null));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "MONTH_ARABIC_NUMBERS_ENGLISH",
                getString(R.string.arabic_date_month_arabic_numbers_english),
                getString(R.string.arabic_date_sample_mixed),
                null,
                R.drawable.ic_language,
                null));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "FULL_ENGLISH",
                getString(R.string.arabic_date_full_english),
                getString(R.string.arabic_date_sample_english),
                null,
                R.drawable.ic_language,
                null));

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment
                .newInstance(
                        getString(R.string.arabic_date_format_title),
                        items,
                        null,
                        resultKey,
                        getString(R.string.arabic_date_format_description));
        sheet.show(getParentFragmentManager(), "arabic_date_format");
    }

    private String getArabicDateFormatDescription(String format) {
        return getString(com.fadcam.widgets.ArabicDateUtils.descriptionRes(format));
    }

    private void toggleBranding() {
        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());
        prefs.setBranding(!prefs.showBranding());
        updateAllWidgets();
        updatePreview();
        // Show customize sheet again after toggle
        new Handler(Looper.getMainLooper()).postDelayed(() -> showCustomizeSheet(), 200);
    }

    private String getBrandingDescription(com.fadcam.widgets.WidgetPreferences prefs) {
        if (prefs.showBranding()) {
            return getString(R.string.widget_branding_enabled);
        } else {
            return getString(R.string.widget_branding_disabled);
        }
    }

    private void updatePreview() {
        if (getView() == null)
            return;
        View preview = getView().findViewById(R.id.clock_widget_preview);
        if (preview == null)
            return;

        com.fadcam.widgets.WidgetPreferences prefs = new com.fadcam.widgets.WidgetPreferences(requireContext());

        // Update background based on preferences
        if (prefs.hasBlackBackground()) {
            preview.setBackgroundResource(R.drawable.widget_black_background);
        } else {
            preview.setBackground(null);
        }

        // Branding preview visibility and dynamic sizing
        android.widget.ImageView brandingPreview = preview.findViewById(R.id.branding_logo_preview);
        if (brandingPreview != null) {
            brandingPreview.setVisibility(prefs.showBranding() ? android.view.View.VISIBLE : android.view.View.GONE);
            if (prefs.showBranding()) {
                // Use the preview container height to size the flag band
                preview.post(() -> {
                    int h = preview.getHeight();
                    if (h > 0) {
                        float desired = h * 0.70f; // 70% of container height
                        float clampedDp = Math.max(72f, Math.min(240f, pxToDp(desired)));
                        int px = dpToPx(clampedDp);
                        brandingPreview.setMaxHeight(px);
                        brandingPreview.setMinimumHeight(px);
                        // NO upward translation here: the widget's -10dp shift is
                        // safe in the tall real widget, but in the short 120dp
                        // preview it pushes the flag's top outside the container
                        // and clips it. Centered = fully visible, like the widget.
                        brandingPreview.setTranslationY(0f);
                        brandingPreview.requestLayout();
                    }
                });
            }
        }

        // Update time and AM/PM
        java.text.SimpleDateFormat timeFormat;
        if (prefs.is24HourFormat()) {
            timeFormat = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
            android.widget.TextView timeView = preview.findViewById(R.id.clock_time_preview);
            android.widget.TextView ampmView = preview.findViewById(R.id.clock_ampm_preview);
            if (timeView != null)
                timeView.setText(timeFormat.format(new java.util.Date()));
            if (ampmView != null)
                ampmView.setVisibility(android.view.View.GONE);
        } else {
            timeFormat = new java.text.SimpleDateFormat("h:mm", java.util.Locale.getDefault());
            String ampm = new java.text.SimpleDateFormat("a", java.util.Locale.getDefault())
                    .format(new java.util.Date());
            android.widget.TextView timeView = preview.findViewById(R.id.clock_time_preview);
            android.widget.TextView ampmView = preview.findViewById(R.id.clock_ampm_preview);
            if (timeView != null)
                timeView.setText(timeFormat.format(new java.util.Date()));
            if (ampmView != null) {
                ampmView.setText(ampm);
                ampmView.setVisibility(android.view.View.VISIBLE);
            }
        }

        // Update date visibility and content (regular date independent of Arabic date)
        android.widget.TextView dateView = preview.findViewById(R.id.clock_date_preview);
        android.widget.TextView arabicDateView = preview.findViewById(R.id.clock_date_arabic_preview);
        android.view.View dateContainer = preview.findViewById(R.id.date_container_preview);

        // Regular date
        boolean anyDateVisible = false;
        if (prefs.showDate()) {
            String datePattern = prefs.getDateFormat();
            String date = new java.text.SimpleDateFormat(datePattern, java.util.Locale.getDefault())
                    .format(new java.util.Date());
            if (dateView != null) {
                dateView.setText(date);
                dateView.setVisibility(android.view.View.VISIBLE);
            }
            anyDateVisible = true;
        } else if (dateView != null) {
            dateView.setVisibility(android.view.View.GONE);
        }

        // Arabic (Hijri) date — independent of regular date
        if (arabicDateView != null) {
            if (prefs.showArabicDate()) {
                String arabicDateFormat = prefs.getArabicDateFormat();
                String arabicDate = com.fadcam.widgets.ArabicDateUtils.getArabicDate(arabicDateFormat);
                arabicDateView.setText(arabicDate);
                arabicDateView.setVisibility(android.view.View.VISIBLE);
                anyDateVisible = true;
            } else {
                arabicDateView.setVisibility(android.view.View.GONE);
            }
        }

        // Show the date container if either date or Arabic date is visible
        if (dateContainer != null) {
            dateContainer.setVisibility(anyDateVisible ? android.view.View.VISIBLE : android.view.View.GONE);
        }
    }

    private int dpToPx(float dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private float pxToDp(float px) {
        float density = getResources().getDisplayMetrics().density;
        return px / density;
    }

    private void requestPinClockWidget() {
        android.content.Context ctx = requireContext();
        android.appwidget.AppWidgetManager awm = android.appwidget.AppWidgetManager.getInstance(ctx);
        android.content.ComponentName provider = new android.content.ComponentName(ctx,
                com.fadcam.widgets.ClockWidgetProvider.class);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && awm.isRequestPinAppWidgetSupported()) {
            PendingIntent success = PendingIntent.getActivity(
                    ctx, 0, new Intent(ctx, com.fadcam.MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            awm.requestPinAppWidget(provider, null, success);
        } else {
            android.widget.Toast.makeText(ctx, R.string.widgets_pin_unsupported, android.widget.Toast.LENGTH_LONG)
                    .show();
        }
    }
}
