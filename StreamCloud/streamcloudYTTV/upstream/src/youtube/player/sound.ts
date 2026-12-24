// The sound while the pace is other than normal (pace.ts): the pipeline then has no audio buffer (the TV's Media
// Source would play the sound at the video's media pace, its pitch with it), and the engines' audio appends go to
// this stand-in, which has the surface of a SourceBuffer they use (appendBuffer, remove, abort, updating, buffered,
// the append window and offset, updateend) and keeps its own book of what is appended, in content time.
//
// What is about to play (AHEAD_S of the clock ahead of the picture, no more) is decoded by Web Audio's
// decodeAudioData (Chrome 38's takes AAC in fragmented MP4: init and fragments in one buffer, 10 s in ~330 ms on its
// own thread; not Opus, so the player takes AAC while paced: api/streams.ts audioOf): a run's first second alone, so
// its sound comes soon after a start or a jump, then the rest of each segment, each behind the last frames of the one
// before (its decoder then has the past: no tick at the join), its own samples taken from the end of what comes. A run
// is stretched with its pitch kept in a worker (stretch.ts) as one, a second at a time, and each second played by one
// AudioBufferSourceNode on the app's one AudioContext, made and started ahead (PLAN_S) at the clock time the video
// shows its content (media time = content / s), by the video's clock as fitted from the moments its time changes
// (clock.ts: one reading of it is up to ~0.3 s off on this TV). Each node after the first joins the one before to the
// sample, the fit's error taken out at the joins by the node's rate a hair off 1, not by a jump; a node that joins
// none fades in, one stopped fades out. Nothing per frame, a node a second, the time update's look (4 a second, the
// element's own event) for the clock and the next pieces. Pause, seek, stall and end stop the nodes and let go of the
// output; playing again starts them from where the video stands.

import { fragmentTimes, framesBetween, soundBoxes, soundScale } from './containers.js';
import { pace, timeOf } from './pace.js';
import { note } from './play-log.js';
import { stretchKit, stretchScript, stretchWorker } from './stretch.js';
import { ContextTime, fine, MediaClock, READ_MS, READ_SPREAD_MS } from './clock.js';

/** Sound is decoded and stretched this far ahead of the picture (s of the clock) */
var AHEAD_S = 6;
/** The sound's output against the picture (s; + later; __meetube.soundOffset(ms) sets it live): Web Audio's sound
 * reaches the screen's speakers later than the picture the TV's own pipeline keeps the sound of a video with, by its
 * output's latency (Chrome 38 on Linux: a buffer of some tens of ms) and the TV's sound path; the webOS 6 TVs of another
 * app like this one needed ~-0.23 s, of which the element's time read as it steps (~0.1 s late, as this app no longer
 * reads it: clock.ts) was part. On the TV (2026-11-27) at 0 the sound came after the mouth; -0.15 by eye was near, the
 * fit then by time updates alone in the context's time as read, which read the video ~25 ms on and the context ~35 ms
 * behind (the sound ~60 ms early): -0.21 the same place by the fit as it is now (clock.ts). To be set by eye there */
var OUTPUT_OFFSET_S = -0.21;
/** The sound against the video's clock (MediaClock's fit, s): an error under DEAD_S is left; above it, taken out at
 * the joins of pieces by their rate, RATE_MOST at most (5 ms in a second: a pitch a twelfth of a semitone off for that
 * second, not heard); over BIG_S for BIG_MS, the sound starts anew from the fit, as it does while the fit after a start
 * (a seek, a stall) has fewer than SURE_POINTS points (~3 s: a first fit, of 3, is off by up to ~60 ms) and finds it over
 * SETTLE_S off. On the TV (2026-11-27, 1.5x, 2 min) the fit within ~11 ms of the picture (95 %), the sound within -18
 * to +11 ms of it (90 %); a start's sound, set by its first fit, began 56 ms early and took ~10 s at 5 ms a second to
 * come in. BIG_S holds in the test's harsher model of the clock (tests/youtube-pace.test.mjs), not started anew there */
var DEAD_S = 0.015;
var RATE_MOST = 0.005;
var BIG_S = 0.08;
var BIG_MS = 1000;
/** An error this large (s) is no noise of the fit: the sound starts anew from it at once (a context's clock that stood,
 * WAKE) */
var HUGE_S = 0.25;
var SETTLE_S = 0.05;
var SURE_POINTS = 15;
/** Pieces are started this far ahead of the clock (s): a time update comes every 0.25 s, the fit's error is taken out
 * on a piece not yet started */
