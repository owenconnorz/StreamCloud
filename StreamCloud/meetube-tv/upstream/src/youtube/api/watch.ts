// The data for the app's watch page (player/watch-page.ts), from YouTube's /next
// as its TV app requests it (signed in): title, channel (name, picture, page,
// subscribers), views, age, likes, related videos (untitled shelves merged into
// one list), the next video, the comments token, and the account's buttons (like
// and dislike, subscribe with the bell's choices). Comments come 20 at a time;
// the save-to-playlist list says whether the video is in each. The buttons send
// the commands YouTube's reply gives for them (run()), as its TV app does.

import { guestSubscribe } from './local-lists.js';
import { noteLabel } from './aislist.js';
import { knownAvatar, noteAvatar } from './avatars.js';
import { all, commandsOf, first, get, handleOf, nextOf, Page, pageOf, picture, rowsOf, text, Video } from './feed.js';
import { forgetKept, Keeper } from './kept-pages.js';
import { offThread, offThreadJson } from './off-thread.js';
import { forgetPages } from './page-store.js';
import { innertube, innertubeText, objectAt } from './youtube.js';

export interface WatchInfo {
    title: string;
    channel: string;
    /** The channel's page (null: unknown), its handle where YouTube's address for it names one ("@name"; '' none), its
     * picture, "1.25M subscribers" */
    channelPage: Page | null;
    channelHandle: string;
    avatar: string;
    subscribers: string;
    /** "23M views", "11y ago", "Published on Nov 10, 2014", "110K" */
    views: string;
    age: string;
    published: string;
    likes: string;
    related: Video[];
    /** The Shorts among the related videos (a row of their own on the watch page where they show: api/filters.ts; none:
     * absent) */
    shorts?: Video[];
    /** Asked for as one of a phone's queue (watchFrom): the queue's name as YouTube words it, how many videos it has,
     * and its videos around this one (some twenty, with their titles) */
    queue?: { title: string; total: number; videos: Video[] };
    /** The video YouTube plays next ('' none) */
    next: string;
    /** Token for the comments ('' none), and their count as YouTube shows it ("25k"; '' none) */
    comments: string;
    commentCount: string;
    /** Like and dislike (null: not allowed): LIKE, DISLIKE or INDIFFERENT, and YouTube's command for each */
    like: { status: string; commands: { [status: string]: any } } | null;
    /** The channel's subscribe button (null: none) */
    subscribe: Subscribe | null;
    /** Its chapters, in order (empty: none) */
    chapters: Chapter[];
    /** A live stream's chat: the token for its first messages ('' none; api/live-chat.ts) */
    chat: string;
    /** The description as YouTube's app shows it, in the language asked ('' none) */
    description: string;
    /** YouTube's boxes under the description, in its order (empty: none) */
    notes: WatchNote[];
    /** YouTube's AI label (aiOf): its word ("AI", in the language asked) and how long its player shows it at the start
     * (ms); absent: none */
    ai?: { text: string; ms: number };
}

/** A box under a video's description, named and worded by YouTube: its AI summary (under: its caution), how the video
 * was made (under: the kind, as "Auto-dubbed") */
export interface WatchNote {
    title: string;
    under: string;
    text: string;
}

/** A chapter of a video: its name, where it begins (s), YouTube's picture of it ('' none) */
export interface Chapter {
    title: string;
    start: number;
    picture: string;
}

export interface Subscribe {
    subscribed: boolean;
    /** YouTube's commands */
    on: any;
    off: any;
    /** The bell's choices while subscribed (All, Personalized, None), and the one chosen (-1: not known) */
    bell: { name: string; command: any }[];
    bellAt: number;
}

/** A playlist the video can be saved to (Watch later first), whether it is in it, and YouTube's commands */
export interface SaveOption {
    /** The playlist's id ("WL": Watch later) */
    id: string;
    title: string;
    saved: boolean;
    add: any;
    remove: any;
}

var LIKES: { [status: string]: string } = { LIKE: 'like/like', DISLIKE: 'like/dislike', INDIFFERENT: 'like/removelike' };

