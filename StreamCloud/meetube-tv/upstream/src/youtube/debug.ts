// The DevTools hooks on window.__meetube (the TV tests use them too): play a video, show a section or a page, the
// screen and its focused tile, the players, the settings and InnerTube requests. Async results go to __meetube.reply
// (null until they come; a failure as { error }).

import { noted, problem } from './core/problems.js';
import { Page, Video } from './api/feed.js';
import { offThreadStats } from './api/off-thread.js';
import { tryLook } from './ui/theme.js';
import { prefs, reloadPrefs, setPref } from './api/prefs.js';
import { forgetStreams, onRawFormats, sabrStreams, streams, Streams, takeLiveAsOver, takeRangesAs, takeSized, av1Trial } from './api/streams.js';
import { identities, innertube, innertubeAs } from './api/youtube.js';
import { keySources } from './api/onesie.js';
import { sabrPolicies, sabrTried } from './api/sabr.js';
import { Cast } from './cast.js';
import { fakeCut, fakeNet } from './core/fake-net.js';
import { OwnPlayer, startFormats } from './player/own-player.js';
import { pipelineStats } from './player/pipeline.js';
import { preloadVideo } from './player/preload.js';
import { pace } from './player/pace.js';
import { forgetRoom, memoryTried, roomMb } from './player/room.js';
import { licenceTried } from './player/keys.js';
import { keySystemFirst } from './api/key-system.js';
import { soundNow, soundOffset, soundStats } from './player/sound.js';
import { lowestBitrate, mayBeStill, measureStill, stillSheet } from './player/still-cover.js';
import { TvApp } from './player/tv-app.js';
import { toast } from './ui/toast.js';
import { checkList, listFrom, noteLabel } from './api/aislist.js';

/** What the hooks reach in the app (main.ts): playing a tile's video, a section shown as the rail does (focused), a
 * page opened as its tile does, the visible screen and its focused tile, and the players */
export interface DebugApp {
    play: (video: Video) => void;
    section: (id: string) => void;
    page: (p: Page) => void;
    screen: () => unknown;
    focused: () => Video | null;
    autoHide: (list?: string[]) => void;
    own: OwnPlayer;
    tv: TvApp;
    cast: Cast;
}

