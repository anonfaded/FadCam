package com.fadcam.ui;

import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.google.android.material.button.MaterialButton; // legacy import (no buttons now)
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * AppearanceSettingsFragment
 * Extracted subset from monolithic SettingsFragment for theme/icon/language.
 * Logic will be migrated incrementally; placeholder layout now.
 */
public class AppearanceSettingsFragment extends Fragment {

    private SharedPreferencesManager sharedPreferencesManager;

    @Nullable
    @Override
    public View onCreateView(
        @NonNull LayoutInflater inflater,
        @Nullable ViewGroup container,
        @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(
            R.layout.fragment_settings_appearance,
            container,
            false
        );
    }

    @Override
    public void onViewCreated(
        @NonNull View view,
        @Nullable Bundle savedInstanceState
    ) {
        com.fadcam.Utils.attachPressScaleToClickableRows(view);
        super.onViewCreated(view, savedInstanceState);
        // -------------- Update Start for this method(onViewCreated)-----------
        sharedPreferencesManager = SharedPreferencesManager.getInstance(
            requireContext()
        );
        setupThemeRow(view);
        setupLanguageRow(view);
        setupAppIconRow(view);
        setupSplashScreenRow(view);
        setupTabTransitionRow(view);
        setupEyeColorRow(view);
        setupLogoRow(view);
        View backBtn = view.findViewById(R.id.back_button);
        if (backBtn != null) {
            backBtn.setOnClickListener(v ->
                OverlayNavUtil.dismiss(getActivity())
            );
        }
        // -------------- Update End for this method(onViewCreated)-----------
    }

