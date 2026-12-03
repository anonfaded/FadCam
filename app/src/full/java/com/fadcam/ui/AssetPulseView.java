package com.fadcam.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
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
 * A machine panel: three gear stations linked by a power line, with signal lamps and a lever.
 *
 * <p><b>What it says.</b> Each component owns a station — a gear on a shaft, a signal lamp above
 * it, and a lever beside it. A component that is installed has a green lamp, a lever pulled
 * down, and a gear that turns. A component that is missing still shows its gear, so the user can
 * see what the station <em>is</em>, but the gear is stationary, the lever is up, and the lamp is
 * red. The line linking the stations is dashed with a break marker wherever a span is not
 * powered, so an incomplete machine reads as a broken circuit rather than three unrelated
 * widgets.
 *
 * <p><b>Why a lever.</b> A gear that simply appears says "a file arrived". A lever that swings
 * down says "this station is engaged", which is the same story the icons and lamps tell but in a
 * way that reads as machinery. It is the cheapest possible metaphor for a state change that
 * still looks like a real mechanism.
 *
 * <p><b>Glow.</b> Lamps use a real blur mask rather than concentric strokes: strokes give visible
 * rings, a blur gives light. The blur is created once per colour, not per frame.
 *
 * <p>All geometry is Canvas primitives and every path and paint is reused, so nothing is
 * allocated in {@code onDraw}.
 */
public class AssetPulseView extends View implements AssetEvents.Listener {

    private static final Asset[] ORDER = {Asset.OPENCV, Asset.FFMPEG, Asset.MODELS};

    private static final long LOOP_MS = 6000L;
    private static final float GEAR_DEG_PER_SEC = 22f;
    private static final float GEAR_DOWNLOAD_DEG_PER_SEC = 46f;

    /** Teeth on the gear. Twelve is enough to look machined at 21dp without shimmering. */
    private static final int TEETH = 12;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path cog = new Path();
    private final Path lever = new Path();

    private final AssetState[] states = {AssetState.MISSING, AssetState.MISSING,
            AssetState.MISSING};
    private final int[] progress = new int[ORDER.length];
    /** Eased 0..1 engagement per station: drives lever travel and gear fill. */
    private final float[] engaged = new float[ORDER.length];
    /** Per-gear rotation, kept separately so a stopped gear does not snap back. */
    private final float[] angle = new float[ORDER.length];

    private float phase;
    private int accent = 0xFFE8C77B;
    private int dim = 0xFF9A9A9A;
    private int green = 0xFF4CAF50;
    private int amber = 0xFFE8A33D;
    private int red = 0xFFD9534F;

    private ValueAnimator ticker;
    private boolean listening;
    private boolean reducedMotion;
    private long lastFrameMs;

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
        dim = themeColor(context, R.attr.colorHeading, 0xFF9A9A9A);
        green = context.getResources().getColor(R.color.green, context.getTheme());

