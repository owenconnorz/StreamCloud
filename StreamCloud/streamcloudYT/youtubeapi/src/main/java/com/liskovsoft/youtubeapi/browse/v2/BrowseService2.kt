package com.liskovsoft.youtubeapi.browse.v2

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.youtubeapi.browse.v2.gen.*
import com.liskovsoft.youtubeapi.common.helpers.AppClient
import com.liskovsoft.youtubeapi.common.models.impl.mediagroup.*
import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper
import com.liskovsoft.googlecommon.common.helpers.RetrofitOkHttpHelper
import com.liskovsoft.youtubeapi.common.models.gen.getHighResThumbnailUrl
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper
import com.liskovsoft.youtubeapi.common.models.gen.ItemWrapper
import com.liskovsoft.youtubeapi.common.models.gen.getPlaylistId
import com.liskovsoft.youtubeapi.common.models.impl.mediaitem.ShortsMediaItem
import com.liskovsoft.youtubeapi.next.v2.gen.getItems
import com.liskovsoft.youtubeapi.next.v2.gen.getContinuationToken
import com.liskovsoft.youtubeapi.next.v2.gen.getShelves
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.liskovsoft.youtubeapi.web.WebSession
import com.google.gson.Gson
import org.json.JSONObject
import com.liskovsoft.mediaserviceinterfaces.SignInService
import com.liskovsoft.mediaserviceinterfaces.oauth.Account
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

private const val WEB_HOME_KEY = "web-home:"

internal open class BrowseService2 {
    private val mBrowseApi = RetrofitHelper.create(BrowseApi::class.java)

    //fun getHome(): List<MediaGroup?>? {
    //    val home = getBrowseRows(BrowseApiHelper.getHomeQueryWeb(), MediaGroup.TYPE_HOME)
    //    return if (home?.size ?: 0 < 5) listOfNotNull(home, getRecommended()).flatten() else home
    //}

    /** A Home page key from the account's web Home, not the TV one. */
    fun isWebHomeKey(key: String?): Boolean = key?.startsWith(WEB_HOME_KEY) == true

    fun getHome(): Pair<List<MediaGroup?>?, String?>? {
        //val rows = getBrowseRows(BrowseApiHelper.getHomeQueryWeb(), MediaGroup.TYPE_HOME)
        //
        //if (rows?.all { it?.isEmpty == true } != false) // in anonymous mode WEB home page is empty
        //    return getBrowseRowsTV(BrowseApiHelper.getHomeQueryTV(), MediaGroup.TYPE_HOME)
        //
        //return Pair(rows, null)

        // Anonymous TV "default" home personalizes off the persistent visitor id: watch-time
        // pings credit history to it, and once any exists the same home query used signed-in
        // returns real recommendation shelves (verified with raw /browse probes). Requires the
        // visitor id to survive AppInfo refreshes - see the consent cookie in AppServiceInt.
        // A visitor with no history yet gets only a "start searching" nudge (zero shelves), so
        // fall back to the TV topic feeds that serve shelves without any history (same feeds as
        // the Explore sections). FEtrending itself is RETIRED - 400 on every client since
        // YouTube killed the Trending page.
        // MEETUBE: signed in too. An account with watch history off gets the same empty Home
        // (YouTube's own app shows nothing either); the topic feeds fill it like a new visitor's.
        // NEWTUBE(home-parallel): the topic feeds used to run one after another behind the probe
        // (5 serial /browse, ~2.75 s before first paint on a fresh install). See AnonymousHome.
        AnonymousHome.watchAccountChanges()

        getHomeWeb()?.let { return it }

        return AnonymousHome.resolve(
            { getBrowseRowsTV(BrowseApiHelper::getHomeQuery, MediaGroup.TYPE_HOME) },
            listOf(BrowseApiHelper::getMusicQuery, BrowseApiHelper::getGamingQuery,
                BrowseApiHelper::getNewsQuery, BrowseApiHelper::getSportsQuery).map { query ->
                { getBrowseRowsTV(query, MediaGroup.TYPE_HOME) }
            }
        )
    }

