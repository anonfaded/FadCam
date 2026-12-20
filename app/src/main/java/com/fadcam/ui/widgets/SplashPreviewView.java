package com.fadcam.ui.widgets;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Animatable2;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.Constants;
import com.fadcam.R;

/**
 * Live preview card for the two launch styles.
 *
 * <p>Fadex replays the exact launch timeline used by {@code SplashAvatarOverlay}
 * and the red-eyed splash artwork ({@code toggle_on_idle_splashred}) scaled to
 * the card: grow to hero size, close the eyes through the real sleep
 * AnimatedVectorDrawable, show the zzz badge, then glide and settle into the
 * Home slot pose before looping.</p>
 *
 * <p>FadSec Lab Flag replays the flag splash timing: 200 ms fade in, hold, then
 * the 220 ms fade out that the window exit runs. Both loops stop when the card
 * leaves the window and collapse to a readable still frame when the system
 * "remove animations" scale is zero.</p>
 */
public class SplashPreviewView extends FrameLayout {

    // Keep in sync with SplashAvatarOverlay / MainActivity's flag splash exit.
    private static final long ENTRANCE_MS = 380L;
    private static final long EXPAND_END_MS = 820L;
    private static final long GLIDE_START_MS = 620L;
    private static final long GLIDE_END_MS = 2000L;
    private static final long SLEEP_START_MS = 760L;
    private static final long ALPHA_SETTLE_MS = 280L;
    private static final float START_ALPHA = 0.85f;
    private static final float LANDING_ALPHA = 0.62f;
    private static final float HOME_REST_SCALE = 0.96f;

    private static final long AVATAR_HOLD_END_MS = 2700L;
    private static final long AVATAR_FADE_OUT_MS = 260L;
    private static final long AVATAR_CYCLE_MS = 3200L;

    private static final long FLAG_FADE_IN_MS = 200L;
    private static final long FLAG_HOLD_UNTIL_MS = 900L;
    private static final long FLAG_FADE_OUT_MS = 220L;
    private static final long FLAG_CYCLE_MS = 1400L;

    private static final int SPLASH_IDLE_DRAWABLE = R.drawable.toggle_on_idle_splashred;
    private static final int SPLASH_SLEEP_DRAWABLE = R.drawable.toggle_off_anim_splashred;
    private static final int SPLASH_SLEEPING_STATIC = R.drawable.toggle_off;

    private final PathInterpolator expandCurve = new PathInterpolator(0.3f, 0f, 0.1f, 1f);
    private final PathInterpolator glideCurve = new PathInterpolator(0.3f, 0f, 0.14f, 1f);
    private final PathInterpolator settleCurve = new PathInterpolator(0.32f, 0f, 0.16f, 1f);
    private final OvershootInterpolator zzzPopInterpolator = new OvershootInterpolator(2f);
    private final AccelerateDecelerateInterpolator fadeInterpolator =
            new AccelerateDecelerateInterpolator();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final String style;
    private final boolean flagStyle;

    // Fadex views/state
    private ImageView avatarView;
    private LinearLayout zzzGroup;
    private float heroPx;
    private float startScale;
    private float finalScale;
    private float landingOffsetPx;
    private long startNanos;
    private long lastCycle = -1L;
    private boolean running;
    private boolean sleepStarted;
    private boolean sleepFinished;
    private boolean zzzShown;
    private long zzzStartMs;
    private long currentElapsedMs;
    private int sleepToken;
    private Runnable sleepFinishedRunnable;

