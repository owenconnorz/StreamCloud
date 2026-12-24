// Small DOM helpers. Elements are built once and then only updated, which
// is far cheaper on the TV than rebuilding them.

import { load, save } from './store.js';

export function h(tag: string, className?: string, text?: string): HTMLElement {
    var el = document.createElement(tag);
    if (className) {
        el.className = className;
    }
    if (text) {
        el.textContent = text;
    }
    return el;
}

/** object-fit's stand-in on an engine without it (webOS TV 1.x's WebKit 537.41, seen in LG's webOS 1.2 emulator: a
 * picture of another shape than its box is drawn stretched, a tile's 4:3 thumbnail squashed into 16:9 with its black
 * bars showing: issue #15). There the page is marked bd-nofit and each picture made by fitImg() bd-fit: app.css gives
 * those a clear picture as their own drawing, and its twin of every object-fit rule draws the picture as the element's
 * background, sized as object-fit would size it. The picture's address is mirrored into that background as it is set,
 * changed or taken away (releaseImages, a tile drawn anew and a fallback all write it), so the element stays the one
 * that loads, fails, fades and tells its size, as everywhere else. null: the engine has object-fit (every other
 * device: nothing is watched, nothing marked), or there is no page (the tests) */
var fitWatch: MutationObserver | null = (function (): MutationObserver | null {
    var page = typeof document !== 'undefined' && document.documentElement || null;
    var w = typeof window !== 'undefined' ? window as unknown as { MutationObserver?: typeof MutationObserver; WebKitMutationObserver?: typeof MutationObserver } : null;
    var Watch = w && (w.MutationObserver || w.WebKitMutationObserver);
    if (!page || !page.style || !Watch || 'objectFit' in page.style) {
        return null;
    }
    page.className += ' bd-nofit';
    return new Watch(function (changes) {
        for (var i = 0; i < changes.length; i++) {
            var img = changes[i].target as HTMLElement;
            var src = img.getAttribute('src');
            img.style.backgroundImage = src ? 'url("' + src.replace(/[\\"]/g, '\\$&') + '")' : '';
        }
    });
})();

/** A picture the stylesheets fit into its box by object-fit (cropped to fill it, or shown whole inside it): every one
 * is made here, for the stand-in above (tests/youtube-old-fit.test.mjs holds the stylesheets' object-fit rules, their
 * twins and the places that make such pictures together) */
export function fitImg(className: string): HTMLImageElement {
    var img = h('img', fitWatch ? className + ' bd-fit' : className) as HTMLImageElement;
    if (fitWatch) {
        fitWatch.observe(img, { attributes: true, attributeFilter: ['src'] });
    }
    return img;
}

/** Set text only when it changed (avoids needless style and layout work) */
export function setText(el: HTMLElement, text: string): void {
    if (el.textContent !== text) {
        el.textContent = text;
    }
}

/** Set the class name only when it changed (an unchanged write still costs a style check) */
export function setClass(el: HTMLElement, cls: string): void {
    if (el.className !== cls) {
        el.className = cls;
    }
}

/** Add or remove one modifier class */
export function toggleClass(el: HTMLElement, name: string, on: boolean): void {
    var has = (' ' + el.className + ' ').indexOf(' ' + name + ' ') !== -1;
    if (on && !has) {
        el.className += ' ' + name;
    } else if (!on && has) {
        el.className = (' ' + el.className + ' ').replace(' ' + name + ' ', ' ').replace(/^\s+|\s+$/g, '');
    }
}

/** Show or hide a screen. visibility (not display) keeps its layout and
 * decoded images, so coming back to it (Back, a section switch) costs one
 * style pass instead of rebuilding the whole page. Written only when it
 * changes: the TV restyles an element at any write to its style, the same
 * value too (Settings' colour picker ticks its 112 tiles at every arrow:
 * 112 elements restyled each time, 2026-11-16). */
export function setShown(el: HTMLElement, shown: boolean): void {
    var to = shown ? '' : 'hidden';
    if (el.style.visibility !== to) {
        el.style.visibility = to;
    }
}

/** Puts a screen out of sight while it stays drawn (by: true), or back in its place: the stylesheet's by-standby moves
 * it below the screen's foot. What is drawn there keeps its layers and its decoded pictures, so back in place it
 * shows at the next frame with nothing drawn anew (hidden and shown again, the TV draws a screen of tiles in
 * 0.3-0.6 s). */
export function standsBy(el: HTMLElement, by: boolean): void {
    toggleClass(el, 'by-standby', by);
}

/** Whether el stands by (standsBy) */
export function isStandingBy(el: HTMLElement): boolean {
    return (' ' + el.className + ' ').indexOf(' by-standby ') >= 0;
}

/** How far to scroll list (in a view this tall) to keep el centred, clamped at both ends (-1: not laid out yet) */
export function centred(list: HTMLElement, view: number, el: HTMLElement): number {
    return view ? centredAt(list.offsetHeight, view, el.offsetTop + el.offsetHeight / 2) : -1;
}

/** How far to scroll a list this tall (in a view this tall, not 0) to keep a row whose middle is there centred, clamped
 * at both ends (centred() and keepCentredIn() alike) */
function centredAt(height: number, view: number, middle: number): number {
    return Math.max(0, Math.min(height - view, middle - view / 2));
}

/** What keeping a list's rows centred needs (centred()), measured at once: the list's height, the view's, and each
 * row's middle (its top and half its height) */
export interface Centring {
    height: number;
    view: number;
    middles: number[];
}

/** Measures list and its rows (each its element) for centring them in a view this tall (one layout, all read
 * together; read again only when they may have changed: a step that centres from it reads none) */
export function measureCentring(list: HTMLElement, view: number, rows: ({ el: HTMLElement } | null)[]): Centring {
    var middles: number[] = [];
    for (var i = 0; i < rows.length; i++) {
        // (no row there, a list's heading: never centred)
        var el = rows[i] ? rows[i]!.el : null;
        middles.push(el ? el.offsetTop + el.offsetHeight / 2 : 0);
    }
    return { height: list.offsetHeight, view: view, middles: middles };
}

/** Scrolls a list to keep its row at centred, as centred() says, from its measure (measureCentring): no layout read
 * (not laid out when measured: left as it was); the offset it is scrolled by now (was: before) */
export function keepCentredIn(list: HTMLElement, c: Centring, at: number, was: number): number {
    var to = c.view ? centredAt(c.height, c.view, c.middles[at]) : -1;
    if (to < 0 || to === was) {
        return was;
    }
    translate(list, 0, -to);
    return to;
}

/** Move an element as a composited layer (no layout) */
export function translate(el: HTMLElement, x: number, y: number): void {
    el.style.webkitTransform = 'translate3d(' + x + 'px,' + y + 'px,0)';
}

/** Where el's transform has it drawn now, its transition running: its offset across (y: down) in layout units (none:
 * 0). A style read */
export function drawnAt(el: HTMLElement, y?: boolean): number {
    var m = /matrix(3d)?\(([^)]*)\)/.exec(getComputedStyle(el).webkitTransform || '');
    return m ? +m[2].split(',')[(m[1] ? 12 : 4) + (y ? 1 : 0)] || 0 : 0;
}

