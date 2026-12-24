// A video's streams for the own player (player/own-player.ts), fetched with
// YouTube's VISIONOS client (as yt-dlp and NewPipe use it): every format has
// a plain URL, with no SABR and no player script needed. Requests carry no
// youtube.com cookies, so they are made as a guest and add nothing to the
// account's history. A guest needs a visitor id (else "Sign in to confirm
// you're not a bot"), taken from youtube.com's sw.js_data and kept a week; a
// bot check is retried once with a new one. Formats kept: H.264/MP4 up to
// 1080p60, VP9/WebM up to 2160p60 (4K60 plays without dropped frames on the
// TV) and per audio track (original, dubs) every sound the device plays (AAC,
// Opus, signed in also the surround ones; stable volume), each with its
// init and index byte ranges. Captions are YouTube's timed text as WebVTT,
// with YouTube translations for the Settings languages. Videos a guest may
// not watch (age check, members only) are fetched as the account
// (sabrStreams: the signed-in TV client, formats via SABR only:
// player/sabr-engine.ts); playableStreams tries that first if Settings say so.
// Videos made for kids, which VISIONOS refuses, come from YouTube's iOS
// producer client (IOS): a guest's at once, after the account's way where
// one is signed in.

import { fakedPlayer, fakedStreams } from '../core/fake-net.js';
import { ABORTED, abortSent, getText, HttpError, query } from '../core/http.js';
import { keySystemFor, keySystemOf, keysPrefixed, prefixedHere, standardHere } from './key-system.js';
import { language, tr } from '../core/i18n.js';
import { android, AndroidShell, nativeLayer } from '../core/platform.js';
import { problem, quiet, rawOf, wasTold } from '../core/problems.js';
import { forget, load, save } from '../core/store.js';
import { clock24, dayMonth } from '../core/time.js';
import { savedStreams } from './downloads.js';
import { Ended, first, paramBytes, picture, text } from './feed.js';
import { chineseScript, languageOrder, subtitleLanguages, trackName } from './languages.js';
import { accountInUse, prefs } from './prefs.js';
import { forgetScript, PlayerScript, playerScript, playerSts, scriptAtHand } from './player-script.js';
import { SabrClient } from './sabr.js';
import { pace, pacedVideos } from '../player/pace.js';
import { AskTimes, forgetOnesie, onesie, prepareOnesie } from './onesie.js';
import { freshSignIn, innertubeViaText, lastAccount, lineDownNow, newCpn, noAnswer, objectAt, postYouTubeJson, restartPage, tvClient, youtubeLanguage } from './youtube.js';

var PLAYER = 'https://www.youtube.com/youtubei/v1/player?prettyPrint=false';
var VISITOR = 'https://www.youtube.com/sw.js_data';
var VISITOR_KEY = 'youtube.visitor';
var VISITOR_DAYS = 7;
var CLIENT = {
    clientName: 'VISIONOS',
    clientVersion: '1.02',
    deviceMake: 'Apple',
    deviceModel: 'RealityDevice17,1',
    userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15',
    osName: 'visionOS',
    osVersion: '26.5.23O471',
    hl: 'en',
    timeZone: 'UTC',
    utcOffsetMinutes: 0
};
/** VISIONOS's number (X-YouTube-Client-Name) */
var CLIENT_NAME = '101';
/** YouTube's iOS producer client (as yt-dlp asks it for a guest since 2026-11-19, Grayjay too): one request, plain
 * URLs, no player script, as VISIONOS; it plays videos made for kids, which VISIONOS refuses as unplayable ("This video
 * is not available": GitHub issue 12, where the account's way had no Onesie key either). H.264 and AAC only, up to
 * 1080p60: asked only for what VISIONOS refuses so */
var IOS = {
    clientName: 'IOS_PRODUCER',
    clientVersion: '0.147.945',
    deviceMake: 'Apple',
    deviceModel: 'iPhone16,2',
    userAgent: 'com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)',
    osName: 'iPhone',
    osVersion: '18.3.2.22D82',
    timeZone: 'UTC',
    utcOffsetMinutes: 0
};
var IOS_NAME = '92';
/** The name a video's guest /player requests are sent under (before its id), by which they can be aborted (askAnew) */
var ASKED = 'streams ';
/** Order of subtitle kinds within a language */
var KINDS = ['own', 'asr', 'translated'];

export interface Range {
    start: number;
    end: number;
}

export interface Format {
    itag: number;
    url: string;
    /** For Media Source: 'video/mp4; codecs="avc1.64002A"'; an HDR format's with its range after it as LG's Chrome 38
     * names it ('video/webm; codecs="vp9.2"; eotf=smpte2084': eotfOf), so every comparison of kinds (kindOf) tells
     * HDR from SDR, and HDR10 from HLG. A Media Source that takes an HDR format under another name is given that one
     * where a buffer is made (sourceMime) */
    mime: string;
    width: number;
    height: number;
    /** The quality YouTube names it by (its label's number: 2160 for a 3840x1920 picture and for an upright 2160x3840
     * one, 1440 for 2560x1066: labelLines); its height wherever the picture is 16:9. The quality menu, the picture's
     * tag and Stats for nerds name it so (linesOf); Settings' quality and Auto count it so too, an upright picture
     * wider than Full HD's upright copy by its height (reachOf) */
    lines?: number;
    fps: number;
    /** Average bits per second */
    bitrate: number;
    /** File size (bytes) and duration (s) */
    length: number;
    duration: number;
    init: Range;
    index: Range;
    /** Last-modified version and tags (dub language, stable volume): SABR identifies a format by them */
    lmt: string;
    xtags: string;
    /** Audio: the dub's id ('' the original), whether it has stable volume or is YouTube's Voice boost copy (speech
     * lifted over the rest), and its channels (6: 5.1) */
    track?: string;
    drc?: boolean;
    boost?: boolean;
    channels?: number;
    /** Video: one of YouTube's "Super resolution" copies (upscaledOf), and its higher-bitrate copy for Premium accounts
     * ("1080p Premium") */
    upscaled?: boolean;
    premium?: boolean;
}

/** A track's formats in one sound (soundOf): the best, its stable-volume copy and its Voice boost copy (null: none) */
export interface SoundFormats {
    format: Format;
    stable: Format | null;
    boost: Format | null;
}

export interface Caption {
    url: string;
    language: string;
    /** Display name: "English (auto-generated)", "Danish (auto-translated)" */
    name: string;
    /** Uploaded, speech recognition, or translated by YouTube from another track */
    kind: 'own' | 'asr' | 'translated';
    /** A translation's source track (shown instead while YouTube refuses translations) */
    source?: Caption;
}

/** A video's audio in one language (the original or a dub) */
export interface AudioTrack {
    /** YouTube's id ("en.4"; '' when there is only the original) */
    id: string;
    /** Display name ("French", "English (original)") */
    name: string;
    /** The original audio (not a dub) */
    original: boolean;
    format: Format;
    /** The stable-volume version (null: none) */
    stable: Format | null;
    /** With Dolby as format: the track's best stereo AAC (null: none) */
    stereo?: Format | null;
    /** Its formats by sound, every one the video has and the device plays: what plays is picked from these (audioOf;
     * format, stable and stereo above are Auto's) */
    sounds: { [sound: string]: SoundFormats };
}

export interface Streams {
    title: string;
    channel: string;
    /** The channel's id ('' not told; api/channel-captions.ts knows a channel by it) */
    channelId?: string;
    description: string;
    /** A song's art track (musicTrack, told once: Auto asks every second) */
    song?: boolean;
    /** What YouTube calls the video as music (videoDetails.musicVideoType without MUSIC_VIDEO_TYPE_: 'ATV' a song's art
     * track, 'OMV' official, 'UGC' a person's, 'OFFICIAL_SOURCE_MUSIC', 'PODCAST_EPISODE'...; '' not music; absent: not
     * told, as the guest's clients' replies never tell it, the TV's does) */
    music?: string;
    /** A music video whose picture stands still (player/still-cover.ts: told once its frames are read; null while they
     * are) */
    still?: boolean | null;
    /** Highest first */
    videos: Format[];
    /** Original audio first */
    audios: AudioTrack[];
    /** Uploaded and auto-generated subtitles as YouTube lists them (captionList adds translations) */
    captions: Caption[];
    /** Translation source and target languages (null: none) */
    translations: Translations | null;
    /** SABR source of the formats (null: each format has its own URL) */
    sabr: Sabr | null;
    /** Every video format the device plays, whatever Settings keep of them (HDR formats, YouTube's upscaled copies),
     * ordered as videos: videos is what the settings keep of these (chosen), made again when they change (reread) with
     * nothing asked: a switch of HDR or Super resolution, in the player or in Settings, costs no request */
    every: Format[];
    /** The settings videos was made under (readUnder): under other choices (another account's, a setting changed)
     * it is made again from every (reread) */
    under: string;
    /** The list is short of what the video has for this device: the video has a size above all the list has for the
     * device, in formats the device does not play, and the device plays that size in some codec (YouTube gives some
     * viewers, for some videos, a list with AV1 alone above 1080p and H.264 below: a TV without AV1 then plays a 4K
     * video in HDR at 1080p in SDR; seen 2026-11-24, as a guest for two of eleven videos, the account's list of the
     * same videos whole). The other method's list may have it in a codec it does play: playableStreams asks (shortOf,
     * fuller) */
    short: boolean;
    /** The video has formats in HDR that this device plays (and that may still play in this run: playableHdr), and
     * upscaled copies ("Super resolution"), kept or not: the player offers a switch for each only where there is
     * something to switch */
    hasHdr: boolean;
    hasUpscaled: boolean;
    /** The other method failed for this video (playableStreams): no point retrying it */
    only?: boolean;
    /** The bot check, not known then, refused a guest's way as these, the account's, were asked ahead of a start
     * (playableStreams learned): it is learned by the start that takes them over (startedAhead). came: how many
     * guest's streams had come by then (guestCame) */
    refusedAhead?: { came: number } | null;
    /** Where its request's time went, step by step, for the play log of the start that plays it (own-player.ts load,
     * which notes it once: what a start waited for before its first media request). Not noted as it comes: the
     * streams of every tile the focus rests on are asked ahead, a line each in a log that keeps 150 */
    asked?: string;
    /** They came from the iOS client (a video made for kids): their renewal asks it again (streamsBy) */
    ios?: boolean;
    /** Copy-protected formats alone came for the account, played through the device's own key system (drmHere,
     * player/drm-engine.ts): what their pieces and licence are asked with */
    drm?: Drm;
    /** YouTube's paid promotion notice and how long to show it at the start (ms) */
    paid?: { text: string; ms: number };
    /** The seek preview's frames (null: none, as for a live stream) */
    storyboard: Storyboard | null;
    /** A live stream (null: a video): its formats come as numbered segments (player/live-engine.ts) */
    live: Live | null;
    /** A live stream YouTube gives as HLS alone (to the iOS client, for one made for kids): its manifest, which only
     * the Android app's own player plays (videos and audios then hold one stand-in format each) */
    hls?: string;
}

/** A live stream's segments: about this long each (s), and how far back they reach (s). over: the stream has ended
 * and YouTube still serves it as it was live, for the minutes until it has made a video of it: its head stands, and
 * it plays from its window's start to its head as a video does */
export interface Live {
    segment: number;
    dvr: number;
    over?: boolean;
}

/** A storyboard level: sheets of w x h frames, cols x rows a sheet, one frame every interval ms */
export interface Storyboard {
    /** A sheet's address, with $L for the level and $N for the sheet's name */
    base: string;
    level: number;
    w: number;
    h: number;
    count: number;
    cols: number;
    rows: number;
    interval: number;
    /** The sheet's name, $M for its number ("M$M") */
    name: string;
    /** A blurrier level whose sheets each cover much more of the video (one comes quickly for a far jump: its frame
     * shows while the sharp sheet loads); only on the sharpest level */
    coarse?: Storyboard;
    sigh: string;
}

/** Translatable subtitles: from (source track URL), to (target languages), and heard (the language of the default
 * audio's auto-generated track, '' none) */
export interface Translations {
    from: string;
    to: { code: string; name: string }[];
    heard: string;
}

/** Where and how to request a video's SABR streams */
export interface Sabr {
    /** The streaming URL (with its n parameter transformed) */
    url: string;
    /** /player's videoPlaybackUstreamerConfig */
    config: string;
    client: SabrClient;
    /** The token SABR's server gave with a reload request: the renewal's /player request sends it, else the server goes
     * on asking for a reload and sends no media */
    reloadToken?: string;
}

/** Why there are no streams: YouTube's reason, or what failed */
export interface NoStreams {
    status: string;
    reason: string;
    /** Both ways refused: the first way's own reason (reason has the other's after it, for the play log) */
    first?: string;
    /** The video's length (s) when YouTube tells it anyway (an age check) */
    length?: number;
    /** The TV client, asked as YouTube's player asks (signed in, or as a guest where there is no account), got only an
     * error message (no offer, no way on, not a bot check). Not members-only: refused here even signed in (other apps'
     * own players alike), YouTube's player may still play it for a member, and is asked */
    asYouTube?: boolean;
    /** Both ways failed alike and the TV client's answer was asYouTube: YouTube's player gets the same */
    refused?: boolean;
    /** A live stream that has ended, as YouTube still describes it */
    ended?: Ended;
    /** A live stream or a premiere not begun yet (LIVE_STREAM_OFFLINE), as YouTube's reply describes it for its own
     * players' waiting screen (upcomingOf) */
    upcoming?: Upcoming;
    /** Both ways failed, at least one of them not by YouTube's word on the video but by its request (streamsFailure):
     * what that failed by, the one most worth asking again first ('no answer', 'http', 'refused') */
    failed?: string;
    /** VISIONOS refused it as unplayable (made for kids, or for the country) and the iOS client was not asked: an account is signed in, its
     * way goes first, or it was a tile's length lookup. playableStreams asks the iOS client where the account's way
     * fails too */
    iosLeft?: boolean;
    /** A tile's length lookup's refusal (iosLeft) where nobody is signed in: a start of the same video asks for itself
     * (a guest's start asks the iOS client at once: keep) */
    lookup?: boolean;
}

/** The visitor id: the stored one while recent (unless fresh), else a new one */
function visitor(fresh: boolean): Promise<string> {
    var stored = load<{ id: string; at: number }>(VISITOR_KEY);
    if (!fresh && stored && stored.id && Date.now() - stored.at < VISITOR_DAYS * 24 * 3600 * 1000) {
        return Promise.resolve(stored.id);
    }
    // (asked once for starts and preloads at the same time)
    if (!visiting) {
        var asked = visiting = getText(VISITOR).then(function (text) {
            var id = (/"(Cg[A-Za-z0-9_%-]{20,})"/.exec(text) || [])[1];
            if (!id) {
                throw { status: 'NO_VISITOR', reason: 'YouTube gave no visitor id' } as NoStreams;
            }
            save(VISITOR_KEY, { id: id, at: Date.now() });
            return id;
        });
        var done = function (): void {
            if (visiting === asked) {
                visiting = null;
            }
        };
        asked.then(done, done);
    }
    return visiting;
}
var visiting: Promise<string> | null = null;

/** Recently fetched streams (preloaded, or reopened), cached for KEEP_MS. Their URLs last ~6 h; expired ones are
 * fetched again (own-player.ts failed). */
var KEEP_MS = 60 * 60 * 1000;
var KEEP_COUNT = 12;
/** Streams come well within a second (a cold SABR start, its player script first: ~4 s). A request still on its way
 * after this long has likely hung (a connection gone dead lets it wait out its time limits, a minute and more along
 * both methods): it is shared with later callers only this long, and patient asks again then, then after twice as
 * long each time, AGAIN times (asks at 0, 3, 9 and 21 s; counted, not timed: the TV's clock can jump) */
var STUCK_MS = 3000;
var AGAIN = 3;
/** A SABR start from cold first fetches and runs YouTube's player script (~4 s): its requests count as hung only after
 * this long */
var SABR_STUCK_MS = 8000;
/** The line having just answered again (askAnew), a request counts as hung after this long at most, whatever its
 * method (it is asked on a line that answers, the player script at hand; but a connection the browser kept from before
 * the loss can hang it): the next one goes out then. A second word of the line's return within it is the same
 * return: the request it brought has that long */
var BACK_STUCK_MS = 5000;
/** How long a /player reply's tracking URLs stay usable, and how many videos' are kept */
var TRACKING_MS = 10 * 60 * 1000;
var TRACKING_MAX = 4;
/** at: when it was asked, or answered once done */
var kept: { id: string; sabr: boolean; at: number; streams: Promise<Streams>; got: Streams | null; lookup?: boolean }[] = [];

/** A video's streams as a guest (cached for KEEP_MS; fresh: asked anew, past the cache); rejects with NoStreams.
 * how: 'ios', of the iOS client (streams that came from it, renewed); 'lookup', for a tile's length alone, which a
 * refusal names too: the iOS client is left (iosLeft), not asked */
export function streams(id: string, fresh?: boolean, how?: 'ios' | 'lookup'): Promise<Streams> {
    // (while the bot check is known, the ask that finds out whether it still holds is one request, with a new
    // visitor id at once: not the refusal first and then that. Once a guest's streams came under it (botStep 'came') the
    // visitor id that got them is asked with, as ever: not a new one for every request)
    var lookup = how === 'lookup';
    return keep(id, false, function () {
        var b = knownOf(bot);
        return ask(id, !!b && !b.passed, how === 'ios' || learnedNow(iosOnly, id), lookup);
    }, fresh, lookup);
}

/** A video's streams as the account (askSigned; cached like streams; reloadToken: a reload's); rejects with NoStreams */
export function sabrStreams(id: string, reloadToken?: string, fresh?: boolean): Promise<Streams> {
    return keep(id, true, function () { return askSigned(id, reloadToken || ''); }, fresh);
}

/** Whether an account is signed in, told without a request (the identity the youtube.com page keeps). Who asks the
 * account's streams by itself, with nothing the viewer did, asks this first (the player's fullerLater): the account's
 * way starts YouTube's player script before its request (askSigned: fetched, and ~45 MB in a worker), which a viewer
 * who is not signed in would pay for a refusal */
export function someoneSignedIn(): Promise<boolean> {
    return lastAccount().then(function (key) { return !!key; }, function () { return false; });
}

/** What the first start by the account's streams waits for longest, begun ahead of it: YouTube's player script,
 * fetched and run in its worker (2.0-2.5 s on the 2017 TV). Before, it was begun with the first request by the
 * account's streams: the tile the app opened on, asked ahead once the first screen had rested 2 s (main.ts
 * firstAhead, 3.2 s after the app's start on the TV), or the viewer's first key onto a tile, or their OK. An OK in
 * the app's first five seconds waited for the script: 3.2-4.4 s to a moving picture, against 1.0 s for an OK 8 s in
 * (the TV, 2026-12-10, the owner's settings). Only where a start asks those streams first now (sabrFirstNow), or
 * where the guest's media is refused past a point (guestCut: the account's streams take over each longer video, and
 * start one opened past it), and someone is signed in: a guest never pays for the script. Requests: the script's own (2.6 MB, from the TV's cache
 * where it has it; its /tv page is read at every start anyway), made sooner in a start that goes onto a video's tile
 * or starts one, as nearly every start does; one request more, and the script's run in its worker, in a start that
 * never does (the app opened on channels or films and left again). Kept or dropped after it as after any use
 * (player-script.ts idles) */
export function signedAhead(): void {
    if (!sabrFirstNow(signedInFirst()) && !guestCut()) {
        return;
    }
    someoneSignedIn().then(function (yes) {
        if (yes) {
            // (not come or not run: the first start by the account's streams asks for it again and tells its own failure)
            playerScript().then(null, quiet('streams', 'YouTube\'s player script, begun ahead of the first video'));
        }
    });
}

/** A video's streams by one method: the account's (sabr; token: a reload's, if any), else a guest's (ios: of the iOS
 * client, for streams that came from it) */
export function streamsBy(id: string, sabr: boolean, token: string, fresh?: boolean, ios?: boolean): Promise<Streams> {
    return sabr ? sabrStreams(id, token, fresh) : streams(id, fresh, ios ? 'ios' : undefined);
}

/** The guest path worked lately where SABR failed for reasons not the video's own: it goes first until this time,
 * then the Settings choice again (0: nothing learned). A refusal by the bot check ends it (botRefusedNow) */
var learnedUntil = 0;
var LEARNED_MS = 30 * 60 * 1000;
/** The account's streams played where the guest's had failed (the player's ladder switched methods and started the
 * video anew by them): the last such video and when. A second video so within SWITCHED_MS makes the account's first
 * for every video for LEARNED_MS (sabrUntil; 0: not); one passing failure teaches nothing (up to 0.1.388 one switch
 * did: it took the guest's fallback and the Sound panel's offers away for 30 min; 0.1.389 learned from none, and a
 * 2017 HD LG, 32LJ600B, then stopped and started every video anew about 32 s in, 2026-12-05). It is the net under
 * a guest's way that fails on video after video for a cause the app has no memory of its own for. That TV's cause
 * has one since (YouTube's media server refusing a guest from about a minute into each video on: guestCut; the
 * player hands such a video over in place, player/own-player.ts handOverTo, which is no switch counted here: only
 * one that started the video anew is). What the rule still catches: a guest's media refused from a video's very
 * first piece on, which the cut does not hold (one learned at 0 s never counts as on: guestCut), and whatever fails
 * so next */
var switched: { id: string; at: number } | null = null;
var SWITCHED_MS = 10 * 60 * 1000;
var sabrUntil = 0;
/** SABR first for every video after YouTube's bot check refused the guest path (which it does for every video alike
 * while it lasts: a start would pay two refused requests first), until the guest path is asked again this much later.
 * With Settings › Streams by SABR off, SABR is for what the guest path cannot play, its starts being the slower: a start
 * that finds the check still on pays the refusal once (~0.3 s; one request while the check is known: streams), one that
 * finds it gone plays as a guest at most this long after (at once after the TV's address changed: addressSeen). That
 * long after a first refusal; twice as long after each refusal that follows one with no guest's
 * streams between them, BOT_MOST_MS at most: the check lasts days once it is on (a home's address, from 2026-11-27
 * on: every 10 minutes and at each start of the app it was asked and refused again, two requests each time that
 * tell YouTube of a client that does not take its no) */
var BOT_MS = 10 * 60 * 1000;
var BOT_MOST_MS = 60 * 60 * 1000;
/** A refusal of the guest kept as the TV's own (the bot check, the guest's cut, guest live: one fact, YouTube refusing
 * the guest on this line, met in three places): when it was met (at) and how long it is taken to hold after that
 * (wait, ms) */
interface Refusal {
    at: number;
    wait: number;
}
/** One kind of kept refusal: its storage key, what else a kept one needs to be taken (valid: the record's own fields;
 * at > 0 is every kind's), and the record as known (null: none; undefined: not read yet: knownOf reads it once a run) */
interface RefusalKind<T extends Refusal> {
    key: string;
    valid(x: T): boolean;
    now: T | null | undefined;
}

