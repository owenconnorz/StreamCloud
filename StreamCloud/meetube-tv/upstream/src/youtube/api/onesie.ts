// YouTube's Onesie, as its TV player starts a signed-in video (its player script, read 2026-11-07; LuanRT's googlevideo
// onesie example): the player request goes encrypted inside one POST to a video server's /initplayback, which answers
// (UMP) with the player response; asked with no media here (the engine fetches that). A way innertube sends a request
// (onesie: youtube.ts Via), so its renewal of a refused token and its retry with fresh client details apply. The key
// and the request's address come from YouTube's TV config (onesieHotConfig: a client key, its copy encrypted for the
// server, for 6 hours), else from its Android app's config (the same server's key, for 72 hours: a webOS 2 TV's TV
// config came without one, GitHub issue 12), the server from Google's redirector (kept SERVER_MS); both are kept over
// the app's starts (KEPT_KEY: a start asks neither while they last) and dropped when a request through them fails. The
// inner request carries the sign-in as its Authorization header and a user agent of its own (api/streams.ts: a
// request from the page cannot set one). AES-128-CTR in plain JS (api/aes.ts: this TV's Web Crypto has none),
// HMAC-SHA256 by Web Crypto (in plain JS on webOS TV 2.x's engine, which has none: api/sha256.ts).

import { problem } from '../core/problems.js';
import { forget, load, save } from '../core/store.js';
import { aesCtr } from './aes.js';
import { hmacSigner } from './sha256.js';
import { base64, base64Bytes, bytes, fields, num, umpParts, Writer } from './sabr.js';
import { answer, lostToLine, noAnswer, Via, youtubePage } from './youtube.js';

/** YouTube's TV config (its app asks it at each start), whose living-room player config holds the hot config */
var CONFIG_PATH = '/tv_config?action_get_config=true&client=lb4&theme=cl';
/** The player config whose hot config is taken first (any other's serves: one key for every player) */
var LIVING_ROOM = 'WEB_PLAYER_CONTEXT_CONFIG_ID_LIVING_ROOM_WATCH';
/** YouTube's Android app's config, asked where the TV config has no key: its hot config (protobuf) holds media's
 * (MEDIA_HOT), whose Onesie part (ONESIE_HOT) has the client key (1), its copy for the server (2) and its life (3, s).
 * Seen 2026-12-01: the same server key's id as the TV config's, 72 hours; an Onesie request with it and no stream
 * config answered as with the TV's */
var ANDROID_CONFIG = '/youtubei/v1/config?prettyPrint=false';
var ANDROID = { clientName: 'ANDROID', clientVersion: '21.26.364', androidSdkVersion: 30, osName: 'Android', osVersion: '11', hl: 'en' };
var ANDROID_NAME = '3';
var MEDIA_HOT = 138536474;
var ONESIE_HOT = 146311580;
/** The request's address as YouTube's TV config names it (2026-12-01), for a key from the Android config */
var TV_BASE = '/initplayback?source=youtube&oeis=1&c=TVHTML5&oad=3200&ovd=3200&oaad=3200&oavd=3200&ocs=700&oewis=1&oputc=1&msp=1&odepv=1&epbp=1';
/** Where the key and the server are kept over the app's starts (the TV's: the same whoever watches) */
var KEPT_KEY = 'youtube.onesie';
/** The inner request's address, as YouTube's TV player names it */
var PLAYER_URL = 'https://youtubei.googleapis.com/youtubei/v1/player';
/** The key is taken anew this long before it expires (ms; at most half its life) */
var KEY_MARGIN_MS = 30 * 60 * 1000;
/** A config without a key is asked again only after this (ms; its shape changed: not on every start) */
var NO_KEY_MS = 10 * 60 * 1000;
/** The redirector's server is kept this long (ms; YouTube's player keeps its last one 10 days) */
var SERVER_MS = 6 * 3600 * 1000;
/** UMP parts and the Onesie header's type for the player response */
var ONESIE_HEADER = 10;
var ONESIE_DATA = 11;
var PLAYER_RESPONSE = 0;

interface HotConfig {
    aesKey: Uint8Array;
    /** Signs with the HMAC key */
    sign: (data: Uint8Array) => Promise<Uint8Array>;
    encryptedKey: Uint8Array;
    ustreamer: Uint8Array;
    baseUrl: string;
}

