// Engine for videos YouTube sends the account in copy-protected formats alone (api/streams.ts Drm, drmHere), played
// through the device's own key system (keys.ts). Each format comes as numbered pieces (YouTube's on-the-fly kind: no
// index, no length of its own): piece 0 its init, then the media in pieces of a few seconds, each format's own length
// (3 to 7 s of picture and 10 s of sound seen). They are asked as YouTube's own TV app asks them (seen on the TV
// 2026-12-01): a POST of two bytes to the format's address with the piece's number, the reply in UMP parts (api/sabr.ts
// umpParts), its media parts the piece; one past the last answers with none. For most such videos the server holds a playback's first requests until about 3 s after its player
// reply: it answers 200 with a message part and keeps the line open with no media. Such a request is let go after
// HELD_MS and asked again (YouTube's own app does the same), from HOLD_FROM_MS after the reply on, for HOLD_MAX_MS at
// most (then 'protection': YouTube's player is offered). A reply fetched ahead (a resting tile: preload.ts) is past
// the hold by the start, and its first pieces and keys may be fetched ahead too (prefetchDrm), so the start only
// appends them and the licence is in already.
// Each format's init piece names every piece's length (containers.ts pieceTimes), so where each piece begins, and with
// it every keyframe (a piece begins on one), is known before any media comes: a place's piece is asked at once, and a
// jump lands on the keyframe nearest its place (engine.ts jumpTarget; on a loaded one about as near in its place:
// keyframe), a start elsewhere on the one before its place, a jump past a skipped part on the place itself. Each track keeps AHEAD_S ahead of the playhead (AHEAD_MB at most,
// less on a TV whose video buffer has shown a smaller room: room.ts, as dash.ts and sabr-engine.ts) and BEHIND_S or
// BEHIND_MB behind it (over either, trimmed to half), in whole pieces; a refused append teaches the room, and the
// picture's last piece found gone ahead of the playhead (the TV made room by itself) is asked again with those after it. A place not buffered has each track asked from its piece and is sought once both hold it (a seek
// into what is not buffered sticks on this TV until the player's nudge, 5 s on: engine.ts seekNudged), the picture
// standing where it was meanwhile.
// This TV decodes about 3 s of video before it shows a picture, at a start and after every seek (1.8-2 s of a 4K60's,
// a seek into loaded video included), but not where the video ends within 10 s: so a start, and with quick jumps
// (Settings: Engine.quick) every landing, tells the TV the video ends at a window's end until its picture moves (0.3 s
// to the picture for a seek into loaded video, 2026-12-05). A window ends where the last picture piece within
// WINDOW_S of the landing ends (windowEnd), so the picture is never cut; the sound's piece across it is cut
// (appendWindowEnd) and appended again past it once the window lifts, the next pieces fetched meanwhile and held.
// The TV takes no length under what its buffers hold: what is loaded past a landing's window is removed first (never
// during a seek) and loaded again after the lift. A small hole before the playhead is hopped over (engine.ts hopHole,
// as dash.ts). The pipeline is kept for the next video as the other engines' (pipeline.ts), the keys staying on the
// video with it. Fails as 'expired' (403: the addresses expired, or the key system's keys), 'protection' (the key
// system, the licence service, or a hold without end), 'network', 'media'. A protected video plays at normal speed on
// webOS (own-player.ts paceFor: the sound of another pace is decoded in a worker, sound.ts, which encrypted sound
// cannot be).

import { keySystemOf } from '../api/key-system.js';
import { readAhead } from '../api/prefs.js';
import { Drm, Format, hdrOf, Streams } from '../api/streams.js';
import { umpParts } from '../api/sabr.js';
import { fakedRequest } from '../core/fake-net.js';
import { android, oldEngine } from '../core/platform.js';
import { problem, quiet } from '../core/problems.js';
import { pieceTimes } from './containers.js';
import { AHEAD_MB, keptFrom, Pieces, bufferedEnd, endStream, Engine, hopHole, jumpTarget, KEYFRAME_IN, LIFT_END_S, LIFT_MS, LIFT_S, MB, QUICK_MIN_S, QUICK_SPEED, QUICK_WAIT_MS, RETRIES, roomAhead, seekNudged, SPEED_BYTES, TICK_MS, TIMEOUT_MS, windowFrom, listen, Listeners, unlistenAll, retriesRested, failedWait } from './engine.js';
import { closeAhead, freshKeys, initDataOf, keySession, keysOn, mediaKeys, playedWithKeys, prefixedKeysOn, releaseSessions } from './keys.js';
import { durationOf } from './pace.js';
import { keepPipeline, openPipeline, Pipeline, setLengthSoon, sourceClosed, spoilingFail, takesKept } from './pipeline.js';
import { note } from './play-log.js';
import { aheadMb, behindMb, bufferedMb, memoryTried, refused, roomGone, triedAppend } from './room.js';

/** A held request is let go after this long (ms) and asked again, until HOLD_MAX_MS after the first ask; a request
 * held while its reply is younger than HOLD_FROM_MS is asked again only then (the hold lasts about 3 s from the reply:
 * 3.0-3.5 s seen) */
var HELD_MS = 500;
var HOLD_FROM_MS = 3000;
var HOLD_MAX_MS = 15000;
/** A held request: its reply's first bytes in (the server's message part, 4 bytes seen) and no more than this many
 * after HELD_MS. One with none yet is not held but slow to begin (a 4K piece of several MB: over 0.5 s, the server
 * making it) and waits on, looked at again each HELD_MS until its first bytes are in (a held one's message coming
 * after HELD_MS on a slow line had waited for TIMEOUT_MS) */
var HELD_BYTES = 64;
/** Buffered ahead of the playhead (s), or further where Settings › Playback › Buffer size says (prefs.ts readAhead) */
var AHEAD_S = 30;
/** How far ahead of the playhead a video playing loads (s): AHEAD_S, or the setting's more */
function loadsAhead(): number {
    return Math.max(AHEAD_S, readAhead());
}

/** UMP's media part (api/sabr.ts) */
var MEDIA = 21;
/** What is buffered this far past where the tracks load to (s; loadsAhead) is removed: left from before a jump back.
 * Counted from there, not from the playhead: the longest Buffer size too keeps this much beyond what it loads */
var FAR_PAST_S = 90;
/** No window lifts before the video has played this long (ms, from its first "playing"): lifted at "playing", the
 * picture stood 1.7 s a moment later in 6 of 11 starts of a protected 4K60 video, the TV decoding its 3 s after all;
 * lifted 0.7-1.1 s after it, 1.6-2.3 s in 6 of 21; lifted 3 s after it, in none of 15 (the TV, 2026-12-05; whether
 * the sound's cut piece went in again at the lift made no difference). A window lifted in the middle of a video,
 * 0.3 to 3 s after its seek, never stood (8 seeks); nor did an unprotected start's, lifted as its engine lifts it
 * (124 starts traced that night) */
var START_LIFT_MS = 3000;
/** A jump lands on a keyframe whose piece is loaded in place of the nearest one, whose piece is not, where it lies no
 * more than this much further from the jump's place (s): the loaded one shows its picture after 0.3 s, the other
 * after its piece is fetched, 1.5 to 2.2 s (a 4K60 picture piece is about 16 MB; the TV, 2026-12-05) */
var LOADED_NEAR_S = 2;
/** Pieces fetched ahead (prefetchDrm) are taken by a start this long after, and let go then (ms) */
var EARLY_MS = 60000;

/** Each request's number (rn), as YouTube's app counts them */
var asked = 0;

interface Got {
    /** The piece's media (the reply's own bytes where it came in one part) */
    data: Uint8Array;
    /** The successful request's time (ms), and the tries it took */
    ms: number;
    tries: number;
}

/** Piece n of format f (0: its init) of drm's video: its media. Asked again while the server holds it (not once
 * cancelled says so); rejects with the HTTP status, 'end' (past the last piece), 'held' (held for HOLD_MAX_MS),
 * 'network' (no answer), 'unreadable' (a reply not in UMP parts), 'abort'. started: given each request, to abort it */
