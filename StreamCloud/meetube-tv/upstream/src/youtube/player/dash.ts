// DASH engine of the player: plays a video's separate video and audio formats (api/streams.ts: MP4 with a sidx
// index, WebM with Cues) through Media Source. Each track first fetches its head (init and index, plus the first
// piece of media when starting at 0, saving a round trip), then its segments in ~1 s ranged requests (YouTube
// throttles one long request), up to AHEAD s / AHEAD_MB ahead (engine.ts roomAhead); media the player will skip (skips: SponsorBlock's)
// is not loaded, the time and bytes ahead count on past it. Data behind is trimmed at segment starts and only
// between segments: a trim with a segment half appended makes the TV's Media Source drop the rest of it.
// Jumps land on keyframes (segment starts): the TV's decoder decodes from the previous keyframe at ~2.3x speed.
// Seeks wait while a buffer updates; no trim runs during a seek (it hangs). A 403 fails as 'expired' (renew
// continues with new URLs); a request that gets no data for a while, or no answer, goes at once to another of the
// video's networks while there is one (networks.ts); other errors fail as 'network' after retries. prefetchHeads
// fetches heads ahead. A start tells the TV the video ends at most WINDOW_S after it and loads no further until it
// plays: this TV's browser waits for ~3 s of fed video before playing (~1.5 s more of decoding), but not within 10 s
// of the end; then the real length comes back and the audio segment the window cut is appended again past the cut,
// its frames from the cut on only (containers.ts framesFrom: else the TV plays ~46 ms of sound twice, late after it).
// A seek has its window too (quick jumps: engine.ts QUICK_MIN_S, windowFor): the TV waits the same 3 s after every
// seek. What is buffered past the window is removed first (never during a seek: waitSeek) and loaded again once the picture
// moves there.

import { fakedCut, fakedRequest } from '../core/fake-net.js';
import { readAhead } from '../api/prefs.js';
import { Format } from '../api/streams.js';
import { framesFrom, parseCues, parseSidx, Segment, trackScale } from './containers.js';
import { oldEngine } from '../core/platform.js';
import { AHEAD_MB, aheadPace, endStream, keptFrom, Pieces, fullRested, bufferedEnd, decodeLoad, Engine, HandedPiece, Handover, hopStalled, jumpTarget, KEYFRAME_IN, LET_GO_S, medianSpeed, SWAP_S, SWITCH_MIN_S, LIFT_END_S, LIFT_MS, LIFT_S, MB, QUICK_MIN_S, QUICK_SPEED, QUICK_WAIT_MS, resetParser, roomAhead, seekTold, Skip, skipLanding, SPEED_BYTES, TICK_MS, TIMEOUT_MS, wholeIn, WINDOW_S, windowFrom, sameFormat, listen, Listeners, unlistenAll, retriesRested, failedWait, joinedSkips, SKIP_IN_S } from './engine.js';
import { bufferedOf, durationOf, pace, rateOf, timeOf, toContent } from './pace.js';
import { onLost, onNetwork } from './networks.js';
import { keepPipeline, openPipeline, Pipeline, setLength, setLengthSoon, sourceClosed, spoilingFail } from './pipeline.js';
import { note, ranges } from './play-log.js';
import { aheadMb, behindMb, bufferedMb, memoryTried, oldLetsGo, refused, roomGone, triedAppend } from './room.js';

/** Buffer up to this far ahead of the playhead (s; and up to AHEAD_MB per track), or further where Settings › Speed ›
 * Buffer size says (prefs readAhead); BEHIND_S, BEHIND_MB are kept behind it, so a jump back stays buffered */
var AHEAD = 30;
/** A buffer full while a seek is on its way, what it lands on refused: what lies behind is removed after this long
 * (ms; trim), as the signed-in engine's (sabr-engine.ts). Nothing else would end the seek: on the TV it stood 23.8 s,
 * until the stall watch reloaded the video */
var FULL_SEEK_MS = 1500;
/** A request fetches about CHUNK_S of the format (CHUNK_MIN to CHUNK_MAX bytes); the first after a start or a
 * seek FIRST_SHARE of that, for a faster first frame: this TV shows a start's picture with ~0.18 s of video in (not
 * with 0.13 s), and a dense 4K keyframe with those frames is up to 0.4 of a request (measured: 1.35-1.45 MB of 3.6;
 * with less, the picture waits for a whole request more, ~0.7 s). In a start's
 * or a seek's window the requests stay that small until FIRST_S of video are in where it starts (short) */
var CHUNK_S = 1.2;
var CHUNK_MIN = 1024 * 1024;
var CHUNK_MAX = 4 * 1024 * 1024;
var FIRST_MIN = 384 * 1024;
var FIRST_SHARE = 0.42;
var FIRST_S = 0.2;
/** A format switch (switchVideo, switchAudio) takes effect about this far ahead of the playhead (s); video never
 * nearer than SWITCH_MIN_S (engine.ts: what the TV has taken in), nor than the distance the caller asks (the new format's
 * first segment has that long to come: the old format's data from the switch point is removed, and a picture that
 * runs into the gap stands until the freeze watcher nudges it), retried every SWITCH_RETRY_MS until the buffer
 * reaches that far */
var SWITCH_S = 3;
var SWITCH_RETRY_MS = 1000;
/** A video switch to come soon (switchSoon) fetches the new format's first part before the old one's data goes, so
 * its point is only SWITCH_MIN_S and that fetch ahead: the part's bytes at the line's speed, SOON_MARGIN times, and a
 * round trip of SOON_TRIP_S (no speed measured yet, as in a preview's small downloads: SOON_S in all, a quick line's;
 * a part that comes too late for its keyframe costs only the next try, at the keyframe a longer wait would have
 * picked). Failed or come too late, it is tried again (further ahead), up to SOON_TRIES times in all; with the part
 * here, the old format's buffer is looked at every SOON_CHECK_MS until it reaches the point */
var SOON_MARGIN = 1.5;
var SOON_TRIP_S = 0.3;
var SOON_S = 0.4;
var SOON_TRIES = 3;
var SOON_CHECK_MS = 200;
/** The video downloads whose speeds are kept for a seek's window (slow) */
var SPEEDS = 3;
/** A seek that lands this little past the end of what is buffered goes on from that end (s: a jump lands KEYFRAME_IN
 * after its keyframe, an audio frame is 21-32 ms) */
var NEAR_S = 0.1;
/** A seek's window does not cut an audio segment that ends this little after it (s): what is left of it, should a
 * seek come before it is loaded again, would later pass for nothing missing (a segment counts as whole from 0.05 s
 * before its end: pump), a hole in the sound */
var TAIL_S = 0.1;

/** Where loading goes on instead of media segment i: past a skip it lies in (from SKIP_IN_S into the skip, after the
 * playhead at now), at the segment the skip ends in (the jump past it lands there: DashEngine.skipsAhead); else i */
export function pastSkip(segments: Segment[], i: number, skips: Skip[], now: number): number {
    var seg = segments[i];
    for (var k = 0; seg && seg.start > now && k < skips.length; k++) {
        if (seg.start >= skips[k].start + SKIP_IN_S && seg.end <= skips[k].end) {
            var to = segmentAt(segments, skips[k].end);
            // Not one to the end (an outro): the stream would end early, and the video's length shrink to it
            return to < segments.length ? Math.max(i + 1, to) : i;
        }
    }
    return i;
}

/** Seconds buffered ahead of now, going on past the parts of skips not loaded (the player jumps over them; skips in
 * order) */
export function aheadOf(b: TimeRanges, now: number, skips: Skip[]): number {
    var end = bufferedEnd(b, now);
    var ahead = end - now;
    for (var k = 0; k < skips.length; k++) {
        if (skips[k].start < end && end < skips[k].end) {
            var after = bufferedEnd(b, skips[k].end);
            ahead += after - skips[k].end;
            end = after;
        }
    }
    return ahead;
}

/** The first segment ending past t (or the last) */
function segmentAcross(segments: Segment[], t: number): number {
    var i = 0;
    while (i < segments.length - 1 && segments[i].end <= t) {
        i++;
    }
    return i;
}

/** Index of the segment playing at time t (past the end: their count): the first that ends later, found by halves
 * (the segments are in order; asked at every look of the trim and the feed, 1400 of them in a two-hour video) */
export function segmentAt(segments: Segment[], t: number): number {
    var lo = 0;
    var hi = segments.length;
    while (lo < hi) {
        var mid = (lo + hi) >> 1;
        if (segments[mid].end > t + 0.05) {
            hi = mid;
        } else {
            lo = mid + 1;
        }
    }
    return lo;
}

/** Bytes from..to of url, from its network that has not failed lately (onNetwork); a failure rejects with the HTTP
 * status (0: no answer or aborted, 'timeout'), or 'moved' when no answer or no data came and the video's next network
 * is left for the next request. t: where in the video the bytes begin (s; none: the head), for a test's refusal past
 * a point (core/fake-net.ts fakedCut) */
function fetchBytes(url: string, from: number, to: number, t?: number): { xhr: XMLHttpRequest; done: Promise<ArrayBuffer> } {
    var xhr = fakedRequest() || (t === undefined ? null : fakedCut(t)) || new XMLHttpRequest();
    var used = onNetwork(url);
    var done = new Promise<ArrayBuffer>(function (resolve, reject) {
        // Range as a URL parameter, as YouTube's player does: no Range header, so no CORS preflight
        xhr.open('GET', used + '&range=' + from + '-' + to, true);
        xhr.responseType = 'arraybuffer';
        xhr.timeout = TIMEOUT_MS;
        xhr.onload = function () {
            if (xhr.status >= 200 && xhr.status < 300) {
                resolve(xhr.response as ArrayBuffer);
            } else {
                reject(xhr.status);
            }
        };
        onLost(xhr, used, function () { reject('moved'); }, function () { reject(0); }, true);
        // (a stalled one rejects before its abort)
        xhr.onabort = function () {
            reject(0);
        };
        xhr.ontimeout = function () {
            reject('timeout');
        };
        xhr.send();
    });
    return { xhr: xhr, done: done };
}

/** A start's first appends per track are written in the play log (where each piece came from, its append window,
 * and what is buffered after it, to the ms), not a preview's: the hole in a start's sound (seen on the TV 2026-11-14)
 * was in the sound's first piece itself; kept to see whether every start has it */
var TRACE_APPENDS = 2;

