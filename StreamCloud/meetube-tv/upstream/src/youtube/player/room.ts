// The room this TV's video buffer has, where it has shown it to be less than the engines load (dash.ts, sabr-engine.ts):
// they then load ahead at most what fits under it, and keep less behind (webOS 1-2 let go of that themselves). A TV's own fact, the same whoever watches,
// kept over the app's starts (ROOM_KEY) where the buffer refuses an append (QuotaExceededError: the megabytes it held
// then). Media put into it found gone again ahead of the playhead (the TV made room by itself: what it holds then), and
// a refusal during copy-protected playback (its key system's buffers beside it), hold for the run only (learnRoom's
// run: until such a room is seen sound on the TV, it does not change a big TV's loading for good; the 2017 C7 had a
// room of 73 MB kept, by what is not known). A decoder failure with much held that does not come again under half of
// it (own-player.ts roomAnew: tried for that video; once it plays on 30 s, roomPassed) holds for the rest of the run
// and is never kept (a decoder failure is no measure of the buffer, and two of them must not halve a big TV's loading
// for good). Nothing learned, nothing changes: the engines load as they always have, but on webOS 1-2, whose buffers
// are small, from OLD_ROOM_MB on (issue #19). A TV
// with room for SABR_AHEAD_MB, BEHIND_MB and the margin (70 MB; the 2017 C7 refuses at 88-91) loads as before even
// with its room learned. What a buffer holds is counted erring high (bufferedMb), so a room is never learned too small.
// Why: a viewer's 2017 HD LG (32LJ600B, webOS 3.9) paused and reloaded every video about 32 s in, and played on by
// the account's streams after (Reddit, 2026-12-05): the guest's engine had loaded 30 s ahead by then, and a low-end
// TV's buffer may take far less than the C7's 90 MB.
// Also a test's knob (memoryTried, debug.ts memoryTry): appends to the video's buffer above a number of megabytes
// refused, failed or dropped, as a smaller TV would; nothing set, one property read per append.

import { oldEngine } from '../core/platform.js';
import { problem } from '../core/problems.js';
import { forget, load, save } from '../core/store.js';
import { Format } from '../api/streams.js';
import { BEHIND_MB, Engine, fullBy, MB } from './engine.js';
import { Pipeline } from './pipeline.js';
import { note, ranges } from './play-log.js';

var ROOM_KEY = 'youtube.mediaRoom';
/** Kept free of the room for the segment coming in (megabytes; a quarter of a small room at the most) */
var MARGIN_MB = 6;
/** Ahead at the least, however small the room (megabytes): ALWAYS_AHEAD_S loads on below it in any case */
var LEAST_MB = 4;
/** Behind at most a quarter of the room */
var BEHIND_SHARE = 0.25;

/** The room learned (megabytes, kept under ROOM_KEY; 0: none; null: not read yet), one a decoder failure showed in
 * this run (in force for it, never kept), and one tried for a video (own-player.ts: 0 none) */
var learned: number | null = null;
var thisRun = 0;
var trial = 0;

/** webOS TV 1.x-2.x's room from the start (megabytes; issue #19): 12 ahead (at least ALWAYS_AHEAD_S), where
 * the engines load up to 48 MB ahead, sized on the 2017 C7's 88-91. Their engine never says
 * that its buffer is full (oldKeeps). Old engines alone (core/platform.ts oldEngine): webOS 3 and later and Android
 * tell a full buffer as QuotaExceededError and load as before */
export var OLD_ROOM_MB = 24;
/** The sound that engine keeps from the playing segment on, or the picture (megabytes; LG's emulators, 2026-12-23:
 * webOS 1.2, whose browser has the draft's Media Source, old-mse.js: 2 and 15; webOS 2.0: 6 and 30; a little under
 * each). What lies behind goes first, by itself; put in more than this, and it lets go of the segments before the
 * newest one, unsaid: a hole the playhead comes to and stands at. A removal frees nothing there, even remove(0, 20),
 * so the engines ask none */
function oldKeeps(sound: boolean): number {
    return (window as { WebKitMediaSource?: unknown }).WebKitMediaSource ? sound ? 1.9 : 14.5 : sound ? 5.7 : 29;
}

/** Whether bytes from the playing segment on are more than webOS 1-2 keeps, of the sound or of the picture (less once
 * a hole showed that this TV keeps less: roomGone). The engines put in the segment right after the playing one whatever
 * it weighs: the TV keeps both */
