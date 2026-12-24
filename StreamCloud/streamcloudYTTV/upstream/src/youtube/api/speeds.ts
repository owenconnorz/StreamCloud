// Playback speeds: the player's menu's, 0.25 to 4 in 0.05 steps (SPEEDS, issue #26), and the speeds kept per channel
// and per video (Settings › Playback, issue #26, as Subtitles per channel keeps subtitles: api/channel-captions.ts).
// A video starts at its own speed with Speed per video on, else at its channel's with Speed per channel on, else at
// Settings' Playback speed (prefs.ts speed); with both off as before them, at the speed chosen in a video before while the
// player stays open (Settings' at first: own-player.ts startingSpeed). With one on, a speed chosen in the player (its menu, Faster
// and Slower; not a phone's, which may send its own again with each video) is kept for the video and its channel as
// their switches are on; the default's forgets theirs (they follow it again), and changing the default changes none.
// Each account's own (prefs.ts ownKey, OWN_KEYS; read anew after another account's settings come: forgetKeptSpeeds):
// the channels as many as were chosen, the videos the last VIDEOS. Read once as the player's parts are made (own-player.ts
// prepare, with a switch on) and kept: a start looks its video and channel up without reading storage; a choice in the
// player is kept and stored once past its key (own-player.ts keepSpeed), not at each press.

import { tr } from '../core/i18n.js';
import { load, save } from '../core/store.js';
import { ownKey, prefs, SPEEDS } from './prefs.js';

export { SPEEDS };

/** The menu's speed nearest rate (one of SPEEDS, 0.05 apart: a phone's 1.37 is 1.35, its 8 is 4), so the menu shows it
 * chosen */
export function nearestSpeed(rate: number): number {
    return SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, Math.round(rate * 20) - SPEEDS[0] * 20))];
}

/** The quarter after speed (step 1) or before it (-1), speed itself at either end: the steps of the Faster and Slower
 * keys (Settings › Remote), so that twice is 1.5 and not 1.1. (A speed of the menu's times 4 is whole only for a
 * quarter: 1.35 is 5.4, 1.25 is 5) */
export function nextQuarter(speed: number, step: number): number {
    var quarter = step > 0 ? Math.floor(speed * 4) + 1 : Math.ceil(speed * 4) - 1;
    return Math.min(SPEEDS[SPEEDS.length - 1], Math.max(SPEEDS[0], quarter / 4));
}

/** A speed as YouTube's player names it: Normal, else the factor */
export function speedName(rate: number): string {
    return rate === 1 ? tr('Normal') : String(rate);
}

/** Each account's own (prefs.ts ownKey, OWN_KEYS) */
var CHANNELS_KEY = 'youtube.channelSpeeds';
var VIDEOS_KEY = 'youtube.videoSpeeds';
/** Videos kept: the last chosen (300: ~25 KB) */
var VIDEOS = 300;

/** A channel's or a video's own speed: its id, its name (a channel's, a video's title: as Settings lists it), the speed */
export interface KeptSpeed {
    id: string;
    name: string;
    speed: number;
}

/** What a list is of: Speed per channel's, Speed per video's */
export type SpeedsOf = 'channels' | 'videos';

/** The account's lists, the one chosen last first (null: not read yet), whether each changed since stored, and where
 * each was read from (its account's: stored there after another account's settings came too, forgetKeptSpeeds) */
var lists: { [of: string]: KeptSpeed[] | null } = { channels: null, videos: null };
var unsaved: { [of: string]: boolean } = { channels: false, videos: false };
var keys: { [of: string]: string } = {};
/** Counts each list's changes to its entries or their order, another account's lists too (Settings makes a list anew
 * after one; an entry changed in its place in Settings is not one) */
var changes: { [of: string]: number } = { channels: 0, videos: 0 };

function kept(of: SpeedsOf): KeptSpeed[] {
    var list = lists[of];
    if (!list) {
        // (the account's it is stored under, another account's settings come since too: forgetKeptSpeeds)
        keys[of] = ownKey(of === 'videos' ? VIDEOS_KEY : CHANNELS_KEY);
        var stored = load<unknown>(ownKey(of === 'videos' ? VIDEOS_KEY : CHANNELS_KEY));
        list = lists[of] = stored instanceof Array ? stored.filter(function (k) {
            return !!k && typeof k.id === 'string' && !!k.id && typeof k.name === 'string' && typeof k.speed === 'number' &&
                nearestSpeed(k.speed) === k.speed;
        }) : [];
    }
    return list;
}

function indexIn(list: KeptSpeed[], id: string): number {
    for (var i = 0; i < list.length; i++) {
        if (list[i].id === id) {
            return i;
        }
    }
    return -1;
}

/** The lists a start looks in (their switch on) read, ahead of it */
export function readKeptSpeeds(): void {
    if (prefs().speedPerVideo) {
        kept('videos');
    }
    if (prefs().speedPerChannel) {
        kept('channels');
    }
}

