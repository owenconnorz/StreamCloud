// Settings in three columns: the categories on the left; the focused one's
// settings in the middle, each with how it is set under its name (small
// headings among them); the focused setting on the right, in the look of
// YouTube's TV app's (picture, description, choices as buttons with the set
// one ticked, a note on the focused choice). A category of one setting (a
// page of its own, Live chat) shows it on the right at once, wide, without the
// middle. An add-on's settings are one row in the middle (a group): the right
// side lists them as the middle does, and OK on one shows its choices there
// in place of the list (Left or Back: the list again). Right or OK go a
// column further (a page opens); OK sets a choice (or toggles it where
// several can be set); Left or Back go back a column, then to the rail. Each
// category, and each group, keeps the setting it was on while the app runs
// (nothing of it is stored: a start begins at the first); the lists keep the
// focused row centred once they scroll. The categories: the app's own
// settings (api/prefs.ts, saved at once), Account & phone (History, phone
// linking, and the account's History & data settings that have an effect
// here, fetched when Settings shows), then About (the version, the device;
// under it Update, which looks for a newer version and installs it, and Check
// for new versions, in a build that checks). Clearing a history asks first, with YouTube's question.

import { Centring, fitImg, h, keepCentredIn, measureCentring, setShown, setSrc, setText, toggleClass, translate } from '../core/dom.js';
import { language, LANGUAGES, setLanguage, tr, trn } from '../core/i18n.js';
import { KEY, restMs } from '../core/keys.js';
import { holding, takesPointer } from '../core/pointer.js';
import { android, foundOnNetwork } from '../core/platform.js';
import { cardsShown, hasHomeCards } from '../api/home-cards.js';
import { hasHomeRows, removeRow, rowChanges, rowsShown } from '../api/home-rows.js';
import { nativeHook } from '../player/engine.js';
import { applyBuffer, applyEffects, applyPip, effectsWork, EQ_BASS_BOOST, EQ_OFF, equalizerPresets, pipWorks } from '../android/effects.js';
import { lineDown } from '../player/networks.js';
import { keysState } from '../player/keys.js';
import { noted } from '../core/problems.js';
import { storageRefused } from '../core/store.js';
import { dayMonth, localClock } from '../core/time.js';
import { aiDue, hiddenTotal, listMeta, reportName } from '../api/aislist.js';
import { shortCount, VIEWS } from '../api/dislikes.js';
import { hasDownloads } from '../api/downloads.js';
import { View } from '../core/view.js';
import { AccountGroup, AccountSetting, historySettings } from '../api/account-settings.js';
import { Ask } from '../api/feed.js';
import { FilterScreen } from '../api/filters.js';
import { ALWAYS, audioLanguages, countries, languageName, offeredLanguages } from '../api/languages.js';
import { channelChanges, ChannelCaptions, channelList, forgetChannels, setChannel } from '../api/channel-captions.js';
import { forgetSpeeds, keptCount, KeptSpeed, keptSpeeds, setKeptSpeed, speedChanges, speedName, SPEEDS, SpeedsOf } from '../api/speeds.js';
import { AI_NAME, BOOSTS, CAPTION_SIZES, Choice, CLOCK_STYLES, Choices, ChoiceSetting, HIGHEST, HomeRow, MARGINS, prefDefault, prefs, Prefs, setNames, setPref, Value, VOLUMES, JUMPS } from '../api/prefs.js';
import { keyName, shortcutOf, shortcuts } from '../api/shortcuts.js';
import { PARTS } from '../api/sponsorblock.js';
import { codecPlays, codecUntried, hdrBlocked, hdrState, routeState, smallScreen, soundName, soundPlays, SOUNDS } from '../api/streams.js';
import { appVersion } from '../api/version.js';
import { account } from '../api/youtube.js';
import { apply, askToClear } from '../ui/account.js';
import { choiceButton, choiceTile } from '../ui/choice-button.js';
import { holdRest, REPEAT_GAP_MS } from '../ui/colours.js';
import { keyboardFor, recentWith } from '../ui/keyboard-languages.js';
import { LanguagePicker } from '../ui/language-picker.js';
import { ADD, customOf, FULL, NOT_KEPT, removeCustomLogo } from '../ui/custom-logos.js';
import { APP_NAME, hasHomeLogos, hasHomeScreen, homeIconChoices, homeLogoPicture, homeName, NO_CHANNEL, NO_ENTRY, NO_FILE,
    NO_ROOT, oneLine, onHomeRefused, setHomeIcon, setHomeName, shownHomeIcon, takeCustomIcon } from '../ui/home-screen.js';
import { ACCOUNT, chooseLogo, drawLogo, logoChoices, logoFile, LOGOS, shownLogo, takeAccountLogo, takeCustomLogo } from '../ui/logo.js';
import { TextPage } from '../ui/text-page.js';
import { CAPTION_STYLES } from '../player/captions.js';
import { ChatSettings, chatSummary } from '../player/chat-settings.js';
import { Question } from '../ui/question.js';
import { NOT_PICTURE, TOO_BIG, TOO_LARGE, TOO_LARGE_BY_ADDRESS } from '../ui/pictures.js';
import { PROBLEM, toast } from '../ui/toast.js';
import { dimShow } from '../ui/dim.js';
import { screenOff } from '../ui/screen-off.js';
import { backUp, canBackUp, findBackup, restore, seeFiles } from '../api/backup.js';
import { LOADING_SIGNS } from '../ui/signs.js';
import { allLooks, applyLookSoon, applySlides, applyTheme, customLook, keepCustom, lookApplied, lookOf, lookPart, lookParts, matchingLook, MINE, SAVED,
    savedLooks, setLook, setLookPart, subsLayout, themes, TOPICS, tryLook, tryWholeLook } from '../ui/theme.js';
import { ColourMode, ColourPage } from './colour-page.js';
import { IconPage } from './icon-page.js';
import { TextSizePage } from './text-size-page.js';
import { TileSizePage } from './tile-size-page.js';
import { TileScreen } from '../ui/tile-sizes.js';
import { ProblemsPage, problemsHint, problemsTitle } from './problems-page.js';
import { ShortcutHost, ShortcutsPage } from './shortcuts.js';
import { SignPreview, signSays } from './sign-preview.js';
import { SongLook, SongPreview } from './song-preview.js';

/** A setting: name, description, picture ('' for none); its choices, or the steps to link a phone (code: shows a TV
 * code, for a phone on another network), or lines to read (info: asked each time it is drawn); open: Right or OK opens
 * its own page (its one choice too, its note always shown) */
interface Setting {
    label: string;
    summary: string;
    /** Its picture at the top of the right side ('' none; a function: asked each time it is drawn) */
    picture: string | (() => string);
    choices?: Choices;
    /** The line under its name when none of its choices is set ('' none) */
    unset?: string;
    /** Its line, where naming the choice set from its list would make the list for each row drawn (a speed of its own:
     * 77 choices in each of up to 300 rows) */
    named?: () => string;
    steps?: string[];
    /** Linking a phone: with a code shown (code), or by casting on the same network (wifi) */
    code?: boolean;
    wifi?: boolean;
    info?: () => string[];
    open?: () => void;
    /** Its choices are tiles in a grid of this many columns (the Branding settings: the arrows move in it, OK held
     * removes a removable one); its top is small and stays while only the tiles scroll */
    grid?: number;
    /** Its choices are shown over the app (the Theme settings): Settings narrows to them while they have the focus, the
     * screen behind in view (onPreview); the choice the focus is on is shown on the app (onFocus), and OK's is set and
     * drawn there (its checkmark first: ui/theme.ts applyLookSoon) */
    preview?: boolean;
    /** Told the choice the focus is on as it moves there, and null once it leaves them (shown on the app: onApp; the
     * Loading spinner's by its own preview) */
    onFocus?: (value: Value | null) => void;
    /** Its choices change with what is set (Theme: Custom and saving come and go): drawn anew after OK, not only ticked */
    redraw?: boolean;
    /** Its choices a list that grows (the looks: one's saved ones join them): a smaller picture and slimmer buttons */
    compact?: boolean;
    /** Its settings (an add-on's: group()): the right side lists them as the middle lists a category's, each with how it
     * is set, instead of choices; Right or OK go into the list, OK on one shows that one's choices there (a page's:
     * opens it), Left or Back go back up a level */
    group?: Setting[];
    /** A group's list as shown on the right (built when it first shows, kept with the setting it is on) */
    groupList?: Rows;
    /** A group whose settings change (Subtitles per channel's channels): made anew as it shows after a change (remade;
     * stamp: counts the changes, made: the count it was made at, -1 not yet) */
    remake?: { stamp: () => number; settings: () => Setting[] };
    made?: number;
    /** Its name in the middle's list where that is not its own (an add-on of one setting: the add-on's) */
    name?: string;
    /** The setting a choice opens in place of these choices (Auto-hide's margins; null: the choice is set as any):
     * OK shows that one's choices there, Left or Back come back to these, on that choice */
    opens?: (value: Value) => Setting | null;
}

/** The pages of Settings' own, by the names it holds them under, in the order one is looked for before another (the
 * typing page opens over Colours and Filters: it is before them). A page not named here gets no key and is not
 * closed with Settings: one list, so a new page is added once */
var SUBS = ['languages', 'chat', 'keys', 'log', 'donate', 'typing', 'colours', 'icons', 'sizes', 'tileSizes'];

/** A page of Settings' own over it: it takes every key while shown */
interface SubPage {
    shown: boolean;
    onKey(code: number): boolean;
    layer(): HTMLElement | null;
    close(): void;
}

/** A rail page the app can start on */
export interface StartPage {
    id: string;
    label: string;
}

/** Focus resting this long on "Link with TV code" requests a code from YouTube */
var CODE_REST_MS = 300;
/** How long YouTube's TV code stays valid */
var CODE_MS = 5 * 60000;
/** The longest name a saved theme takes */
var THEME_NAME_MAX = 30;
/** A name for AiSList's reports at most (typed on the text page) */
var REPORT_NAME_MAX = 40;
/** A keyword's length at most (typed on the text page) */
var KEYWORD_MAX = 40;
/** Margin keeping the focused choice inside the right side's view */
var ROOM = 24;

/** Android: MeeTube's cards on the TV's home screen, each kind on or off (api/home-cards.ts; the home screen shows the
 * change at once). None where the shell has no cards (LG TVs, Android shells built before them) */
function homeScreen(): (Setting | string)[] {
    if (!hasHomeCards()) {
        return [];
    }
    var kind = function (label: string, summary: string, name: keyof Prefs): Setting {
        return onHome(label, summary, name, tr('none on the home screen'), cardsShown);
    };
    return [
        tr('The TV\'s home screen'),
        kind(tr('Continue watching'), tr('Videos you left partway, as cards on the TV\'s home screen that play on where you stopped'), 'homeContinue'),
        kind(tr('Next video'), tr('After a video you watched to its end: the one Up next had for it'), 'homeNext'),
        kind(tr('New videos'), tr('The newest videos of your subscriptions you have not watched, as Subscriptions last showed them'), 'homeNew'),
        kind(tr('Watch later'), tr('The first videos of your Watch later list, as its page last showed them'), 'homeLater')
    ].concat(hasHomeRows() ? [homeRows()] : []);
}

/** A kind of card or a row of MeeTube's own on the TV's home screen, on or off (off: its note); the home screen is told
 * at once (shown, with nothing: the setting's value is none of its arguments) */
function onHome(label: string, summary: string, name: keyof Prefs, off: string, shown: () => void): Setting {
    return pref(label, summary, pic('location'), name, onOff('', off), function () { shown(); });
}

/** Android TV: MeeTube's own rows on the TV's home screen (api/home-rows.ts): Subscriptions', Home's and Watch later's,
 * each on or off, then the viewer's own (a channel's or a playlist's Shortcut button makes one), each to take away. The
 * own ones are listed as the group first shows, and anew after a change (Setting.remake) */
function homeRows(): Setting {
    var row = function (label: string, summary: string, name: keyof Prefs): Setting {
        return onHome(label, summary, name, tr('not on the home screen'), rowsShown);
    };
    var built = [
        row(tr('Subscriptions'), tr('The newest videos of your subscriptions, as a row of their own'), 'homeRowSubs'),
        row(tr('Home'), tr('The videos Home shows you, as a row of their own'), 'homeRowHome'),
        row(tr('Watch later'), tr('Your Watch later list, as a row of its own'), 'homeRowLater')
    ];
    return { label: tr('Rows'), summary: tr('YouTube rows on the TV\'s home screen; each refreshes itself while StreamCloud is closed'),
        picture: pic('location'), group: built, made: -1, remake: { stamp: rowChanges, settings: function () {
            var own = prefs().tvRows;
            return built.concat(own.length ? own.map(ownRow) : [noOwnRows()]);
        } } };
}

/** A row of the viewer's own: kept, or taken away */
function ownRow(r: HomeRow): Setting {
    return pick(r.title, tr('A row of its videos on the TV\'s home screen'), pic('location'), [
        { value: true, name: tr('On the home screen'), note: '' },
        { value: false, name: tr('Remove'), note: tr('its row is taken away from the home screen') }
    ], function () { return true; }, function (value) {
        if (!value) {
            removeRow(r.browseId);
        }
    });
}

/** No row of the viewer's own yet: how one comes */
function noOwnRows(): Setting {
    var s = pick(tr('Your rows'), tr('Rows of a channel\'s or a playlist\'s videos'), pic('location'), [{ value: NONE, name: tr('No rows of your own'),
        note: tr('a channel\'s or a playlist\'s Shortcut button makes one'), off: true }], function () { return -1; }, function () { return; });
    s.unset = tr('none yet');
    return s;
}

/** YouTube's settings picture by name (reused for the app's own settings) */
function pic(name: string): string {
    return 'https://www.gstatic.com/ytlr/img/' + name + '.png';
}

/** A setting with choices (a list, or made when shown): now() gives the set value, set() changes it */
function pick(label: string, summary: string, picture: string | (() => string), list: Choice[] | (() => Choice[]), now: () => Value,
    set: (value: Value) => void): Setting {
    return { label: label, summary: summary, picture: picture, choices: { list: typeof list === 'function' ? list : function () { return list as Choice[]; },
        isSet: function (value) { return value === now(); }, choose: set } };
}

/** An app pref with choices (then: called after a choice) */
function pref<K extends keyof Prefs>(label: string, summary: string, picture: string, name: K, list: Choice[] | (() => Choice[]),
    then?: (value: Value) => void): Setting {
    return pick(label, summary, picture, list, function () { return prefs()[name] as unknown as Value; }, function (value) {
        setPref(name, value as unknown as Prefs[K]);
        if (then) {
            then(value);
        }
    });
}

/** The Android app's sound effects (android/effects.ts), none where the page has no video layer of the app's */
function soundEffects(): Setting[] {
    if (!effectsWork()) {
        return [];
    }
    return [
        pref(tr('Equalizer'), tr('Shapes the sound of videos during playback'), pic('clear_search_history'), 'equalizer', function () {
            var list: Choice[] = [
                { value: EQ_OFF, name: tr('Off'), note: '' },
                { value: EQ_BASS_BOOST, name: tr('Bass boost'), note: tr('more bass, the highs as they are') }
            ];
            equalizerPresets().forEach(function (name, i) {
                list.push({ value: i, name: name, note: '' });
            });
            return list;
        }, applyEffects),
        pref(tr('Spatial sound'), tr('A wider sound from the TV\'s speakers'), pic('clear_search_history'), 'spatial', [
            { value: 0, name: tr('Off'), note: '' },
            { value: 1, name: tr('Light'), note: tr('a little wider') },
            { value: 2, name: tr('Wide'), note: tr('as wide as it goes, for speakers') }
        ], applyEffects),
        pref(tr('Volume boost'), tr('Makes videos louder than they are, without distortion'), pic('clear_search_history'), 'volumeBoost', BOOSTS.map(function (b) {
            return b === 100 ? { value: b, name: tr('Off'), note: tr('as loud as the video is') } : { value: b, name: b + ' %', note: '' };
        }), applyEffects),
        pref(tr('Buffer size'), tr('How much of a video is loaded ahead. A larger one helps where 4K videos stop to load'), pic('clear_search_history'), 'bufferSize', [
            { value: 0, name: tr('Small'), note: tr('about {1} seconds ahead, the least memory', 20) },
            { value: 1, name: tr('Medium'), note: tr('about {1} seconds ahead', 30) },
            { value: 2, name: tr('Large'), note: tr('up to {1} seconds ahead, as the TV\'s memory allows', 60) },
            { value: 3, name: tr('Extra large'), note: tr('up to {1} seconds ahead, as the TV\'s memory allows', 120) }
        ], applyBuffer)
    ].concat(pipWorks() ? [
        pref(tr('Picture in picture'), tr('What Home does in a video on the whole screen'), pic('clear_search_history'), 'pip',
            onOff(tr('the video goes on in a small window'), tr('the video stops, as the app goes off the screen')), applyPip)
    ] : []).concat(effectsWork() ? [
        pref(tr('Background audio'), tr('What Home does in a playing video'), pic('clear_search_history'), 'backgroundAudio',
            onOff(tr('its sound plays on, the picture gone'), tr('the video stops, as the app goes off the screen')), applyPip)
    ] : []);
}

/** A Theme setting's onFocus over the app (Theme, Font): the choice the focus is on shown on the app
 * (show) as the Colours page shows a colour: after a key of its own at once (ui/theme.ts draws it in the frame after
 * the next), after keys soon after one another once they rest (ui/colours.ts holdRest: a look restyles the app, not at
 * a held key's repeats; within: keys closer than this are a hold, for a choice that costs next to nothing to show, as
 * the loading sign's: ui/colours.ts REPEAT_GAP_MS); the one set again (show(null)) on the choice set (isSet: the
 * setting's own) and as the focus leaves the choices; nothing set */
export function onApp(isSet: (value: Value) => boolean, show: (value: string | null) => void, within?: number): (value: Value | null) => void {
    var timer = 0;
    var movedAt = 0;
    var pending: Value | null = null;
    var shown = function (): void {
        show(pending === null || isSet(pending) ? null : String(pending));
    };
    return function (value) {
        clearTimeout(timer);
        pending = value;
        if (value === null) {
            shown();
            return;
        }
        var now = Date.now();
        var rest = holdRest(now - movedAt, within);
        movedAt = now;
        if (rest) {
            timer = setTimeout(shown, rest) as unknown as number;
        } else {
            shown();
        }
    };
}

/** An on/off setting's choices, with notes for on and off */
function onOff(on: string, off: string): Choice[] {
    return [{ value: true, name: tr('On'), note: on }, { value: false, name: tr('Off'), note: off }];
}

/** Settings › Screens › Song screen or Song background (name: which): their choices over the app (Setting.preview), the
 * one the focus is on shown on a sample song screen at the left with the other setting as set, its name under the
 * cover and its note under the window (views/song-preview.ts) */
function songSetting(brand: Brand, label: string, summary: string, name: 'songScreen' | 'songBackground', choices: Choice[]): Setting {
    var setting = pref(label, summary, pic('clear_watch_history'), name, choices);
    setting.preview = true;
    setting.onFocus = function (value) {
        var choice: Choice | null = null;
        for (var i = 0; i < choices.length && value !== null; i++) {
            if (choices[i].value === value) {
                choice = choices[i];
            }
        }
        var set = prefs();
        brand.song(choice ? { style: name === 'songScreen' ? String(value) : set.songScreen,
            background: name === 'songBackground' ? String(value) : set.songBackground, title: choice.name, artist: 'StreamCloud', note: choice.note } : null);
    };
    return setting;
}

/** Settings › Screens › Clock: the screens' clock in one of its styles (api/prefs.ts CLOCK_STYLES, ui/clock.ts) or off.
 * The style the focus is on is drawn on the clock in the corner as Theme's are on the app (onApp: at once after a key
 * of its own, a held key's once it rests; a hold as the loading sign's, REPEAT_GAP_MS: one small clock built anew,
 * not the app restyled), the one set again as the focus leaves them; OK sets it (draw: the clock drawn with a style
 * tried, null as set) */
function clockSetting(draw: (style: string | null) => void): Setting {
    var names: { [style: string]: string } = { date: tr('Time and date'), normal: tr('Plain'), dial: tr('Dial'), flip: tr('Flip'), segment: tr('Segment'), pixel: tr('Pixel'),
        day: tr('Day') };
    var setting = pref(tr('Clock'), tr('The time of day in the top right corner of the app\'s screens'), 'screen-clock.png', 'clock',
        CLOCK_STYLES.map(function (style) { return { value: style, name: names[style], note: '' }; }).concat([{ value: 'off', name: tr('Off'), note: '' }]),
        function () { draw(null); });
    setting.onFocus = onApp(setting.choices!.isSet, draw, REPEAT_GAP_MS);
    return setting;
}

/** Settings › Screens › Auto-hide: the sidebar, the search bar with the clock, Subscriptions' channels, each out of sight
 * until the viewer goes to it, and under its part each margin (wanted 2026-12-09: with the sidebar chosen, its margin's
 * setting in the same area, greyed out where it does not apply): Left margin under the sidebar,
 * Top margin under the search bar and clock, each with how it is set, greyed while its part is not ticked; OK on one
 * shows its choices in its place (Setting.opens: tried on the app as the focus moves), Left or Back come back here.
 * Live: each part is taken by the running app (apply: main.ts autoHide, after the key's own frame), the sidebar sliding
 * away or back and the clock hiding or showing behind the choices. The channels are offered only where the box of
 * Subscriptions' layout in force is ticked (the column at the side hides with the sidebar, the row at the top with the
 * search bar: ui/theme.ts channelsHidden), right under that box, before its margin; a line comes or goes only under the
 * one OK was on, which keeps the focus. Drawn anew after each choice: a margin greyed or not, the channels come or
 * gone (tryIt: a margin tried on the app, null: the one set) */
