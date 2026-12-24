// What the player's engines share (player/dash.ts for DASH, player/sabr-engine.ts
// for SABR, player/live-engine.ts for live streams): the interface the player
// uses, their common limits, where the buffered part around a time ends, and two
// Media Source fixes: a hole just ahead of a stalled playhead is hopped over, and
// a seek that sticks is nudged on.

import { nativeLayer, oldEngine } from '../core/platform.js';
import { problem } from '../core/problems.js';
import { Drm, Format, reachOf, Sabr, Streams } from '../api/streams.js';
import { APPEND_REFUSED, note, noteOnce, ranges } from './play-log.js';
import { OFF_START_S, Pipeline, setLength, setLengthSoon } from './pipeline.js';
import { bufferedOf, durationOf, pace, seekVideo, timeOf, toContent } from './pace.js';

/** What the player needs from an engine */
export interface Engine {
    /** preview: a tile's preview (an engine may then use what was fetched ahead differently). alone: the picture without
     * its sound, neither asked for nor given to the TV (a silent preview on webOS 1-2, own-player.ts peekStart; dash.ts and
     * sabr-engine.ts, the engines of videos there) */
    load(video: Format, audio: Format, startAt: number, preview?: boolean, alone?: boolean): void;
    /** Moves the playhead from from towards to (s), the one way the player moves it within a video (an engine's own
     * seek is the step inside): onto a keyframe (a video segment's start), the nearest to `to` on that side of from.
     * past: a part was skipped up to `to`: with quick jumps onto the keyframe `to` lies just after (a part ends on
     * a cut), else to `to` itself, or onto the first keyframe after it where that leaves out no more than the exact
     * landing would have the picture stand longer (skipLanding); without them to `to` itself, a plain seek */
    jump(to: number, from: number, past?: boolean): void;
    /** Where a seek not yet run goes (s; -1: none): SABR moves the playhead only once the media there is in */
    seekTarget?(): number;
    /** Set before load for a start in the middle of a video that was playing (another format picked: a pipeline of
     * its own): it begins on the keyframe nearest where the picture would be by the time it shows (the given time and
     * SWAP_S on), the one after it too, not always the one before (a keyframe every ~5 s: up to that long seen again).
     * SABR's lands as a jump past a skipped part does (landingBetween: on the place itself, unless the keyframe after is
     * the sooner way on). An engine without it starts at the keyframe before. */
    near?: boolean;
    /** Set before load for a start at the end of a part to skip, or a little after one (own-player.ts leadIn): it
     * lands as a jump past the part does (SABR: startFrom), on the keyframe the part ends on, on the place itself, or
     * on the first keyframe after it where that is the sooner way on, and so with none of the part before its
     * picture. An engine without it starts at the keyframe before, up to a segment back, and the player plays that
     * stretch through hidden up to the part's end (own-player.ts hide: 4.5 s under the loading sign for a part ending
     * 4.1 s after a keyframe, on the TV 2026-12-01); so does SABR's for a landing between keyframes in a video too
     * heavy for the TV to decode up to the place sooner than that (sabr-engine.ts PAST_LOAD_MAX) */
    past?: boolean;
    /** Stops; the pipeline is kept, paused, for the next video (player/pipeline.ts keepPipeline), or left playing to
     * go where the player said so before (leaveFor, leaveSoon) */
    stop(): void;
    /** Takes new URLs for the playing formats (the old ones expired) and continues in place, keeping the buffer;
     * false if the formats differ (or the engine does not support it). sabr: the account's streams' new address and
     * config, for a video or a live stream played by them (sabr-engine.ts, live-engine.ts; Android's own player's,
     * android/native.ts) */
    renew?(video: Format, audio: Format, sabr?: Sabr | null): boolean;
    /** Its last failure ('expired': its address refused) is asked again by itself after a timed hold, with no new
     * streams (the ladder's hold on the buffer, ladder.ts holds): SABR's HTTP 403, not its server's asking for a new
     * /player reply, which the same address only answers alike */
    asksAgain?(): boolean;
    /** Switches a format in place, about ahead s ahead of the playhead (an engine without: the player restarts);
     * soon: the video as near as the TV allows, the new format's first part fetched before the old one goes; after:
     * the video where what is loaded ends, nothing more of the old format fetched than the segment it is in */
    switchVideo?(f: Format, ahead?: number, soon?: boolean, after?: boolean): void;
    /** Whether switchVideo can take f in place (none: any of the video's formats): Android's own player takes only
     * those it was given at its load (a switch in the player's settings that keeps other formats since then starts
     * anew: own-player.ts switchInPlace) */
    switches?(f: Format): boolean;
    switchAudio?(f: Format, ahead?: number): void;
    /** The parts the player will skip (an engine may load past them) */
    skips?: () => Skip[];
    /** How much is loaded ahead of t (s) with b buffered, by the engine's own count: past the hole it left for a part to
     * skip, on from where that skip lands (none: up to the end of what is buffered at t) */
    aheadIn?(b: TimeRanges, t: number): number;
    /** The picture's format last loaded at t (s; null: none was). Not the element's videoHeight: on the 2017 TV that stays
     * at the old quality's after a jump past the place a switch in place was made at
     * (none: not known, the element's) */
    formatAt?(t: number): Format | null;
    /** Told each video download's bytes and ms, where the engine fetches them itself (the connection's speed) */
    loaded?: (bytes: number, ms: number) => void;
    /** Buffers at most s ahead (0: as usual again): a video loaded ahead needs only what the TV decodes before its
     * first picture */
    hold(s: number): void;
    /** Quick jumps (Settings): a seek gets a window of its own, as a start has one (an engine without: its seeks as
     * before) */
    quick?: boolean;
    /** It plays the account's streams (SABR): the player's own SABR engine, or the Android app's video layer's (native.ts) */
    bySabr?: boolean;
    /** Android's own player plays it (the app's video layer: native.ts): its video decoder as the device names it
     * ('' none made yet), for Stats for nerds */
    decoder?: string;
    /** At most this much is loaded ahead of the playhead (s; none: more than Auto quality looks for): Auto judges what
     * is loaded against it */
    readahead?: number;
    /** A live stream's loading is behind what the broadcaster has made (the line has not brought it): a stall then
     * counts for quality on Auto. At the stream's head a stall is the broadcaster's next part not made yet, and no
     * lower quality comes sooner. (An engine without: every stall counts) */
    lagging?(): boolean;
    /** The video's real length (s) while the engine tells the TV a shorter one (a seek's window, a start's until its
     * picture has moved) and until the TV has the real one again, else 0: the element's length is the window's end
     * meanwhile */
    realLength?(): number;
    /** The megabytes the video's buffer holds (none: not told), for a decoder failure with much held (own-player.ts
     * failed: tried again under a smaller room, room.ts) */
    heldMb?(): number;
    /** webOS 1-2: the failure told ('media') is a piece refused as the stream had been told to end (fullBy): the same
     * again on a fresh pipeline cures it (own-player.ts shutAnew) */
    shut?: boolean;
    /** Every track has all its segments in its buffer, none on its way or waiting to go in (what ends the stream:
     * endOfStream), for a failure at the stream's very end on webOS 1-2 (own-player.ts endsEarly) */
    allIn?(): boolean;
    /** Lets go of every request on its way (made before or during a drop: the line back, the jump that follows asks
     * anew, rather than one of those failing late and the player starting the video anew) */
    letGo?(): void;
    /** The line is down (on): its requests on their way dropped and none made until it is up again (each that times
     * out leaves the browser trying to connect, and the first requests after the line's return queued behind those:
     * 11 s once, on the TV 2026-11-15). Off: asked again from where it is (ask false: not yet, a jump follows) */
    wait?(on: boolean, ask?: boolean): void;
    /** Where its last media request that YouTube refused (HTTP 403) began in the video (s; -1: none): the guest's
     * engine (dash.ts), for the refusal past a point that some lines get (api/streams.ts guestCut) */
    refusedAt?: number;
    /** How many renewals of its URLs (renew) came before the request refused at refusedAt was made (0: it was made with
     * the URLs it started with): a refusal of URLs taken after the first refusal is told apart from one of a request
     * still on its way with the old ones, or a plain expiry */
    refusedBy?: number;
    /** The formats its tracks hold now, the video's and the sound's (a switch asked but not placed yet: the old ones) */
    holding?(): Format[];
    /** Under its hold (wait) for a handover in place (own-player.ts handOverOrSwitch): a switch of format asked and not
     * placed yet given up, with its own requests, which wait does not stop, the tracks going on with what they hold
     * (holding); one under way (the old format's data removed) let finish, then held */
    settleSwitches?(): void;
    /** Stops and hands its pipeline over as it plays, for another engine to go on loading into it (sabr-engine.ts
     * takeOver): nothing paused, emptied or sought, and what each track has whole in its buffer told by segment. null
     * where it cannot now (a seek, a start's or a seek's window, a switch of format, room being made: the caller may
     * ask again), the engine then untouched */
    handOver?(): Handover | null;
}

