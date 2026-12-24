// A channel's page, laid out like YouTube's TV app: full screen (no rail),
// banner and search bar on top, avatar beside name, handle and subscribers,
// three description lines with "...more" (opens About in a side panel).
// Buttons: Play mix, Subscribe, then sub pages (Videos, Live, Playlists; Shorts
// where they show on channel pages: api/filters.ts channelPages), each opening
// as its own page over this one, and Shortcut (a button of the
// remote for the channel: views/shortcuts.ts). Below, the shelves as rows
// (FeedView). Down enters the rows and slides the header away; Up walks back
// to the buttons, "...more" and the search bar. Positions come from
// metrics.channel, the look from themes/<id>.css. Resting focus on a sub
// page button prefetches that page; images are released while hidden.

import { fitImg, h, releaseImages, restoreImages, setShown, setSrc, setText, standsBy, toggleClass, translate } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY } from '../core/keys.js';
import { takesPointer, toPart } from '../core/pointer.js';
import { View } from '../core/view.js';
import { Channel, channelOpened, keptChannel } from '../api/channel.js';
import { Page, Rows, Video } from '../api/feed.js';
import { channelPages, shortsShown } from '../api/filters.js';
import { prefs } from '../api/prefs.js';
import { drawSubscribe, pressSubscribe } from '../ui/account.js';
import { icon } from '../ui/icons.js';
import { bannerLight } from '../ui/picture-light.js';
import { Pills } from '../ui/pills.js';
import { PanelLine, paragraphs, SidePanel } from '../ui/side-panel.js';
import { sizeIn } from '../ui/text-sizes.js';
import { metrics, shownSizes, themed } from '../ui/theme.js';
import { fadeIn, FeedHost, FeedTexts, FeedView, SearchBar } from './videos.js';

/** A stored page this old is shown, then refreshed in the background */
var RENEW_MS = 30 * 60 * 1000;
/** Placeholder for the channel's rows once the feed owns them */
var NO_ROWS: Rows = { title: '', shelves: [], next: '' };
/** The description: about this many characters (the rest is in About), then trimmed to fit three drawn lines */
var DESCRIPTION_CHARS = 180;
var DESCRIPTION_LINES = 3;

/** Focus location: search bar, "...more", buttons, or rows */
type Place = 'bar' | 'more' | 'buttons' | 'rows';

/** What the circle or tile the channel was opened from showed, so the page can show it at once; fresh: YouTube's blue
 * dot (new videos, so fetch the page anew instead of using the stored one) */
export interface KnownChannel {
    title: string;
    picture: string;
    fresh?: boolean;
}

export class ChannelView extends FeedHost implements View {
    el: HTMLElement;
    private head: HTMLElement;
    private banner: HTMLImageElement;
    /** The fade over the banner (darker over a light one; a plain band where there is no cover: Settings › Channel
     * banner: Black, or the channel has none: plain) */
    private shade: HTMLElement;
    private plain = false;
    private avatar: HTMLImageElement;
    private name: HTMLElement;
    private subtitle: HTMLElement;
    private description: HTMLElement;
    private descriptionText: HTMLElement;
    private more: HTMLElement;
    private bar: SearchBar;
    private buttonRow: HTMLElement;
    private buttons = new Pills('by-pill--focused');
    private subscribeButton: HTMLElement | null = null;
    private subscribeLabel: HTMLElement | null = null;
    private rowsBox: HTMLElement;
    private panel: SidePanel;
    private channel: Channel | null = null;
    private at: Place = 'buttons';
    private focused = true;
    /** Sub pages by button index, and whether the Shorts tab was offered among them */
    private pageAt: { [at: number]: Page } = {};
    private shortsTab = false;
    /** The description shown (fitted: trimmed to three lines after layout), and the size of the page headers' text it was
     * fitted at (Settings › Theme › Text size: fitted anew as the page shows in another) */
    private said = '';
    private fitted = false;
    private fittedAt = 0;
    /** Name and avatar shown from `known` before YouTube's reply */
    private early = false;
    /** Its page, and whether it has shown (built ahead it has not yet: api/channel.ts keptChannel's unseen) */
    private of: Page;
    private seen = false;

