// A SABR answer read as it comes, off the page's thread. Chrome 38's XMLHttpRequest has no streamed binary: an answer
// is read while it comes only as text (x-user-defined keeps each byte), and turning that text into bytes on the page
// held its thread for 2-3 s of a 4K start (each read costs as much as all the text so far, ~15 ms a megabyte on the
// TV, and ~33 ms a megabyte read for the first time), the appends and the picture with it. Here a worker does the
// request and the reading and hands the bytes over as they come (transferred, not copied). The workers are made in
// youtube.com's page (a worker of the app's own page is refused by the video servers: no cross-origin right, as the
// page has; seen on the TV), from a script of ours as a blob there. One request at a time each, and two of them kept
// at hand (POOL): a request cut short (a jump, the next video) may leave its worker turning megabytes of text into
// bytes, and the next request must not wait behind that (seen on the TV with one worker for all: its first bytes
// 2.5 s late), nor for a new worker to start (a jump's second request, 0.1-0.25 s). A worker is used again once its
// request is over: at its end, or when it has said it let a cut one go (within FREE_MS, else it is ended).
// What the engine gets is shaped as the XMLHttpRequest it would use (the events and fields it reads), with take() for
// the bytes that came since the last one.
// An answer taken whole (one asked with enough loaded ahead: streamRequest's whole) is read there too, as bytes once
// all of it has come, and its segments' media joined there (JOINED_HEAD): on the page its reading, its copy and the
// joins held the thread
// 50 ms an answer in 1080p and 60 ms of the 85-145 ms one took in 4K (the append's own copy the rest), every few
// seconds while a video played (seen on the TV, 2026-12-09).

import { oldEngine } from '../core/platform.js';
import { JOINED_HEAD, MEDIA, MEDIA_END, MEDIA_HEADER } from './sabr.js';

/** How the worker reads: whatever comes until `early` bytes are in (a resume start waits for a segment's header
 * there), then once a quarter, a half and all of `first` are in (a start's first piece: turned into bytes while the
 * rest of it comes), then each time as much again, `most` at most */
export interface StreamReads {
    early: number;
    first: number;
    most: number;
}

/** The request as the engine uses it: an XMLHttpRequest's events and fields, and take() */
export interface StreamRequest {
    status: number;
    timeout: number;
    reads: StreamReads;
    /** (a test on a TV) Its worker is used again whatever it read (FRESH_BYTES) */
    keep: boolean;
    onprogress: ((e: { loaded: number }) => void) | null;
    onload: (() => void) | null;
    onerror: (() => void) | null;
    ontimeout: (() => void) | null;
    open(method: string, url: string): void;
    overrideMimeType(type: string): void;
    send(body: Uint8Array): void;
    abort(): void;
    addEventListener(type: string, listener: () => void): void;
    /** The bytes that came since the last take, in order */
    take(): Uint8Array[];
    /** The answer is to be read once this many bytes of it are in (where a start's first piece or the segment coming
     * in is whole), whatever the worker's own steps */
    readAt(bytes: number): void;
    /** How long after the worker sent the request its first bytes came (ms; -1: none yet), for the play log; and how
     * long after the page handed the request to the worker they reached the page */
    first: number;
    firstPage: number;
}

/** Workers kept at hand: one for a request, one for the request that takes its place before it has let go */
var POOL = 2;

/** A worker missing from those at hand is made this long after one was taken (ms): off that request's own moment */
var SPARE_MS = 1500;

/** A worker whose request was cut short is used again if it says within this long that it let it go (ms); else it is
 * busy with what it read, and ended */
var FREE_MS = 200;

