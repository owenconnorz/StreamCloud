// Settings › Add-ons › AiSList: videos made with AI hidden or marked on the tiles (api/filters.ts, views/tiles.ts) and
// in the Shorts screen (player/shorts.ts), by three things, each with its own setting (prefs.ts aiList, aiMaybe,
// aiLabel): AiSList's blocklist (github.com/Override92/AiSList: channels its reviewers found make AI videos, with the
// viewer's own AI channels, aiChannels), its warn list (channels that may: "when in doubt"), and YouTube's own AI
// label, known once a video's own page or a Short's overlay was asked (watch.ts WatchInfo.ai, shorts.ts Reel.ai) and
// kept for its video on this TV. A channel the viewer keeps (aiNever) is neither. AiSList's lists are its
// contributors', CC BY-NC 4.0; Settings and About credit them.
//
// The lists come as one compact file made from them within an hour of each update (made in
// the list's repository, BASE below: each channel's name and its id hashed, sorted, ~0.6 MB), kept here as it came: its
// values as texts of their 16-bit halves as the file holds them (the low one first), a part of SLICE values each, made
// and stored one a task (in one go it held the 2017 TV's page 367 ms; joined into one text, 158 ms; stored all at once,
// 11 ms), each under its own key, a new list beside the one kept (two sets of keys: the kept list stays whole until the
// new one is, then goes), read at the first lookup (loadRaw: ~3 ms in all on that TV; a lookup ~13 µs; a tile carries
// only its channel's name, so tiles go by the name, the Shorts by the id): no text of names to parse, nothing made per
// channel. While a list setting is on, its version (a few hundred bytes) is asked at most once an hour (CHECK_MS), only
// after the viewer's own doing (a screen shown, the app back on screen: aiDue), half a minute later (START_MS: off the
// keys' and the start's way), never while a video plays, the app is hidden or its screen is off (that look is dropped,
// not waited for: the next screen shown asks again). A look that kept nothing (no answer, no list, one the storage
// refused) waits twice as long as the one before, from a minute to the hour, before the next. The list itself is
// fetched only when that version is newer than the one kept (AiSList's lists by id, about three times a day). A
// setting turned on with no list kept asks a few seconds after it, or after the next screen shown (SETTLE_MS: it comes
// for the screens drawn after it either way). Nothing is asked per tile.
//
// A channel the viewer marks as an AI channel (a tile's menu: main.ts aiItem) is also sent to AiSList's reviewers
// (unless Settings › Add-ons › AiSList › Send to AiSList is off, prefs.ts aiReport: then nothing is looked up or sent), as
// AiSList's own browser extension sends one (AiBlock for YouTube 1.1.6, read from its published package): one POST to
// its server with the channel's handle, the video's address and a name, no login, no key; its volunteers look at each
// report before a channel goes on the list (reportAi; its maintainers' OK for an app to send there as the extension
// does: github.com/Override92/AiSList/issues/479, 2026-12-14, no name nor limit asked for). The name is the one the
// viewer typed in Settings (prefs.ts aiName, each account's own; the extension too sends what its user types), else no
// one's but saying MeeTube sent it (prefs.ts AI_NAME). Only on that mark (never for Always show nor a mark taken off),
// once the menu has closed and its frame is drawn, never later: a report that got nowhere is not sent again by itself
// (the mark stays the viewer's own, and the toast says so). A channel marked, taken off and marked again is sent again:
// each mark is the viewer's own doing, and the menu offers it only for a channel neither AiSList's blocklist nor the
// viewer has. The handle comes from what the tile and its video already hold (api/channel.ts channelHandle): the menu's
// items, loaded for the menu just shown; else the video's details (kept, else asked); the channel's page (kept, else
// asked) only where neither names the handle. So the report itself, and before it from none (the menu or the kept
// details name the handle) to two (details and page both asked): 3 requests at most. Not sent for a channel AiSList's
// blocklist has by its id (a tile goes by the name: the id may know more).

import { getBytes, getJson, postText } from '../core/http.js';
import { forgetAll, load, loadRaw, save, saveRaw } from '../core/store.js';
import { AI_NAME, prefs, setPref } from './prefs.js';

