// A horizontal row of tiles (bd-row, bd-tile: lift and ring on focus, title
// under the image). The app passes the tiles (TileItem) or a loader, called
// on load(). All tiles in a row share one size, so each has a fixed offset
// and nothing is measured; a tile is built when it first nears the view.
// Only tiles in view are drawn, plus two on each side on the focused row for
// its slide: the TV updates every drawn tile's layers in each animation
// frame, so 100 drawn tiles would slow the whole screen. The containing
// screen sets how many screens of images to keep (setImages; a decoded
// poster is ~0.6 MB); images more than a screen behind or two ahead are
// released. Moving focus changes two class names and two transforms: the strip's, and the focus ring's, an element of
// its own over the focused tile's picture (a layer: as a shadow on the picture's box it had the TV draw that tile's
// part of the row anew, its picture scaled again, at every step). A click on a tile (the Magic Remote's pointer)
// is OK on it in place: the focus moves there for it and back after, as YouTube's opens a tile without moving the
// keys' focus.

import { fitImg, h, LAYOUT_WIDTH, setPicture, setText, toggleClass, translate } from '../core/dom.js';
import { setTitle } from './long-title.js';
import { holding, takesPointer } from '../core/pointer.js';
import { dropped } from '../core/problems.js';

export interface TileItem {
    id: string;
    title: string;
    /** The image URL (empty: no image) */
    image: string;
    /** Shown when the image fails to load or comes as a stand-in (e.g. the series' picture for an episode without a
     * still; core/dom.ts setPicture) */
    fallback?: string;
    /** A short label on the image ("Out 29 Oct", "No sources") */
    label?: string;
    /** Makes a "See all" tile: the title over the dimmed image, this line under it */
    more?: string;
    /** Watched fraction, 0..1 (0: no bar) */
    progress?: number;
    /** Lines under the title ("Channel", "9.6k views • 1 day ago"; the theme sets their space) */
    lines?: string[];
    /** A round image (a person or channel): square, centred (the theme rounds it: bd-tile--round) */
    round?: boolean;
    /** Chips at the start of the last line ("4K", "New") */
    chips?: string[];
    /** The chip that marks an offer, e.g. "Buy or rent" (bd-tile-chip--offer, coloured by the theme) */
    offerChip?: string;
    /** Draws a stack (a playlist, a mix): edges above the image in these colours, nearest first ('' the stylesheet's:
     * bd-tile-stack) */
    stack?: string[];
    /** The image used while the tile is the wide one (a row with a wideShape) */
    wideImage?: string;
    /** An icon before the label, e.g. live, playlist, mix (drawn by the theme: bd-tile-label--<icon>) */
    labelIcon?: string;
    /** Its place in a playlist, shown before it (bd-tile-rank; views/videos.ts: Settings › Rank numbers) */
    rank?: string;
    /** Its title as shown, made from title the first time its tile is built (DeArrow's tidying: views/tiles.ts; a tile
     * never built costs none), then gone; the same function for every item (no closure for each) */
    titleOf?: (item: TileItem) => string;
    /** Its title is a name (a game's): one word too long for the tile ends in an ellipsis (a round one's too) */
    name?: boolean;
}

export interface TileShape {
    w: number;
    h: number;
}

/** A row's spacing, in the 1280x720 layout units */
export interface TileLayout {
    /** Left/right margin */
    pad: number;
    /** The right margin where it is not the left's (absent: pad; beside the hidden sidebar, Settings › Screens ›
     * Auto-hide: the page's, the rows starting nearer the edge: views/tiles.ts end) */
    end?: number;
    /** Between two tiles */
    gap: number;
    /** The text area under a tile's image (title and lines) */
    under: number;
    /** A row's heading */
    head: number;
    /** Between rows */
    rowGap: number;
}