/** A hot config as kept (KEPT_KEY): the client key, its copy for the server and the stream config (base64), the
 * request's address, and until when it is used (ms); the server the redirector named for it, and when */
export interface Kept {
    key: string;
    encrypted: string;
    ustreamer: string;
    baseUrl: string;
    until: number;
    server?: string;
    serverAt?: number;
}

var hot: Promise<HotConfig> | null = null;
var hotUntil = 0;
/** The video server in use: for which request address, its address once named (got), and when it was asked */
interface Server {
    base: string;
    url: Promise<string>;
    at: number;
    got?: string;
}
var server: Server | null = null;

/** Drops the kept hot config and server (a restart of YouTube's page, as its app's restart asks them again) */
export function forgetOnesie(): void {
    hot = null;
    hotUntil = 0;
    server = null;
    forget(KEPT_KEY);
}

/** The hot config and the server ready (asked beside what else a start needs) */
export function prepareOnesie(): Promise<void> {
    return hotConfig().then(function (h) { return serverFor(h.baseUrl); }).then(function () { return undefined; });
}

/** Where a request's time went, for the play log (api/streams.ts: an account's streams request told step by step):
 * when it came here to be sent (the sign-in and the client's details read by then), was sent (sealed and signed)
 * and answered (ms, Date.now(); a request asked again: the last), the answer's size (bytes), and how long its
 * decrypting kept the page's thread and its text took the browser (ms) */
export interface AskTimes {
    asked: number;
    sent: number;
    answered: number;
    bytes: number;
    plainMs: number;
    textMs: number;
}

/** Onesie as a way to send the player request (youtube.ts Via), as client as: its fields, and its user agent inside;
 * times: filled with where the request's time went */
export function onesie(as: { [field: string]: string }, times: AskTimes): Via {
    return { as: as, send: function (w, path, json, headers) { return ask(w, json, headers, as, times); } };
}

/** The hot config: the one kept while its key lasts (over the app's starts too; a damaged one forgotten), else asked
 * (anyKey). Asked anew next time where that failed for its line or a server error; where the configs answered without
 * one (no key, refused, unreadable), after NO_KEY_MS. An ask overtaken by another (forgetOnesie) changes nothing when it
 * settles */
function hotConfig(): Promise<HotConfig> {
    if (!hot || Date.now() > hotUntil) {
        var kept = load<Kept>(KEPT_KEY);
        var made = kept && Date.now() < kept.until ? madeOf(kept) : null;
        if (kept && made) {
            hotUntil = kept.until;
            hot = Promise.resolve(made);
            if (kept.server && !server) {
                server = { base: kept.baseUrl, url: Promise.resolve(kept.server), at: kept.serverAt || 0, got: kept.server };
            }
            return hot;
        }
        if (kept) {
            forget(KEPT_KEY);
        }
        // (Infinity: being asked)
        hotUntil = Infinity;
        var asked = hot = youtubePage().then(anyKey).then(function (k) {
            if (hot === asked) {
                hotUntil = k.until;
                // (a new key for the same address keeps the server in use: the next start asks no redirector)
                if (server && server.base === k.baseUrl && server.got) {
                    k.server = server.got;
                    k.serverAt = server.at;
                }
                save(KEPT_KEY, k);
            }
            return madeOf(k) as HotConfig;
        });
        asked.then(null, function (e: Error & { noKey?: boolean }) {
            if (hot === asked) {
                hot = e.noKey ? hot : null;
                hotUntil = e.noKey ? Date.now() + NO_KEY_MS : 0;
            }
        });
    }
    return hot;
}

/** The TV config's key, else the Android config's where the TV config answered without one; rejects with noKey where
 * both answered without one (passing: not where either had no answer or a server error) */
function anyKey(w: Window): Promise<Kept> {
    return tvKey(w).then(null, function (tv: Error) {
        if (passing(tv)) {
            throw new Error('no Onesie key (TV config: ' + tv.message + ')');
        }
        return androidKey(w).then(function (k) {
            problem('info', 'streams', 'Onesie: YouTube\'s TV config gave no key (' + tv.message + '): its Android config\'s is used');
            return k;
        }, function (android: Error) {
            var none = new Error('no Onesie key (TV config: ' + tv.message + '; Android config: ' + android.message + ')') as Error & { noKey: boolean };
            none.noKey = !passing(android);
            throw none;
        });
    });
}