/** Where the list and its version are (BASE's repository, its README); '': nothing asked, no list */
var BASE = 'https://raw.githubusercontent.com/aktiwers/bolli-aislist/list/';
var VERSION_FILE = 'aislist.json';
var LIST_FILE = 'aislist.bin';
/** The list's format (meetube-aislist's build.mjs): its first bytes and number */
var MAGIC = 0x4c534941;
var FORMAT = 1;
var HEADER = 32;
/** Values in a part of the kept list, made one a task (~4 ms on the 2017 TV): a power of two, lookups shift by it */
var SLICE_BITS = 12;
var SLICE = 1 << SLICE_BITS;
/** A list larger than this is refused (the real one is ~0.6 MB) */
var MAX_BYTES = 8 * 1024 * 1024;
var CHECK_MS = 60 * 60 * 1000;
var START_MS = 30 * 1000;
/** No list kept: a look this long after a screen is shown (its drawing and its rows' requests first: on the 2017 TV the
 * list's download and parts in the same second as Search's first drawing made its long frames longer) */
var SETTLE_MS = 3000;
/** A look that kept nothing: the first wait before the next (doubled each time, up to CHECK_MS) */
var AGAIN_MS = 60 * 1000;
/** YouTube's labels kept on this TV, newest last; saved this long after one came (not at the start it came with) */
var LABELS_MAX = 3000;
var LABELS_SAVE_MS = 30 * 1000;

/** The list's parts are kept under this, their set (0 or 1) and their number */
var DATA_KEY = 'youtube.aislist.';
var META_KEY = 'youtube.aislistMeta';
var LABELS_KEY = 'youtube.aiLabelled';
/** Videos hidden on this TV (About AiSList) */
var HIDDEN_KEY = 'youtube.aiHidden';
/** Where a mark is reported (AiSList's server, as its extension sends there) */
var REPORT_URL = 'https://api.aisloplist.com';

/** Why a video counts as made with AI: AiSList's blocklist or the viewer's own AI channels ('list'), its warn list
 * ('maybe'), YouTube's label ('label'); '' none */
export type AiWhy = '' | 'list' | 'maybe' | 'label';

/** What is kept of the list besides its packed values: its sections' sizes (values), its version (built: when it was
 * made, unix seconds), its channels, and when it was last looked for (ms) */
export interface ListMeta {
    built: number;
    blockNames: number;
    blockIds: number;
    warnNames: number;
    warnIds: number;
    /** The set of keys its parts are kept under (SLICE values each, the last fewer) */
    set: number;
    block: number;
    warn: number;
    checked: number;
}

/** The list as kept: its meta (read once, at the first ask), its parts (two units a value, the low one first; read
 * once, at the first lookup) */
var meta: ListMeta | null = null;
var metaRead = false;
var packed: string[] | null = null;
var partsRead = false;
/** Each name's and id's answer, while the list is the same (made anew with it); read as own keys only (a channel
 * named "constructor") */
var knownNames: { [name: string]: AiWhy } = {};
var knownIds: { [id: string]: AiWhy } = {};
/** YouTube's labels: kept ids in order, and as a set (read at the first ask whether one is labelled); those that came
 * before (only noted: nothing read in the tick a video starts); whether some are not saved yet, and the save's timer */
var labels: string[] | null = null;
var labelled: { [id: string]: boolean } = {};
var pendingLabels: string[] = [];
var labelsDirty = false;
var labelsTimer = 0;
/** Bumped when a list came: rows drawn before are drawn again (filters.ts stamp) */
var version = 0;
/** Videos hidden this run (counted once each), those not kept yet, and those kept before (read at the first ask) */
var hiddenNow: { [id: string]: boolean } = {};
var hiddenCount = 0;
var hiddenBefore = -1;
/** A look under way; one waiting for its moment (its timer, and when it comes); when the last began, the wait before
 * the next (aiDue), and the start (watchList) */
var checking = false;
var lookTimer = 0;
var lookAt = 0;
var lookedAt = 0;
var lookWait = 0;
var startedAt = 0;
var busy: () => boolean = function () { return false; };
var hasOwn = Object.prototype.hasOwnProperty;

/** FNV-1a over a text's 16-bit units, as meetube-aislist's build.mjs hashes names and ids (no Math.imul in ES5: the prime
 * is 2^24 + 403) */