var PLAN_S = 1.5;
/** A fragment that begins within this of where the last ended continues it (s) */
var JOIN_S = 0.03;
/** A run started where the video stands begins this much before it (s): the stretch's first half frame fades in */
var LEAD_S = 0.05;
/** Stretched sound is kept this long behind the picture (s of content), then let go */
var BEHIND_S = 1;
/** A run's first decode is this much of its segment (s of content): its sound comes after decoding that, not a whole
 * segment (10 s of AAC took the TV ~330 ms); a decode that goes on from the one before takes BEFORE_S of that one's end
 * before it, for its decoder's past (AAC's frames overlap their neighbours), not all of it */
var FIRST_S = 1;
var BEFORE_S = 0.1;
/** A node that joins none fades in, one stopped fades out, over this (s): a cut in the wave is a click */
var FADE_S = 0.005;

/** Sets the sound's output against the picture (ms; + later) live, the sound playing started anew by it (DevTools:
 * __meetube.soundOffset) */
export function soundOffset(ms: number): number {
    OUTPUT_OFFSET_S = ms / 1000;
    if (shown) {
        shown.retime();
    }
    return ms;
}

interface Part {
    /** Its times as appended, and the part of them that is kept (append window, later appends over it) (content s) */
    start: number;
    end: number;
    from: number;
    to: number;
    bytes: Uint8Array;
    init: Uint8Array;
    /** Its track's timescale, and the offset its times were appended at (content s: its own times are less that) */
    scale: number;
    shift: number;
}

/** What a decode takes of a part: its frames' times (content s) and their bytes (the part's, or a fragment of their own
 * cut from it: containers.ts framesBetween) */
interface Chunk {
    part: Part;
    start: number;
    end: number;
    bytes: Uint8Array;
}

/** A second or so of stretched sound: the content times it plays, its node while one is started */
interface Piece {
    from: number;
    to: number;
    buffer: AudioBuffer;
    node: AudioBufferSourceNode | null;
    /** Its node's own gain, for its fades */
    fade: GainNode | null;
}

/** For DevTools (__meetube.sound): decodes and their ms, the worker's ms per second of output, nodes started, resyncs (and
 * jumps: an error over HUGE_S), the context's time found stopped (WAKE) */
export var soundStats = { decodes: 0, decodeMs: 0, stretched: 0, stretchMs: 0, nodes: 0, nudges: 0, settles: 0, resyncs: 0, jumps: 0, failed: 0, wakes: 0 };

/** The app's one AudioContext (null: none here), made at the first paced video: a context lives as long as the page on
 * Chrome 38 (no close, no suspend), so one is made in all (nothing else in the app has one: Stable volume and Voice
 * boost are YouTube's own copies of the sound, no Web Audio). With no paced sound playing nothing is connected to it:
 * its audio thread then mixes silence for its output alone.
 * WAKE: on the 2017 TV (webOS 3.9, 2026-11-27) a context's time stops ~1-3 s after the last of its sources has ended,
 * and goes on only when a source starts at or before the time it stopped at (one started later waits for a time that
 * never comes): seen in a context of its own (a source played and ended, the output let go and taken again) and in the
 * app's after a jump back (the sound's next pieces planned ahead of a stopped time: it stood up to 6 s, and the sound
 * with it). A time update that finds it standing (clock.ts ContextTime: unchanged for 0.2 s as read) while the video
 * plays starts a blip (a frame of silence) at once, once for the time it stands at (a time that never goes on is not
 * woken again and again); the sound is neither started nor judged by a time that stands, it waits for it to go on */
var context: AudioContext | null = null;
var contextTried = false;
var blip: AudioBuffer | null = null;
/** The context's time last woken at (NaN: none) */
var woken = NaN;
/** Its time against the page's fine clock (clock.ts) */
var contextTime = new ContextTime();

function audioContext(): AudioContext | null {
    if (!contextTried) {
        contextTried = true;
        try {
            var Made = (window as any).AudioContext || (window as any).webkitAudioContext;
            context = Made ? new Made() : null;
        } catch (e) {
            context = null;
        }
        if (!context) {
            note('sound', 'no Web Audio: a paced video plays without sound');
        }
    }
    return context;
}

/** One worker for the stretch, made from its code's text (a blob's address, kept: the app's files need no second
 * script, and Android's web view starts no worker from them) the first time; null: none, the stretch then runs here.
 * Ended IDLE_MS after the last stand-in closed (the speed normal again: its state and isolate not held through every
 * video after), made anew by the next */
var worker: Worker | null = null;
var workerTried = false;
var workerUrl = '';
var standIns = 0;
var idleTimer = 0;
var IDLE_MS = 60000;
/** Who hears its answers (the stand-in in use) */
var hearer: ((m: any) => void) | null = null;
/** The last run's number, on across stand-ins: the one worker keeps its run from one to the next, so a new stand-in's
 * first run taken for the old one would wait one decode and stretch more for its first sound */