export function askPiece(f: Format, n: number, drm: Drm, started?: (xhr: XMLHttpRequest) => void, cancelled?: () => boolean): Promise<Got> {
    var first = Date.now();
    var tries = 0;
    var once = function (): Promise<Got> {
        tries++;
        if (cancelled && cancelled()) {
            return Promise.reject('abort');
        }
        return new Promise<Got>(function (ok, fail) {
            var xhr = fakedRequest() || new XMLHttpRequest();
            var t0 = Date.now();
            var loaded = 0;
            xhr.open('POST', f.url + '&alr=yes&cpn=' + drm.cpn + '&cver=' + encodeURIComponent(drm.cver) + '&sq=' + n + '&rn=' + (++asked) + '&rbuf=0&ump=1&srfvp=1');
            xhr.responseType = 'arraybuffer';
            xhr.timeout = TIMEOUT_MS;
            var look = function (): void {
                if (!loaded) {
                    held = setTimeout(look, HELD_MS) as unknown as number;
                } else if (loaded <= HELD_BYTES) {
                    xhr.onload = xhr.onerror = xhr.ontimeout = xhr.onabort = null;
                    xhr.abort();
                    fail('held');
                }
            };
            var held = setTimeout(look, HELD_MS) as unknown as number;
            xhr.onprogress = function (e) {
                loaded = e.loaded;
            };
            xhr.onload = function () {
                clearTimeout(held);
                if (xhr.status < 200 || xhr.status >= 300) {
                    fail(xhr.status);
                    return;
                }
                var parts: Uint8Array[] = [];
                var size = 0;
                try {
                    umpParts(new Uint8Array(xhr.response as ArrayBuffer)).forEach(function (part) {
                        if (part.type === MEDIA) {
                            // (its first byte the header's id)
                            parts.push(part.data.subarray(1));
                            size += part.data.length - 1;
                        }
                    });
                } catch (e) {
                    fail('unreadable');
                    return;
                }
                if (!size) {
                    fail('end');
                    return;
                }
                ok({ data: parts.length === 1 ? parts[0] : joined(parts, size), ms: Date.now() - t0, tries: tries });
            };
            xhr.onerror = xhr.ontimeout = function () {
                clearTimeout(held);
                fail('network');
            };
            xhr.onabort = function () {
                clearTimeout(held);
                fail('abort');
            };
            if (started) {
                started(xhr);
            }
            xhr.send(new Uint8Array([0x78, 0]));
        }).then(null, function (e: unknown) {
            if (e !== 'held') {
                throw e;
            }
            var now = Date.now();
            if (now - first >= HOLD_MAX_MS) {
                throw 'held';
            }
            // (asked again once the hold may be over: from HOLD_FROM_MS after the reply, then each HELD_MS)
            var wait = Math.max(0, drm.at + HOLD_FROM_MS - now);
            return wait ? new Promise<Got>(function (ok, fail) {
                setTimeout(function () { once().then(ok, fail); }, wait);
            }) : once();
        });
    };
    return once();
}

function joined(parts: Uint8Array[], size: number): Uint8Array {
    var data = new Uint8Array(size);
    var at = 0;
    parts.forEach(function (p) {
        data.set(p, at);
        at += p.length;
    });
    return data;
}

/** A piece's request fetched ahead: the one on its way (a held one's newest; null: none yet), and whether a track that
 * took it gave it up (a jump, a stop: Track.ask): not asked again */
interface Ask {
    xhr: XMLHttpRequest | null;
    dropped: boolean;
}

/** A start's pieces fetched ahead: the video's id, when they were asked, each piece by itag and number, and their
 * requests (aborted where the start is not made: dropEarly) */
interface Early {
    id: string;
    at: number;
    pieces: { [piece: string]: Promise<Got> };
    asked: { [piece: string]: Ask };
    timer: number;
    /** Asked by the engine's own load (initsNow), not ahead of it */
    soon?: boolean;
    /** Ahead: what it was fetched for (its formats and its start), and whether its tile still has the focus */
    of?: string;
    still?: () => boolean;
}
var early: Early | null = null;

function pieceKey(f: Format, n: number): string {
    return f.itag + '#' + n;
}

function newEarly(id: string, at: number): Early {
    return { id: id, at: at, pieces: {}, asked: {}, timer: 0 };
}

/** Piece n of format f asked for e (cancelled: its start let go), its request kept by its key to be aborted (dropEarly,
 * Track.ask); one that does not come is asked again by the start itself */
function askFor(e: Early, f: Format, n: number, drm: Drm, cancelled: () => boolean): Promise<Got> {
    var key = pieceKey(f, n);
    var a: Ask = e.asked[key] = { xhr: null, dropped: false };
    var got = e.pieces[key] = askPiece(f, n, drm, function (xhr) { a.xhr = xhr; }, function () { return a.dropped || cancelled(); });
    got.then(null, function () {
        if (e.pieces[key] === got) {
            delete e.pieces[key];
        }
    });
    return got;
}

/** Every request of e still on its way aborted */
function abortAll(e: Early): void {
    for (var key in e.asked) {
        var xhr = e.asked[key].xhr;
        if (xhr) {
            xhr.abort();
        }
    }
}

/** A failure of what is fetched ahead, for the Error log (quiet); not a request aborted or a session closed because it
 * was let go (its tile left, the start's keys made anew), which is no failure */
function aheadFailed(what: string): (e: unknown) => undefined {
    var q = quiet('drm', what);
    return function (e: unknown): undefined {
        return e === 'abort' || e === 'closed' ? undefined : q(e);
    };
}

/** The pieces fetched ahead let go: those on their way aborted, the keys made ahead closed (another tile's start
 * fetched ahead, its tile left, none taken in EARLY_MS) */
function dropEarly(): void {
    var e = early;
    early = null;
    if (e) {
        clearTimeout(e.timer);
        abortAll(e);
        closeAhead(e.id);
    }
}

/** A start of s's video in formats video and audio fetched ahead (its tile rests in focus): both init pieces, the
 * media pieces its start takes (at its beginning the first; elsewhere, from: the pieces its landing falls in, known
 * once the inits name them; past: at the end of a skipped part), and the key sessions the init data asks for (not
 * where the start will need new keys: keys.ts freshKeys), once the reply is past the server's hold (else the start's
 * own requests are as quick, and these would be held). A start within EARLY_MS takes them; another tile's start
 * fetched ahead drops them */
export function prefetchDrm(video: Format, audio: Format, s: Streams, still: () => boolean, from?: number, past?: boolean): void {
    // (nothing of the page's own for Android's player: DrmEngine.load)
    if (android()) {
        return;
    }
    var drm = s.drm as Drm;
    var wait = Math.max(0, drm.at + HOLD_FROM_MS - Date.now());
    var at = from && from > 0 ? from : 0;
    var of = video.itag + '/' + audio.itag + '@' + at + (past ? ' past' : '');
    // (the same start fetched ahead already, its tile resting on: kept, not asked again)
    if (early && early.id === drm.id && early.of === of && Date.now() - early.at < EARLY_MS) {
        return;
    }
    dropEarly();
    var ready: Early = early = newEarly(drm.id, Date.now() + wait);
    ready.of = of;
    ready.still = still;
    // (let go: another tile's start fetched ahead, its tile left (leaveEarly), taken by its start. Not by still() itself
    // once asked: that turns false as OK starts the video, before the start takes what came)
    var gone = function (): boolean { return early !== ready; };
    var ask = function (f: Format, n: number): Promise<Got> {
        return askFor(ready, f, n, drm, gone);
    };
    ready.timer = setTimeout(function () {
        // (its tile left while the hold went by: nothing asked)
        if (gone() || !still()) {
            if (!gone()) {
                dropEarly();
            }
            return;
        }
        ready.timer = setTimeout(function () {
            if (early === ready) {
                dropEarly();
            }
        }, EARLY_MS) as unknown as number;
        // (not by the prefixed interface: its sessions are those of the video's media, made as it asks: keys.ts)
        var keyed = !drm.prefixed && (!playedWithKeys() || takesKept([video.mime, audio.mime], true));
        var inits = [video, audio].map(function (f) {
            var init = ask(f, 0);
            if (!at) {
                ask(f, 1);
            }
            // (keys made ahead that did not come: the start makes its own and says what it met)
            init.then(function (got) {
                if (!keyed || gone()) {
                    return undefined;
                }
                return mediaKeys(drm.system).then(function (keys) {
                    initDataOf(got.data).forEach(function (one) {
                        keySession(keys, drm, one.type, one.data, null, true, !!hdrOf(video.mime)).then(null, aheadFailed('a copy-protected start\'s keys were not made ahead'));
                    });
                });
            }).then(null, aheadFailed('a copy-protected start was not fetched ahead'));
            return init;
        });
        if (at) {
            Promise.all(inits).then(function (got) {
                var starts = got.map(function (init) { return pieceTimes(init.data).slice(0, -1); });
                if (gone() || !starts[0].length || !starts[1].length) {
                    return;
                }
                var landing = startLanding(starts[0], at, !!past);
                ask(video, pieceOf(starts[0], landing));
                ask(audio, pieceOf(starts[1], landing));
            }).then(null, aheadFailed('a copy-protected start\'s pieces were not fetched ahead'));
        }
    }, wait) as unknown as number;
}

