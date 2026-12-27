package com.newtube.mobile.ui.playback;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.widget.ImageView;

import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicEq;

/**
 * A cover-only song's ambient: the blurred cover behind the player breathes with the bass. On a kick it
 * swells a little and its colours come up richer and brighter, then it eases back. It is the backdrop
 * itself that pulses, so the glass buttons frosting it pulse with it.
 */
final class StreamCloudMusicPulse implements Runnable {
    private static final float REST_SCALE = 1.3f;
    private final ImageView mBg;
    private final float[] mBands = new float[StreamCloudMusicEq.BANDS];
    private final ColorMatrix mMatrix = new ColorMatrix(), mLift = new ColorMatrix();
    private float mAverage, mPulse, mStrength = 0.5f;
    private boolean mRunning;

    StreamCloudMusicPulse(ImageView bg) {
        mBg = bg;
    }

    void setRunning(boolean on) {
        if (on == mRunning) return;
        mRunning = on;
        if (on) {
            mStrength = new float[] {0.5f, 0.75f, 1f}[Math.max(0, Math.min(2,
                    com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.pulseStrength(mBg.getContext())))];
            mBg.postOnAnimation(this);
        }
    }

    @Override
    public void run() {
        float target = 0f;
        if (mRunning) {
            StreamCloudMusicEq.bands(mBands);
            float bass = (mBands[0] + mBands[1] + mBands[2]) / 3f;
            mAverage += (bass - mAverage) * 0.02f; // against the song's own recent bass: a kick stands out
            if (mAverage > 1e-5f) target = Math.max(0f, Math.min(1f, (bass / mAverage - 0.85f) * 1.4f));
        }
        mPulse += (target - mPulse) * (target > mPulse ? 0.5f : 0.08f); // quick up, slow down
        float scale = REST_SCALE * (1f + 0.12f * mStrength * mPulse);
        mBg.setScaleX(scale);
        mBg.setScaleY(scale);
        if (mPulse < 0.003f) {
            mBg.setColorFilter(null);
        } else {
            mMatrix.setSaturation(1f + 0.9f * mStrength * mPulse);
            float lift = 1f + 0.7f * mStrength * mPulse;
            mLift.setScale(lift, lift, lift, 1f);
            mMatrix.postConcat(mLift);
            mBg.setColorFilter(new ColorMatrixColorFilter(mMatrix));
        }
        if (mRunning || mPulse > 0.003f) mBg.postOnAnimation(this);
    }
}
