package io.yash.meetube.tv;

import androidx.media3.common.C;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.upstream.DefaultAllocator;

/** How much the player loads, as the page's own engines do (player/engine.ts, dash.ts): up to AHEAD_MS ahead of the
 * picture (or as far as mostUs says) while it holds no more than MOSTS in all, and in any case ALWAYS_MS ahead, so a dense part of a video
 * plays on; behind the picture BEHIND_MS for a jump back, but no more than BEHIND_BYTES of it (the media is held in
 * the app's own memory: a 4K video's 20 s would be most of it; at Medium that is at most a third of what the device lets
 * the app have, and what is behind the picture at most a quarter of that: keptBehind). The picture starts with
 * START_MS of media in, and RESTART_MS after it ran dry. */
final class Loading extends DefaultLoadControl {
    private static final int AHEAD_MS = 30000;
    /** Settings > Playback > Buffer size (issue #57): Small, Medium (the values here), Large, Extra large: how far ahead
     * (ms) and how much in all at most (bytes). The large ones may take more of the app's memory: LARGE_SHARE of what
     * the system gives it at all */
    private static final int[] AHEADS_MS = { 20000, AHEAD_MS, 60000, 120000 };
    private static final int[] MOSTS = { 32 << 20, 64 << 20, 128 << 20, 256 << 20 };
    private static final int MEDIUM = 1;
    private static final double LARGE_SHARE = 0.4;
    /** The size chosen (the page says it at its start, which may be before the player is made) */
    private static volatile int size = MEDIUM;
    private static final int ALWAYS_MS = 6000;
    private static final int BEHIND_MS = 20000;
    private static final long BEHIND_BYTES = 16 * 1024 * 1024;
    private static final int START_MS = 250;
    private static final int RESTART_MS = 1000;

    /** The playing formats' bits a second (0: not known) */
    volatile int bitrate;
    /** At most this far ahead (us; 0: AHEAD_MS): a video loaded before its start, which needs only what plays first */
    volatile long holdUs;
    /** Nothing more is asked for a moment: a start is being put on its keyframe (NativeVideo), and what would be
     * asked meanwhile would be asked again from there. Set by the thread that read the index, let go by the
     * player's own once the seek has run there */
    volatile boolean held;
    /** At most this far ahead where the memory allows (us; 0: AHEAD_MS): AHEAD_MS, or Settings › Playback › Buffer size
     * where it says more (NativeVideo); a video by SABR as far as its session (Sabr.mostUs: its lanes ask no further
     * than the server means to send, which answers a request for more with nothing); a live stream as its index */
    volatile long mostUs;

    /** At most this much held in all at Medium */
    private final int mediumBytes;

    /** 0 small, 1 medium, 2 large, 3 extra large, from now on */
    static void size(int chosen) {
        size = Math.max(0, Math.min(MOSTS.length - 1, chosen));
    }

    /** At most this much held in all */
    private int mostBytes() {
        int chosen = size;
        return chosen <= MEDIUM ? Math.min(MOSTS[chosen], mediumBytes)
                : Math.max(mediumBytes, (int) Math.min(MOSTS[chosen], Runtime.getRuntime().maxMemory() * LARGE_SHARE));
    }

    /** heapMb: what the device means an app to have (its memory class: not the large heap the app asks for, which is
     * for legacy mode) */
    static Loading of(int heapMb) {
        return new Loading((int) Math.min(MOSTS[MEDIUM], heapMb * 1024L * 1024 / 3));
    }

    private Loading(int mostBytes) {
        super(
                new DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
                AHEAD_MS,
                AHEAD_MS,
                AHEAD_MS,
                AHEAD_MS,
                START_MS,
                START_MS,
                RESTART_MS,
                RESTART_MS,
                mostBytes,
                false,
                false,
                BEHIND_MS,
                true
        );
        mediumBytes = mostBytes;
    }

    /** How much is kept behind the picture (us) */
    long behindUs() {
        int rate = bitrate;
        long keptBehind = Math.min(BEHIND_BYTES, mostBytes() / 4);
        return rate > 0 ? Math.min(BEHIND_MS * 1000L, keptBehind * 8 * 1000000 / rate) : BEHIND_MS * 1000L;
    }

    @Override
    public long getBackBufferDurationUs(PlayerId player) {
        return behindUs();
    }

    @Override
    public boolean shouldContinueLoading(Parameters parameters) {
        long ahead = parameters.bufferedDurationUs;
        long hold = holdUs;
        // (of the video's own time: faster than normal, as many seconds of watching ahead as at normal speed, as the
        // page's engines load, engine.ts aheadPace; not what is loaded past the byte cap, ALWAYS_MS: memory ends a
        // playback on a small box)
        float pace = Math.max(1f, parameters.playbackSpeed);
        long most = (long) ((mostUs > 0 ? mostUs : AHEADS_MS[size] * 1000L) * pace);
        return !held && (hold <= 0 || ahead < hold) && (ahead < ALWAYS_MS * 1000L || ahead < most
                && getAllocator(parameters.playerId).getTotalBytesAllocated() < mostBytes());
    }
}
