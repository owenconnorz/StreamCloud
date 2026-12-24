// Subtitles one sentence at a time (Settings › Subtitle style › Sentence by sentence): the sentences of a whole
// subtitle file, each shown whole from when its first word starts to be said until the next one starts, or a little
// after it is said when a pause follows.
//
// A port of Electric Eel's Sentences.java (common/src/main/java/com/liskovsoft/smartyoutubetv2/common/exoplayer/other/
// Sentences.java, https://github.com/cygnusx-1-org/electriceel, MIT License, Copyright (c) 2020-present yuliskov) and
// of what it reads the file through: Electric Eel's modified ExoPlayer 2.10 WebVTT decoder (WebvttDecoder,
// WebvttCueParser, WebvttSubtitle: a word's time kept from the <00:00:01.234> tags as WordTimeSpan, cues capped at
// 10 s, a copy of a cue drawn the same way shown once; ExoPlayer: Apache License 2.0, Copyright (C) 2016 The Android
// Open Source Project; both licences' texts in apps/youtube-client/ported/). Its rules and numbers are kept as they
// are there, the times in whole microseconds as there (Java's long, its integer divisions), so the same file gives the
// same sentences at the same times: checked against Electric Eel's own code run on the same files (2026-12-16: every
// text, start and end the same for three of YouTube's files and 20,000 made-up ones; what it made of 47 is kept in
// tests/fixtures/sentences-electric-eel.json). Where this differs from Electric Eel, it says so (marked "Not as in
// Electric Eel"). The largest difference is kept apart from the port, after it: what a job hands over is smoothed
// for the screen (shownOf: no sentence flashes by, none blinks away just before the next, and a line without word
// times does not stay through the pause its cue lasts into: SAID_CHAR_US), sentencesOf is not.
//
// The text is put back together first: YouTube's automatic captions show each line twice (as the bottom line, then as
// the top one above the next), and overlapping cues show together. The words of automatic captions carry their own
// times. Other subtitles only have the times of their lines, so a sentence that starts within a line starts as far
// into the line's time as it is into its text. Automatic captions without punctuation have no sentences to go by:
// they are cut at the pauses instead. A sentence too long to read at a glance is cut too, at a pause, a comma or near
// its middle.
//
// Made in the app's worker (parse-worker.ts; asked by captions.ts through api/off-thread.ts), off the page's thread, as
// Electric Eel makes them off its playback thread ("the playback thread would hold the video up for them"): on the
// 2017 TV an hour of automatic captions took 1.6-2.5 s of work on the page's thread (2026-12-15, in 20 ms slices: up to
// 0.9 s of frames lost, the page standing up to 0.38 s), four times what word by word takes. Nothing here may touch
// the page (window, document), and nothing of the page's is imported. A job (SentenceJob) first makes the part of a
// long file around where the video plays, which shows at once, then the whole file, which takes its place.

// ---- Electric Eel's numbers (Sentences.java)

/** About three lines at the default size (a line holds about 44 characters). Not as in Electric Eel: the caller may
 * ask for fewer (captions.ts sentenceChars: larger letters, so it stays about three lines) */
export var MAX_CHARS = 120;
/** The shortest part of a long sentence cut in two */
var MIN_PART_CHARS = 20;
/** Letters about twice as wide as Latin ones (Hangul, kana, Chinese characters, full-width forms): each counts as two
 * in a sentence's length. Not as in Electric Eel, which counts characters: 120 of these are six lines */
var WIDE = /[\u1100-\u115F\u2E80-\u303E\u3041-\u33FF\u3400-\u4DBF\u4E00-\u9FFF\uA000-\uA4CF\uAC00-\uD7A3\uF900-\uFAFF\uFE30-\uFE4F\uFF00-\uFF60\uFFE0-\uFFE6]/;
/** Between the starts of two words: the speaker paused in between */
var PAUSE_US = 1000000;
/** A sentence is not shown through this long a silence within it (e.g. music between its words), punctuated or not */
var SILENCE_US = 3000000;
/** A word ends where the next one starts. Before a pause that is seconds later */
var MAX_WORD_US = 1000000;
/** How long a sentence stays once it is said, unless the next one starts sooner */
var LINGER_US = 1500000;
/** Of a line still shown at the subtitle's last event, which has no end */
var LAST_LINE_US = 3000000;
/** Punctuated text has a sentence end at least every so many characters, on average */
var PUNCTUATED_CHARS = 300;
var ENDS = '.!?…';
/** These need no space after them */
var WIDE_ENDS = '。！？';
var CLOSERS = '"\'”’»)]」』';
var OPENERS = '"\'“‘«([「『';
var CLAUSE_ENDS = ',;:—–、，；：';
/** Followed by a name, so by a capital letter as a new sentence is */
var ABBREVIATIONS: { [word: string]: boolean } = {
    mr: true, mrs: true, ms: true, dr: true, prof: true, sr: true, jr: true, st: true, mt: true, vs: true, lt: true, col: true,
    gen: true, sgt: true, capt: true, rev: true, hon: true
};

// ---- Its WebVTT decoder's (ExoPlayer 2.10 as Electric Eel has it)

/** WebvttSubtitle: a cue lasts at most this long ("fix long lasting subs") */
var MAX_CUE_LENGTH_US = 10000000;
/** WebvttCueParser.CUE_HEADER_PATTERN */
var CUE_HEADER = /^(\S+)\s+-->\s+(\S+)(.*)?$/;
/** A word's time within a cue's text, <00:00:01.234> (WebvttCueParser's TIMESTAMP_TAG_PATTERN; also ',' and fewer
 * digits, as captions.ts reads them: not as in Electric Eel, which reads only YouTube's own form) */
var TIMESTAMP_TAG = /<((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})>/g;
/** Where a word's time stood in the text while it goes through fromHtml (a character of Unicode's private use: text to
 * it, as the escaped tag "&lt;00:00:01.234&gt;" is to Html.fromHtml in Electric Eel). The same character in the
 * subtitle's own text goes through as MARK_TEXT, so it stays text */
var MARK = '\uE000';
var MARK_TEXT = '&#57344;';
var CUE_SETTING = /(\S+?):(\S+)/g;

/** Characters of the whole text a turn reads when finding the sentences' ends and pauses (the clock is read every 16
 * turns: some 8,000 characters, a few milliseconds on a TV) */
var TURN_CHARS = 512;
/** Sentences a turn sets the end and text of */
var TURN_SENTENCES = 64;

/** A cue as the decoder leaves it: its time (end capped), its text with where its timed words start and when they are
 * said, and what tells a copy of it drawn the same way */
interface Cue {
    start: number;
    end: number;
    text: string;
    wordStarts: number[];
    wordTimes: number[];
    /** Neither line nor position set (WebvttCue.isNormalCue): such cues are joined into one, one under the other */
    normal: boolean;
    /** Its settings, text and styles: two cues with the same are drawn the same (WebvttSubtitle.isDrawnAs) */
    drawn: string;
}

/** What the subtitle shows between two of its events: its cues' text on one line, with the times of its words */
interface Shown {
    text: string;
    /** Where the words that have their own time start in the text, ascending, and those times */
    wordStarts: number[];
    wordTimes: number[];
    start: number;
    end: number;
}

/** A run of new text, said from start to end (moved on while the text is shown without anything new) */
interface Piece {
    text: string;
    wordStarts: number[];
    wordTimes: number[];
    start: number;
    end: number;
}

/** The sentences (times in microseconds): each from its start to its end, none at once. heldTo: until when each
 * stays on the screen where that is before its end (a line that outlasts its own words, SAID_CHAR_US; not Electric
 * Eel's, so beside its ends and not in them; none: the ends) */
export interface Timeline {
    starts: number[];
    ends: number[];
    texts: string[];
    heldTo?: number[];
}

/** Smoothed for the screen. Not as in Electric Eel, which shows every sentence for its own time and nothing between
 * two (on the TV, 2026-12-16, a talk of 101 minutes: 67 sentences of a word or two, "Yes.", "Look.", shown for under
 * 0.4 s, and 37 times nothing for under 0.4 s between two sentences: about one flicker a minute). A sentence that
 * would show for less than SHOWN_MIN_US is shown together with the one after it, from its own start, where that one
 * follows at once and both fit a sentence's most characters; and nothing shown for less than GAP_MIN_US between two
 * sentences is not shown: the earlier one stays until the next starts. On the same talk no sentence then shows
 * under 0.4 s and one under 0.7 s (a pause follows it), 140 of 1826 are joined */
var SHOWN_MIN_US = 700000;
var GAP_MIN_US = 400000;
/** How long a character of a line without word times takes to say at the most (wide ones twice; a line's first
 * MAX_WORD_US at least): such a line's cue tells how long it shows, not how long it is said, and YouTube lets one last
 * through the pause after it (a word alone in automatic captions, every line of captions that came without word
 * times). Not as in Electric Eel, where a sentence stays until its last line's cue ends (10 s at most) and 1.5 s
 * more: "No." 11.5 s through a silence (a viewer's report, pull request 35, 2026-12-16). 6 characters a second is
 * under half of how fast anyone talks (four real files, 2026-12-17: the sentences show at 15 to 17 characters a second
 * in the middle, a tenth of them under 9 to 10), so only a line that outlasts its own words ends sooner: of 205
 * sentences of written subtitles 3 (two of them "♪♪"), of 1216 of a talk's without word times 13 ("king of three oh
 * man" 4.7 s where it was 11.5), of 1826 of a talk's with them 2 */
