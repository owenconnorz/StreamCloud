// A live stream's segments by SABR (api/sabr.ts), for the live engine (live-engine.ts) where the stream's formats come
// without addresses of their own: the signed-in TV client's (api/streams.ts sabrStreams), which plays a live stream
// where YouTube refuses the guest's request (its bot check on a home's address, an age check, members only).
// The engine asks as it asks a format's own address: one track's segment by its number, or the latest for the head's
// number. Here one request brings that segment of both tracks (the server sends the sound's with the picture's
// whatever tracks the request names), so the two tracks' asks for a number share one request: one request a segment,
// where the addresses take two.
// A segment is asked as what follows the one before it, that one named as buffered, as YouTube's own player asks,
// where the one before is the last the server told the time of (the newest of the picture's an answer brought) or the
// segment is to come: the server sends what follows what a request names, whatever its time says. One to come it
// holds until it is made (seen: ~5 s), as a format's own address does; an answer without it (the server's hold is
// over after ~7.5 s) is asked again until TIMEOUT_MS. Else (a landing) a segment is asked by its place in the
// stream's own time, counted from the last segment the server told the time of (a stream's segments are as long as
// each other; where an answer brings another number than the one asked, its time is the new measure and the ask goes
// again: as following it where it is the one before, else by time). By time alone it may not come: the server finds
// a segment by an even grid, the times it tells follow the content (seen on the TV 2026-12-20: a segment of 0.13 s at
// an ad break's start, the told times then 4.86 s behind the grid).
// What the server serves of the stream starts at its seekable window's start, which it tells with the head (from): a
// segment behind it never comes (asked, the server sends one it serves instead), so its ask fails at once ('behind'),
// and the engine lands where it does. A stream with no rewind serves from two segments behind the head on.
// A player's time past the window's end (on a stream with no rewind, and on CBS News's, two segments behind the head)
// is taken back to it, and the server sends what is there, whatever is asked (seen 2026-12-17 on ABC News Live: its
// newest again, whole, until the head moved on, four to eight requests a segment): a segment past it is asked from
// there, what lies between named as buffered, as YouTube's own player asks, and the server sends it at once, or holds
// the request until it is made. The window's end is counted back from the newest segment that came, as far as the
// answers tell it lies behind their head (the head an answer tells lags the segments it sends by one or two, and the
// server has made the one that came, so its window ends at least there): counted from the told head, the buffered named
// reached further ahead than the server's readahead (~15 s), and it answered at once with nothing, a request a segment
// for nothing (seen on the TV 2026-12-17: an empty answer at once, then the ask a second later held); where even so
// what would be named reaches further than READAHEAD_MS (a window ending further behind its head), it is asked as
// before. The ask's place is never before the window's start. An answer brings what the server's readahead holds (up to
// ~15 s): the segments after the one asked are kept for the asks after it, which make no request of their own (nor are
// timed as one: the line's speed is the asks'). (The engine asks each track's segments one at a time here, both tracks'
// of a number in one request: a track asks none while its own is on its way; after a quality change the two tracks
// may be at different numbers, two requests on their way.)
// An ad break's cue point (api/sabr.ts SabrAd) comes instead of the segments at its start: it is named from then on,
// and the ask that brought it goes again at once: the stream's own segments come, no ad.
// Android's own player asks the same way where it plays the stream (the shell's SabrLive.java, whose rules these are).
// Rejects as the engine's own fetch does: 403 (new streams wanted: the address expired, or the server asks for a
// reload, whose token the streams keep for the renewal), 'moved', 'network', 'abort', 'behind'; and with a failure of SABR's own
// for the engine to pass on (sabrFailure).

import { fakedRequest } from '../core/fake-net.js';
import { base64Bytes, BufferedRange, SabrAd, SabrAnswer, sabrFault, SabrKept, SabrReader, sabrRequest, SABR_HEAD } from '../api/sabr.js';
import { Format, Sabr } from '../api/streams.js';
import { youtubePage } from '../api/youtube.js';
import { onLost, onNetwork } from './networks.js';
import { note } from './play-log.js';