/** A segment a track has whole in its buffer, as a handover tells it (Engine.handOver): its number (SABR's: 1 for a
 * format's first, its index's order), its times (ms), its bytes and the format it was loaded in */
export interface HandedPiece {
    num: number;
    startMs: number;
    endMs: number;
    size: number;
    format: Format;
}

/** A pipeline handed over as it plays (Engine.handOver): the pipeline, and for each track (video, audio) its format,
 * its whole segments in the buffer, its last segment's number (0: not known) */
export interface Handover {
    pipe: Pipeline;
    tracks: { format: Format; pieces: HandedPiece[]; last: number }[];
}

/** Whether a and b are the same format (a track's copies, the plain sound, its stable-volume copy and its Voice boost
 * copy, may share an itag: their tags tell them apart) */
export function sameFormat(a: Format, b: Format): boolean {
    return a === b || a.itag === b.itag && a.lmt === b.lmt && a.xtags === b.xtags;
}

/** A handover's segments may be told to the server only where they are those of the format playing on: a format of
 * the same codec as the one handed over (the TV's Media Source has no changeType: a buffer keeps its codec), the same
 * itag first, else the one nearest it in quality (at or below first) among those of its exact type; null: none fits
 * (the player then starts anew by the other way: own-player.ts handOverTo) */
export function handoverFormat(playing: Format, offered: Format[]): Format | null {
    var best: Format | null = null;
    for (var i = 0; i < offered.length; i++) {
        var f = offered[i];
        if (f.mime !== playing.mime) {
            continue;
        }
        if (f.itag === playing.itag) {
            return f;
        }
        if (!best || nearer(f, best, reachOf(playing))) {
            best = f;
        }
    }
    return best;
}

/** Whether a is nearer in quality to h than b (lines as the player counts them: reachOf): at or below it before above
 * it, then the closer */
function nearer(a: Format, b: Format, h: number): boolean {
    var ra = reachOf(a);
    var rb = reachOf(b);
    if (ra <= h !== rb <= h) {
        return ra <= h;
    }
    return Math.abs(ra - h) < Math.abs(rb - h);
}