export interface TileRowOptions {
    title: string;
    shape: TileShape;
    /** The items, when already known */
    items?: TileItem[];
    /** Or what makes them, called when the row first needs them (it nears the view, or is looked through): the
     * rows of a screen that are never reached then cost nothing to make */
    make?: () => TileItem[];
    /** Or a loader for them (called by load()) */
    load?: () => Promise<TileItem[]>;
    /** Called after loading (empty items: nothing found; failed: retried when
     * drawn, not before RETRY_MS) */
    loaded?: (row: TileRow, failed: boolean) => void;
    /** No heading (a grid line) */
    noTitle?: boolean;
    /** Left/Right stop at the ends instead of wrapping (a grid line) */
    noWrap?: boolean;
    /** The row never slides: all its tiles are in view (a grid line, which reaches nearer the screen's edge than a
     * sliding row stops at: the last tile of a line would else slide it, and the grid's lines stand unevenly); in its
     * bigShape it slides as a row does (its tiles grown past the screen's edge) */
    still?: boolean;
    /** Spacing (default: LAYOUT) */
    layout?: TileLayout;
    /** A line under the heading, and a round icon before it (sized by the theme: bd-row-subtitle, bd-row-icon) */
    subtitle?: string;
    icon?: string;
    /** The width its tiles were made for, their pictures' (Settings › Theme › Tile size: views/tiles.ts; 0: YouTube's) */
    px?: number;
    /** Its tiles' height with what they need under them beyond the 16:9 tiles' (a row of posters, views/tiles.ts; 0:
     * none): its extra height made anew from it as the room under the tiles changes (setUnder) */
    ownRoom?: number;
    /** Tile shape while this is the stack's focused row (setBig); omitted: always shape */
    bigShape?: TileShape;
    /** The room for the text under its tiles meanwhile, where their text grows with them (Settings › Theme › Tile size);
     * omitted: the layout's */
    bigUnder?: number;
    /** Shape of the focused tile while the row is active: it shows its wideImage at the margin and the tiles after
     * it shift right (bd-row--wide; the theme lays its text over it); omitted: all tiles share one shape */
    wideShape?: TileShape;
    /** Extra height over the stack's row height (e.g. a line under the heading); omitted: 0 */
    extraHeight?: number;
    /** Build tiles only once the row is drawn (setImages, setActive, focusAt), not on creation: a page of 18 rows
     * with 3 in view took ~100 ms to build all tiles */
    lazy?: boolean;
    /** The kind of tiles, for the theme (bd-row--<kind>: 'short', a row of Shorts) */
    kind?: string;
}

/** Default spacing (1280x720 units) */
var LAYOUT: TileLayout = { pad: 56, gap: 24, under: 40, head: 40, rowGap: 26 };
/** Tiles drawn on each side of the visible ones on the focused row (so its slide shows no gap) */
var DRAWN_AROUND = 2;
/** A failed load is not retried before this */
var RETRY_MS = 20000;
/** The strip's box begins this far above its tiles, so what a tile draws above itself (the focus ring, a stack's
 * edges) lies inside it. The strip is a layer of its own, and a layer whose outline grows upwards is drawn anew as a
 * whole: without the room, each row gaining or losing the ring cost the TV a full row of tiles (~50 ms) before the
 * step could show. */
export var ROOM_ABOVE = 12;
/** How far the focus ring reaches beyond the picture's box on each side (the theme's bd-ring-edge border) */
var RING = 6;

/** The ring pops onto the tile the focus comes to (themes/youtube.css by-pop), but not on YouTube's own page colours,
 * where it stands still as on YouTube (theme.ts applyLook; #48) */
var ringPops = true;

export function setRingPops(on: boolean): void {
    ringPops = on;
}
/** The focused tile's usual place in a row that slides: this many tiles from the margin */
var USUAL = 1;

/** Height of one row, heading included (noTitle: a grid line, without) */
export function rowHeight(shape: TileShape, noTitle?: boolean, layout?: TileLayout): number {
    var l = layout || LAYOUT;
    return (noTitle ? 0 : l.head) + shape.h + l.under + l.rowGap;
}

interface Tile {
    el: HTMLElement;
    frame: HTMLElement;
    img: HTMLImageElement;
    /** The image is requested (src set) */
    hasImage: boolean;
    label: HTMLElement | null;
    /** The progress bar's fill (null: none yet) */
    bar: HTMLElement | null;
    /** A tile without lines: its title, as tall as the room under the picture (null: one with lines) */
    box: HTMLElement | null;
}

