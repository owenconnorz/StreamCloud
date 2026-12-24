// The app's settings, stored on the device (core/store).
// skip: SponsorBlock categories to skip (api/sponsorblock.ts PARTS; empty: off). skipAsk: a part is offered (OK skips
// it, as MeeTube TV 1.x asked) rather than skipped at once (player/own-player.ts offer).
// quality: start height (0: Auto, HIGHEST: the most a video has); the player's quality menu sets it too.
// codec: the video codec a start prefers (api/streams.ts preferred): 'auto', 'vp9', 'av1' or 'h264'.
// sound: the audio codec videos play with where they have it (api/streams.ts audioOf): 'auto' or one of its SOUNDS.
// voiceBoost: YouTube's Voice boost copy of a video's sound where it has one (signed-in streams), before stable volume.
// volume: the level videos play at in the app's player (one of VOLUMES, %; 100: the video's own), below the TV's own
// volume: for a sound system the TV's volume does not reach (an amplifier on the optical output). The phone and the
// watch page's button change the player's level for as long as the app runs (own-player.ts takeVolume).
// speed: the speed videos start at (SPEEDS; 1 normal). speedPerChannel, speedPerVideo: a speed chosen in the player is
// kept for the video's channel, for the video (api/speeds.ts; both off: as before, for the videos after it while the
// player stays open).
// preload: prepare the focused tile's video (player/preload.ts).
// history: report watched videos to YouTube (api/stats.ts).
// captions: subtitle language turned on by default ('' none).
// captionsPerChannel: a subtitle choice in the player is the video's channel's, not every next video's
// (api/channel-captions.ts; off: as before, the choice is the default's).
// audioLanguage: the audio a start plays where a video has dubs: '' its own, else its dub in that language (a code)
// where it has one (api/streams.ts startTrack).
// country: the country YouTube is asked for (one of COUNTRIES; '' the one YouTube takes the TV's connection to be in).
// startSign: the sign while a video starts in the app's player: 'off' none, 'channel' its channel's picture filling up,
// or a spinner's id (one of ui/spinner.ts LOADING_SIGNS; once on/off: true and false read as 'channel' and 'off'); the
// account's own, as logo (a theme's shows on top of it: lookSign).
// startPicture: what shows under it until the video moves: 'tile' (its tile's picture), 'frame' (its frame where it
// starts, from the storyboard) or 'none'.
// clock: the time of day in the top right corner of the app's screens (views/rail.ts), in one of CLOCK_STYLES (ui/clock.ts),
// or 'off' (none there); the clock over a video takes the same style, the normal one where this is off (once on/off:
// false reads as 'off', anything else not a style's name as the normal one).
// clock12: the times of day in 12 hours with AM and PM ("1:05 PM": the clocks and every time of day the app writes,
// core/time.ts twelveHour), not in 24 (issue #26); off by default.
// videoClock: the time of day over a video in the app's player: 'off', 'left' or 'right' (the top corner, the default: as 1.x).
// videoClockBar: that clock only while the player's controls show, not always (a viewer's wish, issue #26); on by default.
// videoClockEnds: under that clock the time of day the video ends (a viewer's wish, issue #42); off by default.
// cleanPicture: a pause, a jump or a start shows nothing of the player's controls over the video: only Up and Down bring them
// (player/own-player.ts clean); off by default.
// controlsHide: the seconds without a key after which the player's buttons hide (player/watch-page.ts arm); 0: never.
// slides: the screens, rows and lists slide as the focus moves (issue #41); off, they are at their place at once, which
// a slow device draws in one frame (ui/theme.ts applySlides); on by default.
// longTitles: a title too long for its tile, on the tile the focus rests on (issue #31; ui/long-title.ts): 'unfold' (on
// more lines), 'scroll' (it glides to its end and back) or '' (it ends in dots); off by default.
// tileViews: a tile's view count: 'word' ("20K views"), 'number' ("20K", as YouTube's TV app) or 'hidden' (api/dislikes.ts viewsLine).
// chaptersPause: the video pauses while its chapters are picked from (Up in the app's player); off by default (it plays on).
// quickJumps: a jump in a video lands in a window of its own, as a start does (player/dash.ts narrow).
// keyboard: the keyboard Search and Settings' text boxes open with: 'app' (MeeTube's) or 'tv' (the TV's own, or Android's:
// ui/tv-field.ts; MeeTube's where the device brings none). Issue #18.
// jumpOn: Left and Right in a video jump at each press ('press', as YouTube's TV app), or move the marker until OK jumps
// there ('ok'; own-player.ts jump).
// background: the screens' colour, #rrggbb ('' YouTube's dark; a light one takes the light stylesheet: ui/theme.ts
// applyLook). The old pureBlack (on: pure black) is read as '#000000'. sidebar: the rail's colour ('' as the background);
// highlight: the focus's colour ('' YouTube's: white on a dark page, black on a light one); text: the main text's colour
// ('' automatic: YouTube's, or pure white or black where that reads too little); sidebarText: 'on', the sidebar's names and
// icons in that text too ('' the sidebar's own); inputs: the colour of the places one types in ('' YouTube's greys); buttons: the buttons' ('' as the inputs); inputsStyle, buttonsStyle: '' solid, or 'fade', 'glow', 'blend'; font: '' Roboto, else one
// of ui/theme.ts FONTS. icons: how the icons are drawn ('' filled, else one of ui/icons.ts ICON_STYLES); railIcons: the sidebar's
// ('' as the others, else one of ui/rail-icons.ts RAIL_SETS). backgroundStyle, sidebarStyle: '' solid, or a still picture made from the colour ('fade', 'glow', 'blend';
// the background also 'lines', 'dots': ui/theme.ts styleCss). colourRecent: the colours set lately in Settings › Theme › Colours, the last first (views/colour-page.ts).
// textSizes: each kind of text's size in px, by kind (Settings › Theme › Text size: ui/text-sizes.ts; one not named: the
// stylesheet's own). The old textSize 'large' is read as the sizes Large drew.
// progressBar, progressLoaded, signColour, signColour2, signColour3, playerPanels: the player's colours (Settings › Theme ›
// Colours): the bars' ('' YouTube's red, 'highlight'), their buffered part's ('' YouTube's see-through white, 'progress':
// the bars' own, see-through), the loading sign's first to third ('' its own, 'highlight'), the panels' over
// a video ('' YouTube's greys, 'background'), else #rrggbb (ui/theme.ts SAME).
// subsLayout: where Subscriptions shows its channels: 'side' (a column at the left, as YouTube's TV app), 'top' (round
// pictures in a row over the videos, as YouTube's phone app; views/subscriptions.ts), or '' (as the theme has it:
// ui/theme.ts subsLayout gives the one in force).
// subsRelevant: Subscriptions shows YouTube's own pick of the list ("Most relevant") in a row over it; false: the
// list alone (views/subscriptions.ts).
// tileSizes: the tiles' widths and how wide the focused row's grow, for all screens and per screen (Settings › Theme ›
// Tile size, a part of the look: ui/tile-sizes.ts, as a short string; '' the default: every tile 352 px, none grows).
// A focused row that grows has each Up or Down lay two whole rows anew, which halves Home's frames on the TV
// (2026-11-14: 1.04-1.17 s lost in a walk of 16 keys against 0.47-0.79 s without). Was homeBig (Home's focused row big,
// on or off): its on became Home's growing to 480 px; bigTiles (a list of screens, on test builds only) is dropped.
// logo: the account's own logo, by its id (ui/logo.ts LOGOS; 'none': no logo), chosen in Settings › Theme › Logo.
// lookLogo, lookSign: the logo and the loading sign of the look chosen in Settings › Theme › Theme, shown on top of the
// account's own and never written over them ('' the look names none: the account's own shows; ui/theme.ts setLook).
// homeIcon, homeName, homeColor: the app's logo, name and tile colour on the TV's home screen (ui/home-screen.ts; webOS).
// chatMode, chatPosition, chatHeight, chatBottom, chatSide, chatPicture, chatBox, chatSize, chatBackground, chatOpacity, chatTimes, chatAvatars, chatFade: where a
// live stream's chat shows and how it looks (player/chat-settings.ts).
// barTime: the time beside the player's bar for a video (Settings › Screens › Time in the bar, player/osd.ts timeText):
// 'length' (where it is and its length), 'remaining' (and its time still to play, with a minus), 'left' (and how long
// it plays on at its speed) or 'ends' (and the time of day it ends at that speed).
// watchButtons: the watch page's buttons that show (Settings > Screens > Player buttons, issue #58: PLAYER_BUTTONS);
// play-pause and Settings always do.
// backTwice: Back on the picture asks for a second Back before it closes the video (issue #52); off by default.
// frameRate: the screen's refresh rate follows the video's (Android; issue #56): 'tv' as the TV's own setting says
// (Android 12 on), 'on' always, 'off' never.
// bufferSize: how much Android's player loads ahead (Loading.java; issue #57): 0 small, 1 medium, 2 large, 3 extra large.
// volumeBoost: videos louder than they are (%, one of BOOSTS; 100 none), without clipping (Effects.java; issue #59).
// osdText: how solid the player's info bar's small lines are, in % white (Settings › Screens › Info bar text, player/osd.ts):
// one of OSD_TEXTS.
// homeContinue, homeNext, homeLater, homeNew: MeeTube's cards on the TV's home screen on Android (Settings › Screens ›
// The TV's home screen, api/home-cards.ts), each kind on or off: videos left partway, the next video after one that
// ended, Watch later's, new videos of the channels followed. homeRowSubs, homeRowHome, homeRowLater: MeeTube's own rows
// there (Android TV 8+: api/home-rows.ts), Subscriptions', Home's and Watch later's; tvRows: the rows the viewer made
// of a channel's or a playlist's videos (its Shortcut button).
// channelBanner: the top of a channel's page: 'video' (its cover picture, and its video there while the focus rests on
// Play mix: main.ts preloadFocused), 'cover' (the picture alone) or 'black' (a plain dark band, no picture loaded:
// views/channel.ts, api/channel.ts channelAhead).
// railOrder, railHidden: the sidebar's entries in the viewer's order and those hidden (Settings › Screens › Edit sidebar:
// views/rail.ts; empty: YouTube's TV app's order, all shown). pillOrder, pillHidden: the same for the topic pills beside
// Home's search bar (Edit sidebar's Edit top pills: views/pills-edit.ts; main.ts pillList).
// autoHide: what slides out of sight until the viewer goes to it (Settings › Screens › Auto-hide: ui/theme.ts setAutoHide,
// main.ts autoHide): 'sidebar' (the rail with its logo), 'top' (Home's and the topic screens' search bar, and the clock),
// 'channels' (Subscriptions' channels, where the box of the layout in force is ticked too); empty: nothing hides.
// autoHideLeft, autoHideTop: where the screens beside the rail start (px, one of MARGINS) while Auto-hide hides the
// sidebar, resp. the search bar and the clock (Settings › Screens › Auto-hide › Left margin, Top margin: ui/theme.ts setAutoHide).
// listLayout, listPreview, listAutoplay, listNumbers, listDetails, listButtons, listCarryOn, listKeep: a playlist's page
// (views/list-stage.ts); listNext, listDown, listSide: the playlist in the player (player/list-panel.ts).
// shortcuts: the remote's spare buttons (api/shortcuts.ts, Settings › Shortcuts: views/shortcuts.ts).
// screenOff: how the screen goes black while the sound plays on (ui/screen-off.ts).
// filterShorter, filterLonger, hideHome, hideSubs, hideSearch, hideChannel, hideLater, hideRelated, homeRows,
// hiddenRows, hiddenChannels, hiddenChannelsInSubs, keywords, keywordsIn: Settings › Filters (api/filters.ts;
// defaults: nothing hidden).
// shorts, shortsOn, shortsLast: where Shorts show (Settings › Filters › Shorts, the Shorts on/off shortcut;
// api/filters.ts; default: nowhere).
// versionCheck: whether the app asks once a day if a newer version is out, and tells it (api/update.ts).

