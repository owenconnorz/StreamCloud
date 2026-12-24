// The home screen's rows asked for anew while the app is not in front (Android TV 8+): the script of a page of its own
// with no screen, which the shell's job loads every six hours while the home screen shows a row of the app's
// (android/.../HomeRefresh.java: not with the app in front, which asks as it is left; not where the home screen shows
// no app's rows). The owner, 2026-12-10: "maybe it should update every X hour. Even though you're not inside the app."
// What it does: each row the account in use has on, and the home screen shows, that is older than OLD_MS is asked for
// as the app asks for it (api/home-rows.ts rowsDue, rowPage: one request a row) and taken as one loaded in the app is
// (homeFrom: Subscriptions' reply makes the New cards too); then the shell is told it is done (jobDone), and lets the
// page go.
// Nothing is retried: a row that failed is asked again six hours on. A request's failure is told to the shell, which
// writes it to Android's log (the app's Error log keeps what the viewer met and a script's own mistakes: one made here
// is kept there).
// Its requests, when a row is due: the hidden youtube.com page they go out from (api/youtube.ts: 12 bytes over the
// line where the web view has it kept), the account's token renewed where it ran out (one lasted 18 hours when
// measured, 2026-12-10: about one run in three with the app never opened; the app's next start finds it fresh), and
// one for each row due. With no row due, none: the rows' ages are read from storage alone, which rows the
// home screen shows from the shell. A reply is made into the app's data on the page's own thread (parseHere: no
// worker's script read and started for the one or two of them, and no frame to keep free of it).

import { android } from './core/platform.js';
import { dropped, failureText, watchScripts } from './core/problems.js';
import { allVideos } from './api/feed.js';
import { homeFrom, rowPage, rowsDue } from './api/home-rows.js';
import { parseHere } from './api/off-thread.js';
import { ownerNow } from './api/prefs.js';
import { clientAsKept, freshSignIn, identities, identityKey } from './api/youtube.js';

/** A row younger than this is left for the next time: half the job's six hours. Android runs the job in the last hour
 * of each six (HomeRefresh FLEX_MS), so 5 to 7 hours after the time before: a row the job filled then is always past
 * this, and one the app itself filled in the last three hours is fresh enough (it is then ten hours old at most, when
 * the job comes next) */
var OLD_MS = 3 * 3600000;
/** What the rows that failed said, for Android's log (no row's key: a row of the viewer's own is a playlist's id) */
var failed: string[] = [];
/** The rows the home screen shows, by their keys, as the shell says: one the viewer said no to, or took off the home
 * screen, is asked for by nobody */
var shown: string[] = [];
/** Each row asked for, settled once it is answered or has failed */
var fills: Promise<void>[] = [];

var asked: Promise<boolean> | null = null;
/** Whether YouTube can be asked as the account whose rows these are: the one YouTube's storage has signed in is the
 * one whose settings are in use (a switch cut short leaves them apart until the app is opened), and its token is good
 * or could be renewed (looked at only then: another account's token is not renewed for nothing). Never as a guest,
 * nor as another account: nothing is asked then */
function asAccount(): Promise<boolean> {
    if (!asked) {
        asked = identities().then(function (ids) {
            if (!ids.current || identityKey(ids.current) !== ownerNow()) {
                return false;
            }
            return freshSignIn().then(function (signIn) { return !!signIn; });
        });
    }
    return asked;
}

/** A row due asked for and taken, where the home screen shows it. A reply with no video (YouTube's answer to an
 * account it does not know any more, or a page that would not load whole) leaves the row as it is */
function fill(key: string): Promise<void> {
    if (shown.indexOf(key) < 0) {
        return Promise.resolve();
    }
    var filled = asAccount().then(function (ok) {
        return !ok ? undefined : rowPage(key).then(function (rows) {
            if (allVideos(rows.shelves).length) {
                homeFrom(key, rows);
            }
        });
    }).then(null, function (e) {
        failed.push(failureText(e));
        dropped('home rows', key + ', in the background', e);
    });
    fills.push(filled);
    return filled;
}

watchScripts();
clientAsKept();
parseHere();
var shell = android();
if (shell && shell.rowsOnScreen) {
    try {
        shown = JSON.parse(shell.rowsOnScreen());
    } catch (e) {
        failed.push('the rows the home screen shows were not told');
    }
}
// (rowsDue asks for each row due before it returns: fills has them all)
rowsDue(fill, OLD_MS);
Promise.all(fills).then(function () {
    if (shell && shell.jobDone) {
        shell.jobDone(failed.join('; '));
    }
});
