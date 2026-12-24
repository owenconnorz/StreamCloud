// Video rows right of the rail: YouTube's shelves (api/feed.ts) as tile rows
// in a row stack. FeedView is a screen fetched when first shown (Home,
// Subscriptions, Library, a page opened from a tile); a long list (History,
// a playlist) shows as a grid, a page's tabs as pills; Subscriptions' videos
// are a grid under YouTube's first row (Shelf.feed). More loads as focus
// nears an end. Cached rows (api/kept-rows.ts) show at once while fresh ones
// load; fresh rows replace them only while a video covers the screen or it
// is hidden, keeping focus on the same video. Rows older than REFRESH_MS are
// refreshed the same way.

import { h, LAYOUT_HEIGHT, LAYOUT_WIDTH, setShown, setText, standsBy, toggleClass, translate } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY, lastKeyAt } from '../core/keys.js';
import { canListen } from '../core/platform.js';
import { mark } from '../core/perf.js';
import { afterClick, takesPointer, toPart } from '../core/pointer.js';
import { View } from '../core/view.js';
import { RowStack } from '../ui/row-stack.js';
import { ROOM_ABOVE, TileItem, TileRow } from '../ui/tile-row.js';
import { filterShelves, FilterScreen, FilterStamp, filterStamp, stampHolds } from '../api/filters.js';
import { keepTab, keptTab, keptTabs, more, Nudge, PageButton, PlaylistInfo, Rows, Shelf, Tab, Video } from '../api/feed.js';
import { prefs } from '../api/prefs.js';
import { Pills } from '../ui/pills.js';
import { FillLoader } from '../ui/fill-loader.js';
import { homeScreen } from '../ui/home-screen.js';
import { logo, logoRound, rowsDrawn } from '../ui/logo.js';
import { icon } from '../ui/icons.js';
import { bareTop, metrics, RowSpacing, screenTiles, word } from '../ui/theme.js';
import { NORMAL_TILE, TileScreen } from '../ui/tile-sizes.js';
import { listButtons, ListStage, shuffle } from './list-stage.js';
import { brandedRows, copied, gridLines, Paging, rowH, sizeClasses, sizeStack, VideoTiles, withoutVideo } from './tiles.js';
import { dropped } from '../core/problems.js';

/** The loading sign fills at its theme pace (~1.2 s, about when Home's rows usually arrive) */
var LOADING_FILL = 1;
/** The app's icons for the iconTypes of YouTube's page buttons */
var BUTTON_ICONS: { [iconType: string]: string } = {
    MENU_FILTER: 'filter',
    ARROW_PAUSE: 'pausecircle',
    ARROW_PLAY: 'playcircle',
    CLEAR_WATCH_HISTORY: 'delete',
    LOOP: 'loop',
    SHUFFLE: 'shuffle',
    // A playlist's Play all (views/list-stage.ts)
    PLAY_ALL: 'play',
    // A playlist's Save to library: saved (as Library's), or not
    BOOKMARK: 'library',
    BOOKMARK_BORDER: 'bookmark',
    // A playlist's Shortcut (views/shortcuts.ts)
    SHORTCUT: 'remote'
};

/** Rows this old are refreshed behind the ones shown (Subscriptions sooner: main.ts) */
var REFRESH_MS = 30 * 60 * 1000;
/** Rows this old are refreshed as the app comes back to the front (new uploads seen without a restart: issue #34) */
var FRONT_MS = 60 * 1000;
/** Old rows shown that could not be renewed (the TV just woken, its Wi-Fi not back yet) are asked for again after this
 * long, at most so many times */
var AGAIN_MS = 10 * 1000;
var AGAINS = 5;
/** Rows fetched at most this long ago were fetched just now (drawFresh); a kept page's are older */
var ANEW_MS = 5000;

/** A screen passed through on the rail fetches its first rows only after showing this long */
var REST_MS = 300;
/** ui/icons.ts names for the iconTypes on a page's chips */
var TAB_ICONS: { [iconType: string]: string } = { SEARCH_HISTORY: 'history', PLAYLISTS: 'playlist', ALBUM: 'album', LIKE: 'liked', SUBSCRIPTIONS: 'subscriptions' };
/** Faint placeholder tiles under an empty page's message (a screen's worth, as YouTube shows) */
var EMPTY_TILES = 4;
/** Rows drawn off screen (a screen built ahead, fresh rows replacing hidden ones) keep their images this long, so
 * they are cached when shown, then release them like a hidden screen */
var HIDDEN_IMAGES_MS = 4000;
/** A screen kept out of sight takes its waiting fresh rows once the keys have rested this long */
var FRESH_REST_MS = 1500;

/** Told when a screen's rows fail to load while it shows (justFailed), or a screen whose rows failed shows again
 * (main.ts retryShown, which tries them again by itself a while; set by onFailed) */
var failedHook: ((justFailed: boolean) => void) | null = null;

/** fn hears of rows that failed to load where they are in sight (failedHook) */
export function onFailed(fn: (justFailed: boolean) => void): void {
    failedHook = fn;
}

/** A copy of rows with video inserted in shelf s (or the last) at index i (for rows that lack it) */
function withVideo(rows: Rows, video: Video, s: number, i: number): Rows {
    if (!rows.shelves.length) {
        return rows;
    }
    var shelves = rows.shelves.slice();
    var at = Math.min(s, shelves.length - 1);
    var shelf = copied(shelves[at]);
    shelf.videos = shelf.videos.slice();
    shelf.videos.splice(Math.min(i, shelf.videos.length), 0, video);
    shelves[at] = shelf;
    // Everything else unchanged: a playlist's style, side and buttons
    var put = copied(rows);
    put.shelves = shelves;
    return put;
}

/** Whether the shelves shown begin as the fresh ones do: each fresh shelf's videos, in order, the first of the shown
 * one's (a row grown by its next tiles still the same; nothing to redraw) */
function sameStart(fresh: Shelf[], shown: Shelf[]): boolean {
    if (shown.length < fresh.length) {
        return false;
    }
    for (var i = 0; i < fresh.length; i++) {
        var a = fresh[i].videos;
        var b = shown[i].videos;
        if (b.length < a.length) {
            return false;
        }
        for (var j = 0; j < a.length; j++) {
            if (a[j].id !== b[j].id) {
                return false;
            }
        }
    }
    return true;
}

/** The most rows over a screen's own videos (Shelf.feed): YouTube's first shelf, and a row of Shorts */
var LEADS = 2;

/** The shelf drawn as a grid's lines: a page's one long list, or (led: the view places such lines, FeedOptions.lines)
 * a screen's own videos under the rows its first shelves are (Shelf.feed); null: rows */
function linesOf(shelves: Shelf[], led: boolean): Shelf | null {
    var last = shelves[shelves.length - 1];
    if (!last || !last.grid) {
        return null;
    }
    if (shelves.length === 1) {
        return last;
    }
    for (var i = 0; i < shelves.length - 1; i++) {
        if (shelves[i].grid) {
            return null;
        }
    }
    return led && shelves.length <= LEADS + 1 && last.feed ? last : null;
}

/** The topic pills beside the search bar (Home's, the topic screens'): current's lit, OK on one calls go with its id */
export interface BarPills {
    items: { id: string; label: string }[];
    current: string;
    go: (id: string) => void;
}

/** YouTube's search bar (OK opens Search) with its microphone beside it. The microphone can be focused where the
 * device has speech recognition (Android): Left on the bar goes to it, OK there searches by voice. more: class
 * prefix for its placement */
export class SearchBar {
    private bar: HTMLElement;
    private mic: HTMLElement;
    private onMic = false;
    private pillBox: HTMLElement | null = null;
    private pillEls: HTMLElement[] = [];
    /** The pill the focus is on (-1: the bar or the microphone) */
    private onPill = -1;

    /** search: OK pressed (voice: on the microphone) */
    constructor(parent: HTMLElement, more: string, private search: (voice: boolean) => void, private pills?: BarPills) {
        this.mic = icon('mic', 'by-search-mic' + (more ? ' ' + more + '-mic' : ''));
        parent.appendChild(this.mic);
        this.bar = h('div', 'by-search-bar' + (more ? ' ' + more + '-bar' : ''));
        this.bar.appendChild(icon('search', 'by-search-glyph'));
        this.bar.appendChild(h('span', '', tr('Search')));
        parent.appendChild(this.bar);
        // A click is OK on the bar, the microphone or a pill
        var self = this;
        takesPointer(this.bar, function () {
            self.onMic = false;
            self.onPill = -1;
            return {};
        });
        takesPointer(this.mic, function () {
            if (!listens()) {
                return null;
            }
            self.onMic = true;
            self.onPill = -1;
            return {};
        });
        if (pills) {
            // (the bar, as a magnifier, and the pills are drawn as one capsule: ui/theme.ts capsuleRules)
            toggleClass(parent, 'by-search--capsule', true);
            toggleClass(parent, 'by-search--voice', listens());
            this.pillBox = parent.appendChild(h('div', 'by-search-pills')) as HTMLElement;
            this.setPills();
        }
    }

    /** The pills drawn again from pills.items (the viewer's arrangement changed: Edit sidebar's Edit top pills); the focus
     * back on the bar, as a pill that is gone cannot hold it */
    setPills(): void {
        var self = this;
        var box = this.pillBox;
        var pills = this.pills;
        if (!box || !pills) {
            return;
        }
        while (box.firstChild) {
            box.removeChild(box.firstChild);
        }
        this.pillEls = [];
        this.onPill = -1;
        pills.items.forEach(function (item, i) {
            var el = box!.appendChild(h('div', 'by-search-pill' + (item.id === pills!.current ? ' by-search-pill--on' : ''), item.label)) as HTMLElement;
            self.pillEls.push(el);
            takesPointer(el, function () {
                self.onMic = false;
                self.onPill = i;
                return {};
            });
        });
        // (no pills shown: no empty capsule)
        setShown(box, this.pillEls.length > 0);
    }

    /** el is part of the bar (or its microphone, or a pill) */
    holds(el: HTMLElement): boolean {
        return this.bar.contains(el) || this.mic.contains(el) || !!this.pillBox && this.pillBox.contains(el);
    }

    setFocused(focused: boolean): void {
        toggleClass(this.bar, 'by-search-bar--focused', focused && !this.onMic && this.onPill < 0);
        toggleClass(this.mic, 'by-search-mic--focused', focused && this.onMic);
        for (var i = 0; i < this.pillEls.length; i++) {
            toggleClass(this.pillEls[i], 'by-search-pill--focused', focused && this.onPill === i);
        }
    }

    /** Down in sight (on) or up out of it, where Settings › Screens › Auto-hide hides it (themes/youtube.css
     * by-strip--down under by-app--hide-top): a class on each of its two parts, each restyled alone */
    setDown(on: boolean): void {
        toggleClass(this.bar, 'by-strip--down', on);
        toggleClass(this.mic, 'by-strip--down', on);
        if (this.pillBox) {
            toggleClass(this.pillBox, 'by-strip--down', on);
        }
    }

    /** OK searches, Left and Right move between the microphone and the bar; false: not handled (Left from the
     * microphone, or from the bar when there is no microphone to go to; Down, after which the focus comes back to
     * the bar) */
    onKey(code: number): boolean {
        if (this.onPill >= 0 && (code === KEY.LEFT || code === KEY.RIGHT)) {
            // (Left from the first pill is the bar)
            var to = this.onPill + (code === KEY.LEFT ? -1 : 1);
            if (to < this.pillEls.length) {
                this.onPill = to;
                this.setFocused(true);
            }
            return true;
        }
        if (code === KEY.RIGHT && !this.onMic && this.pillEls.length) {
            this.onPill = 0;
            this.setFocused(true);
            return true;
        }
        switch (code) {
            case KEY.OK:
                if (this.onPill >= 0 && this.pills) {
                    this.pills.go(this.pills.items[this.onPill].id);
                } else {
                    this.search(this.onMic);
                }
                return true;
            case KEY.LEFT:
            case KEY.RIGHT:
                var mic = code === KEY.LEFT;
                if (mic === this.onMic || mic && !listens()) {
                    return !mic;
                }
                this.onMic = mic;
                this.setFocused(true);
                return true;
            case KEY.DOWN:
                this.onMic = false;
                this.onPill = -1;
                return false;
        }
        return false;
    }
}

