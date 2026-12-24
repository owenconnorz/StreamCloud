// Lines read half a page at a time in a box that cuts them: Settings › About › Error log (views/problems-page.ts) and
// Settings › Shortcuts › Every button (views/shortcuts.ts). Where each line lies is read once (measure, after the list
// is filled); a key then moves the list by those numbers alone, with no look at the layout, by a transform, and hides
// the line an edge of the box would cut (no half a line of text at its foot): two elements' style at most.

import { translate } from '../core/dom.js';

export class Pager {
    /** Of each row of the list: its top and bottom (px, read once as it is measured); the box's height; how far the
     * list can move up at most, and how far it is moved */
    private tops: number[] = [];
    private bottoms: number[] = [];
    private view = 0;
    private most = 0;
    private top = 0;
    /** The rows the box's edges would cut, hidden while they are (the one at its foot; at the list's end the one at
     * its head) */
    private cut: HTMLElement[] = [];
    /** The rows wholly in view: the first and the last (indexes in the list; -1: none) */
    first = -1;
    last = -1;

    constructor(private list: HTMLElement) {}

    /** Where each of the list's rows lies read, in a box view high: shown from its top */
    measure(view: number): void {
        this.tops = [];
        this.bottoms = [];
        var rows = this.list.children;
        for (var r = 0; r < rows.length; r++) {
            var el = rows[r] as HTMLElement;
            this.tops.push(el.offsetTop);
            this.bottoms.push(el.offsetTop + el.offsetHeight);
        }
        this.view = view;
        this.most = Math.max(0, (this.bottoms[rows.length - 1] || 0) - view);
        this.top = 0;
        this.cut = [];
        this.place();
    }

    /** Whether the list, as measured, is longer than its box */
    scrolls(): boolean {
        return this.most > 0;
    }

    /** Half a page further (step 1) or back (-1), from a row's top; whether it moved */
    page(step: number): boolean {
        var tops = this.tops;
        var to = Math.max(0, Math.min(this.most, this.top + step * this.view * 0.5));
        // (from the top of the first row at or after there, so none is cut at the top; the end shows its last row whole)
        if (to < this.most) {
            for (var i = 0; i < tops.length; i++) {
                if (tops[i] >= to) {
                    to = Math.min(this.most, tops[i]);
                    break;
                }
            }
        }
        if (to === this.top) {
            return false;
        }
        this.top = to;
        this.place();
        return true;
    }

    /** The list let go of (emptied, or to be measured anew): unmoved, nothing hidden, not scrolling until measured */
    forget(): void {
        this.unhide();
        this.list.style.webkitTransform = '';
        this.most = this.top = 0;
    }

    /** The rows hidden as cut shown again */
    private unhide(): void {
        var cut = this.cut;
        for (var i = 0; i < cut.length; i++) {
            cut[i].style.visibility = '';
        }
        cut.length = 0;
    }

    /** The list moved to where it stands, the rows an edge of the box would cut hidden, which rows show whole */
    private place(): void {
        translate(this.list, 0, -this.top);
        var rows = this.list.children;
        var cut = this.cut;
        this.unhide();
        this.first = this.last = -1;
        for (var i = 0; i < this.tops.length; i++) {
            var above = this.tops[i] < this.top;
            var below = this.bottoms[i] > this.top + this.view;
            if (!above && !below) {
                this.first = this.first < 0 ? i : this.first;
                this.last = i;
            } else if (above ? this.bottoms[i] > this.top : this.tops[i] < this.top + this.view) {
                (rows[i] as HTMLElement).style.visibility = 'hidden';
                cut.push(rows[i] as HTMLElement);
            }
        }
    }
}