function autoHideSetting(apply: () => void, tryIt: (side: string, px: number | null) => void): Setting {
    var margins: { [value: string]: Setting } = { 'margin-left': marginSetting('left', apply, tryIt), 'margin-top': marginSetting('top', apply, tryIt) };
    // (its name and how it is set, read as set: no list of its own made at each draw; its description as its note)
    var margin = function (value: string, px: number, on: boolean): Choice {
        var s = margins[value];
        return { value: value, name: s.label + ': ' + px + ' px', note: s.summary, off: !on };
    };
    var setting = several(tr('Auto-hide'), tr('Parts of the screens that slide out of sight until you go to them, for more room for the videos'),
        pic('location'), 'autoHide', function () {
            var on = prefs().autoHide;
            var side = subsLayout() === 'side';
            // (Subscriptions' channels right under the part they hide with, once that is ticked: at the list's end, as
            // they came until 2026-12-09, they confused)
            var channels: Choice | null = on.indexOf(side ? 'sidebar' : 'top') < 0 ? null : { value: 'channels', name: tr('Subscriptions\' channels'),
                note: side ? tr('they slide in as you press Left') : tr('they slide down as you go up') };
            var list: Choice[] = [{ value: 'sidebar', name: tr('Sidebar'), note: tr('it slides in as you press Left') }];
            if (channels && side) {
                list.push(channels);
            }
            list.push(margin('margin-left', prefs().autoHideLeft, on.indexOf('sidebar') >= 0),
                { value: 'top', name: tr('Search bar and clock'), note: tr('they show as you go up to the search bar or open the sidebar') });
            if (channels && !side) {
                list.push(channels);
            }
            list.push(margin('margin-top', prefs().autoHideTop, on.indexOf('top') >= 0));
            return list;
        }, undefined, apply);
    setting.unset = tr('Off');
    setting.redraw = true;
    setting.opens = function (value) {
        return margins[String(value)] || null;
    };
    return setting;
}

/** Settings › Screens › Auto-hide › Left margin (side 'left': where the screens beside the hidden sidebar start) or Top
 * margin ('top': where their rows start with the search bar hidden), one of MARGINS (px), each account's own, opened from
 * Auto-hide's choices (autoHideSetting) while its part is ticked there. Its choices over the app
 * (Setting.preview), the one the focus is on shown there as Theme's are (onApp: at once after a key of its own, a held
 * key's once it rests: each lays the screen behind out anew), with its part hidden also where Auto-hide does not hide
 * it, so that it is seen; the one set again as the focus leaves them (try: main.ts tryMargins). OK sets it (then: the
 * app takes it, main.ts autoHide) */
function marginSetting(side: string, apply: () => void, tryIt: (side: string, px: number | null) => void): Setting {
    var left = side === 'left';
    var setting = pref(left ? tr('Left margin') : tr('Top margin'),
        left ? tr('How far from the left edge the screens start while Auto-hide hides the sidebar') :
            tr('How far from the top the rows start while Auto-hide hides the search bar and clock'),
        pic('location'), left ? 'autoHideLeft' : 'autoHideTop', MARGINS.map(function (px) { return { value: px, name: px + ' px', note: '' }; }), apply);
    setting.preview = true;
    // (every value tried, the one set too: it shows with its part hidden; null only as the focus leaves them)
    setting.onFocus = onApp(function () { return false; }, function (px) { tryIt(side, px === null ? null : Number(px)); });
    return setting;
}

/** What comes at a video's end: nothing (-1: the player closes), the next video at once (0), or after an "Up next"
 * countdown of so many seconds (Autoplay, Next in a playlist) */
function waits(): Choice[] {
    var after = function (s: number): Choice {
        return { value: s, name: tr('After {1} seconds', s), note: tr('"Up next" counts down, then the next video plays') };
    };
    return [
        { value: -1, name: tr('Off'), note: tr('the player closes at a video\'s end') },
        { value: 0, name: tr('Right away'), note: tr('the next video plays at once') },
        after(3), after(5), after(10)
    ];
}

/** Autoplay: off, or the next video after an "Up next" countdown of so many seconds (overrides the account's own
 * autoplay setting) */
function autoplay(): Setting {
    return pick(tr('Autoplay'), tr('When a video ends, the next one plays. When on, this overrides your YouTube account\'s autoplay setting.'),
        pic('autoplay'), waits, function () {
            return prefs().autoplay ? prefs().autoplayWait : -1;
        }, function (value) {
            var seconds = value as number;
            setPref('autoplay', seconds >= 0);
            if (seconds >= 0) {
                setPref('autoplayWait', seconds);
            }
        });
}

/** Value of the "More languages" choice in Subtitles and Audio language */
var MORE = '+';

/** The prefs a language is picked for in the search over all languages ("More languages") */
type LanguagePref = 'captions' | 'audioLanguage';

/** Subtitles turned on automatically: a language (the app's, the default ones, those added via "More languages"); a
 * choice in the player sets it too. more: opens the search over all languages */
function subtitles(more: (pref: LanguagePref) => void): Setting {
    return pick(tr('Subtitles'), tr('Subtitles that turn on automatically'), pic('language'), function () {
        var now = prefs().captions;
        var on = tr('on in every video with subtitles, translated by YouTube if needed');
        var list: Choice[] = [{ value: '', name: tr('Off'), note: tr('only when you turn them on in the player') }];
        offeredLanguages().forEach(function (code) {
            list.push({ value: code, name: languageName(code), note: on });
        });
        if (now && !list.some(function (c) { return c.value === now; })) {
            list.push({ value: now, name: languageName(now), note: tr('as chosen in the player') });
        }
        return list.concat([{ value: MORE, name: tr('More languages'), note: tr('find any language YouTube translates subtitles to; it joins this list') }]);
    }, function () {
        return prefs().captions;
    }, function (value) {
        if (value === MORE) {
            more('captions');
        } else {
            setPref('captions', value as string);
        }
    });
}

/** "Follow the default": a channel's own subtitles forgotten */
var FOLLOW = '=';

/** Subtitles per channel (api/channel-captions.ts): whether a choice in the player is its channel's, then each channel
 * with subtitles of its own (OK: its choices, Follow the default forgetting it) after Forget all. The channels are
 * made as the list first shows, and anew as it shows after a change (Setting.remake): opening Settings makes none */
function subtitlesPerChannel(): Setting {
    var on = pref(tr('Subtitles per channel'), tr('Whether a subtitle choice in the player is for that video\'s channel only'), pic('language'),
        'captionsPerChannel', onOff(tr('a choice in the player is remembered for the video\'s channel; Subtitles stays the default for the others'),
            tr('a choice in the player is for every video after it')));
    return { label: on.label, summary: on.summary, picture: on.picture, group: [on], made: -1, remake: { stamp: channelChanges, settings: function () {
        var channels = channelList();
        return [on].concat(channels.length ? [forgetChannelsSetting()].concat(channels.map(channelSetting)) : [noChannels()]);
    } } };
}

/** Subtitles per channel's list with no channel in it: how one comes */
function noChannels(): Setting {
    var s = pick(tr('Remembered channels'), tr('The channels with subtitles of their own'), pic('language'), [{ value: NONE, name: tr('No channels remembered'),
        note: tr('with Subtitles per channel on, turn subtitles on or off in a video: its channel keeps that'), off: true }], function () { return -1; }, function () { return; });
    s.unset = tr('none yet');
    return s;
}

/** Forget all: every channel follows the default again (OK on its one choice; drawn anew: none left). Its line says how
 * many are remembered (made anew with the list after a change) */
function forgetChannelsSetting(): Setting {
    var s = pick(tr('Forget all channels'), tr('Every channel follows the default again'), pic('clear_watch_history'), function () {
        var n = channelList().length;
        return [n ? { value: 1, name: tr('Forget them all'), note: tr('Channels remembered: {1}', n) } :
            { value: NONE, name: tr('No channels remembered'), note: '', off: true }];
    // (never shown as set: an action)
    }, function () { return -1; }, forgetChannels);
    s.unset = tr('Channels remembered: {1}', channelList().length);
    s.redraw = true;
    return s;
}

/** A channel's subtitles: Follow the default (forgets it), else Off or a language, as Subtitles offers them (the one
 * it has too); the default's own only where it is the channel's (the default changed since), as a choice to forget it
 * by. What it has is kept here (a choice made here sets it; a change elsewhere makes the rows anew): drawing a long
 * list's lines reads no list. A change keeps it at its place in the list (place), a forget and a choice in the same
 * visit too */
function channelSetting(c: ChannelCaptions, place: number): Setting {
    var mine: Value = c.captions;
    // (one kept before its name was known: its id)
    return pick(c.name || c.id, tr('Subtitles in this channel\'s videos'), pic('language'), function () {
        var now = prefs().captions;
        var on = tr('on in this channel\'s videos, translated by YouTube if needed');
        var list: Choice[] = [{ value: FOLLOW, name: tr('Follow the default'), note: tr('as Subtitles: {1}', now ? languageName(now) : tr('Off')) }];
        var codes = [''].concat(offeredLanguages());
        if (mine !== FOLLOW && codes.indexOf(mine as string) < 0) {
            codes.push(mine as string);
        }
        codes.forEach(function (code) {
            if (code !== now || code === mine) {
                list.push(code ? { value: code, name: languageName(code), note: on } : { value: '', name: tr('Off'), note: tr('off in this channel\'s videos') });
            }
        });
        return list;
    }, function () {
        return mine;
    }, function (value) {
        var kept = setChannel(c.id, c.name, value === FOLLOW ? null : value as string, place);
        mine = kept === null ? FOLLOW : kept;
    });
}

/** The speeds (api/speeds.ts SPEEDS), made as a list of them is opened */
function speedChoices(): Choice[] {
    return SPEEDS.map(function (rate) {
        return { value: rate, name: speedName(rate), note: '' };
    });
}

/** Speed per channel, Speed per video (api/speeds.ts): whether a speed chosen in the player is kept for its channel,
 * for the video, then each one with a speed of its own (OK: its speeds, or forgetting it) after Forget all. Made as
 * Subtitles per channel's (subtitlesPerChannel): the rows as the list first shows, and anew as it shows after a change */
function speedsPer(of: SpeedsOf): Setting {
    var on = of === 'videos' ? pref(tr('Speed per video'), tr('Whether a speed chosen in a video is kept for that video'), pic('clear_search_history'),
        'speedPerVideo', onOff(tr('a speed chosen in a video comes back when you play it again (the last 300 videos)'),
            tr('a video keeps no speed of its own'))) :
        pref(tr('Speed per channel'), tr('Whether a speed chosen in a video is kept for its channel'), pic('clear_search_history'), 'speedPerChannel',
            onOff(tr('a speed chosen in a video is kept for its channel; Playback speed stays the default for the others'),
                tr('a channel keeps no speed of its own')));
    return { label: on.label, summary: on.summary, picture: on.picture, group: [on], made: -1, remake: { stamp: function () { return speedChanges(of); }, settings: function () {
        var all = keptSpeeds(of);
        return [on].concat(all.length ? [forgetSpeedsSetting(of, all.length)].concat(all.map(function (k, place) {
            return keptSpeedSetting(of, k, place);
        })) : [noSpeeds(of)]);
    } } };
}

/** A speed list with nothing in it: how one comes */
function noSpeeds(of: SpeedsOf): Setting {
    var videos = of === 'videos';
    var s = pick(videos ? tr('Remembered videos') : tr('Remembered channels'), videos ? tr('The videos with a speed of their own') :
        tr('The channels with a speed of their own'), pic('clear_search_history'), [{ value: NONE, name: videos ? tr('No videos remembered') :
            tr('No channels remembered'), note: videos ? tr('with Speed per video on, choose a speed in a video: it keeps it') :
            tr('with Speed per channel on, choose a speed in a video: its channel keeps it'), off: true }], function () { return -1; }, function () { return; });
    s.unset = tr('none yet');
    return s;
}

/** Forget all (OK on its one choice; drawn anew: none left). Its line says how many are remembered (n: made anew with
 * the list after a change) */
function forgetSpeedsSetting(of: SpeedsOf, n: number): Setting {
    var videos = of === 'videos';
    var s = pick(videos ? tr('Forget all videos') : tr('Forget all channels'), videos ? tr('Every video starts at its channel\'s speed or the default again') :
        tr('Every channel follows the default again'), pic('clear_watch_history'), function () {
        var left = keptCount(of);
        return [left ? { value: 1, name: tr('Forget them all'), note: videos ? tr('Videos remembered: {1}', left) : tr('Channels remembered: {1}', left) } :
            { value: NONE, name: videos ? tr('No videos remembered') : tr('No channels remembered'), note: '', off: true }];
    // (never shown as set: an action)
    }, function () { return -1; }, function () { forgetSpeeds(of); });
    s.unset = videos ? tr('Videos remembered: {1}', n) : tr('Channels remembered: {1}', n);
    s.redraw = true;
    return s;
}

/** A channel's or a video's speed: forgotten (a channel follows the default, a video its channel's or the default), or
 * one of the speeds (the default's only where it is its own: the default changed since, as a choice to forget it by).
 * What it has is kept here, as channelSetting's, and its line named from it (named: the list made only as it opens);
 * a change keeps it at its place in the list (place) */
function keptSpeedSetting(of: SpeedsOf, k: KeptSpeed, place: number): Setting {
    var videos = of === 'videos';
    var mine: Value = k.speed;
    var forget = videos ? tr('Forget it') : tr('Follow the default');
    var s = pick(k.name || k.id, videos ? tr('The speed of this video') : tr('The speed of this channel\'s videos'), pic('clear_search_history'), function () {
        var now = prefs().speed;
        var list: Choice[] = [{ value: FOLLOW, name: forget, note: videos ? tr('it starts at its channel\'s speed or the default') :
            tr('as Playback speed: {1}', speedName(now)) }];
        SPEEDS.forEach(function (rate) {
            if (rate !== now || rate === mine) {
                list.push({ value: rate, name: speedName(rate), note: '' });
            }
        });
        return list;
    }, function () {
        return mine;
    }, function (value) {
        var kept = setKeptSpeed(of, k.id, k.name, value === FOLLOW ? null : value as number, place);
        mine = kept === null ? FOLLOW : kept;
    });
    s.named = function () {
        return mine === FOLLOW ? forget : speedName(mine as number);
    };
    return s;
}

/** Audio language: where a video has dubs, the one a start plays (api/streams.ts startTrack): its own audio, or its
 * dub in a language, offered as Subtitles offers them (the app's, the default ones, those added there; the one set; any
 * other by "More languages"), each where the video has one (else its own); the player's audio menu changes it for a
 * video only. more: opens the search over all languages */
function audioLanguage(more: (pref: LanguagePref) => void): Setting {
    return pick(tr('Audio language'), tr('The preferred language for available audio dubs'), pic('language'), function () {
        var dub = tr('its dub in this language where it has one, else its own audio');
        return ([{ value: '', name: tr('Original'), note: tr('the video\'s own audio') }] as Choice[]).concat(audioLanguages().map(function (code) {
            return { value: code, name: languageName(code), note: dub };
        }), [{ value: MORE, name: tr('More languages'), note: tr('any other language, found by its name') }]);
    }, function () {
        return prefs().audioLanguage;
    }, function (value) {
        if (value === MORE) {
            more('audioLanguage');
        } else {
            setPref('audioLanguage', value as string);
        }
    });
}

/** The value of a list's Off (several: none of its choices set) */
var NONE = '';

/** A held Up or Down draws the right side once it rested this long (ms; repeats come ~50-100 apart) */
var PANEL_REST_MS = 150;

/** The prefs that are lists of choices, each set by itself (several) */
type ListPref = 'skip' | 'dearrowOptions' | 'listButtons' | 'hideHome' | 'hideSubs' | 'hideSearch' | 'hideChannel' | 'hideLater' | 'hideRelated' |
    'homeRows' | 'keywordsIn' | 'autoHide' | 'watchButtons';

/** An app pref listing several choices, each turned on and off by itself; offNote: an Off first (with that note) that sets
 * none of them (set while none is; chosen again then, the default ones are set again); then: called after a choice */
function several(label: string, summary: string, picture: string, name: ListPref, list: () => Choice[], offNote?: string, then?: () => void): Setting {
    return {
        label: label,
        summary: summary,
        picture: picture,
        choices: {
            list: function () {
                var off: Choice[] = offNote ? [{ value: NONE, name: tr('Off'), note: offNote }] : [];
                return off.concat(list());
            },
            isSet: function (id) {
                return id === NONE ? !prefs()[name].length : prefs()[name].indexOf(id as string) >= 0;
            },
            choose: function (id) {
                var on = prefs()[name];
                setPref(name, id === NONE ? (on.length ? [] : prefDefault(name)) : on.indexOf(id as string) >= 0 ? on.filter(function (one) { return one !== id; }) : on.concat([id as string]));
                if (then) {
                    then();
                }
            },
            many: true
        }
    };
}

function sponsorBlock(): Setting {
    // SponsorBlock's logo (from github.com/ajayyy/SponsorBlock), bundled with the app
    return several('SponsorBlock', tr('Skips the parts of videos that SponsorBlock\'s users marked. Choose the kinds to skip.'), 'sponsorblock.png', 'skip',
        function () { return PARTS.map(function (k) { return { value: k.id, name: k.name, note: k.note }; }); }, tr('nothing is skipped'));
}

/** DeArrow's options (used while it is on) */
function dearrowOptions(): Setting {
    var options: Choice[] = [
        { value: 'thumbnails', name: tr('Thumbnails'), note: tr('the frames DeArrow\'s users chose from the video') },
        { value: 'frames', name: tr('Random frames'), note: tr('where no frame was chosen, one from the video (YouTube\'s thumbnail until DeArrow has it ready)') },
        { value: 'tidy', name: tr('Tidy titles'), note: tr('every title in Title Case, without shouting capitals, emoji or extra exclamation marks') }
    ];
    return several(tr('DeArrow options'), tr('What DeArrow changes besides the titles its users wrote.'), 'dearrow.png', 'dearrowOptions', function () { return options; });
}

/** The kinds of tiles a screen's filter hides (api/filters.ts isKind) */
function tileKinds(): Choice[] {
    return [
        { value: 'live', name: tr('Live'), note: tr('streams live now') },
        { value: 'upcoming', name: tr('Upcoming'), note: tr('premieres and streams not out yet') },
        { value: 'watched', name: tr('Watched'), note: tr('videos you have watched nine tenths of or more') },
        { value: 'mixes', name: tr('Mixes'), note: tr('YouTube\'s mixes of a video and others like it') },
        { value: 'playlists', name: tr('Playlists'), note: tr('playlists, and shows made of them') },
        { value: 'members', name: tr('Members only'), note: tr('videos for a channel\'s members') }
    ];
}

/** A screen's filter: the kinds of tiles it hides */
function hideOn(label: string, summary: string, name: ListPref): Setting {
    return several(label, summary, pic('clear_watch_history'), name, tileKinds, tr('every kind shows'));
}

/** The prefs that are lists of names the viewer added (Settings › Filters) */
type NamesPref = 'hiddenRows' | 'hiddenChannels' | 'keywords' | 'aiChannels' | 'aiNever';

/** The line that adds a name (a keyword typed) */
var ADD_NAME = -1;

/** A list of names hidden (NamesList.name: rows, channels, keywords) */
interface NamesList {
    label: string;
    summary: string;
    picture: string;
    name: NamesPref;
    /** Each name's note */
    note: string;
    /** The line shown when the list is empty, and its note (how one is added) */
    none: string;
    noneNote: string;
    /** A first line that adds one (OK: add(put), put(name) adding a name: one already listed, any case, is that one) */
    add?: { name: string; note: string; add: (put: (name: string) => void) => void };
}

/** A list of names hidden: OK on one shows its tiles again, again hides them (those taken off stay listed, in their
 * place, while the app runs and the same profile's settings are in use: another's never shows them) */
function namesList(o: NamesList): Setting {
    var listed: string[] = [];
    var listedOf: Prefs | null = null;
    var name = o.name;
    var add = o.add;
    var adds: Choice[] = add ? [{ value: ADD_NAME, name: add.name, note: add.note }] : [];
    return {
        label: o.label,
        summary: o.summary,
        picture: o.picture,
        unset: o.none,
        choices: {
            list: function () {
                // (another profile's settings: a list read anew, new settings are a new object: prefs.ts)
                if (listedOf !== prefs()) {
                    listedOf = prefs();
                    listed = [];
                }
                prefs()[name].forEach(function (n) {
                    if (listed.indexOf(n) < 0) {
                        listed.push(n);
                    }
                });
                return adds.concat(listed.length ? listed.map(function (n) { return { value: n, name: n, note: o.note }; }) :
                    [{ value: NONE, name: o.none, note: o.noneNote, off: true }]);
            },
            isSet: function (n) {
                return prefs()[name].indexOf(n as string) >= 0;
            },
            choose: function (n) {
                var names = prefs()[name];
                if (n === ADD_NAME) {
                    add!.add(function (typed) {
                        var low = typed.toLowerCase();
                        var same = function (one: string): boolean { return one.toLowerCase() === low; };
                        var now = prefs()[name];
                        if (typed && !now.some(same)) {
                            setPref(name, now.concat([listed.filter(same)[0] || typed]));
                        }
                    });
                } else if (names.indexOf(n as string) >= 0) {
                    setPref(name, names.filter(function (one) { return one !== n; }));
                } else {
                    setPref(name, names.concat([n as string]));
                }
            },
            many: true
        }
    };
}

/** Rows hidden by their names (a tile's menu on Home: Hide rows named this) */
function hiddenRows(): Setting {
    return namesList({ label: tr('Hidden rows'), summary: tr('Home rows hidden by their names. Hold OK on a tile in a row on Home to hide the rows of its name.'),
        picture: 'homebig.png', name: 'hiddenRows', note: tr('OK shows rows of this name again'), none: tr('No rows hidden'),
        noneNote: tr('hold OK on a tile in a row on Home: Hide rows named so') });
}

/** Channels hidden (a tile's menu: Hide videos from), and whether also in Subscriptions */
function hiddenChannels(): Setting {
    return namesList({ label: tr('Hidden channels'),
        summary: tr('Channels whose videos are hidden on Home, in search results and related videos. Hold OK on a video to hide its channel.'),
        picture: pic('clear_watch_history'), name: 'hiddenChannels', note: tr('OK shows videos from this channel again'), none: tr('No channels hidden'),
        noneNote: tr('hold OK on a video: Hide videos from its channel') });
}

