package com.newtube.mobile.ui.common;

import android.app.Dialog;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

/**
 * NEWTUBE(haptics): the app's haptic vocabulary, taken from what the YouTube app plays (read from
 * the vibrator service's history while using YouTube 21.18): a light tick when the seek bar crosses
 * a chapter boundary, a click when it snaps back to where the drag started ("Release to cancel")
 * and on a like, and a firm buzz when press-and-hold turns on 2x speed. Taps, double-tap seeks,
 * swipes and play/pause stay silent there.
 *
 * <p>MEETUBE(haptics): MeeTube answers every tap too - a button, a card, a chip, a switch, a menu
 * row: {@link #onTouch} gives one click to whatever clickable view a tap lands on, for every
 * screen (MobileActivity) and every sheet, dialog and popup ({@link #watch}). The player's own
 * surface opts out (hapticFeedbackEnabled=false) - its taps are the double-tap seek's, which
 * click per seek instead.</p>
 *
 * <p>Drags that commit on release (swipe the player down, swipe the mini card away, pull to
 * refresh) speak the Pixel's own drag language instead, read the same way from a Pixel 9 on
 * Android 17 while its owner swiped notifications away and went home: a faint grain of LOW_TICKs
 * while something is held back ({@link #tension}), and one CLICK at 0.7 the moment it lets go or
 * sticks again ({@link #threshold}). Those are vibration primitives, which only the Vibrator plays;
 * a phone without them gets the platform's threshold constant and no grain.</p>
 *
 * <p>performHapticFeedback needs no permission and follows the system's touch-feedback setting,
 * so a phone with vibration off stays silent; the primitives check the same setting themselves and
 * play as touch feedback, which the system scales or mutes with the touch intensity.</p>
 */
public final class Haptics {

    /**
     * The grain: five LOW_TICKs, at most one burst per 60 ms, scaled like SystemUI's notification
     * pull (MagneticNotificationRowManagerImpl: 0.2 * n^1.27, then ^(1/0.89) for perception, where
     * n reaches 0.5 at the detach point). It is barely there - the Pixel's own peaks at ~0.06.
     */
    private static final int TENSION_TICKS = 5;
    private static final long TENSION_INTERVAL_MS = 60;
    private static final float TENSION_GAIN = 0.2f;
    /** SystemUI's SWIPE_THRESHOLD_INDICATOR token: one CLICK primitive at 0.7. */
    private static final float THRESHOLD_CLICK_SCALE = 0.7f;
    /**
     * No grain this soon after a click: a new vibration cancels the one playing, and a grain
     * started with the click (the same touch event that crossed the line back) cut it after 1-5 ms
     * - the owner felt the click come back only sometimes (Pixel vibrator log: cancelled_superseded).
     */
    private static final long CLICK_GUARD_MS = 100;

    /** A click right after a tap's is the same press (a like clicks itself as it lands). */
    private static final long TAP_GUARD_MS = 80;

    private static long sLastTensionAt;
    private static long sLastTapAt;
    /** Weak: a window detaching mid-touch must not pin its whole view tree (and Activity) here. */
    @Nullable
    private static WeakReference<View> sTapTarget;
    private static float sDownX;
    private static float sDownY;
    private static final int[] sLocation = new int[2];
    private static long sLastThresholdAt;
    private static boolean sProbed;
    @Nullable
    private static Vibrator sComposer;

    private Haptics() {
    }

