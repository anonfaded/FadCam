package com.fadcam.ui;

import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;

/** Confirmation sheet built from the same picker component used by every other bottom sheet. */
public class ConfirmLinkBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_TITLE = "title";
    private static final String ARG_MESSAGE = "message";
    private static final String ARG_URL = "url";

    public static ConfirmLinkBottomSheet newInstance(String title, String message, String url) {
        ConfirmLinkBottomSheet sheet = new ConfirmLinkBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title);
        args.putString(ARG_MESSAGE, message);
        args.putString(ARG_URL, url);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.picker_bottom_sheet, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        String title = args != null ? args.getString(ARG_TITLE, "") : "";
        String message = args != null ? args.getString(ARG_MESSAGE, "") : "";
        String url = args != null ? args.getString(ARG_URL, "") : "";

        TextView titleView = view.findViewById(R.id.picker_title);
        if (titleView != null) titleView.setText(title);
        View helper = view.findViewById(R.id.picker_helper);
        if (helper != null) helper.setVisibility(View.GONE);

        ViewGroup list = view.findViewById(R.id.picker_list_container);
        if (list == null) return;
        list.removeAllViews();

        TextView body = new TextView(requireContext());
        body.setText(message);
        body.setTextSize(14f);
        body.setLineSpacing(0f, 1.2f);
        // Use the same tonal footer surface + adaptive footer ink as the shared footers,
        // with equal padding so the copy sits centred in its block.
        body.setBackgroundColor(FadCamThemeRegistry.bottomSheetFooterSurface(requireContext()));
        body.setTextColor(FadCamThemeRegistry.color(requireContext(), R.attr.fadFooterText));
        body.setPadding(dp(16), dp(16), dp(16), dp(16));
        list.addView(body);

        View divider = new View(requireContext());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dlp.setMargins(0, 0, 0, 0);
        divider.setLayoutParams(dlp);
        divider.setBackgroundColor(com.fadcam.ui.utils.ThemeDivider.color(requireContext()));
        list.addView(divider);

        LinearLayout actions = new LinearLayout(requireContext());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(16), dp(12), dp(16), dp(12));

        MaterialButton cancel = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        cancel.setText(R.string.universal_cancel);
        cancel.setAllCaps(false);
        cancel.setTextColor(FadCamThemeRegistry.color(
                requireContext(), R.attr.fadForegroundSecondary));
        cancel.setStrokeColor(ColorStateList.valueOf(FadCamThemeRegistry.color(
                requireContext(), R.attr.fadBorder)));
        cancel.setOnClickListener(v -> dismiss());
        actions.addView(cancel);

        // The filled action is the accent surface. Pick a foreground that actually
        // contrasts with it per theme: white on the red / dark-blue accents, the
        // theme's on-accent ink on pastel accents. This was black on red before
        // because the dialog theme's colorOnPrimary is the dark on-accent role.
        int accent = FadCamThemeRegistry.color(requireContext(), R.attr.fadAccent);
        int onAccent = ColorUtils.calculateLuminance(accent) < 0.45f
                ? Color.WHITE
                : FadCamThemeRegistry.color(requireContext(), R.attr.fadOnAccent);

        MaterialButton proceed = new MaterialButton(requireContext());
        proceed.setText(R.string.universal_continue);
        proceed.setAllCaps(false);
        proceed.setTextColor(onAccent);
        proceed.setBackgroundTintList(ColorStateList.valueOf(accent));
        LinearLayout.LayoutParams proceedLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        proceedLp.setMarginStart(dp(8));
        proceed.setLayoutParams(proceedLp);
        proceed.setOnClickListener(v -> {
            dismiss();
            Intent intent = new Intent(requireContext(), WebViewActivity.class);
            intent.putExtra(WebViewActivity.EXTRA_URL, url);
            intent.putExtra(WebViewActivity.EXTRA_TITLE, title);
            startActivity(intent);
        });
        actions.addView(proceed);
        list.addView(actions);

        View close = view.findViewById(R.id.picker_close_btn);
        if (close != null) close.setOnClickListener(v -> dismiss());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            View bottomSheet = ((BottomSheetDialog) dialog)
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundResource(R.drawable.picker_bottom_sheet_gradient_bg_dynamic);
            }
        });
        return dialog;
    }
}
