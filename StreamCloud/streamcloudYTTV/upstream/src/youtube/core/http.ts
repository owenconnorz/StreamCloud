// Minimal JSON (and bytes: getBytes) over XMLHttpRequest (Chrome 38 has no fetch). Parsed with the
// browser's own JSON.parse: this app loads no polyfills.

import { problemOf } from './problems.js';

export interface HttpError {
    status: number;
    url: string;
    message: string;
    /** The response text of an error reply (OAuth errors come as JSON) */
    body: string;
}

/** The services whose 404 says "nothing here", which is no failure: SponsorBlock without segments for a video (at
 * ajay.app, or its other host), DeArrow without a title or picture submitted for it */
var NOTHING = /^https?:\/\/(?:[\w.-]*ajay\.app|sponsorblock\.inf\.re)\//;
/** The addresses asked only to learn whether the line answers (player/networks.ts): one not answering is what is
 * measured, said once by the page's head ("the line is down") and not at every probe */
var PROBE = /\/generate_204$/;

/** A request that failed, noted where it was sent (the Error log: its site and path, its status and what came, or
 * that nothing came), whatever its caller does about it: as what the app may work around, the line's as less. Not
 * what is no failure: a request the app let go itself (ABORTED), a service's "nothing here" (NOTHING). e back */
function failedAt(e: HttpError): HttpError {
    if (e.message !== ABORTED && !(e.status === 404 && NOTHING.test(e.url)) && !PROBE.test(e.url)) {
        problemOf(e.status ? 'warn' : 'info', 'request', e.url, e);
    }
    return e;
}

/** An empty body gives null (some APIs answer "nothing" that way). again: sent once more where no answer came at all
 * (send) */
export function getJson<T>(url: string, timeoutMs?: number, headers?: { [name: string]: string }, again?: boolean): Promise<T> {
    return send('GET', url, null, headers, timeoutMs, undefined, again).then(function (text) {
        return parse<T>(text, url);
    });
}

export function getText(url: string, timeoutMs?: number): Promise<string> {
    return send('GET', url, null, undefined, timeoutMs);
}