var SAID_CHAR_US = 160000;
/** A file this short is made whole at once (characters: a minute or two of automatic captions, some 0.05 s of the
 * TV's worker, 2026-12-16: 2 to 5 ms a thousand characters); of a longer one the part around where the video plays is
 * made first */
var WHOLE_CHARS = 12000;
/** A part: the cues from PART_BEFORE_S and PART_EDGE_S before the place asked for (and PART_BACK_CUES cues more: after
 * a silence the first cue shows the line before it again, and only the cues before the silence tell it is not new) to
 * PART_AFTER_S after it (s). Of its sentences those are handed over that the whole file's will be too (Build.sure):
 * from a certain cut PART_BEFORE_S before the place at the earliest, and PART_EDGE_S after the part's first cue (what
 * the cues before it show is still there that long: a cue lasts MAX_CUE_LENGTH_US at most), to its last certain cut.
 * On the TV's worker 0.015 to 0.12 s (2026-12-16) */
var PART_BEFORE_S = 20;
var PART_AFTER_S = 60;
var PART_EDGE_S = 10;
var PART_BACK_CUES = 3;
/** A part whose sure sentences do not hold the place (speech without a certain cut for that long) is made again this
 * many times as far out on that side, PART_TRIES times in all; then the whole file tells, and no part is made any
 * more (its speech is like that) */
var PART_WIDER = 3;
var PART_TRIES = 3;
/** A place this near the one a part is being made for (s) waits for that part */
var PART_NEAR_S = 5;
/** Lines of text looked at, spread over the file, to tell a part what the whole file's text will be found to be
 * (likeOf); and a sentence's end as they are counted there (as splitAtEnds finds them, but for abbreviations and
 * initials; a line's last counts) */
var SAMPLE_LINES = 300;
/** Of a line looked at, no more than its first characters (subtitle lines are shorter; a file's one endless line of
 * full stops or "<" is not gone through from each of them) */
