// Side panel on the right of the watch and channel pages, where YouTube's TV app opens its
// lists (settings, description, comments, About): a title over a column of lines navigated with
// Up/Down (the list scrolls to keep the focused line in view; a list opens on its chosen line).
// A line is a choice (OK picks it; the chosen one has a checkmark; the panel closes unless the
// line stays, then the list is redrawn to show the change, or goes back to the list under it: PanelLine.back), text to read, or a heading the focus passes over. A list pushed over
// another returns to it on Back (or Left); otherwise Back closes the panel. A click (the Magic Remote's pointer) is OK
// on the line under it; a click beside the panel is Back (core/pointer.ts: the panel is the open layer). Styled by
// themes/<id>.css (by-panel, by-line).
// A long list is made as the focus comes near its lines (made): it opens with those around the focused one (BEFORE,
// AFTER), a step down adds one at the end, a step up past the first made ones adds AFTER more at the top, the list kept
// where it is on screen meanwhile so it slides as it always did (above). Measured on the 2017 TV (2026-12-09), the
// player's Speed list (76 speeds, issue #26): all made at once, shown 41 ms after the key (12 speeds: 29); made near the
// focus, 30 ms. A line added at the top moves the list's layer under it (drawn anew whole: a step up that added one
// took 33 ms where 28 was usual), so they come AFTER at a time, not one a step (a batch: one frame at the most). Not as
// Settings' long lists (views/settings.ts windowIn: made from the top, hidden outside the window): a list opened far
// down would make all the lines above its focus at once (the Speed list at 3x: 72 of 76, the 41 ms of all).

import { drawnAt, h, setShown, setText, toggleClass, translate } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY } from '../core/keys.js';
import { takesPointer } from '../core/pointer.js';
import { icon } from './icons.js';
import { TextPage } from './text-page.js';

/** The focused line is kept this far below the list's top (so the line above it shows) */
var ROOM = 120;
/** Lines made before and after the focused one (a line is 44 px at the least: over ROOM above, the panel's height
 * below) */
var BEFORE = 4;
var AFTER = 16;

/** A line of the panel: a choice, or text to read */
export interface PanelLine {
    label: string;
    /** A small line under it */
    under?: string;
    /** Body text, not a choice's weight */
    plain?: boolean;
    /** Above the lines it heads: not focused */
    heading?: boolean;
    /** A choice: the one chosen has the checkmark */
    chosen?: boolean;
    action?: () => void;
    /** The panel stays open after the action (it opened another, or shows the change) */
    stay?: boolean;
    /** A pick in a list pushed over another: after the action the panel goes back to that one, drawn anew (the pick
     * shows there, more can be set); in a list opened on its own the panel closes as ever */
    back?: boolean;
    /** Called as the line gets the focus (a choice tried at once where it is seen: the player's subtitle size) */
    focus?: () => void;
}

/** A list in the panel: its title, a line builder (rerun when it changes or is returned to), its focus (-1: its
 * chosen line) */
interface List {
    title: string;
    lines: () => PanelLine[];
    focused: number;
    /** Called as the list goes (Back, the panel closed, another opened in its place): what its lines tried let go */
    leave?: () => void;
}

/** List goes: told (List.leave) */
function leaveList(list: List): void {
    if (list.leave) {
        list.leave();
    }
}

/** Lines of a text by paragraph (blank lines between them), as text to read */
export function paragraphs(text: string): PanelLine[] {
    var lines: PanelLine[] = [];
    text.split(/\n\s*\n/).forEach(function (part) {
        if (part.trim()) {
            lines.push({ label: part.trim(), plain: true });
        }
    });
    return lines;
}

export class SidePanel {
    shown = false;
    /** Called as it closes (the watch page: the player's end that waits for it, player/own-player.ts endGoesOn) */
    onClose: () => void = function () { return undefined; };
    private el: HTMLElement;
    private title: HTMLElement;
    private list: HTMLElement;
    /** The shown list's lines, and those made of them (by index: from first to end) */
    private lines: PanelLine[] = [];
    private rows: HTMLElement[] = [];
    private first = 0;
    private end = 0;
    private focused = 0;
    /** Open lists; the last one is shown */
    private stack: List[] = [];
    /** A text typed over it (type) */
    private typing: TextPage | null = null;

