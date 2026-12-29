package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.ThemeMode;

/** Album-art-derived colours for StreamCloud Music only. */
final class MusicDynamicTheme {
    private static final String KEY_ENABLED = "music_dynamic_theme";
    private static final int HUE_BINS = 24;
    private static final int SATURATION_BINS = 4;
    private static final int LIGHTNESS_BINS = 4;

    private MusicDynamicTheme() {
    }

    static boolean enabled(Context context) {
        return StreamCloudMusic.prefs(context).getBoolean(KEY_ENABLED, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        StreamCloudMusic.prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /**
     * Picks the most common colourful region from the small software bitmap Glide gives us. Black
     * borders, white text and low-saturation backgrounds do not outweigh the album's actual colour.
     */
    static int accent(Bitmap bitmap, Context context) {
        if (bitmap == null || bitmap.getWidth() == 0 || bitmap.getHeight() == 0) return 0;

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        try {
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        } catch (RuntimeException ignored) {
            return 0;
        }

        int bins = HUE_BINS * SATURATION_BINS * LIGHTNESS_BINS;
        int[] counts = new int[bins];
        long[] red = new long[bins];
        long[] green = new long[bins];
        long[] blue = new long[bins];
        float[] hsl = new float[3];
        for (int y = 0; y < height; y += 2) {
            for (int x = 0; x < width; x += 2) {
                int color = pixels[y * width + x];
                if (Color.alpha(color) < 180) continue;
                ColorUtils.colorToHSL(color, hsl);
                if (hsl[1] < 0.16f || hsl[2] < 0.10f || hsl[2] > 0.92f) continue;

                int hue = Math.min(HUE_BINS - 1, (int) (hsl[0] / 360f * HUE_BINS));
                int saturation = Math.min(SATURATION_BINS - 1, (int) (hsl[1] * SATURATION_BINS));
                int lightness = Math.min(LIGHTNESS_BINS - 1, (int) (hsl[2] * LIGHTNESS_BINS));
                int bin = (hue * SATURATION_BINS + saturation) * LIGHTNESS_BINS + lightness;
                counts[bin]++;
                red[bin] += Color.red(color);
                green[bin] += Color.green(color);
                blue[bin] += Color.blue(color);
            }
        }

        int best = -1;
        double bestScore = 0;
        for (int bin = 0; bin < bins; bin++) {
            if (counts[bin] == 0) continue;
            float averageLight = averageLight(red[bin], green[bin], blue[bin], counts[bin]);
            float averageSaturation = averageSaturation(red[bin], green[bin], blue[bin], counts[bin]);
            double lightWeight = 1.0 - Math.min(0.8, Math.abs(averageLight - 0.55f) * 1.25);
            double score = counts[bin] * (0.45 + averageSaturation) * lightWeight;
            if (score > bestScore) {
                bestScore = score;
                best = bin;
            }
        }
        if (best < 0) return 0;

        int color = Color.rgb((int) (red[best] / counts[best]),
                (int) (green[best] / counts[best]), (int) (blue[best] / counts[best]));
        ColorUtils.colorToHSL(color, hsl);
        hsl[1] = Math.max(0.48f, Math.min(0.82f, hsl[1]));
        hsl[2] = ThemeMode.isLight(context) ? 0.42f : 0.66f;
        return ColorUtils.HSLToColor(hsl);
    }

    static int background(Context context, int accent) {
        int base = ContextCompat.getColor(context, R.color.mobile_color_background);
        return ColorUtils.blendARGB(base, accent, ThemeMode.isLight(context) ? 0.045f : 0.12f);
    }

    static int glassTint(int baseTint, int accent) {
        return ColorUtils.blendARGB(baseTint, accent, 0.16f);
    }

    private static float averageLight(long red, long green, long blue, int count) {
        float r = red / (float) count / 255f;
        float g = green / (float) count / 255f;
        float b = blue / (float) count / 255f;
        return (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) * 0.5f;
    }

    private static float averageSaturation(long red, long green, long blue, int count) {
        float r = red / (float) count / 255f;
        float g = green / (float) count / 255f;
        float b = blue / (float) count / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float light = (max + min) * 0.5f;
        float delta = max - min;
        return delta == 0f ? 0f : delta / (1f - Math.abs(2f * light - 1f));
    }
}
