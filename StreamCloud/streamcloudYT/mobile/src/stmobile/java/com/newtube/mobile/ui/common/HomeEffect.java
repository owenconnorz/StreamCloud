package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

/**
 * MEETUBE(issue #471): snow, sakura petals or stars drifting behind Home's cards, MeeTube's and
 * MeeTune's. It is a child of the page's {@link GlassSource}, which draws it straight to the window
 * and leaves it out of what the glass frosts: a frame of it redraws only itself, and the glass bars
 * keep their blurred layer instead of blurring again every frame. It runs only while Home shows and
 * the app is in front, never with the phone's animations off or in Battery saver's lite mode, at
 * 30 fps at most, and allocates nothing per frame.
 */
public final class HomeEffect extends View {
    public static final int OFF = 0;
    public static final int SNOW = 1;
    public static final int SAKURA = 2;
    public static final int STARS = 3;

    private static final String KEY = "home_effect";
    private static final String KEY_HOME_ONLY = "home_effect_home_only";
    /** Milliseconds between frames, by effect: 30 fps for snow and petals, 20 for the slow stars. Slow drift looks the same, for a fraction of the work. */
    private static final long[] GAP_MS = {0, 30, 30, 48};
    /** Particles on a phone's screen (400 x 850 dp), by effect; a tablet gets more, a small phone fewer. */
    private static final int[] COUNT = {0, 40, 18, 56};

    private final float mDp;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPetal = new Path();
    private final Random mRandom = new Random();
    private final Runnable mTick = this::invalidate;
    /**
     * Snow's three depths, drawn once into small sprites: far, a soft frost dot; middle, a six-armed
     * star; close, a branched crystal, frosted (a blurred halo, a see-through body, a bright core).
     * A frame then only draws a few dozen scaled sprites, never a blur.
     */
    @Nullable private Bitmap mDot;
    @Nullable private Bitmap mStar;
    @Nullable private Bitmap mCrystal;
    private boolean mSpritesLight;
    private final Matrix mMatrix = new Matrix();
    private final Paint mSpritePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private boolean mHome;
    /** The live sample in Settings: follows the pick as it changes, over two pretend cards. */
    private boolean mPreview;
    @Nullable private SharedPreferences.OnSharedPreferenceChangeListener mFollow;
    private int mEffect = OFF;
    private int mColor;
    private long mLast;
    private boolean mPaused;
    private float mClock;
    private int mCount;
    private float[] mX = new float[0];
    private float[] mY = new float[0];
    /** 0 far away (small, slow, faint) to 1 close (big, fast, bright). */
    private float[] mDepth = new float[0];
    private float[] mPhase = new float[0];

