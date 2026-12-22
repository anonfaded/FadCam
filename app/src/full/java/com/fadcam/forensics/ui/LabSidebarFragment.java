package com.fadcam.forensics.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.fadcam.ui.AvatarToggleView;
import androidx.fragment.app.DialogFragment;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

public class LabSidebarFragment extends DialogFragment {

    private static final String ARG_RESULT_KEY = "result_key";
    private boolean sidebarOpenHapticSent;
    private boolean sidebarMotionStarted;

    public static LabSidebarFragment newInstance(String resultKey) {
        LabSidebarFragment fragment = new LabSidebarFragment();
        Bundle args = new Bundle();
        args.putString(ARG_RESULT_KEY, resultKey);
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        com.fadcam.ui.SideSheet.DrawerSideSheetDialog dialog =
                com.fadcam.ui.SideSheet.createDrawerDialog(requireContext(), false);
        dialog.setCloseRequest(this::dismiss);
        return dialog;
    }
    
    private void clearMaterialBackgrounds(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            // Skip the actual content (ScrollView with our gradient drawable)
            if (child.getId() != R.id.lab_sidebar_root_scroll) {
                child.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                if (child instanceof ViewGroup) {
                    clearMaterialBackgrounds((ViewGroup) child);
                }
            }
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_lab_sidebar, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        View sidebarScroll = view.findViewById(R.id.lab_sidebar_root_scroll);
        if (sidebarScroll != null) {
            com.fadcam.ui.SideSheet.configureSidebarContent(sidebarScroll);
        }
        String resultKey = getArguments() != null ? getArguments().getString(ARG_RESULT_KEY, "lab_sidebar_result") : "lab_sidebar_result";

        View close = view.findViewById(R.id.lab_sidebar_close_btn);
        if (close != null) {
            close.setOnClickListener(v -> dismiss());
        }

        bindAction(view, R.id.row_lab_export, resultKey, "open_export");
        bindAction(view, R.id.row_lab_info, resultKey, "open_info");
        bindAction(view, R.id.row_lab_insights, resultKey, "open_insights");
        bindAction(view, R.id.row_lab_clip_style, resultKey, "open_clip_style");
        bindAction(view, R.id.row_lab_tape_style, resultKey, "open_tape_style");

        // Hide Thumbnails toggle (Classified Mode)
        AvatarToggleView hideSwitch = view.findViewById(R.id.row_lab_hide_thumbnails_switch);
        TextView hideState = view.findViewById(R.id.row_lab_hide_thumbnails_state);
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(requireContext());
        boolean currentHide = prefs.isLabHideThumbnailsEnabled();
        View hideRow = view.findViewById(R.id.row_lab_hide_thumbnails);
        if (hideSwitch != null) {
            hideSwitch.setChecked(currentHide);
            if (hideState != null) {
                hideState.setText(currentHide ? getString(R.string.enabled) : getString(R.string.disabled));
            }
            hideSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                prefs.setLabHideThumbnailsEnabled(isChecked);
                if (hideState != null) {
                    hideState.setText(isChecked ? getString(R.string.enabled) : getString(R.string.disabled));
                }
                Bundle b = new Bundle();
                b.putString("action", "hide_thumbnails_toggled");
                b.putBoolean("hide_thumbnails", isChecked);
                getParentFragmentManager().setFragmentResult(resultKey, b);
            });
            if (hideRow != null) {
                hideRow.setOnClickListener(v -> hideSwitch.performClick());
            }
        }
    }

    private void bindAction(@NonNull View root, int rowId, @NonNull String resultKey, @NonNull String action) {
        View row = root.findViewById(rowId);
        if (row == null) {
            return;
        }
        row.setOnClickListener(v -> {
            Bundle out = new Bundle();
            out.putString("action", action);
            getParentFragmentManager().setFragmentResult(resultKey, out);
            dismiss();
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!sidebarOpenHapticSent) {
            sidebarOpenHapticSent = true;
            if (!com.fadcam.ui.SideSheet.isInteractiveOpenPending()) {
                com.fadcam.Utils.vibrateSidebarOpenClose(requireContext());
            }
        }
        if (!sidebarMotionStarted) {
            sidebarMotionStarted = true;
            com.fadcam.ui.SideSheet.openDrawer(getActivity(), getDialog());
        }
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        com.fadcam.ui.SideSheet.onDrawerDismissed(
                dialog instanceof android.app.Dialog ? (android.app.Dialog) dialog : getDialog());
        android.app.Dialog rawDialog = dialog instanceof android.app.Dialog
                ? (android.app.Dialog) dialog : getDialog();
        if (!com.fadcam.ui.SideSheet.consumeSuppressedCloseHaptic(rawDialog)) {
            try {
                com.fadcam.Utils.vibrateSidebarOpenClose(requireContext());
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void dismiss() {
        if (com.fadcam.ui.SideSheet.closeDrawerAnimated(getDialog(), this::finishDismiss)) return;
        super.dismiss();
    }

    @Override
    public void dismissAllowingStateLoss() {
        if (com.fadcam.ui.SideSheet.closeDrawerAnimated(
                getDialog(), this::finishDismissAllowingStateLoss)) return;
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
}
