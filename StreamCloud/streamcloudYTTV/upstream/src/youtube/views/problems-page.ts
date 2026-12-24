// Settings › About › Error log: what went wrong lately, for a report of a problem, on a page in Settings' look that a
// viewer photographs. Its lines are the app's own notes (core/problems.ts: a video the player gave up on, a request
// YouTube refused, Google's answer to a sign-in code, a script's error) and, around each of them, the player's log of
// that moment (player/play-log.ts), all cleaned of what a photo must not show (clean) and in English (they are for the
// app's maker; a video is named by its id, never its title). At the top the app's version, the device and whether
// someone is signed in; then what holds now (YouTube's bot check on this address and when it is tried again, the way
// a video's streams are asked first, whether HDR is played here with what the TV's engine answers about it, the line
// down: states that explain what the app does while nothing fails); then
// what happened, newest first; the lines of a start of the app before this one after a rule. Two buttons:
// "More detail" (a switch: on, the whole of the player's log shows between the notes; off, what of it is near one) and
// "Clear" (the list emptied: a problem tried again on an empty one). In a column in the middle of the screen, a line's
// time, level and part small above what happened. Up/Down move the list by half a page (ui/pager.ts), Left/Right the
// buttons, Back closes. Built when opened and emptied when closed; nothing of it runs otherwise. Styled by themes/<id>.css
// (by-settings-log).

import { h, setShown, setText } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY } from '../core/keys.js';
import { clean, forgetNoted, Noted, noted, thisRun } from '../core/problems.js';
import { clock24, dayMonth } from '../core/time.js';
import { entries, forgetLog, warned } from '../player/play-log.js';
import { icon } from '../ui/icons.js';
import { Pager } from '../ui/pager.js';
import { Pills } from '../ui/pills.js';

/** The player's log shown around a note: from this long before it to this long after (ms) */
var BEFORE_MS = 15000;
var AFTER_MS = 2000;
/** Lines drawn at most (the newest) */
var DRAWN = 160;

/** The page's name, and what it is for (the row's words in Settings, and the page's own under its title) */
export function problemsTitle(): string {
    return tr('Error log');
}
export function problemsHint(): string {
    return tr('What went wrong lately. Photograph this page to report a problem: it shows no account details.');
}

/** The lines to draw, newest first: this start's notes with the player's log between them (all of it, or what of it
 * is near a note or is a failure itself), then the errors kept from the starts before (not sorted in among these: a
 * TV's clock set right since would put them anywhere). A line of the log is cleaned here, as it is taken */
function lines(all: boolean): Noted[] {
    var run = thisRun();
    var notes = noted();
    var mine = notes.filter(function (n) { return n.run === run; });
    var log: Noted[] = entries().map(function (e) {
        return { at: e.at, level: warned(e.what) ? 'warn' : 'info', kind: 'player', text: e.what + (e.detail ? ' ' + e.detail : ''), raw: '', times: 1, run: run } as Noted;
    });
    // (what the log's other lines are near: the notes of this start, and the log's own failures)
    var marks = mine.concat(log.filter(function (l) { return l.level !== 'info'; }));
    if (!all) {
        log = log.filter(function (l) {
            return l.level !== 'info' || marks.some(function (n) { return l.at >= n.at - BEFORE_MS && l.at <= n.at + AFTER_MS; });
        });
    }
    var out: Noted[] = [];
    var i = 0;
    var j = 0;
    // (a note at the same millisecond as the log's line was written after it: the newer, so first)
    while ((i < mine.length || j < log.length) && out.length < DRAWN) {
        if (j >= log.length || i < mine.length && mine[i].at >= log[j].at) {
            out.push(mine[i++]);
        } else {
            log[j].text = clean(log[j].text);
            out.push(log[j++]);
        }
    }
    return out.concat(notes.slice(mine.length)).slice(0, DRAWN);
}

/** hh:mm:ss (24 hours, as logs are), with the day before it for a line of a start before this one */
function when(at: number, withDay: boolean): string {
    return (withDay ? dayMonth(at) + ' ' : '') + clock24(at, true);
}

var LEVELS: { [level: string]: string } = { err: 'ERR', warn: 'WARN', info: 'INFO' };

export class ProblemsPage {
    el: HTMLElement;
    private said: HTMLElement;
    private tick: HTMLElement;
    private box: HTMLElement;
    private list: HTMLElement;
    private foot: HTMLElement;
    private pills = new Pills('by-settings-button--focused');
    /** The whole of the player's log is shown (false: what is near a note) */
    private all = false;
    /** The list moved in its box by half a page at a key */
    private pager: Pager;
    /** Of each row of the list its number among the lines (0: a rule between starts, or the word that nothing went
     * wrong); how many lines there are */
    private numbers: number[] = [];
    private count = 0;
    shown = false;

