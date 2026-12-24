// YouTube's TV player script (its classic variant of the build its /tv page
// names, 2.5 MB: the one its TV app runs on a Samsung TV, which the signed-in
// player request is made as: api/streams.ts SIGNED_IN_AS), for what SABR
// streams need: the n transform (the stream URL's n parameter must be
// transformed, else the video servers answer 403) and the signature timestamp.
// The script is obfuscated (names, numbers and string order
// change per version; functions branch on XORed numbers), so the transform
// is found by stable patterns: the string table containing "n", the place n
// is read from a URL and passed to a function with two XORed numbers, and in
// that function the call that computes the new n. The script runs in a
// worker (window stubbed) with one line appended that exposes that call via
// messages. In a page frame it blocks the app ~1.8 s on the TV; in a worker
// only ~0.2 s. The worker holds ~45 MB: on a TV with little memory it is
// dropped IDLE_MS after the last use, or after the player closed if that is
// later (holdScript); on any other it stays while the app is in front, and is
// dropped IDLE_MS after the app left the screen (keepsScript, idles). In a
// script without that shape the line appended uses the script's stream URL
// builder, found and called as yt-dlp's solver does it
// (urlBuilders). If both fail, it is the code yt-dlp's solver makes to
// compute n in that script: a job keeps it, made ES5 for old TVs, for each
// new TV player script (SOLVED's repository), so no app update
// is needed; the app keeps it too. If all fail, SABR is unavailable and the
// player carries on. The signature timestamp is handed out as soon as the
// script is read, so /player is asked while the script still starts in its
// worker; it is kept per build, so History's /player (api/streams.ts
// signedTracking) has it without running the script (playerSts).

import { getText } from '../core/http.js';
import { oldEngine } from '../core/platform.js';
import { load, save } from '../core/store.js';
import { note } from '../player/play-log.js';
import { answer, forgetTvPage, tvPage, youtubePage } from './youtube.js';

export interface PlayerScript {
    /** Transform a stream URL's n parameter */
    n: (v: string) => Promise<string>;
    /** A signed address's signature unscrambled (signatureCipher's s: copy-protected formats YouTube sends signed, label
     * music), through the script's stream URL builders as yt-dlp's solver asks it; rejects where this run gives none */
    sig: (s: string) => Promise<string>;
    /** signatureTimestamp for /player: the script version the URLs are made for */
    sts: number;
}

/** The worker's n transform, with the signature asked of the same worker (sig: rejects where the run gives none) */
type Transform = ((v: string) => Promise<string>) & { sig: (s: string) => Promise<string> };

/** The transform's location: the function name and its two arguments */
interface NTransform {
    fn: string;
    a: number;
    b: number;
}

/** The worker is dropped this long after its last use (where it is dropped at all: idles) */
var IDLE_MS = 60000;
/** Give up if the script has not run by then */
var RUN_MS = 20000;
/** An n asked of the worker gives up after this (also the self-test: a worker that hangs or died answers nothing) */
var ASK_MS = 5000;
/** A script it cannot use (another shape, or it does not run) is not tried again for this long: each use would fetch
 * and search its 2.5 MB again, and a run costs ~1.8 s and ~45 MB on the TV */
var FAILED_MS = 5 * 60000;
/** Where the solver job keeps its code for each script (players/<id>/<name>.js), tried in turn: GitHub itself
 * (fresh within minutes), then a CDN (it may lag hours behind a new version, but answers when GitHub does not) */
var SOLVED = ['https://raw.githubusercontent.com/aktiwers/bolli-solver/main/players/',
    'https://cdn.jsdelivr.net/gh/aktiwers/bolli-solver@main/players/'];
var SOLVED_MS = 20000;
/** The solver job's code for the scripts that last needed it (YouTube serves a few versions at once), kept across
 * starts so those skip the search and the download */
var KEPT_KEY = 'youtube.solved';
var KEPT_COUNT = 3;
/** The scripts' stream URL builders (urlBuilders: a scan of the whole script on the main thread, as the first video
 * starts), kept by script file as the solver's code is: worked out once a version */
