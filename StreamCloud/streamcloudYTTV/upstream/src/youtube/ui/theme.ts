// Themes. Views build neutral markup (bd-* and by-* class names); a theme is
//  - a stylesheet (colours, fonts, focus look) in
//    apps/youtube-client/themes/<id>.css, on top of the base themes/base.css,
//  - metrics: the sizes views lay out, scroll and request thumbnails with, and
//  - layouts: which of the layouts the app has built its screens use (the viewer's own choice in Settings goes
//    before the theme's).
// Chrome 38 has no CSS variables, so a theme is a whole stylesheet, and its light look a sheet of colours over it
// (showLight); the colours chosen in Settings are rules made here (applyLook). Sizes are in 1280x720 layout units
// (index.html zooms to the screen).

import { h, LAYOUT_WIDTH, toggleClass } from '../core/dom.js';
import { forget, loadRaw, saveRaw } from '../core/store.js';
import { tr } from '../core/i18n.js';
import { prefDefault, Prefs, prefs, setPref, setPrefs } from '../api/prefs.js';
import { contrast, fromLinear, hsl, luminance, mix, rgb, toHsl, toLinear } from './colours.js';
import { BUTTON_RULES, HIGHLIGHT_RULES, INPUT_RULES, LOADED_RULES, PANEL_RULES, PROGRESS_RULES, RAIL_TEXT_RULES, SIGN_RULES, TEXT_RULES, WHO_FONT, WHO_RULES } from './highlight.gen.js';
import { ICON_STYLES, setIconStyle, setRailSet } from './icons.js';
import { CoverBox } from './picture-light.js';
import { logoValue, showLogo, tryLogo } from './logo.js';
import { RAIL_SETS } from './rail-icons.js';
import { LOADING_SIGNS } from './signs.js';
import { besideText, CHIPS_SMALLEST, DETAILS_SMALLEST, keptSizes, kindRules, LABELS_SMALLEST, largestOf, posterRules, sameSizes, sizeIn, SMALLEST, TEXT_KINDS,
    TextSizes, tileLines, tileSpace } from './text-sizes.js';
import { setRingPops, TileLayout, TileShape } from './tile-row.js';
import { growFactor, keptTiles, NORMAL_TILE, readTiles, sizeOf, textFactor, tileGap, TILE_SCREENS, TileScreen, tileShape, TileSizes, TileText } from './tile-sizes.js';

export interface Metrics {
    /** Left rail: width (where screens start), first entry's top, entry spacing, bottom entry's top; in edit mode (every
     * entry listed, Settings and Reset under them) the first row's top, the rows' spacing and the open rail's width (its
     * rows hold an eye at the right of the name) */
    rail: { width: number; top: number; step: number; bottom: number; editTop: number; editStep: number; editWidth: number };
    /** Where Search's focused results row lands (under the field) */
    searchRowsTop: number;
    /** Subscriptions with the channels at the top: where the first row begins under the channels and the pills, its
     * name, or its tiles where it has none (a grid's first line); channel spacing */
    subscriptionsTop: number;
    subscriptionsStep: number;
    /** Subscriptions' videos, as YouTube's TV app lays them out: the grid's lines `pitch` apart, the row above them
     * (YouTube's first shelf) with its tiles `head` under its name. With the channels at the side: a focused line's
     * tiles land at `top` (a channel's list, under its taller heading: `channelTop`), the row's name `nameUp` above
     * that; the videos stand `shift` further right while the column shows; the column's items are `item` high, its
     * "A-Z" label `label`, and `view` of it is in sight */
    subs: { pitch: number; head: number; top: number; channelTop: number; nameUp: number; shift: number; item: number; label: number; view: number };
    /** Library: first row's top under the cards; card spacing */
    libraryTop: number;
    libraryStep: number;
    /** "Who's watching?": account spacing */
    whoStep: number;
    /** With a focused row that grows (Settings › Theme › Tile size), rows start this much higher (heading closer to its
     * tiles) */
    bigUp: number;
    /** Tiles of rows (Settings › Theme › Tile size gives each screen its own: ui/tile-sizes.ts) */
    tile: TileShape;
    /** A page grid (History, a playlist): as many per line as fit between the margins */
    grid: TileShape;
    /** Distance from a grid's heading (name and tabs) to its first line */
    gridHead: number;
    /** Distance between grid lines */
    gridPitch: number;
    /** Square tiles (podcasts, releases) and game boxes, as tall as other tiles */
    square: TileShape;
    game: TileShape;
    /** Poster tiles (Movies) and the wide focused poster */
    poster: TileShape;
    /** A Short's tile (upright, 9:16), in rows and grids of Shorts: taller than other tiles, its row as much taller */
    short: TileShape;
    posterWide: TileShape;
    /** Playlist page (two columns): one video per line (thumbnail size, left, first line's top, line pitch) and the
     * title's position in the left column */
    list: { tile: TileShape; left: number; top: number; pitch: number; title: number };
    /** Rows outside Home: a row without a subtitle line sits plainUp higher; one with it is taller by `taller` */
    lineRows: { plainUp: number; taller: number };
    /** Library rows: their spacing, and the focused row's top once the cards have scrolled away */
    library: RowSpacing & { rowsTop: number };
    /** The rows' spacing (tile-row.ts) */
    rows: TileLayout;
    /** Where the focused row's heading lands when the screen scrolls */
    rowsTop: number;
    /** How much lower Home's first row sits while the search bar shows above it */
    searchBarSpace: number;
    /** Watch page (player/watch-page.ts): related-video tiles and spacing, first line's top (under the buttons),
     * where a focused line lands */
    watch: { tile: TileShape; rows: TileLayout; top: number; focusTop: number };
    /** Channel page: first row heading's top with the header shown and with focus in the rows; left margin (no rail);
     * the banner's box (themes/youtube.css by-channel-banner) and the part of it read for how light it is behind the name
     * and buttons (ui/picture-light.ts bannerLight) */
    channel: { rowsTop: number; rowsTopDown: number; pad: number; cover: CoverBox };
    /** Full-screen page (History, a playlist): title top, grid top, right margin of the grid */
    page: { top: number; gridTop: number; right: number };
    /** Behaviour beyond looks (e.g. the YouTube TV app's, for the clone theme) */
    ways: ThemeWays;
}

/** Row spacing: pitch between row tops, tile offset for a row without a subtitle line (plainHead), extra height of a
 * row with one (taller) */
export interface RowSpacing {
    pitch: number;
    plainHead: number;
    taller: number;
}

/** bigTiles: the theme's focused rows may grow (Settings › Theme › Tile size's Focused row grows: screenTiles);
 * pagesOverAll: pages hide the rail (back arrow, Left does not open it);
 * lowerCounts: "14k views" as the TV app writes it; words: replacements for YouTube's labels ("CC": "Subtitles");
 * ages: unit words for short ages ("2y ago": "2 yr ago"), singular and plural (absent: as YouTube has them) */
export interface ThemeWays {
    bigTiles: boolean;
    pagesOverAll: boolean;
    lowerCounts: boolean;
    words: { [youtube: string]: string };
    ages?: { [unit: string]: string[] };
}

/** Rewrites counts and ages in the theme's style ("14k views", "2 yr ago") */
export function themed(s: string): string {
    var ways = metrics().ways;
    var ages = ways.ages;
    if (ways.lowerCounts) {
        s = s.replace(/(\d)([KMB])\b/g, function (all: string, digit: string, unit: string) {
            return digit + unit.toLowerCase();
        });
    }
    return ages ? s.replace(/\b(\d+)(mo|[smhdwy]) ago\b/g, function (all: string, n: string, unit: string) {
        var said = ages![unit];
        return said ? n + ' ' + said[n === '1' ? 0 : 1] + ' ago' : all;
    }) : s;
}

/** A label in the theme's wording ("CC": "Subtitles", in the app's language; else unchanged) */
export function word(s: string): string {
    var mine = metrics().ways.words[s];
    return mine !== undefined ? tr(mine) : s;
}

/** The topic screens (main.ts BROWSE; Library not among them: it is one of the other pages) */
export var TOPICS = ['gaming', 'podcasts', 'music', 'movies', 'sports'];

/** A screen's 16:9 tiles as Settings › Theme › Tile size gives them (ui/tile-sizes.ts): their shape, the focused row's
 * where it grows (null: it does not; none where the theme's rows do not: ThemeWays.bigTiles), the widest of them (px:
 * the pictures' size, api/feed.ts thumbnail), the gap between two (tileGap), the text under them (text) and the room it
 * takes (under, at the text sizes shown: the rows' own less `less`; none: no room at all), the three as a key, and with
 * the room for the text the layout a screen of them is made for (layout: spaceKey) */
export interface ScreenTiles {
    tile: TileShape;
    grow: TileShape | null;
    px: number;
    gap: number;
    text: TileText;
    under: number;
    less: number;
    key: string;
    /** The layout a screen of these tiles is made for: the room for the text by tiles (room), key and under (spaceKey) */
    layout: string;
    room: string;
    /** How the text by them is scaled from Text size's (ui/tile-sizes.ts textFactor), and the tiles' titles' and
     * details' px so (tileTextRules) */
    factor: number;
    titles: number;
    details: number;
    /** The same of a focused row while it grows (as the tiles' where its text does not grow with it, or it does not
     * grow), and the room under its tiles then (the rows below it that much lower too: views/tiles.ts sizeStack) */
    growFactor: number;
    growTitles: number;
    growDetails: number;
    growUnder: number;
    /** The other shapes of tiles, each the theme's scaled by the tiles' width over 352 (scaledShape): Shorts' upright
     * ones, squares (and round channels), game boxes, Movies' posters and the focused one wide; and squares and game
     * boxes in a focused row that grows, by the width it grows to (null: it does not grow; Shorts and posters keep
     * theirs then: a row of them is another height, and a poster grows wide as it is focused) */
    short: TileShape;
    square: TileShape;
    game: TileShape;
    poster: TileShape;
    posterWide: TileShape;
    growSquare: TileShape | null;
    growGame: TileShape | null;
    /** A playlist page's lines (Other pages): the picture scaled with the tiles, and their pitch, as much closer, and
     * apart enough for their text beside the picture (scaled as the tiles' text) where it is taller */
    listTile: TileShape;
    listPitch: number;
    /** A row of posters' height under its name: the posters and the room the theme leaves under them, scaled (its
     * 16:9 tiles' and their text's at YouTube's size: 316 + 10 = 198 + 128) */
    posterRoom: number;
}

/** shape scaled by r (the tiles' width over YouTube's 352), in whole px; at 1 the shape itself */
export function scaledShape(shape: TileShape, r: number): TileShape {
    return r === 1 ? shape : { w: Math.round(shape.w * r), h: Math.round(shape.h * r) };
}

/** The tile sizes shown on the app in place of the ones set while the Tile size page changes them (kept string; null:
 * none), and the screen whose sizes Home shows meanwhile ('' its own; 'all': All's), standing in for one that is not at
 * hand behind the page (views/tile-size-page.ts, main.ts onBehind) */
var tilesTried: string | null = null;
var tilesAs: TileScreen | 'all' | '' = '';
/** The sizes shown, as last read, and the string they were read from */
var tilesRead: { value: string; sizes: TileSizes } | null = null;

/** The tile sizes shown: those tried, else those set (read once for each string: another empties tilesMade) */
function shownTiles(): TileSizes {
    var value = tilesTried !== null ? tilesTried : prefs().tileSizes;
    if (!tilesRead || tilesRead.value !== value) {
        tilesRead = { value: value, sizes: readTiles(value) };
    }
    return tilesRead.sizes;
}

/** What screens' tiles are made from (makeTiles), as they were for tilesMade and for the rules last written
 * (writeTileText): the sizes shown, the screen Home stands for, the room and the text sizes shown, the theme and whether
 * its rows grow */
interface TilesStamp {
    value: string;
    as: string;
    room: string;
    titles: number;
    details: number;
    theme: Theme | null;
    grows: boolean;
}
var madeStamp: TilesStamp = { value: '', as: '', room: '', titles: 0, details: 0, theme: null, grows: false };
var writtenStamp: TilesStamp = { value: '', as: '', room: '', titles: 0, details: 0, theme: null, grows: false };

/** Whether stamp is as what tiles are made from now; else it is made so (true: it was already) */
function stamped(stamp: TilesStamp): boolean {
    shownTiles();
    var value = tilesRead!.value;
    var grows = metrics().ways.bigTiles;
    if (stamp.value === value && stamp.as === tilesAs && stamp.room === spaceRoom && stamp.titles === spaceTitles && stamp.details === spaceDetails &&
        stamp.theme === current && stamp.grows === grows) {
        return true;
    }
    stamp.value = value;
    stamp.as = tilesAs;
    stamp.room = spaceRoom;
    stamp.titles = spaceTitles;
    stamp.details = spaceDetails;
    stamp.theme = current;
    stamp.grows = grows;
    return false;
}

/** Each screen's tiles as made for the sizes shown (screenTiles), emptied where what they are made from changed
 * (madeStamp) */
var tilesMade: { [screen: string]: ScreenTiles } = {};

/** screen's tiles as shown now (read as a screen is made or the rail moves to it: made once for the sizes shown, no
 * garbage at a key) */
export function screenTiles(screen: TileScreen): ScreenTiles {
    if (!stamped(madeStamp)) {
        tilesMade = {};
    }
    var sizes = tilesRead!.sizes;
    return tilesMade[screen] || (tilesMade[screen] = makeTiles(sizes, screen === 'home' && tilesAs ? tilesAs : screen));
}

/** screen's tiles as set, whatever is tried (Search, whose results never stand behind the Tile size page: those that
 * come during a try are drawn in the sizes set; made anew at each call, as results come) */
export function setScreenTiles(screen: TileScreen): ScreenTiles {
    return tilesTried === null && !tilesAs ? screenTiles(screen) : makeTiles(readTiles(prefs().tileSizes), screen);
}

/** The tiles of screen (or All: 'all') in sizes, at the text sizes shown */
function makeTiles(sizes: TileSizes, screen: TileScreen | 'all'): ScreenTiles {
    var size = sizeOf(sizes, screen);
    var grow = size.grow && metrics().ways.bigTiles ? tileShape(size.grow) : null;
    // (the text by the tiles at Text size's sizes times the tiles' factor, and a focused row's as it grows, each a whole
    // px within its kind's sizes, the details never under their floor; the room under the tiles at those sizes: all
    // their text; the title alone: its line and its margin over it; none: no room)
    var shown = shownSizes();
    var rows = metrics().rows.under;
    var was = tileLines(shown);
    var at = function (factor: number): { titles: number; details: number; under: number; scaled: TextSizes } {
        var scaled = keptSizes(shown);
        scaled.titles = scaledPx(shown, 'titles', factor, SMALLEST);
        scaled.details = scaledPx(shown, 'details', factor, DETAILS_SMALLEST);
        var lines = tileLines(scaled);
        var under = size.text === 'n' ? 0 : size.text === 't' ? TITLE_MARGIN + lines.title : rows + 2 * (lines.title - was.title) + 2 * (lines.line - was.line);
        return { titles: scaled.titles, details: scaled.details, under: under, scaled: scaled };
    };
    var factor = textFactor(size);
    var own = at(factor);
    var grown = grow ? growFactor(size) : 0;
    var big = grow ? grown === factor ? own : at(grown) : own;
    var key = size.w + (grow ? 'g' + grow.w : '') + size.text + size.follow;
    var m = metrics();
    var r = size.w / NORMAL_TILE;
    var list = scaledShape(current!.metrics.list.tile, r);
    var g = grow ? grow.w / NORMAL_TILE : 0;
    return { tile: tileShape(size.w), grow: grow, px: grow ? grow.w : size.w, gap: tileGap(size.w), text: size.text, under: own.under,
        less: rows - own.under, key: key, layout: spaceRoom + ' ' + key + ' ' + own.under + ' ' + big.under, room: spaceRoom, factor: factor, titles: own.titles,
        details: own.details, growFactor: grow ? grown : factor, growTitles: big.titles, growDetails: big.details, growUnder: big.under,
        short: scaledShape(m.short, r), square: scaledShape(m.square, r), game: scaledShape(m.game, r), poster: scaledShape(m.poster, r),
        posterWide: scaledShape(m.posterWide, r), growSquare: g ? scaledShape(m.square, g) : null, growGame: g ? scaledShape(m.game, g) : null,
        posterRoom: Math.round((current!.metrics.tile.h + current!.metrics.rows.under) * r), listTile: list,
        listPitch: Math.round(current!.metrics.list.pitch * r) + Math.max(0, besideText(own.scaled) - list.h) };
}

