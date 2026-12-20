package com.fadcam.ui;

import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** Pro app update sheet: mirrors Beta Update Available's layout and theme roles. */
public class ProUpdateBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_VERSION = "version";
    private static final String ARG_URL = "url";
    private static final String ARG_CURRENT = "current";

    public static ProUpdateBottomSheet newInstance(String version, String url, String current) {
        ProUpdateBottomSheet sheet = new ProUpdateBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_VERSION, version);
        args.putString(ARG_URL, url);
        args.putString(ARG_CURRENT, current);
        sheet.setArguments(args);
        return sheet;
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
                bottomSheet.setBackgroundResource(R.drawable.update_sheet_transparent_gradient_bg);
            }
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.bottomsheet_pro_update, container, false);

        String ver = getArguments() != null ? getArguments().getString(ARG_VERSION, "") : "";
        String url = getArguments() != null ? getArguments().getString(ARG_URL, "") : "";
        String cur = getArguments() != null ? getArguments().getString(ARG_CURRENT, "") : "";

        TextView tvVer = v.findViewById(R.id.tv_pro_sheet_version);
        if (tvVer != null) {
            String text = "v" + cur + "  >>  " + "v" + ver;
            SpannableString sp = new SpannableString(text);
            int curEnd = ("v" + cur).length();
            sp.setSpan(new ForegroundColorSpan(FadCamThemeRegistry.color(
                    requireContext(), R.attr.fadOnMediaSecondary)), 0, curEnd, 0);
            sp.setSpan(new ForegroundColorSpan(FadCamThemeRegistry.color(
                    requireContext(), R.attr.fadOnMedia)), curEnd, text.length(), 0);
            tvVer.setText(sp);
        }

        View btnGet = v.findViewById(R.id.btn_pro_get);
        if (btnGet != null) {
            btnGet.setOnClickListener(view -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception ignored) {
                }
                dismiss();
            });
        }
        View btnDismiss = v.findViewById(R.id.btn_pro_dismiss);
        if (btnDismiss != null) {
            btnDismiss.setOnClickListener(view -> dismiss());
        }
        return v;
    }
}