    /**
     * MEETUBE(hyped): FEtrending is gone; the Trending section now shows YouTube's Charts, the hype
     * leaderboard (FEhype_leaderboard): one shelf per category (Top 100, Gaming, Sports, Music...),
     * served signed out too. The first section is a promo carousel without a title, skipped.
     */
    fun getTrending(): List<MediaGroup?>? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_TRENDING)
        // Signed out: a TV account token on the WEB client gets a 400. The chart is the same for all.
        val shelves = RetrofitHelper.get(mBrowseApi.getBrowseResult(BrowseApiHelper.getHypeQuery(AppClient.WEB)), false)
            ?.getNestedShelves()?.filterNotNull()?.filter { it.getTitle() != null } ?: return null
        // The first shelf (Top 100) shows 16; its "View all" playlist is the whole chart, 100 in one
        // page. The categories keep their 16 (nine more pages of ~1 MB each for little).
        return shelves.mapIndexed { i, shelf ->
            val whole = if (i == 0) shelf.getViewAllId()?.let { id ->
                RetrofitHelper.get(mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelQuery(AppClient.WEB, id)), false)
                    ?.getNestedShelves()?.firstOrNull()
                    ?.let { ItemSectionMediaGroup(it, options).apply { title = shelf.getTitle() } }
                    ?.takeIf { !it.isEmpty }
            } else null
            whole ?: ItemSectionMediaGroup(shelf, options)
        }
    }

    fun getSports(): Pair<List<MediaGroup?>?, String?>? {
        return getBrowseRowsTV(BrowseApiHelper::getSportsQuery, MediaGroup.TYPE_SPORTS)
    }

    fun getLive(): Pair<List<MediaGroup?>?, String?>? {
        return getBrowseRowsTV(BrowseApiHelper::getLiveQuery, MediaGroup.TYPE_LIVE)
    }

    fun getMyVideos(): MediaGroup? {
        return getBrowseGridTV(BrowseApiHelper::getMyVideosQuery, MediaGroup.TYPE_MY_VIDEOS)
    }

    fun getMovies(): Pair<List<MediaGroup?>?, String?>? {
        return getBrowseRowsTV(BrowseApiHelper::getMoviesQuery, MediaGroup.TYPE_MOVIES)
    }

    fun getKidsHome(): List<MediaGroup?>? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_KIDS_HOME)
        val kidsResult = mBrowseApi.getBrowseResultKids(BrowseApiHelper.getKidsHomeQuery())

        return RetrofitHelper.get(kidsResult)?.let {
            val result = mutableListOf<MediaGroup?>()
            it.getRootSection()?.let { result.add(KidsSectionMediaGroup(it, options)) }
            it.getSections()?.forEach {
                if (it?.getItems() == null && it?.getParams() != null) {
                    val kidsResultNested = mBrowseApi.getBrowseResultKids(BrowseApiHelper.getKidsHomeQuery(it.getParams()!!))
                    RetrofitHelper.get(kidsResultNested)?.getRootSection()?.let {
                        result.add(KidsSectionMediaGroup(it, options))
                    }
                }
            }

            result
        }
    }

    open fun getSubscriptions(): MediaGroup? {
        return getSubscriptionsTV()
    }

    private fun getSubscriptionsWeb(): MediaGroup? {
        val browseResult = mBrowseApi.getBrowseResult(BrowseApiHelper.getSubscriptionsQuery(AppClient.WEB))

        return RetrofitHelper.get(browseResult)?.let { BrowseMediaGroup(it, MediaGroupOptions.create(MediaGroup.TYPE_SUBSCRIPTIONS)) }
    }

    private fun getSubscriptionsTV(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_SUBSCRIPTIONS)
        val avatarsGeneration = SubscribedChannelAvatars.generation()
        val browseResult = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getSubscriptionsQuery(options.clientTV))

        return RetrofitHelper.get(browseResult)?.let {
            SubscribedChannelAvatars.put(it.getTabs(), avatarsGeneration)

            // Prepare to move LIVE items to the top. Multiple results should be combined first.
            // MEETUBE(issue #328): the feed's items are its 3-wide rows only, so the Shorts shelf never
            // reached the phone's Shorts pill. Its Shorts follow the first page's videos.
            val shorts = if (options.removeShorts) null else it.getShortItems()
            val items = if (shorts.isNullOrEmpty()) it.getItems() else (it.getItems() ?: emptyList()) + shorts
            val (overrideItems, overrideKey) = continueIfNeededTV(items, it.getContinuationToken(), options)

            BrowseMediaGroupTV(it, options, overrideItems = overrideItems, overrideKey = overrideKey)
        }
    }

    /**
     * NEWTUBE(feed-avatars): channel id -> avatar URL of the subscribed channels the last Subscriptions
     * response listed (the TV page's channel column). No request of its own: the feed's response is
     * 3-5 MB of JSON and the channel list is already in it.
     */
    open fun getSubscribedChannelAvatars(): Map<String, String>? = SubscribedChannelAvatars.get()

    /**
     * NEWTUBE(feed-avatars): one channel's avatar, from the header of its YouTube Music page (see
     * [MusicChannelHeaderResult]). Sent without the account's token: the TV token belongs to another
     * client, and a lookup is not something to tie to the account. Null = the page has no image
     * (a channel that does not exist gets a 200 without header); any refused or failed request
     * throws instead, so the caller does not remember it as "no avatar".
     */
    open fun getChannelAvatarUrl(channelId: String): String? {
        val call = mBrowseApi.getMusicChannelHeader(BrowseApiHelper.getChannelQuery(AppClient.WEB_MUSIC, channelId))
        RetrofitOkHttpHelper.addAuthSkip(call.request())
        val response = try {
            call.execute()
        } catch (e: java.io.IOException) {
            throw IllegalStateException(e)
        }
        if (!response.isSuccessful) {
            throw IllegalStateException("channel avatar HTTP ${response.code()}")
        }
        return response.body()?.getAvatarUrl()
    }

    open fun getSubscribedChannels(): MediaGroup? {
        return getSubscribedChannelsTV() ?: getSubscribedChannelsWeb()
    }

    private fun getSubscribedChannelsWeb(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val guideResult = mBrowseApi.getGuideResult(PostDataHelper.createQueryWeb(""))

        return RetrofitHelper.get(guideResult)?.let { GuideMediaGroup(it, options) }
    }

    private fun getSubscribedChannelsTV(sortByName: Boolean = false): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val browseResult = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getSubscriptionsQuery(options.clientTV))

        return RetrofitHelper.get(browseResult)?.let { it.getTabs()?.let { ChannelListMediaGroup(it, options, if (sortByName) SORT_BY_NAME else SORT_DEFAULT) } }
    }

    open fun getSubscribedChannelsByName(): MediaGroup? {
        return getSubscribedChannelsTV(sortByName = true) ?: getSubscribedChannelsByNameWeb()
    }

    private fun getSubscribedChannelsByNameWeb(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val guideResult = mBrowseApi.getGuideResult(PostDataHelper.createQueryWeb(""))

        return RetrofitHelper.get(guideResult)?.let { GuideMediaGroup(it, options, SORT_BY_NAME) }
    }

    open fun getSubscribedChannelsByNewContent(): MediaGroup? {
        return getSubscribedChannelsByNewContentTV()
    }

    private fun getSubscribedChannelsByNewContentTV(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val browseResult = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getSubscriptionsQuery(options.clientTV))

        return RetrofitHelper.get(browseResult)?.let { it.getTabs()?.let { ChannelListMediaGroup(it, options, SORT_BY_NEW_CONTENT) } }
    }

    fun getShorts(): MediaGroup? {
        return getShortsTV() ?: getShortsWeb()
    }

    fun getShorts2(): MediaGroup? {
        return getShortsWeb()
    }

    /** MEETUBE(issue #359): the reel sequence web plays after [videoId]; the shorts like it, not the seedless mix. */
    fun getShortsAfter(videoId: String): MediaGroup? {
        return continueShortsWeb(BrowseApiHelper.getReelSequenceParams(videoId))
    }

    private fun getShortsWeb(auth: Boolean = false): MediaGroup? {
        val firstResult = mBrowseApi.getReelResult(BrowseApiHelper.getReelQuery())

        return RetrofitHelper.get(firstResult, auth) ?.let { firstItem ->
            val result = continueShortsWeb(firstItem.getContinuationToken(), auth)
            if (!firstItem.isAdUpload()) // MEETUBE(no ads)
                result?.mediaItems?.add(0, ShortsMediaItem(null, firstItem))

            if (auth)
                getSubscribedShortsWeb()?.let { result?.mediaItems?.addAll(0, it) }

            return result
        }
    }

    private fun getShortsTV(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_SHORTS)
        val browseResult = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getSubscriptionsQuery(options.clientTV))

        return RetrofitHelper.get(browseResult)?.let {
            it.getShortItems()?.let { SubscribedShortsMediaGroup(it) }
        }
    }

    fun getMusic(): Pair<List<MediaGroup?>?, String?>? {
        return getBrowseRowsTV(BrowseApiHelper::getMusicQuery, MediaGroup.TYPE_MUSIC)
    }

    fun getLikedMusic(): MediaGroup? {
        return getLikedMusicTV() ?: getLikedMusicWeb()
    }

    fun getNews(): Pair<List<MediaGroup?>?, String?>? {
        return getBrowseRowsTV(BrowseApiHelper::getNewsQuery, MediaGroup.TYPE_NEWS)
    }

    fun getGaming(): Pair<List<MediaGroup?>?, String?>? {
        return getBrowseRowsTV(BrowseApiHelper::getGamingQuery, MediaGroup.TYPE_GAMING)
    }

    fun getHistory(): MediaGroup? {
        return getBrowseGridTV(BrowseApiHelper::getMyHistoryQuery, MediaGroup.TYPE_HISTORY)
    }

    /** MEETUBE(history search): the TV History grid, searched for [query] (the TV client takes "query" on FEhistory). */
    fun getHistory(query: String?): MediaGroup? {
        return getBrowseGridTV({ BrowseApiHelper.getMyHistoryQuery(it, query) }, MediaGroup.TYPE_HISTORY)
    }

    private fun getLikedMusicWeb(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_MUSIC)
        val result = mBrowseApi.getBrowseResult(BrowseApiHelper.getLikedMusicQuery(AppClient.WEB))

        return RetrofitHelper.get(result)?.let { BrowseMediaGroup(it, options) }
    }

    private fun getLikedMusicTV(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_MUSIC)
        val result = mBrowseApi.getContinuationResultTV(BrowseApiHelper.getLikedMusicContinuation(options.clientTV))

        return RetrofitHelper.get(result)?.let { WatchNexContinuationMediaGroup(it, options) }
    }

    fun getNewMusicAlbums(): MediaGroup? {
        val result = mBrowseApi.getBrowseResult(BrowseApiHelper.getNewMusicAlbumsQuery())

        return RetrofitHelper.get(result, false)?.let { BrowseMediaGroup(it, MediaGroupOptions.create(MediaGroup.TYPE_MUSIC)) }
    }

    fun getNewMusicVideos(): MediaGroup? {
        val result = mBrowseApi.getBrowseResult(BrowseApiHelper.getNewMusicVideosQuery())

        return RetrofitHelper.get(result, false)?.let { BrowseMediaGroup(it, MediaGroupOptions.create(MediaGroup.TYPE_MUSIC)) }
    }

    open fun getMyPlaylists(): MediaGroup? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_USER_PLAYLISTS)
        val result = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getMyPlaylistQuery(options.clientTV))

        return RetrofitHelper.get(result)?.let {
            BrowseMediaGroupTV(it, options)
        }

        //return RetrofitHelper.get(result)?.let {
        //    if (it.getItems()?.firstOrNull { it?.getPlaylistId().equals(BrowseApiHelper.WATCH_LATER_PLAYLIST) } != null) {
        //        BrowseMediaGroupTV(it, options)
        //    } else { // No Watch Later (moved to the dedicated subsection)
        //        val library = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getMyLibraryQuery(options.clientTV))
        //
        //        val outer = it
        //
        //        RetrofitHelper.get(library)?.let {
        //            val watchLater = it.getItems()?.getOrNull(1) // Watch Later subsection
        //            BrowseMediaGroupTV(outer, options, watchLater?.let { outer.getItems()?.toMutableList()?.apply { add(0, it) } })
        //        }
        //    }
        //}
    }

    private fun continueShortsWeb(continuationKey: String?, auth: Boolean = false): MediaGroup? {
        if (continuationKey == null) {
            return null
        }

        val continuation = mBrowseApi?.getReelContinuationResult(BrowseApiHelper.getReelContinuationQuery(AppClient.WEB, continuationKey))

        return RetrofitHelper.get(continuation, auth)?.let {
            val result = mutableListOf<MediaItem?>()

            it.getItems()?.forEach {
                if (it?.videoId != null && it.params != null) {
                    val details = mBrowseApi?.getReelResult(BrowseApiHelper.getReelDetailsQuery(AppClient.WEB, it.videoId, it.params))

                    RetrofitHelper.get(details, auth)?.let {
                            info -> if (!info.isAdUpload()) result.add(ShortsMediaItem(it, info)) // MEETUBE(no ads)
                    }
                }
            }

            ShortsMediaGroup(result, it.getContinuationToken(), MediaGroupOptions.create(MediaGroup.TYPE_SHORTS))
        }
    }

    open fun getChannelAsGrid(channelId: String?): MediaGroup? {
        return getChannelVideosTV(channelId) ?: getChannelVideosWeb(channelId)
    }

    /**
     * Load a playlist URL that contains only a list id (no selected video). Watch-next metadata
     * cannot serve this shape because it requires a video id, so browse the playlist's VL page
     * directly instead. Prefer the TV playlist renderer because it preserves each video's
     * playlist navigation data and exposes the continuation token needed by the shared
     * channel-uploads screen.
     */
    fun getPlaylist(playlistId: String?, playlistTitle: String?): MediaGroup? {
        if (playlistId == null) {
            return null
        }

        val browseId = playlistId.takeIf { it.startsWith("VL") } ?: "VL$playlistId"
        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)

        val tvResult = mBrowseApi.getBrowseResultTV(BrowseApiHelper.getChannelQuery(options.clientTV, browseId))
        RetrofitHelper.get(tvResult)?.let {
            BrowseMediaGroupTV(it, options).apply { title = it.getTitle() ?: playlistTitle }
        }?.takeIf { !it.isEmpty }?.let { return it }

        val webResult = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelQuery(AppClient.WEB, browseId))
        return RetrofitHelper.get(webResult)?.let {
            BrowseMediaGroup(it, options).apply { if (title.isNullOrEmpty()) title = playlistTitle }
        }?.takeIf { !it.isEmpty }
    }

    private fun getChannelVideosTV(channelId: String?): MediaGroup? {
        if (channelId == null) {
            return null
        }

        val rows = getBrowseRowsTV({ BrowseApiHelper.getChannelVideosQuery(it, channelId) }, MediaGroup.TYPE_CHANNEL_UPLOADS)?.first
        val firstRow = rows?.firstOrNull()
        return firstRow?.let { if (it.nextPageKey != null) it else
            MergedMediaGroup(MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS), rows.getOrNull(1), it)
        }
    }

    private fun getChannelVideosWeb(channelId: String?, auth: Boolean = false): MediaGroup? {
        if (channelId == null) {
            return null
        }

        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val videos = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelVideosQuery(AppClient.WEB, channelId))
        val live = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelLiveQuery(AppClient.WEB, channelId))

        RetrofitHelper.get(videos, auth)?.let { return BrowseMediaGroup(it, options, RetrofitHelper.get(live)) }

        RetrofitHelper.get(live, auth)?.let { return LiveMediaGroup(it, options) }

        return null
    }

    fun getChannelAsGridOld(channelId: String?): MediaGroup? {
        if (channelId == null) {
            return null
        }

        val videos = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelVideosQuery(AppClient.WEB, channelId))

        return RetrofitHelper.get(videos)?.let { BrowseMediaGroup(it, MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)) }
    }

    fun getChannelLive(channelId: String?): MediaGroup? {
        if (channelId == null) {
            return null
        }

        val live = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelLiveQuery(AppClient.WEB, channelId))

        return RetrofitHelper.get(live)?.let { LiveMediaGroup(it, MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)) }
    }

    fun getChannelSearch(channelId: String?, query: String?): MediaGroup? {
        return getChannelSearchWeb(channelId, query)
    }

    private fun getChannelSearchWeb(channelId: String?, query: String?, auth: Boolean = false): MediaGroup? {
        if (channelId == null || query == null) {
            return null
        }

        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val search = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelSearchQuery(AppClient.WEB, channelId, query))

        return RetrofitHelper.get(search, auth)?.let { BrowseMediaGroup(it, options) }
    }

    /**
     * Latest, Popular, Oldest
     */
    fun getChannelSortingOptions(channelId: String?, shorts: Boolean = false): List<MediaGroup?>? {
        return getChannelSortingOptionsWeb(channelId, shorts = shorts)
    }

    /**
     * Latest, Popular, Oldest, of the Videos tab or, MEETUBE(shorts sort), the Shorts tab
     */
    private fun getChannelSortingOptionsWeb(channelId: String?, auth: Boolean = false, shorts: Boolean = false): List<MediaGroup?>? {
        if (channelId == null) {
            return null
        }

        val options = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)
        val videos = mBrowseApi.getBrowseResult(if (shorts) BrowseApiHelper.getChannelShortsQuery(AppClient.WEB, channelId)
            else BrowseApiHelper.getChannelVideosQuery(AppClient.WEB, channelId))

        return RetrofitHelper.get(videos, auth)?.let {
            it.getChips()?.mapNotNull { if (it != null) ChipMediaGroup(it, options) else null }
        }
    }

    open fun getChannel(channelId: String?, params: String?): Pair<List<MediaGroup?>?, String?>? {
        if (channelId == null || params != null) {
            return getChannelTV(channelId, params) ?: getChannelWeb(channelId)?.let { Pair(it, null) }
        }
        if (BrowseServiceGates.youTubeChannelTabs) {
            getChannelWeb(channelId, tabsOnly = true)?.let { return Pair(it, null) }
        }
        // MEETUBE(members only): the TV client leaves members-only uploads out of a channel's Videos; WEB lists
        // them (marked Members only), so its first page is asked for alongside and stands in for that row.
        return runBlocking {
            val tv = async(Dispatchers.IO) { getChannelTV(channelId, null) }
            // No auth: WEB refuses the TV sign-in token, the way getChannelVideosWeb learned. Not a child of this
            // block, so a slow WEB is left behind instead of holding the page.
            val web = CoroutineScope(Dispatchers.IO).async { runCatching {
                RetrofitHelper.get(mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelVideosQuery(AppClient.WEB, channelId)), false)
                    ?.let { BrowseMediaGroup(it, MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS)) }
            }.getOrNull() }
            // ponytail: a WEB slower than TV by over 0.5 s opens the page without the members-only videos.
            tv.await()?.let { withMembersVideos(it, withTimeoutOrNull(500) { web.await() }) }
        } ?: getChannelWeb(channelId)?.let { Pair(it, null) }
    }

    /**
     * The TV row holding the channel's latest uploads (the one most of WEB's Videos page is in: its title is in
     * the person's language) swapped for WEB's page when WEB has uploads among them that TV left out.
     */
    private fun withMembersVideos(rows: Pair<List<MediaGroup?>?, String?>, web: MediaGroup?): Pair<List<MediaGroup?>?, String?> {
        val webIds = web?.mediaItems?.mapNotNull { it?.videoId }?.takeIf { it.isNotEmpty() } ?: return rows
        val list = rows.first ?: return rows
        val index = membersRow(list.map { group -> group?.mediaItems?.mapNotNull { it?.videoId } ?: emptyList() }, webIds)
        if (index < 0) return rows
        (web as? BaseMediaGroup)?.setTitle(list[index]?.title)
        return Pair(list.toMutableList().also { it[index] = web }, rows.second)
    }

    /**
     * @param tabsOnly MEETUBE(meetube#470): YouTube's tabs in YouTube's order, without the Home tab's shelves
     */
    private fun getChannelWeb(channelId: String?, auth: Boolean = false, tabsOnly: Boolean = false): List<MediaGroup?>? {
        if (channelId == null) {
            return null
        }

        val channelOptions = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL, channelId)
        val uploadOptions = MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS, channelId)
        val result = mutableListOf<MediaGroup>()

        val homeResult = getBrowseRedirect(channelId) {
            val home = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelHomeQuery(AppClient.WEB, it))
            RetrofitHelper.get(home, auth)
        }

        var shortTab: MediaGroup? = null

        // Skip Home (repeats Videos). MEETUBE: by its id, not its place: a channel with only Shorts has no Home.
        homeResult?.let { it.getTabs()?.filterNot { tab -> tab?.isHomeTab() == true }?.forEach {
            if (!tabsOnly && it?.title?.contains("Shorts") == true) { // move Shorts tab lower
                shortTab = TabMediaGroup(it, channelOptions)
                return@forEach
            }
            val title = it?.getTitle()
            if (title != null && result.firstOrNull { it.title == title } == null) // only unique rows
                result.add(TabMediaGroup(it, channelOptions)) } }

        shortTab?.let { result.add(it) } // move Shorts tab lower

        if (tabsOnly && result.isNotEmpty()) {
            return result
        }

        homeResult?.let { it.getNestedShelves()?.forEach {
            val title = it?.getTitle()
            if (it != null && result.firstOrNull { it.title == title } == null) // only unique rows
                result.add(ItemSectionMediaGroup(it, if (title == null) uploadOptions else channelOptions)) } } // playlists don't have a title

        if (result.isEmpty()) {
            val playlist = mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelQuery(AppClient.WEB, channelId))
            RetrofitHelper.get(playlist, auth)?.let {
                if (it.getTitle() != null) result.add(BrowseMediaGroup(it, uploadOptions))
            }
        }

        //if (result.isEmpty()) {
        //    getChannelResult(AppClient.WEB_REMIX, channelId)?.let {
        //        if (it.getTitle() != null) result.add(BrowseMediaGroup(it, MediaGroupOptions.createOptions(MediaGroup.TYPE_CHANNEL_UPLOADS)))
        //    }
        //}

        return result.ifEmpty { null }
    }

    private fun getChannelTV(channelId: String?, params: String?): Pair<List<MediaGroup?>?, String?>? {
        if (channelId == null) {
            return null
        }

        return getBrowseRowsTV({ BrowseApiHelper.getChannelQuery(it, channelId, params) }, MediaGroup.TYPE_CHANNEL, MediaGroup.TYPE_CHANNEL_UPLOADS)
    }

    /**
     * A special type of a channel that could be found inside Music section (see Liked row More button)
     */
    fun getGridChannel(channelId: String, params: String? = null): MediaGroup? {
        return getBrowseGridTV({ BrowseApiHelper.getChannelQuery(it, channelId, params) }, MediaGroup.TYPE_CHANNEL_UPLOADS)
    }

    open fun getGroup(reloadPageKey: String, type: Int, title: String?): MediaGroup? {
        return continueGroupTV(EmptyMediaGroup(reloadPageKey, type, title), true)
    }

    fun continueGroup(group: MediaGroup?): MediaGroup? {
        return when (group) {
            is ShortsMediaGroup -> continueShortsWeb(group.nextPageKey)
            is ShelfSectionMediaGroup -> continueGroupTV(group)
            is BrowseMediaGroupTV, is MergedMediaGroup -> continueGroupTV(group)
            is WatchNexContinuationMediaGroup -> continueGroupTV(group)
            is WebHomeMediaGroup -> continueChipWeb(group)
            else -> continueGroupWeb(group)?.firstOrNull()
        }
    }

    fun continueEmptyGroup(group: MediaGroup?): List<MediaGroup?>? {
        if (group?.nextPageKey != null) {
            return continueGroupTV(group)?.let { listOf(it) } ?: continueGroupWeb(group)
        } else if (group?.channelId != null) {
            return continueTabWeb(group)?.let { listOf(it) }
        }

        return null
    }

    fun continueSectionList(nextPageKey: String?, groupType: Int): Pair<List<MediaGroup?>?, String?>? {
        if (nextPageKey?.startsWith(WEB_HOME_KEY) == true) {
            return continueHomeWeb(nextPageKey.removePrefix(WEB_HOME_KEY))
        }
        return continueSectionListTV(nextPageKey, groupType)
    }

    /**
     * MEETUBE(web-home): signed in, Home is the account's web feed (FEwhat_to_watch), the one the
     * YouTube app ranks, instead of the TV Home's few fixed shelves, which came back much the same
     * on every load. It goes through the web sign-in: InnerTube refuses the TV token on WEB
     * (AppClient). Its pages go on as a section list, keyed [WEB_HOME_KEY], so the paced Home walk
     * and the Shorts walk page it like the TV Home; its groups carry no key of their own, or the
     * grid would page them a second time, without the sign-in. Null (an empty feed with history
     * off, or any failure) leaves Home to the TV path.
     */
    private fun getHomeWeb(forChips: Boolean = false): Pair<List<MediaGroup?>?, String?>? = synchronized(mHomeWebLock) {
        if (!mWatchingAccounts) {
            mWatchingAccounts = true
            YouTubeSignInService.instance().addOnAccountChange(mAccountReset) // held weakly: the field keeps it
        }
        if (!useWebHome()) {
            mHomeChips = null
            return null
        }
        // Cold start asks for Home and its chips at once. Whichever came first fetched the page; one
        // the chips fetched and Home has not shown yet is Home's (it used to wait out a second fetch).
        if (!forChips && BrowseServiceGates.webHomeRefresh) {
            BrowseServiceGates.webHomeRefresh = false
            mSparePage = null
            BrowseServiceGates.webHomeNext?.let { next -> continueHomeWeb(next)?.let { return it } }
        }
        if (!forChips) {
            BrowseServiceGates.webHomeResume?.let { resume ->
                BrowseServiceGates.webHomeResume = null
                continueHomeWeb(resume)?.let { mSparePage = null; return it }
            }
        }
        if (!forChips) {
            val spare = mSparePage
            mSparePage = null
            if (spare != null && System.currentTimeMillis() - mSpareAt < 10_000) {
                return spare
            }
        } else if (mHomeChips != null) {
            return null // Home's load, which this waited for, brought them
        }
        val page = fetchHomeWeb()
        if (forChips) {
            mSparePage = page
            mSpareAt = System.currentTimeMillis()
        }
        return page
    }

    private fun fetchHomeWeb(): Pair<List<MediaGroup?>?, String?>? {
        val result = webBrowse(JSONObject().put("browseId", "FEwhat_to_watch"), BrowseResult::class.java) ?: return null
        mChipCursor = 0
        mInChips = false
        val options = MediaGroupOptions.create(MediaGroup.TYPE_HOME)
        // The first chip is "All", the feed itself
        mHomeChips = result.getChips()?.drop(1)?.mapNotNull { chip ->
            val token = chip?.getContinuationToken()
            val title = chip?.getTitle()
            if (token != null && title != null) WebHomeMediaGroup(null, options, token, title) else null
        }
        // #646: a first page with no videos (empty, or only Mixes) goes on to the chips instead of
        // leaving Home empty with its chips showing.
        return webHomePage(result.getItems(), result.getSections(), result.getContinuationToken())
            ?: nextChipToken()?.let { continueHomeWeb(it) }
    }

    /**
     * MEETUBE(web-home): YouTube's own chips over the account's web Home (topics, Mixes, Podcasts,
     * "New to you"...), from the last Home load, or a load of its own before any. Each is an empty
     * group whose key opens that chip's feed; [continueGroup] pages it through the web sign-in.
     */
    fun getHomeChips(): List<MediaGroup?>? {
        if (!useWebHome()) {
            return emptyList() // TV Home: its topic chips stay
        }
        if (mHomeChips == null) {
            getHomeWeb(forChips = true)
        }
        return mHomeChips
    }

    private fun continueChipWeb(group: WebHomeMediaGroup): MediaGroup? {
        val token = group.nextPageKey ?: return null
        val result = webBrowse(JSONObject().put("continuation", token), ContinuationResult::class.java) ?: return null
        return WebHomeMediaGroup(result.getItems(), MediaGroupOptions.create(group.type), result.getContinuationToken(), group.title)
    }

    /**
     * #603: a page of nothing but Mixes (filtered out) made [webHomePage] null, which the Home walk
     * takes for the end of the feed: Home stopped loading for good. Such a page is skipped instead.
     */
    private fun continueHomeWeb(token: String): Pair<List<MediaGroup?>?, String?>? {
        var next = token
        repeat(3) { // ponytail: 3 empty pages in a row still end the feed, so no request loop
            val result = webBrowse(JSONObject().put("continuation", next), ContinuationResult::class.java) ?: return null
            webHomePage(result.getItems(), result.getSections(), result.getContinuationToken())?.let { return it }
            // A chip of nothing but Mixes (filtered out) gives way to the next chip.
            next = (if (mInChips) nextChipToken() else null) ?: result.getContinuationToken() ?: nextChipToken() ?: return null
        }
        return null
    }

    /**
     * #656: YouTube's web Home ends after ~11 pages, and loading it again gives the same pages, so
     * Home stopped at ~200 cards. Past its end it goes on through Home's own chips, one after another
     * (each a feed of its own: New to you, the topics, Music...), the way the YouTube app never runs dry.
     */
    private fun nextChipToken(): String? {
        val chips = mHomeChips ?: return null
        while (mChipCursor < chips.size) {
            val token = chips[mChipCursor++]?.nextPageKey
            if (token != null) {
                mInChips = true
                return token
            }
        }
        return null
    }

    @Volatile
    private var mChipCursor = 0
    @Volatile
    private var mInChips = false

    private fun webHomePage(items: List<ItemWrapper?>?, sections: List<RichSectionRenderer?>?, pageNext: String?): Pair<List<MediaGroup?>?, String?>? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_HOME)
        // The web feed fills up with "Mix - ..." radio tiles (RD playlists), far more than the
        // YouTube app's Home shows; they stay one tap away under YouTube's own Mixes chip.
        val videos = items?.filterNot { it?.getPlaylistId()?.startsWith("RD") == true }
        val groups = mutableListOf<MediaGroup?>(WebHomeMediaGroup(videos, options))
        sections?.forEach { if (it != null) groups.add(RichSectionMediaGroup(it, options)) }
        groups.removeAll { it == null || it.isEmpty }
        android.util.Log.d("NetPath", "web-home page items=${items?.size ?: 0} mixes=${(items?.size ?: 0) - (videos?.size ?: 0)} sections=${sections?.size ?: 0} next=${pageNext != null} chips=$mChipCursor")
        if (groups.isEmpty()) return null
        val next = pageNext ?: nextChipToken()
        BrowseServiceGates.webHomeNext = next // a refresh goes on from here (#603); the feed's end starts it over
        return Pair(groups, next?.let { WEB_HOME_KEY + it })
    }

    /**
     * The web session outlives the main account: with "no account" picked it still had the cookies,
     * so Home stayed the signed-in feed. Web Home only goes with a main account. A brand account
     * (page id) gets the TV feed: the web session speaks as its owner, only the TV one as the brand.
     */
    private fun useWebHome() = BrowseServiceGates.webHome && YouTubeSignInService.instance().isSigned() &&
            (YouTubeSignInService.instance().selectedAccount as? com.liskovsoft.googlecommon.service.oauth.YouTubeAccount)?.pageIdToken == null

    @Volatile
    private var mHomeChips: List<MediaGroup?>? = null
    private val mHomeWebLock = Any()
    @Volatile
    private var mSparePage: Pair<List<MediaGroup?>?, String?>? = null
    private var mSpareAt = 0L
    @Volatile
    private var mWatchingAccounts = false

    /**
     * MEETUBE(issue #678): the web Home's chips, spare page and next page are the account's own. A
     * switch drops them, or the next account's Home went on from the last one's feed. Not under
     * [mHomeWebLock]: a Home fetch holds it, and this runs on the switch.
     */
    private val mAccountReset = SignInService.OnAccountChange {
        mHomeChips = null
        mSparePage = null
        mChipCursor = 0
        mInChips = false
        BrowseServiceGates.webHomeNext = null
        BrowseServiceGates.webHomeResume = null
    }

    private fun <T> webBrowse(body: JSONObject, type: Class<T>): T? {
        if (!WebSession.isSignedIn()) {
            return null
        }
        return try {
            Gson().fromJson(WebSession.post("browse", body).toString(), type)
        } catch (e: Exception) {
            android.util.Log.d("NetPath", "web-home failed " + e.javaClass.simpleName)
            null
        }
    }

    private fun continueSectionListTV(nextPageKey: String?, groupType: Int): Pair<List<MediaGroup?>?, String?>? {
        if (nextPageKey == null) {
            return null
        }

        val options = MediaGroupOptions.create(groupType)
        val continuationResult =
            mBrowseApi.getContinuationResultTV(BrowseApiHelper.getContinuationQuery(options.clientTV, nextPageKey))

        return RetrofitHelper.get(continuationResult)?.let {
            val result = mutableListOf<MediaGroup?>()
            it.getShelves()?.forEach { if (it != null) addOrMerge(result, ShelfSectionMediaGroup(it, options)) }
            Pair(result, it.getContinuationToken())
        }
    }

    private fun continueTabWeb(group: MediaGroup?, auth: Boolean = false): MediaGroup? {
        if (group?.channelId == null) {
            return null
        }

        val options = MediaGroupOptions.create(group.type)
        val browseResult =
            mBrowseApi.getBrowseResult(BrowseApiHelper.getChannelQuery(AppClient.WEB, group.channelId, group.params))

        return RetrofitHelper.get(browseResult, auth)?.let { BrowseMediaGroup(it, options).apply { title = group.title } }
    }

    /**
     * NOTE: Can continue Chip or Group
     */
    private fun continueGroupWeb(group: MediaGroup?, auth: Boolean = false): List<MediaGroup?>? {
        if (group?.nextPageKey == null) {
            return null
        }

        val options = MediaGroupOptions.create(group.type)
        val continuationResult =
            mBrowseApi.getContinuationResult(BrowseApiHelper.getContinuationQuery(AppClient.WEB, group.nextPageKey))

        return RetrofitHelper.get(continuationResult, auth)?.let {
            val result = mutableListOf<MediaGroup?>()

            result.add(ContinuationMediaGroup(it, options).apply { title = group.title })
            it.getSections()?.forEach { if (it != null) result.add(RichSectionMediaGroup(it, options)) }

            result
        }
    }

    private fun continueGroupTV(group: MediaGroup?, continueIfNeeded: Boolean = false): MediaGroup? {
        if (group?.nextPageKey == null) {
            return null
        }

        val options = MediaGroupOptions.create(group.type)
        val continuationResult =
            mBrowseApi.getContinuationResultTV(BrowseApiHelper.getContinuationQuery(options.clientTV, group.nextPageKey))

        return RetrofitHelper.get(continuationResult)?.let {
            // Prepare to move LIVE items to the top. Multiple results should be combined first.
            val (overrideItems, overrideKey) = if (continueIfNeeded) continueIfNeededTV(it.getItems(), it.getContinuationToken(), options) else Pair(null, null)

            WatchNexContinuationMediaGroup(it, options, overrideItems = overrideItems, overrideKey = overrideKey).apply { title = group.title }
        }
    }

    private fun getBrowseRowsWeb(query: String, sectionType: Int, auth: Boolean = false): List<MediaGroup?>? {
        val options = MediaGroupOptions.create(sectionType)
        val browseResult = mBrowseApi.getBrowseResult(query)

        return RetrofitHelper.get(browseResult, auth)?.let {
            val result = mutableListOf<MediaGroup?>()

            // First chip is always empty and corresponds to current result.
            // Also title used as id in continuation. No good.
            // NOTE: First tab on home page has no title.
            result.add(BrowseMediaGroup(it, MediaGroupOptions.create(sectionType))) // always renders first tab
            it.getTabs()?.drop(1)?.forEach { if (it?.getTitle() != null) result.add(TabMediaGroup(it, options)) }
            it.getSections()?.forEach { if (it?.getTitle() != null) addOrMerge(result, RichSectionMediaGroup(it, options)) }
            it.getChips()?.forEach { if (it?.getTitle() != null) result.add(ChipMediaGroup(it, options)) }

            result
        }
    }

    private fun getBrowseRowsTV(query: (AppClient) -> String, sectionType: Int, gridType: Int = MediaGroup.TYPE_UNDEFINED): Pair<List<MediaGroup?>?, String?>? {
        val rowsOptions = MediaGroupOptions.create(sectionType)
        val gridOptions = MediaGroupOptions.create(gridType)
        val browseResult = mBrowseApi.getBrowseResultTV(query(rowsOptions.clientTV))

        return RetrofitHelper.get(browseResult)?.let {
            val result = mutableListOf<MediaGroup?>()
            it.getShelves()?.forEach { if (it != null) addOrMerge(result, ShelfSectionMediaGroup(it, rowsOptions)) }

            if (result.isEmpty()) // playlist
                addOrMerge(result, BrowseMediaGroupTV(it, gridOptions))

            Pair(result, it.getContinuationToken())
        }
    }

    private fun getBrowseGridTV(query: (AppClient) -> String, sectionType: Int, shouldContinue: Boolean = false): MediaGroup? {
        val options = MediaGroupOptions.create(sectionType)
        val browseResult = mBrowseApi.getBrowseResultTV(query(options.clientTV))

        return RetrofitHelper.get(browseResult)?.let {
            // Prepare to move LIVE items to the top. Multiple results should be combined first.
            var continuation: Pair<List<ItemWrapper?>?, String?>? = null
            if (shouldContinue) {
                continuation = continueIfNeededTV(it.getItems(), it.getContinuationToken(), options)
            }

            BrowseMediaGroupTV(it, options, overrideItems = continuation?.first, overrideKey = continuation?.second)
        }
    }

    private fun addOrMerge(result: MutableList<MediaGroup?>, group: MediaGroup) {
        // Always add, merging will be done later
        result.add(group)
    }

    private fun getRecommendedWeb(): List<MediaGroup?>? {
        val options = MediaGroupOptions.create(MediaGroup.TYPE_HOME)
        val guideResult = mBrowseApi.getGuideResult(PostDataHelper.createQueryWeb(""))

        return RetrofitHelper.get(guideResult)?.let {
            val result = mutableListOf<MediaGroup?>()

            it.getRecommended()?.forEach { if (it != null) result.add(RecommendedMediaGroup(it, options)) }

            result
        }
    }

    private fun getSubscribedShortsWeb(): List<MediaItem?>? {
        val browseResult = mBrowseApi.getBrowseResult(BrowseApiHelper.getSubscriptionsQuery(AppClient.WEB))

        return RetrofitHelper.get(browseResult)?.let { it.getShortItems()?.let { SubscribedShortsMediaGroup(it) } }?.mediaItems
    }

    private fun getBrowseRedirect(browseId: String, browseExpression: (String) -> BrowseResult?): BrowseResult? {
        val result = browseExpression(browseId)
        return if (result?.getRedirectBrowseId() != null) browseExpression(result.getRedirectBrowseId()!!) else result
    }

    private fun continueIfNeededTV(items: List<ItemWrapper?>?, continuationKey: String?, options: MediaGroupOptions): Pair<List<ItemWrapper?>?, String?> {
        var combinedItems: List<ItemWrapper?>? = items
        var combinedKey: String? = continuationKey

        // Phone gate: the serial pre-combine below runs BEFORE the group is emitted, i.e. the
        // user stares at an empty grid for every round trip it makes. Returning the first page
        // as overrideItems keeps the live-first sort semantics (applied per emitted window).
        if (BrowseServiceGates.skipContinuationPreCombine) {
            return Pair(combinedItems, combinedKey)
        }

        for (i in 0 until 10) {
            // NOTE: bigger max value help moving live videos to the top (e.g. sorting)
            if (combinedKey == null || (combinedItems?.size ?: 0) > 60)
                break

            val result =
                mBrowseApi.getContinuationResultTV(BrowseApiHelper.getContinuationQuery(options.clientTV, combinedKey))

            combinedKey = null

            RetrofitHelper.get(result)?.let {
                combinedItems = (combinedItems ?: emptyList()) + (it.getItems() ?: emptyList())
                combinedKey = it.getContinuationToken()
            }
        }

        return Pair(combinedItems, combinedKey)
    }
}

