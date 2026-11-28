package com.fadcam.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.assets.Asset;
import com.fadcam.assets.AssetEvents;
import com.fadcam.assets.AssetState;

/**
 * Ambient status field for the three downloadable components.
 *
 * <p><b>Design.</b> Each component is an orb. The orb's own geometry encodes its state, and a
 * continuous field of motion surrounds a working one:
 * <ul>
 *   <li><b>Missing</b> — a dashed hairline ring and a dim glyph, rotating slowly. Dashed and
 *       turning reads as "not yet a solid thing"; it is never confusable with an error.
 *   <li><b>Downloading</b> — a solid arc that fills with the real percentage, plus concentric
 *       ripples expanding outward on a stagger. The ripples are not decoration: they are the
 *       recognised visual for "work in progress", and having three of them offset in phase
 *       gives the row a lazy, continuous heartbeat rather than a single spinner ticking.
 *   <li><b>Ready</b> — a solid disc with a counter-rotating double ring and one slow breathing
 *       halo. Idle but alive, which is what "installed" should look like.
 * </ul>
 *
 * <p><b>Nothing is a travelling dot.</b> An earlier version animated a packet along the
 * connectors; it read as a progress bar for a bus that does not exist, so it was removed. The
 * connectors are now static rails whose brightness alone reflects how powered the span is.
 *
 * <p><b>It never stops while visible.</b> Missing and ready orbs keep their own slow rotation
 * and breathing, so the screen is alive even at rest and the difference between states is
 * motion *character*, not motion *presence*. Only download ripples move quickly. The loop is a
 * single long-cycle animator; per-orb phase offsets come from the orb index, so the three never
 * pulse in lockstep. Animating stops when the view is detached or hidden.
 *
 * <p>Every frame is derived from live {@link AssetState} plus real download percentages, so the
 * field is a truthful readout, not a decoration timed to a script.
 */
public class AssetPulseView extends View implements AssetEvents.Listener {

    private static final Asset[] ORDER = {Asset.OPENCV, Asset.FFMPEG, Asset.MODELS};
    private static final String[] GLYPH = {"directions_walk", "movie", "center_focus_strong"};
    private static final int[] LABEL = {
            R.string.assets_pulse_opencv,
            R.string.assets_pulse_ffmpeg,
            R.string.assets_pulse_models,
    };

    /** Long enough that nothing visibly loops, short enough to stay responsive. */
    private static final long LOOP_MS = 5200L;
    /** One full orbit of the installed-state arcs. */
    private static final long ORBIT_PERIOD_MS = 7000L;
    /** Length of the one-shot flare when the third component completes the set. */
    private static final long IGNITION_MS = 1200L;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint railPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF arcBounds = new RectF();

    private final AssetState[] states = {AssetState.MISSING, AssetState.MISSING,
            AssetState.MISSING};
    private final int[] progress = new int[ORDER.length];
    private final float[] presence = new float[ORDER.length];

    /** Master 0..1 phase for the whole loop. */
    private float t;
    /**
     * Separate 0..1 phase for the installed-state orbit, running far slower than {@link #t}.
     *
     * <p>A quarter of the master phase would wrap at 90 degrees and visibly jump once per
     * loop. The orbit therefore accumulates its own continuous angle, so it can be as slow as
     * it needs to be without a seam.
     */
    private float orbitAngle;

    private int accent = 0xFFE8C77B;
    private int dim = 0xFF9A9A9A;
    private int green = 0xFF4CAF50;

    /**
     * Count of usable components, 0..3. Recomputed on every state read.
     *
     * <p>This exists so the field can reward completing the set: at 3 of 3 the three orbs are
     * connected into one lit core instead of three separate ones. That payoff is the reason to
     * install the third component rather than stopping at two, which is exactly the curiosity
     * gap this view is meant to close.
     */
    private int usableCount;

    /** Wall-clock time the third component became available, or 0. Drives the one-shot flare. */
    private long ignitedAt;

    private ValueAnimator ticker;
    private boolean listening;
    private boolean reducedMotion;

    public AssetPulseView(@NonNull Context context) {
        this(context, null);
    }

