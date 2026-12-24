package com.newtube.mobile.player;

import android.content.Context;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/**
 * MEETUBE(issue #663): Stable volume, loud parts brought down and quiet ones up, run inside the
 * player's audio sink like {@link HeadphoneEq}. It was the system's DynamicsProcessing effect, and
 * on some phones (Xiaomi, Android 17) the sound stopped and beeped while it was on: a vendor's
 * effect plays as that vendor wrote it. Here it sounds the same on every phone, Android 7 included.
 * One slow full-band compressor, both channels on one level so the stereo image stays put.
 */
public final class StableVolume {
    private static final double THRESHOLD_DB = -30;
    private static final double RATIO = 3;
    private static final double KNEE_DB = 8;
    /** Makeup: speech sits where it was. */
    private static final double MAKEUP_DB = 8;
    private static final double ATTACK_MS = 15;
    private static final double RELEASE_MS = 400;

    private static volatile boolean sOn;

    private StableVolume() {
    }

    public static AudioProcessor processor(Context context) {
        sOn = AudioPreferences.isStableVolumeEnabled(context);
        return new Processor();
    }

    /** The switch, heard at once. */
    static void setEnabled(boolean on) {
        sOn = on;
    }

    /** dB in, dB of gain out (makeup included): the soft-knee curve. */
    static double gainDb(double levelDb) {
        double over = levelDb - THRESHOLD_DB;
        double out;
        if (2 * over < -KNEE_DB) {
            out = levelDb;
        } else if (2 * Math.abs(over) <= KNEE_DB) {
            double k = over + KNEE_DB / 2;
            out = levelDb + (1 / RATIO - 1) * k * k / (2 * KNEE_DB);
        } else {
            out = THRESHOLD_DB + over / RATIO;
        }
        return out - levelDb + MAKEUP_DB;
    }

    private static final class Processor extends BaseAudioProcessor {
        private double mAttack;
        private double mRelease;
        /** The smoothed level, dB; starts silent so the first loud frame is caught by the attack. */
        private double mLevelDb = -120;

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            if (format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
                return AudioFormat.NOT_SET; // inactive: passes through untouched
            }
            mAttack = Math.exp(-1000.0 / (ATTACK_MS * format.sampleRate));
            mRelease = Math.exp(-1000.0 / (RELEASE_MS * format.sampleRate));
            return format;
        }

        @Override
        protected void onFlush() {
            // Kept: Media3 flushes on every speed change, and a level from silence pumps.
        }

        @Override
        protected void onReset() {
            mLevelDb = -120;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) {
                return;
            }
            ByteBuffer output = replaceOutputBuffer(size);
            if (!sOn) {
                mLevelDb = -120;
                output.put(input);
                output.flip();
                return;
            }
            boolean isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            int bytes = isFloat ? 4 : 2;
            int channels = inputAudioFormat.channelCount;
            int frameBytes = bytes * channels;
            while (input.remaining() >= frameBytes) {
                int frame = input.position();
                double peak = 0;
                for (int c = 0; c < channels; c++) {
                    double x = isFloat ? input.getFloat() : input.getShort() / 32768.0;
                    peak = Math.max(peak, Math.abs(x));
                }
                double db = 20 * Math.log10(peak + 1e-6);
                double k = db > mLevelDb ? mAttack : mRelease;
                mLevelDb = k * mLevelDb + (1 - k) * db;
                double gain = Math.pow(10, gainDb(mLevelDb) / 20);
                input.position(frame);
                for (int c = 0; c < channels; c++) {
                    double x = isFloat ? input.getFloat() : input.getShort() / 32768.0;
                    // ponytail: a hard ceiling for transients faster than the attack; a look-ahead limiter if it's heard
                    double y = Math.max(-1, Math.min(1, x * gain));
                    if (isFloat) {
                        output.putFloat((float) y);
                    } else {
                        output.putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(y * 32768.0))));
                    }
                }
            }
            output.flip();
            input.position(input.limit());
        }
    }
}