/** A live segment's bytes and the head's number, as the engine takes them */
/** (other: fetched by the other track's ask, not timed by this one's) */
export type Got = { data: ArrayBuffer; head: number; other?: boolean };

/** A request on its way, as the engine holds it to let it go */
export interface Asked {
    abort(): void;
}

/** A request waits this long for its answer (ms): one for a segment to come is held by the server until it is made */
var TIMEOUT_MS = 30000;
/** An answer without the segment asked for is asked again at once this many times where it says why (another
 * address, an ad break's cue point, another segment's time); else, and after them, after the server's wait and at
 * least EMPTY_MS */
var AGAIN = 3;
var EMPTY_MS = 1000;
/** A segment asked by one track is kept for the other this far along the stream (ms): what the engine loads ahead
 * (live-engine.ts AHEAD_S) and a segment over, so after a quality change, the picture asked again from the playhead
 * while the sound is that far on, the picture's segments that came with the sound's are still there for it. Further
 * off is elsewhere in the stream (a jump): of no use any more */
var KEEP_MS = 20000;
/** How far ahead of the ask's place what it names may reach (ms): the server's readahead as a playback starts (seen
 * 15005 ms; it answers an ask that names more at once, with nothing) */
var READAHEAD_MS = 15000;
/** The ad breaks named in a request at most: the latest (a break lasts a minute or two) */
var ADS = 8;
/** A request's tracks (enabledTrackTypesBitfield): both, the sound alone */
var BOTH = 0;
var SOUND = 1;

/** One request's segment of both tracks, by itag, and the head's number then; came: with an earlier ask's answer */
interface Pair {
    head: number;
    data: { [itag: number]: ArrayBuffer };
    came?: boolean;
}

/** A segment asked for both tracks: its key (number and formats), which track took it (0 picture, 1 sound), how many
 * of them still wait for it, and its request on its way (null: none) */
interface Joint {
    key: string;
    sq: number;
    done: Promise<Pair>;
    taken: boolean[];
    waiting: number;
    asked: Asked | null;
    gone: boolean;
}

/** A failure of SABR's own in what a segment's ask rejected with ('' none: the engine's own kinds): the server's
 * error, or its attestation wanted ('protection': only YouTube's player gets past it) */
export function sabrFailure(e: unknown): string {
    return typeof e === 'string' && (e === 'protection' || e.indexOf('sabr ') === 0) ? e : '';
}

export class SabrLive {
    private url: string;
    private config: Uint8Array;
    private kept = new SabrKept();
    private ads: SabrAd[] = [];
    private rn = 0;
    /** The segment the server last told the time of: its number and start (ms, the stream's own time); null: none yet */
    private known: { sq: number; ms: number } | null = null;
    /** The head as the server's answers told it (the engine raises its own by it where an answer moved the window) */
    head = -1;
    private joints: Joint[] = [];
    /** The oldest segment the server serves (its seekable window's start; -1: not told): one behind it never comes */
    from = -1;
    /** How far the server's window ends behind its head (segments; -1: not told): see the file's head */
    private behind = -1;
    /** Segments that came with an answer to an earlier ask, by number and itag, for the asks after it */
    private spare: { [sq: number]: { [itag: number]: ArrayBuffer } } = {};
    /** How many segments KEEP_MS is */
    private near: number;

    /** segmentMs: a segment's length (the formats' targetDurationSec) */
    constructor(private sabr: Sabr, private segmentMs: number) {
        this.url = sabr.url;
        this.config = base64Bytes(sabr.config);
        this.near = Math.ceil(KEEP_MS / segmentMs);
    }

    /** New streams for the same formats (the address expired): asked there from now on, as a playback of its own */
    renew(sabr: Sabr): void {
        this.sabr = sabr;
        this.url = sabr.url;
        this.config = base64Bytes(sabr.config);
        this.kept = new SabrKept();
    }

