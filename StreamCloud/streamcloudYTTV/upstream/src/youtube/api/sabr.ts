// The subset of YouTube's SABR (server ABR) protocol used by player/sabr-engine.ts. A request is a
// VideoPlaybackAbrRequest (protocol buffers) POSTed to the streaming URL from the signed-in TV client's /player
// reply. The reply is UMP: a sequence of parts (type and size in UMP's variable-length numbers), among them the
// requested formats' segments (header, media pieces, end), the next request's policy (backoff, playback cookie),
// the stream protection status, a redirect or an error. Field numbers follow LuanRT's googlevideo library
// (protos/video_streaming). No PO token is sent; the signed-in TV client plays without one.
// A live stream comes the same way (player/live-sabr.ts): a request names a place in the stream's own time (SABR_HEAD:
// its head) and the answer brings the one segment of each track there that the request does not name as buffered, each
// with its own init, and the head's number (LIVE_METADATA); a segment not made yet is waited for by the server. Where
// YouTube has an ad break in the stream, the answer brings only its cue point until a request names it as one the
// client plays no ad for (SabrAd), as YouTube's own player does when its ad request was throttled: then the stream's
// own segments come.

/** A format id as SABR uses it: itag, last modified time (lmt) and xtags (dub language, stable volume) */
export interface FormatId {
    itag: number;
    lmt: string;
    xtags?: string;
}

/** A format's buffered range: first and last segment, and their time span (ms) */
export interface BufferedRange {
    format: FormatId;
    startMs: number;
    durationMs: number;
    firstSegment: number;
    lastSegment: number;
}

/** The TV client info sent in requests */
export interface SabrClient {
    version: string;
    osName: string;
    osVersion: string;
    make: string;
    model: string;
    hl: string;
}

/** An ad break in a live stream (a cue point of the server's): its id, start and length in the stream's time (ms) */
export interface SabrAd {
    id: string;
    startMs: number;
    durationMs: number;
}

/** A live stream's head as a request's place: the server then says where that is (LIVE_METADATA) */
export var SABR_HEAD = 9007199254740991;

export interface SabrAsk {
    /** Playhead position (or seek target), in the video's own time; SABR_HEAD: a live stream's head */
    playerMs: number;
    /** The rate it plays at (player/pace.ts; none, or 1: normal, not written, the request as YouTube's TV app and
     * Android's own player's write it): ClientAbrState's playback_rate, so the server paces what it sends as the
     * playhead moves */
    rate?: number;
    /** Which tracks the reply carries: 0 both, 1 audio only, 2 video only */
    tracks: number;
    video: FormatId;
    audio: FormatId;
    /** The video height (keeps the resolution) */
    height: number;
    /** How long the engine has been at this video, and since its last seek (ms); the speed its video answers came at
     * (bytes/s; none measured yet: 0, not sent) */
    elapsedMs?: number;
    sinceSeekMs?: number;
    bandwidth?: number;
    /** Dub id ('' the original audio), and stable volume */
    audioTrack: string;
    drc: boolean;
    /** Formats whose init segment has already arrived */
    initialized: FormatId[];
    buffered: BufferedRange[];
    /** videoPlaybackUstreamerConfig of the /player reply */
    config: Uint8Array;
    client: SabrClient;
    /** The last reply's cookie (null: none yet) */
    cookie: Uint8Array | null;
    /** Contexts the server asked to be sent back (type, value), and known context types not sent */
    contexts: { type: number; value: Uint8Array }[];
    unsent: number[];
    /** A live stream's ad breaks no ad is played for (none: a video) */
    ads?: SabrAd[];
}

/** A segment of a format: the init segment, or media segment num from startMs */
export interface SabrSegment {
    itag: number;
    init: boolean;
    num: number;
    startMs: number;
    durationMs: number;
    data: Uint8Array;
    /** Its media was handed out as it came (a reader's onMedia): this many bytes; data is empty then */
    streamed?: number;
    /** (as its header comes: onHeader) Its media's length as the header tells (bytes; 0: not told) */
    length?: number;
}

