// Edit top pills: the page of the sidebar's edit mode (views/rail.ts, its row "Edit top pills") that arranges the pills
// beside Home's and the topic screens' search bar, in the sidebar's own look (its rows, eyes and hints): every pill
// listed, the hidden ones dimmed, an eye at the right of each; OK picks the focused one up and Up/Down carry it, OK
// puts it down (Back: where it was), Left/Right show or hide it (all may be hidden: no pills), Back saves the arrangement
// and returns to the sidebar's rows. Only the pills the sidebar does not show are listed: a topic is in the sidebar or in
// the pills, never both (main.ts pillList). The viewer's order and hidden pills are stored by id (prefs pillOrder,
// pillHidden).

import { h, setClass, setText } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY, KEYS_GAP } from '../core/keys.js';
import { takesPointer } from '../core/pointer.js';
import { icon, setIcon } from '../ui/icons.js';
import { metrics } from '../ui/theme.js';

export interface PillItem {
    id: string;
    label: string;
    /** An icon of ui/icons.ts */
    icon: string;
}

var HINT_FOCUS = [tr('OK: pick up'), tr('Left/Right: show or hide'), tr('Back: done')].join(KEYS_GAP);
var HINT_RESET = [tr('OK: reset'), tr('Back: done')].join(KEYS_GAP);
var HINT_CARRY = [tr('Up/Down: move'), tr('OK: put down'), tr('Back: put back')].join(KEYS_GAP);
/** items in the viewer's order (ids; empty: the app's): one no longer known left out, one missing put back after the
 * item it follows in the app's order */
export function arranged<T extends { id: string }>(items: T[], order: string[]): T[] {
    var list: T[] = [];
    var at = function (id: string): number {
        for (var i = 0; i < items.length; i++) {
            if (items[i].id === id) {
                return i;
            }
        }
        return -1;
    };
    for (var i = 0; i < order.length; i++) {
        var n = at(order[i]);
        if (n >= 0 && list.indexOf(items[n]) < 0) {
            list.push(items[n]);
        }
    }
    for (var j = 0; j < items.length; j++) {
        if (list.indexOf(items[j]) < 0) {
            list.splice(j ? list.indexOf(items[j - 1]) + 1 : 0, 0, items[j]);
        }
    }
    return list;
}

export class PillsEdit {
    private box: HTMLElement;
    private rows: HTMLElement[] = [];
    private marks: HTMLElement[] = [];
    private reset: HTMLElement;
    private hint: HTMLElement;
    /** The items in their order, those hidden (by id), the row focused (the items, then Reset), and the order before
     * the one carried was picked up (null: none carried) */
    private list: PillItem[];
    private hidden: { [id: string]: boolean } = {};
    private at = 0;
    private before: PillItem[] | null = null;

    /** parent: the sidebar's element (the rows are its edit mode's); items, order and hidden: as stored; done(order,
     * hidden): Back saved them; back: the rows are gone */
    constructor(parent: HTMLElement, private items: PillItem[], order: string[], hidden: string[],
                private done: (order: string[], hidden: string[]) => void, private back: () => void) {
        var self = this;
        this.list = arranged(items, order);
        for (var k = 0; k < hidden.length; k++) {
            this.hidden[hidden[k]] = true;
        }
        this.box = parent.appendChild(h('div', 'by-pills-edit')) as HTMLElement;
        this.box.appendChild(h('div', 'by-rail-title', tr('Edit top pills')));
        this.hint = this.box.appendChild(h('div', 'by-rail-hint')) as HTMLElement;
        items.forEach(function (item, i) {
            var row = self.box.appendChild(h('div', 'by-rail-item')) as HTMLElement;
            row.appendChild(icon(item.icon, 'by-rail-icon'));
            row.appendChild(h('div', 'by-rail-label', item.label));
            var mark = row.appendChild(h('div', 'by-rail-mark')) as HTMLElement;
            self.rows.push(row);
            self.marks.push(mark);
            // (a click on a row focuses it, or puts the carried one there; on its eye it shows or hides the pill)
            takesPointer(row, function () {
                var to = self.list.indexOf(items[i]);
                if (!self.before) {
                    self.at = to;
                } else {
                    self.moveTo(to);
                }
                self.draw();
                return {};
            });
            takesPointer(mark, function () {
                if (self.before) {
                    return null;
                }
                self.at = self.list.indexOf(items[i]);
                return { key: KEY.RIGHT };
            });
        });
        this.reset = this.box.appendChild(h('div', 'by-rail-item by-rail-item--reset')) as HTMLElement;
        this.reset.appendChild(icon('history', 'by-rail-icon'));
        this.reset.appendChild(h('div', 'by-rail-label', tr('Reset to defaults')));
        takesPointer(this.reset, function () {
            self.at = self.list.length;
            self.draw();
            return {};
        });
        this.draw();
    }

