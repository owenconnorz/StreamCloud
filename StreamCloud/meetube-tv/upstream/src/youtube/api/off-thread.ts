// Parses large YouTube replies off the main thread. A channel page is
// 0.5-1.4 MB; parsing it and building its rows blocks the page 0.3-0.5 s on
// the TV, which also delays key presses while a prefetched page arrives.
// A worker (parse.js, from src/youtube/parse-worker.ts) parses the text and
// builds the rows; they come back as JSON, which is quicker to read than a
// structured-cloned object (~160 ms). The worker starts when a request is
// made, so it is ready for the reply, and is terminated after idling to free
// its memory. Without a worker, the work runs on the main thread.
//
// Android's web view starts no worker from the app's own files (file:///android_asset/parse.js: "net::ERR_ABORTED",
// and every reply was then parsed on the main thread). There the script's text is read once, when the first request
// is made (a file of the package: no request to the network), and the worker is started from a copy of it in memory
// (a blob's address), then and after each idling. Until the text is in, the work runs on the main thread.
//
// A job (offThreadJob) is work of the worker's that answers as it goes and is told more meanwhile: a subtitle file's
// sentences (player/captions.ts SentenceTrack; parse-worker.ts makes them in steps between its other messages). It has
// no way to run here: without a worker there is none, and its asker shows the subtitles another way (while Android's
// copy of the script is still being read, offThreadComing says so, and the asker asks again).

import { android, oldEngine } from '../core/platform.js';

/** The worker's script, beside index.html (webOS TV 2.x's old engine: with promise.js before it) */
var SCRIPT = 'parse.js';
var OLD_SCRIPT = 'parse-old.js';
/** The worker is terminated after idling this long */
var IDLE_MS = 60000;
/** A reply not back by then (app visible) marks the worker as stuck; pending work then runs here */
var ANSWER_MS = 10000;

/** For DevTools (__meetube.offThread): recent replies' kind, size (KB), parse and build time in the worker, and round
 * trip (ms); a job's: its kind, size, the ms of work to its first answer and in all, the ms since it was asked there,
 * and here */
export var offThreadStats = { answers: [] as (string | number)[][] };
var STATS_KEPT = 20;

interface Asked {
    kind: string;
    kb: number;
    at: number;
    ok: (json: string) => void;
    fail: (error: unknown) => void;
    /** Builds the result on the main thread instead */
    here: () => string;
    timer: number;
}

/** A job under way: who hears its answers, who is told the worker broke under it, and its timer as a reply's (a
 * job's runs anew from each answer: one at work says so, parse-worker.ts ALIVE_MS) */
interface Running {
    kind: string;
    kb: number;
    at: number;
    heard: (m: any) => void;
    lost: () => void;
    timer: number;
}

/** A job's handle: tell sends its worker more (fields of a message), stop ends it (nothing of it is heard after) */
export interface Job {
    tell(more: { [field: string]: unknown }): void;
    stop(): void;
}

var worker: Worker | null = null;
/** The worker failed: all work runs on the main thread from then on */
var failed = false;
var asked: { [id: number]: Asked } = {};
var jobs: { [id: number]: Running } = {};
var count = 0;
var idleTimer = 0;
/** Android: the address of the script's copy in memory ('' not read yet), and that it is being read */
var copy = '';
var reading = false;

/** The JSON of data handed over, without YouTube's tracking fields (nothing reads them; a quarter of a channel page's
 * rows). They are deleted from the data first: a JSON.stringify replacer takes the TV's browser off its fast path
 * (4x slower) */
export function dataJson(data: unknown): string {
    if (data && typeof data === 'object') {
        dropTracking(data);
    }
    return JSON.stringify(data);
}

function dropTracking(o: any): void {
    if (o.clickTrackingParams !== undefined) {
        delete o.clickTrackingParams;
    }
    if (o.trackingParams !== undefined) {
        delete o.trackingParams;
    }
    if (o.loggingDirectives !== undefined) {
        delete o.loggingDirectives;
    }
    for (var k in o) {
        if (o[k] && typeof o[k] === 'object') {
            dropTracking(o[k]);
        }
    }
}

/** A page with no screen (home-job.ts): its replies are made into the app's data on its own thread. It has no frame to
 * keep free, and a worker would cost its script read and started for a reply or two */
export function parseHere(): void {
    failed = true;
}

/** Turns asked (a reply's JSON text) into the app's data with the worker's maker named kind, given arg (or with make,
 * the same function, when there is no worker). Returns JSON, which callers store as is (kept-pages.ts getJson,
 * page-store.ts) */
export function offThreadJson(asked: Promise<string>, kind: string, make: (reply: any, arg: string) => unknown, arg?: string): Promise<string> {
    // Start now so the worker is ready when the reply arrives
    started();
    clearTimeout(idleTimer);
    return asked.then(function (text) {
        var here = function (): string {
            return dataJson(make(JSON.parse(text), arg || ''));
        };
        var w = started();
        return w ? ask(w, text, kind, arg || '', here) : here();
    }, function (e) {
        // Request failed: start the idle timer as after a reply
        idle();
        throw e;
    });
}

/** As offThreadJson, parsed into the app's object */
export function offThread<T>(asked: Promise<string>, kind: string, make: (reply: any, arg: string) => T, arg?: string): Promise<T> {
    return offThreadJson(asked, kind, make, arg).then(function (json) { return JSON.parse(json) as T; });
}