export interface SabrAnswer {
    /** Its segments (a reader told of each, onSegment, keeps none) */
    segments: SabrSegment[];
    /** The last segment of each format (by itag) */
    ends: { [itag: number]: { segment: number } };
    /** Wait this long before the next request; the cookie to send back (null: keep the last) */
    backoffMs: number;
    /** How far ahead of the playhead the server means to send the video (ms; 0: not told) */
    readaheadMs: number;
    cookie: Uint8Array | null;
    /** Stream protection status (0 not given, 1 ok, 2 pending, 3 refused) and its retries */
    protection: number;
    retries: number;
    /** URL to use from now on ('' no change) */
    redirect: string;
    /** YouTube's error ('' none) */
    error: string;
    /** The /player reply must be fetched again, with YouTube's token for it ('' none: the /player request names it so
     * the server sends media again) */
    reload: boolean;
    reloadToken: string;
    /** Contexts to keep (and send when asked), and which types to start sending, stop sending, or discard */
    contexts: { type: number; value: Uint8Array; byDefault: boolean }[];
    start: number[];
    stop: number[];
    discard: number[];
    /** A live stream's head: its latest segment's number and start (ms, the stream's own time), and where what the
     * server serves of the stream starts and where a player's time in it ends (its seekable window's start and end, ms;
     * -1: not told); null: none told */
    live: { head: number; headMs: number; fromMs: number; toMs: number } | null;
    /** A live stream's ad breaks the answer names, and the ids of those it says are over */
    ads: SabrAd[];
    adsOver: string[];
}

/** What a SABR answer fails with by its own fields ('' none), in this order: the server's error ('sabr ' and it), new
 * streams wanted ('expired': its reload token kept on sabr, for the renewal's /player request), its attestation
 * refused ('protection'). Both engines' verdict (sabr-engine.ts answered, live-sabr.ts request): each keeps its own
 * order around it */
export function sabrFault(a: SabrAnswer, sabr: { reloadToken?: string }): string {
    if (a.error) {
        return 'sabr ' + a.error;
    }
    if (a.reload) {
        sabr.reloadToken = a.reloadToken;
        return 'expired';
    }
    return a.protection === 3 ? 'protection' : '';
}

/** What a SABR server has a client keep between a video's requests: the last answer's cookie, and the contexts it
 * asked to be sent back, or only named (take: an answer's; sent: those a request sends, and the types it knows of
 * and does not send) */
export class SabrKept {
    cookie: Uint8Array | null = null;
    private contexts: { [type: number]: Uint8Array } = {};
    private active: { [type: number]: boolean } = {};

    take(a: SabrAnswer): void {
        var self = this;
        if (a.cookie) {
            this.cookie = a.cookie;
        }
        a.contexts.forEach(function (c) {
            self.contexts[c.type] = c.value;
            if (c.byDefault) {
                self.active[c.type] = true;
            }
        });
        a.start.forEach(function (type) { self.active[type] = true; });
        a.stop.forEach(function (type) { delete self.active[type]; });
        a.discard.forEach(function (type) { delete self.contexts[type]; });
    }

    sent(): { contexts: { type: number; value: Uint8Array }[]; unsent: number[] } {
        var contexts: { type: number; value: Uint8Array }[] = [];
        var unsent: number[] = [];
        for (var type in this.contexts) {
            if (this.active[type as unknown as number]) {
                contexts.push({ type: +type, value: this.contexts[type as unknown as number] });
            } else {
                unsent.push(+type);
            }
        }
        return { contexts: contexts, unsent: unsent };
    }
}

/** Protocol buffers writer: appends fields to a byte list */
export class Writer {
    bytes: number[] = [];

    varint(field: number, n: number): Writer {
        this.number(field * 8);
        this.number(n);
        return this;
    }

    data(field: number, data: number[] | Uint8Array): Writer {
        this.number(field * 8 + 2);
        this.number(data.length);
        for (var i = 0; i < data.length; i++) {
            this.bytes.push(data[i]);
        }
        return this;
    }

    string(field: number, s: string): Writer {
        var utf8 = unescape(encodeURIComponent(s));
        var data: number[] = [];
        for (var i = 0; i < utf8.length; i++) {
            data.push(utf8.charCodeAt(i));
        }
        return this.data(field, data);
    }

    message(field: number, m: Writer): Writer {
        return this.data(field, m.bytes);
    }