/** The pieces fetched ahead for a start of id, taken (null: none, another video's, or nothing asked yet: its reply still
 * in the server's hold, the start asking its own; dropped) */
function takeEarly(id: string): Early | null {
    var e = early && early.id === id && Date.now() - early.at < EARLY_MS && Object.keys(early.pieces).length ? early : null;
    if (e) {
        clearTimeout(e.timer);
        early = null;
    } else {
        dropEarly();
    }
    return e;
}

/** The start fetched ahead let go where its tile has lost the focus (own-player.ts unready: the focus moved on, the app
 * went away): what came of it is not kept EARLY_MS, nor are its requests left to run. After the key's own work (its
 * requests aborted and its key sessions closed: not the key press's) */
export function leaveEarly(): void {
    var e = early;
    if (e && e.still && !e.still()) {
        setTimeout(function () {
            if (early === e) {
                dropEarly();
            }
        }, 0);
    }
}

/** A fetched piece waiting for the buffer: its number (0: the init), its media, and from where it goes in (s; 0:
 * whole): one whose beginning the buffer holds (the sound's, cut by a window) goes in past that alone */
interface Piece {
    n: number;
    data: Uint8Array;
    from: number;
}

class Track {
    sb: SourceBuffer | null = null;
    /** The next piece to fetch (0: the init), whether one is being fetched, and its request */
    next = 0;
    busy = false;
    xhr: XMLHttpRequest | null = null;
    /** The piece being fetched was taken from those fetched ahead: its request is theirs, aborted through it (dropTaken) */
    ask: Ask | null = null;
    /** Counts jumps: a reply to a request made before one is dropped */
    gen = 0;
    /** Fetched pieces waiting for the buffer */
    waiting: Piece[] = [];
    /** Requests failed in a row, and when the next may be asked (ms: 1 s after the first failure, up to 5 s, as
     * dash.ts and sabr-engine.ts wait) */
    failures = 0;
    waitUntil = 0;
    /** Each media piece's bytes as it came (by number): what lies behind and ahead is counted by them */
    sizes: number[] = [];
    /** The bytes the picture's buffer held at the trim's last look (trim): heldMb's once it can no longer be read */
    held = 0;
    /** The buffer refused the last append (full): trimmed to half behind, appended again once there is room */
    full = false;
    /** The middle of the picture's last piece appended whole (s; -1: none): found gone from the buffer ahead of the
     * playhead, the TV made room by itself (gone) */
    lastMid = -1;
    /** Where each media piece begins (s; piece n at [n - 1]; empty: the init not in yet) and where the last ends, as
     * the init piece names them (containers.ts pieceTimes) */
    starts: number[] = [];
    end = 0;
    /** Every piece asked for (endIfDone) */
    done = false;
    /** The piece a window cut as it went in (it ends past the window's end: the sound's): appended again past the
     * window once it lifts */
    cut: Piece | null = null;
    /** What the buffer holds from here on (s; -1: nothing) is removed before its next piece goes in (loaded past a
     * landing's window, or elsewhere than the landing), and whether that removal is on its way */
    clearFrom = -1;
    clearing = false;
    /** The next piece fetched goes in from here on (s; 0: whole): the buffer holds its beginning */
    resume = 0;
    /** Its part in the landing on its way is decided (plan: only once its buffer is idle) */
    planned = true;

    constructor(public format: Format) {}
}

/** Where a start or a jump goes once both tracks hold it (s), and when it was made (ms) */
interface Landing {
    to: number;
    at: number;
}

/** The piece holding time at (s; 1: the first media piece), by its track's pieces' starts */
function pieceOf(starts: number[], at: number): number {
    var lo = 0;
    var hi = starts.length - 1;
    while (lo < hi) {
        var mid = (lo + hi + 1) >> 1;
        if (starts[mid] <= at) {
            lo = mid;
        } else {
            hi = mid - 1;
        }
    }
    return lo + 1;
}

/** Where piece n of the track ends (s) */
function endOf(t: Track, n: number): number {
    return n < t.starts.length ? t.starts[n] : t.end;
}

/** The bytes of piece n of the track: as it came, else by its length and the format's average rate */
function sizeOf(t: Track, n: number): number {
    return t.sizes[n] || (endOf(t, n) - t.starts[n - 1]) * t.format.bitrate / 8;
}

/** engine.ts Pieces, for the trim: a piece is kept by its end, BEHIND_S kept whole */
var PIECES: Pieces<Track> = { time: endOf, size: sizeOf, whole: true };

/** Where a start at `to` lands, by the picture's pieces' starts: on the keyframe before its place (a piece's start);
 * past a skipped part on the place itself */
function startLanding(starts: number[], to: number, past: boolean): number {
    return past ? to : starts[pieceOf(starts, to) - 1] + KEYFRAME_IN;
}

/** Whether what a buffer holds reaches past t (s) */
function endsPast(b: TimeRanges, t: number): boolean {
    return b.length > 0 && b.end(b.length - 1) > t + 0.05;
}

export class DrmEngine implements Engine {
    private tracks: Track[] = [];
    private pipe: Pipeline | null = null;
    private stopped = false;
    private timer = 0;
    private listeners: Listeners = {};
    private keys: any = null;
    /** The video's length (s) */
    private length = 0;
    /** Where the start goes once both tracks' pieces are known (s; -1: none, or there already), and a landing on its
     * way */
    private startAt = -1;
    private landing: Landing | null = null;
    /** The window (s; 0: none, or lifted): the length the TV is told until the picture moves; a landing's told only
     * once its seek is made. And the window's length the TV is told now (0: the video's own) */
    private window = 0;
    private told = 0;
    /** When the picture under a window began to play, by the TV's "playing" (0: not yet), and where (a landing's
     * place until then): moved; and when the video first played (START_LIFT_MS) */
    private playedAt = 0;
    private playedFrom = 0;
    private startedAt = 0;
    /** When the last seek was asked (ms) and whether it had a window (one that has ends soon: land), and the timer
     * that ends a landing's wait for it */
    private soughtAt = 0;
    private soughtWindow = false;
    private waitTimer = 0;
    /** The last picture piece's download (bit/s; 0: none yet): slow */
    private rate = 0;
    /** At most this far ahead (s; 0: loadsAhead): a video loaded ahead */
    private most = 0;
    /** The line is down: nothing asked (wait) */
    private lineWait = false;
    /** The start's pieces fetched ahead (prefetchDrm), until taken */
    private early: Early | null = null;
    private seekTimer = 0;
    private onFail: (why: string) => void;
    readahead = AHEAD_S;
    loaded?: (bytes: number, ms: number) => void;
    /** Set before load for a start at the end of a skipped part: it lands on the place itself (engine.ts Engine.past) */
    past?: boolean;
    /** Quick jumps (Settings): a jump gets a window as a start does (Engine.quick) */
    quick?: boolean;

    constructor(private video: HTMLVideoElement, private drm: Drm, onFail: (why: string) => void) {
        this.onFail = spoilingFail(onFail);
    }

