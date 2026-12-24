// The playing format's frame-rate trial on Android (rateStep), with the record the player keeps of it (RateTrial).
// On webOS it returns at once: without the Android shell api/streams.ts rateDoubt finds every rate sure, so no trial
// runs there.

import { codecName, Format, kindOf, RATE_SURE, RATE_UNTRIED, rateDoubt, rateTried, reachOf, Streams, triedOut } from '../api/streams.js';
import { android } from '../core/platform.js';
import { Engine, QUALITY_SWITCH_S } from './engine.js';
import { timeOf } from './pace.js';
import { note } from './play-log.js';
import { CountedVideo, frameCounts } from './stats-box.js';

/** A frame rate the device's decoders do not name (rateStep): tried over this long of plain playing (ms) and at least
 * so many frames; more than DROPS_AT of them dropped, it does not play here */
var RATE_TRIAL_MS = 5000;
var RATE_TRIAL_FRAMES = 100;
var DROPS_AT = 0.1;
/** A switch to such a format from another of the same start is counted once the playhead is this far past where it
 * was at the switch (s, played: a pause, a slower speed or a stall do not shorten it): it is applied as far ahead as
 * it was asked (QUALITY_SWITCH_S at most), and a format of the same size shows no change to wait for */
var RATE_SWITCH_S = QUALITY_SWITCH_S + 1;

/** A player's trial of the playing format's frame rate: its format and the frame counts it began from (trial); the
 * format last seen playing and its start's gen, and the playhead its trial waits for after a switch to it (switchTo;
 * 0: the start's own, none; -1: set anew once the picture plays steadily, a jump or a stall having come meanwhile);
 * rateDoubt of the playing format, asked once for its itag in its start (doubtItag, doubtGen; 0: ask again) */
export interface RateTrial {
    trial: { itag: number; dropped: number; total: number; at: number } | null;
    seen: number;
    seenGen: number;
    switchTo: number;
    doubt: number;
    doubtItag: number;
    doubtGen: number;
}

/** The playing format's frame rate tried where the device's decoders do not name it for its size (api/streams.ts
 * rateDoubt: Android; a 4K VP9 decoder naming 30 frames a second, not 60): its frames counted over RATE_TRIAL_MS
 * of plain playing, counted from the stall watch's first second with the format's own picture showing (a start's
 * own drops left out; a switch to it counts from when its frames come, ahead of the playhead by its distance; a
 * pause, jump, switch or another speed than 1 (the decoder asked for more or fewer frames) begins it anew). More
 * than DROPS_AT of them dropped: kept as not played here (offered no more: triedOut; api/streams.ts rateTried) and
 * the video goes on at once a size down that plays here, whatever the quality setting (as if the decoder had said
 * no); else kept as played. A format kept as not played here goes down at once (a start made ready before its trial
 * ended). r: the player's record; f, s, engine: its format, streams and engine in its start gen; v: its element.
 * The format to switch to at once (null: none) */
export function rateStep(r: RateTrial, f: Format | null, s: Streams | null, engine: Engine | null, gen: number, v: HTMLVideoElement,
    unsteady: boolean): Format | null {
    if (!android()) {
        return null;
    }
    if (f && (f.itag !== r.doubtItag || gen !== r.doubtGen)) {
        r.doubtItag = f.itag;
        r.doubtGen = gen;
        r.doubt = rateDoubt(f);
    }
    unsteady = unsteady || v.playbackRate !== 1;
    // (another format of the same start: a switch. A jump or a stall after it moves where the engine places it, past
    // the playhead of when the picture plays steadily again (too little buffered, a seek under way): its wait
    // begins anew from there)
    if (f && (f.itag !== r.seen || gen !== r.seenGen)) {
        r.switchTo = gen !== r.seenGen ? 0 : unsteady ? -1 : timeOf(v) + RATE_SWITCH_S;
        r.seen = f.itag;
        r.seenGen = gen;
    } else if (r.switchTo && unsteady) {
        r.switchTo = -1;
    } else if (r.switchTo === -1) {
        r.switchTo = timeOf(v) + RATE_SWITCH_S;
    }
    if (!f || !s || !engine || !engine.switchVideo || r.doubt === RATE_SURE || unsteady) {
        r.trial = null;
        return null;
    }
    if (r.doubt === RATE_UNTRIED) {
        // (its own frames not showing yet: a switch to it is applied as far ahead as it was asked)
        if (v.videoHeight !== f.height && v.videoWidth !== f.width || r.switchTo && timeOf(v) < r.switchTo) {
            r.trial = null;
            return null;
        }
        var now = Date.now();
        var counts = frameCounts(v as CountedVideo);
        var t = r.trial;
        if (!t || t.itag !== f.itag) {
            r.trial = { itag: f.itag, dropped: counts[0], total: counts[1], at: now };
            return null;
        }
        var frames = counts[1] - t.total;
        if (now - t.at < RATE_TRIAL_MS || frames < RATE_TRIAL_FRAMES) {
            return null;
        }
        var drops = counts[0] - t.dropped;
        var plays = drops <= frames * DROPS_AT;
        r.trial = null;
        rateTried(f, plays);
        r.doubtItag = 0;
        note('rate tried', f.height + 'p' + f.fps + ' ' + codecName(f.mime) + ': ' + drops + ' of ' + frames + ' frames dropped, ' + (plays ? 'plays here' : 'not here'));
        if (plays) {
            return null;
        }
    }
    var kind = kindOf(f.mime);
    var reach = reachOf(f);
    var to = s.videos.filter(function (o) {
        return kindOf(o.mime) === kind && reachOf(o) <= reach && rateDoubt(o) === RATE_SURE && (!engine!.switches || engine!.switches(o));
    })[0] || null;
    // (none lower of its kind: it plays on, listed, Auto's and the menu's place in the list kept; not looked for again
    // in this start)
    if (!to) {
        r.doubt = RATE_SURE;
        return null;
    }
    triedOut(s);
    note('rate tried', f.height + 'p' + f.fps + ' does not play here: ' + to.height + 'p' + to.fps);
    return to;
}