/** A kind's record as known, read from storage the first time a run asks for it */
function knownOf<T extends Refusal>(k: RefusalKind<T>): T | null {
    if (k.now === undefined) {
        var stored = load<T>(k.key);
        k.now = stored && stored.at > 0 && k.valid(stored) ? stored : null;
    }
    return k.now;
}

/** A kind's record learned anew or changed (x), or forgotten (null: its key gone); written only when it changes */
function keptAs<T extends Refusal>(k: RefusalKind<T>, x: T | null): void {
    k.now = x;
    if (x) {
        save(k.key, x);
    } else {
        forget(k.key);
    }
}

/** Whether a refusal learned at `at` for `wait` ms holds at now (a clock set back since: not) */
function holdsNow(x: Refusal | null, now: number): boolean {
    var since = x ? now - x.at : -1;
    return !!x && since >= 0 && since < x.wait;
}

/** The wait a refusal learned anew gets: first, or twice the last one where it was known before, until most */
function nextWait(before: Refusal | null, first: number, most: number): number {
    return before && before.wait ? Math.min(most, before.wait * 2) : first;
}

/** The bot check as the guest path last met it: when it refused, for how long SABR goes first after that (0: the
 * guest path is asked at the next start), the addresses it refused at (from: each as a number made of it, the
 * last FROM of them; none in a state kept before 2026-11-30), and how many guest's streams in a row have come since
 * (passed; none: the wait is not over, or nothing was asked since). null: not known. Kept, as the TV's own (the check
 * is its address's, whoever watches): a start of the app under it goes by SABR at once, and its wait goes on growing */
var BOT_KEY = 'youtube.botCheck';
var FROM = 4;
/** A known check is forgotten once this many guest's streams in a row have come (botStep 'came'). One alone does not end
 * it: a check that stands lets some videos through (the TV, 2026-12-11: one came at a start, and with the check
 * forgotten every tile's rest after it was refused twice and showed no preview until a video was opened). Up to
 * 0.1.402 that was mended at the other end, a first refusal learned wherever an account in use met it, a tile's rest
 * and a tile's length too: one stray refusal then put every start by SABR for 10 minutes and more, on a line the
 * check does not stand on (issue #40, an Android box: 4K starts of 3-4 s where they took 1 s). A first refusal is
 * learned by a start that SABR then plays, as before 0.1.401 (learnMethod; startedAhead for streams asked ahead of
 * that start); the check once known is found on again by whatever meets it (ask) */
var PASSES = 3;
/** How many guest's streams came in this run of the app (ask): a refusal held for a later start (refusedAhead) is an
 * old one once another came after it */
var guestCame = 0;
interface BotCheck extends Refusal {
    from?: number[];
    passed?: number;
}
var bot: RefusalKind<BotCheck> = { key: BOT_KEY, valid: function (x) { return x.wait >= 0; }, now: undefined };
/** The address YouTube sees this TV at, as the last signed-in reply's stream URL named it (addressOf; 0: none yet) */
var address = 0;
/** What moves the bot check's record (botStep) */
export type BotEvent = 'refused' | 'came' | 'address' | 'gone';

/** The bot check's rule, all of it: its record as known (null: none), an event, the time now and the TV's address now
 * (here) give the record after the event (the same one: nothing changes; null: forgotten). Pure: botBy keeps and tells
 * what it gives */
export function botStep(b: BotCheck | null, event: BotEvent, now: number, here: number): BotCheck | null {
    if (event === 'refused') {
        // The check refused the guest path (botRefusedNow): SABR first from now, for BOT_MS, or twice the wait before
        // where it was known (at another address than before it begins anew: wait 0, 'address'). Within a wait it
        // changes nothing (one refusal is told twice: by the request that met it, and by the start SABR then played)
        if (holdsNow(b, now)) {
            return b;
        }
        var from = (b && b.from || []).filter(function (a) { return a !== here; });
        return { at: now, wait: nextWait(b, BOT_MS, BOT_MOST_MS), from: (here ? from.concat([here]) : from).slice(-FROM) };
    }
    if (event === 'address') {
        // The TV at another address (addressSeen: here is the new one). Under a check known from other addresses alone
        // (the router started anew, another network), the check may not hold here: its wait is over, so the next start
        // asks the guest path (one request), and is back on it at once where it answers. An address the check already
        // refused at brings nothing (a line with two addresses, IPv4 and IPv6, goes between them)
        return b && b.wait && b.from && b.from.length && b.from.indexOf(here) < 0 ? { at: b.at, wait: 0, from: b.from } : b;
    }
    if (event === 'came' && b) {
        // A guest's streams came (ask). Under a known check its wait is over (the guest path first again, asked as
        // ever: streams) but it stays known, so the refusal that follows where it still stands is learned by whatever
        // meets it, a tile's rest too; after PASSES of them in a row it is forgotten
        var passed = (b.passed || 0) + 1;
        return passed >= PASSES ? null : { at: b.at, wait: 0, from: b.from, passed: passed };
    }
    // ('gone': SABR going first for it failed, botGone: it is no reason for SABR first then)
    return event === 'gone' ? null : b;
}

/** The bot check's record moved by an event (botStep): kept where it changed, and told in the Error log */
function botBy(event: BotEvent): void {
    var before = knownOf(bot);
    var after = botStep(before, event, Date.now(), address);
    if (after === before) {
        return;
    }
    keptAs(bot, after);
    if (!after) {
        problem('info', 'streams', 'YouTube\'s bot check is no longer taken to be on: a guest\'s requests are made as ever');
    } else if (event === 'refused') {
        // (what the app works around is told too: the Error log)
        problem('warn', 'streams', 'YouTube\'s bot check refuses a guest\'s requests here: the account\'s streams first, a guest\'s tried again in ' + Math.round(after.wait / 60000) + ' min',
            'status LOGIN_REQUIRED · bot check · wait ' + after.wait + ' ms · refused at ' + (after.from || []).length + ' address(es)');
    } else if (event === 'address') {
        problem('info', 'streams', 'another address than YouTube\'s bot check refused at: a guest\'s request is tried at the next start');
    } else if (after.passed === 1) {
        problem('info', 'streams', 'a guest\'s request got past YouTube\'s bot check: a guest\'s first again; the check stays known until ' + PASSES + ' in a row have');
    }
}

/** The address a stream URL was made for (its ip parameter: the one YouTube saw the request come from), as a number
 * made of it (the address itself is not kept); an IPv6 one by its network alone (its first four groups: the rest
 * changes by itself, day by day); 0: the URL names none */
function addressOf(url: string): number {
    var ip = decodeURIComponent((/[?&]ip=([^&]*)/.exec(url) || [])[1] || '');
    if (ip.indexOf(':') >= 0) {
        ip = ip.split(':').slice(0, 4).join(':');
    }
    var n = 0;
    for (var i = 0; i < ip.length; i++) {
        n = (n * 31 + ip.charCodeAt(i)) % 2147483647;
    }
    return ip ? n + 1 : 0;
}

/** A signed-in reply's stream URL came: the address it names is this TV's now (what that does to a known check:
 * botStep 'address') */
export function addressSeen(url: string): void {
    var now = addressOf(url);
    if (now && now !== address) {
        address = now;
        botBy('address');
    }
}

/** Whether the bot check is known to refuse the guest path now: it refused, and its wait is not over (a clock set
 * back since: not known). While it is, nothing asks the guest path: a start, a tile's rest (firstStreams), a tile's
 * length (views/tiles.ts) */
export function botOn(): boolean {
    return holdsNow(knownOf(bot), Date.now());
}

/** The bot check refused the guest path (botStep 'refused') */
function botRefusedNow(): void {
    // (newer than the guest path having worked where SABR failed: that went first for a while, each start and each
    // tile's rest then paying this refusal before SABR's streams)
    learnedUntil = 0;
    botBy('refused');
}

/** A start took over streams asked ahead of it (own-player.ts adopt: a tile's preview or its video loaded ahead, Up
 * next's): the bot check's refusal of a guest's way met as they were asked (refusedAhead) is learned now, by a video
 * that plays by the account's streams for it. Not an old one: where a guest's streams came since (a preview may
 * play for minutes; the check lets a guest in again, or the refusal was a stray one), nor where the check was learned
 * meanwhile (it is kept by its own rules from then) */
export function startedAhead(s: Streams): void {
    var held = s.refusedAhead;
    if (held) {
        s.refusedAhead = null;
        if (!knownOf(bot) && held.came === guestCame) {
            botRefusedNow();
        }
    }
}

/** The check is forgotten: SABR going first for it failed (it is no reason for SABR first then); PASSES guest's
 * streams in a row forget it too (botStep 'came') */
export function botGone(): void {
    botBy('gone');
}

/** YouTube's media server refusing the guest's media past a point in each video, on a line that answers (a viewer's
 * LG 32LJ600B, 2026-12-09: every video's requests from about 61 s of content on answered HTTP 403, the playhead 30 s
 * behind, and the new URLs of a renewal refused again there within a second; likely a proof the guest's requests lack,
 * and not seen from our own addresses): as the TV met it last, when (at), how long it is taken to hold after that
 * (wait, ms; 0: the guest's streams are trusted again) and where in the video it came (s, the refused request's
 * start). While it holds, the player hands a guest's video that runs past it over to the account's streams before it
 * gets there (own-player.ts handOverAhead: their one request in place of the refused one, the renewal and its
 * refusal), and the guest's way still starts each video (the faster start). Once its wait is over a video plays as a
 * guest's again; refused again, it is learned again for twice the wait (GUEST_CUT_MOST_MS at most); one played past
 * it unrefused forgets it (guestCutPassed). Kept as the TV's own (the refusal is its line's, whoever watches) */
var GUEST_CUT_KEY = 'youtube.guestCut';
var GUEST_CUT_MS = 30 * 60 * 1000;
var GUEST_CUT_MOST_MS = 8 * 60 * 60 * 1000;
/** A refusal this near the point learned is the same one (s): its place goes by the guest's requests' pieces */
var GUEST_CUT_NEAR_S = 10;
/** A guest's video played this far past the point unrefused shows it lifted (s) */
var GUEST_CUT_PAST_S = 5;
interface GuestCut extends Refusal {
    s: number;
}
var cut: RefusalKind<GuestCut> = { key: GUEST_CUT_KEY, valid: function (x) { return x.wait >= 0 && x.s > 0; }, now: undefined };

/** Where in a video the guest's media is refused on this TV now (s; 0: not known to be, or its wait is over, or the
 * clock was set back since) */
export function guestCut(): number {
    var c = knownOf(cut);
    return c && holdsNow(c, Date.now()) ? c.s : 0;
}

/** Whether a refusal of the guest's media from t (s) on is the one this TV knows (guestCut, its wait over or not): no
 * renewal is tried for it (the ladder: the other way at once) */
export function guestCutAt(t: number): boolean {
    var c = knownOf(cut);
    return !!c && Math.abs(t - c.s) <= GUEST_CUT_NEAR_S;
}

/** Whether a video started at `at` (s; none given: not known) starts where the guest's media is refused on this TV now
 * (guestCut, from GUEST_CUT_NEAR_S before it on), an account signed in: its streams are asked as the account's first.
 * Asked as a guest's, they came, their first media request was refused, a renewal was tried where the place was not
 * near enough the point (guestCutAt) and refused, and only then were the account's asked (the TV, 2026-12-17: the
 * picture after 2.6 s, a warning in the Error log). With nobody signed in, as the player's handover ahead: none
 * (accountInUse: the account whose settings are in use, set from the same sign-in someoneSignedIn reads, main.ts
 * ownSettings, and known at once as a start chooses its way; one that has since lost its sign-in costs one failed
 * request of the account's, then the guest's as before) */
export function pastGuestCut(at?: number): boolean {
    var c = guestCut();
    return !!c && at !== undefined && at >= c - GUEST_CUT_NEAR_S && accountInUse();
}

/** The guest's media was refused from s on in a video, on a line that answers, new URLs refused there too (or a
 * refusal there known already): learned for GUEST_CUT_MS, or twice the last wait where it was known (refused again
 * after its wait), until GUEST_CUT_MOST_MS. Within a wait only its place is taken (one refusal is not two) */
export function guestCutSeen(s: number): void {
    var before = knownOf(cut);
    // (by guestCut, not by the record's own wait: one learned at 0 s, a video's very first piece refused, is known and
    // never counts as on)
    var on = guestCut() > 0;
    var learned: GuestCut = { at: on && before ? before.at : Date.now(), wait: on && before ? before.wait : nextWait(before, GUEST_CUT_MS, GUEST_CUT_MOST_MS), s: s };
    keptAs(cut, learned);
    if (!on) {
        problem('warn', 'streams', 'YouTube refuses a guest\'s media here from about ' + Math.round(s) + ' s into a video: the account\'s streams take over before that for ' +
            Math.round(learned.wait / 60000) + ' min', 'refused from ' + s.toFixed(1) + ' s · the line answers · new addresses refused alike · wait ' + learned.wait + ' ms');
    }
}

/** A guest's video played from `from` to t (s) with none of its media refused and no jump: having played across the
 * point learned (its wait over), the refusal is taken to be lifted and forgotten (a start or a jump past the point
 * tells nothing: the refusal may hold only for a playback that loads its way there) */
export function guestCutPassed(from: number, t: number): void {
    var c = knownOf(cut);
    if (c && !guestCut() && from < c.s && t > c.s + GUEST_CUT_PAST_S) {
        keptAs(cut, null);
        problem('info', 'streams', 'a guest\'s video played past ' + Math.round(c.s) + ' s unrefused: YouTube\'s refusal there is no longer taken to hold');
    }
}

/** YouTube's media server refusing a guest's live streams on this TV's line (the TV, 2026-12-17: each of three live
 * starts of an evening had the guest's pieces refused, HTTP 403, about 30 s in, new addresses refused alike 30 s later,
 * and the account's played after a restart that skipped 5 s): when the TV met it (at) and how long it is taken to hold
 * (wait, ms). While it holds, with an account in use, a live stream plays on the account's streams from its start
 * (liveByAccount) and a guest's refused goes over to them at once (the ladder). Learned for GUEST_CUT_MS, after its
 * wait for twice it (GUEST_CUT_MOST_MS at most); a guest's live stream played GUEST_LIVE_PLAYED_S unrefused after the
 * wait forgets it. Kept as the TV's own, as the guest cut */
var GUEST_LIVE_KEY = 'youtube.guestLive';
/** A guest's live stream played this long unrefused shows the refusal lifted (s: it came about 30 s into a start) */
export var GUEST_LIVE_PLAYED_S = 90;
var guestLive: RefusalKind<Refusal> = { key: GUEST_LIVE_KEY, valid: function (x) { return x.wait > 0; }, now: undefined };

/** Whether a live stream plays on the account's streams now: the guest's refused on this TV (its live ones, or its
 * videos' media past a point, guestCut: the same refusal of a guest's media on this line, seen together on the TV
 * 2026-12-17), an account in use (accountInUse, as pastGuestCut). Known from the videos' only, a guest's live stream
 * started and played ~60 s, its media refused twice, then a start anew on the account's (4.6 MB fetched again); live
 * on the account's from the start is no slower (the TV, 2026-12-18, AJE: 1.03 and 1.25 s to its moving picture
 * against 1.27-1.51 s by the guest's) */
export function liveByAccount(): boolean {
    return (holdsNow(knownOf(guestLive), Date.now()) || guestCut() > 0) && accountInUse();
}

/** Whether s are a guest's live stream where this TV's are refused now (liveByAccount): the account's are taken instead */
function refusedLive(s: Streams): boolean {
    return !!s.live && !s.sabr && !s.drm && liveByAccount();
}

/** A guest's live stream refused, new addresses refused too, on a line that answers (the ladder took the account's) */
export function guestLiveSeen(): void {
    var before = knownOf(guestLive);
    if (holdsNow(before, Date.now())) {
        return;
    }
    var learned = { at: Date.now(), wait: nextWait(before, GUEST_CUT_MS, GUEST_CUT_MOST_MS) };
    keptAs(guestLive, learned);
    problem('warn', 'streams', 'YouTube refuses a guest\'s live streams here: they play on the account\'s streams from their start for ' + Math.round(learned.wait / 60000) + ' min',
        'live media refused · new addresses refused alike · wait ' + learned.wait + ' ms');
}

/** A guest's live stream played GUEST_LIVE_PLAYED_S unrefused: the refusal learned, its wait over, is forgotten */
export function guestLivePlayed(): void {
    var known = knownOf(guestLive);
    if (known && !holdsNow(known, Date.now())) {
        keptAs(guestLive, null);
        problem('info', 'streams', 'a guest\'s live stream played unrefused: YouTube\'s refusal of them is no longer taken to hold');
    }
}

/** Videos the guest path refused for a reason of their own (an age check, members only) and SABR played, and when:
 * SABR goes first for them for LEARNED_MS (each of their starts and preloads paid the refusal first) */
var signedInOnly: { [id: string]: number } = {};

/** Whether the account's streams (SABR) are asked first now, for video id if given. The rules, the first that holds
 * deciding:
 * 1. A video only SABR played lately (signedInOnly): SABR, for that video.
 * 2. The guest path learned (learnedUntil: the account's way failed lately for a reason aboutTheVideo does not count
 *    as the video's, formats that came copy-protected alone among them, and a guest's streams came; or the ladder
 *    went from the account's streams to a guest's and those played): a guest's, for every video, whatever stands
 *    below. For rules 4 and 5 it is the only end for an account's way that fails by itself (its sign-in lost, its
 *    player script): they then do not pay a failed request at every start. So also at a start past the guest's cut:
 *    a guest's streams come, their media is refused there, and the player asks the account's after it (about 2.6 s
 *    to the picture on the TV, pastGuestCut). It can hold while the bot check is known: learned by the ladder's way
 *    (the check lets some videos through), or from copy-protected formats alone, which leave the check known
 *    (playableStreams).
 * 3. The bot check known, its wait running (botOn): SABR. A refusal by the check erases 2 (botRefusedNow); the
 *    account's way failing for a reason not the video's forgets the check itself (botGone, playableStreams: asked
 *    first or second; not for copy-protected formats alone, nor, asked second, for a server's error).
 * 4. Two switches to SABR (sabrUntil): SABR. Learning it erases 2 (switchedToSabr), and 2 learned erases it
 *    (learnMethod).
 * 5. sabrFirst: Settings › Streams by SABR or a sound only those streams have (signedInFirst), or a start past the
 *    guest's cut (pastGuestCut).
 * (tests/youtube-memory-tripwire.test.mjs walks this order) */
export function sabrFirstNow(sabrFirst: boolean, id?: string): boolean {
    if (id && learnedNow(signedInOnly, id)) {
        return true;
    }
    var now = Date.now();
    return now < learnedUntil ? false : botOn() || now < sabrUntil || sabrFirst;
}

/** The account's streams played video id after the guest's failed it (the player's ladder switched methods): the
 * second such video within SWITCHED_MS makes them first for every video for LEARNED_MS (switched) */
export function switchedToSabr(id: string): void {
    var now = Date.now();
    if (switched && switched.id !== id && now - switched.at < SWITCHED_MS) {
        switched = null;
        learnedUntil = 0;
        sabrUntil = now + LEARNED_MS;
        problem('warn', 'streams', 'a guest\'s streams failed on two videos in a row where the account\'s played: the account\'s first for ' + LEARNED_MS / 60000 + ' min');
        return;
    }
    switched = { id: id, at: now };
}

/** What decides how a video's streams are asked now, in words for the head of the Error log's page (a state, not a
 * failure: YouTube's bot check may be on for days while nothing fails, as nothing it would refuse is asked). Read as
 * the page opens: nothing is asked for it */
export function routeState(): string[] {
    var now = Date.now();
    var state: string[] = [];
    var b = knownOf(bot);
    if (b) {
        var left = b.at + b.wait - now;
        state.push('YouTube\'s bot check refused a guest\'s request here on ' + dayMonth(b.at) + ' ' + clock24(b.at) + ': ' +
            (b.passed ? b.passed + ' of a guest\'s requests got past it since: it stays known until ' + PASSES + ' in a row have' :
                'one is tried again ' + (left > 0 && now >= b.at ? 'in ' + Math.ceil(left / 60000) + ' min' : 'at the next start')));
    }
    if (now < learnedUntil) {
        state.push('the account\'s streams failed where a guest\'s played: a guest\'s first for ' + Math.ceil((learnedUntil - now) / 60000) + ' more min');
    }
    if (now < sabrUntil) {
        state.push('a guest\'s streams failed on two videos in a row where the account\'s played: the account\'s first for ' + Math.ceil((sabrUntil - now) / 60000) + ' more min');
    }
    var c = knownOf(cut);
    if (c) {
        var due = c.at + c.wait - now;
        state.push('YouTube refused a guest\'s media here from ' + Math.round(c.s) + ' s into a video on ' + dayMonth(c.at) + ' ' + clock24(c.at) + ': ' +
            (due > 0 && now >= c.at ? 'the account\'s streams take over before that for ' + Math.ceil(due / 60000) + ' more min, and start a video opened past it, and live streams' :
                'a guest\'s video plays past it again, to see'));
    }
    var l = knownOf(guestLive);
    if (l) {
        var left = l.at + l.wait - now;
        state.push('YouTube refused a guest\'s live stream here on ' + dayMonth(l.at) + ' ' + clock24(l.at) + ': ' +
            (left > 0 && now >= l.at ? 'live streams play on the account\'s streams from their start for ' + Math.ceil(left / 60000) + ' more min' : 'a guest\'s live stream plays again, to see'));
    }
    state.push('a video\'s streams are asked first ' + (sabrFirstNow(signedInFirst()) ? 'as the account (signed in)' : 'as a guest'));
    return state;
}

/** Whether a live stream that SABR's streams came for first (s, by sabr) is asked of the guest path too, its streams
 * the ones to play where they come: the guest's own addresses are what a start is fetched ahead of (nothing is fetched
 * ahead of the account's: player/live-sabr.ts) and what has played live streams all along, and SABR going first is
 * Settings' or a sound's choice, made for videos. Not while the bot check is known to refuse the guest path (learned
 * by it: every start would pay the refusals) */
export function guestLiveToo(s: Streams, sabr: boolean): boolean {
    return sabr && !!s.live && !botOn() && !liveByAccount();
}

/** Whether video id was learned in (signedInOnly, iosOnly) within LEARNED_MS: only SABR played it lately (the guest
 * path refused it for a reason of its own), or the iOS client did */
function learnedNow(learned: { [id: string]: number }, id: string): boolean {
    var at = learned[id];
    return !!at && Date.now() - at < LEARNED_MS;
}

/** What learned (signedInOnly, iosOnly) holds from LEARNED_MS ago or longer taken out (now: the time) */
function forgetLearned(learned: { [id: string]: number }, now: number): void {
    for (var other in learned) {
        if (now - learned[other] >= LEARNED_MS) {
            delete learned[other];
        }
    }
}