/** The device has speech recognition (asked once: on Android each ask is a call into the system) */
var listening: boolean | null = null;
function listens(): boolean {
    if (listening === null) {
        listening = canListen();
    }
    return listening;
}

/** Restarts el's quick fade-in (the theme's by-fade-in) */
export function fadeIn(el: HTMLElement): void {
    // Fading in again: off, and a layout read, so the animation starts anew (a first time needs neither)
    if (/(^| )by-fade-in( |$)/.test(el.className)) {
        toggleClass(el, 'by-fade-in', false);
        void el.offsetWidth;
    }
    toggleClass(el, 'by-fade-in', true);
}

/** A screen built around rows (Subscriptions, Library, a channel page): main.ts's hooks for the rows go to its
 * FeedView (a screen with more to do overrides them) */
export class FeedHost {
    protected feed!: FeedView;

    /** The rows (or a message instead) have arrived */
    get settled(): boolean {
        return this.feed.settled;
    }

    /** A video covers it (or not): fresh rows are swapped in under it once it plays */
    cover(covered: boolean): void {
        this.feed.cover(covered);
    }

    renewIfOld(): void {
        this.feed.renewIfOld();
    }

    renewInFront(): void {
        this.feed.renewInFront();
    }

    prepare(): void {
        this.feed.prepare();
    }

    putFresh(): void {
        this.feed.putFresh();
    }

    setProgress(id: string, progress: number): void {
        this.feed.setProgress(id, progress);
    }

    removeVideo(id: string): void {
        this.feed.removeVideo(id);
    }

    retry(quiet?: boolean): boolean {
        return this.feed.retry(quiet);
    }

    reload(): void {
        this.feed.reload();
    }

    refresh(): boolean {
        return this.feed.refresh();
    }

    refilter(): void {
        this.feed.refilter();
    }

    filteredAs(): FilterScreen | '' {
        return this.feed.filteredAs();
    }

    /** The screen whose tile sizes its rows take (FeedOptions.tiles) */
    get tileScreen(): TileScreen | undefined {
        return this.feed.tileScreen;
    }

    holdAsk(on: boolean): void {
        this.feed.holdAsk(on);
    }

    freshAtOnce(): void {
        this.feed.freshAtOnce();
    }

    askOnce(): void {
        this.feed.askOnce();
    }
}

/** A screen's cached rows, and a check (run once they show) whether they belong to the current account */
/** Where the focus is on a feed screen (FeedView's at) */
type Part = 'rows' | 'tabs' | 'buttons' | 'bar' | 'back';

export interface KeptFeed {
    rows: Rows;
    same: () => Promise<boolean>;
}

export interface FeedOptions {
    /** The cached rows (null: none) */
    kept?: () => KeptFeed | null;
    /** The rows shown (the cached ones, or the screen's own grown old) are the list as it was, or its first videos,
     * shown ahead of the list the screen loads: that list is laid against them as soon as it comes, in view or not.
     * Where it begins as they do nothing in sight is drawn anew (what it has more is added); where it differs it is
     * drawn in their place, at once unless the keys are in the videos (then once out of view, as any fresh rows) */
    early?: boolean;
    /** Rows this old are refreshed behind the ones shown (default REFRESH_MS) */
    refreshMs?: number;
    /** Asked anew each time it shows or a video stops covering it, the fresh rows drawn at once unless a key comes first:
     * History, Liked videos and Watch later, which each video watched, liked or saved, here or on another device, changes
     * (issues #40, #41, #712) */
    anew?: boolean;
    /** Fresh rows that differ from the ones shown replace them at once while the focus is not in the rows (a channel's
     * page, the focus on its header: a copy kept from hours ago would else hide a new video for the whole visit);
     * else, as ever, once the rows are out of view */
    freshUnfocused?: boolean;
    /** Show the logo loader while the first rows load without a cache (the start screen only) */
    logo?: boolean;
    /** Fade the rows in as they arrive (a page: no loader while it loads) */
    fade?: boolean;
    /** A search bar above the first row, as on YouTube's Home: called on OK */
    onSearch?: (voice: boolean) => void;
    /** Topic pills beside that search bar */
    pills?: BarPills;
    /** That search bar out of sight while the rows have the focus, down with the focus on it (Up from the first row),
     * the rows starting higher meanwhile (ui/theme.ts bareTop: Settings › Screens › Auto-hide › Top margin): Settings › Screens › Auto-hide's Search bar and clock */
    barHides?: boolean;
    /** The search bar took the focus (true) or left it (Auto-hide: the clock shows with it, main.ts) */
    onBar?: (focused: boolean) => void;
    /** With barHides: the bar down in sight on the first row too, up out of it as the focus goes past it, as Legacy mode
     * does (Auto-hide's Search bar and clock not chosen); onScrolled told whether it is up (the clock goes with it) */
    barScrolls?: boolean;
    onScrolled?: (up: boolean) => void;
    /** One of the buttons of YouTube's message shown instead of rows (Rows.nudge): called on OK */
    onNudge?: (command: any, view: FeedView) => void;
    /** A page over a section (History, a playlist, a channel's sub page), as in YouTube's TV app: no rail, a round back
     * arrow at the left (Left at the first tile; OK goes back), its title smaller at the top */
    page?: { back: () => void };
    /** One of the page's buttons (Rows.buttons: History's All, Pause watch history, Clear all): called on OK */
    onButton?: (button: PageButton, view: FeedView) => void;
    /** The focus taken to another row by the list itself, no key moving it: fresh rows put in place keeping the focus on
     * the same video (newer ones above it move it down), the rows filtered anew (Settings › Filters: told once, where the
     * focus ends), the rows dropped for another account (reload, or kept rows found another's), a tile removed, a
     * playlist's focusOn; not toFirst, whose callers place themselves after it. The screen around the rows places what goes with them (Subscriptions' row of
     * channels at the top, shown only over the first row) */
    onRow?: () => void;
    /** Left margin of the rows (default: the rail's width) */
    pad?: number;
    /** That margin is the hidden sidebar's (Settings › Screens › Auto-hide, a screen beside the rail): a grid's lines take
     * as many as fit from it (else from the rail's edge, whatever the margin: a channel page's as ever) */
    sideHidden?: boolean;
    /** The screen whose tile sizes it takes (Settings › Theme › Tile size: ui/theme.ts screenTiles, read as it is made;
     * omitted: the theme's, none grows): its rows' and its grid's 16:9 tiles that wide, a grid as many to a line as fit
     * and its lines as far apart as the tiles are tall; where the focused row grows, it does as YouTube's Home's (480
     * px: the rows below shift down), a grid's focused line too. A playlist's lines, a grid of Shorts, round channel
     * tiles, squares and posters keep their own shapes */
    tiles?: TileScreen;
    /** Row spacing (Library's own; default: the theme's) */
    spacing?: RowSpacing;
    /** A playlist's videos were drawn while it shows (its frame's preview starts after the rest, as after a key) */
    onList?: () => void;
    /** A grid's lines placed as Subscriptions' in YouTube's TV app, not as a page's grid (the screen may change the
     * places while it lives: laidOut) */
    lines?: FeedLines;
    /** More is asked for only as the focus moves in the rows, never because they were drawn or came back in sight (a
     * channel's list in Subscriptions, drawn while the focus rests on the channel: no request for lines that may
     * never be looked at) */
    idle?: boolean;
    /** Its rows, or what stands in their place, were drawn */
    onDrawn?: () => void;
    /** Its videos are all one channel's (a channel's list in Subscriptions): their tiles do not name it */
    oneChannel?: boolean;
    /** More of a screen's own grid came (Shelf.feed): told before their tiles are made, so the screen can put the
     * videos right as it did the first part's */
    onPart?: (videos: Video[]) => void;
    /** The screen whose filters its rows pass (api/filters.ts: Settings › Filters), as they are drawn */
    filter?: FilterScreen;
}

/** Where a grid's lines stand: `pitch` apart, the focused one's tiles at `top`; a row above them (Shelf.feed) has
 * its tiles `head` under its name, which is at `rowTop` while that row is focused */
export interface FeedLines {
    pitch: number;
    top: number;
    rowTop: number;
    head: number;
}

export interface FeedTexts {
    /** Nothing to show (YouTube's current wording) */
    empty: string;
    /** No account to fetch for (the last YouTube session was a guest) */
    noAccount: string;
    failed: string;
    /** The screen's name, named in the Error log's line of a load that failed (which screen it was) */
    name?: string;
}

export class FeedView implements View {
    el: HTMLElement;
    private status: HTMLElement;
    /** A grid's title above its first line, with its tabs beside it */
    private heading: HTMLElement;
    private headingText: HTMLElement;
    /** A page's grid: a band in the screen's colour under its title and buttons, over the lines that have scrolled up
     * (shown: it is there) */
    private pageTop: HTMLElement;
    private pageTopShown = false;
    private tabsEl: HTMLElement;
    private tabs: Tab[] = [];
    /** The rows another tab brought (openTab), until they are drawn: not kept again as a page's would be */
    private tabRows: Rows | null = null;
    /** The rows being drawn were fetched just now (drawFresh) */
    private anew = false;
    private tabPills = new Pills('by-tab--focused');
    /** YouTube's message shown instead of rows (null: none) and its buttons (focused while it shows) */
    private nudge: Nudge | null = null;
    private nudgeEl: HTMLElement;
    /** YouTube's message for an empty page, over faint tiles (Rows.empty) */
    private emptyEl: HTMLElement;
    private nudgePills = new Pills('by-nudge-button--focused');
    /** The page's buttons (Rows.buttons), at the top right */
    private buttonsEl: HTMLElement;
    private buttons: PageButton[] = [];
    private buttonPills = new Pills('by-page-button--focused');
    /** A page's back arrow (null: not a page) */
    private back: HTMLElement | null = null;
    /** Focus target: the rows (or grid lines), the tabs or buttons above a grid, Home's search bar, or a page's back
     * arrow */
    private at: Part = 'rows';
    /** Home's search bar, fixed above the rows (null: none) */
    private bar: SearchBar | null = null;
    /** The video played from here: its tile stays when fresh rows replace the ones under it */
    private played = '';
    private restTimer = 0;
    /** Not shown but kept drawn (keep) */
    private kept = false;
    private stack: RowStack;
    private tiles = new VideoTiles();
    private paging = new Paging(this.tiles);
    /** The shelf shown as a grid (one long list); list: a playlist, one video per line beside its side column, as on
     * YouTube */
    private grid: Shelf | null = null;
    private list = false;
    /** A playlist's line under its title (Rows.side) */
    private byline: HTMLElement;
    /** A playlist's frame with the focused video and its details (made with the first list); its video count (0: not
     * said), and whether it is one of YouTube's charts */
    private stage: ListStage | null = null;
    private count = 0;
    private chart = false;
    /** A playlist's page: its id ('' not known) */
    private playlistId = '';
    /** A playlist's Repeat and Shuffle switches (main.ts pressPageButton): what is played from it starts over after its
     * last video, and comes in a random order (shuffled: that order of its videos' ids, following the list: order) */
    repeating = false;
    shuffling = false;
    private shuffled: string[] = [];
    /** Told of a playlist's videos added (its next part: their ids in the order they play, and the videos; main.ts adds
     * them to the queue played from it) */
    added: ((ids: string[], videos: Video[]) => void) | null = null;
    /** The rows above the grid's lines (Shelf.feed: the stack's first rows), and the videos in its lines (null: a grid
     * that may list one twice, as a playlist does) */
    private leads = 0;
    /** The grid is of Shorts (Shelf.shorts: a channel's Shorts tab), its tiles upright */
    private shortGrid = false;
    private inLines: { [id: string]: boolean } | null = null;
    /** The column kept by Up/Down in a grid */
    private col = 0;
    /** Incremented on every fetch, so a late reply for an older one is dropped */
    private gen = 0;
    /** Fetched (or in flight), and whether that failed */
    private asked = false;
    private failed = false;
    private focused = true;
    private shown = false;
    /** Its rows (or the message shown instead) are in */
    settled = false;
    /** The logo loader (the start screen only: opts.logo) */
    private loader: FillLoader | null;
    /** Showing older rows (cached or aged) while fresh ones load or wait to replace them */
    private stale = false;
    private fresh: { rows: Rows | null; at: number } | null = null;
    /** The rows drawn as they came, before the filters, with the parts added since (refilter draws them again) */
    private source: Rows | null = null;
    /** The filters those were drawn through (null: none) */
    private filteredBy: FilterStamp | null = null;
    /** The app or the screen came to the front and no key has come to it since: fresh rows that arrive take the shown ones' place at
     * once (the viewer has not begun to move on the old ones) */
    private atOnce = false;
    /** How often in a row the rows shown could not be renewed (AGAINS) */
    private agains = 0;
    /** Cached rows shown before the account check has confirmed them */
    private unchecked: KeptFeed | null = null;
    /** A video covers the screen */
    private covered = false;
    /** That video's picture does not move yet: its start is not made to wait for rows (cover, putFresh) */
    private starting = false;
    /** Closed for good (destroy): a swap of fresh rows still due is dropped */
    private dead = false;
    /** A fetch is in flight; when the rows arrived (0: never, or cached ones) */
    private loading = false;
    private fetchedAt = 0;

