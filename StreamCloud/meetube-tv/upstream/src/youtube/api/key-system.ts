// Which key system plays copy-protected videos on this device, chosen once a run as the first protected reply comes:
// Widevine (Google's: VP9 and H.264, up to 4K; what YouTube's own app asks on LG and Android), else PlayReady
// (Microsoft's: YouTube names it for its H.264 formats and AAC sound alone, up to 1080p; LG's webOS has it, and where
// a TV's browser grants no Widevine, PlayReady may be granted). Asked through the standard key system interface (no
// licence asked, nothing sent: the browser's own answer), and on Android it is Android's own Widevine (android/
// native.ts). Where the standard interface grants none or is not there, the older prefixed one (Chrome 38's, on the
// video itself: player/keys.ts) is asked, by the video's canPlayType with the key system. On the 2017 LG (2026-12-06)
// both are granted by the standard interface, and LG's own PlayReady for YouTube's app too (com.youtube.playready),
// with the prefixed interface beside them; its canPlayType answers 'probably' for every key system and type there.

import { android } from '../core/platform.js';

/** A key system: its name for the browser, what it is asked to take, its name on screen and for YouTube's licence
 * service, the formats it plays (their mime types, and the family YouTube must name in the format: '' any) */
interface KeySystem {
    id: string;
    config: any[];
    label: string;
    licence: string;
    takes: RegExp;
    family: string;
}