var BUILDERS_KEY = 'youtube.builders';
/** The script path the last /tv page named: a cold start fetches it beside the page (the path seldom changes), and
 * takes it if the page names it too */
var PATH_KEY = 'youtube.playerPath';
/** The last build's signature timestamp ({ build, sts }), so it is known without its script (playerSts) */
var STS_KEY = 'youtube.playerSts';
/** The TV player script its /tv page names: /s/player/<id>/tv-player….vflset/<name>.js */
var PLAYER_PATH = /\/s\/player\/([\w-]+)\/tv-player[\w-]*\.vflset\/([\w-]+)\.js/;
/** The variant of the script used (the /tv page names the build; an LG TV's YouTube app runs another variant, tcl) */
var CLASSIC = 'tv-player-ias';
/** Stream URL builders tried at most, and how far back a block's start is looked for */
var BUILDERS_MAX = 8;
var BLOCK_SCAN = 20000;
/** The script's closure ends here: code added before it reaches the script's own names */
var END = '}).call(this);';
/** Window stubs for what the script reads while it runs in the worker (the transform needs none of them) */
var STUB = 'var window=self,top=self,parent=self;self.document={createElement:function(){return{style:{},setAttribute:function(){},' +
    'appendChild:function(){},getContext:function(){return null}}},documentElement:{style:{}},addEventListener:function(){},' +
    'getElementsByTagName:function(){return[]},querySelector:function(){return null},cookie:"",location:self.location,body:null,head:null};' +
    'var document=self.document;\n';
/** Appended: answers transform requests by message (s: a signature, self.__meetubeSig, where the run has it) and reports
 * once the script has run */
var TAIL = '\n;self.onmessage=function(e){var r;try{r={id:e.data.id,v:typeof e.data.s==="string"?self.__meetubeSig(e.data.s):self.__meetubeN(e.data.v)}}' +
    'catch(x){r={id:e.data.id,error:String(x)}}postMessage(r)};postMessage({ready:typeof self.__meetubeN});';

var script: Promise<PlayerScript> | null = null;
/** The script fetched early from the path last named (taken once; a module variable, so no closure keeps its text) */
var early: { path: string; got: Promise<{ status: number; text: string }> } | null = null;
var worker: Worker | null = null;
var idleTimer = 0;
/** The player is open: the script is not dropped (holdScript) */
var held = false;
/** Whether this TV has the memory to keep the script while the app is in front (keepsScript; null: not told) */
var roomy: (() => boolean) | null = null;
var kept: { file: string; code: string }[] = load<{ file: string; code: string }[]>(KEPT_KEY) || [];
var built: { file: string; names: string[] }[] = load<{ file: string; names: string[] }[]>(BUILDERS_KEY) || [];

/** Whether the script is at hand or on its way (asked for and not dropped since): a signed-in request then costs
 * its own round trip, not the script's 2.5 MB and its worker's start (~0.2 s of the page's thread) as well */
export function scriptAtHand(): boolean {
    return !!script;
}

/** The TV player script's signature timestamp, and its n transform (which waits for the script to run in its worker,
 * so /player can be asked meanwhile). Loaded on demand: again after a failed fetch, FAILED_MS after a script it cannot
 * use (another shape, or it does not run), or after being dropped IDLE_MS after its last use. */
