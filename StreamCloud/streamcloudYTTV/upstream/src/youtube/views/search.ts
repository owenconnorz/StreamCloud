// Search screen, modelled on YouTube's TV app. No rail: a round back arrow at the left (Left
// goes to it; OK on it, or Back, returns to the previous screen). The typed text sits in a
// fixed field at the top, above the on-screen keyboard in YouTube's layout (ui/youtube-keyboard.ts: its language,
// picked as in YouTube's "Select a search language", gives its letters, its words and the suggestions' language; the
// remote's number keys type digits); left of it are YouTube's suggestions for the
// text (api/suggest.ts), or the recent searches while nothing is typed. OK on a suggestion, or
// Search, shows YouTube's result rows under the keyboard and focuses them: the keyboard
// scrolls away under the field. Back returns to the keyboard; typing again replaces the
// results with suggestions. Results for the focused suggestion (or the text, on Search) are
// prefetched; more tiles and shelves load as the focus nears the end. With nothing typed,
// YouTube's "From recommended searches" row shows under the keyboard.

import { h, setClass, setShown, setText, toggleClass, translate } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { ASK_MS, digit, KEY, ownPress } from '../core/keys.js';
import { takesPointer, toPart } from '../core/pointer.js';
import { listen, stopListening } from '../core/platform.js';
import { problem, problemOf } from '../core/problems.js';
import { View } from '../core/view.js';
import { Keyboard } from '../ui/keyboard.js';
import { RowStack } from '../ui/row-stack.js';
import { FilterScreen, filterShelves, FilterStamp, filterStamp, stampHolds } from '../api/filters.js';
import { Rows, search, Video } from '../api/feed.js';
import { prefs, setPref } from '../api/prefs.js';
import { accountSearches, keepSearch, recentSearches, Suggestion, suggestions } from '../api/suggest.js';
import { icon, setIcon } from '../ui/icons.js';
import { KEYBOARD_LANGUAGES, keyboardFor, KeyboardLanguage, keyboardLanguage, recentWith } from '../ui/keyboard-languages.js';
import { PanelLine, SidePanel } from '../ui/side-panel.js';
import { ownKeyboard, TvField } from '../ui/tv-field.js';
import { SearchKeyboard } from '../ui/youtube-keyboard.js';
import { PROBLEM, toast } from '../ui/toast.js';
import { metrics, ScreenTiles, searchDrawnIn, setScreenTiles } from '../ui/theme.js';
import { brandedRows, copied, Paging, rowH, sizeClasses, sizeStack, VideoTiles, withoutVideo } from './tiles.js';

/** Suggestions are requested once typing pauses this long (YouTube's app requests on every key) */
var SUGGEST_MS = 80;
/** Focus resting this long on a suggestion (or on Search) prefetches its results; after a press of its own onto it
 * (not a held key's repeat nor quick taps: core/keys.ts ownPress) right after the frame that moves the focus (ASK_MS) */
var REST_MS = 400;
var SUGGESTIONS_MAX = 10;
/** Suggestions (and the recent searches listed with nothing typed) over rows under the keyboard, a term's results or
 * YouTube's recommended searches: as many as fit above the rows' heading, which starts below the sixth line (ten ran
 * through the heading and into the first tiles) */
var OVER_ROWS = 6;
/** Keyboard languages listed as Recent in its picker */

/** Where the focus is: the back arrow, the suggestions, the keyboard or the results */
type Place = 'back' | 'list' | 'keys' | 'rows';

/** A suggestion's row, built once (its parts rewritten as the suggestions change) */
interface Item {
    el: HTMLElement;
    icon: HTMLElement;
    picture: HTMLImageElement;
    typed: HTMLElement;
    rest: HTMLElement;
    line: HTMLElement;
}

/** Voice search's own end where the device's speech service hears no word and does not end by itself (the Android
 * emulator's listened on for a minute and more, 2026-12-07): the microphone let go after this long without one */
var SILENT_MS = 8000;
/** The same once the service has heard speech begin or end, from its last sign: a service may send no partial words,
 * only the whole at the end, and its answer is not to be cut off (one that hangs after speech still ends) */
var SPOKEN_MS = 15000;

