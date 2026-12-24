// Trending. YouTube ended its Trending page in 2025 (FEtrending now answers 400, with any params) and put its charts in
// its place. This screen is the charts of the TV's country, a row each: "Trending 20", the daily and the top 100 music
// videos, then the weekly top songs of its languages. The list comes from YouTube Music's Charts page (asked as a
// guest, as YouTube Music's site, on youtube.com); each chart is a playlist of YouTube's Charts channel, asked as any
// playlist page.

import { HttpError } from '../core/http.js';
import { noteFailed } from './failures.js';
import { get, page, Rows, Shelf, text } from './feed.js';
import { prefs } from './prefs.js';
import { postYouTubeText, tvClient, youtubeLanguage } from './youtube.js';

var BROWSE = 'https://www.youtube.com/youtubei/v1/browse?prettyPrint=false';
var CLIENT = { clientName: 'WEB_REMIX', clientVersion: '1.20251210.01.00' };
var CLIENT_NAME = '67';
/** A chart's playlist page (Trending 20's id is of another kind than the others') */
var CHART = /^VL/;
/** Rows at most (each is one request) */
var MAX = 8;

/** The charts, a row each, in the Charts page's order; a chart that fails is left out */
export function trending(): Promise<Rows> {
    return tvClient().then(function (t) {
        var client = { clientName: CLIENT.clientName, clientVersion: CLIENT.clientVersion, hl: youtubeLanguage(), gl: t.context.client.gl || 'US' };
        // (the page's own country menu: gl alone it passes over for the connection's country)
        return postYouTubeText(BROWSE, { context: { client: client }, browseId: 'FEmusic_charts',
            formData: prefs().country ? { selectedValues: [prefs().country] } : undefined },
            { 'X-YouTube-Client-Name': CLIENT_NAME, 'X-YouTube-Client-Version': CLIENT.clientVersion });
    }).then(function (reply) {
        return Promise.all(chartsOf(JSON.parse(reply)).slice(0, MAX).map(function (c) {
            return page({ browseId: c.id }).then(function (rows) {
                var s = rows.shelves[0];
                return s && s.videos.length ? { title: c.title, videos: s.videos, next: s.next } as Shelf : null;
            }, function () { return null; });
        }));
    }, function (e: HttpError) {
        noteFailed('charts', e);
        throw e;
    }).then(function (shelves) {
        return { title: '', shelves: shelves.filter(function (s) { return !!s; }) as Shelf[], next: '' };
    });
}

/** The charts' playlists on the Charts page, once each */
function chartsOf(reply: any): { id: string; title: string }[] {
    var found: { id: string; title: string }[] = [];
    (function walk(v: any): void {
        if (v && typeof v === 'object') {
            var item = v.musicTwoRowItemRenderer;
            var id = item && get(item, 'navigationEndpoint', 'browseEndpoint', 'browseId');
            if (id && CHART.test(id) && !found.some(function (f) { return f.id === id; })) {
                found.push({ id: id, title: text(item.title) });
                return;
            }
            for (var k in v) {
                walk(v[k]);
            }
        }
    })(reply);
    return found;
}
