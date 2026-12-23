package com.liskovsoft.mediaserviceinterfaces;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import io.reactivex.rxjava3.core.Observable;

import java.util.List;
import java.util.Map;

public interface ContentService {
    List<MediaGroup> getSearch(String searchText);
    List<MediaGroup> getSearch(String searchText, int options);
    List<String> getSearchTags(String searchText);
    MediaGroup getSubscriptions();
    MediaGroup getRssFeed(String... channelIds);
    /**
     * NOTE: recommended is a part of Home
     */
    MediaGroup getRecommended();
    MediaGroup getHistory();
    /** MEETUBE(history search): History searched for {@code query}, as the TV app's own search; continueGroup pages it. */
    MediaGroup getHistory(String query);
    List<MediaGroup> getHome();
    MediaGroup getSubscribedChannels();
    MediaGroup getSubscribedChannelsByNewContent();
    MediaGroup getSubscribedChannelsByName();
    MediaGroup getSubscribedChannelsByLastViewed();
    /**
     * NEWTUBE(feed-avatars): channel id -> avatar URL of every subscribed channel listed by the last
     * {@link #getSubscriptions()} response, with no request of its own. The same map comes back until
     * another response arrives. Null before one arrived for the current account.
     */
    Map<String, String> getSubscribedChannelAvatars();
    /**
     * NEWTUBE(feed-avatars): the channel's avatar URL, from one small anonymous request (a few KB),
     * or null when the channel has none. Blocking. Throws on a network failure, so a caller can
     * tell "no avatar" from "try later".
     */
    String getChannelAvatarUrl(String channelId);
    /**
     * NEWTUBE(feed-avatars): the channel of a video card that does not carry it (a signed-in Home
     * tile), from the card's context menu ({@code MediaItem.getFeedbackEndpoint()}), with one small
     * anonymous request. Null when the menu has no channel. Blocking; throws on a network failure.
     */
    String getChannelIdFromMenu(com.liskovsoft.mediaserviceinterfaces.data.FeedbackEndpoint menu);
    MediaGroup getGroup(MediaItem mediaItem);
    MediaGroup getChannelSearch(String channelId, String query);
    /**
     * NOTE: returns unnamed group
     */
    MediaGroup getGroup(String reloadPageKey);
    MediaGroup continueGroup(MediaGroup mediaGroup);
    void enableHistory(boolean enable);
    void clearHistory();
    void clearSearchHistory();
    void removeSearchTag(String tag);

    // RxJava interfaces
    Observable<List<MediaGroup>> getSearchObserve(String searchText);
    Observable<List<MediaGroup>> getSearchObserve(String searchText, int options);
    Observable<List<String>> getSearchTagsObserve(String searchText);
    Observable<MediaGroup> getSubscriptionsObserve();
    Observable<MediaGroup> getRssFeedObserve(String... channelIds);
    /** MEETUBE(subs shorts): the channels' latest uploads, videos and Shorts, from their RSS feeds, newest first. */
    Observable<MediaGroup> getRssUploadsObserve(String... channelIds);
    /**
     * NOTE: recommended is a part of Home
     */
    Observable<MediaGroup> getRecommendedObserve();
    Observable<MediaGroup> getHistoryObserve();
    Observable<List<MediaGroup>> getHomeObserve();
    Observable<List<MediaGroup>> getTrendingObserve();
    Observable<MediaGroup> getShortsObserve();
    Observable<List<MediaGroup>> getKidsHomeObserve();
    Observable<List<MediaGroup>> getSportsObserve();
    Observable<List<MediaGroup>> getLiveObserve();
    Observable<MediaGroup> getMyVideosObserve();
    Observable<List<MediaGroup>> getMusicObserve();
    Observable<List<MediaGroup>> getNewsObserve();
    Observable<List<MediaGroup>> getGamingObserve();
    Observable<List<MediaGroup>> getChannelObserve(String channelId);
    Observable<List<MediaGroup>> getChannelObserve(MediaItem item);
    Observable<List<MediaGroup>> getChannelSortingOptionsObserve(String channelId);
    Observable<List<MediaGroup>> getChannelSortingOptionsObserve(MediaItem item);
    /** MEETUBE(shorts sort): the Shorts tab's own Latest / Popular / Oldest when {@code shorts}. */
    default Observable<List<MediaGroup>> getChannelSortingOptionsObserve(String channelId, boolean shorts) {
        return getChannelSortingOptionsObserve(channelId);
    }
    Observable<MediaGroup> getChannelSearchObserve(String channelId, String query);
    Observable<List<MediaGroup>> getPlaylistRowsObserve();
    Observable<MediaGroup> getPlaylistsObserve();
    Observable<MediaGroup> getSubscribedChannelsObserve();
    Observable<MediaGroup> getSubscribedChannelsByNewContentObserve();
    Observable<MediaGroup> getSubscribedChannelsByNameObserve();
    Observable<MediaGroup> getSubscribedChannelsByLastViewedObserve();
    Observable<MediaGroup> getGroupObserve(MediaItem mediaItem);
    /**
     * NOTE: returns unnamed group
     */
    Observable<MediaGroup> getGroupObserve(String reloadPageKey);
    /** MEETUBE(web-home): YouTube's own chips over the web Home; each group's key opens its feed (continueGroupObserve). */
    Observable<List<MediaGroup>> getHomeChipsObserve();
    Observable<MediaGroup> continueGroupObserve(MediaGroup mediaGroup);
}
