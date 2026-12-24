package com.newtube.mobile.player;

import android.content.Context;

/**
 * MEETUBE(issue #501): Settings > Player > Preferred codec, for playing and for downloads. Auto
 * keeps the quality preset's own codec. A pick is a preference: a video without that codec, or a
 * phone that can't decode it, plays (or downloads) what there is, as before.
 */
public final class VideoCodec {
    public static final int AUTO = 0;
    public static final int AV1 = 1;
    public static final int VP9 = 2;
    public static final int H264 = 3;

    private static final String PREFS = "meetube_player";
    private static final String KEY = "video_codec";
    /** Read by the track selection, which has no context; refreshed by every get/set. */
    static volatile int sCodec = AUTO;

    private VideoCodec() {
    }

    public static int get(Context context) {
        sCodec = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO);
        return sCodec;
    }

    public static void set(Context context, int codec) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, codec).apply();
        sCodec = codec;
    }

    /** The pick for downloads: AV1 needs Android 14's muxer, so below that VP9 (the next smallest). */
    public static int forDownloads(Context context) {
        int codec = get(context);
        return codec == AV1 && android.os.Build.VERSION.SDK_INT < 34 ? VP9 : codec;
    }

    /**
     * MEETUBE(issue #535): the order codecs come in at one rung, the Preferred codec above the rest.
     * Without it the quality list offered (and a pick pinned) VP9 whatever the setting said.
     */
    static int weight(@androidx.annotation.Nullable String codecs) {
        String preferred = mime(sCodec);
        return preferred != null && preferred.equals(androidx.media3.common.MimeTypes.getMediaMimeType(codecs))
                ? Integer.MAX_VALUE
                : com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.track.MediaTrack.getCodecWeight(codecs);
    }

    /** media3's mime for a pick; null for Auto. */
    static String mime(int codec) {
        switch (codec) {
            case AV1:
                return androidx.media3.common.MimeTypes.VIDEO_AV1;
            case VP9:
                return androidx.media3.common.MimeTypes.VIDEO_VP9;
            case H264:
                return androidx.media3.common.MimeTypes.VIDEO_H264;
            default:
                return null;
        }
    }
}
