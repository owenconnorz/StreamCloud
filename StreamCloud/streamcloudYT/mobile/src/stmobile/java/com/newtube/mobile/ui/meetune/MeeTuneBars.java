package com.newtube.mobile.ui.streamcloudmusic;

import android.os.SystemClock;

/**
 * MEETUNE: the heights of a few equalizer bars dancing to the song being heard: the bass (the kick, the pulse)
 * in the middle, the voice beside it, the highs outside. Each bar is measured against its own last seconds, so
 * a quiet song moves as much as a loud one; quick up, slower down.
 */
class StreamCloudMusicBarsBase {
    private static final int[][] THREE = {{3, 6}, {0, 2}, {7, 9}};
    private static final int[][] FIVE = {{7, 8}, {2, 3}, {0, 1}, {4, 6}, {9, 9}};
    private final int[][] mSplit;
    private final float[] mBands = new float[StreamCloudMusicEq.BANDS];
    private final float[] mHigh, mLow;
    /** Each bar's height, 0..1. */
    public final float[] level;
    private long mLast;

    /** Three bars or five. */
    protected StreamCloudMusicBarsBase(int count) {
        mSplit = count == 3 ? THREE : FIVE;
        level = new float[mSplit.length];
        mHigh = new float[mSplit.length];
        mLow = new float[mSplit.length];
    }

    /** Moves the bars on to now: call once a frame. */
    public void update() {
        long now = SystemClock.uptimeMillis();
        StreamCloudMusicEq.bands(mBands);
        step(mBands, Math.min(0.1f, (now - mLast) / 1000f));
        mLast = now;
    }

    void step(float[] bands, float seconds) {
        for (int i = 0; i < mSplit.length; i++) {
            float sum = 0;
            for (int b = mSplit[i][0]; b <= mSplit[i][1]; b++) sum += bands[b] * bands[b];
            float now = (float) Math.sqrt(sum);
            float forget = 1 - (float) Math.exp(-seconds / 2.5f);
            mHigh[i] = now > mHigh[i] ? now : mHigh[i] + (now - mHigh[i]) * forget;
            mLow[i] = now < mLow[i] ? now : mLow[i] + (now - mLow[i]) * forget;
            float range = Math.max(mHigh[i] - mLow[i], mHigh[i] * 0.4f); // a steady sound is no beat
            float target = mHigh[i] < 1e-4f ? 0f : Math.max(0f, Math.min(1f, (now - mLow[i]) / range));
            level[i] += (target - level[i]) * (1 - (float) Math.exp(-seconds / (target > level[i] ? 0.012f : 0.12f)));
        }
    }
}