/** Whether the time span start-end (s) is in the buffer whole: within one buffered range (SLACK_S at each end: the
 * index's times and the media's own differ by a frame at most) */
export function wholeIn(b: TimeRanges, start: number, end: number): boolean {
    for (var i = 0; i < b.length; i++) {
        if (b.start(i) <= start + SLACK_S && b.end(i) >= end - SLACK_S) {
            return true;
        }
    }
    return false;
}
var SLACK_S = 0.05;

/** An engine playing a live stream, as the player asks it beyond Engine: its own (live-engine.ts), and the Android
 * app's video layer's where that plays one (which says so by `live`: native.ts). edge and oldest: the stream's head
 * and its window's start on the playhead's scale (s; 0: not known yet); over: it has ended (and plays as a video
 * does); atHead: all there is is asked for, what fails then is a segment to come; finish: it ended while it played;
 * resume: on from where the picture stood for the line (false: nothing to go on with) */
export interface LivePlays extends Engine {
    edge: number;
    oldest: number;
    over: boolean;
    atHead(): boolean;
    finish(): void;
    resume(): boolean;
}

/** A licence for a copy-protected video (s.drm) from YouTube's licence service as the account, its request and its
 * answer in base64 (keys.ts licence, which the app's player hands Android's layer: its key system's requests go
 * through the page, and the layer's script, which may hold nothing of the app's, passes them on as they come) */
export type Licence = (drm: Drm, session: string, request: string) => Promise<string>;

/** The Android app's own video layer, where its script named it on the page as MeeTubeNative (src/youtube/android/
 * native.ts, in the APK alone; webOS has none): its engine for a video the player starts (on the watch screen, a
 * Short, a preview, one loaded ahead, Up next's alike), asked only for streams it plays (plays) */
export interface NativeHook {
    /** ahead: Settings › Playback › Buffer size (s; prefs readAhead): a video loaded that far ahead where its own
     * player loads less, as the page's engines (YouTube's server's word still the limit by SABR) */
    engine(video: HTMLVideoElement, s: Streams, failed: (why: string) => void, licence?: Licence, ahead?: number): Engine;
    /** Whether it would play these streams (a start's parts fetched ahead for the player's own engines are of no use
     * to it) */
    plays(s: Streams): boolean;
    /** Opens the connection to url's media server, for a start from there soon */
    near(url: string): void;
    /** Its player lets go of the device's decoders: the web view's own player, or YouTube's own app, is to play (a
     * device may have one) */
    free(): void;
}

/** The Android app's own video layer, where the APK's script named it (none on webOS) */
export function nativeHook(): NativeHook | undefined {
    return nativeLayer() as NativeHook | undefined;
}

/** A part the player will skip (s) */
export interface Skip {
    start: number;
    end: number;
}

/** A part the player skips (SponsorBlock) is not loaded from this far into it on (s; its start stays, so the jump
 * comes before the gap), and parts this close after each other are one jump (the player's jumps too) */
export var SKIP_IN_S = 1;
export var SKIP_CHAIN_S = 0.5;
/** A part to skip that ends this near the video's end (s) reaches the end: the video ends with it, no landing after it */
export var END_SKIP_S = 1;

/** The skips in order, those that follow each other at once joined */
export function joinedSkips(skips: Skip[]): Skip[] {
    if (!skips.length) {
        return skips;
    }
    var out: Skip[] = [];
    skips.slice().sort(function (a, b) { return a.start - b.start; }).forEach(function (s) {
        var last = out[out.length - 1];
        if (last && s.start <= last.end + SKIP_CHAIN_S) {
            last.end = Math.max(last.end, s.end);
        } else {
            out.push({ start: s.start, end: s.end });
        }
    });
    return out;
}

/** Up to this much is kept ahead of the playhead and behind it (MB per track); behind, also BEHIND_S at most */
export var AHEAD_MB = 32;
export var BEHIND_MB = 16;
/** The signed-in engine's megabytes ahead per track instead of AHEAD_MB (its reasons at sabr-engine.ts READAHEAD_S);
 * Settings › Playback › Buffer size says by it how much more each choice may hold */
export var SABR_AHEAD_MB = 48;
export var BEHIND_S = 20;
export var MB = 1024 * 1024;
/** A segment let go half in (its buffer full) has its first part removed from the buffer too where the playhead is
 * this far or more before it (s); nearer, the TV's decoder may hold its frames already (both engines: sabr-engine.ts
 * trim, dash.ts again) */
export var LET_GO_S = 1;
/** Loading less than this far ahead of the playhead (s), AHEAD_MB holds no loading back: a dense part of a video
 * (4K: a 5 s segment of over 40 MB) plays on instead of standing at the end of what came (the buffer's own limit still
 * holds: a full append waits for a trim) */
export var ALWAYS_AHEAD_S = 6;

/** Whether a track may load more: at most most s buffered ahead, and at most AHEAD_MB unless its loading is less than
 * ALWAYS_AHEAD_S ahead of the playhead (reach, s; by default what is buffered: a hole at the playhead then counts as
 * none) */
export function roomAhead(seconds: number, bytes: number, most: number, reach?: number, mb?: number): boolean {
    return seconds <= most && (bytes <= (mb || AHEAD_MB) * MB || (reach === undefined ? seconds : reach) < ALWAYS_AHEAD_S * aheadPace());
}

/** Loading ahead by seconds of content is by seconds of the clock times this: faster than normal, as many seconds of
 * the clock ahead as at normal speed (more content), slower, as many of content (pace.ts) */
export function aheadPace(): number {
    return Math.max(1, pace());
}

