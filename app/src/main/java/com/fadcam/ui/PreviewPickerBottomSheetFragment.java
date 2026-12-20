package com.fadcam.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.theme.FadCamTheme;
import com.fadcam.ui.widgets.SplashPreviewView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.ArrayList;
import java.util.List;

/**
 * Visual preview picker used by Appearance → Theme / Splash Screen / Header Logo.
 *
 * <p>Options are shown as horizontally scrollable cards with a real preview inside a
 * portrait media frame, the option name and a clear selected indicator (accent border,
 * check badge and selected pill). Theme cards use bundled Home screenshots; Splash
 * Screen cards replay the real avatar/flag animations; Header Logo cards show the
 * actual build-appropriate wordmark or avatar artwork on black.</p>
 *
 * <p>Selecting a card returns the option's stored id through the standard
 * fragment-result contract ({@code selected_id}), keeping callers' persist/apply flow.</p>
 */
public class PreviewPickerBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String MODE_THEME = "theme";
    public static final String MODE_SPLASH = "splash";
    public static final String MODE_HEADER_LOGO = "header_logo";

    public static final String ARG_MODE = "mode";
    public static final String ARG_TITLE = "title";
    public static final String ARG_HELPER_TEXT = "helper_text";
    public static final String ARG_SELECTED_ID = "selected_id";
    public static final String ARG_RESULT_KEY = "result_key";
    public static final String BUNDLE_SELECTED_ID = "selected_id";

    private static final String DEFAULT_RESULT_KEY = "picker_result_theme";
    private static final long DISMISS_DELAY_MS = 160L;

    private enum PreviewKind {
        HOME_SCREENSHOT,
        SPLASH_AVATAR,
        SPLASH_FLAG,
        HEADER_LOGO
    }

    private static final class Choice {
        final String id;
        final String title;
        final int imageRes;
        final PreviewKind kind;

        Choice(String id, String title, int imageRes, PreviewKind kind) {
            this.id = id;
            this.title = title;
            this.imageRes = imageRes;
            this.kind = kind;
        }
    }

    private HorizontalScrollView scrollView;
    private LinearLayout cardsRow;
    private Choice selectedChoice;
    private View selectedCard;
    private String resultKey;
    private String mode;
    private boolean centeredShortRow;

    public static PreviewPickerBottomSheetFragment newInstance(
            String mode,
            String title,
            String selectedId,
            String resultKey,
            String helperText
    ) {
        PreviewPickerBottomSheetFragment sheet = new PreviewPickerBottomSheetFragment();
        Bundle args = new Bundle();
        args.putString(ARG_MODE, mode);
        args.putString(ARG_TITLE, title);
        args.putString(ARG_SELECTED_ID, selectedId);
        args.putString(ARG_RESULT_KEY, resultKey);
        args.putString(ARG_HELPER_TEXT, helperText);
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            if (dialog instanceof BottomSheetDialog) {
                View bottomSheet = ((BottomSheetDialog) dialog)
                        .findViewById(com.google.android.material.R.id.design_bottom_sheet);
                if (bottomSheet != null) {
                    bottomSheet.setBackgroundResource(
                            R.drawable.picker_bottom_sheet_gradient_bg_dynamic);
                }
            }
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.bottomsheet_preview_picker, container, false);
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState
    ) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        mode = args != null ? args.getString(ARG_MODE, MODE_THEME) : MODE_THEME;
        if (mode == null) mode = MODE_THEME;
        String selectedId = args != null ? args.getString(ARG_SELECTED_ID, null) : null;
        resultKey = args != null ? args.getString(ARG_RESULT_KEY, null) : null;
        if (resultKey == null || resultKey.isEmpty()) resultKey = DEFAULT_RESULT_KEY;

        TextView titleView = view.findViewById(R.id.preview_picker_title);
        if (titleView != null) {
            String title = args != null ? args.getString(ARG_TITLE, null) : null;
            titleView.setText(title != null && !title.isEmpty()
                    ? title
                    : getDefaultTitle());
        }

        TextView helperView = view.findViewById(R.id.preview_picker_helper);
        if (helperView != null) {
            String helper = args != null ? args.getString(ARG_HELPER_TEXT, null) : null;
            if (helper != null && !helper.isEmpty()) {
                helperView.setText(helper);
            } else {
                helperView.setVisibility(View.GONE);
            }
        }

        View closeBtn = view.findViewById(R.id.preview_picker_close_btn);
        if (closeBtn != null) {
            com.fadcam.Utils.attachPressScale(closeBtn, 1.15f);
            closeBtn.setOnClickListener(v -> dismiss());
        }

        scrollView = view.findViewById(R.id.preview_picker_scroll);
        cardsRow = view.findViewById(R.id.preview_picker_cards_row);
        List<Choice> choices = buildChoices();
        selectedChoice = resolveSelection(choices, selectedId);
        buildCards(choices);

        if (scrollView != null) {
            scrollView.getViewTreeObserver().addOnGlobalLayoutListener(
                    new ViewTreeObserver.OnGlobalLayoutListener() {
                        @Override
                        public void onGlobalLayout() {
                            if (cardsRow == null || scrollView == null
                                    || cardsRow.getWidth() == 0
                                    || scrollView.getWidth() == 0) {
                                return;
                            }
                            scrollView.getViewTreeObserver()
                                    .removeOnGlobalLayoutListener(this);
                            positionCards();
                        }
                    });
        }
    }

    private String getDefaultTitle() {
        if (MODE_SPLASH.equals(mode)) return getString(R.string.splash_screen_dialog_title);
        if (MODE_HEADER_LOGO.equals(mode)) return getString(R.string.setting_header_logo_title);
        return getString(R.string.settings_option_theme);
    }

    private List<Choice> buildChoices() {
        List<Choice> choices = new ArrayList<>();
        if (MODE_SPLASH.equals(mode)) {
            choices.add(new Choice(
                    Constants.SPLASH_STYLE_AVATAR,
                    getString(R.string.splash_style_avatar),
                    0,
                    PreviewKind.SPLASH_AVATAR));
            choices.add(new Choice(
                    Constants.SPLASH_STYLE_FLAG,
                    getString(R.string.splash_style_flag),
                    0,
                    PreviewKind.SPLASH_FLAG));
        } else if (MODE_HEADER_LOGO.equals(mode)) {
            choices.add(new Choice(
                    Constants.HEADER_LOGO_DEFAULT,
                    getString(R.string.header_logo_default),
                    R.drawable.header_preview_default,
                    PreviewKind.HEADER_LOGO));
            choices.add(new Choice(
                    Constants.HEADER_LOGO_AVATAR,
                    getString(R.string.splash_style_avatar),
                    R.drawable.header_preview_avatar,
                    PreviewKind.HEADER_LOGO));
        } else {
            for (FadCamTheme theme : FadCamTheme.values()) {
                choices.add(new Choice(
                        theme.displayName(),
                        theme.displayName(),
                        theme.previewRes(),
                        PreviewKind.HOME_SCREENSHOT));
            }
        }
        return choices;
    }

    private Choice resolveSelection(List<Choice> choices, @Nullable String selectedId) {
        if (selectedId != null) {
            for (Choice choice : choices) {
                if (choice.id.equals(selectedId)) return choice;
            }
        }
        return choices.isEmpty() ? null : choices.get(0);
    }

    private void buildCards(List<Choice> choices) {
        if (cardsRow == null) return;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        cardsRow.removeAllViews();
        selectedCard = null;
        for (Choice choice : choices) {
            View card = inflater.inflate(
                    R.layout.item_preview_choice_card, cardsRow, false);
            configurePreview(card, choice);
            TextView name = card.findViewById(R.id.preview_choice_name);
            if (name != null) name.setText(choice.title);
            boolean isSelected = choice == selectedChoice;
            bindCardState(card, choice, isSelected);
            card.setOnClickListener(v -> onChoiceClicked(choice));
            cardsRow.addView(card);
            if (isSelected) selectedCard = card;
        }
    }

    private void configurePreview(View card, Choice choice) {
        ImageView image = card.findViewById(R.id.preview_choice_image);
        FrameLayout content = card.findViewById(R.id.preview_choice_content);
        if (MODE_HEADER_LOGO.equals(mode)) {
            int cardWidth = Math.round(getResources().getDimension(
                    R.dimen.preview_picker_header_card_width));
            int previewHeight = Math.round(getResources().getDimension(
                    R.dimen.preview_picker_header_preview_height));
            ViewGroup.LayoutParams lp = card.getLayoutParams();
            lp.width = cardWidth;
            card.setLayoutParams(lp);
            View frame = card.findViewById(R.id.preview_choice_frame);
            if (frame != null) {
                ViewGroup.LayoutParams flp = frame.getLayoutParams();
                flp.height = previewHeight;
                frame.setLayoutParams(flp);
            }
        }
        switch (choice.kind) {
            case SPLASH_AVATAR:
            case SPLASH_FLAG:
                if (image != null) {
                    image.setImageDrawable(null);
                    image.setVisibility(View.GONE);
                }
                if (content != null) {
                    content.addView(new SplashPreviewView(requireContext(), choice.id),
                            new FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT));
                }
                break;
            case HEADER_LOGO:
            case HOME_SCREENSHOT:
            default:
                if (image != null) {
                    image.setVisibility(View.VISIBLE);
                    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    image.setPadding(0, 0, 0, 0);
                    image.setImageResource(choice.imageRes);
                }
                break;
        }
    }

    private void bindCardState(@NonNull View card, @NonNull Choice choice, boolean selected) {
        card.setSelected(selected);
        card.setBackgroundResource(selected
                ? R.drawable.preview_picker_card_selected_bg
                : R.drawable.preview_picker_card_bg);
        View badge = card.findViewById(R.id.preview_choice_check_badge);
        if (badge != null) badge.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        TextView pill = card.findViewById(R.id.preview_choice_selected);
        if (pill != null) pill.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        String description = selected
                ? choice.title + ", " + getString(R.string.option_selected)
                : choice.title;
        card.setContentDescription(description);
    }

    private void onChoiceClicked(@NonNull Choice choice) {
        if (selectedChoice != null && choice.id.equals(selectedChoice.id)) {
            dismiss();
            return;
        }
        selectedChoice = choice;
        View card = null;
        if (cardsRow != null) {
            for (int i = 0; i < cardsRow.getChildCount(); i++) {
                View child = cardsRow.getChildAt(i);
                Object tag = child.getTag();
                if (!(tag instanceof Choice)) continue;
                boolean isSelected = tag == choice;
                bindCardState(child, (Choice) tag, isSelected);
                if (isSelected) card = child;
            }
        }
        selectedCard = card;
        Bundle result = new Bundle();
        result.putString(BUNDLE_SELECTED_ID, choice.id);
        getParentFragmentManager().setFragmentResult(resultKey, result);
        if (card == null && cardsRow != null && cardsRow.getChildCount() > 0) {
            card = cardsRow.getChildAt(0);
        }
        Runnable dismissRunnable = () -> {
            if (isAdded()) dismissAllowingStateLoss();
        };
        if (card != null) {
            card.postDelayed(dismissRunnable, DISMISS_DELAY_MS);
        } else {
            dismissRunnable.run();
        }
    }

    private void positionCards() {
        if (scrollView == null || cardsRow == null) return;
        int viewport = scrollView.getWidth();
        int content = cardsRow.getWidth();
        if (viewport <= 0) return;
        if (content <= viewport) {
            if (!centeredShortRow) {
                centeredShortRow = true;
                int trailingMargin = 0;
                if (cardsRow.getChildCount() > 0) {
                    ViewGroup.LayoutParams lp = cardsRow.getChildAt(
                            cardsRow.getChildCount() - 1).getLayoutParams();
                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                        trailingMargin = ((ViewGroup.MarginLayoutParams) lp).getMarginEnd();
                    }
                }
                int extra = viewport - content + trailingMargin;
                cardsRow.setPadding(
                        cardsRow.getPaddingLeft() + extra / 2,
                        cardsRow.getPaddingTop(),
                        cardsRow.getPaddingRight() + (extra - extra / 2),
                        cardsRow.getPaddingBottom());
                cardsRow.requestLayout();
            }
            return;
        }
        scrollToSelectedCard(viewport, content);
    }

    private void scrollToSelectedCard(int viewport, int content) {
        if (selectedCard == null) return;
        int target = selectedCard.getLeft()
                - (viewport - selectedCard.getWidth()) / 2;
        int maxScroll = content - viewport;
        target = Math.max(0, Math.min(target, maxScroll));
        scrollView.scrollTo(target, 0);
    }
}