/** The commands the app sends: the InnerTube endpoint and body each makes of its fields */
var REQUESTS: { [command: string]: (e: any) => [string, { [key: string]: unknown }] } = {
    feedbackEndpoint: function (e) { return ['feedback', { feedbackTokens: [e.feedbackToken], isFeedbackTokenUnencrypted: false, shouldMerge: false }]; },
    // One of the account's on/off settings (Settings' History & data)
    setSettingEndpoint: function (e) { return ['account/set_setting', { settingItemId: e.settingItemId, newValue: { boolValue: !!e.boolValue } }]; },
    // A comment's Like or Dislike, on or off
    performCommentActionEndpoint: function (e) { return ['comment/perform_comment_action', { actions: [e.action] }]; },
    likeEndpoint: function (e) { return [LIKES[e.status] || LIKES.INDIFFERENT, { target: e.target, params: e.likeParams || e.dislikeParams || e.removeLikeParams }]; },
    subscribeEndpoint: asIs('subscription/subscribe'),
    unsubscribeEndpoint: asIs('subscription/unsubscribe'),
    modifyChannelNotificationPreferenceEndpoint: asIs('notification/modify_channel_preference'),
    // A live stream's or a premiere's reminder (its waiting screen's Notify me: api/streams.ts Remind)
    addUpcomingEventReminderEndpoint: asIs('notification/add_upcoming_event_reminder'),
    removeUpcomingEventReminderEndpoint: asIs('notification/remove_upcoming_event_reminder'),
    playlistEditEndpoint: asIs('browse/edit_playlist'),
    clearWatchHistoryEndpoint: asIs('history/clear_watch_history'),
    clearSearchHistoryEndpoint: asIs('history/clear_search_history'),
    // History's Pause watch history (its page's button; Settings' is a setting)
    pauseWatchHistoryEndpoint: asIs('history/pause_watch_history'),
    resumeWatchHistoryEndpoint: asIs('history/resume_watch_history')
};

/** A command sent to endpoint with its own fields as the body */
function asIs(endpoint: string): (e: any) => [string, { [key: string]: unknown }] {
    return function (e) {
        var body: { [key: string]: unknown } = {};
        for (var key in e) {
            body[key] = e[key];
        }
        return [endpoint, body];
    };
}

export interface Comment {
    author: string;
    /** "7 years ago" */
    age: string;
    text: string;
    /** "2.7K" ('' none) */
    likes: string;
    replies: number;
    avatar: string;
    pinned: boolean;
    /** Token for its Replies (the comment in full with its buttons, then its replies; '' none) */
    detail: string;
    /** In its Replies: Like and Dislike (on, and YouTube's commands to turn each on and off; null: none) */
    vote: { like: Toggle; dislike: Toggle } | null;
}

/** One of a comment's toggle buttons: on, and YouTube's command for turning it on and for turning it off */
export interface Toggle {
    on: boolean;
    set: any;
    unset: any;
}

export interface Comments {
    list: Comment[];
    /** Token for the next part ('' none) */
    next: string;
    /** "Comment as @…" or "Reply as @…" with the account's picture (YouTube takes them on the phone; null: none) */
    handoff: { text: string; avatar: string } | null;
    /** In Replies: the comment replied to, in full with its buttons (null: a list of comments) */
    focal: Comment | null;
}

/** Cached video details (api/kept-pages.ts), parsed and as reply text (only a few: hundreds of KB each) */
var infos = new Keeper<WatchInfo>(5 * 60 * 1000, 3, true, true);
var nextTexts = new Keeper<string>(5 * 60 * 1000, 3, false, true);

/** The phone's queue the videos play from (cast.ts), by video id: its id. A video of it is asked for with the queue
 * named, and YouTube answers with the queue's videos around it (WatchInfo.queue) in the same reply: the player's
 * playlist gets its titles at no request of its own */
var queued: { [id: string]: string } = {};