export class TileRow {
    el: HTMLElement;
    /** The items made so far, and what makes them when they are first asked for (null: made, or given) */
    private made: TileItem[] = [];
    private toMake: (() => TileItem[]) | null = null;
    private strip: HTMLElement;
    /** The row's name over its tiles (none: a row without one) */
    private title: HTMLElement | null = null;
    /** The focus ring (made when the row first marks a tile: most rows of a screen never do), and its size,
     * roundness and showing as last set */
    private ring: HTMLElement | null = null;
    private ringW = 0;
    private ringH = 0;
    private ringRound = false;
    private ringShown = false;
    private popped = false;
    /** Tile width and gap */
    private step: number;
    /** Tiles in view from the margin */
    private screen: number;
    /** Tiles built so far, by index */
    private tiles: (Tile | undefined)[] = [];
    /** The items are present or loading */
    private asked = false;
    /** Failed loads, and when the last one failed */
    failures = 0;
    private failedAt = 0;
    private focusIndex = 0;
    private marked = -1;
    private active = false;
    /** The tile at the left margin */
    private first = 0;
    /** How many tiles from the margin the row keeps its focused tile as it slides: its usual place (USUAL; a wide
     * row's at the margin), or where a tile reached from the row above or below stands (focusUnder) */
    private home: number;
    /** Drawn tiles: from drawnFrom up to, not including, drawnTo */
    private drawnFrom = 0;
    private drawnTo = 0;
    /** Screens of images kept from the margin (0: none), and whether they fade in (row on screen) */
    private imageScreens = 0;
    private fadeIn = false;
    private layout: TileLayout;
    /** Current tile shape (options.shape, or bigShape while big) */
    private shape: TileShape;
    /** The tile in wideShape (-1: none) */
    private wideAt = -1;

    constructor(private options: TileRowOptions) {
        this.layout = options.layout || LAYOUT;
        this.shape = options.shape;
        this.step = options.shape.w + this.layout.gap;
        this.screen = Math.ceil(LAYOUT_WIDTH / this.step);
        this.home = this.usual();
        // Without a heading the row starts higher (bd-row--bare), so it does
        // not clip the top of a focused tile's enlarged frame
        this.el = h('div', (options.noTitle ? 'bd-row bd-row--bare' : 'bd-row') + (options.wideShape ? ' bd-row--wide' : '') +
            (options.kind ? ' bd-row--' + options.kind : ''));
        if (!options.noTitle) {
            var title = this.title = h('div', options.subtitle ? 'bd-row-title bd-row-title--sub' : 'bd-row-title', options.title);
            title.style.height = this.layout.head + 'px';
            if (options.icon) {
                var icon = h('img', 'bd-row-icon') as HTMLImageElement;
                icon.src = options.icon;
                title.insertBefore(icon, title.firstChild);
            }
            if (options.subtitle) {
                title.appendChild(h('div', 'bd-row-subtitle', options.subtitle));
            }
            this.el.appendChild(title);
        }
        this.strip = h('div', 'bd-row-strip');
        this.strip.style.position = 'relative';
        this.strip.style.marginTop = -ROOM_ABOVE + 'px';
        // A layer of its own from the start (scroll moves it by its transform): one that became a layer only when
        // its row was first focused had its tiles drawn anew then, and those of the rows after it
        translate(this.strip, 0, 0);

        this.sizeStrip();
        this.el.appendChild(this.strip);
        var self = this;
        takesPointer(this.el, function (target) {
            var i = holding(self.tiles, target);
            if (i < 0) {
                return null;
            }
            var was = self.focusIndex;
            self.focusAt(i);
            return { undo: function () { self.focusAt(was); } };
        });
        if (options.items) {
            this.items = options.items;
            this.asked = true;
            if (!options.lazy) {
                this.update();
            }
        } else if (options.make) {
            this.toMake = options.make;
            this.asked = true;
        }
    }

    get items(): TileItem[] {
        var make = this.toMake;
        if (make) {
            this.toMake = null;
            try {
                this.made = make();
            } catch (e) {
                dropped('rows', 'a row\'s tiles were not made', e, 'warn');
                // (stored rows an older build kept may not make tiles: the row stays empty until fresh rows replace
                // it; thrown on, it would stop the key that reached the row)
                this.made = [];
            }
        }
        return this.made;
    }

    set items(items: TileItem[]) {
        this.toMake = null;
        this.made = items;
    }

    get focused(): TileItem | null {
        return this.items[this.focusIndex] || null;
    }

    get count(): number {
        return this.items.length;
    }

    /** The focused index (a grid uses it to keep the column) */
    get index(): number {
        return this.focusIndex;
    }

    /** Appends items (a list's next page) */
    append(items: TileItem[]): void {
        this.items = this.items.concat(items);
        this.update();
    }