    /** A float field (wire type 5: four bytes, little-endian) */
    float(field: number, n: number): Writer {
        this.number(field * 8 + 5);
        var four = new DataView(new ArrayBuffer(4));
        four.setFloat32(0, n, true);
        for (var i = 0; i < 4; i++) {
            this.bytes.push(four.getUint8(i));
        }
        return this;
    }

    /** A varint (integers up to 2^53: an lmt is ~2^51, beyond bitwise ops) */
    private number(n: number): void {
        while (n >= 128) {
            this.bytes.push(n % 128 + 128);
            n = Math.floor(n / 128);
        }
        this.bytes.push(n);
    }
}

/** Protocol buffers reader: each field's values (varints as numbers, length-delimited as bytes; the 64-bit floats in
 * field float64, if given, as numbers: other fixed-size ones are passed over) */
export function fields(p: Uint8Array, float64?: number): { [field: number]: (number | Uint8Array)[] } {
    var out: { [field: number]: (number | Uint8Array)[] } = {};
    var at = { i: 0 };
    while (at.i < p.length) {
        var key = varint(p, at);
        var field = Math.floor(key / 8);
        var type = key % 8;
        var value: number | Uint8Array;
        if (type === 0) {
            value = varint(p, at);
        } else if (type === 2) {
            var length = varint(p, at);
            value = p.subarray(at.i, at.i + length);
            at.i += length;
        } else if (type === 1 && field === float64 && at.i + 8 <= p.length) {
            value = new DataView(p.buffer, p.byteOffset + at.i, 8).getFloat64(0, true);
            at.i += 8;
        } else if (type === 1) {
            at.i += 8;
            continue;
        } else if (type === 5) {
            at.i += 4;
            continue;
        } else {
            break;
        }
        (out[field] = out[field] || []).push(value);
    }
    return out;
}

/** The varint at p[at.i], moving at.i past it */
function varint(p: Uint8Array, at: { i: number }): number {
    var n = 0;
    var scale = 1;
    var c: number;
    do {
        c = p[at.i++];
        n += (c & 127) * scale;
        scale *= 128;
    } while (c & 128 && at.i < p.length);
    return n;
}

/** A message's first number in field (0: none) */
export function num(f: { [field: number]: (number | Uint8Array)[] }, field: number): number {
    var v = f[field];
    return v && typeof v[0] === 'number' ? v[0] as number : 0;
}

/** A message's first bytes in field (null: none) */
export function bytes(f: { [field: number]: (number | Uint8Array)[] }, field: number): Uint8Array | null {
    var v = f[field];
    return v && typeof v[0] !== 'number' ? v[0] as Uint8Array : null;
}

/** A copy of bytes kept beyond the reply (a view would retain the whole reply) */
function copy(data: Uint8Array | null): Uint8Array | null {
    return data ? new Uint8Array(data) : null;
}

/** A repeated number field, packed or not */
function ints(f: { [field: number]: (number | Uint8Array)[] }, field: number): number[] {
    var out: number[] = [];
    (f[field] || []).forEach(function (v) {
        if (typeof v === 'number') {
            out.push(v);
            return;
        }
        for (var at = { i: 0 }; at.i < v.length;) {
            out.push(varint(v, at));
        }
    });
    return out;
}

function text(data: Uint8Array | null): string {
    var s = '';
    for (var i = 0; data && i < data.length; i++) {
        s += String.fromCharCode(data[i]);
    }
    try {
        return decodeURIComponent(escape(s));
    } catch (e) {
        return s;
    }
}

/** Encodes bytes as base64 */
export function base64(bytes: Uint8Array): string {
    var text = '';
    for (var i = 0; i < bytes.length; i++) {
        text += String.fromCharCode(bytes[i]);
    }
    return btoa(text);
}

/** Decodes base64 (or base64url) to bytes */
export function base64Bytes(s: string): Uint8Array {
    s = s.replace(/-/g, '+').replace(/_/g, '/').replace(/=+$/, '');
    while (s.length % 4) {
        s += '=';
    }
    var bin = atob(s);
    var out = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) {
        out[i] = bin.charCodeAt(i);
    }
    return out;
}

function formatId(id: FormatId): Writer {
    var w = new Writer().varint(1, id.itag).varint(2, +id.lmt || 0);
    return id.xtags ? w.string(3, id.xtags) : w;
}

