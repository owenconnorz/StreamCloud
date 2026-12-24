// MeeTube TV: a YouTube client for LG webOS TVs (webOS 3.x, Chrome 38).
// Lightweight screens (rail, tile rows) show YouTube's data, requested from a
// hidden youtube.com page with the TV's YouTube sign-in (api/youtube.ts).
// Videos play in the app's own player (player/own-player.ts) or in YouTube's
// TV app, hidden inside this one with YouTube AdFree's ad hooks
// (player/tv-app.ts); that app warms up when idle so a picked video opens at
// once. The account is shared with YouTube's app and switched via
// "Who's watching?". Page tiles (playlist, channel, History) open over the
// section and are prefetched when focus rests on them; each section keeps its
// open pages. Back from a video returns to where it was picked; Back in the
// rail goes to the start page, then exits. Debug hooks live in window.__meetube (debug.ts).

import { TextPage } from './ui/text-page.js';
import { afterFrame, atLoad, atShown, fadeInImages, h, isStandingBy, LAYOUT_HEIGHT, LAYOUT_WIDTH, layoutBox, standsBy, toggleClass } from './core/dom.js';
import { lunaAsk } from './core/luna.js';
import { screenAgain, signedAhead, takeScreenHdr } from './api/streams.js';
import { language, rightToLeftRules, setLanguage, tr } from './core/i18n.js';
import { ASK_MS, MeeTubeKey, initKeys, isTyping, KEY, keyCame, lastKeyAt, ownPress, sendKey, setActive, setHoldOk } from './core/keys.js';
import { initPerf, mark, noteKey } from './core/perf.js';
import { readRest } from './core/rest.js';
import { dropped, watchScripts } from './core/problems.js';
import { android, exitApp, ignorePointer, oldEngine, stopListening } from './core/platform.js';
import { applyBuffer, applyEffects, applyPip } from './android/effects.js';
import { initPointer, Layer, takesPointer } from './core/pointer.js';
import { initScreenSaver } from './core/screensaver.js';
import { initDim, touched as dimTouched } from './ui/dim.js';
import { load, save } from './core/store.js';
import { readTwelveHour, Retries } from './core/time.js';
import { View } from './core/view.js';
import { PROBLEM, toast, toastDark } from './ui/toast.js';
import { glow } from './ui/glow.js';
import { screenIsOff, screenKey, screenLayer, screenOff, screenWake } from './ui/screen-off.js';
import { googleOf, keptProfiles, ownChannel, Profile, profiles, signOut } from './api/accounts.js';
import { saveAvatars } from './api/avatars.js';
import { Channel, channelAhead, channelHandle, isChannel, isShortsTab, keptChannel } from './api/channel.js';
import { downloadRows, hasDownloads, hearDownloads } from './api/downloads.js';
import { localChannels, localLater, localLibrary } from './api/local-lists.js';
import { dearrowFetch, dearrowOn, saveDearrow, Wanted } from './api/dearrow.js';
import { allVideos, first, get, home, keepable, keptPage, listNext, OLD_MS, page, Page, pageAhead as fetchPageAhead, pagePicture, PageButton, PlaylistInfo, Rows, searchAhead as fetchSearchAhead, sized, SubChannel, subscriptions, tabAhead, tapAhead, text, thumbnail, toastOf, Video } from './api/feed.js';
import { trending } from './api/charts.js';
import { followPicture } from './ui/tint.js';
import { freshGuideNames, guideNames } from './api/guide.js';
import { forgetLooks, visited } from './api/looked.js';
import { forgetChannelCaptions } from './api/channel-captions.js';
import { forgetKeptSpeeds } from './api/speeds.js';
import { remindersAnew, tellAgain, tellReminders } from './api/reminders.js';
import { forgetKept, pruneKept } from './api/kept-pages.js';
import { prepareNames } from './api/languages.js';
import { ownerIs, ownKey, prefs, setPref, Shortcut, ShortcutTarget } from './api/prefs.js';
import { forgetRecentSearches } from './api/suggest.js';
import { takeOldPins, takeOldSignIn } from './api/oldapp.js';
import { bindable, passShortcutKeys, PLAYER, releaseKeys, runsOver, SCREENS, shortcutAt } from './api/shortcuts.js';
import { forgetSaves, restOn, run, Subscribe, watchInfo } from './api/watch.js';
import { forgetRows, keepRows, keptFor, keptRows } from './api/kept-rows.js';
import { account, guestChosen, Identity, isBrand, lastAccount, NO_TOKEN, onAccountChange, useGuest, useIdentity } from './api/youtube.js';
import { forgetHistorySettings } from './api/account-settings.js';
import { aiDue, aiWhy, keepCount, reportAi, setAiChannel, watchList } from './api/aislist.js';
import { channelOf, FilterScreen, hidesChannels, manyChannels, toggleFilters, toggleShorts } from './api/filters.js';
import { ListQueue, mixQueue } from './player/list-queue.js';
import { OwnPlayer } from './player/own-player.js';
import { cardOf, cardsLeft, cardsShown, hasHomeCards } from './api/home-cards.js';
import { addRow, hasHomeRows, homeFrom, isRow, LATER, removeRow, rowPage, rowsAnew, rowsDue } from './api/home-rows.js';
import { forgetPages, openPages } from './api/page-store.js';
import { cancelPreload, firstStreams, preloadFirst, preloadVideo, startSoon } from './player/preload.js';
import { TilePreview } from './player/preview.js';
import { TvApp } from './player/tv-app.js';
import { apply, askToClear, flipSubscription } from './ui/account.js';
import { Question } from './ui/question.js';
import { PanelLine, SidePanel } from './ui/side-panel.js';
import { restTitle, stopTitle } from './ui/long-title.js';
import { applySlides, applyTheme, hideKey, homeScreen, isTinting, onTinting, layBehindSoon, marginTried, screenTiles, lookOf, metrics, MINE, onTextSize, onTrying, plainLook, prepareSheets, setAutoHide,
    setSpaceKey, showHides, sideHidden, sidePad, sizesTrying, spaceKey, tilesTrying, topHidden, TOPICS, tryMargin, useWhoDark } from './ui/theme.js';
import { TileScreen } from './ui/tile-sizes.js';
import { shownStyle } from './ui/clock.js';
import { openTileMenu } from './ui/tile-menu.js';
import { ACCOUNT_PICTURE_PX, setLogoAccount } from './ui/logo.js';
import './ui/themes/youtube.js';
import { AccountsView } from './views/accounts.js';
import { SignInView } from './views/signin.js';
import { arranged, PillItem, PillsEdit } from './views/pills-edit.js';
import { Rail, RailEntry, RailItem } from './views/rail.js';
import { Cast, launchedLink, launchParams } from './cast.js';
import { SearchView } from './views/search.js';
import { debugHooks } from './debug.js';
import { ChannelView, KnownChannel } from './views/channel.js';
import { playerPlaylists, SettingsView } from './views/settings.js';
import { BarPills, FeedOptions, FeedTexts, FeedView, KeptFeed, onFailed } from './views/videos.js';
import { shuffle } from './views/list-stage.js';
import { copied, forgetWatched, noteWatched, startPicture, watchedAt } from './views/tiles.js';
import { SubscriptionsView } from './views/subscriptions.js';
import { ShortcutPrompt, wayLines } from './views/shortcuts.js';
import { LibraryView } from './views/library.js';

// The build version (filled in by tools/build_app.mjs), exposed on the page
document.documentElement.setAttribute('data-version', '__STREAMCLOUD_VERSION__');
// A language written right to left: its texts' direction, by rules of the page's own for those languages alone
// (core/i18n.ts rightToLeftRules), there before the first screen is made
var rtlRules = rightToLeftRules();
if (rtlRules) {
    var rtlStyle = document.createElement('style');
    rtlStyle.textContent = rtlRules;
    document.head.appendChild(rtlStyle);
}

initPerf();
// (a script's own failure from here on is noted: Settings › About › Latest problems)
watchScripts();
mark('start');
var root = document.getElementById('app') as HTMLElement;
/** The classes of #app drawn after every key, as written (drawRootClass) */
var rootClasses: { [name: string]: boolean } = {};
var stage = h('div', 'bd-stage');
// Theme first: screens are laid out with its sizes, and beside the rail as Settings › Screens › Auto-hide has them
applyTheme(prefs().theme);
setAutoHide(prefs().autoHide, prefs().autoHideLeft, prefs().autoHideTop);
hideClasses();
applySlides();
// The times of day in 12 or 24 hours as the profile in front has it (Settings › Screens › Time format)
readTwelveHour(function () { return prefs().clock12; });
/** Screens that are one YouTube browse page: Library and the topic pages from the TV app's rail (/guide). Films are
 * left out: mostly paid films, which the app's player cannot play */
var BROWSE: { [id: string]: { label: string; browseId: string } } = {
    library: { label: tr('Library'), browseId: 'FElibrary' },
    gaming: { label: tr('Gaming'), browseId: 'FEtopics_gaming' },
    podcasts: { label: tr('Podcasts'), browseId: 'FEtopics_podcasts' },
    music: { label: tr('Music'), browseId: 'FEtopics_music' },
    movies: { label: tr('Movies'), browseId: 'FEtopics_movies' },
    sports: { label: tr('Sports'), browseId: 'FEtopics_sports' }
};
/** The account's own lists the sidebar shows after Library, each its YouTube page (Library's cards opened them before) */
var YOURS: { [id: string]: { label: string; browseId: string } } = {
    history: { label: tr('History'), browseId: 'FEhistory' },
    later: { label: tr('Watch later'), browseId: 'VLWL' },
    playlists: { label: tr('Playlists'), browseId: 'FEplaylist_aggregation' }
};
// YouTube's own names for them, as its guide gave them last (Films, Sport where it says so)
var named = guideNames();
for (var browsed in BROWSE) {
    BROWSE[browsed].label = named[BROWSE[browsed].browseId] || BROWSE[browsed].label;
}
// As the TV app's rail: sections, a divider, topics, Settings at the bottom. Shorts opens the Shorts screen (no section).
// Search, Gaming, Music and Sports start hidden: Home's bar has them (the search bar, the topic pills: pillFree); shown in
// Settings › Screens › Edit sidebar
var RAIL: RailItem[] = [
    { id: 'search', label: tr('Search'), icon: 'search', later: true },
    { id: 'home', label: tr('Home'), icon: 'home' },
    { id: 'shorts', label: named.shorts || tr('Shorts'), icon: 'shorts', opens: openShorts },
    { id: 'subscriptions', label: tr('Subscriptions'), icon: 'subscriptions' },
    { id: 'library', label: BROWSE.library.label, icon: 'library' },
    { id: 'history', label: YOURS.history.label, icon: 'history' },
    { id: 'later', label: YOURS.later.label, icon: 'bookmark' },
    { id: 'playlists', label: YOURS.playlists.label, icon: 'playlist' },
    { id: 'downloads', label: tr('Downloads'), icon: 'download' },
    { id: 'gaming', label: BROWSE.gaming.label, icon: 'gaming', divider: true, later: true },
    { id: 'trending', label: tr('Trending'), icon: 'trending' },
    { id: 'podcasts', label: BROWSE.podcasts.label, icon: 'podcasts' },
    { id: 'music', label: BROWSE.music.label, icon: 'music', later: true },
    { id: 'movies', label: BROWSE.movies.label, icon: 'movies' },
    { id: 'sports', label: BROWSE.sports.label, icon: 'sports', later: true },
    { id: 'settings', label: tr('Settings'), icon: 'settings', bottom: true }
].filter(function (r) { return r.id !== 'downloads' || hasDownloads(); });
// A section shown by resting on its entry waits a moment before asking YouTube (the focus may move on); Right or OK: at once
var menu = new Rail(RAIL, switchSection, leaveMenu, logoEntries, standsReady);
// (one's own entry deleted in Edit sidebar)
menu.onUnpin = function (id) {
    setPref('railPins', prefs().railPins.filter(function (p) { return 'pin:' + p.browseId !== id; }));
    menu.setPins(pinItems());
    toast(tr('Removed from the sidebar'), 'check');
};
// (OK on the sidebar's entry of the screen shown, Home's as 1.x: its feed fetched anew, as the Refresh shortcut)
menu.onAgain = function (id) {
    var view = sections[id];
    if (view && view.refresh && view.refresh()) {
        toast(tr('Refreshing…'));
    }
};
// (the account's own entries, order and hidden ones: Add to sidebar, Settings › Screens › Edit sidebar; an update of
// MeeTube TV 1.x brings the playlists and channels of its sidebar along, once: api/oldapp.ts)
var oldPins = takeOldPins().filter(function (pin) { return !prefs().railPins.some(function (p) { return p.browseId === pin.browseId; }); });
if (oldPins.length) {
    setPref('railPins', prefs().railPins.concat(oldPins));
}
menu.setPins(pinItems());
menu.arrange(prefs().railOrder, prefs().railHidden);
root.appendChild(stage);
root.appendChild(menu.el);
// A click on the rail's items moves the keys there (what it is on takes the focus inside: core/pointer.ts); the open
// rail takes the clicks beside it (pointerLayer)
takesPointer(menu.el, function (target, under) {
    if (under) {
        menuFocused = true;
        menu.pointed();
    }
    return null;
});
var tv = new TvApp(document.body);
mark('tv app');
var own = new OwnPlayer(document.body);
mark('player');
/** A video tile's menu (OK held) */
var tileMenu = new SidePanel(document.body);
/** Confirmation dialog over the app (e.g. Sign out) */
var question = new Question(root);
/** The rail's sections (not Shorts: a player), and those but Settings: the screens the app can start on, and that
 * shortcuts go to */
var SECTION_RAIL = RAIL.filter(function (r) { return !r.opens; });
var SCREENS_RAIL = SECTION_RAIL.filter(function (r) { return !r.bottom; });
/** Sets a shortcut (Settings › Shortcuts, a channel's or a playlist's Shortcut button), made on first use: it gets keys
 * first while shown */
var promptMade: ShortcutPrompt | null = null;
function shortcutPrompt(): ShortcutPrompt {
    return promptMade || (promptMade = new ShortcutPrompt(root, SCREENS_RAIL));
}
/** Video preview in the focused tile */
var preview = new TilePreview(own);

var sections: { [id: string]: Screen } = {};
var current = '';
/** Pages open over the current section, last on top */
var pages: Screen[] = [];
/** Each section's open pages, kept while another section shows */
var pagesOf: { [id: string]: Screen[] } = {};
/** Focus is in the rail (else on the screen) */
var menuFocused = false;
/** Screens standing by (View.standBy: out of sight but kept drawn, back on screen with nothing to draw), the newest
 * last: the section the rail just left and the ones beside its focus, the screen a page opened over. Each holds
 * memory (its layers and decoded pictures) and costs every frame a little, so at most STANDING_MAX, let go STAND_MS
 * after the rail lost the focus (PAGE_STAND_MS after a page opened), and at once under a video. */
var standing: Screen[] = [];
var STANDING_MAX = 2;
var STAND_MS = 4000;
var PAGE_STAND_MS = 20000;
var standTimer = 0;
/** The sections beside the rail's focus are drawn out of sight once it has rested this long (the highlight first);
 * one not built yet is built from its stored rows after BUILD_REST_MS (building one takes the TV ~0.2 s: not between
 * quick steps) */
var NEIGHBOURS_MS = 80;
var BUILD_REST_MS = 300;
/** The rail opening slides the screen over 0.2 s (themes: .by-rail-shade, .by-app--rail): its neighbours' drawing and
 * building wait for the slide's end, else they cut into it (seen on the TV 2026-11-14: the first opening lost ~0.27 s
 * of frames in gaps of 0.05-0.13 s, 0.17-0.64 s after Left; later ones, with the neighbours built, ~0.05 s) */
var RAIL_OPEN_MS = 260;
/** When the rail last opened (its slide's start: an Up or Down soon after it waits for the slide too) */
var railOpenedAt = 0;
var neighboursTimer = 0;
var buildTimer = 0;
var clockTimer = 0;
/** Settings › Screens › Clock's choice the focus is on, shown on the screens' clock (null: none, the one set shows) */
var clockTried: string | null = null;
/** YouTube's TV app starts once the first screen has its pictures and no key was pressed for IDLE_START_MS
 * (START_LATEST_MS at most), or at once when a video is picked: its start blocks this app's thread for seconds,
 * stalling pictures and keys */
var IDLE_START_MS = 2000;
/** YouTube's player script is begun ahead of the first video once the first screen has stood drawn this long with no
 * key (whenScreenRests' sooner): after the start's own work, the fresh rows drawn 1.9-2.2 s after the app's start on
 * the 2017 TV. Not sooner: its 2 s in a worker take the TV from the start. Begun as the first screen stood drawn
 * (1.0 s) or as the app started, the app was first seen at 1.37-1.85 s, against 1.08-1.12 s (2026-12-10, three
 * starts each in turn with the release) */
var SCRIPT_REST_MS = 1200;
var START_LATEST_MS = 15000;
/** A video tile focused this long is preloaded (Settings: Videos start sooner; each costs a request and a parse on
 * this app's thread) */
var PRELOAD_REST_MS = 1500;
var preloadTimer = 0;
var tintTimer = 0;
/** How long focus rests on a tile before the page takes its colour (a look that follows the video): past the rows' .2 s
 * slide. Sooner, the whole screen was drawn anew in the middle of it (measured on the TV, 2026-12-16) */
var TINT_REST_MS = 280;
/** Tries (half a second apart) to find the focused tile's colour when nothing is there yet: a cold start */
var TINT_TRIES = 20;
/** A focused video tile resting this long has its video loaded ahead, paused and hidden (readyFocused) */
var READY_REST_MS = 400;
var readyTimer = 0;
/** The kept pipeline goes after this long without a key (ms): idleSoon */
var IDLE_MS = 10000;
var idleTimer = 0;
/** A page tile's page, the page of a channel's button (Videos, Live, ...) or a tab's tiles (Latest, Popular, Oldest)
 * are asked for ahead (a page also built) once the focus has rested there this long */
var PAGE_REST_MS = 500;
var pageTimer = 0;
/** A press of its own onto a tile (not a held key's repeat nor quick taps: core/keys.ts ownPress) asks for what OK
 * there needs right after the frame that moves the focus (ASK_MS): a page tile's page, a video tile's streams (with
 * Settings › Videos start sooner). Only the asking: building and loading ahead wait for the rests above, so the keys
 * are not slowed */
var askTimer = 0;
/** A channel page's Play mix preview waits out YouTube's own delay (from the focus's rest) */
var headerTimer = 0;
/** With the app's player, YouTube's TV app (kept for films) is released once focus has been off films this long (not
 * while it starts: an aborted start costs the whole page load again) */
var FILMS_LEFT_MS = 30000;
var filmTimer = 0;
/** While a video shows, the app's pictures are released after this, leaving memory to the player */
var RELEASE_MS = 10000;
/** A video's picture moving, the rows under it are renewed after this (ms), its cover gone: the TV's clock moves 0.1-0.4 s
 * before its first frames show, the cover goes 0.5-1 s after it moves, and drawing the rows is a block of 50-100 ms (the
 * 2017 LG, 2026-12-22) */
var ROWS_MS = 1200;
var releaseTimer = 0;
/** Pictures released while a player covers the app (restored when it closes) */
var released: HTMLImageElement[] = [];
/** Subscriptions refresh sooner than other screens (an hour), for new uploads */
var SUBSCRIPTIONS_REFRESH_MS = 20 * 60 * 1000;
/** The account each feed was fetched for (refetched when it changes) */
var feedAccounts: { [id: string]: string } = {};
var NO_ACCOUNT = tr('No one is signed in. Choose who\'s watching, or add an account: the logo\'s Switch account.');
/** The section Search was opened from (Back returns there) */
var beforeSearch = '';

/** Optional screen hooks used here beyond View's. In the background (the visibility handler below) the screen gets
 * putFresh as the app hides and renewInFront (else renewIfOld) as it returns: nothing is asked for while the app is
 * out of sight. A screen with timers of its own (sign-in, the TV code) asks nothing while document.hidden and
 * catches up once back. */
interface Screen extends View {
    show(rest?: boolean): void;
    renewIfOld?: () => void;
    renewInFront?: () => void;
    putFresh?: () => void;
    cover?: (covered: boolean) => void;
    setProgress?: (id: string, progress: number) => void;
    removeVideo?: (id: string) => void;
    reload?: () => void;
    /** Fetched anew from YouTube, its rows shown until then (the Refresh shortcut); false: a fetch is under way */
    refresh?: () => boolean;
    /** Its rows drawn again through the filters (Settings › Filters, the Filters on/off shortcut) */
    refilter?: () => void;
    /** The topic pills beside its search bar drawn again (Edit sidebar's Edit top pills, or a topic moved from the sidebar) */
    repill?: () => void;
    /** The screen whose filters its rows in sight pass ('' none) */
    filteredAs?: () => FilterScreen | '';
    focusedVideo?: () => Video | null;
    /** The focused tile's row in its order (a grid: all its lines), for its menu's Play all from here */
    focusedRow?: () => Video[];
    settled?: boolean;
    retry?(quiet?: boolean): boolean;
    /** The panel or picker open over it (null: none; core/pointer.ts) */
    layer?: () => HTMLElement | null;
    /** It keeps code before any shortcut (Search's keyboard the numbers; what is open over it keeps every key: layer) */
    ownKeys?: (code: number) => boolean;
    /** OK on its page tiles opens something else than the tile's page (no page is built ahead for them) */
    opensOwn?: boolean;
    /** The screen whose tile sizes it takes (Settings › Theme › Tile size: FeedOptions.tiles; none: no such tiles) */
    tileScreen?: TileScreen;
    /** Its layout as it was made or spaced anew (layoutOf: a section or a page made for another is made anew or goes:
     * laidOtherwise) */
    laid?: string;
    /** A section beside the rail (not Search or Settings): laid out for Settings › Screens › Auto-hide too (layoutOf) */
    besideRail?: boolean;
    /** A section with the search bar (Home, the topic screens: onSearch), its rows laid out for the bar hidden too */
    hasBar?: boolean;
    /** Made for a preview behind Settings: from the rows it holds, nothing asked of YouTube (on), or no longer
     * (views/videos.ts) */
    holdAsk?: (on: boolean) => void;
    /** Made anew from its stored rows as the layout changed: its fresh rows in their place at once (views/videos.ts) */
    freshAtOnce?: () => void;
    /** Held behind Settings with no stored rows: its rows asked for once (views/videos.ts) */
    askOnce?: () => void;
    /** Spaced anew in place for the room the text by tiles takes now; false: it is to be made anew (views/videos.ts) */
    respace?: () => boolean;
    /** The rows it draws, with their tokens, and those it takes from the one it is made anew in place of (views/videos.ts:
     * fitBehind) */
    heldRows?: () => Rows | null;
    takeRows?: (rows: Rows) => void;
    /** Shown at its rows, its header slid away (a channel page made for the preview behind Settings: pageBehind) */
    inRows?: () => void;
}

