// Library: its rows as YouTube gives them, spaced as in YouTube's TV app (metrics.library), the look in
// themes/<id>.css (by-library). YouTube's first row of pages without a picture (History, Watch Later, Playlists, Music,
// Movies, …) is left out: the sidebar has History, Watch later and Playlists of their own.

import { setShown, standsBy, h } from '../core/dom.js';
import { View } from '../core/view.js';
import { Rows, Video } from '../api/feed.js';
import { metrics } from '../ui/theme.js';
import { copied } from './tiles.js';
import { FeedHost, FeedOptions, FeedTexts, FeedView } from './videos.js';

export class LibraryView extends FeedHost implements View {
    el: HTMLElement;

    /** load: YouTube's rows; open: OK on a tile */
    constructor(load: () => Promise<Rows | null>, texts: FeedTexts, open: (video: Video, shorts?: Video[]) => void, opts: FeedOptions) {
        super();
        this.el = h('div', 'by-library');
        var kept = opts.kept;
        opts.kept = kept && function () {
            var k = kept!();
            return k && { rows: withoutCards(k.rows), same: k.same };
        };
        // Row spacing as in YouTube's Library
        opts.spacing = metrics().library;
        this.feed = new FeedView(function () {
            return load().then(function (rows) { return rows && withoutCards(rows); });
        }, texts, open, opts);
        this.el.appendChild(this.feed.el);
        setShown(this.el, false);
    }

    show(rest?: boolean): void {
        standsBy(this.el, false);
        setShown(this.el, true);
        this.feed.show(rest);
    }

    hide(): void {
        standsBy(this.el, false);
        setShown(this.el, false);
        this.feed.hide();
    }

    /** Out of sight but kept drawn (false: no rows yet, hidden) */
    standBy(): boolean {
        var kept = this.feed.keep();
        setShown(this.el, kept);
        standsBy(this.el, kept);
        return kept;
    }

    setFocused(focused: boolean): void {
        this.feed.setFocused(focused);
    }

    focusedVideo(): Video | null {
        return this.feed.focusedVideo();
    }

    focusedRow(): Video[] {
        return this.feed.focusedRow();
    }

    onKey(code: number): boolean {
        return this.feed.onKey(code);
    }
}

/** The rows without the first when it is YouTube's row of pages without a picture */
function withoutCards(rows: Rows): Rows {
    var first = rows.shelves[0];
    return first && !first.title && first.videos.every(function (v) { return !!v.page && !v.image; }) ?
        copied(rows, { shelves: rows.shelves.slice(1) }) : rows;
}
