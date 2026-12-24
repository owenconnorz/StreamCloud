package com.newtube.mobile.player;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;

import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.mylogger.Log;

/** MEETUBE(issue #177): optional effects on the main player's session; failures never stop audio. */
public final class AudioEffects {
    private static final String TAG = AudioEffects.class.getSimpleName();
    @Nullable private static AudioEffects sCurrent;

    private final Context mContext;
    @Nullable private Equalizer mEqualizer;
    @Nullable private LoudnessEnhancer mEnhancer;
    private int mSessionId;
    /** MEETUBE(issue #653): everything plays boosted; 1 is the untouched sound. */
    static final float FULL_VOLUME = com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController.FULL_VOLUME;
    private float mVolume = FULL_VOLUME;
    /** MEETUNE(crossfade, issue #444): the fade over {@link #mVolume}; the boost fades with it. */
    private float mFade = 1f;
    /** The crossfade tail's boost and the volume it was set for (see {@link #fadeTail}). */
    @Nullable private static androidx.media3.exoplayer.ExoPlayer sTail;
    @Nullable private static LoudnessEnhancer sTailBoost;
    private static float sTailVolume = 1f;
    /** MEETUBE(issue #485): the audio session every main player of this process plays on. */
    private static int sSharedSessionId;

    AudioEffects(Context context) {
        mContext = context.getApplicationContext();
        mVolume = com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController.fullVolume(mContext);
        sCurrent = this;
    }

    void attach(int sessionId) {
        if (mSessionId == sessionId) {
            return;
        }
        releaseEffects();
        announce(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, mSessionId);
        mSessionId = sessionId;
        if (sessionId <= 0) {
            return; // Never attach effects to the deprecated global output session (0).
        }
        announce(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, sessionId);
        // Each effect only once its switch is on, as on the crossfade tail. Since #655 the session is
        // the one heard, and an always-on flat equalizer silenced or broke up the sound on some phones.
        ensureEqualizer();
        applyEqualizer(mContext, mEqualizer, AudioPreferences.isEqualizerEnabled(mContext));
        setVolume(mVolume);
        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("audio-fx session=" + sessionId
                + " eq=" + (mEqualizer != null) + " boost=" + (mEnhancer != null));
    }

    private void ensureEqualizer() {
        if (mEqualizer == null && mSessionId > 0 && AudioPreferences.isEqualizerEnabled(mContext)) {
            try {
                mEqualizer = new Equalizer(0, mSessionId);
            } catch (RuntimeException e) {
                Log.w(TAG, "Equalizer unavailable: " + e);
            }
        }
    }

    void setVolume(float volume) {
        mVolume = volume;
        applyBoost();
    }

    /**
     * MEETUNE(crossfade, issue #444): the player's own volume goes in BEFORE the boost's limiter, so
     * boosted, a song faded to a third still came out as loud: the fade has to take the boost down too.
     */
    void setFade(float fade) {
        mFade = fade;
        applyBoost();
    }

    /** What the enhancer was last set to, its switch in the sign: each set is a binder call to the
     * audio server, which held the main thread ~185 ms while it built a track, and the fade ramp
     * sets it every 16 ms. */
    private int mBoostMb = -1;