internal typealias HomeRows = Pair<List<MediaGroup?>?, String?>

/**
 * NEWTUBE(feed-avatars): the channel avatars of the last Subscriptions response, for
 * [BrowseService2.getSubscribedChannelAvatars]. An account change empties it, and a response that
 * was requested before the change is not kept (generation check).
 */
internal object SubscribedChannelAvatars : SignInService.OnAccountChange {
    @Volatile
    private var avatars: Map<String, String>? = null
    @Volatile
    private var generation = 0
    @Volatile
    private var watchingAccounts = false

    fun generation(): Int {
        if (!watchingAccounts) {
            watchingAccounts = true
            // The account manager holds listeners weakly; this object is a static singleton.
            YouTubeSignInService.instance().addOnAccountChange(this)
        }
        return generation
    }

    fun put(tabs: List<TabRenderer>?, requestedAt: Int) {
        if (tabs == null) {
            return // not a page with a channel column: keep what is known
        }
        val result = LinkedHashMap<String, String>(tabs.size * 2)
        for (tab in tabs) {
            val channelId = tab.getChannelId() ?: continue
            val url = tab.getThumbnails()?.getHighResThumbnailUrl() ?: continue
            result[channelId] = url
        }
        synchronized(this) {
            if (requestedAt == generation) {
                avatars = java.util.Collections.unmodifiableMap(result)
            }
        }
    }

