// Whether a music video is a picture standing still: a song's cover uploaded as a video by its label or a person
// ("Official Audio", a full album, nightcore), which the song screen (player/song-screen.ts) shows over as over
// YouTube's own art tracks (api/streams.ts musicTrack). Never a guess from the title: the video's own frames are read.
// Asked only for what YouTube calls music (videoDetails.musicVideoType; not a podcast, not an art track), or whose
// reply did not say (the guest's clients never do), whose formats' lowest bitrate is a still picture's; then its storyboard's coarsest sheet (one small picture of up to 100
// frames from all over the video, from i.ytimg.com, which lets the page read its pixels) is drawn on a canvas and each
// frame compared with the mean of the frames in its row of the sheet (the sheet's JPEG blocks fall alike along a row:
// across rows they do not, which made every still look as if it moved): all alike, but one (a fade, a title card), is a
// still picture. The bitrate alone cannot tell: an official lyric video's (its words changing on a plain background)
// is as low as a still's. Tried on 81 music videos and others from searches (2026-12-06): the 17 single-picture
// uploads among them found; no lyric video, animated loop (one whose only motion is a wisp of smoke), music video, live
// set or podcast taken for still (the nearest of them 3 frames off, lyric videos 9 or more).
// One whose reply did not say what it is as music, found still: YouTube asked as its TV app asks (/player, which tells
// it), and only music taken. Requests: one picture of 10-60 kB for such a video, and that one for a still one not told
// yet; none for others; the comparison once, after the start (the player asks as the video begins to move). Any
// failure: not still.

import { dropped, quiet } from '../core/problems.js';
import { prefs } from '../api/prefs.js';
import { musicTypeOf, Streams, Storyboard, storyboardFrame, musicTrack } from '../api/streams.js';
import { innertube } from '../api/youtube.js';
import { pixels } from '../ui/picture-light.js';

/** The lowest of a video's formats' average bitrates (bits/s) above which it is not a still picture: a still's measured
 * 5-26 kbit/s, a moving one's mostly above 30, an official lyric video's from 9 (88 videos, 2026-12-06) */
var STILL_BPS = 30000;
/** A pixel has changed when its grey differs from its row's mean by more than this (of 255: the sheet's JPEG noise
 * stays under it, a lyric video's words and a wisp of smoke go over) */
var PIXEL_CHANGE = 40;
/** A frame differs from its row when more than this share of its pixels read changed (an 80x45 frame's 920 read: 3) */
var FRAME_CHANGE = 0.003;
/** Frames left aside at each end of the sheet (a fade in or out) */
var EDGE_FRAMES = 2;
/** Frames that may differ all the same (a title card, a cut) */
var ODD_FRAMES = 1;

/** Fewer frames compared than this: not enough to tell */
var FEWEST_FRAMES = 8;

/** What the frames showed: how many were compared and the share of pixels changed in each (debug.ts stillOf) */
export interface StillMeasure {
    frames: number;
    changed: number[];
    still: boolean;
}

/** Whether s shows as a song: YouTube's art track, or a music video found to stand still while Settings › Screens ›
 * Still music videos is on (off: it plays as a video) */
export function isSong(s: Streams): boolean {
    return musicTrack(s) || !!s.still && prefs().songStill;
}

/** The lowest of s's formats' average bitrates (bits/s; none: Infinity) */
export function lowestBitrate(s: Streams): number {
    return Math.min.apply(null, s.videos.map(function (f) { return f.bitrate || Infinity; }));
}

/** The storyboard level the check reads: the coarsest, one sheet over most of the video */
export function stillSheet(sb: Storyboard): Storyboard {
    return sb.coarse || sb;
}

/** Whether s may be a still picture's video without asking anything: music by YouTube's word or not told, not a
 * song's art track (shown as one already), not live, with a storyboard, and formats whose lowest bitrate is a still
 * picture's */
export function mayBeStill(s: Streams): boolean {
    return music(s.music) && !musicTrack(s) && !s.live && !!s.storyboard && lowestBitrate(s) <= STILL_BPS;
}

/** Whether YouTube's music type is music (not told: may be) */
function music(type: string | undefined): boolean {
    return type !== '' && type !== 'PODCAST_EPISODE';
}

/** Tells done whether video id's (s) picture stands still and it is music, once (kept in s.still); not one that may
 * not be */
