package com.fadcam.ui;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.MainActivity;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

/**
 * LocationPrivacySettingsFragment
 * Extracted from legacy SettingsFragment: now ONLY location embed toggle (watermark moved to WatermarkSettingsFragment)
 * EXACT preference keys & permission flow preserved.
 */
public class LocationPrivacySettingsFragment extends Fragment {

    private SharedPreferencesManager prefs;
    private TextView valueEmbed;
    private LocationHelper locationHelper; // start/stop as in legacy

    private ActivityResultLauncher<String[]> permissionLauncher;
    private Runnable pendingGrantAction;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_location_privacy, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        prefs = SharedPreferencesManager.getInstance(requireContext());
        valueEmbed = view.findViewById(R.id.value_location_embed);
        view.findViewById(R.id.row_location_embed).setOnClickListener(v -> toggleLocationEmbed());
    View back = view.findViewById(R.id.back_button);
    if(back!=null){ back.setOnClickListener(v -> OverlayNavUtil.dismissWithBackFeedback(requireActivity(), v)); }
        permissionLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
            boolean fine = Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_FINE_LOCATION));
            boolean coarse = Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_COARSE_LOCATION));
            if(fine || coarse){ onPermissionGrantedPostRequest(); } else { onPermissionDeniedPostRequest(); }
        });
        refreshValues();
    }

    // Removed duplicate manual back handling; centralized via OverlayNavUtil

    private void refreshValues(){
        valueEmbed.setText(prefs.isLocationEmbeddingEnabled() ? getString(R.string.setting_enabled) : getString(R.string.setting_disabled));
    }

    private void toggleLocationEmbed(){
        boolean currently = prefs.isLocationEmbeddingEnabled();
        if(!currently){
            ensurePermissionThen(() -> {
                prefs.setLocationEmbeddingEnabled(true);
                startLocationHelperIfNeeded();
                refreshValues();
            }, true);
        } else {
            prefs.setLocationEmbeddingEnabled(false);
            stopLocationIfAllDisabled();
            refreshValues();
        }
    }

    private void startLocationHelperIfNeeded(){
        if(locationHelper==null){ locationHelper = new LocationHelper(requireContext()); }
    }

    private void stopLocationIfAllDisabled(){
        if(!prefs.isLocalisationEnabled() && !prefs.isLocationEmbeddingEnabled()){
            if(locationHelper!=null){ locationHelper.stopLocationUpdates(); locationHelper=null; }
        }
    }

    private void ensurePermissionThen(Runnable onGranted, boolean forEmbedding){
        Context ctx = getContext(); if(ctx==null) return;
        if(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION)== PackageManager.PERMISSION_GRANTED){
            onGranted.run();
        } else {
            showPermissionDialog(forEmbedding, onGranted);
        }
    }

    private void showPermissionDialog(boolean embedding, Runnable proceed){
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.location_permission_title)
                .setMessage(R.string.location_permission_description)
                .setPositiveButton("Grant", (d,w)->{
                    pendingGrantAction = proceed;
                    permissionLauncher.launch(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION});
                })
                .setNegativeButton(R.string.universal_cancel, (d,w)->{})
                .show();
    }

    private void onPermissionGrantedPostRequest(){
        if(pendingGrantAction!=null){ pendingGrantAction.run(); pendingGrantAction=null; }
        Toast.makeText(requireContext(), R.string.location_permission_title, Toast.LENGTH_SHORT).show();
    }
    private void onPermissionDeniedPostRequest(){
        pendingGrantAction=null;
        Toast.makeText(requireContext(), R.string.location_permission_denied, Toast.LENGTH_SHORT).show();
    }
}
