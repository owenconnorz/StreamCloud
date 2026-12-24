// Settings › Screens › Long titles (issue #31): a title too long for its tile shows whole on the tile the focus rests on.
// 'unfold': on as many lines as the room under the picture has, the lines under it that give way hidden meanwhile;
// 'scroll': it glides up by its lines to its end and back once. A title with no room for more lines glides in both: one
// kept to one line (no text under tiles, their title alone, a film's poster) to the left, one beside a small picture of a
// playlist's page up.
// All of it once the focus has rested (main.ts readyFocused): what it reads of the layout first, then the last tile's title
// put back and this one shown whole, laid out once. A key does nothing here, so its slide has the thread to itself. The
// glide is one small layer moved whole, its waits the stylesheet's (themes/youtube.css bd-tile-title-run), no timer (with
// Slide animations off too: gliding is what this setting is for). As the previews, it comes after a key: the tile a screen
// opens on has its dots until then.

import { afterFrame, h, layoutBox, setText, translate } from '../core/dom.js';
import { rightToLeft } from '../core/i18n.js';

/** How long the way there takes, by the pixel (ms): a line of 32 px in ~1.3 s, across at a reading pace */
var UP_PACE = 40;
var ACROSS_PACE = 14;
/** Fewer pixels over than this are a letter's tail, not a word or a line cut (px) */
var CUT_PX = 8;
/** An unfolded title's lines never closer than this much of their own: four lines fit where two and the two under them
 * stood */
var CLOSER = 27 / 32;
/** The title's class while its text glides (its box stays as high: a title of lines has its max-height) */
var RUNS = ' bd-tile-title--runs';

/** The title shown whole: its element in the tile, the text in it that glides (null: unfolded), whether that is on its
 * way back, and the lines hidden under it */
var run: { title: HTMLElement; text: HTMLElement | null; back: boolean; under: HTMLElement[] } | null = null;
/** The title the focus rested on last, cut or not, and by which setting */
var rested: HTMLElement | null = null;
var unfolding = false;

/** The focus rests on the tile with this title (null: none, or the setting off): shown whole if it is cut, the last one as
 * it was */
export function restTitle(title: HTMLElement | null, unfolds: boolean): void {
    rested = title;
    unfolding = unfolds;
    // (rested on again, by a key that led nowhere or there and back: unfolded it stands as it is; a glide begins anew, as
    // one whose title was hidden meanwhile has lost its way and its end, no text under the tiles)
    if (run && run.title === title) {
        if (!run.text) {
            return;
        }
        putBack();
    }
    var high = title ? title.clientHeight : 0;
    var up = title ? title.scrollHeight - high : 0;
    var across = title && up < CUT_PX ? title.scrollWidth - title.clientWidth : 0;
    if (!title || up < CUT_PX && across < CUT_PX) {
        putBack();
    } else if (!unfolds || across || !unfold(title, high / 2, up)) {
        across = across && rightToLeft() && runsOutLeft(title) ? -across : across;
        putBack();
        glide(title, up, across);
    }
}

/** On more lines, in the room down to its row's end (a line now: line px; up: what is cut); false: no room for one more */
function unfold(title: HTMLElement, line: number, up: number): boolean {
    var room = layoutBox(title.parentNode!.parentNode as HTMLElement).bottom - layoutBox(title).top;
    var lines = Math.round(up / line) + 2;
    var next = lineAfter(title);
    var under = next ? next.offsetHeight : 0;
    if (lines * line + under > room) {
        // (closer, as little as it takes, the line under them kept where it fits)
        var least = Math.floor(line * CLOSER);
        lines = Math.min(lines, Math.floor(room / least));
        line = Math.min(line, Math.floor((lines * least + under > room ? room : room - under) / lines));
    }
    if (lines < 3) {
        return false;
    }
    putBack();
    var hidden: HTMLElement[] = [];
    // (each line under it as high as the first)
    for (var left = room - lines * line; next; next = lineAfter(next)) {
        left -= under;
        if (left < 0) {
            next.style.visibility = 'hidden';
            hidden.push(next);
        }
    }
    fold(title, line + 'px', lines * line + 'px', String(lines));
    run = { title: title, text: null, back: false, under: hidden };
    return true;
}

/** The line of the tile's text after el (null: none; a chart's number, after them, is not one) */
function lineAfter(el: HTMLElement): HTMLElement | null {
    var next = el.nextSibling as HTMLElement | null;
    return next && next.className.indexOf('bd-tile-line') === 0 ? next : null;
}

/** The title's lines: how high each, all of them, and how many ('': the stylesheet's) */
function fold(title: HTMLElement, line: string, high: string, lines: string): void {
    title.style.lineHeight = line;
    title.style.maxHeight = high;
    (title.style as unknown as { webkitLineClamp: string }).webkitLineClamp = lines;
}

/** To its end and back: up by its lines, one of one line to the left (across under 0: to the right) */
function glide(title: HTMLElement, up: number, across: number): void {
    var text = h('div', 'bd-tile-title-run', title.textContent || '');
    title.textContent = '';
    title.className += RUNS;
    title.appendChild(text);
    run = { title: title, text: text, back: false, under: [] };
    text.addEventListener('webkitTransitionEnd', ended);
    // (after a frame at its start: else there is no way to go, it is drawn at its end at once)
    afterFrame(function () {
        text.style.webkitTransitionDuration = (across ? Math.abs(across) * ACROSS_PACE : up * UP_PACE) + 'ms';
        translate(text, -across, across ? 0 : -up);
    });
}

/** Whether a title of one line runs out of its box at the left: words from the right in an app in such a language, on
 * newer engines (Chrome 158); Chrome 38 (a 2017 TV) has them run out at the right as any others */
function runsOutLeft(title: HTMLElement): boolean {
    var range = document.createRange();
    range.selectNodeContents(title);
    return layoutBox(range).left < layoutBox(title).left - CUT_PX;
}

/** At its end: back; back again: the title as it was */
function ended(e: Event): void {
    // (one put back meanwhile)
    if (!run || !run.text || run.text !== e.target) {
        return;
    }
    if (run.back) {
        putBack();
        return;
    }
    run.back = true;
    run.text.className += ' bd-tile-title-run--back';
    translate(run.text, 0, 0);
}

/** Other words for a tile's title (DeArrow's; the same: nothing), shown whole where the focus rests on it */
export function setTitle(title: HTMLElement, words: string): void {
    if (title !== rested || title.textContent === words) {
        setText(title, words);
        return;
    }
    putBack();
    title.textContent = words;
    restTitle(title, unfolding);
}

/** The focus rests on no title any more (a video over the page) */
export function stopTitle(): void {
    rested = null;
    putBack();
}

/** The title shown whole as it was, at once (nothing to do where none is) */
function putBack(): void {
    if (!run) {
        return;
    }
    var title = run.title;
    var words = run.text;
    run.under.forEach(function (line) { line.style.visibility = ''; });
    run = null;
    if (!words) {
        fold(title, '', '', '');
        return;
    }
    title.className = title.className.replace(RUNS, '');
    // (its tile drawn anew meanwhile has its words already)
    if (words.parentNode === title) {
        title.textContent = words.textContent;
    }
}