    /** Loads the items (once; again after a failure) */
    load(): void {
        if (this.asked || !this.options.load || Date.now() - this.failedAt < RETRY_MS) {
            return;
        }
        this.asked = true;
        var self = this;
        this.options.load().then(function (items) {
            self.items = items;
            self.update();
            self.markFocus();
            if (self.options.loaded) {
                self.options.loaded(self, false);
            }
        }, function () {
            self.asked = false;
            self.failures++;
            self.failedAt = Date.now();
            if (self.options.loaded) {
                self.options.loaded(self, true);
            }
        });
    }

    setActive(active: boolean): void {
        if (active === this.active) {
            return;
        }
        this.active = active;
        toggleClass(this.el, 'bd-row--active', active);
        this.update();
        this.markFocus();
    }

    /** Extra height over the stack's row height (TileRowOptions.extraHeight) */
    get extraHeight(): number {
        return this.options.extraHeight || 0;
    }

    /** The width its tiles were made for (TileRowOptions.px) */
    get px(): number {
        return this.options.px || 0;
    }

    /** Its tiles end short of the screen's edge by more than one tile (small tiles: Settings › Theme › Tile size, and
     * fewer than they need to fill it; views/tiles.ts Paging.fill asks for more) */
    get unfilled(): boolean {
        return this.items.length * this.step < LAYOUT_WIDTH - this.layout.pad + this.step;
    }

    /** The row has a bigShape (setBig enlarges it) */
    get canBig(): boolean {
        return !!this.options.bigShape;
    }

    /** Switches tiles to bigShape (big) or back, redoing offsets, sizes and scroll (no-op without bigShape);
     * bd-row--big while big */
    setBig(big: boolean): void {
        var shape = big && this.options.bigShape ? this.options.bigShape : this.options.shape;
        if (shape === this.shape) {
            return;
        }
        this.shape = shape;
        toggleClass(this.el, 'bd-row--big', shape !== this.options.shape);
        this.step = shape.w + this.layout.gap;
        this.screen = Math.ceil(LAYOUT_WIDTH / this.step);
        this.sizeStrip();
        for (var i = 0; i < this.tiles.length; i++) {
            var tile = this.tiles[i];
            if (tile) {
                sizeTile(tile, shape, !!this.items[i].round);
                tile.el.style.left = this.layout.pad + i * this.step + 'px';
            }
        }
        this.scroll();
        this.update();
        this.placeRing();
    }

    /** The room under the tiles for their text another height, and over them for the row's name (head; Settings › Theme
     * › Text size: views/videos.ts respace), in place: the strip that much taller, the title of a tile without lines with
     * it, the name's box as tall as the head; nothing else is laid anew */
    setUnder(under: number, head: number, bigUnder?: number): void {
        var l = this.layout;
        // (a row without a name keeps its own head; one that grows, the room under its grown tiles: bigUnder)
        head = this.title ? head : l.head;
        // (a row of posters: as tall as they are, whatever the 16:9 tiles' text takes: its extra height with the room)
        if (this.options.ownRoom) {
            this.options.extraHeight = (this.options.extraHeight || 0) + l.under - under;
        }
        var big = this.options.bigShape && bigUnder !== undefined && bigUnder !== this.options.bigUnder;
        if (big) {
            this.options.bigUnder = bigUnder;
            this.sizeStrip();
        }
        if (under === l.under && head === l.head) {
            return;
        }
        this.layout = { pad: l.pad, gap: l.gap, under: under, head: head, rowGap: l.rowGap };
        if (l.end) {
            this.layout.end = l.end;
        }
        if (this.title && head !== l.head) {
            this.title.style.height = head + 'px';
        }
        if (under === l.under) {
            return;
        }
        this.sizeStrip();
        for (var i = 0; i < this.tiles.length; i++) {
            var box = this.tiles[i] ? this.tiles[i]!.box : null;
            if (box) {
                box.style.height = box.style.lineHeight = under + 'px';
            }
        }
    }

    /** The strip's height: its tiles (a wide one's, the tallest), the room under them, the room above them; the room
     * under as --under (the focused card's panel is that tall whatever its title's length: ui/theme.ts tileFillRules) */
    private sizeStrip(): void {
        var big = this.shape !== this.options.shape && this.options.bigUnder !== undefined;
        var under = big ? this.options.bigUnder! : this.layout.under;
        this.strip.style.height = Math.max(this.shape.h, this.options.wideShape ? this.options.wideShape.h : 0) + under + ROOM_ABOVE + 'px';
        // (none on a list's page, its text beside the picture: the panel as tall as the tile)
        if (under > 0) {
            this.strip.style.setProperty('--under', under + 'px');
        } else {
            this.strip.style.removeProperty('--under');
        }
    }

