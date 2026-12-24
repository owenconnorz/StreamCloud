// The players' info bar along the bottom (the theme draws it on a dark
// gradient): a logo with a small label (channel or series), the title, the time
// beside a progress bar (on demand also a marker for a pending seek), the
// description and a line under the title (in place of the label: the channel,
// views, age...) when the user opened the bar (not when it appears by itself on a
// channel change or seek), a line for what comes next or the keys (led by the
// playing quality, e.g. "1080p · 50 fps"), and a message line for problems. It
// hides after a few seconds unless the player wants it to stay. Hidden while the
// player is open, it is put away below the screen (core/dom.ts standsBy) and kept
// drawn on a layer of its own (app.css osd--kept), so it shows again with nothing
// drawn anew (on the TV, 2026-11-17: frames lost over four OK and two Right, the
// forced collections taken out, 559 -> 237 ms; every key that shows it 30-110 ms
// quicker); only when the player closes is it hidden (display none: close) and its
// layer let go. A tile preview's player hides it all the same (by-player--peek).

import { h, layoutBox, setSrc, setText, standsBy, toggleClass } from '../core/dom.js';
import { DOT } from '../api/feed.js';
import { tr } from '../core/i18n.js';
import { prefs } from '../api/prefs.js';
import { clock, localClock } from '../core/time.js';

var SHOW_MS = 5000;

/** The time beside the bar for a video (not live) at `at` of `whole` (s; 0: its length not known yet), as Settings ›
 * Screens › Time in the bar (under its Player heading) says (how, api/prefs.ts barTime): 'length' "1:23 / 10:45";
 * 'remaining' "1:23 / -9:22" (the video's time still to play: with the time played, its length); 'left' "1:23 • 6:14
 * left" (how long it plays on at the rate it plays at, 1.5x here); 'ends' "1:23 • ends 23:41" (the time of day it ends
 * at that rate, from now: ms). The bullet is the one the chapter's name follows it by (api/feed.ts DOT) */
export function timeText(at: number, whole: number, how: string, rate: number, now: number): string {
    var played = clock(at);
    var by = how === 'left' || how === 'ends' ? DOT : ' / ';
    return whole ? played + by + lengthText(at, whole, how, rate, now) : played;
}

/** What timeText puts after the time played (whole: the length, known), also the watch page's at the bar's other end
 * (watch-page.ts update): "10:45", "-9:22", "6:14 left" or "ends 23:41" */
export function lengthText(at: number, whole: number, how: string, rate: number, now: number): string {
    // (in whole seconds, as shown: the time played and the time still to play add up to the length shown)
    var rest = Math.max(0, Math.floor(whole) - Math.floor(at));
    if (how === 'remaining') {
        return '-' + clock(rest);
    }
    if (how === 'left') {
        return tr('{1} left', clock(rest / rate));
    }
    if (how === 'ends') {
        return tr('ends {1}', localClock(endOf(at, whole, rate, now)));
    }
    return clock(whole);
}

/** When a video at `at` of `whole` (s) ends at the rate it plays at, from now (ms): from the exact time still to play,
 * the whole seconds' steps would move the end to and fro across a minute */
export function endOf(at: number, whole: number, rate: number, now: number): number {
    return now + Math.max(0, whole - at) / rate * 1000;
}

export class PlayerOsd {
    private el: HTMLElement;
    private head: HTMLElement;
    private logo: HTMLImageElement;
    private label: HTMLElement;
    private title: HTMLElement;
    private meta: HTMLElement;
    private time: HTMLElement;
    private fill: HTMLElement;
    private marker: HTMLElement;
    private text: HTMLElement;
    private quality: HTMLElement;
    private lineText: HTMLElement;
    private message: HTMLElement;
    private timer = 0;
    /** Shown in its place; false: put away, or hidden */
    private on = false;
    /** Laid out and kept drawn (osd--kept: shown, or put away); false: hidden, not shown since the player opened */
    private kept = false;
    /** The fill's scale as last written */
    private filled = '';
    /** The description was requested for this showing of the bar */
    private withText = false;
    /** Where its content starts while shown (top(); 0: to be measured again, as what it shows changed) */
    private topAt = 0;
    /** Whether the description element is shown (as last set) */
    private textShown = true;
    /** Whether the line under the title is shown (as last set) */
    private metaShown = true;
    /** The picture behind it, as last set (setPicture) */
    private picture = 'dark';