var runs = 0;
/** The stand-in whose clock the player shows the time by (the latest made, until it is closed) */
var shown: SoundStandIn | null = null;

/** For DevTools (__meetube.soundNow()): the sound playing's clocks and place (null: none) */
export function soundNow(): object | null {
    return shown ? shown.probe() : null;
}

/** Where the video plays, in content seconds, as the player shows it: while paced by the video's fitted clock
 * (clock.ts), which moves on evenly, where the element's own time steps every ~200 ms and lies by up to ~0.3 s (times
 * the pace: at 4x the time and the bar jumped by a second and stood); else, and at normal speed, the element's time */
export function shownTime(v: HTMLVideoElement): number {
    if (pace() === 1 || !shown) {
        return timeOf(v);
    }
    var t = shown.clockTime();
    return t === t ? t : timeOf(v);
}

function stretcher(): Worker | null {
    if (!workerTried) {
        workerTried = true;
        try {
            worker = new Worker(workerUrl = workerUrl || URL.createObjectURL(new Blob([stretchScript()], { type: 'application/javascript' })));
            worker.onmessage = function (e) {
                if (hearer) {
                    hearer(e.data);
                }
            };
            worker.onerror = function () {
                note('sound', 'the stretch worker failed: the stretch runs on the page');
                worker = null;
                // (the stand-in in use too: what it posted is lost with the worker, its run starts anew here)
                if (shown) {
                    shown.onPage();
                }
            };
        } catch (e) {
            worker = null;
        }
    }
    return worker;
}

export class SoundStandIn {
    updating = false;
    timestampOffset = 0;
    appendWindowStart = 0;
    appendWindowEnd = Infinity;
    private ears: { [type: string]: EventListener[] } = {};
    private timer = 0;
    /** Bytes of a box not whole yet */
    private pending: Uint8Array | null = null;
    private init: Uint8Array | null = null;
    private scale = 0;
    private trex = 0;
    /** What is appended, by time */
    private parts: Part[] = [];
    /** The ranges they cover (buffered), made anew only when they change */
    private starts: number[] = [];
    private ends: number[] = [];
    private ranges: { length: number; start: (i: number) => number; end: (i: number) => number };
    private dirty = false;
    /** The run of sound decoded and stretched: its number (answers of another are dropped), the content time its first
     * sample is at, where its input ends (-1: none yet), and its last part (decoded before the next one) */
    private run = ++runs;
    private runFrom = 0;
    private runTo = -1;
    private runLast: Chunk | null = null;
    private runRate = 48000;
    private runS = 1;
    private decoding = false;
    /** The worker's arrays back from it, read into next */
    private spare: Float32Array[] = [];
    private pieces: Piece[] = [];
    /** The clock against the video: the context's time and the element's media time at the same moment (-1: not
     * playing) */
    private at0 = 0;
    private media0 = -1;
    /** The video's clock fitted (MediaClock), the sound's error against it, since when it is big (-1: not) */
    private clock = new MediaClock();
    private err = 0;
    private bigSince = -1;
    /** The clock's next reading (READ_MS; 0: none waits), and its function */
    private reader = 0;
    private readNext: () => void;
    /** The last piece started: its content end, and its clock end (0: none) */
    private lastTo = -1;
    private lastEnd = 0;
    /** The sound is connected to the output, and the last node fading out (null: none) */
    private plugged = false;
    private fading: AudioBufferSourceNode | null = null;
    private gain: GainNode | null = null;
    private closed = false;
    private heard: (m: any) => void;
    private here: { onmessage: ((e: MessageEvent) => void) | null; postMessage: (m: unknown) => void } | null = null;
    private onEvent: (e: Event) => void;

    constructor(private video: HTMLVideoElement) {
        var self = this;
        this.ranges = {
            length: 0,
            start: function (i: number) { self.tidy(); return self.starts[i]; },
            end: function (i: number) { self.tidy(); return self.ends[i]; }
        };
        var ctx = audioContext();
        if (ctx) {
            // (connected only while the sound plays: anchor, silence)
            this.gain = ctx.createGain();
            this.loudness();
        }
        this.heard = function (m) { self.answer(m); };
        standIns++;
        clearTimeout(idleTimer);
        if (!stretcher()) {
            this.onPage();
        }
        this.readNext = function () {
            clearTimeout(self.reader);
            self.reader = 0;
            if (context && !self.closed && self.plays()) {
                self.read(context);
                self.reader = setTimeout(self.readNext, READ_MS + Math.random() * READ_SPREAD_MS);
                // (a start's sound as soon as the clock has its first fit, not at the time update after it)
                var fit = self.fit();
                if (self.media0 < 0 && fit === fit && !contextTime.stood()) {
                    self.anchor();
                }
            }
        };
        this.onEvent = function (e) { self.event(e.type); };
        EVENTS.forEach(function (type) { video.addEventListener(type, self.onEvent); });
        shown = this;
    }

