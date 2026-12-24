// Settings › Theme › Tile size: one page at the right over the app, as Text size (views/text-size-page.ts), for the
// tiles' sizes (ui/tile-sizes.ts). Its first line the presets by name (Standard, YouTube, Large, Compact, Overview;
// Custom where the sizes are none of them); under it a tab for All and for each screen (ui/tile-sizes.ts TILE_SCREENS),
// what the tab covers, and its four lines: Tile size (the 16:9 tiles' width, one of TILE_WIDTHS, with about how many
// show in a row), Focused row grows (Off, or a width larger than the tiles'), Text under tiles (all of it, the title
// alone, none) and Text follows tile size (Off: Text size's sizes as set; Tiles: the text by the tiles scaled with them,
// from Text size's sizes at 352 px: ui/tile-sizes.ts textFactor; Tiles and the focused row: a growing row's text too,
// with the width it grows to: growFactor). It opens on the presets. A screen's lines are All's ("Same as all") until a step makes them its own; its Reset makes them All's
// again. Under them a note of what the sizes cost: a focused row that grows lays two rows anew at each Up or Down;
// smaller tiles put more pictures on the screen, the smallest many.
// The keys: on the presets Left and Right go from preset to preset, Down or OK to the tabs; on the tabs the arrows go
// from tab to tab (ui/tab-lines.ts; Up from the first line to the presets), OK or Down past the last line to the lines,
// where Left and Right step the value, Up and Down go from line to line, OK or Back back to the tab, Down from the last
// line to Reset (the tab's: All's to the default, a screen's to All's). At the foot Save and Reset all to defaults; Up
// from them to Reset, from Reset to the last line; Back on a button back to the tab. Save sets the sizes (a part of the
// look, each account's own: ui/theme.ts setLookPart) and closes the page; Back on the tabs or the presets (or Settings
// closing) closes it without them: the app as it was.
// Behind it the screen of the tab (main.ts tilesBehind): Home for All and the presets; Subscriptions or a topic screen
// where one is made already; else Home in that screen's sizes (as Text size shows a model). It is laid out in the
// sizes as the page has them (ui/theme.ts tryTileSizes: made anew, ~0.3 s of the TV's thread for Home) in the frames
// after a key of its own, or once the keys rest after several (ui/colours.ts holdRest): never within a key, nor at each
// repeat of a held key; the screen behind swapped there too, and laid out once with what is tried (layBehindSoon).
// Speed: built once (the tabs' texts once per opening; their places read once: ui/tab-lines.ts); a key changes the
// texts of the lines (four short texts) or the focus (two classes) and, as the focus goes to another part, the hint;
// what is behind the page follows in the frames after the keys rest. No request: the screens behind are drawn from
// what they hold (none that is not made already is made for it but Home).
// Styled by themes/<id>.css (by-tilepage: in the theme's look and its highlight, as Settings is).

import { afterFrame, h, LAYOUT_WIDTH, setShown, setText, toggleClass } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY } from '../core/keys.js';
import { holding, takesPointer } from '../core/pointer.js';
import { prefs } from '../api/prefs.js';
import { holdRest } from '../ui/colours.js';
import { BELOW, TabLines } from '../ui/tab-lines.js';
import { setLookPart, sidePad, tryTileSizes } from '../ui/theme.js';
import { BIG_TILE, defaultTiles, keptTiles, NORMAL_TILE, readTiles, sizeOf, TILE_PRESETS, TILE_SCREENS, TILE_WIDTHS, TileScreen, TileSize, TileSizes,
    TileFollow, TILE_FOLLOWS, TILE_TEXTS, TileText, tilesValue, toARow, presetIndex, stepIn } from '../ui/tile-sizes.js';

/** The page's tabs: All, then each screen */
export var TABS: (TileScreen | 'all')[] = (['all'] as (TileScreen | 'all')[]).concat(TILE_SCREENS);