/** A screen of the account's rows (load), stored across starts; name: used in the load-failure message */
function feedSection(id: string, load: () => Promise<Rows>, name: string, empty: string, opts?: FeedOptions): FeedView {
    return new FeedView(yourFeed(id, load, true), feedTexts(name, empty), openTile, feedOptions(id, opts));
}

function feedTexts(name: string, empty: string): FeedTexts {
    return { empty: empty, noAccount: NO_ACCOUNT, failed: tr('Could not load {1}. Press OK to try again.', name), name: name };
}

/** Page options: full screen with a back arrow when the theme wants it, page buttons, fade-in as rows arrive. A page
 * kept longer than OLD_MS (api/feed.ts keeps them an hour) is shown at once and refreshed behind, the fresh rows
 * swapped in once out of view (as a channel's list in Subscriptions) */
function pageOptions(filter?: FilterScreen): FeedOptions {
    return { page: metrics().ways.pagesOverAll ? { back: closePage } : undefined, onButton: pressPageButton, fade: true, onList: preloadFocused,
        onDrawn: followSoon, refreshMs: OLD_MS, filter: filter };
}

/** The screen the app starts on (Settings › Screens › Start page, read at each use: it may change meanwhile; one
 * hidden from the sidebar: its first entry); Back in the rail goes here, then exits */
function startPage(): string {
    var page = prefs().startPage;
    return menu.shows(page) ? page : menu.firstShown;
}

/** Section options: rows stored across starts, logo on the start page only; beside the rail as Settings › Screens ›
 * Auto-hide has it (read as the section is made: it is made anew as that changes, autoHide) */
function feedOptions(id: string, opts?: FeedOptions): FeedOptions {
    var o: FeedOptions = opts || {};
    o.kept = keptFeed(id);
    // (a key came before the fresh rows did: in their place as the focus goes to the sidebar, not only once out of view)
    o.freshUnfocused = true;
    // (the rows came: the page takes the focused tile's colour, also with no key pressed yet: followSoon)
    o.onDrawn = followSoon;
    o.logo = id === startPage();
    // (the rows from the screen's edge with the sidebar hidden: as ever, the rail's width, where it is not)
    if (sideHidden()) {
        o.pad = sidePad();
        o.sideHidden = true;
    }
    // (Home's and the topic screens' search bar up out of sight but with the focus on it, the clock shown with it;
    // Auto-hide's Search bar and clock not chosen: down on the first row too, up with the clock as the rows scroll on)
    if (o.onSearch) {
        o.barHides = true;
        if (topHidden()) {
            o.onBar = clockWith;
        } else {
            o.barScrolls = true;
            o.onScrolled = scrolled;
        }
    }
    return o;
}

/** The rows of the screen in view scrolled past their first, its search bar up (FeedOptions.onScrolled): the clock goes
 * up with it (themes/youtube.css by-app--scrolled) */
function scrolled(up: boolean): void {
    toggleClass(root, 'by-app--scrolled', up);
}

/** The search bar has the focus or not (FeedOptions.onBar): the clock shows with it (views/rail.ts clockWith) */
function clockWith(on: boolean): void {
    menu.clockWith(on);
}

/** Settings › Screens › Auto-hide taken as the app's (at the start, as a choice is made, as an account's settings are
 * taken: ui/theme.ts setAutoHide). Where it changed what shows: one class on the app each for the sidebar and the
 * top (themes/youtube.css slides them and moves what follows the rows' margin), and the screens beside the rail laid
 * out anew for their margin and top, once, as Tile size does (layOutAnew: the one in view at once, the others as they
 * show next; Settings, in view as it is chosen, is the stylesheet's alone) */
function autoHide(): void {
    if (!setAutoHide(prefs().autoHide, prefs().autoHideLeft, prefs().autoHideTop)) {
        return;
    }
    hidesTaken();
    fitBehind();
    layOutAnew();
}

/** Settings › Screens › Auto-hide › Left margin or Top margin (side 'left' or 'top'): the margin the focus is on (px) shown on the
 * app, nothing stored, its part hidden where Auto-hide does not hide it; null: the one set again (the focus left the
 * choices, or Settings went). Taken after the key's own frame, once for the keys before it (showMargins); but as
 * Settings itself goes from the choices (gone), at once: the screen coming in its place is then shown laid out as set,
 * not for one frame as tried and then made (and its rows asked) a second time */
function tryMargins(side: string, px: number | null, gone?: boolean): void {
    tryMargin(side, px);
    if (gone) {
        showMargins();
    } else if (!marginFrame) {
        marginFrame = true;
        afterFrame(marginDue);
    }
}
var marginFrame = false;

/** The frame tryMargins waited for: the margins taken, unless they were already (Settings went: showMargins at once) */
function marginDue(): void {
    if (marginFrame) {
        showMargins();
    }
}

/** The margins as tried (tryMargins) taken where that changed what shows: the app's classes, the rules written from the
 * margin (ui/theme.ts bareRules) and the screen behind Settings laid out anew for them (fitBehind), as a Tile size tried;
 * the other screens stay laid out as set. The try over: the screens laid out otherwise than as set (an OK while
 * trying set another margin) laid out anew, once (layOutAnew) */
function showMargins(): void {
    marginFrame = false;
    if (showHides()) {
        hidesTaken();
        fitBehind();
    }
    if (!marginTried()) {
        layOutAnew();
    }
}

/** The app's classes for Settings › Screens › Auto-hide as taken (ui/theme.ts setAutoHide) */
function hideClasses(): void {
    toggleClass(root, 'by-app--hide-side', sideHidden());
    toggleClass(root, 'by-app--hide-top', topHidden());
    toggleClass(root, 'by-app--scroll-top', !topHidden());
    if (topHidden()) {
        toggleClass(root, 'by-app--scrolled', false);
    }
}

/** Auto-hide changed (setAutoHide true): the app's classes, and the clock with the menus alone (the bar that had the
 * focus goes with the screen it was on, until another takes it) */
function hidesTaken(): void {
    hideClasses();
    drawBare();
    menu.clockWith(false);
}

/** The screen shown starts at the hidden sidebar's pad (a section beside the rail, or Settings; not Search or a page
 * over a section, which keep their own margins): the open rail pushes it further (by-app--bare, ui/theme.ts
 * setRailWidth). Written only where that changed (after every key: no string made at one otherwise) */
function drawBare(): void {
    drawRootClass('by-app--bare', sideHidden() && current !== 'search' && !pages.length);
}

/** OK on a channel in Subscriptions opens its channel page; without one, its latest videos as a grid */
function openSubChannel(c: SubChannel): void {
    if (c.channel) {
        openPage(c.channel, { title: c.title, picture: c.picture, fresh: c.fresh });
        return;
    }
    // (its list in Subscriptions is the page opened: asking for it tells YouTube)
    lookedAt(c.page, true);
    openVideos(c.title, c.page);
}

/** A channel was looked at (its page p opened; told: the page is its list in Subscriptions, which tells YouTube by
 * itself): Subscriptions' dot for it goes (api/looked.ts), in the list that screen holds now and in the next ones */
function lookedAt(p: Page, told?: boolean): void {
    visited(p, told);
    var subs = sections.subscriptions as SubscriptionsView | undefined;
    if (subs) {
        subs.looks();
    }
}

/** A channel's latest videos (its page in Subscriptions, or its Videos page) as a grid */
function openVideos(title: string, p: Page): void {
    pushPage(new FeedView(function (renew) {
        return keptPage(p, renew).then(function (rows) {
            return { title: title, next: '', shelves: [{ title: '', videos: allVideos(rows.shelves), grid: true, next: listNext(rows) }] };
        });
    }, feedTexts(title, tr('No videos from {1} yet.', title)), openTile, channelGrid(pageOptions('channel'))));
}

/** A channel's grid of videos (its Videos page, its sub pages) in the tiles Settings › Theme › Tile size gives channel
 * pages */
function channelGrid(o: FeedOptions): FeedOptions {
    o.tiles = 'channel';
    return o;
}

/** Subscriptions' grid of all its channels in Subscriptions' tile sizes (round channels in the 16:9 tiles' places, as
 * many to a line as fit) */
function subsGrid(o: FeedOptions): FeedOptions {
    o.tiles = 'subs';
    return o;
}

/** Your subscriptions, A-Z (Settings › Shortcuts' "A channel…") */
function subscribedChannels(): Promise<SubChannel[]> {
    return subscriptions().then(function (rows) {
        return (rows.channels || []).filter(function (c) { return !c.recent; });
    });
}

/** Your Library's playlists, Watch later and Liked videos among them (Settings › Shortcuts' "A playlist…") */
function libraryPlaylists(): Promise<Video[]> {
    return keptPage({ browseId: BROWSE.library.browseId }).then(function (rows) {
        var seen: { [id: string]: boolean } = {};
        return allVideos(rows.shelves).filter(function (v) {
            var id = v.page && /^VL/.test(v.page.browseId) ? v.page.browseId : '';
            var first = !!id && !seen[id];
            seen[id] = true;
            return first;
        });
    });
}

/** All subscribed channels, A-Z, as round tiles (Subscriptions' All); OK opens one */
function openChannels(list: SubChannel[], title?: string): void {
    var byId: { [id: string]: SubChannel } = {};
    var videos: Video[] = list.filter(function (c) { return !c.recent; }).map(function (c) {
        var id = c.page.browseId + (c.page.params || '');
        byId[id] = c;
        return { id: id, title: c.title, channel: '', length: '', info: '', page: c.page, image: c.picture, round: true };
    });
    var rows: Rows = { title: title || tr('All subscriptions'), next: '', shelves: [{ title: '', videos: videos, grid: true }] };
    var grid: Screen = new FeedView(function () { return Promise.resolve(rows); }, feedTexts(tr('your subscriptions'),
        title ? tr('No channel of your subscriptions has that name.') : tr('No subscriptions yet.')),
        function (v) { openSubChannel(byId[v.id]); }, subsGrid(pageOptions()));
    // (OK on a tile here opens the channel's page, not the tile's own: none is built ahead for it)
    grid.opensOwn = true;
    pushPage(grid);
}

/** The name typed last in Search channels (offered again the next time) */
var channelsTyped = '';

/** Subscriptions' Search channels (as 1.x's Filter channels): a name typed on a page over the screen, then the channels
 * of list whose name has it (any case, accents left out) as All subscriptions' grid. Back on the keyboard closes it */
function searchChannels(list: SubChannel[]): void {
    var el = h('div', 'by-subs-search');
    var typing = new TextPage(el);
    var done = false;
    var page: Screen = {
        el: el,
        show: function () {
            el.style.display = '';
            if (!typing.shown && !done) {
                typing.open(tr('Search channels'), channelsTyped, true, function (text) {
                    done = true;
                    channelsTyped = text;
                    closePage();
                    if (text) {
                        var name = folded(text);
                        openChannels(list.filter(function (c) { return folded(c.title).indexOf(name) >= 0; }), '"' + text + '"');
                    }
                });
            }
        },
        hide: function () {
            el.style.display = 'none';
        },
        onKey: function (code) {
            typing.onKey(code);
            // (Back closed the keyboard: the page goes with it)
            if (!typing.shown && !done) {
                done = true;
                closePage();
            }
            return true;
        },
        layer: function () { return typing.layer(); },
        ownKeys: function () { return true; }
    };
    pushPage(page);
}

/** text to look a name up by: lower case, its accents left out where the browser can (webOS 1-2's cannot) */
function folded(text: string): string {
    var t = text as string & { normalize?: (form: string) => string };
    return (t.normalize ? t.normalize('NFD').replace(/[\u0300-\u036f]/g, '') : text).toLowerCase();
}

/** The topic pills the app offers in its order, and the topics among them that the sidebar can show instead */
function pillChoices(): PillItem[] {
    // (Home's own pill reads All, as YouTube's: the feed of everything)
    return [{ id: 'home', label: tr('All'), icon: 'home' }, { id: 'music', label: BROWSE.music.label, icon: 'music' },
        { id: 'gaming', label: BROWSE.gaming.label, icon: 'gaming' }, { id: 'sports', label: BROWSE.sports.label, icon: 'sports' },
        { id: 'news', label: tr('News'), icon: 'list' }, { id: 'live', label: tr('Live'), icon: 'playcircle' },
        { id: 'podcasts', label: BROWSE.podcasts.label, icon: 'podcasts' }, { id: 'movies', label: BROWSE.movies.label, icon: 'movies' }];
}
var SIDEBAR_TOPICS = ['music', 'gaming', 'sports', 'podcasts', 'movies'];

/** A pill that may show: a topic the sidebar shows is there, not among the pills (never the same one twice) */
function pillFree(pill: { id: string }): boolean {
    return SIDEBAR_TOPICS.indexOf(pill.id) < 0 || !menu.shows(pill.id);
}

/** The pills now: the viewer's order, those hidden and those the sidebar shows left out */
function pillList(): PillItem[] {
    var hidden = prefs().pillHidden;
    return arranged(pillChoices(), prefs().pillOrder).filter(function (p) { return hidden.indexOf(p.id) < 0 && pillFree(p); });
}

/** The topic pills beside Home's and the topic screens' search bar, current's lit: a pill opens its section, News and Live
 * their topic page over the screen (items: as arranged at each look, pillList) */
function topPills(current: string): BarPills {
    var topics: { [id: string]: string } = { news: 'FEtopics_news', live: 'FEtopics_live' };
    return {
        get items() { return pillList(); },
        current: current,
        go: function (id) {
            if (topics[id]) {
                openPage({ browseId: topics[id] });
            } else {
                switchSection(id);
            }
        }
    };
}

/** Every screen's pills drawn again (the sidebar or the pills were arranged) */
function repill(): void {
    for (var id in sections) {
        if (sections[id].repill) {
            sections[id].repill!();
        }
    }
}

/** Edit top pills' rows (the sidebar's edit mode opens them): the pills the sidebar does not show; saved, the slots of
 * those it shows keep their place in the order */
function editPills(parent: HTMLElement, back: () => void): PillsEdit {
    var items = pillChoices().filter(pillFree);
    return new PillsEdit(parent, items, prefs().pillOrder, prefs().pillHidden, function (order, hidden) {
        var k = 0;
        var kept = prefs().pillHidden.filter(function (id) { return !items.some(function (p) { return p.id === id; }); });
        setPref('pillOrder', arranged(pillChoices(), prefs().pillOrder).map(function (p) { return pillFree(p) ? order[k++] : p.id; }));
        setPref('pillHidden', kept.concat(hidden));
    }, back);
}

/** Section id, built on first use */
function section(id: string): Screen {
    if (!sections[id]) {
        var browse = BROWSE[id];
        sections[id] = id === 'search' ? new SearchView(openTile, leaveSearch, searchAhead) :
            id === 'settings' ? new SettingsView(function () { return cast.linkCode(); }, SCREENS_RAIL, question, restartApp,
                { prompt: shortcutPrompt, panel: tileMenu, channels: subscribedChannels, playlists: libraryPlaylists }, function () { editSidebar(true); }, tryClock) :
            id === 'home' ? feedSection(id, home, tr('Home'), tr('Nothing on Home yet.'), {
                // As YouTube: a search bar (OK goes to Search), and its tiles as Settings › Theme › Tile size gives Home
                onSearch: openSearch,
                pills: topPills(id),
                onNudge: pressNudge,
                tiles: 'home',
                filter: 'home'
            }) :
            id === 'subscriptions' ? new SubscriptionsView(yourFeed(id, subscriptions, false, guestSubscriptions),
                feedTexts(tr('your subscriptions'), tr('No videos from your subscriptions.')), openTile,
                feedOptions(id, { refreshMs: SUBSCRIPTIONS_REFRESH_MS, filter: 'subs', tiles: 'subs' }), openSubChannel, openChannels, function (c) {
                    // Focus rested on a channel: its page fetched ahead, and built once it has rested a little longer
                    // (building one holds the keys ~0.1 s: not while moving along the channels), so OK shows it at once
                    if (c.channel && prefs().preload) {
                        var page = c.channel;
                        channelAhead(page, c.fresh);
                        clearTimeout(builtTimer);
                        builtTimer = setTimeout(function () {
                            buildAhead(page, { title: c.title, picture: c.picture, fresh: c.fresh });
                        }, BUILD_AHEAD_MS) as unknown as number;
                    }
                }, function (c) {
                    // A channel's list in Subscriptions was asked of YouTube for the column: that is what takes
                    // YouTube's mark of new videos from the channel (as in its own app), so the channel counts as
                    // looked at and its dot goes, with no request of the dot's own (api/looked.ts)
                    lookedAt(c.page, true);
                }) :
            id === 'library' ? new LibraryView(yourFeed(id, function () { return page({ browseId: browse.browseId }); }, false, function () { return Promise.resolve(shelved(localLibrary())); }),
                feedTexts(tr('your library'), tr('Nothing in your library yet.')), openTile, feedOptions(id, { tiles: 'other' })) :
            // YouTube's charts, as Trending is no more (api/charts.ts)
            id === 'trending' ? feedSection(id, trending, tr('Trending'), tr('Nothing in {1} yet.', tr('Trending')), { tiles: 'topics' }) :
            // (what the TV itself holds: no account and no line needed)
            id === 'downloads' ? new FeedView(function () { return Promise.resolve(downloadRows()); },
                feedTexts(tr('Downloads'), tr('Nothing downloaded yet. Hold OK on a video and choose Download.')), openTile,
                { tiles: 'other', anew: true, onDrawn: followSoon, logo: id === startPage(), pad: sideHidden() ? sidePad() : undefined, sideHidden: sideHidden() }) :
            YOURS[id] ? new FeedView(yourFeed(id, function () { return page({ browseId: YOURS[id].browseId }); }, false,
                id === 'later' ? function () { return Promise.resolve(shelved(localLater())); } :
                    id === 'playlists' ? function () { return Promise.resolve(shelved(localLibrary())); } : undefined),
                feedTexts(YOURS[id].label, tr('Nothing in {1} yet.', YOURS[id].label)), openTile,
                feedOptions(id, { tiles: 'other', filter: id === 'later' ? 'later' : undefined, anew: id === 'history' || id === 'later' })) :
            feedSection(id, function () { return page({ browseId: browse.browseId }); }, browse.label,
                tr('Nothing in {1} yet.', browse.label), {
                    // Topic pages have Home's search bar, as in YouTube (Library has none), and the topic screens' tiles
                    onSearch: openSearch,
                    pills: topPills(id),
                    tiles: 'topics'
                });
        if (id === 'subscriptions') {
            (sections[id] as SubscriptionsView).onSearch = searchChannels;
        }
        // (its rows are cut off at the rail's edge: themes/youtube.css)
        if (id !== 'search') {
            toggleClass(sections[id].el, 'by-section', true);
            // (Settings lays out no tiles: never laid otherwise)
            sections[id].besideRail = id !== 'settings';
            sections[id].hasBar = id === 'home' || !!browse && id !== 'library';
        }
        stage.appendChild(sections[id].el);
        // (the layout it is made for; Settings lays out no tiles: none, never laid otherwise)
        if (id !== 'settings') {
            sections[id].laid = layoutOf(sections[id]);
        }
        // (made anew for another layout: its fresh rows at once, as at the start: dropAnew)
        if (anew[id]) {
            delete anew[id];
            if (sections[id].freshAtOnce) {
                sections[id].freshAtOnce!();
            }
        }
        if (id === 'settings') {
            (sections[id] as SettingsView).onPreview = previewBehind;
            (sections[id] as SettingsView).onRailOpen = function (on) {
                menu.showOpen(on);
                drawRootClass('by-app--rail', on || menuFocused);
            };
            (sections[id] as SettingsView).onCover = function (on) { menu.cover(on); };
            // (after the key's own frame, as the clock's style: the choice ticked first, the screens moved after)
            (sections[id] as SettingsView).onAutoHide = function () { afterFrame(autoHide); };
            (sections[id] as SettingsView).onMargin = tryMargins;
            (sections[id] as SettingsView).onBehind = tilesBehind;
        }
    }
    return sections[id];
}

/** el fades in (themes/youtube.css by-fade-in-now, PREVIEW_FADE_MS) */
function fadeIn(el: HTMLElement): void {
    clearTimeout(fadeTimer);
    // (no layout read to run it anew: on again within its time, it simply runs on)
    toggleClass(el, 'by-fade-in-now', true);
    fadeTimer = setTimeout(function () { toggleClass(el, 'by-fade-in-now', false); }, PREVIEW_FADE_MS) as unknown as number;
}

var fadeTimer = 0;
var PREVIEW_FADE_MS = 300;

/** The screen shown behind Settings while it shows a choice on the app (its Theme settings), its section's id, and
 * whether it stood by (else it was hidden), or null */
var behind: { view: Screen; id: string; stood: boolean; page?: Page } | null = null;

/** Settings shows a choice on the app (on), or no longer: Home (id: another section) comes into view under Settings'
 * narrowed choices (standing by: drawn already; else shown in passing, as the rail does), and goes back to how it was
 * after. still: in the place of one there just now (made anew for text or tile sizes), not faded in */