    /** The bar's time up: a look again (stay) or hidden */
    private later: () => void;
    /** How solid its small lines are drawn (--osd-text: Settings › Screens › Info bar text) */
    private solid = '';

    /** stay: asked when the time is up (true keeps the bar); onHide: called when it hides; onShow: as it shows (not
     * again while it stays) */
    constructor(root: HTMLElement, private stay: () => boolean, private onHide?: () => void, private onShow?: () => void) {
        this.el = h('div', 'osd');
        var head = this.head = h('div', 'osd-head');
        this.logo = h('img', 'osd-logo') as HTMLImageElement;
        this.label = h('div', 'osd-channel');
        head.appendChild(this.logo);
        head.appendChild(this.label);
        this.title = h('div', 'osd-now');
        this.meta = h('div', 'osd-meta');
        var timeLine = h('div', 'osd-time-line');
        this.time = h('span', 'osd-time');
        var bar = h('span', 'osd-bar');
        this.fill = h('span', 'osd-fill');
        this.marker = h('span', 'osd-marker');
        bar.appendChild(this.fill);
        bar.appendChild(this.marker);
        timeLine.appendChild(this.time);
        timeLine.appendChild(bar);
        this.text = h('div', 'osd-text');
        var line = h('div', 'osd-next');
        this.quality = h('span', 'osd-quality');
        this.lineText = h('span');
        line.appendChild(this.quality);
        line.appendChild(this.lineText);
        this.message = h('div', 'osd-message');
        this.el.appendChild(head);
        this.el.appendChild(this.title);
        this.el.appendChild(this.meta);
        this.el.appendChild(timeLine);
        this.el.appendChild(this.text);
        this.el.appendChild(line);
        this.el.appendChild(this.message);
        root.appendChild(this.el);
        var self = this;
        // (one for the bar's life: a key that keeps the bar up makes no new function)
        this.later = function () {
            if (self.stay()) {
                self.timer = setTimeout(self.later, SHOW_MS) as unknown as number;
            } else {
                self.hide();
            }
        };
    }

    get shown(): boolean {
        return this.on;
    }

    /** Shown at the user's request (with the description) */
    get asked(): boolean {
        return this.withText && this.shown;
    }

    /** withText: also show the description (the user asked for the bar); it
     * stays until the bar hides, whatever shows the bar meanwhile */
    show(withText?: boolean): void {
        this.withText = this.withText || !!withText;
        this.showText();
        if (!this.on) {
            this.on = true;
            // (Settings › Screens › Info bar text, as it shows: a change draws its layer anew once)
            var solid = String(prefs().osdText / 100);
            if (solid !== this.solid) {
                this.solid = solid;
                this.el.style.setProperty('--osd-text', solid);
            }
            // (put away: back in its place, nothing drawn anew; else laid out by its class, no inline display, which
            // would win over the preview's rule)
            if (this.kept) {
                standsBy(this.el, false);
            } else {
                this.kept = true;
                toggleClass(this.el, 'osd--kept', true);
            }
            if (this.onShow) {
                this.onShow();
            }
        }
        clearTimeout(this.timer);
        this.timer = setTimeout(this.later, SHOW_MS) as unknown as number;
    }

    /** The picture behind it where it shows: 'light' (a darker fade behind its text, so white text stays readable),
     * 'dark' (its own fade), '' not known (a live stream: a soft shadow under its text instead). Set only on a change:
     * it draws its layer anew */
    setPicture(kind: string): void {
        if (kind !== this.picture) {
            this.picture = kind;
            toggleClass(this.el, 'osd--light', kind === 'light');
            toggleClass(this.el, 'osd--unknown', !kind);
        }
    }

    /** Where its content starts while shown, under the shade above it (layout units from the top; 0: hidden): what
     * shows over the picture keeps above it (the live chat); measured once while it shows the same lines */
    top(): number {
        if (this.shown && !this.topAt) {
            this.topAt = layoutBox(this.el).top + (parseFloat(getComputedStyle(this.el).paddingTop) || 0);
        }
        return this.shown ? this.topAt : 0;
    }