    constructor(parent: HTMLElement) {
        this.el = h('div', 'by-panel');
        this.title = h('div', 'by-panel-title');
        var view = h('div', 'by-panel-view');
        this.list = h('div', 'by-panel-list');
        view.appendChild(this.list);
        this.el.appendChild(this.title);
        this.el.appendChild(view);
        setShown(this.el, false);
        parent.appendChild(this.el);
    }

    /** The panel while open (null: closed): the pointer's layer, a click beside it is Back (core/pointer.ts) */
    layer(): HTMLElement | null {
        return this.typing && this.typing.layer() || (this.shown ? this.el : null);
    }

    /** A text typed on the app's keyboard over the panel (a playlist's name); taken with it as the tick is pressed
     * (Back: not), the panel as it was under it */
    type(title: string, text: string, taken: (text: string) => void): void {
        var el = this.el;
        this.typing = this.typing || new TextPage(el.parentNode as HTMLElement);
        // (the panel sits above the keyboard's page: hidden while it's typed on)
        setShown(el, false);
        this.typing.open(title, text, true, function (typed) {
            setShown(el, true);
            taken(typed);
        });
    }

    /** Opens a list on its own (closing any open ones); focus: the focused line (none: its chosen one) */
    open(title: string, lines: PanelLine[] | (() => PanelLine[]), focus?: number): void {
        this.leaveAll();
        this.push(title, lines, focus);
    }

    /** A list loaded from YouTube: "Loading <what>" until asked resolves, then lines(got), or a failure line; pushed
     * over the shown list (push), else opened on its own */
    openAsked<T>(title: string, asked: Promise<T>, lines: (got: T) => PanelLine[], what: string, push?: boolean): void {
        var got: T | null = null;
        var failed = false;
        var self = this;
        var made = function (): PanelLine[] {
            return got !== null ? lines(got) : [{ label: failed ? tr('Could not load {1}.', what) : tr('Loading {1} …', what), plain: true }];
        };
        if (push) {
            this.push(title, made, 0);
        } else {
            this.open(title, made, 0);
        }
        asked.then(function (g) {
            got = g;
            self.refresh();
        }, function () {
            failed = true;
            self.refresh();
        });
    }

    /** Pushes a list over the shown one: Back returns to it, focus kept; leave: called as it goes */
    push(title: string, lines: PanelLine[] | (() => PanelLine[]), focus?: number, leave?: () => void): void {
        var top = this.stack[this.stack.length - 1];
        if (top) {
            top.focused = this.focused;
        }
        var made = typeof lines === 'function' ? lines : function () { return lines; };
        this.stack.push({ title: title, lines: made, focused: focus === undefined ? -1 : focus, leave: leave });
        this.draw();
    }

    /** Every open list goes, the newest first, each told (List.leave) */
    private leaveAll(): void {
        var lists = this.stack;
        this.stack = [];
        for (var i = lists.length - 1; i >= 0; i--) {
            leaveList(lists[i]);
        }
    }

    /** Whether the list shown is the one opened with these lines */
    showing(lines: () => PanelLine[]): boolean {
        return this.shown && this.stack[this.stack.length - 1].lines === lines;
    }

    /** Rebuilds the shown list (something in it changed), keeping the focus */
    refresh(): void {
        if (this.shown) {
            this.stack[this.stack.length - 1].focused = this.focused;
            this.draw();
        }
    }

    /** Line i's row, made (its pointer's click focuses it) */
    private made(i: number): HTMLElement {
        var self = this;
        var line = this.lines[i];
        var el = h('div', 'by-line' + (line.plain ? ' by-line--plain' : '') + (line.heading ? ' by-line--heading' : '') +
            (line.action ? ' by-line--choice' : ''));
        el.appendChild(h('div', 'by-line-label', line.label));
        if (line.under) {
            el.appendChild(h('div', 'by-line-under', line.under));
        }
        if (line.chosen) {
            el.appendChild(icon('check', 'by-check'));
        }
        takesPointer(el, function () {
            if (line.heading) {
                return null;
            }
            self.focus(i);
            return {};
        });
        return this.rows[i] = el;
    }