    load(video: Format, audio: Format, startAt: number): void {
        var self = this;
        // (Android's web view refuses the key system: there its own player plays these, and where it does not now, the
        // video is YouTube's player's at once, with nothing asked for it here)
        if (android()) {
            note('drm', this.drm.id + ': not in the web view');
            setTimeout(function () { self.onFail('protection'); }, 0);
            return;
        }
        this.tracks = [new Track(video), new Track(audio)];
        this.startAt = startAt > 0 ? startAt : -1;
        var ahead = this.early = takeEarly(this.drm.id);
        this.initsNow(video, audio);
        note('drm', this.drm.id + ': ' + video.height + 'p ' + (/webm/.test(video.mime) ? 'VP9' : 'H.264') + ' by ' + keySystemOf(this.drm.system).label +
            (this.drm.prefixed ? ' (the old prefixed interface)' : '') + ', the reply ' + (Date.now() - this.drm.at) + ' ms old' +
            (ahead ? ', its start fetched ahead' : ''));
        var mimes = [video.mime, audio.mime];
        // (a fresh pipeline after one played with keys: new keys on the video, the pipeline let go first: keys.ts)
        var keyed = playedWithKeys();
        var fresh = keyed && !takesKept(mimes);
        // (each step only while this engine is still the one: a stopped one's would let go of, or take, the next one's
        // pipeline)
        var still = function (): void {
            if (self.stopped) {
                throw 'stale';
            }
        };
        // (keys never on the video set on a fresh pipeline already: keysOn)
        var freshFor = false;
        var put = function (keys: any): Promise<void> {
            still();
            self.keys = keys;
            return keysOn(self.video, keys).then(function (fresh) { freshFor = fresh; });
        };
        var newKeys = function (): Promise<void> {
            note('drm', 'new keys for a fresh pipeline');
            return freshKeys(self.video, self.drm.system).then(put);
        };
        var open = function (): Promise<Pipeline> {
            still();
            return openPipeline(self.video, mimes);
        };
        var opened: Promise<Pipeline>;
        if (this.drm.prefixed) {
            // (the prefixed interface: nothing put on the video first, its pipeline opened at once: keys.ts prefixedKeysOn)
            this.keys = prefixedKeysOn(this.video, this.drm);
            opened = openPipeline(this.video, mimes);
        } else {
            opened = (fresh ? newKeys() : mediaKeys(this.drm.system).then(put)).then(open).then(function (pipe) {
                // (the kept pipeline not taken after all, a fresh one opened with the old keys: new keys, and opened anew)
                if (keyed && !fresh && !freshFor && pipe.uses === 1 && !self.stopped) {
                    return newKeys().then(open);
                }
                return pipe;
            });
        }
        opened.then(function (pipe) {
            self.pipe = pipe;
            if (self.stopped) {
                keepPipeline(self.video, pipe);
            } else {
                self.open();
            }
        }, function (e: unknown) {
            if (!self.stopped && e !== 'stale') {
                if (e !== 'media') {
                    note('keys', self.drm.id + ': the key system was not set up: ' + String(e && (e as Error).name || e));
                }
                self.onFail(e === 'media' ? 'media' : 'protection');
            }
        });
    }

    /** Both inits asked now, where not fetched ahead (prefetchDrm): they come while the keys are put on the video and
     * the pipeline opens (a fresh one after a pipeline let go: 0.3-1 s on this TV), not after; fetch takes them as
     * pieces fetched ahead */
    private initsNow(video: Format, audio: Format): void {
        var self = this;
        var e = this.early;
        if (!e) {
            e = this.early = newEarly(this.drm.id, Date.now());
            e.soon = true;
        }
        var own = e;
        [video, audio].forEach(function (f) {
            if (!(own.pieces[pieceKey(f, 0)] as Promise<Got> | undefined)) {
                askFor(own, f, 0, self.drm, function () { return self.stopped; });
            }
        });
    }

    private open(): void {
        var self = this;
        var pipe = this.pipe as Pipeline;
        this.length = this.tracks[0].format.duration || this.tracks[1].format.duration;
        // (a start from the beginning: a window's length told before any media; where it ends is the picture's
        // pieces' to say, once they are known: known)
        this.window = this.told = this.startAt < 0 ? windowFrom(0, this.length) : 0;
        // (told once no buffer updates: a kept pipeline's may still be emptying, and either throws then; each buffer's
        // window end is set before its first append: feed)
        setLengthSoon(pipe, this.window || this.length);
        this.tracks.forEach(function (t, i) {
            t.sb = pipe.buffers[i];
        });
        // (each entry from outside returns on a source closed under the engine: pipeline.ts sourceClosed)
        pipe.onUpdate = function (i) {
            var t = self.tracks[i];
            if (t && !sourceClosed(pipe)) {
                self.land();
                self.trim(t);
                self.feed(t);
                self.pump();
                self.endIfDone();
            }
        };
        listen(this.video, this.listeners, this.drm.prefixed ? 'webkitneedkey' : 'encrypted', function (e) { self.encrypted(e as any); });
        listen(this.video, this.listeners, 'error', function () { self.onFail('media'); });
        // (a landing that waited for this seek: the window this seek had is over, the picture plays on under the
        // video's own length until the landing is made; then the removal that waited, and the landing behind it)
        listen(this.video, this.listeners, 'seeked', function () {
            clearTimeout(self.seekTimer);
            if (sourceClosed(pipe)) {
                return;
            }
            if (self.landing) {
                self.widen();
            }
            self.tracks.forEach(function (t) { self.feed(t); });
            self.land();
        });
        listen(this.video, this.listeners, 'waiting', function () { hopHole(self.video); });
        listen(this.video, this.listeners, 'playing', function () { self.played(); });
        listen(this.video, this.listeners, 'timeupdate', function () { self.moved(); });
        this.timer = setInterval(function () {
            if (sourceClosed(pipe)) {
                return;
            }
            self.moved();
            self.land();
            self.tracks.forEach(function (t) {
                self.trim(t);
                self.feed(t);
            });
            self.pump();
            self.endIfDone();
        }, TICK_MS) as unknown as number;
        this.pump();
    }

    /** The media's init data: its key session (one held already, maybe made ahead). The prefixed interface's event
     * names no type: a WebM's is a key id (16 bytes), an MP4's its pssh boxes */
    private encrypted(e: { initDataType?: string; initData: ArrayBuffer | Uint8Array | null }): void {
        var self = this;
        if (!e.initData || !this.keys) {
            return;
        }
        var data = new Uint8Array(e.initData as ArrayBuffer);
        keySession(this.keys, this.drm, e.initDataType || (data.length === 16 ? 'webm' : 'cenc'), data, function (why) {
            if (!self.stopped) {
                self.onFail(why);
            }
        }, false, !!hdrOf(this.tracks[0].format.mime)).then(null, function (why: unknown) {
            // (the licence service not answering ('network') or failing with its own trouble ('http', 5xx or 429), each
            // asked again once already (keys.ts licence): the line's or YouTube's, tried as such; never another key system)
            if (!self.stopped) {
                self.onFail(why === 'network' || why === 'http' ? why as string : 'protection');
            }
        });
    }

    /** A track's init piece is in: where its pieces begin. The picture's say where a start's window ends (told
     * provisionally at open); with both tracks' known, a start elsewhere goes there */
    private known(t: Track, init: Uint8Array): void {
        var times = pieceTimes(init);
        if (times.length < 2) {
            note('drm', this.kind(t) + ': its first piece names no piece lengths');
            this.onFail('media');
            return;
        }
        t.end = times.pop() as number;
        t.starts = times;
        // (one slot a piece from the start: one written far into an empty array would make it a slow sparse one)
        for (var i = t.sizes.length; i <= times.length; i++) {
            t.sizes.push(0);
        }
        if (t === this.tracks[0] && this.window && this.startAt < 0) {
            this.window = this.told = this.windowEnd(0);
            setLengthSoon(this.pipe as Pipeline, this.window || this.length);
        }
        if (this.startAt >= 0 && this.tracks.every(function (one) { return one.starts.length > 0; })) {
            var to = this.startAt;
            this.startAt = -1;
            this.goTo(to, this.video.currentTime, this.past ? 'past' : 'start', true);
        }
    }