var SAMPLE_CHARS = 200;
var SAMPLE_END = /[\u3002\uFF01\uFF1F]+|[.!?\u2026]+["'\u201D\u2019\u00BB)\]\u300D\u300F]*(?= +[^a-z ]|$)/g;
/** A word's time tag (what comes after one tells whether it times anything: timedIn) */
var SAMPLE_TIME = /<(?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3}>/g;

/** What a whole file's text is, which its sentences go by: punctuated or not (Builder.punctuated), and with words'
 * times or not (Build.rolling) */
interface Like {
    punctuated: boolean;
    rolling: boolean;
}

/** What the whole file will be found to be, for a part made before it is read: a word's time anywhere in it, and
 * whether a sample of its lines has a sentence end every PUNCTUATED_CHARS characters. A part's own text does not tell:
 * a minute with a few words and no full stop is in a punctuated file as well, and is cut at shorter pauses in one
 * without. (A file punctuated so thinly that the sample and the whole text disagree has its part's sentences cut at
 * other pauses of 1 to 3 s than the whole's: they change once as the whole file's come) */
function likeOf(vtt: string, lines: string[], first: number): Like {
    var step = Math.max(1, Math.floor((lines.length - first) / SAMPLE_LINES));
    var chars = 0;
    var ends = 0;
    for (var i = first; i < lines.length; i += step) {
        // (a line of text among the next ones: not blank, no cue's times or number)
        var j = i;
        var stop = Math.min(lines.length, i + step);
        while (j < stop && (!lines[j] || lines[j].indexOf('-->') >= 0 || /^\d+$/.test(lines[j]))) {
            j++;
        }
        if (j >= stop) {
            continue;
        }
        var line = lines[j];
        var text = (line.length > SAMPLE_CHARS ? line.substring(0, SAMPLE_CHARS) : line).replace(/<[^>]*>/g, '');
        var found = text.match(SAMPLE_END);
        chars += text.length + 1;
        ends += found ? found.length : 0;
    }
    return { punctuated: ends * PUNCTUATED_CHARS >= chars, rolling: timedIn(vtt) };
}

/** Whether a word's time in the file times anything: a word comes after it, on its line or the cue's next (anything
 * but tags, spaces and tabs; one at a cue's end times nothing, cueText). Gone through by hand, each stretch of tags
 * once: one pattern for all of it (<time>(?:<[^>\n]*>|[ \t])*(?:(?:\r\n?|\n)(?:<[^>\n]*>|[ \t])*)?(?!<[^>\n]*>)\S)
 * reads a line of thousands of time tags and no word from each of them to its end, 47 s for two lines of 20,000 */
function timedIn(vtt: string): boolean {
    SAMPLE_TIME.lastIndex = 0;
    while (SAMPLE_TIME.exec(vtt)) {
        var rest = pastTags(vtt, SAMPLE_TIME.lastIndex);
        var i = rest;
        var c = vtt.charAt(i);
        if (c === '\r') {
            i = pastTags(vtt, vtt.charAt(i + 1) === '\n' ? i + 2 : i + 1);
        } else if (c === '\n') {
            i = pastTags(vtt, i + 1);
        }
        if (i < vtt.length && /\S/.test(vtt.charAt(i))) {
            SAMPLE_TIME.lastIndex = 0;
            return true;
        }
        // (the time tags up to there have the same after them: nothing)
        SAMPLE_TIME.lastIndex = rest;
    }
    return false;
}

/** Where in s the tags, spaces and tabs from i on end (a "<" with no ">" on its line is no tag) */
function pastTags(s: string, i: number): number {
    var n = s.length;
    for (;;) {
        var c = s.charAt(i);
        if (c === ' ' || c === '\t') {
            i++;
            continue;
        }
        if (c === '<') {
            var j = i + 1;
            var at = '';
            while (j < n && (at = s.charAt(j)) !== '>' && at !== '\n') {
                j++;
            }
            if (j < n && at === '>') {
                i = j + 1;
                continue;
            }
        }
        return i;
    }
}

/** What a job hands over: the sentences as they show (smoothed; starts and ends in seconds; text: one a line, none
 * holds a line break) of the whole file, or of a part of it shown until the whole is made, good from from to to (s) */
export interface Made {
    whole: boolean;
    from: number;
    to: number;
    starts: number[];
    ends: number[];
    text: string;
}

/** A file's sentences (sentencesOf, made with maxChars) as they show: smoothed for the screen (SHOWN_MIN_US), as a job
 * hands over a whole file's (tests, tools) */
export function shownOf(t: Timeline, maxChars?: number): Timeline {
    var shown = smoothed(t, 0, t.starts.length, maxChars || MAX_CHARS, true, true);
    return shown ? { starts: shown.starts, ends: shown.ends, texts: shown.texts } : { starts: [], ends: [], texts: [] };
}

/** The sentences of a WebVTT file at once (tests, tools), none longer than maxChars where it can be cut; null when it
 * has no text or is not WebVTT. As Electric Eel makes them: not smoothed (shownOf) */
export function sentencesOf(vtt: string, maxChars?: number): Timeline | null {
    var lines = linesOf(vtt);
    var first = afterHeader(lines);
    if (first < 0) {
        return null;
    }
    var b = new Build(lines, first, lines.length, maxChars || MAX_CHARS, null, stylesOf(lines, first));
    while (!b.step(Infinity)) {
        // (all of it)
    }
    return b.result;
}

function linesOf(vtt: string): string[] {
    return (vtt || '').split(/\r\n|\r|\n/);
}

/** WebvttDecoder.decode's start: the line after the header (-1: not WebVTT, by WebvttParserUtil's
 * validateWebvttHeaderLine: no subtitle) */
function afterHeader(lines: string[]): number {
    if (!lines.length || !/^\uFEFF?WEBVTT(?:[ \t].*)?$/.test(lines[0])) {
        return -1;
    }
    // readHeader: the rest of the header, but for the styles YouTube writes into it
    var i = 1;
    while (i < lines.length && lines[i] !== '') {
        i++;
    }
    return i;
}

/** The line among lines from..to of the first cue that starts at timeUs or later (to: none), cues being in order of
 * their times: by halves (in a file that is out of order, some cue's: a part made from there shows only until the
 * whole file is made) */
function cueLineAt(lines: string[], from: number, to: number, timeUs: number): number {
    var lo = from;
    var hi = to;
    while (lo < hi) {
        var mid = (lo + hi) >> 1;
        var j = cueLine(lines, mid, hi);
        if (j >= hi) {
            hi = mid;
            continue;
        }
        var m = CUE_HEADER.exec(lines[j]);
        var start = m ? timestampUs(m[1]) : NaN;
        if (start >= timeUs) {
            hi = mid;
        } else {
            // (a line with an arrow that is no timing: as a cue before the time)
            lo = j + 1;
        }
    }
    return cueLine(lines, lo, to);
}

/** The first line at or after i with a cue's arrow (to: none) */
function cueLine(lines: string[], i: number, to: number): number {
    while (i < to && lines[i].indexOf('-->') < 0) {
        i++;
    }
    return i;
}

/** The sentences of a file made in steps (the worker's, parse-worker.ts: between two of them its other messages get
 * their turn): of a long file first those around the place the video plays at (aim: another place, a jump), handed
 * over as a part; then the whole file's. done once those were handed over, or the file has none (none) */
export class SentenceJob {
    done = false;
    none = false;
    private lines: string[];
    /** The first line after the header */
    private first: number;
    private whole: Build | null = null;
    /** A part under way: the place it is for (s), how far its cues reach before and after it (s), which try it is,
     * the time its sure sentences start at at the earliest (us; -Infinity: its cues are the file's first), and the
     * time the cues after its last start at at the earliest (us; Infinity: its cues are the file's last) */
    private part: Build | null = null;
    private partAt = 0;
    private before = 0;
    private after = 0;
    private tries = 0;
    private headUs = 0;
    private tailUs = 0;
    /** What the part handed over last is good for (s; none yet: nothing) */
    private from = 0;
    private to = 0;
    /** A place to make a part for (s; NaN: none), whether parts are made (a long file, until one could not be), and
     * what they take the whole file's text to be (likeOf) */
    private wanted = NaN;
    private parts: boolean;
    /** Whether the file has styles (stylesOf) */
    private styles = false;
    private like: Like | null = null;

    /** at: where the video plays (s; NaN: not known, no part until aim tells) */
    constructor(vtt: string, private maxChars: number, at: number) {
        this.lines = linesOf(vtt);
        this.first = afterHeader(this.lines);
        this.parts = vtt.length > WHOLE_CHARS;
        if (this.first < 0) {
            this.lines = [];
            this.done = this.none = true;
            return;
        }
        this.styles = stylesOf(this.lines, this.first);
        this.whole = new Build(this.lines, this.first, this.lines.length, maxChars, null, this.styles);
        if (this.parts) {
            this.like = likeOf(vtt, this.lines, this.first);
        }
        this.aim(at);
    }

    /** The video plays at another place (s): a part for it comes first, unless the last one holds it or the file is
     * short (its whole is as soon made) */
    aim(at: number): void {
        if (this.parts) {
            this.wanted = at;
        }
    }

    /** Works until the deadline (Date.now()); what there is to hand over by then (null: nothing yet) */
    step(deadline: number): Made | null {
        if (this.done) {
            return null;
        }
        var at = this.wanted;
        this.wanted = NaN;
        if (at === at && this.parts && !(at >= this.from && at < this.to) &&
            !(this.part && Math.abs(at - this.partAt) < PART_NEAR_S)) {
            this.partAt = at;
            this.before = PART_BEFORE_S;
            this.after = PART_AFTER_S;
            this.tries = 1;
            this.startPart();
        }
        while (this.part) {
            if (!this.part.step(deadline)) {
                return null;
            }
            var handed = this.partMade(this.part);
            if (handed) {
                return handed;
            }
        }
        if (!this.whole!.step(deadline)) {
            return null;
        }
        var result = this.whole!.result;
        this.whole = null;
        this.lines = [];
        this.done = true;
        this.none = !result;
        return result ? made(smoothed(result, 0, result.starts.length, this.maxChars, true, true), true) : null;
    }

    /** A part's making started: the cues around the place, as far out as this try reaches */
    private startPart(): void {
        var lines = this.lines;
        var at = this.partAt;
        var from = cueLineAt(lines, this.first, lines.length, (at - this.before - PART_EDGE_S) * 1e6);
        var to = cueLineAt(lines, from, lines.length, (at + this.after) * 1e6);
        this.part = null;
        if (to <= from) {
            return;
        }
        for (var back = PART_BACK_CUES, i = from - 1; back > 0 && i > this.first; i--) {
            if (lines[i].indexOf('-->') >= 0) {
                from = i;
                back--;
            }
        }
        var header = CUE_HEADER.exec(lines[from]);
        var startUs = header ? timestampUs(header[1]) : NaN;
        this.headUs = from <= cueLine(lines, this.first, lines.length) ? -Infinity :
            Math.max((at - this.before) * 1e6, startUs === startUs ? startUs + PART_EDGE_S * 1e6 : 0);
        this.tailUs = to >= lines.length ? Infinity : (at + this.after) * 1e6;
        // (from and to are lines with a cue's times: a cue's number, the line before, is a line without times where
        // the part ends, passed over)
        this.part = new Build(lines, from, to, this.maxChars, this.like, this.styles);
    }

    /** A part is made: its sure sentences handed over if they hold the place; else made again further out on the side
     * that lacks a certain cut (this.part set), or parts given up */
    private partMade(part: Build): Made | null {
        this.part = null;
        var result = part.result;
        // (no text around there: the whole file tells)
        if (!result) {
            return null;
        }
        var toEnd = this.tailUs === Infinity;
        var sure = part.sure(this.headUs, this.tailUs);
        var first = sure[0];
        var stop = sure[1];
        var from = first > 0 || this.headUs !== -Infinity ? (first < result.starts.length ? result.starts[first] / 1e6 : Infinity) : -Infinity;
        var to = stop < result.starts.length ? result.starts[stop] / 1e6 : toEnd ? Infinity : -Infinity;
        var at = this.partAt;
        var some = first < stop;
        // (as they show: those of the sure ones that are certain to show the same once the whole file is made)
        var shown: Smoothed | null = null;
        if (some && to !== -Infinity) {
            shown = smoothed(result, first, stop, this.maxChars, from === -Infinity, to === Infinity);
            if (shown) {
                from = shown.from / 1e6;
                to = shown.to / 1e6;
            } else {
                some = false;
            }
        }
        if (shown && at >= from && at < to) {
            this.from = from;
            this.to = to;
            return made(shown, false);
        }
        // (no sure sentence at all: no certain cut on either side; a side that is the file's own edge has nothing
        // further out)
        var early = !(some && at >= from) && this.headUs !== -Infinity;
        var late = !(some && at < to) && !toEnd;
        if (this.tries >= PART_TRIES || !early && !late) {
            this.parts = false;
            return null;
        }
        this.tries++;
        if (early) {
            this.before *= PART_WIDER;
        }
        if (late) {
            this.after *= PART_WIDER;
        }
        this.startPart();
        return null;
    }
}

/** Sentences as they show (us), and what they are good for (us; -Infinity, Infinity: from the file's start, to its
 * end) */
interface Smoothed {
    from: number;
    to: number;
    starts: number[];
    ends: number[];
    texts: string[];
}

/** Sentences as they show, as they are handed over */
function made(shown: Smoothed | null, whole: boolean): Made | null {
    if (!shown) {
        return null;
    }
    var starts: number[] = [];
    var ends: number[] = [];
    for (var i = 0; i < shown.starts.length; i++) {
        starts.push(shown.starts[i] / 1e6);
        ends.push(shown.ends[i] / 1e6);
    }
    return { whole: whole, from: shown.from / 1e6, to: shown.to / 1e6, starts: starts, ends: ends, text: shown.texts.join('\n') };
}

/** When sentence i of t stops showing: at the next one's start where less than GAP_MIN_US would show nothing between
 * them, else at its own end, or where a line that outlasts its own words is taken to be said (heldTo) */
function shownEnd(t: Timeline, i: number): number {
    var end = t.heldTo ? t.heldTo[i] : t.ends[i];
    if (i + 1 < t.starts.length) {
        var gap = t.starts[i + 1] - end;
        if (gap > 0 && gap < GAP_MIN_US) {
            return t.starts[i + 1];
        }
    }
    return end;
}

/** How long a text is as it shows: its characters, the wide ones twice */
function shownChars(text: string): number {
    var n = text.length;
    if (WIDE.test(text)) {
        for (var c = 0; c < text.length; c++) {
            if (WIDE.test(text.charAt(c))) {
                n++;
            }
        }
    }
    return n;
}

/** Whether sentence i of t is the last of what it shows with, whichever short ones before it show with it: it shows
 * long enough by itself, or the next one does not follow it at once */
function closes(t: Timeline, i: number): boolean {
    var end = shownEnd(t, i);
    return end - t.starts[i] >= SHOWN_MIN_US || i + 1 >= t.starts.length || t.starts[i + 1] !== end;
}

/** The sentences first to stop of t as they show (SHOWN_MIN_US; none: null), none longer than maxChars by the joining.
 * head, tail: first is the file's first sentence, the one before stop its last. Otherwise they are a part's sure
 * ones, and only those are given that show the same in the whole file: a sentence takes in the short ones before it,
 * so the first given is the one after the first sure sentence that closes what it shows with (closes: nothing after
 * it depends on what came before it; good from where that one stops showing), and a short last one that the sentence
 * after the part would be joined to is left out. The start of the sentence at stop is taken as certain (a part's
 * last certain cut) */
function smoothed(t: Timeline, first: number, stop: number, maxChars: number, head: boolean, tail: boolean): Smoothed | null {
    var n = t.starts.length;
    var i = first;
    var from = -Infinity;
    if (!head) {
        while (i < stop && !closes(t, i)) {
            i++;
        }
        if (i >= stop) {
            return null;
        }
        from = shownEnd(t, i);
        i++;
    }
    if (i >= stop) {
        return null;
    }
    var shown: Smoothed = { from: from, to: tail ? Infinity : t.starts[stop], starts: [], ends: [], texts: [] };
    while (i < stop) {
        var start = t.starts[i];
        var end = shownEnd(t, i);
        var text = t.texts[i];
        var chars = -1;
        // (shown too short: together with the one that follows it at once, and so on)
        while (end - start < SHOWN_MIN_US && i + 1 < n && t.starts[i + 1] === end) {
            if (i + 1 >= stop) {
                // (what follows is not this part's to tell: this one is the whole file's to show)
                shown.to = start;
                return shown.starts.length ? shown : null;
            }
            var next = t.texts[i + 1];
            if (chars < 0) {
                chars = shownChars(text);
            }
            var more = shownChars(next);
            if (chars + 1 + more > maxChars) {
                break;
            }
            text += (WIDE_ENDS.indexOf(text.charAt(text.length - 1)) >= 0 ? '' : ' ') + next;
            chars += 1 + more;
            i++;
            end = shownEnd(t, i);
        }
        shown.starts.push(start);
        shown.ends.push(end);
        shown.texts.push(text);
        i++;
    }
    return shown;
}

/** The work, in steps: read the cues (of lines at to stop), what shows at each event, the text as said (pieces), its
 * sentence ends, the cuts at pauses and of long sentences, the sentences' times */
class Build {
    result: Timeline | null = null;
    private stage = 1;
    private cues: Cue[] = [];
    private times: number[] = [];
    /** Cue indices by start (then file order), the next to come in, and those shown at the event (file order) */
    private byStart: number[] = [];
    private nextCue = 0;
    private active: number[] = [];
    private shown: Shown[] = [];
    /** Automatic captions: their lines roll on across a long pause too */
    private rolling = false;
    private pieces: Piece[] = [];
    private previous = '';
    private previousNew = '';
    private builder: Builder | null = null;
    private ranges: number[][] = [];
    private parts: number[][] = [];
    private sentences: number[][] = [];
    /** The part (of parts) each sentence starts with */
    private firstParts: number[] = [];
    private startsUs: number[] = [];
    private endsUs: number[] = [];
    private heldTo: number[] = [];
    private texts: string[] = [];

    /** lines from at (the line after the header, or a cue's first) to stop, sentences cut at maxChars. like: of a part
     * of a file, what the whole file's text is (null: the lines are the whole file, their own text tells); styles:
     * whether the file has styles (stylesOf) */
    constructor(private lines: string[], private at: number, private stop: number, private maxChars: number,
        private like: Like | null, private styles: boolean) {
        this.rolling = !!like && like.rolling;
    }

    /** Works until the deadline (Date.now()); true once done (result set) */
    step(deadline: number): boolean {
        var n = 0;
        while (this.stage < 9) {
            // (the clock read every 16 turns: each turn is short)
            if ((++n & 15) === 0 && Date.now() >= deadline) {
                return false;
            }
            this.turn();
        }
        return true;
    }

    private turn(): void {
        switch (this.stage) {
        case 1:
            this.readCue();
            break;
        case 2:
            this.events();
            break;
        case 3:
            this.readShown();
            break;
        case 4:
            this.toPieces();
            break;
        case 5:
            this.startBuilding();
            break;
        case 6:
            this.cutAtPauses();
            break;
        case 7:
            this.join();
            break;
        default:
            this.finish();
        }
    }

    // ---- WebvttDecoder.decode: after the header (afterHeader), STYLE blocks, NOTE comments and cues

    /** One event (getNextEvent: STYLE, NOTE or a cue) */
    private readCue(): void {
        var lines = this.lines;
        var stop = this.stop;
        var i = this.at;
        if (i >= stop) {
            this.lines = [];
            this.stage = 2;
            return;
        }
        var line = lines[i];
        if (line === 'STYLE') {
            // (WebvttCssParser.parseBlock: its rules run to a blank line)
            i++;
            while (i < stop && lines[i] !== '') {
                i++;
            }
            this.at = i;
            return;
        }
        if (line.indexOf('NOTE') === 0) {
            // skipComment: to the blank line, which it reads too
            while (i < stop && lines[i++] !== '') {
                // (skipped)
            }
            this.at = i;
            return;
        }
        // WebvttCueParser.parseCue: the timing in the first line, or in the second after an id
        var m = CUE_HEADER.exec(lines[i++]);
        if (!m) {
            if (i >= stop) {
                this.at = i;
                return;
            }
            m = CUE_HEADER.exec(lines[i++]);
            if (!m) {
                this.at = i;
                return;
            }
        }
        var start = timestampUs(m[1]);
        var end = timestampUs(m[2]);
        // ("Skipping cue with bad header": its text lines are read as events then, as there)
        if (!(start === start && end === end)) {
            this.at = i;
            return;
        }
        // The text to a blank line, each line trimmed (a blank first line, as YouTube's " ", adds nothing)
        var markup = '';
        while (i < stop && lines[i] !== '') {
            if (markup.length) {
                markup += '\n';
            }
            markup += trim(lines[i++]);
        }
        // (and the blank line)
        this.at = i + 1;
        this.cues.push(cueOf(start, end, m[3] || '', markup, this.styles));
    }

    // ---- Sentences.readShown: what the subtitle shows at each of its events

    private events(): void {
        var cues = this.cues;
        // The starts and the ends, each in order (as a file has them, mostly: sorted only if not), merged
        var starts: number[] = [];
        var ends: number[] = [];
        var startsSorted = true;
        var endsSorted = true;
        for (var i = 0; i < cues.length; i++) {
            startsSorted = startsSorted && (!i || cues[i].start >= cues[i - 1].start);
            endsSorted = endsSorted && (!i || cues[i].end >= cues[i - 1].end);
            starts.push(cues[i].start);
            ends.push(cues[i].end);
        }
        var numeric = function (a: number, b: number): number { return a - b; };
        if (!startsSorted) {
            starts.sort(numeric);
        }
        if (!endsSorted) {
            ends.sort(numeric);
        }
        // (a cue's end is often the next one's start)
        var distinct: number[] = [];
        var s = 0;
        var e = 0;
        while (s < starts.length || e < ends.length) {
            var time = e >= ends.length || s < starts.length && starts[s] <= ends[e] ? starts[s++] : ends[e++];
            if (!distinct.length || time > distinct[distinct.length - 1]) {
                distinct.push(time);
            }
        }
        this.times = distinct;
        this.byStart = byStart(cues);
        this.at = 0;
        this.stage = 3;
    }

    /** The cues at the next event time (WebvttSubtitle.getCues) as what is shown (Sentences.read) */
    private readShown(): void {
        var times = this.times;
        var i = this.at;
        if (i >= times.length) {
            this.cues = [];
            this.byStart = [];
            this.active = [];
            this.at = 0;
            this.stage = 4;
            return;
        }
        var t = times[i];
        var end = i + 1 < times.length ? times[i + 1] : t + LAST_LINE_US;
        var cues = this.cues;
        // Cues from start <= t until their (capped) end, in file order
        var still: number[] = [];
        for (var a = 0; a < this.active.length; a++) {
            if (cues[this.active[a]].end > t) {
                still.push(this.active[a]);
            }
        }
        while (this.nextCue < this.byStart.length && cues[this.byStart[this.nextCue]].start <= t) {
            var c = this.byStart[this.nextCue++];
            if (cues[c].end > t) {
                insertSorted(still, c);
            }
        }
        this.active = still;
        var shown = read(cuesAt(cues, still), t, end);
        if (shown.wordStarts.length) {
            this.rolling = true;
        }
        this.shown.push(shown);
        this.at = i + 1;
    }

    // ---- Sentences.toPieces: the text as said, each part once

    private toPieces(): void {
        var list = this.shown;
        var i = this.at;
        if (i >= list.length) {
            this.shown = [];
            this.stage = this.pieces.length ? 5 : 9;
            return;
        }
        this.at = i + 1;
        var shown = list[i];
        if (!shown.text) {
            if (!this.rolling) {
                // E.g. the same line said again after a while
                this.previous = '';
                this.previousNew = '';
            }
            return;
        }
        var start = newTextStart(shown.text, this.previous, this.previousNew);
        this.previous = shown.text;
        if (start >= shown.text.length) {
            var pieces = this.pieces;
            if (pieces.length) {
                // Still shown, so still said
                var last = pieces[pieces.length - 1];
                last.end = Math.max(last.end, shown.end);
            }
            return;
        }
        var piece = toPiece(shown, start);
        this.previousNew = piece.text;
        this.pieces.push(piece);
    }

    // ---- Sentences.Builder.build

    /** The text put together, then its sentences' ends found, TURN_CHARS characters a turn */
    private startBuilding(): void {
        if (!this.builder) {
            this.builder = new Builder(this.pieces, this.maxChars);
            return;
        }
        var b = this.builder;
        if (!b.splitAtEnds(this.ranges, TURN_CHARS)) {
            return;
        }
        b.punctuated = this.like ? this.like.punctuated : b.ends * PUNCTUATED_CHARS >= b.text.length;
        this.at = 0;
        this.stage = 6;
    }

    /** Each range cut at its pauses, TURN_CHARS characters a turn */
    private cutAtPauses(): void {
        var i = this.at;
        if (i >= this.ranges.length) {
            this.at = 0;
            this.stage = 7;
            return;
        }
        var b = this.builder!;
        if (b.cutAtPauses(this.ranges[i][0], this.ranges[i][1], b.punctuated ? SILENCE_US : PAUSE_US, this.parts, TURN_CHARS)) {
            this.at = i + 1;
        }
    }

    /** Said at once with the one before (the same word's time): shown with it */
    private join(): void {
        var i = this.at;
        if (i >= this.parts.length) {
            this.at = 0;
            this.stage = 8;
            return;
        }
        var part = this.parts[i];
        var startUs = this.builder!.startUsAt(part[0]);
        var sentences = this.sentences;
        var starts = this.startsUs;
        if (sentences.length && startUs <= starts[starts.length - 1]) {
            sentences[sentences.length - 1][1] = part[1];
        } else {
            sentences.push(part);
            this.firstParts.push(i);
            starts.push(startUs);
        }
        this.at = i + 1;
    }

    /** Of a part of a file (once made): the sentences that are the whole file's too, [the first, after the last]. A
     * sentence's end and a pause are cuts wherever the reading began (certain); where a long stretch between two of
     * them is cut depends on all of it (Builder.cutLong), so the part's first stretch, begun mid-speech, and its last
     * are not the file's, and neither is a sentence before headUs (what the cues before the part's first show is
     * taken for new text until then), nor one with text of a line still shown at tailUs, where the cues after the
     * part's last start at the earliest (one of them starting while it shows ends its time there in the whole file,
     * and the words' times in it are told from that), nor the sentence before that one (it ends where that one
     * starts). headUs -Infinity: the part begins with the file, its first stretch is the file's; tailUs Infinity:
     * it ends with it. (Whether the text counts as punctuated, which sets how long a pause is a cut, the part was
     * told: likeOf) */
    sure(headUs: number, tailUs: number): number[] {
        var count = this.startsUs.length;
        var stretches = this.builder ? this.builder.stretches : [];
        var parts = this.parts.length;
        var firstParts = this.firstParts;
        var first = 0;
        if (headUs !== -Infinity) {
            // The first sentence that starts with a stretch after the first one, at headUs or later
            var n = 1;
            first = count;
            for (var k = 0; k < count; k++) {
                while (n < stretches.length && stretches[n] < firstParts[k]) {
                    n++;
                }
                if (n < stretches.length && stretches[n] === firstParts[k] && stretches[n] > stretches[0] &&
                    this.startsUs[k] >= headUs) {
                    first = k;
                    break;
                }
            }
        }
        var stop = count;
        if (tailUs !== Infinity) {
            // Before the sentence the last stretch with text starts in (a cut at the text's very end is not certain:
            // a full stop there is a sentence's end only if no word in lower case follows)
            var last = stretches.length - 1;
            while (last > 0 && stretches[last] >= parts) {
                last--;
            }
            var tail = last >= 0 ? stretches[last] : 0;
            stop = 0;
            while (stop < count && firstParts[stop] < tail) {
                stop++;
            }
            // (no sentence starts with it: it was joined into the one before, said at once with it, which is cut
            // short with it)
            if (stop >= count || firstParts[stop] > tail) {
                stop--;
            }
            var pieces = this.pieces;
            var shown = 0;
            while (shown < pieces.length && pieces[shown].end <= tailUs) {
                shown++;
            }
            if (shown < pieces.length) {
                var limit = this.builder!.offsets[shown];
                var k = 0;
                while (k < count && this.sentences[k][1] <= limit) {
                    k++;
                }
                stop = Math.min(stop, k - 1);
            }
        }
        return [first, Math.max(first, stop)];
    }

    /** Each sentence's end and text, TURN_SENTENCES a turn */
    private finish(): void {
        var b = this.builder!;
        var sentences = this.sentences;
        var startsUs = this.startsUs;
        var count = sentences.length;
        var stop = Math.min(count, this.at + TURN_SENTENCES);
        for (var i = this.at; i < stop; i++) {
            var sentence = sentences[i];
            var endUs = b.saidUsAt(sentence[1] - 1) + LINGER_US;
            if (i + 1 < count) {
                endUs = Math.min(endUs, startsUs[i + 1]);
            }
            // The next one starts later, so there's room
            var end = Math.max(endUs, startsUs[i] + 1);
            this.endsUs.push(end);
            this.texts.push(b.text.substring(sentence[0], sentence[1]));
            // (only one up longer than a word's most and the time it stays after can outlast its words: no other's
            // characters are counted; and never under that long, saidByUs)
            this.heldTo.push(end - startsUs[i] > MAX_WORD_US + LINGER_US ?
                Math.min(end, b.saidByUs(sentence[0], sentence[1] - 1, startsUs[i], i + 1 < count ? sentences[i + 1][0] : -1) + LINGER_US) : end);
        }
        this.at = stop;
        if (stop < count) {
            return;
        }
        this.result = count ? { starts: startsUs, ends: this.endsUs, texts: this.texts, heldTo: this.heldTo } : null;
        this.stage = 9;
    }
}

/** A cue of the file as WebvttCueParser makes it, its end capped as WebvttSubtitle has it */
function cueOf(start: number, end: number, settings: string, markup: string, styles: boolean): Cue {
    var text = cueText(markup);
    var place = placeOf(settings);
    return {
        start: start,
        // MOD of Electric Eel's: "fix long lasting subs"
        end: end - start <= MAX_CUE_LENGTH_US ? end : start + MAX_CUE_LENGTH_US,
        text: text.text,
        wordStarts: text.wordStarts,
        wordTimes: text.wordTimes,
        normal: place.normal,
        // Where it is placed, its text, and its styles. A cue with words' times or without a style's tag has none
        // drawn (Electric Eel reads its text through Html.fromHtml, which drops every tag): a "<c>" around a word,
        // as automatic captions have, does not tell two cues apart. One with styles: its markup stands for them
        // (two that are written differently and drawn the same are taken for two here)
        drawn: place.drawn + '\u0001' + text.text + (markup.search(TIMESTAMP_TAG) < 0 &&
            (STYLE_TAG.test(markup) || styles && CLASS_TAG.test(markup)) ? '\u0001' + markup : '')
    };
}

/** A tag of a style in a cue's text: <b>, <i>, <u>, or one with classes, which only a style of the file colors
 * (WebvttCueParser's STYLE_TAG_PATTERN and CLASS_TAG_PATTERN) */
var STYLE_TAG = /<[biu]>/;
var CLASS_TAG = /<[A-Za-z][^>\s.]*\.[^>]+>/;
/** A style's rule (CssParser.parseBlock reads "::cue", a selector or none, and its block) */
var STYLE_RULE = /::cue\s*(?:\([^)]*\))?\s*\{/;

/** Whether the file has styles: those YouTube writes into the header (from its line "Style:", WebvttDecoder.readHeader)
 * or a STYLE block ahead of the first cue. first: the line after the header */
function stylesOf(lines: string[], first: number): boolean {
    for (var i = 1; i < first; i++) {
        if (lines[i] === 'Style:') {
            return STYLE_RULE.test(lines.slice(i + 1, first).join('\n'));
        }
    }
    for (i = first; i < lines.length && lines[i].indexOf('-->') < 0; i++) {
        if (lines[i] === 'STYLE') {
            var from = i + 1;
            while (i < lines.length && lines[i] !== '') {
                i++;
            }
            if (STYLE_RULE.test(lines.slice(from, i).join('\n'))) {
                return true;
            }
        }
    }
    return false;
}
/** A number as Float.parseFloat reads one, and a whole one as Integer.parseInt does */
var FLOAT = /^[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?[fFdD]?$/;
var WHOLE = /^[+-]?\d+$/;

/** The settings read last and what they made (a file's cues mostly have the same). At first a line break, which no
 * cue's settings are: the first cue's are read, also where it has none */
var placedOf = '\n';
var placed: { normal: boolean; drawn: string } = { normal: true, drawn: '' };

/** A cue's settings as WebvttCueParser.parseCueSettingsList and WebvttCue.Builder.build read them. normal: neither a
 * line nor a position is set (WebvttCue.isNormalCue); drawn: where they place and how they align it, the same for two
 * cues placed the same however their settings are written (WebvttSubtitle.isDrawnAs compares these). A setting that
 * cannot be read is passed over, what it had set until then stays (a line's anchor before its number) */
function placeOf(settings: string): { normal: boolean; drawn: string } {
    if (settings === placedOf) {
        return placed;
    }
    var align = '';
    var line = NaN;
    var lineType = '';
    var lineAnchor = '';
    var position = NaN;
    var positionAnchor = '';
    var size = NaN;
    settings.replace(CUE_SETTING, function (all: string, name: string, value: string): string {
        var comma = value.indexOf(',');
        var v: number;
        if (name === 'line') {
            lineAnchor = comma < 0 ? '' : anchorOf(value.substring(comma + 1));
            value = comma < 0 ? value : value.substring(0, comma);
            if (value.charAt(value.length - 1) === '%') {
                v = percentage(value);
                if (v === v) {
                    line = v;
                    lineType = 'share';
                }
            } else if (WHOLE.test(value)) {
                // (WebVTT's line -1 is the last row shown, a Cue's the first one that is not)
                v = parseInt(value, 10);
                line = v < 0 ? v - 1 : v;
                lineType = 'row';
            }
        } else if (name === 'align') {
            // (one that is none takes an earlier one away)
            align = value === 'start' || value === 'left' ? 'start' : value === 'center' || value === 'middle' ? 'middle' :
                value === 'end' || value === 'right' ? 'end' : '';
        } else if (name === 'position') {
            positionAnchor = comma < 0 ? '' : anchorOf(value.substring(comma + 1));
            v = percentage(comma < 0 ? value : value.substring(0, comma));
            if (v === v) {
                position = v;
            }
        } else if (name === 'size') {
            v = percentage(value);
            if (v === v) {
                size = v;
            }
        }
        return all;
    });
    if (position === position && !positionAnchor) {
        positionAnchor = align;
    }
    placedOf = settings;
    placed = { normal: line !== line && position !== position, drawn: [align, line, lineType, lineAnchor, position, positionAnchor, size].join(' ') };
    return placed;
}

/** WebvttCueParser.parsePositionAnchor ('': none) */
function anchorOf(s: string): string {
    return s === 'start' ? 'start' : s === 'center' || s === 'middle' ? 'middle' : s === 'end' ? 'end' : '';
}

/** WebvttParserUtil.parsePercentage: the share a "12.5%" is; NaN: not one */
function percentage(s: string): number {
    var number = s.substring(0, s.length - 1);
    return s.charAt(s.length - 1) === '%' && FLOAT.test(number) ? parseFloat(number) / 100 : NaN;
}

/** WebvttCueParser.parseCueText for what the sentences read of it: the text, and where each timed word starts in it
 * (at the space before the word: a word's time tag comes before it, the space after the tag) and when it is said.
 * Electric Eel puts such cues through Html.fromHtml (fromHtml here), its tags and entities dropped and decoded, its
 * spaces and line breaks joined into one space, the timestamps kept as text, then reads it once more for them. Other
 * cues (with styles of their own and no word times) keep their line breaks there: the sentences join all of them with
 * one space anyway, so they go the same way here. Not as in Electric Eel: that second reading takes the text's
 * "&" (from "&amp;") and "<" (from "&lt;") for the start of an entity and a tag, and drops them and what follows
 * (e.g. "AT&T" became "AT", "I <3 it" lost its end); here they stay as said */
function cueText(markup: string): { text: string; wordStarts: number[]; wordTimes: number[] } {
    var times: number[] = [];
    var marked = (markup.indexOf(MARK) >= 0 ? markup.split(MARK).join(MARK_TEXT) : markup).replace(TIMESTAMP_TAG,
        function (all: string, time: string): string {
            times.push(timestampUs(time));
            return MARK;
        });
    // (where each word's time is in what fromHtml makes of it)
    var marks: number[] = [];
    var html = fromHtml(marked, marks);
    var wordStarts: number[] = [];
    var wordTimes: number[] = [];
    var text = '';
    var from = 0;
    for (var k = 0; k < marks.length; k++) {
        var pos = marks[k];
        text += html.slice(from, pos);
        from = pos + 1;
        // Html.fromHtml joined the spaces on both sides of the tag when it dropped it: the text stays as it was
        if (html.charAt(from) === ' ' && text.charAt(text.length - 1) === ' ') {
            from++;
        }
        var time = times[k];
        if (time === time) {
            wordStarts.push(text.length);
            wordTimes.push(time);
        }
    }
    text += html.slice(from);
    // Each timed word up to the next one (a span is set only over some text)
    var starts: number[] = [];
    var timesUs: number[] = [];
    for (var i = 0; i < wordStarts.length; i++) {
        var end = i + 1 < wordStarts.length ? wordStarts[i + 1] : text.length;
        if (end > wordStarts[i]) {
            starts.push(wordStarts[i]);
            timesUs.push(wordTimes[i]);
        }
    }
    return { text: text, wordStarts: starts, wordTimes: timesUs };
}

/** Android's Html.fromHtml(markup).toString() as it treats a cue's text: tags dropped (a line break for <br>, <p> and
 * <div>), entities decoded, and of spaces and line breaks one space, none at the start or after a line break
 * (HtmlToSpannedConverter.handleCharacters); "<" before no tag stays. Where a MARK of the markup itself goes is put
 * in marks (one decoded from an entity is text) */
function fromHtml(markup: string, marks: number[]): string {
    var out = '';
    // (the character written last, a line break before any: kept here, since asking the text for it puts a text
    // being joined together in one piece each time, a second for a line of 40,000 characters)
    var last = '\n';
    // (where the next ">" is, -1: none from here on; not looked for anew at each "<" before it or with none to come)
    var close = -2;
    var n = markup.length;
    var i = 0;
    while (i < n) {
        var c = markup.charAt(i);
        if (c === '<' && /[A-Za-z\/!?]/.test(markup.charAt(i + 1))) {
            if (close !== -1 && close <= i) {
                close = markup.indexOf('>', i + 1);
            }
            if (close >= 0) {
                var name = /^\/?\s*([A-Za-z][A-Za-z0-9]*)/.exec(markup.slice(i + 1, close));
                var tag = name ? name[1].toLowerCase() : '';
                if (tag === 'br' || (tag === 'p' || tag === 'div') && out && last !== '\n') {
                    out += '\n';
                    last = '\n';
                }
                i = close + 1;
                continue;
            }
        }
        if (c === '&') {
            var entity = /^&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]*);/.exec(markup.slice(i, i + 12));
            var decoded = entity ? decodeEntity(entity[1]) : null;
            if (decoded !== null) {
                // (decoded text is the text's own: a space from &#32; is joined as any)
                for (var d = 0; d < decoded.length; d++) {
                    var e = decoded.charAt(d);
                    if (e !== ' ' && e !== '\n') {
                        out += e;
                        last = e;
                    } else if (last !== ' ' && last !== '\n') {
                        out += ' ';
                        last = ' ';
                    }
                }
                i += entity![0].length;
                continue;
            }
        }
        if (c === MARK) {
            marks.push(out.length);
        }
        // (of spaces and line breaks one space, none at the start or after a line break)
        if (c !== ' ' && c !== '\n') {
            out += c;
            last = c;
        } else if (last !== ' ' && last !== '\n') {
            out += ' ';
            last = ' ';
        }
        i++;
    }
    return out;
}