/** Videos the iOS client played (made for kids: VISIONOS refuses them as unplayable), and when: for LEARNED_MS the
 * guest's way asks the iOS client for them at once (a start again or a preload: no VISIONOS refusal first; a renewal
 * goes by its streams' own mark, Streams.ios, whenever it comes) */
var iosOnly: { [id: string]: number } = {};

/** Video id marked as the iOS client's (on) or no longer */
function iosLearned(id: string, on: boolean): void {
    var now = Date.now();
    forgetLearned(iosOnly, now);
    if (on) {
        iosOnly[id] = now;
    } else {
        delete iosOnly[id];
    }
}

/** The method (sabr or as a guest) played where the other failed (why: the other's reason, if known; none: the
 * player's ladder switched methods for a start that did not move). SABR goes first for every video after the bot
 * check (botRefused: for BOT_MS, longer after each refusal in a row, kept over a start of the app) or after the
 * ladder's switch to SABR played a second video within SWITCHED_MS (switchedToSabr), and for one video (id) after a
 * refusal about that video (an age check, members only: it is then played by SABR alone); any other single failure of
 * the guest path teaches nothing: the next start asks as a guest again. The guest path goes first for a while after
 * SABR failed for a reason not the video's own */
export function learnMethod(sabr: boolean, why?: NoStreams, id?: string): void {
    var now = Date.now();
    var video = !!why && aboutTheVideo(why);
    if (sabr && !!why && botRefused(why)) {
        botRefusedNow();
    } else if (!sabr && !video) {
        learnedUntil = now + LEARNED_MS;
        sabrUntil = 0;
        switched = null;
        problem('warn', 'streams', 'the account\'s streams failed where a guest\'s played: a guest\'s first for ' + LEARNED_MS / 60000 + ' min');
    } else if (sabr && id && video) {
        forgetLearned(signedInOnly, now);
        signedInOnly[id] = now;
    }
}

/** What a refusal says: of both ways failed, the one that leads alone ('' where it said nothing), not the other's words
 * after it */
export function saidBy(e: NoStreams): string {
    return (e.first !== undefined ? e.first : e.reason) || '';
}

/** A failure that is about the video, not the method: an age check, members only, private, paid, region, no SABR
 * stream (the reply names none), removed (not the player script failing for SABR: SABR_SCRIPT) */
export function aboutTheVideo(e: NoStreams): boolean {
    return e.status === 'NO_SABR' || noneCanPlay(e) || /\b(age|members?|private|premium|purchase|rent(al|ed)?|country)\b/i.test(saidBy(e));
}

/** YouTube's own word on the video (not NO_SABR, the app's for a reply with nothing in it to play) */
export function saidOfVideo(e: NoStreams): boolean {
    return aboutTheVideo(e) && e.status !== 'NO_SABR';
}

/** A refusal only YouTube's player may get past: paid (bought, rented, Premium) or members-only, by YouTube's reason
 * (the first way's, else the one for the log), or formats that came copy-protected alone (protectedOnly). Offered to
 * the viewer, never handed over (own-player.ts giveUp) */
export function onlyYouTubePlays(e: NoStreams): boolean {
    return protectedOnly(e) || /\b(members?|premium|purchase[sd]?|payment|rent(al|ed)?|paid)\b/i.test(saidBy(e));
}

/** Which refusal leads where both ways failed (e: the first way's, other: the second's): the first's; but the
 * second's where that alone is one only YouTube's player may get past (the viewer is offered it, whatever the first
 * way was refused for: the bot check, an age check), where the first is the bot check, which is of the connection, and
 * the second YouTube's word on the video, or where the first is SABR having no stream for a live one, which says nothing
 * of the video. (A guest told to sign in for the video, with an account in use: bothWaysFailed) */
export function leading(e: NoStreams, other: NoStreams): NoStreams {
    return onlyYouTubePlays(other) && !onlyYouTubePlays(e) || botRefused(e) && saidOfVideo(other) || e.status === 'NO_SABR' && !!other.reason ? other : e;
}

/** A video the account got in copy-protected formats alone: what its pieces and its licence are asked with
 * (player/drm-engine.ts, player/keys.ts) */
export interface Drm {
    /** The video's id, and the licence service's word for it (the reply's drmParams) */
    id: string;
    params: string;
    /** The client version the pieces are asked with (the reply's client's), and the playback's id (cpn) */
    cver: string;
    cpn: string;
    /** When the reply came (ms): the media server holds a playback's first pieces about 3 s counted from then */
    at: number;
    /** The key system it plays by (api/key-system.ts: 'playready'; none named: Widevine), and whether by the older
     * prefixed interface (player/keys.ts) */
    system?: string;
    prefixed?: boolean;
}

/** Whether this device plays copy-protected formats itself: a browser with a key system interface (the standard one,
 * or the older prefixed one: api/key-system.ts) and Media Source (webOS 3 and later; webOS 1-2 have neither key
 * interface); on Android its own player, where it is on in
 * Settings and the APK's shell has a key system's way (android/native.ts drm: Android's Widevine; the web view's
 * refuses the key system, seen 2026-12-01 on the emulator: such a video goes to YouTube's player there, as before) */
export function drmHere(): boolean {
    if (android()) {
        var layer = nativeLayer() as { drm?: boolean } | undefined;
        return !!layer && !!layer.drm && prefs().nativePlayer;
    }
    return (standardHere() || prefixedHere()) && typeof MediaSource !== 'undefined';
}

/** Whether every format of a protected reply has an address: of its own (as most have), or signed (signatureCipher:
 * label music, Vevo's; its signature worked out by the player script, signedAddress) */
function ownAddresses(reply: any): boolean {
    return (reply.streamingData.adaptiveFormats as any[]).every(function (f) { return !!(f.url || f.signatureCipher || f.cipher); });
}

/** A signed address (signatureCipher: the scrambled signature s, its parameter's name sp, the address) with its
 * signature worked out by the player script (PlayerScript.sig), as YouTube's own app asks it */
function signedAddress(cipher: string, script: PlayerScript): Promise<string> {
    var q = query(cipher);
    var url = q.url || '';
    return script.sig(q.s || '').then(function (sig) {
        return url + (url.indexOf('?') < 0 ? '?' : '&') + (q.sp || 'signature') + '=' + encodeURIComponent(sig);
    });
}

/** A protected reply's format the device's key system takes: H.264 and VP9 pictures and AAC sound with an address;
 * in HDR too, its licence asked for HDR as YouTube's TV player asks it (keys.ts licenceBody), but not on Android
 * (its own player asks the licence for SDR: android/native.ts) */
export function drmPlayable(f: any, system?: string): boolean {
    return !!f.url && keyable(f, system);
}

/** A protected format the key system (api/key-system.ts; none named: Widevine) takes, whatever its address
 * (drmPlayable; a signed one is signed only so): PlayReady only where YouTube names it (H.264 and AAC) */
function keyable(f: any, system?: string): boolean {
    var k = keySystemOf(system);
    return !!f.drmFamilies && (!k.family || f.drmFamilies.indexOf(k.family) >= 0) && k.takes.test(f.mimeType || '') &&
        (!eotfOf(f) || !android()) && shown(f) && supported(f);
}

/** A format's length (ms) as its address tells it (dur, s), else the video's (s): a protected format names none */
export function addressLength(url: string, length: number): number {
    return Math.round((+((/[?&]dur=([0-9.]+)/.exec(url) || [])[1]) || length) * 1000);
}

/** url with its n transformed by the player script (transforms: those asked already, by n: the formats of a reply
 * share one as a rule) */
function withN(url: string, script: PlayerScript, transforms: { [n: string]: Promise<string> }): Promise<string> {
    var n = (/[?&]n=([^&]*)/.exec(url) || [])[1];
    if (!n) {
        return Promise.resolve(url);
    }
    var asked = transforms[n] = transforms[n] || script.n(decodeURIComponent(n));
    return asked.then(function (changed: string) {
        return url.replace(/([?&]n=)[^&]*/, '$1' + encodeURIComponent(changed));
    });
}

/** A protected reply's streams (drmHere, ownAddresses): a signed address signed (signedAddress), each address's n
 * transformed, as every address the player is given, its formats' lengths from their addresses where the reply names
 * none; rejects as SABR_SCRIPT where the transform fails, as PROTECTED where a signature does (YouTube's player is
 * offered for it, as before signed ones were played here) */
export function protectedStreams(id: string, reply: any, script: PlayerScript, cver: string): Promise<Streams> {
    // (the media server's hold on the first pieces counts from the reply: Drm.at, not from after the signing)
    var at = Date.now();
    return keySystemFor(id).then(function (system) {
        if (!system) {
            throw { status: 'PROTECTED', reason: 'YouTube sent the account copy-protected formats only (no key system granted here)' } as NoStreams;
        }
        return protectedBy(system, id, reply, script, cver, at);
    });
}

/** protectedStreams by key system */
function protectedBy(system: string, id: string, reply: any, script: PlayerScript, cver: string, at: number): Promise<Streams> {
    var transforms: { [n: string]: Promise<string> } = {};
    var formats: any[] = reply.streamingData.adaptiveFormats;
    var length = +(reply.videoDetails && reply.videoDetails.lengthSeconds) || 0;
    // (a signature the script's code failed on, not n: YouTube's player offered; the script not running or its worker
    // not answering is the script's failure, SABR_SCRIPT, as for n (a stop, OK to try again). Each a worker's round trip,
    // so only the formats the key system takes are signed, the others left without an address: drmPlayable)
    var sigFailed = false;
    return Promise.all(formats.map(function (f) {
        var signed = !f.url && keyable(f, system) ? signedAddress(f.signatureCipher || f.cipher, script).then(null, function (e: Error & { signature?: boolean }) {
            sigFailed = sigFailed || !!e.signature;
            throw e;
        }) : null;
        if (!f.url && !signed) {
            return undefined;
        }
        return (signed || Promise.resolve(f.url as string)).then(function (address) {
            f.approxDurationMs = f.approxDurationMs || String(addressLength(address, length));
            return withN(address, script, transforms);
        }).then(function (url) {
            f.url = url;
        });
    })).then(function () {
        var s = streamsOf(reply, true, function (f) { return drmPlayable(f, system); });
        s.drm = { id: id, params: reply.streamingData.drmParams || '', cver: cver, cpn: newCpn(), at: at, system: system, prefixed: keysPrefixed() };
        return s;
    }, function (e: Error) {
        throw (sigFailed ? { status: 'PROTECTED', reason: 'YouTube sent the account copy-protected formats only, signed (their signature: ' + e.message + ')' } :
            { status: 'SABR_SCRIPT', reason: e.message }) as NoStreams;
    });
}

/** Whether a /player reply has formats and every one of them copy-protected (drmFamilies: Widevine, PlayReady), which
 * only YouTube's own player decodes. YouTube sends some accounts' TV clients most videos so, an experiment of its own
 * that comes and goes (yt-dlp issue 12563; the owner's account on 2026-12-01: 14 of 17 videos, "Me at the zoo" among
 * them), while a guest gets the same videos unprotected */
export function protectedAlone(reply: any): boolean {
    var formats: any[] = reply.streamingData && reply.streamingData.adaptiveFormats || [];
    return formats.length > 0 && formats.every(function (f) { return !!f.drmFamilies; });
}

/** A refusal that is YouTube's copy protection on every format the account was given (askSigned: the status
 * PROTECTED is the app's own word for it). A guest's streams are asked for in their place, as after any failure of
 * the account's (playableStreams); where those do not come either, only YouTube's player plays the video, and it
 * is offered (onlyYouTubePlays) */
export function protectedOnly(e: NoStreams): boolean {
    return e.status === 'PROTECTED';
}

/** A live stream or a premiere not begun yet, as YouTube's reply describes it for its own players' waiting screen
 * (playabilityStatus.liveStreamability's offline slate, seen 2026-12-07 on the TV and web clients): when it is to begin
 * (ms since 1970; 0: not told, as for a stream that went offline), its picture (the slate's largest, else the video's
 * own), how often those players ask YouTube again meanwhile (ms), its title and channel where the reply names them
 * (the TV client's did not: ''), and the account's reminder of it (null: none offered) */
export interface Upcoming {
    start: number;
    picture: string;
    poll: number;
    title: string;
    channel: string;
    remind: Remind | null;
}

/** The account's reminder of a stream not begun yet, the slate's Notify me (YouTube tells the account's devices, its
 * phone too, when it begins): whether it is set, and YouTube's commands that set it and take it off (api/watch.ts run).
 * Offered to an account only: a guest's slate has a button that asks to sign in (seen on the TV, 2026-12-07) */
export interface Remind {
    set: boolean;
    on: any;
    off: any;
}

/** What YouTube asks its own players to wait between asks for a stream not begun yet, where its reply does not say */
var UPCOMING_POLL_MS = 15000;

/** The waiting screen's description in a reply that did not play (playable: its playabilityStatus, details: its
 * videoDetails), where it is one of a stream not begun yet; else undefined */
export function upcomingOf(playable: any, details: any): Upcoming | undefined {
    // (only YouTube's "not begun yet": a members-only or age-checked premiere's refusal may tell isUpcoming too, and is
    // a refusal)
    if (!playable || playable.status !== 'LIVE_STREAM_OFFLINE') {
        return undefined;
    }
    var live = playable.liveStreamability && playable.liveStreamability.liveStreamabilityRenderer;
    var slate = live && live.offlineSlate && live.offlineSlate.liveStreamOfflineSlateRenderer || {};
    // (the largest of each list: picture's fill past any width)
    return {
        start: (+slate.scheduledStartTime || 0) * 1000,
        picture: picture(slate.thumbnail, 0, 1e9) || picture(details && details.thumbnail, 0, 1e9),
        poll: +(live && live.pollDelayMs) || UPCOMING_POLL_MS,
        title: details && details.title || '',
        channel: details && details.author || '',
        remind: remindOf(first(slate.actionButtons, 'toggleButtonRenderer'))
    };
}

/** The account's reminder in a slate's toggle (its Notify me, "Notification on" while set), else null */
function remindOf(toggle: any): Remind | null {
    var on = first(toggle && toggle.defaultServiceEndpoint, 'addUpcomingEventReminderEndpoint');
    var off = first(toggle && toggle.toggledServiceEndpoint, 'removeUpcomingEventReminderEndpoint');
    return on && off ? { set: !!toggle.isToggled, on: { addUpcomingEventReminderEndpoint: on }, off: { removeUpcomingEventReminderEndpoint: off } } : null;
}

/** Removed, or a live stream not live yet: no method plays it, nor YouTube's player */
export function noneCanPlay(e: NoStreams): boolean {
    return e.status === 'ERROR' || e.status === 'LIVE_STREAM_OFFLINE';
}

/** Why YouTube refused a video (e), as its player says it in the app's language: the requests ask in English (their
 * reasons are read here), so in another language the guest's is asked once more in it; '' where that one was not
 * refused alike (the bot check, where the account's word on the video leads: not asked) or did not answer */
export function reasonInLanguage(id: string, e: NoStreams): Promise<string> {
    if (inEnglish()) {
        // (both ways refused: the first's own, not the other's after it)
        return Promise.resolve(saidBy(e));
    }
    if (e.first && botCheck(e) && !botCheck({ reason: e.first })) {
        return Promise.resolve('');
    }
    return visitor(false).then(function (visitorId) {
        return askPlayer(id, visitorId, youtubeLanguage());
    }).then(function (reply) {
        var playable = reply && reply.playabilityStatus || {};
        return playable.status === e.status && playable.reason || '';
    }, function () {
        return '';
    });
}

/** The streams asked ahead of a start (at: where it would start, s), and for a tile's preview: as a guest
 * (age-restricted videos are not prepared: SABR needs YouTube's player script), or SABR first where a start would ask
 * so (signedInFirst), or for a video only SABR played lately (sabrFirstNow) */
export function firstStreams(id: string, at?: number): Promise<Streams> {
    // (a guest's list short of what the video has: the other method's asked now, ahead of the start, not at OK)
    // (and a guest's live stream where this TV's are refused: the account's, liveByAccount)
    return sabrFirstNow(firstBySabr(at), id) ? playableStreams(id, true, undefined, at) : streams(id).then(function (s) { return shortOf(s) || refusedLive(s) ? playableStreams(id, false) : s; }, function (e: NoStreams) {
        // (refused by the bot check, known: the streams a start would ask for now, SABR's)
        if (botRefused(e) && botOn()) {
            return playableStreams(id, true);
        }
        throw e;
    });
}

/** A video's streams for the own player: as a guest, else via SABR (age check, members only); sabrFirst reverses
 * the order, as does the method that worked lately (sabrFirstNow). If both fail, rejects with the leading reason (the
 * first's as a rule: leading; and the other's), or the TV client's where both were refused alike (refused). With asking (a viewer waiting), each method's
 * request is asked again if it hangs (patient), and the other method asked only while asking says they are still
 * wanted (asking(sabr, again): the method about to be asked, and whether as a hanging request's ask again). at: where
 * the start is (s), where known: where the guest's media is refused, the account's first and no guest's taken in their
 * place (pastGuestCut) */
export function playableStreams(id: string, sabrFirst: boolean, asking?: Asking, at?: number): Promise<Streams> {
    var past = pastGuestCut(at);
    var sabr = sabrFirstNow(sabrFirst || past, id);
    // (a video only SABR plays is marked so as when the guest path refused it: the player does not switch to that path)
    var signedIn = sabr && learnedNow(signedInOnly, id);
    var by = function (viaSabr: boolean): Promise<Streams> {
        var ask = function (fresh: boolean): Promise<Streams> { return streamsBy(id, viaSabr, '', fresh); };
        return asking ? patient(ask, function () { return asking(viaSabr, true); }, stuckFor(viaSabr)) : ask(false);
    };
    // s as its method's alone (onlyBy), and what the other method's failure teaches (learnMethod). The bot check's first
    // refusal only where a video is started: by the viewer waiting here, or, asked ahead of a start (a tile's rest,
    // Up next's video prepared), by the start that takes these streams over (refusedAhead, startedAhead). Met ahead
    // and never played, a stray refusal would put every start after it on the account's streams for the check's
    // wait, and where those come copy-protected, on their slower start. A check known is learned again wherever it
    // is met, by the request itself (ask)
    // (came: guestCame as the failure came, which for a guest's way asked first is before the account's request)
    var learned = function (viaSabr: boolean, e: NoStreams, s: Streams, came: number): Streams {
        var only = onlyBy(s);
        if (!asking && viaSabr && botRefused(e)) {
            if (!knownOf(bot)) {
                only.refusedAhead = { came: came };
            }
        } else {
            learnMethod(viaSabr, e, id);
        }
        return only;
    };
    return by(sabr).then(function (s) {
        if (signedIn) {
            return onlyBy(s);
        }
        // (the account's copy-protected, played through the device's keys: a guest's unprotected streams first where a
        // guest is let in, their start the quicker, unless the viewer chose the protected list's higher quality
        // (fuller); not while the bot check is known to refuse them, nor at a start where the guest's media is)
        if (s.drm && !botOn() && !past && stillWanted(asking, false)) {
            // (the guest's not marked as the only way: the account's played here, and the ladder may go back to them;
            // what its refusal teaches: learned)
            return by(false).then(function (guest) { return fuller(guest, s); }, function (e: NoStreams) { return learned(true, e, s, guestCame); });
        }
        // A live stream by SABR first: the guest's where YouTube gives it (guestLiveToo: as before SABR played one,
        // when it answered "no SABR stream" and the guest path was asked), the account's kept for where it is
        // refused (what that teaches: learned); not once the viewer has gone
        if (guestLiveToo(s, sabr) && stillWanted(asking, false)) {
            return by(false).then(null, function (e: NoStreams) { return learned(true, e, s, guestCame); });
        }
        // (a guest's live stream where this TV's are refused about 30 s in: the account's instead, from the start, one
        // request more; theirs failing, the guest's as before)
        if (refusedLive(s) && stillWanted(asking, true)) {
            return by(true).then(null, function () { return s; });
        }
        // Short of what the video has for this device (Streams.short): the other method's list, taken where it has
        // a higher format the device plays (one request more, for such a video alone; not once the viewer has gone)
        // (nor a guest's list while the bot check is known to refuse it, nor at a start where the guest's media is: a
        // request for a refusal)
        if (!shortOf(s) || !stillWanted(asking, !sabr) || sabr && (botOn() || past)) {
            return s;
        }
        return orFuller(s, function () { return sabr ? streams(id) : sabrStreams(id); });
    }, function (e: NoStreams) {
        // Removed, an upcoming live stream, or no network: the other method cannot play it either; nor is it asked once
        // the viewer has gone, or for a request let go (askAnew)
        // (nor for a server's error: YouTube's side failing, not the method, whose other way it serves alike: nothing
        // learned of the method or the bot check from it, and the ladder asks again: patient, own-player.ts load)
        if (noneCanPlay(e) || noAnswer(e) || letGo(e) || serverError(e) || !stillWanted(asking, !sabr)) {
            throw e;
        }
        var kept = protectedOnly(e);
        var came = guestCame;
        // (nor a guest's, ahead of a start, for a video the account got copy-protected while the bot check is known
        // to refuse a guest here: a request for a refusal, twice over, at every tile the focus rests on. A viewer's
        // start asks it: the check lets some videos through)
        if (kept && sabr && !asking && botOn()) {
            throw e;
        }
        // (SABR, first for the bot check, failed for a reason not the video's: nobody signed in any more, its script:
        // the starts after this one go by Settings again, not each by a SABR request that fails. Not for formats
        // that came copy-protected: the account's way answered, and the check is as known as before)
        if (sabr && !aboutTheVideo(e) && !kept) {
            botGone();
        }
        return by(!sabr).then(function (s) {
            // (the iOS client's, as a video VISIONOS refused and the iOS client played lately is asked of it at once:
            // the way of such a video, told as the both-failed way's is, and nothing learned for other videos)
            if (s.ios) {
                problem('info', 'streams', id + ': ' + (sabr ? 'the account\'s streams' : 'a guest\'s streams') + ' did not come (' + refusal(e) + '): the iOS client\'s came');
                return onlyBy(s);
            }
            // (the first way's failure worked around: told all the same. A refusal about the video itself, an age
            // check or members only, is the way of such a video and no failure of the app's; whether it then
            // plays is not this place's to say: a tile's rest asks here too)
            problem(aboutTheVideo(e) ? 'info' : 'warn', 'streams', id + ': ' + (sabr ? 'the account\'s streams' : 'a guest\'s streams') + ' did not come (' + refusal(e) + '): ' +
                (sabr ? 'a guest\'s' : 'the account\'s') + ' came', rawOf(e));
            return learned(!sabr, e, s, came);
        }, function (other: NoStreams) {
            // (the account's way, asked second, failed for a reason not the video's: as where it went first, above;
            // else a known check this start's guest refusal found on again would send the next tile to it first, to
            // fail again)
            if (!sabr && !aboutTheVideo(other) && !protectedOnly(other) && !serverError(other)) {
                botGone();
            }
            // (made for kids: refused to the guest's client, and the account's way failed too, its key or its sign-in:
            // the iOS client's, patiently as each way, fresh: not a guest's ask on its way, a preload's, which VISIONOS
            // refuses alike; not once the viewer has gone)
            if ((sabr ? other : e).iosLeft && stillWanted(asking, false)) {
                var told = id + ': refused to VISIONOS as unplayable, the account\'s streams did not come (' + refusal(sabr ? e : other) + ')';
                var ios = function (): Promise<Streams> { return streams(id, true, 'ios'); };
                return (asking ? patient(ios, function () { return asking(false, true); }, stuckFor(false)) : ios()).then(function (s) {
                    problem('info', 'streams', told + ': the iOS client\'s came');
                    return onlyBy(s);
                }, function (refused: NoStreams) {
                    problem('info', 'streams', told + ', nor the iOS client\'s (' + refusal(refused) + ')');
                    throw bothFailed(e, other, sabr);
                });
            }
            return bothWaysFailed(e, other, sabr);
        });
    });
}

