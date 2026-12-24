// Videos kept on the TV to watch with no internet (issue #70), on Android alone: the shell fetches the files and
// keeps them (android/.../Downloads.java), and its own player reads them from the device. This side picks what to
// fetch, asks new addresses where the old ones ran out, and answers for a video that is there whole in place of
// YouTube (api/streams.ts keep). Always fetched as a guest: an account's streams come by SABR, with no address of
// their own, so a video only an account plays (members, an age check) is not downloaded.

import { tr } from '../core/i18n.js';
import { android, nativeLayer } from '../core/platform.js';
import { quiet } from '../core/problems.js';
import { pageToken } from '../core/store.js';
import { clock } from '../core/time.js';
import { Rows, thumbnail, Video } from './feed.js';
import { prefs } from './prefs.js';
import { AudioTrack, forgetStreams, Format, pickFormat, preferred, SoundFormats, soundOf, startTrack, Streams, streams } from './streams.js';

/** What a download is kept with, for its tile and its start with no line */
interface Info {
    title: string;
    channel: string;
    channelId: string;
    description: string;
    line: string;
    music?: string;
}

/** A download as the shell tells it. stale: its addresses ran out, new ones are to be asked */
export interface Download {
    id: string;
    state: 'queued' | 'loading' | 'stale' | 'failed' | 'done';
    got: number;
    size: number;
    picture: string;
    info: Info;
    /** Its formats as picked, each with the address of its file here */
    video: Format;
    audio: Format;
}

var list: Download[] = [];
/** Asks for new addresses without a byte more since: each waits longer than the one before */
var tries: { [id: string]: { got: number; n: number; waiting: boolean } } = {};
var RETRY_MS = 60000;

/** Whether this app keeps videos (an Android shell that has it) */
export function hasDownloads(): boolean {
    var shell = android();
    return !!(shell && shell.downloads);
}

/** The downloads read, and heard from then on: changed is told where what their tiles say is another */
export function hearDownloads(changed: () => void): void {
    var shell = android();
    if (!shell || !shell.downloads) {
        return;
    }
    (window as unknown as { meetubeDownloads?: (all: Download[]) => void }).meetubeDownloads = function (all) {
        var before = list.map(said).join();
        take(all);
        if (before !== list.map(said).join()) {
            changed();
        }
    };
    take(JSON.parse(shell.downloads(pageToken()) || '[]') as Download[]);
}

function take(all: Download[]): void {
    list = all;
    list.forEach(function (d) {
        if (d.state === 'stale') {
            renew(d);
        }
    });
}

export function downloadOf(id: string): Download | null {
    return list.filter(function (d) { return d.id === id; })[0] || null;
}

/** Starts video's download; how it went: '' taken, else what to tell the viewer */
export function download(video: Video): Promise<string> {
    return streams(video.id).then(function (s) {
        return hand(video.id, s, video.title, video.info);
    }).then(null, function (e) {
        quiet('downloads', video.id + ': not downloaded')(e);
        return tr('This video can\'t be downloaded');
    });
}

export function removeDownload(id: string): void {
    delete tries[id];
    android()!.removeDownload!(id, pageToken());
}

/** Gives the shell the formats of s to fetch; was: a download under way, whose own formats go on */
function hand(id: string, s: Streams, title: string, line: string, was?: Download): string {
    var same = function (all: Format[], f: Format): Format | undefined {
        return all.filter(function (a) { return a.itag === f.itag && a.lmt === f.lmt && a.xtags === f.xtags; })[0];
    };
    var track = s.audios.length ? startTrack(s.audios) : null;
    var video = was && same(s.every, was.video) || pickFormat(preferred(s.videos), prefs().downloadQuality);
    // (AAC where it has it: the one sound that also plays at another pace)
    var audio = was && same(allSounds(s.audios), was.audio) || track && (track.sounds.aac || track).format;
    if (s.live || !video || !audio || !video.url || !audio.url || !(video.length > 0 && audio.length > 0)) {
        return tr('This video can\'t be downloaded');
    }
    var info: Info = { title: s.title || title, channel: s.channel, channelId: s.channelId || '', description: s.description, line: line, music: s.music };
    var answer = android()!.download!(JSON.stringify({ id: id, info: info, picture: thumbnail(id), video: video, audio: audio }), pageToken());
    return !answer ? '' : answer === 'space' ? tr('Not enough space on the TV for this video') : tr('This video can\'t be downloaded');
}