    /** open: OK on a tile; openPage: opens a sub page over this one; search: OK on the search bar; known: name and
     * avatar to show at once; shortcut: its Shortcut button (none: no button) */
    constructor(page: Page, texts: FeedTexts, private open: (video: Video, shorts?: Video[]) => void, private openPage: (page: Page) => void,
        search: (voice: boolean) => void, known?: KnownChannel, private shortcut?: (c: Channel) => void) {
        super();
        var self = this;
        this.of = page;
        this.el = h('div', 'by-channel');
        this.banner = fitImg('by-channel-banner bd-fade');
        this.el.appendChild(this.banner);
        this.shade = this.el.appendChild(h('div', 'by-channel-shade')) as HTMLElement;
        this.rowsBox = h('div', 'by-channel-rows');
        this.el.appendChild(this.rowsBox);
        this.head = h('div', 'by-channel-head');
        var named = h('div', 'by-channel-named');
        this.avatar = h('img', 'by-channel-avatar bd-fade') as HTMLImageElement;
        var lines = h('div', 'by-channel-lines');
        this.name = h('div', 'by-channel-name');
        this.subtitle = h('div', 'by-channel-subtitle');
        lines.appendChild(this.name);
        lines.appendChild(this.subtitle);
        named.appendChild(this.avatar);
        named.appendChild(lines);
        this.description = h('div', 'by-channel-description');
        this.descriptionText = h('span', '');
        this.description.appendChild(this.descriptionText);
        this.more = this.description.appendChild(h('span', 'by-channel-more', ' ' + tr('...more'))) as HTMLElement;
        // Shown with the description, not alone while loading
        setShown(this.more, false);
        this.buttonRow = h('div', 'by-channel-buttons');
        this.head.appendChild(named);
        this.head.appendChild(this.description);
        this.head.appendChild(this.buttonRow);
        this.el.appendChild(this.head);
        // YouTube's reply takes ~0.7 s; show the known name and avatar meanwhile
        // (the circle's picture is already loaded and big enough)
        if (known && known.picture) {
            setText(this.name, known.title);
            setSrc(this.avatar, known.picture);
            this.early = true;
        }
        // Search bar on top of everything, as in YouTube's app
        this.el.appendChild(h('div', 'by-channel-top'));
        this.bar = new SearchBar(this.el, 'by-channel', search);
        this.feed = new FeedView(function (renew) {
            // Rows from the cache or storage, else from YouTube; a renew fetches fresh rows behind the shown ones
            // (built ahead and not shown yet: not counted as an opened page until show())
            return keptChannel(page, renew ? 'renew' : known && known.fresh ? 'new' : 'kept', !self.seen).then(function (c) {
                // The feed owns the rows; do not hold them here too
                var rows = c.rows;
                c.rows = NO_ROWS;
                // Build the header once; a later renew only updates it (buttons and focus stay)
                if (!self.channel) {
                    self.setChannel(c);
                } else {
                    self.renewHead(c);
                }
                return rows;
            });
        }, texts, open, { pad: metrics().channel.pad, refreshMs: RENEW_MS, freshUnfocused: true, filter: 'channel',
            // (its tiles as Settings › Theme › Tile size gives channel pages: taken as it opens)
            tiles: 'channel' });
        this.rowsBox.appendChild(this.feed.el);
        this.panel = new SidePanel(this.el);
        setShown(this.el, false);
        this.place();
        // A click moves the focus to the part it is in (back after a tile's; the description is itself what is clicked)
        takesPointer(this.el, function (target, under) {
            var part: Place = self.bar.holds(target) ? 'bar' : self.description.contains(target) && self.hasMore() ? 'more' :
                self.buttonRow.contains(target) ? 'buttons' : 'rows';
            return toPart(under, function (p: Place) { self.go(p); }, self.at, part, part === 'more');
        });
    }

    show(): void {
        if (!this.seen) {
            this.seen = true;
            channelOpened(this.of);
            this.bannerAfter();
        }
        standsBy(this.el, false);
        restoreImages(this.el);
        setShown(this.el, true);
        this.feed.show();
        this.offerShorts();
        if (this.channel && (!this.fitted || this.fittedAt !== sizeIn(shownSizes(), 'headers'))) {
            setText(this.descriptionText, this.said);
            this.fitDescription();
        }
    }

