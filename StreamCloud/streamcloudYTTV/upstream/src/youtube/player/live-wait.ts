// The words over a live stream or a premiere not begun yet, laid out as YouTube's own TV app shows its waiting screen
// in its place (seen 2026-12-07 in its TV site, youtube.com/tv as a Cobalt TV asks it: the title at the top, under it
// "Live in 2 days • December 10 at 12:00 AM", its slate's picture under all, Notify me at its foot; its reply:
// LIVE_STREAM_OFFLINE with that slate, api/streams.ts Upcoming): its title, how far off it is and when, in the device's
// own time as the app writes dates and times (core/time.ts: no toLocale*String) - "Live in 2 days · 10.12. at 00:00",
// "Live in 5 hours · today at 21:15", its last two hours counting down, past it "Starting soon" -, its channel, and that
// it plays by itself once it starts; at its foot Play (focused: asks YouTube now, played if it is live) and, for an
// account, Notify me (YouTube's reminder: the account's phone told when it begins; and a toast here, api/reminders.ts),
// "Notification on" while set. The slate is the player's poster under them (it fades out once the stream plays); the
// player asks YouTube again on this module's schedule (liveAskIn: own-player.ts waitLive), which ends: then it says
// so, and OK asks again. Shown, its words change once a minute, in the last two hours once a second; hidden, nothing
// runs.

import { chooseReminder, chosenReminder, remindHere } from '../api/reminders.js';
import { Remind, Upcoming } from '../api/streams.js';
import { h, setShown, setText, toggleClass } from '../core/dom.js';
import { tr, trn } from '../core/i18n.js';
import { clock, dayMonth, localClock } from '../core/time.js';
import { apply } from '../ui/account.js';
import { icon } from '../ui/icons.js';
import { Pills } from '../ui/pills.js';

var MINUTE_MS = 60000;
var HOUR_MS = 3600000;
var DAY_MS = 86400000;
/** Within this of its start (ms), counted down by the second */
var COUNT_DOWN_MS = 2 * HOUR_MS;
/** YouTube asked again (liveAskIn): while the start is far, every LIVE_FAR_MS at the most (a stream moved meanwhile);
 * from LIVE_EARLY_MS before it to LIVE_FAST_MS past it at YouTube's own interval (Upcoming.poll, 15 s), as its own
 * players ask; then every minute to an hour past it, every 5 minutes to LIVE_LAST_MS past it; then no more (a stream
 * that never began: nothing asked for it for days, the screensaver over it), until OK. A start not told (a stream gone
 * offline) counts from when the waiting began */
var LIVE_FAR_MS = 6 * HOUR_MS;
var LIVE_EARLY_MS = 2 * MINUTE_MS;
var LIVE_FAST_MS = 10 * MINUTE_MS;
var LIVE_LAST_MS = 6 * HOUR_MS;

export class LiveWait {
    el: HTMLElement;
    private when: HTMLElement;
    private title: HTMLElement;
    private channel: HTMLElement;
    private note: HTMLElement;
    /** Play and Notify me, and the latter's words */
    private buttons = new Pills('by-pill--focused');
    private bell: HTMLElement;
    private bellLabel: HTMLElement;
    /** The stream shown (its id, its name for its reminder here) and the account's reminder of it (null: none offered) */
    private id = '';
    private named = '';
    private remind: Remind | null = null;
    /** When the stream is to begin (ms; 0: not told), whether nothing more is asked for it, and the timer that writes
     * its words anew */
    private start = 0;
    private over = false;
    private timer = 0;

    /** play: Play's press (the player asks YouTube for the stream now) */
    constructor(parent: HTMLElement, play: () => void) {
        var self = this;
        this.el = h('div', 'by-player-live');
        this.title = h('div', 'by-player-live-title');
        this.when = h('div', 'by-player-live-when');
        this.channel = h('div', 'by-player-live-channel');
        this.el.appendChild(this.title);
        this.el.appendChild(this.when);
        this.el.appendChild(this.channel);
        this.note = h('div', 'by-player-live-note');
        this.el.appendChild(this.note);
        var row = h('div', 'by-player-live-buttons');
        var pill = function (name: string, label: string, press: () => void, usable?: () => boolean): HTMLElement {
            var el = row.appendChild(self.buttons.add(h('div', 'by-pill'), press, usable)) as HTMLElement;
            el.appendChild(icon(name, 'by-pill-icon'));
            el.appendChild(h('span', '', label));
            return el;
        };
        pill('play', tr('Play'), play);
        // (while YouTube offers it, and not once nothing more is asked: OK is then "check again")
        this.bell = pill('bell', '', function () {
            if (self.remind) {
                self.flip(self.remind);
            }
        }, function () { return !!self.remind && !self.over; });
        this.bellLabel = this.bell.lastChild as HTMLElement;
        this.el.appendChild(row);
        setShown(this.el, false);
        parent.appendChild(this.el);
    }

    get shown(): boolean {
        return !!this.timer;
    }