function allSounds(audios: AudioTrack[]): Format[] {
    var out: Format[] = [];
    audios.forEach(function (t) {
        for (var sound in t.sounds) {
            out.push(t.sounds[sound].format);
        }
    });
    return out;
}

/** New addresses for a download whose own ran out, at once where it got on since the last ones, else later and later
 * (no line, or YouTube refusing the media past a point) */
function renew(d: Download): void {
    var t = tries[d.id] || (tries[d.id] = { got: -1, n: 0, waiting: false });
    if (t.waiting) {
        return;
    }
    t.n = d.got > t.got ? 0 : t.n + 1;
    t.got = d.got;
    t.waiting = true;
    setTimeout(function () {
        var now = downloadOf(d.id);
        if (tries[d.id] !== t || !now || now.state !== 'stale') {
            t.waiting = false;
            return;
        }
        forgetStreams(d.id);
        streams(d.id).then(function (s) {
            t.waiting = false;
            // (removed meanwhile: not begun again)
            if (tries[d.id] === t && downloadOf(d.id) && hand(d.id, s, d.info.title, d.info.line, d)) {
                renew(d);
            }
        }, function () {
            t.waiting = false;
            if (tries[d.id] === t) {
                renew(d);
            }
        });
    }, Math.min(30, t.n) * RETRY_MS);
}

/** What a download's tile says of it ('' whole) */
function said(d: Download): string {
    return d.id + (d.state === 'done' ? '' : d.state === 'loading' ? tr('Downloading {1}%', percent(d)) : d.state);
}

function percent(d: Download): number {
    return d.size > 0 ? Math.floor(100 * d.got / d.size) : 0;
}

/** The Downloads screen, newest first */
export function downloadRows(): Rows {
    return { title: '', next: '', shelves: list.length ? [{ title: '', grid: true, videos: list.slice().reverse().map(function (d): Video {
        return { id: d.id, title: d.info.title, channel: d.info.channel, length: clock(d.video.duration), image: d.picture || undefined,
            info: d.state === 'done' ? d.info.line || tr('Downloaded') : d.state === 'loading' ? tr('Downloading {1}%', percent(d)) :
                d.state === 'failed' ? tr('Download failed') : tr('Waiting to download') };
    }) }] : [] };
}

/** A video that is on the TV whole, as streams its player plays from there (null: it is not, or the app's own video
 * layer, which alone reads them, does not play it now) */
export function savedStreams(id: string): Streams | null {
    var d = list.length ? downloadOf(id) : null;
    var layer = nativeLayer() as { plays(s: Streams): boolean } | undefined;
    if (!d || d.state !== 'done' || !layer || !prefs().nativePlayer) {
        return null;
    }
    var video = d.video;
    var audio = d.audio;
    var sounds: { [sound: string]: SoundFormats } = {};
    sounds[soundOf(audio.mime, audio.channels || 2)] = { format: audio, stable: null, boost: null };
    var s: Streams = { title: d.info.title, channel: d.info.channel, channelId: d.info.channelId, description: d.info.description, music: d.info.music,
        videos: [video], every: [video], under: '', audios: [{ id: '', name: tr('Original'), original: true, format: audio, stable: null, sounds: sounds }],
        captions: [], translations: null, sabr: null, short: false, hasHdr: false, hasUpscaled: false, only: true, storyboard: null, live: null };
    return layer.plays(s) ? s : null;
}