export class SearchView implements View {
    el: HTMLElement;
    private content: HTMLElement;
    private query: HTMLElement;
    /** Voice search's words so far while it listens in the app ('' none yet; null: not listening), and its own end
     * after SILENT_MS without a word (SPOKEN_MS once speech is heard) */
    private hearing: string | null = null;
    private silence = 0;
    private back: HTMLElement;
    private list: HTMLElement;
    private status: HTMLElement;
    private keys: SearchKeyboard;
    private keyboard: Keyboard;
    /** The TV's own keyboard's field, over the shown one while it has the keys (the keyboard's TV keyboard key) */
    private tv: TvField;
    /** The TV's own keyboard is to open as the focus goes in (enter) */
    private tvFirst = false;
    /** The keyboard's language picker */
    private panel: SidePanel;
    private stack = new RowStack('bd-search-rows', rowH(), metrics().searchRowsTop);
    private tiles = new VideoTiles();
    private paging = new Paging(this.tiles, 'search');
    /** The result rows drawn (or the recommended searches') as YouTube sent them, and the filters they were drawn
     * through (Settings › Filters: drawn again when those changed) */
    private results: Rows | null = null;
    private filteredBy: FilterStamp | null = null;
    private at: Place = 'keys';
    private focused = true;
    /** The suggestions shown (or the recent searches), their rows, and the focused one */
    private suggested: Suggestion[] = [];
    private items: Item[] = [];
    private pick = 0;
    /** The term whose results show ('' none) */
    private searched = '';
    /** The rows under the keyboard are YouTube's recommended searches (nothing typed) */
    private recommended = false;
    private suggestTimer = 0;
    private restTimer = 0;
    /** Incremented per request, so a late answer for older text is dropped */
    private suggestAsked = 0;
    private searchAsked = 0;
    /** Where the rows start in the content (measured once) */
    private rowsTop = 0;
    /** How much higher the rows stand with a focused row that grows (sized) */
    private bigUp = 0;

    /** open: OK on a tile (a Short's: with its row's Shorts); onBack: the back arrow (or Back); ahead: prefetches a term's
     * results */
    constructor(private open: (video: Video, shorts?: Video[]) => void, private onBack: () => void, private ahead: (term: string) => void) {
        var self = this;
        this.tiles.shown = function () { return self.stack.rows; };
        this.paging.filter = 'search';
        // (more rows below: the rows drawn as they came grow by them, for refilter)
        this.paging.added = function (shelves, next) {
            if (self.results) {
                self.results = copied(self.results, { shelves: self.results.shelves.concat(shelves), next: next });
            }
        };
        this.el = h('div', 'bd-search');
        setShown(this.el, false);
        this.content = h('div', 'bd-search-content');
        this.query = h('div', 'bd-search-query');
        // (right-to-left text from its own side)
        this.query.setAttribute('dir', 'auto');
        this.back = icon('back', 'by-search-back');
        this.list = h('div', 'by-suggestions');
        this.keys = new SearchKeyboard(prefs().keyboardRecent[0] || keyboardFor(navigator.language), function (text) {
            self.changed(text);
        });
        this.keys.onLanguage = function () { self.pickLanguage(); };
        this.keys.onVoice = function () {
            if (!self.voice()) {
                toast(tr('Voice search does not work on this device.'), undefined, PROBLEM);
            }
        };
        // (the keyboard's height may differ: the rows' place is measured again)
        this.keys.onLayout = function () { self.rowsTop = 0; };
        this.keyboard = this.keys.keyboard;
        this.keyboard.onEnter = function () {
            self.submit(self.keyboard.text);
        };
        for (var i = 0; i < SUGGESTIONS_MAX; i++) {
            this.items.push(this.newItem());
        }
        this.status = h('div', 'bd-search-status');
        this.content.appendChild(this.list);
        this.content.appendChild(this.keyboard.el);
        this.content.appendChild(this.status);
        this.content.appendChild(this.stack.el);
        this.el.appendChild(this.content);
        // The field and the arrow stay where they are, the rest scrolls under them
        this.el.appendChild(h('div', 'by-search-top'));
        this.el.appendChild(this.query);
        // The TV's own keyboard: what is typed there is typed here (suggestions as it changes), Enter searches it
        this.tv = new TvField(this.el, 'bd-search-query', this.query);
        this.tv.input.setAttribute('dir', 'auto');
        this.tv.keys = this.keyboard.el;
        this.tv.onText = function (text) {
            if (text !== self.keyboard.text) {
                self.keyboard.setValue(text);
                self.changed(text);
            }
        };
        this.tv.onDone = function () { self.submit(self.keyboard.text); };
        this.tv.onLeave = function () { self.mark(); };
        this.keys.onTvKeyboard = function () {
            self.tv.enter(self.keyboard.text);
            self.mark();
        };
        this.el.appendChild(this.back);
        this.panel = new SidePanel(this.el);
        this.renderQuery();
        this.mark();
        // A click moves the focus to the part it is in (back after a tile's; the back arrow is itself what is clicked)
        takesPointer(this.el, function (target, under) {
            var part: Place | '' = self.back.contains(target) ? 'back' : self.list.contains(target) ? 'list' :
                self.keyboard.el.contains(target) ? 'keys' : self.stack.el.contains(target) ? 'rows' : '';
            return part ? toPart(under, function (p: Place) { self.go(p); }, self.at, part, part === 'back') : null;
        });
    }

