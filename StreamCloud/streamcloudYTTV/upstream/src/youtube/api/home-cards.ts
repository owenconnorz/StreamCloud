// MeeTube's cards on the TV's home screen on Android: Android TV's Play Next (Android 8+; the recommendation row before;
// Google TV shows an app's only once Google has approved it), as Settings › Screens › The TV's home screen says, each
// kind on or off (prefs homeContinue, homeNext, homeLater, homeNew):
// - Continue: videos closed partway, where they stopped (the player's close: main.ts own.onLeftAt, LeftAt)
// - Next: the video Up next had for one played to its end and closed
// - Watch later: its first videos, as its page last loaded them
// - New: the newest videos of the channels followed not watched yet, as Subscriptions last loaded them
// Each from what the app has anyway: nothing is asked of YouTube for them (the home screen fetches their pictures).
// Each account's own (ownKey; a guest makes none), so a switch of account shows the new one's alone (cardsShown). The
// shell makes the home screen's cards match the list it is given, off the page's thread (android/.../HomeCards.java).

import { android } from '../core/platform.js';
import { load, loadRaw, save } from '../core/store.js';
import { viewsLine } from './dislikes.js';
import { DOT, dots, Video } from './feed.js';
import { seconds } from './filters.js';
import { accountInUse, ownKey, prefs } from './prefs.js';

/** A video as the home screen takes one: its id, title, channel's name and length (s; 0: not known, live or not out yet),
 * and the line under its title: its channel, views and date as its tile has them (none: a card kept by an older build) */
export interface HomeVideo {
    id: string;
    title: string;
    channel: string;
    whole: number;
    line?: string;
}

/** A card: the video, where it stopped (s), and when it was made one (ms) */
export interface Card extends HomeVideo {
    t: number;
    at: number;
}

/** A video as it was left, closed or for another (the player's OwnPlayer.onLeftAt) */
export interface LeftAt {
    id: string;
    title: string;
    channel: string;
    /** Where it stopped, and its length (s) */
    t: number;
    whole: number;
    /** "Published on Nov 10, 2014" ('' not known) */
    published: string;
    /** The video that would follow it (Up next's, the queue's; null: none) */
    next: Video | null;
}

/** An account's cards by kind, newest first */
interface Cards {
    continue: Card[];
    next: Card[];
    later: Card[];
    fresh: Card[];
}

var KEY = 'youtube.homeCards';
/** The most of each kind on the home screen */
var MOST = { continue: 5, next: 2, later: 3, fresh: 3 };
/** A video closed nearer its start or its end than this (s) is no video to continue */
var EDGE_S = 10;
/** The list the home screen was last given (in this run): the same again is not sent */
var sent = '';

function stored(): Cards {
    var c = load<Cards>(ownKey(KEY));
    return { continue: c && c.continue || [], next: c && c.next || [], later: c && c.later || [], fresh: c && c.fresh || [] };
}

function without(list: Card[], id: string): Card[] {
    return list.filter(function (c) { return c.id !== id; });
}

/** A tile's video for the home screen (a card, a row's video: api/home-rows.ts) */
export function homeVideo(v: Video): HomeVideo {
    // (a tile's channel line may be YouTube's whole line, its parts apart by a no-break space: "Name  \u00a0  60  \u00a0
    // 9h ago")
    var channel = v.channel.split('\u00a0')[0].split(DOT)[0].trim();
    // (its views as Settings has the tiles' lines, a live one's viewers as they are: views/tiles.ts)
    var counts = !v.live && !v.upcoming && !v.movie;
    var line = [counts ? viewsLine(v.channel, true) : v.channel, counts ? viewsLine(v.info) : v.info].join(DOT);
    return { id: v.id, title: v.title, channel: channel, whole: v.live || v.upcoming ? 0 : seconds(v.length || ''),
        line: dots(line.split(/\s*\u2022\s*|\s{2,}/)) };
}

function videoCard(v: Video, at: number): Card {
    var h = homeVideo(v);
    return { id: h.id, title: h.title, channel: h.channel, t: 0, whole: h.whole, line: h.line, at: at };
}

/** Whether the app runs where it can make cards on the TV's home screen (Android, a shell that has them) */
export function hasHomeCards(): boolean {
    var shell = android();
    return !!(shell && shell.homeCards);
}

/** Whether the shell can show cards for the account in use */
function shows(): boolean {
    return hasHomeCards() && accountInUse();
}

/** The account's cards kept where they changed (a page loaded anew with the same videos: nothing written, in the
 * Android app's copy neither), and shown (the same list as told before in this run is not told again: cardsShown) */