function previewBehind(on: boolean, still?: boolean, id?: string): void {
    if (on) {
        // (the look's other stylesheet made ready now: ui/theme.ts prepareSheets)
        prepareSheets();
        var at = id || 'home';
        // (one made for the preview, from its stored rows: its fresh rows at once once it shows for itself: dropAnew)
        if (!sections[at]) {
            anew[at] = true;
        }
        var home = section(at);
        // (from the rows it holds, nothing asked of YouTube while it stands behind: made for the preview or not, asked
        // before or not; as itself again once the preview is over)
        if (home.holdAsk) {
            home.holdAsk(true);
        }
        if (home !== screen()) {
            var stood = isStandingBy(home.el);
            behind = { view: home, id: at, stood: stood };
            // (in view while looks are tried: the other screens are out of the display then, app.css by-app--trying)
            toggleClass(home.el, 'by-section--behind', true);
            if (stood) {
                standsBy(home.el, false);
            } else {
                home.show(true);
            }
            // (its focus drawn, so a highlight shows on it)
            if (home.showFocus) {
                home.showFocus(true);
            }
            // Fading in, so the change of view reads as one (it is so fast that people may not see what
            // happened); an opacity animation, on its own layer
            if (!still) {
                fadeIn(home.el);
            }
        }
    } else if (behind && behind.page) {
        // (a page made for the preview alone: gone, and the rail with it)
        discard(behind.view);
        behind = null;
        drawPageClass();
    } else if (behind) {
        toggleClass(behind.view.el, 'by-section--behind', false);
        if (behind.view.holdAsk) {
            behind.view.holdAsk(false);
        }
        // (Search: its results in the sizes set again)
        if (behind.id === 'search') {
            (behind.view as SearchView).previewIn(null);
        }
        if (behind.view.showFocus) {
            behind.view.showFocus(false);
        }
        if (behind.stood) {
            standsBy(behind.view.el, true);
        } else {
            behind.view.hide();
        }
        behind = null;
    }
}

/** Settings › Theme › Tile size's page shows the screen of its line (screen: one of ui/tile-sizes.ts TILE_SCREENS,
 * 'all', or '' its presets) behind it, once the keys rest (never within a key: views/tile-size-page.ts later):
 * - Home for All, the presets and Home;
 * - Subscriptions where it is made already;
 * - the topic screens: the first in the sidebar's order, made from its stored rows where it is not made (one with none
 *   asked for once: askOnce);
 * - Search results: Search with its results (or YouTube's recommended searches) where it has some, drawn in the sizes
 *   tried (fitBehind: SearchView.previewIn), never a search of the app's own;
 * - channel pages: the last channel page opened in this run, else (signed in) the first of one's subscriptions (their
 *   stored list), a page made for the preview alone (pageBehind: from its stored reply, else asked for once), shown at
 *   its rows with no rail, as it shows open;
 * - other pages: Watch later, so (signed in);
 * - else (the player, or none of those at hand) Home in that screen's sizes.
 * Each held (nothing asked of YouTube but that once), laid out once in the sizes tried (layBehindSoon). The screen Home
 * stands for, in whose sizes it is shown meanwhile ('' its own, or the screen itself behind; ui/theme.ts tryTileSizes) */
function tilesBehind(screen: TileScreen | 'all' | ''): TileScreen | 'all' | '' {
    var id = 'home';
    var p: Page | null = null;
    if (screen === 'subs' && sections.subscriptions) {
        id = 'subscriptions';
    } else if (screen === 'topics') {
        id = menu.firstOf(TOPICS) || 'home';
    } else if (screen === 'search' && sections.search && (sections.search as SearchView).previewable) {
        id = 'search';
    } else if (screen === 'channel') {
        // (a guest has no subscriptions, nor a Watch later: Home stands in)
        p = lastChannel || (me ? firstSubscribed() : null);
    } else if (screen === 'other' && me) {
        p = { browseId: 'VLWL' };
    }
    var key = p ? 'page:' + builtKey(p) : id;
    if (behind && behind.id !== key) {
        previewBehind(false);
        if (p) {
            pageBehind(p);
        } else {
            previewBehind(true, false, id);
            var view = sections[id];
            if (view.askOnce) {
                view.askOnce();
            }
        }
        // (laid out in the sizes tried, with the screen Home stands for that the page tries next: once, in the frame that
        // lays out what is tried, ui/theme.ts layBehindSoon)
        layBehindSoon();
    }
    return key !== 'home' || screen === 'home' ? '' : screen;
}

/** A page shown behind Settings for its tab (tilesBehind), made for that alone: drawn from its stored reply where there
 * is one, else asked for once (View.drawAhead), held (no renewing); let go as the tab or the page goes (previewBehind) */
function pageBehind(p: Page, still?: boolean): void {
    var view = pageView(p);
    view.laid = layoutOf(view);
    if (view.holdAsk) {
        view.holdAsk(true);
    }
    stage.appendChild(view.el);
    // (its tiles in view: a channel page's cover filled the screen above them)
    if (view.inRows) {
        view.inRows();
    }
    if (view.drawAhead) {
        view.drawAhead();
    }
    standsBy(view.el, false);
    if (view.showFocus) {
        view.showFocus(true);
    }
    behind = { view: view, id: 'page:' + builtKey(p), stood: false, page: p };
    // (as it shows when open: no rail over it)
    drawPageClass();
    if (!still) {
        fadeIn(view.el);
    }
}

/** The channel page opened last in this run (Settings › Theme › Tile size's Channel pages tab: tilesBehind) */
var lastChannel: Page | null = null;

/** The first channel of one's subscriptions, as their stored list has it (null: none stored) */
function firstSubscribed(): Page | null {
    var kept = keptRows('subscriptions');
    var channels = kept && kept.rows.channels || [];
    for (var i = 0; i < channels.length; i++) {
        if (!channels[i].recent && channels[i].channel) {
            return channels[i].channel;
        }
    }
    return null;
}

/** Section id was made for another layout than the one now (the room for the text by tiles, its tiles' sizes:
 * laidOtherwise): it goes, to be made anew from its stored rows (beside the rail's focus: buildNeighbour, as the rail
 * rests; else when it is shown) */
function sectionFresh(id: string): void {
    var made = sections[id];
    if (made && laidOtherwise(made)) {
        dropAnew(id);
    }
}

/** view, a section or a page, was laid out for another layout than the one now (Screen.laid: as it was made or spaced
 * anew) */
function laidOtherwise(view: Screen): boolean {
    return view.laid !== undefined && view.laid !== layoutOf(view);
}

/** The layout view is for now, as a key (ui/theme.ts spaceKey): the room for the text by tiles at the text sizes shown
 * and the sizes its tiles take (Settings › Theme › Tile size; none for a screen of no such tiles, or Search, which takes
 * them with its next results) */
function layoutOf(view: Screen): string {
    // (and what of Settings › Screens › Auto-hide a section beside the rail is laid out for, after a '|': nothing more
    // with it off, so the key is as it ever was)
    var hides = view.besideRail ? hideKey(!!view.hasBar, view === sections.subscriptions) : '';
    return spaceKey(view.tileScreen) + (hides ? '|' + hides : '');
}

/** What of Auto-hide layout (layoutOf) was made for ('' none) */
function hidesOf(layout: string): string {
    var bar = layout.indexOf('|');
    return bar < 0 ? '' : layout.slice(bar + 1);
}

/** Section id goes for another layout (dropSection): made anew from its stored rows, it takes its fresh rows at once
 * (FeedView.freshAtOnce), not only once out of view: those stored may not fill rows of small tiles, and their tokens
 * are old */
function dropAnew(id: string): void {
    dropSection(id);
    anew[id] = true;
}

/** The sections dropped for another layout, made anew as they show next (dropAnew) */
var anew: { [id: string]: boolean } = {};

/** Section id goes with its place among those built ahead, to be made anew from its stored rows as it shows (its pages
 * stay) */
function dropSection(id: string): void {
    discard(sections[id]);
    delete sections[id];
    delete prepared[id];
}

/** Settings › Theme › Text size changed the room the text by tiles takes (ui/theme.ts showTextSize; a change of any
 * other text's size is the stylesheet's alone), or Tile size the tiles' sizes, or an account came with sizes of its own.
 * The screen behind Settings (Home, or the one Tile size shows: tilesBehind), in view or not, is spaced anew in place
 * where only the room changed (views/videos.ts respace: no rows made anew, ~300 ms of the TV's thread a Home made anew),
 * else made anew in its place, as each size is tried (behindOnly) and as they are set. Set: the other screens laid out
 * for another layout go, sections and pages, with the one built ahead, to be made anew from their stored rows as they
 * show (sectionFresh); the current section is made again at once, under its pages that stay (layOutAnew) */
onTextSize(function (behindOnly) {
    fitBehind();
    // (sizes set: the page built ahead goes; a try over: a screen laid out for the sizes tried, Home behind among them,
    // goes as for sizes set (a page built ahead for them is not taken: builtAs))
    if (!behindOnly) {
        dropBuilt();
    }
    if (!behindOnly || !sizesTrying() && !tilesTrying()) {
        layOutAnew();
    }
});

/** The screen behind Settings (else Home) laid out as now: spaced anew in place (refit), else, behind Settings, made
 * anew in its place from the rows it holds (previewBehind: nothing asked of YouTube) */
function fitBehind(): void {
    // (Search: its results drawn anew in the sizes now; a page made for the preview: made anew)
    if (behind && behind.id === 'search') {
        (behind.view as SearchView).previewIn(screenTiles('search'));
        return;
    }
    if (behind && behind.page) {
        if (laidOtherwise(behind.view)) {
            var p = behind.page;
            previewBehind(false);
            pageBehind(p, true);
        }
        return;
    }
    var id = behind ? behind.id : 'home';
    if (!refit(id) && behind) {
        // (the rows it held go to the one made in its place, drawn where none are stored: a guest's never are, and the
        // one made held would show none, nothing asked)
        var rows = behind.view.heldRows ? behind.view.heldRows() : null;
        previewBehind(false);
        dropAnew(id);
        var made = section(id);
        if (rows && made.takeRows) {
            made.takeRows(rows);
        }
        previewBehind(true, true, id);
    }
}

/** Section id's pages from the first laid out for another layout than now (layoutOf) on go, those under it stay
 * (shown: the screen in view, hidden as it goes) */
function dropLaidOtherwise(id: string, shown: Screen | null): void {
    var list = pagesOf[id] || [];
    for (var i = 0; i < list.length; i++) {
        if (laidOtherwise(list[i])) {
            // (emptied in place: the current section's list is `pages`)
            list.splice(i).forEach(function (page) {
                if (page === shown) {
                    page.hide();
                }
                discard(page);
            });
            return;
        }
    }
}

/** Section id spaced anew in place where its layout changed (FeedView.respace: the room for the text alone); whether it
 * is laid out as now (false: it is to be made anew) */
function refit(id: string): boolean {
    var view = sections[id];
    if (!view || !laidOtherwise(view)) {
        return true;
    }
    // (another margin or top for the rows, Settings › Screens › Auto-hide: their tiles placed anew, not only spaced)
    if (view.respace && hidesOf(view.laid as string) === hidesOf(layoutOf(view)) && view.respace()) {
        view.laid = layoutOf(view);
        return true;
    }
    return false;
}

/** The layout set changed (ui/theme.ts showTextSize): every page laid out otherwise goes with those over it, every
 * section laid out otherwise with its place built ahead; the current section is made again at once, under its pages
 * that stay (Back to it, closePage, finds it there), and the screen in view shown anew where it went; the screen behind
 * Settings is shown behind it again */
function layOutAnew(): void {
    var back = behind ? behind.id : '';
    var was = screen();
    Object.keys(sections).forEach(function (id) {
        if (id === 'settings') {
            return;
        }
        dropLaidOtherwise(id, was);
        if (laidOtherwise(sections[id])) {
            if (behind && behind.view === sections[id]) {
                previewBehind(false);
            }
            if (sections[id] === was) {
                was.hide();
            }
            dropAnew(id);
            if (id === current) {
                section(id);
            }
        }
    });
    if (current !== 'settings' && screen() !== was) {
        bring(screen());
    }
    if (back && !behind) {
        previewBehind(true, true, back);
    }
}

/** The visible screen: the top page, else the section */
function screen(): Screen {
    return pages.length ? pages[pages.length - 1] : sections[current];
}

/** While looks are tried (Settings' Colours and Icons pages; its Theme, Font and Text size choices), the sections out of
 * view (Home behind them is in view: previewBehind) and the player with no video in it are out of the display: each
 * try restyles only what is shown. Taken out at the first try, not at Settings' opening (back in costs layout, paid
 * only after tries that saved more); back in as the section changes or the player shows */
var trialsOut = false;
onTrying(function () {
    if (trialsOut || own.shown) {
        return;
    }
    trialsOut = true;
    toggleClass(root, 'by-app--trying', true);
    toggleClass(root, 'by-app--trying-player', !own.loaded);
});
function trialsBack(): void {
    if (trialsOut) {
        trialsOut = false;
        toggleClass(root, 'by-app--trying', false);
        toggleClass(root, 'by-app--trying-player', false);
    }
}

/** Shows section id with its open pages; selecting the current section again (Back in the rail) closes its pages;
 * rest: shown in passing while the rail moves through it */
function switchSection(id: string, rest?: boolean, quiet?: boolean): void {
    trialsBack();
    // Leaving these pages: Back no longer returns to the video they came from; stop the tile preview
    fromPlayer = null;
    preview.stop();
    if (id === current) {
        if (pages.length) {
            screen().hide();
            dropPages(id);
            bring(screen());
            updateMenu();
        }
        return;
    }
    if (current) {
        // (the rail moving on: the section left stands by, to be back at once if the focus returns; the one coming
        // is taken off the list first, so making room for the one left cannot hide it)
        var coming = screenOf(id);
        if (coming) {
            unstand(coming);
        }
        if (menuFocused) {
            setBy(screen());
        } else {
            screen().hide();
        }
    }
    if (id === 'search') {
        beforeSearch = current;
        if (prefs().searchGlow) {
            glow();
        }
    }
    current = id;
    pages = pagesOf[id] = pagesOf[id] || [];
    menu.select(id);
    sectionFresh(id);
    section(id);
    // Entering Search focuses its keyboard, as YouTube (not when a page over it closes); the TV's own keyboard where that
    // is set, but where the viewer did not go to Search to type (quiet: the app's start, a profile's start page, voice)
    // nor to a page over it (Back from that page comes to Search's keyboard as it was)
    if (id === 'search') {
        (sections[id] as SearchView).enter(!quiet && !pages.length);
    }
    bring(screen(), rest);
    // Its focus as the rail's: none while the rail has it (a section shown by resting on its entry)
    updateMenu();
    // (Settings › Add-ons › AiSList: a newer list looked for once the hour has passed, half a minute from here)
    aiDue();
}

/** Opens Search from a search bar; voice: from its microphone, listening at once */
function openSearch(voice: boolean): void {
    if (voice) {
        voiceSearch();
    } else {
        switchSection('search');
    }
}

/** Opens Search and listens (Android's speech recognition over the app); what is said is searched */
function voiceSearch(): void {
    switchSection('search', false, true);
    leaveMenu();
    if (!(sections.search as SearchView).voice()) {
        toast(tr('Voice search does not work on this device.'), undefined, PROBLEM);
    }
}

/** Back from Search returns to the section it was opened from */
function leaveSearch(): void {
    var to = beforeSearch && beforeSearch !== 'search' ? beforeSearch : startPage();
    // If Search is the start page, go to the rail as from other screens
    if (to === 'search') {
        menuFocused = true;
        return;
    }
    switchSection(to);
}

/** Drops section id's pages (emptied in place: the current section's list is `pages`) */
function dropPages(id: string): void {
    var list = pagesOf[id] || [];
    list.forEach(discard);
    list.length = 0;
}

/** Section id shown itself, not a page left open over it (switchSection drops the current section's only) */
function sectionItself(id: string): void {
    if (id !== current) {
        dropPages(id);
    }
    switchSection(id);
}

/** The screen section id shows: its top page, else the section itself (undefined: not built yet) */
function screenOf(id: string): Screen | undefined {
    var list = pagesOf[id];
    return list && list.length ? list[list.length - 1] : sections[id];
}

/** Section id stands by (and was not hidden since): the rail shows it with the step, it has nothing to draw */
function standsReady(id: string): boolean {
    var view = screenOf(id);
    return !!view && standing.indexOf(view) >= 0 && isStandingBy(view.el);
}

/** Shows view (rest: in passing, as switchSection), no longer standing by */
function bring(view: Screen, rest?: boolean): void {
    unstand(view);
    view.show(rest);
}

function unstand(view: Screen): void {
    var at = standing.indexOf(view);
    if (at >= 0) {
        standing.splice(at, 1);
    }
}

/** Takes view out of sight: standing by if it can (the one longest so is let go past STANDING_MAX), else hidden.
 * Whether it stands by */
function setBy(view: Screen): boolean {
    unstand(view);
    if (!view.standBy) {
        view.hide();
    } else if (view.standBy()) {
        standing.push(view);
        while (standing.length > STANDING_MAX) {
            (standing.shift() as Screen).hide();
        }
        return true;
    }
    return false;
}

/** Hides every screen standing by: now, or (ms) once that time has passed with no other call */
function letGo(ms?: number): void {
    clearTimeout(standTimer);
    if (ms) {
        standTimer = setTimeout(letGo, ms) as unknown as number;
        return;
    }
    standing.splice(0).forEach(function (view) { view.hide(); });
}

/** Section id is a screen of rows (they can be drawn ahead from the stored ones: not Search's keyboard or Settings) */
function hasRows(id: string): boolean {
    return id !== 'search' && id !== 'settings';
}

/** The rail's items beside its focus, the one below first (none while a video shows or the app is out of sight:
 * nothing is drawn then) */
function neighbours(): RailItem[] {
    var at = SECTION_RAIL.map(function (r) { return r.id; }).indexOf(menu.focusedId);
    return at < 0 || own.busy || tv.busy || document.hidden ? [] : [SECTION_RAIL[at + 1], SECTION_RAIL[at - 1]].filter(function (r) { return !!r; });
}

/** The sections beside the rail's focus stand by (drawing one is no request), so a step to either shows it at once:
 * one of them now, the other after another NEIGHBOURS_MS (drawing a screen holds the keys ~0.1 s); one not built
 * yet gets its turn once the focus has rested (buildNeighbour) */
function neighboursBy(): void {
    clearTimeout(buildTimer);
    var drew = false;
    neighbours().forEach(function (r) {
        // (a screen made before its tiles' size changed: built anew here, while the rail rests, not on the key into it)
        if (r.id !== current) {
            sectionFresh(r.id);
        }
        var view = screenOf(r.id);
        if (view && view !== screen() && view.standBy && standing.indexOf(view) < 0) {
            if (drew) {
                clearTimeout(neighboursTimer);
                neighboursTimer = setTimeout(neighboursBy, NEIGHBOURS_MS) as unknown as number;
            } else {
                // (one without rows draws nothing and never stands by: counted as drawn, two of them beside the focus
                // had this run every NEIGHBOURS_MS for as long as it rested there, issue #69)
                drew = setBy(view);
            }
        } else if (!view && hasRows(r.id)) {
            // (one timer, whichever of the two is not built: buildNeighbour builds one and comes back here)
            clearTimeout(buildTimer);
            buildTimer = setTimeout(buildNeighbour, BUILD_REST_MS - NEIGHBOURS_MS) as unknown as number;
        }
    });
}

/** Builds one section beside the rail's focus that was not shown in this run, from its stored rows (YouTube is asked
 * when it shows), and has it stand by; the other one's turn comes after another rest */
function buildNeighbour(): void {
    var next = neighbours().filter(function (r) { return !sections[r.id] && hasRows(r.id); })[0];
    if (next) {
        prepared[next.id] = true;
        (section(next.id) as FeedView).prepare();
        neighboursBy();
    }
}

/** Closes a page for good: off the stage, its work ended (late replies, paging, timers) */
function discard(view: Screen): void {
    unstand(view);
    unstage(view);
    if (view.destroy) {
        view.destroy();
    }
}

/** Removes a page's element from the stage (if there) */
function unstage(view: Screen): void {
    if (view.el.parentNode === stage) {
        stage.removeChild(view.el);
    }
}

/** Removes a reused page (Who's watching?, sign-in) and those above it from every section's pages */
function takeOut(view: Screen): void {
    for (var id in pagesOf) {
        var list = pagesOf[id];
        var at = list.indexOf(view);
        if (at >= 0) {
            // Those above it are closed for good; it is shown again
            list.splice(at + 1).forEach(discard);
            unstage(list.pop() as Screen);
        }
    }
}

/** Opens a page over the current screen (Back closes it): a channel page (UC…, not a sub page; known: name and avatar
 * to show at once) or any other. The one built ahead (buildAhead) shows at once. */
function openPage(p: Page, known?: KnownChannel): void {
    if (isChannel(p)) {
        lookedAt(p);
        lastChannel = p;
    }
    var ready = builtAs(p);
    if (ready) {
        built = null;
    } else {
        dropBuilt();
    }
    pushPage(ready || pageView(p, known));
    // (built ahead but its request failed meanwhile: asked again now, as an OK on a page not built is)
    if (ready && ready.retry) {
        ready.retry(true);
    }
}

/** The screen of page p (not yet on the stage) */
function pageView(p: Page, known?: KnownChannel): Screen {
    var texts = {
        empty: tr('Nothing here yet.'),
        noAccount: NO_ACCOUNT,
        failed: tr('Could not load this page. Press OK to try again.'),
        // (which page, for the Error log: its id is YouTube's public one; with its parameters or not)
        name: 'page ' + p.browseId + (p.params ? ' with parameters' : '')
    };
    if (isChannel(p)) {
        return new ChannelView(p, texts, openTile, openPage, openSearch, known, function (c: Channel) {
            // Its videos: its uploads, newest first (YouTube's playlist UU… of channel UC…), whatever its tabs are
            askShortcut('channel', p.browseId, { title: c.title, channel: p, videos: { browseId: 'VLUU' + p.browseId.slice(2) } });
        });
    }
    var sub = /^UC/.test(p.browseId);
    var o = pageOptions(p.browseId === 'VLWL' ? 'later' : sub && isShortsTab(p) ? 'channel' : undefined);
    // (a channel's sub page, its Videos, Live or Playlists: their grid as a channel's videos; any other page of tiles,
    // History, Watch later, a playlist: the other pages' tiles)
    if (!sub) {
        o.tiles = 'other';
    }
    o.anew = p.browseId === 'FEhistory' || p.browseId === 'VLLL' || p.browseId === LATER;
    return new FeedView(function (renew) {
        var got = keptPage(p, renew);
        // (Android: Watch later's first videos as cards on the TV's home screen, a page that is a row there as that
        // row, once drawn)
        if (hasHomeCards() && (p.browseId === LATER || isRow(p.browseId))) {
            got.then(function (rows) { afterFrame(function () { homeFrom(p.browseId, rows, notWatched); }); }, function (e) { dropped('home screen', p.browseId, e); });
        }
        return got;
    }, texts, openTile, sub ? channelGrid(o) : o);
}

