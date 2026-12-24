// Playback engine for videos whose formats come by SABR (api/sabr.ts; api/streams.ts
// sabrStreams): the same interface as dash.ts's engine, but the server decides what each
// answer holds. A request names both formats, the playhead, each format's buffered runs of
// segments (so nothing is sent twice) and the last answer's cookie; the answer brings the init
// segment once, then whole segments from the playhead up to the server's readahead (~15 s).
// Each track requests on its own, one request at a time: in a combined answer the audio came
// after all video segments (9-22 MB in 4K), delaying the start. Measured again on the TV 2026-12-19 against YouTube's
// web player's way (both tracks named in the picture's requests, the sound asking none): each answer brought the sound
// after its picture segments, and from the player time, not the keyframe a resume start lands on; such a start's
// picture moved after 2.2-6.8 s against 1.0-2.7 s.
// The video track's first answer after a start or seek is read as it arrives: by a worker of
// youtube.com's page where one can be had (api/sabr-stream.ts), each segment after the first
// into the buffer as it is whole; else as text (Chrome 38's XMLHttpRequest has no
// streamed binary; x-user-defined keeps each byte) until its first segment is complete, then
// aborted, the rest coming with the next request as bytes (converting a whole 4K answer from
// text blocked the main thread for over a second). Where a worker reads, so is every video
// answer asked with little loaded ahead (CUT_S), and a segment that carries on what is loaded
// goes into the buffer as it comes: the server sends in bursts only for a while after a start
// or a seek, then about as fast as the video plays, and an answer taken whole is of use only
// once all of it has come. With more ahead an answer is taken whole, as bytes: a video one by a worker too where one
// can be had, its segments joined there (api/sabr-stream.ts whole; on the page its reading, copy and joins held the
// thread 50-60 ms an answer), the page left with the appends; the sound's (small) by the page. That first segment's
// media goes into the buffer as it comes (media: its first piece, then each time as much again
// has come), so the picture shows with its first frames in, as dash.ts's first piece, not once
// its 15-22 MB (4K) are whole. Each read of the text costs as much as all of it so far (on the
// TV ~15 ms a megabyte, and ~33 ms a megabyte read for the first time): it is read when due,
// not at each progress.
// The back buffer is trimmed at segment starts between appends (trimming mid-append leaves a
// hole). A seek outside the buffered data drops requests in flight and completes once both
// tracks cover the target. A resume start lands on the video keyframe there (decoding up to a
// later point runs at only ~2.3x play speed); audio is requested from that keyframe.
// A request that gets no data for a while, or no answer, goes at once to another of the
// video's networks while there is one (networks.ts).
// Fails as 'expired' (403, or the server wants a fresh /player reply), 'protection' (device
// attestation wanted), 'sabr' (server error or empty answers), 'network', 'media'.
// A start tells the TV the video ends WINDOW_S after it (a resume start: after its keyframe) and appends no video
// segment ending past that, the audio cut there, until its picture moves (the quick start, as dash.ts's: land): then
// the real length, and the audio segment across the window appended again from the cut on (kept: not asked of the
// server again; its frames from the cut on only, containers.ts framesFrom: else the TV plays ~46 ms of sound twice,
// late after it).
// The TV's video buffer takes about 90 MB: the megabytes loaded ahead leave it room (SABR_AHEAD_MB), and before a
// seek to where nothing is loaded what lies far from there is removed (makeRoom): once the TV seeks nothing may be.
// A seek has its window too (quick jumps: engine.ts QUICK_MIN_S; narrow): what is buffered past it is removed first
// (never during a seek on its way: waitSeek), its segments forgotten (asked of the server again), then the seek, then
// the length told; it lifts once the picture moves (land). The audio segment across its end, sent again, goes in from
// the cut on only (resume).
// The media of a part the player will skip (Engine.skips) is not asked for: once a track's loading has come into it, the
// server is asked for the segments where the skip will land (goesOn, landing), which lie in the buffer as a run of their
// own until then, no further than the window that jump gets where it gets one (later): the jump finds its landing there,
// and nothing of what was loaded for it to remove before its seek.

import { readAhead } from '../api/prefs.js';
import { fakedNet, fakedRequest } from '../core/fake-net.js';
import { base64Bytes, BufferedRange, FormatId, SabrAnswer, sabrFault, SabrKept, SabrReader, sabrRequest, SabrSegment, sabrTried } from '../api/sabr.js';
import { StreamRequest, streamRequest } from '../api/sabr-stream.js';
import { Format, Sabr } from '../api/streams.js';
import { youtubePage } from '../api/youtube.js';
import { oldEngine } from '../core/platform.js';
import { END_SKIP_S, aheadPace, anyUpdating, endStream, keptFrom, Pieces, SABR_AHEAD_MB, bufferedEnd, decodeLoad, Engine, HandedPiece, Handover, hopStalled, jumpTarget, sameFormat, KEYFRAME_IN, landingBetween, LET_GO_S, LIFT_END_S, LIFT_MS, LIFT_S, MB, medianSpeed, QUICK_MIN_S, QUICK_SPEED, QUICK_WAIT_MS, resetParser, RETRIES, roomAhead, joinedSkips, Skip, SKIP_IN_S, seekTold, SPEED_BYTES, STILL_AHEAD, SWITCH_MIN_S, TICK_MS, TIMEOUT_MS, windowFrom, listen, Listeners, unlistenAll, failedWait, LOSS_MAX_S } from './engine.js';
import { bufferedOf, durationOf, pace, timeOf, toContent } from './pace.js';
import { framesFrom, trackScale, wholeFrames } from './containers.js';
import { lineAnswered, networkFailed, onNetwork, stallWatch } from './networks.js';
import { keepPipeline, openPipeline, Pipeline, setLength, setLengthSoon, sourceClosed, spoilingFail } from './pipeline.js';
import { note } from './play-log.js';
import { aheadMb, behindMb, bufferedMb, memoryTried, oldLetsGo, refused, roomGone, roomShare, triedAppend } from './room.js';

/** Request more once less than this is buffered ahead of the playhead (s; no more than the server means to send:
 * loadAhead), unless more than SABR_AHEAD_MB of the track is (engine.ts roomAhead); trimmed to half once BEHIND_S or
 * BEHIND_MB lie behind it. It was 10 s, with the megabytes all engines have (32: 11 s of a 4K60 video): the server
 * sends in bursts, and now and then, for 8-30 s, only about as fast as the video plays (seen on the TV, 2026-12-04:
 * 17-30 Mbit/s for a 22.6 Mbit/s video on a 94 Mbit/s line that carried nothing else), and an answer taken whole is
 * of use only once all of it has come: with the server held to 1.1 times the video's rate (sabrTried.slow) the picture
 * stood 3 times in 110 s, 0.1 s ahead at the least; loading 20 s ahead never (7.0 s at the least, 13.4 s the median).
 * No more megabytes than leave the TV's video buffer room: it takes about 90 MB (a 4K60 video loaded as far as it
 * would go, 2026-12-05: "full" with 88 and 91 MB in it), and holds what lies behind (BEHIND_MB), this, and the
 * segment coming (13-17 MB of a 4K60 video). With 56 MB ahead it was full again and again as it played, and a jump
 * forward past what was loaded, all of it behind then, had its landing's first piece refused: nothing may be removed
 * while the TV seeks, and the picture hung until the next key (19 s; makeRoom). Not fewer: a track asks when a
 * segment's end is passed, and with 40 MB a 22.6 Mbit/s video's asks came with 10-11 s ahead, each read by the worker
 * (CUT_S) */
var READAHEAD_S = 20;
/** Before a seek whose landing does not fit into the video's buffer with what it holds, that is brought down to this
 * (megabytes; makeRoom): room for the landing and what follows it until the picture moves and trim does its work; on
 * a TV with a smaller room its share of it (room.ts roomShare) */
var ROOM_MB = 40;
/** A seek still on its way when room is to be made is waited for this long from when it was asked (ms; looked at by
 * the engine's tick where no 'seeked' comes: half a second more at the most): nothing may be removed during it. Then
 * the next seek goes without (trim's last resort is left) */
var ROOM_WAIT_MS = 1000;
/** Until its first answer tells, the server is taken to send this far ahead of the playhead (ms), and the engine
 * asks only from AHEAD_SLACK_S short of what it means to send: asked with more ahead it sends nothing and has the
 * engine wait 2 s */
var SERVER_AHEAD_MS = 15000;
var AHEAD_SLACK_S = 1;
var READAHEAD_MIN_S = 10;
/** With less than this loaded ahead of the playhead (s; whole segments) a video answer is read by the worker as it
 * comes, where one can be had, each segment that carries on what is loaded into the buffer by its parts (parts): the
 * server sends in bursts only for a while after a start or a seek, then about as fast as the video plays (a 22.6
 * Mbit/s video's answers on the TV's 94 Mbit/s line, 2026-12-04: 19 of 45 in five minutes at 0.9 to 1.8 times its
 * rate, a 28 MB one in 9.4 s), and an answer taken whole is of use only once all of it has come: asked with 5.4 s
 * ahead after a jump, 6.2 s of video came in 6.5 s and the picture stood 1.9 s. With this much ahead an answer is cut
 * at its next segment, and the next is taken whole, as bytes: more than such an answer takes to come at the video's
 * own rate. The worker reads an answer as text, each read costing as much as all the text so far
 * (api/sabr-stream.ts), its memory twice the answer's bytes and as much again for each copy a read leaves behind:
 * one that has brought TEXT_MOST is cut at its next segment too, and asked on in a new request (a dense video's
 * answer: one segment, 13-17 MB of a 4K60 one; with answers of two, up to 32 MB, the TV's free memory fell to 119 MB
 * at the least in 200 s of jumps under a server held to the video's rate, against 214 MB with answers taken whole) */
var CUT_S = 12;
var TEXT_MOST = 12 * MB;
/** And only where it is needed: the server has paced an answer within PACED_MS (one that took a second or more came
 * at under NEAR_PACE times the format's rate: its bursts are spent, and the answers after a seek come no faster
 * either), or less than THIN_S lies ahead (an answer taken whole takes 1.5-3 s to come in a burst). Where the server
 * sends in bursts an answer is taken whole, as before: read as it comes whenever under CUT_S lay ahead, the page was
 * at its parts and appends as a second jump came a second after the first, and that jump's requests were 50 to 140 ms
 * later (the TV, 2026-12-05: 70 jumps of the released build against 48, the second request's header after 253 ms
 * against 136) */
var THIN_S = 5;
var PACED_MS = 60000;
/** A start's or a seek's first answer runs on to twice that: its second segment comes while the start's window is
 * still up, whole in any case, and cut after the first it cost a request of its own before the picture had moved
 * (the first answers ran through two segments before: 22-33 MB) */
var FIRST_TEXT_MOST = 24 * MB;
/** A segment goes into the buffer by its parts only where all of it fits with what the track holds under this
 * (megabytes): the TV's video buffer says "full" at about 90, and full with a segment half in nothing may be removed
 * from it (a removal then makes the TV drop the segment's rest). One that does not fit comes whole, and waits. On a
 * TV with a smaller room its share of it (room.ts roomShare; fitMb) */
var FIT_MB = 84;
/** The buffer said full with a segment half in all the same: from then on only what fits under what it held, less
 * this (megabytes; never under ROOM_MB: the buffer may hold megabytes no segment of the track counts any more) */
var FIT_SLACK_MB = 6;
/** While less than NEAR_S is in the buffer ahead of the playhead and an answer the worker reads comes at under
 * NEAR_PACE times the format's rate (a server pacing it; judged every NEAR_RATE_MS by the bytes that came), the
 * worker is told to read each time a third of what is in the buffer has come, NEAR_STEP_S to NEAR_STEP_MOST_S of the
 * format (NEAR_MIN bytes at least), not by its own steps, megabytes apart (a step that takes as long to come as it
 * plays reaches the buffer as the one before it runs out; and the next segment's header, which the page must see to
 * take it by its parts, lies in such a step). No oftener: each read costs as much as all the text so far, and leaves
 * a copy of it behind. Not while a start's or a jump's first piece is still to come whole, and not in a burst: a
 * start's reads stay as they were measured */
var NEAR_S = 3;
var NEAR_PACE = 1.5;
var NEAR_RATE_MS = 200;
var NEAR_STEP_S = 0.3;
var NEAR_STEP_MOST_S = 1;
var NEAR_MIN = 64 * 1024;
/** What lies loaded ahead of the playhead beyond its own run of segments (left by a jump back to before it) is let go
 * from the far end once the two hold more than this (megabytes: about what the run alone may hold, SABR_AHEAD_MB and
 * half a segment): a 4K60 video's old megabytes stayed in the buffer beside as much again, more than it takes. On a
 * TV with a smaller room its share of it (room.ts roomShare) */
var STRAY_MB = 56;
/** A streamed answer's text is read at once (for a segment's header; at each progress until the video segment's has
 * come, where a resume start or a jump waits for it to ask for the sound: read only when due, that request went out a
 * progress event or two later, 50-100 ms), when the segment coming in is whole (the header
 * tells its length) and every this many bytes meanwhile (bytes), not at each progress: each read costs as much as all
 * the text so far (a 4K start's first answer, 17 MB, on the TV: 20 reads at each progress take 2.1 s, 6 when due 1.2 s;
 * a single read at the end shows the picture 0.8 s later) */
var READ_EVERY = 4 * MB;
/** While a resume start or a jump waits for the video segment's header, the text is read at each progress up to this
 * many bytes (the header comes within the answer's first kilobytes; an answer that never brings it is not read whole
 * at every progress) */
var SNAP_READ = 512 * 1024;
/** A start from under this far in (s) is one from 0: a video's first segment is at least this long, and a start lands
 * on its segment's keyframe */
var FROM_START_S = 2;
/** An init goes into the buffer with the segment behind it as one append where that segment is at most this large
 * (joining them copies it once) */
var JOIN_BYTES = 1024 * 1024;
/** Refused (HTTP 403, or the server asking for a new /player reply: 'expired'), neither track is asked again for this
 * long (ms): the refusal is the address's, which both ask, and it is not asked at every tick (nor at a seek) while the
 * ladder's renewal in place is on its way (renew asks at once); one that comes later than this is asked again, once */
var EXPIRED_WAIT_MS = 5000;
/** Where a start's first piece is whole in an answer is told to the worker this many bytes on: its parts' own headers */
var PIECE_SLACK = 1024;
/** A start's or a seek's first video segment goes into the buffer as it comes: first once about FIRST_S of the format
 * are in (FIRST_MIN to FIRST_MAX bytes: this TV shows a start's picture with ~0.18 s of video in, and a dense 4K
 * keyframe with those frames is ~1.4 MB; as dash.ts's first piece), then each time as much again has come (so the
 * reads, each costing as much as all the text so far, stay few: for 22 MB five, not one every megabyte) */
var FIRST_S = 0.45;
var FIRST_MIN = 384 * 1024;
var FIRST_MAX = 1600 * 1024;
/** A video answer brings its first second slower than a dense format plays: the connection is new at each. With
 * FIRST_S of 4K60 in HDR (29 Mbit/s) in, the TV's picture ran dry 0.6 s in and stood 1.7 to 2.7 s, in five of seven
 * first starts of a run of the app (2026-11-25); in the starts after them too, shorter: with 0.22 s of a 22 Mbit/s
 * video in, the next part 0.4-0.6 s behind, the picture stood at 0.1-0.3 s in 3 of 14 starts (2026-12-04). So a dense
 * format's first piece (one of DENSE_BYTES or more: about 18 Mbit/s up) is FIRST_COLD_S of it, FIRST_COLD_MAX bytes at
 * most: the picture a moment later, and enough behind it to last until the line has come up. Not at a jump's landing
 * while the answers come fast (SabrEngine.small: none under QUICK_SPEED times the format's rate): with FIRST_S of it
 * a jump to where nothing was loaded lands 0.61 s after the key, with FIRST_COLD_S 0.97 s (the medians of 7 jumps
 * each, 2026-12-05), and none of 13 stood; where they come about as fast as the video plays, FIRST_COLD_S is what
 * the picture lives on until the next part is in */
var FIRST_COLD_S = 1.2;
var FIRST_COLD_MAX = 5 * MB;
var DENSE_BYTES = MB;
/** A sound's switch in place is made within a segment only with this much of the segment left after its point (s):
 * nearer its end, from the end */
var SOUND_CUT_MIN_S = 0.5;
/** An answer all there whose text is not all read yet (a segment going in by its parts, the buffer busy): looked at
 * again this often (ms) */
var REST_MS = 30;
/** Answers in a row that only name another address are followed at once this many times; then as ones with nothing new */
var REDIRECTS = 3;
/** Answers in a row that bring a track nothing new before it gives up */
var EMPTY_ANSWERS = 5;
/** A track the server had nothing new for that often, with media ahead, is asked again once the playhead has moved
 * this far (s) */
var STILL_MOVED_S = 1;
/** The video's buffer full while a seek is on its way: what lies behind is removed after this long (ms; trim) */
var FULL_SEEK_MS = 1500;
/** The video answers whose speeds judge the line for a seek's window (their median: one alone may be a pause of the
 * page) */
var SPEEDS = 3;
/** A start's first segments told in the play log (SabrEngine.tell) */
var TOLD = 8;
var JUMP_TOLD = 6;
/** The seeks' windows' audio cuts kept (SabrEngine.tails) */
var TAILS = 4;
/** Track types for a request (enabledTrackTypesBitfield) */
var SOUND = 1;
var PICTURE = 2;

/** A segment a track has: its number, times (ms) and bytes; in the buffer, or still to be appended */
interface Piece extends HandedPiece {
    appended: boolean;
}

class Track {
    sb: SourceBuffer | null = null;
    /** Its init segment is in (or on its way into) the buffer, and its timescale (an MP4's) */
    inited = false;
    scale = 0;
    /** Segments to append, in order */
    queue: SabrSegment[] = [];
    /** The segments it has, by number */
    pieces: Piece[] = [];
    /** Its last segment number (0: not known yet) */
    last = 0;
    id: FormatId;
    xhr: XMLHttpRequest | null = null;
    waitUntil = 0;
    failures = 0;
    /** Answers in a row that brought it nothing new; its buffer was full at the last append */
    empty = 0;
    full = false;
    /** Answers in a row that only sent it to another address */
    redirects = 0;
    /** Bumped by a seek outside its data and by stop: an answer still in flight is ignored */
    gen = 0;
    /** A media segment coming in whose parts go into the buffer as they come (SabrEngine.media): its number, the parts
     * waiting for the buffer, the bytes that came so far, whether it is whole, whether it carries on what is
     * loaded (on: in as it comes, no first piece waited for), and how many bytes it will be (null: none) */
    streamed: { num: number; parts: Uint8Array[]; bytes: number; whole: boolean; on: boolean; length: number } | null = null;
    /** The rest of segments that came whole by their parts, still to go into the buffer when the next one began to
     * come so (SabrEngine.parts), and their numbers (from the first to the last): appended first, alone (feed) */
    tail: { from: number; to: number; parts: Uint8Array[] } | null = null;
    /** Its request in flight: its number among the engine's (SabrEngine.rn) */
    rn = 0;
    /** The server had nothing new for it EMPTY_ANSWERS times with media ahead: where the playhead was (s; -1: not
     * so). Asked again once it has moved on (pump) */
    stillAt = -1;

