// What went wrong lately, as the app notes it itself, for a report of a problem (Settings › About › Latest problems:
// views/problems-page.ts). The app writes nothing to the browser's console, and nobody opens one on a viewer's TV: a
// page of these lines is what a viewer photographs. A line is noted only where something fails: while all goes well
// nothing runs, nothing is kept and nothing is asked. Every line is cleaned as it is noted (clean): no token, cookie,
// sign-in code, e-mail, address, account's or playlist's id, link's query or searched words is kept or shown, as a
// photo of the page is posted in public; a video's id stays (what failed is asked for by it), its title is never
// written. The errors (not what the app worked around) are also kept over a start of the app, the last KEPT: what
// broke the app is read after it is started again. Kept as the TV's (whoever watches): a failure is the app's on this
// TV, and another account chosen does not hide it.

import { forget, load, save } from './store.js';

/** How bad: a failure the viewer met or a script's own (err), one the app worked around (warn), a step around one
 * (info: the player's log, added by the page) */
export type Level = 'err' | 'warn' | 'info';

/** A line: when (ms), how bad, the app's part it is of (player, signin, request, script), what happened in words,
 * the failure as it came (raw: YouTube's status and reason, an HTTP status and the reply's start, the player's own
 * reason and step, a stack; '': the words say it all), how many times in a row, and the start of the app it is from
 * (ms) */
export interface Noted {
    at: number;
    level: Level;
    kind: string;
    text: string;
    raw: string;
    times: number;
    run: number;
}

/** Lines in memory, a line's length, the errors kept over a start, and how many times a run writes them (a failure
 * that repeats itself does not write the TV's storage again and again) */
var MAX = 100;
var TEXT_MAX = 300;
var KEPT = 30;
var SAVES = 30;
/** meetube.v1.youtube.errors: [at, kind, text, run, raw] each, oldest first */
var KEY = 'youtube.errors';
/** The videos the player gave up on, with their titles, as About listed them before this (forgotten at the first
 * read here) */
var BEFORE_KEY = 'youtube.problems';

/** This start of the app */
var run = Date.now();
var list: Noted[] = [];
/** The errors kept (null: not read yet) */
var kept: Noted[] | null = null;
var saves = 0;

function stored(): Noted[] {
    if (!kept) {
        var raw = load<unknown[]>(KEY);
        kept = [];
        (Array.isArray(raw) ? raw : []).forEach(function (r) {
            var l = r as unknown[];
            if (Array.isArray(l) && typeof l[0] === 'number' && typeof l[3] === 'number') {
                (kept as Noted[]).push({ at: l[0] as number, level: 'err', kind: String(l[1]), text: String(l[2]), raw: String(l[4] || ''), times: 1, run: l[3] as number });
            }
        });
        forget(BEFORE_KEY);
    }
    return kept;
}

/** How many of the last lines the same one is looked for in, to be counted there (two failures taking turns, as a
 * request's and its caller's, are each counted) */
var SAME_IN = 6;
/** The text last noted, before it was cleaned (a failure that repeats many times a second is told apart by it alone,
 * without the cleaning's dozen passes) */
var lastRaw = '';

/** Notes that something went wrong: its level, the app's part, and what happened (in English: for the app's maker;
 * cleaned here). The same line again within the last SAME_IN is counted there, not added; an error the storage
 * already holds from this start is not written again. Never throws: noting a failure must not make one */
export function problem(level: Level, kind: string, text: string, raw?: string): void {
    try {
        var last = list[list.length - 1];
        if (last && text === lastRaw && last.level === level && last.kind === kind) {
            last.times++;
            last.at = Date.now();
            return;
        }
        var said = clean(text).slice(0, TEXT_MAX);
        for (var i = list.length - 1; i >= 0 && i >= list.length - SAME_IN; i--) {
            if (list[i].level === level && list[i].kind === kind && list[i].text === said) {
                list[i].times++;
                // (the newest of them: moved to the end, the list stays in the order of its times)
                var again = list.splice(i, 1)[0];
                again.at = Date.now();
                list.push(again);
                lastRaw = text;
                return;
            }
        }
        lastRaw = text;
        // (the failure as it came, under its words: cleaned as they are; not said twice where it is the words)
        var came = raw ? clean(raw).slice(0, TEXT_MAX) : '';
        var line: Noted = { at: Date.now(), level: level, kind: kind, text: said, raw: came === said ? '' : came, times: 1, run: run };
        list.push(line);
        if (list.length > MAX) {
            list.shift();
        }
        if (level === 'err' && saves < SAVES && !stored().some(function (l) { return l.run === run && l.kind === kind && l.text === said; })) {
            saves++;
            kept = stored().concat([line]).slice(-KEPT);
            save(KEY, kept.map(function (l) { return [l.at, l.kind, l.text, l.run, l.raw]; }));
        }
    } catch (e) {
        return;
    }
}

