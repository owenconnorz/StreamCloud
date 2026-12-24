// Previews in the focused tile (Settings: Previews), as in YouTube's TV app: the
// video plays at 480p in the tile's picture, with or without sound, from its
// start (past a SponsorBlock segment at the start; a video the rest loaded
// ahead from where OK would start it, switched down to 480p in place). It plays in the player's own
// video (own-player.ts peekStart: small at the tile, the app keeping the keys),
// so OK takes it over full screen without reloading, then switches quality in
// place; hence the preview uses the codec the player would pick (VP9 or H.264).
// On LG TVs a video whose start is in another codec than the VP9 pipeline kept from
// the video before (a little-watched one: H.264 to 1080p, VP9 to 360p only)
// previews in VP9 if it has it: leaving a VP9 pipeline holds the page ~1 s there,
// in the middle of browsing. OK then starts it as any video (the replacing in its
// start), from where the preview was. The other way (from H.264 to VP9) costs
// ~0.15 s, so there the preview is in the start's codec as ever.
// The TV draws video on its own layer (a video inside the rounded, clipped tile
// played but never showed), so the player's video lies over the tile with a ring
// over its corners. It stops on any other key, after PREVIEW_MS (or at the
// video's end), its sound fading out over the last FADE_MS to silence as it
// stops, or when a player shows; its position is kept a while so the opened
// video resumes there. Fails quietly (the picture stays). A playlist's frame
// may play the whole video (Settings › Autoplay on the playlist page), and is
// told when it ends, so the next one plays there.

/** How a preview shows: its look (own-player.ts PeekLook); whole (the whole video, its sound kept); resume (the video
 * the player closed, kept loaded, plays on where it was, at once: a playlist's frame after Back); done (called once it
 * stops; the look's began, if the video was displayed, came before it), ended (called when the video reached its end,
 * after done) */
export interface PreviewWay extends PeekLook {
    whole?: boolean;
    resume?: boolean;
    done?: () => void;
    ended?: () => void;
}

import { codecKind, firstStreams, Format, hdrOf, kindOf, Streams } from '../api/streams.js';
import { OwnPlayer, PeekLook, startOf } from './own-player.js';
import { layoutBox } from '../core/dom.js';
import { android } from '../core/platform.js';
import { pictureKind, replacesPipeline } from './pipeline.js';

var HEIGHT = 480;
/** A preview in the kept pipeline's codec, where the start's is another, is at least this high (below it the start's
 * codec is taken, the pipeline replaced) */
var KEPT_MIN_HEIGHT = 360;
/** The pipelines an LG TV is slow to leave for another codec's (~1 s with the page standing; from H.264 ~0.15 s) */
var SLOW_TO_LEAVE = /vp9/;
/** How long a preview plays at most, and how long its sound fades out before it stops */
var PREVIEW_MS = 90000;
var FADE_MS = 8000;
/** The opened video resumes at the preview's position if the preview played at least GO_ON_S and stopped within
 * GO_ON_MS */
var GO_ON_S = 2;
var GO_ON_MS = 60000;
/** A preview in another codec than the kept pipeline's waits this much longer: it replaces the pipeline, which holds
 * the page 0.2-1 s (a key pressed then waits for it), so only once the focus has rested well */
var OTHER_KIND_MS = 1500;

/** The kind of pipeline an LG TV is quick to leave (SLOW_TO_LEAVE has the others): H.264's */
var QUICK_KIND = 'video/mp4 avc1';

/** A preview's format: at HEIGHT in the codec of the start's format (start), so a take-over switches to that in place.
 * Always in SDR, also where the start is in HDR: a tile's preview would put the TV into HDR under the screens, so
 * that start opens a pipeline of its own and has to leave the preview's: in H.264 then, which the TV leaves quickly
 * (on the LG TV, 2026-11-25: an HDR start 0.97 and 1.02 s after OK from an H.264 pipeline, 1.62-1.80 s from a VP9
 * one), else the start's codec in SDR, else any SDR */
export function previewFormat(s: Streams, start: Format): Format | null {
    if (!hdrOf(start.mime)) {
        return formatOf(s, kindOf(start.mime));
    }
    return formatOf(s, QUICK_KIND) || formatOf(s, codecKind(start.mime)) || small(s.videos.filter(function (f) { return !hdrOf(f.mime); }));
}

function formatOf(s: Streams, kind: string): Format | null {
    return small(s.videos.filter(function (f) { return kindOf(f.mime) === kind; }));
}

/** A preview's format among videos (highest first): the highest no more than HEIGHT rows high, else the lowest. By
 * the picture's own height, not the quality YouTube names it by (api/streams.ts pickFormat): an upright video's
 * "480p" copy is 608x1080, six times the picture of the 240x426 one a tile needs */
function small(videos: Format[]): Format | null {
    for (var i = 0; i < videos.length; i++) {
        if (videos[i].height <= HEIGHT) {
            return videos[i];
        }
    }
    return videos.length ? videos[videos.length - 1] : null;
}

/** The format a preview plays in: the start's codec's (previewFormat), unless that would replace a kept pipeline the
 * TV is slow to leave (slow: an LG TV) and the video has the pipeline's codec at KEPT_MIN_HEIGHT or more: then that
 * one (audio: the preview's sound's mime) */