export function hash(s: string): number {
    var h = 0x811c9dc5;
    for (var i = 0; i < s.length; i++) {
        h = (h ^ s.charCodeAt(i)) >>> 0;
        h = (h * 403 + ((h << 24) >>> 0)) >>> 0;
    }
    return h;
}

/** The key of a list's part i in set */
function partKey(set: number, i: number): string {
    return DATA_KEY + set + '.' + i;
}

/** Removes set's parts (by their keys' names: none read) */
function forgetParts(set: number): void {
    forgetAll(DATA_KEY + set + '.');
}

function readMeta(): void {
    if (!metaRead) {
        metaRead = true;
        meta = load<ListMeta>(META_KEY);
    }
}

/** The list's parts read (with its meta); one missing or cut: no list (looked for again at once) */
function readList(): void {
    readMeta();
    if (partsRead || !meta) {
        return;
    }
    partsRead = true;
    var total = meta.blockNames + meta.blockIds + meta.warnNames + meta.warnIds;
    var parts: string[] = [];
    for (var i = 0; i * SLICE < total; i++) {
        var part = loadRaw(partKey(meta.set, i));
        if (!part || part.length !== 2 * Math.min(SLICE, total - i * SLICE)) {
            meta = null;
            return;
        }
        parts.push(part);
    }
    packed = parts;
}

/** Whether value is in the section of the kept values from start (in values) of count */
function has(parts: string[], start: number, count: number, value: number): boolean {
    var lo = start;
    var hi = start + count;
    while (lo < hi) {
        var mid = (lo + hi) >> 1;
        var s = parts[mid >> SLICE_BITS];
        var at = 2 * (mid & (SLICE - 1));
        var v = s.charCodeAt(at + 1) * 65536 + s.charCodeAt(at);
        if (v === value) {
            return true;
        }
        if (v < value) {
            lo = mid + 1;
        } else {
            hi = mid;
        }
    }
    return false;
}

/** Which of AiSList's lists a channel is on, by its name (byId false) or its id: 'list', 'maybe' or '' */
function listed(key: string, byId: boolean): AiWhy {
    readList();
    var m = meta;
    var s = packed;
    if (!m || !s || !key) {
        return '';
    }
    var known = byId ? knownIds : knownNames;
    if (hasOwn.call(known, key)) {
        return known[key];
    }
    var h = hash(key);
    var warnStart = m.blockNames + m.blockIds;
    return known[key] = has(s, byId ? m.blockNames : 0, byId ? m.blockIds : m.blockNames, h) ? 'list' :
        has(s, byId ? warnStart + m.warnNames : warnStart, byId ? m.warnIds : m.warnNames, h) ? 'maybe' : '';
}

function readLabels(): void {
    if (!labels) {
        labels = load<string[]>(LABELS_KEY) || [];
        labels.forEach(function (id) { labelled[id] = true; });
        var pending = pendingLabels;
        pendingLabels = [];
        pending.forEach(function (id) {
            if (addLabel(id)) {
                labelsDirty = true;
            }
        });
    }
}

/** True where video was not kept yet */
function addLabel(video: string): boolean {
    if (labelled[video]) {
        return false;
    }
    labelled[video] = true;
    labels!.push(video);
    if (labels!.length > LABELS_MAX) {
        delete labelled[labels!.shift()!];
    }
    return true;
}

/** YouTube labelled video made with AI (its page or its Short's overlay said so: api/watch.ts, api/shorts.ts): kept on
 * this TV, newest last. Only noted here (no list read in the tick it came in), saved LABELS_SAVE_MS later; rows drawn
 * from then count it, those drawn before are not drawn again for it (their stamps would fail and Back draw them anew,
 * at its key) */
export function noteLabel(video: string): void {
    if (!video) {
        return;
    }
    // (one kept already is not saved again: a labelled video is noted at each of its starts)
    if (labels ? !addLabel(video) : pendingLabels.indexOf(video) >= 0) {
        return;
    }
    if (labels) {
        labelsDirty = true;
    } else {
        pendingLabels.push(video);
    }
    saveLabelsLater();
}

/** Whether labels may be unsaved: new ones, or noted ones not yet compared with those kept */
function unsaved(): boolean {
    return labelsDirty || pendingLabels.length > 0;
}