    /** The stretch on this thread, answering as the worker would (no worker, or it failed: a run begun is begun anew,
     * from where the video stands) */
    onPage(): void {
        var self = this;
        if (!this.here) {
            var scope = this.here = { onmessage: null as ((e: MessageEvent) => void) | null, postMessage: function (m: unknown) { self.answer(m); } };
            stretchWorker(stretchKit(), scope);
        }
        if (this.runTo >= 0) {
            this.newRun();
            this.feed();
        }
    }

    /** The video's time by its fitted clock now (content s; NaN: no fit, or it does not play) */
    clockTime(): number {
        var fit = this.clock.offset();
        return fit === fit && this.plays() ? (fine() + fit) * pace() : NaN;
    }

    // The SourceBuffer's surface

    get buffered(): TimeRanges {
        this.tidy();
        this.ranges.length = this.starts.length;
        return this.ranges as unknown as TimeRanges;
    }

    appendBuffer(data: ArrayBuffer | ArrayBufferView): void {
        this.updating = true;
        var bytes = data instanceof ArrayBuffer ? new Uint8Array(data) : new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
        var all = this.pending ? joined([this.pending, bytes]) : bytes;
        var got = soundBoxes(all);
        for (var i = 0; i < got.boxes.length; i++) {
            var box = got.boxes[i];
            if (box.init) {
                // (a copy: the engine's bytes are its own)
                this.init = new Uint8Array(box.bytes);
                var sc = soundScale(this.init);
                this.scale = sc.scale;
                this.trex = sc.trex;
            } else if (this.init && this.scale) {
                var times = fragmentTimes(box.bytes, this.trex);
                var start = times[0] / this.scale + this.timestampOffset;
                var end = start + times[1] / this.scale;
                this.add({ start: start, end: end, from: Math.max(start, this.appendWindowStart), to: Math.min(end, this.appendWindowEnd),
                    bytes: new Uint8Array(box.bytes), init: this.init, scale: this.scale, shift: this.timestampOffset });
            }
        }
        this.pending = got.used < all.length ? new Uint8Array(all.subarray(got.used)) : null;
        this.done();
        this.feed();
    }

    remove(from: number, to: number): void {
        this.updating = true;
        this.cut(from, to);
        this.done();
    }

    abort(): void {
        this.pending = null;
        if (this.updating) {
            clearTimeout(this.timer);
            this.updating = false;
            this.fire('abort');
            this.fire('updateend');
        }
    }

    addEventListener(type: string, f: EventListener): void {
        (this.ears[type] || (this.ears[type] = [])).push(f);
    }

    removeEventListener(type: string, f: EventListener): void {
        var list = this.ears[type] || [];
        var at = list.indexOf(f);
        if (at >= 0) {
            list.splice(at, 1);
        }
    }

    /** Let go with its pipeline: nodes stopped, nothing more decoded, the video no longer listened to */
    close(): void {
        var self = this;
        if (!this.closed && --standIns === 0 && worker) {
            idleTimer = setTimeout(function () {
                if (!standIns && worker) {
                    worker.terminate();
                    worker = null;
                    workerTried = false;
                }
            }, IDLE_MS) as unknown as number;
        }
        this.closed = true;
        clearTimeout(this.timer);
        clearTimeout(this.reader);
        this.silence();
        this.pieces = [];
        this.parts = [];
        EVENTS.forEach(function (type) { self.video.removeEventListener(type, self.onEvent); });
        if (this.gain) {
            this.gain.disconnect();
            this.gain = null;
        }
        if (hearer === this.heard) {
            hearer = null;
        }
        if (shown === this) {
            shown = null;
        }
    }

    /** The append or removal ends a moment later, as a SourceBuffer's does */
    private done(): void {
        var self = this;
        clearTimeout(this.timer);
        this.timer = setTimeout(function () {
            self.updating = false;
            self.fire('updateend');
        }, 0) as unknown as number;
    }

    private fire(type: string): void {
        var list = (this.ears[type] || []).slice();
        var e = { type: type, target: this } as unknown as Event;
        for (var i = 0; i < list.length; i++) {
            list[i](e);
        }
    }

    /** A part in by its time: what it covers of those before is theirs no more (as a buffer's later media replaces
     * what it had there) */
    private add(p: Part): void {
        if (p.to - p.from <= 0) {
            return;
        }
        this.cut(p.from, p.to);
        var i = 0;
        while (i < this.parts.length && this.parts[i].from < p.from) {
            i++;
        }
        this.parts.splice(i, 0, p);
        this.dirty = true;
    }

