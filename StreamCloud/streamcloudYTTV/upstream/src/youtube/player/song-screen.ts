// The song screen in MeeTube's player (Settings › Screens › Song screen and Song background: api/prefs.ts SONG_SCREENS,
// SONG_BACKGROUNDS): a song's art track (its picture is its cover standing still) shown as YouTube's TV app shows one,
// the cover in the middle (a still upload's own frame, its plain bars left out, in its own shape: contentBox), its title
// and artist under it, over a background made from the cover, in a style that keeps
// every sharp part moving, so nothing stands still on an OLED screen. Drift moves it a few pixels each minute by a
// timer; the other styles are the screen's own CSS animations (app.css by-player-music--<style>: transforms only,
// nothing per frame here). The backgrounds: a blur of the cover, its colour or a soft gradient of its colours (the
// cover averaged down to a few pixels, which the screen stretches), or black. Each drawn once a song, only where it
// shows. The player tells it the video, the style and the background; Settings' preview shows a sample
// (views/song-preview.ts). Styled by app.css (by-player-music, kept dark over the picture).

import { firstPicture, h, setShown, setText, toggleClass, uiScale } from '../core/dom.js';
import { dropped } from '../core/problems.js';
import { musicArtists, musicTrack, Streams } from '../api/streams.js';
import { isSong } from './still-cover.js';
import { contentBox } from '../ui/picture-light.js';
import { drawn, onCanvas } from '../ui/pictures.js';

/** The cover (layout px high: Drift's box; the other styles show it a little larger, from the same pixels; a still
 * upload's as wide as its picture's shape), and its blur: the cover halved down to BLUR_PX across, then doubled back up to BLUR_SHOWN_PX (drawBackground) */
var COVER_PX = 256;
var BLUR_PX = 64;
var BLUR_SHOWN_PX = 256;
/** The gradient background: the cover averaged down to this many pixels across (the screen stretches them, smoothly) */
var GRADIENT_PX = 3;
/** Vinyl's record label (the cover drawn small, layout px across) */
var LABEL_PX = 96;
/** Drift moves the sharp parts to the next of DRIFTS (px, from where they stand) this often (ms) */
var DRIFT_MS = 60000;
var DRIFTS = [[0, 0], [3, 0], [3, 3], [0, 3], [-3, 3], [-3, 0], [-3, -3], [0, -3], [3, -3]];
/** What the screen shows for Settings' preview, in place of a video's id */
var SAMPLE = ' sample';

export class SongScreen {
    /** The screen, over the video (the player places it with its other pictures) */
    el: HTMLElement;
    /** The background made from the cover (blur, colour or gradient: drawBackground) */
    private back: HTMLCanvasElement;
    /** The sharp parts, moved together by the style (the background behind stays); in a card, which Float moves the
     * other way */
    private art: HTMLElement;
    /** Vinyl's record label (the cover drawn small, only in Vinyl) */
    private label: HTMLCanvasElement;
    private cover: HTMLCanvasElement;
    private title: HTMLElement;
    private artist: HTMLElement;
    /** The style and the background showing ('' none: the player hidden, or no song), and the background drawn ('' none
     * yet) */
    private style = '';
    private background = '';
    private drawnBackground = '';
    /** The video shown ('' none; SAMPLE: Settings' preview) */
    private shows = '';
    private driftTimer = 0;
    private driftStep = 0;

    constructor(parent: HTMLElement) {
        this.el = h('div', 'by-player-music');
        this.back = this.el.appendChild(h('canvas', 'by-player-music-blur')) as HTMLCanvasElement;
        this.el.appendChild(h('div', 'by-player-music-shade'));
        this.art = this.el.appendChild(h('div', 'by-player-music-art')) as HTMLElement;
        var card = this.art.appendChild(h('div', 'by-player-music-card'));
        // (the cover centred in its own shape: the sleeve holds Vinyl's record behind it at its right edge, and the clip,
        // which rounds the picture and holds Zoom's in)
        var sleeve = card.appendChild(h('div', 'by-player-music-cover')).appendChild(h('div', 'by-player-music-sleeve'));
        this.label = sleeve.appendChild(h('div', 'by-player-music-disc')).appendChild(h('canvas', 'by-player-music-label')) as HTMLCanvasElement;
        this.cover = sleeve.appendChild(h('div', 'by-player-music-clip')).appendChild(h('canvas', 'by-player-music-pic')) as HTMLCanvasElement;
        this.title = card.appendChild(h('div', 'by-player-music-title')) as HTMLElement;
        this.artist = card.appendChild(h('div', 'by-player-music-artist')) as HTMLElement;
        setShown(this.el, false);
        parent.appendChild(this.el);
    }

    /** The video the screen shows ('' none) */
    get showing(): string {
        return this.shows;
    }