/** Whether a speed chosen in the player is kept (Speed per video or per channel on): a video without one of its own
 * starts at the default then, not at the speed chosen in the one before */
export function keepsSpeeds(): boolean {
    return prefs().speedPerVideo || prefs().speedPerChannel;
}

/** The speed kept for video id (its own, with Speed per video on), else for its channel (channelId; '' not told: with
 * Speed per channel on), else null */
export function keptSpeed(id: string, channelId: string | undefined): number | null {
    var p = prefs();
    var videos = p.speedPerVideo ? kept('videos') : [];
    var at = indexIn(videos, id);
    if (at >= 0) {
        return videos[at].speed;
    }
    var channels = p.speedPerChannel && channelId ? kept('channels') : [];
    at = indexIn(channels, channelId as string);
    return at >= 0 ? channels[at].speed : null;
}

/** What a speed chosen in the player for video id of channel channelId ('' not told) keeps, as the switches are on
 * (chooseSpeed), nothing changed yet: 'video', 'channel' or 'both' keep it, 'default' (theirs forgotten), '' nothing
 * (both off, the channel not told with Speed per video off, the default where none was kept) */
export function keptAs(id: string, channelId: string, speed: number): string {
    var p = prefs();
    var video = p.speedPerVideo && !!id;
    var channel = p.speedPerChannel && !!channelId;
    if (!video && !channel) {
        return '';
    }
    if (speed !== p.speed) {
        return video && channel ? 'both' : video ? 'video' : 'channel';
    }
    return video && indexIn(kept('videos'), id) >= 0 || channel && indexIn(kept('channels'), channelId) >= 0 ? 'default' : '';
}

/** A speed chosen in the player for a video (id, title) of a channel (channelId, '' not told; its name): kept for the
 * video and the channel as their switches are on, the default's forgetting theirs (keptAs says which). In memory
 * (stored by storeSpeeds) */
export function chooseSpeed(id: string, title: string, channelId: string, name: string, speed: number): void {
    if (prefs().speedPerVideo && id) {
        put('videos', id, title, speed);
    }
    if (prefs().speedPerChannel && channelId) {
        put('channels', channelId, name, speed);
    }
}

/** The speeds chosen in the player since, stored */
export function storeSpeeds(): void {
    ['channels', 'videos'].forEach(function (of) {
        if (unsaved[of]) {
            unsaved[of] = false;
            save(keys[of], lists[of]);
        }
    });
}

/** A channel's or a video's speed set or forgotten (null, or the default's: it follows the default) in memory: as the one
 * chosen last, first (the player; the videos the last VIDEOS), or at place (Settings', where the list shows it: put back
 * there after a forget in the same visit), so the list stays as it is shown. Returns what it keeps (null: none) */
function put(of: SpeedsOf, id: string, name: string, speed: number | null, place?: number): number | null {
    var all = kept(of);
    var at = indexIn(all, id);
    var keep = speed === null || speed === prefs().speed ? null : speed;
    if (keep === null && at < 0) {
        return null;
    }
    // (a name not known now, a reply by SABR's with no watch page yet: the one it had)
    var one = { id: id, name: name || (at >= 0 ? all[at].name : ''), speed: keep as number };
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
        if (all.length > VIDEOS && of === 'videos') {
            all.length = VIDEOS;
        }
    }
    // (one changed in its place in Settings: the list as shown holds, its row's line drawn anew, nothing made again)
    if (place === undefined || at < 0 || keep === null) {
        changes[of]++;
    }
    unsaved[of] = true;
    return keep;
}

/** Settings: a channel's or a video's speed set or forgotten (null) at place in its list, stored at once. Returns what it
 * keeps (null: none) */
export function setKeptSpeed(of: SpeedsOf, id: string, name: string, speed: number | null, place: number): number | null {
    var keep = put(of, id, name, speed, place);
    storeSpeeds();
    return keep;
}

/** The account's channels or videos with a speed of their own, the one chosen last first */
export function keptSpeeds(of: SpeedsOf): KeptSpeed[] {
    return kept(of).slice();
}

/** How many channels or videos have a speed of their own */
export function keptCount(of: SpeedsOf): number {
    return kept(of).length;
}

/** Every channel or video follows the default again */
export function forgetSpeeds(of: SpeedsOf): void {
    kept(of);
    lists[of] = [];
    unsaved[of] = true;
    changes[of]++;
    storeSpeeds();
}

/** Another account's settings from now on (main.ts ownSettings): the lists read when next needed (this account's
 * choices stored first) */
export function forgetKeptSpeeds(): void {
    storeSpeeds();
    lists = { channels: null, videos: null };
    changes.channels++;
    changes.videos++;
}

/** Counts a list's changes, another account's lists too (Settings makes the list anew after one) */
export function speedChanges(of: SpeedsOf): number {
    return changes[of];
}