/** Tests on a TV (debug.ts sabrTry), by name: watch: 1, each answer's policy kept in sabrPolicies, and every request
 * and every answer read as it comes told in the play log; slow, slowAfter: a video answer held as a server sending slow times the
 * video's own rate would send it, from slowAfter s on; ahead, aheadMb: how far and how many megabytes the engine loads
 * ahead; cut: with less than this many seconds ahead an answer is read as it comes; whole: 1, only a start's or a
 * seek's first is (as before 2026-12-05); keepWorker: 1, a worker that read megabytes is used again
 * (player/sabr-engine.ts); noAhead: 1, no Short's first answer fetched ahead; aheadKeep: how long one is kept (s:
 * aheadFirst). Nothing set: nothing changed */
export var sabrTried: { [name: string]: number } = {};
/** The answers' policies while watched (sabrTried.watch): [when, audio readahead, video readahead, most ms between
 * requests, wait, least audio readahead, least video readahead] (ms), and their protection status ([when, -1, status,
 * retries]), the last 80 */
export var sabrPolicies: number[][] = [];

/** (a test) A row among the policies kept */
function watched(row: number[]): void {
    sabrPolicies.push(row);
    if (sabrPolicies.length > 80) {
        sabrPolicies.shift();
    }
}

/** Encodes the request */
export function sabrRequest(ask: SabrAsk): Uint8Array {
    // (LuanRT/googlevideo's client_abr_state.proto: 23 bandwidth_estimate, bytes/s; 29 time_since_last_seek, 36
    // elapsed_wall_time_ms, 39 time_since_last_action_ms: the server's readahead grows with them, 15 s while they are 0)
    var sinceSeek = Math.max(0, Math.round(ask.sinceSeekMs || 0));
    var abr = new Writer()
        .varint(16, ask.height)
        .varint(21, ask.height);
    if (ask.bandwidth) {
        abr.varint(23, Math.round(ask.bandwidth));
    }
    abr.varint(28, Math.max(0, Math.round(ask.playerMs)))
        .varint(29, sinceSeek)
        .varint(34, 2);
    // (playback_rate, a float: LuanRT/googlevideo's client_abr_state.proto)
    if (ask.rate && ask.rate !== 1) {
        abr.float(35, ask.rate);
    }
    abr.varint(36, Math.max(0, Math.round(ask.elapsedMs || 0)))
        .varint(39, sinceSeek)
        .varint(40, ask.tracks)
        .varint(46, ask.drc ? 1 : 0)
        .varint(71, 1)
        .varint(85, 0);
    if (ask.audioTrack) {
        abr.string(69, ask.audioTrack);
    }
    var c = ask.client;
    var info = new Writer().string(1, c.hl).string(12, c.make).string(13, c.model).varint(16, 7).string(17, c.version)
        .string(18, c.osName).string(19, c.osVersion);
    var streamer = new Writer().message(1, info);
    if (ask.cookie) {
        streamer.data(3, ask.cookie);
    }
    ask.contexts.forEach(function (ctx) {
        streamer.message(5, new Writer().varint(1, ctx.type).data(2, ctx.value));
    });
    ask.unsent.forEach(function (type) {
        streamer.varint(6, type);
    });
    var req = new Writer().message(1, abr);
    ask.initialized.forEach(function (id) {
        req.message(2, formatId(id));
    });
    ask.buffered.forEach(function (b) {
        req.message(3, new Writer().message(1, formatId(b.format)).varint(2, b.startMs).varint(3, b.durationMs)
            .varint(4, b.firstSegment).varint(5, b.lastSegment)
            .message(6, new Writer().varint(1, b.startMs).varint(2, b.durationMs).varint(3, 1000)));
    });
    req.data(5, ask.config).message(16, formatId(ask.audio)).message(17, formatId(ask.video)).message(19, streamer);
    // (ssap_playback_infos: each break's state 11, RATECONTROL_CLIENT: the client asks for no ad)
    (ask.ads || []).forEach(function (ad) {
        req.message(24, new Writer().string(7, ad.id).varint(8, 11).varint(10, Math.max(0, Math.round(ad.startMs))).varint(11, Math.max(0, Math.round(ad.durationMs))));
    });
    return new Uint8Array(req.bytes);
}