var ENTITIES: { [name: string]: string } = {
    amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: '\u00A0', lrm: '\u200E', rlm: '\u200F', hellip: '…',
    mdash: '—', ndash: '–', lsquo: '‘', rsquo: '’', ldquo: '“', rdquo: '”', laquo: '«',
    raquo: '»', copy: '©', reg: '®', trade: '™', shy: '\u00AD', zwj: '\u200D', zwnj: '\u200C'
};

/** An entity's text (null: none known, left as it is) */
function decodeEntity(name: string): string | null {
    if (name.charAt(0) === '#') {
        var hex = name.charAt(1) === 'x' || name.charAt(1) === 'X';
        var cp = parseInt(name.substr(hex ? 2 : 1), hex ? 16 : 10);
        if (!(cp > 0 && cp <= 0x10ffff)) {
            return null;
        }
        if (cp < 0x10000) {
            return String.fromCharCode(cp);
        }
        cp -= 0x10000;
        return String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 0x3ff));
    }
    return Object.prototype.hasOwnProperty.call(ENTITIES, name) ? ENTITIES[name] : null;
}

/** Microseconds of "hh:mm:ss.ttt", "mm:ss.ttt" or "ss.ttt" (WebvttParserUtil.parseTimestampUs), NaN if malformed.
 * Not as in Electric Eel: ".5" is half a second there 5 ms, and "," stands for "." as captions.ts reads it */