    fun get(): Map<String, String>? = avatars

    @Synchronized
    override fun onAccountChanged(account: Account?) {
        generation++
        avatars = null
    }
}

/**
 * NEWTUBE(home-parallel): signed-out Home. The personalized home query ("probe") is empty for a
 * visitor with no watch history, and the fallback is four TV topic feeds. Two changes, both keeping
 * the old result: feed order and merge are unchanged, and the first feed failure (in feed order)
 * still propagates, exactly as the serial loop did.
 *  - The topic feeds run in parallel (one round trip instead of four).
 *  - An empty probe is remembered for the process (30 min, cleared by any account change or by a
 *    personalized answer). While it holds, a refresh fires the probe TOGETHER with the topic feeds
 *    instead of in front of them, so the moment watch history personalizes the visitor's home the
 *    next refresh still shows it - at the cost of one extra request, never an extra round trip.
 * Non-empty homes take the same single request as before. Signed-in homes come here too: an
 * account with watch history off gets the same empty Home.
 */
internal object AnonymousHome : SignInService.OnAccountChange {
    const val VERDICT_TTL_MS = 30 * 60 * 1_000L
    private const val NO_VERDICT = -1L

    @Volatile
    private var emptySinceMs = NO_VERDICT
    @Volatile
    private var watchingAccounts = false
    /** Test seam. */
    @Volatile
    internal var clock: () -> Long = { System.currentTimeMillis() }