/** What AiSList's settings do with a kind of video made with AI (prefs.ts aiList, aiMaybe, aiLabel) */
function aiChoices(): Choice[] {
    return [
        { value: '', name: tr('Off'), note: tr('shown as YouTube shows them') },
        { value: 'mark', name: tr('Marked'), note: tr('an AI chip on their tiles, a badge on the Short') },
        { value: 'hide', name: tr('Hidden'), note: tr('gone from Home, search results and related videos, a Short skipped; marked where only one channel shows') }
    ];
}

/** Settings › Add-ons › AiSList (api/aislist.ts): its two lists and YouTube's label, Subscriptions, the viewer's own
 * AI channels and those always shown, whether its marks are reported to AiSList and the name they are reported under
 * (typed on the text page: type), and what the list is (its lines read-only: choices not to be chosen) */
function aislist(type: (title: string, taken: (text: string) => void, start?: string) => void): Setting[] {
    var picture = 'aislist.png';
    var line = function (name: string, note: string): Choice { return { value: name, name: name, note: note, off: true }; };
    return [
        pref(tr('AI channels'), tr('Videos from channels AiSList\'s reviewers found make AI videos, and from the channels you marked as AI channels'),
            picture, 'aiList', aiChoices(), aiDue),
        pref(tr('Maybe AI'), tr('Videos from channels on AiSList\'s warn list: when in doubt, its reviewers put a channel there'), picture, 'aiMaybe',
            aiChoices(), aiDue),
        pref(tr('YouTube\'s AI label'), tr('Videos YouTube labels as made with AI: known once one is opened, a Short as it comes'), picture,
            'aiLabel', aiChoices()),
        pref(tr('In Subscriptions'), tr('Whether these settings hide videos in Subscriptions too'), picture, 'aiInSubs',
            onOff(tr('hidden there too'), tr('only marked there'))),
        namesList({ label: tr('Your AI channels'), summary: tr('Channels you marked as AI channels: as AiSList\'s, by AI channels. Hold OK on a video to mark its channel.'),
            picture: picture, name: 'aiChannels', note: tr('OK takes it off your AI channels'), none: tr('No AI channels of your own'),
            noneNote: tr('hold OK on a video: Mark its channel as an AI channel') }),
        namesList({ label: tr('Always shown'), summary: tr('Channels never hidden nor marked by these settings, whatever AiSList says. Hold OK on a marked video to add its channel.'),
            picture: picture, name: 'aiNever', note: tr('OK lets these settings hide or mark it again'), none: tr('No channels always shown'),
            noneNote: tr('hold OK on a marked video: Always show videos from its channel') }),
        // (off until the viewer turns it on: api/aislist.ts reportAi)
        pref(tr('Send to AiSList'), tr('Whether a channel you mark as an AI channel is sent to AiSList\'s reviewers too'), picture, 'aiReport',
            onOff(tr('sent for review, under Name for reports'), tr('nothing is sent: they are your own AI channels only'))),
        // (one button showing the name reports go under, OK types another, the one typed before to begin with; blank:
        // prefs.ts AI_NAME again. With Send to AiSList off it says so: nothing goes under the name)
        pick(tr('Name for reports'), tr('Your marks go to AiSList as {1}, a name that is no one\'s, unless you type your own', AI_NAME), picture, function () {
            return [{ value: 0, name: reportName(), note: prefs().aiReport ? tr('press OK to type another') : tr('Send to AiSList') + ': ' + tr('Off') }];
        }, function () { return 0; }, function () {
            type(tr('Name for reports'), function (typed) {
                setPref('aiName', oneLine(typed, REPORT_NAME_MAX));
            }, prefs().aiName);
        }),
        { label: tr('About AiSList'), summary: tr('AiSList is a list of YouTube channels that make AI videos: anyone can propose one with a video as evidence, and its reviewers decide.'),
            picture: picture, unset: tr('The list and where it comes from'), choices: {
                list: function () {
                    var m = listMeta();
                    var p = prefs();
                    var at = m ? m.built * 1000 : 0;
                    return [
                        m ? line(tr('{1} AI channels', shortCount(m.block)),
                            tr('the list of {1}, looked for every hour while AI channels or Maybe AI is on', dayMonth(at) + ' ' + localClock(at))) :
                            line(tr('No list yet'), p.aiList || p.aiMaybe ? tr('it is on its way') : tr('fetched once AI channels or Maybe AI is on')),
                        m ? line(tr('{1} maybe AI', shortCount(m.warn)), tr('on AiSList\'s warn list')) : null,
                        line(tr('Videos hidden: {1}', shortCount(hiddenTotal())), tr('on this TV')),
                        line('AiSList', tr('by the AiSList contributors (github.com/Override92/AiSList), CC BY-NC 4.0; its lists made into hashes for StreamCloud'))
                    ].filter(function (c) { return !!c; }) as Choice[];
                },
                isSet: function () { return false; },
                choose: function () { return undefined; }
            } }
    ];
}

/** Keywords: the first line types one (on the text page: type), OK on one shows what it hid again */
function keywords(type: (title: string, taken: (text: string) => void) => void): Setting {
    return namesList({ label: tr('Keywords'),
        summary: tr('Videos and rows with one of these words in them are hidden everywhere but in Watch later. Big or small letters alike, and part of a word too.'),
        picture: pic('clear_watch_history'), name: 'keywords', note: tr('OK shows what this keyword hides again'), none: tr('No keywords'),
        noneNote: tr('add one above: a word, or a part of one'), add: {
            name: tr('Add a keyword…'), note: tr('press OK to type one'), add: function (put) {
                type(tr('Keyword'), function (typed) {
                    put(oneLine(typed, KEYWORD_MAX));
                });
            }
        } });
}

/** A screen's choice in Shorts' list: its value is the screen's id after this */
var SHORTS_ON = 'on:';

/** Where Shorts show (api/filters.ts shortsShown): nowhere, everywhere, or By screen, whose screens follow it in the list
 * while it is chosen, each ticked by itself */
function shorts(): Setting {
    var modes: Choice[] = [
        { value: 'hidden', name: tr('Hidden'), note: tr('no Shorts anywhere, and no Shorts button on a channel\'s page') },
        { value: 'shown', name: tr('Shown'), note: tr('rows of Shorts wherever YouTube has them') },
        { value: 'screens', name: tr('By screen'), note: tr('only on the screens ticked below') }
    ];
    var on = function (screen: FilterScreen, name: string, note: string): Choice {
        return { value: SHORTS_ON + screen, name: name, note: note };
    };
    var screens: Choice[] = [
        on('home', tr('Home'), tr('Shorts rows on Home')),
        on('subs', tr('Subscriptions'), tr('the Shorts row over your subscriptions\' videos')),
        on('search', tr('Search'), tr('a Shorts row in search results, with the Shorts found among the videos')),
        on('channel', tr('Channel pages'), tr('a channel\'s Shorts rows, and its Shorts button')),
        on('related', tr('Related videos'), tr('a Shorts row under a video\'s related videos'))
    ];
    return {
        label: tr('Shorts'),
        summary: tr('YouTube\'s short upright videos: where their rows show. OK on one plays it.'),
        picture: pic('clear_watch_history'),
        redraw: true,
        choices: {
            list: function () {
                return prefs().shorts === 'screens' ? modes.concat(screens) : modes;
            },
            isSet: function (value) {
                var id = String(value);
                return id.indexOf(SHORTS_ON) === 0 ? prefs().shortsOn.indexOf(id.slice(SHORTS_ON.length)) >= 0 : prefs().shorts === id;
            },
            choose: function (value) {
                var id = String(value);
                if (id.indexOf(SHORTS_ON) === 0) {
                    var screen = id.slice(SHORTS_ON.length);
                    var now = prefs().shortsOn;
                    setPref('shortsOn', now.indexOf(screen) >= 0 ? now.filter(function (one) { return one !== screen; }) : now.concat([screen]));
                    return;
                }
                setPref('shorts', id);
                // (what the Shorts on/off shortcut turns them back on to)
                if (id !== 'hidden') {
                    setPref('shortsLast', id);
                }
            }
        }
    };
}

/** Settings › Filters (api/filters.ts): where Shorts show, lengths hidden everywhere, then each screen's kinds of tiles,
 * Home's kinds of rows and rows by name. Each screen takes them when it shows next; the Filters on/off shortcut turns
 * all off a while (not Shorts: theirs is the Shorts on/off shortcut) */
function filters(type: (title: string, taken: (text: string) => void) => void): (Setting | string)[] {
    var length = tr('live streams and premieres have no length: never hidden for it');
    return [
        shorts(),
        tr('Everywhere'),
        pref(tr('Shorter than'), tr('Videos shorter than this are hidden'), pic('clear_watch_history'), 'filterShorter', [
            { value: 0, name: tr('Off'), note: tr('no video is hidden for its length') },
            { value: 60, name: tr('1 minute'), note: length },
            { value: 120, name: tr('2 minutes'), note: length },
            { value: 240, name: tr('4 minutes'), note: length }
        ]),
        pref(tr('Longer than'), tr('Videos longer than this are hidden'), pic('clear_watch_history'), 'filterLonger', [
            { value: 0, name: tr('Off'), note: tr('no video is hidden for its length') },
            { value: 1200, name: tr('20 minutes'), note: length },
            { value: 3600, name: tr('1 hour'), note: length },
            { value: 7200, name: tr('2 hours'), note: length }
        ]),
        hiddenChannels(),
        pref(tr('Hidden channels also in Subscriptions'), tr('Whether the channels hidden are hidden in Subscriptions too'), pic('clear_watch_history'),
            'hiddenChannelsInSubs', onOff(tr('their videos are hidden in Subscriptions too'), tr('Subscriptions shows them'))),
        keywords(type),
        several(tr('Keywords match in'), tr('Where the keywords hide what has them'), pic('clear_watch_history'), 'keywordsIn', function () {
            return [
                { value: 'titles', name: tr('Titles'), note: tr('the titles of videos, playlists and shows') },
                { value: 'channels', name: tr('Channel names'), note: tr('the names of channels, not on a channel\'s own page') },
                { value: 'rows', name: tr('Home row names'), note: tr('the names of Home\'s rows') }
            ];
        }),
        tr('Home'),
        hideOn(tr('Hide on Home'), tr('The kinds of tiles Home leaves out'), 'hideHome'),
        several(tr('Home rows'), tr('The kinds of rows Home leaves out'), 'homebig.png', 'homeRows', function () {
            return [
                { value: 'continue', name: tr('Continue watching'), note: tr('the row of videos you have begun') },
                { value: 'topics', name: tr('Topic rows'), note: tr('"Science and more", and the rows of a topic\'s channel') },
                { value: 'channels', name: tr('Channel rows'), note: tr('rows of channels') },
                { value: 'shows', name: tr('Shows & podcasts'), note: tr('rows of shows, podcasts and playlists') },
                { value: 'live', name: tr('Live rows'), note: tr('rows of live streams') }
            ];
        }, tr('every row shows')),
        hiddenRows(),
        tr('Subscriptions'),
        hideOn(tr('Hide in Subscriptions'), tr('The kinds of tiles Subscriptions leaves out'), 'hideSubs'),
        tr('Search'),
        hideOn(tr('Hide in search results'), tr('The kinds of tiles search results leave out'), 'hideSearch'),
        tr('Channel pages'),
        hideOn(tr('Hide on channel pages'), tr('The kinds of tiles a channel\'s page leaves out'), 'hideChannel'),
        tr('Watch later'),
        hideOn(tr('Hide in Watch later'), tr('The kinds of tiles Watch later leaves out'), 'hideLater'),
        tr('Watch page'),
        hideOn(tr('Hide in related videos'), tr('The kinds of tiles to leave out of related videos'), 'hideRelated')
    ];
}

/** An add-on's settings as one row of the middle (Setting.group): its name, and its first setting's description and
 * picture, on the right over the list of them. One setting alone is that setting, under the add-on's name in the
 * middle: its choices on the right at once, as a category of one shows its setting */
function group(name: string, settings: Setting[]): Setting {
    var first = settings[0];
    if (settings.length === 1) {
        first.name = name;
        return first;
    }
    return { label: name, summary: first.summary, picture: first.picture, group: settings };
}

/** What wakes the screen while it is off: any button, or only the Screen off shortcut's, named as it is set now (none
 * has it: any) */
function screenWaking(): Setting {
    return pref(tr('Waking the screen'), tr('Which buttons wake the screen while it is off'), 'screenoff.png', 'screenWake', function () {
        var button = shortcutOf('screenOff');
        return [
            { value: 'any', name: tr('Any button'), note: tr('any button on the remote wakes it, and does nothing else') },
            { value: 'button', name: button ? tr('Only {1}', keyName(button.key)) : tr('Only the Screen off button'),
                note: button ? tr('the button with the Screen off shortcut; the others do nothing while it is off') :
                    tr('no button has the Screen off shortcut yet (Settings › Remote): until one has, any button wakes it') }
        ];
    });
}

/** About › Back up settings: the settings to a file on the TV and back from the newest one (api/backup.ts); restored, the
 * app starts again */
function backupSetting(question: Question, restart: () => void): Setting {
    var bad = function (text: string): void { toast(text, undefined, PROBLEM); };
    return pick(tr('Back up settings'), tr('Keeps your settings in a file in the TV\'s Documents folder, for a new TV or the app installed again. Your sign-in and history are not in it'),
        logoFile(LOGOS[0]), function () {
            return [{ value: 0, name: tr('Save to a file'), note: '' }, { value: 1, name: tr('Restore from the file'), note: tr('the newest one on this TV') }];
        }, function () { return -1; }, function (way) {
            if (way === 0) {
                backUp(function (text, ok) {
                    if (ok) {
                        toast(text, 'info');
                    } else {
                        bad(text);
                    }
                });
                return;
            }
            findBackup(function (b) {
                question.open({ title: tr('Restore these settings?'), subtitle: tr('Saved on {1} with version {2}. They replace the settings in use, and the app starts again.', new Date(b.made).toLocaleString(language()), b.version),
                    picture: '', yes: tr('Restore'), no: tr('Cancel') }, function () {
                    if (restore(b)) {
                        restart();
                    } else {
                        bad(tr('Not all settings could be restored.'));
                    }
                });
            }, function () {
                question.open({ title: tr('Look for older backups?'), subtitle: tr('This installation has saved none yet. Select StreamCloud in the list on the next screen, then press Back.'),
                    picture: '', yes: tr('Continue'), no: tr('Cancel') }, seeFiles);
            }, bad);
        });
}

/** A setting that opens a page of its own (open): its one choice the page's name, note() saying how it is set */
function pageSetting(label: string, summary: string, picture: string | (() => string), open: () => void, name: string, note: () => string): Setting {
    return { label: label, summary: summary, picture: picture, open: open, choices: { list: function () { return [{ value: 0, name: name, note: note() }]; },
        isSet: function () { return false; }, choose: open } };
}

/** Live chat: its settings on their own page over an example (open: player/chat-settings.ts); the note says how they
 * are set. Its picture drawn for the app, as Most replayed's */
function liveChat(open: () => void): Setting {
    return pageSetting(tr('Live chat'), tr('A live stream\'s chat: whether it shows, where, how big and how it looks (also in the player\'s settings)'),
        'chat.png', open, tr('Live chat settings'), chatSummary);
}

/** Edit sidebar's note: how many entries are hidden, or whether the order is one's own */
function sidebarNote(): string {
    var p = prefs();
    return p.railHidden.length ? tr('{1} hidden', p.railHidden.length) : p.railOrder.length ? tr('in your own order') : tr('as YouTube\'s TV app');
}

/** Shortcuts: the remote's spare buttons, on their own page (open: views/shortcuts.ts); the note says how many have
 * one */
function shortcutsSetting(open: () => void): Setting {
    return pageSetting(tr('Shortcuts'), tr('Your remote\'s spare buttons for the things you do most: a screen, a channel, a playlist, or something in the player'),
        'shortcuts.png', open, tr('Shortcuts'), function () {
            var keys: { [key: number]: boolean } = {};
            shortcuts().forEach(function (one) { keys[one.key] = true; });
            return tr('{1} buttons have shortcuts', Object.keys(keys).length);
        });
}

/** The pictures of the playlists' settings (Settings › Screens › Playlist page, Playback › Playlists in the player) */
var PLAYLIST_PICTURE = 'playlist.png';

/** A playlist's page (views/list-stage.ts): its look, its frame's preview and autoplay, numbers, details and buttons,
 * where OK starts a video, the preview on the buttons. Its picture drawn for the app, as Most replayed's */
function listPage(): Setting[] {
    var picture = PLAYLIST_PICTURE;
    var buttons: Choice[] = [
        { value: 'play', name: tr('Play all'), note: tr('plays the playlist from its first video') },
        { value: 'shuffle', name: tr('Shuffle'), note: tr('plays the playlist in a random order') },
        { value: 'repeat', name: tr('Repeat'), note: tr('a switch: what you play from the playlist starts over after its last video') },
        { value: 'save', name: tr('Save to library'), note: tr('YouTube\'s button, on playlists that are not your own') },
        { value: 'shortcut', name: tr('Shortcut'), note: tr('puts the playlist on a button of the remote (Settings › Shortcuts)') }
    ];
    return [
        pref(tr('Playlist page'), tr('How a playlist\'s page shows the video you are on'), picture, 'listLayout', [
            { value: 'stage', name: tr('Stage'), note: tr('it plays in a frame beside the list, its title and views under it') },
            { value: 'backdrop', name: tr('Backdrop'), note: tr('it fills the screen behind the page, dimmed') }
        ]),
        pref(tr('Playlist preview'), tr('What a playlist\'s page shows of the video you are on'), picture, 'listPreview', [
            { value: 'sound', name: tr('With sound'), note: tr('it plays once you rest on it') },
            { value: 'muted', name: tr('Without sound'), note: tr('it plays once you rest on it') },
            { value: 'still', name: tr('Its picture only'), note: tr('nothing plays until you press OK') },
            { value: 'previews', name: tr('As Previews'), note: tr('with sound, without or off, as Settings › Previews') }
        ]),
        pref(tr('Autoplay on the playlist page'), tr('When the video playing in a playlist\'s frame ends'), picture, 'listAutoplay', [
            { value: true, name: tr('The next one plays'), note: tr('in the playlist\'s order, or shuffled, as its switches say') },
            { value: false, name: tr('It stops'), note: tr('a preview of 90 seconds at most') }
        ]),
        pref(tr('Rank numbers'), tr('A number before each video in a playlist: its place in the list'), picture, 'listNumbers', [
            { value: 'charts', name: tr('On charts'), note: tr('on YouTube\'s charts, where it is the chart position') },
            { value: 'all', name: tr('On every playlist'), note: '' },
            { value: 'off', name: tr('Off'), note: '' }
        ]),
        pref(tr('Video details'), tr('The title, channel and views of the video you are on, on a playlist\'s page'), picture, 'listDetails', onOff('', '')),
        several(tr('Playlist buttons'), tr('The buttons on a playlist\'s page'), picture, 'listButtons', function () { return buttons; }),
        pref(tr('Starting from a playlist'), tr('Where a video starts when you press OK on it in a playlist'), picture, 'listCarryOn', [
            { value: true, name: tr('Where the preview is'), note: tr('it carries on, so a song does not start over') },
            { value: false, name: tr('From the start'), note: '' }
        ]),
        pref(tr('Preview on the buttons'), tr('When you go to a playlist\'s buttons'), picture, 'listKeep', [
            { value: true, name: tr('Keeps playing'), note: tr('the video you were on plays on') },
            { value: false, name: tr('Stops'), note: tr('its picture shows instead') }
        ])
    ];
}

/** Video codec's choices: Auto, then every codec YouTube has; one this device does not play (api/streams.ts
 * codecPlays) says so in its note (chosen, its videos play as with Auto: none of its formats is offered here), and
 * one still to show here that it plays (codecUntried: AV1 on webOS 5) that the next video tries it */
export function codecChoices(): Choice[] {
    var without = tr('a video without it plays as with Auto');
    return ([{ value: 'auto', name: tr('Auto'), note: smallScreen() ? tr('H.264, as this screen is 1080p or less; pick VP9 or AV1 to use them instead') :
        tr('VP9 where the video has it at the chosen quality, else another codec') }] as Choice[]).concat([
        { value: 'vp9', name: 'VP9', note: without },
        { value: 'av1', name: 'AV1', note: without },
        { value: 'h264', name: 'H.264', note: tr('up to 1080p only, also when the video has more; a video without it plays as with Auto') }
    ].map(function (c) {
        return codecPlays(c.value) ? c : codecUntried(c.value) ? { value: c.value, name: c.name, note: tr('not confirmed on this TV yet: the next video tries it') } :
            { value: c.value, name: c.name, note: tr('this TV cannot play it'), off: true };
    }));
}

/** HDR's choices: On (where this device plays no HDR, api/streams.ts hdrBlocked, it says why: chosen, videos play in
 * SDR) and Off. The TV is named only where its screen shows no HDR; on Android also a decoder that takes none, Android's
 * own video player switched off (the one player there that shows it), or an app here that has no such player */
export function hdrChoices(): Choice[] {
    var list = onOff(tr('a video that has HDR plays in it'), tr('every video plays in standard range (SDR)'));
    var blocked = hdrBlocked();
    var why = blocked === 'screen' ? tr('this TV cannot show HDR') : blocked === 'decoder' ? tr('this device cannot decode HDR video') :
        blocked === 'player' ? tr('needs Android\'s video player, which is off') : tr('not available in this version of the app');
    return !blocked ? list : [{ value: true, name: list[0].name, note: why, off: true }, list[1]];
}

/** Audio codec's choices: Auto, then every sound YouTube has (api/streams.ts SOUNDS); one this device does not play
 * (soundPlays) shown greyed, not to be chosen. Surround comes only with videos fetched by SABR: chosen with Streams by
 * SABR off, every video is fetched so (api/streams.ts signedInFirst: which have it is not known before), as its note
 * says */