/** Set an image source only when it changed (a bd-fade image fades in again) */
export function setSrc(img: HTMLImageElement, src: string): void {
    if (!src) {
        img.style.visibility = 'hidden';
        return;
    }
    img.style.visibility = '';
    if (img.getAttribute('src') !== src) {
        toggleClass(img, 'bd-fade--in', false);
        img.src = src;
    }
}

/** A loaded picture this narrow is a stand-in: i.ytimg answers a size a video lacks with a 120x90 picture and a
 * 404, which this browser shows as loaded, without an error */
var STAND_IN_WIDTH = 120;
/** Pictures that came as stand-ins: their fallback is asked at once. Kept across starts (MISSING_KEY, the latest
 * MISSING_MAX), so each costs one failed request on this TV, not one each start (seen in the logs, 2026-11-17: the same
 * thumbnails' 404s after a relaunch); read the first time a picture is drawn, written once things rest after a new one */
var missing: { [src: string]: boolean } | null = null;
var missingOrder: string[] = [];
var MISSING_KEY = 'youtube.missingPictures';
var MISSING_MAX = 300;
var MISSING_SAVE_MS = 2000;
var missingTimer = 0;

/** The pictures known to come as stand-ins, read from where they are kept the first time */
function missingMap(): { [src: string]: boolean } {
    if (!missing) {
        missing = {};
        var kept = load<string[]>(MISSING_KEY);
        // (kept as saved: never more than MISSING_MAX)
        missingOrder = Array.isArray(kept) ? kept : [];
        for (var i = 0; i < missingOrder.length; i++) {
            missing[missingOrder[i]] = true;
        }
    }
    return missing;
}

