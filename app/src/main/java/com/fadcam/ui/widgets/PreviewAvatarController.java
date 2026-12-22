package com.fadcam.ui.widgets;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Animatable2;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Single source of truth for the FadCam preview avatar's wake/sleep/idle
 * animation. Home and the fullscreen viewfinder both construct this with their
 * own views and drawable resolver; the timing, drawables and state machine are
 * therefore identical in both hosts.
 *
 * <p>The controller owns the avatar drawable animations, blink loop, breathing
 * loop, sun/moon ambiance, zZz letters and their floating animators. It ignores
 * duplicate state requests while a wake or sleep transition is in flight, which
 * prevents a background state broadcast from cutting the AVD short.</p>
 */
public final class PreviewAvatarController {

    public static final int RES_IDLE = 0;
    public static final int RES_BLINK = 1;
    public static final int RES_WAKE = 2;
    public static final int RES_SLEEP = 3;

    public interface DrawableResolver {
        int resolve(int state);
    }

    private final ImageView avatar;
    @Nullable
    private final ImageView sleepAmbiance;
    @Nullable
    private final ImageView wakeSun;
    @Nullable
    private final View zzzGroup;
    @Nullable
    private final View z1;
    @Nullable
    private final View z2;
    @Nullable
    private final View z3;
    private final DrawableResolver resolver;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final List<ObjectAnimator> floatingZAnims = new ArrayList<>();

    private Runnable blinkRunnable;
    private ValueAnimator breathingAnimator;
    private ObjectAnimator floatAnimator;
    private ObjectAnimator twinkleAnimator;
    private boolean lastEnabled;
    private boolean targetEnabled;
    private boolean transitionInFlight;
    private int transitionToken;

    public PreviewAvatarController(
            @NonNull ImageView avatar,
            @Nullable ImageView sleepAmbiance,
            @Nullable ImageView wakeSun,
            @Nullable View zzzGroup,
            @Nullable View z1,
            @Nullable View z2,
            @Nullable View z3,
            @NonNull DrawableResolver resolver) {
        this.avatar = avatar;
        this.sleepAmbiance = sleepAmbiance;
        this.wakeSun = wakeSun;
        this.zzzGroup = zzzGroup;
        this.z1 = z1;
        this.z2 = z2;
        this.z3 = z3;
        this.resolver = resolver;
    }

    /**
     * Applies awake (enabled=true) or sleeping (enabled=false) state.
     * A duplicate request while the matching AVD is still running is ignored so
     * state broadcasts cannot abort the animation mid-flight.
     */
    public void applyState(boolean enabled, boolean animate) {
        if (transitionInFlight) {
            if (enabled == targetEnabled) return;
            cancelTransition();
        } else if (!animate && enabled == lastEnabled) {
            applySettled(enabled);
            return;
        } else if (animate && enabled == lastEnabled) {
            // Already settled in this state; do not restart the AVD.
            applySettled(enabled);
            return;
        }

        targetEnabled = enabled;
        if (!animate) {
            lastEnabled = enabled;
            applySettled(enabled);
            return;
        }

        transitionInFlight = true;
        final int token = ++transitionToken;
        if (enabled) {
            applyWakeTransition(token);
        } else {
            applySleepTransition(token);
        }
    }

    public boolean isLastEnabled() {
        return lastEnabled;
    }

    public boolean isTransitionInFlight() {
        return transitionInFlight;
    }

    /** Cancels every owned animation and resets the avatar visual state. */
    public void stop() {
        cancelTransition();
        stopBlinkLoop();
        stopBreathing();
        stopFloatingZ();
        if (twinkleAnimator != null) {
            twinkleAnimator.cancel();
            twinkleAnimator = null;
        }
        if (sleepAmbiance != null) sleepAmbiance.animate().cancel();
        if (wakeSun != null) wakeSun.animate().cancel();
        avatar.animate().cancel();
        avatar.setAlpha(1f);
        avatar.setScaleX(1f);
        avatar.setScaleY(1f);
        avatar.setTranslationY(0f);
    }

    /** Stops and clears an in-flight wake/sleep transition. */
    public void cancelTransition() {
        transitionToken++;
        transitionInFlight = false;
        Drawable d = avatar.getDrawable();
        if (d instanceof Animatable2) {
            ((Animatable2) d).clearAnimationCallbacks();
            ((Animatable2) d).stop();
        } else if (d instanceof Animatable) {
            ((Animatable) d).stop();
        }
    }

