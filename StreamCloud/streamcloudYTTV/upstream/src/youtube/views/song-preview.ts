// Settings › Screens › Song screen and Song background's preview (views/settings.ts Setting.preview: Settings narrows
// to their choices at the right, over the app): the song screen (player/song-screen.ts) in a window at the left, the
// TV's screen made smaller, a sample cover (song-sample.jpg, in the app: nothing asked of the network) in the style and
// over the background the focus is on, moving as it would on a song, the choice's name under the cover and its note
// (what it does) under the window, where it is read at once (Settings' own note shows only below its choices). Made
// on its first preview, then kept; hidden, its animations stopped, as the focus leaves the choices or Settings.
// Speed: a key in the choices changes the screen's classes in the frame after the key's own, or, after keys soon after
// one another (a held arrow), once they rest (ui/colours.ts holdRest, as views/sign-preview.ts); the cover is drawn
// once, a background once each. The screen inside is made smaller by one transform, so its moving parts' layers are
// drawn at that smaller size.

import { h, setText, toggleClass } from '../core/dom.js';
import { holdRest, REPEAT_GAP_MS } from '../ui/colours.js';
import { SongScreen } from '../player/song-screen.js';

/** The sample cover (in the app: asked each time the focus comes to the choices, from the cache) */
var SAMPLE_PICTURE = 'song-sample.jpg';

/** What the preview shows: the style, the background, the words under the cover, and the note under the window */
export interface SongLook {
    style: string;
    background: string;
    title: string;
    artist: string;
    note: string;
}

export class SongPreview {
    private parent: HTMLElement;
    /** The window, the screen in it, and the sample cover once loaded (made on the first preview) */
    private box: HTMLElement | null = null;
    private note: HTMLElement | null = null;
    private screen: SongScreen | null = null;
    private picture: HTMLImageElement | null = null;
    private loaded = false;
    /** What the focus is on, and whether it is on the choices (a cover that comes after the focus left shows nothing) */
    private look: SongLook = { style: '', background: '', title: '', artist: '', note: '' };
    private wanted = false;
    /** The frame waited for before it shows (0: none), and the timer of a held key's rest */
    private frame = 0;
    private timer = 0;
    /** When the focus last moved (ms) */
    private movedAt = 0;
    /** Bound once: the frame of the key, which asks for the next; the show */
    private keyFrame: () => void;
    private showNow: () => void;

    /** Its window goes into parent (made there on its first preview) */
    constructor(parent: HTMLElement) {
        this.parent = parent;
        var self = this;
        this.keyFrame = function (): void {
            self.frame = requestAnimationFrame(self.showNow);
        };
        this.showNow = function (): void {
            self.frame = 0;
            self.show();
        };
    }

    /** The focus on a choice: look shows in the frame after the key's, or, when the focus moved a moment ago too, once it
     * rests */
    focus(look: SongLook): void {
        var now = Date.now();
        var rest = holdRest(now - this.movedAt, REPEAT_GAP_MS);
        this.movedAt = now;
        this.cancel();
        this.look = look;
        this.wanted = true;
        if (rest) {
            this.timer = setTimeout(this.showNow, rest) as unknown as number;
        } else {
            this.frame = requestAnimationFrame(this.keyFrame);
        }
    }

    /** Hides the preview, its animations stopped, and one waiting to show */
    hide(): void {
        this.cancel();
        this.wanted = false;
        if (this.box && this.screen) {
            toggleClass(this.box, 'by-song-preview--on', false);
            toggleClass(this.note as HTMLElement, 'by-song-preview--on', false);
            // (stopped, and its canvases and the sample let go: ~1.8 MB the TV's memory keeps otherwise; drawn again
            // from the cache, a frame after the key, as the focus comes back)
            this.screen.show(null, '', '', this.look.background);
        }
        this.picture = null;
        this.loaded = false;
    }

    private cancel(): void {
        clearTimeout(this.timer);
        if (this.frame) {
            cancelAnimationFrame(this.frame);
            this.frame = 0;
        }
    }

    /** The window made and the sample cover asked for on the first; shown with the look once the cover is in */
    private show(): void {
        var self = this;
        if (!this.box) {
            this.box = this.parent.appendChild(h('div', 'by-song-preview')) as HTMLElement;
            this.note = this.parent.appendChild(h('div', 'by-song-preview-note')) as HTMLElement;
            this.screen = new SongScreen(this.box.appendChild(h('div', 'by-song-preview-screen')) as HTMLElement);
        }
        if (!this.picture) {
            var picture = this.picture = new Image();
            picture.onload = function (): void {
                // (a picture asked before the focus left and came back: the newer one shows)
                if (self.picture === picture) {
                    self.loaded = true;
                    if (self.wanted) {
                        self.show();
                    }
                }
            };
            picture.src = SAMPLE_PICTURE;
        }
        if (!this.loaded) {
            return;
        }
        var look = this.look;
        (this.screen as SongScreen).sample(this.picture as HTMLImageElement, look.title, look.artist, look.style, look.background);
        setText(this.note as HTMLElement, look.note);
        toggleClass(this.box, 'by-song-preview--on', true);
        toggleClass(this.note as HTMLElement, 'by-song-preview--on', !!look.note);
    }
}