/** The page built ahead of OK on its tile (one at a time): fetched as pageAhead does once the focus has rested there,
 * and drawn out of sight as it arrives, so OK has nothing to build or draw (building a channel page takes the TV
 * ~0.13 s, drawing one 0.3-0.6 s). Dropped when the focus goes to another tile, a video starts or another page opens. */
var built: { key: string; view: Screen } | null = null;
/** A channel of Subscriptions' strip (fetched ahead after 0.3 s there) is built this much later: 0.5 s in all, as a
 * page tile's page */
var BUILD_AHEAD_MS = 200;
var builtTimer = 0;

function builtKey(p: Page): string {
    return p.browseId + ' ' + (p.params || '');
}

/** The page built ahead if it is p's, as it would be made now (one made for another layout is not: the text sizes or
 * the tile sizes changed since, layoutOf), else null */
function builtAs(p: Page): Screen | null {
    return built && built.key === builtKey(p) && !laidOtherwise(built.view) ? built.view : null;
}

/** What a channel's round tile knows of its channel (shown while its page loads; undefined: nothing) */
function knownOf(tile: Video): KnownChannel | undefined {
    return tile.round && tile.image ? { title: tile.title, picture: tile.image } : undefined;
}

/** Page p fetched ahead and, with Videos start sooner, built ahead (known: as openPage) */
function pageReady(p: Page, known?: KnownChannel): void {
    pageAhead(p);
    if (prefs().preload) {
        buildAhead(p, known);
    }
}

/** Builds page p ahead (known: as openPage), unless it is the one built; only a page that is fetched ahead (not
 * History: each showing of it asks YouTube) and that OK on the focused tile opens */
function buildAhead(p: Page, known?: KnownChannel): void {
    if (builtAs(p)) {
        return;
    }
    dropBuilt();
    if (!isChannel(p) && !keepable(p) || screen().opensOwn) {
        return;
    }
    var view = pageView(p, known);
    view.laid = layoutOf(view);
    if (view.drawAhead) {
        stage.appendChild(view.el);
        view.drawAhead();
        built = { key: builtKey(p), view: view };
    }
}

/** Lets go of the page built ahead (closed for good), and of one about to be built */
function dropBuilt(): void {
    clearTimeout(builtTimer);
    if (built) {
        built.view.hide();
        discard(built.view);
        built = null;
    }
}

/** A page button (e.g. History's): a filter's choices in the panel (a choice reloads the page filtered), an on/off
 * toggle applied at once (reverted if YouTube rejects it), YouTube's question first (yes: done, page reloaded), a
 * playlist's Play all, Shuffle or Repeat, its Repeat switch, or its Shortcut */
function pressPageButton(b: PageButton, view: FeedView): void {
    var choices = b.choices;
    var toggle = b.toggle;
    var ask = b.ask;
    if (choices) {
        tileMenu.open(choices.title, choices.items.map(function (c) {
            // The filtered page brings its own buttons, this one named after the choice
            return { label: c.text, chosen: c.chosen, action: function () {
                view.reloadAs(function (renew) { return keptPage(c.page, renew); });
            } };
        }), -1);
    } else if (toggle) {
        // (done: YouTube's own message with it, e.g. Saved to library)
        var command = toggle.commands[toggle.on ? 1 : 0];
        apply(toggle, 'on', !toggle.on, command, function () { view.drawButtons(); }, tr('YouTube did not take the change. Try again.'), toastOf(command) || undefined);
    } else if (ask) {
        askToClear(question, ask, function () { view.reload(); });
    } else if (b.shortcut) {
        // (its preview stops: the panel and the prompt show under the player's layer)
        preview.stop();
        askShortcut('playlist', b.shortcut, { title: view.playlistInfo().title });
    } else if (b.turn) {
        var on = view.turn(b.turn);
        toast(b.turn === 'repeat' ? (on ? tr('Repeat on') : tr('Repeat off')) : on ? tr('Shuffle on') : tr('Shuffle off'), b.turn === 'repeat' ? 'loop' : 'shuffle');
    } else if (b.play) {
        // A playlist's Play all: its videos in its order or Shuffle's (Repeat on: they loop at the end); YouTube's own
        // Repeat or Shuffle elsewhere: the page's videos from the first, looping or shuffled
        var playlist = !!view.frame;
        var videos = view.playable();
        var ids = playlist ? view.order(undefined, videos) : (b.play.shuffle ? shuffle(videos) : videos).map(function (v) { return v.id; });
        playList(videos, ids, b.play.loop || playlist && view.repeating, playlist ? view.playlistInfo(videos) : undefined);
    }
}

/** Plays the first of ids (one of videos) with the rest after it (repeat: again from the first at the end), the
 * playlist they are from (if one) shown in the player */
function playList(videos: Video[], ids: string[], repeat: boolean, playlist?: PlaylistInfo): void {
    var start = videos.filter(function (v) { return v.id === ids[0]; })[0];
    if (start) {
        play({ id: start.id, title: start.title, channel: start.channel, length: '', info: '', start: 0, repeat: repeat, list: ids, playlist: playlist });
    }
}

/** Shows view over the current screen (Back closes it) */
function pushPage(view: Screen): void {
    // A tile's preview belongs to its screen
    preview.stop();
    // (a page built ahead that is not the one opening: no longer wanted)
    if (built && built.view !== view) {
        dropBuilt();
    }
    // (the screen under it stands by for a while: Back shows it at once)
    setBy(screen());
    letGo(PAGE_STAND_MS);
    // (the layout it is made for: made for another, it goes as the sizes are set, layOutAnew)
    view.laid = layoutOf(view);
    pages.push(view);
    // (a page built ahead is on the stage already: put there again, the TV would lay it out and draw it anew)
    if (view.el.parentNode !== stage) {
        stage.appendChild(view.el);
    }
    view.show();
    updateMenu();
}

/** Closes the top page and shows what is under it; for a channel page opened from a video, that video resumes (the
 * app's player keeps it for a minute) */
function closePage(): void {
    preview.stop();
    var view = pages.pop() as Screen;
    view.hide();
    discard(view);
    bring(screen());
    if (fromPlayer && fromPlayer.view === view) {
        var id = fromPlayer.id;
        fromPlayer = null;
        own.comeBack(id);
    }
}

/** OK on a tile: opens a page, plays a Short (shorts: those of its row or grid, it among them) or plays a video */
function openTile(video: Video, shorts?: Video[]): void {
    if (video.page) {
        openPage(video.page, knownOf(video));
    } else if (video.short) {
        playShort(video, shorts || [video]);
    } else {
        play(video);
    }
}

/** A Short opened from its tile, with the Shorts of its row (or grid) it is one of: the Shorts screen at it (Down goes on
 * through the row's, then YouTube's after it); Back returns to the tile */
function playShort(video: Video, shorts: Video[]): void {
    shortsFromRail = false;
    startShorts(shorts, video);
}

/** The sidebar's Shorts: the Shorts screen at YouTube's first Short; Back returns to the sidebar */
function openShorts(): void {
    shortsFromRail = true;
    startShorts([], null);
}

/** The Shorts screen was opened from the sidebar (its Back returns there) */
var shortsFromRail = false;

/** The Shorts screen in the app's player (it releases YouTube's, as play does; a tile's preview stops: the Short plays
 * from its start, its own first frame first) */
function startShorts(list: Video[], video: Video | null): void {
    tv.shutDown();
    preview.stop();
    own.playShorts(list, video);
}

/** An account feed loader (for a guest YouTube's signed-out rows where guestRows, else null); records the account and
 * stores the rows for the next start */
function yourFeed(name: string, load: () => Promise<Rows>, guestRows?: boolean, guest?: () => Promise<Rows | null>): () => Promise<Rows | null> {
    return function () {
        return account().then(function (id) {
            feedAccounts[name] = id;
            // A guest: YouTube's signed-out rows where it has some (guestRows: Home, the topic pages), not stored; none
            // of an account's own lists (Subscriptions, Library)
            // (guest: a guest's own lists, kept on the TV: api/local-lists.ts)
            if (!id) {
                return guest ? guest() : guestRows ? load() : null;
            }
            return load().then(function (rows) {
                // Stored after they are drawn, so storing does not delay drawing
                if (id.indexOf(NO_TOKEN) < 0) {
                    setTimeout(function () { keepRows(name, id, rows); }, 0);
                }
                // (Android: what the TV's home screen has of it, once drawn)
                if (hasHomeCards()) {
                    afterFrame(function () { homeFrom(name, rows, notWatched); });
                }
                return rows;
            });
        });
    };
}

/** A guest's own list's rows, null where it has no videos (the screen asks them to sign in, as before) */
function shelved(rows: Rows): Rows | null {
    return rows.shelves.some(function (s) { return s.videos.length > 0; }) ? rows : null;
}

/** Subscriptions for a guest: each channel subscribed to on the TV, with the first row of its page (its latest videos
 * as a rule), and the channels' column; null where there are none */
function guestSubscriptions(): Promise<Rows | null> {
    // ponytail: one channel page request each (kept an hour), up to 30; a merged newest-first feed would need each
    // channel's Videos tab
    var list = localChannels().slice(0, 30);
    if (!list.length) {
        return Promise.resolve(null);
    }
    return Promise.all(list.map(function (c) {
        return keptChannel({ browseId: c.id }).then(function (got) { return got.rows.shelves[0] ? got.rows.shelves[0].videos : []; }, function () { return []; });
    })).then(function (videos) {
        return {
            title: '', next: '',
            shelves: list.map(function (c, i) { return { title: c.title, videos: videos[i] }; }).filter(function (s) { return s.videos.length > 0; }),
            channels: list.map(function (c) {
                return { title: c.title, picture: c.avatar, fresh: false, recent: false, page: { browseId: c.id }, channel: { browseId: c.id } };
            })
        };
    });
}

/** A video not watched here since YouTube last said (its rows say so only once they are fetched again): what
 * Subscriptions' New cards on the TV's home screen leave out (api/home-rows.ts homeFrom) */
function notWatched(v: Video): boolean {
    return watchedAt(v.id) < 0;
}

/** A row's videos asked for the TV's home screen's sake (api/home-rows.ts: a row grown old as the app goes to the
 * background, a row the viewer just made): one request, its section's or its page's, taken as one loaded in the app
 * is (homeFrom) */
function homeAsk(key: string): Promise<void> {
    return rowPage(key).then(function (rows) {
        homeFrom(key, rows, notWatched);
    }, function (e) { dropped('home rows', key, e); });
}

/** A feed's stored rows (null: none), and whether they belong to the account YouTube's app used last */
function keptFeed(name: string): () => KeptFeed | null {
    return function () {
        var kept = keptRows(name);
        return kept && {
            rows: kept.rows,
            same: function () {
                return lastAccount().then(function (id) { return !!id && keptFor(kept!, id); });
            }
        };
    };
}

/** Prefetches search results (focus rests on a suggestion or Search) so they show at once */
function searchAhead(term: string): void {
    if (prefs().preload) {
        fetchSearchAhead(term);
    }
}

/** The first videos of a page or search fetched ahead get DeArrow's branding too, so it opens with it at once */
var DEARROW_AHEAD = 12;
tapAhead(function (json) {
    if (dearrowOn()) {
        var ids: Wanted[] = [];
        // (not a Short's: a Short's tile begins with its mark, api/feed.ts shortOf, and is shown only where Shorts show)
        var found = /("short":true,)?"id":"([\w-]{11})"/g;
        var m: RegExpExecArray | null;
        while ((m = found.exec(json)) && ids.length < DEARROW_AHEAD) {
            if (!m[1]) {
                ids.push({ id: m[2] });
            }
        }
        dearrowFetch(ids);
    }
});

/** Prefetches a page (focus rests on its tile or the watch page's channel avatar) so it opens at once */
function pageAhead(p: Page): void {
    if (prefs().preload) {
        if (isChannel(p)) {
            channelAhead(p);
        } else {
            fetchPageAhead(p);
        }
    }
}

/** The YouTube account may have changed: reload feeds fetched for another account */
function accountChanged(): void {
    forgetWatched();
    dropBuilt();
    forgetSaves();
    forgetKept();
    forgetPages();
    forgetHistorySettings();
    // (until the account is known again, no account's picture as the logo)
    setLogoAccount(null);
    knowAccount();
    account().then(function (id) {
        var changed = false;
        for (var name in sections) {
            // A section prepared but not shown yet drew stored rows without checking the account
            if (name in feedAccounts ? feedAccounts[name] !== id : prepared[name]) {
                changed = true;
                (sections[name] as FeedView | SubscriptionsView | LibraryView).reload();
            }
        }
        // Other sections' open pages belong to the previous account
        for (var s in pagesOf) {
            if (changed && s !== current) {
                dropPages(s);
            }
        }
    }, function () { return undefined; });
}

/** Patient waits for the screen to rest, parked while a video plays */
var parked: (() => void)[] = [];

/** Nothing the viewer did not ask for may be asked now (a version check, AiSList's list): a video plays, a cast, the
 * app is hidden or its screen off */
function mayNotAsk(): boolean {
    return own.busy || tv.busy || document.hidden || screenIsOff();
}

/** Runs then once the current screen has its rows and visible pictures and no key was pressed for IDLE_START_MS;
 * after START_LATEST_MS at most (patient: no limit, and none of it while a video plays). sooner: run once on the
 * way, when no key was pressed for SCRIPT_REST_MS (the same look: no second watch of the screen) */
function whenScreenRests(then: () => void, patient?: boolean, sooner?: () => void): void {
    var since = Date.now();
    /** When the screen was first seen fully drawn (0: not yet) */
    var drawnAt = 0;
    var look = function (): void {
        if (patient && own.busy) {
            // Not looked for under a video: on once the player closes (shownOver), the screen drawn anew
            drawnAt = 0;
            parked.push(look);
            return;
        }
        var now = Date.now();
        var view = sections[current];
        if (!drawnAt && view.settled !== false && !picturesWaiting()) {
            drawnAt = now;
        }
        var quiet = drawnAt ? Math.max(drawnAt, lastKeyAt()) : 0;
        if (sooner && drawnAt && now >= quiet + SCRIPT_REST_MS) {
            var first = sooner;
            sooner = undefined;
            first();
        }
        var restsAt = drawnAt ? quiet + IDLE_START_MS : 0;
        if (drawnAt && now >= restsAt || !patient && now - since > START_LATEST_MS) {
            then();
        } else {
            setTimeout(look, drawnAt ? Math.max(100, (sooner ? quiet + SCRIPT_REST_MS : restsAt) - now) : 100);
        }
    };
    // The first look never inside the caller's turn: it reads the layout (picturesWaiting). Asked from the app's start
    // code, that read had the whole first screen styled and laid out inside the script (41 + 75 ms on the 2017 TV,
    // 2026-12-10, lab/start_trace.mjs with STACKS), before the script's end let the engine ask for the screen's
    // pictures and the app for its fresh rows. While the page loads, the first look waits for its load (core/dom.ts
    // atLoad): the pictures asked for hold that event, so a look before it finds them waiting anyhow. And for the TV
    // to show the app (atShown, ~0.13 s after the load): the rest, and the moment before it (SCRIPT_REST_MS, placed
    // after the fresh rows' drawing), count from when the screen stands before the viewer. Counted from the load,
    // YouTube's player script was begun 0.12 s sooner and met the fresh rows' drawing in 3 of 18 launches (one frame
    // of 350-490 ms; 1 of 24 before)
    if (document.readyState === 'complete') {
        setTimeout(look, 0);
    } else {
        atLoad(function () { atShown(look); });
    }
}

/** What waited for the screen's rest, a step a turn of the page's thread: a key that comes waits for one step, not for
 * all of them, and after a key the steps left wait for the screen's next rest (patient: as whenScreenRests'), so none
 * runs under the slide the key began. In one task, the first rest's work held the page's thread for 326-374 ms on the
 * 2017 TV (2026-12-10, three launches under the TV's Timeline), 2 s after the app was shown. Never in the caller's
 * turn: the first step too takes a turn of its own */
function inTurns(steps: (() => void)[], patient?: boolean): void {
    var since = Date.now();
    var next = function (): void {
        if (lastKeyAt() > since) {
            whenScreenRests(function () { inTurns(steps, patient); }, patient);
            return;
        }
        // (a step that fails tells its own failure, in the Error log: the steps after it still run)
        try {
            (steps.shift() as () => void)();
        } finally {
            if (steps.length) {
                setTimeout(next, 0);
            }
        }
    };
    if (steps.length) {
        setTimeout(next, 0);
    }
}

/** Number of visible tile pictures not loaded yet (including ones without a src yet) */
function picturesWaiting(): number {
    // In sight: within the layout's screen (its units, as the tiles': index.html zooms it, so not the window's size)
    // (the ones loaded told first: the layout is read for the others only)
    return [].filter.call(stage.querySelectorAll('.bd-tile img'), function (img: HTMLImageElement) {
        if (img.getAttribute('src') && img.complete) {
            return false;
        }
        var at = layoutBox(img);
        return at.width > 0 && at.right > 0 && at.bottom > 0 && at.top < LAYOUT_HEIGHT && at.left < LAYOUT_WIDTH;
    }).length;
}

function leaveMenu(): void {
    menuFocused = false;
}

/** The current account as the logo's list shows it (null: a guest or not known yet), and the accounts whose names
 * were requested in this run */
var me: Profile | null = null;
var namesAsked: { [key: string]: boolean } = {};
/** Requested size of the account picture in the logo's list (shown at 28 px on a 1.5x screen) */
var RAIL_PICTURE_PX = 64;

/** Looks up the current account (stored name and picture; if unknown, requested once per run), and tells the logo
 * (its picture may be the logo); with none, opens "Who's watching?" (not where Guest was chosen there) */
function knowAccount(): void {
    keptProfiles().then(function (list) {
        me = list[0] && list[0].current ? list[0] : null;
        if (ownSettings(me ? me.key : '')) {
            return;
        }
        switchDone();
        logoAccount();
        if (!me) {
            guestChosen().then(function (guest) {
                if (!guest) {
                    // An update of MeeTube TV 1.x brings its accounts over first, without a new code (api/oldapp.ts)
                    takeOldSignIn().then(function (identity) {
                        if (identity) {
                            signedIn(identity);
                        } else {
                            askAccount();
                        }
                    }, function (e: unknown) {
                        dropped('signin', 'the old version\'s sign-in could not be taken, asked again at the next start', e, 'warn');
                        askAccount();
                    });
                }
            }, function () { return undefined; });
        } else if (!me.name && !namesAsked[me.key]) {
            namesAsked[me.key] = true;
            profiles().then(function (fresh) {
                me = fresh[0] && fresh[0].current ? fresh[0] : null;
                logoAccount();
            }, function () { return undefined; });
        }
    }, function () {
        switchDone();
    });
}

/** Tells the logo the current account and its picture's address (ui/logo.ts: Settings' "Your YouTube avatar") */
function logoAccount(): void {
    setLogoAccount(me ? { key: me.key, url: me.picture ? sized(me.picture, ACCOUNT_PICTURE_PX) : '' } : null);
}

/** The account signed in now (its key, '' a guest) takes its own settings (api/prefs.ts ownerIs), where they are:
 * its look and its tile sizes (the screens laid out for others made anew: layOutAnew, by applyTheme), its logo, its
 * start page (Subscriptions takes its layout when it shows next); its language, theme or the room its text sizes give the text by tiles, where they differ, by starting the
 * app again (true: it is starting again; any other text size is drawn by its look: ui/theme.ts applyLook) */
function ownSettings(account: string): boolean {
    // (the start page as shown: one hidden from the sidebar, its first entry)
    var was = { theme: prefs().theme, space: setSpaceKey(), startPage: startPage() };
    var theirs = ownerIs(account, language());
    if (!theirs) {
        return false;
    }
    forgetRecentSearches();
    forgetLooks();
    forgetChannelCaptions();
    forgetKeptSpeeds();
    // (Android: the TV's home screen shows their cards and rows, a guest's none)
    cardsShown();
    rowsAnew();
    passShortcutKeys();
    remindersAnew();
    if (theirs.language !== language() || prefs().theme !== was.theme || setSpaceKey() !== was.space) {
        setLanguage(theirs.language);
        restartApp();
        return true;
    }
    // (what of the screens hides as theirs, Settings › Screens › Auto-hide, taken before their look: a screen their tile
    // or text sizes lay out anew (applyTheme) is laid out for it too, once, not again after it)
    var hid = setAutoHide(prefs().autoHide, prefs().autoHideLeft, prefs().autoHideTop);
    if (hid) {
        hidesTaken();
    }
    // (the look: the logo with it, drawn anew where theirs is another (ui/logo.ts showLogo); their picture as the logo:
    // logoAccount, once the account is told)
    applyTheme(prefs().theme);
    menu.setPins(pinItems());
    applySlides();
    menu.arrange(prefs().railOrder, prefs().railHidden);
    // (the screens' clock in their style, or off as theirs: not at the next minute)
    tickClock();
    // (the screens laid out anew where Auto-hide differs: none left where the look did it already)
    if (hid) {
        fitBehind();
        layOutAnew();
    }
    // (the start page the account switch showed was the one leaving's)
    if (startPage() !== was.startPage && current === was.startPage && !pages.length) {
        switchSection(startPage(), false, true);
    }
    return false;
}