function keep(c: Cards): void {
    if (JSON.stringify(c) !== loadRaw(ownKey(KEY))) {
        save(ownKey(KEY), c);
    }
    cardsShown(c);
}

/** The card of video id the account in use has (null: none), of any kind */
export function cardOf(id: string): Card | null {
    return foundIn(stored(), id);
}

function foundIn(c: Cards, id: string): Card | null {
    var all = c.continue.concat(c.next, c.fresh, c.later);
    for (var i = 0; i < all.length; i++) {
        if (all[i].id === id) {
            return all[i];
        }
    }
    return null;
}

/** A video watched and left: where it stopped (Continue); played to its end (or as good as: within EDGE_S of it), it
 * goes from every kind and the video that would follow it comes (Next) */
export function cardsLeft(left: LeftAt): void {
    if (!shows()) {
        return;
    }
    var c = stored();
    var id = left.id;
    // (one started from its card has the card's title, where the player had none)
    var known = foundIn(c, id);
    var now = Date.now();
    c.continue = without(c.continue, id);
    c.next = without(c.next, id);
    if (left.whole > 0 && left.t > left.whole - EDGE_S) {
        c.later = without(c.later, id);
        c.fresh = without(c.fresh, id);
        if (left.next && !left.next.page) {
            c.next = [videoCard(left.next, now)].concat(without(c.next, left.next.id)).slice(0, MOST.next);
        }
    } else if (left.whole > 0 && left.t >= EDGE_S) {
        var channel = left.channel || (known ? known.channel : '');
        // (its date alone, which stays right while the card waits: "3 days ago" would not)
        var card: Card = { id: id, title: left.title || (known ? known.title : ''), channel: channel, t: left.t, whole: left.whole,
            line: left.published ? dots([channel, left.published]) : known ? known.line : channel, at: now };
        c.continue = [card].concat(c.continue).slice(0, MOST.continue);
    }
    keep(c);
}

/** A kind's cards made the first most of videos (its page loaded anew), each that was there already with its time: one
 * the viewer took away on the home screen stays away (android/.../HomeCards.java tells it by its time) */
function anew(was: Card[], videos: Video[], most: number): Card[] {
    var now = Date.now();
    return videos.slice(0, most).map(function (v, i) {
        var at = now - i;
        for (var j = 0; j < was.length; j++) {
            if (was[j].id === v.id) {
                at = was[j].at;
            }
        }
        return videoCard(v, at);
    });
}

/** Watch later's videos as its page loaded them */
export function cardsLater(videos: Video[]): void {
    if (!shows()) {
        return;
    }
    var c = stored();
    c.later = anew(c.later, videos.filter(function (v) { return !v.page; }), MOST.later);
    keep(c);
}

/** Subscriptions' videos as they loaded, newest first: those not watched yet (YouTube's rows say so only once they
 * are fetched again: nor one begun here, which is a card to continue) */
export function cardsFresh(videos: Video[]): void {
    if (!shows()) {
        return;
    }
    var c = stored();
    c.fresh = anew(c.fresh, videos.filter(function (v) {
        return !v.page && !v.progress && !v.round && !c.continue.some(function (begun) { return begun.id === v.id; });
    }), MOST.fresh);
    keep(c);
}

/** The home screen's cards made the account's in use, as its settings say (none for a guest, or with every kind off):
 * a switch of account (main.ts ownSettings), a setting changed, or the account's cards changed (have: those, in hand) */
export function cardsShown(have?: Cards): void {
    if (!hasHomeCards()) {
        return;
    }
    var p = prefs();
    var c = !accountInUse() ? null : have || stored();
    var seen: { [id: string]: boolean } = {};
    var list: (Card & { kind: string })[] = [];
    var add = function (kind: string, on: boolean, cards: Card[]): void {
        if (!on) {
            return;
        }
        cards.forEach(function (card) {
            if (!seen[card.id]) {
                seen[card.id] = true;
                list.push({ kind: kind, id: card.id, title: card.title, channel: card.channel, t: card.t, whole: card.whole, line: card.line, at: card.at });
            }
        });
    };
    if (c) {
        add('continue', p.homeContinue, c.continue);
        add('next', p.homeNext, c.next);
        add('new', p.homeNew, c.fresh);
        add('later', p.homeLater, c.later);
    }
    var cards = JSON.stringify(list);
    if (cards !== sent) {
        sent = cards;
        android()!.homeCards!(cards);
    }
}