    /** Entering from another screen: focus starts on the keyboard (as in YouTube's app); typing (the viewer went to
     * Search, not the app's start, a profile's start page or voice search): the TV's own keyboard first where that is
     * set (Settings › Screens › Keyboard), once the focus goes in (setFocused: not while the sidebar only shows Search as
     * it passes over it) */
    enter(typing: boolean): void {
        this.at = 'keys';
        this.tvFirst = typing && prefs().keyboard === 'tv' && ownKeyboard();
    }

    /** Voice search (the remote's voice key, a search bar's microphone: Android's speech service listening in the app):
     * "Listening..." in the search field from the press, the words there as they are heard, then what was said searched
     * at once, as YouTube does; Back, or Search hidden, stops it. Where the device's voice screen comes over the app
     * instead, it shows its own. False: no speech input here */
    voice(): boolean {
        // (a second press while it listens: on as it is, its words and its silence kept)
        if (this.hearing !== null) {
            return true;
        }
        var self = this;
        // (no keyboard over the listening: Search shown by the sidebar resting on it was entered to type)
        this.tvFirst = false;
        // Search's own end: SILENT_MS until the service hears speech, then SPOKEN_MS
        var wait = SILENT_MS;
        // (the microphone refused, the device's voice screen over the app instead: if it brings no words, why)
        var denied = false;
        // (the device's speech service failed before it listened, its code told: the voice screen instead, and if it
        // brings no words, the failure told)
        var failed = false;
        var asked = listen(function (said: string) {
            self.stopHearing(false);
            self.submit(said);
        }, function (state: string, text: string) {
            clearTimeout(self.silence);
            if (state === 'ready' || state === 'partial' || state === 'speech') {
                if (state === 'speech') {
                    wait = SPOKEN_MS;
                } else {
                    self.hearing = text;
                    self.renderQuery();
                }
                self.silence = setTimeout(function () { self.heardOut(true); }, wait) as unknown as number;
            } else if (state === 'over' || state === 'denied') {
                // (the device's voice screen came over the app instead: it ends by itself, with words or 'end')
                denied = state === 'denied';
                failed = state === 'over' && !!text;
                if (failed) {
                    problem('warn', 'voice', 'voice search: the speech service failed before it listened (' + text + '); the voice screen instead');
                }
                self.hearing = '';
                self.renderQuery();
            } else if (state === 'nothing' && !denied) {
                self.heardOut(false);
            } else {
                var words = self.hearing;
                self.stopHearing(false);
                if (state === 'error') {
                    problem('warn', 'voice', 'voice search failed: ' + text);
                }
                if (denied) {
                    toast(tr('Voice search needs microphone access. Allow it in Android\'s app permissions.'), 'mic', PROBLEM);
                } else if (state === 'error' && words) {
                    // (the words heard by then searched, not thrown away: the failure is in the log)
                    self.submit(words);
                } else if (state === 'error' || failed) {
                    toast(tr('Voice search did not work this time.'), undefined, PROBLEM);
                }
            }
        });
        if (asked) {
            this.hearing = '';
            this.renderQuery();
        }
        return asked;
    }