    /** load: fetches the rows, or null when there is no account; open: called on OK on a tile (a Short's: with the Shorts
     * of its row or grid) */
    constructor(private load: (renew?: boolean) => Promise<Rows | null>, private texts: FeedTexts, private open: (video: Video, shorts?: Video[]) => void,
        private opts: FeedOptions = {}) {
        this.tiles.pad = opts.pad || 0;
        // (beside the hidden sidebar the rows start near the screen's edge, their ends at the page's right margin as ever)
        this.tiles.end = opts.sideHidden ? metrics().page.right : 0;
        var size = opts.tiles ? screenTiles(opts.tiles) : null;
        this.tiles.setSize(size);
        // (rows spaced by what it was given (Library's): their pitch grown by as much as its tiles are taller, less the
        // room their text no longer takes)
        var up = size ? size.tile.h - metrics().tile.h - size.less : 0;
        this.tiles.spacing = opts.spacing ? copied(opts.spacing, { pitch: opts.spacing.pitch + up }) : null;
        this.tiles.oneChannel = !!opts.oneChannel;
        var self = this;
        this.tiles.shown = function () { return self.stack.rows; };
        this.paging.filter = opts.filter || '';
        // Shelves added while fresh rows wait come from their token: they continue the fresh rows (kept when those
        // replace the ones shown); else the rows drawn
        this.paging.added = function (shelves, next) {
            var fresh = self.fresh;
            var to = fresh ? fresh.rows : self.source;
            if (to) {
                var put = copied(to);
                put.shelves = put.shelves.concat(shelves);
                put.next = next;
                if (fresh) {
                    fresh.rows = put;
                } else {
                    self.source = put;
                }
            }
        };
        this.el = h('div', 'bd-page');
        setShown(this.el, false);
        // (before the stack, whose reach it sets: rowsTop; only with the bar there is to hide)
        this.barHides = !!opts.barHides && !!opts.onSearch;
        this.barRides = this.barHides && !!opts.barScrolls;
        this.stack = this.newStack(false);
        this.heading = h('div', 'by-heading');
        this.headingText = h('span', 'by-heading-text');
        this.tabsEl = h('span', 'by-tabs');
        this.heading.appendChild(this.headingText);
        this.heading.appendChild(this.tabsEl);
        setShown(this.heading, false);
        this.pageTop = h('div', 'by-page-top');
        this.el.appendChild(this.pageTop);
        this.el.appendChild(this.heading);
        this.byline = h('div', 'by-page-byline');
        this.el.appendChild(this.byline);
        this.buttonsEl = h('div', 'by-page-buttons');
        this.el.appendChild(this.buttonsEl);
        // (rows whose focused one grows: their names nearer their tiles, as YouTube's Home's; not Subscriptions', whose
        // row over its lines stands by its own measure)
        if (size && size.grow && !opts.lines) {
            this.el.className += ' bd-page--big';
        }
        sizeClasses(this.el, size, true, opts.tiles);
        if (opts.oneChannel) {
            this.el.className += ' bd-page--channel';
        }
        if (opts.page) {
            this.el.className += ' bd-page--page';
            this.back = icon('back', 'by-page-back');
            this.el.appendChild(this.back);
        }
        this.status = h('div', 'by-status');
        this.el.appendChild(this.status);
        this.nudgeEl = h('div', 'by-nudge');
        setShown(this.nudgeEl, false);
        this.el.appendChild(this.nudgeEl);
        this.emptyEl = h('div', 'by-empty');
        setShown(this.emptyEl, false);
        this.el.appendChild(this.emptyEl);
        this.loader = opts.logo ? new FillLoader(this.el, false) : null;
        if (opts.onSearch) {
            // Covers the rows scrolling up under the bar
            this.barTop = this.el.appendChild(h('div', 'by-feed-top')) as HTMLElement;
            this.bar = new SearchBar(this.el, '', opts.onSearch, opts.pills);
        }
        // A click moves the focus to the part it is in (what it is on takes the focus there: a tile, a tab, a button),
        // and back after one on a tile (it acts in place); the back arrow is itself what is clicked
        takesPointer(this.el, function (target, under) {
            var part: Part | '' = self.bar && self.bar.holds(target) ? 'bar' :
                self.back && self.back.contains(target) ? 'back' : self.tabsEl.contains(target) ? 'tabs' :
                self.buttonsEl.contains(target) ? 'buttons' : self.nudgeEl.contains(target) || self.stack.el.contains(target) ? 'rows' : '';
            return part ? toPart(under, function (p: Part) { self.goTo(p); }, self.at, part, part === 'back') : null;
        });
    }

    /** The search bar's cover over the rows (null: no bar); the bar hidden (opts.barHides, where there is a bar: read
     * once, at a key as one field), whether it is down in sight (the focus on it: placeBar) and whether the bar has the
     * focus as last told (opts.onBar) */
    private barTop: HTMLElement | null = null;
    private barHides = false;
    /** The bar down on the first row too (opts.barScrolls), and whether onScrolled was last told it is up */
    private barRides = false;
    private scrolledUp = false;
    private barDown = false;
    private barFocused = false;

    /** Made for a preview behind Settings (main.ts previewBehind: the sizes tried on the Tile size page, or the looks
     * shown on the app): drawn from the rows it holds, nothing asked of YouTube until it is shown for itself once that
     * is over (on: false) */
    holdAsk(on: boolean): void {
        this.held = on;
    }

    private held = false;

    /** The rows it draws, with their tokens (null: none yet): those a screen made anew in its place takes where the
     * store has none (takeRows) */
    heldRows(): Rows | null {
        return this.source;
    }

    /** Made anew behind Settings in the place of one laid out otherwise (main.ts fitBehind): rows that one held, drawn
     * where none are stored (a guest's: none ever are), so nothing is asked of YouTube for them */
    takeRows(rows: Rows): void {
        this.handed = rows;
    }

    private handed: Rows | null = null;

    /** Held behind Settings' preview with no rows to show (none stored): its rows asked for, once, quietly (no loading
     * sign or status over the screen behind) */
    askOnce(): void {
        if (this.held && !this.asked && !this.hasRows) {
            this.fetch(false, false, true);
        }
    }

    /** Made anew from its stored rows as the layout changed (main.ts: the sizes set, the text sizes, a preview's screen
     * once it is over): the fresh rows that come take their place at once, unless a key comes first (onKey), as at the
     * app's start; its rows' next parts then follow (their tokens fresh) */
    freshAtOnce(): void {
        this.atOnce = true;
    }

    /** rest: shown in passing (moving through the rail): fetch only after it has shown for REST_MS */
    show(rest?: boolean): void {
        this.shown = true;
        this.kept = false;
        this.covered = this.starting = false;
        // (the stored rows of a start, or ones grown old: the fresh ones take their place as they come)
        this.atOnce = true;
        this.tiles.rebrand();
        standsBy(this.el, false);
        setShown(this.el, true);
        this.stack.setShown(true);
        // (Settings › Filters changed since: drawn again through them; a page of no screen filtered as Shorts show or not)
        if (this.source && !stampHolds(this.opts.filter || '', this.filteredBy)) {
            this.refilter();
        }
        if (!this.asked) {
            // (made for a preview behind Settings: the rows it holds alone)
            if (this.held) {
                if (!this.drawKept() && this.handed && !this.hasRows) {
                    this.draw(this.handed);
                    this.stale = true;
                }
                this.handed = null;
            } else {
                this.fetch(false, rest);
            }
        } else if (!this.held) {
            this.renew(rest);
            // (not for a screen passed by in the sidebar, nor while its rows are asked for anew)
            if (!rest && !this.loading) {
                this.rowAhead();
            }
        }
        if (this.failed && failedHook) {
            failedHook(false);
        }
    }

    /** The app has come back to the front: rows older than FRONT_MS are refetched, and the fresh ones are drawn as soon as they come
     * unless a key came first (then once out of view, as ever). So nothing needs to be asked for while the app is
     * out of sight for the rows to be new when it is opened */
    renewInFront(): void {
        this.atOnce = true;
        if (!this.loading && this.fetchedAt && !this.stale && Date.now() - this.fetchedAt >= FRONT_MS) {
            this.fetch(true);
        }
    }

    /** Refetches old rows behind the ones shown (swapped in once out of view); now: whatever their age */
    renewIfOld(rest?: boolean, now?: boolean): void {
        if (!this.loading && (now || this.fetchedAt && !this.stale && Date.now() - this.fetchedAt >= (this.opts.refreshMs || REFRESH_MS))) {
            this.fetch(true, rest);
        }
    }

    /** A video covers the screen (or stops covering it): fresh rows, waiting or come meanwhile, are swapped in, and old
     * ones refetched, once its picture moves (main.ts renewRows: putFresh), not during its start: drawing them takes
     * 60 ms of the 2017 TV's page */
    cover(covered: boolean): void {
        this.covered = this.starting = covered;
        if (!covered) {
            // (the player closed over History or Liked videos: what was just watched or liked shows)
            if (this.shown && this.opts.anew) {
                this.renew();
            }
            this.rowAhead();
            this.aheadInSight();
        }
    }

    /** Old rows refetched behind the ones shown; opts.anew: whatever their age, drawn at once unless a key comes first */
    private renew(rest?: boolean): void {
        if (this.opts.anew) {
            this.atOnce = true;
        }
        this.renewIfOld(rest, this.opts.anew);
    }

    hide(): void {
        this.shown = false;
        this.kept = false;
        if (this.opts.onBar) {
            this.toldBar(false);
        }
        this.toldScrolled(false);
        standsBy(this.el, false);
        setShown(this.el, false);
        this.stack.setShown(false);
        this.freshenAfterClick();
    }

    /** Not shown, but its rows stay drawn with their pictures (the screen around it keeps it out of sight: View
     * standBy). False: no rows to keep, hidden instead. */
    keep(): boolean {
        if (!this.hasRows) {
            this.hide();
            return false;
        }
        this.shown = false;
        this.kept = true;
        setShown(this.el, true);
        this.stack.setShown(true);
        this.freshenAtRest();
        return true;
    }

