// The video pipeline (a Media Source on the player's video, with one buffer for video and one
// for audio), kept from one video to the next: tearing one down blocks the app ~950 ms on the
// TV (VP9; ~270 ms for H.264). A stopping engine leaves its pipeline here (paused, emptied); the
// next engine takes it if its formats are of the same kinds (api/streams.ts kindOf), else a
// fresh one opens and replaces it. A pipeline that has played cannot take another video codec
// (the TV's Media Source allows one video buffer: "reached the limit of SourceBuffer objects"),
// so the player prefers the kept codec (api/streams.ts pickFormat). Not kept after a decoder
// failure, nor on webOS TV 2.x (keepPipeline); released when another player needs the TV's decoder or the app goes
// to the background (releasePipeline). One player video, so one pipeline.

import { android, oldEngine } from '../core/platform.js';
import { unloadVideo } from './video.js';
import { kindOf, sourceMime } from '../api/streams.js';
import { note, ranges } from './play-log.js';
import { pace, ScaledBuffer, timeOf, toContent, toMedia } from './pace.js';
import { silentBeside } from './silence.js';
import { SoundStandIn } from './sound.js';

/** Fallback wait for a kept pipeline's seek to 0 to fire 'seeking' (it normally fires at once) */
var SEEK_SAID_MS = 500;
/** Poll interval for an updating buffer (one removed from its source mid-update fires no event) */
var SETTLED_POLL_MS = 250;
/** Where a kept pipeline's video already at 0 is moved (s; within its first frame): a seek to the current position
 * does not reach the TV's media pipeline, which then plays its stale data (e.g. a stopped preview's picture) at the
 * next video's start; a seek elsewhere flushes it */
export var OFF_START_S = 0.01;

export class Pipeline {
    buffers: SourceBuffer[] = [];
    /** Number of videos it has played */
    uses = 1;
    /** Tells the engine using it when buffer i (0 video, 1 audio) finishes updating */
    onUpdate: ((i: number) => void) | null = null;
    /** The duration the engine set (s; 0 none): the TV's media pipeline restores a stale duration of its own when the
     * first data goes into a kept pipeline, so it is set again (keepLength) */
    length = 0;
    /** The pace its media's times are told at (pace.ts; 1: normal) */
    pace = 1;
    /** Where the length was lowered to the picture's end, the sound past it (s; -1 none), until the stream's end is
     * asked again (engine.ts evenEnds: a TV that kept the sound past it is not asked again) */
    cutAt = -1;
    /** The TV was told that the stream ends (engine.ts tellEnd): on webOS 1-2 it takes nothing more (fullBy) */
    told = false;
    /** The silent track beside a picture alone (silence.ts), of no engine's concern but the stream's end (engine.ts
     * endStream); null: none */
    silent: SourceBuffer | null = null;

    constructor(public video: HTMLVideoElement, public source: MediaSource, public kinds: string[], public url: string) {}
}

/** The pipeline on the player's video (an engine's, or kept); a kept one is emptied first (if that fails it is dropped
 * and a fresh one opens) */
var current: Pipeline | null = null;
var kept = false;
var emptied: Promise<void> = Promise.resolve();
/** A kept one is being emptied, and Play was requested meanwhile (deferred until empty, else old data plays briefly) */
var emptying = false;
var playAsked = false;
/** Counters: emptyings (also bumped by a fresh pipeline or a release, which make an emptying moot) and pipeline
 * requests (also bumped by a release); the latest wins, earlier ones get nothing */
var emptyings = 0;
var asks = 0;
/** The engine the kept pipeline is asked for seeks first thing itself (openPipeline's seeks, or the player's word
 * before its engine can ask: seeksNext): the emptying then makes no seek back to the start (toStart), and the video
 * stands where the last one stood until that seek (unsought). A seek back to the start and the engine's own a moment
 * after it had this TV show one start in three a second late (a start from a resume point, signed in: its keyframe
 * is known only once its first answer's header is in) */
var ownSeek = false;
var unsought = false;

/** For inspection in DevTools (__meetube.pipes): pipelines opened, reused, spoilt (videos played, error), and the
 * current one */