/** How an engine's trim walks a track's pieces (keptFrom; one object an engine, nothing made a look): the time piece i
 * of track t is kept by (s: where it begins; the protected engine's where it ends, so that BEHIND_S is kept whole),
 * its bytes, and whether BEHIND_S is kept whole (whole: the protected engine's) */
export interface Pieces<T> {
    time(t: T, i: number): number;
    size(t: T, i: number): number;
    whole?: boolean;
}

/** The trim's rule, each engine's (it removes up to the piece answered itself, a keyframe, by its own conditions). Of
 * track t's pieces i (where the buffer's start, s, is) up to end (the one the playhead is in, never removed; bytes:
 * those of the pieces from i up to it), the first one kept, by what lies behind now (s): over BEHIND_S or most bytes
 * of it, halved, a piece kept by its time no more than half BEHIND_S behind with no more than half of most from it on
 * (-1: under both, nothing to remove; the guest's and the signed-in engines, one removal a step). whole: BEHIND_S
 * kept whole, the bytes halved once over most. hard: halved whatever its size (the protected engine's full buffer). The
 * buffer is not read, nothing is made */
export function keptFrom<T>(w: Pieces<T>, t: T, i: number, end: number, now: number, start: number, bytes: number, most: number, hard?: boolean): number {
    var keepS = BEHIND_S;
    if (hard) {
        keepS = Math.min(keepS, now - start) / 2;
        most = Math.min(most, bytes) / 2;
    } else if (w.whole) {
        most = bytes > most ? most / 2 : Infinity;
    } else if (now - start <= keepS && bytes <= most) {
        return -1;
    } else {
        keepS /= 2;
        most /= 2;
    }
    for (; i < end && (now - w.time(t, i) > keepS || bytes > most); i++) {
        bytes -= w.size(t, i);
    }
    return i;
}

export var TICK_MS = 500;
/** A failed request is tried RETRIES times more, then again while at least STILL_AHEAD s are buffered ahead */
export var RETRIES = 3;
export var STILL_AHEAD = 3;
/** A request of track failed (its failures counted here; ahead: the seconds buffered ahead of the playhead): -1 where
 * that is the engine's failure ('network': tried RETRIES times more, under STILL_AHEAD s left to play), else how long
 * it waits before it is asked again (ms: 1 s more each time, 5 s at the most). Each engine applies the wait its own
 * way: a timer, or a time its pump waits for; the live engine none (its next tick asks again: a live segment is
 * wanted within seconds). (ladder.ts retryWait is the player's own, between its starts anew) */
export function failedWait(track: { failures: number }, ahead: number): number {
    return ++track.failures > RETRIES && ahead < STILL_AHEAD ? -1 : 1000 * Math.min(track.failures, 5);
}
/** Whether a track whose requests failed RETRIES times is not asked while the video (v) is paused: its tries end where
 * the buffer runs low, which a pause never does (no request without end while nobody watches); it is asked again
 * once the picture plays. On an engine's pump: the element is read only once requests have failed */
export function retriesRested(track: { failures: number }, v: HTMLVideoElement): boolean {
    return track.failures > RETRIES && v.paused;
}
/** How long a request may take (ms) */
export var TIMEOUT_MS = 20000;
/** A start's window (the quick start): the TV is told the video ends at most this far after the start (s) until it
 * plays, as this TV's browser starts at once within 10 s of the end (else after ~3 s of fed video) */
export var WINDOW_S = 9.5;

/** Where a start's window may end (s; 0: none, for a start this near the end) */
export function windowFrom(start: number, length: number): number {
    // (the TV's measure is its media's seconds: content seconds at the pace in force, pace.ts)
    var w = toContent(WINDOW_S);
    return length - start > w + 1 ? start + w : 0;
}
/** A seek's window (quick jumps, Engine.quick): as a start's, the TV is told the video ends within WINDOW_S of where
 * the seek lands, so its engine shows the picture at once (measured on the TV, guest 4K, to the picture moving: a jump
 * into what is buffered 1.8-2.3 -> 0.45-0.55 s, one past it 2.2 -> 0.75-1.1 s, one back 1.9-2.1 -> 0.5-1 s). What is
 * buffered past the window is removed first (this TV's network keeps no media: loaded again once the window lifts),
 * so only with at least QUICK_MIN_S of video in the window, and with the last video download at least QUICK_SPEED
 * times the format's bitrate (or none of SPEED_BYTES measured yet). Then the seek, and only then the length: told
 * first, a jump back (the playhead past the new length) makes the browser hop to that end before the seek. The
 * window lifts once the picture has moved LIFT_S past the landing (LIFT_MS), or is within LIFT_END_S of the window's
 * end: at 'playing' (where a start's lifts) the TV may not have shown a frame yet and, given the real length, waits
 * its 3 s after all (one jump in three) */
export var QUICK_MIN_S = 1.5;
export var QUICK_SPEED = 1.5;
/** A seek whose window needs a removal waits for a seek in a window still on its way (a removal during a seek hangs
 * on this TV), until that one has been on its way this long (ms): measured, it ends 0.25-0.3 s after it is asked with
 * its landing buffered, 0.3-0.7 s with it fetched (guest 4K) */
export var QUICK_WAIT_MS = 1200;
/** The video downloads read for the line's speed are those of at least this (bytes): a smaller one, as the first
 * after a jump, is mostly the round trip */
export var SPEED_BYTES = 512 * 1024;

function ascending(a: number, b: number): number {
    return a - b;
}

/** The median of the line's last speeds (bit/s; 0: none measured yet), from a sorted copy: the list keeps its order */
export function medianSpeed(speeds: number[]): number {
    return speeds.length ? speeds.slice().sort(ascending)[speeds.length >> 1] : 0;
}