/** A worker whose request brought this many bytes or more is spent: what it read stays in its memory as text, and
 * copies of it (each twice the bytes), until it next has work to do; ended, the memory is free at once (the TV's free
 * memory at the median 495 MB against 397 MB, 170 s of a 4K60 video with 14 jumps). It serves on, as any, until the
 * workers have had no request for QUIET_MS; then one is made in its place, and once that is ready (renew: its warm
 * request over) the spent ones are ended. Not at a request's end: a jump's requests follow one another within a
 * moment (its landing's, then the next keyframe's, and an answer may be on its way by a worker when the jump comes),
 * and a spent one ended there, or one made in its place there, had the second of them 0.1 to 0.6 s late with its
 * first bytes (a worker made holds the page's thread about 40 ms, and its start takes the TV's processor) */
var FRESH_BYTES = 4 * 1024 * 1024;
var QUIET_MS = 4000;

/** A worker's first request is slow (seen on the TV, 2026-12-05: a jump's first answer by a worker that had never run
 * one reached the page about 0.1 s later, and the jump landed 0.15 s later: 1.03 s against 0.88 s at the median of 7).
 * So a worker is given one as it is made that goes nowhere (warm): its own script read back (the blob it was made
 * from, the page's own: nothing is sent), the path a real one takes, its looks and its end; a real request that comes
 * meanwhile takes its place, and what the warm one tells is no request's (its number). Not a made-up address: this
 * browser notes a refused one in the console. It may take this long (ms) */
var WARM_MS = 2000;

/** A lull this long in an answer's coming has the worker hand over what it has (ms): an answer the server holds open
 * after a small segment would else wait for bytes that do not come */
var LULL_MS = 250;

/** The worker looks at what has come this often while its request runs (ms): the browser tells of an answer's
 * progress only every 50 ms, and its first telling comes before any text is there (the headers then came a tenth of a
 * second late) */
var LOOK_MS = 10;

/** Once the first piece is read, the answer is looked at this often (ms): its next reads are megabytes apart, and the
 * page says at once where a segment is whole (readAt) */
var CALM_MS = 50;

/** A progress with no bytes is told to the page at most this often (ms): the page watches it for a stall, over
 * seconds; the bytes' own messages tell of progress too */
var PROGRESS_MS = 250;

/** The worker's script: one request at a time (n: its number, told back with all that is said of it), its text
 * looked at every LOOK_MS and read when due (its own steps, or where the page says a piece is whole: readAt; or after
 * a lull), the new bytes posted (transferred); every progress told (the page watches for a stall), the end with the
 * status, a failure as 'error' or 'timeout'; a request cut short (abort) is let go and said free. A request marked
 * warm reads the address back and sends nothing (WARM_MS). The text's chars
 * become bytes in a function of its own, four at a time: a loop inside the handler ran six times slower on the TV
 * (the browser compiles only plain functions for speed); run a few times at the worker's start, so that it is
 * compiled before the first answer. A request marked whole is read as bytes at its end, its parts split (split): the
 * parts between segments' media handed over as they are, in runs, and each segment's media joined into one part
 * (joined) where its end part comes (one still open at the answer's end: after its parts), each in a buffer of its
 * own, all transferred in order, as the page's reader (api/sabr.ts SabrReader) reads them; its numbers read as there
 * (num). A header that comes for a segment still open (its id the header's first field, absent for 0), its end not
 * come, has that one's media joined where it comes: the reader then drops it for the new one, as it does reading
 * the answer itself. Should the joins fail (no memory for them), the answer goes as it came, read on the page as
 * before. The answer's own buffer goes along with them, unread: given up there, its megabytes are free at once, not
 * at the worker's next collection (one that cannot go: the parts alone). */