/** Whether src is known to come as a stand-in */
function isMissing(src: string): boolean {
    return !!missingMap()[src];
}

/** src came as a stand-in: remembered, and kept once things rest */
function noteMissing(src: string): void {
    var map = missingMap();
    if (map[src]) {
        return;
    }
    map[src] = true;
    missingOrder.push(src);
    if (missingOrder.length > MISSING_MAX) {
        delete map[missingOrder.shift() as string];
    }
    clearTimeout(missingTimer);
    missingTimer = setTimeout(function () { save(MISSING_KEY, missingOrder); }, MISSING_SAVE_MS) as unknown as number;
}

/** Shows src in img, or fallback once src fails or comes as a stand-in (at once when it did before). Every picture
 * with a fallback goes through here; without one, src as it is. */
export function setPicture(img: HTMLImageElement, src: string, fallback?: string): void {
    var other = fallback && fallback !== src ? fallback : '';
    // (one hidden while it fell back before: seen again as this picture comes)
    if (img.style.opacity === '0') {
        img.style.opacity = '';
    }
    img.onerror = other ? function () { fallBack(img, src, other, false); } : null;
    img.onload = other ? function () {
        if (img.naturalWidth <= STAND_IN_WIDTH) {
            fallBack(img, src, other, true);
        } else if (img.style.opacity === '0') {
            img.style.opacity = '';
        }
    } : null;
    img.src = other && isMissing(src) ? other : src;
}

/** The first of srcs that loads as a real picture (one that fails or comes as a stand-in is remembered as setPicture
 * does, and the next tried; one known missing is skipped), given to got; none: got is not called. read: asked so that
 * the page may read its pixels (i.ytimg.com lets it) */
export function firstPicture(srcs: string[], got: (img: HTMLImageElement, src: string) => void, read?: boolean): void {
    var left = srcs.filter(function (src) { return !isMissing(src); });
    if (!left.length) {
        return;
    }
    var img = new Image();
    var src = left[0];
    var next = function (): void {
        firstPicture(left.slice(1), got, read);
    };
    if (read) {
        img.crossOrigin = 'anonymous';
    }
    // (a failure may pass: only a stand-in is remembered, as setPicture does)
    img.onerror = next;
    img.onload = function () {
        if (img.naturalWidth <= STAND_IN_WIDTH) {
            noteMissing(src);
            next();
        } else {
            got(img, src);
        }
    };
    img.src = src;
}

/** Puts other in img where src still shows; a stand-in is remembered (a failure may pass, so src is tried again) */
function fallBack(img: HTMLImageElement, src: string, other: string, standIn: boolean): void {
    if (img.getAttribute('src') === src) {
        if (standIn) {
            noteMissing(src);
        }
        // Hidden until the fallback loads (the stand-in, YouTube's grey "no picture", would show meanwhile): a tile's by its
        // fade, any other picture (the player's start picture: seen on the TV 2026-11-17) by its opacity
        toggleClass(img, 'bd-fade--in', false);
        img.style.opacity = '0';
        img.src = other;
    }
}

/** Remove the image sources under root to free their decoded bitmaps, which
 * are most of the app's memory (e.g. while a full-screen player covers it).
 * restoreImages puts them back. keep: images to leave as they are. */