    /** screens: screens of images kept from the margin (0: none, the row is
     * far away); fadeIn: the row is on screen, so new images fade in */
    setImages(screens: number, fadeIn: boolean): void {
        if (screens !== this.imageScreens || fadeIn !== this.fadeIn) {
            this.imageScreens = screens;
            this.fadeIn = fadeIn;
            this.update();
        }
    }

    /** Moves focus by delta, wrapping at the ends like a carousel
     * (noWrap: returns false at the ends) */
    move(delta: number): boolean {
        var n = this.items.length;
        var to = this.focusIndex + delta;
        if (n < 2 || (this.options.noWrap && (to < 0 || to >= n))) {
            return false;
        }
        // A tile reached from another row may stand elsewhere than the row's usual place (focusUnder). The row slides
        // under it there, one tile a press as ever; from the margin, Right steps to the usual place first
        var usual = this.usual();
        if (delta > 0 && this.home < usual) {
            this.home = usual;
        }
        this.focusAt((to + n) % n);
        // (walked back towards the row's start: the usual place again from there)
        if (this.home > usual) {
            this.home = Math.max(usual, Math.min(this.home, this.focusIndex - this.first));
        }
        return true;
    }

    /** Focuses tile index and scrolls it into view */
    focusAt(index: number): void {
        this.focusIndex = Math.max(0, Math.min(index, this.items.length - 1));
        this.scroll();
        this.update();
        this.markFocus();
    }

    /** The focused tile's left edge on screen, from the row's own (for focusUnder in the row above or below) */
    get focusLeft(): number {
        return this.left(this.focusIndex) - this.first * this.step;
    }

    /** Focuses the tile that stands at left on screen (another row's focusLeft: the tile straight below or above
     * that row's), the nearest one in view if none does. The row stays where it is: it does not slide for it, and
     * keeps that tile there as Left and Right go on from it. A wide row keeps its own tile (at the margin) */
    focusUnder(left: number): void {
        var n = this.items.length;
        if (!n || this.options.wideShape) {
            return;
        }
        // (the tiles in view whole, from the margin)
        var whole = Math.max(1, Math.floor((LAYOUT_WIDTH - this.layout.pad + this.layout.gap) / this.step));
        var column = Math.max(0, Math.min(Math.round((left - this.layout.pad) / this.step), whole - 1));
        var index = Math.min(this.first + column, n - 1);
        // (never before the margin: a row whose tiles became fewer than it had slid)
        this.home = Math.max(0, index - this.first);
        this.focusAt(index);
    }

    /** Where a row keeps its focused tile by itself: second from the margin, the tile before it in view (a wide
     * row's at the margin) */
    private usual(): number {
        return this.options.wideShape ? 0 : USUAL;
    }

    /** Sets a tile's label ('' removes it); an unbuilt tile gets it when built */
    setLabel(id: string, text: string): void {
        this.eachTile(id, function (item, tile) {
            item.label = text;
            if (tile) {
                labelTile(tile, text);
            }
        });
    }

    /** Sets a tile's watched fraction (0-1; 0 removes the bar); an unbuilt tile gets it when built */
    setProgress(id: string, progress: number): void {
        this.eachTile(id, function (item, tile) {
            item.progress = progress;
            if (tile) {
                progressTile(tile, progress);
            }
        });
    }

    /** Gives a tile another title, and image with its fallback (none: the same), for the same video (e.g. DeArrow's);
     * an unbuilt tile gets them when built */
    retitle(id: string, title: string | ((item: TileItem) => string), image?: string, fallback?: string): void {
        var self = this;
        this.eachTile(id, function (item, tile, index) {
            var swap = !!image && item.image !== image;
            if (swap) {
                item.image = image as string;
                item.fallback = fallback;
            }
            // (a title to be made: made now for a tile built, else as its tile is first built)
            if (typeof title === 'function' && !tile) {
                item.titleOf = title;
                return;
            }
            item.title = typeof title === 'function' ? title(item) : title;
            item.titleOf = undefined;
            if (tile) {
                var el = tile.el.querySelector('.bd-tile-title') as HTMLElement;
                toggleClass(el, 'bd-tile-title--word', oneWord(item));
                setTitle(el, item.title);
                if (swap && tile.hasImage) {
                    setPicture(tile.img, self.picture(index), item.fallback);
                }
            }
        });
    }