/** kind's size in shown scaled by factor: a whole px within the kind's sizes, never under least */
function scaledPx(shown: TextSizes, kind: string, factor: number, least: number): number {
    return Math.max(least, Math.min(largestOf(kind), Math.round(sizeIn(shown, kind) * factor)));
}

/** The margin over a tile's title (themes/youtube.css .bd-tile-title: kept at its size whatever the text's) */
var TITLE_MARGIN = 16;

/** Shows the tile sizes value (a kept string) on the app without setting them, Home in the sizes of as ('' its own) where
 * that screen is not at hand behind the page, or the ones set again (null); laid out in the frame after the next, as
 * text sizes tried are (showTextSize: the screen behind Settings made anew for them, main.ts onTextSize) */
export function tryTileSizes(value: string | null, as?: TileScreen | 'all' | ''): void {
    var tried = value === null ? null : keptTiles(value);
    var by: TileScreen | 'all' | '' = tried === null ? '' : as || '';
    if (tried === tilesTried && by === tilesAs) {
        return;
    }
    tilesTried = tried;
    tilesAs = by;
    if (tried !== null) {
        triedNow = true;
    }
    applyLookSoon();
}

/** The screen behind Settings is another (main.ts tilesBehind): laid out for what is tried in the frame after the next,
 * as a try is (showTextSize tells it once, with what is tried by then, as for a try: onTextSize's behind) */
export function layBehindSoon(): void {
    relayBehind = true;
    applyLookSoon();
}

var relayBehind = false;

/** Whether tile sizes are tried now (tryTileSizes) */
export function tilesTrying(): boolean {
    return tilesTried !== null;
}

/** Settings › Screens › Auto-hide as the app shows it now (showHides): the sidebar, the search bar with the clock,
 * Subscriptions' channels (as ticked: channelsHidden says where they hide), and the margins the screens beside the rail
 * start at with the sidebar hidden (barePad) and their rows' top with the search bar hidden (bareTop) */
var hideSide = false;
var hideTop = false;
var hideChannels = false;
var padNow = 16;
var topNow = 16;
/** As set (setAutoHide), and the margins tried in Settings (tryMargin; null: none). A margin tried shows with its part
 * hidden, Auto-hide's choice or not, so that it is seen */
var setSide = false;
var setTop = false;
var setChannels = false;
var padSet = 16;
var topSet = 16;
var padTried: number | null = null;
var topTried: number | null = null;

/** Takes Settings › Screens › Auto-hide's choices (prefs.autoHide, ids of AUTO_HIDE) and its margins (prefs.autoHideLeft,
 * autoHideTop; omitted: the defaults) as the app's; whether that changed what it shows (main.ts autoHide then lays the
 * screens beside the rail out anew, once; nothing where a margin tried shows it already) */
export function setAutoHide(list: string[], left?: number, top?: number): boolean {
    setSide = list.indexOf('sidebar') >= 0;
    setTop = list.indexOf('top') >= 0;
    setChannels = list.indexOf('channels') >= 0;
    padSet = left || prefDefault('autoHideLeft');
    topSet = top || prefDefault('autoHideTop');
    return showHides();
}

/** Settings › Screens › Auto-hide › Left margin ('left') or Top margin ('top'): px shown on the app without being set, null the one
 * set again. Nothing shown here: showHides, in the frame main.ts lays the screen behind Settings out in */
export function tryMargin(side: string, px: number | null): void {
    if (side === 'left') {
        padTried = px;
    } else {
        topTried = px;
    }
}

/** Whether a margin is tried (tryMargin) */
export function marginTried(): boolean {
    return padTried !== null || topTried !== null;
}

/** What hides and the margins as set and tried, taken as what the app shows; whether that changed (a margin counts only
 * where its part hides: with Auto-hide off nothing of them is in a layout or a rule). The stylesheet's rules for the
 * margin written where it changed (bareRules) */
export function showHides(): boolean {
    var side = setSide || padTried !== null;
    var top = setTop || topTried !== null;
    var pad = side ? padTried !== null ? padTried : padSet : padNow;
    var bare = top ? topTried !== null ? topTried : topSet : topNow;
    if (side === hideSide && top === hideTop && setChannels === hideChannels && pad === padNow && bare === topNow) {
        return false;
    }
    hideSide = side;
    hideTop = top;
    hideChannels = setChannels;
    padNow = pad;
    topNow = bare;
    writeBare();
    return true;
}

/** The rows' left margin on a screen beside the rail while the sidebar hides (Settings › Screens › Auto-hide › Left margin) */
export function barePad(): number {
    return padNow;
}

/** Where the focused row's heading lands on a screen beside the rail while the search bar and the clock hide (Home's,
 * the topic screens', Subscriptions' rows under its row of channels: Settings › Screens › Auto-hide › Top margin) */
export function bareTop(): number {
    return topNow;
}

/** The open sidebar's shade as fitted (setRailWidth), the stylesheet's own until it is: 270 px */
var railShade = 270;
/** Whether the sidebar floats (ui/theme.ts sidebarRules: its open width is then a width, not a scale) */
var railFloat = false;

/** The rules of what follows the rows' margin with the sidebar hidden, in the parts' last style element (setRules 12),
 * written only where the margin or the open rail's width changed (a key, as setRules keeps the open rail's widths by;
 * the theme's rail pad in it too), emptied as the sidebar shows again. Each rule names classes of more weight than the
 * theme's and the look's own for the same places, so where it stands among the style elements does not matter */
function writeBare(): void {
    // (the rail's pad with them: bareRules moves what it places from there, a theme of another rail width)
    setRules(12, hideSide ? padNow + ' ' + railShade + ' ' + metrics().rows.pad : '', function () {
        return bareRules(padNow, railShade);
    });
}

/** The rules of what follows the rows' margin (pad, px) on the screens beside the hidden sidebar: each as far nearer the
 * screen's edge as the rail's pad (104) is more than pad, what runs to the right edge (the rows, the empty screen,
 * Subscriptions' head) as much wider; the rows cut 6 short of the margin, as at the rail's edge (a focused first
 * tile's ring); Library's cards' right end where it was; Settings' columns as much further left, the panel on the
 * right as much wider, but a choice shown over the app (by-settings--preview), whose panel stays at the right edge:
 * last, so that it wins over the panel's of the same weight. The open rail (shade: its shade's width) pushes such a
 * screen (by-app--bare: not Search or a page, which keep their own margins) as much further as it starts nearer the
 * edge, on an even px (on whole pixels of a screen 1.5 times the layout, as setRailWidth's push). For 16 exactly the
 * stylesheet's rules before the margin could be chosen */
export function bareRules(pad: number, shade: number): string {
    var s = '.by-app--hide-side ';
    // (the rail's pad: where the screens beside the shown rail start, what the hidden pad's places are moved from)
    var rail = metrics().rows.pad;
    var px = function (n: number): string {
        return n + 'px';
    };
    var push = 2 * Math.round((shade - SHADE_OVER + rail - pad) / 2);
    return '.by-app--bare.by-app--rail .bd-stage { -webkit-transform: translate3d(' + push + 'px, 0, 0); --push: ' + push + 'px; }\n' +
        s + '.by-section .bd-row { margin-left: ' + px(pad - 6) + '; width: ' + px(LAYOUT_WIDTH + 6 - pad) + '; }\n' +
        s + '.by-section .bd-row-title, ' + s + '.by-section .bd-row-strip { margin-left: ' + px(6 - pad) + '; }\n' +
        s + '.by-section .bd-row-title, ' + s + '.by-section .by-heading { padding-left: ' + px(pad) + '; }\n' +
        s + '.by-section .by-status, ' + s + '.by-section .by-nudge, ' + s + '.by-section .by-search-mic { left: ' + px(pad) + '; }\n' +
        s + '.by-section .by-empty { left: ' + px(pad - rail) + '; width: ' + px(LAYOUT_WIDTH + rail - pad) + '; }\n' +
        s + '.by-section .by-search-bar { left: ' + px(pad + 60) + '; }\n' +
        s + '.by-section .by-search-pills { left: ' + px(pad + 500) + '; }\n' +
        // (the MeeTube look's capsule, capsuleRules, starts at the margin)
        s + '.by-section.by-search--capsule { --cap: ' + px(pad) + '; }\n' +
        s + '.by-subs-head { left: ' + px(pad) + '; width: ' + px(LAYOUT_WIDTH - pad) + '; }\n' +
        s + '.by-subs-heading { left: ' + px(pad) + '; }\n' +
        s + '.by-subs-title { left: ' + px(pad + 10) + '; }\n' +
        s + '.by-subs-column { left: ' + px(pad - 6) + '; }\n' +
        s + '.by-subs-rule { left: ' + px(pad + 288) + '; }\n' +
        s + '.by-library-head { left: ' + px(pad - 8) + '; width: ' + px(1232 - pad) + '; }\n' +
        s + '.by-settings--split > .by-settings-title { left: ' + px(pad + 11) + '; }\n' +
        s + '.by-settings--split > .by-settings-menu { left: ' + px(pad - 6) + '; }\n' +
        s + '.by-settings--split > .by-settings-line { left: ' + px(pad + 306) + '; }\n' +
        s + '.by-settings--split > .by-settings-panel { left: ' + px(pad + 307) + '; }\n' +
        s + '.by-settings--split > .by-settings-middle { left: ' + px(pad + 322) + '; }\n' +
        s + '.by-settings--split > .by-settings-line--middle { left: ' + px(pad + 714) + '; }\n' +
        s + '.by-settings--split > .by-settings-panel--narrow { left: ' + px(pad + 715) + '; }\n' +
        s + '.by-settings--preview > .by-settings-panel { left: auto; }\n';
}

/** The sidebar slides out of sight while it does not have the focus (Settings › Screens › Auto-hide) */
export function sideHidden(): boolean {
    return hideSide;
}

/** Home's and the topic screens' search bar slides up out of sight while the rows have the focus, and the clock shows
 * only with the menus (Settings › Screens › Auto-hide) */
export function topHidden(): boolean {
    return hideTop;
}

/** Subscriptions' channels slide out of sight while its videos have the focus: ticked, and the box of the layout in
 * force with it (the column at the side goes with the sidebar, the row at the top with the search bar: what stands
 * beside or above it) */
export function channelsHidden(): boolean {
    return hideChannels && (subsLayout() === 'side' ? hideSide : hideTop);
}

/** The rows' left margin on a screen beside the rail: the rail's width, or with the sidebar hidden the margin chosen
 * (barePad: near the screen's edge; the right margin stays the page's, views/videos.ts tiles.end) */
export function sidePad(): number {
    return hideSide ? barePad() : metrics().rows.pad;
}

/** What of Auto-hide a screen beside the rail is laid out for, as a key ('' none: nothing more in its layout's key, so a
 * screen laid out with it off is as it ever was). bar: a screen with the search bar (Home, the topic screens); subs:
 * Subscriptions, which its channels hiding lays out too, and the search bar hidden only in the layout with the row at
 * the top (its rows then start at the bare top; the column at the side and Library start where they ever did: not laid
 * out anew, nor their rows asked again, as the bar comes and goes) */
export function hideKey(bar: boolean, subs: boolean): string {
    var top = hideTop && (bar || subs && subsLayout() === 'top');
    // (with the margins they are laid out at: laid out anew once as one changes, or is tried behind Settings)
    return (hideSide ? 's' + padNow : '') + (top ? 't' + topNow : '') + (subs && channelsHidden() ? 'c' : '');
}

/** Where Subscriptions shows its channels: a column at the side (YouTube's TV app) or a row at the top (its phone
 * app; views/subscriptions.ts) */
export type SubsLayout = 'side' | 'top';

/** The layouts a theme has its screens in, of those the app has built */
export interface Layouts {
    subscriptions: SubsLayout;
}

export interface Theme {
    id: string;
    name: string;
    metrics: Metrics;
    layouts: Layouts;
}

var registry: { [id: string]: Theme } = {};
var current: Theme | null = null;

export function registerTheme(theme: Theme): void {
    registry[theme.id] = theme;
}

export function themes(): Theme[] {
    var out: Theme[] = [];
    for (var id in registry) {
        out.push(registry[id]);
    }
    return out;
}

/** Applies a theme by id (else the first registered) and loads its stylesheet (its light one under a light
 * background) */
export function applyTheme(id: string): Theme {
    current = registry[id] || themes()[0];
    applyLook();
    return current;
}

/** Settings › Speed › Slide animations as set (at the start, as an account's settings are taken, as it is chosen): off, one
 * class has every screen, row and list at its place at once (app.css by-app--still). On the page itself: the player and
 * the tile menu stand beside the app, not in it */
export function applySlides(): void {
    toggleClass(document.documentElement, 'by-app--still', !prefs().slides);
}

/** Settings › Theme › Colours › Background's own two: YouTube's dark page (the theme's stylesheet as it is) and its light one (the
 * theme's light stylesheet, made by tools/light_theme.mjs) */
export var YOUTUBE_DARK = '#0f0f0f';
/** YouTube's red: its bars' (Settings › Theme › Colours › Progress bar's own) */
export var YOUTUBE_RED = '#ff0000';
export var YOUTUBE_LIGHT = '#ffffff';

/** Settings › Theme's parts a look is made of, each a colour ('' its own: the background YouTube's dark, the sidebar as
 * the background, the highlight YouTube's: white on a dark page, black on a light one), its font ('' YouTube's
 * Roboto, or one of FONTS), its icons' style ('' filled, or one of ui/icons.ts ICON_STYLES), the sidebar's icons ('' as
 * the others, or one of ui/rail-icons.ts RAIL_SETS), and the background's and
 * the sidebar's style ('' solid, or one of STYLES). The text's colour: '' automatic (autoText); whether the sidebar's
 * names and icons take it too (sidebarText: 'on', or '' the sidebar's own). The inputs' (the places one types in:
 * inputRules): '' YouTube's greys; the buttons': '' as the inputs; the inputs' and the buttons' style ('' solid, or one of
 * SIDEBAR_STYLES: what stays right on a small round box). Settings › Theme's Logo (ui/logo.ts logoValue: a built-in one's id, the
 * account's picture, a custom one, none) and Loading spinner (one of ui/spinner.ts LOADING_SIGNS): a look shows these
 * on top of the account's own where it names them, never setting them (ON_TOP). The player's (Settings › Theme › Colours'
 * Progress bar, Loading spinner, Player panels): the bars' colour ('' YouTube's red), the loading sign's first, second
 * and third colour (SIGN_PARTS: '' the sign's own), the panels' over a video ('' YouTube's greys); besides a colour, the
 * bars and the sign 'highlight' (the highlight's colour), the panels 'background' (the background's: SAME) */
export type LookPart = 'background' | 'sidebar' | 'highlight' | 'text' | 'inputs' | 'buttons' | 'inputsStyle' | 'buttonsStyle' | 'font' | 'icons' | 'railIcons' | 'backgroundStyle' |
    'sidebarStyle' | 'sidebarText' | 'sidebarFloat' | 'tileFill' | 'logo' | 'startSign' | 'progressBar' | 'progressLoaded' | 'signColour' | 'signColour2' | 'signColour3' | 'playerPanels' | 'tileSizes';

/** The loading sign's colours, its first (its main) to its third (ui/highlight.gen.ts SIGN_COLOURS: as many as a sign has) */
export var SIGN_PARTS: LookPart[] = ['signColour', 'signColour2', 'signColour3'];

/** The parts that may be another part's colour besides one of their own, and the word for it */
export var SAME: { [part: string]: string } = { progressBar: 'highlight', progressLoaded: 'progress', signColour: 'highlight', signColour2: 'highlight',
    signColour3: 'highlight', playerPanels: 'background' };

/** The styles a background can have besides solid (Settings › Theme › Colours), each a still picture made from its
 * colour (styleCss); the sidebar's, the inputs' and the buttons': those that stay right stretched open or on a small
 * round box (no pattern) */
export var STYLES = ['fade', 'glow', 'blend', 'lines', 'dots', 'tint'];
export var SIDEBAR_STYLES = ['fade', 'glow', 'blend'];

/** The fonts of the app's own besides Roboto and Inter (SIL Open Font License 1.1: fonts/LICENSE-<family>.txt, from
 * Fontsource 5.3.0): each its family, its files' name (fonts/<file>-<subset>-<weight>-normal.woff: WOFF, as the TV's
 * browser reads no WOFF2), its weights, and whether it has Cyrillic letters. Their faces are not in a stylesheet: each
 * face declared costs every start ~1 ms on the TV (63 of them: ~60 ms, 2026-11-16), so only the chosen font's are
 * written, when it is chosen (fontFaces) */
