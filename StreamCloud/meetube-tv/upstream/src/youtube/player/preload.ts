// Preloading for faster starts (Settings: Videos start sooner). For the
// tile resting in focus it fetches the streams (cached by api/streams.ts),
// the heads of the start formats from the resume point (dash.ts keeps the
// last pair; for a live stream its first segments: live-engine.ts) and the
// channel picture the loading sign shows. Cost per focused tile: one
// YouTube request (two for an unknown channel) and two small video-server
// requests. With SABR on, it prepares the SABR streams and the player
// script instead; SABR replies carry the heads. A video the account gets in
// copy-protected formats alone has its first pieces and its keys fetched
// ahead once its reply is past the media server's hold (drm-engine.ts
// prefetchDrm: four media requests and two licence requests, which make its
// start at OK about a second and a half sooner). OK going down on a tile asks
// its streams and skip segments as well (startSoon), for the start at the
// release.

import { knownAvatar } from '../api/avatars.js';
import { prefs } from '../api/prefs.js';
import { segments } from '../api/sponsorblock.js';
import { firstStreams } from '../api/streams.js';

export { firstStreams };
import { channelPicture } from '../api/watch.js';
import { prefetchHeads } from './dash.js';
import { prefetchDrm } from './drm-engine.js';
import { aheadFirst } from './sabr-engine.js';
import { prefetchLive } from './live-engine.js';
import { nativeHook } from './engine.js';
import { nativePlays, startOf, startsPaced } from './own-player.js';

/** The video being preloaded (replies for another one, or after a key press, are dropped) */
var latest = '';

/** Loads the channel picture into the browser cache for the start */
var avatar = new Image();

/** Preload video id (of channel) for a start at t (s). kept: not cancelled by a key press (the next video,
 * preloaded while one plays); signless: its start shows no loading sign (a Short's), so no channel picture is fetched;
 * loads: it is loaded by another in the same moment (its tile's preview), so no connection is opened for it */
export function preloadVideo(id: string, t: number, channel: string, kept?: boolean, signless?: boolean, loads?: boolean): void {
    var asked = latest = id + ' ' + t;
    var picture = signless ? '' : knownAvatar(channel);
    if (picture) {
        fetchPicture(picture);
    } else if (!signless) {
        // Unknown channel: take its picture from the video's details (cached for the player)
        channelPicture(id).then(function (image) {
            if (image && asked === latest) {
                fetchPicture(image);
            }
        }, function () { return undefined; });
    }
    // With the SponsorBlock segments (kept for the start), so the heads are for where it starts (past an intro)
    startOf(firstStreams(id, t), id, t).then(function (start) {
        var s = start.streams;
        var f = start.formats;
        // SABR streams need no heads: the streams and the player script are ready; a live stream its first segments
        // (none of a stream that has ended: it starts at its beginning, not behind its head). None
        // for a start at a pace of its own on webOS (its speed kept or Settings'): f are the pace in force's formats,
        // not those it plays (startsPaced)
        if (!f || !(kept || asked === latest)) {
            return;
        }
        // The Android app's own video layer fetches its own: only the connection it asks on is opened, as YouTube's web
        // player opens its own 0.5 s before its first request (a tile under a playing video, the next Short, the next
        // video, the first tile as the app opens: elsewhere a rested tile's video is loaded ahead whole, own-player.ts
        // ready): the first data 81 ms after it is asked for in place of 166 (Android 14 emulator, 2026-12-23, medians of
        // six related videos each way). Not for a live stream: its tile's preview starts in the same moment
        if (nativePlays(s)) {
            if (!s.live && !loads && (s.sabr || /^https/.test(f.video.url))) {
                nativeHook()!.near(s.sabr ? s.sabr.url : f.video.url);
            }
            return;
        }
        if (!startsPaced(id, s, signless)) {
            return;
        }
        if (s.live) {
            if (!s.live.over) {
                prefetchLive(f.video, f.audio, s.live, s.sabr);
            }
        } else if (s.drm) {
            prefetchDrm(f.video, f.audio, s, function () { return kept || asked === latest; }, start.t, start.t !== t);
        } else if (!s.sabr) {
            prefetchHeads(f.video, f.audio, start.t);
        } else if (signless && kept) {
            // (a Short next in the Shorts screen, its Short before it playing: its start's first answer, as YouTube's web
            // player loads the next Short's)
            aheadFirst(s.sabr, f.video, f.audio, start.t);
        }
    }, function () { return undefined; });
}

/** The first SABR answer alone of video id's start at t (s), preloaded already (preloadVideo), near an end that plays it
 * at once (own-player.ts nearEnd); not cancelled by a key press. A live, protected or non-SABR start has none */
export function preloadFirst(id: string, t: number, signless: boolean): void {
    startOf(firstStreams(id, t), id, t).then(function (start) {
        var s = start.streams;
        var f = start.formats;
        if (f && s.sabr && !s.live && !s.drm && !nativePlays(s) && startsPaced(id, s, signless)) {
            aheadFirst(s.sabr, f.video, f.audio, start.t);
        }
    }, function () { return undefined; });
}

/** OK going down on the video's tile (its release starts it, at: s): its streams and skip segments asked now, so the
 * start finds them on their way (both kept for it) */
export function startSoon(id: string, at: number): void {
    firstStreams(id, at).then(null, function () { return undefined; });
    segments(id, prefs().skip);
}


/** Load a channel picture into the browser cache */
function fetchPicture(url: string): void {
    if (avatar.getAttribute('src') !== url) {
        avatar.src = url;
    }
}

/** A key was pressed: drop the pending preload (fetched streams stay cached) */
export function cancelPreload(): void {
    latest = '';
}