class Track {
    sb: SourceBuffer | null = null;
    /** The start's appends written in the play log so far, and whether the one under way is (TRACE_APPENDS) */
    traced = 0;
    tracing = false;
    segments: Segment[] = [];
    /** The init section (appended first, then released), and how many bytes of the first segment came with it */
    init: ArrayBuffer | null = null;
    started = 0;
    /** The segment loading (or next), and its next byte to request */
    next = 0;
    pos = 0;
    /** The next request is the first after a start or a seek */
    fresh = true;
    /** Bytes per request */
    chunk: number;
    xhr: XMLHttpRequest | null = null;
    /** Incremented by a seek and by stop: responses still in flight are discarded */
    gen = 0;
    /** Data not appended yet; full: because the buffer was full */
    waiting: ArrayBuffer | null = null;
    full = false;
    /** engine.ts fullRested: refused full while paused, nothing removed from its buffer since */
    fullRests = false;
    /** The segment whose piece is in hand where that piece does not begin it (its earlier part appended, the parser
     * in its middle; -1: none). Refused there, the segment is loaded again from its start (again) */
    half = -1;
    /** The segment last loaded again that way (-1: none): a second time in a row for it is told in the play log */
    lastAgain = -1;
    failures = 0;
    /** A failed request's wait (1 s more per failure in a row, up to 5 s): no request meanwhile, not even from the
     * tick; it pumps at its end, so the request goes then and not at the next look */
    retryTimer = 0;
    /** Count of switches requested (a later one cancels one still waiting for its place) */
    switchAsked = 0;
    /** The format a switch on its way brings (its URL; '': none on its way) */
    switchTo = '';
    /** A switch to come soon: its request for the new format's first part, on its way (switchSoon), and how many of
     * them were made (a download beside one shares the line: its speed says little, pump) */
    soon: XMLHttpRequest | null = null;
    soons = 0;
    /** A format switch waiting for its buffer (switchTrack): from segment index, cut at from (s); removed: the old
     * format's data from there has been removed */
    switching: { format: Format; segments: Segment[]; init: ArrayBuffer; index: number; from: number; removed?: boolean } | null = null;
    /** A switch to take where what the track has loaded ends (switchTrack's after): the new format's parts. The pump
     * takes it at the start of the next segment the old format would load */
    after: { format: Format; segments: Segment[]; init: ArrayBuffer } | null = null;
    /** The format each segment was last loaded in and its bytes there, by its number (every format of a video is cut at
     * the same places) */
    made: Format[] = [];
    sizes: number[] = [];
    /** Append window start for a switched audio track's first segment (s; -1: none): that segment loaded whole goes in
     * from the cut on only (framesFrom, by the timescale of the init section appended last: an MP4's; 0 a WebM) */
    cut = -1;
    scale = 0;
    /** The segment across the start's window (-1: none) */
    windowCut = -1;
    /** For a seek's window (narrow): left to go on loading into it (its parser mid-segment), else what of it is
     * removed before the seek: from here on (s) */
    kept = false;
    clearFrom = 0;
    /** Moved for a seek's window (narrow), its parser not reset yet: clear does that once what it removes is gone. A
     * seek that takes that window's place first must not take the track as loading on (kept), nor leave its parser
     * mid-segment where it stands */
    moved = false;
    /** For a seek's window, the audio: the segment only partly buffered where the landing's buffer ends is appended
     * again from where its part ends (resumeFrom, s), as the segment a window cut is after the lift (-1: none) */
    resume = -1;
    resumeFrom = 0;
    /** Its append window's end is to be opened again before its next append (a cut given up: seeked) */
    open = false;
    /** The middle of the last segment it put into its buffer whole (s; -1: none since it moved or something was removed
     * ahead): found gone from the buffer ahead of the playhead, the TV made room by itself (gone) */
    lastMid = -1;
    /** webOS 1-2: the segment that played when it last loaded again what the TV had let go of (regain; -1: none since
     * the last seek) */
    lostIn = -1;
    /** The bytes it held at its last segment's start, read where trim reads its buffer (heldMb, where the buffer can
     * no longer be read) */
    held = 0;
    /** The segment it loads goes in over a part of it that was there already (left mid-download by an earlier visit) */
    over = false;
    /** Its first media request of a start or a seek, made before it can be appended (early, landing): its bytes, when
     * asked (ms). The track's next request takes it, if it is that one. part: the first part of a switch to come soon
     * (placeSoon), here already, of the format with this URL: taken as long as it is, its speed not measured (it
     * waited). */
    early: { from: number; to: number; at: number; came?: number; req: { xhr: XMLHttpRequest; done: Promise<ArrayBuffer> }; part?: string } | null = null;

    /** The highest bitrate of the formats it has put in since its start (room.ts bufferedMb: what the buffer holds,
     * erring high where a step down left a higher format's media behind) */
    topRate: number;

    constructor(public format: Format) {
        this.chunk = chunkOf(format);
        this.topRate = format.bitrate;
    }

    /** Moves to the start of segment i */
    at(i: number): void {
        this.next = i;
        this.pos = i < this.segments.length ? this.segments[i].from : 0;
        this.fresh = true;
        this.lastMid = -1;
    }

    /** The segment loading (next) is loaded in its format */
    makes(): void {
        this.made[this.next] = this.format;
        // (none there: a video so short that its head brought all of it)
        this.sizes[this.next] = this.next < this.segments.length ? PIECES.size(this, this.next) : 0;
    }

    /** b, its buffer, has segment i (its middle: not a frame's offset at a range's start) */
    has(b: TimeRanges, i: number): boolean {
        var mid = (this.segments[i].start + this.segments[i].end) / 2;
        return bufferedEnd(b, mid) > mid;
    }

    /** The bytes b, its buffer, has from the playing segment on, with what is loaded of the next: each segment at the
     * size it was loaded in (after a switch to a lighter format the heavier ones before it at their own) */
    from(now: number, b: TimeRanges): number {
        var bytes = this.next < this.segments.length ? this.pos - this.segments[this.next].from : 0;
        for (var i = this.pieceAt(now); i < this.next; i++) {
            bytes += this.has(b, i) ? this.sizes[i] || 0 : 0;
        }
        return bytes;
    }

    /** No wait after failures: the next request goes at once, its failures counted anew */
    retryNow(): void {
        clearTimeout(this.retryTimer);
        this.retryTimer = 0;
        this.failures = 0;
    }

    /** The segment playing at t (past the last: the last), and its first byte */
    pieceAt(t: number): number {
        return Math.min(segmentAt(this.segments, t), this.segments.length - 1);
    }
    byteAt(t: number): number {
        return this.segments[this.pieceAt(t)].from;
    }

    /** The time at byte at of the segment loading (next), its bytes taken as spread evenly over its time (a segment can
     * be over 40 MB); past the last segment its end */
    timeNear(at: number): number {
        var s = this.segments[this.next];
        if (!s) {
            var last = this.segments[this.segments.length - 1];
            return last ? last.end : 0;
        }
        var size = s.to - s.from + 1;
        return s.start + Math.max(0, Math.min(1, (at - s.from) / size)) * (s.end - s.start);
    }
}

/** engine.ts Pieces, for the trim: a track's segment i, its start and bytes */
var PIECES: Pieces<Track> = {
    time: function (t, i) { return t.segments[i].start; },
    size: function (t, i) { return t.segments[i].to - t.segments[i].from + 1; }
};

/** Bytes per request of a format: about CHUNK_S of it */
function chunkOf(f: Format): number {
    return Math.max(CHUNK_MIN, Math.min(CHUNK_MAX, Math.round(f.bitrate / 8 * CHUNK_S)));
}

/** Bytes of the first request after a start or a seek: FIRST_SHARE of the usual, for a faster first frame */
function pieceOf(chunk: number): number {
    return Math.max(FIRST_MIN, Math.round(chunk * FIRST_SHARE));
}

/** Heads fetched ahead (prefetchHeads), by URL and range */
var ahead: { [key: string]: { xhr: XMLHttpRequest; done: Promise<ArrayBuffer>; read?: boolean } } = {};

/** End byte of the first request of a start at startAt (s): the head; when starting at 0 also the first piece of
 * media, which follows the index */
function headEnd(f: Format, startAt: number): number {
    return startAt < 1 ? Math.min(f.index.end + pieceOf(chunkOf(f)), f.length ? f.length - 1 : Infinity) : f.index.end;
}

function headKey(f: Format, end: number): string {
    return f.url + ' ' + end;
}

/** Fetches the heads for a start at startAt ahead of time (used for the focused tile's video). Only the latest
 * pair is kept; earlier ones are aborted, failed ones dropped. */
export function prefetchHeads(video: Format, audio: Format, startAt: number): void {
    var next: typeof ahead = {};
    [video, audio].forEach(function (f) {
        var end = headEnd(f, startAt);
        // (a head kept is read from there)
        if (keptHead(f, end)) {
            return;
        }
        var key = headKey(f, end);
        var got = next[key] = ahead[key] || fetchBytes(f.url, 0, end);
        delete ahead[key];
        got.done.then(null, function () {
            if (ahead[key] === got) {
                delete ahead[key];
            }
        });
    });
    dropAhead();
    ahead = next;
}

/** Aborts and drops prefetched heads not taken by a start (takeOver: a start takes a preview over, whose engine
 * waits on the heads it reads: those are left to finish) */
export function dropAhead(takeOver?: boolean): void {
    for (var key in ahead) {
        if (!(takeOver && ahead[key].read)) {
            ahead[key].xhr.abort();
        }
    }
    ahead = {};
}

/** Heads read lately (init and index, without media), by video, format and its version: a start mid-video, a reopen
 * or a switch to a format read lately reads it here instead of waiting for its request (its media asked at once) */
var kept: { key: string; data: ArrayBuffer }[] = [];
var KEPT_HEADS = 6;

function keptKey(f: Format): string {
    var id = /[?&]id=([^&]+)/.exec(f.url);
    return (id ? id[1] : f.url) + ' ' + f.itag + ' ' + f.lmt;
}

/** Keeps f's head from data (read through its index, maybe media after it: that part not kept), as the latest */
function keepHead(f: Format, data: ArrayBuffer): void {
    var key = keptKey(f);
    var head = data.byteLength === f.index.end + 1 ? data : data.slice(0, f.index.end + 1);
    kept = kept.filter(function (k) { return k.key !== key; });
    kept.push({ key: key, data: head });
    if (kept.length > KEPT_HEADS) {
        kept.shift();
    }
}

/** f's head no longer kept */
function forgetHead(f: Format): void {
    var key = keptKey(f);
    kept = kept.filter(function (k) { return k.key !== key; });
}

/** f's head kept, for a request through end (only through its index: no media wanted with it); null: none */
function keptHead(f: Format, end: number): ArrayBuffer | null {
    if (end !== f.index.end) {
        return null;
    }
    var key = keptKey(f);
    for (var i = 0; i < kept.length; i++) {
        if (kept[i].key === key) {
            return kept[i].data;
        }
    }
    return null;
}

/** A head kept (only through its index: no media wanted with it), else a prefetched one (taken once; read: left for
 * the next caller), else fetched now */
function head(f: Format, end: number, read: boolean): Promise<ArrayBuffer> {
    var stored = keptHead(f, end);
    if (stored) {
        return Promise.resolve(stored);
    }
    var key = headKey(f, end);
    var had = ahead[key];
    if (read && had) {
        had.read = true;
    } else {
        delete ahead[key];
    }
    return had ? had.done : fetchBytes(f.url, 0, end).done;
}

/** A format's segments and init section, from its head (its first bytes, through the index); a head that parsed is
 * kept, if keep (not a preview's: a later start seldom takes its format) */
function headParts(f: Format, data: ArrayBuffer, keep: boolean): { segments: Segment[]; init: ArrayBuffer } {
    var parts = { segments: /webm/.test(f.mime) ? parseCues(data, f.length, f.duration) : parseSidx(data), init: data.slice(0, f.init.end + 1) };
    if (keep && parts.segments.length) {
        keepHead(f, data);
    }
    return parts;
}

export class DashEngine implements Engine {
    near = false;
    private tracks: Track[] = [];
    private timer = 0;
    private stopped = false;
    private listeners: Listeners = {};
    private pipe: Pipeline | null = null;
    /** A seek waiting for the buffers to finish updating (-1: none), and the watchdog of the running seek */
    private pending = -1;
    private stuckTimer = 0;
    /** At most this far ahead (s; 0: AHEAD): hold */
    private most = 0;
    /** The video's segment starts (starts), and the segments they are of */
    private startsFor: Segment[] | null = null;
    private startsKept: number[] = [];
    /** The start's window: the length the TV is told until the video plays (s; 0: none), the real length, and where
     * the window ended once lifted */
    private window = 0;
    private length = 0;
    private cutAt = 0;
    /** A seek's window (narrow) is being made: settle clears what is buffered past it (cleared: asked for), seeks and
     * tells the TV; where that seek lands (s; -1: no seek's window up: a start's lifts when it plays) */
    private narrowing = false;
    /** The line is down: no request is made (wait) */
    private lineWait = false;
    /** The hold is a handover's (settleSwitches): a track whose switch is under way loads on until it is (held) */
    private settling = false;
    /** The question asked between two video segments, whether the pipeline is wanted now (offers; null: none): it hands
     * it over and answers true, or false; the segment it was last asked before (each once), and one on its way */
    private offer: (() => boolean) | null = null;
    private offered = -1;
    private offering = false;
    private cleared = false;
    private landed = -1;
    /** A start's window: whether it began to play, when (ms) and where (s). It lifts once the picture has moved
     * (land) */
    private played = false;
    private playedAt = 0;
    private playedFrom = 0;
    /** A seek waits for the one on its way before its window's removal (waitSeek: 1; -1: waited QUICK_WAIT_MS, no
     * window); when the last seek was asked (ms) */
    private waits = 0;
    private waitTimer = 0;
    private soughtAt = 0;
    /** A start's seek on a kept pipeline is still to come: the video's length is told right after it (open, settle) */
    private lengthDue = false;
    /** Where a start that seeks begins, until its seek is asked (s; -1: none, or asked) */
    private startDue = -1;
    /** Count of seeks asked */
    private sought = 0;
    /** When the last seek ended (ms; 0: not yet) */
    private seekedAt = 0;
    /** The last video downloads' speeds (bit/s; those of SPEED_BYTES or more, up to SPEEDS: their median is the line's,
     * one alone being mostly a round trip or a pause of the page) */
    private speeds: number[] = [];
    /** Seeks get a window of their own (Engine.quick) */
    quick = false;
    /** Engine.refusedAt: where its last request answered HTTP 403 began (s; -1: none) */
    refusedAt = -1;
    /** Engine.refusedBy, and how many renewals of its URLs were taken (renew) */
    refusedBy = 0;
    private urls = 0;