/** What the app keeps across starts and saves late, saved now (it starts again, exits or goes off screen): the
 * channels' pictures, DeArrow's titles, AiSList's count and YouTube's labels */
function saveKept(): void {
    saveAvatars();
    saveDearrow();
    keepCount();
}

/** Starts the app again (what it keeps across starts saved first) */
function restartApp(): void {
    saveKept();
    // (the microphone and the remote's other buttons let go: the page after the reload knows of no listening, and has
    // asked the Android shell for no button)
    stopListening();
    releaseKeys();
    window.location.reload();
}

/** The logo's list: account actions, Switch account, Edit sidebar, and Restart app */
function logoEntries(): RailEntry[] {
    var p = me;
    var list: RailEntry[] = [];
    if (p) {
        list.push({ label: p.name || tr('Your account'), picture: sized(p.picture, RAIL_PICTURE_PX), entries: [
            { label: tr('Your channel'), action: function () { openOwnChannel(p!); } },
            { label: tr('Sign out'), action: function () { askSignOut(p!); } }
        ] });
    }
    list.push({ label: tr('Switch account'), action: openAccounts });
    list.push({ label: tr('Edit sidebar'), action: function () { editSidebar(false); } });
    // (Settings hidden from the sidebar: here, so it is always at hand)
    if (!menu.shows('settings')) {
        list.push({ label: tr('Settings'), action: function () { switchSection('settings'); leaveMenu(); } });
    }
    list.push({ label: tr('Restart app'), action: restartApp });
    return list;
}

/** The sidebar in edit mode (Settings › Screens › Edit sidebar, or the logo's menu: fromSettings false), the keys in
 * it; Back stores its order and hidden entries (each account's own) and returns where it came from (Settings: its
 * row there, the screen focused again) */
function editSidebar(fromSettings: boolean): void {
    menuFocused = true;
    updateMenu();
    menu.edit(function (order, hidden) {
        setPref('railOrder', order);
        setPref('railHidden', hidden);
        if (fromSettings) {
            menuFocused = false;
        }
        updateMenu();
        // (a topic moved off the sidebar is a pill, one put on it is none)
        repill();
    }, function (reset) {
        question.open({ title: tr('Reset the sidebar?'), subtitle: tr('YouTube\'s order, every entry shown'), picture: '', yes: tr('Reset'), no: tr('Cancel') }, reset);
    }, editPills);
}

/** "Who's watching?" and the sign-in screen (created on first use) */
var accountsView: AccountsView | null = null;
var signInView: SignInView | null = null;

/** Which of the two is shown, and whether an account chosen there is on its way in (its own look comes with it:
 * ownSettings) */
var whoShown = { accounts: false, signIn: false };
var switching = false;
var whoTimer = 0;

/** "Who's watching?" and its sign-in are the TV's, not one account's: drawn in the look the account in use chose there
 * (Settings › Theme › Who's watching: one of Theme's looks, YouTube dark by default), or in its own. YouTube dark: in
 * the dark look of their own (whoDark), nothing else on the page changed; another look: the whole page shown in it
 * (ui/theme.ts plainLook), back to the account's once neither shows (in the next task: going from one to the other
 * swaps nothing). An account chosen there: the screens come back in the look shown there until its own comes with it
 * (switchDone), so the one leaving does not flash */
function whoLook(which: 'accounts' | 'signIn', on: boolean): void {
    whoShown[which] = on;
    clearTimeout(whoTimer);
    if (on) {
        var id = prefs().whoLook === MINE ? null : prefs().whoLook;
        var dark = id !== null && lookOf(id).id === 'dark';
        whoDark(dark);
        plainLook(dark ? null : id);
        return;
    }
    if (switching) {
        if (whoDarkOn) {
            plainLook('dark');
        }
        return;
    }
    if (!whoShown.accounts && !whoShown.signIn) {
        whoDark(false);
    }
    whoTimer = setTimeout(function () {
        if (!switching && !whoShown.accounts && !whoShown.signIn) {
            plainLook(null);
        }
    }, 0) as unknown as number;
}

/** Who's watching, its sign-in, the sidebar over them (the clock, the closed strip) and a toast in YouTube's dark look of
 * their own (by-who-dark: ui/theme.ts useWhoDark), or in the page's again; the screens not made yet take it as they are
 * made (openAccounts) */
var whoDarkOn = false;
function whoDark(on: boolean): void {
    if (on) {
        useWhoDark();
    }
    whoDarkOn = on;
    toggleClass(menu.el, 'by-who-dark', on);
    if (accountsView) {
        accountsView.setDark(on);
    }
    if (signInView) {
        toggleClass(signInView.el, 'by-who-dark', on);
    }
    toastDark(on);
}

/** An account chosen there is in (or did not come): its own look shown */
function switchDone(): void {
    switching = false;
    if (!whoShown.accounts && !whoShown.signIn) {
        plainLook(null);
        whoDark(false);
    }
}

/** Opens "Who's watching?" (or brings it back on top): OK on an account uses it, Add account signs one in */
function openAccounts(): void {
    leaveMenu();
    if (accountsView && pages.indexOf(accountsView) >= 0) {
        while (screen() !== accountsView) {
            closePage();
        }
        return;
    }
    if (!accountsView) {
        accountsView = new AccountsView(function (p) {
            if (p.current) {
                closePage();
            } else {
                useAccount(p.identity);
            }
        }, function () {
            if (!signInView) {
                signInView = new SignInView(signedIn);
                signInView.onShown = function (on) { whoLook('signIn', on); };
            }
            takeOut(signInView);
            pushPage(signInView);
        }, function (current) {
            if (current) {
                closePage();
                return;
            }
            switching = true;
            useGuest().then(function () {
                forgetRows();
                switched();
            }, function (e: unknown) {
                dropped('account', 'could not switch to a guest', e, 'err');
                switchDone();
                toast(tr('Could not switch the account. Try again.'), undefined, PROBLEM);
            });
        });
        accountsView.onShown = function (on) { whoLook('accounts', on); };
    }
    // If open in another section, move it here; focus starts on the current account, as in YouTube
    takeOut(accountsView);
    accountsView.focusOn(null);
    pushPage(accountsView);
}

/** After a sign-in: with brand accounts, reopen "Who's watching?" with a brand account focused to pick one (as
 * YouTube's app does; a plain Google account may have an empty Home); otherwise use the account at once */
function signedIn(identity: Identity): void {
    toast(tr('Signed in'), 'check');
    keptProfiles().then(function (list) {
        var its = list.filter(function (p) { return p.identity.ownerObfuscatedGaiaId === identity.ownerObfuscatedGaiaId; });
        if (its.length < 2) {
            useAccount(identity);
            return;
        }
        var brand = its.filter(function (p) { return isBrand(p.identity); })[0];
        var key = (brand || its[0]).key;
        // If the user left the sign-in meanwhile, reopen Who's watching?
        if (screen() === signInView) {
            (accountsView as AccountsView).focusOn(key);
            closePage();
        } else {
            // Already on top (left with Back during the last poll), it is not shown anew: drawn again here
            var onTop = screen() === accountsView;
            openAccounts();
            (accountsView as AccountsView).focusOn(key);
            if (onTop) {
                (accountsView as AccountsView).show();
            }
        }
    }, function () {
        useAccount(identity);
    });
}

/** Uses identity's account (the app starts over on it); if youtube.com's page fails, says so (orElse: then runs it) */
function useAccount(identity: Identity, orElse?: () => void): void {
    switching = true;
    useIdentity(identity).then(switched, function (e: unknown) {
        dropped('account', 'could not switch the account', e, 'err');
        switchDone();
        toast(tr('Could not switch the account. Try again.'), undefined, PROBLEM);
        if (orElse) {
            orElse();
        }
    });
}

/** For a guest, "Who's watching?" opens once until an account is used */
var askedAccount = false;

function askAccount(): void {
    if (!askedAccount) {
        askedAccount = true;
        openAccounts();
        updateMenu();
    }
}

/** After switching account (or to a guest): restarts YouTube's app, closes open pages, shows the start page and
 * reloads the screens (accountChanged) */
function switched(): void {
    tv.shutDown();
    askedAccount = false;
    screen().hide();
    for (var id in pagesOf) {
        dropPages(id);
    }
    if (current === startPage()) {
        bring(screen());
    } else {
        switchSection(startPage(), false, true);
    }
    accountChanged();
    updateMenu();
}

/** Opens the account's own channel */
function openOwnChannel(p: Profile): void {
    ownChannel(p).then(function (page) {
        if (page) {
            openPage(page);
            leaveMenu();
            updateMenu();
        } else {
            toast(tr('This account has no channel.'));
        }
    }, function (e: unknown) {
        dropped('account', 'the account\'s channel did not come', e, 'err');
        toast(tr('YouTube did not answer. Try again.'), undefined, PROBLEM);
    });
}

/** Signs out after YouTube's question: the Google account with its brand accounts (also in YouTube's own app, which
 * shares them); then uses the most recent remaining account, or a guest */
function askSignOut(p: Profile): void {
    keptProfiles().then(function (list) {
        var google = googleOf(p, list);
        question.open({
            title: tr('Sign out?'),
            subtitle: google.name ? tr('{1} and its channels will be signed out on this TV, in YouTube\'s own app too.', google.name) :
                tr('This account and its channels will be signed out on this TV, in YouTube\'s own app too.'),
            picture: google.picture, round: true, yes: tr('Sign out'), no: tr('Cancel')
        }, function () {
            signOut(google).then(function () {
                toast(google.name ? tr('Signed out of {1}', google.name) : tr('Signed out'), 'check');
                // Signed out either way: the app starts over (as a guest if no other account can be used)
                keptProfiles().then(function (left) {
                    if (left.length) {
                        useAccount(left[0].identity, switched);
                    } else {
                        switched();
                    }
                }, switched);
            }, cannotSignOut);
        });
    }, cannotSignOut);
}

function cannotSignOut(e: unknown): void {
    dropped('account', 'could not sign out', e, 'err');
    toast(tr('Could not sign out. Try again.'), undefined, PROBLEM);
}

/** A button of YouTube's nudge shown instead of Home's rows (watch history off: "Turn on history"; a guest: "Sign in"):
 * sends its command, after YouTube's question if any, and toasts YouTube's reply; reloads Home on a change, or hides
 * the nudge when told */
function pressNudge(command: any, view: FeedView): void {
    // A guest's Home ("Make YouTube your own"): Sign in is "Who's watching?", where an account is picked or added
    if (first(command, 'signInEndpoint')) {
        openAccounts();
        return;
    }
    var ask = first(command, 'confirmDialogRenderer');
    var send = function (c: any, done: () => void): void {
        run(c).then(function () {
            var said = text(get(first(c, 'overlayMessageRenderer'), 'title')) || toastOf(c);
            if (said) {
                toast(said, 'check');
            }
            done();
        }, function (e: unknown) {
            dropped('request', 'YouTube did not take a menu\'s command', e, 'err');
            toast(tr('YouTube did not take that. Try again.'), undefined, PROBLEM);
        });
    };
    if (!ask) {
        send(command, function () {
            if (first(command, 'hideEnclosingAction')) {
                view.hideNudge();
            }
        });
        return;
    }
    question.open({
        title: text(ask.title), subtitle: (ask.dialogMessages || []).map(text).join('\n\n'), picture: '',
        yes: text(get(ask, 'confirmButton', 'buttonRenderer', 'text')), no: text(get(ask, 'cancelButton', 'buttonRenderer', 'text')) || tr('Cancel')
    }, function () {
        send(get(ask, 'confirmButton', 'buttonRenderer', 'serviceEndpoint'), function () { view.reload(); });
    });
}

/** Plays video in MeeTube's player (a film in YouTube's), over the app; Back returns here. Starts where startTime says */
function play(video: Video): void {
    // Films play only in YouTube's player (a toast says so)
    var meetube = !video.movie;
    // Release YouTube's app kept for films (ready or starting): the app's player needs the decoder and memory
    if (meetube) {
        tv.shutDown();
    }
    // The player takes over this video's playing preview (not from a playlist with Settings › Starting from a playlist:
    // From the start); any other preview stops (its position is kept)
    var fromStart = !!video.playlist && !prefs().listCarryOn;
    // (nor a preview playing in the kept pipeline's codec where the video starts in another: stopped, started where it was)
    if (!meetube || !preview.takes(video.id) || fromStart) {
        preview.stop();
    }
    var t = startTime(video);
    if (meetube) {
        // A video closed a moment ago (e.g. Back by mistake) resumes as it was, with its play list if any (not from the
        // start)
        // (a Mix tile: its songs as they come, issue #25 bug 7)
        var queue = video.list ? new ListQueue(video.list, video.id, video.repeat) : video.mix ? mixQueue(video, video.mix) : null;
        if (queue && video.playlist) {
            followList(queue, video.playlist);
        }
        if (fromStart || !own.comeBack(video.id, queue || undefined)) {
            own.play(video.id, video.title, video.channel, t, queue, startPicture(video));
        }
        // A taken-over preview now belongs to the player
        preview.stop();
        return;
    }
    // (webOS TV 2.x's engine: YouTube's player does not run there)
    if (!tv.runs) {
        toast(tr('Movies play only in YouTube\'s player, which does not run on this TV.'), undefined, PROBLEM);
        return;
    }
    var ready = tv.ready;
    // Free the TV's decoder held by the app's player
    own.release(true);
    if (!tv.play(video.id, updateMenu, t, video.movie)) {
        return;
    }
    toast(ready ? tr('Movies can only play in YouTube\'s player, so it opens there') : tr('Movies can only play in YouTube\'s player, so it opens there (starting it)'), 'info');
}

/** Where OK on the video's tile starts it: where it stopped here, else YouTube's resume point (or the preview's
 * position). From a playlist's page: at its start (Settings › Starting from a playlist), or on from its preview
 * playing in the frame (0: the preview taken over where it plays) */
function startTime(video: Video): number {
    if (video.playlist && (!prefs().listCarryOn || preview.playing(video.id))) {
        return 0;
    }
    var here = watchedAt(video.id);
    return Math.max(here >= 0 ? here : video.start || 0, preview.from(video.id));
}

/** The screen when it is a playlist's page (with its frame: views/list-stage.ts), else null */
function listScreen(): FeedView | null {
    var view = screen();
    return view instanceof FeedView && view.frame ? view : null;
}

/** Where the focused video would start, for loading it ahead: on a playlist's page with Settings › Starting from a
 * playlist: From the start, at its start; a Short at its start too (the Shorts screen starts each there, and a start
 * elsewhere than the readied one loads anew: primedFor) */
function aheadAt(video: Video): number {
    return video.short || !prefs().listCarryOn && listScreen() ? 0 : startTime(video);
}

/** A playlist's queue (the screen is its page) knows the playlist and grows with it: as it nears its end the page,
 * while it still shows under the player, fetches its next part, which joins the queue in the order it plays and the
 * playlist the player shows (the page is not kept by the queue: it may close) */
function followList(queue: ListQueue, playlist: PlaylistInfo): void {
    queue.playlist = playlist;
    var list = listScreen();
    // (only its own page: a playlist played by a shortcut over another one's does not grow with that one)
    if (!list || list.playlistInfo([]).id !== playlist.id) {
        return;
    }
    var added = list.added = function (ids: string[], videos: Video[]): void {
        queue.add(ids);
        var have: { [id: string]: boolean } = {};
        playlist.videos.forEach(function (v) { have[v.id] = true; });
        playlist.videos = playlist.videos.concat(videos.filter(function (v) { return !have[v.id]; }));
    };
    queue.onNear = function () {
        var now = listScreen();
        if (now && now.added === added) {
            now.loadMore();
        }
    };
    queue.ask();
}

/** Plays video id in a playlist's frame as its settings say (nothing with Playlist preview: Its picture only): the
 * whole video with Autoplay on the playlist page (the next one after it), the closed video kept going on where it was
 * (resume); filling the screen (Backdrop), the page and the rail's clock over it while it plays */
function showOnStage(list: FeedView, id: string, resume?: boolean): void {
    var frame = list.frame;
    var how = frame && frame.shown === id ? frame.preview() : null;
    if (!frame || !how) {
        return;
    }
    frame.details();
    var backdrop = how.backdrop;
    // Release YouTube's app kept for films: the preview needs the decoder
    tv.shutDown();
    preview.show(id, how.frame, how.sound, { square: backdrop, stage: !backdrop, under: backdrop, whole: prefs().listAutoplay, resume: resume,
        began: function () { underPage(list, backdrop); }, done: function () { underPage(list, false); }, ended: function () { stageEnded(list, id); } });
}

/** A preview plays under view's page (a channel's banner, a playlist's backdrop: PeekLook.under), or no longer: the
 * page's layer over the player meanwhile, and the page told, which leaves the place clear. From when the player
 * displays the video until it stops */
function underPage(view: { previewing(on: boolean): void }, on: boolean): void {
    toggleClass(stage, 'bd-stage--over', on);
    view.previewing(on);
}

/** A playlist's frame played video id to its end: with Settings › Autoplay on the playlist page the next one (in its
 * order or Shuffle's, again from the first with Repeat on) plays there, the list's focus moving to it (not from the
 * buttons) */
function stageEnded(list: FeedView, id: string): void {
    var next = prefs().listAutoplay && listScreen() === list && !own.busy && !tv.busy ? list.nextAfter(id) : '';
    if (next) {
        list.focusOn(next, true);
        // (no key, so no rest of its own)
        titleFocused(focusedTile());
        showOnStage(list, next);
    }
}

/** The page takes the focused tile's colour once focus rests a moment; on a cold start neither the look nor a focused tile
 * is there yet at the first try, so it tries again (tries more times, half a second apart) */
function followLater(tries: number): void {
    tintTimer = setTimeout(function () {
        var v = isTinting() ? tileUnder() : null;
        if (v && (v.page ? pagePicture(v).image : v.id)) {
            followPicture(v.page ? pagePicture(v).image : thumbnail(v.id, 320));
        } else if (tries > 0) {
            followLater(tries - 1);
        }
    }, tries === TINT_TRIES ? TINT_REST_MS : 500) as unknown as number;
}
/** The page takes the focused tile's colour soon: as the look begins to follow the video, as a key moves the focus
 * (preloadFocused) and as a screen's rows are drawn (feedOptions, pageOptions: onDrawn). On a cold start no key comes, and
 * rows that came after the tries had run out left Home black until a key (a viewer's TV, 2026-12-19; 20 s on the emulator) */
function followSoon(): void {
    clearTimeout(tintTimer);
    followLater(TINT_TRIES);
}
onTinting(followSoon);
hearDownloads(function () {
    if (screen() === sections.downloads) {
        (sections.downloads as FeedView).refresh();
    }
});

/** Preloads the focused tile's video for a faster start, and shows its preview */
function preloadFocused(): void {
    // (a look that follows the video: the page takes the focused tile's colour once focus rests a moment)
    // (asked when the timer fires, not now: on a cold start the look is switched on after the list is drawn)
    followSoon();
    clearTimeout(preloadTimer);
    clearTimeout(headerTimer);
    clearTimeout(readyTimer);
    clearTimeout(pageTimer);
    clearTimeout(askTimer);
    if (ownPress()) {
        askTimer = setTimeout(askFocused, ASK_MS) as unknown as number;
    }
    readyTimer = setTimeout(readyFocused, READY_REST_MS) as unknown as number;
    pageTimer = setTimeout(pageFocused, PAGE_REST_MS) as unknown as number;
    preloadTimer = setTimeout(preloadRest, PRELOAD_REST_MS) as unknown as number;
}

/** preloadFocused's longer rest came (PRELOAD_REST_MS; named: no function made at every key) */
function preloadRest(): void {
    var p = prefs();
    if (own.busy || tv.busy || document.hidden || own.miniId) {
        return;
    }
    // A channel's Play mix: its preview in the banner after YouTube's delay, the header over it, as YouTube's
    var view = screen();
    var header = view instanceof ChannelView ? view.headerPreview() : null;
    if (header) {
        var channel = view as ChannelView;
        var wanted = header;
        if (p.previews !== 'off' && p.channelBanner === 'video' && !tv.warming) {
            headerTimer = setTimeout(function () {
                if (own.busy || tv.busy || document.hidden || screen() !== channel || !channel.headerPreview()) {
                    return;
                }
                tv.shutDown();
                // (under the page: its header shows on the video; the banner's picture gives way as the player
                // displays the video, its copy of the picture over it, not before)
                preview.show(wanted.id, wanted.frame, p.previews === 'sound' && wanted.sound, { square: true, under: true,
                    began: function () { underPage(channel, true); }, done: function () { underPage(channel, false); } });
            }, Math.max(0, wanted.delay - PRELOAD_REST_MS)) as unknown as number;
        }
        return;
    }
    var tile = focusedTile();
    readyForFilms(tile);
    // A channel's sub page button (Videos, Shorts, ...): that page, as a page tile's
    var sub = view instanceof ChannelView ? view.focusedPage() : null;
    if (sub) {
        pageReady(sub);
        return;
    }
    // A playlist's preview plays in its frame as its own setting says (not in the tile), its details asked for (not
    // while the screen's pictures are still loading)
    var list = listScreen();
    var frame = list && list.frame;
    var previews = frame ? !!frame.preview() : p.previews !== 'off';
    var waiting = tv.warming || picturesWaiting();
    if (frame && !waiting) {
        frame.details();
    }
    var video = waiting || !p.preload && !previews ? null : tile;
    if (!video || video.page || video.movie) {
        if (video && video.page) {
            pageReady(video.page, knownOf(video));
        }
        return;
    }
    if (p.preload) {
        readyFocused(true);
        if (!own.readyFor(video.id)) {
            preloadTile(video, previews || own.leftId === video.id);
        }
    }
    // A preview, not of the video just closed (OK resumes it), nor of the one a playlist's frame plays on
    var box = focusedFrame();
    if (list && own.leftId !== video.id && !preview.playing(video.id)) {
        showOnStage(list, video.id);
    } else if (!list && previews && box && own.leftId !== video.id) {
        // Release YouTube's app kept for films: the preview needs the decoder
        tv.shutDown();
        preview.show(video.id, box, p.previews === 'sound');
    }
}

