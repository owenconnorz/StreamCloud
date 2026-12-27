package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.nio.ByteBuffer;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * MEETUNE: Slowed + reverb for MeeTune songs. The speed is MeeTune's own song speed ({@link MeeTune#speed}),
 * and while this is on the pitch follows it (the slowed sound) unless Keep original pitch is on. The
 * processor adds a hall reverb (Freeverb's combs and allpasses) and a bass shelf below ~120 Hz, only on
 * MeeTune songs; off, or a MeeTube video, it is an untouched copy. Changes glide in over ~50 ms.
 */
class StreamCloudMusicSlowedBase {
    static final float[] SLOWED = {0.85f, 0.4f, 0.2f};
    static final float[] NIGHTCORE = {1.25f, 0f, 0f};

    /** Read on the audio thread: the reverb and bass amounts, 0..1, already 0 when off. */
    private static volatile float sReverb = -1f;
    private static volatile float sBass;
    private static final CopyOnWriteArrayList<Runnable> sListeners = new CopyOnWriteArrayList<>();

    protected StreamCloudMusicSlowedBase() {
    }

    public static AudioProcessor processor(Context context) {
        load(context);
        return new Processor();
    }

    private static SharedPreferences prefs(Context context) {
        return StreamCloudMusic.prefs(context);
    }

    private static void load(Context context) {
        boolean on = isOn(context);
        sReverb = on ? reverb(context) : 0f;
        sBass = on ? bass(context) : 0f;
    }

    /** Picked in the sheet and not turned Off; the chip shows it only when it changes something. */
    public static boolean isOn(Context context) {
        return prefs(context).getBoolean("slowed_on", false);
    }

    public static boolean isActive(Context context) {
        return isOn(context) && (StreamCloudMusic.speed(context) != 1f || reverb(context) > 0f || bass(context) > 0f);
    }

    static float reverb(Context context) {
        return prefs(context).getFloat("slowed_reverb", SLOWED[1]);
    }

    static float bass(Context context) {
        return prefs(context).getFloat("slowed_bass", SLOWED[2]);
    }

    static boolean keepPitch(Context context) {
        return prefs(context).getBoolean("slowed_keep_pitch", false);
    }

    static void set(Context context, boolean on, float reverb, float bass, boolean keepPitch) {
        prefs(context).edit().putBoolean("slowed_on", on).putFloat("slowed_reverb", reverb)
                .putFloat("slowed_bass", bass).putBoolean("slowed_keep_pitch", keepPitch).apply();
        sReverb = on ? reverb : 0f;
        sBass = on ? bass : 0f;
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Runnable listener : sListeners) listener.run();
        });
    }

    /** MEETUNE: a song's pitch: the speed's while slowed (or 1 with Keep original pitch); {@code pitch} when off. */
    public static float pitch(Context context, float pitch) {
        if (!isOn(context)) return pitch;
        return keepPitch(context) ? 1f : StreamCloudMusic.speed(context);
    }

    /** For the chip: "0.85x · Reverb · Bass", what is changed. */
    static String label(Context context) {
        StringBuilder text = new StringBuilder();
        float speed = StreamCloudMusic.speed(context);
        if (speed != 1f) text.append(String.format(java.util.Locale.getDefault(), "%.2fx", speed).replace(".00x", "x"));
        if (reverb(context) > 0f) join(text).append(context.getString(R.string.streamcloud_music_slowed_reverb));
        if (bass(context) > 0f) join(text).append(context.getString(R.string.streamcloud_music_slowed_bass));
        return text.toString();
    }

    private static StringBuilder join(StringBuilder text) {
        return text.length() > 0 ? text.append(" · ") : text;
    }

    static void addListener(Runnable listener) {
        sListeners.addIfAbsent(listener);
    }

    static void removeListener(Runnable listener) {
        sListeners.remove(listener);
    }

    /** A processor with set amounts (tests). */
    static AudioProcessor processor(float reverb, float bass) {
        sReverb = reverb;
        sBass = bass;
        return new Processor();
    }

    static final class Processor extends BaseAudioProcessor {
        /** Freeverb's tunings at 44.1 kHz; the right ear's are 23 samples longer, for width. */
        private static final int[] COMBS = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        private static final int[] ALLPASSES = {556, 441, 341, 225};
        private static final int SPREAD = 23;
        private static final float FEEDBACK = 0.86f; // a large room: ~2.5 s tail
        private static final float DAMP = 0.3f;
        private static final float BASS_GAIN = 1.1f; // +6.6 dB at full

        boolean mFloat;
        private boolean mConfigured;
        private float mWet;
        private float mBassWet;
        private float mGlide;
        private float mLowCoef;
        private float mLowL;
        private float mLowR;
        private float[][] mCombL = new float[0][];
        private float[][] mCombR = new float[0][];
        private float[] mDampL = new float[COMBS.length];
        private float[] mDampR = new float[COMBS.length];
        private int[] mCombPosL = new int[COMBS.length];
        private int[] mCombPosR = new int[COMBS.length];
        private float[][] mApL = new float[0][];
        private float[][] mApR = new float[0][];
        private int[] mApPosL = new int[ALLPASSES.length];
        private int[] mApPosR = new int[ALLPASSES.length];

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            if (format.channelCount != 2
                    || format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
                return AudioFormat.NOT_SET; // inactive: passes through untouched
            }
            mConfigured = true;
            return format;
        }

        @Override
        protected void onFlush() {
            // A flush on the same stream (every speed change, a seek) keeps the tail, or each one clicks.
            if (!mConfigured) return;
            mConfigured = false;
            int rate = inputAudioFormat.sampleRate;
            mFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            mGlide = 1f - (float) Math.exp(-1.0 / (0.05 * rate));
            mLowCoef = (float) Math.exp(-2.0 * Math.PI * 120 / rate);
            mLowL = mLowR = 0f;
            float scale = rate / 44100f;
            mCombL = lines(COMBS, 0, scale);
            mCombR = lines(COMBS, SPREAD, scale);
            mApL = lines(ALLPASSES, 0, scale);
            mApR = lines(ALLPASSES, SPREAD, scale);
            java.util.Arrays.fill(mDampL, 0f);
            java.util.Arrays.fill(mDampR, 0f);
            java.util.Arrays.fill(mCombPosL, 0);
            java.util.Arrays.fill(mCombPosR, 0);
            java.util.Arrays.fill(mApPosL, 0);
            java.util.Arrays.fill(mApPosR, 0);
        }

        @Override
        protected void onReset() {
            mWet = 0f;
            mBassWet = 0f;
        }

        private static float[][] lines(int[] tunings, int spread, float scale) {
            float[][] out = new float[tunings.length][];
            for (int i = 0; i < tunings.length; i++) {
                out[i] = new float[Math.max(1, Math.round((tunings[i] + spread) * scale))];
            }
            return out;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) return;
            ByteBuffer output = replaceOutputBuffer(size);
            boolean music = StreamCloudMusicEq.isPlaying();
            float goal = music ? Math.max(0f, sReverb) : 0f;
            float bassGoal = music ? sBass : 0f;
            if (goal == 0f && mWet < 1e-4f && bassGoal == 0f && mBassWet < 1e-4f) {
                mWet = 0f;
                mBassWet = 0f;
                output.put(input);
                output.flip();
                return;
            }
            int frameBytes = mFloat ? 8 : 4;
            while (input.remaining() >= frameBytes) {
                mWet += (goal - mWet) * mGlide;
                mBassWet += (bassGoal - mBassWet) * mGlide;
                float l = read(input);
                float r = read(input);

                mLowL = l + (mLowL - l) * mLowCoef;
                mLowR = r + (mLowR - r) * mLowCoef;
                l += mLowL * BASS_GAIN * mBassWet;
                r += mLowR * BASS_GAIN * mBassWet;

                float in = (l + r) * 0.015f;
                float wetL = 0f;
                float wetR = 0f;
                for (int i = 0; i < COMBS.length; i++) {
                    wetL += comb(mCombL[i], mCombPosL, mDampL, i, in);
                    wetR += comb(mCombR[i], mCombPosR, mDampR, i, in);
                }
                for (int i = 0; i < ALLPASSES.length; i++) {
                    wetL = allpass(mApL[i], mApPosL, i, wetL);
                    wetR = allpass(mApR[i], mApPosR, i, wetR);
                }

                float w = mWet;
                float level = 1f / (1f + 0.35f * mBassWet);
                float dry = 1f - 0.4f * w;
                put(output, soft((l * dry + wetL * 1.6f * w) * level));
                put(output, soft((r * dry + wetR * 1.6f * w) * level));
            }
            output.flip();
        }

        private static float comb(float[] line, int[] pos, float[] damp, int i, float in) {
            int p = pos[i];
            float out = line[p];
            damp[i] = out * (1f - DAMP) + damp[i] * DAMP;
            line[p] = in + damp[i] * FEEDBACK;
            pos[i] = p + 1 == line.length ? 0 : p + 1;
            return out;
        }

        private static float allpass(float[] line, int[] pos, int i, float in) {
            int p = pos[i];
            float buffered = line[p];
            line[p] = in + buffered * 0.5f;
            pos[i] = p + 1 == line.length ? 0 : p + 1;
            return buffered - in;
        }

        /** Untouched up to 0.9, then bent so it never passes 1 (as Spatial's). */
        static float soft(float x) {
            float a = Math.abs(x);
            if (a <= 0.9f) return x;
            float over = a - 0.9f;
            float y = 0.9f + over / (1f + over * 10f);
            return x < 0 ? -y : y;
        }

        private float read(ByteBuffer input) {
            return mFloat ? input.getFloat() : input.getShort() / 32768f;
        }

        private void put(ByteBuffer output, float sample) {
            if (mFloat) {
                output.putFloat(sample);
            } else {
                output.putShort((short) Math.round(sample * 32767f));
            }
        }
    }
}