    /** Segment sq of the picture's format (video) or the sound's (audio; sound: which of them), or the sound's latest
     * (sq -1) for the head's number. started: given the request, to let it go; made: the segment exists (no data for a
     * while is then a stuck network) */
    segment(video: Format, audio: Format, sound: boolean, sq: number, started?: (asked: Asked) => void, made?: boolean): Promise<Got> {
        var self = this;
        if (sq < 0) {
            return this.request(video, audio, SOUND, SABR_HEAD, [], true, started).then(function (a) {
                if (!a.live || a.live.head <= 0) {
                    throw 'network';
                }
                return { data: new ArrayBuffer(0), head: a.live.head };
            });
        }
        var which = sound ? 1 : 0;
        var key = sq + ' ' + video.itag + ' ' + audio.itag;
        var joint = this.joints.filter(function (j) { return j.key === key && !j.taken[which]; })[0];
        var other = !!joint;
        if (!joint) {
            // (what was asked elsewhere in the stream and not taken by both tracks is of no use any more: a jump)
            var near = this.near;
            // (nor the answer a track asking this one again has had: the other takes the new one, should it ask too)
            this.joints = this.joints.filter(function (j) { return Math.abs(j.sq - sq) <= near && j.key !== key; });
            for (var n in this.spare) {
                if (Math.abs(+n - sq) > near) {
                    delete this.spare[n];
                }
            }
            var anew: Joint = { key: key, sq: sq, done: null as unknown as Promise<Pair>, taken: [], waiting: 0, asked: null, gone: false };
            anew.done = this.pair(video, audio, sq, !!made, anew);
            this.joints.push(anew);
            // (failed: asked anew by the next ask for it)
            anew.done.then(null, function () { self.drop(anew); });
            joint = anew;
        }
        var mine = joint;
        mine.taken[which] = true;
        mine.waiting++;
        if (mine.taken[0] && mine.taken[1]) {
            this.drop(mine);
        }
        var itag = sound ? audio.itag : video.itag;
        return new Promise<Got>(function (resolve, reject) {
            var left = false;
            if (started) {
                started({ abort: function () {
                    if (left) {
                        return;
                    }
                    left = true;
                    reject('abort');
                    // (the other track may still wait for it: let go once neither does)
                    if (--mine.waiting <= 0) {
                        mine.gone = true;
                        self.drop(mine);
                        if (mine.asked) {
                            mine.asked.abort();
                        }
                    }
                } });
            }
            mine.done.then(function (pair) {
                if (!left) {
                    left = true;
                    mine.waiting--;
                    resolve({ data: pair.data[itag], head: pair.head, other: other || !!pair.came });
                }
            }, function (e) {
                if (!left) {
                    left = true;
                    mine.waiting--;
                    reject(e);
                }
            });
        });
    }

    private drop(joint: Joint): void {
        this.joints = this.joints.filter(function (j) { return j !== joint; });
    }

