// MeeTube's own rows on the TV's home screen on Android TV 8+ (its app channels, below Play Next; Google TV shows none):
// Subscriptions', Home's and Watch later's as Settings › Screens › The TV's home screen turns them on (prefs
// homeRowSubs, homeRowHome, homeRowLater), and the viewer's own, a channel's or a playlist's videos (prefs tvRows, made
// with its Shortcut button: main.ts askShortcut). A row's key is what it opens: the section's id ('subscriptions',
// 'home') or its page's browse id (LATER, a row's own). Each row is filled from what the app loads anyway (its page
// opened: homeFrom, rowFrom); a row older than STALE_MS is asked for anew once the app goes to the background, one
// request a row (rowsDue; how: main.ts homeAsk), and a row the viewer makes at once. With the app not in front the
// shell's job asks, every six hours, by a page of its own with no screen (home-job.ts: rowsDue too). Each
// account's own (ownKey; a guest has none, a switch of account shows the new one's: rowsAnew). The shell makes the home
// screen's rows match the list it is given, off the page's thread (android/.../HomeCards.java rows).

import { tr } from '../core/i18n.js';
import { android } from '../core/platform.js';
import { load, save } from '../core/store.js';
import { allVideos, home, keptPage, Rows, subscriptions, Video } from './feed.js';
import { cardsFresh, cardsLater, HomeVideo, homeVideo } from './home-cards.js';
import { accountInUse, HomeRow, ownKey, prefs, setPref } from './prefs.js';

/** An account's rows' videos by the row's key, and when they came (ms) */
interface Filled {
    [key: string]: { at: number; videos: HomeVideo[] };
}

/** A row as the shell takes it: its key, name and videos (gone: one the viewer took away, to go from the home screen;
 * a row the list does not have is only emptied there) */
interface Row {
    key: string;
    name: string;
    videos: HomeVideo[];
    gone?: boolean;
}

/** The videos of each account's rows, as they last came: a cache (what a row lacks is asked anew as the app goes to
 * the background: rowsDue), so not in the Android app's copy (core/store.ts COPIED), which every write of a key in it
 * writes whole */
var KEY = 'youtube.homeRows';
/** Watch later's page: its row's key */
export var LATER = 'VLWL';
/** A row's videos at most */
var MOST = 12;
/** A row older than this is asked for anew as the app goes to the background */
var STALE_MS = 6 * 3600000;
/** The list the shell was last given (in this run) */
var sent = '';
/** The changes to the account's own rows, a switch of account one too (rowsAnew) */
var changes = 0;
/** Rows being asked for (by key) */
var asking: { [key: string]: boolean } = {};

/** Whether the app runs where it can make rows on the TV's home screen (Android TV 8+ in a shell that has them: below
 * 8 the home screen has no app's rows), asked of the shell once */
var here: boolean | null = null;
export function hasHomeRows(): boolean {
    if (here === null) {
        var shell = android();
        here = !!(shell && shell.homeRows && shell.osVersion && parseFloat(shell.osVersion()) >= 8);
    }
    return here;
}

function filled(): Filled {
    return load<Filled>(ownKey(KEY)) || {};
}

/** The rows the account in use has on, in their order, each with its name (a built-in one's as the rail and Library
 * name its page): the built-in ones, then its own */
function rowsOn(): { key: string; name: string }[] {
    var p = prefs();
    var out: { key: string; name: string }[] = [];
    if (p.homeRowSubs) {
        out.push({ key: 'subscriptions', name: tr('Subscriptions') });
    }
    if (p.homeRowHome) {
        out.push({ key: 'home', name: tr('Home') });
    }
    if (p.homeRowLater) {
        out.push({ key: LATER, name: tr('Watch later') });
    }
    p.tvRows.forEach(function (r) {
        // (Watch later made a row of its own beside the built-in one: one row of it)
        if (!(p.homeRowLater && r.browseId === LATER)) {
            out.push({ key: r.browseId, name: r.title });
        }
    });
    return out;
}

/** Whether the account in use has the row of this key on */
export function rowOn(key: string): boolean {
    var p = prefs();
    return key === 'subscriptions' ? p.homeRowSubs : key === 'home' ? p.homeRowHome : key === LATER && p.homeRowLater || isRow(key);
}

/** An account's section or page loaded (key: the section's id, the page's browse id), or asked for the home screen's
 * sake (rowsDue, addRow): what the TV's home screen has of it on Android. Subscriptions' newest as New cards (unseen:
 * not one watched here since, which YouTube's rows say only once they are fetched again; the app's own record, main.ts
 * notWatched: the page the shell runs has watched none), Watch later's first as cards, and its videos as its row where
 * the account has that row on (api/home-cards.ts) */