    /** Kept out of sight with fresh rows waiting: they are swapped in once no key has come for FRESH_REST_MS (the
     * swap draws the rows anew, ~0.1 s the keys would wait: not within the key that put the screen aside) */
    private freshenAtRest(): void {
        var self = this;
        if (!this.fresh) {
            return;
        }
        (function look(): void {
            if (!self.kept || !self.fresh || self.dead) {
                return;
            }
            var rested = Date.now() - lastKeyAt();
            if (rested >= FRESH_REST_MS) {
                self.freshen();
            } else {
                setTimeout(look, FRESH_REST_MS - rested);
            }
        })();
    }

    standBy(): boolean {
        var kept = this.keep();
        standsBy(this.el, kept);
        return kept;
    }

    /** Asks for its rows and draws them out of sight, kept from the start (View.drawAhead); inner: within a screen that
     * stands by itself */
    drawAhead(inner?: boolean): void {
        this.kept = true;
        standsBy(this.el, !inner);
        setShown(this.el, true);
        this.stack.setShown(true);
        if (!this.asked) {
            this.fetch();
        }
    }

    /** Closed for good (a page left with Back): late replies are dropped, nothing more is fetched or branded for it */
    destroy(): void {
        this.gen++;
        this.dead = true;
        this.added = null;
        clearTimeout(this.restTimer);
        this.paging.stop();
        this.tiles.stop();
    }

    /** Out of view for now (a video plays over it, the app goes to the background): swap in waiting fresh rows */
    putFresh(): void {
        this.starting = false;
        this.freshen();
    }

    /** A video was just played: its tiles show the progress before YouTube's rows reflect it */
    setProgress(id: string, progress: number): void {
        this.tiles.setProgress(this.stack, id, progress);
    }

    /** Removes video id's tiles at once (YouTube removed it); a grid's lines are refilled after it */
    removeVideo(id: string): void {
        // Also from the fresh rows waiting to be swapped in (else it comes back with them), and from those drawn
        if (this.fresh && this.fresh.rows) {
            this.fresh.rows = withoutVideo(this.fresh.rows, id);
        }
        if (this.source) {
            this.source = withoutVideo(this.source, id);
        }
        if (!this.grid) {
            this.paging.drop(this.stack, id);
            this.taken();
            return;
        }
        var self = this;
        var stack = this.stack;
        // The rows above the lines: made anew without it (gone with its last tile), the focus on the tile now in its
        // place. From the tiles the row has: Paging adds a row's next tiles to the row, not to its shelf (Paging.drop
        // reads them the same way)
        for (var r = this.leads - 1; r >= 0; r--) {
            var lead = stack.rows[r];
            var gone = lead.items.map(function (item) { return item.id; }).indexOf(id);
            if (gone < 0) {
                continue;
            }
            var shelf = this.paging.shelves[r];
            shelf.videos = lead.items.filter(function (item) { return item.id !== id; })
                .map(function (item) { return self.tiles.video(item) as Video; }).filter(function (v) { return !!v; });
            if (shelf.videos.length) {
                var row = this.leadRow(shelf);
                stack.replace(lead, row);
                row.focusAt(Math.min(lead.index > gone ? lead.index - 1 : lead.index, row.count - 1));
                stack.focusRow(stack.index);
            } else {
                stack.remove(lead);
                this.paging.shelves.splice(r, 1);
                this.leads--;
            }
        }
        this.removeTile(id);
        this.taken();
    }

    /** Removes video id's tile from a grid's lines: its line and the following ones are built anew, shifted one tile
     * back (the full lines before it stay), the focus on the tile now in the same place */
    private removeTile(id: string): void {
        var stack = this.stack;
        var first = this.leads;
        var line = this.rowOf(id, first);
        if (line < 0 || !this.grid) {
            return;
        }
        var perLine = stack.rows[first].count;
        var before = (line - first) * perLine;
        // (the focus in the row above stays there)
        var inLines = stack.index >= first;
        var at = (stack.index - first) * perLine + (stack.row ? stack.row.index : 0);
        var items: TileItem[] = [];
        for (var k = line; k < stack.rows.length; k++) {
            items = items.concat(stack.rows[k].items);
        }
        var gone = before + items.map(function (item) { return item.id; }).indexOf(id);
        items = items.filter(function (item) { return item.id !== id; });
        this.grid.videos = this.grid.videos.filter(function (v) { return v.id !== id; });
        at = Math.min(gone < at ? at - 1 : at, before + items.length - 1);
        stack.setRows(stack.rows.slice(0, line));
        this.addLines(items);
        // Focus the tile now in the same position
        var focusLine = first + Math.floor(at / perLine);
        if (inLines && stack.rows[focusLine]) {
            stack.rows[focusLine].focusAt(at % perLine);
            this.col = at % perLine;
            stack.focusRow(focusLine);
        }
    }

    /** After a tile is removed: scrolls to the focus; with no rows left, shows the empty message */
    private taken(): void {
        if (!this.hasRows) {
            setText(this.status, this.texts.empty);
        }
        this.place();
        this.rowMoved();
    }

    setFocused(focused: boolean): void {
        var left = this.focused && !focused;
        this.focused = focused;
        // (the focus left the rows with other rows waiting: opts.freshUnfocused)
        if (left && this.freshNow()) {
            this.freshen(true);
        }
        this.stack.setFocused(focused && this.at === 'rows');
        this.tabPills.setFocused(focused && this.at === 'tabs');
        this.buttonPills.setFocused(focused && this.at === 'buttons');
        if (this.back) {
            toggleClass(this.back, 'by-page-back--focused', focused && this.at === 'back');
        }
        this.nudgePills.setFocused(focused && this.at === 'rows' && !!this.nudge);
        if (this.bar) {
            this.bar.setFocused(focused && this.at === 'bar');
            // (only where it is to be told: Auto-hide on; nothing more at a key otherwise)
            if (this.opts.onBar) {
                this.toldBar(focused && this.at === 'bar');
            }
        }
    }

    /** Tells opts.onScrolled whether the riding bar is up out of sight (opts.barScrolls), where that changed */
    private toldScrolled(up: boolean): void {
        if (up !== this.scrolledUp && this.opts.onScrolled) {
            this.scrolledUp = up;
            this.opts.onScrolled(up);
        }
    }

    /** Where the bar stands with the focus where it is: down with the focus on it, and where it rides (opts.barScrolls)
     * on the first row and off the rows too */
    private barWanted(): boolean {
        return this.at === 'bar' || this.barRides && (this.at !== 'rows' || this.stack.index <= 0);
    }

    /** Tells opts.onBar whether the search bar has the focus, where that changed (Auto-hide: the clock shows with it) */
    private toldBar(on: boolean): void {
        if (on !== this.barFocused) {
            this.barFocused = on;
            this.opts.onBar!(on);
        }
    }

    /** The focus drawn on its rows or not, nothing else asked or freshened (View.showFocus) */
    showFocus(on: boolean): void {
        this.stack.setFocused(on && this.at === 'rows');
    }

    /** quiet: an automatic periodic retry, so the current message stays until the reply */
    retry(quiet?: boolean): boolean {
        if (!this.failed) {
            return false;
        }
        this.fetch(false, false, quiet);
        return true;
    }