    /** What lies between from and to taken out of the parts */
    private cut(from: number, to: number): void {
        this.parts = this.parts.filter(function (p) {
            if (p.to <= from || p.from >= to) {
                return true;
            }
            if (p.from < from) {
                p.to = from;
            } else {
                p.from = to;
            }
            return p.to - p.from > 0.001;
        });
        this.dirty = true;
    }

    /** The ranges anew after a change (parts that join count as one) */
    private tidy(): void {
        if (!this.dirty) {
            return;
        }
        this.dirty = false;
        var starts: number[] = [];
        var ends: number[] = [];
        for (var i = 0; i < this.parts.length; i++) {
            var p = this.parts[i];
            var last = ends.length - 1;
            if (last >= 0 && p.from <= ends[last] + JOIN_S) {
                ends[last] = Math.max(ends[last], p.to);
            } else {
                starts.push(p.from);
                ends.push(p.to);
            }
        }
        this.starts = starts;
        this.ends = ends;
    }

    // Decoding and stretching ahead

    /** The content time the video stands at */
    private now(): number {
        return this.video.currentTime * pace();
    }

    /** Decodes the next part the sound needs, if it is in and within AHEAD_S of the picture (one at a time) */
    private feed(): void {
        var ctx = context;
        if (this.closed || this.decoding || !ctx) {
            return;
        }
        var now = this.now();
        var s = pace();
        // Not where the run is (a jump, a new start): a new run from where the video stands. Behind the run's sound still
        // held is not where it is: what has played is let go (look), so a jump back within the run would wait silent
        // for its pieces held (on the TV, 2026-11-27, ~5 s after a jump back of 10 at 1.5x)
        var held = this.pieces.length ? this.pieces[0].from : this.runFrom;
        if (this.runTo >= 0 && (now < held - LEAD_S || now > this.runTo + JOIN_S || Math.abs(s / this.runS - 1) > 0.001)) {
            this.newRun();
        }
        var reach = now + AHEAD_S * s;
        if (this.runTo >= reach) {
            return;
        }
        var from = this.runTo < 0 ? Math.max(0, now - LEAD_S) : this.runTo;
        var part: Part | null = null;
        for (var i = 0; i < this.parts.length && !part; i++) {
            var p = this.parts[i];
            if (p.from <= from + JOIN_S && p.to > from + JOIN_S) {
                part = p;
            }
        }
        if (part) {
            this.decode(part, this.runTo < 0 ? Math.max(part.from, from) : from);
        }
    }

    private newRun(): void {
        this.run = ++runs;
        this.runTo = -1;
        this.runLast = null;
        // (the nodes alone: the sound stays set to the clock, the new run's pieces start as they come)
        this.stopNodes();
        this.pieces = [];
    }

    /** Decodes part from from on (a run's first: FIRST_S of it, so its sound comes after that much decoding, not a whole
     * segment's), behind BEFORE_S of the run's last chunk where it continues it (its decoder then has the past: no tick
     * at the join), and hands its samples to the stretch */
    private decode(part: Part, from: number): void {
        var self = this;
        var ctx = context as AudioContext;
        var run = this.run;
        var first = this.runTo < 0;
        var cut = framesBetween(part.bytes, from - part.shift, first ? from + FIRST_S - part.shift : Infinity, part.scale);
        var chunk: Chunk = cut ? { part: part, start: cut.start / part.scale + part.shift, end: cut.end / part.scale + part.shift, bytes: cut.bytes } :
            { part: part, start: part.start, end: part.end, bytes: part.bytes };
        var last = this.runLast;
        var behind = !first && last && last.part.init === part.init && Math.abs(last.end - chunk.start) < JOIN_S ? last : null;
        var past = behind ? framesBetween(behind.bytes, behind.end - BEFORE_S - behind.part.shift, Infinity, behind.part.scale) : null;
        var before = past ? past.bytes : behind ? behind.bytes : null;
        var bytes = joined(before ? [part.init, before, chunk.bytes] : [part.init, chunk.bytes]);
        this.decoding = true;
        var t0 = Date.now();
        var failed = function (): void {
            self.decoding = false;
            soundStats.failed++;
            note('sound', 'not decoded: ' + chunk.start.toFixed(2) + '-' + chunk.end.toFixed(2));
            // (on from after it: its time is silent)
            if (run === self.run) {
                self.runTo = Math.min(part.to, chunk.end);
                self.runLast = null;
                self.feed();
            }
        };
        try {
            var asked = ctx.decodeAudioData(bytes.buffer as ArrayBuffer, function (audio) {
                soundStats.decodes++;
                soundStats.decodeMs += Date.now() - t0;
                self.decoding = false;
                if (self.closed || run !== self.run) {
                    self.feed();
                    return;
                }
                self.decoded(chunk, from, audio);
                self.feed();
            }, failed) as unknown as { then?: (ok: () => void, no: () => void) => void } | undefined;
            // (a newer engine's promise as well as the callbacks: its refusal caught, the failure told by the callback, no
            // error left in the console)
            if (asked && asked.then) {
                asked.then(function () { return undefined; }, function () { return undefined; });
            }
        } catch (e) {
            failed();
        }
    }