export var LIFT_S = 0.25;
export var LIFT_END_S = 0.5;
/** The element's time counts for a seek's window's lift only this long after the seek's end (ms): until then it is
 * the browser's own guess, running on from the landing at once, while the TV shows its first frame ~0.35 s after the
 * seek's end and reports its own time ~0.45-0.55 s after it (the element's time then steps back ~0.3 s). A window
 * lifted on that guess, before a frame shows, can leave the TV waiting its 3 s after all (one jump in twelve) */
export var LIFT_MS = 600;
/** A jump lands this far after the keyframe (s): inside the buffer, not just before its first frame (that seek never ends) */
export var KEYFRAME_IN = 0.05;
/** A hole this short just ahead of the playhead is hopped over (s); a seek still not done after SEEK_STUCK_MS is
 * nudged on NUDGE_S */
var HOLE_S = 1;
/** A playhead this near its range's end (s) stands before what follows it (hopHole) */
var HOLE_NEAR_S = 0.1;
var SEEK_STUCK_MS = 5000;
var NUDGE_S = 0.1;

/** A video format switched in place (an engine's switchVideo) takes effect no nearer the playhead than this (s): the
 * TV has taken in the video 4.7-4.9 s ahead of the picture it shows, and replacing what it holds makes the picture
 * stand for seconds at the switch */
export var SWITCH_MIN_S = 5.5;

/** A quality the viewer picks and Auto's step up come as soon as the TV allows (dash.ts switchSoon: the new format's
 * first part is fetched before the old one's data goes). That part not coming, at least this far ahead (s), beyond
 * what the TV's decoder already holds (removing buffer under the decoder fails): the new format's first segment then
 * has that long to come. A preview taken over full screen: own-player.ts TAKEOVER_SWITCH_S. The frame-rate trial's
 * wait after a switch is counted from it (rate-trial.ts RATE_SWITCH_S) */
export var QUALITY_SWITCH_S = 10;

/** What a change of pipeline in the middle of a video takes until its picture moves again (s; ~0.7 on the 2017 TV,
 * 2026-11-25): a start that may pick its keyframe (Engine.near) aims that far on */
export var SWAP_S = 0.7;

/** A jump to where the picture stands (the line back after a drop: own-player.ts goOnForLine) lands on the keyframe
 * this little ahead (s) rather than on the one before: on the TV 2026-12-18 a 4K picture stood at 41.1 in a segment of
 * 34.43-41.2 and went on from 34.48, 6.6 s played twice at each drop (5.3 s in the big run's), where YouTube's web
 * player goes on where it stood */
export var NEAR_AHEAD_S = 0.5;

/** Where a jump from from towards to lands: the start (a keyframe, s) nearest to, beyond a second from from on that
 * side, KEYFRAME_IN into it; to itself without one. A jump to where it is (to === from): the keyframe at most
 * NEAR_AHEAD_S ahead, else the one at or before it */
export function jumpTarget(starts: number[], to: number, from: number): number {
    if (to === from) {
        var before = -1;
        var ahead = -1;
        for (var k = 0; k < starts.length; k++) {
            var at = starts[k];
            if (at <= to && at > before) {
                before = at;
            } else if (at > to && at - to <= NEAR_AHEAD_S && (ahead < 0 || at < ahead)) {
                ahead = at;
            }
        }
        var on = ahead >= 0 ? ahead : before;
        return on < 0 ? to : on + KEYFRAME_IN;
    }
    var best = -1;
    for (var i = 0; i < starts.length; i++) {
        var s = starts[i];
        var near = Math.abs(s - to);
        if ((to > from ? s > from + 1 : s < from - 1) && (best < 0 || near < Math.abs(best - to))) {
            best = s;
        }
    }
    return best < 0 ? to : best + KEYFRAME_IN;
}

/** A jump past a skipped part leaves out at most this much of what follows the part (s) */
export var LOSS_MAX_S = 2;
/** A part that ends this little after a keyframe ends on that keyframe (s): a sponsor read ends on a cut, YouTube
 * puts a keyframe on a cut, and the part's end is marked a moment after it (of 14 sponsor parts in ten videos, 6
 * ended 0.03-0.22 s after a keyframe, the next nearest 0.44 s; by chance it would be under one) */
export var EARLY_S = 0.3;
/** A landing between keyframes has this TV decode from the one before it, the picture standing longer than for a
 * landing on a keyframe: by STAND_S and STAND_PER_S for each second of video between them, and with a heavy video
 * (decodeLoad 1) by STAND_MORE_S and STAND_PER_MORE_S more (measured, 2-4.5 s after the keyframe: 1.0-2.6 s longer at
 * 2160p and 60 fps, 0.5-0.7 s at 1080p and 60 fps, 0.1-0.2 s at 2160p and 24-25 fps) */
var STAND_S = 0.27;
var STAND_MORE_S = 0.53;
var STAND_PER_S = 0.01;
var STAND_PER_MORE_S = 0.24;
var PIXELS_MOST = 3840 * 2160;
var FPS_MOST = 60;

/** How heavy a video is for this TV's decoder, 0-1, against 2160p at 60 fps: by its pixels, and by its frame rate
 * twice over (as measured: 60 fps costs far more than its frames alone; a width not known: 16:9; a rate not known:
 * 30) */
export function decodeLoad(width: number, height: number, fps: number): number {
    var rate = Math.min(1, (fps || 30) / FPS_MOST);
    return Math.min(1, (width || height * 16 / 9) * height / PIXELS_MOST) * rate * rate;
}