import { KEY as BUTTON } from '../core/keys.js';
import { oldEngine } from '../core/platform.js';
import { forget, load, save } from '../core/store.js';
import { LOADING_SIGNS } from '../ui/signs.js';
import { VIDEO_FITS } from '../player/video.js';

/** A box on the screen, in layout units (1280 x 720) */
export interface ChatBox {
    x: number;
    y: number;
    w: number;
    h: number;
}

/** A playlist or a channel in the sidebar (Prefs.railPins) */
export interface RailPin {
    browseId: string;
    title: string;
}

export interface Prefs {
    skip: string[];
    skipAsk: boolean;
    theme: string;
    startPage: string;
    quality: number;
    /** The height downloads are fetched in (0: the most the video has; api/downloads.ts) */
    downloadQuality: number;
    codec: 'auto' | 'vp9' | 'av1' | 'h264';
    /** HDR where a video has it and the device plays it (api/streams.ts streamsOf); off: every video in SDR */
    hdr: boolean;
    /** YouTube's upscaled copies ("Super resolution") where a video has them; off: no higher than it was uploaded */
    upscaled: boolean;
    /** A video whose best quality comes only copy-protected plays in it (its start 4.5-7 s slower: the licence, the
     * server's hold of the first pieces); off: the quicker start, in the best quality not protected (api/streams.ts
     * fuller) */
    protectedBest: boolean;
    sound: 'auto' | 'aac' | 'opus' | 'aac51' | 'ac3' | 'eac3' | 'iamf';
    preload: boolean;
    history: boolean;
    autoplay: boolean;
    /** Seconds "Up next" counts down before autoplay (0: at once) */
    autoplayWait: number;
    stableVolume: boolean;
    voiceBoost: boolean;
    /** The Android app's equalizer: -1 off, -2 Bass boost, or one of the TV's presets (its number; android/effects.ts) */
    equalizer: number;
    /** Spatial sound: 0 off, 1 light, 2 wide */
    spatial: number;
    volumeBoost: number;
    bufferSize: number;
    frameRate: 'tv' | 'on' | 'off';
    backTwice: boolean;
    watchButtons: string[];
    /** The look Home is shown in (one of the looks' ids; '': the look the app has: ui/theme.ts homeScreen) */
    homeLook: string;
    /** Home in a video on the whole screen keeps it playing in a small window (the Android app, where the device has one) */
    pip: boolean;
    /** The mini player (main.ts showMini): from the button in the video's controls ('button'), Back too ('back'), or
     * none ('off') */
    miniPlayer: string;
    /** Home in a playing video keeps its sound on, the picture gone (the Android app: Settings › Playback › Background
     * audio, issue #27) */
    backgroundAudio: boolean;
    /** The level videos play at in the app's player, % (one of VOLUMES; Settings › Playback › Volume) */
    volume: number;
    /** The speed videos start at (one of SPEEDS; Settings › Playback › Playback speed) */
    speed: number;
    speedPerChannel: boolean;
    speedPerVideo: boolean;
    /** Preview of the focused tile: 'off', 'muted' or 'sound' */
    previews: string;
    /** The top of a channel's page, behind its name: 'video' (its cover picture, and its video there while the focus
     * rests on Play mix, as Previews says: with sound or without), 'cover' (the picture alone) or 'black' (a plain dark
     * band, and no picture loaded) */
    channelBanner: string;
    /** The sidebar's entries by id in the viewer's order, 'divider' the line between YouTube's and one's own (views/rail.ts
     * arrange: an id no longer known is left out, one missing goes to its own place); empty: the app's order */
    railOrder: string[];
    /** The sidebar's entries hidden, by id (Settings too: then in the logo's menu) */
    railHidden: string[];
    /** One's own sidebar entries (Add to sidebar, from a tile's menu; 1.x's brought over: api/oldapp.ts): a playlist's
     * or a channel's page, by its browseId ('VL…' a playlist), with its name. Their entries' ids are 'pin:' + browseId */
    railPins: RailPin[];
    /** The topic pills by id in the viewer's order, and those hidden (empty: the app's order, all shown); a topic the sidebar
     * shows is not among the pills whatever these say */
    pillOrder: string[];
    pillHidden: string[];
    /** Shorts' Auto scroll (the Short's More menu): 'on' (each Short goes on to the next at its end), 'off' (each plays
     * again), '' (YouTube's own choice for each Short) */
    shortsAuto: string;
    /** What slides out of sight until the viewer goes to it, of AUTO_HIDE ('sidebar', 'top', 'channels'; empty: nothing) */
    autoHide: string[];
    /** The screens' left margin with the sidebar hidden, and the rows' top with the search bar hidden (px, of MARGINS) */
    autoHideLeft: number;
    autoHideTop: number;
    captions: string;
    captionsPerChannel: boolean;
    /** The audio a start plays where a video has dubs: '' its own (the original), else its dub in the language of that
     * code; the original where it has none such (api/streams.ts startTrack) */
    audioLanguage: string;
    /** The country YouTube is asked for (one of COUNTRIES; '' as its TV page says) */
    country: string;
    /** Auto-generated subtitles: 'words' (word by word, as YouTube shows them), 'lines' (two lines at a time) or
     * 'sentences' (sentence by sentence, uploaded subtitles too: player/sentences.ts) */
    captionStyle: string;
    /** Subtitles' size, a percentage of the stylesheet's (one of CAPTION_SIZES; Settings › Subtitle size, the player's
     * Subtitles › Size) */
    captionSize: number;
    /** Subtitles' colours: their text's, their background's, their outline's ('' the stylesheet's own; else a colour and
     * how see-through: ui/caption-look.ts; Settings › Subtitle colours, the player's Subtitles › Colours) */
    captionText: string;
    captionBack: string;
    captionLine: string;
    /** Languages added under Settings › Subtitles › More languages (Danish and English are always listed) */
    captionLanguages: string[];
    /** The sign while a video starts in the app's player: one of ui/spinner.ts LOADING_SIGNS ('off': none) */
    startSign: string;
    startPicture: string;
    /** Fetch streams by SABR first (api/streams.ts playableStreams) */
    sabr: boolean;
    /** The Android app alone, where it has its own video layer (src/youtube/android/native.ts): videos play in
     * Android's own player on a layer under the page; off: in the web view's, as before */
    nativePlayer: boolean;
    /** Tile thumbnail size: 'standard' (320 px wide), 'sharp' (480) or 'sharpest' (640) */
    pictures: string;
    /** YouTube's most replayed graph over the player's progress bar (api/replays.ts) */
    replays: boolean;
    /** The related videos under the player's buttons (Settings › Screens › Related videos, issue #23): false, their top
     * peeking under the buttons, as in YouTube's app; true, hidden until Down, the buttons at the screen's foot */
    relatedHidden: boolean;
    /** Dislike counts from Return YouTube Dislike on the watch page (api/dislikes.ts) */
    dislikes: boolean;
    /** The time beside the player's bar for a video: one of BAR_TIMES (player/osd.ts timeText) */
    barTime: string;
    /** How solid the player's info bar's small lines are, % white: one of OSD_TEXTS (player/osd.ts) */
    osdText: number;
    /** Android: MeeTube's cards on the TV's home screen, each kind (api/home-cards.ts) */
    homeContinue: boolean;
    homeNext: boolean;
    homeLater: boolean;
    homeNew: boolean;
    /** Android TV: MeeTube's own rows on the TV's home screen (api/home-rows.ts), and the viewer's own */
    homeRowSubs: boolean;
    homeRowHome: boolean;
    homeRowLater: boolean;
    tvRows: HomeRow[];
    /** A live stream's chat beside the picture (player/chat-view.ts) */
    liveChat: boolean;
    /** 'over' the picture, or 'beside' it (at chatSide) */
    chatMode: string;
    /** Over the picture: 'right', 'left', 'bottom', 'danmaku' or 'custom' (chatBox) */
    chatPosition: string;
    /** At the right or left: 'full' (the whole height), 'tall' (between the top and the controls) or 'half' (the lower
     * half of that) */
    chatHeight: string;
    /** A strip (over the picture at the bottom, or beside it at the bottom or top): 'ticker' (running across), 'band'
     * (the last three lines) or 'one' (one at a time) */
    chatBottom: string;
    /** Beside the picture: at the 'right', 'left', 'bottom' or 'top' (a strip as along the bottom, chatBottom its style) */
    chatSide: string;
    /** Beside the picture as a one-line strip: the picture 'fit' (whole, an even border) or 'fill' (zoomed to the screen's
     * width; a band: always whole) */
    chatPicture: string;
    /** Custom: its box (null: none set yet) */
    chatBox: ChatBox | null;
    /** 'tiny', 'small', 'normal' or 'large' (its width and text together) */
    chatSize: string;
    /** Behind its messages: 'bubbles' (one each), 'panel' (one behind them all) or 'none' (outlined text) */
    chatBackground: string;
    /** How solid that background is, in % (75: as it was; 25, 50 or 90) */
    chatOpacity: number;
    /** Each message's time, and its author's picture (a picture each from YouTube) */
    chatTimes: boolean;
    chatAvatars: boolean;
    /** Messages fade out after this many seconds (0: they stay) */
    chatFade: number;
    /** Danmaku (chatPosition): how fast the messages fly ('slow', 'normal' or 'fast'), where ('half': the picture's
     * top half, 'full': the whole picture), and whether each message's author shows */
    danmakuSpeed: string;
    danmakuArea: string;
    danmakuAuthor: boolean;
    /** Danmaku: the messages' colour ('white', 'yellow', 'cyan', 'pink' or 'green'; a Super Chat keeps its own) */
    danmakuColor: string;
    /** Danmaku: a translucent dark pill behind each message, to read it over a bright picture */
    danmakuShade: boolean;
    /** A playlist's page: the video the focus is on in a frame beside the list ('stage') or filling the screen behind the
     * page ('backdrop') */
    listLayout: string;
    /** What the frame shows: the video playing with sound ('sound') or without ('muted'), its picture only ('still'), or
     * as Previews says ('previews') */
    listPreview: string;
    /** At a video's end the frame plays the next (in the playlist's order or Shuffle's); off: a preview of at most 90 s */
    listAutoplay: boolean;
    /** A number before each video: on YouTube's charts ('charts'), on every playlist ('all') or none ('off') */
    listNumbers: string;
    /** The video's title, channel, views, likes and description under the frame */
    listDetails: boolean;
    /** Its buttons: 'play' (Play all), 'shuffle', 'repeat' (a switch), 'save' (YouTube's Save to library), 'shortcut' (a
     * button of the remote for it: views/shortcuts.ts) */
    listButtons: string[];
    /** OK on one of its videos carries on from where the preview got to (else from the start) */
    listCarryOn: boolean;
    /** The preview keeps playing while the focus is on the buttons */
    listKeep: boolean;
    /** At the end of a video played from a playlist, its next: -1 off, else after Up next's count of so many seconds (0:
     * at once), whatever Autoplay says */
    listNext: number;
    /** Down in a video played from a playlist: the watch page with the playlist as its first row ('row'), the playlist as
     * a strip across the bottom first ('strip'), at the side first ('side'), or the watch page with a Playlist button
     * opening it at the side ('button') */
    listDown: string;
    /** The playlist at the side: over the picture ('over') or beside it ('beside', the picture narrower) */
    listSide: string;
    /** The clock in the corner of the app's screens: one of CLOCK_STYLES, or 'off' (views/rail.ts; main.ts tickClock) */
    clock: string;
    /** The times of day in 12 hours with AM and PM, not 24 (Settings › Screens › Time format: core/time.ts twelveHour) */
    clock12: boolean;
    /** The clock over a video in the app's player: 'off', 'left' or 'right' (player/own-player.ts) */
    videoClock: string;
    /** The clock over a video only while the player's controls show (player/video-clock.ts) */
    videoClockBar: boolean;
    /** Under that clock the time of day the video ends (player/video-clock.ts) */
    videoClockEnds: boolean;
    /** OK, Left, Right and a start show no controls over the video (player/own-player.ts clean) */
    cleanPicture: boolean;
    /** The player's buttons hide after so many seconds without a key, 0: never (player/watch-page.ts arm) */
    controlsHide: number;
    /** The screens, rows and lists slide as the focus moves (ui/theme.ts applySlides) */
    slides: boolean;
    /** A title too long for its tile, shown whole once the focus rests on it: 'unfold', 'scroll', or '' not (ui/long-title.ts) */
    longTitles: string;
    /** The view count on a tile: 'word', 'number' or 'hidden' (api/dislikes.ts viewsLine) */
    tileViews: string;
    /** The video pauses while its chapter row is open (player/own-player.ts openChapters) */
    chaptersPause: boolean;
    /** The keyboard Search and Settings' text boxes open with: 'app' (MeeTube's) or 'tv' (the device's own, where it brings
     * one: ui/tv-field.ts ownKeyboard) */
    keyboard: string;
    /** Opening Search lights the screen's edges (ui/glow.ts); a viewer found it odd, 2026-12-18 */
    searchGlow: boolean;
    /** How a song shown as its cover moves, each style so nothing sharp stands still on an OLED screen
     * (player/song-screen.ts; SONG_SCREENS): 'drift' (a few pixels each minute), 'breathe', 'zoom', 'float', 'vinyl',
     * or 'off' (still) */
    songScreen: string;
    /** What fills the screen behind a song's cover (player/song-screen.ts; SONG_BACKGROUNDS): 'blur' (a blur of the
     * cover), 'colour' (its colour), 'gradient' (its colours softly where they are) or 'black' */
    songBackground: string;
    /** A music video that is only a picture of its cover (official audio, a full album) shows as a song too, found from
     * its own frames (player/still-cover.ts) */
    songStill: boolean;
    /** The ring round a Short while it has the focus: 'fades' after a few seconds without a key (back with the next),
     * 'always', or 'never' (player/shorts.ts) */
    shortsRing: string;
    /** The Short's colours softly beside it, from its picture (player/shorts.ts glow) */
    shortsGlow: boolean;
    /** Left and Right in a video: 'press' (each press jumps, as YouTube's TV app) or 'ok' (they move the marker, with the
     * picture there; OK jumps, Back stays where the video is) */
    jumpOn: string;
    /** How far a Left or Right press jumps in a video, s (one of JUMPS; Settings › Playback › Jump length) */
    jumpSeconds: number;
    /** Jumps in a video show their picture at once (Engine.quick: what was loaded past the landing's next seconds is
     * loaded again) */
    quickJumps: boolean;
    /** The screens' colour, #rrggbb ('' YouTube's dark; ui/theme.ts background) */
    background: string;
    /** The sidebar's colour, #rrggbb ('' as the background) */
    sidebar: string;
    /** The focus's colour, #rrggbb ('' YouTube's) */
    highlight: string;
    /** The app's font: '' YouTube's Roboto, else one of ui/theme.ts FONTS ('system': the TV's own) */
    font: string;
    /** Each kind of text's size in px, by kind (ui/text-sizes.ts TEXT_KINDS; one not named: its default, the stylesheet's
     * own): Settings › Theme › Text size. Written whole, never changed in place */
    textSizes: { [kind: string]: number };
    /** The page's main text, #rrggbb ('' automatic: ui/theme.ts autoText) */
    text: string;
    /** The sidebar's names and icons take the text chosen too: 'on', or '' (the sidebar's own; Settings › Theme › Colours ›
     * Text's "Sidebar too") */
    sidebarText: string;
    /** The sidebar floats: a rounded panel clear of the screen's edges, 'on', or '' (its own: Settings › Theme › Colours ›
     * Sidebar's "Floating") */
    sidebarFloat: string;
    /** The focused card filled with a gradient: 'on', or '' (ui/theme.ts tileFillRules) */
    tileFill: string;
    /** MeeTube's look from before its floating sidebar and filled cards was given them, once (ui/theme.ts fillNewParts) */
    cardsFilled: boolean;
    /** The colour of the places one types in (the search bars, the text fields), #rrggbb ('' YouTube's greys:
     * ui/theme.ts inputRules) */
    inputs: string;
    /** The buttons' colour, #rrggbb ('' as the inputs) */
    buttons: string;
    /** How the icons are drawn: '' filled (as YouTube's TV app), or one of ui/icons.ts ICON_STYLES */
    icons: string;
    /** The sidebar's icons: '' as the others (icons), or a set of its own (ui/rail-icons.ts RAIL_SETS) */
    railIcons: string;
    /** The look as last made one's own (Settings › Theme › Theme's Custom, kept when another look is chosen: ui/theme.ts
     * keepCustom), its parts by name; null: none yet */
    customLook: { [part: string]: string } | null;
    /** The looks saved under a name (Settings › Theme › Theme's "Save as a theme…"): offered beside the built-in ones */
    savedLooks: { id: string; name: string; parts: { [part: string]: string } }[];
    /** The background's and the sidebar's style: '' solid, or one of ui/theme.ts STYLES (SIDEBAR_STYLES) */
    backgroundStyle: string;
    sidebarStyle: string;
    /** The inputs' and the buttons' style: '' solid, or one of ui/theme.ts SIDEBAR_STYLES */
    inputsStyle: string;
    buttonsStyle: string;
    /** The player's bars, #rrggbb ('' YouTube's red; 'highlight': the highlight's) */
    progressBar: string;
    /** The bars' buffered part, #rrggbb ('' YouTube's see-through white; 'progress': the bars' colour, see-through) */
    progressLoaded: string;
    /** The loading sign's first (its main), second and third colour, #rrggbb ('' the sign's own; 'highlight') */
    signColour: string;
    signColour2: string;
    signColour3: string;
    /** The panels over a video, #rrggbb ('' YouTube's greys; 'background': the background's) */
    playerPanels: string;
    /** "Who's watching?" (and the sign-in from it): in one of the looks of Settings › Theme › Theme (ui/theme.ts LOOKS,
     * by id), the same for everyone, or 'mine', this account's own (ui/theme.ts plainLook) */
    whoLook: string;
    /** Subscriptions' channels: in a column at the 'side' (YouTube's TV app's layout) or in a row at the 'top' (its phone
     * app's; views/subscriptions.ts); '': where the theme has them (ui/theme.ts subsLayout) */
    subsLayout: string;
    /** Subscriptions shows YouTube's own pick of the list ("Most relevant") in a row over it; false: the list alone
     * (views/subscriptions.ts) */
    subsRelevant: boolean;
    /** How a video fills the screen (the player's Settings › Zoom: player/video.ts VIDEO_FITS; '' fitted whole) */
    videoFit: string;
    /** The tiles' sizes, as kept (Settings › Theme › Tile size: ui/tile-sizes.ts; '' the default) */
    tileSizes: string;
    /** The account's own logo: a logo's id in ui/logo.ts LOGOS (one no longer listed: the first), the account's
     * picture, a custom one, or none (drawn where the look chosen names none: lookLogo) */
    logo: string;
    /** The logo of the look chosen in Settings › Theme › Theme, drawn on top of the account's own (ui/logo.ts
     * logoValue's; '' none: the account's own) */
    lookLogo: string;
    /** The loading sign of the look chosen, shown on top of the account's own startSign (one of ui/spinner.ts
     * LOADING_SIGNS; '' none: the account's own) */
    lookSign: string;
    /** The app's logo on the TV's home screen: a logo's id in ui/logo.ts LOGOS, or a custom one's value
     * (ui/custom-logos.ts) */
    homeIcon: string;
    /** The app's name on the TV's home screen ('': the package's own) */
    homeName: string;
    /** The colour of the app's tile on the TV's home screen, as #rrggbb ('': the package's own) */
    homeColor: string;
    /** DeArrow (api/dearrow.ts): '' off, 'classic' or 'casual' */
    dearrow: string;
    /** DeArrow's options: 'thumbnails', 'frames' (a random frame where none was chosen), 'tidy' (titles tidied) */
    dearrowOptions: string[];
    /** AiSList (api/aislist.ts): what becomes of videos of channels on its blocklist and of the viewer's own AI channels
     * (aiChannels), of channels on its warn list, and of videos YouTube labelled made with AI: '' nothing, 'mark' (an
     * AI chip on their tiles, a badge on the Short), 'hide' (gone from the screens of many channels' tiles, a Short
     * skipped; marked elsewhere) */
    aiList: string;
    aiMaybe: string;
    aiLabel: string;
    /** AiSList's settings hide in Subscriptions too (else they mark there) */
    aiInSubs: boolean;
    /** The viewer's own AI channels and the channels never hidden nor marked by AiSList's settings, by their names (a
     * tile's menu) */
    aiChannels: string[];
    aiNever: string[];
    /** The name the viewer typed for its marks' reports to AiSList ('' none: AI_NAME; api/aislist.ts reportName) */
    aiName: string;
    /** A channel the viewer marks as an AI channel is reported to AiSList's reviewers too (api/aislist.ts reportAi);
     * off: the mark is the viewer's own alone, nothing asked or sent for it */
    aiReport: boolean;
    /** The Search keyboard's languages picked lately, the one in use first (ui/keyboard-languages.ts; none: the TV's) */
    keyboardRecent: string[];
    /** The colours set lately in Settings › Theme › Colours, the last first, five at most (#rrggbb; views/colour-page.ts) */
    colourRecent: string[];
    /** The remote's spare buttons (api/shortcuts.ts) */
    shortcuts: Shortcut[];
    /** How the screen goes off: 'iris' (Film iris), 'crt' (Old TV), 'shutter', 'curtain', 'blinds', 'sweep', 'fade'
     * (Slow fade), 'random' (one of those each time) or 'none' (ui/screen-off.ts) */
    screenOff: string;
    /** A video cast from a phone while the screen is off wakes it (else it plays on in the dark: main.ts castPlay) */
    castWakes: boolean;
    /** What wakes the screen while it is off: 'any' button, or only the Screen off shortcut's 'button' (none set: any;
     * ui/screen-off.ts) */
    screenWake: string;
    /** Screen dimming (ui/dim.ts): the minutes without a button press after which the screen dims while no picture runs
     * (0: never), and how dark it goes, in percent */
    dimAfter: number;
    dimLevel: number;
    /** The version check (api/update.ts): 'notify' (once a day the app asks whether a newer version is out,
     * and tells of one), 'quiet' (it asks, and tells nothing) or 'off' (it asks nothing) */
    versionCheck: string;
    /** Videos shorter than this many seconds are hidden everywhere (0: none; api/filters.ts) */
    filterShorter: number;
    /** Videos longer than this many seconds are hidden everywhere (0: none) */
    filterLonger: number;
    /** The kinds of tiles hidden on Home, in Subscriptions, search results, channel pages, Watch later and the watch
     * page's related videos: 'live', 'upcoming', 'watched', 'mixes', 'playlists', 'members' (api/filters.ts isKind) */
    hideHome: string[];
    hideSubs: string[];
    hideSearch: string[];
    hideChannel: string[];
    hideLater: string[];
    hideRelated: string[];
    /** The kinds of Home rows hidden: 'continue', 'topics', 'channels', 'shows', 'live' (api/filters.ts isRowKind) */
    homeRows: string[];
    /** Home rows hidden by their names (a tile's menu: Hide rows named this) */
    hiddenRows: string[];
    /** Channels hidden by their names (a tile's menu: Hide videos from), on Home, in search results and related videos */
    hiddenChannels: string[];
    /** Channels hidden also in Subscriptions */
    hiddenChannelsInSubs: boolean;
    /** Keywords hiding what has them in it (any case, any part of a word) everywhere but in Watch later */
    keywords: string[];
    /** Where keywords match: 'titles', 'channels' (channel names), 'rows' (Home rows' names) */
    keywordsIn: string[];
    /** Where Shorts show: 'hidden' (nowhere), 'shown' (everywhere), 'screens' (on those of shortsOn: api/filters.ts
     * FilterScreen ids 'home', 'subs', 'search', 'channel', 'related') */
    shorts: string;
    shortsOn: string[];
    /** The choice the Shorts on/off shortcut turns them back on to: 'shown' or 'screens' */
    shortsLast: string;
}

