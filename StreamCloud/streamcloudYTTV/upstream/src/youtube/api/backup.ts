// The settings in a file on the device (Settings › About › Back up settings, issue #32), for a TV reset or a new one,
// or the app installed anew: every account's own and the TV's, what is set per channel and video, the reminders, and a
// guest's own subscriptions and playlists. Never the sign-in, the cast pairing or what was watched and searched: the
// file lies where other apps can read it. The shell writes and reads the file (Backup.java) and asks Android for the
// access that takes; how it went comes back to window.meetubeBackup.

import { language, setLanguage, tr } from '../core/i18n.js';
import { android } from '../core/platform.js';
import { pageToken, putStored, storedUnder } from '../core/store.js';
import { appVersion } from './version.js';
import { ownerNow } from './prefs.js';

/** What a backup holds, each key or one under it after a dot (an account's own) */
var SAVED = ['youtube.prefs', 'youtube.channelCaptions', 'youtube.channelSpeeds', 'youtube.videoSpeeds', 'youtube.reminders', 'youtube.localLists'];
/** The mark of a backup of this app's */
var APP = 'meetube-tv';

export interface Backup {
    app: string;
    version: string;
    /** When it was made (ms) */
    made: number;
    language: string;
    /** The account whose settings were in use (api/prefs.ts ownerNow) */
    owner: string;
    /** Each key with its value as stored (JSON) */
    keys: { [key: string]: string };
}

/** Whether the app's shell keeps the settings in a file */
export function canBackUp(): boolean {
    var shell = android();
    return !!shell && !!shell.backup && !!shell.findBackup && !!shell.seeFiles;
}

function told(on: (state: string, text: string) => void): void {
    (window as unknown as { meetubeBackup?: (state: string, text: string) => void }).meetubeBackup = on;
}

/** Writes the settings to a file; said: how it went, for the viewer */
export function backUp(said: (text: string, ok: boolean) => void): void {
    var b: Backup = { app: APP, version: appVersion(), made: Date.now(), language: language(), owner: ownerNow(), keys: storedUnder(SAVED) };
    told(function (state, text) {
        if (state === 'saved') {
            said(tr('Settings saved to {1}', text), true);
        } else {
            said(state === 'denied' ? tr('StreamCloud was not allowed to use the TV\'s files.') : tr('The settings could not be saved. {1}', text), false);
        }
    });
    android()!.backup!(JSON.stringify(b), pageToken());
}

/** Looks for the newest backup: found with it; hidden: none seen, but Android hides files from before the app was
 * installed (seeFiles asks for them); none: why there is none, for the viewer */
export function findBackup(found: (b: Backup) => void, hidden: () => void, none: (text: string) => void): void {
    told(function (state, text) {
        var b = state === 'found' ? readBackup(text) : null;
        if (b) {
            found(b);
        } else if (state === 'hidden') {
            hidden();
        } else {
            none(state === 'denied' ? tr('StreamCloud was not allowed to use the TV\'s files.') : state === 'none' ? tr('There is no backup on this TV yet.') :
                tr('The backup could not be read.'));
        }
    });
    android()!.findBackup!(pageToken());
}

/** Android's screen that lets the app see all files; the backup is looked for again after it (findBackup's answers) */
export function seeFiles(): void {
    android()!.seeFiles!(pageToken());
}

/** A backup's text read: null where it is not one of this app's. Only the keys a backup holds are taken from it, and of
 * those only what is an object or a list, as the app stores them (the file may have been edited) */
export function readBackup(text: string): Backup | null {
    try {
        var b = JSON.parse(text) as Backup;
        if (!b || b.app !== APP || !b.keys || typeof b.keys !== 'object') {
            return null;
        }
        var keys: { [key: string]: string } = {};
        Object.keys(b.keys).forEach(function (key) {
            var raw = b.keys[key];
            var ours = SAVED.some(function (base) { return key === base || key.indexOf(base + '.') === 0; });
            if (ours && typeof raw === 'string' && /^\s*[{[]/.test(raw)) {
                JSON.parse(raw);
                keys[key] = raw;
            }
        });
        return { app: APP, version: String(b.version || ''), made: +b.made || 0, language: typeof b.language === 'string' ? b.language : '',
            owner: typeof b.owner === 'string' ? b.owner : '', keys: keys };
    } catch (e) {
        return null;
    }
}

/** What restoring b with now's settings in use stores: its keys, and where now has none in it (another account, or a
 * guest's backup signed in since) those of the account that was in use, as now's own */
export function restored(b: Backup, now: string): { [key: string]: string } {
    var keys: { [key: string]: string } = {};
    Object.keys(b.keys).forEach(function (key) { keys[key] = b.keys[key]; });
    if (now && b.owner && now !== b.owner && !keys['youtube.prefs.' + now]) {
        SAVED.forEach(function (base) {
            var theirs = b.keys[base + '.' + b.owner];
            if (theirs) {
                keys[base + '.' + now] = theirs;
            }
        });
    }
    return keys;
}

/** Puts b's settings in place of those in use; the caller starts the app again. False: the storage did not take all */
export function restore(b: Backup): boolean {
    var keys = restored(b, ownerNow());
    var all = true;
    Object.keys(keys).forEach(function (key) { all = putStored(key, keys[key]) && all; });
    if (b.language) {
        setLanguage(b.language);
    }
    return all;
}