function timestampUs(s: string): number {
    var m = /^(\d+(?::\d+)*)(?:[.,](\d+))?$/.exec(s);
    if (!m) {
        return NaN;
    }
    var parts = m[1].split(':');
    var value = 0;
    for (var i = 0; i < parts.length; i++) {
        value = value * 60 + parseInt(parts[i], 10);
    }
    var ms = m[2] ? parseInt((m[2] + '00').substr(0, 3), 10) : 0;
    return (value * 1000 + ms) * 1000;
}

/** Cue indices by start, cues with equal starts in file order (Chrome 38's sort is not stable) */
function byStart(cues: Cue[]): number[] {
    var order: number[] = [];
    var sorted = true;
    for (var i = 0; i < cues.length; i++) {
        order.push(i);
        sorted = sorted && (i === 0 || cues[i].start >= cues[i - 1].start);
    }
    if (!sorted) {
        order.sort(function (a, b) { return cues[a].start - cues[b].start || a - b; });
    }
    return order;
}

function insertSorted(list: number[], value: number): void {
    var i = list.length;
    while (i > 0 && list[i - 1] > value) {
        i--;
    }
    list.splice(i, 0, value);
}

/** WebvttSubtitle.getCues of the cues shown (indices, in file order): a cue drawn the same as one already taken is
 * shown once; the normal cues are joined into one, under the others, one under the other */
