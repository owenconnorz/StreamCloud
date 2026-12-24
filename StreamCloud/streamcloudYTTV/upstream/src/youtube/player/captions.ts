// YouTube subtitles shown as YouTube's players show them. Auto-generated
// cues (and their translations) hold two lines, the previous one above the
// current one, with a time before each word (<00:00:03.151>). Shown whole at
// the cue start, a line would appear up to 3 s before it is spoken, so words
// appear at their times. Uploaded subtitles have no word times and are shown
// as they are. Settings › Subtitle style: word by word, two lines at a time, or
// sentence by sentence (each sentence whole as its first word is said, of
// automatic and uploaded subtitles alike; not on live streams).
//
// Parsing runs on the main thread after playback starts. An hour of words
// (~8,000 cues, 370 KB) takes ~335 ms on the TV even in one pass, so it is
// read in slices with a pause between them, leaving room for appends and frames.
// The sentences take four times that work: the app's worker makes them
// (SentenceTrack; sentences.ts is the worker's, nothing here imports it).

import { getText } from '../core/http.js';
import { tr } from '../core/i18n.js';
import { cleanText, Cue, nextPiece, parseVtt, pieceAt, SubtitleTrack } from './subtitles.js';
import { Job, offThreadComing, offThreadJob } from '../api/off-thread.js';
import { prefs } from '../api/prefs.js';
import { note } from './play-log.js';

/** A word time in a cue's text (captured, so split keeps it) */
var WORD_TIME = /<((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})>/;
var TIMING = /^\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})/;
var TAGS = /<[^>]*>/g;
/** Delay before retrying subtitles that failed to load (once) */
var AGAIN_MS = 2000;
/** After YouTube refuses a translation (429, "automated queries"), translations are not requested for this long:
 * the block covers all of them for hours, and each request prolongs it */
var REFUSED_MS = 60 * 60 * 1000;
var refusedAt = 0;
/** Gaps between cues shorter than this keep the previous cue shown (YouTube's 10 ms cues between lines) */
var GAP_S = 0.1;
/** A piece shorter than this is left out, the text before standing until the next: YouTube's cue between two lines, the
 * upper one alone, which a change shown on time would flash between the two */
var SHORT_S = 0.02;
/** Lines parsed per slice (~25 ms on the TV) */
var SLICE_LINES = 600;
/** Two lines with a pause this long between them are not paired (the second would show long before it is said) */
var PAIR_GAP_S = 1;
/** Sentence by sentence: a sentence's most characters at a subtitle size of 100 % or less (Electric Eel's: about three
 * lines) */
var SENTENCE_CHARS = 120;
/** A part of a long file's sentences is asked for again only for a place this far from the one asked for last (s: not
 * at each time update while one is on its way) */
var ASK_APART_S = 5;

/** Subtitle style options (Settings and player): value, name and description */
export var CAPTION_STYLES = [
    { value: 'words', name: tr('Word by word'), note: tr('Each word comes as it is said, as on YouTube') },
    { value: 'lines', name: tr('Two lines at a time'), note: tr('Two lines show, then the next two take their place, as normal subtitles') },
    { value: 'sentences', name: tr('Sentence by sentence'), note: tr('Each whole sentence shows as its first word is said, until the next one starts') }
];

/** The text shown at a time (null: none); styled: in a Subtitle style; stop: stop parsing; nextAt: when the text
 * changes after a time (-1: not known, or never); source: the WebVTT it was made of (loadCaptions keeps it, for
 * restyledFrom); changed: set by who shows it, called when what it shows at a time became another by itself (sentences
 * made); sized: the subtitle size changed, the video at a time (sentences are as long as fit it) */
export interface Captions {
    textAt(t: number): string | null;
    styled?: boolean;
    stop?(): void;
    nextAt(t: number): number;
    source?: string;
    changed?: (() => void) | null;
    sized?(at: number): void;
}