    /** Its rows drawn again through the filters, and its buttons with the Shorts tab where Shorts now show or not */
    refilter(): void {
        this.feed.refilter();
        this.offerShorts();
    }

    /** The buttons drawn anew where the Shorts tab is to show and does not, or the other way round (Settings › Filters ›
     * Shorts changed since) */
    private offerShorts(): void {
        var c = this.channel;
        if (c && this.shortsTab !== shortsShown('channel') && c.pages.some(function (p) { return !!p.shorts; })) {
            this.drawButtons(c);
            this.setFocused(this.focused);
            this.place();
        }
    }

    /** The page shows for the first time with its banner in already (it was built ahead): the banner is left out of
     * the first frame and fades in right after. Drawn for the first time it alone takes the TV ~0.15 s (a 1280 px
     * picture decoded and scaled over the banner's 32 tiles), which the whole page waited for; the rest of the page
     * takes ~0.13 s */
    private bannerAfter(): void {
        var banner = this.banner;
        if (!/bd-fade--in/.test(banner.className)) {
            return;
        }
        banner.style.webkitTransition = 'none';
        banner.style.opacity = '0';
        // (the frame after the one the page comes on in)
        requestAnimationFrame(function () {
            requestAnimationFrame(function () {
                banner.style.webkitTransition = banner.style.opacity = '';
            });
        });
    }

    hide(): void {
        this.panel.close();
        standsBy(this.el, false);
        setShown(this.el, false);
        this.feed.hide();
        releaseImages(this.el);
    }

    /** Shown at its rows, its header slid away, as after Down from its buttons (a page made for the preview behind
     * Settings › Theme › Tile size alone: its tiles in view; nothing kept of it after) */
    inRows(): void {
        this.go('rows');
    }

    /** Loads and draws out of sight, standing by from the start */
    drawAhead(): void {
        standsBy(this.el, true);
        setShown(this.el, true);
        this.feed.drawAhead(true);
    }

    /** Out of sight but kept drawn, its header's pictures too (false: no rows yet, hidden) */
    standBy(): boolean {
        this.panel.close();
        if (!this.feed.keep()) {
            this.hide();
            return false;
        }
        restoreImages(this.el);
        setShown(this.el, true);
        standsBy(this.el, true);
        return true;
    }

    /** Closed for good (Back): its rows stop as well */
    destroy(): void {
        this.feed.destroy();
    }

    setFocused(focused: boolean): void {
        this.focused = focused;
        this.feed.setFocused(focused && this.at === 'rows');
        this.buttons.setFocused(focused && this.at === 'buttons');
        toggleClass(this.description, 'by-channel-description--focused', focused && this.at === 'more');
        this.bar.setFocused(focused && this.at === 'bar');
    }

    /** Play mix's preview while the focus rests on it, played in the banner after its delay, as YouTube's (null:
     * none) */
    headerPreview(): { id: string; frame: HTMLElement; delay: number; sound: boolean } | null {
        var c = this.channel;
        var p = c && c.mix && c.mixPreview;
        return p && this.focused && this.at === 'buttons' && this.buttons.at === 0 ? { id: p.id, frame: this.banner, delay: p.delay, sound: p.sound } : null;
    }

    /** The player's preview plays in the banner's place, under the page (PeekLook.under): the banner's picture gives
     * way to it, and the shade, the name, the buttons and the search bar show on the video, as YouTube's */
    previewing(on: boolean): void {
        toggleClass(this.el, 'by-channel--preview', on);
        // (a plain band, the cover off or none: the usual fade meanwhile, the band would hide the video)
        toggleClass(this.shade, 'by-channel-shade--plain', !on && this.plain);
    }

    /** The focused tile's video (null while focus is in the header) */
    focusedVideo(): Video | null {
        return this.at === 'rows' ? this.feed.focusedVideo() : null;
    }

    focusedRow(): Video[] {
        return this.at === 'rows' ? this.feed.focusedRow() : [];
    }

    /** The panel open over it (null: none; the pointer's layer: core/pointer.ts) */
    layer(): HTMLElement | null {
        return this.panel.layer();
    }

