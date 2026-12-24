// A tile's menu, as YouTube's TV app shows it on a long OK (Play, Save to
// Watch later, Go to channel, Not interested, ...), with YouTube's command
// for each item. Channel and search tiles carry their menu
// (showMenuCommand); Home tiles fetch it as a "context menu" panel
// (get_panel with the tile's params). A tile without one gets Play and the
// saves. One item's command may hold several (commandExecutorCommand).

import { first, get, handleOf, itemsOf, MenuItem, menuParts, text, Video } from './feed.js';
import { tr } from '../core/i18n.js';
import { Keeper } from './kept-pages.js';
import { innertube } from './youtube.js';

/** Fetched menus, cached for a while */
var menus = new Keeper<MenuItem[]>(5 * 60 * 1000, 8, true, true);

/** YouTube's command adding video id to Watch later */
export function watchLaterAdd(id: string): any {
    return { playlistEditEndpoint: { playlistId: 'WL', actions: [{ addedVideoId: id, action: 'ACTION_ADD_VIDEO' }] } };
}

/** YouTube's command taking video id off Watch later again */
export function watchLaterRemove(id: string): any {
    return { playlistEditEndpoint: { playlistId: 'WL', actions: [{ removedVideoId: id, action: 'ACTION_REMOVE_VIDEO_BY_VIDEO_ID' }] } };
}

/** A video tile's menu (from its long-press command; without one: Play and the saves) */
export function tileMenu(video: Video): Promise<MenuItem[]> {
    // Its items as parsed (feed.ts menuOf, in JSON; rows kept by an older build carry objects, maybe YouTube's whole
    // command)
    var kept = typeof video.menu === 'string' ? JSON.parse(video.menu) : video.menu;
    var press = kept && kept.items ? kept : menuParts(kept);
    if (press && press.items) {
        return Promise.resolve(press.items);
    }
    var panel = first(press, 'showEngagementPanelEndpoint');
    var tag = get(panel, 'identifier', 'tag');
    if (tag) {
        // Cached, so reopening the same menu is instant
        var params = decodeURIComponent(get(panel, 'globalConfiguration', 'params') || '');
        return menus.get(tag + '|' + params, function () {
            return innertube('get_panel', { panelId: tag, params: params }).then(itemsOf);
        });
    }
    return Promise.resolve([
        { title: tr('Play'), command: { watchEndpoint: { videoId: video.id } } },
        { title: tr('Save to Watch later'), command: watchLaterAdd(video.id) },
        { title: tr('Save to playlist'), command: { addToPlaylistEndpoint: { videoId: video.id } } }
    ]);
}

/** The channel a tile's menu items go to (AiSList's report: api/channel.ts channelHandle): the id and handle of one
 * browse endpoint to a channel (UC…; its handle the address YouTube gives it, canonicalBaseUrl "/@name", '' none),
 * the one under name's title where there are several (a video of two channels lists each by its name), else the
 * first; '' each where none */
export function channelIn(items: MenuItem[], name: string): { id: string; handle: string } {
    var found: { id: string; handle: string } | null = null;
    (function walk(v: any, title: string): boolean {
        if (!v || typeof v !== 'object') {
            return false;
        }
        title = text(v.title) || title;
        if (typeof v.browseId === 'string' && /^UC/.test(v.browseId)) {
            var c = { id: v.browseId as string, handle: handleOf(v.canonicalBaseUrl) };
            found = found || c;
            if (title === name) {
                found = c;
                return true;
            }
        }
        for (var key in v) {
            if (walk(v[key], title)) {
                return true;
            }
        }
        return false;
    })(items, '');
    return found || { id: '', handle: '' };
}