    fun resolve(probe: () -> HomeRows?, topicFeeds: List<() -> HomeRows?>): HomeRows? {
        val startMs = clock()
        val verdictSinceMs = emptySinceMs
        val verdictAgeMs = if (verdictSinceMs == NO_VERDICT) -1L else clock() - verdictSinceMs

        if (verdictAgeMs in 0 until VERDICT_TTL_MS) {
            val results = fetchAll(listOf(probe) + topicFeeds)
            val home = results[0].getOrNull()

            if (isPersonalized(home)) {
                clearVerdict()
                logNetPath("home-anon probe=personalized verdict=cleared parallel=${results.size} ms=${clock() - startMs}")
                return home
            }

            if (home != null) {
                markEmpty() // re-confirmed
            }

            val merged = mergeTopicFeeds(results.drop(1))
            logNetPath("home-anon verdict=empty age=${verdictAgeMs / 1_000}s probe+topics parallel=${results.size} " +
                    "probe=${describe(results[0])} rows=${merged.first?.size ?: 0} ms=${clock() - startMs}")
            return merged
        }

        val home = probe()

        if (isPersonalized(home)) {
            if (verdictSinceMs != NO_VERDICT) {
                clearVerdict() // expired verdict, and the visitor has history now
            }
            return home
        }

        if (home != null) {
            markEmpty()
        }

        val merged = mergeTopicFeeds(fetchAll(topicFeeds))
        logNetPath("home-anon probe=${if (home != null) "empty" else "null"} topics parallel=${topicFeeds.size} " +
                "rows=${merged.first?.size ?: 0} ms=${clock() - startMs}")
        return merged
    }