export function playerScript(): Promise<PlayerScript> {
    clearTimeout(idleTimer);
    if (!script) {
        fetchEarly();
        var began = Date.now();
        var made: Promise<PlayerScript> = script = classicScript().then(function (c) {
            var file = c.build + '/' + CLASSIC + '.js';
            return scriptAt(c.w, c.path).then(function (r) {
                if (r.status !== 200) {
                    throw new Error('The TV player script: ' + r.status);
                }
                var js = r.text;
                var textAt = Date.now();
                // (the build's, kept from its first read, as playerSts takes it: the search runs through half the
                // script's 2.6 MB, 94 ms of the page's thread on the 2017 TV at every start of the script, 2026-12-10)
                var sts = keptSts(c.build);
                if (!sts) {
                    sts = stsIn(js);
                    keepSts(c.build, sts);
                }
                if (!sts) {
                    // (playerSts does not read it again either)
                    stsFailedAt = Date.now();
                }
                if (!sts || js.lastIndexOf(END) < 0) {
                    throw lasting('The TV player script has an unexpected shape');
                }
                var ran = runSoon(js, file, 'its text after ' + (textAt - began) + ' ms (' + Math.round(js.length / 1024) + ' KB), ' + (Date.now() - textAt));
                ran.then(null, function (e: Error) {
                    if (script === made) {
                        keepFailed(e);
                    }
                });
                return {
                    sts: sts,
                    n: function (v: string) { return ran.then(function (n) { return n(v); }); },
                    sig: function (s: string) { return ran.then(function (n) { return (n as Transform).sig(s); }); }
                };
            });
        });
        made.then(null, function (e: Error) {
            // A script of another shape waits as one that failed to run; one not fetched (the network) is asked again
            if (script === made) {
                early = null;
                if ((e as Error & { lasting?: boolean }).lasting) {
                    keepFailed(e);
                } else {
                    script = null;
                }
            }
        });
    }
    var asked = script;
    asked.then(function () {
        if (!held) {
            idleFrom(asked);
        }
    }, function () { return undefined; });
    return script;
}

/** While the player is open (on), the script is kept: each signed-in video would otherwise run it anew, a load of
 * ~45 MB and a wait at its start whenever the last one played longer than IDLE_MS. Closed, it is dropped IDLE_MS
 * later. */
export function holdScript(on: boolean): void {
    // (told at every start and as the player shows or hides: only a change counts, each call else put the idle end
    // off by IDLE_MS once more)
    if (held === on) {
        return;
    }
    held = on;
    clearTimeout(idleTimer);
    if (!on && script) {
        idleFrom(script);
    }
}

/** The player tells whether this TV has the memory to keep the script while the app is in front (when: asked each
 * time an idle end is decided, as a TV's room is learned while it plays; the player's own measure, player/room.ts
 * smallTv, which api/ does not read). Where it has, the app's leaving the screen drops the script IDLE_MS on (its
 * memory is another app's to have) and its coming back keeps it again; a TV without is left to its idle minute, which
 * the app's leaving or coming back does not start anew */
export function keepsScript(when: () => boolean): void {
    roomy = when;
    document.addEventListener('visibilitychange', function () {
        if (script && !held && when()) {
            clearTimeout(idleTimer);
            idleFrom(script);
        }
    });
}

/** Whether the script is dropped after idling: on a TV with little memory, and on any once the app has left the
 * screen. In front on a TV with room it stays: dropped after IDLE_MS, every start made a minute or more after the
 * last use ran it again, about 2.4 s more before the first media request (on the TV, 2026-12-08: that request left
 * 3.0 s after the start against 0.56 s with the script at hand), unless a tile's loading ahead had begun it. Its
 * memory is held anyway whenever a video plays, when the TV has the least to spare */
function idles(): boolean {
    return idlesWhen(roomy ? roomy() : null, document.hidden);
}

/** idles' rule: roomy as the player told it (null: not told), hidden: the app is not on the screen */
export function idlesWhen(roomy: boolean | null, hidden: boolean): boolean {
    return !roomy || hidden;
}

/** Drop asked IDLE_MS after it ran, where it is dropped (idles; only that one: a script that failed meanwhile keeps
 * its FAILED_MS) */
function idleFrom(asked: Promise<PlayerScript>): void {
    asked.then(function () {
        if (script === asked && !held) {
            clearTimeout(idleTimer);
            if (!idles()) {
                return;
            }
            idleTimer = setTimeout(function () {
                if (script === asked) {
                    drop();
                }
            }, IDLE_MS) as unknown as number;
        }
    }, function () { return undefined; });
}