    /** No word for SILENT_MS (ask: the service stopped too), or the service heard nothing it could make words of: the
     * listening over; the words heard so far searched, else nothing was heard */
    private heardOut(ask: boolean): void {
        var words = this.hearing;
        this.stopHearing(ask);
        if (words) {
            this.submit(words);
        } else {
            toast(tr('Nothing was heard.'), 'mic');
        }
    }

    show(): void {
        this.tiles.rebrand();
        setShown(this.el, true);
        this.stack.setShown(true);
        if (!stampHolds('search', this.filteredBy)) {
            this.refilter();
        }
        this.mark();
        // Nothing typed: the recent searches, and YouTube's recommended searches under the keyboard
        if (!this.keyboard.text) {
            this.showSuggestions(this.recent());
            this.showRecommended();
            // (the account's searches from its other devices, once they are in)
            var self = this;
            var asked = this.suggestAsked;
            accountSearches().then(function (any) {
                if (any && asked === self.suggestAsked && !self.keyboard.text) {
                    self.showSuggestions(self.recent());
                }
            }, function () { return undefined; });
        }
    }

    /** YouTube's "From recommended searches" under the keyboard (its answer to an empty search; loaded once) */
    private showRecommended(): void {
        if (this.recommended || this.searched) {
            return;
        }
        var asked = ++this.searchAsked;
        var self = this;
        search('').then(brandedRows).then(function (rows) {
            if (asked === self.searchAsked && !self.keyboard.text) {
                self.recommended = true;
                self.drawResults(rows);
                self.mark();
            }
        }, function () { return undefined; });
    }

    hide(): void {
        clearTimeout(this.restTimer);
        // (voice search left: the microphone let go, nothing searched behind another screen)
        if (this.hearing !== null) {
            this.stopHearing(true);
        }
        this.tv.leave();
        this.panel.close();
        // (left with Back from the keys, nothing tells the keyboard its focus is gone: shown again, OK is the
        // focused key's, not a plugged-in keyboard's Enter of before)
        this.keyboard.byKeys = false;
        setShown(this.el, false);
        this.stack.setShown(false);
    }

    /** Updates a just-played video's tiles with its progress */
    setProgress(id: string, progress: number): void {
        this.tiles.setProgress(this.stack, id, progress);
    }

    /** Removes a video's tiles at once (YouTube dropped it: Not interested) */
    removeVideo(id: string): void {
        // (also from the rows as sent, which the filters draw from again)
        if (this.results) {
            this.results = withoutVideo(this.results, id);
        }
        this.paging.drop(this.stack, id);
        this.place();
    }

    setFocused(focused: boolean): void {
        // (the TV's own keyboard where Search was entered for it: on the first focus in after it, whatever the focus was
        // before, so long as it is on the keyboard: not a click into the results)
        var typing = focused && this.tvFirst && this.at === 'keys';
        if (focused) {
            this.tvFirst = false;
        }
        if (typing) {
            this.tv.enter(this.keyboard.text);
        }
        if (focused !== this.focused || typing) {
            this.focused = focused;
            if (!focused) {
                clearTimeout(this.restTimer);
            }
            this.mark();
        }
    }

    /** The panel open over it (null: none; the pointer's layer: core/pointer.ts) */
    layer(): HTMLElement | null {
        return this.panel.layer();
    }

    /** The key is its own before any shortcut (main.ts; the language panel's are by its layer): the numbers while the
     * keyboard can type them */
    ownKeys(code: number): boolean {
        return this.at !== 'rows' && digit(code) >= 0;
    }

    /** Voice search's listening over: the field as before; ask: the device's service stopped too (Back, the silence) */
    private stopHearing(ask: boolean): void {
        clearTimeout(this.silence);
        this.hearing = null;
        if (ask) {
            stopListening();
        }
        this.renderQuery();
    }