    /** A segment that came in by its parts was let go half in the buffer: the buffer's parser is reset before the
     * next append (SabrEngine.feed) */
    torn = false;
    /** webOS 1-2, where the TV let go of media ahead of the playhead (SabrEngine.recount): nothing that starts at
     * keepsTo (ms) or later goes in while the playhead is between letGoAt and letGoTill (s) */
    letGoAt = 0;
    letGoTill = 0;
    keepsTo = 0;
    /** Taken over from another engine (SabrEngine.takeOver): where its first segment must go on, by number (-1: none
     * known) and time (ms), until one has (null: not taken over, or checked) */
    expect: { num: number; ms: number } | null = null;

    /** The bytes of a segment coming in by its parts that go in first, as one piece: FIRST_S of the format (small),
     * else FIRST_COLD_S of a dense one */
    firstPiece(small: boolean): number {
        return small ? this.piece : this.cold;
    }

    private piece: number;
    private cold: number;

    constructor(public format: Format, public kind: number) {
        this.id = idOf(format);
        this.piece = Math.max(FIRST_MIN, Math.min(FIRST_MAX, Math.round(format.bitrate / 8 * FIRST_S)));
        this.cold = this.piece < DENSE_BYTES ? this.piece : Math.max(this.piece, Math.min(FIRST_COLD_MAX, Math.round(format.bitrate / 8 * FIRST_COLD_S)));
    }

    /** Its request in flight dropped (an answer still on its way is ignored), the server's backoff and its empty
     * answers forgotten: asked anew at the next pump */
    unask(): void {
        this.gen++;
        if (this.xhr) {
            this.xhr.abort();
            this.xhr = null;
        }
        this.waitUntil = 0;
        this.empty = 0;
        this.stillAt = -1;
    }

    /** Another format of the same kind from here on (SabrEngine.switchVideo): named in the requests, its init still
     * to come */
    becomes(format: Format): void {
        this.format = format;
        this.id = idOf(format);
        this.inited = false;
    }

    /** Each contiguous run of its segments, in the request's form */
    buffered(): BufferedRange[] {
        var out: BufferedRange[] = [];
        var id = this.id;
        var first: Piece | null = null;
        this.pieces.forEach(function (p, i, all) {
            first = first || p;
            var next = all[i + 1];
            if (!next || next.num !== p.num + 1) {
                out.push({ format: id, startMs: first.startMs, durationMs: p.endMs - first.startMs, firstSegment: first.num, lastSegment: p.num });
                first = null;
            }
        });
        return out;
    }

    /** The run at t: where it ends (s) and how many bytes of it lie after t (none: t itself) */
    ahead(t: number): { end: number; bytes: number } {
        var at = this.at(t);
        if (at < 0) {
            return { end: t, bytes: 0 };
        }
        var bytes = 0;
        var i = at;
        for (; i < this.pieces.length && (i === at || this.pieces[i].num === this.pieces[i - 1].num + 1); i++) {
            bytes += this.pieces[i].size;
        }
        return { end: this.pieces[i - 1].endMs / 1000, bytes: bytes };
    }

    /** The piece at t (s; -1 none) */
    at(t: number): number {
        for (var i = 0; i < this.pieces.length; i++) {
            if (this.pieces[i].startMs / 1000 <= t + 0.1 && t < this.pieces[i].endMs / 1000) {
                return i;
            }
        }
        return -1;
    }

    /** It has all there is from t (s) */
    doneFrom(t: number): boolean {
        var last = this.pieces[this.pieces.length - 1];
        return this.last > 0 && !!last && last.num >= this.last && this.ahead(t).end >= last.endMs / 1000;
    }

    /** It has the segment at t (s), or all there is up to its end */
    covers(t: number): boolean {
        var last = this.pieces[this.pieces.length - 1];
        return this.at(t) >= 0 || this.last > 0 && !!last && last.num >= this.last && t >= last.endMs / 1000;
    }

    /** Segment num is still coming, or going into the buffer, by its parts */
    comes(num: number): boolean {
        return !!this.streamed && num === this.streamed.num || !!this.tail && num >= this.tail.from && num <= this.tail.to;
    }

    /** The segment coming in by its parts has its first part in the buffer */
    started(): boolean {
        var by = this.streamed;
        return !!by && this.pieces.some(function (p) { return p.num === by!.num && p.appended; });
    }

    /** A segment that came or comes by its parts is half in the buffer: a removal then makes the TV drop the rest of
     * it (not one whose every part is in, nor one with none in yet) */
    halfIn(): boolean {
        var by = this.streamed;
        return !!this.tail || !!by && this.started() && (!by.whole || by.parts.length > 0);
    }

    /** Queues a new segment, before those further on that wait already (a skip's landing: SabrEngine.later), and records
     * it among its pieces; false if it already has it */
    take(seg: SabrSegment): boolean {
        if (this.pieces.some(function (p) { return p.num === seg.num; })) {
            return false;
        }
        this.record(seg, seg.data.length);
        var i = this.queue.length;
        while (i > 0 && !this.queue[i - 1].init && this.queue[i - 1].num > seg.num) {
            i--;
        }
        this.queue.splice(i, 0, seg);
        return true;
    }

    /** A segment among its pieces, in order (size: its bytes, 0 while they come) */
    record(seg: SabrSegment, size: number): void {
        var i = 0;
        while (i < this.pieces.length && this.pieces[i].num < seg.num) {
            i++;
        }
        this.pieces.splice(i, 0, { num: seg.num, startMs: seg.startMs, endMs: seg.startMs + seg.durationMs, size: size, appended: false, format: this.format });
    }

    /** Its request is over: the segment coming in by its parts let go if not whole (unstream) */
    ended(): void {
        this.xhr = null;
        this.unstream();
    }

    /** The segment coming in by its parts will not be whole (its request failed, or its answer ended without it): let
     * go and asked for again, the buffer's parser reset first where a part of it is in (feed). Else it would count as
     * there for good, the server never asked for it again, and nothing behind it would go in. */
    unstream(): void {
        var by = this.streamed;
        if (by && !by.whole) {
            this.dropStreamed();
        }
    }

    /** The segment coming in by its parts let go: its piece forgotten, the buffer's parser reset before the next append
     * where a part of it is in (feed) */
    private dropStreamed(): void {
        var by = this.streamed;
        if (!by) {
            return;
        }
        this.torn = this.torn || this.started();
        this.pieces = this.pieces.filter(function (p) { return p.num !== by!.num; });
        this.streamed = null;
    }

    /** The rest still to go in of segments that came by their parts (tail) let go: those segments forgotten (asked
     * for again), the buffer's parser reset before the next append (feed) */
    private dropTail(): void {
        var tail = this.tail;
        if (!tail) {
            return;
        }
        this.torn = true;
        this.pieces = this.pieces.filter(function (p) { return p.num < tail!.from || p.num > tail!.to; });
        this.tail = null;
    }

    /** Drops the request in flight and queued, unappended segments (a seek outside its data) */
    restart(): void {
        this.unask();
        // (its tries counted anew: a go-on for a lost line, a jump; as the guest engine's drop and the live engine's
        // restart. Kept, one failure after the line was back was "network" at once and asked again at every tick)
        this.failures = 0;
        this.queue = this.queue.filter(function (q) { return q.init; });
        // (one coming in by its parts is not whole in the buffer: asked for again, written over what is there of it)
        this.dropStreamed();
        this.dropTail();
        this.pieces = this.pieces.filter(function (p) { return p.appended; });
    }
}

/** engine.ts Pieces, for the trim: a track's piece i, its start and bytes */
var PIECES: Pieces<Track> = {
    time: function (t, i) { return t.pieces[i].startMs / 1000; },
    size: function (t, i) { return t.pieces[i].size; }
};

/** A format as the requests name it */
function idOf(format: Format): FormatId {
    return { itag: format.itag, lmt: format.lmt, xtags: format.xtags };
}

/** A Short's first video answer fetched while the Short before it plays (aheadFirst), as YouTube's web player loads
 * the next Short: its /player and first answer about a second into a Short; on the TV, 2026-12-18, it played 30-60 ms
 * after Down, MeeTube's 0.46-0.96 s, which asked at Down. Also the next video's where a video's end plays it at once
 * (own-player.ts FIRST_AHEAD_S). One at a time */
interface Ahead {
    /** The request it answers (aheadKey) */
    key: string;
    /** Its bytes as they came, up to where its first video and its first sound segment are whole (a start's first
     * answer brings the sound's around the video's, and is cut about there: the rest comes with the next request) */
    chunks: Uint8Array[];
    /** When it was whole (-1: still coming), its request while it comes, and the timer that lets it go */
    at: number;
    xhr: { abort(): void } | null;
    timer: number;
}
var ahead: Ahead | null = null;
/** A first answer fetched ahead is kept for this long after it came (ms; sabrTried.aheadKeep: s): its server's state
 * for the next request (the answer's cookie) is not known to keep longer; a Short watched longer asks at Down, as
 * ever */
var AHEAD_KEEP_MS = 60000;
/** One that brought this much (bytes) without both is let go (one with its video segment kept); one whose first video
 * segment ends past it (its header tells its length: a 4K video at 60 frames, ~10 MB and more), at that header */
var AHEAD_MOST = 8 * MB;

/** What a start's first video request asks, as far as its answer depends on it: the address, both formats (a sound's
 * stable-volume or boosted copy has its own xtags), the sound track and its volume */
function aheadKey(url: string, video: Format, audio: Format): string {
    return [url, video.itag, video.lmt, video.xtags, audio.itag, audio.lmt, audio.xtags, audio.track || '', audio.drc ? 1 : 0].join(' ');
}

/** Bytes of a text read as x-user-defined, from `from` to `to` */
function textBytes(text: string, from: number, to: number): Uint8Array {
    var b = new Uint8Array(to - from);
    for (var i = 0; i < b.length; i++) {
        b[i] = text.charCodeAt(from + i) & 0xff;
    }
    return b;
}

/** Fetches the first video answer of a start from startAt (s) with these formats ahead (a Short's, while the one before
 * it plays; the next video's, near the end of one that plays it at once): the request the engine's start makes first
 * (SabrEngine.ask: video, from 0, nothing held), its answer read up to its first whole video and sound segments and
 * kept for that start (takeAhead). Not for a start past FROM_START_S (it snaps by its answer), nor while a test fakes
 * the network. Cost: one SABR request (a segment of video and one of sound, ~1-2 MB in 1080p, up to AHEAD_MOST in 4K;
 * where the video segment is bigger, only what came before its header)
 * per Short seen long enough, or per video played to such an end, in place of the start's own first request where it
 * is taken */
export function aheadFirst(sabr: Sabr, video: Format, audio: Format, startAt: number): void {
    var key = aheadKey(sabr.url, video, audio);
    if (startAt >= FROM_START_S || fakedNet() || sabrTried.noAhead || ahead && ahead.key === key) {
        return;
    }
    dropFirstAhead();
    var mine: Ahead = { key: key, chunks: [], at: -1, xhr: null, timer: 0 };
    ahead = mine;
    var body = sabrRequest({
        playerMs: 0, rate: pace(), tracks: PICTURE, video: idOf(video), audio: idOf(audio), height: video.height, elapsedMs: 0,
        sinceSeekMs: 0, bandwidth: 0, audioTrack: audio.track || '', drc: !!audio.drc, initialized: [], buffered: [],
        config: base64Bytes(sabr.config), client: sabr.client, cookie: null, contexts: [], unsent: []
    });
    var url = onNetwork(sabr.url) + '&rn=1';
    youtubePage().then(function (w) {
        if (ahead !== mine) {
            return;
        }
        // (by a worker of youtube.com's page, as the engine reads a start's first answer; else as text)
        var stream = streamRequest(w);
        // (shaped as the engine shapes it: StreamRequest has what is used here)
        var xhr = stream as unknown as XMLHttpRequest || new (w as unknown as { XMLHttpRequest: typeof XMLHttpRequest }).XMLHttpRequest();
        mine.xhr = xhr;
        var read = 0;
        var picture = false;
        var sound = false;
        // (the first video segment's end in the answer, as its header tells it: bytes)
        var big = 0;
        // (its segments told without their data copied: the bytes are kept as they came, for the start's own reader)
        var reader = new SabrReader(function (seg) {
            picture = picture || !seg.init && seg.itag === video.itag;
            sound = sound || !seg.init && seg.itag === audio.itag;
        }, function (seg) {
            var end = !picture && !seg.init && seg.itag === video.itag ? reader.segmentEnd() : 0;
            if (end > AHEAD_MOST) {
                big = end;
            }
        }, function () { return true; });
        // (whole: both in, or its video segment where no more is to come of it)
        var keep = function (): void {
            mine.at = Date.now();
            mine.xhr = null;
            xhr.abort();
            note('sabr ahead', 'a first answer fetched ahead: ' + Math.round(read / 1024) + ' KB');
            mine.timer = setTimeout(function () {
                if (ahead === mine) {
                    dropFirstAhead();
                }
            }, sabrTried.aheadKeep ? sabrTried.aheadKeep * 1000 : AHEAD_KEEP_MS) as unknown as number;
        };
        var take = function (end: boolean): void {
            var text = stream ? '' : xhr.responseText;
            var got = stream ? stream.take() : text.length > read ? [textBytes(text, read, text.length)] : [];
            for (var c = 0; c < got.length && !(picture && sound) && !big; c++) {
                read += got[c].length;
                mine.chunks.push(got[c]);
                reader.push(got[c]);
            }
            if (big) {
                note('sabr ahead', 'none fetched ahead: its first video segment ends ' + Math.round(big / MB) + ' MB into the answer, let go after ' + Math.round(read / 1024) + ' KB');
                dropFirstAhead();
            } else if (picture && (sound || end || read > AHEAD_MOST)) {
                keep();
            } else if (end || read > AHEAD_MOST) {
                dropFirstAhead();
            }
        };
        var lost = function (): void {
            if (ahead === mine && mine.at < 0) {
                dropFirstAhead();
            }
        };
        try {
            xhr.open('POST', url, true);
            if (stream) {
                stream.reads = { early: 0, first: 0, most: READ_EVERY };
            }
            xhr.overrideMimeType('text/plain; charset=x-user-defined');
            xhr.timeout = TIMEOUT_MS;
            xhr.onprogress = function () {
                if (ahead === mine && mine.at < 0 && xhr.status >= 200 && xhr.status < 300) {
                    take(false);
                }
            };
            xhr.onload = function () {
                if (ahead === mine && mine.at < 0 && xhr.status >= 200 && xhr.status < 300) {
                    take(true);
                }
                lost();
            };
            xhr.onerror = xhr.ontimeout = lost;
            xhr.send(body);
        } catch (e) {
            lost();
        }
    }, function () {
        if (ahead === mine) {
            dropFirstAhead();
        }
    });
}

/** The first answer fetched ahead let go (one still coming: its request ended): the Shorts screen left, another
 * fetched in its place, its keep time over */
export function dropFirstAhead(): void {
    var was = ahead;
    ahead = null;
    if (was) {
        clearTimeout(was.timer);
        was.chunks = [];
        if (was.xhr) {
            was.xhr.abort();
        }
    }
}

/** The first answer fetched ahead for a start's first video request (key: aheadKey), as the request the engine would
 * have sent (replayed): its bytes given at once, as a worker gives them; null: none whole for it (one for another
 * start, or still coming, is let go: the start asks itself) */
function takeAhead(key: string): StreamRequest | null {
    var a = ahead;
    if (!a || a.key !== key || a.at < 0) {
        dropFirstAhead();
        return null;
    }
    var chunks = a.chunks;
    // (its bytes the replay's alone from here)
    a.chunks = [];
    dropFirstAhead();
    note('sabr ahead', 'the first answer fetched ahead taken, ' + (Date.now() - a.at) + ' ms after it came');
    return replayed(chunks);
}

/** A request whose answer is these bytes, given at once (shaped as a worker's: StreamRequest) */
function replayed(chunks: Uint8Array[]): StreamRequest {
    var size = 0;
    chunks.forEach(function (c) { size += c.length; });
    // (stallWatch's: its timer cleared at the end)
    var ended: (() => void) | null = null;
    var over = false;
    var end = function (): void {
        over = true;
        if (ended) {
            ended();
            ended = null;
        }
    };
    var r: StreamRequest = {
        status: 200, timeout: 0, reads: { early: 0, first: 0, most: 0 }, keep: false, first: -1, firstPage: -1,
        onprogress: null, onload: null, onerror: null, ontimeout: null,
        open: function () { return undefined; },
        overrideMimeType: function () { return undefined; },
        readAt: function () { return undefined; },
        addEventListener: function (type: string, listener: () => void) {
            if (type === 'loadend') {
                ended = listener;
            }
        },
        abort: function () {
            if (!over) {
                end();
            }
        },
        // (once the engine's sending is over: no timer's wait)
        send: function () {
            Promise.resolve().then(function () {
                if (!over && r.onprogress) {
                    r.onprogress({ loaded: size });
                }
                if (!over && r.onload) {
                    r.onload();
                }
                if (!over) {
                    end();
                }
            });
        },
        take: function () {
            var all = chunks;
            chunks = [];
            return all;
        }
    };
    return r;
}

/** A segment a track taken over is sent may lie this far from where the segments handed over say (ms): their times
 * are the index's or the server's, a frame apart at most; one numbered as they are not is a segment or more away */
var ALIGN_MS = 100;

/** Where a track taken over (takeOver) must go on: the segment after the run of what it holds at t (s), by its number
 * and time (ms); nothing held there: none, and t */
function expected(track: Track, t: number): { num: number; ms: number } {
    var pieces = track.pieces;
    var i = track.at(t);
    if (i < 0) {
        return { num: -1, ms: Math.round(t * 1000) };
    }
    while (i + 1 < pieces.length && pieces[i + 1].num === pieces[i].num + 1) {
        i++;
    }
    return { num: pieces[i].num + 1, ms: pieces[i].endMs };
}

/** Whether segment h, the first a track taken over is sent, goes on where it must (Track.expect): it begins no later
 * than there (no hole), and where its number is the one expected or one handed over, at that one's time */