/** The build the /tv page names and the path of its classic variant, whatever variant the page names (that a Samsung
 * TV runs: api/streams.ts SIGNED_IN_AS); none named (e.g. an interstitial): the next try asks for the page again */
function classicScript(): Promise<{ w: Window; build: string; path: string }> {
    return Promise.all<any>([tvPage(), youtubePage()]).then(function (got) {
        var found = PLAYER_PATH.exec(got[0].html);
        if (!found) {
            forgetTvPage();
            throw lasting('No TV player script');
        }
        return { w: got[1] as Window, build: found[1], path: '/s/player/' + found[1] + '/' + CLASSIC + '.vflset/' + CLASSIC + '.js' };
    });
}

/** The signature timestamp being read for playerSts (one read at a time), and when one last found none */
var stsAsked: Promise<number> | null = null;
var stsFailedAt = 0;

/** The signature timestamp of the classic script the /tv page names, without running it: the script's if it is loaded
 * (playerScript), else the one kept for that build, else read from the script (its 2.5 MB fetched and searched once
 * per build; not again for FAILED_MS after it had none) */
export function playerSts(): Promise<number> {
    return (script ? script.then(function (s) { return s.sts; }) : Promise.reject(null)).then(null, function () {
        if (Date.now() - stsFailedAt < FAILED_MS) {
            throw new Error('The TV player script: no signature timestamp');
        }
        if (!stsAsked) {
            var asked = stsAsked = classicScript().then(function (c) {
                return keptSts(c.build) || scriptAt(c.w, c.path).then(function (r) {
                    var sts = r.status === 200 ? stsIn(r.text) : 0;
                    if (!sts) {
                        throw lasting('The TV player script: no signature timestamp');
                    }
                    keepSts(c.build, sts);
                    return sts;
                });
            });
            // (a failure that stays as long as the script does is not asked again for a while; the network's is)
            asked.then(function () { stsAsked = null; }, function (e?: { lasting?: boolean }) {
                stsAsked = null;
                stsFailedAt = e && e.lasting ? Date.now() : 0;
            });
        }
        return stsAsked;
    });
}

/** The signature timestamp kept for build (0: none kept, or another build's) */
function keptSts(build: string): number {
    var known = load<{ build: string; sts: number }>(STS_KEY);
    return known && known.build === build && known.sts || 0;
}

/** Keeps build's signature timestamp (none: nothing; written only when it changed) */
function keepSts(build: string, sts: number): void {
    if (sts && keptSts(build) !== sts) {
        save(STS_KEY, { build: build, sts: sts });
    }
}

/** The signature timestamp in a script's text (0: none; as yt-dlp finds it: a space or the short name would not lose
 * it; a whole name, not the end of another) */
function stsIn(js: string): number {
    return +(/\b(?:signatureTimestamp|sts)\s*:\s*(\d{5,})/.exec(js) || [])[1] || 0;
}

/** Starts fetching the script at the path the last /tv page named, if any (the page is often not loaded yet: a cold
 * start then waits for the page only to confirm the path) */
function fetchEarly(): void {
    var path = load<string>(PATH_KEY);
    early = null;
    if (!path) {
        return;
    }
    var got = youtubePage().then(function (w) { return answer(w, 'GET', path as string, null, {}, false, true); });
    got.then(null, function () { return undefined; });
    early = { path: path, got: got };
}

/** The script at path (the one its /tv page names): the early fetch if that was for it (else asked now); the path kept
 * for the next cold start once its script came */
function scriptAt(w: Window, path: string): Promise<{ status: number; text: string }> {
    var e = early;
    early = null;
    var got = e && e.path === path ? e.got.then(null, function () { return answer(w, 'GET', path, null, {}, false, true); }) : answer(w, 'GET', path, null, {}, false, true);
    got.then(function (r) {
        if (r.status === 200 && load<string>(PATH_KEY) !== path) {
            save(PATH_KEY, path);
        }
    }, function () { return undefined; });
    return got;
}