function saveLabelsLater(): void {
    if (!labelsTimer) {
        labelsTimer = setTimeout(function () { saveLabels(false); }, LABELS_SAVE_MS) as unknown as number;
    }
}

/** The labels saved (~40 KB of JSON), unless a video plays and now is not a must: then at the next screen shown
 * (aiDue) or as the app goes off screen (keepCount) */
function saveLabels(must: boolean): void {
    clearTimeout(labelsTimer);
    labelsTimer = 0;
    if (unsaved() && (must || !busy())) {
        readLabels();
        if (labelsDirty) {
            labelsDirty = false;
            save(LABELS_KEY, labels);
        }
    }
}

/** Whether YouTube labelled video made with AI (as far as this TV saw) */
export function isLabelled(video: string): boolean {
    readLabels();
    return !!labelled[video];
}

/** Why a video counts as made with AI, by its id and its channel's name and id (either may be ''), in the order the
 * settings weigh them: kept by the viewer (none), the viewer's or AiSList's blocklist, YouTube's label, the warn list.
 * Only what a setting is on for */
export function aiWhy(video: string, channel: string, channelId: string): AiWhy {
    var p = prefs();
    if (channel && p.aiNever.indexOf(channel) >= 0) {
        return '';
    }
    if (p.aiList && channel && p.aiChannels.indexOf(channel) >= 0) {
        return 'list';
    }
    var lists = !!(p.aiList || p.aiMaybe);
    var on = lists ? listed(channelId, true) || listed(channel, false) : '';
    if (on === 'list' && p.aiList) {
        return 'list';
    }
    if (p.aiLabel && video && isLabelled(video)) {
        return 'label';
    }
    return on === 'maybe' && p.aiMaybe ? 'maybe' : '';
}

/** What a setting does with a video of why: 'hide', 'mark' or '' */
export function aiAction(why: AiWhy): string {
    var p = prefs();
    return why === 'list' ? p.aiList : why === 'maybe' ? p.aiMaybe : why === 'label' ? p.aiLabel : '';
}

/** A video hidden for being made with AI (counted once a run, for Settings) */
export function countHidden(video: string): void {
    if (!hiddenNow[video]) {
        hiddenNow[video] = true;
        hiddenCount++;
    }
}

/** Videos hidden on this TV: this run's and those kept before */
export function hiddenTotal(): number {
    if (hiddenBefore < 0) {
        hiddenBefore = load<number>(HIDDEN_KEY) || 0;
    }
    return hiddenBefore + hiddenCount;
}

/** What waits to be kept, kept (main.ts: as the app goes off screen): the count of videos hidden (those of this run
 * still counted once each), the labels */
export function keepCount(): void {
    if (hiddenCount) {
        hiddenBefore = hiddenTotal();
        hiddenCount = 0;
        save(HIDDEN_KEY, hiddenBefore);
    }
    saveLabels(true);
}

/** What counts as AI changed since (filters.ts stamps rows with it) */
export function aiVersion(): number {
    return version;
}

/** The list as kept: its channels, its version and when it was looked for (its parts not read); null: none */
export function listMeta(): ListMeta | null {
    readMeta();
    return meta;
}

/** A channel (by the name tiles show) made one of the viewer's AI channels (isAi), or always shown: taken from the
 * other list */
export function setAiChannel(name: string, isAi: boolean): void {
    var p = prefs();
    var without = function (names: string[]): string[] { return names.filter(function (n) { return n !== name; }); };
    setPref(isAi ? 'aiNever' : 'aiChannels', without(isAi ? p.aiNever : p.aiChannels));
    setPref(isAi ? 'aiChannels' : 'aiNever', without(isAi ? p.aiChannels : p.aiNever).concat([name]));
}

/** How a mark's report went: sent to AiSList, known there already (on its blocklist: none sent), failed (no handle
 * found, no answer, refused: 502 is AiSList's server offline), or off (Settings › Add-ons › AiSList › Send to AiSList:
 * the mark is the viewer's own alone) */
export type Report = 'sent' | 'known' | 'failed' | 'off';