export function goesOn(expect: { num: number; ms: number }, pieces: { num: number; startMs: number }[], num: number, startMs: number): boolean {
    if (startMs > expect.ms + ALIGN_MS) {
        return false;
    }
    var known = num === expect.num ? expect.ms : -1;
    for (var i = 0; known < 0 && i < pieces.length; i++) {
        if (pieces[i].num === num) {
            known = pieces[i].startMs;
        }
    }
    return known < 0 || Math.abs(startMs - known) <= ALIGN_MS;
}

/** The keyframes a jump into a segment may land on (s): its own, and the next one's where another follows it (endMs:
 * -1 none); engine.ts jumpTarget takes the nearer on the jump's side of where it came from, as for a guest's jump by
 * its index (a landing between keyframes has this TV decode from the one before it, 2-8 s for a 4K video) */
function keyframes(startMs: number, endMs: number): number[] {
    return endMs >= 0 ? [startMs / 1000, endMs / 1000] : [startMs / 1000];
}

/** Where a jump from `from` (s; -1: a start) past a part skipped up to t (s) lands by the video segment there (its
 * start and end, ms; last: the video's last one, no keyframe follows): KEYFRAME_IN into the segment if t is at most
 * that far into it; else by engine.ts landingBetween its keyframe and the next one's (load: the format's
 * decodeLoad). covered: a start whose stretch before t the player plays through hidden (Engine.past); in a video
 * too heavy for it (PAST_LOAD_MAX) a landing between keyframes, on t itself, stays on the keyframe before */
function startFrom(startMs: number, endMs: number, last: boolean, t: number, load: number, from: number, covered?: boolean): number {
    var start = startMs / 1000;
    var to = t <= start + KEYFRAME_IN ? start + KEYFRAME_IN : landingBetween(start, last ? -1 : endMs / 1000, t, load, from);
    return covered && load > PAST_LOAD_MAX && to === t ? start + KEYFRAME_IN : to;
}

/** How heavy a format is for the TV's decoder (engine.ts decodeLoad) */
function heavy(f: Format): number {
    return decodeLoad(f.width, f.height, f.fps);
}

/** A start past a part to skip (Engine.past) lands between keyframes only in a video no heavier than this
 * (decodeLoad): up to it the TV decodes to the place far sooner than it plays there, above it no sooner, the clock
 * running on meanwhile. On the 2017 TV, 2026-12-01, a part ending 4.3 s after a keyframe, the picture after the
 * start: 1.7 s at 1080p and 60 fps (load 0.25), 3.0 s at 1440p and 60 fps (0.44), against about 5 s played through
 * hidden; at 2160p and 60 fps (1) 7.2 s, the first 2.2 s after the part not shown. 2160p at 50 fps (0.69) was not
 * measured and stays with the heavy ones. */
var PAST_LOAD_MAX = 0.5;
/** A video segment that ends this near the format's length (s) is its last one: told so at a start's first header,
 * before the answer has said how many there are (Track.last), so that no landing is put on a keyframe after it */
var LAST_END_S = 0.5;

/** Whether the video segment num, ending at endMs, is the track's last: so said by the server (Track.last), or ending
 * within LAST_END_S of the format's length (no keyframe after it to land on) */
function isLast(track: Track, num: number, endMs: number): boolean {
    var length = track.format.duration;
    return track.last > 0 && num >= track.last || length > 0 && endMs / 1000 >= length - LAST_END_S;
}

/** Parts as one array (one part: itself) */
function joined(parts: Uint8Array[]): Uint8Array {
    if (parts.length === 1) {
        return parts[0];
    }
    var size = 0;
    parts.forEach(function (p) { size += p.length; });
    var all = new Uint8Array(size);
    var at = 0;
    parts.forEach(function (p) {
        all.set(p, at);
        at += p.length;
    });
    return all;
}

/** Marks a track's piece of a media segment as in the buffer */
function markAppended(track: Track, seg: SabrSegment): void {
    if (!seg.init) {
        markNums(track, seg.num, seg.num);
    }
}

/** Marks a track's pieces of the segments numbered from..to as in the buffer */
function markNums(track: Track, from: number, to: number): void {
    track.pieces.forEach(function (p) {
        if (p.num >= from && p.num <= to) {
            p.appended = true;
        }
    });
}

/** The bytes of the segments a track has in its buffer, one coming in by its parts with what came of it (for the TV's
 * room: room.ts; rather more than less, as its piece counts none until it is whole) */
function appendedBytes(track: Track): number {
    var bytes = track.streamed ? track.streamed.bytes : 0;
    for (var i = 0; i < track.pieces.length; i++) {
        bytes += track.pieces[i].appended ? track.pieces[i].size : 0;
    }
    return bytes;
}

/** The bytes of the segments a track holds, in its buffer or waiting for it (one still coming by its parts: none yet) */
function held(track: Track): number {
    var bytes = 0;
    for (var i = 0; i < track.pieces.length; i++) {
        bytes += track.pieces[i].size;
    }
    return bytes;
}

/** (a test on a TV, sabrTried.watch) Why a segment an answer read as it comes brought does not go in by its parts */
function notByParts(h: SabrSegment, why: string): void {
    if (sabrTried.watch) {
        note('sabr whole', '#' + h.num + ': ' + why);
    }
}

/** How many bytes the segment h of track will be: as its header tells, else by the format's rate */
function lengthOf(track: Track, h: SabrSegment): number {
    return h.length || Math.round(track.format.bitrate / 8 * h.durationMs / 1000);
}

/** A test on a TV (api/sabr.ts sabrTried.slow, slowAfter; made for a video request while slow is set): the answer held
 * to slow times the video's own rate from slowAfter s into the engine's life (born) on, as a server that sends no
 * faster than the video plays. What the worker read is handed on at that rate (take: of the chunks given and those
 * kept, what may go now, read bytes having gone; again is called when more may; held: some are kept); an answer
 * taken whole waits until it would have come (wait: ms from now) */
interface Pacer {
    take(chunks: Uint8Array[], read: number): Uint8Array[];
    held(): boolean;
    wait(bytes: number): number;
}
function pacer(bitrate: number, born: number, asked: number, again: () => void): Pacer {
    var kept: Uint8Array[] = [];
    var timer = 0;
    var on = function (): boolean {
        return Date.now() - born > (sabrTried.slowAfter || 0) * 1000;
    };
    // (bytes a ms)
    var rate = function (): number {
        return bitrate * (sabrTried.slow || 1) / 8000;
    };
    return {
        take: function (chunks: Uint8Array[], read: number): Uint8Array[] {
            kept = kept.concat(chunks);
            var may = on() ? Math.floor(rate() * (Date.now() - asked)) - read : Infinity;
            var out: Uint8Array[] = [];
            while (kept.length && may > 0) {
                var c = kept[0];
                if (c.length <= may) {
                    kept.shift();
                } else {
                    kept[0] = c.subarray(may);
                    c = c.subarray(0, may);
                }
                out.push(c);
                may -= c.length;
            }
            if (kept.length && !timer) {
                timer = setTimeout(function () {
                    timer = 0;
                    again();
                }, 100) as unknown as number;
            }
            return out;
        },
        held: function (): boolean {
            return kept.length > 0;
        },
        wait: function (bytes: number): number {
            return on() ? bytes / rate() - (Date.now() - asked) : 0;
        }
    };
}

export class SabrEngine implements Engine {
    /** Engine.bySabr: the account's streams */
    bySabr = true;
    loaded?: (bytes: number, ms: number) => void;
    /** When it was made, and when it last sought (the requests tell the server how long ago: its readahead grows with
     * them); how far ahead of the playhead the server's last answer said it means to send the video (ms; 0: none yet) */
    private born = Date.now();
    private sought = Date.now();
    private serverAheadMs = 0;
    /** The number of the last request asked before the last seek (go): a video request with it or a lower one is from
     * before that seek (narrow) */
    private before = 0;
    /** The picture goes with the small first piece (Track.firstPiece): a jump's landing while the answers come fast */
    private small = false;
    /** A seek waits for the one on its way to end, to make room first (makeRoom) */
    private roomWaits = false;
    /** When the server last paced an answer (ms; -1: not seen to): paced */
    private pacedAt = -1;
    /** What a segment that goes in by its parts must fit under with what the track holds (megabytes: FIT_MB, less
     * once the buffer said full below it) */
    private fits = FIT_MB;
    /** webOS 1-2 (pushesOut, recount) */
    private old = oldEngine();
    private tracks: Track[] = [];
    /** The sound of a picture alone (load): named in its requests as ever, asked for in none */
    private unheard: Track | null = null;
    /** How many of the start's segments the play log was told of (tell) */
    private told = 0;
    private timer = 0;
    private stopped = false;
    private listeners: Listeners = {};
    private pipe: Pipeline | null = null;
    private startAt = 0;
    /** At most this far ahead (s; 0: READAHEAD_S): hold */
    private most = 0;
    private url: string;
    private config: Uint8Array;
    /** The last answer's cookie, and the contexts the server gave and wants sent */
    private kept = new SabrKept();
    /** Refused: no request before this (expired) */
    private heldUntil = 0;
    /** The address refused, no answer since (expired): nothing asked while paused; '403' asked again after the hold
     * (asksAgain), 'reload' (the server asking for a new /player reply) only with new streams */
    private turnedAway: '' | '403' | 'reload' = '';
    private rn = 0;
    /** A seek waiting for the metadata, idle buffers and both tracks covering it (-1: none); snap: a resume start or a
     * jump to where no segment is known, moved to the video keyframe there once its first segment header arrives (the
     * TV decodes from the keyframe anyway, at ~2.3x: landing on it saves that); snapFrom: the jump's origin (-1: a
     * resume start), a forward jump snapping only to a keyframe still ahead of it; snapPast: a jump past a skipped
     * part, or a start told to pick its place (near, past), landing by the segment the answer brings there
     * (startFrom) */
    private pending = -1;
    /** The video format a switch in place is still to be made to (switchVideo; null: none), and whether from where
     * what is loaded ends */
    private switchTo: Format | null = null;
    private switchAfter = false;
    /** The sound format a switch in place is still to be made to (switchAudio; null: none), and how far ahead of the
     * playhead it is to be heard (s) */
    private soundTo: Format | null = null;
    private soundAhead = 0;
    private snap = false;
    private snapFrom = -1;
    private snapPast = false;
    private stuckTimer = 0;
    /** The window up (s; 0: none): a start's, or a seek's (narrow); the real length, the audio segment across it, where
     * it ended (-1: the audio's append window reset) */
    private window = 0;
    private length = 0;
    private cut: SabrSegment | null = null;
    private cutAt = -1;
    /** A seek (not a start's own) waits to be asked: it may get a window of its own (narrow). clearing: that window's
     * end while what lies past it is being removed (0: not) */
    private going = false;
    private clearing = 0;
    /** Where the seek of the seek's window up landed (s; -1: no seek's window up), when that seek ended (ms; 0: not
     * yet), and when the last seek was asked (ms) */
    private landed = -1;
    private seekedAt = 0;
    private soughtAt = 0;
    /** An answer's bytes are being read (read): no append meanwhile */
    private reading = false;
    /** The seek on its way was asked before its media was in (a start's own, a jump's into a segment coming in) */
    private ahead = false;
    /** The video's length is still to be told: after the first seek of a start on a kept pipeline (load, settle) */
    private lengthDue = false;
    /** A start's window: whether it began to play, when (ms) and where (s); it lifts once the picture moved (land) */
    private played = false;
    private playedAt = 0;
    private playedFrom = 0;
    /** A seek whose window must remove waits for the seek on its way (waitSeek: 1; -1: waited QUICK_WAIT_MS, no
     * window) */
    private waits = 0;
    private waitTimer = 0;
    /** Where seeks' windows cut the audio buffer, and sound switches made within a segment (s; the last TAILS): the
     * audio segment across one, sent again or in the new sound, goes in from there on only (resume) */
    private tails: number[] = [];
    /** The last video answers' speeds (bit/s; those of SPEED_BYTES or more, up to SPEEDS) */
    private speeds: number[] = [];
    /** Seeks get a window of their own (Engine.quick) */
    quick = false;
    /** A start in the middle of a video that was playing (Engine.near: a speed or a format picked): it lands by the
     * segment there as a jump past a skipped part does (startFrom), on the place itself where the keyframe after is
     * not the sooner way on, not on the keyframe before (up to a segment, ~5 s, seen again: 2026-11-27 at a speed
     * picked, 5.1 and 6.0 s back) */
    near = false;
    /** A start at or just after the end of a part to skip (Engine.past): it lands by the segment there as a jump past
     * the part does (startFrom), not on the keyframe before with the part's tail ahead of its picture; but for a
     * landing between keyframes in a heavy video (PAST_LOAD_MAX), which stays on the keyframe before. Where it is the
     * next segment's keyframe, the segment its first answer brought is let go and that one asked for (header). It
     * is the start's alone: a jump made later in the video lands as any jump */
    past = false;

    /** A track taken over was sent a segment that does not go on where it must (follows): nothing more is taken */
    private misfit = false;
    /** Engine.skips: the parts the player will skip, not skipped yet */
    skips: () => Skip[] = function () { return []; };
    /** The next of them as the last pump saw it (partAhead; null: none) */
    private part: Skip | null = null;
    /** Tracks taken over still waiting for their first segment (expect): segments are only checked while some are */
    private taking = 0;

    /** onFail: 'expired', 'protection', 'sabr', 'network', 'media'; 'handover', for one that took over (takeOver) */
    private onFail: (why: string) => void;
    /** The line is down: no request is made (wait) */
    private lineWait = false;

    constructor(private video: HTMLVideoElement, private sabr: Sabr, onFail: (why: string) => void) {
        // A failed decoder's pipeline is not kept for the next video
        this.onFail = spoilingFail(onFail);
        this.url = sabr.url;
        this.config = base64Bytes(sabr.config);
    }

    /** Plays the formats from startAt (s); the first requests go out while Media Source opens */
    load(video: Format, audio: Format, startAt: number, _preview?: boolean, alone?: boolean): void {
        var self = this;
        this.tracks = [new Track(video, PICTURE), new Track(audio, SOUND)];
        if (alone) {
            this.unheard = this.tracks.pop() as Track;
        }
        // (a start this near the beginning lands on the first segment's keyframe, at 0: as a start from 0, with no
        // header to wait for before its seek and its sound)
        if (startAt < FROM_START_S) {
            startAt = 0;
        }
        this.startAt = startAt;
        this.length = Math.max(video.duration, alone ? 0 : audio.duration) || 1;
        if (startAt > 0) {
            this.pending = startAt;
            this.snap = true;
            this.snapFrom = -1;
            this.snapPast = this.near || this.past;
        } else {
            this.openWindow(0);
        }
        this.pump();
        // The pipeline the previous video left if it fits these formats, else a fresh one
        // (a start from a resume point seeks itself, once its keyframe's header is in: no seek by the pipeline before)
        openPipeline(this.video, alone ? [video.mime] : [video.mime, audio.mime], startAt > 0).then(function (pipe) {
            self.pipe = pipe;
            // Stopped meanwhile: kept for the next video
            if (self.stopped) {
                keepPipeline(self.video, pipe);
                return;
            }
            // (a start that seeks on a kept pipeline: the length after its seek, settle; the video stands where
            // the last one did until then, maybe past this one's window)
            // (also where a jump has taken the start's place: the video stands where the last one did all the same)
            self.lengthDue = startAt > 0 && self.video.readyState >= 1;
            self.attach(pipe, !self.lengthDue);
        }, function (e) {
            // Superseded by a newer request: ignore
            if (!self.stopped && e !== 'stale') {
                self.onFail('media');
            }
        });
    }

    /** Takes the pipeline as it is (told: the length told now, a start's or the real one), its buffers the tracks',
     * its events and the engine's tick its own; then a start's seek, if where it lands is known already, and what has
     * come */
    private attach(pipe: Pipeline, told: boolean): void {
        var self = this;
        try {
            if (told) {
                setLength(pipe, this.window || this.length);
            }
            this.tracks.forEach(function (track, i) {
                track.sb = pipe.buffers[i];
            });
            pipe.onUpdate = function (i) {
                var track = self.tracks[i];
                if (track && !sourceClosed(self.pipe)) {
                    if (self.old) {
                        self.recount(track);
                    }
                    self.settle();
                    self.feed(track);
                    self.pump();
                }
            };
        } catch (e) {
            this.onFail('media');
            return;
        }
        listen(this.video, this.listeners, 'seeking', function () { self.seeked(); });
        listen(this.video, this.listeners, 'seeked', function () {
            self.ahead = false;
            clearTimeout(self.stuckTimer);
            self.seekedAt = Date.now();
            if (self.old && self.pending < 0) {
                self.recount(self.tracks[1]);
            }
            // (a seek that waited for this one: waitSeek; or one asked while this one's window was up, its
            // landing held back by that window: nothing updates to bring settle again)
            if (self.waits > 0 || self.roomWaits || self.behind()) {
                self.settle();
            }
        });
        listen(this.video, this.listeners, 'waiting', function () { hopStalled(self.video, self.pending, self.landed, self.tracks); });
        listen(this.video, this.listeners, 'loadedmetadata', function () { self.settle(); });
        listen(this.video, this.listeners, 'playing', function () {
            // (a start's window, as a seek's, lifts once the picture moves: land; one being made for a seek is not
            // a start's)
            if (self.window && self.landed < 0 && !self.going && !self.played) {
                self.played = true;
                self.playedAt = Date.now();
                self.playedFrom = timeOf(self.video);
            }
        });
        listen(this.video, this.listeners, 'timeupdate', function () { self.land(); });
        listen(this.video, this.listeners, 'error', function () { self.onFail('media'); });
        this.timer = setInterval(function () {
            if (sourceClosed(self.pipe)) {
                return;
            }
            self.land();
            hopStalled(self.video, self.pending, self.landed, self.tracks);
            // (a quick jump still waiting: its landing may have come without a buffer's update, or since the seek
            // before it ended)
            if (self.pending >= 0 && (self.quick || self.roomWaits || self.startSeek())) {
                self.settle();
            }
            self.pump();
        }, TICK_MS) as unknown as number;
        // A kept pipeline already has its metadata (no loadedmetadata comes): a start's seek first, if where it
        // lands is known already, then what has come
        this.settle();
        this.tracks.forEach(function (track) { self.feed(track); });
    }