/** Rejects with what both ways failing is told as (bothFailed). A guest refused the video until it signs in (an age
 * check, a private video) is only why the account's way is asked: with an account in use whose way failed by itself
 * (its player script, its sign-in, a request; not YouTube's word on the video), that failure leads, and the viewer is
 * not told to sign in where they are (issue #47). With nobody signed in, the guest's refusal does */
function bothWaysFailed(e: NoStreams, other: NoStreams, sabr: boolean): Promise<Streams> {
    var tv = sabr ? e : other;
    var guest = sabr ? other : e;
    if (guest.status !== 'LOGIN_REQUIRED' || !saidOfVideo(guest) && !botRefused(guest) || saidOfVideo(tv) || protectedOnly(tv)) {
        return Promise.reject(bothFailed(e, other, sabr));
    }
    return Promise.resolve().then(lastAccount).then(null, function () { return ''; }).then(function (account) {
        throw bothFailed(e, other, sabr, account ? tv : guest);
    });
}

/** What both ways failing is told as (e: the first way's failure, other: the second's; sabr: the first was the
 * account's; led: the one that leads, else leading's). Refused alike, as YouTube's player would be: the TV client's
 * reason, as that player shows it (with the guest's details of an ended live stream); else the leading refusal with both
 * reasons, and what a request failed by */
function bothFailed(e: NoStreams, other: NoStreams, sabr: boolean, led?: NoStreams): NoStreams {
    var tv = sabr ? e : other;
    var guest = sabr ? other : e;
    // (a stream not begun yet, as either way told it: its waiting screen)
    var upcoming = e.upcoming || other.upcoming;
    if (tv.asYouTube && guest.status === tv.status) {
        return { status: tv.status, reason: tv.reason, refused: true, ended: guest.ended, upcoming: upcoming } as NoStreams;
    }
    var by = [streamsFailure(e), streamsFailure(other)];
    var lead = led || leading(e, other);
    return { status: lead.status, first: lead.reason || '', reason: e.reason + (other.reason ? ' (' + (sabr ? 'as a guest' : 'SABR') + ': ' + other.reason + ')' : ''),
        failed: ['no answer', 'http', 'refused'].filter(function (one) { return by.indexOf(one) >= 0; })[0], upcoming: upcoming } as NoStreams;
}

/** s, or the other method's list (ask) where that has more for the device (fuller): asked once, not patiently, and
 * waited for FULLER_MS at most. The list in hand plays where the other does not come in that time, fails, or cannot
 * even be asked */
export function orFuller(s: Streams, ask: () => Promise<Streams>): Promise<Streams> {
    return new Promise<Streams>(function (resolve) {
        var timer = setTimeout(function () { resolve(s); }, FULLER_MS);
        var no = function (): void {
            clearTimeout(timer);
            resolve(s);
        };
        try {
            ask().then(function (o) {
                clearTimeout(timer);
                resolve(fuller(s, o));
            }, no);
        } catch (e) {
            no();
        }
    });
}

/** The highest format of s the device plays, whatever Settings keep (lines; 0 none) */
function top(s: Streams): number {
    return s.every.length ? reachOf(s.every[0]) : 0;
}

/** How long a start waits for the other method's list where the first is short (ms): the first plays if it does not
 * come (a kept one comes at once; one asked ahead, with the tile's streams, is kept by the time of OK) */
var FULLER_MS = 1500;

/** Whether s is short of what the video has for this device, and what it has is below the most Settings › Quality
 * play (Auto: 4K): the other method's list may have more that is played (shortOf before a start; a guest's video once
 * its picture moves: the player's fullerLater) */
export function shortList(s: Streams): boolean {
    return s.short && top(s) < (prefs().quality || AUTO_LINES);
}

/** Whether the other method's list is worth asking for before a start: s is short (shortList). A guest's short list
 * only while YouTube's player script is at hand (the signed-in method needs it: asked cold, while browsing or at a
 * start, it would fetch and start the script for a list that then comes too late; it is at hand on a TV that is not
 * small once the Sound panel or a guest's short list asked the signed-in streams, the player's soundAhead and
 * fullerLater, and from then on for as long as the app is in front, player-script.ts idles: a short list met after
 * that is asked the account's with its tile, one request each, and a start that had none asked ahead waits for it
 * FULLER_MS at most, about half a second on the 2017 TV with the script at hand) */
export function shortOf(s: Streams): boolean {
    return shortList(s) && (!!s.sabr || scriptAtHand());
}

/** s, or other (the other method's streams of the same video) where that has a higher format the device plays; a
 * copy-protected other only where the viewer chose its quality over the quicker start (Settings › Playback ›
 * Copy-protected videos: its start 4.5-7 s slower), whichever method came first, or where s has nothing the device
 * plays (a start that would fail) */
export function fuller(s: Streams, other: Streams): Streams {
    return top(other) > top(s) && (!other.drm || prefs().protectedBest || !top(s)) ? other : s;
}

/** A copy of s marked as playable by its method only (the kept one serves later plays, which try the first method
 * again) */
function onlyBy(s: Streams): Streams {
    var only = {} as Streams;
    for (var name in s) {
        (only as any)[name] = (s as any)[name];
    }
    only.only = true;
    return only;
}

/** A video's streams kept by this method at now: answered within KEEP_MS, or on their way for less than stuck */
function keptOf(id: string, sabr: boolean, now: number): typeof kept[0] | undefined {
    // (copy-protected streams kept while this device played them, and it no longer does (Android's own player given up
    // or turned off): asked anew, not handed to the web view's engine, which refuses the key system)
    return kept.filter(function (k) {
        return k.id === id && k.sabr === sabr && now - k.at < (k.got ? KEEP_MS : stuckFor(sabr)) && !(k.got && k.got.drm && !drmHere());
    })[0];
}

/** The settings that decide what is kept of a video's formats, as they are now: HDR (and on Android whether a player
 * that shows it is on: hdrHere), and YouTube's upscaled copies; the HDR kinds left alone for this run (hdrFailed); AV1
 * where it showed no picture (av1Out); and on Android the screen's ranges where they changed in this run
 * (screenChanges: streams held from before, the player's or a video's loaded ahead, are made again, else they kept HDR
 * formats for a screen that shows none now) */
function readUnder(): string {
    var p = prefs();
    return (p.hdr ? 'hdr' : '') + (hdrHere(p) ? '' : ' sdr') + (p.upscaled ? ' upscaled' : '') + failedHdr +
        (av1Out() ? ' -av1' : '') + (screenChanges ? ' screen' + screenChanges : '');
}

/** Whether HDR formats may play here as Settings are: everywhere but on Android, where only Android's own player shows
 * them (the web view's draws a video into the page, in SDR), so only where the app has it (its script named it on the
 * page: player/engine.ts nativeHook) and Settings › Android's video player has it on. A start that falls to the web
 * view's player all the same (Android's declines a video) takes none either: own-player.ts startable */
function hdrHere(p: { nativePlayer: boolean }): boolean {
    return typeof window === 'undefined' || !android() || !!nativeLayer() && p.nativePlayer;
}

/** The HDR kinds that did not start in this run of the app while the video then played in another kind (' -kind'
 * each; '' none): left alone until the app starts anew (chosen) */
var failedHdr = '';

/** A format of kind did not start (the player's fallback went on to another kind, which plays): where it is an HDR
 * kind, no video is started in it again in this run of the app. A device whose Media Source says yes to an HDR
 * format its decoder then does not show would otherwise pay the wait for the fallback (the player's
 * START_GIVE_UP_MS) at every video that has HDR; the next run tries once more. SDR kinds are left as they are: one
 * video's fault must not take a codec away for the rest of the run. */
export function hdrFailed(kind: string): void {
    if (hdrOf(kind) && failedHdr.indexOf(' -' + kind) < 0) {
        failedHdr += ' -' + kind;
    }
}

/** What the settings as they are keep of every (a video's formats the device plays): HDR formats where Settings want
 * HDR (left out, a video plays as it always did, in SDR), YouTube's upscaled copies where they want those (left out,
 * a video plays no higher than uploaded) */
function chosen(every: Format[]): Format[] {
    var p = prefs();
    var hdr = p.hdr && hdrHere(p);
    var out = av1Out();
    return hdr && p.upscaled && !failedHdr && !screenChanges && !out ? every : every.filter(function (f) {
        return (!hdrOf(f.mime) || hdr && notFailed(f) && stillShown(f)) && (p.upscaled || !f.upscaled) &&
            !(out && codecKind(f.mime) === CODECS.av1.kind);
    });
}

/** Whether the screen shows HDR format f's range now. Asked only on Android once its screen's ranges changed in this
 * run (screenChanges): every was made under the ranges before (another TV since, or its HDR switched off) */
function stillShown(f: Format): boolean {
    var shell = screenChanges ? android() : null;
    return !shell || screenShows(shell, hdrOf(f.mime));
}

/** Whether f's kind has not been left alone in this run (hdrFailed) */
function notFailed(f: Format): boolean {
    return !failedHdr || failedHdr.indexOf(' -' + kindOf(f.mime)) < 0;
}

/** s's videos as the settings now keep them: made again from every where they were made under other choices (each
 * account has its own; a switch in the player or in Settings), nothing asked. True if that changed them. Whoever
 * holds s sees it: the kept streams, the player's, a video loaded ahead (whose format may no longer be among them:
 * keeps) */
export function reread(s: Streams): boolean {
    var under = readUnder();
    if (s.under === under) {
        return false;
    }
    s.under = under;
    s.videos = chosen(s.every);
    s.hasHdr = playableHdr(s.every);
    return true;
}

/** Whether every has formats in HDR that may still play in this run: not of a kind left alone since it showed no
 * picture (hdrFailed), and not on Android while no player there shows them (hdrHere). The player offers its HDR switch
 * for them alone: after the fallback on the TV (2026-11-25, the failure made to happen) the switch stood at On over a
 * picture in SDR, and did nothing */
function playableHdr(every: Format[]): boolean {
    return hdrHere(prefs()) && every.some(function (f) { return !!hdrOf(f.mime) && notFailed(f) && stillShown(f); });
}

/** Whether f is among what the settings now keep of s's formats (a video loaded ahead in a format they no longer
 * keep is not taken up) */
export function keeps(s: Streams, f: Format): boolean {
    reread(s);
    return s.videos.indexOf(f) >= 0;
}

/** A video's streams as a start at `at` (s) would get them first, where they are at hand now (kept, answered: nothing
 * asked; null: not): a start reads from them what it is about to play before it stops what plays (the player's start) */
export function streamsNow(id: string, at: number): Streams | null {
    var now = Date.now();
    var had = keptOf(id, sabrFirstNow(firstBySabr(at), id), now);
    // (a guest's live stream where this TV's are refused: the account's kept for it, else none: asked at the start)
    if (had && had.got && refusedLive(had.got)) {
        had = keptOf(id, true, now);
    }
    if (!had || !had.got) {
        return null;
    }
    reread(had.got);
    return had.got;
}

/** How long a request by this method may be on its way before it counts as hung */
export function stuckFor(sabr: boolean): number {
    return sabr ? SABR_STUCK_MS : STUCK_MS;
}

function keep(id: string, sabr: boolean, asking: () => Promise<Streams>, fresh?: boolean, lookup?: boolean): Promise<Streams> {
    // (a TV test's answer in place of YouTube's, core/fake-net.ts: never kept)
    var faked = fakedStreams();
    if (faked) {
        return faked;
    }
    // (a video downloaded to the TV, whoever asks and whichever way: from there, nothing asked of YouTube)
    var saved = savedStreams(id);
    if (saved) {
        return Promise.resolve(saved);
    }
    var now = Date.now();
    var had = keptOf(id, sabr, now);
    // (fresh: past one on its way, not past streams that came)
    if (had && (had.got || !fresh)) {
        // (read under other settings: what these keep of its formats, with nothing asked)
        if (had.got) {
            reread(had.got);
        }
        // (a tile's length lookup on its way, taken by a start or a preload: its answer serves them, but where it left a
        // guest's iOS client unasked (a video made for kids, VISIONOS's refusal in hand) that client is asked, once the
        // lookup is out of the way)
        if (!had.got && had.lookup && !lookup) {
            return had.streams.then(null, function (e: NoStreams) {
                if (!e.lookup) {
                    throw e;
                }
                return keep(id, sabr, function () { return ask(id, false, true); });
            });
        }
        return had.streams;
    }
    var asked = asking();
    var entry: typeof kept[0] = { id: id, sabr: sabr, at: now, streams: asked, got: null, lookup: lookup };
    kept = kept.filter(function (k) { return !(k.id === id && k.sabr === sabr); }).concat([entry]).slice(-KEEP_COUNT);
    asked.then(function (s) {
        entry.at = Date.now();
        entry.got = s;
    }, function () {
        kept = kept.filter(function (k) { return k !== entry; });
    });
    return asked;
}

/** A viewer waiting for streams, asked before a request beyond the first (sabr: its method; again: a hanging request
 * asked again, else the other method's first): false once they are no longer wanted */
export type Asking = (sabr: boolean, again: boolean) => boolean;

/** Whether the method about to be asked (sabr) is still wanted before its first request: always where nobody waits
 * (asking: none, ahead of a start), else as the viewer's asking says */
function stillWanted(asking: Asking | undefined, sabr: boolean): boolean {
    return !asking || asking(sabr, false);
}

/** The streams waited for (patient): each one's way to ask anew for the line's return; and when the line last came
 * back (askAnew; ms, 0: never) */
var waiting: (() => void)[] = [];
var backAt = 0;

/** Whether the line came back within BACK_STUCK_MS */
function justBack(): boolean {
    var since = Date.now() - backAt;
    return since >= 0 && since < BACK_STUCK_MS;
}

/** The line answers again after a loss (the player says so, for the video it plays, id; the TV saying it is online
 * counts too): the streams still waited for (patient: the player's) are asked anew at once, their time for an answer
 * starting over, short at first (BACK_STUCK_MS). The video's requests on their way from before are let go, as the
 * browser may have put them on connections that hang on for their own time: no later caller shares one, and the
 * guest's are aborted (SABR's, made of several from YouTube's page, run out their time; so does a guest's on webOS
 * TV 2.x's engine); what they wait on is sent again by the return itself, first (player/own-player.ts lineBack:
 * api/youtube.ts answerAnew), or asked anew (the visitor id). Once per return (justBack) */
export function askAnew(id: string): void {
    if (justBack()) {
        return;
    }
    visiting = null;
    backAt = Date.now();
    kept = kept.filter(function (k) { return !!k.got || k.id !== id; });
    abortSent(ASKED + id);
    waiting.slice().forEach(function (anew) { anew(); });
}

/** A request let go for the line's return (askAnew): not a failure of its own */
function letGo(e: NoStreams): boolean {
    return e.status === 'HTTP' && e.reason === ABORTED;
}

/** ask(false)'s streams, asked again while none have come (ask(true): a new request, past the cache): wait (by
 * default STUCK_MS) later, then after twice as long each time, AGAIN times, and at once, with all of that anew, when
 * the line comes back (askAnew: right after one the first wait is BACK_STUCK_MS at most); again() first, false once
 * they are no longer wanted. The first streams that come are taken. A failure with an answer from YouTube (about the
 * video, a refusal, an odd reply) is the answer at once; so is a server's error (HTTP 5xx) with no other request on
 * its way (it came: no hang, and the caller's ladder asks again at its own pace); one with none waits for the requests
 * still on their way and those planned, and once none are left rejects with the last failure (not that of a request
 * let go). errorsWait: a server's error waits for the timer's next ask as a hang does (the handover: the picture
 * plays on meanwhile, and an answer then still hands over in place, where a failure would start it anew). */
export function patient(ask: (fresh: boolean) => Promise<Streams>, again: () => boolean, first?: number, errorsWait?: boolean): Promise<Streams> {
    return new Promise<Streams>(function (resolve, reject) {
        var open = 0;
        var done = false;
        var timer = 0;
        var stuck = first || STUCK_MS;
        var wait = justBack() ? Math.min(stuck, BACK_STUCK_MS) : stuck;
        var left = AGAIN;
        var last: NoStreams | null = null;
        var noMore = function (): void {
            clearTimeout(timer);
            timer = 0;
            waiting = waiting.filter(function (one) { return one !== back; });
        };
        var settle = function (): void {
            done = true;
            noMore();
        };
        // The next ask after wait (then twice as long), AGAIN of them
        var plan = function (): void {
            clearTimeout(timer);
            timer = left-- > 0 ? setTimeout(anew, wait) as unknown as number : 0;
            wait *= 2;
        };
        var anew = function (): void {
            if (done) {
                return;
            }
            // (the line down: no ask that cannot be answered; its return asks at once, back)
            if (lineDownNow() && open) {
                plan();
                return;
            }
            if (!again()) {
                // No longer wanted: settled by the requests on their way, at once if none
                noMore();
                if (!open) {
                    settle();
                    reject(last || { status: 'NO_REPLY', reason: 'no longer wanted' } as NoStreams);
                }
                return;
            }
            take(ask(true));
            plan();
        };
        // The line is back: asked anew now, the waits and their count from the start
        var back = function (): void {
            wait = Math.min(stuck, BACK_STUCK_MS);
            left = AGAIN;
            anew();
        };
        var take = function (asked: Promise<Streams>): void {
            open++;
            asked.then(function (s) {
                if (!done) {
                    settle();
                    resolve(s);
                }
            }, function (e: NoStreams) {
                open--;
                last = letGo(e) && last || e;
                // (a server's error came back: no hang to wait out on the timer, with none other on its way the
                // caller's ladder asks again, quickAgain then retryWait, till YOUTUBE_GIVE_UP_MS. On the TV, the big run
                // 2026-12-18 F3: a 503 at a renewal waited on 8, 16, 32 s, the next ask 18.6 s after YouTube was back)
                if (!done && (!unanswered(e) || !open && (!timer || !errorsWait && serverError(e)))) {
                    settle();
                    reject(last);
                }
            });
        };
        waiting.push(back);
        take(ask(false));
        plan();
    });
}

/** A failure with no answer from YouTube at all (the network down, a request timed out or let go, a server error):
 * worth asking again; any other is YouTube's answer (about the video, a refusal, an odd reply) */
export function unanswered(e: NoStreams): boolean {
    return noAnswer(e) || letGo(e) || e.status === 'HTTP' && /^(timeout|network error)$/.test(e.reason || '') || serverError(e);
}

/** A server's error (HTTP 5xx): no answer about the video, but one that came, not a hang (patient) */
function serverError(e: NoStreams): boolean {
    return e.status === 'HTTP' && /^HTTP 5\d\d$/.test(e.reason || '');
}

/** What a streams request's failure is, as the player's ladder names it (player/ladder.ts cause): 'no answer' (none
 * came at all: the network down, a request timed out), 'refused' (answered with HTTP 403: YouTube refusing this
 * player, where the line holds), 'http' (any other answer that is none about the video: an HTTP error, a server's
 * among them, or a reply that cannot be read), or '' (YouTube's answer about the video or this player: a refusal, a
 * method that cannot be had). Of both ways failing (playableStreams): what either's request failed by */
export function streamsFailure(e: NoStreams): string {
    var reason = e.reason || '';
    if (e.failed) {
        return e.failed;
    }
    if (noAnswer(e) || letGo(e) || e.status === 'HTTP' && /^(timeout|network error)/.test(reason)) {
        return 'no answer';
    }
    return e.status !== 'HTTP' ? '' : /^(HTTP|YouTube answered) 403\b/.test(reason) ? 'refused' : 'http';
}

/** A SABR /player request's playback context: the player script's signature timestamp, the device's playback (as
 * YouTube's TV player sends it), and a reload's token if any */
export function sabrPlayback(sts: number, reloadToken: string): { [name: string]: unknown } {
    var playback: { [name: string]: unknown } = { contentPlaybackContext: { html5Preference: 'HTML5_PREF_WANTS', signatureTimestamp: sts },
        devicePlaybackCapabilities: { supportsVp9Encoding: true, supportXhr: true } };
    if (reloadToken) {
        playback.reloadPlaybackContext = { reloadPlaybackParams: { token: reloadToken } };
    }
    return playback;
}

/** Drop cached streams so they are fetched again (their URLs expired) */
export function forgetStreams(id: string): void {
    kept = kept.filter(function (k) { return k.id !== id; });
}

/** Drop the cached guest's streams of video id (the account's stay: the player took them for it) */
export function forgetGuestStreams(id: string): void {
    kept = kept.filter(function (k) { return k.id !== id || k.sabr; });
}

/** Drop the cached streams of all videos but id (the line came back: the TV may have another address now, which
 * their URLs are refused for) */
export function forgetOtherStreams(id: string): void {
    kept = kept.filter(function (k) { return k.id === id; });
}

/** History's report URLs (a /player reply's playbackTracking) and the playback id that reply was asked with: the
 * reports name the same */
export interface Tracking {
    tracking: any;
    cpn: string;
}

/** Tracking of the last signed-in /player replies (the newest TRACKING_MAX videos': a preload asks for others), with
 * their video and token, so History reporting (api/stats.ts) needs no second request */
var tracked: (Tracking & { id: string; at: number; token: string })[] = [];

/** The Tracking of a recent signed-in /player reply for id with this token, usable once (null: none) */
export function takeTracking(id: string, token: string): Tracking | null {
    var t = tracked.filter(function (one) { return one.id === id; })[0];
    tracked = tracked.filter(function (one) { return one !== t; });
    return t && t.token === token && Date.now() - t.at < TRACKING_MS ? t : null;
}

/** When the page may be restarted again for YouTube asking (0: now): RESTART_AGAIN_MS after a restart, RESTART_IDLE_MS
 * after one that did not help (asked again at once: YouTube's answer stands for this TV a while). Meanwhile the
 * guest path plays. */
var restartAfter = 0;
var RESTART_AGAIN_MS = 30 * 60 * 1000;
var RESTART_IDLE_MS = 6 * 3600 * 1000;

/** Whether a refusal is YouTube asking its TV app to restart ("The YouTube app needs to restart"; its button reloads
 * the page) */