    private void applyBoost() {
        if (mEnhancer == null && mSessionId > 0 && boosts(mVolume)) {
            try {
                mEnhancer = new LoudnessEnhancer(mSessionId);
                mBoostMb = -1; // a new effect: the next apply sets it
            } catch (RuntimeException e) {
                Log.w(TAG, "Volume boost unavailable: " + e);
            }
        }
        if (mEnhancer != null) {
            int mb = boostMb(mVolume * mFade);
            int key = boosts(mVolume) ? mb : -2 - mb;
            if (key == mBoostMb) return;
            mBoostMb = key;
            try {
                // MEETUBE(issue #272): +10 dB per doubling (2 = +10 dB), what the ear hears as twice as loud;
                // the amplitude's +6 dB was hardly heard once the effect's limiter met loud music.
                mEnhancer.setTargetGain(boostMb(mVolume * mFade));
                mEnhancer.setEnabled(boosts(mVolume));
            } catch (RuntimeException e) {
                Log.w(TAG, "Can't apply volume boost: " + e);
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    static int boostMb(float volume) {
        return volume > 1f ? (int) Math.round(1000 * Math.log(volume) / Math.log(2)) : 0;
    }

    private static boolean boosts(float volume) {
        return boostMb(volume) > 0;
    }

    /**
     * MEETUNE(crossfade): the main player's equalizer and volume boost on the crossfade tail's own
     * session (see {@link #tailSessionId}), released with it. Without them the outgoing song lost
     * the curve at the handoff, a jump in loudness and tone right where the blend starts.
     */
    static void attachTail(Context context, androidx.media3.exoplayer.ExoPlayer tail) {
        AudioEffects current = sCurrent;
        int sessionId = current != null ? newSession(context, tail) : 0;
        if (sessionId <= 0) {
            return;
        }
        Equalizer equalizer = null;
        LoudnessEnhancer enhancer = null;
        if (AudioPreferences.isEqualizerEnabled(context)) {
            try {
                equalizer = new Equalizer(0, sessionId);
                applyEqualizer(context, equalizer, true);
            } catch (RuntimeException e) {
                Log.w(TAG, "Tail equalizer unavailable: " + e);
            }
        }
        if (boosts(current.mVolume)) {
            try {
                enhancer = new LoudnessEnhancer(sessionId);
                enhancer.setTargetGain(boostMb(current.mVolume));
                enhancer.setEnabled(true);
            } catch (RuntimeException e) {
                Log.w(TAG, "Tail volume boost unavailable: " + e);
            }
        }
        Equalizer eq = equalizer;
        LoudnessEnhancer boost = enhancer;
        sTail = tail;
        sTailBoost = enhancer;
        sTailVolume = current.mVolume;
        tail.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
            @Override
            public void onPlayerReleased(@androidx.annotation.NonNull EventTime eventTime) {
                if (sTail == tail) {
                    sTail = null;
                    sTailBoost = null;
                }
                releaseEqualizer(eq);
                if (boost != null) {
                    try {
                        boost.release();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Can't release tail volume boost: " + e);
                    }
                }
            }
        });
    }

    /** A session id of {@code player}'s own, known now: a new player's reads 0 until media3 makes one in the background. */
    private static int newSession(Context context, androidx.media3.exoplayer.ExoPlayer player) {
        AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        int id = manager != null ? manager.generateAudioSessionId() : 0;
        if (id > 0) {
            useSession(player, id);
        }
        return Math.max(0, id);
    }

    /**
     * MEETUBE(issue #655): media3 1.10 makes a new player's own session on a background thread. Set
     * before that lands, ours was kept as the player's id while the renderers got media3's, so the
     * sound played on a session with no equalizer or boost on it. Set once media3's is in.
     */
    public static void useSession(androidx.media3.exoplayer.ExoPlayer player, int id) {
        if (player.getAudioSessionId() != androidx.media3.common.C.AUDIO_SESSION_ID_UNSET) {
            player.setAudioSessionId(id);
            return;
        }
        player.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onAudioSessionIdChanged(int generated) {
                player.removeListener(this);
                player.setAudioSessionId(id);
            }
        });
    }

    /**
     * MEETUBE(issue #655): the equalizer switched on before its session had any sound stayed off on
     * the phone (getEnabled() false, never processed); switched on again once the sound plays.
     */
    void onSoundStarted() {
        try {
            if (mEqualizer != null && !mEqualizer.getEnabled()) {
                mEqualizer.setEnabled(true);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Can't enable equalizer: " + e);
        }
    }

    /**
     * MEETUBE(issue #653): the same boost on a player of its own (Home's previews, the translated
     * voice, Android Auto), so all sound is equally loud. Call it before the player plays.
     */
    public static void boost(Context context, androidx.media3.exoplayer.ExoPlayer player) {
        if (!AudioPreferences.isVolumeBoostEnabled(context)) {
            return; // Volume boost off: as recorded, like the main player
        }
        int sessionId = newSession(context, player);
        if (sessionId <= 0) {
            return;
        }
        try {
            LoudnessEnhancer enhancer = new LoudnessEnhancer(sessionId);
            player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
                @Override
                public void onPlayerReleased(@androidx.annotation.NonNull EventTime eventTime) {
                    try {
                        enhancer.release();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Can't release volume boost: " + e);
                    }
                }
            });
            enhancer.setTargetGain(boostMb(FULL_VOLUME));
            enhancer.setEnabled(true);
        } catch (RuntimeException e) {
            Log.w(TAG, "Volume boost unavailable: " + e);
        }
    }

    /**
     * MEETUNE(crossfade, issue #444): the outgoing song at {@code fade} of {@code base} (its volume
     * before any fade), its boost faded with it as the main player's ({@link #setFade}).
     */
    public static void fadeTail(androidx.media3.exoplayer.ExoPlayer tail, float base, float fade) {
        float volume = tail == sTail ? sTailVolume : 1f;
        if (volume <= 0f) {
            tail.setVolume(0f);
            return;
        }
        tail.setVolume(base * Math.min(1f, volume * fade) / Math.min(1f, volume));
        LoudnessEnhancer boost = tail == sTail ? sTailBoost : null;
        if (boost != null) {
            try {
                boost.setTargetGain(boostMb(volume * fade));
            } catch (RuntimeException e) {
                Log.w(TAG, "Can't fade tail volume boost: " + e);
            }
        }
    }

    public static void reapplyEqualizer() {
        AudioEffects current = sCurrent;
        if (current != null) {
            current.ensureEqualizer();
            applyEqualizer(current.mContext, current.mEqualizer,
                    AudioPreferences.isEqualizerEnabled(current.mContext));
        }
    }

    private static void applyEqualizer(Context context, @Nullable Equalizer equalizer, boolean enabled) {
        if (equalizer == null) {
            return;
        }
        try {
            // MEETUBE(eq switch): the effect stays on and Off is a flat curve. setEnabled() rebuilds
            // the phone's effect chain, which dropped the sound for about a second on every switch.
            int preset = AudioPreferences.getPreset(context);
            if (!enabled) {
                for (short band = 0; band < equalizer.getNumberOfBands(); band++) {
                    equalizer.setBandLevel(band, (short) 0);
                }
            } else if (preset >= 0 && preset < equalizer.getNumberOfPresets()) {
                equalizer.usePreset((short) preset);
            } else if (preset == AudioPreferences.BASS_BOOST) {
                short[] range = equalizer.getBandLevelRange();
                for (short band = 0; band < equalizer.getNumberOfBands(); band++) {
                    int level = bassBoost(equalizer.getCenterFreq(band) / 1000f);
                    equalizer.setBandLevel(band, (short) Math.max(range[0], Math.min(range[1], level)));
                }
            } else {
                short[] range = equalizer.getBandLevelRange();
                short[] levels = AudioPreferences.getCustomLevels(context, equalizer.getNumberOfBands());
                for (short band = 0; band < levels.length; band++) {
                    equalizer.setBandLevel(band, (short) Math.max(range[0], Math.min(range[1], levels[band])));
                }
            }
            if (!equalizer.getEnabled()) {
                equalizer.setEnabled(true); // once, at attach, before the sound starts
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Can't apply equalizer: " + e);
        }
    }

    /** MeeTune's Bass boost curve (+6 dB at 60 Hz, +4 at 150, +1 at 400, flat from 1 kHz), in millibels at {@code hz}. */
    static int bassBoost(float hz) {
        float[] at = {60, 150, 400, 1000};
        int[] mb = {600, 400, 100, 0};
        if (hz <= at[0]) return mb[0];
        for (int i = 1; i < at.length; i++) {
            if (hz <= at[i]) { // straight between the points on a log scale, as an ear hears it
                double t = Math.log(hz / at[i - 1]) / Math.log(at[i] / at[i - 1]);
                return (int) Math.round(mb[i - 1] + t * (mb[i] - mb[i - 1]));
            }
        }
        return 0;
    }

    /** Device bands/presets and the configured curve, even when the equalizer is switched off. */
    public static final class Bands {
        public final int minLevel;
        public final int maxLevel;
        public final int[] frequencies;
        public final short[] levels;
        public final String[] presets;

        private Bands(short[] range, int[] frequencies, short[] levels, String[] presets) {
            minLevel = range[0];
            maxLevel = range[1];
            this.frequencies = frequencies;
            this.levels = levels;
            this.presets = presets;
        }
    }

    @Nullable
    public static Bands bands(Context context) {
        AudioEffects current = sCurrent;
        // Switched off, the live equalizer is flat: the configured curve comes from the probe below.
        if (current != null && current.mEqualizer != null && AudioPreferences.isEqualizerEnabled(context)) {
            return readBands(current.mEqualizer);
        }
        // Settings can be opened before a video: query a private, silent session and release it.
        Equalizer probe = null;
        try {
            AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            int sessionId = manager != null ? manager.generateAudioSessionId() : 0;
            if (sessionId <= 0) {
                return null;
            }
            probe = new Equalizer(0, sessionId);
            applyEqualizer(context, probe, true); // a private silent session: the curve, never heard
            return readBands(probe);
        } catch (RuntimeException e) {
            Log.w(TAG, "Can't query equalizer: " + e);
            return null;
        } finally {
            releaseEqualizer(probe);
        }
    }

    @Nullable
    private static Bands readBands(Equalizer equalizer) {
        try {
            short[] range = equalizer.getBandLevelRange();
            int[] frequencies = new int[equalizer.getNumberOfBands()];
            if (frequencies.length == 0 || range.length < 2 || range[0] >= range[1]) {
                return null;
            }
            short[] levels = new short[frequencies.length];
            for (short band = 0; band < frequencies.length; band++) {
                frequencies[band] = equalizer.getCenterFreq(band);
                levels[band] = equalizer.getBandLevel(band);
            }
            String[] presets = new String[equalizer.getNumberOfPresets()];
            for (short preset = 0; preset < presets.length; preset++) {
                presets[preset] = equalizer.getPresetName(preset);
            }
            return new Bands(range, frequencies, levels, presets);
        } catch (RuntimeException e) {
            Log.w(TAG, "Can't read equalizer bands: " + e);
            return null;
        }
    }

    void release() {
        if (sCurrent == this) {
            sCurrent = null;
        }
        releaseEffects();
        announce(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, mSessionId);
        mSessionId = 0;
    }

    /**
     * MEETUBE(dolby-session): tells the phone's own effect engines (Dolby Atmos / Dolby Audio on the
     * phones that ship it, Wavelet, OEM sound modes) about the main player's session, so the system's
     * Dolby switch shapes MeeTube too, like it does Spotify and YT Music. Without it they never attach.
     */
    private void announce(String action, int sessionId) {
        if (sessionId <= 0 || sessionId == sSharedSessionId) {
            return; // the shared session is announced once and stays open (sharedSessionId)
        }
        send(mContext, action, sessionId);
    }

    /**
     * MEETUBE(issue #485): one session for every main player, opened to the phone's sound engine once.
     * The open broadcast is delivered late, so a fresh session per player had Xiaomi's headphone
     * effects (and Dolby) join after the sound started: a loud pop at the start of every video opened
     * by hand, never on autoplay (same player, same session). On this session they are already there.
     */
    static int sharedSessionId(Context context) {
        if (sSharedSessionId <= 0) {
            AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            int id = manager != null ? manager.generateAudioSessionId() : 0;
            if (id > 0) {
                send(context.getApplicationContext(), AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, id);
                sSharedSessionId = id;
            }
        }
        return sSharedSessionId;
    }

    private static void send(Context context, String action, int sessionId) {
        try {
            context.sendBroadcast(new Intent(action)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName())
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC));
        } catch (RuntimeException e) {
            Log.w(TAG, "Can't announce audio session: " + e);
        }
    }

    /**
     * The session the crossfade's tail (the outgoing song's ending) plays on: the main one, so the
     * phone's Dolby keeps shaping it through the blend; 0 (its own) while the equalizer or the volume
     * boost is working, as two players on one session make the platform rebuild that chain as the
     * tail comes and goes (Prism measured it with its equalizer).
     */
    static int tailSessionId(Context context) {
        AudioEffects current = sCurrent;
        if (current == null || AudioPreferences.isEqualizerEnabled(context) || boosts(current.mVolume)) {
            return 0;
        }
        return current.mSessionId;
    }

    private void releaseEffects() {
        releaseEqualizer(mEqualizer);
        mEqualizer = null;
        if (mEnhancer != null) {
            try {
                mEnhancer.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "Can't release volume boost: " + e);
            }
            mEnhancer = null;
        }
    }

    private static void releaseEqualizer(@Nullable Equalizer equalizer) {
        if (equalizer != null) {
            try {
                equalizer.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "Can't release equalizer: " + e);
            }
        }
    }
}
