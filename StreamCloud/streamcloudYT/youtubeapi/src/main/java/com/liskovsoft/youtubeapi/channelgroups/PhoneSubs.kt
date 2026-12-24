package com.liskovsoft.youtubeapi.channelgroups

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.youtubeapi.browse.v2.BrowseService2Wrapper
import com.liskovsoft.youtubeapi.rss.RssService

/**
 * MEETUBE(phone subs): channels subscribed to on this phone, without an account. Signed out they are
 * the Subscriptions page; signed in they stay a list of their own that YouTube never hears of.
 */
object PhoneSubs {
    /** Told after every change, on the thread that made it. */
    @JvmField
    @Volatile
    var listener: Runnable? = null

    @JvmStatic
    fun contains(channelId: String?): Boolean =
        channelId != null && ChannelGroupServiceImpl.getPhoneChannelGroup().contains(channelId)

    /** Blocking: a channel without a name or picture is looked up. */
    @JvmStatic
    fun set(on: Boolean, channelId: String, title: String?, iconUrl: String?) =
        ChannelGroupServiceImpl.subscribe(ChannelGroupServiceImpl.getPhoneChannelGroup(), on, channelId, title, iconUrl)

    /** Null with no channels. */
    @JvmStatic
    fun getChannels(): MediaGroup? = BrowseService2Wrapper.channelsOf(ChannelGroupServiceImpl.getPhoneChannelGroup())

    @JvmStatic
    fun getIds(): Array<String> =
        ChannelGroupServiceImpl.getPhoneChannelGroup().items.toList().mapNotNull { it.channelId }.toTypedArray()

    /** Blocking: the channels' newest videos, newest first. */
    @JvmStatic
    fun getFeed(): MediaGroup? = getIds().let { if (it.isEmpty()) null else RssService.getFeed(*it) }

    internal fun onChanged() {
        listener?.run()
    }
}