function asksRestart(playable: { errorScreen?: unknown }): boolean {
    return !!playable.errorScreen && /RELOAD_PAGE/.test(JSON.stringify(playable.errorScreen));
}

/** The signed-in player request as YouTube's TV app asks it on a Samsung TV (the device as yt-dlp's tv_samsung, the TV
 * app's version this TV's /tv page gives), inside an Onesie request (api/onesie.ts), whose inner headers carry that
 * TV's user agent. Since 2026-11-06 YouTube gives an LG TV's client (this app's user agent, which a request from the
 * page cannot change) another variant of its player script (tv-player-ias-tcl), whose signature timestamp it then
 * wants and whose n transform no solver finds yet (yt-dlp/ejs issue 77); a Samsung TV's is the classic one
 * (playerScript) */
var SIGNED_IN_AS: { [field: string]: string } = { deviceMake: 'Samsung', deviceModel: 'UKS9800', osName: 'Tizen', osVersion: '2.4.0',
    userAgent: 'Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1' };

/** A signed-in player request's reply (as text) and how it was asked */
interface SignedReply {
    text: string;
    /** The sign-in it went with (null: none) */
    sign: { token: string } | null;
    /** The client fields it was asked as (SIGNED_IN_AS), and this TV's own */
    as: { [field: string]: string };
    own: any;
    cpn: string;
    times: SignedTimes;
}

/** Where a signed-in player request's time went: when it was asked for (began, Date.now()), how long after that each
 * thing it needs was there (needs, ms: the script's timestamp, the client details, Onesie's key and server), and the
 * request's own steps (onesie.ts) */
interface SignedTimes extends AskTimes {
    began: number;
    needs: number[];
}

/** The player request as the signed-in TV client (SIGNED_IN_AS, by Onesie) for video id, with the player script's
 * signature timestamp (sts, asked beside the client details and Onesie's) and a reload's token ('' none): the one way
 * the app asks it, for playing (askSigned) and for History's report URLs (signedTracking). Rejects with SABR_SCRIPT if
 * what it needs is not there */
function signedPlayer(id: string, sts: Promise<number>, reloadToken: string): Promise<SignedReply> {
    var times: SignedTimes = { began: Date.now(), needs: [0, 0, 0], asked: 0, sent: 0, answered: 0, bytes: 0, plainMs: 0, textMs: 0 };
    var timed = function <T>(needed: Promise<T>, i: number): Promise<T> {
        return needed.then(function (v) {
            times.needs[i] = Date.now() - times.began;
            return v;
        });
    };
    return Promise.all<any>([timed(sts, 0), timed(tvClient(), 1), timed(prepareOnesie(), 2)]).then(function (ready) {
        var own = ready[1].context.client;
        // SIGNED_IN_AS with the TV app's version this TV's /tv page gives
        var as: { [field: string]: string } = { clientVersion: own.clientVersion || '' };
        for (var field in SIGNED_IN_AS) {
            as[field] = SIGNED_IN_AS[field];
        }
        var cpn = newCpn();
        return Promise.all<any>([freshSignIn(), innertubeViaText('player', {
            videoId: id,
            cpn: cpn,
            contentCheckOk: true,
            racyCheckOk: true,
            playbackContext: sabrPlayback(ready[0], reloadToken)
        }, onesie(as, times))]).then(function (got) {
            return { text: got[1], sign: got[0], as: as, own: own, cpn: cpn, times: times };
        });
    }, function (e: Error) {
        throw { status: 'SABR_SCRIPT', reason: e.message } as NoStreams;
    });
}

/** The player request as the signed-in TV client (signedPlayer), with the player script's signature timestamp (and a
 * reload's token, '' none): the formats, the SABR URL (n transformed by that script) and the client details SABR
 * requests send; History's report URLs are kept (takeTracking). Asked to restart, the page, its client details and the
 * script are made anew and it is asked once more (restartAfter; restarted: this is that ask) */
function askSigned(id: string, reloadToken: string, restarted?: boolean): Promise<Streams> {
    var since = Date.now();
    var asked = playerScript();
    return signedPlayer(id, asked.then(function (script) { return script.sts; }), reloadToken).then(function (signed) {
        // (in: the timestamp came from it)
        return asked.then(function (script) {
            var own = signed.own;
            var as = signed.as;
            var textAt = Date.now();
            var reply = JSON.parse(signed.text) || {};
            var parsedAt = Date.now();
            var playable = reply.playabilityStatus || {};
            if (playable.status !== 'OK' && asksRestart(playable)) {
                if (Date.now() >= restartAfter) {
                    restartAfter = Date.now() + RESTART_AGAIN_MS;
                    problem('warn', 'streams', 'YouTube asked its TV app to restart: its page is made anew and the streams asked again');
                    restartPage();
                    forgetScript();
                    forgetOnesie();
                    return askSigned(id, reloadToken, true);
                }
                if (restarted) {
                    restartAfter = Date.now() + RESTART_IDLE_MS;
                }
            }
            if (playable.status !== 'OK') {
                // (the line under the reason that YouTube's player shows too)
                var message = playable.errorScreen && playable.errorScreen.playerErrorMessageRenderer;
                var reason = playable.reason || '';
                var under = message ? text(message.subreason) : '';
                var failed = { status: playable.status || 'NO_REPLY', reason: under && under !== reason ? (reason ? reason + (/[.!?]$/.test(reason) ? ' ' : '. ') : '') + under : reason,
                    upcoming: upcomingOf(playable, reply.videoDetails) } as NoStreams;
                var alike = !!message && !message.proceedButton && !botCheck(playable);
                // (told to sign in, and the request went without a sign-in)
                var unsigned = !signed.sign && failed.status === 'LOGIN_REQUIRED' && !botCheck(playable);
                if (!alike && !unsigned) {
                    throw failed;
                }
                // Not signed in: as YouTube's player only if there is no account (else its token may just have failed)
                return (signed.sign ? Promise.resolve('') : lastAccount()).then(function (key) {
                    // (an account in use whose token could not be renewed: a guest's refusal, no word on what the
                    // account may see)
                    if (key && unsigned) {
                        throw { status: 'NO_SIGN_IN', reason: 'the account\'s sign-in could not be renewed' } as NoStreams;
                    }
                    failed.asYouTube = alike && !key;
                    throw failed;
                });
            }
            if (signed.sign && reply.playbackTracking) {
                tracked = [{ id: id, at: Date.now(), token: signed.sign.token, tracking: reply.playbackTracking, cpn: signed.cpn }]
                    .concat(tracked.filter(function (one) { return one.id !== id; })).slice(0, TRACKING_MAX);
            }
            var url = reply.streamingData && reply.streamingData.serverAbrStreamingUrl;
            if (url) {
                addressSeen(url);
            }
            // (before SABR's own parts are looked for: said as what it is, not as a list with nothing for this TV in it,
            // "no stream for this TV" with no other way asked)
            if (protectedAlone(reply)) {
                // (played through the device's own keys where it has them, else YouTube's player is offered, as before;
                // a live stream too: drm-engine.ts plays videos alone)
                if (!drmHere() || !ownAddresses(reply) || reply.videoDetails && reply.videoDetails.isLive) {
                    throw { status: 'PROTECTED', reason: 'YouTube sent the account copy-protected formats only' } as NoStreams;
                }
                return protectedStreams(id, reply, script, as.clientVersion || own.clientVersion || '');
            }
            var config = reply.playerConfig && reply.playerConfig.mediaCommonConfig && reply.playerConfig.mediaCommonConfig.mediaUstreamerRequestConfig &&
                reply.playerConfig.mediaCommonConfig.mediaUstreamerRequestConfig.videoPlaybackUstreamerConfig;
            if (!url || !config) {
                throw { status: 'NO_SABR', reason: 'no SABR stream' } as NoStreams;
            }
            return withN(url, script, {}).then(function (transformed: string) {
                url = transformed;
                var nAt = Date.now();
                var s = streamsOf(reply, true);
                // (where the request's time went, step by step: what a start by the account waits for before its first
                // media request. The steps from "decrypted" on keep the page's thread)
                var t = signed.times;
                s.asked = 'script ' + t.needs[0] + ', client ' + t.needs[1] + ', key ' + t.needs[2] + ' ms, at Onesie after ' + (t.asked - t.began) + ', sent after ' + (t.sent - t.began) +
                    ', answered in ' + (t.answered - t.sent) + ' ms (' + Math.round(t.bytes / 1024) + ' KB), decrypted ' + t.plainMs + ', text ' + t.textMs +
                    ', parsed ' + (parsedAt - textAt) + ', n ' + (nAt - parsedAt) + ', read ' + (Date.now() - nAt) + ' ms';
                // (a live stream this device plays nothing of as one, no picture or no sound: the guest's way is asked)
                if (reply.videoDetails && reply.videoDetails.isLive && (!s.live || !s.videos.length || !s.audios.length)) {
                    throw { status: 'NO_SABR', reason: 'no SABR stream' } as NoStreams;
                }
                s.sabr = {
                    url: url,
                    config: config,
                    client: { version: as.clientVersion, osName: as.osName, osVersion: as.osVersion, make: as.deviceMake, model: as.deviceModel, hl: own.hl || 'en' }
                };
                return s;
            }, function (e: Error) {
                // The transform may still be starting, or fail now: SABR is then unavailable
                throw { status: 'SABR_SCRIPT', reason: e.message } as NoStreams;
            });
        });
    }).then(null, function (e: NoStreams | Error) {
        var failure = noStreams(e);
        // (once: an ask made again after a restart of YouTube's page ends here too, and is told by the one before
        // it; nor a request's own failure, told where it was sent: api/youtube.ts failedFor; nor no answer to an ask
        // from before the line's return, overtaken by the return's own, askAnew)
        if (!restarted && !wasTold(e) && !(noAnswer(failure) && since < backAt)) {
            problem('info', 'streams', id + ': the account\'s streams did not come: ' + refusal(failure), rawOf(failure));
        }
        throw failure;
    });
}

/** History's report URLs for video id (api/stats.ts; null: none came): the signed-in player request (signedPlayer), its
 * playbackTracking alone read from the reply. As this TV's own client, YouTube refuses it without the LG variant's
 * signature timestamp ("The page needs to be reloaded"); the classic one comes without running the script (playerSts) */
export function signedTracking(id: string): Promise<Tracking | null> {
    return signedPlayer(id, playerSts(), '').then(function (signed) {
        var tracking = objectAt(signed.text, '"playbackTracking":');
        return tracking ? { tracking: tracking, cpn: signed.cpn } : null;
    });
}

/** A playability status saying the client looks like a bot (not about the video) */
function botCheck(playable: any): boolean {
    return /bot/i.test(playable.reason || '');
}

/** Whether e is YouTube's bot check ("Sign in to confirm you're not a bot"): a refusal of the guest path itself, for
 * every video alike while it lasts (seen 2026-11-27 for every signed-out client from one home's address, after two
 * days of test starts) */
export function botRefused(e: NoStreams): boolean {
    return e.status === 'LOGIN_REQUIRED' && botCheck(e);
}

/** A refusal in words, for the Error log: YouTube's status and its own sentence (the first way's, where two failed) */
export function refusal(e: NoStreams): string {
    var said = e.first || e.reason;
    return e.status + (said ? ' "' + said + '"' : '');
}

/** A failure as NoStreams: an HTTP or other error gets status HTTP and its message */
function noStreams(e: NoStreams | { message: string }): NoStreams {
    return (e as NoStreams).reason !== undefined ? e as NoStreams : { status: 'HTTP', reason: (e as { message: string }).message };
}

/** The guest's /player request for a video, its texts in language hl (CLIENT's: English, as its reasons are read here),
 * as VISIONOS (or as the iOS client: ios) */
function askPlayer(id: string, visitorId: string, hl: string, ios?: boolean): Promise<any> {
    // (a TV test's reply in place of YouTube's, its bot check's refusal: core/fake-net.ts)
    var faked = fakedPlayer();
    if (faked) {
        return faked;
    }
    var as: { [name: string]: unknown } = ios ? IOS : CLIENT;
    var client: { [name: string]: unknown } = { visitorData: visitorId };
    for (var name in as) {
        client[name] = as[name];
    }
    client.hl = hl;
    if (prefs().country) {
        client.gl = prefs().country;
    }
    return postYouTubeJson<any>(PLAYER, {
        context: { client: client },
        videoId: id,
        playbackContext: { contentPlaybackContext: { html5Preference: 'HTML5_PREF_WANTS' } },
        contentCheckOk: true,
        racyCheckOk: true
    }, { 'X-YouTube-Client-Name': ios ? IOS_NAME : CLIENT_NAME, 'X-YouTube-Client-Version': String(as.clientVersion), 'X-Goog-Visitor-Id': visitorId }, ASKED + id);
}

/** Fetch a video's streams as VISIONOS, or as the iOS client (ios) (again: retry with a new visitor id after a bot
 * check). One VISIONOS refuses as unplayable (made for kids): a guest's from the iOS client at once; with an account
 * signed in its way first, and for a tile's length (lookup) nothing more (iosLeft) */
function ask(id: string, again: boolean, ios?: boolean, lookup?: boolean): Promise<Streams> {
    var began = Date.now();
    var sent = 0;
    return visitor(again).then(function (visitorId) {
        sent = Date.now();
        return askPlayer(id, visitorId, CLIENT.hl, ios);
    }).then(function (reply) {
        var answered = Date.now();
        var playable = reply && reply.playabilityStatus || {};
        if (playable.status === 'OK') {
            guestCame++;
            botBy('came');
            var got = streamsOf(reply);
            // (as the account's way tells its steps, askSigned)
            got.asked = 'sent after ' + (sent - began) + ' ms (visitor), answered and parsed in ' + (answered - sent) + ', read ' + (Date.now() - answered) + ' ms';
            if (ios) {
                got.ios = true;
                iosLearned(id, true);
            }
            return got;
        }
        // A bot check (not an age check, private video etc.): retry with a new visitor id
        if (!again && botRefused(playable)) {
            return ask(id, true, ios, lookup);
        }
        // (a check that is known, found on again: its next wait begins here, whoever asked, a tile's rest or a tile's
        // length too: what is asked after it goes by SABR, the tile's preview that met it too (firstStreams), not
        // each to this refusal until a start comes. A first refusal is learned only where SABR then plays
        // (learnMethod, startedAhead): a stray one met at a tile teaches nothing, PASSES)
        if (botRefused(playable) && knownOf(bot)) {
            botRefusedNow();
        }
        var details = reply && reply.videoDetails || {};
        var failure = { status: playable.status || 'NO_REPLY', reason: playable.reason || '', length: +details.lengthSeconds || undefined,
            ended: details.isLiveContent && !details.isLive && !details.isUpcoming && details.title && details.channelId ? { id: id, title: details.title, channel: details.author || '', channelId: details.channelId } : undefined,
            upcoming: upcomingOf(playable, details) } as NoStreams;
        if (ios) {
            iosLearned(id, false);
        }
        // (not where its reason is the video's own, an age check, members only, paid: no client gets past it; a country's
        // is asked of each client before it is told, issue #67)
        if (ios || playable.status !== 'UNPLAYABLE' || botCheck(playable) || aboutTheVideo(failure) && !/\bcountry\b/i.test(failure.reason) || onlyYouTubePlays(failure)) {
            throw failure;
        }
        // (no page, no account read: as a guest's)
        return Promise.resolve().then(lastAccount).then(null, function () { return ''; }).then(function (account) {
            if (account || lookup) {
                failure.iosLeft = true;
                failure.lookup = !account || undefined;
                throw failure;
            }
            return ask(id, false, true).then(null, function (e: NoStreams) {
                problem('info', 'streams', id + ': refused to VISIONOS as unplayable (' + refusal(failure) + '), to the iOS client too (' + refusal(e) + ')');
                throw failure;
            });
        });
    }, function (e: HttpError | NoStreams) {
        throw noStreams(e);
    });
}

/** Tests on a TV: a live stream is taken for one that has ended (played from its window's start to the head it has
 * then), so that way of playing can be tried while no stream has just ended */
var liveAsOver = false;
export function takeLiveAsOver(on: boolean): void {
    liveAsOver = on;
}

/** Told every /player reply's formats as they come, before any is left out (debug.ts formats: all that YouTube offers
 * for a video; null, as ever outside a check: nobody looks) */
var rawSeen: ((formats: any[]) => void) | null = null;
export function onRawFormats(seen: ((formats: any[]) => void) | null): void {
    rawSeen = seen;
}