/** A sentence's most characters at a subtitle size (percent): as many fewer above 100 % as the letters are larger, so
 * it stays about three lines. On the TV (2026-12-15) Electric Eel's 120 took 2-3 lines at 100 %, 4-5 at 150 % and 5-6
 * at 200 %, where the top one of wide letters left the screen */
export function sentenceChars(percent: number): number {
    return percent > 100 ? Math.round(SENTENCE_CHARS * 100 / percent) : SENTENCE_CHARS;
}

/** Whether subtitles shown as track are shown otherwise once the style is to instead of from: those in a style, and
 * any (uploaded ones too) to or from sentence by sentence */
export function restyles(track: Captions, from: string, to: string): boolean {
    return from !== to && (!!track.styled || from === 'sentences' || to === 'sentences');
}

/** track in style to, made again from the file it was made of, without asking YouTube for it again (null if its file
 * was not kept, or for a live stream, whose file grows: then it is loaded again). at: where the video plays (s;
 * captionsOf) */
export function restyledFrom(track: Captions, to: string, live?: boolean, at?: () => number): Captions | null {
    if (!track.source || live) {
        return null;
    }
    var again = captionsOf(track.source, to, false, at);
    again.source = track.source;
    return again;
}

/** Turns cues with word times into display cues: called per cue (times and raw text), then at the end */
interface Reader {
    cue(start: number, end: number, text: string, cues: Cue[]): void;
    end(cues: Cue[]): void;
}

/** Whether YouTube refused translations recently (the player then shows the source track instead) */
export function translationsRefused(): boolean {
    return Date.now() - refusedAt < REFUSED_MS;
}

/** Load the subtitles at url in the set style, if still() says they are still wanted (else null). Retries once on
 * failure; a translation (translated) is not asked for while YouTube refuses them, and a refusal rejects at once. A
 * live stream's (live) are not shown sentence by sentence (captionsOf). at: where the video plays (s; captionsOf) */
export function loadCaptions(url: string, still: () => boolean, translated: boolean, live?: boolean, at?: () => number): Promise<Captions | null> {
    if (translated && translationsRefused()) {
        return Promise.reject({ status: 429 });
    }
    return getText(url).then(null, function (e) {
        // Retry once: translated subtitles sometimes fail once and then load (the reason goes to the play log)
        note('subtitles failed', String(e && (e.message || e.status) || e));
        if (refusal(e, translated)) {
            throw e;
        }
        return new Promise<string>(function (resolve, reject) {
            setTimeout(function () {
                if (still()) {
                    getText(url).then(resolve, function (again) {
                        refusal(again, translated);
                        reject(again);
                    });
                } else {
                    resolve('');
                }
            }, AGAIN_MS);
        });
    }).then(function (vtt) {
        if (!still()) {
            return null;
        }
        var track = captionsOf(vtt, prefs().captionStyle, live, at);
        track.source = vtt;
        return track;
    });
}

/** Whether e is YouTube refusing a translation (429); if so, none is asked for REFUSED_MS (also after a retry) */
function refusal(e: any, translated: boolean): boolean {
    var refused = !!e && e.status === 429 && translated;
    if (refused) {
        refusedAt = Date.now();
    }
    return refused;
}

/** YouTube's WebVTT as a track: sentence by sentence ('sentences', with word times or without; as follows if there
 * are none or no worker to make them); else with word times, word by word ('words') or two lines at a time ('lines');
 * without word times, as it is. A live stream's (live) are never sentence by sentence: its file may hold only what
 * has been said so far, and Electric Eel shows a live stream's as they come too. at: where the video plays (s; not
 * given: not known), asked for a long file's first sentences only */
export function captionsOf(vtt: string, style: string, live?: boolean, at?: () => number): Captions {
    if (style === 'sentences' && !live) {
        return new SentenceTrack(vtt, at ? at() : NaN);
    }
    if (!WORD_TIME.test(vtt)) {
        return new SubtitleTrack(parseVtt(vtt));
    }
    return new SpeechTrack(vtt.split(/\r\n|\r|\n/), style === 'lines' ? new TwoLines() : new WordByWord());
}

