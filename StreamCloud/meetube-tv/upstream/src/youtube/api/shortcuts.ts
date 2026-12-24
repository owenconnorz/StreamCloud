// The remote's spare buttons as shortcuts (Settings › Shortcuts: views/shortcuts.ts; main.ts runs them). Each button
// has two places, on the screens and in the player, and a shortcut fills one of them or both: a go-to one (a screen, a
// page, a channel, a playlist, Switch account) works everywhere, not in the player, or only there; a player one only
// in the player. A new shortcut takes its places on its button from the shortcuts there (one left with the other place
// keeps it, one left with none goes), and leaves the button it had. Any button that reaches the app can be one, but
// for the arrows, OK and Back (they move around the app) and the search key; the TV keeps some buttons to itself (Home,
// Settings, Input, the volume), which never arrive. On Android the app's shell passes the page the remote's keys it has
// codes for (core/keys.ts) and, while a button is asked for, every other but the system's own (askKeys), by Android's
// key code or, for one Android knows no key for, its scan code (ANDROID_KEY, SCAN_KEY); the rest of the time those of
// them with a shortcut alone (passShortcutKeys), so the others still do what the system does with them. The numbers'
// jumps in a video (Numbers jump in the video) lie over what the numbers do everywhere, there alone. Stored as Settings
// (prefs.ts shortcuts: its defaults there).

import { tr } from '../core/i18n.js';
import { KEY } from '../core/keys.js';
import { android } from '../core/platform.js';
import { prefDefault, prefs, setPref, Shortcut } from './prefs.js';

/** The codes the Android shell gives the buttons it has no code of the remote's for (MainActivity.java): this plus
 * Android's key code, or SCAN_KEY plus the scan code of a button Android knows no key for (KEYCODE_UNKNOWN) */
export var ANDROID_KEY = 100000;
export var SCAN_KEY = 200000;

/** The buttons known by name: the colours, P+ and P− (Android's channel and page keys), the numbers, and the media
 * and other keys of LG's remotes (Android passes the colours, channels, numbers and Guide); any other is named by its
 * code. Made at the first asked, as Android's names are (androidKeyName): its loops and names cost every start
 * of the app 6 ms on webOS 1, for a name only Settings and a shortcut's toast show */
var KEYS: { [code: number]: string } | null = null;

/** The table of named buttons, made at the first asked */
function keys(): { [code: number]: string } {
    if (KEYS) {
        return KEYS;
    }
    KEYS = {};
    KEYS[KEY.RED] = tr('Red');
    KEYS[KEY.GREEN] = tr('Green');
    KEYS[KEY.YELLOW] = tr('Yellow');
    KEYS[KEY.BLUE] = tr('Blue');
    KEYS[KEY.CH_UP] = 'P+';
    KEYS[KEY.CH_DOWN] = 'P−';
    KEYS[KEY.PLAY] = tr('Play');
    KEYS[KEY.PAUSE] = tr('Pause');
    KEYS[KEY.STOP] = tr('Stop');
    KEYS[KEY.REWIND] = tr('Rewind');
    KEYS[KEY.FORWARD] = tr('Fast-forward');
    KEYS[KEY.INFO] = tr('Info');
    KEYS[KEY.GUIDE] = tr('Guide');
    KEYS[KEY.LIST] = tr('List');
    KEYS[KEY.SCREEN_REMOTE] = tr('Screen remote');
    for (var n = 0; n <= 9; n++) {
        KEYS[KEY.NUM_0 + n] = String(n);
    }
    // A keyboard's letters and F1 to F12; buttons of Android's remotes by the web view's codes for them (the Android app
    // passes them on as they come: MainActivity.webKnows)
    for (var c = 65; c <= 90; c++) {
        KEYS[c] = String.fromCharCode(c);
    }
    for (var f = 1; f <= 12; f++) {
        KEYS[111 + f] = 'F' + f;
    }
    KEYS[171] = tr('Bookmark');
    KEYS[176] = tr('Next');
    KEYS[177] = tr('Previous');
    return KEYS;
}

/** The named buttons in the order Settings lists them: the colours, P+ and P−, the others, the numbers last (1 to 9,
 * then 0, as on the remote) */
var ORDER = [KEY.RED, KEY.GREEN, KEY.YELLOW, KEY.BLUE, KEY.CH_UP, KEY.CH_DOWN, KEY.PLAY, KEY.PAUSE, KEY.STOP, KEY.REWIND, KEY.FORWARD, KEY.INFO, KEY.GUIDE, KEY.LIST,
    KEY.SCREEN_REMOTE];
for (var d = 1; d <= 10; d++) {
    ORDER.push(KEY.NUM_0 + d % 10);
}
/** Never a shortcut: the arrows, OK (and OK held) and Back, the search key, the Magic Remote's pointer showing or
 * hiding */