    public AssetPulseView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AssetPulseView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init(context);
    }

    private void init(@NonNull Context context) {
        accent = themeColor(context, R.attr.homeRailAccent, 0xFFE8C77B);
        green = context.getResources().getColor(R.color.green, context.getTheme());
        dim = themeColor(context, R.attr.colorHeading, 0xFF9A9A9A);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(1.6f));
        ringPaint.setStrokeCap(Paint.Cap.ROUND);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(dp(2.6f));
        arcPaint.setStrokeCap(Paint.Cap.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        glyphPaint.setTypeface(Typeface.create(
                context.getResources().getFont(R.font.materialicons), Typeface.NORMAL));
        glyphPaint.setTextAlign(Paint.Align.CENTER);
        glyphPaint.setTextSize(dp(19f));

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(sp(10.5f));

        railPaint.setStyle(Paint.Style.STROKE);
        railPaint.setStrokeWidth(dp(1.2f));

        ripplePaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStrokeWidth(dp(1.2f));

        haloPaint.setStyle(Paint.Style.FILL);

        reducedMotion = isReducedMotion(context);
    }

    // ------------------------------------------------------------------- wiring

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!listening) {
            AssetEvents.register(this);
            listening = true;
        }
        readState();
        startTicker();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopTicker();
        if (listening) {
            AssetEvents.unregister(this);
            listening = false;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) {
            readState();
            startTicker();
        } else {
            stopTicker();
        }
    }

    @Override
    public void onAssetChanged(@NonNull Asset asset) {
        readState();
    }

    @Override
    public void onAssetProgress(@NonNull Asset asset, int percent) {
        for (int i = 0; i < ORDER.length; i++) {
            if (ORDER[i] == asset) {
                progress[i] = percent;
                invalidate();
                return;
            }
        }
    }

    private void readState() {
        com.fadcam.assets.AssetRegistry registry =
                com.fadcam.assets.AssetRegistry.get(getContext());
        int usable = 0;
        for (int i = 0; i < ORDER.length; i++) {
            AssetState s = registry.state(ORDER[i]);
            states[i] = s;
            if (s.isUsable()) {
                usable++;
            }
            if (s != AssetState.DOWNLOADING) {
                progress[i] = 0;
            }
        }
        // Stamp the moment the set completed, so the flare fires once and then fades.
        if (usable == ORDER.length && usableCount < ORDER.length) {
            ignitedAt = android.os.SystemClock.elapsedRealtime();
        } else if (usable < ORDER.length) {
            ignitedAt = 0L;
        }
        usableCount = usable;
        invalidate();
    }

    // ------------------------------------------------------------------ animation

    private void startTicker() {
        if (reducedMotion || ticker != null) {
            return;
        }
        ticker = ValueAnimator.ofFloat(0f, 1f);
        ticker.setDuration(LOOP_MS);
        ticker.setRepeatCount(ValueAnimator.INFINITE);
        ticker.setInterpolator(new LinearInterpolator());
        ticker.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            // Derived from wall clock, not from a per-frame step: a per-frame increment
            // would turn twice as fast on a 120 Hz panel. ~7 s per revolution is a visible,
            // calm drift — slow enough not to read as a loading spinner, quick enough that
            // the eye registers the motion without waiting for it.
            orbitAngle = (android.os.SystemClock.elapsedRealtime() % ORBIT_PERIOD_MS)
                    * 360f / ORBIT_PERIOD_MS;
            stepPresence();
            invalidate();
        });
        ticker.start();
    }

    private void stopTicker() {
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
    }

    /**
     * Presence eases toward 1 for a usable asset and 0 otherwise, so installing grows the orb
     * in and deleting drains it out — the same transition, because they are the same event.
     */
    private void stepPresence() {
        for (int i = 0; i < ORDER.length; i++) {
            float target = states[i].isUsable() ? 1f : 0f;
            float d = target - presence[i];
            presence[i] = Math.abs(d) < 0.002f ? target : presence[i] + d * 0.08f;
        }
    }

    // -------------------------------------------------------------------- drawing

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, (int) dp(118f));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        if (w == 0) {
            return;
        }
        int h = getHeight();
        float cx = w / 2f;
        float orbRadius = Math.min(dp(25f), w / 9.5f);

        float spacing = Math.min(dp(96f), (w - dp(56f)) / 2f);
        float baseY = h * 0.44f;
        float[] xs = {cx - spacing, cx, cx + spacing};
        float[] ys = {baseY + dp(4f), baseY, baseY + dp(4f)};

        drawRails(canvas, xs, ys);

        // Ignition: when all three are present the three orbs read as one powered core, and a
        // single flare runs once at the moment the set completed. Nothing else in the app
        // rewards completing all three, so this is the hook.
        if (usableCount == ORDER.length) {
            drawIgnition(canvas, cx, baseY, spacing);
        }

        for (int i = 0; i < ORDER.length; i++) {
            drawOrb(canvas, i, xs[i], ys[i], orbRadius);
        }
    }

    /**
     * The completed-set state: a wide soft core behind all three orbs, plus a one-shot flare
     * that expands and fades over ~1.2s when the third component arrives.
     *
     * <p>Deliberately behind the orbs and very low alpha. This is a reward, not a warning: it
     * should be discovered rather than noticed, and it must not compete with the orbs' own
     * state information.
     */
    private void drawIgnition(@NonNull Canvas canvas, float cx, float centerY, float spacing) {
        // Steady core: one band spanning the whole row, brightest in the middle.
        float halfWidth = spacing + dp(26f);
        haloPaint.setColor(withAlpha(accent, 0.055f));
        canvas.drawRoundRect(cx - halfWidth, centerY - dp(38f),
                cx + halfWidth, centerY + dp(38f), dp(28f), dp(28f), haloPaint);

        if (ignitedAt == 0L) {
            return;
        }
        long age = android.os.SystemClock.elapsedRealtime() - ignitedAt;
        if (age > IGNITION_MS) {
            ignitedAt = 0L;
            return;
        }
        float k = age / (float) IGNITION_MS;

        // Two rings expanding outward from the centre, staggered, fading as they go.
        for (int i = 0; i < 2; i++) {
            float rk = (k + i * 0.35f);
            if (rk > 1f) {
                continue;
            }
            float r = dp(20f) + rk * dp(120f);
            ripplePaint.setColor(withAlpha(accent, (1f - rk) * 0.30f));
            canvas.drawCircle(cx, centerY, r, ripplePaint);
        }

        // A bright wash that peaks immediately and settles.
        float peak = Math.max(0f, 1f - k * 2.2f);
        if (peak > 0.01f) {
            haloPaint.setColor(withAlpha(accent, 0.20f * peak));
            canvas.drawRoundRect(cx - halfWidth, centerY - dp(34f),
                    cx + halfWidth, centerY + dp(34f), dp(24f), dp(24f), haloPaint);
        }
    }

    /**
     * Static rails. Their brightness is the only thing that changes, so the connectors read as
     * wiring that is powered or not — not as a channel something travels along.
     */
    private void drawRails(@NonNull Canvas canvas, float[] xs, float[] ys) {
        for (int i = 0; i < ORDER.length - 1; i++) {
            float power = Math.min(presence[i], presence[i + 1]);

            // Unpowered: a faint dashed rail, the same language as an unpowered orb.
            railPaint.setPathEffect(new DashPathEffect(new float[]{dp(2.5f), dp(3.5f)}, 0f));
            railPaint.setColor(withAlpha(dim, 0.20f));
            canvas.drawLine(xs[i], ys[i], xs[i + 1], ys[i + 1], railPaint);
            railPaint.setPathEffect(null);

            // A break marker where the span is not powered. A gap in a dashed line is easy to
            // misread as "just a faint line"; an explicit stop says the circuit is broken here,
            // which is exactly what "one end is missing" means.
            if (power < 0.5f) {
                float mx = (xs[i] + xs[i + 1]) / 2f;
                float my = (ys[i] + ys[i + 1]) / 2f;
                float arm = dp(3.2f);
                railPaint.setColor(withAlpha(dim, 0.55f));
                railPaint.setStrokeWidth(dp(1.4f));
                canvas.drawLine(mx - arm, my - arm, mx + arm, my + arm, railPaint);
                canvas.drawLine(mx - arm, my + arm, mx + arm, my - arm, railPaint);
                railPaint.setStrokeWidth(dp(1.2f));
            }

            // Powered span, drawn from the midpoint outward so it grows symmetrically as the
            // second orb arrives instead of sweeping from one side.
            if (power > 0.02f) {
                float mx = (xs[i] + xs[i + 1]) / 2f;
                float my = (ys[i] + ys[i + 1]) / 2f;
                railPaint.setColor(withAlpha(accent, 0.28f + 0.34f * power));
                canvas.drawLine(mx + (xs[i] - mx) * power, my + (ys[i] - my) * power,
                        mx + (xs[i + 1] - mx) * power, my + (ys[i + 1] - my) * power, railPaint);
            }
        }
    }

    private void drawOrb(@NonNull Canvas canvas, int index, float cx, float cy, float radius) {
        AssetState state = states[index];
        boolean downloading = state == AssetState.DOWNLOADING;
        boolean usable = state.isUsable();
        float p = presence[index];

        // Per-orb phase offset: the three never breathe or ripple together.
        float phase = (t + index * 0.33f) % 1f;

        if (downloading) {
            // Expanding ripples: three staggered, each growing and fading out. This is the
            // standard "work is happening" vocabulary and reads instantly.
            for (int k = 0; k < 3; k++) {
                float rp = (phase + k / 3f) % 1f;
                float rr = radius + rp * dp(20f);
                float alpha = (1f - rp) * 0.34f;
                if (alpha <= 0.01f) {
                    continue;
                }
                ripplePaint.setColor(withAlpha(accent, alpha));
                canvas.drawCircle(cx, cy, rr, ripplePaint);
            }
        } else if (usable) {
            // Installed: a steady halo. No pulsing — an installed component is not doing
            // anything, so it should not breathe at the user. The motion lives in the orbit
            // arcs below, which turn slowly and continuously.
            haloPaint.setColor(withAlpha(accent, 0.07f));
            canvas.drawCircle(cx, cy, radius + dp(6f), haloPaint);
        }

        // Body fill grows with presence, so install fills in and delete drains out.
        if (p > 0.02f) {
            fillPaint.setColor(withAlpha(accent, (downloading ? 0.10f : 0.14f) * p));
            canvas.drawCircle(cx, cy, radius, fillPaint);
        }

        // The ring itself.
        if (downloading || usable) {
            ringPaint.setColor(withAlpha(accent, 0.30f + 0.55f * Math.max(p, 0.5f)));
            canvas.drawCircle(cx, cy, radius, ringPaint);
        } else {
            // Missing: dashed, with the gaps drifting slowly around the ring. A slow drift
            // reads as latent/available rather than broken, and avoids looking like a spinner
            // competing with a real download. No full revolution: the offset travels about a
            // third of the circumference over one loop, then the loop is long enough that the
            // reset is not perceptible.
            float drift = phase * 14f;
            ringPaint.setColor(withAlpha(dim, 0.50f));
            ringPaint.setPathEffect(new DashPathEffect(new float[]{dp(3f), dp(3.5f)}, drift));
            canvas.drawCircle(cx, cy, radius, ringPaint);
            ringPaint.setPathEffect(null);
        }

        // Orbit for an installed, managed component.
        //
        // Two arcs on opposite sides, turning together. The speed is the key detail: at one
        // revolution per loop it read as a spinner and implied work still in progress. Running
        // at a quarter of the loop (~21s per revolution) it reads as slow drift — alive, but
        // unmistakably idle. A bundled component gets no orbit: nothing is being managed for
        // it, so there is nothing to track.
        if (usable && !downloading && !state.isBundled()) {
            arcBounds.set(cx - radius - dp(4.5f), cy - radius - dp(4.5f),
                    cx + radius + dp(4.5f), cy + radius + dp(4.5f));
            arcPaint.setColor(withAlpha(accent, 0.45f));
            canvas.drawArc(arcBounds, -90f + orbitAngle, 62f, false, arcPaint);
            canvas.drawArc(arcBounds, -90f + orbitAngle + 180f, 62f, false, arcPaint);
        }

        // Real percentage arc while downloading.
        if (downloading && progress[index] > 0) {
            arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
            arcPaint.setColor(accent);
            canvas.drawArc(arcBounds, -90f, 360f * (progress[index] / 100f), false, arcPaint);
        }

        // Glyph.
        glyphPaint.setColor(downloading || usable ? accent : withAlpha(dim, 0.80f));
        glyphPaint.setAlpha(Math.round(255 * (downloading ? 1f
                : (0.50f + 0.50f * Math.max(p, usable ? 1f : 0f)))));
        float baseline = cy - (glyphPaint.descent() + glyphPaint.ascent()) / 2f;
        canvas.drawText(GLYPH[index], cx, baseline, glyphPaint);

        // Label, and the live percentage where one exists.
        labelPaint.setColor(downloading || usable ? withAlpha(accent, 0.92f) : dim);
        String text = getContext().getString(LABEL[index]);
        if (downloading && progress[index] > 0) {
            text = text + "  " + progress[index] + "%";
        } else if (state.isBundled()) {
            // Same wording the row uses, so the field and the list never disagree.
            text = text + "  " + getContext().getString(R.string.assets_pulse_bundled);
        }
        canvas.drawText(text, cx, cy + radius + dp(16f), labelPaint);
    }

    // --------------------------------------------------------------------- utils

    private static int themeColor(@NonNull Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)) {
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
            if (value.resourceId != 0) {
                return context.getResources().getColor(value.resourceId, context.getTheme());
            }
        }
        return fallback;
    }

    /** Honours the system animator scale: 0 means the user disabled animations entirely. */
    private static boolean isReducedMotion(@NonNull Context context) {
        try {
            float scale = android.provider.Settings.Global.getFloat(
                    context.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale == 0f;
        } catch (Exception e) {
            return false;
        }
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