    onKey(code: number): boolean {
        if (this.panel.shown) {
            this.panel.onKey(code);
            return true;
        }
        if (this.at === 'rows') {
            if (this.feed.onKey(code)) {
                return true;
            }
            if (code === KEY.UP) {
                this.go('buttons');
                return true;
            }
            return false;
        }
        if (this.at === 'bar' && this.bar.onKey(code)) {
            return true;
        }
        if (this.at === 'bar' || this.at === 'more') {
            switch (code) {
                case KEY.OK:
                    this.aboutPanel();
                    return true;
                case KEY.DOWN:
                    this.go(this.at === 'bar' && this.hasMore() ? 'more' : 'buttons');
                    return true;
                case KEY.UP:
                    this.go('bar');
                    return true;
            }
            return code !== KEY.BACK;
        }
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                this.buttons.move(code === KEY.LEFT ? -1 : 1);
                return true;
            case KEY.DOWN:
                if (this.feed.focusable) {
                    this.go('rows');
                }
                return true;
            case KEY.OK:
                this.buttons.press();
                return true;
            case KEY.UP:
                this.go(this.hasMore() ? 'more' : 'bar');
                return true;
        }
        return false;
    }

    /** There is an About to open (description, more text, facts) */
    private hasMore(): boolean {
        var c = this.channel;
        return !!c && !!(c.description || c.about || c.facts.length);
    }

    /** Builds the header and buttons from the channel (Play mix first, as YouTube does) */
    private setChannel(c: Channel): void {
        var self = this;
        this.channel = c;
        // The cover (Settings › Screens › Channel banner; Black: a plain dark band), and a darker fade behind the
        // name and buttons where it is light there (the head's part of the banner's box)
        var cover = prefs().channelBanner !== 'black' ? c.banner : '';
        this.plain = !cover;
        toggleClass(this.shade, 'by-channel-shade--plain', !cover);
        toggleClass(this.shade, 'by-channel-shade--light', false);
        setSrc(this.banner, cover);
        if (cover) {
            bannerLight(cover, metrics().channel.cover, function (light) {
                if (self.channel === c) {
                    toggleClass(self.shade, 'by-channel-shade--light', !!light);
                }
            });
        }
        if (!this.early) {
            setSrc(this.avatar, c.avatar);
        }
        // (a reply without a name keeps the tile's, shown early)
        if (c.title || !this.early) {
            setText(this.name, c.title);
        }
        setText(this.subtitle, counts(c.subtitle));
        var said = short(c.description);
        setText(this.descriptionText, said);
        // As YouTube: "...more" whenever there is an About to open
        setShown(this.more, this.hasMore());
        this.said = said;
        this.fitDescription();
        this.drawButtons(c);
        this.setFocused(this.focused);
        this.place();
        // Fade in what is new (only the rest if name and avatar were shown early), with the rows
        if (this.early) {
            fadeIn(this.subtitle);
            fadeIn(this.description);
            fadeIn(this.buttonRow);
        } else {
            fadeIn(this.head);
        }
        fadeIn(this.rowsBox);
    }

    /** The buttons: Play mix, Subscribe, the sub pages offered, Shortcut; the focus on the first */
    private drawButtons(c: Channel): void {
        var self = this;
        this.buttonRow.innerHTML = '';
        this.buttons.clear();
        this.pageAt = {};
        this.subscribeButton = null;
        this.subscribeLabel = null;
        var add = function (label: string, press: () => void): HTMLElement {
            return self.buttonRow.appendChild(self.buttons.add(h('div', 'by-pill', label), press)) as HTMLElement;
        };
        if (c.mix) {
            add(tr('Play mix'), function () { self.open(c.mix as Video); });
        }
        var sub = c.subscribe;
        if (sub) {
            this.subscribeButton = add('', function () {
                // Uses the current subscription (renewHead may replace it)
                pressSubscribe(self.channel!.subscribe!, c.title, self.panel, function () {
                    self.drawSubscribe();
                    self.panel.refresh();
                });
            });
            // (a bell, shown by the theme while subscribed, and the text)
            this.subscribeButton.appendChild(icon('bell', 'by-pill-icon by-pill-bell'));
            this.subscribeLabel = this.subscribeButton.appendChild(h('span')) as HTMLElement;
        }
        this.shortsTab = shortsShown('channel');
        channelPages(c.pages).forEach(function (p) {
            self.pageAt[self.buttons.count] = p.page;
            add(p.title, function () { self.openPage(p.page); });
        });
        if (this.shortcut) {
            add(tr('Shortcut'), function () { self.shortcut!(c); });
        }
        this.buttons.focus(0);
        this.drawSubscribe();
    }

    /** Trims the description at a word until it fits three lines with "...more" (wide letters wrap sooner; a fourth
     * line would push the buttons into the rows) */
    private fitDescription(): void {
        var said = this.said;
        this.fittedAt = sizeIn(shownSizes(), 'headers');
        var line = parseFloat(window.getComputedStyle(this.description).lineHeight);
        var fits = DESCRIPTION_LINES * line + 1;
        var height = this.description.offsetHeight;
        // Not laid out while a video covers the app; fitted on show
        this.fitted = height > 0;
        // A seventh off at a time (by the heights' share would cut a whole line for a word on a fourth one)
        for (var i = 0; this.fitted && line && i < 8 && height > fits; i++) {
            said = cutAtWord(said, Math.floor(said.length * 0.85));
            setText(this.descriptionText, said);
            height = this.description.offsetHeight;
        }
    }

    /** The sub page whose button has the focus (null: none), prefetched once the focus rests there (main.ts) */
    focusedPage(): Page | null {
        return this.at === 'buttons' && this.focused && !this.panel.shown ? this.pageAt[this.buttons.at] || null : null;
    }

    /** About panel: name and subscribers, full description by paragraph, facts */
    private aboutPanel(): void {
        var c = this.channel as Channel;
        var lines: PanelLine[] = [{ label: c.title, under: counts(c.subtitle) }];
        lines = lines.concat(paragraphs(c.about || c.description));
        c.facts.forEach(function (fact) {
            lines.push({ label: fact, plain: true });
        });
        this.panel.open(tr('About'), lines);
    }

    private go(at: Place): void {
        this.at = at;
        this.setFocused(this.focused);
        this.place();
    }

    /** Updates the changing header parts from a refreshed channel: counts and subscription state */
    private renewHead(c: Channel): void {
        setText(this.subtitle, counts(c.subtitle));
        if (this.channel && this.channel.subscribe && c.subscribe) {
            this.channel.subscribe = c.subscribe;
            this.drawSubscribe();
        }
    }

    /** Draws Subscribe, or Subscribed with its bell (the theme's by-pill--on) */
    private drawSubscribe(): void {
        if (this.subscribeButton && this.subscribeLabel) {
            drawSubscribe(this.subscribeButton, this.subscribeLabel, this.channel && this.channel.subscribe, 'by-pill--on');
        }
    }

    /** Focus in the header: rows start below it. Focus in the rows: the header slides away and the rows move up
     * under the search bar */
    private place(): void {
        var m = metrics();
        var inRows = this.at === 'rows';
        var down = (inRows || !this.channel ? m.channel.rowsTopDown : m.channel.rowsTop) - m.rowsTop;
        translate(this.rowsBox, 0, down);
        translate(this.head, 0, inRows ? m.channel.rowsTopDown - m.channel.rowsTop : 0);
        toggleClass(this.el, 'by-channel--rows', inRows);
    }
}

/** About three lines of a description, cut at a word end */
function short(description: string): string {
    var flat = description.replace(/\s+/g, ' ');
    return flat.length <= DESCRIPTION_CHARS ? flat : cutAtWord(flat, DESCRIPTION_CHARS);
}

/** text cut to at most n characters, at the end of a word where there is one */
function cutAtWord(text: string, n: number): string {
    var cut = text.lastIndexOf(' ', n);
    return text.slice(0, cut > 0 ? cut : n);
}

/** A channel line ("@handle • 2.68M subscribers • 1.2K videos") with counts in the theme's style, handle unchanged */
function counts(line: string): string {
    return line.split(' \u2022 ').map(function (part) { return part.charAt(0) === '@' ? part : themed(part); }).join(' \u2022 ');
}