    /** Every row in its place and class, the eyes and the hint */
    private draw(): void {
        var m = metrics().rail;
        var focused = this.at < this.list.length ? this.list[this.at] : null;
        for (var r = 0; r < this.list.length; r++) {
            var item = this.list[r];
            var i = this.items.indexOf(item);
            var on = item === focused;
            this.rows[i].style.top = m.editTop + r * m.editStep + 'px';
            setClass(this.rows[i], 'by-rail-item' + (on ? ' by-rail-item--focused' : '') + (on && this.before ? ' by-rail-item--carried' : '') +
                (this.hidden[item.id] ? ' by-rail-item--hidden' : ''));
            setIcon(this.marks[i], on && this.before ? 'reorder' : this.hidden[item.id] ? 'eyeoff' : 'eye');
        }
        this.reset.style.top = m.editTop + this.list.length * m.editStep + 'px';
        setClass(this.reset, 'by-rail-item by-rail-item--reset' + (!focused ? ' by-rail-item--focused' : ''));
        setText(this.hint, this.before ? HINT_CARRY : focused ? HINT_FOCUS : HINT_RESET);
    }

    /** The pill carried taken to row to */
    private moveTo(to: number): void {
        this.list.splice(to, 0, this.list.splice(this.at, 1)[0]);
        this.at = to;
    }

    /** Back: the arrangement stored, the rows gone, the sidebar's rows back */
    finish(): void {
        var self = this;
        if (this.box.parentNode) {
            this.box.parentNode.removeChild(this.box);
        }
        this.done(this.list.map(function (item) { return item.id; }),
            this.list.filter(function (item) { return self.hidden[item.id]; }).map(function (item) { return item.id; }));
        this.back();
    }

    /** A key (every key is its: Back leaves) */
    onKey(code: number): boolean {
        var last = this.list.length;
        if (this.before) {
            if (code === KEY.UP && this.at > 0) {
                this.moveTo(this.at - 1);
            } else if (code === KEY.DOWN && this.at < last - 1) {
                this.moveTo(this.at + 1);
            } else if (code === KEY.OK) {
                this.before = null;
            } else if (code === KEY.BACK) {
                var carried = this.list[this.at];
                this.list = this.before;
                this.at = this.list.indexOf(carried);
                this.before = null;
            }
        } else if (code === KEY.UP) {
            this.at = Math.max(0, this.at - 1);
        } else if (code === KEY.DOWN) {
            this.at = Math.min(last, this.at + 1);
        } else if (code === KEY.OK) {
            if (this.at === last) {
                this.list = this.items.slice();
                this.hidden = {};
                this.at = 0;
            } else {
                this.before = this.list.slice();
            }
        } else if ((code === KEY.LEFT || code === KEY.RIGHT) && this.at < last) {
            var id = this.list[this.at].id;
            this.hidden[id] = !this.hidden[id];
        } else if (code === KEY.BACK) {
            this.finish();
            return true;
        }
        this.draw();
        return true;
    }
}