/** What the own player can play from a /player reply (sabr: formats come via SABR, not URLs) */
export function streamsOf(reply: any, sabr?: boolean, only?: (f: any) => boolean): Streams {
    var details = reply.videoDetails || {};
    var formats: any[] = reply.streamingData && reply.streamingData.adaptiveFormats || [];
    if (rawSeen) {
        rawSeen(formats);
    }
    // A live stream's formats are numbered segments (no index). So are those of a stream that has just ended, until
    // YouTube has made a video of it: no format of it has an index yet (over). Only of a stream: an upload whose
    // formats come without an index is no stream that ended, and the live engine has no head to find in it. By SABR
    // a stream that is live plays so too (player/live-sabr.ts); one that has ended is the guest's alone (not seen by
    // SABR yet)
    var numbered = sabr && !details.isLive ? [] : formats.filter(function (f) { return f.targetDurationSec; });
    var over = !sabr && !details.isLive && !!details.isLiveContent && !formats.some(function (f) { return f.indexRange; });
    var live = details.isLive || over ? numbered[0] || null : null;
    // (a live stream with no numbered formats, its HLS manifest alone: one stand-in format of each kind for it)
    var hls = details.isLive && !live && reply.streamingData && reply.streamingData.hlsManifestUrl || '';
    if (hls) {
        formats = [{ itag: 0, url: hls, mimeType: 'video/mp4; codecs="avc1.4d401f"', width: 1280, height: 720, qualityLabel: '720p', fps: 30, targetDurationSec: 5 },
            { itag: 0, url: hls, mimeType: 'audio/mp4; codecs="mp4a.40.2"', audioChannels: 2, targetDurationSec: 5 }];
        live = formats[0];
    }
    var playable = formats.filter(only || function (f) {
        // (a WebM video needs its length: its last segment ends there; a live stream's segments are numbered, SABR's
        // come whole)
        return (f.url || sabr) && (live ? f.targetDurationSec : f.initRange && f.indexRange && (sabr || !/webm/.test(f.mimeType || '') || +f.contentLength > 0)) &&
            /^((video|audio)\/mp4;|video\/webm; codecs="vp0?9[".]|audio\/webm; codecs="opus")/.test(f.mimeType || '') &&
            // (an HDR format in a range the app can name; the device is asked about it with its range: supported.
            // Whether Settings want HDR, and YouTube's upscaled copies, is decided over what is kept here: chosen)
            eotfOf(f) !== ODD_RANGE && shown(f) && supported(f);
    });
    // VP9 before AV1 before H.264 at the same height and frame rate: VP9 goes up to 4K, so most videos use one codec
    // and the TV's pipeline can be reused for the next video (a codec change tears it down: player/pipeline.ts); AV1
    // (where the TV plays it) saves bandwidth over H.264, and may be all there is at 8K
    var every = playable.filter(function (f) { return /^video\/(mp4; codecs="(avc1|av01)|webm)/.test(f.mimeType); }).map(formatOf);
    var rank = function (f: Format): number { return /webm/.test(f.mime) ? 2 : /av01/.test(f.mime) ? 1 : 0; };
    // (HDR before SDR at the same height and frame rate: where Settings want HDR and the device plays it, a video that
    // has it starts in it; the steps after that stay in the start's range: a kind of its own, kindOf)
    var hdr = function (f: Format): number { return hdrOf(f.mime) ? 1 : 0; };
    every.sort(function (a, b) { return b.height - a.height || b.fps - a.fps || hdr(b) - hdr(a) || rank(b) - rank(a) || b.bitrate - a.bitrate; });
    // (whether the video has a size above all this list has for the device, which the device plays in some codec:
    // Streams.short. Asked only for sizes above the list's own top: none for a list that is whole. A size the
    // device plays in no codec is not missing: no other list has it either, and a TV with a Full HD decoder would
    // ask twice for every 4K video; a codec the device plays only up to a lower size counts as lacking above it: a
    // device with AV1 up to 1080p and VP9 up to 4K is short of a 4K video whose list has 4K in AV1 alone)
    var has = every.length ? reachOf(every[0]) : 0;
    var short = !live && has > 0 && formats.some(function (f) {
        return reach(labelLines(f), f.width || 0, f.height || 0) > has && /^video\//.test(f.mimeType || '') && shown(f) && sizePlays(f);
    });
    // Every sound the device plays: stereo AAC and Opus, and with SABR the surround ones (Dolby Digital 5.1 and Plus,
    // 5.1 AAC, Eclipsa), which YouTube offers for some videos, to the signed-in TV client only (a surround start's
    // audio cut is handled in the SABR engine: containers.ts wholeFrames)
    var audios = audioTracks(playable.filter(function (f) {
        var sound = soundOf(f.mimeType, +f.audioChannels || 2);
        return !!sound && (sabr || stereoSound(sound));
    }));
    var tracklist = reply.captions && reply.captions.playerCaptionsTracklistRenderer || {};
    var paid = reply.paidContentOverlay && reply.paidContentOverlay.paidContentOverlayRenderer;
    var s: Streams = {
        title: details.title || '',
        channel: details.author || '',
        channelId: details.channelId || '',
        description: details.shortDescription || '',
        videos: chosen(every),
        every: every,
        audios: audios,
        captions: captionsOf(tracklist),
        translations: translationsOf(tracklist),
        sabr: null,
        under: readUnder(),
        short: short,
        // (what the video has of each among the formats the device plays, whatever Settings keep: the player's switches)
        hasHdr: playableHdr(every),
        hasUpscaled: every.some(function (f) { return !!f.upscaled; }),
        storyboard: storyboardOf(reply.storyboards),
        music: musicTypeOf(details) || (sabr ? '' : undefined),
        live: live ? { segment: +live.targetDurationSec, dvr: +live.maxDvrDurationSec || 0 } : null
    };
    // (one that has ended reaches back over all of it where YouTube names no window)
    if (hls) {
        s.hls = hls;
    }
    if (s.live && (over || liveAsOver)) {
        s.live.over = true;
        s.live.dvr = s.live.dvr || +details.lengthSeconds || 0;
    }
    // (its words ours in another app language: the player is asked in English)
    var said = paid && text(paid.text);
    if (said) {
        s.paid = { text: inEnglish() ? said : tr('Includes paid promotion'), ms: +paid.durationMs || 10000 };
    }
    return s;
}

/** The sounds YouTube has a video's audio in, as Settings › Audio codec lists them: stereo AAC and Opus, 5.1 AAC,
 * Dolby Digital 5.1 and Dolby Digital Plus 5.1, Eclipsa Audio 5.1 (IAMF) */
export var SOUNDS = ['aac', 'opus', 'aac51', 'ac3', 'eac3', 'iamf'];
/** The stereo ones among SOUNDS, AAC before Opus: what every client gets (the others only signed in) and what YouTube
 * boosts (Voice boost) */
var STEREO = ['aac', 'opus'];

/** Whether sound (one of SOUNDS) is a stereo one (STEREO) */
export function stereoSound(sound: string): boolean {
    return STEREO.indexOf(sound) >= 0;
}
var SOUND_NAMES: { [sound: string]: string } = { aac: 'AAC', opus: 'Opus', aac51: 'AAC 5.1', ac3: 'Dolby Digital 5.1', eac3: 'Dolby Digital Plus 5.1', iamf: 'Eclipsa Audio 5.1' };
/** A format of each sound, as YouTube names its (the device is asked about these: soundPlays) */
var SOUND_SAMPLES: { [sound: string]: string } = {
    aac: 'audio/mp4; codecs="mp4a.40.2"', opus: 'audio/webm; codecs="opus"', aac51: 'audio/mp4; codecs="mp4a.40.2"',
    ac3: 'audio/mp4; codecs="ac-3"', eac3: 'audio/mp4; codecs="ec-3"', iamf: 'audio/mp4; codecs="iamf.001.001.Opus"'
};

/** The sound of an audio format (one of SOUNDS; '' none the player takes: Opus with more than two channels, or a codec
 * not known here) */
export function soundOf(mime: string, channels: number): string {
    var codec = (/^audio\/(?:mp4|webm); codecs="([a-z0-9-]+)/.exec(mime) || [])[1] || '';
    var wide = channels > 2;
    return codec === 'mp4a' ? (wide ? 'aac51' : 'aac') : codec === 'opus' ? (wide ? '' : 'opus') : codec === 'ac-3' ? 'ac3' : codec === 'ec-3' ? 'eac3' :
        codec === 'iamf' ? 'iamf' : '';
}

/** A sound as viewers name it ("AAC", "Dolby Digital 5.1"; '' one not known) */
export function soundName(sound: string): string {
    return SOUND_NAMES[sound] || '';
}

/** Whether this device plays the sound, asked as its formats are (supported): Settings say so on one it does not play
 * (chosen all the same, videos play as with Auto: audioOf) */
export function soundPlays(sound: string): boolean {
    var mime = SOUND_SAMPLES[sound];
    return !!mime && supported({ mimeType: mime });
}

/** Whether Settings ask for sound only signed-in streams have: Voice boost, or a surround codec the device plays */
export function soundSignedIn(): boolean {
    var sound: string = prefs().sound;
    return prefs().voiceBoost || sound !== 'auto' && !stereoSound(sound) && soundPlays(sound);
}

/** Whether a start asks for a video's streams signed in first (by SABR): Settings › Streams by SABR, or sound only
 * those streams have */
export function signedInFirst(): boolean {
    return prefs().sabr || soundSignedIn();
}

/** The same for a start at `at` (s): also where the guest's media is refused there (pastGuestCut), as playableStreams
 * takes it */
function firstBySabr(at?: number): boolean {
    return signedInFirst() || pastGuestCut(at);
}

/** The sounds the decoder would not take in this run of the app (soundFailed): not played again */
var failed: { [sound: string]: boolean } = {};

/** The sound a track plays in: kept's where given and the track has it (a sound a handover kept: own-player.ts
 * soundKept); else the one Settings › Audio codec chose where the track has it; else Auto's: Dolby Digital 5.1 where
 * it has it (as YouTube's TV app takes it first), else stereo AAC, else what there is. None that failed in this run
 * while another is left */
function played(track: AudioTrack, kept?: string): SoundFormats {
    var want: string = prefs().sound;
    var order = (kept ? [kept] : []).concat(want === 'auto' ? [] : [want], ['ac3', 'aac'], SOUNDS);
    var first: SoundFormats | null = null;
    for (var i = 0; i < order.length; i++) {
        var has = track.sounds[order[i]];
        if (has && !failed[order[i]]) {
            return has;
        }
        first = first || has || null;
    }
    return first || { format: track.format, stable: track.stable, boost: null };
}

/** A track's Voice boost copy (null: none): in the sound it plays in where that has one, else its stereo one's (AAC
 * before Opus; YouTube boosts a video's own stereo audio only) */
function boostOf(track: AudioTrack, kept?: string): Format | null {
    var own = played(track, kept).boost;
    if (own) {
        return own;
    }
    for (var i = 0; i < STEREO.length; i++) {
        var stereo = track.sounds[STEREO[i]];
        if (stereo && stereo.boost && !failed[STEREO[i]]) {
            return stereo.boost;
        }
    }
    return null;
}

/** The track's format that is f's very copy (the same itag, xtags and type: the plain sound, its stable-volume copy
 * and its Voice boost copy may share an itag), from another set of streams (a handover in place: own-player.ts
 * handOverTo; so not by engine.ts sameFormat: a guest's and the account's answers need not agree on a format's
 * date); null: none */
export function copyIn(track: AudioTrack, f: Format): Format | null {
    for (var sound in track.sounds) {
        var has = track.sounds[sound];
        var all = [has.format, has.stable, has.boost];
        for (var i = 0; i < all.length; i++) {
            var c = all[i];
            if (c && c.itag === f.itag && c.xtags === f.xtags && c.mime === f.mime) {
                return c;
            }
        }
    }
    return null;
}

/** A track's format to play: its Voice boost copy if on and it has one (before the codec chosen: surround has none);
 * else in the sound it plays in (played; kept: a sound a handover kept, before Settings'), the stable-volume copy if on
 * and there is one (YouTube has each as a copy of its own, none with both) */
export function audioOf(track: AudioTrack, kept?: string): Format {
    // Played at another pace: stereo AAC, the one sound Web Audio decodes on this TV (player/sound.ts), its Voice boost
    // or stable-volume copy as Settings say
    var aac = pace() !== 1 ? track.sounds.aac : null;
    if (aac) {
        return prefs().voiceBoost && aac.boost || prefs().stableVolume && aac.stable || aac.format;
    }
    var boost = prefs().voiceBoost ? boostOf(track, kept) : null;
    if (boost) {
        return boost;
    }
    var sound = played(track, kept);
    return prefs().stableVolume && sound.stable ? sound.stable : sound.format;
}

/** Whether a track has a stable-volume copy in the sound it plays in (none in surround; kept: as audioOf) */
export function stableFor(track: AudioTrack, kept?: string): boolean {
    return !!played(track, kept).stable;
}

/** Whether a track has a Voice boost copy (YouTube sends them signed in only, of the video's own stereo audio; kept:
 * as audioOf) */
export function boostFor(track: AudioTrack, kept?: string): boolean {
    return !!boostOf(track, kept);
}

/** The decoder would not take a track's format playing: its sound is not played again in this run of the app. False
 * where that leaves the track nothing else to play (stereo AAC, or all it has failed) */
export function soundFailed(track: AudioTrack, playing: Format): boolean {
    var sound = soundOf(playing.mime, playing.channels || 2);
    if (!sound || sound === 'aac') {
        return false;
    }
    failed[sound] = true;
    var next = audioOf(track);
    return next !== playing && !failed[soundOf(next.mime, next.channels || 2)];
}

/** Per audio track its formats by sound (soundOf), in each the best bitrate (itag 140 over 139), the best
 * stable-volume one (isDrc; none in surround: as YouTube's "Unavailable with surround sound") and the best Voice boost
 * one (xtags vb); format, stable and stereo as Auto plays them (Dolby Digital over AAC); the original first, then dubs
 * by name */
function audioTracks(formats: any[]): AudioTrack[] {
    var tracks: { [id: string]: AudioTrack } = {};
    var ids: string[] = [];
    formats.forEach(function (f) {
        var about = f.audioTrack || {};
        var id = about.id || '';
        var track = tracks[id];
        if (!track) {
            ids.push(id);
            // (in another app language named by the language its id begins with: "fr.3"; its kind from its tags)
            var said = about.displayName || '';
            var name = said && ours(said, id.split('.')[0]);
            var kind = name !== said ? xtag(f.xtags, 'acont') : '';
            name = kind === 'dubbed-auto' ? tr('{1} (auto-dubbed)', name) : kind === 'descriptive' ? tr('{1} (audio description)', name) : name;
            track = tracks[id] = { id: id, name: name || tr('Original'), original: !f.audioTrack || !!about.audioIsDefault, format: null as unknown as Format, stable: null, sounds: {} };
        }
        var format = formatOf(f);
        var sound = soundOf(format.mime, format.channels || 2);
        format.boost = !f.isDrc && !!xtag(format.xtags, 'vb');
        // (a copy alone is no sound to play: the sound is kept once its plain one came)
        var has = track.sounds[sound] || (track.sounds[sound] = { format: null as unknown as Format, stable: null, boost: null });
        var slot: 'stable' | 'boost' | 'format' = f.isDrc ? 'stable' : format.boost ? 'boost' : 'format';
        var had = has[slot];
        if (!had || format.bitrate > had.bitrate) {
            has[slot] = format;
        }
    });
    var list = ids.map(function (id) { return tracks[id]; }).filter(function (t) {
        for (var sound in t.sounds) {
            if (!t.sounds[sound].format) {
                delete t.sounds[sound];
            }
        }
        var aac = t.sounds.aac;
        var auto = t.sounds.ac3 || aac || t.sounds[SOUNDS.filter(function (sound) { return !!t.sounds[sound]; })[0]];
        if (auto) {
            t.format = auto.format;
            t.stable = auto.stable;
            t.stereo = aac && auto !== aac ? aac.format : null;
        }
        return !!auto;
    });
    list.sort(function (a, b) {
        return (b.original ? 1 : 0) - (a.original ? 1 : 0) || (inEnglish() ? 0 : languageOrder(a.id.split('.')[0]) - languageOrder(b.id.split('.')[0])) ||
            (a.name < b.name ? -1 : a.name > b.name ? 1 : 0);
    });
    // With dubs, mark the original (YouTube's English name may say so already; ours, when it gave none, does)
    list.forEach(function (t) {
        if (t.original && list.length > 1 && t.name !== tr('Original') && !/original/i.test(t.name)) {
            t.name = tr('{1} (original)', t.name);
        }
    });
    return list;
}

/** The audio track a start plays (Settings › Audio language): the video's own (the first: audioTracks puts it there),
 * or the dub in the language chosen where the video has one: in that very code first ("pt-PT" before "pt-BR",
 * "zh-Hant" before "zh-CN"), else in a variant of it ("pt" takes "pt-BR"); in each, one made by people before one
 * YouTube made, never an audio description; its own where none is (its own in that language: itself). Old and new codes
 * of a language are one (sameCode: "iw" from the subtitles' list takes a "he" track). Picked from the list there is:
 * nothing asked, and for its own (the default) nothing looked through */
export function startTrack(audios: AudioTrack[]): AudioTrack {
    var want = prefs().audioLanguage;
    var own = audios[0];
    if (!want || audios.length < 2) {
        return own;
    }
    var full = sameCode(want);
    var code = base(full);
    // (the best so far: 0 that code by people, 1 by YouTube, 2 a variant by people, 3 by YouTube)
    var best: AudioTrack | null = null;
    var rank = 4;
    for (var i = 0; i < audios.length; i++) {
        var t = audios[i];
        var language = sameCode(t.id.split('.')[0]);
        if (base(language) === code) {
            // (its kind read only for a track in the language: YouTube's tags, acont)
            var kind = t.original ? '' : xtag(t.format.xtags, 'acont');
            if (kind !== 'descriptive') {
                var r = (language === full ? 0 : 2) + (kind === 'dubbed-auto' ? 1 : 0);
                if (!r) {
                    return t;
                }
                if (r < rank) {
                    best = t;
                    rank = r;
                }
            }
        }
    }
    return best || own;
}

/** Languages' old codes by their new ones, and Norwegian's and Filipino's two (the subtitles' list has "iw", "in", "no"
 * and "fil"; a track may have the other) */
var OLD_CODES: { [code: string]: string } = { he: 'iw', id: 'in', yi: 'ji', nb: 'no', tl: 'fil' };

/** A language code with its base in one form of those two may have (OLD_CODES): "he-IL" as "iw-IL" */
function sameCode(language: string): string {
    var b = base(language);
    var old = OLD_CODES.hasOwnProperty(b) ? OLD_CODES[b] : '';
    return old ? old + language.slice(b.length) : language;
}

/** Media Source's answers by codec, range, height and frame rate (asked once each: a video with dubs has ~100 formats
 * of a few kinds) */
var SUPPORTED: { [key: string]: boolean } = {};

/** A frame rate an Android device's decoders leave untold for a size they take (a VP9 decoder naming 3840x2160 at 30
 * and saying nothing of 60, as Android's emulator's): it is tried as a video plays it (player/rate-trial.ts rateStep),
 * its frames counted, and kept here by rateKey: 1 played without dropping frames; -1 dropped them in one run (offered
 * no more in that run, tried again in the next: a trial's five seconds may meet the box busy); 0 dropped them in two
 * runs (offered no more). The device's (its decoders', the same for every profile on it) */
var RATES_KEY = 'youtube.rates';
var rates: { [key: string]: number } | null = null;
/** The formats tried in this run whose frames dropped, by rateKey */
var droppedNow: { [key: string]: boolean } = {};
/** A format as its frame rate is tried */
type RateFormat = { mime: string; width: number; height: number; fps: number };
/** Whether the decoders name a format's size and rate, by rateKey (asked once each) */
var NAMED: { [key: string]: boolean } = {};
/** rateDoubt: named, or played here; untold and not tried yet; untold and tried here with frames dropped */
export var RATE_SURE = 0;
export var RATE_UNTRIED = 1;
export var RATE_DROPS = 2;

/** A format's codec, size and frame rate as its trial is kept ('vp9 3840x2160@60') */
function rateKey(f: RateFormat): string {
    return ((/codecs="([^".]+)/.exec(f.mime) || [])[1] || '') + ' ' + f.width + 'x' + f.height + '@' + Math.floor(f.fps);
}

/** The rates tried on this device (RATES_KEY), read once */
function triedRates(): { [key: string]: number } {
    return rates || (rates = load<{ [key: string]: number }>(RATES_KEY) || {});
}

/** Whether this device may play a format at its frame rate (Android: RATE_SURE where its decoders name the rate for
 * the size or it was tried and played here; RATE_UNTRIED where they take the size, in hardware past 1080 lines, but
 * name no such rate and it was not tried, or dropped frames in an earlier run only; RATE_DROPS dropped frames in this
 * run or in two). Elsewhere, for HDR (its decoders' answer is taken leniently: supported, androidHdr) and for a size
 * no decoder takes, RATE_SURE: supported says what plays */
export function rateDoubt(f: RateFormat): number {
    var shell = typeof window === 'undefined' ? null : android();
    if (!shell || !shell.decodes || !f.width || !f.height || !f.fps || hdrOf(f.mime)) {
        return RATE_SURE;
    }
    var key = rateKey(f);
    if (NAMED[key] === undefined) {
        var codec = key.split(' ')[0];
        NAMED[key] = shell.decodes(codec, f.width, f.height, f.fps) || !shell.decodes(codec, f.width, f.height, 0);
    }
    if (NAMED[key]) {
        return RATE_SURE;
    }
    var tried = triedRates()[key];
    return droppedNow[key] || tried === 0 ? RATE_DROPS : tried === 1 ? RATE_SURE : RATE_UNTRIED;
}

/** A trial's end (rateDoubt): the format's rate played here, or dropped frames (offered no more in this run; for good
 * where it did in an earlier run too); the answers asked before are asked anew */
export function rateTried(f: RateFormat, plays: boolean): void {
    var tried = triedRates();
    var key = rateKey(f);
    droppedNow[key] = !plays;
    tried[key] = plays ? 1 : tried[key] === -1 ? 0 : -1;
    save(RATES_KEY, tried);
    SUPPORTED = {};
}

/** s's videos without those tried on this device and found dropping frames (rateDoubt: Android),
 * taken out of s itself, so every list made from it leaves them out: the quality menu, Auto's steps (s may have been
 * made before the trial ended, a start made ready ahead or the playing video's) */
export function triedOut(s: Streams): Format[] {
    if (!android()) {
        return s.videos;
    }
    var keep = s.videos.filter(function (f) { return rateDoubt(f) !== RATE_DROPS; });
    if (keep.length < s.videos.length) {
        s.videos = keep;
    }
    return s.videos;
}
/** The names this TV's Media Source took HDR formats under where they are not the app's own (hdrName), by the format's
 * mime here (Format.mime): what a buffer for it is made with (sourceMime). One name for a kind, whatever its size (the
 * name a later size was taken under stands): a pipeline makes one buffer for every size of a kind, and a size taken
 * only under VP9's long name is so on an engine that reads that name strictly, which takes it for the kind's other
 * sizes too. Not let go with the answers: which names an engine takes does not change with what its screen shows */
var TAKEN: { [mime: string]: string } = {};

/** For a check in a TV's simulator (debug.ts asTv): its Media Source taken at its word as a TV's is (sized: AV1 where
 * it says yes, as on a webOS TV that plays AV1; a desktop's ignores sizes, so the app would use none of its AV1), the
 * answers so far asked anew */
export function takeSized(on: boolean): void {
    sized = on;
    ranged = on;
    forgetAnswers();
}

/** What the device plays is asked anew: the answers so far and the streams kept (made by them) are let go */
function forgetAnswers(): void {
    SUPPORTED = {};
    kept = [];
}
/** Whether Media Source here checks a video's size and frame rate (LG's engines up to Chrome 94 do; its Chrome 108
 * and 120 no longer, github.com/webosose/chromium108 modules/mediasource/media_source.cc; elsewhere they are ignored;
 * null: not asked yet) */
var sized: boolean | null = null;
/** Whether Media Source here answers for a video's range (eotf: LG's Chrome 38 does, as measured on the 2017 TV;
 * stock Chromium ignores a field it does not know, and LG's public trees from Chromium 68 on never read this one;
 * null: not asked yet) */
var ranged: boolean | null = null;
/** Whether Media Source here reads every field of VP9's long name (Chromium 68 and later; LG's Chrome 38 refuses the
 * name; null: not asked yet, which it is only for a VP9 format in HDR the Media Source did not take under YouTube's
 * name) */
var strict: boolean | null = null;
/** Whether the engine's own media query says the screen has a high dynamic range (Chromium 98 and later know the
 * query; null: not asked yet, which it is only where nothing else tells: hdrScreen, wideScreen) */
var wide: boolean | null = null;
/** A size every device plays and one none does: only a Media Source that checks sizes tells them apart */
var SIZE_PAIR = ['video/mp4; codecs="avc1.4d401e"; width=640; height=360; framerate=30', 'video/mp4; codecs="avc1.4d401e"; width=30000; height=20000; framerate=30'];
/** A range every HDR TV knows and one none does: only a Media Source that reads the field tells them apart (one that
 * ignores it says yes to both, and then says nothing about HDR: a desktop's, a web view's, LG's newer engines') */
var RANGE_PAIR = ['video/webm; codecs="vp9"; eotf=bt709', 'video/webm; codecs="vp9"; eotf=meetube-none'];
/** VP9 in HDR under its long name, as Chromium 68 and later know it: they take VP9 as "vp9", "vp9.0" and "vp09.…"
 * alone and refuse YouTube's "vp9.2" (media/base/video_codecs.cc). Profile 2, level 5.1, 10 bits, BT.2020, with
 * HDR10's transfer (16) or HLG's (18): the names YouTube's own TV player asks about "vp9.2" under, and gives it
 * under, on such an engine (youtube.com/s/player/e7620c75/tv-player-ias.vflset/tv-player-ias.js) */
var LONG_VP9: { [eotf: string]: string } = {
    smpte2084: 'video/webm; codecs="vp09.02.51.10.01.09.16.09.00"',
    'arib-std-b67': 'video/webm; codecs="vp09.02.51.10.01.09.18.09.00"'
};
/** The long name as it is and with fields no VP9 has (that player's pair): only a Media Source that reads the name's
 * every field tells them apart, and only its yes to such a name says anything */
var LONG_PAIR = [LONG_VP9.smpte2084, 'video/webm; codecs="vp09.02.51.10.01.09.99.99.00"'];

/** What the Media Source makes of pair: 'yes', it takes the first and refuses the second (it reads what they differ
 * in); 'no (takes any)', it takes both; 'no (refused)', it refuses the first (the second is not asked) */
function reads(pair: string[]): string {
    return !MediaSource.isTypeSupported(pair[0]) ? 'no (refused)' : MediaSource.isTypeSupported(pair[1]) ? 'no (takes any)' : 'yes';
}

/** Whether the Media Source reads what the two of pair differ in (reads: 'yes') */
function tells(pair: string[]): boolean {
    return reads(pair) === 'yes';
}

/** What the device's own configuration says of its screen (takeScreenHdr; on an engine that needs its word, until it
 * has said in this run, what it said in the run before: screenWord): false, it shows no HDR, and no HDR format is
 * played whatever else says so; true, it shows HDR, which decides where the Media Source does not answer for the
 * range (hdrScreen); null: it has said nothing */
var screenHdr: boolean | null = null;
/** The TV's word as kept for the app's next run (meetube.v1.youtube.screenHdr: true or false), and whether it was read
 * in this run (screenWord: only an engine that needs the word reads it, and only then is it written) */
var SCREEN_KEY = 'youtube.screenHdr';
var wordRead = false;

/** The device's own word on whether its screen shows HDR (a webOS TV's model configuration, asked once after the
 * app's first screen rests: main.ts; Shaka Player takes the same word as the TV's on webOS 3 to 26,
 * github.com/shaka-project/shaka-player lib/device/webos.js). Where it says no, HDR formats are not played (a decoder
 * may take them all the same, the picture then mapped down by the TV, or shown flat) and Settings › HDR says so
 * (hdrBlocked). Where it says yes, they are played on an engine whose Media Source does not answer for the range
 * (hdrScreen); on one that does, nothing changes: the Media Source is asked as ever. The answers so far and the
 * streams kept are let go where the word changes what they would be: a no after a yes, a yes after a no, a first no
 * once an HDR format was asked about (ranged known), and a first yes on an engine found not to answer for the range
 * (not before an HDR format was asked about: nothing was decided without the word then, and a start's streams loaded
 * ahead stay; a TV without HDR says no at every start, after its first tile's streams were asked ahead) */
export function takeScreenHdr(shows: boolean): void {
    var was = screenHdr;
    if (wordRead && was !== shows) {
        save(SCREEN_KEY, shows);
    }
    screenHdr = shows;
    if (shows ? was === false || was === null && ranged === false : was === true || was === null && ranged !== null) {
        forgetAnswers();
    }
}

/** The TV's word on an engine that needs it (hdrScreen). The TV is asked only once the first screen rests, and the
 * app's first video may be asked for before: until the TV has said, the word kept from the run before stands in.
 * Read once a run; the word in force is written where the kept one is another, here or as it comes (takeScreenHdr).
 * An engine whose Media Source answers for the range never comes here: nothing is read or written for it */
function screenWord(): boolean | null {
    if (!wordRead) {
        wordRead = true;
        var kept = load<boolean>(SCREEN_KEY);
        if (screenHdr === null) {
            screenHdr = typeof kept === 'boolean' ? kept : null;
        } else if (kept !== screenHdr) {
            save(SCREEN_KEY, screenHdr);
        }
    }
    return screenHdr;
}

/** Whether a TV's screen shows HDR (not Android's: screenShows), decided as YouTube's own TV player decides it
 * (tv-player-ias.js): its Media Source answers for a range (ranged: LG's Chrome 38, where nothing else is asked), or
 * the engine's media query says the screen has a high dynamic range, or, in place of that player's pixel depth and
 * colour gamut, the TV's own configuration says so (screenWord: asked first, the query only where it says nothing).
 * The configuration's no stands over the others: no HDR format is asked about then (supported), so it is never
 * read here, and a Media Source that answers for a range alone decides */
function hdrScreen(): boolean {
    if (ranged) {
        return true;
    }
    var word = screenWord();
    return word !== null ? word : wideScreen();
}

/** The media query's answer (wide), asked once: YouTube's own TV player's query */
function wideScreen(): boolean {
    if (wide === null) {
        wide = !!window.matchMedia && window.matchMedia('(dynamic-range: high), (video-dynamic-range: high)').matches;
    }
    return wide;
}

/** The name this TV's Media Source takes an HDR format under (mime: YouTube's name for it; eotf: its range; sizes:
 * its size and frame rate as the fields a Media Source that checks them reads); '': it is not played here. The screen
 * has to show HDR (hdrScreen), and the Media Source to say yes to a name. First to YouTube's with the range after
 * it, where it answers for the range ('video/webm; codecs="vp9.2"; eotf=smpte2084': as LG's Chrome 38 is asked and
 * given it, and takes it). Refused there, or where it does not answer for the range: for VP9, to its long name with
 * no range after it, where the engine reads that name's every field (strict), as YouTube's own TV player asks and
 * gives it (an engine that validates a range may still read the long name strictly and refuse "vp9.2": YouTube's
 * certification of 2021 asks the range with the long name); an engine that takes neither plays no VP9 in HDR. For
 * AV1 where the Media Source does not answer for the range, to its own name, which says its range, with no field
 * after it; on LG's webOS 5, whose engine (Chrome 68) reads an AV1 name no further than its bit depth and says no to
 * YouTube's ("av01.0.13M.10.0.110.09.16.09.0"), to the name up to there with the range after it (shortAv1: issue #28,
 * an LG CX, where an HDR video, which has AV1 in HDR alone, played VP9 whatever Settings' codec). A name that is not
 * the app's own for the format (Format.mime: YouTube's with the range) is remembered for the buffer (TAKEN) */
function hdrName(mime: string, eotf: string, sizes: string): string {
    if (!hdrScreen()) {
        return '';
    }
    var own = mime + '; eotf=' + eotf;
    if (ranged && MediaSource.isTypeSupported(own + sizes)) {
        return own;
    }
    var name = '';
    if (/codecs="vp0?9\./.test(mime)) {
        if (strict === null) {
            strict = tells(LONG_PAIR);
        }
        name = !strict ? '' : mime.indexOf('"vp09.') > 0 ? mime : LONG_VP9[eotf] || '';
    } else if (!ranged) {
        name = mime;
    } else if (av1Here() !== 'n/a') {
        var short = shortAv1(mime);
        name = short === mime ? '' : short + '; eotf=' + eotf;
    }
    if (!name || !MediaSource.isTypeSupported(name + sizes)) {
        return '';
    }
    TAKEN[own] = name;
    return name;
}

/** An AV1 format's mime with its codec named up to its bit depth ("av01.0.13M.10": profile, level and tier, depth),
 * without the fields YouTube writes after it for an HDR format (monochrome, chroma subsampling, the colours); mime
 * itself where it names no more. In LG's webOS 5 emulator (2026-12-16, the released 0.1.402 in it): yes to
 * "av01.0.09M.10", with "; eotf=smpte2084" and with a size too; no to "av01.0.09M.10.0.110.09.16.09.0" with or without
 * the range, and to an 8-bit name written so */
function shortAv1(mime: string): string {
    return mime.replace(/(codecs="av01\.\d+\.\d+[MH]\.\d+)[^"]*/, '$1');
}

/** A format's mime as this device's Media Source is given it where a buffer is made for it (player/pipeline.ts): the
 * name it said yes to (hdrName) where that is not the format's own here; every other format's as it is, an HDR one's
 * on LG's Chrome 38 with its range after it */
export function sourceMime(mime: string): string {
    return TAKEN[mime] || mime;
}

/** On Android, the HDR ranges its screen shows as the shell names them ('hdr10,hlg'; '': none, or a shell that does
 * not tell; null: not asked yet). Asked when an HDR format is first asked about (screenRanges), and again as the app
 * comes back to the front (screenAgain) */
var ranges: string | null = null;
/** For a check on a device whose screen shows no HDR (debug.ts hdrAs, the debug hook alone): the screen's ranges and
 * the decoders' word on HDR formats (decodes null: their own) taken in place of the shell's (null: none taken) */
var rangesAs: { types: string; decodes: boolean | null } | null = null;
/** How often Android's screen's ranges changed in this run (screenAgain; a check's: takeRangesAs): readUnder */
var screenChanges = 0;

/** The ranges Android's screen shows (ranges), asked of the shell once */
function screenRanges(shell: AndroidShell): string {
    if (rangesAs) {
        return rangesAs.types;
    }
    if (ranges === null) {
        ranges = shell.hdrTypes ? shell.hdrTypes() : '';
    }
    return ranges;
}

/** Whether Android's screen shows an HDR format's range (eotf: smpte2084 needs HDR10, arib-std-b67 HLG) */
function screenShows(shell: AndroidShell, eotf: string): boolean {
    return (',' + screenRanges(shell) + ',').indexOf(eotf === 'smpte2084' ? ',hdr10,' : ',hlg,') >= 0;
}

/** Android, the app back in front: the screen's ranges asked again where they were asked before (another TV, or the
 * same one's HDR switched in its settings, meanwhile); where they changed, the answers so far and the streams kept are
 * let go, as takeScreenHdr does. One call of the shell's, nothing where they were never asked; none on webOS */
export function screenAgain(): void {
    var shell = android();
    if (!shell || ranges === null) {
        return;
    }
    var was = ranges;
    ranges = null;
    if (screenRanges(shell) !== was) {
        screenChanges++;
        forgetAnswers();
    }
}

/** For a check in Android's emulator, whose screen shows no HDR (debug.ts hdrAs): the screen taken to show types
 * ('hdr10,hlg'), and the decoders to say decodes of every HDR format (null: their own word); types null: the shell's
 * word again, asked anew. The answers so far and the streams kept are let go */
export function takeRangesAs(types: string | null, decodes?: boolean | null): void {
    rangesAs = types === null ? null : { types: types, decodes: typeof decodes === 'boolean' ? decodes : null };
    ranges = null;
    screenChanges++;
    forgetAnswers();
}

/** Whether Android's own player here plays an HDR format (eotf its range): the screen shows the range, and a hardware
 * decoder takes the codec's 10-bit HDR profile at its size and frame rate (the shell's decodesHdr). The web view's
 * Media Source is not asked: it does not answer for a range, and it does not play these (hdrHere) */
function androidHdr(shell: AndroidShell, f: any, codec: string, eotf: string): boolean {
    if (!screenShows(shell, eotf) || !f.width || !f.height) {
        return false;
    }
    if (rangesAs && rangesAs.decodes !== null) {
        return rangesAs.decodes;
    }
    return !!shell.decodesHdr && shell.decodesHdr(codec, eotf, f.width, f.height, f.fps || 0);
}

/** Whether this device plays the format: its codec, and its size and frame rate where Media Source checks them (webOS)
 * or, on Android, as its decoders say; so 8K, 60 fps or AV1 formats are used only where the device plays them. AV1
 * not where nothing tells (a Media Source may say yes to AV1 it would decode in software); on webOS 5 until it showed
 * no picture here (av1Out: that engine's yes does not ask the chip). An HDR format on Android as
 * Android's own player would play it (androidHdr); on a TV where its screen shows HDR and its Media Source takes the
 * format under one of its names (hdrName), whether or not it checks sizes */
function supported(f: any): boolean {
    if (typeof MediaSource === 'undefined') {
        return true;
    }
    if (sized === null) {
        sized = tells(SIZE_PAIR);
    }
    var eotf = eotfOf(f);
    if (eotf && screenHdr === false) {
        return false;
    }
    var shell = android();
    if (eotf && ranged === null && !shell) {
        ranged = tells(RANGE_PAIR);
    }
    var key = f.mimeType + ' ' + eotf + ' ' + (f.width || 0) + 'x' + (f.height || 0) + ' ' + (f.fps || 0);
    if (SUPPORTED[key] === undefined) {
        // (AV1 that showed no picture on this TV, av1Told: nothing is asked about it)
        if (av1Out() && /av01/.test(f.mimeType)) {
            SUPPORTED[key] = false;
            return false;
        }
        var codec = (/codecs="([^".]+)/.exec(f.mimeType) || [])[1] || '';
        if (eotf && shell) {
            SUPPORTED[key] = androidHdr(shell, f, codec, eotf);
            return SUPPORTED[key];
        }
        var sizes = sized && f.width && f.height ? '; width=' + f.width + '; height=' + f.height + (f.fps ? '; framerate=' + f.fps : '') : '';
        var asked = eotf ? !!hdrName(f.mimeType, eotf, sizes) : MediaSource.isTypeSupported(f.mimeType + sizes);
        var decoders = shell && shell.decodes && f.width && f.height ? shell.decodes(codec, f.width, f.height, f.fps || 0) : null;
        // (a frame rate the decoders leave untold for a size they take: offered unless it was tried here and dropped
        // frames, rateDoubt)
        if (decoders === false && f.fps && shell!.decodes!(codec, f.width, f.height, 0)) {
            var rated = { mime: f.mimeType, width: f.width, height: f.height, fps: f.fps };
            // (the decoders' two answers are in: not asked again)
            NAMED[rateKey(rated)] = false;
            decoders = rateDoubt(rated) !== RATE_DROPS;
        }
        SUPPORTED[key] = asked && (decoders !== null ? decoders : sized || !/av01/.test(f.mimeType)) || trialAsked && onTrial(f, eotf);
    }
    return SUPPORTED[key];
}