export var pipelineStats = { fresh: 0, reused: 0, spoilt: [] as string[], now: function (): unknown {
    return current && { kept: kept, emptying: emptying, source: current.source.readyState, uses: current.uses, usable: usable(current),
        updating: current.buffers.map(function (b) { return b.updating; }) };
} };

/** The pipeline is still the video's own (nothing took its source away) and did not fail (also while kept) */
function usable(p: Pipeline): boolean {
    return p.source.readyState !== 'closed' && p.video.getAttribute('src') === p.url && !p.video.error;
}

/** The kept pipeline takes formats of these kinds */
function fits(kinds: string[]): boolean {
    return !!current && kept && usable(current) && kinds.join() === current.kinds.join();
}

/** The kind a paced pipeline's sound is: it has no audio buffer (pace.ts, sound.ts) */
var STAND_IN = 'sound stand-in';

/** The kinds of buffers formats of these mimes ([video, audio]) need: while paced, the video's and the sound's
 * stand-in (a pipeline of a kind of its own: one made at normal speed is never paced, nor the other way) */
function kindsOf(mimes: string[]): string[] {
    return pace() !== 1 ? [kindOf(mimes[0]), STAND_IN] : mimes.map(kindOf);
}

/** Whether a start of formats of these mimes takes the kept pipeline (else a fresh one opens: openPipeline); soon: of
 * one to come, the pipeline there now as kept by then (one playing is kept as the player stops) */
export function takesKept(mimes: string[], soon?: boolean): boolean {
    return soon ? sameKinds(mimes) === true : fits(kindsOf(mimes));
}

/** Whether formats of these mimes would replace the pipeline there is (another kind: tearing it down blocks ~1 s) */
export function replacesPipeline(mimes: string[]): boolean {
    return sameKinds(mimes) === false;
}

/** Whether the pipeline there is takes formats of these mimes' kinds (null: none usable there) */
function sameKinds(mimes: string[]): boolean | null {
    return current && usable(current) ? kindsOf(mimes).join() === current.kinds.join() : null;
}

/** The video kind the current pipeline takes ('' none: any kind starts equally fast) */
export function pictureKind(): string {
    return current && usable(current) ? current.kinds[0] : '';
}

/** A pipeline for mimes ([video, audio]) on video, at time 0 like a new one: the kept one if its buffers fit (emptied;
 * announced as a load, its metadata already in), else a fresh one once its Media Source opens; rejects if Media Source
 * refuses the mimes. The picture's mime alone (an old engine's preview without sound): silence beside it */
export function openPipeline(video: HTMLVideoElement, mimes: string[], seeks?: boolean): Promise<Pipeline> {
    var ask = ++asks;
    if (!fits(kindsOf(mimes))) {
        return fresh(video, mimes);
    }
    // (the latest request's word: the emptying under way makes no seek of its own for an engine that seeks first)
    ownSeek = !!seeks;
    // Stays kept until handed over: if the engine stops and asks again meanwhile, the later request gets it
    var pipe = current as Pipeline;
    return emptied.then(function () {
        if (ask !== asks) {
            return Promise.reject('stale');
        }
        if (current !== pipe || !kept || !usable(pipe) || !repaced(pipe)) {
            return fresh(video, mimes);
        }
        // (left where the last video stood for an engine that was to seek first: back to the start for one that is not)
        var back = unsought && !seeks ? toStart(video) : null;
        unsought = false;
        var hand = function (): Pipeline {
            kept = false;
            pipe.uses++;
            pipelineStats.reused++;
            note('pipeline reused', held(pipe) + ' at ' + timeOf(video).toFixed(2));
            // The events a new pipeline's load fires: the player's loading sign continues from there
            video.dispatchEvent(new Event('loadstart'));
            video.dispatchEvent(new Event('loadedmetadata'));
            return pipe;
        };
        return back ? back.then(function () {
            if (ask !== asks) {
                return Promise.reject('stale') as Promise<Pipeline>;
            }
            return current !== pipe || !kept || !usable(pipe) ? fresh(video, mimes) : hand();
        }) : hand();
    });
}

/** A fresh pipeline in place of the one an engine plays on (its buffers cannot be emptied: live-engine.ts reopen). The
 * element, paused as its source is replaced, plays on where it did; a viewer's pause stays */
