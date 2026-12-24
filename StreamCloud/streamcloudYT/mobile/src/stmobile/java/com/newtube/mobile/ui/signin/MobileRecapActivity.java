package com.newtube.mobile.ui.signin;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Calendar;

/**
 * MEETUBE(recap, #487): YouTube's own year Recap, opened straight into its story, full screen. YouTube
 * makes the Recap from the account's history and deletes it when the year ends, so the button only
 * shows in December, signed in. The page uses the web session the sign-in left.
 *
 * <p>Only the desktop site has it (m.youtube.com sends /recap to the You page). That page shows a
 * card with "Let's go" that opens the story in a dialog; {@link #STORY_JS} keeps the page black,
 * presses that button, stretches the dialog over the whole screen, and when the story closes (its
 * cross, or its end) closes this screen. If the story never opens the page itself shows.</p>
 */
public class MobileRecapActivity extends MobileActivity {
    private static final String RECAP_URL = "https://www.youtube.com/recap?app=desktop&authuser=";
    private static final String DESKTOP_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
            + " (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36";
    /** The page tells this screen what the story did by going to these (never loaded). */
    private static final String SIGNAL = "meetube-recap";
    private static final String STORY_JS = "(() => {\n"
            + "if (window.mtRecap) return; window.mtRecap = 1;\n"
            + "const s = document.createElement('style');\n"
            + "s.textContent = `html,body{background:#000!important}\n"
            + "html.mt-wait ytd-app{visibility:hidden}\n"
            + "html.mt-wait ytd-popup-container{visibility:visible}\n"
            + "tp-yt-paper-dialog:has(yt-stories-viewer-view-model){position:fixed!important;inset:0!important;"
            + "left:0!important;top:0!important;width:100vw!important;height:100vh!important;max-width:none!important;"
            + "max-height:none!important;margin:0!important;padding:0!important;border-radius:0!important;"
            + "background:#000!important;box-shadow:none!important;overflow:clip!important}\n"
            // The 9:16 card centered, the greeting above it and Share under it (layoutBands); the 100px
            // under the card is the story's own button row, hidden.
            + "yt-stories-viewer-view-model{width:100vw!important;height:calc(100vw*16/9 + 100px)!important;outline:none!important;max-width:none!important;"
            + "max-height:none!important;border-radius:0!important;margin-top:max(0px,calc((100vh - 100vw*16/9)/2))!important}\n"
            // YouTube's Download and Copy give way to this screen's Share (mtShare presses Download).
            + ".ytStoriesItemViewModelActionButtonWrapper{visibility:hidden!important}`;\n"
            + "document.documentElement.appendChild(s);\n"
            + "document.documentElement.classList.add('mt-wait');\n"
            + "const go = (what) => { location.href = '" + SIGNAL + ":' + what; };\n"
            + "const saveButton = () => { const b = [...document.querySelectorAll("
            + "'.ytStoriesViewerViewModelActiveStoryItem .ytStoriesItemViewModelActionButtonWrapper button')];\n"
            + "  return b.find(x => /download/i.test(x.getAttribute('aria-label') || x.innerText)) || b[0]; };\n"
            // Download draws the card as a PNG blob and clicks a link to it: the blob goes to Share instead.
            + "window.mtShare = () => {\n"
            + "  const b = saveButton(); if (!b) return;\n"
            + "  const blob = URL.createObjectURL, click = HTMLAnchorElement.prototype.click;\n"
            + "  URL.createObjectURL = function (o) { const u = blob.apply(this, arguments);\n"
            + "    if (o && /^image\\//.test(o.type)) { URL.createObjectURL = blob; const r = new FileReader();\n"
            + "      r.onload = () => MeeTubeRecap.share(r.result); r.readAsDataURL(o); }\n"
            + "    return u; };\n"
            + "  HTMLAnchorElement.prototype.click = function () { if (!/^blob:/.test(this.href)) click.apply(this, arguments); };\n"
            + "  setTimeout(() => { URL.createObjectURL = blob; HTMLAnchorElement.prototype.click = click; }, 5000);\n"
            + "  b.click();\n"
            + "};\n"
            + "let seen = false, pressed = 0, ticks = 0, canShare = null;\n"
            + "const timer = setInterval(() => {\n"
            + "  ticks++;\n"
            + "  const story = document.querySelector('yt-stories-viewer-view-model');\n"
            + "  if (story && story.getClientRects().length) {\n" // a closed story stays in the page, hidden
            + "    if (!seen) { seen = true; go('open'); return; }\n" // one signal a tick: a second would cancel it
            + "    const can = !!saveButton();\n"
            + "    if (can !== canShare) { canShare = can; go(can ? 'share-on' : 'share-off'); }\n"
            + "    return;\n"
            + "  }\n"
            + "  if (seen) { clearInterval(timer); go('close'); return; }\n"
            + "  if (ticks > 40) { clearInterval(timer); document.documentElement.classList.remove('mt-wait'); go('page'); return; }\n"
            + "  if (Date.now() - pressed < 1500) return;\n"
            + "  const buttons = [...document.querySelectorAll('ytd-app #content button.ytSpecButtonShapeNextFilled')];\n"
            + "  const start = buttons.find(b => /let.?s go/i.test(b.innerText)) || buttons[0];\n"
            + "  if (start) { pressed = Date.now(); start.click(); }\n"
            + "}, 250);\n"
            + "})();";

