// Watch page over the player (own-player.ts), modelled on YouTube's TV watch page: title and metadata at the top;
// at the bottom the time, the progress bar (with SponsorBlock segments and chapters) and a row of buttons
// (channel, description, subscribe, previous / play-pause / next, volume, like, dislike, comments, save, subtitles,
// settings); below them the related videos (api/watch.ts), three per row, entered with Down, after the playlist the
// video plays from as a row of its own, at the video playing (Settings › Playlist in the player: the watch page's
// first row; or a Playlist button beside Next opens it at the side: player/list-panel.ts). The page is drawn a
// while into the video (ready) or as it opens, and kept while hidden. Lists open in the side
// panel (ui/side-panel.ts), the comments over the video as YouTube's (comments-view.ts). Up from the buttons
// focuses the bar (Left/Right jump); OK on the speaker opens the Sound panel over it: the player's volume as its
// bottom line, over it Voice boost, Stable volume and the audio codec (Up/Down to a line, Left/Right change it, OK
// flips a switch or steps the codec, on the volume closes, as Back does); the page hides after prefs().controlsHide seconds
// without a key while the video plays. It also holds the video's details (e.g. the video YouTube plays next). Its
// likes and dislikes show in a small note under their buttons once the dislikes are known, as Return YouTube Dislike
// estimates them (asked when it shows a video, or the player's bar shows its line: api/dislikes.ts; Settings: Dislike
// counts); not again in the line under the title.
// Related layout sizes come from the theme (metrics.watch), the rest from themes/<id>.css.

import { h, layoutBox, LAYOUT_HEIGHT, LAYOUT_WIDTH, setShown, setSrc, setText, standsBy, toggleClass, translate } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY, KEYS_GAP, ownPress } from '../core/keys.js';
import { dragsPointer, takesPointer, toPart } from '../core/pointer.js';
import { clock } from '../core/time.js';
import { RowStack } from '../ui/row-stack.js';
import { rowHeight, TileLayout, TileRow, TileShape } from '../ui/tile-row.js';
import { NORMAL_TILE } from '../ui/tile-sizes.js';
import { dearrowTitle } from '../api/dearrow.js';
import { dislikes, shortCount } from '../api/dislikes.js';
import { dots, Page, placeIn, PlaylistInfo, Video, videoOf } from '../api/feed.js';
import { filterVideos, shortsShown } from '../api/filters.js';
import { prefs } from '../api/prefs.js';
import { Segment } from '../api/sponsorblock.js';
import { Comments, comments, WatchInfo } from '../api/watch.js';
import { apply, openSaveTo, pressSubscribe, subscribed } from '../ui/account.js';
import { icon, setIcon } from '../ui/icons.js';
import { Pills } from '../ui/pills.js';
import { toast } from '../ui/toast.js';
import { PanelLine, paragraphs, SidePanel } from '../ui/side-panel.js';
import { metrics, scaledShape, ScreenTiles, screenTiles, themed } from '../ui/theme.js';
import { copied, gridLines, sizeClasses, VideoTiles } from '../views/tiles.js';
import { bufferedEnd } from './engine.js';
import { endOf, lengthText } from './osd.js';
import { bufferedOf, rateOf } from './pace.js';
import { shownTime } from './sound.js';
import { liveShare, LiveSpan, liveTime } from './live-engine.js';
import { BarMarks } from './bar-marks.js';
import { CommentsView } from './comments-view.js';
import { SeekPreview } from './seek-preview.js';

/** Focus resting this long on a video prefetches it (as on the browse screens); on the channel button or Comments
 * after CHANNEL_REST_MS, since the channel page takes ~0.9 s to load and Comments fetch their first part */
var REST_MS = 1500;
var CHANNEL_REST_MS = 500;
/** An arrow's step on the volume's slider (of 100, as YouTube's player steps) */
var VOLUME_STEP = 5;
/** Room for the playlist's row's heading over its tiles (the related lines have none) */
var LIST_HEAD = 40;
/** The foot's buttons (48) and the room under them on the screen */
var END_ROOM = 88;

/** What the page's buttons do in the player */
export interface WatchActions {
    toggle(): void;
    jump(seconds: number): void;
    previous(): void;
    next(): void;
    /** The video Next plays (the queue's next, else YouTube's; null: none) */
    nextVideo(): Video | null;
    play(video: Video): void;
    /** Plays video, one of the playlist's (its row): the queue goes on from it */
    fromList(video: Video): void;
    /** Opens the playlist at the side (its button) */
    playlist(): void;
    channel(page: Page): void;
    /** The foot's Search and Home: the video closed, that screen opened (main.ts) */
    section(id: string): void;
    subtitles(): void;
    settings(): void;
    /** The video on in the mini player, in a corner of the screens (main.ts showMini) */
    mini(): void;
    /** A live stream's chat (danmaku) on or off, its button beside Save */
    chat(): void;
    /** Whether the chat is on (null: no live chat here, its button away) */
    chatState(): boolean | null;
    /** Sets the player's volume (0-100, with sound) */
    volume(level: number): void;
    /** The sound's settings for the video playing (the Sound panel's lines) */
    sound(): SoundNow;
    /** The Sound panel opens: what the video has to choose from is found out, where that is not known yet (not on a
     * rest of the focus on the speaker: for a guest's video that starts YouTube's player script, the owner's decision
     * of 2026-12-06) */
    soundAhead(): void;
    /** Voice boost or Stable volume on or off (a boolean), or the audio codec chosen (one of sound().codecs) */
    setSound(what: string, value: boolean | string): void;
    /** Focus rested on a video that may be played (a related one, or Next's): prefetch it */
    rest(video: Video): void;
    /** Focus rested on a page that may be opened (the channel, a related playlist): prefetch it */
    restPage(page: Page): void;
    /** A live stream's window (null: a video) */
    live(): LiveSpan | null;
    /** The video's length (s; 0 unknown) */
    length(): number;
    /** The comments of video id opened (null: closed): offered to the phone meanwhile, as YouTube's TV app does */
    comments(id: string | null): void;
    /** The line under the title changed (channel, views, age, likes, dislikes): the player's bar shows it too */
    line(text: string): void;
    /** Whether the player's bar shows that line now (opened with Up): its dislikes are asked for then too */
    lineShown(): boolean;
}

/** The sound's settings as the Sound panel shows them, each only where the video playing has it: Voice boost on (null:
 * the video has none, and it is off), Stable volume on (null: none to be had in the sound playing), the audio codec
 * chosen ('auto' also where the video has not the one Settings chose), and those to choose from (Auto first, then the
 * video's that the device plays; none: nothing to choose) */
export interface SoundNow {
    boost: boolean | null;
    stable: boolean | null;
    codec: string;
    codecs: { value: string; name: string }[];
}

/** A line of the Sound panel: what it sets, its element, its value's (null: the volume's, a slider), and whether it is
 * away (nothing to set) */
interface SoundLine {
    what: string;
    el: HTMLElement;
    value: HTMLElement | null;
    off: boolean;
}

type Zone = 'bar' | 'buttons' | 'related' | 'end';