/** Where the focus is: the presets, the tabs, the lines, the buttons */
var ON_PRESETS = 0;
var ON_TABS = 1;
var ON_LINES = 2;
var ON_BUTTONS = 3;
/** The lines: the tiles' width, the focused row's, the text under the tiles */
var WIDTH = 0;
var GROW = 1;
var TEXT = 2;
var FOLLOW = 3;
/** The buttons, in their order: Reset (under the lines), Save and Reset all to defaults (at the foot) */
var RESET = 0;
var SAVE = 1;
var RESET_ALL = 2;

/** A preset's name */
function presetName(id: string): string {
    switch (id) {
        case 'standard': return tr('Standard');
        case 'youtube': return 'YouTube';
        case 'large': return tr('Large');
        case 'compact': return tr('Compact');
        case 'overview': return tr('Overview');
        default: return tr('Custom');
    }
}

/** A tab's name and what it covers, in the app's language now (topics: the topic screens as the sidebar names them) */
function says(tab: string, topics: string): string[] {
    switch (tab) {
        case 'all': return [tr('All'), tr('Every screen of video tiles, but those with sizes of their own')];
        case 'home': return [tr('Home'), tr('Home\'s rows')];
        case 'topics': return [tr('Topic screens'), topics];
        case 'subs': return [tr('Subscriptions'), tr('Your subscriptions\' videos, and each channel\'s list')];
        case 'search': return [tr('Search results'), tr('The results, from your next search')];
        case 'channel': return [tr('Channel pages'), tr('A channel\'s rows, and its Videos and Live')];
        case 'other': return [tr('Other pages'), tr('History, Library and the other pages of video tiles')];
        default: return [tr('Player'), tr('Related videos shown below the current video')];
    }
}

/** A tile width as the page says it: its px, YouTube's where it is one of YouTube's, about how many show in a row */
export function widthSays(w: number): string {
    // (in the rows beside the rail: from its edge, or from the screen's with the sidebar hidden, Settings › Screens › Auto-hide)
    var tag = w === NORMAL_TILE ? tr('YouTube\'s size') : w === BIG_TILE ? tr('YouTube\'s big row') : '';
    return w + ' px · ' + (tag ? tag + ' · ' : '') + tr('about {1} to a row', toARow(w, LAYOUT_WIDTH, sidePad()));
}

/** A focused row's growth as the page says it: Off, or the width it grows to (YouTube's where it is) */
export function growSays(grow: number): string {
    return grow ? grow + ' px' + (grow === BIG_TILE ? ' · ' + tr('YouTube\'s big row') : '') : tr('Off');
}

/** The text under the tiles as the page says it */
export function textSays(text: TileText): string {
    return text === 't' ? tr('Title only') : text === 'n' ? tr('No text') : tr('All text');
}

/** How the text by the tiles follows their size as the page says it */
export function followSays(follow: TileFollow): string {
    return follow === 'f' ? tr('Off') : follow === 'b' ? tr('Tiles') : tr('Tiles and the focused row');
}

export class TileSizePage {
    el: HTMLElement;
    shown = false;
    private tabEls: HTMLElement[] = [];
    /** Each tab's name and what it covers (says), made as the page opens, in the language then */
    private texts: string[][] = [];
    private tabBox: HTMLElement;
    private covers: HTMLElement;
    private preset: HTMLElement;
    private presetValue: HTMLElement;
    /** The four lines, each its box, its name and its value */
    private lines: HTMLElement[] = [];
    private names: HTMLElement[] = [];
    private values: HTMLElement[] = [];
    private hint: HTMLElement;
    private buttons: HTMLElement[];
    /** The sizes as the page has them, as kept (value), and the ones set when it opened */
    private sizes: TileSizes = defaultTiles();
    /** The preset the sizes are (TILE_PRESETS' index; -1: Custom), and the tab the values were drawn for (-1: to be
     * drawn anew) */
    private presetAt = 0;
    private drawnTab = -1;
    private value = '';
    private setValue = '';
    /** The focus: where (ON_PRESETS, ON_TABS, ON_LINES, ON_BUTTONS), the tab (TABS' index: the screen shown wherever the
     * focus is), the line, the button */
    private on = ON_TABS;
    private tab = 0;
    private line = WIDTH;
    private button = 0;
    /** The part the hint was written for (-1: none since the page opened) */
    private hintOn = -1;
    private focused: HTMLElement | null = null;
    private focusedAs = '';
    private tabLines = new TabLines();
    private lastAt = 0;
    private restTimer = 0;
    private done: () => void = function () { return undefined; };