    private void applyWakeTransition(int token) {
        stopBlinkLoop();
        stopBreathing();
        avatar.animate().cancel();
        avatar.setAlpha(1f);
        animateAmbianceWake();
        if (zzzGroup != null) {
            if (zzzGroup.getVisibility() == View.VISIBLE) {
                zzzGroup.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                    if (token != transitionToken) return;
                    zzzGroup.setVisibility(View.GONE);
                    zzzGroup.setAlpha(1f);
                    resetZ();
                }).start();
            } else {
                zzzGroup.setVisibility(View.GONE);
                resetZ();
            }
        }
        avatar.setImageResource(resolver.resolve(RES_WAKE));
        avatar.post(() -> playAvd(avatar.getDrawable(), () -> {
            if (token != transitionToken) return;
            transitionInFlight = false;
            lastEnabled = true;
            targetEnabled = true;
            avatar.setImageResource(resolver.resolve(RES_IDLE));
            startBlinkLoop();
        }, 480L));
    }

    private void applySleepTransition(int token) {
        stopBlinkLoop();
        stopBreathing();
        animateAmbianceSleep();
        avatar.animate().cancel();
        avatar.setAlpha(1f);
        avatar.setImageResource(resolver.resolve(RES_SLEEP));
        avatar.post(() -> playAvd(avatar.getDrawable(), () -> {
            if (token != transitionToken) return;
            transitionInFlight = false;
            lastEnabled = false;
            targetEnabled = false;
            avatar.setImageResource(com.fadcam.R.drawable.toggle_off);
            startBreathing();
            showZzz(true);
        }, 480L));
    }

    private void applySettled(boolean enabled) {
        if (enabled) {
            stopBlinkLoop();
            stopBreathing();
            avatar.setAlpha(1f);
            animateAmbianceWake();
            if (zzzGroup != null) {
                zzzGroup.setVisibility(View.GONE);
                resetZ();
            }
            avatar.setImageResource(resolver.resolve(RES_IDLE));
            startBlinkLoop();
        } else {
            stopBlinkLoop();
            animateAmbianceSleep();
            avatar.setImageResource(com.fadcam.R.drawable.toggle_off);
            startBreathing();
            showZzz(false);
        }
    }

    private void playAvd(@Nullable Drawable drawable, Runnable onEnd, long fallbackMs) {
        if (drawable instanceof Animatable2) {
            Animatable2 anim = (Animatable2) drawable;
            anim.clearAnimationCallbacks();
            anim.registerAnimationCallback(new Animatable2.AnimationCallback() {
                @Override
                public void onAnimationEnd(Drawable ignored) {
                    onEnd.run();
                }
            });
            anim.start();
        } else if (drawable instanceof Animatable) {
            ((Animatable) drawable).start();
            handler.postDelayed(onEnd, fallbackMs);
        } else {
            onEnd.run();
        }
    }

    private void animateAmbianceWake() {
        if (twinkleAnimator != null) {
            twinkleAnimator.cancel();
            twinkleAnimator = null;
        }
        if (sleepAmbiance != null) {
            sleepAmbiance.animate().cancel();
            sleepAmbiance.animate().alpha(0f).scaleX(0.75f).scaleY(0.75f)
                    .setDuration(280)
                    .setInterpolator(new AccelerateInterpolator())
                    .start();
        }
        if (wakeSun != null) {
            wakeSun.animate().cancel();
            wakeSun.setAlpha(0f);
            wakeSun.setScaleX(0.2f);
            wakeSun.setScaleY(0.2f);
            wakeSun.setRotation(-30f);
            wakeSun.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0f)
                    .setDuration(520)
                    .setInterpolator(new OvershootInterpolator(1.5f))
                    .start();
        }
    }

    private void animateAmbianceSleep() {
        if (wakeSun != null && wakeSun.getAlpha() > 0.02f) {
            wakeSun.animate().cancel();
            wakeSun.animate().alpha(0f).scaleX(0.4f).scaleY(0.4f).rotation(20f)
                    .setDuration(220)
                    .setInterpolator(new AccelerateInterpolator())
                    .start();
        }
        if (sleepAmbiance == null) return;
        sleepAmbiance.animate().cancel();
        if (sleepAmbiance.getAlpha() < 0.1f) {
            sleepAmbiance.setScaleX(0.8f);
            sleepAmbiance.setScaleY(0.8f);
            sleepAmbiance.animate().alpha(0.55f).scaleX(1f).scaleY(1f)
                    .setDuration(380)
                    .setInterpolator(new DecelerateInterpolator(1.2f))
                    .withEndAction(() -> {
                        if (sleepAmbiance.getAlpha() < 0.1f) return;
                        if (twinkleAnimator != null) twinkleAnimator.cancel();
                        twinkleAnimator = ObjectAnimator.ofFloat(sleepAmbiance, "alpha", 0.55f, 1f);
                        twinkleAnimator.setDuration(3500);
                        twinkleAnimator.setRepeatCount(ValueAnimator.INFINITE);
                        twinkleAnimator.setRepeatMode(ValueAnimator.REVERSE);
                        twinkleAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
                        twinkleAnimator.start();
                    }).start();
        } else {
            sleepAmbiance.setScaleX(1f);
            sleepAmbiance.setScaleY(1f);
            if (twinkleAnimator != null) twinkleAnimator.cancel();
            twinkleAnimator = ObjectAnimator.ofFloat(sleepAmbiance, "alpha", 0.55f, 1f);
            twinkleAnimator.setDuration(3500);
            twinkleAnimator.setRepeatCount(ValueAnimator.INFINITE);
            twinkleAnimator.setRepeatMode(ValueAnimator.REVERSE);
            twinkleAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
            twinkleAnimator.start();
        }
    }

    private void startBlinkLoop() {
        stopBlinkLoop();
        scheduleNextBlink(2500 + random.nextInt(2000));
    }

    private void scheduleNextBlink(long delayMs) {
        blinkRunnable = () -> {
            if (!avatar.isAttachedToWindow() || !lastEnabled || transitionInFlight) return;
            avatar.setImageResource(resolver.resolve(RES_BLINK));
            playAvd(avatar.getDrawable(), () -> {
                if (!avatar.isAttachedToWindow() || !lastEnabled || transitionInFlight) return;
                avatar.setImageResource(resolver.resolve(RES_IDLE));
                scheduleNextBlink(3000 + random.nextInt(2500));
            }, 260L);
        };
        handler.postDelayed(blinkRunnable, delayMs);
    }

    private void stopBlinkLoop() {
        if (blinkRunnable != null) {
            handler.removeCallbacks(blinkRunnable);
            blinkRunnable = null;
        }
        Drawable d = avatar.getDrawable();
        if (d instanceof Animatable2) {
            ((Animatable2) d).clearAnimationCallbacks();
            ((Animatable2) d).stop();
        } else if (d instanceof Animatable) {
            ((Animatable) d).stop();
        }
    }

    private void startBreathing() {
        if (breathingAnimator != null) breathingAnimator.cancel();
        breathingAnimator = ValueAnimator.ofFloat(0f, 1f);
        breathingAnimator.setDuration(2600);
        breathingAnimator.setRepeatCount(ValueAnimator.INFINITE);
        breathingAnimator.setRepeatMode(ValueAnimator.REVERSE);
        breathingAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        breathingAnimator.addUpdateListener(a -> {
            if (!avatar.isAttachedToWindow()) return;
            float t = (float) a.getAnimatedValue();
            avatar.setAlpha(0.62f + 0.30f * t);
            float scale = 0.96f + 0.04f * t;
            avatar.setScaleX(scale);
            avatar.setScaleY(scale);
        });
        breathingAnimator.start();

        if (floatAnimator != null) floatAnimator.cancel();
        floatAnimator = ObjectAnimator.ofFloat(avatar, "translationY", 0f, -9f);
        floatAnimator.setDuration(3400);
        floatAnimator.setRepeatCount(ValueAnimator.INFINITE);
        floatAnimator.setRepeatMode(ValueAnimator.REVERSE);
        floatAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        floatAnimator.start();
    }

    private void stopBreathing() {
        if (breathingAnimator != null) {
            breathingAnimator.cancel();
            breathingAnimator = null;
        }
        if (floatAnimator != null) {
            floatAnimator.cancel();
            floatAnimator = null;
        }
        avatar.setAlpha(1f);
        avatar.setScaleX(1f);
        avatar.setScaleY(1f);
        avatar.setTranslationY(0f);
    }

    private void showZzz(boolean animate) {
        if (zzzGroup == null) return;
        stopFloatingZ();
        if (animate) {
            resetZ();
            View[] zs = {z1, z2, z3};
            for (View z : zs) {
                if (z == null) continue;
                z.setAlpha(0f);
                z.setScaleX(0.1f);
                z.setScaleY(0.1f);
                z.setTranslationY(8f);
            }
            zzzGroup.setVisibility(View.VISIBLE);
            long delay = 130;
            for (View z : zs) {
                if (z == null) continue;
                z.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setStartDelay(delay).setDuration(290)
                        .setInterpolator(new OvershootInterpolator(2.5f)).start();
                delay += 115;
            }
            zzzGroup.postDelayed(this::startFloatingZ, 700);
        } else {
            zzzGroup.setVisibility(View.VISIBLE);
            resetZ();
            startFloatingZ();
        }
    }

    private void resetZ() {
        for (View z : new View[]{z1, z2, z3}) {
            if (z == null) continue;
            z.setAlpha(1f);
            z.setScaleX(1f);
            z.setScaleY(1f);
            z.setTranslationY(0f);
        }
    }

    private void startFloatingZ() {
        stopFloatingZ();
        View[] zs = {z1, z2, z3};
        long[] durations = {1600, 1900, 2200};
        float[] amps = {5f, 6f, 7f};
        for (int i = 0; i < zs.length; i++) {
            if (zs[i] == null) continue;
            ObjectAnimator anim = ObjectAnimator.ofFloat(zs[i], "translationY", 0f, -amps[i]);
            anim.setDuration(durations[i]);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setRepeatMode(ValueAnimator.REVERSE);
            anim.setInterpolator(new AccelerateDecelerateInterpolator());
            anim.start();
            floatingZAnims.add(anim);
        }
    }

    private void stopFloatingZ() {
        for (ObjectAnimator anim : floatingZAnims) anim.cancel();
        floatingZAnims.clear();
    }
}