export function soundChoices(): Choice[] {
    var without = tr('a video without it plays as with Auto');
    var surround = prefs().sabr ? tr('surround sound; a video without it plays with AAC') :
        tr('requires SABR: only SABR has this sound, so while it is chosen videos are fetched by SABR, which starts a bit slower; a video without it plays with AAC');
    return ([{ value: 'auto', name: tr('Auto'), note: tr('Dolby Digital 5.1 where a video has it, else AAC') }] as Choice[]).concat(SOUNDS.map(function (sound) {
        return !soundPlays(sound) ? { value: sound, name: soundName(sound), note: tr('this TV cannot play it'), off: true } :
            { value: sound, name: soundName(sound), note: sound === 'aac' || sound === 'opus' ? without : surround };
    }));
}

/** The playlist in the player (player/list-panel.ts): its next at a video's end, what Down shows, the list at the side
 * over or beside the picture (also in the player's settings while a playlist's video plays: main.ts) */
export function playerPlaylists(): (Setting & ChoiceSetting)[] {
    var picture = PLAYLIST_PICTURE;
    // (each made by pref: with its choices)
    return [
        pref(tr('Next in a playlist'), tr('When a video from a playlist ends, the next one in it plays, whatever Autoplay says'), picture, 'listNext', waits),
        pref(tr('Playlist in the player'), tr('What Down shows while a video from a playlist plays'), picture, 'listDown', [
            { value: 'row', name: tr('Watch page, playlist first'), note: tr('the watch page as always, the playlist as its first row, as in YouTube\'s app') },
            { value: 'strip', name: tr('Strip first'), note: tr('the playlist across the bottom of the picture; Down again: the watch page') },
            { value: 'side', name: tr('List at the side'), note: tr('the playlist at the side; Right goes into it, Down again: the watch page') },
            { value: 'button', name: tr('Playlist button'), note: tr('a Playlist button on the watch page opens it at the side') }
        ]),
        pref(tr('Playlist at the side'), tr('Where the playlist at the side shows in the player'), picture, 'listSide', [
            { value: 'over', name: tr('Over the picture'), note: '' },
            { value: 'beside', name: tr('Beside the picture'), note: tr('the picture narrower beside it') }
        ])
    ] as (Setting & ChoiceSetting)[];
}

/** The app's language (core/i18n.ts); a new one also becomes Search's keyboard language, then the app starts again in
 * it (restart) */
function appLanguage(restart: () => void): Setting {
    return pick(tr('App language'), tr('The language of the app\'s menus, buttons and messages, and of YouTube\'s rows, counts and dates. Titles stay as their channels wrote them.'),
        pic('language'), LANGUAGES.map(function (l) { return { value: l.code, name: l.name, note: tr('the app starts again in it') }; }),
        language, function (value) {
            var code = String(value);
            if (code === language()) {
                return;
            }
            setLanguage(code);
            // (the keyboard in use stays among the recent ones, as when Search changes it)
            var recent = prefs().keyboardRecent;
            setPref('keyboardRecent', recentWith(recent, keyboardFor(code), recent[0] || keyboardFor(navigator.language)));
            restart();
        });
}

/** The country YouTube is asked for; the app starts again with it (restart), so nothing asked for another stays */
function country(restart: () => void): Setting {
    return pick(tr('Country'), tr('The country YouTube\'s rows, search and charts are for; the app starts again. Videos blocked where you are can stay blocked.'),
        pic('location'), function () {
            return ([{ value: '', name: tr('Automatic'), note: tr('the country of the TV\'s connection') }] as Choice[]).concat(countries().map(function (c) {
                return { value: c.code, name: c.name, note: '' };
            }));
        }, function () { return prefs().country; }, function (value) {
            if (value !== prefs().country) {
                setPref('country', value as string);
                restart();
            }
        });
}

/** What the Branding settings (and Filters' keywords) need of the screen: the page a custom logo's address is typed on
 * (take: what takes the address typed), the page for the home screen name, and a way to draw the right side anew after a choice that took
 * a moment (e: why it was refused, if it was) */
interface Brand {
    address(take: (url: string) => Promise<unknown>): void;
    name(): void;
    chosen(e?: Error): void;
    /** Opens the colour picker (views/colour-page.ts) on the look's colours, the home screen tile's or the subtitles' */
    colours(mode: ColourMode): void;
    /** Saves the look as it is as a theme, under a name typed */
    saveLook(): void;
    /** Opens the icons' page (views/icon-page.ts) */
    icons(): void;
    /** Opens the text sizes' page (views/text-size-page.ts) */
    sizes(): void;
    /** Opens the tile sizes' page (views/tile-size-page.ts) */
    tiles(): void;
    /** Shows the loading sign the focus is on over the app (views/sign-preview.ts); null: none */
    sign(id: string | null): void;
    /** Shows a sample song screen in the look the focus is on over the app (views/song-preview.ts); null: none */
    song(look: SongLook | null): void;
    /** Opens the page to type on under title, nothing typed yet (Settings › Filters › Keywords); taken: told the text
     * typed, the right side drawn anew after */
    type(title: string, taken: (text: string) => void, start?: string): void;
}

/** The columns of a grid of logo tiles */
var LOGO_COLUMNS = 4;


/** A setting whose choices are a grid of logo tiles; choose: what OK on a logo's tile does; add: what takes the
 * address typed after OK on the tile that adds one */
function logoGrid(label: string, summary: string, choices: () => Choice[], shown: () => Value, choose: (value: string) => void,
    brand: Brand, add: (url: string) => Promise<unknown>): Setting {
    var setting = pick(label, summary, '', choices, shown, function (value) {
        if (value === ADD) {
            brand.address(add);
        } else {
            choose(String(value));
        }
    });
    setting.grid = LOGO_COLUMNS;
    return setting;
}

/** The logo in the app: a built-in one, the account's picture (offered while an account is signed in; the first logo
 * until its copy is in), the viewer's own (Custom 1 ...; OK held removes one), the tile that adds one, or none. The
 * one ticked is the one drawn (the look's on top, else the account's own); one chosen is the account's own and drawn
 * (ui/logo.ts ownLogo). The rail's changes at once. */
function logoSetting(brand: Brand): Setting {
    return logoGrid(tr('Logo'), tr('The logo at the top of the menu and while a screen loads. Signed in, your account\'s picture takes its place'), logoChoices, shownLogo, function (value) {
        if (value === ACCOUNT) {
            // (no copy and no answer: the first logo, the choice kept; the next start tries again)
            takeAccountLogo().then(null, function () { return undefined; });
        } else {
            chooseLogo(value);
        }
        // (a part of the look: kept as Custom where the look is none of the looks now, as a colour is)
        keepCustom();
    }, brand, function (url) {
        return takeCustomLogo(url).then(function (c) {
            keepCustom();
            return c;
        });
    });
}

/** The app's logo on the TV's home screen (ui/home-screen.ts). webOS: a built-in one, one of the viewer's own (chosen
 * once its files are written, which takes a moment), or the tile that adds one. Android: a built-in one, which the
 * home screen shows once the app is left (its description says so) */
function homeIconSetting(brand: Brand): Setting {
    var summary = hasHomeLogos() ? tr('The app\'s logo on the TV\'s home screen. It changes there once you leave the app') :
        tr('The app\'s logo on the TV\'s home screen');
    return logoGrid(tr('Home screen logo'), summary, homeIconChoices, shownHomeIcon, function (value) {
        setHomeIcon(value).then(function () { brand.chosen(); }, brand.chosen);
    }, brand, takeCustomIcon);
}

/** The app's name on the TV's home screen (webOS): one button showing it, OK types another (brand.name) */
function homeNameSetting(brand: Brand): Setting {
    return pick(tr('Home screen name'), tr('The app\'s name on the TV\'s home screen'), '', function () {
        return [{ value: 0, name: homeName(), note: tr('press OK to type another') }];
    }, function () { return 0; }, brand.name);
}

/** The colour of the app's tile on the TV's home screen (webOS): its page of colours (views/colour-page.ts), the chosen
 * logo at its top on the colour focused */
function homeColorSetting(brand: Brand): Setting {
    return pageSetting(tr('Tile colour'), tr('The colour of the app\'s tile on the TV\'s home screen'), homeLogoPicture, function () { brand.colours('tile'); },
        tr('Tile colour'), function () { return tr('press OK to pick it'); });
}

/** The look's colours (Settings › Theme › Colours): background, sidebar and highlight on one page over the app, the
 * colour the focus is on shown on it (views/colour-page.ts) */
function coloursSetting(brand: Brand): Setting {
    return pageSetting(tr('Colours'), tr('The background, the sidebar and the highlight, picked on the app'), 'black.png', function () { brand.colours('look'); },
        tr('Colours'), function () { return tr('press OK to pick them on the app'); });
}

/** The subtitles' colours (Settings › Language & subtitles; also the player's Subtitles › Colours): their page over a
 * sample (views/colour-page.ts) */
function captionColoursSetting(brand: Brand): Setting {
    return pageSetting(tr('Subtitle colours'), tr('The colour of the text, its background and its outline, each as see-through as you like'), pic('language'),
        function () { brand.colours('captions'); }, tr('Subtitle colours'), function () { return tr('press OK to pick them'); });
}

/** The app's font (Settings › Theme › Font), over the app, OK's font drawn on it: YouTube's Roboto, one of the app's
 * others (ui/theme.ts FONTS), or the TV's own (no font file loaded) */
function fontSetting(): Setting {
    var setting = pick(tr('Font'), tr('The letters the app is written in'), 'black.png', [
        { value: '', name: 'Roboto', note: tr('as YouTube\'s TV app') },
        { value: 'inter', name: 'Inter', note: tr('Apple style: the free font nearest to Apple\'s own') },
        { value: 'google', name: 'Google Sans Flex', note: tr('Google\'s own letters, as on Android and Pixel phones') },
        { value: 'geist', name: 'Geist', note: tr('clean and geometric, as the newest developer tools') },
        { value: 'bricolage', name: 'Bricolage Grotesque', note: tr('lively letters with a character of their own, as a magazine') },
        { value: 'nunito', name: 'Nunito', note: tr('rounded, as Apple\'s rounded letters') },
        { value: 'atkinson', name: 'Atkinson Hyperlegible', note: tr('made so that no two letters look alike: the easiest to read across a room') },
        { value: 'space', name: 'Space Grotesk', note: tr('mission control: clean, a little technical') },
        { value: 'plex', name: 'IBM Plex Mono', note: tr('a lab\'s terminal: every letter as wide as the next') },
        { value: 'exo', name: 'Exo 2', note: tr('futuristic, as a spaceship\'s screens') },
        { value: 'oswald', name: 'Oswald', note: tr('tall and narrow, as a film poster') },
        { value: 'barlow', name: 'Barlow Condensed', note: tr('narrow and crisp, as TV news captions') },
        { value: 'pixel', name: 'Pixelify Sans', note: tr('pixel art letters, as an old game') },
        { value: 'vcr', name: 'VT323', note: tr('the letters of an old video recorder\'s screen') },
        { value: 'system', name: tr('The TV\'s own'), note: tr('no font of the app\'s own is loaded') }
    ], function () { return lookPart('font'); }, function (value) {
        setLookPart('font', String(value));
    });
    setting.preview = true;
    setting.onFocus = onApp(setting.choices!.isSet, function (font) { tryLook('font', font); });
    return setting;
}

/** The app's text (Settings › Theme › Text size): each kind's size on one page over the app, what it changes shown on
 * the app or a model of the screen behind it (views/text-size-page.ts) */
function textSizeSetting(brand: Brand): Setting {
    return pageSetting(tr('Text size'), tr('The size of each kind of text, picked on the app'), 'black.png', function () { brand.sizes(); },
        tr('Text size'), function () { return tr('press OK to pick them on the app'); });
}

/** The tiles' sizes (Settings › Theme › Tile size): for all screens and each, on one page over the app, the screen behind
 * it laid out in them (views/tile-size-page.ts). Its picture drawn for the app, as Most replayed's */
function tileSizeSetting(brand: Brand): Setting {
    return pageSetting(tr('Tile size'), tr('How wide the video tiles are and whether the focused row grows, picked on the app'), 'homebig.png',
        function () { brand.tiles(); }, tr('Tile size'), function () { return tr('press OK to pick them on the app'); });
}

/** The icons (Settings › Theme › Icons): the sidebar's and the rest of the app's on one page over the app
 * (views/icon-page.ts) */
function iconsPageSetting(brand: Brand): Setting {
    return pageSetting(tr('Icons'), tr('The icons of the sidebar and of the rest of the app, picked on the app'), 'black.png', function () { brand.icons(); },
        tr('Icons'), function () { return tr('press OK to pick them on the app'); });
}

/** Settings › Theme › Loading spinner, the sign while a video starts in MeeTube's player (ui/spinner.ts LOADING_SIGNS, in its
 * order; a part of the look, as the logo: the one ticked is the one in force, the look's on top else the account's own;
 * one chosen is the account's own, kept as Custom where the look is none of the looks then: ui/theme.ts setLookPart):
 * its choices over the app, the sign the focus is on shown there for a few seconds, where a start shows it
 * (views/sign-preview.ts) */
function signSetting(brand: Brand): Setting {
    // (each sign's name and note by its id: views/sign-preview.ts)
    var says = signSays();
    var setting = pick(tr('Loading spinner'), tr('What shows while a video starts'), pic('reset_app'), LOADING_SIGNS.map(function (id) {
        return { value: id, name: says[id][0], note: says[id][1] };
    }), function () { return lookPart('startSign'); }, function (value) { setLookPart('startSign', String(value)); });
    setting.preview = true;
    setting.onFocus = function (value) { brand.sign(value === null ? null : String(value)); };
    return setting;
}

/** Settings › Theme › Who's watching: the looks of Theme, each the same for everyone, and the account's own; a list
 * that grows with one's saved looks */
function whoSetting(): Setting {
    var setting = pref(tr('Who\'s watching'), tr('The look of the screen where an account is picked'), 'black.png', 'whoLook', function () {
        return lookChoices(false).concat([{ value: MINE, name: tr('My look'), note: tr('this account\'s colours and font') }]);
    });
    setting.compact = true;
    return setting;
}

/** Theme's choices beside the looks: the account's own look (kept: ui/theme.ts keepCustom), and saving it */
var CUSTOM = 'custom';
var SAVE = 'save';

/** The look set now: one of the looks (built-in or saved) whose every part is as set, else Custom */
function lookNow(): string {
    return matchingLook() || CUSTOM;
}

/** The looks as choices (ui/theme.ts allLooks); removable: a saved one is (OK held asks to remove it) */
function lookChoices(removable: boolean): Choice[] {
    return allLooks().map(function (look) {
        var saved = look.id.indexOf(SAVED) === 0;
        return { value: look.id, name: look.name, note: saved ? (removable ? tr('your own theme: hold OK to remove it') : tr('your own theme')) : look.note,
            removable: removable && saved };
    });
}

/** Settings › Theme › Theme: a look sets every part in one go (the built-in ones, then one's saved ones; the logo and
 * the loading sign shown on top of the account's own where it names them, never set: ui/theme.ts setLook); Custom,
 * one's own look as last made, kept while another is tried; while it is the look: saving it as a theme under a name.
 * The look the focus is on shown on the app, its logo with it (onApp); OK sets it */
function themeSetting(brand: Brand): Setting {
    // (the look set, worked out where the choices are (each draw of them) and kept for their ticks: a tick is asked of
    // every choice at every arrow)
    var now = '';
    var setting = pick(tr('Theme'), tr('The app\'s look: StreamCloud, dark or light, one you saved, or your own colours below'), 'theme.png', function () {
        var list = lookChoices(true);
        now = lookNow();
        if (now === CUSTOM || prefs().customLook) {
            list.push({ value: CUSTOM, name: tr('Custom'), note: tr('your own colours, kept as you left them') });
        }
        if (now === CUSTOM) {
            list.push({ value: SAVE, name: tr('Save as a theme…'), note: tr('your look kept under a name you type: it shows here and under Who\'s watching') });
        }
        return list;
    }, function () { return now; }, function (value) {
        if (value === SAVE) {
            if (lookNow() === CUSTOM) {
                brand.saveLook();
            }
            return;
        }
        // (the look set already: nothing. Set again, a look would put what it names on top of the account's own where
        // nothing was: one who never chose a look has YouTube dark, and its OK would put YouTube's spinner over their
        // own loading sign)
        if (value !== CUSTOM && value === lookNow()) {
            return;
        }
        // (one's own look as it is kept first, also one made before Custom was kept: it is there to come back to)
        keepCustom();
        if (value === CUSTOM) {
            if (prefs().customLook) {
                setLook(customLook()!);
            }
        } else {
            // (a look chosen here is the app's whole: Home follows it)
            setLook(lookOf(String(value)).parts, { homeLook: '' });
        }
        applyLookSoon();
    });
    setting.preview = true;
    setting.redraw = true;
    setting.compact = true;
    // (Custom: one's own look as kept; saving it: the look set)
    setting.onFocus = onApp(setting.choices!.isSet, function (look) {
        tryWholeLook(look === null || look === SAVE ? null : look === CUSTOM ? customLook() : lookOf(look).parts);
    });
    return setting;
}

/** Settings › Theme › Home look: the look the Home feed is shown in (the player and the other screens keep the Theme's) */
function homeLookSetting(): Setting {
    return pref(tr('Home look'), tr('The look of the Home feed alone: the other screens and the player keep the Theme\'s'), 'black.png', 'homeLook', function () {
        var list: Choice[] = [{ value: '', name: tr('As the app'), note: tr('Home looks as the Theme says') }];
        return list.concat(lookChoices(false));
    });
}