    // -------------- Refactor Start: theme row -----------
    private void setupThemeRow(View view) {
        View row = view.findViewById(R.id.row_theme);
        TextView value = view.findViewById(R.id.value_theme);
        if (row == null || value == null) return;
        String currentTheme =
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME
            );
        value.setText(currentTheme);
        row.setOnClickListener(v -> showThemePicker(value));
    }

    private void showThemePicker(TextView value) {
        final String resultKey = "picker_result_theme";
        getParentFragmentManager().setFragmentResultListener(
                resultKey,
                this,
                (k, b) -> {
                    if (
                        b.containsKey(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                        )
                    ) {
                        String id = b.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                        );
                        if (id != null) {
                            // Persist immediately
                            sharedPreferencesManager.sharedPreferences
                                .edit()
                                .putString(Constants.PREF_APP_THEME, id)
                                .putBoolean(
                                    "reopen_appearance_after_theme",
                                    true
                                )
                                .putBoolean(
                                    "reopen_theme_sheet_after_theme",
                                    true
                                )
                                .apply();
                            // Update visible value text now
                            value.setText(id);
                            // Defer activity recreate until after sheet dismissal animation finishes to preserve
                            // correct checkmark animation & keep user on Appearance screen.
                            View root = getView();
                            if (root != null) {
                                root.postDelayed(
                                    () -> {
                                        if (!isAdded()) return; // fragment no longer attached
                                        if (
                                            getActivity() instanceof
                                            MainActivity
                                        ) {
                                            ((MainActivity) requireActivity()).applyThemeFromSettings(
                                                id
                                            );
                                        }
                                    },
                                    260
                                ); // picker uses 160ms dismiss delay; add buffer
                            }
                        }
                    }
                }
            );
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items =
            new java.util.ArrayList<>();
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Crimson Bloom",
                getString(R.string.theme_red),
                null,
                ContextCompat.getColor(
                    requireContext(),
                    R.color.red_theme_primary
                )
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Midnight Dusk",
                "Midnight Dusk",
                null,
                ContextCompat.getColor(requireContext(), R.color.gray)
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Faded Night",
                "Faded Night",
                null,
                ContextCompat.getColor(requireContext(), R.color.amoled_surface)
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Premium Gold",
                getString(R.string.theme_gold),
                null,
                ContextCompat.getColor(
                    requireContext(),
                    R.color.gold_theme_primary
                )
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Silent Forest",
                getString(R.string.theme_silentforest),
                null,
                ContextCompat.getColor(
                    requireContext(),
                    R.color.silentforest_theme_primary
                )
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Shadow Alloy",
                getString(R.string.theme_shadowalloy),
                null,
                ContextCompat.getColor(
                    requireContext(),
                    R.color.shadowalloy_theme_primary
                )
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Pookie Pink",
                getString(R.string.theme_pookiepink),
                null,
                ContextCompat.getColor(
                    requireContext(),
                    R.color.pookiepink_theme_primary
                )
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                "Snow Veil",
                getString(R.string.theme_snowveil),
                null,
                Color.WHITE
            )
        );
        String currentTheme =
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME
            );
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
            com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.settings_option_theme),
                items,
                currentTheme,
                resultKey,
                getString(R.string.helper_theme_option),
                true
            );
        sheet.show(getParentFragmentManager(), "theme_picker_sheet");
    }

    // -------------- Refactor End: theme row -----------

    // -------------- Refactor Start: language row wrapper -----------
    private void setupLanguageRow(View view) {
        TextView value = view.findViewById(R.id.value_language);
        if (value == null) return;
        setupSettingsLanguageDialog(value);
    }

    // -------------- Refactor End: language row wrapper -----------

    private void saveLanguagePreference(String languageCode) {
        SharedPreferences.Editor editor =
            sharedPreferencesManager.sharedPreferences.edit();
        editor.putString(Constants.LANGUAGE_KEY, languageCode);
        editor.apply();
    }

    private void setupSettingsLanguageDialog(TextView valueView) {
        String[] languages = getResources().getStringArray(
            R.array.languages_array
        );
        String currentLanguageCode = getEffectiveLanguageCode();
        int selectedIndex = getLanguageIndex(currentLanguageCode);
        if (selectedIndex < 0 || selectedIndex >= languages.length) selectedIndex = 0;
        valueView.setText(languages[selectedIndex]);
        View row = requireView().findViewById(R.id.row_language);
        if (row == null) return;
        row.setOnClickListener(v -> showLanguagePicker(valueView));
    }

    private void showLanguagePicker(TextView valueView) {
        final String resultKey = "picker_result_language";
        getParentFragmentManager().setFragmentResultListener(
                resultKey,
                this,
                (k, b) -> {
                    if (
                        b.containsKey(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                        )
                    ) {
                        String code = b.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                        );
                        if (code != null) {
                            String normalizedCode = normalizeLanguageCode(code);
                            String currentCode = getEffectiveLanguageCode();
                            if (
                                normalizedCode != null &&
                                !normalizedCode.equals(currentCode)
                            ) {
                                saveLanguagePreference(normalizedCode);
                                if (getActivity() instanceof MainActivity) {
                                    ((MainActivity) requireActivity()).applyLanguage(
                                        normalizedCode
                                    );
                                    // applyLanguage recreates the activity, so this row's
                                    // view and resources are about to be replaced. Writing
                                    // the label here would use the outgoing locale's strings.
                                    return;
                                }
                            }
                            String[] langs = getResources().getStringArray(
                                R.array.languages_array
                            );
                            int idx = getLanguageIndex(
                                normalizedCode != null ? normalizedCode : currentCode
                            );
                            if (idx >= 0 && idx < langs.length) valueView.setText(langs[idx]);
                        }
                    }
                }
            );
        // map codes to display strings in same order as getLanguageIndex switch
        String[] langDisplay = getResources().getStringArray(
            R.array.languages_array
        );
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items =
            new java.util.ArrayList<>();
        String[] codes = {
            "en",
            "zh",
            "zh-TW",
            "ar",
            "fr",
            "tr",
            "ps",
            "in",
            "it",
            "el",
            "de",
            "es",
            "et",
            "ru",
        };
        for (int i = 0; i < codes.length; i++) {
            // Explicit (String) null to select string-based constructor (avoid ambiguity with iconResId)
            items.add(
                new com.fadcam.ui.picker.OptionItem(
                    codes[i],
                    langDisplay[i],
                    (String) null
                )
            );
        }
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
            com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.setting_language_title),
                items,
                getEffectiveLanguageCode(),
                resultKey,
                getString(R.string.helper_language_option),
                true
            );
        sheet.show(getParentFragmentManager(), "language_picker_sheet");
    }

    /**
     * Normalizes stored/device language codes to the picker's canonical codes. Kept
     * compatible with older saved values (zh aliases, legacy Indonesian "in"/"id").
     */
    @Nullable
    private String normalizeLanguageCode(@Nullable String languageCode) {
        if (languageCode == null || languageCode.trim().isEmpty()) return null;
        String lower = languageCode.trim().replace('_', '-')
                .toLowerCase(java.util.Locale.ROOT);
        if ("zh".equals(lower) || "zh-cn".equals(lower) || "zh-sg".equals(lower)
                || "zh-hans".equals(lower) || lower.startsWith("zh-hans-")) {
            return "zh";
        }
        if ("zh-tw".equals(lower) || "zh-hk".equals(lower) || "zh-mo".equals(lower)
                || "zh-hant".equals(lower) || lower.startsWith("zh-hant-")
                || "zh-rtw".equals(lower)) {
            return "zh-TW";
        }
        if ("id".equals(lower) || "in".equals(lower)) return "in";
        return lower;
    }

    /**
     * Language shown as selected in the picker: the user's saved choice when present,
     * otherwise the current device/resource locale (so a Taiwanese device selects
     * Traditional Chinese instead of plain "zh" / Simplified Chinese).
     */
    @NonNull
    private String getEffectiveLanguageCode() {
        String saved = sharedPreferencesManager.sharedPreferences.getString(
                Constants.LANGUAGE_KEY, null);
        if (saved != null && !saved.trim().isEmpty()) {
            String normalized = normalizeLanguageCode(saved);
            if (normalized != null) return normalized;
        }
        android.os.LocaleList locales = getResources().getConfiguration().getLocales();
        java.util.Locale locale = !locales.isEmpty()
                ? locales.get(0) : java.util.Locale.getDefault();
        String lang = locale.getLanguage();
        if ("zh".equalsIgnoreCase(lang)) {
            String country = locale.getCountry();
            String script = locale.getScript();
            if ("TW".equalsIgnoreCase(country) || "HK".equalsIgnoreCase(country)
                    || "MO".equalsIgnoreCase(country)
                    || "Hant".equalsIgnoreCase(script)) {
                return "zh-TW";
            }
            return "zh";
        }
        String normalized = normalizeLanguageCode(lang);
        return normalized != null ? normalized : "en";
    }

    private int getLanguageIndex(String languageCode) {
        String normalized = normalizeLanguageCode(languageCode);
        if (normalized == null) return 0;
        switch (normalized) {
            case "en":
                return 0;
            case "zh":
                return 1;
            case "zh-TW":
                return 2;
            case "ar":
                return 3;
            case "fr":
                return 4;
            case "tr":
                return 5;
            case "ps":
                return 6;
            case "in":
                return 7;
            case "it":
                return 8;
            case "el":
                return 9;
            case "de":
                return 10;
            case "es":
                return 11;
            case "et":
                return 12;
            case "ru":
                return 13;
            default:
                return 0;
        }
    }

    private String getLanguageCode(int position) {
        switch (position) {
            case 0:
                return "en";
            case 1:
                return "zh";
            case 2:
                return "zh-TW";
            case 3:
                return "ar";
            case 4:
                return "fr";
            case 5:
                return "tr";
            case 6:
                return "ps";
            case 7:
                return "in";
            case 8:
                return "it";
            case 9:
                return "el";
            case 10:
                return "de";
            case 11:
                return "es";
            case 12:
                return "et";
            case 13:
                return "ru";
            default:
                return "en";
        }
    }


    private void setupAppIconRow(View root) {
        View row = root.findViewById(R.id.row_app_icon);
        TextView value = root.findViewById(R.id.value_app_icon);
        if (row == null || value == null) return;
        String currentIcon =
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_APP_ICON,
                Constants.APP_ICON_DEFAULT
            );
        setAppIconButtonText(value, currentIcon);
        row.setOnClickListener(v -> showAppIconSelectionDialog(value));
    }

    private void setAppIconButtonText(TextView button, String key) {
        if (key.equals(Constants.APP_ICON_DEFAULT)) button.setText(
            getString(R.string.app_icon_default)
        );
        else if (key.equals(Constants.APP_ICON_MINIMAL)) button.setText(getString(R.string.app_icon_minimal));
        else if (key.equals(Constants.APP_ICON_ALTERNATIVE)) button.setText(getString(R.string.app_icon_alternative));
        else if (key.equals(Constants.APP_ICON_FADED)) button.setText(getString(R.string.app_icon_faded));
        else if (key.equals(Constants.APP_ICON_PALESTINE)) button.setText(getString(R.string.app_icon_palestine));
        else if (key.equals(Constants.APP_ICON_PAKISTAN)) button.setText(getString(R.string.app_icon_pakistan));
        else if (key.equals(Constants.APP_ICON_FADSECLAB)) button.setText(getString(R.string.app_icon_fadseclab));
        else if (key.equals(Constants.APP_ICON_NOORISTIC)) button.setText(getString(R.string.app_icon_nooristic));
        else if (key.equals(Constants.APP_ICON_BAT)) button.setText(getString(R.string.app_icon_bat));
        else if (key.equals(Constants.APP_ICON_REDBINARY)) button.setText(getString(R.string.app_icon_redbinary));
        else if (key.equals(Constants.APP_ICON_NOTES)) button.setText(getString(R.string.app_icon_notes));
        else if (key.equals(Constants.APP_ICON_CALCULATOR)) button.setText(getString(R.string.app_icon_calculator));
        else if (key.equals(Constants.APP_ICON_CLOCK)) button.setText(getString(R.string.app_icon_clock));
        else if (key.equals(Constants.APP_ICON_WEATHER)) button.setText(getString(R.string.app_icon_weather));
        else if (key.equals(Constants.APP_ICON_FOOTBALL)) button.setText(getString(R.string.app_icon_football));
        else if (key.equals(Constants.APP_ICON_CAR)) button.setText(getString(R.string.app_icon_car));
        else if (key.equals(Constants.APP_ICON_JET)) button.setText(getString(R.string.app_icon_jet));
        else if (key.equals(Constants.APP_ICON_BLACK)) button.setText("");
    }

    /** Icon option: original label string + descriptive codename badge (like shortcuts). */
    private com.fadcam.ui.picker.OptionItem iconOption(String key, String label, String badge, int mipmap) {
        return new com.fadcam.ui.picker.OptionItem(
            key, label, null, null, mipmap, null, null, null, null,
            badge, R.drawable.badge_icon_codename, null);
    }

    private void showAppIconSelectionDialog(TextView valueView) {
        final String resultKey = "picker_result_app_icon";
        getParentFragmentManager().setFragmentResultListener(
                resultKey,
                this,
                (k, b) -> {
                    if (
                        b.containsKey(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                        )
                    ) {
                        String id = b.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                        );
                        if (id != null) {
                            updateAppIcon(id);
                            setAppIconButtonText(valueView, id);
                        }
                    }
                }
            );
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items =
            new java.util.ArrayList<>();
        // Provide iconResId mapping to mipmap resources (assumes names exist)
        items.add(
            iconOption(Constants.APP_ICON_DEFAULT, getString(R.string.app_icon_default), "Original", R.mipmap.ic_launcher)
        );
        items.add(
            iconOption(Constants.APP_ICON_MINIMAL, getString(R.string.app_icon_minimal), "Minimal", R.mipmap.ic_launcher_minimal)
        );
        items.add(
            iconOption(Constants.APP_ICON_ALTERNATIVE, getString(R.string.app_icon_alternative), "Detective", R.mipmap.ic_launcher_2)
        );
        items.add(
            iconOption(Constants.APP_ICON_FADED, getString(R.string.app_icon_faded), "Faded", R.mipmap.ic_launcher_faded)
        );
        items.add(
            iconOption(Constants.APP_ICON_PALESTINE, getString(R.string.app_icon_palestine), "Sumud صمود", R.mipmap.ic_launcher_palestine)
        );
        items.add(
            iconOption(Constants.APP_ICON_PAKISTAN, getString(R.string.app_icon_pakistan), "MadeInPK", R.mipmap.ic_launcher_pakistan)
        );
        items.add(
            iconOption(Constants.APP_ICON_FADSECLAB, getString(R.string.app_icon_fadseclab), "r00t", R.mipmap.ic_launcher_fadseclab)
        );
        items.add(
            iconOption(Constants.APP_ICON_NOORISTIC, getString(R.string.app_icon_nooristic), "Nooristic", R.mipmap.ic_launcher_nooristic)
        );
        items.add(
            iconOption(Constants.APP_ICON_BAT, getString(R.string.app_icon_bat), "FadBat", R.mipmap.ic_launcher_bat)
        );
        items.add(
            iconOption(Constants.APP_ICON_REDBINARY, getString(R.string.app_icon_redbinary), "RedBinary", R.mipmap.ic_launcher_redbinary)
        );
        items.add(
            iconOption(Constants.APP_ICON_NOTES, getString(R.string.app_icon_notes), "Notes", R.mipmap.ic_launcher_notes)
        );
        items.add(
            iconOption(Constants.APP_ICON_CALCULATOR, getString(R.string.app_icon_calculator), "Calculator", R.mipmap.ic_launcher_calculator)
        );
        items.add(
            iconOption(Constants.APP_ICON_CLOCK, getString(R.string.app_icon_clock), "Clock", R.mipmap.ic_launcher_clock)
        );
        items.add(
            iconOption(Constants.APP_ICON_WEATHER, getString(R.string.app_icon_weather), "Weather", R.mipmap.ic_launcher_weather)
        );
        items.add(
            iconOption(Constants.APP_ICON_FOOTBALL, getString(R.string.app_icon_football), "Football", R.mipmap.ic_launcher_football)
        );
        items.add(
            iconOption(Constants.APP_ICON_CAR, getString(R.string.app_icon_car), "Car", R.mipmap.ic_launcher_car)
        );
        items.add(
            iconOption(Constants.APP_ICON_JET, getString(R.string.app_icon_jet), "Jet", R.mipmap.ic_launcher_jet)
        );
        items.add(
            iconOption(Constants.APP_ICON_BLACK, "", "Black", R.mipmap.ic_launcher_black)
        );
        String current = sharedPreferencesManager.sharedPreferences.getString(
            Constants.PREF_APP_ICON,
            Constants.APP_ICON_DEFAULT
        );
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
            com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGrid(
                getString(R.string.setting_app_icon_title),
                items,
                current,
                resultKey,
                getString(R.string.helper_app_icon_option)
            );
        sheet.show(getParentFragmentManager(), "app_icon_picker_sheet");
    }

    // -------------- Splash Screen picker -----------
    private void setupSplashScreenRow(View root) {
        View row = root.findViewById(R.id.row_splash_screen);
        TextView value = root.findViewById(R.id.value_splash_screen);
        if (row == null || value == null) return;
        String current =
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_SPLASH_STYLE,
                Constants.SPLASH_STYLE_DEFAULT
            );
        setSplashStyleText(value, current);
        row.setOnClickListener(v -> showSplashStylePicker(value));
    }

    private void setSplashStyleText(TextView value, String key) {
        value.setText(
            Constants.SPLASH_STYLE_FLAG.equals(key)
                ? getString(R.string.splash_style_flag)
                : getString(R.string.splash_style_avatar)
        );
    }

    private void showSplashStylePicker(TextView valueView) {
        final String resultKey = "picker_result_splash_style";
        getParentFragmentManager().setFragmentResultListener(
                resultKey,
                this,
                (k, b) -> {
                    String id = b.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                    );
                    if (id != null) {
                        sharedPreferencesManager.sharedPreferences
                            .edit()
                            .putString(Constants.PREF_SPLASH_STYLE, id)
                            .apply();
                        setSplashStyleText(valueView, id);
                    }
                }
            );
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items =
            new java.util.ArrayList<>();
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                Constants.SPLASH_STYLE_AVATAR,
                getString(R.string.splash_style_avatar),
                getString(R.string.splash_style_avatar_desc)
            )
        );
        items.add(
            new com.fadcam.ui.picker.OptionItem(
                Constants.SPLASH_STYLE_FLAG,
                getString(R.string.splash_style_flag),
                getString(R.string.splash_style_flag_desc)
            )
        );
        String current =
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_SPLASH_STYLE,
                Constants.SPLASH_STYLE_DEFAULT
            );
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
            com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                getString(R.string.splash_screen_dialog_title),
                items,
                current,
                resultKey,
                getString(R.string.splash_screen_helper)
            );
        sheet.show(
            getParentFragmentManager(),
            "splash_style_picker_sheet"
        );
    }

    // ── Tab transition speed ─────────────────────────────────────────
    // Offered as named presets rather than a raw millisecond value: the presets map onto
    // durations that feel distinct, and they translate cleanly.

    private static final long[] TAB_TRANSITION_VALUES_MS = { 0L, 90L, 150L, 300L, 600L };

    private void setupTabTransitionRow(View root) {
        View row = root.findViewById(R.id.row_tab_transition);
        TextView value = root.findViewById(R.id.value_tab_transition);
        if (row == null || value == null) return;
        setTabTransitionText(value, sharedPreferencesManager.getTabTransitionDurationMs());
        row.setOnClickListener(v -> showTabTransitionPicker(value));
    }

    private void setTabTransitionText(TextView value, long durationMs) {
        value.setText(getString(
            durationMs <= 0L ? R.string.tab_transition_off
            : durationMs <= 90L ? R.string.tab_transition_fast
            : durationMs <= 150L ? R.string.tab_transition_normal
            : durationMs <= 300L ? R.string.tab_transition_slow
            : R.string.tab_transition_very_slow));
    }

    private void showTabTransitionPicker(TextView valueView) {
        final String resultKey = "picker_result_tab_transition";
        getParentFragmentManager().setFragmentResultListener(
                resultKey,
                this,
                (k, b) -> {
                    String id = b.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID
                    );
                    if (id != null) {
                        long ms;
                        try {
                            ms = Long.parseLong(id);
                        } catch (NumberFormatException e) {
                            return;
                        }
                        sharedPreferencesManager.setTabTransitionDurationMs(ms);
                        setTabTransitionText(valueView, ms);
                    }
                }
            );
        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items =
            new java.util.ArrayList<>();
        int[] labels = {
            R.string.tab_transition_off,
            R.string.tab_transition_fast,
            R.string.tab_transition_normal,
            R.string.tab_transition_slow,
            R.string.tab_transition_very_slow
        };
        for (int i = 0; i < TAB_TRANSITION_VALUES_MS.length; i++) {
            items.add(new com.fadcam.ui.picker.OptionItem(
                String.valueOf(TAB_TRANSITION_VALUES_MS[i]),
                getString(labels[i]),
                (String) null
            ));
        }
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
            com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                getString(R.string.setting_tab_transition_speed),
                items,
                String.valueOf(sharedPreferencesManager.getTabTransitionDurationMs()),
                resultKey,
                getString(R.string.helper_tab_transition_speed)
            );
        sheet.show(getParentFragmentManager(), "tab_transition_picker_sheet");
    }

    private void updateAppIcon(String iconKey) {        PackageManager pm = requireContext().getPackageManager();
        ComponentName defaultIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.DefaultIcon"
        );
        ComponentName alternativeIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.AlternativeIcon"
        );
        ComponentName fadedIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.FadedIcon"
        );
        ComponentName palestineIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.PalestineIcon"
        );
        ComponentName pakistanIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.PakistanIcon"
        );
        ComponentName fadseclabIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.FadSecLabIcon"
        );
        ComponentName nooristicIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.NooristicIcon"
        );
        ComponentName batIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.BatIcon"
        );
        ComponentName redbinaryIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.RedBinaryIcon"
        );
        ComponentName notesIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.NotesIcon"
        );
        ComponentName calculatorIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.CalculatorIcon"
        );
        ComponentName clockIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.ClockIcon"
        );
        ComponentName weatherIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.WeatherIcon"
        );
        ComponentName footballIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.FootballIcon"
        );
        ComponentName carIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.CarIcon"
        );
        ComponentName jetIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.JetIcon"
        );
        ComponentName minimalIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.MinimalIcon"
        );
        ComponentName blackIcon = new ComponentName(
            requireContext(),
            "com.fadcam.MainActivity.BlackIcon"
        );

        ComponentName[] all = {
            defaultIcon,
            alternativeIcon,
            fadedIcon,
            palestineIcon,
            pakistanIcon,
            fadseclabIcon,
            nooristicIcon,
            batIcon,
            redbinaryIcon,
            notesIcon,
            calculatorIcon,
            clockIcon,
            weatherIcon,
            footballIcon,
            carIcon,
            jetIcon,
            minimalIcon,
            blackIcon,
        };
        for (ComponentName cn : all) {
            pm.setComponentEnabledSetting(
                cn,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            );
        }

        ComponentName enable = defaultIcon;
        if (Constants.APP_ICON_DEFAULT.equals(iconKey)) enable = defaultIcon;
        else if (Constants.APP_ICON_ALTERNATIVE.equals(iconKey)) enable =
            alternativeIcon;
        else if (Constants.APP_ICON_FADED.equals(iconKey)) enable = fadedIcon;
        else if (Constants.APP_ICON_PALESTINE.equals(iconKey)) enable =
            palestineIcon;
        else if (Constants.APP_ICON_PAKISTAN.equals(iconKey)) enable =
            pakistanIcon;
        else if (Constants.APP_ICON_FADSECLAB.equals(iconKey)) enable =
            fadseclabIcon;
        else if (Constants.APP_ICON_NOORISTIC.equals(iconKey)) enable = nooristicIcon;
        else if (Constants.APP_ICON_BAT.equals(iconKey)) enable = batIcon;
        else if (Constants.APP_ICON_REDBINARY.equals(iconKey)) enable =
            redbinaryIcon;
        else if (Constants.APP_ICON_NOTES.equals(iconKey)) enable = notesIcon;
        else if (Constants.APP_ICON_CALCULATOR.equals(iconKey)) enable =
            calculatorIcon;
        else if (Constants.APP_ICON_CLOCK.equals(iconKey)) enable = clockIcon;
        else if (Constants.APP_ICON_WEATHER.equals(iconKey)) enable =
            weatherIcon;
        else if (Constants.APP_ICON_FOOTBALL.equals(iconKey)) enable =
            footballIcon;
        else if (Constants.APP_ICON_CAR.equals(iconKey)) enable = carIcon;
        else if (Constants.APP_ICON_JET.equals(iconKey)) enable = jetIcon;
        else if (Constants.APP_ICON_MINIMAL.equals(iconKey)) enable =
            minimalIcon;
        else if (Constants.APP_ICON_BLACK.equals(iconKey)) enable = blackIcon;

        pm.setComponentEnabledSetting(
            enable,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        );
        sharedPreferencesManager.sharedPreferences
            .edit()
            .putString(Constants.PREF_APP_ICON, iconKey)
            .apply();
        // Use existing translated string resource for icon change confirmation
        Toast.makeText(
            requireContext(),
            R.string.app_icon_changed,
            Toast.LENGTH_LONG
        ).show();
        // Refresh shortcuts so pinned/dynamic shortcuts update their icons/labels where supported.
        try {
            com.fadcam.shortcuts.ShortcutsManager sm =
                new com.fadcam.shortcuts.ShortcutsManager(requireContext());
            sm.refreshShortcuts();
        } catch (Exception ignored) {}
    }

    // -------------- Header Logo Style Picker -----------

    private void setupLogoRow(View root) {
        View row = root.findViewById(R.id.row_header_logo);
        TextView value = root.findViewById(R.id.value_header_logo);
        if (row == null || value == null) return;

        String current = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HEADER_LOGO_STYLE, Constants.HEADER_LOGO_DEFAULT);
        value.setText(current.equals(Constants.HEADER_LOGO_AVATAR)
                ? getString(R.string.header_logo_avatar)
                : getString(R.string.header_logo_default));

        row.setOnClickListener(v -> showLogoPicker(value));
    }

    private void showLogoPicker(TextView value) {
        final String resultKey = "picker_result_header_logo";
        getParentFragmentManager().setFragmentResultListener(
                resultKey, this, (k, b) -> {
                    if (b.containsKey(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                        String id = b.getString(
                                com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                        if (id != null) {
                            sharedPreferencesManager.sharedPreferences.edit()
                                    .putString(Constants.PREF_HEADER_LOGO_STYLE, id)
                                    .apply();
                            value.setText(id.equals(Constants.HEADER_LOGO_AVATAR)
                                    ? getString(R.string.header_logo_avatar)
                                    : getString(R.string.header_logo_default));
                        }
                    }
                });

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                Constants.HEADER_LOGO_DEFAULT,
                getString(R.string.header_logo_default),
                null,
                null,
                com.fadcam.utils.BrandAssets.logo()));
        items.add(new com.fadcam.ui.picker.OptionItem(
                Constants.HEADER_LOGO_AVATAR,
                getString(R.string.header_logo_avatar),
                null,
                null,
                R.drawable.toggle_on_idle));

        String currentId = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HEADER_LOGO_STYLE, Constants.HEADER_LOGO_DEFAULT);

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.setting_header_logo_title),
                        items,
                        currentId,
                        resultKey,
                        getString(R.string.setting_header_logo_desc),
                        true);
        // Enable avatar icon rendering; FadCam logo uses default static icon.
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_BROWSE_MODE, true);
        }
        sheet.show(getParentFragmentManager(), "header_logo_picker_sheet");
    }

    // -------------- Eye Color Picker -----------

    /** Map of eye-color ID → ARGB int.  0 = white / no tint. */
    private static final java.util.LinkedHashMap<String, Integer> EYE_COLORS = new java.util.LinkedHashMap<>();
    static {
        EYE_COLORS.put("white",    0);           // no tint (default)
        EYE_COLORS.put("ruby",     0xFFE60012);  // crimson
        EYE_COLORS.put("cyan",     0xFF00B8D4);  // Cyan A700
        EYE_COLORS.put("violet",   0xFFAA00FF);  // Purple A700
        EYE_COLORS.put("cobalt",   0xFF2962FF);  // Blue A700
        EYE_COLORS.put("amber",    0xFFFFAB00);  // Amber A700
        EYE_COLORS.put("lime",     0xFF00C853);  // Green A700
        EYE_COLORS.put("magenta",  0xFFC51162);  // Pink A700
    }

    private void setupEyeColorRow(View root) {
        View row = root.findViewById(R.id.row_eye_color);
        TextView value = root.findViewById(R.id.value_eye_color);
        View swatch = root.findViewById(R.id.eye_color_swatch);
        if (row == null || value == null) return;

        int current = sharedPreferencesManager.sharedPreferences.getInt(
                Constants.PREF_AVATAR_EYE_COLOR, Constants.DEFAULT_AVATAR_EYE_COLOR);
        updateEyeColorDisplay(value, swatch, current);
        row.setOnClickListener(v -> showEyeColorPicker(value, swatch));
    }

    private void updateEyeColorDisplay(TextView value, @Nullable View swatch, int colorInt) {
        // Find friendly name for color.
        String label = "White";
        for (java.util.Map.Entry<String, Integer> e : EYE_COLORS.entrySet()) {
            if (e.getValue() == colorInt) {
                label = capitalize(e.getKey());
                break;
            }
        }
        value.setText(label);
        if (swatch != null) {
            android.graphics.drawable.GradientDrawable bg =
                    (android.graphics.drawable.GradientDrawable) swatch.getBackground().mutate();
            bg.setColor(colorInt == 0 ? 0xFFFFFFFF : colorInt);
            swatch.setBackground(bg);
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void showEyeColorPicker(TextView valueView, @Nullable View swatch) {
        final String resultKey = "picker_result_eye_color";
        getParentFragmentManager().setFragmentResultListener(
                resultKey, this, (k, b) -> {
                    // Browse-mode preview: live-tint sidebar avatar without persisting.
                    if (b.containsKey(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_PREVIEW_ID)) {
                        String prevId = b.getString(
                                com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_PREVIEW_ID);
                        if (prevId != null && EYE_COLORS.containsKey(prevId)) {
                            int previewColor = EYE_COLORS.get(prevId);
                            applyEyeColorLivePreview(previewColor, valueView, swatch);
                        }
                        return; // don't persist yet
                    }
                    // Final selection (on dismiss).
                    if (b.containsKey(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                        String id = b.getString(
                                com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                        if (id != null && EYE_COLORS.containsKey(id)) {
                            int color = EYE_COLORS.get(id);
                            sharedPreferencesManager.sharedPreferences.edit()
                                    .putInt(Constants.PREF_AVATAR_EYE_COLOR, color)
                                    .apply();
                            updateEyeColorDisplay(valueView, swatch, color);
                        }
                    }
                });

        java.util.ArrayList<com.fadcam.ui.picker.OptionItem> items = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Integer> e : EYE_COLORS.entrySet()) {
            int c = e.getValue();
            items.add(new com.fadcam.ui.picker.OptionItem(
                    e.getKey(),
                    capitalize(e.getKey()),
                    null,
                    c == 0 ? 0xFFFFFFFF : c));
        }

        int current = sharedPreferencesManager.sharedPreferences.getInt(
                Constants.PREF_AVATAR_EYE_COLOR, Constants.DEFAULT_AVATAR_EYE_COLOR);
        String currentId = "white";
        for (java.util.Map.Entry<String, Integer> e : EYE_COLORS.entrySet()) {
            if (e.getValue() == current) { currentId = e.getKey(); break; }
        }

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.setting_eye_color_title),
                        items,
                        currentId,
                        resultKey,
                        getString(R.string.setting_eye_color_desc),
                        true);
        // Enable browse mode + avatar swatch rendering.
        if (sheet.getArguments() != null) {
            sheet.getArguments().putBoolean(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_BROWSE_MODE, true);
            sheet.getArguments().putBoolean(
                    com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_AVATAR_SWATCH, true);
        }
        sheet.show(getParentFragmentManager(), "eye_color_picker_sheet");
    }

    /**
     * Applies the given eye color during browse-mode preview. Updates the settings
     * row swatch so the user sees instant feedback while picking.
     */
    private void applyEyeColorLivePreview(int color, TextView valueView, @Nullable View swatch) {
        updateEyeColorDisplay(valueView, swatch, color);
    }

    private void vibrateTouch() {
        // no-op placeholder (original logic in SettingsFragment). Safe to omit for now.
    }
}
