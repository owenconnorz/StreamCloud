// Whether a picture is light where white text is drawn over it, so a dark fade goes behind the text there only (the
// player's info bar, a channel's cover) and every other picture keeps the look it has. A small copy of the picture is
// read on a canvas, from a picture asked readable (crossOrigin: i.ytimg.com and yt3.googleusercontent.com answer any
// origin, the app's file:// one too) and small, so reading it decodes next to nothing on the page's thread: for the
// player its storyboard's coarse sheets (the video itself cannot be read on the TV: it plays on a layer of its own),
// each read whole as it arrives, every frame's reading kept and the picture let go, so a key only looks one up; for a
// channel a 128 px copy of its cover, once per cover. Also where a still upload's picture is in its frame (contentBox,
// for the song screen: player/song-screen.ts), and the readable pixels other readers take (pixels: the still check,
// player/still-cover.ts).

import { Storyboard, storyboardFrame } from '../api/streams.js';

/** Light: a part's mean brightness (0-1) at least this, or this share of its pixels at least BRIGHT */
var LIGHT = 0.5;
var BRIGHT = 0.75;
var BRIGHT_SHARE = 0.35;
/** A picture or a frame is read this many pixels wide (its height as its shape) */
var READ_WIDTH = 24;
/** The info bar covers the picture from here down (a share of its height) */
var BAR_TOP = 0.55;

var canvas: HTMLCanvasElement | null = null;
/** The canvas is read again and again: kept in memory, not on the GPU (newer Chromes warn otherwise; Chrome 38 ignores
 * it) */
var READ_OFTEN = { willReadFrequently: true };

/** The pixels of the part sx, sy, sw, sh (the picture's own pixels) of img, loaded and readable, drawn w x h (null: it
 * cannot be read: its server did not allow it). One canvas for every reader (each reads at once, then lets go) */
export function pixels(img: HTMLImageElement, sx: number, sy: number, sw: number, sh: number, w: number, h: number): Uint8ClampedArray | null {
    try {
        var c = canvas || (canvas = document.createElement('canvas'));
        if (c.width !== w || c.height !== h) {
            c.width = w;
            c.height = h;
        }
        var ctx = c.getContext('2d', READ_OFTEN) as CanvasRenderingContext2D;
        ctx.drawImage(img, sx, sy, sw, sh, 0, 0, w, h);
        return ctx.getImageData(0, 0, w, h).data;
    } catch (e) {
        return null;
    }
}

/** Whether the rows y0 to y1 and columns x0 to x1 of pixels d (width wide) are light */
function lightAt(d: Uint8ClampedArray, width: number, x0: number, y0: number, x1: number, y1: number): boolean {
    var sum = 0;
    var bright = 0;
    for (var y = y0; y < y1; y++) {
        for (var x = x0; x < x1; x++) {
            var i = (y * width + x) * 4;
            var l = (0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]) / 255;
            sum += l;
            if (l >= BRIGHT) {
                bright++;
            }
        }
    }
    var n = Math.max(1, (x1 - x0) * (y1 - y0));
    return sum / n >= LIGHT || bright / n >= BRIGHT_SHARE;
}

/** A cover's box (object-fit: cover, centred) and the part of it read (where the text is), in layout units */
export interface CoverBox {
    w: number;
    h: number;
    x: number;
    y: number;
    readW: number;
    readH: number;
}

/** Each banner's reading, by its address */
var covers: { [url: string]: boolean | null } = {};

/** Whether the banner at url, drawn to cover box, is light in its part read: done(true / false), or done(null) where it
 * cannot be told. Read from a small copy of it (YouTube's picture server makes one 128 px wide, a few KB: the shown
 * one, 1280 px, would be decoded anew on the page's thread to be read), once per banner; at once when known */