    /** A chunk's decoded sound to the stretch: its samples are the last of what came (sample i at the chunk's end less
     * (length - i) / rate: a decoder trims its first frame, and the frames before come first), from from to its part's
     * kept end */
    private decoded(chunk: Chunk, from: number, audio: AudioBuffer): void {
        var rate = audio.sampleRate;
        var total = audio.length;
        var to = Math.min(chunk.part.to, chunk.end);
        var i0 = Math.max(0, Math.min(total, total + Math.round((from - chunk.end) * rate)));
        var i1 = Math.max(i0, Math.min(total, total + Math.round((to - chunk.end) * rate)));
        var length = i1 - i0;
        if (this.runTo < 0) {
            this.runFrom = chunk.end - (total - i0) / rate;
            this.runRate = rate;
            this.runS = pace();
        }
        this.runTo = to;
        this.runLast = chunk;
        if (!length) {
            return;
        }
        var input: Float32Array[] = [];
        for (var c = 0; c < audio.numberOfChannels; c++) {
            // (read into the arrays the worker gave back where they are large enough)
            var into = this.spare[c] && this.spare[c].length >= length ? this.spare[c] : new Float32Array(Math.max(length, Math.round(rate * 12)));
            into.set(audio.getChannelData(c).subarray(i0, i1));
            input.push(into);
        }
        this.spare = [];
        hearer = this.heard;
        var m = { run: this.run, rate: rate, s: this.runS, input: input, length: length };
        var w = worker;
        if (w) {
            w.postMessage(m, input.map(function (x) { return x.buffer; }));
        } else if (this.here && this.here.onmessage) {
            this.here.onmessage({ data: m } as MessageEvent);
        }
    }

    /** The stretch's answer: a second of sound to play, or the input's arrays back */
    private answer(m: any): void {
        if (m.spent) {
            this.spare = m.spent;
            return;
        }
        var ctx = context;
        if (this.closed || m.run !== this.run || !ctx) {
            return;
        }
        soundStats.stretched += m.output[0].length / this.runRate;
        soundStats.stretchMs += m.ms;
        var out: Float32Array[] = m.output;
        var buffer = ctx.createBuffer(out.length, out[0].length, this.runRate);
        for (var c = 0; c < out.length; c++) {
            buffer.getChannelData(c).set(out[c]);
        }
        var per = this.runS / this.runRate;
        var piece: Piece = { from: this.runFrom + m.at * per, to: this.runFrom + (m.at + out[0].length) * per, buffer: buffer, node: null, fade: null };
        this.pieces.push(piece);
        this.schedule();
    }

    // Playing against the video's clock

    private event(type: string): void {
        if (this.closed) {
            return;
        }
        if (type === 'timeupdate') {
            this.look();
        } else if (type === 'volumechange') {
            this.loudness();
        } else if (type === 'playing' || type === 'seeked') {
            this.feed();
            this.anchor();
        } else {
            // pause, seeking, waiting, emptied, ended: the clock stops or jumps, its fit starts afresh
            this.silence();
            this.clock.reset();
        }
    }

    /** Whether the video plays (its clock runs) */
    private plays(): boolean {
        var v = this.video;
        return !v.paused && !v.seeking && v.readyState >= 3;
    }

    /** The sound started anew from the video's clock as it is now (another output offset: soundOffset) */
    retime(): void {
        if (this.media0 >= 0) {
            this.anchor();
        }
    }

    /** The sound from where the video stands, if it plays: by the clock's fit where it has one (MediaClock, clock.ts),
     * else by the element's time (a reading up to ~0.3 s off: the fit takes over once it has its points, settle). The
     * nodes playing fade out as the new ones fade in */
    private anchor(): void {
        var ctx = context;
        this.stopNodes();
        this.media0 = -1;
        if (!ctx || !this.gain || !this.plays()) {
            this.unplug();
            return;
        }
        // (a newer engine makes a context suspended until the page is used: it is, the video plays)
        var held = ctx as unknown as { state?: string; resume?: () => unknown };
        if (held.state === 'suspended' && held.resume) {
            var resumed = held.resume() as { then?: (ok: () => void, no: () => void) => void } | undefined;
            if (resumed && resumed.then) {
                resumed.then(function () { return undefined; }, function () { return undefined; });
            }
        }
        var now = this.read(ctx);
        var fit = this.fit();
        this.reading();
        if (fit !== fit) {
            // (silent until the clock has its first fit, ~1.5 s after a start: the element's time runs up to ~0.5 s
            // ahead of the picture in a start's first ~0.7 s on the TV, clock.ts WARM_S; started at a time update then)
            this.unplug();
            return;
        }
        this.at0 = now;
        this.media0 = now + fit;
        this.bigSince = -1;
        this.err = 0;
        if (!this.plugged) {
            this.plugged = true;
            this.gain.connect(ctx.destination);
        }
        this.schedule();
    }