/** AV1 on LG's webOS 5 (issue #28, an LG CX: "AV1 8-bit: no, 10-bit: no"). Its engine (Chrome 68) has AV1 in, shut
 * for every app that does not ask for it in its appinfo.json ("mediaExtension": {"mse": {"enableAV1": true}}, read so
 * by /usr/lib/libcbe.so in LG's webOS 5 emulator, 2026-12-12). MeeTube TV asks, and its Media Source then says yes
 * to AV1, played by the TV's chip as VP9 is. Asked with a size, the answer is the TV's own media library's
 * (libplayerAPIs smp::util::isSupportedVideo, read 2026-12-16: the chip's resource table, which knows AV1 by name;
 * the emulator's allows 1080p). But that yes does not show a picture (the emulator, which has no AV1 decoder, says it
 * too), and not every TV of 2020 has AV1 in its chip: so there AV1's
 * starts tell, kept for the TV (AV1_KEY; the same for every account, as the buffer's room in player/room.ts) as
 * frame rates are on Android (rateTried): a picture moves in AV1 ('yes'), or it shows none and the player's ladder
 * goes on to another codec, after which AV1 is not offered in this run ('once'), nor again after that in a second
 * run ('no'). Settings and the Error log say which. LG's later engines ask the TV's own list of its codecs
 * (/etc/umediaserver/device_codec_capability_config.json, its model's; no such switch in webOS 6's engine): their yes
 * is taken at its word */
var AV1_KEY = 'youtube.av1Tried';
/** AV1's outcome here (AV1_KEY: 'yes', 'once', 'no'; '' none yet; null not read yet) */
var av1Tried: string | null = null;
/** Whether AV1 showed no picture in this run (not offered again in it) */
var av1NoNow = false;
/** AV1's standing as the Error log says it (hdrState; '' not started yet) */
var AV1_SAID: { [here: string]: string } = { yes: 'it played', once: 'no picture in an earlier run', now: 'no picture in this run', no: 'no picture in two runs' };
/** The test hook's av1Trial: this TV taken as webOS 5, AV1 in SDR up to 4K60 taken as its engine takes it (the 2017
 * TV, whose engine says no: a start that fails, shown) */
var trialAsked = false;
/** The engine's Chrome (0: none named; -1: not read yet) */
var chromeSeen = -1;

function chromeOf(): number {
    if (chromeSeen < 0) {
        var m = /Chrome\/(\d+)/.exec(typeof navigator === 'undefined' ? '' : navigator.userAgent);
        chromeSeen = m ? +m[1] : 0;
    }
    return chromeSeen;
}

/** AV1's standing here: 'n/a' where the engine's word stands (not webOS 5); else 'now' (no picture in this run) or
 * the kept outcome (AV1_KEY; '' none yet) */
function av1Here(): string {
    if (!trialAsked && (chromeOf() !== 68 || typeof window === 'undefined' || !(window as unknown as { PalmSystem?: unknown }).PalmSystem)) {
        return 'n/a';
    }
    if (av1Tried === null) {
        av1Tried = load<string>(AV1_KEY) || '';
    }
    return av1NoNow ? 'now' : av1Tried;
}

/** Whether AV1 is out here: no picture in it in this run, or in two (a video's list made before drops it when made
 * again: readUnder, chosen) */
function av1Out(): boolean {
    var here = av1Here();
    return here === 'now' || here === 'no';
}

/** Whether AV1 is still to show here that it plays: none yet, or no picture in an earlier run only */
function av1Unsure(): boolean {
    var here = av1Here();
    return here === '' || here === 'once';
}

/** On the test hook's TV, whether f (eotf its range) plays as on webOS 5: AV1 in SDR up to 4K60 */
function onTrial(f: any, eotf: string): boolean {
    return !eotf && /av01/.test(f.mimeType) && (f.height || 0) <= 2160 && (f.fps || 0) <= 60;
}

/** Whether codec is one still to show here that it plays (Settings: it can be chosen, the next video tries it): AV1
 * on webOS 5, its engine saying yes */
export function codecUntried(codec: string): boolean {
    return codec === 'av1' && av1Unsure() && supported({ mimeType: CODECS.av1.sample, width: 1920, height: 1080, fps: 30 });
}

/** Whether a start in a format of kind is one whose outcome is still to tell (the player's ladder tells one that shows
 * no picture as information, not as a fault, and blames it before the sound): AV1 in SDR, and in HDR, which that
 * engine takes under a name of the app's making (hdrName) */
export function onAv1Try(kind: string): boolean {
    return (kind === CODECS.av1.kind || kind.indexOf(AV1_IN_HDR) === 0) && av1Unsure();
}

/** The player's word on kind: a picture moved in it (plays), or it showed none in a start that then played in another
 * kind (!plays). Where it was AV1 on webOS 5, the outcome is kept for the TV and noted where it changed (after a no, a
 * video's list made again leaves AV1 out: readUnder). A picture in AV1 in HDR is as much a yes; none in it is not
 * AV1's no, as it may be the range's or the name's it was asked under (a TV that plays AV1 in SDR must not lose it
 * for good over that): that kind is left alone for the run as every HDR kind is (hdrFailed: tried once more in the
 * next), and AV1 in SDR tells for itself */
export function av1Told(kind: string, plays: boolean): void {
    var here = kind === CODECS.av1.kind || plays && kind.indexOf(AV1_IN_HDR) === 0 ? av1Here() : 'n/a';
    if (here === 'n/a' || here === 'now' || here === 'no' || plays && here === 'yes') {
        return;
    }
    av1Tried = plays ? 'yes' : here === 'once' ? 'no' : 'once';
    save(AV1_KEY, av1Tried);
    if (!plays) {
        av1NoNow = true;
        SUPPORTED = {};
    }
    problem('info', 'player', 'AV1 on this TV (webOS 5, where its first starts tell whether the engine\'s yes to AV1 holds): ' +
        (plays ? 'a picture moved in it, so it is offered from now on' : av1Tried === 'no' ?
            'no picture in it in a second run, so VP9 and H.264 from now on' : 'no picture in it, so VP9 and H.264 in this run; AV1 is tried again in the next'));
}

/** Takes this TV as webOS 5, AV1's outcome forgotten (the test hook: a start that fails, shown on the 2017 TV; on a
 * webOS 5 TV its next AV1 start tells anew) */
export function av1Trial(on: boolean): void {
    trialAsked = on;
    av1Tried = '';
    av1NoNow = false;
    forget(AV1_KEY);
    forgetAnswers();
}

/** A format's codec as viewers name it ("VP9", "AV1", "H.264"; '' one not known) */
export function codecName(mime: string): string {
    var kind = codecKind(mime);
    for (var codec in CODECS) {
        if (CODECS[codec].kind === kind) {
            return CODECS[codec].name;
        }
    }
    return '';
}

/** Why this device plays no HDR now ('' it does), for Settings › HDR: 'screen', its screen shows none (webOS: also
 * where its Media Source plays none, which is where its screen shows none); on Android also 'decoder', no hardware
 * decoder takes HDR; 'player', Settings have Android's own video player off, the one player here that shows HDR;
 * 'app', the app here has no player that shows it (a build without Android's own player) or its shell cannot tell */
export function hdrBlocked(): string {
    var shell = typeof window === 'undefined' ? null : android();
    if (!shell) {
        return hdrSamples(false) ? '' : 'screen';
    }
    if (!shell.hdrTypes && !rangesAs) {
        return 'app';
    }
    if (!screenShows(shell, 'smpte2084') && !screenShows(shell, 'arib-std-b67')) {
        return 'screen';
    }
    return !hdrHere(prefs()) ? (nativeLayer() ? 'player' : 'app') : hdrSamples(true) ? '' : 'decoder';
}

/** YouTube's HDR10 at 1080p in VP9 and in AV1, as its formats name them */
var HDR_VP9 = { mimeType: 'video/webm; codecs="vp9.2"', width: 1920, height: 1080, fps: 30 };
var HDR_AV1 = { mimeType: 'video/mp4; codecs="av01.0.08M.10.0.110.09.16.09.0"', width: 1920, height: 1080, fps: 30 };

/** Whether the device plays YouTube's HDR10 in VP9 or AV1 at 1080p (and on Android, hlg: its HLG in VP9), asked as
 * its formats are (supported) */
function hdrSamples(hlg: boolean): boolean {
    return supported(HDR_VP9) || supported(HDR_AV1) ||
        hlg && supported({ mimeType: 'video/webm; codecs="vp09.02.40.10.01.09.18.09.00"', width: 1920, height: 1080, fps: 30 });
}

/** What this TV's engine says to each question HDR is decided by, as it says it: the Media Source's answers, and
 * after them the media query's and the engine's Chrome (null: not asked yet; asked as the Error log's page first
 * opens in a run: hdrState) */
var said: string[] | null = null;

/** HDR's state in words for the head of the Error log's page: whether HDR formats are played here, in VP9 and in AV1
 * (asked as a video's are: supported), what Settings › HDR is at, a kind left alone for this run (hdrFailed), and
 * each answer that decides it as it came, so that a photo of the page tells which one fails on a TV: whether its
 * Media Source checks sizes, answers for a range, takes YouTube's "vp9.2" with a range, reads VP9's long name
 * strictly ("no (takes any)": yes to a name no VP9 has; "no (refused)": no to a real one) and takes AV1 in 8 and in
 * 10 bits ("by its short name": webOS 5, hdrName); the TV's own word; the engine's media query; the engine's Chrome. Made as the page is built: the
 * engine's answers are asked the first time in a run, at no start and no key. On Android, where the shell's word
 * decides (hdrBlocked), whether HDR is played and why not */
export function hdrState(): string[] {
    var yes = function (b: boolean): string { return b ? 'yes' : 'no'; };
    var settings = 'Settings: HDR ' + (prefs().hdr ? 'on' : 'off');
    if (typeof MediaSource === 'undefined' || android()) {
        var blocked = hdrBlocked();
        var screen = screenRangesName();
        return ['HDR played here: ' + (blocked ? 'no (' + blocked + ')' : 'yes') + ' (' + settings + ')' + (screen ? ' · the screen shows: ' + screen : '')];
    }
    if (!said) {
        var takes = function (type: string): boolean { return MediaSource.isTypeSupported(type); };
        said = ['sizes checked: ' + reads(SIZE_PAIR) + ' · eotf validated: ' + reads(RANGE_PAIR) +
            ' · vp9.2 with eotf: ' + yes(takes(HDR_VP9.mimeType + '; eotf=smpte2084')) + ' · long VP9 name strict: ' + reads(LONG_PAIR) +
            ' · AV1 8-bit: ' + yes(takes(CODECS.av1.sample)) + ', 10-bit: ' +
            (takes(HDR_AV1.mimeType) ? 'yes' : av1Here() !== 'n/a' && takes(shortAv1(HDR_AV1.mimeType)) ? 'by its short name' : 'no'),
            'dynamic-range query: ' + yes(wideScreen()) + ' · ' + (chromeOf() ? 'Chrome ' + chromeOf() : 'no Chrome named')];
    }
    return ['HDR played here: VP9 ' + yes(supported(HDR_VP9)) + ', AV1 ' + yes(supported(HDR_AV1)) + ' (' + settings + ')' +
        (failedHdr ? ' · no picture in this run, left alone: ' + failedHdr.split(' -').slice(1).join(', ') : '') + ' · ' + said[0] +
        ' · TV\'s own word: ' + (screenHdr === null ? 'none yet' : String(screenHdr)) + ' · ' + said[1] +
        (av1Here() !== 'n/a' ? ' · AV1 here: ' + (AV1_SAID[av1Here()] || 'not started yet') : '')];
}

/** Android's screen's HDR ranges as Stats for nerds names them ("HDR10, HLG", "none"), where they were asked ('' not
 * yet: nothing is asked for it) */
export function screenRangesName(): string {
    var shell = android();
    var types = rangesAs ? rangesAs.types : ranges;
    return !shell || types === null ? '' : types ? types.toUpperCase().split(',').join(', ') : 'none';
}

/** Settings › Video codec's choices: each one's format kind without its range (codecKind), its name as viewers know it
 * (codecName), and a format of it (sample) that a device playing the codec at all plays: 1080p at 30 fps, in the codec
 * string YouTube gives its 1080p (H.264 High 4.0, AV1 Main 4.0 8-bit), so the device is asked about the codec, not
 * about 4K or 60 fps (H.264 has no more than 1080p here). sizePlays asks the same strings at a format's own size and frame rate: a
 * device that holds a size against the string's level says no there, and its list then counts as whole, as before */