/** Notes a request's (or another step's) failure e as what + what it says (failureText), with e as it came under it,
 * and marks e as told of: one noted where its request was sent is not noted once more by what asked for it (wasTold).
 * The mark is on the failure itself (not counted among its fields: what compares or copies them sees none) */
export function problemOf(level: Level, kind: string, what: string, e: unknown): void {
    problem(level, kind, what + ': ' + failureText(e), rawOf(e));
    if (e && typeof e === 'object') {
        try {
            Object.defineProperty(e, 'told', { value: true });
        } catch (x) {
            return;
        }
    }
}

/** Whether failure e was noted already (problemOf) */
export function wasTold(e: unknown): boolean {
    return !!e && typeof e === 'object' && !!(e as { told?: boolean }).told;
}

/** A mistake in the code, by its error's name (not a request's failure or a refusal, which are passed along as
 * rejections too) */
var MISTAKE = /^(Type|Reference|Range|Syntax)Error$/;
export function mistake(e: unknown): boolean {
    return !!e && MISTAKE.test(String((e as { name?: string }).name));
}

/** A line of a stack as its place: "app.js 4821:13" ('': it names none) */
function placeOf(at: string): string {
    return (/([\w.-]+):(\d+):(\d+)\)?\s*$/.exec(at) || []).slice(1).join(':').replace(':', ' ');
}

/** The places of a stack from line `from` on, at most n of them, the nearest first */
function places(stack: unknown, from: number, n: number): string[] {
    return stack ? String(stack).split('\n').slice(from, from + n).map(placeOf).filter(function (at) { return at; }) : [];
}

/** A failure as it came, for the line under its words: an error's name, message and where it was thrown; else its
 * fields as they are (status, message, reason, the first way's reason, the start of the reply) */
export function rawOf(e: unknown): string {
    var f = e as { name?: string; message?: string; stack?: string; status?: unknown; reason?: string; first?: string; failed?: string; body?: string } | null;
    if (!f || typeof f !== 'object') {
        return f === null || f === undefined ? '' : String(e);
    }
    var parts: string[] = [];
    if (f.status !== undefined) {
        parts.push((typeof f.status === 'number' ? 'HTTP ' : 'status ') + f.status);
    }
    if (f.name && f.name !== 'Error') {
        parts.push(String(f.name));
    }
    if (f.message) {
        parts.push('message "' + f.message + '"');
    }
    if (f.reason) {
        parts.push('reason "' + f.reason + '"');
    }
    if (f.first && f.first !== f.reason) {
        parts.push('first "' + f.first + '"');
    }
    if (f.failed) {
        parts.push('failed ' + f.failed);
    }
    if (f.body) {
        parts.push('reply ' + String(f.body).replace(/\s+/g, ' ').slice(0, 220));
    }
    var at = places(f.stack, 1, 3);
    if (at.length) {
        parts.push('at ' + at.join(' < '));
    }
    return parts.join(' · ');
}

/** A failure dropped where it is caught (what: the thing that goes missing for it), noted on its way out. A mistake
 * in the code that such a place swallows (a TypeError and its like) is a script's error, however it was caught; any
 * other failure is noted at level (info unless said): an error always (what the viewer met is told where it is
 * shown), the rest unless where it began noted it already */
export function dropped(kind: string, what: string, e: unknown, level?: Level): void {
    var error = e as { name?: string; message?: string; stack?: string };
    if (mistake(e)) {
        problem('err', 'script', error.name + ': ' + error.message + ' (' + what + (places(error.stack, 1, 1).length ? ', ' + places(error.stack, 1, 1)[0] : '') + ')', rawOf(e));
    } else if (level === 'err' || !wasTold(e)) {
        problem(level || 'info', kind, what + ': ' + failureText(e), rawOf(e));
    }
}

/** A rejection's handler that notes what it drops (dropped) and gives nothing on */
export function quiet(kind: string, what: string, level?: Level): (e: unknown) => undefined {
    return function (e: unknown): undefined {
        dropped(kind, what, e, level);
        return undefined;
    };
}

