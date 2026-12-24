// A video tile's menu (api/menu.ts) in the side panel, opened by holding OK
// on the tile, as in YouTube's TV app. Items are shown as YouTube sends them;
// OK runs an item's commands: play, open a page (Go to channel), save to
// Watch later, open Save to (playlists, over the menu), or send feedback
// (Not interested, Don't recommend channel, Remove from watch history),
// then shows YouTube's message (or a short fallback). A removed video's
// tile disappears at once. What YouTube asks about first (Don't recommend
// channel: "We won't recommend videos from this channel to you again") is
// asked over the menu, its Confirm running it and its Go back returning.

import { PROBLEM, toast } from './toast.js';
import { tr } from '../core/i18n.js';
import { dearrowTitle } from '../api/dearrow.js';
import { Ask, ASKED_FIRST, askIn, commandsOf, MenuItem, Page, pageOf, toastOf, Video } from '../api/feed.js';
import { download, downloadOf, hasDownloads, removeDownload } from '../api/downloads.js';
import { tileMenu } from '../api/menu.js';
import { run } from '../api/watch.js';
import { openSaveTo } from './account.js';
import { signedIn } from './logo.js';
import { PanelLine, SidePanel } from './side-panel.js';

export interface TileMenuActions {
    play(video: Video): void;
    open(page: Page): void;
    /** The video was removed (from History, recommendations or a playlist): drop its tile now */
    removed(video: Video): void;
    /** YouTube refused the removal: restore the tile (refetch the screen) */
    kept(video: Video): void;
    /** The tile is in a named row on Home (its name): its menu ends with Hide rows named so (api/filters.ts) */
    hideRow?: { name: string; hide: () => void };
    /** The tile's row from it on, to play as a queue: its menu begins with Play all from here */
    playAll?: () => void;
    /** The line adding the tile's channel (its page, from YouTube's Go to channel) to the sidebar, or removing it (null:
     * none) */
    pin?: (channel: Page | null) => PanelLine | null;
    /** The tile's channel (its name) on a filtered screen but its own page: its menu ends with Hide videos from it */
    hideChannel?: { name: string; hide: () => void };
    /** The tile's channel (its name) while Settings › Add-ons › AiSList is on: its menu ends with Mark as an AI channel,
     * or, one counted as made with AI (listed), Always show it */
    aiChannel?: { name: string; listed: boolean; act: () => void };
}

/** Opens the video's menu in the panel ("Loading" until YouTube replies) */
export function openTileMenu(panel: SidePanel, video: Video, actions: TileMenuActions): void {
    var hide = actions.hideRow;
    var channel = actions.hideChannel;
    var ai = actions.aiChannel;
    panel.openAsked(dearrowTitle(video.id, video.title) || tr('Video'), tileMenu(video), function (items) {
        var lines: PanelLine[] = items.map(function (item) {
            // (what YouTube asks about first, Don't recommend channel: its question, read once)
            var ask = askIn(item.command, ASKED_FIRST);
            return { label: item.title, stay: saves(item) || !!ask, action: function () { act(panel, video, item, actions, ask); } };
        });
        if (actions.playAll) {
            lines.unshift({ label: tr('Play all from here'), action: actions.playAll });
        }
        // (a guest's: YouTube's menu has no Save signed out; the playlists kept on the TV, api/local-lists.ts)
        if (!video.page && !signedIn()) {
            lines.push({ label: tr('Save to playlist'), stay: true, action: function () { openSaveTo(panel, video, true); } });
        }
        if (hasDownloads() && !video.page && !video.movie && !video.live && !video.upcoming) {
            lines = lines.concat(downloadLines(video));
        }
        var pin = actions.pin ? actions.pin(channelIn(items)) : null;
        if (pin) {
            lines.push(pin);
        }
        if (hide) {
            lines.push({ label: tr('Hide rows named "{1}"', hide.name), action: hide.hide });
        }
        if (channel) {
            lines.push({ label: tr('Hide videos from {1}', channel.name), action: channel.hide });
        }
        if (ai) {
            lines.push({ label: ai.listed ? tr('Always show videos from {1}', ai.name) : tr('Mark {1} as an AI channel', ai.name), action: ai.act });
        }
        return lines;
    }, tr('the menu'));
}