    /** Segment sq of both tracks: asked until an answer brings it (see the file's head) */
    private pair(video: Format, audio: Format, sq: number, made: boolean, joint: Joint): Promise<Pair> {
        var self = this;
        var began = Date.now();
        var quick = 0;
        var attempt = function (): Promise<Pair> {
            if (joint.gone) {
                return Promise.reject('abort');
            }
            // (it came with an earlier answer)
            var spare = self.spare[sq];
            if (spare && spare[video.itag] && spare[audio.itag]) {
                delete self.spare[sq];
                return Promise.resolve({ head: self.head, data: spare, came: true });
            }
            if (sq < self.from) {
                return Promise.reject('behind');
            }
            // Asked from the window's end where that is told and the segment lies past it (no further than the server
            // reads ahead); else at the one before it where it is to come (the head's number is the server's latest
            // answer's) or that one is the last whose time the server told and is served; else at its own place (see
            // the file's head). What lies from there to it is named as buffered. (A segment inside a told window is
            // asked as any other: taken as asked from the window's end too, at its own place, it was never asked as
            // following, and a stream that tells its window stood at an ad break's start: the TV, 2026-12-21)
            var coming = self.head >= 0 && sq > self.head;
            var follows = !!self.known && self.known.sq === sq - 1 && sq > self.from;
            var upto = self.behind >= 0 ? Math.max(self.from, self.head - self.behind) : -1;
            var place = upto >= 0 && sq > upto && (sq - upto) * self.segmentMs <= READAHEAD_MS ? upto : coming || follows ? sq - 1 : sq;
            var buffered = place < sq ? [self.has(video, place, sq - 1), self.has(audio, place, sq - 1)] : [];
            var at = self.timeOf(place) + self.segmentMs / 2;
            return self.request(video, audio, BOTH, at, buffered, made && !coming, function (asked) { joint.asked = asked; }).then(function (a) {
                joint.asked = null;
                var data: { [itag: number]: ArrayBuffer } = {};
                var other = false;
                var near = sq + self.near;
                a.segments.forEach(function (g) {
                    if (g.init) {
                        return;
                    }
                    if (g.num === sq) {
                        data[g.itag] = g.data.buffer as ArrayBuffer;
                        return;
                    }
                    other = true;
                    if (g.num > sq && g.num <= near) {
                        (self.spare[g.num] = self.spare[g.num] || {})[g.itag] = g.data.buffer as ArrayBuffer;
                    }
                });
                if (data[video.itag] && data[audio.itag]) {
                    return { head: self.head, data: data };
                }
                // (an ad break's cue point is a reason only where it came instead of the segments: during a break every
                // answer lists it, beside the segment that came)
                var why = a.redirect ? 'another address' : other ? 'another segment came' : a.ads.length ? 'an ad break\'s cue point' : '';
                // (what came instead, and where it was asked: the stream's time each segment starts, against the measure,
                // and the segment named as had)
                var came = other ? a.segments.filter(function (g) { return !g.init; }).slice(0, 2).map(function (g) {
                    return ' ' + g.num + ' (' + g.itag + ') at ' + g.startMs;
                }).join(',') + '; asked at ' + Math.round(at) + (place < sq ? ' after ' + (sq - 1) : '') + ', head ' + (a.live ? a.live.head + ' at ' + a.live.headMs : '-') : '';
                note('live sabr', 'segment ' + sq + ' did not come' + (why ? ': ' + why + came : coming ? ' yet' : ''));
                if (why && ++quick <= AGAIN) {
                    return attempt();
                }
                if (Date.now() - began >= TIMEOUT_MS) {
                    throw 'network';
                }
                return new Promise<Pair>(function (resolve) {
                    setTimeout(function () { resolve(attempt()); }, Math.max(a.backoffMs, EMPTY_MS));
                });
            });
        };
        return attempt();
    }

    /** Segment sq's start in the stream's own time (ms), counted from the last one the server told the time of */
    private timeOf(sq: number): number {
        var known = this.known;
        return known ? Math.max(0, known.ms + (sq - known.sq) * this.segmentMs) : 0;
    }

    /** Segments first to last of f as ones the request has */
    private has(f: Format, first: number, last: number): BufferedRange {
        // (a Format is its own FormatId: itag, lmt, xtags)
        return { format: f, startMs: this.timeOf(first), durationMs: (last - first + 1) * this.segmentMs, firstSegment: first, lastSegment: last };
    }