    onKey(code: number): boolean {
        this.atOnce = false;
        if (this.at === 'tabs') {
            return this.tabKey(code);
        }
        if (this.at === 'buttons') {
            return this.buttonKey(code);
        }
        if (this.at === 'back') {
            return this.backKey(code);
        }
        if (this.at === 'bar') {
            return this.barKey(code);
        }
        if (this.nudge) {
            return this.nudgeKey(code);
        }
        var row = this.stack.row;
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                if (!row || !row.move(code === KEY.LEFT ? -1 : 1)) {
                    // Right at a grid line's end continues at the next line's start (not from the row above the lines);
                    // Left at its start goes to the rail
                    if (code === KEY.RIGHT && this.grid && !this.list && !this.onLead() && this.stack.move(1)) {
                        this.col = 0;
                        (this.stack.row as TileRow).focusAt(0);
                        this.place();
                        this.paging.ahead(this.stack, false);
                        return true;
                    }
                    // Left in a playlist: the side column's buttons
                    if (code === KEY.LEFT && this.list && this.buttonPills.count) {
                        this.goTo('buttons');
                        return true;
                    }
                    // Left at the first tile: a page's back arrow (pages have no rail; playlists have no arrow)
                    if (code === KEY.LEFT && this.back && !this.list) {
                        this.goTo('back');
                        return true;
                    }
                    return false;
                }
                this.col = row.index;
                this.paging.ahead(this.stack, true);
                return true;
            case KEY.UP:
            case KEY.DOWN:
                // (rows: the tile straight above or below, also between a grid's lines and the row above them; the
                // lines keep their column, below)
                var straight = !this.grid || this.stack.index + (code === KEY.UP ? -1 : 0) < this.leads;
                if (!(straight ? this.stack.moveStraight(code === KEY.UP ? -1 : 1) : this.stack.move(code === KEY.UP ? -1 : 1))) {
                    // Up from a grid's first line: its tabs or buttons; from the first row: the search bar
                    if (code === KEY.UP && this.grid && this.tabPills.count) {
                        this.focusTabs(true);
                        return true;
                    }
                    if (code === KEY.UP && this.buttonPills.count && !this.list) {
                        this.goTo('buttons');
                        return true;
                    }
                    if (code === KEY.UP && this.bar && !this.grid) {
                        this.goTo('bar');
                        return true;
                    }
                    // Down at the end retries a failed fetch for more
                    if (code === KEY.DOWN) {
                        this.paging.ahead(this.stack, false);
                    }
                    return false;
                }
                if (this.grid && straight) {
                    // (onto the lines from the row above them: the column of the tile reached)
                    this.col = this.onLead() ? this.col : (this.stack.row as TileRow).index;
                } else if (this.grid && this.stack.row) {
                    this.stack.row.focusAt(this.col);
                }
                this.place();
                this.paging.ahead(this.stack, false);
                return true;
            case KEY.OK:
                // Prefer the waiting fresh rows' copy (it has YouTube's current resume point)
                var video = this.freshVideo(row ? row.focused : null) || this.tiles.video(row ? row.focused : null);
                if (video) {
                    this.played = video.id;
                    this.open(this.list && !video.page ? this.fromList(video) : video, !video.short ? undefined : this.grid && !this.onLead() ?
                        this.grid.videos : this.tiles.videosOf(row as TileRow));
                }
                return true;
        }
        return false;
    }

    /** video played from a playlist: the rest of the list after it in its order or Shuffle's (all of it again after the
     * last with Repeat on) */
    private fromList(video: Video): Video {
        var played = copied(video);
        var videos = this.playable();
        played.list = this.order(video.id, videos);
        played.repeat = this.repeating;
        played.playlist = this.playlistInfo(videos);
        return played;
    }

    /** A playlist's videos that play here (not films) */
    playable(): Video[] {
        return this.videos().filter(function (v) { return !v.movie; });
    }

    /** A playlist's name, count and videos (those given, else those that play here), for the player to show */
    playlistInfo(videos?: Video[]): PlaylistInfo {
        return { title: this.headingText.textContent || '', count: this.count, videos: videos || this.playable(), id: this.playlistId };
    }

    /** A playlist's videos' ids (of those given, else those that play here) in the order they play: its own, or
     * Shuffle's with first first. Shuffle's order follows the list: videos gone are left out, new ones come after the
     * rest in a random order */
    order(first?: string, videos?: Video[]): string[] {
        var ids = (videos || this.playable()).map(function (v) { return v.id; });
        if (!this.shuffling) {
            return ids;
        }
        var have: { [id: string]: boolean } = {};
        ids.forEach(function (id) { have[id] = true; });
        var kept = this.shuffled.filter(function (id) { return have[id]; });
        kept.forEach(function (id) { have[id] = false; });
        this.shuffled = kept.concat(shuffle(ids.filter(function (id) { return have[id]; })));
        var rest = this.shuffled.filter(function (id) { return id !== first; });
        return first ? [first].concat(rest) : rest;
    }

    /** The video after id in a playlist's order (or Shuffle's), the first again after the last with Repeat on ('' none) */
    nextAfter(id: string): string {
        var ids = this.order();
        var i = ids.indexOf(id);
        if (i >= 0 && i + 1 < ids.length) {
            return ids[i + 1];
        }
        return this.repeating && ids.length && ids[0] !== id ? ids[0] : '';
    }

    /** Turns a playlist's Repeat or Shuffle switch (Shuffle on: a new random order); returns whether it is on now */
    turn(which: 'repeat' | 'shuffle'): boolean {
        var on: boolean;
        if (which === 'repeat') {
            on = this.repeating = !this.repeating;
        } else {
            // (a new random order: order makes it)
            on = this.shuffling = !this.shuffling;
            this.shuffled = [];
        }
        this.drawButtons();
        return on;
    }

    /** Fetches a playlist's next part now (the queue played from it nears its end): added hears of it */
    loadMore(): void {
        if (this.list && !this.dead) {
            this.paging.fetchNext(this.stack);
        }
    }

    /** A playlist's next part arrived: told to the queue played from it, in the order it plays */
    private more(videos: Video[]): void {
        if (!this.added) {
            return;
        }
        var fresh: { [id: string]: boolean } = {};
        videos.forEach(function (v) {
            if (!v.movie) {
                fresh[v.id] = true;
            }
        });
        var ids = this.order().filter(function (id) { return fresh[id]; });
        if (ids.length) {
            this.added(ids, videos.filter(function (v) { return fresh[v.id]; }));
        }
    }

    /** A playlist's frame: its focused video, preview and details (null: not a playlist) */
    get frame(): ListStage | null {
        return this.list ? this.stage : null;
    }

    /** The row (one video to a line in a playlist) that has video id, looked for from row `from` on (-1: none) */
    private rowOf(id: string, from?: number): number {
        var rows = this.stack.rows;
        for (var r = from || 0; r < rows.length; r++) {
            if (rows[r].items.some(function (item) { return item.id === id; })) {
                return r;
            }
        }
        return -1;
    }

    /** A playlist's focus on video id where it lists it (one played from it: the list may have played on meanwhile; the
     * frame's next video); keep: the focus stays on the buttons if there */
    focusOn(id: string, keep?: boolean): void {
        var r = this.list ? this.rowOf(id) : -1;
        if (r < 0) {
            return;
        }
        this.stack.focusRow(r);
        if (!keep) {
            this.goTo('rows');
        }
        this.place();
        this.rowMoved();
        this.paging.ahead(this.stack, false);
    }

    /** The page over the player's preview filling the screen behind it (Settings › Playlist page: Backdrop) */
    previewing(on: boolean): void {
        toggleClass(this.el, 'bd-page--previewing', on);
    }

    /** It has rows (or grid lines) to focus */
    get hasRows(): boolean {
        return this.stack.rows.length > 0;
    }

    /** Something to focus: rows, or YouTube's message in their place (with a button) */
    get focusable(): boolean {
        return this.hasRows || !!this.nudge && this.nudge.buttons.length > 0;
    }

    /** The focused row (or grid line) index */
    get rowIndex(): number {
        return this.stack.index;
    }

    /** The focus is on a row above a grid's lines (Shelf.feed) */
    private onLead(): boolean {
        return this.stack.index < this.leads;
    }

    /** Its first row drawn has a name over it: a row of its own above a grid's lines (Subscriptions' "Most relevant",
     * its row of Shorts), or rows with no grid; false: the grid's first line, which has none (Subscriptions starts it
     * higher under its pills) */
    firstNamed(): boolean {
        return this.leads > 0 || !this.grid;
    }

    /** The places its options give have changed (FeedOptions.lines: Subscriptions' other layout): the rows go there */
    laidOut(): void {
        this.place();
    }

    /** Shows rows at once in place of the current ones (a filter of its rows: Subscriptions' pills); waiting fresh
     * rows count as shown, and a fetch in flight still arrives */
    showRows(rows: Rows): void {
        if (this.fresh) {
            this.fetchedAt = this.fresh.at;
            this.fresh = null;
            this.stale = false;
        }
        this.draw(rows);
        this.toFirst();
    }

    /** The screen whose tile sizes it took as it was made (opts.tiles: main.ts lays it out anew, or makes it anew, where
     * they changed since: ui/theme.ts spaceKey) */
    get tileScreen(): TileScreen | undefined {
        return this.opts.tiles;
    }

    /** The focus on the first row, the rows back at their top (a screen laid out anew: Subscriptions' other layout) */
    toFirst(): void {
        this.stack.focusRow(0);
        this.place();
    }

    /** The list took its focus to another row by itself (FeedOptions.onRow): the screen around it told */
    private rowMoved(): void {
        if (this.opts.onRow) {
            this.opts.onRow();
        }
    }

    /** The video (or page) whose tile has the focus */
    focusedVideo(): Video | null {
        var row = this.stack.row;
        return this.focused && this.at === 'rows' && row ? this.tiles.video(row.focused) : null;
    }

    /** The focused tile's row in its order (the grid's lines: all its videos) */
    focusedRow(): Video[] {
        var row = this.stack.row;
        return !this.focused || this.at !== 'rows' || !row ? [] : this.list ? this.playable() :
            this.grid && !this.onLead() ? this.grid.videos : this.tiles.videosOf(row as TileRow);
    }

    /** Keys on the tabs: Left/Right move along them, OK fetches one, Down returns to the grid */
    private tabKey(code: number): boolean {
        var self = this;
        return this.tabPills.key(code, { down: function () {
            self.focusTabs(false);
            return true;
        } });
    }

    /** The token of the tab whose chip has the focus, unless it is the one shown ('': none): its tiles are asked for
     * ahead once the focus has rested there (main.ts pageFocused), so OK has them at hand */
    focusedTab(): string {
        var tab = this.focused && this.at === 'tabs' ? this.tabs[this.tabPills.at] : null;
        return tab && !tab.chosen && keptTabs(tab) ? tab.token : '';
    }

    /** Keys on YouTube's message: Left/Right move along its buttons, OK presses one, Up goes to the search bar */
    private nudgeKey(code: number): boolean {
        var self = this;
        return this.nudgePills.key(code, { up: function () {
            // No search bar: the screen above takes it (Subscriptions' pills, Library's cards)
            if (!self.bar) {
                return false;
            }
            self.goTo('bar');
            return true;
        } });
    }

    /** Draws YouTube's message in place of rows (null: removes it) */
    private drawNudge(nudge: Nudge | null): void {
        var self = this;
        this.nudge = nudge;
        this.nudgeEl.innerHTML = '';
        this.nudgePills.clear();
        setShown(this.nudgeEl, !!nudge);
        if (!nudge) {
            return;
        }
        this.nudgeEl.appendChild(h('div', 'by-nudge-title', nudge.title));
        this.nudgeEl.appendChild(h('div', 'by-nudge-text', nudge.subtitle));
        var row = this.nudgeEl.appendChild(h('div', 'by-nudge-buttons')) as HTMLElement;
        nudge.buttons.forEach(function (b, i) {
            if (i > 0 && nudge.or) {
                row.appendChild(h('span', 'by-nudge-or', nudge.or));
            }
            row.appendChild(self.nudgePills.add(h('span', 'by-nudge-button', b.text), function () {
                if (self.opts.onNudge) {
                    self.opts.onNudge(b.command, self);
                }
            }));
        });
        this.nudgePills.focus(0);
        this.setFocused(this.focused);
    }

    /** Draws YouTube's empty-page message ('' none) over faint placeholder tiles, as YouTube does */
    private drawEmpty(text: string): void {
        this.emptyEl.innerHTML = '';
        setShown(this.emptyEl, !!text);
        if (!text) {
            return;
        }
        for (var i = 0; i < EMPTY_TILES; i++) {
            this.emptyEl.appendChild(h('div', 'by-empty-tile by-empty-tile--' + i));
        }
        this.emptyEl.appendChild(h('div', 'by-empty-text', text));
    }

    /** Dismisses YouTube's message (one of its buttons asked to) and shows the empty text instead */
    hideNudge(): void {
        this.drawNudge(null);
        setText(this.status, this.texts.empty);
    }

    /** Keys on the search bar: OK opens Search, Down returns to the first row, Left goes to the rail */
    private barKey(code: number): boolean {
        if (this.bar && this.bar.onKey(code)) {
            return true;
        }
        switch (code) {
            case KEY.DOWN:
                this.goTo('rows');
                return true;
            case KEY.UP:
                return true;
        }
        return false;
    }

    /** Keys on the page's buttons: Left/Right move along them, OK presses one, Down returns to the grid */
    private buttonKey(code: number): boolean {
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                // In a playlist's side column, Right past the buttons enters the list; Left at the first button stays
                // (as on YouTube, which has no back arrow there)
                if (!this.buttonPills.move(code === KEY.LEFT ? -1 : 1) && this.list && code === KEY.RIGHT) {
                    this.goTo('rows');
                }
                return true;
            case KEY.OK:
                this.buttonPills.press();
                return true;
            case KEY.DOWN:
                this.goTo('rows');
                return true;
            case KEY.UP:
                return true;
        }
        return false;
    }

    /** Keys on a page's back arrow: OK goes back, Right returns to the tiles */
    private backKey(code: number): boolean {
        switch (code) {
            case KEY.OK:
                (this.opts.page as { back: () => void }).back();
                return true;
            case KEY.RIGHT:
                this.goTo('rows');
                return true;
            case KEY.UP:
            case KEY.DOWN:
            case KEY.LEFT:
                return true;
        }
        return false;
    }

    private goTo(at: Part): void {
        this.at = at;
        this.setFocused(this.focused);
        // (the search bar hidden: it comes down with the focus onto it and goes up as the focus leaves, the rows with it)
        if (this.barHides && this.barWanted() !== this.barDown) {
            this.place();
        }
    }

    /** Draws the page's buttons, each with icon and text (again when a button's state changes) */
    drawButtons(): void {
        var self = this;
        var at = this.buttonPills.at;
        this.buttonsEl.innerHTML = '';
        this.buttonPills.clear();
        this.buttons.forEach(function (b) {
            var on = b.toggle && b.toggle.on ? 1 : 0;
            // A playlist's Play all with its name, its Repeat switch marked while on
            var lit = b.turn === 'repeat' ? self.repeating : b.turn === 'shuffle' && self.shuffling;
            var el = h('div', 'by-page-button' + (b.icon === 'PLAY_ALL' ? ' by-page-button--wide' : '') + (lit ? ' by-page-button--on' : ''));
            var name = BUTTON_ICONS[b.toggle ? b.toggle.icons[on] : b.icon];
            if (name) {
                el.appendChild(icon(name, 'by-page-button-icon'));
            }
            el.appendChild(h('span', '', b.toggle ? b.toggle.texts[on] : b.text));
            self.buttonsEl.appendChild(self.buttonPills.add(el, function () {
                if (self.opts.onButton) {
                    self.opts.onButton(b, self);
                }
            }));
        });
        this.buttonPills.focus(Math.max(0, Math.min(at, this.buttons.length - 1)));
        if (!this.buttons.length && this.at === 'buttons') {
            this.at = 'rows';
        }
        this.setFocused(this.focused);
    }

    /** A playlist's frame and details show its focused video (the last one focused while on the buttons) */
    private showStage(): void {
        var row = this.stack.row;
        var item = row ? row.focused : null;
        if (this.stage) {
            this.stage.show(item);
        }
    }

    /** Draws a playlist's byline (with a lock icon when private), or hides it */
    private drawSide(side: { byline: string; private: boolean } | null): void {
        this.byline.innerHTML = '';
        if (side && side.private) {
            this.byline.appendChild(icon('lock', 'by-page-byline-icon'));
        }
        this.byline.appendChild(document.createTextNode(side ? side.byline : ''));
        setShown(this.byline, !!side);
    }

    /** The videos currently shown, in order (a playlist's Repeat plays them) */
    videos(): Video[] {
        var self = this;
        var out: Video[] = [];
        this.stack.rows.forEach(function (row) {
            row.items.forEach(function (item) {
                var v = self.tiles.video(item);
                if (v && !v.page) {
                    out.push(v);
                }
            });
        });
        return out;
    }

    /** Refetches the rows from a new load (e.g. a filter was picked) */
    reloadAs(load: (renew?: boolean) => Promise<Rows | null>): void {
        this.load = load;
        this.at = 'rows';
        this.reload();
    }

    /** Moves focus to the tabs (the chosen one), or back to the grid */
    private focusTabs(on: boolean): void {
        this.at = on ? 'tabs' : 'rows';
        if (on) {
            for (var i = 0; i < this.tabs.length; i++) {
                if (this.tabs[i].chosen) {
                    this.tabPills.focus(i);
                }
            }
        }
        this.setFocused(this.focused);
    }

    /** Fetches another tab's tiles in place of these (tabs kept, that one chosen) */
    private openTab(tab: Tab): void {
        if (tab.chosen || !tab.token) {
            return;
        }
        var title = this.headingText.textContent || '';
        var tabs = this.tabs.map(function (t) { return { title: t.title, chosen: t === tab, icon: t.icon, token: t.token }; });
        var self = this;
        this.reloadAs(function () {
            return (keptTabs(tab) ? keptTab(tab.token) : more(tab.token)).then(function (rows) {
                rows.title = title;
                rows.tabs = tabs;
                self.tabRows = rows;
                return rows;
            });
        });
    }

    /** Builds the tab chips (none for a single tab), once per fetch */
    private buildTabs(): void {
        var self = this;
        this.tabsEl.innerHTML = '';
        this.tabPills.clear();
        toggleClass(this.el, 'bd-page--tabs', this.tabs.length >= 2);
        if (this.tabs.length < 2) {
            return;
        }
        this.tabs.forEach(function (t) {
            var el = h('span', 'by-tab' + (t.chosen ? ' by-tab--chosen' : ''));
            // Icon before the title, as on YouTube's chips
            if (t.icon && TAB_ICONS[t.icon]) {
                el.appendChild(icon(TAB_ICONS[t.icon], 'by-tab-icon'));
            }
            el.appendChild(h('span', '', t.title));
            self.tabsEl.appendChild(self.tabPills.add(el, function () { self.openTab(t); }));
        });
    }

    /** The topic pills beside its search bar drawn again from its pills (the viewer arranged them) */
    repill(): void {
        if (this.bar) {
            this.bar.setPills();
        }
    }

    /** Fetched anew from YouTube (the Refresh shortcut): the rows shown stay until the fresh ones come, drawn in their
     * place then unless a key came first (as on coming back to the front); false: a fetch is under way already */
    refresh(): boolean {
        if (this.loading) {
            return false;
        }
        // (nothing shown, or it failed: fetched as OK's retry does, its loading sign and its failure shown)
        if (this.failed || !this.hasRows) {
            this.fetch();
            return true;
        }
        this.atOnce = true;
        this.renewIfOld(false, true);
        return true;
    }

    /** Drops the rows and refetches them, now if shown, else when shown next (e.g. the account changed) */
    reload(): void {
        this.paging.set([], '');
        this.stack.setRows([]);
        // (the focus back on the first row: the screen around told)
        this.rowMoved();
        // Clear the status of the old rows too
        setText(this.status, '');
        this.drawNudge(null);
        if (this.shown) {
            this.fetch();
        } else {
            this.gen++;
            this.asked = this.loading = this.stale = false;
            this.fresh = this.unchecked = null;
        }
    }

    /** Fetches the rows. behind: the rows shown stay until fresh ones replace them (as cached rows do); rest: fetch
     * only after showing for REST_MS (cached rows are drawn at once) */
    private fetch(behind?: boolean, rest?: boolean, quiet?: boolean): void {
        var gen = ++this.gen;
        var self = this;
        this.asked = true;
        this.failed = false;
        this.fresh = null;
        this.loading = true;
        // Rows already shown (e.g. cached ones from a skipped fetch) stay until out of view, like old ones
        this.stale = !!behind || this.hasRows;
        if (!behind) {
            this.paging.stop();
            if (!quiet) {
                setText(this.status, '');
            }
            // Cached rows at once while these load (without a cache: the loader, if enabled; none over rows already
            // drawn, as a screen made for the preview behind Settings has: fresh rows wait while those are in view, and
            // the loader would stay over them)
            if (!quiet && !this.hasRows && !this.drawKept() && this.loader && logo()) {
                this.loader.show(logo(), LOADING_FILL, logoRound());
            }
        }
        clearTimeout(this.restTimer);
        if (rest) {
            this.restTimer = setTimeout(function () {
                if (gen !== self.gen) {
                    return;
                }
                if (self.shown) {
                    self.ask(gen, behind);
                    return;
                }
                // Passed by: fetch when shown next
                self.gen++;
                self.loading = false;
                if (behind) {
                    self.stale = false;
                } else {
                    self.asked = false;
                }
            }, REST_MS) as unknown as number;
        } else {
            this.ask(gen, behind);
        }
    }

    /** Draws the cached rows (opts.kept, when none are drawn yet) and checks they are the account's (if not, they are
     * removed); false: none */
    private drawKept(): boolean {
        var self = this;
        var kept = this.opts.kept && !this.hasRows ? this.opts.kept() : null;
        try {
            if (kept) {
                this.draw(kept.rows);
            }
        } catch (e) {
            dropped('rows', 'kept rows were not drawn', e, 'warn');
            // Cached rows that fail to draw must not block the fetch
            kept = null;
            this.paging.set([], '');
            this.stack.setRows([]);
        }
        if (!kept) {
            return false;
        }
        this.stale = true;
        this.unchecked = kept;
        mark('keptRows');
        // (a custom logo shown by its address loads only now)
        rowsDrawn();
        homeScreen();
        // Check failed (youtube.com's page did not load): treat them as not the account's
        var other = function (): void {
            if (self.unchecked === kept) {
                self.unstale();
            }
        };
        kept.same().then(function (same) {
            if (!same) {
                other();
            } else if (self.unchecked === kept) {
                self.unchecked = null;
            }
        }, other);
        return true;
    }

    /** Builds the screen ahead, off screen (a section the rail may show next): draws cached rows and preloads their
     * images, then releases them (letGoLater); YouTube is not asked until it shows */
    prepare(): void {
        if (!this.asked && this.drawKept()) {
            this.letGoLater();
        }
    }

    /** The text under the tiles takes another room (Settings › Theme › Text size, as it is tried and set: main.ts): the
     * rows spaced anew in place by the theme's sizes now (ui/theme.ts metrics), as newStack and VideoTiles space them:
     * the stack's pitch, each row's room under its tiles (a playlist's: beside them, none under), the focused row put
     * back in its place. Nothing is made anew: the tiles, their pictures and the focus stay. False for a screen spaced by
     * what it was given when made (Subscriptions' lines, Library's rows), and for one whose tiles' sizes changed since
     * (Settings › Theme › Tile size: other tiles, other pictures): it is made anew instead */
    respace(): boolean {
        var size = this.tiles.size;
        var now = size ? screenTiles(this.opts.tiles as TileScreen) : null;
        if (this.opts.lines || this.opts.spacing || size && size.key !== now!.key) {
            return false;
        }
        var m = metrics();
        // (the room under its tiles at the text sizes now: theirs, or the screen's for the text it shows)
        this.tiles.setSize(now);
        var pitch = this.pitch();
        this.stack.respace(pitch);
        // (a row that grows: the room under its grown tiles, and the rows below it as much lower: sizeStack)
        if (now && !this.list) {
            sizeStack(this.stack, now, pitch, this.rowsTop());
        }
        var under = this.list ? 0 : now ? now.under : m.rows.under;
        var bigUnder = now && now.grow ? now.growUnder : undefined;
        this.stack.rows.forEach(function (row) { row.setUnder(under, m.rows.head, bigUnder); });
        // (rows whose extra height changed with the room: posters')
        this.stack.relayOut();
        this.place();
        return true;
    }

    /** Rows drawn off screen release their images after HIDDEN_IMAGES_MS if the screen is still hidden */
    private letGoLater(): void {
        var self = this;
        var stack = this.stack;
        setTimeout(function () {
            if (!self.shown && !self.kept && stack === self.stack) {
                stack.setShown(false);
            }
        }, HIDDEN_IMAGES_MS);
    }

    /** Requests the rows from YouTube (gen: the fetch's; renew: the rows shown are old and refetched behind them) */
    private ask(gen: number, renew?: boolean): void {
        var self = this;
        this.load(renew).then(function (rows) {
            // With DeArrow on, the first screen draws with its titles and pictures (waiting a little at most)
            return rows ? brandedRows(rows) : rows;
        }).then(function (rows) {
            if (gen !== self.gen) {
                return;
            }
            self.loading = false;
            self.agains = 0;
            // Refreshed while hidden and unchanged (as drawn through the filters, as the shown ones are): nothing to draw
            var drawn = rows && self.stale && document.hidden && !self.grid ? filterShelves(self.opts.filter, rows.shelves) : null;
            if (drawn && drawn.length === self.paging.shelves.length && sameStart(drawn, self.paging.shelves)) {
                self.stale = false;
                self.fetchedAt = Date.now();
                return;
            }
            // Videos shown ahead of their list (opts.early): the list now. The same as far as it goes: nothing is drawn
            // anew; another: in their place, unless the keys are in them (it then waits as fresh rows do, below)
            if (self.stale && self.hasRows && self.opts.early) {
                if (rows && self.extend(rows)) {
                    self.stale = false;
                    // (a list kept a while, old already: refetched behind it, as rows from the cache are below)
                    if (self.shown) {
                        self.renewIfOld();
                    }
                    return;
                }
                if (!(self.focused && self.at === 'rows')) {
                    self.stale = false;
                    self.drawFresh(rows, rows ? rows.at : undefined);
                    return;
                }
            }
            // Cached content without rows (only YouTube's message) is replaced at once
            if (self.stale && self.hasRows) {
                self.fresh = { rows: rows, at: Date.now() };
                // Until they are swapped in, more shelves come from the fresh rows' token (a screen's own grid: more
                // of its lines)
                var lines = rows ? linesOf(rows.shelves, !!self.opts.lines) : null;
                if (!self.grid) {
                    self.paging.setNext(rows ? rows.next : '');
                } else if (self.grid.feed && lines && lines.feed) {
                    self.paging.setNext(lines.next || '');
                }
                self.freshen(!self.starting && (self.freshNow() || self.atOnce));
            } else {
                self.stale = false;
                self.drawFresh(rows, rows ? rows.at : undefined);
                // Rows from the cache are refetched behind them when old
                if (self.shown) {
                    self.renewIfOld();
                }
            }
        }).then(null, function (e: unknown) {
            // (also a throw while drawing: it fails as a fetch would, so OK or the retry tries again; not one after the
            // rows were drawn)
            if (gen !== self.gen) {
                return;
            }
            // What the viewer meets: a screen that did not load (an error, kept over a start of the app: someone
            // whose every screen stays empty starts it anew before they look). Rows shown from before that were
            // only not renewed are what the app works around. A mistake of the code's own is told as that
            var which = self.texts.name ? ' (' + self.texts.name + ')' : '';
            dropped('rows', (self.stale ? 'a screen\'s rows were not renewed (those shown stay)' : 'a screen did not load') + which, e, self.stale ? 'warn' : 'err');
            self.loading = false;
            self.settled = true;
            if (self.loader) {
                self.loader.hide();
            }
            if (self.stale) {
                // The rows shown stay (still playable) and are refetched when the screen shows next, like old ones
                self.stale = false;
                self.fetchedAt = 1;
                self.againSoon();
            } else if (!self.hasRows) {
                self.fail();
            }
        });
    }

    /** The rows shown could not be renewed: asked for again after AGAIN_MS while the screen is still in sight (else as
     * it shows next: they are old) */
    private againSoon(): void {
        var self = this;
        if (this.agains++ < AGAINS) {
            setTimeout(function () {
                if (self.shown && !self.dead && !self.covered && !document.hidden) {
                    self.renewIfOld();
                }
            }, AGAIN_MS);
        }
    }

    /** rows are the list the videos shown belong to (opts.early). Where the two begin alike, as far as the shorter
     * goes, what is shown stays as it is (true): videos the list has more are added as more lines and its token for
     * more taken; shown ones it does not reach (more of it was loaded here since) stay. False where they differ */
    private extend(rows: Rows): boolean {
        var grid = this.grid;
        var got = linesOf(filterShelves(this.opts.filter, rows.shelves), !!this.opts.lines);
        if (!grid || !grid.feed || this.leads || this.list || !got || !got.feed || rows.shelves.length !== 1) {
            return false;
        }
        var had = grid.videos;
        for (var i = 0; i < had.length && i < got.videos.length; i++) {
            if (had[i].id !== got.videos[i].id) {
                return false;
            }
        }
        this.unchecked = null;
        if (got.videos.length >= had.length) {
            var more = got.videos.slice(had.length);
            grid.videos = had.concat(more);
            grid.next = got.next;
            this.paging.setNext(got.next || '');
            if (more.length) {
                this.addLines(this.lineItems(this.once(more)));
            }
            this.source = rows;
        }
        this.fetchedAt = rows.at || Date.now();
        if (this.opts.onDrawn) {
            this.opts.onDrawn();
        }
        return true;
    }

    /** Draws fresh rows in place of the current ones */
    private drawFresh(rows: Rows | null, at?: number): void {
        this.unchecked = null;
        // (rows just fetched, not a kept page's: their shown tab's tiles take the kept ones' place)
        this.anew = !at || Date.now() - at < ANEW_MS;
        this.draw(rows);
        this.anew = false;
        this.fetchedAt = at || Date.now();
        mark('rows');
        rowsDrawn();
        homeScreen();
        this.aheadInSight();
    }

    /** Back in sight (a video no longer covers the screen, or it is shown again): the focused row's next tiles are
     * asked for where the focus is near its end, as a key there would. Fresh rows swapped in meanwhile leave the focus
     * on the tile it was on, which may be the last a row came with: nothing beside it until a key moved the focus */
    private rowAhead(): void {
        if (this.shown && !this.held && !this.covered && !document.hidden && !this.stale && !this.opts.idle && this.at === 'rows' && this.stack.row) {
            this.paging.ahead(this.stack, true);
        }
    }

    /** Prefetches rows ahead of the focus, only while the rows are fresh and visible (not cached rows, whose token is
     * old; not behind a video or with the app in the background) */
    private aheadInSight(): void {
        // (not held behind Settings' preview: what it drew is all it asks for)
        if (this.shown && !this.held && !this.covered && !document.hidden && !this.stale && !this.opts.idle) {
            this.paging.ahead(this.stack, false);
        }
    }

    /** The waiting fresh rows' copy of a tile's video (null: none waiting, or not in them) */
    private freshVideo(item: TileItem | null): Video | null {
        var fresh = this.fresh && this.fresh.rows;
        var found: Video | null = null;
        (fresh && item ? fresh.shelves : []).forEach(function (shelf) {
            shelf.videos.forEach(function (v) {
                if (!found && v.id === item!.id) {
                    found = v;
                }
            });
        });
        return found;
    }

    /** freshen, after a click that opened a tile in place has put the keys' focus back (core/pointer.ts afterClick) */
    private freshenAfterClick(): void {
        var self = this;
        afterClick(function () {
            if (!self.dead) {
                self.freshen();
            }
        });
    }

    /** Whether waiting fresh rows are to replace the shown ones although these are in view: opts.freshUnfocused, the
     * focus outside the rows, and rows that differ from the ones shown (their first ones: more may have been loaded
     * below) */
    private freshNow(): boolean {
        var fresh = this.fresh && this.fresh.rows;
        return !!this.opts.freshUnfocused && !this.focused && !!fresh && !this.grid &&
            !sameStart(filterShelves(this.opts.filter, fresh.shelves), this.paging.shelves);
    }

    /** Swaps in the fresh rows once out of view (covered by a video, or hidden), keeping focus on the same video. The
     * tile last opened from here (a video, or a page hiding the screen), or under the focus while a video covers the
     * screen (one opened by the pointer in place, or cast), keeps its place even if the fresh rows lack it, so Back
     * returns to it. untold: the screen around not told of the row now focused (FeedOptions.onRow; refilter tells it
     * once its focus is settled) */
    private freshen(now?: boolean, untold?: boolean): void {
        var fresh = this.fresh;
        if (!fresh || !now && this.shown && (!this.covered || this.starting) && !document.hidden) {
            return;
        }
        var row = this.stack.row;
        var video = this.tiles.video(row ? row.focused : null);
        var id = video ? video.id : '';
        var put = fresh.rows;
        // (the focus in a grid's lines: under the row above them, which may show the same video)
        var inLines = !!this.grid && !this.onLead();
        if (put && video && (id === this.played || this.covered) && !this.freshVideo(row!.focused)) {
            var place = row!.index;
            for (var k = this.leads; inLines && k < this.stack.index; k++) {
                place += this.stack.rows[k].count;
            }
            put = withVideo(put, video, inLines ? put.shelves.length - 1 : this.stack.index, place);
        }
        this.fresh = null;
        this.stale = false;
        this.drawFresh(put, fresh.at);
        var rows = this.stack.rows;
        var at = 0;
        var found = id ? this.rowOf(id, inLines ? this.leads : 0) : -1;
        if (found < 0 && id) {
            found = this.rowOf(id);
        }
        if (found >= 0) {
            var i = rows[found].items.map(function (item) { return item.id; }).indexOf(id);
            at = found;
            rows[found].focusAt(i);
            this.col = i;
        }
        this.stack.focusRow(at);
        this.place();
        if (!untold) {
            this.rowMoved();
        }
        if (!this.shown) {
            this.letGoLater();
        }
        // (drawn in sight, as rows that come once the screen is back are: the focus may be on the last tile a row came
        // with, its next ones asked for now, as a key there would)
        this.rowAhead();
    }

    /** The cached rows belonged to another account: shows the fresh rows if they arrived, else clears the rows and
     * shows the loader until they do (or the failure message if the fetch failed) */
    private unstale(): void {
        var fresh = this.fresh;
        this.stale = false;
        this.fresh = this.unchecked = null;
        // (either way the focus back on the first row: the screen around told)
        if (fresh) {
            this.drawFresh(fresh.rows);
            this.rowMoved();
            return;
        }
        this.paging.set([], '');
        this.stack.setRows([]);
        this.rowMoved();
        if (this.loading) {
            this.settled = false;
            if (this.loader && logo()) {
                this.loader.show(logo(), LOADING_FILL, logoRound());
            }
        } else if (this.asked) {
            // The fetch failed (if passed by, it is fetched when shown)
            this.fail();
        }
    }

    /** The rows failed to load: the message, and where it shows, the retry told (failedHook) */
    private fail(): void {
        this.failed = true;
        setText(this.status, this.texts.failed);
        if (this.shown && failedHook) {
            failedHook(true);
        }
    }

    /** Draws rows (null: no account) in place of the current ones */
    private draw(rows: Rows | null): void {
        var self = this;
        this.source = rows;
        this.filteredBy = filterStamp(this.opts.filter || '');
        var shelves = rows ? filterShelves(this.opts.filter, rows.shelves) : [];
        var empty = !self.hasRows;
        var grid = linesOf(shelves, !!self.opts.lines);
        // (a screen's own grid: YouTube's first shelf a row above its lines, and a row of Shorts)
        var leads = grid ? shelves.slice(0, shelves.length - 1) : [];
        var list = !!grid && grid.style === 'list';
        var shorts = !!grid && !!grid.shorts;
        // A playlist's frame and details, under and over its list
        if (list && !self.stage) {
            self.stage = new ListStage(self.el);
        }
        if (!grid !== !self.grid || list !== self.list || shorts !== self.shortGrid || !self.paging.shelves.length) {
            // Switching between rows, grid and list (and a grid of Shorts): each has its own row height
            self.el.removeChild(self.stack.el);
            self.list = list;
            self.shortGrid = shorts;
            self.stack = self.newStack(!!grid);
        }
        self.grid = grid;
        self.leads = leads.length;
        self.inLines = grid && grid.feed ? {} : null;
        toggleClass(self.el, 'bd-page--list', list);
        // (the text under the tiles: the title alone, or none (the focused one's over its picture); a playlist's lines
        // keep theirs)
        sizeClasses(self.el, self.tiles.size, !list, self.opts.tiles);
        self.chart = list && !!rows && !!rows.chart;
        self.playlistId = rows && rows.playlistId || '';
        toggleClass(self.el, 'bd-page--chart', self.chart);
        if (self.stage) {
            self.stage.arrange(list);
        }
        self.drawSide(rows && rows.side || null);
        self.count = rows && rows.side && rows.side.count || 0;
        self.col = 0;
        setText(self.headingText, rows ? word(rows.title) : '');
        self.tabs = rows && rows.tabs || [];
        // (the shown tab's tiles kept under its token: back to it from another tab asks nothing. Those a page brought:
        // a tab's own are kept as they came, and keeping them again would keep them young for good)
        var chosen = self.tabs.length >= 2 ? self.tabs.filter(function (t) { return t.chosen; })[0] : null;
        if (rows && rows !== self.tabRows && chosen && keptTabs(chosen)) {
            keepTab(chosen.token, rows, self.anew);
        }
        self.tabRows = null;
        self.buildTabs();
        self.buttons = list ? listButtons(rows && rows.buttons || [], rows && rows.playlistId || undefined) : rows && rows.buttons || [];
        self.drawButtons();
        // If focus moved to the tabs during the fetch, put it on the chosen one
        self.focusTabs(self.at === 'tabs' && self.tabPills.count > 0);
        // An empty page: its title and YouTube's message over faint tiles
        var nothing = rows && !shelves.length && !rows.nudge ? rows.empty || '' : '';
        setShown(self.heading, !!grid || !!nothing);
        self.drawEmpty(nothing);
        // Nothing else to focus: the back arrow, as on YouTube
        if (nothing && self.back && self.at === 'rows') {
            self.goTo('back');
        }
        if (grid) {
            self.paging.set(leads, grid.next || '', function (videos, next, sent) {
                if (grid!.feed && self.opts.onPart) {
                    self.opts.onPart(sent);
                }
                // (while fresh rows wait: more of their lines too, kept when they replace the ones shown; else more of
                // those drawn)
                var waiting = self.fresh && self.fresh.rows ? linesOf(self.fresh.rows.shelves, true) : null;
                if (waiting && waiting.feed && grid!.feed) {
                    waiting.videos = waiting.videos.concat(sent);
                    waiting.next = next;
                } else if (!self.fresh) {
                    self.grew(sent, next);
                }
                self.addLines(self.lineItems(self.once(videos)));
                self.more(videos);
            }, grid.feed, shorts);
            self.tiles.reset();
            self.stack.setRows(leads.map(function (lead) { return self.leadRow(lead); }));
            self.addLines(self.lineItems(self.once(grid.videos)));
        } else {
            self.paging.set(shelves, rows ? rows.next : '');
            self.stack.setRows(self.tiles.rows(shelves, true));
        }
        var nudge = rows && !shelves.length && rows.nudge || null;
        self.drawNudge(nudge);
        setText(self.status, !rows ? self.texts.noAccount : shelves.length || nudge || nothing ? '' : self.texts.empty);
        self.place();
        self.settled = true;
        if (self.loader) {
            self.loader.hide();
        }
        // A page fades in as its rows arrive, with nothing shown before
        if (self.opts.fade && empty && (self.hasRows || nudge)) {
            fadeIn(self.el);
        }
        if (list && self.shown && self.hasRows && self.opts.onList) {
            self.opts.onList();
        }
        if (self.opts.onDrawn) {
            self.opts.onDrawn();
        }
    }

    /** A grid's next part came (sent: its videos before the filters): added to the rows drawn, so refilter has them
     * (a copy: the rows drawn may be kept rows) */
    private grew(sent: Video[], next: string): void {
        var rows = this.source;
        var lines = rows ? linesOf(rows.shelves, !!this.opts.lines) : null;
        if (!rows || !lines) {
            return;
        }
        var put = copied(rows);
        put.shelves = rows.shelves.slice();
        put.shelves[put.shelves.length - 1] = copied(lines, { videos: lines.videos.concat(sent), next: next });
        this.source = put;
    }

    /** The filters changed (Settings › Filters came and went, Filters on/off, a row's name hidden): the rows drawn
     * again through them, the focus on the same video where it stays, nothing asked of YouTube (fresh rows waiting are
     * drawn in their place) */
    refilter(): void {
        var rows = this.source;
        if (!this.fresh && !rows) {
            return;
        }
        // (rows shown while the screen's own load, or cached ones: drawn as they are, still old, nothing asked ahead
        // from their token)
        if (this.stale && !this.fresh) {
            this.draw(rows);
            this.rowMoved();
            return;
        }
        if (!this.fresh) {
            this.fresh = { rows: rows, at: this.fetchedAt || Date.now() };
        }
        // (the focused video gone, alone or with its row: the focus stays at that place, on the tile now there, not at
        // the top or a row's start)
        var row = this.stack.row;
        var video = this.tiles.video(row ? row.focused : null);
        var was = this.stack.index;
        var col = row ? row.index : 0;
        // (the screen around told once, where the focus ends: not on the first row freshen may pass through first)
        this.freshen(true, true);
        if ((!video || this.rowOf(video.id) < 0) && this.stack.rows.length) {
            this.stack.focusPlace(was, col);
            this.place();
        }
        this.rowMoved();
    }

    /** The screen whose filters its rows pass ('' none) */
    filteredAs(): FilterScreen | '' {
        return this.opts.filter || '';
    }

    /** The name of the row the focus is on ('' none, or a grid's lines) */
    focusedRowTitle(): string {
        var shelf = !this.grid && this.at === 'rows' ? this.paging.shelves[this.stack.index] : null;
        return shelf ? shelf.title : '';
    }

    private newStack(grid: boolean): RowStack {
        var m = metrics();
        var lines = !this.list && grid ? this.opts.lines : undefined;
        var pitch = this.pitch(grid);
        var top = lines ? lines.top : this.rowsTop();
        var stack = new RowStack('bd-page-content', pitch, top);
        // A playlist's lines are short: several on screen, so more are drawn around the focus; the screen's tiles as
        // their sizes have them (views/tiles.ts sizeStack: the focused row growing, more of small ones drawn)
        if (this.list) {
            stack.setReach(Math.ceil((LAYOUT_HEIGHT - m.list.top) / pitch) - 1);
        } else if (this.tiles.size) {
            sizeStack(stack, this.tiles.size, pitch, top);
        }
        stack.setFocused(this.focused && this.at === 'rows');
        stack.setShown(this.shown || this.kept);
        // (over a playlist's frame)
        this.el.insertBefore(stack.el, this.stage ? this.stage.back.nextSibling : this.el.firstChild);
        return stack;
    }

    /** Where the focused row's heading lands, as far as the screen's rows are drawn and wait for it (RowStack focusTop,
     * sizeStack's reach): with the search bar hidden (opts.barHides) the bare top, as the rows stand while it is up
     * (more rows come into sight below, drawn: place) */
    private rowsTop(): number {
        var m = metrics();
        return this.barHides ? bareTop() : m.rowsTop;
    }

    /** With the search bar hidden (opts.barHides), it is down in sight with the focus on it, else up out of it: one
     * class on each of its parts where that changed (no style written at a key between rows) */
    private placeBar(): void {
        var down = this.barWanted();
        if (down !== this.barDown) {
            this.barDown = down;
            (this.bar as SearchBar).setDown(down);
            toggleClass(this.barTop as HTMLElement, 'by-strip--down', down);
        }
        if (this.barRides) {
            this.toldScrolled(this.shown && !down);
        }
    }

    /** The rows' pitch in the theme's sizes now: a playlist's lines, a grid's (Subscriptions': as given; taller tiles'
     * further apart), else rows (grid: whether the stack is a grid's; omitted: as the screen is now) */
    private pitch(grid?: boolean): number {
        var m = metrics();
        var lined = grid === undefined ? !!this.grid : grid;
        var lines = !this.list && lined ? this.opts.lines : undefined;
        var size = this.tiles.size;
        if (this.list) {
            // (its lines' pictures and text scaled with the screen's tiles: Settings › Theme › Tile size)
            return size ? size.listPitch : m.list.pitch;
        }
        // (a grid's lines of tiles under YouTube's own size, Shorts' too: as close as their gap across, under their text
        // (Settings › Theme › Tile size))
        if (lined && size && size.tile.w < NORMAL_TILE) {
            return (this.shortGrid ? size.short.h : size.tile.h) + size.under + size.gap;
        }
        // (closer by the room the text under the screen's tiles no longer takes)
        var less = size ? size.less : 0;
        return lines ? lines.pitch + this.linesGrown() - less : lined ? m.gridPitch + this.grown() - less :
            this.tiles.spacing ? this.tiles.spacing.pitch : rowH(this.tiles.shape(), this.tiles.layout());
    }

    /** How much further apart Subscriptions' lines stand than given (opts.lines): their big tiles' extra height */
    private linesGrown(): number {
        return this.shortGrid ? 0 : this.grown();
    }

    /** A row above Subscriptions' lines (Shelf.feed): its tiles under its name, in the screen's size (Settings › Theme ›
     * Tile size), its height grown with them where the lines' is not (Shorts' lines) */
    private leadRow(shelf: Shelf): TileRow {
        var up = this.tiles.shape().h - metrics().grid.h - this.linesGrown();
        return this.tiles.above(shelf, (this.opts.lines as FeedLines).head, up);
    }

    /** How much taller a grid's tiles are than the theme's grid tiles (Shorts', or the screen's: opts.tiles; less:
     * smaller ones, the lines that much closer) */
    private grown(): number {
        var m = metrics();
        var size = this.tiles.size;
        return this.shortGrid ? (size ? size.short.h : m.short.h) - m.grid.h : size ? size.tile.h - m.grid.h : 0;
    }

    /** A grid's tiles for videos, their pictures for the widest the screen's tiles show (opts.tiles; a playlist's lines
     * and Shorts: their own) */
    private lineItems(videos: Video[]): TileItem[] {
        var size = this.tiles.size;
        return this.tiles.items(videos, !this.list && !this.shortGrid && size ? size.px : 0);
    }

    /** Appends tiles to a grid: fills the last line, then adds new lines */
    private addLines(items: TileItem[]): void {
        var m = metrics();
        // A playlist: one per line right of its side column, text beside the image (the theme's bd-page--list)
        // (Shorts: upright, more to a line)
        var size = this.tiles.size;
        var shape = this.list ? (size ? size.listTile : m.list.tile) : this.shortGrid ? (size ? size.short : m.short) : size ? size.tile : m.grid;
        // (the focused line grows where the screen's focused row does)
        var grow = !this.list && !this.shortGrid && size && size.grow || undefined;
        // (the screen's tiles their gap and the room for their text, Shorts the theme's gap and that room)
        // (from the rail's edge; with the sidebar hidden from the screen's own margin, as its rows: as many as fit up to the
        // right margin)
        var pad = this.opts.sideHidden ? this.tiles.pad : m.rows.pad;
        var layout = this.list ? copied(m.rows, { pad: m.list.left, under: 0, rowGap: this.pitch() - shape.h }) :
            size ? copied(m.rows, { pad: pad, gap: size.gap, under: size.under }) : pad !== m.rows.pad ? copied(m.rows, { pad: pad }) : m.rows;
        var perLine = this.list ? 1 : Math.max(1, Math.floor((LAYOUT_WIDTH - pad - m.page.right + layout.gap) / (shape.w + layout.gap)));
        // A playlist's numbers before its videos (Settings › Rank numbers): their places, one video to a line
        var numbers = prefs().listNumbers;
        if (this.list && (numbers === 'all' || numbers === 'charts' && this.chart)) {
            var first = this.stack.rows.length;
            items.forEach(function (item, i) { item.rank = String(first + i + 1); });
        }
        // (the row above the lines is none of them)
        var last = this.stack.rows.length > this.leads ? this.stack.rows[this.stack.rows.length - 1] : null;
        var fill = last ? Math.min(perLine - last.count, items.length) : 0;
        if (last && fill > 0) {
            last.append(items.slice(0, fill));
        }
        this.stack.addAll(gridLines(items.slice(fill), perLine, shape, layout, this.shortGrid ? 'short' : undefined, grow, grow ? size!.growUnder : undefined,
            !this.list && !this.shortGrid && size ? size.px : 0));
    }

    /** Of videos, those a screen's own grid does not show yet (Shelf.feed: a part may repeat what an earlier one had),
     * noted as shown; any other grid: all of them */
    private once(videos: Video[]): Video[] {
        var shown = this.inLines;
        return !shown ? videos : videos.filter(function (v) {
            var fresh = !shown![v.id];
            shown![v.id] = true;
            return fresh;
        });
    }

    /** Scrolls so the focused row's heading sits at the theme's rowsTop (for a grid: its title, first line below) */
    private place(): void {
        var m = metrics();
        // Subscriptions' grid: the focused line's tiles at their place, the row above the lines by its name
        var lines = this.opts.lines;
        if (lines && this.grid && !this.list) {
            translate(this.stack.el, 0, (this.onLead() ? lines.rowTop : lines.top) - this.stack.top);
            return;
        }
        var paged = !!this.opts.page && !this.list && (!!this.grid || !!this.emptyEl.firstChild);
        if (paged !== this.pageTopShown) {
            this.pageTopShown = paged;
            this.pageTop.style.height = m.page.gridTop - ROOM_ABOVE + 'px';
            this.pageTop.style.display = paged ? 'block' : '';
        }
        // A playlist: the side column stays; the list scrolls once focus is past its second line (as on YouTube)
        if (this.list) {
            translate(this.heading, 0, m.list.title);
            translate(this.buttonsEl, 0, 0);
            translate(this.stack.el, 0, m.list.top - Math.max(0, this.stack.top - this.pitch()));
            this.showStage();
            return;
        }
        // A page's grid: its title and buttons stay at the top, the grid scrolls under them, the lines that have
        // scrolled up out of sight under the band (as on YouTube); also an empty page's title
        if (paged) {
            translate(this.heading, 0, m.page.top);
            translate(this.buttonsEl, 0, 0);
            translate(this.stack.el, 0, m.page.gridTop - this.stack.top);
            return;
        }
        // Below the search bar, which stays above the rows (as on YouTube's Home); slightly higher with a big row (a
        // grid has none: newStack). With the bar hidden (Settings › Screens › Auto-hide) the rows start at the bare top
        // while it is up, and stand below it as ever while it is down with the focus: the stack and the heading slide
        // with it, by the same two transforms as a step between rows, from the layout's own sizes (nothing read)
        var grows = !!this.tiles.size && !!this.tiles.size.grow;
        var bare = this.barHides;
        if (bare) {
            this.placeBar();
        }
        var top = bare && !this.barDown ? bareTop() : m.rowsTop + (this.bar ? m.searchBarSpace : 0);
        var y = top - (grows && !this.grid ? m.bigUp : 0) - this.stack.top;
        // A grid's first line below its heading (untitled: as close as a row's tiles to its title)
        var named = !!this.headingText.textContent || this.tabPills.count > 0;
        translate(this.stack.el, 0, this.grid ? y + (named ? m.gridHead : m.rows.head) : y);
        translate(this.heading, 0, y);
    }
}