export function replacePipeline(video: HTMLVideoElement, mimes: string[]): Promise<Pipeline> {
    var plays = !video.paused;
    var opening = openPipeline(video, mimes);
    if (plays) {
        play(video);
    }
    return opening;
}

/** The start to come seeks first thing itself: the player's word (own-player.ts start: a start's place is known
 * before its streams are, and its engine asks for the pipeline only once they have come), given right after the last
 * engine's stop. The emptying under way then makes no seek back to the start for it, as for an engine that asks
 * while it runs. Without the word the emptying was long done by then and had sought back, the start's own seek
 * following it: the two seeks ownSeek is there to spare the TV (lab/next_late.mjs, 2026-12-07: 7 of 22 such starts
 * 0.7 s late, their picture ~930 ms after its media was in instead of ~220 ms, in the branch and in its base alike;
 * none of 26 with the one seek). A start that does not seek after all gets the seek back as the pipeline is handed
 * over (openPipeline: unsought) */
export function seeksNext(): void {
    if (emptying) {
        ownSeek = true;
    }
}

/** A new pipeline on video, once its Media Source opens */
function fresh(video: HTMLVideoElement, mimes: string[]): Promise<Pipeline> {
    // One kept paused and emptied for a next start whose formats it does not fit (AC-3 after AAC, a codec change) is
    // told to play as its source is replaced: this TV then lets it go as a playing one, in 0.14-0.26 s in 8 of 18 starts,
    // not the paused one's ~0.95 s, which held the page's thread and the start's first request with it (2026-12-19,
    // old against new in turn: the picture 1.77 s after the start against 2.0 s, the median of 18; none later). The
    // last video moves 1-5 frames as it goes (/proc/lxvo), and its sound may with them: in three rounds at the TV the
    // owner heard nothing, and muting it gained nothing. Not one still emptying, nor in Android's web view, whose
    // pipelines were not measured (own-player.ts playOut, the same for a close in HDR)
    var asPlaying = !!current && kept && !emptying && video.paused && !android();
    var had = !!current;
    // A source replaced before it opened is let go with its address (else the browser keeps it)
    if (current) {
        URL.revokeObjectURL(current.url);
        gone(current);
    }
    // (a device without a Media Source the player can use: refused as one whose formats it cannot take, so the player
    // gives up with its reason instead of waiting on the network)
    try {
        var source = new MediaSource();
        var url = URL.createObjectURL(source);
    } catch (e) {
        return Promise.reject('media');
    }
    var pipe = current = new Pipeline(video, source, kindsOf(mimes), url);
    pipe.pace = pace();
    kept = false;
    left = null;
    // An emptying under way is moot: its source is replaced now
    emptyings++;
    emptying = playAsked = false;
    ownSeek = unsought = false;
    pipelineStats.fresh++;
    note('pipeline fresh');
    return new Promise<Pipeline>(function (resolve, reject) {
        var opened = function (): void {
            // Once: an append or a remove after the end opens it again
            source.removeEventListener('sourceopen', opened);
            URL.revokeObjectURL(url);
            try {
                // (paced: the video's buffer times converted and its init rescaled, the sound by the stand-in, made
                // only then; at normal speed the buffers as they are. Each under the name this Media Source takes its
                // format by: an HDR format's is not everywhere the app's own, api/streams.ts sourceMime)
                pipe.buffers = pipe.kinds[1] === STAND_IN ? [new ScaledBuffer(source.addSourceBuffer(sourceMime(mimes[0]))) as unknown as SourceBuffer,
                    new SoundStandIn(video) as unknown as SourceBuffer] : mimes.map(function (m) { return source.addSourceBuffer(sourceMime(m)); });
                // (the picture alone, webOS 1-2's previews without sound: with a silent track, silence.ts)
                if (pipe.kinds.length < 2) {
                    pipe.silent = silentBeside(source, pipe.buffers[0]);
                    pipe.silent.addEventListener('updateend', function () { keepLength(pipe); });
                }
            } catch (e) {
                reject('media');
                return;
            }
            // Its own listeners (the buffers outlive the engines): passed on to the engine using it
            pipe.buffers.forEach(function (sb, i) {
                sb.addEventListener('updateend', function () {
                    keepLength(pipe);
                    if (pipe.onUpdate) {
                        pipe.onUpdate(i);
                    }
                });
            });
            resolve(pipe);
        };
        source.addEventListener('sourceopen', opened);
        if (asPlaying) {
            play(video);
        }
        // The previous pipeline goes as its source is replaced (the new one paused by it: the player plays it)
        var t = Date.now();
        video.src = url;
        if (had) {
            note('pipeline let go', (Date.now() - t) + ' ms' + (asPlaying ? ', played first' : ''));
        }
    });
}

