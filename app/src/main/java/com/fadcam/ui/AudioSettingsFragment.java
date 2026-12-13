package com.fadcam.ui;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AudioSettingsFragment
 * Modular extraction of audio related settings from legacy SettingsFragment.
 * Preserves EXACT logic & preference keys. UI presented as settings rows.
 */
public class AudioSettingsFragment extends Fragment {

    private static final String TAG = "AudioSettingsFragment";

    private SharedPreferencesManager prefs;

    // Row value TextViews
    private TextView valueRecordAudio;
    private TextView valueInputSource;
    private TextView valueRawAudio;
    private TextView valueAdvancedSummary;

    // Row containers for enabling/disabling when record audio off
    private View rowInputSource;
    private View rowAdvanced;
    private View rowRawAudio;

    // State mirrors (legacy variables)
    private final List<AudioDeviceInfo> availableInputMics = new ArrayList<>();
    private final List<String> availableMicLabels = new ArrayList<>();
    private AudioDeviceInfo selectedMic = null; // Null = phone mic / no external
    private boolean headphonesNoMicDetected = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_audio, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        prefs = SharedPreferencesManager.getInstance(requireContext());
        bindViews(view);
        bindRowHandlers(view);
        refreshMicList();
        refreshAllValues();
    View back = view.findViewById(R.id.back_button);
    if(back!=null){ back.setOnClickListener(v -> com.fadcam.ui.OverlayNavUtil.dismissWithBackFeedback(requireActivity(), v)); }
        // Removed redundant back handling; central navigation handles this globally.
    }

    // Removed handleBack(): obsolete after centralized overlay/back implementation.

    private void bindViews(View root){
        valueRecordAudio = root.findViewById(R.id.value_record_audio);
        valueInputSource = root.findViewById(R.id.value_audio_input_source);
        valueRawAudio = root.findViewById(R.id.value_raw_audio);
        valueAdvancedSummary = root.findViewById(R.id.value_audio_advanced);
        rowInputSource = root.findViewById(R.id.row_audio_input_source);
    rowAdvanced = root.findViewById(R.id.row_audio_advanced);
    rowRawAudio = root.findViewById(R.id.row_raw_audio);
    }

    private void bindRowHandlers(View root){
    // Pill-style tap animation for every tappable arrow row.
    // Wide full-width rows: smaller scale (1.03) so the growth stays subtle.
    int[] rowIds = { R.id.row_record_audio, R.id.row_audio_input_source, R.id.row_raw_audio, R.id.row_audio_advanced };
    root.findViewById(R.id.row_record_audio).setOnClickListener(v -> showRecordAudioBottomSheet());
    rowInputSource.setOnClickListener(v -> showMicSelectionBottomSheet());
    root.findViewById(R.id.row_raw_audio).setOnClickListener(v -> showRawAudioBottomSheet());
        rowAdvanced.setOnClickListener(v -> showAudioAdvancedBottomSheet());
    }

    private void refreshAllValues(){
        boolean rec = prefs.isRecordAudioEnabled();
    valueRecordAudio.setText(rec? getString(R.string.setting_enabled) : getString(R.string.setting_disabled));

        updateAudioInputSourceStatusUI();

        boolean raw = prefs.isRawAudioEnabled();
        if(valueRawAudio!=null){
            valueRawAudio.setText(raw? getString(R.string.setting_enabled) : getString(R.string.setting_disabled));
        }

        // Advanced summary (bitrate + sampling)
        int br = prefs.getAudioBitrate();
        int sr = prefs.getAudioSamplingRate();
        valueAdvancedSummary.setText(String.format(Locale.getDefault(), getString(R.string.setting_audio_advanced_summary), br, sr));
    // Enable/disable dependent rows (mic & advanced) when recording disabled
    updateDependentRowStates(rec);
    }

    private void toggleRecordAudio(){
        boolean current = prefs.isRecordAudioEnabled();
        prefs.setRecordAudioEnabled(!current);
        refreshAllValues();
    }

    private void showRawAudioBottomSheet(){
        boolean enabled = prefs.isRawAudioEnabled();
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        final String resultKey = "picker_result_raw_audio";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k,b)->{
            if(b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)){
                boolean state = b.getBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE);
                prefs.setRawAudioEnabled(state);
                refreshAllValues();
            }
        });
        String helper = getString(R.string.helper_raw_audio);
        // Honest capability note: when UNPROCESSED isn't supported we fall back to
        // VOICE_RECOGNITION (still bypasses most platform processing).
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    requireContext().getSystemService(Context.AUDIO_SERVICE);
            boolean unprocessedSupported = am != null && "true".equalsIgnoreCase(
                    am.getProperty(android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
            FLog.i("FadCamRawAudio", "UI: UNPROCESSED supported = " + unprocessedSupported);
            if (!unprocessedSupported) {
                helper += "\n\n" + getString(R.string.raw_audio_unprocessed_note);
            }
        } catch (Exception e) {
            FLog.w("FadCamRawAudio", "UI: raw audio capability check failed: " + e.getMessage());
        }
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceWithSwitch(
                getString(R.string.row_raw_audio_title), items, null, resultKey, helper,
                getString(R.string.row_raw_audio_title), enabled);
        // Show a clear warning banner when fully raw audio isn't available on this device,
        // so users can't miss it even if they don't read the footer below.
        boolean unprocessedSupported = false;
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    requireContext().getSystemService(Context.AUDIO_SERVICE);
            unprocessedSupported = am != null && "true".equalsIgnoreCase(
                    am.getProperty(android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
        } catch (Exception e) {
            FLog.w("FadCamRawAudio", "UI: raw audio capability check failed: " + e.getMessage());
        }
        if (!unprocessedSupported && sheet.getArguments() != null) {
            sheet.getArguments().putString(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_BANNER_TEXT,
                    getString(R.string.raw_audio_banner));
        }
        sheet.show(getParentFragmentManager(), "raw_audio_picker");
    }

    private void showRecordAudioBottomSheet(){
        boolean enabled = prefs.isRecordAudioEnabled();
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>(); // No nested items now
        final String resultKey = "picker_result_record_audio";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k,b)->{
            if(b.containsKey(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)){
                boolean state = b.getBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE);
                prefs.setRecordAudioEnabled(state);
                refreshAllValues();
            }
        });
        String helper = getString(R.string.helper_record_audio);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceWithSwitch(
                getString(R.string.row_record_audio_title), items, null, resultKey, helper,
                getString(R.string.row_record_audio_title), enabled);
        sheet.show(getParentFragmentManager(), "record_audio_picker");
    }

    // --- Legacy audio input source logic (copied & adapted) ---
    private void refreshMicList(){
        availableInputMics.clear();
        availableMicLabels.clear();
        headphonesNoMicDetected = false;
        Context ctx = getContext(); if(ctx==null) return;
        AudioManager audioManager = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        try{
            AudioDeviceInfo[] devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS);
            if(devices!=null){
                for(AudioDeviceInfo device: devices){
                    if(device==null) continue;
                    int type = device.getType();
                    switch(type){
                        case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                        case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                        case AudioDeviceInfo.TYPE_USB_DEVICE:
                        case AudioDeviceInfo.TYPE_USB_HEADSET:
                        case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                        case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                        case AudioDeviceInfo.TYPE_BLE_HEADSET:
                        case AudioDeviceInfo.TYPE_BLE_BROADCAST:
                        case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                            // Acceptable external candidates
                            if(device.getType()==AudioDeviceInfo.TYPE_WIRED_HEADPHONES){
                                // Wired headphones w/o mic
                                headphonesNoMicDetected = true;
                                availableInputMics.add(null);
                                availableMicLabels.add(getString(R.string.audio_input_source_headphones_no_mic));
                            } else {
                                availableInputMics.add(device);
                                availableMicLabels.add(getAudioDeviceTypeString(type));
                            }
                            break;
                        default:
                            break; // ignore others
                    }
                }
            }
        }catch(Exception e){ FLog.e(TAG, "Error enumerating audio devices", e); }
        // Always add Phone Mic as first option
        availableMicLabels.add(0, getString(R.string.audio_input_source_phone));
        availableInputMics.add(0, null); // Represents phone mic
    }

    private String getAudioDeviceTypeString(int type){
        switch(type){
            case AudioDeviceInfo.TYPE_WIRED_HEADSET: return getString(R.string.audio_device_type_wired_headset);
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES: return getString(R.string.audio_device_type_wired_headphones);
            case AudioDeviceInfo.TYPE_USB_DEVICE: return getString(R.string.audio_device_type_usb);
            case AudioDeviceInfo.TYPE_USB_HEADSET: return getString(R.string.audio_device_type_usb_headset);
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: return getString(R.string.audio_device_type_bt_sco);
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP: return getString(R.string.audio_device_type_bt_a2dp);
            case AudioDeviceInfo.TYPE_BLE_HEADSET: return getString(R.string.audio_device_type_ble_headset);
            case AudioDeviceInfo.TYPE_BLE_BROADCAST: return getString(R.string.audio_device_type_ble_broadcast);
            case AudioDeviceInfo.TYPE_BLE_SPEAKER: return getString(R.string.audio_device_type_ble_speaker);
            case AudioDeviceInfo.TYPE_BUILTIN_MIC: return getString(R.string.audio_device_type_builtin_mic);
        }
        return getString(R.string.audio_device_type_external);
    }

    private void showMicSelectionBottomSheet(){
        if(getContext()==null) return;
        refreshMicList();
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        // Build list
        for(int i=0;i<availableMicLabels.size();i++){
            String label = availableMicLabels.get(i);
            String id = label; // use label as id for now (legacy logic based on label match)
            items.add(new com.fadcam.ui.picker.OptionItem(id, label));
        }
        final String resultKey = "picker_result_audio_mic";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k,b)->{
            String sel = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if(sel==null) return;
            // Match legacy behavior by comparing label text
            int index = availableMicLabels.indexOf(sel);
            if(index>=0){
                if(sel.equals(getString(R.string.audio_input_source_phone))){
                    prefs.setAudioInputSource(SharedPreferencesManager.AUDIO_INPUT_SOURCE_PHONE);
                    prefs.setAudioInputDeviceType(-1);
                    prefs.setAudioInputDeviceName(null);
                    selectedMic = null;
                } else if(sel.equals(getString(R.string.audio_input_source_headphones_no_mic))){
                    prefs.setAudioInputSource(SharedPreferencesManager.AUDIO_INPUT_SOURCE_PHONE);
                    prefs.setAudioInputDeviceType(-1);
                    prefs.setAudioInputDeviceName(null);
                    selectedMic = null;
                } else {
                    prefs.setAudioInputSource(SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED);
                    AudioDeviceInfo dev = availableInputMics.get(index);
                    selectedMic = dev;
                    if (dev != null) {
                        prefs.setAudioInputDeviceType(dev.getType());
                        CharSequence productName = dev.getProductName();
                        prefs.setAudioInputDeviceName(productName != null ? productName.toString() : null);
                    }
                }
                updateAudioInputSourceStatusUI();
                refreshAllValues();
            }
        });
        String helper = getString(R.string.setting_audio_input_source_title);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                getString(R.string.setting_audio_input_source_title), items, null, resultKey, helper);
        sheet.show(getParentFragmentManager(), "audio_mic_picker");
    }

    private void updateAudioInputSourceStatusUI(){
        if(valueInputSource==null) return;
        String pref = prefs.getAudioInputSource();
        String status;
        if(SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED.equals(pref)){
            String typeLabel = getDeviceTypeLabel(prefs.getAudioInputDeviceType());
            String deviceName = prefs.getAudioInputDeviceName();
            if(deviceName != null && !deviceName.isEmpty()){
                status = typeLabel + ": " + deviceName;
            } else {
                status = typeLabel;
            }
        } else {
            if(headphonesNoMicDetected){
                status = getString(R.string.setting_audio_input_source_status_default) + " " + getString(R.string.setting_no_mic_headphones);
            } else {
                status = getString(R.string.setting_audio_input_source_status_default);
            }
        }
        valueInputSource.setText(status);
        FLog.i(TAG, "Audio input source status updated. Pref: " + pref + ", type: " + prefs.getAudioInputDeviceType() + ", name: " + prefs.getAudioInputDeviceName());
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

    private void showAudioAdvancedBottomSheet(){
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem("bitrate", getString(R.string.dialog_audio_bitrate_label)));
        items.add(new com.fadcam.ui.picker.OptionItem("sampling", getString(R.string.dialog_audio_sampling_rate_label)));
        final String resultKey = "picker_result_audio_advanced";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (k,b)->{
            String sel = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if(sel==null) return;
            switch(sel){
                case "bitrate":
                    showBitrateInputSheet();
                    break;
                case "sampling":
                    showSamplingRateInputSheet();
                    break;
            }
        });
        String helper = getString(R.string.dialog_audio_settings_summary);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                getString(R.string.dialog_audio_settings_title), items, null, resultKey, helper);
        sheet.show(getParentFragmentManager(), "audio_advanced_picker");
    }

    private void showBitrateInputSheet(){
        final String rk = "num_result_audio_bitrate";
        getParentFragmentManager().setFragmentResultListener(rk, this, (k,b)->{
            if(b.containsKey(com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER)){
                int br = b.getInt(com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER);
                prefs.setAudioBitrate(br);
                refreshAllValues();
            }
        });
    // Legacy valid range 64000 - 384000 bps (AAC). Threshold hints around common recommendations.
    String lowMsg = getString(R.string.helper_audio_bitrate_low_hint);
    String highMsg = getString(R.string.helper_audio_bitrate_high_hint);
    // Build sheet with reset & description (including recommended value marker)
    com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment sheet = com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.newInstance(
        getString(R.string.dialog_audio_bitrate_label), 64000, 384000, prefs.getAudioBitrate(), getString(R.string.helper_audio_bitrate_detail) + " " + getString(R.string.label_recommended) + ": 192000", 128000, 320000, lowMsg, highMsg, rk);
    // Add extra args for reset
    if(sheet.getArguments()!=null){
        sheet.getArguments().putBoolean(com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.ARG_SHOW_RESET, true);
        sheet.getArguments().putInt(com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.ARG_DEFAULT_VALUE, 192000);
    sheet.getArguments().putString(com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.ARG_DESCRIPTION, getString(R.string.helper_audio_bitrate_detail) + "\n" + getString(R.string.audio_bitrate_recommended_line));
    sheet.getArguments().putString(com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.ARG_FOOTER, getString(R.string.audio_bitrate_footer));
    }
        sheet.show(getParentFragmentManager(), "audio_bitrate_input");
    }

    private void showSamplingRateInputSheet(){
        final String rk = "picker_result_sampling_rate";
        getParentFragmentManager().setFragmentResultListener(rk, this, (k,b)->{
            String sel = b.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if(sel==null) return;
            if(sel.equals("44100")){
                prefs.setAudioSamplingRate(44100);
            } else if(sel.equals("48000")) {
                prefs.setAudioSamplingRate(48000);
            }
            refreshAllValues();
        });
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        int current = prefs.getAudioSamplingRate();
        items.add(new com.fadcam.ui.picker.OptionItem("44100", "44100 Hz" + (current==44100?"" : "")));
        items.add(new com.fadcam.ui.picker.OptionItem("48000", "48000 Hz " + getString(R.string.label_recommended)));
    String helper = getString(R.string.helper_audio_sampling_detail) + "\n" + getString(R.string.helper_audio_sampling_recommended);
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet = com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                getString(R.string.dialog_audio_sampling_rate_label), items, String.valueOf(current), rk, helper);
        sheet.show(getParentFragmentManager(), "audio_sampling_picker");
    }

    private void updateDependentRowStates(boolean recordAudioEnabled){
        float disabledAlpha = 0.45f;
        if(rowInputSource!=null){
            rowInputSource.setAlpha(recordAudioEnabled?1f:disabledAlpha);
            rowInputSource.setEnabled(recordAudioEnabled);
            if(recordAudioEnabled){
                rowInputSource.setOnClickListener(v-> showMicSelectionBottomSheet());
            } else {
                rowInputSource.setOnClickListener(null);
            }
        }
        if(rowAdvanced!=null){
            rowAdvanced.setAlpha(recordAudioEnabled?1f:disabledAlpha);
            rowAdvanced.setEnabled(recordAudioEnabled);
            if(recordAudioEnabled){
                rowAdvanced.setOnClickListener(v-> showAudioAdvancedBottomSheet());
            } else {
                rowAdvanced.setOnClickListener(null);
            }
        }
        if(rowRawAudio!=null){
            rowRawAudio.setAlpha(recordAudioEnabled?1f:disabledAlpha);
            rowRawAudio.setEnabled(recordAudioEnabled);
            if(recordAudioEnabled){
                rowRawAudio.setOnClickListener(v-> showRawAudioBottomSheet());
            } else {
                rowRawAudio.setOnClickListener(null);
            }
        }
    }
}