export class WatchPage {
    shown = false;
    /** Called when shown or hidden (also when it hides itself) */
    onShown: (shown: boolean) => void = function () { return undefined; };
    /** The comments or the side panel closed by the viewer (the player's end waits for them: own-player.ts endGoesOn);
     * not as the page hides, which the player may do to open something else over the video */
    onReadDone: () => void = function () { return undefined; };
    /** Closing them as it hides (not told) */
    private closing = false;
    /** Side panel for lists over the page (the zone is kept) */
    panel: SidePanel;
    private el: HTMLElement;
    private body: HTMLElement;
    private title: HTMLElement;
    private meta: HTMLElement;
    private time: HTMLElement;
    private length: HTMLElement;
    private loaded: HTMLElement;
    private played: HTMLElement;
    private knob: HTMLElement;
    private marker: HTMLElement;
    /** The bar's fills and the knob as last written */
    private drawn = { played: '', loaded: '', knob: '' };
    private marks: BarMarks;
    /** The seek preview over this page's bar */
    seek: SeekPreview;
    /** The progress bar (a press there drags: own-player.ts) */
    bar: HTMLElement;
    private avatar: HTMLImageElement;
    private subscribeButton: HTMLElement;
    private playButton: HTMLElement;
    private subtitlesButton: HTMLElement;
    private likeButton: HTMLElement;
    private dislikeButton: HTMLElement;
    /** The counts in a small note under the like and dislike buttons (each kept inside its button: an icon drawn anew
     * empties the button, drawCount puts it back) */
    private likeNote = h('div', 'by-watch-count');
    private dislikeNote = h('div', 'by-watch-count');
    private saveButton: HTMLElement;
    private chatButton: HTMLElement;
    private volumeButton: HTMLElement;
    /** Index of the speaker among the buttons */
    private volumeAt = 0;
    /** The Sound panel over the speaker: its lines from the bottom up (Volume, Voice boost, Stable volume, Audio
     * codec), the one the focus is on, and whether it is open (the arrows are its own then). The volume's fill and
     * what carries its knob are moved by a transform: nothing laid out or drawn as the volume changes */
    private sound: HTMLElement;
    private soundLines: SoundLine[] = [];
    private soundAt = 0;
    private soundOpen = false;
    private volumeFill: HTMLElement;
    private volumeKnob: HTMLElement;
    /** The player's volume (0-100) and whether it is muted, as the speaker and the slider show it */
    private level = 100;
    private muted = false;
    private buttons = new Pills('by-watch-button--focused');
    /** The right side's joined buttons (like to subtitles): away where none of them shows (drawButtons) */
    private group: HTMLElement;
    /** Index of play-pause among the buttons */
    private playAt = 0;
    /** Index of the channel button among the buttons */
    private channelAt = 0;
    private commentsAt = 0;
    /** The first comments part, prefetched while the focus rested on Comments (by token) */
    private commentsAhead: { token: string; part: Promise<Comments> } | null = null;
    private status: HTMLElement;
    private stack: RowStack;
    /** Under the last related row, as on YouTube's TV app: Info (the description), Search and Home (#47) */
    private end: HTMLElement;
    private endButtons = new Pills('by-watch-button--focused');
    private tiles = new VideoTiles();
    private zone: Zone = 'buttons';
    /** Column kept by Up/Down in the related videos */
    private col = 0;
    /** The playlist the video plays from (null: none), and where the video is in its row (-1: no row) */
    private playlist: PlaylistInfo | null = null;
    private listAt = -1;
    /** Settings › Playlist in the player as the rows were built (changed in the player's settings: built again; '': to be
     * built, by ready) */
    private rowsFor = '';
    /** The video it is for ('' none yet; set a turn after a start: setVideo) */
    id = '';
    private info: WatchInfo | null = null;
    /** The description (from the video's streams) */
    private description = '';
    private channel = '';
    /** The video is in a playlist (as far as known) */
    private saved = false;
    /** Return YouTube Dislike's count for the video (null: none known), and whether it was asked for */
    private dislikeCount: number | null = null;
    private dislikesAsked = false;
    /** The comments over the video, as YouTube's player shows them */
    private comments: CommentsView;
    /** Incremented per video, so late replies for the previous one are dropped */
    private gen = 0;
    private hideTimer = 0;
    private restTimer = 0;
    /** A paused video's end as a time of day told anew as its minute changes (update: Time in the bar, Ends at) */
    private endTimer = 0;
    /** When it fires (ms, Date.now's; 0: none armed) */
    private endDue = 0;
    private endMoved: () => void;
    /** YouTube's "Includes paid promotion" and its AI label under the title (hidden: none) */
    private paid: HTMLElement;
    private ai: HTMLElement;