    /** Where the window of a start or a landing at `at` ends (s; 0: none): the end of the last picture piece ending
     * within WINDOW_S of it (engine.ts windowFrom), so the picture is never cut (a piece cut loses its frames past
     * the cut until it is appended again whole, over frames about to play), with QUICK_MIN_S of video in it at least.
     * None for a video ending near there anyway, or a piece running longer than a window */
    private windowEnd(at: number): number {
        var video = this.tracks[0];
        var until = windowFrom(at, this.length);
        var end = 0;
        for (var n = pieceOf(video.starts, at); n <= video.starts.length && endOf(video, n) <= until; n++) {
            end = endOf(video, n);
        }
        return end - at >= QUICK_MIN_S ? end : 0;
    }

    /** A line too slow for a window that has loaded video removed (it is loaded again once the window lifts): the last
     * picture piece of SPEED_BYTES or more (a small one's time is the request's own) came at under QUICK_SPEED times
     * the format's bitrate (none measured yet: not slow) */
    private slow(): boolean {
        return this.rate > 0 && this.rate < QUICK_SPEED * this.tracks[0].format.bitrate;
    }

    /** Where a piece ending at end (s) ends in its buffer when it is there whole: there; on webOS 1-2 no further than
     * the video's length (the picture's, from open; one known), where the sound's last piece is cut as the stream ends
     * (engine.ts endStream): one cut so is whole and held, and not fetched again after a jump back to go in over the
     * sound that plays. A sound piece that begins at the length or past it counts as held there (has): all of it
     * would be cut */
    private whole(end: number): number {
        return end > this.length && this.length > 0 && oldEngine() ? this.length : end;
    }

    /** Whether the buffer (b: its ranges) holds piece n of the track whole (left from before a jump: not asked again),
     * and not among what is about to be removed */
    private has(t: Track, n: number, b: TimeRanges): boolean {
        var end = this.whole(endOf(t, n));
        return !(t.clearFrom >= 0 && end > t.clearFrom + 0.05) && bufferedEnd(b, t.starts[n - 1] + 0.05, 0.001) >= end - 0.05;
    }

    /** Whether the track has something left to remove before its landing: a removal still to ask, or on its way */
    private clears(t: Track): boolean {
        var sb = t.sb;
        return !!sb && t.clearFrom >= 0 && (t.clearing ? sb.updating : endsPast(sb.buffered, t.clearFrom));
    }

    /** Whether a fetched piece waits on: media, for the picture's piece times (they decide a start's window); within a
     * window, one that goes in from its end on, for the lift */
    private waits(t: Track, p: Piece): boolean {
        return p.n > 0 && (!this.tracks[0].starts.length || this.window > 0 && Math.max(t.starts[p.n - 1], p.from) >= this.window - 0.05);
    }

    /** Each idle track fetches its next piece while less than AHEAD_S is buffered ahead (its init first; a start
     * elsewhere: its media only once both tracks' pieces are known and it has its landing). Within a window the one
     * piece past its end is fetched too, and held for the lift (feed) */
    private pump(): void {
        if (this.stopped || this.lineWait || sourceClosed(this.pipe)) {
            return;
        }
        for (var i = 0; i < this.tracks.length; i++) {
            var t = this.tracks[i];
            this.plan(t);
            // (after a failure: not before its wait is over; its tries used up while the video is paused, not until it
            // plays: no request without end while nobody watches, as live-engine.ts)
            if (!t.sb || !t.planned || t.busy || t.waiting.length || t.done || t.next > 0 && this.startAt >= 0 || t.failures && (Date.now() < t.waitUntil ||
                retriesRested(t, this.video))) {
                continue;
            }
            var b = t.sb.buffered;
            // (a piece the buffer holds already, left from before a jump: not asked again; one that is to go in past
            // its beginning, resume, is not held whole)
            while (t.next > 0 && t.next <= t.starts.length && !t.resume && this.has(t, t.next, b)) {
                t.next++;
            }
            if (t.next > t.starts.length) {
                t.done = true;
                this.endIfDone();
                continue;
            }
            var now = this.now();
            var ahead = bufferedEnd(b, now, 1) - now;
            // (the bytes summed only where the seconds leave room)
            var most = this.most || loadsAhead();
            if (!t.next || ahead <= most && roomAhead(ahead, this.bytesIn(t, pieceOf(t.starts, now), t.next), most, undefined, aheadMb(AHEAD_MB))) {
                this.fetch(t);
            }
        }
    }

    private fetch(t: Track): void {
        var self = this;
        var n = t.next;
        var gen = t.gen;
        var key = pieceKey(t.format, n);
        var kept = this.early && this.early.pieces[key];
        var soon = !!this.early && !!this.early.soon;
        if (kept) {
            // (taken: kept no longer once both tracks have theirs; its request still theirs, aborted through them)
            var from = this.early as Early;
            t.ask = from.asked[key] || null;
            delete from.pieces[key];
            if (!Object.keys(from.pieces).length) {
                this.early = null;
            }
        }
        var got = kept || askPiece(t.format, n, this.drm, function (xhr) { t.xhr = xhr; }, function () { return self.stopped || t.gen !== gen; });
        t.busy = true;
        got.then(function (g) {
            if (self.stopped || t.gen !== gen || sourceClosed(self.pipe)) {
                return;
            }
            t.busy = false;
            t.xhr = null;
            t.ask = null;
            t.failures = 0;
            t.next = n + 1;
            if (n > 0) {
                t.sizes[n] = g.data.byteLength;
            }
            t.waiting.push({ n: n, data: g.data, from: t.resume });
            t.resume = 0;
            if (n > 0 && t === self.tracks[0]) {
                if (g.data.byteLength >= SPEED_BYTES) {
                    self.rate = g.data.byteLength * 8000 / Math.max(1, g.ms);
                }
                if (self.loaded) {
                    self.loaded(g.data.byteLength, g.ms);
                }
            }
            if (n < 2 || g.tries > 1) {
                note('drm', self.kind(t) + ' ' + n + ': ' + Math.round(g.data.byteLength / 1024) + ' KB' +
                    (kept && !soon ? ' (fetched ahead)' : '') + (g.tries > 1 ? ' after ' + g.tries + ' asks (the server held it)' : ''));
            }
            if (!n) {
                self.known(t, g.data);
            }
            // (the other track's media may have waited for the picture's piece times: feed)
            self.tracks.forEach(function (one) { self.feed(one); });
            self.land();
        }, function (e: unknown) {
            if (self.stopped || t.gen !== gen || sourceClosed(self.pipe)) {
                return;
            }
            t.busy = false;
            t.xhr = null;
            t.ask = null;
            if (e === 'end') {
                // (fewer pieces than its init named: the end)
                t.done = true;
                self.endIfDone();
            } else if (e === 403) {
                self.onFail('expired');
            } else if (e === 'held') {
                self.onFail('protection');
            } else if (e !== 'abort') {
                self.failed(t, n, e);
            }
        });
    }

    /** Piece n of the track failed (e: an HTTP status other than 403, no answer, a reply not read): asked again 1 s
     * after, then up to 5 s after (RETRIES times, then on while STILL_AHEAD s are buffered ahead; paused, not until it
     * plays: pump), else the engine's failure ('network'). The first failure and the last try are told with what
     * failed */
    private failed(t: Track, n: number, e: unknown): void {
        var what = typeof e === 'number' ? 'HTTP ' + e : e === 'unreadable' ? 'a reply not in UMP parts' : 'no answer';
        var wait = failedWait(t, this.ahead(t));
        var out = wait < 0;
        if (t.failures === 1 || out || t.failures === RETRIES + 1) {
            note('drm', this.kind(t) + ' ' + n + ': ' + what + (out ? ', given up' : ', asked again (' + t.failures + ')'));
        }
        if (out) {
            this.onFail('network');
            return;
        }
        t.waitUntil = Date.now() + wait;
    }

