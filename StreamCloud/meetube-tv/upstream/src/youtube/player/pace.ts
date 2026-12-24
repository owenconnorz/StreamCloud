// The pace: a video played faster or slower than normal where the element's own playbackRate does not work. LG's
// web engine ignores playbackRate for Media Source playback on every webOS (its pipeline knows only paused and
// playing), and its own luna setPlayRate refuses a Media Source pipeline, so the engines rescale each video init they
// append instead (containers.ts rescaleInit): the element then plays media seconds at 1x, each holding s content
// seconds (measured on the 2017 TV, H.264 1080p30: 1.47x at 1.5, 1.97x at 2, no frame dropped). The sound cannot be
// sped that way (its pitch would follow): while paced the pipeline has no audio buffer, and a stand-in plays the AAC
// sound stretched in a worker through Web Audio (sound.ts).
//
// Everything the player and the engines think in is content time (the video's own seconds: the progress bar,
// chapters, SponsorBlock, subtitles, resume points, segment times); the element's currentTime, duration, buffered
// and a SourceBuffer's times are media time, content / s. This module is the one place that converts between them:
// the player and the engines read and set the element's times through it, and the pipeline's video buffer is wrapped
// (ScaledBuffer) so that the engines' appends, removals, windows and offsets stay in content time. At normal speed s
// is 1: nothing is wrapped, the pipeline is as it always was, and each helper is the element's own property times or
// over 1, which is that property exactly.
//
// Android's web view plays playbackRate as it should (and Android's own player its own speed): there the element's
// rate is set as before and s stays 1 (rescales).

import { android } from '../core/platform.js';
import { rescaleInit } from './containers.js';

/** The factor in force: media time = content time / s (1: normal, nothing converted) */
var s = 1;

/** Whether this device needs the pace rescaled into the media (webOS: its Media Source ignores playbackRate) */
export function rescales(): boolean {
    return !android();
}

/** The factor in force (1: normal) */
export function pace(): number {
    return s;
}

/** Sets the factor for the player's video from now on (1: off). The engine's pipeline must be one made or emptied for
 * it (pipeline.ts: a paced pipeline is of a kind of its own) */
export function setPace(factor: number): void {
    s = factor > 0 ? factor : 1;
}

/** The factor the video's init was really rescaled by (containers.ts rescaleInit: its new timescale a whole number),
 * near the one asked for: from then on the one converted by */
export function exactPace(factor: number): void {
    if (s !== 1 && factor > 0 && Math.abs(factor / s - 1) < 0.01) {
        s = factor;
    }
}

/** Content seconds for media seconds t */
export function toContent(t: number): number {
    return t * s;
}

/** Media seconds for content seconds t (Infinity stays) */
export function toMedia(t: number): number {
    return t / s;
}

/** Where the element plays, in content seconds */
export function timeOf(v: HTMLMediaElement): number {
    return v.currentTime * s;
}

/** Moves the element to content second t */
export function seekVideo(v: HTMLMediaElement, t: number): void {
    v.currentTime = t / s;
}

/** The element's duration in content seconds (NaN, Infinity as they are) */
export function durationOf(v: HTMLMediaElement): number {
    return v.duration * s;
}

/** What the element has buffered, in content seconds (paced: one object, read anew at each call: hold it no longer
 * than the next) */
export function bufferedOf(v: HTMLMediaElement): TimeRanges {
    return s === 1 ? v.buffered : elementRanges.of(v.buffered);
}

/** Content seconds the element plays per second of the clock: its own rate where that works, else the pace */
export function rateOf(v: HTMLMediaElement): number {
    return (v.playbackRate || 1) * s;
}

/** A buffer's ranges in content seconds, as the TimeRanges they are read from (the browser makes a new one at each
 * read of buffered; this is not one more object per read but one kept per buffer, pointed at the latest) */
class ScaledRanges {
    length = 0;
    private b: TimeRanges | null = null;
    of(b: TimeRanges): TimeRanges {
        this.b = b;
        this.length = b.length;
        return this as unknown as TimeRanges;
    }
    start(i: number): number {
        return (this.b as TimeRanges).start(i) * s;
    }
    end(i: number): number {
        return (this.b as TimeRanges).end(i) * s;
    }
}

var elementRanges = new ScaledRanges();

/** The pipeline's video buffer as the engines see it while paced: every time it is told or tells in content seconds,
 * and each init appended rescaled (a copy: an engine may append its init again). What else the engines use passes
 * through. Made only while paced (pipeline.ts fresh). */
export class ScaledBuffer {
    private ranges = new ScaledRanges();

    constructor(public sb: SourceBuffer) {}