/** What was noted, newest first: this start's lines, then the errors kept from the starts before */
export function noted(): Noted[] {
    // (both in the order they were noted: turned round, not sorted, as lines of one millisecond would change places)
    var before = stored().filter(function (l) { return l.run !== run; });
    return list.slice().reverse().concat(before.reverse());
}

/** This start of the app (ms): the page marks the lines of a start before it */
export function thisRun(): number {
    return run;
}

/** Everything noted is forgotten (the page's Clear: a problem tried again on an empty list) */
export function forgetNoted(): void {
    list = [];
    kept = [];
    lastRaw = '';
    // (what is tried again after it is kept again)
    saves = 0;
    forget(KEY);
}

/** A script's own failure, which nothing else tells of (an error thrown and not caught): noted with where in the
 * built app it was thrown (app.js line:column, of this version). Chrome 38 tells of none that is lost within a
 * promise: those are noted where the app catches them */
export function watchScripts(): void {
    window.onerror = function (message, file, line, column, error) {
        var where = String(file || '').replace(/^.*\//, '') + ' ' + (line || 0) + ':' + (column || 0);
        // (the way there: the next two places of its stack, not the one it was thrown at once more, which is the
        // stack's first: seen 2026-12-10, "app.js 33123:12 < app.js 33123:12". Told by its line: an engine may name
        // the throw's column here and the error's own in the stack, and old WebKit names no column here at all. The
        // next four under it, as it came)
        var stack = places(error && (error as Error).stack, 1, 3);
        if (stack.length && stack[0].indexOf(where.replace(/:\d+$/, ':')) === 0) {
            stack.shift();
        }
        stack = stack.slice(0, 2);
        problem('err', 'script', String(message) + ' (' + where + (stack.length ? ' < ' + stack.join(' < ') : '') + ')', rawOf(error));
        return false;
    };
    // An error lost within a promise, where the engine tells of it (Chrome 49 on: newer TVs and Android; the 2017
    // TV's tells of none). A mistake in the code (a TypeError and its like) is a script's error; a failure passed
    // along that nothing took in the end (a request's, a refusal) is told as that: not one told of where it began,
    // nor a request the app let go itself (core/http.ts ABORTED)
    if (window.addEventListener) {
        window.addEventListener('unhandledrejection', function (event) {
            var reason = (event as unknown as { reason?: unknown }).reason;
            if (mistake(reason)) {
                dropped('script', 'in a promise', reason);
            } else if (!wasTold(reason) && !(reason && (reason as { message?: string }).message === 'aborted')) {
                problem('info', 'script', 'a failure nothing took: ' + failureText(reason), rawOf(reason));
            }
        });
    }
}

/** What a request's failure says: its HTTP status and, of the reply's text, YouTube's or Google's own sentence where
 * it has one (a JSON error's message), else its start; no status: the failure's own words ("did not answer") */
export function failureText(e: unknown): string {
    var f = (e || {}) as { status?: number; body?: string; message?: string };
    var body = String(f.body || '');
    var sentence = /"message"\s*:\s*"((?:[^"\\]|\\.){0,200})/.exec(body);
    // (a page of HTML in place of an answer says nothing in its first words)
    var said = sentence ? sentence[1] : /^\s*</.test(body) ? '' : body.replace(/\s+/g, ' ').slice(0, 120);
    return f.status ? 'HTTP ' + f.status + (said ? ' "' + said + '"' : '') : String(f.message || e || 'failed');
}