    /** The bytes of the track's pieces from piece `from` up to (not with) `to` */
    private bytesIn(t: Track, from: number, to: number): number {
        var bytes = 0;
        for (var n = from; n < to && n <= t.starts.length; n++) {
            bytes += sizeOf(t, n);
        }
        return bytes;
    }

    /** A request taken from the pieces fetched ahead, given up (a jump, a line lost, a stop): aborted, not asked again
     * by them */
    private dropTaken(t: Track): void {
        var a = t.ask;
        if (a) {
            a.dropped = true;
            if (a.xhr) {
                a.xhr.abort();
            }
            t.ask = null;
        }
    }

    /** Appends the track's next fetched piece once its buffer is free: first what its landing has it remove (never
     * during a seek: a removal then hangs on this TV; the seek's end comes here again). A piece may wait on (waits) */
    private feed(t: Track): void {
        if (!t.sb || this.stopped) {
            return;
        }
        this.plan(t);
        if (t.sb.updating || !t.planned) {
            return;
        }
        if (t.clearFrom >= 0) {
            if (this.clears(t)) {
                if (!this.video.seeking) {
                    // (done at its update, which comes here again; asked once, whatever it leaves. One the buffer
                    // refuses, the stream's end told, is left: the pieces go in beside what it holds)
                    t.clearing = true;
                    try {
                        t.sb.remove(t.clearFrom, Infinity);
                        return;
                    } catch (e) {
                        note('drm', this.kind(t) + ': nothing removed for the landing: ' + String(e && (e as Error).name || e));
                    }
                } else {
                    return;
                }
            }
            t.clearFrom = -1;
            t.clearing = false;
        }
        var p = t.waiting[0];
        if (!p || this.waits(t, p)) {
            return;
        }
        var video = t === this.tracks[0];
        if (video && p.n > 0 && this.gone(t, t.sb)) {
            return;
        }
        try {
            // (the window's start put back first: an end set at or below a start left from the last piece throws)
            if (t.sb.appendWindowStart !== 0) {
                t.sb.appendWindowStart = 0;
            }
            // (the sound cut at a window's end; the picture's pieces end with it, and are not: a frame ending a hair past
            // it would be dropped)
            var end = t !== this.tracks[0] && this.window || Infinity;
            if (end !== t.sb.appendWindowEnd) {
                t.sb.appendWindowEnd = end;
            }
            if (p.from) {
                t.sb.appendWindowStart = p.from;
            }
            if (!(video && memoryTried.mb && triedAppend(t.sb, t.format))) {
                t.sb.appendBuffer(p.data);
            }
            t.waiting.shift();
            t.full = false;
            if (video && p.n > 0) {
                t.lastMid = (Math.max(t.starts[p.n - 1], p.from) + Math.min(endOf(t, p.n), end)) / 2;
            }
            // (cut by the window as it goes in: appended again past it at the lift)
            if (end !== Infinity && p.n > 0 && endOf(t, p.n) > end + 0.001) {
                t.cut = p;
            }
        } catch (e) {
            // Full: appended again once the trim has made room (trim: to half behind); a room for this run only, its key
            // system's buffers beside it
            refused(this, this.pipe, t, e as Error, video, p.data.byteLength, this.onFail, true);
        }
    }

    /** The picture's last piece appended whole found gone from its buffer ahead of the playhead (its middle: not a
     * frame's offset at a range's start): the TV made room by itself, and the picture would stand where it is gone, the
     * engine loading on past it. What the buffer holds then is the TV's room (room.ts), and the track is loaded again
     * from where the playhead's own range ends (a TV makes room from the far end, often several pieces at once: no hole
     * left). One buffered read per append while that piece lies ahead; not under a window, a landing or a seek (their
     * removals are their own) */
    private gone(t: Track, sb: SourceBuffer): boolean {
        var at = t.lastMid;
        var now = this.video.currentTime;
        if (at <= now + 1 || this.window || this.landing || this.video.seeking) {
            return false;
        }
        var b = sb.buffered;
        if (bufferedEnd(b, at, 0.001) > at) {
            return false;
        }
        var from = bufferedEnd(b, now, 0.001);
        roomGone(sb, at, this.heldMb(), 'loaded again from ' + from.toFixed(2));
        this.restart(t);
        // (the piece holding the range's end goes in whole, from its keyframe, over what is left of it)
        t.next = pieceOf(t.starts, from);
        t.resume = 0;
        t.done = false;
        t.lastMid = -1;
        this.pump();
        return true;
    }

    /** Engine.heldMb: the megabytes of the picture's pieces in its buffer (by its seconds where that gives more) */
    heldMb(): number {
        var t = this.tracks[0];
        if (!t || !t.sb) {
            return 0;
        }
        // (asked by the player at a decoder's failure too (own-player.ts roomAnew), the source closed by then and its
        // buffer no longer read: what it held at the trim's last look, as dash.ts keeps its count for there)
        if (sourceClosed(this.pipe)) {
            return t.held / MB;
        }
        var b = t.sb.buffered;
        var bytes = 0;
        // (the pieces each buffered range holds, by their middles: a few per range, not every piece of the video)
        for (var i = 0; i < b.length; i++) {
            for (var n = pieceOf(t.starts, b.start(i)); n <= t.starts.length && t.starts[n - 1] < b.end(i); n++) {
                var mid = (t.starts[n - 1] + endOf(t, n)) / 2;
                if (t.sizes[n] && mid >= b.start(i) && mid <= b.end(i)) {
                    bytes += t.sizes[n];
                }
            }
        }
        return Math.max(bufferedMb(t.sb, t.format.bitrate), bytes / MB);
    }

    /** The TV says the picture plays: the video's first time (START_LIFT_MS); under a window (a start's; a landing's
     * once its seek is made), when and where, for moved */
    private played(): void {
        this.startedAt = this.startedAt || Date.now();
        if (this.window && !this.playedAt && !this.landing && !this.video.seeking) {
            this.playedAt = Date.now();
            this.playedFrom = this.video.currentTime;
        }
    }

    /** A window lifts once its picture has moved: LIFT_S from where the TV said it plays and LIFT_MS after (engine.ts:
     * until then the element's time is the browser's guess; the other engines count from the seek's end, which this
     * TV's "playing" follows), or a second on from its landing with no "playing" told; a start's not before
     * START_LIFT_MS. Near the window's end (LIFT_END_S) whatever else */
    private moved(): void {
        if (!this.window || this.landing || this.video.paused || this.video.seeking || sourceClosed(this.pipe)) {
            return;
        }
        var t = this.video.currentTime;
        var now = Date.now();
        var on = this.playedAt ? t > this.playedFrom + LIFT_S && now - this.playedAt >= LIFT_MS : t > this.playedFrom + 1;
        if (t > this.window - LIFT_END_S || on && this.startedAt > 0 && now - this.startedAt >= START_LIFT_MS) {
            this.lift();
        }
    }

    /** The video's own length told again where a window's still is */
    private widen(): void {
        if (this.told) {
            this.told = 0;
            setLengthSoon(this.pipe as Pipeline, this.length);
        }
    }

    /** The picture moves: the window lifted, the video's length told, the piece it cut appended again past its end
     * (nothing under the playhead replaced: that made the TV stumble 1.7 s, 2026-12-01), the pieces held for it fed */
    private lift(): void {
        if (!this.window) {
            return;
        }
        var window = this.window;
        this.window = 0;
        this.widen();
        var self = this;
        this.tracks.forEach(function (t) {
            if (t.cut) {
                t.waiting.unshift({ n: t.cut.n, data: t.cut.data, from: window });
                t.cut = null;
            }
            self.feed(t);
        });
        this.pump();
    }