var SCRIPT = [
    'function len(f) { return f < 128 ? 1 : f < 192 ? 2 : f < 224 ? 3 : f < 240 ? 4 : 5; }',
    'function num(b, o, k) {',
    '  var f = b[o];',
    '  return k === 1 ? f : k === 2 ? (f & 63) + b[o + 1] * 64 : k === 3 ? (f & 31) + b[o + 1] * 32 + b[o + 2] * 8192 :',
    '    k === 4 ? (f & 15) + b[o + 1] * 16 + b[o + 2] * 4096 + b[o + 3] * 1048576 : b[o + 1] + b[o + 2] * 256 + b[o + 3] * 65536 + b[o + 4] * 16777216;',
    '}',
    'function joined(b, id, seg) {',
    '  var m = new Uint8Array(' + JOINED_HEAD + ' + seg.size), p = seg.parts, l = seg.size + 1, at = ' + JOINED_HEAD + ', i;',
    '  m[0] = ' + MEDIA + '; m[1] = 0xf0; m[2] = l & 255; m[3] = (l >> 8) & 255; m[4] = (l >> 16) & 255; m[5] = (l >>> 24) & 255; m[6] = id;',
    '  for (i = 0; i < p.length; i += 2) { m.set(b.subarray(p[i], p[i + 1]), at); at += p[i + 1] - p[i]; }',
    '  return m.buffer;',
    '}',
    'function split(buf) {',
    '  var b = new Uint8Array(buf), n = b.length, i = 0, run = 0, out = [], open = {}, k, t, j, l, s, e, id, seg;',
    '  while (i < n) {',
    '    k = len(b[i]);',
    '    if (i + k >= n) { break; }',
    '    t = num(b, i, k); j = i + k; k = len(b[j]);',
    '    if (j + k > n) { break; }',
    '    l = num(b, j, k); s = j + k; e = s + l;',
    '    if (e > n) { break; }',
    '    if (t === ' + MEDIA + ' && l > 0) {',
    '      if (i > run) { out.push(buf.slice(run, i)); }',
    '      id = b[s]; seg = open[id] || (open[id] = { parts: [], size: 0 }); seg.parts.push(s + 1, e); seg.size += e - s - 1; run = e;',
    '    } else {',
    '      id = t === ' + MEDIA_END + ' && l > 0 ? b[s] : t === ' + MEDIA_HEADER + ' ? (l > 1 && b[s] === 8 ? b[s + 1] : 0) : -1;',
    '      if (id >= 0 && open[id]) {',
    '        if (i > run) { out.push(buf.slice(run, i)); }',
    '        out.push(joined(b, id, open[id])); delete open[id]; run = i;',
    '      }',
    '    }',
    '    i = e;',
    '  }',
    '  for (id in open) { out.push(joined(b, +id, open[id])); }',
    '  if (n > run) { out.push(buf.slice(run, n)); }',
    '  return out;',
    '}',
    'function bytes(s, from, to) {',
    '  var n = to - from, b = new Uint8Array(n), i = 0, m = n - 3;',
    '  for (; i < m; i += 4) { b[i] = s.charCodeAt(from + i); b[i + 1] = s.charCodeAt(from + i + 1); b[i + 2] = s.charCodeAt(from + i + 2); b[i + 3] = s.charCodeAt(from + i + 3); }',
    '  for (; i < n; i++) { b[i] = s.charCodeAt(from + i); }',
    '  return b;',
    '}',
    '(function () { var w = "", i; for (i = 0; i < 16384; i++) { w += String.fromCharCode(0xf700 + (i & 255)); } for (i = 0; i < 6; i++) { bytes(w, 0, w.length); } })();',
    'var s = null;',
    'function over() { clearInterval(s.timer); s = null; }',
    'function drop() { var x = s.x; over(); x.onprogress = x.onload = x.onerror = x.ontimeout = null; try { x.abort(); } catch (e) {} }',
    'onmessage = function (e) {',
    '  var m = e.data;',
    '  if (m.readAt !== undefined) {',
    '    if (s && s.n === m.n) { s.hint = m.readAt; s.look(false); }',
    '    return;',
    '  }',
    '  if (m.abort !== undefined) {',
    '    if (s && s.n === m.abort) { drop(); }',
    '    postMessage({ n: m.abort, free: true });',
    '    return;',
    '  }',
    '  if (s) { drop(); }',
    '  var x = new XMLHttpRequest();',
    '  var n = m.n;',
    '  var mine = s = { n: n, x: x, read: 0, due: 0, hint: 0, seen: 0, grew: 0, timer: 0, look: null, sent: Date.now(), told: 0, calm: false };',
    '  var ok = function () { return x.status >= 200 && x.status < 300; };',
    '  mine.look = function (all) {',
    '    var got = x.responseText, to = got.length, now = Date.now();',
    '    if (to !== mine.seen) { mine.seen = to; mine.grew = now; }',
    '    if (to > mine.read && (all || to >= mine.due || mine.hint > mine.read && to >= mine.hint || now - mine.grew >= ' + LULL_MS + ')) {',
    '      var b = bytes(got, mine.read, to);',
    '      mine.read = to;',
    '      mine.due = to < m.early ? 0 : to < m.first ? Math.min(m.first, Math.max(2 * to, m.first >> 2)) : to + Math.min(m.most, to);',
    '      mine.told = now;',
    '      postMessage({ n: n, status: x.status, bytes: b.buffer, loaded: to, after: now - mine.sent }, [b.buffer]);',
    '    }',
    '  };',
    // (a warm request an engine refuses outright, its address a blob's: over, as one that failed; uncaught, the
    // error would reach the request that has taken the worker meanwhile, and fail it)
    '  if (m.warm) { try { x.open("GET", m.url, true); } catch (e) { over(); postMessage({ n: n, failed: "error" }); return; } } else { x.open("POST", m.url, true); }',
    '  if (m.whole) { x.responseType = "arraybuffer"; } else { x.overrideMimeType("text/plain; charset=x-user-defined"); }',
    '  x.timeout = m.timeout;',
    '  x.onprogress = function (p) { var now = Date.now(); if (s === mine && now - mine.told >= ' + PROGRESS_MS + ') { mine.told = now; postMessage({ n: n, status: x.status, loaded: p.loaded }); } };',
    '  x.onload = function () {',
    '    if (s !== mine) { return; }',
    // (a whole answer: its parts and its end in one message, one task of the page's)
    '    if (ok() && m.whole) {',
    '      var got = x.response || new ArrayBuffer(0), parts;',
    '      try { parts = split(got); } catch (e) { parts = [got]; }',
    '      var all = { n: n, status: x.status, parts: parts, loaded: got.byteLength, after: Date.now() - mine.sent, done: true };',
    '      over();',
    '      try { postMessage(all, parts[0] === got ? parts : [got].concat(parts)); } catch (e) { postMessage(all, parts); }',
    '      return;',
    '    }',
    '    if (ok()) { mine.look(true); }',
    '    over();',
    '    postMessage({ n: n, status: x.status, done: true });',
    '  };',
    '  x.onerror = function () { if (s === mine) { over(); postMessage({ n: n, failed: "error" }); } };',
    '  x.ontimeout = function () { if (s === mine) { over(); postMessage({ n: n, failed: "timeout" }); } };',
    '  var tick = function () { if (s === mine && x.readyState >= 3 && ok()) { mine.look(false); if (!mine.calm && mine.read >= m.first) { mine.calm = true; clearInterval(mine.timer); mine.timer = setInterval(tick, ' + CALM_MS + '); } } };',
    '  if (!m.whole) { mine.timer = setInterval(tick, ' + LOOK_MS + '); }',
    // (a view: an ArrayBuffer itself is deprecated there, a warning in webOS 2's log)
    '  if (m.warm) { try { x.send(null); } catch (e) { if (s === mine) { over(); } postMessage({ n: n, failed: "error" }); } } else { x.send(new Uint8Array(m.body)); }',
    '};'
].join('\n');