/** Where a jump past a part skipped up to t lands, between the keyframe before t (s; -1: not known) and the first one
 * at or after it (s; -1: none follows), each KEYFRAME_IN in:
 * - on the keyframe before, if t is at most EARLY_S after it (the cut the part ends on) and it lies ahead of where
 *   the jump comes from (from, s; left out: any);
 * - else on t itself, the TV decoding up to it;
 * - unless the keyframe after is the sooner way on: landing there leaves out no more video than the picture would
 *   stand longer for t (load: the video's decodeLoad), and LOSS_MAX_S at most */
export function landingBetween(before: number, after: number, t: number, load: number, from?: number): number {
    var lost = after < 0 ? Infinity : after - t;
    if (lost <= KEYFRAME_IN) {
        return after + KEYFRAME_IN;
    }
    if (before >= 0 && t - before <= EARLY_S && before + KEYFRAME_IN > (from === undefined ? -1 : from)) {
        return before + KEYFRAME_IN;
    }
    var longer = before < 0 ? 0 : STAND_S + STAND_MORE_S * load + (STAND_PER_S + STAND_PER_MORE_S * load) * (t - before);
    return lost <= LOSS_MAX_S && lost <= longer ? after + KEYFRAME_IN : t;
}

/** Where a jump past a part skipped up to t lands by the video's segment starts (keyframes, s): landingBetween the
 * one before t and the first at or after it (one that t is at most KEYFRAME_IN into counts as after; from: where the
 * jump comes from); t itself at the video's own start (nothing lies before its first frame: a repeat returns to 0 as
 * a start plays from it) */
export function skipLanding(starts: number[], t: number, load: number, from?: number): number {
    var before = -1;
    var after = -1;
    for (var i = 0; i < starts.length; i++) {
        var s = starts[i];
        if (s >= t - KEYFRAME_IN) {
            if (after < 0 || s < after) {
                after = s;
            }
        } else if (s > before) {
            before = s;
        }
    }
    return after === 0 ? Math.max(0, t) : landingBetween(before, after, t, load, from);
}

/** The end of the buffered part that t is in (within slack: 0.25 s where none is given; 0 is exact), else t */
export function bufferedEnd(b: TimeRanges, t: number, slack?: number): number {
    var near = slack === undefined ? 0.25 : slack;
    for (var i = 0; i < b.length; i++) {
        if (b.start(i) <= t + near && b.end(i) >= t) {
            return b.end(i);
        }
    }
    return t;
}

/** Where the media goes on after a hole the playhead at t stands before (-1: none): t is in no range and one starts
 * within HOLE_S of it (any: however far on), or the range t is in ends within HOLE_NEAR_S and the next starts so. The TV's
 * pipeline waits at a hole for good (seen 2026-11-14 at a song's start: its sound buffered 0.0-0.0 and 0.0-5.2, the
 * playhead in the first sliver, the picture never moving until the start was given up 15 s later) */
export function holeAfter(b: TimeRanges, t: number, any?: boolean): number {
    for (var i = 0; i < b.length; i++) {
        var start = b.start(i);
        if (start > t) {
            return any || start - t <= HOLE_S ? start : -1;
        }
        // (media ahead in t's own range: no hole to pass)
        if (b.end(i) - t > HOLE_NEAR_S) {
            return -1;
        }
    }
    return -1;
}

/** A video's length when it is known (else 0; content seconds: pace.ts) */
export function lengthOf(v: HTMLVideoElement): number {
    return v.duration > 0 && isFinite(v.duration) ? durationOf(v) : 0;
}

/** On webOS 1-2 the sound may run on past the picture's last frame by this much (s) and stay (evenEnds: an audio
 * frame lasts 0.02) */
var EVEN_S = 0.1;
/** And at most this much is cut: a picture that ends further before the sound, or before the video's length, lacks
 * its tail in the buffer (a TV making room by itself takes from the far end) rather than ending there, and is left as
 * it was (own-player.ts END_EARLY_S: issue #19's stops came 1.3-1.8 s before the end) */
var EVEN_MOST_S = 2.5;

/** On webOS 1-2 only (core/platform.ts oldEngine), at normal speed (paced, the pipeline has no sound of its own: pace.ts),
 * where an engine ends the stream (endStream): the second measure for videos that stood 1.3-1.8 s before their end, all
 * of them loaded (issue #19; the first: endFar). There the picture ends while the sound runs on past it; a newer TV
 * needs nothing (the 2017 C7, 2026-12-09, tools/tv-bench/lab/even-ends: its clock stands only while the sound plays
 * out, then 'ended'), and keeps the whole sound. Both tracks are made to end together: the TV told the video ends where
 * the picture does, which cuts the sound past it there (an old engine's first standard; seen in LG's webOS 1 and 2
 * emulators, 2026-12-09, whose remove() takes nothing and whose appendWindowEnd is ignored), once a pass (a TV that
 * keeps the sound past it is left as it is). Also a length past where both end is lowered to there (endOfStream alone
 * may leave an old engine's as it was). The length read back: one the TV refused, kept or made its own leaves the
 * engine's as it was. Each told in the play log with where the tracks end. Times in content seconds, as the engines'
 * buffers have them; length: the engine's. The shared end where the length was lowered to it (the engine's from then
 * on; its cut may leave the buffers updating: endStream waits for it), else 0 */