/** A row the viewer made on the TV's home screen (api/home-rows.ts): its id (the channel's or the playlist's), its name,
 * the page of its videos */
export interface HomeRow {
    id: string;
    title: string;
    browseId: string;
}

/** A button's shortcut (api/shortcuts.ts): key (its key code), where it works ('everywhere', 'screens': not in the
 * player, 'player': only there) and what it does: an action's name, a channel's way with its id ('channel:videos:UC…')
 * or a playlist's ('playlist:shuffle:PL…'), those with what opens them (target) */
export interface Shortcut {
    key: number;
    where: string;
    action: string;
    target?: ShortcutTarget;
}

/** A channel's or a playlist's shortcut: its name; a channel's page (null: unknown) and its videos, newest first */
export interface ShortcutTarget {
    title: string;
    channel?: { browseId: string; params?: string } | null;
    videos?: { browseId: string; params?: string } | null;
}

/** A choice's value (an on/off pref's: true or false) */
export type Value = string | number | boolean;

/** A setting's choice: value, name, note ('' for none). In a grid of tiles (views/settings.ts; ui/choice-button.ts):
 * picture: the tile shows it (a logo); round: drawn as a circle (the account's);
 * tile: it shows a sign instead ('add': a plus, the tile adds a choice; 'none': a struck circle, it stands for
 * nothing); removable: OK held on it asks to remove it */