/** POST a form (application/x-www-form-urlencoded), JSON back */
export function postForm<T>(url: string, fields: { [name: string]: string }): Promise<T> {
    var parts: string[] = [];
    for (var name in fields) {
        parts.push(encodeURIComponent(name) + '=' + encodeURIComponent(fields[name]));
    }
    return send('POST', url, parts.join('&'), { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' })
        .then(function (text) { return parse<T>(text, url); });
}

/** POST JSON, JSON back. as: a name the request can be aborted by while it is on its way (abortSent) */
export function postJson<T>(url: string, body: unknown, headers?: { [name: string]: string }, as?: string): Promise<T> {
    var all: { [name: string]: string } = { 'Content-Type': 'application/json', Accept: 'application/json' };
    for (var name in headers) {
        all[name] = headers[name];
    }
    return send('POST', url, JSON.stringify(body), all, undefined, as).then(function (text) { return parse<T>(text, url); });
}

/** The requests on their way that were sent under a name */
var named: { as: string; xhr: XMLHttpRequest }[] = [];
/** What an aborted request (abortSent) rejects with: an HttpError of this message */
export var ABORTED = 'aborted';

/** Aborts the requests on their way that were sent as name (postJson): each rejects with an HttpError ABORTED */
export function abortSent(name: string): void {
    var mine = named.filter(function (n) { return n.as === name; });
    named = named.filter(function (n) { return n.as !== name; });
    for (var i = 0; i < mine.length; i++) {
        mine[i].xhr.abort();
    }
}

/** POST JSON, the reply as text (for reading a part of a big reply without parsing it all) */
export function postText(url: string, body: unknown, headers?: { [name: string]: string }): Promise<string> {
    var all: { [name: string]: string } = { 'Content-Type': 'application/json' };
    for (var name in headers) {
        all[name] = headers[name];
    }
    return send('POST', url, JSON.stringify(body), all);
}

/** PUT or DELETE without a body; the reply body is ignored */
export function sendRequest(method: string, url: string, headers?: { [name: string]: string }): Promise<void> {
    return send(method, url, null, headers).then(function () {
        return undefined;
    });
}

/** A GET's reply as bytes, at most maxBytes (more: dropped as soon as the download passes it, an HttpError 'too big') */
export function getBytes(url: string, timeoutMs: number, maxBytes: number): Promise<ArrayBuffer> {
    return new Promise<ArrayBuffer>(function (resolve, reject) {
        var xhr = new XMLHttpRequest();
        var tooBig = function () {
            reject(failedAt({ status: 0, url: url, message: 'too big', body: '' }));
        };
        xhr.open('GET', url, true);
        xhr.timeout = timeoutMs;
        xhr.responseType = 'arraybuffer';
        xhr.onprogress = function (e) {
            if (e.loaded > maxBytes || e.lengthComputable && e.total > maxBytes) {
                xhr.abort();
                tooBig();
            }
        };
        xhr.onload = function () {
            var data = xhr.response as ArrayBuffer | null;
            if (xhr.status < 200 || xhr.status >= 300 || !data) {
                reject(failedAt({ status: xhr.status, url: url, message: 'HTTP ' + xhr.status, body: '' }));
            } else if (data.byteLength > maxBytes) {
                tooBig();
            } else {
                resolve(data);
            }
        };
        xhr.onerror = function () {
            reject(failedAt({ status: 0, url: url, message: 'network error', body: '' }));
        };
        xhr.ontimeout = function () {
            reject(failedAt({ status: 0, url: url, message: 'timeout', body: '' }));
        };
        xhr.send(null);
    });
}

/** The JSON body of an error reply, or null */
export function errorBody<T>(e: HttpError): T | null {
    try {
        return e && e.body ? JSON.parse(e.body) as T : null;
    } catch (err) {
        return null;
    }
}

/** A reply's JSON (empty: null; not JSON: an HttpError) */
export function parse<T>(text: string, url: string): T {
    if (!text) {
        return null as unknown as T;
    }
    try {
        return JSON.parse(text) as T;
    } catch (e) {
        throw failedAt({ status: 200, url: url, message: 'invalid JSON', body: '' });
    }
}

/** A request that got no answer at all, sent once more where its caller asks for it (again) before it counts as
 * failed. The TV's connections to a server go stale while they lie idle, and its engine learns of a dead one only as
 * a request goes out on it: on the 2017 TV (2026-12-01), after 31 idle minutes five of eight requests sent at once to
 * one server failed within 70 ms, and the same eight were answered 1.5 s later. Once, so nothing asks without an
 * end; only for a network error (a time-out reached the server, which did not answer in time; an abort is the app's
 * own). What the second try brings is the request's answer or failure: a first try mended so is no failure and is
 * not noted. Asked for by the callers whose request is safe to repeat and has no other way round (api/dearrow.ts);
 * not the rule for all: the version check and the pictures have ways of their own for a request that got nowhere */
function send(method: string, url: string, body: string | null, headers?: { [name: string]: string }, timeoutMs?: number, as?: string, again?: boolean): Promise<string> {
    return new Promise<string>(function (resolve, reject) {
        var xhr = new XMLHttpRequest();
        // (no longer on its way: not one abortSent finds)
        var over = function (): void {
            if (as) {
                named = named.filter(function (n) { return n.xhr !== xhr; });
            }
        };
        var unanswered = function (message: string): void {
            over();
            reject(failedAt({ status: 0, url: url, message: message, body: '' }));
        };
        xhr.open(method, url, true);
        xhr.timeout = timeoutMs || 10000;
        for (var name in headers) {
            xhr.setRequestHeader(name, headers[name]);
        }
        xhr.onload = function () {
            over();
            if (xhr.status >= 200 && xhr.status < 300) {
                resolve(xhr.responseText);
            } else {
                reject(failedAt({ status: xhr.status, url: url, message: 'HTTP ' + xhr.status, body: xhr.responseText }));
            }
        };
        xhr.onerror = function () {
            if (again) {
                over();
                resolve(send(method, url, body, headers, timeoutMs, as));
                return;
            }
            unanswered('network error');
        };
        xhr.ontimeout = function () { unanswered('timeout'); };
        xhr.onabort = function () { unanswered(ABORTED); };
        if (as) {
            named.push({ as: as, xhr: xhr });
        }
        xhr.send(body);
    });
}

/** A query string's fields (a=1&b=2; '+' as a space), each decoded once; a malformed one skipped (Cast's lounge
 * messages, a signed address's signatureCipher: api/streams.ts) */
export function query(text: string): { [name: string]: string } {
    var out: { [name: string]: string } = {};
    text.split('&').forEach(function (part) {
        var at = part.indexOf('=');
        if (at > 0) {
            try {
                out[decodeURIComponent(part.slice(0, at))] = decodeURIComponent(part.slice(at + 1).replace(/\+/g, ' '));
            } catch (e) {
                // Malformed: skipped
            }
        }
    });
    return out;
}