/** A config's failure that may pass: no answer, or a server error */
function passing(e: Error): boolean {
    return /^HTTP 5/.test(e.message) || noAnswer(e);
}

/** A config's answer without a key */
var NO_KEY = 'no key';

/** The TV config's hot config */
function tvKey(w: Window): Promise<Kept> {
    return answer(w, 'GET', CONFIG_PATH, null, {}, false, true).then(read(tvConfigKey));
}

/** The Android config's hot config */
function androidKey(w: Window): Promise<Kept> {
    return answer(w, 'POST', ANDROID_CONFIG, JSON.stringify({ context: { client: ANDROID } }),
        { 'Content-Type': 'application/json', 'X-YouTube-Client-Name': ANDROID_NAME, 'X-YouTube-Client-Version': ANDROID.clientVersion }, false, true).then(read(androidConfigKey));
}

/** A config's reply read by parse ('HTTP <status>' where it is not 200) */
function read(parse: (text: string) => Kept): (r: { status: number; text: string }) => Kept {
    return function (r) {
        if (r.status !== 200) {
            throw new Error('HTTP ' + r.status);
        }
        return parse(r.text);
    };
}

/** For tests on a TV (debug.ts): what each source gives through the page, its key's life left (h) or why none; keep:
 * that source's key kept in place of any (the app's next start uses it) */
export function keySources(keep?: string): Promise<{ [source: string]: string }> {
    var out: { [source: string]: string } = {};
    var told = function (source: string, asked: Promise<Kept>): Promise<void> {
        return asked.then(function (k) {
            out[source] = 'key, ' + Math.round((k.until - Date.now()) / 360000) / 10 + ' h';
            if (keep === source) {
                save(KEPT_KEY, k);
            }
        }, function (e: Error) {
            out[source] = e.message;
        });
    };
    return youtubePage().then(function (w) {
        return Promise.all([told('tv', tvKey(w)), told('android', androidKey(w))]);
    }).then(function () { return out; });
}

/** The hot config in the TV config's text: the living-room player's, else any other player's; throws NO_KEY */
export function tvConfigKey(text: string): Kept {
    var players = (JSON.parse(text.replace(/^\)\]\}'\s*/, '')) || {}).webPlayerContextConfig || {};
    var names = [LIVING_ROOM].concat(Object.keys(players));
    for (var i = 0; i < names.length; i++) {
        var h = players[names[i]] && players[names[i]].onesieHotConfig;
        var k = h && keptOf(h.clientKey, h.encryptedClientKey, h.onesieUstreamerConfig || '', h.baseUrl || '', +h.keyExpiresInSeconds);
        if (k) {
            return k;
        }
    }
    throw new Error(NO_KEY);
}

/** The hot config in the Android config's text (no stream config; the TV config's request address); throws NO_KEY */
export function androidConfigKey(text: string): Kept {
    var group = ((JSON.parse(text) || {}).responseContext || {}).globalConfigGroup || {};
    var media = group.bytesSerializedHotConfigGroup ? bytes(fields(base64Bytes(group.bytesSerializedHotConfigGroup)), MEDIA_HOT) : null;
    var h = media ? bytes(fields(media), ONESIE_HOT) : null;
    var f = h ? fields(h) : {};
    var key = bytes(f, 1);
    var encrypted = bytes(f, 2);
    var k = key && encrypted ? keptOf(base64(key), base64(encrypted), '', TV_BASE, num(f, 3)) : null;
    if (!k) {
        throw new Error(NO_KEY);
    }
    return k;
}

/** A hot config to keep (null: no usable key in it): used until shortly before its key expires (life: s, 6 hours
 * where not named) */
function keptOf(key: string, encrypted: string, ustreamer: string, baseUrl: string, life: number): Kept | null {
    if (!key || !encrypted || !baseUrl || base64Bytes(key).length !== 32) {
        return null;
    }
    var ms = (life || 21600) * 1000;
    return { key: key, encrypted: encrypted, ustreamer: ustreamer, baseUrl: baseUrl, until: Date.now() + ms - Math.min(KEY_MARGIN_MS, ms / 2) };
}

/** The hot config a kept one makes (null: not usable, as a damaged record) */
function madeOf(k: Kept): HotConfig | null {
    try {
        var key = base64Bytes(k.key);
        if (key.length !== 32 || !k.encrypted || !k.baseUrl) {
            return null;
        }
        return { aesKey: key.subarray(0, 16), sign: hmacSigner(key.subarray(16, 32)), encryptedKey: base64Bytes(k.encrypted), ustreamer: base64Bytes(k.ustreamer || ''), baseUrl: k.baseUrl };
    } catch (e) {
        return null;
    }
}