    /** onFail: 'expired' (the URLs expired), 'media' (Media Source or the decoder), 'network', 'stream' (no index) */
    private onFail: (why: string) => void;
    /** The parts the player will skip (SponsorBlock's, not skipped yet): their media is not loaded, what follows is */
    skips: () => Skip[] = function () { return []; };
    /** A video download done: its bytes and ms (Engine.loaded) */
    loaded: (bytes: number, ms: number) => void = function () { return undefined; };

    constructor(private video: HTMLVideoElement, onFail: (why: string) => void) {
        var self = this;
        // A pipeline whose decoder failed is not kept for the next video, nor the heads kept for its formats (one may
        // be what broke it: read anew next time)
        var fail = spoilingFail(onFail);
        this.onFail = function (why) {
            if (why === 'media' || why === 'stream') {
                self.tracks.forEach(function (track) { forgetHead(track.format); });
            }
            fail(why);
        };
    }

    renew(video: Format, audio: Format): boolean {
        var tracks = this.tracks;
        // (the same file: itag, last change and copy, engine.ts sameFormat; another copy of a sound, Stable volume's or a
        // dub's, has byte ranges of its own)
        var same = function (track: Track | undefined, f: Format): boolean {
            return !!track && sameFormat(track.format, f);
        };
        // Not open yet: the caller starts anew
        if (this.stopped || !same(tracks[0], video) || !same(tracks[1], audio) || !tracks[0].sb) {
            return false;
        }
        tracks[0].format = video;
        tracks[1].format = audio;
        // (a refusal before is of the old URLs: one from here on is told by the requests made with these: refusedBy)
        this.urls++;
        this.refusedAt = -1;
        for (var i = 0; i < tracks.length; i++) {
            tracks[i].retryNow();
            this.pump(tracks[i]);
        }
        return true;
    }

    /** Engine.holding */
    holding(): Format[] {
        return this.tracks.map(function (track) { return track.format; });
    }

