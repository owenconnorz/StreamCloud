// YouTube's search suggestions, fetched as its TV app does (suggestion
// service, client youtube-lr, ~50 ms): searches for the typed text, some
// naming a known person or thing (name, a line about it, picture).
// Requested from youtube.com's origin and cached per text, so deleting back
// to an earlier text is instant. Recent searches are stored locally, with the
// account's own from its other devices (accountSearches); the Search screen
// shows them before anything is typed.

import { load, save } from '../core/store.js';
import { Keeper } from './kept-pages.js';
import { ownKey } from './prefs.js';
import { get, getSigned, tvClient, youtubePage } from './youtube.js';

export interface Suggestion {
    text: string;
    /** A known person or thing it names: name, a line about it, picture */
    name?: string;
    line?: string;
    image?: string;
}

var KEEP_MS = 10 * 60 * 1000;
var kept = new Keeper<Suggestion[]>(KEEP_MS, 30, false, false);
/** Each account's own (api/prefs.ts ownKey) */
var RECENT_KEY = 'youtube.recentSearches';
var RECENT_MAX = 10;
/** The kind the service gives the account's past searches */
var PAST = 35;

/** YouTube's suggestions for text */
export function suggestions(text: string, hl?: string): Promise<Suggestion[]> {
    return kept.get((hl || '') + ' ' + text, function () {
        return Promise.all<any>([youtubePage(), tvClient()]).then(function (got) {
            return get(got[0], address(got[1].context.client, text, hl));
        }).then(suggestionsOf);
    });
}

function address(client: any, text: string, hl?: string): string {
    return '/complete/search?client=youtube-lr&ds=yt&xhr=t&oe=utf-8&xssi=t&hl=' + encodeURIComponent(hl || client.hl || 'en') +
        '&gl=' + encodeURIComponent(client.gl || '') + '&q=' + encodeURIComponent(text);
}

/** Parses the service's reply: ")]}'", then [text, [[search, kind, [kinds], {person or thing}], …], …] */
function suggestionsOf(text: string): Suggestion[] {
    return listOf(text).map(function (s) {
        var thing = s[3] || {};
        var found: Suggestion = { text: s[0] };
        if (thing.zao) {
            found.name = thing.zao;
            found.line = thing.zaf || '';
            found.image = thing.zai || '';
        }
        return found;
    });
}

function listOf(text: string): any[] {
    var data = JSON.parse(text.replace(/^\)\]\}'\s*/, ''));
    return (data && data[1] || []).filter(function (s: any) {
        return s && typeof s[0] === 'string' && s[0];
    });
}

/** The past searches in the service's signed-in reply to an empty text, newest first ('' or a paused history: none) */
export function pastOf(text: string): string[] {
    return text ? listOf(text).filter(function (s) { return s[1] === PAST; }).map(function (s) { return s[0]; }) : [];
}

/** The account's searches, made on any device, into the recent ones: its own order first, then those only this TV has.
 * Resolves whether there were any */
export function accountSearches(): Promise<boolean> {
    var key = ownKey(RECENT_KEY);
    return tvClient().then(function (t) { return getSigned(address(t.context.client, '')); }).then(function (text) {
        var past = pastOf(text);
        // (another account since: not its searches)
        if (!past.length || key !== ownKey(RECENT_KEY)) {
            return false;
        }
        recent = merged(past, recentSearches());
        save(key, recent);
        return true;
    });
}

/** The first list, then what only the second has (case-insensitive), RECENT_MAX in all */
export function merged(first: string[], second: string[]): string[] {
    var seen: { [lower: string]: boolean } = {};
    return first.concat(second).filter(function (t) {
        var lower = '_' + t.toLowerCase();
        return !seen[lower] && (seen[lower] = true);
    }).slice(0, RECENT_MAX);
}

/** Recent searches, newest first (loaded once) */
var recent: string[] | null = null;

export function recentSearches(): string[] {
    recent = recent || load<string[]>(ownKey(RECENT_KEY)) || [];
    return recent;
}

/** Another account's settings came in: its recent searches read anew */
export function forgetRecentSearches(): void {
    recent = null;
}

/** Moves a search to the front of the recent list (deduplicated, case-insensitive) */
export function keepSearch(term: string): void {
    recent = merged([term], recentSearches());
    save(ownKey(RECENT_KEY), recent);
}

/** Clears the recent searches (when YouTube's search history is cleared) */
export function clearRecentSearches(): void {
    recent = [];
    save(ownKey(RECENT_KEY), recent);
}