/** The tile the app opened on, once its first screen rests: its video's streams, the heads of its start and its
 * channel's picture asked as for a tile a key came to rest on (preloadVideo), so an OK there, the first of the run,
 * does not begin by asking them. Until now nothing was asked before the first key: on the TV, 2026-11-30, the app
 * opened and left alone for 10 s, OK on the first tile took 3.6 s to the picture by the account's streams, 2.7 s of
 * it their first request of a run (YouTube's page, its player script and the request itself). One YouTube request
 * and two small ones to the video's server a start of the app, with Settings › Videos start sooner. Nothing is put
 * into a pipeline (a Media Source that stands has the TV collect twice every few seconds: idleSoon) and no preview
 * shows: nothing plays by itself as the app opens */
function firstAhead(): void {
    var tile = focusedTile();
    if (!tile || tile.page || tile.movie || !prefs().preload || own.busy || tv.busy || tv.warming || document.hidden) {
        return;
    }
    preloadTile(tile);
}

/** A tile's video loaded ahead (player/preload.ts): a Mix tile's first song's details asked with the mix named, as its
 * start asks them, not once without it at the rest and again at the start */
function preloadTile(video: Video, loads?: boolean): void {
    restOn(video.id, video.mix || '');
    preloadVideo(video.id, aheadAt(video), video.channel, false, false, loads);
}

/** A press of its own onto a tile: what OK there needs asked for now (kept: a later rest, the build and the start find
 * it there or on its way); nothing drawn or built. A video's streams, a page's rows (a channel's page as the channel's
 * own keeper keeps it); not a film (YouTube's player), a live stream (its preload fetches its newest segments), nor
 * History (each showing of it asks YouTube) */
function askFocused(): void {
    var tile = focusedTile();
    if (!tile || !prefs().preload || own.busy || tv.busy || tv.warming || document.hidden) {
        return;
    }
    var page = tile.page;
    if (page) {
        // (a screen that opens its tiles' pages its own way, Subscriptions' grid: asked there, as pageFocused leaves it;
        // pageAhead asks only for a page that is kept)
        if (!screen().opensOwn) {
            pageAhead(page);
        }
    } else if (!tile.movie && !tile.live && !tv.ready && !own.readyFor(tile.id) && own.leftId !== tile.id) {
        firstStreams(tile.id, aheadAt(tile)).then(null, function () { return undefined; });
    }
}

/** The focus has rested PAGE_REST_MS: the focused page tile's page, or the page of the channel button in focus (Videos,
 * Live, ...), is fetched and built ahead, or the tiles of the tab in focus fetched, so an OK soon after finds them on
 * their way or ready */
function pageFocused(): void {
    var tile = focusedTile();
    var view = screen();
    if (!prefs().preload || own.busy || tv.busy || tv.warming || document.hidden) {
        return;
    }
    var tab = view instanceof FeedView ? view.focusedTab() : '';
    if (tab) {
        tabAhead(tab);
        return;
    }
    var page = tile && tile.page || (view instanceof ChannelView ? view.focusedPage() : null);
    if (!page || !isChannel(page) && !keepable(page) || view.opensOwn || builtAs(page)) {
        return;
    }
    pageReady(page, tile ? knownOf(tile) : undefined);
}

/** The focused video tile's video loaded paused and hidden (own.ready), so OK starts it at once: after READY_REST_MS of
 * rest (preloadFocused's timer, which passes nothing: not late), or once the longer rest's preload comes (late: the
 * screen's pictures were still coming). A closed video kept to
 * resume goes for it (not for its own tile: OK resumes it there). Not a live stream (its preload fetches its newest
 * segments), nor while YouTube's player holds the decoder for films, nor before a silent preview on webOS 1-2, which
 * lets it go again (own-player.ts peekStart: the picture alone), but as OK goes down (pressed) */
function readyFocused(late?: boolean, pressed?: boolean): void {
    var video = focusedTile();
    // (the screen's pictures checked last: it measures them, before a title is written; the late call comes once
    // preloadFocused found them in)
    var stays = !prefs().preload || !video || video.page || video.movie || video.live || own.busy || tv.busy || tv.warming || tv.ready ||
        document.hidden || own.readyFor(video.id) || own.leftId === video.id || !pressed && oldEngine() && silentPreview() ||
        !late && picturesWaiting();
    if (!late) {
        titleFocused(video);
    }
    if (stays || !video) {
        return;
    }
    var id = video.id;
    var at = aheadAt(video);
    own.ready(id, at, function () { return firstStreams(id, at); }, function () {
        var now = tileUnder();
        return !!now && now.id === id;
    });
}

/** Settings › Screens › Long titles: the title of tile, the one in focus (null: none), shown whole where it is cut, now
 * that no slide runs, and the last one as it was */
function titleFocused(tile: Video | null): void {
    restTitle(tile && prefs().longTitles ? focusedPart('.bd-tile-title') : null, prefs().longTitles === 'unfold');
}

/** Whether the focused tile's preview will be without sound: Settings' Previews, a playlist's frame by its own */
function silentPreview(): boolean {
    var list = listScreen();
    var frame = list && list.frame;
    var how = frame && frame.preview();
    return frame ? !!how && !how.sound : prefs().previews === 'muted';
}

/** YouTube's app is started and the film preloaded while focus rests on a film tile (only it plays films; from cold,
 * playback takes ~13 s after OK). Released after FILMS_LEFT_MS off films (idle, it holds ~60 MB) or when the app's
 * player plays. Settings: Videos start sooner */
function readyForFilms(tile: Video | null, ahead?: boolean): void {
    var p = prefs();
    clearTimeout(filmTimer);
    if (tv.busy || own.busy || document.hidden) {
        return;
    }
    if (tile && tile.movie && p.preload) {
        tv.start(true);
        if (ahead !== false) {
            tv.preload(tile.id);
        }
    } else if (tv.warming || tv.ready) {
        filmTimer = setTimeout(function () {
            // Still starting: check again later; a film focused again (or under a question): keep it
            var now = tileUnder();
            if (tv.warming) {
                readyForFilms(now);
            } else if (!(now && now.movie)) {
                tv.shutDown();
            }
        }, FILMS_LEFT_MS) as unknown as number;
    }
}

/** The focused tile's video or page (null: none, or the rail, tile menu, a question or a player has the keys: no
 * preview starts under a question, whose layer the player's would cover) */
function focusedTile(): Video | null {
    return asking() ? null : tileUnder();
}

/** The focused tile's video or page as focusedTile, also under an open question: what was loaded ahead for it stays
 * while the question is open (it had been let go a second after a question came, as no longer focused) */
function tileUnder(): Video | null {
    var view = screen();
    return !menuFocused && !tileMenu.shown && !own.busy && !tv.busy && view.focusedVideo ? view.focusedVideo() : null;
}

/** Whether a question or the shortcut prompt is open over the screen */
function asking(): boolean {
    return question.shown || !!(promptMade && promptMade.shown);
}

/** The video tile in focus where holding OK means something (its menu), or null */
function holdTile(): Video | null {
    var video = focusedTile();
    return video && !video.page ? video : null;
}

/** Whether OK held means something to the screen for what it has focused (Settings: a custom logo's tile) */
function screenHolds(): boolean {
    var s = screen();
    return !asking() && !menuFocused && !own.busy && !tv.busy && !tileMenu.shown && !!s.holds && s.holds();
}

/** Pages over a section (History, a playlist, a channel) have no rail, as a page made for the preview behind Settings
 * has none (pageBehind) */
function drawPageClass(): void {
    drawRootClass('by-app--page', (pages.length > 0 || !!(behind && behind.page)) && !menuFocused && metrics().ways.pagesOverAll);
}

/** One of the app's classes that updateMenu draws after every key, written only where it changed (no string made at a
 * key otherwise; the first write of each goes to toggleClass, which reads the element); every writer of these goes
 * through here, so what is kept is what #app has */
function drawRootClass(name: string, on: boolean): void {
    if (rootClasses[name] !== on) {
        rootClasses[name] = on;
        toggleClass(root, name, on);
    }
}

/** The sidebar's fit waits for the screen's rest (fitUnfitted) */
var fitWaits = false;

/** The sidebar fitted once it is there and the screen rests, where it was not laid out as it was to be fitted (the app
 * opened straight on a video, or on a screen without the sidebar) */
function fitUnfitted(): void {
    if (menu.unfitted && !fitWaits && !rootClasses['by-app--page'] && !rootClasses['by-app--search']) {
        fitWaits = true;
        whenScreenRests(function () {
            fitWaits = false;
            menu.fit();
        }, true);
    }
}

/** After every key: only one of rail and screen shows focus */
function updateMenu(): void {
    var view = screen();
    menu.setFocused(menuFocused);
    // As YouTube: the open rail pushes the screen right; Search has a back arrow instead of the rail
    drawRootClass('by-app--rail', menuFocused);
    drawRootClass('by-app--search', current === 'search' && !menuFocused);
    drawPageClass();
    fitUnfitted();
    drawBare();
    // (Home's own look is on while Home or a topic screen with Home's top bar (the pills) is what shows)
    homeScreen(!!sections[current] && !!sections[current].hasBar && !pages.length && !own.shown);
    if (view.setFocused) {
        view.setFocused(!menuFocused);
    }
    // In the rail: its neighbours stand by once the focus has rested a moment. Out of it: those standing by for it
    // are let go soon (a page's covered screen keeps its own, longer time)
    clearTimeout(neighboursTimer);
    if (menuFocused) {
        clearTimeout(standTimer);
        var now = Date.now();
        if (!wasInRail) {
            railOpenedAt = now;
        }
        neighboursTimer = setTimeout(neighboursBy, Math.max(NEIGHBOURS_MS, railOpenedAt + RAIL_OPEN_MS - now)) as unknown as number;
    } else if (wasInRail) {
        letGo(STAND_MS);
    }
    wasInRail = menuFocused;
}
/** The rail had the focus at the last updateMenu */
var wasInRail = false;

/** Every screen and page (shown or not) */
function allScreens(): Screen[] {
    var views: Screen[] = [];
    for (var s in sections) {
        views.push(sections[s]);
    }
    // (also the pages over a section made anew later: sectionFresh drops one beside the rail's focus, its pages kept)
    for (var p in pagesOf) {
        views = views.concat(pagesOf[p]);
    }
    return views;
}

/** A tile menu's Hide rows named this: the name joins Settings › Filters › Hidden rows, the row goes from Home at
 * once */
function hideRow(name: string): void {
    var names = prefs().hiddenRows;
    if (names.indexOf(name) < 0) {
        setPref('hiddenRows', names.concat([name]));
    }
    toast(tr('Rows named "{1}" are hidden on Home (Settings › Filters)', name), 'check');
    var home = sections.home as FeedView | undefined;
    if (home) {
        home.refilter();
    }
}

/** A tile menu's Hide videos from: the channel joins Settings › Filters › Hidden channels, its tiles go from the screen
 * in front at once (where it hides them: on screen) */
function hideChannel(name: string, on: Screen, screen: FilterScreen | ''): void {
    var names = prefs().hiddenChannels;
    if (names.indexOf(name) < 0) {
        setPref('hiddenChannels', names.concat([name]));
    }
    var here = hidesChannels(screen);
    // (offered where many channels show: not hidden here, it is Subscriptions by its setting)
    toast(here ? tr('Videos from {1} are hidden (Settings › Filters)', name) :
        tr('Videos from {1} are hidden, though not in Subscriptions (Settings › Filters)', name), 'check');
    if (here && on.refilter) {
        on.refilter();
    }
}

/** A tile menu's AiSList line (Settings › Add-ons › AiSList on, the tile's channel known): a channel counted as made
 * with AI is always shown from then on (Settings' Always shown), another one is marked as an AI channel (Your AI
 * channels: as AiSList's blocklist) and, unless the viewer turned that off, reported to AiSList's reviewers once the
 * frame without the menu is drawn (api/aislist.ts reportAi; a toast says whether it went); the screen in front drawn
 * again through it */
function aiItem(video: Video, on: Screen): { name: string; listed: boolean; act: () => void } | undefined {
    var p = prefs();
    var name = channelOf(video);
    if (!name || !p.aiList && !p.aiMaybe) {
        return undefined;
    }
    var listed = !!aiWhy('', name, '');
    if (!listed && !p.aiList) {
        return undefined;
    }
    return { name: name, listed: listed, act: function () {
        setAiChannel(name, !listed);
        toast(listed ? tr('Videos from {1} are always shown (Settings › Add-ons › AiSList)', name) :
            tr('{1} is marked as an AI channel (Settings › Add-ons › AiSList)', name), 'check');
        if (on.refilter) {
            on.refilter();
        }
        if (!listed) {
            afterFrame(function () {
                reportAi(video.id, function () { return channelHandle(video, name); }).then(function (r) {
                    if (r === 'sent') {
                        toast(tr('{1} is marked as an AI channel and sent to AiSList for review', name), 'check');
                    } else if (r === 'failed') {
                        toast(tr('AiSList did not get {1}: it stays your own AI channel', name), undefined, PROBLEM);
                    }
                });
            });
        }
    } };
}

/** The sidebar's own entries (Add to sidebar, from a tile's menu), each opening its playlist's or channel's page */
function pinItems(): RailItem[] {
    return prefs().railPins.map(function (pin) {
        return { id: 'pin:' + pin.browseId, label: pin.title, icon: pin.browseId.indexOf('VL') === 0 ? 'playlist' : 'person',
            opens: function () { openPage({ browseId: pin.browseId }); } };
    });
}

/** A menu's line adding page (a playlist's or a channel's, named title) to the sidebar, or removing it from there
 * (null: neither a playlist nor a channel) */
function pinLine(page: Page | null, title: string): PanelLine | null {
    var id = page && !page.params ? page.browseId : '';
    var list = id.indexOf('VL') === 0;
    if (!title || !list && id.indexOf('UC') !== 0) {
        return null;
    }
    var pins = prefs().railPins;
    var had = pins.some(function (p) { return p.browseId === id; });
    return { label: had ? tr('Remove from the sidebar') : list ? tr('Add playlist to the sidebar') : tr('Add channel to the sidebar'),
        action: function () {
            setPref('railPins', had ? pins.filter(function (p) { return p.browseId !== id; }) : pins.concat([{ browseId: id, title: title }]));
            menu.setPins(pinItems());
            toast(had ? tr('Removed from the sidebar') : tr('Added to the sidebar'), 'check');
        } };
}

function route(code: number): boolean {
    // (OK held on a question's button presses it: the pointer's long press too)
    if (question.onKey(code === KEY.HOLD ? KEY.OK : code)) {
        return true;
    }
    // Setting a shortcut takes every key, the remote's spare ones too
    if (promptMade && promptMade.onKey(code)) {
        return true;
    }
    // OK held on a video tile opens its menu; elsewhere it acts as OK
    if (code === KEY.HOLD) {
        var video = holdTile();
        if (video) {
            // A video removed (from History, recommendations, a playlist) goes at once from the screen the menu was
            // opened on (others catch up on their next refresh); YouTube refusing it reloads that screen
            var opened = screen();
            // (on Home, a tile in a named row: its rows hidden by that name)
            var row = opened === sections.home ? (opened as FeedView).focusedRowTitle() : '';
            // (where many channels' tiles show: its channel hidden)
            var where = opened.filteredAs ? opened.filteredAs() : '';
            var from = manyChannels(where) ? channelOf(video) : '';
            // (the held tile's row from it on, as 1.x: OK held queues a search's results in the player's side list)
            var tile = video;
            var rest = (opened.focusedRow ? opened.focusedRow() : []).filter(function (v) { return !v.page && !v.movie; });
            rest = rest.slice(Math.max(0, rest.map(function (v) { return v.id; }).indexOf(tile.id)));
            var playAll = rest.length > 1 && rest[0].id === tile.id ? function () {
                play(copied(tile, { list: rest.map(function (v) { return v.id; }),
                    playlist: { title: tr('Queue'), count: rest.length, videos: rest, id: '' } }));
            } : undefined;
            openTileMenu(tileMenu, video, { play: play, open: openPage, playAll: playAll, pin: function (page) { return pinLine(page, tile.channel || channelOf(tile)); }, hideRow: row ? { name: row, hide: function () { hideRow(row); } } : undefined,
                hideChannel: from ? { name: from, hide: function () { hideChannel(from, opened, where); } } : undefined, aiChannel: aiItem(video, opened), removed: function (v) {
                if (opened.removeVideo) {
                    opened.removeVideo(v.id);
                }
            }, kept: function () {
                if (opened.reload) {
                    opened.reload();
                }
            } });
            return true;
        }
        // ... on a playlist's or a channel's tile, or on one's own entry in the sidebar: Add to sidebar, Remove from there
        if (menu.editingNow && menu.editHold()) {
            return true;
        }
        var paged = focusedTile();
        var pinned = menuFocused && !menu.editingNow && menu.focusedId.indexOf('pin:') === 0 ? prefs().railPins.filter(function (p) { return 'pin:' + p.browseId === menu.focusedId; })[0] : null;
        var line = paged && paged.page ? pinLine(paged.page, paged.title) : pinned ? pinLine({ browseId: pinned.browseId }, pinned.title) : null;
        if (line) {
            tileMenu.open(paged ? paged.title : pinned!.title, [line]);
            return true;
        }
        // ... or on something of the screen's own (Settings: a custom logo's tile, to remove it)
        var held = screen();
        if (screenHolds() && held.onHold && held.onHold()) {
            return true;
        }
        code = KEY.OK;
    }
    if (tileMenu.shown) {
        tileMenu.onKey(code);
        return true;
    }
    // A shortcut where it works (Settings › Shortcuts): in the app's player, else on the screens (none in YouTube's)
    if (!tv.busy && runShortcut(code)) {
        return true;
    }
    // The remote's voice key (Android TV), from a video too: it closes, as with a go-to shortcut
    if (code === KEY.VOICE && !tv.busy) {
        leaveFor(voiceSearch, '');
        return true;
    }
    // While a video shows, its player gets the keys; while YouTube's player is still starting, Back cancels it
    if (own.busy) {
        return own.onKey(code);
    }
    if (tv.busy) {
        // Shown: YouTube's player gets the key; Back closes it (as before: its page may not take a made-up Back)
        if (code === KEY.BACK) {
            tv.stop();
        } else if (tv.shown) {
            tv.key(code);
        }
        return true;
    }
    if (menuFocused) {
        if (menu.onKey(code)) {
            return true;
        }
        // Back in the rail: to the start page, and from there out of the app
        if (code === KEY.BACK) {
            var start = startPage();
            if (current !== start || pages.length) {
                sectionItself(start);
            } else {
                saveKept();
                exitApp();
            }
            return true;
        }
        return false;
    }
    var view = screen();
    if (code === KEY.OK && view.retry && view.retry()) {
        return true;
    }
    if (view.onKey(code)) {
        return true;
    }
    if (code === KEY.BACK && pages.length) {
        closePage();
        return true;
    }
    // Search has no rail (as in YouTube): Back returns to where it was opened from
    if (code === KEY.BACK && current === 'search') {
        leaveSearch();
        return true;
    }
    // In a theme where pages hide the rail, Left does not open it (Back closes the page)
    if (code === KEY.LEFT && pages.length && metrics().ways.pagesOverAll) {
        return true;
    }
    // Left at a screen's left edge, or Back, focuses the rail
    if (code === KEY.LEFT || code === KEY.BACK) {
        menuFocused = true;
        return true;
    }
    return false;
}

/** The shortcut on code where it works now (api/shortcuts.ts): in the app's player, else on the screens; none while
 * something is open over them (it keeps every key: a panel, Live chat settings, a page of Settings' own) or the screen
 * keeps the key (Search's keyboard its numbers), but for the player's two that run over what is open
 * (api/shortcuts.ts runsOver); false: none */
function runShortcut(code: number): boolean {
    // (none while the sidebar is being edited: its keys are its own)
    if (menu.editingNow) {
        return false;
    }
    var inPlayer = own.busy;
    var view = screen();
    var s = bindable(code) ? shortcutAt(code, inPlayer ? PLAYER : SCREENS) : null;
    var taken = inPlayer ? !!own.layer() && !(s && runsOver(s.action, own.commentsOpen)) :
        !!(view.layer && view.layer()) || !!view.ownKeys && view.ownKeys(code);
    if (!s || taken) {
        return false;
    }
    if (!inPlayer || !own.act(s.action)) {
        goTo(s);
    }
    return true;
}

/** History, Watch later and Liked videos: their pages */
var YOUR_PAGES: { [action: string]: string } = { history: 'FEhistory', watchLater: 'VLWL', liked: 'VLLL' };

/** A go-to shortcut: Screen off and Subscribe (in the player too, the video playing on), a video played (the last one,
 * a channel's newest, a playlist), or a screen of the rail, a page (History, Watch later, Liked videos, a channel's, a
 * playlist's, a channel's videos), "Who's watching?": from the player the video closes first, as with Back */
function goTo(s: Shortcut): void {
    var parts = s.action.split(':');
    var way = parts[1];
    var t = s.target;
    var page = YOUR_PAGES[s.action];
    var videos = t ? t.videos || t.channel : null;
    if (s.action === 'screenOff') {
        screenOff();
    } else if (s.action === 'subscribe') {
        subscribeShortcut();
    } else if (s.action === 'resume') {
        playLast();
    } else if (s.action === 'refresh') {
        refreshScreen();
    } else if (s.action === 'filters') {
        switchFilters();
    } else if (s.action === 'shorts') {
        switchShorts();
    } else if (page) {
        leaveFor(function () { openPage({ browseId: page }); }, s.action);
    } else if (parts[0] === 'section') {
        leaveFor(function () { switchSection(way); }, '');
    } else if (s.action === 'voice') {
        leaveFor(voiceSearch, '');
    } else if (s.action === 'accounts') {
        leaveFor(openAccounts, '');
    } else if (parts[0] === 'playlist') {
        if (way === 'open') {
            leaveFor(function () { openPage({ browseId: 'VL' + parts[2] }); }, s.action);
        } else {
            playPlaylist(parts[2], way === 'shuffle');
        }
    } else if (t && videos) {
        if (way === 'page' && t.channel) {
            leaveFor(function () { openPage(t!.channel as Page); }, s.action);
        } else if (way === 'newest') {
            playNewest(videos);
        } else {
            leaveFor(function () { openVideos(t!.title, videos as Page); }, s.action);
        }
    }
}