export interface Choice {
    value: Value;
    name: string;
    note: string;
    picture?: string;
    round?: boolean;
    tile?: 'add' | 'none';
    removable?: boolean;
    /** Shown but not to be chosen (greyed, OK does nothing): its note says why */
    off?: boolean;
}

/** A setting's choices (views/settings.ts, also the player's settings list): list, isSet, choose; many: several can be
 * set (OK toggles one) */
export interface Choices {
    list: () => Choice[];
    isSet: (value: Value) => boolean;
    choose: (value: Value) => void;
    many?: boolean;
}

/** How a setting is set: its set choices' names ('' none) */
export function setNames(c: Choices): string {
    return c.list().filter(function (one) { return c.isSet(one.value); }).map(function (one) { return one.name; }).join(', ');
}

/** A setting offered by name and choices (the player's settings list: Settings › Playback › Playlists in the player) */
export interface ChoiceSetting {
    label: string;
    choices: Choices;
}

/** The quality "Highest available": 8K's height, so a player picks the most the video and the device allow */
export var HIGHEST = 4320;

/** The settings of the TV, shared by everyone on it: the app's entry on the TV's home screen (one there is) and the
 * version check (the app on this TV, not a person), and the country the TV is in. Every other setting is each account's own (and the guest's): the
 * look, the player, the language, the shortcuts... (settings made by one user stay that user's: someone else who signs
 * in has their own) */
