// The sound effects of MeeTube TV's player (Settings › Playback, and the player's own menu): the TV's equalizer, with
// MeeTube's Bass boost beside its presets, and Spatial sound, a wider stereo made in the player's own audio chain. The page
// says what is chosen (window.MeeTubeVideo.effects); a change is heard at once. A failure here never stops the sound.
package io.yash.meetube.tv;

import android.media.MediaPlayer;
import android.media.audiofx.Equalizer;
import android.util.Log;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import org.json.JSONArray;

import java.nio.ByteBuffer;

final class Effects {
    private static final String TAG = "MeeTube";
    /** The equalizer's choices besides the TV's presets (0, 1, 2...): none at all, and MeeTube's own curve */
    static final int OFF = -1;
    static final int BASS_BOOST = -2;
    /** Spatial sound's amounts: Off, Light, Wide */
    private static final float[] AMOUNTS = { 0f, 0.5f, 1f };

    /** What is wanted (read on the audio thread too) */
    private volatile int wanted = OFF;
    private volatile float amount = 0f;
    private volatile float gain = 1f;
    private Equalizer equalizer;
    private int session;

    void choose(int equalizerChoice, int spatialChoice, int boostPercent) {
        wanted = equalizerChoice;
        gain = Math.max(100, Math.min(300, boostPercent)) / 100f;
        amount = AMOUNTS[Math.max(0, Math.min(AMOUNTS.length - 1, spatialChoice))];
    }

    /** The player's audio session is another one (or the first): the equalizer goes onto it */
    synchronized void session(int id) {
        if (id == session) {
            return;
        }
        release();
        session = id;
        apply();
    }

    /** The equalizer as wanted: none at all for Off (not a flat one), else on the player's session */
    synchronized void apply() {
        if (wanted == OFF) {
            release();
            return;
        }
        // (never the global output session, 0: it would change every app's sound)
        if (session <= 0) {
            return;
        }
        try {
            if (equalizer == null) {
                equalizer = new Equalizer(0, session);
            }
            if (wanted == BASS_BOOST) {
                short[] range = equalizer.getBandLevelRange();
                for (short band = 0; band < equalizer.getNumberOfBands(); band++) {
                    int level = bass(equalizer.getCenterFreq(band) / 1000f);
                    equalizer.setBandLevel(band, (short) Math.max(range[0], Math.min(range[1], level)));
                }
            } else if (wanted < equalizer.getNumberOfPresets()) {
                equalizer.usePreset((short) wanted);
            }
            equalizer.setEnabled(true);
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            // (a TV with no effect engine, or one that refuses this session)
            Log.w(TAG, "equalizer: " + e);
            release();
        }
    }