/** A channel the viewer marked as an AI channel, from a tile of video, reported to AiSList's reviewers as its extension
 * reports one: its id and handle as found (find: api/channel.ts channelHandle, which may ask YouTube), then one POST
 * under reportName, its answer not read (the extension shows its optional message; the toast says the same). With
 * the setting off (prefs aiReport) nothing is looked for and nothing sent. Never rejects; once */
export function reportAi(video: string, find: () => Promise<{ id: string; handle: string }>): Promise<Report> {
    if (!prefs().aiReport) {
        return Promise.resolve<Report>('off');
    }
    return find().then(function (c): Report | Promise<Report> {
        if (!c.handle) {
            return 'failed';
        }
        if (listed(c.id, true) === 'list') {
            return 'known';
        }
        return postText(REPORT_URL, { channel_handle: c.handle, video_url: 'https://www.youtube.com/watch?v=' + video, username: reportName() },
            { 'Content-Type': 'application/json; charset=utf-8' }).then(function (): Report { return 'sent'; });
    }).then(null, function (): Report { return 'failed'; });
}

/** The name a report goes under: the one the viewer typed (Settings › Add-ons › AiSList, each account's own), else
 * prefs.ts AI_NAME */
export function reportName(): string {
    return prefs().aiName || AI_NAME;
}

/** Whether a list setting is on (the list is asked for only then) */
function wanted(): boolean {
    var p = prefs();
    return !!BASE && !!(p.aiList || p.aiMaybe);
}

/** Whether this engine keeps numbers' bytes low first (every TV: the file's own order, read as it is) */
var LITTLE = new Uint16Array(new Uint32Array([1]).buffer)[0] === 1;

/** The values of the list file as texts of their 16-bit halves (the low one first, as the file holds them), a part of
 * SLICE values each, made one a task, a frame free to come between (each given to keep as it is made: false, the
 * storage refused it), with its meta; null where it is not one (its start, its format, its size, a section out of
 * order) or a part was not kept */
export function packList(bytes: ArrayBuffer, keep?: (i: number, part: string) => boolean): Promise<{ parts: string[]; meta: ListMeta } | null> {
    if (!LITTLE || bytes.byteLength < HEADER || bytes.byteLength % 4) {
        return Promise.resolve(null);
    }
    var head = new Uint32Array(bytes, 0, HEADER / 4);
    var counts = [head[3], head[4], head[5], head[6]];
    var total = counts[0] + counts[1] + counts[2] + counts[3];
    if (head[0] !== MAGIC || head[1] !== FORMAT || bytes.byteLength !== HEADER + 4 * total) {
        return Promise.resolve(null);
    }
    var values = new Uint32Array(bytes, HEADER, total);
    var units = new Uint16Array(bytes, HEADER, 2 * total);
    var meta: ListMeta = { built: head[2], blockNames: counts[0], blockIds: counts[1], warnNames: counts[2], warnIds: counts[3],
        set: 0, block: 0, warn: 0, checked: 0 };
    return new Promise<{ parts: string[]; meta: ListMeta } | null>(function (resolve) {
        var parts: string[] = [];
        var at = 0;
        var section = 0;
        var ends = counts[0];
        var last = -1;
        var slice = function (): void {
            var end = Math.min(total, at + SLICE);
            for (var i = at; i < end; i++) {
                while (i >= ends && section < 3) {
                    ends += counts[++section];
                    last = -1;
                }
                var v = values[i];
                if (v <= last) {
                    resolve(null);
                    return;
                }
                last = v;
            }
            var part = String.fromCharCode.apply(null, units.subarray(2 * at, 2 * end) as unknown as number[]);
            if (keep && !keep(parts.length, part)) {
                resolve(null);
                return;
            }
            parts.push(part);
            at = end;
            if (at < total) {
                setTimeout(slice, 0);
            } else {
                resolve({ parts: parts, meta: meta });
            }
        };
        slice();
    });
}

