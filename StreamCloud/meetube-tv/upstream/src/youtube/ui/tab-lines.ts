// The tabs at the top of a page over the app (Settings › Theme › Tile size, Text size and Icons: by-tilepage-tab;
// Colours: by-colours-tab), wrapped on lines as their names need. Left and Right go from tab to tab in their order (on to the next line's first); Up and Down
// to the nearest tab across on the line above or below, measured from where a run of Up and Down began, so Down and Up
// again come back to the same tab; Down below the last line is the page's way into what is under the tabs, as OK on a
// tab is: the tabs a place of their own, and what they choose another under them.
// Speed: the tabs' places are read once, in the frame after the page opens (laid out then anyway), never at a key; a
// key before that frame reads them then, once; a font that comes in later (the one chosen in Settings, loaded as it is
// first used) wraps them anew: an open page's places are read again in the frame after its arrival, a closed one's at
// its next opening.

import { afterFrame, onFontsLoaded } from '../core/dom.js';
import { KEY } from '../core/keys.js';

/** move's answer for OK on a tab and Down below the last line: into what is under the tabs */
export var BELOW = -1;
/** The pages' word for a key that is not for the tabs (the focus under them) */
export var NOT_TABS = -2;

/** Each TabLines made (a page's own, for as long as the app runs): told when a font comes in */
var made: TabLines[] = [];
onFontsLoaded(function () {
    for (var i = 0; i < made.length; i++) {
        made[i].fontCame();
    }
});

export class TabLines {
    private els: HTMLElement[] = [];
    /** Each tab's line (0 the first) and the middle of it across (null: not read since the tabs were made) */
    private lines: number[] | null = null;
    private mids: number[] = [];
    /** Where across a run of Up and Down began (-1: none) */
    private across = -1;

    constructor() {
        made.push(this);
    }

    /** The page opened with these tabs (made anew): their places read in the frame after */
    open(els: HTMLElement[]): void {
        this.els = els;
        this.lines = null;
        this.across = -1;
        this.readSoon();
    }

    /** A font came in: the tabs may wrap anew. A shown page's places read again in the frame after (not at a key), a
     * hidden one's at its next opening */
    fontCame(): void {
        this.lines = null;
        if (this.els.length && this.els[0].offsetParent) {
            this.readSoon();
        }
    }

    /** A tab chosen otherwise than by move (a click), or the focus gone from the tabs: Up and Down measured from the
     * tab they start on again */
    reset(): void {
        this.across = -1;
    }

    /** Where a key (code) goes from tab at: a tab (at itself where none is that way: Left on the first, Right on the
     * last, Up on the first line; another key), or BELOW (OK, or Down on the last line) */
    move(at: number, code: number): number {
        if (code === KEY.OK) {
            this.across = -1;
            return BELOW;
        }
        if (code === KEY.LEFT || code === KEY.RIGHT) {
            this.across = -1;
            return Math.max(0, Math.min(this.els.length - 1, at + (code === KEY.RIGHT ? 1 : -1)));
        }
        var way = code === KEY.DOWN ? 1 : code === KEY.UP ? -1 : 0;
        if (!way) {
            return at;
        }
        if (!this.lines) {
            this.measure();
        }
        var lines = this.lines as number[];
        var mid = this.across >= 0 ? this.across : this.mids[at];
        var best = -1;
        for (var i = 0; i < lines.length; i++) {
            if (lines[i] === lines[at] + way && (best < 0 || Math.abs(this.mids[i] - mid) < Math.abs(this.mids[best] - mid))) {
                best = i;
            }
        }
        if (best >= 0) {
            this.across = mid;
            return best;
        }
        this.across = -1;
        return way > 0 ? BELOW : at;
    }

    /** The places read in the frame after this one, unless a key has read them by then */
    private readSoon(): void {
        var self = this;
        var els = this.els;
        afterFrame(function () {
            if (self.els === els && !self.lines) {
                self.measure();
            }
        });
    }

    /** Each tab's line and middle across, as laid out (a page's own text: no text size changes them while it is open) */
    private measure(): void {
        var lines: number[] = [];
        var mids: number[] = [];
        var line = 0;
        for (var i = 0; i < this.els.length; i++) {
            var el = this.els[i];
            if (i && el.offsetTop > this.els[i - 1].offsetTop) {
                line++;
            }
            lines.push(line);
            mids.push(el.offsetLeft + el.offsetWidth / 2);
        }
        this.lines = lines;
        this.mids = mids;
    }
}