    /** Video id's screen if s is a song's: YouTube's art track, or a music video whose picture stands still
     * (player/still-cover.ts: s.still once its frames are read); null or another video: hidden. In style ('' none:
     * standing still while the player is hidden, where the screen's animations would run on under visibility: hidden;
     * the player gives the style back as it shows again), over background */
    show(s: Streams | null, id: string, style: string, background: string): void {
        var on = !!s && isSong(s);
        var to = on ? id : '';
        if (to !== this.shows) {
            this.anew(to);
            if (on) {
                var words = songWords(s as Streams);
                setText(this.title, words[0]);
                setText(this.artist, words[1]);
                this.coverOf(id, !musicTrack(s as Streams));
            }
        }
        this.look(on ? style : '', background, on);
    }

    /** Settings' preview: picture as the cover (a square), title and artist under it, in style over background
     * (style '': hidden, its animations stopped) */
    sample(picture: HTMLImageElement, title: string, artist: string, style: string, background: string): void {
        if (this.shows !== SAMPLE) {
            this.anew(SAMPLE);
            this.drawCover(picture, [0, 0, picture.naturalWidth, picture.naturalHeight], Math.round(COVER_PX * pixelScale()));
        }
        setText(this.title, title);
        setText(this.artist, artist);
        this.look(style, background, !!style);
    }

    /** The last song's pictures gone at once, their pixels let go; to's come with its picture */
    private anew(to: string): void {
        this.cover.width = this.back.width = this.label.width = 0;
        this.drawnBackground = '';
        this.shows = to;
    }

    /** The style's and the background's classes, Drift's timer, and what they show drawn from the cover if it is there */
    private look(style: string, background: string, on: boolean): void {
        this.swap(this.style, style);
        this.style = style;
        this.swap(this.background, background);
        this.background = background;
        setShown(this.el, on);
        this.drift(style === 'drift');
        this.drawParts();
    }

    /** The screen's class for a style or a background: was's taken off, now's put on ('' none) */
    private swap(was: string, now: string): void {
        if (was !== now) {
            if (was) {
                toggleClass(this.el, 'by-player-music--' + was, false);
            }
            if (now) {
                toggleClass(this.el, 'by-player-music--' + now, true);
            }
        }
    }

    /** Vinyl's label and the background, drawn from the cover once it is there, only where they show (once a song) */
    private drawParts(): void {
        if (!this.cover.width) {
            return;
        }
        if (this.style === 'vinyl' && !this.label.width) {
            this.drawLabel();
        }
        if (this.background !== 'black' && this.background !== this.drawnBackground) {
            this.drawBackground();
        }
    }

    /** Drift: the cover, title and artist moved a few pixels each minute while it shows, around DRIFTS (as LG's own
     * pixel shift does); one small move a minute, a plain 2D transform (no layer of its own), nothing per key */
    private drift(moves: boolean): void {
        var self = this;
        if (moves === !!this.driftTimer) {
            return;
        }
        clearInterval(this.driftTimer);
        this.driftTimer = 0;
        if (!moves) {
            this.art.style.webkitTransform = '';
            return;
        }
        this.driftTimer = setInterval(function () {
            self.driftStep = (self.driftStep + 1) % DRIFTS.length;
            var at = DRIFTS[self.driftStep];
            self.art.style.webkitTransform = 'translate(' + at[0] + 'px,' + at[1] + 'px)';
        }, DRIFT_MS) as unknown as number;
    }

    /** The cover. A song's art track: from the smallest of video id's pictures whose cover fills the TV's own pixels
     * for the cover's box (musicPictures: on a 1280 window the 480 px one, mostly in the cache; on a 1920 window at
     * twice its pixels, 768, the largest), a smaller one where the video lacks it (core/dom.ts firstPicture), the middle
     * square of its 16:9 band (YouTube puts it there, its sides in a colour of its own). A still upload (still): its
     * own frame from the middle of the video (framePictures: what it shows, not the thumbnail its uploader made, which
     * may be another picture), its plain bars left out, in its own shape (contentBox). Drawn on a canvas of the TV's
     * pixels for the cover's box (no more than the picture has), so the picture itself is let go. Once per song;
     * nothing while it plays (no filter: a full-screen blur is costly on the TV) */
    private coverOf(id: string, still: boolean): void {
        var self = this;
        var need = Math.round(COVER_PX * pixelScale());
        firstPicture(still ? framePictures(id, need) : musicPictures(id, need), function (img) {
            if (self.shows !== id) {
                return;
            }
            var w = img.naturalWidth;
            var side = Math.round(w * 9 / 16);
            self.drawCover(img, still ? stillBox(img) : [(w - side) / 2, (img.naturalHeight - side) / 2, side, side], need);
        }, still);
    }

    /** The part of picture at box ([x, y, width, height]) drawn as the cover, need px high at most, in its shape; then
     * what shows from it */
    private drawCover(picture: HTMLImageElement, box: number[], need: number): void {
        var cover = this.cover;
        cover.height = Math.min(box[3], need);
        cover.width = Math.round(cover.height * box[2] / box[3]);
        (cover.getContext('2d') as CanvasRenderingContext2D).drawImage(picture, box[0], box[1], box[2], box[3], 0, 0, cover.width, cover.height);
        this.drawParts();
    }