/** The key systems by the app's name for each (Drm.system) */
export var KEY_SYSTEMS: { [name: string]: KeySystem } = {
    widevine: {
        id: 'com.widevine.alpha',
        config: [{
            initDataTypes: ['cenc', 'webm'],
            videoCapabilities: [{ contentType: 'video/mp4; codecs="avc1.4d401e"' }, { contentType: 'video/webm; codecs="vp9"' }],
            audioCapabilities: [{ contentType: 'audio/mp4; codecs="mp4a.40.2"' }]
        }],
        label: 'Widevine',
        licence: 'DRM_SYSTEM_WIDEVINE',
        takes: /^(video\/mp4; codecs="avc1|video\/webm; codecs="vp0?9[".]|audio\/mp4; codecs="mp4a\.40\.2")/,
        family: ''
    },
    playready: {
        id: 'com.microsoft.playready',
        config: [{
            initDataTypes: ['cenc'],
            videoCapabilities: [{ contentType: 'video/mp4; codecs="avc1.4d401e"' }],
            audioCapabilities: [{ contentType: 'audio/mp4; codecs="mp4a.40.2"' }]
        }],
        label: 'PlayReady',
        licence: 'DRM_SYSTEM_PLAYREADY',
        // (YouTube names PlayReady for its H.264 formats and AAC sound alone)
        takes: /^(video\/mp4; codecs="avc1|audio\/mp4; codecs="mp4a\.40\.2")/,
        family: 'PLAYREADY'
    },
    // LG's PlayReady made for YouTube's own app: YouTube's TV player asks it before Microsoft's (its script's key
    // system lists, read 2026-12-06); granted on the 2017 LG as the others are. Not in ORDER until tried on a TV: a
    // test's switch alone (keySystemFirst)
    ytplayready: {
        id: 'com.youtube.playready',
        config: [{
            initDataTypes: ['cenc'],
            videoCapabilities: [{ contentType: 'video/mp4; codecs="avc1.4d401e"' }],
            audioCapabilities: [{ contentType: 'audio/mp4; codecs="mp4a.40.2"' }]
        }],
        label: 'YouTube PlayReady',
        licence: 'DRM_SYSTEM_PLAYREADY',
        takes: /^(video\/mp4; codecs="avc1|audio\/mp4; codecs="mp4a\.40\.2")/,
        family: 'PLAYREADY'
    }
};

/** Key system name's (Drm.system; none named or unknown: Widevine) */
export function keySystemOf(name?: string): KeySystem {
    return KEY_SYSTEMS[name || ''] || KEY_SYSTEMS.widevine;
}

/** The order they are asked in, and this run's (a test's first before them) */
var ORDER = ['widevine', 'playready'];
var runNames = ORDER;
/** Each video's key systems that failed it this run (the player's ladder: its 'keys' step) */
var failedFor: { [id: string]: string[] } = {};

/** The choice (null: not asked yet in this run), each system's answer for the Error log (by the standard interface,
 * by the prefixed one), one a test put first and whether the test has the prefixed interface asked alone */
var chosen: Promise<string> | null = null;
/** The standard interface's access granted while choosing, by name: the first MediaKeys is made from it (takeAccess),
 * so the first protected start asks the browser once, not twice */
var granted: { [name: string]: Promise<any> } = {};
var answers: { [name: string]: string } = {};
var prefixedAnswers: { [name: string]: string } = {};
var first = '';
var prefixedOnly = false;
/** The choice was made by the prefixed interface (player/keys.ts plays by it then) */
var byPrefixed = false;

/** The key system copy-protected videos play by ('widevine', 'playready'; '': none granted) */
export function keySystem(): Promise<string> {
    if (!chosen) {
        var names = runNames = (first ? [first] : []).concat(ORDER.filter(function (k) { return k !== first; }));
        chosen = android() ? Promise.resolve('widevine') : (prefixedOnly ? Promise.resolve('') : ask(names)).then(function (name) {
            if (name || !prefixedHere()) {
                return name;
            }
            name = askPrefixed(names);
            byPrefixed = !!name;
            return name;
        });
    }
    return chosen;
}

/** The key system video id plays by: the run's choice, else (it failed this video: keySystemFailed) the next of the
 * run's the TV grants, by the run's interface ('' none) */
export function keySystemFor(id: string): Promise<string> {
    return keySystem().then(function (name) {
        var failed = failedFor[id];
        if (!name || !failed || failed.indexOf(name) < 0) {
            return name;
        }
        var left = runNames.filter(function (k) { return failed.indexOf(k) < 0; });
        return byPrefixed ? askPrefixed(left) : ask(left);
    });
}

/** Key system name failed video id this run (the licence refused, the key system's error): the next is taken for it */
export function keySystemFailed(id: string, name: string): void {
    (failedFor[id] = failedFor[id] || []).push(name);
}

/** Whether another key system may still play video id, name having failed it: one of the run's, by the run's
 * interface, neither failed for it nor refused (not on Android: its own Widevine alone) */
export function anotherKeySystem(id: string, name: string): boolean {
    var failed = (failedFor[id] || []).concat([name]);
    var said = byPrefixed ? prefixedAnswers : answers;
    return !android() && runNames.some(function (k) { return failed.indexOf(k) < 0 && !/^refused/.test(said[k] || ''); });
}

/** Whether the run's key system plays by the prefixed interface (keySystem: the standard one granted none or is not
 * here) */
export function keysPrefixed(): boolean {
    return byPrefixed;
}

/** Whether this browser has the standard key system interface */
export function standardHere(): boolean {
    return typeof navigator !== 'undefined' && typeof (navigator as any).requestMediaKeySystemAccess === 'function';
}

/** The access the choice was granted for key system name (once: null after, or where none was kept; a later MediaKeys,
 * player/keys.ts freshKeys, asks the browser anew as before) */
export function takeAccess(name: string): Promise<any> | null {
    var access = granted[name] || null;
    delete granted[name];
    return access;
}

/** Whether this browser has the older prefixed key interface (Chrome 38's: webkitGenerateKeyRequest on the video) */
export function prefixedHere(): boolean {
    return typeof HTMLMediaElement !== 'undefined' && typeof (HTMLMediaElement.prototype as any).webkitGenerateKeyRequest === 'function';
}

/** The first of names the browser grants ('' none), each answer noted */
function ask(names: string[]): Promise<string> {
    if (!names.length) {
        return Promise.resolve('');
    }
    var name = names[0];
    var system = KEY_SYSTEMS[name];
    if (!standardHere()) {
        return Promise.resolve('');
    }
    var asked: Promise<any> = (navigator as any).requestMediaKeySystemAccess(system.id, system.config);
    return asked.then(function () {
        answers[name] = 'granted';
        granted[name] = asked;
        return name;
    }, function (e: unknown) {
        answers[name] = 'refused (' + String(e && (e as Error).name || e) + ')';
        return ask(names.slice(1));
    });
}

/** The first of names the prefixed interface plays ('' none), each answer noted: asked as that interface asks, by a
 * video's canPlayType with the key system's id */
function askPrefixed(names: string[]): string {
    var video = document.createElement('video') as any;
    for (var i = 0; i < names.length; i++) {
        var system = KEY_SYSTEMS[names[i]];
        var answer = String(video.canPlayType(system.config[0].videoCapabilities[0].contentType, system.id) || '');
        prefixedAnswers[names[i]] = answer ? 'plays (' + answer + ')' : 'refused';
        if (answer) {
            return names[i];
        }
    }
    return '';
}

/** A test's key system asked first from now on ('' as ever: Widevine, then PlayReady), by the prefixed interface alone
 * where prefixed (only before the player's video has had keys of the standard interface: the browser refuses the two
 * on one video, so after an app start); the choice asked again */
export function keySystemFirst(name: string, prefixed?: boolean): void {
    first = KEY_SYSTEMS[name] ? name : '';
    prefixedOnly = !!prefixed;
    chosen = null;
    byPrefixed = false;
    runNames = ORDER;
    failedFor = {};
    granted = {};
    answers = {};
    prefixedAnswers = {};
}

/** Each key system's answer this run, for the Error log ('Widevine granted, PlayReady not asked'): by the standard
 * interface, else (prefixed) by the prefixed one */
export function keySystemAnswers(prefixed?: boolean): string {
    var said = prefixed ? prefixedAnswers : answers;
    return runNames.map(function (name) {
        return KEY_SYSTEMS[name].label + ' ' + (said[name] || 'not asked yet in this run');
    }).join(', ');
}