/** ids play from the phone's queue listId from now on ('' or none: no queue) */
export function watchFrom(ids: string[], listId: string): void {
    queued = {};
    if (listId) {
        ids.forEach(function (id) { queued[id] = listId; });
    }
}

/** A mix's songs (player/list-queue.ts mixQueue), by video id: its list. Apart from the phone's queue, which casting
 * sends anew at any time (watchFrom): a mix played after a cast is not forgotten by it */
var mixed: { [id: string]: string } = {};
/** The tile rested on, if a Mix tile (main.ts preloadTile): its first song's details are asked ahead as its start will
 * ask them, with the mix named; the next tile rested on takes its place */
var restId = '';
var restList = '';

/** ids play from the mix listId from now on: each one's details are asked with it named, and answered with its songs
 * from that one on. anew: the mix before forgotten first, and the tile rested on (a mix started; a start that is not
 * one: [], '', player/own-player.ts play) */
export function watchIn(ids: string[], listId: string, anew?: boolean): void {
    if (anew) {
        mixed = {};
        restId = '';
    }
    ids.forEach(function (id) { mixed[id] = listId; });
}

/** The tile rested on is video id of the mix list ('' not a Mix tile) */
export function restOn(id: string, list: string): void {
    restId = list ? id : '';
    restList = list;
}

/** The list a video's details are asked with ('' none): the phone's queue it plays from, else its mix */
export function listOf(id: string): string {
    return queued[id] || mixed[id] || (id === restId ? restList : '');
}

/** The phone's queue around video id (its details asked for with the queue named), for the titles of the queue's
 * other videos: not through the keepers above, whose few places hold the video playing's details */
export function queueAround(id: string): Promise<WatchInfo> {
    var list = queued[id];
    return list ? offThread(innertubeText('next', { videoId: id, playlistId: list }), 'watch', watchInfoOf) : Promise.reject(new Error('no queue'));
}

/** A video's details by themselves, not kept (the title of a video of a phone's queue that the phone does not name:
 * cast.ts; through the keepers above it would push out the video playing's) */
export function videoAlone(id: string): Promise<WatchInfo> {
    return offThread(innertubeText('next', { videoId: id }), 'watch', watchInfoOf);
}

/** What a video's details are kept under: its id, with its queue's (asked for without it, the reply has no queue) */
function keyOf(id: string): string {
    var list = listOf(id);
    return list ? id + ' ' + list : id;
}

/** A video's watch page details; notes its channel's picture. The reply is usually fetched earlier (for the channel
 * picture, on tile focus or a start); it is parsed off the main thread, since a start runs meanwhile (here, parsing
 * its 150-200 KB took 30-140 ms) */
export function watchInfo(id: string): Promise<WatchInfo> {
    // Kept as the worker's JSON: each caller parses its own copy once
    return infos.getJson(keyOf(id), function () { return offThreadJson(nextText(id), 'watch', watchInfoOf); }).then(function (info) {
        noteAvatar(info.channel, info.avatar);
        // (a guest's Subscribe: kept on the TV, api/local-lists.ts)
        info.subscribe = guestSubscribe(info.channelPage ? info.channelPage.browseId : '', info.channel, info.avatar) || info.subscribe;
        // (YouTube's AI label kept for its tile: Settings › Add-ons › AiSList hides or marks such videos)
        if (info.ai) {
            noteLabel(id);
        }
        return info;
    });
}

/** A video's channel picture ('' none; noted in the size the loading indicator uses), read from the /next reply
 * without parsing it all (cheap during a start) */
export function channelPicture(id: string): Promise<string> {
    return nextText(id).then(function (reply) {
        var owner = objectAt(reply, '"videoOwnerRenderer":') || {};
        var channel = text(owner.title);
        var avatar = picture(owner.thumbnail);
        noteAvatar(channel, avatar);
        return knownAvatar(channel) || avatar;
    });
}

/** A video's likes as YouTube writes them ('' none), read from the /next reply without parsing it all */
export function likesOf(id: string): Promise<string> {
    return nextText(id).then(function (reply) {
        return text(get(objectAt(reply, '"likeButtonRenderer":'), 'likeCountText'));
    });
}