    /** Shown for the stream id (up: as YouTube's reply describes it), titled title, of channel; over: nothing more is
     * asked for it (liveAskIn: -1), OK on Play asks again. Play is focused as it shows, and again as Notify me goes */
    show(id: string, title: string, channel: string, up: Upcoming, over?: boolean): void {
        var fresh = !this.shown || id !== this.id;
        setText(this.title, title);
        setText(this.channel, channel);
        setText(this.note, over ? tr('Press OK to check again') : tr('Plays by itself once it starts'));
        this.id = id;
        this.named = title || channel;
        this.start = up.start;
        this.over = !!over;
        var r = this.remind = up.remind;
        if (r) {
            // (YouTube's reply tells it as it was for a while after the viewer changed it: as chosen then)
            var chosen = chosenReminder(id);
            r.set = chosen === null ? r.set : chosen;
            remindHere(id, this.named, this.start, r.set);
        }
        this.drawRemind();
        this.buttons.draw();
        if (fresh || !r || this.over) {
            this.buttons.focus(0);
        }
        this.buttons.setFocused(true);
        clearTimeout(this.timer);
        this.write();
        setShown(this.el, true);
    }

    hide(): void {
        if (this.timer) {
            clearTimeout(this.timer);
            this.timer = 0;
            setShown(this.el, false);
        }
    }

    /** Left and Right along its buttons, OK presses the focused one (true: taken) */
    key(code: number): boolean {
        return this.buttons.key(code);
    }

    /** Notify me's press: YouTube's reminder of the stream shown set, or taken off, at once (back as it was where
     * YouTube did not take it; told by a toast once it did), and the reminder here with it */
    private flip(r: Remind): void {
        var self = this;
        var id = this.id;
        var named = this.named;
        var start = this.start;
        apply(r, 'set', !r.set, r.set ? r.off : r.on, function () {
            chooseReminder(id, r.set);
            remindHere(id, named, start, r.set);
            // (a reply that came meanwhile: as chosen)
            if (self.remind && self.id === id) {
                self.remind.set = r.set;
                self.drawRemind();
            }
        }, tr('Could not change the notifications.'), r.set ? tr('Notification off') : tr('You will be notified when it starts'));
    }

    /** Notify me as the reminder is ("Notification on" while set) */
    private drawRemind(): void {
        if (this.remind) {
            setText(this.bellLabel, this.remind.set ? tr('Notification on') : tr('Notify me'));
            toggleClass(this.bell, 'by-pill--on', this.remind.set);
        }
    }

    /** Its words as of now, and again at the next second (counting down) or minute */
    private write(): void {
        var now = Date.now();
        setText(this.when, this.over ? tr('Not live yet') : liveWhen(this.start, now));
        var left = this.start - now;
        var self = this;
        // (a minute's words a moment past the minute, as the clock's: main.ts tickClock)
        this.timer = setTimeout(function () { self.write(); }, left > 0 && left <= COUNT_DOWN_MS ? 1000 - now % 1000 : MINUTE_MS - now % MINUTE_MS + 50) as unknown as number;
    }
}

/** When a stream to begin at start (ms; 0: not told) begins, as of now, in the device's own time: how far off (whole
 * days from two days on, else whole hours; its last two hours counted down) and when */
export function liveWhen(start: number, now: number): string {
    var left = start - now;
    if (!start || left <= 0) {
        return tr('Starting soon');
    }
    if (left <= COUNT_DOWN_MS) {
        return tr('Live in {1}', clock(Math.ceil(left / 1000)));
    }
    var off = left >= 2 * DAY_MS ? trn('Live in {1} days', Math.floor(left / DAY_MS)) : trn('Live in {1} hours', Math.floor(left / HOUR_MS));
    var days = Math.round((midnight(start) - midnight(now)) / DAY_MS);
    var at = localClock(start);
    return off + ' · ' + (days === 0 ? tr('today at {1}', at) : days === 1 ? tr('tomorrow at {1}', at) : tr('{1} at {2}', dayMonth(start), at));
}

/** When YouTube is asked again for a stream not begun yet (up), as of now (ms from now; -1: no more until the viewer
 * asks), the waiting having begun at since: LIVE_FAR_MS and the rest above */
export function liveAskIn(up: Upcoming, now: number, since: number): number {
    var start = up.start || since;
    var until = start - LIVE_EARLY_MS - now;
    if (until > up.poll) {
        return Math.min(until, LIVE_FAR_MS);
    }
    var past = now - start;
    return past < LIVE_FAST_MS ? up.poll : past < HOUR_MS ? MINUTE_MS : past < LIVE_LAST_MS ? 5 * MINUTE_MS : -1;
}

/** Whether a stream not begun yet (up) is asked for at YouTube's own interval now (from LIVE_EARLY_MS before its start
 * to LIVE_FAST_MS past it): the screensaver kept away then, as for a picture running, so it is not over the stream
 * when it plays (it may still have come earlier: only a key, or the screen-off feature's rooted call, ends it) */
export function liveNear(up: Upcoming, now: number, since: number): boolean {
    var start = up.start || since;
    return now >= start - LIVE_EARLY_MS && now - start < LIVE_FAST_MS;
}

/** The device's own midnight before ms */
function midnight(ms: number): number {
    var d = new Date(ms);
    return new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
}
