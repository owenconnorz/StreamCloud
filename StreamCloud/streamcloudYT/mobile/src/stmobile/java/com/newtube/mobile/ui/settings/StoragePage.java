package com.newtube.mobile.ui.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.downloads.DownloadRegistry;
import com.newtube.mobile.player.Media3PlayerCache;
import com.newtube.mobile.ui.common.GlassDrawable;
import com.newtube.mobile.ui.common.NavLens;

import java.io.File;
import java.util.Collections;

/**
 * MEETUBE(storage): Settings > Storage - how full the phone is, what MeeTube takes (app, cache,
 * downloads, everything else) and a button that empties the cache. Downloads are never touched
 * here; they are deleted one by one on the Downloads screen.
 */
public final class StoragePage {

    private StoragePage() {
    }

    static SettingsPages.Page page(Context context) {
        String title = context.getString(R.string.mobile_settings_storage);
        java.util.List<SettingsRow> rows = new java.util.ArrayList<>();
        rows.add(SettingsRow.custom(title, (parent, page) -> card(parent.getContext())));
        // MEETUBE(issue #474): the cache clears itself when MeeTube opens past the size picked here.
        android.content.SharedPreferences prefs = prefs(context);
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_storage_auto_clear))
                .option(context, R.string.mobile_settings_storage_auto_clear_off, 0)
                .option("50 MB", 50).option("100 MB", 100).option("250 MB", 250).option("500 MB", 500) // the video cache stops at 512 MB itself
                .bind(() -> prefs.getInt(AUTO_CLEAR_MB, 0), mb -> prefs.edit().putInt(AUTO_CLEAR_MB, mb).apply()));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_storage_auto_clear_note)));
        // MEETUBE(stats): the greeting's time-spent stats, deleted on their own.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_stats_storage_header)));
        rows.add(SettingsRow.action(R.drawable.ic_settings_storage, context.getString(R.string.mobile_stats_delete),
                () -> context.getResources().getQuantityString(R.plurals.mobile_stats_delete_summary,
                        com.newtube.mobile.ui.common.UsageStats.daysKept(),
                        com.newtube.mobile.ui.common.UsageStats.daysKept()),
                page -> AppPages.confirm(page, R.string.mobile_stats_delete_confirm, R.string.mobile_stats_delete_body,
                        R.string.mobile_settings_clear, () -> {
                            com.newtube.mobile.ui.common.UsageStats.clear();
                            com.newtube.mobile.ui.common.MobileSnackbar.show(context, R.string.mobile_settings_cleared);
                            page.rebuild();
                        })));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_stats_private)));
        return new SettingsPages.Page(title, rows);
    }

    private static final String AUTO_CLEAR_MB = "auto_clear_mb";

    private static android.content.SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("storage", Context.MODE_PRIVATE);
    }

    /** MEETUBE(issue #474): at app start, before anything plays: the cache over the picked size is cleared. */
    public static void autoClear(Context context) {
        Context app = context.getApplicationContext();
        int mb = prefs(app).getInt(AUTO_CLEAR_MB, 0);
        if (mb <= 0) return;
        new Thread(() -> {
            if (clearable(app) > mb * 1024L * 1024L) clear(app);
        }, "StorageAutoClear").start();
    }

    /** Sizes, in bytes: app, cache, downloads, data. */
    private static long[] measure(Context context) {
        long app = new File(context.getApplicationInfo().sourceDir).length();
        long cache = size(context.getCacheDir()) + size(context.getExternalCacheDir());
        long downloads = size(DownloadRegistry.dir(context)) + size(DownloadRegistry.partsDir(context));
        long data = size(new File(context.getApplicationInfo().dataDir)) - size(context.getCacheDir()) - downloads;
        return new long[] {app, cache, downloads, Math.max(0, data)};
    }

    /** Below this the cache is "empty": the media cache's index and Glide's journal never go to zero. */
    private static final long EMPTY_BYTES = 512 * 1024;

    /** What the button can free: the cache, minus the bug-report log. */
    private static long clearable(Context context) {
        return size(context.getCacheDir()) + size(context.getExternalCacheDir())
                - size(new File(context.getCacheDir(), "diagnostics"));
    }

    private static long size(File file) {
        if (file == null) {
            return 0;
        }
        File[] children = file.listFiles();
        if (children == null) {
            return file.length();
        }
        long total = 0;
        for (File child : children) {
            total += size(child);
        }
        return total;
    }

    /** Everything in the cache folder but the bug-report log. */
    private static void clear(Context context) {
        Media3PlayerCache.clear(context);
        Glide.get(context).clearDiskCache();
        File media = Media3PlayerCache.dir(context);
        File[] children = context.getCacheDir().listFiles();
        if (children != null) {
            for (File child : children) {
                if (!child.equals(media) && !child.getName().equals("image_manager_disk_cache")
                        && !child.getName().equals("diagnostics")) {
                    delete(child);
                }
            }
        }
        delete(context.getExternalCacheDir());
    }

    private static void delete(File file) {
        if (file == null) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static View card(Context context) {
        LinearLayout root = Tiles.column(context);

        Tiles.heading(root, context.getString(R.string.mobile_settings_storage_device));
        int primary = ContextCompat.getColor(context, R.color.mobile_color_primary);
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        long total = fs.getTotalBytes();
        long available = fs.getAvailableBytes();
        GlowBar bar = new GlowBar(context, total > 0 ? (float) (total - available) / total : 0f);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 26));
        barParams.topMargin = dp(context, 4);
        root.addView(bar, barParams);
        TextView[] device = line(root, context.getString(R.string.mobile_settings_storage_used,
                size(context, total - available), size(context, total)), 8);
        device[0].setTypeface(com.newtube.mobile.ui.common.AppFont.bold(device[0].getContext()));
        device[1].setText(context.getString(R.string.mobile_settings_storage_free, size(context, available)));

        View divider = new View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.mobile_color_divider));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        dividerParams.topMargin = dividerParams.bottomMargin = dp(context, 16);
        root.addView(divider, dividerParams);

        TextView totalLine = Tiles.heading(root, context.getString(R.string.mobile_settings_storage_app));
        totalLine.setTextColor(primary);
        int[] labels = {R.string.mobile_settings_storage_app_size, R.string.mobile_settings_storage_cache,
                R.string.header_downloads, R.string.mobile_settings_storage_data};
        TextView[] values = new TextView[labels.length];
        TextView songs = null;
        for (int i = 0; i < labels.length; i++) {
            values[i] = line(root, context.getString(labels[i]), i == 0 ? 12 : 8)[1];
            if (i == 1) { // MEETUNE: the songs MeeTune cached, part of the cache above
                songs = line(root, context.getString(R.string.streamcloud_music_storage_songs), 8)[1];
            }
        }
        TextView songLine = songs;

        TextView clear = new TextView(context);
        clear.setText(R.string.mobile_settings_storage_clear);
        int onSurface = ContextCompat.getColor(context, R.color.mobile_color_on_surface);
        clear.setTextColor(onSurface);
        clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        clear.setTypeface(com.newtube.mobile.ui.common.AppFont.medium(clear.getContext()));
        clear.setGravity(Gravity.CENTER);
        clear.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_menu_delete, 0, 0, 0);
        clear.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(onSurface));
        clear.setCompoundDrawablePadding(dp(context, 8));
        clear.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
        // MEETUBE(glass): a plain frosted pill, the buttons' own tint; no source - the list it sits in is the glass source
        GlassDrawable.applyPage(clear, null, 0);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clearParams.topMargin = dp(context, 20);
        root.addView(clear, clearParams);
        TextView note = new TextView(context);
        note.setText(R.string.mobile_settings_storage_clear_note);
        note.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary));
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(context, 8), 0, 0);
        root.addView(note);

        Runnable refresh = () -> fill(context, root, totalLine, values, songLine, clear, note);
        clear.setOnClickListener(v -> {
            clear.setEnabled(false);
            Context app = context.getApplicationContext();
            new Thread(() -> {
                long before = measure(app)[1];
                clear(app);
                long freed = Math.max(0, before - measure(app)[1]);
                root.post(() -> {
                    Toast.makeText(context, context.getString(R.string.mobile_settings_storage_cleared, size(context, freed)),
                            Toast.LENGTH_SHORT).show();
                    refresh.run();
                });
            }, "StorageClear").start();
        });
        refresh.run();
        return root;
    }

    private static void fill(Context context, View root, TextView totalLine, TextView[] values, TextView songLine,
                             TextView clear, TextView note) {
        Context app = context.getApplicationContext();
        new Thread(() -> {
            long[] sizes = measure(app);
            long[] songs = Media3PlayerCache.songs(app);
            boolean empty = clearable(app) < EMPTY_BYTES;
            root.post(() -> {
                // MEETUBE(storage): nothing left to clear - say so with a joke, and the button rests
                clear.setEnabled(!empty);
                clear.setAlpha(empty ? 0.5f : 1f);
                clear.setText(empty ? R.string.mobile_settings_storage_clear_empty : R.string.mobile_settings_storage_clear);
                note.setText(empty ? R.string.mobile_settings_storage_clear_empty_note : R.string.mobile_settings_storage_clear_note);
                long total = 0;
                for (long bytes : sizes) total += bytes;
                long sum = total;
                totalLine.setVisibility(View.VISIBLE);
                // MEETUBE(storage): every number counts up from zero to its size, fast then easing to a stop.
                android.animation.ValueAnimator count = android.animation.ValueAnimator.ofFloat(0f, 1f);
                count.setDuration(1100);
                count.setInterpolator(new android.view.animation.DecelerateInterpolator(2.2f));
                count.addUpdateListener(a -> {
                    float f = (float) a.getAnimatedValue();
                    for (int i = 0; i < sizes.length; i++) {
                        values[i].setText(size(context, (long) (sizes[i] * f)));
                    }
                    totalLine.setText(context.getString(R.string.mobile_settings_storage_total, size(context, (long) (sum * f))));
                    int n = Math.round(songs[1] * f);
                    songLine.setText(context.getResources().getQuantityString(R.plurals.streamcloud_music_storage_songs_value,
                            n, size(context, (long) (songs[0] * f)), n));
                });
                count.start();
            });
        }, "StorageSize").start();
    }

    /** A label on the left and its value on the right; returns both. */
    private static TextView[] line(LinearLayout root, CharSequence label, int topDp) {
        Context context = root.getContext();
        LinearLayout row = new LinearLayout(context);
        TextView left = new TextView(context);
        left.setText(label);
        left.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary));
        left.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        TextView right = new TextView(context);
        right.setText("…");
        right.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
        right.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(right);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, topDp);
        root.addView(row, params);
        return new TextView[] {left, right};
    }

    /**
     * MEETUBE(storage): the device bar - a slim glass rail with the accent filling it to the used
     * share, a soft accent glow under the fill and a light sheen on its top; it fills in from empty
     * when the page opens. No glow on a weak phone.
     */
    private static final class GlowBar extends View {
        private static final float BAR_H = 8f;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final float mDp;
        private final int mAccent;
        private final int mRail;
        private final boolean mGlow;
        private final float mTarget;
        private float mShown;

        GlowBar(Context context, float fraction) {
            super(context);
            mDp = context.getResources().getDisplayMetrics().density;
            mAccent = ContextCompat.getColor(context, R.color.meetube_accent);
            mRail = ContextCompat.getColor(context, R.color.meetube_switch_off);
            mGlow = !NavLens.lowEnd(context);
            mTarget = Math.max(0f, Math.min(1f, fraction));
            if (mGlow && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                setLayerType(LAYER_TYPE_SOFTWARE, null); // shadow layers on shapes need P+ in hardware
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            ValueAnimator fill = ValueAnimator.ofFloat(0f, mTarget);
            fill.setDuration(900);
            fill.setInterpolator(new DecelerateInterpolator(2f));
            fill.addUpdateListener(a -> {
                mShown = (float) a.getAnimatedValue();
                invalidate();
            });
            fill.start();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float h = BAR_H * mDp;
            float r = h / 2f;
            float inset = 6 * mDp; // room for the glow at the ends
            float left = inset;
            float right = getWidth() - inset;
            float top = (getHeight() - h) / 2f;

            mPaint.setShader(null);
            mPaint.clearShadowLayer();
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mRail);
            mRect.set(left, top, right, top + h);
            canvas.drawRoundRect(mRect, r, r, mPaint);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(0.8f * mDp);
            mPaint.setColor(0x24FFFFFF);
            canvas.drawRoundRect(mRect, r, r, mPaint);

            if (mShown <= 0f) {
                return;
            }
            float end = Math.max(left + h, left + (right - left) * mShown);
            mRect.set(left, top, end, top + h);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mAccent);
            if (mGlow) {
                mPaint.setShadowLayer(6 * mDp, 0, 0, ColorUtils.setAlphaComponent(mAccent, 0xAA));
                canvas.drawRoundRect(mRect, r, r, mPaint);
                mPaint.clearShadowLayer();
            }
            mPaint.setShader(new LinearGradient(left, 0, end, 0,
                    ColorUtils.blendARGB(mAccent, Color.BLACK, 0.12f), ColorUtils.blendARGB(mAccent, Color.WHITE, 0.35f),
                    Shader.TileMode.CLAMP));
            canvas.drawRoundRect(mRect, r, r, mPaint);
            mPaint.setShader(null);
            // the sheen: a thin light line along the fill's upper half
            mPaint.setColor(0x40FFFFFF);
            mRect.set(left + r, top + 1.5f * mDp, end - r, top + 2.5f * mDp);
            if (mRect.width() > 0) {
                canvas.drawRoundRect(mRect, mDp / 2, mDp / 2, mPaint);
            }
        }
    }

    private static String size(Context context, long bytes) {
        return Formatter.formatShortFileSize(context, bytes);
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