var CODECS: { [codec: string]: { kind: string, name: string, sample: string } } = {
    vp9: { kind: 'video/webm vp9', name: 'VP9', sample: 'video/webm; codecs="vp9"' },
    av1: { kind: 'video/mp4 av01', name: 'AV1', sample: 'video/mp4; codecs="av01.0.08M.08"' },
    h264: { kind: 'video/mp4 avc1', name: 'H.264', sample: 'video/mp4; codecs="avc1.640028"' }
};
/** AV1's kind in HDR begins so (kindOf: the range after the codec) */
var AV1_IN_HDR = CODECS.av1.kind + ' ';

/** Whether this device plays the codec ('vp9', 'av1', 'h264'), asked as its formats are (supported): Settings say so
 * on one it does not play (chosen all the same, videos play as with Auto: preferred) */
export function codecPlays(codec: string): boolean {
    var mime = CODECS[codec] ? CODECS[codec].sample : '';
    return !!mime && supported({ mimeType: mime, width: 1920, height: 1080, fps: 30 }) && !(codec === 'av1' && av1Unsure());
}

/** Whether the device plays f's size and frame rate in any codec (in SDR, asked as its formats are: supported): a list
 * that has that size only in formats the device does not play is short of it then (Streams.short) */
function sizePlays(f: any): boolean {
    for (var codec in CODECS) {
        if (supported({ mimeType: CODECS[codec].sample, width: f.width, height: f.height, fps: f.fps })) {
            return true;
        }
    }
    return false;
}

/** On the Shorts screen (player/own-player.ts shortsMode): Auto starts in H.264 there. A Short shows 405 px wide, so
 * VP9's smaller files buy nothing, and a TV's VP9 hardware decoder, made anew for each Short, restarted the whole TV
 * within 7 to 12 Shorts (a Changhong's MediaTek: H.264 scrolled 40 without; 2026-12-12) */
var onShorts = false;
export function shortsCodec(on: boolean): void {
    onShorts = on;
}

/** The same TV also restarted on VP9 and AV1 in the normal player (and showed gray, green and black frames), never on
 * H.264: Auto starts in H.264 on a screen of 1080 lines or less, where YouTube's H.264 (up to 1080p) fills it. Told
 * once (the Android shell's screenHeight; 0, as with webOS or an older shell: Auto as before) */
var screenLines = -1;
export function smallScreen(): boolean {
    if (screenLines < 0) {
        var shell = android();
        screenLines = shell && shell.screenHeight ? shell.screenHeight() : 0;
    }
    return screenLines > 0 && screenLines <= 1080;
}

/** The formats a start or the quality menu picks from: those of the codec Settings prefer if the video has any, else
 * all (Auto: all; on the Shorts screen or a screen of 1080 lines or less: H.264). The streams keep every codec, for the
 * fallback ladder's codec step */
export function preferred(videos: Format[]): Format[] {
    var codec = prefs().codec === 'auto' && (onShorts || smallScreen()) ? 'h264' : prefs().codec;
    var kind = CODECS[codec] ? CODECS[codec].kind : '';
    var mine = kind ? videos.filter(function (f) { return codecKind(f.mime) === kind; }) : [];
    // (played faster than normal, none the decoder would fall behind on: player/pace.ts)
    return pacedVideos(mine.length ? mine : videos);
}

/** The most lines the player plays: 8K, where the device plays it (supported, shown) */
var MAX_LINES = 4320;
/** Auto's highest (the quality setting's default): 4K, as 8K takes ~80 Mbit/s */
export var AUTO_LINES = 2160;
/** A song's art track (its picture the album's cover, standing still) plays no higher than this: its picture is under
 * the player's music screen (player/own-player.ts showMusic), and a tile's preview of it still looks clean */
export var MUSIC_LINES = 360;

/** What YouTube calls a video as music, from its reply's videoDetails (musicVideoType less MUSIC_VIDEO_TYPE_: 'ATV',
 * 'OMV', 'UGC', 'PODCAST_EPISODE'...; '' none) */
export function musicTypeOf(details: any): string {
    var type = details && details.musicVideoType;
    return type ? String(type).replace('MUSIC_VIDEO_TYPE_', '') : '';
}

/** Whether a video is a song's art track: YouTube's own, made from a label's release (its channel "<artist> - Topic",
 * its description ending "Auto-generated by YouTube.", as YouTube Music marks MUSIC_VIDEO_TYPE_ATV; seen 2026-11-14);
 * told once per video (kept in song) */
export function musicTrack(s: { channel: string; description: string; song?: boolean }): boolean {
    if (s.song === undefined) {
        s.song = / - Topic$/.test(s.channel) || /Auto-generated by YouTube\.\s*$/.test(s.description);
    }
    return s.song;
}

/** An art track's artists as YouTube's TV app names them under the title ("Flying Lotus & Sid Sriram"; three or more:
 * "A, B & C"): from its description's line "<title> · <artist> · <artist>" (YouTube writes it under "Provided to
 * YouTube by"), else its channel without " - Topic" */
export function musicArtists(s: { channel: string; description: string }): string {
    var lines = s.description.split('\n');
    for (var i = 0; i < lines.length && i < 6; i++) {
        var parts = lines[i].split(' · ');
        if (parts.length > 1) {
            var names = parts.slice(1);
            var last = names.pop() as string;
            return names.length ? names.join(', ') + ' & ' + last : last;
        }
    }
    return s.channel.replace(/ - Topic$/, '');
}

/** The highest lines a start may pick and Auto may reach for s: the quality setting's (Auto: AUTO_LINES), an art
 * track's no higher than MUSIC_LINES whatever the setting (its picture is under the music screen) */
export function linesFor(s: { channel: string; description: string }): number {
    var lines = prefs().quality || AUTO_LINES;
    return musicTrack(s) ? Math.min(lines, MUSIC_LINES) : lines;
}
/** Whether the device should get this format: up to MAX_LINES, by the short side so portrait videos count by width.
 * On Android the decoders alone decide each size and frame rate (supported: MeeTubeAndroid.decodes). The display's
 * lines capped it before: a box whose display modes say 720 (set to 720p output, or drawing its UI at 1280x720)
 * stopped every video at 720p, "Highest available" too (a viewer's report, 2026-12-05); the frame drops that cap was
 * put in for (4K on a 1080 display, 2026-11-02) were the emulator's software decoder, a day before the decoders were
 * asked. A 4K picture on a 1080p screen is also the sharper one: YouTube gives it several times the bitrate */
function shown(f: any): boolean {
    return !f.height || Math.min(f.width || f.height, f.height) <= MAX_LINES;
}

/** The sharpest storyboard level of a /player reply's storyboards (spec: "base|w#h#count#cols#rows#interval#name#sigh|..."),
 * with the one whose sheets cover the most time as its coarse level; null when there is none with frames over time */
function storyboardOf(boards: any): Storyboard | null {
    var spec: string = boards && boards.playerStoryboardSpecRenderer && boards.playerStoryboardSpecRenderer.spec || '';
    var parts = spec.split('|');
    var best: Storyboard | null = null;
    var widest: Storyboard | null = null;
    for (var i = 1; i < parts.length; i++) {
        var f = parts[i].split('#');
        var level: Storyboard = { base: parts[0], level: i - 1, w: +f[0], h: +f[1], count: +f[2], cols: +f[3], rows: +f[4], interval: +f[5], name: f[6] || '', sigh: f[7] || '' };
        if (level.interval > 0 && level.w > 0 && level.cols > 0 && level.rows > 0) {
            best = !best || level.w > best.w ? level : best;
            widest = !widest || sheetSeconds(level) > sheetSeconds(widest) ? level : widest;
        }
    }
    if (best && widest && sheetSeconds(widest) > sheetSeconds(best)) {
        best.coarse = widest;
    }
    return best;
}

/** How long one of sb's sheets covers (s) */
export function sheetSeconds(sb: Storyboard): number {
    return sb.cols * sb.rows * sb.interval / 1000;
}

/** A frame of a storyboard: its sheet's address and its column and row there */
export interface StoryboardFrame {
    url: string;
    col: number;
    row: number;
}

/** Where the frame at t (s) is */
export function storyboardFrame(sb: Storyboard, t: number): StoryboardFrame {
    var index = Math.max(0, Math.min(sb.count - 1, Math.floor(t * 1000 / sb.interval)));
    var per = sb.cols * sb.rows;
    var at = index % per;
    var url = sb.base.replace('$L', String(sb.level)).replace('$N', sb.name.replace('$M', String(Math.floor(index / per))));
    return { url: url + (sb.sigh ? '&sigh=' + sb.sigh : ''), col: at % sb.cols, row: Math.floor(at / sb.cols) };
}

/** The video's uploaded and auto-generated subtitles */
function captionsOf(list: any): Caption[] {
    return (list.captionTracks || []).filter(function (t: any) { return t.baseUrl; }).map(function (t: any) {
        var said = text(t.name) || t.languageCode || '';
        var asr = t.kind === 'asr';
        // In another app language its language's name there, a track's own name after YouTube's " - " kept
        var dash = said.indexOf(' - ');
        var name = ours(said, t.languageCode || '');
        if (name !== said && dash >= 0) {
            name += said.slice(dash);
        }
        return { url: t.baseUrl + '&fmt=vtt', language: t.languageCode || '', name: asr && !/auto/i.test(name) ? tr('{1} (auto-generated)', name) : name,
            kind: asr ? 'asr' : 'own' } as Caption;
    });
}

/** The app is in English, as the player request is asked (YouTube's names and notices from it shown as they come) */
function inEnglish(): boolean {
    return language() === 'en';
}

/** A track's name: YouTube's in English (the player request's language), else its language's in the app's language
 * (YouTube's for a language not known here) */
function ours(said: string, code: string): string {
    return inEnglish() || !code ? said : trackName(code) || said;
}

/** A format's tag (YouTube's xtags: a base64 list of key and value pairs, e.g. acont=dubbed-auto, drc=1; '' none) */
function xtag(xtags: string, key: string): string {
    var b = paramBytes(xtags);
    // Each pair: field 1 (0x0a), its length, then field 1 the key and field 2 (0x12) the value, each with its length
    for (var at = 0; at + 1 < b.length && b.charCodeAt(at) === 0x0a; at += 2 + b.charCodeAt(at + 1)) {
        var pair = b.substr(at + 2, b.charCodeAt(at + 1));
        var keyLength = pair.charCodeAt(1);
        if (pair.charCodeAt(0) === 0x0a && pair.substr(2, keyLength) === key && pair.charCodeAt(2 + keyLength) === 0x12) {
            return pair.substr(4 + keyLength, pair.charCodeAt(3 + keyLength));
        }
    }
    return '';
}

/** The translation source: uploaded English, else another uploaded track, else the auto-generated track of the
 * default audio (a dubbed video has one per dub, timed to that dub, so it is taken from the default audio's list) */
function translationsOf(list: any): Translations | null {
    var all: any[] = list.captionTracks || [];
    var usable = function (t: any): boolean { return !!t && !!t.baseUrl && !!t.isTranslatable; };
    var own = all.filter(function (t) { return usable(t) && t.kind !== 'asr'; });
    var sound = (list.audioTracks || [])[list.defaultAudioTrackIndex || 0];
    var heard = (sound && sound.captionTrackIndices || []).map(function (i: number) { return all[i]; }).filter(usable)[0] || null;
    var from = own.filter(function (t) { return base(t.languageCode || '') === 'en'; })[0] || own[0] || heard || all.filter(usable)[0];
    var to = (list.translationLanguages || []).filter(function (l: any) { return !!l.languageCode; }).map(function (l: any) {
        return { code: l.languageCode, name: text(l.languageName) };
    });
    return from && to.length ? { from: from.baseUrl, to: to, heard: heard && heard.kind === 'asr' ? heard.languageCode || '' : '' } : null;
}

/** A video's subtitles for the lists: uploaded, auto-generated, and YouTube translations for the Settings languages
 * it lacks. Settings languages first (each in KINDS order), the rest in YouTube's order. Built on each call, since
 * Settings can change while the streams are cached. */
export function captionList(s: Streams): Caption[] {
    var wanted = subtitleLanguages();
    var captions = s.captions.slice();
    var t = s.translations;
    if (t) {
        var source = captions.filter(function (c) { return c.url === t!.from + '&fmt=vtt'; })[0];
        t.to.forEach(function (l) {
            // Another dub's auto-generated track is timed to that dub, so it does not count
            var has = captions.some(function (c) { return c.kind === 'own' && sameLanguage(c.language, l.code); }) || !!t!.heard && sameLanguage(t!.heard, l.code);
            if (wanted.indexOf(l.code) >= 0 && !has) {
                captions.push({ url: t!.from + '&fmt=vtt&tlang=' + l.code, language: l.code, name: tr('{1} (auto-translated)', ours(l.name, l.code)), kind: 'translated',
                    source: source });
            }
        });
    }
    var rank = function (c: Caption): number {
        var at = wanted.indexOf(c.language);
        if (at < 0) {
            at = wanted.indexOf(readAs(c.language));
        }
        if (at < 0) {
            at = wanted.indexOf(base(c.language));
        }
        return (at < 0 ? wanted.length : at) * 3 + KINDS.indexOf(c.kind);
    };
    // By rank, else YouTube's order (by the English names), in another app language by the names there (sort is not
    // stable here)
    var named = !inEnglish();
    var order = captions.map(function (c, i) { return { c: c, rank: rank(c), i: i }; });
    order.sort(function (a, b) {
        return a.rank - b.rank || (named ? languageOrder(a.c.language) - languageOrder(b.c.language) || (a.c.name < b.c.name ? -1 : a.c.name > b.c.name ? 1 : 0) : 0) ||
            a.i - b.i;
    });
    return order.map(function (o) { return o.c; });
}

/** Whether language matches code: equal, or code is what a reader of language reads ("en" for "en-GB", "zh-Hant" for
 * "zh-TW") */
function sameLanguage(language: string, code: string): boolean {
    return language === code || readAs(language) === code;
}

/** Subtitles in a language: exact match, else one a reader of it reads ("zh-TW" for "zh-Hant"), else the same base
 * language ("pt-PT": "pt"; "zh-CN" for "zh-Hant" where no Traditional is); uploaded first, as captionList orders them
 * ('' or none: null) */
export function captionIn(captions: Caption[], language: string): Caption | null {
    var read = readAs(language);
    return language ? captions.filter(function (c) { return c.language === language; })[0] ||
        captions.filter(function (c) { return readAs(c.language) === read; })[0] ||
        captions.filter(function (c) { return base(c.language) === base(language); })[0] || null : null;
}

/** "en" of "en-GB" */
export function base(language: string): string {
    return language.split('-')[0];
}

/** The language a reader of language reads: its base ("en" of "en-GB"), Chinese's its script ("zh-Hant" of "zh-TW":
 * the spoken language is the same, the letters are not) */
export function readAs(language: string): string {
    return chineseScript(language) || base(language);
}


/** A format's byte range (none, as a live format's segments are numbered: 0 to -1) */
function rangeOf(r: any): Range {
    return r ? { start: +r.start, end: +r.end } : { start: 0, end: -1 };
}

function formatOf(f: any): Format {
    var eotf = eotfOf(f);
    return {
        itag: f.itag,
        url: f.url,
        mime: f.mimeType + (eotf ? '; eotf=' + eotf : ''),
        width: f.width || 0,
        height: f.height || 0,
        lines: labelLines(f),
        fps: f.fps || 0,
        bitrate: f.averageBitrate || f.bitrate || 0,
        length: +f.contentLength || 0,
        duration: (+f.approxDurationMs || 0) / 1000,
        init: rangeOf(f.initRange),
        index: rangeOf(f.indexRange),
        lmt: String(f.lastModified || ''),
        xtags: f.xtags || '',
        track: f.audioTrack && f.audioTrack.id || '',
        drc: !!f.isDrc,
        channels: +f.audioChannels || 0,
        upscaled: upscaledOf(f),
        premium: /Premium/.test(f.qualityLabel || '')
    };
}

/** The quality YouTube names a /player reply's format by, in lines: its label's number ("2160p60 HDR": 2160), which
 * is its height only where the picture is 16:9: a 2:1 video's 3840x1920 copy is its 2160p and a 21:9 one's 2560x1066
 * its 1440p (the picture as wide as that quality's, less high), an upright 2160x3840 one is 2160p (by its narrow
 * side), and an upright 608x1080 copy YouTube names 480p (seen 2026-12-04). A format without a label: from its size
 * (its narrow side, or what a 16:9 picture as long would have, whichever is more: YouTube's own name for every size
 * seen but that 608x1080 one, which would read 608p); 0 for no picture */
function labelLines(f: { qualityLabel?: string; width?: number; height?: number }): number {
    var named = /^(\d+)p/.exec(f.qualityLabel || '');
    if (named) {
        return +named[1];
    }
    var h = f.height || 0;
    var w = f.width || h;
    return Math.max(Math.min(w, h), Math.round(Math.max(w, h) * 9 / 16));
}

/** A format's quality in lines, as YouTube names it (Format.lines; one made without it: its height) */
export function linesOf(f: { height: number; lines?: number }): number {
    return f.lines || f.height;
}

/** The lines a picture counts as against a limit (Settings' quality, Auto's reach, a list's top): the quality
 * YouTube names it by (lines), so an ultrawide video's 3840x1920 copy is within 4K, its 2560x1066 one is not within
 * 1080p, and an upright video's 1080x1920 copy (or 1080x2340) is what a 1080p limit starts (by its height that limit
 * started its 608x1080 one, YouTube's 480p). An upright picture wider than Full HD's upright copy counts by its
 * height, as every upright one did: a 4K limit still starts the 1080x1920 copy, not a 2160x3840 one the screen
 * would show a third of */
function reach(lines: number, width: number, height: number): number {
    return height > width && width > 1080 ? Math.max(lines, height) : lines || height;
}

/** A format's lines against a limit (reach) */
export function reachOf(f: { height: number; width?: number; lines?: number }): number {
    return reach(linesOf(f), f.width || 0, f.height);
}

/** Whether a /player reply's format is one of YouTube's "Super resolution" copies: a video uploaded below 1080p,
 * upscaled by YouTube to the heights above its own (since 2025-10; seen 2026-11-25: a 240p upload with 360p, 480p and
 * 720p copies, in VP9 and AV1). Its xtags say so: a base64 protobuf holding the key "sr" with the value "1" */
export function upscaledOf(f: { mimeType?: string; xtags?: string }): boolean {
    return !!f.xtags && (f.mimeType || '').indexOf('video/') === 0 && xtag(f.xtags, 'sr') === '1';
}

/** The format to play: the highest up to maxHeight (0: any; lines as a format counts against a limit: reachOf), else
 * the lowest. At the same quality and frame rate, prefer kind (the codec of the current pipeline, so it can be reused:
 * player/pipeline.ts) */
export function pickFormat(videos: Format[], maxHeight: number, kind?: string): Format | null {
    for (var i = 0; i < videos.length; i++) {
        if (!maxHeight || reachOf(videos[i]) <= maxHeight) {
            var first = videos[i];
            // (the kept pipeline's kind only where it is the first's range: a video that starts in HDR is not taken
            // back to SDR to save a pipeline, nor the other way)
            var same = kind && hdrOf(kind) === hdrOf(first.mime) ? videos.filter(function (f) {
                return linesOf(f) === linesOf(first) && f.fps === first.fps && kindOf(f.mime) === kind;
            })[0] : null;
            return same || first;
        }
    }
    return videos.length ? videos[videos.length - 1] : null;
}

/** kindOf's answers by mime, read once each (YouTube's mimes are a few dozen in all; a playing video's formats are
 * asked for theirs every second while its quality follows the connection, player/own-player.ts autoStep, and at every
 * start, preview and quality step: after a mime's first time an ask reads nothing and makes nothing) */
var MIME_KINDS: { [mime: string]: string } = {};

/** A format's container and codec, which decide the Media Source buffer it needs ('video/webm vp9', 'video/mp4 avc1',
 * 'audio/mp4 mp4a'), and an HDR format's range after them ('video/webm vp9 smpte2084'): a TV sets its picture to a
 * pipeline's range when the pipeline is made and keeps it (seen 2026-11-12: an SDR video on an HDR pipeline shown as
 * HDR, and the other way dull), so HDR and SDR, and HDR10 and HLG, are kinds of their own and never share one */
export function kindOf(mime: string): string {
    var kind = MIME_KINDS[mime];
    if (kind === undefined) {
        var eotf = hdrOf(mime);
        kind = MIME_KINDS[mime] = codecKind(mime) + (eotf ? ' ' + eotf : '');
    }
    return kind;
}

/** A format's container and codec without its range ('video/webm vp9' for VP9 in SDR and HDR, under either of
 * YouTube's names for it: "vp9", "vp9.2", "vp09.02..."): what Settings › Video codec chooses by, and a codec's name */
export function codecKind(mime: string): string {
    var m = /^([^;]+);\s*codecs="([^.",]+)/.exec(mime);
    return m ? m[1] + ' ' + (m[2] === 'vp09' ? 'vp9' : m[2]) : mime;
}

/** An HDR format's range as its mime (or a kind) names it: 'smpte2084' (HDR10), 'arib-std-b67' (HLG); '' SDR */
export function hdrOf(mime: string): string {
    // (nearly every format asked about is in SDR, and a sort asks at every comparison: nothing is made for those)
    var m = /(?:; eotf=| )(smpte2084|arib-std-b67)$/.exec(mime);
    return m ? m[1] : '';
}

/** A 10-bit format in a range the player does not know (neither HDR10's nor HLG's: YouTube has none, 2026-11): never
 * played, with HDR on or off (eotfOf) */
var ODD_RANGE = 'other';

/** A /player reply's format's range, as TVs' Media Sources name it (their eotf): 'smpte2084' (PQ: HDR10),
 * 'arib-std-b67' (HLG), '' (SDR). By what YouTube says of its colours (colorInfo's transfer); where it says nothing,
 * by the codec's own word: VP9 profile 2 ("vp9.2", "vp09.02...") and a 10-bit AV1 are YouTube's HDR formats, and the
 * long names carry the transfer (16 PQ, 18 HLG; none named: PQ, as nearly all of YouTube's HDR). A 10-bit format in
 * any other range: ODD_RANGE */
export function eotfOf(f: { mimeType?: string; colorInfo?: { transferCharacteristics?: string } }): string {
    var mime = f.mimeType || '';
    if (mime.indexOf('video/') !== 0) {
        return '';
    }
    var parts = ((/codecs="([^"]+)"/.exec(mime) || [])[1] || '').split('.');
    var deep = parts[0] === 'vp9' ? parts[1] === '2' : parts[0] === 'vp09' ? parts[1] === '02' : parts[0] === 'av01' && parts[3] === '10';
    var transfer = f.colorInfo && f.colorInfo.transferCharacteristics || '';
    if (transfer) {
        return /SMPTEST2084/.test(transfer) ? 'smpte2084' : /ARIB_STD_B67/.test(transfer) ? 'arib-std-b67' : deep ? ODD_RANGE : '';
    }
    var named = parts[0] === 'vp09' ? parts[6] : parts[0] === 'av01' ? parts[7] : '';
    return !deep ? '' : named === '18' ? 'arib-std-b67' : !named || named === '16' ? 'smpte2084' : ODD_RANGE;
}
