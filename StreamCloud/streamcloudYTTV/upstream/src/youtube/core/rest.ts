// The rest of the app's script. On a webOS TV with a Chrome engine the app's script comes as three files
// (tools/split.mjs, index.html): app-start.js, with what a start of the app runs, app-more.js, with what a start on
// another start page runs besides (Subscriptions, Library, Search, Music), and app-rest.js, with everything else;
// the last two read here once the first screen stands before the viewer, app-more.js first. The 2017 TV reads a
// script at 88 ms per 1,000 functions before its first line runs, and a start runs a tenth of the app's: the whole
// script held the first screen back by 0.6 s of reading, the first script alone by under 0.2 s (TODO.md, the
// launch). A start on another page reads app-more.js alone before its first screen (its stand-ins), not the rest.
//
// Nothing depends on this reading having happened: whatever of the rest is called before it reads it at once (the
// first script's stand-ins), as slow as the whole script was and no slower. It only takes the reading out of the
// start's way. Where the script came whole (Android, a TV with webOS 1 or 2, a test) there is nothing to read.
import { atLoad, atShown } from './dom.js';
import { mark, restHeld } from './perf.js';
import { problem } from './problems.js';

/** What the first script's loader keeps at the page's top level (tools/split.mjs loader) */
interface Loader {
    /** The name whose stand-in had to read the rest at once ('': none had to) */
    $$early?: string;
    /** Asks for the next file to read without holding the page (as bytes: a piece is made text only as it is read,
     * so the file is never a string in the engine's heap; tools/split.mjs says what that cost); done() once it is
     * there */
    $$rest?: (done: () => void) => void;
    /** Reads one step of the file asked for; whether more of it are left */
    $$step?: () => boolean;
    /** Every file is read */
    $$had?: number;
}

/** Reads the rest of the app's script once the app is in view and a frame of it has been drawn there (the TV shows
 * the app some time after its page's load: core/dom.ts atShown; marked "shown", with one script too). No request to
 * anybody: the app's own files, one after the other (the third part, then the rest; the loader asks for the next
 * once one is read). Piece by piece, each in a turn of the page's thread of its own: a key pressed
 * meanwhile waits for one piece (tools/split.mjs says how much one holds), not for all of them; and without a
 * wait for the keys to rest, as other work of the start has (main.ts inTurns): until the last piece is in, a key
 * that needs anything of the rest reads all that is left at once (the name that did is kept for the TV's lab:
 * window.$$early). A start that had to read the rest before the app was even shown, and so was as slow as with one
 * script, is noted in the Error log with the name that needed it: the start list
 * (tools/tv-bench/lab/start_use.mjs) does not cover that start. One that plays a video at once (asked: main.ts
 * startLink) needs the player, and is not noted. One that read only the third part before it is not:
 * a start on another page does that by design (the name is kept for the lab: window.$$more).
 *
 * What this calls before the last piece is in must be in the first script, which holds what the start list names;
 * and the list is made from recordings of the whole script, where nothing is read here. So everything here is in
 * this one function, and it calls the browser's own functions and what every start runs (atLoad, atShown, mark),
 * nothing else of the app's */
export function readRest(asked: boolean): void {
    var loader = window as unknown as Loader;
    atLoad(function () {
        atShown(function () {
            // (started behind another app, this is atShown's longest wait, not the app shown: no time of it for the lab)
            mark(document.hidden ? 'unseen' : 'shown');
            if (!loader.$$rest) {
                return;
            }
            /** The name the rest had to be read for before the app was shown ('': it was not) */
            var before = loader.$$early;
            /** How long each piece held the page, in ms */
            var held: number[] = [];
            var step = function (): void {
                var from = performance.now();
                var more = (loader.$$step as () => boolean)();
                held.push(Math.round(performance.now() - from));
                if (more) {
                    setTimeout(step, 0);
                    return;
                }
                // (a file read, and the next to ask for)
                if (!loader.$$had) {
                    (loader.$$rest as (done: () => void) => void)(step);
                    return;
                }
                mark('rest');
                restHeld(held);
                if (before && !asked) {
                    problem('info', 'start', 'The rest of the app\'s script was read before the first screen, for ' + before);
                }
            };
            requestAnimationFrame(function () {
                setTimeout(function () {
                    mark('rest asked');
                    (loader.$$rest as (done: () => void) => void)(step);
                }, 0);
            });
        });
    });
}