export function oldLetsGo(bytes: number, sound: boolean): boolean {
    return bytes > (sound ? oldKeeps(true) : oldKeepsMb()) * MB;
}

/** The megabytes of picture it keeps */
export function oldKeepsMb(): number {
    return Math.min(oldKeeps(false), thisRun || Infinity);
}

/** The video buffer's room in force (megabytes; 0: as much as the engines load) */
export function roomMb(): number {
    var kept = learnedMb();
    var room = trial || (kept && thisRun ? Math.min(kept, thisRun) : kept || thisRun);
    return oldEngine() ? Math.min(room || OLD_ROOM_MB, OLD_ROOM_MB) : room;
}

/** The least room that changes nothing in what the engines load: SABR's megabytes ahead, BEHIND_MB behind and the
 * margin (48 + 16 + 6) */
var ROOMY_MB = 70;

/** A TV with little memory: webOS TV 1.x-2.x's old engine, or one whose video buffer has shown itself small: a room
 * in force under which the engines load less than they would (below ROOMY_MB). It is not asked to hold YouTube's
 * player script (its worker, ~45 MB) beside a guest's buffer: no sound offers for a guest's video, the script kept
 * only while an account's video plays (own-player.ts soundAhead, holdsScript; issue #21). Not a TV that has merely
 * told its room: a big TV's buffer refuses at its size too, and its room is kept as any (the owner's 2017 C7, full
 * at 88-91 MB, had a room of 73 MB learned, by what is not known, and was taken for a small TV by a test for any room
 * at all: no sound offers on a guest's video, seen 2026-12-07) */
export function smallTv(): boolean {
    var room = roomMb();
    return room > 0 && room < ROOMY_MB;
}

/** The room learned (ROOM_KEY, read once; 0: none; none on webOS 1-2 either: what 0.1.406 and before kept there came
 * of refusals that were no full buffer's, engine.ts OLD_END_S) */
function learnedMb(): number {
    if (learned === null) {
        learned = !oldEngine() && load<number>(ROOM_KEY) || 0;
    }
    return learned;
}

/** At most this many megabytes ahead, an engine's own being mb: mb itself with no room known */
export function aheadMb(mb: number): number {
    var room = roomMb();
    return room ? Math.min(mb, Math.max(LEAST_MB, room - behindIn(room) - Math.min(MARGIN_MB, room * BEHIND_SHARE))) : mb;
}

/** The megabytes the video buffer of the TV the engines' limits were measured on takes (the 2017 LG, C7: full at
 * 88-91) */
var FULL_MB = 90;

/** An engine's megabyte limit mb, made for FULL_MB's buffer, on a TV whose room is smaller: the same share of its
 * room (LEAST_MB at the least); mb itself with no room known or one of ROOMY_MB or more, as smallTv and aheadMb have it
 * (sabr-engine.ts: what a seek's landing is given, what a segment by its parts must fit under, what a jump back may
 * leave ahead). Under FULL_MB it had scaled them for any room: the C7's 73 MB took its 40, 84 and 56 MB to 32, 68 and
 * 45, measured on no TV: as 0.1.395 there until measured */
export function roomShare(mb: number): number {
    var room = roomMb();
    return room && room < ROOMY_MB ? Math.max(LEAST_MB, mb * room / FULL_MB) : mb;
}

/** At most this many megabytes behind (BEHIND_MB with no room known) */
export function behindMb(): number {
    return behindIn(roomMb());
}

/** behindMb under a room of room megabytes (0: none known) */
function behindIn(room: number): number {
    return room ? Math.min(BEHIND_MB, room * BEHIND_SHARE) : BEHIND_MB;
}

/** The megabytes a buffer holds by its seconds and a rate (bits a second: the highest of the formats put in, so what
 * it gives errs high and a room learned from it is never too small; 0: not readable: a pipeline a decoder failure
 * closed) */
export function bufferedMb(sb: SourceBuffer, rate: number): number {
    try {
        var b = sb.buffered;
        var s = 0;
        for (var i = 0; i < b.length; i++) {
            s += b.end(i) - b.start(i);
        }
        return s * rate / 8 / MB;
    } catch (e) {
        return 0;
    }
}

/** An append of bytes to track's buffer (video: the picture's) refused with e. Full: it waits for room (track.full; again
 * once more is trimmed), and what the picture's held then is the TV's room, of an engine that counts it (heldMb; run:
 * for this run only). Else the engine's failure (onFail), what was thrown told first (fullBy). True: full */