interface Reply {
    n: number;
    status?: number;
    bytes?: ArrayBuffer;
    /** (whole) The answer's parts, at its end */
    parts?: ArrayBuffer[];
    loaded?: number;
    /** (with bytes) ms since the worker sent the request */
    after?: number;
    done?: boolean;
    failed?: string;
    free?: boolean;
}

/** The workers of a page: how one is made there, those at hand, how many are out with a request (or with a cut one
 * they have not let go yet), and whether one is being made in a spent one's place (renew) */
interface Workers {
    page: Window;
    idle: Worker[];
    out: number;
    /** Of those out, the ones read as they come (not whole): the quiet a spent one is renewed in is theirs (later) */
    reading: number;
    renewing: boolean;
    /** The timer that looks whether the workers have been quiet (0: none), and when a request read as it comes last
     * took one (ms) */
    quiet: number;
    last: number;
    make(): Worker;
}

/** A worker, spent once a request of its brought megabytes (FRESH_BYTES) */
interface Spent extends Worker {
    spent?: boolean;
}

/** Those at hand that are not spent */
function unspent(mine: Workers): number {
    var n = 0;
    for (var i = 0; i < mine.idle.length; i++) {
        n += (mine.idle[i] as Spent).spent ? 0 : 1;
    }
    return n;
}