    /** Calls fn for each item with this id, with its tile (undefined: not built yet) and index (none while the items
     * are not made yet: they are made with what there is to know then) */
    private eachTile(id: string, fn: (item: TileItem, tile: Tile | undefined, index: number) => void): void {
        if (this.toMake) {
            return;
        }
        for (var i = 0; i < this.items.length; i++) {
            if (this.items[i].id === id) {
                fn(this.items[i], this.tiles[i], i);
            }
        }
    }

    /** Focuses the tile with this id (or the first) */
    focusId(id: string): void {
        this.focusAt(Math.max(0, this.items.map(function (it) { return it.id; }).indexOf(id)));
    }

    /** Builds and draws tiles near the view, requests their images and releases far ones */
    private update(): void {
        var n = this.items.length;
        var first = this.first;
        var around = this.active ? DRAWN_AROUND : 0;
        var from = Math.max(0, first - around);
        var to = Math.min(n, first + this.screen + around);
        var imagesFrom = Math.max(0, first - 1);
        var imagesTo = this.imageScreens ? Math.min(n, first + this.imageScreens * this.screen + 1) : imagesFrom;
        for (var b = Math.min(from, imagesFrom); b < Math.max(to, imagesTo); b++) {
            this.tile(b);
        }
        for (var i = Math.min(from, this.drawnFrom); i < Math.max(to, this.drawnTo); i++) {
            var drawn = i >= from && i < to;
            var tile = this.tiles[i];
            if (tile && drawn !== (i >= this.drawnFrom && i < this.drawnTo)) {
                tile.el.style.display = drawn ? '' : 'none';
            }
        }
        this.drawnFrom = from;
        this.drawnTo = to;
        // Keep images from a screen behind to two ahead (none when the row is far away)
        var keepFrom = this.imageScreens ? first - this.screen : n;
        var keepTo = this.imageScreens ? first + 2 * this.screen + 1 : n;
        for (var j = 0; j < this.tiles.length; j++) {
            var t = this.tiles[j];
            if (!t) {
                continue;
            }
            if (j >= imagesFrom && j < imagesTo && !t.hasImage && this.items[j].image) {
                if (!this.fadeIn) {
                    toggleClass(t.img, 'bd-fade--in', true);
                }
                setPicture(t.img, this.picture(j), this.items[j].fallback);
                t.hasImage = true;
            } else if ((j < keepFrom || j >= keepTo) && t.hasImage) {
                t.img.removeAttribute('src');
                // (put aside under a player: core/dom.ts releaseImages; not to come back for a tile far off)
                t.img.removeAttribute('data-src');
                t.hasImage = false;
            }
        }
    }

    /** Tile index, built in place (hidden) on first use */
    private tile(index: number): Tile {
        var tile = this.tiles[index];
        if (!tile) {
            var item = this.items[index];
            if (item.titleOf) {
                item.title = item.titleOf(item);
                item.titleOf = undefined;
            }
            tile = buildTile(item, this.shape, this.layout.under);
            tile.el.style.position = 'absolute';
            tile.el.style.left = this.left(index) + 'px';
            tile.el.style.top = ROOM_ABOVE + 'px';
            tile.el.style.display = 'none';
            if (index < this.first) {
                toggleClass(tile.el, 'bd-tile--gone', true);
            }
            this.strip.appendChild(tile.el);
            this.tiles[index] = tile;
        }
        return tile;
    }

    /** Only the tiles gaining and losing the mark change; a row activated
     * before its tiles exist is marked once they do */
    private markFocus(): void {
        var want = this.active && this.tiles[this.focusIndex] ? this.focusIndex : -1;
        var moved = false;
        if (want !== this.marked) {
            var had = this.tiles[this.marked];
            if (had) {
                toggleClass(had.el, 'bd-tile--focused', false);
            }
            if (want >= 0) {
                toggleClass((this.tiles[want] as Tile).el, 'bd-tile--focused', true);
            }
            this.marked = want;
            moved = want >= 0;
        }
        if (this.options.wideShape) {
            this.widen(want);
        }
        this.placeRing();
        // (the ring pops onto the tile it came to: themes/youtube.css by-pop. The one ring moves from tile to tile, so its
        // animation starts again by its other name)
        // (neither name where it does not pop: a ring shown again plays the animation its name holds)
        if (moved && this.ring) {
            this.popped = !this.popped;
            toggleClass(this.ring, 'bd-ring--pop', ringPops && this.popped);
            toggleClass(this.ring, 'bd-ring--pop2', ringPops && !this.popped);
        }
    }