    /** The pieces due within PLAN_S of the clock started (in order: each joins the one before) */
    private schedule(): void {
        for (var i = 0; i < this.pieces.length; i++) {
            if (!this.pieces[i].node && !this.start(this.pieces[i])) {
                return;
            }
        }
    }

    /** A piece's node, started at the clock time the video shows its content (part way into it if that is past), if
     * that is within PLAN_S; false: not yet. A piece that follows the last one started joins it to the sample, where
     * that one ends (the stretch is one through a run: the samples go on as they were made); the fit's error is taken
     * out there by the piece's own rate, a hair faster or slower (at most RATE_MOST: 5 ms in a second), not by a jump.
     * One that joins none (a start, a jump, a new run) fades in over FADE_S */
    private start(p: Piece): boolean {
        var ctx = context;
        if (!ctx || this.media0 < 0 || p.node || !this.gain) {
            return true;
        }
        var now = ctx.currentTime;
        var joins = Math.abs(p.from - this.lastTo) < 0.01 && this.lastEnd > now;
        var when = joins ? this.lastEnd : this.at0 + (p.from / pace() - this.media0) + OUTPUT_OFFSET_S;
        if (when > now + PLAN_S) {
            return false;
        }
        var length = p.buffer.duration;
        var rate = 1;
        if (joins && Math.abs(this.err) > DEAD_S) {
            rate = 1 + Math.max(-RATE_MOST, Math.min(RATE_MOST, this.err / length));
            // (played at rate, its length of sound takes length / rate of the clock: the sound gains on the clock what
            // the error asked, up to RATE_MOST of it)
            var gained = length - length / rate;
            this.media0 += gained;
            this.err -= gained;
            soundStats.nudges++;
        }
        var end = when + length / rate;
        if (end <= now) {
            return true;
        }
        var at = Math.max(now, when);
        var node = ctx.createBufferSource();
        var fade = ctx.createGain();
        node.buffer = p.buffer;
        node.playbackRate.value = rate;
        node.connect(fade);
        fade.connect(this.gain);
        if (!joins) {
            fade.gain.setValueAtTime(0, at);
            fade.gain.linearRampToValueAtTime(1, at + FADE_S);
        }
        node.onended = function () {
            node.disconnect();
            fade.disconnect();
        };
        node.start(at, (at - when) * rate);
        p.node = node;
        p.fade = fade;
        this.lastTo = p.to;
        this.lastEnd = end;
        soundStats.nodes++;
        return true;
    }

    /** Every node stopped, and the sound let go of the output once they have faded (the sound waits for the video to
     * play) */
    private silence(): void {
        this.media0 = -1;
        this.stopNodes();
        this.unplug();
    }

    /** The sound let go of the output: at once with no node fading, else as the last one that fades ends (its own
     * event: no timer) */
    private unplug(): void {
        var self = this;
        var fading = this.fading;
        if (!fading) {
            if (this.plugged && this.gain) {
                this.gain.disconnect();
            }
            this.plugged = false;
            return;
        }
        var was = fading.onended as ((e: Event) => void) | null;
        fading.onended = function (e: Event) {
            if (was) {
                was(e);
            }
            if (self.media0 < 0 && self.fading === fading && self.gain && self.plugged) {
                self.gain.disconnect();
                self.plugged = false;
            }
        };
    }

    /** The nodes stopped, each faded out over FADE_S (a cut in the wave is a click) */
    private stopNodes(): void {
        var ctx = context;
        var now = ctx ? ctx.currentTime : 0;
        this.lastTo = -1;
        this.lastEnd = 0;
        this.fading = null;
        for (var i = 0; i < this.pieces.length; i++) {
            var p = this.pieces[i];
            var node = p.node;
            if (node && p.fade) {
                var fade = p.fade;
                try {
                    fade.gain.cancelScheduledValues(now);
                    fade.gain.setValueAtTime(fade.gain.value, now);
                    fade.gain.linearRampToValueAtTime(0, now + FADE_S);
                    node.stop(now + FADE_S);
                    this.fading = node;
                } catch (e) {
                    // (one that had ended)
                }
            }
            p.node = null;
            p.fade = null;
        }
    }