/** A failure that stays as long as YouTube's script does (not the network's) */
function lasting(message: string): Error {
    var e = new Error(message) as Error & { lasting?: boolean };
    e.lasting = true;
    return e;
}

/** The script failed with e: kept for FAILED_MS */
function keepFailed(e: Error): void {
    var failed = script = Promise.reject(e);
    failed.then(null, function () { return undefined; });
    setTimeout(function () {
        if (script === failed) {
            script = null;
        }
    }, FAILED_MS);
}

/** run() a tick later, so /player is asked first (the search and the worker's start block a while). A function of its
 * own: inside playerScript the waiting closure would share n()'s scope, keeping the script's text (2.5 MB) alive as
 * long as the script is cached */
function runSoon(js: string, file: string, told: string): Promise<Transform> {
    return new Promise<void>(function (ok) { setTimeout(ok, 0); }).then(function () {
        var from = Date.now();
        var ran = run(js, file);
        var handed = Date.now();
        return timed(ran, file + ': ' + told + ' + ' + (handed - from) + ' ms of the page\'s thread to read it and to hand it to a worker', handed);
    });
}

/** The play log's line of a script's start once it runs: where its time went (said: its text's, and what the page's
 * own thread gave, to read the text once it came and, a tick later, to find its transform and hand it to a worker;
 * from: when it was handed over). The first start by the account's streams of a run waits for all of it (2.3 s of it
 * the run, on the 2017 TV); a function of its own, so that what waits keeps nothing of the script's text */
function timed(ran: Promise<Transform>, said: string, from: number): Promise<Transform> {
    return ran.then(function (n) {
        note('player script', said + ', run there in ' + (Date.now() - from) + ' ms');
        return n;
    });
}

/** The script running in its worker with its transform. The solver job's code kept for this script comes first: it
 * is kept only where the other ways failed for it, each a whole run in a worker (~1.8 s on the TV) */
function run(js: string, file: string): Promise<Transform> {
    return keptFor(file) ? fromJob(js, file).then(null, function () { return search(js, file); }) : search(js, file);
}

/** The solver job's code kept for a script (undefined: none) */
function keptFor(file: string): { file: string; code: string } | undefined {
    return kept.filter(function (k) { return k.file === file; })[0];
}

/** The transform found by its old shape, else through its stream URL builder as yt-dlp's solver finds it
 * (urlBuilders), else by the solver job's code for the script (file: <id>/<name>.js; kept from an earlier run: no
 * download) */
function search(js: string, file: string): Promise<Transform> {
    var found = findNTransform(js);
    // (the signature through the stream URL builders, beside whichever way gives n: copy-protected formats signed)
    var builders = buildersFor(js, file);
    var sig = builders.length ? sigExport(builders) : '';
    var own = found ? startTransform(atEnd(js, exportOf(found) + sig)) : Promise.reject(new Error('The n transform was not found'));
    return own.then(null, function (e: Error) {
        return builders.length ? startTransform(atEnd(js, builderExport(builders) + sig)) : Promise.reject(e);
    }).then(null, function (e: Error) {
        return fromJob(js, file).then(null, function (other: Error) {
            throw new Error(e.message + ' (solved: ' + other.message + ')');
        });
    });
}

/** The script's stream URL builders, kept by file (BUILDERS_KEY), else found now and kept */
function buildersFor(js: string, file: string): string[] {
    var known = built.filter(function (b) { return b.file === file; })[0];
    if (known) {
        return known.names;
    }
    var names = urlBuilders(js);
    built = [{ file: file, names: names }].concat(built.filter(function (b) { return b.file !== file; })).slice(0, KEPT_COUNT);
    save(BUILDERS_KEY, built);
    return names;
}