    /** Puts the focus ring around the marked tile's picture box (hidden while no tile is marked), by its transform;
     * its size is set only when the box's changes (another shape, a round tile) */
    private placeRing(): void {
        var at = this.marked;
        var ring = this.ring;
        if (!ring) {
            if (at < 0) {
                return;
            }
            ring = this.ring = this.strip.appendChild(h('div', 'bd-ring')) as HTMLElement;
            ring.appendChild(h('div', 'bd-ring-edge'));
            this.ringShown = true;
        }
        if ((at >= 0) !== this.ringShown) {
            this.ringShown = at >= 0;
            ring.style.display = this.ringShown ? '' : 'none';
        }
        if (at < 0) {
            return;
        }
        var wide = this.options.wideShape;
        var shape = wide && at === this.wideAt ? wide : this.shape;
        var round = !!this.items[at].round;
        var w = (round ? shape.h : shape.w) + 2 * RING;
        var height = shape.h + 2 * RING;
        if (w !== this.ringW || height !== this.ringH) {
            this.ringW = w;
            this.ringH = height;
            ring.style.width = w + 'px';
            ring.style.height = height + 'px';
        }
        if (round !== this.ringRound) {
            this.ringRound = round;
            toggleClass(ring, 'bd-ring--round', round);
        }
        translate(ring, this.left(at) + (round ? (shape.w - shape.h) / 2 : 0) - RING, ROOM_ABOVE - RING);
    }

    /** Tile index's offset in the strip (tiles after the wide one shift by its extra width) */
    private left(index: number): number {
        var wide = this.options.wideShape;
        var extra = wide && this.wideAt >= 0 && index > this.wideAt ? wide.w - this.shape.w : 0;
        return this.layout.pad + index * this.step + extra;
    }

    /** Tile index's image URL (its wideImage while wide) */
    private picture(index: number): string {
        var item = this.items[index];
        return index === this.wideAt && item.wideImage ? item.wideImage : item.image;
    }

    /** Makes tile at wide with its wideImage (-1: none), restores the previous one, and shifts the tiles after them */
    private widen(at: number): void {
        var was = this.wideAt;
        if (at === was) {
            return;
        }
        this.wideAt = at;
        var self = this;
        [was, at].forEach(function (i) {
            var tile = i >= 0 ? self.tiles[i] : undefined;
            if (tile) {
                sizeTile(tile, i === at ? self.options.wideShape as TileShape : self.shape, !!self.items[i].round);
                if (tile.hasImage) {
                    setPicture(tile.img, self.picture(i), self.items[i].fallback);
                }
            }
        });
        var from = Math.max(0, Math.min(was < 0 ? at : was, at < 0 ? was : at));
        for (var i = from; i < this.tiles.length; i++) {
            var tile = this.tiles[i];
            if (tile) {
                tile.el.style.left = this.left(i) + 'px';
            }
        }
    }

    /** Keeps the focused tile in view with the one before it (at its home: elsewhere for a tile reached from another
     * row, at the margin in a wide row). A tile always starts at the margin; at the end the row stops once the last
     * tile fits. Tiles past the margin fade out instead of hanging off the screen edge (only those crossing it
     * change). */
    private scroll(): void {
        var room = LAYOUT_WIDTH - this.layout.pad - (this.layout.end || this.layout.pad);
        var wide = this.options.wideShape;
        var max = Math.max(0, this.items.length * this.step - this.layout.gap - room + (wide ? wide.w - this.shape.w : 0));
        var first = this.options.still && this.shape === this.options.shape ? 0 : Math.max(0, this.focusIndex - this.home);
        while (first > 0 && (first - 1) * this.step >= max) {
            first--;
        }
        translate(this.strip, -first * this.step, 0);
        for (var i = Math.min(first, this.first); i < Math.max(first, this.first); i++) {
            var tile = this.tiles[i];
            if (tile) {
                toggleClass(tile.el, 'bd-tile--gone', i < first);
            }
        }
        this.first = first;
    }
}

/** Sets a tile's label; icon: TileItem.labelIcon */
function labelTile(tile: Tile, text: string, icon?: string): void {
    if (text && !tile.label) {
        tile.label = tile.frame.appendChild(h('div', icon ? 'bd-tile-label bd-tile-label--' + icon : 'bd-tile-label')) as HTMLElement;
    }
    if (tile.label) {
        setText(tile.label, text);
        tile.label.style.display = text ? '' : 'none';
    }
}

