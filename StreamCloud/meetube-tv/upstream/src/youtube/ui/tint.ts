// The colour of the focused video's picture, given to the page where the look follows the video (ui/theme.ts
// isTinting): the page, its bars and the focused card's fill take a dark shade of it as focus moves

import { firstPicture } from '../core/dom.js';
import { rgb } from './colours.js';
import { pixels } from './picture-light.js';
import { isTinting, setTint } from './theme.js';

/** Colours already found, by picture (a row of tiles is walked back and forth) */
var found: { [src: string]: string } = {};
var kept: string[] = [];
var KEPT = 60;
/** The picture wanted now: one that arrives after focus moved on is not shown */
var wanted = '';

/** The picture's own colour: its pixels averaged, the more colourful ones counting more (a grey picture gives a grey) */
function colourOf(img: HTMLImageElement): string {
    var d = pixels(img, 0, 0, img.naturalWidth, img.naturalHeight, 16, 9);
    if (!d) {
        return '';
    }
    var r = 0;
    var g = 0;
    var b = 0;
    var weight = 0;
    for (var i = 0; i + 3 < d.length; i += 4) {
        var hi = Math.max(d[i], d[i + 1], d[i + 2]);
        var lo = Math.min(d[i], d[i + 1], d[i + 2]);
        var w = 0.1 + (hi - lo) / 255;
        r += d[i] * w;
        g += d[i + 1] * w;
        b += d[i + 2] * w;
        weight += w;
    }
    return weight ? rgb(r / weight, g / weight, b / weight) : '';
}

/** Gives the page the colour of the picture src (a focused video's thumbnail); '' keeps the one it has */
export function followPicture(src: string): void {
    if (!src || !isTinting()) {
        return;
    }
    wanted = src;
    var known = found[src];
    if (known) {
        setTint(known);
        return;
    }
    firstPicture([src], function (img: HTMLImageElement) {
        var colour = colourOf(img);
        if (!colour) {
            return;
        }
        found[src] = colour;
        kept.push(src);
        if (kept.length > KEPT) {
            delete found[kept.shift() as string];
        }
        if (wanted === src) {
            setTint(colour);
        }
    }, true);
}