    get updating(): boolean {
        return this.sb.updating;
    }
    get buffered(): TimeRanges {
        return this.ranges.of(this.sb.buffered);
    }
    get timestampOffset(): number {
        return this.sb.timestampOffset * s;
    }
    set timestampOffset(t: number) {
        this.sb.timestampOffset = t / s;
    }
    get appendWindowStart(): number {
        return this.sb.appendWindowStart * s;
    }
    set appendWindowStart(t: number) {
        this.sb.appendWindowStart = t / s;
    }
    get appendWindowEnd(): number {
        return this.sb.appendWindowEnd * s;
    }
    set appendWindowEnd(t: number) {
        this.sb.appendWindowEnd = t / s;
    }
    appendBuffer(data: ArrayBuffer | ArrayBufferView): void {
        var bytes = data instanceof ArrayBuffer ? new Uint8Array(data) : new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
        // (an init begins with an MP4's ftyp or moov or a WebM's EBML header: a segment is passed on as it is, looked
        // at for those 8 bytes alone)
        if (initLike(bytes)) {
            var made = rescaleInit(new Uint8Array(bytes), s);
            if (made.factor) {
                exactPace(made.factor);
                this.sb.appendBuffer(made.bytes);
                return;
            }
        }
        this.sb.appendBuffer(data);
    }
    remove(from: number, to: number): void {
        this.sb.remove(from / s, to / s);
    }
    abort(): void {
        this.sb.abort();
    }
    addEventListener(type: string, f: EventListener): void {
        this.sb.addEventListener(type, f);
    }
    removeEventListener(type: string, f: EventListener): void {
        this.sb.removeEventListener(type, f);
    }
}

/** Bytes that begin as an init does: an MP4's ftyp or moov box, a WebM's EBML header */
function initLike(b: Uint8Array): boolean {
    if (b.length < 8) {
        return false;
    }
    if (b[0] === 0x1A && b[1] === 0x45 && b[2] === 0xDF && b[3] === 0xA3) {
        return true;
    }
    var type = String.fromCharCode(b[4], b[5], b[6], b[7]);
    return type === 'ftyp' || type === 'moov';
}

/** The most content frames per second this TV plays at each size while paced, for good (lines up to which it holds).
 * Measured on the 2017 TV with H.264 at 30 fps, its timeline rescaled, 2026-11-27, over seconds: 2160p kept up at 2x,
 * 1080p ~100 frames a second the most, 720p and below ~120, at 10x and 15x every size stood at ~4x (a ceiling of
 * frames presented at any size). Played on at that ceiling, the picture's clock dragged and then stood within a minute
 * (4x at 720p30 and 2x at 720p60, the sound falling 0.6-1 s behind first): these stay well under it, at three
 * quarters. VP9, most of YouTube's 4K, taken as H.264 until measured. Not engine.ts decodeLoad's pixels times frame
 * rate squared: at these rates the ceiling is frames per second as much as pixels, a 60 fps video above 1.5x takes its
 * 30 fps formats (480p and below, as YouTube has them) */
var PACED_FPS = [[720, 90], [1080, 75], [1440, 60], [Infinity, 50]];
/** A rate not known: taken as this (fps) */
var FPS_DEFAULT = 30;
/** Within this much over the ceiling still fits (a 29.97 fps video at 3x at 720p) */
var FPS_SLACK = 1.01;
/** The ceilings as this TV keeps to them in this run of the app: lowered by STRAIN each time a paced picture stood
 * with media buffered ahead (its decoder behind: strained) */
var strain = 1;
var STRAIN = 0.8;

/** A paced picture stood with media buffered ahead, its decoder behind: what fits is taken lower from now on (this run
 * of the app) */
export function strained(): void {
    strain *= STRAIN;
}

/** For tests: the ceilings as measured again */
export function forgetStrain(): void {
    strain = 1;
}

/** The most content frames a second a format of these lines plays at while paced */
function ceiling(lines: number): number {
    for (var i = 0; i < PACED_FPS.length; i++) {
        if (lines <= PACED_FPS[i][0]) {
            return PACED_FPS[i][1] * strain * FPS_SLACK;
        }
    }
    return 0;
}

/** The lines a format's decoding is by: its narrow side (an upright video's width) */
function narrowOf(f: { height: number; width: number }): number {
    return Math.min(f.height, f.width || f.height);
}

/** Whether a video format plays at the pace in force (or at factor) without the decoder falling behind (always at
 * normal speed) */
export function paceFits(f: { height: number; width: number; fps: number }, factor?: number): boolean {
    var at = factor || s;
    return at === 1 || (f.fps || FPS_DEFAULT) * at <= ceiling(narrowOf(f));
}

/** Of videos (highest first), those that fit the pace in force or factor (paceFits); the lowest where none does (the
 * player plays a speed none fits at one that does: fittingPace) */
export function pacedVideos<T extends { height: number; width: number; fps: number }>(videos: T[], factor?: number): T[] {
    var at = factor || s;
    if (at === 1) {
        return videos;
    }
    var fit = videos.filter(function (f) { return paceFits(f, at); });
    return fit.length || !videos.length ? fit : [videos[videos.length - 1]];
}

/** The pace a video of these formats plays at for a speed: the speed where a format fits it, else the fastest of steps
 * below it that one fits (4x on a 720p30 video: 3x, its frame rate at 4x more than the TV keeps up with at any size);
 * 1 where none does */
export function fittingPace(videos: { height: number; width: number; fps: number }[], speed: number, steps: number[]): number {
    var most = 0;
    for (var i = 0; i < videos.length; i++) {
        most = Math.max(most, ceiling(narrowOf(videos[i])) / (videos[i].fps || FPS_DEFAULT));
    }
    if (speed <= 1 || speed <= most) {
        return speed;
    }
    var pick = 1;
    for (var k = 0; k < steps.length; k++) {
        if (steps[k] > pick && steps[k] <= most && steps[k] < speed) {
            pick = steps[k];
        }
    }
    return pick;
}