export function evenEnds(pipe: Pipeline, picture: SourceBuffer | null, sound: SourceBuffer | null, length: number): number {
    if (!oldEngine() || pace() !== 1 || !picture || !sound) {
        return 0;
    }
    var p = picture.buffered;
    var s = sound.buffered;
    if (!p.length || !s.length) {
        return 0;
    }
    var pe = p.end(p.length - 1);
    var se = s.end(s.length - 1);
    var cutAt = pipe.cutAt;
    pipe.cutAt = -1;
    var to: number;
    if (se - pe > EVEN_S) {
        var told = 'the picture ends at ' + pe.toFixed(2) + ', the sound at ' + se.toFixed(2);
        if (Math.abs(cutAt - pe) < 0.01) {
            note('end', told + ' with the length lowered to the picture\'s end: left as it is');
            return 0;
        }
        if (se - pe > EVEN_MOST_S || pe < length - EVEN_MOST_S) {
            note('end', told + ', the length ' + length.toFixed(2) + ': left as it is');
            return 0;
        }
        note('end', told + ': the length lowered to the picture\'s end, the sound past it cut');
        pipe.cutAt = pe;
        to = pe;
    } else {
        to = Math.max(pe, se);
        var was = toContent(pipe.source.duration);
        if (!(was - to > EVEN_S)) {
            return 0;
        }
        note('end', 'both end at ' + to.toFixed(2) + ': the length ' + was.toFixed(2) + ' lowered to there');
    }
    var kept = pipe.length;
    try {
        setLength(pipe, to);
    } catch (e) {
        // (refused: the stream ended as before, endOfStream setting the length where the TV takes it)
        pipe.length = kept;
        note('end', 'the length refused (' + e + '): as it was');
        return 0;
    }
    var now = toContent(pipe.source.duration);
    if (Math.abs(now - to) > 0.01) {
        pipe.length = kept;
        note('end', 'the length ' + to.toFixed(2) + ' not taken (' + now.toFixed(2) + '): as it was');
        return 0;
    }
    return to;
}

/** How near the end of what is loaded the playhead is as webOS 1-2 is told the stream ends (s) */
var OLD_END_S = 3;

/** webOS 1-2 only: the end is still too far off to tell the TV (its engines ask again at each tick), or told already
 * (its source stays open). Once told, that engine takes nothing more, for good: every append throws SyntaxError (DOM
 * Exception 12), the source open and the element without an error (LG's webOS 1.2 emulator, 2026-12-23). Any other
 * opens the stream again at an append. Told as soon as all was in, minutes early in a low bitrate, a better picture or
 * a jump back found it shut: issue #19's black picture near a video's end, ~10 s of tries and then a fresh pipeline. It
 * ends a video by itself 0.5 s before its length in any case */
export function endFar(pipe: Pipeline): boolean {
    var b = oldEngine() && pipe.buffers.length ? pipe.buffers[0].buffered : null;
    return !!b && (pipe.told || b.length > 0 && b.end(b.length - 1) - timeOf(pipe.video) > OLD_END_S);
}

/** Ends the stream of an engine with every segment in (the caller's question: Engine.allIn, drm-engine.ts piecesIn)
 * once its source is open and no buffer updates, on webOS 1-2 both tracks ending together first (evenEnds; the cut a
 * lowered length makes leaves the buffers updating: their updateend comes back to the caller). letGo: the pipeline's
 * length dropped with it, so pipeline.ts keepLength does not put it back over the end when an append opens the source
 * again. The engine's length (s) from then on: length, or less where the TV was told the video ends sooner */
export function endStream(pipe: Pipeline | null, tracks: { sb: SourceBuffer | null }[], length: number, letGo?: boolean): number {
    if (!pipe || pipe.source.readyState !== 'open' || anyUpdating(tracks) || pipe.silent && pipe.silent.updating || endFar(pipe)) {
        return length;
    }
    // (the picture alone, a silent preview's there: its length lowered to where it ends)
    var last = tracks.length - 1;
    var even = last >= 0 ? evenEnds(pipe, tracks[0].sb, tracks[last].sb, length) : 0;
    if (!anyUpdating(tracks) && !(pipe.silent && pipe.silent.updating)) {
        if (letGo) {
            pipe.length = 0;
        }
        tellEnd(pipe);
    }
    return even > 0 ? Math.min(length, even) : length;
}

/** Tells the TV the stream ends (all four engines). The callers have checked the standard's two causes for a throw (a
 * source not open, a buffer updating); one refused all the same is an error for the Error log (counted there where it
 * repeats) and is asked again at the engine's next look. Its own function: Chrome 38's compiler does not optimise a
 * function holding a try. True: told */
export function tellEnd(pipe: Pipeline): boolean {
    try {
        pipe.source.endOfStream();
        pipe.told = true;
        return true;
    } catch (e) {
        problem('err', 'player', 'the end of the stream refused: ' + e);
        return false;
    }
}

/** Resets a buffer's parser (it may be mid-segment: SABR's segment that came by its parts let go half in, Track.torn)
 * and its append window */
export function resetParser(sb: SourceBuffer): void {
    try {
        sb.abort();
    } catch (e) {
        // (the source no longer open: stop is near)
    }
}

/** A track's buffer updating (an engine's tracks) */
export function anyUpdating(tracks: { sb: SourceBuffer | null }[]): boolean {
    for (var i = 0; i < tracks.length; i++) {
        var sb = tracks[i].sb;
        if (sb && sb.updating) {
            return true;
        }
    }
    return false;
}

/** An append to an engine's buffer refused (e: what was thrown; video: the picture's track; bytes: the piece's size).
 * True: the buffer is full (QuotaExceededError), the piece waits for room. False: the engine's to fail with ('media'),
 * what was thrown told in the play log first (its name, code and message): the Error log shows it beside the failure,
 * where the element itself may have no error. On webOS 1-2 a SyntaxError once the TV was told that the stream ends is its source shut for good
 * (Engine.shut; endFar), and never a full buffer: that engine lets the oldest go by itself (old-mse.js). Only on a
 * refusal: nothing on an append's way */
