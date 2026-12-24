// Parse worker (built as apps/youtube-client/parse.js, started by
// api/off-thread.ts): parses a YouTube reply's text and turns it into the
// app's rows off the main thread. The result goes back as a JSON string:
// on the TV, reading a structured-cloned object of a channel's rows takes
// ~160 ms, parsing the JSON is quicker.
// The makers come from api/feed.ts, api/channel.ts, api/watch.ts and api/shorts.ts, so
// nothing they use may touch the page (window, document, localStorage).
//
// It also makes a subtitle file's sentences (player/sentences.ts, for captions.ts through off-thread.ts
// offThreadJob): a job answers as it goes, in steps of JOB_MS with the worker's other messages let in between, so a
// reply to parse waits one step at most while an hour of captions is made (2 s and more of work on the 2017 TV).

import { liveNowOf, madeChannel } from './api/channel.js';
import { moreOf, rowsOf, setWindowWidth, subscriptionsOf } from './api/feed.js';
import { dataJson } from './api/off-thread.js';
import { reelOf, sequenceOf } from './api/shorts.js';
import { watchInfoOf } from './api/watch.js';
import { SentenceJob } from './player/sentences.js';

var MAKERS: { [kind: string]: (reply: any, arg: string) => unknown } = {
    rows: rowsOf,
    more: moreOf,
    subscriptions: subscriptionsOf,
    channel: madeChannel,
    liveNow: liveNowOf,
    watch: watchInfoOf,
    reel: reelOf,
    reelSequence: sequenceOf
};

/** A job works this long, then the worker's other messages get their turn (ms) */
var JOB_MS = 40;
/** A job that has had nothing to hand over for this long says it is at work (ms; off-thread.ts takes a worker silent
 * for ANSWER_MS for stuck) */
var ALIVE_MS = 3000;

interface Running {
    job: SentenceJob;
    /** When it started, when it last posted, and the ms it has worked */
    since: number;
    posted: number;
    worked: number;
    /** The ms of work its first sentences took (-1: none handed over yet) */
    first: number;
}

/** The jobs under way, by their messages' id */
var jobs: { [id: number]: Running } = {};

var scope = self as any;

/** A job's next step: what it made by then is posted ({ id, made, done, took: on done, the ms of work to its first
 * sentences and in all, and since it was asked }; made null with done: the file has no sentences), then the next step
 * after the messages that wait */
function work(id: number): void {
    var r = jobs[id];
    if (!r) {
        return;
    }
    var t = Date.now();
    try {
        var made = r.job.step(t + JOB_MS);
        var now = Date.now();
        r.worked += now - t;
        if (made && r.first < 0) {
            r.first = r.worked;
        }
        if (r.job.done) {
            delete jobs[id];
            scope.postMessage({ id: id, made: made, done: true, took: [r.first, r.worked, now - r.since] });
            return;
        }
        if (made || now - r.posted > ALIVE_MS) {
            r.posted = now;
            scope.postMessage({ id: id, made: made, done: false });
        }
    } catch (err) {
        delete jobs[id];
        scope.postMessage({ id: id, error: String(err && (err as Error).message || err) });
        return;
    }
    setTimeout(function () { work(id); }, 0);
}

/** A job's messages: its start ({ id, kind: 'sentences', text, chars, at }), another place the video plays at
 * ({ id, aim }), or its end ({ id, stop }) */
function job(m: any): void {
    if (m.kind === 'sentences') {
        var now = Date.now();
        try {
            jobs[m.id] = { job: new SentenceJob(m.text, m.chars, m.at), since: now, posted: now, worked: Date.now() - now, first: -1 };
        } catch (err) {
            scope.postMessage({ id: m.id, error: String(err && (err as Error).message || err) });
            return;
        }
        work(m.id);
    } else if (m.stop) {
        delete jobs[m.id];
    } else if (jobs[m.id]) {
        jobs[m.id].job.aim(m.aim);
    }
}

scope.onmessage = function (e: MessageEvent): void {
    var m = e.data;
    if (m.kind === 'sentences' || m.stop || m.aim !== undefined) {
        job(m);
        return;
    }
    try {
        // Pictures are chosen for the page's window
        setWindowWidth(m.width || 1920);
        var t = Date.now();
        var reply = JSON.parse(m.text);
        var parsed = Date.now();
        var json = dataJson(MAKERS[m.kind](reply, m.arg));
        // Timings (parse, make) are shown in __meetube.offThread
        scope.postMessage({ id: m.id, json: json, took: [parsed - t, Date.now() - parsed] });
    } catch (err) {
        scope.postMessage({ id: m.id, error: String(err && (err as Error).message || err) });
    }
};