    /** Vinyl's record label: the cover's middle square drawn small */
    private drawLabel(): void {
        var label = this.label;
        var cover = this.cover;
        var side = Math.min(cover.width, cover.height);
        label.width = label.height = Math.round(LABEL_PX * pixelScale());
        (label.getContext('2d') as CanvasRenderingContext2D).drawImage(cover, (cover.width - side) / 2, (cover.height - side) / 2, side, side, 0, 0, label.width, label.height);
    }

    /** The background from the cover, which the screen stretches. Blur: the cover halved down to BLUR_PX (each step
     * averages, so the picture's compression blocks go, which the 120-px thumbnail stretched showed, 2026-11-14), then
     * doubled back up to BLUR_SHOWN_PX (each step smooths the edges between the small pixels). Gradient: the cover
     * averaged down to GRADIENT_PX across, its colours where they are. Colour: averaged down to one pixel. (No pixel is
     * read back: the canvas averages, so an art track's cover, not asked readable, does as a still upload's) */
    private drawBackground(): void {
        var kind = this.drawnBackground = this.background;
        var back = this.back;
        var px = kind === 'blur' ? BLUR_PX : kind === 'gradient' ? GRADIENT_PX : 1;
        var small = drawn(this.cover, px, px);
        if (kind === 'blur') {
            for (var n = BLUR_PX * 2; n < BLUR_SHOWN_PX; n *= 2) {
                var bigger = onCanvas(small, n, n);
                small.width = 0;
                small = bigger;
            }
            px = BLUR_SHOWN_PX;
        }
        back.width = back.height = px;
        (back.getContext('2d') as CanvasRenderingContext2D).drawImage(small, 0, 0, px, px);
        small.width = 0;
    }
}

/** Where a still upload's picture is in its frame (ui/picture-light.ts contentBox); a frame that could not be read is
 * shown whole, said in the Error log */
function stillBox(img: HTMLImageElement): number[] {
    var box = contentBox(img);
    if (!box) {
        dropped('player', 'a still upload\'s frame could not be read for its bars', 'not readable');
    }
    return box || [0, 0, img.naturalWidth, img.naturalHeight];
}

/** A song's title and artist as the screen shows them: an art track's as YouTube's TV app names them (musicArtists);
 * a cover uploaded as a video, from its title as uploads write it ("Artist - Song (Official Audio)": the words at its
 * end, in brackets or after a dash, that say what the upload is left out), else the title and the channel (less
 * "VEVO") */
export function songWords(s: Streams): string[] {
    if (musicTrack(s)) {
        return [s.title, musicArtists(s)];
    }
    var title = s.title;
    var tag = /\s*[(\[][^)\]]*(audio|official|lyric|visuali[sz]er|album|video|hd|hq|4k)[^)\]]*[)\]]\s*$/i;
    // (the same said after a dash at the end: "Kind Of Blue - Full Album")
    var dashed = /\s+[-\u2013\u2014]\s+(full album|official audio|official video|audio|lyrics?|hd|hq|4k)\s*$/i;
    while (tag.test(title) || dashed.test(title)) {
        title = title.replace(tag, '').replace(dashed, '');
    }
    var parts = /^(.+?)\s+[-\u2013\u2014]\s+(.+)$/.exec(title);
    return parts ? [parts[2], parts[1]] : [title || s.title, s.channel.replace(/\s*VEVO$/i, '')];
}

/** The TV's own pixels to a layout px (the window's zoom over the 1280 layout, times the screen's) */
function pixelScale(): number {
    return uiScale() * (window.devicePixelRatio || 1);
}

/** YouTube's pictures of a video whose cover (the middle square of its 16:9 band) is at least need px across, the
 * smallest first, then the smaller ones (a video may lack the larger): hqdefault 270, sddefault 360, maxresdefault
 * 720; need beyond the largest: all three, largest first */
export function musicPictures(id: string, need: number): string[] {
    return pictures(id, need, ['hqdefault', 'sddefault', 'maxresdefault']);
}

/** A video's own frame from its middle whose picture is at least need px high, the smallest first, then the smaller
 * (YouTube's hq2, sd2, maxres2: 480x360, 640x480, 1280x720, a 16:9 picture 270, 360 and 720 high in them; a video may
 * lack the larger), then its thumbnails, should none of its frames come */
function framePictures(id: string, need: number): string[] {
    return pictures(id, need, ['hq2', 'sd2', 'maxres2']).concat(musicPictures(id, need));
}

/** YouTube's pictures of a video named names (each holding a 16:9 picture 270, 360 and 720 high) from the smallest
 * whose picture is at least need px, then the smaller ones; need beyond the largest: all, largest first */
function pictures(id: string, need: number, names: string[]): string[] {
    var heights = [270, 360, 720];
    var from = 0;
    while (from < names.length - 1 && heights[from] < need) {
        from++;
    }
    var urls: string[] = [];
    for (var i = from; i >= 0; i--) {
        urls.push('https://i.ytimg.com/vi/' + id + '/' + names[i] + '.jpg');
    }
    return urls;
}