    /** behind: the screen of a tab (TABS; '' the presets) shown behind the page, told the screen Home stands for there
     * ('' none: main.ts tilesBehind) */
    constructor(parent: HTMLElement, private behind: (screen: TileScreen | 'all' | '') => TileScreen | 'all' | '') {
        var self = this;
        this.el = h('div', 'by-tilepage');
        setShown(this.el, false);
        var head = this.el.appendChild(h('div', 'by-tilepage-head')) as HTMLElement;
        head.appendChild(document.createTextNode(tr('Tile size')));
        this.preset = this.el.appendChild(h('div', 'by-tilepage-line')) as HTMLElement;
        this.preset.appendChild(h('div', 'by-tilepage-name', tr('Preset')));
        this.presetValue = this.preset.appendChild(h('div', 'by-tilepage-choice')) as HTMLElement;
        this.tabBox = this.el.appendChild(h('div', 'by-tilepage-tabs')) as HTMLElement;
        this.covers = this.el.appendChild(h('div', 'by-tilepage-covers')) as HTMLElement;
        for (var i = 0; i < 4; i++) {
            var line = this.el.appendChild(h('div', 'by-tilepage-line')) as HTMLElement;
            this.lines.push(line);
            this.names.push(line.appendChild(h('div', 'by-tilepage-name')) as HTMLElement);
            this.values.push(line.appendChild(h('div', 'by-tilepage-choice')) as HTMLElement);
        }
        var reset = this.el.appendChild(h('div', 'by-tilepage-reset')) as HTMLElement;
        this.el.appendChild(h('div', 'by-tilepage-note', tr('A focused row that grows lays two rows anew at each Up or Down: slower on older TVs (about 70 ms a key on a 2017 LG). Its text growing with it adds to that. Smaller tiles put more pictures on the screen at once, more to load; bigger ones fewer. The smallest put many pictures on the screen at once, which older TVs are slower to load and draw.')));
        var foot = this.el.appendChild(h('div', 'by-tilepage-foot')) as HTMLElement;
        this.buttons = [reset.appendChild(h('div', 'by-tilepage-button', tr('Reset'))) as HTMLElement].concat([tr('Save'), tr('Reset all to defaults')].map(function (name) {
            return foot.appendChild(h('div', 'by-tilepage-button', name)) as HTMLElement;
        }));
        this.hint = this.el.appendChild(h('div', 'by-tilepage-hint')) as HTMLElement;
        parent.appendChild(this.el);
        // A click: a tab shows its screen, a line or the presets the focus there (then Left and Right), a button the
        // focus on it, then OK
        takesPointer(this.el, function (target) {
            var t = holding(self.tabEls.map(function (e) { return { el: e }; }), target);
            var l = holding(self.lines.map(function (e) { return { el: e }; }), target);
            var b = holding(self.buttons.map(function (e) { return { el: e }; }), target);
            if (t >= 0) {
                self.on = ON_TABS;
                self.tabLines.reset();
                self.toTab(t, 0);
                return { key: 0 };
            }
            if (l >= 0 || self.preset.contains(target)) {
                self.on = l >= 0 ? ON_LINES : ON_PRESETS;
                self.line = Math.max(0, l);
                self.draw();
                self.later(0);
                return { key: 0 };
            }
            if (b < 0) {
                return null;
            }
            self.on = ON_BUTTONS;
            self.button = b;
            self.draw();
            return {};
        });
    }