/** The Refresh shortcut: the screen in front (Home, Subscriptions, Library, a page of videos, a channel) fetched anew
 * from YouTube, said in a toast (a screen with nothing of YouTube's to fetch, as Settings or Search: said so) */
function refreshScreen(): void {
    var view = screen();
    if (!view.refresh) {
        toast(tr('Nothing to refresh here'));
    } else if (view.refresh()) {
        toast(tr('Refreshing…'));
    }
}

/** The Filters on/off shortcut: Settings › Filters all off for the run, or on again, said in a toast; the screen in
 * front drawn again through them at once (the others as they show next: views/videos.ts) */
function switchFilters(): void {
    toast(toggleFilters() ? tr('Filters on') : tr('Filters off until the app starts again'));
    var view = screen();
    if (view.refilter) {
        view.refilter();
    }
}

/** The Shorts on/off shortcut: Settings › Filters › Shorts hidden, or shown again as chosen last, said in a toast; the
 * screen in front drawn again through the filters at once (the others as they show next) */
function switchShorts(): void {
    toast(toggleShorts() ? tr('Shorts shown') : tr('Shorts hidden'));
    var view = screen();
    if (view.refilter) {
        view.refilter();
    }
}

/** Closes the video playing as Back does (kept to resume; not handed to a playlist's frame, the page goes over it),
 * then open() a screen or page with the focus on it. A page (page: its key) opened from the video brings it back on
 * Back; one already on top is not opened again */
var leaving = false;
var shortcutPage: { view: Screen; key: string } | null = null;
function leaveFor(open: () => void, page: string): void {
    var from = '';
    if (own.busy) {
        leaving = true;
        own.leave();
        leaving = false;
        from = own.leftId;
    }
    leaveMenu();
    var top = pages[pages.length - 1];
    if (!page || !shortcutPage || shortcutPage.view !== top || shortcutPage.key !== page) {
        open();
    }
    if (page) {
        shortcutPage = { view: pages[pages.length - 1], key: page };
        if (from) {
            fromPlayer = { view: shortcutPage.view, id: from };
        }
    }
    updateMenu();
}

/** A request for a page failed: said in a toast */
function loadFailed(e: unknown): void {
    dropped('page', 'a page did not load', e, 'err');
    toast(tr('Could not load this page. Try again.'), undefined, PROBLEM);
}

/** The Subscribe shortcut: in the player the video's channel (its details, asked for if not known yet), on the screens
 * the focused video's channel (its details: one request, none if known) or the focused channel */
function subscribeShortcut(): void {
    var flip = function (info: { subscribe: Subscribe | null }, channel: string): void {
        if (info.subscribe) {
            flipSubscription(info.subscribe, channel);
        } else {
            toast(tr('Not possible on this video'), 'info');
        }
    };
    if (own.busy) {
        var details = own.details();
        if (details) {
            flip(details, details.channel);
        } else {
            toast(tr('One moment: the video\'s details are on their way'), 'info');
        }
        return;
    }
    var view = screen();
    var tile = !menuFocused && view.focusedVideo ? view.focusedVideo() : null;
    if (tile && tile.page && isChannel(tile.page)) {
        keptChannel(tile.page).then(function (c) { flip(c, c.title); }, loadFailed);
    } else if (tile && !tile.page) {
        watchInfo(tile.id).then(function (info) { flip(info, info.channel); }, loadFailed);
    } else {
        toast(tr('Rest on a video or a channel first'), 'info');
    }
}

/** The video closed last, where it stopped: each account's own (api/prefs.ts ownKey), kept across starts by
 * own.onClosed */
var LAST_KEY = 'youtube.lastVideo';

/** What a card or a row's name on the TV's home screen opened the app with (Android: api/home-cards.ts,
 * api/home-rows.ts), taken from the shell once: ['watch', the video's id,
 * where it plays from (s)], ['page', the row's key], or null (none, or a shell without them) */
function homeLink(): string[] | null {
    var shell = android();
    var link = (shell && shell.homeLink ? shell.homeLink() : '').split(' ');
    return link[1] && (link[0] === 'watch' || link[0] === 'page') ? link : null;
}

/** A card or a row's name on the TV's home screen opened with the app running, over whatever shows: a card's video
 * played from where it stopped, as a phone's cast plays one; a row's own section or page opened */
function openHomeLink(): void {
    var link = homeLink();
    if (link && link[0] === 'watch') {
        playHomeCard(link);
    } else if (link) {
        screenWake();
        fromOutside();
        openHomeRow(link[1]);
    }
}

function playHomeCard(link: string[]): void {
    var card = cardOf(link[1]);
    screenWake();
    fromOutside();
    tv.stop();
    own.play(link[1], card ? card.title : '', card ? card.channel : '', +link[2] || 0);
}

/** The section a row of the TV's home screen is, by its key ('': a page's row) */
function rowSection(key: string): string {
    return key === 'subscriptions' || key === 'home' ? key : '';
}

/** A row's own section or page opened, as a shortcut to it does (the video playing closed as Back closes it); a section
 * itself, not a page left open over it */
function openHomeRow(key: string): void {
    var section = rowSection(key);
    if (section) {
        leaveFor(function () { sectionItself(section); }, '');
    } else {
        leaveFor(function () { openPage({ browseId: key }); }, 'row ' + key);
    }
}

/** Plays the video closed last, where it stopped (as it was if closed a moment ago) */
function playLast(): void {
    var video = load<Video>(ownKey(LAST_KEY));
    var now = own.now;
    if (!video) {
        toast(tr('No video to continue yet'), 'info');
    } else if (!now || now.id !== video.id) {
        play(video);
    }
}

/** The newest video on a channel's page of videos (asked anew) */
function playNewest(p: Page): void {
    page(p).then(function (rows) {
        var video = allVideos(rows.shelves).filter(function (v) { return !v.page; })[0];
        if (video) {
            play(video);
        } else {
            toast(tr('No videos from {1} yet.', rows.title), 'info');
        }
    }, loadFailed);
}

/** Plays playlist id from its first video, or shuffled: its first part's videos, as its page's Play all would */
function playPlaylist(id: string, shuffled: boolean): void {
    keptPage({ browseId: 'VL' + id }).then(function (rows) {
        var videos = allVideos(rows.shelves).filter(function (v) { return !v.page && !v.movie; });
        if (!videos.length) {
            toast(tr('Nothing here yet.'), 'info');
            return;
        }
        playList(videos, (shuffled ? shuffle(videos) : videos).map(function (v) { return v.id; }), false,
            { title: rows.title, count: rows.side && rows.side.count || 0, videos: videos, id: rows.playlistId || id });
    }, loadFailed);
}

/** A channel's or a playlist's Shortcut button: what its button does (the button each has already under it), then
 * the button (views/shortcuts.ts) */
function askShortcut(kind: string, id: string, target: ShortcutTarget): void {
    var lines = wayLines(kind, id, target, shortcutPrompt());
    // (Android TV: its videos as a row of the TV's home screen, or that row taken away: api/home-rows.ts)
    var videos = kind === 'channel' ? target.videos : { browseId: 'VL' + id };
    if (hasHomeRows() && videos) {
        var browseId = videos.browseId;
        lines.push({ label: tr('Row on the TV\'s home screen'), chosen: isRow(browseId), action: function () {
            if (isRow(browseId)) {
                removeRow(browseId);
                toast(tr('Its row is gone from the TV\'s home screen.'), 'info');
            } else {
                addRow({ id: id, title: target.title, browseId: browseId }, homeAsk);
                toast(tr('Its videos are a row on the TV\'s home screen.'), 'info');
            }
        } });
    }
    tileMenu.open(tr('Shortcut'), lines, -1);
}

/** A visible screen that failed to load tries again by itself, as YouTube's app does, but not for ever: after
 * RETRY_MS, then each time twice as long after the try before (RETRY_MAX_MS at most), RETRIES times in all (some 40
 * minutes). A key, the network coming back or another screen begin anew; the network coming back tries at once.
 * Nothing runs while nothing failed: the screens tell of a failure (views/videos.ts onFailed), and a timer waits for
 * the next try only while one is to come */
var RETRY_MS = 20000;
var RETRY_MAX_MS = 10 * 60000;
var RETRIES = 8;
var retries = new Retries(RETRY_MS, RETRY_MAX_MS, RETRIES);
var retriedView: View | null = null;
var retryTimer = 0;
/** When retryTimer runs (0: none waits) */
var retryAt = 0;
/** The tries stopped with the screen maybe still failed (out of sight, or all made): the app back in front or a key
 * looks again */
var retryParked = false;
function retryShown(now?: boolean): void {
    clearTimeout(retryTimer);
    retryTimer = retryAt = 0;
    var view = screen();
    if (document.hidden) {
        retryParked = true;
        return;
    }
    // (another screen: it tells of its failure when shown again)
    if (!view.retry) {
        return;
    }
    if (view !== retriedView || now) {
        retriedView = view;
        retries.anew();
    }
    var at = Date.now();
    if (now || retries.due(at)) {
        if (view.retry(true)) {
            retries.tried(at);
        } else {
            // (nothing failed, or no longer: the next failure counts from its own start)
            retries.anew();
            return;
        }
    }
    var wait = retries.wait(at);
    if (wait < 0) {
        retryParked = true;
    } else {
        retryIn(wait, false);
    }
}
/** retryShown in ms (fresh: its tries begin anew, the first made then) */
function retryIn(ms: number, fresh: boolean): void {
    clearTimeout(retryTimer);
    retryAt = Date.now() + ms;
    retryFresh = fresh;
    retryTimer = setTimeout(function () { retryShown(fresh); }, ms) as unknown as number;
}
/** Whether the try retryTimer waits for begins anew */
var retryFresh = false;
/** The shown screen is looked at again within RETRY_MS, not at once (a failed screen shown again, a key, the app back
 * in front); a try waiting longer comes then instead, and one sooner stays when it is (fresh: the tries begin anew, as a
 * key or another screen does: the try waiting is made one that does, so that a key just before it does not put it off
 * by RETRY_MS, nor keys every few seconds for ever; a key while it is one already changes nothing) */
function retrySoon(fresh: boolean): void {
    retryParked = false;
    var left = retryTimer ? retryAt - Date.now() : RETRY_MS;
    if (!retryTimer || left > RETRY_MS || fresh && !retryFresh) {
        retryIn(Math.max(0, Math.min(left, RETRY_MS)), fresh);
    }
}
onFailed(function (justFailed) {
    if (justFailed) {
        retryShown();
    } else {
        retrySoon(true);
    }
});
window.addEventListener('online', function () { retryShown(true); });
document.addEventListener('keydown', function () {
    retries.anew();
    // (only while a failed screen waits for its next try)
    if (retryParked || retryTimer) {
        retrySoon(true);
    }
}, true);

function tickClock(): void {
    clearTimeout(clockTimer);
    if (document.hidden) {
        return;
    }
    drawClock();
    // Also each minute: expired replies are let go (no cache holds them through a long video)
    pruneKept();
    clockTimer = setTimeout(tickClock, 60000 - Date.now() % 60000 + 50) as unknown as number;
}

/** The clocks at the device's own time of day (in 12 or 24 hours: Settings › Screens › Time format, core/time.ts
 * twelveHour): the screens' in its style (Settings › Screens › Clock; off: out of sight) or the one the focus is on
 * there (clockTried), the one over a video in the same, the normal one where the screens' is off (ui/clock.ts
 * shownStyle) */
function drawClock(): void {
    var now = new Date();
    drawCorner(now);
    own.setClock(shownStyle(prefs().clock), now.getHours(), now.getMinutes());
}

/** The screens' clock alone, at now, in the style tried or set (the one over a video takes no style tried) */
function drawCorner(now: Date): void {
    menu.setClock(clockTried || prefs().clock, now.getHours(), now.getMinutes());
}

/** The screens' clock with the style the focus is on in Settings (tryClock) */
function drawTried(): void {
    drawCorner(new Date());
}

/** Settings › Screens › Clock: the style the focus is on drawn on the screens' clock (nothing stored), after the key's
 * own frame: the key moves the focus, the clock's parts are built once that shows. null: the one set again, as the
 * focus leaves the choices or one is chosen: both clocks then, so a style just chosen is the one over a video too
 * at once, not at the next minute beside its frames */
function tryClock(style: string | null): void {
    clockTried = style;
    // (in sight while a style is tried, also where Settings › Screens › Auto-hide hides it: as with the menus, one class
    // as the focus comes onto the choices and leaves them)
    menu.clockWith(style !== null);
    afterFrame(style === null ? drawClock : drawTried);
}

/** A video's picture shows over the screen: its fresh rows waiting are swapped in under it, and its old ones refetched,
 * now, not in the video's start (they swap in while it plays) */
function renewRows(): void {
    var view = screen();
    if (view.putFresh) {
        view.putFresh();
    }
    renewScreen();
}

/** Refreshes the screen's rows if old (swapped in once out of sight) */
function renewScreen(): void {
    var view = screen();
    if (view && view.renewIfOld) {
        view.renewIfOld();
    }
}

document.addEventListener('visibilitychange', function () {
    tickClock();
    if (document.hidden) {
        preview.stop();
        saveKept();
        // (Android TV: the home screen's rows older than some hours asked anew, one request each: api/home-rows.ts)
        rowsDue(homeAsk);
        // Out of sight: swap in waiting fresh rows
        var view = screen();
        if (view.putFresh) {
            view.putFresh();
        }
        return;
    }
    // (Android: the HDR its screen shows asked again, where it was asked: another TV, or its HDR switched meanwhile)
    screenAgain();
    // Back in front after a while (e.g. TV off overnight): old rows are asked for now, and drawn as they come unless
    // the viewer has pressed a key by then (nothing was asked for while the app was out of sight)
    var front = screen();
    if (front.renewInFront) {
        front.renewInFront();
    } else {
        renewScreen();
    }
    if (retryParked) {
        retrySoon(false);
    }
});
// The Magic Remote's pointer as YouTube's app takes it (core/pointer.ts), Android's mouse the same
ignorePointer();
initPointer(sendKey, pointerLayer, updateMenu);
fadeInImages();
// A failed image leaves its dark frame instead of the broken-image icon
document.addEventListener('error', function (e) {
    var el = e.target as HTMLElement;
    if (el.tagName === 'IMG') {
        toggleClass(el, 'bd-fade--in', false);
    }
}, true);
initKeys();
// (on Android: the shell passes the buttons that have a shortcut, of those it has no code of the remote's for; told where
// any has)
passShortcutKeys();
// OK acts on release; held down, it opens a video tile's menu (as YouTube's TV app)
setHoldOk(true);
/** The tile picture shown pressed while OK is down on it, and the focus ring's edge around it */
var pressedFrame: HTMLElement | null = null;
var pressedRing: HTMLElement | null = null;

/** OK going down on a video tile (its release starts it, a hold opens its menu): it looks pressed at once (not under its
 * preview), and with Videos start sooner its streams are asked now and its video loaded ahead (readyFocused), so the
 * start at the release finds them on their way: the picture moves ~0.2 s sooner after the release (measured on the TV,
 * a key held 115 ms, the streams known: 0.3-0.5 s -> 0.1-0.17 s as a guest) */
/** After IDLE_MS without a key, with no video or preview playing: the kept pipeline let go (own.release). While a
 * Media Source exists the TV's runtime forces two full collections every 5 s (0.17-0.3 s stalls while browsing); its
 * release freezes the app ~0.3-1 s, out of sight here; the next start opens a fresh one. One timer, armed by a key
 * when none is on its way, looked at again for the keys since (no timer while nothing happens after it); armed too
 * where playing stops without a key: a preview after its 90 s or one in a playlist's frame with the next late
 * (own.onPeekStopped), a video closed at its end or from a phone (onClosed). Else the pipeline stood with its
 * collections until the next key (seen on the TV, 2026-12-09: ~250 ms every 5 s at Home for minutes after a preview's
 * 90 s). Something playing when it fires keeps it all (its stop arms it again) */
function idleSoon(): void {
    if (idleTimer) {
        return;
    }
    idleTimer = setTimeout(function idle() {
        var left = IDLE_MS - (Date.now() - lastKeyAt());
        if (left > 0) {
            idleTimer = setTimeout(idle, left) as unknown as number;
            return;
        }
        idleTimer = 0;
        if (!own.busy && !own.previewing && !tv.busy && !document.hidden) {
            own.release();
        }
    }, IDLE_MS) as unknown as number;
}

function pressTile(video: Video): void {
    var frame = focusedFrame();
    if (frame && !preview.playing(video.id)) {
        pressedFrame = frame;
        toggleClass(frame, 'by-tile--pressed', true);
        // (the ring gives with it: the tile's row holds it, ui/tile-row.ts)
        var strip = frame.parentNode && frame.parentNode.parentNode as HTMLElement | null;
        pressedRing = strip ? strip.querySelector('.bd-ring-edge') as HTMLElement | null : null;
        if (pressedRing) {
            toggleClass(pressedRing, 'by-tile--pressed', true);
        }
    }
    if (prefs().preload && !video.movie) {
        startSoon(video.id, aheadAt(video));
        // (and the video itself loaded paused and hidden, as on a tile that rested: the start at the release takes
        // it over, its first requests out for as long as the key was down; a hold's menu leaves it as a rest does.
        // After the frame that shows the tile pressed)
        afterFrame(function () { readyFocused(true, true); });
    }
}

function unpressTile(): void {
    if (pressedFrame) {
        toggleClass(pressedFrame, 'by-tile--pressed', false);
        pressedFrame = null;
    }
    if (pressedRing) {
        toggleClass(pressedRing, 'by-tile--pressed', false);
        pressedRing = null;
    }
}

/** The video whose preview plays in a playlist's frame ('' none) */
function stagePlaying(): string {
    var list = own.busy ? null : listScreen();
    var id = list && list.frame ? list.frame.shown : '';
    return id && preview.playing(id) ? id : '';
}

/** The focused tile's picture box (null: none) */
function focusedFrame(): HTMLElement | null {
    return focusedPart('.bd-tile-frame');
}

/** A part of the focused tile, by its class (null: none) */
function focusedPart(selector: string): HTMLElement | null {
    return screen().el.querySelector('.bd-tile--focused ' + selector) as HTMLElement | null;
}

/** What is open on top, as the keys go (route): a question, a tile menu, the player's panel, the screen's, the logo's
 * menu, the open rail (a click on the screen beside it closes it, into the screen, as YouTube's guide); the pointer's
 * clicks go to it alone (null: nothing open) */
function pointerLayer(): Layer | null {
    var black = screenLayer();
    if (black) {
        return { el: black };
    }
    if (question.shown) {
        return { el: question.el };
    }
    if (promptMade && promptMade.shown) {
        return { el: promptMade.el };
    }
    var view = screen();
    var el = tileMenu.layer() || (own.busy ? own.layer() : view.layer && view.layer() || menu.openMenu);
    if (el) {
        return { el: el };
    }
    return menuFocused && !own.busy ? { el: menu.el, beside: function () { menu.leave(); } } : null;
}

/** Handles a key (remote, or a casting phone's arrows). Stops the preview; for OK only after it acted, so OK on the
 * previewed tile takes the preview over. A playlist's preview plays on while the arrows go to its buttons and back
 * (Settings › Preview on the buttons) */
function pressKey(code: number): boolean {
    keyCame();
    idleSoon();
    // The screen off: a key wakes it (any, or only Screen off's button) and does nothing else (a playlist's stage plays on)
    if (screenKey(code)) {
        return true;
    }
    // A shortcut acting where it is (Screen off, Subscribe), or a key that means nothing here: the screen left as it is, a
    // tile's preview playing on (no preview stopped, no video made ready: it took the preview's place, starting it over)
    if (staysPut(code)) {
        return route(code);
    }
    var mini = own.miniId;
    if (mini && (code === KEY.PLAY || code === KEY.PLAY_PAUSE || code === KEY.STOP)) {
        if (code === KEY.STOP || !own.comeBack(mini)) {
            own.peekStop();
        }
        return true;
    }
    unpressTile();
    var kept = stagePlaying();
    if (code !== KEY.OK && !kept) {
        preview.stop();
    }
    cancelPreload();
    var was = focusedTile();
    // (a question open before or after the key: the screen's focus stays where it was under it, with what was loaded
    // and built for it)
    var asked = asking();
    var handled = route(code);
    // (a playlist's preview plays on for the arrows to its buttons and back, and OK on a button that played nothing:
    // Repeat, Shuffle, Save; Settings › Preview on the buttons)
    var keep = !!kept && (screenIsOff() || prefs().listKeep && stagePlaying() === kept && (code === KEY.OK || code >= KEY.LEFT && code <= KEY.DOWN));
    if (kept && code !== KEY.OK && !keep) {
        preview.stop();
    }
    // A video loaded ahead goes once its tile has lost the focus (a key that moved nothing keeps it, as does its tile
    // drawn again)
    var now = focusedTile();
    var moved = code !== KEY.OK && !asked && !asking();
    if (moved && (now ? now.id : '') !== (was ? was.id : '')) {
        own.unready();
    }
    // (a page built ahead belongs to what had the focus: a tile, or with none focused a channel of Subscriptions' strip)
    if (moved && (!now || !was || now.id !== was.id)) {
        dropBuilt();
    }
    if (code === KEY.OK && !keep) {
        preview.stop();
    }
    updateMenu();
    preloadFocused();
    return handled;
}
setActive({ onKey: pressKey });

/** The key is a shortcut that acts where it is (Screen off, Subscribe / unsubscribe), or on the screens a channel or media
 * key that is none (UNUSED). Of these Stop and Pause end the preview playing or on its way, until a key goes on from
 * there (issue #20; one pressed before the tile has rested ends none: it comes); Play with none playing is such a key:
 * the tile's preview comes as at rest */