    // Flag state
    private ImageView flagView;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (startNanos == 0L) startNanos = frameTimeNanos;
            long elapsed = (frameTimeNanos - startNanos) / 1_000_000L;
            if (flagStyle) {
                applyFlagFrame(elapsed % FLAG_CYCLE_MS);
            } else {
                long cycle = elapsed / AVATAR_CYCLE_MS;
                if (cycle != lastCycle) {
                    lastCycle = cycle;
                    resetAvatarCycle();
                }
                currentElapsedMs = elapsed % AVATAR_CYCLE_MS;
                applyAvatarFrame(currentElapsedMs);
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public SplashPreviewView(@NonNull Context context, @NonNull String style) {
        this(context, null, style);
    }

    public SplashPreviewView(
            @NonNull Context context,
            @Nullable AttributeSet attrs,
            @NonNull String style
    ) {
        super(context, attrs);
        this.style = style;
        this.flagStyle = Constants.SPLASH_STYLE_FLAG.equals(style);
        setClipChildren(false);
        setClipToPadding(false);
        if (flagStyle) {
            buildFlag();
        } else {
            buildAvatar();
        }
    }

    private void buildFlag() {
        flagView = new ImageView(getContext());
        flagView.setImageResource(R.drawable.fadseclab_flag);
        flagView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        flagView.setContentDescription(null);
        flagView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int pad = Math.round(getResources().getDimension(R.dimen.preview_picker_splash_flag_pad));
        flagView.setPadding(pad, pad, pad, pad);
        addView(flagView, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        applyFlagFrame(0L);
    }

    private void buildAvatar() {
        heroPx = getResources().getDimension(R.dimen.preview_picker_splash_avatar_size);
        float startPx = getResources().getDimension(R.dimen.splash_avatar_start_size);
        float realHeroPx = getResources().getDimension(R.dimen.splash_avatar_hero_size);
        startScale = startPx / realHeroPx;
        float homeAvatarPx = getResources().getDimension(R.dimen.home_avatar_size);
        finalScale = (homeAvatarPx * HOME_REST_SCALE) / realHeroPx;
        landingOffsetPx = getResources().getDimension(
                R.dimen.preview_picker_splash_landing_offset);

        avatarView = new ImageView(getContext());
        avatarView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatarView.setImageResource(SPLASH_IDLE_DRAWABLE);
        avatarView.setContentDescription(null);
        avatarView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(avatarView, new LayoutParams(
                Math.round(heroPx), Math.round(heroPx), Gravity.CENTER));

        zzzGroup = new LinearLayout(getContext());
        zzzGroup.setOrientation(LinearLayout.HORIZONTAL);
        zzzGroup.setGravity(Gravity.BOTTOM);
        zzzGroup.setClipChildren(false);
        zzzGroup.setClipToPadding(false);
        zzzGroup.setVisibility(INVISIBLE);
        addZzzLetter("z", R.dimen.preview_picker_zzz_size_1, 0xFFA8D8F0);
        addZzzLetter("Z", R.dimen.preview_picker_zzz_size_2, 0xFFCEECF8);
        addZzzLetter("Z", R.dimen.preview_picker_zzz_size_3, 0xFFE8F5FD);
        addView(zzzGroup, new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START));
        resetAvatarCycle();
    }

    private void addZzzLetter(String letter, int sizeRes, int color) {
        TextView tv = new TextView(getContext());
        tv.setText(letter);
        tv.setTextColor(color);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                getResources().getDimension(sizeRes));
        tv.setIncludeFontPadding(false);
        Typeface ubuntu = ResourcesCompat.getFont(getContext(), R.font.ubuntu_regular);
        tv.setTypeface(ubuntu, Typeface.BOLD);
        zzzGroup.addView(tv, new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!motionAllowed()) {
            showReducedMotionStill();
            return;
        }
        startLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopLoop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && isAttachedToWindow() && motionAllowed()) {
            startLoop();
        } else if (visibility != VISIBLE) {
            stopLoop();
        }
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow() && motionAllowed()) {
            startLoop();
        } else if (visibility != VISIBLE) {
            stopLoop();
        }
    }

    private boolean motionAllowed() {
        try {
            return Settings.Global.getFloat(
                    getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f) != 0f;
        } catch (Exception e) {
            return true;
        }
    }

    private void showReducedMotionStill() {
        stopLoop();
        if (flagStyle) {
            if (flagView != null) flagView.setAlpha(1f);
            return;
        }
        if (avatarView != null) {
            avatarView.setScaleX(finalScale);
            avatarView.setScaleY(finalScale);
            avatarView.setTranslationY(landingOffsetPx);
            avatarView.setImageResource(SPLASH_SLEEPING_STATIC);
            setAvatarAlpha(LANDING_ALPHA);
        }
        zzzShown = true;
        updateZzz(0L, 1f);
        zzzGroup.setVisibility(VISIBLE);
        zzzGroup.setAlpha(1f);
    }

    private void startLoop() {
        if (running) return;
        running = true;
        startNanos = 0L;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void stopLoop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        handler.removeCallbacksAndMessages(null);
        sleepToken++;
        Drawable d = avatarView != null ? avatarView.getDrawable() : null;
        if (d instanceof Animatable2) {
            ((Animatable2) d).clearAnimationCallbacks();
            ((Animatable2) d).stop();
        } else if (d instanceof Animatable) {
            ((Animatable) d).stop();
        }
    }

    private void resetAvatarCycle() {
        if (avatarView == null) return;
        sleepStarted = false;
        sleepFinished = false;
        zzzShown = false;
        zzzStartMs = 0L;
        sleepToken++;
        handler.removeCallbacksAndMessages(null);
        setAlpha(1f);
        avatarView.setImageResource(SPLASH_IDLE_DRAWABLE);
        avatarView.setScaleX(startScale);
        avatarView.setScaleY(startScale);
        avatarView.setTranslationY(0f);
        setAvatarAlpha(START_ALPHA);
        if (zzzGroup != null) {
            zzzGroup.setVisibility(INVISIBLE);
            zzzGroup.setAlpha(0f);
            zzzGroup.setScaleX(0.55f);
            zzzGroup.setScaleY(0.55f);
        }
    }

    private void applyAvatarFrame(long elapsedMs) {
        if (avatarView == null) return;

        // Loop tail: softly fade out after the settled pose, then restart cleanly.
        if (elapsedMs >= AVATAR_HOLD_END_MS) {
            float fade = clamp01((elapsedMs - AVATAR_HOLD_END_MS)
                    / (float) AVATAR_FADE_OUT_MS);
            setAlpha(1f - fade);
        } else if (getAlpha() != 1f) {
            setAlpha(1f);
        }

        float scale;
        if (elapsedMs < EXPAND_END_MS) {
            float growth = expandCurve.getInterpolation(
                    clamp01(elapsedMs / (float) EXPAND_END_MS));
            scale = startScale + (1f - startScale) * growth;
        } else {
            float settleP = clamp01((elapsedMs - EXPAND_END_MS)
                    / (float) (GLIDE_END_MS - EXPAND_END_MS));
            scale = 1f + (finalScale - 1f) * settleCurve.getInterpolation(settleP);
        }
        avatarView.setScaleX(scale);
        avatarView.setScaleY(scale);

        // Brightness: dormant 0.85 -> full during entrance, settle to Home's 0.62 at landing.
        float wakeAlpha = START_ALPHA + (1f - START_ALPHA)
                * expandCurve.getInterpolation(clamp01(elapsedMs / (float) ENTRANCE_MS));
        float settleAlpha = 1f - (1f - LANDING_ALPHA) * clamp01(
                (elapsedMs - (GLIDE_END_MS - ALPHA_SETTLE_MS)) / (float) ALPHA_SETTLE_MS);
        setAvatarAlpha(Math.min(wakeAlpha, settleAlpha));

        // Position: glide from the hero centre into the Home slot pose.
        float travelP = clamp01((elapsedMs - GLIDE_START_MS)
                / (float) (GLIDE_END_MS - GLIDE_START_MS));
        float travelled = glideCurve.getInterpolation(travelP);
        avatarView.setTranslationY(landingOffsetPx * travelled);

        if (!sleepStarted && elapsedMs >= SLEEP_START_MS) {
            startSleepAnimation();
        }
        if (zzzShown) {
            float age = elapsedMs - zzzStartMs;
            float alpha = clamp01(age / 200f);
            float popP = clamp01(age / 260f);
            float pop = 0.55f + (1f - 0.55f) * zzzPopInterpolator.getInterpolation(popP);
            updateZzz(scale, pop);
            zzzGroup.setAlpha(alpha);
        }
    }

    private void setAvatarAlpha(float alpha) {
        if (avatarView == null) return;
        Drawable d = avatarView.getDrawable();
        if (d != null) d.setAlpha(Math.round(255f * clamp01(alpha)));
    }

    private void startSleepAnimation() {
        sleepStarted = true;
        int token = ++sleepToken;
        avatarView.setImageResource(SPLASH_SLEEP_DRAWABLE);
        Drawable d = avatarView.getDrawable();
        Runnable onEnd = () -> onSleepFinished(token);
        sleepFinishedRunnable = onEnd;
        if (d instanceof Animatable2) {
            Animatable2 anim = (Animatable2) d;
            anim.clearAnimationCallbacks();
            anim.registerAnimationCallback(new Animatable2.AnimationCallback() {
                @Override
                public void onAnimationEnd(Drawable ignored) {
                    handler.post(onEnd);
                }
            });
            anim.start();
        } else if (d instanceof Animatable) {
            ((Animatable) d).start();
            handler.postDelayed(onEnd, 460L);
        } else {
            handler.post(onEnd);
        }
        handler.postDelayed(onEnd, 700L);
    }

    private void onSleepFinished(int token) {
        if (token != sleepToken || sleepFinished || !running) return;
        sleepFinished = true;
        if (avatarView != null) {
            avatarView.setImageResource(SPLASH_SLEEPING_STATIC);
        }
        zzzShown = true;
        zzzStartMs = currentElapsedMs;
        if (zzzGroup != null) zzzGroup.setVisibility(VISIBLE);
    }

    private void updateZzz(float avatarScale, float pop) {
        if (zzzGroup == null) return;
        float boxScale = avatarScale / HOME_REST_SCALE;
        float renderedAvatar = heroPx * boxScale;
        float centreX = getWidth() / 2f;
        float centreY = getHeight() / 2f;
        float avatarLeft = centreX - renderedAvatar / 2f;
        float avatarTop = centreY + avatarView.getTranslationY() - renderedAvatar / 2f;

        // The badge's natural size represents Home's resting size; scale it
        // proportionally with the avatar, capped exactly like the splash overlay.
        float badgeScale = Math.max(1f, Math.min(3f, avatarScale / finalScale))
                * pop * 0.72f;
        zzzGroup.setScaleX(badgeScale);
        zzzGroup.setScaleY(badgeScale);
        zzzGroup.setPivotX(zzzGroup.getWidth());
        zzzGroup.setPivotY(0f);
        int badgeWidth = zzzGroup.getWidth() > 0
                ? zzzGroup.getWidth() : zzzGroup.getMeasuredWidth();
        float inset = getResources().getDimension(R.dimen.preview_picker_zzz_inset);
        zzzGroup.setX(avatarLeft + renderedAvatar - badgeWidth * badgeScale - inset * 0.5f);
        zzzGroup.setY(avatarTop);
    }

    private void applyFlagFrame(long elapsedMs) {
        if (flagView == null) return;
        float alpha;
        if (elapsedMs < FLAG_FADE_IN_MS) {
            alpha = fadeInterpolator.getInterpolation(
                    clamp01(elapsedMs / (float) FLAG_FADE_IN_MS));
        } else if (elapsedMs < FLAG_HOLD_UNTIL_MS) {
            alpha = 1f;
        } else if (elapsedMs < FLAG_HOLD_UNTIL_MS + FLAG_FADE_OUT_MS) {
            alpha = 1f - fadeInterpolator.getInterpolation(
                    clamp01((elapsedMs - FLAG_HOLD_UNTIL_MS) / (float) FLAG_FADE_OUT_MS));
        } else {
            alpha = 0f;
        }
        flagView.setAlpha(alpha);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