/** Whether pipe's Media Source has closed under its engine, as after a media error: its buffers are let go, and reading
 * one throws (on the TV, 2026-12-06: 16 uncaught from the live engine's trim and 17 from the signed-in engine's
 * removable in 8 s, one a tick; issue #19's webOS 1.4 TV, where the element may still say it can play meanwhile). The
 * error is the element's to tell, the engine's failure. Each entry into an engine from outside returns on this (all four
 * engines use it): the tick (pump), a buffer's update, the element's events that read a buffer (seeked, settle, a
 * jump's landing), a request's answer and its bytes, live's trim */
export function sourceClosed(pipe: Pipeline | null): boolean {
    return !!pipe && pipe.source.readyState === 'closed';
}

/** Sets the video's duration (s) for the engine playing on pipe, and keeps it (throws as MediaSource.duration does) */
export function setLength(pipe: Pipeline, length: number): void {
    pipe.length = length;
    pipe.source.duration = toMedia(length);
}

/** Sets the video's duration (s) as setLength does (not below what is buffered), now, or on the next updateend while a
 * buffer updates */
export function setLengthSoon(pipe: Pipeline, length: number): void {
    pipe.length = length;
    keepLength(pipe);
}

/** Restores the set duration if the TV changed it (not while a buffer updates: on the next updateend); never below
 * what the buffers hold (a shorter duration removes the data past it, a segment then cut off from its keyframe or its
 * start: a start's window raised to a segment that ran longer than its nominal length) */
function keepLength(pipe: Pipeline): void {
    var source = pipe.source;
    if (!pipe.length || source.readyState !== 'open' || pipe.buffers.some(function (sb) { return sb.updating; }) || pipe.silent && pipe.silent.updating) {
        return;
    }
    pipe.buffers.forEach(function (sb) {
        var b = sb.buffered;
        pipe.length = b.length ? Math.max(pipe.length, b.end(b.length - 1)) : pipe.length;
    });
    if (Math.abs(toContent(source.duration) - pipe.length) < 0.5) {
        return;
    }
    try {
        source.duration = toMedia(pipe.length);
    } catch (e) {
        // Retried on the next updateend
    }
}

/** The engine about to be stopped leaves a pipeline that is not to be kept (keepPipeline): 'now', it gives way to
 * formats of another kind on the video it plays (leaveFor); 'soon', it goes right after (leaveSoon) */
var leaving = '';
/** The pipeline a stopped engine left playing, to go (keepPipeline; null: none): the next fresh one replaces it, or
 * letGoLeft lets it go. Never handed to another engine. */
var left: Pipeline | null = null;

/** Told before an engine is stopped for formats (mimes) that follow on the same video (a quality picked in another
 * codec, the player's HDR switch, a sound of another type, the next video's): where they need another pipeline and
 * the video plays, the one there is not kept (paused, emptied: torn down a moment later by the next engine, this TV
 * takes a full second for it half the time, video.ts unloadVideo) but left playing for the next engine's fresh one
 * to replace, which that engine opens as it loads, its first requests already sent (dash.ts load); a caller whose
 * next engine comes later lets it go itself (letGoLeft) */
export function leaveFor(video: HTMLVideoElement, mimes: string[]): void {
    leaving = replacesPipeline(mimes) && !video.paused ? 'now' : '';
}

/** Told before an engine is stopped whose pipeline is to go right after the stop (the player closing on a picture in
 * HDR: the TV stays in HDR while it lives; own-player.ts outOfHdr): where the video plays, it is left playing, neither
 * paused nor emptied nor kept for a next engine, so that it goes as it plays (releasePipeline with playing: ~0.3 s on
 * this TV, where one kept paused takes its full second every time) */
export function leaveSoon(video: HTMLVideoElement): void {
    leaving = !!current && usable(current) && !video.paused ? 'soon' : '';
}

