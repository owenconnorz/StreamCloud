// The videos the player plays in order (a mix, a phone's list, a playlist's page): Next, Previous and what comes at
// the end. A playlist's queue knows the playlist (its name and videos, for the player to show) and asks for more of it
// as it nears its end. A Mix tile's queue begins with its first song alone and grows with each song's details, asked
// with the mix named (api/watch.ts watchIn): YouTube answers with the mix's twenty from that song on (seen 2026-12-17,
// its TV client: a mix holds about two dozen songs), so no request is added for it.

import { PlaylistInfo, Video, videoOf } from '../api/feed.js';
import { watchIn } from '../api/watch.js';

/** A playlist's queue asks for more this many videos before its end */
var NEAR = 3;

/** Videos played in order (a mix, a phone's list) for Next, Previous and the end; at: the index playing (-1: before
 * the first) */
export class ListQueue {
    at: number;
    /** The playlist it plays (null: a mix, a phone's list) */
    playlist: PlaylistInfo | null = null;
    /** Called as it nears its end (a playlist's page loads more: add) */
    onNear: (() => void) | null = null;
    /** Called with what the details of the video playing, its own, brought of its list (WatchInfo.queue: a mix grows
     * by it, mixQueue) */
    onInfo: ((found: { title: string; videos: Video[] }) => void) | null = null;

    /** ids in order, starting at id (if absent: before the first); wrap: back to the first after the last */
    constructor(public ids: string[], id: string, private wrap?: boolean) {
        this.at = ids.indexOf(id);
    }

    next(): Video | null {
        return this.to(this.after());
    }

    /** The next video (null: none), without moving */
    peek(): Video | null {
        var i = this.after();
        return i < this.ids.length ? videoOf(this.ids[i]) : null;
    }

    /** The index after the current one (0 after the last when wrapping) */
    private after(): number {
        return this.wrap && this.at + 1 >= this.ids.length ? 0 : this.at + 1;
    }

    previous(): Video | null {
        return this.to(this.at - 1);
    }

    /** Plays on from video id where it is in the queue (false: not in it) */
    goTo(id: string): boolean {
        return !!this.to(this.ids.indexOf(id));
    }

    /** Only the videos in kept stay (others gone from the list: deleted), the one playing in any case, still playing */
    keep(kept: { [id: string]: boolean }): void {
        var now = this.at >= 0 ? this.ids[this.at] : '';
        this.ids = this.ids.filter(function (id) { return kept[id] || id === now; });
        this.at = now ? this.ids.indexOf(now) : this.at;
    }

    /** More videos at the end (a playlist's next part; those queued already are left out) */
    add(ids: string[]): void {
        var have: { [id: string]: boolean } = {};
        this.ids.forEach(function (id) { have[id] = true; });
        this.ids = this.ids.concat(ids.filter(function (id) { return !have[id]; }));
    }

    /** Near its end: asks for more */
    ask(): void {
        if (this.onNear && this.ids.length - 1 - this.at < NEAR) {
            this.onNear();
        }
    }

    /** Move to index i and return its video (null: out of range) */
    private to(i: number): Video | null {
        if (i < 0 || i >= this.ids.length) {
            return null;
        }
        this.at = i;
        this.ask();
        return videoOf(this.ids[i]);
    }
}

/** A Mix tile's queue: video (its first song) alone until the songs come, mix its list's id; a playlist for the player
 * to show (the list at the side, the watch page's row), named as the tile until YouTube names it. Each song's details
 * are asked with the mix named; what they bring from that song on is put at the end where not queued yet, the
 * playlist given it and YouTube's name, its views told (onInfo) */
export function mixQueue(video: Video, mix: string): ListQueue {
    var q = new ListQueue([video.id], video.id);
    var listeners: (() => void)[] = [];
    var list: PlaylistInfo = {
        title: video.title, count: 0, videos: [video], id: mix,
        listen: function (fn: () => void): () => void {
            listeners.push(fn);
            return function () {
                listeners = listeners.filter(function (one) { return one !== fn; });
            };
        }
    };
    q.playlist = list;
    q.onInfo = function (found): void {
        // (the tile stands for its first song until the song's own entry comes: its title and picture, not the mix's)
        var first = list.videos[0] === video ? found.videos.filter(function (v) { return v.id === video.id; })[0] : undefined;
        // (each song once: one queued already, or twice in the answer, is left out)
        var seen: { [id: string]: boolean } = {};
        q.ids.forEach(function (id) { seen[id] = true; });
        var fresh = found.videos.filter(function (v) {
            var unseen = !seen[v.id];
            seen[v.id] = true;
            return unseen;
        });
        var name = found.title || list.title;
        if (!fresh.length && !first && name === list.title) {
            return;
        }
        var ids = fresh.map(function (v) { return v.id; });
        q.ids = q.ids.concat(ids);
        watchIn(ids, mix);
        list.videos = (first ? [first].concat(list.videos.slice(1)) : list.videos).concat(fresh);
        list.title = name;
        listeners.slice().forEach(function (fn) { fn(); });
    };
    watchIn([video.id], mix, true);
    return q;
}