    /** Same merge as the old serial loop: feed order, and the first failure in feed order propagates. */
    internal fun mergeTopicFeeds(results: List<Result<HomeRows?>>): HomeRows {
        val rows = mutableListOf<MediaGroup?>()

        for (result in results) {
            result.getOrThrow()?.first?.let { rows.addAll(it) }
        }

        return Pair(rows.ifEmpty { null }, null)
    }

    /** Runs [tasks] concurrently (blocking calls, IO dispatcher) and returns their outcomes in input order. */
    internal fun <T> fetchAll(tasks: List<() -> T>): List<Result<T>> {
        if (tasks.size <= 1) {
            return tasks.map { runCatching { it() } }
        }

        return runBlocking {
            tasks.map { task -> async(Dispatchers.IO) { runCatching { task() } } }.awaitAll()
        }
    }

    internal fun isPersonalized(home: HomeRows?): Boolean = home?.first?.any { it?.isEmpty == false } == true

    internal fun hasEmptyVerdict(): Boolean = emptySinceMs != NO_VERDICT && clock() - emptySinceMs < VERDICT_TTL_MS

    fun watchAccountChanges() {
        if (!watchingAccounts) {
            watchingAccounts = true
            // The account manager holds listeners weakly; this object is a static singleton.
            YouTubeSignInService.instance().addOnAccountChange(this)
        }
    }