export function homeFrom(key: string, rows: Rows, unseen?: (v: Video) => boolean): void {
    var fresh = key === 'subscriptions';
    if (!fresh && key !== LATER && !rowOn(key)) {
        return;
    }
    var videos = allVideos(rows.shelves);
    if (fresh) {
        cardsFresh(unseen ? videos.filter(unseen) : videos);
    } else if (key === LATER) {
        cardsLater(videos);
    }
    rowFrom(key, videos, rows.at);
}

/** A row's videos asked of YouTube: its section's or its page's one request */
export function rowPage(key: string): Promise<Rows> {
    return key === 'subscriptions' ? subscriptions() : key === 'home' ? home() : keptPage({ browseId: key }, true);
}

/** A row's page loaded (key: its section or its page): its first videos kept and shown, if the account has that row
 * on. at: when they were fetched (ms), where the page came from storage (none: now) */
export function rowFrom(key: string, videos: Video[], at?: number): void {
    if (!hasHomeRows() || !accountInUse() || !rowOn(key)) {
        return;
    }
    var f = filled();
    f[key] = { at: at || Date.now(), videos: videos.filter(function (v) { return !v.page && !v.round; }).slice(0, MOST).map(homeVideo) };
    save(ownKey(KEY), f);
    rowsShown('', f);
}

/** Asks for a row's videos, unless it is being asked already (fill: main.ts homeAsk, one request for its section or
 * page (rowPage), taken as one loaded in the app is (homeFrom); done when the reply is in or it failed) */
function ask(key: string, fill: (key: string) => Promise<unknown>): void {
    if (asking[key]) {
        return;
    }
    asking[key] = true;
    var done = function (): void { asking[key] = false; };
    fill(key).then(done, done);
}

/** The app going to the background: each row on older than STALE_MS asked for anew (one request a row). older: the
 * age (ms) in its place (the shell's job: home-job.ts) */
export function rowsDue(fill: (key: string) => Promise<unknown>, older?: number): void {
    if (!hasHomeRows() || !accountInUse()) {
        return;
    }
    var f = filled();
    var now = Date.now();
    rowsOn().forEach(function (r) {
        var had = f[r.key];
        if (!had || now - had.at > (older || STALE_MS)) {
            ask(r.key, fill);
        }
    });
}

/** Whether the account in use has a row of its own of this page */
export function isRow(browseId: string): boolean {
    return prefs().tvRows.some(function (r) { return r.browseId === browseId; });
}

/** Counts the changes to the account's own rows, a switch of account one too (Settings lists them anew after one) */
export function rowChanges(): number {
    return changes;
}

/** Another account's settings came (main.ts ownSettings), or a guest's: the home screen's rows made theirs, and
 * Settings' list of the account's own rows read anew */
export function rowsAnew(): void {
    changes++;
    rowsShown();
}

/** A row of its own of a channel's or a playlist's videos: made on the home screen at once, while the app is in front
 * (Android's question whether to show it is asked only then), its videos asked for at once (the viewer's own act) */
export function addRow(row: HomeRow, fill: (key: string) => Promise<unknown>): void {
    changes++;
    setPref('tvRows', prefs().tvRows.concat([row]));
    rowsShown();
    ask(row.browseId, fill);
}

/** A row of its own taken away, with its videos */
export function removeRow(browseId: string): void {
    changes++;
    setPref('tvRows', prefs().tvRows.filter(function (r) { return r.browseId !== browseId; }));
    var f = filled();
    // (Watch later's, with the built-in row of it on: that row stays, and its videos)
    var stays = rowOn(browseId);
    if (f[browseId] && !stays) {
        delete f[browseId];
        save(ownKey(KEY), f);
    }
    rowsShown(stays ? '' : browseId, f);
}

/** The home screen's rows made the account's in use, as its settings say (none for a guest): a switch of account, a
 * setting changed, a row's videos come (have: the account's rows' videos, in hand), a row of its own taken away (gone:
 * its key) */
export function rowsShown(gone?: string, have?: Filled): void {
    if (!hasHomeRows()) {
        return;
    }
    var list: Row[] = [];
    if (accountInUse()) {
        var f = have || filled();
        list = rowsOn().map(function (r) {
            return { key: r.key, name: r.name, videos: f[r.key] ? f[r.key].videos : [] };
        });
    }
    if (gone) {
        list.push({ key: gone, name: '', videos: [], gone: true });
    }
    var rows = JSON.stringify(list);
    if (rows !== sent) {
        sent = rows;
        android()!.homeRows!(rows);
    }
}