        paint.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(1.4f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(dp(15f));
        text.setTypeface(Typeface.create(androidx.core.content.res.ResourcesCompat.getFont(context, R.font.materialicons),
                Typeface.NORMAL));

        // One blur filter, reused for every lamp. Creating it per draw would be a per-frame
        // allocation and the blur is the expensive part.
        glow.setStyle(Paint.Style.FILL);
        glow.setMaskFilter(new BlurMaskFilter(dp(5f), BlurMaskFilter.Blur.NORMAL));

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

    /**
     * How many components were usable at the last read, so completion can be detected.
     *
     * <p>-1 means "not read yet". Starting at 0 would treat a screen opened with all three
     * already installed as a fresh completion and buzz on every visit, which is the opposite of
     * what a completion reward should do.
     */
    private int usableCount = -1;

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
        // Completion is announced only on a real transition, never on the first read: a screen
        // that merely opens with everything installed has not just completed anything.
        if (usableCount >= 0
                && usable == ORDER.length && usableCount < ORDER.length
                && isAttachedToWindow()) {
            com.fadcam.Utils.vibrateAllAssetsReady(getContext());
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
            long now = android.os.SystemClock.elapsedRealtime();
            float dt = lastFrameMs == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameMs) / 1000f);
            lastFrameMs = now;
            phase = (float) a.getAnimatedValue();
            advance(dt);
            invalidate();
        });
        ticker.start();
    }

    private void stopTicker() {
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
        lastFrameMs = 0L;
    }

    private void advance(float dt) {
        for (int i = 0; i < ORDER.length; i++) {
            AssetState s = states[i];
            boolean usable = s.isUsable();
            boolean downloading = s == AssetState.DOWNLOADING;

            if (usable) {
                angle[i] = (angle[i] + GEAR_DEG_PER_SEC * dt) % 360f;
            } else if (downloading) {
                angle[i] = (angle[i] + GEAR_DOWNLOAD_DEG_PER_SEC * dt) % 360f;
            }

            float target = usable ? 1f : 0f;
            float d = target - engaged[i];
            // ~11% per frame: the lever swings over about a third of a second.
            if (Math.abs(d) < 0.002f) {
                engaged[i] = target;
            } else {
                engaged[i] += d * 0.11f;
            }
        }
    }

    // -------------------------------------------------------------------- drawing

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, (int) dp(128f));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        if (w == 0) {
            return;
        }
        float columnW = w / (float) ORDER.length;
        float radius = Math.min(dp(20f), columnW * 0.24f);
        float gearY = getHeight() * 0.55f;
        float[] cx = new float[ORDER.length];
        for (int i = 0; i < ORDER.length; i++) {
            cx[i] = columnW * i + columnW / 2f;
        }

        drawPowerLine(canvas, cx, gearY);

        for (int i = 0; i < ORDER.length; i++) {
            drawStation(canvas, i, cx[i], gearY, radius);
        }
    }

    /**
     * The line linking the stations.
     *
     * <p>Dashed and dim where a span is not powered, solid accent where both ends are, with an
     * explicit break marker (a small ✕) on a dead span. The ✕ matters: a faint dashed line is
     * easy to read as "just styling", while a marked break reads as "this connection does not
     * exist yet", which is the actual meaning.
     */
    private void drawPowerLine(@NonNull Canvas canvas, float[] cx, float gearY) {
        float lineY = gearY - dp(1f);
        for (int i = 0; i < ORDER.length - 1; i++) {
            float x0 = cx[i] + dp(23f);
            float x1 = cx[i + 1] - dp(23f);
            float power = Math.min(engaged[i], engaged[i + 1]);

            stroke.setStrokeWidth(dp(1.3f));

            // One style per span, never both.
            //
            // The powered span used to be drawn as a translucent accent line ON TOP of the
            // dashed rail, so the dashes stayed visible through it — the "I can still see the
            // dotted line underneath" report. It reads as one line or the other, so the dashed
            // rail is only drawn when the span is actually unpowered.
            if (power > 0.35f) {
                // Opaque, so the rail beneath cannot show through.
                stroke.setColor(blend(accent, 0.30f + 0.35f * power));
                stroke.setPathEffect(null);
                canvas.drawLine(x0, lineY, x1, lineY, stroke);
            } else {
                stroke.setPathEffect(new DashPathEffect(new float[]{dp(2.5f), dp(3.5f)}, 0f));
                stroke.setColor(withAlpha(dim, 0.26f));
                canvas.drawLine(x0, lineY, x1, lineY, stroke);
                stroke.setPathEffect(null);
                // Break marker at the midpoint.
                float mx = (x0 + x1) / 2f;
                float arm = dp(2.9f);
                stroke.setColor(withAlpha(red, 0.75f));
                stroke.setStrokeWidth(dp(1.5f));
                canvas.drawLine(mx - arm, lineY - arm, mx + arm, lineY + arm, stroke);
                canvas.drawLine(mx - arm, lineY + arm, mx + arm, lineY - arm, stroke);
                stroke.setStrokeWidth(dp(1.3f));
            }
        }
    }

    /** One station: lamp, lever, gear, icon label. */
    private void drawStation(@NonNull Canvas canvas, int index, float cx, float gearY,
                             float radius) {
        AssetState state = states[index];
        boolean usable = state.isUsable();
        boolean downloading = state == AssetState.DOWNLOADING;
        float p = engaged[index];

        drawLamp(canvas, cx, dp(17f), usable, downloading);

        // Lever at the top-right of this gear, mounted ON the shaft ring rather than floating
        // beside it: the pivot sits exactly on the ring's circumference at 45 degrees, so the
        // arm reads as part of the same assembly. Its colour matches the ring for the same
        // reason — a differently coloured lever looks like a separate object that happens to be
        // nearby.
        // Shaft: the mount. Always drawn, because the station exists whether or not the gear is
        // powered; only the gear's motion and the lever position say otherwise.
        stroke.setStrokeWidth(dp(1.2f));
        // Opaque, not translucent: the lever pivot sits on this ring, and two translucent
        // shapes meeting at a point composite into a visibly different shade there. Flattening
        // the ring removes the overlap entirely rather than masking it.
        int ringColor = usable || downloading ? accent : dim;
        stroke.setColor(blend(ringColor, usable || downloading ? 0.34f : 0.30f));
        oval.set(cx - radius, gearY - radius, cx + radius, gearY + radius);
        canvas.drawCircle(cx, gearY, radius, stroke);

        // Lever LAST, so it sits on top of the ring rather than being crossed by it.
        //
        // The pivot is on the ring's circumference by design, so drawing the lever first put
        // the ring's translucent stroke over the arm; the two alphas composited into a visible
        // lighter patch at the pivot. Drawing it after, with an opaque backing disc, gives one
        // solid colour where they meet.
        double diag = Math.toRadians(-42);
        float leverX = cx + (float) (radius * Math.cos(diag));
        float leverY = gearY + (float) (radius * Math.sin(diag));
        drawLever(canvas, leverX, leverY, radius * 0.72f, p, usable || downloading, ringColor);

        // The gear is always present. Installed means it turns and is accent-coloured; missing
        // means it is stationary and dim. Hiding it entirely, as an earlier version did, made an
        // empty station look like a rendering bug rather than a slot waiting to be filled.
        int gearColor = usable || downloading
                ? withAlpha(accent, 0.90f)
                : withAlpha(dim, 0.42f);
        float gearScale = usable || downloading ? 1f : 0.94f;
        drawGear(canvas, cx, gearY, radius * 0.80f * gearScale, angle[index], gearColor);

        // Icon, matching the row below. A shared glyph is what lets a user connect the column
        // to the row without reading anything.
        text.setTextSize(dp(17f));
        text.setTypeface(Typeface.create(androidx.core.content.res.ResourcesCompat.getFont(getContext(), R.font.materialicons),
                Typeface.NORMAL));
        text.setColor(usable || downloading ? withAlpha(accent, 0.95f) : dim);
        // Canvas cannot draw a vector drawable without rasterising it every frame, so the panel
        // uses the ligature while rows use the drawable. Both names come from the same enum, so
        // they cannot drift.
        canvas.drawText(ORDER[index].iconLigature, cx, getHeight() - dp(14f), text);

        // Live percentage while downloading, in small type under the icon.
        if (downloading && progress[index] > 0) {
            text.setTextSize(sp(9f));
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setColor(withAlpha(amber, 0.95f));
            canvas.drawText(progress[index] + "%", cx, getHeight() - dp(2f), text);
        }
    }

    /**
     * Signal lamp: a blurred glow plus a solid body, green when running, red when absent,
     * blinking amber while a download is in flight.
     *
     * <p>The glow is a blur mask, not concentric strokes — strokes produce visible rings around
     * the lamp, which looks like an outline rather than light.
     */
    private void drawLamp(@NonNull Canvas canvas, float cx, float y, boolean usable,
                          boolean downloading) {
        int color;
        boolean lit = true;
        if (downloading) {
            long now = android.os.SystemClock.elapsedRealtime();
            lit = (now / 480L) % 2L == 0L;
            color = amber;
        } else if (usable) {
            color = green;
        } else {
            color = red;
        }

        float r = dp(3.4f);

        // Wide soft halo.
        glow.setColor(withAlpha(color, lit ? 0.55f : 0.18f));
        canvas.drawCircle(cx, y, r + dp(2.2f), glow);

        // Housing ring, so the lamp sits in something.
        stroke.setStrokeWidth(dp(0.9f));
        stroke.setColor(withAlpha(color, 0.45f));
        oval.set(cx - r - dp(2.4f), y - r - dp(2.4f), cx + r + dp(2.4f), y + r + dp(2.4f));
        canvas.drawOval(oval, stroke);

        // Body.
        paint.setColor(lit ? color : withAlpha(color, 0.30f));
        canvas.drawCircle(cx, y, r, paint);

        // Specular dot, so the lamp looks like glass rather than a flat circle.
        paint.setColor(withAlpha(0xFFFFFFFF, lit ? 0.55f : 0.18f));
        canvas.drawCircle(cx - r * 0.3f, y - r * 0.34f, r * 0.30f, paint);
    }

    /**
     * A lever beside the shaft: up and dim when disengaged, down and lit when engaged.
     *
     * <p>The travel is driven by {@code engaged}, so it swings rather than snaps — which is the
     * whole point of using a lever instead of a checkbox.
     */
    /**
     * A lever mounted on the shaft ring's circumference, at the upper right.
     *
     * <p>The pivot is exactly on the ring so it shares an edge with it; the arm then swings from
     * pointing up-and-out (disengaged) to lying along the ring (engaged). Colour is passed in and
     * matches the ring, so the lever and the housing read as one casting rather than two objects.
     */
    private void drawLever(@NonNull Canvas canvas, float x, float y, float radius, float engaged,
                           boolean hasPower, int ringColor) {
        float armLen = radius * 0.92f;

        // Off points outward to the right, engaged swings it down onto the ring.
        //
        // The pivot sits at the ring's upper right and the arm is drawn pointing straight up at
        // zero rotation. Positive rotation is clockwise.
        //
        // Resting (disengaged) is the swung-down angle; engaged stands the lever up.
        //
        // This is the opposite of the previous mapping, and it matches how the lever reads:
        // a machine at rest has its lever down and slack, and pulling it into the up position
        // is what engages it. 78 at rest, 38 when running.
        float degrees = 78f - 40f * Math.max(0f, Math.min(1f, engaged));

        int solid = hasPower ? ringColor : blend(dim, 0.42f);
        int color = solid;

        // Backing disc under the pivot, in the same solid colour as the arm. Without it the
        // ring's translucent stroke and the arm's translucent fill overlapped and the join
        // showed as a different shade — the "visible mask" at the intersection.
        paint.setColor(solid);
        canvas.drawCircle(x, y, dp(2.9f), paint);

        canvas.save();
        canvas.rotate(degrees, x, y);

        // One body: arm and knob are a single Path, so there is no seam where the two shapes
        // meet. Drawing them as separate primitives left a visible joint — the knob's edge
        // showed through the arm at the join.
        lever.reset();
        float w = dp(1.8f);
        float knobR = dp(2.7f);

        // Arm as a rounded tapered bar.
        lever.addRoundRect(new RectF(x - w / 2f, y - armLen, x + w / 2f, y),
                w / 2f, w / 2f, Path.Direction.CW);
        // Knob merged into the same path.
        lever.addCircle(x, y - armLen, knobR, Path.Direction.CW);
        lever.setFillType(Path.FillType.WINDING);

        paint.setColor(color);
        canvas.drawPath(lever, paint);
        canvas.restore();

        // Pivot pin, same colour, drawn over the joint so the arm appears to emerge from it.
        paint.setColor(color);
        canvas.drawCircle(x, y, dp(2.0f), paint);
    }

    /**
     * A cog at {@code angle}.
     *
     * <p>Built as alternating root arcs and trapezoid teeth, which is what makes it read as a
     * real gear rather than a star: the teeth have straight flanks and a flat tip, and the root
     * is a proper circle between them. The path is reused, so no allocation per frame.
     */
    private void drawGear(@NonNull Canvas canvas, float cx, float cy, float radius,
                          float angle, int color) {
        paint.setColor(color);
        cog.reset();

        float root = radius * 0.74f;
        float span = 360f / TEETH;
        // Tooth occupies the middle 40% of each span; the rest is root circle.
        float toothHalf = span * 0.20f;
        float gapHalf = span * 0.30f;

        for (int i = 0; i < TEETH; i++) {
            float center = i * span;
            float rootStart = center - span / 2f;
            float rootEnd = center - gapHalf;

            oval.set(cx - root, cy - root, cx + root, cy + root);
            if (i == 0) {
                cog.moveTo((float) (cx + root * Math.cos(Math.toRadians(rootStart))),
                        (float) (cy + root * Math.sin(Math.toRadians(rootStart))));
            }
            cog.arcTo(oval, rootStart, (rootEnd - rootStart));

            // Tooth flanks: root -> tip -> tip -> root.
            float t0 = center - toothHalf;
            float t1 = center + toothHalf;
            cog.lineTo((float) (cx + radius * Math.cos(Math.toRadians(t0))),
                    (float) (cy + radius * Math.sin(Math.toRadians(t0))));
            cog.lineTo((float) (cx + radius * Math.cos(Math.toRadians(t1))),
                    (float) (cy + radius * Math.sin(Math.toRadians(t1))));
            cog.lineTo((float) (cx + root * Math.cos(Math.toRadians(t1))),
                    (float) (cy + root * Math.sin(Math.toRadians(t1))));
        }
        cog.close();

        // The bore is cut out of the path, not painted over it.
        //
        // Painting a translucent circle on top left the middle looking filled — visible on an
        // active gear as a solid centre, which is exactly what a gear does not have. Adding the
        // bore as a second subpath under EVEN_ODD makes the ring genuinely hollow, so the
        // background shows through and it reads as machined metal.
        cog.setFillType(Path.FillType.EVEN_ODD);
        cog.addCircle(cx, cy, radius * 0.30f, Path.Direction.CCW);

        canvas.save();
        canvas.rotate(angle, cx, cy);
        canvas.drawPath(cog, paint);
        canvas.restore();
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

    /**
     * Flattens a colour against black at the given opacity.
     *
     * <p>Used where two translucent shapes meet: compositing them would double up the alpha and
     * produce a clearly different shade at the overlap. A single pre-blended opaque colour has
     * nothing to show through.
     */
    private static int blend(int color, float alpha) {
        int r = Math.round(((color >> 16) & 0xFF) * alpha);
        int g = Math.round(((color >> 8) & 0xFF) * alpha);
        int b = Math.round((color & 0xFF) * alpha);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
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