export function fullBy(engine: Engine, pipe: Pipeline | null, e: Error, video: boolean, bytes: number): boolean {
    if (e.name === 'QuotaExceededError') {
        return true;
    }
    var code = (e as Error & { code?: number }).code;
    noteOnce(APPEND_REFUSED, (video ? 'video' : 'audio') + ', ' + bytes + ' B: ' + e.name + (code ? ' (code ' + code + ')' : '') +
        (e.message ? ': ' + String(e.message).slice(0, 80) : ''));
    engine.shut = e.name === 'SyntaxError' && !!pipe && pipe.told;
    return false;
}

/** A piece the full buffer refused (full) is not tried again now: refused while the video was paused (fullRests,
 * set at the refusal: the video's paused then) and nothing removed from that buffer since (its update clears it),
 * the video still paused and not seeking. Nothing plays out of the buffer then: only a removal, a jump (its landing
 * on a full buffer: FULL_SEEK_MS) or Play can make room, and a try with none is a thrown append of the whole piece.
 * Playing, no element read where fullRests is false (a refusal while playing sets it so) */
export function fullRested(track: { full: boolean; fullRests: boolean }, v: HTMLVideoElement): boolean {
    return track.full && track.fullRests && v.paused && !v.seeking;
}
/** An engine's listeners on its video element, by event (each engine one of each at the most) */
export type Listeners = { [event: string]: (e: Event) => void };
/** Adds listener for event to v, kept in listeners so that unlistenAll takes it off again */
export function listen(v: HTMLVideoElement, listeners: Listeners, event: string, listener: (e: Event) => void): void {
    listeners[event] = listener;
    v.addEventListener(event, listener);
}
/** Takes every listener kept in listeners (listen) off v, and forgets them: the registry is empty again */
export function unlistenAll(v: HTMLVideoElement, listeners: Listeners): void {
    for (var event in listeners) {
        v.removeEventListener(event, listeners[event]);
        delete listeners[event];
    }
}

/** An engine's hop over a short hole where its playhead stalls (hopHole): with tracks, no seek waiting (pending: its
 * target, -1: none), and in a seek's window (landed: where it landed, -1: none) not while a buffer updates, as the
 * length just told may make it (on at its updateend) */
export function hopStalled(v: HTMLVideoElement, pending: number, landed: number, tracks: { sb: SourceBuffer | null }[]): void {
    if (pending < 0 && v.readyState <= 2 && tracks.length && !(landed >= 0 && anyUpdating(tracks))) {
        hopHole(v);
    }
}

/** Moves a stalled playhead over a short hole (any: one of any length) just before buffered data (holeAfter: also from a
 * sliver of a range that ends right before it), written in the play log to the ms (a hole of a few ms does not show in
 * tenths) */
export function hopHole(v: HTMLVideoElement, any?: boolean): void {
    var t = timeOf(v);
    var to = holeAfter(bufferedOf(v), t, any);
    if (to >= 0) {
        seekVideo(v, to + 0.01);
        // (what is buffered is as it was: the hop only moved the playhead)
        note('hole', 'at ' + t.toFixed(3) + ', buffered ' + ranges(bufferedOf(v), 3) + ': on to ' + timeOf(v).toFixed(3));
    }
}

/** A seek to t on pipe, and the length told with it (0: none). own: a start's first seek on a pipeline kept from the
 * last video, which stands where that video did (pipeline.ts openPipeline's seeks): the length told before the seek
 * where t lies past the length that video left (the browser cuts a seek to the length), else right after it, and
 * the seek a hair past t where the video stands there already (a seek to the current position does not reach the
 * TV's media pipeline, which would show that video's stale picture). Returns seekNudged's timer. */
export function seekTold(v: HTMLVideoElement, pipe: Pipeline, t: number, length: number, own: boolean): number {
    var early = own && length > 0 && !(durationOf(v) >= t + 1);
    if (early) {
        setLengthSoon(pipe, length);
    }
    var timer = seekNudged(v, own && Math.abs(timeOf(v) - t) < OFF_START_S ? t + OFF_START_S : t);
    if (length > 0 && !early) {
        setLengthSoon(pipe, length);
    }
    return timer;
}

/** Seeks v to t (content seconds); returns the timer that nudges the seek on if it is not done after SEEK_STUCK_MS.
 * A seek the element did not take (right after it tells another place, and not its length, where a seek past the
 * length is cut) is made a hair past t. This TV drops a seek to the place its media pipeline was last sent to, also
 * while the element tells another one (a seek made after that one, still under way): seen 2026-12-17, a video
 * started anew by the account's streams where the guest's own seek had not landed (its media refused there), the
 * kept pipeline's seek back to the start between the two: the account's seek to that very place was dropped, the
 * element stayed at 0 and the start stood 15 s, five of five; written 0.02 s on it was taken at once */
export function seekNudged(v: HTMLVideoElement, t: number): number {
    seekVideo(v, t);
    var told = timeOf(v);
    if (Math.abs(told - t) > OFF_START_S / 2 && !(told >= durationOf(v))) {
        note('seek', 'to ' + t.toFixed(3) + ' not taken, the element tells ' + told.toFixed(3) + ': made a hair past it');
        seekVideo(v, t + OFF_START_S);
    }
    return setTimeout(function () {
        if (v.seeking) {
            seekVideo(v, timeOf(v) + NUDGE_S);
        }
    }, SEEK_STUCK_MS) as unknown as number;
}