    /** before: its place in parent (else last) */
    constructor(parent: HTMLElement, private video: HTMLVideoElement, private actions: WatchActions, before?: Node) {
        var self = this;
        this.el = h('div', 'by-watch');
        this.el.appendChild(h('div', 'by-watch-shade'));
        this.el.appendChild(h('div', 'by-watch-dim'));
        this.body = h('div', 'by-watch-body');
        this.el.appendChild(this.body);
        var top = h('div', 'by-watch-top');
        this.title = h('div', 'by-watch-title');
        this.meta = h('div', 'by-watch-meta');
        top.appendChild(this.title);
        top.appendChild(this.meta);
        this.paid = top.appendChild(noticeChip('paid')) as HTMLElement;
        this.ai = top.appendChild(noticeChip('info')) as HTMLElement;
        this.body.appendChild(top);
        var controls = h('div', 'by-watch-controls');
        var times = h('div', 'by-watch-times');
        this.time = h('div', 'by-watch-time');
        this.length = h('div', 'by-watch-length');
        times.appendChild(this.time);
        times.appendChild(this.length);
        controls.appendChild(times);
        var bar = this.bar = h('div', 'by-watch-bar');
        this.loaded = h('div', 'by-watch-loaded');
        this.played = h('div', 'by-watch-played');
        this.knob = h('div', 'by-watch-knob');
        this.marker = h('div', 'by-watch-marker');
        bar.appendChild(this.loaded);
        bar.appendChild(this.played);
        this.marks = new BarMarks(bar, null);
        bar.appendChild(this.knob);
        bar.appendChild(this.marker);
        this.seek = new SeekPreview(bar);
        controls.appendChild(bar);
        var row = h('div', 'by-watch-buttons');
        var left = h('div', 'by-watch-left');
        var center = h('div', 'by-watch-center');
        var right = h('div', 'by-watch-right');
        var group = this.group = h('div', 'by-watch-group');
        row.appendChild(left);
        row.appendChild(center);
        row.appendChild(right);
        controls.appendChild(row);
        this.body.appendChild(controls);
        var channelButton = h('div', 'by-watch-button by-watch-avatar');
        this.avatar = h('img', 'by-watch-avatar-img') as HTMLImageElement;
        channelButton.appendChild(this.avatar);
        this.subscribeButton = h('div', 'by-watch-button by-watch-pill');
        this.playButton = icon('play', 'by-watch-button by-watch-play');
        this.subtitlesButton = icon('subtitles', 'by-watch-button by-watch-icon');
        this.likeButton = icon('like', 'by-watch-button by-watch-icon');
        this.dislikeButton = icon('dislike', 'by-watch-button by-watch-icon');
        this.saveButton = icon('save', 'by-watch-button by-watch-icon');
        this.chatButton = icon('danmaku', 'by-watch-button by-watch-icon');
        /** Usable test for a button that needs this field of the details */
        var has = function (key: keyof WatchInfo): () => boolean {
            return function () { return !!(self.info && self.info[key]); };
        };
        var add = function (box: HTMLElement, el: HTMLElement, press: () => void, usable?: () => boolean): void {
            box.appendChild(self.buttons.add(el, press, usable));
        };
        /** The usable test of a button the viewer can take away (Settings > Screens > Player buttons: its id there) */
        var kept = function (id: string, usable?: () => boolean): () => boolean {
            return function () { return prefs().watchButtons.indexOf(id) >= 0 && (!usable || usable()); };
        };
        this.channelAt = this.buttons.count;
        add(left, channelButton, function () { self.actions.channel((self.info as WatchInfo).channelPage as Page); }, kept('channel', has('channelPage')));
        add(left, h('div', 'by-watch-button by-watch-pill', tr('Description')), function () { self.descriptionPanel(); }, kept('description'));
        add(left, this.subscribeButton, function () { self.subscribe(); }, kept('subscribe', has('subscribe')));
        add(center, icon('previous', 'by-watch-button by-watch-icon'), function () { self.actions.previous(); }, kept('previous'));
        this.playAt = this.buttons.count;
        add(center, this.playButton, function () { self.actions.toggle(); });
        add(center, icon('next', 'by-watch-button by-watch-icon'), function () { self.actions.next(); },
            kept('next', function () { return !!self.actions.nextVideo(); }));
        add(center, icon('playlist', 'by-watch-button by-watch-icon'), function () { self.actions.playlist(); }, function () {
            return !!self.playlist && prefs().listDown === 'button';
        });
        // The speaker right after Next, as on YouTube's player; its Sound panel over it, the volume the bottom line
        // (nearest the button)
        this.volumeButton = icon('volume', 'by-watch-button by-watch-icon');
        this.volumeAt = this.buttons.count;
        add(right, this.volumeButton, function () { self.openSound(true); }, kept('volume'));
        this.sound = h('div', 'by-watch-sound');
        var track = h('div', 'by-watch-sound-track');
        this.volumeFill = h('div', 'by-watch-sound-fill');
        this.volumeKnob = h('div', 'by-watch-sound-at');
        this.volumeKnob.appendChild(h('div', 'by-watch-sound-knob'));
        track.appendChild(this.volumeFill);
        track.appendChild(this.volumeKnob);
        [['volume', tr('Volume')], ['boost', tr('Voice boost')], ['stable', tr('Stable volume')], ['codec', tr('Audio codec')]].forEach(function (line, i) {
            var el = h('div', 'by-watch-sound-line');
            el.appendChild(h('span', 'by-watch-sound-name', line[1]));
            var value = i ? el.appendChild(h('span', 'by-watch-sound-value')) as HTMLElement : null;
            if (!i) {
                el.appendChild(track);
            }
            self.soundLines.push({ what: line[0], el: el, value: value, off: false });
            // (each new line goes on top)
            self.sound.insertBefore(el, self.sound.firstChild);
            // A click on a line takes the focus there, then acts as OK on it (the volume's is a drag instead)
            if (i) {
                takesPointer(el, function () {
                    self.focusSound(i);
                    return {};
                });
            }
        });
        right.appendChild(this.sound);
        // A press on the volume's line sets the volume there, a drag moves it (measured once: its moves only write)
        dragsPointer(this.soundLines[0].el, function (x) {
            self.focusSound(0);
            var r = layoutBox(track);
            var to = function (at: number): void {
                if (r.width > 0) {
                    self.actions.volume(Math.round(Math.max(0, Math.min(1, (at - r.left) / r.width)) * 100));
                }
            };
            to(x);
            return { move: to, end: function () { return undefined; } };
        });
        add(group, this.likeButton, function () { self.like('LIKE'); }, kept('like', has('like')));
        add(group, this.dislikeButton, function () { self.like('DISLIKE'); }, kept('dislike', has('like')));
        this.commentsAt = this.buttons.count;
        add(group, icon('comments', 'by-watch-button by-watch-icon'), function () { self.openComments(); }, kept('comments', has('comments')));
        add(group, this.saveButton, function () { self.savePanel(); }, kept('save', function () { return !!self.info; }));
        add(group, this.chatButton, function () { self.actions.chat(); self.drawChat(); },
            kept('chat', function () { return !!(self.info && self.info.chat); }));
        // Last in the group, as on YouTube
        add(group, this.subtitlesButton, function () { self.actions.subtitles(); }, kept('subtitles'));
        right.appendChild(group);
        // (Settings › Previews › Mini player: Off takes it away)
        add(right, icon('miniplayer', 'by-watch-button by-watch-icon'), function () { self.actions.mini(); },
            kept('mini', function () { return prefs().miniPlayer !== 'off'; }));
        add(right, icon('settings', 'by-watch-button by-watch-icon'), function () { self.actions.settings(); });
        var m = metrics().watch;
        this.stack = new RowStack('by-watch-related', rowHeight(m.tile, true, m.rows), m.focusTop);
        this.stack.el.style.top = m.top + 'px';
        this.rowsTop = m.top;
        this.stack.setFocused(false);
        this.body.appendChild(this.stack.el);
        // (by-watch-left: laid out and pointed at as the buttons on the left)
        this.end = h('div', 'by-watch-end by-watch-left');
        [['Info', function () { self.descriptionPanel(); }], ['Search', function () { self.actions.section('search'); }],
            ['Home', function () { self.actions.section('home'); }]].forEach(function (b) {
            self.end.appendChild(self.endButtons.add(h('div', 'by-watch-button by-watch-pill', tr(b[0] as string)), b[1] as () => void));
        });
        this.body.appendChild(this.end);
        this.status = h('div', 'by-watch-status');
        this.status.style.top = m.top + 'px';
        this.body.appendChild(this.status);
        this.panel = new SidePanel(this.el);
        this.comments = new CommentsView(this.el);
        // (what was read closed by the viewer; not closed with the page: hide)
        var readDone = this.panel.onClose = function () {
            if (!self.closing) {
                self.onReadDone();
            }
        };
        this.comments.onClose = function () {
            toggleClass(self.el, 'by-watch--comments', false);
            self.actions.comments(null);
            self.arm();
            readDone();
        };
        // (put away by a transform, not hidden: hidden, each Down in the player drew it whole again, its full-screen
        // shade and shadowed texts; standing by, its layer is kept. On the TV 1138 -> 752 ms of frames lost a walk)
        standsBy(this.el, true);
        parent.insertBefore(this.el, before || null);
        // A click moves the focus to the part it is in (a button and a related video take it there: back after the
        // video's, as it acts in place); on the picture above it plays or pauses, as a click on YouTube's player with
        // its controls shown
        takesPointer(this.el, function (target, under) {
            var zone: Zone | '' = bar.contains(target) ? 'bar' : row.contains(target) ? 'buttons' : self.stack.el.contains(target) ? 'related' :
                self.end.contains(target) ? 'end' : '';
            // (the speaker with its Sound panel open: OK on the volume's line, which closes the panel as OK on the
            // speaker does, not OK on the line the panel's focus is on, which flipped that line)
            if (self.soundOpen && self.volumeButton.contains(target)) {
                self.focusSound(0);
            }
            if (zone) {
                return toPart(under, function (z: Zone) {
                    // (a click elsewhere leaves the Sound panel)
                    self.openSound(false);
                    self.zone = z;
                    self.place();
                }, self.zone, zone);
            }
            if (under) {
                return null;
            }
            self.actions.toggle();
            return { key: 0 };
        });
        // (one function for the video's events and the paused end's timer; a rate changed: the time left at speed, the
        // end, also while paused, when no time update comes)
        var redraw = this.endMoved = function () {
            if (self.shown) {
                self.update();
            }
        };
        ['play', 'pause', 'timeupdate', 'progress', 'ratechange'].forEach(function (type) {
            video.addEventListener(type, redraw);
        });
        video.addEventListener('play', function () { self.arm(); });
    }

