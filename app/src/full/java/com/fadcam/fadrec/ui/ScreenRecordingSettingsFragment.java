package com.fadcam.fadrec.ui;

import android.content.Context;
import android.os.Bundle;
import android.util.Size;
import android.view.Display;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;
import com.fadcam.FLog;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Screen Recording Settings — production-quality screen recording configuration
 * using dynamically queried device display capabilities, not hardcoded values.
 *
 * Resolution: derived from the device's native display resolution with standard
 * downscale factors, plus common target resolutions that fit within the native size.
 *
 * FPS: standard encoder frame rates (60/30/24) plus any additional display
 * refresh rates the device advertises (e.g. 90/120 on high-refresh screens).
 * MediaCodec can encode at these rates regardless of the display's physical refresh rate.
 *
 * Bitrate: VBR (Variable Bit Rate) / Auto mode as default, with optional manual
 * fixed bitrate. VBR lets MediaCodec adapt to content complexity for optimal
 * quality-to-file-size ratio — the industry standard for screen recording.
 *
 * Orientation: isolated from FadCam camera recording. Each mode remembers its own.
 */
public class ScreenRecordingSettingsFragment extends Fragment {

    private static final String TAG = "ScreenRecordingSettings";

    private static final String BITRATE_AUTO = "auto";
    private static final String BITRATE_MANUAL = "manual";

    private SharedPreferencesManager prefs;
    private TextView valueResolution;
    private TextView valueFrameRate;
    private TextView valueCodec;
    private TextView valueBitrate;
    private TextView valueOrientation;
    private TextView valueAudioSource;
    private TextView valueAudioDevice;
    private TextView valueSplitting;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_screen_recording, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        prefs = SharedPreferencesManager.getInstance(requireContext());

        valueResolution = view.findViewById(R.id.value_resolution);
        valueFrameRate = view.findViewById(R.id.value_framerate);
        valueCodec = view.findViewById(R.id.value_codec);
        valueBitrate = view.findViewById(R.id.value_bitrate);
        valueOrientation = view.findViewById(R.id.value_orientation);
        valueAudioSource = view.findViewById(R.id.value_audio_source);
        valueAudioDevice = view.findViewById(R.id.value_audio_device);
        valueSplitting = view.findViewById(R.id.value_splitting);

        ImageView backBtn = view.findViewById(R.id.back_button);
        if (backBtn != null) {
            backBtn.setOnClickListener(v -> {
                if (getActivity() != null) {
                    OverlayNavUtil.dismissWithBackFeedback(getActivity(), v);
                }
            });
        }

