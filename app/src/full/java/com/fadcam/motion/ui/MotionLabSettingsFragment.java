package com.fadcam.motion.ui;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.Constants;
import com.fadcam.motion.data.SharedPrefsMotionSettingsRepository;
import com.fadcam.motion.presentation.MotionLabViewModel;
import com.fadcam.motion.presentation.MotionLabViewModelFactory;
import com.fadcam.motion.presentation.MotionLabViewState;
import com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;
import com.fadcam.ui.AvatarToggleView;
import com.fadcam.ui.MotionLabInfoBottomSheetFragment;
import com.fadcam.ui.OverlayNavUtil;

import java.util.ArrayList;

public class MotionLabSettingsFragment extends Fragment {

    private MotionLabViewModel viewModel;

    private TextView valueMotionStatus;
    private TextView valueSensitivity;
    private TextView valueTriggerMode;
    private TextView valueAnalysisFps;
    private TextView valueAiInterval;
    private TextView valueAnalysisResolution;
    private TextView valueDebounce;
    private TextView valuePostRoll;
    private TextView valuePreRoll;
    private TextView valueDebugState;
    private TextView valueDebugScore;
    private TextView valueDebugThreshold;
    private TextView valueDebugAction;
    private TextView valueDebugPerson;
    private TextView valueDebugMetrics;
    private TextView valueDebugSource;
    private com.fadcam.ui.animations.AnimationView animationMotionDebug;
    private View buttonDebugCopy;
    private AvatarToggleView switchMotionEnabled;
    private AvatarToggleView switchMotionAutoTorch;
    private String latestDebugSnapshot = "";
    private boolean motionDebugReceiverRegistered = false;
    private final BroadcastReceiver motionDebugReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Constants.BROADCAST_MOTION_LAB_DEBUG.equals(intent.getAction())) {
                return;
            }
            updateDebugValues(intent);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_motion_lab, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        initViewModel();
        bindViews(view);
        setupClickListeners(view);
        observeState();
        bindAssetBanners(view);
    }

    /**
     * Shows a download prompt for any engine this screen needs but does not have.
     *
     * <p>Each surface renders its own banner, per the plan: no shared layout does this for
     * everyone. Recomputed on resume so a file deleted later brings the banner back.
     */
    /**
     * One banner per component, created once and refreshed in place.
     *
     * <p>Rebuilding them on every change was the cause of three separate reports: the second
     * Download tap was swallowed because the button was destroyed under the finger, the other
     * banner's progress reset to zero because a fresh view started at -1, and a completed one
     * flashed 0% before disappearing. All three disappear now that the views persist and only
     * their contents are re-read.
     */
    private void bindAssetBanners(@NonNull View view) {
        android.widget.LinearLayout host = view.findViewById(R.id.motion_asset_banner);
        if (host == null) {
            return;
        }

        // Build once.
        if (motionBanners == null) {
            motionBanners = new android.view.View[]{
                    buildBanner(com.fadcam.assets.Asset.OPENCV, R.string.assets_reason_opencv),
                    buildBanner(com.fadcam.assets.Asset.MODELS, R.string.assets_reason_models),
            };
            host.removeAllViews();
            for (android.view.View b : motionBanners) {
                host.addView(b);
            }
        }

        // Refresh, never rebuild.
        boolean anyVisible = false;
        for (android.view.View b : motionBanners) {
            if (b instanceof com.fadcam.ui.AssetBanner) {
                ((com.fadcam.ui.AssetBanner) b).refresh();
            }
            if (b.getVisibility() == android.view.View.VISIBLE) {
                anyVisible = true;
            }
        }
        host.setVisibility(anyVisible ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    /** Cached so a refresh does not recreate the views. */
    private android.view.View[] motionBanners;

    private android.view.View buildBanner(com.fadcam.assets.Asset asset, int reasonRes) {
        return com.fadcam.ui.AssetBanner.create(
                requireContext(), asset, getString(reasonRes),
                // The callback no longer rebuilds; the banner updates itself through
                // AssetEvents, which is the single source of truth for live state.
                a -> bindAssetBanners(requireActivity().findViewById(android.R.id.content)));
    }

    private void initViewModel() {
        SharedPrefsMotionSettingsRepository repository = new SharedPrefsMotionSettingsRepository(
            SharedPreferencesManager.getInstance(requireContext())
        );
        MotionLabViewModelFactory factory = new MotionLabViewModelFactory(repository);
        viewModel = new ViewModelProvider(this, factory).get(MotionLabViewModel.class);
    }

    private void bindViews(@NonNull View view) {
        valueMotionStatus = view.findViewById(R.id.value_motion_status);
        valueSensitivity = view.findViewById(R.id.value_motion_sensitivity);
        valueTriggerMode = view.findViewById(R.id.value_motion_trigger_mode);
        valueAnalysisFps = view.findViewById(R.id.value_motion_analysis_fps);
        valueAiInterval = view.findViewById(R.id.value_motion_ai_interval);
        valueAnalysisResolution = view.findViewById(R.id.value_motion_analysis_resolution);
        valueDebounce = view.findViewById(R.id.value_motion_debounce);
        valuePostRoll = view.findViewById(R.id.value_motion_post_roll);
        valuePreRoll = view.findViewById(R.id.value_motion_pre_roll);
        valueDebugState = view.findViewById(R.id.value_motion_debug_state);
        valueDebugScore = view.findViewById(R.id.value_motion_debug_score);
        valueDebugThreshold = view.findViewById(R.id.value_motion_debug_threshold);
        valueDebugAction = view.findViewById(R.id.value_motion_debug_action);
        valueDebugPerson = view.findViewById(R.id.value_motion_debug_person);
        valueDebugMetrics = view.findViewById(R.id.value_motion_debug_metrics);
        valueDebugSource = view.findViewById(R.id.value_motion_debug_source);
        animationMotionDebug = view.findViewById(R.id.animation_motion_debug);
        if (animationMotionDebug != null) {
            animationMotionDebug.playOnce(0L);
            animationMotionDebug.setAmbientEnabled(true);
        }
        buttonDebugCopy = view.findViewById(R.id.button_motion_debug_copy);
        switchMotionEnabled = view.findViewById(R.id.switch_motion_enabled);
        switchMotionAutoTorch = view.findViewById(R.id.switch_motion_auto_torch);
    }

    private void setupClickListeners(@NonNull View view) {
        View back = view.findViewById(R.id.back_button);
        if (back != null) {
            back.setOnClickListener(v -> { OverlayNavUtil.backFeedback(v); handleBack(); });
        }

        switchMotionEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> viewModel.onEnabledChanged(isChecked));
        switchMotionAutoTorch.setOnCheckedChangeListener((buttonView, isChecked) -> viewModel.onAutoTorchChanged(isChecked));
        // Row click listeners — tapping anywhere on the row triggers the respective toggle.
        view.findViewById(R.id.row_motion_enabled).setOnClickListener(v -> switchMotionEnabled.performClick());
        view.findViewById(R.id.row_motion_auto_torch).setOnClickListener(v -> switchMotionAutoTorch.performClick());

        view.findViewById(R.id.row_motion_trigger_mode).setOnClickListener(v -> showTriggerModePicker());
        view.findViewById(R.id.row_motion_sensitivity).setOnClickListener(v -> showSensitivityInput());
        view.findViewById(R.id.row_motion_analysis_fps).setOnClickListener(v -> showAnalysisFpsPicker());
        View aiIntervalRow = view.findViewById(R.id.row_motion_ai_interval);
        if (aiIntervalRow != null) {
            aiIntervalRow.setOnClickListener(v -> showAiIntervalPicker());
        }
        view.findViewById(R.id.row_motion_analysis_resolution).setOnClickListener(v -> showAnalysisResolutionPicker());
        view.findViewById(R.id.row_motion_debounce).setOnClickListener(v -> showDebounceInput());
        view.findViewById(R.id.row_motion_post_roll).setOnClickListener(v -> showPostRollInput());
        view.findViewById(R.id.row_motion_pre_roll).setOnClickListener(v -> showPreRollInput());
        View info = view.findViewById(R.id.info_button);
        if (info != null) {
            info.setOnClickListener(v -> showMotionLabInfoBottomSheet());
        }
        if (buttonDebugCopy != null) {
            buttonDebugCopy.setOnClickListener(v -> copyDebugSnapshot());
        }
    }

    private void observeState() {
        viewModel.getState().observe(getViewLifecycleOwner(), this::render);
    }

    private void render(MotionLabViewState state) {
        switchMotionEnabled.setOnCheckedChangeListener(null);
        switchMotionEnabled.setChecked(state.enabled);
        switchMotionEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> viewModel.onEnabledChanged(isChecked));

        switchMotionAutoTorch.setOnCheckedChangeListener(null);
        switchMotionAutoTorch.setChecked(state.autoTorchEnabled);
        switchMotionAutoTorch.setOnCheckedChangeListener((buttonView, isChecked) -> viewModel.onAutoTorchChanged(isChecked));

        valueMotionStatus.setText(state.enabled
            ? getString(R.string.motion_lab_status_enabled)
            : getString(R.string.motion_lab_status_disabled));
        valueSensitivity.setText(getString(R.string.motion_lab_percent_value, state.sensitivity));
        if (valueTriggerMode != null) {
            String triggerLabel = state.triggerMode
                    == com.fadcam.motion.domain.model.MotionTriggerMode.PERSON_CONFIRMED
                    ? getString(R.string.motion_lab_trigger_person_confirmed)
                    : getString(R.string.motion_lab_trigger_any_motion);
            valueTriggerMode.setText(triggerLabel);
        }
        valueAnalysisFps.setText(getString(R.string.motion_lab_fps_value, state.analysisFps));
        if (valueAiInterval != null) {
            int ms = SharedPreferencesManager.getInstance(requireContext()).getMotionAiIntervalMs();
            valueAiInterval.setText(ms > 0
                    ? getString(R.string.motion_lab_ai_interval_value, ms)
                    : getString(R.string.motion_lab_ai_interval_auto));
        }
        if (valueAnalysisResolution != null) {
            valueAnalysisResolution.setText(state.analysisResolution + "p");
        }
        valueDebounce.setText(getString(R.string.motion_lab_ms_value, state.debounceMs));
        valuePostRoll.setText(getString(R.string.motion_lab_seconds_value, state.postRollMs / 1000));
        if (valuePreRoll != null) {
            valuePreRoll.setText(getString(R.string.motion_lab_seconds_value, state.preRollSeconds));
        }
    }

    private void showTriggerModePicker() {
        MotionLabViewState current = viewModel.getState().getValue();
        com.fadcam.motion.domain.model.MotionTriggerMode initial =
                current == null ? com.fadcam.motion.domain.model.MotionTriggerMode.ANY_MOTION
                        : current.triggerMode;

        // Person-confirmed mode is backed by RF-DETR Nano. Ask the process-wide
        // runtime for its state; never construct the 56 MB model here just to check
        // availability (the old code did that on the UI thread and leaked it).
        com.fadcam.motion.domain.detector.ObjectDetectionRuntime.ensureStarted(requireContext());
        com.fadcam.motion.domain.detector.ObjectDetectionRuntime.State aiState =
                com.fadcam.motion.domain.detector.ObjectDetectionRuntime.getState();
        String tooSlow = com.fadcam.motion.domain.detector.ObjectDetectionRuntime
                .getTooSlowReason();
        boolean personDetectorUnavailable =
                aiState == com.fadcam.motion.domain.detector.ObjectDetectionRuntime.State.UNAVAILABLE
                        || tooSlow != null;
        String personSubtitle = getString(R.string.motion_lab_trigger_person_confirmed_desc);
        if (tooSlow != null) {
            // Measured on this device, not assumed from its model name.
            personSubtitle = tooSlow;
        } else if (personDetectorUnavailable) {
            String reason = com.fadcam.motion.domain.detector.ObjectDetectionRuntime
                    .getUnavailableReason();
            if (reason != null && !reason.isEmpty()) {
                personSubtitle = reason;
            }
        }

        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(
                com.fadcam.motion.domain.model.MotionTriggerMode.ANY_MOTION.getValue(),
                getString(R.string.motion_lab_trigger_any_motion),
                getString(R.string.motion_lab_trigger_any_motion_desc)));
        items.add(new OptionItem(
                com.fadcam.motion.domain.model.MotionTriggerMode.PERSON_CONFIRMED.getValue(),
                getString(R.string.motion_lab_trigger_person_confirmed),
                personSubtitle,
                null, null, null, null, null, null, null, null,
                personDetectorUnavailable));

        final String resultKey = "motion_trigger_mode_picker";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (key, bundle) -> {
            String selected = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (selected == null) {
                return;
            }
            viewModel.onTriggerModeChanged(
                    com.fadcam.motion.domain.model.MotionTriggerMode.fromValue(selected));
            // Start the model when person-confirmed is selected; release it when the
            // trigger no longer needs it and no forensic feature does either.
            com.fadcam.motion.domain.detector.ObjectDetectionRuntime.sync(requireContext());
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
            getString(R.string.motion_lab_trigger_mode),
            items,
            initial.getValue(),
            resultKey,
            getString(R.string.motion_lab_trigger_mode_helper)
        );
        sheet.show(getParentFragmentManager(), resultKey + "_sheet");
    }

    /**
     * Lets the user pin the detection interval instead of letting the app derive it
     * from the device's measured speed. 0 (Automatic) restores the adaptive cadence.
     */
    private void showAiIntervalPicker() {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(requireContext());
        int current = prefs.getMotionAiIntervalMs();
        androidx.appcompat.app.AlertDialog.Builder builder =
                new androidx.appcompat.app.AlertDialog.Builder(requireContext());
        builder.setTitle(getString(R.string.motion_lab_ai_interval));
        builder.setMessage(getString(R.string.motion_lab_ai_interval_hint));
        final android.widget.EditText input = new android.widget.EditText(requireContext());
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint(getString(R.string.motion_lab_ai_interval_auto));
        if (current > 0) {
            input.setText(String.valueOf(current));
            input.setSelection(input.getText().length());
        }
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(requireContext());
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input);
        builder.setView(wrap);
        builder.setPositiveButton(android.R.string.ok, (d, w) -> {
            String raw = input.getText() == null ? "" : input.getText().toString().trim();
            int value = raw.isEmpty() ? 0 : Integer.parseInt(raw);
            prefs.setMotionAiIntervalMs(value);
            MotionLabViewState state = viewModel.getState().getValue();
            render(state != null ? state : viewModel.getState().getValue());
        });
        builder.setNeutralButton(R.string.motion_lab_ai_interval_auto, (d, w) -> {
            prefs.setMotionAiIntervalMs(0);
            MotionLabViewState state = viewModel.getState().getValue();
            render(state != null ? state : viewModel.getState().getValue());
        });
        builder.setNegativeButton(android.R.string.cancel, null);
        builder.show();
    }

    private void showAnalysisFpsPicker() {
        MotionLabViewState current = viewModel.getState().getValue();
        int initial = current == null ? 10 : current.analysisFps;
        // The engine analyses between 1 and 15 fps (OpenCV is additionally capped to
        // 5-10 fps because a higher rate starves the encoder). Offering 120 here made
        // the UI lie: the value was accepted and then silently clamped.
        showNumericInput(
            "rk_motion_analysis_fps",
            getString(R.string.motion_lab_analysis_fps),
            1,
            15,
            initial,
            getString(R.string.motion_lab_analysis_helper),
            value -> viewModel.onAnalysisFpsChanged(value)
        );
    }

    private void showPreRollInput() {
        MotionLabViewState current = viewModel.getState().getValue();
        int initial = current == null ? 2 : current.preRollSeconds;
        showNumericInput(
            "rk_motion_pre_roll",
            getString(R.string.motion_lab_pre_roll),
            initial,
            0,
            10,
            getString(R.string.motion_lab_pre_roll_hint),
            value -> viewModel.onPreRollSecondsChanged(value)
        );
    }

    private void showAnalysisResolutionPicker() {
        MotionLabViewState current = viewModel.getState().getValue();
        int initial = current == null ? 720 : current.analysisResolution;

        // Same bottom-sheet picker every other settings screen in the app uses.
        int[] values = {480, 720, 1080};
        String[] titles = {"480p", "720p", "1080p"};
        String[] subtitles = {
            getString(R.string.motion_lab_analysis_resolution_480_hint),
            getString(R.string.motion_lab_analysis_resolution_720_hint),
            getString(R.string.motion_lab_analysis_resolution_1080_hint)
        };
        ArrayList<OptionItem> items = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            items.add(new OptionItem(
                String.valueOf(values[i]),
                titles[i],
                subtitles[i]
            ));
        }

        final String resultKey = "motion_analysis_resolution_picker";
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (key, bundle) -> {
            String selected = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (selected == null) {
                return;
            }
            try {
                viewModel.onAnalysisResolutionChanged(Integer.parseInt(selected));
            } catch (NumberFormatException ignored) {
            }
        });

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
            getString(R.string.motion_lab_analysis_resolution),
            items,
            String.valueOf(initial),
            resultKey,
            getString(R.string.motion_lab_analysis_resolution_hint)
        );
        sheet.show(getParentFragmentManager(), resultKey + "_sheet");
    }

    private void showSensitivityInput() {
        MotionLabViewState current = viewModel.getState().getValue();
        int initial = current == null ? 80 : current.sensitivity;
        showNumericInput(
            "rk_motion_sensitivity",
            getString(R.string.motion_lab_sensitivity),
            0,
            100,
            initial,
            getString(R.string.motion_lab_sensitivity_hint),
            value -> viewModel.onSensitivityChanged(value)
        );
    }

    private void showDebounceInput() {
        MotionLabViewState current = viewModel.getState().getValue();
        int initial = current == null ? 220 : current.debounceMs;
        showNumericInput(
            "rk_motion_debounce",
            getString(R.string.motion_lab_debounce),
            0,
            60000,
            initial,
            getString(R.string.motion_lab_debounce_hint),
            value -> viewModel.onDebounceMsChanged(value)
        );
    }

    private void showPostRollInput() {
        MotionLabViewState current = viewModel.getState().getValue();
        int initialSeconds = current == null ? 10 : current.postRollMs / 1000;
        showNumericInput(
            "rk_motion_post_roll",
            getString(R.string.motion_lab_post_roll),
            0,
            3600,
            initialSeconds,
            getString(R.string.motion_lab_post_roll_hint),
            value -> viewModel.onPostRollMsChanged(value * 1000)
        );
    }

    private void showNumericInput(
        String resultKey,
        String title,
        int min,
        int max,
        int initial,
        String helper,
        IntConsumer consumer
    ) {
        final String pickerResultKey = resultKey + "_picker";
        final String inputResultKey = resultKey + "_input";

        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(
            "set_value",
            getString(R.string.motion_lab_set_value_row_title),
            getString(R.string.motion_lab_set_value_row_subtitle, initial),
            null,
            null,
            R.drawable.ic_arrow_right
        ));

        PickerBottomSheetFragment pickerSheet = PickerBottomSheetFragment.newInstance(
            title,
            items,
            null,
            pickerResultKey,
            helper
        );
        if (pickerSheet.getArguments() != null) {
            pickerSheet.getArguments().putBoolean(PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }

        getParentFragmentManager().setFragmentResultListener(pickerResultKey, this, (key, bundle) -> {
            String selected = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (!"set_value".equals(selected)) {
                return;
            }
            MaterialNumberPickerBottomSheetFragment inputSheet = MaterialNumberPickerBottomSheetFragment.newInstance(
                title,
                min,
                max,
                initial,
                getString(R.string.universal_enter_number),
                min,
                max,
                helper,
                helper,
                inputResultKey
            );
            if (inputSheet.getArguments() != null) {
                inputSheet.getArguments().putBoolean(
                        MaterialNumberPickerBottomSheetFragment.ARG_SHOW_RESET, true);
                inputSheet.getArguments().putInt(
                        MaterialNumberPickerBottomSheetFragment.ARG_DEFAULT_VALUE, initial);
                inputSheet.getArguments().putString(
                        MaterialNumberPickerBottomSheetFragment.ARG_FOOTER, helper);
            }
            getParentFragmentManager().setFragmentResultListener(inputResultKey, this, (inputKey, inputBundle) -> {
                int value = inputBundle.getInt(MaterialNumberPickerBottomSheetFragment.RESULT_NUMBER, initial);
                consumer.accept(value);
            });
            inputSheet.show(getParentFragmentManager(), inputResultKey + "_sheet");
        });

        pickerSheet.show(getParentFragmentManager(), pickerResultKey + "_sheet");
    }

    private void handleBack() {
        if (getActivity() != null) {
            OverlayNavUtil.dismiss(requireActivity());
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        SharedPreferencesManager.getInstance(requireContext()).setMotionDebugUiActive(true);
        registerMotionDebugReceiverIfNeeded();
        // Re-render the notices when an engine finishes downloading or is removed, even if
        // it happened on another screen.
        com.fadcam.assets.AssetEvents.register(assetListener);
        if (getView() != null) {
            bindAssetBanners(getView());
        }
    }

    /** Re-reads both notices whenever any component changes. */
    private final com.fadcam.assets.AssetEvents.Listener assetListener =
            new com.fadcam.assets.AssetEvents.Listener() {
        @Override
        public void onAssetChanged(@androidx.annotation.NonNull com.fadcam.assets.Asset a) {
            if (isAdded() && getView() != null) {
                bindAssetBanners(getView());
            }
        }
    };

    @Override
    public void onStop() {
        if (isAdded()) {
            SharedPreferencesManager.getInstance(requireContext()).setMotionDebugUiActive(false);
        }
        unregisterMotionDebugReceiverIfNeeded();
        com.fadcam.assets.AssetEvents.unregister(assetListener);
        super.onStop();
    }

        // Lint cannot see that the Android 14 requirement is met below: the 3-argument
    // registerReceiver() with an explicit RECEIVER_NOT_EXPORTED flag is used on
    // TIRAMISU+, and the 2-argument form is only reached on older versions where
    // the flag is not required.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
private void registerMotionDebugReceiverIfNeeded() {
        if (motionDebugReceiverRegistered || getContext() == null) {
            return;
        }
        IntentFilter filter = new IntentFilter(Constants.BROADCAST_MOTION_LAB_DEBUG);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requireContext().registerReceiver(
                    motionDebugReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                );
            } else {
                requireContext().registerReceiver(motionDebugReceiver, filter);
            }
            motionDebugReceiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterMotionDebugReceiverIfNeeded() {
        if (!motionDebugReceiverRegistered || getContext() == null) {
            return;
        }
        try {
            requireContext().unregisterReceiver(motionDebugReceiver);
        } catch (Exception ignored) {
        } finally {
            motionDebugReceiverRegistered = false;
        }
    }

    private void updateDebugValues(@NonNull Intent intent) {
        String state = intent.getStringExtra(Constants.EXTRA_MOTION_DEBUG_STATE);
        String action = intent.getStringExtra(Constants.EXTRA_MOTION_DEBUG_ACTION);
        float score = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_SCORE, 0f);
        float raw = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_RAW_SCORE, 0f);
        float startThreshold = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_START_THRESHOLD, 0f);
        float stopThreshold = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_STOP_THRESHOLD, 0f);
        float personConf = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_PERSON_CONF, 0f);
        float changedArea = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_CHANGED_AREA, 0f);
        float strongArea = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_STRONG_AREA, 0f);
        float meanDelta = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_MEAN_DELTA, 0f);
        float bgDelta = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_BG_DELTA, 0f);
        float maxDelta = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_MAX_DELTA, 0f);
        boolean globalSuppressed = intent.getBooleanExtra(Constants.EXTRA_MOTION_DEBUG_GLOBAL_SUPPRESSED, false);
        boolean person = intent.getBooleanExtra(Constants.EXTRA_MOTION_DEBUG_PERSON, false);
        String className = intent.getStringExtra(Constants.EXTRA_MOTION_DEBUG_CLASS_NAME);
        float classConf = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_CLASS_CONF, 0f);
        String eventType = intent.getStringExtra(Constants.EXTRA_MOTION_DEBUG_EVENT_TYPE);
        int analysisW = intent.getIntExtra(Constants.EXTRA_MOTION_DEBUG_ANALYSIS_WIDTH, 0);
        int analysisH = intent.getIntExtra(Constants.EXTRA_MOTION_DEBUG_ANALYSIS_HEIGHT, 0);
        String backend = intent.getStringExtra(Constants.EXTRA_MOTION_DEBUG_BACKEND);
        float analysisFps = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_FPS, 0f);
        int blobCount = intent.getIntExtra(Constants.EXTRA_MOTION_DEBUG_BLOB_COUNT, 0);
        float centerX = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_CENTER_X, 0.5f);
        float centerY = intent.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_CENTER_Y, 0.5f);
        if (className == null || className.trim().isEmpty()) {
            className = eventType == null || eventType.trim().isEmpty() ? "-" : eventType.trim().toLowerCase();
        }

        valueDebugState.setText(state == null ? "-" : state);
        valueDebugScore.setText(getString(R.string.motion_lab_debug_score_value, raw, score));
        valueDebugThreshold.setText(getString(R.string.motion_lab_debug_threshold_value, startThreshold, stopThreshold));
        valueDebugAction.setText(action == null ? "-" : action);
        valueDebugPerson.setText(getString(
            R.string.motion_lab_debug_person_value,
            className,
            classConf,
            person ? "YES" : "NO",
            personConf
        ));
        valueDebugMetrics.setText(getString(
            R.string.motion_lab_debug_metrics_value,
            changedArea,
            strongArea,
            meanDelta,
            bgDelta,
            maxDelta,
            globalSuppressed ? "YES" : "NO"
        ));
        if (valueDebugSource != null) {
            valueDebugSource.setText(String.format(
                java.util.Locale.US,
                "%s · %dx%d · %.0ffps · blobs %d · center %.2f/%.2f",
                backend == null || backend.isEmpty() ? "-" : backend,
                analysisW,
                analysisH,
                analysisFps,
                blobCount,
                centerX,
                centerY
            ));
        }
        applyDebugTerminalColors(state, action, score, person, personConf);

        latestDebugSnapshot = "state=" + (state == null ? "-" : state)
            + ", action=" + (action == null ? "-" : action)
            + ", raw=" + String.format(java.util.Locale.US, "%.3f", raw)
            + ", smoothed=" + String.format(java.util.Locale.US, "%.3f", score)
            + ", startThreshold=" + String.format(java.util.Locale.US, "%.3f", startThreshold)
            + ", stopThreshold=" + String.format(java.util.Locale.US, "%.3f", stopThreshold)
            + ", class=" + className
            + ", classConf=" + String.format(java.util.Locale.US, "%.3f", classConf)
            + ", person=" + (person ? "YES" : "NO")
            + ", personConf=" + String.format(java.util.Locale.US, "%.3f", personConf)
            + ", area=" + String.format(java.util.Locale.US, "%.3f", changedArea)
            + ", strong=" + String.format(java.util.Locale.US, "%.3f", strongArea)
            + ", meanDelta=" + String.format(java.util.Locale.US, "%.3f", meanDelta)
            + ", bgDelta=" + String.format(java.util.Locale.US, "%.3f", bgDelta)
            + ", maxDelta=" + String.format(java.util.Locale.US, "%.3f", maxDelta)
            + ", globalSuppressed=" + (globalSuppressed ? "YES" : "NO");

    }

    private void applyDebugTerminalColors(String state, String action, float score, boolean person, float personConf) {
        int green = Color.parseColor("#7CFF8A");
        int cyan = Color.parseColor("#67E8F9");
        int amber = Color.parseColor("#FBBF24");
        int red = Color.parseColor("#F87171");
        int bright = Color.parseColor("#B2FF59");

        TextView[] views = new TextView[]{
            valueDebugState, valueDebugScore, valueDebugThreshold, valueDebugAction,
            valueDebugPerson, valueDebugMetrics, valueDebugSource
        };
        for (TextView tv : views) {
            if (tv != null) {
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextColor(green);
            }
        }
        if (valueDebugState != null) {
            if ("RECORDING".equals(state)) {
                valueDebugState.setTextColor(bright);
            } else if ("POST_ROLL".equals(state)) {
                valueDebugState.setTextColor(amber);
            } else {
                valueDebugState.setTextColor(cyan);
            }
        }
        if (valueDebugAction != null) {
            if ("START_RECORDING".equals(action)) {
                valueDebugAction.setTextColor(bright);
            } else if ("STOP_RECORDING".equals(action)) {
                valueDebugAction.setTextColor(red);
            }
        }
        if (valueDebugScore != null && score >= 0.22f) {
            valueDebugScore.setTextColor(bright);
        }
        if (valueDebugPerson != null && person && personConf >= 0.65f) {
            valueDebugPerson.setTextColor(cyan);
        }
    }

    private void showMotionLabInfoBottomSheet() {
        if (!isAdded() || getParentFragmentManager().isStateSaved()) {
            return;
        }
        MotionLabInfoBottomSheetFragment.newInstance()
            .show(getParentFragmentManager(), "motion_lab_info_sheet");
    }

    private void copyDebugSnapshot() {
        if (!isAdded()) {
            return;
        }
        String snapshot = latestDebugSnapshot == null || latestDebugSnapshot.isEmpty()
            ? getString(R.string.motion_lab_debug_no_snapshot)
            : latestDebugSnapshot;
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("Motion monitor snapshot", snapshot));
        Toast.makeText(requireContext(), getString(R.string.motion_lab_debug_copy_done), Toast.LENGTH_SHORT).show();
    }

    private interface IntConsumer {
        void accept(int value);
    }
}