    /** Goes on where another engine stopped (h: its Engine.handOver), in the pipeline it left playing, with these
     * formats (each of the same codec as the one its buffer holds: engine.ts handoverFormat): nothing paused, emptied,
     * sought or told anew, so the picture plays on as it was. Each track holds the segments handed over (the same
     * format's, else told under the new one's name: YouTube cuts its formats of a kind at the same places, as
     * switchVideo takes them), so the server sends from where each one's buffered run ends, once the playhead nears
     * it as for any track (READAHEAD_S: nothing is asked while more lies ahead); the same format needs no init. The
     * buffers' parsers are reset before the first append (torn: the engine before may have left one in the middle of
     * a segment, which comes again whole over its part, the same frames). The first segment each track is sent is
     * checked to go on where what it holds ends (follows): one that does not, the numbers or the times not those of the
     * segments handed over, appends nothing and fails the engine as 'handover' (the player starts anew there, by
     * this way: own-player.ts) */
    takeOver(h: Handover, video: Format, audio: Format): void {
        var self = this;
        this.tracks = [new Track(video, PICTURE), new Track(audio, SOUND)];
        this.length = Math.max(video.duration, audio.duration) || 1;
        this.startAt = timeOf(this.video);
        this.pipe = h.pipe;
        this.tracks.forEach(function (track, i) {
            var given = h.tracks[i];
            // (a copy of the same itag, Voice boost or stable volume, is another format)
            var same = sameFormat(given.format, track.format);
            track.pieces = given.pieces.map(function (p) {
                return { num: p.num, startMs: p.startMs, endMs: p.endMs, size: p.size, appended: true, format: p.format };
            });
            track.inited = same;
            track.last = same ? given.last : 0;
            track.torn = true;
            track.expect = expected(track, self.startAt);
            self.taking++;
        });
        note('sabr takes over', this.tracks.map(function (track, i) {
            var run = track.ahead(self.startAt);
            return (i ? 'audio ' : 'video ') + h.tracks[i].format.itag + ' -> ' + track.format.itag + ' to ' + run.end.toFixed(2) + ' (' + track.pieces.length + ' segments)';
        }).join(', ') + ', playing at ' + this.startAt.toFixed(2));
        this.attach(h.pipe, false);
        // (asked at this turn's end: a switch the caller makes right after its takeover (a sound asked for, the fuller
        // list's format: own-player.ts handOverTo, fullerInPlace) names its format first, where a request sent now
        // for the format handed over would be dropped by it at once, sent for nothing)
        Promise.resolve().then(function () {
            if (!sourceClosed(self.pipe)) {
                self.pump();
            }
        });
    }

    /** Engine.holding */
    holding(): Format[] {
        return this.tracks.map(function (track) { return track.format; });
    }

    /** Engine.handOver: stops as stop() does, but leaves the pipeline playing as it is, and tells the segments each
     * track has in its buffer (whole: not one coming in by its parts, nor one still queued). Not while a seek, a
     * window or a switch has its own hold on the buffers (the caller asks again later) */
    handOver(): Handover | null {
        var pipe = this.pipe;
        var tracks = this.tracks;
        if (this.stopped || !pipe || pipe.source.readyState !== 'open' || tracks.length < 2 || this.pending >= 0 || this.going || this.window ||
            this.landed >= 0 || this.video.seeking || this.switchTo || this.soundTo || this.cut || this.cutAt >= 0 ||
            tracks.some(function (t) { return !t.sb; })) {
            return null;
        }
        var handed = tracks.map(function (track) {
            var by = track.streamed;
            var tail = track.tail;
            var pieces: HandedPiece[] = [];
            track.pieces.forEach(function (p) {
                if (p.appended && !(by && by.num === p.num) && !(tail && p.num >= tail.from && p.num <= tail.to)) {
                    pieces.push({ num: p.num, startMs: p.startMs, endMs: p.endMs, size: p.size, format: p.format });
                }
            });
            return { format: track.format, pieces: pieces, last: track.last };
        });
        this.detach();
        pipe.onUpdate = null;
        return { pipe: pipe, tracks: handed };
    }

    /** Seeks to t; from: a jump's origin when it is to snap to the keyframe its first answer brings (else -1), past:
     * to the first one at or after t (snapPast) */
    private go(t: number, from: number, past?: boolean): void {
        if (!this.tracks.length) {
            return;
        }
        this.sought = Date.now();
        // (the server's readahead starts anew at a seek, as the time since it the requests tell: 15 s again after
        // 72 s, seen on the TV; kept, the tracks asked with more ahead than it sends and got nothing and a 2 s wait)
        this.serverAheadMs = 0;
        this.ahead = false;
        // (a segment still coming in by its parts, or one whose rest is still to go in: let go, asked for anew where
        // the seek needs it; a seek's window and its removals deal in whole segments)
        this.roomWaits = false;
        this.tracks.forEach(function (track) {
            var by = track.streamed;
            if (by && by.whole && !by.parts.length && !track.tail) {
                // (all of it in the buffer, only not seen so by feed yet: kept)
                track.streamed = null;
            } else if (by || track.tail) {
                track.restart();
            }
        });
        // (a seek's window whose seek is still on its way stays up: narrow lifts it, once that seek may be waited for)
        if (!(this.landed >= 0 && this.video.seeking)) {
            this.lift();
        }
        this.pending = t;
        this.going = true;
        this.clearing = 0;
        // (a jump's first asks and headers are told as a start's: tell)
        this.told = Math.min(this.told, TOLD - JUMP_TOLD);
        note('sabr to seek', 'to ' + t.toFixed(2) + (from >= 0 ? ' from ' + from.toFixed(2) : '') + (past ? ', past a part' : ''));
        // (a wait given up for the seek before: this one may wait again)
        if (this.waits < 0) {
            this.waits = 0;
        }
        this.snap = from >= 0;
        this.snapFrom = from;
        this.snapPast = !!past;
        this.small = from >= 0 && !this.paced();
        this.restart(t);
        this.before = this.rn;
        this.settle();
        this.pump();
    }

    /** Jumps to about `to` (s) from `from`: to the nearer keyframe of the segment known there and the next one's, else
     * as the segment its first answer brings says (snap, header). past (a part skipped up to `to`): with quick jumps by the segment known there
     * (startFrom: its start if `to` is just after that, else `to` itself or the next one's start, whichever is the
     * sooner way on), and with none known there, by the segment the first answer brings (snapPast); without quick
     * jumps to `to` itself */
    jump(to: number, from: number, past?: boolean): void {
        var video = this.tracks[0];
        if (!video) {
            return;
        }
        if (past) {
            // (snapped only where an answer is to come: not past all there is)
            var on = this.landing(to, from);
            var snap = this.quick && !video.covers(to) && !video.covers(on);
            this.go(on, snap ? from : -1, snap);
            return;
        }
        // In a segment known: on the nearer of its keyframe and the next one's (keyframes); else where the first answer
        // says (header)
        var at = video.pieces[video.at(to)];
        // (the video's end is no keyframe)
        var target = at ? jumpTarget(keyframes(at.startMs, isLast(video, at.num, at.endMs) ? -1 : at.endMs), to, from) : to;
        // (a jump to where it is, onto a keyframe of the segment known there: no snap to the first answer's, whose rule
        // for a jump on, past a second from its origin, would take the keyframe after the one just ahead: engine.ts
        // NEAR_AHEAD_S)
        this.go(target, video.covers(target) || at && to === from ? -1 : from);
    }

    /** Where a jump from `from` past a part skipped up to `to` (s) lands by what is known now (jump). None known there, but
     * one that starts within LOSS_MAX_S of it (a guest's engine handed over its landing): on that one where the rule says
     * so, the one before it taken to be as long; what lies before it would have to be asked for */
    private landing(to: number, from: number): number {
        var video = this.tracks[0];
        if (!this.quick) {
            return to;
        }
        var piece = video.pieces[video.at(to)];
        if (piece) {
            return startFrom(piece.startMs, piece.endMs, isLast(video, piece.num, piece.endMs), to, heavy(video.format), from);
        }
        var next = video.pieces.filter(function (p) { return p.startMs / 1000 > to && p.startMs / 1000 <= to + LOSS_MAX_S; })[0];
        if (!next) {
            return to;
        }
        var on = next.startMs / 1000 + KEYFRAME_IN;
        return startFrom(2 * next.startMs - next.endMs, next.startMs, false, to, heavy(video.format), from) === on ? on : to;
    }

    /** Where the skip of the part ahead lands (part: there is one) */
    private lands(): number {
        return this.landing(this.part!.end, this.part!.start);
    }

    /** The next part the player will skip, those that follow it at once with it (null: none, or it ends the video) */
    private partAhead(): Skip | null {
        var skips = joinedSkips(this.skips());
        var t = this.playhead;
        for (var i = 0; i < skips.length; i++) {
            if (skips[i].end > t) {
                return skips[i].end < this.length - END_SKIP_S ? skips[i] : null;
            }
        }
        return null;
    }

    /** Where track loads on, with the playhead at t and its run there loaded up to end (s): the playhead's run (t); once
     * that has come SKIP_IN_S into the part to skip (dash.ts pastSkip's rule), where the skip will land, asked as a
     * jump there is; -1: nothing now. That is while a seek is asked (its window would remove what was loaded there),
     * for the sound until the picture's segment there tells the landing, and with quick jumps once the run there fills
     * the window the jump gets (what lies past it is loaded after that) */
    private goesOn(track: Track, t: number, end: number): number {
        var part = this.part;
        if (!part || !this.reached(t, end)) {
            return t;
        }
        var to = this.lands();
        if (this.pending >= 0 || track.kind === SOUND && this.tracks[0].at(part.end) < 0 && this.tracks[0].at(to) < 0) {
            return -1;
        }
        var w = this.windowAt(to);
        return w && track.ahead(to).end >= w ? -1 : to;
    }

    /** The run loaded from t up to end (s; t: nothing there) has come into the part to skip: what is loaded next is the
     * skip's landing */
    private reached(t: number, end: number): boolean {
        return !!this.part && end > t && end >= this.part.start + SKIP_IN_S;
    }

    /** And the picture plays on towards that skip: no seek asked or on its way, which goes elsewhere first */
    private skipping(t: number, end: number): boolean {
        return this.pending < 0 && !this.video.seeking && this.reached(t, end);
    }

    /** Where the window of a seek that lands at t would end (s; 0: none: quick jumps off, a slow line, near the end) */
    private windowAt(t: number): number {
        return this.quick && !this.slow() ? windowFrom(t, this.length) : 0;
    }

    /** seg waits for a skip still to come: it ends past the window the jump gets where it lands (narrow would remove that
     * before the seek, to be asked for again). Not:
     * - the picture's segment it lands in: in the buffer before the seek;
     * - one that starts before what is loaded of the part (SKIP_IN_S): the picture needs it to come to the skip;
     * - any once the picture is near the part's end (a jump may land there, a short part be all of it): it plays on over
     *   that end, the player making no skip in a part's last half second (api/sponsorblock.ts END_MARGIN_S) */
    private later(seg: SabrSegment): boolean {
        if (!this.part || seg.init || this.window || this.playhead >= this.part.end - SKIP_IN_S || seg.startMs / 1000 < this.part.start + SKIP_IN_S) {
            return false;
        }
        var to = this.lands();
        var w = this.windowAt(to);
        return w > 0 && (seg.itag !== this.tracks[0].format.itag || seg.startMs / 1000 > to) && (seg.startMs + seg.durationMs) / 1000 > w + 0.01;
    }

    seekTarget(): number {
        return this.pending;
    }

    /** Switches the video format in place (the same codec and range: the player asks no other), with no stop, as
     * dash.ts's engine does: the old format's data from the first keyframe SWITCH_MIN_S ahead (what the TV has taken
     * in: replacing that makes the picture stand) is removed and forgotten, and the server is asked for the new format
     * from there: named as the video's in the requests from now, its init first (the track counts as not initialised),
     * the segments kept before that point told as buffered so that it goes on after them. after: from where what is
     * loaded ends, nothing removed (a step down with little ahead). Made once nothing stands in its way (switchNow);
     * a later one replaces one still waiting, one back to the format playing gives it up. Until this was here every
     * quality picked on the signed-in streams, and the player's Super resolution switch, started the video anew. */
    switchVideo(f: Format, ahead?: number, soon?: boolean, after?: boolean): void {
        var track = this.tracks[0];
        if (!track || this.stopped) {
            return;
        }
        this.switchTo = f.itag === track.format.itag ? null : f;
        this.switchAfter = !!after;
        this.switchNow();
    }

    /** The switch asked for (switchVideo), once no seek is asked or on its way, no window is up (a start's, a seek's:
     * their removals and lengths are their own), no segment comes in by its parts, and the buffer is free; else again
     * at the next pump */
    private switchNow(): void {
        var f = this.switchTo;
        var track = this.tracks[0];
        if (!f || !this.free(track)) {
            return;
        }
        this.switchTo = null;
        var t = timeOf(this.video);
        var last = track.pieces[track.pieces.length - 1];
        var cut = last ? last.endMs / 1000 : t;
        if (!this.switchAfter) {
            for (var i = 0; i < track.pieces.length; i++) {
                if (track.pieces[i].startMs / 1000 >= t + toContent(SWITCH_MIN_S)) {
                    cut = track.pieces[i].startMs / 1000;
                    break;
                }
            }
        }
        var inBuffer = track.pieces.some(function (p) { return p.appended && p.startMs / 1000 >= cut - 0.01; });
        note('sabr switches', track.format.itag + ' -> ' + f.itag + ' from ' + cut.toFixed(2) + ', playing at ' + t.toFixed(2) + (inBuffer ? ' (the old format removed from there)' : ''));
        this.swap(track, f, cut, inBuffer);
    }

    /** Nothing stands in the way of a switch in place on track: no seek asked or on its way, no window up (a start's, a
     * seek's: their removals and lengths are their own), no segment coming in by its parts, its buffer idle */
    private free(track: Track | undefined): boolean {
        var sb = track && track.sb;
        return !!sb && !this.stopped && this.pending < 0 && !this.going && !this.window && this.landed < 0 && !this.video.seeking && !track!.streamed &&
            !track!.tail && !sb.updating;
    }

    /** track switched in place to f from s on: its request in flight dropped (it brings the old format, its answer
     * ignored), the old format's data from s forgotten and, where the buffer has it (inBuffer), removed; f named in the
     * requests from now, its init first */
    private swap(track: Track, f: Format, s: number, inBuffer: boolean): void {
        track.unask();
        this.forget(track, s);
        if (inBuffer) {
            try {
                track.sb!.remove(s, Math.max(this.length, s) + 1);
            } catch (e) {
                // (the source no longer open: stop is near)
            }
        }
        track.becomes(f);
        this.pump();
    }

    /** Engine.switchAudio: another sound of the same type (another language's track, the stable volume copy, Voice
     * boost) from about ahead s past the playhead on, with no stop: the old sound's data from that very point is
     * removed, the new format named as the sound's in the requests from now, its init first, and its segment across
     * the point put in from the point on (a sound segment is 10 s: at a segment's start the change would be heard
     * up to 10 s late). With nothing loaded that far, or the point within half a second of a segment's end, from the
     * segment's end, nothing cut. Made once nothing stands in its way (soundNow); a later one replaces one still
     * waiting, one back to the sound playing gives it up. Until this was here every change of the sound on the
     * signed-in streams started the video anew. */
    switchAudio(f: Format, ahead?: number): void {
        var track = this.tracks[1];
        if (!track || this.stopped) {
            return;
        }
        this.soundTo = sameFormat(f, track.format) ? null : f;
        this.soundAhead = ahead || 0;
        this.soundNow();
    }

    /** The sound's switch asked for (switchAudio), once nothing stands in its way (free), no jump snaps and no cut
     * is going in; made within a segment, its point is kept as a window's cut is (tails): the new sound's segment
     * across it goes in from there on (resume), if what is buffered still ends there then */
    private soundNow(): void {
        var f = this.soundTo;
        var track = this.tracks[1];
        if (!f || !this.free(track) || this.snap || this.cut || this.cutAt >= 0) {
            return;
        }
        this.soundTo = null;
        var t = timeOf(this.video);
        var at = t + this.soundAhead;
        var p = track.pieces[track.at(at)];
        var from: number;
        var within = false;
        if (!p) {
            // (nothing it knows there: from where what is loaded ends, by the buffer's own word too. An engine that took
            // over knows the segments it was told: with none told under the playhead, its run would end at the
            // playhead itself, and the buffered sound be removed from under it)
            from = Math.max(t, track.ahead(t).end, bufferedEnd((track.sb as SourceBuffer).buffered, t, 0));
        } else {
            var start = p.startMs / 1000;
            var end = p.endMs / 1000;
            within = at - start > 0.01 && end - at >= SOUND_CUT_MIN_S;
            // (not within a segment: from its start where the point is that, from its end where the point is near that)
            from = within ? at : at - start <= 0.01 ? start : end;
        }
        var inBuffer = track.pieces.some(function (q) { return q.appended && q.endMs / 1000 > from + 0.01; });
        if (within) {
            this.keepTail(from);
        }
        note('sabr sound switches', track.format.itag + ' -> ' + f.itag + ' from ' + from.toFixed(2) + (within ? ' (within its segment)' : '') + ', playing at ' + t.toFixed(2));
        this.swap(track, f, from, inBuffer);
    }

    /** The real length while the TV is told a window's (a seek's, and a start's until its picture has moved) or
     * still has a lifted one's */
    realLength(): number {
        // (a lifted window's end stays the element's length until its buffers are idle: pipeline.ts setLengthSoon)
        return this.window || this.length > 0 && durationOf(this.video) < this.length - 0.5 ? this.length : 0;
    }

    /** A seek waits behind an earlier seek's window still up (its segments past that window are held back) */
    private behind(): boolean {
        return this.pending >= 0 && this.landed >= 0;
    }

    /** Engine.wait: none of its requests while the line is down */
    wait(on: boolean, ask?: boolean): void {
        this.lineWait = on;
        if (on) {
            this.letGo();
        } else if (ask !== false) {
            this.pump();
        }
    }

    /** Engine.letGo: each track's request on its way and what it holds unappended dropped (the next pump asks anew) */
    letGo(): void {
        this.tracks.forEach(function (track) { track.restart(); });
    }

    stop(): void {
        this.detach();
        keepPipeline(this.video, this.pipe);
    }

    /** Stops: its timers, requests and listeners, the pipeline left as it is (stop keeps it, handOver hands it on) */
    private detach(): void {
        this.stopped = true;
        clearInterval(this.timer);
        clearTimeout(this.stuckTimer);
        this.stopWait();
        this.tracks.forEach(function (track) { track.restart(); });
        unlistenAll(this.video, this.listeners);
        this.tracks = [];
    }

    /** The start's window from start (s), once the start is known; the told length now, or once the buffers are free
     * (only the inits can be in) */
    private openWindow(start: number): void {
        this.window = windowFrom(start, this.length);
        // (a start that seeks on a kept pipeline: told after its seek, settle)
        if (this.window && this.pipe && !this.lengthDue) {
            setLengthSoon(this.pipe, this.window);
        }
    }