/** A video's /next reply as its text */
function nextText(id: string): Promise<string> {
    var list = listOf(id);
    return nextTexts.get(keyOf(id), function () { return innertubeText('next', list ? { videoId: id, playlistId: list } : { videoId: id }); });
}

/** A part of the comments (via: the endpoint their token is for: a video's 'next', a Short's 'browse') */
export function comments(token: string, via: string): Promise<Comments> {
    return innertube(via, { continuation: token }).then(commentsOf);
}

/** Recent saves made here (key "video playlist": saved or not, and when), applied over YouTube's list for a while,
 * since YouTube returns the old state for some seconds after a change */
var recent: { [key: string]: { saved: boolean; at: number } } = {};
var RECENT_MS = 60000;
/** The last fetched playlist list (reused for a while when Save to opens again for the same video) */
var lastSaves: { id: string; options: SaveOption[]; at: number } | null = null;
var SAVES_KEPT_MS = 10 * 60000;

/** The playlists the video can be saved to, with recent saves applied */
export function saveOptions(id: string): Promise<SaveOption[]> {
    var kept = lastSaves && lastSaves.id === id && Date.now() - lastSaves.at < SAVES_KEPT_MS ? lastSaves.options : null;
    var asked = kept ? Promise.resolve(kept) : innertube('playlist/get_add_to_playlist', { videoIds: [id], excludeWatchLater: false }).then(saveOptionsOf);
    return asked.then(function (options) {
        lastSaves = { id: id, options: options, at: kept ? (lastSaves as { at: number }).at : Date.now() };
        options.forEach(function (o) {
            var made = recent[id + ' ' + o.id];
            if (made && Date.now() - made.at < RECENT_MS) {
                o.saved = made.saved;
            }
        });
        return options;
    });
}

/** Records an accepted playlist edit (added or removed) as a recent save, also in the cached list */
function noteEdit(edit: any): void {
    (edit.actions || []).forEach(function (a: any) {
        var id = a.addedVideoId || a.removedVideoId;
        if (id) {
            recent[id + ' ' + edit.playlistId] = { saved: !!a.addedVideoId, at: Date.now() };
            (lastSaves && lastSaves.id === id ? lastSaves.options : []).forEach(function (o) {
                if (o.id === edit.playlistId) {
                    o.saved = !!a.addedVideoId;
                }
            });
        }
    });
}

/** Clears the saves state (on an account change) */
export function forgetSaves(): void {
    lastSaves = null;
    recent = {};
}

/** The account's writes, sent one after another */
var writes: Promise<unknown> = Promise.resolve();

/** Runs task once the writes before it are done, worked or not: two quick presses (like, then unlike) reach YouTube in
 * their order (sent at once, either could be applied last) */
export function inTurn<T>(task: () => Promise<T>): Promise<T> {
    var done = writes.then(task);
    var none = function (): undefined { return undefined; };
    writes = done.then(none, none);
    return done;
}

/** Sends one of YouTube's commands (a like, a subscription, the bell, a stream's reminder, a playlist edit, feedback such
 * as "Not interested", an account setting, clearing a history) as its TV app does. Clears cached replies before and after
 * (they may show the old state), and stored channel pages when a subscription changes. */
export function run(command: any): Promise<unknown> {
    forgetKept();
    var subscription = commandsOf(command).some(function (c: any) {
        return !!(c.subscribeEndpoint || c.unsubscribeEndpoint || c.modifyChannelNotificationPreferenceEndpoint);
    });
    return inTurn(function () { return send(command); }).then(function (r) {
        // Again when done: replies fetched meanwhile may show the old state
        forgetKept();
        if (subscription) {
            forgetPages();
        }
        return r;
    });
}

function send(command: any): Promise<unknown> {
    // A command may hold several (a confirmation's yes, a nudge's button): the supported ones are sent in order
    // (signals and UI updates are left to the app)
    var requests = commandsOf(command).map(requestOf).filter(function (r) { return !!r; }) as (() => Promise<unknown>)[];
    if (!requests.length) {
        return Promise.reject(new Error('not a command the watch page sends'));
    }
    return requests.reduce(function (done: Promise<unknown>, request) { return done.then(request); }, Promise.resolve(undefined));
}

