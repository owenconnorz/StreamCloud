// A short log of recent player events, for diagnosing a start that went wrong
// (e.g. another video showing briefly before the chosen one): starts, previews,
// the pipeline handed over (what its buffers still held) and emptied, and the
// picture starting to move (what was buffered then). Read in DevTools as
// __meetube.playLog: entries [ms since the app started, what, details], the last
// LOG_MAX. A few entries per start. Settings › About › Latest problems shows it too, cleaned, around what went wrong
// (views/problems-page.ts; a video the player gave up on is noted there: core/problems.ts).

var LOG_MAX = 150;

/** What Android's own player's script notes when it fails a video, and when it is given up for a while
 * (android/native.ts): failures the app works around, told of here alone (warned) */
export var NATIVE_FAILED = 'native failed';
export var NATIVE_OFF = 'native off';
/** An append a buffer refused other than by being full (engine.ts fullBy): the engine's failure, 'media' */
export var APPEND_REFUSED = 'append refused';

/** An entry as it happened: when (ms), what, its details */
export interface Entry {
    at: number;
    what: string;
    detail: string;
}

/** The log's entries, newest first (for the Error log's page) */
export function entries(): Entry[] {
    var b = (window as any).__meetube;
    var log: (string | number)[][] = b && b.playLog || [];
    var out: Entry[] = [];
    for (var i = log.length - 1; i >= 0; i--) {
        out.push({ at: b.start + (log[i][0] as number), what: String(log[i][1]), detail: String(log[i][2] || '') });
    }
    return out;
}

/** Whether an entry of this name is a failure the app worked around */
export function warned(what: string): boolean {
    return what === NATIVE_FAILED || what === NATIVE_OFF || what === APPEND_REFUSED;
}

/** The log emptied (the Error log's Clear) */
export function forgetLog(): void {
    var b = (window as any).__meetube;
    if (b && b.playLog) {
        b.playLog.length = 0;
    }
}

/** Adds an entry: what happened, and its details */
export function note(what: string, detail?: string): void {
    var b = (window as any).__meetube;
    if (!b) {
        return;
    }
    var log: (string | number)[][] = b.playLog || (b.playLog = []);
    log.push([Date.now() - b.start, what, detail || '']);
    if (log.length > LOG_MAX) {
        log.shift();
    }
}

/** Adds an entry unless the newest one is the same (a failure that comes again at every tick: told once, not 150
 * times over what came before it) */
export function noteOnce(what: string, detail: string): void {
    var b = (window as any).__meetube;
    var log: (string | number)[][] = b && b.playLog;
    var last = log && log[log.length - 1];
    if (last && last[1] === what && last[2] === detail) {
        return;
    }
    note(what, detail);
}

/** A buffer's ranges, as "0.0-9.1 12.0-15.5" ('-' none), to digits decimals (1 unless said) */
export function ranges(b: TimeRanges, digits?: number): string {
    var d = digits || 1;
    var out: string[] = [];
    for (var i = 0; i < b.length; i++) {
        out.push(b.start(i).toFixed(d) + '-' + b.end(i).toFixed(d));
    }
    return out.join(' ') || '-';
}