    /** The window lifted (its picture moved, or a seek moves it): the real length */
    private lift(): void {
        if (!this.window) {
            return;
        }
        this.cutAt = this.window;
        this.window = 0;
        this.landed = -1;
        this.played = false;
        this.clearing = 0;
        // (not before a start's own seek on a kept pipeline: told after it, settle)
        if (this.pipe && !this.lengthDue) {
            setLengthSoon(this.pipe, this.length);
        }
        this.pump();
    }

    /** A seek's window lifts once the picture moves where it landed (LIFT_S, by the TV's own clock: for LIFT_MS after
     * the seek's end the element's time is the browser's guess), or nears where the window's video ends (LIFT_END_S). A
     * start's the same way from where and when it began to play: lifted before its first frame shows, the TV at times
     * falls back to its slow start */
    private land(): void {
        var v = this.video;
        var seek = this.landed >= 0;
        // (a start's: not before it began to play, nor while a seek's window is being made in its place)
        if (!this.window || this.pending >= 0 || v.seeking || v.paused || !seek && (!this.played || this.going)) {
            return;
        }
        var from = seek ? this.landed : this.playedFrom;
        var since = seek ? this.seekedAt : this.playedAt;
        var edge = this.within(this.window, from) || this.window;
        if (timeOf(v) > from + LIFT_S && (!seek || since > 0) && Date.now() - since >= LIFT_MS || timeOf(v) > edge - LIFT_END_S) {
            this.lift();
        }
    }

    /** Where the playhead is or is going (s; until the pipeline is in, currentTime may be the previous video's) */
    private get playhead(): number {
        return this.pending >= 0 ? this.pending : this.pipe ? timeOf(this.video) : this.startAt;
    }

    /** Sends each track's next request when due: it needs more, has none in flight and the server's backoff is over (a
     * resume start's or a snapping jump's audio waits for the video keyframe); also retries a segment waiting on a full buffer */
    private pump(): void {
        if (this.stopped || !this.tracks.length || sourceClosed(this.pipe)) {
            return;
        }
        var self = this;
        // (a switch of the video's format still waiting for its moment: switchVideo)
        if (this.switchTo) {
            this.switchNow();
        }
        if (this.soundTo) {
            this.soundNow();
        }
        this.part = this.partAhead();
        this.trim();
        this.tracks.forEach(function (track) { self.feed(track); });
        this.endIfDone();
        var t = this.playhead;
        var now = Date.now();
        this.tracks.forEach(function (track) {
            var ahead = track.ahead(t);
            var seconds = ahead.end - t;
            var bytes = ahead.bytes;
            var on = self.goesOn(track, t, ahead.end);
            if (on < 0) {
                return;
            }
            if (on !== t) {
                // (what plays up to the skip, and from its landing on: dash.ts aheadOf, bytesAhead)
                var past = track.ahead(on);
                seconds = Math.max(0, self.part!.start - t) + past.end - on;
                bytes += ahead.end > on ? 0 : past.bytes;
            }
            // (not one the server had nothing new for, time after time, while the playhead stays where it was: a
            // paused video's server is not asked every few seconds for as long as the pause lasts; nor one failing
            // RETRIES times while paused, as the guest's and the live engine's: its tries end where the buffer runs
            // low, which a pause never does; nor the address refused while paused (the ladder's hold on the buffer,
            // ladder.ts holds, asks again only as it plays); once it plays the tick's pump asks again)
            if (!track.doneFrom(on) && roomAhead(seconds, bytes, self.most || self.loadAhead(), undefined, aheadMb(sabrTried.aheadMb || SABR_AHEAD_MB)) && !track.xhr && now >= Math.max(track.waitUntil, self.heldUntil) &&
                !(self.snap && track.kind === SOUND) && !(track.stillAt >= 0 && Math.abs(t - track.stillAt) < STILL_MOVED_S) &&
                !((track.failures > RETRIES || self.turnedAway) && self.video.paused)) {
                self.ask(track, on, on !== t);
            }
        });
    }

    hold(s: number): void {
        this.most = s;
        this.pump();
    }

    /** The address refused (HTTP 403, or the server's reload ask): told, neither track asked until the renewal
     * (EXPIRED_WAIT_MS at most) */
    private expired(how: '403' | 'reload'): void {
        this.heldUntil = Date.now() + EXPIRED_WAIT_MS;
        this.turnedAway = how;
        this.onFail('expired');
    }

    asksAgain(): boolean {
        // (nor a 403 after the server's reload ask on these streams, from a request already out: its token stays on
        // them until the renewal replaces them)
        return this.turnedAway === '403' && !this.sabr.reloadToken;
    }

    /** Takes a renewal's streams for the same formats (the ladder's new address in place: own-player.ts renewInPlace,
     * after an HTTP 403 or the server's asking for a new /player reply) and goes on where it was, all it holds kept,
     * each track's request in flight asked again of the new address: as YouTube's web player keeps its buffer
     * through refused requests (the big run's F1, 2026-12-18: 403 to every request for 25 s, nothing let go, played
     * on from the buffer); a start anew emptied the pipeline and fetched all again. The last answer's cookie is the
     * old reply's: none sent (as at a start; the requests tell what is held) */
    renew(video: Format, audio: Format, sabr?: Sabr | null): boolean {
        var tracks = this.tracks;
        if (this.stopped || !sabr || tracks.length < 2 || !sameFormat(tracks[0].format, video) || !sameFormat(tracks[1].format, audio)) {
            return false;
        }
        this.sabr = sabr;
        this.url = sabr.url;
        this.config = base64Bytes(sabr.config);
        this.kept = new SabrKept();
        this.heldUntil = 0;
        this.turnedAway = '';
        [video, audio].forEach(function (f, i) {
            var t = tracks[i];
            t.format = f;
            t.unask();
            t.unstream();
            t.failures = 0;
            t.redirects = 0;
        });
        this.pump();
        return true;
    }

    /** Whether enough of track is loaded for its answers to be taken whole, as bytes (one the worker reads as it
     * comes is cut then, the rest coming with the next request): CUT_S ahead of the playhead (of the clock: more of
     * a video played faster), or what a video loaded ahead of its start holds (hold: no more, for a tile the focus
     * only rests on) */
    private loadedEnough(track: Track): boolean {
        var t = this.playhead;
        return track.ahead(t).end - t >= (this.most || (sabrTried.cut || CUT_S) * aheadPace());
    }

    /** The server paced an answer within PACED_MS */
    private paced(): boolean {
        return this.pacedAt >= 0 && Date.now() - this.pacedAt < PACED_MS;
    }

    /** A video answer took ms to bring bytes (so far): the server paces where one that took a second or more came at
     * under NEAR_PACE times the format's rate (a shorter one tells of the round trip, not of the server) */
    private pacing(bytes: number, ms: number): void {
        if (ms >= 1000 && bytes * 8000 < ms * this.tracks[0].format.bitrate * NEAR_PACE) {
            this.pacedAt = Date.now();
        }
    }

    /** track's answers are to be read as they come, its segments in by their parts: too little is loaded for one
     * taken whole (loadedEnough), and the server paces (paced) or under THIN_S lies ahead */
    private thin(track: Track): boolean {
        var t = this.playhead;
        return !this.loadedEnough(track) && (this.paced() || track.ahead(t).end - t < THIN_S * aheadPace());
    }

    /** Engine.readahead: what Auto judges what is loaded against (a video loaded ahead of its start: what it holds):
     * READAHEAD_MIN_S, the least the tracks load ahead, as it was when that was all they loaded (it had waited for
     * 15 s ahead to step up, which never came); not what they load now: low would be 7 to 10 s then, and a server
     * pacing its answers at the video's rate a slow line */
    get readahead(): number {
        return this.most || READAHEAD_MIN_S * aheadPace();
    }

    /** How far ahead of the playhead the tracks load (s): READAHEAD_S, or more where Settings › Playback › Buffer size
     * says (prefs.ts readAhead; of the clock: more of a video played faster), and no further than the server means to
     * send (its last answer's word, which grows with the time the requests
     * tell it of: 15 s at a start, 20 s a few seconds in; whatever the speed: asked with more ahead it sends nothing),
     * never less than READAHEAD_MIN_S */
    private loadAhead(): number {
        var most = sabrTried.ahead || Math.max(READAHEAD_S, readAhead());
        return Math.max(READAHEAD_MIN_S, Math.min(most * aheadPace(), (this.serverAheadMs || SERVER_AHEAD_MS) / 1000 - AHEAD_SLACK_S));
    }

    /** track's first piece (Track.firstPiece) */
    private first(track: Track): number {
        return track.firstPiece(this.small);
    }

    /** How much is in the buffer ahead of the playhead (s; aheadIn) */
    private inBuffer(): number {
        return this.aheadIn(bufferedOf(this.video), timeOf(this.video));
    }

    /** Engine.formatAt */
    formatAt(t: number): Format | null {
        var track = this.tracks[0];
        var at = track ? track.at(t) : -1;
        return at < 0 ? null : track.pieces[at].format;
    }

    /** Engine.aheadIn: to the end of what is buffered at t; where that is a hole left for a part to skip (skipping), what
     * plays up to the part and is loaded from the skip's landing on */
    aheadIn(b: TimeRanges, t: number): number {
        var end = bufferedEnd(b, t);
        if (this.skipping(t, end)) {
            var part = this.part!;
            var to = this.lands();
            if (to > end) {
                // (by the tracks: what waits for the skip, later, is loaded too)
                return Math.max(0, part.start - t) + Math.min(this.tracks[0].ahead(to).end, this.tracks[1].ahead(to).end) - to;
            }
        }
        return end - t;
    }

    /** track's next request: for what follows the run it has at `on` (s; goesOn: the playhead; landing: where a skip will
     * land) */
    private ask(track: Track, on: number, landing: boolean): void {
        if (this.lineWait) {
            return;
        }
        // (a start's; every one while a test watches: what share of them the server answers with nothing, 'sabr nothing')
        if (this.told < TOLD || sabrTried.watch) {
            note('sabr asks', track.kind === PICTURE ? 'video' : 'audio');
        }
        // (a skip's landing: as the request of a jump there, the seek just made. YouTube's TV app asks ahead of a seek
        // too, at its scrub bar's thumb before OK)
        if (landing && track.at(on) < 0) {
            note('sabr past a part', (track.kind === PICTURE ? 'video' : 'audio') + ' asked at ' + on.toFixed(2) + ', where the skip lands');
        }
        var self = this;
        var askedAt = Date.now();
        var gen = track.gen;
        var video = this.tracks[0];
        var audio = this.tracks[1] || this.unheard as Track;
        var url = onNetwork(this.url) + '&rn=' + (++this.rn);
        track.rn = this.rn;
        // (a start's first video request from 0, nothing held (no preview taken over), whose answer was fetched ahead,
        // a Short's: that answer, at once, its request not sent)
        var replay = this.rn === 1 && track.kind === PICTURE && this.startAt === 0 && !track.inited && !track.pieces.length ?
            takeAhead(aheadKey(this.url, video.format, audio.format)) : null;
        var sent = this.kept.sent();
        var body = replay ? null : sabrRequest({
            playerMs: on * 1000,
            rate: pace(),
            tracks: track.kind,
            video: video.id,
            audio: audio.id,
            height: video.format.height,
            elapsedMs: Date.now() - this.born,
            sinceSeekMs: landing ? 0 : Date.now() - this.sought,
            bandwidth: Math.round(this.speed() / 8),
            audioTrack: audio.format.track || '',
            drc: !!audio.format.drc,
            initialized: this.tracks.filter(function (t) { return t.inited; }).map(function (t) { return t.id; }),
            buffered: video.buffered().concat(audio.buffered()),
            config: this.config,
            client: this.sabr.client,
            cookie: this.kept.cookie,
            contexts: sent.contexts,
            unsent: sent.unsent
        });
        // The video track's first answer after a start or seek is read as it arrives (first; by the page itself where
        // no worker is to be had, until its first new segment is complete); so is, by a worker alone, one asked with
        // little loaded ahead where that is needed (thin)
        var first = track.kind === PICTURE && track.at(this.playhead) < 0;
        var thin = first || track.kind === PICTURE && !sabrTried.whole && this.thin(track);
        var streaming = first;
        // (the answer's bytes read so far, and how many it may bring before it is cut at a segment's end)
        var read = 0;
        var most = first ? FIRST_TEXT_MOST : TEXT_MOST;
        var enough = false;
        var taken = 0;
        var reader = new SabrReader(function (seg) {
            if (gen === track.gen && self.segment(seg)) {
                taken++;
                // (its own: a sound segment the answer brings first, taken while the sound's own request waits for
                // a resume start's keyframe, does not end it)
                enough = enough || streaming && seg.itag === track.format.itag;
            }
        }, function (header) {
            if (gen === track.gen) {
                // (by its parts no more once the answer has brought its most of text: cut at this segment, onprogress)
                self.header(header, streaming && read < most ? track : null);
            }
        }, thin ? function (header, part) {
            var took = streaming && gen === track.gen && self.media(track, header, part);
            if (took) {
                parts++;
                largest = Math.max(largest, part.length);
            }
            return took;
        } : undefined);
        // (for the play log: the media parts that went into the buffer as they came, and the largest)
        var parts = 0;
        var largest = 0;
        var failed = function (): void {
            if (gen === track.gen) {
                track.ended();
                self.retry(track);
            }
        };
        // Marked busy at once: the frame's XMLHttpRequest is created a moment later
        var busy = track.xhr = { abort: function () { return undefined; } } as XMLHttpRequest;
        youtubePage().then(function (w) {
            if (gen !== track.gen || track.xhr !== busy) {
                return;
            }
            try {
                // Sent from youtube.com's page, as its own player does; an answer read as it comes by a worker of that
                // page where one can be had (api/sabr-stream.ts: the page's thread stays free for the appends and the
                // picture), else by the page itself, as text. A video answer taken whole is read by a worker too, as
                // bytes, its segments joined there; not under a test's slow server (pacer: it holds the bytes)
                var faked = replay ? null : fakedRequest();
                var stream = replay || (!faked && track.kind === PICTURE && (thin || !sabrTried.slow) ? streamRequest(w, !thin) : null);
                // (one asked with little ahead: read as it comes only where a worker does the reading)
                streaming = first || !!stream && thin;
                if (stream && streaming) {
                    // (whatever comes while a start's keyframe is waited for: its header may come after a sound
                    // segment's media)
                    stream.reads = { early: self.snap ? SNAP_READ : 0, first: self.first(track), most: READ_EVERY };
                    stream.keep = !!sabrTried.keepWorker;
                }
                var xhr = track.xhr = faked || stream as unknown as XMLHttpRequest || new (w as unknown as { XMLHttpRequest: typeof XMLHttpRequest }).XMLHttpRequest();
                xhr.open('POST', url, true);
                var asked = Date.now();
                // (whether the answer comes slowly: NEAR_PACE; one asked with little ahead until its bytes tell)
                var slow = !first;
                var firstTold = false;
                var paceAt = asked;
                var paceLoaded = 0;
                // The streamed text's next read is due once this much of the answer is in (0: at the next progress)
                var due = 0;
                // (for the play log: its reads, those after which no segment's end was known, and their time)
                var reads = 0;
                var untold = 0;
                var readMs = 0;
                // (a test on a TV: the answer held as a slow server sends it, pacer)
                var pace = sabrTried.slow && track.kind === PICTURE && !replay ? pacer(track.format.bitrate, self.born, asked, function () {
                    if (gen === track.gen && track.xhr === xhr && xhr.onprogress) {
                        xhr.onprogress({ loaded: 0 } as ProgressEvent);
                    }
                }) : null;
                // Reads what has come since the last read, at most `most` bytes of it (0: all)
                var more = function (most: number): void {
                    var t0 = Date.now();
                    if (stream) {
                        // (the worker's: bytes already, as it read them)
                        var chunks = stream.take();
                        if (pace) {
                            chunks = pace.take(chunks, read);
                        }
                        reads += chunks.length;
                        for (var c = 0; c < chunks.length; c++) {
                            read += chunks[c].length;
                        }
                        if (chunks.length) {
                            self.read(reader, chunks);
                        }
                        readMs += Date.now() - t0;
                        return;
                    }
                    var got = xhr.responseText;
                    reads++;
                    var to = most ? Math.min(got.length, read + most) : got.length;
                    if (to > read) {
                        var b = textBytes(got, read, to);
                        read = to;
                        self.read(reader, [b]);
                    }
                    readMs += Date.now() - t0;
                };
                // A segment going in by its parts: how much of it the next read takes (its first piece, then as much
                // again each time, READ_EVERY at most: a step's bytes are turned from text and appended in less time
                // than they play; 0: none goes so, all that came), and whether the buffer still takes what came of it
                // (no read then: a read holds the page, and the append with it; the first piece then showed a second
                // late)
                var step = function (): number {
                    var by = track.streamed;
                    var piece = self.first(track);
                    return !by ? 0 : by.bytes < piece ? piece - by.bytes : Math.min(READ_EVERY, by.bytes);
                };
                var taking = function (): boolean {
                    var by = track.streamed;
                    return !!by && (track.started() || by.bytes >= self.first(track)) && (by.parts.length > 0 || !!track.sb && track.sb.updating);
                };
                var done = function (): void {
                    track.failures = 0;
                    self.turnedAway = '';
                    // (the answer ended with its segment not whole: asked for again)
                    track.unstream();
                    // (taken whole: read counts it too, whole)
                    var bytes = read;
                    var ms = Date.now() - asked;
                    // (not one fetched ahead: given at once, it tells nothing of the line)
                    if (!replay && track.kind === PICTURE && bytes >= SPEED_BYTES && ms > 0) {
                        self.speeds.push(bytes * 8000 / ms);
                        if (self.speeds.length > SPEEDS) {
                            self.speeds.shift();
                        }
                        // (one read as it comes was judged as it came: the server may hold an answer open after its
                        // last segment, and its end tells nothing of its pace)
                        if (!(stream && streaming)) {
                            self.pacing(bytes, ms);
                        }
                    }
                    // (the connection's speed for the player's Auto quality, as the guest's engine tells it)
                    if (!replay && track.kind === PICTURE && self.loaded) {
                        self.loaded(bytes, ms);
                    }
                    // (a start's or a seek's; those asked with little ahead only while a test watches: one every few
                    // seconds for as long as a server paces its answers)
                    if (first || streaming && sabrTried.watch) {
                        note('sabr streamed', Math.round(read / 1024) + ' KB, ' + reads + ' reads (' + untold + ' no end known) ' + readMs + ' ms' + (replay ? ' (fetched ahead)' : stream ? ' (read by the worker, first bytes after ' + stream.first + ' ms, on the page ' + stream.firstPage + ' ms after it was sent, ' + (asked - askedAt) + ' ms after it was asked)' : '') +
                            (parts ? ', in as it came: ' + parts + ' parts, the largest ' + Math.round(largest / 1024) + ' KB' : ''));
                    }
                    if (!taken) {
                        var a = reader.answer;
                        note('sabr nothing', (track.kind === PICTURE ? 'video' : 'audio') + ' answer of ' + bytes + ' B: wait ' + a.backoffMs + ' ms' + (a.redirect ? ', another address' : '') +
                            (a.protection ? ', protection ' + a.protection : '') + (a.error ? ', error ' + a.error : '') + (a.reload ? ', reload' : ''));
                    }
                    self.answered(track, reader.answer, taken);
                };
                // The answer all there (or cut): what is left of its text read step by step as the buffer takes it
                // (the text grows no more: a read costs its own bytes alone now), then the answer is done
                var rest = function (): void {
                    if (gen !== track.gen || track.xhr !== xhr) {
                        return;
                    }
                    if (!stream && taking()) {
                        setTimeout(rest, REST_MS);
                        return;
                    }
                    more(step());
                    // (a header in what was read may have asked anew in this request's place, a jump's next
                    // keyframe: that request is the track's now)
                    if (gen !== track.gen || track.xhr !== xhr) {
                        return;
                    }
                    if (!stream && !enough && read < xhr.responseText.length || pace && pace.held()) {
                        setTimeout(rest, REST_MS);
                        return;
                    }
                    track.xhr = null;
                    done();
                };
                if (streaming) {
                    xhr.overrideMimeType('text/plain; charset=x-user-defined');
                    xhr.onprogress = function (e: ProgressEvent) {
                        if (gen !== track.gen || xhr.status < 200 || xhr.status >= 300 || track.xhr !== xhr || !stream && (e.loaded < due || taking())) {
                            return;
                        }
                        var now = Date.now();
                        // (a start's or a jump's requests, as their headers are told: where their first bytes' time went)
                        if (stream && !firstTold && stream.firstPage >= 0 && self.told < TOLD) {
                            firstTold = true;
                            note('sabr first', 'bytes ' + stream.first + ' ms after the worker sent it, on the page ' + stream.firstPage + ' ms after it was handed over, ' + (asked - askedAt) + ' ms after it was asked');
                        }
                        // (what has come: as the worker tells; under a test's slow server, what that has let through)
                        var loaded = pace ? read : e.loaded;
                        if (stream && !replay && loaded > paceLoaded && now - paceAt >= NEAR_RATE_MS) {
                            slow = (loaded - paceLoaded) * 8000 < (now - paceAt) * track.format.bitrate * NEAR_PACE;
                            paceAt = now;
                            paceLoaded = loaded;
                            // (from its first bytes on: the wait for them is the round trip, not the server's pace)
                            self.pacing(loaded, now - asked - Math.max(0, stream.firstPage));
                        }
                        more(step());
                        // (asked anew in this request's place meanwhile: as in rest)
                        if (gen !== track.gen || track.xhr !== xhr) {
                            return;
                        }
                        var by = track.streamed;
                        if (enough && (!stream || (!by || by.whole) && (read >= most || self.loadedEnough(track)))) {
                            // The rest comes with the next request. Read as text by the page: after its first
                            // segment (each megabyte more of text costs the page's thread). Read by the worker:
                            // once enough lies ahead for an answer taken whole, as bytes (loadedEnough), or the
                            // answer's text has grown large (most), and at a segment's end, none half in by
                            // its parts (parts takes no more so then); each segment until there went into the
                            // buffer as it came, or as it was whole. Cut after the first, the next request's answer
                            // went in only once all of it had come, 3-5 s on a 94 Mbit/s line, and a video whose
                            // first segment is shorter than that stood at its end (seen on the TV, 2026-12-04: a
                            // first segment of 3.1 s, the picture standing at 2.9 s for 1.5 s at every start)
                            track.xhr = null;
                            xhr.abort();
                            done();
                            return;
                        }
                        if (stream) {
                            // (the worker reads by its own steps; where the start's first piece is whole, or the
                            // segment coming in, at once: its steps count the answer's bytes, sound and headers too)
                            // (a first piece still to come whole: a start's or a jump's landing)
                            var waiting = !!by && !by.whole && !by.on && !track.started();
                            var piece = waiting ? read + self.first(track) - by!.bytes + PIECE_SLACK : -1;
                            var whole = reader.segmentEnd();
                            var at = piece > read && (whole < 0 || piece < whole) ? piece : whole;
                            // (an answer the server paces, little in the buffer: NEAR_S)
                            // (not a skip's landing: whole segments, nothing of it by its parts)
                            if (slow && !waiting && !landing) {
                                var near = self.inBuffer();
                                if (near < NEAR_S) {
                                    var soon = read + Math.max(NEAR_MIN, Math.round(track.format.bitrate / 8 * Math.min(NEAR_STEP_MOST_S, Math.max(NEAR_STEP_S, near / 3))));
                                    at = at > read && at < soon ? at : soon;
                                }
                            }
                            if (at > read) {
                                stream.readAt(at);
                            }
                            return;
                        }
                        // (while the video's keyframe is waited for, the sound's request with it: at each progress,
                        // the text still short; the segment the answer opens first, a sound one, ends after the video's)
                        var end = reader.segmentEnd();
                        due = end < 0 || self.snap && read < SNAP_READ ? 0 : Math.min(end, read + (step() || READ_EVERY));
                        untold += end < 0 ? 1 : 0;
                    };
                } else if (!stream) {
                    xhr.responseType = 'arraybuffer';
                }
                xhr.timeout = TIMEOUT_MS;
                xhr.onload = function () {
                    // (any answer: the line is up; not one fetched ahead, given now)
                    if (!replay) {
                        lineAnswered();
                    }
                    if (gen !== track.gen || track.xhr !== xhr) {
                        return;
                    }
                    if (xhr.status === 403) {
                        track.ended();
                        self.expired('403');
                    } else if (xhr.status < 200 || xhr.status >= 300) {
                        track.ended();
                        self.retry(track);
                    } else if (streaming) {
                        // (its request counts as on its way until its text is read: nothing asked meanwhile)
                        rest();
                    } else {
                        var whole = function (): void {
                            track.xhr = null;
                            // (by a worker: its parts, each segment's media joined there)
                            var chunks = stream ? stream.take() : [new Uint8Array(xhr.response as ArrayBuffer)];
                            for (var c = 0; c < chunks.length; c++) {
                                read += chunks[c].length;
                            }
                            self.read(reader, chunks);
                            // (stopped by its own append's failure, or let go meanwhile, unask: as in rest. Its track asked
                            // on while it was read, a start's header pumping with this request let go above, is no such case:
                            // this answer is whole, its cookie and policy still to be taken)
                            if (gen !== track.gen) {
                                return;
                            }
                            done();
                        };
                        // (a test on a TV: held until it would have come from a slow server, pacer)
                        var held = pace ? pace.wait((xhr.response as ArrayBuffer).byteLength) : 0;
                        if (held > 0) {
                            setTimeout(function () {
                                if (gen === track.gen && track.xhr === xhr) {
                                    whole();
                                }
                            }, held);
                        } else {
                            whole();
                        }
                    }
                };
                xhr.ontimeout = function () {
                    if (track.xhr === xhr) {
                        failed();
                    }
                };
                // No answer or no data: at once from the next network if one is left, else retried as any failure
                var lost = function (stalled: boolean): void {
                    if (track.xhr !== xhr) {
                        return;
                    }
                    if (gen === track.gen && networkFailed(url, stalled)) {
                        track.ended();
                        // (asked again now, not at the next tick: as the guest's and the live engine's do on 'moved'.
                        // Each move passes a network over, so a request moves once per network left at most)
                        self.pump();
                    } else {
                        failed();
                    }
                };
                xhr.onerror = function () {
                    lost(false);
                };
                stallWatch(xhr, function () { lost(true); });
                xhr.send(body);
            } catch (e) {
                failed();
            }
        }, failed);
    }

