package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDialog;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * NEWTUBE(write-comments): the comment and reply composer - the person's avatar, the text and
 * Post, in a window docked above the keyboard over a light dim, like YouTube's own.
 *
 * <p>A separate floating window rather than a view in the comments panel: the player's window is
 * never resized or panned for the keyboard (the video must not move), while a floating window is
 * moved above it by the system on every Android version. Where the platform lays it out edge to
 * edge anyway (Android 16+ ignores the opt-out), the composer pads itself by the keyboard's inset
 * and follows it frame by frame, the way Search does.</p>
 *
 * <p>The panel owns what happens: {@link Callback#onSend} starts the post and {@link #finish()}
 * closes the composer once it is through; anything else that closes it (a tap outside, Back, a
 * failure) hands the text back as a draft.</p>
 */
final class CommentComposer {
    /** YouTube's limit for a comment. */
    private static final int MAX_LENGTH = 10_000;

    interface Callback {
        /** Post was tapped with something to post (trimmed); the composer shows it is sending. */
        void onSend(CommentComposer composer, String text);

        /** The composer is gone; {@code draft} is its text unless it was posted ({@link #finish()}). */
        void onClosed(CommentComposer composer, @Nullable String draft);
    }

    private final AppCompatDialog mDialog;
    private final View mRoot;
    private final EditText mInput;
    private final ImageButton mSend;
    private final View mProgress;
    private final Callback mCallback;
    /** "@handle " a reply starts with: not enough to post on its own. */
    @Nullable
    private final String mPrefill;
    private final int mBottomPadding;
    private boolean mSending;
    private boolean mPosted;
    private boolean mClosedReported;
    private boolean mImeAnimating;
    private boolean mImeShown;
    /** MEETUBE: Back takes the keyboard first; the composer goes with it, so one Back leaves a reply. */
    private final Runnable mCloseWithKeyboard = this::closeWithKeyboard;

    CommentComposer(Activity activity, CharSequence hint, @Nullable CharSequence text, @Nullable String prefill,
                    @Nullable String avatarUrl, Callback callback) {
        mCallback = callback;
        mPrefill = prefill != null ? prefill.trim() : null;
        mDialog = new AppCompatDialog(activity, R.style.MobileCommentComposer);
        Context context = mDialog.getContext();
        mRoot = LayoutInflater.from(context).inflate(R.layout.mobile_comment_composer, null, false);
        mInput = mRoot.findViewById(R.id.comment_composer_input);
        mSend = mRoot.findViewById(R.id.comment_composer_send);
        mProgress = mRoot.findViewById(R.id.comment_composer_progress);
        mBottomPadding = mRoot.getPaddingBottom();
        // MEETUBE: the bar opens where the "Add a comment…" bar is; its surface fades in, and
        // wherever the keyboard moves it (in one jump on some phones) it glides there.
        Drawable surface = mRoot.getBackground().mutate();
        android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofInt(0, 255).setDuration(220);
        fade.addUpdateListener(a -> surface.setAlpha((int) a.getAnimatedValue()));
        surface.setAlpha(0);
        fade.start();
        mRoot.addOnLayoutChangeListener((v, l, t, r, bottom, ol, ot, or, oldBottom) -> {
            if (oldBottom != 0 && bottom != oldBottom && !mImeAnimating) {
                v.setTranslationY(v.getTranslationY() + oldBottom - bottom);
                v.animate().translationY(0f).setDuration(300)
                        .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f)).start();
            }
        });

        CommentsAdapter.loadAvatar(mRoot.findViewById(R.id.comment_composer_avatar), avatarUrl,
                context.getResources().getDimensionPixelSize(R.dimen.mobile_comment_avatar));
        mInput.setHint(hint);
        if (!TextUtils.isEmpty(text)) {
            mInput.setText(text);
            mInput.setSelection(mInput.length());
        }
        // While a post is on its way the text is what was sent: no edits that would be lost.
        mInput.setFilters(new InputFilter[] {(source, start, end, dest, dstart, dend) ->
                mSending ? dest.subSequence(dstart, dend) : null,
                new InputFilter.LengthFilter(MAX_LENGTH)});
        mInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateSend();
            }
        });
        mSend.setOnClickListener(v -> send());
        updateSend();

        // MEETUBE(motion): the window fills the screen and the bar rides the keyboard inside it. A
        // window that wrapped the bar grew with every frame of the keyboard's slide - a window
        // relayout each frame, which stuttered behind the keyboard. A tap above the bar closes it.
        FrameLayout screen = new FrameLayout(context);
        screen.addView(mRoot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        screen.setOnClickListener(v -> {
            if (!mSending) {
                mDialog.cancel();
            }
        });
        mDialog.setContentView(screen, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mDialog.setOnShowListener(d -> {
            showKeyboard();
            // MEETUBE(glass): frosted like the sheets, so the comments behind never show through.
            com.newtube.mobile.ui.common.SheetGlass.frostDocked(mRoot, activity.getWindow());
            // MEETUBE: the arrow pops in as the bar lifts off.
            mSend.setScaleX(0.4f);
            mSend.setScaleY(0.4f);
            mSend.animate().scaleX(1f).scaleY(1f).setStartDelay(60).setDuration(320)
                    .setInterpolator(new OvershootInterpolator(2.2f)).start();
        });
        mDialog.setOnDismissListener(d -> reportClosed());
        Window window = mDialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            // A full-screen window sets the system bars' icons: keep the page's.
            WindowInsetsControllerCompat page = WindowCompat.getInsetsController(activity.getWindow(),
                    activity.getWindow().getDecorView());
            WindowInsetsControllerCompat own = WindowCompat.getInsetsController(window, window.getDecorView());
            own.setAppearanceLightStatusBars(page.isAppearanceLightStatusBars());
            own.setAppearanceLightNavigationBars(page.isAppearanceLightNavigationBars());
        }
        installImeInsets();
    }

    void show() {
        mDialog.show();
    }

    /** Ask (AskSheet) has no one's face to show: the field takes the avatar's room. */
    CommentComposer withoutAvatar() {
        View avatar = mRoot.findViewById(R.id.comment_composer_avatar);
        avatar.setVisibility(View.GONE);
        View field = mRoot.findViewById(R.id.comment_composer_glass);
        ((ViewGroup.MarginLayoutParams) field.getLayoutParams()).setMarginStart(0);
        return this;
    }

    /**
     * MEETUBE: sideways the panel is a side card, and the bar spans that card, not the whole
     * screen. A column as wide as the screen (upright) leaves the bar as it is.
     */
    CommentComposer alignTo(@Nullable View column) {
        if (column == null) {
            return this;
        }
        View screen = (View) mRoot.getParent();
        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (column.getWidth() > v.getWidth() * 0.7f) {
                return;
            }
            int[] at = new int[2];
            int[] origin = new int[2];
            column.getLocationOnScreen(at);
            v.getLocationOnScreen(origin);
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) mRoot.getLayoutParams();
            int left = at[0] - origin[0];
            if (params.width != column.getWidth() || params.leftMargin != left) {
                params.width = column.getWidth();
                params.leftMargin = left;
                params.gravity = Gravity.BOTTOM | Gravity.START;
                mRoot.setLayoutParams(params);
            }
        });
        return this;
    }

    boolean isShowing() {
        return mDialog.isShowing();
    }

    /**
     * Closed for another reason (the video changed, the panel went): the text stays a draft. The
     * panel hears it at once - a dialog's own dismiss listener runs a message later, after the
     * panel may already have moved on to another video.
     */
    void dismiss() {
        reportClosed();
        if (mDialog.isShowing()) {
            mDialog.dismiss();
        }
    }

    private void reportClosed() {
        if (!mClosedReported) {
            mClosedReported = true;
            mCallback.onClosed(this, mPosted ? null : mInput.getText().toString());
        }
    }

    /** The post went through: close, with no draft left behind. */
    void finish() {
        mPosted = true;
        dismiss();
    }

    /** While sending: the arrow gives way to a spinner, and a stray tap outside can't close it. */
    void setSending(boolean sending) {
        mSending = sending;
        mDialog.setCancelable(!sending);
        mSend.setVisibility(sending ? View.INVISIBLE : View.VISIBLE);
        mProgress.setVisibility(sending ? View.VISIBLE : View.GONE);
        updateSend();
    }

    private void send() {
        String text = mInput.getText().toString().trim();
        if (mSending || !hasContent(text)) {
            return;
        }
        mCallback.onSend(this, text);
    }

    /** Something to post: not blank, and more than the "@handle" a reply starts with. */
    private boolean hasContent(String text) {
        return !text.isEmpty() && !text.equals(mPrefill);
    }

    private void updateSend() {
        boolean ready = !mSending && hasContent(mInput.getText().toString().trim());
        mSend.setEnabled(ready);
        mSend.setColorFilter(ContextCompat.getColor(mRoot.getContext(),
                ready ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
        mSend.setAlpha(ready ? 1f : 0.5f);
    }

    private void showKeyboard() {
        mInput.requestFocus();
        mInput.post(() -> {
            InputMethodManager imm = (InputMethodManager) mInput.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                // MEETUBE: an explicit request - the person tapped the field. Sideways a keyboard on
                // Android's default fullscreen rule refuses SHOW_IMPLICIT, and the bar sat there with
                // a cursor and no keyboard until Back.
                imm.showSoftInput(mInput, 0);
            }
        });
    }

    /**
     * Pads the bar by the keyboard (or navigation bar) it would otherwise sit under. Adds nothing
     * where the system already moved the window above the keyboard: those insets arrive empty.
     */
    private void installImeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(mRoot, (v, insets) -> {
            boolean ime = insets.isVisible(WindowInsetsCompat.Type.ime());
            mRoot.removeCallbacks(mCloseWithKeyboard);
            if (!ime && mImeShown) {
                mRoot.postDelayed(mCloseWithKeyboard, 120); // one keyboard giving way to another is back by then
            }
            mImeShown |= ime;
            if (!mImeAnimating) {
                applyInsets(insets);
            }
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.setWindowInsetsAnimationCallback(mRoot,
                new WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_STOP) {
                    @Override
                    public void onPrepare(@NonNull WindowInsetsAnimationCompat animation) {
                        if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) {
                            mImeAnimating = true;
                        }
                    }

                    @NonNull
                    @Override
                    public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat insets,
                                                         @NonNull List<WindowInsetsAnimationCompat> running) {
                        if (mImeAnimating) {
                            applyInsets(insets);
                        }
                        return insets;
                    }

                    @Override
                    public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
                        if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) {
                            mImeAnimating = false;
                            ViewCompat.requestApplyInsets(mRoot);
                        }
                    }
                });
    }

    /** Not when another app or the keyboard picker took the screen: the text is still being written. */
    private void closeWithKeyboard() {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mRoot);
        if (!mSending && mDialog.isShowing() && mRoot.hasWindowFocus()
                && insets != null && !insets.isVisible(WindowInsetsCompat.Type.ime())) {
            mDialog.cancel(); // the text stays a draft
        }
    }

    private void applyInsets(WindowInsetsCompat insets) {
        int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
        int bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
        int bottom = mBottomPadding + bars;
        if (mRoot.getPaddingBottom() != bottom) {
            mRoot.setPadding(mRoot.getPaddingLeft(), mRoot.getPaddingTop(), mRoot.getPaddingRight(), bottom);
        }
        // Issue #144: the keyboard's share is a margin, not padding, so the bar's opaque background
        // ends at the keyboard and a see-through keyboard shows the page, not a slab of the bar.
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mRoot.getLayoutParams();
        int margin = Math.max(0, ime - bars);
        if (params != null && params.bottomMargin != margin) {
            params.bottomMargin = margin;
            mRoot.setLayoutParams(params);
        }
    }
}