function cuesAt(cues: Cue[], shown: number[]): Cue[] {
    var list: Cue[] = [];
    var taken: { [drawn: string]: boolean } = {};
    var normal: Cue | null = null;
    var joined = false;
    for (var i = 0; i < shown.length; i++) {
        var cue = cues[shown[i]];
        if (taken[cue.drawn]) {
            continue;
        }
        taken[cue.drawn] = true;
        if (!cue.normal) {
            list.push(cue);
        } else if (!normal) {
            normal = cue;
        } else {
            if (!joined) {
                // (a copy: the first cue's own lists stay as they are)
                normal = { start: normal.start, end: normal.end, text: normal.text, wordStarts: normal.wordStarts.slice(),
                    wordTimes: normal.wordTimes.slice(), normal: true, drawn: '' };
                joined = true;
            }
            var base = normal.text.length + 1;
            normal.text += '\n' + cue.text;
            for (var w = 0; w < cue.wordStarts.length; w++) {
                normal.wordStarts.push(base + cue.wordStarts[w]);
                normal.wordTimes.push(cue.wordTimes[w]);
            }
        }
    }
    if (normal) {
        list.push(normal);
    }
    return list;
}

/** Character.isWhitespace or Character.isSpaceChar (manual captions pad their lines with no-break spaces, which within
 * a sentence would show as gaps) */
