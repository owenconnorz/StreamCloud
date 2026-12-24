// Built-in measurement, read through remote DevTools (window.__meetube):
//   marks:  named moments in ms since the app started
//   lags:   [time, ms] when the main thread was blocked for > 100 ms
//   keys:   [time, keyCode, ms until the next frame was drawn]
//   zaps:   [channel, ms from request to first video frame]
//   saver:  [time, message] the TV's screensaver requests and the app's answers
//   stalls: [time, channel, what was done] a live picture that stood still
//   net:    [time, what the TV's connection manager said, and when it was asked]
//   rest:   ms each piece of the rest of the app's script held the page as it was read (core/rest.ts)
// Costs one animation frame per key press, and one 100 ms timer while the app is in front: for its start's first 300
// ticks in front only (30 s, a little longer where the start lags: a late tick counts as one; no timer for the rest of
// a run while nothing happens), and with no end from a bench's __meetube.watchLags() on.

export interface Perf {
    start: number;
    marks: { [name: string]: number };
    lags: number[][];
    keys: number[][];
    zaps: (string | number)[][];
    saver: (string | number)[][];
    stalls: (string | number)[][];
    net: (string | number)[][];
    rest: number[];
    /** A bench's call: the lags watched from now on, with no end (still paused while the app is hidden). The page then
     * keeps the 100 ms timer until the app is started again: a bench that counts timers counts it */
    watchLags?: () => void;
}

var MAX = 300;
/** The lag watch's ticks at a start: 30 s in front, or a little longer where ticks come late */
var WATCH_TICKS = 300;

var perf: Perf = {
    start: Date.now(),
    marks: {},
    lags: [],
    keys: [],
    zaps: [],
    saver: [],
    stalls: [],
    net: [],
    rest: []
};

function push<T>(list: T[], item: T): void {
    list.push(item);
    if (list.length > MAX) {
        list.shift();
    }
}

export function initPerf(): void {
    (window as unknown as { __meetube: Perf }).__meetube = perf;
    var last = 0;
    var timer = 0;
    var left = WATCH_TICKS;
    var watch = function () {
        last = Date.now();
        timer = setInterval(function () {
            var now = Date.now();
            var lag = now - last - 100;
            if (lag > 100) {
                push(perf.lags, [now - lag, lag]);
            }
            last = now;
            // (the last of its ticks: the timer ends)
            if (--left <= 0) {
                clearInterval(timer);
                timer = 0;
            }
        }, 100) as unknown as number;
    };
    // Paused in the background (preloaded, or another app in front): nothing
    // to measure, and it would wake the TV ten times a second
    document.addEventListener('visibilitychange', function () {
        clearInterval(timer);
        timer = 0;
        if (!document.hidden && left > 0) {
            watch();
        }
    });
    perf.watchLags = function () {
        left = Infinity;
        if (!timer && !document.hidden) {
            watch();
        }
    };
    if (!document.hidden) {
        watch();
    }
}

export function mark(name: string): void {
    if (perf.marks[name] === undefined) {
        perf.marks[name] = Date.now() - perf.start;
    }
}

/** How long each piece of the rest of the app's script held the page (core/rest.ts, once all are in) */
export function restHeld(ms: number[]): void {
    perf.rest = ms;
}

export function noteKey(code: number, at: number): void {
    window.requestAnimationFrame(function () {
        push(perf.keys, [at, code, Date.now() - at]);
    });
}

export function noteZap(channel: string, ms: number): void {
    push(perf.zaps, [channel, ms]);
}

export function noteStall(channel: string, action: string): void {
    push(perf.stalls, [Date.now(), channel, action]);
}

export function noteSaver(message: string): void {
    push(perf.saver, [Date.now(), message]);
}

export function noteNet(message: string): void {
    push(perf.net, [Date.now(), message]);
}