    synchronized void release() {
        if (equalizer != null) {
            try {
                equalizer.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "equalizer release: " + e);
            }
            equalizer = null;
        }
    }

    private static String names;

    /** The TV's presets' names, as a JSON list ("[]": this TV has no equalizer), read once from a silent session of
     * its own */
    static synchronized String presets() {
        if (names != null) {
            return names;
        }
        Equalizer probe = null;
        MediaPlayer silent = new MediaPlayer();
        JSONArray list = new JSONArray();
        try {
            probe = new Equalizer(0, silent.getAudioSessionId());
            for (short i = 0; i < probe.getNumberOfPresets(); i++) {
                list.put(probe.getPresetName(i));
            }
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            Log.w(TAG, "equalizer presets: " + e);
            list = new JSONArray();
        } finally {
            if (probe != null) {
                probe.release();
            }
            silent.release();
        }
        return names = list.toString();
    }

    /** MeeTube's Bass boost: +6 dB at 60 Hz, +4 at 150, +1 at 400, flat from 1 kHz, in millibels at hz */
    private static int bass(float hz) {
        float[] at = { 60, 150, 400, 1000 };
        int[] mb = { 600, 400, 100, 0 };
        if (hz <= at[0]) {
            return mb[0];
        }
        for (int i = 1; i < at.length; i++) {
            if (hz <= at[i]) {
                // (straight between the points on a log scale, as an ear hears it)
                double t = Math.log(hz / at[i - 1]) / Math.log(at[i] / at[i - 1]);
                return (int) Math.round(mb[i - 1] + t * (mb[i] - mb[i - 1]));
            }
        }
        return 0;
    }

    AudioProcessor spatial() {
        return new Spatial();
    }

    AudioProcessor boost() {
        return new Boost();
    }

    /** The volume boost (issue #59): every sample made louder, the loud peaks dipped in level so nothing clips (as
     * Spatial's): quiet talk gets the whole of it, a loud song little. A change glides in over ~50 ms. Any number of
     * channels, 16-bit; anything else passes by untouched (inactive). MeeTune has the same: MusicBoost.kt */
    private final class Boost extends BaseAudioProcessor {
        private float now = 1f;
        private float glide;
        private float limit = 1f;
        private int hold;
        private int holdFrames;
        private float release;
        private float[] frame = new float[2];

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            return format.encoding == C.ENCODING_PCM_16BIT ? format : AudioFormat.NOT_SET;
        }

        @Override
        protected void onFlush() {
            int rate = inputAudioFormat.sampleRate;
            glide = 1f - (float) Math.exp(-1.0 / (0.05 * rate));
            release = 1f - (float) Math.exp(-1.0 / (0.15 * rate));
            holdFrames = Math.round(0.03f * rate);
            hold = 0;
            limit = 1f;
            // (a start or a jump is at its level at once)
            now = gain;
            frame = new float[Math.max(1, inputAudioFormat.channelCount)];
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) {
                return;
            }
            ByteBuffer output = replaceOutputBuffer(size);
            float goal = gain;
            if (goal == 1f && Math.abs(now - 1f) < 1e-3f) {
                now = 1f;
                output.put(input);
                output.flip();
                return;
            }
            int channels = frame.length;
            while (input.remaining() >= 2 * channels) {
                now += (goal - now) * glide;
                float peak = 0f;
                for (int c = 0; c < channels; c++) {
                    frame[c] = input.getShort() / 32768f * now;
                    peak = Math.max(peak, Math.abs(frame[c]));
                }
                peak *= limit;
                if (peak > 0.95f) {
                    limit *= 0.95f / peak;
                    hold = holdFrames;
                } else if (hold > 0) {
                    hold--;
                } else {
                    limit += (1f - limit) * release;
                }
                for (int c = 0; c < channels; c++) {
                    output.putShort((short) Math.round(Math.max(-1f, Math.min(1f, frame[c] * limit)) * 32767f));
                }
            }
            output.flip();
        }
    }

    /** Spatial sound: the stereo difference made louder plus a dulled 15 ms crossfeed from the other side, at 0.82 to
     * make room, and loud peaks dipped in level so nothing clips. No head model: it is for speakers. A change glides in
     * over ~50 ms. Anything but 16-bit stereo passes by untouched (inactive), never an error that would stop the video */
    private final class Spatial extends BaseAudioProcessor {
        private float wet;
        private float glide;
        private float[] delayL = new float[1];
        private float[] delayR = new float[1];
        private int at;
        private float feedL;
        private float feedR;
        private float limit = 1f;
        private int hold;
        private int holdSamples;
        private float release;

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            return format.channelCount == 2 && format.encoding == C.ENCODING_PCM_16BIT ? format : AudioFormat.NOT_SET;
        }

        @Override
        protected void onFlush() {
            int rate = inputAudioFormat.sampleRate;
            glide = 1f - (float) Math.exp(-1.0 / (0.05 * rate));
            delayL = new float[Math.max(1, Math.round(0.015f * rate))];
            delayR = new float[delayL.length];
            at = 0;
            feedL = feedR = 0f;
            limit = 1f;
            hold = 0;
            holdSamples = Math.round(0.03f * rate);
            release = 1f - (float) Math.exp(-1.0 / (0.15 * rate));
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) {
                return;
            }
            ByteBuffer output = replaceOutputBuffer(size);
            float goal = amount;
            if (goal == 0f && wet < 1e-4f) {
                wet = 0f;
                output.put(input);
                output.flip();
                return;
            }
            while (input.remaining() >= 4) {
                float l = input.getShort() / 32768f;
                float r = input.getShort() / 32768f;
                wet += (goal - wet) * glide;
                feedL += 0.3f * (delayR[at] - feedL);
                feedR += 0.3f * (delayL[at] - feedR);
                delayL[at] = l;
                delayR[at] = r;
                at = at + 1 == delayL.length ? 0 : at + 1;
                float m = (l + r) * 0.5f;
                float s = (l - r) * 1.25f;
                l += ((m + s + 0.2f * feedL) * 0.82f - l) * wet;
                r += ((m - s + 0.2f * feedR) * 0.82f - r) * wet;
                float peak = Math.max(Math.abs(l), Math.abs(r)) * limit;
                if (peak > 0.9f) {
                    limit *= 0.9f / peak;
                    hold = holdSamples;
                } else if (hold > 0) {
                    hold--;
                } else {
                    limit += (1f - limit) * release;
                }
                output.putShort((short) Math.round(Math.max(-1f, Math.min(1f, l * limit)) * 32767f));
                output.putShort((short) Math.round(Math.max(-1f, Math.min(1f, r * limit)) * 32767f));
            }
            output.flip();
        }
    }
}