function isSpace(c: number): boolean {
    return c === 32 || c >= 9 && c <= 13 || c >= 0x1c && c <= 0x1f || c === 0xa0 || c === 0x1680 || c >= 0x2000 && c <= 0x200a ||
        c === 0x2028 || c === 0x2029 || c === 0x202f || c === 0x205f || c === 0x3000;
}

/** Sentences.read: the cues' text on one line, one space between words, none at either end, with the times of its
 * words */
function read(cues: Cue[], start: number, end: number): Shown {
    var raw = '';
    var starts: number[] = [];
    var times: number[] = [];
    for (var i = 0; i < cues.length; i++) {
        var text = cues[i].text;
        if (!text) {
            continue;
        }
        if (raw) {
            raw += ' ';
        }
        var base = raw.length;
        raw += text;
        for (var w = 0; w < cues[i].wordStarts.length; w++) {
            starts.push(base + cues[i].wordStarts[w]);
            times.push(cues[i].wordTimes[w]);
        }
    }
    // Where each raw position went
    var out: string[] = [];
    var length = 0;
    var spaced = true;
    var positions: number[] = [];
    for (var p = 0; p < raw.length; p++) {
        positions.push(length);
        var c = raw.charCodeAt(p);
        if (isSpace(c)) {
            if (!spaced) {
                out.push(' ');
                length++;
                spaced = true;
            }
        } else {
            out.push(raw.charAt(p));
            length++;
            spaced = false;
        }
    }
    positions.push(length);
    var joined = out.join('');
    if (spaced && length) {
        joined = joined.slice(0, -1);
    }
    // The spans start at the space before their word, in order of the words, but that's not promised
    var order: number[] = [];
    var sorted = true;
    for (var k = 0; k < starts.length; k++) {
        order.push(k);
        sorted = sorted && (k === 0 || positions[starts[k]] >= positions[starts[k - 1]]);
    }
    if (!sorted) {
        order.sort(function (a, b) { return positions[starts[a]] - positions[starts[b]] || a - b; });
    }
    var wordStarts: number[] = [];
    var wordTimes: number[] = [];
    for (var o = 0; o < order.length; o++) {
        var at = positions[starts[order[o]]];
        if (at < joined.length && (!wordStarts.length || at > wordStarts[wordStarts.length - 1])) {
            wordStarts.push(at);
            wordTimes.push(times[order[o]]);
        }
    }
    return { text: joined, wordStarts: wordStarts, wordTimes: wordTimes, start: start, end: end };
}

/** Where the new text starts in what's shown: past the text shown before (automatic captions show the line before above
 * the new one, overlapping cues show the earlier one with the later), or past the part of it that was new. The text's
 * length when nothing in it is new (the earlier of overlapping cues has ended). */
function newTextStart(text: string, previous: string, previousNew: string): number {
    if (startsWithWords(text, previous)) {
        return Math.min(text.length, previous.length + 1);
    }
    if (startsWithWords(text, previousNew)) {
        return Math.min(text.length, previousNew.length + 1);
    }
    if (endsWithWords(previous, text)) {
        return text.length;
    }
    return 0;
}

function startsWithWords(text: string, prefix: string): boolean {
    return !!prefix && text.length >= prefix.length && text.substr(0, prefix.length) === prefix &&
        (text.length === prefix.length || text.charAt(prefix.length) === ' ');
}

function endsWithWords(text: string, suffix: string): boolean {
    return !!suffix && text.length >= suffix.length && text.substr(text.length - suffix.length) === suffix &&
        (text.length === suffix.length || text.charAt(text.length - suffix.length - 1) === ' ');
}

function toPiece(shown: Shown, start: number): Piece {
    var wordStarts: number[] = [];
    var wordTimes: number[] = [];
    for (var i = 0; i < shown.wordStarts.length; i++) {
        // A span starts at the space before its word, which is just before the new text
        if (shown.wordStarts[i] >= start - 1) {
            var wordStart = Math.max(0, shown.wordStarts[i] - start);
            if (!wordStarts.length || wordStart > wordStarts[wordStarts.length - 1]) {
                wordStarts.push(wordStart);
                wordTimes.push(shown.wordTimes[i]);
            }
        }
    }
    return { text: shown.text.substring(start), wordStarts: wordStarts, wordTimes: wordTimes, start: shown.start, end: shown.end };
}

/** As far into the piece's time as the position is into its text (Piece.timeAt) */
function timeAt(piece: Piece, position: number): number {
    var length = Math.max(1, piece.text.length);
    return piece.start + Math.floor((piece.end - piece.start) * Math.max(0, Math.min(position, length)) / length);
}

/** Util.binarySearchFloor(list, value, inclusive: true, stayInBounds: false) of a list ascending without repeats: the
 * last index at or before value, -1 if none */
function floorIndex(list: number[], value: number): number {
    var lo = 0;
    var hi = list.length - 1;
    var found = -1;
    while (lo <= hi) {
        var mid = (lo + hi) >> 1;
        if (list[mid] <= value) {
            found = mid;
            lo = mid + 1;
        } else {
            hi = mid - 1;
        }
    }
    return found;
}

/** Character.isLowerCase: a letter that has an upper case and is not it */
function isLowerCase(c: string): boolean {
    return c !== c.toUpperCase() && c === c.toLowerCase();
}

/** Character.isLetter, for one character: one with cases, or of a script without them */
function isLetter(c: string): boolean {
    return c.toLowerCase() !== c.toUpperCase() ||
        /[ªºƻǀ-ǃʔא-תؠ-يٮ-ۓऄ-हก-ะぁ-ゖァ-ヺ㐀-䶿一-鿿가-힣]/.test(c);
}

function trim(s: string): string {
    // (Java's String.trim: everything up to a space, control characters too. By hand: a pattern for those at the end
    // tries a long run of them within the line from each of its characters, 1.5 s for 40,000 tabs before a tag)
    var from = 0;
    var to = s.length;
    while (from < to && s.charCodeAt(from) <= 32) {
        from++;
    }
    while (to > from && s.charCodeAt(to - 1) <= 32) {
        to--;
    }
    return from > 0 || to < s.length ? s.substring(from, to) : s;
}

/** The sentences of the pieces put together (Sentences.Builder) */
class Builder {
    text: string;
    punctuated = false;
    /** How many sentence ends splitAtEnds found */
    ends = 0;
    /** Where in cutAtPauses' out each stretch between two certain cuts (a sentence's end, a pause) starts */
    stretches: number[] = [];
    /** Where each piece starts in the text */
    offsets: number[] = [];
    /** How many wide letters (WIDE) come before each place in the text (null: it has none) */
    private wide: number[] | null = null;
    // (where splitAtEnds and cutAtPauses go on from, on their next call)
    private endsAt = 0;
    private endsStart = 0;
    private pausesAt = -1;
    private partStart = 0;

    constructor(private pieces: Piece[], private maxChars: number) {
        var parts: string[] = [];
        var length = 0;
        for (var i = 0; i < pieces.length; i++) {
            if (i) {
                length++;
            }
            this.offsets.push(length);
            parts.push(pieces[i].text);
            length += pieces[i].text.length;
        }
        var text = this.text = parts.join(' ');
        if (WIDE.test(text)) {
            var wide = [0];
            for (var c = 0; c < text.length; c++) {
                wide.push(wide[c] + (WIDE.test(text.charAt(c)) ? 1 : 0));
            }
            this.wide = wide;
        }
    }