/** The request that sends command (null: unsupported) */
function requestOf(command: any): (() => Promise<unknown>) | null {
    for (var name in REQUESTS) {
        if (command[name]) {
            var asked = REQUESTS[name](command[name]);
            return function () {
                return innertube(asked[0], asked[1]).then(function (r) {
                    if (command.playlistEditEndpoint) {
                        noteEdit(command.playlistEditEndpoint);
                    }
                    return r;
                });
            };
        }
    }
    return null;
}

/** Parses a /next reply */
export function watchInfoOf(reply: any): WatchInfo {
    var results = get(reply, 'contents', 'singleColumnWatchNextResults');
    var meta = first(get(results, 'results'), 'videoMetadataRenderer') || {};
    var owner = get(meta, 'owner', 'videoOwnerRenderer') || {};
    var panels: any[] = (reply && reply.engagementPanels || []).map(function (p: any) { return p.engagementPanelSectionListRenderer || {}; });
    var panel = function (id: string): any { return panels.filter(function (p) { return p.panelIdentifier === id; })[0]; };
    // The description panel's parts, each under its renderer's name
    var described: any[] = get(panel('video-description-ep-identifier'), 'content', 'structuredDescriptionContentRenderer', 'items') || [];
    var part = function (kind: string): any {
        return described.filter(function (item) { return !!(item && item[kind]); }).map(function (item) { return item[kind]; })[0];
    };
    var body = part('expandableVideoDescriptionBodyRenderer');
    var sets = get(results, 'autoplay', 'autoplay', 'sets') || [];
    var buttons = get(reply, 'transportControls', 'transportControlsRenderer', 'buttons');
    var likeButton = first(buttons, 'likeButtonRenderer');
    // The likes as YouTube writes them in the language asked (its like button's count)
    var likes = text(get(likeButton, 'likeCountText'));
    var subscribeButton = first(buttons, 'subscribeButtonRenderer') || first(owner, 'subscribeButtonRenderer');
    // Asked for as one of a queue: the first row under the video is the queue around it (its tiles play from the
    // queue), not related videos (read apart: rows with blank headings are read as one list)
    var list = get(results, 'playlist', 'playlist');
    var rows: any[] = get(results, 'pivot', 'sectionListRenderer', 'contents') || [];
    var inList = get(rows[0], 'shelfRenderer', 'content', 'horizontalListRenderer', 'items', 0, 'tileRenderer', 'onSelectCommand', 'watchEndpoint', 'playlistId');
    var shorts: Video[] = [];
    var playable = function (part: any[]): Video[] {
        var videos: Video[] = [];
        rowsOf({ sectionListRenderer: { contents: part } }).shelves.forEach(function (s) {
            if (s.shorts) {
                shorts = shorts.concat(s.videos);
            } else {
                videos = videos.concat(s.videos.filter(function (v) { return !v.page; }));
            }
        });
        return videos;
    };
    var queue = list && list.playlistId && inList === list.playlistId ? { title: text(list.title), total: +list.totalVideos || 0, videos: playable(rows.slice(0, 1)) } :
        undefined;
    var related = queue ? playable(rows.slice(1)) : playable(rows);
    var info: WatchInfo = {
        title: text(meta.title),
        channel: text(owner.title),
        channelPage: pageOf(owner.navigationEndpoint),
        channelHandle: handleOf(get(owner, 'navigationEndpoint', 'browseEndpoint', 'canonicalBaseUrl')),
        avatar: picture(owner.thumbnail),
        subscribers: text(owner.subscriberCountText),
        views: text(get(meta, 'viewCount', 'videoViewCountRenderer', 'shortViewCount')) || text(get(meta, 'viewCount', 'videoViewCountRenderer', 'viewCount')),
        age: text(meta.dateText),
        published: text(meta.publishedTimeText),
        likes: likes,
        related: related,
        next: get(sets[0], 'nextVideoRenderer', 'maybeHistoryEndpointRenderer', 'endpoint', 'watchEndpoint', 'videoId') ||
            get(sets[0], 'autoplayVideoRenderer', 'autonavEndpointRenderer', 'endpoint', 'watchEndpoint', 'videoId') || '',
        comments: get(panel('comment-item-section'), 'content', 'sectionListRenderer', 'contents', 0, 'itemSectionRenderer', 'continuations', 0,
            'reloadContinuationData', 'continuation') || '',
        commentCount: text(get(panel('comment-item-section'), 'header', 'engagementPanelTitleHeaderRenderer', 'contextualInfo')),
        like: likeOf(likeButton),
        subscribe: subscribeOf(subscribeButton),
        chapters: chaptersOf(reply),
        chat: get(results, 'conversationBar', 'liveChatRenderer', 'continuations', 0, 'reloadContinuationData', 'continuation') || '',
        description: text(get(body, 'descriptionBodyText')) || text(get(body, 'attributedDescriptionBodyText')),
        notes: notesOf(part('expandableMetadataRenderer'), part('howThisWasMadeSectionViewModel'))
    };
    // (only where there is one: a video's details are compared and stored whole)
    if (queue) {
        info.queue = queue;
    }
    var ai = aiOf(reply);
    if (ai) {
        info.ai = ai;
    }
    if (shorts.length) {
        info.shorts = shorts;
    }
    return info;
}