export function stillCover(s: Streams, id: string, done: (still: boolean) => void): void {
    // (told already, or being read (null: a second start of the same streams asks nothing); Settings › Still music
    // videos off: nothing asked)
    if (s.still !== undefined || !prefs().songStill || !mayBeStill(s)) {
        done(!!s.still);
        return;
    }
    s.still = null;
    measureStill(s.storyboard as Storyboard, function (m) {
        if (!m || !m.still || s.music !== undefined) {
            s.still = !!m && m.still;
            done(s.still);
            return;
        }
        musicType(id).then(function (type) {
            s.music = type;
            s.still = music(type);
            done(s.still);
        });
    });
}

/** What YouTube calls video id as music, asked as its TV app asks ('' not music, or not told) */
function musicType(id: string): Promise<string> {
    return innertube('player', { videoId: id }).then(function (reply: any) {
        return musicTypeOf(reply && reply.videoDetails);
    }, quiet('player', 'what a still music video is as music did not come')).then(function (type) {
        return type || '';
    });
}

/** The frames of sb's coarsest sheet compared (null: it did not load or could not be read: said in the Error log) */
export function measureStill(sb: Storyboard, done: (m: StillMeasure | null) => void): void {
    var level = stillSheet(sb);
    var frame = storyboardFrame(level, 0);
    var img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = function (): void {
        compareRows(img, level, done);
    };
    img.onerror = function (): void {
        dropped('player', 'a music video\'s storyboard did not come, to tell whether its picture stands still', 'error');
        done(null);
    };
    img.src = frame.url;
}

/** The sheet's frames each against the mean of the frames in its row (EDGE_FRAMES at each end of the video left
 * aside), every other pixel each way (as sure on the 81 videos, a quarter of the work), a row of frames a task: the
 * TV's thread free for a key or a frame between them. On the TV: all at once, every pixel, took 260 ms the first time
 * and 75 after; this way 3 ms a row, the first 11-38 (the sheet's picture drawn the first time) */
function compareRows(img: HTMLImageElement, level: Storyboard, done: (m: StillMeasure | null) => void): void {
    var w = level.w;
    var h = level.h;
    var cols = level.cols;
    var count = Math.min(cols * level.rows, level.count);
    var width = cols * w;
    var size = Math.ceil(w / 2) * Math.ceil(h / 2);
    var grey = new Uint8Array(cols * size);
    var sum = new Int32Array(size);
    var changed: number[] = [];
    var odd = 0;
    var row = 0;
    var step = function (): void {
        var first = Math.max(row * cols, EDGE_FRAMES);
        var last = Math.min((row + 1) * cols, count - EDGE_FRAMES);
        if (last - first >= 3) {
            var data = pixels(img, 0, row * h, width, h, width, h);
            if (!data) {
                // (a picture the page may not read: the song screen not shown, said in the Error log)
                dropped('player', 'a music video\'s storyboard could not be read, to tell whether its picture stands still', 'not readable');
                done(null);
                return;
            }
            odd += rowOdd(data, width, first % cols, last - first, w, h, grey, sum, changed);
        }
        row++;
        if (row * cols < count) {
            setTimeout(step, 0);
            return;
        }
        done({ frames: changed.length, changed: changed, still: changed.length >= FEWEST_FRAMES && odd <= ODD_FRAMES });
    };
    step();
}

/** In a row of frames (data: its pixels, width wide; frames from column from, k of them, w x h each): every other
 * pixel's grey, the mean of each sampled pixel over the frames, and how many frames are off it in more than
 * FRAME_CHANGE of their pixels (each frame's share pushed to changed). Integers: a grey times k against the sum */
function rowOdd(data: Uint8ClampedArray, width: number, from: number, k: number, w: number, h: number, grey: Uint8Array, sum: Int32Array,
    changed: number[]): number {
    var size = sum.length;
    var n: number;
    var i: number;
    for (i = 0; i < size; i++) {
        sum[i] = 0;
    }
    for (n = 0; n < k; n++) {
        var left = (from + n) * w;
        var base = n * size;
        i = 0;
        for (var y = 0; y < h; y += 2) {
            for (var x = 0; x < w; x += 2) {
                var at = ((y * width) + left + x) * 4;
                var v = (data[at] * 77 + data[at + 1] * 151 + data[at + 2] * 28) >> 8;
                grey[base + i] = v;
                sum[i] += v;
                i++;
            }
        }
    }
    var limit = PIXEL_CHANGE * k;
    var odd = 0;
    for (n = 0; n < k; n++) {
        var off = 0;
        base = n * size;
        for (i = 0; i < size; i++) {
            var d = grey[base + i] * k - sum[i];
            if (d > limit || d < -limit) {
                off++;
            }
        }
        var share = off / size;
        changed.push(Math.round(share * 1000) / 1000);
        if (share > FRAME_CHANGE) {
            odd++;
        }
    }
    return odd;
}