var NEVER = [KEY.LEFT, KEY.UP, KEY.RIGHT, KEY.DOWN, KEY.OK, KEY.HOLD, KEY.BACK, KEY.VOICE, 1536, 1537, 0];

/** A shortcut's places */
export var SCREENS = 'screens';
export var PLAYER = 'player';
export var EVERYWHERE = 'everywhere';

/** Android's buttons the web view gives no code (the Android app passes them by Android's key codes) by name: the
 * common ones in the app's language (made at the first asked: none on webOS), any other as asked (androidName) */
var androidNames: { [key: number]: string } | null = null;
/** Words of Android's names kept in capitals */
var CAPITALS = ['TV', 'DVR', 'HDMI', 'VGA', 'STB', 'AVR', 'DPAD', '3D', 'EPG', 'PIP', 'ID'];

/** Whether a button can be a shortcut (not the arrows, OK, Back...) */
export function bindable(code: number): boolean {
    return NEVER.indexOf(code) < 0;
}

/** The button's name ('' for one that cannot be a shortcut): one without, by its number */
export function keyName(code: number): string {
    if (!bindable(code)) {
        return '';
    }
    var key = code >= SCAN_KEY ? code - SCAN_KEY : code >= ANDROID_KEY ? code - ANDROID_KEY : code;
    var name = code >= SCAN_KEY ? '' : code >= ANDROID_KEY ? androidKeyName(key) : keys()[code];
    return name || tr('Button {1}', key);
}

/** The name of Android's key ('' none) */
function androidKeyName(key: number): string {
    if (!androidNames) {
        androidNames = {};
        androidNames[17] = '*';
        androidNames[18] = '#';
        androidNames[82] = tr('Menu');
        androidNames[130] = tr('Record');
        androidNames[168] = tr('Zoom in');
        androidNames[169] = tr('Zoom out');
        androidNames[170] = 'TV';
        androidNames[173] = tr('Recordings');
        androidNames[175] = tr('Subtitles');
        androidNames[222] = tr('Audio track');
        androidNames[229] = tr('Last channel');
        androidNames[233] = tr('Teletext');
        androidNames[272] = tr('Skip forward');
        androidNames[273] = tr('Skip back');
    }
    if (!(key in androidNames)) {
        androidNames[key] = androidName(key);
    }
    return androidNames[key];
}

/** Android's own name of key, asked of the shell (KEYCODE_TV_ZOOM_MODE: "TV zoom mode", KEYCODE_BUTTON_L2: "Button L2");
 * '' for one it does not name, or a shell that does not tell. In English whatever the app's language, on purpose:
 * Android has some 300 such names, the rare buttons' (the common ones are androidKeyName's), better named so than by a
 * number */
function androidName(key: number): string {
    var shell = android();
    var raw = shell && shell.keyCodeName ? shell.keyCodeName(key) : '';
    var words = /^KEYCODE_[A-Z0-9_]+$/.test(raw) ? raw.slice(8).split('_') : [];
    return words.map(function (word, i) {
        var kept = word.length === 1 || /^[A-Z]\d+$/.test(word) || CAPITALS.indexOf(word) >= 0;
        return kept ? word : i ? word.toLowerCase() : word.charAt(0) + word.slice(1).toLowerCase();
    }).join(' ');
}

/** Whether the page asks for a shortcut's button (askKeys) */
var asking = false;
/** What the Android shell was told last (passShortcutKeys): as it starts, nothing asked, no button passed */
var toldAsking = false;
var toldCodes = '';

/** The Android shell told to pass the page every button but the system's own while asking (a shortcut's button is
 * asked for), and only those with a shortcut once not */
export function askKeys(on: boolean): void {
    asking = on;
    passShortcutKeys();
}

/** The Android shell told whether the page asks for a button (askKeys) and which of the buttons it has no code of the
 * remote's for have a shortcut (those it passes the page, the others staying the system's): at the start, as the
 * shortcuts change, after another account's settings come; told only where that changed */
export function passShortcutKeys(): void {
    var shell = android();
    if (!shell || !shell.takeKeys) {
        return;
    }
    var codes = shortcutKeys().filter(function (key) { return key >= ANDROID_KEY; }).join(',');
    if (asking !== toldAsking || codes !== toldCodes) {
        toldAsking = asking;
        toldCodes = codes;
        shell.takeKeys(asking, codes);
    }
}

/** The Android shell told to take no button before the page goes (restartApp): the page after starts as the shell does,
 * told nothing */
export function releaseKeys(): void {
    asking = false;
    var shell = android();
    if (shell && shell.takeKeys && (toldAsking || toldCodes)) {
        shell.takeKeys(false, '');
    }
}

/** The buttons in the order Settings lists them: the named ones, then any other that has a shortcut */
export function shortcutKeys(): number[] {
    var others = shortcuts().map(function (s) { return s.key; }).filter(function (key, i, all) {
        return ORDER.indexOf(key) < 0 && all.indexOf(key) === i;
    });
    return ORDER.concat(others.sort(function (a, b) { return a - b; }));
}