    /** Sets a new video: title and channel until its details arrive; the page's lists are cleared */
    setVideo(id: string, title: string, channel: string): void {
        this.clear();
        this.id = id;
        this.channel = channel;
        this.setTitle(title);
        this.setStatus(tr('Loading related videos …'));
        this.drawButtons();
        this.place();
    }

    /** The playlist the video plays from (null: none): its row first, or its button (set before setVideo, which draws
     * the buttons) */
    setPlaylist(list: PlaylistInfo | null): void {
        this.unlisten();
        // (another list while the video's details are in, a phone's queue begun mid-video: its row and button drawn
        // anew at the next show; the same list again draws nothing)
        if (list !== this.playlist && this.info) {
            this.rowsFor = '';
        }
        this.playlist = list;
        var self = this;
        // (a list whose titles come later, a phone's queue: its row made again with them, at once where the page shows
        // without the focus in its rows, else when it shows next)
        this.unlisten = list && list.listen ? list.listen(function () { self.listChanged(); }) : function (): void { return undefined; };
    }

    /** Stops being told of titles that came into the playlist */
    private unlisten = function (): void { return undefined; };

    /** Titles came into the playlist: its row made again (rowsFor '' : at the next show where it cannot be now) */
    private listChanged(): void {
        if (!this.info || this.listAt < 0 && prefs().listDown !== 'row') {
            return;
        }
        if (this.shown && !this.down()) {
            this.drawRows();
        } else {
            this.rowsFor = '';
        }
    }

    /** The player released the video: drops its details, the related tiles and the pictures */
    clear(): void {
        this.hide();
        this.gen++;
        this.commentsAhead = null;
        this.info = null;
        this.saved = false;
        this.dislikeCount = null;
        this.dislikesAsked = false;
        this.description = '';
        this.tiles.stop();
        this.stack.setRows([]);
        this.marks.draw([], [], 0);
        this.setPaid('');
        setNotice(this.ai, '');
        setSrc(this.avatar, '');
    }

    /** YouTube's notice that the video includes paid promotion ('' none) */
    setPaid(text: string): void {
        setNotice(this.paid, text);
    }

    /** The video's title (DeArrow's where it has one) */
    setTitle(title: string): void {
        setText(this.title, dearrowTitle(this.id, title));
        this.drawMeta();
    }

    /** The Description panel's lines as it was last opened with (describeAnew tells it from the other lists) */
    private describes: (() => PanelLine[]) | null = null;

    /** The video's description as its streams have it: shown where its details have none. Streams asked with the
     * account come without one, so those of a renewal never take a known text away */
    setDescription(text: string): void {
        this.description = text || this.description;
        this.describeAnew();
    }

    /** The Description panel drawn anew if it is the one open: its text or the details came after it was opened */
    private describeAnew(): void {
        if (this.describes && this.panel.showing(this.describes)) {
            this.panel.refresh();
        }
    }

    /** Draws SponsorBlock segments and the chapters (from the details) on the bar, for a video of duration s */
    setMarks(segments: Segment[], duration: number): void {
        this.marks.draw(segments, this.info ? this.info.chapters : [], duration);
    }

    /** The video's details (null: none, or they failed to load) */
    get details(): WatchInfo | null {
        return this.info;
    }

    /** The video's details arrived (null: failed): the line on the player's bar, and the page: its buttons, the related
     * tiles and their pictures, even while it is hidden. later: the page left for now, until it opens (show) or the
     * player has it drawn (ready) */
    setInfo(info: WatchInfo | null, later?: boolean): void {
        this.info = info;
        if (!info) {
            this.setStatus(tr('Could not load the related videos.'));
            return;
        }
        if (info.title) {
            setText(this.title, dearrowTitle(this.id, info.title));
        }
        this.channel = info.channel || this.channel;
        setNotice(this.ai, info.ai ? info.ai.text : '');
        this.drawMeta();
        this.describeAnew();
        this.askDislikes();
        if (later && !this.shown) {
            this.rowsFor = '';
        } else {
            this.drawPage(info);
        }
    }

    private drawPage(info: WatchInfo): void {
        setSrc(this.avatar, info.avatar);
        this.drawRows();
        this.drawButtons();
        this.drawChat();
        this.drawAccount();
    }

    /** Draws the page where that is due: left for later (setInfo), its playlist changed (setPlaylist, listChanged), or
     * Settings' place for it. Not for a page in use: the rows are made again under the focus */
    ready(): void {
        if (this.info && this.rowsFor !== prefs().listDown) {
            this.drawPage(this.info);
        }
    }

    /** The related videos, three a line (they arrive during a start, the page hidden: tiles built once drawn), after the
     * playlist's row; their Shorts in a row after them where Shorts show there */
    private drawRows(): void {
        this.tiles.stop();
        this.tiles = new VideoTiles();
        var self = this;
        this.tiles.shown = function () { return self.stack.rows; };
        // (its tiles as Settings › Theme › Tile size gives the player's, taken with each video's rows: as many to a line as
        // fit; at YouTube's size three)
        var t = this.related();
        // (less what Settings › Filters hides there)
        var lines = gridLines(this.tiles.items(filterVideos('related', (this.info as WatchInfo).related), t.size.px), t.perLine, t.tile, t.layout,
            undefined, t.grow || undefined, t.grow ? t.bigUnder : undefined, t.size.px);
        var row = this.listRow();
        var shorts = this.shortsRow();
        this.rowsFor = prefs().listDown;
        // (the page is kept from video to video: its pitch as the text and tile sizes have it now; a focused line that
        // grows: the lines below it lower by as much)
        this.stack.setPitch(rowHeight(t.tile, true, t.layout));
        this.stack.setBig(t.grow ? t.grow.h - t.tile.h + t.bigUnder - t.layout.under : 0);
        // (on the related rows' box: the player's scaled text under it, as the rules name it)
        sizeClasses(this.stack.el, t.size, true, 'player');
        this.focusTop = t.focusTop;
        this.stack.setRows((row ? [row] : []).concat(lines, shorts ? [shorts] : []));
        this.stack.setFocused(this.zone === 'related');
        this.setStatus(lines.length ? '' : tr('No related videos.'));
    }