/** The part of the description panel YouTube's AI label opens at ("How this was made") */
var MADE_SECTION = 'how-this-was-made-section-item-section';

/** YouTube's AI label, the notice its TV app shows over the picture at a video's start ("AI" with an info icon, for
 * 10 s): the /next reply's player disclosure that opens the description at "How this was made" (that part's id says it
 * in every language; the same notice kind names paid promotion); null: none. Seen 2026-12-09 on a Short and a film made
 * with AI, absent on videos without the label */
function aiOf(reply: any): WatchInfo['ai'] | null {
    var notice = get(reply, 'playerOverlays', 'playerOverlayRenderer', 'playerDisclosure', 'paidContentOverlayRenderer');
    var word = text(get(notice, 'text'));
    var opens = get(notice, 'navigationEndpoint', 'showEngagementPanelEndpoint', 'engagementPanelExtras', 'sectionListEngagementPanelExtras',
        'scrollToItemSectionIdentifier');
    return word && opens === MADE_SECTION ? { text: word, ms: +notice.durationMs || 10000 } : null;
}

/** The boxes under a description: YouTube's AI summary (its paragraphs) and how the video was made, each only with a
 * text */
function notesOf(summary: any, made: any): WatchNote[] {
    var notes: WatchNote[] = [];
    var paragraphs: any[] = get(summary, 'expandedContent', 'videoSummaryContentViewModel', 'paragraphs') || [];
    var told = paragraphs.map(function (p) { return text(get(p, 'videoSummaryParagraphViewModel', 'text')); })
        .filter(function (t) { return !!t; }).join('\n\n');
    var header = get(summary, 'header') || {};
    if (told) {
        notes.push({ title: text(header.expandedTitle) || text(header.collapsedLabel), under: text(header.expandedSubtitle), text: told });
    }
    var how = text(get(made, 'bodyText'));
    if (how) {
        notes.push({ title: text(get(made, 'sectionTitle')), under: text(get(made, 'bodyHeader')), text: how });
    }
    return notes;
}

/** A /next reply's chapters (chapter-type macro markers in its entity updates) */
function chaptersOf(reply: any): Chapter[] {
    var list = (get(reply, 'frameworkUpdates', 'entityBatchUpdate', 'mutations') || []).map(function (m: any) {
        return get(m, 'payload', 'macroMarkersListEntity', 'markersList');
    }).filter(function (l: any) { return l && l.markerType === 'MARKER_TYPE_CHAPTERS'; })[0];
    return (list && list.markers || []).map(function (m: any) {
        return { title: text(m.title), start: +m.startMillis / 1000, picture: picture(m.thumbnailDetails) };
    }).filter(function (c: Chapter) { return c.title && c.start >= 0; });
}