    onKey(code: number): boolean {
        if (this.hearing !== null && code === KEY.BACK) {
            this.stopHearing(true);
            return true;
        }
        if (this.tv.onKey(code, this.keyboard)) {
            return true;
        }
        if (this.panel.shown) {
            this.panel.onKey(code);
            if (!this.panel.shown) {
                this.mark();
            }
            return true;
        }
        if (this.at !== 'rows' && this.keyboard.typeKey(code)) {
            // (a plugged-in keyboard typed with the focus on a suggestion or the back arrow: onto the keys, where its
            // Enter searches for what it typed)
            if (this.keyboard.byKeys && this.at !== 'keys') {
                this.go('keys');
            }
            return true;
        }
        switch (this.at) {
            case 'back':
                return this.backKey(code);
            case 'list':
                return this.listKey(code);
            case 'keys':
                return this.keysKey(code);
        }
        return this.rowsKey(code);
    }

    /** The video (or page) whose tile has the focus (none in the keyboard or the suggestions) */
    focusedVideo(): Video | null {
        var row = this.stack.row;
        return this.focused && this.at === 'rows' && row ? this.tiles.video(row.focused) : null;
    }

    /** The focused tile's row in its order */
    focusedRow(): Video[] {
        var row = this.stack.row;
        return this.focused && this.at === 'rows' && row ? this.tiles.videosOf(row) : [];
    }

    filteredAs(): FilterScreen | '' {
        return 'search';
    }

    /** The filters changed (a channel hidden from a tile's menu, Filters on/off): the rows drawn again through them,
     * the focus at the same place (the tile after a hidden one), nothing asked of YouTube */
    refilter(): void {
        if (!this.results || !(this.searched || this.recommended)) {
            return;
        }
        var was = this.stack.index;
        var row = this.stack.row;
        var at = row ? row.index : 0;
        var shown = this.drawResults(this.results);
        if (this.searched) {
            setText(this.status, shown ? '' : tr('Nothing found for "{1}"', this.searched));
        }
        if (!shown && this.at === 'rows') {
            this.at = 'keys';
        } else if (shown && this.at === 'rows') {
            this.stack.focusPlace(was, at);
        }
        this.mark();
    }

    private go(at: Place): void {
        this.at = at;
        this.mark();
        this.restSoon();
    }

    /** Keys on the back arrow: OK goes back, Right to the suggestions (or the keyboard) */
    private backKey(code: number): boolean {
        switch (code) {
            case KEY.OK:
                this.onBack();
                return true;
            case KEY.RIGHT:
                this.go(this.suggested.length ? 'list' : 'keys');
                return true;
        }
        // Back is left to the app (it returns to where Search was opened from)
        return code !== KEY.BACK;
    }

    /** Keys on the suggestions: Up/Down go through them, OK searches one, Right to the keyboard, Left to the arrow */
    private listKey(code: number): boolean {
        switch (code) {
            case KEY.UP:
            case KEY.DOWN:
                var to = this.pick + (code === KEY.UP ? -1 : 1);
                if (to >= 0 && to < this.suggested.length) {
                    this.pick = to;
                    this.go('list');
                }
                return true;
            case KEY.RIGHT:
                this.go('keys');
                return true;
            case KEY.LEFT:
                this.go('back');
                return true;
            case KEY.OK:
                this.submit(this.suggested[this.pick].text);
                return true;
        }
        return false;
    }

    /** Keys on the keyboard: Left at its left edge to the suggestions (or the arrow), Down at its end to the results */
    private keysKey(code: number): boolean {
        if (code === KEY.LEFT && this.keyboard.atLeftEdge) {
            this.go(this.suggested.length ? 'list' : 'back');
            return true;
        }
        if (this.keyboard.onKey(code)) {
            this.restSoon();
            return true;
        }
        if (code === KEY.DOWN && this.stack.rows.length) {
            this.stack.focusRow(0);
            this.go('rows');
            return true;
        }
        return false;
    }