export function bannerLight(url: string, box: CoverBox, done: (light: boolean | null) => void): void {
    if (url in covers) {
        done(covers[url]);
        return;
    }
    var small = /=w\d+/.test(url) ? url.replace(/=w\d+/, '=w128') : '';
    if (!small) {
        covers[url] = null;
        done(null);
        return;
    }
    var img = new Image();
    img.onload = img.onerror = function () {
        var nw = img.naturalWidth;
        var nh = img.naturalHeight;
        var light: boolean | null = null;
        if (nw && nh) {
            var scale = Math.max(box.w / nw, box.h / nh);
            var h = Math.max(1, Math.round(READ_WIDTH * box.readH / box.readW));
            var d = pixels(img, (box.x - (box.w - nw * scale) / 2) / scale, (box.y - (box.h - nh * scale) / 2) / scale, box.readW / scale,
                box.readH / scale, READ_WIDTH, h);
            light = d ? lightAt(d, READ_WIDTH, 0, 0, READ_WIDTH, h) : null;
        }
        covers[url] = light;
        done(light);
    };
    img.crossOrigin = 'anonymous';
    img.src = small;
}

/** Each frame's reading (by sheet and place) for the storyboard read; the sheet being read, and who waits for it */
var known: { [frame: string]: boolean | null } = {};
var knownOf = '';
var reading = '';
var waiting: (() => void)[] = [];
/** The sheet's picture while it loads (one no longer wanted is stopped: the seek's own media comes first) */
var loadingImg: HTMLImageElement | null = null;

/** Whether the video sb is the storyboard of is light at t (s) where the info bar covers it: done(true / false), or
 * done(null) where it cannot be told (no storyboard: a live stream; a sheet that did not come). At once when known */
export function frameLight(sb: Storyboard | null, t: number, done: (light: boolean | null) => void): void {
    var level = sb ? sb.coarse || sb : null;
    if (!level) {
        done(null);
        return;
    }
    if (knownOf !== level.base + level.name) {
        known = {};
        knownOf = level.base + level.name;
    }
    var f = storyboardFrame(level, t);
    var key = f.col + ',' + f.row + ' ' + f.url;
    if (key in known) {
        done(known[key]);
        return;
    }
    if (reading !== f.url) {
        reading = f.url;
        waiting = [];
        readSheet(level, f.url);
    }
    waiting.push(function () { done(key in known ? known[key] : null); });
}

/** Every frame of level's sheet at url read at once (one drawing of the whole sheet, small): the readings kept, the
 * picture let go, those waiting told */
function readSheet(level: Storyboard, url: string): void {
    if (loadingImg) {
        loadingImg.onload = loadingImg.onerror = null;
        loadingImg.removeAttribute('src');
    }
    var img = loadingImg = new Image();
    img.onload = img.onerror = function () {
        img.onload = img.onerror = null;
        loadingImg = null;
        var fh = Math.max(2, Math.round(READ_WIDTH * level.h / level.w));
        var width = level.cols * READ_WIDTH;
        var d = img.naturalWidth ? pixels(img, 0, 0, level.cols * level.w, level.rows * level.h, width, level.rows * fh) : null;
        var top = Math.round(fh * BAR_TOP);
        for (var row = 0; row < level.rows; row++) {
            for (var col = 0; col < level.cols; col++) {
                known[col + ',' + row + ' ' + url] = d ? lightAt(d, width, col * READ_WIDTH, row * fh + top, (col + 1) * READ_WIDTH, (row + 1) * fh) : null;
            }
        }
        reading = '';
        var told = waiting;
        waiting = [];
        for (var i = 0; i < told.length; i++) {
            told[i]();
        }
    };
    img.crossOrigin = 'anonymous';
    img.src = url;
}

/** A still upload's frame is read for its plain bars on a copy this wide (px), and a picture between them is kept no
 * narrower than 3:4 and no wider than 16:9 (cut evenly where it is), nor smaller than MIN_CONTENT of the frame each way */