    /** A landing planned by both tracks and held by them, nothing left to remove, no buffer updating (the length can
     * be told with the seek): the seek there, and only then its window's length (told first, a jump back has the
     * browser hop to that end: dash.ts); the video's own length before the seek where an earlier window's is still
     * told (the seek would be held to that window's end).
     * A window's removal waits for a seek still on its way, as dash.ts's (waitSeek): only for one in a window of its
     * own, which ends within QUICK_WAIT_MS of being asked; any other takes the TV's 2 s, and this landing then goes
     * without a window, planned anew (a buffer to be emptied still waits for that seek's end, its pieces fetched
     * meanwhile) */
    private land(): void {
        var self = this;
        var l = this.landing;
        var pipe = this.pipe;
        if (!l || !pipe || this.stopped || sourceClosed(pipe)) {
            return;
        }
        var planned = true;
        var clearing = false;
        var look = function (t: Track): void {
            self.plan(t);
            planned = planned && t.planned;
            clearing = clearing || self.clears(t);
        };
        this.tracks.forEach(look);
        if (clearing && this.window && this.video.seeking) {
            var left = this.soughtWindow ? QUICK_WAIT_MS - (Date.now() - this.soughtAt) : 0;
            if (left > 0) {
                if (!this.waitTimer) {
                    this.waitTimer = setTimeout(function () {
                        self.waitTimer = 0;
                        self.land();
                    }, left) as unknown as number;
                }
                return;
            }
            this.window = 0;
            this.widen();
            clearing = false;
            this.tracks.forEach(function (t) {
                t.planned = false;
                look(t);
            });
        }
        var to = l.to;
        var ready = planned && !clearing && this.video.readyState >= 1;
        // (a track that may still bring the landing; one that will not: its pieces up to the one holding the landing's
        // half second on are in, or it has no more to come, and it does not hold the landing: its pieces are not where
        // their times say)
        var pending = !ready;
        var missing = false;
        this.tracks.forEach(function (t) {
            if ((t.sb as SourceBuffer).updating) {
                ready = false;
                pending = true;
            } else if (!self.holds(t, to)) {
                // (with the slack plan and has give a piece's end: a range ending a frame short of its piece's named
                // end has the next piece asked, and waits for it)
                var own = pieceOf(t.starts, Math.min(to + 0.55, self.whole(t.end) - 0.05));
                ready = false;
                if (t.planned && t.clearFrom < 0 && (t.next > own || t.done) && !(t.waiting.length && t.waiting[0].n <= own)) {
                    missing = true;
                } else {
                    pending = true;
                }
            }
        });
        if (!ready) {
            this.pump();
            if (pending || !missing) {
                return;
            }
            // (where both tracks hold media after it, there; else it cannot be played from here)
            var later = this.later(to);
            problem('warn', 'player', this.drm.id + ': a protected video\'s landing at ' + to.toFixed(2) + ' is not in the pieces asked for it' +
                (later > to ? ': moved to ' + later.toFixed(2) : ''));
            if (later <= to) {
                this.onFail('media');
                return;
            }
            to = later;
        }
        this.landing = null;
        clearTimeout(this.waitTimer);
        this.waitTimer = 0;
        this.playedAt = 0;
        this.playedFrom = to;
        this.widen();
        this.seekTo(to);
        if (this.window) {
            this.told = this.window;
            setLengthSoon(pipe, this.window);
        }
        // (pieces fetched ahead for the start and not taken by now: of no use any more)
        this.endEarly();
        note('drm', 'landed at ' + to.toFixed(2) + ' after ' + (Date.now() - l.at) + ' ms' + (this.window ? ', a window to ' + this.window.toFixed(2) : ''));
    }

    /** The earliest time after at that every track holds (s; -1: none) */
    private later(at: number): number {
        var from = -1;
        for (var i = 0; i < this.tracks.length; i++) {
            var b = this.tracks[i].sb && (this.tracks[i].sb as SourceBuffer).buffered;
            var first = -1;
            for (var j = 0; b && j < b.length; j++) {
                if (b.end(j) > at + 0.5) {
                    first = Math.max(at, b.start(j));
                    break;
                }
            }
            if (first < 0) {
                return -1;
            }
            from = Math.max(from, first);
        }
        var self = this;
        return this.tracks.every(function (t) { return self.holds(t, from + 0.05); }) ? from + 0.05 : -1;
    }

    /** Removes the pieces ending more than BEHIND_S behind the playhead; over BEHIND_MB behind (less on a TV of small
     * room: room.ts behindMb), from the oldest on until half of that is left, as dash.ts and sabr-engine.ts (with
     * BEHIND_S alone, a buffer holding less than BEHIND_S and a piece, 4K at 27 Mbit/s and more on the 2017 LG, refused
     * every append and was never trimmed: the picture stood); the buffer full, half of what lies behind (engine.ts
     * keptFrom, whole and hard). Else what lies far past the playhead (left from before a jump back). Each up to a
     * piece's start: the buffers hold whole pieces (one partly there could only go in again over itself). Not while a
     * landing is on its way, nor on webOS 1-2 (room.ts oldKeeps) */
    private trim(t: Track): void {
        var b = t.sb && t.sb.buffered;
        if (!b || !b.length || t.sb!.updating || this.landing || this.video.seeking || !t.starts.length) {
            return;
        }
        var now = this.video.currentTime;
        var start = b.start(0);
        var playing = pieceOf(t.starts, now);
        var n = pieceOf(t.starts, start + 0.05);
        var bytes = this.bytesIn(t, n, playing);
        // (the picture's, with the pieces loaded ahead: heldMb's where the buffer is no longer read; a handful)
        if (t === this.tracks[0]) {
            t.held = bytes + this.bytesIn(t, playing, t.next);
        }
        if (oldEngine()) {
            return;
        }
        // (the 20 s rule alone until the megabytes are passed: PIECES whole)
        n = keptFrom(PIECES, t, n, playing, now, start, bytes, behindMb() * MB, t.full);
        try {
            var behind = t.starts[n - 1];
            if (behind > start + 0.05) {
                t.sb!.remove(start, behind);
                // (half for this refusal, once: the append tried again says full anew if it still is; not halved
                // again at this removal's own update, down to the playhead)
                t.full = false;
                return;
            }
            var far = endOf(t, pieceOf(t.starts, now + loadsAhead() + FAR_PAST_S));
            if (endsPast(b, far)) {
                t.sb!.remove(far, Infinity);
            }
        } catch (e) {
            // tried again after the next update
        }
    }

    private seekTo(to: number): void {
        clearTimeout(this.seekTimer);
        this.soughtAt = Date.now();
        this.soughtWindow = this.window > 0;
        this.seekTimer = seekNudged(this.video, to);
    }

    /** A jump's landing: the keyframe nearest its place on its side (engine.ts jumpTarget). The place's other
     * neighbour instead (the nearest is the start of the place's own piece or of the next) where that one's piece is
     * loaded, the nearest's is not, and it is on the jump's side and at most LOADED_NEAR_S further from the place */
    private keyframe(to: number, from: number): number {
        var video = this.tracks[0];
        var s = video.starts;
        var at = jumpTarget(s, to, from);
        if (at === to) {
            return at;
        }
        var b = (video.sb as SourceBuffer).buffered;
        var n = pieceOf(s, at);
        if (this.has(video, n, b)) {
            return at;
        }
        var m = n === pieceOf(s, to) ? n + 1 : n - 1;
        if (m < 1 || m > s.length) {
            return at;
        }
        var other = s[m - 1];
        return (to > from ? other > from + 1 : other < from - 1) && this.has(video, m, b) && Math.abs(other - to) <= Math.abs(s[n - 1] - to) + LOADED_NEAR_S ?
            other + KEYFRAME_IN : at;
    }

