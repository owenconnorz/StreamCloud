package com.liskovsoft.smartyoutubetv2.common.app.views;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerManager;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.listener.PlayerEventListener;

public interface PlaybackView extends PlayerManager {
    void showProgressBar(boolean show);

    /**
     * NEWTUBE(mobile-ttff): deliver the single {@link MediaItemMetadata} that
     * {@code SuggestionsController} already loads to the View, so the touch watch-header can bind from
     * it instead of firing a duplicate {@code getMetadataObserve}. No-op default -> TV
     * (PlaybackFragment / PlaybackActivity / EmbedPlayerView) behavior is unchanged; only
     * {@code MobilePlaybackActivity} overrides it.
     */
    default void onWatchMetadata(MediaItemMetadata metadata) {}

    /**
     * NEWTUBE(offline-ux): a PERSISTENT status line over the video box, or {@code null} to clear it.
     * The dead state after a lost connection has no other honest surface: {@code setTitle} is
     * overwritten by the metadata bind of every recovery reload, and a toast is gone in a few
     * seconds while the outage lasts minutes. Set when playback stops for good, cleared only when
     * it genuinely resumes or the user moves on - it deliberately stays up across retries.
     */
    default void showPlaybackNotice(String message) {}

    /**
     * The same notice for a denial the video itself earned (payment, age, removed): where the view
     * can, a tap on it opens the video on YouTube, where that can be sorted out.
     */
    default void showPlaybackNotice(String message, boolean openOnYouTube) {
        showPlaybackNotice(message);
    }

    /**
     * MEETUBE(up-next): the video ended and autoplay is about to open {@code next} (null while the
     * suggestions are still loading). Return true to hold the advance behind the view's own
     * countdown, which runs {@code playNext} when it is done (or the user taps Play now); false
     * (the default, or a player nobody is looking at) advances at once.
     */
    default boolean showNextCountdown(com.liskovsoft.smartyoutubetv2.common.app.models.data.Video next, Runnable playNext) {
        return false;
    }

    /**
     * MEETUBE: the first video of the Up next list this view shows, for autoplay to play instead of
     * YouTube's hidden autoplay pick (they were different videos). Null (the default): YouTube's pick.
     */
    default com.liskovsoft.smartyoutubetv2.common.app.models.data.Video firstUpNext() {
        return null;
    }

    /** MEETUBE(#345): a random video of the playlist card, for a queue shuffled there. Null: none. */
    default com.liskovsoft.smartyoutubetv2.common.app.models.data.Video shuffledNext() {
        return null;
    }

    /**
     * MEETUBE(sponsorblock): offer a SponsorBlock skip as a small pill on the player for
     * {@code timeoutMs}, {@code skip} on a tap. Return false (the default) for the TV's dialog.
     */
    default boolean showSkipSegment(String category, Runnable skip, long timeoutMs) {
        return false;
    }

    /**
     * MEETUBE(issue #223): the chapter that just started, as a short-lived pill on the player
     * ({@code next} on a tap). Return false (the default) for the TV's dialog.
     */
    default boolean showChapterPill(String title, Runnable next) {
        return false;
    }

    /** MEETUBE(sponsorblock): take the skip pill down (skipped, or the segment is over). */
    default void hideSkipSegment() {}

    /** MEETUBE(link-while-playing): the router's open is taken by the player itself, so no start. */
    default boolean takeRoutedOpen() {
        return false;
    }
}