/** The script running with the solver job's code for it: kept, else downloaded (and kept once it runs) */
function fromJob(js: string, file: string): Promise<Transform> {
    var known = keptFor(file);
    if (known) {
        return startTransform(atEnd(js, known.code)).then(null, function (e: Error) {
            // Downloaded again next time
            kept = kept.filter(function (k) { return k !== known; });
            save(KEPT_KEY, kept);
            throw e;
        });
    }
    return solved(file).then(function (code) {
        return startTransform(atEnd(js, code)).then(function (n) {
            kept = [{ file: file, code: code }].concat(kept.filter(function (k) { return k.file !== file; })).slice(0, KEPT_COUNT);
            save(KEPT_KEY, kept);
            return n;
        });
    });
}

/** The solver job's code for a script, from GitHub, else from the CDN */
function solved(file: string): Promise<string> {
    return getText(SOLVED[0] + file, SOLVED_MS).then(null, function () {
        return getText(SOLVED[1] + file, SOLVED_MS);
    }).then(null, function (e) {
        throw new Error('not found: ' + e.message);
    });
}

/** The worker a script runs in, before the script: it takes the script's parts by message, joins them and runs them.
 * With the script in the worker's own Blob the page's thread made the browser's copy of it: for YouTube's 2.6 MB,
 * 88 ms and a frame of 90 ms on the 2017 TV, against 25 ms and no frame over 40 ms this way, the run over 0.1 s
 * sooner (2026-12-10, twice each in turn, the app idle on Home) */
var BOOT = 'self.onmessage=function(e){self.onmessage=null;(0,eval)(e.data.join(""))};';

/** Run a script (in parts) that sets self.__meetubeN in a worker and call the transform by message (checked to actually
 * change an n) */
export function startTransform(parts: string[]): Promise<Transform> {
    removeWorker();
    // (webOS TV 2.x's engine: promise.js first, as in the app, its own Promise too early for YouTube's code; and the
    // script in the worker's own Blob as it always was there: the other way is not measured on those engines)
    var old = oldEngine();
    var whole = (old ? [(window as unknown as { meetubePromise: string }).meetubePromise] : []).concat([STUB], parts, [TAIL]);
    var url = URL.createObjectURL(new Blob(old ? whole : [BOOT], { type: 'text/javascript' }));
    var w = worker = new Worker(url);
    if (!old) {
        w.postMessage(whole);
    }
    var asked: { [id: number]: (reply: { v?: string; error?: string; worker?: boolean }) => void } = {};
    var asks = 0;
    var started = false;
    // The worker failed (an ask got no reply, or it died): what waits is told; once started, it goes with its script
    // (the next use starts them again; kept, it would cost every video ASK_MS)
    var fail = function (message: string): void {
        for (var id in asked) {
            var told = asked[id];
            delete asked[id];
            told({ error: message, worker: true });
        }
        if (started && worker === w) {
            drop();
        }
    };
    var ask = function (v: string, signature: boolean): Promise<string> {
        return new Promise<string>(function (resolve, reject) {
            var id = ++asks;
            var timer = setTimeout(function () {
                // (not "did not answer": that is the network's, api/youtube.ts noAnswer, and this is the worker's)
                fail('The n transform gave no reply');
            }, ASK_MS);
            asked[id] = function (reply) {
                clearTimeout(timer);
                if (reply.error) {
                    // (a signature the script's own code failed on, as against the worker failing: api/streams.ts
                    // protectedBy tells them apart)
                    var e = new Error(reply.error) as Error & { signature?: boolean };
                    e.signature = signature && !reply.worker;
                    reject(e);
                } else {
                    resolve(String(reply.v));
                }
            };
            w.postMessage(signature ? { id: id, s: v } : { id: id, v: v });
        });
    };
    var n = function (v: string): Promise<string> { return ask(v, false); } as Transform;
    n.sig = function (s: string): Promise<string> { return ask(s, true); };
    var ran = new Promise<Transform>(function (resolve, reject) {
        // Ran, failed or timed out: its script URL goes
        var settle = function (): void {
            clearTimeout(timer);
            URL.revokeObjectURL(url);
        };
        var timer = setTimeout(function () {
            settle();
            reject(new Error('The TV player script did not run'));
        }, RUN_MS);
        w.onerror = function (e) {
            settle();
            var message = 'The TV player script failed: ' + e.message;
            reject(new Error(message));
            fail(message);
        };
        w.onmessage = function (e) {
            var d = e.data;
            if (d.ready === undefined) {
                var told = asked[d.id];
                delete asked[d.id];
                if (told) {
                    told(d);
                }
                return;
            }
            settle();
            if (d.ready !== 'function') {
                reject(new Error('The n transform did not run'));
                return;
            }
            n('abcdefghijklmnop').then(function (v) {
                if (v === 'abcdefghijklmnop') {
                    reject(new Error('The n transform did not run'));
                } else {
                    started = true;
                    resolve(n);
                }
            }, reject);
        };
    });
    ran.then(null, function () {
        if (worker === w) {
            removeWorker();
        }
    });
    return ran;
}