/** The places where a shortcut works */
function placesOf(where: string): string[] {
    return where === EVERYWHERE ? [SCREENS, PLAYER] : [where];
}

/** The shortcuts as set */
export function shortcuts(): Shortcut[] {
    return prefs().shortcuts;
}

/** The button that wakes the screen while it is off: Screen off's, with Settings › Waking the screen at its button
 * (0: any button wakes it; so too when no button has Screen off, or none would) */
export function wakeKey(): number {
    var s = prefs().screenWake === 'button' ? shortcutOf('screenOff') : null;
    return s ? s.key : 0;
}

/** What key does in place (null: nothing): its shortcut for that place alone before one working everywhere (a number's
 * jump in a video over what the number does everywhere) */
export function shortcutAt(key: number, place: string): Shortcut | null {
    var list = shortcuts();
    var wide: Shortcut | null = null;
    for (var i = 0; i < list.length; i++) {
        if (list[i].key === key && list[i].where === place) {
            return list[i];
        }
        if (list[i].key === key && list[i].where === EVERYWHERE && !wide) {
            wide = list[i];
        }
    }
    return wide;
}

/** Whether a player shortcut runs while something is open over the video (a panel, the comments, Live chat settings),
 * which keeps every other key: Close the video (it all goes with the video), and Comments over the comments (it closes
 * them) */
export function runsOver(action: string, commentsOpen: boolean): boolean {
    return action === 'close' || action === 'comments' && commentsOpen;
}

/** The shortcut doing action (null: it has no button) */
export function shortcutOf(action: string): Shortcut | null {
    return shortcuts().filter(function (s) { return s.action === action; })[0] || null;
}

/** What giving key to action where would replace: the shortcuts on key in those places, each with the place it would
 * lose */
export function clashes(key: number, where: string, action: string): { shortcut: Shortcut; place: string }[] {
    var out: { shortcut: Shortcut; place: string }[] = [];
    placesOf(where).forEach(function (place) {
        var s = shortcutAt(key, place);
        if (s && s.action !== action) {
            out.push({ shortcut: s, place: place });
        }
    });
    return out;
}

/** Gives s its button where it works (any button it had before goes): the shortcuts on that button keep the place left
 * to them (one working everywhere has none where one for that place alone lies over it: a number's jump), those left
 * with none go (returned) */
export function setShortcut(s: Shortcut): Shortcut[] {
    var mine = placesOf(s.where);
    var gone: Shortcut[] = [];
    var all = shortcuts();
    var over = function (one: Shortcut, place: string): boolean {
        return one.where === EVERYWHERE && all.some(function (o) { return o !== one && o.key === one.key && o.where === place && o.action !== s.action; });
    };
    var list = all.filter(function (one) { return one.action !== s.action; }).map(function (one) {
        if (one.key !== s.key) {
            return one;
        }
        var left = placesOf(one.where).filter(function (place) { return mine.indexOf(place) < 0 && !over(one, place); });
        if (!left.length) {
            gone.push(one);
            return null;
        }
        return left.length < placesOf(one.where).length ? { key: one.key, where: left[0], action: one.action, target: one.target } : one;
    }).filter(function (one) { return !!one; }) as Shortcut[];
    setPref('shortcuts', list.concat([s]));
    passShortcutKeys();
    return gone;
}

/** Takes action's button away */
export function removeShortcut(action: string): void {
    setPref('shortcuts', shortcuts().filter(function (s) { return s.action !== action; }));
    passShortcutKeys();
}

/** A number's jump in a video: 'jump:5' goes to its middle (n tenths: 0 the start) */
export function isJump(action: string): boolean {
    return action.indexOf('jump:') === 0;
}

/** A channel's or a playlist's shortcut (kind) doing way: 'channel:videos:UC…', 'playlist:shuffle:PL…' */
export function targetAction(kind: string, way: string, id: string): string {
    return kind + ':' + way + ':' + id;
}

/** The numbers that jump in a video (their keys) */
export function jumping(): number[] {
    return shortcuts().filter(function (s) { return isJump(s.action); }).map(function (s) { return s.key; });
}

/** The numbers jump in a video, or none does: over what one does everywhere (that stays: it does it again once they
 * stop), not over what one was given only in the player */
export function setJumping(on: boolean): void {
    var list = shortcuts().filter(function (s) { return !isJump(s.action); });
    if (on) {
        for (var n = 0; n <= 9; n++) {
            var key = KEY.NUM_0 + n;
            if (!list.some(function (s) { return s.key === key && s.where === PLAYER; })) {
                list.push({ key: key, where: PLAYER, action: 'jump:' + n });
            }
        }
    }
    setPref('shortcuts', list);
}

/** Back to the default buttons (prefs.ts) */
export function resetShortcuts(): void {
    setPref('shortcuts', prefDefault('shortcuts'));
    passShortcutKeys();
}