export function releaseImages(root: HTMLElement, keep?: Element[]): void {
    var imgs = root.getElementsByTagName('img');
    for (var i = 0; i < imgs.length; i++) {
        var src = imgs[i].getAttribute('src');
        if (src && !(keep && keep.indexOf(imgs[i]) >= 0)) {
            imgs[i].setAttribute('data-src', src);
            imgs[i].removeAttribute('src');
        }
    }
}

export function restoreImages(root: HTMLElement): void {
    var imgs = root.querySelectorAll('img[data-src]');
    for (var i = 0; i < imgs.length; i++) {
        var img = imgs[i] as HTMLImageElement;
        if (!img.getAttribute('src')) {
            img.setAttribute('src', img.getAttribute('data-src') as string);
        }
        img.removeAttribute('data-src');
    }
}

/** fn each time a font's letters have come (the page's FontFaceSet: a font chosen in Settings loads as it is first
 * used); nothing where the engine has none */
export function onFontsLoaded(fn: () => void): void {
    if (typeof document === 'undefined') {
        return;
    }
    var fonts = (document as unknown as { fonts?: { addEventListener?: (type: string, f: () => void) => void } }).fonts;
    if (fonts && fonts.addEventListener) {
        fonts.addEventListener('loadingdone', fn);
    }
}

/** Run fn once the window has loaded (at once if it has). Requests made before
 * load delay it, and webOS shows an app only after load. */
export function whenLoaded(fn: () => void): void {
    if (document.readyState === 'complete') {
        fn();
    } else {
        window.addEventListener('load', function () { fn(); });
    }
}

/** While the page loads, a first read of the layout waits for its load this long at most (ms) */
var LOAD_LATEST_MS = 2000;

/** fn once: at the page's load, or LOAD_LATEST_MS from now where something keeps the load (a picture that does not
 * come); at once where the page has loaded. For what reads the layout as the app starts (main.ts whenScreenRests'
 * first look, the sidebar's first fit), and for what waits for the app to be shown after it (that look, and the rest
 * of the app's script: core/rest.ts). Until its load the page has not taken in what it was sent while its script
 * ran: a read of the layout right after the script has the engine lay the first screen out before the fonts' files
 * are in, and again once they are (the first layout 78-100 ms without them on the 2017 TV, 51 ms with them, then
 * 36 ms more for the second; lab/start_trace.mjs with STACKS, 2026-12-10). At the load it is laid out once, by the
 * engine itself, the fonts in */
export function atLoad(fn: () => void): void {
    var done = false;
    var timer = 0;
    var once = function (): void {
        if (!done) {
            done = true;
            // (the latest moment's timer, where the load came first: not left to run for nothing 2 s into the app)
            clearTimeout(timer);
            fn();
        }
    };
    whenLoaded(once);
    if (!done) {
        timer = setTimeout(once, LOAD_LATEST_MS) as unknown as number;
    }
}

/** An app out of sight is waited for this long at most (ms): atShown */
var UNSEEN_MS = 1500;

/** fn once: as the app comes into view, or UNSEEN_MS from now where it stays out of sight (started behind another
 * app); at once where it is in view. A webOS TV shows an app only ~0.13 s after its page's load (its own start
 * picture stands until then): what is drawn before that has not stood before anybody yet */
export function atShown(fn: () => void): void {
    if (!document.hidden) {
        fn();
        return;
    }
    var timer = 0;
    var once = function (): void {
        document.removeEventListener('visibilitychange', once);
        clearTimeout(timer);
        fn();
    };
    document.addEventListener('visibilitychange', once);
    timer = setTimeout(once, UNSEEN_MS) as unknown as number;
}

/** Images with the class bd-fade fade in once loaded instead of popping in.
 * One listener for the whole app: load does not bubble, but it passes the
 * document on the way down (capture), so no image needs its own handler. */
export function fadeInImages(): void {
    document.addEventListener('load', function (e) {
        var el = e.target as HTMLElement;
        if (el.tagName === 'IMG' && (' ' + el.className + ' ').indexOf(' bd-fade ') !== -1) {
            toggleClass(el, 'bd-fade--in', true);
        }
    }, true);
}

