// Settings › Theme › Tile size (views/tile-size-page.ts): the width of the 16:9 video tiles at the 1280 layout, for all
// screens and per screen, how wide the focused row's tiles grow (as YouTube's Home's big focused row: views/videos.ts
// RowStack.setBig), and the text under them (all of it, the title alone on one line, or none: the focused tile's title
// over its picture). A part of the look (ui/theme.ts LOOK_PARTS, KEPT), kept as one short string (prefs tileSizes, each
// account's own; '' the default: every tile 352 px, none grows, all its text): each part a screen's letter
// (TILE_LETTERS; 'a' All), its width, where its focused row grows 'g' and the width it grows to, where its text is
// not all 't' (the title alone) or 'n' (none), and how that text follows the tiles' size where not with the tiles and the
// focused row as it grows: 'b' the tiles' alone, 'f' not at all (textFactor, growFactor); the parts in TILE_SCREENS'
// order, joined by ','. "h352g480b" is YouTube's own: Home's focused row grows to 480 px, its text as the other rows',
// every other tile 352. A screen not named is "Same as all". Anything broken in
// it reads as the default (readTiles). The sizes go to the screens through
// ui/theme.ts screenTiles, as a screen is made (never at a key); the layout key with them (ui/theme.ts spaceKey) has
// the screens laid out anew as text sizes do (main.ts onTextSize).

import { TileShape } from './tile-row.js';

/** The screens with sizes of their own: Home, the topic screens (Gaming, Podcasts, Music, Movies, Sports),
 * Subscriptions, Search's results, a channel's page (its rows, its Videos and Live grids), the other pages of video
 * tiles (History, Watch later, Library, a playlist's grid and lines...) and the player's related videos (its watch page:
 * player/watch-page.ts) */
export type TileScreen = 'home' | 'topics' | 'subs' | 'search' | 'channel' | 'other' | 'player';
export var TILE_SCREENS: TileScreen[] = ['home', 'topics', 'subs', 'search', 'channel', 'other', 'player'];

/** Each screen's letter in the kept string, All's first */
var TILE_LETTERS: { [screen: string]: string } = { all: 'a', home: 'h', topics: 't', subs: 's', search: 'r', channel: 'c', other: 'o', player: 'p' };

/** YouTube's own tile width (px at the 1280 layout) and its big focused row's */
export var NORMAL_TILE = 352;
export var BIG_TILE = 480;

/** Tiles narrower than this are the overview's (isSmallTile) */
var SMALL_TILE = 224;

/** Whether a tile of w px is one of the overview's: their gap the smallest (tileGap) */
export function isSmallTile(w: number): boolean {
    return w < SMALL_TILE;
}

/** The gap between two tiles of w px, across and (under YouTube's 352) between rows and lines: YouTube's 24 from its own
 * 352 up, 20 from 224, 16 for the overview widths under it (small tiles 24 px apart stood far apart) */
export function tileGap(w: number): number {
    return w >= NORMAL_TILE ? 24 : isSmallTile(w) ? 16 : 20;
}

/** The room a grid's line of tiles has at the 1280 layout (the YouTube theme's: the rail's 104 px left of it, the page's
 * 48 right of it; views/videos.ts addLines) */
var GRID_ROOM = 1280 - 104 - 48;

/** The overview widths: so many whole tiles to a grid line (each the widest that fits that many with their gaps:
 * 127, 147, 174, 212 px; on Home's rows about 8.3, 7.3, 6.3 and 5.2 in sight). The list is cut at its start to drop
 * the smallest: (8, 7, 6, 5) to (6, 5) leaves the rest as it is */
var OVERVIEW = [8, 7, 6, 5];

/** The widths a tile may have (px at the 1280 layout), smallest first: the overview's, then 224 to 544 a step of 32
 * apart (352 YouTube's own, 480 its big focused row) */
export var TILE_WIDTHS: number[] = OVERVIEW.map(function (n) {
    var gap = tileGap(SMALL_TILE - 1);
    return Math.floor((GRID_ROOM - (n - 1) * gap) / n);
}).concat([224, 256, 288, 320, 352, 384, 416, 448, 480, 512, 544]);

/** What shows under the tiles: all their text (''), the title alone on one line ('t'), none ('n': the focused tile's
 * title over its picture) */
export type TileText = '' | 't' | 'n';

/** A tile's width, where the focused row grows the width it grows to (0: it does not grow), and the text under it */
export interface TileSize {
    w: number;
    grow: number;
    text: TileText;
    /** How the text by the tiles follows their size (textFactor): '' the tiles' and a focused row's as it grows (the
     * default), 'b' the tiles' alone (a grown row keeps it: YouTube's own), 'f' not at all (Text size's sizes as set) */
    follow: TileFollow;
}

/** How the text by the tiles follows their size (TileSize.follow), in the order Left and Right go through it */
export type TileFollow = '' | 'b' | 'f';
export var TILE_FOLLOWS: TileFollow[] = ['f', 'b', ''];

/** The text under the tiles, in the order Left and Right go through it (TileText) */
export var TILE_TEXTS: TileText[] = ['', 't', 'n'];

/** The sizes: All's, and the screens' that have their own (one not named: as All) */
export interface TileSizes {
    all: TileSize;
    own: { [screen: string]: TileSize };
}