/** The length of a UMP number (part type, part size) from its first byte */
function numberLength(first: number): number {
    return first < 128 ? 1 : first < 192 ? 2 : first < 224 ? 3 : first < 240 ? 4 : 5;
}

/** The UMP number at b[at.i], moving at.i past it */
function umpNumber(b: Uint8Array, at: { i: number }): number {
    var o = at.i;
    var first = b[o];
    var n = numberLength(first);
    at.i += n;
    return n === 1 ? first : n === 2 ? (first & 0x3f) + b[o + 1] * 64 : n === 3 ? (first & 0x1f) + b[o + 1] * 32 + b[o + 2] * 8192 :
        n === 4 ? (first & 0x0f) + b[o + 1] * 16 + b[o + 2] * 4096 + b[o + 3] * 1048576 :
        b[o + 1] + b[o + 2] * 256 + b[o + 3] * 65536 + b[o + 4] * 16777216;
}

/** A whole UMP reply's parts, in order (api/onesie.ts) */
export function umpParts(b: Uint8Array): { type: number; data: Uint8Array }[] {
    var out: { type: number; data: Uint8Array }[] = [];
    var at = { i: 0 };
    while (at.i < b.length) {
        var type = umpNumber(b, at);
        var length = umpNumber(b, at);
        out.push({ type: type, data: b.subarray(at.i, at.i + length) });
        at.i += length;
    }
    return out;
}

/** Part types (googlevideo's UMPPartId) */
var MEDIA_HEADER = 20;
var MEDIA = 21;
var MEDIA_END = 22;
/** (for the worker that joins a segment's media: api/sabr-stream.ts) */
export { MEDIA_HEADER, MEDIA, MEDIA_END };
/** A segment's media joined into one part by a worker (api/sabr-stream.ts), in a buffer of its own: the part's type,
 * its length in the 5-byte form (which YouTube uses for no part under 256 MB) and the segment's id come first, this
 * many bytes. Such a part is taken as it is, its media not copied again (readers count from a view's offset) */
export var JOINED_HEAD = 7;
var LIVE_METADATA = 31;
var NEXT_REQUEST_POLICY = 35;
var FORMAT_INITIALIZATION_METADATA = 42;
var SABR_REDIRECT = 43;
var SABR_ERROR = 44;
var RELOAD_PLAYER_RESPONSE = 46;
var SABR_CONTEXT_UPDATE = 57;
var STREAM_PROTECTION_STATUS = 58;
var SABR_CONTEXT_SENDING_POLICY = 59;
var CUEPOINT_LIST = 69;
/** A cue point's event that ends its break (Cuepoint.CuepointEvent STOP) */
var CUE_STOP = 3;

/** Reads a reply as it streams in (pieces pushed in order): reports each segment's header on arrival (onHeader, no
 * data yet) and the segment once complete (onSegment); everything else is collected in answer */
export class SabrReader {
    answer: SabrAnswer = {
        segments: [], ends: {}, backoffMs: 0, readaheadMs: 0, cookie: null, protection: 0, retries: 0, redirect: '', error: '', reload: false, reloadToken: '',
        contexts: [], start: [], stop: [], discard: [], live: null, ads: [], adsOver: []
    };
    /** Bytes received but not yet read (an incomplete part), and their count; all received */
    private chunks: Uint8Array[] = [];
    private size = 0;
    private received = 0;
    /** Segments coming in, by header id: their pieces so far (their media's length as the header tells: segment.length);
     * the one whose header or media came last (-1: none) */
    private open: { [id: number]: { segment: SabrSegment; pieces: Uint8Array[]; size: number; given: number } } = {};
    private current = -1;

    /** onSegment: told of each segment once whole (else kept in answer.segments); onHeader: of each as its header comes;
     * onMedia: offered each part of a segment's media as it comes (a view into what was pushed): true takes it, and
     * the segment is then told whole without its data (streamed: its bytes). It is asked for a segment's first part,
     * and for the others only while it took them all (one refused later: the segment is dropped) */
    constructor(private onSegment?: (s: SabrSegment) => void, private onHeader?: (s: SabrSegment) => void,
        private onMedia?: (s: SabrSegment, part: Uint8Array) => boolean) {}