    /** The related videos' tiles as Settings › Theme › Tile size gives the player's (ui/theme.ts screenTiles): the
     * watch page's own (368 x 207 at YouTube's size) scaled by the width over 352, as many to a line as fit between its
     * margins with their gap, the room under them for their text (the watch page's rows' own, less what the text no
     * longer takes), a focused line's grown ones; the focused line where it shows whole */
    private related(): { size: ScreenTiles; tile: TileShape; grow: TileShape | null; layout: TileLayout; bigUnder: number; perLine: number;
        focusTop: number; short: TileShape } {
        var m = metrics();
        var w = m.watch;
        var size = screenTiles('player');
        var tile = scaledShape(w.tile, size.tile.w / NORMAL_TILE);
        var less = m.rows.under - w.rows.under;
        var under = Math.max(0, size.under - less);
        var layout = copied(w.rows, { gap: size.gap, under: under, rowGap: size.tile.w < NORMAL_TILE ? Math.min(w.rows.rowGap, size.gap) : w.rows.rowGap });
        var perLine = Math.max(1, Math.floor((LAYOUT_WIDTH - 2 * w.rows.pad + size.gap) / (tile.w + size.gap)));
        var grow = size.grow ? scaledShape(w.tile, size.grow.w / NORMAL_TILE) : null;
        var bigUnder = Math.max(0, size.growUnder - less);
        return { size: size, tile: tile, grow: grow, layout: layout,
            bigUnder: bigUnder, perLine: perLine, short: size.short,
            // (the focused line whole on the screen: grown where it grows, with its text)
            focusTop: Math.min(w.focusTop, LAYOUT_HEIGHT - (grow ? grow.h + bigUnder : tile.h + under) - 16) };
    }

    /** Where the focused line of related videos stands (related: its tiles' size) */
    private focusTop = 0;
    /** Where the related rows stand while the buttons have the focus: their top peeking under the buttons (the theme's
     * watch.top), or below the screen (Settings › Screens › Related videos: hidden until Down) */
    private rowsTop = 0;

    /** The related rows where Settings › Screens › Related videos puts them (issue #23), and the controls with them at
     * the screen's foot where the rows are hidden (by-watch--low): written only when it changed, as the page shows */
    private layRows(): void {
        var top = prefs().relatedHidden ? LAYOUT_HEIGHT : metrics().watch.top;
        if (top !== this.rowsTop) {
            this.rowsTop = top;
            this.stack.el.style.top = top + 'px';
            this.status.style.top = top + 'px';
            toggleClass(this.el, 'by-watch--low', top === LAYOUT_HEIGHT);
        }
    }

    /** The playlist's row (Settings › Playlist in the player: the watch page's first row): its name and where the video
     * is in it, the video marked as playing (null: none) */
    private listRow(): TileRow | null {
        var list = this.playlist;
        var id = this.id;
        this.listAt = -1;
        if (!list || prefs().listDown !== 'row' || !list.videos.length) {
            return null;
        }
        var t = this.related();
        var at = -1;
        var items = this.tiles.items(list.videos, t.size.px).map(function (item, i) {
            if (item.id !== id) {
                return item;
            }
            at = i;
            return copied(item, { label: tr('Playing') });
        });
        if (at < 0) {
            return null;
        }
        this.listAt = at;
        return new TileRow({ title: list.title + KEYS_GAP + placeIn(list, id), shape: t.tile, layout: copied(t.layout, { head: LIST_HEAD }), extraHeight: LIST_HEAD,
            items: items, noWrap: true, lazy: true, px: t.size.px });
    }

    /** The related Shorts' row, upright tiles under their heading (null: none, or Shorts do not show there) */
    private shortsRow(): TileRow | null {
        var shorts = filterVideos('related', (this.info as WatchInfo).shorts || []);
        if (!shorts.length || !shortsShown('related')) {
            return null;
        }
        var t = this.related();
        return new TileRow({ title: tr('Shorts'), shape: t.short, layout: copied(t.layout, { head: LIST_HEAD }), extraHeight: LIST_HEAD + t.short.h - t.tile.h,
            items: this.tiles.items(shorts), noWrap: true, lazy: true, kind: 'short' });
    }

    /** The video YouTube would play next: its related tile, else the first related (null: unknown) */
    upcoming(): Video | null {
        var info = this.info;
        if (!info) {
            return null;
        }
        var related = info.related.filter(function (v) { return v.id === info!.next; })[0] || info.related[0];
        return related || (info.next ? videoOf(info.next) : null);
    }

    /** The player's volume (0-100) and whether it is muted: on the speaker and the slider */
    setVolume(level: number, muted: boolean): void {
        this.level = level;
        this.muted = muted;
        var sounds = muted ? 0 : level;
        setIcon(this.volumeButton, sounds ? 'volume' : 'volumeoff');
        this.volumeFill.style.webkitTransform = 'scaleX(' + sounds / 100 + ')';
        this.volumeKnob.style.webkitTransform = 'translateX(' + sounds + '%)';
    }

    /** The buttons that can act now, the others away; the joined ones' box too where all of them are */
    private drawButtons(): void {
        this.buttons.draw();
        var any = false;
        for (var el = this.group.firstElementChild as HTMLElement | null; el; el = el.nextElementSibling as HTMLElement | null) {
            any = any || el.style.display !== 'none';
        }
        this.group.style.display = any ? '' : 'none';
    }

    /** Opens the Sound panel over the speaker, the focus on the volume (the arrows are its own then), or closes it */
    private openSound(open: boolean): void {
        if (open !== this.soundOpen) {
            this.soundOpen = open;
            if (open) {
                this.actions.soundAhead();
                this.focusSound(0);
                this.drawSound();
            }
            toggleClass(this.sound, 'by-watch-sound--open', open);
        }
    }

    /** The focus to a line of the Sound panel */
    private focusSound(at: number): void {
        toggleClass(this.soundLines[this.soundAt].el, 'by-watch-sound-line--focused', false);
        this.soundAt = at;
        toggleClass(this.soundLines[at].el, 'by-watch-sound-line--focused', true);
    }

    /** The Sound panel's lines as the player has them now (it tells when they change by themselves: another video's
     * streams, the sound picked anew, what the video has found out); nothing while it is closed. A line the video has
     * nothing for is away (the focus, were it there, on the volume) */
    drawSound(): void {
        if (!this.soundOpen) {
            return;
        }
        var now = this.actions.sound();
        var lines = this.soundLines;
        var on = function (is: boolean | null): string { return is ? tr('On') : tr('Off'); };
        [now.boost === null, now.stable === null, !now.codecs.length].forEach(function (off, i) {
            lines[i + 1].off = off;
            toggleClass(lines[i + 1].el, 'by-watch-sound-line--off', off);
        });
        setText(lines[1].value as HTMLElement, on(now.boost));
        setText(lines[2].value as HTMLElement, on(now.stable));
        var chosen = now.codecs.filter(function (c) { return c.value === now.codec; })[0];
        setText(lines[3].value as HTMLElement, chosen ? chosen.name : '');
        if (lines[this.soundAt].off) {
            this.focusSound(0);
        }
    }

    /** Marks the subtitles button on or off */
    setSubtitles(on: boolean): void {
        toggleClass(this.subtitlesButton, 'by-watch-button--on', on);
    }

    /** Marks the chat (danmaku) button on or off, as the player's chat is now */
    drawChat(): void {
        toggleClass(this.chatButton, 'by-watch-button--on', prefs().liveChat);
    }