export function debugHooks(app: DebugApp): void {
    var debug = (window as unknown as { __meetube: { [name: string]: unknown } }).__meetube;
    /** Puts what asked brings in __meetube.reply */
    var toReply = function (asked: Promise<unknown>): void {
        debug.reply = null;
        asked.then(function (r) { debug.reply = r; }, function (e) { debug.reply = { error: String(e) }; });
    };
    // play(id, t?): plays a video as OK on its tile does (t: start in seconds)
    debug.play = function (id: string, t?: number): void {
        app.play({ id: id, title: id, channel: '', length: '', info: '', start: t });
    };
    // aislistFrom(base): AiSList's list asked from base (a folder's address ending in /) from now on; aislistCheck():
    // looks for a newer one at once, true in __meetube.reply where one was taken (api/aislist.ts)
    debug.aislistFrom = listFrom;
    debug.aislistCheck = function (): void {
        toReply(checkList(Date.now()));
    };
    // aiLabelled(id): video id counted from now on as YouTube labels it made with AI (kept as an opened one's is)
    debug.aiLabelled = noteLabel;
    // liveAsOver(on): live streams asked for from now on play as one that has ended does (api/streams.ts)
    debug.liveAsOver = takeLiveAsOver;
    // asTv(on): in LG's simulator, this browser's Media Source taken at its word as a TV's (AV1 where it says yes)
    debug.asTv = takeSized;
    // av1Trial(on): this TV taken as webOS 5, whose starts in AV1 tell, its outcome forgotten: shown on a TV whose
    // engine says no to AV1 (it fails there: the player goes on to VP9, Settings say AV1 does not play in this run)
    debug.av1Trial = av1Trial;
    // hdrAs(types, decodes?): on Android, for a check in the emulator (its screen shows no HDR), the screen taken to
    // show these HDR ranges ('hdr10,hlg'; '' none) and, given, the decoders to say decodes (true, false) of every HDR
    // format; hdrAs(null): the shell's word again. The formats are asked about anew (api/streams.ts takeRangesAs)
    debug.hdrAs = takeRangesAs;
    // fakeNet(mode): the player's requests from now on answered as a failing line or YouTube would (core/fake-net.ts):
    // 'offline' (no answer for media, streams and the line's probe), 'youtube' (media and streams HTTP 503, the probe
    // asked for real), '403' (the same with HTTP 403), 'refuse' (the streams refused as for a video only YouTube's
    // player plays), 'bot' (the guest's streams refused as YouTube's bot check refuses them, the account's real:
    // tools/tv-bench/lab/bot_check.mjs), 'media403' (media HTTP 403, the streams real: a renewal gets new addresses);
    // '' (or anything else): all real again. Returns the mode set
    debug.fakeNet = fakeNet;
    // fakeCut(s): the guest's media requests for bytes from s seconds into a video on answered HTTP 403 from now on, as
    // a viewer's line was refused past about a minute (core/fake-net.ts; none or -1: all real again). Returns the point
    // handOver(overlap?, soundNow?, up?): the playing video's engine hands its pipeline over as it plays to the
    // account's streams, asked anew (own-player.ts debugHandOver: the handover's own code; overlap: each track's last
    // segment sent again over itself; soundNow: another sound named in Settings follows 2 s on, not where the run ends;
    // up: the format Auto starts that list with then follows in place); what came of it in __meetube.reply
    debug.fakeCut = fakeCut;
    debug.handOver = function (overlap?: boolean, soundNow?: boolean, up?: boolean): void {
        toReply(app.own.debugHandOver(overlap, soundNow, up));
    };
    // own: the app's player; tv: YouTube's TV app hidden in this one (player/tv-app.ts)
    // ahead(id): what a tile of video id resting in focus asks for ahead of its start (player/preload.ts)
    debug.ahead = function (id: string): void {
        preloadVideo(id, 0, '');
    };
    debug.own = app.own;
    debug.tv = app.tv;
    debug.pipes = pipelineStats;
    debug.offThread = offThreadStats;
    // sound: the paced sound's decodes, stretch and nodes (player/sound.ts); pace(): the factor in force (player/pace.ts)
    debug.sound = soundStats;
    debug.pace = pace;
    // soundOffset(ms): the paced sound's output against the picture, set live (player/sound.ts; + later)
    debug.soundOffset = soundOffset;
    // soundNow(): the paced sound's clocks and its place against the video's (player/sound.ts), read only
    debug.soundNow = soundNow;
    debug.cast = app.cast;
    // streams(id): the formats the app's player gets for a video (no URLs)
    debug.streams = function (id: string): void {
        debug.reply = null;
        forgetStreams(id);
        streams(id).then(function (s) {
            debug.reply = { videos: s.videos.map(function (f) { return f.itag + ' ' + f.height + 'p ' + f.mime; }), audios: s.audios.length, start: !!startFormats(s), paid: s.paid || null };
        }, function (e) { debug.reply = { error: e }; });
    };
    // formats(id, signedOnly?): all that YouTube offers for a video, as a guest and as the account (SABR), before the app
    // leaves any out: every field of each format but its addresses (only that it has one) and what tells nothing of its
    // kind (its index's place, its size, length and date), and what the app keeps of them here (two requests; signedOnly:
    // the account's alone, one request: no guest's from an address YouTube asks guests there for a bot check)
    debug.formats = function (id: string, signedOnly?: boolean): void {
        debug.reply = null;
        var out: { [how: string]: unknown } = {};
        var one = function (f: { [field: string]: unknown }): { [field: string]: unknown } {
            var o: { [field: string]: unknown } = {};
            for (var k in f) {
                if (k === 'url' || k === 'signatureCipher' || k === 'cipher') {
                    o['has_' + k] = true;
                } else if (k !== 'initRange' && k !== 'indexRange' && k !== 'lastModified' && k !== 'approxDurationMs' && k !== 'contentLength') {
                    o[k] = f[k];
                }
            }
            return o;
        };
        var ask = function (how: string, asked: () => Promise<Streams>): Promise<void> {
            onRawFormats(function (formats) { out[how] = formats.map(one); });
            return asked().then(function (s) {
                out[how + 'Kept'] = s.videos.map(function (f) { return f.itag; }).concat(s.audios.map(function (t) { return t.format.itag; }));
            }, function (e) { out[how + 'Error'] = e; }).then(function () { onRawFormats(null); });
        };
        forgetStreams(id);
        (signedOnly ? Promise.resolve() : ask('guest', function () { return streams(id, true); })).then(function () {
            return ask('signed', function () { return sabrStreams(id, '', true); });
        }).then(function () { debug.reply = out; });
    };
    // stillOf(id): whether a music video's picture stands still (player/still-cover.ts), its storyboard read as the player
    // would after its start, with what decided it: YouTube's music type, the formats' lowest bitrate, the sheet's frames;
    // the frames read whatever the rest says (nothing played)
    debug.stillOf = function (id: string): void {
        debug.reply = null;
        sabrStreams(id, '', true).then(function (s) {
            var sb = s.storyboard;
            var level = sb ? stillSheet(sb) : null;
            var out: { [what: string]: unknown } = { music: s.music || '', lowestKbps: Math.round(lowestBitrate(s) / 1000), may: mayBeStill(s),
                level: level ? [level.level, level.w, level.h, level.cols, level.rows, level.count, level.interval] : null };
            if (!sb) {
                debug.reply = out;
                return;
            }
            measureStill(sb, function (m) {
                out.measure = m;
                debug.reply = out;
            });
        }, function (e) { debug.reply = { error: String(e) }; });
    };
    // sabrTry({name: value}): the signed-in engine's loading tried otherwise (api/sabr.ts sabrTried: watch, slow,
    // slowAfter, ahead, aheadMb, cut, whole, keepWorker, noAhead, aheadKeep); sabrTry(null): none again.
    // sabrPolicies: the answers' policies while watched
    debug.sabrTry = function (tried: { [name: string]: number } | null): { [name: string]: number } {
        for (var gone in sabrTried) {
            delete sabrTried[gone];
        }
        for (var name in tried || {}) {
            sabrTried[name] = (tried as { [name: string]: number })[name];
        }
        return sabrTried;
    };
    debug.sabrPolicies = sabrPolicies;
    // memoryTry({mb, how}): appends to the video's buffer while it holds mb megabytes or more refused as a full buffer
    // (how 'quota', the default), failed as the decoder's ('media') or dropped as a TV making room by itself would
    // ('evict'): a smaller TV's buffer (player/room.ts); memoryTry(null): none again; memoryTry({forget: 1}): none, and
    // the room learned forgotten. Gives the knob and the room in force (MB; 0: none)
    // keySystem(name, prefixed): copy-protected videos played by that key system first from now on ('playready',
    // 'widevine', 'ytplayready': YouTube's own PlayReady, a trial's; '' as ever: Widevine, then PlayReady), by the older prefixed interface alone where prefixed is true
    // (after an app start: the browser refuses mixing the two interfaces on one video, either way round, so after
    // a prefixed one keySystem(name) needs an app start too); the choice asked again at the next protected video
    debug.keySystem = keySystemFirst;
    // keysRefused(name): YouTube's licence refused for that key system from now on, as its service refuses one
    // ('widevine', 'playready'; '' none): the player's ladder then takes the next key system (its 'keys' step)
    debug.keysRefused = function (name: string): string {
        licenceTried.refuse = name || '';
        return licenceTried.refuse;
    };
    debug.memoryTry = function (tried: { mb?: number; how?: string; forget?: number } | null): { mb: number; how: string; room: number } {
        memoryTried.mb = tried && tried.mb || 0;
        memoryTried.how = tried && tried.how || 'quota';
        if (tried && tried.forget) {
            forgetRoom();
        }
        return { mb: memoryTried.mb, how: memoryTried.how, room: roomMb() };
    };
    // sabr(id): the formats the signed-in method (SABR) gets for a video and the time it took, or why it failed
    debug.sabr = function (id: string): void {
        debug.reply = null;
        var t0 = Date.now();
        forgetStreams(id);
        sabrStreams(id).then(function (s) {
            debug.reply = { ms: Date.now() - t0, videos: s.videos.map(function (f) { return f.itag; }), audios: s.audios.map(function (t) { return t.format.itag; }) };
        }, function (e) { debug.reply = { ms: Date.now() - t0, error: e }; });
    };
    // section(id): shows a section as the rail does, focused
    // onesieKeys(keep?): Onesie's key sources through the page, whether each gives a key (none shown); keep ('tv',
    // 'android'): that one's kept for the app's next start
    debug.onesieKeys = function (keep?: string): void {
        toReply(keySources(keep));
    };
    debug.section = app.section;
    // autoHide(list?): Settings › Screens › Auto-hide set to list in memory and taken as a choice there is ('sidebar',
    // 'top', 'channels'); with none, what the settings hold taken again (after reloadPrefs: put back as stored)
    debug.autoHide = app.autoHide;
    // innertubeAs(n, endpoint, body): an InnerTube request as the n-th signed-in account
    debug.innertubeAs = function (n: number, endpoint: string, body: { [key: string]: unknown }): void {
        toReply(identities().then(function (got) { return innertubeAs(got.list[n], endpoint, body); }));
    };
    // prefs(), setPref(name, value), reloadPrefs(): read, change and reload the settings (used by tests)
    debug.prefs = prefs;
    debug.setPref = setPref;
    debug.reloadPrefs = reloadPrefs;
    // (a look's part shown without being kept: the TV checks try fonts, colours and icons and leave the settings be)
    debug.tryLook = tryLook;
    // problem(level, kind, text): notes a line for Settings › About › Latest problems (core/problems.ts), as the app does
    debug.problem = problem;
    // noted(): those lines, newest first, warnings too (a TV check's own lines are told from the run's start time: at)
    debug.noted = noted;
    // toast(text, icon): shows a toast
    debug.toast = toast;
    // innertube(endpoint, body): an InnerTube request as the app makes it (signed in)
    debug.innertube = function (endpoint: string, body: { [key: string]: unknown }): void {
        toReply(innertube(endpoint, body));
    };
    // page(browseId, params?): opens a page as OK on its tile does; screen(): the visible view; focused(): the focused
    // tile's video and page
    debug.page = function (browseId: string, params?: string): void {
        app.page(params ? { browseId: browseId, params: params } : { browseId: browseId });
    };
    debug.screen = app.screen;
    debug.focused = function (): unknown {
        var video = app.focused();
        return video ? { id: video.id, page: video.page || null } : null;
    };
}