/** Layout is written in 1280x720 units; index.html zooms it to the viewport */
export var LAYOUT_WIDTH = 1280;
export var LAYOUT_HEIGHT = 720;

/** The Shorts video's corner radius (px): the page's hole for it (android/native.ts) and its glow beside it (player/shorts.ts) */
export var SHORTS_ROUND = 16;

/** A clip-path that shows all of a width by height box except the box l, t to r, b (a hole for the video), its corners
 * rounded by rad px (0: square). The rounding is points on the arc, 6 to a corner: no path() or shape() in old web views */
export function outsideBox(width: number, height: number, l: number, t: number, r: number, b: number, rad: number): string {
    var at = function (x: number, y: number): string {
        return Math.round(x * 10) / 10 + 'px ' + Math.round(y * 10) / 10 + 'px';
    };
    // (a corner's arc from its first edge's end to the next's start: cx, cy the centre, a0 the angle it starts at, turning
    // back 90 degrees: the screen's y runs down)
    var arc = function (cx: number, cy: number, a0: number): string[] {
        var out: string[] = [];
        for (var i = 0; i <= 6; i++) {
            var a = (a0 - i * 15) * Math.PI / 180;
            out.push(at(cx + rad * Math.cos(a), cy + rad * Math.sin(a)));
        }
        return out;
    };
    var hole = rad > 0 ?
        // (down the left edge, round the foot, up the right, round the top, back where it began)
        [at(l, t + rad)].concat(arc(l + rad, b - rad, 180), arc(r - rad, b - rad, 90), arc(r - rad, t + rad, 0), arc(l + rad, t + rad, -90)).concat([at(l, t + rad)]) :
        [at(l, t), at(l, b), at(r, b), at(r, t), at(l, t)];
    // (the outer rectangle reaches a few px past the box: with its edge on the element's, a GPU's mask lets a 1px line of the
    // element through along the edge)
    var o = 16;
    return 'polygon(evenodd, ' + at(-o, -o) + ', ' + at(width + o, -o) + ', ' + at(width + o, height + o) + ', ' + at(-o, height + o) + ', ' + at(-o, -o) + ', ' + hole.join(', ') + ')';
}

/** An element's box on screen, in the layout's units (left and top from the screen's) */
export interface Box {
    left: number;
    top: number;
    right: number;
    bottom: number;
    width: number;
    height: number;
}

/** Where el is on screen, in the layout's units (as its tiles' numbers and the styles' px; never
 * getBoundingClientRect itself: tests/youtube-layout-box.test.mjs). An engine from Chrome 128 on gives a zoomed
 * page's boxes in the window's units (the standard CSS zoom) and tells an element's zoom (currentCSSZoom); the
 * older ones give them in the layout's and tell none. Taken for the layout's there, a tile's preview stood 1.5 times
 * as far out and as large on a 4K TV with webOS 26 (issue 37), a press on the progress bar aimed beside the pointer
 * and the pictures in the screen's right and lower third counted as out of sight. The engine's own box where the
 * page is not zoomed, or the engine is an older one: nothing made */
export function layoutBox(el: Element | Range): Box {
    var box = el.getBoundingClientRect();
    // (a range's box in the units of the element it begins in)
    var zoom = ((el as Range).startContainer as { currentCSSZoom?: number } || el).currentCSSZoom;
    if (!zoom || zoom === 1) {
        return box;
    }
    return { left: box.left / zoom, top: box.top / zoom, right: box.right / zoom, bottom: box.bottom / zoom, width: box.width / zoom,
        height: box.height / zoom };
}

/** Images are requested at this factor so they stay sharp */
export function uiScale(): number {
    return Math.max(1, window.innerWidth / LAYOUT_WIDTH);
}

/** A pixel size from the 1280 layout, as the image size to request */
export function px(size: number): number {
    return Math.round(size * uiScale());
}

/** fn after the next frame is painted: what a key changed on screen shows before fn's work (a pipeline let go, a
 * start) holds the thread */
export function afterFrame(fn: () => void): void {
    requestAnimationFrame(function () { setTimeout(fn, 0); });
}
