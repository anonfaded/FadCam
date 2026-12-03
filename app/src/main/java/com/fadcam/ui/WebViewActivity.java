package com.fadcam.ui;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.utils.HeaderInset;

/**
 * In-app browser for links that belong to FadCam itself (the review form, the issue tracker).
 * Keeping them inside the app avoids an abrupt jump to a browser, while the overflow menu still
 * lets the user leave on demand.
 *
 * <p>Matches the rest of the app: the user's chosen theme, immersive system bars, and a header
 * that the web content scrolls beneath rather than sitting on a solid strip.
 */
public class WebViewActivity extends AppCompatActivity {

    /** Intent extra: the page to load. */
    public static final String EXTRA_URL = "url";
    /** Intent extra: optional header title shown next to the close button. */
    public static final String EXTRA_TITLE = "title";

    /** Stable id for the single overflow entry; the menu is built in code. */
    private static final int MENU_OPEN_IN_BROWSER = 1;

    private WebView webView;
    private ProgressBar loadingIndicator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applySelectedTheme();
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
        }
        // Deliberately no FLAG_LAYOUT_NO_LIMITS: it lets the window grow past the display,
        // which clipped the bottom of the page instead of just hiding the system bars.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attrs);
        }
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        boolean lightTheme = "Snow Veil".equals(selectedThemeName());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(lightTheme);
        controller.setAppearanceLightNavigationBars(lightTheme);
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        setContentView(R.layout.activity_webview);

        View root = findViewById(R.id.webview_root);
        View header = findViewById(R.id.header_bar);
        webView = findViewById(R.id.webview);
        loadingIndicator = findViewById(R.id.webview_loading);

        applyTopInset(root, header);

        findViewById(R.id.back_button).setOnClickListener(v -> finish());

        String title = getIntent().getStringExtra(EXTRA_TITLE);
        TextView titleView = findViewById(R.id.title_text);
        if (titleView != null && title != null && !title.isEmpty()) {
            titleView.setText(title);
        }

        webView.setBackgroundColor(Color.WHITE);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (loadingIndicator != null) loadingIndicator.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (loadingIndicator != null) loadingIndicator.setVisibility(View.GONE);
            }
        });

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url != null && !url.isEmpty()) {
            webView.loadUrl(url);
        }

        ImageView menuButton = findViewById(R.id.menu_button);
        if (menuButton != null) {
            menuButton.setOnClickListener(this::showOverflowMenu);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Both bars hidden by default, revealed transiently by a swipe over the content,
        // exactly like the main shell.
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
    }

    /**
     * The header sits in the status bar band, so it needs the inset. The page itself is laid out
     * below the header by the layout, which keeps it from being covered.
     */
    private void applyTopInset(View root, View header) {
        if (root == null || header == null) return;
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int band = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top;
            HeaderInset.applyBand(header, band);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(root);
    }

    private void showOverflowMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        android.view.MenuItem item =
                popup.getMenu().add(0, MENU_OPEN_IN_BROWSER, 0, R.string.webview_open_in_browser);
        item.setIcon(R.drawable.ic_open_in_new);
        // Stock PopupMenu hides menu icons; the app already forces them on this way
        // (see RecordsAdapter), since minSdk 24 has no public setter.
        try {
            java.lang.reflect.Field popupField = popup.getClass().getDeclaredField("mPopup");
            popupField.setAccessible(true);
            Object helper = popupField.get(popup);
            java.lang.reflect.Method forceIcon = helper.getClass()
                    .getMethod("setForceShowIcon", boolean.class);
            forceIcon.invoke(helper, true);
        } catch (Exception e) {
            com.fadcam.FLog.w("WebViewActivity", "Could not force show popup icon", e);
        }
        popup.setOnMenuItemClickListener(clicked -> {
            if (clicked.getItemId() == MENU_OPEN_IN_BROWSER) {
                openCurrentPageExternally();
                return true;
            }
            return false;
        });
        popup.show();
    }

    /** Hands the page the user is actually looking at to an external browser. */
    private void openCurrentPageExternally() {
        String current = (webView != null && webView.getUrl() != null)
                ? webView.getUrl()
                : getIntent().getStringExtra(EXTRA_URL);
        if (current == null || current.isEmpty()) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(current)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.webview_no_browser, Toast.LENGTH_SHORT).show();
        }
    }

    private String selectedThemeName() {
        String name = SharedPreferencesManager.getInstance(this).sharedPreferences
                .getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME);
        return name == null ? Constants.DEFAULT_APP_THEME : name;
    }

    /** Applies the theme the user picked in Appearance, so the page does not fall back to Material defaults. */
    private void applySelectedTheme() {
        switch (selectedThemeName()) {
            case "Faded Night":
            case "AMOLED":
            case "Amoled":
            case "amoled":
                setTheme(R.style.Theme_FadCam_Amoled);
                break;
            case "Premium Gold":
                setTheme(R.style.Theme_FadCam_Gold);
                break;
            case "Silent Forest":
                setTheme(R.style.Theme_FadCam_SilentForest);
                break;
            case "Shadow Alloy":
                setTheme(R.style.Theme_FadCam_ShadowAlloy);
                break;
            case "Pookie Pink":
                setTheme(R.style.Theme_FadCam_PookiePink);
                break;
            case "Snow Veil":
                setTheme(R.style.Theme_FadCam_SnowVeil);
                break;
            case "Midnight Dusk":
                setTheme(R.style.Theme_FadCam_MidnightDusk);
                break;
            default:
                setTheme(R.style.Theme_FadCam_Red);
                break;
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