/** The last one at hand that is not spent, taken from those at hand; null: none */
function unspentAtHand(mine: Workers): Worker | null {
    for (var i = mine.idle.length - 1; i >= 0; i--) {
        if (!(mine.idle[i] as Spent).spent) {
            return mine.idle.splice(i, 1)[0];
        }
    }
    return null;
}

var made: Workers | null = null;
/** take() with nothing new (not changed by its callers) */
var NONE: Uint8Array[] = [];
/** Making one failed (the page refused the blob, or has no workers): not tried again in this run. Never on webOS TV
 * 1.x-2.x's old engine: a worker made there from a blob asks with the app's own origin (file://), not the page's, and
 * the video servers refuse it */
var none = oldEngine();
var requests = 0;

/** A worker's end */
function end(worker: Worker): void {
    worker.onmessage = null;
    worker.onerror = null;
    try {
        worker.terminate();
    } catch (e) {
        // (its page gone with it)
    }
}

class Request implements StreamRequest {
    status = 0;
    timeout = 0;
    reads: StreamReads = { early: 0, first: 0, most: 0 };
    keep = false;
    onprogress: ((e: { loaded: number }) => void) | null = null;
    onload: (() => void) | null = null;
    onerror: (() => void) | null = null;
    ontimeout: (() => void) | null = null;
    first = -1;
    firstPage = -1;
    private sentAt = 0;
    private n = ++requests;
    private url = '';
    private chunks: Uint8Array[] = [];
    private listeners: { [type: string]: (() => void)[] } = {};
    private over = false;
    private hint = -1;
    /** The bytes it brought so far */
    private got = 0;
    /** Cut short, its worker not yet heard to have let it go: the timer that ends that worker */
    private freeing = 0;

    constructor(private worker: Worker, private from: Workers, private whole: boolean) {
        var self = this;
        worker.onmessage = function (e: MessageEvent) { self.told(e.data as Reply); };
        worker.onerror = function () { self.lost(); };
    }

    open(_method: string, url: string): void {
        this.url = url;
    }

    overrideMimeType(): void {
        return undefined;
    }

    send(body: Uint8Array): void {
        this.sentAt = Date.now();
        // (the body's bytes are the worker's from here, a request built anew for each ask: its own buffer, of its length)
        this.worker.postMessage({ n: this.n, url: this.url, body: body.buffer, timeout: this.timeout, early: this.reads.early, first: this.reads.first, most: this.reads.most,
            whole: this.whole }, [body.buffer]);
    }

    abort(): void {
        if (this.over) {
            return;
        }
        this.over = true;
        this.tell('loadend');
        // Its worker again once it says it let the request go; one busy with megabytes of it is ended instead
        var self = this;
        this.freeing = setTimeout(function () {
            self.freeing = 0;
            self.gone();
        }, FREE_MS) as unknown as number;
        this.worker.postMessage({ abort: this.n });
    }