function likeOf(button: any): WatchInfo['like'] {
    if (!button || button.likesAllowed === false) {
        return null;
    }
    var commands: { [status: string]: any } = {};
    (button.serviceEndpoints || []).forEach(function (e: any) {
        if (e.likeEndpoint) {
            commands[e.likeEndpoint.status] = e;
        }
    });
    return { status: button.likeStatus || 'INDIFFERENT', commands: commands };
}

export function subscribeOf(button: any): Subscribe | null {
    var on = first(button, 'subscribeEndpoint');
    var off = first(button, 'unsubscribeEndpoint');
    if (!button || button.enabled === false || !on || !off) {
        return null;
    }
    var toggle = first(button, 'subscriptionNotificationToggleButtonRenderer') || {};
    var states = (toggle.states || []).filter(function (s: any) { return s.notificationState; });
    return {
        subscribed: !!button.subscribed,
        on: { subscribeEndpoint: on },
        off: { unsubscribeEndpoint: off },
        bell: states.map(function (s: any) {
            var choice = get(s, 'inlineMenuButton', 'buttonRenderer');
            return { name: text(get(choice, 'text')), command: get(choice, 'serviceEndpoint') };
        }),
        bellAt: states.map(function (s: any) { return s.stateId; }).indexOf(toggle.currentStateId)
    };
}

/** Parses a playlist/get_add_to_playlist reply */
export function saveOptionsOf(reply: any): SaveOption[] {
    return all(reply, 'playlistAddToOptionRenderer').map(function (o: any) {
        return { id: o.playlistId || '', title: text(o.title), saved: o.containsSelectedVideos === 'ALL', add: o.addToPlaylistServiceEndpoint, remove: o.removeFromPlaylistServiceEndpoint };
    });
}

/** Parses a reply to a comments token: a list of comments, or a comment's Replies (the comment first) */
export function commentsOf(reply: any): Comments {
    var part = get(reply, 'continuationContents', 'itemSectionContinuation') || {};
    var found: Comments = { list: [], next: nextOf(part), handoff: null, focal: null };
    (part.contents || []).forEach(function (c: any) {
        var thread = get(c, 'commentThreadRenderer', 'comment', 'commentRenderer');
        if (thread) {
            found.list.push(commentOf(thread));
        } else if (c.commentRenderer) {
            found.focal = commentOf(c.commentRenderer);
        } else if (c.handoffInstructionRenderer) {
            found.handoff = { text: text(c.handoffInstructionRenderer.text), avatar: picture(c.handoffInstructionRenderer.avatar) };
        }
    });
    return found;
}

function commentOf(c: any): Comment {
    var buttons = get(c, 'actionButtons', 'commentActionButtonsRenderer');
    var like = toggleOf(get(buttons, 'likeButton', 'toggleButtonRenderer'));
    var dislike = toggleOf(get(buttons, 'dislikeButton', 'toggleButtonRenderer'));
    return {
        author: text(c.authorText),
        age: text(c.publishedTimeText),
        text: text(c.contentText),
        likes: text(c.voteCount),
        replies: +c.replyCount || 0,
        avatar: picture(c.authorThumbnail),
        pinned: !!c.pinnedCommentBadge,
        detail: get(c, 'detailViewEndpoint', 'showEngagementPanelEndpoint', 'engagementPanel', 'engagementPanelSectionListRenderer', 'content',
            'sectionListRenderer', 'contents', 0, 'itemSectionRenderer', 'continuations', 0, 'reloadContinuationData', 'continuation') || '',
        vote: like && dislike ? { like: like, dislike: dislike } : null
    };
}

function toggleOf(b: any): Toggle | null {
    return b && b.defaultServiceEndpoint && b.toggledServiceEndpoint ? { on: !!b.isToggled, set: b.defaultServiceEndpoint, unset: b.toggledServiceEndpoint } : null;
}