    private WebView mWeb;
    private static final int GREETING_DP = 52;
    /** The Recap button's bounds on screen: the screen grows out of it and shrinks back into it. */
    private static final String EXTRA_FROM = "recap_from";
    private FrameLayout mRoot;
    private android.graphics.drawable.ColorDrawable mBlack;
    /** 0: the screen is the button; 1: it fills the window. */
    private float mMorph = 1f;
    private final android.graphics.Rect mFrom = new android.graphics.Rect();
    private boolean mClosing;
    private View mShare;
    private View mGreeting;
    private boolean mStoryOpen;
    private android.animation.ValueAnimator mShine;
    /** When Share was pressed: the page may hand over an image only just after. */
    private volatile long mShareAsked;
    private ProgressBar mSpinner;
    private TextView mError;

    /** Whether the Recap button shows now. */
    public static boolean isAvailable(Activity activity) {
        return Calendar.getInstance().get(Calendar.MONTH) == Calendar.DECEMBER
                && WebSignInState.isSignedIn(activity);
    }

    /** Opens it, growing out of the button {@code from} (and closing back into it). */
    public static void open(Activity activity, View from) {
        int[] at = new int[2];
        from.getLocationOnScreen(at);
        activity.startActivity(new Intent(activity, MobileRecapActivity.class)
                .putExtra(EXTRA_FROM, new int[] {at[0], at[1], at[0] + from.getWidth(), at[1] + from.getHeight()}));
        activity.overridePendingTransition(0, 0); // the screen draws its own opening (morph)
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // The window is see-through (Theme.NewTube.Dialog) so the You page shows while the screen grows
        // out of the Recap button: the button's gradient under a black that fades in, clipped to a
        // rounded rectangle that goes from the button's bounds to the whole window (morph).
        FrameLayout root = new FrameLayout(this);
        mRoot = root;
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {0xFFB000FF, 0xFFFF1E56, 0xFFFF7A00});
        mBlack = new ColorDrawable(Color.BLACK);
        root.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {pill, mBlack}));
        root.setClipChildren(false); // the year's confetti (PopYear) may cross into the story's top
        root.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                int w = view.getWidth(), h = view.getHeight();
                float m = mMorph;
                int left = Math.round(mFrom.left * (1 - m)), top = Math.round(mFrom.top * (1 - m));
                int right = Math.round(mFrom.right + (w - mFrom.right) * m), bottom = Math.round(mFrom.bottom + (h - mFrom.bottom) * m);
                // A capsule all the way (ends fully round), squaring into the card only at the very end.
                float square = Math.max(0f, (m - 0.72f) / 0.28f);
                square = square * square * (3 - 2 * square);
                float round = Math.min(right - left, bottom - top) / 2f;
                outline.setRoundRect(left, top, right, bottom, round * (1 - square));
            }
        });
        root.setClipToOutline(true);
        int[] from = getIntent().getIntArrayExtra(EXTRA_FROM);
        if (from != null && savedInstanceState == null) {
            mMorph = 0f;
            root.post(() -> {
                int[] at = new int[2];
                root.getLocationOnScreen(at);
                mFrom.set(from[0] - at[0], from[1] - at[1], from[2] - at[0], from[3] - at[1]);
                morph(1f, 560, new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f), null);
            });
        }
        registerBackHandler(this::closeAnimated);
        mSpinner = new ProgressBar(this);
        mSpinner.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        mError = new TextView(this);
        mError.setText(R.string.mobile_recap_failed);
        mError.setTextColor(0xCCFFFFFF);
        mError.setGravity(Gravity.CENTER);
        mError.setPadding(dp(32), 0, dp(32), 0);
        mError.setVisibility(View.GONE);
        setContentView(root);
        // setContentView(View) skips MobileActivity's insets: the story keeps clear of the gesture bar
        // here; the status bar is hidden (onResume), as the YouTube app shows its Recap.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            // The status bar is hidden, so its inset is 0; the camera cutout still takes the top.
            androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        try {
            mWeb = new WebView(this);
        } catch (Exception e) { // no WebView on this phone (being updated, or disabled)
            root.addView(mError, new FrameLayout.LayoutParams(-1, -1));
            mError.setVisibility(View.VISIBLE);
            return;
        }
        mWeb.setBackgroundColor(Color.BLACK);
        // Hidden while YouTube's page loads; reveal() brings the story in.
        mWeb.setAlpha(0f);
        mWeb.setScaleX(1.08f);
        mWeb.setScaleY(1.08f);
        WebSettings settings = mWeb.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setUserAgentString(DESKTOP_AGENT);
        mWeb.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (SIGNAL.equals(request.getUrl().getScheme())) {
                    String what = request.getUrl().getSchemeSpecificPart();
                    if ("close".equals(what)) closeAnimated();
                    else if ("share-on".equals(what) || "share-off".equals(what)) {
                        mShare.setVisibility("share-on".equals(what) ? View.VISIBLE : View.GONE);
                        if (!mStoryOpen) { // its "open" was lost: the story is up all the same
                            mStoryOpen = true;
                            mSpinner.setVisibility(View.GONE);
                            layoutBands(mWeb.getWidth(), mWeb.getHeight());
                            mWeb.post(MobileRecapActivity.this::reveal);
                        }
                    }
                    else {
                        mSpinner.setVisibility(View.GONE);
                        mStoryOpen = "open".equals(what);
                        layoutBands(mWeb.getWidth(), mWeb.getHeight());
                        mWeb.post(MobileRecapActivity.this::reveal);
                    }
                    return true;
                }
                // YouTube and Google's own pages only (the share bridge is open to this page), and no
                // jumps to the YouTube app.
                String host = request.getUrl().getHost();
                return !"https".equals(request.getUrl().getScheme()) || host == null
                        || !(host.equals("youtube.com") || host.endsWith(".youtube.com")
                        || host.equals("google.com") || host.endsWith(".google.com"));
            }
            @Override public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(STORY_JS, null);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    mSpinner.setVisibility(View.GONE);
                    mError.setVisibility(View.VISIBLE);
                }
            }
        });
        mWeb.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void share(String dataUrl) {
                if (SystemClock.elapsedRealtime() - mShareAsked < 10_000) shareImage(dataUrl);
            }
        }, "MeeTubeRecap");
        CookieManager.getInstance().setAcceptThirdPartyCookies(mWeb, true);
        root.addView(mWeb, new FrameLayout.LayoutParams(-1, -1));
        mShare = shareButton();
        root.addView(mShare, new FrameLayout.LayoutParams(-2, dp(48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        mGreeting = greeting();
        root.addView(mGreeting, new FrameLayout.LayoutParams(-1, dp(GREETING_DP), Gravity.TOP));
        mWeb.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> layoutBands(v.getWidth(), v.getHeight()));
        root.addView(mSpinner, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(mError, new FrameLayout.LayoutParams(-1, -1));
        mWeb.loadUrl(RECAP_URL + WebSignInState.selectedSlot(this));
    }

    /**
     * The card is centered (STORY_JS), so the black above and under it are equal bands: the greeting
     * in the one above, Share in the one under. A screen too short for the greeting goes without it.
     */
    private void layoutBands(int width, int height) {
        int band = Math.max(0, (height - width * 16 / 9) / 2);
        FrameLayout.LayoutParams share = (FrameLayout.LayoutParams) mShare.getLayoutParams();
        FrameLayout.LayoutParams greet = (FrameLayout.LayoutParams) mGreeting.getLayoutParams();
        int shareMargin = band >= dp(48) ? (band - dp(48)) / 2 : dp(16); // in the band, or over the card's foot
        int greetMargin = Math.max(0, (band - dp(GREETING_DP)) / 2);
        boolean greetFits = mStoryOpen && band >= dp(GREETING_DP);
        if (share.bottomMargin != shareMargin || greet.topMargin != greetMargin
                || (mGreeting.getVisibility() == View.VISIBLE) != greetFits) {
            share.bottomMargin = shareMargin;
            greet.topMargin = greetMargin;
            mGreeting.post(() -> {
                mShare.setLayoutParams(share);
                mGreeting.setLayoutParams(greet);
                mGreeting.setVisibility(greetFits ? View.VISIBLE : View.GONE);
            });
        }
    }

    /**
     * "Hey Name, / here's your Recap for 2026" by the account's picture: a shine runs over the words and
     * the year bounces now and then with a burst of confetti ({@link PopYear}).
     */
    private View greeting() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), 0, dp(16), 0);
        row.setClipChildren(false); // the confetti flies past the year's own bounds
        row.setClipToPadding(false);
        row.setVisibility(View.GONE);
        Account account = MediaServiceManager.instance().getSelectedAccount();
        String name = account == null ? null : account.getName();
        if (name == null || name.trim().isEmpty()) {
            String email = account == null ? null : account.getEmail();
            name = email != null && email.contains("@") ? email.substring(0, email.indexOf('@')) : null;
        }
        name = name == null ? "" : name.trim().split("\\s+")[0];

        ImageView avatar = new ImageView(this);
        String url = account == null ? null : account.getAvatarImageUrl();
        if (url != null && !url.isEmpty()) {
            com.bumptech.glide.Glide.with(this).load(url).circleCrop().placeholder(R.drawable.ic_you_avatar).into(avatar);
        } else {
            avatar.setImageResource(R.drawable.ic_you_avatar);
        }
        row.addView(avatar, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setClipChildren(false);
        lines.setClipToPadding(false);
        LinearLayout.LayoutParams linesParams = new LinearLayout.LayoutParams(0, -2, 1);
        linesParams.setMarginStart(dp(12));
        row.addView(lines, linesParams);

        TextView hey = new TextView(this);
        hey.setText(name.isEmpty() ? getString(R.string.mobile_recap_hey_nameless) : getString(R.string.mobile_recap_hey, name));
        hey.setTextColor(0xD9FFFFFF);
        hey.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        hey.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        hey.setSingleLine(true);
        hey.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(hey);

        LinearLayout second = new LinearLayout(this);
        second.setClipChildren(false);
        second.setClipToPadding(false);
        lines.addView(second);
        TextView text = new TextView(this);
        text.setText(R.string.mobile_recap_for);
        text.setTextColor(Color.WHITE);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        text.setSingleLine(true);
        second.addView(text);
        PopYear year = new PopYear(this);
        year.setText(String.valueOf(Calendar.getInstance().get(Calendar.YEAR)));
        year.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        year.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        year.setSingleLine(true);
        LinearLayout.LayoutParams yearParams = new LinearLayout.LayoutParams(-2, -2);
        yearParams.setMarginStart(dp(6));
        second.addView(year, yearParams);

        // The shine: white text with a gold and pink glint sweeping across it, over and over.
        android.graphics.Matrix matrix = new android.graphics.Matrix();
        float span = dp(260);
        android.graphics.LinearGradient shine = new android.graphics.LinearGradient(0, 0, span, 0,
                new int[] {Color.WHITE, Color.WHITE, 0xFFFFD36E, 0xFFFF7AB6, Color.WHITE, Color.WHITE},
                new float[] {0f, 0.35f, 0.46f, 0.54f, 0.65f, 1f}, android.graphics.Shader.TileMode.REPEAT);
        text.getPaint().setShader(shine);
        mShine = android.animation.ValueAnimator.ofFloat(0f, span);
        mShine.setDuration(2400);
        mShine.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        mShine.setInterpolator(new android.view.animation.LinearInterpolator());
        mShine.addUpdateListener(a -> {
            matrix.setTranslate((float) a.getAnimatedValue(), 0);
            shine.setLocalMatrix(matrix);
            text.invalidate();
        });
        mShine.start();
        return row;
    }

    /** The year in gold and pink that bounces every few seconds, throwing confetti as it does. */
    private static final class PopYear extends TextView {
        private static final int COUNT = 22;
        private static final float LIFE = 1.1f; // seconds a burst lasts
        private static final int[] COLORS = {0xFFFFD36E, 0xFFFF7AB6, 0xFF7AD7FF, 0xFFB58CFF, 0xFFFFFFFF, 0xFFFF9F43};
        private final java.util.Random mRandom = new java.util.Random();
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float[] mVx = new float[COUNT], mVy = new float[COUNT], mSpin = new float[COUNT], mSize = new float[COUNT];
        private final int[] mColor = new int[COUNT];
        private final float mUnit;
        private long mBurstAt = -1;
        private final Runnable mLoop = new Runnable() {
            @Override public void run() {
                if (isShown()) burst();
                postDelayed(this, 3200);
            }
        };

        PopYear(android.content.Context context) {
            super(context);
            mUnit = getResources().getDisplayMetrics().density;
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            getPaint().setShader(new android.graphics.LinearGradient(0, 0, w, h,
                    new int[] {0xFFFFE08A, 0xFFFFB13D, 0xFFFF5FA2}, null, android.graphics.Shader.TileMode.CLAMP));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            postDelayed(mLoop, 900);
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(mLoop);
            super.onDetachedFromWindow();
        }

        private void burst() {
            for (int i = 0; i < COUNT; i++) {
                double angle = mRandom.nextDouble() * Math.PI * 2;
                float speed = (70 + mRandom.nextFloat() * 150) * mUnit;
                mVx[i] = (float) Math.cos(angle) * speed;
                mVy[i] = (float) Math.sin(angle) * speed - 70 * mUnit; // a little upward, like a popper
                mSpin[i] = (mRandom.nextFloat() - 0.5f) * 1080;
                mSize[i] = (2f + mRandom.nextFloat() * 2.5f) * mUnit;
                mColor[i] = COLORS[mRandom.nextInt(COLORS.length)];
            }
            mBurstAt = android.os.SystemClock.uptimeMillis();
            setPivotX(getWidth() / 2f);
            setPivotY(getHeight() / 2f);
            animate().scaleX(1.3f).scaleY(1.3f).rotation(-6f).setDuration(150)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(() -> animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(560)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start())
                    .start();
            invalidate();
        }

        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            if (mBurstAt < 0) return;
            float t = (android.os.SystemClock.uptimeMillis() - mBurstAt) / 1000f;
            if (t > LIFE) {
                mBurstAt = -1;
                return;
            }
            float fade = 1f - (t / LIFE) * (t / LIFE);
            float cx = getWidth() / 2f, cy = getHeight() / 2f, gravity = 320 * mUnit;
            for (int i = 0; i < COUNT; i++) {
                float x = cx + mVx[i] * t, y = cy + mVy[i] * t + 0.5f * gravity * t * t;
                mPaint.setColor(mColor[i]);
                mPaint.setAlpha(Math.round(255 * fade));
                if (i % 3 == 0) {
                    canvas.drawCircle(x, y, mSize[i] * 0.7f, mPaint);
                } else {
                    canvas.save();
                    canvas.rotate(mSpin[i] * t, x, y);
                    canvas.drawRect(x - mSize[i], y - mSize[i] * 0.45f, x + mSize[i], y + mSize[i] * 0.45f, mPaint);
                    canvas.restore();
                }
            }
            postInvalidateOnAnimation();
        }
    }

    /** Moves the screen between the button (0) and the window (1); the black comes in on the way. */
    private void morph(float to, long duration, android.animation.TimeInterpolator ease, @Nullable Runnable end) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(mMorph, to);
        a.setDuration(duration);
        a.setInterpolator(ease);
        a.addUpdateListener(v -> {
            mMorph = (float) v.getAnimatedValue();
            mBlack.setAlpha(Math.round(255 * Math.min(1f, mMorph / 0.55f)));
            mRoot.setAlpha(mClosing ? Math.min(1f, mMorph / 0.15f) : 1f); // lands on the button as it fades
            mRoot.invalidateOutline();
        });
        if (end != null) {
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    end.run();
                }
            });
        }
        a.start();
    }

    /** Closes by shrinking back into the Recap button: greeting and Share go first, then the story. */
    private void closeAnimated() {
        if (mClosing) return;
        mClosing = true;
        if (mFrom.isEmpty()) { // opened without a button to go back into
            mRoot.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(260).withEndAction(this::finish).start();
            return;
        }
        android.view.animation.Interpolator ease = new android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f);
        if (mGreeting != null) mGreeting.animate().alpha(0f).translationY(-dp(24)).setStartDelay(0).setDuration(180).start();
        if (mShare != null) mShare.animate().alpha(0f).translationY(dp(24)).setStartDelay(0).setDuration(180).start();
        if (mWeb != null) mWeb.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setStartDelay(0).setDuration(240).start();
        mSpinner.setVisibility(View.GONE);
        mError.setVisibility(View.GONE);
        morph(0f, 500, ease, this::finish);
    }

    /** The story eases in from a little closer, then the greeting slides in and Share rises. */
    private void reveal() {
        if (mWeb == null || mWeb.getAlpha() > 0f) return;
        android.view.animation.Interpolator ease = new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f);
        mWeb.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(520).setInterpolator(ease).start();
        mGreeting.setAlpha(0f);
        mGreeting.setTranslationX(-dp(28));
        mGreeting.animate().alpha(1f).translationX(0f).setStartDelay(220).setDuration(560).setInterpolator(ease).start();
        mShare.setAlpha(0f);
        mShare.setTranslationY(dp(20));
        mShare.animate().alpha(1f).translationY(0f).setStartDelay(320).setDuration(520).setInterpolator(ease).start();
    }

    /** A frosted glass pill, like MeeTube's own, on the story's black. */
    private View shareButton() {
        com.newtube.mobile.ui.common.GlassView glass = new com.newtube.mobile.ui.common.GlassView(this);
        glass.setTint(0x2EFFFFFF);
        glass.setSeeThrough(); // nothing to blur on black: the tint as given, never the opaque fallback
        glass.setShape(dp(24), true);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(22), 0, dp(24), 0);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_watch_share);
        icon.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        row.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView label = new TextView(this);
        label.setText(R.string.mobile_recap_share);
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-2, -2);
        labelParams.setMarginStart(dp(8));
        row.addView(label, labelParams);
        glass.addView(row, new FrameLayout.LayoutParams(-2, -1));
        glass.setClickable(true);
        glass.setFocusable(true);
        glass.setContentDescription(getString(R.string.mobile_recap_share));
        glass.setOnClickListener(v -> {
            mShareAsked = SystemClock.elapsedRealtime();
            if (mWeb != null) mWeb.evaluateJavascript("window.mtShare && window.mtShare()", null);
        });
        glass.setVisibility(View.GONE);
        return glass;
    }

    /** The card YouTube drew (a PNG data URL) to the share sheet. Called off the main thread. */
    private void shareImage(String dataUrl) {
        mShareAsked = 0;
        try {
            byte[] png = Base64.decode(dataUrl.substring(dataUrl.indexOf(',') + 1), Base64.DEFAULT);
            File file = new File(getCacheDir(), "recap.png");
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(png);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".update_provider", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(android.content.ClipData.newRawUri(null, uri)); // the sheet's preview
            runOnUiThread(() -> startActivity(Intent.createChooser(send, getString(R.string.mobile_recap_share))));
        } catch (Exception e) {
            android.util.Log.w("Recap", "share failed: " + e);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected boolean isBackStackScreen() { return false; }

    @Override
    protected void onResume() {
        super.onResume();
        androidx.core.view.WindowInsetsControllerCompat bars =
                new androidx.core.view.WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        bars.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars());
    }

    @Override protected boolean isStatusBarOverDarkContent() { return true; }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0); // closeAnimated already shrank it into the button
    }

    @Override
    protected void onDestroy() {
        if (mShine != null) mShine.cancel();
        if (mWeb != null) {
            mWeb.stopLoading();
            mWeb.destroy();
            mWeb = null;
        }
        super.onDestroy();
    }
}