    /** Opens it on All with the sizes as set (topics: the topic screens as the sidebar names them); done: closed. The
     * tabs' names made anew (in the language now) */
    open(topics: string, done: () => void): void {
        var self = this;
        this.done = done;
        this.shown = true;
        this.setValue = keptTiles(prefs().tileSizes);
        this.take(this.setValue);
        this.tabBox.innerHTML = '';
        this.texts = TABS.map(function (tab) { return says(tab, topics); });
        this.tabEls = this.texts.map(function (text) { return self.tabBox.appendChild(h('div', 'by-tilepage-tab', text[0])) as HTMLElement; });
        this.focused = null;
        this.on = ON_PRESETS;
        this.line = WIDTH;
        this.hintOn = -1;
        this.tabLines.open(this.tabEls);
        this.toTab(0, 0);
        setShown(this.el, true);
    }

    /** Closed; save: the sizes as the page has them set (one store write, where they changed), else the ones set before
     * stay; the app shows the ones set */
    close(save?: boolean): void {
        if (!this.shown) {
            return;
        }
        this.shown = false;
        clearTimeout(this.restTimer);
        if (save && this.value !== this.setValue) {
            setLookPart('tileSizes', this.value);
        }
        tryTileSizes(null);
        setShown(this.el, false);
        this.done();
    }

    layer(): HTMLElement | null {
        return this.shown ? this.el : null;
    }

    onKey(code: number): boolean {
        if (this.on === ON_BUTTONS) {
            this.buttonsKey(code);
        } else if (this.on === ON_LINES) {
            this.linesKey(code);
        } else if (this.on === ON_PRESETS) {
            this.presetsKey(code);
        } else if (code === KEY.BACK) {
            this.close();
        } else {
            var to = this.tabLines.move(this.tab, code);
            if (to === BELOW) {
                this.on = ON_LINES;
                this.line = WIDTH;
                this.draw();
            } else if (to !== this.tab) {
                this.toTab(to, this.rest());
            } else if (code === KEY.UP) {
                // (Up from the tabs' first line: the presets, Home behind)
                this.on = ON_PRESETS;
                this.draw();
                this.later(this.rest());
            }
        }
        return true;
    }

    /** A key on the presets: Left and Right the one before or after (from Custom: the last or the first); Down or OK to
     * the tabs; Back closes the page without the sizes */
    private presetsKey(code: number): void {
        if (code === KEY.LEFT || code === KEY.RIGHT) {
            var n = TILE_PRESETS.length;
            var at = this.presetAt;
            var by = code === KEY.RIGHT ? 1 : -1;
            var to = at < 0 ? (by > 0 ? 0 : n - 1) : (at + by + n) % n;
            this.take(TILE_PRESETS[to].value);
            this.draw();
            this.later(this.rest());
        } else if (code === KEY.DOWN || code === KEY.OK) {
            this.on = ON_TABS;
            this.draw();
            this.later(this.rest());
        } else if (code === KEY.BACK) {
            this.close();
        }
    }

    /** A key on the lines: Left a step smaller, Right larger; Up and Down from line to line (Up from the first to the
     * tab, Down from the last to Reset); OK and Back back to the tab */
    private linesKey(code: number): void {
        if (code === KEY.LEFT || code === KEY.RIGHT) {
            var rest = this.rest();
            if (this.step(code === KEY.RIGHT ? 1 : -1)) {
                this.draw();
                this.later(rest);
            }
            return;
        }
        if (code === KEY.DOWN) {
            if (this.line < FOLLOW) {
                this.line++;
            } else {
                this.on = ON_BUTTONS;
                this.button = RESET;
            }
        } else if (code === KEY.UP) {
            if (this.line > WIDTH) {
                this.line--;
            } else {
                this.on = ON_TABS;
            }
        } else if (code === KEY.OK || code === KEY.BACK) {
            this.on = ON_TABS;
        } else {
            return;
        }
        this.draw();
    }

