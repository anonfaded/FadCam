package com.fadcam.ui;

import com.fadcam.Log;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.Html;
import android.text.Spanned;
import android.text.SpannableStringBuilder;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.cardview.widget.CardView;
import androidx.core.text.HtmlCompat;
import androidx.fragment.app.Fragment;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AboutFragment extends BaseFragment {

    private View view;
    private ExecutorService executorService;
    private AlertDialog loadingDialog;
    private MaterialAlertDialogBuilder alertDialogBuilder;


    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        view = inflater.inflate(R.layout.fragment_about, container, false);
        
        // Initialize with executor service
        executorService = Executors.newSingleThreadExecutor();
        
        // Initialize views and setup interactions
        initializeViews();
        
        return view;
    }

    private void initializeViews() {
        // Header back button handling (new)
        View back = view.findViewById(R.id.back_button);
        if (back != null) {
            back.setOnClickListener(v -> OverlayNavUtil.dismissWithBackFeedback(requireActivity(), v));
        }
        ImageView appIcon = view.findViewById(R.id.app_icon);
        TextView appName = view.findViewById(R.id.app_name);
        TextView appVersion = view.findViewById(R.id.app_version);
        TextView appDescription = view.findViewById(R.id.app_description);
        MaterialCardView fadSecInfoCard = view.findViewById(R.id.fadsec_info_card);
        MaterialButton sourceCodeButton = view.findViewById(R.id.source_code_button);
        MaterialButton donateButton = view.findViewById(R.id.donate_button);
        MaterialButton checkUpdatesButton = view.findViewById(R.id.check_updates_button);
        TextView emailText = view.findViewById(R.id.email_text);
        TextView discordText = view.findViewById(R.id.discord_text);
        TextView xText = view.findViewById(R.id.x_text);
        MaterialCardView privacyInfoCard = view.findViewById(R.id.privacy_info_card);
        ScrollView scrollView = view.findViewById(R.id.scroll_view);

        // Initialize footer elements
        ImageView ivFadSecLabLogo = view.findViewById(R.id.ivFadSecLabLogo);
        TextView tvAboutFooter = view.findViewById(R.id.tvAboutFooter);

        // Copyright footer: make the https://fadcam.fadseclab.com part clickable (opens browser)
        TextView tvCopyright = view.findViewById(R.id.tv_copyright_info);
        if (tvCopyright != null) {
            String copyright = tvCopyright.getText().toString();
            int urlStart = copyright.indexOf("https://");
            if (urlStart >= 0) {
                int urlEnd = copyright.indexOf('\n', urlStart);
                if (urlEnd == -1) urlEnd = copyright.length();
                android.text.SpannableString sp = new android.text.SpannableString(copyright);
                sp.setSpan(new android.text.style.ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        try {
                            widget.getContext().startActivity(new Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://fadcam.fadseclab.com")));
                        } catch (Exception e) {
                            FLog.w("About", "open website failed", e);
                        }
                    }
                    @Override
                    public void updateDrawState(android.text.TextPaint ds) {
                        super.updateDrawState(ds);
                        ds.setColor(resolveThemeColor(R.attr.fadAccentForeground));
                        ds.setUnderlineText(false);
                    }
                }, urlStart, urlEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tvCopyright.setText(sp);
                tvCopyright.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            }
        }

        int colorHeading = resolveThemeColor(R.attr.fadAccent);
        int colorPrimaryText = resolveThemeColor(R.attr.fadForegroundPrimary);
        int colorSecondaryText = resolveThemeColor(R.attr.fadForegroundSecondary);
        int colorAccent = resolveThemeColor(R.attr.fadAccent);
        int colorAccentForeground = resolveThemeColor(R.attr.fadAccentForeground);
        int colorOnAccent = resolveThemeColor(R.attr.fadOnAccent);
        int colorDialog = resolveThemeColor(R.attr.fadSurface);
        int colorBorder = resolveThemeColor(R.attr.fadBorder);
        int themeTextColor = colorPrimaryText;

        appIcon.setImageResource(R.mipmap.ic_launcher);
        String displayName = com.fadcam.BuildConfig.LITE_EDITION
                ? (com.fadcam.BuildConfig.APPLICATION_ID.endsWith(".beta")
                    ? "FadCam Lite Beta" : "FadCam Lite")
                : getString(R.string.app_name);
        appName.setText(displayName);
        // Set app name to theme color instead of default colorHeading
        appName.setTextColor(themeTextColor);
        
        try {
            PackageManager packageManager = requireContext().getPackageManager();
            String packageName = requireContext().getPackageName();
            PackageInfo packageInfo = packageManager.getPackageInfo(packageName, 0);
            String versionName = packageInfo.versionName;
            long versionCode;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                versionCode = packageInfo.getLongVersionCode();
            } else {
                @SuppressWarnings("deprecation")
                int legacyCode = packageInfo.versionCode;
                versionCode = legacyCode;
            }
            
            // Format: "Version Name (versionCode)\npackage.name"
            String versionText = getString(R.string.version_format, versionName) + " (" + versionCode + ")\n" + packageName;
            appVersion.setText(versionText);
            appVersion.setTextColor(colorSecondaryText);
        } catch (Exception e) {
            appVersion.setText("");
        }
        String appDesc = getString(R.string.app_description);

        // The text with format markers for highlights and links
        String formattedAppDesc = "";
        
        // Highlight accents follow the selected theme's accent foreground.
        String highlightColorHex = String.format("#%06X", (0xFFFFFF & colorAccentForeground));

        // Replace any hardcoded color with the theme-specific one
        appDesc = appDesc.replaceAll("#cfbafd", highlightColorHex);
        
        appDescription.setText(Html.fromHtml(appDesc, Html.FROM_HTML_MODE_LEGACY));
        appDescription.setTextColor(colorPrimaryText);
        checkUpdatesButton.setTextColor(colorAccentForeground);
        checkUpdatesButton.setIconTint(ColorStateList.valueOf(colorAccentForeground));
        checkUpdatesButton.setStrokeColor(ColorStateList.valueOf(colorAccent));
        fadSecInfoCard.setCardBackgroundColor(colorDialog);
        fadSecInfoCard.setStrokeColor(colorBorder);
        TextView fadSecInfoText = fadSecInfoCard.findViewById(R.id.fadsec_info_text);
        if (fadSecInfoText != null) fadSecInfoText.setTextColor(colorPrimaryText);
        sourceCodeButton.setBackgroundTintList(ColorStateList.valueOf(colorDialog));
        sourceCodeButton.setStrokeColor(ColorStateList.valueOf(colorBorder));
        sourceCodeButton.setTextColor(colorPrimaryText);
        sourceCodeButton.setIconTint(ColorStateList.valueOf(colorPrimaryText));
        donateButton.setBackgroundTintList(ColorStateList.valueOf(colorAccent));
        donateButton.setTextColor(colorOnAccent);
        donateButton.setIconTint(ColorStateList.valueOf(colorOnAccent));
        emailText.setTextColor(colorAccentForeground);
        discordText.setTextColor(colorAccentForeground);
        if (xText != null) xText.setTextColor(colorAccentForeground);
        privacyInfoCard.setCardBackgroundColor(colorDialog);
        privacyInfoCard.setStrokeColor(colorBorder);
        LinearLayout privacyHeader = privacyInfoCard.findViewById(R.id.privacy_info_header);
        if (privacyHeader != null) {
            TextView privacyTitle = privacyHeader.findViewById(R.id.privacy_info_title);
            if (privacyTitle != null) privacyTitle.setTextColor(colorPrimaryText);
            ImageView expandIcon = privacyHeader.findViewById(R.id.expand_icon);
            if (expandIcon != null) expandIcon.setColorFilter(colorAccentForeground);
        }
        TextView privacyInfoContent = privacyInfoCard.findViewById(R.id.privacy_info_content);
        if (privacyInfoContent != null) privacyInfoContent.setTextColor(colorPrimaryText);
        String[] questions = getResources().getStringArray(R.array.questions_array);
        String[] answers = getResources().getStringArray(R.array.answers_array);

        // Setup footer text with Palestine and Pakistan flags
        if (tvAboutFooter != null) {
            String footer = "Made with Palestine at FadSec Lab in Pakistan";
            android.text.SpannableString spannable = new android.text.SpannableString(footer);
            
            // Palestine flag image
            Drawable palestine = androidx.core.content.res.ResourcesCompat.getDrawable(getResources(), R.drawable.palestine, null);
            if (palestine != null) {
                int size = (int) android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, 18, getResources().getDisplayMetrics());
                palestine.setBounds(0, 0, size, size);
                android.text.style.ImageSpan palestineSpan = new android.text.style.ImageSpan(palestine, android.text.style.ImageSpan.ALIGN_BOTTOM);
                int palestineIndex = footer.indexOf("Palestine");
                if (palestineIndex != -1) {
                    spannable.setSpan(palestineSpan, palestineIndex, palestineIndex + "Palestine".length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            
            // Pakistan flag image
            Drawable pakistan = androidx.core.content.res.ResourcesCompat.getDrawable(getResources(), R.drawable.pakistan, null);
            if (pakistan != null) {
                int size = (int) android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, 18, getResources().getDisplayMetrics());
                pakistan.setBounds(0, 0, size, size);
                android.text.style.ImageSpan pakistanSpan = new android.text.style.ImageSpan(pakistan, android.text.style.ImageSpan.ALIGN_BOTTOM);
                int pakistanIndex = footer.indexOf("Pakistan");
                if (pakistanIndex != -1) {
                    spannable.setSpan(pakistanSpan, pakistanIndex, pakistanIndex + "Pakistan".length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            
            // FadSec Lab clickable, bold, and red
            int fadSecLabStart = footer.indexOf("FadSec Lab");
            int fadSecLabEnd = fadSecLabStart + "FadSec Lab".length();
            if (fadSecLabStart >= 0) {
                spannable.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), fadSecLabStart, fadSecLabEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new android.text.style.ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://fadcam.fadseclab.com"));
                        widget.getContext().startActivity(browserIntent);
                    }
                    @Override
                    public void updateDrawState(android.text.TextPaint ds) {
                        super.updateDrawState(ds);
                        ds.setColor(resolveThemeColor(R.attr.fadAccentForeground)); // Red color
                        ds.setUnderlineText(false); // No underline
                    }
                }, fadSecLabStart, fadSecLabEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            
            tvAboutFooter.setText(spannable);
            tvAboutFooter.setTextColor(colorPrimaryText);
            tvAboutFooter.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
        
        String answerColorHex = String.format("#%06X", (0xFFFFFF & colorAccentForeground));
        StringBuilder qnaContent = new StringBuilder();
        for (int i = 0; i < questions.length; i++) {
            qnaContent.append("<b><font color='").append(String.format("#%06X", (0xFFFFFF & colorPrimaryText)))
                    .append("'>").append(questions[i]).append("</font></b><br>")
                    .append("<font color='").append(answerColorHex).append("'>").append(answers[i])
                    .append("</font><br><br>");
        }
        privacyInfoContent.setText(Html.fromHtml(qnaContent.toString(), Html.FROM_HTML_MODE_LEGACY));
        // The source code lives in the main FadCam repository for every flavor (Lite is a
        // build flavor of it), so this must point at the repo, not the org landing page.
        sourceCodeButton.setOnClickListener(v -> openUrl("https://github.com/anonfaded/FadCam"));
        donateButton.setOnClickListener(v -> {
            PatreonSupportBottomSheet bottomSheet = new PatreonSupportBottomSheet();
            bottomSheet.show(getParentFragmentManager(), "PatreonSupportBottomSheet");
        });
        checkUpdatesButton.setOnClickListener(v -> checkForUpdates());
        emailText.setOnClickListener(v -> sendEmail());
        discordText.setOnClickListener(v -> openUrl("https://discord.gg/kvAZvdkuuN"));
        if (xText != null) xText.setOnClickListener(v -> openUrl("https://x.com/anon_faded"));
        setupPrivacyInfo(privacyInfoCard, scrollView);
        view.findViewById(R.id.check_updates_button).setOnClickListener(v -> checkForUpdates());

        View licensesRow = view.findViewById(R.id.open_source_licenses_card);
        if (licensesRow != null) {
            licensesRow.setOnClickListener(v -> OverlayNavUtil.show(
                    requireActivity(), new OpenSourceLicensesFragment(),
                    "OpenSourceLicensesFragment"));
        }

        // Find text elements with specific content and set their colors
        ScrollView scrollViewObj = view.findViewById(R.id.scroll_view);
        if (scrollViewObj != null && scrollViewObj.getChildCount() > 0) {
            ViewGroup rootLayout = (ViewGroup) scrollViewObj.getChildAt(0);
            for (int i = 0; i < rootLayout.getChildCount(); i++) {
                View child = rootLayout.getChildAt(i);
                if (child instanceof TextView) {
                    TextView textView = (TextView) child;
                    CharSequence text = textView.getText();
                    if (text != null) {
                        String textStr = text.toString();
                        // Set copyright text color
                        if (textStr.contains(getString(R.string.copyright_info))) {
                            textView.setTextColor(themeTextColor);
                        }
                    }
                }
            }
        }

        // Initialize the alert dialog builder just once
        alertDialogBuilder = new MaterialAlertDialogBuilder(requireContext())
                .setView(R.layout.loading_dialog)
                .setCancelable(false);
    }

    private void setupPrivacyInfo(MaterialCardView cardView, ScrollView scrollView) {
        String[] questions = getResources().getStringArray(R.array.questions_array);
        String[] answers = getResources().getStringArray(R.array.answers_array);
        
        int questionColor = resolveThemeColor(R.attr.fadForegroundPrimary);
        int answerColor = resolveThemeColor(R.attr.fadAccentForeground);
        String answerColorHex = String.format("#%06X", (0xFFFFFF & answerColor));
        String questionColorHex = String.format("#%06X", (0xFFFFFF & questionColor));
        StringBuilder qnaContent = new StringBuilder();
        for (int i = 0; i < questions.length; i++) {
            qnaContent.append("<b><font color='").append(questionColorHex).append("'>").append(questions[i]).append("</font></b><br>")
                    .append("<font color='" + answerColorHex + "'>").append(answers[i]).append("</font><br><br>");
        }
        TextView privacyInfoContent = cardView.findViewById(R.id.privacy_info_content);
        privacyInfoContent.setText(Html.fromHtml(qnaContent.toString(), Html.FROM_HTML_MODE_LEGACY));

        ImageView expandIcon = cardView.findViewById(R.id.expand_icon);
        LinearLayout headerLayout = (LinearLayout) expandIcon.getParent();

        headerLayout.setOnClickListener(v -> {
            boolean isVisible = privacyInfoContent.getVisibility() == View.VISIBLE;

            if (!isVisible) {
                privacyInfoContent.setVisibility(View.VISIBLE);
            }

            privacyInfoContent.measure(View.MeasureSpec.makeMeasureSpec(cardView.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int startHeight = isVisible ? privacyInfoContent.getHeight() : 0;
            int endHeight = isVisible ? 0 : privacyInfoContent.getMeasuredHeight();

            ValueAnimator heightAnimator = ValueAnimator.ofInt(startHeight, endHeight);
            heightAnimator.addUpdateListener(animation -> {
                privacyInfoContent.getLayoutParams().height = (int) animation.getAnimatedValue();
                privacyInfoContent.requestLayout();
            });
            heightAnimator.setDuration(300);

            heightAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationStart(Animator animation) {
                    if (!isVisible) {
                        scrollView.post(() -> {
                            scrollView.post(() -> {
                                scrollView.postDelayed(() -> {
                                    int cardTop = cardView.getTop();
                                    ValueAnimator scrollAnimator = ValueAnimator.ofInt(scrollView.getScrollY(), cardTop);
                                    scrollAnimator.addUpdateListener(scrollAnimation -> {
                                        scrollView.scrollTo(0, (int) scrollAnimation.getAnimatedValue());
                                    });
                                    scrollAnimator.setDuration(400); // Match the card animation duration
                                    scrollAnimator.start();
                                }, 400); // Delay to match the expansion duration
                            });

                        });
                    }
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (isVisible) {
                        privacyInfoContent.setVisibility(View.GONE);
                    }
                }
            });

            heightAnimator.start();

            // Add animation for icon rotation
            float startRotation = isVisible ? 180f : 0f;
            float endRotation = isVisible ? 0f : 180f;
            ObjectAnimator iconAnimator = ObjectAnimator.ofFloat(expandIcon, "rotation", startRotation, endRotation);
            iconAnimator.setDuration(300);
            iconAnimator.start();
        });
    }

    private String getAppVersionForUpdates() {
        try {
            PackageManager pm = requireActivity().getPackageManager();
            PackageInfo pInfo = pm.getPackageInfo(requireActivity().getPackageName(), 0);
            return pInfo.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
            return "N/A";
        }
    }

    private void openUrl(String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        startActivity(intent);
    }

    private void sendEmail() {
        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("mailto:fadedhood@proton.me"));
        intent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.about_fadcam_feedback));
        startActivity(intent);
    }


    // Code for checking updates


    private void checkForUpdates() {
        showLoadingDialog(getString(R.string.up_to_date_loading));
        ExecutorService updateExecutor = Executors.newSingleThreadExecutor();
        updateExecutor.execute(() -> {
            try {
                String currentVersion = getAppVersionForUpdates();
                com.fadcam.services.UpdateCheckService.UpdateCheckResult result =
                    com.fadcam.services.UpdateCheckService.checkForUpdate(currentVersion);
                FLog.d("UpdateCheck", "About check: package="
                        + com.fadcam.BuildConfig.APPLICATION_ID
                        + " isBetaApp=" + com.fadcam.BuildConfig.APPLICATION_ID.endsWith(".beta")
                        + " current=" + currentVersion
                        + " stable=" + result.stableVersion + "(" + result.hasStable + ")"
                        + " beta=" + result.betaVersion + "(" + result.hasBeta + ")"
                        + " pro=" + result.proVersion + "(" + result.hasPro + ")"
                        + " error=" + result.errorOccurred);

                requireActivity().runOnUiThread(() -> {
                    dismissLoadingDialog();
                    if (result.errorOccurred) {
                        showErrorDialog(getString(R.string.about_update_failed));
                    } else if (com.fadcam.BuildConfig.APPLICATION_ID.endsWith(".beta")
                            && result.hasBeta) {
                        // Beta app: surface the BETA update directly (testers need
                        // the urgent info without hunting in the sidebar).
                        BetaUpdateBottomSheet.newInstance(
                            result.betaVersion, result.betaUrl, currentVersion)
                            .show(getParentFragmentManager(), "BetaUpdateSheet");
                    } else if (result.hasStable) {
                        UpdateAvailableBottomSheet.newInstance(
                            result.stableVersion, "", result.stableUrl)
                            .show(getParentFragmentManager(), "UpdateAvailableBottomSheet");
                    } else {
                        if (result.hasBeta) {
                            showUpToDateDialog(getString(R.string.about_beta_available, result.betaVersion),
                                    result.betaUrl);
                        } else {
                            showUpToDateDialog("", null);
                        }
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
                requireActivity().runOnUiThread(() -> {
                    dismissLoadingDialog();
                    showErrorDialog(getString(R.string.about_update_failed));
                });
            }
        });
    }

    private void showLoadingDialog(String message) {
        requireActivity().runOnUiThread(() -> {
            TextView messageView = new TextView(requireContext());
            messageView.setText(message);
            
            messageView.setTextColor(resolveThemeColor(R.attr.fadForegroundPrimary));
            
            messageView.setPadding(48, 32, 48, 32);
            messageView.setTextSize(16);
            MaterialAlertDialogBuilder builder = themedDialogBuilder(requireContext());
            builder.setView(messageView);
            builder.setCancelable(false);
            loadingDialog = builder.create();
            loadingDialog.show();
        });
    }

    private void dismissLoadingDialog() {
        if (loadingDialog != null && loadingDialog.isShowing()) {
            loadingDialog.dismiss();
        }
    }





    private void showUpToDateDialog() {
        showUpToDateDialog("", null);
    }

    private void showUpToDateDialog(String extraMessage, String betaUrl) {
        TextView messageView = new TextView(requireContext());
        String msg = getString(R.string.up_to_date_description);
        if (extraMessage != null && !extraMessage.isEmpty()) {
            msg += extraMessage;
        }
        messageView.setText(msg);
        
        messageView.setTextColor(resolveThemeColor(R.attr.fadForegroundPrimary));
        
        messageView.setPadding(48, 32, 48, 32);
        messageView.setTextSize(16);
        
        MaterialAlertDialogBuilder builder = themedDialogBuilder(requireContext())
                .setTitle(getString(R.string.up_to_date))
                .setView(messageView)
                .setPositiveButton(getString(R.string.about_dialog_ok), null);

        if (betaUrl != null && !betaUrl.isEmpty()) {
            builder.setNeutralButton(getString(R.string.about_get_beta), (dialog, which) -> openUrl(betaUrl));
        }
        
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(dialogInterface -> setDialogButtonColors(dialog));
        dialog.show();
    }

    private void showErrorDialog(String message) {
        MaterialAlertDialogBuilder builder = themedDialogBuilder(requireContext())
                .setTitle(getString(R.string.about_dialog_error))
                .setMessage(message)
                .setPositiveButton(getString(R.string.about_dialog_ok), null);
        
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(dialogInterface -> setDialogButtonColors(dialog));
        dialog.show();
        
    }

    private void openUpdateUrl(String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        startActivity(intent);
    }


    private int resolveThemeColor(int attr) {
        android.util.TypedValue typedValue = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(attr, typedValue, true);
        return typedValue.data;
    }

    private MaterialAlertDialogBuilder themedDialogBuilder(Context context) {
        return new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_FadCam_Dialog);
    }

    private void setDialogButtonColors(AlertDialog dialog) {
        if (dialog == null) return;
        int actionColor = resolveThemeColor(R.attr.fadAccentForeground);
        setButtonColor(dialog, AlertDialog.BUTTON_POSITIVE, actionColor);
        setButtonColor(dialog, AlertDialog.BUTTON_NEGATIVE, actionColor);
        setButtonColor(dialog, AlertDialog.BUTTON_NEUTRAL, actionColor);
    }

    private void setButtonColor(AlertDialog dialog, int which, int color) {
        if (dialog.getButton(which) != null) {
            dialog.getButton(which).setTextColor(color);
        }
    }

}