var SHARED: { [name: string]: boolean } = { homeIcon: true, homeName: true, homeColor: true, versionCheck: true, equalizer: true, spatial: true, volumeBoost: true, bufferSize: true, frameRate: true, pip: true, backgroundAudio: true, country: true };

/** The TV's store: the shared settings, and every setting from before they were each account's, until an account
 * takes them (ownerIs) */
var KEY = 'youtube.prefs';
/** An account's own settings: OWN_KEY + its key (accountOwner) */
var OWN_KEY = 'youtube.prefs.';
/** The account whose settings are in use (none yet: the TV store's), kept so a start has them at once, before
 * youtube.com's page tells who is signed in */
var OWNER_KEY = 'youtube.prefsOwner';
/** The default shortcuts: the numbers the rail's screens in its order from Home (9 Search, 0 Settings),
 * everywhere; the colours on the screens Screen off, Watch later, Continue the last video, History, in a video Screen
 * off, Subtitles, Save to Watch later, Live chat; in a video P+ / P− the next and previous video, List the playlist,
 * Guide Like; Screen remote (the other side of 0) Subscribe / unsubscribe everywhere */
var SHORTCUTS: Shortcut[] = [];
['settings', 'home', 'subscriptions', 'library', 'gaming', 'podcasts', 'music', 'movies', 'sports', 'search'].forEach(function (id, n) {
    SHORTCUTS.push({ key: BUTTON.NUM_0 + n, where: 'everywhere', action: 'section:' + id });
});
SHORTCUTS.push({ key: BUTTON.RED, where: 'everywhere', action: 'screenOff' },
    { key: BUTTON.GREEN, where: 'screens', action: 'watchLater' }, { key: BUTTON.GREEN, where: 'player', action: 'subtitles' },
    { key: BUTTON.YELLOW, where: 'screens', action: 'resume' }, { key: BUTTON.YELLOW, where: 'player', action: 'saveLater' },
    { key: BUTTON.BLUE, where: 'screens', action: 'history' }, { key: BUTTON.BLUE, where: 'player', action: 'chat' },
    { key: BUTTON.CH_UP, where: 'player', action: 'next' }, { key: BUTTON.CH_DOWN, where: 'player', action: 'previous' },
    { key: BUTTON.LIST, where: 'player', action: 'playlist' }, { key: BUTTON.GUIDE, where: 'player', action: 'like' },
    { key: BUTTON.SCREEN_REMOTE, where: 'everywhere', action: 'subscribe' });
/** The levels Settings › Playback › Volume offers (%: the player's curve cubes them, own-player.ts setVolume: 90 is
 * ~3 dB down, 70 ~9, 50 ~18) */
export var VOLUMES = [100, 90, 80, 70, 60, 50, 40, 30, 20, 10];
export var JUMPS = [5, 10, 15, 20, 30, 60];
/** How far ahead Settings › Playback › Buffer size lets every engine of the app's player load (s; 0: as far as the engine
 * does by itself, the signed-in one 20 s, the others 30). The megabytes a track may hold ahead decide before the seconds do */
export function readAhead(): number {
    return [0, 0, 60, 120][prefs().bufferSize] || 0;
}

/** The speeds videos play at (Playback speed, the player's menu: api/speeds.ts): 0.25 to 4 in 0.05 steps (issue #26),
 * made from their hundredths, so one stored comes back as it is (1.15, not 1.1500000000000001) */
export var SPEEDS: number[] = [];
for (var hundredths = 25; hundredths <= 400; hundredths += 5) {
    SPEEDS.push(hundredths / 100);
}