    /** The video's clock read: the context's time (returned), the fine clock's, the element's media time */
    private read(ctx: AudioContext): number {
        var now = ctx.currentTime;
        var at = fine();
        contextTime.see(now, at);
        this.clock.see(this.video.currentTime, at);
        return now;
    }

    /** The clock read on at random moments (READ_MS) while the video plays, if it is not */
    private reading(): void {
        if (!this.reader) {
            this.reader = setTimeout(this.readNext, READ_MS + Math.random() * READ_SPREAD_MS);
        }
    }

    /** For DevTools (__meetube.soundNow): the clocks and the sound's place as they are now */
    probe(): object {
        var ctx = context;
        return { context: ctx ? ctx.currentTime : NaN, fine: fine(), lead: contextTime.lead(), clock: this.clock.offset(),
            placed: this.media0 >= 0 ? this.media0 - this.at0 : NaN, err: this.err, offset: OUTPUT_OFFSET_S };
    }

    /** The media time less the context's time (s) by the clock's fit; NaN: no fit yet */
    private fit(): number {
        return this.clock.offset() - contextTime.lead();
    }

    /** At a time update (4 a second while the video plays): the clock's fit (read at moments of its own: READ_MS), the
     * sound's place against it (the error taken out at the next join, or the sound started anew from the fit: while
     * the fit is not yet sure (SURE_POINTS) and finds it over SETTLE_S off, or when it is over BIG_S off for BIG_MS),
     * the pieces due started, more decoded ahead, and what has played let go. A video that plays with no sound
     * started (a start's until the clock's first fit, its playing event before the sound came, or none: a pipeline
     * handed on) is started here */
    private look(): void {
        var ctx = context;
        if (ctx && this.plays()) {
            var now = ctx.currentTime;
            this.reading();
            var fit = this.fit();
            // (the context's time stands while the video plays: WAKE)
            if (contextTime.stood()) {
                if (now !== woken) {
                    woken = now;
                    wake(ctx);
                }
            } else if (this.media0 < 0) {
                this.anchor();
            } else if (fit === fit) {
                this.err = fit - (this.media0 - this.at0);
                var big = Math.abs(this.err) > BIG_S;
                this.bigSince = big ? (this.bigSince < 0 ? now : this.bigSince) : -1;
                var sure = this.clock.points() >= SURE_POINTS;
                var huge = Math.abs(this.err) > HUGE_S;
                if (huge || !sure && Math.abs(this.err) > SETTLE_S || big && now - this.bigSince >= BIG_MS / 1000) {
                    soundStats[huge ? 'jumps' : sure ? 'resyncs' : 'settles']++;
                    note('sound', (huge ? 'off by ' : sure ? 'drifted ' : 'set to the picture\'s clock, ') + Math.round(this.err * 1000) + ' ms: started anew from it');
                    this.anchor();
                } else {
                    this.schedule();
                }
            } else {
                this.schedule();
            }
        }
        this.feed();
        var behind = this.now() - BEHIND_S;
        while (this.pieces.length && this.pieces[0].to < behind) {
            var gone = this.pieces.shift() as Piece;
            if (gone.node) {
                gone.node.disconnect();
            }
        }
    }

    /** The element's volume and mute on the sound */
    private loudness(): void {
        if (this.gain) {
            this.gain.gain.value = this.video.muted ? 0 : this.video.volume;
        }
    }
}

var EVENTS = ['playing', 'seeked', 'pause', 'seeking', 'waiting', 'emptied', 'ended', 'timeupdate', 'volumechange'];

function joined(parts: Uint8Array[]): Uint8Array {
    var size = 0;
    for (var i = 0; i < parts.length; i++) {
        size += parts[i].length;
    }
    var all = new Uint8Array(size);
    for (var at = 0, k = 0; k < parts.length; at += parts[k].length, k++) {
        all.set(parts[k], at);
    }
    return all;
}

/** For tests: the stretch worker and the context made anew */
export function forgetSound(): void {
    worker = null;
    standIns = 0;
    clearTimeout(idleTimer);
    workerTried = false;
    context = null;
    contextTried = false;
    contextTime = new ContextTime();
    blip = null;
    woken = NaN;
    hearer = null;
}

/** The context's time going on again where it stopped (WAKE): a frame of silence started now */
function wake(ctx: AudioContext): void {
    if (!blip) {
        blip = ctx.createBuffer(1, 1, ctx.sampleRate);
    }
    var b = ctx.createBufferSource();
    b.buffer = blip;
    b.connect(ctx.destination);
    b.onended = function () {
        b.disconnect();
    };
    b.start(0);
    soundStats.wakes++;
}