/** The script dropped (YouTube asked its TV app to restart): the next use reads the one the /tv page names then */
export function forgetScript(): void {
    early = null;
    drop();
}

/** Drop the script and free its worker's memory; the next use runs it again */
function drop(): void {
    removeWorker();
    script = null;
}

function removeWorker(): void {
    if (worker) {
        worker.terminate();
    }
    worker = null;
}

/** Locate the transform in the script (null: the script's structure has changed) */
export function findNTransform(js: string): NTransform | null {
    var table = /'use strict';var ([\w$]+)="((?:[^"\\]|\\.)*)"\.split\("(.)"\)/.exec(js);
    if (!table) {
        return null;
    }
    var h = esc(table[1]);
    var n = table[2].split(table[3]).indexOf('n');
    if (n < 0) {
        return null;
    }
    // n read from a URL and passed on: …[h[e^1315]][h[5]]||null)&&(f=sa(e^1310,e^7273,f,…
    var read = new RegExp('\\[' + h + '\\[(\\w)\\^\\d+\\]\\]\\[' + h + '\\[' + n + '\\]\\]\\|\\|null\\)&&\\((\\w)=([\\w$]+)\\(\\1\\^(\\d+),\\1\\^(\\d+),\\2,').exec(js);
    if (!read) {
        return null;
    }
    var outer = esc(read[3]);
    var key = (+read[4]) ^ (+read[5]);
    // In it: …=function(a,b,…){var k=b^a; … l=oa(k^6508,k^2395,c);d[h[k^6522]](h[5],l)
    var make = new RegExp('[,;\\s]' + outer + '=function\\((\\w),(\\w)[^)]*\\)\\{var (\\w)=(?:\\2\\^\\1|\\1\\^\\2);[\\s\\S]{0,600}?(\\w)=([\\w$]+)\\(\\3\\^(\\d+),\\3\\^(\\d+),\\w\\);\\w\\[' + h + '\\[\\3\\^\\d+\\]\\]\\(' + h + '\\[' + n + '\\],\\4\\)').exec(js);
    if (!make) {
        return null;
    }
    return { fn: make[5], a: key ^ (+make[6]), b: key ^ (+make[7]) };
}

/** The functions that make a stream URL object, by name, as yt-dlp's solver (github.com/yt-dlp/ejs) finds them: each
 * a function whose own body sets alr=yes on it, as a statement of its own ([]: none) */
export function urlBuilders(js: string): string[] {
    var out: string[] = [];
    var set = /[;{][\w$]+\.[\w$]+\("alr","yes"\)[;}]/g;
    var m: RegExpExecArray | null;
    while ((m = set.exec(js)) && out.length < BUILDERS_MAX) {
        var open = blockStart(js, m.index + 1);
        // The block must be the function's body: function name(…){ or name=function(…){
        var head = open < 0 ? null : /(?:function\s+([\w$]+)|([\w$][\w$.]*)\s*=\s*function)\s*\([^()]*\)\s*$/.exec(js.slice(Math.max(0, open - 200), open));
        var name = head && (head[1] || head[2]);
        if (name && out.indexOf(name) < 0) {
            out.push(name);
        }
    }
    return out;
}