    addEventListener(type: string, listener: () => void): void {
        (this.listeners[type] = this.listeners[type] || []).push(listener);
    }

    take(): Uint8Array[] {
        var chunks = this.chunks;
        if (!chunks.length) {
            return NONE;
        }
        this.chunks = [];
        return chunks;
    }

    readAt(bytes: number): void {
        if (!this.over && bytes !== this.hint) {
            this.hint = bytes;
            this.worker.postMessage({ n: this.n, readAt: bytes });
        }
    }

    /** A message of the worker's about this request */
    told(m: Reply): void {
        if (m.n !== this.n) {
            return;
        }
        if (m.free) {
            if (this.freeing) {
                clearTimeout(this.freeing);
                this.freeing = 0;
                this.back();
            }
            return;
        }
        if (this.over) {
            return;
        }
        this.status = m.status || this.status;
        // (a whole answer's parts: not counted for FRESH_BYTES, nothing of them kept in the worker as text)
        for (var i = 0; m.parts && i < m.parts.length; i++) {
            this.chunks.push(new Uint8Array(m.parts[i]));
        }
        if (m.bytes) {
            this.got += m.bytes.byteLength;
            this.chunks.push(new Uint8Array(m.bytes));
        }
        if (m.bytes || m.parts) {
            if (this.first < 0) {
                this.first = m.after || 0;
                this.firstPage = Date.now() - this.sentAt;
            }
        }
        if (m.failed) {
            this.done();
            var failed = m.failed === 'timeout' ? this.ontimeout : this.onerror;
            if (failed) {
                failed();
            }
            return;
        }
        this.tell('progress');
        if (this.onprogress && !m.done) {
            this.onprogress({ loaded: m.loaded || 0 });
        }
        if (m.done) {
            this.done();
            this.tell('load');
            if (this.onload) {
                this.onload();
            }
        }
    }

    /** The worker is gone: as a request that failed */
    lost(): void {
        clearTimeout(this.freeing);
        this.freeing = 0;
        var was = this.over;
        this.over = true;
        this.gone();
        if (!was) {
            this.tell('loadend');
            if (this.onerror) {
                this.onerror();
            }
        }
    }

    /** Over at the worker's own word (its end, a failure): the worker is free for the next request */
    private done(): void {
        this.over = true;
        this.back();
        this.tell('loadend');
    }

    /** Its worker back among those at hand (one more than are kept: ended). One that read megabytes is spent
     * (FRESH_BYTES): replaced once the workers are quiet (later) */
    private back(): void {
        var from = this.from;
        var worker = this.worker as Spent;
        from.out--;
        from.reading -= this.whole ? 0 : 1;
        worker.spent = worker.spent || this.got >= FRESH_BYTES && !this.keep;
        if (made === from && from.idle.length < POOL) {
            worker.onmessage = null;
            worker.onerror = null;
            from.idle.push(worker);
        } else {
            end(worker);
        }
        later(from);
    }

    /** Its worker ended (busy with a cut request, or failed) */
    private gone(): void {
        this.from.out--;
        this.from.reading -= this.whole ? 0 : 1;
        end(this.worker);
        spare(this.from);
        later(this.from);
    }

    private tell(type: string): void {
        var all = this.listeners[type];
        for (var i = 0; all && i < all.length; i++) {
            all[i]();
        }
    }
}

/** The workers missing from those kept at hand are made SPARE_MS on: off a request's own moment (taken after those
 * that have run a request: the next one pops the last) */
function spare(mine: Workers): void {
    if (made !== mine) {
        return;
    }
    setTimeout(function () {
        try {
            while (made === mine && mine.idle.length + mine.out < POOL) {
                mine.idle.unshift(mine.make());
            }
        } catch (e) {
            // (made when asked for, or not at all: the page reads then)
        }
    }, SPARE_MS);
}