export function shownFormat(s: Streams, start: Format, audio: string, slow: boolean): Format | null {
    var format = previewFormat(s, start);
    // (never a kept HDR pipeline's kind: a preview is in SDR; nor for a start in HDR, whose preview is in the kind
    // quick to leave on purpose: previewFormat)
    if (slow && format && !hdrOf(start.mime) && !hdrOf(pictureKind()) && SLOW_TO_LEAVE.test(pictureKind()) && replacesPipeline([format.mime, audio])) {
        var kept = formatOf(s, pictureKind());
        if (kept && kept.height >= KEPT_MIN_HEIGHT && !replacesPipeline([kept.mime, audio])) {
            return kept;
        }
    }
    return format;
}

export class TilePreview {
    /** It plays the whole video (a playlist's frame: Settings › Autoplay on the playlist page), as a start would: the
     * TV's screensaver is kept off for it (main.ts) */
    playsWhole = false;
    private id = '';
    private timer = 0;
    private fadeTimer = 0;
    /** Incremented per preview, so late answers for an old one are dropped */
    private gen = 0;
    /** Where the last preview stopped */
    private left: { id: string; t: number; at: number } | null = null;
    /** Called once the current preview stops */
    private done: (() => void) | null = null;

    constructor(private player: OwnPlayer) {}

    /** Previews video id in frame (a tile's picture box), with sound if sound, as way says */
    show(id: string, frame: HTMLElement, sound: boolean, way?: PreviewWay): void {
        this.stop();
        var how = way || {};
        this.done = how.done || null;
        var gen = this.gen;
        var self = this;
        // Stopped by itself (at its end: how.ended told, after done)
        var stopped = function (ended: boolean): void {
            if (gen === self.gen) {
                self.stop();
                if (ended && how.ended) {
                    how.ended();
                }
            }
        };
        if (how.resume) {
            var rect = layoutBox(frame);
            if (rect.width && rect.height && this.player.peekKept(id, rect, sound, stopped, how)) {
                this.id = id;
                this.playsWhole = !!how.whole;
                if (!how.whole) {
                    this.limit(PREVIEW_MS);
                }
            }
            return;
        }
        // (the streams a start would take: signed in where Settings ask so, or the sound needs it, so that OK takes the
        // preview over with that sound)
        startOf(firstStreams(id), id, 0).then(function (start) {
            var s = start.streams;
            var chosen = start.formats;
            // (the audio a start would take: Settings › Audio language's, in the sound that plays, so the player taking
            // this preview over plays on in it)
            var format = chosen && shownFormat(s, chosen.video, chosen.audio.mime, !android());
            // Only if the tile is still in the page (its row may have been rebuilt meanwhile)
            if (gen !== self.gen || !chosen || !format || !document.body.contains(frame)) {
                return;
            }
            var begin = function (): void {
                // (still wanted and in the page: the wait may have passed meanwhile)
                var at = layoutBox(frame);
                if (gen !== self.gen || !format || !chosen || !at.width || !at.height || !document.body.contains(frame)) {
                    return;
                }
                // (the tile's picture, laid over the video until it moves)
                var picture = (frame.tagName === 'IMG' ? frame : frame.querySelector('.bd-tile-img')) as HTMLImageElement | null;
                if (!self.player.peekStart(id, s, format, chosen.video, chosen.track, start.t, at, sound, stopped, how, picture && picture.getAttribute('src') || '')) {
                    return;
                }
                self.id = id;
                self.playsWhole = !!how.whole;
                // The whole video (its end tells), else until PREVIEW_MS or the video's end if that comes first
                if (!how.whole) {
                    var left = format.duration > 0 ? (format.duration - start.t) * 1000 : 0;
                    self.limit(left > 0 ? Math.min(PREVIEW_MS, left) : PREVIEW_MS);
                }
            };
            if (replacesPipeline([format.mime, chosen.audio.mime])) {
                self.timer = setTimeout(begin, OTHER_KIND_MS) as unknown as number;
            } else {
                begin();
            }
        }, function () { return undefined; });
    }

    /** The preview stops after length (ms), its sound fading out over the last FADE_MS */
    private limit(length: number): void {
        var self = this;
        this.fadeTimer = setTimeout(function () { self.player.peekFade(Math.min(FADE_MS, length)); }, Math.max(0, length - FADE_MS)) as unknown as number;
        this.timer = setTimeout(function () { self.stop(); }, length) as unknown as number;
    }

    /** Whether a preview of id is playing (OK on its tile takes it over, if takes says so) */
    playing(id: string): boolean {
        return this.player.peeking(id);
    }

    /** Whether the preview of id playing is one a start takes over as it plays (in the start's codec); else a start
     * stops it and begins where it was */
    takes(id: string): boolean {
        return this.player.peekTaken(id);
    }

    /** Where the preview of id is (s): the one playing, else where the last one stopped if it played long enough and
     * stopped recently (0: none). A start goes on from there where the video's resume point lies before it: the
     * preview is the latest it was watched (from the resume point behind it, the start went back to it, a few
     * seconds before the preview's place: often its first keyframe, as if started over) */
    from(id: string): number {
        var playing = this.player.peekAt(id);
        if (playing > 0) {
            return playing;
        }
        var left = this.left;
        return left && left.id === id && Date.now() - left.at < GO_ON_MS && left.t >= GO_ON_S ? left.t : 0;
    }

    /** Stops the preview and shows the tile's picture again (keeps its position, and the pipeline for the next
     * video) */
    stop(): void {
        this.gen++;
        this.playsWhole = false;
        var done = this.done;
        this.done = null;
        if (done) {
            done();
        }
        clearTimeout(this.timer);
        clearTimeout(this.fadeTimer);
        // (the mini player plays on: main.ts closes it itself)
        var t = this.player.peekStop(true);
        if (t > 0) {
            this.left = { id: this.id, t: t, at: Date.now() };
        }
    }
}