/** Download, or what is to be done with the one there is */
function downloadLines(video: Video): PanelLine[] {
    var d = downloadOf(video.id);
    var start: PanelLine = { label: tr('Download'), action: function () {
        download(video).then(function (said) {
            toast(said || tr('Downloading: see Downloads in the sidebar'), said ? undefined : 'download', said ? PROBLEM : undefined);
        });
    } };
    if (!d) {
        return [start];
    }
    var away: PanelLine = { label: d.state === 'done' || d.state === 'failed' ? tr('Remove download') : tr('Cancel download'), action: function () { removeDownload(video.id); } };
    return d.state === 'failed' ? [start, away] : [away];
}

/** The channel's page an item of the menu opens (Go to channel; null: none) */
function channelIn(items: MenuItem[]): Page | null {
    for (var i = 0; i < items.length; i++) {
        var all = commandsOf(items[i].command);
        for (var j = 0; j < all.length; j++) {
            var page = pageOf(all[j]);
            if (page && page.browseId.indexOf('UC') === 0) {
                return { browseId: page.browseId };
            }
        }
    }
    return null;
}

/** The video id a command opens Save to for, or '': a tile menu's addToPlaylistEndpoint, or the context
 * menu's add-to-playlist overlay */
function savesFor(c: any): string {
    var overlay = c.openClientOverlayAction;
    return c.addToPlaylistEndpoint ? c.addToPlaylistEndpoint.videoId || '' :
        overlay && overlay.type === 'CLIENT_OVERLAY_TYPE_ADD_TO_PLAYLIST' ? overlay.context || '' : '';
}

/** Whether an item opens Save to (the panel stays, the playlists open over it) */
function saves(item: MenuItem): boolean {
    return commandsOf(item.command).some(function (c) { return !!savesFor(c); });
}

/** Runs an item's commands in order; one that asks first (ask: api/feed.ts askIn; its own command is only the
 * question, so Don't recommend channel did nothing, the tile staying): its question over the menu (the panel stays),
 * run by its yes */
function act(panel: SidePanel, video: Video, item: MenuItem, actions: TileMenuActions, ask?: Ask | null): void {
    if (ask) {
        var yes = { title: ask.yes, command: ask.command };
        var lines: PanelLine[] = [{ label: ask.yes, action: function () { act(panel, video, yes, actions); } },
            { label: ask.no, back: true, action: function () { return undefined; } }];
        panel.push(ask.title, ask.subtitle ? [{ label: ask.subtitle, plain: true, heading: true } as PanelLine].concat(lines) : lines, ask.subtitle ? 1 : 0);
        return;
    }
    var said = toastOf(item.command);
    commandsOf(item.command).forEach(function (c) {
        var saveId = savesFor(c);
        if (c.watchEndpoint) {
            var id = c.watchEndpoint.videoId || video.id;
            // Keep the movie flag for the same video: movies play only in YouTube's player
            actions.play({ id: id, title: video.title, channel: video.channel, length: '', info: '', start: video.start, movie: id === video.id && video.movie });
        } else if (c.browseEndpoint) {
            actions.open(pageOf(c) as Page);
        } else if (saveId) {
            openSaveTo(panel, saveId === video.id ? video : { id: saveId, title: '', channel: '', length: '', info: '' }, true);
        } else if (c.playlistEditEndpoint || c.feedbackEndpoint) {
            var out = !!c.feedbackEndpoint || /ACTION_REMOVE/.test(JSON.stringify(c.playlistEditEndpoint));
            if (out) {
                actions.removed(video);
            }
            run(c).then(function () {
                toast(said || (c.feedbackEndpoint ? tr('Done: YouTube will show fewer like this') : tr('Saved')), 'check');
            }, function () {
                toast(tr('YouTube did not take that.'), undefined, PROBLEM);
                if (out) {
                    actions.kept(video);
                }
            });
        }
    });
}
