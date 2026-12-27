package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MEETUNE(issue #372): how long each song really played, told to YouTube Music the way its web player
 * does (a watchtime ping at 10, 20 and 30 s, then every 40 s, and a last one when the song goes), so a
 * song played through and a skip teach Home differently. Only for songs History sync already sent
 * ({@link MusicApi#addToHistory}: signed in, History saved), with that play's tracking link and cpn.
 */
class StreamCloudMusicWatchtimeBase {
    /** What the player is playing now. */
    public interface Source {
        /** The StreamCloud Music song playing, or null (a video, nothing). */
        @Nullable
        String songId();

        long positionMs();

        long lengthMs();

        boolean playing();
    }

    private static final long TICK_MS = 10_000;
    /** videoId -> {watchtime link, cpn}: the last few songs History sync sent. */
    private static final Map<String, String[]> TRACKING = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, String[]>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String[]> eldest) {
                    return size() > 20;
                }
            });
    private static final ExecutorService SENDER = Executors.newSingleThreadExecutor();

    static void track(String videoId, String watchtimeUrl, String cpn) {
        TRACKING.put(videoId, new String[] {watchtimeUrl, cpn});
    }

    private Context mApp;
    private final Source mSource;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mTick = this::tick;
    @Nullable private String mSong;
    private long mFrom;
    private long mLast;
    private long mLength;
    private int mPlayingTicks;
    private boolean mWasPlaying;

    protected StreamCloudMusicWatchtimeBase(Source source) {
        mSource = source;
    }

    public void start(Context context) {
        mApp = context.getApplicationContext();
        mMain.removeCallbacks(mTick);
        mMain.postDelayed(mTick, TICK_MS);
    }

    public void stop() {
        mMain.removeCallbacks(mTick);
        if (mSong != null) send(mSong, mFrom, mLast, false, true);
        mSong = null;
    }

    // ponytail: sampled every 10 s, so a song change reports the old song up to its last sample, not its
    // very end; a Player listener would close that gap if YouTube ever weighs the last seconds.
    private void tick() {
        mMain.postDelayed(mTick, TICK_MS);
        String song = mSource.songId();
        long position = mSource.positionMs();
        boolean playing = mSource.playing();
        if (song == null ? mSong != null : !song.equals(mSong)) {
            if (mSong != null) send(mSong, mFrom, mLast, false, true);
            mSong = song;
            mFrom = position < TICK_MS + 5000 ? 0 : position; // seen within its first tick: played from the start
            mLast = position;
            mPlayingTicks = 0;
            mWasPlaying = playing;
            return;
        }
        if (song == null) return;
        if (position < mLast - 2000 || position > mLast + TICK_MS + 5000) { // a seek: a new stretch from here
            mFrom = position;
        }
        mLast = position;
        mLength = mSource.lengthMs();
        if (playing) {
            mPlayingTicks++;
            if (mPlayingTicks <= 3 || mPlayingTicks % 4 == 0) {
                send(song, mFrom, position, true, false);
                mFrom = position;
            }
        } else if (mWasPlaying) { // just paused: what played since the last ping
            send(song, mFrom, position, false, false);
            mFrom = position;
        }
        mWasPlaying = playing;
    }

    private void send(String song, long fromMs, long toMs, boolean playing, boolean last) {
        String[] tracking = TRACKING.get(song);
        if (tracking == null || toMs < fromMs) return;
        String url = tracking[0] + "&ver=2&c=WEB_REMIX&cpn=" + tracking[1]
                + "&cmt=" + seconds(toMs) + "&st=" + seconds(fromMs) + "&et=" + seconds(toMs)
                + (mLength > 0 ? "&len=" + seconds(mLength) : "")
                + "&state=" + (playing ? "playing" : "paused") + (last ? "&final=1" : "");
        SENDER.execute(() -> {
            try {
                MusicApi.ping(mApp, url);
            } catch (Exception e) {
                android.util.Log.w("StreamCloudMusic", "Watchtime ping failed: " + e.getMessage());
            }
        });
    }

    private static String seconds(long ms) {
        return String.format(Locale.US, "%.3f", ms / 1000f);
    }
}