    /** Failed request: retried after a delay while the buffer plays, else a 'network' failure */
    private retry(track: Track): void {
        var wait = failedWait(track, this.inBuffer());
        if (wait < 0) {
            this.onFail('network');
            return;
        }
        track.waitUntil = Date.now() + wait;
    }

    /** Handles a parsed answer (taken: its segments new to the track) */
    private answered(track: Track, a: SabrAnswer, taken: number): void {
        // (the server's error; new streams wanted, which the ladder fetches as for expired URLs, its /player request
        // with the server's token; the attestation refused)
        var fault = sabrFault(a, this.sabr);
        if (fault === 'expired') {
            this.expired('reload');
            return;
        }
        if (fault) {
            this.onFail(fault);
            return;
        }
        // Another address to ask at: taken for this engine and for the video's next start, and asked at once where
        // the answer brought nothing else (a few times in a row at most: no wait as for an answer with nothing new)
        var redirected = false;
        if (a.redirect) {
            this.url = a.redirect;
            this.sabr.url = a.redirect;
            redirected = !taken && ++track.redirects <= REDIRECTS;
        }
        if (taken) {
            track.redirects = 0;
        }
        this.kept.take(a);
        if (a.readaheadMs && track.kind === PICTURE) {
            this.serverAheadMs = a.readaheadMs;
        }
        this.tracks.forEach(function (t) {
            var end = a.ends[t.format.itag];
            if (end && end.segment) {
                t.last = end.segment;
            }
        });
        // Nothing new (attestation still pending, or nothing the track lacks): retried after a growing wait, a few times
        track.empty = taken || redirected ? 0 : track.empty + 1;
        if (!track.empty) {
            track.stillAt = -1;
        }
        // (with media buffered ahead the server rightly has nothing new: asked with as much ahead as it means to send;
        // or, paced, ahead of a picture that does not move on, which is the TV's decoder's to move, the player watching
        // for it, own-player.ts freezes; not YouTube's. No failure, and asked again only once the playhead has moved
        // on: pump)
        if (track.empty > EMPTY_ANSWERS && this.inBuffer() >= STILL_AHEAD) {
            track.empty = EMPTY_ANSWERS;
            track.stillAt = this.playhead;
        }
        if (track.empty > EMPTY_ANSWERS) {
            this.onFail('sabr nothing came');
            return;
        }
        track.waitUntil = redirected ? 0 : Date.now() + Math.max(a.backoffMs, track.empty ? 1000 * track.empty : 0);
        // A resume start or jump whose video answer had no segment: play from the requested time (not one that only
        // named another address: the answer from there brings the keyframe)
        if (this.snap && track.kind === PICTURE && !redirected) {
            this.snapped();
        }
        // A quick jump waiting for what this answer brought: under its window a segment can be taken without an
        // append (its part before the cut is in the buffer already), and then no buffer's update comes to make the
        // seek. And a start's own seek, which what waits for the buffers waits for (feed): no update brings it either
        if (this.pending >= 0 && (this.quick || this.startSeek())) {
            this.settle();
        }
        this.pump();
    }

    /** The snap is over: a resume start's window opens where it lands */
    private snapped(): void {
        this.snap = false;
        if (this.snapFrom < 0) {
            this.openWindow(this.pending);
        }
    }

    /** An answer's bytes to its reader; what they bring goes into the buffers once they are read through (an init
     * with the segment behind it as one append, a segment coming in by its parts with what came of it: feed) */
    private read(reader: SabrReader, bytes: Uint8Array[]): void {
        if (sourceClosed(this.pipe)) {
            return;
        }
        var self = this;
        this.reading = true;
        try {
            for (var i = 0; i < bytes.length; i++) {
                reader.push(bytes[i]);
            }
        } finally {
            this.reading = false;
        }
        this.tracks.forEach(function (track) { self.feed(track); });
    }

    /** A segment header arrived: a resume start or a jump lands on the first video segment there (its keyframe); a
     * forward jump only on one still ahead of where it came from; a jump past a part, and a start told near or past,
     * by startFrom, which may be the next segment's keyframe. A resume start opens its window there. stream: the
     * track whose answer, read as it comes, brought it: its segment may go into the buffer by its parts (parts). */
    private header(h: SabrSegment, stream?: Track | null): void {
        this.tell('header', h);
        // (nothing looked up but while a track taken over waits for its first segment: follows)
        var of = !h.init && this.taking ? this.trackOf(h.itag) : null;
        if (of && !this.follows(of, h)) {
            return;
        }
        var track = this.tracks[0];
        var own = !h.init && h.itag === track.format.itag;
        var snapped = this.snap && own;
        if (snapped) {
            var start = h.startMs / 1000;
            var end = (h.startMs + h.durationMs) / 1000;
            var last = isLast(track, h.num, h.startMs + h.durationMs);
            if (this.snapPast && this.pending >= 0) {
                // (a start past a part, not a jump made later in a video that began as one: its lead-in is the
                // player's to hide, and its first answer's segment is of no use where it lands in the next one, a
                // whole segment to load before its picture, 25 MB of a 4K one)
                var pastStart = this.past && this.snapFrom < 0;
                this.pending = startFrom(h.startMs, h.startMs + h.durationMs, last, this.pending, heavy(track.format), this.snapFrom, pastStart);
                // (so a start in the middle of a video that was playing (near) landing on the next segment's keyframe:
                // the one its answer brought let go, the next one asked for. Not so, on the TV 2026-12-18, a codec
                // picked 0.05 s before a segment's end of a 4K video waited for that whole segment it would not show,
                // 27 MB, before the one it lands in: the picture 5.1 s later)
                if (this.snapFrom < 0 && this.pending >= end && this.beyond(track, this.pending)) {
                    return;
                }
            } else if (this.snapFrom >= 0 && this.pending >= 0 && start <= this.pending && this.pending < end) {
                // A jump: on the nearer of this segment's keyframe and the next one's (keyframes); the next one's is
                // asked for in this one's place, and landed on at its header
                var to = jumpTarget(keyframes(h.startMs, last ? -1 : h.startMs + h.durationMs), this.pending, this.snapFrom);
                this.pending = to;
                if (to > end && this.beyond(track, to)) {
                    return;
                }
            } else if (this.snapFrom < 0 && this.pending >= 0 && start <= this.pending && this.pending - start < 10) {
                this.pending = start + KEYFRAME_IN;
            }
            this.snapped();
        }
        if (own && stream === track) {
            this.parts(track, h);
        }
        // (the seek at once, what waited for it then fed once the answer's bytes are read: read; also a start's
        // whose wait for its keyframe an answer without one ended, and a jump's that had none to wait for: a part
        // skipped)
        if (snapped || own && (this.startSeek() || this.jumpAhead())) {
            this.settle();
            this.pump();
        }
    }

    /** The answer's segment is not the one a seek lands in (to: past its end): let go, and the next one's asked for,
     * unless that is there already (a jump back to just before what is buffered: no header would come for it, and
     * the jump would never be made). True where the landing waits for that header */
    private beyond(track: Track, to: number): boolean {
        track.restart();
        if (track.covers(to)) {
            return false;
        }
        this.pump();
        return true;
    }

    /** The picture's segment whose header an answer read as it comes just brought is to go into the buffer by its
     * parts (media), where it is the one a start or a jump begins in and nothing but the init waits before it: a
     * start's first (nothing of the track there yet; a window it ends past is lifted, as feed does for a first
     * segment), or the one a jump lands on the keyframe of (its window is made with its seek, before the first part goes
     * in: a removal with a segment half in makes the TV drop the rest of it; so also with a window of a seek before it
     * still up, which that seek's own lifts first: narrow. Refused then, as it was, a jump made while the one before was
     * on its way waited for its whole segment before its seek: 25 MB of a 4K60 video in HDR, 3.2 s, the picture 5 s
     * after the last key). Its piece counts from here: the seek, its window and the sound's requests go by it, the server is not
     * asked for it again.
     * So does one that carries on what is loaded ahead of the playhead while little of that is (carriesOn): the
     * server may send it no faster than it plays, and whole it would be of use only once the playhead has reached
     * where it begins. The one before it may still have its last parts waiting for the buffer: they go in first, as
     * the track's tail (feed). */
    private parts(track: Track, h: SabrSegment): void {
        var start = h.startMs / 1000;
        var end = (h.startMs + h.durationMs) / 1000;
        var by = track.streamed;
        if (by && !by.whole || track.queue.some(function (q) { return !q.init; }) || track.pieces.some(function (p) { return p.num === h.num; })) {
            notByParts(h, by && !by.whole ? 'the one before is not whole' : 'one waits for the buffer, or it is known');
            return;
        }
        // (an init still queued, with the last parts of the segment before: they go in together, the init first,
        // and this one whole behind them. As the track's tail those parts went in before the init: a quality
        // switched with little ahead, the new format's init, its first segment and the next one's header in one
        // read, failed as 'media')
        if (by && by.parts.length && track.queue.length) {
            notByParts(h, 'an init waits');
            return;
        }
        var on = false;
        if (this.going || this.landed >= 0) {
            // (a landing between keyframes: whole, then the seek; asked before its target is in, the TV took 9 s)
            if (by || !this.going || this.pending < start || this.pending > start + KEYFRAME_IN + 0.001) {
                notByParts(h, 'a seek on its way or its window up, and not its landing');
                return;
            }
        } else if (track.pieces.length) {
            var why = this.carriesOn(track, h);
            if (why) {
                notByParts(h, why);
                return;
            }
            on = true;
        } else if (this.window && end > this.window + 0.01) {
            this.lift();
        }
        if (by && by.parts.length) {
            var had = track.tail;
            track.tail = { from: had ? had.from : by.num, to: by.num, parts: had ? had.parts.concat(by.parts) : by.parts };
        }
        track.streamed = { num: h.num, parts: [], bytes: 0, whole: false, on: on, length: lengthOf(track, h) };
        track.record(h, 0);
    }

    /** Why the segment h does not go in by its parts ('': it does): it carries on what is loaded ahead of the
     * playhead, where answers are to be read as they come (thin); no window up (a start's, a seek's: nothing goes in
     * past it); the buffer has not said full since its last append; and all of it fits into the buffer with what
     * the track holds (fits; its length as its header tells, else by the format's rate) */
    private carriesOn(track: Track, h: SabrSegment): string {
        var t = this.playhead;
        if (this.window) {
            return 'a window up';
        }
        if (track.at(t) < 0 || Math.abs(track.ahead(t).end - h.startMs / 1000) >= 0.05) {
            return 'not where what is loaded ends';
        }
        if (!this.thin(track)) {
            return 'enough loaded, or no pacing';
        }
        // (full, and not appended to since: whole, to wait for room; by its parts it would be half in and full
        // again, let go again and asked again, with no end)
        if (track.full) {
            return 'the buffer is full';
        }
        return (this.old ? !this.pushesOut(track, h, lengthOf(track, h)) : held(track) + lengthOf(track, h) <= this.fitMb() * MB) ? '' : 'no room: ' + Math.round(held(track) / MB) + ' MB held';
    }