/** The video server for this TV's network, kept (SERVER_MS, over the app's starts too, with the hot config it was
 * asked for) or as Google's redirector names it (YouTube's player asks it when it has none kept): its address with
 * the redirector's ms and mm */
function serverFor(baseUrl: string): Promise<string> {
    if (!server || server.base !== baseUrl || Date.now() - server.at > SERVER_MS) {
        var asked = youtubePage().then(function (w) {
            return answer(w, 'GET', 'https://redirector.googlevideo.com' + baseUrl + '&alr=yes&id=' + Math.floor(Math.random() * 100000), null, {}, false, true);
        }).then(function (r) {
            var to = r.text.replace(/\s+/g, '');
            var host = (/^https?:\/\/([^\/?#]+)/.exec(to) || [])[1] || '';
            if (r.status !== 200 || !/(\.c\.youtube\.com|\.googlevideo\.com)$/.test(host)) {
                throw new Error('Onesie: no server (HTTP ' + r.status + ')');
            }
            var extra = '';
            ['ms', 'mm'].forEach(function (name) {
                var v = new RegExp('[?&]' + name + '=([^&]*)').exec(to);
                if (v) {
                    extra += '&' + name + '=' + v[1];
                }
            });
            return 'https://' + host + baseUrl.replace(/([?&])(oad|ovd|oaad|oavd)=[^&]*/g, '$1$2=0') + extra;
        });
        var at = Date.now();
        var now: Server = server = { base: baseUrl, url: asked, at: at };
        asked.then(function (url) {
            if (server !== now) {
                return;
            }
            now.got = url;
            var k = load<Kept>(KEPT_KEY);
            if (k && k.baseUrl === baseUrl) {
                k.server = url;
                k.serverAt = at;
                save(KEPT_KEY, k);
            }
        }, function () { drop(asked); });
    }
    return server.url;
}

/** Forgets the server (and the hot config: its key may be the cause) a request through them failed with, kept ones
 * too */
function drop(used: Promise<string>, config?: boolean): void {
    if (!server || server.url !== used) {
        return;
    }
    if (config) {
        forgetOnesie();
        return;
    }
    server = null;
    var k = load<Kept>(KEPT_KEY);
    if (k && k.server) {
        delete k.server;
        delete k.serverAt;
        save(KEPT_KEY, k);
    }
}

/** The player request (json, with its headers) sent by Onesie as client as: the player response's text; rejects as the
 * page's requests do (youtube.ts Via) */
function ask(w: Window, json: string, headers: { [name: string]: string }, as: { [field: string]: string }, times: AskTimes): Promise<string> {
    times.asked = Date.now();
    return hotConfig().then(function (h) {
        var used = serverFor(h.baseUrl);
        return used.then(function (base) {
            var body = JSON.parse(json);
            var inner = new Writer().string(1, PLAYER_URL);
            // (as YouTube's TV player names them: no client name or version)
            var all: { [name: string]: string } = { 'User-Agent': as.userAgent || '' };
            for (var name in headers) {
                if (!/^X-YouTube-Client-/.test(name)) {
                    all[name] = headers[name];
                }
            }
            for (var n in all) {
                inner.message(2, new Writer().string(1, n).string(2, all[n]));
            }
            inner.string(3, json);
            var iv = new Uint8Array(16);
            crypto.getRandomValues(iv);
            var sealed = aesCtr(h.aesKey, iv, new Uint8Array(inner.bytes));
            var signed = new Uint8Array(sealed.length + 16);
            signed.set(sealed, 0);
            signed.set(iv, sealed.length);
            return h.sign(signed).then(function (mac) {
                var info = new Writer().string(12, as.deviceMake || '').string(13, as.deviceModel || '').varint(16, 7).string(17, as.clientVersion || '')
                    .string(18, as.osName || '').string(19, as.osVersion || '');
                var innertube = new Writer().data(2, sealed).data(5, h.encryptedKey).data(6, iv).data(7, mac).varint(10, 1).varint(13, 1).varint(17, 1);
                var request = new Writer().message(2, new Writer().varint(28, 0)).message(3, innertube).data(4, h.ustreamer)
                    .message(10, new Writer().message(1, info));
                var url = base + '&id=' + hex(base64Bytes(String(body.videoId)).subarray(0, 8)) + '&cpn=' + encodeURIComponent(String(body.cpn || '')) + '&opr=1&por=1&rn=1';
                times.sent = Date.now();
                return answer(w, 'POST', url, new Uint8Array(request.bytes), { 'Content-Type': 'text/plain' }, true);
            }).then(function (r) {
                var got = Date.now();
                if (r.status !== 200) {
                    // (a server error asked again: streams.ts unanswered)
                    throw new Error('HTTP ' + r.status);
                }
                var res = playerResponse(new Uint8Array(r.data as ArrayBuffer), h.aesKey);
                if (res.proxy !== 1) {
                    throw new Error('Onesie: proxy ' + res.proxy);
                }
                if (res.status !== 200) {
                    // (as the page's: innertube renews a refused token, or asks with fresh client details)
                    var refusal = new Error('YouTube answered ' + res.status) as Error & { status: number };
                    refusal.status = res.status;
                    throw refusal;
                }
                var plain = Date.now();
                times.answered = got;
                times.bytes = (r.data as ArrayBuffer).byteLength;
                times.plainMs = plain - got;
                return textOf(res.body).then(function (text) {
                    times.textMs = Date.now() - plain;
                    return text;
                });
            }).then(null, function (e: Error & { status?: number }) {
                // (YouTube's own refusal through them is no reason to drop them, nor no answer while the line is down,
                // which is the line's: kept, the line's return asks through them at once, with no redirector first; the
                // media server refusing the request, or a reply not made with the key, drops the key too: a kept one
                // would be used for hours)
                if (!e.status && !lostToLine(e)) {
                    drop(used, /proxy|player response|^HTTP 4/.test(e.message));
                }
                throw e;
            });
        });
    });
}

function hex(b: Uint8Array): string {
    var out = '';
    for (var i = 0; i < b.length; i++) {
        out += (b[i] < 16 ? '0' : '') + b[i].toString(16);
    }
    return out;
}

/** UTF-8 bytes as text, by the browser (a reply of hundreds of KB: decoding it in JS takes this TV ~0.2-0.4 s): its
 * decoder where it has one (in the same turn), else a file reader (webOS TV 1.x-2.x: the text in a later turn) */
export function textOf(b: Uint8Array): Promise<string> {
    if (typeof TextDecoder === 'function') {
        return Promise.resolve(new TextDecoder('utf-8').decode(b));
    }
    return new Promise<string>(function (resolve, reject) {
        var reader = new FileReader();
        reader.onload = function () { resolve(reader.result as string); };
        reader.onerror = function () { reject(new Error('Onesie: no player response text')); };
        reader.readAsText(new Blob([b]));
    });
}

/** The player response in an /initplayback reply: the data after the player response's header (its parts joined),
 * decrypted unless the header says it is not, an OnesieInnertubeResponse: its proxy status, HTTP status and body */
export function playerResponse(reply: Uint8Array, aesKey: Uint8Array): { proxy: number; status: number; body: Uint8Array } {
    var header: { [field: number]: (number | Uint8Array)[] } | null = null;
    var data: Uint8Array[] = [];
    var size = 0;
    var parts = umpParts(reply);
    for (var i = 0; i < parts.length; i++) {
        var p = parts[i];
        if (p.type === ONESIE_HEADER) {
            if (data.length) {
                break;
            }
            header = num(fields(p.data), 1) === PLAYER_RESPONSE ? fields(p.data) : null;
        } else if (p.type === ONESIE_DATA && header) {
            data.push(p.data);
            size += p.data.length;
        }
    }
    if (!header || !data.length) {
        throw new Error('Onesie: no player response (parts ' + parts.map(function (part) { return part.type; }).join(',') + ')');
    }
    var all = data.length === 1 ? data[0] : new Uint8Array(size);
    if (data.length > 1) {
        for (var at = 0, k = 0; k < data.length; k++) {
            all.set(data[k], at);
            at += data[k].length;
        }
    }
    var crypt = fields(bytes(header, 4) || new Uint8Array(0));
    var plain = num(crypt, 7) ? all : aesCtr(aesKey, bytes(crypt, 5) || new Uint8Array(16), all);
    var res = fields(plain);
    return { proxy: num(res, 1), status: num(res, 2), body: bytes(res, 4) || new Uint8Array(0) };
}
