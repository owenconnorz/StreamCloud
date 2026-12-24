// The clock's styles (Settings › Screens › Clock: api/prefs.ts CLOCK_STYLES): the screens' clock in the corner
// (views/rail.ts), the one over a video (player/own-player.ts) and the Text size page's model of it
// (views/text-size-page.ts) are each a Clock. A style's parts are built once, into the clock's own element (anew, the
// old ones gone, only where another style is asked for); the minute's tick (main.ts tickClock) then writes only what
// changed: a text, a class name or an inline transform, never a layout read, no timer of its own. Normal is the pill
// as it always was: its one element, its text written once a minute. Every size inside a clock is in em of its own
// font size (Text size › Clock), every colour the text's (currentColor) or its backing's (themes/youtube.css by-clock).
// In 12 hours (Settings › Screens › Time format: core/time.ts twelveHour) the hours are 1-12 (Segment's and Pixel's
// first digit blank before 10), AM or PM written small beside the digits (by-clock-half; Normal's in its text, where
// each language puts it); a clock whose format changed is built anew as for another style.

import { h, setClass, setText } from '../core/dom.js';
import { language } from '../core/i18n.js';
import { halfOfDay, hourText, pad2, timeOfDay, twelveHour } from '../core/time.js';

/** A style's parts as built: the minute's writes */
interface Face {
    set(hours: number, minutes: number): void;
}

/** A style's builder: its parts into the clock's element, in 12 hours where twelve */
type Builder = (root: HTMLElement, twelve: boolean) => Face;

/** The AM or PM written small beside a style's digits (in 12 hours; else none): its text written where it changed */
function half(root: HTMLElement, twelve: boolean): (hours: number) => void {
    if (!twelve) {
        return function () { /* in 24 hours: none */ };
    }
    var el = part(root, 'by-clock-half', 'span');
    var shown = '';
    return function (hours) {
        var text = halfOfDay(hours);
        if (text !== shown) {
            setText(el, shown = text);
        }
    };
}

/** A part of class cls in parent (a div, else tag) */
function part(parent: HTMLElement, cls: string, tag?: string): HTMLElement {
    return parent.appendChild(h(tag || 'div', cls)) as HTMLElement;
}

/** el turned by deg (an inline transform: its own layer's, no layout) */
function turn(el: HTMLElement, deg: number): void {
    el.style.webkitTransform = 'rotate(' + deg + 'deg)';
}

/** An angle as far on from at as needed to point at angle (0..360): forward only, so a hand's transition turns it on
 * through 12 at the hour and at midnight, never back (at < 0: none yet, angle itself) */
export function forward(at: number, angle: number): number {
    return at < 0 ? angle : at + ((angle - at) % 360 + 360) % 360;
}

/** Today's pill: the time as text in the clock's own element */
function normal(root: HTMLElement, twelve: boolean): Face {
    return { set: function (hours, minutes) { setText(root, timeOfDay(hours, minutes, twelve)); } };
}

/** The day as the Date clock writes it under the time: "Wed Dec 16" in English, else in the app's language ("śr., 16 gru").
 * One formatter, made once (making one costs ~10 ms: core/time.ts); none where the web view has none: English */
var dayFormat: { format(d: Date): string } | null | undefined;
function dayText(): string {
    var d = new Date();
    if (dayFormat === undefined) {
        var code = language();
        try {
            dayFormat = code === 'en' || typeof Intl === 'undefined' ? null :
                new Intl.DateTimeFormat(code === 'iw' ? 'he' : code, { weekday: 'short', month: 'short', day: 'numeric' });
        } catch (e) {
            dayFormat = null;
        }
    }
    return dayFormat ? dayFormat.format(d) : d.toDateString().slice(0, 10);
}

/** The time with the day under it ("Fri Dec 11"), as a rounded pill */
function date(root: HTMLElement, twelve: boolean): Face {
    var time = part(root, 'by-clock-time');
    var day = part(root, 'by-clock-date');
    return {
        set: function (hours, minutes) {
            setText(time, timeOfDay(hours, minutes, twelve));
            setText(day, dayText());
        }
    };
}