/** Whether the pipeline is to go as the engine about to be stopped is (leaveFor): the video is then not paused for
 * the stop either */
export function leavesNow(): boolean {
    return leaving === 'now';
}

/** No engine was stopped after leaveFor or leaveSoon: what they asked no longer holds */
export function unleave(): void {
    leaving = '';
}

/** Lets go the pipeline a stopped engine left playing (leaveFor, leaveSoon), as it plays; true if there was one. For
 * whoever left it and does not replace it at once, and for any start that comes while it still plays: left alone, it
 * would play on unseen, its sound on, until some engine opened a pipeline. */
export function letGoLeft(video: HTMLVideoElement): boolean {
    var mine = !!left && left === current;
    left = null;
    if (mine) {
        releasePipeline(video, !video.paused);
    }
    return mine;
}

/** Keeps a stopped engine's pipeline for the next one: paused, buffers emptied (none yet: only pauses the video; an
 * engine stopped while its pipeline opens keeps it once open). Not one that is to go (leaveFor, leaveSoon) while its
 * video plays: left playing as it is and remembered (left), until the next fresh pipeline replaces it or letGoLeft
 * lets it go */
export function keepPipeline(video: HTMLVideoElement, pipe: Pipeline | null): void {
    var leave = leaving;
    leaving = '';
    // None yet, or it failed: nothing else plays on the video
    if (!pipe || !current) {
        playAsked = false;
        video.pause();
        return;
    }
    // Not one replaced since, or no longer usable
    if (pipe !== current || !usable(pipe)) {
        return;
    }
    if (leave && !video.paused) {
        note(leave === 'now' ? 'pipeline left' : 'pipeline to go', held(pipe) + ' at ' + timeOf(video).toFixed(2) + ', playing on until it is replaced or let go');
        pipe.onUpdate = null;
        kept = false;
        playAsked = false;
        left = pipe;
        return;
    }
    // webOS TV 2.x's media pipeline, kept, played a few videos, then the next ones without picture or sound (their
    // time running on): each gets a fresh one there
    if (oldEngine()) {
        releasePipeline(video);
        return;
    }
    video.pause();
    note('pipeline kept', held(pipe) + ' at ' + timeOf(video).toFixed(2));
    pipe.onUpdate = null;
    pipe.length = 0;
    kept = true;
    emptying = true;
    playAsked = false;
    ownSeek = false;
    unsought = false;
    var mine = ++emptyings;
    emptied = Promise.all(pipe.buffers.map(function (sb) { return empty(pipe, sb); })).then(function () {
        if (mine !== emptyings || current !== pipe) {
            return undefined;
        }
        if (ownSeek && video.readyState >= 1) {
            unsought = true;
            return undefined;
        }
        return toStart(video);
    }, function () {
        if (current === pipe) {
            gone(pipe);
            current = null;
        }
    }).then(function () {
        if (mine === emptyings) {
            note('pipeline emptied', current === pipe ? held(pipe) : 'let go');
            emptying = false;
            if (playAsked) {
                playAsked = false;
                play(video);
            }
        }
    });
}

/** Seeks the video back to 0 like a new pipeline (already at 0: to OFF_START_S) and resolves once 'seeking' fires, so
 * the next engine does not take that seek for its own */
function toStart(video: HTMLVideoElement): Promise<void> {
    return new Promise<void>(function (resolve) {
        if (video.readyState < 1) {
            resolve(undefined);
            return;
        }
        var timer = 0;
        var done = function (): void {
            video.removeEventListener('seeking', done);
            clearTimeout(timer);
            resolve(undefined);
        };
        video.addEventListener('seeking', done);
        timer = setTimeout(done, SEEK_SAID_MS) as unknown as number;
        video.currentTime = video.currentTime === 0 ? OFF_START_S : 0;
    });
}

/** Empties a buffer: aborts an append in progress (a remove cannot be aborted), removes everything (an ended source
 * reopens), resets its parser, append window and offset */