/** The subtitle sizes offered (Settings › Subtitle size, the player's Subtitles › Size): percentages of the stylesheet's
 * size, 20 to 150 in steps of 5, then 175 and 200 (as small as 20 %, no larger than 200) */
export var CAPTION_SIZES = (function (): number[] {
    var sizes: number[] = [];
    for (var size = 20; size <= 150; size += 5) {
        sizes.push(size);
    }
    return sizes.concat([175, 200]);
})();

/** The margins Settings › Screens › Auto-hide › Left margin and Top margin offer (px), 8 to 48 in steps of 8: 8 the least that keeps
 * a focused first tile's ring (6 px beyond its picture), Library's cards' (7) and a focused big row's name on the screen
 * (tests/youtube-autohide.test.mjs) */
export var MARGINS = [8, 16, 24, 32, 40, 48];

/** What the top of a channel's page may show (Settings › Screens › Channel banner) */
var BANNERS = ['video', 'cover', 'black'];
/** barTime's choices, the first the default */
var BAR_TIMES = ['length', 'remaining', 'left', 'ends'];
/** osdText's choices */
var OSD_TEXTS = [100, 85, 60];

/** volumeBoost's choices (%): 150 from the start (the owner's wish, 2026-12-20: louder by default) */
export var BOOSTS = [100, 150, 200, 300];
/** The watch page's buttons that can be taken away, in its order (player/watch-page.ts) */
export var PLAYER_BUTTONS = ['channel', 'description', 'subscribe', 'previous', 'next', 'volume', 'like', 'dislike', 'comments', 'save', 'chat', 'subtitles', 'mini'];

/** The name AiSList's reports go under while the viewer typed none (Settings › Add-ons › AiSList): no one's, saying
 * MeeTube sent it (AiSList's extension sends what its user types there, "Anonymous" by its anonymous setting). Written
 * here alone: api/aislist.ts reportName falls back to it, Settings shows it from there */
export var AI_NAME = 'anonymous-streamcloud-user';

var DEFAULTS: Prefs = { skip: ['sponsor', 'selfpromo', 'interaction', 'intro', 'outro', 'music_offtopic'], skipAsk: true, theme: 'youtube', startPage: 'home', quality: 0, downloadQuality: 1080, codec: 'auto', hdr: true, upscaled: true, protectedBest: false, sound: 'auto', preload: true, history: true, autoplay: true, autoplayWait: 10, stableVolume: false, voiceBoost: false, equalizer: -1, spatial: 0, volumeBoost: 150, bufferSize: 1, frameRate: 'tv', backTwice: false, watchButtons: PLAYER_BUTTONS, pip: true, miniPlayer: 'button', backgroundAudio: false, homeLook: 'meetube', volume: 100, previews: 'sound', channelBanner: 'video', railOrder: [], railHidden: [], railPins: [], pillOrder: [], pillHidden: [], shortsAuto: '', autoHide: [], autoHideLeft: 16, autoHideTop: 16, captions: '', captionsPerChannel: false, speed: 1, speedPerChannel: false, speedPerVideo: false, audioLanguage: '', country: '', captionStyle: 'words', captionSize: 100, captionText: '', captionBack: '', captionLine: '', captionLanguages: [], startSign: 'channel', startPicture: 'tile', sabr: false, nativePlayer: true, pictures: 'sharpest', replays: true, relatedHidden: false, dislikes: true, liveChat: true, chatMode: 'over', chatPosition: 'right', chatHeight: 'tall', chatBottom: 'ticker', chatSide: 'right', chatPicture: 'fit', chatBox: null, chatSize: 'normal', chatBackground: 'bubbles', chatOpacity: 75, chatTimes: false, chatAvatars: false, chatFade: 0, danmakuSpeed: 'normal', danmakuArea: '50', danmakuAuthor: true, danmakuColor: 'white', danmakuShade: true,
    listLayout: 'stage', listPreview: 'sound', listAutoplay: true, listNumbers: 'charts', listDetails: true, listButtons: ['play', 'shuffle', 'repeat', 'save', 'shortcut'],
    listCarryOn: true, listKeep: true, listNext: 0, listDown: 'row', listSide: 'over', clock: 'date', clock12: false, videoClock: 'right', videoClockBar: true, videoClockEnds: false, barTime: 'length', osdText: 100, homeContinue: true, homeNext: true, homeLater: true, homeNew: true,
    homeRowSubs: true, homeRowHome: false, homeRowLater: false, tvRows: [], cleanPicture: false, controlsHide: 5, slides: true, longTitles: '', tileViews: 'word', chaptersPause: false, keyboard: 'app', searchGlow: true, songScreen: 'drift', songBackground: 'blur', songStill: true, shortsRing: 'fades', shortsGlow: true, jumpOn: 'press', jumpSeconds: 10, quickJumps: true, background: '#000000', sidebar: '#000000', highlight: '', text: '', sidebarText: '', sidebarFloat: 'on', tileFill: 'on', cardsFilled: false, inputs: '#1a1a1a', buttons: '#262626', icons: '', railIcons: '', customLook: null, savedLooks: [], font: '', textSizes: {}, backgroundStyle: 'tint', sidebarStyle: '', inputsStyle: '', buttonsStyle: '',
    progressBar: '', progressLoaded: '', signColour: '', signColour2: '', signColour3: '', playerPanels: '', whoLook: 'dark', subsLayout: '', tileSizes: '', subsRelevant: true, videoFit: '', logo: 'default', lookLogo: '', lookSign: '', homeIcon: 'default', homeName: '', homeColor: '', dearrow: '', aiList: '', aiMaybe: '', aiLabel: '', aiInSubs: false, aiChannels: [], aiNever: [], aiName: '', aiReport: false,
    dearrowOptions: ['thumbnails', 'frames', 'tidy'], keyboardRecent: [], colourRecent: [], shortcuts: SHORTCUTS,
    screenOff: 'iris', castWakes: false, screenWake: 'any', dimAfter: 1, dimLevel: 70, versionCheck: 'notify',
    filterShorter: 0, filterLonger: 0, hideHome: [], hideSubs: [], hideSearch: [], hideChannel: [], hideLater: [], hideRelated: [], homeRows: [], hiddenRows: [],
    hiddenChannels: [], hiddenChannelsInSubs: false, keywords: [], keywordsIn: ['titles', 'channels', 'rows'], shorts: 'shown', shortsOn: [], shortsLast: 'shown' };

/** Read once (they are read on every key) and updated by setPref. Only changed settings are stored, so a new
 * default still applies to the rest: the TV's (shared) and the account's own, or the TV store's whole while no account
 * has taken them */
var kept: Prefs | null = null;
/** Settings › Screens › Auto-hide's choices, in its order (ui/theme.ts setAutoHide) */
export var AUTO_HIDE = ['sidebar', 'top', 'channels'];
/** Settings › Screens › Clock's styles, in its order (ui/clock.ts draws them; 'off', past them, is none) */
export var CLOCK_STYLES = ['date', 'normal', 'dial', 'flip', 'segment', 'pixel', 'day'];
/** The song screen's styles (Settings › Screens › Song screen: player/song-screen.ts) */
export var SONG_SCREENS = ['drift', 'breathe', 'zoom', 'float', 'vinyl', 'off'];
/** What can fill the screen behind a song's cover (Settings › Screens › Song background: player/song-screen.ts) */
export var SONG_BACKGROUNDS = ['blur', 'colour', 'gradient', 'black'];

/** The countries YouTube takes (gl), as its site's own list has them (2026-12-23); any other it refuses with HTTP 400 for
 * every request (KG, UZ and ZZ tried). Their names in the app's language: api/languages.ts countries */
