package com.fadcam.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;

/**
 * Shared informational footer used below settings cards and inside bottom sheets.
 *
 * <p>One component owns the whole footnote treatment so screens never restyle it by hand:
 * a full-width band, 16dp side gutters, 12dp top/bottom padding, 12sp secondary text and
 * 17-18sp line height. There is deliberately no icon column here — icons stay for
 * actionable help, warnings and critical notices.
 *
 * <p>Two contextual surfaces are available through {@code app:footerVariant}:
 * <ul>
 *   <li>{@code settingsCard} (default): the recessed card footer, visually separated from
 *   settings rows.</li>
 *   <li>{@code bottomSheet}: a 5% tonal overlay on the selection surface, so the footer is
 *   distinct from selectable rows without becoming a dark block inside a sheet.</li>
 * </ul>
 *
 * Layouts only supply width, text, margins, visibility and the variant.
 */
public class SettingsFooterView extends AppCompatTextView {

    public static final int VARIANT_SETTINGS_CARD = 0;
    public static final int VARIANT_BOTTOM_SHEET = 1;

    private int variant = VARIANT_SETTINGS_CARD;

    public SettingsFooterView(@NonNull Context context) {
        this(context, null);
    }

    public SettingsFooterView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SettingsFooterView(
            @NonNull Context context,
            @Nullable AttributeSet attrs,
            int defStyleAttr
    ) {
        super(context, attrs, defStyleAttr);
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(
                    attrs, R.styleable.SettingsFooterView, defStyleAttr, 0);
            variant = a.getInt(
                    R.styleable.SettingsFooterView_footerVariant,
                    VARIANT_SETTINGS_CARD);
            a.recycle();
        }
        applyFooterStyle();
    }

    private void applyFooterStyle() {
        int surface = variant == VARIANT_BOTTOM_SHEET
                ? FadCamThemeRegistry.bottomSheetFooterSurface(getContext())
                : FadCamThemeRegistry.settingsCardFooterSurface(getContext());
        // Draw the bottom rounding on the footer itself instead of relying only on the
        // parent card's clipToOutline: some OEM renderers (notably TECNO/Unisoc Android 11)
        // ignore outline clipping and otherwise leave this band as a square rectangle.
        float radius = getResources().getDimension(R.dimen.fad_corner_radius);
        android.graphics.drawable.GradientDrawable footerBg =
                new android.graphics.drawable.GradientDrawable();
        footerBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        footerBg.setColor(surface);
        footerBg.setCornerRadii(new float[] { 0f, 0f, 0f, 0f, radius, radius, radius, radius });
        setBackground(footerBg);
        setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        // 12sp text with 3dp of extra leading lands at roughly 17.5sp per line.
        setLineSpacing(dp(3), 1f);
        setTextColor(FadCamThemeRegistry.color(getContext(), R.attr.fadFooterText));
        setGravity(Gravity.START);
        setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        setIncludeFontPadding(false);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
