// A guest's own subscriptions and playlists, kept on the TV (meetube.v1.youtube.localLists): nobody signed in, the
// Subscribe buttons and Save to keep them here, and Subscriptions and Library show them (main.ts guestFeeds). An
// account's are YouTube's: none of these are shown or changed while one is signed in.

import { tr } from '../core/i18n.js';
import { load, save } from '../core/store.js';
import { signedIn } from '../ui/logo.js';
import { Rows, Video } from './feed.js';
import { SaveOption, Subscribe } from './watch.js';

var KEY = 'youtube.localLists';

export interface LocalChannel {
    id: string;
    title: string;
    avatar: string;
}

export interface LocalPlaylist {
    id: string;
    title: string;
    videos: Video[];
}

interface Lists {
    channels: LocalChannel[];
    playlists: LocalPlaylist[];
}

var lists: Lists | null = null;

function kept(): Lists {
    if (!lists) {
        var got = load<Lists>(KEY);
        lists = {
            channels: got && Array.isArray(got.channels) ? got.channels : [],
            playlists: got && Array.isArray(got.playlists) && got.playlists.length ? got.playlists : [{ id: 'local:later', title: '', videos: [] }]
        };
    }
    return lists;
}

function keep(): void {
    save(KEY, kept());
}

export function localChannels(): LocalChannel[] {
    return kept().channels;
}

export function localPlaylists(): LocalPlaylist[] {
    return kept().playlists;
}

/** A guest's Subscribe for a channel, kept on the TV (null: an account is signed in, or no channel). Its commands are
 * local (ui/account.ts apply runs them here); on carries YouTube's shape too, as the buttons read the channel by it */
export function guestSubscribe(id: string, title: string, avatar: string): Subscribe | null {
    if (!id || signedIn()) {
        return null;
    }
    var set = function (on: boolean): void {
        var all = kept().channels.filter(function (c) { return c.id !== id; });
        kept().channels = on ? [{ id: id, title: title, avatar: avatar }].concat(all) : all;
        keep();
    };
    return {
        subscribed: kept().channels.some(function (c) { return c.id === id; }),
        on: { subscribeEndpoint: { channelIds: [id] }, local: function () { set(true); } },
        off: { unsubscribeEndpoint: { channelIds: [id] }, local: function () { set(false); } },
        bell: [],
        bellAt: -1
    };
}

/** A guest's playlists to save video to (Save to), ticked where it is in them: the first is Watch later */
export function localSaveOptions(video: Video): SaveOption[] {
    return kept().playlists.map(function (p) {
        var change = function (on: boolean): void {
            var all = kept().playlists;
            p.videos = p.videos.filter(function (v) { return v.id !== video.id; });
            if (on) {
                p.videos.unshift(video);
            }
            // (a named playlist emptied goes; one saved to again, its option still in the panel, comes back)
            if (p !== all[0] && !p.videos.length) {
                kept().playlists = all.filter(function (q) { return q !== p; });
            } else if (all.indexOf(p) < 0) {
                all.push(p);
            }
            keep();
        };
        return { id: p.id, title: p.title || tr('Watch later'), saved: p.videos.some(function (v) { return v.id === video.id; }),
            add: { local: function () { change(true); } }, remove: { local: function () { change(false); } } };
    });
}

/** A guest's new playlist named title, video saved to it */
export function newLocalPlaylist(title: string, video: Video): void {
    kept().playlists.push({ id: 'local:' + Date.now(), title: title, videos: [video] });
    keep();
}

/** A guest's Watch later */
export function localLater(): Rows {
    return { title: '', next: '', shelves: [{ title: '', videos: kept().playlists[0].videos.slice(), grid: true }] };
}

/** Library for a guest: a row for each playlist that has videos */
export function localLibrary(): Rows {
    return {
        title: '', next: '',
        shelves: kept().playlists.filter(function (p) { return p.videos.length; }).map(function (p) {
            return { title: p.title || tr('Watch later'), videos: p.videos.slice() };
        })
    };
}