    /** Target of a pending jump (fraction of the length; -1 none) */
    setMarker(share: number): void {
        setShown(this.marker, share >= 0);
        if (share >= 0) {
            this.marker.style.left = (share * 100).toFixed(2) + '%';
        }
    }

    /** Shows the page with the focus on play-pause (related: on the related videos, as at the end of a video) */
    show(related?: boolean): void {
        this.zone = 'buttons';
        this.openSound(false);
        // (see-through controls on the MeeTube look, the default)
        toggleClass(this.el, 'by-watch--glass', prefs().homeLook === 'meetube');
        this.ready();
        this.buttons.focus(this.playAt);
        this.shown = true;
        this.layRows();
        standsBy(this.el, false);
        if (related && this.stack.rows.length) {
            this.enterRelated();
        }
        this.place();
        this.update();
        // The subscription may have changed on the channel page meanwhile, Dislike counts in Settings
        this.drawAccount();
        this.drawMeta();
        this.drawChat();
        this.drawButtons();
        this.askDislikes();
        this.arm();
        this.onShown(true);
    }

    /** Return YouTube Dislike's count, once the page or the player's bar shows the video's line with its details (only
     * then: each video asked for goes to its server) */
    askDislikes(): void {
        if (this.dislikesAsked || !this.shown && !this.actions.lineShown() || !this.info || !prefs().dislikes) {
            return;
        }
        this.dislikesAsked = true;
        var self = this;
        var gen = this.gen;
        dislikes(this.id).then(function (n) {
            if (gen === self.gen) {
                self.dislikeCount = n;
                self.drawMeta();
                self.drawAccount();
                self.describeAnew();
            }
        }, function () {
            // Asked again the next time the page shows the video
            if (gen === self.gen) {
                self.dislikesAsked = false;
            }
        });
    }

    /** Hides the page (related tiles and pictures are kept for next time) */
    hide(): void {
        if (!this.shown) {
            return;
        }
        clearTimeout(this.hideTimer);
        clearTimeout(this.endTimer);
        this.endDue = 0;
        // (what was read closed with it, not told: the player hides the page also to open another layer over the video,
        // Live chat settings, the playlist, under which an end it holds must not go on; the comments shortcut that
        // closes them with the page tells it itself, own-player.ts openComments)
        this.closing = true;
        this.panel.close();
        this.comments.close();
        this.closing = false;
        this.openSound(false);
        this.zone = 'buttons';
        this.place();
        this.shown = false;
        standsBy(this.el, true);
        this.onShown(false);
    }

    /** The comments or the panel while open (null: none; the pointer's layer: core/pointer.ts) */
    layer(): HTMLElement | null {
        return this.comments.layer() || this.panel.layer();
    }

    /** Handles a key while shown */
    onKey(code: number): void {
        if (this.comments.shown) {
            this.comments.onKey(code);
        } else if (this.panel.shown) {
            this.panel.onKey(code);
        } else if (this.zone === 'related') {
            this.relatedKey(code);
        } else if (this.zone === 'end') {
            this.endKey(code);
        } else if (this.zone === 'bar') {
            this.barKey(code);
        } else if (this.soundOpen && this.buttons.at === this.volumeAt) {
            this.soundKey(code);
        } else {
            // (a click took the focus to another button: the Sound panel goes, and the button acts at once)
            this.openSound(false);
            this.buttonKey(code);
        }
        this.arm();
        this.restSoon();
    }

    /** After the focus rests on a related video or Next, reports that video for prefetching; on the channel button
     * or a related page, that page; on Comments, prefetches their first part */
    private restSoon(): void {
        clearTimeout(this.restTimer);
        var self = this;
        this.restTimer = setTimeout(function () {
            if (!self.shown || self.panel.shown || self.comments.shown) {
                return;
            }
            var row = self.stack.row;
            var buttons = self.zone === 'buttons';
            var focused = self.zone === 'related' && row ? self.tiles.video(row.focused) : null;
            var video = focused && focused.id !== self.id ? focused : buttons && self.buttons.at === self.playAt + 1 ? self.actions.nextVideo() : null;
            var page = video ? video.page : buttons && self.buttons.at === self.channelAt && self.info ? self.info.channelPage : null;
            var token = buttons && self.buttons.at === self.commentsAt && self.info ? self.info.comments : '';
            if (page) {
                self.actions.restPage(page);
            } else if (video) {
                self.actions.rest(video);
            } else if (token && !(self.commentsAhead && self.commentsAhead.token === token)) {
                var ahead = self.commentsAhead = { token: token, part: comments(token, 'next') };
                ahead.part.then(null, function () {
                    if (self.commentsAhead === ahead) {
                        self.commentsAhead = null;
                    }
                });
            }
        }, this.zone === 'buttons' && (this.buttons.at === this.channelAt || this.buttons.at === this.commentsAt) ? CHANNEL_REST_MS :
            REST_MS) as unknown as number;
    }

    // ---- keys

