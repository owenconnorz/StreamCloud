// Screen dimming (Settings › Screen off › Dim the screen): after the set minutes without a button press (or a touch of the
// pointer) while no picture runs, a black veil fades over the whole app, as dark as Settings says, and any press takes it
// away at once (and goes on to do what it does). It is for a TV left on a paused video or a page: OLED care, and a dark room.
// The video is the TV's own layer under the page, so the veil dims it as well. Styled by app.css (by-dim).

import { h } from '../core/dom.js';
import { prefs } from '../api/prefs.js';

/** How often the wait is checked */
var CHECK_MS = 5000;
/** Settings' preview: dark this long, then it wakes */
var PREVIEW_MS = 2500;

var veil: HTMLElement | null = null;
var dimmed = false;
var previewing = 0;
var last = Date.now();
var picture: () => boolean = function () { return false; };

function set(on: boolean, slow: boolean): void {
    if (!veil) {
        veil = h('div', 'by-dim');
        document.body.appendChild(veil);
    }
    dimmed = on;
    veil.className = 'by-dim' + (on ? slow ? ' by-dim--slow' : ' by-dim--quick' : '');
    veil.style.opacity = on ? String(prefs().dimLevel / 100) : '0';
}

/** A button or the pointer was used (the Android app's remote comes through main.ts: its keys are not the page's) */
export function touched(): void {
    last = Date.now();
    if (dimmed) {
        clearTimeout(previewing);
        previewing = 0;
        set(false, false);
    }
}

/** picture: true while a picture runs (it is not dimmed, as the screensaver keeps away; main.ts) */
export function initDim(running: () => boolean): void {
    picture = running;
    ['keydown', 'mousedown', 'mousemove', 'wheel', 'touchstart'].forEach(function (type) {
        window.addEventListener(type, touched, true);
    });
    document.addEventListener('visibilitychange', touched);
    setInterval(function () {
        if (previewing) {
            return;
        }
        var minutes = prefs().dimAfter;
        if (dimmed) {
            if (!minutes || picture()) {
                set(false, false);
            }
        } else if (minutes && !picture() && Date.now() - last >= minutes * 60000) {
            set(true, true);
        }
    }, CHECK_MS);
}

/** Shows the dimming (Settings: a choice made), for a moment */
export function dimShow(): void {
    clearTimeout(previewing);
    set(true, false);
    previewing = setTimeout(function () {
        previewing = 0;
        set(false, false);
    }, PREVIEW_MS) as unknown as number;
}