    /** A key on the buttons: Down from Reset to Save, Up from the foot to Reset and from Reset to the last line, Left and
     * Right between Save and Reset all to defaults; OK presses one (Save: set, closed; a reset: the focus stays); Back
     * back to the tab */
    private buttonsKey(code: number): void {
        var foot = this.button !== RESET;
        if (code === KEY.LEFT || code === KEY.RIGHT) {
            if (foot) {
                this.button = code === KEY.RIGHT ? RESET_ALL : SAVE;
            }
        } else if (code === KEY.DOWN) {
            if (!foot) {
                this.button = SAVE;
            }
        } else if (code === KEY.UP) {
            if (foot) {
                this.button = RESET;
            } else {
                this.on = ON_LINES;
                this.line = FOLLOW;
            }
        } else if (code === KEY.OK && this.button === SAVE) {
            this.close(true);
            return;
        } else if (code === KEY.OK) {
            // (Reset: All's to the default, a screen's to All's; Reset all to defaults: every one)
            var tab = TABS[this.tab];
            if (this.button === RESET_ALL) {
                this.take('');
            } else {
                if (tab === 'all') {
                    this.sizes.all = defaultTiles().all;
                } else {
                    delete this.sizes.own[tab];
                }
                this.changed();
            }
            this.later(0);
        } else if (code === KEY.BACK) {
            this.on = ON_TABS;
        }
        this.draw();
    }

    /** How long what a key picked waits to go to the app: a key of its own not at all, one of several held until the keys
     * rest (ui/colours.ts holdRest) */
    private rest(): number {
        var now = Date.now();
        var rest = holdRest(now - this.lastAt);
        this.lastAt = now;
        return rest;
    }

    /** The sizes of a kept string as the page's */
    private take(value: string): void {
        this.sizes = readTiles(value);
        this.changed();
    }

    /** The sizes changed: kept anew as a string, the preset they are (its index in TILE_PRESETS; -1 Custom: the value
     * is kept as TILE_PRESETS' are, so a plain comparison), the values to be drawn anew */
    private changed(): void {
        this.value = tilesValue(this.sizes);
        this.presetAt = presetIndex(this.value);
        this.drawnTab = -1;
    }

    /** Tab i shown: its line, its values; what is behind it after rest ms */
    private toTab(i: number, rest: number): void {
        this.tab = i;
        this.tabEls.forEach(function (el, n) { toggleClass(el, 'by-tilepage-tab--on', n === i); });
        this.draw();
        this.later(rest);
    }

    /** The line's value a step (by: -1 or 1) smaller or larger in the tab's sizes (a screen's taken from All's, its
     * own from then on); a growth no larger than the tiles goes a step past them (none past the largest). Whether it
     * moved */
    private step(by: number): boolean {
        var tab = TABS[this.tab];
        var size = sizeOf(this.sizes, tab);
        var w = size.w;
        var grow = size.grow;
        var text = size.text;
        var follow = size.follow;
        if (this.line === WIDTH) {
            w = stepIn(TILE_WIDTHS, w, by);
            // (a growth no wider than the tiles: a step past them, none past the largest)
            if (grow && grow <= w) {
                grow = TILE_WIDTHS[TILE_WIDTHS.indexOf(w) + 1] || 0;
            }
        } else if (this.line === GROW) {
            // (Off, then each width past the tiles')
            grow = grow ? stepIn(TILE_WIDTHS, grow, by) : by > 0 ? TILE_WIDTHS[TILE_WIDTHS.indexOf(w) + 1] || 0 : 0;
            if (grow <= w) {
                grow = 0;
            }
        } else if (this.line === TEXT) {
            text = stepIn(TILE_TEXTS, text, by);
        } else {
            // (Off at the left, the tiles and the focused row at the right)
            follow = stepIn(TILE_FOLLOWS, follow, by);
        }
        if (w === size.w && grow === size.grow && text === size.text && follow === size.follow) {
            return false;
        }
        var made: TileSize = { w: w, grow: grow, text: text, follow: follow };
        if (tab === 'all') {
            this.sizes.all = made;
        } else {
            this.sizes.own[tab] = made;
        }
        this.changed();
        return true;
    }