/** A small round face: four marks, the hours' and the minutes' hands turned by an inline transform, the hub */
function dial(root: HTMLElement): Face {
    part(root, 'by-clock-mark');
    for (var i = 1; i < 4; i++) {
        turn(part(root, 'by-clock-mark'), i * 90);
    }
    var hour = part(root, 'by-clock-hour');
    var minute = part(root, 'by-clock-minute');
    part(root, 'by-clock-hub');
    var hourAt = -1;
    var minuteAt = -1;
    return {
        set: function (hours, minutes) {
            var to = forward(minuteAt, minutes * 6);
            if (to !== minuteAt) {
                turn(minute, minuteAt = to);
            }
            to = forward(hourAt, hours % 12 * 30 + minutes / 2);
            if (to !== hourAt) {
                turn(hour, hourAt = to);
            }
        }
    };
}

/** Two split-flap cards, the hours and the minutes: a card whose number changes turns in once (its class swapped
 * between two of the same turn, which starts it again); not at the first time told */
function flip(root: HTMLElement, twelve: boolean): Face {
    var cards = [part(root, 'by-clock-card', 'span'), part(root, 'by-clock-card', 'span')];
    var setHalf = half(root, twelve);
    var shown = ['', ''];
    var turns = [0, 0];
    var put = function (i: number, text: string): void {
        if (text === shown[i]) {
            return;
        }
        var first = !shown[i];
        shown[i] = text;
        setText(cards[i], text);
        if (!first) {
            turns[i] = 1 - turns[i];
            setClass(cards[i], turns[i] ? 'by-clock-card by-clock-card--a' : 'by-clock-card by-clock-card--b');
        }
    };
    return {
        set: function (hours, minutes) {
            put(0, hourText(hours, twelve));
            put(1, pad2(minutes));
            setHalf(hours);
        }
    };
}

/** Four digits in a row placed at left (em), each drawn by its class (digit, its --n for the number, --off blank: the
 * hour's first before 10 in 12 hours): each digit that changed takes its number's class; AM or PM beside the row in
 * 12 hours (half, in the clock's element root) */
function digits(root: HTMLElement, row: HTMLElement, digit: string, left: string[], twelve: boolean): Face {
    var els: HTMLElement[] = [];
    var shown = ['', '', '', ''];
    for (var i = 0; i < 4; i++) {
        els[i] = part(row, digit);
        els[i].style.left = left[i];
    }
    var setHalf = half(root, twelve);
    return {
        set: function (hours, minutes) {
            var hour = twelve ? hours % 12 || 12 : hours;
            var n = [hour < 10 && twelve ? 'off' : String(Math.floor(hour / 10)), String(hour % 10), String(Math.floor(minutes / 10)), String(minutes % 10)];
            for (var j = 0; j < 4; j++) {
                if (n[j] !== shown[j]) {
                    shown[j] = n[j];
                    setClass(els[j], digit + ' ' + digit + '--' + n[j]);
                }
            }
            setHalf(hours);
        }
    };
}

/** Seven-segment digits, slanted: each one box whose two halves' borders are its segments (themes/youtube.css) */
function segment(root: HTMLElement, twelve: boolean): Face {
    var row = part(root, 'by-clock-row');
    var face = digits(root, row, 'by-clock-seg', ['0em', '.7em', '1.62em', '2.32em'], twelve);
    part(row, 'by-clock-colon');
    return face;
}

/** 3x5 dot-matrix digits: each one small box whose lit dots are its box-shadows, the unlit ones faint behind it */
function pixel(root: HTMLElement, twelve: boolean): Face {
    var row = part(root, 'by-clock-row');
    // (the digits' columns of dots: 0, 4, 10 and 14; the colon's 8)
    var left = ['-.2em', '.6em', '1.8em', '2.6em'];
    for (var i = 0; i < 4; i++) {
        part(row, 'by-clock-unlit').style.left = left[i];
    }
    var face = digits(root, row, 'by-clock-pix', left, twelve);
    part(row, 'by-clock-pix-colon').style.left = '1.4em';
    return face;
}