    /** How long the text from start to end is as it shows: its characters, the wide ones twice */
    private widthOf(start: number, end: number): number {
        return end - start + (this.wide ? this.wide[end] - this.wide[start] : 0);
    }

    /** Cuts the text after each sentence's end: a full stop, a question or exclamation mark, an ellipsis (with any
     * closing quotes or brackets after them) and a space. Not after an abbreviation or an initial, nor before a word in
     * lower case. Counts them in ends. Reads on from where it stopped, some chars characters a call (a sentence's end
     * read whole); true once through the text */
    splitAtEnds(out: number[][], chars: number): boolean {
        var text = this.text;
        var length = text.length;
        var start = this.endsStart;
        var ends = this.ends;
        var stop = Math.min(length, this.endsAt + chars);
        for (var i = this.endsAt; i < stop; i++) {
            var c = text.charAt(i);
            var isWide = WIDE_ENDS.indexOf(c) >= 0;
            if (!isWide && ENDS.indexOf(c) < 0) {
                continue;
            }
            var markStart = i;
            var isDotsOnly = c === '.' || c === '…';
            var end = i + 1;
            // E.g. ?! or ... or a closing quote
            while (end < length) {
                var next = text.charAt(end);
                if (ENDS.indexOf(next) >= 0 || WIDE_ENDS.indexOf(next) >= 0) {
                    isWide = isWide || WIDE_ENDS.indexOf(next) >= 0;
                    isDotsOnly = isDotsOnly && (next === '.' || next === '…');
                } else if (CLOSERS.indexOf(next) < 0) {
                    break;
                }
                end++;
            }
            i = end - 1;
            // E.g. 3.5 or youtube.com
            if (!isWide && end < length && text.charAt(end) !== ' ') {
                continue;
            }
            if (isDotsOnly && (this.isAbbreviation(markStart) || this.isLowerCaseNext(end))) {
                continue;
            }
            this.addTrimmed(start, end, out);
            start = end;
            ends++;
        }
        this.endsAt = i;
        this.endsStart = start;
        this.ends = ends;
        if (i < length) {
            return false;
        }
        this.addTrimmed(start, length, out);
        return true;
    }

    private isAbbreviation(dotPosition: number): boolean {
        var text = this.text;
        var start = (dotPosition >= 1 ? text.lastIndexOf(' ', dotPosition - 1) : -1) + 1;
        while (start < dotPosition && OPENERS.indexOf(text.charAt(start)) >= 0) {
            start++;
        }
        var word = text.substring(start, dotPosition);
        if (!word) {
            return false;
        }
        // An initial, or e.g. U.S.
        if (word.length === 1 && isLetter(word) || word.indexOf('.') >= 0) {
            return true;
        }
        return ABBREVIATIONS.hasOwnProperty(word.toLowerCase());
    }

    private isLowerCaseNext(position: number): boolean {
        var text = this.text;
        while (position < text.length && (text.charAt(position) === ' ' || OPENERS.indexOf(text.charAt(position)) >= 0)) {
            position++;
        }
        return position < text.length && isLowerCase(text.charAt(position));
    }

    private addTrimmed(start: number, end: number, out: number[][]): void {
        var text = this.text;
        while (start < end && text.charAt(start) === ' ') {
            start++;
        }
        while (end > start && text.charAt(end - 1) === ' ') {
            end--;
        }
        if (end > start) {
            out.push([start, end]);
        }
    }

    /** Cuts at each pause at least that long (any pause, in text without punctuation), then as long sentences are.
     * Reads on from where it stopped in the range, some chars characters a call; true once through it */
    cutAtPauses(start: number, end: number, minPauseUs: number, out: number[][], chars: number): boolean {
        var text = this.text;
        if (this.pausesAt < 0) {
            this.pausesAt = start + 1;
            this.partStart = start;
        }
        var partStart = this.partStart;
        var stop = Math.min(end - 1, this.pausesAt + chars);
        for (var i = this.pausesAt; i < stop; i++) {
            if (text.charAt(i) === ' ' && this.pauseUsAt(i) >= minPauseUs) {
                this.stretches.push(out.length);
                this.cutLong(partStart, i, out);
                partStart = i + 1;
            }
        }
        if (i < end - 1) {
            this.pausesAt = i;
            this.partStart = partStart;
            return false;
        }
        this.stretches.push(out.length);
        this.cutLong(partStart, end, out);
        this.pausesAt = -1;
        return true;
    }

    /** Cuts a sentence too long to read at a glance, at the space after the longest pause, else after the comma nearest
     * its middle, else nearest its middle */
    private cutLong(start: number, end: number, out: number[][]): void {
        if (this.widthOf(start, end) <= this.maxChars) {
            this.addTrimmed(start, end, out);
            return;
        }
        var text = this.text;
        var middle = Math.floor((start + end) / 2);
        var pauseAt = -1;
        var longestPauseUs = PAUSE_US - 1;
        var clauseAt = -1;
        var anyAt = -1;
        for (var i = start + MIN_PART_CHARS; i < end - MIN_PART_CHARS; i++) {
            if (text.charAt(i) !== ' ') {
                continue;
            }
            var pauseUs = this.pauseUsAt(i);
            if (pauseUs > longestPauseUs) {
                longestPauseUs = pauseUs;
                pauseAt = i;
            }
            var before = text.charAt(i - 1);
            var after = text.charAt(i + 1);
            if ((CLAUSE_ENDS.indexOf(before) >= 0 || CLAUSE_ENDS.indexOf(after) >= 0) &&
                (clauseAt === -1 || Math.abs(i - middle) < Math.abs(clauseAt - middle))) {
                clauseAt = i;
            }
            if (anyAt === -1 || Math.abs(i - middle) < Math.abs(anyAt - middle)) {
                anyAt = i;
            }
        }
        var at = pauseAt !== -1 ? pauseAt : clauseAt !== -1 ? clauseAt : anyAt;
        if (at === -1) {
            // One long word, or text without spaces
            this.addTrimmed(start, end, out);
            return;
        }
        this.cutLong(start, at, out);
        this.cutLong(at + 1, end, out);
    }

    /** From the start of the word before the space to the start of the word after it. None within a line whose words
     * have no times of their own: those are only guessed from where in the line they are */
    private pauseUsAt(space: number): number {
        var piece = this.pieceAt(space - 1);
        if (piece === this.pieceAt(space + 1) && !this.pieces[piece].wordStarts.length) {
            return 0;
        }
        return this.startUsAt(space + 1) - this.startUsAt(space - 1);
    }

    /** The piece the position is in: on the space between two, the next one */
    private pieceAt(position: number): number {
        var index = Math.max(0, floorIndex(this.offsets, position));
        if (index + 1 < this.pieces.length && position >= this.offsets[index] + this.pieces[index].text.length) {
            index++;
        }
        return index;
    }

    /** When the word at the position starts to be said */
    startUsAt(position: number): number {
        var index = this.pieceAt(position);
        var piece = this.pieces[index];
        var inPiece = Math.max(0, position - this.offsets[index]);
        if (piece.wordStarts.length) {
            var word = floorIndex(piece.wordStarts, inPiece);
            return word >= 0 ? piece.wordTimes[word] : piece.start;
        }
        return timeAt(piece, inPiece);
    }

    /** When the text up to the position (inclusive) has been said */
    saidUsAt(position: number): number {
        var index = this.pieceAt(position);
        var piece = this.pieces[index];
        var inPiece = Math.max(0, position - this.offsets[index]);
        if (piece.wordStarts.length) {
            var word = floorIndex(piece.wordStarts, inPiece);
            var wordStartUs = word >= 0 ? piece.wordTimes[word] : piece.start;
            var nextWordStartUs = word + 1 < piece.wordStarts.length ? piece.wordTimes[word + 1] : piece.end;
            return Math.max(wordStartUs, Math.min(nextWordStartUs, wordStartUs + MAX_WORD_US));
        }
        return timeAt(piece, inPiece + 1);
    }

    /** By when the text from first to the position (inclusive: a sentence, started at startUs) is taken to be said at
     * the latest, where the line it ends in has no word times: from where the sentence's part of that line starts,
     * SAID_CHAR_US for each of its characters there, a word's most at least. Its lines before that one are said as
     * their cues tell (the sentence never goes while its last line is still to come). Infinity: the line's words have
     * their times, or the next sentence (it starts at next; -1: none) starts in the same line, where this one goes on
     * to it as the line's time tells (nothing shown between two sentences of one line). Not as in Electric Eel
     * (SAID_CHAR_US) */
    saidByUs(first: number, position: number, startUs: number, next: number): number {
        var index = this.pieceAt(position);
        var piece = this.pieces[index];
        if (piece.wordStarts.length || next >= 0 && this.pieceAt(next) === index) {
            return Infinity;
        }
        var said = shownChars(this.text.substring(Math.max(first, this.offsets[index]), position + 1)) * SAID_CHAR_US;
        return Math.max(startUs, piece.start) + Math.max(MAX_WORD_US, said);
    }
}