/** Where the block holding position at opens (its unmatched "{" before it), within BLOCK_SCAN characters (-1: not
 * found); strings are stepped over */
function blockStart(js: string, at: number): number {
    var depth = 0;
    var stop = Math.max(0, at - BLOCK_SCAN);
    for (var i = at - 1; i >= stop; i--) {
        var c = js.charAt(i);
        if (c === '"' || c === '\'') {
            // Back to the string's opening quote (an escaped quote does not open it)
            for (i--; i >= stop && !(js.charAt(i) === c && !escaped(js, i)); i--) {
                // inside the string
            }
        } else if (c === '}') {
            depth++;
        } else if (c === '{') {
            if (!depth) {
                return i;
            }
            depth--;
        }
    }
    return -1;
}

/** Whether the character at i is escaped (an odd number of backslashes before it) */
function escaped(js: string, i: number): boolean {
    var n = 0;
    while (js.charAt(i - 1 - n) === '\\') {
        n++;
    }
    return n % 2 === 1;
}

/** Code that exposes the transform through the stream URL builders (tried in turn, as yt-dlp's solver does it): a URL
 * object made with n set, its first own method (not constructor, set, get or clone) run, its n read */
export function builderExport(names: string[]): string {
    return 'self.__meetubeN=function(n){var made=[' + names.map(function (name) { return 'function(){return ' + name + '}'; }).join(',') +
        '],why=null;for(var i=0;i<made.length;i++){try{var u=made[i]()("https://youtube.com/watch?v=yt","s",undefined);u.set("n",n);' +
        'var p=Object.getPrototypeOf(u),k=Object.keys(p).concat(Object.getOwnPropertyNames(p));for(var j=0;j<k.length;j++){' +
        'if(k[j]!=="constructor"&&k[j]!=="set"&&k[j]!=="get"&&k[j]!=="clone"){u[k[j]]();break}}var r=u.get("n");' +
        'if(r&&r!==n){return r}}catch(x){why=x}}throw why||new Error("n unchanged")};';
}

/** Code that exposes a signed address's signature unscrambled as self.__meetubeSig, through the stream URL builders as
 * yt-dlp's solver asks it: a URL object made with the scrambled value under the name "s", n set and its first own
 * method run (as builderExport), the value read back (105 characters in, 104 out on the TV, 2026-12-01) */
export function sigExport(names: string[]): string {
    return 'self.__meetubeSig=function(s){var made=[' + names.map(function (name) { return 'function(){return ' + name + '}'; }).join(',') +
        '],why=null;for(var i=0;i<made.length;i++){try{var u=made[i]()("https://youtube.com/watch?v=yt","s",encodeURIComponent(s));' +
        'u.set("n","abcdefghijklmnop");var p=Object.getPrototypeOf(u),k=Object.keys(p).concat(Object.getOwnPropertyNames(p));for(var j=0;j<k.length;j++){' +
        'if(k[j]!=="constructor"&&k[j]!=="set"&&k[j]!=="get"&&k[j]!=="clone"){u[k[j]]();break}}' +
        'var r=u.get("s");if(r){r=decodeURIComponent(r);if(r!==s){return r}}}catch(x){why=x}}throw why||new Error("signature unchanged")};';
}

/** Code that exposes the found transform as self.__meetubeN */
export function exportOf(t: NTransform): string {
    return 'self.__meetubeN=function(v){return ' + t.fn + '(' + t.a + ',' + t.b + ',v)};';
}

/** The script in parts with code added at the end of its closure (which run checks it has), where the script's own
 * names are in reach; parts, so the worker's Blob makes the one copy */
export function atEnd(js: string, code: string): string[] {
    var end = js.lastIndexOf(END);
    return [js.slice(0, end), ';', code, js.slice(end)];
}

function esc(name: string): string {
    return name.replace(/\$/g, '\\$');
}