    /** A start's first segments are written in the play log as their headers come and as they are whole (TOLD of them:
     * what an answer brought, in which order) */
    private tell(what: string, seg: SabrSegment): void {
        if (this.told < TOLD) {
            this.told++;
            note('sabr ' + what, seg.itag + (seg.init ? ' init' : ' #' + seg.num + ' ' + (seg.startMs / 1000).toFixed(2) + '-' + ((seg.startMs + seg.durationMs) / 1000).toFixed(2)) +
                (seg.data.length ? ', ' + seg.data.length + ' B' : ''));
        }
    }

    /** The track of format itag (none: null), without an array made at each segment */
    private trackOf(itag: number): Track | null {
        for (var i = 0; i < this.tracks.length; i++) {
            if (this.tracks[i].format.itag === itag) {
                return this.tracks[i];
            }
        }
        return null;
    }

    /** Whether media segment h may be taken by track: always, but by a track taken over (takeOver) whose first segment
     * does not go on where what it holds ends (goesOn): told, and the engine fails as 'handover', once */
    private follows(track: Track, h: SabrSegment): boolean {
        var e = track.expect;
        if (this.misfit) {
            return false;
        }
        if (!e) {
            return true;
        }
        if (goesOn(e, track.pieces, h.num, h.startMs)) {
            track.expect = null;
            this.taking--;
            return true;
        }
        // (a skip's landing, asked for before the track's run goes on: held to the run the track has there, else to the times
        // of the segments handed over; never the one e names)
        var part = this.part;
        if (part && h.num !== e.num && h.startMs > e.ms) {
            var to = this.lands();
            if (h.startMs + h.durationMs > Math.min(part.end, to) * 1000 &&
                goesOn(track.at(to) >= 0 ? expected(track, to) : { num: -1, ms: Infinity }, track.pieces, h.num, h.startMs)) {
                return true;
            }
        }
        this.misfit = true;
        note('sabr takes over', (track.kind === PICTURE ? 'video' : 'audio') + ' sent #' + h.num + ' at ' + (h.startMs / 1000).toFixed(2) + ' where #' + e.num + ' at ' +
            (e.ms / 1000).toFixed(2) + ' was to come: not the segments handed over');
        this.onFail('handover');
        return false;
    }

    /** A complete segment arrived: queued for its track (once) and appended; true if it was new to the track */
    private segment(seg: SabrSegment): boolean {
        var track = this.trackOf(seg.itag);
        var taken = false;
        this.tell(track ? 'segment' : 'segment of no track', seg);
        if (!track || !seg.init && !this.follows(track, seg)) {
            return false;
        }
        if (seg.init) {
            if (!track.inited) {
                track.inited = true;
                track.scale = trackScale(seg.data);
                track.queue.push(seg);
            }
        } else if (seg.streamed) {
            // Its parts went into the buffer as they came (media): whole now, its piece known since its first part
            var by = track.streamed;
            if (by && by.num === seg.num) {
                by.whole = true;
                track.pieces.forEach(function (p) {
                    if (p.num === seg.num) {
                        p.size = seg.streamed as number;
                    }
                });
                taken = true;
            }
        } else {
            taken = track.take(seg);
        }
        // (appended once the answer's bytes are read through: read)
        return taken;
    }

    /** A part of a media segment as it comes in a streamed answer: taken for the buffer (true) where its segment
     * goes in by its parts (parts, at its header). Appended by feed, once a read is through. */
    private media(track: Track, h: SabrSegment, part: Uint8Array): boolean {
        var by = track.streamed;
        if (this.misfit || !by || h.init || h.itag !== track.format.itag || by.num !== h.num || by.whole) {
            return false;
        }
        by.parts.push(part);
        by.bytes += part.length;
        return true;
    }

    /** Appends the track's next segment (one at a time): none past the start's window (no window at all for a first
     * video segment longer than it), the audio cut there; once lifted, the audio's cut segment again from the cut on */
    private feed(track: Track): void {
        var sb = track.sb;
        // (not while an answer's bytes are being read: what they bring goes in together once they are read through)
        if (this.stopped || !sb || sb.updating || this.reading) {
            return;
        }
        // (a start's own seek goes first where the element takes one, a kept pipeline: settle, at its keyframe's
        // header; a jump's into a segment coming in by its parts before the first of them: its window's removals)
        if (this.video.readyState >= 1 && (this.startSeek() || track.kind === PICTURE && this.jumpAhead())) {
            return;
        }
        if (track.torn) {
            track.torn = false;
            resetParser(sb);
        }
        if (track.kind === SOUND && this.tails.length && this.resume(track, sb)) {
            return;
        }
        if (track.kind === SOUND && this.cutAt >= 0 && !this.window) {
            var again = this.cut;
            this.cut = null;
            sb.appendWindowEnd = Infinity;
            // (nothing of it from the cut on: on to the next)
            // (Dolby: from the frame across the cut, which the browser dropped whole at the window's end)
            var dropped = wholeFrames(track.format.mime);
            var part = again ? framesFrom(again.data, this.cutAt, track.scale, dropped) : null;
            if (again && part && part.byteLength) {
                sb.appendWindowStart = dropped ? 0 : this.cutAt;
                // (full: again once more is trimmed)
                if (!this.put(track, sb, part)) {
                    this.cut = again;
                }
                return;
            }
            sb.appendWindowStart = 0;
            this.cutAt = -1;
        }
        // The rest of a segment that came by its parts, the next one coming so already (parts): first, and alone
        // (after it no segment is half in the buffer, the moment trim waits for)
        var tail = track.tail;
        if (tail) {
            // (full: again once more is trimmed)
            if (this.put(track, sb, joined(tail.parts))) {
                track.tail = null;
                markNums(track, tail.from, tail.to);
            }
            return;
        }
        var seg = track.queue[0];
        // The init goes in with what is at hand behind it, as one append (each is a round of the TV's, 10-25 ms: a
        // small video's start has its first segment whole with the init's answer)
        var init = seg && seg.init ? seg : null;
        // A segment coming in by its parts (media): what has come of it since goes in, after the init and before any
        // segment queued behind it; its piece counts as in the buffer from its first part there (a restart drops it).
        // Its first piece as one: not what a read before it brought of it
        // (one that carries on what is loaded: as it comes)
        var by = track.streamed;
        var piece = !!by && by.parts.length > 0 && (by.whole || by.on || track.started() || by.bytes >= this.first(track));
        if (by && (piece || !init)) {
            if (piece) {
                // (full: again once more is trimmed; trim leaves a track with segments waiting alone unless full)
                if (!this.put(track, sb, joined(init ? [init.data].concat(by.parts) : by.parts))) {
                    return;
                }
                if (init) {
                    track.queue.shift();
                }
                by.parts = [];
                markNums(track, by.num, by.num);
                return;
            }
            if (by.parts.length || !by.whole) {
                return;
            }
            track.streamed = by = null;
        }
        if (!seg || this.later(seg) || this.pushesOut(track, seg, seg.data.length)) {
            return;
        }
        // (while one comes in by its parts the init alone: the segments queued behind it wait for it)
        var next = init && !by ? track.queue[1] : null;
        // (not one across a cut still to make (tails): a sound switched within a segment, its init first, alone)
        var both = next && !next.init && next.data.length <= JOIN_BYTES && !this.later(next) && !this.pushesOut(track, next, next.data.length) && !(track.kind === SOUND && this.tailIn(next) >= 0) ? next : null;
        var media = init ? both : seg;
        if (this.window && media) {
            var end = (media.startMs + media.durationMs) / 1000;
            var first = track.kind === PICTURE && end > this.window + 0.01 && !track.pieces.some(function (p) { return p.appended; });
            if (first && !both) {
                // (a first video segment longer than the window: no window at all; the lift feeds the tracks)
                this.lift();
                return;
            }
            if (first || (track.kind === PICTURE ? end > this.window + 0.01 : media.startMs / 1000 >= this.window)) {
                // (not now: the init alone, if it is one)
                if (!both) {
                    return;
                }
                both = media = null;
            }
            if (media && track.kind === SOUND) {
                sb.appendWindowEnd = this.window;
                if (end > this.window) {
                    this.cut = media;
                }
            }
        }
        if (!this.put(track, sb, both ? joined([seg.data, both.data]) : seg.data)) {
            // (full: they wait, retried (pump) once more is trimmed)
            return;
        }
        track.queue.splice(0, both ? 2 : 1);
        markAppended(track, seg);
        if (both) {
            markAppended(track, both);
        }
    }

    /** data into track's buffer. False where it is not taken: the buffer is full (track.full: again once more is
     * trimmed), or the append fails (the engine's failure, 'media'). Apart from feed: a function with a try in it is
     * never compiled for speed by this browser, and feed runs at every tick and every update */
    private put(track: Track, sb: SourceBuffer, data: Uint8Array | ArrayBuffer): boolean {
        var video = track.kind === PICTURE;
        if (video && this.gone(track, sb)) {
            return false;
        }
        try {
            if (!(video && memoryTried.mb && triedAppend(sb, track.format))) {
                sb.appendBuffer(data as Uint8Array);
            }
            track.full = false;
            return true;
        } catch (e) {
            refused(this, this.pipe, track, e as Error, video, data.byteLength, this.onFail);
            return false;
        }
    }

    /** webOS 1-2: seg (size bytes) would have the TV let go of what lies between the playing segment and it (room.ts
     * oldLetsGo), or lies past what it has let go of just now (recount): it waits for the playhead to move on (the
     * tick's pump). An answer brings up to 20 s at once, however heavy. The one right after the playing one goes in
     * whatever it weighs: the TV keeps both. Before a jump's seek the landing's alone goes in: what lies at the old
     * place, where the TV still is, counts there too */
    private pushesOut(track: Track, seg: SabrSegment, size: number): boolean {
        var t = this.playhead;
        var i = this.old && !seg.init ? track.at(t) : -1;
        if (i < 0) {
            return false;
        }
        var bytes = size;
        var between = -1;
        for (; i < track.pieces.length && track.pieces[i].num < seg.num; i++) {
            bytes += track.pieces[i].size;
            between++;
        }
        return between >= 0 && this.pending >= 0 || between > 0 && (oldLetsGo(bytes, track.kind === SOUND) ||
            t >= track.letGoAt && t < track.letGoTill && seg.startMs >= track.keepsTo);
    }

    /** webOS 1-2, after an append: the segments the TV has let go of by itself (their middles gone) are held no more, and
     * asked for again where the playhead comes to them. One gone from what plays on from the playhead, over a part to
     * skip too (not from what a jump back left further on, which goes first and rightly) tells that it keeps less than
     * it was given (roomGone): what is gone before one still there is put in again, nothing past it until the playhead
     * has moved on by a segment, or the two would push each other out without end. So would two of the sound's before a
     * jump's seek: those of the run are counted until it has landed (seeked) */
    private recount(track: Track): void {
        if (this.window || !track.sb) {
            return;
        }
        var b = track.sb.buffered;
        var by = track.streamed;
        var i = track.at(this.playhead);
        var playing = i < 0 ? Infinity : track.pieces[i].num;
        var last = playing;
        while (i >= 0 && ++i < track.pieces.length && (track.pieces[i].num === last + 1 || this.over(track.pieces[i - 1], track.pieces[i]))) {
            last = track.pieces[i].num;
        }
        var waits = track.kind === SOUND && (this.pending >= 0 || this.video.seeking);
        var gone: Piece | null = null;
        var hole = false;
        var kept = 0;
        var put = 0;
        track.pieces = track.pieces.filter(function (p) {
            var at = (p.startMs + p.endMs) / 2000;
            var runs = p.num >= playing && p.num <= last;
            put += p.appended && (p.num >= playing || bufferedEnd(b, at) > at) ? p.size : 0;
            if (!p.appended || track.comes(p.num) || waits && runs && p.num > playing || bufferedEnd(b, at) > at) {
                if (runs && p.appended) {
                    hole = hole || !!gone;
                    kept += p.size || (by && p.num === by.num ? by.length : 0);
                }
                return true;
            }
            gone = gone || (runs && p.num > playing ? p : null);
            return false;
        });
        var first = gone as Piece | null;
        if (first) {
            track.letGoAt = this.playhead;
            track.letGoTill = track.letGoAt + (first.endMs - first.startMs) / 1000;
            track.keepsTo = hole ? first.endMs : first.startMs;
            // (no measure of its room: more there than it is given, left by a jump; a jump on its way, the TV still at
            // the old place; a part to skip, its landing loaded ahead; the sound)
            roomGone(track.sb, first.startMs / 1000, this.part || this.pending >= 0 || track.kind === SOUND || oldLetsGo(put, false) ? 0 : kept / MB, 'asked again');
        }
    }

    /** Between the segments a and b lies the part to skip: b is where the skip lands */
    private over(a: Piece, b: Piece): boolean {
        var part = this.part;
        return !!part && a.endMs / 1000 >= part.start && b.endMs / 1000 > part.end && b.startMs / 1000 <= this.lands();
    }

    /** The video's newest segment whole in its buffer found gone from it ahead of the playhead (its middle: not a
     * frame's offset at a range's start): the TV made room by itself and the picture would stand where it is gone, the
     * engine asking on past it. What the buffer holds then is the TV's room (room.ts); that segment and those after it
     * are forgotten and asked for again. One buffered read per append while that segment lies ahead; not while a
     * window is up or a seek is asked or on its way (their removals are their own) */
    private gone(track: Track, sb: SourceBuffer): boolean {
        // (webOS 1-2: recount has seen to it)
        if (this.old || this.window || this.pending >= 0 || this.landed >= 0 || this.video.seeking) {
            return false;
        }
        var p: Piece | null = null;
        for (var i = track.pieces.length - 1; i >= 0 && !p; i--) {
            var q = track.pieces[i];
            p = q.appended && !track.comes(q.num) ? q : null;
        }
        var at = p ? (p.startMs + p.endMs) / 2000 : 0;
        var t = timeOf(this.video);
        var b = sb.buffered;
        if (!p || at <= t + 1 || bufferedEnd(b, at) > at) {
            return false;
        }
        roomGone(sb, at, this.heldMb(), 'asked again');
        track.restart();
        // (a TV makes room from the far end, often several pieces at once, one of them cut: every piece not wholly
        // behind the playhead nor wholly still in is forgotten, so the server sends it again and no hole is left)
        track.pieces = track.pieces.filter(function (one) {
            var end = one.endMs / 1000;
            return one.appended && (end <= t || bufferedEnd(b, one.startMs / 1000) >= end - 0.05);
        });
        this.pump();
        return true;
    }

    /** Engine.heldMb: the megabytes of the video's segments in its buffer (by its seconds where it holds more) */
    heldMb(): number {
        var track = this.tracks[0];
        return track && track.sb ? Math.max(bufferedMb(track.sb, track.format.bitrate), appendedBytes(track) / MB) : 0;
    }

    /** A cut kept (tails): the last TAILS */
    private keepTail(at: number): void {
        if (this.tails.indexOf(at) < 0) {
            this.tails.push(at);
            if (this.tails.length > TAILS) {
                this.tails.shift();
            }
        }
    }

    /** Which of the cuts kept (tails) seg lies across (-1: none) */
    private tailIn(seg: SabrSegment): number {
        var start = seg.startMs / 1000;
        var end = (seg.startMs + seg.durationMs) / 1000;
        for (var k = 0; k < this.tails.length; k++) {
            if (start < this.tails[k] - 0.01 && end > this.tails[k] + 0.01) {
                return k;
            }
        }
        return -1;
    }

    /** The audio segment across a cut kept (tails: a seek's window's, sent again; a sound switched within a segment,
     * in the new sound), while what is buffered there ends at the cut (else it is appended whole: the cut is stale, a
     * jump since; as the old sound or what is not buffered, it goes in over what is about to play or fills the gap):
     * taken without an append, and the window's cut segment (the lift appends it from the cut on); with no window up,
     * appended from the cut on through the cut (feed); with a window up that ends further on, its part from the cut to
     * the window now. True: feed goes no further (an append began, or waits on a full buffer). */
    private resume(track: Track, sb: SourceBuffer): boolean {
        var seg = track.queue[0];
        if (!seg || seg.init) {
            return false;
        }
        var start = seg.startMs / 1000;
        var end = (seg.startMs + seg.durationMs) / 1000;
        var k = this.tailIn(seg);
        // (a start's cut segment still to go in: first)
        if (k < 0 || this.cut && !this.window) {
            return false;
        }
        var tail = this.tails[k];
        var held = bufferedEnd(sb.buffered, start, 0.05);
        if (held < tail - 0.05 || held > tail + 0.1) {
            this.tails.splice(k, 1);
            return false;
        }
        if (!this.window || tail >= this.window - 0.01) {
            this.tails.splice(k, 1);
            track.queue.shift();
            markAppended(track, seg);
            this.cut = seg;
            if (!this.window) {
                this.cutAt = tail;
            }
            return false;
        }
        var dropped = wholeFrames(track.format.mime);
        var made: Uint8Array | null = null;
        try {
            sb.appendWindowStart = 0;
            sb.appendWindowEnd = this.window;
            sb.appendWindowStart = dropped ? 0 : tail;
            made = framesFrom(seg.data, tail, track.scale, dropped);
            sb.appendBuffer(made);
            track.full = false;
        } catch (e) {
            refused(this, this.pipe, track, e as Error, track.kind === PICTURE, made ? made.byteLength : 0, this.onFail);
            return true;
        }
        this.tails.splice(k, 1);
        track.queue.shift();
        markAppended(track, seg);
        if (end > this.window) {
            this.cut = seg;
        }
        return true;
    }

    /** A start's own seek is still to be asked: none asked yet, no jump in its place */
    private startSeek(): boolean {
        return this.pending >= 0 && !this.going && this.landed < 0 && !this.soughtAt;
    }

    /** A jump is still to be asked whose segment there is coming in by its parts, none of them in the buffer yet */
    private jumpAhead(): boolean {
        var video = this.tracks[0];
        return this.going && !this.snap && this.pending >= 0 && !!video.streamed && !video.started() && video.covers(this.pending);
    }