    /** Engine.settleSwitches, under the hold (wait) of a handover in place (handOverOrSwitch). A format switch not
     * placed yet is given up on every track, its own requests with it, which the hold does not stop: one to come soon
     * (its new format's first part on its way), one waiting for its place, one waiting for its buffer before any of
     * the old format's data was removed; such a track goes on with the format it holds (holding). One already under
     * way (the old format's data removed from its point, or its new init or its cut first segment still to go in)
     * cannot be undone: it loads on, held or not, until it is done, its one segment's request (else handOver would
     * find it busy until the buffer ran out), then holds as the others */
    settleSwitches(): void {
        this.settling = true;
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            this.unsoon(track);
            track.switchAsked++;
            track.switchTo = '';
            track.after = null;
            if (track.switching && !track.switching.removed) {
                track.switching = null;
            }
            if (!this.held(track)) {
                this.pump(track);
            }
        }
    }

    /** Whether a track's requests wait: the line down, or a handover's hold, but for a switch under way then
     * (settleSwitches): its new init, or its first segment that the switch point cuts, still to go in */
    private held(track: Track): boolean {
        return this.lineWait && !(this.settling && (!!track.switching || !!track.init || track.cut >= 0));
    }

    /** Seeks to t (s), the step inside a jump (the player jumps: jump): now, or once no buffer is updating (settle),
     * then in a window of its own (windowFor). A window up is lifted first, but a seek's whose seek is still on its way
     * in settle: that seek may be let end first (waitSeek) */
    seek(t: number): void {
        if (!(this.landed >= 0 && this.video.seeking)) {
            this.widen();
        }
        this.pending = t;
        this.landing(t);
        this.settle();
    }

    /** A seek to where a track has nothing buffered: its first media there asked for now. The tracks only move when the
     * seek's 'seeking' comes (seeked), after what is buffered past its window is removed and the seek asked: ~0.1 s
     * later on the TV, of every jump that must fetch its landing. Not for a track already there, nor one switching
     * format (its segments change). */
    private landing(t: number): void {
        if (sourceClosed(this.pipe)) {
            return;
        }
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            var sb = track.sb;
            var k = sb && !track.switching ? segmentAt(track.segments, t) : -1;
            if (!sb || k < 0 || k >= track.segments.length || k === track.next || bufferedEnd(sb.buffered, t, 0.04) > t) {
                continue;
            }
            var from = track.segments[k].from;
            var to = Math.min(track.segments[k].to, from + pieceOf(track.chunk) - 1);
            if (track.early && track.early.from === from && track.early.to === to) {
                continue;
            }
            this.unask(track);
            this.askAhead(track, k, to);
        }
    }

    /** Asks for a track's bytes of segment k, from its start to byte to, ahead of its turn (early, landing: pump takes the request up as its own), noting when
     * the answer came: its speed is the download's, not the wait for pump with it. A failure is taken where the
     * request is (pump). */
    private askAhead(track: Track, k: number, to: number): void {
        var segment = track.segments[k];
        var from = segment.from;
        var req = fetchBytes(track.format.url, from, to, segment.start);
        var ahead: Track['early'] = { from: from, to: to, at: Date.now(), req: req };
        req.done.then(function () {
            (ahead as { came?: number }).came = Date.now();
        }, function () { return undefined; });
        track.early = ahead;
    }

    /** Gives up a track's request made ahead (early, landing) */
    private unask(track: Track): void {
        if (track.early) {
            track.early.req.xhr.abort();
            track.early = null;
        }
    }

    /** The window a seek to t gets (engine.ts QUICK_MIN_S; 0: none), decided when the seek can run (settle: the
     * metadata in, no buffer updating, so what a track got is buffered or waits in it), and what each track does for
     * it. One still loading into the window from where the landing's buffer ends (or the landing itself), with nothing
     * of it past the window, is left to go on (kept: its parser is mid-segment, and its download not started over).
     * Any other is moved to the window's end (narrow), and of its buffer goes what lies past the window (clearFrom),
     * and with it a video segment only partly there at the end of the landing's buffer: it is loaded whole again, over
     * nothing (this TV stalls on a segment appended again over frames about to play); an audio segment partly there
     * is appended again from where its part ends instead (resume). Not with the stream ended (its length cannot be
     * set), nor on a slow line. */
    private windowFor(t: number): number {
        var tracks = this.tracks;
        var pipe = this.pipe;
        var video = tracks[0];
        if (!this.quick || !pipe || pipe.source.readyState !== 'open' || tracks.length < 2 || !video.sb || !tracks[1].sb) {
            return 0;
        }
        var w = windowEnd(video.segments, t, this.length);
        if (w - t < QUICK_MIN_S || this.slow(video, t, w)) {
            return 0;
        }
        for (var i = 0; i < tracks.length; i++) {
            var track = tracks[i];
            var segments = track.segments;
            var b = (track.sb as SourceBuffer).buffered;
            var last = b.length ? b.end(b.length - 1) : 0;
            // (the track's end of the window: the audio's may be a little past it, audioEnd)
            var we = i > 0 ? this.audioEnd(w) : w;
            // Where the landing's buffer ends (t: nothing there; a landing just past the end of what is buffered, as a
            // jump on from a window's end: that end), the segment that goes on from there, and how far that one is
            // buffered from its start (its start: not)
            var end = bufferedEnd(b, t, 0.04);
            if (end === t) {
                var near = bufferedEnd(b, t - NEAR_S, 0.001);
                end = near > t - NEAR_S && near < t ? near : t;
            }
            var on = segmentAt(segments, end);
            // (the audio's buffer ending where a window cut it: the segment cut, however little of it is missing)
            if (i > 0 && on > 0 && segments[on - 1].end > end + 0.005 && (Math.abs(end - this.cutAt) < 0.05 || this.window > 0 && Math.abs(end - this.window) < 0.05)) {
                on--;
            }
            var upTo = on < segments.length ? bufferedEnd(b, segments[on].start + 0.01, 0.001) : 0;
            // (of the audio a frame counts: 21 ms or more; of the video what passes for a start, 0.05 s)
            var part = on < segments.length && upTo > segments[on].start + (i > 0 ? 0.015 : 0.05);
            // The video: the first segment from there to the window's end that is only partly buffered (one left
            // mid-download by an earlier seek): the track, loading up to it, would append it again over its part
            var first = -1;
            for (var k = on; i === 0 && first < 0 && k < segments.length && segments[k].start < we - 0.05; k++) {
                var to = k === on ? upTo : bufferedEnd(b, segments[k].start + 0.01, 0.001);
                first = to > segments[k].start + 0.05 && to < segments[k].end - 0.05 ? k : -1;
            }
            // (its last piece still waiting to be appended: the track is at the next one's start)
            var tail = !!track.waiting && !track.fresh && on === track.next - 1 && track.pos === (track.next < segments.length ? segments[track.next].from : 0);
            // (not one going in over an old part of its segment: more of that may lie ahead of what it has appended)
            track.kept = !track.moved && end < we - 0.05 && last <= we + 0.05 && !track.switching && track.cut < 0 && (first < 0 || first === on) &&
                !(track.over && i === 0) && (tail || on === track.next && (!part || track.pos > segments[on].from));
            // A segment only partly there: the video's goes, with what follows it (whole again, over nothing); the
            // audio's stays and is appended again from where its part ends (any audio frame can follow another: no
            // removal, so none while the seek before is still on its way, as two presses on make it)
            track.clearFrom = !track.kept && first >= 0 ? segments[first].start : we;
            track.resume = !track.kept && i > 0 && part && end < we - 0.05 ? on : -1;
            track.resumeFrom = upTo;
        }
        return w;
    }

    /** Where a seek's window to w ends for the audio: at w, or where the audio segment across w ends if that is within
     * TAIL_S (that segment is not cut then) */
    private audioEnd(w: number): number {
        var s = this.tracks[1].segments;
        var c = segmentAcross(s, w);
        return s[c].start < w && s[c].end > w && s[c].end - w < TAIL_S ? s[c].end : w;
    }

    /** Whether the window decided (windowFor) has anything to remove from a buffer first */
    private removes(): boolean {
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            var b = (track.sb as SourceBuffer).buffered;
            // (an audio frame across the window's end stays: it ends where the cut segment's next one starts)
            if (!track.kept && b.length && b.end(b.length - 1) > track.clearFrom + 0.05) {
                return true;
            }
        }
        return false;
    }

    /** A seek whose window has something to remove, with another seek still on its way (this TV hangs on a removal
     * during a seek). True: that seek is waited for (settle comes again at its 'seeked'; its tracks load on for it
     * meanwhile: pump), but only one in a window of its own, which ends within QUICK_WAIT_MS of being asked (any other
     * takes the TV's 3 s). False: no window for this seek. */
    private waitSeek(): boolean {
        var self = this;
        var left = QUICK_WAIT_MS - (Date.now() - this.soughtAt);
        if (this.waits < 0 || !this.window || this.landed < 0 || left <= 0) {
            return false;
        }
        if (!this.waits) {
            this.waits = 1;
            this.waitTimer = setTimeout(function () {
                self.waitTimer = 0;
                self.waits = -1;
                self.settle();
            }, left) as unknown as number;
            // (what the seek on its way still needs)
            this.pumpAll();
        }
        return true;
    }

    private stopWait(): void {
        clearTimeout(this.waitTimer);
        this.waitTimer = 0;
        this.waits = 0;
    }

    /** Makes the window w decided for the seek to come (windowFor): the window set, a track not kept dropped where it
     * loads (that would land past the window or at the old place) and moved to the window's end, where it goes on
     * once the window lifts (the seek's own handling, seeked, moves it back to the end of what is buffered at the
     * landing, if that is before the window's end), the audio to the segment it appends again from where its part
     * ends (resume). Then clear, the seek, and the length (settle). */
    private narrow(w: number): void {
        var tracks = this.tracks;
        var we = this.audioEnd(w);
        this.window = w;
        this.narrowing = true;
        this.cleared = false;
        for (var i = 0; i < tracks.length; i++) {
            var track = tracks[i];
            var segments = track.segments;
            // The audio segment across the window's end (the audio's: audioEnd): what of it is past the window is
            // loaded again from the cut once the window lifts (pump), as after a start
            track.windowCut = i > 0 ? segmentAcross(segments, we) : -1;
            track.open = false;
            if (track.kept) {
                continue;
            }
            this.drop(track);
            track.moved = true;
            track.cut = -1;
            var at = segmentAt(segments, w);
            if (i > 0) {
                var c = track.windowCut;
                at = segments[c].start < we - 0.01 ? c + 1 : c;
            }
            if (track.resume >= 0) {
                // (its append window's start: clear, after the parser's reset)
                at = track.resume;
                track.cut = track.resumeFrom;
            }
            track.at(at);
        }
        // The audio cut at the window from now on (a kept track's answer may come before the seek runs; a track moved
        // has its parser reset in clear, which sets it again)
        try {
            (tracks[1].sb as SourceBuffer).appendWindowEnd = we;
        } catch (e) {
            // (set in clear)
        }
    }

    /** The line's speed (bit/s): the median of the last video downloads (0: none measured yet) */
    private speed(): number {
        return medianSpeed(this.speeds);
    }

    /** A line too slow for a seek's window: the median of the last video downloads under QUICK_SPEED times what the
     * video needs from the landing to one window's length past the window's end (those segments' own bytes: a dense
     * part is several times the format's average). None measured yet: not slow. */
    private slow(track: Track, t: number, w: number): boolean {
        var speed = this.speed();
        if (!speed) {
            return false;
        }
        var s = track.segments;
        var from = Math.min(segmentAt(s, t), s.length - 1);
        var to = Math.min(segmentAt(s, w + toContent(WINDOW_S)), s.length - 1);
        return speed < QUICK_SPEED * pace() * (s[to].to - s[from].from + 1) * 8 / (s[to].end - s[from].start);
    }

    /** Jumps from from towards to (s): to the nearest keyframe (a video segment's start) on that side of from; past (a
     * part skipped up to `to`): with quick jumps to the first keyframe at or after `to`, without them to `to` itself */
    jump(to: number, from: number, past?: boolean): void {
        var starts = this.starts();
        this.seek(!past ? jumpTarget(starts, to, from) : this.quick ? skipLanding(starts, to, this.heavy(), from) : to);
    }

    /** The video's segment starts (its keyframes, s), kept while its segments are the same */
    private starts(): number[] {
        var segments = this.tracks.length ? this.tracks[0].segments : null;
        if (segments !== this.startsFor) {
            this.startsFor = segments;
            this.startsKept = (segments || []).map(function (s) { return s.start; });
        }
        return this.startsKept;
    }

    /** How heavy the playing video is for the TV's decoder (engine.ts decodeLoad) */
    private heavy(): number {
        var f = this.tracks.length ? this.tracks[0].format : null;
        return f ? decodeLoad(f.width, f.height, f.fps) : 0;
    }

    seekTarget(): number {
        // (a start's own seek counts from the load on: until it is asked the video stands where the last one did)
        return this.pending >= 0 ? this.pending : this.startDue;
    }

    /** The real length while the TV is told a window's (a seek's, and a start's until its picture has moved) or
     * still has a lifted one's */
    realLength(): number {
        // (a lifted window's end stays the element's length until its buffers are idle: pipeline.ts setLengthSoon)
        return this.window || this.length > 0 && durationOf(this.video) < this.length - 0.5 ? this.length : 0;
    }

    /** Plays the formats from startAt (s); preview: prefetched heads are only read, left for the player's start */
    load(video: Format, audio: Format, startAt: number, preview?: boolean, alone?: boolean): void {
        var self = this;
        var formats = alone ? [video] : [video, audio];
        var tracks = formats.map(function (f) { return new Track(f); });
        this.tracks = tracks;
        // (a preview's appends are not written: TRACE_APPENDS)
        if (preview) {
            tracks.forEach(function (t) { t.traced = TRACE_APPENDS; });
        }
        // Both heads kept (a start mid-video in formats read lately: the player's switch of range, a quality picked
        // in another codec, a return to a video): read here, and their first media asked before the pipeline opens.
        // Opening a fresh one in place of another kind's holds this thread while the TV lets the old one go (0.2-1.0 s
        // on the 2017 TV, 2026-11-25), and what the heads' answer starts (below) runs only after that: asked here,
        // the media comes meanwhile (it went in ~150 ms after the pipeline, now with it)
        // (both looked up before either is read: one alone is read where its answer is taken, below)
        var read = !preview && tracks.every(function (track) { return !!keptHead(track.format, headEnd(track.format, startAt)); }) &&
            tracks.every(function (track) {
                var parts = headParts(track.format, keptHead(track.format, headEnd(track.format, startAt)) as ArrayBuffer, true);
                track.segments = parts.segments;
                track.init = parts.init;
                return parts.segments.length > 0;
            });
        // Fetch the heads while Media Source opens
        var heads: Promise<unknown> = read ? Promise.resolve() : Promise.all(tracks.map(function (track) {
            var f = track.format;
            var end = headEnd(f, startAt);
            var tried = false;
            var again = function (e: unknown): Promise<ArrayBuffer> {
                // Once more, as segments are (a passing error), and again while another network is left; not for
                // expired URLs nor once stopped
                if (e === 403 || self.stopped || tried && e !== 'moved') {
                    throw e;
                }
                tried = true;
                return fetchBytes(f.url, 0, end).done.then(null, again);
            };
            return head(f, end, !!preview).then(null, again).then(function (data) {
                var parts = headParts(f, data, !preview);
                track.segments = parts.segments;
                if (!track.segments.length) {
                    throw 'stream';
                }
                track.init = parts.init;
                var media = data.byteLength - (f.index.end + 1);
                if (media > 0 && track.segments[0].from === f.index.end + 1) {
                    // Init and media in one append; the track goes on after them
                    var both = new Uint8Array(track.init.byteLength + media);
                    both.set(new Uint8Array(track.init), 0);
                    both.set(new Uint8Array(data, f.index.end + 1), track.init.byteLength);
                    track.init = both.buffer;
                    track.started = media;
                }
            });
        }));
        // The first media of a start mid-video asked while the pipeline opens (its heads read above: before it does)
        if (read) {
            this.early(startAt);
        } else {
            heads.then(function () {
                if (!self.stopped && self.tracks === tracks) {
                    self.early(startAt);
                }
            }, function () { return undefined; });
        }
        // Reuse the previous video's pipeline if it takes these formats, else open a fresh one (a start that seeks
        // does so itself: no seek by the pipeline before it, open)
        this.startDue = startAt > 0 ? startAt : -1;
        var opened = openPipeline(this.video, formats.map(function (f) { return f.mime; }), startAt > 0).then(function (pipe) {
            self.pipe = pipe;
            // Stopped meanwhile: keep it for the next video
            if (self.stopped) {
                keepPipeline(self.video, pipe);
            }
        });
        Promise.all([heads, opened]).then(function () {
            if (!self.stopped) {
                self.open(startAt);
            }
        }, function (e) {
            // 'stale': superseded by a newer request
            if (!self.stopped && e !== 'stale') {
                self.onFail(e === 403 ? 'expired' : e === 'stream' || e === 'media' ? e : 'network');
            }
        });
    }

    /** A start mid-video (its heads in: the segments known) asks for each track's first media now, not only once the
     * pipeline is open (emptying a kept one takes ~50 ms, a fresh one far longer: the answer is on its way meanwhile);
     * pump takes these requests for its first ones, if it starts where they do (not after a seek asked meanwhile). A
     * start from 0 has its first media with the head. */
    private early(startAt: number): void {
        var tracks = this.tracks;
        if (startAt < 1 || this.pending >= 0 || this.pipe) {
            return;
        }
        var at = this.startAt(startAt);
        for (var i = 0; i < tracks.length; i++) {
            var track = tracks[i];
            var k = segmentAt(track.segments, at);
            if (k >= track.segments.length) {
                continue;
            }
            this.askAhead(track, k, Math.min(track.segments[k].to, track.segments[k].from + pieceOf(track.chunk) - 1));
        }
    }

    /** Where a start at t (s, not 0) begins: KEYFRAME_IN into the video's segment t is in; near (a start in the middle
     * of a video that was playing): the next one's where that lies nearer where the picture will be by then (SWAP_S
     * on). A seek asked before the pipeline opened goes where it says: not near. */
    private startAt(t: number): number {
        var keys = this.tracks[0].segments;
        var i = segmentAt(keys, t);
        if (i >= keys.length - 1 || !this.near || this.pending >= 0) {
            return keys[Math.min(i, keys.length - 1)].start + KEYFRAME_IN;
        }
        return keys[keys[i + 1].start - (t + SWAP_S) < t + SWAP_S - keys[i].start ? i + 1 : i].start + KEYFRAME_IN;
    }

    /** Switches the video format in place (switchTrack), e.g. when a preview taken over full screen moves to the
     * full-screen quality; soon: as near as the TV allows (switchSoon); after: where what is loaded ends (placeAfter:
     * a step down with little loaded ahead) */
    switchVideo(f: Format, ahead?: number, soon?: boolean, after?: boolean): void {
        this.switchTrack(0, f, ahead, soon, after);
    }

    /** Switches the audio format in place (switchTrack): another language, or stable volume on or off */
    switchAudio(f: Format, ahead?: number): void {
        this.switchTrack(1, f, ahead);
    }

    /** Switches a track's format in place (same codec, same Media Source) about aheadS ahead of the playhead, within
     * the buffered range: the old format's data from there is removed, the parser reset, then the new init and
     * segments are appended. Video switches at a keyframe (YouTube cuts all formats of a video at the same places)
     * between SWITCH_MIN_S ahead and the buffer's end, retried every SWITCH_RETRY_MS while none exists; audio switches
     * at the exact point (its segments are 10 s, so the append window drops the frames before it). If the new head
     * fails or the end is near, the old format continues. A newer switch of the track replaces a pending one; one
     * back to the format the track has, before the switch away from it has its place, only gives that one up. */
    private switchTrack(index: number, f: Format, ahead?: number, soon?: boolean, after?: boolean): void {
        var self = this;
        var track = this.tracks[index];
        // (to the format it has, or the one a switch on its way brings: nothing to do)
        if (!track || this.stopped || (track.switchTo || track.format.url) === f.url) {
            return;
        }
        var asked = ++track.switchAsked;
        this.unsoon(track);
        track.after = null;
        if (track.format.url === f.url && !track.switching) {
            track.switchTo = '';
            return;
        }
        track.switchTo = f.url;
        head(f, f.index.end, false).then(function (data) {
            var parts = headParts(f, data, true);
            if (after && index === 0) {
                self.placeAfter(track, f, parts, asked);
            } else if (soon && index === 0) {
                self.switchSoon(track, f, parts, ahead, asked, 0, self.fetchS(chunkOf(f)));
            } else {
                self.placeSwitch(track, index, f, parts, ahead, asked);
            }
        }, function () {
            if (track.switchAsked === asked) {
                track.switchTo = '';
            }
        });
    }

    /** How long bytes should take to come (s): at the line's speed with a margin, and a round trip */
    private fetchS(bytes: number): number {
        var speed = this.speed();
        return speed ? bytes * 8 / speed * SOON_MARGIN + SOON_TRIP_S : SOON_S;
    }

    /** Gives up a track's request for a switch to come soon */
    private unsoon(track: Track): void {
        if (track.soon) {
            var xhr = track.soon;
            track.soon = null;
            xhr.abort();
        }
    }

    /** A video switch to come soon: the new format's first part at the switch point is fetched while the old format
     * plays on and stays, and only with it here is the old one's data from there removed (placeSoon, pump), the part
     * going in right after: no picture runs into a gap however long the part takes, so the point is the first keyframe
     * SWITCH_MIN_S (what the TV's decoder holds) and the fetch (waitS, at the speed it plays) ahead. Tried tries times
     * so far (the part failed or came too late); after SOON_TRIES the plain way (placeSwitch). After a seek on its way
     * or its window (little is buffered there). */
    private switchSoon(track: Track, f: Format, parts: { segments: Segment[]; init: ArrayBuffer }, ahead: number | undefined, asked: number, tries: number, waitS: number): void {
        var self = this;
        var segments = parts.segments;
        if (this.stopped || this.tracks[0] !== track || track.switchAsked !== asked) {
            return;
        }
        if (!segments.length) {
            track.switchTo = '';
            return;
        }
        // (the pipeline not open yet: once it is)
        if (!track.sb || this.pending >= 0 || this.video.seeking || this.window) {
            setTimeout(function () { self.switchSoon(track, f, parts, ahead, asked, tries, waitS); }, track.sb ? SWITCH_RETRY_MS : SOON_CHECK_MS);
            return;
        }
        if (tries >= SOON_TRIES) {
            this.placeSwitch(track, 0, f, parts, ahead, asked);
            return;
        }
        var least = timeOf(this.video) + toContent(SWITCH_MIN_S) + waitS * rateOf(this.video);
        var i = 0;
        while (i < segments.length && segments[i].start < least) {
            i++;
        }
        if (i >= segments.length) {
            // (the end is near: the old format plays on)
            track.switchTo = '';
            return;
        }
        var from = segments[i].from;
        var to = Math.min(segments[i].to, from + chunkOf(f) - 1);
        var at = Date.now();
        var sought = this.sought;
        var req = fetchBytes(f.url, from, to, segments[i].start);
        track.soon = req.xhr;
        track.soons++;
        req.done.then(function () {
            if (track.soon === req.xhr) {
                track.soon = null;
                self.placeSoon(track, f, parts, ahead, asked, tries, i, { from: from, to: to, at: at, req: req, part: f.url }, (Date.now() - at) / 1000, sought);
            }
        }, function () {
            if (track.soon === req.xhr) {
                track.soon = null;
                self.switchSoon(track, f, parts, ahead, asked, tries + 1, waitS);
            }
        });
    }

    /** The first part of a switch to come soon is here (first: as the request the track then takes, pump; it took
     * took s): the switch gets its place at segment i's keyframe, once the old format's buffer reaches it (and a
     * switch before it mid-way, the old data going, is taken). That keyframe too near by now for the TV's decoder:
     * again (switchSoon), ahead by what the part took; a seek since the part was asked (sought: the count of seeks
     * then; the playhead is elsewhere now): again where it is, after it. */
    private placeSoon(track: Track, f: Format, parts: { segments: Segment[]; init: ArrayBuffer }, ahead: number | undefined, asked: number, tries: number, i: number,
        first: { from: number; to: number; at: number; req: { xhr: XMLHttpRequest; done: Promise<ArrayBuffer> }; part: string }, took: number, sought: number): void {
        var self = this;
        var sb = track.sb;
        if (this.stopped || this.tracks[0] !== track || !sb || track.switchAsked !== asked) {
            return;
        }
        var wait = took * SOON_MARGIN + SOON_TRIP_S;
        if (this.pending >= 0 || this.video.seeking || this.window || this.sought !== sought) {
            this.switchSoon(track, f, parts, ahead, asked, tries, wait);
            return;
        }
        var from = parts.segments[i].start;
        var now = timeOf(this.video);
        if (from < now + toContent(SWITCH_MIN_S)) {
            this.switchSoon(track, f, parts, ahead, asked, tries + 1, wait);
            return;
        }
        if (track.switching && track.switching.removed || bufferedEnd(sb.buffered, now) < from) {
            setTimeout(function () { self.placeSoon(track, f, parts, ahead, asked, tries, i, first, took, sought); }, SOON_CHECK_MS);
            return;
        }
        this.drop(track);
        this.unask(track);
        track.early = first;
        track.switching = { format: f, segments: parts.segments, init: parts.init, index: i, from: from };
        this.pump(track);
    }

    /** A video switch where what is loaded ends: the new format follows the old one from the start of the next segment
     * the old one would load, so nothing is removed under the TV's decoder, the picture meets no gap, and of the old
     * format no more is fetched than the segment it is in. For a step down with little loaded ahead, where the plain
     * way would first fetch more of the heavier format (its point lies SWITCH_MIN_S ahead) and a start anew blanks the
     * screen. The pump takes it (takeAfter); a request for that next segment's first bytes, none of them here yet, is
     * given up for it. */
    private placeAfter(track: Track, f: Format, parts: { segments: Segment[]; init: ArrayBuffer }, asked: number): void {
        if (this.stopped || this.tracks[0] !== track || track.switchAsked !== asked) {
            return;
        }
        if (!parts.segments.length) {
            track.switchTo = '';
            return;
        }
        track.after = { format: f, segments: parts.segments, init: parts.init };
        if (track.xhr && track.next < track.segments.length && track.pos === track.segments[track.next].from) {
            track.gen++;
            track.xhr.abort();
            track.xhr = null;
        }
        this.pump(track);
    }

    /** Takes a switch that waits for the end of what is loaded (placeAfter), the track standing at a segment's start
     * with all before it handed to the buffer: the new format from that start (else not now). Where the buffer
     * holds data past that start (left by a jump back) or the formats are not cut at the same place, the plain way. */
    private takeAfter(track: Track, sb: SourceBuffer): void {
        var after = track.after;
        if (!after || track.switching || track.waiting || track.cut >= 0 || track.windowCut >= 0 || this.window || this.pending >= 0 || this.video.seeking ||
            track.next >= track.segments.length || track.pos !== track.segments[track.next].from) {
            return;
        }
        track.after = null;
        var start = track.segments[track.next].start;
        var i = segmentAt(after.segments, start + 0.01);
        var parts = { segments: after.segments, init: after.init };
        if (i >= after.segments.length || Math.abs(after.segments[i].start - start) > 0.05 || bufferedEnd(sb.buffered, start + 0.01, 0.001) > start + 0.05) {
            this.placeSwitch(track, 0, after.format, parts, undefined, track.switchAsked);
            return;
        }
        // (removed: there is nothing of the old format from there on)
        track.switching = { format: after.format, segments: after.segments, init: after.init, index: i, from: after.segments[i].start, removed: true };
    }

    /** Schedules the switch of track to f (parts: from its head), now or once the buffer reaches the switch point (ahead:
     * the distance asked, also the least for video; none: SWITCH_S) */
    private placeSwitch(track: Track, index: number, f: Format, parts: { segments: Segment[]; init: ArrayBuffer }, ahead: number | undefined, asked: number): void {
        var aheadS = ahead || SWITCH_S;
        var least = Math.max(toContent(SWITCH_MIN_S), ahead || 0);
        var self = this;
        var segments = parts.segments;
        if (this.stopped || this.tracks[index] !== track || track.switchAsked !== asked) {
            return;
        }
        if (!segments.length) {
            track.switchTo = '';
            return;
        }
        // (the pipeline not open yet, or a switch before it mid-way, the old data going: once it is, once that one is
        // taken)
        if (!track.sb || track.switching && track.switching.removed) {
            setTimeout(function () { self.placeSwitch(track, index, f, parts, ahead, asked); }, SOON_CHECK_MS);
            return;
        }
        var now = timeOf(this.video);
        var end = bufferedEnd(track.sb.buffered, now);
        var i = -1;
        var from = 0;
        if (index === 0) {
            // The first keyframe aheadS ahead, else the last one before the buffer's end, never nearer than least
            for (var k = 0; k < segments.length && segments[k].start <= end; k++) {
                if (segments[k].start >= now + least) {
                    i = k;
                    if (segments[k].start >= now + aheadS) {
                        break;
                    }
                }
            }
        } else {
            from = Math.min(now + aheadS, end);
            i = from < now + 0.5 ? -1 : segmentAt(segments, from);
        }
        if (i < 0) {
            // Too little buffered yet (as after a seek): retry later, the old format fills the buffer meanwhile
            if (segmentAt(segments, now) < segments.length - 1) {
                setTimeout(function () { self.placeSwitch(track, index, f, parts, ahead, asked); }, SWITCH_RETRY_MS);
            } else {
                track.switchTo = '';
            }
            return;
        }
        if (index === 0) {
            from = segments[i].start;
        }
        this.drop(track);
        track.switching = { format: f, segments: segments, init: parts.init, index: i, from: from };
        this.pump(track);
    }

    stop(): void {
        this.detach();
        keepPipeline(this.video, this.pipe);
    }

    /** Stops: its timers, requests and listeners, the pipeline left as it is (stop keeps it, handOver hands it on) */
    private detach(): void {
        this.stopped = true;
        this.window = 0;
        this.stopWait();
        clearInterval(this.timer);
        clearTimeout(this.stuckTimer);
        unlistenAll(this.video, this.listeners);
        for (var i = 0; i < this.tracks.length; i++) {
            this.drop(this.tracks[i]);
            this.unask(this.tracks[i]);
            this.unsoon(this.tracks[i]);
        }
        this.tracks = [];
    }

    /** Engine.handOver: stops as stop() does, but leaves the pipeline playing as it is (not kept: nothing paused,
     * emptied or sought), and tells what each track has whole in its buffer by its index's segments (numbered from 1,
     * as SABR numbers a format's). Not while anything has its own hold on the buffers or the playhead: a seek asked
     * or on its way, a start's or a seek's window (its told length, the audio's append window), a switch of format
     * or a cut sound segment still to go in, room being made for a refused piece */
    handOver(): Handover | null {
        var pipe = this.pipe;
        var tracks = this.tracks;
        if (this.stopped || !pipe || pipe.source.readyState !== 'open' || tracks.length < 2 || this.window || this.pending >= 0 || this.landed >= 0 ||
            this.narrowing || this.video.seeking) {
            return null;
        }
        for (var i = 0; i < tracks.length; i++) {
            var t = tracks[i];
            if (!t.sb || t.switching || t.after || t.switchTo || t.cut >= 0 || t.windowCut >= 0 || t.resume >= 0 || t.init) {
                return null;
            }
        }
        var handed = tracks.map(function (track) {
            var b = (track.sb as SourceBuffer).buffered;
            var pieces: HandedPiece[] = [];
            track.segments.forEach(function (s, k) {
                if (wholeIn(b, s.start, s.end)) {
                    pieces.push({ num: k + 1, startMs: Math.round(s.start * 1000), endMs: Math.round(s.end * 1000), size: track.sizes[k] || s.to - s.from + 1, format: track.made[k] || track.format });
                }
            });
            return { format: track.format, pieces: pieces, last: track.segments.length };
        });
        // (as stop, but the pipeline left as it plays for the engine taking it)
        this.detach();
        pipe.onUpdate = null;
        return { pipe: pipe, tracks: handed };
    }

    /** A handover nobody waits for (own-player.ts handOverAhead) is made where a video segment has come whole: then
     * asks take, which hands the pipeline over (handOver) and says so (true), or not now (false: it loads on, and asks
     * again after the next one). handOver tells whole segments only: made in the middle of one, what had come of it was
     * dropped and sent again by the account's server from its start, up to 17 MB of a 4K60 video's first, and the
     * picture stood where the buffer ended meanwhile (on the 2017 TV, 2026-12-21, 0.1.404: 3.3-6.5 s of the first 8 in
     * five of six such 4K starts, 0.4-1.7 s of the first segment in). null: no longer */
    offers(take: (() => boolean) | null): void {
        this.offer = take;
        this.offered = -1;
        // (where it could not be made, a window up or a seek, pump asks at the next segment's end)
        if (take && !this.midSegment() && !this.window && this.pending < 0) {
            this.ask();
        }
    }

    /** Whether a segment of the video is part in or on its way, its rest to come: not once its media was refused, or
     * while its requests are held (wait: for a refusal's handover the rest never comes) */
    midSegment(): boolean {
        var t = this.tracks[0];
        return !!t && !!t.sb && !this.held(t) && this.refusedAt < 0 &&
            (!!t.xhr || !!t.waiting || t.sb.updating || t.next < t.segments.length && t.pos > t.segments[t.next].from);
    }

    /** The question asked (offers), at this turn's end (pump runs inside the buffers' own events) */
    private ask(): void {
        var self = this;
        this.offered = this.tracks[0] ? this.tracks[0].next : -1;
        this.offering = true;
        Promise.resolve().then(function () {
            self.offering = false;
            if (!self.stopped && !(self.offer && self.offer())) {
                self.pumpAll();
            }
        });
    }

    private open(startAt: number): void {
        var self = this;
        var pipe = this.pipe as Pipeline;
        try {
            var tracks = this.tracks;
            // A seek requested before the source opened (e.g. a segment skipped at the start) wins
            if (this.pending >= 0) {
                startAt = this.pending;
            }
            // Not from 0: both tracks start at the keyframe at or before startAt (near: the nearest, startAt)
            if (startAt > 0) {
                startAt = this.startAt(startAt);
            }
            // (the longest track's end: of two, or of the picture alone)
            this.length = Math.max.apply(null, tracks.map(function (track) { return track.segments[track.segments.length - 1].end; }));
            this.window = windowEnd(tracks[0].segments, startAt, this.length);
            for (var i = 0; i < tracks.length; i++) {
                var track = tracks[i];
                track.sb = pipe.buffers[i];
                // The audio cut at the window, also what came with its head
                if (this.window && i > 0) {
                    track.sb.appendWindowEnd = this.window;
                    track.windowCut = segmentAcross(track.segments, this.window);
                }
                track.at(segmentAt(track.segments, startAt));
                if (track.started && !track.next) {
                    // Media came with the head: continue after it (a short first segment may be complete)
                    track.fresh = false;
                    track.pos += track.started;
                    while (track.next < track.segments.length && track.pos > track.segments[track.next].to) {
                        track.makes();
                        track.next++;
                    }
                    track.makes();
                    // Not the video past the start's window: the length set back to the window (as the TV puts the
                    // previous video's back) removes it, and the rest of its segment cannot be decoded without it
                    var after = i === 0 && this.window ? segmentAcross(track.segments, this.window) : -1;
                    if (after >= 0 && track.pos > track.segments[after].from) {
                        var head = track.init as ArrayBuffer;
                        var past = track.pos - track.segments[after].from;
                        track.init = head.slice(0, head.byteLength - past);
                        track.started -= past;
                        track.next = after;
                        track.pos = track.segments[after].from;
                    }
                } else if (track.started) {
                    // A seek before the open moved the start (a segment skipped at once): the head's media, the first
                    // segment's start, is not appended (before another segment it broke the stream: a media error)
                    var init = track.init as ArrayBuffer;
                    track.init = init.slice(0, init.byteLength - track.started);
                    track.started = 0;
                }
            }
            pipe.onUpdate = function (i) {
                var track = self.tracks[i];
                // (a source closed, as after a media error, has let its buffers go: reading one throws, issue #19's
                // webOS 1.4 TV; the media error is the engine's failure)
                if (!track || sourceClosed(pipe)) {
                    return;
                }
                // (a removal ended, or what an append took: a piece refused full while paused is tried again)
                track.fullRests = false;
                if (track.tracing) {
                    track.tracing = false;
                    note('appended', (i ? 'audio' : 'video') + ' #' + track.traced + ' now ' + ranges((track.sb as SourceBuffer).buffered, 3));
                }
                self.settle();
                hopStalled(self.video, self.pending, self.landed, self.tracks);
                self.pump(track);
            };
            // Last: a kept pipeline's longer length shortened removes the data past it, the buffers updating meanwhile.
            // A start that seeks on a kept pipeline (its metadata there) has the length told after its seek (settle):
            // the video stands where the last one did until then, maybe past this one's window, and the one seek is
            // all the TV gets for this start (after a seek back to the start and this one right behind it, it showed
            // one start in three 0.7 s late)
            this.lengthDue = startAt > 0 && this.video.readyState >= 1;
            if (!this.lengthDue) {
                setLength(pipe, this.window || this.length);
            }
        } catch (e) {
            this.onFail('media');
            return;
        }
        listen(this.video, this.listeners, 'seeking', function () { self.seeked(); });
        listen(this.video, this.listeners, 'seeked', function () {
            clearTimeout(self.stuckTimer);
            self.seekedAt = Date.now();
            // (a seek that waited for this one: waitSeek)
            self.settle();
        });
        listen(this.video, this.listeners, 'waiting', function () { hopStalled(self.video, self.pending, self.landed, self.tracks); });
        listen(this.video, this.listeners, 'playing', function () {
            // (a start's window, as a seek's, waits for the picture to move: land; one being made is not a start's)
            if (self.window && self.landed < 0 && !self.narrowing && !self.played) {
                self.played = true;
                self.playedAt = Date.now();
                self.playedFrom = timeOf(self.video);
            }
        });
        listen(this.video, this.listeners, 'timeupdate', function () { self.land(); });
        listen(this.video, this.listeners, 'error', function () { self.onFail('media'); });
        if (startAt > 0) {
            // Seek once the metadata is in (not possible before); requests start from there meanwhile
            this.pending = startAt;
            listen(this.video, this.listeners, 'loadedmetadata', function () {
                self.video.removeEventListener('loadedmetadata', self.listeners.loadedmetadata);
                self.settle();
            });
            // A kept pipeline already has its metadata, so no event comes
            this.settle();
        }
        // (the look goes on through a pause, as the other engines': a landing, a trim, a full piece or a failed request
        // tried again; with nothing owed it reads the buffers and asks nothing)
        this.timer = setInterval(function () {
            self.land();
            hopStalled(self.video, self.pending, self.landed, self.tracks);
            self.pumpAll();
        }, TICK_MS) as unknown as number;
        this.pumpAll();
    }


    /** Runs the pending seek once the metadata is in and no buffer is updating; a seek not done in SEEK_STUCK_MS
     * is nudged on */
    private settle(): void {
        // Not before the buffers are attached: a kept pipeline has the previous video's metadata, and a seek
        // requested meanwhile becomes the start position
        var first = this.tracks[0];
        if (this.pending < 0 || this.video.readyState < 1 || !first || !first.sb) {
            return;
        }
        for (var i = 0; i < this.tracks.length; i++) {
            var sb = this.tracks[i].sb;
            if (sb && sb.updating) {
                // Retried on the buffer's updateend
                return;
            }
        }
        // A seek's window, decided now that the seek can run (windowFor; not for a start's own seek, whose window is
        // up): what is buffered past it out first (clear: the buffers update, on at their updateend)
        if (!this.narrowing && (!this.window || this.landed >= 0)) {
            var w = this.windowFor(this.pending);
            if (w && this.video.seeking && this.removes()) {
                if (this.waitSeek()) {
                    return;
                }
                w = 0;
            }
            this.stopWait();
            // (a seek's window still up lifts now; decided again after it: the lift moves the audio back to the
            // segment its window cut)
            if (this.window) {
                this.widen();
                w = w && this.windowFor(this.pending);
                // (a removal only now: none during the seek on its way)
                if (w && this.video.seeking && this.removes()) {
                    w = 0;
                }
            }
            if (w) {
                this.narrow(w);
            }
        }
        if (this.narrowing && !this.clear()) {
            return;
        }
        var t = this.pending;
        this.pending = -1;
        clearTimeout(this.stuckTimer);
        this.soughtAt = Date.now();
        this.sought++;
        this.seekedAt = 0;
        // (a place past the length the last video left: the browser would cut the seek to that length. Told first
        // then: the video stands within that length, below this one's)
        // (a start's own on a kept pipeline: its length told with it, engine.ts seekTold)
        var own = this.lengthDue;
        this.lengthDue = false;
        this.stuckTimer = seekTold(this.video, this.pipe as Pipeline, t, own ? this.window || this.length : 0, own);
        this.startDue = -1;
        // The length told after the seek is asked (the playhead, now the seek's target, lies within it)
        if (this.narrowing) {
            this.narrowing = false;
            this.landed = t;
            try {
                // (to where the window ends for the audio, audioEnd: nothing buffered lies past the length told)
                setLength(this.pipe as Pipeline, this.audioEnd(this.window));
            } catch (e) {
                // Not told: the TV shows the picture after its 3 s, as after any seek; the window lifts as usual
            }
        }
    }

    /** Before a seek in a window: what narrow marked is removed from each buffer, once (false while a buffer updates
     * with it: settle comes again), then the parsers of the tracks moved are reset (one may be mid-segment of what was
     * on its way; this clears the append windows too) and the audio is cut at the window. A track kept loading is
     * left as it is: a removal with a segment half appended makes the TV's Media Source drop the rest of it. A failure
     * leaves a plain seek. */
    private clear(): boolean {
        var w = this.audioEnd(this.window);
        var audio = this.tracks[1].sb as SourceBuffer;
        try {
            if (!this.cleared) {
                this.cleared = true;
                var removing = false;
                for (var i = 0; i < this.tracks.length; i++) {
                    var track = this.tracks[i];
                    var sb = track.sb as SourceBuffer;
                    var b = sb.buffered;
                    var last = b.length ? b.end(b.length - 1) : 0;
                    // (an audio frame across the window's end stays: it ends where the cut segment's next one starts)
                    if (!track.kept && last > track.clearFrom + 0.05) {
                        track.lastMid = -1;
                        sb.remove(track.clearFrom, last + 1);
                        removing = true;
                    }
                }
                if (removing) {
                    return false;
                }
            }
            for (var k = 0; k < this.tracks.length; k++) {
                if (!this.tracks[k].kept) {
                    resetParser(this.tracks[k].sb as SourceBuffer);
                    this.tracks[k].moved = false;
                }
            }
            audio.appendWindowEnd = w;
            // (the audio appended again from where its part ends: narrow)
            if (!this.tracks[1].kept && this.tracks[1].cut >= 0) {
                audio.appendWindowStart = this.tracks[1].cut;
            }
        } catch (e) {
            // No window: a plain seek, the tracks passing over what is still buffered where they stand
            this.window = 0;
            this.narrowing = false;
            this.landed = -1;
            this.tracks[1].windowCut = -1;
            // (the audio's cut: given up by the seek's own handling, which moves the track)
            if (this.tracks[1].cut > 0) {
                this.tracks[1].cut = 0;
            }
            try {
                audio.appendWindowEnd = Infinity;
            } catch (e2) {
                // (updating: before its next append)
                this.tracks[1].open = true;
            }
            // (a removal begun: the seek waits for it, as for any update; settle decides anew then)
            for (var u = 0; u < this.tracks.length; u++) {
                if ((this.tracks[u].sb as SourceBuffer).updating) {
                    return false;
                }
            }
        }
        return true;
    }

    /** A seek's window lifts once the picture moves where it landed (LIFT_S, by the TV's own clock: for LIFT_MS after
     * the seek's end the element's time is the browser's guess, running whether or not a frame shows), or nears the
     * window's end. A start's the same way from where it began to play: told the real length before its first frame
     * shows (the TV's comes ~0.35 s after 'playing'), the TV at times falls back to its slow start, the picture
     * standing a second more */
    private land(): void {
        var v = this.video;
        var seek = this.landed >= 0;
        // (a start's: not before it began to play, nor while a seek's window is being made in its place)
        if (!this.window || this.pending >= 0 || v.seeking || v.paused || !seek && (!this.played || this.narrowing)) {
            return;
        }
        var from = seek ? this.landed : this.playedFrom;
        var since = seek ? this.seekedAt : this.playedAt;
        if (timeOf(v) > from + LIFT_S && (!seek || since > 0) && Date.now() - since >= LIFT_MS || timeOf(v) > this.window - LIFT_END_S) {
            this.widen();
        }
    }

    /** The start's window lifted (the video plays, or a seek moves it): the real length again, loading past it */
    private widen(): void {
        if (!this.window) {
            return;
        }
        this.cutAt = this.window;
        this.window = 0;
        this.landed = -1;
        this.played = false;
        this.narrowing = false;
        // (not before a start's own seek on a kept pipeline: told after it, settle)
        if (!this.lengthDue) {
            setLengthSoon(this.pipe as Pipeline, this.length);
        }
        this.pumpAll();
    }

    private pumpAll(): void {
        for (var i = 0; i < this.tracks.length; i++) {
            this.pump(this.tracks[i]);
        }
    }

    hold(s: number): void {
        this.most = s;
        this.pumpAll();
    }

    private pump(track: Track): void {
        var sb = track.sb;
        if (this.stopped || this.held(track) || !sb || sb.updating || track.xhr || track.retryTimer) {
            return;
        }
        // (a request failing RETRIES times while paused, as the live engine's: its tries end where the buffer runs low,
        // which a pause never does; asked again at the first look once it plays)
        if (retriesRested(track, this.video)) {
            return;
        }
        // (a source closed, as after a media error, has let its buffers go: reading one throws)
        if (sourceClosed(this.pipe)) {
            return;
        }
        // The start's window lifted (widen): the segment it cut loaded again, its frames before the cut dropped (as a
        // switched audio track's first segment), if any of it went in
        if (track.windowCut >= 0 && !this.window) {
            var c = track.windowCut;
            track.windowCut = -1;
            sb.appendWindowEnd = Infinity;
            if (track.next > c || track.next === c && track.pos > track.segments[c].from) {
                // (the parser may be mid-segment: reset first, as for a switch)
                resetParser(sb);
                track.waiting = null;
                track.at(c);
                track.cut = this.cutAt;
                sb.appendWindowStart = this.cutAt;
            }
        }
        this.takeAfter(track, sb);
        // A format switch: remove the old format's data from the switch point, then load the new one from there
        // (not during a seek: seeked() applies it at the new place)
        var sw = track.switching;
        if (sw && this.pending < 0 && !this.video.seeking) {
            // Once: an audio frame across the cut stays (it ends where the new format's next one starts)
            var b = sb.buffered;
            if (!sw.removed && b.length && b.end(b.length - 1) > sw.from + 0.01) {
                sw.removed = true;
                track.lastMid = -1;
                sb.remove(sw.from, b.end(b.length - 1));
                return;
            }
            this.takeSwitch(track);
            track.at(sw.index);
            // The parser may be mid-segment of the old format: reset it before the new init
            resetParser(sb);
            if (sw.from > sw.segments[sw.index].start + 0.01) {
                track.cut = sw.from;
                sb.appendWindowStart = sw.from;
            }
        }
        if (track.waiting) {
            // Buffer full: trim what is behind first (nothing to trim: tried again as it is). Not with its segment half
            // appended: the segment is loaded again from its start instead (again), and trimmed between segments as any
            // (but in a seek, a window or a cut, whose append windows a reset of the parser would open)
            if (!track.full || !this.trim(track, true)) {
                // (paused, refused full, nothing removed since: not tried again until a removal, a jump or Play,
                // engine.ts fullRested)
                if (!fullRested(track, this.video)) {
                    this.append(track, track.waiting);
                }
                return;
            }
            if (track.half < 0 || this.video.seeking || this.pending >= 0 || this.window || track.cut >= 0 || track.windowCut >= 0) {
                this.trim(track);
                return;
            }
            if (this.again(track, sb)) {
                return;
            }
        }
        if (track.init) {
            var init = track.init;
            track.init = null;
            track.half = -1;
            track.scale = trackScale(new Uint8Array(init));
            // (a format's init: nothing put in before it is watched for the TV taking it out, gone)
            track.lastMid = -1;
            this.append(track, init);
            return;
        }
        // A switched audio track's first segment is in: append the rest whole
        if (track.cut >= 0 && (track.next >= track.segments.length || track.segments[track.next].start >= track.cut)) {
            track.cut = -1;
            sb.appendWindowStart = 0;
            // (a switch finished under a handover's hold: nothing more loaded)
            if (this.held(track)) {
                return;
            }
        }
        if (this.trim(track)) {
            return;
        }
        // A seek pending with metadata in: load nothing more at the old place (the tracks move once it runs), unless it
        // waits for the seek on its way to end (waitSeek), which needs what loads for it
        var waited = this.waits > 0;
        if (this.pending >= 0 && !waited && this.video.readyState >= 1) {
            return;
        }
        // The playhead, or the target of the start's seek (a start from a resume point, not from 0)
        var now = this.pending >= 0 && !waited ? this.pending : timeOf(this.video);
        var segments = track.segments;
        var skips = this.skipsAhead();
        // Between segments, on past media the player will skip (its jump lands in loaded media) and past segments the
        // buffer holds whole already (a jump back came up to the range it left ahead; not in a switch or a start's cut,
        // which append over what is there), in a seek's window up to its end (before a range it kept: the segment
        // across the window's end is there as far as the window lets it in), and up to the video's length (on webOS 1-2
        // the sound's last segment cut where the picture ends: engine.ts endStream, not fetched again after a jump
        // back)
        var b = sb.buffered;
        var inSeek = this.window > 0 && this.landed >= 0;
        var held = !track.switching && track.cut < 0 && (track.windowCut < 0 || inSeek);
        if (oldEngine() && track === this.tracks[0] && !this.window && !this.video.seeking) {
            this.regain(track, b, now);
        }
        while (track.next < segments.length && track.pos === segments[track.next].from) {
            var past = pastSkip(segments, track.next, skips, now);
            var at = segments[track.next];
            if (past !== track.next) {
                // (what is left out and in the buffer no more, from an earlier visit: not put in, for regain)
                for (var k = track.next; k < past; k++) {
                    track.sizes[k] = track.has(b, k) ? track.sizes[k] : 0;
                }
                track.at(past);
            } else if (held && bufferedEnd(b, at.start + 0.01, 0.001) >= Math.min(inSeek && this.window > at.start + 0.1 ? Math.min(at.end, this.window) : at.end, this.length) - 0.05) {
                track.at(track.next + 1);
            } else {
                break;
            }
        }
        if (track.next >= segments.length) {
            this.endIfDone();
            return;
        }
        // (a handover waits for a segment's end: offers. Not asked where it could not be made: a window up, a seek)
        if (this.offer && track === this.tracks[0] && track.pos === segments[track.next].from && !this.window && this.pending < 0) {
            if (!this.offering && this.offered !== track.next) {
                this.ask();
            }
            if (this.offering) {
                return;
            }
        }
        // (how far ahead its loading is: a hole at the playhead does not lift the byte limit)
        if (!roomAhead(aheadOf(b, now, skips), this.bytesAhead(track, now, skips), this.most || Math.max(AHEAD, readAhead()) * aheadPace(), track.timeNear(track.pos) - now, aheadMb(AHEAD_MB))) {
            return;
        }
        var segment = segments[track.next];
        // (webOS 1-2: more would push out what lies between the playing segment and this one)
        if (oldEngine() && track.next > track.pieceAt(now) + 1 &&
            oldLetsGo(track.from(now, b) + Math.min(track.chunk, segment.to - track.pos + 1), track !== this.tracks[0])) {
            return;
        }
        if (this.window && segment.start >= this.window) {
            return;
        }
        var to = Math.min(segment.to, track.pos + (track.fresh || this.short(track, now) ? pieceOf(track.chunk) : track.chunk) - 1);
        if (track.pos === segment.from) {
            track.over = bufferedEnd(b, segment.start + 0.01, 0.001) > segment.start + 0.05;
        }
        // (the request made while the pipeline opened, if this is it: early; a switch's first part, of this format, as
        // long as it is)
        var early = track.early;
        // (a landing asked for a seek that waits for the one on its way, waitSeek: kept for it while this track loads
        // on for the first)
        if (early && !early.part && this.waits > 0 && early.from !== track.pos) {
            early = null;
        } else {
            track.early = null;
        }
        var mine = !early || !early.part || early.part === track.format.url;
        if (early && early.part && mine && early.from === track.pos && early.to <= segment.to) {
            to = early.to;
        }
        if (early && (!mine || early.from !== track.pos || early.to !== to)) {
            early.req.xhr.abort();
            early = null;
        }
        var whole = track.pos === segment.from && to === segment.to;
        // (the piece begins its segment, or comes after part of it: again)
        var half = track.pos > segment.from ? track.next : -1;
        var self = this;
        var gen = track.gen;
        var urls = this.urls;
        var asked = early ? early.at : Date.now();
        // (its speed counts unless it is a switch's first part or shared the line with one)
        var timed = !(early && early.part) && !track.soon;
        var soons = track.soons;
        var req = early ? early.req : fetchBytes(track.format.url, track.pos, to, track.timeNear(track.pos));
        // (one asked ahead may have its answer already)
        var ahead = early;
        track.xhr = req.xhr;
        req.done.then(function (data) {
            // (nor once the source has closed, as after a media error: its buffers let go, the append's read of one
            // throws, as the update handler knows)
            if (track.gen !== gen || sourceClosed(self.pipe)) {
                return;
            }
            track.xhr = null;
            track.failures = 0;
            track.fresh = false;
            track.makes();
            if (track === self.tracks[0] && timed && track.soons === soons) {
                var ms = (ahead && ahead.came || Date.now()) - asked;
                self.loaded(data.byteLength, ms);
                if (data.byteLength >= SPEED_BYTES && ms > 0) {
                    self.speeds.push(data.byteLength * 8000 / ms);
                    if (self.speeds.length > SPEEDS) {
                        self.speeds.shift();
                    }
                }
            }
            if (to < segment.to) {
                track.pos = to + 1;
            } else {
                track.next++;
                track.pos = track.next < segments.length ? segments[track.next].from : 0;
            }
            var put = whole && track.cut > 0 ? framesFrom(new Uint8Array(data), track.cut, track.scale).buffer : data;
            track.half = half;
            // (nothing of it from the cut on: on to the next)
            if (put.byteLength) {
                // (a segment's last bytes: the segment is watched for the TV taking it out again, gone)
                self.append(track, put, to === segment.to ? segment : undefined);
            } else {
                self.pump(track);
            }
        }, function (e) {
            if (track.gen !== gen) {
                // Dropped for a seek or stop
                return;
            }
            track.xhr = null;
            if (e === 403) {
                // (where the refused bytes begin: a line refused past a point is refused there again, new URLs or not)
                self.refusedAt = track.timeNear(track.pos);
                self.refusedBy = urls;
                self.onFail('expired');
                return;
            }
            // No answer or no data: at once from the next network (both tracks go there)
            if (e === 'moved') {
                self.pump(track);
                return;
            }
            // While the buffer still plays, a short network drop is waited out
            var ahead = bufferedEnd(bufferedOf(self.video), timeOf(self.video)) - timeOf(self.video);
            var wait = failedWait(track, ahead);
            if (wait < 0) {
                self.onFail('network');
                return;
            }
            track.retryTimer = setTimeout(function () {
                track.retryTimer = 0;
                self.pump(track);
            }, wait) as unknown as number;
        });
    }

    /** The video has under FIRST_S buffered at now, where a start's or a seek's window begins: too little for the TV to
     * show the picture (a keyframe took the first request): what it asks next is small again, there the sooner */
    private short(track: Track, now: number): boolean {
        return track === this.tracks[0] && this.window > 0 && bufferedEnd((track.sb as SourceBuffer).buffered, now, 0.1) - now < FIRST_S;
    }

    /** The parts the player will skip, as loading goes past them (joined). With quick jumps each ends where the jump
     * past it lands (jump, engine.ts skipLanding): on the keyframe after its end, the video segment the part ends in
     * is not played, so not loaded; on its own end or the keyframe just before it, that segment is. Without them the
     * jump lands on the part's own end */
    private skipsAhead(): Skip[] {
        var skips = joinedSkips(this.skips());
        if (this.quick && this.tracks.length) {
            var starts = this.starts();
            var load = this.heavy();
            for (var k = 0; k < skips.length; k++) {
                var lands = skipLanding(starts, skips[k].end, load);
                if (lands > skips[k].end) {
                    skips[k].end = Math.max(skips[k].end, lands - KEYFRAME_IN);
                }
            }
        }
        return skips;
    }

    /** Bytes loaded (or asked for) ahead of the playhead at now, not counting the media of skips left out */
    private bytesAhead(track: Track, now: number, skips: Skip[]): number {
        var bytes = track.pos - track.byteAt(now);
        var segments = track.segments;
        if (!skips.length) {
            return bytes;
        }
        var b = (track.sb as SourceBuffer).buffered;
        for (var k = segmentAt(segments, now); k < track.next && k < segments.length; k++) {
            // (one loaded before the skip was known stays counted)
            if (pastSkip(segments, k, skips, now) !== k && bufferedEnd(b, segments[k].start) <= segments[k].start) {
                bytes -= segments[k].to - segments[k].from + 1;
            }
        }
        return bytes;
    }

    /** Trims data more than BEHIND_S or BEHIND_MB behind the playhead to half that, at a segment start (a keyframe;
     * engine.ts keptFrom). Not during a seek (but for one stuck on a full buffer), nor with a segment half
     * appended unless the buffer is full, nor on webOS 1-2 (room.ts oldKeeps): held alone is counted there. True when a
     * trim began (only: would begin, nothing removed) */
    private trim(track: Track, only?: boolean): boolean {
        var v = this.video;
        var b = (track.sb as SourceBuffer).buffered;
        var segments = track.segments;
        // The buffer full with the seek on its way, what it lands on refused: nothing would ever come to end the seek.
        // What lies behind where it goes (the video's time while seeking) is let go all the same (a removal during a
        // seek is what the TV may hang on; it hangs as it is)
        var stuck = track.full && v.seeking && this.pending < 0 && Date.now() - this.soughtAt >= FULL_SEEK_MS;
        if (!b.length || !stuck && (v.seeking || this.pending >= 0) || !track.full && track.next < segments.length && track.pos !== segments[track.next].from) {
            return false;
        }
        var now = timeOf(v);
        var start = b.start(0);
        var oldest = track.pieceAt(start);
        var playing = track.pieceAt(now);
        track.held = track.pos - segments[oldest].from;
        var i = oldEngine() ? oldest : keptFrom(PIECES, track, oldest, playing, now, start, segments[playing].from - segments[oldest].from, behindMb() * MB);
        // (never the segment the playhead is in: one longer than BEHIND_S, the oldest in the buffer, would go whole;
        // nor up to the oldest's own start, a sliver where the buffer begins just short of it)
        if (i <= oldest || segments[i].start <= start || segments[i].start > now) {
            return false;
        }
        if (only) {
            return true;
        }
        if (stuck) {
            note('dash full', (track === this.tracks[0] ? 'video' : 'audio') + '\'s buffer, the seek to ' + now.toFixed(2) + ' on its way: what lies behind it removed');
        }
        (track.sb as SourceBuffer).remove(start, segments[i].start);
        return true;
    }

    /** Moves the track to its pending switch's format (the caller sets the position) */
    private takeSwitch(track: Track): void {
        var sw = track.switching;
        if (!sw) {
            return;
        }
        track.switching = null;
        if (track.switchTo === sw.format.url) {
            track.switchTo = '';
        }
        this.drop(track);
        track.format = sw.format;
        track.topRate = Math.max(track.topRate, sw.format.bitrate);
        track.chunk = chunkOf(sw.format);
        track.segments = sw.segments;
        track.init = sw.init;
        track.started = 0;
    }

    /** Engine.wait: none of its requests while the line is down */
    wait(on: boolean, ask?: boolean): void {
        this.lineWait = on;
        this.settling = false;
        if (on) {
            this.letGo();
        } else if (ask !== false) {
            for (var i = 0; i < this.tracks.length; i++) {
                this.pump(this.tracks[i]);
            }
        }
    }

    /** Engine.letGo: what every track has in flight, and asked ahead, dropped (the next pump asks from where it is) */
    letGo(): void {
        for (var i = 0; i < this.tracks.length; i++) {
            this.drop(this.tracks[i]);
            this.unask(this.tracks[i]);
        }
    }

    /** Its buffer full with a segment half appended, a trim due: the piece refused is let go and the segment loaded
     * again from its start, its part in the buffer removed first where it begins LET_GO_S or more after the playhead
     * (else appended over: in sabr-engine.ts the TV then played on from the next keyframe, the rest of that segment
     * never shown; not measured for this engine). A trim with the segment half appended would make the TV's Media
     * Source drop the rest of it (the header): the video stood 20 s at that hole on the TV (2026-12-08, a guest's 4K
     * start as its room was learned). True when a removal began (pump comes again at its end) */
    private again(track: Track, sb: SourceBuffer): boolean {
        var i = track.half;
        // (the same segment again in a row: its earlier part asked each time; told, should a TV do it)
        var twice = i === track.lastAgain;
        track.half = -1;
        track.lastAgain = i;
        track.waiting = null;
        track.full = false;
        // (the parser between segments again, before anything is removed: a removal with it in the middle of one is
        // what drops the rest)
        resetParser(sb);
        track.at(i);
        var start = track.segments[i].start;
        var b = sb.buffered;
        var end = Math.min(bufferedEnd(b, start + 0.01, 0.001), track.segments[i].end);
        var ahead = start - timeOf(this.video) >= LET_GO_S && end > start + 0.01;
        note('dash full', (track === this.tracks[0] ? 'video' : 'audio') + '\'s buffer with segment ' + i + ' half appended (' +
            ranges(b) + '): loaded again from ' + start.toFixed(2) + (ahead ? ', its part removed' : ', over its part') +
            (twice ? ' (the second time in a row for it)' : ''));
        if (!ahead) {
            return false;
        }
        sb.remove(start, end);
        return true;
    }

    /** Drops whatever the track has in flight (on a seek or stop) */
    private drop(track: Track): void {
        track.gen++;
        track.waiting = null;
        track.full = false;
        track.half = -1;
        track.lastAgain = -1;
        track.lastMid = -1;
        track.retryNow();
        if (track.xhr) {
            track.xhr.abort();
            track.xhr = null;
        }
    }

    /** data into track's buffer; ends: the segment whose last bytes it is */
    private append(track: Track, data: ArrayBuffer, ends?: Segment): void {
        var sb = track.sb as SourceBuffer;
        if (sb.updating) {
            track.waiting = data;
            return;
        }
        var video = track === this.tracks[0];
        if (video && track.lastMid >= 0 && this.gone(track, sb)) {
            return;
        }
        try {
            if (track.open) {
                track.open = false;
                sb.appendWindowEnd = Infinity;
            }
            if (track.traced < TRACE_APPENDS) {
                track.traced++;
                track.tracing = true;
                note('append', (this.tracks.indexOf(track) ? 'audio' : 'video') + ' #' + track.traced + ': segment ' + track.next + ' byte ' +
                    track.pos + ', ' + data.byteLength + ' B, window ' + sb.appendWindowStart.toFixed(3) + '-' +
                    (sb.appendWindowEnd === Infinity ? 'open' : sb.appendWindowEnd.toFixed(3)) + ', had ' + ranges(sb.buffered, 3));
            }
            var taken = video && memoryTried.mb && triedAppend(sb, track.format);
            if (!taken) {
                sb.appendBuffer(data);
            }
            track.waiting = null;
            track.full = false;
            if (video && ends) {
                track.lastMid = (Math.max(ends.start, sb.appendWindowStart) + Math.min(ends.end, sb.appendWindowEnd)) / 2;
            }
        } catch (e) {
            // (no append under way to write after)
            track.tracing = false;
            // Buffer full: retried on the next tick, once there is more behind to trim
            if (refused(this, this.pipe, track, e as Error, video, data.byteLength, this.onFail)) {
                track.fullRests = this.video.paused;
                track.waiting = data;
            }
        }
    }

    /** webOS 1-2, which lets go of what it has no room for without a word, the newest segment kept (room.ts): the video's
     * track loads again from the first one it put in that is gone from b, its buffer, between the playhead (now) and
     * where it loads. The room this showed is learned, but not where more was put in than it is given (a request under
     * way at a jump back adds to what lay there). Once while a segment plays: what is put in again may push out another */
    private regain(track: Track, b: TimeRanges, now: number): void {
        var playing = track.pieceAt(now);
        var put = 0;
        var lost = -1;
        for (var i = playing; i < track.next; i++) {
            put += track.sizes[i] || 0;
            lost = lost < 0 && i > playing && track.sizes[i] && !track.has(b, i) ? i : lost;
        }
        if (lost < 0 || track.lostIn === playing) {
            return;
        }
        track.lostIn = playing;
        roomGone(track.sb as SourceBuffer, track.segments[lost].start, oldLetsGo(put, false) ? 0 : track.from(now, b) / MB, 'loaded again from there');
        resetParser(track.sb as SourceBuffer);
        this.drop(track);
        track.at(lost);
    }

    /** The video's last segment put in whole found gone from its buffer ahead of the playhead (its middle: not a frame's
     * offset at a range's start): the TV made room by itself and the picture would stand where it is gone, the engine
     * loading on past it. What the buffer holds then is the TV's room (room.ts), and the track loads again from that
     * segment on (the bytes in hand come after it). One buffered read per append while that segment is ahead */
    private gone(track: Track, sb: SourceBuffer): boolean {
        var at = track.lastMid;
        var t = timeOf(this.video);
        // (webOS 1-2: regain sees to it)
        if (oldEngine() || at <= t + 1 || this.video.seeking || this.window) {
            return false;
        }
        var b = sb.buffered;
        if (bufferedEnd(b, at) > at) {
            return false;
        }
        // (a TV makes room from the far end, often several segments at once: loaded again from where the playhead's
        // own range ends, so no hole is left before the segment found gone)
        var from = bufferedEnd(b, t);
        roomGone(sb, at, this.heldMb(), 'loaded again from ' + from.toFixed(2));
        // (its parser may be in the middle of the segment loading, its next piece in hand)
        resetParser(sb);
        this.drop(track);
        track.at(segmentAt(track.segments, from));
        this.pump(track);
        return true;
    }

    /** Engine.heldMb: the megabytes the video's buffer holds (as at its last segment's start where the buffer can no
     * longer be read) */
    heldMb(): number {
        var track = this.tracks[0];
        return track && track.sb ? Math.max(bufferedMb(track.sb, track.topRate), track.held / MB) : 0;
    }

    private seeked(): void {
        if (sourceClosed(this.pipe)) {
            return;
        }
        var t = timeOf(this.video);
        // (a seek's window up: the landing is where this seek goes, also a hop's or a nudge's)
        if (this.landed >= 0) {
            this.landed = t;
        }
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            // A pending format switch: load the new format from the new place (position set below)
            if (track.switching) {
                this.takeSwitch(track);
                track.next = -1;
            }
            var sb = track.sb;
            track.lostIn = -1;
            if (!sb) {
                continue;
            }
            // Continue from the segment at the end of what is buffered at the new time (a segment already in flight
            // there is kept, as is one loaded but still appending: not in buffered yet), asked for now
            var end = bufferedEnd(sb.buffered, t, 0.04);
            var next = segmentAt(track.segments, end);
            // (the audio a seek's window set to go on from where its part ends, narrow: that segment, however little of
            // it is missing)
            if (this.window && track.cut >= 0 && track.resume >= 0 && track.resume === track.next && Math.abs(end - track.cut) < 0.06) {
                next = track.next;
            }
            // Still appending (or waiting to): the segment the last answer since a move completed (the track is at the
            // next one's start), right after what is buffered at t, or the one at t itself (nothing of it in yet: a
            // start's or a jump's first answer, come before its seek: else it was asked for twice)
            var appending = (sb.updating || !!track.waiting) && !track.fresh && next === track.next - 1 &&
                track.pos === (track.next < track.segments.length ? track.segments[track.next].from : 0);
            // During the start's window, loaded up to it is all there is to load
            var loaded = this.window > 0 && end >= this.window - 0.05;
            // (one moved for a window that never came to its reset is taken up afresh where it stands: nothing of it
            // is on its way)
            if (track.next < 0 || track.moved || next !== track.next && !appending && !loaded) {
                // A switched audio track's cut (or the window's) no longer applies: the append window resets once
                // nothing is appending (a request kept for the cut segment keeps it: its answer is cut as before)
                if (track.cut > 0) {
                    track.cut = 0;
                }
                this.drop(track);
                // The parser may be mid-segment: reset it, as the new segment starts afresh (the window's cut again)
                resetParser(sb);
                track.moved = false;
                if (this.window && track.windowCut >= 0) {
                    // (a seek's window: where it ends for the audio, audioEnd; a start's: at the window)
                    sb.appendWindowEnd = this.landed >= 0 ? this.audioEnd(this.window) : this.window;
                } else if (track.windowCut >= 0) {
                    // The cut of a window no longer up (lifted by a seek that got none of its own, its cut segment not
                    // loaded again yet): given up, else the next pump took the track back there
                    track.windowCut = -1;
                    track.open = true;
                }
                track.at(next);
            }
            this.pump(track);
        }
    }

    /** Engine.formatAt */
    formatAt(t: number): Format | null {
        var track = this.tracks[0];
        return track && track.made[segmentAt(track.segments, t)] || null;
    }

    /** Engine.aheadIn */
    aheadIn(b: TimeRanges, t: number): number {
        return aheadOf(b, t, this.skipsAhead());
    }

    /** Engine.allIn: every track's segments all appended, none on its way or waiting */
    allIn(): boolean {
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            if (track.next < track.segments.length || track.xhr || track.waiting) {
                return false;
            }
        }
        return this.tracks.length > 0;
    }

    /** Ends the stream once all segments of all tracks are appended (on webOS 1-2 both ending together first, the
     * length then theirs: engine.ts endStream; the cut a lowered length makes comes back here at its updateend) */
    private endIfDone(): void {
        if (this.allIn()) {
            this.length = endStream(this.pipe, this.tracks, this.length);
        }
    }
}

/** Where a start's window ends: the end of the last video segment ending within it (a video segment cut would lose its
 * frames after the cut until the next keyframe; 0: none: a video ending near there anyway, or a first segment longer
 * than the window) */
function windowEnd(video: Segment[], startAt: number, length: number): number {
    var until = windowFrom(startAt, length);
    var end = 0;
    for (var i = Math.max(0, segmentAt(video, startAt)); i < video.length && video[i].end <= until; i++) {
        end = video[i].end;
    }
    return end;
}