/** The presets by name, each its kept string (the page's first line; settings matching none: Custom) */
export var TILE_PRESETS: { id: string; value: string }[] = [
    { id: 'standard', value: '' },
    { id: 'youtube', value: 'h352g480b' },
    { id: 'large', value: 'a416' },
    { id: 'compact', value: 'a288' },
    { id: 'overview', value: 'a' + TILE_WIDTHS[OVERVIEW.indexOf(6)] + 't' }
];

/** The default: every tile 352 px, none grows (a new object) */
export function defaultTiles(): TileSizes {
    return { all: { w: NORMAL_TILE, grow: 0, text: '', follow: '' }, own: {} };
}

/** Whether px is one of the widths (TILE_WIDTHS) */
function isWidth(px: number): boolean {
    return TILE_WIDTHS.indexOf(px) >= 0;
}

/** The sizes a kept string says; '', anything broken in it (an unknown letter, a width off the steps, a growth not wider
 * than the tile, a screen named twice) or no string: the default */
export function readTiles(value: unknown): TileSizes {
    var sizes = defaultTiles();
    if (typeof value !== 'string' || !value) {
        return sizes;
    }
    var parts = value.split(',');
    var seen: { [letter: string]: boolean } = {};
    for (var i = 0; i < parts.length; i++) {
        var m = /^([a-z])(\d{3})(?:g(\d{3}))?([tn])?([bf])?$/.exec(parts[i]);
        var screen = m ? screenOf(m[1]) : '';
        var w = m ? +m[2] : 0;
        var grow = m && m[3] ? +m[3] : 0;
        if (!m || !screen || seen[screen] || !isWidth(w) || grow && (!isWidth(grow) || grow <= w)) {
            return defaultTiles();
        }
        seen[screen] = true;
        var size: TileSize = { w: w, grow: grow, text: (m[4] || '') as TileText, follow: (m[5] || '') as TileFollow };
        if (screen === 'all') {
            sizes.all = size;
        } else {
            sizes.own[screen] = size;
        }
    }
    return sizes;
}

/** The screen of a letter ('' none) */
function screenOf(letter: string): string {
    for (var screen in TILE_LETTERS) {
        if (TILE_LETTERS[screen] === letter) {
            return screen;
        }
    }
    return '';
}

/** sizes as kept: All's where it is not the default, then each screen's own in TILE_SCREENS' order ('' the default) */
export function tilesValue(sizes: TileSizes): string {
    var parts: string[] = [];
    var part = function (screen: string, size: TileSize): string {
        return TILE_LETTERS[screen] + size.w + (size.grow ? 'g' + size.grow : '') + size.text + size.follow;
    };
    if (sizes.all.w !== NORMAL_TILE || sizes.all.grow || sizes.all.text || sizes.all.follow) {
        parts.push(part('all', sizes.all));
    }
    TILE_SCREENS.forEach(function (screen) {
        if (sizes.own[screen]) {
            parts.push(part(screen, sizes.own[screen]));
        }
    });
    return parts.join(',');
}

/** A kept string as kept anew (broken: '', the default) */
export function keptTiles(value: unknown): string {
    return tilesValue(readTiles(value));
}

/** A screen's size in sizes: its own, else All's */
export function sizeOf(sizes: TileSizes, screen: TileScreen | 'all'): TileSize {
    return screen !== 'all' && sizes.own[screen] || sizes.all;
}

/** The preset a kept string is ('custom': none of them) */
export function presetOf(value: string): string {
    var at = presetIndex(keptTiles(value));
    return at < 0 ? 'custom' : TILE_PRESETS[at].id;
}

/** The preset a kept string is (one as tilesValue writes it, as TILE_PRESETS' are): its index (-1: none, Custom) */
export function presetIndex(kept: string): number {
    for (var i = 0; i < TILE_PRESETS.length; i++) {
        if (TILE_PRESETS[i].value === kept) {
            return i;
        }
    }
    return -1;
}

/** The value of list by steps from value (clamped at its ends; one not in it: the first) */
export function stepIn<T>(list: T[], value: T, by: number): T {
    return list[Math.max(0, Math.min(list.length - 1, list.indexOf(value) + by))];
}

/** How much the text by tiles w px wide is scaled (Text size's sizes are those by YouTube's 352 px tiles): halfway
 * between 1 and the width over 352 (127 px: 0.68, 416: 1.09) */
export function widthFactor(w: number): number {
    return (1 + w / NORMAL_TILE) / 2;
}

/** How much the text by a screen's tiles is scaled (size: the screen's): by their width, 1 where it does not follow
 * them (TileSize.follow) */
export function textFactor(size: TileSize): number {
    return size.follow === 'f' ? 1 : widthFactor(size.w);
}

/** How much the text of a screen's focused row is scaled while it grows: by the width it grows to where the text grows
 * with it (the default), else as the screen's tiles' (0: it does not grow) */
export function growFactor(size: TileSize): number {
    return !size.grow ? 0 : size.follow ? textFactor(size) : widthFactor(size.grow);
}

/** A 16:9 tile w px wide (its height in whole px) */
export function tileShape(w: number): TileShape {
    return { w: w, h: Math.round(w * 9 / 16) };
}

/** About how many tiles of w px a row shows: those in the room right of its margin (pad), their gap between each
 * (tileGap; rounded: a part of one in sight counts as one from half of it) */
export function toARow(w: number, room: number, pad: number): number {
    var gap = tileGap(w);
    return Math.max(1, Math.round((room - pad + gap) / (w + gap)));
}