    /** MEETUBE(haptics): Settings > App > Haptics. Every vibration of the app asks this first. */
    public static boolean isOn(@NonNull Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).getBoolean("haptics", true);
    }

    public static void setOn(@NonNull Context context, boolean on) {
        context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).edit().putBoolean("haptics", on).apply();
    }

    /** A tick as a swipe pages to the next or previous short; on by default, its own switch under Haptics. */
    public static boolean shortsSwipe(@NonNull Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).getBoolean("haptics_shorts", true);
    }

    public static void setShortsSwipe(@NonNull Context context, boolean on) {
        context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).edit().putBoolean("haptics_shorts", on).apply();
    }

    /**
     * MEETUBE(issue #409): Settings > Customization > Effects > Haptics > Strength. Strong is the
     * app as it always felt (the platform's own clicks, full-strength buzzes). Light and Medium
     * scale every buzz and play taps as a scaled CLICK primitive; a phone without primitives can
     * not scale the platform's click, so Light plays its lightest constant there instead.
     */
    public static final int LIGHT = 0;
    public static final int MEDIUM = 1;
    public static final int STRONG = 2;

    public static int strength(@NonNull Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).getInt("haptics_strength", LIGHT);
    }

    public static void setStrength(@NonNull Context context, int strength) {
        context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).edit().putInt("haptics_strength", strength).apply();
    }

    private static float scale(Context context) {
        switch (strength(context)) {
            case LIGHT:
                return 0.3f;
            case MEDIUM:
                return 0.6f;
            default:
                return 1f;
        }
    }

    /** A tap's click at the chosen strength ({@code weight} of a full click); Strong is the platform's own. */
    private static void play(View view, int constant, float weight) {
        int strength = strength(view.getContext());
        if (strength != STRONG) {
            Vibrator composer = composer(view);
            if (composer != null) {
                vibrate(composer, VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, weight * scale(view.getContext()))
                        .compose());
                return;
            }
            if (strength == LIGHT) {
                constant = HapticFeedbackConstants.CLOCK_TICK;
            }
        }
        view.performHapticFeedback(constant);
    }

    /** Settings' strength picker: one tap's click at the strength just picked, so it can be felt. */
    public static void preview(@NonNull Context context) {
        if (!isOn(context)) {
            return;
        }
        Vibrator composer = composer(context);
        if (composer != null) {
            vibrate(composer, VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale(context)).compose());
            return;
        }
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 26 && vibrator != null && vibrator.hasVibrator()) { // #419: VibrationEffect is 8+
                vibrator.vibrate(VibrationEffect.createOneShot(20, amplitude(context, 255)));
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static int amplitude(Context context, int full) {
        return Math.max(1, Math.round(full * scale(context)));
    }

    /** A boundary crossed while dragging (a chapter on the seek bar, a zoom snap). */
    public static void tick(@Nullable View view) {
        if (view != null && isOn(view.getContext())) {
            // SEGMENT_TICK is the platform's name for exactly this (API 34); before it,
            // CONTEXT_CLICK is the constant that plays the same light TICK effect.
            play(view, Build.VERSION.SDK_INT >= 34
                    ? HapticFeedbackConstants.SEGMENT_TICK : HapticFeedbackConstants.CONTEXT_CLICK, 0.5f);
        }
    }

    /** A snap into a resting place, or an action taking effect (like, dislike). */
    public static void click(@Nullable View view) {
        if (view != null && isOn(view.getContext()) && SystemClock.uptimeMillis() - sLastTapAt > TAP_GUARD_MS) {
            play(view, HapticFeedbackConstants.VIRTUAL_KEY, 1f);
        }
    }

    /** Search results are in (MeeTube and MeeTune): two soft taps. No vibrator: CONFIRM. */
    public static void loaded(@Nullable View view) {
        if (view == null || !isOn(view.getContext())) {
            return;
        }
        Vibrator vibrator = (Vibrator) view.getContext().getSystemService(Context.VIBRATOR_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 26 && vibrator != null && vibrator.hasVibrator()) { // #419: VibrationEffect is 8+
                vibrator.vibrate(VibrationEffect.createWaveform(
                        new long[] {0, 40, 30, 40}, new int[] {0, amplitude(view.getContext(), 255), 0,
                                amplitude(view.getContext(), 255)}, -1));
                return;
            }
        } catch (RuntimeException ignored) {
        }
        view.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.CONTEXT_CLICK);
    }

    /**
     * MEETUBE(nav haptics): the bottom bar's buzz, YTXTube's feel: one short one-shot at a set
     * strength (tap 22 ms / 255, drag start 18 / 170, a tab crossed 16 / 170, let go 20 / 190),
     * firmer and crunchier than the platform's click. No vibrator: CLOCK_TICK.
     */
    public static void nav(@Nullable View view, long ms, int amplitude) {
        if (view == null || !isOn(view.getContext())) {
            return;
        }
        sLastTapAt = SystemClock.uptimeMillis(); // the tap's own VIRTUAL_KEY would only blur it
        Vibrator vibrator = (Vibrator) view.getContext().getSystemService(Context.VIBRATOR_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 26 && vibrator != null && vibrator.hasVibrator()) { // #419: VibrationEffect is 8+
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amplitude(view.getContext(), amplitude)));
                return;
            }
        } catch (RuntimeException ignored) {
            // fall through to the platform tick
        }
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    /** Press-and-hold switching a mode on. */
    public static void longPress(@Nullable View view) {
        if (view != null && isOn(view.getContext())) {
            play(view, HapticFeedbackConstants.LONG_PRESS, 1f);
        }
    }

    /**
     * A drag crossed the point where letting go acts ({@code engaged}), or came back behind it.
     * The Pixel plays the same click both ways; the platform fallback has a pair.
     */
    public static void threshold(@Nullable View view, boolean engaged) {
        if (view == null || !isOn(view.getContext())) {
            return;
        }
        sLastThresholdAt = SystemClock.uptimeMillis();
        Vibrator composer = composer(view);
        if (composer != null) {
            vibrate(composer, VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, THRESHOLD_CLICK_SCALE * scale(view.getContext()))
                    .compose());
        } else if (Build.VERSION.SDK_INT >= 34) {
            view.performHapticFeedback(engaged ? HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                    : HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE);
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    /**
     * Something is being pulled against a hold; {@code progress} is how far toward its threshold
     * (0..1). Call it on every move - it paces itself - and it stays silent where the phone has no
     * primitives: a platform tick every 60 ms would be a buzz, not a grain.
     */
    public static void tension(@Nullable View view, float progress) {
        if (view == null || progress <= 0f || !isOn(view.getContext())) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - sLastTensionAt < TENSION_INTERVAL_MS || now - sLastThresholdAt < CLICK_GUARD_MS) {
            return;
        }
        Vibrator composer = composer(view);
        if (composer == null) {
            return;
        }
        sLastTensionAt = now;
        double pulled = 0.5 * Math.min(1f, progress);
        float scale = (float) Math.min(1.0, Math.pow(TENSION_GAIN * Math.pow(pulled, 1.27), 1 / 0.89)) * scale(view.getContext());
        VibrationEffect.Composition grain = VibrationEffect.startComposition();
        for (int i = 0; i < TENSION_TICKS; i++) {
            grain.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale);
        }
        vibrate(composer, grain.compose());
    }

    /**
     * MEETUBE(haptics): feed a window's touches here; a tap (no drag, no long press) on an enabled
     * clickable view clicks. The view is found the way the touch is dispatched - topmost visible
     * child first, the deepest clickable one under the finger.
     */
    public static void onTouch(@Nullable View root, @NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sDownX = event.getX();
                sDownY = event.getY();
                sTapTarget = root != null ? new WeakReference<>(touchTarget(root, (int) sDownX, (int) sDownY)) : null;
                break;
            case MotionEvent.ACTION_MOVE:
                View tapTarget = sTapTarget != null ? sTapTarget.get() : null;
                if (tapTarget != null && Math.hypot(event.getX() - sDownX, event.getY() - sDownY)
                        > ViewConfiguration.get(tapTarget.getContext()).getScaledTouchSlop()) {
                    sTapTarget = null; // a scroll or a drag, not a tap
                }
                break;
            case MotionEvent.ACTION_UP:
                View target = sTapTarget != null ? sTapTarget.get() : null;
                sTapTarget = null;
                boolean held = event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout();
                if (target != null && isOn(target.getContext()) && target.isEnabled() && target.isClickable() && target.isHapticFeedbackEnabled()
                        && !(target instanceof EditText) && !(held && target.isLongClickable())
                        && !(target instanceof com.google.android.material.navigation.NavigationBarItemView)) { // its own crunch
                    sLastTapAt = SystemClock.uptimeMillis();
                    play(target, HapticFeedbackConstants.VIRTUAL_KEY, 1f);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                sTapTarget = null;
                break;
            default:
                break;
        }
    }

    /** MEETUBE(haptics): a dialog's or sheet's taps click like the screens' do. Returns the dialog. */
    @NonNull
    public static <T extends Dialog> T watch(@NonNull T dialog) {
        Window window = dialog.getWindow();
        if (window == null) {
            return dialog;
        }
        Window.Callback callback = window.getCallback();
        window.setCallback((Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                    if ("dispatchTouchEvent".equals(method.getName())) {
                        onTouch(window.peekDecorView(), (MotionEvent) args[0]);
                    } else if ("onAttachedToWindow".equals(method.getName())) {
                        if (dialog instanceof com.google.android.material.bottomsheet.BottomSheetDialog) {
                            SheetGlass.frost(dialog); // MEETUBE(glass): every sheet passes through here
                        } else if (dialog instanceof androidx.appcompat.app.AlertDialog) {
                            SheetGlass.frostAlert(dialog); // and every alert
                        }
                        FocusRing.install(window); // MEETUBE(tv): and every dialog
                        FocusRing.focusFirstRow(window);
                    }
                    try {
                        return method.invoke(callback, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }));
        return dialog;
    }

    /** MEETUBE(haptics): a popup menu's taps click too. */
    public static void watch(@NonNull PopupWindow popup) {
        popup.setTouchInterceptor((v, event) -> {
            onTouch(v, event);
            return false;
        });
    }

    @Nullable
    private static View touchTarget(View view, int x, int y) {
        if (view.getVisibility() != View.VISIBLE) {
            return null;
        }
        view.getLocationInWindow(sLocation);
        if (x < sLocation[0] || y < sLocation[1]
                || x >= sLocation[0] + view.getWidth() || y >= sLocation[1] + view.getHeight()) {
            return null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View hit = touchTarget(group.getChildAt(i), x, y);
                if (hit != null) {
                    return hit;
                }
            }
        }
        // A disabled clickable view still takes the touch (and stays silent).
        return view.isClickable() || view.isLongClickable() ? view : null;
    }

    /** The vibrator when it can compose primitives and touch feedback is on, else null. */
    @Nullable
    private static Vibrator composer(View view) {
        return view.isHapticFeedbackEnabled() ? composer(view.getContext()) : null;
    }

    @Nullable
    private static Vibrator composer(Context context) {
        if (Build.VERSION.SDK_INT < 33) {
            return null;
        }
        if (Settings.System.getInt(context.getContentResolver(),
                Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) {
            return null;
        }
        if (!sProbed) {
            sProbed = true;
            VibratorManager manager = context.getApplicationContext().getSystemService(VibratorManager.class);
            Vibrator vibrator = manager != null ? manager.getDefaultVibrator() : null;
            if (vibrator != null && vibrator.hasVibrator() && vibrator.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                sComposer = vibrator;
            }
        }
        return sComposer;
    }

    private static void vibrate(Vibrator vibrator, VibrationEffect effect) {
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
        }
    }
}