/** Sends text to worker w; resolves with its result */
function ask(w: Worker, text: string, kind: string, arg: string, here: () => string): Promise<string> {
    clearTimeout(idleTimer);
    var id = ++count;
    return new Promise<string>(function (ok, fail) {
        asked[id] = { kind: kind, kb: Math.round(text.length / 1024), at: Date.now(), ok: ok, fail: fail, here: here, timer: overdue(id) };
        // (the window's width: the worker has none, and pictures are chosen for it: api/feed.ts)
        w.postMessage({ id: id, kind: kind, text: text, arg: arg, width: window.innerWidth });
    });
}

/** Whether the worker that was not there just now (offThreadJob: null) is on its way: Android's, its script being
 * read (asked again a moment later it is there, or known to fail) */
export function offThreadComing(): boolean {
    return !worker && !failed;
}

/** Starts the worker's job of kind on text with more (fields of its first message). heard gets each of its answers
 * ({ made, done, ... }: parse-worker.ts work) until one says done; lost is called instead once if the worker breaks
 * or the job throws. null: no worker (none on this device, it failed, or Android's is not read yet:
 * offThreadComing) */
export function offThreadJob(kind: string, text: string, more: { [field: string]: unknown }, heard: (m: any) => void, lost: () => void): Job | null {
    var w = started();
    if (!w) {
        return null;
    }
    clearTimeout(idleTimer);
    var id = ++count;
    jobs[id] = { kind: kind, kb: Math.round(text.length / 1024), at: Date.now(), heard: heard, lost: lost, timer: overdue(id) };
    var first: { [field: string]: unknown } = { id: id, kind: kind, text: text };
    for (var field in more) {
        first[field] = more[field];
    }
    w.postMessage(first);
    return {
        tell: function (told: { [field: string]: unknown }): void {
            // (not after its worker ended under it: its jobs went with it, lost has said so)
            if (jobs[id]) {
                told.id = id;
                w!.postMessage(told);
            }
        },
        stop: function (): void {
            var j = jobs[id];
            if (j) {
                clearTimeout(j.timer);
                delete jobs[id];
                w!.postMessage({ id: id, stop: true });
                idle();
            }
        }
    };
}

/** Timer for request or job id: no reply within ANSWER_MS means the worker is stuck. While the app is hidden the TV
 * may pause the worker, so the timer restarts instead */
function overdue(id: number): number {
    return setTimeout(function () {
        var a = asked[id] || jobs[id];
        if (a && document.hidden) {
            a.timer = overdue(id);
        } else if (a) {
            broke();
        }
    }, ANSWER_MS) as unknown as number;
}

/** The worker, started if needed (null: unavailable) */
function started(): Worker | null {
    if (!worker && !failed) {
        try {
            if (android() && !copy) {
                read();
                return null;
            }
            worker = new Worker(copy || (oldEngine() ? OLD_SCRIPT : SCRIPT));
            worker.onmessage = answered;
            worker.onerror = broke;
        } catch (e) {
            failed = true;
        }
    }
    return worker;
}

/** Android: reads the worker's script once and starts the worker from its copy in memory (not readable, or no such
 * copy can be made: no worker) */
function read(): void {
    if (reading) {
        return;
    }
    reading = true;
    var request = new XMLHttpRequest();
    request.open('GET', SCRIPT);
    request.onload = function () {
        try {
            if (!request.responseText) {
                throw new Error('empty');
            }
            copy = URL.createObjectURL(new Blob([request.responseText], { type: 'application/javascript' }));
            started();
        } catch (e) {
            failed = true;
        }
    };
    request.onerror = function () { failed = true; };
    request.send();
}

function answered(e: MessageEvent): void {
    var m = e.data;
    var j = jobs[m.id];
    if (j) {
        jobAnswered(j, m);
        return;
    }
    var a = asked[m.id];
    if (!a) {
        return;
    }
    delete asked[m.id];
    clearTimeout(a.timer);
    if (m.error !== undefined) {
        a.fail(new Error(m.error));
    } else {
        a.ok(m.json);
    }
    noted(a, m);
    idle();
}

/** An answer in the stats (offThreadStats) */
function noted(of: { kind: string; kb: number; at: number }, m: any): void {
    var list = offThreadStats.answers;
    list.push([of.kind, of.kb].concat(m.took || []).concat([Date.now() - of.at]));
    if (list.length > STATS_KEPT) {
        list.shift();
    }
}

/** A job's answer: heard; its last one (done) or its error (lost) ends it. Its timer runs anew from each */
function jobAnswered(j: Running, m: any): void {
    clearTimeout(j.timer);
    var ended = m.done || m.error !== undefined;
    if (ended) {
        delete jobs[m.id];
        noted(j, m);
        idle();
    } else {
        j.timer = overdue(m.id);
    }
    if (m.error !== undefined) {
        j.lost();
    } else {
        j.heard(m);
    }
}

/** With nothing pending, terminates the worker after IDLE_MS */
function idle(): void {
    // No worker (none started, or none on this platform): nothing to end
    if (!worker || Object.keys(asked).length || Object.keys(jobs).length) {
        return;
    }
    clearTimeout(idleTimer);
    idleTimer = setTimeout(function () {
        if (worker) {
            worker.terminate();
            worker = null;
        }
    }, IDLE_MS) as unknown as number;
}

/** The worker failed (script did not load, threw, or a reply timed out): its pending work runs here */
function broke(): void {
    failed = true;
    // (no worker left to end after idling)
    clearTimeout(idleTimer);
    if (worker) {
        worker.terminate();
        worker = null;
    }
    var left = asked;
    asked = {};
    for (var id in left) {
        var a = left[id];
        clearTimeout(a.timer);
        try {
            a.ok(a.here());
        } catch (e) {
            a.fail(e);
        }
    }
    var lost = jobs;
    jobs = {};
    for (var job in lost) {
        clearTimeout(lost[job].timer);
        lost[job].lost();
    }
}
