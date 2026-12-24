// Opening Search lights the screen's edges in Siri's colours: a glow that turns once around the screen and fades, as
// MeeTube TV 1.x's SiriGlow did (app.css by-glow). Not on an engine without conic gradients (webOS's older ones)

import { h } from '../core/dom.js';

/** The glow's run (app.css by-glow: 1.4 s) and a little more, then it is taken away */
var GLOW_MS = 1500;
var shown: HTMLElement | null = null;

export function glow(): void {
    if (shown || !(window.CSS && CSS.supports && CSS.supports('background-image', 'conic-gradient(red, blue)'))) {
        return;
    }
    var el = shown = h('div', 'by-glow');
    el.appendChild(h('div', 'by-glow-turn'));
    document.body.appendChild(el);
    setTimeout(function () {
        document.body.removeChild(el);
        shown = null;
    }, GLOW_MS);
}