    /** Shown: stays SHOW_MS more (the pointer moved, as YouTube's controls stay while it does) */
    keep(): void {
        if (this.shown) {
            this.show();
        }
    }

    /** Out of sight: put away below the screen, kept drawn (until the player closes: close) */
    hide(): void {
        clearTimeout(this.timer);
        this.withText = false;
        this.topAt = 0;
        if (this.on) {
            this.on = false;
            standsBy(this.el, true);
            // (put away as it shows next, without the description asked for: nothing then to lay out and draw anew; the
            // chapters close at once too: onHide)
            this.showText();
            if (this.onHide) {
                this.onHide();
            }
        }
    }

    /** The player closed: hidden with nothing kept drawn (display none, its layer let go), laid out anew when it shows
     * next */
    close(): void {
        this.hide();
        if (this.kept) {
            this.kept = false;
            standsBy(this.el, false);
            toggleClass(this.el, 'osd--kept', false);
        }
    }

    /** logo '' hides the logo */
    setHead(logo: string, label: string): void {
        setSrc(this.logo, logo);
        this.logo.style.display = logo ? '' : 'none';
        setText(this.label, label);
    }

    setTitle(text: string): void {
        setText(this.title, text);
    }

    /** share: filled part of the bar, 0..1 (a scale transform, so no relayout) */
    setTime(text: string, share: number): void {
        setText(this.time, text);
        var filled = Math.max(0, Math.min(1, share)).toFixed(3);
        if (filled !== this.filled) {
            this.filled = filled;
            this.fill.style.webkitTransform = 'scaleX(' + filled + ')';
        }
    }

    /** Where a pending seek lands (0..1), or -1 for none */
    setMarker(share: number): void {
        this.marker.style.display = share >= 0 ? 'block' : 'none';
        this.marker.style.left = (Math.max(0, share) * 100).toFixed(2) + '%';
    }

    /** Sets the description (e.g. on a programme change while the bar shows); shown only if requested */
    setDescription(text: string): void {
        setText(this.text, text);
        this.showText();
    }

    /** Sets the line under the title (it begins with the label's channel); shown in the label's place if requested */
    setMeta(text: string): void {
        setText(this.meta, text);
        this.showText();
    }

    private showText(): void {
        var text = this.withText && !!this.text.textContent;
        if (text !== this.textShown) {
            this.textShown = text;
            this.topAt = 0;
            // '' keeps the theme's own display (a box clipped after four lines)
            this.text.style.display = text ? '' : 'none';
        }
        var meta = this.withText && !!this.meta.textContent;
        if (meta !== this.metaShown) {
            this.metaShown = meta;
            this.topAt = 0;
            this.meta.style.display = meta ? '' : 'none';
            this.head.style.display = meta ? 'none' : '';
        }
    }

    setLine(text: string): void {
        setText(this.lineText, text);
    }

    /** The playing picture's codec ("VP9"), height ("1080p") and frame rate, each when known, "HDR" where it is in HDR
     * (hdr), what else its format is (more: "Super resolution", "Premium"; '' nothing), the sound playing (sound: "AAC",
     * "Dolby Digital Plus 5.1"; '' not known), and how its streams came (way:
     * "SABR" the signed-in ones, "Widevine" copy-protected ones played through the key system; '' a guest's); empty
     * while nothing is decoded */
    setQuality(height: number, frameRate: number, codec?: string, way?: string, hdr?: boolean, more?: string, sound?: string): void {
        // When empty the tag hides itself (the theme's :empty rule)
        setText(this.quality, height ? (codec ? codec + '  ·  ' : '') + height + 'p' + (frameRate ? '  ·  ' + frameRate + ' fps' : '') + (hdr ? '  ·  HDR' : '') +
            (more ? '  ·  ' + more : '') + (sound ? '  ·  ' + sound : '') + (way ? '  ·  ' + way : '') : '');
    }

    setMessage(text: string): void {
        setText(this.message, text);
        this.topAt = 0;
    }
}