export var COUNTRIES =
    '|DZ:Algeria|AR:Argentina|AM:Armenia|AU:Australia|AT:Austria|AZ:Azerbaijan|BH:Bahrain|BD:Bangladesh|BY:Belarus' +
    '|BE:Belgium|BO:Bolivia|BA:Bosnia and Herzegovina|BR:Brazil|BG:Bulgaria|KH:Cambodia|CA:Canada|CL:Chile' +
    '|CO:Colombia|CR:Costa Rica|HR:Croatia|CY:Cyprus|CZ:Czechia|DK:Denmark|DO:Dominican Republic|EC:Ecuador|EG:Egypt' +
    '|SV:El Salvador|EE:Estonia|FI:Finland|FR:France|GE:Georgia|DE:Germany|GH:Ghana|GR:Greece|GT:Guatemala' +
    '|HN:Honduras|HK:Hong Kong|HU:Hungary|IS:Iceland|IN:India|ID:Indonesia|IQ:Iraq|IE:Ireland|IL:Israel|IT:Italy' +
    '|JM:Jamaica|JP:Japan|JO:Jordan|KZ:Kazakhstan|KE:Kenya|KW:Kuwait|LA:Laos|LV:Latvia|LB:Lebanon|LY:Libya' +
    '|LI:Liechtenstein|LT:Lithuania|LU:Luxembourg|MY:Malaysia|MT:Malta|MX:Mexico|MD:Moldova|ME:Montenegro|MA:Morocco' +
    '|NP:Nepal|NL:Netherlands|NZ:New Zealand|NI:Nicaragua|NG:Nigeria|MK:North Macedonia|NO:Norway|OM:Oman|PK:Pakistan' +
    '|PA:Panama|PG:Papua New Guinea|PY:Paraguay|PE:Peru|PH:Philippines|PL:Poland|PT:Portugal|PR:Puerto Rico|QA:Qatar' +
    '|RO:Romania|RU:Russia|SA:Saudi Arabia|SN:Senegal|RS:Serbia|SG:Singapore|SK:Slovakia|SI:Slovenia|ZA:South Africa' +
    '|KR:South Korea|ES:Spain|LK:Sri Lanka|SE:Sweden|CH:Switzerland|TW:Taiwan|TZ:Tanzania|TH:Thailand|TN:Tunisia' +
    '|TR:Turkey|UG:Uganda|UA:Ukraine|AE:United Arab Emirates|GB:United Kingdom|US:United States|UY:Uruguay' +
    '|VE:Venezuela|VN:Vietnam|YE:Yemen|ZW:Zimbabwe';

var stored: { [name: string]: unknown } = {};
var device: { [name: string]: unknown } = {};
var own: { [name: string]: unknown } | null = null;
var owner = '';

export function prefs(): Prefs {
    if (kept) {
        return kept;
    }
    device = load<{ [name: string]: unknown }>(KEY) || {};
    owner = load<string>(OWNER_KEY) || '';
    own = owner ? load<{ [name: string]: unknown }>(OWN_KEY + owner) || {} : null;
    // (one of OWN_KEYS made an account's own after an account took the settings: the account in use takes it too)
    if (owner) {
        takeOwn(owner);
    }
    stored = {};
    var name: string;
    for (name in device) {
        if (!own || SHARED[name]) {
            stored[name] = device[name];
        }
    }
    for (name in own || {}) {
        if (!SHARED[name]) {
            stored[name] = own![name];
        }
    }
    // Migrate the old on/off SponsorBlock setting
    if (stored.sponsorBlock === false && !stored.skip) {
        stored.skip = [];
    }
    delete stored.sponsorBlock;
    // The choice of player is gone: the app's own plays all (YouTube's films, and what nothing else plays)
    delete stored.player;
    // Migrate DeArrow's list of parts to its mode and options
    if (stored.dearrow instanceof Array) {
        var parts = stored.dearrow as string[];
        stored.dearrow = parts.length ? 'classic' : '';
        if (parts.length) {
            stored.dearrowOptions = DEFAULTS.dearrowOptions.filter(function (o) { return o === 'tidy' || parts.indexOf(o) >= 0; });
        }
    }
    // The fallback to YouTube's player is gone: only offered, for what only it plays (player/own-player.ts giveUp)
    delete stored.fallbackPlayer;
    // Pure black on is now the black background
    if (stored.pureBlack === true && !stored.background) {
        stored.background = '#000000';
    }
    delete stored.pureBlack;
    // The version check's setting is one of four: anything else stored (a plain on or off) gives way to the default
    if (stored.versionCheck !== 'auto' && stored.versionCheck !== 'notify' && stored.versionCheck !== 'quiet' && stored.versionCheck !== 'off') {
        delete stored.versionCheck;
    }
    // The loading sign is one of several now: on was the channel's picture filling up, off none; anything else that is
    // not a sign's id (one taken out, a typo) gives way to the default: the account's own the channel's picture, a
    // look's none on top (the account's own shows)
    if (typeof stored.startSign === 'boolean') {
        stored.startSign = stored.startSign ? 'channel' : 'off';
    }
    if (LOADING_SIGNS.indexOf(stored.startSign as string) < 0) {
        delete stored.startSign;
    }
    if (LOADING_SIGNS.indexOf(stored.lookSign as string) < 0) {
        delete stored.lookSign;
    }
    // The clock is in one of several styles now (it was on or off): off stays off, anything else that is not a style's
    // name (on, one taken out) gives way to the default, the normal one
    if (stored.clock === false) {
        stored.clock = 'off';
    }
    if (stored.clock !== 'off' && CLOCK_STYLES.indexOf(stored.clock as string) < 0) {
        delete stored.clock;
    }
    // A channel's banner is one choice of three now: its video switched off was its picture alone, its cover picture
    // switched off a plain band
    if (BANNERS.indexOf(stored.channelBanner as string) < 0) {
        stored.channelBanner = stored.channelCover === false ? 'black' : stored.channelVideo === false ? 'cover' : undefined;
    }
    delete stored.channelVideo;
    delete stored.channelCover;
    if (stored.tvRows !== undefined && !(stored.tvRows instanceof Array && (stored.tvRows as HomeRow[]).every(function (r) {
        return !!r && typeof r.id === 'string' && typeof r.title === 'string' && typeof r.browseId === 'string';
    }))) {
        delete stored.tvRows;
    }
    ['homeContinue', 'homeNext', 'homeLater', 'homeNew', 'homeRowSubs', 'homeRowHome', 'homeRowLater', 'slides'].forEach(function (name) {
        if (typeof stored[name] !== 'boolean') {
            delete stored[name];
        }
    });
    // The clock over a video was off, and always there once turned on: one turned on then stays so
    if (stored.videoClock !== undefined && stored.videoClockBar === undefined) {
        stored.videoClockBar = false;
    }
    if (BAR_TIMES.indexOf(stored.barTime as string) < 0) {
        delete stored.barTime;
    }
    if (OSD_TEXTS.indexOf(stored.osdText as number) < 0) {
        delete stored.osdText;
    }
    // (a subtitle size not offered: the stylesheet's own; a volume not offered: the video's own; a speed: normal)
    if (CAPTION_SIZES.indexOf(stored.captionSize as number) < 0) {
        delete stored.captionSize;
    }
    // (the subtitles' colours chosen by name, before each part had a colour of its own: the same look)
    if (stored.captionColour !== undefined) {
        var named = ({ yellow: '#ffeb3b', cyan: '#4dd0e1', green: '#76ff03' } as { [name: string]: string })[stored.captionColour as string];
        if (named && !stored.captionText) {
            stored.captionText = named + ' 0';
        }
        delete stored.captionColour;
    }
    if (stored.captionBack === 'light' || stored.captionBack === 'none') {
        stored.captionBack = stored.captionBack === 'light' ? '#000000 65' : '#000000 100';
        stored.captionLine = '#000000 0';
    }
    // (a country YouTube does not have: it would refuse every request)
    if (!/^[A-Z]{2}$/.test(stored.country as string) || COUNTRIES.indexOf('|' + stored.country + ':') < 0) {
        delete stored.country;
    }
    if (JUMPS.indexOf(stored.jumpSeconds as number) < 0) {
        delete stored.jumpSeconds;
    }
    if (VOLUMES.indexOf(stored.volume as number) < 0) {
        delete stored.volume;
    }
    if (SPEEDS.indexOf(stored.speed as number) < 0) {
        delete stored.speed;
    }
    if (BOOSTS.indexOf(stored.volumeBoost as number) < 0) {
        delete stored.volumeBoost;
    }
    if ([0, 1, 2, 3].indexOf(stored.bufferSize as number) < 0) {
        delete stored.bufferSize;
    }
    if (['tv', 'on', 'off'].indexOf(stored.frameRate as string) < 0) {
        delete stored.frameRate;
    }
    // The watch page's buttons were kept as playerButtons while Previous and Next always showed: both stay in a list from then
    if (stored.watchButtons === undefined && stored.playerButtons instanceof Array) {
        stored.watchButtons = stored.playerButtons.concat(['previous', 'next']);
    }
    delete stored.playerButtons;
    if (!(stored.watchButtons instanceof Array)) {
        delete stored.watchButtons;
    }
    // (a margin not offered: the default)
    if (MARGINS.indexOf(stored.autoHideLeft as number) < 0) {
        delete stored.autoHideLeft;
    }
    if (MARGINS.indexOf(stored.autoHideTop as number) < 0) {
        delete stored.autoHideTop;
    }
    // Text size was Standard or Large: Large is the sizes it drew (the tiles' titles 29 px, the lines under them 19 px:
    // their chips, a Short's title, a channel's and a playlist page's lines in step), where none are set since
    if (stored.textSize === 'large' && !stored.textSizes) {
        stored.textSizes = { titles: 29, details: 19 };
    }
    delete stored.textSize;
    if (!stored.textSizes || typeof stored.textSizes !== 'object' || stored.textSizes instanceof Array) {
        delete stored.textSizes;
    }
    // Home's bigger focused row, on or off: on is Home's focused row growing to YouTube's 480 px, its text as the other
    // rows' as it was (ui/tile-sizes.ts), where no sizes are set since. The screens' list of test builds (bigTiles) is dropped
    if (stored.homeBig === true && stored.tileSizes === undefined) {
        stored.tileSizes = 'h352g480b';
    }
    delete stored.homeBig;
    // (Song screen moves, on or off, before the song screen had its styles: off stays off, on is Drift; anything else
    // that is not a style's name, one taken out (Coming up) or a typo, gives way to the default, Drift; the same for
    // the background)
    if (stored.songShift === false && stored.songScreen === undefined) {
        stored.songScreen = 'off';
    }
    delete stored.songShift;
    if (SONG_SCREENS.indexOf(stored.songScreen as string) < 0) {
        delete stored.songScreen;
    }
    if (SONG_BACKGROUNDS.indexOf(stored.songBackground as string) < 0) {
        delete stored.songBackground;
    }
    delete stored.bigTiles;
    if (VIDEO_FITS.indexOf(stored.videoFit as string) < 0) {
        delete stored.videoFit;
    }
    if (typeof stored.tileSizes !== 'string') {
        delete stored.tileSizes;
    }
    var read: { [name: string]: unknown } = {};
    for (name in DEFAULTS) {
        // The stored value, else the default (e.g. a setting added since). EMPTY_KEPT's '' is a choice of its own
        // (Home look's As the app; a look's part it leaves as its own), not the default: read as the default, Home
        // came back as MeeTube's at every start (#30), and a Theme chosen came back half MeeTube, its tick gone
        var value = stored[name];
        read[name] = value !== undefined && value !== null && (value !== '' || EMPTY_KEPT[name]) ? value : defaultOf(name);
    }
    kept = read as unknown as Prefs;
    return kept;
}

