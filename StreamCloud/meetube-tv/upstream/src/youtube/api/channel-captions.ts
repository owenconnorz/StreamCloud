// Subtitles per channel (Settings › Language & subtitles; asked for on issue #9). With the setting on, a subtitle choice
// in the player (its Subtitles menu, the remote's subtitle button, a Short's menu) is the video's channel's instead of
// every next video's: the default (prefs.ts captions) then changes in Settings alone, and a video whose channel is not
// told keeps the choice for itself. A channel keeps what was chosen for it (a language, or '' off), and only where that
// differs from the default: choosing the default forgets it, and changing the default changes no channel's choice (a
// channel turned on stays on with the default off, and the other way). Settings lists the channels, each to change or
// forget, and forgets them all; with the setting off the player leaves the list unused (Settings still shows it). Each
// account's own (prefs.ts ownKey; read anew after another account's settings come: forgetChannelCaptions), as many as
// were chosen (no limit: Settings makes the list's rows as the focus nears them). Read once and kept: a start looks its
// channel up without reading storage, and only with the setting on (300 channels, 25 KB: read in 4 ms on the 2017 TV).

import { load, save } from '../core/store.js';
import { ownKey, prefs, setPref } from './prefs.js';

/** Each account's own (prefs.ts ownKey, OWN_KEYS) */
var KEY = 'youtube.channelCaptions';

/** A channel's subtitles: its id, its name (as Settings lists it), the language ('' off) */
export interface ChannelCaptions {
    id: string;
    name: string;
    captions: string;
}

/** The account's channels, the one chosen last first (null: not read yet) */
var list: ChannelCaptions[] | null = null;
/** Counts the changes to the list's channels or their order, another account's list too (Settings makes its list anew
 * after one; a channel's choice changed in its place in Settings is not one) */
var changes = 0;

function kept(): ChannelCaptions[] {
    if (!list) {
        var stored = load<unknown>(ownKey(KEY));
        list = stored instanceof Array ? stored.filter(function (c) {
            return !!c && typeof c.id === 'string' && !!c.id && typeof c.name === 'string' && typeof c.captions === 'string';
        }) : [];
    }
    return list;
}

/** The channel's own subtitles (a language, '' off), else null: none of its own (whether the setting is on or off) */
export function ownCaptions(id: string): string | null {
    var all = kept();
    for (var i = 0; i < all.length; i++) {
        if (all[i].id === id) {
            return all[i].captions;
        }
    }
    return null;
}

/** The channel's own subtitles where the player takes them (the setting on), else null */
export function channelCaptions(id: string | undefined): string | null {
    return id && prefs().captionsPerChannel ? ownCaptions(id) : null;
}

/** The subtitles a video of the channel turns on by itself (a language, '' none): its channel's, else the default */
export function captionsFor(id: string | undefined): string {
    var own = channelCaptions(id);
    return own === null ? prefs().captions : own;
}

/** A subtitle choice in the player (captions: a language, '' off) for a video of the channel (id '' not told): with the
 * setting off, every next video's ('all'); on, the channel's ('channel'), the default's forgetting the channel's own
 * (the default changed to it since too: 'default'), and nothing kept where nothing changes or the channel is not told
 * ('same': the video's alone) */
export function chooseCaptions(id: string | undefined, name: string, captions: string): 'all' | 'channel' | 'default' | 'same' {
    if (!prefs().captionsPerChannel) {
        setPref('captions', captions);
        return 'all';
    }
    var had = id ? ownCaptions(id) : null;
    if (!id || had === null && captions === prefs().captions || had === captions && captions !== prefs().captions) {
        return 'same';
    }
    return setChannel(id, name, captions) === null ? 'default' : 'channel';
}

/** The channel's subtitles set (captions: a language, '' off) or forgotten (null, or the default's own: it follows the
 * default). As the one chosen last, first (the player); place: Settings', where the list shows it (put back there
 * after a forget in the same visit), so the list stays as it is shown. Returns what the channel keeps (null: none) */
export function setChannel(id: string, name: string, captions: string | null, place?: number): string | null {
    var all = kept();
    var at = -1;
    for (var i = 0; i < all.length; i++) {
        if (all[i].id === id) {
            at = i;
        }
    }
    var keep = captions === null || captions === prefs().captions ? null : captions;
    if (keep === null && at < 0) {
        return null;
    }
    // (a name not known now, a reply by SABR's with no watch page yet: the one it had)
    var one = { id: id, name: name || (at >= 0 ? all[at].name : ''), captions: keep as string };
    if (keep === null) {
        all.splice(at, 1);
    } else if (place !== undefined) {
        if (at >= 0) {
            all[at] = one;
        } else {
            all.splice(Math.min(place, all.length), 0, one);
        }
    } else {
        if (at >= 0) {
            all.splice(at, 1);
        }
        all.unshift(one);
    }
    // (one changed in its place in Settings: the list as shown holds, its row's line drawn anew, nothing made again)
    if (place === undefined || at < 0 || keep === null) {
        changes++;
    }
    save(ownKey(KEY), all);
    return keep;
}

/** The account's channels with subtitles of their own, the one chosen last first */
export function channelList(): ChannelCaptions[] {
    return kept().slice();
}

/** Every channel follows the default again */
export function forgetChannels(): void {
    list = [];
    changes++;
    save(ownKey(KEY), list);
}

/** Another account's settings from now on (main.ts ownSettings): its list read when next needed */
export function forgetChannelCaptions(): void {
    list = null;
    changes++;
}

/** Counts the changes, another account's list too (Settings makes its list anew after one) */
export function channelChanges(): number {
    return changes;
}