    /** Plays from to (s; from: where it comes from; kind: 'start', 'past' a skipped part, or '' a jump): the landing
     * a keyframe, each piece's start being one and known ('start': the one before, startLanding; a jump: keyframe;
     * 'past': the place itself). A start's landing, and with quick jumps every landing, gets a window (windowEnd; why:
     * the head of this file). Each track then plans its part (plan) */
    private goTo(to: number, from: number, kind: string, start?: boolean): void {
        var self = this;
        var video = this.tracks[0];
        var at = kind ? startLanding(video.starts, to, kind === 'past') : this.keyframe(to, from);
        var pipe = this.pipe as Pipeline;
        // (no window once the end is told: a length cannot be set then, as dash.ts's; nor one that has loaded video
        // removed on a slow line)
        var w = (start || this.quick) && pipe.source.readyState === 'open' ? this.windowEnd(at) : 0;
        if (w && this.slow() && this.tracks.some(function (t) { return endsPast((t.sb as SourceBuffer).buffered, w); })) {
            w = 0;
        }
        // (an earlier window's length still told: the video's own, so the picture does not end at that window while
        // this landing is fetched. Not into a windowed seek still on its way, which is to end soon for this landing's
        // sake (land): at that seek's end, or with this landing's own seek)
        if (!(this.video.seeking && this.soughtWindow)) {
            this.widen();
        }
        this.window = w;
        this.playedAt = 0;
        this.landing = { to: at, at: Date.now() };
        clearTimeout(this.waitTimer);
        this.waitTimer = 0;
        this.tracks.forEach(function (t) {
            t.planned = false;
            self.plan(t);
        });
        note('drm', (kind || 'jump') + ' to ' + to.toFixed(2) + ' from ' + from.toFixed(2) + ': lands at ' + at.toFixed(2) + (w ? ', a window to ' + w.toFixed(2) : '') +
            ', pieces ' + this.tracks.map(function (t) { return t.planned ? t.next : 'to plan'; }).join(' and '));
        this.tracks.forEach(function (t) { self.feed(t); });
        this.land();
    }

    /** The track's part in the landing on its way, decided once its buffer is idle (a piece still going in is neither
     * in the buffer nor among what waits: planned around it, it would be asked and appended a second time, over the
     * picture about to play, and what it brings past a window would stay).
     * What is loaded at the landing stays, up to the window's end; what lies past a window is removed before the seek
     * (the TV takes no length under what its buffers hold) and loaded again once the window lifts. Nothing loaded at
     * the landing: the buffer is emptied (what it holds lies elsewhere, and the landing's pieces would find it full,
     * with no trim while it lands). The track goes on with the piece after what stays: one the buffer holds the
     * beginning of goes in past that alone (the sound's, cut by a window; the picture's, which a cut would leave
     * without its keyframe, is removed from its start and goes in whole: only the browser's own evicting leaves one
     * so). Its request on its way and its pieces waiting are kept where they go on from there */
    private plan(t: Track): void {
        var l = this.landing;
        var sb = t.sb;
        if (!l || !sb || t.planned || sb.updating) {
            return;
        }
        t.planned = true;
        // (the last piece's place before the landing: what the landing removes is not the TV's doing: gone)
        t.lastMid = -1;
        var at = l.to;
        var w = this.window;
        var video = t === this.tracks[0];
        var b = sb.buffered;
        var end = bufferedEnd(b, at, 0.001);
        var held = end > at;
        var top = w ? Math.min(end, w) : end;
        var next = !held ? pieceOf(t.starts, at) : top > this.whole(t.end) - 0.05 ? t.starts.length + 1 : pieceOf(t.starts, top + 0.05);
        var begun = held && next <= t.starts.length && top > t.starts[next - 1] + 0.05;
        var resume = begun && !video ? top : 0;
        // (its first media piece waiting, or the one on its way)
        var first = -1;
        for (var k = 0; k < t.waiting.length && first < 0; k++) {
            first = t.waiting[k].n || -1;
        }
        if (first < 0 && t.busy && t.next > 0) {
            first = t.next;
        }
        if (first !== next || resume || t.resume) {
            this.restart(t);
            t.next = next;
            t.resume = resume;
        }
        t.clearFrom = !held ? 0 : begun && video ? t.starts[next - 1] : w && endsPast(b, w) ? w : -1;
        t.clearing = false;
        t.done = false;
        t.cut = null;
    }

    jump(to: number, from: number, past?: boolean): void {
        if (this.stopped || sourceClosed(this.pipe)) {
            return;
        }
        // (before both tracks' pieces are known: the start goes there)
        if (this.startAt >= 0 || !this.tracks.every(function (t) { return t.starts.length > 0; })) {
            note('drm', 'jump to ' + to.toFixed(2) + ' once the pieces are known');
            this.startAt = to;
            this.past = !!past;
            return;
        }
        this.goTo(to, from, past ? 'past' : '');
    }

    seekTarget(): number {
        return this.landing ? this.landing.to : this.startAt;
    }

    /** The video's length while the TV is told a window's (engine.ts Engine.realLength; as dash.ts's) */
    realLength(): number {
        return this.window || this.length > 0 && durationOf(this.video) < this.length - 0.5 ? this.length : 0;
    }

    hold(s: number): void {
        this.most = s;
        this.pump();
    }

    stop(): void {
        this.stopped = true;
        clearInterval(this.timer);
        clearTimeout(this.seekTimer);
        clearTimeout(this.waitTimer);
        unlistenAll(this.video, this.listeners);
        var self = this;
        this.tracks.forEach(function (t) {
            if (t.xhr) {
                t.xhr.abort();
            }
            self.dropTaken(t);
        });
        this.tracks = [];
        this.endEarly();
        releaseSessions(this.drm.id);
        keepPipeline(this.video, this.pipe);
    }

    /** The pieces fetched ahead for the start and not taken are let go, those still on their way given up */
    private endEarly(): void {
        var e = this.early;
        this.early = null;
        if (e) {
            abortAll(e);
        }
    }

    letGo(): void {
        var self = this;
        this.tracks.forEach(function (t) { self.restart(t); });
    }

    wait(on: boolean, ask?: boolean): void {
        this.lineWait = on;
        if (on) {
            this.letGo();
        } else if (ask !== false) {
            this.pump();
        }
    }

    /** Every piece of both tracks asked for and appended: the end told to the TV (engine.ts endStream), which plays out
     * what it holds; the pipeline's length let go with it (a piece appended after the end, after a jump back or one
     * the TV dropped by itself, opens the source again: where the format's length is half a second or more past the
     * media's end, pipeline.ts keepLength would tell it again). The source asked first: the one read of a look once
     * the stream has ended */
    private endIfDone(): void {
        if (!this.stopped && this.pipe && this.pipe.source.readyState === 'open' && this.piecesIn()) {
            this.length = endStream(this.pipe, this.tracks, this.length, true);
        }
    }

    /** Every piece of every track fetched and appended, none on its way or waiting (not named allIn: own-player.ts
     * endsEarly would then take this engine in) */
    private piecesIn(): boolean {
        for (var i = 0; i < this.tracks.length; i++) {
            var t = this.tracks[i];
            if (!t.done || t.busy || t.waiting.length || !t.sb) {
                return false;
            }
        }
        return true;
    }

    /** Drops the track's request and the media it fetched (a reply to it is dropped too): asked again from the first
     * piece dropped, as it was to go in. An init waiting stays: the buffer needs it whatever follows */
    private restart(t: Track): void {
        t.gen++;
        if (t.xhr) {
            t.xhr.abort();
            t.xhr = null;
        }
        this.dropTaken(t);
        t.busy = false;
        t.lastMid = -1;
        var init = t.waiting.length && !t.waiting[0].n ? t.waiting[0] : null;
        for (var i = 0; i < t.waiting.length; i++) {
            if (t.waiting[i].n) {
                t.next = t.waiting[i].n;
                t.resume = t.waiting[i].from;
                break;
            }
        }
        t.waiting = init ? [init] : [];
        t.failures = 0;
        t.waitUntil = 0;
    }

    private kind(t: Track): string {
        return t === this.tracks[0] ? 'video' : 'audio';
    }

    /** Seconds buffered ahead of the playhead in the track (of a landing's place while it is on its way) */
    private ahead(t: Track): number {
        var now = this.now();
        return t.sb ? bufferedEnd(t.sb.buffered, now, 1) - now : 0;
    }

    /** Where the tracks are measured from: a landing while it is on its way, else the playhead */
    private now(): number {
        return this.landing ? this.landing.to : this.video.currentTime;
    }

    /** Whether the track holds media from at on: half a second of it, or up to its end; or has none there to hold (it
     * ends before: the sound's end a little before the picture's) */
    private holds(t: Track, at: number): boolean {
        var end = t.sb ? bufferedEnd(t.sb.buffered, at, 0.001) : at;
        var last = this.whole(t.end);
        return end > at + 0.5 || end > at && end > last - 0.05 || at > last - 0.05;
    }
}