/** Pass the cue whose timing line is lines[i] (if it is one) to reader; returns the index of the next line */
function readCue(lines: string[], i: number, reader: Reader, cues: Cue[]): number {
    var m = lines[i].indexOf('-->') >= 0 ? TIMING.exec(lines[i]) : null;
    i++;
    if (!m) {
        return i;
    }
    // Up to an empty line (a line of spaces is a blank "previous line", as in YouTube's first cue)
    var text: string[] = [];
    while (i < lines.length && lines[i] !== '' && lines[i].indexOf('-->') < 0) {
        text.push(lines[i++]);
    }
    reader.cue(seconds(m[1]), seconds(m[2]), text.join('\n'), cues);
    return i;
}

/** Entities or line breaks: a line that needs the full cleaning (one RegExp for all words: in ES5 a literal is a new
 * one each time) */
var NEEDS_CLEANING = /[&\n]/;

/** Word by word: one cue per word time with the words so far (the line above is cleaned once, the current line's
 * words as they come) */
class WordByWord implements Reader {
    cue(start: number, end: number, text: string, cues: Cue[]): void {
        // [text, time, text, time, text …]
        var parts = text.split(WORD_TIME);
        var head = parts[0];
        var nl = head.lastIndexOf('\n');
        var above = nl >= 0 ? cleanText(head.slice(0, nl)) : '';
        var line = head.slice(nl + 1).replace(TAGS, '');
        var from = start;
        for (var k = 1; k < parts.length; k += 2) {
            var at = Math.min(end, seconds(parts[k]));
            if (at > from) {
                add(cues, from, at, above, line);
                from = at;
            }
            line += parts[k + 1].replace(TAGS, '');
        }
        add(cues, from, end, above, line);
    }

    end(): void {
        return undefined;
    }
}

function add(cues: Cue[], start: number, end: number, above: string, line: string): void {
    // Entities or multiple lines need the full cleaning
    var said = NEEDS_CLEANING.test(line) ? cleanText(line) : line.trim();
    var text = above && said ? above + '\n' + said : above || said;
    if (end > start && text) {
        cues.push({ start: start, end: end, text: text });
    }
}

/** Two lines at a time: each cue's current line, whole, paired with the next one (from the first's start to the
 * second's end) unless a pause separates them */
class TwoLines implements Reader {
    /** A line waiting for its pair */
    private first: Cue | null = null;
    /** The last line taken and its end time */
    private said = '';
    private saidEnd = -1;

    cue(start: number, end: number, text: string, cues: Cue[]): void {
        var said = cleanText(text.slice(text.lastIndexOf('\n') + 1)) || cleanText(text).split('\n').pop() || '';
        // YouTube's short cue between two lines repeats the previous line: skip it (a later repeat is a new line)
        if (!said || said === this.said && start - this.saidEnd < GAP_S) {
            return;
        }
        this.said = said;
        this.saidEnd = end;
        var first = this.first;
        if (first && start - first.end < PAIR_GAP_S) {
            cues.push({ start: first.start, end: end, text: first.text + '\n' + said });
            this.first = null;
        } else {
            this.end(cues);
            this.first = { start: start, end: end, text: said };
        }
    }

    /** Flush an unpaired line (followed by a pause, or the last) */
    end(cues: Cue[]): void {
        if (this.first) {
            cues.push(this.first);
            this.first = null;
        }
    }
}

/** Auto-generated cues, built by reader as they are parsed (SLICE_LINES at a time) into pieces: piece k shows
 * texts[k] from starts[k] until starts[k + 1], nothing from end on (cues are in order, so one pass) */
class SpeechTrack implements Captions {
    styled = true;
    private starts: number[] = [];
    private texts: (string | null)[] = [];
    /** Piece of the previous lookup: playback asks for nearby times */
    private last = 0;
    /** End of the last cue added (-1: none yet); nothing shows after it (not parsed yet, or the end) */
    private end = -1;
    private stopped = false;