var OWN_FONTS: { [id: string]: { family: string; file: string; weights: number[]; cyrillic: boolean } } = {
    google: { family: 'Google Sans Flex', file: 'google-sans-flex', weights: [400, 500, 700], cyrillic: false },
    geist: { family: 'Geist', file: 'geist', weights: [400, 500, 700], cyrillic: true },
    bricolage: { family: 'Bricolage Grotesque', file: 'bricolage-grotesque', weights: [400, 500, 700], cyrillic: false },
    nunito: { family: 'Nunito', file: 'nunito', weights: [400, 500, 700], cyrillic: true },
    atkinson: { family: 'Atkinson Hyperlegible', file: 'atkinson-hyperlegible', weights: [400, 700], cyrillic: false },
    space: { family: 'Space Grotesk', file: 'space-grotesk', weights: [400, 500, 700], cyrillic: false },
    plex: { family: 'IBM Plex Mono', file: 'ibm-plex-mono', weights: [400, 500, 700], cyrillic: true },
    exo: { family: 'Exo 2', file: 'exo-2', weights: [400, 500, 700], cyrillic: true },
    oswald: { family: 'Oswald', file: 'oswald', weights: [400, 500, 700], cyrillic: true },
    barlow: { family: 'Barlow Condensed', file: 'barlow-condensed', weights: [400, 500, 700], cyrillic: false },
    pixel: { family: 'Pixelify Sans', file: 'pixelify-sans', weights: [400, 500, 700], cyrillic: true },
    vcr: { family: 'VT323', file: 'vt323', weights: [400], cyrillic: false }
};

/** The letters each subset's file has (Google's subsets, as Roboto's in themes/base.css): a file is loaded only when a
 * text needs one of them */
var SUBSETS: { [subset: string]: string } = {
    'latin': 'U+0000-00FF, U+0131, U+0152-0153, U+02BB-02BC, U+02C6, U+02DA, U+02DC, U+0304, U+0308, U+0329, U+2000-206F, U+20AC, U+2122, U+2191, U+2193, U+2212, U+2215, U+FEFF, U+FFFD',
    'latin-ext': 'U+0100-02BA, U+02BD-02C5, U+02C7-02CC, U+02CE-02D7, U+02DD-02FF, U+0304, U+0308, U+0329, U+1D00-1DBF, U+1E00-1E9F, U+1EF2-1EFF, U+2020, U+20A0-20AB, U+20AD-20C0, U+2113, U+2C60-2C7F, U+A720-A7FF',
    'cyrillic': 'U+0301, U+0400-045F, U+0490-0491, U+04B0-04B1, U+2116'
};

/** Settings › Theme › Font's others than YouTube's Roboto: the CSS each is (Inter: MeeTube Twitch's, its faces in
 * themes/base.css; the TV's own: no font file loaded at all). A font loads only once text uses it */
export var FONTS: { [id: string]: string } = { inter: "'Inter', sans-serif", system: 'sans-serif' };
Object.keys(OWN_FONTS).forEach(function (id) { FONTS[id] = "'" + OWN_FONTS[id].family + "', sans-serif"; });

/** The first screen's letters asked for before the app's script is read: the page's own script before app.js
 * (index.html) asks for the fonts this note names (its 'fonts', each as FontFaceSet.load takes it), after writing the
 * note's 'css' (a font's faces where the app writes them itself: useFaces, which takes that element as its own). The
 * note is kept here for the next start. Found by the first layout, a font's file was taken in only after it, and the
 * whole first screen was styled and laid out a second time for it before its first frame (15 + 21-26 ms on the 2017
 * TV; the first layout itself 78-100 ms without the fonts, 51 ms with them; lab/start_trace.mjs with STACKS,
 * 2026-12-10). Asked for from the app's script the files came no sooner: nothing a page is sent is taken in while a
 * script runs, and the hidden youtube.com page's end, which lays the screen out, stands before them in the line.
 * For the font of the look that is set (not one tried in Settings), as the app starts and when it changes: the three
 * weights the first screen writes in, for Latin letters (another script's file comes as its first text is laid out,
 * as before). No note for YouTube's Roboto: the page asks for that where it finds none, so a start with the look as
 * it comes writes nothing; a note without fonts for the TV's own font, which has no file. No request more: the same
 * files, sooner. The TV's, not an account's: what the last start used, a cache (another account's look at the next
 * start gets its letters as before, and the note is made anew) */
var START_FONTS_KEY = 'youtube.startFonts';
/** The weights the app's text is written in: the ones the note asks for (index.html's script asks for YouTube's
 * Roboto in the same three where no note is kept) */
var START_WEIGHTS = [400, 500, 700];
/** The id of the element index.html's script writes a font's faces into (useFaces takes it) */
var FACES_ID = 'by-faces';
/** The font the note was last kept for (null: not yet in this run) */
var startFontsFor: string | null = null;
function keepStartFonts(): void {
    var id = lookPart('font');
    if (id === startFontsFor) {
        return;
    }
    startFontsFor = id;
    var family = (/^'[^']+'/.exec(FONTS[id] || '') || [''])[0];
    var note = id ? JSON.stringify({ css: fontFaces(id), fonts: family ? START_WEIGHTS.map(function (weight) { return weight + ' 1em ' + family; }) : [] }) : '';
    if (note === (loadRaw(START_FONTS_KEY) || '')) {
        return;
    }
    if (note) {
        saveRaw(START_FONTS_KEY, note);
    } else {
        forget(START_FONTS_KEY);
    }
}

/** The faces of font id (one of OWN_FONTS), as CSS; '' for any other */
export function fontFaces(id: string): string {
    var f = OWN_FONTS.hasOwnProperty(id) ? OWN_FONTS[id] : null;
    if (!f) {
        return '';
    }
    var css = '';
    f.weights.forEach(function (w) {
        (f!.cyrillic ? ['latin', 'latin-ext', 'cyrillic'] : ['latin', 'latin-ext']).forEach(function (sub) {
            css += "@font-face { font-family: '" + f!.family + "'; font-weight: " + w + '; src: url(fonts/' + f!.file + '-' + sub + '-' + w +
                "-normal.woff) format('woff'); unicode-range: " + SUBSETS[sub] + '; }\n';
        });
    });
    return css;
}

/** A part's value as it may be: a colour as #rrggbb in lower case, a font one of FONTS, a logo as ui/logo.ts logoValue
 * has it, the loading sign one of ui/spinner.ts LOADING_SIGNS; '' for anything else (its own; the logo and the loading
 * sign: not named) */
function valueOf(part: string, value: string | undefined): string {
    if (part === 'tileSizes') {
        return value ? keptTiles(value) || NAMED_DEFAULT : '';
    }
    if (part === 'logo') {
        return logoValue(value);
    }
    if (part === 'startSign') {
        return value && LOADING_SIGNS.indexOf(value) >= 0 ? value : '';
    }
    if (part === 'font') {
        return value && FONTS.hasOwnProperty(value) ? value : '';
    }
    if (part === 'icons' || part === 'railIcons') {
        return value && (part === 'icons' ? ICON_STYLES : RAIL_SETS).indexOf(value) >= 0 ? value : '';
    }
    if (part === 'backgroundStyle' || part === 'sidebarStyle' || part === 'inputsStyle' || part === 'buttonsStyle') {
        return value && (part === 'backgroundStyle' ? STYLES : SIDEBAR_STYLES).indexOf(value) >= 0 ? value : '';
    }
    if (part === 'sidebarText' || part === 'sidebarFloat' || part === 'tileFill') {
        return value === 'on' ? value : '';
    }
    if (SAME.hasOwnProperty(part) && value === SAME[part]) {
        return value;
    }
    return value && /^#[0-9a-f]{6}$/i.test(value) ? value.toLowerCase() : '';
}

/** The parts a look shows on top of the account's own instead of setting them, each by where the look chosen keeps it
 * (prefs lookLogo, lookSign; written over one's own, Midnight's logo stayed under YouTube dark):
 * one that names them shows them, one that does not shows the account's own again. One chosen by hand (Settings › Theme ›
 * Logo, Loading spinner) is the account's own and takes the look's place on top (setLookPart). One's own look (Custom) and
 * a saved one name the ones shown: they bring them back */
export var ON_TOP: { [part: string]: 'lookLogo' | 'lookSign' } = { logo: 'lookLogo', startSign: 'lookSign' };

/** The parts a look sets only where it names them, leaving them as they are where it names none (every built-in look):
 * the tile sizes (Settings › Theme › Tile size: choosing Paper keeps one's sizes). A saved look and one's own (Custom)
 * name them as they were (lookParts: the default too, as NAMED_DEFAULT), and bring them back; a look matches whatever
 * they are where it names none (matchingLook). A whole look tried does not try them (tryWholeLook: no screen is laid out
 * anew as the focus goes from look to look) */
export var KEPT: { [part: string]: boolean } = { tileSizes: true };

/** The default tile sizes as a look names them ('' in a look: none named) */
var NAMED_DEFAULT = 'a352';

/** A part as set ('' its own); the logo and the loading sign as in force: the look's on top, else the account's own
 * (the player's sign: player/own-player.ts) */
export function lookPart(part: LookPart): string {
    var top = ON_TOP[part];
    return top && valueOf(part, prefs()[top]) || valueOf(part, prefs()[part]);
}

/** The background chosen (#rrggbb; YouTube's dark when none or not a colour) */
export function background(): string {
    return lookPart('background') || YOUTUBE_DARK;
}

/** Whether a background takes the light stylesheet (dark text): where dark text contrasts more than light text (the
 * same cut as textOn; the grey text then gets steps that read on it: step). The sheets' main text (#f1f1f1,
 * #0f0f0f) reads at 4:1 at worst, on the mid colours next to the cut */
export function isLight(color: string): boolean {
    return luminance(color) > 0.179;
}

/** The text that reads best on color: black or white, whichever contrasts more (one of them reaches 4.5:1 on any
 * colour; YouTube's near-black #0f0f0f would not on the colours near the cut) */
export function textOn(color: string): string {
    return isLight(color) ? '#000000' : '#ffffff';
}

/** The stylesheets' own main text: YouTube's near-black on a light page, its near-white on a dark one */
export function ownText(light: boolean): string {
    return light ? '#0f0f0f' : '#f1f1f1';
}

/** The highlight in force (YouTube's: white on a dark page, black on a light one) */
export function highlightNow(): string {
    return lookPart('highlight') || ownText(isLight(background()));
}

/** The page's grey text of the stylesheet's grey level (0..255) in the text's colour on back (#rrggbb, the background's
 * part the text reads least on): YouTube's greys are its near-white mixed towards its dark page, each by its own share
 * (t: #d0d0d0 0.15, #aaa 0.31, #8a8a8a 0.46), and the step is text mixed towards back by the same share, so a chosen
 * colour keeps YouTube's steps (on a light page the same: YouTube light's #606060 is its near-black 0.34 towards white).
 * Where that reads too little (4.5:1; 3:1 for the dimmer hints, under #9a), nearer the text by hundredths (the same ones
 * for every level: those that fall short meet on one, so a dimmer step is never the brighter), as far as the text
 * itself. searched: the search's outcomes kept for the other levels of the same text and back (stepRules) */
export function step(text: string, back: string, level: number, searched?: Searched): string {
    var floor = level >= 0x9a ? 4.5 : 3;
    var want = (0xf1 - level) / (0xf1 - 0x0f);
    var color = mix(text, back, want);
    if (contrast(color, back) >= floor) {
        return color;
    }
    var found = nearer(text, back, floor, Math.ceil(want * 100) - 1, searched || {});
    if (found.t >= want - 0.005) {
        return found.color;
    }
    // (the floor held it near the text, as a strong mid red on black: what it could not take towards the background
    // it takes towards a grey as bright as itself, so the step still shows, in a softer tone of the colour, and reads
    // as well; a dimmer level, further from the text, the greyer)
    // (mixed in linear light, where brightness adds up: mixed as the screen's values, the two would come out darker)
    var y = luminance(found.color);
    var k = Math.min(1, (want - found.t) * 1.6);
    var c = parseInt(found.color.slice(1), 16);
    var greyer = function (v: number): number {
        var lin = toLinear(v);
        return fromLinear(lin + (y - lin) * k);
    };
    var softer = rgb(greyer(c >> 16 & 255), greyer(c >> 8 & 255), greyer(c & 255));
    return contrast(softer, back) >= floor ? softer : found.color;
}

/** step's search nearer the text, by floor and the hundredth (of the way to back) it starts from: where it lands (t)
 * and the colour there */
interface Found {
    t: number;
    color: string;
}
type Searched = { [floorAndHundredth: string]: Found };

/** The first hundredth from `from` down that reads at floor (0: the text itself, never asked), and its colour. The
 * outcome depends on the floor and the hundredth only, not on the level that asks: kept in searched for every hundredth
 * passed on the way, so for one text and back the levels that fall short share one search per floor */
function nearer(text: string, back: string, floor: number, from: number, searched: Searched): Found {
    var n = from;
    var found = searched[floor + ' ' + n];
    for (; !found; found = searched[floor + ' ' + --n]) {
        var color = n > 0 ? mix(text, back, n / 100) : text;
        if (n <= 0 || contrast(color, back) >= floor) {
            found = { t: n > 0 ? n / 100 : 0, color: color };
            break;
        }
    }
    for (; from >= n; from--) {
        searched[floor + ' ' + from] = found;
    }
    return found;
}

/** rules (made by tools/light_theme.mjs) with their grey steps in text's colour on back ($S and the grey's level:
 * step), each level's worked out once, the levels' searches shared */
function stepRules(rules: string, text: string, back: string): string {
    var made: { [level: string]: string } = {};
    var searched: Searched = {};
    return rules.replace(/\$S(\d+)/g, function (all: string, level: string) {
        return made[level] || (made[level] = step(text, back, +level, searched));
    });
}