    /** facts: the app's version and the device, as About says them; signedIn: whether someone is signed in; state:
     * what holds now that explains how the app goes about things (the bot check, the line: the list's first rows) */
    constructor(parent: HTMLElement, private facts: () => string, private signedIn: () => Promise<boolean>, private state: () => string[]) {
        var self = this;
        this.el = h('div', 'by-settings by-settings-log');
        this.el.appendChild(h('div', 'by-settings-title', problemsTitle()));
        this.said = this.el.appendChild(h('div', 'by-settings-log-facts')) as HTMLElement;
        this.el.appendChild(h('div', 'by-settings-log-hint', problemsHint()));
        var buttons = this.el.appendChild(h('div', 'by-settings-log-buttons')) as HTMLElement;
        // (a switch as Settings' choices are: a tick on it while it is on)
        var log = this.pills.add(buttons.appendChild(h('div', 'by-settings-button by-settings-log-button by-settings-log-button--switch', tr('More detail'))) as HTMLElement, function () {
            self.all = !self.all;
            self.build();
        });
        this.tick = log.appendChild(icon('check', 'by-check')) as HTMLElement;
        this.pills.add(buttons.appendChild(h('div', 'by-settings-button by-settings-log-button', tr('Clear'))) as HTMLElement, function () {
            forgetNoted();
            forgetLog();
            self.build();
        });
        this.box = this.el.appendChild(h('div', 'by-settings-log-box')) as HTMLElement;
        this.list = this.box.appendChild(h('div', 'by-settings-log-list')) as HTMLElement;
        this.pager = new Pager(this.list);
        this.foot = this.el.appendChild(h('div', 'by-settings-log-foot')) as HTMLElement;
        setShown(this.el, false);
        parent.appendChild(this.el);
    }

    open(): void {
        var self = this;
        this.shown = true;
        this.all = false;
        this.pills.focus(0);
        this.pills.setFocused(true);
        var facts = this.facts();
        setText(this.said, facts);
        // (whether someone is signed in: read from YouTube's own storage, a moment later)
        this.signedIn().then(function (yes) {
            if (self.shown) {
                setText(self.said, facts + ' · ' + (yes ? 'signed in' : 'guest'));
            }
        }, function () { return undefined; });
        this.build();
        setShown(this.el, true);
    }

    close(): void {
        this.shown = false;
        this.list.innerHTML = '';
        // (its rows let go)
        this.pager.forget();
        setShown(this.el, false);
    }

    /** The page while open (null: closed; the pointer's layer: core/pointer.ts) */
    layer(): HTMLElement | null {
        return this.shown ? this.el : null;
    }

    onKey(code: number): boolean {
        var self = this;
        if (code === KEY.BACK) {
            this.close();
            return true;
        }
        this.pills.key(code, { up: function () { return self.page(-1); }, down: function () { return self.page(1); } });
        return true;
    }

    /** The lines drawn anew (opened, the switch, cleared), from the newest */
    private build(): void {
        var drawn = lines(this.all);
        var run = thisRun();
        var list = this.list;
        setShown(this.tick, this.all);
        list.innerHTML = '';
        this.numbers = [];
        this.count = 0;
        // What holds now, before what happened (not lines of the log: not counted among them)
        var now = this.state();
        for (var s = 0; s < now.length; s++) {
            var row = list.appendChild(h('div', 'by-settings-log-line by-settings-log-line--now'));
            row.appendChild(h('div', 'by-settings-log-head', 'NOW'));
            row.appendChild(h('div', 'by-settings-log-text', clean(now[s])));
            this.numbers.push(0);
        }
        for (var i = 0; i < drawn.length; i++) {
            var l = drawn[i];
            // (a start of the app before this one, or the one before that: under a rule, its day with its time)
            if (l.run !== (i ? drawn[i - 1].run : run)) {
                list.appendChild(h('div', 'by-settings-log-run', 'the start of the app before, ' + when(l.run, true)));
                this.numbers.push(0);
            }
            // (a line: when, how bad and the app's part small above what happened, which reads across the column)
            var line = list.appendChild(h('div', 'by-settings-log-line by-settings-log-line--' + l.level));
            var head = line.appendChild(h('div', 'by-settings-log-head'));
            head.appendChild(h('span', 'by-settings-log-at', when(l.at, l.run !== run)));
            head.appendChild(h('span', 'by-settings-log-level', LEVELS[l.level]));
            head.appendChild(h('span', 'by-settings-log-kind', l.kind));
            line.appendChild(h('div', 'by-settings-log-text', l.text + (l.times > 1 ? ' ×' + l.times : '')));
            // (the failure as it came, small under its words: the codes and the reply's own start)
            if (l.raw) {
                line.appendChild(h('div', 'by-settings-log-raw', l.raw));
            }
            this.numbers.push(++this.count);
        }
        if (!drawn.length) {
            list.appendChild(h('div', 'by-settings-log-empty' + (now.length ? ' by-settings-log-empty--after' : ''), tr('Nothing has gone wrong since the app started.')));
            this.numbers.push(0);
        }
        // Where each row lies, read once here: a key moves the list by these, with no look at the layout
        this.pager.measure(this.box.clientHeight);
        this.drawFoot();
    }

    /** Half a page further (step 1) or back (-1); true (the key is taken either way) */
    private page(step: number): boolean {
        if (this.pager.page(step)) {
            this.drawFoot();
        }
        return true;
    }

    /** Which of the lines show whole: "3–14 / 31" (nothing: all of them show) */
    private drawFoot(): void {
        var first = 0;
        var last = 0;
        for (var i = this.pager.first; i >= 0 && i <= this.pager.last; i++) {
            if (this.numbers[i]) {
                first = first || this.numbers[i];
                last = this.numbers[i];
            }
        }
        setText(this.foot, first && (first > 1 || last < this.count) ? first + '–' + last + ' / ' + this.count : '');
    }
}
