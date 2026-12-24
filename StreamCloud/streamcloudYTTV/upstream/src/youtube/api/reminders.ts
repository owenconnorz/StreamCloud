// The streams the viewer asked to be reminded of (a live stream's or a premiere's waiting screen: its Notify me,
// player/live-wait.ts), told by a toast here when one is to begin while the app is on screen (or comes back on it
// within LATE_MS); YouTube's own reminder on the account, set by the same button, tells the account's phone and other
// devices. Each account's own (prefs.ts ownKey, OWN_KEYS; set anew after another account's settings come:
// remindersAnew), as is the viewer's own choice held over YouTube's lagging replies (chosenReminder). One timer, for
// the soonest, and none while there is nothing to tell; nothing is asked of YouTube for it.

import { forget, load, save } from '../core/store.js';
import { ownKey } from './prefs.js';

/** Each account's own (prefs.ts ownKey, OWN_KEYS) */
var KEY = 'youtube.reminders';
/** The longest a timer can wait (2^31 - 1 ms, 24.8 days: a longer one fires at once); one further off waits again */
var LONGEST_MS = 2147483647;
/** One whose start passed less than this before the app came (or came back on screen) is still told; an older one is
 * let go */
var LATE_MS = 10 * 60000;
/** How long the viewer's own Notify me holds over YouTube's replies: they tell the reminder as it was for about a
 * minute after it changed (the TV, 2026-12-07: asked every 15 s, the change came in its reply 45 to 60 s after), and
 * the button had flipped back meanwhile (as ui/account.ts subscribedNow holds a subscription, for the session: no
 * screen asks one again every 15 s) */
var LAG_MS = 2 * 60000;

/** A stream to begin at start (ms since 1970) */
export interface Reminder {
    id: string;
    title: string;
    start: number;
}

var timer = 0;
/** Tells one as it begins: false where it could not be seen (the app not on screen), kept for then */
var tell: ((r: Reminder) => boolean) | null = null;
/** The account's list, read once (null: not read yet; read anew for another account: remindersAnew) */
var list: Reminder[] | null = null;
/** The viewer's own Notify me by stream, set or not, and when */
var chosen: { [id: string]: { set: boolean; at: number } } = {};

function kept(): Reminder[] {
    if (!list) {
        var stored = load<unknown>(ownKey(KEY));
        list = stored instanceof Array ? stored.filter(function (r) {
            return !!r && typeof r.id === 'string' && !!r.id && typeof r.title === 'string' && typeof r.start === 'number';
        }) : [];
    }
    return list;
}

function keep(next: Reminder[]): void {
    list = next;
    if (next.length) {
        save(ownKey(KEY), next);
    } else {
        forget(ownKey(KEY));
    }
}

/** Whether the stream id is to be told here (on: as YouTube's reminder now is), to begin at start, titled title. One
 * still set whose start has passed is left as it is: not added again (told then, or too late: the waiting screen's
 * replies tell it set every 15 s past its start), nor taken away untold (one not seen yet, the app in the background:
 * arm tells it as the app comes back, or lets it go) */
export function remindHere(id: string, title: string, start: number, on: boolean): void {
    if (on && start <= Date.now()) {
        return;
    }
    var all = kept();
    var was = all.filter(function (r) { return r.id === id; })[0];
    if (on ? was && was.start === start && was.title === title : !was) {
        return;
    }
    var next = all.filter(function (r) { return r !== was; });
    if (on) {
        next.push({ id: id, title: title, start: start });
    }
    keep(next);
    arm();
}

/** The viewer set the reminder of the stream id, or took it off (or it was put back as it was, YouTube refusing it) */
export function chooseReminder(id: string, set: boolean): void {
    chosen[id] = { set: set, at: Date.now() };
}

/** What the viewer chose for the stream id within LAG_MS, else null (YouTube's reply is right) */
export function chosenReminder(id: string): boolean | null {
    var c = chosen[id];
    if (c && Date.now() - c.at >= LAG_MS) {
        delete chosen[id];
        return null;
    }
    return c ? c.set : null;
}

/** Tells each at its start by told (main.ts: a toast; false: not seen, told again when tellAgain comes), from now on */
export function tellReminders(told: (r: Reminder) => boolean): void {
    tell = told;
    arm();
}

/** The app is on screen again: one that began meanwhile, within LATE_MS, is told now */
export function tellAgain(): void {
    arm();
}

/** Another account's settings came: its own are told, its own choices hold */
export function remindersAnew(): void {
    list = null;
    chosen = {};
    arm();
}

/** Tells those due (or lets them go, too late), and waits for the soonest of the others */
function arm(): void {
    clearTimeout(timer);
    timer = 0;
    if (!tell) {
        return;
    }
    var told = tell;
    var now = Date.now();
    var all = kept();
    var left: Reminder[] = [];
    var soonest = Infinity;
    all.forEach(function (r) {
        if (r.start > now) {
            left.push(r);
            soonest = Math.min(soonest, r.start);
        } else if (now - r.start < LATE_MS && !told(r)) {
            // (not seen: kept for when the app is on screen again, tellAgain)
            left.push(r);
        }
    });
    if (left.length < all.length) {
        keep(left);
    }
    if (soonest < Infinity) {
        timer = setTimeout(arm, Math.min(soonest - now, LONGEST_MS)) as unknown as number;
    }
}