/** Of a background in a style, the part the text reads least on (a dark page's lightest part, a light one's darkest) */
function weakest(style: string, color: string): string {
    var parts = styleCss(style, color, 1).match(/#[0-9a-f]{6}/g) || [color];
    var light = isLight(color);
    var worst = color;
    parts.forEach(function (part) {
        if (light ? luminance(part) < luminance(worst) : luminance(part) > luminance(worst)) {
            worst = part;
        }
    });
    return worst;
}

/** The page's main text on a background (in its weakest part): the stylesheet's own (YouTube's near-white or near-black)
 * where it reads (4.5:1), else pure white or black, which reach that on every colour (YouTube's fall short on the
 * colours near the cut: 454 of the picker's 9720, down to 4.06:1, measured 2026-11-16) */
export function autoText(back: string): string {
    var own = ownText(isLight(back));
    return contrast(back, own) >= 4.5 ? own : textOn(back);
}

/** The automatic text for the look shown now (Settings › Theme › Colours › Text's "Automatic") */
export function autoTextNow(): string {
    return autoText(weakest(shown('backgroundStyle'), shown('background') || YOUTUBE_DARK));
}

/** A colour moved by amount of lightness away from the text on it (lighter under light text, darker under dark), but
 * never so far that the other text would read better: a style's every part takes the same text as its colour */
function away(color: string, amount: number): string {
    var x = toHsl(color);
    var light = isLight(color);
    for (var a = amount; a > 0.005; a -= 0.01) {
        var moved = hsl(x.h, x.s, Math.max(0, Math.min(1, x.l + (light ? -a : a))));
        if (isLight(moved) === light) {
            return moved;
        }
    }
    return color;
}

/** A style as a CSS background made from its colour (size: a pattern's scale, 1 on the screen): fade lighter (or
 * darker) towards the bottom, glow a soft light from the top-left corner, blend into the neighbouring hue corner to
 * corner, lines fine diagonal pinstripes, dots a faint grid of dots; '' solid. Still pictures (nothing moves in them)
 * and gradients only: no picture file to load */
export function styleCss(style: string, color: string, size: number): string {
    var px = function (n: number): string { return Math.round(n * size * 10) / 10 + 'px'; };
    switch (style) {
        case 'fade': return 'linear-gradient(to bottom, ' + color + ', ' + away(color, 0.16) + ')';
        case 'glow': return 'radial-gradient(ellipse 80% 70% at 15% 0%, ' + away(color, 0.18) + ', ' + color + ')';
        case 'blend':
            var x = toHsl(color);
            var other = hsl((x.h + 40) % 360, x.s, x.l);
            return 'linear-gradient(135deg, ' + color + ', ' + (isLight(other) === isLight(color) ? other : color) + ')';
        case 'lines':
            var near = away(color, 0.05);
            return 'repeating-linear-gradient(135deg, ' + color + ' 0px, ' + color + ' ' + px(12) + ', ' + near + ' ' + px(12) + ', ' + near + ' ' + px(14) + ')';
        case 'dots': return 'radial-gradient(' + away(color, 0.1) + ' ' + px(1.6) + ', rgba(0, 0, 0, 0) ' + px(2.2) + ') 0 0 / ' + px(22) + ' ' + px(22) + ', ' + color;
        // (follow the video: the colour of the focused video's picture (setTint) under a cover of the page's colour, an
        // oval clear around the top-left, where the rows' focused cards stand, closing to the page's colour itself at the
        // bottom and right edges (MeeTube's black: the picture's colour glows out of true black, as the 1.x app's blurred
        // picture did). One gradient over the colour, which alone changes (eased: the canvas's transition); only on a
        // dark page)
        case 'tint':
            if (isLight(color)) {
                return color;
            }
            var c = parseInt(color.slice(1), 16);
            var cover = (c >> 16 & 255) + ', ' + (c >> 8 & 255) + ', ' + (c & 255);
            // (its place in the screen's px, not the box's %: the bars draw it wider than the screen, backgroundRules)
            return 'radial-gradient(ellipse 1216px 828px at 230px 86px, rgba(' + cover + ', 0) 0%, rgba(' + cover + ', .18) 22%, rgba(' + cover + ', .55) 50%, rgba(' +
                cover + ', .86) 78%, rgb(' + cover + ') 100%), var(--tint, ' + color + ')';
        default: return color;
    }
}

/** Whether the look shown follows the focused video's picture (a style 'tint' on a dark page) */
var tinting = false;
/** Told when the look begins to follow the video (a start, or back on Home): main.ts finds the focused tile's colour then */
var tintBegan: (() => void) | null = null;
export function onTinting(then: () => void): void {
    tintBegan = then;
}

export function isTinting(): boolean {
    return tinting;
}

/** Gives the page, its bars and the focused card's fill the colour of the focused video's picture (ui/tint.ts): a dark
 * shade for the page, a deeper, more saturated one for the card's panel, as variables the style's rules read. Set on the
 * parts that read them alone: on the root, which every element inherits from, each change restyled the whole page (30 to
 * 55 ms on the TV, 2026-12-16). Not eased: each step of it drew the whole screen anew, and rows stuttered meanwhile */
export function setTint(color: string): void {
    var x = toHsl(color);
    // (a grey picture glows faintly, a colourful one fully)
    var grey = Math.min(1, x.s / 0.3);
    var rule = TINTED + ' { --tint: ' + capped(x.h, Math.min(0.8, x.s * 1.3), 0.12 + 0.16 * grey, 0.07) +
        '; --tint-hi: ' + capped(x.h, Math.min(0.9, x.s * 1.5), 0.24 + 0.08 * grey, 0.09) + '; }';
    tintStyle = tintStyle || document.head.appendChild(h('style')) as HTMLStyleElement;
    if (tintStyle.textContent !== rule) {
        tintStyle.textContent = rule;
    }
}

/** hsl's colour at lightness l, darker where it would be brighter than most (a luminance): a yellow or a green as
 * bright as a blue would wash out the greys on it; the white text on it reads at 7:1 or more */
function capped(h: number, s: number, l: number, most: number): string {
    var c = hsl(h, s, l);
    while (l > 0.05 && luminance(c) > most) {
        l -= 0.01;
        c = hsl(h, s, l);
    }
    return c;
}

/** The rules giving the screens a background of their own: where the stylesheet's own page colour shows besides the
 * page itself (pageLook): the open rail's shade, the bars at the screens' tops, the backdrop of Settings' panel over
 * the app; the rings that cut a gap to it around focused things (the page's grey text: step), and the clock's gaps
 * (Flip's hinge, Day's ring at night); Live chat settings' panel
 * and Move and resize's hint over Settings' example picture, see-through as the sheet's (its colour alone, a style's
 * picture not: the example shows through; over a stream they are the player's, dark). The playlist beside a video keeps
 * the dark one under a light background (the player's look is dark) */
function backgroundRules(color: string, light: boolean, style: string, picture: string): string {
    var n = parseInt(color.slice(1), 16);
    var channels = (n >> 16 & 255) + ', ' + (n >> 8 & 255) + ', ' + (n & 255);
    var ring = ownText(light);
    // (and the Shorts screen's pieces over its video's corners, so they round it in the page's background whatever it is)
    var bars = BARS;
    // (a style: the bars over the screens' tops and the pages over the app show the same picture as the page under
    // them, pinned to the screen, so no band shows where they are; measured on the TV, 2026-11-16: Home's walk no
    // slower. The open rail's shade is stretched open: its own colour, solid)
    return '.by-rail--open .by-rail-shade' + (style ? '' : ', ' + bars) +
        // (a channel's banner, until its picture is there: under the channel's white name and buttons, so a dark one)
        (light ? '' : ', .by-channel-banner') + ' { background-color: ' + color + '; }\n' +
        (style ? bars + ' { background: ' + picture + '; background-attachment: fixed; }\n' : '') +
        // (a following page's bars at the screen's top: the picture drawn the page's size from the bar's corner, not pinned (the
        // pinned one is sized by the real screen, not this 1280 x 720 scaled to it, so each bar drew its own gradient and
        // ended in a hard line under it, seen on the TV 2026-12-11))
        // (and wider than the screen, the gradient carried on past its right edge: the page slides over .2 s as the sidebar
        // opens or closes while --push moves the picture at once, and a picture only the screen's width ended short of
        // it meanwhile, a lighter box round the clock, seen on the TV 2026-12-12)
        (style === 'tint' ? bars.replace(', .by-shorts-corner', '') + ' { background-attachment: scroll; background-size: 1680px 720px; ' +
            // (--push: how far the open sidebar pushes the screen; the picture stays where the page's is)
            'background-position: calc(0px - var(--push, 0px)) 0; background-repeat: no-repeat; }\n' +
            // (the header bands' last pixel row drew the colour without the picture over it, a bright line under them on the
            // TV, seen 2026-12-11: that row left to the page, whose picture is the same)
            '.by-feed-top, .by-search-top, .by-channel-top, .by-subs-top, .by-page-top { -webkit-clip-path: inset(0 0 1px 0); clip-path: inset(0 0 1px 0); }\n' +
            // (the header bands' picture a layer under their own (before), moved back by --push as the screen slides, both
            // eased alike: a background-position set at once stood off the page's while the screen moved, an edge along the
            // bands' bottom for .2 s whenever the sidebar opened or closed, seen on the TV 2026-12-12)
            BANDS + ' { background: none; overflow: hidden; isolation: isolate; }\n' +
            BANDS.replace(/,|$/g, ':before$&') + ' { content: \'\'; position: absolute; left: 0; top: 0; width: 1680px; height: 100%; z-index: -1; ' +
            'background: ' + picture + '; background-size: 1680px 720px; background-repeat: no-repeat; ' +
            '-webkit-transform: translate3d(calc(0px - var(--push, 0px)), 0, 0); will-change: transform; ' +
            '-webkit-transition: -webkit-transform .2s ease; }\n' : '') +
        '.by-subs-dot { box-shadow: 0 0 0 3px ' + color + '; }\n' +
        '.by-subs-item-dot { box-shadow: 0 0 0 2px ' + color + '; }\n' +
        '.by-subs-pill--focused { box-shadow: 0 0 0 2px ' + color + ', 0 0 0 5px ' + ring + '; }\n' +
        '.by-library-card--focused { box-shadow: 0 0 0 4px ' + color + ', 0 0 0 7px ' + ring + '; }\n' +
        '.by-peek-ring.by-peek-ring--stage { box-shadow: 0 0 0 6px ' + color + '; }\n' +
        // (the clock's gaps to the page: Flip's hinge, Day's mark at night; themes/youtube.css by-clock-card)
        '.by-clock .by-clock-card:after, .by-clock .by-clock-now--night { background: ' + color + '; }\n' +
        // (the see-through pair, shared: themes/youtube.css by-chatset-panel)
        '.by-settings .by-chatset-panel { background-color: rgba(' + channels + ', ' + (light ? '.85' : '.6') + '); }\n' +
        '.by-settings .by-chatset-hint-text { background-color: rgba(' + channels + ', .9); }\n' +
        (light ? '' : '.by-list-panel--beside { background: ' + color + '; }\n' +
            '.by-list-band { background: linear-gradient(to right, rgba(' + channels + ', 0), rgba(' + channels + ', .82) 64px, rgba(' + channels +
            ', .9)); }\n');
}

/** The bars across the screens' tops (backgroundRules; their snap: app.css by-look-snap) */
var BANDS = '.by-feed-top, .by-search-top, .by-channel-top, .by-subs-top, .by-page-top';
/** Every part over the app that shows the page's picture (backgroundRules) */
var BARS = '.by-search-top, .by-langs, .by-feed-top, .by-question, .by-channel-top, .by-shortcuts, .by-subs-top, .by-page-top, .by-tilepage, ' +
    '.by-settings-backdrop, .by-shorts-corner';
/** What reads the followed video's colour, and the rule that gives it them (setTint) */
var TINTED = '.by-canvas, ' + BARS + ', .bd-tile--focused, .by-colours-now, .by-colours-style-square';
var tintStyle: HTMLStyleElement | null = null;

/** A sidebar of its own colour: its strip's width while closed (short of the 98 px where a focused first tile's ring
 * begins: themes/youtube.css by-section) */
var STRIP = 90;
/** A floating sidebar's gap to the screen's edge (px) */
var FLOAT_GAP = 14;

/** The focused card filled, its words, with a gradient of colour: a panel under the picture that reaches as
 * wide as the focus ring (ui/tile-row.ts RING) and a little under the words; not Movies' wide posters or tiles with
 * their words over the picture (bd-page--bare) */
function tileFillRules(color: string, follows: boolean): string {
    var s = '.bd-page:not(.bd-page--bare) .bd-row:not(.bd-row--wide) .bd-tile--focused';
    // (following the video: the panel is its colour (setTint), a little lighter at the top, deepening towards black at
    // the bottom)
    var back = follows ? 'background-color: var(--tint-hi, ' + away(color, 0.3) + '); background-image: linear-gradient(170deg, rgba(255, 255, 255, .07), rgba(0, 0, 0, 0) 40%, rgba(0, 0, 0, .5)); ' :
        'background: linear-gradient(160deg, ' + away(color, 0.38) + ', ' + away(color, 0.1) + '); ';
    // (the panel starts under the picture, not behind it: a preview's video shows through the page there (NativeVideo). The
    // focus ring's and the picture's bottom corners are square, the ring's sides going straight on into the panel's, one
    // card. It ends with the tile: the row clips anything below, which cut its round corners square)
    var ring = '.bd-page:not(.bd-page--bare) .bd-row:not(.bd-row--wide) .bd-ring:not(.bd-ring--round) .bd-ring-edge';
    var square = ' { border-bottom-left-radius: 0; border-bottom-right-radius: 0; }\n';
    return s + ' { z-index: 0; }\n' +
        ring + square + s + ':not(.bd-tile--round) .bd-tile-frame' + square +
        s + ':before { content: \'\'; position: absolute; z-index: -1; left: -6px; right: -6px; top: 0; top: var(--fh, 0px); bottom: 0; ' +
        // (as tall as the room under the tiles, a short title's card as tall as a long one's)
        'bottom: auto; height: var(--under, calc(100% - var(--fh, 0px))); ' +
        'border-radius: 0 0 18px 18px; ' +
        back + '}\n';
}

/** Home's and the topic screens' search bar and topic pills as one glass capsule, as Google TV's top row is: the search
 * (a magnifier button; the microphone before it where the device can listen) and the topics as plain words after it, the
 * topic of the screen shown a pale pill with dark words, the focused one white with a ring. The capsule, the clock
 * (themes/youtube.css) and the sidebar's logo share one middle line (y 60). The capsule starts at the screen's margin, --cap (104: the rail's
 * pad; bareRules sets the margin Settings › Screens › Auto-hide gives). It is the bar's, the microphone's and the pills'
 * parent that is marked (views/videos.ts SearchBar: by-search--capsule, by-search--voice). Glass only in the MeeTube
 * look (glassy); in every other a plain pill a step from the page's colour, no line round it, as YouTube's (issue #712).
 * The clock's pill is the same */
function capsuleRules(glassy: boolean, light: boolean, text: string): string {
    var fill = glassy ? GLASS_FILL : 'background-color: ' + (light ? 'rgba(0, 0, 0, .06)' : 'rgba(255, 255, 255, .1)') + '; ';
    var edge = glassy ? GLASS_EDGE : 'none';
    var bare = 'background-color: rgba(0, 0, 0, 0); background-image: none; box-shadow: none; color: ' + text + '; }\n';
    var lit = 'box-shadow: 0 0 0 3px ' + (light ? 'rgba(0, 0, 0, .25)' : 'rgba(255, 255, 255, .5)') + ', 0 6px 18px rgba(0, 0, 0, ' + (light ? '.2' : '.4') + '); -webkit-transform: scale(1.06); }\n';
    var cap = '.by-section.by-search--capsule ';
    var voice = '.by-section.by-search--capsule.by-search--voice ';
    var off = ':not([class*="--focused"])';
    var left = function (n: number): string {
        return 'left: calc(var(--cap, 104px) + ' + n + 'px); ';
    };
    return '.by-clock--date { ' + fill + 'box-shadow: ' + edge + '; }\n' +
        cap + '.by-search-pills { left: var(--cap, 104px); top: 32px; height: 56px; padding: 6px 6px 6px 58px; -webkit-box-sizing: border-box; box-sizing: border-box; ' +
            'border-radius: 28px; ' + fill + 'box-shadow: ' + edge + '; }\n' +
        voice + '.by-search-pills { padding-left: 102px; }\n' +
        // (12 px apart: the focused one grows 6% and draws a 3 px ring, 6 to 9 px past its sides, so 4 px let it touch its
        // neighbour; a viewer's photo, 2026-12-19)
        cap + '.by-search-pill { height: 44px; line-height: 44px; margin-right: 12px; padding: 0 22px; vertical-align: top; font-size: 20px; ' +
            '-webkit-transition: -webkit-transform .12s ease-out; }\n' +
        cap + '.by-search-pill:last-child { margin-right: 0; }\n' +
        cap + '.by-search-pill' + off + ' { ' + bare +
        cap + '.by-search-pill--on' + off + ' { ' + (light ? 'background-color: #23272e; color: #fff; box-shadow: 0 2px 8px rgba(0, 0, 0, .2)' :
            'background-color: #e3e8f1; color: #14171c; box-shadow: inset 0 1px 0 #fff, 0 2px 8px rgba(0, 0, 0, .3)') + '; }\n' +
        cap + '.by-search-pill--focused { ' + lit +
        cap + '.by-search-bar { ' + left(6) + 'top: 38px; width: 44px; height: 44px; padding: 0; border-radius: 22px; z-index: 1; ' +
            '-webkit-transition: -webkit-transform .12s ease-out; }\n' +
        voice + '.by-search-bar { ' + left(50) + '}\n' +
        cap + '.by-search-bar span { display: none; }\n' +
        cap + '.by-search-glyph { display: block; }\n' +
        cap + '.by-search-bar' + off + ' { ' + bare +
        cap + '.by-search-bar--focused { ' + lit +
        cap + '.by-search-mic { display: none; ' + left(6) + 'top: 38px; padding: 10px; z-index: 1; -webkit-transition: -webkit-transform .12s ease-out; }\n' +
        voice + '.by-search-mic { display: block; }\n' +
        cap + '.by-search-mic' + off + ' { ' + bare +
        cap + '.by-search-mic--focused { ' + lit;
}

/** The glass of the MeeTube look's pills, as the fill and the edge of one (glassRules, capsuleRules) */
var GLASS_FILL = 'background-color: rgba(255, 255, 255, .06); background-image: -webkit-linear-gradient(top, rgba(255, 255, 255, .26) 0, rgba(255, 255, 255, .06) 50%, rgba(255, 255, 255, .14) 100%); ';
var GLASS_EDGE = 'inset 0 0 0 1px rgba(255, 255, 255, .28), inset 0 1px 0 rgba(255, 255, 255, .5), 0 6px 18px rgba(0, 0, 0, .28)';

/** The MeeTube look's pills (the topic pills, the search bar and its microphone, the tabs) as glass: a see-through white
 * fill lit from above, a fine light line round the edge, a bright line along the top and a soft shadow under. No blur
 * (a blurred backdrop costs the TV too much and cannot reach the video); the focused one stays solid white (the
 * stylesheet's) and the chosen topic keeps its ring */
function glassRules(): string {
    var on = ':not([class*="--focused"])';
    var fill = GLASS_FILL;
    var edge = GLASS_EDGE;
    return ['.by-search-mic', '.by-search-bar', '.by-search-pill', '.by-tab'].map(function (n) {
        return n + on;
    }).join(',\n') + ' { ' + fill + 'box-shadow: ' + edge + '; }\n' +
        '.by-search-pill--on' + on + ' { box-shadow: inset 0 0 0 2px rgba(255, 255, 255, .85), ' + edge.slice(edge.indexOf('inset 0 1px')) + '; }\n' +
        '.by-tab--chosen' + on + ' { background-color: rgba(255, 255, 255, .2); }\n';
}

/** The ring in Google's colours round the sidebar's logo (its :after), but its corners */
var LOGO_RING = "content: ''; position: absolute; left: -4px; top: -4px; right: -4px; bottom: -4px; padding: 4px; " +
    'background: conic-gradient(#4285f4, #ea4335, #fbbc05, #34a853, #4285f4); ' +
    '-webkit-mask: linear-gradient(#000, #000) content-box, linear-gradient(#000, #000); -webkit-mask-composite: xor; ' +
    'mask: linear-gradient(#000, #000) content-box exclude, linear-gradient(#000, #000); pointer-events: none; ';

/** The ring turning for 2 seconds at OK on the logo, in every look, also with its menu open (views/rail.ts spin). A
 * square logo's would stick out, so it stays */
var SPIN_RULES = '.by-rail-logo--round[data-spin] { box-shadow: none; }\n' +
    '.by-rail-logo--round[data-spin]:after { border-radius: 34px; ' + LOGO_RING +
    '-webkit-animation: by-glow-turn 1s linear 2; animation: by-glow-turn 1s linear 2; }\n';

/** The sidebar (the rail) in a colour of its own: its strip, open and closed, and its divider and focus dark or light
 * for that colour, whatever the page's (the highlight, if set, then draws its focus); its names and icons: sidebarText.
 * The strip is STRIP wide, and the logo and the icons stand in its middle */
function sidebarRules(color: string, style: string, floats?: boolean, seeThrough?: boolean): string {
    var light = isLight(color);
    var focus = ownText(light);
    var onFocus = ownText(!light);
    var picture = styleCss(style, color, 1);
    var shift = (metrics().rail.width - STRIP) / 2;
    // (closed: the strip under the icons only, so a focused tile's ring beside it shows whole; open: all of it. A
    // style: its picture the strip's size, no repeat; open, the whole shade's)
    var strip = style ? picture + ' 0 0 / ' + STRIP + 'px 100% no-repeat' : 'linear-gradient(to right, ' + color + ' ' + STRIP + 'px, rgba(0, 0, 0, 0) ' +
        STRIP + 'px)';
    // (floating: the shade is a rounded panel of the sidebar's colour, lit from above, a line round its edge, clear of the
    // screen's edges; the icons stand in its middle as the stylesheet has them (no shift). Open, it is as wide as the
    // fitted names (setRailWidth), a width as a scale would stretch its corners)
    var glass = 'linear-gradient(180deg, ' + (light ? 'rgba(255, 255, 255, .55), rgba(255, 255, 255, .2)' : 'rgba(255, 255, 255, .12), rgba(255, 255, 255, .03)') +
        '), ' + (style ? picture : seeThrough ? 'rgba(' + channelsOf(color) + ', .5)' : color);
    var panel = '.by-rail-shade { left: ' + FLOAT_GAP + 'px; top: 96px; height: ' + (720 - 96 - 14) + 'px; width: ' + (metrics().rail.width - 2 * FLOAT_GAP) +
        'px; border-radius: 34px; border: 1px solid ' + (light ? 'rgba(0, 0, 0, .12)' : 'rgba(255, 255, 255, .16)') + '; background: ' + glass + '; ' +
        '-webkit-transition: width .2s ease; will-change: auto; }\n' +
        '.by-rail--open .by-rail-shade { background: ' + glass + '; }\n' +
        // (edit mode: its title and rows start above the closed panel's top, so the panel does too)
        '.by-rail--edit .by-rail-shade { top: 62px; height: ' + (720 - 62 - 14) + 'px; }\n' +
        // (the focus a capsule, its ends concentric with the panel's corners: the stylesheet's 12 px corners poked out
        // past the panel's round top)
        '.by-rail-item { border-radius: 26px; }\n' +
        '.by-rail--edit .by-rail-item { border-radius: 21px; }\n';
    return (floats ? panel : '.by-rail-shade { background: ' + strip + '; }\n' +
        '.by-rail--open .by-rail-shade { background: ' + picture + '; }\n') +
        // (themes/youtube.css stands them in the middle of the rail (metrics rail.width, 104 px), where YouTube's TV app
        // has them, which has no strip: on this narrower one they stood 7 px right of its middle, Arcade's icons 60 of the
        // screen's pixels from its left edge and 39 from its right, seen on the TV, 2026-11-17; now 50 and 49. Moved by
        // a margin, the stylesheet's own `left` as it is (not a transform: the open rail's items move up by one), their
        // names and the line between them with them, the logo's menu as far from it as before)
        '.by-rail-item, .by-rail-divider, .by-rail-logo, .by-rail-drop { margin-left: ' + (floats ? 0 : -shift) + 'px; }\n' +
        '.by-rail-divider { background: ' + (light ? 'rgba(0, 0, 0, .1)' : '#3f3f3f') + '; }\n' +
        '.by-rail-logo--none.by-rail-logo--focused { background-color: ' + (light ? 'rgba(0, 0, 0, .06)' : 'rgba(255, 255, 255, .12)') + '; }\n' +
        '.by-rail-item--focused { background-color: ' + focus + '; color: ' + onFocus + '; }\n' +
        '.by-rail--open .by-rail-item--focused { color: ' + onFocus + '; }\n' +
        // (the logo's ring in Google's colours instead of the focus colour, where the white one was: a 4 px band masked out
        // of a conic gradient, rounded as the logo)
        '.by-rail-logo--focused { box-shadow: none; }\n' +
        '.by-rail-logo--focused:after { border-radius: 14px; ' + LOGO_RING + '}\n' +
        '.by-rail-logo--round.by-rail-logo--focused:after { border-radius: 34px; }\n';
}

/** The sidebar's names and icons in text (the automatic one for a sidebar of its own colour: autoText; Settings › Theme ›
 * Colours › Text's "Sidebar too": the text's), those the stylesheet draws grey (an entry not the current one) in their
 * step (step) on back, the sidebar's weakest part (its own colour's, else the page's); the focused entry the sidebar's
 * or the highlight's (made from the stylesheet: highlight.gen.ts RAIL_TEXT_RULES) */
function sidebarText(text: string, back: string): string {
    return stepRules(RAIL_TEXT_RULES.split('$X').join(text), text, back) + '\n';
}

/** The focus drawn in color (Settings › Theme › Colours › Highlight): every rule that draws it on the page (made from
 * the stylesheet: highlight.gen.ts), the text on it the one that reads best and its grey text that same text softened
 * (YouTube's grey on its white box would hardly show on a colour), the gap a ring cuts to the page in the page's colour
 * (page) */
function highlightRules(color: string, page: string): string {
    var text = textOn(color);
    var grey = text === '#000000' ? 'rgba(0, 0, 0, .68)' : 'rgba(255, 255, 255, .78)';
    return HIGHLIGHT_RULES.split('$H').join(color).split('$T').join(text).split('$G').join(grey).split('$B').join(page) + '\n';
}

/** Settings › Theme › Colours › Inputs or Buttons: their rules (made from the stylesheet: highlight.gen.ts INPUT_RULES,
 * BUTTON_RULES) in color drawn in style (styleCss; '' solid), a state drawn lighter or darker by the stylesheet's step
 * in that colour; the text on them the page's text where it reads there (4.5:1, on the style's part it reads least
 * on), else the black or white that reads best; their grey text that text softened */
function inputRules(rules: string, color: string, style: string, text: string): string {
    var back = style ? weakest(style, color) : color;
    var on = contrast(text, back) >= 4.5 ? text : textOn(back);
    return rules.replace(/\$I([+-]\d+)?/g, function (all: string, by?: string) { return styleCss(style, by ? shifted(color, +by) : color, 0.5); })
        .split('$T').join(on).split('$G').join(mix(on, back, 0.35)) + '\n';
}

/** A colour's red, green and blue, as rgba() takes them */
export function channelsOf(color: string): string {
    var n = parseInt(color.slice(1), 16);
    return (n >> 16 & 255) + ', ' + (n >> 8 & 255) + ', ' + (n & 255);
}

/** Settings › Theme › Colours › Progress bar: the bars YouTube draws red (the player's and its marker, Shorts', the watch
 * page's and its knob, the watched part under a tile: made from the stylesheet, highlight.gen.ts PROGRESS_RULES) in
 * color, a see-through one as see-through */
function progressRules(color: string): string {
    return PROGRESS_RULES.replace(/\$P(?:@([\d.]+))?/g, function (all: string, alpha: string) {
        return alpha ? 'rgba(' + channelsOf(color) + ', ' + alpha + ')' : color;
    }) + '\n';
}

/** Settings › Theme › Colours › Buffered part: the bars' buffered stretch (the player's and the watch page's, and the
 * Colours page's model of them: made from the stylesheet, highlight.gen.ts LOADED_RULES) in color, see-through as the
 * sheet's white where seeThrough (the bars' colour: Same as progress bar), else as chosen */
function loadedRules(color: string, seeThrough: boolean): string {
    return LOADED_RULES.replace(/\$L(?:@([\d.]+))?/g, function (all: string, alpha: string) {
        return alpha && seeThrough ? 'rgba(' + channelsOf(color) + ', ' + alpha + ')' : color;
    }) + '\n';
}

/** A colour by from a panel's (color) as shifted makes it, kept on the panel's side of the cut (the text that reads on the
 * panel reads on it): YouTube's comment card #363636 on its #171717 is 31 lighter */
function panelStep(color: string, by: number): string {
    var c = shifted(color, by);
    return isLight(c) === isLight(color) ? c : shifted(color, -by);
}

/** Settings › Theme › Colours › Player panels: what YouTube draws on its dark greys over a video (the comments, the side
 * panel, the watch page's buttons and Sound panel, Up next, the playlist at the player's side: made from the stylesheet,
 * highlight.gen.ts PANEL_RULES) in color, what is drawn on a panel its step from it (panelStep); the text the page's
 * automatic one on the part of them it reads least on (YouTube's near-white or near-black, else white or black: autoText),
 * its greys in their steps (stepRules); a focus, a hover and the like as the sheet has them on a dark panel, as the light
 * page has them on a light one (the focus a dark box there), what the highlight draws (lit: one is chosen) left to it */
function panelRules(color: string, lit: boolean): string {
    var light = isLight(color);
    var card = panelStep(color, 32);
    var weak = luminance(card) < luminance(color) === light ? card : color;
    var text = autoText(weak);
    var made = panelTemplate(light, lit).replace(/\$P([+-]\d+)?(?:@([\d.]+))?/g, function (all: string, by: string, alpha: string) {
        var c = by ? panelStep(color, +by) : color;
        return alpha ? 'rgba(' + channelsOf(c) + ', ' + alpha + ')' : c;
    });
    return stepRules(made.split('$X').join(text), text, weak) + '\n';
}

/** PANEL_RULES' lines for a light or a dark panel, lit or not (the highlight's), made once each: a colour tried makes
 * only its own values in them */
var panelTemplates: { [which: string]: string } = {};

function panelTemplate(light: boolean, lit: boolean): string {
    var which = (light ? 'L' : 'D') + (lit ? 'H' : '');
    return panelTemplates[which] || (panelTemplates[which] = PANEL_RULES.split('\n').filter(function (line) {
        var only = /^([DLP])(H?):/.exec(line);
        return !only || only[1] === (light ? 'L' : 'D') && !(only[2] && lit);
    }).map(function (line) {
        return line.replace(/^[DL]H?:/, '');
    }).join('\n'));
}

/** The pointer's hover on the player's panels where they are light (a dark one: the sheet's own), as the light page draws
 * it (highlight.gen.ts PANEL_RULES' P: lines): a style of its own, written only as the panels turn light or dark, not at
 * every colour (on the TV a sheet changed with a selector from the pointer's bd-pointer, on html, restyles the whole
 * page: tools/light_theme.mjs whoSelector) */
function panelHover(): string {
    return PANEL_RULES.split('\n').filter(function (line) { return line.indexOf('P:') === 0; }).map(function (line) { return line.slice(2); }).join('\n') + '\n';
}

/** Settings › Theme › Colours › Loading spinner: the signs' art (made from the stylesheet: highlight.gen.ts SIGN_RULES) in
 * the colours chosen (slots: each sign's first, second and third, '' its own; the same for every sign), only the rules
 * with one chosen; each of the art's colours made from the one chosen as it is made from its own (mixed towards white or
 * black, see-through), the others its own */
function signRules(slots: string[]): string {
    var out: string[] = [];
    SIGN_RULES.split('\n').forEach(function (line) {
        var chosen = false;
        var made = line.replace(/\$(\d)([+-][\d.]+)?(?:@([\d.]+))?~([^~]*)~/g, function (all: string, n: string, by: string, alpha: string, own: string) {
            var c = slots[+n - 1];
            if (!c) {
                return own;
            }
            chosen = true;
            var x = by ? mix(c, +by > 0 ? '#ffffff' : '#000000', Math.abs(+by)) : c;
            return alpha ? 'rgba(' + channelsOf(x) + ', ' + alpha + ')' : x;
        });
        if (chosen) {
            out.push(made);
        }
    });
    return out.join('\n') + '\n';
}

/** The inputs' and buttons' own colour (none chosen): YouTube's grey on its page, dark or light */
export function inputGrey(light: boolean): string {
    return light ? '#f2f2f2' : '#303030';
}

/** color with by (-255..255) added to each of its channels; where that would pass black or white, the other way */
function shifted(color: string, by: number): string {
    var n = parseInt(color.slice(1), 16);
    var channels = [n >> 16 & 255, n >> 8 & 255, n & 255];
    var past = channels.some(function (c) { return c + by > 255 || c + by < 0; });
    return '#' + channels.map(function (c) {
        var v = Math.max(0, Math.min(255, c + (past ? -by : by)));
        return (v < 16 ? '0' : '') + v.toString(16);
    }).join('');
}

/** The look's rules, a style element each for the background's, the page's text's (its main text and its grey steps:
 * one list in the stylesheet's order, so that they win and lose among themselves as there), the sidebar's, the inputs',
 * the buttons' and the highlight's, in that order (the later ones win where they meet; STYLE_ORDER), made together once
 * one is needed; each made anew only when what it is made from changed (rulesOf: a key per part; a preview changes one
 * part, applyLook runs at every one). Each rule names a class and none a tag alone:
 * then a change to one element's rules has the browser restyle only the elements of their classes; a rule for html
 * or body had it restyle the whole page at every change (1153 elements, ~50 ms on the TV, 2026-11-16). The page's
 * own colour and the font: pageLook */
var partStyles: HTMLStyleElement[] = [];
var rulesOf = ['', '', '', '', '', '', '', '', '', '', '', '', '', '', ''];
/** The parts' style elements in the page's order: the inputs' (5) and the buttons' (6) before the highlight's (3), which
 * draws their focus; the player's after them all, the bars' (7) and their buffered part's (11), the panels' (8: what of theirs the highlight draws, a
 * side panel's focused line, left to it where one is chosen: panelRules) and the pointer's hover on them (10: panelHover)
 * and the loading sign's (9); Auto-hide's rules for the margins last (12: bareRules, writeBare) */
var STYLE_ORDER = [0, 1, 2, 5, 6, 3, 4, 7, 11, 8, 10, 9, 13, 12, 14];

/** The rules of part i (partStyles' order), made by make ('' none) when its key ('' none) is not the one they were
 * made from */
function setRules(i: number, key: string, make: () => string): void {
    if (key === rulesOf[i]) {
        return;
    }
    rulesOf[i] = key;
    if (!partStyles.length) {
        if (!key) {
            return;
        }
        STYLE_ORDER.forEach(function (n) {
            partStyles[n] = document.head.appendChild(h('style')) as HTMLStyleElement;
        });
    }
    partStyles[i].textContent = key ? make() : '';
}

/** The screen is pushed this much less than the open shade is wide: the closed rail's 104 px less its entries' 22
 * (themes/youtube.css by-rail-item left), as the stylesheet's own width had it (270 px, the screen pushed 188) */
var SHADE_OVER = 82;

/** The open sidebar fitted to its names (views/rail.ts fit): its entries pill wide (px), starting left px from the
 * screen's edge, the same room after them as before; the shade that wide, the screen pushed as far as before for its
 * width (shade less SHADE_OVER). Until it is measured, the stylesheet's own (themes/youtube.css by-rail) */
export function setRailWidth(pill: number, left: number): void {
    var shade = pill + 2 * left;
    // (the screen beside the hidden sidebar pushed for it too: Settings › Screens › Auto-hide's rules, bareRules)
    if (shade !== railShade) {
        railShade = shade;
        writeBare();
    }
    var open = function (width: number): string {
        return railFloat ? '-webkit-transform: none; width: ' + (width - 2 * FLOAT_GAP) + 'px;' : '-webkit-transform: scaleX(' + (width / metrics().rail.width).toFixed(4) + ');';
    };
    var push = 2 * Math.round((shade - SHADE_OVER) / 2);
    setRules(4, pill + ' ' + left + (railFloat ? ' float' : ''), function () {
        return '.by-rail--open .by-rail-item, .by-rail-divider { width: ' + pill + 'px; }\n' +
            '.by-rail--open .by-rail-shade { ' + open(shade) + ' }\n' +
            // (an even push: on whole pixels of a screen 1.5 times the layout, as this TV's 1080p is; at a half pixel
            // the screen behind cost ~11 ms of frames more per open or close, measured on the TV)
            '.by-app--rail .bd-stage { -webkit-transform: translate3d(' + push + 'px, 0, 0); --push: ' + push + 'px; }\n' +
            // (edit mode, views/rail.ts edit: wider, its rows holding an eye at the right, the same room on both sides)
            '.by-rail.by-rail--edit .by-rail-item { width: ' + (metrics().rail.editWidth - 2 * left) + 'px; }\n' +
            '.by-rail--edit .by-rail-shade { ' + open(metrics().rail.editWidth) + ' }\n';
    });
}

/** What the open sidebar was last fitted for (the font, a sidebar of its own colour), what fits it again, and whether
 * a look was tried at the last draw */
var railFor = '';
var railRefit: ((changed: boolean) => void) | null = null;
var railTried = false;

/** fn fits the open sidebar to its names again whenever the look changes what sizes them (changed), and at the end of
 * a look tried (not changed: a fit owed meanwhile, views/rail.ts) */
export function onRailLook(fn: (changed: boolean) => void): void {
    railRefit = fn;
}

/** A look's part, a whole look or text sizes are tried on the app now (Settings' choices and pages over it: the sidebar
 * is closed) */
export function lookTried(): boolean {
    if (sizesTried) {
        return true;
    }
    for (var part in trying) {
        if (trying.hasOwnProperty(part)) {
            return true;
        }
    }
    return false;
}

/** The page's own colour: an empty element under the app the size of the screen (made once a colour is chosen), in
 * that colour ('' the stylesheet's). Not body: once the look's rules had changed, the TV took the next change to
 * body's style as one to its font, which every element inherits, and restyled, laid out and repainted the whole page
 * (~0.45 s, 2026-11-16); a change to this element restyles it alone. The font is on body: a change to it is one to
 * every text anyway. Each set only when it changes (the values the browser reads back are written otherwise) */
var canvas: HTMLElement | null = null;
var pageColor = '';
var pageFont = '';

/** color: the page's own colour, or a style's picture made from it (styleCss) */
function pageLook(color: string, font: string): void {
    if (color !== pageColor) {
        pageColor = color;
        if (!canvas) {
            canvas = h('div', 'by-canvas');
            document.body.insertBefore(canvas, document.body.firstChild);
        }
        // (a look changed, as Home look's does with the screen, at once, the page and its bars together (app.css
        // by-look-snap): eased, one stood round the other as a box for .6 s, seen on the TV 2026-12-12. The tint's own
        // changes (--tint) ease again from the frame after the next)
        var root = document.documentElement;
        root.classList.add('by-look-snap');
        canvas.style.background = color;
        requestAnimationFrame(function () {
            requestAnimationFrame(function () { root.classList.remove('by-look-snap'); });
        });
    }
    if (font !== pageFont) {
        pageFont = font;
        document.body.style.fontFamily = font;
    }
}

/** The chosen font's faces (fontFaces) in an element of their own, made the first time a font of OWN_FONTS is chosen
 * (never switched off with a theme's sheet: its fonts would go with it); written only when the font changes */
var facesEl: HTMLStyleElement | null = null;
var facesOf = '';
function useFaces(id: string): void {
    if (id === facesOf) {
        return;
    }
    var css = fontFaces(id);
    if (!css && !facesEl) {
        return;
    }
    facesOf = id;
    if (!facesEl) {
        // (the page's own script wrote the faces the last start kept for it, keepStartFonts, and asked for their
        // files: that element is this one, and its text is left where it is these faces already: a style element's
        // text set anew makes its faces anew)
        facesEl = document.getElementById(FACES_ID) as HTMLStyleElement | null || document.head.appendChild(h('style')) as HTMLStyleElement;
    }
    if (facesEl.textContent !== css) {
        facesEl.textContent = css;
    }
}

/** How many times a look was given to the screens (applyLook): what is laid out by it (text sizes, a font) may stand
 * elsewhere since the number changed (Settings measures its lists again: views/settings.ts measure) */
var looksApplied = 0;

export function lookApplied(): number {
    return looksApplied;
}

/** Gives the screens the chosen look: the theme's stylesheet or its light one (by the background), the page's colour or
 * style (pageLook), and the rules for a background, a sidebar, a text, a highlight, inputs or buttons that are not the
 * stylesheet's own; the page's text, its grey in steps from it (stepRules), whenever the text or the page is not
 * YouTube's own (none for YouTube's own dark or light look). At the start (applyTheme) the dark stylesheet
 * index.html names is swapped before anything shows: the TV's loading screen stays until the app has drawn (captured
 * 2026-11-15: light Home straight after it), and a script in index.html reading this before the app made every start
 * ~10-20 ms later */
export function applyLook(): void {
    if (!current) {
        return;
    }
    looksApplied++;
    if (filledFor !== prefs()) {
        filledFor = prefs();
        fillNewParts();
    }
    var color = shown('background') || YOUTUBE_DARK;
    var light = isLight(color);
    var style = shown('backgroundStyle');
    var own = color === (light ? YOUTUBE_LIGHT : YOUTUBE_DARK) && !style;
    var side = shown('sidebar');
    var sideStyle = shown('sidebarStyle');
    // (a Home look whose sidebar floats keeps it floating on the other screens too, unless a look shown or tried names
    // its own)
    var home = prefs().homeLook;
    var floats = shown('sidebarFloat') === 'on' || !plain && !trying.hasOwnProperty('sidebarFloat') && !!home &&
        valueOf('sidebarFloat', lookOf(home).parts.sidebarFloat) === 'on';
    var focus = shown('highlight');
    var font = shown('font');
    var picture = styleCss(style, color, 1);
    // (the text: the one chosen, else the automatic one where the stylesheet's own reads too little; a style judged
    // by its weakest part)
    var weak = style ? weakest(style, color) : color;
    var text = shown('text') || autoText(weak);
    // (the sidebar: its own colour, else the page's. Its names and icons: with "Sidebar too", in the text chosen; else
    // (Sidebar too with the text automatic, or a colour of its own) in the automatic text for the sidebar's weakest part
    // (the stylesheet's own where it reads); their steps read on that part. None where that is the stylesheet's own
    // sidebar as it is)
    var sideOwn = !!(side && side !== color || sideStyle || floats);
    var sideColor = side || color;
    var sideBack = sideOwn ? weakest(sideStyle, sideColor) : weak;
    var sideText = shown('sidebarText') && shown('text') || (sideOwn || shown('sidebarText') ? autoText(sideBack) : '');
    if (!sideOwn && own && sideText === ownText(light)) {
        sideText = '';
    }
    showLight(light);
    setRingPops(!own);
    showTextSize();
    useFaces(font);
    keepStartFonts();
    pageLook(own ? '' : picture, font ? FONTS[font] : '');
    setIconStyle(shown('icons'));
    setRailSet(shown('railIcons'));
    setRules(0, own ? '' : color + ' ' + style, function () { return backgroundRules(color, light, style, picture); });
    setRules(1, own && text === ownText(light) ? '' : text + ' ' + weak, function () {
        return stepRules(TEXT_RULES.split('$X').join(text), text, weak) + '\n';
    });
    // (the MeeTube look, a page following the video's colour: its pills and floating sidebar are glass)
    var glassy = style === 'tint' && !light;
    setRules(2, (sideOwn ? sideColor + ' ' + sideStyle + (floats ? ' float' : '') + (floats && glassy ? ' glass' : '') : '') + (sideText ? ' text ' + sideText + ' ' + sideBack : ''), function () {
        return (sideOwn ? sidebarRules(sideColor, sideStyle, floats, floats && glassy) : '') + (sideText ? sidebarText(sideText, sideBack) : '');
    });
    setRules(14, (glassy ? 'glass ' : '') + (light ? 'light ' : '') + text, function () {
        return (glassy ? glassRules() : '') + capsuleRules(glassy, light, text) + SPIN_RULES;
    });
    setRules(3, focus ? focus + ' ' + color : '', function () { return highlightRules(focus, color); });
    // (the inputs, and the buttons: their own colour, else the inputs'; each its own style, on the sheet's grey where
    // only a style is chosen)
    var inputsStyle = shown('inputsStyle');
    var buttonsStyle = shown('buttonsStyle');
    var inputs = shown('inputs') || (inputsStyle ? inputGrey(light) : '');
    var buttons = shown('buttons') || shown('inputs') || (buttonsStyle ? inputGrey(light) : '');
    // (the focused card filled with a gradient of the buttons' colour: Filled cards)
    var wasTinting = tinting;
    tinting = style === 'tint' && !light;
    if (tinting && !wasTinting && tintBegan) {
        tintBegan();
    }
    var fill = shown('tileFill') === 'on' ? buttons || color : '';
    setRules(13, fill ? fill + (tinting ? ' tint' : '') : '', function () { return tileFillRules(fill, tinting); });
    setRules(5, inputs ? inputs + ' ' + inputsStyle + ' ' + text : '', function () { return inputRules(INPUT_RULES, inputs, inputsStyle, text); });
    setRules(6, buttons ? buttons + ' ' + buttonsStyle + ' ' + text : '', function () { return inputRules(BUTTON_RULES, buttons, buttonsStyle, text); });
    // (the player's: the bars, the panels over a video, the loading sign's colours; each the highlight's in force, the
    // panels the background's colour, where that is chosen)
    var lit = focus || ownText(light);
    var progress = shown('progressBar');
    var bar = progress === SAME.progressBar ? lit : progress;
    setRules(7, bar, function () { return progressRules(bar); });
    // (their buffered part: its own colour, else the bars' see-through, else the stylesheet's see-through white)
    var loadedPart = shown('progressLoaded');
    var same = loadedPart === SAME.progressLoaded;
    var loaded = same ? bar || YOUTUBE_RED : loadedPart;
    setRules(11, loaded ? loaded + (same ? ' see-through' : '') : '', function () { return loadedRules(loaded, same); });
    var panels = shown('playerPanels');
    var panel = panels === SAME.playerPanels ? color : panels;
    setRules(8, panel ? panel + (focus ? ' lit' : '') : '', function () { return panelRules(panel, !!focus); });
    setRules(10, panel && isLight(panel) ? 'light' : '', panelHover);
    var signs = SIGN_PARTS.map(function (part) {
        var one = shown(part);
        return one === SAME[part] ? lit : one;
    });
    setRules(9, signs.join('') ? signs.join(' ') : '', function () { return signRules(signs); });
    // (the open sidebar fitted to its names again where what sizes them changed: the font, their text size, or a sidebar
    // of its own colour, whose entries stand further left. Not for a look or text sizes tried: the sidebar is closed
    // meanwhile, and a fit rewrites a stylesheet, which restyles the whole page on the TV, for each font tried and as its
    // letters come; at the try's end only where what is set changed or a fit was owed)
    railFloat = floats;
    var railKey = font + ' ' + sideOwn + ' ' + floats + ' ' + sizeIn(shownSizes(), 'sidebar');
    var tried = lookTried();
    if (!tried && (railKey !== railFor || railTried)) {
        var changed = railKey !== railFor;
        railFor = railKey;
        if (railRefit) {
            railRefit(changed);
        }
    }
    railTried = tried;
    // (the logo: drawn anew in its places alone, and only where the one shown (a look's tried, else the look's on top,
    // else the account's own) is not the one drawn (ui/logo.ts showLogo); at the start, before anything draws it, nothing. Who's watching
    // (plain) leaves it as the account has it)
    showLogo();
}

/** The settings the newer parts were filled in for (fillNewParts: once for each account's, as they are read) */
var filledFor: Prefs | null = null;

/** The parts added since a look was chosen (Inputs and Buttons and their styles, 2026-11-18), given the built-in look's own where every
 * other part is that look's (one who had Midnight gets Midnight's inputs and buttons: else the look no longer matches
 * and shows as Custom). Nothing where either is set already, or no look matches */
function fillNewParts(): void {
    var p = prefs();
    var meetube = LOOKS.filter(function (l) { return l.id === 'meetube'; })[0];
    // (MeeTube's look in its colours before true black: given the new ones. Only where every other part is MeeTube's (one's
    // own look stays as it is) and its inputs and buttons are its old ones or none (an older store: filled below); once
    // given, the old colours no longer match, so nothing to remember)
    var was = LOOK_PARTS.every(function (part) {
        var now = lookPart(part);
        if (part === 'inputs' || part === 'buttons') {
            return !now || now === OLD_MEETUBE[part];
        }
        return part === 'sidebarFloat' || part === 'tileFill' || !!ON_TOP[part] || !!KEPT[part] || now === (OLD_MEETUBE[part] || valueOf(part, meetube.parts[part]));
    });
    if (was) {
        var given: { [part: string]: string } = {};
        for (var part in OLD_MEETUBE) {
            given[part] = lookPart(part as LookPart) ? meetube.parts[part] : '';
        }
        setPrefs(given as Partial<Prefs>);
    }
    // (MeeTube's look as saved before its floating sidebar and filled cards: given them, once; turned off later, they stay off)
    if (!p.cardsFilled) {
        var old = !p.sidebarFloat && !p.tileFill && LOOK_PARTS.every(function (part) {
            return part === 'sidebarFloat' || part === 'tileFill' || !!ON_TOP[part] || !!KEPT[part] || lookPart(part) === valueOf(part, meetube.parts[part]);
        });
        setPrefs(old ? { sidebarFloat: 'on', tileFill: 'on', cardsFilled: true } : { cardsFilled: true });
    }
    var NEW = ['inputs', 'buttons', 'inputsStyle', 'buttonsStyle'];
    if (NEW.some(function (part) { return !!(p as unknown as { [part: string]: string })[part]; })) {
        return;
    }
    var look = LOOKS.filter(function (l) {
        return !!l.parts.inputs && LOOK_PARTS.every(function (part) {
            return NEW.indexOf(part) >= 0 || !!ON_TOP[part] || !!KEPT[part] || lookPart(part) === valueOf(part, l.parts[part]);
        });
    })[0];
    if (look) {
        setPrefs({ inputs: look.parts.inputs, buttons: look.parts.buttons || '', inputsStyle: look.parts.inputsStyle || '',
            buttonsStyle: look.parts.buttonsStyle || '' } as Partial<Prefs>);
    }
}

/** The look's parts shown now: a look's in place of the chosen ones while one is (plainLook); one being tried on the app
 * (tryLook, a whole look: tryWholeLook) in place of the one set */
function shown(part: LookPart): string {
    var fixed = plain || atHome;
    // (a Home look that names no font, icons or floating sidebar keeps the account's: else they went back to the default
    // on Home, the floating sidebar there gone and back again on the other screens)
    if (fixed === atHome && atHome && !atHome.parts[part] && (part === 'font' || part === 'icons' || part === 'railIcons' || part === 'sidebarFloat')) {
        fixed = null;
    }
    return fixed ? valueOf(part, fixed.parts[part] || '') : trying.hasOwnProperty(part) ? valueOf(part, trying[part]) : lookPart(part);
}

/** Sets a part (Settings › Theme › Colours, Font, Icons, Loading spinner) and shows it: what was tried of it ends, the look
 * is kept as Custom if it is one's own (keepCustom), and it is drawn in the frame after the next (also when nothing was
 * being tried: a colour typed, a pointer's click; the loading sign shows only as a video starts: nothing to draw). One of
 * ON_TOP chosen by hand is the account's own, and takes the look's place where one is on top (the look then Custom
 * unless it names the same: matchingLook; the Logo setting's own way: ui/logo.ts chooseLogo). One store write */
export function setLookPart(part: LookPart, value: string): void {
    var changes: { [name: string]: string } = {};
    changes[part] = value;
    var top = ON_TOP[part];
    if (top && prefs()[top]) {
        changes[top] = value;
    }
    setPrefs(changes as Partial<Prefs>);
    delete trying[part];
    keepCustom();
    if (part !== 'startSign') {
        applyLookSoon();
    }
}

/** The parts tried on the app now (Settings › Theme › Colours, Icons: the focus on a colour, a style or a set of icons:
 * views/colour-page.ts, views/icon-page.ts; Theme and Font: the focus on a look or a font), not set */
var trying: { [part: string]: string } = {};

/** Shows a part on the app as value without setting it ('' its own), or the one set again (null); drawn in the frame
 * after the next, several meanwhile once (applyLookSoon). Of the parts Colours, Icons and Font pick on the app: the
 * logo is drawn by ui/logo.ts (a look's tried: tryWholeLook), the loading sign by its own preview
 * (views/sign-preview.ts) */
export function tryLook(part: LookPart, value: string | null): void {
    var was = trying.hasOwnProperty(part) ? trying[part] : null;
    if (value === was) {
        return;
    }
    if (value === null) {
        delete trying[part];
    } else {
        trying[part] = value;
        triedNow = true;
    }
    applyLookSoon();
}

/** A whole look is tried (tryWholeLook) */
var wholeTried = false;

/** Shows the look of these parts on the app without setting it, every part as setLook would set it (one it names
 * not: its own), its logo with it (one it names, else the account's own), or the one set again (null; nothing where
 * none is tried: entering and leaving the looks restyle nothing); drawn in the frame after the next (Settings › Theme
 * › Theme: the focus on a look) */
export function tryWholeLook(parts: { [part: string]: string } | null): void {
    if (!parts && !wholeTried) {
        return;
    }
    wholeTried = !!parts;
    LOOK_PARTS.forEach(function (part) {
        if (KEPT[part]) {
            return;
        }
        if (parts) {
            trying[part] = parts[part] || '';
        } else {
            delete trying[part];
        }
    });
    if (parts) {
        triedNow = true;
    }
    tryLogo(parts ? valueOf('logo', parts.logo) || prefs().logo : null);
    applyLookSoon();
}

/** The text sizes shown on the app in place of the ones set while Settings › Theme › Text size changes them
 * (views/text-size-page.ts), not set; null: none */
var sizesTried: TextSizes | null = null;

/** Shows the text sizes sizes on the app without setting them, or the ones set again (null); drawn in the frame after
 * the next (each kind whose size changed written anew, the screen behind Settings spaced for them: showTextSize) */
export function tryTextSizes(sizes: TextSizes | null): void {
    if (sizes === null ? !sizesTried : sizesTried && sameSizes(sizes, sizesTried)) {
        return;
    }
    sizesTried = sizes === null ? null : keptSizes(sizes);
    if (sizes !== null) {
        triedNow = true;
    }
    // (the room as the sizes shown now give it at once: a screen made before the frame that draws them (one shown as
    // Settings hides) is laid out for it, not for the one tried before)
    takeRoom();
    applyLookSoon();
}

/** The room for the text by tiles (space, its key, the metrics and tiles made with it) as the text sizes shown give it,
 * where that is another (showTextSize writes their rules in the frame after the next) */
function takeRoom(): void {
    if (!current) {
        return;
    }
    var room = tileSpace(shownSizes(), current.metrics.list.tile.h);
    var key = roomKey(room);
    if (key !== spaceRoom) {
        space = room;
        spaceRoom = key;
        spaced = null;
    }
}

/** Whether text sizes are tried now (tryTextSizes) */
export function sizesTrying(): boolean {
    return !!sizesTried;
}

/** The text sizes shown: those tried, else those set */
export function shownSizes(): TextSizes {
    return sizesTried || prefs().textSizes;
}

/** Told when a look's part is tried (main.ts: the screens out of view taken out of the display meanwhile), in the
 * frame that draws it (applyLookSoon), not in the key's: that frame restyles the app anyway; triedNow: to be told */
var onTry: (() => void) | null = null;
var triedNow = false;
export function onTrying(fn: () => void): void {
    onTry = fn;
}

/** The look shown in place of the chosen one ("Who's watching?": the TV's, not one account's: a look of Theme's, built-in
 * or saved, unless the account says its own: Settings › Theme › Who's watching); null: the chosen one. Its colours,
 * font and icons only: the logo and the loading sign stay the account's as set (none of them shows there: pages hide
 * the rail, and no video starts) */
var plain: Look | null = null;

/** Who's watching's dark look of its own (made from the dark sheets: highlight.gen.ts WHO_RULES; their font, WHO_FONT)
 * in a style element put in once, the first time it is wanted (main.ts whoLook): at the head's end, before anything
 * carries by-who-dark, so that putting it in restyles nothing; then by-who-dark on a screen draws it so, and nothing
 * else on the page changes */
var whoSheet = false;
export function useWhoDark(): void {
    if (!whoSheet) {
        whoSheet = true;
        var el = h('style');
        el.textContent = WHO_RULES + '\n.by-who-dark { font-family: ' + WHO_FONT + '; }\n';
        document.head.appendChild(el);
    }
}

/** Look id (one of allLooks; one no longer listed: the first) shown in place of the chosen one (null: the chosen one
 * again), at once */
export function plainLook(id: string | null): void {
    var look = id === null ? null : lookOf(id);
    if ((plain ? plain.id : null) !== (look ? look.id : null)) {
        plain = look;
        applyLook();
    }
}

/** The look Home is shown in (Settings › Theme › Home look: one of the looks, '' the app's own), while Home is on the
 * screen: the other screens and the player stay in the look the account chose. Who's watching's look (plain) comes
 * first. Home goes on (on) or off as the screen changes (main.ts updateMenu), drawn at once */
var atHome: Look | null = null;
export function homeScreen(on: boolean): void {
    var id = on ? prefs().homeLook : '';
    var look = id ? lookOf(id) : null;
    if ((atHome ? atHome.id : null) !== (look ? look.id : null)) {
        atHome = look;
        applyLook();
    }
}

/** A look: its id, name and line, and the parts it sets (every other part its own: '') */
export interface Look {
    id: string;
    name: string;
    note: string;
    parts: { [part: string]: string };
}

/** The looks (Settings › Theme › Theme sets one's parts in one go; Settings › Theme › Who's watching shows one there):
 * YouTube's dark and light. A look added here is offered in both. Each names its loading sign and, but YouTube's, its
 * logo (YouTube's logo is a trademark: the account's own shows under YouTube's looks), shown on top of the account's own
 * (ON_TOP) */
/** MeeTube's look's colours before true black (2026-11-16 to 2026-12-11): stores in them are given the new ones (fillNewParts) */
var OLD_MEETUBE: { [part: string]: string } = { background: '#0d0d12', sidebar: '#1a1a20', inputs: '#2a2a30', buttons: '#34343b' };

export var LOOKS: Look[] = [
    // (the app's maker's own, 2026-11-16; true black, the focused video's colour glowing out of it, 2026-12-11: OLD_MEETUBE)
    { id: 'meetube', name: 'StreamCloud', note: tr('StreamCloud\'s default look: the page takes the colour of the video in focus, a glass rail'),
        parts: { background: '#000000', backgroundStyle: 'tint', sidebar: '#000000', sidebarFloat: 'on', tileFill: 'on', inputs: '#1a1a1a', buttons: '#262626', logo: 'default', startSign: 'channel' } },
    { id: 'dark', name: tr('YouTube dark'), note: tr('YouTube\'s own dark colours'), parts: { background: YOUTUBE_DARK, startSign: 'youtube' } },
    { id: 'light', name: tr('YouTube light'), note: tr('YouTube\'s own light colours'), parts: { background: YOUTUBE_LIGHT, startSign: 'youtube' } },
    { id: 'red', name: tr('Red'), note: tr('black, with a bright red accent'),
        parts: { background: '#000000', highlight: '#b10c0a', inputs: '#262626', buttons: '#3a1517', logo: 'default', startSign: 'channel' } },
    // (each a mix of the parts a look has, made with the customisation options all of them)
    { id: 'midnight', name: 'Midnight', note: tr('a deep blue night with a soft glow, Apple-style letters and Fruit icons'),
        parts: { background: '#0b1222', backgroundStyle: 'glow', sidebar: '#0e1830', sidebarStyle: 'glow', highlight: '#4f8cff', text: '#e8eeff', inputs: '#1c2b4a', buttons: '#2a4170', buttonsStyle: 'glow',
            sidebarText: 'on', font: 'inter', icons: 'soft', railIcons: 'soft', startSign: 'midnight' } },
    { id: 'arcade', name: 'Arcade', note: tr('an old game console: pixel letters and pixel icons on a dotted purple'),
        parts: { background: '#14002b', backgroundStyle: 'dots', sidebar: '#1c0040', sidebarStyle: 'blend', highlight: '#ff2e88', text: '#ffe066', inputs: '#33105e', buttons: '#4a1a7a', buttonsStyle: 'blend',
            sidebarText: 'on', font: 'pixel', icons: 'pixel', railIcons: 'pixel', startSign: 'arcade' } },
    { id: 'vhs', name: 'VHS', note: tr('a video recorder\'s screen: its green letters on fine black lines'),
        parts: { background: '#0c0c0c', backgroundStyle: 'lines', sidebar: '#101010', sidebarStyle: 'fade', highlight: '#2fae5a', text: '#9cf2b0', inputs: '#15281b', buttons: '#1f3a27', buttonsStyle: 'fade',
            sidebarText: 'on', font: 'vcr', icons: 'vhs', railIcons: 'vhs', startSign: 'vhs' } },
    { id: 'mission', name: 'Mission Control', note: tr('a space centre\'s screens: clean letters, glass icons, the elements in the sidebar'),
        parts: { background: '#071318', backgroundStyle: 'fade', sidebar: '#0a1c24', sidebarStyle: 'fade', highlight: '#00d1ff', text: '#d9f6ff', inputs: '#0f2c36', buttons: '#164150', buttonsStyle: 'fade',
            font: 'space', icons: 'glass', railIcons: 'elements', startSign: 'mission' } },
    { id: 'paper', name: 'Paper', note: tr('warm paper and dark ink, in letters made to read easily'),
        parts: { background: '#f5efe4', sidebar: '#ece3d3', highlight: '#c2410c', text: '#2b2118', inputs: '#e5d9c4', buttons: '#d9c9ad', font: 'atkinson', icons: 'outline', railIcons: 'soft',
            startSign: 'paper' } }
];

/** Looks kept but off for now (not offered in Theme or Who's watching; one chosen falls back as an unknown look does):
 * Cinema; back on: its entry into LOOKS and its logo into
 * ui/logo.ts LOGOS */
export var OFF_LOOKS: Look[] = [
    { id: 'cinema', name: 'Cinema', note: tr('red velvet and gold lights, a film poster\'s letters, solid icons and 3D objects in the sidebar'),
        parts: { background: '#1a0507', backgroundStyle: 'blend', sidebar: '#120304', sidebarStyle: 'glow', highlight: '#e8b04b', text: '#f3e6d0', inputs: '#33100f', buttons: '#4a1517', buttonsStyle: 'blend',
            sidebarText: 'on', font: 'oswald', icons: 'solid', railIcons: 'iso', startSign: 'cinema' } }
];

/** Settings › Theme › Who's watching: the account's own look there (not one of LOOKS) */
export var MINE = 'mine';

/** Every part a look sets (the ones it does not name to their own: '', but ON_TOP's) */
export var LOOK_PARTS: LookPart[] = ['background', 'sidebar', 'highlight', 'text', 'inputs', 'buttons', 'inputsStyle', 'buttonsStyle', 'font', 'icons', 'railIcons', 'backgroundStyle',
    'sidebarStyle', 'sidebarText', 'sidebarFloat', 'tileFill', 'progressBar', 'progressLoaded', 'signColour', 'signColour2', 'signColour3', 'playerPanels', 'tileSizes', 'logo', 'startSign'];

/** A saved look's id: this and when it was saved */
export var SAVED = 'saved:';

/** The account's saved looks as stored (prefs savedLooks), those that are one (an old or broken store: none of it) */
export function savedLooks(): { id: string; name: string; parts: { [part: string]: string } }[] {
    var saved = prefs().savedLooks;
    return (saved instanceof Array ? saved : []).filter(function (l) {
        return l && typeof l.id === 'string' && l.id.indexOf(SAVED) === 0 && typeof l.name === 'string' && l.parts && typeof l.parts === 'object';
    });
}

/** The looks to choose from: the built-in ones (LOOKS), then the account's saved ones */
export function allLooks(): Look[] {
    return LOOKS.concat(savedLooks().map(function (l) { return { id: l.id, name: l.name, note: '', parts: l.parts }; }));
}

/** The look with this id (one no longer listed: the first) */
export function lookOf(id: string): Look {
    return allLooks().filter(function (l) { return l.id === id; })[0] || LOOKS.filter(function (l) { return l.id === 'dark'; })[0];
}

/** The parts as set now, each by name ('' its own; the background none: YouTube's dark; the logo and the loading sign
 * always named, as shown: the look's on top, else the account's own) */
export function lookParts(own?: boolean): { [part: string]: string } {
    var parts: { [part: string]: string } = {};
    LOOK_PARTS.forEach(function (part) {
        // (own: one's own look (Custom) names none of KEPT)
        if (!(own && KEPT[part])) {
            parts[part] = part === 'background' ? background() : KEPT[part] ? valueOf(part, prefs()[part] || NAMED_DEFAULT) : lookPart(part);
        }
    });
    return parts;
}

/** The look MeeTune opens in, the nearest of its three to the one Home shows: 'light', 'meetube' (the page follows the
 * picture focused) or 'dark' */
export function meetuneLook(): string {
    var home = prefs().homeLook;
    var parts: { [part: string]: string | undefined } = home ? lookOf(home).parts : lookParts();
    return isLight(parts.background || YOUTUBE_DARK) ? 'light' : parts.backgroundStyle === 'tint' ? 'meetube' : 'dark';
}

/** Sets every part of the look to parts' (Settings › Theme › Theme: a look chosen, Custom, a theme saved): those not
 * named to their own; ON_TOP's on top of the account's own (not named: none, the account's own shows), a logo no longer
 * there the first (ui/logo.ts logoValue). One store write, with also's settings in it (a theme saved: the list of saved
 * ones); drawn by applyLook (applyLookSoon), the logo in its places alone. A whole look tried ends (tryWholeLook: drawn
 * after, it would be over the one set) */
export function setLook(parts: { [part: string]: string }, also?: Partial<Prefs>): void {
    var all: { [name: string]: unknown } = {};
    for (var name in also || {}) {
        all[name] = (also as { [name: string]: unknown })[name];
    }
    LOOK_PARTS.forEach(function (part) {
        var top = ON_TOP[part];
        if (KEPT[part]) {
            // (named: as kept, NAMED_DEFAULT and anything broken '', the default)
            if (parts[part]) {
                all[part] = keptTiles(parts[part]);
            }
            return;
        }
        all[top || part] = top ? valueOf(part, parts[part]) : parts[part] || '';
    });
    setPrefs(all as Partial<Prefs>);
    tryWholeLook(null);
}

/** The look whose every part is as set now ('' none: the look is one's own). ON_TOP's by the look's on top: a look
 * is the one set where it names the one on top (one naming none: where none is); else only where nothing it would show
 * differs: none on top, whatever it names (one who never chose a look has YouTube dark, which names YouTube's spinner,
 * and the account's own sign), and, naming none, the one on top the account's own (Custom with the account's own logo,
 * and a theme saved before a look named one). One chosen by hand where a look's is on top takes its place there
 * (setLookPart), so a look naming another is no longer the one set. Of several, the one naming the most of those as they
 * are on top (YouTube dark chosen: it, not a saved theme of its colours naming one's own logo) */
export function matchingLook(): string {
    var now = lookParts();
    var on: { [part: string]: string } = {};
    var own: { [part: string]: string } = {};
    for (var part in ON_TOP) {
        on[part] = valueOf(part, prefs()[ON_TOP[part]]);
        own[part] = valueOf(part, prefs()[part as LookPart]);
    }
    var at = '';
    var most = -1;
    allLooks().forEach(function (look) {
        var named = 0;
        var same = LOOK_PARTS.every(function (part) {
            var value = valueOf(part, look.parts[part]);
            if (KEPT[part]) {
                // (named as they are: that look rather than one that names none)
                named += value ? 1 : 0;
                return !value || value === now[part];
            }
            if (ON_TOP[part]) {
                if (value === on[part]) {
                    named++;
                    return true;
                }
                return !on[part] || !value && on[part] === own[part];
            }
            return now[part] === (value || (part === 'background' ? YOUTUBE_DARK : ''));
        });
        if (same && named > most) {
            at = look.id;
            most = named;
        }
    });
    return at;
}

/** parts without those a look sets only where it names them (KEPT): one's own look (Custom) keeps the tile sizes as
 * they are, as a built-in look does; only a saved look carries them */
function customParts(parts: { [part: string]: string }): { [part: string]: string } {
    var out: { [part: string]: string } = {};
    for (var part in parts) {
        if (!KEPT[part]) {
            out[part] = parts[part];
        }
    }
    return out;
}

/** One's own look (Custom), as kept (keepCustom), without what it no longer carries (KEPT: one kept by an older build
 * named the tile sizes); null: none */
export function customLook(): { [part: string]: string } | null {
    var kept = prefs().customLook;
    return kept ? customParts(kept) : null;
}

/** After a part was set: a look that is none of the looks is kept as the account's Custom, to come back to after
 * trying another (Settings › Theme › Theme) */
export function keepCustom(): void {
    if (matchingLook()) {
        return;
    }
    var now = lookParts(true);
    if (JSON.stringify(now) !== JSON.stringify(prefs().customLook)) {
        setPref('customLook', now);
    }
}

/** Gives the screens the chosen look in the frame after the next (Settings › Theme's OK: the choice's checkmark is
 * drawn first, at once, and the look's redraw comes after it); several asked meanwhile apply once */
export function applyLookSoon(): void {
    if (lookFrame) {
        return;
    }
    lookFrame = requestAnimationFrame(function () {
        lookFrame = requestAnimationFrame(function () {
            lookFrame = 0;
            if (triedNow) {
                triedNow = false;
                if (onTry) {
                    onTry();
                }
            }
            applyLook();
        });
    });
}

var lookFrame = 0;

/** The theme's light colours (themes/<id>-light.css, made by tools/light_theme.mjs: its colours alone) over its own
 * sheet, which stays: added once a light look is shown or Settings shows the looks (prepareSheets), then switched on
 * and off by its disabled. Not by media: a change to a link's media had the TV load the theme's sheets anew, the page
 * without them for ~0.6 s, everything out of place (2026-11-16); disabled loads nothing, and a swap changes colours
 * only */
var lightSheet: HTMLLinkElement | null = null;

/** The light colours on (the sheet added if not yet there) or off. A sheet that has loaded is switched by its own
 * disabled, on every engine. The link's is for one that has not: off, it keeps a web view of today from making the
 * sheet at all (the TV's Chrome 38 makes and applies it all the same: lightOn below). It is never switched on by the
 * link: a web view of today makes no sheet for a link switched on after its file came, and drops one it had (the
 * light look chosen in Settings stayed dark until the app's next start, Android, 2026-11-25), so a link without a
 * sheet that was switched off is added anew */
function showLight(on: boolean): void {
    if (!lightSheet) {
        if (!on) {
            return;
        }
        lightSheet = addLight();
    }
    lightOn = on;
    var link = lightSheet;
    var sheet = link.sheet;
    if (sheet) {
        if (sheet.disabled === on) {
            sheet.disabled = !on;
        }
    } else if (!link.disabled) {
        if (!on) {
            link.disabled = true;
        }
    } else if (on) {
        lightSheet = addLight();
        if (link.parentNode) {
            link.parentNode.removeChild(link);
        }
    }
}

/** Whether the light sheet is to be on: set again on its sheet once it has loaded (the TV's Chrome 38 lets a link
 * switched off before its file came apply it all the same, its disabled still saying true: seen 2026-11-16, a dark
 * colour of one's own drawn with the light sheet's dark text after Settings had loaded it) */
var lightOn = false;

/** The theme's light sheet, added right after its own (before the look's rules, which must come after both) */
function addLight(): HTMLLinkElement {
    var link = h('link') as HTMLLinkElement;
    link.rel = 'stylesheet';
    link.href = 'themes/' + current!.id + '-light.css';
    link.onload = function (): void {
        if (link.sheet) {
            link.sheet.disabled = !lightOn;
        }
    };
    var main = document.getElementById('theme-css');
    if (main && main.parentNode) {
        main.parentNode.insertBefore(link, main.nextSibling);
    } else {
        document.head.appendChild(link);
    }
    return link;
}

/** Settings shows the looks (its Theme settings): the light sheet's link added now, off while the look is dark, so
 * that its file is loaded and parsed by the time a light look is chosen and the change only switches the sheet on
 * (the colours change 3 frames after OK, the first time as later: Android 16's web view 143, 2026-11-25; Android
 * 5.1's web view 39 makes the sheet the same way). An engine that makes no sheet for a link that is off loads the
 * file at the first light look instead (showLight adds the link anew) */
export function prepareSheets(): void {
    if (current && !lightSheet) {
        lightOn = isLight(lookPart('background') || YOUTUBE_DARK);
        lightSheet = addLight();
        if (!lightOn) {
            lightSheet.disabled = true;
        }
    }
}

/** The current theme's sizes, with the room for the text by tiles at the text sizes shown (spacedMetrics) */
export function metrics(): Metrics {
    if (!current) {
        throw new Error('no theme applied');
    }
    return space.under || space.beside || space.head ? spacedMetrics(current) : current.metrics;
}

/** The room the text by tiles takes beyond the stylesheet's own at the text sizes shown (ui/text-sizes.ts tileSpace),
 * and the titles', the lines' and the rows' names' sizes it was worked out for; the layout shown and the one set when
 * the screens were laid out last, each that room and the tile sizes (Settings › Theme › Tile size) as a key (null
 * before the first look is applied); what lays the screens out anew when either changes (main.ts; behind: only the
 * screen behind Settings, as text or tile sizes are tried) */
interface Room {
    under: number;
    beside: number;
    head: number;
}
var space: Room = { under: 0, beside: 0, head: 0 };
var spaceTitles = 0;
var spaceDetails = 0;
var spaceRows = 0;
var laidShown: string | null = null;
var laidSet: string | null = null;
var textAnew: ((behind: boolean) => void) | null = null;

export function onTextSize(fn: (behind: boolean) => void): void {
    textAnew = fn;
}

/** The layout a screen is made for, as a key (the same: its rows stand as they are): the room the text by tiles takes
 * at the text sizes shown, and its tiles' sizes as shown (screen: the screen whose sizes it takes; none: a screen of no
 * such tiles, or Search, which takes them with its next results) */
export function spaceKey(screen?: TileScreen): string {
    return screen ? screenTiles(screen).layout : spaceRoom;
}

/** The room as a key (roomKey: kept as space changes) */
var spaceRoom = '0 0 0';

/** The room the text by tiles takes at the text sizes set, as a key (an account's: main.ts ownSettings) */
export function setSpaceKey(): string {
    return roomKey(tileSpace(prefs().textSizes, current!.metrics.list.tile.h));
}

function roomKey(room: Room): string {
    return room.under + ' ' + room.beside + ' ' + room.head;
}

/** Each kind's rules as written (ui/text-sizes.ts kindRules), in a style element of its own made the first time it is
 * not at its default, by kind, and the px they were written for; a Movies row's poster's (posterRules) */
var kindStyles: { [kind: string]: HTMLStyleElement } = {};
var kindPx: { [kind: string]: number } = {};
var posterStyle: HTMLStyleElement | null = null;
var posterCss = '';

/** kind's rules for px, written only where they changed: a change to one kind restyles its text alone (each rule names
 * a class); none made for a kind at its default */
function writeKind(kind: string, px: number): void {
    if (kindPx[kind] === px) {
        return;
    }
    kindPx[kind] = px;
    var css = kindRules(kind, px);
    if (!kindStyles[kind]) {
        if (!css) {
            return;
        }
        kindStyles[kind] = document.head.appendChild(h('style')) as HTMLStyleElement;
    }
    kindStyles[kind].textContent = css;
}

/** The text by the tiles of each screen whose tiles scale it (Settings › Theme › Tile size: ScreenTiles.titles, details,
 * factor; and a focused row's as it grows: grow*, under its bd-row--big), as rules under the screen's class
 * (views/tiles.ts sizeClasses: bd-tiles--<screen>), in one style element written only where they changed:
 * tileTextRules. Written as the sizes, the text sizes or the theme change (showTextSize), never at a key: a key toggles
 * the classes it toggles anyway (the growing row's), and the text of the two rows changing is laid out with them */
var tileTextStyle: HTMLStyleElement | null = null;
var tileTextCss = '';
var writtenSearch: ScreenTiles | null = null;

/** The tile sizes set, as kept (read once for each string stored) */
var setRead = { value: '', kept: '' };
function setKept(): string {
    var value = prefs().tileSizes;
    if (value !== setRead.value) {
        setRead = { value: value, kept: keptTiles(value) };
    }
    return setRead.kept;
}

/** The tiles Search's results were drawn in (views/search.ts: they take new sizes with the next results; null: none
 * drawn), its text's rules written for them, not for the sizes set since (Save on the Tile size page left the results
 * drawn as they were: their text kept its size with their room) */
var searchDrawn: ScreenTiles | null = null;

/** Search's results were drawn in tiles: its text's rules as theirs (written where they changed) */
export function searchDrawnIn(tiles: ScreenTiles): void {
    if (tiles !== searchDrawn) {
        searchDrawn = tiles;
        if (current) {
            writeTileText(shownSizes());
        }
    }
}

/** The tiles Search's text is written for: those its results were drawn in, while that was at the room for the text now
 * (else the sizes set: its results are made anew for another room) */
function searchTiles(): ScreenTiles {
    return searchDrawn && searchDrawn.room === spaceRoom ? searchDrawn : setScreenTiles('search');
}

function writeTileText(shown: TextSizes): void {
    // (nothing they are made from changed, Search's results drawn as they were: as written; a look applied, e.g.)
    if (stamped(writtenStamp) && writtenSearch === searchDrawn) {
        return;
    }
    writtenSearch = searchDrawn;
    var css = '';
    for (var i = 0; i < TILE_SCREENS.length; i++) {
        var screen = TILE_SCREENS[i];
        // (Search's results in the sizes they were drawn in: searchTiles)
        var t = screen === 'search' ? searchTiles() : screenTiles(screen);
        var scope = '.bd-tiles--' + screen + ' ';
        // (a Movies row's focused wide poster as much shorter or taller than the theme's: its words from its foot up)
        var drop = current!.metrics.posterWide.h - t.posterWide.h;
        css += tileTextRules(scope, t.factor, 1, t.titles, t.details, sizeIn(shown, 'titles'), sizeIn(shown, 'details'), shown, drop);
        if (t.grow) {
            css += tileTextRules(scope + '.bd-row--big ', t.growFactor, t.factor, t.growTitles, t.growDetails, t.titles, t.details, shown, 0);
        }
    }
    if (css === tileTextCss) {
        return;
    }
    tileTextCss = css;
    tileTextStyle = tileTextStyle || document.head.appendChild(h('style')) as HTMLStyleElement;
    tileTextStyle.textContent = css;
}

/** The rules of text by tiles scaled by factor to titles and details px, each under scope, where they are not those
 * that stand (wasFactor, titles px, details px: under the scope's own, or Text size's): the kinds' rules (ui/text-sizes.ts
 * kindRules), a Movies row's focused poster's words with them (posterRules), the chips' text never under its floor
 * (CHIPS_SMALLEST, its pill scaled to it), and the length and LIVE on the pictures scaled from the stylesheet's 16 px on
 * 22, never under LABELS_SMALLEST on 18 */
function tileTextRules(scope: string, factor: number, wasFactor: number, titles: number, details: number, wasTitles: number, wasDetails: number,
    shown: TextSizes, drop: number): string {
    var css = '';
    if (titles !== wasTitles) {
        css += kindRules('titles', titles, true);
    }
    if (details !== wasDetails) {
        css += kindRules('details', details, true);
        // (the chips' text: the details' scaled from 14 px on 20 with 5 px either side, never under its floor)
        var k = details / 16;
        var chip = Math.max(CHIPS_SMALLEST, Math.round(14 * k));
        css += '.bd-tile-chip { font-size: ' + chip + 'px; line-height: ' + Math.max(chip + 4, Math.round(20 * k)) + 'px; padding: 0 ' +
            Math.max(3, Math.round(5 * k)) + 'px; }\n';
    }
    if (titles !== wasTitles || details !== wasDetails || drop) {
        var scaled = keptSizes(shown);
        scaled.titles = titles;
        scaled.details = details;
        css += posterRules(scaled, true, drop);
    }
    var label = labelPx(factor);
    if (label !== labelPx(wasFactor)) {
        var box = Math.max(LABELS_SMALLEST + 6, Math.round(22 * factor));
        css += '.bd-tile-label { font-size: ' + label + 'px; height: ' + box + 'px; line-height: ' + box + 'px; }\n';
    }
    return css.replace(/^(?=.)/gm, scope);
}

/** The length's and LIVE's px on the pictures of tiles whose text is scaled by factor (the stylesheet's 16) */
function labelPx(factor: number): number {
    return Math.max(LABELS_SMALLEST, Math.round(16 * factor));
}

/** The text sizes given to the page: each kind's rules where its size changed (writeKind), the poster's, the room by
 * tiles with them (metrics). A change of that room or of the tile sizes after the first lays the screens out anew: the
 * screen behind Settings alone where only a try changed it (the others stay laid out in the sizes set), all where the
 * sizes set changed */
function showTextSize(): void {
    var shown = shownSizes();
    for (var i = 0; i < TEXT_KINDS.length; i++) {
        writeKind(TEXT_KINDS[i], sizeIn(shown, TEXT_KINDS[i]));
    }
    var titles = sizeIn(shown, 'titles');
    var details = sizeIn(shown, 'details');
    var rows = sizeIn(shown, 'rows');
    if (titles !== spaceTitles || details !== spaceDetails || rows !== spaceRows) {
        spaceTitles = titles;
        spaceDetails = details;
        spaceRows = rows;
        var poster = posterRules(shown);
        if (poster !== posterCss) {
            posterCss = poster;
            posterStyle = posterStyle || document.head.appendChild(h('style')) as HTMLStyleElement;
            posterStyle.textContent = poster;
        }
        takeRoom();
    }
    writeTileText(shown);
    var setTiles = setKept();
    var set = roomKey(sizesTried ? tileSpace(prefs().textSizes, current!.metrics.list.tile.h) : space) + ' ' + setTiles;
    var shownNow = spaceRoom + ' ' + (tilesTried !== null ? tilesTried : setTiles) + ' ' + tilesAs;
    var relay = relayBehind;
    relayBehind = false;
    if (laidShown === shownNow && laidSet === set) {
        if (relay && textAnew) {
            textAnew(true);
        }
        return;
    }
    var first = laidShown === null;
    var behind = laidSet === set;
    laidShown = shownNow;
    laidSet = set;
    if (!first && textAnew) {
        textAnew(behind);
    }
}

/** A theme's sizes with the text by tiles taking more room (space), made once for each: the rows', the grids' and
 * their pitches by space.under, a playlist page's by space.beside, a row's head (its name) by space.head */
var spaced: { theme: Theme; metrics: Metrics } | null = null;

function spacedMetrics(theme: Theme): Metrics {
    // (made again where the room changed: showTextSize lets it go)
    if (spaced && spaced.theme === theme) {
        return spaced.metrics;
    }
    var up = space.under;
    var out = copy(theme.metrics);
    out.rows.under += up;
    out.watch.rows.under += up;
    out.gridPitch += up;
    out.subs.pitch += up;
    out.library.pitch += up;
    out.list.pitch += space.beside;
    if (out.rows.head) {
        out.rows.head += space.head;
    }
    spaced = { theme: theme, metrics: out };
    return out;
}

/** A deep copy of plain data */
function copy<T>(value: T): T {
    return JSON.parse(JSON.stringify(value));
}

/** Where Subscriptions shows its channels: the viewer's choice (Settings › Screens; prefs.subsLayout), else the current
 * theme's */
export function subsLayout(): SubsLayout {
    if (!current) {
        throw new Error('no theme applied');
    }
    var own = prefs().subsLayout;
    return own === 'side' || own === 'top' ? own : current.layouts.subscriptions;
}