function empty(pipe: Pipeline, sb: SourceBuffer): Promise<void> {
    if (sb.updating && pipe.source.readyState === 'open') {
        try {
            sb.abort();
        } catch (e) {
            // A remove: waited for
        }
    }
    return settled(sb).then(function () {
        var b = sb.buffered;
        if (b.length) {
            sb.remove(0, b.end(b.length - 1) + 1);
        }
        return settled(sb);
    }).then(function () {
        if (pipe.source.readyState === 'open') {
            sb.abort();
        }
        sb.appendWindowStart = 0;
        sb.appendWindowEnd = Infinity;
        sb.timestampOffset = 0;
    });
}

/** Resolves once sb is not updating (ignores a late updateend from an abort during a remove; polls for a buffer removed
 * from its source mid-update, which fires nothing) */
function settled(sb: SourceBuffer): Promise<void> {
    return new Promise<void>(function (resolve) {
        if (!sb.updating) {
            resolve(undefined);
            return;
        }
        var poll = 0;
        var done = function (): void {
            if (sb.updating) {
                return;
            }
            sb.removeEventListener('updateend', done);
            clearInterval(poll);
            resolve(undefined);
        };
        sb.addEventListener('updateend', done);
        poll = setInterval(done, SETTLED_POLL_MS) as unknown as number;
    });
}

/** What pipe's buffers hold (video / audio), for the log */
function held(pipe: Pipeline): string {
    try {
        return pipe.buffers.map(function (sb) { return ranges(sb.buffered); }).join(' / ');
    } catch (e) {
        // A buffer removed from its source
        return '?';
    }
}

/** Plays the player's video now, or once the kept pipeline is emptied (else the previous video plays briefly) */
export function playVideo(video: HTMLVideoElement): void {
    if (emptying) {
        playAsked = true;
    } else {
        play(video);
    }
}

/** video.play(), its promise's refusal caught where it gives one (Android: a pause before it starts refuses it, which
 * is no fault; webOS's gives none) */
function play(video: HTMLVideoElement): void {
    var started = video.play() as unknown as { then?: (ok: () => void, no: () => void) => void } | undefined;
    if (started && started.then) {
        started.then(function () { return undefined; }, function () { return undefined; });
    }
}

/** Pauses the player's video (and cancels a Play waiting for the emptying) */
export function pauseVideo(video: HTMLVideoElement): void {
    playAsked = false;
    video.pause();
}

/** Wraps an engine's onFail: after a decoder failure ('media') the pipeline is not kept (the next video gets a fresh one) */
export function spoilingFail(onFail: (why: string) => void): (why: string) => void {
    return function (why) {
        if (why === 'media' && current) {
            pipelineStats.spoilt.push(current.uses + ' videos, error ' + (current.video.error ? current.video.error.code : '-'));
            current.onUpdate = null;
            gone(current);
            current = null;
        }
        onFail(why);
    };
}

/** Tears down the pipeline on video now: YouTube's player needs the TV's decoder, or the app goes to the background;
 * playing: as it plays, not paused first (video.ts unloadVideo: far sooner on the 2017 TV) */
export function releasePipeline(video: HTMLVideoElement, playing?: boolean): void {
    asks++;
    emptyings++;
    emptying = playAsked = false;
    left = null;
    if (current) {
        current.onUpdate = null;
        URL.revokeObjectURL(current.url);
        gone(current);
        current = null;
    } else if (!video.getAttribute('src')) {
        return;
    }
    unloadVideo(video, playing);
}

/** A pipeline let go: a paced one's sound stand-in stops and lets go of the video */
function gone(pipe: Pipeline): void {
    var sound = pipe.buffers[1] as unknown;
    if (sound instanceof SoundStandIn) {
        sound.close();
    }
}

/** A kept paced pipeline taken at another pace (another speed chosen: it is emptied, its buffers' times are converted
 * at the pace in force) has its length told anew in media seconds at that pace: the one it had is the last video's at
 * the old one, and a seek past it is cut to it (at 4x then 0.5x, the start's seek fell 8 times short of its time).
 * False: not told (the source not open), the pipeline not to be taken */
function repaced(pipe: Pipeline): boolean {
    var now = pace();
    if (pipe.pace === now) {
        return true;
    }
    var source = pipe.source;
    try {
        if (source.duration > 0 && isFinite(source.duration)) {
            source.duration = source.duration * pipe.pace / now;
        }
    } catch (e) {
        return false;
    }
    pipe.pace = now;
    return true;
}
