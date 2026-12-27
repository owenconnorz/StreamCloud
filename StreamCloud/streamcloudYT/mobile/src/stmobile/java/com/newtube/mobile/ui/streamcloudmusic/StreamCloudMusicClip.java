package com.newtube.mobile.ui.streamcloudmusic;

/** A StreamCloud Music canvas item ready for playback. */
public final class StreamCloudMusicClip {
    public final String uri;
    public final long startMs;
    /** Zero means the whole clip. */
    public final long endMs;

    StreamCloudMusicClip(String uri, long startMs, long endMs) {
        this.uri = uri;
        this.startMs = startMs;
        this.endMs = endMs;
    }
}