    public HomeEffect(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mDp = context.getResources().getDisplayMetrics().density;
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeWidth(0.8f * mDp);
        petal(mPetal);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            // Android 15+: a slow effect is fine with a low refresh rate; scrolling still asks for more.
            setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_LOW);
        }
    }

    /** A petal one unit tall: round at the stem, a softer point at the tip; convex, so cheap to fill. */
    private static Path petal(Path path) {
        path.moveTo(0f, -1f);
        path.cubicTo(0.62f, -0.82f, 0.7f, 0.45f, 0f, 1f);
        path.cubicTo(-0.7f, 0.45f, -0.62f, -0.82f, 0f, -1f);
        path.close();
        return path;
    }

    private static SharedPreferences prefs(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    public static int get(@NonNull Context context) {
        return prefs(context).getInt(KEY, OFF);
    }

    public static void set(@NonNull Context context, int effect) {
        prefs(context).edit().putInt(KEY, effect).apply();
    }

    private static final String KEY_HINT = "home_effect_hint_seen";
    /** The hint showed in this run: it stays until closed or the app restarts, then never again. */
    private static boolean sHintShown;

    /** The one-time card that points to the effects in Settings: not yet seen, and none picked. */
    public static boolean hintDue(@NonNull Context context) {
        return get(context) == OFF && (sHintShown || !prefs(context).getBoolean(KEY_HINT, false));
    }

    public static void hintShown(@NonNull Context context) {
        sHintShown = true;
        prefs(context).edit().putBoolean(KEY_HINT, true).apply();
    }

    public static void closeHint(@NonNull Context context) {
        sHintShown = false;
        prefs(context).edit().putBoolean(KEY_HINT, true).apply();
    }

    /** Only Home shows it (MeeTube's and MeeTune's), not every feed, You and search too. */
    public static boolean homeOnly(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_HOME_ONLY, false);
    }

    public static void setHomeOnly(@NonNull Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_HOME_ONLY, on).apply();
    }

    /** The live sample for Settings, a rounded page of the app's colour that shows the current pick. */
    @NonNull
    public static HomeEffect preview(@NonNull Context context) {
        HomeEffect view = new HomeEffect(context, null);
        view.mPreview = true;
        android.graphics.drawable.GradientDrawable page = new android.graphics.drawable.GradientDrawable();
        page.setCornerRadius(16 * view.mDp);
        page.setColor(androidx.core.content.ContextCompat.getColor(context,
                com.liskovsoft.smartyoutubetv2.tv.R.color.mobile_color_background));
        page.setStroke(Math.round(view.mDp), ThemeMode.isLight(context) ? 0x1F000000 : 0x26FFFFFF);
        view.setBackground(page);
        view.setClipToOutline(true);
        return view;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!mPreview) return;
        mFollow = (prefs, key) -> {
            if (KEY.equals(key)) setHome(true);
        };
        prefs(getContext()).registerOnSharedPreferenceChangeListener(mFollow);
        setHome(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mFollow != null) prefs(getContext()).unregisterOnSharedPreferenceChangeListener(mFollow);
        mFollow = null;
        removeCallbacks(mTick);
    }

    /** An effect is picked and allowed to move; MeeTune's cover glow rests meanwhile. */
    public static boolean running(@NonNull Context context) {
        return get(context) != OFF && BatterySaver.animationsEnabled(context);
    }

    /** The flake colour: white on the dark theme, a tone that shows on white in the light one. */
    public static int color(int effect, boolean light) {
        switch (effect) {
            case SAKURA: return light ? 0xFFEC8AA8 : 0xFFF7B5C8;
            case STARS: return light ? 0xFFD9A93A : 0xFFFFF3D6;
            default: return light ? 0xFF8FA8C2 : 0xFFFFFFFF;
        }
    }

    /**
     * Whether the page shows Home now; the activity calls it as its page changes and as it
     * comes back to the front (a new pick in Settings lands then).
     */
    public void setHome(boolean home) {
        mHome = home;
        int effect = home && BatterySaver.animationsEnabled(getContext()) ? get(getContext()) : OFF;
        mColor = color(effect, ThemeMode.isLight(getContext()));
        if (effect == SNOW) sprites(ThemeMode.isLight(getContext()));
        if (effect != mEffect) {
            mEffect = effect;
            seed();
        }
        mLast = 0;
        invalidate();
    }

    /** Snow falls now (SnowCap puts some on the brand pill). */
    public boolean isSnowing() {
        return mEffect == SNOW;
    }

    /**
     * Held still while the page is paused: under the opening player it redrew every 30 ms and
     * re-blurred the glass bar each time, on the render thread the player's open animation needs.
     */
    public void setPaused(boolean paused) {
        if (mPaused == paused) return;
        mPaused = paused;
        removeCallbacks(mTick);
        mLast = 0; // back from a pause: no jump
        if (!paused) invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        seed();
    }

    /** A fresh field spread over the whole page, so it never starts as one row falling in. */
    private void seed() {
        int w = getWidth();
        int h = getHeight();
        mCount = 0;
        if (mEffect == OFF || w == 0 || h == 0) return;
        float screens = (w / mDp) * (h / mDp) / (400f * 850f);
        // The sample keeps the real density (a little denser, or its few flakes look lost).
        int count = Math.round(COUNT[mEffect] * Math.max(mPreview ? 0.3f : 0.6f, Math.min(2f, screens)));
        if (mX.length < count) {
            mX = new float[count];
            mY = new float[count];
            mDepth = new float[count];
            mPhase = new float[count];
        }
        for (int i = 0; i < count; i++) spawn(i, mRandom.nextFloat() * h);
        mCount = count;
    }

    private void spawn(int i, float y) {
        mX[i] = mRandom.nextFloat() * getWidth();
        mY[i] = y;
        mDepth[i] = mRandom.nextFloat();
        mPhase[i] = mRandom.nextFloat() * 6.2832f;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (mCount > 0) drawField(canvas); // off, or not shown: no next frame either
        if (mPreview) drawCards(canvas);
    }

    /** Two cards a row on the sample's page, as the feed's would sit over the effect. */
    private void drawCards(Canvas canvas) {
        boolean light = ThemeMode.isLight(getContext());
        float gap = 18 * mDp;
        float card = (getWidth() - gap * 3) / 2f;
        float thumb = card * 9f / 16f;
        float line = 7 * mDp;
        int was = mPaint.getColor();
        for (float top = gap; top < getHeight(); top += thumb + 44 * mDp) {
            for (int c = 0; c < 2; c++) {
                float left = gap + c * (card + gap);
                mPaint.setColor(light ? 0xFFE2E2E8 : 0xFF2A2A2F);
                canvas.drawRoundRect(left, top, left + card, top + thumb, 10 * mDp, 10 * mDp, mPaint);
                mPaint.setColor(light ? 0xFFD3D3DA : 0xFF38383E);
                float y = top + thumb + 9 * mDp;
                canvas.drawRoundRect(left, y, left + card * 0.86f, y + line, line / 2, line / 2, mPaint);
                y += line + 6 * mDp;
                canvas.drawRoundRect(left, y, left + card * 0.5f, y + line, line / 2, line / 2, mPaint);
            }
        }
        mPaint.setColor(was);
    }

    private void drawField(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float dt = mLast == 0 || mPaused ? 0f : Math.min(now - mLast, 70) / 1000f; // back from a pause: no jump
        mLast = now;
        mClock += dt;
        int w = getWidth();
        int h = getHeight();
        float dp = mDp;
        mPaint.setColor(mColor);
        for (int i = 0; i < mCount; i++) {
            float d = mDepth[i];
            float phase = mPhase[i];
            if (mEffect == SNOW && mCrystal != null) {
                // Far (d < 0.4) small soft dots, middle stars, close (d >= 0.75) big crystals.
                float r = (d < 0.4f ? 1.6f + 6f * d : d < 0.75f ? 3.5f + 5.7f * (d - 0.4f) : 6f + 16f * (d - 0.75f)) * dp;
                mY[i] += (18f + 38f * d) * dp * dt;
                if (mY[i] - r * 1.5f > h) spawn(i, -r * 1.5f);
                float x = mX[i] + (float) Math.sin(phase + mClock * (0.6f + 0.5f * d)) * (5f + 10f * d) * dp;
                Bitmap sprite = d < 0.4f ? mDot : d < 0.75f ? mStar : mCrystal;
                float half = sprite.getWidth() / 2f;
                float spin = (phase > 3.14f ? 1f : -1f) * (8f + 26f * d); // degrees a second, either way
                mMatrix.setTranslate(-half, -half);
                mMatrix.postScale(r / SPRITE_DP / dp, r / SPRITE_DP / dp);
                mMatrix.postRotate(phase * 57.3f + mClock * spin);
                mMatrix.postTranslate(x, mY[i]);
                mSpritePaint.setAlpha((int) (255 * (d < 0.4f ? 0.3f + 0.9f * d : d < 0.75f ? 0.62f + 0.4f * (d - 0.4f) : 0.82f + 0.5f * (d - 0.75f))));
                canvas.drawBitmap(sprite, mMatrix, mSpritePaint);
            } else if (mEffect == SAKURA) {
                float size = (4f + 3f * d) * dp;
                mY[i] += (26f + 30f * d) * dp * dt;
                mX[i] += (10f + 14f * d) * dp * dt; // a light breeze to the right
                if (mY[i] - size * 2 > h) spawn(i, -size * 2);
                if (mX[i] - size * 2 > w) mX[i] -= w + size * 4;
                float x = mX[i] + (float) Math.sin(phase + mClock * 0.8f) * 14f * dp;
                float turn = (float) Math.cos(phase + mClock * (1f + 0.8f * d)); // the petal tumbling
                mPaint.setAlpha((int) (255 * (0.55f + 0.4f * d)));
                canvas.save();
                canvas.translate(x, mY[i]);
                canvas.rotate(phase * 57.3f + mClock * (30f + 40f * d));
                canvas.scale(size * 0.7f * (0.3f + 0.7f * Math.abs(turn)), size);
                canvas.drawPath(mPetal, mPaint);
                canvas.restore();
            } else {
                float r = (0.7f + 1.5f * d) * dp;
                mY[i] += (3f + 6f * d) * dp * dt;
                if (mY[i] - r * 4 > h) spawn(i, -r * 4);
                float twinkle = 0.55f + 0.45f * (float) Math.sin(phase + mClock * (1.1f + 1.9f * d));
                int alpha = (int) (255 * (0.3f + 0.65f * d) * twinkle);
                mPaint.setAlpha(alpha);
                canvas.drawCircle(mX[i], mY[i], r, mPaint);
                if (d > 0.86f) { // the brightest few sparkle
                    float ray = r * 3.4f;
                    mPaint.setAlpha(alpha * 2 / 3);
                    canvas.drawLine(mX[i] - ray, mY[i], mX[i] + ray, mY[i], mPaint);
                    canvas.drawLine(mX[i], mY[i] - ray, mX[i], mY[i] + ray, mPaint);
                }
            }
        }
        removeCallbacks(mTick);
        if (!mPaused) postOnAnimationDelayed(mTick, GAP_MS[mEffect]);
    }

    /** A crystal's radius in its sprite, in dp: the closest flakes draw it at about this size. */
    private static final float SPRITE_DP = 10f;

    /** Snow's sprites, drawn again only when the theme changes their colours. */
    private void sprites(boolean light) {
        if (mCrystal != null && mSpritesLight == light) return;
        mSpritesLight = light;
        float ref = SPRITE_DP * mDp;
        int size = (int) Math.ceil(ref * 2.9f);
        int body = color(SNOW, light);
        int core = light ? 0xFF6E89A6 : 0xFFFFFFFF;
        mDot = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new RadialGradient(size / 2f, size / 2f, ref, new int[] {alpha(core, 235), alpha(body, 120), 0},
                new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        new Canvas(mDot).drawCircle(size / 2f, size / 2f, ref, paint);
        mStar = crystal(size, ref, false, body, core);
        mCrystal = crystal(size, ref, true, body, core);
    }

    private static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** A frosted crystal: a blurred halo, a see-through body, then a thin bright core over it. */
    private static Bitmap crystal(int size, float ref, boolean branched, int body, int core) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Path arms = crystalPath(new Path(), size / 2f, size / 2f, ref, branched);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(0.26f * ref);
        paint.setColor(alpha(body, 110));
        paint.setMaskFilter(new BlurMaskFilter(0.22f * ref, BlurMaskFilter.Blur.NORMAL));
        canvas.drawPath(arms, paint);
        paint.setMaskFilter(null);
        paint.setStrokeWidth(0.13f * ref);
        paint.setColor(alpha(body, 150));
        canvas.drawPath(arms, paint);
        paint.setStrokeWidth(0.05f * ref);
        paint.setColor(core);
        canvas.drawPath(arms, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(size / 2f, size / 2f, 0.1f * ref, paint);
        return bitmap;
    }

    /**
     * Six arms around (cx, cy), {@code r} long: each with a pair of twigs halfway out (a star), or
     * two pairs, the inner ones longer (a branched crystal).
     */
    private static Path crystalPath(Path path, float cx, float cy, float r, boolean branched) {
        for (int k = 0; k < 6; k++) {
            double a = Math.PI / 3 * k;
            float ux = (float) Math.cos(a);
            float uy = (float) Math.sin(a);
            path.moveTo(cx, cy);
            path.lineTo(cx + ux * r, cy + uy * r);
            float[][] twigs = branched ? new float[][] {{0.4f, 0.3f}, {0.68f, 0.2f}} : new float[][] {{0.62f, 0.2f}};
            for (float[] twig : twigs) {
                float bx = cx + ux * r * twig[0];
                float by = cy + uy * r * twig[0];
                for (int side = -1; side <= 1; side += 2) { // 60 degrees off the arm, pointing out
                    double t = a + side * Math.PI / 3;
                    path.moveTo(bx, by);
                    path.lineTo(bx + (float) Math.cos(t) * r * twig[1], by + (float) Math.sin(t) * r * twig[1]);
                }
            }
        }
        return path;
    }

    /** A still scatter of the effect, always the same, for its picture in Settings. */
    public static void drawStill(@NonNull Canvas canvas, @NonNull Paint paint, int effect, boolean light,
                                 float left, float top, float width, float height, float unit) {
        Random random = new Random(effect * 31L);
        Path petal = null;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color(effect, light));
        int count = effect == STARS ? 22 : effect == SNOW ? 18 : 9;
        for (int i = 0; i < count; i++) {
            float x = left + random.nextFloat() * width;
            float y = top + random.nextFloat() * height;
            float d = random.nextFloat();
            if (effect == SAKURA) {
                if (petal == null) petal = petal(new Path());
                float size = (2.6f + 1.6f * d) * unit;
                paint.setAlpha((int) (255 * (0.6f + 0.4f * d)));
                canvas.save();
                canvas.translate(x, y);
                canvas.rotate(random.nextFloat() * 360f);
                canvas.scale(size * 0.6f, size);
                canvas.drawPath(petal, paint);
                canvas.restore();
            } else if (effect == SNOW && d > 0.5f) { // the closer flakes as crystals, like the real thing
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(0.45f * unit);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setAlpha((int) (255 * (0.55f + 0.45f * d)));
                canvas.drawPath(crystalPath(new Path(), x, y, (1.8f + 2.6f * d) * unit, d > 0.75f), paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                float r = (effect == STARS ? 0.5f + 0.9f * d : 0.6f + 0.9f * d) * unit;
                paint.setAlpha((int) (255 * (0.4f + 0.6f * d)));
                canvas.drawCircle(x, y, r, paint);
            }
        }
        paint.setAlpha(255);
    }
}