var TRIM_PX = 128;
var NARROWEST = 3 / 4;
var WIDEST = 16 / 9;
var MIN_CONTENT = 0.35;
/** A line at the frame's edge is a plain bar when this share of its pixels are within BAR_SPREAD of the edge's colour */
var BAR_SHARE = 0.94;
var BAR_SPREAD = 24;

/** Where the picture is in a still upload's frame ([x, y, width, height]): its plain bars left out (plainBars, read on
 * a copy TRIM_PX wide), kept between NARROWEST and WIDEST (cut evenly where it is narrower or wider); the whole frame
 * where the bars would leave less than MIN_CONTENT of it (null: the frame cannot be read) */
export function contentBox(img: HTMLImageElement): number[] | null {
    var w = img.naturalWidth;
    var h = img.naturalHeight;
    var sw = TRIM_PX;
    var sh = Math.round(TRIM_PX * h / w);
    var data = pixels(img, 0, 0, w, h, sw, sh);
    if (!data) {
        return null;
    }
    var box = [0, 0, w, h];
    var bars = plainBars(data, sw, sh);
    var k = w / sw;
    var x = Math.round(bars[0] * k);
    var y = Math.round(bars[1] * k);
    var cw = Math.round((bars[2] - bars[0]) * k);
    var ch = Math.round((bars[3] - bars[1]) * k);
    if (cw >= w * MIN_CONTENT && ch >= h * MIN_CONTENT) {
        box = [x, y, Math.min(cw, w - x), Math.min(ch, h - y)];
    }
    if (box[2] > box[3] * WIDEST) {
        var wide = Math.round(box[3] * WIDEST);
        box = [box[0] + Math.round((box[2] - wide) / 2), box[1], wide, box[3]];
    } else if (box[2] < box[3] * NARROWEST) {
        var high = Math.round(box[2] / NARROWEST);
        box = [box[0], box[1] + Math.round((box[3] - high) / 2), box[2], high];
    }
    return box;
}

/** The picture between a frame's plain bars, read from its pixels (data, w x h): [left, top, right, bottom], each
 * edge moved in while its line is plain (BAR_SHARE of its pixels within BAR_SPREAD of the edge's own colour), up to
 * the middle. Bars come in pairs (an upload centres its picture, not always evenly): a plain edge on one side alone is
 * the picture's own (a flat sky, a dark corner), kept */
export function plainBars(data: Uint8ClampedArray, w: number, h: number): number[] {
    var at = function (x: number, y: number): number {
        return (y * w + x) * 4;
    };
    var plain = function (x0: number, y0: number, dx: number, dy: number, n: number, ref: number): boolean {
        var near = 0;
        for (var i = 0; i < n; i++) {
            var p = at(x0 + dx * i, y0 + dy * i);
            if (Math.abs(data[p] - data[ref]) <= BAR_SPREAD && Math.abs(data[p + 1] - data[ref + 1]) <= BAR_SPREAD &&
                Math.abs(data[p + 2] - data[ref + 2]) <= BAR_SPREAD) {
                near++;
            }
        }
        return near >= n * BAR_SHARE;
    };
    var top = 0;
    while (top < h / 2 && plain(0, top, 1, 0, w, at(0, 0))) {
        top++;
    }
    var bottom = h;
    while (bottom > h / 2 && plain(0, bottom - 1, 1, 0, w, at(0, h - 1))) {
        bottom--;
    }
    if (!top !== (bottom === h)) {
        top = 0;
        bottom = h;
    }
    var left = 0;
    var middle = Math.floor((top + bottom) / 2);
    while (left < w / 2 && plain(left, top, 0, 1, bottom - top, at(0, middle))) {
        left++;
    }
    var right = w;
    while (right > w / 2 && plain(right - 1, top, 0, 1, bottom - top, at(w - 1, middle))) {
        right--;
    }
    if (!left !== (right === w)) {
        left = 0;
        right = w;
    }
    return [left, top, right, bottom];
}