/** Once the workers have had no request read as it comes for QUIET_MS, with none out and a spent one at hand: one is
 * made in its place (renew). Looked at QUIET_MS after a request's end (one timer; with a request out its end looks
 * again). Those taken whole are not waited for: they come every few seconds while a video plays, and the spent one's
 * megabytes of text stayed then (seen on the TV, 2026-12-09: 150 MB more in the first 25 s of a 4K video) */
function later(mine: Workers): void {
    if (mine.quiet || made !== mine || unspent(mine) === mine.idle.length) {
        return;
    }
    mine.quiet = setTimeout(function () {
        mine.quiet = 0;
        if (made !== mine || mine.reading > 0) {
            return;
        }
        if (Date.now() - mine.last < QUIET_MS) {
            later(mine);
        } else {
            renew(mine);
        }
    }, QUIET_MS) as unknown as number;
}

/** A worker made in a spent one's place (one at a time). Once it is ready, its warm request over (or WARM_MS and a
 * little on), it is at hand, and the spent ones at hand then are ended; one out with a request then is replaced
 * once the workers are quiet again (back) */
function renew(mine: Workers): void {
    if (mine.renewing || made !== mine) {
        return;
    }
    var fresh: Worker;
    try {
        fresh = mine.make();
    } catch (e) {
        // (none to be had now: the spent one serves on)
        return;
    }
    mine.renewing = true;
    var ready = function (): void {
        if (!fresh.onmessage) {
            return;
        }
        clearTimeout(timer);
        fresh.onmessage = null;
        fresh.onerror = null;
        mine.renewing = false;
        if (made !== mine) {
            end(fresh);
            return;
        }
        mine.idle = mine.idle.filter(function (w) {
            if ((w as Spent).spent) {
                end(w);
                return false;
            }
            return true;
        });
        if (mine.idle.length < POOL) {
            // (taken after those that have run a request: the next one pops the last)
            mine.idle.unshift(fresh);
            spare(mine);
        } else {
            end(fresh);
        }
    };
    var timer = setTimeout(ready, WARM_MS + 500) as unknown as number;
    fresh.onmessage = function (e: MessageEvent) {
        var m = e.data as Reply;
        if (m && m.n === -1 && (m.done || m.failed)) {
            ready();
        }
    };
    fresh.onerror = function () {
        clearTimeout(timer);
        mine.renewing = false;
        end(fresh);
    };
}

/** A request whose answer a worker of page (youtube.com's) reads as it comes, or once all of it has come (whole: by a
 * worker not spent alone, for its text to be let go meanwhile, later); null: no worker to be had there (the page sends
 * and reads it itself then) */
export function streamRequest(page: Window, whole?: boolean): StreamRequest | null {
    if (none) {
        return null;
    }
    if (made && made.page !== page) {
        // (another page: its workers and its blob went with the old one)
        made = null;
    }
    try {
        if (!made) {
            var w = page as unknown as { Worker: typeof Worker; Blob: typeof Blob; URL: typeof URL };
            var script = w.URL.createObjectURL(new w.Blob([SCRIPT], { type: 'text/javascript' }));
            made = {
                page: page, idle: [], out: 0, reading: 0, renewing: false, quiet: 0, last: 0, make: function () {
                    var worker = new w.Worker(script);
                    worker.postMessage({ n: -1, warm: true, url: script, timeout: WARM_MS, early: 0, first: 0, most: 0 });
                    return worker;
                }
            };
        }
        var mine = made;
        var worker = whole ? unspentAtHand(mine) : mine.idle.pop() || mine.make();
        if (!worker) {
            // (read by the page this once; a worker made for the next)
            spare(mine);
            return null;
        }
        mine.out++;
        if (!whole) {
            mine.reading++;
            mine.last = Date.now();
        }
        // Those missing made ahead, off this request's own moment
        spare(mine);
        return new Request(worker, mine, !!whole);
    } catch (e) {
        none = true;
        return null;
    }
}