function staysPut(code: number): boolean {
    var s = shortcutAt(code, own.busy ? PLAYER : SCREENS);
    if (s || !UNUSED[code] || own.busy || tv.busy || asking()) {
        return !!s && (s.action === 'screenOff' || s.action === 'subscribe');
    }
    if (code === KEY.STOP || code === KEY.PAUSE || code === KEY.PLAY_PAUSE && own.previewing) {
        preview.stop();
        return true;
    }
    return own.previewing || code !== KEY.PLAY && code !== KEY.PLAY_PAUSE;
}

/** The remote's keys that do nothing on the screens but as shortcuts */
var UNUSED: { [code: number]: boolean } = {};
[KEY.CH_UP, KEY.CH_DOWN, KEY.PLAY, KEY.PAUSE, KEY.PLAY_PAUSE, KEY.STOP, KEY.REWIND, KEY.FORWARD, KEY.INFO, KEY.RED, KEY.GREEN, KEY.YELLOW, KEY.BLUE].forEach(function (code) {
    UNUSED[code] = true;
});

// OK where holding it means nothing (all but a video tile's menu and what a screen holds: screenHolds) acts as it
// goes down, not at its release: decided by what has the focus then (ahead of keys.ts, which keeps the hold's press),
// the press's repeats and release dropped
var okTaken = '';
var okAt = 0;
var okRepeated = false;
/** The remote's first repeat of a held key comes ~0.5 s after the press, the next every ~0.12 s: an OK later than
 * this (ms) after the one before is a new press (its release was lost: one press at most is taken for a repeat) */
var OK_FIRST_REPEAT_MS = 800;
var OK_REPEAT_MS = 400;
function okFirst(code: number, isUp: boolean): boolean {
    if (code !== KEY.OK) {
        return false;
    }
    var now = Date.now();
    if (isUp) {
        var mine = okTaken === 'now';
        okTaken = '';
        // (also where keys.ts drops the press: its release after a hold was lost)
        unpressTile();
        return mine;
    }
    // A repeat while held: whoever took the press keeps it (a tile menu opened by the hold must not get the repeats)
    if (okTaken && now - okAt < (okRepeated ? OK_REPEAT_MS : OK_FIRST_REPEAT_MS)) {
        okAt = now;
        okRepeated = true;
        return okTaken === 'now';
    }
    okAt = now;
    okRepeated = false;
    var tile = holdTile();
    // (one's own entry in the sidebar: its menu, or deleted in Edit sidebar)
    if (tile || screenHolds() || menuFocused && !asking() && !own.busy && menu.holdsPin) {
        okTaken = 'hold';
        if (tile) {
            pressTile(tile);
        }
        return false;
    }
    okTaken = 'now';
    pressKey(KEY.OK);
    noteKey(KEY.OK, now);
    return true;
}
['keydown', 'keyup'].forEach(function (type) {
    window.addEventListener(type, function (e: Event) {
        // (a real text field has the keys: core/keys.ts setTyping)
        if (!isTyping() && okFirst((e as KeyboardEvent).keyCode, type === 'keyup')) {
            e.preventDefault();
            e.stopPropagation();
        }
    }, true);
});
// (Android's remote, through keys.ts's meetubeKey: initKeys set it above)
var shell = window as unknown as { meetubeKey: MeeTubeKey };
var shellKey = shell.meetubeKey;
shell.meetubeKey = function (code: number, isUp?: boolean, pressed?: boolean) {
    dimTouched();
    if (!okFirst(code, !!isUp)) {
        shellKey(code, isUp, pressed);
    }
};
document.addEventListener('visibilitychange', function () {
    okTaken = '';
    unpressTile();
    if (document.hidden) {
        own.unready();
    }
});
// Casting from a phone plays in the app's player (cast.ts); the pairing code comes with a launch or relaunch
var cast = new Cast(own, sendKey, castPlay);

/** Plays a cast video in the app's player over whatever shows, bringing the app to the front. A video already handed
 * to YouTube's player stays there (the app's player could not play it, and the phone resends it when told nothing
 * plays) */
function castPlay(id: string, t: number, queue: ListQueue | null): void {
    var w = window as unknown as { PalmSystem?: { activate?: () => void } };
    if (document.hidden && w.PalmSystem && w.PalmSystem.activate) {
        w.PalmSystem.activate();
    }
    if (handedOver === id && tv.video === id) {
        return;
    }
    // The screen off: it stays so (music from a phone), or wakes for the video, as Settings › Casting with the screen
    // off says
    if (prefs().castWakes) {
        screenWake();
    }
    fromOutside();
    // Also when idle, so it forgets a video it would resume
    tv.stop();
    own.play(id, '', '', t, queue);
}

/** A video or a page asked for from outside the app (a phone's cast, the TV's home screen): what is open over the app
 * closed (an open question would take the player's keys unseen), the tile preview stopped */
function fromOutside(): void {
    tileMenu.close();
    question.close();
    if (promptMade) {
        promptMade.close();
    }
    preview.stop();
}
cast.launched(launchParams(null));

/** What a YouTube address names (any form: watch?v=, youtu.be/, /shorts/, /live/, /embed/, vnd.youtube:, a list=), with
 * the time it starts at; null: nothing the app plays */
function linkTarget(text: string): { video: string; list: string; t: number } | null {
    var video = /(?:[?&]v=|youtu\.be\/|\/(?:shorts|live|embed|v)\/|vnd\.youtube(?:\.launch)?:(?:\/\/)?|youtube:\/\/(?:watch\/|play\/)?)([\w-]{11})(?![\w-])/.exec(text);
    var list = /[?&]list=([\w-]+)/.exec(text);
    if (!video && !list) {
        return null;
    }
    // (a time: t=90, t=90s, t=1m30s or start=90)
    var at = /[?&#](?:t|start)=(?:(\d+)h)?(?:(\d+)m)?(\d+)?s?(?![\w])/.exec(text);
    var t = at ? (+(at[1] || 0)) * 3600 + (+(at[2] || 0)) * 60 + (+(at[3] || 0)) : 0;
    return { video: video ? video[1] : '', list: list ? list[1] : '', t: t };
}

/** Opens the YouTube address another app handed to the Android app: a video plays in the player (with its time), a
 * list alone plays as a playlist; the app comes to the front as it is (the shell's Intent) */
function openLink(): void {
    var shell = android();
    var text = shell && shell.link ? shell.link() : '';
    var target = text ? linkTarget(text) : null;
    if (!target) {
        if (text) {
            toast(tr('StreamCloud cannot open this link.'), undefined, PROBLEM);
        }
        return;
    }
    if (target.video) {
        castPlay(target.video, target.t, null);
    } else {
        tileMenu.close();
        question.close();
        preview.stop();
        playPlaylist(target.list, false);
    }
}
(window as unknown as { meetubeLink: () => void }).meetubeLink = openLink;
// A card or a row's name on the TV's home screen opened the app (Android). At its start: a card's video plays at once;
// a row's section is shown in the start page's place, a row's page over the start page, once the app is set up (below:
// before it there is no screen to leave nor to go to). Brought back to the front: the shell calls meetubeHomeLink.
// Another app's video (webOS: launchedLink; Android: openLink) plays as a card's does; not again as the app starts itself anew (restartApp),
// the launch's parameters still those
var startLink = homeLink() || (window.performance.navigation.type === 1 ? null : launchedLink(launchParams(null)));
var startRow = startLink && startLink[0] === 'page' ? startLink[1] : '';
if (startLink && !startRow) {
    playHomeCard(startLink);
}
(window as unknown as { meetubeHomeLink: () => void }).meetubeHomeLink = openHomeLink;
document.addEventListener('webOSRelaunch', function (e) {
    var asked = (e as CustomEvent).detail;
    cast.launched(launchParams(asked));
    // (as this launch has it alone: with none of its own, launchParams gives the ones before)
    var link = launchedLink(asked);
    if (link) {
        playHomeCard(link);
    }
});
// Keep LG's screensaver away while a video plays (not one that stands: paused, given up on, at its end), and while
// the screen is off (Screen off: the sound plays on, or the black is wanted as it is)
function pictureRuns(): boolean {
    return tv.busy || own.running || preview.playsWhole || !!own.miniId || screenIsOff();
}
initScreenSaver(pictureRuns);
// Dim the screen after a wait without a key (Settings › Screen off), when no picture runs
initDim(pictureRuns);
// While a player covers the app, the app is hidden and its pictures released after a while.
// With the app's player, YouTube's app shuts down again after playing what the app's player
// could not (kept while focus is back on a film).
tv.onShown = function (shown) {
    shownOver(shown);
    if (shown) {
        renewRows();
    } else {
        // Do not preload the film just closed again
        readyForFilms(focusedTile(), false);
    }
};
// When the app's player shows, release YouTube's app kept for films (the TV has one video decoder, and memory)
own.onShown = function (shown) {
    if (shown) {
        trialsBack();
    }
    shownOver(shown);
    if (shown) {
        tv.shutDown();
    }
};
own.playlistSettings = playerPlaylists;
own.onPeekStopped = idleSoon;
// A video left, in any way (Android: its card on the TV's home screen, written once the screen under the player is
// drawn, or at once with the app sent away, where no frame comes; elsewhere the player is asked for none)
if (hasHomeCards()) {
    own.onLeftAt = function (left) {
        if (document.hidden) {
            cardsLeft(left);
        } else {
            afterFrame(function () { cardsLeft(left); });
        }
    };
}
own.onClosed = function () {
    idleSoon();
    // Kept for the shortcut that continues it (also after a restart; one that ended: none), stored once the screen is
    // back
    var last = own.lastLeft;
    setTimeout(function () { save(ownKey(LAST_KEY), last); }, 0);
    // Back on a playlist's page: its focus on the video closed (the list may have played on), which plays on in the frame
    // at once from where it was (the closed video kept loaded)
    var list = listScreen();
    var left = own.leftId;
    if (list && left && !leaving) {
        list.focusOn(left);
        if (own.kept(left)) {
            showOnStage(list, left, true);
        }
    } else if (left && !leaving && (miniAsked || prefs().miniPlayer === 'back') && own.kept(left)) {
        showMini(left);
    }
    updateMenu();
};
/** The Mini player button: the video closed as Back closes it, into the mini player */
var miniAsked = false;
own.onMini = function () {
    miniAsked = true;
    own.leave(true);
    miniAsked = false;
};

/** The mini player (Settings › Previews › Mini player): the video closed by its controls' Mini player button (or Back,
 * as the setting says) plays on in the bottom right corner while one browses, with its sound. Play brings it back full screen where it is, Stop closes it, as does another video or
 * preview starting (own-player.ts peekStop: a tile's preview leaves it alone, none starts meanwhile) */
var MINI = { left: 872, top: 480, width: 384, height: 216, right: 1256, bottom: 696 } as ClientRect;
function showMini(id: string): void {
    own.peekKept(id, MINI, true, function () { own.peekStop(); }, { mini: true });
}
// Progress in the app's player shows on the video's tiles on every screen at once (YouTube's rows update only on
// refresh); only when YouTube records it (History on)
own.onWatched = function (id, progress, t) {
    noteWatched(id, progress, t);
    // Deferred until after the player's update; the tiles are hidden under it
    setTimeout(function () {
        allScreens().forEach(function (view) {
            if (view.setProgress) {
                view.setProgress(id, progress);
            }
        });
    }, 0);
};
/** The video the viewer chose to play in YouTube's player after the app's player offered it ('' if none, or once
 * released) */
var handedOver = '';
// Near the end, prefetch the next video (Up next or queue): streams, headers and SponsorBlock segments; first: its
// start's first SABR answer
own.onAhead = function (video, kept, first) {
    if (first) {
        preloadFirst(video.id, video.start || 0, !!video.short);
    } else {
        preloadVideo(video.id, video.start || 0, video.channel, kept, !!video.short);
    }
};
// The Shorts screen left by Back or Left: from the sidebar's entry, or by Left, back to the sidebar (the player's close
// then draws it)
own.onShortsLeft = function (sidebar) {
    if (sidebar || shortsFromRail) {
        menuFocused = true;
    }
};
// (a related Short on the watch page: as a tile's)
own.onShort = playShort;
// YouTube's player takes the TV's video decoder, so the app's player releases what it holds
tv.onStart = function () {
    own.release(true);
};
// The app's player started a video: the covered screen's fresh rows swapped in, its old ones refetched (YouTube's player:
// when it shows)
own.onStarted = function (id, channel) {
    own.afterMoving(ROWS_MS, renewRows);
    // The newest video of a subscribed channel started: the channel's dot in Subscriptions goes
    var subs = sections.subscriptions as SubscriptionsView | undefined;
    if (subs) {
        subs.sawVideo(id, channel);
    }
};
own.onPageAhead = pageAhead;
// A video's comments shown: offered to a phone signed in to the same account, as YouTube's TV app does
own.onComments = function (id) { cast.commentsHandoff(id); };
// A video only YouTube's player may play (paid, members-only, protected), the player closed: asked, never by itself.
// YouTube's player may show ads, so it is the viewer's choice each time
own.onOfferYouTube = function (id, t, reason) {
    if (!tv.runs) {
        toast((reason ? reason + ' ' : '') + tr('StreamCloud cannot play this video, and YouTube\'s player does not run on this TV.'), undefined, PROBLEM);
        return;
    }
    // (a preview the screen started once the player closed, before the reason came: the question is over it)
    preview.stop();
    question.open({
        title: tr('Play it in YouTube\'s player?'),
        subtitle: (reason ? reason + '\n\n' : '') + tr('StreamCloud cannot play this video. YouTube\'s player may, but it may show ads.'),
        picture: '', yes: tr('Play in YouTube\'s player'), no: tr('Cancel')
    }, function () {
        handedOver = id;
        tv.play(id, function () {
            handedOver = '';
            // Shut YouTube's app down again (also if it gave up before showing, without onShown)
            tv.shutDown();
            updateMenu();
        }, t);
    });
};
// A channel page opened from the watch page, over the screen the video was picked on (Back resumes the video)
var fromPlayer: { view: View; id: string } | null = null;
own.onPage = function (page) {
    leaveFor(function () { openPage(page); }, page.browseId + (page.params || ''));
};
own.onSection = function (id) {
    leaveFor(function () { switchSection(id); }, '');
};
function shownOver(shown: boolean): void {
    clearTimeout(releaseTimer);
    var view = screen();
    if (view.cover) {
        view.cover(shown);
    }
    if (shown) {
        preview.stop();
        // (a glide never ends on a page not shown: also where no key came, a phone's video)
        stopTitle();
        // (nothing stands by under a video: its memory is the player's)
        clearTimeout(neighboursTimer);
        clearTimeout(buildTimer);
        letGo();
        dropBuilt();
        root.style.display = 'none';
        // Release covered pictures, except on the screen Back returns to (so they show at once)
        releaseTimer = setTimeout(function () {
            var keep = screen().el;
            [].forEach.call(root.getElementsByTagName('img'), function (img: HTMLImageElement) {
                var src = img.getAttribute('src');
                if (src && !keep.contains(img)) {
                    img.setAttribute('data-src', src);
                    img.removeAttribute('src');
                    released.push(img);
                }
            });
        }, RELEASE_MS) as unknown as number;
    } else {
        // Restore only those released here (a hidden section restores its own when shown)
        released.forEach(function (img) {
            var src = img.getAttribute('data-src');
            if (src && !img.getAttribute('src')) {
                img.setAttribute('src', src);
                img.removeAttribute('data-src');
            }
        });
        released = [];
        root.style.display = '';
        updateMenu();
        // (its old rows refetched, swapped in once out of sight: those waiting are not drawn in front of the viewer)
        renewScreen();
        var waits = parked;
        parked = [];
        waits.forEach(function (look) { look(); });
    }
}
// YouTube's player started (film preload, handed-over video): reset caches only if it runs as another account
// (it reports every start; resetting each time would refetch pages, saves and settings needlessly)
tv.onAccount = function () {
    account().then(function (id) {
        for (var name in feedAccounts) {
            if (feedAccounts[name] !== id) {
                accountChanged();
                return;
            }
        }
    }, function () { return undefined; });
};
// Account picked elsewhere (e.g. in YouTube AdFree, which shares the accounts)
onAccountChange(accountChanged);
debugHooks({
    play: play,
    section: function (id) {
        // (a section the rail has, or what its entry opens: any other id leaves the app without a screen)
        var item = RAIL.filter(function (r) { return r.id === id; })[0];
        if (!item) {
            return;
        }
        if (item.opens) {
            item.opens();
            return;
        }
        switchSection(id);
        menuFocused = false;
        updateMenu();
    },
    page: openPage,
    autoHide: function (list) {
        if (list) {
            prefs().autoHide = list;
        }
        autoHide();
    },
    screen: screen,
    focused: function () {
        var view = screen();
        return !menuFocused && view.focusedVideo ? view.focusedVideo() : null;
    },
    own: own,
    tv: tv,
    cast: cast
});
tickClock();
switchSection(rowSection(startRow) || startPage(), false, true);
// (a card's or another app's video, asked for above, covers the screen only now there is one: nothing drawn under it)
if (own.shown) {
    own.onShown(true);
}
// The logo's list names the account; a guest gets "Who's watching?"
knowAccount();
updateMenu();
if (startRow && !rowSection(startRow)) {
    openHomeRow(startRow);
}
// The rest of the app's script, where it came as two (core/rest.ts): read once this first screen is in view, or read
// already for the video asked for above
readRest(!!startLink);
/** The TV's model configuration (webOS), and its word on whether its screen shows HDR */
var TV_CONFIG = 'luna://com.webos.service.config/getConfigs';
var SCREEN_HDR = 'tv.model.supportHDR';
// Once the first screen is drawn and keys rest: the cast receiver, the pages left open and the sections built ahead,
// a step a turn (inTurns), what a key would need soonest first.
// YouTube's app starts only when needed (a film, or a video nothing else plays: readyForFilms, own.onOfferYouTube), since
// its warm-up video holds the TV's video decoder
whenScreenRests(function () {
    inTurns([function () {
        // The open rail as narrow as its names allow. Read before anything is built here: the first screen stands
        // laid out, and the read costs nothing. After the watch page and a section were built, it had the engine style
        // and lay them out inside this work (10 + 12 ms on the 2017 TV, 2026-12-10)
        menu.fit();
        // What the TV says of its own screen (a webOS TV's model configuration; a local call, no request): one that
        // shows no HDR plays no HDR format, whatever its decoder takes; one that shows HDR plays it also where its
        // Media Source does not answer for a video's range, as LG's newer engines' (api/streams.ts takeScreenHdr,
        // which keeps the word on such an engine for the next run's first video). No answer, or none about it (another
        // system, an older TV): the Media Source's word stands, as before.
        lunaAsk(TV_CONFIG, { configNames: [SCREEN_HDR] }, 5000).then(function (reply) {
            var shows = reply.configs && (reply.configs as { [name: string]: unknown })[SCREEN_HDR];
            if (typeof shows === 'boolean') {
                takeScreenHdr(shows);
            }
        }, function () { return undefined; });
        // Start the cast receiver once the first screen shows
        cast.start();
        // The Android app's sound effects as Settings has them, and a YouTube link it was started with (Share or VIEW)
        applyEffects();
        applyBuffer();
        applyPip();
        openLink();
        // The player's parts built on first use (the watch page), ahead of the first video
        own.prepare();
    },
    // (and what an OK on the tile the app opened on would ask for first)
    firstAhead,
    function () {
        openPages();
        prepareNames();
        // The rail's names as YouTube's guide gives them now (asked once a week, and after a language change)
        freshGuideNames().then(function (names) {
            for (var id in BROWSE) {
                var name = names[BROWSE[id].browseId];
                if (name && name !== BROWSE[id].label) {
                    BROWSE[id].label = name;
                    menu.setLabel(id, name);
                }
            }
            if (names.shorts) {
                menu.setLabel('shorts', names.shorts);
            }
        }, function () { return undefined; });
        // Settings › Add-ons › AiSList's list: a newer one looked for at most once an hour while one of its settings is
        // on, never under a video (api/aislist.ts); one that came is drawn by each screen as it next shows (its rows'
        // stamp: nothing goes from under the viewer's eyes)
        watchList(mayNotAsk);
        // (and again each time the app comes back on screen: a TV that keeps the app for days starts it only once)
        document.addEventListener('visibilitychange', function () {
            if (!document.hidden) {
                tellAgain();
                aiDue();
            }
        });
        // A stream the viewer asked to be reminded of (its waiting screen's Notify me), told as it begins while the app
        // is on screen, or as it comes back on it within minutes (YouTube tells the account's phone too)
        tellReminders(function (r) {
            if (document.hidden) {
                return false;
            }
            toast(r.title ? tr('{1} is starting now', r.title) : tr('Starting soon'), 'bell');
            return true;
        });
    }, function () {
        prepareSections(['subscriptions', 'library']);
    }]);
}, false, function () {
    // (a viewer whose videos start by the account's streams, with Settings › Videos start sooner: YouTube's player
    // script, which the first of those starts waits for, is begun now: api/streams.ts signedAhead)
    if (prefs().preload && !mayNotAsk()) {
        signedAhead();
    }
});

/** Sections built ahead (prepareSections); their account is not checked until they show */
var prepared: { [id: string]: boolean } = {};

/** Builds sections ahead from their stored rows (each takes ~190 ms on first show), one per screen rest; not while a
 * video plays, as it would slow its start. A section is made in one turn and its stored rows read and drawn in the
 * next (inTurns; one that shows meanwhile draws them itself, and its prepare then does nothing) */
function prepareSections(ids: string[]): void {
    var id = ids[0];
    if (!id) {
        return;
    }
    var after = function (): void {
        whenScreenRests(function () { prepareSections(ids); }, true);
    };
    if (!own.busy) {
        ids.shift();
        if (!sections[id]) {
            prepared[id] = true;
            var made = section(id) as SubscriptionsView | LibraryView;
            // (still the section's view a turn later, or after the rest a key made it wait for: an account changed
            // meanwhile drops the sections, and this one's stored rows are no longer the viewer's)
            inTurns([function () { if (sections[id] === made) { made.prepare(); } }, after], true);
            return;
        }
    }
    after();
}