    /** The rows from BEFORE above line index to AFTER below it made (with those made, one run): above at the top, AFTER
     * more there at once (above), then below at the end */
    private fill(index: number): void {
        var from = Math.max(0, index - BEFORE);
        var to = Math.min(this.lines.length, index + AFTER + 1);
        if (this.first === this.end) {
            this.first = this.end = from;
        }
        if (from < this.first) {
            this.above(Math.max(0, from - AFTER));
        }
        while (this.end < to) {
            this.list.appendChild(this.made(this.end++));
        }
    }

    /** Rows made at the top down to from, the list kept where it is on screen (where its slide has it now: a held key's
     * steps come before a slide ends): its place moved by their height at once (the slide off for it, as ui/clock.ts
     * Day's mark at midnight), so the focus's step slides from there as ever. Read before this step changes anything
     * (focus), the list's layout taken once more */
    private above(from: number): void {
        var below = this.rows[this.first];
        var was = below.offsetTop;
        while (this.first > from) {
            this.list.insertBefore(this.made(--this.first), this.list.firstChild);
        }
        var at = drawnAt(this.list, true) - (below.offsetTop - was);
        this.list.style.webkitTransition = 'none';
        translate(this.list, 0, at);
        // (taken as it is before the slide is on again: the style read now, as ui/toast.ts does)
        void this.list.offsetWidth;
        this.list.style.webkitTransition = '';
    }

    close(): void {
        if (this.typing) {
            this.typing.close();
        }
        if (this.shown) {
            this.shown = false;
            this.leaveAll();
            setShown(this.el, false);
            this.onClose();
        }
    }

    onKey(code: number): void {
        if (this.typing && this.typing.shown) {
            this.typing.onKey(code);
            setShown(this.el, !this.typing.shown);
            return;
        }
        switch (code) {
            case KEY.UP:
            case KEY.DOWN:
                this.focus(this.step(this.focused, code === KEY.UP ? -1 : 1));
                break;
            case KEY.OK:
                var line = this.lines[this.focused];
                var depth = this.stack.length;
                if (line && line.action) {
                    line.action();
                    if (line.stay) {
                        // It changed something here (no other list opened): redraw
                        if (this.stack.length === depth) {
                            this.refresh();
                        }
                    } else if (line.back && this.stack.length === depth) {
                        this.up();
                    } else {
                        this.close();
                    }
                }
                break;
            case KEY.LEFT:
            case KEY.BACK:
                this.up();
                break;
        }
    }

    /** Back to the list under the one shown, drawn anew; with none under it the panel closes */
    private up(): void {
        if (this.stack.length > 1) {
            leaveList(this.stack.pop() as List);
            this.draw();
        } else {
            this.close();
        }
    }

    /** Draws the top list: title, lines, focus (-1: the chosen line, else the first) */
    private draw(): void {
        var top = this.stack[this.stack.length - 1];
        var lines = top.lines();
        setText(this.title, top.title);
        this.list.innerHTML = '';
        this.lines = lines;
        this.rows = [];
        this.first = this.end = 0;
        this.shown = true;
        setShown(this.el, !(this.typing && this.typing.shown));
        var at = top.focused;
        for (var i = 0; at < 0 && i < lines.length; i++) {
            if (lines[i].chosen) {
                at = i;
            }
        }
        this.focus(at < 0 ? this.step(-1, 1) : at);
    }

    /** The line way (1 down, -1 up) from index that is not a heading (none: index) */
    private step(index: number, way: number): number {
        for (var i = index + way; i >= 0 && i < this.lines.length; i += way) {
            if (!this.lines[i].heading) {
                return i;
            }
        }
        return index;
    }

    /** Focuses a line (past a heading), scrolling the list to keep it in view */
    private focus(index: number): void {
        var to = Math.max(0, Math.min(this.lines.length - 1, index));
        if (this.lines[to] && this.lines[to].heading) {
            to = this.step(to, 1);
        }
        var line = this.lines[to];
        // (its rows made first, and its place read, before anything here changes: above reads the layout as it is drawn)
        var top = 0;
        if (line) {
            this.fill(to);
            top = this.rows[to].offsetTop;
        }
        if (this.rows[this.focused]) {
            toggleClass(this.rows[this.focused], 'by-line--focused', false);
        }
        this.focused = to;
        if (line) {
            toggleClass(this.rows[to], 'by-line--focused', true);
            translate(this.list, 0, -Math.max(0, top - ROOM));
            if (line.focus) {
                line.focus();
            }
        }
    }
}