/** Sets a tile's progress bar (created under its label; 0 hides it) */
function progressTile(tile: Tile, progress: number): void {
    if (progress && !tile.bar) {
        var bar = tile.frame.insertBefore(h('div', 'bd-tile-progress'), tile.label) as HTMLElement;
        tile.bar = bar.appendChild(h('div', 'bd-tile-progress-fill')) as HTMLElement;
    }
    if (tile.bar) {
        tile.bar.style.width = Math.round(Math.min(1, progress) * 100) + '%';
        (tile.bar.parentNode as HTMLElement).style.display = progress ? '' : 'none';
    }
}

/** Sizes a tile to shape (round: a centred square image as tall as the shape) */
function sizeTile(tile: Tile, shape: TileShape, round: boolean): void {
    tile.el.style.width = shape.w + 'px';
    tile.frame.style.width = (round ? shape.h : shape.w) + 'px';
    tile.frame.style.height = shape.h + 'px';
    // (the picture's height, for a filled focused card's panel (ui/theme.ts tileFillRules): it starts under the picture, which a
    // preview's video shows through)
    tile.el.style.setProperty('--fh', shape.h + 'px');
    if (round) {
        tile.frame.style.marginLeft = (shape.w - shape.h) / 2 + 'px';
    }
}

/** A round tile's or a game's name of one word: on one line, ending in an ellipsis where it is too long for its tile
 * (bd-tile-title--word; a title that wraps would cut such a word mid-letter) */
function oneWord(item: TileItem): boolean {
    return (!!item.round || !!item.name) && !/\s/.test(item.title);
}

function buildTile(item: TileItem, shape: TileShape, textH: number): Tile {
    var el = h('div', item.round ? 'bd-tile bd-tile--round' : 'bd-tile');
    (item.stack || []).forEach(function (color, i) {
        var edge = el.appendChild(h('div', 'bd-tile-stack bd-tile-stack--' + i)) as HTMLElement;
        // ('' YouTube gave none: the stylesheet's)
        if (color) {
            edge.style.backgroundColor = color;
        }
    });
    var frame = h('div', 'bd-tile-frame');
    el.appendChild(frame);
    var img = fitImg('bd-tile-img bd-fade');
    frame.appendChild(img);
    var seeAll = item.more !== undefined;
    if (seeAll) {
        // "See all": the image dimmed by the theme, the text over it
        var more = h('div', 'bd-tile-more');
        more.appendChild(h('div', 'bd-tile-more-title', item.title));
        more.appendChild(h('div', 'bd-tile-more-count', item.more));
        frame.appendChild(more);
    }
    var title = h('div', !seeAll && oneWord(item) ? 'bd-tile-title bd-tile-title--word' : 'bd-tile-title', seeAll ? '' : item.title);
    var box: HTMLElement | null = null;
    if (item.lines) {
        // Title and lines: the theme lays them out in the space under the image
        el.appendChild(title);
        item.lines.forEach(function (line, i) {
            var chips = i === item.lines!.length - 1 ? item.chips : null;
            // (the lines after the first marked by a class: a sibling selector (+) made Chrome 38 restyle the whole page
            // as a sheet holding one changed, as Text size's poster rules do: ui/text-sizes.ts posterRules)
            var cls = i ? 'bd-tile-line bd-tile-line--next' : 'bd-tile-line';
            if (!chips) {
                el.appendChild(h('div', cls, line));
                return;
            }
            var lineEl = el.appendChild(h('div', cls)) as HTMLElement;
            chips.forEach(function (chip) {
                lineEl.appendChild(h('span', chip === item.offerChip ? 'bd-tile-chip bd-tile-chip--offer' : 'bd-tile-chip', chip));
            });
            lineEl.appendChild(document.createTextNode(line));
        });
    } else {
        title.style.height = title.style.lineHeight = textH + 'px';
        el.appendChild(title);
        box = title;
    }
    if (item.rank) {
        el.appendChild(h('div', 'bd-tile-rank', item.rank));
    }
    var tile: Tile = { el: el, frame: frame, img: img, hasImage: false, label: null, bar: null, box: box };
    sizeTile(tile, shape, !!item.round);
    if (item.progress) {
        progressTile(tile, item.progress);
    }
    if (item.label) {
        labelTile(tile, item.label, item.labelIcon);
    }
    return tile;
}