    override fun onAccountChanged(account: Account?) {
        // Sign in/out or switch regenerates the visitor (AppService.invalidateCache): verdict is stale.
        if (emptySinceMs != NO_VERDICT) {
            logNetPath("home-anon verdict=cleared reason=account-change")
        }
        clearVerdict()
    }

    internal fun clearVerdict() {
        emptySinceMs = NO_VERDICT
    }

    private fun markEmpty() {
        emptySinceMs = clock()
    }

    private fun describe(result: Result<HomeRows?>): String {
        return result.exceptionOrNull()?.let { "error:" + it.javaClass.simpleName } ?: if (result.getOrNull() == null) "null" else "empty"
    }

    private fun logNetPath(message: String) {
        android.util.Log.d("NetPath", message)
    }
}

/**
 * MEETUBE(members only): which of the TV channel's rows ([rows], their video ids) is its Videos row, to be replaced
 * by WEB's page ([web]), or -1: the row sharing the most ids with WEB's (at least half its own), and only when WEB
 * has an upload within that row's span that the row lacks.
 */
internal fun membersRow(rows: List<List<String>>, web: List<String>): Int {
    val webSet = web.toSet()
    var best = -1
    var bestShared = 0
    rows.forEachIndexed { i, ids ->
        val shared = ids.count { it in webSet }
        if (ids.size >= 3 && shared * 2 >= ids.size && shared > bestShared) {
            best = i
            bestShared = shared
        }
    }
    if (best < 0) return -1
    val tv = rows[best].toSet()
    val last = web.indexOfLast { it in tv }
    return if (web.subList(0, last + 1).any { it !in tv }) best else -1
}