/** The time, and under it the day as a line (the night's ends dim, the day's middle brighter) with a mark at now: full
 * by day, a ring by night (from 18:00 to 06:00) */
function day(root: HTMLElement, twelve: boolean): Face {
    var time = part(root, 'by-clock-time');
    // (12 hours: the digits a text of their own, AM or PM small beside them as in the other styles)
    var digits = twelve ? part(time, 'by-clock-digits', 'span') : time;
    var setHalf = half(time, twelve);
    var line = part(root, 'by-clock-line');
    part(line, 'by-clock-night');
    part(line, 'by-clock-daylight');
    part(line, 'by-clock-night by-clock-night--late');
    var now = part(line, 'by-clock-now');
    var at = -1;
    var night = -1;
    var back = false;
    return {
        set: function (hours, minutes) {
            var minute = hours * 60 + minutes;
            if (minute === at) {
                return;
            }
            // (back at the day's start at midnight, or the device's clock set back: put there at once, not slid back
            // along the line; the next minute slides again)
            if (minute < at !== back) {
                back = minute < at;
                now.style.webkitTransition = back ? 'none' : '';
            }
            at = minute;
            setText(digits, hourText(hours, twelve) + ':' + pad2(minutes));
            setHalf(hours);
            now.style.webkitTransform = 'translateX(' + (minute / 1440 * 2.6).toFixed(3) + 'em)';
            var dark = minute < 360 || minute >= 1080 ? 1 : 0;
            if (dark !== night) {
                night = dark;
                setClass(now, dark ? 'by-clock-now by-clock-now--night' : 'by-clock-now');
            }
        }
    };
}

/** The style the clock over a video and the Text size page's model of the clock are drawn in, of the screens' clock's
 * (api/prefs.ts clock): the same, the normal one where that is off */
export function shownStyle(style: string): string {
    return style === 'off' ? 'normal' : style;
}

/** The styles' builders by name (api/prefs.ts CLOCK_STYLES) */
var FACES: { [style: string]: Builder } = { date: date, normal: normal, dial: dial, flip: flip, segment: segment, pixel: pixel, day: day };

/** A clock in its own element (el, of class base: by-clock, by-video-clock, by-sizes-clock-time), drawn in a style */
export class Clock {
    private style = '';
    private twelve = false;
    private face: Face | null = null;
    /** The class it gave its element (others given beside it kept: the screens' clock's by-clock--menus, views/rail.ts) */
    private cls: string;

    constructor(private el: HTMLElement, private base: string) {
        this.cls = base;
    }

    /** The time hours:minutes in style (not one of the styles: the normal one), its parts built first where it is
     * another than drawn so far or the time format changed (once: the minutes after write only what changed) */
    draw(style: string, hours: number, minutes: number): void {
        if (!FACES.hasOwnProperty(style)) {
            style = 'normal';
        }
        var twelve = twelveHour();
        if (style !== this.style || twelve !== this.twelve || !this.face) {
            this.style = style;
            this.twelve = twelve;
            var el = this.el;
            // (a page's element: its text and parts gone at the first; a test's has its text apart from its parts)
            el.textContent = '';
            while (el.firstChild) {
                el.removeChild(el.firstChild);
            }
            var now = el.className;
            var others = now.indexOf(this.cls) === 0 ? now.slice(this.cls.length) : '';
            this.cls = (style === 'normal' ? this.base : this.base + ' by-clock--' + style) + (twelve ? ' by-clock--twelve' : '');
            setClass(el, this.cls + others);
            this.face = FACES[style](el, twelve);
        }
        this.face.set(hours, minutes);
    }
}