    /** Adds more of the reply; each part is read once complete (its bytes copied once, into their own array) */
    push(b: Uint8Array): void {
        if (b.length) {
            this.chunks.push(b);
            this.size += b.length;
            this.received += b.length;
        }
        for (;;) {
            var head = this.peek(10);
            var at = { i: 0 };
            if (!head.length || numberLength(head[0]) >= head.length) {
                return;
            }
            var type = umpNumber(head, at);
            if (at.i >= head.length || at.i + numberLength(head[at.i]) > head.length) {
                return;
            }
            var length = umpNumber(head, at);
            if (this.size < at.i + length) {
                return;
            }
            this.take(at.i);
            this.part(type, this.take(length));
        }
    }

    /** Where in the reply (bytes from its start) the segment coming in is whole, with room for how its media parts are
     * framed (at most ~1 %: parts of 700 bytes or more): the one whose header or media came last (a start's first answer
     * opens an audio segment, then sends a whole video segment before the audio's rest), else the first to end of those
     * open; -1: none open, or its length not told */
    segmentEnd(): number {
        var self = this;
        var end = function (id: number): number {
            var o = self.open[id];
            var length = o.segment.length!;
            var left = length - o.size;
            return length && left >= 0 ? self.received - self.size + left + Math.ceil(left / 100) + 64 : -1;
        };
        if (this.open[this.current]) {
            return end(this.current);
        }
        var first = -1;
        for (var id in this.open) {
            var at = end(+id);
            if (at < 0) {
                return -1;
            }
            first = first < 0 ? at : Math.min(first, at);
        }
        return first;
    }

    /** The first n bytes (fewer if fewer arrived), without consuming them */
    private peek(n: number): Uint8Array {
        var out = new Uint8Array(Math.min(n, this.size));
        var at = 0;
        for (var i = 0; i < this.chunks.length && at < out.length; i++) {
            var c = this.chunks[i].subarray(0, out.length - at);
            out.set(c, at);
            at += c.length;
        }
        return out;
    }

    /** Consumes the first n bytes: a view when they lie in the first piece received (bytes kept beyond the reply
     * are copied: a segment's at MEDIA_END, others by copy() or text()), else joined into their own array */
    private take(n: number): Uint8Array {
        this.size -= n;
        var first = this.chunks[0];
        if (first && first.length >= n) {
            this.chunks[0] = first.subarray(n);
            if (first.length === n) {
                this.chunks.shift();
            }
            return first.subarray(0, n);
        }
        var out = new Uint8Array(n);
        var at = 0;
        while (at < n) {
            var c = this.chunks[0];
            var used = Math.min(c.length, n - at);
            out.set(c.subarray(0, used), at);
            at += used;
            if (used === c.length) {
                this.chunks.shift();
            } else {
                this.chunks[0] = c.subarray(used);
            }
        }
        return out;
    }

