package com.liskovsoft.youtubeapi.browse.v2

/**
 * Phone-only static gates for the browse services, set from the app's Application class
 * (mirrors VideoInfoService.setPreferNoPotClient — the TV flavors never call these, so
 * upstream behavior is unchanged by default). Lives outside the internal BrowseService2
 * class so the app module can reach it.
 */
object BrowseServiceGates {
    /**
     * Emit grids after ONE /browse instead of blocking first paint behind the TV pre-combine
     * loop (continueIfNeededTV: up to 10 serial continuations gathering 60+ items, purely so
     * live streams can be sorted above page-1 items). Page 1 keeps its own live-first stable
     * sort — the combined window just shrinks to one page — and deeper pages arrive through
     * the normal scroll-driven pagination instead of in front of the first paint.
     */
    @JvmStatic
    @Volatile
    var skipContinuationPreCombine: Boolean = false

    /**
     * NEWTUBE(lazy-home): lets the app pace a section-list walk instead of draining every
     * continuation page back to back. YouTubeContentService consults it before each section-list
     * continuation request; null (the default, and always on TV) keeps the eager walk.
     */
    @JvmStatic
    @Volatile
    var sectionListPacer: SectionListPacer? = null

    /**
     * MEETUBE(meetube#470): a channel opens with YouTube's own tabs (Videos, Shorts, Live, Playlists...,
     * read from WEB) instead of the TV page's shelves (every custom playlist shelf a tab of its own).
     * The TV page stays the fallback when WEB has none.
     */
    @JvmStatic
    @Volatile
    var youTubeChannelTabs: Boolean = false

    /**
     * MEETUBE(web-home): signed in, Home is the web feed YouTube ranks for the account (with its
     * chips); off, the TV Home's shelves.
     */
    @JvmStatic
    @Volatile
    var webHome: Boolean = false

    /**
     * MEETUBE(#603): set by a pull to refresh, used up by the next web Home load. YouTube answers
     * the same first pages to every fresh FEwhat_to_watch, so a refresh goes on from the last page
     * loaded instead: new videos every time.
     */
    @JvmStatic
    @Volatile
    var webHomeRefresh: Boolean = false

    /**
     * MEETUBE(#656): the web Home's next page, after the last one loaded. The app keeps it when it
     * goes to the background and hands it back as [webHomeResume] on the next open.
     */
    @JvmStatic
    @Volatile
    var webHomeNext: String? = null

    /**
     * MEETUBE(#656): used up by the first web Home load: it goes on from this page. Every open used
     * to show the same Home, YouTube answers the same first pages to every fresh FEwhat_to_watch.
     * A token that no longer works falls back to that fresh first page.
     */
    @JvmStatic
    @Volatile
    var webHomeResume: String? = null

    fun interface SectionListPacer {
        /**
         * Blocks the walking thread until page [nextPage] (2 = the first continuation) of a
         * [groupType] section list may be fetched. Returning false ends the walk: the
         * observable completes with the pages emitted so far. Must return promptly once
         * [disposal] reports the subscriber gone.
         */
        fun awaitNextPage(groupType: Int, nextPage: Int, disposal: Disposal): Boolean
    }

    fun interface Disposal {
        fun isDisposed(): Boolean
    }
}