/** Looks whether a newer list is out, and fetches it if so (resolves true where a new list was taken) */
export function checkList(now: number): Promise<boolean> {
    readList();
    // (the list kept, whole (readList forgets one with a part missing or cut): what a new one must be newer than)
    var kept = meta;
    var mark = function (): void {
        if (kept) {
            kept.checked = now;
            save(META_KEY, kept);
        }
    };
    return getJson<{ format: number; built: number; block: number; warn: number }>(BASE + VERSION_FILE + '?t=' + Math.floor(now / CHECK_MS), 15000).then(function (v) {
        if (v.format !== FORMAT || kept && v.built <= kept.built) {
            mark();
            return false;
        }
        return getBytes(BASE + LIST_FILE + '?v=' + v.built, 60000, MAX_BYTES).then(function (bytes) {
            // (a list no newer than the one kept, from a cache that had not caught up: looked for again next hour)
            if (bytes.byteLength < HEADER || kept && new Uint32Array(bytes, 0, 3)[2] <= kept.built) {
                mark();
                return false;
            }
            // Its parts kept as they are made, in the set the kept list is not in (what an earlier try left there
            // goes first): the kept list stays whole until the new one is
            var set = kept ? 1 - kept.set : 0;
            forgetParts(set);
            return packList(bytes, function (i, part) { return saveRaw(partKey(set, i), part); }).then(function (got) {
                if (!got) {
                    forgetParts(set);
                    mark();
                    return false;
                }
                got.meta.set = set;
                got.meta.block = v.block;
                got.meta.warn = v.warn;
                got.meta.checked = now;
                if (!save(META_KEY, got.meta)) {
                    forgetParts(set);
                    return false;
                }
                // (the list before, and anything kept in the other set, goes)
                forgetParts(1 - set);
                packed = got.parts;
                meta = got.meta;
                knownNames = {};
                knownIds = {};
                version++;
                return true;
            });
        });
    });
}

/** Whether a look is wanted: a list setting on and no list kept, or the hour since the last look past (the meta alone
 * read: nothing with the settings off) */
function stale(now: number): boolean {
    if (!wanted()) {
        return false;
    }
    readMeta();
    return !meta || now - (meta.checked || 0) >= CHECK_MS;
}

/** Whether a look may be made now: wanted, and the wait after one that kept nothing over */
function due(now: number): boolean {
    return now - lookedAt >= lookWait && stale(now);
}

/** The looks set up (main.ts, once the start's screen rests): busy says when nothing may be asked (a video, the app
 * hidden, the screen off); none before, none in the half minute after (the start's own look then, where one is due). A
 * list that comes shows on each screen as it is next drawn (filters.ts stamp) */
export function watchList(isBusy: () => boolean): void {
    busy = isBusy;
    startedAt = Date.now();
    aiDue();
}

/** A moment to look again (main.ts: a screen shown, the app back on screen; Settings: a list setting changed): where
 * it is due, a look half a minute later (SETTLE_MS while no list is kept; never in the start's first half minute), if
 * the app is not busy then (else none: the next screen shown asks again). A look still waiting comes at least SETTLE_MS
 * after the last call (not on a screen's first drawing), never later for it (one put off by each screen would never
 * come to a viewer who keeps moving); one under way is not doubled.
 * One that kept nothing doubles the wait before the next (AGAIN_MS up to CHECK_MS); one that did, or found the list
 * kept the newest, ends it. Labels a video held back are saved later too */
export function aiDue(): void {
    if (unsaved()) {
        saveLabelsLater();
    }
    var now = Date.now();
    // (none before the looks are set up: the start's first screen is shown before watchList)
    if (!startedAt || checking || !due(now)) {
        return;
    }
    var wait = Math.max(meta ? START_MS : SETTLE_MS, startedAt + START_MS - now);
    var at = Math.max(lookTimer ? lookAt : now + wait, now + SETTLE_MS);
    if (lookTimer && at === lookAt) {
        return;
    }
    clearTimeout(lookTimer);
    lookAt = at;
    lookTimer = setTimeout(function () {
        lookTimer = 0;
        var now = Date.now();
        if (!due(now) || busy()) {
            return;
        }
        checking = true;
        lookedAt = now;
        var done = function (): void {
            checking = false;
            lookWait = stale(Date.now()) ? Math.min(CHECK_MS, Math.max(AGAIN_MS, 2 * lookWait)) : 0;
        };
        checkList(now).then(done, done);
    }, at - now);
}

/** For tests and the TV's bench (debug.ts): the list asked from base instead (a folder's address, ending in /) */
export function listFrom(base: string): void {
    BASE = base;
}