    /** One request at playerMs (the stream's own time) for tracks, and what its answer tells beyond its segments taken
     * note of: the cookie and contexts to send back, the head, a segment's time, the ad breaks, another address */
    private request(video: Format, audio: Format, tracks: number, playerMs: number, buffered: BufferedRange[], made: boolean,
        started?: (asked: Asked) => void): Promise<SabrAnswer> {
        var self = this;
        return new Promise<SabrAnswer>(function (resolve, reject) {
            var gone = false;
            var xhr: XMLHttpRequest | null = null;
            if (started) {
                started({ abort: function () {
                    gone = true;
                    if (xhr) {
                        xhr.abort();
                    } else {
                        reject('abort');
                    }
                } });
            }
            // Sent from youtube.com's page, as its own player's (and sabr-engine.ts's)
            youtubePage().then(function (w) {
                if (gone) {
                    return;
                }
                var sent = self.kept.sent();
                var body = sabrRequest({
                    playerMs: playerMs,
                    tracks: tracks,
                    video: video,
                    audio: audio,
                    height: video.height,
                    audioTrack: audio.track || '',
                    drc: !!audio.drc,
                    initialized: [],
                    buffered: buffered,
                    config: self.config,
                    client: self.sabr.client,
                    cookie: self.kept.cookie,
                    contexts: sent.contexts,
                    unsent: sent.unsent,
                    ads: self.ads
                });
                // (the playback it is asked in: a renewal starts another)
                var playback = self.kept;
                var used = onNetwork(self.url) + '&rn=' + (++self.rn);
                var x = xhr = fakedRequest() || new (w as unknown as { XMLHttpRequest: typeof XMLHttpRequest }).XMLHttpRequest();
                x.open('POST', used, true);
                x.responseType = 'arraybuffer';
                x.timeout = TIMEOUT_MS;
                x.onload = function () {
                    // (asked before a renewal, whatever its status: its cookie, its address and its failures, a 403
                    // included, are the old playback's, the ask goes again in the new one)
                    if (playback !== self.kept) {
                        reject('network');
                        return;
                    }
                    if (x.status === 403) {
                        reject(403);
                        return;
                    }
                    if (x.status < 200 || x.status >= 300 || !x.response) {
                        reject(x.status || 'network');
                        return;
                    }
                    var reader = new SabrReader();
                    reader.push(new Uint8Array(x.response as ArrayBuffer));
                    var a = reader.answer;
                    self.take(a, video.itag);
                    // (new streams wanted as the engine's own fetch tells them: 403)
                    var fault = sabrFault(a, self.sabr);
                    if (fault) {
                        reject(fault === 'expired' ? 403 : fault);
                    } else {
                        resolve(a);
                    }
                };
                onLost(x, used, function () { reject('moved'); }, function () { reject('network'); }, made);
                x.ontimeout = function () { reject('network'); };
                x.onabort = function () { reject('abort'); };
                x.send(body);
            }, function () {
                reject('network');
            });
        });
    }

    /** What an answer tells beyond its segments */
    private take(a: SabrAnswer, picture: number): void {
        var self = this;
        this.kept.take(a);
        if (a.redirect) {
            this.url = a.redirect;
            this.sabr.url = a.redirect;
        }
        if (a.live && a.live.head > 0) {
            this.head = Math.max(this.head, a.live.head);
            this.known = { sq: a.live.head, ms: a.live.headMs };
            // (by the head's time: a window's start on a segment's start lies a few microseconds off it. Only ever raised,
            // as a live window's start moves, and never past the head)
            if (a.live.fromMs >= 0) {
                this.from = Math.max(this.from, Math.min(a.live.head, a.live.head + Math.ceil((a.live.fromMs - a.live.headMs) / this.segmentMs - 0.01)));
            }
            // (back to the segment its end lies in)
            if (a.live.toMs >= 0) {
                this.behind = Math.max(0, -Math.floor((a.live.toMs - a.live.headMs) / this.segmentMs + 0.01));
            }
        }
        a.segments.forEach(function (g) {
            if (g.init) {
                return;
            }
            // (the head the server names lags what it sends: a segment waited for comes with the head still told as
            // one or two before it, seen on the TV 2026-11-30; a segment that came is made)
            self.head = Math.max(self.head, g.num);
            // (a segment of the picture's: its start is the stream's time to the millisecond; the sound's lies a frame off)
            if (g.itag === picture || !self.known) {
                self.known = { sq: g.num, ms: g.startMs };
            }
        });
        if (a.adsOver.length) {
            this.ads = this.ads.filter(function (ad) { return a.adsOver.indexOf(ad.id) < 0; });
        }
        a.ads.forEach(function (ad) {
            if (!self.ads.some(function (one) { return one.id === ad.id; })) {
                note('live sabr', 'an ad break of ' + Math.round(ad.durationMs / 1000) + ' s: no ad asked for');
                self.ads.push(ad);
            }
        });
        if (this.ads.length > ADS) {
            this.ads = this.ads.slice(-ADS);
        }
    }
}