    /** Performs the pending seek once the metadata is in and no buffer is updating: a start's own as soon as where it
     * lands is known, a jump's once both tracks cover the target (a seek's window made first: narrow); one not done
     * within SEEK_STUCK_MS is nudged */
    private settle(): void {
        var t = this.pending;
        var v = this.video;
        // Not before the pipeline is in: a kept one has the previous video's metadata (nor once it has closed: sourceClosed)
        if (t < 0 || v.readyState < 1 || this.snap || !this.pipe || sourceClosed(this.pipe)) {
            return;
        }
        // A start's own seek is asked as soon as where it lands is known, before its media is in, as the guest
        // engine asks its: the TV then has the place when the first piece comes, and shows it ~50 ms sooner. A jump's
        // too where the segment it lands in is coming in by its parts (its window made first: no part in yet)
        var own = this.lengthDue;
        var ahead = this.startSeek() || this.jumpAhead();
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            // (else once both tracks have the segment there)
            if (track.sb && track.sb.updating || !ahead && (!track.covers(t) || track.streamed && !track.started())) {
                return;
            }
        }
        this.ahead = ahead;
        // (room first for what the seek lands on, where that is still to go into the buffer: makeRoom)
        if (this.going && this.makeRoom(t)) {
            return;
        }
        var w = this.going ? this.narrow(t) : 0;
        if (w < 0) {
            return;
        }
        this.going = false;
        this.pending = -1;
        clearTimeout(this.stuckTimer);
        note('sabr seeks', 'to ' + t.toFixed(2) + (w ? ', its window to ' + w.toFixed(2) : ''));
        this.soughtAt = Date.now();
        this.seekedAt = 0;
        // The length told with the seek (the playhead, now the seek's target, lies within it): a seek's window, or a
        // start's own on a kept pipeline (engine.ts seekTold)
        this.lengthDue = false;
        this.stuckTimer = seekTold(v, this.pipe, t, w || (own ? this.window || this.length : 0), own);
        if (w) {
            this.landed = t;
        }
    }

    /** A seek's window, before the seek (quick jumps): the window from where the seek lands (engine.ts windowFrom),
     * with the video of the landing's run that ends within it (at least QUICK_MIN_S). What is buffered past it is
     * removed (the video from where that video ends, the audio from the window: its segment across the window goes in
     * again from there, resume) and those segments are forgotten at once (asked of the server again; a seek that comes
     * before this one is asked does not take them as there). Not during a seek on its way (waitSeek): an earlier seek's
     * window still up is lifted only then, and a start's or a window's audio cut goes in first. Returns the window's
     * end; 0: none (quick jumps off, a slow line, near the end, the stream ended, a seek not waited for); -1: settle
     * comes again (the buffers update, or a seek is waited for). */
    private narrow(t: number): number {
        if (this.clearing) {
            var cleared = this.clearing;
            this.clearing = 0;
            return cleared;
        }
        var plan = this.plan(t);
        if (plan && this.video.seeking && this.removes(plan.w, plan.end)) {
            if (this.waitSeek()) {
                return -1;
            }
            plan = null;
        }
        this.stopWait();
        // (with the buffers updating for it, decided anew at their end)
        if (this.window) {
            this.lift();
            if (anyUpdating(this.tracks)) {
                return -1;
            }
        }
        if (!plan) {
            return 0;
        }
        var audio = this.tracks[1];
        if (this.cutAt >= 0) {
            this.feed(audio);
            if (anyUpdating(this.tracks)) {
                return -1;
            }
            // (waits on a full buffer: a plain seek)
            if (this.cutAt >= 0) {
                return 0;
            }
        }
        var w = plan.w;
        this.window = w;
        var removing = false;
        try {
            for (var i = 0; i < this.tracks.length; i++) {
                var track = this.tracks[i];
                var sb = track.sb as SourceBuffer;
                var b = sb.buffered;
                var last = b.length ? b.end(b.length - 1) : 0;
                var from = i ? w : plan.end;
                // (an audio frame across the window's end stays)
                if (last > from + 0.05) {
                    sb.remove(from, last);
                    removing = true;
                    this.forget(track, from);
                    // (the video's answer still coming from before this jump, one the worker reads on: it
                    // brings segments past those forgotten here, which could not be asked for until it ended, a
                    // hole before them meanwhile; dropped, the pump asks anew with what the buffer holds. Not the
                    // jump's own answer, asked since its seek (before): its landing's segment, and what follows
                    // it; told apart by its segment coming in by its parts, one whose first segment was whole
                    // before the sound's came was dropped too)
                    if (!i && track.xhr && track.rn <= this.before) {
                        track.unask();
                    }
                    if (i) {
                        this.keepTail(w);
                    }
                }
            }
        } catch (e) {
            // No window: a plain seek, once a removal begun has ended
            this.lift();
            this.going = false;
            return anyUpdating(this.tracks) ? -1 : 0;
        }
        if (removing) {
            this.clearing = w;
            return -1;
        }
        return w;
    }

    /** The window a seek to t would get, and where its video ends (null: none) */
    private plan(t: number): { w: number; end: number } | null {
        var pipe = this.pipe as Pipeline;
        var w = pipe.source.readyState === 'open' ? this.windowAt(t) : 0;
        var end = w ? this.within(w, t) : 0;
        return end - t >= QUICK_MIN_S ? { w: w, end: end } : null;
    }

    /** Whether a window to w, its video ending at end, has anything to remove from a buffer */
    private removes(w: number, end: number): boolean {
        for (var i = 0; i < this.tracks.length; i++) {
            var b = (this.tracks[i].sb as SourceBuffer).buffered;
            if (b.length && b.end(b.length - 1) > (i ? w : end) + 0.05) {
                return true;
            }
        }
        return false;
    }

    /** A seek whose window must remove, with another seek on its way (this TV hangs on a removal during a seek). True:
     * that one is waited for (settle comes again at its 'seeked'), but only one in a window of its own, which ends within
     * QUICK_WAIT_MS of being asked. False: no window for this seek. (Also where the seek waited for cannot end, its
     * segment let go for this one, two jumps back in a row to where nothing is loaded: not waiting then was tried on
     * the TV, 2026-11-25, and was slower: the plain seek that follows, asked that much sooner before its media is in,
     * took 3-9 s with a 4K60 video in HDR, against 1.5-4.4 s after the wait.) */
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
        }
        return true;
    }

    private stopWait(): void {
        clearTimeout(this.waitTimer);
        this.waitTimer = 0;
        this.waits = 0;
    }

    /** The line's speed (bit/s): the median of the last video answers (0: none measured yet) */
    private speed(): number {
        return medianSpeed(this.speeds);
    }

    /** A line too slow for a seek's window: under QUICK_SPEED times the video format's bitrate, times the pace (each
     * second of the clock plays that many of the video's; none measured: not) */
    private slow(): boolean {
        var speed = this.speed();
        return speed > 0 && speed < QUICK_SPEED * pace() * this.tracks[0].format.bitrate;
    }

    /** Where the video of a window ending at w ends: the end of the last segment, of the run the video track has at t,
     * that ends within the window (s; 0: none) */
    private within(w: number, t: number): number {
        var pieces = this.tracks[0].pieces;
        var at = this.tracks[0].at(t);
        var end = 0;
        for (var i = at; i >= 0 && i < pieces.length && (i === at || pieces[i].num === pieces[i - 1].num + 1) && pieces[i].endMs / 1000 <= w + 0.01; i++) {
            end = pieces[i].endMs / 1000;
        }
        return end;
    }

    /** A track's segments whose data a removal from s on takes (the video's starting there or later, the audio's ending
     * past it) are its no longer, queued or not: the server sends them again */
    private forget(track: Track, s: number): void {
        var gone: { [num: number]: boolean } = {};
        track.pieces.forEach(function (p) {
            if (track.kind === PICTURE ? p.startMs / 1000 >= s - 0.01 : p.endMs / 1000 > s + 0.01) {
                gone[p.num] = true;
            }
        });
        track.pieces = track.pieces.filter(function (p) { return !gone[p.num]; });
        track.queue = track.queue.filter(function (q) { return q.init || !gone[q.num]; });
    }

    /** Restarts each track that lacks t (s), dropping its data in flight (the others continue). A track taken over
     * (takeOver) and sent nothing yet is held from here on to what follows from t, not from where it was taken over
     * (expect): lacking t, to nothing, what it is sent next being t's; holding t, to go on where its run at t ends
     * (the buffer handed over may hold two runs: the guest jumped ahead and back). Held to the first place still, a
     * jump out of the guest's run before the account's server had sent anything (it asks nothing while the guest's
     * 30 s lie ahead) failed the engine as 'handover', and the player started the video anew there in place of the
     * jump (the TV, 2026-12-17: a jump 1.5 s after a start) */
    private restart(t: number): void {
        var self = this;
        this.tracks.forEach(function (track) {
            if (!track.covers(t)) {
                track.restart();
                if (track.expect) {
                    track.expect = null;
                    self.taking--;
                }
            } else if (track.expect) {
                track.expect = expected(track, t);
            }
        });
    }

    /** The playhead moved (an app or player seek): a track lacking that position requests from there */
    private seeked(): void {
        if (sourceClosed(this.pipe)) {
            return;
        }
        // (asked before its media was in: its tracks are on their way there, nothing to ask anew)
        if (this.ahead) {
            this.pump();
            return;
        }
        // (a seek's window up: the landing is where this seek goes, also a hop's or a nudge's)
        if (this.landed >= 0) {
            this.landed = timeOf(this.video);
        }
        this.restart(timeOf(this.video));
        this.pump();
    }

    /** Over BEHIND_S or BEHIND_MB behind the playhead: trims to half, at a segment start, between appends (a segment
     * waiting on a full buffer does not block it) */
    private trim(): void {
        var t = timeOf(this.video);
        var self = this;
        if (this.video.seeking || this.pending >= 0) {
            // The video's buffer full with the seek on its way, what it lands on refused: nothing would ever come to
            // end the seek. What lies behind where it goes is let go all the same (a removal during a seek is what
            // the TV may hang on; it hangs as it is). makeRoom is there to keep it from coming to this.
            var video = this.tracks[0];
            var vsb = this.removable(video);
            if (vsb && video.full && this.video.seeking && this.pending < 0 && Date.now() - this.soughtAt >= FULL_SEEK_MS &&
                (this.trimBehind(video, vsb, t) || this.strays(video, vsb, t, roomShare(ROOM_MB)))) {
                note('sabr full', 'the video\'s buffer, the seek to ' + t.toFixed(2) + ' on its way: what lies far from it removed');
            }
            return;
        }
        this.tracks.forEach(function (track) {
            // The buffer full with a segment half in, coming by its parts: nothing may be removed then, and its rest
            // would never go in, nor anything behind it. Let go (asked again, whole: what fits is counted lower from
            // here, carriesOn), so that what lies behind can be removed
            if (track.full && track.halfIn()) {
                // (where the half segment begins: the tail's first if one waits, else the one coming by its parts)
                var num = track.tail ? track.tail.from : track.streamed ? track.streamed.num : -1;
                var half = track.pieces.filter(function (p) { return p.num === num; })[0];
                track.restart();
                // (what it holds now is whole in the buffer; the half segment's part lay on top of that)
                self.fits = Math.max(roomShare(ROOM_MB), Math.min(self.fits, held(track) / MB - FIT_SLACK_MB));
                note('sabr full', (track.kind === PICTURE ? 'video' : 'audio') + ' with a segment half in: let go; by its parts under ' + Math.round(self.fits) + ' MB from here');
                var hsb = track.sb;
                if (track.kind === PICTURE && half && hsb && !hsb.updating && half.startMs / 1000 - t >= LET_GO_S) {
                    self.removeHalf(track, hsb, half.startMs / 1000);
                }
            }
            var sb = self.removable(track);
            // (one waiting for a skip still to come holds back no trim)
            if (!sb || track.queue.length && !track.full && !self.later(track.queue[0])) {
                return;
            }
            if (track.kind === PICTURE && !track.xhr && self.strays(track, sb, t, roomShare(STRAY_MB))) {
                return;
            }
            self.trimBehind(track, sb, t);
        });
    }

    /** The first part of a segment let go half in (trim), from its start (s), removed from the video's buffer too, so
     * that the segment comes again whole into an empty place, not over that part (appended over it, the TV plays on
     * from the next keyframe: the rest never shown, 2 and 4 s on the TV, 2026-12-07). The parser reset first: nothing
     * is half in then, and a removal may be made. Not over a segment it holds that lies on after it */
    private removeHalf(track: Track, sb: SourceBuffer, from: number): void {
        var to = bufferedEnd(sb.buffered, from, 0);
        for (var i = 0; i < track.pieces.length; i++) {
            var start = track.pieces[i].startMs / 1000;
            if (start >= from && start < to) {
                to = start;
            }
        }
        if (to <= from) {
            return;
        }
        track.torn = false;
        resetParser(sb);
        sb.remove(from, to);
        note('sabr full', 'its first part removed, ' + from.toFixed(2) + '-' + to.toFixed(2));
    }

    /** track's buffer where something may be removed from it now (null: not): it holds something, is not updating,
     * and no segment is half in, coming by its parts (a removal then makes the TV drop the rest of it); never on webOS
     * 1-2 (room.ts oldKeeps) */
    private removable(track: Track | undefined): SourceBuffer | null {
        var sb = track && track.sb;
        return sb && !this.old && !sb.updating && sb.buffered.length && !track!.halfIn() ? sb : null;
    }

    /** What lies behind t (s) of track, over BEHIND_S or BEHIND_MB of it: removed from the oldest on until half of
     * those are left, at a segment's start (engine.ts keptFrom). True: a removal began. */
    private trimBehind(track: Track, sb: SourceBuffer, t: number): boolean {
        // (the pieces are kept in order, Track.record: those wholly behind t come first)
        var pieces = track.pieces;
        var start = sb.buffered.start(0);
        var bytes = 0;
        for (var end = 0; end < pieces.length && pieces[end].endMs / 1000 <= t; end++) {
            bytes += pieces[end].size;
        }
        // From the oldest on, until what is left behind is half the limits (all of it: up to the last one's end)
        var i = keptFrom(PIECES, track, 0, end, t, start, bytes, behindMb() * MB);
        var cut = i > 0 ? Math.min(i < end ? pieces[i].startMs / 1000 : pieces[i - 1].endMs / 1000, t - 1) : 0;
        if (cut <= start) {
            return false;
        }
        sb.remove(start, cut);
        track.pieces = pieces.filter(function (p) { return p.startMs / 1000 >= cut; });
        return true;
    }

    /** Before a seek to t (s) whose landing is still to go into the video's buffer (a jump past what is loaded, or back
     * to before it) and does not fit there with what the buffer holds (fits): that is brought down to ROOM_MB, what
     * lies behind t first (as trim leaves it), then what lies loaded ahead of it from the far end on. All that was
     * loaded lies behind a jump forward, and the buffer, full of it, refused the landing's first piece; nothing may be
     * removed once the TV seeks. Only where it does not fit: a removal is a round of the TV's before the seek, 0.2 s
     * of a jump's landing. A seek still
     * on its way is waited for (ROOM_WAIT_MS at the most); not with a segment half in. True: a removal began, or the
     * wait (settle comes again at its end). */
    private makeRoom(t: number): boolean {
        var track = this.tracks[0];
        var sb = this.removable(track);
        this.roomWaits = false;
        if (!sb) {
            return false;
        }
        var at = track.at(t);
        var by = track.streamed;
        // (the landing's segment: one coming by its parts counts with what it will be; one whole and waiting is held)
        if (at >= 0 && track.pieces[at].appended || held(track) + (by && !by.whole ? by.length : 0) <= this.fitMb() * MB) {
            return false;
        }
        if (this.video.seeking) {
            // (once the seek on its way has ended: 'seeked', or the engine's tick; not one whose landing this seek
            // has let go of, a jump made before the last one's first piece was in: it cannot end)
            this.roomWaits = track.at(timeOf(this.video)) >= 0 && Date.now() - this.soughtAt < ROOM_WAIT_MS;
            return this.roomWaits;
        }
        return this.trimBehind(track, sb, t) || this.strays(track, sb, t, roomShare(ROOM_MB));
    }

    /** What a segment that goes in by its parts must fit under with what the track holds (megabytes): fits, and on a
     * TV with a smaller room FIT_MB's share of it (room.ts roomShare) */
    private fitMb(): number {
        return Math.min(this.fits, roomShare(FIT_MB));
    }

    /** What is loaded of the video ahead of the playhead beyond its own run of segments (a jump back to before what
     * was loaded leaves that where it is: no window there, nothing removed; of use again once the playhead's run
     * reaches it) is let go from its far end on once the run and it hold more than `most` megabytes: removed and
     * forgotten (asked of the server again if the playhead gets there). As it plays between requests (trim: none on
     * its way, whose answer would bring what follows it); before a seek, makeRoom. As it plays, once the run has
     * come to a part to skip, only what lies past the skip's landing is let go of (the landing counted); before that,
     * far from the part, the landing goes as anything else. True: a removal began. */
    private strays(track: Track, sb: SourceBuffer, t: number, most: number): boolean {
        var run = track.ahead(t);
        var bytes = run.bytes;
        var past = run.end + 0.05;
        var kept = this.skipping(t, run.end) ? track.ahead(this.lands()).end : 0;
        var from = -1;
        for (var i = 0; i < track.pieces.length && from < 0; i++) {
            var p = track.pieces[i];
            if (p.appended && p.startMs / 1000 > past) {
                bytes += p.size;
                if (bytes > most * MB && p.startMs / 1000 >= kept) {
                    from = p.startMs / 1000;
                }
            }
        }
        if (from < 0) {
            return false;
        }
        var b = sb.buffered;
        var last = b.length ? b.end(b.length - 1) : 0;
        if (last <= from + 0.05) {
            return false;
        }
        note('sabr lets go', 'of the video from ' + from.toFixed(2) + ' on: ' + Math.round(bytes / MB) + ' MB ahead with it, the playhead at ' + t.toFixed(2));
        sb.remove(from, last);
        this.forget(track, from);
        return true;
    }

    /** Engine.allIn: each track has all there is from the playhead on in its buffer (not while the last segment still
     * comes in by its parts: counted from its first part, not in the queue) */
    allIn(): boolean {
        var t = timeOf(this.video);
        // (a plain loop: asked at every tick, it makes nothing)
        for (var i = 0; i < this.tracks.length; i++) {
            var track = this.tracks[i];
            if (!track.doneFrom(t) || track.queue.length || track.streamed || track.tail || !track.sb) {
                return false;
            }
        }
        return this.tracks.length > 0;
    }

    /** Signals end of stream once both formats have all their segments in (on webOS 1-2 both ending together first,
     * the length then theirs: engine.ts endStream; the cut a lowered length makes comes back here at its updateend) */
    private endIfDone(): void {
        if (this.allIn()) {
            this.length = endStream(this.pipe, this.tracks, this.length);
        }
    }
}