    /** The sizes as the page has them shown on the app (those set, Home as itself: none tried), with the screen of the
     * focus behind the page, after rest ms */
    private later(rest: number): void {
        var self = this;
        clearTimeout(this.restTimer);
        var asked = ++this.asked;
        var go = function (): void {
            if (self.shown && asked === self.asked) {
                var as = self.behind(self.on === ON_PRESETS ? '' : TABS[self.tab]);
                tryTileSizes(self.value === self.setValue && !as ? null : self.value, as);
            }
        };
        // (never within the key: the screen behind may change, and be laid out anew)
        if (rest) {
            this.restTimer = setTimeout(go, rest) as unknown as number;
        } else {
            afterFrame(go);
        }
    }

    /** The goes asked (later): one asked since drops the one before */
    private asked = 0;

    /** The preset, the tab's line and its values, the focus where it is and its hint */
    private draw(): void {
        // (the values written only where they or the tab changed, not as the focus moves)
        if (this.drawnTab !== this.tab) {
            this.drawnTab = this.tab;
            var tab = TABS[this.tab];
            var own = tab === 'all' || !!this.sizes.own[tab];
            var size = sizeOf(this.sizes, tab);
            setText(this.presetValue, presetName(this.presetAt < 0 ? 'custom' : TILE_PRESETS[this.presetAt].id));
            setText(this.covers, this.texts[this.tab][1]);
            var same = own ? '' : ' · ' + tr('Same as all');
            setText(this.names[WIDTH], tr('Tile size') + same);
            setText(this.names[GROW], tr('Focused row grows') + same);
            setText(this.names[TEXT], tr('Text under tiles') + same);
            setText(this.names[FOLLOW], tr('Text follows tile size') + same);
            setText(this.values[WIDTH], widthSays(size.w));
            setText(this.values[GROW], growSays(size.grow));
            setText(this.values[TEXT], textSays(size.text));
            setText(this.values[FOLLOW], followSays(size.follow));
            for (var i = 0; i < this.lines.length; i++) {
                toggleClass(this.lines[i], 'by-tilepage-line--same', !own);
            }
        }
        // (written only as the focus goes to another part, not at each step; on the buttons none: each says what it does)
        if (this.on !== this.hintOn) {
            this.hintOn = this.on;
            setText(this.hint, this.on === ON_LINES ? tr('Left / Right: size · OK or Back: done') : this.on === ON_BUTTONS ? '' :
                this.on === ON_PRESETS ? tr('Left / Right: preset · Down: screens · Back: leave without saving') :
                tr('Arrows: screen · OK: sizes · Back: leave without saving'));
        }
        var to = this.on === ON_BUTTONS ? this.buttons[this.button] : this.on === ON_LINES ? this.lines[this.line] :
            this.on === ON_PRESETS ? this.preset : this.tabEls[this.tab];
        if (to !== this.focused) {
            // (each part's own focus class: a tab's, a line's, a button's)
            var focus = this.on === ON_BUTTONS ? 'by-tilepage-button--focused' : this.on === ON_TABS ? 'by-tilepage-tab--focused' : 'by-tilepage-line--focused';
            if (this.focused) {
                toggleClass(this.focused, this.focusedAs, false);
            }
            toggleClass(to, focus, true);
            this.focused = to;
            this.focusedAs = focus;
        }
    }
}