    constructor(lines: string[], private reader: Reader) {
        this.read(lines, 0);
    }

    textAt(t: number): string | null {
        var starts = this.starts;
        // (NaN before metadata)
        if (!starts.length || !(t >= starts[0]) || t >= this.end) {
            return null;
        }
        this.last = pieceAt(starts, this.last, t);
        return this.texts[this.last];
    }

    /** When the text shown changes next after t (seconds; -1: not known, or never), as SentenceTrack's: on the 2017 TV
     * (2026-12-20) a word came 105-160 ms late in the middle by the time updates alone, up to 365 */
    nextAt(t: number): number {
        return t < this.end ? nextPiece(this.starts, this.last, t, this.end) : -1;
    }

    /** Stop parsing (other subtitles, another style, or the player closed) */
    stop(): void {
        this.stopped = true;
    }

    /** Parse SLICE_LINES lines from at, the rest after a timeout */
    private read(lines: string[], at: number): void {
        if (this.stopped) {
            return;
        }
        var cues: Cue[] = [];
        var stop = Math.min(lines.length, at + SLICE_LINES);
        while (at < stop) {
            at = readCue(lines, at, this.reader, cues);
        }
        if (at >= lines.length) {
            this.reader.end(cues);
        }
        for (var i = 0; i < cues.length; i++) {
            this.add(cues[i]);
        }
        if (at < lines.length) {
            var self = this;
            setTimeout(function () { self.read(lines, at); }, 0);
        }
    }

    private add(c: Cue): void {
        // A cue overlapping the previous one starts at its end (YouTube's never overlap)
        var start = Math.max(c.start, this.end);
        if (c.end - start < SHORT_S) {
            return;
        }
        // Nothing shows in a gap
        if (this.end >= 0 && start > this.end + GAP_S) {
            this.lay(this.end, null);
        }
        this.lay(start, c.text);
        this.end = c.end;
    }

    /** Add a piece from start (the same text as the previous piece extends it) */
    private lay(start: number, text: string | null): void {
        var n = this.texts.length;
        if (n && this.texts[n - 1] === text) {
            return;
        }
        this.starts.push(start);
        this.texts.push(text);
    }
}

/** Sentence by sentence: the file's sentences, each whole from when its first word is said. The app's worker makes
 * them (off-thread.ts offThreadJob; parse-worker.ts, sentences.ts): of a long file first those around where the video
 * plays, here ~0.1 s after the file on the TV, then all of them, which take their place (a place outside the first is
 * asked for as the video comes there: aim). Nothing shows until the first are here. With no worker, a file without
 * sentences (no text, not WebVTT) or their making failed, it shows as word by word does instead ("shown as they come",
 * as Electric Eel does then) */
class SentenceTrack implements Captions {
    styled = true;
    changed: (() => void) | null = null;
    /** Seconds */
    private starts: number[] = [];
    private ends: number[] = [];
    private texts: string[] = [];
    /** What they are good for (s): nothing yet, a part's span, or all of it once the whole file is made */
    private from = 0;
    private to = 0;
    /** Sentence of the previous lookup: playback asks for nearby times */
    private last = 0;
    /** Their making under way (null: none, or done), the place it was last told (NaN: none), and the sentences' most
     * characters it makes them with */
    private job: Job | null = null;
    private aimed = NaN;
    private chars: number;
    /** The worker was not there yet when they were to be made (Android: its script still being read): asked again
     * at the next time looked up */
    private waits = false;
    private instead: Captions | null = null;
    private stopped = false;

    constructor(public source: string, at: number) {
        this.chars = sentenceChars(prefs().captionSize);
        this.make(at);
    }

    textAt(t: number): string | null {
        if (this.waits) {
            this.make(t);
        }
        if (this.instead) {
            return this.instead.textAt(t);
        }
        // (NaN before metadata)
        if (!(t >= this.from && t < this.to)) {
            this.aim(t);
            return null;
        }
        var starts = this.starts;
        if (!starts.length || t < starts[0]) {
            return null;
        }
        var k = this.last = pieceAt(starts, this.last, t);
        return t < this.ends[k] ? this.texts[k] : null;
    }

