// The subtitles' colours (Settings › Language & subtitles › Subtitle colours, and the player's Subtitles › Colours):
// their text's, their background's and an outline's, each any colour and as see-through as wanted, picked on the
// colours' page (views/colour-page.ts) over a sample or the video's own subtitles.
// Each account's own (prefs captionText, captionBack, captionLine): '' the stylesheet's, white on black you can see
// 28 % through, no outline; else "<colour> <how see-through, 0 solid to 100>", the colour #rrggbb or 'highlight' (the
// highlight's, whatever it is then).
// Speed: with none of them chosen a video's start reads three settings and writes nothing. Chosen ones are written on
// the subtitles' element when a track is set (player/subtitles.ts), never at a line of them.

import { prefs } from '../api/prefs.js';
import { channelsOf, highlightNow } from './theme.js';

/** The subtitles' parts with a colour */
export type CaptionPart = 'captionText' | 'captionBack' | 'captionLine';

/** A part's colour (#rrggbb, or 'highlight') and how see-through it is (0 solid to 100 not there) */
interface CaptionPaint {
    color: string;
    clear: number;
}

/** What the stylesheet draws them with (themes/base.css .subtitle-text) */
var OWN: { [part: string]: CaptionPaint } = {
    captionText: { color: '#ffffff', clear: 0 }, captionBack: { color: '#000000', clear: 28 }, captionLine: { color: '#000000', clear: 100 }
};

/** The outline: copies of the letters this far to each side (px at 100 %), and its line round letters one sees through
 * (a copy behind them would show) */
var LINE_PX = 2;
var STROKE_PX = 1.6;

/** The part being tried, and its value */
var tried: { part: CaptionPart; value: string } | null = null;

/** A part's value: the one tried, else the one set ('' the stylesheet's) */
function valueOf(part: CaptionPart): string {
    return tried && tried.part === part ? tried.value : prefs()[part];
}

/** A value read ('' or not one: the stylesheet's own) */
function paint(part: CaptionPart, value: string): CaptionPaint {
    var m = /^(#[0-9a-f]{6}|highlight) (\d{1,3})$/.exec(value);
    return m ? { color: m[1], clear: Math.min(100, Number(m[2])) } : OWN[part];
}

/** A part as set */
export function captionPaint(part: CaptionPart): CaptionPaint {
    return paint(part, prefs()[part]);
}

/** A paint as its setting's value */
export function captionValue(color: string, clear: number): string {
    return color + ' ' + clear;
}

/** Part shown in value without setting it; null: as set again */
export function tryCaption(part: CaptionPart, value: string | null): void {
    if (value !== null) {
        tried = { part: part, value: value };
    } else if (tried && tried.part === part) {
        tried = null;
    }
}

/** What the subtitles are drawn with now, as one text ('' the stylesheet's own look) */
function captionLook(): string {
    var values = valueOf('captionText') + '|' + valueOf('captionBack') + '|' + valueOf('captionLine');
    return values === '||' ? '' : values.indexOf('highlight') < 0 ? values : values + '|' + highlightNow();
}

/** A colour of the subtitles' (or 'highlight') as #rrggbb */
export function captionColour(color: string): string {
    return color === 'highlight' ? highlightNow() : color;
}

/** A paint as CSS takes it (alpha: another than its own) */
function css(p: CaptionPaint, alpha?: number): string {
    return 'rgba(' + channelsOf(captionColour(p.color)) + ', ' + (alpha === undefined ? (100 - p.clear) / 100 : alpha) + ')';
}

/** The subtitles' element (or a sample's) in the colours shown now, a part with none of its own left to the stylesheet;
 * nothing written where it is drawn so already (was: what this returned for it last, '' at first) */
export function dressCaption(el: HTMLElement, was: string): string {
    var look = captionLook();
    if (look === was) {
        return look;
    }
    var text = paint('captionText', valueOf('captionText'));
    var line = paint('captionLine', valueOf('captionLine'));
    var back = valueOf('captionBack');
    el.style.color = valueOf('captionText') ? css(text) : '';
    el.style.background = back ? css(paint('captionBack', back)) : '';
    var shadows: string[] = [];
    if (line.clear < 100 && !text.clear) {
        // (the copies lie over one another, about three at a letter's edge: each as see-through as gives the one chosen there)
        var color = css(line, Math.round(1000 * (1 - Math.pow(line.clear / 100, 1 / 3))) / 1000);
        for (var i = 0; i < 8; i++) {
            shadows.push((LINE_PX * Math.cos(i * Math.PI / 4)).toFixed(1) + 'px ' + (LINE_PX * Math.sin(i * Math.PI / 4)).toFixed(1) + 'px 0 ' + color);
        }
    }
    el.style.textShadow = shadows.join(', ');
    el.style.webkitTextStroke = line.clear < 100 && text.clear ? STROKE_PX + 'px ' + css(line) : '';
    return look;
}