    private buttonKey(code: number): void {
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                this.buttons.move(code === KEY.LEFT ? -1 : 1);
                break;
            case KEY.UP:
                this.zone = 'bar';
                this.drawZone();
                this.update();
                break;
            case KEY.DOWN:
                if (this.stack.rows.length) {
                    this.enterRelated();
                    this.place();
                } else if (this.rowsTop === LAYOUT_HEIGHT && this.status.textContent && ownPress()) {
                    // (the rows hidden below the screen: their status line with them, told here; once a press, not at
                    // a held key's every repeat: a toast restarts its fade with a layout read)
                    toast(this.status.textContent);
                }
                break;
            case KEY.OK:
                this.buttons.press();
                break;
            case KEY.BACK:
                this.hide();
                break;
        }
    }

    /** The open Sound panel: Up and Down to the next line there is (they lie from the bottom up), Left and Right change
     * the line; OK flips a switch or steps the codec, on the volume it closes the panel, as Back does on any */
    private soundKey(code: number): void {
        var lines = this.soundLines;
        var what = lines[this.soundAt].what;
        switch (code) {
            case KEY.UP:
            case KEY.DOWN:
                var step = code === KEY.UP ? 1 : -1;
                for (var i = this.soundAt + step; i >= 0 && i < lines.length; i += step) {
                    if (!lines[i].off) {
                        this.focusSound(i);
                        break;
                    }
                }
                break;
            case KEY.LEFT:
            case KEY.RIGHT:
                this.changeSound(what, code === KEY.RIGHT ? 1 : -1);
                break;
            case KEY.OK:
                if (what === 'volume') {
                    this.openSound(false);
                } else {
                    this.changeSound(what, 0);
                }
                break;
            case KEY.BACK:
                this.openSound(false);
                break;
        }
    }

    /** A line of the Sound panel changed by an arrow (step 1 or -1: louder or quieter, a muted volume given its sound
     * back as it was by the first step louder; on or off; the next or the previous codec) or by OK (0: a switch
     * flipped, the next codec, around) */
    private changeSound(what: string, step: number): void {
        if (what === 'volume') {
            if (step > 0) {
                this.actions.volume(this.muted ? this.level : this.level + VOLUME_STEP);
            } else if (!this.muted) {
                this.actions.volume(this.level - VOLUME_STEP);
            }
            return;
        }
        var now = this.actions.sound();
        if (what === 'codec' && now.codecs.length) {
            var all = now.codecs;
            var at = 0;
            for (var i = 0; i < all.length; i++) {
                at = all[i].value === now.codec ? i : at;
            }
            var to = step ? Math.max(0, Math.min(all.length - 1, at + step)) : (at + 1) % all.length;
            if (to !== at) {
                this.actions.setSound(what, all[to].value);
            }
        } else if (what !== 'codec') {
            var on = what === 'boost' ? !!now.boost : !!now.stable;
            var want = step ? step > 0 : !on;
            if (want !== on) {
                this.actions.setSound(what, want);
            }
        }
        this.drawSound();
    }

    private barKey(code: number): void {
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                this.actions.jump(code === KEY.LEFT ? -prefs().jumpSeconds : prefs().jumpSeconds);
                break;
            case KEY.OK:
                this.actions.toggle();
                break;
            case KEY.DOWN:
                this.zone = 'buttons';
                this.drawZone();
                break;
            case KEY.UP:
            case KEY.BACK:
                this.hide();
                break;
        }
    }

    /** Into the rows: the playlist's at the video playing, else the first related video */
    private enterRelated(): void {
        this.zone = 'related';
        this.stack.focusRow(0);
        this.col = 0;
        (this.stack.row as TileRow).focusAt(Math.max(0, this.listAt));
    }

    private relatedKey(code: number): void {
        var row = this.stack.row as TileRow;
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                // (the column kept among the related videos, not the playlist's row)
                if (row.move(code === KEY.LEFT ? -1 : 1) && !this.onList()) {
                    this.col = row.index;
                }
                break;
            case KEY.UP:
            case KEY.DOWN:
                if (code === KEY.UP && this.stack.index === 0) {
                    this.zone = 'buttons';
                } else if (code === KEY.DOWN && this.stack.index === this.stack.rows.length - 1) {
                    this.zone = 'end';
                } else if (this.stack.move(code === KEY.UP ? -1 : 1) && !this.onList()) {
                    (this.stack.row as TileRow).focusAt(this.col);
                }
                this.place();
                break;
            case KEY.OK:
                var video = this.tiles.video(row.focused);
                if (video && this.onList()) {
                    // (the video playing: back to it)
                    if (video.id === this.id) {
                        this.hide();
                    } else {
                        this.actions.fromList(video);
                    }
                } else if (video) {
                    this.actions.play(video);
                }
                break;
            case KEY.BACK:
                this.zone = 'buttons';
                this.place();
                break;
        }
    }

    /** The foot's buttons: Up back to the last row, Back to the buttons, as from the rows */
    private endKey(code: number): void {
        if (code === KEY.UP || code === KEY.BACK) {
            this.zone = code === KEY.UP ? 'related' : 'buttons';
            this.place();
        } else {
            this.endButtons.key(code);
        }
    }

    /** The focus is under the controls: in the related rows or on the foot's buttons (the page slid up) */
    private down(): boolean {
        return this.zone === 'related' || this.zone === 'end';
    }

    /** The focus is on the playlist's row */
    private onList(): boolean {
        return this.listAt >= 0 && this.stack.index === 0;
    }

    // ---- account buttons

    /** Subscribes; when subscribed, opens the bell options and Unsubscribe */
    private subscribe(): void {
        var self = this;
        var sub = (this.info as WatchInfo).subscribe;
        if (sub) {
            pressSubscribe(sub, this.channel, this.panel, function () {
                self.drawAccount();
                self.panel.refresh();
            });
        }
    }

    /** A shortcut's Like (again: no longer); false: the details are not known yet, or the video cannot be liked */
    likeNow(): boolean {
        var like = this.info && this.info.like;
        if (like) {
            this.like('LIKE');
            toast(like.status === 'LIKE' ? tr('Liked') : tr('Like removed'), 'liked');
        }
        return !!like;
    }

    /** The comments over the video are open */
    get commentsOpen(): boolean {
        return this.comments.shown;
    }

    /** Something to read open over the video: its comments, or the side panel (the description, Save...) */
    get reading(): boolean {
        return this.comments.shown || this.panel.shown;
    }

    /** Likes or dislikes; pressing the active one again clears it */
    private like(status: string): void {
        var self = this;
        var like = (this.info as WatchInfo).like;
        if (like) {
            var to = like.status === status ? 'INDIFFERENT' : status;
            apply(like, 'status', to, like.commands[to], function () { self.drawAccount(); }, tr('YouTube did not take that.'));
        }
    }

    /** Playlists to save to (Watch later first), ticked when the video is in them; OK adds or removes (its Save button,
     * and the remote's Save to playlist shortcut: own-player.ts saveTo) */
    savePanel(): void {
        var gen = this.gen;
        var self = this;
        var info = this.info;
        openSaveTo(this.panel, { id: this.id, title: info ? info.title : '', channel: this.channel, length: '', info: '' }, false, function (any) {
            if (gen === self.gen) {
                self.saved = any;
                self.drawAccount();
            }
        });
    }

    // ---- panel lists

    /** The Description panel, its lines made when drawn: what comes in while it is open shows (describeAnew) */
    private descriptionPanel(): void {
        var self = this;
        this.describes = function () { return self.descriptionLines(); };
        this.panel.open(tr('Description'), this.describes);
    }

    /** Title with views, date and likes, the channel, the description by paragraph (the details' own, in the app's
     * language as YouTube's app shows it, else the streams'), then YouTube's boxes under it: each its title and note,
     * then its text */
    private descriptionLines(): PanelLine[] {
        var info = this.info;
        var lines: PanelLine[] = [{
            label: this.title.textContent || '',
            under: info ? dots([info.views, info.published].concat(this.votes())) : ''
        }];
        if (this.channel) {
            lines.push({ label: this.channel, under: info ? info.subscribers : '' });
        }
        lines = lines.concat(paragraphs(info && info.description || this.description));
        (info ? info.notes : []).forEach(function (note) {
            lines.push({ label: note.title, under: note.under, heading: true });
            lines = lines.concat(paragraphs(note.text));
        });
        return lines;
    }

    /** Opens the comments over the video (the watch page's own content hidden, as YouTube's), with the first part if
     * prefetched (a shortcut: the page shown first, own-player.ts) */
    openComments(): void {
        var info = this.info as WatchInfo;
        var ahead = this.commentsAhead && this.commentsAhead.token === info.comments ? this.commentsAhead.part : undefined;
        this.commentsAhead = null;
        clearTimeout(this.hideTimer);
        toggleClass(this.el, 'by-watch--comments', true);
        this.comments.open(info.comments, info.commentCount, ahead);
        this.actions.comments(this.id);
    }

    // ---- drawing

    private setStatus(text: string): void {
        setText(this.status, text);
        setShown(this.status, !!text);
    }

    /** "Channel • 23M views • 11y ago" */
    private drawMeta(): void {
        var info = this.info;
        // Channel name left as is: themed() would rewrite "NBA 2K" as a count. No likes or dislikes here: the notes
        // under their buttons show them
        var line = dots([this.channel, info ? themed(info.views) : '', info ? themed(info.age) : '']);
        setText(this.meta, line);
        this.actions.line(line);
    }

    /** "12K likes", "345 dislikes" (those known) */
    private votes(): string[] {
        var likes = this.info && this.info.likes;
        return [likes ? tr('{1} likes', likes) : '', this.dislikeCount !== null && prefs().dislikes ? tr('{1} dislikes', shortCount(this.dislikeCount)) : ''];
    }

    /** Draws the subscribed, liked, disliked and saved states as YouTube does */
    private drawAccount(): void {
        var info = this.info;
        // Subscribed: a round bell button (OK: bell options, Unsubscribe), else the Subscribe pill (each drawn only
        // when it changes: every show draws them)
        var el = this.subscribeButton;
        var bell = subscribed(info && info.subscribe);
        if (bell) {
            setIcon(el, 'bell');
        } else {
            el.removeAttribute('data-icon');
            setText(el, tr('Subscribe'));
        }
        toggleClass(el, 'by-watch-pill', !bell);
        toggleClass(el, 'by-watch-icon', bell);
        var status = info && info.like ? info.like.status : '';
        setIcon(this.likeButton, status === 'LIKE' ? 'liked' : 'like');
        setIcon(this.dislikeButton, status === 'DISLIKE' ? 'disliked' : 'dislike');
        setIcon(this.saveButton, this.saved ? 'saved' : 'save');
        this.drawCount(this.likeButton, this.likeNote, info && info.likes ? info.likes : '');
        this.drawCount(this.dislikeButton, this.dislikeNote, this.dislikeCount !== null && prefs().dislikes ? shortCount(this.dislikeCount) : '');
    }

    /** A count in its small note under a button (an icon drawn anew empties the button: the note goes back in) */
    private drawCount(button: HTMLElement, note: HTMLElement, text: string): void {
        setText(note, text);
        setShown(note, !!text);
        if (text && note.parentNode !== button) {
            button.appendChild(note);
        }
    }

    /** Draws the focused zone: the bar's knob, the buttons' focus, or the related videos (page slid up) */
    private drawZone(): void {
        toggleClass(this.el, 'by-watch--bar', this.zone === 'bar');
        toggleClass(this.el, 'by-watch--related', this.down());
        this.buttons.setFocused(this.zone === 'buttons');
        this.stack.setFocused(this.zone === 'related');
        this.endButtons.setFocused(this.zone === 'end');
    }

    /** Slides the page so the focused row of related videos sits at the theme's position (else unshifted) */
    private place(): void {
        this.drawZone();
        var m = metrics().watch;
        var y = this.down() ? (this.focusTop || m.focusTop) - this.rowsTop - this.stack.top : 0;
        // (the foot under the last row, up into sight where it falls below the screen; none without rows)
        var endTop = this.rowsTop + this.stack.end;
        this.end.style.top = endTop + 'px';
        setShown(this.end, this.stack.rows.length > 0);
        translate(this.body, 0, this.zone === 'end' ? Math.min(y, LAYOUT_HEIGHT - END_ROOM - endTop) : y);
        // Related rows above the focused one are hidden, as on YouTube: only the video shows above it
        var at = this.down() ? this.stack.index : 0;
        this.stack.rows.forEach(function (row, i) {
            toggleClass(row.el, 'by-watch-above', i < at);
        });
    }

    /** Updates the time, the bar (fills scaled, written only on change) and the play-pause icon */
    private update(): void {
        var v = this.video;
        var d = this.actions.length();
        var span = this.actions.live();
        var t = span ? span.at : shownTime(v);
        // The segment's or chapter's name after the time, as on YouTube; live: LIVE or how far behind, over the
        // stream's window
        setText(this.time, span ? liveTime(t, span) : dots([clock(t), this.marks.nameAt(t)]));
        // At the bar's other end its length, or what Settings › Screens › Time in the bar puts after the time in the
        // player's bar (osd.ts lengthText): the time still to play, the time left at its speed, when it ends
        // (none for a live stream, nor while its length is not known)
        var whole = span ? 0 : d;
        var how = prefs().barTime;
        var rate = rateOf(v);
        var now = Date.now();
        setText(this.length, whole ? lengthText(t, whole, how, rate, now) : '');
        // (a paused video's end as a time of day moves on with the clock: told anew as its minute changes, a moment
        // past it as the clock's, main.ts tickClock; no timer while it plays, its time updates tell it, nor once the
        // page hides: hide, also as the app goes out of sight, the player closing)
        // Armed anew only where its moment moved (a jump, a speed, a pause, the minute passed), not at each progress
        // event while the buffer fills after a pause, ~3 a second
        var due = how === 'ends' && v.paused && whole ? now + 60050 - endOf(t, whole, rate, now) % 60000 : 0;
        if (Math.abs(due - this.endDue) >= 1) {
            clearTimeout(this.endTimer);
            this.endDue = due;
            if (due) {
                this.endTimer = setTimeout(this.endMoved, due - now) as unknown as number;
            }
        }
        var share = function (at: number): string {
            return (span ? liveShare(at, span) : d ? Math.min(1, at / d) : 0).toFixed(3);
        };
        var played = share(t);
        var loaded = share(bufferedEnd(bufferedOf(v), t, 1));
        if (played !== this.drawn.played) {
            this.drawn.played = played;
            this.played.style.webkitTransform = 'scaleX(' + played + ')';
        }
        if (loaded !== this.drawn.loaded) {
            this.drawn.loaded = loaded;
            this.loaded.style.webkitTransform = 'scaleX(' + loaded + ')';
        }
        // The knob is drawn only while the bar has the focus
        var knob = this.zone === 'bar' ? (+played * 100).toFixed(1) + '%' : this.drawn.knob;
        if (knob !== this.drawn.knob) {
            this.drawn.knob = knob;
            this.knob.style.left = knob;
        }
        setIcon(this.playButton, v.paused ? 'play' : 'pause');
    }

    /** The pointer moved: shown a while longer (as YouTube's controls stay while it moves) */
    keep(): void {
        this.arm();
    }

    /** Hides the page after prefs().controlsHide seconds without a key while the focus is on the bar or buttons and the video plays
     * (re-armed by a key or by playback resuming) */
    private arm(): void {
        clearTimeout(this.hideTimer);
        var self = this;
        var seconds = prefs().controlsHide;
        if (seconds && this.shown && !this.panel.shown && !this.comments.shown && !this.down() && !this.video.paused) {
            this.hideTimer = setTimeout(function () {
                if (!self.panel.shown && !self.comments.shown && !self.down() && !self.video.paused) {
                    self.hide();
                }
            }, seconds * 1000) as unknown as number;
        }
    }
}

/** A chip of YouTube's notices about a video, as its TV app draws them (its icon name, its words via setNotice): "Includes
 * paid promotion" (paid), its AI label (info). Without words it takes no room, so a chip beside it stands where it would;
 * one hidden for a while (setShown) keeps its room, so the other does not move then */
export function noticeChip(name: string): HTMLElement {
    var el = h('div', 'by-paid by-paid--none');
    el.appendChild(icon(name, 'by-paid-icon'));
    el.appendChild(h('span', ''));
    return el;
}

/** Sets a notice chip's words and shows it ('' hides it) */
export function setNotice(chip: HTMLElement, text: string): void {
    setText(chip.lastChild as HTMLElement, text);
    toggleClass(chip, 'by-paid--none', !text);
    setShown(chip, true);
}