    /** Keys in the results: Up from the first row and Back go back to the keyboard */
    private rowsKey(code: number): boolean {
        var row = this.stack.row;
        if (!row) {
            this.go('keys');
            return true;
        }
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                if (!row.move(code === KEY.LEFT ? -1 : 1)) {
                    // Left at the first tile: the arrow
                    if (code === KEY.LEFT) {
                        this.go('back');
                    }
                    return true;
                }
                this.paging.ahead(this.stack, true);
                return true;
            case KEY.UP:
                if (!this.stack.moveStraight(-1)) {
                    this.go('keys');
                }
                this.mark();
                return true;
            case KEY.DOWN:
                if (this.stack.moveStraight(1)) {
                    this.mark();
                }
                this.paging.ahead(this.stack, false);
                return true;
            case KEY.BACK:
                this.go('keys');
                return true;
            case KEY.OK:
                var video = this.tiles.video(row.focused);
                if (video) {
                    this.open(video, video.short ? this.tiles.videosOf(row) : undefined);
                }
                return true;
        }
        return false;
    }

    private changed(text: string): void {
        // (typed while voice search listens: the typing wins, the microphone let go, the letters in the field)
        if (this.hearing !== null) {
            this.stopHearing(true);
        } else {
            this.renderQuery();
        }
        // Typing again: the results (or recommended searches) give way to suggestions; with the text cleared, the
        // recommended searches return
        if (this.searched && text !== this.searched || this.recommended && text) {
            this.clearResults();
        }
        if (!text) {
            this.showRecommended();
        }
        this.suggest(text.trim(), SUGGEST_MS);
    }

    /** Shows term's suggestions after wait ms (empty term: the recent searches) */
    private suggest(term: string, wait: number): void {
        clearTimeout(this.suggestTimer);
        var asked = ++this.suggestAsked;
        if (!term) {
            this.showSuggestions(this.recent());
            return;
        }
        var self = this;
        this.suggestTimer = setTimeout(function () {
            suggestions(term, self.keys.language.id).then(function (list) {
                if (asked === self.suggestAsked) {
                    self.showSuggestions(list);
                }
            }, function () { return undefined; });
        }, wait) as unknown as number;
    }

    /** Shows term's results (kept among the recent searches) and focuses them once loaded */
    private submit(text: string): void {
        var term = text.trim();
        if (!term) {
            return;
        }
        // (searched by hand while voice search listens, a suggestion or the keyboard's Enter: the microphone let go,
        // no late words or silence over this search)
        if (this.hearing !== null) {
            this.stopHearing(true);
        }
        clearTimeout(this.restTimer);
        this.panel.close();
        keepSearch(term);
        this.keyboard.setValue(term);
        this.renderQuery();
        // Back from the results: the keyboard with the term's suggestions beside it (as YouTube's)
        this.suggest(term, 0);
        this.searched = term;
        this.recommended = false;
        // (the rows shown are the last term's until the reply: not drawn again under this one)
        this.results = null;
        this.paging.stop();
        var asked = ++this.searchAsked;
        // No status text while loading
        setText(this.status, '');
        var self = this;
        search(term).then(brandedRows).then(function (rows) {
            if (asked !== self.searchAsked) {
                return;
            }
            // All of YouTube's rows, as its app shows them (less what Settings › Filters hides)
            var shown = self.drawResults(rows);
            setText(self.status, shown ? '' : tr('Nothing found for "{1}"', term));
            if (shown) {
                self.stack.focusRow(0);
                self.at = 'rows';
            }
            self.mark();
        }, function (e: { status?: number }) {
            // (what the viewer met: an error, without the words searched)
            problemOf('err', 'search', 'the search failed', e);
            if (asked === self.searchAsked) {
                // (a refusal is said as one, with its status: "did not answer" read as the line's fault)
                setText(self.status, e && e.status ? tr('YouTube refused the search ({1}).', e.status) : tr('YouTube did not answer. Try again in a moment.'));
            }
        });
    }

    /** Draws result rows through the filters; false: none is left */
    private drawResults(rows: Rows): boolean {
        var shelves = filterShelves('search', rows.shelves);
        this.results = rows;
        this.filteredBy = filterStamp('search');
        this.paging.set(shelves, rows.next);
        var size = this.previewed || setScreenTiles('search');
        this.sized(size);
        // (its text's rules as these tiles': kept so until the next results, whatever is set meanwhile)
        searchDrawnIn(size);
        this.stack.setRows(this.tiles.rows(shelves, true));
        this.fitSuggestions();
        return shelves.length > 0;
    }

    /** The tiles its results are previewed in behind Settings › Theme › Tile size's page (main.ts tilesBehind; null:
     * none, the sizes set) */
    private previewed: ScreenTiles | null = null;

    /** Its results (or YouTube's recommended searches) drawn in tiles of size, behind the Tile size page while its
     * Search results tab shows (null: in the sizes set again, the page closed or another tab); whether it has any to
     * show. Drawn anew from the rows it holds: nothing asked */
    /** It has results (or recommended searches) to show behind the Tile size page */
    get previewable(): boolean {
        return !!this.results;
    }

    previewIn(size: ScreenTiles | null): boolean {
        this.previewed = size;
        if (!this.results) {
            return false;
        }
        var shown = size || setScreenTiles('search');
        if (!this.tiles.size || this.tiles.size.layout !== shown.layout) {
            // (the focused row and its tile kept, in the preview and after; the rows placed for their pitch)
            var at = this.stack.index;
            var col = this.stack.row ? this.stack.row.index : 0;
            this.sized(shown);
            searchDrawnIn(shown);
            this.stack.setRows(this.tiles.rows(this.paging.shelves, true));
            this.stack.focusPlace(at, col);
            this.place();
        }
        return true;
    }

    /** The results' tiles as Settings › Theme › Tile size sets them for Search (size; results that come while sizes are
     * tried take the ones set: Search never stands behind the Tile size page), taken as results are drawn: the rows'
     * pitch for their height, the stack's as FeedView's (views/tiles.ts sizeStack: where the focused row grows, as
     * Home's, the rows standing bigUp higher), the page's classes */
    private sized(size: ScreenTiles): void {
        var was = this.tiles.size;
        // (the layout names the room under them too)
        if (was && was.layout === size.layout) {
            return;
        }
        var m = metrics();
        this.tiles.setSize(size);
        this.bigUp = size.grow ? m.bigUp : 0;
        var pitch = rowH(size.tile, this.tiles.layout());
        this.stack.setPitch(pitch);
        sizeStack(this.stack, size, pitch, m.searchRowsTop);
        toggleClass(this.el, 'bd-page--big', !!size.grow);
        sizeClasses(this.el, size, true, 'search');
    }

    private clearResults(): void {
        this.results = null;
        this.searched = '';
        this.recommended = false;
        this.searchAsked++;
        this.paging.stop();
        this.stack.clear();
        setText(this.status, '');
    }

    /** The recent searches, as suggestions (as many as fit above the recommended searches) */
    private recent(): Suggestion[] {
        return recentSearches().slice(0, OVER_ROWS).map(function (text) {
            return { text: text };
        });
    }

    private newItem(): Item {
        var el = h('div', 'by-suggestion');
        var item: Item = {
            el: el,
            icon: icon('search', 'by-suggestion-icon'),
            picture: h('img', 'by-suggestion-picture') as HTMLImageElement,
            typed: h('span', 'by-suggestion-typed'),
            rest: h('span', 'by-suggestion-rest'),
            line: h('span', 'by-suggestion-line')
        };
        el.appendChild(item.icon);
        el.appendChild(item.picture);
        el.appendChild(item.typed);
        el.appendChild(item.rest);
        el.appendChild(item.line);
        setShown(el, false);
        this.list.appendChild(el);
        // A click is OK on the suggestion
        var self = this;
        var index = this.items.length;
        takesPointer(el, function () {
            if (index >= self.suggested.length) {
                return null;
            }
            self.pick = index;
            return {};
        });
        return item;
    }

    /** How many suggestions fit: all, or over rows under the keyboard those above the rows' heading */
    private room(): number {
        return this.stack.rows.length ? OVER_ROWS : SUGGESTIONS_MAX;
    }

    /** Rows came under the keyboard: the suggestions that fit over them (drawn again only where fewer do) */
    private fitSuggestions(): void {
        if (this.suggested.length > this.room()) {
            this.showSuggestions(this.suggested);
        }
    }

    /** Replaces the shown suggestions with those of all that fit (rows are reused; only their parts are rewritten) */
    private showSuggestions(all: Suggestion[]): void {
        var typed = this.keyboard.text.trim().toLowerCase();
        var list = all.slice(0, this.room());
        this.suggested = list;
        for (var i = 0; i < this.items.length; i++) {
            var s = list[i];
            var item = this.items[i];
            setShown(item.el, !!s);
            if (!s) {
                continue;
            }
            // A person's or thing's picture, else the search icon (a clock for recent searches)
            setShown(item.picture, !!s.image);
            setShown(item.icon, !s.image);
            if (s.image && item.picture.getAttribute('src') !== s.image) {
                item.picture.src = s.image;
            }
            setIcon(item.icon, typed ? 'search' : 'history');
            // As YouTube: the typed part plain, the rest bold
            var shown = s.name || s.text;
            var cut = typed && shown.toLowerCase().indexOf(typed) === 0 ? typed.length : 0;
            setText(item.typed, shown.slice(0, cut));
            setText(item.rest, shown.slice(cut));
            setText(item.line, s.line || '');
        }
        this.pick = Math.min(this.pick, Math.max(0, list.length - 1));
        if (this.at === 'list' && !list.length) {
            this.at = 'keys';
        }
        this.mark();
    }

    /** Prefetches the results of the suggestion (or Search) the focus rests on */
    private restSoon(): void {
        clearTimeout(this.restTimer);
        var self = this;
        this.restTimer = setTimeout(function () {
            var term = (self.at === 'list' ? (self.suggested[self.pick] || { text: '' }).text :
                self.at === 'keys' && self.keyboard.focusedLabel === self.keys.enter ? self.keyboard.text : '').trim();
            if (term && term !== self.searched) {
                self.ahead(term);
            }
        }, ownPress() ? ASK_MS : REST_MS) as unknown as number;
    }

    private renderQuery(): void {
        // (while voice search listens: the words heard so far, else "Listening...", in the hint's look)
        var text = this.hearing === null ? this.keyboard.text : this.hearing;
        setText(this.query, text || (this.hearing === null ? this.keys.hint : tr('Listening…')));
        setClass(this.query, text ? 'bd-search-query' : 'bd-search-query bd-search-query--empty');
    }

    /** YouTube's "Select a search language": the ones picked lately, then all; the choice changes the keyboard and the
     * suggestions (asked again for what is typed) */
    private pickLanguage(): void {
        var self = this;
        var now = this.keys.language;
        var line = function (l: KeyboardLanguage): PanelLine {
            return { label: l.name, chosen: l === now, action: function () { self.setLanguage(l.id); } };
        };
        var head: PanelLine[] = [{ label: tr('Change the language of the search keyboard and suggestions'), plain: true, heading: true },
            { label: tr('Recent'), heading: true }];
        this.panel.open(tr('Select a search language'), head.concat(recentWith(prefs().keyboardRecent, now.id).map(keyboardLanguage).map(line), [{ label: tr('All languages'), heading: true }],
            KEYBOARD_LANGUAGES.map(line)));
        this.mark();
    }

    /** (the one left stays among the recent ones, also the TV's own the first time) */
    private setLanguage(id: string): void {
        setPref('keyboardRecent', recentWith(prefs().keyboardRecent, id, this.keys.language.id));
        this.keys.setLanguage(id);
        this.renderQuery();
        this.suggest(this.keyboard.text.trim(), 0);
    }

    private mark(): void {
        var f = this.focused;
        this.keyboard.setFocused(f && this.at === 'keys' && !this.panel.shown && !this.tv.active);
        this.stack.setFocused(f && this.at === 'rows');
        toggleClass(this.back, 'by-search-back--focused', f && this.at === 'back');
        for (var i = 0; i < this.items.length; i++) {
            toggleClass(this.items[i].el, 'by-suggestion--focused', f && this.at === 'list' && i === this.pick);
        }
        this.place();
    }

    /** In the results the keyboard scrolls away under the field and the focused row lands under it */
    private place(): void {
        var inRows = this.at === 'rows';
        // (read before the class below changes anything)
        if (inRows && !this.rowsTop) {
            this.rowsTop = this.stack.el.offsetTop;
        }
        // (Else the keyboard's last line shows between the field and the rows)
        toggleClass(this.content, 'by-search--rows', inRows);
        if (!inRows) {
            translate(this.content, 0, 0);
            return;
        }
        translate(this.content, 0, metrics().searchRowsTop - this.bigUp - this.rowsTop - this.stack.top);
    }
}