/** The settings whose '' is kept as stored (prefs): Home look, and the look's parts whose default is MeeTube's own
 * (ui/theme.ts setLook writes '' for each part a look does not name) */
var EMPTY_KEPT: { [name: string]: boolean } = { homeLook: true, background: true, sidebar: true, inputs: true, buttons: true,
    backgroundStyle: true, sidebarFloat: true, tileFill: true };

/** Read again from storage on the next prefs() (after a test restores the stored settings, so stale values are not
 * written back by the next setPref) */
export function reloadPrefs(): void {
    kept = null;
}

/** A setting's default (a copy of a list) */
export function prefDefault<K extends keyof Prefs>(name: K): Prefs[K] {
    var value = defaultOf(name);
    return (value instanceof Array ? value.slice() : value) as Prefs[K];
}

/** Defaults of their own on webOS TV 1.x-2.x's old engine (TVs of 2014-2015): no tile previews and no video readied
 * for the focused tile, each a video decoded while the viewer browses, which on a 2014 LG made the keys lag and the
 * screen freeze (issue #20); a playlist's page previewing as Previews say (so not at all by default: its own default,
 * with sound, played there still, which the reporter had to change by hand); each account may still turn them on */
var OLD_ENGINE: { [name: string]: unknown } = { previews: 'off', preload: false, listPreview: 'previews' };

function defaultOf(name: string): any {
    return oldEngine() && name in OLD_ENGINE ? OLD_ENGINE[name] : (DEFAULTS as unknown as { [name: string]: unknown })[name];
}

export function setPref<K extends keyof Prefs>(name: K, value: Prefs[K]): void {
    var changes: { [name: string]: unknown } = {};
    changes[name as string] = value;
    setPrefs(changes as Partial<Prefs>);
}

/** Several settings at once, each store written once (Settings › Theme's look: four of them) */
export function setPrefs(changes: Partial<Prefs>): void {
    var all = prefs() as unknown as { [name: string]: unknown };
    if (changes.videoClock !== undefined && changes.videoClockBar === undefined) {
        // (when it shows is kept with it: without, it is read as the clock of before: prefs)
        changes.videoClockBar = prefs().videoClockBar;
    }
    var mine = false;
    var tv = false;
    for (var name in changes) {
        var value = (changes as { [name: string]: unknown })[name];
        all[name] = stored[name] = value;
        if (own && !SHARED[name]) {
            own[name] = value;
            mine = true;
        } else {
            device[name] = value;
            tv = true;
        }
    }
    if (mine) {
        save(OWN_KEY + owner, own);
    }
    if (tv) {
        save(KEY, device);
    }
}

/** Whether an account is in use (not a guest, nor before any): what is its own is kept apart from the TV's */
export function accountInUse(): boolean {
    prefs();
    return !!owner && owner !== 'guest';
}

/** The account whose settings are in use, by its key ('' before any has taken them, 'guest' a guest) */
export function ownerNow(): string {
    prefs();
    return owner;
}

/** A store key of the account whose settings are in use (base itself while none has taken them): what else is each
 * account's own (api/suggest.ts recent searches) */
export function ownKey(base: string): string {
    prefs();
    return owner ? base + '.' + owner : base;
}

/** The account signed in now (account: its key, '' a guest) takes the settings in use: the first one to come (this
 * version's first start) takes the TV store's, which become its own (nothing changes then); another account's own
 * come in place of those in use (one never seen: the defaults, in the language in use). language: the app's language
 * now. Returns null where nothing changed, else what the new account's settings need: its language (the caller
 * restarts the app where it differs) */
export function ownerIs(account: string, language: string): { language: string } | null {
    var key = account || 'guest';
    prefs();
    if (owner === key) {
        return null;
    }
    if (!owner) {
        // The settings from before become this account's own, as its recent searches; the TV store keeps the shared.
        // Each step only once the one before it is kept: a full storage leaves them as they were, taken at a later
        // start (a copy kept from a try before is added to, not lost)
        var mine = load<{ [name: string]: unknown }>(OWN_KEY + key) || {};
        mine.language = language;
        var name: string;
        for (name in device) {
            if (!SHARED[name]) {
                mine[name] = device[name];
            }
        }
        if (!save(OWN_KEY + key, mine) || !save(OWNER_KEY, key)) {
            return null;
        }
        for (name in mine) {
            delete device[name];
        }
        save(KEY, device);
        takeOwn(key);
        kept = null;
        return null;
    }
    // The one leaving keeps its language; the one coming has its own (or, never seen, the one in use)
    if (own) {
        own.language = language;
        save(OWN_KEY + owner, own);
    }
    var theirs = load<{ [name: string]: unknown }>(OWN_KEY + key) || {};
    save(OWNER_KEY, key);
    kept = null;
    return { language: typeof theirs.language === 'string' && theirs.language ? theirs.language as string : language };
}

/** What else each account has of its own besides its settings, kept under ownKey: its recent searches
 * (api/suggest.ts), the video it closed last (main.ts playLast), the channels it looked at (api/looked.ts), its
 * subtitles per channel (api/channel-captions.ts), the streams it is reminded of (api/reminders.ts). The
 * first account takes the TV's from before (ownerIs). tests/youtube-own-tripwire checks that every key the app stores
 * is here or reviewed as the TV's */
export var OWN_KEYS = ['youtube.recentSearches', 'youtube.lastVideo', 'youtube.looked', 'youtube.channelCaptions', 'youtube.reminders',
    'youtube.channelSpeeds', 'youtube.videoSpeeds', 'youtube.homeCards'];

/** The TV's OWN_KEYS from before become account's own (where it has none of its own yet) */
function takeOwn(account: string): void {
    OWN_KEYS.forEach(function (base) {
        var value = load<unknown>(base);
        if (value !== null) {
            // (kept until the account's copy is: a full storage leaves it for a later start)
            if (load<unknown>(base + '.' + account) !== null || save(base + '.' + account, value)) {
                forget(base);
            }
        }
    });
}

/** The settings that are the TV's (SHARED), for tests/youtube-own-tripwire */
export function sharedSettings(): string[] {
    return Object.keys(SHARED).sort();
}