export function refused(engine: Engine, pipe: Pipeline | null, track: { full: boolean }, e: Error, video: boolean, bytes: number, onFail: (why: string) => void, run?: boolean): boolean {
    if (!fullBy(engine, pipe, e, video, bytes)) {
        onFail('media');
        return false;
    }
    if (video && !track.full && engine.heldMb) {
        learnRoom(engine.heldMb(), 'the buffer refused more' + (run ? ' during copy-protected playback' : ''), run);
    }
    return track.full = true;
}

/** The video buffer took no more than mb (why: how it showed): kept as this TV's room where it is less than the one
 * known. run: by a sign that holds for this run only: media found gone (the TV made room by itself, maybe for something
 * beside the video) or a refusal during copy-protected playback (its key system's buffers beside it). In force until
 * the app starts again, never kept: such a room has not been seen sound on a TV, and a big TV's loading is not lowered
 * for good by it */
export function learnRoom(mb: number, why: string, run?: boolean): void {
    // (webOS 1-2: never more than was held, or the engines would put in what pushes the same out again)
    var room = Math.max(LEAST_MB, oldEngine() ? Math.floor(mb) : Math.round(mb));
    var kept = learnedMb();
    // (nothing read: not a measure; on webOS 1-2 none of OLD_ROOM_MB or more: it changes nothing, and is not told as
    // less loaded)
    if (!(mb > 0) || kept && kept <= room || run && thisRun && thisRun <= room || oldEngine() && room >= OLD_ROOM_MB) {
        return;
    }
    if (run) {
        thisRun = room;
    } else {
        learned = room;
        save(ROOM_KEY, room);
    }
    note('room', room + ' MB' + (run ? ' for this run: ' : ': ') + why);
    problem('info', 'player', 'this TV\'s video buffer ' + (run ? 'took' : 'takes') + ' about ' + room + ' MB (' + why + '): less is loaded ahead' + (run ? ' until the app starts again' : ''));
}

/** Media an engine put into a buffer found gone ahead of the playhead (at, s): the TV made room by itself. Told in the
 * play log with what the engine does (how); learned for the run (held: the megabytes left; 0: no measure of its room) */
export function roomGone(sb: SourceBuffer, at: number, held: number, how: string): void {
    learnRoom(held, 'media put in found gone ahead of the playhead', true);
    note('room', 'what lay at ' + at.toFixed(2) + ' gone from the buffer (' + ranges(sb.buffered) + '): ' + how);
}

/** A room tried for the video playing (megabytes; own-player.ts roomAnew), in force until dropped, or kept for the run */
export function tryRoom(mb: number): void {
    trial = Math.max(LEAST_MB, Math.round(mb));
}

/** The room tried was enough: in force for the rest of the run, never kept (a decoder failure is no measure of the
 * buffer: the app's next start loads as before) */
export function keepRoom(): void {
    var mb = trial;
    trial = 0;
    if (!mb) {
        return;
    }
    thisRun = thisRun ? Math.min(thisRun, mb) : mb;
    note('room', mb + ' MB for this run: a video played on under it past where its decoder had failed');
}

/** The room tried is let go (the failure came again under it, or another video starts) */
export function dropRoom(): void {
    trial = 0;
}

/** The room learned forgotten (debug.ts memoryTry) */
export function forgetRoom(): void {
    learned = 0;
    thisRun = 0;
    trial = 0;
    forget(ROOM_KEY);
}

/** Tests on a TV and on a browser's bench (debug.ts memoryTry): appends to the video's buffer while it holds mb
 * megabytes or more (bufferedMb) are refused as a full buffer ('quota'), fail as the decoder's or Media Source's
 * failure ('media'), or are dropped without a word, as a TV making room by itself would ('evict'). mb 0: none */
export var memoryTried = { mb: 0, how: '' };

/** The knob's turn at an append to the video's buffer sb (memoryTried.mb set): true where it took the append's place
 * (dropped: nothing put in, an empty removal gives the engine its updateend); throws for 'quota' and 'media' */
export function triedAppend(sb: SourceBuffer, f: Format): boolean {
    if (bufferedMb(sb, f.bitrate) < memoryTried.mb) {
        return false;
    }
    if (memoryTried.how === 'evict') {
        var b = sb.buffered;
        var end = b.length ? b.end(b.length - 1) : 0;
        sb.remove(end, end + 3600);
        return true;
    }
    var e = new Error('memoryTry');
    e.name = memoryTried.how === 'media' ? 'MemoryTried' : 'QuotaExceededError';
    throw e;
}