    /** When the text shown changes next after t (seconds; -1: not known, or never): the player shows it then, not at
     * the time update after (own-player.ts armSubtitle) */
    nextAt(t: number): number {
        if (this.instead) {
            return this.instead.nextAt(t);
        }
        var starts = this.starts;
        if (!starts.length || !(t >= this.from && t < this.to)) {
            return -1;
        }
        if (t < starts[0]) {
            return starts[0];
        }
        var k = pieceAt(starts, this.last, t);
        if (t < this.ends[k]) {
            return this.ends[k];
        }
        // (after a part's last: where the part ends, and what follows is to be here)
        return k + 1 < starts.length ? starts[k + 1] : this.to < Infinity ? this.to : -1;
    }

    /** The subtitle size changed: made again if its sentences are of another length (those here stay shown until the
     * first of the new are) */
    sized(at: number): void {
        var chars = sentenceChars(prefs().captionSize);
        if (chars !== this.chars && !this.instead && !this.stopped) {
            this.chars = chars;
            this.make(at);
        }
    }

    /** Stop making them (other subtitles, another style, or the player closed) */
    stop(): void {
        this.stopped = true;
        this.waits = false;
        this.changed = null;
        this.end();
        if (this.instead && this.instead.stop) {
            this.instead.stop();
        }
    }

    private end(): void {
        if (this.job) {
            this.job.stop();
            this.job = null;
        }
    }

    private make(at: number): void {
        var self = this;
        this.end();
        this.aimed = at;
        this.job = offThreadJob('sentences', this.source, { chars: this.chars, at: at }, function (m) { self.heard(m); },
            function () { self.fall(); });
        this.waits = !this.job && offThreadComing();
        if (!this.job && !this.waits) {
            this.fall();
        }
    }

    /** The worker's answer: sentences (a part's, or the whole file's with done), none with done (the file has none),
     * or neither (it is at work) */
    private heard(m: { made: { from: number; to: number; starts: number[]; ends: number[]; text: string } | null; done: boolean }): void {
        var made = m.made;
        if (m.done) {
            this.job = null;
        }
        if (!made) {
            if (m.done) {
                this.fall();
            }
            return;
        }
        this.starts = made.starts;
        this.ends = made.ends;
        this.texts = made.text.split('\n');
        this.from = made.from;
        this.to = made.to;
        this.last = 0;
        // (these took the place of those before: a place they are not good for is asked for anew, the last one too)
        this.aimed = NaN;
        if (this.changed) {
            this.changed();
        }
    }

    /** The video plays at a place the sentences here are not good for (a jump, a long file's whole not made yet): the
     * worker makes those around it first */
    private aim(t: number): void {
        if (this.job && t === t && !(Math.abs(t - this.aimed) < ASK_APART_S)) {
            this.aimed = t;
            this.job.tell({ aim: t });
        }
    }

    /** Shown as word by word does instead */
    private fall(): void {
        this.end();
        if (!this.stopped) {
            this.instead = captionsOf(this.source, 'words');
            if (this.changed) {
                this.changed();
            }
        }
    }
}

/** Seconds of "hh:mm:ss.mmm" or "mm:ss.mmm" (minutes from the digits and one parseFloat, as splitting each time
 * would dominate the parsing cost) */
function seconds(time: string): number {
    var at = time.lastIndexOf(':');
    var whole = 0;
    var n = 0;
    for (var i = 0; i < at; i++) {
        var c = time.charCodeAt(i);
        if (c === 58) {
            whole = (whole + n) * 60;
            n = 0;
        } else {
            n = n * 10 + c - 48;
        }
    }
    var sec = time.slice(at + 1);
    return (whole + n) * 60 + parseFloat(time.indexOf(',') < 0 ? sec : sec.replace(',', '.'));
}