    private part(type: number, data: Uint8Array): void {
        var a = this.answer;
        var f: { [field: number]: (number | Uint8Array)[] };
        switch (type) {
            case MEDIA_HEADER:
                f = fields(data);
                var header = { itag: num(f, 3), init: !!num(f, 8), num: num(f, 9), startMs: num(f, 11), durationMs: num(f, 12), data: new Uint8Array(0), length: num(f, 14) };
                this.current = num(f, 1);
                this.open[this.current] = { segment: header, pieces: [], size: 0, given: 0 };
                if (this.onHeader) {
                    this.onHeader(header);
                }
                break;
            case MEDIA:
                var open = this.open[data[0]];
                this.current = data[0];
                if (open) {
                    // A view (into the reply, or the part joined from pieces): MEDIA_END copies the segment out
                    var media = data.subarray(1);
                    // (handed out as it comes where the reader's owner takes it: from the segment's first part on)
                    if (this.onMedia && open.given >= 0 && open.given === open.size && this.onMedia(open.segment, media)) {
                        open.given += media.length;
                    } else {
                        open.given = open.given > 0 ? -1 : open.given;
                        open.pieces.push(media);
                    }
                    open.size += media.length;
                }
                break;
            case MEDIA_END:
                var done = this.open[data[0]];
                if (done && done.given < 0) {
                    // (some of it handed out, then a part refused: nothing whole to tell)
                    delete this.open[data[0]];
                } else if (done) {
                    var one = done.pieces.length === 1 ? done.pieces[0] : null;
                    if (done.given > 0) {
                        done.segment.streamed = done.given;
                    } else if (one && one.byteOffset === JOINED_HEAD && one.buffer.byteLength === JOINED_HEAD + one.length) {
                        // (joined by a worker: JOINED_HEAD)
                        done.segment.data = one;
                    } else {
                        var whole = new Uint8Array(done.size);
                        var at = 0;
                        done.pieces.forEach(function (p) {
                            whole.set(p, at);
                            at += p.length;
                        });
                        done.segment.data = whole;
                    }
                    delete this.open[data[0]];
                    if (this.onSegment) {
                        this.onSegment(done.segment);
                    } else {
                        a.segments.push(done.segment);
                    }
                }
                break;
            case FORMAT_INITIALIZATION_METADATA:
                f = fields(data);
                var format = fields(bytes(f, 2) || new Uint8Array(0));
                a.ends[num(format, 1)] = { segment: num(f, 4) };
                break;
            case NEXT_REQUEST_POLICY:
                f = fields(data);
                a.backoffMs = num(f, 4);
                a.readaheadMs = num(f, 2);
                a.cookie = copy(bytes(f, 7));
                if (sabrTried.watch) {
                    watched([Date.now(), num(f, 1), num(f, 2), num(f, 3), num(f, 4), num(f, 5), num(f, 6)]);
                }
                break;
            case STREAM_PROTECTION_STATUS:
                f = fields(data);
                a.protection = num(f, 1);
                a.retries = num(f, 2);
                if (sabrTried.watch) {
                    // (a test: the protection status among the policies, marked -1)
                    watched([Date.now(), -1, a.protection, a.retries, 0, 0, 0]);
                }
                break;
            case SABR_REDIRECT:
                a.redirect = text(bytes(fields(data), 1));
                break;
            case SABR_ERROR:
                f = fields(data);
                a.error = (text(bytes(f, 1)) || 'error') + ' ' + num(f, 2);
                break;
            case RELOAD_PLAYER_RESPONSE:
                a.reload = true;
                a.reloadToken = text(bytes(fields(bytes(fields(data), 1) || new Uint8Array(0)), 1));
                break;
            case SABR_CONTEXT_UPDATE:
                f = fields(data);
                a.contexts.push({ type: num(f, 1), value: copy(bytes(f, 3)) || new Uint8Array(0), byDefault: !!num(f, 4) });
                break;
            case SABR_CONTEXT_SENDING_POLICY:
                f = fields(data);
                a.start = ints(f, 1);
                a.stop = ints(f, 2);
                a.discard = ints(f, 3);
                break;
            case LIVE_METADATA:
                f = fields(data);
                // (its seekable window's start and end: min_seekable_time's and max_seekable_time's ticks at their
                // timescales. A stream with no rewind serves from two segments behind the head on, whatever its formats'
                // window says: seen 2026-12-17 on ABC News Live and talkSPORT, whose start and end of the window were the
                // same)
                a.live = { head: num(f, 3), headMs: num(f, 4), fromMs: num(f, 13) ? num(f, 12) / num(f, 13) * 1000 : -1,
                    toMs: num(f, 15) ? num(f, 14) / num(f, 15) * 1000 : -1 };
                break;
            case CUEPOINT_LIST:
                // Each track's cue point of a break (CuepointInfo: the Cuepoint, and the time range it starts at): the
                // break began its playhead_time_sec before that, and lasts total_duration_sec
                (fields(data)[1] || []).forEach(function (info) {
                    var i = fields(info as Uint8Array);
                    var cue = bytes(i, 1) || new Uint8Array(0);
                    var c = fields(cue);
                    var id = text(bytes(c, 6));
                    var range = fields(bytes(i, 4) || new Uint8Array(0));
                    if (!id) {
                        return;
                    }
                    if (num(c, 2) === CUE_STOP) {
                        a.adsOver.push(id);
                    } else if (!a.ads.some(function (ad) { return ad.id === id; })) {
                        a.ads.push({ id: id, startMs: Math.floor(num(range, 1) * 1000 / (num(range, 3) || 1000) - num(fields(cue, 4), 4) * 1000), durationMs: Math.round(num(fields(cue, 3), 3) * 1000) });
                    }
                });
                break;
        }
    }
}