/** A link written as JSON or as a parameter writes it (https:\/\/…, https%3A%2F%2F…) */
var ESCAPED = /\\\//g;
var ENCODED = /https?%3A%2F%2F[^\s"'<>)]+/gi;
var LINK = /https?:\/\/[^\s"'<>)]+/g;
/** A video server named without "https://" (an Android failure's text names the host alone): its name tells the
 * viewer's provider and place, what follows it their address */
var SERVER = /[\w.-]*\.googlevideo\.com[^\s"'<>)]*/gi;
/** A link's parameters named in text or in a reply, a JSON reply's fields and a request's headers that hold a secret,
 * an address or someone's words */
var PAIR = /\b(key|token|access_token|refresh_token|id_token|code|device_code|user_code|client_secret|sig|signature|lsig|n|ip|pot|ei|cpn|mn|visitorData|query|search_query|q)=[^&\s"']*/g;
var FIELD = /"(access_token|refresh_token|id_token|device_code|user_code|accessToken|refreshToken|deviceCode|userCode|client_secret|visitorData|email|givenName|displayName|channelId|canonicalBaseUrl|query)"\s*:\s*"(?:[^"\\]|\\.)*"?/g;
var HEADER = /\b(authorization|cookie|set-cookie|x-goog-visitor-id|x-goog-pageid|x-goog-authuser)\s*:\s*[^\r\n]*/gi;
var BEARER = /Bearer\s+\S+/g;
var OAUTH = /\b(?:ya29\.[\w.-]+|1\/\/[\w-]{10,})/g;
var COOKIE = /\b(SAPISID|APISID|SID|HSID|SSID|SIDCC|LOGIN_INFO|VISITOR_INFO1_LIVE|VISITOR_PRIVACY_METADATA|YSC|PREF|CONSENT|SOCS|NID|AEC|__Secure-[\w-]+|__Host-[\w-]+)=[^;\s]*/g;
var MAIL = /[\w.+-]+@[\w-]+(?:\.[\w-]+)+/g;
/** A channel's handle (@name) after a space, a slash or a quote (an e-mail is gone by then; a picture's "@2x" has a
 * letter before it) */
var HANDLE = /(^|[\s\/"'(=:])@[\w.-]{3,30}/g;
/** A sign-in code as Google writes them (ABC-DEF-GHIJ, ABCD-EFGH) */
var CODE = /\b(?:[A-Z]{3}-[A-Z]{3}-[A-Z]{4}|[A-Z]{4}-[A-Z]{4})\b/g;
var IP4 = /\b\d{1,3}(?:\.\d{1,3}){3}\b/g;
/** With a gap of zeros (2a02:1::9, ::1: the whole of it, what follows the gap too), else four groups or more (a
 * clock's 1:02:33 is none) */
var IP6 = /(?:\b(?:[0-9a-f]{1,4}:){1,7}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?|::(?:[0-9a-f]{1,4}:){0,6}[0-9a-f]{1,4}|\b(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{1,4}\b)/gi;
/** (also within a browse id: VL before it) */
var CHANNEL = /\b(?:VL)?UC[\w-]{22}\b/g;
var PLAYLIST = /\b(?:VL)?(?:PL|UU|FL|OL|RD)[\w-]{14,}\b/g;
var LONG = /[A-Za-z0-9+\/_=-]{40,}/g;
/** One of YouTube's or Android's own words in capitals (PLAYABILITY_STATUS…, ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT):
 * no id, however long */
var WORD = /^[A-Z0-9]+(?:_[A-Z0-9]+)+$/;

/** A link as its site and path alone (its parameters hold keys, signatures and the viewer's address); a video
 * server's as that word (its name tells where the viewer is) */
function link(url: string): string {
    // (the sentence's own mark after it, a colon or a full stop, is not the link's)
    var after = (/[:,.;]+$/.exec(url) || [''])[0];
    var parts = /^https?:\/\/([^\/?#]+)([^?#]*)/.exec(after ? url.slice(0, -after.length) : url) || [];
    var host = parts[1] || '';
    return (/(^|\.)googlevideo\.com$/i.test(host) ? '[video server]' : host + (parts[2] || '')) + after;
}

function decoded(url: string): string {
    try {
        return decodeURIComponent(url);
    } catch (e) {
        return '[link]';
    }
}

/** text without what a photo of it must not show: see this file's head. Applied as a line is noted, so the TV's
 * storage holds none of it either */
export function clean(text: string): string {
    return String(text)
        .replace(ESCAPED, '/')
        .replace(ENCODED, decoded)
        .replace(LINK, link)
        .replace(SERVER, '[video server]')
        .replace(HEADER, '$1: …')
        .replace(PAIR, '$1=…')
        .replace(FIELD, '"$1":"…"')
        .replace(BEARER, 'Bearer …')
        .replace(OAUTH, '[token]')
        .replace(COOKIE, '$1=…')
        // (a picture's name@2x.png is none)
        .replace(MAIL, function (mail) { return /@\dx\.\w+$/.test(mail) ? mail : '[e-mail]'; })
        .replace(HANDLE, '$1@…')
        .replace(CODE, '[code]')
        .replace(IP4, '[ip]')
        .replace(IP6, '[ip]')
        .replace(CHANNEL, '[channel]')
        // (a playlist's id has small letters: YouTube's words in capitals are none)
        .replace(PLAYLIST, function (id) { return /[a-z]/.test(id) ? '[playlist]' : id; })
        .replace(LONG, function (blob) { return WORD.test(blob) ? blob : '[…]'; });
}
