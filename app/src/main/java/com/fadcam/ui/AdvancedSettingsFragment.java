package com.fadcam.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.R;

/**
 * AdvancedSettingsFragment
 * Hosts power-user settings entry points.
 */
public class AdvancedSettingsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_advanced, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);

        View back = view.findViewById(R.id.back_button);
        if (back != null) {
            back.setOnClickListener(v -> { OverlayNavUtil.backFeedback(v); handleBack(); });
        }
        View motionLab = view.findViewById(R.id.row_motion_lab);
        if (motionLab != null) {
            if (com.fadcam.BuildConfig.LITE_EDITION) {
                // Motion Lab and Digital Forensics are Full-only. The main Settings
                // screen already hides them; this screen is a second entrance and was
                // left open, so Lite could reach Motion Lab from Advanced.
                motionLab.setVisibility(android.view.View.GONE);
                    // The divider belongs to this row; hide it too so Lite cannot show
                    // an orphan separator.
                    View motionDivider = view.findViewById(R.id.divider_motion_lab);
                    if (motionDivider != null) {
                        motionDivider.setVisibility(android.view.View.GONE);
                    }
            } else {
                motionLab.setOnClickListener(v -> {
                    // Resolved through the feature registry so Lite never references the
                    // Full-only fragment class.
                    androidx.fragment.app.Fragment f = com.fadcam.FeatureRegistry.features()
                            .createMotionLabFragment();
                    if (f != null) {
                        OverlayNavUtil.show(requireActivity(), f, "MotionLabSettingsFragment");
                    }
                });
            }
        }
        View digitalForensics = view.findViewById(R.id.row_digital_forensics);
        if (digitalForensics != null) {
            if (com.fadcam.BuildConfig.LITE_EDITION) {
                digitalForensics.setVisibility(android.view.View.GONE);
            } else {
                digitalForensics.setOnClickListener(v -> {
                    androidx.fragment.app.Fragment f = com.fadcam.FeatureRegistry.features()
                            .createForensicsSettingsFragment();
                    if (f != null) {
                        OverlayNavUtil.show(requireActivity(), f, "DigitalForensicsSettingsFragment");
                    }
                });
            }
        }
        View thermalGuardian = view.findViewById(R.id.row_thermal_guardian);
        if (thermalGuardian != null) {
            thermalGuardian.setOnClickListener(v ->
                android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show()
            );
        }
        View audioVision = view.findViewById(R.id.row_audio_vision);
        if (audioVision != null) {
            audioVision.setOnClickListener(v ->
                android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show()
            );
        }
        View scheduledRecording = view.findViewById(R.id.row_scheduled_recording);
        if (scheduledRecording != null) {
            scheduledRecording.setOnClickListener(v ->
                android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show()
            );
        }
        View profiles = view.findViewById(R.id.row_profiles);
        if (profiles != null) {
            profiles.setOnClickListener(v ->
                android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show()
            );
        }
        View fadcrypt = view.findViewById(R.id.row_fadcrypt);
        if (fadcrypt != null) {
            fadcrypt.setOnClickListener(v ->
                android.widget.Toast.makeText(requireContext(), R.string.mini_app_coming_soon_desc, android.widget.Toast.LENGTH_SHORT).show()
            );
        }
    }

    private void handleBack() {
        if (getActivity() != null) {
            OverlayNavUtil.dismiss(requireActivity());
        }
    }
}
