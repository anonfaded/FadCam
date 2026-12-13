package com.fadcam.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Unified README sheet. The text and the three links live inside the same settings-style
 * group card so the sheet uses exactly the same surface, radius, row and divider language
 * as the Settings screens.
 */
public class ReadmeBottomSheetFragment extends BottomSheetDialogFragment {

    public static ReadmeBottomSheetFragment newInstance() {
        return new ReadmeBottomSheetFragment();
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

        TextView title = view.findViewById(R.id.picker_title);
        if (title != null) title.setText(R.string.note_from_developer_title);

        View root = view.findViewById(R.id.picker_root);
        if (root != null) root.setBackgroundColor(Color.TRANSPARENT);

        View helper = view.findViewById(R.id.picker_helper);
        if (helper != null) helper.setVisibility(View.GONE);

        ViewGroup listContainer = view.findViewById(R.id.picker_list_container);
        if (listContainer != null) {
            listContainer.removeAllViews();
            LayoutInflater.from(requireContext())
                    .inflate(R.layout.dialog_readme, listContainer, true);
        }

        LinearLayout card = view.findViewById(R.id.picker_card_container);
        if (card != null) {
            card.addView(makeDivider());
            addLinkRow(card, R.drawable.ic_website, getString(R.string.website_title),
                    getString(R.string.readme_website_subtitle),
                    "https://fadcam.faded.dev", true);
            card.addView(makeDivider());
            addLinkRow(card, R.drawable.ic_github, getString(R.string.button_readme_github),
                    getString(R.string.readme_github_subtitle),
                    com.fadcam.BuildConfig.LITE_EDITION
                            ? "https://github.com/anonfaded/FadCam-Lite"
                            : "https://github.com/anonfaded/FadCam", true);
            card.addView(makeDivider());
            addLinkRow(card, R.drawable.ic_discord, getString(R.string.discord_title),
                    getString(R.string.readme_discord_subtitle),
                    "https://discord.gg/kvAZvdkuuN", false);
        }

        ImageView closeButton = view.findViewById(R.id.picker_close_btn);
        if (closeButton != null) closeButton.setOnClickListener(v -> dismiss());
    }

    private void addLinkRow(
            @NonNull LinearLayout card,
            int iconRes,
            String label,
            String helper,
            String url,
            boolean tintIcon
    ) {
        LinearLayout row = buildActionRow(iconRes, label, helper, tintIcon);
        row.setOnClickListener(v -> openUrl(url));
        card.addView(row);
    }

    private View makeDivider() {
        View divider = new View(requireContext());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.setMargins(0, 0, 0, 0);
        divider.setLayoutParams(lp);
        divider.setBackgroundColor(resolveThemeColor(R.attr.fadDivider));
        return divider;
    }

    private LinearLayout buildActionRow(
            int iconRes,
            String label,
            String helper,
            boolean tintIcon
    ) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setMinimumHeight(dp(56));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.asset_action_row_bg);
        row.setPadding(dp(14), dp(6), dp(12), dp(6));

        ImageView icon = new ImageView(requireContext());
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        iconLp.setMarginEnd(dp(16));
        icon.setLayoutParams(iconLp);
        icon.setImageResource(iconRes);
        if (tintIcon) {
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    resolveThemeColor(R.attr.fadForegroundSecondary)));
        }
        row.addView(icon);

        LinearLayout textContainer = new LinearLayout(requireContext());
        textContainer.setOrientation(LinearLayout.VERTICAL);
        textContainer.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView primary = new TextView(requireContext());
        primary.setText(label);
        primary.setTextColor(resolveThemeColor(R.attr.fadForegroundPrimary));
        primary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        primary.setTypeface(primary.getTypeface(), android.graphics.Typeface.BOLD);
        textContainer.addView(primary);

        TextView secondary = new TextView(requireContext());
        secondary.setText(helper);
        secondary.setTextColor(resolveThemeColor(R.attr.fadForegroundSecondary));
        secondary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        textContainer.addView(secondary);
        row.addView(textContainer);

        ImageView arrow = new ImageView(requireContext());
        arrow.setLayoutParams(new LinearLayout.LayoutParams(dp(14), dp(14)));
        arrow.setImageResource(R.drawable.ic_arrow_right);
        arrow.setImageTintList(android.content.res.ColorStateList.valueOf(
                resolveThemeColor(R.attr.fadForegroundSecondary)));
        row.addView(arrow);
        return row;
    }

    private int resolveThemeColor(int attr) {
        TypedValue value = new TypedValue();
        if (requireContext().getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return ContextCompat.getColor(requireContext(), android.R.color.darker_gray);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openUrl(String url) {
        try {
            startActivity(new android.content.Intent(
                    android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Exception ignored) {
        }
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @Override
    public android.app.Dialog onCreateDialog(Bundle savedInstanceState) {
        android.app.Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            View bottomSheet = ((com.google.android.material.bottomsheet.BottomSheetDialog) dialog)
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundResource(
                        R.drawable.picker_bottom_sheet_gradient_bg_dynamic);
            }
        });
        return dialog;
    }
}