/** Why a picture was not taken, as one line for the viewer (url: the address typed) */
function refused(e: Error, url: string): string {
    var why = e && e.message;
    return why === NOT_PICTURE ? tr('That address is not a picture. Use the address of a PNG, JPEG or WebP picture.') :
        why === TOO_BIG ? tr('That picture is too big (2 MB at most).') :
        why === TOO_LARGE ? tr('That picture is too large (4096 × 4096 pixels at most).') :
        why === TOO_LARGE_BY_ADDRESS ? tr('That picture is too large for its site: it lets the app show it but not shrink it, so 1024 × 1024 pixels at most. A smaller picture, or the same from another site, works.') :
        why === NO_FILE ? tr('This TV does not let the app save a logo for the home screen') :
        why === NO_CHANNEL ? tr('This TV does not let the app change its logo, name or colour on the home screen. A rooted TV with the Homebrew Channel does.') :
        why === NO_ROOT ? tr('This TV does not let the app change its logo, name or colour on the home screen. The Homebrew Channel on it has no root access.') :
        why === NO_ENTRY ? tr('The TV did not take the change to the home screen.') :
        why === NOT_KEPT || why === FULL ? tr('The app has no room left on the TV to keep the picture') :
        tr('Could not load {1}.', url.replace(/^https?:\/\//, '').split('/')[0]);
}

/** A picture's address as typed, made whole: '' for none (nothing typed after the scheme), https:// put before one
 * typed without a scheme. A whole address pasted after the https:// the page begins with has two schemes: the last
 * one is its own */
export function addressTyped(text: string): string {
    var typed = text.replace(/\s+/g, '');
    var schemes = /^(?:https?:\/\/)+/i.exec(typed);
    var rest = schemes ? typed.slice(schemes[0].length) : typed;
    return !rest ? '' : (schemes ? /https?:\/\/$/i.exec(schemes[0]) as string[] : ['https://'])[0] + rest;
}

/** What tells a tile's picture from another one's without holding all of it: an address whole, a picture's data by
 * its length, its end and letters all through it */
function markOf(picture: string): string {
    if (picture.length <= 300) {
        return picture;
    }
    var mark = picture.length + ' ' + picture.slice(-40) + ' ';
    for (var i = 0; i < 40; i++) {
        mark += picture.charAt(Math.floor(i * picture.length / 40));
    }
    return mark;
}

/** A category of settings; a text among them is a small heading over those after it */
interface Category {
    title: string;
    settings: (Setting | string)[];
}

/** The app's own settings, in categories (pages: possible start pages; more: Subtitles' and Audio language's "More
 * languages"; chat: Live chat settings; keys: Shortcuts; clock: draws the screens' clock in a style tried (null: as it is
 * set); hide: the app takes Auto-hide and its margins as set; margin: a margin tried on the app (null: as it is set);
 * restart: starts the app again; brand: what the Branding settings need). Account & phone and About come after them
 * (SettingsView) */
function meetube(pages: StartPage[], more: (pref: LanguagePref) => void, chat: () => void, keys: () => void, sidebar: () => void, clock: (style: string | null) => void,
    hide: () => void, margin: (side: string, px: number | null) => void, restart: () => void, brand: Brand): Category[] {
    // (Theme first: it sets all the parts below it at once; then the logo, then each part)
    var theme: (Setting | string)[] = [themeSetting(brand), homeLookSetting(), logoSetting(brand)];
    // The registered themes, only when there is more than one (beside the look's Theme)
    if (themes().length > 1) {
        theme.push(pref(tr('Theme'), tr('How the app looks'), '', 'theme', function () {
            return themes().map(function (t) { return { value: t.id, name: t.name, note: '' }; });
        }, function (id) { applyTheme(String(id)); }));
    }
    theme.push(coloursSetting(brand), fontSetting(), textSizeSetting(brand), tileSizeSetting(brand), iconsPageSetting(brand), signSetting(brand),
        // (the looks of Theme, each the same for everyone, and the account's own)
        whoSetting());
    // Branding, under its own small heading, where the TV has a home screen entry the app can change (webOS): its logo,
    // name and tile colour there; on Android its logo there alone
    if (hasHomeScreen()) {
        theme.push(tr('Branding'), homeIconSetting(brand), homeNameSetting(brand), homeColorSetting(brand));
    } else if (hasHomeLogos()) {
        theme.push(tr('Branding'), homeIconSetting(brand));
    }
    return [
        { title: tr('Playback'), settings: ([
            autoplay(),
            pref(tr('Video quality'), tr('The quality videos start at'), pic('clear_search_history'), 'quality', [
                { value: 0, name: tr('Auto'), note: tr('as good as the video and the connection allow, up to 4K') },
                { value: HIGHEST, name: tr('Highest available'), note: tr('the best the video has, up to 8K where the TV plays it') },
                { value: 2160, name: '4K (2160p)', note: tr('or the closest below it') },
                { value: 1440, name: '1440p (2K)', note: tr('or the closest below it') },
                { value: 1080, name: '1080p (HD)', note: tr('or the closest below it') },
                { value: 720, name: '720p', note: tr('or the closest below it') },
                { value: 480, name: '480p', note: tr('or the closest below it') },
                // (these for the player's quality menu, whose choice is kept here)
                { value: 360, name: '360p', note: tr('or the closest below it') },
                { value: 240, name: '240p', note: tr('or the closest below it') },
                { value: 144, name: '144p', note: tr('or the closest below it') }
            ]),
        ] as (Setting | string)[]).concat(hasDownloads() ? [
            pref(tr('Download quality'), tr('The quality videos are downloaded in. A higher one takes more space on the TV.'), pic('clear_search_history'), 'downloadQuality', [
                { value: 0, name: tr('Highest available'), note: '' },
                { value: 2160, name: '4K (2160p)', note: tr('or the closest below it') },
                { value: 1440, name: '1440p (2K)', note: tr('or the closest below it') },
                { value: 1080, name: '1080p (HD)', note: tr('or the closest below it') },
                { value: 720, name: '720p', note: tr('or the closest below it') },
                { value: 480, name: '480p', note: tr('or the closest below it') }
            ])
        ] : [], [
            pref(tr('Video codec'), tr('The codec videos start in, chosen before the quality'), pic('clear_search_history'), 'codec', codecChoices),
            pref('HDR', tr('Brighter highlights and more colours, where a video has them'), pic('clear_search_history'), 'hdr', hdrChoices),
            pref(tr('Super resolution'), tr('YouTube\'s sharper copies of videos uploaded in low resolution'), pic('clear_search_history'), 'upscaled',
                onOff(tr('a video that has upscaled copies plays the sharpest'), tr('videos play no higher than they were uploaded'))),
            // (your word, 2026-12-07: a setting, the quicker start by default, in Playback)
            pref(tr('Copy-protected videos'), tr('Some videos have their best quality only copy-protected'), pic('clear_search_history'), 'protectedBest',
                onOff(tr('in their best quality, which starts a few seconds slower'), tr('a quicker start, in the best quality without copy protection'))),
            pref(tr('Audio codec'), tr('The sound videos play with, where they have it'), pic('clear_search_history'), 'sound', soundChoices),
            // (a user's wish, r/webos 2026-11-27: the TV's sound out to an amplifier, which the TV's volume does not reach,
            // louder from this app than from others; each video starts at it: own-player.ts takeVolume)
            pref(tr('Volume'), tr('How loud videos play'), pic('clear_search_history'), 'volume', VOLUMES.map(function (level) {
                return { value: level, name: level + ' %', note: level === 100 ? tr('as loud as the video is') : '' };
            })),
            // (issue #26: the speed videos start at, and kept per channel and per video)
            pref(tr('Playback speed'), tr('The speed videos start at'), pic('clear_search_history'), 'speed', speedChoices),
            speedsPer('channels'),
            speedsPer('videos'),
        ] as (Setting | string)[]).concat(soundEffects(), android() ? [
            // (issue #56; the player asks as each video starts: own-player.ts matchRate)
            pref(tr('Auto frame rate'), tr('The TV\'s refresh rate follows the video\'s, for smoother movement'), pic('clear_search_history'), 'frameRate', [
                { value: 'tv', name: tr('As the TV is set'), note: tr('only where Android\'s own setting lets apps switch it') },
                { value: 'on', name: tr('On'), note: tr('the screen may go black for a moment as a video starts and ends') },
                { value: 'off', name: tr('Off'), note: tr('the TV keeps its own rate') }
            ])
        ] : [], [
            // (issue #52)
            pref(tr('Back twice to leave'), tr('What Back does in a playing video'), pic('clear_search_history'), 'backTwice',
                onOff(tr('it asks first: a second Back leaves the video'), tr('one Back leaves the video'))),
            // Its picture drawn for the app, as Most replayed's
            pref(tr('Pause on chapters'), tr('Up in a video shows its chapters to pick from'), pic('clear_search_history'), 'chaptersPause',
                onOff(tr('the video waits while you pick'), tr('the video plays on while you pick'))),
            // (a user's wish, issue #9: "need to go there only when press ok")
            pref(tr('Left and Right'), tr('What Left and Right do during video playback'), pic('clear_search_history'), 'jumpOn', [
                { value: 'press', name: tr('Jump at once'), note: tr('each press jumps {1} s, as in YouTube\'s TV app', prefs().jumpSeconds) },
                { value: 'ok', name: tr('Jump on OK'), note: tr('they move the marker and show the picture there; OK jumps, Back stays') }
            ]),
            pref(tr('Jump length'), tr('How far one press of Left or Right jumps in a video'), pic('clear_search_history'), 'jumpSeconds', JUMPS.map(function (s) {
                return { value: s, name: s + ' s', note: s === 10 ? tr('as in YouTube\'s TV app') : '' };
            })),
            // (signed in, its starts are slower than a guest's: measured on the TV)
            pref(tr('Streams by SABR'), tr('How playback gets the video streams'), pic('parent_code'), 'sabr',
                onOff(tr('as YouTube\'s TV app does (signed in, by SABR), as a guest when that fails. Videos start slower this way'),
                    tr('as a guest, signed in (by SABR) only when YouTube asks, as for an age check'))),
            tr('Playlists in the player')
        ] as (Setting | string)[]).concat(playerPlaylists()) },
        { title: tr('Language & subtitles'), settings: [
            appLanguage(restart),
            country(restart),
            subtitles(more),
            subtitlesPerChannel(),
            pref(tr('Subtitle style'), tr('How YouTube\'s automatic subtitles appear'), pic('language'), 'captionStyle', CAPTION_STYLES),
            pref(tr('Subtitle size'), tr('How large subtitles appear during playback'), pic('language'), 'captionSize', CAPTION_SIZES.map(function (size) {
                return { value: size, name: size + ' %', note: size === 100 ? tr('as YouTube shows them') : '' };
            })),
            captionColoursSetting(brand),
            audioLanguage(more)
        ] },
        { title: tr('Speed'), settings: [
            pref(tr('Videos start sooner'), tr('The video or page whose tile you rest on gets ready'), pic('send_feedback'), 'preload',
                onOff(tr('it opens about a second sooner'), ''))
        ].concat(nativeHook() ? [
            // (the Android app where it has its own video layer: src/youtube/android/native.ts)
            pref(tr('Android\'s video player'), tr('How videos are shown on this device'), pic('send_feedback'), 'nativePlayer',
                onOff(tr('on a layer of their own, as YouTube\'s app shows them: smooth in 4K and at 60 fps'), tr('in the page, as before: 4K and 60 fps may stutter on most TVs')))
        ] : android() ? [] : [
            // (LG TVs: their engine waits 3 s after every jump unless the video seems to end soon; Android has no such wait)
            pref(tr('Quick jumps'), tr('Jumping through a video'), pic('send_feedback'), 'quickJumps',
                onOff(tr('the picture comes in about half a second (what was loaded further ahead is loaded again)'), tr('the picture comes after about two seconds')))
        ]).concat([
            pref(tr('Start picture'), tr('What shows behind the loading spinner while a video starts, until it moves'), pic('reset_app'), 'startPicture', [
                { value: 'tile', name: tr('The tile\'s picture'), note: tr('sharp, at once; it melts into the video once that moves') },
                { value: 'frame', name: tr('The frame it starts on'), note: tr('the very picture it opens with, blurry: from YouTube\'s seek previews') },
                { value: 'none', name: tr('None'), note: tr('dark until the video plays: its picture comes soonest') }
            ]),
            pref(tr('Tile pictures'), tr('How sharp the tiles\' pictures are'), pic('linked_devices'), 'pictures', [
                { value: 'sharpest', name: tr('Sharpest'), note: tr('the clearest pictures; they take the most memory (about 30 MB more while a video plays)') },
                { value: 'sharp', name: tr('Sharp'), note: tr('clearer pictures, a little more memory') },
                { value: 'standard', name: tr('Standard'), note: tr('YouTube\'s small pictures: softer on this screen, the least memory') }
            ]),
            // (issue #41: on a slow device the slide is what takes the time, every frame of it a whole screen drawn)
            pref(tr('Slide animations'), tr('How the screens, rows and lists move when you press the arrows'), pic('send_feedback'), 'slides',
                onOff(tr('they slide to their place'), tr('they jump straight to their place: less to draw on a slow device')), applySlides)
        ]) },
        { title: tr('Theme'), settings: theme },
        { title: tr('Screens'), settings: ([
            // Any page of the rail
            pref(tr('Start page'), tr('The screen the app starts on'), pic('location'), 'startPage', function () {
                return pages.map(function (p) { return { value: p.id, name: p.label, note: '' }; });
            }),
            // (the sidebar in edit mode, the keys in it: main.ts editSidebar; Back there comes back to this row)
            pageSetting(tr('Edit sidebar'), tr('The sidebar\'s entries in your own order, and the ones you don\'t use hidden'), pic('location'), sidebar,
                tr('Edit sidebar'), sidebarNote),
            // (taken by the app at once, the screens moved behind the choices: main.ts autoHide; its margins in its
            // choices, each shown on the app as the focus is on it, set by OK: main.ts tryMargins)
            autoHideSetting(hide, margin),
            // (its picture drawn for the app; the clock is in view here: drawn at once as set, the style the focus is on
            // drawn on it meanwhile)
            clockSetting(clock),
            // (issue #26: the clocks and every time of day the app writes; the clocks drawn anew at once, the clock in the
            // corner in view here: as the style set is)
            pref(tr('Time format'), tr('How the clocks and the times of day in the app are written'), 'screen-clock.png', 'clock12', [
                { value: false, name: tr('24 hours'), note: '13:05' },
                { value: true, name: tr('12 hours'), note: tr('{1} PM', '1:05') }
            ], function () { clock(null); }),
            // (Search takes it as the focus goes into it next, a text box as it opens: views/search.ts, ui/text-page.ts)
            pref(tr('Keyboard'), tr('The keyboard Search and text boxes open with'), pic('clear_search_history'), 'keyboard', [
                { value: 'app', name: tr('StreamCloud keyboard'), note: tr('its keyboard key brings the TV\'s') },
                { value: 'tv', name: tr('The TV\'s keyboard'), note: tr('Back on it brings StreamCloud\'s') }
            ]),
            // (main.ts: Search takes it as it opens next)
            pref(tr('Search glow'), tr('The coloured light that goes once around the screen\'s edges as Search opens'), pic('clear_search_history'),
                'searchGlow', onOff(tr('the edges light up as Search opens'), tr('Search opens without it'))),
            tr('Subscriptions'),
            // The one in force is ticked: the viewer's choice, else the theme's (the screen takes it when it shows next).
            // Its picture drawn for the app, as Most replayed's
            pick(tr('Channels in Subscriptions'), tr('Where the Subscriptions screen lists your channels'), 'subscriptions.png', [
                { value: 'side', name: tr('On the side'), note: tr('a list of all your channels, each one\'s videos beside it, as YouTube\'s TV app') },
                { value: 'top', name: tr('Up top'), note: tr('round pictures in a row over the videos, with All, Today, Videos and Live under them') }
            ], subsLayout, function (value) { setPref('subsLayout', String(value)); }),
            // (the screen takes it when it shows next)
            pref(tr('Most relevant in Subscriptions'), tr('YouTube\'s own pick of videos, in a row over your subscriptions\' videos'), 'relevant.png', 'subsRelevant', [
                { value: true, name: tr('On'), note: tr('as YouTube\'s TV app') },
                { value: false, name: tr('Off'), note: tr('only your subscriptions\' videos, newest first') }
            ]),
            tr('Channels'),
            // (a channel's page takes it when it opens next)
            pref(tr('Channel banner'), tr('The top of a channel\'s page, behind its name: the video it plays there while you rest on Play mix, its cover picture, or neither'),
                pic('clear_watch_history'), 'channelBanner', [
                    { value: 'video', name: tr('Video'), note: tr('it starts after a few seconds, with or without sound as Previews says') },
                    { value: 'cover', name: tr('Cover picture'), note: tr('only the channel\'s picture shows') },
                    { value: 'black', name: tr('Black'), note: tr('a plain dark band: one picture less to load') }
                ]),
            // (what is drawn over a video: moved here from Playback)
            tr('Player'),
            // (the player asks it at each key)
            pref(tr('Clean picture'), tr('Pause and jump in a video without the player\'s controls over it'), pic('clear_watch_history'), 'cleanPicture',
                onOff(tr('only Up and Down show the controls; subtitles stay'), tr('the controls show at every pause and jump'))),
            pref(tr('Hide the player\'s buttons'), sentence(tr('after a few seconds without a key')), pic('clear_watch_history'), 'controlsHide',
                [3, 4, 5, 8, 10, 15, 0].map(function (s) { return { value: s, name: s ? tr('After {1} seconds', s) : tr('Never'), note: '' }; })),
            pref(tr('Clock in videos'), tr('The time of day in a corner of the picture while a video plays'), 'clock.png',
                'videoClock', function () {
                    var shows = prefs().videoClockBar ? tr('only while the player\'s controls show') : tr('always there, also when the controls are hidden');
                    return [
                        // (said only where the screens' own is on)
                        { value: 'off', name: tr('Off'), note: prefs().clock !== 'off' ? tr('the clock shows only on the app\'s screens') : '' },
                        { value: 'left', name: tr('Top left'), note: shows },
                        { value: 'right', name: tr('Top right'), note: shows }
                    ];
                }),
            // (a viewer's wish, issue #26: the clock away with the controls; the player takes it as it shows next)
            pref(tr('When the clock shows'), tr('Whether the clock over a video stays there all the time, or shows only with the player\'s controls'), 'clock.png',
                'videoClockBar', [
                    { value: false, name: tr('Always'), note: tr('always there, also when the controls are hidden') },
                    { value: true, name: tr('With the controls'), note: tr('only while the player\'s controls show') }
                ]),
            // (a viewer's wish, issue #42; the player takes it as it shows next)
            pref(tr('End time under the clock'), tr('When the video ends, under the clock in videos'), 'clock.png',
                'videoClockEnds', onOff(tr('the time of day it ends, at the speed it plays at'), '')),
            // (a viewer's wish, 2026-12-09: the time still to play; the bar takes it at its next time)
            pref(tr('Time in the bar'), tr('What the time beside the progress bar shows, after where the video is'), 'clock.png',
                'barTime', [
                    { value: 'length', name: tr('Length'), note: tr('how long the whole video is, as YouTube shows it') },
                    { value: 'remaining', name: tr('Remaining'), note: tr('how much of the video is still to play, with a minus') },
                    { value: 'left', name: tr('Time left'), note: tr('how long it still plays, at the speed it plays at') },
                    { value: 'ends', name: tr('Ends at'), note: tr('the time of day it ends, at the speed it plays at') }
                ]),
            // (a viewer's photo, 2026-12-19: the channel's line, at YouTube's 60% white, was lost over a bright picture; the
            // bar takes it as it shows next)
            pref(tr('Info bar text'), tr('How solid the channel, views and age over a video are, and the time beside the bar'),
                'theme.png', 'osdText', [
                    { value: 100, name: '100 %', note: '' },
                    { value: 85, name: '85 %', note: '' },
                    { value: 60, name: '60 %', note: tr('as YouTube\'s TV app') }
                ]),
            // (issue #58; the watch page takes it as it shows next)
            several(tr('Player buttons'), tr('The ones shown under a video. Play and Settings always are'), pic('clear_watch_history'), 'watchButtons', function () {
                return [
                    { value: 'channel', name: tr('Channel'), note: '' },
                    { value: 'description', name: tr('Description'), note: '' },
                    { value: 'subscribe', name: tr('Subscribe'), note: '' },
                    { value: 'previous', name: tr('Previous video'), note: '' },
                    { value: 'next', name: tr('Next video'), note: '' },
                    { value: 'volume', name: tr('Sound'), note: '' },
                    { value: 'like', name: tr('Like'), note: '' },
                    { value: 'dislike', name: tr('Dislike'), note: '' },
                    { value: 'comments', name: tr('Comments'), note: '' },
                    { value: 'save', name: tr('Save'), note: '' },
                    { value: 'chat', name: tr('Live chat'), note: '' },
                    { value: 'subtitles', name: tr('Subtitles'), note: '' },
                    { value: 'mini', name: tr('Mini player'), note: '' }
                ];
            }),
            // Its picture drawn for the app in the style of YouTube's
            pref(tr('Most replayed'), tr('A graph over the progress bar of the parts people watch again the most, from YouTube'),
                'replays.png', 'replays', onOff(tr('shown on videos YouTube has one for (popular ones)'), tr('no graph'))),
            // (issue #23, your word 2026-12-07: a setting, off by default; the watch page takes it as it shows next)
            pref(tr('Related videos'), tr('The row of videos under the player\'s buttons'), pic('clear_watch_history'), 'relatedHidden', [
                { value: false, name: tr('Peeking under the buttons'), note: tr('their top shows under the buttons, as in YouTube\'s app') },
                { value: true, name: tr('Hidden until Down'), note: tr('the buttons lower, at the bottom of the screen; Down brings the videos up') }
            ]),
            // (a song shown as its cover: player/song-screen.ts)
            tr('Music'),
            songSetting(brand, tr('Song screen'), tr('How a song shown as its cover looks. Each style keeps moving, so nothing sharp stands still on an OLED screen'),
                'songScreen', [
                    { value: 'drift', name: tr('Drift'), note: tr('moves a few pixels each minute: too little to see, enough to spare an OLED screen\'s pixels') },
                    { value: 'breathe', name: tr('Breathe'), note: tr('the cover slowly grows and settles') },
                    { value: 'zoom', name: tr('Zoom'), note: tr('the picture slowly zooms in and out inside the cover') },
                    { value: 'float', name: tr('Float'), note: tr('the cover glides around the screen') },
                    { value: 'vinyl', name: tr('Vinyl'), note: tr('a record turns beside its sleeve, which moves a few pixels to and fro: too little to see, enough to spare an OLED screen\'s pixels') },
                    { value: 'off', name: tr('Off'), note: tr('the cover stands still') }
                ]),
            songSetting(brand, tr('Song background'), tr('What fills the screen behind a song\'s cover'), 'songBackground', [
                { value: 'blur', name: tr('Blur'), note: tr('a soft blur of the cover') },
                { value: 'colour', name: tr('Colour'), note: tr('the cover\'s own colour, as YouTube\'s TV app') },
                { value: 'gradient', name: tr('Gradient'), note: tr('the cover\'s colours, softly where they are') },
                { value: 'black', name: tr('Black'), note: tr('the pixels around the cover stay off on an OLED screen') }
            ]),
            // (a cover uploaded as a video: player/still-cover.ts)
            pref(tr('Still music videos'), tr('A music video that is only a picture of its cover (official audio, a full album) shows as a song, found from its own frames'),
                pic('clear_watch_history'), 'songStill', onOff(tr('shown as songs'), tr('played as videos'))),
            tr('Shorts'),
            // (the Shorts screen takes them as a key comes and as a Short moves: player/shorts.ts wakeRing, glow)
            pref(tr('Border around the Short'), tr('The ring round a Short while it has the focus'), pic('clear_watch_history'), 'shortsRing', [
                { value: 'fades', name: tr('Fades'), note: tr('after a few seconds without a key') },
                { value: 'always', name: tr('Always'), note: '' },
                { value: 'never', name: tr('Never'), note: '' }
            ]),
            pref(tr('Glow beside the Short'), tr('The Short\'s colours softly beside it, from its picture'), pic('clear_watch_history'), 'shortsGlow', onOff('', '')),
            tr('Previews'),
            pref(tr('Previews'), tr('The video whose tile you rest on plays in the tile'), pic('clear_watch_history'), 'previews', [
                { value: 'sound', name: tr('With sound'), note: '' },
                { value: 'muted', name: tr('Without sound'), note: '' },
                { value: 'off', name: tr('Off'), note: '' }
            ]),
            pref(tr('Mini player'), tr('The video plays on in a corner while you browse: Play brings it back, Stop closes it'), pic('clear_watch_history'), 'miniPlayer', [
                { value: 'button', name: tr('Button'), note: tr('the Mini player button in the video\'s controls') },
                { value: 'back', name: tr('Button and Back'), note: tr('Back in a playing video opens it too') },
                { value: 'off', name: tr('Off'), note: '' }
            ]),
            pref(tr('Long titles'), tr('A title too long for its tile, on the tile you rest on'), pic('send_feedback'), 'longTitles', [
                { value: '', name: tr('Off'), note: tr('it ends in dots') },
                { value: 'unfold', name: tr('Unfold'), note: tr('all of it shows at once, on more lines') },
                { value: 'scroll', name: tr('Scroll'), note: tr('it glides to its end and back') }
            ]),
            // (the screens draw their rows again as they show next: api/filters.ts stampedOn; the player's with its next video)
            pref(tr('Views on tiles'), tr('The channel, views and age under a tile'), pic('send_feedback'), 'tileViews', [
                { value: 'word', name: tr('With the word'), note: trn(VIEWS, 20000, shortCount(20000)) },
                { value: 'number', name: tr('Number only'), note: shortCount(20000) },
                { value: 'hidden', name: tr('Hidden'), note: '' }
            ]),
            tr('Playlist page')
        ] as (Setting | string)[]).concat(listPage(), homeScreen()) },
        { title: tr('Filters'), settings: filters(brand.type) },
        { title: tr('Live chat'), settings: [liveChat(chat)] },
        { title: tr('Add-ons'), settings: [
            group('SponsorBlock', [sponsorBlock(),
                pref(tr('When a part comes'), tr('What the player does as a marked part begins'), 'sponsorblock.png', 'skipAsk', [
                    { value: true, name: tr('Ask first'), note: tr('a notice shows while it plays, OK skips it') },
                    { value: false, name: tr('Skip at once'), note: tr('a notice says what was skipped') }
                ])]),
            // DeArrow's logo (from github.com/ajayyy/DeArrow, based on Twemoji), bundled with the app
            group('DeArrow', [
                pref('DeArrow', tr('Titles and thumbnails DeArrow\'s users submit, in place of clickbait'), 'dearrow.png', 'dearrow', [
                    { value: '', name: tr('Off'), note: tr('YouTube\'s titles and thumbnails') },
                    { value: 'classic', name: tr('Classic'), note: tr('DeArrow\'s titles and thumbnails wherever its users submitted them') },
                    { value: 'casual', name: tr('Casual'), note: tr('YouTube\'s own titles where DeArrow\'s users voted them fine (funny, clever, descriptive), DeArrow\'s elsewhere') }
                ]),
                dearrowOptions()
            ]),
            // Its picture drawn for the app, as Most replayed's
            group('Return YouTube Dislike', [
                pref(tr('Dislike counts'), tr('How many dislike a video, on its watch page beside the likes, as Return YouTube Dislike estimates them'),
                    'dislikes.png', 'dislikes', onOff(tr('asked of returnyoutubedislike.com for each video whose watch page you open'), tr('no count')))
            ]),
            // (its picture drawn for the app: AiSList has no logo of its own)
            group('AiSList', aislist(brand.type)),
            group(tr('Screen off and dimming'), [
                // Choosing one shows it; its picture drawn for the app, as Most replayed's
                pref(tr('Screen off'), tr('How the screen goes black while the sound plays on: the Screen off shortcut (Settings › Remote) or the player\'s settings.'),
                    'screenoff.png', 'screenOff', [
                        { value: 'iris', name: tr('Film iris'), note: tr('a circle closes on the middle, like the end of an old film') },
                        { value: 'crt', name: tr('Old TV'), note: tr('the picture closes into a glowing line and a dot, like a tube TV switched off') },
                        { value: 'shutter', name: tr('Camera shutter'), note: tr('six blades close in, turning, like a camera\'s shutter') },
                        { value: 'curtain', name: tr('Theatre curtain'), note: tr('red curtains meet in the middle, then the stage goes dark') },
                        { value: 'blinds', name: tr('Blinds'), note: tr('strips close from the top down, like blinds') },
                        { value: 'sweep', name: tr('Sweep'), note: tr('black sweeps across from the right with a soft edge') },
                        { value: 'fade', name: tr('Slow fade'), note: tr('the picture fades to black in a second and a half') },
                        { value: 'random', name: tr('Random'), note: tr('a different one of these each time') },
                        { value: 'none', name: tr('None'), note: tr('black at once') }
                    ], function () { screenOff(true); }),
                screenWaking(),
                pref(tr('Dim the screen'), tr('After this long without a button press, while no picture runs, the screen dims; a button brings it back'),
                    'screenoff.png', 'dimAfter', [
                        { value: 0, name: tr('Never'), note: tr('the screen stays as it is') },
                        { value: 1, name: tr('After 1 minute'), note: tr('dims when nothing has been pressed for a minute') },
                        { value: 3, name: tr('After 3 minutes'), note: tr('dims when nothing has been pressed for 3 minutes') },
                        { value: 5, name: tr('After 5 minutes'), note: tr('dims when nothing has been pressed for 5 minutes') },
                        { value: 10, name: tr('After 10 minutes'), note: tr('dims when nothing has been pressed for 10 minutes') },
                        { value: 15, name: tr('After 15 minutes'), note: tr('dims when nothing has been pressed for 15 minutes') }
                    ], function () { dimShow(); }),
                pref(tr('How dark it dims'), tr('How much of the picture is left when the screen dims'), 'screenoff.png', 'dimLevel', [
                    { value: 40, name: tr('Slightly'), note: tr('the screen keeps most of its light') },
                    { value: 70, name: tr('Dark'), note: tr('about a third of the light is left') },
                    { value: 90, name: tr('Very dark'), note: tr('only a faint glow is left, kind to an OLED') }
                ], function () { dimShow(); }),
                pref(tr('Casting with the screen off'), tr('When a video is cast from a phone while the screen is off'), 'screenoff.png', 'castWakes', [
                    { value: false, name: tr('The screen stays off'), note: tr('the video plays with the screen dark, as for music from your phone') },
                    { value: true, name: tr('The screen wakes'), note: tr('the screen comes back for the new video') }
                ])
            ])
        ] },
        { title: tr('Remote'), settings: [shortcutsSetting(keys)] }
    ];
}

/** History (Settings › Account & phone, first: whatever comes of the account's own after it) */
function historySetting(): Setting {
    return pref(tr('History'), tr('What you watch during playback, told to YouTube'), pic('privacy_and_terms'), 'history',
        onOff(tr('it goes into your YouTube history, and YouTube remembers where you stopped'), tr('StreamCloud tells YouTube nothing of what you watch')));
}

/** Linking a phone: by casting on the same network, or with a TV code from another (YouTube's steps) */
var LINK: Setting[] = [
    { label: tr('Link with Wi-Fi'), summary: '', picture: '', wifi: true, steps: [tr('On your phone, connect to the same Wi-Fi network as this device.'),
        tr('Open the YouTube app on your phone.'), tr('Tap the cast icon and select this device.')] },
    { label: tr('Link with TV code'), summary: '', picture: '', code: true, steps: [tr('On your phone, open the YouTube app.'),
        tr('Tap the cast icon.'), tr('Tap \'Link with TV code\' and enter the code below.')] }
];

/** About: the app's version, a newer one that is out with where to get it (api/update.ts: known some time
 * after the start, so asked each time About is drawn), the device it runs on, where its code is, what it uses */
function about(): Setting {
    var where = device();
    // (the app's own logo, the first: not the one chosen)
    return { label: tr('About'), summary: tr('StreamCloud YouTube for TV'), picture: logoFile(LOGOS[0]), info: function () {
        return [
            tr('Version {1}', appVersion()),
            where ? tr('On {1}', where) : '',
            tr('Open-source licenses and third-party notices are included with StreamCloud.'),
            tr('Not made by YouTube or Google'),
            // (what went wrong lately has its own page, the row below: how many lines it has)
            noted().length ? problemsTitle() + ': ' + noted().length : ''
        ].filter(function (line) { return line; });
    } };
}

/** Latest problems: what went wrong lately, on its own page for a report of a problem (open: views/problems-page.ts);
 * the note says how many lines it has */
function problemsSetting(open: () => void): Setting {
    return pageSetting(problemsTitle(), problemsHint(), logoFile(LOGOS[0]), open, tr('Open it'), function () {
        // (how many, and when the newest was: its time today, else its day)
        var all = noted();
        var at = all.length ? all[0].at : 0;
        return all.length ? all.length + ' · ' + (new Date(at).toDateString() === new Date().toDateString() ? localClock(at) : dayMonth(at)) : '';
    });
}

/** The device: the Android app's model and version (its browser names an LG TV, as YouTube needs), else an LG TV's
 * model and firmware as webOS gives them (or as an older build's browser named them, with the webOS year; '' none) */
function device(): string {
    var shell = android();
    if (shell) {
        return shell.device ? shell.device() : 'Android';
    }
    // webOS's own word on it (a webOS app's: its model and firmware)
    var palm = (window as unknown as { PalmSystem?: { deviceInfo?: string } }).PalmSystem;
    try {
        var info = JSON.parse(palm && palm.deviceInfo || 'null');
        if (info && info.modelName) {
            return 'LG ' + info.modelName + (info.platformVersion ? ', firmware ' + info.platformVersion : '');
        }
    } catch (e) {
        // not JSON: from the browser's name below
    }
    var ua = navigator.userAgent;
    var model = /\(LG, ([^,)]+)/.exec(ua);
    if (!model) {
        return '';
    }
    var year = /webOS\.TV-(\d+)/.exec(ua);
    var firmware = /_TV_\w+\/([\d.]+)/.exec(ua);
    return 'LG ' + model[1] + (year ? ', webOS TV ' + year[1] : '') + (firmware ? ', firmware ' + firmware[1] : '');
}

/** "a thing" as "A thing" */
function sentence(s: string): string {
    return s.charAt(0).toUpperCase() + s.slice(1);
}

/** A setting's picture as it is now ('' none) */
function pictureOf(s: Setting): string {
    return typeof s.picture === 'function' ? s.picture() : s.picture;
}

/** i moved by an arrow in a grid of count tiles in columns: a row up or down (down from the last full row: to the last
 * tile), or one right within its row; where there is none: i */
export function gridStep(i: number, count: number, columns: number, code: number): number {
    if (code === KEY.RIGHT) {
        return i % columns < columns - 1 && i + 1 < count ? i + 1 : i;
    }
    if (code === KEY.UP) {
        return i >= columns ? i - columns : i;
    }
    var rows = Math.ceil(count / columns);
    return i + columns < count ? i + columns : Math.floor(i / columns) < rows - 1 ? count - 1 : i;
}

/** i moved one up or down, clamped to 0..count-1 */
function step(i: number, count: number, code: number): number {
    return Math.max(0, Math.min(count - 1, i + (code === KEY.UP ? -1 : 1)));
}

/** How a setting is set, for the line under its name: its set choices' names (a page's: its note; a group's: its first
 * setting's; '' none) */
function valueOf(s: Setting): string {
    var c = s.choices;
    return s.group ? valueOf(s.group[0]) : !c ? '' : s.open ? sentence(c.list()[0].note) : s.named ? s.named() : setNames(c) || s.unset || '';
}

/** Puts settings in a list as rows, each its name and the line for how it is set (a text: a small heading over those
 * after it); the lines are drawn when it shows (drawnAt -1) */
function rowsIn(r: Rows, settings: (Setting | string)[]): void {
    r.list.innerHTML = '';
    r.rows = [];
    r.drawnAt = -1;
    settings.forEach(function (s) {
        if (typeof s === 'string') {
            r.list.appendChild(h('div', 'by-settings-group', s));
            return;
        }
        r.rows.push(rowFor(r, s));
    });
    r.at = Math.max(0, Math.min(r.at, r.rows.length - 1));
}

/** A setting's row at the end of a list: its name, and the line for how it is set (drawn when it shows). Made as a
 * row whose line is empty (--one: the line keeps its place), so it is as tall before its line is drawn as after: the
 * lists are measured for centring before that (measure), and a row that grew with its line, as it does at a larger
 * text size, left every row under it lower than measured (the 2017 TV, 2026-12-17, Settings & menus at 30 px: the
 * focused row past the screen's bottom from the list's middle on). No stylesheet may hide the empty line (app.css
 * did, :empty: the row was then as low as its name alone) */
function rowFor(r: Rows, s: Setting): Row {
    var el = r.list.appendChild(h('div', 'by-settings-item by-settings-item--two by-settings-item--one')) as HTMLElement;
    el.appendChild(h('div', 'by-settings-name', s.name || s.label));
    return { setting: s, el: el, value: el.appendChild(h('div', 'by-settings-value')) as HTMLElement };
}

/** A row's line for how its setting is set */
function drawValue(row: Row): void {
    var value = valueOf(row.setting);
    setText(row.value, value);
    toggleClass(row.el, 'by-settings-item--one', !value);
}

/** A group's list made anew for its settings (its element kept: in place on the screen): no row made until it shows,
 * on the setting it was on, or the last (windowIn) */
function groupIn(g: Rows, settings: Setting[]): void {
    g.list.innerHTML = '';
    g.rows = [];
    g.all = settings;
    g.from = g.to = 0;
    g.marked = -1;
    g.drawnAt = -1;
    // (measured anew: a list that fitted may not now)
    g.fits = undefined;
    g.at = Math.max(0, Math.min(g.at, settings.length - 1));
}

/** A group's rows within GROUP_WINDOW of the row around (the focus in the list; its first while the list is only shown,
 * which shows it from its top as the panel does then) shown (a short list's all): made hidden as they first come near (in
 * order, each where the list puts it), shown as they come in (their lines drawn then, where draw) and hidden as they
 * leave (display none: those above are scrolled past, and the list moves by the shown rows' places, so it looks the
 * same). Only the rows whose state changes are touched, as channel-column.ts draws its list: a step shows one and hides
 * one, whatever the list's length. Measured on the 2017 TV (2026-12-03) with 300 channels (Subtitles per channel), all
 * made and shown at once: the key that showed the list 163 ms, Back from a channel's choices 122 ms (the list laid out
 * again 79, its lines 43); made and shown near the focus, 25 and 27 ms */
function windowIn(g: Rows, around: number, draw: boolean): void {
    var all = g.all as Setting[];
    var span = GROUP_WINDOW * 2 + 1;
    var from = all.length > span ? Math.max(0, Math.min(around - GROUP_WINDOW, all.length - span)) : 0;
    var to = Math.min(all.length, from + span);
    while (g.rows.length < to) {
        var row = rowFor(g, all[g.rows.length]);
        row.el.style.display = 'none';
        g.rows.push(row);
    }
    var was = g.from as number;
    var wasTo = g.to as number;
    for (var i = Math.min(from, was); i < Math.max(to, wasTo); i++) {
        var shown = i >= from && i < to;
        if (shown !== (i >= was && i < wasTo)) {
            g.rows[i].el.style.display = shown ? '' : 'none';
            if (shown && draw) {
                drawValue(g.rows[i]);
            }
        }
    }
    g.from = from;
    g.to = to;
}

/** A long group's rows shown either side of the focus (windowIn) */
var GROUP_WINDOW = 12;

/** A group whose settings change (Setting.remake) made anew after a change, as it shows (drawPanel alone asks: a key
 * never rebuilds a list, nor is one rebuilt out of sight). Its list's element is kept and its rows put in again, on the
 * row they were on (or the last) */
function remade(s: Setting): Setting {
    if (s.remake) {
        var stamp = s.remake.stamp();
        if (stamp !== s.made) {
            s.made = stamp;
            s.group = s.remake.settings();
            if (s.groupList) {
                groupIn(s.groupList, s.group);
            }
        }
    }
    return s;
}

/** A group's list (Setting.group), built the first time it shows on the right; its rows lie in the right side's
 * scrolling part as its choices' buttons do (the list has no position of its own: their offsets are from there) */
function groupRows(s: Setting): Rows {
    if (!s.groupList) {
        s.groupList = { list: h('div', 'by-settings-sublist'), rows: [], at: 0, drawnAt: -1 };
        groupIn(s.groupList, s.group || []);
    }
    return s.groupList;
}

/** Focus location: the categories, the focused category's settings, a group's settings on the right (Setting.group), or
 * the choices on the right (of the focused setting, or of a group's: SettingsView.inner; a confirmation question may
 * cover them) */
type Place = 'categories' | 'settings' | 'group' | 'choices';

/** A setting's row in a list: its element and the line for how it is set */
interface Row {
    setting: Setting;
    el: HTMLElement;
    value: HTMLElement;
}

/** A list of settings as shown (a category's in the middle, a group's on the right): each setting's row, with the line
 * saying how it is set, the setting it is on (kept while the app runs), the lines' drawing (the view's changes then) */
interface Rows {
    list: HTMLElement;
    rows: Row[];
    at: number;
    drawnAt: number;
    /** A group's list: its lines' drawing (drawnAt) for which it was measured to fit the right side (scrollPanel) */
    fits?: number;
    /** A group's list (groupIn): its settings, the rows made from them so far (in order, as the focus nears them), the
     * rows shown (from, to) and the one marked focused (-1: none): windowIn */
    all?: Setting[];
    from?: number;
    to?: number;
    marked?: number;
}

/** A category as shown: its row on the left (with how many settings it has), its settings' list in the middle, how far
 * that scrolled and for which setting (-1: none yet), and where its rows are (SettingsView.measure; null: filled anew
 * since) */
interface Shown extends Rows {
    el: HTMLElement;
    count: HTMLElement;
    scrolled: number;
    centredAt: number;
    centring: Centring | null;
}

export class SettingsView implements View {
    el: HTMLElement;
    private menu: HTMLElement;
    private categoryList: HTMLElement;
    private middle: HTMLElement;
    private middleLine: HTMLElement;
    private panel: HTMLElement;
    private body: HTMLElement;
    private picture: HTMLImageElement;
    private heading: HTMLElement;
    private summary: HTMLElement;
    private steps: HTMLElement;
    private code: HTMLElement;
    private info: HTMLElement;
    private buttonsBox: HTMLElement;
    private note: HTMLElement;
    /** The choices and their note: their box (clips them where they scroll up under the picture and name), and what
     * scrolls in it */
    private choicesBox: HTMLElement;
    private scroller: HTMLElement;
    /** The categories in order, the focused one, the one whose list shows, Account & phone (the account's History & data
     * join it) */
    private categories: Shown[] = [];
    private category = 0;
    private showing: Shown | null = null;
    private account: Shown;
    /** Account & phone's own settings, before the account's History & data join them */
    private accountOwn: (Setting | string)[];
    private place: Place = 'categories';
    /** The setting of a group whose choices show on the right (place 'choices'; null: none, the focused setting's do) */
    private inner: Setting | null = null;
    /** The choices a setting shown in their place was opened from (Setting.opens): the inner setting then, and the
     * choice the focus was on (null: none opened) */
    private outer: { inner: Setting | null; button: number } | null = null;
    private focused = false;
    private shown = false;
    /** Scroll offsets of the categories (whether they scroll at all, and where their rows are: measure) and the right
     * side; the view's changes and the looks given (ui/theme.ts lookApplied: text sizes applied frames after the page
     * that set them closed) when the lists were measured last (-1: not laid out then) */
    private scrolled = 0;
    private categoriesScroll = false;
    private categoriesCentring: Centring | null = null;
    private measuredAt = -1;
    private measuredLook = -1;
    /** About's lines (the setting, the changes then and its lines) measured last, and whether they did not fit under
     * its picture (drawPanel) */
    private tightFor = '';
    private tight = false;
    private panelScrolled = 0;
    /** What the right side's scroll moves: the whole body, or the choices only (Logo); null: nothing yet */
    private panelMoving: HTMLElement | null = null;
    /** Changes that may set something anew (a choice, a page closed, the account, Settings shown again): the lines under
     * the settings' names are drawn again once a category shows after one */
    private changes = 0;
    /** The setting shown on the right, its choices, their buttons, the focused button */
    private drawn: Setting | null = null;
    private choices: Choice[] = [];
    private buttons: { el: HTMLElement; check: HTMLElement }[] = [];
    private button = 0;
    /** The setting whose choices are shown over the app (Setting.preview; null: none) */
    private previewing: Setting | null = null;
    /** The screen behind is shown (true) or let be (false) while a setting's choices are shown on the app */
    onPreview: (on: boolean) => void = function () { return undefined; };
    /** The Tile size page's line shows its screen behind it (main.ts tilesBehind: the screen Home stands for, '' none) */
    onBehind: (screen: TileScreen | 'all' | '') => TileScreen | 'all' | '' = function (screen) { return screen === 'home' ? '' : screen; };
    /** The sidebar shown open, or no longer, behind a page over the app (Text size's Sidebar: main.ts) */
    onRailOpen: (on: boolean) => void = function () { return undefined; };
    /** The sidebar out of sight, or back, under a page over the whole screen (Live chat settings: main.ts) */
    onCover: (on: boolean) => void = function () { return undefined; };
    /** Settings › Screens › Auto-hide was changed: the app takes it (main.ts autoHide) */
    onAutoHide: () => void = function () { return undefined; };
    /** Settings › Screens › Auto-hide › Left margin or Top margin: the one the focus is on tried on the app (null: the one set again;
     * gone: as Settings itself goes, the screen coming shown as set at once; main.ts tryMargins) */
    onMargin: (side: string, px: number | null, gone: boolean) => void = function () { return undefined; };
    /** The right side's drawing waiting for the next frame (a step through the categories: the left and the middle show
     * first; on the TV that halved a step's time) */
    private panelFrame = 0;
    private panelTimer = 0;
    /** Subtitles' "More languages" picker (built on first open); takes the keys while open */
    private languages: LanguagePicker | null = null;
    /** The page a custom logo's address, the home screen name or a colour's code is typed on (built on first open);
     * takes the keys while open */
    private typing: TextPage | null = null;
    /** Settings › Theme › Colours and Branding › Tile colour (built on first open): over the app; takes the keys while
     * open (its typing page before it) */
    private colours: ColourPage | null = null;
    /** Settings › Theme › Icons (built on first open): over the app; takes the keys while open */
    private icons: IconPage | null = null;
    /** Settings › Theme › Text size (built on first open): over the app; takes the keys while open */
    private sizes: TextSizePage | null = null;
    /** Settings › Theme › Tile size (built on first open): over the app; takes the keys while open */
    private tileSizes: TileSizePage | null = null;
    /** Settings › Theme › Loading spinner's preview over the app (built on its first use) */
    private signs: SignPreview | null = null;
    /** Settings › Screens › Song screen and Song background's preview over the app (built on its first use) */
    private songs: SongPreview | null = null;
    /** The setting told of the choice the focus is on (Setting.onFocus; null: none), and that choice */
    private toldSetting: Setting | null = null;
    private toldValue: Value | null = null;
    /** The keys Settings itself took so far (its pages' not counted): a choice that took a moment tells by it whether
     * the viewer went on meanwhile */
    private pressed = 0;
    /** The tiles as last drawn and what they were drawn from (a grid's choices): kept while those are the same, so a
     * tick moving does not build and decode every picture again */
    private tilesOf = '';
    /** Live chat settings (built on first open); takes the keys while open */
    private chat: ChatSettings | null = null;
    /** Shortcuts (built on first open); takes the keys while open */
    private keys: ShortcutsPage | null = null;
    private log: ProblemsPage | null = null;
    /** The focus is leaving for the sidebar's edit mode (Edit sidebar): the place in Settings kept for its return */
    private forSidebar = false;
    /** The account's History & data group as shown */
    private history: AccountGroup | null = null;
    /** The TV code ('' if none or expired), the text shown instead ('…' while requesting), the rest timer, the expiry
     * timer */
    private tvCode = '';
    private codeSaid = '';
    private codeTimer = 0;
    private codeEnd = 0;

    /** link: requests a TV code from YouTube; pages: possible start pages; question: the app's confirmation dialog
     * (gets keys first while shown); restart: starts the app again (a new language); host: what Shortcuts needs;
     * clock: draws the screens' clock in a style tried (null: as it is set) */
    constructor(private link: () => Promise<string>, pages: StartPage[], private question: Question, restart: () => void, private host: ShortcutHost,
        editSidebar: () => void, clock: (style: string | null) => void) {
        this.el = h('div', 'by-settings by-settings--split');
        setShown(this.el, false);
        this.el.appendChild(h('div', 'by-settings-title', tr('Settings')));
        this.menu = h('div', 'by-settings-menu');
        this.categoryList = h('div', 'by-settings-list');
        this.menu.appendChild(this.categoryList);
        this.el.appendChild(this.menu);
        this.el.appendChild(h('div', 'by-settings-line'));
        this.middle = this.el.appendChild(h('div', 'by-settings-middle')) as HTMLElement;
        this.middleLine = this.el.appendChild(h('div', 'by-settings-line by-settings-line--middle')) as HTMLElement;
        // (the panel's colour while it shows over the app: a layer of its own under it, so a change of colour repaints
        // that plain layer and not the panel's tiles, ~130 ms on the TV, 2026-11-16)
        this.el.appendChild(h('div', 'by-settings-backdrop'));
        var panel = this.panel = h('div', 'by-settings-panel');
        this.body = h('div', 'by-settings-body');
        this.picture = this.body.appendChild(fitImg('by-settings-picture'));
        this.heading = this.body.appendChild(h('div', 'by-settings-heading')) as HTMLElement;
        this.summary = this.body.appendChild(h('div', 'by-settings-summary')) as HTMLElement;
        var linkBox = this.body.appendChild(h('div', 'by-settings-link')) as HTMLElement;
        this.steps = linkBox.appendChild(h('ol', 'by-settings-steps')) as HTMLElement;
        this.code = linkBox.appendChild(h('div', 'by-settings-code')) as HTMLElement;
        this.info = this.body.appendChild(h('div', 'by-settings-info')) as HTMLElement;
        this.choicesBox = this.body.appendChild(h('div', 'by-settings-choices')) as HTMLElement;
        this.scroller = this.choicesBox.appendChild(h('div', 'by-settings-scroll')) as HTMLElement;
        this.buttonsBox = this.scroller.appendChild(h('div', 'by-settings-buttons')) as HTMLElement;
        this.note = this.scroller.appendChild(h('div', 'by-settings-note')) as HTMLElement;
        panel.appendChild(this.body);
        this.el.appendChild(panel);
        var self = this;
        // (a home screen choice the TV did not take: said in one line, the right side anew with the choice put back)
        onHomeRefused(function (e) { self.brandChosen(e); });
        meetube(pages, function (pref) { self.moreLanguages(pref); }, function () { self.openChat(); }, function () { self.openKeys(); },
            function () { self.forSidebar = true; editSidebar(); }, clock, function () { self.onAutoHide(); }, function (side, px) { self.onMargin(side, px, !self.shown); }, restart,
            { address: function (take) { self.pictureAddress(take); }, name: function () { self.namePage(); },
                chosen: function (e) { self.brandChosen(e); }, colours: function (mode) { self.openColours(mode); },
                saveLook: function () { self.saveLook(); }, icons: function () { self.openIcons(); }, sizes: function () { self.openSizes(); },
                tiles: function () { self.openTiles(pages); },
                sign: function (id) { self.previewSign(id); }, song: function (look) { self.previewSong(look); }, type: function (title, taken, start) { self.typeText(title, taken, start); } }).forEach(function (c) {
            self.addCategory(c);
        });
        // (History first: the account's own come and go after it)
        this.accountOwn = ([historySetting(), tr('Link TV & phone')] as (Setting | string)[]).concat(foundOnNetwork() ? LINK : LINK.filter(function (way) { return !way.wifi; }));
        this.account = this.addCategory({ title: tr('Account & phone'), settings: this.accountOwn });
        // About; under it Update and Check for new versions, in a build that has the service's address, and Latest
        // problems
        var problemsRow = problemsSetting(function () { self.openProblems(); });
        this.addCategory({ title: tr('About'), settings: ([about()] as Setting[])
            .concat(canBackUp() ? [backupSetting(question, restart)] : [], [problemsRow]) });
        this.drawFocus();
        // A logo that changes while a grid of logos shows (one chosen or removed, the account's picture come in,
        // another account): its tiles and ticks anew, the focus where it was
        drawLogo(function () {
            if (self.shown && !self.openPage() && self.drawn && self.drawn.grid) {
                self.drawPanel(true);
            }
        });
        // A click on a category or a setting focuses it (its settings or choices show, as in YouTube's Settings; a
        // category of one page opens it, as OK); on a choice it sets it; on a group's setting it shows its choices
        takesPointer(this.el, function (target) {
            var shown = self.categories[self.category];
            var g = self.openGroup();
            var c = holding(self.categories, target);
            var r = holding(shown.rows, target);
            var b = holding(self.buttons, target);
            var gr = g ? holding(g.rows, target) : -1;
            if (c >= 0) {
                self.category = c;
                self.place = 'categories';
                self.inner = null;
                self.outer = null;
            } else if (r >= 0) {
                shown.at = r;
                self.place = 'settings';
                self.inner = null;
                self.outer = null;
            } else if (b >= 0) {
                self.place = 'choices';
                self.button = b;
            } else if (g && gr >= 0) {
                g.at = gr;
                self.place = 'group';
            } else {
                return null;
            }
            self.drawFocus();
            return b >= 0 || gr >= 0 || c >= 0 && self.alone() && self.setting().open ? {} : { key: 0 };
        });
    }

    show(): void {
        var self = this;
        this.shown = true;
        setShown(this.el, true);
        // Set elsewhere meanwhile (the player's settings, a shortcut set from a page): the lines and the right side anew
        this.drawn = null;
        this.changes++;
        // (measured here, before anything is drawn: a step reads no layout)
        this.measure();
        this.drawFocus();
        this.drawValues();
        // Returning to "Link with TV code": request a code if there is none, as when focus rests on it
        if (this.setting().code) {
            this.askCode(false);
        }
        // On failure show none, rather than a previous account's
        historySettings().then(function (got) { self.putHistory(got); }, function () { self.putHistory(null); });
    }

    /** A video covers it (or not): Live chat settings' example messages go on once it is seen again */
    cover(covered: boolean): void {
        if (!covered && this.chat) {
            this.chat.seen();
        }
    }

    hide(): void {
        this.shown = false;
        this.previewOff();
        this.closeOwn();
        this.tellFocus();
        setShown(this.el, false);
    }

    /** Called after every key */
    setFocused(focused: boolean): void {
        if (focused === this.focused) {
            return;
        }
        this.focused = focused;
        // (left for the sidebar's edit mode: kept on its row, which Back there comes back to, its note drawn anew. Left
        // from choices shown over the app, the pointer on the sidebar: Settings whole again, as when it goes)
        if (!focused && !this.forSidebar) {
            this.previewOff();
            this.closeOwn();
        } else if (focused && this.forSidebar) {
            this.forSidebar = false;
            this.changed();
        }
        this.drawFocus();
    }

    /** Its page of that name, if made (SUBS) */
    private sub(name: string): SubPage | null {
        return (this as unknown as { [name: string]: SubPage | null })[name];
    }

    /** Its pages made so far */
    private pages(): SubPage[] {
        var made: SubPage[] = [];
        for (var i = 0; i < SUBS.length; i++) {
            var p = this.sub(SUBS[i]);
            if (p) {
                made.push(p);
            }
        }
        return made;
    }

    /** Its page shown over it (null: none): the first of SUBS that shows. Asked at every key: no list is made */
    private openPage(): SubPage | null {
        for (var i = 0; i < SUBS.length; i++) {
            var p = this.sub(SUBS[i]);
            if (p && p.shown) {
                return p;
            }
        }
        return null;
    }

    /** The page of its own while open (null: none; the pointer's layer: core/pointer.ts; it takes every key, the
     * shortcuts' too: main.ts) */
    layer(): HTMLElement | null {
        var open = this.openPage();
        return open ? open.layer() : null;
    }

    onKey(code: number): boolean {
        var page = this.openPage();
        if (page) {
            page.onKey(code);
            // Closed: the note and the line under its name say how it is set now. A grid's focus stays on the tile
            // the page was opened from (the one that adds a picture: its download moves it once it is in)
            // (one page closed over another, the Colours page's typing over it: that one still shows, nothing to draw yet)
            if (!page.shown && !this.openPage()) {
                this.drawPanel(!!this.drawn && !!this.drawn.grid);
                this.changed();
            }
            return true;
        }
        this.pressed++;
        // (any key but a step works on the right side as it is now)
        if (code !== KEY.UP && code !== KEY.DOWN) {
            this.panelNow();
        }
        if (this.place === 'choices') {
            this.choicesKey(code);
            return true;
        }
        if (this.place === 'group') {
            this.groupKey(code);
            return true;
        }
        var shown = this.categories[this.category];
        var inCategories = this.place === 'categories';
        switch (code) {
            case KEY.UP:
            case KEY.DOWN:
                if (inCategories) {
                    this.category = step(this.category, this.categories.length, code);
                } else {
                    shown.at = step(shown.at, shown.rows.length, code);
                }
                this.drawFocus();
                return true;
            case KEY.RIGHT:
            case KEY.OK:
                if (inCategories && !this.alone()) {
                    this.place = 'settings';
                    this.drawFocus();
                } else {
                    this.enter(code);
                }
                return true;
            case KEY.LEFT:
            case KEY.BACK:
                if (inCategories) {
                    return false;
                }
                this.place = 'categories';
                this.drawFocus();
                return true;
        }
        return false;
    }

    /** The focused category's focused setting (the middle's) */
    private row(): Setting {
        var shown = this.categories[this.category];
        return shown.rows[shown.at].setting;
    }

    /** The setting the right side is for: a group's whose choices show there, else the middle's focused one */
    private setting(): Setting {
        return this.inner && this.place === 'choices' ? this.inner : this.row();
    }

    /** Whether the focused category has one setting (shown on the right at once, without the middle) */
    private alone(): boolean {
        return this.categories[this.category].rows.length === 1;
    }

    /** Right or OK on a setting: its page opens, or its choices take the focus, or a group's list does, on the setting
     * it was on (Link with TV code: OK asks for a code again after a failure) */
    private enter(code: number): void {
        var s = this.setting();
        if (s.group) {
            this.place = 'group';
            this.drawFocus();
        } else if (s.open) {
            s.open();
        } else if (this.buttons.length) {
            this.place = 'choices';
            this.button = this.setButton();
            this.drawFocus();
            this.previewOn(s);
        } else if (code === KEY.OK && s.code) {
            this.askCode(true);
        }
    }

    /** A setting's choices shown over the app (Setting.preview) while they have the focus */
    private previewOn(s: Setting): void {
        if (s.preview) {
            this.previewing = s;
            toggleClass(this.el, 'by-settings--preview', true);
            this.onPreview(true);
        }
    }

    /** Keys in a group's list on the right: Up/Down move, Right or OK show the setting's choices there in its place (a
     * page's: it opens, the list stays), Left or Back return to the middle (to the categories for a group alone) */
    private groupKey(code: number): void {
        var g = this.openGroup() || groupRows(this.row());
        switch (code) {
            case KEY.UP:
            case KEY.DOWN:
                // (the row stepped to is made as it is drawn: windowIn)
                g.at = step(g.at, (g.all as Setting[]).length, code);
                this.drawButtons();
                break;
            case KEY.RIGHT:
            case KEY.OK:
                // (none made yet: the list not drawn, nothing focused to open)
                if (!g.rows[g.at]) {
                    break;
                }
                var s = g.rows[g.at].setting;
                if (s.open) {
                    s.open();
                } else if (s.choices) {
                    // (its picture, name, description and choices, the focus on the set one, as from the middle)
                    this.inner = s;
                    this.place = 'choices';
                    this.drawPanel();
                    this.previewOn(s);
                }
                break;
            case KEY.LEFT:
            case KEY.BACK:
                this.backToMiddle();
                break;
        }
    }

    /** Out of the choices: back to the choices they were opened from (Setting.opens: on that choice, its line as it is
     * set now), or to the group's list they were shown from (on that setting, likewise), else to the middle (to the
     * categories for a setting alone) */
    private choicesBack(): void {
        this.previewOff();
        var outer = this.outer;
        if (outer) {
            this.outer = null;
            this.inner = outer.inner;
            this.button = outer.button;
            this.drawPanel(true);
            return;
        }
        if (this.inner) {
            this.inner = null;
            this.place = 'group';
            this.drawPanel();
            return;
        }
        this.backToMiddle();
    }

    /** Back to the middle, on its setting (to the categories for a setting alone) */
    private backToMiddle(): void {
        this.place = this.alone() ? 'categories' : 'settings';
        this.drawFocus();
    }

    /** The group's list the right side shows (Setting.group; null: it shows no group) */
    private openGroup(): Rows | null {
        return this.drawn && this.drawn.group ? groupRows(this.drawn) : null;
    }

    /** Keys in the choices: Up/Down move, OK sets (one that opens a setting: that one's choices in their place,
     * Setting.opens), Left or Back return to the settings (to the categories for one alone; to its group's list for a
     * group's; to the choices they were opened from for those of a setting opened so) */
    private choicesKey(code: number): void {
        var columns = this.setting().grid || 0;
        switch (code) {
            case KEY.UP:
            case KEY.DOWN:
                this.button = columns ? gridStep(this.button, this.buttons.length, columns, code) : step(this.button, this.buttons.length, code);
                this.drawButtons();
                break;
            case KEY.RIGHT:
                if (columns) {
                    this.button = gridStep(this.button, this.buttons.length, columns, code);
                    this.drawButtons();
                }
                break;
            case KEY.OK:
                var chosen = this.setting();
                // (greyed: not to be chosen, its note says why)
                if (this.choices[this.button].off) {
                    break;
                }
                // (a choice that opens a setting: its choices in place of these, as a group's setting's)
                var opened = chosen.opens ? chosen.opens(this.choices[this.button].value) : null;
                if (opened) {
                    this.outer = { inner: this.inner, button: this.button };
                    this.inner = opened;
                    this.drawPanel();
                    this.previewOn(opened);
                    break;
                }
                chosen.choices!.choose(this.choices[this.button].value);
                if (chosen.redraw) {
                    this.drawPanel(true);
                } else {
                    this.drawButtons();
                }
                this.changed();
                break;
            case KEY.LEFT:
                // (in a grid: one tile left; from its first column out, as from a list)
                var left = columns && this.button % columns > 0 ? this.button - 1 : this.button;
                if (left !== this.button) {
                    this.button = left;
                    this.drawButtons();
                    break;
                }
                this.choicesBack();
                break;
            case KEY.BACK:
                this.choicesBack();
                break;
        }
    }

    /** Leaving the choices shown over the app: Settings whole again, the screen behind let be */
    private previewOff(): void {
        if (!this.previewing) {
            return;
        }
        this.previewing = null;
        toggleClass(this.el, 'by-settings--preview', false);
        this.onPreview(false);
    }

    /** Live chat settings over an example (over the whole screen, the rail too: out of sight while it is open, as the
     * player has none; in this screen, so hidden with it when a video starts over it) */
    private openChat(): void {
        var self = this;
        this.chat = this.chat || new ChatSettings(this.el);
        this.onCover(true);
        this.chat.open(function () { self.onCover(false); });
    }

    /** Latest problems over the whole screen, as Shortcuts */
    private openProblems(): void {
        this.log = this.log || new ProblemsPage(this.el, function () {
            var on = device();
            return 'StreamCloud ' + appVersion() + (on ? ' · ' + on : '');
        }, function () { return account().then(function (key) { return !!key; }); }, function () {
            return routeState().concat(hdrState(), keysState(), lineDown() ? ['the line is down: nothing answers'] : [],
                storageRefused() ? ['the TV\'s storage did not take a write (' + storageRefused() + '): what the app keeps may be gone at its next start'] : []);
        });
        this.log.open();
    }

    /** Shortcuts over the whole screen (in this screen, so hidden with it when a video starts over it) */
    private openKeys(): void {
        this.keys = this.keys || new ShortcutsPage(this.el, this.host, this.question);
        this.keys.open();
    }

    /** "More languages" of Subtitles or Audio language (pref): the chosen language is set; a subtitle language is added
     * to the list (an audio language is there while it is set) */
    private moreLanguages(pref: LanguagePref): void {
        var self = this;
        this.languages = this.languages || new LanguagePicker(this.el);
        var title = pref === 'captions' ? tr('Subtitles: more languages') : tr('Audio language: more languages');
        this.languages.open(title, prefs()[pref], function (code) {
            var added = prefs().captionLanguages;
            if (pref === 'captions' && ALWAYS.indexOf(code) < 0 && added.indexOf(code) < 0) {
                setPref('captionLanguages', added.concat([code]));
            }
            setPref(pref, code);
            self.drawPanel();
            self.changed();
        });
    }

    /** A custom logo's address typed (https:// to begin with): take downloads its picture in the background and
     * makes it a custom logo, the one chosen once it is in; else one line says why */
    private pictureAddress(take: (url: string) => Promise<unknown>): void {
        var self = this;
        this.typingPage().open(tr('Picture address'), 'https://', false, function (text) {
            var url = addressTyped(text);
            if (url) {
                var keys = self.pressed;
                take(url).then(function () { self.brandChosen(undefined, '', keys === self.pressed); }, function (e: Error) { self.brandChosen(e, url); });
            }
        });
    }

    /** A Branding choice that took a moment is in (e: or was refused, said in one line; url: the address typed): the
     * right side anew, with a custom logo's new tile and the tick where it is now. The focus stays where it is (on
     * the tile chosen, or wherever the viewer went meanwhile); toSet: it goes to the one now set (a custom logo just
     * added, no key pressed since). */
    private brandChosen(e?: Error, url?: string, toSet?: boolean): void {
        if (e) {
            toast(refused(e, url || ''), undefined, PROBLEM);
        }
        this.redrawn(!toSet);
    }

    /** Something chosen on a page over Settings (or that took a moment) is in: the right side drawn anew where it
     * shows (keep: as drawPanel), and the change told */
    private redrawn(keep?: boolean): void {
        if (this.shown && !this.openPage()) {
            this.drawPanel(keep);
        }
        this.changed();
    }

    /** The page to type on, made the first time it is needed */
    private typingPage(): TextPage {
        return this.typing = this.typing || new TextPage(this.el);
    }

    /** The focused choice if OK held on it removes it (a custom logo's tile), else null */
    private removable(): Choice | null {
        var choice = this.place === 'choices' && !this.openPage() ? this.choices[this.button] : null;
        return choice && choice.removable ? choice : null;
    }

    /** OK held means something on a custom logo's tile (main.ts: OK then acts on its release) */
    holds(): boolean {
        return !!this.removable();
    }

    /** OK held (main.ts): on a custom logo's tile it asks to remove that logo (true: the hold was used). Removed, the
     * app's logo and the home screen's go back to the first if they were it (ui/custom-logos.ts tells them). On a saved
     * theme: it asks to remove that theme (the look set stays as it is: Custom if it was that theme) */
    onHold(): boolean {
        var self = this;
        var choice = this.removable();
        if (choice && String(choice.value).indexOf(SAVED) === 0) {
            var id = String(choice.value);
            // (removed: the look set stays as it was, Custom now (also over a Custom kept before: the look on the screen is
            // the one to keep); Who's watching back to its first look if it showed this one)
            this.question.open({ title: tr('Remove {1}?', choice.name), subtitle: '', picture: '', yes: tr('Remove'), no: tr('Cancel') }, function () {
                var was = matchingLook() === id;
                setPref('savedLooks', savedLooks().filter(function (l) { return l.id !== id; }));
                if (was) {
                    keepCustom();
                }
                if (prefs().whoLook === id) {
                    setPref('whoLook', prefDefault('whoLook'));
                }
                self.drawPanel();
                self.changed();
            });
            return true;
        }
        var custom = choice ? customOf(String(choice.value)) : null;
        if (!choice || !custom) {
            return false;
        }
        this.question.open({ title: tr('Remove {1}?', choice.name), subtitle: '', picture: choice.picture || '', yes: tr('Remove'), no: tr('Cancel') }, function () {
            removeCustomLogo(custom!);
            self.drawPanel();
            self.changed();
        });
        return true;
    }

    /** The home screen name typed (the one set, else the app's own): taken at the tick, none: the app's own again */
    private namePage(): void {
        var self = this;
        this.typingPage().open(tr('Home screen name'), prefs().homeName || APP_NAME, true, function (name) {
            setHomeName(name);
            self.redrawn();
        });
    }

    /** A text typed on the text page (with a space key; start: what it shows to begin with, '' none) handed to taken, the
     * right side drawn anew with the focus where it was */
    private typeText(title: string, taken: (text: string) => void, start?: string): void {
        var self = this;
        this.typingPage().open(title, start || '', true, function (typed) {
            taken(typed);
            self.redrawn(true);
        });
    }

    /** The look as it is saved as a theme under the name typed (none typed: nothing), offered from then on beside the
     * built-in ones (Theme, Who's watching) */
    private saveLook(): void {
        this.typeText(tr('Theme name'), function (typed) {
            var name = oneLine(typed, THEME_NAME_MAX);
            // (saved: it is the look set now, no longer Custom, which would only repeat it; its logo and loading sign, the
            // ones shown, on top as when it is chosen: one chosen by hand after it makes it Custom. One store write)
            if (name) {
                var parts = lookParts();
                setLook(parts, { savedLooks: savedLooks().concat([{ id: SAVED + Date.now(), name: name, parts: parts }]), customLook: null });
            }
        });
    }

    /** Settings › Theme › Colours (mode 'look'), Branding › Tile colour ('tile') or Subtitle colours ('captions'): its page at the right over the app,
     * the screen behind in view as for the Theme settings (onPreview); closed: Settings as it was, the lines anew */
    private openColours(mode: ColourMode): void {
        var self = this;
        this.colours = this.colours || new ColourPage(this.el, function () {
            return self.typingPage();
        });
        this.colours.open(mode, this.overApp());
    }

    /** Settings › Theme › Icons: its page at the right over the app, as Colours */
    private openIcons(): void {
        this.icons = this.icons || new IconPage(this.el);
        this.icons.open(this.overApp());
    }

    /** Settings › Theme › Text size: its page at the right over the app, as Colours */
    private openSizes(): void {
        var self = this;
        this.sizes = this.sizes || new TextSizePage(this.el, function (on) { self.onRailOpen(on); });
        this.sizes.open(this.overApp());
    }

    /** Settings › Theme › Tile size: its page at the right over the app, as Text size (pages: the sidebar's screens, the
     * topic screens named as it names them) */
    private openTiles(pages: StartPage[]): void {
        var self = this;
        var topics = pages.filter(function (p) { return TOPICS.indexOf(p.id) >= 0; }).map(function (p) { return p.label; }).join(', ');
        this.tileSizes = this.tileSizes || new TileSizePage(this.el, function (screen) { return self.onBehind(screen); });
        this.tileSizes.open(topics, this.overApp());
    }

    /** A page of its own over the app (Colours, Icons, Text size, Tile size): Settings' own parts hidden, the screen behind in view as for the
     * Theme settings (onPreview); the returned function, at its close, puts Settings back (closed by a key: onKey draws
     * Settings anew; by Settings hiding: nothing to draw) */
    private overApp(): () => void {
        var self = this;
        toggleClass(this.el, 'by-settings--preview', true);
        toggleClass(this.el, 'by-settings--colours', true);
        this.onPreview(true);
        return function () {
            toggleClass(self.el, 'by-settings--colours', false);
            toggleClass(self.el, 'by-settings--preview', false);
            self.onPreview(false);
        };
    }

    /** Adds a category: its row on the left, its settings' list in the middle (hidden until it shows) */
    private addCategory(c: Category): Shown {
        var el = this.categoryList.appendChild(h('div', 'by-settings-item')) as HTMLElement;
        var count = el.appendChild(h('span', 'by-settings-count')) as HTMLElement;
        el.appendChild(document.createTextNode(c.title));
        var list = this.middle.appendChild(h('div', 'by-settings-list')) as HTMLElement;
        setShown(list, false);
        var shown: Shown = { el: el, count: count, list: list, rows: [], at: 0, scrolled: 0, centredAt: -1, drawnAt: -1, centring: null };
        this.categories.push(shown);
        this.fill(shown, c.settings);
        return shown;
    }

    /** Puts a category's settings in its list (a text: a small heading); its row on the left says how many it has (one
     * alone: a page's arrow, or nothing) */
    private fill(shown: Shown, settings: (Setting | string)[]): void {
        shown.centredAt = -1;
        shown.centring = null;
        rowsIn(shown, settings);
        var one = shown.rows.length === 1 ? shown.rows[0].setting : null;
        setText(shown.count, one ? (one.open ? '›' : '') : String(shown.rows.length));
    }

    /** Puts the account's History & data settings in Account & phone after phone linking, under headings, replacing the
     * previous ones (no-op for the same reply); the focus stays on its setting */
    private putHistory(got: AccountGroup | null): void {
        var self = this;
        if (got === this.history) {
            return;
        }
        var shown = this.account;
        var focused = (shown.rows[shown.at] || shown.rows[0]).setting;
        this.history = got;
        this.fill(shown, got ? this.accountOwn.concat([got.title], got.settings.map(function (a) { return self.accountSetting(a); })) :
            this.accountOwn);
        var still = shown.rows.map(function (row) { return row.setting; }).indexOf(focused);
        shown.at = still >= 0 ? still : Math.min(shown.at, shown.rows.length - 1);
        if (shown === this.showing) {
            this.drawValues();
        }
        if (!this.question.shown) {
            this.drawFocus();
        }
    }

    /** An account setting: on/off (shown at once, reverted if YouTube rejects it), or one button that asks YouTube's
     * question */
    private accountSetting(a: AccountSetting): Setting {
        var self = this;
        var ask = a.ask;
        if (ask) {
            return pick(a.title, a.summary, a.picture, function () { return [{ value: 0, name: a.title, note: '' }]; },
                function () { return -1; }, function () { self.openAsk(ask!); });
        }
        var setting = pick(a.title, a.summary, a.picture, onOff('', ''), function () { return !!a.on; }, function (value) {
            apply(a, 'on', value === true, value ? a.enable : a.disable, function () {
                if (self.drawn === setting) {
                    self.drawButtons();
                }
                self.changed();
            }, tr('YouTube did not take the change. Try again.'));
        });
        return setting;
    }

    /** Marks the focused category and setting (grey where the focus was: the keys in a column further, or the rail),
     * shows the category's settings in the middle (one alone: none, the right side wide), scrolls both lists, and
     * shows the setting on the right. The middle is hidden, not taken out (its lists stay laid out), and the right
     * side's width is its own class, not Settings': a class on Settings restyled every list, hidden ones too (up to
     * 15 ms a step on the TV) */
    private drawFocus(): void {
        var self = this;
        var shown = this.categories[this.category];
        var keys = this.focused;
        // (a list scrolls only once its focus moved, or it was filled anew, centred from where its rows were measured:
        // a step reads no layout. Read at each step, the middle's places cost a step 10-20 ms on the 2017 TV
        // (2026-12-08), more as the lists grew. Measured again, all at once, at the first step that centres after a
        // change (a choice set, a look given: a text size); a list filled anew alone. Here, before this step writes
        // anything: the layout read is the one the change left, laid out since by a frame, not one forced anew)
        var centring = this.categoriesScroll || shown.centredAt !== shown.at;
        if (centring && (this.measuredAt !== this.changes || this.measuredLook !== lookApplied())) {
            this.measure();
        } else if (shown.centredAt !== shown.at && !(shown.centring && shown.centring.view)) {
            // (a list filled anew, or not laid out when measured)
            shown.centring = this.measured(shown);
        }
        // (out of the choices, also where the right side waits for a frame)
        this.tellFocus();
        this.categories.forEach(function (c, i) {
            var on = i === self.category;
            toggleClass(c.el, 'by-settings-item--focused', on && keys && self.place === 'categories');
            toggleClass(c.el, 'by-settings-item--at', on && !(keys && self.place === 'categories'));
        });
        // (its values as it shows: a step in its list changes none)
        if (shown !== this.showing) {
            if (this.showing) {
                setShown(this.showing.list, false);
            }
            setShown(shown.list, true);
            this.showing = shown;
            this.drawValues();
        }
        var alone = this.alone();
        setShown(this.middle, !alone);
        setShown(this.middleLine, !alone);
        shown.rows.forEach(function (row, i) {
            var on = i === shown.at && self.place !== 'categories';
            toggleClass(row.el, 'by-settings-item--focused', on && keys && self.place === 'settings');
            toggleClass(row.el, 'by-settings-item--at', on && !(keys && self.place === 'settings'));
        });
        if (this.setting() === this.drawn) {
            this.drawButtons();
        } else if (this.place !== 'choices' && restMs(PANEL_REST_MS)) {
            // (a key held or tapped fast: drawn at every step, the right side held the list up, issue #69)
            this.panelSoon(restMs(PANEL_REST_MS));
        } else if (this.place === 'categories') {
            this.panelSoon();
        } else {
            this.drawPanel();
        }
        if (this.categoriesScroll) {
            this.scrolled = keepCentredIn(this.categoryList, this.categoriesCentring as Centring, this.category, this.scrolled);
        }
        if (shown.centredAt !== shown.at) {
            var c = shown.centring as Centring;
            shown.scrolled = keepCentredIn(shown.list, c, shown.at, shown.scrolled);
            shown.centredAt = c.view ? shown.at : -1;
        }
    }

    /** Measures what centring the lists needs, all in one layout (the lists the middle does not show are hidden, still
     * laid out): whether the categories scroll (taller than their column), where their rows are, and where each
     * category's settings are in its list. When Settings shows, before anything is drawn, and after a change */
    private measure(): void {
        var self = this;
        var view = this.menu.offsetHeight;
        this.categoriesScroll = this.categoryList.offsetHeight > view;
        this.categoriesCentring = measureCentring(this.categoryList, view, this.categories);
        this.categories.forEach(function (c) {
            c.centring = self.measured(c);
        });
        // (not laid out yet: measured again at the next step that centres)
        this.measuredAt = this.categoriesCentring.view ? this.changes : -1;
        this.measuredLook = lookApplied();
    }

    /** Where a category's settings are in its list */
    private measured(shown: Shown): Centring {
        return measureCentring(shown.list, this.middle.offsetHeight, shown.rows);
    }

    /** Something may be set anew: the lines say how (a group's list on the right: its lines too) */
    private changed(): void {
        this.changes++;
        this.drawValues();
        var g = this.openGroup();
        if (g) {
            this.valuesIn(g);
        }
    }

    /** The line under each of the focused category's settings: how it is set (one setting alone: not shown) */
    private drawValues(): void {
        if (this.shown && !this.alone()) {
            this.valuesIn(this.categories[this.category]);
        }
    }

    /** The line under each setting of a list: how it is set (none: its name alone, in the middle of its row); drawn
     * again only after a change */
    private valuesIn(r: Rows): void {
        if (r.drawnAt === this.changes) {
            return;
        }
        r.drawnAt = this.changes;
        if (!r.all) {
            r.rows.forEach(drawValue);
            return;
        }
        // (a group's: its window's rows, made and shown first; the others drawn as they come in)
        windowIn(r, this.place === 'group' ? r.at : 0, false);
        for (var i = r.from as number; i < (r.to as number); i++) {
            drawValue(r.rows[i]);
        }
    }

    /** Draws the right side in the next frame (ms: once that long passed with no other call), for the setting focused
     * then */
    private panelSoon(ms?: number): void {
        var self = this;
        clearTimeout(this.panelTimer);
        this.panelTimer = 0;
        if (ms) {
            this.panelTimer = setTimeout(function () { self.panelSoon(); }, ms) as unknown as number;
            return;
        }
        if (!this.panelFrame) {
            this.panelFrame = requestAnimationFrame(function () {
                self.panelFrame = 0;
                if (self.setting() !== self.drawn) {
                    self.drawPanel();
                }
            });
        }
    }

    /** Draws the right side now if it waits for a frame */
    private panelNow(): void {
        if (this.panelFrame || this.panelTimer) {
            clearTimeout(this.panelTimer);
            this.panelTimer = 0;
            cancelAnimationFrame(this.panelFrame);
            this.panelFrame = 0;
            if (this.setting() !== this.drawn) {
                this.drawPanel();
            }
        }
    }

    /** Index of the set choice's button (first if several can be set, or none is) */
    private setButton(): number {
        var c = this.setting().choices;
        return c && !c.many ? Math.max(0, this.choices.map(function (one) { return c!.isSet(one.value); }).indexOf(true)) : 0;
    }

    /** Draws the right side: picture, name, description, and choices (or steps, or code, or a group's list); the
     * stylesheet shows the parts for its kind (by-settings-body--*); narrower beside the middle (its width set with its
     * content: laid out once). keep: the focus stays on the choice it was on (else it goes to the set one). */
    private drawPanel(keep?: boolean): void {
        var self = this;
        var at = this.button;
        var s = this.drawn = this.setting();
        var picture = pictureOf(s);
        toggleClass(this.panel, 'by-settings-panel--narrow', !this.alone());
        this.body.className = 'by-settings-body' + (picture ? ' by-settings-body--picture' : '') +
            (s.code ? ' by-settings-body--code' : s.steps ? ' by-settings-body--steps' : s.info ? ' by-settings-body--info' : '') +
            (s.grid ? ' by-settings-body--grid' : '') + (s.compact ? ' by-settings-body--compact' : '');
        setSrc(this.picture, picture);
        setText(this.heading, s.label);
        setText(this.summary, s.summary);
        this.steps.innerHTML = '';
        (s.steps || []).forEach(function (one) {
            self.steps.appendChild(h('li', 'by-settings-step', one));
        });
        this.info.innerHTML = '';
        var lines = s.info ? s.info() : [];
        lines.forEach(function (line) {
            self.info.appendChild(h('div', 'by-settings-fact', line));
        });
        if (s.code) {
            this.drawCode();
            clearTimeout(this.codeTimer);
            this.codeTimer = setTimeout(function () { self.askCode(false); }, CODE_REST_MS) as unknown as number;
        }
        this.choices = s.choices ? s.choices.list() : [];
        // A group: its list in place of the buttons (built once, put in only when not there already; its lines drawn
        // again only after a change). A grid's tiles stay while its choices are the same: their pictures are not built
        // and decoded again
        var g = s.group ? groupRows(remade(s)) : null;
        var tiles = this.tilesKey(s);
        if (g ? g.list.parentNode !== this.buttonsBox : !tiles || tiles !== this.tilesOf) {
            this.tilesOf = tiles;
            this.buttonsBox.innerHTML = '';
            this.buttonsBox.className = 'by-settings-buttons' + (s.grid ? ' by-settings-buttons--grid by-settings-buttons--grid' + s.grid : '');
            this.buttons = this.choices.map(function (c) {
                var button = s.grid ? choiceTile(c) : choiceButton(c);
                self.buttonsBox.appendChild(button.el);
                return button;
            });
            if (g) {
                this.buttonsBox.appendChild(g.list);
            }
        }
        if (g) {
            this.valuesIn(g);
        }
        this.button = keep && this.place === 'choices' ? Math.min(at, this.buttons.length - 1) : this.setButton();
        this.drawButtons();
        // Lines to read beside the middle column that still do not fit under their picture: without it. Measured once
        // they are drawn, its own parts in (not the setting's before: its buttons and note were still there), and again
        // only when the lines, the view or the look change (a step onto About reads no layout)
        if (s.info && !this.alone()) {
            var key = s.label + '\n' + this.changes + ' ' + lookApplied() + '\n' + lines.join('\n');
            if (key !== this.tightFor) {
                this.tightFor = key;
                this.tight = this.body.offsetHeight > this.panel.offsetHeight;
            }
            if (this.tight) {
                this.body.className += ' by-settings-body--tight';
            }
        }
    }

    /** What a grid's tiles are drawn from ('' not a grid) */
    private tilesKey(s: Setting): string {
        return s.grid ? s.label + ' ' + this.choices.map(function (c) { return c.value + ' ' + markOf(c.picture || ''); }).join('|') : '';
    }

    /** Ticks the set choices, marks the focused one, shows its note (else the set one's; a page's always); a group's
     * list: marks the setting the focus is on while it is in the list */
    private drawButtons(): void {
        this.tellFocus();
        var s = this.setting();
        var g = this.openGroup();
        if (g) {
            // (only the rows whose focus changes: the one marked before and the one now)
            var mark = this.place === 'group' ? g.at : -1;
            windowIn(g, Math.max(0, mark), true);
            if (g.marked !== mark) {
                var had = g.rows[g.marked as number];
                if (had) {
                    toggleClass(had.el, 'by-settings-item--focused', false);
                }
                // (an empty group has no row to mark)
                if (g.rows[mark]) {
                    toggleClass(g.rows[mark].el, 'by-settings-item--focused', true);
                }
                g.marked = mark;
            }
            setText(this.note, '');
            this.scrollPanel();
            return;
        }
        var c = s.choices;
        var inChoices = this.place === 'choices';
        var noted = -1;
        for (var i = 0; i < this.buttons.length; i++) {
            var isSet = !!c && c.isSet(this.choices[i].value);
            setShown(this.buttons[i].check, isSet);
            toggleClass(this.buttons[i].el, 'by-settings-button--focused', inChoices && i === this.button);
            if (inChoices || s.open ? i === this.button : isSet && noted < 0) {
                noted = i;
            }
        }
        var choice = noted >= 0 ? this.choices[noted] : null;
        // (a tile has no name on it: said here, before its note)
        setText(this.note, !choice ? '' : s.grid ? choice.name + (choice.name && choice.note ? ': ' : '') + choice.note : sentence(choice.note));
        this.scrollPanel();
    }

    /** A setting that wants it (Setting.onFocus) told of the choice the focus is on, once it moved to another (or into
     * its choices), and null once the focus left them or Settings went; nothing for the others, nor for a draw that
     * moved nothing (a choice set) */
    private tellFocus(): void {
        var s = this.shown && this.place === 'choices' ? this.setting() : null;
        var choice = s && s.onFocus ? this.choices[this.button] : null;
        var to = choice ? s : null;
        var value = choice ? choice.value : null;
        if (to === this.toldSetting && value === this.toldValue) {
            return;
        }
        var was = this.toldSetting;
        this.toldSetting = to;
        this.toldValue = value;
        if (was && was !== to) {
            was.onFocus!(null);
        }
        if (to) {
            to.onFocus!(value);
        }
    }

    /** Settings › Theme › Loading spinner's choice the focus is on, shown over the app (null: none) */
    private previewSign(id: string | null): void {
        if (id !== null) {
            (this.signs = this.signs || new SignPreview(this.el)).focus(id);
        } else if (this.signs) {
            this.signs.hide();
        }
    }

    /** Settings › Screens › Song screen or Song background's choice the focus is on, on a sample song screen over the
     * app (null: none) */
    private previewSong(look: SongLook | null): void {
        if (look) {
            (this.songs = this.songs || new SongPreview(this.el)).focus(look);
        } else if (this.songs) {
            this.songs.hide();
        }
    }

    /** Shows the TV code, or the text shown instead */
    private drawCode(): void {
        setText(this.code, this.tvCode || this.codeSaid);
        toggleClass(this.code, 'by-settings-code--said', !this.tvCode);
    }

    /** Requests a TV code if there is none (again: also after a failure); shown until it expires */
    private askCode(again: boolean): void {
        var self = this;
        // (in the background, none: renewIfOld asks once back)
        if (!this.shown || document.hidden || !this.setting().code || this.tvCode || this.codeSaid === '…' || this.codeSaid && !again) {
            return;
        }
        this.codeSaid = '…';
        this.drawCode();
        this.link().then(function (got) {
            self.tvCode = got;
            self.codeSaid = '';
            clearTimeout(self.codeEnd);
            // On expiry, a new one is requested if it is showing
            self.codeEnd = setTimeout(function () { self.tvCode = ''; self.redrawCode(); }, CODE_MS) as unknown as number;
            self.redrawCode();
        }, function () {
            self.codeSaid = tr('YouTube gave no code. Press OK to try again.');
            self.redrawCode();
        });
    }

    /** Back in front: a link code that expired in the background is asked for again */
    renewIfOld(): void {
        this.askCode(false);
    }

    /** Redraws the code if showing (requests a new one when the old one expired) */
    private redrawCode(): void {
        if (this.setting().code) {
            this.drawCode();
            this.askCode(false);
        }
    }

    /** Closes what this screen opened (the language picker; the question, if from a setting's button: others stay) and
     * returns to the categories */
    private closeOwn(): void {
        this.pages().forEach(function (p) { p.close(); });
        if (this.place === 'choices') {
            this.question.close();
        }
        this.place = 'categories';
        this.inner = null;
        this.outer = null;
    }

    /** Shows YouTube's question; yes runs the action (and shows YouTube's reply); focus returns to the button after */
    private openAsk(ask: Ask): void {
        var self = this;
        askToClear(this.question, ask, undefined, function () { self.drawButtons(); self.changed(); });
    }

    /** When the right side is taller than the screen, scrolls it to keep the focused choice and its note in view (the
     * choice first); for a grid of tiles, and for choices shown over the app (Theme, Loading spinner: Setting.preview),
     * only the choices and their note scroll, under the setting's name and description, which stay in place (as the
     * Icons page's rows). Unscrolled, nothing has a transform and so no layer of its own */
    private scrollPanel(): void {
        // (the focused choice, or the focused setting of a group's list; none in a group's list that fits the panel, as
        // measured once it was drawn: a step in it reads no layout)
        var g = this.openGroup();
        var b = g ? (this.place === 'group' && g.fits !== g.drawnAt ? g.rows[g.at] : null) : this.place === 'choices' ? this.buttons[this.button] : null;
        var to = 0;
        // A grid, or choices over the app: only the choices scroll, the setting's top stays; any other: the whole right
        // side, as it always did
        var pinned = !!this.drawn && (!!this.drawn.grid || !!this.drawn.preview);
        var moving = pinned ? this.scroller : this.body;
        if (b) {
            // (the body sits at the panel's top; the choices start where their scrolling part does in their box)
            var top = this.choicesBox.offsetTop + this.scroller.offsetTop;
            var view = this.panel.offsetHeight - (pinned ? top : 0);
            var at = pinned ? 0 : top;
            var height = pinned ? this.scroller.offsetHeight + ROOM : this.body.offsetHeight;
            if (g && height <= view) {
                g.fits = g.drawnAt;
            }
            if (height > view) {
                var bottom = at + (this.note.textContent ? this.note.offsetTop + this.note.offsetHeight : b.el.offsetTop + b.el.offsetHeight);
                to = Math.max(0, Math.min(height - view, at + b.el.offsetTop - ROOM, bottom + ROOM - view));
            }
            // Logo: a choice cut by the box's top edge would show a sliver under the description: on to its end (the
            // edge is at the scrolled distance less where the scrolling part starts in the box)
            var edge = to - this.scroller.offsetTop;
            for (var i = 0; pinned && to && i < this.buttons.length; i++) {
                var el = this.buttons[i].el;
                if (el.offsetTop < edge && el.offsetTop + el.offsetHeight > edge) {
                    to = el.offsetTop + el.offsetHeight + this.scroller.offsetTop;
                    break;
                }
            }
        }
        if (to !== this.panelScrolled || moving !== this.panelMoving) {
            if (this.panelMoving && this.panelMoving !== moving) {
                this.panelMoving.style.webkitTransform = '';
            }
            this.panelScrolled = to;
            this.panelMoving = moving;
            if (to) {
                translate(moving, 0, -to);
            } else {
                moving.style.webkitTransform = '';
            }
        }
    }
}