        bindRowHandlers(view);
        refreshValues();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshValues();
    }

    private void bindRowHandlers(View root) {
        root.findViewById(R.id.row_resolution).setOnClickListener(v -> showResolutionPicker());
        root.findViewById(R.id.row_framerate).setOnClickListener(v -> showFrameRatePicker());
        root.findViewById(R.id.row_codec).setOnClickListener(v -> showCodecPicker());
        root.findViewById(R.id.row_bitrate).setOnClickListener(v -> showBitrateModePicker());
        root.findViewById(R.id.row_orientation).setOnClickListener(v -> showOrientationPicker());
        root.findViewById(R.id.row_audio_source).setOnClickListener(v -> showAudioSourcePicker());
        root.findViewById(R.id.row_audio_device).setOnClickListener(v -> showAudioDevicePicker());
        root.findViewById(R.id.row_video_splitting).setOnClickListener(v -> showVideoSplittingPicker());
    }

    private void refreshValues() {
        if (!isAdded() || valueResolution == null) return;

        Size res = prefs.getScreenRecordingResolution();
        valueResolution.setText(res.getWidth() + "\u00d7" + res.getHeight());

        int fps = prefs.getScreenRecordingFrameRate();
        valueFrameRate.setText(fps + " fps");

        if (valueCodec != null) {
            valueCodec.setText(prefs.getScreenRecordingCodec().toString());
        }

        if (valueBitrate != null) {
            int br = prefs.getScreenRecordingBitrate();
            if (br <= 0) {
                valueBitrate.setText(getString(R.string.screen_rec_bitrate_mode_auto));
            } else {
                valueBitrate.setText((br / 1_000_000) + " Mbps");
            }
        }

        if (valueOrientation != null) {
            String orient = prefs.getScreenRecordingOrientation();
            if (SharedPreferencesManager.ORIENTATION_AUTO.equalsIgnoreCase(orient)) {
                // Show what Auto will do for the phone's current position, so the row is not
                // just the word "Auto" with no indication of the result.
                boolean sideways = SharedPreferencesManager.isDisplaySideways(requireContext());
                valueOrientation.setText(getString(R.string.screen_rec_orientation_auto_value,
                        getString(sideways
                                ? R.string.screen_rec_orientation_landscape
                                : R.string.screen_rec_orientation_portrait)));
            } else {
                boolean isLandscape =
                        SharedPreferencesManager.ORIENTATION_LANDSCAPE.equals(orient);
                valueOrientation.setText(isLandscape
                        ? getString(R.string.screen_rec_orientation_landscape)
                        : getString(R.string.screen_rec_orientation_portrait));
            }
        }

        if (valueAudioSource != null) {
            String audio = prefs.getScreenRecordingAudioSource();
            if (Constants.AUDIO_SOURCE_NONE.equals(audio)) {
                valueAudioSource.setText(getString(R.string.fadrec_audio_source_none));
            } else if (Constants.AUDIO_SOURCE_INTERNAL.equals(audio)) {
                valueAudioSource.setText(getString(R.string.fadrec_audio_source_internal));
            } else {
                valueAudioSource.setText(getString(R.string.fadrec_audio_source_mic));
            }
        }

        if (valueAudioDevice != null) {
            valueAudioDevice.setText(buildAudioDeviceStatus());
        }

        // Video splitting — uses shared prefs (same as FadCam)
        if (valueSplitting != null) {
            boolean enabled = prefs.isVideoSplittingEnabled();
            int mb = prefs.getVideoSplitSizeMb();
            if (!enabled) {
                valueSplitting.setText(getString(R.string.setting_disabled));
            } else {
                String sizeLabel;
                if (mb == 500) sizeLabel = getString(R.string.video_split_size_500mb);
                else if (mb == 1024) sizeLabel = getString(R.string.video_split_size_1gb);
                else if (mb == 2048) sizeLabel = getString(R.string.video_split_size_2gb);
                else if (mb == 4096) sizeLabel = getString(R.string.video_split_size_4gb);
                else sizeLabel = getString(R.string.video_split_size_custom_format, mb);
                valueSplitting.setText(getString(R.string.screen_rec_splitting_value_format, sizeLabel));
            }
        }
    }

    // ── Resolution: dynamically queried from device display ──

    /**
     * Codec picker — same component and row styling as the camera Video settings.
     * Only codecs the device can actually encode are offered; H.264 stays the default.
     */
    private void showCodecPicker() {
        com.fadcam.VideoCodec saved = prefs.getScreenRecordingCodec();
        List<com.fadcam.VideoCodec> codecs = getCompatibleScreenCodecs();
        ArrayList<OptionItem> items = new ArrayList<>();
        for (com.fadcam.VideoCodec c : codecs) {
            items.add(new OptionItem(c.toString(), c.toString()));
        }
        final String currentId = saved.toString();
        final String resultKey = "picker_result_screen_codec";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel != null && !sel.equals(currentId)) {
                try {
                    prefs.setScreenRecordingCodec(com.fadcam.VideoCodec.valueOf(sel));
                } catch (Exception e) {
                    FLog.w(TAG, "Invalid screen recording codec selection: " + sel);
                }
                refreshValues();
            }
        });
        String helper = getString(R.string.note_screen_codec, saved.toString());
        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.setting_codec_title), items, currentId, resultKey, helper);
        sheet.show(getParentFragmentManager(), "screen_codec_picker");
    }

    private List<com.fadcam.VideoCodec> getCompatibleScreenCodecs() {
        List<com.fadcam.VideoCodec> codecs = new ArrayList<>();
        for (com.fadcam.VideoCodec c : com.fadcam.VideoCodec.values()) {
            if (com.fadcam.Utils.isCodecSupported(c.getMimeType())) {
                codecs.add(c);
            }
        }
        if (codecs.isEmpty()) {
            codecs.add(com.fadcam.VideoCodec.AVC);
        }
        return codecs;
    }

    private void showResolutionPicker() {
        if (!isAdded() || getActivity() == null) return;

        List<Size> resolutions = getSupportedResolutions();
        Size current = prefs.getScreenRecordingResolution();
        String currentId = current.getWidth() + "x" + current.getHeight();

        ArrayList<OptionItem> items = new ArrayList<>();
        for (Size s : resolutions) {
            String id = s.getWidth() + "x" + s.getHeight();
            items.add(new OptionItem(id, buildResolutionLabel(s)));
        }

        final String resultKey = "picker_result_screen_resolution";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel != null && !sel.equals(currentId)) {
                try {
                    String[] parts = sel.split("x");
                    int w = Integer.parseInt(parts[0]);
                    int h = Integer.parseInt(parts[1]);
                    prefs.setScreenRecordingResolution(w, h);
                    refreshValues();
                } catch (Exception ignored) {
                }
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.screen_rec_resolution), items, currentId, resultKey,
                "Resolutions supported by the device's display and encoder");
        sheet.show(getParentFragmentManager(), "screen_resolution_picker");
    }

    // ── FPS: standard encoder rates + device display rates ──

    private void showFrameRatePicker() {
        if (!isAdded() || getActivity() == null) return;

        List<Integer> frameRates = getSupportedFrameRates();
        int current = prefs.getScreenRecordingFrameRate();
        String currentId = String.valueOf(current);

        ArrayList<OptionItem> items = new ArrayList<>();
        for (int fps : frameRates) {
            items.add(new OptionItem(String.valueOf(fps), fps + " fps"));
        }

        final String resultKey = "picker_result_screen_framerate";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel != null && !sel.equals(currentId)) {
                try {
                    int fps = Integer.parseInt(sel);
                    prefs.setScreenRecordingFrameRate(fps);
                    refreshValues();
                } catch (Exception ignored) {
                }
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.screen_rec_framerate), items, currentId, resultKey,
                getString(R.string.note_framerate, Constants.DEFAULT_SCREEN_RECORDING_FPS));
        sheet.show(getParentFragmentManager(), "screen_framerate_picker");
    }

    // ── Bitrate: VBR (Auto) default, with manual CBR option ──

    private void showBitrateModePicker() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(BITRATE_AUTO,
                getString(R.string.screen_rec_bitrate_mode_auto),
                "Let the encoder adapt bitrate dynamically for best quality"));
        items.add(new OptionItem(BITRATE_MANUAL,
                getString(R.string.screen_rec_bitrate_mode_manual),
                "Fixed bitrate: " + (prefs.getScreenRecordingBitrate() > 0
                        ? (prefs.getScreenRecordingBitrate() / 1_000_000) + " Mbps"
                        : "8 Mbps (default)")));

        String currentId = prefs.getScreenRecordingBitrate() > 0 ? BITRATE_MANUAL : BITRATE_AUTO;

        final String resultKey = "picker_result_screen_bitrate_mode";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel == null) return;
            if (BITRATE_AUTO.equals(sel)) {
                prefs.setScreenRecordingBitrate(0); // 0 = auto/VBR
                refreshValues();
            } else if (BITRATE_MANUAL.equals(sel)) {
                showBitrateManualInput();
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.screen_rec_bitrate), items, currentId, resultKey,
                getString(R.string.screen_rec_bitrate_helper));
        sheet.show(getParentFragmentManager(), "screen_bitrate_mode_picker");
    }

    private void showBitrateManualInput() {
        if (!isAdded() || getActivity() == null) return;

        int currentMbps = prefs.getScreenRecordingBitrate() / 1_000_000;
        if (currentMbps <= 0) currentMbps = 8;

        final String resultKey = "picker_result_screen_bitrate_value";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            if (bundle.containsKey(MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER)) {
                int val = bundle.getInt(MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER);
                prefs.setScreenRecordingBitrate(val * 1_000_000);
                refreshValues();
            }
        });

        MaterialNumberPickerBottomSheetFragment sheet = MaterialNumberPickerBottomSheetFragment.newInstance(
                getString(R.string.screen_rec_bitrate), 1, 50, currentMbps,
                getString(R.string.screen_rec_bitrate_range),
                3, 20,
                getString(R.string.screen_rec_bitrate_low_hint),
                getString(R.string.screen_rec_bitrate_high_hint),
                resultKey);
        sheet.show(getParentFragmentManager(), "screen_bitrate_input");
    }

    // ── Orientation: isolated from camera recording ──

    private void showOrientationPicker() {
        if (!isAdded() || getActivity() == null) return;

        String current = prefs.getScreenRecordingOrientation();

        ArrayList<OptionItem> items = new ArrayList<>();
        // Leading Material icon ligatures, matching the pickers used elsewhere.
        items.add(new OptionItem(SharedPreferencesManager.ORIENTATION_PORTRAIT,
                getString(R.string.screen_rec_orientation_portrait),
                null, null, null, null, null, null, "stay_current_portrait", null, null, null));
        items.add(new OptionItem(SharedPreferencesManager.ORIENTATION_LANDSCAPE,
                getString(R.string.screen_rec_orientation_landscape),
                null, null, null, null, null, null, "stay_current_landscape", null, null, null));
        items.add(new OptionItem(SharedPreferencesManager.ORIENTATION_AUTO,
                getString(R.string.screen_rec_orientation_auto),
                null, null, null, null, null, null, "screen_rotation", null, null, null));

        final String resultKey = "picker_result_screen_orientation";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel != null && !sel.equals(current)) {
                prefs.setScreenRecordingOrientation(sel);
                refreshValues();
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.screen_rec_orientation), items, current, resultKey,
                "Applies to the next screen recording session");
        sheet.show(getParentFragmentManager(), "screen_orientation_picker");
    }

    // ── Audio Source ──

    private void showAudioSourcePicker() {
        if (!isAdded() || getActivity() == null) return;

        String current = prefs.getScreenRecordingAudioSource();

        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(Constants.AUDIO_SOURCE_MIC,
                getString(R.string.fadrec_audio_source_mic),
                "Record audio from the device microphone"));
        items.add(new OptionItem(Constants.AUDIO_SOURCE_INTERNAL,
                getString(R.string.fadrec_audio_source_internal),
                "Record internal device audio (Android 10+)"));
        items.add(new OptionItem(Constants.AUDIO_SOURCE_NONE,
                getString(R.string.fadrec_audio_source_none),
                "No audio will be recorded"));

        final String resultKey = "picker_result_screen_audio_source";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel != null && !sel.equals(current)) {
                prefs.setScreenRecordingAudioSource(sel);
                refreshValues();
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.fadrec_audio_source_title), items, current, resultKey,
                getString(R.string.fadrec_audio_source_helper));
        sheet.show(getParentFragmentManager(), "screen_audio_source_picker");
    }

    // ── Audio input device (independent from video mode, issue #334) ──
    // "Default" = system routing (no forced device) — the reliable legacy behavior.
    // Any external device = explicit force-routing via setAudioDevice at record time.

    private String buildAudioDeviceStatus() {
        if (!SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED.equals(
                prefs.getScreenRecordingAudioInputSource())) {
            return getString(R.string.screen_rec_audio_device_default);
        }
        String name = prefs.getScreenRecordingAudioDeviceName();
        if (name != null && !name.isEmpty()) {
            return name;
        }
        return getDeviceTypeLabel(prefs.getScreenRecordingAudioDeviceType());
    }

    private String getDeviceTypeLabel(int type) {
        if (type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET) return getString(R.string.audio_device_type_wired_headset);
        if (type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE) return getString(R.string.audio_device_type_usb);
        if (type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET) return getString(R.string.audio_device_type_usb_headset);
        if (type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return getString(R.string.audio_device_type_bt_sco);
        if (type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return getString(R.string.audio_device_type_bt_a2dp);
        if (type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET) return getString(R.string.audio_device_type_ble_headset);
        return getString(R.string.audio_device_type_external);
    }

    private void showAudioDevicePicker() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<OptionItem> items = new ArrayList<>();
        String defaultId = SharedPreferencesManager.AUDIO_INPUT_SOURCE_PHONE;
        items.add(new OptionItem(defaultId, getString(R.string.screen_rec_audio_device_default),
                getString(R.string.screen_rec_audio_device_helper)));

        // Enumerate external input devices (same candidates as video mode's picker).
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    requireContext().getSystemService(Context.AUDIO_SERVICE);
            android.media.AudioDeviceInfo[] devices =
                    am.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS);
            if (devices != null) {
                for (android.media.AudioDeviceInfo device : devices) {
                    if (device == null || !com.fadcam.utils.AudioDeviceResolver.isExternalInputDevice(device.getType())) {
                        continue;
                    }
                    CharSequence pn = device.getProductName();
                    String label = pn != null ? pn.toString() : getDeviceTypeLabel(device.getType());
                    String id = "dev:" + device.getType() + ":" + label; // unique per device
                    items.add(new OptionItem(id, label, getDeviceTypeLabel(device.getType())));
                }
            }
        } catch (Exception e) {
            com.fadcam.FLog.e("ScreenRecordingSettingsFragment", "Failed to enumerate audio devices", e);
        }

        String currentId;
        if (SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED.equals(
                prefs.getScreenRecordingAudioInputSource())) {
            String name = prefs.getScreenRecordingAudioDeviceName();
            if (name != null && !name.isEmpty()) {
                currentId = "dev:" + prefs.getScreenRecordingAudioDeviceType() + ":" + name;
            } else {
                currentId = "dev:" + prefs.getScreenRecordingAudioDeviceType() + ":";
            }
        } else {
            currentId = defaultId;
        }

        final String resultKey = "picker_result_screen_audio_device";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel == null) return;
            if (defaultId.equals(sel)) {
                prefs.setScreenRecordingAudioInputSource(SharedPreferencesManager.AUDIO_INPUT_SOURCE_PHONE);
                prefs.setScreenRecordingAudioDeviceType(-1);
                prefs.setScreenRecordingAudioDeviceName(null);
            } else if (sel.startsWith("dev:")) {
                // Find the matching device for its product name/type.
                String[] parts = sel.split(":", 3);
                int type = parts.length > 1 ? parseType(parts[1]) : -1;
                String label = parts.length > 2 ? parts[2] : null;
                String name = null;
                if (label != null && !label.isEmpty()) {
                    // Resolve the real product name (label may be a type label fallback).
                    for (OptionItem item : items) {
                        if (item.id.equals(sel)) {
                            CharSequence pn = findDeviceProductName(item);
                            if (pn != null) name = pn.toString();
                            break;
                        }
                    }
                    if (name == null) name = label;
                }
                prefs.setScreenRecordingAudioInputSource(SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED);
                prefs.setScreenRecordingAudioDeviceType(type);
                prefs.setScreenRecordingAudioDeviceName(name);
            }
            refreshValues();
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.screen_rec_audio_device_title), items, currentId, resultKey,
                getString(R.string.screen_rec_audio_device_helper));
        sheet.show(getParentFragmentManager(), "screen_audio_device_picker");
    }

    /** Finds the real product name for a picked device item by re-enumerating. */
    @Nullable
    private CharSequence findDeviceProductName(OptionItem pickedItem) {
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    requireContext().getSystemService(Context.AUDIO_SERVICE);
            android.media.AudioDeviceInfo[] devices =
                    am.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS);
            if (devices == null) return null;
            for (android.media.AudioDeviceInfo device : devices) {
                if (device == null || !com.fadcam.utils.AudioDeviceResolver.isExternalInputDevice(device.getType())) {
                    continue;
                }
                CharSequence pn = device.getProductName();
                String label = pn != null ? pn.toString() : getDeviceTypeLabel(device.getType());
                if (pickedItem.id.equals("dev:" + device.getType() + ":" + label)) {
                    return pn;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static int parseType(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }

    // ── Video Splitting (reuses exact same logic & prefs as FadCam) ──

    private void showVideoSplittingPicker() {
        if (!isAdded() || getActivity() == null) return;

        boolean enabled = prefs.isVideoSplittingEnabled();
        int mb = prefs.getVideoSplitSizeMb();
        String sizeLabel;
        if (mb == 500) sizeLabel = "500 MB";
        else if (mb == 1024) sizeLabel = "1 GB";
        else if (mb == 2048) sizeLabel = "2 GB";
        else if (mb == 4096) sizeLabel = "4 GB";
        else sizeLabel = "Custom (" + mb + " MB)";

        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem("size", "Change Split Size (Current: " + sizeLabel + ")"));

        final String resultKey = "picker_result_screen_split";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel == null) return;

            if ("size".equals(sel)) {
                showVideoSplitSizePicker();
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceWithSwitchDependencies(
                "Video Splitting", items, null, resultKey,
                getString(R.string.video_splitting_description),
                "Video Splitting",
                enabled, new java.util.ArrayList<String>(java.util.Arrays.asList("size")));
        sheet.show(getParentFragmentManager(), "screen_video_splitting_picker");
    }

    private void showVideoSplitSizePicker() {
        if (!isAdded() || getActivity() == null) return;
        if (!prefs.isVideoSplittingEnabled()) return;

        final int[] presetMb = {500, 1024, 2048, 4096, -1};
        ArrayList<OptionItem> items = new ArrayList<>();
        for (int mb : presetMb) {
            if (mb == -1) {
                items.add(new OptionItem("custom", "Custom..."));
            } else {
                items.add(new OptionItem(String.valueOf(mb),
                        (mb == 1024 ? "1 GB" : mb == 2048 ? "2 GB" : mb == 4096 ? "4 GB" : mb + " MB")));
            }
        }

        int current = prefs.getVideoSplitSizeMb();
        String currentId = null;
        for (int mb : presetMb) {
            if (mb == current) {
                currentId = String.valueOf(mb);
                break;
            }
        }

        final String resultKey = "picker_result_screen_split_size";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            String sel = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (sel == null) return;
            if ("custom".equals(sel)) {
                showCustomSplitSizeInput();
            } else {
                try {
                    int mbVal = Integer.parseInt(sel);
                    prefs.setVideoSplitSizeMb(mbVal);
                    refreshValues();
                } catch (Exception ignored) {}
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.video_splitting_title), items, currentId, resultKey,
                getString(R.string.video_splitting_description));
        sheet.show(getParentFragmentManager(), "screen_split_size_picker");
    }

    private void showCustomSplitSizeInput() {
        if (!isAdded() || getActivity() == null) return;

        int current = prefs.getVideoSplitSizeMb();
        if (current == 500 || current == 1024 || current == 2048 || current == 4096) current = 2048;

        final String resultKey = "picker_result_screen_split_custom";
        getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
            if (bundle.containsKey(MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER)) {
                int mb = bundle.getInt(MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER);
                prefs.setVideoSplitSizeMb(mb);
                refreshValues();
            }
        });

        MaterialNumberPickerBottomSheetFragment sheet = MaterialNumberPickerBottomSheetFragment.newInstance(
                "Custom Split Size (MB)", 10, 102400, current, "10 - 102400", 0, 0,
                null, null, resultKey);
        sheet.show(getParentFragmentManager(), "screen_split_custom_input");
    }

    // ── Hardware query helpers ──

    /**
     * Returns resolutions the device display supports for screen recording.
     * Starts from the native display resolution, adds standard downscale factors,
     * and standard target resolutions that fit within the native size.
     * This mirrors how professional screen recorders (e.g. AZ Screen Recorder,
     * Mobizen) handle resolution selection.
     */
    /**
     * Returns resolutions available for screen recording.
     * <p>
     * Every resolution offered here is an exact proportional scale of the
     * device's physical screen.  This guarantees the VirtualDisplay
     * (MediaProjection → SurfaceTexture → encoder) captures at the native
     * aspect ratio and the recorded video is never letterboxed or pillarboxed.
     * <p>
     * The options are:
     * <ul>
     *   <li><b>Max</b>   — native screen resolution (1.0×)
     *   <li><b>High</b>  — ¾ of native (0.75×)
     *   <li><b>Medium</b>— ½ of native (0.50×)
     *   <li><b>Low</b>   — ≈⅓ of native (0.35×)
     * </ul>
     * All dimensions are rounded to multiples of 8 (H.264 requirement) and the
     * aspect ratio is preserved by computing the long side from the short side
     * using the device's exact aspect ratio rather than scaling both axes
     * independently.
     */
    private List<Size> getSupportedResolutions() {
        List<Size> result = new ArrayList<>();
        Context ctx = getContext();
        if (ctx == null) return result;

        // ── Device physical screen dimensions ──────────────────────
        android.util.DisplayMetrics metrics = ctx.getResources().getDisplayMetrics();
        int physW = metrics.widthPixels;
        int physH = metrics.heightPixels;
        if (physW < 400 || physH < 400) {
            android.util.DisplayMetrics wmMetrics = new android.util.DisplayMetrics();
            com.fadcam.Utils.getRealDisplayMetrics(ctx, wmMetrics);
            if (wmMetrics.widthPixels > 0 && wmMetrics.heightPixels > 0) {
                physW = wmMetrics.widthPixels;
                physH = wmMetrics.heightPixels;
            }
        }
        if (physW < 400 || physH < 400) { physW = 1920; physH = 1080; }

        // Resolutions are stored in landscape order (longest × shortest)
        // so they normalise correctly in ScreenRecordingService regardless
        // of portrait / landscape preference.
        final int longest  = Math.max(physW, physH);
        final int shortest = Math.min(physW, physH);
        final float deviceAspect = (float) longest / (float) shortest;

        final Set<String> seen = new LinkedHashSet<>();

        // ── Build options from proportional scales ─────────────────
        // We scale the SHORTEST side (height in landscape), then compute
        // the LONGEST side from the exact device aspect ratio.  This
        // guarantees every option fills the encoder frame completely.
        final float[] scales = {1.00f, 0.75f, 0.50f, 0.35f};
        for (float scale : scales) {
            int h = (Math.round(shortest * scale) / 8) * 8;
            if (h < 360) continue; // below minimum sane recording height
            int w = (Math.round(h * deviceAspect) / 8) * 8;
            if (w < 640) continue;
            addIfUnique(result, seen, w, h);
        }

        // ── Keep the current stored resolution selectable ──────────
        Size currentStored = prefs.getScreenRecordingResolution();
        if (currentStored != null) {
            addIfUnique(result, seen, currentStored.getWidth(), currentStored.getHeight());
        }

        if (result.isEmpty()) {
            result.add(new Size(physW, physH));
        }

        FLog.d(TAG, "Screen recording resolutions: " + result.size()
                + " options (device " + longest + "×" + shortest
                + ", aspect " + String.format(java.util.Locale.US, "%.3f", deviceAspect) + ")");
        return result;
    }

    /**
     * Returns frame rates suitable for screen recording.
     * Standard encoder rates (60, 30, 24) are always available because MediaCodec
     * can encode at any rate regardless of display refresh rate. Additionally,
     * we surface any device-specific display rates (90, 120) for completeness.
     */
    private List<Integer> getSupportedFrameRates() {
        Set<Integer> result = new LinkedHashSet<>();

        // Standard encoder rates — always available via MediaCodec
        result.add(60);
        result.add(30);
        result.add(24);

        // Device display rates (optional, for high-refresh screens)
        Context ctx = getContext();
        if (ctx != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                android.view.Display d = ctx.getDisplay();
                if (d != null) {
                    int rounded = Math.round(d.getRefreshRate());
                    if (rounded >= 24 && rounded <= 120) {
                        result.add(rounded);
                    }
                }
            } else {
                WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    @SuppressWarnings("deprecation")
                    Display display = wm.getDefaultDisplay();
                    if (display != null) {
                        int rounded = Math.round(display.getRefreshRate());
                        if (rounded >= 24 && rounded <= 120) {
                            result.add(rounded);
                        }
                    }
                }
            }
        }

        List<Integer> sorted = new ArrayList<>(result);
        java.util.Collections.sort(sorted, java.util.Collections.reverseOrder());
        return sorted;
    }

    private void addIfUnique(List<Size> list, Set<String> seen, int w, int h) {
        String key = w + "x" + h;
        if (!seen.contains(key)) {
            seen.add(key);
            list.add(new Size(w, h));
        }
    }

    /**
     * Returns a human-readable label for a screen recording resolution.
     * <p>
     * Labels are based on the quality tier relative to the device's native
     * screen size, not on arbitrary standard names like "1080p" which imply
     * a 16:9 aspect ratio that may not match the device.
     */
    private String buildResolutionLabel(Size s) {
        int w = s.getWidth();
        int h = s.getHeight();

        // Determine quality tier from the short side relative to native.
        android.util.DisplayMetrics m = requireContext().getResources().getDisplayMetrics();
        int nativeShortest = Math.min(m.widthPixels, m.heightPixels);

        int targetShortest = Math.min(w, h);
        float ratio = (float) targetShortest / (float) Math.max(nativeShortest, 1);

        String tier;
        if (ratio >= 0.95f)       tier = "Max";
        else if (ratio >= 0.70f)  tier = "High";
        else if (ratio >= 0.45f)  tier = "Medium";
        else                       tier = "Low";

        return tier + " (" + w + "\u00d7" + h + ")";
    }
}
