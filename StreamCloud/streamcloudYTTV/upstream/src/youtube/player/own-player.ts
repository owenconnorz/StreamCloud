// The own player (Settings: Player): plays a video full screen in the app's
// own <video> through Media Source (dash.ts), from guest streams
// (api/streams.ts) or, when YouTube requires the account, via SABR
// (sabr-engine.ts); a video YouTube sends the account copy-protected alone
// through the TV's own key system (drm-engine.ts, keys.ts). It starts far sooner than YouTube's TV app and answers
// keys at once. Playback is reported to History (api/stats.ts). Down opens
// the watch page (watch-page.ts): quality, subtitles, audio track, repeat,
// autoplay, stats, speed (webOS: the media's timeline rescaled, pace.ts;
// elsewhere the element's rate, checked once to really change the pace, else
// not offered there; a live stream plays at 1x). A video that does not play
// tries its other codecs, then the other way
// of getting its streams (as a guest or by SABR), and then gives up: it
// stops with the reason, and OK tries again (giveUp). One stopped by the
// TV's line is kept and started anew where it was until it plays, as is one
// YouTube's servers fail for a while (ladder.ts). Nothing goes to YouTube's
// player by itself: a video only it may play (paid, members-only,
// protected) is offered to the viewer (onOfferYouTube). A casting phone (cast.ts)
// drives it through its public methods and onChange. Shorts play in it on the
// Shorts screen (shorts.ts, playShorts): upright in their box, the screen
// taking the keys, each Short a start as any video's.

import { afterFrame, Box, fitImg, h, layoutBox, LAYOUT_HEIGHT, LAYOUT_WIDTH, setPicture, setShown, toggleClass } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { freshPress, KEY, KEYS_GAP } from '../core/keys.js';
import { dragsPointer, onPointerMove, takesPointer, Taken as Clicked } from '../core/pointer.js';
import { noteZap } from '../core/perf.js';
import { android, oldEngine, placesLate, preferFrameRate } from '../core/platform.js';
import { load, save } from '../core/store.js';
import { minuteOf } from '../core/time.js';
import { VideoClock } from './video-clock.js';
import { endOf, PlayerOsd, timeText } from './osd.js';
import { SubtitleView } from './subtitles.js';
import { cannotPlayText, PROBLEM, skipEdge, toast, toastOff } from '../ui/toast.js';
import { onScreen, screenIsOff, screenOff } from '../ui/screen-off.js';
import { knownAvatar } from '../api/avatars.js';
import { liveNow } from '../api/channel.js';
import { anotherKeySystem, keySystemFailed, keySystemOf } from '../api/key-system.js';
import { dearrowOn, dearrowPicture, dearrowTitle, dearrowWait } from '../api/dearrow.js';
import { DOT, Ended, Page, PlaylistInfo, thumbnail, thumbnailFallback, Video } from '../api/feed.js';
import { LeftAt } from '../api/home-cards.js';
import { BOOSTS, CAPTION_SIZES, ChoiceSetting, HIGHEST, Prefs, prefs, readAhead, setNames, setPref } from '../api/prefs.js';
import { captionsFor, channelCaptions, chooseCaptions } from '../api/channel-captions.js';
import { ownSubtitles } from '../api/languages.js';
import { chooseSpeed, keepsSpeeds, keptAs, keptSpeed, nearestSpeed, nextQuarter, readKeptSpeeds, speedName, SPEEDS, storeSpeeds } from '../api/speeds.js';
import { keyName, PLAYER, shortcutAt, wakeKey } from '../api/shortcuts.js';
import { forgetScript, holdScript, keepsScript } from '../api/player-script.js';
import { restartPage } from '../api/youtube.js';
import { Replays, replays } from '../api/replays.js';
import { Segment, segmentAt, segmentName, segments, skippedText } from '../api/sponsorblock.js';
import { WatchReport } from '../api/stats.js';
import { saidBy, saidOfVideo, botRefused, refusal, onlyYouTubePlays, protectedOnly, startedAhead, askAnew, Drm, Asking, audioOf, AudioTrack, copyIn, boostFor, signedInFirst, soundFailed, SOUNDS, someoneSignedIn, soundSignedIn, soundName, soundOf, stereoSound, stableFor, linesFor, linesOf, reachOf, readAs, Caption, captionIn, captionList, codecName, hdrOf, learnMethod, forgetGuestStreams, forgetOtherStreams, forgetStreams, Format, guestCut, guestCutAt, guestCutPassed, guestCutSeen, GUEST_LIVE_PLAYED_S, guestLivePlayed, guestLiveSeen, liveByAccount, kindOf, noneCanPlay, NoStreams, patient, pickFormat, playableStreams, preferred, hdrFailed, av1Told, onAv1Try, keeps, reread, reasonInLanguage, Sabr, sabrStreams, shortList, shortOf, streamsNow, startTrack, Storyboard, storyboardFrame, streamsBy, Streams, streamsFailure, stuckFor, switchedToSabr, unanswered, Upcoming, RATE_SURE, triedOut, shortsCodec } from '../api/streams.js';
import { answerAnew, setLineDown } from '../api/youtube.js';
import { watchLaterAdd, watchLaterRemove } from '../api/menu.js';
import { channelPicture, run, watchIn, watchInfo, WatchInfo } from '../api/watch.js';
import { FillLoader, GLIDE_EASE } from '../ui/fill-loader.js';
import { icon, setIcon } from '../ui/icons.js';
import { PanelLine, SidePanel } from '../ui/side-panel.js';
import { logo, logoRound } from '../ui/logo.js';
import { isSpinner, Spinner } from '../ui/spinner.js';
import { lookPart } from '../ui/theme.js';
import { ColourPage } from '../views/colour-page.js';
import { copied, startPicture } from '../views/tiles.js';
import { CAPTION_STYLES, Captions, loadCaptions, restyledFrom, restyles, translationsRefused } from './captions.js';
import { DashEngine, dropAhead, prefetchHeads } from './dash.js';
import { DrmEngine, leaveEarly, prefetchDrm } from './drm-engine.js';
import { applyEffects, effectsWork, enterPip, EQ_BASS_BOOST, EQ_OFF, equalizerPresets, pipWorks } from '../android/effects.js';
import { END_SKIP_S, SKIP_CHAIN_S, BEHIND_MB, bufferedEnd, Engine, Handover, handoverFormat, lengthOf, LivePlays, LOSS_MAX_S, nativeHook, sameFormat, QUALITY_SWITCH_S, SWITCH_MIN_S } from './engine.js';
import { licence } from './keys.js';
import { LiveEngine, liveShare, LiveSpan, liveTime } from './live-engine.js';
import { leaveFor, leavesNow, leaveSoon, letGoLeft, OFF_START_S, pauseVideo, pictureKind, playVideo, releasePipeline, replacesPipeline, seeksNext, unleave } from './pipeline.js';
import { note, ranges } from './play-log.js';
import { problem, quiet, rawOf } from '../core/problems.js';
import { BarMarks, chapterJump } from './bar-marks.js';
import { ChatSettings } from './chat-settings.js';
import { ChatView } from './chat-view.js';
import { ChapterRow } from './chapter-row.js';
import { noPresses, pressAim, pressWait } from './jump-keys.js';
import { Cause, cause, HANDOVER_AHEAD_S, handsOverInPlace, HOLD_AHEAD_S, HOLD_TOLD_MS, JUST_LOST_MS, liveStep, refusedPastPoint, Line, lineAt, lineStep, lineText, nextStep, noted, noTries, OVER_ASKS, renewal, RENEW_AGAIN_MS, retryWait, took, unsure, YOUTUBE_GIVE_UP_MS } from './ladder.js';
import { awaitLine, lastAnswered, lastLost, lineAnswered, lineDown, onLineBack, probe, probed } from './networks.js';
import { Freezes, Stalls } from './stalls.js';
import { AutoQuality } from './auto-quality.js';
import { ListPanel } from './list-panel.js';
import { ListQueue } from './list-queue.js';
import { ReplayGraph } from './replay-graph.js';
import { frameLight } from '../ui/picture-light.js';
import { paintFrame, SeekPreview } from './seek-preview.js';
import { dropFirstAhead, SabrEngine } from './sabr-engine.js';
import { dropRoom, keepRoom, roomMb, smallTv, tryRoom } from './room.js';
import { base64, base64Bytes } from '../api/sabr.js';
import { bufferedOf, durationOf, fittingPace, pace, pacedVideos, paceFits, rateOf, rescales, seekVideo, setPace, strained, timeOf, toContent } from './pace.js';
import { ShortsView, shortsBox } from './shorts.js';
import { shownTime } from './sound.js';
import { EvenTime } from './clock.js';
import { SongScreen } from './song-screen.js';
import { liveAskIn, liveNear, LiveWait } from './live-wait.js';
import { CountedVideo, noteFlat, StatsBox } from './stats-box.js';
import { RateTrial, rateStep } from './rate-trial.js';
import { stillCover } from './still-cover.js';
import { UpNext } from './up-next.js';
import { fitAs, fitIn, Rect, VIDEO_FITS } from './video.js';
import { noticeChip, setNotice, SoundNow, WatchPage } from './watch-page.js';

/** How long a prepared start (startOf) waits for SponsorBlock's segments, and a start once its streams are in (they
 * are asked at once together, so they are usually in by then) */
var SEGMENTS_WAIT_MS = 1000;
/** YouTube failing a video this long on a line that answers (ms; its tries anew 3, 5 and 10 s apart): the run's own
 * state for YouTube is made anew (runAnew), at most once in ANEW_AGAIN_MS */
var ANEW_MS = 20000;
var ANEW_AGAIN_MS = 10 * 60 * 1000;
var anewAt = 0;
var START_SEGMENTS_MS = 300;
/** aim's wait for a jump that waits for OK (Jump on OK: okWait) */
var ON_OK = -2;
/** The Sound panel's audio codec is taken once the choice has rested this long */
var SOUND_REST_MS = 600;
/** What a video's signed-in streams have for its sound, where the answer does not come, is not asked again for
 * NO_OFFER_MS (noOfferUntil) */
var NO_OFFER_MS = 120000;
var noOfferUntil = 0;
/** What fullerLater's ask ends with where nobody is signed in: nothing asked, nothing failed */
var NOBODY = {};
/** A jump's frame and marker stay until the picture moves there, at most this long (ms) */
var LAND_MAX_MS = 5000;
/** A start takes over a preview of its video only this near the start's resume point, if it has one (s) */
var PEEK_NEAR_S = 3;
/** How much longer the focus rests on a tile that starts in HDR before a kept pipeline of another kind is let go for
 * it (clearWay; ms): with the rest before its video is readied (main.ts READY_REST_MS) and its streams' answer, about
 * what a preview of another codec waits (preview.ts OTHER_KIND_MS) */
var WAY_MS = 1100;
/** A video loaded ahead (ready) buffers this much until it is taken (s): what the TV decodes before its first picture
 * (~3 s), not the AHEAD a playing video keeps */
var READY_AHEAD_S = 4;
/** The picture over a starting video (its poster, a start's frame, a preview's tile picture) fades out once the time has
 * moved this far past where it began to play (s; its first frame stands still a moment, which would flash between the
 * two; under the 0.15 the 2017 TV's clock often steps by first, its next step 0.2 s later), over COVER_FADE_MS */
var COVER_MOVE_S = 0.14;
var COVER_FADE_MS = 300;
/** After a video of another shape the picture stays at least this long from when the video shows (ms): the TV shows
 * a new video in the shape of the one it held before (a 16:9 one narrow between black bars after a 4:3 one) until it
 * has read the new one's, up to ~0.3 s after it shows (the fade begins ~0.35 s after it otherwise) */
var COVER_SHAPE_MS = 600;
/** After a preview taken over, what a start asks for as its picture moves waits this long (ms) on a TV told late of the
 * video's new place (core/platform.ts placesLate): the page's thread is left to the browser, which has the TV make the
 * picture full only when it is free. Asked at once the small picture stood on black for up to 2.1 s after OK (the 2017
 * LG, 2026-12-22), with this 0.39 s, as in 0.1.378 */
var BESIDE_MS = 500;
/** The page under the video (its buttons, the related videos' tiles) is made this long after the picture moves (ms), or as
 * it opens. A viewer hopping from video to video never has it made, nor thrown away in the next start: this TV's runtime
 * collects all garbage every 5 s while a video plays, and the tiles let go made that pause 0.35-0.6 s long (2026-12-22) */
var PAGE_MS = 5000;
/** The account's streams for a handover ahead of a refusal are asked for this long after the picture moves (ms): their
 * request is encrypted on the page, ~150 ms of its thread. With the start's other questions (beside) where the refusal
 * lies less than HANDOVER_ASK_S seconds ahead: the guest's engine is there within a few seconds */
var HANDOVER_ASK_MS = 1000;
var HANDOVER_ASK_S = 20;
/** Two shapes (width by height) are the same within this share */
var SAME_SHAPE = 0.02;
/** The seek frames at the playhead are fetched this long after the picture moves (ms: after the start's own
 * downloads), so a first jump shows its frame at once */
var FRAMES_AHEAD_MS = 4000;
/** A start is looked at every START_LOOK_MS until its picture moves; one not playing START_GIVE_UP_MS after OK is
 * told why (the line, YouTube: it waits on) or takes the ladder's next step (watchStart). Media for a first picture
 * has come once START_CAME_S of it are buffered (this TV wants about 5 s from where it starts), or all of the start's
 * window (its length segment by segment: 5.12 s seen). Streams that got no answer are asked for again NO_STREAMS_CHECK_MS later (api/streams.ts patient asks
 * meanwhile), until they come or the viewer leaves */
var START_GIVE_UP_MS = 15000;
var START_LOOK_MS = 5000;
var START_CAME_S = 6;
/** A start standing with its media in more pieces than this is the pipeline's fault (holes the TV waits at), not the
 * downloads': the ladder's next step, never "YouTube is not answering" */
var START_HOLES = 3;
var NO_STREAMS_CHECK_MS = 5000;
/** The picture having moved this long, a failure's tries anew are counted from none again (ladder.ts retryWait), as
 * is the time YouTube has been failing it */
var STEADY_MS = 60000;
/** A decoder failure ('media') with more than this many megabytes in the video's buffer is tried again by the same way
 * and format where it was, under half of them (room.ts): a small TV's buffer or decoder memory, not the format (a
 * format the decoder cannot take fails at its start, with a first piece or a segment in; this much is what the
 * engines keep behind alone: BEHIND_MB). Played on ROOM_PAST_S (played, not jumped over), that room holds for the
 * rest of the run (room.ts keepRoom), never kept; failed again under it, the ladder as ever */
var ROOM_MEDIA_MB = BEHIND_MB;
var ROOM_PAST_S = 30;
/** Fresh pipelines at most for a stream told to end too soon (shutAnew), until the picture has played on STEADY_MS */
var SHUTS = 3;
/** On webOS 1-2 the player about to give up for the decoder ('media') starts the video once more by itself this long
 * after letting its pipeline go (againSoon), as the viewer's OK does after the stop (issue #19: OK usually cured it, a
 * start 0.24 s after the failure did not). What a press takes at the least; not measured on such a TV */
var OLD_RESTART_MS = 2000;
/** As QUALITY_SWITCH_S (engine.ts), for a preview taken over full screen (adopt): nearer, its buffer being short (less
 * to play at the preview's quality, which plays on until the switch comes) */
var TAKEOVER_SWITCH_S = 8;
/** Quality on Auto stepping down with less buffered than this (s) takes the lower quality where what is loaded ends
 * (the switch at its usual place waits for the engine's SWITCH_MIN_S of the old one: slow where the connection is;
 * a start anew there blanks the screen) */
var AUTO_SWITCH_S = SWITCH_MIN_S + 1;
/** A video the viewer closed (Back, its channel page) is kept this long to resume as it was */
var LEFT_MS = 60000;
/** An audio track switch takes effect this far ahead (s; the audio decoder holds less than the video decoder) */
var AUDIO_SWITCH_S = 2;
/** A handover in place that takes the place of a start anew (a sound only the account's streams have, asked for on a
 * guest's video: resound; the account's fuller list: fullerLater) whose engine is busy (a start's or a seek's window,
 * a switch of format being placed, a video all in its buffer): tried again at this many of the stall watch's looks
 * (each STALL_CHECK_MS while the picture plays: a pause uses none up), then the video starts anew by those streams,
 * as it did before handovers */
var HANDOVER_BUSY_LOOKS = 2;
/** A decoder failure blames the sound only this close to its start (ms): before the start's picture has moved this long,
 * or since a change of the sound in place (a sound the decoder does not take fails with its first segment, at a start
 * before or as the picture moves, after a switch AUDIO_SWITCH_S later). On the TV (2026-12-06) a failure of the
 * picture 25 s into a video with Dolby made the sound the first cure and took Dolby from the rest of the run */
var SOUND_BLAME_MS = 5000;
/** A start plays from the keyframe before its place, up to a video segment's length before it (5.12 s seen), unless its
 * engine lands it past a part itself (Engine.past): a part to skip that ends less than this before the place has
 * its tail in that lead-in (s; leadIn) */
var LEAD_S = 6;
/** A part is skipped by its timer from this little before its start on (s: a timer is not exact to the ms, nor the
 * element's time between the TV's own reports) */
var SKIP_NEAR_S = 0.05;
/** armSubtitle: a timer for the subtitles' next change nearer than this (ms of the clock; the time updates come every
 * 250 ms), one set anew only when its time moves by this much, and how many times a timer that came early sets itself
 * again before the next time update */
var SUBTITLE_AHEAD_MS = 350;
var SUBTITLE_NEAR_MS = 15;
var SUBTITLE_TRIES = 4;
/** subtitleTime: the time the subtitles last went by, an even one, is not gone back from by less than this (s: the
 * element's lies up to ~0.3 s behind on the TV; a sentence just shown would give way to the one before) */
var SUBTITLE_BACK_S = 0.5;
/** The TV's pipeline may stop at a video's very end without ending it (seen where the picture track ends a little
 * before the sound): the time standing this near the end this long ends it here */
var END_STUCK_S = 0.5;
var END_STUCK_MS = 1500;
/** webOS 1-2: a failure or a freeze this near the stream's end (s), the engine's every segment in, ends the video there
 * (endsEarly; issue #19: two videos of 5:00 stopped 1.3 and 1.8 s before it, all of them loaded) */
var END_EARLY_S = 2.5;
/** How often the info bar's loaded stretch is redrawn while paused (ms; playing: on each timeupdate), until it stood
 * this many times in a row */
var LOADED_MS = 1000;
var LOADED_STILL = 3;
/** How often a moving video is checked for a picture that stands while it should play (Stalls); one frozen with this
 * much buffered ahead (s) is nudged on NUDGE_S (Freezes) */
var STALL_CHECK_MS = 1000;
/** A picture whose buffer ran dry and stands this long (ms) has the line asked about (lookAtLine): the viewer is told
 * of a dropped connection then (the probe's wait on: ~3.5 s after the stall), not once a request from before the drop
 * times out (a live one waits up to 30 s); a slow line answers the probe and nothing is told */
var LINE_LOOK_MS = 500;
/** A dry picture is looked at again this often (ms) while the line answers; standing dry this long (ms) on a line that
 * answers, its requests are stuck and it starts anew (lookAtLine) */
var LINE_LOOK_AGAIN_MS = 2000;
var DRY_STUCK_MS = 6000;
/** A try anew while the line is down waits at least this long (ms; later): the line's return brings it at once, this is
 * for a line the probe gets wrong */
var LINE_DOWN_WAIT_MS = 30000;
/** The chapter row stays open while it had a key within this long (ms): the info bar looks every 5 s from the last key,
 * so it closes 10 s after it (at once on OK, Back, Up or Down) */
var CHAPTERS_IDLE_MS = 9000;
/** Android only: a start that took over the video loaded ahead hidden (ready at OK) is looked at this long after OK;
 * with its media in but fewer than AHEAD_FRAMES new frames decoded it starts anew (an NVIDIA Shield TV 2017 on
 * Android 11 showed its first frame only, 2026-11-15); after AHEAD_STRIKES such starts this device loads nothing
 * ahead hidden any more (hiddenAheadOk) */
var AHEAD_CHECK_MS = 2000;
var AHEAD_FRAMES = 5;
var AHEAD_STRIKES = 2;
/** Where the stuck starts of a video prepared hidden are counted (this device) */
var NO_HIDDEN_KEY = 'youtube.noHiddenAhead';
/** Whether this device takes a video prepared hidden, told once per run (null: not asked yet; hiddenAheadOk) */
var hiddenAhead: boolean | null = null;
var FROZEN_AHEAD_S = 1;
var NUDGE_S = 0.1;
/** The next video is preloaded this long before the end (s) */
var NEXT_AHEAD_S = 30;
/** Where it plays at once at the end (no Up next wait), its start's first answer is fetched this long before the end
 * (s): the video playing is loaded to its end by then (SABR reads 20 s ahead), and the answer is taken about that long
 * after it came, well inside the time it is kept (sabr-engine.ts AHEAD_KEEP_MS) */
var FIRST_AHEAD_S = 10;
/** Previous this far into a video restarts it instead */
var RESTART_AFTER_S = 5;
/** How many videos Previous can go back through, the last BEFORE_DETAILS with their details kept */
var BEFORE_MAX = 20;
var BEFORE_DETAILS = 3;
/** The loading sign fills in one slide, begun as it shows: while a video starts the TV's browser draws next to no
 * frame of the page (2-5 before the video plays, then none for up to a second), so steps given as the start goes are
 * not seen; a slide given whole is drawn without the page. It slides towards GLIDE_FILL over GLIDE_SPAN times what
 * starts of its kind took lately (START_MS, to the video playing: half the last one, half those before; guest, SABR,
 * live, and a video loaded ahead), eased (ui/fill-loader.ts GLIDE_EASE) so that it is about 90 % full when the video is
 * due, nearly full SHOWN_MS later, as its picture comes (the fill-up given then is often not drawn either), and creeps
 * on if the start takes longer */
var GLIDE_FILL = 0.985;
var GLIDE_SPAN = 1.7;
var GLIDE_MIN_MS = 300;
var START_MS: { [kind: string]: number } = { guest: 1300, sabr: 5000, live: 2500, ahead: 600, drm: 3000 };
var START_MOST_MS = 15000;
/** The kind the last start was (a start's is known once its streams are) */
var startKind = 'guest';
/** The TV shows a start's first picture SHOWN_MS after the video plays (measured by its count of frames shown: 0.35-0.4 s
 * after 'playing', 24 and 60 fps alike): the sign fills up over FILL_MS from there and goes as the picture comes. A
 * video that played hidden shows at once: FILL_NOW_MS */
var FILL_MS = 300;
var SHOWN_MS = 370;
var FILL_NOW_MS = 200;
function keysLine(chapters: boolean): string {
    var parts = [tr('OK pause'), prefs().jumpOn === 'ok' ? tr('Left / Right choose a place (twice: chapter), OK jumps there') :
        tr('Left / Right jump {1} s (twice: chapter)', prefs().jumpSeconds)];
    if (chapters) {
        parts.push(tr('Up chapters'));
    }
    parts.push(tr('Down the description, related videos, subtitles and more'));
    return parts.join(KEYS_GAP);
}
/** How often a preview's fading sound steps down (ms) */
var FADE_STEP_MS = 100;
// Playback speeds: api/speeds.ts SPEEDS (0.25 to 4 in 0.05 steps, issue #26). Where the element's own rate works
// (Android's web view) a new speed is checked to really play (checkSpeed), and whether the device plays other speeds is
// kept; on webOS, whose Media Source ignores the rate, the media's timeline is rescaled instead (pace.ts)
/** Speed pressed faster or slower again within this (ms): a held key's repeat (the remote repeats every ~120 ms),
 * whose start anew waits until its repeats stop SPEED_REST_MS (each would start the video anew on webOS) */
var SPEED_GAP_MS = 350;
var SPEED_REST_MS = 400;
/** A speed chosen in the player is kept (Speed per video, per channel: api/speeds.ts) and stored this long after its key
 * (ms): past the video's start anew at its pace on webOS (a start takes 1.2-2.5 s on the 2017 TV, 2026-12-09), so the
 * write of up to 300 videos is not in its frames; at once as its video stops playing (keepNow) */
var SPEED_STORE_MS = 3000;
/** A shortcut's jump back or forward (s) */
var SHORTCUT_JUMP_S = 30;
/** A speed chosen is measured from SPEED_SETTLE_MS after it was set, over SPEED_CHECK_MS (checkSpeed): Android's own
 * player takes a moment to take a new speed (on the emulator, 2026-12-07: 1.25x ran at 1.12 its first second, 1.24 after;
 * 0.75x at 0.88, then 0.75) */
var SPEED_SETTLE_MS = 1000;
var SPEED_CHECK_MS = 2000;
/** Where the device's word on speeds is kept: true (plays them), NORMAL_ONLY (measured twice at normal: checkSpeed);
 * anything else (none, or false: an older build's word from one short measure, which said so of devices that play them:
 * issue #22) not known, measured again */
var SPEED_KEY = 'youtube.speed';
var NORMAL_ONLY = 'normal only';
/** A speed check not measurable (paused, live, ...) is tried this many times, every SPEED_SETTLE_MS */
var SPEED_TRIES = 40;
/** A speed measured (checkSpeed) only this far from normal at the least, 1.2 and 0.8 on (between two steps: 1.2 - 1 is
 * 0.19999999999999996): one nearer (1.05, 0.95) is told from normal by no more than a measure's own error, and a device
 * that plays it would be said to play only at normal speed for good (issue #22); the next speed chosen farther is */
var SPEED_CHECK_LEAST = 0.175;
/** Back twice to leave: the second Back within this long of the first (ms), the note on the screen meanwhile */
var BACK_TWICE_MS = 2500;
/** YouTube's answer that a live stream which played is no longer live (offline, unplayable, its reply without the
 * stream live), as it may say it while a stream reconnects (the TV, 2026-12-17: a news stream taken for ended at the
 * first such answer and left for the next video, live at its head 2 min after; which answer came was not kept):
 * taken as its end once said this long (ms) with no answer "live" between and no steady play since (liveStep), or with
 * the asks used up. The live stream's own "over" ends it at once */
var OVER_DOUBT_MS = 30000;
/** How long the volume shows after the phone changes it */
var VOLUME_SHOWN_MS = 1500;
/** How long a start waits for DeArrow's title of a video no tile asked it for (ms) */
var DEARROW_START_MS = 5000;
/** The keys line while the chapter row is open */
var KEYS_LINE_ROW = [tr('Left / Right chapter'), tr('OK play from there'), tr('Up, Down or Back close')].join(KEYS_GAP);

/** A video handed to the player while it plays (nothing reloaded): its streams, the format playing, the target format
 * (switched to in place), the audio and the engine */
interface Taken {
    id: string;
    streams: Streams;
    video: Format;
    target: Format;
    audio: AudioTrack;
    /** The sound a handover kept for it (OwnPlayer.soundKept): a video closed and opened again plays on in it */
    sound?: string;
    engine: Engine;
    /** A preview's: its video's loaded ahead (ready), standing where its start would be before it shows */
    ahead?: boolean;
    /** A preview's: the picture alone (peekStart), so no start plays on in it (peekTaken) */
    silent?: boolean;
}

/** A video loaded paused in the <video>: Up next's (next), the one the viewer closed (left) or a rested tile's (ahead);
 * where it was asked to start or was left (at, s: a start elsewhere does not take it, primedFor), and where its engine
 * was loaded from (from: past a part to skip at its start, startOf; -1: it stands where it was left, its picture shown
 * there before) */
interface Primed extends Taken {
    kind: 'next' | 'left' | 'ahead';
    at: number;
    from: number;
    /** (left) Settings' sound as it was left (primedSound) */
    setting?: string;
}

/** What a handover in place came to (own-player.ts handOverTo): done; the engine not free just now (a switch of format,
 * a seek: tried again, handOverPrepared); not possible (no format to go on with: the switch as ever) */
type Handed = 'handed' | 'busy' | 'unfit';

/** A handover in place to be made (handOverPrepared), its engine not free when the account's streams came, or one ahead
 * of the guest's refusal, which waits for a segment's end (wait: not now; handOverSoon): the engine it is for, those
 * streams, its words, and the switch as ever should it not be made (fallback; none for one ahead: the guest's play on
 * then) */
interface Prepared {
    engine: Engine;
    streams: Streams;
    why: string;
    wait?: () => boolean;
    fallback?: () => void;
    /** handOverTo's soundNow: a sound the viewer asked for (resound); another sound chosen gives it up */
    soundNow?: boolean;
    /** handOverTo's more: it stands for a start anew made for more than the guest's streams have (resound,
     * fullerLater), and the looks it is still tried at with the engine busy before its fallback (HANDOVER_BUSY_LOOKS) */
    more?: boolean;
    looks?: number;
    /** What follows the handover once it is made (the fuller list's higher format: fullerLater) */
    then?: () => void;
}

interface Want {
    id: string;
    title: string;
    channel: string;
    /** Where to start (s) */
    t: number;
    /** Its tile's own picture (its start picture: startPicture), else its thumbnail */
    picture?: string;
    /** Its preview was taken over, its picture not told as moving yet (BESIDE_MS) */
    peeked?: boolean;
    /** Played in place of an ended live stream (if it has ended too, it is not followed again) */
    standIn?: boolean;
    /** Watch page details once fetched (not fetched again when returning to the video) */
    info?: WatchInfo | null;
    /** Choices to restore (e.g. back from the background): format, audio track, subtitles (by name: set as its start
     * chose them or the viewer did since, setCaption; '' Off; none: as Settings say, its start had not chosen yet),
     * repeat */
    itag?: number;
    audioId?: string;
    caption?: string;
    /** A subtitles' language a phone chose while the streams were away (a start's still to come, a halt's, a give-up's):
     * taken as they come, over the subtitles chosen before and Settings' (captionFor); a choice made since (setCaption)
     * ends it */
    captionLanguage?: string;
    loop?: boolean;
    /** The format (its itag) the viewer chose in the player's settings: the account's fuller list does not replace it
     * (fullerLater) */
    picked?: number;
    /** YouTube's paid promotion notice was shown (only on the first start) */
    paidShown?: boolean;
    /** Its AI label was shown or its time had passed (once, as the paid notice) */
    aiShown?: boolean;
    /** Its speed was set while it plays: by its start (startingSpeed: once, not again for its streams renewed) or before
     * its streams came (a phone's, a key's: setSpeed); ends as it stops playing (reset: Previous back to it, or its
     * return from the background, starts it at its speed anew) */
    sped?: boolean;
    /** A Short, played on the Shorts screen, which says all about it: no loading sign, no bar at its start, no details
     * asked, no Sound panel's ask, no storyboard frame, no picture (nothing over it before its own first frame) */
    shorts?: boolean;
    /** Its picture stands still, as its frames were read (player/still-cover.ts, checkStill; none: not read): given to
     * this video's streams that come anew (showMusic) */
    still?: boolean;
}

/** How a preview looks: square (no rounded corners: a channel's banner, a playlist's backdrop), stage (a playlist's
 * frame: its corners rounded in the page's colour, not the focus ring's), under (under the page, not over it: a
 * channel's banner, a playlist's backdrop; what the page draws there shows on the video, and the page leaves the
 * place clear meanwhile: app.css by-player--under) */
export interface PeekLook {
    square?: boolean;
    stage?: boolean;
    under?: boolean;
    /** The mini player (Settings › Mini player): the closed video playing on in a corner while one browses; a tile's
     * preview leaves it alone (peekStop spare), the page cut around it whole (android/native.ts cut) */
    mini?: boolean;
    /** Called once, as the preview's video is displayed (it plays; its picture's copy over it until it moves): what
     * the page showed in its place may give way then, not before (shows) */
    began?: () => void;
}

/** The format of videos that is itag's, as last changed at lmt: the same one in a list fetched anew (its URLs fresh) */
function sameIn(videos: Format[], itag: number, lmt: string): Format | null {
    for (var i = 0; i < videos.length; i++) {
        if (videos[i].itag === itag && videos[i].lmt === lmt) {
            return videos[i];
        }
    }
    return null;
}

// The streams' timed asks again hold while the line is down (api/streams.ts patient)
setLineDown(lineDown);

/** The ladder's steps (player/ladder.ts nextStep) in words, for the Error log: what the player does about a failure */
var STEPS: { [step: string]: string } = {
    renewInPlace: 'new addresses taken into the player as it runs',
    keys: 'the next key system the TV grants (its streams asked anew)',
    codec: 'another codec of the same streams',
    renew: 'its streams asked anew, on from where it was',
    'switch': 'the other way to its streams',
    retry: 'started anew after a wait'
};

export class OwnPlayer {
    shown = false;
    onShown: (shown: boolean) => void = function () { return undefined; };
    /** Closed (Back, the end) */
    onClosed: () => void = function () { return undefined; };
    /** The Mini player button: main.ts closes the video into the mini player */
    onMini: () => void = function () { return undefined; };
    /** A video watched (one reported to History; not a Short) left in any way (closed, another played, the app sent to
     * the background): where it stopped, its length (s) and the video that would follow it (the TV's home screen's
     * cards on Android: api/home-cards.ts). Null: none asked for */
    onLeftAt: ((left: LeftAt) => void) | null = null;
    /** A preview stopped (its time up, the focus gone on, a start taking it over) */
    onPeekStopped: () => void = function () { return undefined; };
    /** A video's picture started moving: its id and its channel's name */
    onStarted: (id: string, channel: string) => void = function () { return undefined; };
    /** A video reported to History stopped (closed or replaced): progress (0-1) and position (s) */
    onWatched: (id: string, progress: number, t: number) => void = function () { return undefined; };
    /** A video only YouTube's player may play (paid, members-only, protected) was closed: the viewer is offered it there,
     * from t (s), with YouTube's reason ('' none) */
    onOfferYouTube: (id: string, t: number, reason: string) => void = function () { return undefined; };
    /** Open a page over the app (the channel's) after closing the player */
    onPage: (page: Page) => void = function () { return undefined; };
    /** Open a section (the watch page's Search and Home) after closing the player */
    onSection: (id: string) => void = function () { return undefined; };
    /** The comments of video id opened (null: closed), to offer them to a phone (cast.ts) */
    onComments: (id: string | null) => void = function () { return undefined; };
    /** The video that may play next, to preload: NEXT_AHEAD_S before the end (kept: not cancelled by keys), or when
     * the watch page's focus rests on it; first: its start's first answer as well (FIRST_AHEAD_S before an end that
     * plays it at once) */
    onAhead: (video: Video, kept: boolean, first?: boolean) => void = function () { return undefined; };
    /** A page the watch page's focus rests on (channel, related playlist), to preload */
    onPageAhead: (page: Page) => void = function () { return undefined; };
    /** Playback state changed (another video, play, pause, waiting, seek, end, duration, closed) */
    onChange: () => void = function () { return undefined; };
    /** Videos queued with a start (a mix, a phone's list: cast.ts); Next, Previous and the end use them first */
    queue: ListQueue | null = null;
    /** The Shorts screen is being left by the viewer (sidebar: by Left, the sidebar to have the focus), before it closes */
    onShortsLeft: (sidebar: boolean) => void = function () { return undefined; };
    /** A Short picked here (a related one on the watch page), with the Shorts it is one of: main.ts opens the Shorts
     * screen at it as for a tile's */
    onShort: (video: Video, shorts: Video[]) => void = function () { return undefined; };
    private el: HTMLElement;
    private video: HTMLVideoElement;
    /** A video's thumbnail over the video until it moves: the ended one's while Up next's video loads hidden, a
     * start's (Settings › Start picture), a preview's tile picture (showPoster, peekStart) */
    private poster: HTMLImageElement;
    /** A song's screen over its picture (song-screen.ts, showMusic) */
    private song: SongScreen;
    /** The words of a live stream's waiting screen (waitLive), and the stream waited for (null: none): what YouTube said
     * of it, when the waiting began, and its streams asked for again now */
    private liveWait: LiveWait;
    private upcoming: { up: Upcoming; since: number; ask: () => void } | null = null;
    /** A start's frame where it starts, from the storyboard (Settings › Start picture) */
    private frame: HTMLElement;
    /** A preview's page is told once its video is displayed (PeekLook began; shows) */
    private peekBegan: (() => void) | null = null;
    /** The poster or the frame fading out over the video, and the timer that waits for that (uncoverOnMove); the
     * start (gen) a frame's sheet is still wanted for (-1: none), and that sheet */
    private coverOut = false;
    private coverTimer = 0;
    /** The shape (width by height) of the video the element held as the one now in it (shapeFor) first began to load
     * (0: none): the TV shows a new video in that shape for its first moments (COVER_SHAPE_MS). Noted where a video's
     * load begins (loads) */
    private shapeWas = 0;
    private shapeFor = '';
    /** A start past a skipped part (an intro) plays from the keyframe before its end as every start does, but hidden and
     * muted up to that end (s; 0: none), so none of it is seen or heard; whether it was muted before, and the timer
     * that watches for the end while it plays (hideWatch: none before it plays, nor while it is paused) */
    private hideUntil = 0;
    private hideMuted = false;
    /** Where the start's engine was loaded from (s): playFormat's place, or that of a video taken over as it was
     * loaded paused (Primed.from); -1: none to look at as the segments come (none loaded yet, the closed one kept
     * going on where it stands, a preview shown already) */
    private loadedFrom = -1;
    private hideTimer = 0;
    private frameFor = -1;
    private sheet = new Image();
    private osd: PlayerOsd;
    private watchPage: WatchPage | null = null;
    private watchAt: Node;
    private upNext: UpNext;
    /** SponsorBlock segments on the info bar's progress bar */
    private osdMarks: BarMarks;
    /** What is loaded ahead on the info bar's progress bar, a lighter stretch past the played part (as YouTube's player
     * and the watch page have it), and its scale as last written */
    private osdLoaded: HTMLElement;
    private osdLoadedAt = '';
    /** Redraws the loaded stretch while paused with the info bar up (keepLoaded) */
    private loadedTimer = 0;
    /** The seek preview over the info bar (the watch page has its own) */
    private osdSeek: SeekPreview;
    /** The chapters to pick from over the info bar's time line (Up), and whether opening it paused the video (it plays
     * again when the row closes without a pick) */
    private chapterRow: ChapterRow;
    /** When the chapter row last had a key (or opened) */
    private chapterKeyAt = 0;
    private chapterPaused = false;
    /** YouTube's most replayed graph over the info bar's progress bar, and the video's (null: none) */
    private osdReplays: ReplayGraph;
    private replays: Replays | null = null;
    /** YouTube's "Includes paid promotion" chip, top left for the first seconds (Streams.paid), and its AI label beside it
     * (WatchInfo.ai) */
    private paidChip: HTMLElement;
    private paidTimer = 0;
    private aiChip: HTMLElement;
    private aiTimer = 0;
    private stats: StatsBox;
    /** The loading sign filling up: the channel's picture (round), and the logo (Your logo: its own shape, as the app's
     * screens' sign; made the first time it shows); filling: the one this start shows */
    private loader: FillLoader;
    private logoLoader: FillLoader | null = null;
    private filling: FillLoader;
    /** The loading sign when it is one that turns (Settings › Theme › Loading spinner), in the channel picture's place */
    private spinner: Spinner;
    private subtitleBox: HTMLElement;
    private subtitleView: SubtitleView;
    /** A live stream's chat beside the picture */
    private chat: ChatView;
    /** The playlist the video plays from, as a strip or at the side (Down: Settings › Playlist in the player) */
    private listPanel: ListPanel;
    /** The video and what covers it until it moves: placed beside the live chat or the playlist at the side */
    private pictures: HTMLElement[];
    /** The player's own of Settings › Playback's Playlists in the player (views/settings.ts, set by main.ts: what Down
     * shows, the list at the side), in the settings list while a playlist's video plays */
    playlistSettings: () => ChoiceSetting[] = function () { return []; };
    /** Live chat settings, and the subtitles' colours (each built on first open), and the one opened last: a page of its
     * own over the video, which takes the keys while open */
    private chatSettings: ChatSettings | null = null;
    private captionPage: ColourPage | null = null;
    private over: ChatSettings | ColourPage | null = null;
    private engine: Engine | null = null;
    private want: Want | null = null;
    /** The video's streams, and the format playing */
    private streams: Streams | null = null;
    private format: Format | null = null;
    /** The audio track playing (the original unless a dub was chosen) */
    private audioTrack: AudioTrack | null = null;
    /** Repeat: the video plays again at its end */
    private loop = false;
    /** The watch page details were requested */
    private infoAsked = false;
    /** Details and the most replayed graph that came before the picture moved: laid out once it moves or the watch
     * page opens (a slow start is not held up by them); null: none waiting */
    private infoLater: WatchInfo | null = null;
    /** A start's texts and watch page are still to be made (a turn after it): nothing is laid out on the page until
     * then, as making them clears it (a pause in that turn laid a returning video's details out, the texts then
     * cleared them, and nothing asked again: "Loading related videos ..." for good, the user's TV 2026-11-25) */
    private textsDue = false;
    private replaysLater: Replays | null = null;
    /** The Short whose most replayed graph was asked, at its bar's first show (showOsd): once a Short */
    private replaysAsked: Want | null = null;
    /** Videos played before this one since the player opened (Previous) */
    private before: Want[] = [];
    /** History report for this playback (Settings: History; starts when the picture moves) */
    private report: WatchReport | null = null;
    /** The reported video's duration (s; for the progress) */
    private watchLength = 0;
    /** The ended video's length (s), told while Up next's video is loaded in its place; the stuck-end check */
    private endLength = 0;
    private endTimer = 0;
    /** The subtitles shown (null: none) and their cues */
    private caption: Caption | null = null;
    private track: Captions | null = null;
    /** Incremented per start, so late replies for an earlier start are dropped */
    private gen = 0;
    /** This start's ways tried after its engine failed (failed, nextStep) */
    private tries = noTries();
    /** This start's picture has moved (a failure of the line's then says the video carries on, not that it starts), and
     * when it last began to (ms) */
    private played = false;
    private movedAt = 0;
    /** Where the tick last saw the picture as it moved (s): the video's place once its element no longer tells it
     * (position) */
    private lastAt = 0;
    /** The video the TV was last asked about, whether its picture is in SDR under a format in HDR ('' none): once a
     * video (flatCheck) */
    private flatAsked = '';
    /** The times a picture got going (a start, or one moving again), and the one whose standing was last told (-1:
     * none): what stops a picture is told once each time (tell) */
    private outage = 0;
    private toldFor = -1;
    /** The outage of a stream waited for that has just gone live (load): YouTube's hiccup before its picture first
     * moves is not told then, the line's is (tell) */
    private quietFor = -1;
    /** A try anew that waits (later): its timer, and the try itself (null: none waits) */
    private retryTimer = 0;
    private retryNow: (() => void) | null = null;
    /** A stall's look at the line (lookAtLine): its timer; and the generation whose picture stands for the line (-1:
     * none; cleared once it plays again), so the line's return starts it anew at once (lineBack) */
    private lineLook = 0;
    private standsGen = -1;
    /** When it last went on after a drop (goOnForLine; ms): a request from the drop failing just after is left to it */
    private wentOnAt = 0;
    /** The player gave up on the video: it stands until OK tries it again (stopHere) */
    private stopped = false;
    /** A live stream that got no further at its head: YouTube is being asked whether it has ended; when it was last
     * asked (ms); how often for this start; and what the answer "not ended" is acted on with (the failure the ask
     * began for, or one the engine told meanwhile: the head merely standing gives way to it) */
    private overAsking = false;
    private overAskedAt = 0;
    private overAsks = 0;
    /** When this stand's first ask was made (ms): a stand handed to the ladder again soon after the last is given up
     * only where the new start did not play a good while before it (failed) */
    private overSince = 0;
    private overWhy = '';
    /** When YouTube first said the live stream playing is offline in its stand (ms; 0: not), and where the stream stood
     * at the last ask (s, the element's time) and on which engine (a start anew has a clock of its own): liveOver */
    private overDoubt = 0;
    private overAskedPos = 0;
    private overAskedOn: LivePlays | null = null;
    private askedAt = 0;
    private moving = false;
    /** The picture height the quality tag was drawn for (0: not yet) */
    private taggedHeight = 0;
    private segments: Segment[] = [];
    /** This start's ask for its skip segments (load waits for it a moment) */
    private segmentsAsked: Promise<Segment[]> = Promise.resolve([]);
    private skipped: { [index: number]: boolean } = {};
    /** Where SponsorBlock skipped from last (-1: nothing skipped in this video) */
    private skippedFrom = -1;
    /** The timer for the next part to skip (armSkip; 0: none set), the part it is for and when it is due (ms) */
    private skipTimer = 0;
    private skipNext = -1;
    /** The part offered to skip (Ask first: offer), -1 none */
    private offeredPart = -1;
    private skipDue = 0;
    /** The timer for the subtitles' next change (armSubtitle), when it is due (Date.now()), and its tries early */
    private subtitleTimer = 0;
    private subtitleDue = 0;
    private subtitleEarly = 0;
    /** The video's time read evenly while subtitles shown on time play at normal speed (subtitleTime; clock.ts: made
     * when such subtitles first play, null until then), and the last time it gave (-1: none since a jump) */
    private even: EvenTime | null = null;
    private evenLast = -1;
    /** The video a shortcut saved to Watch later last, which the shortcut takes off it again ('' none) */
    private savedLater = '';
    /** The subtitles' language before a shortcut turned them off ('' none) */
    private captionsWere = '';
    /** The video to start as the app returns from the background (visibility): the one it stopped as it went, or one
     * started while it was away (start); and whether it stood paused by the viewer or a phone as it went (it comes back
     * paused: a hand-off of that moment, not the video's, which plays when it is started any other way) */
    private away: Want | null = null;
    private awayHeld = false;
    /** Recently closed by the viewer (Back, channel page), to resume as it was (comeBack) */
    private left: { want: Want; at: number } | null = null;
    private leftTimer = 0;
    /** Paused by the viewer or a phone (also during a start, which then stays paused) */
    private held = false;
    /** A start was held under its loading sign, which pause hid: until its picture comes, resume shows a spinner and a
     * pause hides it again */
    private signHeld = false;
    /** The picks played after their frame so far (playSoon: the latest alone is played), and the format the engine
     * plays while one is still to be played (null: none is) */
    private soonAsked = 0;
    private soonFrom: Format | null = null;
    /** The kinds that have shown a picture in this start: never among those that showed none (the tries' unstarted:
     * kindFailed). Kept through a try again, which starts the tries anew */
    private showed: { [kind: string]: boolean } = {};
    /** Target of the accumulated jump (-1: none) and its timer */
    private target = -1;
    private jumpTimer = 0;
    /** The pending jump waits for OK (Settings › Playback › Left and Right: Jump on OK; set with target by aim, cleared
     * with it: clearJump): the info bar stays meanwhile, Back or any key but Left, Right and OK lets it go (dropJump) */
    private okWait = false;
    private presses = noPresses();
    /** A jump's seek is pending (OK then plays rather than pauses) */
    private jumping = false;
    /** A jump made whose frame and marker stay up until the picture moves on from landFrom, where its seek put it; where
     * it goes (the next press counts from there); and the timer that lands it anyway */
    private landing = false;
    private jumpedTo = -1;
    private landFrom = 0;
    private landTimer = 0;
    private startTimer = 0;
    /** Checks every STALL_CHECK_MS, once the picture moves and while it plays, whether it stands while it should play
     * (counted anew after a jump; 0: not running, armStalls) */
    private stalls = new Stalls();
    private freezes = new Freezes();
    private stallTimer = 0;
    /** The playing format's frame-rate trial (tryRate; rate-trial.ts RateTrial) */
    private rateTrial: RateTrial = { trial: null, seen: 0, seenGen: -1, switchTo: 0, doubt: RATE_SURE, doubtItag: 0, doubtGen: -1 };
    /** Quality on Auto following the connection (autoStep) */
    private auto = new AutoQuality();
    /** Tracks the frames decoded before the first picture (loading sign fill) */
    /** Loading spinner fill so far, and whether it is finished (a late update does not show it again) */
    private loaderDone = false;
    /** The loading sign's start: its kind (START_MS) and when it began (ms) */
    private signKind = 'guest';
    private signAt = 0;
    /** Cues were requested for this caption */
    private captionAsked = false;
    /** The number of the last load of subtitles (loadCaption): an older one's answer makes no track beside it */
    private captionLoad = 0;
    /** The playback speed (kept for the next videos while the player is open, but as Speed per video and per channel
     * say: startingSpeed); whether the TV plays other speeds (null: not known yet) */
    private speed = 1;
    private speedWorks: boolean | null = rescales() ? true : speedsKept();
    /** Settings' Playback speed as it was when the speed in force was set (none yet: NaN): a start takes Settings' anew once it
     * changed since (Settings, another account's) */
    private speedDefault = NaN;
    /** A speed chosen in the player is stored after its key's repeats (keepSpeed) */
    private keepTimer = 0;
    /** A speed chosen in the player, not kept yet (keepSpeed, keepNow; NaN: none) */
    private keepRate = NaN;
    /** The last speed press (faster or slower), and the start anew a held one's repeats wait for */
    private speedPressAt = 0;
    private paceTimer = 0;
    private speedTimer = 0;
    /** The player's own volume (not the TV's) as the phone or the watch page's button set it: 0-100, and muted */
    volumeLevel = 100;
    volumeMuted = false;
    /** The watch page's button or Settings › Playback › Volume changed the volume (the phone is told) */
    onVolume: () => void = function () { return undefined; };
    /** The viewer chose subtitles on the TV (the remote's button, the player's menu: keepCaption): a phone's own choice
     * ends there (cast.ts) */
    onCaptionPicked: () => void = function () { return undefined; };
    /** The video's volume for that level (0-1: setVolume), and the preview's fade out (0: none) */
    private volume = 1;
    /** The level Settings › Playback › Volume had when the player last took it (takeVolume: as it is made, so a level
     * the phone set before the first video stays) */
    private volumeSet = -1;
    private fadeTimer = 0;
    /** The picture's shape the video element's box was last fitted for (its width by its height, in hundredths; 0:
     * none), whether that gave it a box of its own, and the picture's size it was last asked for (fit); the room the
     * playlist at the side leaves the pictures beside it (null: none there) */
    private fitShape = 0;
    private fitted = false;
    private fitW = 0;
    private fitH = 0;
    private besideRoom: Rect | null = null;
    /** The Sound panel's codec choice waits for its rest (setSound); the audio format that played before its changes
     * (null: none pending) */
    private soundTimer = 0;
    private soundWas: Format | null = null;
    /** Settings' codec before the Sound panel's choices that wait for their rest ('': none pending): a sound a handover
     * kept gives way only to a codec that differs from it once they rest (resound) */
    private codecWas = '';

    /** A codec chosen in the Sound panel waits for its rest (setSound; resound ends it) */
    private codecChosen(): boolean {
        return !!this.codecWas && prefs().sound !== this.codecWas;
    }
    /** Incremented at each change of the sound's settings and with each video: an answer asked for before is dropped */
    private soundGen = 0;
    /** The audio tracks of video id's signed-in streams, asked for the Sound panel (soundAhead; none yet, or none to
     * be had: empty) */
    private soundOffer: { id: string; audios: AudioTrack[] } | null = null;
    /** The video whose account's list was last asked for its guest's short list (fullerLater; '' none yet): asked once
     * a video */
    private fullerAsked = '';
    /** The guest's engine whose pipeline is to go on by the account's streams, those on their way (handOverOrSwitch;
     * null: none) */
    private handing: Engine | null = null;
    /** The account's streams come for a handover (ahead of the guest's refusal, a refusal's, the fuller list's, a
     * sound's), the engine not free to hand over at once (a seek, a window) or in the middle of a segment (Prepared.wait):
     * tried again at the stall watch's looks while it plays (null: none) */
    private prepared: Prepared | null = null;
    /** When the sound was last changed in place (ms; pickAudio): a decoder failure soon after blames it (soundSuspect) */
    private soundAt = 0;
    /** The video a sound of the account's streams was asked for by the viewer and is not made yet (resound: the
     * streams on their way, or their handover waiting for a busy engine): a handover made for anything else meanwhile
     * (the fuller list's, one ahead of a refusal, a refusal's) brings that sound at once too (handOverTo's soundNow),
     * not where the buffered run ends, tens of seconds on, with resound's own answer dropped for streams no longer
     * the guest's */
    private soundAsked: Want | null = null;
    /** The sound (api/streams.ts SOUNDS: 'aac'...) a handover kept in place of the one Settings name, of another type
     * (handOverTo): the video plays in it to its end (soundIn), Voice boost and Stable volume as Settings say, until the
     * viewer chooses a codec (setSound) or it is blamed for a failure; '' none */
    private soundKept = '';
    /** The volume as the phone set it, shown for a moment as Apple TV shows it: a speaker and a level bar (null: not
     * shown yet) */
    private volumeShown: { el: HTMLElement; icon: HTMLElement; fill: HTMLElement } | null = null;
    private volumeTimer = 0;
    /** A tile preview playing in this player's video (small, at the tile; the app keeps the keys). OK on the tile
     * takes it over as it plays, then switches to the target format. */
    private peek: Taken | null = null;
    /** The preview is the mini player (PeekLook.mini) */
    private mini = false;
    /** The preview stopped by itself: at its end (ended), or failing */
    private peekEnded: (ended: boolean) => void = function () { return undefined; };
    /** A ring over the preview's corners to round them like the tile's (the TV's video layer draws square) */
    private ring: HTMLElement;
    /** The time of day over the video, and when it ends (video-clock.ts) */
    private clock: VideoClock;
    /** An end that waits for what is read over the video to close (its comments, the side panel: endGoesOn): the
     * video, where it stood, and whether its pipeline had gone (ended's anew); null: none */
    private endHeld: { want: Want; t: number; anew: boolean } | null = null;
    /** A video loaded paused (Primed), released when the decoder is needed */
    private primed: Primed | null = null;
    /** The video whose load ahead is on its way (ready; '' none), and a count that drops a load given up meanwhile */
    private readyId = '';
    private readyGen = 0;
    /** onAhead was called for this video (NEXT_AHEAD_S before its end: nearEnd) */
    private aheadTold = false;
    /** ...and for the next video's first answer (FIRST_AHEAD_S before it) */
    private firstTold = false;
    /** The Shorts screen (built on first use), and whether the player is on it */
    private shortsView: ShortsView | null = null;
    private shortsOn = false;
    /** The video its end offered to play next (Up next's, or autoplay's at once), until the player leaves it (the home
     * screen's Next card: onLeftAt) */
    private endOffered: Video | null = null;
    /** The video the Shorts screen was opened from, with its queue and the videos before it (Back there comes back to
     * it; null: none) */
    private shortsFrom: { want: Want; queue: ListQueue | null; before: Want[] } | null = null;
    /** The spinner shows as the Shorts screen's sign that Down waits for more (it alone hides it then) */
    private shortsSign = false;

    constructor(parent: HTMLElement) {
        player = this;
        // (YouTube's player script stays at hand while the app is in front, but on a TV with little memory)
        keepsScript(function () { return !smallTv(); });
        this.el = h('div', 'by-player');
        this.video = h('video') as HTMLVideoElement;
        this.el.appendChild(this.video);
        this.takeVolume();
        this.poster = fitImg('by-player-poster');
        setShown(this.poster, false);
        this.el.appendChild(this.poster);
        this.frame = h('div', 'by-player-frame');
        setShown(this.frame, false);
        this.el.appendChild(this.frame);
        var self = this;
        this.song = new SongScreen(this.el);
        this.liveWait = new LiveWait(this.el, function () {
            if (self.upcoming) {
                self.upcoming.ask();
            }
        });
        this.ring = h('div', 'by-peek-ring');
        this.subtitleBox = h('div', 'vod-subtitles');
        this.el.appendChild(this.subtitleBox);
        this.subtitleView = new SubtitleView(this.subtitleBox);
        // (beside the picture, the video and the cover over it narrow beside it; above the controls while they show)
        this.pictures = [this.video, this.poster, this.frame, this.song.el];
        this.chat = new ChatView(this.el, this.subtitleBox, this.pictures, function () { return self.osd ? self.osd.top() : 0; },
            function () { self.refit(); });
        // Screen off: the chat waits (nothing asked of YouTube in the dark), and catches up as it wakes
        onScreen(function () { self.holdChat(); });
        // The line back after a loss: other videos' kept streams may be refused at the TV's new address, so they are
        // fetched anew when played (the playing one's renew as they fail: failed)
        onLineBack(function () {
            forgetOtherStreams(self.want ? self.want.id : '');
            self.lineBack();
        });
        // (the TV saying it is online again, also where no loss was seen: what waits for the line is done now)
        window.addEventListener('online', function () { self.lineBack(); });
        this.filling = this.loader = new FillLoader(this.el, true);
        // (its place only: a spinner's elements are made the first time it shows)
        this.spinner = new Spinner(this.el);
        this.osd = new PlayerOsd(this.el, function () {
            // (a paused video's end as a time of day moves on with the clock: told anew at each look while the bar stays)
            if (self.video.paused) {
                self.clock.tell();
                if (prefs().barTime === 'ends') {
                    self.timeAnew();
                }
            }
            return self.video.paused || !self.moving || self.chaptersWanted() || self.okWait;
        }, function () {
            if (self.shortsOn) {
                toggleClass(self.el, 'by-player--osd', false);
            }
            toggleClass(self.subtitleBox, 'vod-subtitles--up', false);
            self.chat.lift();
            self.closeChapters(false);
            self.clock.with(false);
        }, function () {
            self.clock.with(true);
        });
        // The watch page's place among the layers (built on first use, or ahead: prepare), over the playlist's panel
        this.watchAt = this.el.appendChild(document.createComment('watch page'));
        this.listPanel = new ListPanel(this.el, this.watchAt, {
            play: function (video: Video) { self.playFromList(video); },
            watch: function () { self.openWatch(); },
            playing: function () { return !self.video.paused; },
            rest: function (video: Video) { self.onAhead(video, false); },
            room: function (width: number) { self.room(width); }
        });
        this.upNext = new UpNext(this.el, {
            play: function (video: Video) { self.playNext(video); },
            cancel: function () {
                self.onChange();
                self.dropPrimed();
                // The ended video was released for the next one: reload it paused at its start (Play replays it)
                if (!self.engine && self.want && self.format) {
                    self.held = true;
                    // As a repeat: the segments are skipped again, one at the start too
                    self.skipped = {};
                    self.playFormat(self.format, self.pastSkipped(0));
                }
                self.watch.show(true);
            },
            close: function () { self.stop(); }
        });
        var bar = this.el.querySelector('.osd-bar') as HTMLElement;
        // Under the played part and the marks
        this.osdLoaded = bar.insertBefore(h('span', 'by-osd-loaded'), bar.firstChild) as HTMLElement;
        this.osdMarks = new BarMarks(bar, bar.querySelector('.osd-marker'));
        this.osdSeek = new SeekPreview(bar);
        this.osdReplays = new ReplayGraph(bar);
        this.chapterRow = new ChapterRow(bar.parentNode as Node);
        var notices = this.el.appendChild(h('div', 'by-paid-row')) as HTMLElement;
        this.paidChip = notices.appendChild(noticeChip('paid')) as HTMLElement;
        this.aiChip = notices.appendChild(noticeChip('info')) as HTMLElement;
        this.clock = new VideoClock(this.el, function () { return self.endsAt(); });
        this.stats = new StatsBox(this.el, this.video, function () {
            var audio = self.audioFormat();
            return {
                id: self.want ? self.want.id : '',
                video: self.format,
                shown: self.formatShown(),
                audio: audio,
                best: self.streams && self.streams.videos[0] || null,
                audioName: self.audioTrack ? self.audioTrack.name : '-',
                sound: audio ? soundName(soundOf(audio.mime, audio.channels || 2)) : '',
                stable: !!audio && !!audio.drc,
                boost: !!audio && !!audio.boost,
                sabr: self.bySabr(),
                drm: !!(self.streams && self.streams.drm),
                decoder: self.engine && self.engine.decoder !== undefined ? self.engine.decoder : null
            };
        });
        setShown(this.el, false);
        parent.appendChild(this.el);
        // Over the player, not inside it: a preview's player is clipped to its tile and the ring surrounds it
        parent.appendChild(this.ring);
        // The pointer (core/pointer.ts), as YouTube's player takes it: a click on the picture shows the info bar, or
        // plays or pauses while it shows (on a preview: OK on its tile, which takes it over); on a chapter card it
        // selects it, a second click plays from it; beside the open chapters it closes them; a press on a progress
        // bar aims a jump (bars); moving the pointer keeps the info bar and the watch page shown a while longer
        var picture = function (target: HTMLElement, under: Clicked | null): Clicked | null {
            if (under) {
                return null;
            }
            if (self.peek) {
                return {};
            }
            if (!self.want || self.upNext.counting) {
                return null;
            }
            // (the Shorts screen's video: OK on it)
            if (self.shortsOn) {
                self.shorts.pointVideo();
                return {};
            }
            var card = self.chapterRow.cardAt(target);
            if (card >= 0) {
                if (!self.chapterRow.pick(card)) {
                    return {};
                }
                self.showChapter();
                return { key: 0 };
            }
            if (self.chapterRow.open) {
                return { key: KEY.BACK };
            }
            // (Clean picture: OK at once, but where OK is an open list's or the waiting screen's)
            if (self.osd.shown || self.clean() && !self.listPanel.shown && !self.upcoming) {
                return {};
            }
            self.showOsd(false);
            return { key: 0 };
        };
        takesPointer(this.el, picture);
        takesPointer(this.ring, picture);
        this.bars(bar);
        onPointerMove(function () {
            self.osd.keep();
            if (self.watchPage) {
                self.watchPage.keep();
            }
        });
        ['loadstart', 'loadedmetadata', 'playing'].forEach(function (type) {
            self.video.addEventListener(type, function () {
                // (playing hidden: once shown)
                if (type !== 'playing' || !self.hideUntil) {
                    self.step(type);
                }
            });
        });
        this.video.addEventListener('loadstart', function () { self.stats.loaded(); });
        // A preview or start is displayed only once it plays (display: none, not just hidden: on a reused pipeline the
        // TV's video plane keeps showing the previous video's last frame)
        this.video.addEventListener('playing', function () {
            // (no longer standing for the line: a drop after is told and watched anew)
            self.standsGen = -1;
            if (!self.hideUntil) {
                self.shows();
            } else {
                self.hideWatch();
            }
            // (playing on after a pause or its end: watched again for stalls; a start's is set as its picture moves)
            if (self.moving) {
                self.armStalls();
            }
        });
        this.video.addEventListener('timeupdate', function () {
            // (a hidden start playing unwatched, its 'playing' come before it was hidden: watched from its next time
            // update. Here and not in tick, which the info bar's drawing calls too, before anything plays)
            if (self.hideUntil && !self.hideTimer && !self.video.paused) {
                self.hideWatch();
            }
            self.tick();
        });
        this.video.addEventListener('pause', function () {
            self.restStalls();
            self.keepLoaded();
            if (self.report) {
                self.report.pause(timeOf(self.video));
            }
            // (paused where a jump's seek put it: its picture is there)
            if (self.landing && !self.jumping && !self.seekPending()) {
                self.land();
            }
        });
        this.video.addEventListener('seeking', function () {
            if (self.report) {
                self.report.seek(self.position());
            }
        });
        this.video.addEventListener('seeked', function () {
            self.jumping = false;
            // (the jump's: not a seek of the engine's own while it is still on its way)
            if (self.landing && !self.seekPending()) {
                self.landFrom = timeOf(self.video);
                // (paused: the frame there shows now)
                if (self.video.paused) {
                    self.land();
                }
            }
        });
        this.video.addEventListener('ended', function () {
            // A preview ended: remove it (the tile's picture returns); not the player's end
            if (!self.want) {
                if (self.peek) {
                    self.peekStop();
                    self.peekEnded(true);
                }
                return;
            }
            self.ended();
        });
        this.video.addEventListener('durationchange', function () { self.drawParts(); });
        // The next part to skip is timed from where it plays and how fast: anew when either changes. The subtitles'
        // next change too, by a clock that starts afresh where the video's jumps or stops (off while it does not run on:
        // evenRun) and as it plays again (after a stall its readings went on: what the
        // element says in its first moments is not taken, counted from here)
        ['playing', 'pause', 'seeking', 'seeked', 'ratechange'].forEach(function (type) {
            self.video.addEventListener(type, function () {
                self.armSkip();
                if (self.even && type === 'playing') {
                    self.even.reset();
                }
                if (type === 'seeking') {
                    self.evenLast = -1;
                }
                self.armSubtitle(false);
            });
        });
        // The bar's time at the new rate: a paused video has no time update to tell it (webOS: a new pace starts its
        // video anew, which does)
        this.video.addEventListener('ratechange', function () { self.timeAnew(); });
        this.video.addEventListener('waiting', function () { self.waited(); });
        ['playing', 'pause', 'waiting', 'seeking', 'seeked', 'ended', 'durationchange'].forEach(function (type) {
            self.video.addEventListener(type, function () { self.onChange(); });
        });
        ['playing', 'pause'].forEach(function (type) {
            self.video.addEventListener(type, function () {
                self.holdChat();
                self.markPaused();
            });
        });
        document.addEventListener('visibilitychange', function () { self.visibility(); });
    }

    /** The watch page (built on first use: its 14 ms are not spent before the app's first screen) */
    private get watch(): WatchPage {
        return this.watchPage || this.buildWatch();
    }

    /** Builds what waits for first use (called once the app's first screen rests, so a start does not build it) */
    prepare(): void {
        void this.watch;
        // (and the speeds kept per video and per channel, a start's to look up: api/speeds.ts)
        readKeptSpeeds();
    }

    private buildWatch(): WatchPage {
        var self = this;
        var made = this.watchPage = new WatchPage(this.el, this.video, {
            toggle: function () { self.toggle(); },
            jump: function (seconds) { self.jump(seconds, true); },
            previous: function () { self.previous(); },
            next: function () { self.next(); },
            nextVideo: function () { return self.following(true); },
            play: function (video: Video) {
                // (a related Short: the Shorts screen at it, with the related Shorts)
                if (video.short) {
                    self.onShort(video, self.watch.details && self.watch.details.shorts || []);
                } else {
                    self.switchTo(video, true);
                }
            },
            fromList: function (video: Video) { self.playFromList(video); },
            playlist: function () { self.openList(); },
            channel: function (page: Page) {
                // (main.ts closes the video first: Back from the page resumes it)
                self.onPage(page);
            },
            section: function (id: string) { self.onSection(id); },
            subtitles: function () { self.watch.panel.open(tr('Subtitles'), function () { return self.subtitleLines(); }); },
            settings: function () { self.settingsPanel(); },
            mini: function () { self.onMini(); },
            chat: function () { self.flipChat(); },
            chatState: function () {
                var info = self.watch.details;
                return self.streams && self.streams.live && info && info.chat ? prefs().liveChat : null;
            },
            volume: function (level: number) {
                self.setVolume(level, false);
                self.onVolume();
            },
            sound: function () { return self.soundNow(); },
            soundAhead: function () { self.soundAhead(); },
            setSound: function (what: string, value: boolean | string) { self.setSound(what, value); },
            rest: function (video: Video) { self.onAhead(video, false); },
            restPage: function (page: Page) { self.onPageAhead(page); },
            live: function () { return self.liveSpan(); },
            length: function () { return self.length(); },
            comments: function (id: string | null) { self.onComments(id); },
            line: function (text: string) { self.osd.setMeta(text); },
            lineShown: function () { return self.osd.asked; }
        }, this.watchAt);
        // The subtitles go under the watch page (themes: .by-player--watch)
        made.onShown = function (shown) {
            toggleClass(self.el, 'by-player--watch', shown);
            self.holdChat();
        };
        made.onReadDone = function () { self.endGoesOn(); };
        made.setVolume(this.volumeLevel, this.volumeMuted);
        this.bars(made.bar);
        return made;
    }

    /** A press on progress bar b aims a jump at its point there (the frame where it lands shown, as for held Left/Right),
     * a drag moves it, the release jumps (not while starting) */
    private bars(b: HTMLElement): void {
        var self = this;
        dragsPointer(b, function (x) {
            if (!self.jumpWindow()) {
                return null;
            }
            // (measured once: a drag's moves only write)
            var r = layoutBox(b);
            var to = function (at: number): void {
                var w = self.window();
                self.aim(w.from + (r.width > 0 ? Math.max(0, Math.min(1, (at - r.left) / r.width)) : 0) * (w.to - w.from), -1);
            };
            to(x);
            return { move: to, end: function () { self.jumpNow(); } };
        });
    }

    /** A video is active (shown, or its streams are loading) */
    get busy(): boolean {
        return !!this.want || this.shortsOn;
    }

    /** A tile's preview plays (peekStart; its pipeline is not let go: release) */
    get previewing(): boolean {
        return !!this.peek;
    }

    /** A picture runs: a video is wanted and does not stand until the viewer acts (paused by them, given up on, at
     * its end with no next one counting down), nor waits for its stream to begin (a still picture for hours: the
     * screensaver comes over it as over any page; not near its start, liveNear). The TV's screensaver is kept off for it
     * alone */
    get running(): boolean {
        var w = this.upcoming;
        return this.busy && !(this.held || this.stopped || this.video.ended && !this.upNext.counting || !!w && !liveNear(w.up, Date.now(), w.since));
    }

    /** The video's comments are open over it */
    get commentsOpen(): boolean {
        return this.shortsOn ? this.shorts.commentsOpen : !!this.watchPage && this.watchPage.commentsOpen;
    }

    /** The subtitles' colours, Live chat settings, or the watch page's comments or panel, while open (null: none; the
     * pointer's layer: core/pointer.ts) */
    layer(): HTMLElement | null {
        if (this.over && this.over.shown) {
            return this.over.layer();
        }
        if (this.shortsOn) {
            return this.shorts.layer();
        }
        return this.watchPage && this.watchPage.shown ? this.watchPage.layer() : null;
    }

    /** The clock's time of day hours:minutes, in style (ui/clock.ts) */
    setClock(style: string, hours: number, minutes: number): void {
        this.clock.set(style, hours, minutes);
    }

    /** The minute of the day the open video ends at, at the speed it plays at, for its clock (-1: live, or its length not
     * known) */
    private endsAt(): number {
        // (none until this video's own picture moves: the element has the last one's time and length until then)
        var whole = this.moving && this.format && this.ownTime() && !this.liveSpan() ? this.windowLength() || lengthOf(this.video) : 0;
        return whole ? minuteOf(endOf(this.position(), whole, rateOf(this.video), Date.now())) : -1;
    }

    /** Play a video (t: start position, s; queue: videos to play in order, e.g. a mix or a phone's list; picture: its
     * tile's) */
    play(id: string, title: string, channel: string, t?: number, queue?: ListQueue | null, picture?: string): void {
        this.before = [];
        this.queue = queue || null;
        if (!this.queue || !this.queue.onInfo) {
            // (not a mix's start: the mix before forgotten, its songs asked plain again; comeBack keeps it)
            watchIn([], '', true);
        }
        this.start({ id: id, title: title, channel: channel, t: t || 0, picture: picture });
    }

    /** The Shorts screen at video, one of list (main.ts playShort; no video: YouTube's first Short of the moment, the
     * sidebar's Shorts, the screen shown while it is asked for). Opened from a video playing: Back there (or Previous at
     * the first Short) comes back to it */
    playShorts(list: Video[], video: Video | null): void {
        // (the queue and the videos before belong to the video left, if one: back with it)
        this.shortsFrom = this.want && !this.want.shorts ? { want: this.want, queue: this.queue, before: this.before } : null;
        this.queue = null;
        this.before = [];
        this.endHeld = null;
        if (this.watchPage) {
            this.watchPage.hide();
        }
        if (!this.want) {
            // (the last video's last frame not shown meanwhile)
            this.video.style.display = 'none';
        }
        this.shortsMode(true);
        this.view(true);
        this.shorts.open(list, video);
    }

    /** The Shorts screen, made on first use: what it asks of the player */
    private get shorts(): ShortsView {
        if (this.shortsView) {
            return this.shortsView;
        }
        var self = this;
        this.shortsView = new ShortsView(this.el, {
            play: function (short: Video, loop: boolean) {
                // (from its start, as YouTube's Shorts)
                self.start({ id: short.id, title: short.title, channel: short.channel, t: 0, shorts: true, loop: loop });
            },
            setLoop: function (id: string, loop: boolean) {
                if (self.want && self.want.id === id) {
                    self.loop = loop;
                }
            },
            toggle: function () { self.playPause('toggle'); },
            controlsShown: function () { return self.osd.shown; },
            hideControls: function () { self.osd.hide(); },
            jump: function (by: number) { self.jump(by * prefs().jumpSeconds); },
            stuck: function () {
                self.stop();
                toast(cannotPlayText(''), undefined, PROBLEM);
            },
            waiting: function (on: boolean) {
                self.shortsSign = on;
                if (on) {
                    self.spinner.show(spinnerSign(lookPart('startSign')) || 'youtube');
                } else {
                    self.spinner.hide();
                }
            },
            stats: function () { self.stats.show(!self.stats.shown); },
            statsShown: function () { return self.stats.shown; },
            captions: function (panel: SidePanel) { panel.push(tr('Subtitles'), function () { return self.subtitleLines(panel); }); },
            captionName: function () { return self.caption ? self.caption.name : tr('Off'); },
            ahead: function (short: Video) { self.onAhead(short, true); },
            channel: function (page: Page) { self.onPage(page); },
            watch: function (video: Video) { self.start({ id: video.id, title: video.title, channel: video.channel, t: 0 }); },
            comments: function (id: string | null) { self.onComments(id); },
            back: function () { return self.shortsBack(); },
            leave: function (sidebar: boolean, forGood?: boolean) {
                // (the next Short's first answer fetched ahead: not for a start that comes now)
                dropFirstAhead();
                // (Back: to the video the Shorts were opened from, if one; not Close the video)
                if (!sidebar && !forGood && self.shortsBack()) {
                    return;
                }
                self.onShortsLeft(sidebar);
                self.shortsFrom = null;
                // (no Short asked for yet, or its overlay failed: nothing to keep)
                if (self.want) {
                    self.leave();
                } else {
                    self.close();
                    self.onClosed();
                }
            }
        });
        return this.shortsView;
    }

    /** Back to the video the Shorts screen was opened from, with its queue and the videos before it (false: none) */
    private shortsBack(): boolean {
        var from = this.shortsFrom;
        this.shortsFrom = null;
        if (from) {
            this.queue = from.queue;
            this.before = from.before;
            this.start(from.want);
        }
        return !!from;
    }

    /** On the Shorts screen (on) or off it: the video in the Short's box or the player's own, the screen shown or hidden
     * (what it holds kept: a Short left comes back to it) */
    private shortsMode(on: boolean): void {
        if (on === !!this.shortsOn) {
            return;
        }
        this.shortsOn = on;
        shortsCodec(on);
        toggleClass(this.el, 'by-player--shorts', on);
        // (fitted anew in the box of the mode)
        this.fitShape = 0;
        if (on) {
            this.shorts.show();
            this.markPaused();
        } else {
            // (the Shorts screen's bar classes: only there)
            toggleClass(this.el, 'by-player--osd', false);
            toggleClass(this.el, 'by-player--paused', false);
            if (this.shortsView) {
                this.shortsView.hide();
            }
        }
    }

    /** Preview id in this player's video at rect (the tile's picture box) from (s), with or without sound, looking as
     * look says. target: the player's format (same codec, so a take-over switches in place); stopped: called at its end
     * or on failure; picture: the tile's (over the video until it moves). Ignored while a video is active.
     * Without sound on webOS 1-2 only the picture is loaded: their old player plays a muted video's sound all the same, at
     * volume 0 too (issue #20: a 2014 LG, webOS 1.4), and gets silence made here in its place (silence.ts). So none loaded ahead is
     * taken, OK starts the video anew where the preview was, and a live stream or a protected video (their engines play both or none) is left as its tile's picture.
     * False: none plays */
    peekStart(id: string, s: Streams, video: Format, target: Format, audio: AudioTrack, from: number, rect: Box, sound: boolean, stopped: (ended: boolean) => void,
        look: PeekLook, picture?: string): boolean {
        var silent = !sound && oldEngine();
        if (this.want || silent && (s.live || s.drm)) {
            return false;
        }
        this.takeVolume();
        this.peekStop();
        // Its video loaded ahead (ready) plays here as it is, at the start's quality for as long as the preview plays
        // (a lower picture put in its buffer could not be taken back once the TV holds it, and would show after an
        // OK); another one loaded ahead, or the closed one kept, goes
        var ahead = !silent && this.primed && this.primed.kind === 'ahead' && this.primed.id === id ? this.primed : null;
        // (not one loaded in a sound of another type than Settings name now: primedFor)
        if (ahead && primedSound(ahead) === null) {
            ahead = null;
        }
        if (ahead) {
            this.primed = null;
            ahead.engine.hold(0);
        } else {
            this.unready();
            this.letGo();
        }
        var self = this;
        if (!ahead) {
            this.loads(id);
        }
        var engine: Engine = ahead ? ahead.engine : engineFor(this.video, s, function (why) { self.engineFailed(engine, why); });
        this.peek = ahead ? { id: id, streams: ahead.streams, video: ahead.video, target: ahead.target, audio: ahead.audio, engine: engine, ahead: true } :
            { id: id, streams: s, video: video, target: target, audio: audio, engine: engine, silent: silent };
        note('preview', id + (ahead ? ' (loaded ahead)' : silent ? ' (the picture alone)' : ''));
        this.peekShow(rect, sound, stopped, look, picture || '');
        if (!ahead) {
            engine.load(video, audioOf(audio), from, true, silent);
        }
        playVideo(this.video);
        return true;
    }

    /** The closed video kept loaded (id) plays on as a preview at rect from where it was closed, at its quality (a
     * playlist's frame after Back); it stays the video to resume (OK takes the preview over with its choices: comeBack);
     * false: not kept, or to be silent on webOS 1-2, which it would not be (peekStart): kept as it is */
    peekKept(id: string, rect: Box, sound: boolean, stopped: (ended: boolean) => void, look: PeekLook): boolean {
        var kept = !this.want && (sound || !oldEngine()) && this.primed && this.primed.kind === 'left' && this.primed.id === id ? this.primed : null;
        // (its sound as primedFor's: Settings' sound changed while it was kept)
        var keptSound = kept ? primedSound(kept) : null;
        if (!kept || keptSound === null) {
            if (kept) {
                this.dropPrimed();
            }
            return false;
        }
        this.peekStop();
        this.primed = null;
        this.peek = { id: id, streams: kept.streams, video: kept.video, target: kept.target, audio: kept.audio, sound: keptSound, engine: kept.engine };
        note('preview', id + ' (closed, on where it was)');
        this.peekShow(rect, sound, stopped, look, '');
        playVideo(this.video);
        return true;
    }

    /** Shows the preview at rect, with or without sound (stopped: as peekStart), its picture over it until it moves */
    private peekShow(rect: Box, sound: boolean, stopped: (ended: boolean) => void, look: PeekLook, picture: string): void {
        this.peekEnded = stopped;
        // Fill the tile like its picture: a video wider or taller than 16:9 is cropped (no black bars) by clipping the
        // player's box to the tile (the TV's video layer ignores the <video> element's own clipping)
        var shape = (this.peek as Taken).video;
        var scale = shape.width && shape.height ? Math.max(rect.width / shape.width, rect.height / shape.height) : 0;
        var w = scale ? shape.width * scale : rect.width;
        var hh = scale ? shape.height * scale : rect.height;
        box(this.el, rect.left, rect.top, rect.width, rect.height);
        box(this.video, (rect.width - w) / 2, (rect.height - hh) / 2, w, hh);
        box(this.ring, rect.left, rect.top, rect.width, rect.height);
        // Hidden until it plays, then the tile's picture (picture: loaded now, shown with the video) over it until it
        // moves (uncoverOnMove)
        this.video.style.display = 'none';
        this.peekBegan = look.began || null;
        this.hidePoster();
        if (picture) {
            setPicture(this.poster, picture);
            toggleClass(this.poster, 'by-player-poster--round', !look.square);
        }
        this.video.muted = !sound;
        toggleClass(this.el, 'by-player--peek', true);
        toggleClass(this.el, 'by-player--under', !!look.under);
        toggleClass(this.ring, 'by-peek-ring--on', !look.square);
        toggleClass(this.ring, 'by-peek-ring--stage', !!look.stage);
        this.mini = !!look.mini;
        toggleClass(this.el, 'by-player--mini', this.mini);
        toggleClass(this.ring, 'by-peek-ring--mini', this.mini);
        setShown(this.el, true);
    }

    /** Loads video id paused and hidden from t (ask: its streams, asked only if it goes ahead), so its start (OK on its
     * tile) or its preview takes it over at once instead of waiting for the TV's ~1.5-2.5 s start; not while a video
     * or preview plays, nor a live stream, nor where another kind of pipeline would be torn down (~1 s frozen while
     * browsing), nor once still() says its tile has lost the focus. The closed video kept, or another loaded ahead,
     * goes for it */
    ready(id: string, t: number, ask: () => Promise<Streams>, still: () => boolean): void {
        if (this.want || this.peek || this.readyId === id || this.primed && this.primed.id === id || !hiddenAheadOk()) {
            return;
        }
        var gen = ++this.readyGen;
        this.readyId = id;
        var self = this;
        var gone = function (): void {
            if (gen === self.readyGen) {
                self.readyId = '';
            }
        };
        startOf(ask(), id, t).then(function (start) {
            var s = start.streams;
            var f = start.formats;
            // (nor one that starts at a pace of its own, its speed kept or Settings' on webOS: its formats here are the
            // pace in force's, as are its heads': preload.ts startsPaced)
            if (gen !== self.readyGen || self.want || self.peek || !f || s.live || !still() || !self.paced(id, s)) {
                gone();
                return;
            }
            // A video that starts in HDR is not loaded ahead (its pipeline would put the TV into HDR under the screens);
            // the way is cleared for it instead (clearWay). Its heads are fetched all the same, as any rested tile's
            // (preload.ts, which leaves a video claimed here alone): else its start waited for their round trip at OK.
            // Not for Android's own player: its layer is no pipeline of the page's, and it fetches its own heads
            var mimes = [f.video.mime, f.audio.mime];
            var hdr = !!hdrOf(f.video.mime);
            if (!nativePlays(s) && (hdr || replacesPipeline(mimes))) {
                if (s.drm) {
                    prefetchDrm(f.video, f.audio, s, still, start.t, start.t !== t);
                } else if (!s.sabr) {
                    prefetchHeads(f.video, f.audio, start.t);
                }
                if (hdr) {
                    self.clearWay(gen, mimes, still, gone);
                } else {
                    gone();
                }
                return;
            }
            gone();
            self.dropPrimed();
            self.video.style.display = 'none';
            note('ready', id + ' from ' + start.t.toFixed(1));
            self.loadPaused(id, s, f, 'ahead', t, start.t).hold(READY_AHEAD_S);
        }, gone);
    }

    /** The focus rests on a tile whose video starts in HDR (ready) while a pipeline of another kind is kept: that one
     * is let go once the focus has rested WAY_MS more, so that OK finds nothing to tear down (on the LG TV, 2026-11-25:
     * an HDR start 1.62-1.80 s after OK with a VP9 pipeline to leave, 0.83 s with none). The release holds the page
     * ~1 s there, as a preview of another codec does after its own longer rest (preview.ts OTHER_KIND_MS); so not where
     * a preview is to come on the tile, which takes the pipeline (its own way out: previewFormat). still: the tile has
     * the focus; done: this ready is over */
    private clearWay(gen: number, mimes: string[], still: () => boolean, done: () => void): void {
        var self = this;
        if (prefs().previews !== 'off' || !replacesPipeline(mimes)) {
            done();
            return;
        }
        setTimeout(function () {
            if (gen === self.readyGen) {
                done();
                if (!self.want && !self.peek && still() && replacesPipeline(mimes)) {
                    note('way cleared', 'the kept pipeline let go for a start in HDR');
                    self.letGo();
                    releasePipeline(self.video);
                }
            }
        }, WAY_MS);
    }

    /** Android: AHEAD_CHECK_MS after a start took over the video loaded ahead hidden, whether its picture decodes. Media in
     * (a second ahead at least: not a slow line) and fewer than AHEAD_FRAMES new frames (or the time not moving where
     * the frames are not told): the device does not take a video prepared hidden. It is remembered (NO_HIDDEN_KEY: no
     * more loading ahead hidden here), the pipeline let go, and the video started anew where it was */
    private checkAhead(): void {
        var self = this;
        var gen = this.gen;
        var v = this.video;
        var from = framesDecoded(v);
        setTimeout(function () {
            if (gen !== self.gen || self.held || v.paused || !self.want || !self.format) {
                return;
            }
            var t = timeOf(v);
            var media = bufferedEnd(bufferedOf(v), t) - t >= 1;
            var frames = framesDecoded(v);
            var stuck = frames >= 0 ? frames - from < AHEAD_FRAMES : !self.moving;
            if (!media || !stuck) {
                return;
            }
            var strikes = aheadStrikes() + 1;
            save(NO_HIDDEN_KEY, strikes);
            if (strikes >= AHEAD_STRIKES) {
                hiddenAhead = false;
            }
            note('ahead stuck', self.want.id + ': ' + (frames >= 0 ? (frames - from) + ' frames' : 'not moving') + ' in ' + AHEAD_CHECK_MS +
                ' ms, started anew (' + strikes + ' of ' + AHEAD_STRIKES + ' before no loading ahead hidden here)');
            // (its engine stopped before its pipeline goes: nothing works on a source already let go)
            if (self.engine) {
                self.engine.stop();
                self.engine = null;
            }
            releasePipeline(v);
            self.playFormat(self.format, t);
        }, AHEAD_CHECK_MS);
    }

    /** Drops the video loaded ahead, or its load on the way (the focus moved on, the app went away), and a copy-protected
     * start fetched ahead for a tile left (drm-engine.ts leaveEarly) */
    unready(): void {
        leaveEarly();
        this.readyGen++;
        this.readyId = '';
        if (this.primed && this.primed.kind === 'ahead') {
            this.dropPrimed();
        }
    }

    /** Whether the closed video id is still loaded paused (a playlist's frame plays it on: peekStart) */
    kept(id: string): boolean {
        return !!id && !!this.primed && this.primed.kind === 'left' && this.primed.id === id;
    }

    /** Whether video id is loaded ahead, or on its way (ready) */
    readyFor(id: string): boolean {
        return this.readyId === id || !!this.primed && this.primed.kind === 'ahead' && this.primed.id === id;
    }

    /** Stop the preview (pipeline kept for the next video, or left playing to go where a start in another kind said so:
     * leaveFor; tile picture back); returns its position (s; 0: none) */
    peekStop(spareMini?: boolean): number {
        var peek = this.peek;
        if (!peek || spareMini && this.mini) {
            return 0;
        }
        // Not shown yet: the time may still be the previous video's
        var t = this.video.style.display === 'none' ? 0 : timeOf(this.video);
        note('preview stop', peek.id + ' at ' + t.toFixed(1));
        // (the mini player's video resumes where the mini player stopped, kept to resume LEFT_MS from now)
        var left = this.left;
        if (this.mini && left && left.want.id === peek.id && t > 0) {
            this.left = { want: copied(left.want, { t: t }), at: Date.now() };
        }
        this.peek = null;
        // (not where its pipeline goes with it, for a start in another kind: let go as it plays, pipeline.ts leaveFor)
        if (!leavesNow()) {
            pauseVideo(this.video);
        }
        this.unpeek();
        setShown(this.el, this.shown);
        peek.engine.stop();
        this.onPeekStopped();
        return t;
    }

    /** Release the TV's decoder for YouTube's player (tears down the kept pipeline, ~1 s on the TV), unless a video or
     * preview is using it */
    release(forApp?: boolean): void {
        this.unready();
        this.letGo();
        if (!this.want && !this.peek) {
            releasePipeline(this.video);
            // (YouTube's own app is to play, forApp: on Android its own player's decoders go too, which it keeps
            // between its videos otherwise)
            var made = forApp ? nativeHook() : undefined;
            if (made) {
                made.free();
            }
        }
    }

    /** Whether a preview of id (a Short's: shorts) is playing in the codec of the format a start would switch it to
     * (target), at the pace its start plays at (paced): only then can the start take it over in place; a preview in the
     * kept pipeline's other codec (player/preview.ts shownFormat), or of a video with a speed of its own on webOS, is
     * stopped and the video started; so is one of the picture alone (silent) */
    peekTaken(id: string, shorts?: boolean): boolean {
        // (one loaded ahead too before it shows, its first quarter second: stopped, nothing readied would be left)
        var peek = this.peeking(id) || this.peek && this.peek.id === id && this.peek.ahead && !this.video.ended ? this.peek : null;
        return !!peek && !peek.silent && kindOf(peek.video.mime) === kindOf(peek.target.mime) && this.paced(id, peek.streams, shorts);
    }

    /** Whether its video element holds a pipeline (playing, paused or kept for the next start) */
    get loaded(): boolean {
        return !!this.video.getAttribute('src');
    }

    /** Where the playing preview of id stands (s; 0: none plays) */
    peekAt(id: string): number {
        return this.peeking(id) ? timeOf(this.video) : 0;
    }

    /** Whether a preview of id is playing (OK on its tile takes it over) */
    /** The video the mini player plays ('' none) */
    get miniId(): string {
        return this.mini && this.peek ? this.peek.id : '';
    }

    peeking(id: string): boolean {
        return !!this.peek && this.peek.id === id && this.video.style.display !== 'none' && !this.video.ended;
    }

    /** Back to full screen, with the player's controls and sound */
    private unpeek(): void {
        var reset = function (el: HTMLElement): void {
            el.style.left = el.style.top = el.style.width = el.style.height = '';
        };
        reset(this.el);
        reset(this.video);
        reset(this.ring);
        // (the preview's box gone: the picture's own shape fitted in the player's, known as it has played)
        this.fitShape = 0;
        this.fitted = false;
        this.fit(this.video.videoWidth, this.video.videoHeight);
        this.hidePoster();
        this.video.style.display = '';
        this.video.muted = this.volumeMuted;
        // Full sound again (a preview taken over while its sound faded)
        clearInterval(this.fadeTimer);
        this.video.volume = this.volume;
        this.peekBegan = null;
        toggleClass(this.el, 'by-player--peek', false);
        toggleClass(this.el, 'by-player--under', false);
        toggleClass(this.ring, 'by-peek-ring--on', false);
        toggleClass(this.ring, 'by-peek-ring--stage', false);
        this.mini = false;
        toggleClass(this.el, 'by-player--mini', false);
        toggleClass(this.ring, 'by-peek-ring--mini', false);
    }

    /** The video element's box for a picture w by h (px): the room it has (the player's whole box as the stylesheet has
     * it, or the room the live chat or the playlist at the side left the pictures beside them, as they placed them), or
     * for a picture of another shape (4:3, upright, wider than 16:9; a 16:9 one beside a column) the largest box of its
     * shape in the room's middle (pictureBox). The browser fits a picture into the element's box by itself, but not
     * every TV's video layer follows it: some stretch it over the whole box. Not a preview's box. A video taken over as
     * it was loaded (ahead, Up next's, the one left) is fitted as it is taken (adopt): it showed in the box of the video
     * before it for a moment, a 16:9 picture in a 4:3 or a wide box */
    private fit(w: number, h: number): void {
        var s = this.video.style;
        if (this.peek || !w || !h) {
            return;
        }
        this.fitW = w;
        this.fitH = h;
        var shape = Math.round(w / h * 100);
        if (shape === this.fitShape && (!this.fitted || s.width)) {
            return;
        }
        this.fitShape = shape;
        var room = this.besideRoom || this.chat.room();
        // (Zoom's choice on the whole screen alone: not a Short, nor beside the chat or a playlist; cut at the player's
        // edges, the element's box its own: stretched by the browser too, where it fits pictures in)
        var fill = !this.shortsOn && !room ? prefs().videoFit : '';
        toggleClass(this.el, 'by-player--fill', !!fill);
        s.objectFit = fill === 'stretch' ? 'fill' : '';
        var at = this.shortsOn ? shortsBox(w, h) : fill ? fitAs(fill, WHOLE, w, h) : pictureBox(w, h, room) || room;
        if (at) {
            box(this.video, at.left, at.top, at.width, at.height);
        } else if (this.fitted) {
            s.left = s.top = s.width = s.height = '';
        }
        this.fitted = !!at;
    }

    /** The video's box fitted again in the room it has now (the chat or the playlist at the side placed the pictures or
     * let them go) */
    private refit(): void {
        this.fitShape = 0;
        this.fit(this.fitW, this.fitH);
    }

    /** Close (Back, the end) and return to the app (the pipeline is kept for the next video) */
    stop(): void {
        if (this.close()) {
            this.onClosed();
        }
    }

    /** Resume the video the viewer closed within LEFT_MS as it was: at once if still loaded paused, else from its
     * position with its quality, audio and subtitles. id: only that video; queue: play it as the list's first (Play
     * mix, Repeat, Shuffle), then the list (in the background, a phone's Play: once the app returns, start). Returns
     * true when it plays. */
    comeBack(id?: string, queue?: ListQueue): boolean {
        var leftId = this.leftId;
        if (!leftId || id && leftId !== id) {
            return false;
        }
        if (queue) {
            this.queue = queue;
        }
        // Playing on as a preview (a playlist's frame after Back): taken over where it plays, with the choices it had
        var want = this.left!.want;
        // (a preview that cannot be taken over, peekTaken: started where the video was closed)
        this.start(this.peekTaken(want.id, want.shorts) ? copied(want, { t: 0 }) : want);
        return true;
    }

    /** The video the viewer recently closed ('' none) */
    get leftId(): string {
        // (also while it plays on in the mini player, however long: OK takes it over)
        var left = this.left;
        return left && (Date.now() - left.at <= LEFT_MS || this.mini && !!this.peek && this.peek.id === left.want.id) ? left.want.id : '';
    }

    /** The video the viewer closed last, where it stopped (null: none, or it ended): a shortcut continues it */
    get lastLeft(): Video | null {
        var want = this.left && this.left.want;
        return want ? { id: want.id, title: want.title, channel: want.channel, length: '', info: '', start: want.t } : null;
    }

    /** Release the closed video kept paused: the TV's only video decoder is needed (another video, a preview,
     * YouTube's player, the background) */
    private letGo(): void {
        if (this.primed && this.primed.kind === 'left') {
            this.dropPrimed();
        }
    }

    /** When Back was pressed the first of two times (0: not), with Back twice to leave on */
    private backAt = 0;

    /** Closed by the viewer (Back, a shortcut to a page): remember it to resume (unless it ended). A playing video stays
     * loaded paused (engine, buffer, decoder) until LEFT_MS or the decoder is needed (letGo); not one in HDR in the
     * page's pipeline, which goes as the player closes (outOfHdr), nor one at another pace: it is started again where it
     * was left (Android's own player, which has the page's pipeline let go, keeps one as any other). Nor any on webOS
     * 1-2: the TV's one decoder is let go with the player there (issue #48: a TV standing after Back until it was
     * restarted), but one that goes on in the mini player (mini: by its button; or by Back, as Settings say) */
    leave(mini?: boolean): void {
        var ended = this.video.ended;
        var want = this.want;
        // (the test close makes for outOfHdr)
        var hdrPipeline = !!hdrOf(pictureKind());
        var engine = want && this.moving && !ended && this.streams && this.format && this.audioTrack && !hdrPipeline ? this.engine : null;
        // (nor one played at another pace, pace.ts: the speed is normal again once the player closes, and a preview or a
        // return plays at it)
        if (pace() !== 1 || oldEngine() && !mini && prefs().miniPlayer !== 'back') {
            engine = null;
        }
        // (a codec chosen in the Sound panel and not rested yet, setSound, is the viewer's for this video: it leaves a
        // kept sound, and one of another type than the buffer holds is not kept to come back to: opened again, the
        // video starts anew in it; was kept in the sound before, the choice lost)
        var chosen = this.codecChosen();
        // (at: the place the close keeps for it, position, as reset reads it next)
        var kept: Primed | null = engine ? { id: want!.id, streams: this.streams!, video: this.format!, target: this.format!, audio: this.audioTrack!, sound: this.soundKept, engine: engine, kind: 'left', at: this.position(), from: -1, setting: chosen ? this.codecWas : prefs().sound } : null;
        // (taken again as primedSound takes it: a pending choice is a change of Settings' sound since; one of another
        // type than the buffer holds is not kept)
        if (kept && primedSound(kept) === null) {
            kept = null;
        }
        if (kept) {
            this.engine = null;
            // (no longer held for the line: kept to come back to, it asks when it plays again)
            if (kept.engine.wait) {
                kept.engine.wait(false, false);
            }
            pauseVideo(this.video);
            this.hidePoster();
        }
        var was = this.close(!!kept);
        if (was) {
            note('closed', was.id + (kept ? ' (kept paused)' : ''));
            this.left = ended ? null : { want: was, at: Date.now() };
            if (kept) {
                this.primed = kept;
                var self = this;
                clearTimeout(this.leftTimer);
                this.leftTimer = setTimeout(function () {
                    if (self.primed === kept) {
                        self.dropPrimed();
                    }
                }, LEFT_MS) as unknown as number;
            }
            this.onClosed();
        }
    }

    /** The current playback (null: none): id, position, duration and buffered end (s), and whether it ended, is waiting
     * (starting, seeking, buffering) or paused */
    get now(): Playing | null {
        var v = this.video;
        var want = this.want;
        if (!want) {
            return null;
        }
        // Ended, Up next's video loaded in its place: this one's end
        if (this.upNext.counting) {
            var end = this.endLength;
            return { id: want.id, t: end, duration: end, loaded: end, ended: true, waiting: false, paused: false };
        }
        var t = this.position();
        // A live stream: within its window
        var w = this.window();
        return {
            id: want.id,
            t: t - w.from,
            duration: w.to - w.from,
            loaded: bufferedEnd(bufferedOf(v), t) - w.from,
            ended: v.ended,
            // (a stream waited for: not loading, as its phone sees it, but standing)
            waiting: !this.held && !this.stopped && !this.upcoming && (!this.moving || v.seeking || v.readyState < 3 && !v.paused),
            paused: this.held || this.stopped || !!this.upcoming || v.paused
        };
    }

    pause(): void {
        // No video open: a tile's preview may play in the element, which a phone's Pause is not for; the video kept for
        // the app's return (away) comes back paused
        if (!this.want) {
            if (this.away) {
                this.awayHeld = true;
            }
            return;
        }
        this.held = true;
        pauseVideo(this.video);
        this.markPaused();
        // A start held (the remote's Pause, a phone's): its loading sign does not turn over a video that waits for Play
        // (resume shows it again). Also one that moves hidden up to a skipped part's end (hide: no picture yet), and
        // one held again under the spinner a resume showed
        if (!this.pictureUp() && (!this.loaderDone || this.signHeld)) {
            this.loaderDone = this.signHeld = true;
            this.filling.hide();
            this.hideSpinner(0);
        }
        // (a start held: nothing to hold up)
        if (this.layLater()) {
            this.onChange();
        }
    }

    resume(): void {
        // The video kept for the app's return (a phone's Play while it is away): it comes back playing. Closed (a
        // phone's Play after Back): the closed video resumed on screen, not played unseen (comeBack, start)
        if (!this.want) {
            if (this.away) {
                this.awayHeld = false;
            } else {
                this.comeBack();
            }
            return;
        }
        // Up next counting down (a phone's Play): play the next video now, not the ended one
        if (this.upNext.counting) {
            this.upNext.playNow();
            return;
        }
        // A stream waited for: asked for now
        if (this.upcoming) {
            this.upcoming.ask();
            return;
        }
        // Given up on: tried again
        if (this.stopped) {
            this.tryAgain();
            return;
        }
        this.held = false;
        playVideo(this.video);
        this.markPaused();
        // Still starting (not Up next's video waiting): watched as a start; under a loading sign again (pause hid
        // it), also where its streams have not come yet
        if (!this.moving && this.engine) {
            this.watchStart();
        }
        if (this.signHeld) {
            this.spinner.show(spinnerSign(lookPart('startSign')) || 'youtube');
        }
    }

    /** Plays from t (s; a live stream: from its window's start), as a phone's seek asks: a jump as the remote's (aim),
     * within what can be played */
    seekTo(t: number): void {
        var w = this.window();
        t = Math.max(0, t) + w.from;
        this.hideNotices();
        if (this.engine && this.moving) {
            this.aim(w.to > w.from ? Math.max(w.from, Math.min(w.to - 1, t)) : t, 0);
        } else if (this.want) {
            // Still starting: restart from t (the engine started from the old position)
            this.want.t = t;
            if (this.engine && this.format) {
                this.playFormat(this.format, t);
            }
        }
    }

    /** The level of Settings › Playback › Volume, where it is not the one last taken (the setting changed, or another
     * account's took over): the phone's and the watch page's level otherwise stays, as long as the app runs; the phone
     * is told (its volume buttons send a level worked out from the one it last heard of). At each start and preview: a
     * number compared, nothing more */
    private takeVolume(): void {
        var level = prefs().volume;
        if (level !== this.volumeSet) {
            this.volumeSet = level;
            this.setVolume(level, this.volumeMuted);
            this.onVolume();
        }
    }

    /** Volume (0-100) and mute of this player (not the TV's), the level cubed as an audio control's curve (a linear
     * one changes little near the top: each of the phone's steps of 3 is heard alike); shown: the level shows for a
     * moment */
    setVolume(level: number, muted: boolean, shown?: boolean): void {
        var to = this.volumeLevel = Math.max(0, Math.min(100, level));
        this.volumeMuted = muted;
        var l = to / 100;
        this.volume = l * l * l;
        // (the element a tile's preview's: it keeps its own sound, with or without, and its fade; its take-over gives
        // it the player's, unpeek. A hidden start's sound as it comes)
        if (!this.peek) {
            this.video.volume = this.volume;
            if (this.hideUntil) {
                this.hideMuted = muted;
            } else {
                this.video.muted = muted;
            }
        }
        if (this.watchPage) {
            this.watchPage.setVolume(to, muted);
        }
        if (shown) {
            this.showVolume(Math.round(to), muted);
        }
    }

    /** The volume's speaker and level bar, for VOLUME_SHOWN_MS (fading in and out) */
    private showVolume(level: number, muted: boolean): void {
        var shown = this.volumeShown;
        if (!shown) {
            var el = h('div', 'by-volume');
            var track = h('div', 'by-volume-track');
            shown = this.volumeShown = { el: el, icon: icon('volume', 'by-volume-icon'), fill: h('div', 'by-volume-fill') };
            track.appendChild(shown.fill);
            el.appendChild(shown.icon);
            el.appendChild(track);
            this.el.appendChild(el);
        }
        setIcon(shown.icon, muted || !level ? 'volumeoff' : 'volume');
        shown.fill.style.webkitTransform = 'scaleX(' + (muted ? 0 : level) / 100 + ')';
        toggleClass(shown.el, 'by-volume--shown', true);
        clearTimeout(this.volumeTimer);
        var box = shown.el;
        this.volumeTimer = setTimeout(function () { toggleClass(box, 'by-volume--shown', false); }, VOLUME_SHOWN_MS) as unknown as number;
    }

    /** Fades the preview's sound out over ms, reaching silence as it ends (down a curve: steeper at the end, as the
     * ear hears it) */
    peekFade(ms: number): void {
        // (a silent preview has nothing to fade)
        if (this.video.muted) {
            return;
        }
        var self = this;
        var from = Date.now();
        clearInterval(this.fadeTimer);
        this.fadeTimer = setInterval(function () {
            var left = Math.max(0, 1 - (Date.now() - from) / ms);
            self.video.volume = self.volume * left * left;
            if (!left) {
                clearInterval(self.fadeTimer);
            }
        }, FADE_STEP_MS) as unknown as number;
    }

    /** The subtitle language ('' off): the one showing, else the one kept for a video whose streams are away
     * (chooseCaption: shown once they come) */
    get captionLanguage(): string {
        return this.caption ? this.caption.language : this.want && this.want.captionLanguage || '';
    }

    /** Show subtitles in a language ('' off; uploaded tracks first) */
    chooseCaption(language: string): void {
        // (the streams away: the language kept with the video for them, not taken as Off; Off is Off at once)
        if (!this.streams && language && this.want) {
            this.want.captionLanguage = language;
            return;
        }
        this.setCaption(this.streams ? captionIn(captionList(this.streams), language) : null);
    }

    onKey(code: number): boolean {
        // (Back twice: any key between the two, and the second is a first again)
        var backAt = this.backAt;
        this.backAt = 0;
        // The remote's Stop closes the video (act 'close'), before anything open over it gets the key (Live chat
        // settings, Up next, the watch page, a panel, the Shorts screen): on a classic LG remote it did nothing (issue
        // #16). The player's own key, as Play and Pause are, so it reaches everyone, those with shortcuts of their own
        // too; not where a shortcut is put on Stop for the player: Stop is that shortcut's then, also where what is
        // open over the video keeps it from running (main.ts runShortcut)
        if (code === KEY.STOP && !shortcutAt(KEY.STOP, PLAYER)) {
            this.act('close');
            return true;
        }
        // (the subtitles' colours leave the media keys to the video: a pause on the picture they are picked on)
        if (this.over && this.over.shown && this.over.onKey(code)) {
            return true;
        }
        // A live stream's waiting screen: Back closes it, Play asks for it now, its buttons take the rest (OK on Play asks
        // too); nothing else plays, jumps or opens while nothing is playing
        if (this.upcoming) {
            if (code === KEY.BACK) {
                this.leave();
            } else if (code === KEY.PLAY || code === KEY.PLAY_PAUSE) {
                this.upcoming.ask();
            } else {
                this.liveWait.key(code);
            }
            return true;
        }
        if (this.upNext.counting) {
            this.upNext.onKey(code);
            return true;
        }
        // The remote's media keys, for every video (the Shorts screen's too), over the watch page and the panels too
        if (code === KEY.PLAY || code === KEY.PAUSE || code === KEY.PLAY_PAUSE) {
            this.playPause(code === KEY.PAUSE ? 'pause' : code === KEY.PLAY ? 'play' : 'toggle');
            return true;
        }
        if (code === KEY.REWIND || code === KEY.FORWARD) {
            if (this.want) {
                // (the chapter row open: closed first, as its Back closes it; else it stayed open on a chapter the video
                // had left, its marker the jump's)
                this.closeChapters(true);
                this.jump(code === KEY.REWIND ? -prefs().jumpSeconds : prefs().jumpSeconds);
            }
            return true;
        }
        if (this.shortsOn) {
            return this.shorts.onKey(code);
        }
        // A jump waiting for OK: Back stays where the video is; any other key but Left, Right and OK lets it go too (and
        // does what it does)
        if (this.okWait && code !== KEY.LEFT && code !== KEY.RIGHT && code !== KEY.OK) {
            this.dropJump();
            if (code === KEY.BACK) {
                return true;
            }
        }
        if (this.listPanel.shown && this.listPanel.onKey(code)) {
            return true;
        }
        if (this.watch.shown) {
            this.watch.onKey(code);
            return true;
        }
        if (this.chapterRow.open) {
            this.chapterKey(code);
            return true;
        }
        switch (code) {
            case KEY.BACK:
                // (Settings > Playback > Back twice to leave: a video that plays or is paused, not one starting or ended)
                if (prefs().backTwice && this.moving && !this.video.ended) {
                    if (!freshPress()) {
                        this.backAt = backAt;
                        return true;
                    }
                    if (!backAt || Date.now() - backAt > BACK_TWICE_MS) {
                        this.backAt = Date.now();
                        toast(tr('Press Back again to leave the video'), undefined, undefined, BACK_TWICE_MS);
                        return true;
                    }
                    toastOff();
                }
                this.leave();
                return true;
            case KEY.OK:
                // (a part offered to skip, the video playing in it: OK skips it, as MeeTube TV 1.x's question did)
                var part = this.offeredPart;
                if (part >= 0 && this.moving && !this.video.paused && segmentAt(this.segments, timeOf(this.video), this.skipped) === part) {
                    this.offeredPart = -1;
                    this.skip(part);
                } else {
                    this.playPause('toggle');
                }
                return true;
            case KEY.LEFT:
            case KEY.RIGHT:
                this.jump(code === KEY.LEFT ? -prefs().jumpSeconds : prefs().jumpSeconds, true);
                return true;
            case KEY.UP:
                // The bar, with the chapters to pick from; Up again closes it (back to the picture alone)
                if (this.osd.asked) {
                    this.osd.hide();
                } else {
                    var clean = this.clean();
                    // With the watch page's line under the title (its dislikes asked for now, as when the page shows)
                    this.showOsd(true);
                    if (clean) {
                        this.markAimed();
                    }
                    this.watch.askDislikes();
                    this.openChapters();
                }
                return true;
            case KEY.DOWN:
                this.down();
                return true;
        }
        // The app behind gets no keys while the player shows
        return true;
    }

    /** A shortcut's player action (views/shortcuts.ts; 'jump:5' goes to the video's middle), said in a toast where
     * nothing else shows it; false: not one of the player's (main.ts runs it) */
    act(action: string): boolean {
        if (this.shortsOn && this.shorts.act(action)) {
            return true;
        }
        // (a stream waited for: nothing plays, so nothing of a video's opens over its waiting screen; Stop closes it)
        if (this.upcoming && action !== 'close') {
            return true;
        }
        var s = this.streams;
        switch (action) {
            case 'chat':
                this.flipChat();
                break;
            case 'chatSettings':
                if (s && s.live) {
                    this.openChatSettings();
                }
                break;
            case 'subtitles':
            case 'subtitleNext':
                this.stepCaption(action === 'subtitles');
                break;
            case 'audio':
                this.stepAudio();
                break;
            case 'faster':
            case 'slower':
            case 'normal':
                this.stepSpeed(action === 'faster' ? 1 : action === 'slower' ? -1 : 0);
                break;
            case 'back30':
            case 'forward30':
                this.jumpBy(action === 'back30' ? -SHORTCUT_JUMP_S : SHORTCUT_JUMP_S);
                break;
            case 'chapterBack':
            case 'chapterNext':
                this.stepChapter(action === 'chapterNext');
                break;
            case 'restart':
                this.restart();
                break;
            case 'unskip':
                this.unskip();
                break;
            case 'like':
                if (!this.watch.likeNow()) {
                    this.noDetails();
                }
                break;
            case 'comments':
                this.openComments();
                break;
            case 'saveLater':
                this.saveLater();
                break;
            case 'saveTo':
                this.saveTo();
                break;
            case 'playlist':
                this.showList();
                break;
            case 'repeat':
                this.loop = !this.loop;
                toast(this.loop ? tr('Repeat on') : tr('Repeat off'), 'loop');
                break;
            case 'stats':
                this.stats.show(!this.stats.shown);
                break;
            case 'next':
                // Like TV channels: the next video (the queue's, else YouTube's next) or the previous one (a start hides
                // Up next; with none to go to, Up next counts on)
                this.next();
                break;
            case 'previous':
                this.previous(true);
                break;
            case 'close':
                // (as Back from the picture: kept to resume, what is open over it gone with it; in Up next's countdown
                // as Back there: the video has ended, and the next one loaded ahead is not one to come back to)
                if (this.upNext.counting) {
                    this.upNext.hide();
                    this.stop();
                } else {
                    this.leave();
                }
                break;
            default:
                var jump = /^jump:(\d)$/.exec(action);
                var w = this.jumpWindow();
                if (!jump) {
                    return false;
                }
                if (w) {
                    this.aim(w.from + (w.to - w.from) * +jump[1] / 10, 0);
                }
        }
        return true;
    }

    /** The video's details (asked for now if they are not yet: null until they come) */
    details(): WatchInfo | null {
        this.askInfo();
        return this.watch.details;
    }

    /** Subtitles on (the language chosen last, else the app's, else the first) or off (on: else the next language, Off
     * after the last); the choice is the next videos' too, as in the player's settings, or its channel's (keepCaption;
     * off: the language is kept for the next on) */
    private stepCaption(onOff: boolean): void {
        var all = this.streams ? captionList(this.streams) : [];
        if (!all.length) {
            toast(tr('This video has no subtitles'), 'subtitles');
            return;
        }
        this.captionsWere = captionsFor((this.streams as Streams).channelId) || this.captionsWere;
        var c = onOff ? (this.caption ? null : captionIn(all, this.captionsWere || ownSubtitles()) || all[0]) :
            all[all.indexOf(this.caption as Caption) + 1] || null;
        this.setCaption(c);
        this.keepCaption(c, true);
    }

    /** The subtitles chosen in the player (c; null off) kept for the next videos: the channel's with Subtitles per
     * channel on (api/channel-captions.ts), said so where that changed; else every next video's, or this video's alone
     * (said where told: the remote's button) */
    private keepCaption(c: Caption | null, told?: boolean): void {
        var s = this.streams;
        // (the channel's name as Settings will list it: a reply by SABR names none, the watch page's details do)
        var d = this.watch.details;
        var name = s && s.channel || this.want && this.want.channel || d && d.channel || '';
        var how = chooseCaptions(s ? s.channelId : '', name, c ? captionCode(c) : '');
        if (how === 'channel') {
            toast(c ? tr('{1} for this channel', c.name) : tr('Subtitles off for this channel'), 'subtitles');
        } else if (how === 'default') {
            toast(tr('This channel follows your default again'), 'subtitles');
        } else if (told) {
            toast(c ? c.name : tr('Subtitles off'), 'subtitles');
        }
        this.onCaptionPicked();
    }

    /** The next audio track (the original and the dubs, round) */
    private stepAudio(): void {
        var list = this.streams ? this.streams.audios : [];
        if (list.length < 2 || !this.audioTrack) {
            toast(tr('This video has one audio track'), 'volume');
            return;
        }
        var t = list[(list.indexOf(this.audioTrack) + 1) % list.length];
        this.pickAudio(t);
        toast(t.name, 'volume');
    }

    /** The speed a quarter faster or slower (from one between two quarters, the next: 1.35 to 1.5 or 1.25; 0: normal); a
     * live stream plays at normal speed */
    private stepSpeed(step: number): void {
        if (this.speedWorks === false || this.normalOnly(this.streams)) {
            toast(this.speedWorks === false ? tr('This TV plays videos only at normal speed') : this.streams && this.streams.live ? tr('A live stream plays at normal speed') :
                tr('This video plays only at normal speed'), 'info');
            return;
        }
        var rate = step ? nextQuarter(this.speed, step) : 1;
        var now = Date.now();
        var held = now - this.speedPressAt < SPEED_GAP_MS;
        this.speedPressAt = now;
        this.setSpeed(rate, held);
        this.saySpeed(rate, this.keepSpeed(rate));
    }

    /** The speed chosen, told at once (the video starts anew at it a frame later on webOS: repace), the pace it plays
     * this video at where that is less, and what keeps it (kept: keepSpeed's) */
    private saySpeed(rate: number, kept: string): void {
        var plays = this.paceOf(rate, this.pacedOn(this.streams));
        var keeps = kept === 'video' ? tr('for this video') : kept === 'channel' ? tr('for this channel') : kept === 'both' ?
            tr('for this video and its channel') : kept === 'default' ? tr('the default again') : '';
        toast(tr('Speed: {1}', speedName(rate)) + (plays < rate ? ' · ' + tr('Plays at {1} on this video', speedName(plays)) : '') +
            (keeps ? ' · ' + keeps : ''), 'info');
    }

    /** A speed chosen in the player kept for the video and its channel as Settings say (api/speeds.ts; not a Short's):
     * each press, a held one's repeats too, says what it keeps (keptAs); the one chosen last is kept and stored
     * SPEED_STORE_MS later (keepNow, storeSpeeds), past the video's start anew at its pace on webOS. What it keeps
     * (saySpeed) */
    private keepSpeed(rate: number): string {
        var want = this.want;
        if (!want || want.shorts || !keepsSpeeds()) {
            return '';
        }
        var how = keptAs(want.id, this.streams && this.streams.channelId || '', rate);
        // (one passed through, or the default's where none was kept: none)
        this.keepRate = how ? rate : NaN;
        clearTimeout(this.keepTimer);
        var self = this;
        this.keepTimer = setTimeout(function () {
            self.keepNow();
            storeSpeeds();
        }, SPEED_STORE_MS) as unknown as number;
        return how;
    }

    /** The speed chosen last in the video playing kept (keepSpeed): once it rests, or as the video stops playing (reset:
     * the one after starts at it), stored all the same later */
    private keepNow(): void {
        var want = this.want;
        var rate = this.keepRate;
        this.keepRate = NaN;
        if (want && rate === rate) {
            var s = this.streams;
            // (the channel's name as Settings will list it: a reply by SABR names none, the watch page's details do)
            var d = this.watch.details;
            chooseSpeed(want.id, want.title, s && s.channelId || '', s && s.channel || want.channel || d && d.channel || '', rate);
        }
    }

    /** The speed a video (id, of channel channelId) starts at: its own or its channel's (api/speeds.ts keptSpeed), else
     * Settings' Playback speed where a speed chosen is kept so (keepsSpeeds) or Settings' changed since the speed in force was
     * set, else that speed (chosen in a video before); normal where the device plays no other */
    private startingSpeed(id: string, channelId: string | undefined): number {
        if (this.speedWorks === false) {
            return 1;
        }
        var kept = keptSpeed(id, channelId);
        return kept !== null ? kept : keepsSpeeds() || prefs().speed !== this.speedDefault ? prefs().speed : this.speed;
    }

    /** Whether video id of streams s (a Short's: shorts) starts at the pace in force (pace.ts): at its starting speed's
     * (startingSpeed, paceAt), so that one loaded at it is its start's (a preview, one loaded ahead or paused: start,
     * prime, ready; heads: startsPaced) */
    paced(id: string, s: Streams, shorts?: boolean): boolean {
        return Math.abs(this.paceAt(this.startingSpeed(id, s.channelId), s, shorts) / pace() - 1) < 0.01;
    }

    /** want's start at its speed (startingSpeed), its streams s come: once while it plays (Want.sped), not for a Short
     * (normal by itself). Where the element's rate is the speed (Android), one not known to play yet is measured, as
     * one chosen (checkSpeed) */
    private startOnce(want: Want, s: Streams): void {
        if (want.sped || want.shorts) {
            return;
        }
        want.sped = true;
        this.speed = this.startingSpeed(want.id, s.channelId);
        this.speedDefault = prefs().speed;
        if (!rescales() && this.speedWorks === null && Math.abs(this.speed - 1) >= SPEED_CHECK_LEAST) {
            clearTimeout(this.speedTimer);
            this.checkSpeed(this.speed, SPEED_TRIES);
        }
    }

    /** Where a jump on its way goes (-1: none) */
    private aimedAt(): number {
        return this.target >= 0 ? this.target : this.landing ? this.jumpedTo : -1;
    }

    /** A jump by seconds from where it plays (or a jump on its way goes), at once */
    private jumpBy(seconds: number): void {
        var w = this.jumpWindow();
        if (w) {
            var aimed = this.aimedAt();
            this.aim(Math.max(w.from, Math.min(w.to - 1, (aimed >= 0 ? aimed : this.position()) + seconds)), 0);
        }
    }

    /** The next chapter's start, or the start of the chapter playing (its first seconds: the one before it), as Left
     * and Right pressed twice go */
    private stepChapter(next: boolean): void {
        var list = this.watch.details ? this.watch.details.chapters : [];
        if (!list.length || !this.jumpWindow()) {
            toast(tr('This video has no chapters'), 'info');
            return;
        }
        var aimed = this.aimedAt();
        var to = chapterJump(list, aimed >= 0 ? aimed : this.position(), next ? 1 : -1);
        if (to >= 0 || !next) {
            this.aim(Math.max(0, to), 0);
        }
    }

    /** Back to where SponsorBlock skipped from last (that part plays this time) */
    private unskip(): void {
        if (this.skippedFrom < 0 || !this.jumpWindow()) {
            toast(tr('SponsorBlock has skipped nothing in this video'), 'info');
            return;
        }
        this.aim(this.skippedFrom, 0);
        this.skippedFrom = -1;
    }

    /** The video's details are needed (a like, its comments): not possible on it, or asked for now */
    private noDetails(): void {
        this.askInfo();
        toast(this.watch.details ? tr('Not possible on this video') : tr('One moment: the video\'s details are on their way'), 'info');
    }

    /** Its comments over the video, once its details are known; open already, closed again with the page under them
     * (the shortcut toggles them) */
    private openComments(): void {
        var info = this.watch.details;
        if (this.watch.commentsOpen) {
            // (the viewer done reading: an end held for them goes on, once the page is hidden)
            this.watch.hide();
            this.endGoesOn();
        } else if (!info || !info.comments) {
            this.noDetails();
        } else {
            this.openWatch();
            this.watch.openComments();
        }
    }

    /** The playlists to save the video to, over it (the watch page's Save: by the video's id, its details not waited
     * for; issue #9). Only once the watch page is this video's: a start's first turn still has the one before's id
     * (setVideo comes a turn later), whose list it would open */
    private saveTo(): void {
        if (!this.want || this.watch.id !== this.want.id) {
            this.noDetails();
            return;
        }
        this.openWatch();
        this.watch.savePanel();
    }

    /** Adds the video to Watch later; again for the same video, takes it off, and so on in turn (issue #37). Each press
     * is sent, in its turn (api/watch.ts inTurn), and told as YouTube takes it */
    private saveLater(): void {
        var want = this.want;
        if (!want) {
            return;
        }
        var self = this;
        var id = want.id;
        var off = this.savedLater === id;
        this.savedLater = off ? '' : id;
        run(off ? watchLaterRemove(id) : watchLaterAdd(id)).then(function () {
            toast(off ? tr('Removed from Watch later') : tr('Saved to Watch later'), 'saved');
        }, function () {
            // Not saved: the next press saves anew (unless a later press has moved on). One not taken off: the next
            // press saves too (where the video is still in the list that changes nothing), the one after takes it off
            if (!off && self.savedLater === id) {
                self.savedLater = '';
            }
            toast(tr('YouTube did not take that.'), undefined, PROBLEM);
        });
    }

    /** The playlist the video plays from as a strip or at the side (Settings › Playlist in the player; at the side when
     * it says neither), the focus in it; already shown: closed (the shortcut's key toggles it) */
    private showList(): void {
        var list = this.listNow;
        if (this.listPanel.shown) {
            this.listPanel.close();
        } else if (!list) {
            toast(tr('This video does not play from a playlist'), 'playlist');
        } else {
            this.watch.hide();
            this.osd.hide();
            this.listPanel.open(prefs().listDown === 'strip' ? 'strip' : 'side', list, (this.want as Want).id, true);
        }
    }

    /** The chapter row's keys: Left/Right the chapter before or after, OK plays from the selected one; Up, Down and Back
     * close the row and the bar (the next Down opens the watch page) */
    private chapterKey(code: number): void {
        switch (code) {
            case KEY.LEFT:
            case KEY.RIGHT:
                this.chapterRow.move(code === KEY.LEFT ? -1 : 1);
                this.chapterKeyAt = Date.now();
                // (the bar's time counted from this key: it hides at its second look, 10 s on)
                this.osd.keep();
                this.showChapter();
                break;
            case KEY.OK:
                // A jump there that plays (hiding the info bar closes the row)
                var to = this.chapterRow.selected!.start;
                this.osd.hide();
                this.target = to;
                this.toggle();
                break;
            case KEY.UP:
            case KEY.DOWN:
            case KEY.BACK:
                this.closeChapters(true);
                this.osd.hide();
                break;
        }
    }

    /** The chapter row opened at the chapter playing (not while starting or jumping), the video paused meanwhile unless
     * Settings › Pause on chapters is off */
    private openChapters(): void {
        if (!this.chapterRow.has || !this.moving || this.target >= 0 || this.landing) {
            return;
        }
        this.chapterPaused = prefs().chaptersPause && !this.held && !this.video.paused;
        if (this.chapterPaused) {
            this.pause();
        }
        this.chapterRow.openAt(timeOf(this.video));
        this.chapterKeyAt = Date.now();
        this.showKeys();
        this.showChapter();
    }

    /** The chapter row is open and was used within CHAPTERS_IDLE_MS: the info bar it is in stays (its own hiding came
     * SHOW_MS after it showed, the video playing on with Pause on chapters off, while the viewer still went through the
     * chapters, 2026-11-15) */
    private chaptersWanted(): boolean {
        return this.chapterRow.open && Date.now() - this.chapterKeyAt < CHAPTERS_IDLE_MS;
    }

    /** The selected chapter's start marked on the bar, its time and name on the time line */
    private showChapter(): void {
        var length = this.length();
        this.osd.setMarker(length ? this.chapterRow.selected!.start / length : -1);
        this.tick();
    }

    /** The chapter row closed; resume: play on if opening it paused the video */
    private closeChapters(resume: boolean): void {
        if (!this.chapterRow.open) {
            return;
        }
        this.chapterRow.close();
        this.osd.setMarker(-1);
        this.showKeys();
        if (resume && this.chapterPaused) {
            this.resume();
        }
        this.chapterPaused = false;
        this.tick();
    }

    /** The keys line: the chapter row's while it is open, else the player's (Up names the chapters if there are some) */
    private showKeys(): void {
        this.osd.setLine(this.chapterRow.open ? KEYS_LINE_ROW : keysLine(this.chapterRow.has));
    }

    /** Pause ('pause'), play ('play') or either ('toggle': OK), the bar shown where the arrows' jumps show it (not over
     * the watch page); nothing while no video is wanted (nor a closed one brought back) */
    private playPause(how: string): void {
        if (!this.want) {
            return;
        }
        if (how === 'toggle') {
            this.toggle();
        } else if (how === 'pause') {
            this.pause();
        } else {
            this.resume();
        }
        this.showBar();
    }

    /** The Shorts screen's play or pause sign beside the bar (app.css): paused as the player holds it or the video
     * stands; nothing restyled elsewhere */
    private markPaused(): void {
        if (this.shortsOn) {
            toggleClass(this.el, 'by-player--paused', this.held || this.video.paused);
        }
    }

    /** The player's spinner hidden in ms (as the picture comes; 0 at once), but not while it shows the Shorts screen's
     * sign that Down waits for more (that screen alone hides it) */
    private hideSpinner(ms: number): void {
        if (this.shortsSign) {
            return;
        }
        if (ms) {
            this.spinner.finish(ms);
        } else {
            this.spinner.hide();
        }
    }

    /** OK: pause or play. During a jump (pending, or its seek) it jumps now and plays rather than pausing. A video
     * the player gave up on is tried again. A start whose picture does not move yet is left to play: there is nothing
     * to pause, and the OK is the tile's come twice (on the user's TV, 2026-11-25, it held an HDR start 0.4 s in,
     * before its first frame: the loading sign turned for good over a video that only waited for Play). One that
     * moves hidden up to a skipped part's end (hide) has no picture yet either. */
    private toggle(): void {
        if (this.stopped) {
            this.tryAgain();
        } else if (this.target >= 0 || this.landing) {
            this.jumpNow();
            if (this.held) {
                this.resume();
            }
        } else if (this.video.paused) {
            this.resume();
        } else if (this.pictureUp()) {
            this.pause();
        }
    }

    /** Jump by seconds, added to a pending jump (or as held, or to a chapter: pressAim); it runs to the nearest keyframe
     * at once (the TV decodes ~1.3 s after any jump: waiting for more presses only added to it), a held key's once its
     * repeats stop (the marker shows on the watch page's bar while shown, else on the info bar). onOk: Left and Right's
     * (the player's, the watch page's), which with Jump on OK (Settings › Playback › Left and Right) wait for OK
     * (okWait), but with no bar to see the place on (Clean picture); the remote's own jump keys and the Shorts screen's
     * jump at once */
    private jump(seconds: number, onOk?: boolean): void {
        var w = this.jumpWindow();
        if (!w) {
            return;
        }
        var chapters = this.watch.details ? this.watch.details.chapters : null;
        // (from a jump still on its way: where it goes)
        var t = pressAim(this.presses, seconds, Date.now(), this.position(), this.aimedAt(),
            w, chapters);
        var onBar = this.watch.shown || !this.clean();
        this.aim(t, onOk && onBar && prefs().jumpOn === 'ok' ? ON_OK : pressWait(this.presses));
    }

    /** No jump pending: its timer stopped, its wait for OK ended */
    private clearJump(): void {
        clearTimeout(this.jumpTimer);
        this.target = -1;
        this.okWait = false;
    }

    /** The pending jump let go: the video stays where it is, its marker and picture go (one landing keeps its own) */
    private dropJump(): void {
        this.clearJump();
        this.presses = noPresses();
        if (!this.landing) {
            this.setMarker(-1);
        }
    }

    /** Where a jump can go (window), null while starting: in a reused pipeline the time and duration are still the
     * previous video's */
    private jumpWindow(): { from: number; to: number } | null {
        var w = this.window();
        return w.to > w.from && this.engine && this.moving ? w : null;
    }

    /** The pending jump set to t (s), run now, else after wait ms (pressWait; -1: when jumpNow is called, a progress
     * bar's release; ON_OK: the same, by OK) */
    private aim(t: number, wait: number): void {
        this.target = t;
        this.okWait = wait === ON_OK;
        // (The info bar first: the preview over it measures the bar once it shows)
        this.showBar(wait < 0);
        this.mark(t);
        clearTimeout(this.jumpTimer);
        if (wait < 0) {
            return;
        }
        if (!wait) {
            this.jumpNow();
            return;
        }
        var self = this;
        this.jumpTimer = setTimeout(function () { self.jumpNow(); }, wait) as unknown as number;
    }

    /** Run the pending jump now (if any) */
    private jumpNow(): void {
        var to = this.target;
        if (to < 0) {
            return;
        }
        this.clearJump();
        this.jumpTo(to);
        // Aimed into a part skipped: it lands at the part's end, its marker and frame shown there (they stayed where it
        // was aimed, a next press counting from the end)
        if (this.landing && this.jumpedTo !== to) {
            this.mark(this.jumpedTo);
        }
        this.showBar();
    }

    /** Moves the playhead to `to` (s) now: the one way it is moved within a video, the viewer's jumps (aim, jumpNow:
     * with their marker, frame and info bar) and the player's own (a part skipped, a repeat's return to the start)
     * alike. The engine jumps (Engine.jump: onto a keyframe; with quick jumps a seek in a window of its own), the
     * watches for stalls, freezes and the line's speed start over, and until its picture moves there the jump counts
     * as landing. past: a part was skipped up to `to` (Engine.jump: never a landing before it); a jump into a part
     * still to skip is that part's skip at once (one jump, none of the part shown). from: where it jumps from, if not
     * the picture's time now (a jump to where it stands, read once: engine.ts jumpTarget's to === from) */
    private jumpTo(to: number, past?: boolean, from?: number): void {
        // (a playback that jumped tells nothing of a refusal point it went past: guestCutPassed)
        if (this.tries) {
            this.tries.jumped = true;
        }
        var into = past ? -1 : segmentAt(this.segments, to, this.skipped);
        if (into >= 0) {
            this.skip(into);
            return;
        }
        this.stalls.reset();
        this.freezes.reset();
        this.auto.reset(Date.now());
        // Its frame and marker stay until the picture moves there (the TV takes ~1.5 s), not the old frame frozen alone
        this.landing = true;
        this.jumpedTo = to;
        clearTimeout(this.landTimer);
        var self = this;
        this.landTimer = setTimeout(function () { self.land(); }, LAND_MAX_MS) as unknown as number;
        this.hideNotices();
        // (a handover waiting for a segment's end, the jump past what is loaded: made now, the segment is of no use any
        // more, and the guest's engine might ask at a place where its media is refused. Past a part, what is loaded may
        // begin on the keyframe a little after its end: engine.ts landingBetween)
        if (this.prepared && this.prepared.wait && !lineDown() && bufferedEnd(bufferedOf(this.video), to, past ? LOSS_MAX_S : undefined) <= to) {
            this.handOverPrepared(true, true);
        }
        if (this.engine) {
            this.jumping = true;
            this.engine.jump(to, from === undefined ? timeOf(this.video) : from, past);
        } else if (this.want) {
            // (its way failed as the press waited for the next one, other streams asked: they start there)
            this.want.t = to;
        }
        // No seek made (already there, or at the live head): nothing to wait for
        if (!this.video.seeking && !this.seekPending()) {
            this.jumping = false;
            this.land();
        }
    }

    /** A jump landed (or waited LAND_MAX_MS): its frame and marker go, unless a press aims anew meanwhile */
    private land(): void {
        clearTimeout(this.landTimer);
        this.landing = false;
        if (this.target < 0) {
            this.setMarker(-1);
        }
    }

    /** The engine's seek is still on its way (SABR waits for the media there before it moves the playhead) */
    private seekPending(): boolean {
        var e = this.engine;
        return !!e && !!e.seekTarget && e.seekTarget() >= 0;
    }

    /** The marker and the frame of a jump to t (s) */
    private mark(t: number): void {
        var span = this.liveSpan();
        // (the video's own length is a window's end while a jump's window is up: the engine's then)
        this.setMarker(span ? liveShare(t, span) : t / (this.windowLength() || durationOf(this.video)), t);
    }

    /** A jump still on its way that had no bar to be marked on (Clean picture): marked on the one a key just brought.
     * Asked once that shows: its tick may have landed the jump, and nothing would take the marker away again */
    private markAimed(): void {
        var to = this.aimedAt();
        if (to >= 0) {
            this.mark(to);
        }
    }

    /** The marker and the frame of a jump to t (s) on the bar that shows (share of the bar; under 0: none); with Clean
     * picture and no bar, none */
    private setMarker(share: number, t = -1): void {
        if (share >= 0 && !this.watch.shown && this.clean()) {
            share = -1;
        }
        this.osd.setMarker(share);
        this.watch.setMarker(share);
        // The frame where a pending jump lands, over the bar that shows; the info bar's channel and title hidden
        // meanwhile (the box stands where they are)
        this.osdSeek.hide();
        this.watch.seek.hide();
        if (share >= 0) {
            // YouTube's "Most replayed" label where it shows it
            var label = this.replays && this.replays.label;
            var named = label && t >= label.from && t <= label.to ? label.text : '';
            (this.watch.shown ? this.watch.seek : this.osdSeek).show(t, this.length(), named);
        }
        toggleClass(this.el, 'by-player--seeking', share >= 0 && !this.watch.shown && this.osdSeek.ready);
    }

    /** Down: the watch page, or first the playlist the video plays from as Settings › Playlist in the player says (a
     * strip, or the list at the side without the focus) */
    private down(): void {
        var list = this.listNow;
        var way = prefs().listDown;
        if (list && (way === 'strip' || way === 'side')) {
            this.osd.hide();
            this.listPanel.open(way, list, (this.want as Want).id, way === 'strip');
        } else {
            this.openWatch();
        }
    }

    /** The watch page's Playlist button: the list at the side, with the focus in it (it closes back to the page) */
    private openList(): void {
        var list = this.listNow;
        if (list) {
            this.watch.hide();
            this.listPanel.open('side', list, (this.want as Want).id, true, true);
        }
    }

    /** The queue or its playlist changed while a video plays (a phone's queue begun, grown or sent anew: cast.ts): the
     * watch page's row and button follow (the list at the side and Down read listNow as they open) */
    queueChanged(): void {
        this.watch.setPlaylist(this.listNow);
    }

    /** The playlist the video plays from: its queue's, while the video is the queue's (not a related one played after
     * it); null: none */
    private get listNow(): PlaylistInfo | null {
        var q = this.queue;
        return q && q.playlist && this.want && q.ids[q.at] === this.want.id ? q.playlist : null;
    }

    /** The picture narrower beside the playlist at the side (width: its width), or as before (0: the live chat places it
     * again where it is beside it) */
    private room(width: number): void {
        var room = this.besideRoom = width ? { left: 0, top: 0, width: LAYOUT_WIDTH - width, height: LAYOUT_HEIGHT } : null;
        this.pictures.forEach(function (picture) {
            var s = picture.style;
            s.left = s.top = '';
            s.width = room ? room.width + 'px' : '';
            s.height = room ? room.height + 'px' : '';
        });
        // (the video fitted in the room: refit, by the chat where it places them again)
        if (width) {
            this.refit();
        } else {
            this.chat.placePictures();
        }
    }

    /** Plays video, one of the playlist's (its strip, side list or row): the queue goes on from it */
    private playFromList(video: Video): void {
        var q = this.queue;
        this.switchTo(video, !(q && q.goTo(video.id)));
    }

    /** Open the watch page over the video (requesting its details if needed) */
    private openWatch(): void {
        var clean = this.clean();
        this.listPanel.close();
        this.osd.hide();
        // The watch page shows its own under the title
        this.hideNotices();
        this.askInfo();
        this.watch.show();
        if (clean) {
            this.markAimed();
        }
        if (this.layLater()) {
            this.onChange();
        }
    }

    /** Previous (remote or phone): restart this video if it has played a while, else the previous one in the queue,
     * else the one played before. zap (channel down): always the previous video, if any. */
    previous(zap?: boolean): void {
        if (this.shortsOn) {
            this.shorts.step(-1, false);
            return;
        }
        var late = !zap && timeOf(this.video) > RESTART_AFTER_S;
        // Back through the queue only while the queue's current video plays
        var q = this.queue;
        var queued = late || !q || !this.want || q.ids[q.at] !== this.want.id ? null : q.previous();
        var was = queued || late ? null : this.before.pop();
        if (queued) {
            this.switchTo(queued, false);
        } else if (was) {
            this.start(was);
        } else if (!zap) {
            this.restart();
        }
    }

    /** A setting that decides what is kept of the video's formats was changed in the player (HDR, Super resolution):
     * its formats as the settings now keep them (reread: nothing asked, every format the TV plays is in its streams),
     * and the one a start would take among them played, as a quality picked there (pickQuality). In the same kind
     * (Super resolution: the same codec and range) the picture is switched in place, playing on with no stop, the
     * other copy there some seconds later, as soon as the TV allows. Another kind (HDR: this TV sets its picture's
     * range as a pipeline starts and keeps it whatever comes after, measured 2026-11-25: HDR put into a playing SDR
     * pipeline plays on, grey and flat, the TV still in SDR; SDR into an HDR one stays in HDR) needs a pipeline of its
     * own: the video is started anew there where it is, and plays (a paused one too: what the switch did is seen).
     * The watch page and the settings open on it stay, as the viewer left them; the audio
     * track, the subtitles and repeat too. Streams still on their way are read under the settings as they come. */
    private anew(): void {
        var want = this.want;
        var s = this.streams;
        var playing = this.format;
        if (!want || !s || !playing || !reread(s)) {
            return;
        }
        // (what a start takes is Auto's: a quality picked before is not kept through the switch)
        want.picked = undefined;
        var fresh = startFormats(s);
        var f = fresh && fresh.video;
        note('anew', want.id + ' at ' + this.position().toFixed(1) + ' (' + (prefs().hdr ? 'HDR on' : 'HDR off') + ', ' +
            (prefs().upscaled ? 'upscaled on' : 'upscaled off') + '): ' + playing.itag + ' -> ' + (f ? f.itag : 'none'));
        if (!f || f === playing) {
            return;
        }
        if (!this.switchInPlace(f, kindOf(f.mime) === kindOf(playing.mime))) {
            // (it plays from there, a paused one too: what the switch did is seen)
            this.playSoon(f, false, true);
        }
        this.onChange();
    }

    /** f switched in place where that can be: the playing kind (same), a moving picture, an engine that switches, and
     * no pick still to be played (playSoon). False: not done, f needs a start of its own. */
    private switchInPlace(f: Format, same: boolean): boolean {
        var engine = this.engine;
        if (!same || !this.moving || !engine || !engine.switchVideo || engine.switches && !engine.switches(f) || this.soonFrom) {
            return false;
        }
        engine.switchVideo(f, QUALITY_SWITCH_S, true);
        this.format = f;
        return true;
    }

    /** f played where the video is, in a pipeline of its own (another codec or range than the one playing), for a
     * line picked in the player's settings: after the frame that shows what the line did (the switch flipped, the list
     * closed). Leaving the old pipeline holds this thread while the TV lets it go (0.2-1.0 s on the 2017 TV,
     * 2026-11-25): at the key, the panel stood as it was for that long, the press seeming lost. The format counts as
     * the video's from now (the settings name it; Auto's steps and picks in place wait: soonFrom); a later pick replaces
     * one still to come, one back to the format the engine plays gives it up with nothing started. With no engine
     * yet (the start's streams in, its first format still to play: load) it is played at once: that start's own turn
     * would play the format it had, and this one be lost. again: f is the format playing, started again for a sound
     * of another type. plays: a paused video plays from this start on; it is held no longer only once the start is
     * made (a pick given up leaves a paused video held), and starts where it stands, not on the nearer keyframe. */
    private playSoon(f: Format, again?: boolean, plays?: boolean): void {
        var self = this;
        var want = this.want;
        var asked = ++this.soonAsked;
        this.soonFrom = this.soonFrom || this.format;
        this.format = f;
        if (!again && f === this.soonFrom && this.engine) {
            this.soonFrom = null;
            return;
        }
        if (!this.engine) {
            this.held = this.held && !plays;
            this.playFormat(f, this.position());
            return;
        }
        afterFrame(function () {
            // (a later pick, or a start, is in its place)
            if (asked !== self.soonAsked || !want || self.want !== want) {
                return;
            }
            // (new URLs taken in place within the frame, renewInPlace: the engine's format became the video's again; the
            // pick is played from the list they came with, or given up where that has it no more. Left as it was, the
            // pick was lost and soonFrom stayed: Auto's steps and picks in place off for the rest of the video)
            var s = self.streams;
            var pick = self.format === f ? f : s ? sameIn(s.videos, f.itag, f.lmt) : null;
            if (!pick) {
                self.soonFrom = null;
                return;
            }
            // (on the nearer keyframe where its picture runs meanwhile; a paused one where it stands)
            var near = self.moving && !self.held;
            self.held = self.held && !plays;
            self.playFormat(pick, self.position(), near);
        });
    }

    /** Restart this video (SponsorBlock segments are skipped again): a jump to its start as the remote's (seekTo) */
    private restart(): void {
        this.skipped = {};
        this.seekTo(0);
    }

    /** Next (remote or phone): the next in the queue, else YouTube's next video */
    next(): void {
        if (this.shortsOn) {
            this.shorts.step(1, false);
            return;
        }
        var video = this.following(true);
        if (video) {
            this.playNext(video);
        }
    }

    /** What Autoplay plays after this video (null: the queue goes on, repeat, Autoplay off, or none known) */
    get autoplayNext(): Video | null {
        return this.loop || this.queue && this.queue.peek() ? null : this.following(false);
    }

    /** What plays after this video: the queue's next (always: it was asked for), else YouTube's (asked: Next or its
     * button; at the end only with Autoplay on); null: none */
    private following(asked: boolean): Video | null {
        return this.queue && this.queue.peek() || (asked || prefs().autoplay ? this.watch.upcoming() : null);
    }

    /** A music video that may be its cover standing still (player/still-cover.ts: once a video, kept in its streams;
     * nothing while Settings › Still music videos is off): its frames read once it moves, and the song screen shown over
     * it if they stand still. Not a Short (its own screen shows it, the song screen would cover it) */
    private checkStill(): void {
        var s = this.streams;
        var want = this.want;
        var self = this;
        if (!s || !want || want.shorts || !this.song) {
            return;
        }
        // (this video read already, its streams come since without it: a renewal in place: not read again)
        if (s.still === undefined && want.still !== undefined) {
            s.still = want.still;
        }
        var id = want.id;
        var read: Streams = s;
        var of: Want = want;
        stillCover(read, id, function (still) {
            // (read: the video's, whatever streams of it come next; not while another start's reading is still out)
            if (typeof read.still === 'boolean') {
                of.still = read.still;
            }
            // (on the streams in hand: those read, or this video's come meanwhile, which showMusic gives the verdict)
            if (still && self.want === of && self.streams) {
                self.showMusic(self.streams, id);
            }
        });
    }

    /** What plays at this video's end: a playlist's next as Settings › Next in a playlist says (off: none), else the
     * queue's, or YouTube's with Autoplay on */
    private atEnd(): Video | null {
        return this.listNext() && prefs().listNext < 0 ? null : this.following(false);
    }

    /** How long Up next counts before the next video plays at the end (0: at once): a playlist's own, else Autoplay's */
    private endWait(): number {
        return this.listNext() ? prefs().listNext : prefs().autoplayWait;
    }

    /** A playlist's next video is due at the end (its queue goes on) */
    private listNext(): boolean {
        return !!this.queue && !!this.queue.playlist && !!this.queue.peek();
    }

    /** Up next's video while it counts down (null: none) */
    get upNextVideo(): Video | null {
        return this.upNext.counting;
    }

    /** At the end: replay (repeat), else the queue's next, else YouTube's with Autoplay on (at once, or after "Up
     * next"; none: close). anew: the engine's pipeline is gone (a media error: endsEarly), a replay starts anew */
    private ended(anew?: boolean): void {
        clearTimeout(this.endTimer);
        // Counting down already (an end found by the stuck-end check, then the pipeline's own)
        if (this.upNext.counting) {
            return;
        }
        // A Short that plays once: the next one (none, or something open over it: it plays again)
        var replay = this.loop;
        if (this.shortsOn && !replay) {
            if (this.shorts.ended()) {
                return;
            }
            replay = true;
        }
        // Its comments or the side panel open (the description, Save...): the video waits on its last frame until they
        // close, then the end goes on as set (endGoesOn), not taken from under the viewer reading them (a viewer's wish)
        if (!replay && this.want && this.watchPage && this.watchPage.reading) {
            // (paused there: one found stuck at its end still plays, and its stall watch would load it anew meanwhile)
            if (!this.video.paused) {
                this.video.pause();
            }
            this.endHeld = { want: this.want, t: timeOf(this.video), anew: !!anew };
            return;
        }
        this.endLength = this.windowLength() || lengthOf(this.video);
        // (Up next's card shows, not under the playlist)
        this.listPanel.close();
        var next = this.atEnd();
        var wait = this.endWait();
        if (replay && this.format) {
            // Repeat: a jump to the start in place (the buffer refills from there), past a part skipped there; the
            // player's own SABR engine and a live stream start anew, and webOS 1-2, which takes nothing more once told
            // the end (engine.ts endFar), but where all of it is still held
            this.skipped = {};
            var from = this.pastSkipped(0);
            if (!anew && this.engine && !(this.engine instanceof SabrEngine) && !liveOf(this.engine) &&
                (!oldEngine() || bufferedEnd(bufferedOf(this.video), from) > this.endLength - 1)) {
                this.jumpTo(from, true);
                playVideo(this.video);
            } else {
                this.playFormat(this.format, from);
            }
        } else if (next && !wait) {
            // No wait (Settings): no "Up next"
            this.endOffered = next;
            this.playNext(next);
        } else if (next) {
            this.watch.hide();
            this.osd.hide();
            this.endOffered = next;
            this.upNext.show(next, wait);
            // (loaded paused hidden as a video loaded ahead is: not where the device does not take that)
            if (hiddenAheadOk()) {
                this.prime(next);
            }
            this.onChange();
        } else {
            this.stop();
        }
    }

    /** What was read over the video closed (its comments, the side panel): an end that waited for it goes on as set
     * (ended), where the video still stands at that end (not played on or moved back meanwhile, not another video) */
    private endGoesOn(): void {
        var held = this.endHeld;
        if (held && !(this.watchPage as WatchPage).reading) {
            this.endHeld = null;
            var v = this.video;
            if (held.want === this.want && (v.paused || v.ended) && timeOf(v) >= held.t - 1) {
                this.ended(held.anew);
            }
        }
    }

    /** Play the next video: the queue's moves the queue on (Previous walks it back), YouTube's is remembered for
     * Previous */
    private playNext(video: Video): void {
        var q = this.queue;
        var queued = q && q.peek();
        if (q && queued && queued.id === video.id) {
            q.next();
            this.switchTo(video, false);
        } else {
            this.switchTo(video, true);
        }
    }

    /** Play another video in place of this one, from YouTube's resume point. remember: Previous returns here with its
     * details kept (not for queue moves, which Previous walks itself); standIn: in place of an ended live stream. Hides
     * the watch page. */
    private switchTo(video: Video, remember: boolean, standIn?: boolean): void {
        // (an end held for the comments is this one's: not to go on as the page hides for the next)
        this.endHeld = null;
        var was = this.want;
        if (was && remember) {
            this.before.push({ id: was.id, title: (this.streams && this.streams.title) || was.title, channel: was.channel, t: 0, picture: was.picture, info: this.detailsNow() });
            this.before = this.before.slice(-BEFORE_MAX);
            // Details (related videos, YouTube's commands: ~100 KB) kept for the last few only; older ones asked again
            var older = this.before[this.before.length - 1 - BEFORE_DETAILS];
            if (older) {
                older.info = undefined;
            }
        }
        this.watch.hide();
        this.start({ id: video.id, title: video.title, channel: video.channel, t: video.start || 0, picture: startPicture(video), standIn: standIn });
    }

    /** Start want from want.t: release the previous video, fetch the streams, then play. With the app in the background
     * (a phone's video, its Play after Back), it starts once the app returns (visibility): nothing is played unseen on
     * the decoder given to the app in front */
    private start(want: Want): void {
        if (document.hidden) {
            this.away = want;
            this.awayHeld = false;
            return;
        }
        this.takeVolume();
        // Take over a playing preview of it (where it plays: a resume point elsewhere is started at instead, its streams and
        // pipeline at hand), or Up next's or a closed video loaded paused
        var peek = this.peekTaken(want.id, want.shorts) && (!want.t || Math.abs(timeOf(this.video) - want.t) <= PEEK_NEAR_S) ? this.peek : null;
        var primed = this.primedFor(want);
        var ahead = primed && primed.kind === 'ahead' ? primed : null;
        var taken = peek || primed;
        // (not all decoded yet: as a start, with its loading sign and its give-up)
        var waiting = !!taken && this.video.readyState < 3;
        note('start', want.id + (peek ? ' (its preview taken over)' : primed ? ' (its ' + primed.kind + ' video taken)' : '') +
            (this.peek && !peek ? '; preview of ' + this.peek.id + ' on' : '') + (this.primed && !primed ? '; ' + this.primed.kind + ' ' + this.primed.id + ' kept' : ''));
        // What plays now (the video before, a preview of another) on a pipeline this start's formats cannot use, and
        // those formats known already (its streams at hand): that pipeline is let go as it plays, not paused and
        // kept first for the new engine to tear down (the TV's full second, half the time: pipeline.ts leaveFor)
        // (only where something plays on a pipeline: else there is nothing to leave, and nothing is read for it; as
        // load picks them, firstOf; not from a list the other method's may replace, shortOf)
        var known = taken || this.video.paused || !pictureKind() ? null : streamsNow(want.id, want.t);
        var first = known && !shortOf(known) ? firstOf(known, want.itag, want.audioId) : null;
        if (first && first.video && first.track) {
            leaveFor(this.video, [first.video.mime, audioOf(first.track).mime]);
        }
        if (peek) {
            this.peek = null;
            this.unpeek();
        } else {
            this.peekStop();
        }
        if (primed) {
            this.primed = null;
        }
        this.reset(!!taken);
        unleave();
        // (left playing by this start's stop, for formats of another kind: let go now, as it plays; this start's own
        // engine comes only with its streams, and until then it would play on unseen, its sound on)
        letGoLeft(this.video);
        // (a start that seeks first, known here, before its streams are: the kept pipeline's emptying makes no seek of
        // its own back to the start meanwhile, the TV gets the one seek: pipeline.ts seeksNext)
        if (want.t > 0 && !taken) {
            seeksNext();
        }
        this.aheadTold = this.firstTold = false;
        this.shortsMode(!!want.shorts);
        // (a video of its own, not the Shorts': the one they came from no longer to go back to)
        if (!want.shorts) {
            this.shortsFrom = null;
        }
        // (the last song's music screen does not stay over this video's start)
        if (this.song && this.song.showing && this.song.showing !== want.id) {
            this.showMusic(null, '');
        }
        this.want = want;
        want.peeked = !!peek;
        this.away = null;
        this.awayHeld = false;
        this.left = null;
        this.loadedFrom = primed ? primed.from : -1;
        this.held = this.signHeld = false;
        this.showed = {};
        // (a renewal for the previous video may still be on its way: it is not this start's; nor a room tried for it)
        this.tries = noTries();
        dropRoom();
        this.overAsking = false;
        this.overAskedAt = 0;
        this.overAsks = 0;
        this.overWhy = '';
        this.overDoubt = 0;
        this.overAskedPos = 0;
        this.overAskedOn = null;
        this.loop = !!want.loop;
        this.upNext.hide();
        // (the steps count from here: a preview taken over moves already, and its step would be counted from the start
        // before; a load sets the time anew as it asks for the streams)
        (window as any).__meetube.steps = {};
        this.askedAt = Date.now();
        var self = this;
        var asked = this.segmentsAsked = segments(want.id, prefs().skip);
        asked.then(function (list) {
            if (self.want === want) {
                self.segments = list;
                self.drawParts();
                self.skipAtStart(want);
            }
        });
        this.osd.setQuality(0, 0);
        this.taggedHeight = 0;
        // A returning video keeps its details (laid out once it moves, as asked ones); else they are asked for now,
        // beside the streams
        if (want.info) {
            this.infoAsked = true;
            this.infoLater = want.info;
        }
        // The player's texts and its watch page for this video, its details asked for. A start that asks for its
        // streams has them made in the next turn (laters): the streams' answer and the first video request go out
        // first, ~50 ms of this TV's thread sooner; the frame that shows the player comes after either way
        var texts = function (): void {
            if (self.want !== want) {
                return;
            }
            self.closeChapters(false);
            self.chapterRow.set([]);
            self.showKeys();
            self.barFor(want);
            self.watch.setPlaylist(self.listNow);
            self.watch.setVideo(want.id, want.title, want.channel);
            self.listPanel.close();
            self.askInfo();
            // (what waited for the page: laid out now where the start is held or the page shows)
            self.textsDue = false;
            if (self.laidOut() && self.layLater()) {
                self.onChange();
            }
            // (a Short shows no bar at its start, but one held: it stands as a paused Short does, its bar in the box)
            if (want.shorts && !self.held) {
                return;
            }
            // DeArrow's title for a video no tile asked it for (started from a phone, or the queue's next)
            if (dearrowOn() && !want.shorts) {
                dearrowWait([want], DEARROW_START_MS).then(function () {
                    if (self.want === want) {
                        var title = (self.streams && self.streams.title) || want.title;
                        self.osd.setTitle(dearrowTitle(want.id, title));
                        self.watch.setTitle(title);
                    }
                });
            }
            if (!self.clean()) {
                self.showOsd(false);
            }
            self.showHeld();
        };
        var later = this.textsDue = !taken;
        if (!later) {
            texts();
        }
        // Hide the previous video's loading sign (its channel picture is not this one's)
        this.filling.hide();
        // (the sign in force: the look's on top, else the account's own; Your logo with no logo chosen: the channel's
        // picture; a Short none: its own first frame is the first thing seen, as YouTube's)
        var sign = lookPart('startSign');
        var mine = sign === 'logo' && logo();
        this.loaderDone = sign === 'off' || !!taken && !waiting || !!want.shorts;
        this.signKind = taken ? 'ahead' : startKind;
        this.signAt = Date.now();
        // A spinner: at once (nothing to wait for), turning by itself until the picture comes (step); one turning
        // already turns on. Else the channel's picture, once it is known
        var spin = !this.loaderDone && isSpinner(sign);
        if (spin) {
            this.spinner.show(sign);
        } else {
            this.hideSpinner(0);
        }
        this.filling = mine ? this.logoLoader || (this.logoLoader = new FillLoader(this.el, false, true)) : this.loader;
        if (!this.loaderDone && mine) {
            // (Your logo: there already, filling from now)
            this.glide(mine, logoRound());
        } else if (!this.loaderDone && !spin) {
            var avatar = want.info && want.info.avatar || knownAvatar(want.channel);
            if (avatar) {
                this.glide(avatar);
            } else {
                this.channelLoader(want);
            }
        }
        this.view(true);
        if (later) {
            setTimeout(texts, 0);
        }
        if (taken) {
            // Loaded ahead: hidden until it plays (in ~0.25 s once decoded), its start picture meanwhile; Android's
            // screen at its rate
            if (ahead) {
                if (prefs().startPicture === 'tile' && !want.shorts) {
                    this.showPoster(want);
                }
                matchRate(ahead.video.fps);
                ahead.engine.hold(0);
            }
            this.adopt(taken);
            // (judged only when its video was ready at OK: one still decoding may take its time)
            if (ahead && !waiting && android()) {
                this.checkAhead();
            }
            if (ahead || waiting) {
                // As a start: the ladder's next step if it does not play; its frame there (decoded, it plays first)
                this.watchStart();
                if (ahead && waiting && prefs().startPicture === 'frame' && !want.shorts) {
                    this.showFrame(ahead.streams.storyboard, ahead.at);
                }
            }
            if (primed) {
                playVideo(this.video);
            }
        } else {
            // Hidden while the streams load, so the previous video's last frame does not show; meanwhile its tile's
            // picture (or its frame there once the streams are in: load)
            this.video.style.display = 'none';
            if (prefs().startPicture === 'tile' && !want.shorts) {
                this.showPoster(want);
            }
            this.load();
        }
        // (the bar up as a start waits a turn for its texts: the bar's own now, its streams asked first, so the video
        // before's title and length do not stand there that turn)
        if (later && this.osd.shown) {
            this.barFor(want);
        }
        this.onChange();
    }

    /** The video loaded paused that a start of want takes over (null: none, and it is dropped): want's own, not in a
     * format the settings no longer keep (another account's, or HDR or Super resolution changed since), only where this
     * start wants it: from where it was asked or left, within a second (a playlist's From the start, a phone's time and
     * any start elsewhere load anew there; Up next's own start asks where its load was asked); one loaded ahead only in
     * its own formats; not one laid out at a pace other than its start's (paced) */
    private primedFor(want: Want): Primed | null {
        // (its video alone is tested: a Primed's target is its video, as leave and loadPaused make one; only a preview's
        // differs, and a preview is never kept as one)
        var primed = this.primed && this.primed.id === want.id && keeps(this.primed.streams, this.primed.video) &&
            this.paced(want.id, this.primed.streams, want.shorts) ? this.primed : null;
        if (primed && (Math.abs(want.t - primed.at) > 1 || primed.kind === 'ahead' && (want.itag || want.audioId))) {
            return null;
        }
        // (the sound it goes on with, of the type its buffer holds: Settings' sound changed while it waited, Settings ›
        // Audio codec, named one of another type, adopt took it unchecked: the player named a sound other than played,
        // an in-place switch compared with it, a decoder failure blamed it. The video closed goes on in its type while
        // Settings' sound is as it was left, as a handover keeps it; one not started yet, loaded ahead or Up next's,
        // is not taken: it starts in the new one)
        if (primed) {
            var sound = primedSound(primed);
            if (sound === null) {
                return null;
            }
            primed.sound = sound;
        }
        return primed;
    }

    /** Load Up next's video paused during the countdown (the decoder is free once the video ended), as a start would:
     * past a skip segment at its start */
    private prime(video: Video): void {
        var self = this;
        var gen = this.gen;
        var at = video.start || 0;
        startOf(playableStreams(video.id, signedInFirst(), undefined, at), video.id, at).then(function (start) {
            var s = start.streams;
            var f = start.formats;
            // (nor one to play at a pace other than the one in force, the video before's: its formats were picked and
            // its media would be laid out at that pace; the start after the countdown sets its own, load. Within 1 %,
            // as repace)
            if (gen !== self.gen || !f || !self.upNext.counting || self.primed || !self.paced(video.id, s)) {
                return;
            }
            // Release the ended video and show its thumbnail (the next video stays hidden until it plays). Keep its
            // position: currentTime becomes the next video's, but the background and a phone need this one's
            if (self.want) {
                self.want.t = timeOf(self.video);
                self.showPoster(self.want);
            }
            self.video.style.display = 'none';
            self.subtitleView.show(null);
            self.moving = false;
            if (self.engine) {
                self.engine.stop();
                self.engine = null;
            }
            self.loadPaused(video.id, s, f, 'next', video.start || 0, start.t);
        }, function () { return undefined; });
    }

    /** Video id's formats f begin to load paused into the element as the video kept for a start (kind: ahead, ready;
     * next, prime), asked from at and loaded from from; the engine is returned */
    private loadPaused(id: string, s: Streams, f: StartFormats, kind: 'next' | 'ahead', at: number, from: number): Engine {
        var self = this;
        this.loads(id);
        var engine: Engine = engineFor(this.video, s, function (why) { self.engineFailed(engine, why); });
        this.primed = { id: id, streams: s, video: f.video, target: f.video, audio: f.track, engine: engine, kind: kind, at: at, from: from };
        // (past a part at its start: landed past it, as a start's, playFormat)
        engine.past = from !== at;
        engine.load(f.video, f.audio, from);
        return engine;
    }

    /** Show the video's tile picture (in the browser's cache), else its thumbnail, full screen until a video moves or
     * the player closes (not its last frame: the TV's video plane cannot be copied, a canvas gets black). Painted during
     * a start, it makes the TV's first frame ~0.1 s later */
    private showPoster(want: Want): void {
        this.hidePoster();
        setPicture(this.poster, want.picture || dearrowPicture(want.id, thumbnail(want.id)), want.picture ? thumbnail(want.id) : thumbnailFallback(want.id));
        setShown(this.poster, true);
    }

    /** A start's frame where it starts (Settings › Start picture), from the storyboard's sharpest level (blurry: it is
     * small), fitted to the screen as the video will be; shown once its sheet is in, if the start has not played yet.
     * Over the picture on screen (over: coverAnew), for the starts after it that the same video's way out takes (its
     * load, the other way's), until one of them shows (uncoverOnMove) */
    private showFrame(sb: Storyboard | null, t: number, over?: boolean): void {
        if (!sb) {
            return;
        }
        var f = storyboardFrame(sb, t);
        var gen = this.frameFor = this.gen;
        var want = this.want;
        var self = this;
        // (one sheet at a time: a later start's cancels an earlier one's)
        this.sheet.onload = function () {
            if (gen !== self.frameFor || (over ? self.want !== want : gen !== self.gen || self.video.style.display !== 'none')) {
                return;
            }
            paintFrame(self.frame.style, sb, f, LAYOUT_WIDTH, LAYOUT_HEIGHT, Math.min(LAYOUT_WIDTH / sb.w, LAYOUT_HEIGHT / sb.h), true);
            setShown(self.frame, true);
        };
        this.sheet.src = f.url;
    }

    /** The ladder starts the picture on screen anew where it stood (want.t; new streams, the other way, another key
     * system: failed): from the old engine's stop, whose pipeline is emptied, to the new start's picture moving, the
     * streams asked anew first, the screen had no picture (on the TV 2026-12-08 a switch of ways 3.7 s, a guest's
     * refused, lab/switch_seamless.mjs). Covered as a start is, by its own pictures over the element: the frame where
     * it stood (its streams' storyboard, s; the element left displayed meanwhile, the TV's video plane keeping its last
     * picture until the sheet is in), else the tile's picture where Settings start with it; they fade as the new
     * picture moves (uncoverOnMove). Not where nothing is displayed (a start that never showed has its own cover up),
     * nor a live stream's (no frame where it stood: its picture stands as before), nor a Short's (its picture in its
     * box: the covers are the full screen's, as no start covers one), nor where Settings start with no picture ('none':
     * nothing under the sign until the video moves, here too) */
    private coverAnew(s: Streams | null, want: Want): void {
        if (!s || s.live || want.shorts || this.video.style.display === 'none' || prefs().startPicture === 'none') {
            return;
        }
        if (s.storyboard) {
            this.hidePoster();
            this.showFrame(s.storyboard, want.t, true);
        } else if (prefs().startPicture === 'tile') {
            this.showPoster(want);
        }
    }

    /** Plays hidden and muted up to t (hideUntil), then shows as a start does; a jump meanwhile shows it at once. Its
     * end is watched for once it plays (hideWatch) */
    private hide(t: number): void {
        this.hideUntil = t;
        this.hideMuted = this.video.muted;
        this.video.muted = true;
    }

    /** The hidden start's end watched for, set at the element's 'playing' (and at a time update that finds it playing
     * unwatched) where it is not running; finer than the time updates: the picture shows within 40 ms of it; once
     * moving, not by a kept pipeline's old time. It stops itself where the element is paused (it cannot reach the end;
     * a jump made meanwhile is seen at the first look after Play), and as the start shows (unhide) */
    private hideWatch(): void {
        if (this.hideTimer || !this.hideUntil) {
            return;
        }
        var self = this;
        var v = this.video;
        this.hideTimer = setInterval(function () {
            if (v.paused) {
                self.restHide();
            } else if (self.moving && timeOf(v) >= self.hideUntil - 0.04 && !v.seeking || self.target >= 0 || self.landing) {
                self.unhide(true);
            }
        }, 40) as unknown as number;
    }

    /** The hidden start's watch stopped (hideWatch) */
    private restHide(): void {
        clearInterval(this.hideTimer);
        this.hideTimer = 0;
    }

    /** The end of the parts to skip that a start from t would show the tail of (0: none): begun on the keyframe
     * before t, up to LEAD_S before it, a part ending in that stretch is in it (one just skipped, t its end; one t
     * lies a little after). The engine is told (Engine.past) and lands past it where it can; where it begins on that
     * keyframe all the same, the stretch is played through hidden (hide). Those parts are marked skipped: passed
     * already, they are not skipped again by a jump out of the lead-in */
    private leadIn(t: number): number {
        var list = this.segments;
        var end = 0;
        for (var i = 0; i < list.length; i++) {
            var s = list[i];
            if (s.end <= t && s.end > t - LEAD_S) {
                this.skipped[i] = true;
                end = Math.max(end, s.end);
            }
        }
        return end;
    }

    /** The segments arrived during want's start, its engine loaded from loadedFrom (a video taken over as it was loaded
     * paused too: ready, prime): a segment it starts in skipped right away (its notice), by starting anew past it (its
     * streams and pipeline at hand: ~1 s, where a seek during a start costs this TV ~4 s); else one just before where
     * it was loaded, whose tail its lead-in would show, played hidden (as playFormat's own, which came before them),
     * where nothing of it shows yet */
    private skipAtStart(want: Want): void {
        var from = this.loadedFrom;
        if (this.moving || from < 0 || !this.engine || !this.format) {
            return;
        }
        var past = this.pastSkipped(want.t);
        if (past !== want.t && past > from) {
            note('skip at the start', 'started anew at ' + past.toFixed(1));
            this.playFormat(this.format, past);
        } else if (!this.hideUntil && this.video.style.display === 'none') {
            this.hideLead(from);
        }
    }

    /** A start from t whose lead-in holds a part's tail (leadIn) plays hidden and muted up to that part's end */
    private hideLead(t: number): void {
        var end = this.leadIn(t);
        if (end) {
            this.hide(end);
        }
    }

    /** Whether the video's picture is up: it moves, and not hidden up to a skipped part's end (hide) */
    private pictureUp(): boolean {
        return this.moving && !this.hideUntil;
    }

    /** Hidden no longer (shown: as a start's picture is once it plays) */
    private unhide(shown: boolean): void {
        if (!this.hideUntil) {
            return;
        }
        this.restHide();
        this.hideUntil = 0;
        this.video.muted = this.hideMuted;
        if (shown && !this.video.paused) {
            this.step('playing', true);
            this.shows();
        }
    }

    /** The video is displayed, as it plays: its picture over it until it moves, and a preview's page told, once (a
     * channel's banner gave way at the preview's start, some 0.3 to 0.4 s before its video showed on the TV: its place
     * dark meanwhile; measured 2026-11-25) */
    private shows(): void {
        this.video.style.display = '';
        this.uncoverOnMove();
        var began = this.peekBegan;
        if (began) {
            this.peekBegan = null;
            began();
        }
    }

    /** Video id begins to load into the element: the shape the element holds, the video's before it (also one loaded
     * ahead and never shown), is noted; not where id's engine only starts over before it has shown (late skip
     * segments, a pick during the start, a retry: the element's size is its own by then) */
    private loads(id: string): void {
        if (id !== this.shapeFor) {
            this.shapeFor = id;
            this.shapeWas = shapeOf(this.video);
        }
    }

    /** The video shows: the picture over it (a preview's shown now) fades out once its time moves COVER_MOVE_S from the
     * last jump (not a small step back: the TV's clock put right), so only playing on moves it; a fade under way goes on */
    private uncoverOnMove(): void {
        this.frameFor = -1;
        var poster = !!this.poster.getAttribute('src');
        if (!poster && !this.frame.style.backgroundImage || this.coverOut) {
            return;
        }
        clearInterval(this.coverTimer);
        if (poster) {
            setShown(this.poster, true);
        }
        var v = this.video;
        var from = timeOf(v);
        var last = from;
        var self = this;
        // (Android shows a new video in its own shape at once; a load after this one has shown reads the shape anew)
        var was = android() ? 0 : this.shapeWas;
        this.shapeFor = '';
        var shown = Date.now();
        this.coverTimer = setInterval(function () {
            // Paused before it moved: watched again once it plays (the 'playing' listener)
            if (v.paused) {
                clearInterval(self.coverTimer);
                return;
            }
            var t = timeOf(v);
            from = v.seeking || Math.abs(t - last) > 1 ? t : Math.min(from, t);
            last = t;
            if (t <= from + COVER_MOVE_S) {
                return;
            }
            // (after a video of another shape: not before the TV shows this one in its own)
            var now = shapeOf(v);
            if (!(was && now && Math.abs(now / was - 1) > SAME_SHAPE) || Date.now() - shown >= COVER_SHAPE_MS) {
                clearInterval(self.coverTimer);
                self.fadeCover(true);
                self.coverTimer = setTimeout(function () { self.hidePoster(); }, COVER_FADE_MS) as unknown as number;
            }
        }, 50) as unknown as number;
    }

    /** A song's screen over its picture (song-screen.ts; another video's: none), in the style and over the background
     * Settings › Screens chose; the style while the player shows (none while hidden, where its animations would run on
     * unseen: view gives it back as the player shows again) */
    private showMusic(s: Streams | null, id: string): void {
        // (a player made without its page: nothing to show it in)
        if (this.song) {
            // (this video's streams anew, as a renewal, the account's fuller list or a sound's restart bring them: its
            // picture as it was read, so its song screen stays and its frames are not read again: checkStill)
            var want = this.want;
            if (s && s.still === undefined && want && want.id === id && want.still !== undefined) {
                s.still = want.still;
            }
            this.song.show(s, id, this.shown ? prefs().songScreen : '', prefs().songBackground);
        }
    }

    /** The pictures over the video gone, and let go too (a decoded picture kept through the video costs the TV's short
     * memory) */
    private hidePoster(): void {
        // (an interval or a timeout: one list of timers)
        clearInterval(this.coverTimer);
        this.fadeCover(false);
        this.frameFor = -1;
        setShown(this.poster, false);
        setShown(this.frame, false);
        toggleClass(this.poster, 'by-player-poster--round', false);
        this.poster.onerror = this.poster.onload = null;
        this.poster.removeAttribute('src');
        this.frame.style.backgroundImage = '';
        this.sheet.onload = null;
        this.sheet.removeAttribute('src');
    }

    /** The picture over the video fading out, or back */
    private fadeCover(out: boolean): void {
        this.coverOut = out;
        toggleClass(this.poster, 'by-player-cover--out', out);
        toggleClass(this.frame, 'by-player-cover--out', out);
    }

    /** An engine failed, routed by whose it is (an engine moves between them: a preview taken over, a video kept after
     * Back): the playing one's tries the next way; a preview stops; a kept or primed one is let go (not taken over dead) */
    private engineFailed(engine: Engine, why: string): void {
        if (engine === this.engine) {
            this.failed(why);
        } else if (this.peek && this.peek.engine === engine) {
            this.peekStop();
            this.peekEnded(false);
        } else if (this.primed && this.primed.engine === engine) {
            this.dropPrimed();
        }
    }

    /** Release the primed video (Cancel, another start, close) */
    private dropPrimed(): void {
        var primed = this.primed;
        if (primed) {
            note('dropped', primed.kind + ' ' + primed.id);
            this.primed = null;
            primed.engine.stop();
        }
    }

    /** Take over a playing video: its streams, format, audio and engine become the player's, then it switches in place
     * to the target format (same codec) */
    private adopt(taken: Taken): void {
        var want = this.want as Want;
        var s = taken.streams;
        this.gen++;
        this.moving = false;
        clearTimeout(this.startTimer);
        this.step('streams');
        this.streams = s;
        // (asked ahead of this start, a guest's way refused by the bot check then: learned now that the video is played)
        startedAhead(s);
        // (the script held or let go by this video's way, as at a start: playFormat is not come through here)
        this.holdsScript();
        this.audioTrack = taken.audio;
        this.soundKept = taken.sound || '';
        this.engine = taken.engine;
        this.skipsFor(taken.engine);
        this.format = taken.video;
        // (the preview's format, which plays on until the switch to the target comes: a switch for a rate's trial)
        this.rateTrial.seen = taken.video.itag;
        this.rateTrial.seenGen = this.gen;
        // (its box before it shows: the video before it may have left one of another shape)
        this.fit(taken.video.width, taken.video.height);
        // (the speed it starts at, as load's: its pace the one it was laid out at, start)
        this.startOnce(want, s);
        this.showDetails(s, want);
        if (taken.target.itag !== taken.video.itag && taken.engine.switchVideo) {
            taken.engine.switchVideo(taken.target, TAKEOVER_SWITCH_S, true);
            this.format = taken.target;
        }
        // (the quality tag shows the picture playing, drawn anew at the next tick: a playing preview may have had it
        // drawn already at the start's showOsd, before its format and streams were the player's, and at the same
        // height it was not drawn again: no codec, frame rate or SABR)
        this.taggedHeight = 0;
        dropAhead(true);
        this.takeCaption(captionFor(s, want), want);
    }

    /** The streams s came for want (load): subtitles that show stay, through a retry or a renewal, unless a phone chose a
     * language meanwhile (Want.captionLanguage); else those captionFor finds (takeCaption) */
    private captionsCame(s: Streams, want: Want): void {
        if (!this.caption || want.captionLanguage) {
            this.takeCaption(captionFor(s, want), want);
        }
    }

    /** The subtitles a start found for want (load, adopt: captionFor) set; none: Off, kept with the video, should it
     * return once Settings name a language (written alone where none show: nothing to take down) */
    private takeCaption(c: Caption | null, want: Want): void {
        if (c || this.caption) {
            this.setCaption(c);
        } else {
            want.caption = '';
            want.captionLanguage = undefined;
        }
    }

    /** Show the title and channel from the streams; the description only on the watch page (Down), as in YouTube's
     * player */
    private showDetails(s: Streams, want: Want): void {
        // (a song's music screen, also for a video taken over: a preview, one loaded ahead)
        this.showMusic(s, want.id);
        // The speed it plays at (a live stream's normal: the speed chosen comes back for a video after it)
        this.video.defaultPlaybackRate = this.video.playbackRate = this.elementRate();
        // The most replayed graph (a Short's only once its bar shows: showOsd)
        if (!want.shorts) {
            this.askReplays(want, s);
        }
        this.osdSeek.set(s.storyboard);
        this.watch.seek.set(s.storyboard);
        this.chapterRow.setFrames(s.storyboard);
        this.watch.setPaid(s.paid ? s.paid.text : '');
        this.osd.setHead('', s.channel || want.channel);
        this.osd.setTitle(dearrowTitle(want.id, s.title || want.title));
        this.watch.setTitle(s.title || want.title);
        this.watch.setDescription(s.description);
        this.showChat();
    }

    /** want's most replayed graph asked (api/replays.ts: a /next of its own), drawn as it comes or once the start's
     * texts are laid out (layLater); not for a live stream (it has none), nor where one shows */
    private askReplays(want: Want, s: Streams): void {
        if (!prefs().replays || s.live || this.replays) {
            return;
        }
        var self = this;
        replays(want.id).then(function (r) {
            if (self.want !== want) {
                return;
            }
            if (r && !self.laidOut()) {
                self.replaysLater = r;
            } else {
                self.setReplays(r);
            }
        }, function () { return undefined; });
    }

    /** Fetch want's streams (source: renewed ones, or the other method's after a failure why, back then being the
     * method that played; else playableStreams), then play from want.t. Its requests are asked again while they hang
     * (api/streams.ts patient) as long as this load is the player's, and at once when the line answers again
     * (lineBack; it is watched while it is down: watchLine). Streams that do not come for the line are asked
     * for again until they do; so are those YouTube's trouble keeps back (an HTTP error, no answer on a line that
     * answers), until that has lasted YOUTUBE_GIVE_UP_MS. YouTube's answer about the video or this player ends the
     * load (an HTTP 403 on a line that holds after the other method was asked too): the reason told, or YouTube's
     * player. */
    private load(source?: Source, why?: string, back?: Source): void {
        var want = this.want as Want;
        var gen = ++this.gen;
        this.askedAt = Date.now();
        // (a start anew of the picture on screen, where its source says so and it was moving: playFormat)
        var anew = !!source && !!source.anew && this.moving;
        this.moving = false;
        var self = this;
        var asking: Asking = function (sabr, anew) { return self.stillAsking(gen, sabr, anew); };
        this.watchStart();
        this.watchLine();
        (source ? source.ask(asking) : playableStreams(want.id, signedInFirst(), asking, want.t)).then(function (s) {
            if (gen !== self.gen) {
                return;
            }
            // (a stream waited for is live: its words go, its slate fades as its picture moves. A hiccup of YouTube's
            // before it first moves is not told, the ladder trying again as ever: a stream just begun is not always
            // served at once (PBS's, 2026-12-07: its first ask failed as it went live, the next played 3 s later, under
            // "YouTube is not answering properly"; NASA's the same evening played at once); its giving up still is)
            if (self.upcoming) {
                self.quietFor = self.outage;
            }
            self.upcoming = null;
            self.liveWait.hide();
            self.step('streams');
            // (where their request's time went: once, at the start that first plays them)
            if (s.asked) {
                note(byAccount(s) ? 'account streams' : 'guest streams', want.id + ': ' + s.asked);
                s.asked = undefined;
            }
            // The speed it starts at, then the formats picked at its pace (pace.ts)
            self.startOnce(want, s);
            setPace(self.paceFor(s));
            // Keep the chosen format and track (renewed streams, or back from the background), else the Settings
            // quality and audio language
            var first = firstOf(s, self.format ? self.format.itag : want.itag, self.audioTrack ? self.audioTrack.id : want.audioId);
            var video = first.video;
            // (an HLS stream: Android's own player alone plays it)
            if (!video || !s.audios.length || s.hls && !nativePlays(s)) {
                // (a live stream that played, started anew with nothing of it for this TV: its end, as a stream that
                // ended is answered while YouTube makes a video of it; the account's replies never say "over")
                if (self.tries.livePlayed) {
                    self.liveEnded(want.id, 'started anew: nothing of it for this TV');
                } else {
                    self.giveUp('no stream for this TV');
                }
                return;
            }
            self.streams = s;
            // (a start by the account's streams plays the sound Settings name: one asked for is made with it)
            if (byAccount(s)) {
                self.soundAsked = null;
            }
            self.audioTrack = first.track || startTrack(s.audios);
            self.soundChanged();
            self.showDetails(s, want);
            // SponsorBlock's segments (asked with the streams, at OK) waited for a moment if not in yet, so a start in a
            // skip begins past it instead of seeking there once they come. The format is set meanwhile (a quality or audio
            // picked in that moment starts it: then that start stands)
            self.format = video;
            within(self.segmentsAsked, START_SEGMENTS_MS, []).then(function () {
                if (gen !== self.gen || self.engine) {
                    return;
                }
                var from = self.pastSkipped(want.t);
                // (a bare start shows nothing before its own first frame)
                if (prefs().startPicture === 'frame' && self.video.style.display === 'none' && !want.shorts) {
                    self.showFrame(s.storyboard, from);
                }
                // (a start anew of the picture on screen, the sound's or the fuller list's: on the nearer keyframe where
                // its picture runs meanwhile, as a format picked there (playSoon); on the one before, the account's list
                // taken 3.1 s into a video went on from 0.05 s, three seconds seen again, on the TV 2026-12-07; a paused
                // one where it stands)
                self.playFormat(video as Format, from, anew && !self.held, anew);
                self.captionsCame(s, want);
            });
        }, function (e: NoStreams) {
            if (gen !== self.gen) {
                return;
            }
            var failure = self.noStreams(want, e);
            var of: Cause = failure ? self.sense(failure) : 'cannot play';
            // A live stream or a premiere not begun yet: its waiting screen, as YouTube's own players show it, asked
            // again as its start nears (waitLive), played once it is live
            if (e.upcoming && !want.shorts) {
                self.waitLive(want, e.upcoming, gen, source, why, back);
                return;
            }
            // The other method, tried for a failure of the line's or of YouTube's trouble, gives no streams either,
            // whatever its answer: no reason to leave this player, the method that played is tried anew
            if (why && back && cause(why, self.line()) !== 'cannot play') {
                self.tries.retries++;
                self.retryLater(why, back);
                return;
            }
            // Asked for again: a moment later where no answer came (at once once the line is back), else after a
            // growing wait
            var again = function (): void {
                self.loadAgain(gen, source, why, back, failure === 'no answer' ? NO_STREAMS_CHECK_MS : retryWait(self.tries.retries++));
            };
            // The line's: until they come (the start's own watch tells why it waits: watchStart)
            if (of === 'line') {
                again();
                return;
            }
            // YouTube's trouble on a line that answers: said, and asked again until it has lasted too long. Its first in
            // a start is asked again at once and not said, the viewer waiting on it: on the TV 2026-12-08 a live stream's
            // first ask failed (the guest's refused by the bot check, the account's answered HTTP 307), "YouTube is not
            // answering properly" showed, and the ask 3 s later played. Not after a server's word to ask less (HTTP 429)
            var youtubeAt = self.tries.youtubeAt;
            if (of === 'youtube' && !(youtubeAt && Date.now() - youtubeAt >= YOUTUBE_GIVE_UP_MS)) {
                if (!self.tries.quickAgain && !/\b429\b/.test(e.reason || '')) {
                    self.tries.quickAgain = true;
                    note('streams again', want.id + ': ' + failure + ', at once');
                    self.loadAgain(gen, source, why, back, 0);
                    return;
                }
                self.tell(failure);
                again();
                return;
            }
            // That, or YouTube's HTTP 403 on a line that holds, or the account's streams asked anew in the middle of a
            // video coming back copy-protected: the other method once, where this load asked one alone
            if ((failure || protectedOnly(e)) && source && !why && !self.tries.switched) {
                forgetStreams(want.id);
                // (copy-protected formats the device's keys cannot take: the switch's reason is the protection, so a
                // refused other method still ends in YouTube's player offered: giveUp)
                self.switchWay(by(want.id, !source.sabr, ''), failure || (protectedOnly(e) ? 'protection' : e.reason), source);
                return;
            }
            // An ended live stream refused alike to YouTube's player: its channel's stream live now; anything else
            // YouTube said of the video ends the load (giveUp)
            if (!why && e.refused && e.ended && !want.standIn) {
                self.followStream(want.id, e.ended, e);
            } else {
                self.giveUp((why ? why + '; then ' : '') + (e.reason || e.status), e, !why);
            }
        });
    }

    /** The load gen whose streams did not come, again: wait ms later, or at once when the line answers again (later;
     * if still the player's) */
    private loadAgain(gen: number, source: Source | undefined, why: string | undefined, back: Source | undefined, wait: number): void {
        var self = this;
        this.later(function () {
            if (gen === self.gen) {
                self.load(source, why, back);
            }
        }, wait);
    }

    /** Close and say why video id cannot be played (YouTube's reason, in the app's language; not once another plays) */
    private cannotPlay(id: string, e: NoStreams): void {
        // (what the viewer met: YouTube's own refusal of the video, as it says it)
        problem('err', 'player', id + ': cannot be played: ' + refusal(e), rawOf(e));
        // (a Short: the Shorts go on with the next one)
        if (this.shortsOn && this.shorts.skip()) {
            return;
        }
        this.stop();
        var gen = this.gen;
        var self = this;
        reasonInLanguage(id, e).then(function (reason) {
            if (gen === self.gen) {
                // (the player closed, the page it came from shows under it: a long reason stays long enough to read)
                toast(cannotPlayText(reason), undefined, PROBLEM);
            }
        });
    }

    /** Video want is a live stream or a premiere not begun yet (up: as YouTube's reply describes it): its waiting screen,
     * as YouTube's own players show it in its place (live-wait.ts: when it begins, over the slate's picture as the
     * poster, which fades once it plays), and its streams asked again (load gen's source, why and back) on live-wait.ts's
     * schedule (liveAskIn: its own interval near its start, an end after it), or at once by OK or Play, until it is live,
     * it is closed or another plays. An upcoming answer is YouTube answering: the start's tries begin anew (one trouble
     * hours before must not give the live start up at once). Its title and channel: the reply's, the tile's, else its
     * details' (asked at the start already: the channel's picture), written into want for a start by its address alone */
    private waitLive(want: Want, up: Upcoming, gen: number, source: Source | undefined, why: string | undefined, back: Source | undefined): void {
        var self = this;
        // (no start's watch nor sign: nothing is coming, and nothing has failed; nor the player's bar: nothing plays)
        clearTimeout(this.startTimer);
        this.loaderDone = true;
        this.filling.hide();
        this.hideSpinner(0);
        this.osd.hide();
        this.tries = noTries();
        var first = !this.upcoming;
        var since = this.upcoming ? this.upcoming.since : Date.now();
        var ask = function (): void {
            clearTimeout(self.retryTimer);
            self.retryNow = null;
            forgetStreams(want.id);
            self.load(source, why, back);
        };
        this.upcoming = { up: up, since: since, ask: ask };
        var wait = liveAskIn(up, Date.now(), since);
        if (first) {
            note('live waits', want.id + ': ' + (up.start ? 'begins ' + new Date(up.start).toISOString() : 'no start told') + ', asked again in ' + Math.round(wait / 1000) + ' s');
            setPicture(this.poster, up.picture || want.picture || thumbnail(want.id), thumbnail(want.id));
            setShown(this.poster, true);
        }
        var titled = function (): boolean { return !!want.title && want.title !== want.id; };
        var name = function (title: string, channel: string): void {
            if (!titled() && title) {
                want.title = title;
                want.channel = channel || want.channel;
            }
            self.liveWait.show(want.id, titled() ? want.title : '', want.channel, up, wait < 0);
        };
        name(up.title, up.channel);
        if (first && !titled()) {
            watchInfo(want.id).then(function (info) {
                if (self.want === want && self.upcoming) {
                    name(info.title, info.channel);
                }
            }, quiet('player', 'a live stream\'s title for its waiting screen did not come', 'info'));
        }
        if (wait >= 0) {
            this.later(function () {
                if (gen === self.gen && self.want === want) {
                    ask();
                }
            }, wait);
        }
    }

    /** An ended live stream (its address kept, e.g. in History) plays on as its channel's stream of the same name live
     * now (a stream running all day, started anew), found on the channel's page (not by a search: that would go into
     * the account's search history); else the reason */
    private followStream(id: string, ended: Ended, e: NoStreams): void {
        var gen = this.gen;
        var self = this;
        // (no start is under way: the channel's page comes, or fails, within its own time)
        clearTimeout(this.startTimer);
        liveNow(ended).then(function (found) {
            if (gen !== self.gen) {
                return;
            }
            if (found) {
                toast(tr('This live stream has ended, so its new stream from {1} plays.', ended.channel), 'info');
                self.switchTo(found, false, true);
            } else {
                self.endedOr(id, e);
            }
        }, function () {
            if (gen === self.gen) {
                self.endedOr(id, e);
            }
        });
    }

    /** An ended live stream with no new one: if it played (started anew and found ended), its end as a video's (Up
     * next, the next video as Settings say); opened ended, why it cannot play */
    private endedOr(id: string, e: NoStreams): void {
        if (this.tries.livePlayed) {
            this.liveEnded(id, 'started anew: ' + (e.reason || e.status));
        } else {
            this.cannotPlay(id, e);
        }
    }

    /** A live stream that played found ended by a start anew: the end of a video, Up next as ever, not an error (the TV,
     * 2026-12-17: an account's live stream that ended, its pieces not coming, started anew and given up as "no stream
     * for this TV") */
    private liveEnded(id: string, how: string): void {
        note('live', id + ': the stream has ended (' + how + ')');
        problem('info', 'player', id + ': the live stream has ended', how);
        this.giveUpStart();
        this.ended();
    }

    /** The start given up where it stands: its watch, its sign and the loading line (a stop, a live stream found ended) */
    private giveUpStart(): void {
        this.halt();
        this.loaderDone = true;
        this.signHeld = false;
        this.filling.hide();
        this.hideSpinner(0);
    }

    /** Watches a start until its picture moves (if paused, after play), looking every START_LOOK_MS; from
     * START_GIVE_UP_MS on it acts. With no streams yet (they are asked for again meanwhile) it says why it waits (tell).
     * With streams: media enough for a first picture there for a look already, it is the decoder or the format ('it did
     * not start': the ladder's other codecs, the other method, giving up); no more media come in all of
     * START_GIVE_UP_MS, the downloads ('nothing came': tried anew); media still coming, slowly, is waited for (a start
     * anew would throw away what came) with nothing said, and why is said once a look finds no more of it */
    private watchStart(): void {
        var self = this;
        var gen = this.gen;
        var looks = 0;
        // The media that had come at the last look (s), the looks since more came, and those in a row with enough
        var had = 0;
        var still = 0;
        var enough = 0;
        var again = function (): void {
            self.startTimer = setTimeout(check, START_LOOK_MS) as unknown as number;
        };
        var check = function (): void {
            // Paused: the picture does not move until play
            if (gen !== self.gen || self.moving || self.held) {
                return;
            }
            var due = ++looks * START_LOOK_MS >= START_GIVE_UP_MS;
            var s = self.streams;
            if (!s) {
                if (due) {
                    self.tell('no answer');
                } else {
                    again();
                }
                return;
            }
            var b = bufferedOf(self.video);
            var came = seconds(b);
            still = came > had ? 0 : still + 1;
            had = came;
            // (media in pieces with holes between them came, and the TV stands at a hole: this pipeline's own fault,
            // not YouTube's, as at 0.5x before a frame's length was rescaled with its time, VP9 as slivers 0.4 s apart)
            var holes = b.length > START_HOLES;
            // (all there is to come: for a start near the end, or in a start's window, which ends where the TV is told
            // the video ends: a short window holds less than START_CAME_S, and a start standing with all of it loaded is
            // the TV's, not a download's; seen 2026-11-14, a window of 5.12 s, wrongly told as YouTube not answering)
            var left = s.live || !self.format ? 0 : (self.windowLength() > 0 ? lengthOf(self.video) : self.format.duration) - self.position();
            enough = came >= START_CAME_S || left > 0 && came >= left - 0.5 || holes ? enough + 1 : 0;
            if (!due) {
                again();
            } else if (enough > 1) {
                self.failed('it did not start');
            } else if (still * START_LOOK_MS >= START_GIVE_UP_MS) {
                self.failed('nothing came');
            } else {
                // (media still coming is a slow start, nothing to tell: the loading sign shows; told is a start that
                // got none since the look before)
                if (still > 0) {
                    self.tell('nothing came');
                }
                again();
            }
        };
        clearTimeout(this.startTimer);
        again();
    }

    /** The info bar's loaded stretch: what is buffered on from where it plays (a pending jump's target), over the
     * video's length or a live stream's window */
    private showLoaded(): void {
        var v = this.video;
        var span = this.liveSpan();
        var whole = this.moving ? this.length() : this.format ? this.format.duration : 0;
        this.setLoaded(span ? liveShare(bufferedEnd(bufferedOf(v), span.at, 1), span) : whole ? bufferedEnd(bufferedOf(v), this.position(), 1) / whole : 0);
    }

    /** While paused with the info bar up, its loaded stretch follows what still comes in (no timeupdate then), until
     * it stands LOADED_STILL times in a row (loading done) */
    private keepLoaded(still?: number): void {
        var self = this;
        clearTimeout(this.loadedTimer);
        if (this.video.paused && this.osd.shown) {
            var was = this.osdLoadedAt;
            this.showLoaded();
            var standing = this.osdLoadedAt === was ? (still || 0) + 1 : 0;
            if (standing < LOADED_STILL) {
                this.loadedTimer = setTimeout(function () { self.keepLoaded(standing); }, LOADED_MS) as unknown as number;
            }
        }
    }

    /** The info bar's loaded stretch up to share of the bar (0..1; a scale transform, written only on change) */
    private setLoaded(share: number): void {
        var scale = Math.max(0, Math.min(1, share)).toFixed(3);
        if (scale !== this.osdLoadedAt) {
            this.osdLoadedAt = scale;
            this.osdLoaded.style.webkitTransform = 'scaleX(' + scale + ')';
        }
    }

    /** Whether streams for the load gen are still wanted (by SABR or as a guest; anew: a hanging request asked again,
     * noted in the play log) */
    private stillAsking(gen: number, sabr: boolean, anew: boolean): boolean {
        if (gen !== this.gen) {
            return false;
        }
        if (anew) {
            note('streams again', (this.want as Want).id + (sabr ? ' (SABR)' : '') + ': no answer yet');
        }
        return true;
    }

    /** Play the format from t (stops the previous engine; the position is want.t until the picture moves); shown: a
     * start anew of the picture on screen, told by a load whose source said so */
    private playFormat(video: Format, t: number, near?: boolean, shown?: boolean): void {
        var self = this;
        // (this start's streams are set by now: the script held or let go by them)
        this.holdsScript();
        // (the speed's pace for this start's engine and its formats: t was read at the pace before)
        var was = pace();
        var target = this.paceFor(this.streams);
        setPace(target);
        var sound = this.audioFormat();
        // (the Sound panel's choices waiting: this sound plays now, resound compares with it, not with the one before)
        if (this.soundWas) {
            this.soundWas = sound;
        }
        // (a pick still to be played after its frame: this start is in its place)
        this.soonAsked++;
        this.soonFrom = null;
        // Its own picture was moving: a start anew of the video on screen (another codec, an audio track of another
        // type, a way out of a failure; a sound only the account's streams have, started by them where the video is:
        // shown, resound)
        var anew = this.moving || !!shown;
        // Just past a part to skip (an intro skipped, pastSkipped; one t lies a little after: a video opened again, back
        // from the background): its tail from the keyframe before t not shown (up to its end, s; 0: none). A start
        // anew of the picture on screen only at a skipped part's very end (its picture stands meanwhile, not hidden)
        var past = !anew ? this.leadIn(t) : this.segments.some(function (s, i) { return self.skipped[i] && s.end === t; }) ? t : 0;
        this.loadedFrom = t;
        if (this.engine) {
            // (another kind follows: the pipeline playing is let go as it plays, not kept for a moment)
            if (sound) {
                leaveFor(this.video, [video.mime, sound.mime]);
            }
            // (the engine stops at the pace it played at: what it leaves is told in its times)
            setPace(was);
            this.engine.stop();
            setPace(target);
        }
        if (this.want) {
            this.want.t = t;
        }
        this.moving = false;
        this.format = video;
        // Displayed once it plays (a cover fading meanwhile stays for it). A start anew stays displayed: the TV's video
        // plane keeps the picture it showed last until the new one plays, where hidden the screen is black meanwhile
        if (!anew || past) {
            this.video.style.display = 'none';
        }
        if (this.coverOut) {
            clearTimeout(this.coverTimer);
            this.fadeCover(false);
        }
        this.loads(this.want ? this.want.id : '');
        var engine: Engine = this.engine = engineFor(this.video, this.streams, function (why) { self.engineFailed(engine, why); });
        this.skipsFor(engine);
        // (a format picked while the video plays: on the keyframe nearest where it is, not always the one before; a
        // start at or just after a part to skip: landed past it by the engine where it can, Engine.past, so that no
        // tail of the part is played through hidden first; hide below stays for an engine that cannot)
        engine.near = !!near && !past;
        engine.past = !!past;
        engine.load(video, sound as Format, t);
        // (the pipeline the old engine left playing went as this one opened its own, its first requests sent before
        // that: leaveFor; should none have been opened, it goes here)
        letGoLeft(this.video);
        this.unhide(false);
        if (past) {
            this.hide(past);
        }
        // A new start: watched until its picture moves (the ladder's next step if it does not)
        this.watchStart();
        // Drop data preloaded for another video
        dropAhead();
        this.osd.setQuality(linesOf(video), video.fps, codecName(video.mime), this.way(), !!hdrOf(video.mime), formatMore(video), this.soundTag());
        this.taggedHeight = 0;
        this.fit(video.width, video.height);
        // Android: the screen at a rate that shows each frame evenly, where the user lets apps switch it (before the
        // picture, as the switch blanks the screen a moment)
        matchRate(video.fps);
        if (!this.held) {
            playVideo(this.video);
        } else {
            this.showHeld();
        }
    }

    /** A held start's place on the info bar, of its format's length (as tick draws a start's), once the bar is up and
     * the format known: no time update draws it before Play (a start from 0 seeks nowhere, and Android's own player
     * tells its time only as it plays). Not a live stream's, whose time is its window's: drawn as its engine lands it */
    private showHeld(): void {
        var s = this.streams;
        if (this.held && this.format && this.osd.shown && !(s && s.live)) {
            this.tick();
        }
    }

    /** The engine failed for why: the next step of the ladder (nextStep). A live stream that gets no further at its
     * head (the engine's 'stands', or a failure of the segment to come) may have ended: YouTube is asked first
     * (liveOver), unless that was just done (asked: it was, for this failure) or the line is down (ladder.ts liveStep) */
    private failed(why: string, asked?: boolean, lineAsked?: boolean): void {
        if ((why === 'media' || why === 'frozen' || why === 'stalled') && this.endsEarly(why)) {
            return;
        }
        var playing = liveOf(this.engine);
        var live = playing && !playing.over ? playing : null;
        // Requests failing: the line is asked first, its answer decides (ladder.ts lineStep; a stand for the line goes
        // on by its engine at the line's return: lineBack, goOnForLine); the ladder once it was asked (lineAsked).
        // Nothing for a later start or engine
        var engine = this.engine;
        if (engine && why === 'network' && !lineAsked) {
            var self = this;
            var gen = this.gen;
            probe(true).then(function (answers) {
                if (self.gen !== gen || self.engine !== engine) {
                    return;
                }
                var to = lineStep(answers, Date.now(), lastLost(), self.wentOnAt);
                if (to === 'goOn') {
                    self.goOnForLine('failed late');
                } else if (to === 'leftToGoOn') {
                    note('failed late', why + ': a request from the drop, left to the go-on under way');
                } else if (to === 'ladder') {
                    self.failed(why, asked, true);
                } else {
                    self.standForLine();
                }
            });
            return;
        }
        // Android's own player failing by itself (android/native.ts, given up for a while; the streams were fine): the
        // web view's engine starts where the picture stood from the streams in hand, YouTube not asked again; the
        // same format unless the web view does not start it (HDR: startable). Not copy-protected streams, whose key
        // system the web view refuses (drm-engine.ts load): asked anew at once, by the ladder's renewal (api/streams.ts
        // keptOf), as before the streams in hand were taken
        var inHand = this.streams;
        var shellFailed = why === 'player' && !!inHand && !!inHand.drm;
        if (why === 'player' && inHand) {
            if (inHand.drm) {
                why = 'stalled';
            } else if (this.want && this.format) {
                var start = startable(inHand).indexOf(this.format) < 0 ? startFormats(inHand) : null;
                this.playFormat(start ? start.video : this.format, this.position());
                return;
            }
        }
        // A live stream's failure, or its head standing: YouTube asked whether it ended, waited on, or the stand handed
        // to the ladder as a stall or given up (ladder.ts liveStep; its new engine asks anew). The element's time is
        // read only where it counts (Android's stand-in for the element notes the highest time it gave at each read)
        var now = Date.now();
        if (live || why === 'stands') {
            var stand = liveStep(why, { live: !!live, asked: !!asked, asks: this.overAsks, asking: this.overAsking, askedAt: this.overAskedAt,
                otherEngine: live !== this.overAskedOn, played: live && this.overAsks && live === this.overAskedOn ? timeOf(this.video) - this.overAskedPos : 0,
                lineDown: lineDown(), atHead: !!live && live.atHead(),
                handedAt: this.tries.standsHandedAt, movedAt: this.movedAt, since: this.overSince }, now);
            if (stand.anew) {
                this.overAsks = 0;
                this.overDoubt = 0;
            }
            if (stand.step !== 'ladder') {
                if (stand.step === 'ask') {
                    this.liveOver(live as LivePlays, why);
                } else if (stand.step !== 'wait') {
                    this.overAskedAt = now;
                    note('live', (this.want ? this.want.id : '') + ': still standing at its head after ' + OVER_ASKS + ' asks' + (stand.step === 'giveUp' ? ', again: given up' : ': its streams anew'));
                    if (stand.step === 'giveUp') {
                        this.giveUp('stalled');
                    } else {
                        this.tries.standsHandedAt = now;
                        this.failed('stalled', true);
                    }
                }
                return;
            }
        }
        var want = this.want as Want;
        var s = this.streams as Streams;
        var tries = this.tries;
        // (the account's streams on their way for a handover in place, handOverOrSwitch: the guest's engine refused
        // again meanwhile is left to it, its requests held; any other failure ends that wait, the ladder as ever)
        if (this.handing) {
            if (this.handing === this.engine && why === 'expired') {
                return;
            }
            this.handing = null;
        }
        if (why === 'handover' && want && s) {
            this.handOverFailed(want, s);
            return;
        }
        // (the picture having played on a good while since: its tries anew are counted from none, YouTube has not
        // been failing it, and a try by itself before giving up is open again: againSoon)
        if (this.moving && now - this.movedAt >= STEADY_MS) {
            tries.retries = 0;
            tries.youtubeAt = 0;
            tries.again = false;
            tries.shuts = 0;
        }
        // (first: no decoder failed, no sound is to blame)
        if (why === 'media' && want && this.format && this.shutAnew(want)) {
            return;
        }
        // (a decoder failure in this playback, whatever cures it: its pipeline is not handed over, handsOverInPlace)
        if (why === 'media') {
            tries.mediaFailed = true;
        }
        // A sound the decoder would not take (Dolby, or the one Settings chose): the same format again with the track's
        // next (stereo AAC in the end), before other codecs or methods, where it is likely the sound's (soundSuspect).
        // Not where the picture is AV1 still to show that it plays here (api/streams.ts onAv1Try) and another codec is
        // left: that is the likelier cause, and its codec step tells (on the 2017 TV taken as webOS 5, 2026-12-12,
        // Dolby was blamed first and lost for the run, though it plays there). Where the sound is blamed after all, AV1
        // that showed no picture earlier in this start, under the same sound, is not told as failing (av1Told)
        var track = this.audioTrack;
        var sounding = this.audioFormat();
        if (why === 'media' && want && this.format && track && sounding && this.soundSuspect() &&
            !(onAv1Try(kindOf(this.format.mime)) && s && this.otherCodec(s)) && soundFailed(track, sounding)) {
            for (var unsure in tries.unstarted) {
                if (onAv1Try(unsure)) {
                    delete tries.unstarted[unsure];
                }
            }
            this.soundKept = '';
            note('codec', why + ': ' + kindOf(sounding.mime) + ' -> ' + kindOf(audioOf(track).mime));
            this.playFormat(this.format, this.position());
            return;
        }
        if (why === 'media' && want && this.format && this.roomAnew(want)) {
            return;
        }
        var other = s && this.format ? this.otherCodec(s) : null;
        var due = renewal(tries, now, lastLost(), RENEW_AGAIN_MS);
        var line = this.line();
        // The guest's media refused (HTTP 403): where it began, whether that is this TV's known refusal past a point
        // (api/streams.ts guestCutAt), and whether it came again at the same place after new URLs (the first refusal's,
        // Tries.refusedAt), the line answering: what a refusal past a point looks like, new URLs or not
        var refusing = this.engine;
        var refused = why === 'expired' && !!refusing && !!s && !byAccount(s) && refusing.refusedAt !== undefined ? refusing.refusedAt : -1;
        var answers = line.answers === true && !line.justLost;
        var knownCut = refused >= 0 && answers && guestCutAt(refused);
        // (a guest's live stream refused: where the line answers, the TV's known refusal of them takes the account's
        // at once, and the switch to them learns it, api/streams.ts liveByAccount; its pieces' place says nothing)
        var liveRefusedHere = why === 'expired' && !!live && !!s && !byAccount(s);
        if (liveRefusedHere) {
            tries.liveRefused = true;
        }
        var liveCut = liveRefusedHere && answers;
        var refusedBy = refused >= 0 && refusing && refusing.refusedBy || 0;
        var handover = { guestDash: refusing instanceof DashEngine, why: why, refusedAt: refused, firstAt: tries.refusedAt, renewed: tries.refusedAt >= 0 && refusedBy > tries.refusedUrls,
            knownCut: knownCut, answers: answers, mediaFailed: tries.mediaFailed, moving: this.moving && !this.video.seeking, aheadS: refused >= 0 ? this.aheadS() : 0 };
        var signature = refusedPastPoint(handover);
        var inPlace = handsOverInPlace(handover);
        if (refused >= 0 && tries.refusedAt < 0) {
            tries.refusedAt = refused;
            tries.refusedUrls = refusedBy;
        }
        // (the shell's player given up on copy-protected streams: renewed whatever the last renewal's time, the line
        // not asked and YouTube not taken to fail: neither did)
        if (!shellFailed) {
            this.sense(why);
        }
        // (a refusal the engine asks again by itself, with what is buffered ahead to play on meanwhile)
        var again = why === 'expired' && !!this.engine && !!this.engine.asksAgain && this.engine.asksAgain();
        var ahead = again ? this.aheadS() : 0;
        var step = nextStep(why, {
            renewing: tries.renewing,
            renewDue: due.due || shellFailed,
            lostDue: due.forLoss,
            // (a copy-protected video renewed whole: its licence is the reply's, as on webOS, where its engine has no renew)
            inPlace: due.inPlace && !!s && !s.drm && !!this.engine && !!this.engine.renew,
            keys: why === 'protection' && !!want && !!s && !!s.drm && anotherKeySystem(want.id, s.drm.system || 'widevine'),
            codec: !!other,
            switchable: !tries.switched && !!s && !s.only,
            playing: !!want && !!s,
            line: line,
            retried: tries.retries > 0,
            youtubeFor: tries.youtubeAt ? Math.max(1, now - tries.youtubeAt) : 0,
            cut: knownCut || liveCut && liveByAccount(),
            holds: again && ahead >= HOLD_AHEAD_S
        });
        // (told once a hold: refused every 5 s while it lasts)
        if (step === 'wait' && !tries.renewing) {
            if (now - tries.heldAt > HOLD_TOLD_MS) {
                note('expired', why + ': refused again soon after a renewal, asked again by the engine itself while ' + ahead.toFixed(1) + ' s buffered play on');
            }
            tries.heldAt = now;
        }
        // (the refusal past a point, as this TV's own playback shows it: learned, or its wait renewed)
        if (step === 'switch' && signature) {
            guestCutSeen(refused);
        }
        if (step === 'switch' && liveCut) {
            guestLiveSeen();
        }
        // A room trial whose format failed again under it, by another name, and is left (another codec, the other
        // way, given up): let go, or 30 s of what plays next make it the run's room (room.ts: only a failure that did
        // not come again under it; on the TV 2026-12-06 10 MB kept for the run after vp9 failed again and avc1 played)
        if (tries.roomAt >= 0 && (step === 'codec' || step === 'switch' || step === 'giveUp')) {
            tries.roomAt = -1;
            dropRoom();
            note('room', why + ': failed again under a smaller room, the ladder goes on (' + step + ')');
        }
        if (due.lost && (step === 'renewInPlace' || step === 'renew')) {
            note('renew', why + ': the line was lost since the last renewal');
        }
        // Every step down is told (the Error log): what failed and what the player does about it. Not the wait for
        // a renewal under way, nor giving up, which says itself what the viewer met (stopHere, cannotPlay)
        if (STEPS[step]) {
            // (AV1 on webOS 5, still to show that it plays there, showing no picture: what its starts are watched for,
            // told as information; api/streams.ts av1Told notes the outcome)
            var failing = step === 'codec' && this.format ? kindOf(this.format.mime) : '';
            var tried = !!failing && onAv1Try(failing) && this.showedNone(failing, why);
            // (nor one while the line is down: the line's, told as the picture stands for it)
            problem(tried || line.down ? 'info' : 'warn', 'player', (want ? want.id + ': ' : '') + why + ': ' + STEPS[step], 'why ' + why + ' · step ' + step + ' · line ' + lineText(line) + ' · ' + this.standing());
        }
        took(tries, step, due, now);
        // (YouTube failing the video a while on a line that answers: what only a start of the app made anew is, issue #37)
        if (tries.youtubeAt && now - tries.youtubeAt >= ANEW_MS) {
            runAnew(why);
        }
        // The method that played, asked anew (SABR: with the token of a reload its server asked for)
        var played = want && s ? by(want.id, byAccount(s), s.sabr && s.sabr.reloadToken || '', !!s.ios) : undefined;
        if (step === 'renewInPlace') {
            this.renewInPlace(want);
        } else if (step === 'codec') {
            var was = kindOf((this.format as Format).mime);
            tries.kinds[was] = true;
            this.kindFailed(was, why);
            note('codec', why + ': ' + was + ' -> ' + kindOf((other as Format).mime));
            this.playFormat(other as Format, this.position());
        } else if (step === 'giveUp') {
            this.giveUp(why);
        } else if (step === 'retry') {
            this.retryLater(why, played);
        } else if (step === 'switch' && inPlace) {
            this.handOverOrSwitch(want, s, why, played);
        } else if (step !== 'wait') {
            want.t = this.position();
            // (the picture where it stood over the element until the new start's moves)
            this.coverAnew(s, want);
            // Stop the old engine so its failures and buffer do not affect the new start; no picks meanwhile (a failed
            // decoder leaves its pipeline broken: the next start opens a fresh one)
            this.stopAnew(want, s);
            // (the kept streams may be what failed, or have expired: fetched anew)
            forgetStreams(want.id);
            if (step === 'keys') {
                keySystemFailed(want.id, (s.drm as Drm).system || 'widevine');
                this.load(played);
            } else if (step === 'renew') {
                this.load(played);
            } else {
                this.switchWay(by(want.id, !byAccount(s), ''), why, played);
            }
        }
        // The picture stands for the line or for YouTube's trouble: said once (a renewal on a line that holds is quick:
        // only once it does not help)
        if (cause(why, line) !== 'cannot play' && (step === 'retry' || step === 'switch' || step === 'renew' && (line.down || line.justLost))) {
            this.tell(why);
        }
    }

    /** On webOS 1-2 only: a failure or a freeze (why) within END_EARLY_S of the stream's end, the engine's every segment
     * in (Engine.allIn; not live, not under a seek's window, whose end is not the stream's), ends the video by the
     * app's own way for an end (ended: the next video, Autoplay, or closing) instead of failing; a replay after a
     * media error starts anew (its pipeline is closed: a jump in place on it would load nothing). True: ended so */
    private endsEarly(why: string): boolean {
        var e = this.engine;
        if (!oldEngine() || !this.want || !e || !e.allIn || liveOf(e) || this.windowLength()) {
            return false;
        }
        var v = this.video;
        var length = this.length();
        if (length <= 0 || length - timeOf(v) > END_EARLY_S || !e.allIn()) {
            return false;
        }
        note('end', why + ' at ' + timeOf(v).toFixed(2) + ' of ' + length.toFixed(2) + ', all of it in: ended there');
        this.ended(why === 'media');
        return true;
    }

    /** A decoder failure now is likely the sound's (SOUND_BLAME_MS): else the other cures go first and its sound stays */
    private soundSuspect(): boolean {
        var now = Date.now();
        return !this.moving || now - this.movedAt < SOUND_BLAME_MS || now - this.soundAt < SOUND_BLAME_MS;
    }

    /** webOS 1-2: a piece came after the stream had been told to end (Engine.shut: a jump back from a video's last
     * seconds, a replay): that pipeline takes nothing more, so the same goes on in a fresh one, where the viewer went.
     * At most SHUTS times until the picture has played on STEADY_MS (the ladder then); not a live stream, which starts
     * at its head. True: started anew so */
    private shutAnew(want: Want): boolean {
        var e = this.engine;
        if (!e || !e.shut || liveOf(e) || this.tries.shuts >= SHUTS) {
            return false;
        }
        this.tries.shuts++;
        want.t = this.position();
        note('pipeline shut', 'told to end, then a piece: on in a fresh one at ' + want.t.toFixed(2));
        this.playFormat(this.format as Format, want.t);
        return true;
    }

    /** A decoder failure ('media') with more than ROOM_MEDIA_MB in the video's buffer: the same way and format again
     * where it was (a fresh pipeline: all that was held let go), under half of what was held (room.ts tryRoom), once a
     * start; a second failure under it was not the buffer (the room let go, the ladder as ever). True: started anew so */
    private roomAnew(want: Want): boolean {
        var tries = this.tries;
        if (tries.roomAt >= 0) {
            tries.roomAt = -1;
            dropRoom();
            note('room', 'failed again under a smaller room: not the buffer');
            return false;
        }
        var e = this.engine;
        var held = e && e.heldMb ? e.heldMb() : 0;
        if (tries.roomTried || held <= ROOM_MEDIA_MB) {
            return false;
        }
        tries.roomTried = true;
        want.t = this.position();
        tries.roomAt = want.t;
        tries.roomPlayed = 0;
        tryRoom(held / 2);
        problem('warn', 'player', want.id + ': media with ' + Math.round(held) + ' MB in the video\'s buffer: the same again under ' + roomMb() + ' MB',
            'why media · step room · ' + this.standing());
        this.playFormat(this.format as Format, want.t);
        return true;
    }

    /** Another second played with a smaller room tried (roomAnew; the stall watch's, each STALL_CHECK_MS while the
     * picture moves): ROOM_PAST_S of them, the room holds for the run (a jump past them proves nothing) */
    private roomPassed(): void {
        if (++this.tries.roomPlayed * STALL_CHECK_MS >= ROOM_PAST_S * 1000) {
            this.tries.roomAt = -1;
            keepRoom();
        }
    }

    /** No streams for the video (e): its refusal in the play log, and what failure it is (streamsFailure) */
    private noStreams(want: Want, e: NoStreams): string {
        note('no streams', want.id + ': ' + e.status + (e.reason ? ' ' + e.reason : ''));
        var failure = streamsFailure(e);
        // (anything but no answer at all is one: the line is up)
        if (failure !== 'no answer') {
            lineAnswered();
        }
        return failure;
    }

    /** A failure (why) taken note of: what it is of on the line as it is (ladder.ts cause), and with it since when
     * YouTube alone has been failing the video (noted). Where only a probe tells, it is asked and its answer noted;
     * until then the failure counts as YouTube's if YouTube has been failing (the probe found the line to answer, and
     * nothing was lost since), else as the line's */
    private sense(why: string): Cause {
        var tries = this.tries;
        var line = this.line();
        var of = cause(why, line);
        if (!unsure(why, line)) {
            noted(tries, of, Date.now());
            return of;
        }
        // (this start's tries: a later start has its own; no answer: the line is watched from here on)
        var self = this;
        probe().then(function (answers) {
            noted(tries, answers ? 'youtube' : 'line', Date.now());
            if (!answers && self.tries === tries) {
                self.watchLine();
            }
        });
        return tries.youtubeAt ? 'youtube' : of;
    }

    /** The TV's line as it is now (ladder.ts lineAt) */
    private line(): Line {
        return lineAt(Date.now(), lineDown() || navigator.onLine === false, lastLost(), lastAnswered(), probed() === false);
    }

    /** Where the video stands as a failure is told, for the Error log's detail: the playhead, what is loaded, the
     * element's state, the frames decoded so far (-1: not told here) and the format. What a photo of the log needs to
     * tell a start that showed no picture from one whose picture moved unseen by the player (issue #7: a low-latency
     * live stream on a 2019 TV, its playhead at the end of what was loaded, told as not started every 15 s; the detail
     * then read "line [object Object]" and nothing of this) */
    private standing(): string {
        var v = this.video;
        var f = this.format;
        var at = timeOf(v);
        var place = this.want ? this.position() : at;
        // (the element's own error where it has one, and the video's place where the element at 0 does not tell it:
        // one that failed tells 0 on webOS 1.x, a start anew stands at 0 until its jump. Issue #19: "at 0.00 of -" alone)
        return 'at ' + at.toFixed(2) + ' of ' + ranges(bufferedOf(v)) + (!(at > 0) && place > 1 ? ' · the video at ' + place.toFixed(2) : '') +
            ' · ready ' + v.readyState + (v.seeking ? ' seeking' : '') + (v.paused ? ' paused' : '') + (v.error ? ' · element error ' + v.error.code : '') +
            ' · frames ' + framesDecoded(v) + (f ? ' · ' + kindOf(f.mime) + ' ' + f.height + (this.bySabr() ? ' SABR' : '') : '');
    }

    /** The video waits for its streams (asked for, or a try anew waits: no engine runs whose requests would tell of
     * the line) while the line is down or the probe got no answer: the line is watched until it answers (networks.ts
     * awaitLine: a probe every few seconds), which brings them at once (lineBack). Not for a picture that moves, nor
     * for YouTube's trouble on a line that answers */
    private watchLine(): void {
        var line = this.line();
        if (this.want && !this.streams && !this.stopped && (line.down || line.answers === false)) {
            awaitLine(true);
        }
    }

    /** The picture stands for a failure of the line's or of YouTube's (why): said in a toast, once each time a picture
     * that had got going stops (not at every try), by what it is of (ladder.ts cause). Where only a probe tells
     * (networks.ts probe), once its answer is in; not if the picture moves again meanwhile */
    private tell(why: string): void {
        var want = this.want;
        var outage = this.outage;
        if (!want || this.toldFor === outage) {
            return;
        }
        this.toldFor = outage;
        var self = this;
        var id = want.id;
        var say = function (): void {
            if (self.want !== want || self.outage !== outage || self.moving) {
                return;
            }
            var of = cause(why, self.line());
            // (the line holding by now, a refused URL is no wait: the ladder's next step tells)
            if (of === 'cannot play') {
                return;
            }
            // (a stream just gone live, its picture not moving yet: YouTube's hiccup is not told, and does not use up
            // the outage's telling, so the line's still is)
            if (of === 'youtube' && self.quietFor === outage) {
                self.toldFor = -1;
                return;
            }
            note('standing', id + ': ' + why + ', ' + (of === 'youtube' ? 'YouTube' : 'the line'));
            self.watchLine();
            toast(of === 'youtube' ? tr('YouTube is not answering properly: trying again.') :
                self.played ? tr('The connection dropped: the video carries on once it is back.') : tr('No internet connection: the video starts once it is back.'), 'info');
        };
        if (unsure(why, this.line())) {
            probe().then(say, say);
        } else {
            say();
        }
    }

    /** The video stands: its engine stopped and its streams let go (a start anew fetches its own and makes its own),
     * with no start or try under way. The video, where it was, its format and its audio track are kept */
    private halt(): void {
        if (this.want) {
            this.want.t = this.position();
        }
        this.gen++;
        clearTimeout(this.startTimer);
        clearTimeout(this.retryTimer);
        this.retryNow = null;
        this.moving = false;
        // (nor a hidden start's watch for its end: a stopped engine never reaches it; a start anew hides anew)
        this.unhide(false);
        this.stopForLoad();
    }

    /** The engine stopped and its streams let go before the video is loaded anew: its failures and its buffer do not
     * touch the new start, no picks meanwhile */
    private stopForLoad(): void {
        var old = this.engine;
        this.engine = null;
        this.streams = null;
        if (old) {
            old.stop();
        }
    }

    /** stopForLoad for a start anew at want's place whose streams are still to be asked (the ladder's renewal, its
     * switch to the other way): with the word a start gives the kept pipeline (pipeline.ts seeksNext), so its
     * emptying makes no seek back to the start before the new engine's own. With that seek between, the new engine's
     * own seek to where the stopped one's had not landed (a guest's media refused at a resume point) was dropped by
     * the TV and the start stood 15 s (2026-12-17, engine.ts seekNudged); and the pair of seeks is what a start is
     * spared for its 0.7 s. Not for a live stream (s: the streams that played): its engine asks for the pipeline
     * as one that does not seek first, and the seek back to the start would then be made as the pipeline is handed
     * over, on the start's path, in place of meanwhile */
    private stopAnew(want: Want, s: Streams | null): void {
        this.stopForLoad();
        if (want.t > 0 && !(s && s.live)) {
            seeksNext();
        }
    }

    /** The video stands for a failure of the line's or of YouTube's trouble (why): it is kept, and started anew where
     * it was once its wait is over (ladder.ts retryWait, by the tries made), or at once when the line answers again
     * (later): with new streams (the old may have expired meanwhile) by source, the method that played (none: as a
     * first start asks). It fails again: the ladder's next step. Back ends it, as any start */
    private retryLater(why: string, source?: Source): void {
        var want = this.want;
        if (!want) {
            return;
        }
        var self = this;
        var id = want.id;
        var wait = retryWait(this.tries.retries - 1);
        this.halt();
        var gen = this.gen;
        note('retry', id + ' at ' + want.t.toFixed(1) + ': ' + why + ', anew in ' + wait / 1000 + ' s');
        this.later(function () {
            if (gen === self.gen) {
                forgetStreams(id);
                self.load(source);
            }
        }, wait);
    }

    /** go is made wait ms from now, or at once when the line answers again (lineBack: it is watched meanwhile where it
     * is down, watchLine); one try waits at a time. While the line is down, no sooner than LINE_DOWN_WAIT_MS: a try
     * then could not be answered (its return brings it at once) */
    private later(go: () => void, wait: number): void {
        var self = this;
        if (lineDown()) {
            wait = Math.max(wait, LINE_DOWN_WAIT_MS);
        }
        var once = function (): void {
            clearTimeout(self.retryTimer);
            self.retryNow = null;
            go();
        };
        clearTimeout(this.retryTimer);
        this.retryNow = once;
        this.retryTimer = setTimeout(once, wait) as unknown as number;
        this.watchLine();
    }

    /** The line answers again: the video's streams requests from before are let go, and those still waited for asked
     * anew (api/streams.ts askAnew: a load whose requests hang asks a new one now); a try anew that waits is made
     * now */
    private lineBack(): void {
        // (what went over the drop sent again first, with or without a video: the streams asked anew below, and any
        // screen's requests, may wait on it)
        answerAnew(lastLost());
        if (this.want) {
            askAnew(this.want.id);
        }
        if (this.retryNow) {
            this.standsGen = -1;
            this.retryNow();
        } else if (this.standsGen === this.gen && this.engine) {
            if (!this.held && this.dry()) {
                // The picture stands for the line: a live one goes on where it stands, on its own buffers (no black,
                // nothing played twice); a video jumps there
                this.goOnForLine('line back');
            } else {
                // Still playing what it has (a short drop), or paused: its requests asked again from where it is
                this.standsGen = -1;
                note('line back', 'asks again from where it is');
                if (this.engine.wait) {
                    this.engine.wait(false);
                }
            }
        }
    }

    /** The picture stood for the line, and the line answers: it goes on where it stood on the engine it has, the
     * picture staying meanwhile: a live stream by its engine's resume (from where it stood, or as live as a start if
     * that is further on), a video by a jump there (jumpTo: a jump to where it is lands on the keyframe at most
     * engine.ts NEAR_AHEAD_S ahead, else the one before); with no engine to go on with, it starts anew
     * (startAnewForLine) */
    private goOnForLine(what: string): void {
        this.wentOnAt = Date.now();
        var live = liveOf(this.engine);
        if (live && live.resume()) {
            this.standsGen = -1;
            note(what, 'live: goes on where it stood');
            return;
        }
        if (this.engine && !live) {
            this.standsGen = -1;
            note(what, 'jumps to where it stood');
            // (its requests from before or during the drop let go first: one failing late would have the ladder start
            // it anew, black; seen on the TV 2026-11-15; and asking again, held while the line was down, by the jump)
            if (this.engine.letGo) {
                this.engine.letGo();
            }
            if (this.engine.wait) {
                this.engine.wait(false, false);
            }
            var stood = timeOf(this.video);
            this.jumpTo(stood, false, stood);
            return;
        }
        this.startAnewForLine(what);
    }

    /** The picture stands for the line with its engine waiting on requests made before or during a drop: started anew
     * now, as for a failure of the line's (no ask whether a live stream ended: it is the line; nor of the line, which
     * has just answered: the ladder's step at once, not failed's look for a go-on, which this is), and a try anew the
     * ladder made wait its time (as after several in a row) made at once (a flaky line's seventh drop waited 10 s for
     * it, on the TV 2026-11-15) */
    private startAnewForLine(what: string): void {
        this.standsGen = -1;
        note(what, 'started anew where it stood');
        this.failed('network', true, true);
        var waiting = this.retryNow as (() => void) | null;
        if (waiting) {
            waiting();
        }
    }

    /** The element waits for data. With the open video's picture up and its buffer dry (not a start, a jump or a
     * seek) that is a stall, for quality on Auto and a look at the line. Of an open video only, as the stall watch is
     * (armStalls): a tile's preview plays in the same element with none open, and `moving` stays as the last video
     * left it (no close clears it), so the wait a preview's fresh pipeline begins with was noted as a stall at 0.0
     * after a video had played (seen on the TV, 2026-12-20) */
    private waited(): void {
        var v = this.video;
        if (this.even) {
            this.even.reset();
        }
        if (this.want && this.pictureUp() && !this.held && !v.seeking && !this.jumpComing() && !this.landing && this.dry()) {
            var e = this.engine;
            // (a live stream at its head waits for the broadcaster's next part: no matter of the line's)
            var own = !e || !e.lagging || e.lagging();
            note('stall', 'at ' + timeOf(v).toFixed(1) + ', buffered ' + ranges(bufferedOf(v)) + (own ? '' : ' (at the stream\'s head)'));
            if (own) {
                this.auto.stalled(Date.now());
            }
            this.lookAtLine();
        }
    }

    /** The buffer ran dry while playing (a stall): LINE_LOOK_MS on, still dry (the picture may play its last half second
     * after the stall), the probe asks whether the line answers. No answer: the line counts as lost (the probe marks
     * it), the viewer is told at once, and the line is watched for its return (awaitLine), which starts the video anew
     * where it stands (lineBack). An answer within JUST_LOST_MS of a loss: looked at again each LINE_LOOK_AGAIN_MS, and
     * still dry DRY_STUCK_MS after the stall its requests hang on connections made before or during the drop (the
     * browser keeps trying them on a growing wait: a live stream stood two minutes through a flaky line's drops, on the
     * TV 2026-11-15), so it goes on anew now (goOnForLine). Long after a loss: a slow line, or a live stream its broadcaster
     * paused (the engine's 'stands' asks whether it ended): left to the ladder, nothing more asked */
    private lookAtLine(): void {
        var self = this;
        var gen = this.gen;
        var since = Date.now();
        var dry = function (): boolean {
            return gen === self.gen && !!self.want && !self.held && self.dry();
        };
        var look = function (): void {
            if (!dry()) {
                return;
            }
            probe(true).then(function (answers) {
                if (!dry()) {
                    return;
                }
                if (!answers) {
                    self.standForLine();
                    return;
                }
                if (Date.now() - lastLost() >= JUST_LOST_MS || !self.engine) {
                    return;
                }
                if (Date.now() - since >= DRY_STUCK_MS) {
                    self.goOnForLine('stuck');
                    return;
                }
                self.lineLook = setTimeout(look, LINE_LOOK_AGAIN_MS) as unknown as number;
            });
        };
        clearTimeout(this.lineLook);
        this.lineLook = setTimeout(look, LINE_LOOK_MS) as unknown as number;
    }

    /** The picture stands for the line (a stall's probe, or a live stream's requests, got no answer): told once, and the
     * line watched for its return (awaitLine), which goes on with it (lineBack) */
    private standForLine(): void {
        // (once for a drop: told again only after the line was back)
        if (this.standsGen === this.gen && lineDown() || !this.want) {
            return;
        }
        note('standing', this.want.id + ': the line (no answer at ' + timeOf(this.video).toFixed(1) + ')');
        this.standsGen = this.gen;
        // Nothing asked of the video's servers until the line is back (Engine.wait): requests that time out meanwhile
        // leave the browser trying to connect, and the first after the return wait behind them
        if (this.engine && this.engine.wait) {
            this.engine.wait(true);
        }
        awaitLine(true);
        // Told here (tell keeps quiet while the picture counts as moving), as a standing of its own: the ladder's later
        // failure for it says nothing more (tell's own bookkeeping)
        this.outage++;
        this.toldFor = this.outage;
        toast(tr('The connection dropped: the video carries on once it is back.'), 'info');
    }

    /** Its buffer has run dry where it plays (less than half a second ahead, and not enough to play on) */
    private dry(): boolean {
        var v = this.video;
        return bufferedEnd(bufferedOf(v), timeOf(v)) - timeOf(v) < 0.5;
    }

    /** Asks YouTube whether the live stream playing has ended (it gets no further at its head, for why). Ended: the
     * engine plays out what it has and ends, and the player's own end follows as a video's (at once, if it failed
     * meanwhile). Not ended, or no answer:
     * a failure takes the ladder's step; the head merely standing is waited out (the engine says so again). One ask
     * at a time; what the engine says meanwhile waits for its answer */
    private liveOver(engine: LivePlays, why: string): void {
        if (this.overAsking) {
            if (why !== 'stands') {
                this.overWhy = why;
            }
            return;
        }
        var want = this.want as Want;
        var self = this;
        this.overWhy = why;
        this.overAsking = true;
        this.overAskedAt = Date.now();
        this.overAskedPos = timeOf(this.video);
        this.overAskedOn = engine;
        if (!this.overAsks) {
            this.overSince = this.overAskedAt;
        }
        this.overAsks++;
        // (state: 'over', the live stream's own; 'offline', YouTube's answer that it is not live, OVER_DOUBT_MS; 'live';
        // 'unsure': no answer, or a refusal of another kind)
        var told = function (state: string): void {
            self.overAsking = false;
            if (self.want !== want || self.engine !== engine) {
                return;
            }
            var now = Date.now();
            var over = state === 'over';
            var offline = state === 'offline';
            if (offline) {
                self.overDoubt = self.overDoubt || now;
                // (its asks used up: an end, not a stand that never ends; nor after its decoder's failure, which the
                // engine does not tell again: its source closed, its entries return. The others it tells each tick)
                over = now - self.overDoubt >= OVER_DOUBT_MS || self.overAsks >= OVER_ASKS || self.overWhy === 'media';
            } else if (state === 'live') {
                self.overDoubt = 0;
            }
            note('live', want.id + (over ? ': the stream has ended' : offline ? ': offline, asked again before it is taken as ended (' + self.overWhy + ')' :
                ': the stream has not ended (' + self.overWhy + ')'));
            if (over) {
                problem('info', 'player', want.id + ': the live stream has ended' + (offline ? ' (offline for ' + Math.round((now - self.overDoubt) / 1000) + ' s)' : ''), 'why ' + self.overWhy);
                engine.finish();
                // (it failed meanwhile, the decoder or a download: what is left of it cannot play out to its end)
                if (self.overWhy !== 'stands') {
                    self.video.pause();
                    self.ended();
                }
            } else if (!offline) {
                self.failed(self.overWhy, true);
            }
            // (offline: waited on, not the ladder, whose requests would meet the same answer and give the video up; the
            // engine's next stand or failure asks again)
        };
        forgetStreams(want.id);
        // (by the method that plays: where the account's streams play because YouTube refuses a guest's request, a
        // guest's ask is refused too and says nothing of the stream, which was then never found to have ended)
        // (and of the iOS client where they came from it, as failed and renewInPlace ask anew)
        var had = this.streams && this.streams.sabr;
        streamsBy(want.id, !!this.streams && byAccount(this.streams), had && had.reloadToken || '', true, !!this.streams && !!this.streams.ios).then(function (s) {
            told(!s.live ? 'offline' : s.live.over ? 'over' : 'live');
        }, function (e: NoStreams) {
            told(!unanswered(e) && (!!e.ended || noneCanPlay(e)) ? 'offline' : 'unsure');
        });
    }

    /** A video format of a codec neither playing nor tried yet for this video (null: none left) */
    private otherCodec(s: Streams): Format | null {
        var tried = this.tries.kinds;
        var playing = kindOf((this.format as Format).mime);
        return pickFormat(startable(s).filter(function (f) {
            var kind = kindOf(f.mime);
            return kind !== playing && !tried[kind];
        }), linesFor(s));
    }

    /** New URLs for the formats playing (both tracks may fail, so requested once). If the formats differ or are
     * missing, restart from the current position (failed again, past the in-place try). */
    private renewInPlace(want: Want): void {
        // (this start's: a renewal outdated by another start sets only its own)
        var tries = this.tries;
        if (tries.renewing) {
            return;
        }
        tries.renewing = true;
        var self = this;
        var engine = this.engine as Engine;
        var itag = this.format ? this.format.itag : -1;
        var lmt = this.format ? this.format.lmt : '';
        var trackId = this.audioTrack ? this.audioTrack.id : null;
        var heard = this.audioFormat();
        var restart = function (e?: NoStreams): void {
            tries.renewing = false;
            if (self.engine !== engine) {
                return;
            }
            // (its refusal in the play log as a load's is)
            var failure = e ? self.noStreams(want, e) : '';
            // The way's streams refused outright (HTTP 403 on a line that holds), the other way not tried yet: the
            // renewal the ladder takes next for 'expired' would ask the same way the same and be refused alike (on the
            // TV 2026-12-08 a guest's second ask, refused 0.3 s before the switch it then took: lab/switch_seamless.mjs);
            // 'refused' takes that switch at once. Else as ever
            var s = self.streams;
            var refused = failure === 'refused' && cause('refused', self.line()) === 'cannot play' && !tries.switched && !!s && !s.only;
            self.failed(refused ? 'refused' : 'expired');
        };
        forgetStreams(want.id);
        // (by the method that plays: a live stream's by the account's streams too, with the token of a reload its
        // server asked for)
        var had = this.streams && this.streams.sabr;
        var token = had && had.reloadToken || '';
        var account = !!this.streams && byAccount(this.streams);
        var ios = !!this.streams && !!this.streams.ios;
        // (asked again only once a request by its method counts as hung, as by() asks: the account's way may first
        // start YouTube's player script, seconds past a guest's 3 s)
        patient(function (anew) { return streamsBy(want.id, account, token, anew, ios); }, function () {
            // (only for this renewal: not once another video, engine or start took over)
            if (self.want !== want || self.engine !== engine) {
                return false;
            }
            note('streams again', want.id + ': no answer yet (renewal)');
            return true;
        }, stuckFor(account)).then(function (fresh) {
            if (self.want !== want) {
                return;
            }
            if (self.engine !== engine) {
                tries.renewing = false;
                return;
            }
            var video = sameIn(fresh.videos, itag, lmt);
            var dub = fresh.audios.filter(function (t) { return t.id === trackId; })[0];
            var audio = dub ? self.soundIn(dub) : null;
            if (!video || !audio || !heard || audio.itag !== heard.itag || !(engine.renew as (v: Format, a: Format, sabr: Sabr | null) => boolean)(video, audio, fresh.sabr)) {
                restart();
                return;
            }
            tries.renewing = false;
            tries.renewedAt = Date.now();
            tries.inPlaceAt = 0;
            self.streams = fresh;
            self.format = video;
            self.audioTrack = dub;
        }, restart);
    }

    /** The ladder's end, or the streams' (why; e: the streams' refusal, where they did not come; first: at the load's
     * first asking, no failure before it). Where YouTube's player could not play it either (removed, not live yet,
     * refused alike to it; after a switch it did play) or YouTube's reason is the video's own (private, an age check,
     * the country), the player closes with that reason (cannotPlay). What only YouTube's player may get past (paid,
     * members-only, formats that came copy-protected to the account with a guest's refused too: onlyYouTubePlays;
     * the device's key system or the licence service failing, 'protection', also where the other method asked after
     * it failed too: "protection; then <its reason>") is offered to the viewer (offerYouTube; a Short is skipped
     * instead, as one no player can play: player/shorts.ts skip); anything else stops here with the reason, and OK
     * tries again (stopHere). Nothing is handed to YouTube's player by itself: a
     * connection, YouTube's trouble, a decoder or a start that would not move never leave this player */
    private giveUp(why: string, e?: NoStreams, first?: boolean): void {
        var want = this.want;
        var refusal = first ? e : undefined;
        if (want && refusal && (noneCanPlay(refusal) || refusal.refused)) {
            this.cannotPlay(want.id, refusal);
        } else if (/^protection\b/.test(why)) {
            // (not with the other method's refusal after the switch, a guest's bot check: not this video's reason)
            this.offerYouTube(why);
        } else if (e && onlyYouTubePlays(e)) {
            this.offerYouTube(why, e);
        } else if (want && refusal && saidOfVideo(refusal)) {
            this.cannotPlay(want.id, refusal);
        } else if (!this.againSoon(why)) {
            this.stopHere(why, e);
        }
    }

    /** On webOS 1-2, the player about to give up for the decoder (why 'media', also where the other way's streams
     * were refused after it): the pipeline is let go now, and OLD_RESTART_MS on the video starts once more where it was,
     * by itself, as the viewer's OK does after the stop (tryAgain: every way open to it again); the picture where it
     * stood shows meanwhile (coverAnew). Once: it fails again before the picture has played on a good while (failed:
     * STEADY_MS), the player stops as ever. Back ends the wait, as any start. True: it does so */
    private againSoon(why: string): boolean {
        var want = this.want;
        if (!want || this.tries.again || !oldEngine() || !/^media\b/.test(why)) {
            return false;
        }
        var self = this;
        var id = want.id;
        problem('warn', 'player', id + ': ' + why + ': once more by itself in ' + OLD_RESTART_MS / 1000 + ' s, its pipeline let go', 'why ' + why + ' · step again · ' + this.standing());
        want.t = this.position();
        this.coverAnew(this.streams, want);
        this.halt();
        releasePipeline(this.video);
        var gen = this.gen;
        note('again', id + ' at ' + want.t.toFixed(1) + ': ' + why + ', by itself in ' + OLD_RESTART_MS / 1000 + ' s');
        this.later(function () {
            if (gen === self.gen) {
                self.tryAgain(true);
            }
        }, OLD_RESTART_MS);
        return true;
    }

    /** A video only YouTube's player may play (why, e as giveUp: paid, members-only, rented, copy-protected where this
     * player does not play it): the player closes and the viewer is asked whether to play it there (onOfferYouTube,
     * with YouTube's reason in the app's language where it gave one) */
    private offerYouTube(why: string, e?: NoStreams): void {
        var want = this.want;
        if (!want) {
            return;
        }
        // A Short is never offered (YouTube's player only for the few kinds it alone plays, as a paid film): the Shorts go
        // on with the next one; several in a row: the screen closes, saying the app cannot play it
        if (this.shortsOn) {
            problem('warn', 'player', want.id + ': a Short skipped: ' + why, 'why ' + why + ' · ' + this.standing() + (e ? ' · ' + rawOf(e) : ''));
            if (!this.shorts.skip()) {
                this.stop();
                toast(cannotPlayText(''), undefined, PROBLEM);
            }
            return;
        }
        problem('warn', 'player', want.id + ': offered YouTube\'s player: ' + why, 'why ' + why + ' · ' + this.standing() + (e ? ' · ' + rawOf(e) : ''));
        var id = want.id;
        var t = this.position();
        var self = this;
        this.close();
        // Free the TV's decoder for YouTube's player, should the viewer take it
        releasePipeline(this.video);
        this.onClosed();
        var gen = this.gen;
        // (copy-protected formats: the reason is the app's own word, for the Error log; YouTube gave the viewer none)
        (e && !protectedOnly(e) ? saidReason(id, e) : Promise.resolve('')).then(function (reason) {
            // (another video started meanwhile: not asked)
            if (gen === self.gen && !self.want) {
                self.onOfferYouTube(id, t, reason);
            }
        });
    }

    /** The ladder gave up on the video (why, e as giveUp): nothing closes, the video stands where it was with its engine
     * stopped, a toast says why (YouTube's reason where it gave one, else that this player could not play it), and the
     * info bar stays up with what OK does now: try it again (tryAgain) */
    private stopHere(why: string, e?: NoStreams): void {
        var want = this.want;
        if (!want) {
            return;
        }
        var id = want.id;
        var self = this;
        this.giveUpStart();
        // (after the halt: it moves the generation on)
        var gen = this.gen;
        awaitLine(false);
        note('stopped', want.id + ' at ' + want.t.toFixed(1) + ': ' + why);
        problem('err', 'player', want.id + ': stopped: ' + why, 'why ' + why + ' · ' + this.standing() + (e ? ' · ' + rawOf(e) : ''));
        this.stopped = true;
        // (a stream waited for, its asking given up on: its words go, OK tries again as for any stop)
        this.upcoming = null;
        this.liveWait.hide();
        var of = cause(why, this.line());
        // (NO_SABR, NO_SIGN_IN: the app's own words, for the Error log)
        var reason = e && saidOfVideo(e) && !noneCanPlay(e) ? saidReason(id, e) : Promise.resolve('');
        var signIn = !!e && e.status === 'NO_SIGN_IN';
        // (YouTube's bot check refuses this connection, not the video, and a signed-in account is the way past it:
        // said so, where it read "could not play this video" and nobody knew why)
        var bot = !!e && botRefused(e);
        reason.then(function (said) {
            if (gen !== self.gen) {
                return;
            }
            // (the line down or YouTube not answering first: a refusal by the bot check may be the first of two
            // failures, the other the cause)
            toast(said || (of === 'youtube' ? tr('YouTube has not been answering properly for a while.') :
                of === 'line' ? tr('The connection has been down for a while.') :
                bot ? tr('YouTube wants a signed-in account before it plays videos here (its bot check).') :
                signIn ? tr('YouTube did not take the sign-in. Press OK to try again.') : tr('StreamCloud could not play this video.')), undefined, PROBLEM);
        });
        this.osd.setMessage(tr('Press OK to try again.'));
        this.showOsd(false);
        this.onChange();
    }

    /** The ladder goes on from kind was: one that has not shown a picture in this start, by the start's or the
     * decoder's own word, is remembered (told to the streams once another kind moves: kindMoves). Not a failure of a
     * kind that has played in this start (a renewal's or a retry's start anew in it leaves `moving` false: an HDR video
     * that had played for minutes took HDR away for the run so), nor the server's or the line's */
    private kindFailed(was: string, why: string): void {
        if (this.showedNone(was, why)) {
            this.tries.unstarted[was] = true;
        }
    }

    /** Whether a failure (why) of kind was in this start is the kind's: no picture in it, by the start's or the
     * decoder's own word (kindFailed) */
    private showedNone(was: string, why: string): boolean {
        return !this.moving && !this.showed[was] && (why === 'it did not start' || why === 'media');
    }

    /** A picture moves in kind: the kinds the ladder went on from without one are told (an HDR one is left alone for
     * the rest of this run: api/streams.ts hdrFailed; AV1 on webOS 5 is kept for the TV either way: av1Told) */
    private kindMoves(kind: string): void {
        this.showed[kind] = true;
        av1Told(kind, true);
        var unstarted = this.tries.unstarted;
        delete unstarted[kind];
        var told = false;
        for (var failedKind in unstarted) {
            hdrFailed(failedKind);
            av1Told(failedKind, false);
            told = true;
        }
        this.tries.unstarted = {};
        // (the playing video's own list too: its quality menu and its HDR switch offer no format of that kind from now)
        if (told && this.streams) {
            reread(this.streams);
        }
    }

    /** The picture has moved for FRAMES_AHEAD_MS in this start, by which a TV has set its picture to the format's
     * range: where the format is in HDR, the TV is asked whether its picture is (stats-box.ts noteFlat: a local call,
     * once a video; one in SDR is noted for the Error log). Off the start's path, by the timer that fetches the frames
     * ahead; an answer that comes after the player has gone on (closed, another video or format) is dropped */
    private flatCheck(): void {
        var self = this;
        var gen = this.gen;
        var want = this.want;
        var f = this.format;
        if (!want || !f || !hdrOf(f.mime) || this.flatAsked === want.id) {
            return;
        }
        this.flatAsked = want.id;
        noteFlat(want.id, f, function () { return gen === self.gen && self.format === f; });
    }

    /** The method's tried kinds forgotten (its other method's list comes): those that showed no picture with them. All
     * of a method's kinds failing is the method's fault, not the decoder's: told at the next picture, HDR was left
     * alone for the run after a video that then played by the other method */
    private kindsAnew(): void {
        this.tries.kinds = {};
        this.tries.unstarted = {};
    }

    /** Buffered ahead of the playhead (s) */
    private aheadS(): number {
        var t = timeOf(this.video);
        return bufferedEnd(bufferedOf(this.video), t) - t;
    }

    /** The ladder's switch from the guest's streams (s) to the account's, made in place where it can be: the guest's
     * engine's requests held (else refused again and again meanwhile) while the account's streams are asked for (one
     * /player request; at hand if fetched ahead), the picture playing on what is buffered, then the account's engine
     * goes on in the same pipeline from where each track's buffer ends (handOverTo): no pause, no emptying, no seek,
     * no cover, nothing the viewer sees. Where that cannot be (the streams refused, no format of the same codecs, the
     * engine no longer free to hand over), the switch as ever (switchAnew): a start anew by the account's streams
     * where the picture stood */
    private handOverOrSwitch(want: Want, s: Streams, why: string, played?: Source): void {
        var self = this;
        var engine = this.engine as Engine;
        var id = want.id;
        this.handing = engine;
        if (engine.wait) {
            engine.wait(true);
        }
        // (a format switch not placed yet would keep its own requests going, refused too, and keep the engine from
        // handing over: given up, the tracks go on with what they hold; one under way finishes, then holds)
        if (engine.settleSwitches) {
            engine.settleSwitches();
        }
        note('handover', id + ' at ' + timeOf(this.video).toFixed(2) + ', buffered ' + ranges(bufferedOf(this.video)) + ': ' + why + ', the account\'s streams asked to go on with');
        patient(function (anew) { return sabrStreams(id, '', anew); }, function () {
            if (self.handing !== engine) {
                return false;
            }
            note('streams again', id + ': no answer yet (handover)');
            return true;
        }, stuckFor(true), true).then(settle, function () { settle(null); });
        // (the account's streams in, or refused: null)
        function settle(fresh: Streams | null): void {
            if (self.handing !== engine) {
                return;
            }
            self.handing = null;
            // (another engine or video since: the viewer's pick of a format or a sound; a refusal there is its own)
            if (self.engine !== engine || self.want !== want) {
                return;
            }
            var done: Handed = fresh ? self.handOverTo(fresh, why) : 'unfit';
            var fallback = function () { self.switchAnew(want, s, why, played, !!fresh); };
            if (done === 'busy') {
                // (the engine has its own hold on the buffers just now, a switch of format or a seek: tried again at the
                // stall watch's next looks while enough is buffered ahead, else the switch as ever: handOverPrepared)
                note('handover', id + ': the engine is busy: tried again while ' + HANDOVER_AHEAD_S + ' s are buffered ahead');
                self.prepared = { engine: engine, streams: fresh as Streams, why: why, fallback: fallback };
            } else if (done !== 'handed') {
                fallback();
            }
        }
    }

    /** The ladder's switch to the other way's streams as it has always been made: the picture where it stood over the
     * element until the new start's moves (coverAnew), the old engine stopped (its pipeline kept, emptied), the kept
     * streams forgotten (kept: the account's, just come for a handover that could not be made, stay), and the video
     * started anew where it was by the other way (switchWay) */
    private switchAnew(want: Want, s: Streams, why: string, played?: Source, kept?: boolean): void {
        want.t = this.position();
        this.coverAnew(s, want);
        this.stopAnew(want, s);
        if (kept) {
            forgetGuestStreams(want.id);
        } else {
            forgetStreams(want.id);
        }
        this.switchWay(by(want.id, !byAccount(s), ''), why, played);
    }

    /** The guest's engine hands its pipeline over as it plays, and an engine of the account's streams (fresh) goes on
     * in it (sabr-engine.ts takeOver) with formats of the same codecs as the buffers hold (engine.ts handoverFormat:
     * the same itag first; the sound of the same track): the player's streams, format and sound are those from here
     * on, the way switched (no switch back) but not as a start anew (Tries.handedOver). The sound goes on as the
     * buffer holds it (the account's copy of it) and the copy Settings name, where another of its type, follows in
     * place: about AUDIO_SWITCH_S on where the viewer asked for it (soundNow: resound, or a sound asked for and not
     * made yet, soundAsked), else from where the sound's buffered run ends; one of another type, not asked for, does
     * not follow: the video goes on in the buffer's sound (soundKept). more: made for more than the guest's
     * streams have (a sound, a quality) in place of a start anew that left the tries alone, not because the guest's
     * way is closed (a refusal's, one ahead of a refusal point): the ladder may still switch back to it should the
     * account's streams fail later. why: for the Error log. 'handed', or 'busy' (the engine not free to hand over
     * now: a seek, a window; untouched), 'unfit' (nothing to go on with: no such formats, streams of another kind,
     * or a sound asked for with no copy of the buffer's to go on with until it follows) */
    private handOverTo(fresh: Streams, why: string, soundNow?: boolean, more?: boolean): Handed {
        var engine = this.engine;
        var want = this.want;
        var format = this.format;
        var heard = this.audioFormat();
        var track = this.audioTrack;
        if (!engine || !engine.handOver || !want || !format || !heard || !track || !fresh.sabr || !!fresh.drm || !!fresh.live) {
            return 'unfit';
        }
        // (what the buffers hold, not a switch asked and not placed: handOverOrSwitch gave that up)
        var held = engine.holding ? engine.holding() : [format, heard];
        var guestTracks = this.streams ? this.streams.audios.length : 0;
        // (the same sound track, or the only one on both sides: never another language)
        var dub = trackIn(fresh.audios, track);
        if (dub && dub.id !== track.id && (fresh.audios.length > 1 || guestTracks > 1)) {
            dub = null;
        }
        var video = handoverFormat(held[0], fresh.videos);
        // (the sound the player takes the track to play, audioOf, in the codec of the buffer: else the player would
        // name and blame a sound that is not playing. Where Settings name one of another type, not asked for (surround,
        // auto's first, where a guest's list had stereo AAC alone and its buffer holds that), the buffer's sound goes on,
        // kept for the rest of the video with Voice boost and Stable volume as Settings say (soundKept: those switched
        // in place, the same type): a buffer takes no other codec in place, and
        // the start anew for it stood 2.3 s and went back 2.8 s, 25 MB fetched again, on the TV in the big run's H1
        // (2026-12-18, issue #21's case); YouTube's own TV app meets no such switch, playing the account's streams from
        // its first request)
        var setting = dub ? audioOf(dub) : null;
        var now = soundNow || this.soundAsked === want;
        var fit = dub ? soundFit(held[1], dub, '', !now) : null;
        var named = fit === null ? null : audioOf(dub as AudioTrack, fit);
        if (!video || !named) {
            note('handover', want.id + ': the account\'s streams have no ' + (video ? held[1].mime + ' in this sound track' : held[0].mime) + ' to go on with');
            return 'unfit';
        }
        // (a sound the viewer asked for: the buffer's sound goes on as the account's copy of it, and the copy named
        // follows by a switch in place about AUDIO_SWITCH_S on. With no such copy there is nothing to go on with until
        // then: the caller's start anew. Not asked for (a guest's plain sound where Settings name the boost a guest has
        // not): handed over as the named one, the buffer's segments told under its name as a format of the same
        // codec's are (sabr-engine.ts takeOver), so the server sends it from where the buffered run ends, its init
        // first: nothing removed, nothing fetched twice, on the weak line a refusal's handover is made for)
        var copy = now ? copyIn(dub as AudioTrack, held[1]) : null;
        if (now && !copy) {
            note('handover', want.id + ': the account\'s sound track has no copy of the ' + held[1].itag + ' playing to go on with until the sound asked for follows');
            return 'unfit';
        }
        var audio = copy || named;
        var h = engine.handOver();
        if (!h) {
            return 'busy';
        }
        var self = this;
        var next: SabrEngine = new SabrEngine(this.video, fresh.sabr, function (failed) { self.engineFailed(next, failed); });
        this.skipsFor(next);
        this.engine = next;
        this.streams = fresh;
        this.format = video;
        this.audioTrack = dub;
        if (!more) {
            this.tries.switched = true;
        }
        this.tries.handedOver = true;
        this.prepared = null;
        this.soundAsked = null;
        this.soundKept = fit || '';
        next.takeOver(h, video, audio);
        if (!sameFormat(audio, named)) {
            // (heard in about AUDIO_SWITCH_S, the buffered sound removed from there: a decoder failure right after is
            // the sound's to answer for, soundSuspect. Not so the named sound of a handover nobody asked a sound at:
            // that one is heard tens of seconds on, and a failure now is not blamed on a sound that does not play yet)
            next.switchAudio(named, AUDIO_SWITCH_S);
            this.soundAt = Date.now();
        }
        this.holdsScript();
        this.osd.setQuality(linesOf(video), video.fps, codecName(video.mime), this.way(), !!hdrOf(video.mime), formatMore(video), this.soundTag());
        // (drawn anew by the tick where a switch is still ahead of the playhead)
        this.taggedHeight = 0;
        problem('info', 'player', want.id + ': went on by the account\'s streams in place at ' + timeOf(this.video).toFixed(2) + ' (' + why + ')',
            'buffered ' + ranges(bufferedOf(this.video)) + ' · video ' + held[0].itag + ' -> ' + video.itag + ' · audio ' + held[1].itag + ' -> ' +
            (now ? audio.itag + (sameFormat(audio, named) ? '' : ', then ' + soundCopy(named) + ' in place') :
                (sameFormat(held[1], named) ? String(named.itag) : soundCopy(named) + ' where its run ends') +
                (fit ? ', ' + fit + ' kept for this video (' + (setting as Format).itag + ' named is of another type)' : '')));
        // (the Sound panel, if open, offers what the account's streams have)
        this.soundChanged();
        return 'handed';
    }

    /** A handover in place whose first segment from the account's server did not go on where the guest's buffer
     * ended (sabr-engine.ts follows: the numbers or times not those handed over): the video started anew where it
     * was by the account's streams, as the ladder's switch did before handovers (switchAnew's way; it counts as such
     * a switch: api/streams.ts switchedToSabr) */
    private handOverFailed(want: Want, s: Streams): void {
        problem('warn', 'player', want.id + ': the account\'s streams did not go on where the guest\'s ended: started anew there by them', this.standing());
        this.tries.handedOver = false;
        want.t = this.position();
        this.coverAnew(s, want);
        this.stopForLoad();
        this.load(by(want.id, true, ''), 'handover');
    }

    /** On a TV whose guest's media is refused past a point (api/streams.ts guestCut), a guest's video that runs past
     * it is handed over to the account's streams a moment after its picture moves (HANDOVER_ASK_MS; handOverSoon),
     * before its engine would ask for media there (it loads 30 s ahead): one /player request, off the start's path (the
     * start stays the guest's, the faster), in place of the refused request, a renewal and its refusal, and with nobody
     * signed in none (someoneSignedIn). Only for the player's own guest engine (dash.ts: not Android's own player, a
     * live stream's, a copy-protected video's), not after a decoder failure in the playback */
    private handOverAhead(want: Want): void {
        var at = guestCut();
        var s = this.streams;
        var engine = this.engine as Engine;
        var f = this.format;
        if (!at || !s || !(engine instanceof DashEngine) || byAccount(s) || s.live || s.drm || !f || f.duration > 0 && f.duration <= at || this.tries.handedOver || this.tries.mediaFailed) {
            return;
        }
        var self = this;
        var id = want.id;
        var guest: DashEngine = engine;
        someoneSignedIn().then(function (someone) {
            if (!someone) {
                throw NOBODY;
            }
            note('handover', id + ': a guest\'s media is refused here from ' + Math.round(at) + ' s on: the account\'s streams asked to go on with');
            return sabrStreams(id);
        }).then(function (fresh) {
            if (self.want !== want || self.engine !== engine) {
                return;
            }
            self.handOverSoon(guest, fresh, 'ahead of ' + Math.round(at) + ' s');
        }, function (e) {
            if (e !== NOBODY) {
                note('handover', id + ': the account\'s streams did not come (' + (e && (e as NoStreams).status || e) + '): the guest\'s play on');
            }
        });
    }

    /** Runs run ms after a start's picture began to move, if that start still plays (nor was begun anew in place,
     * playFormat: its own steps follow) */
    afterMoving(ms: number, run: () => void): void {
        var self = this;
        var gen = this.gen;
        var movedAt = this.movedAt;
        setTimeout(function () {
            if (gen === self.gen && self.moving && movedAt === self.movedAt) {
                run();
            }
        }, ms);
    }

    /** What a start asks for as its picture moves: the details if their first request failed, the subtitles, a still music
     * video's frames, the account's list where the guest's is short of what the video has for this TV */
    private beside(): void {
        this.startAi();
        this.askInfo();
        this.loadCaption();
        this.checkStill();
        this.fullerLater();
    }

    /** The handover nobody waits for, made where a segment of the video has come whole, not in the middle of one
     * (dash.ts offers); busy there, at the next one's end or at the stall watch's looks (handOverPrepared) */
    private handOverSoon(guest: DashEngine, fresh: Streams, why: string): void {
        var self = this;
        // (one asked for by a refusal, the viewer or the fuller list waits already: that one goes on)
        if (this.prepared && this.prepared.engine === guest) {
            return;
        }
        // (nor with the line down: the account's engine would ask into it, the guest's is held: standForLine)
        this.prepared = { engine: guest, streams: fresh, why: why, wait: function () { return lineDown() || guest.midSegment(); } };
        guest.offers(function () {
            self.handOverPrepared(true);
            // (nothing to go on with: the guest's play on)
            if (!self.prepared) {
                guest.offers(null);
            }
            return self.engine !== guest;
        });
    }

    /** A handover whose engine was not free (prepared), tried again: made, or let go where the engine is no longer the
     * one it was for, or nothing fits. One for a refusal (fallback: the ladder's switch as ever) goes to its switch if
     * it is not made, or once less than HANDOVER_AHEAD_S is buffered ahead with the engine still busy, or its looks
     * are used up (looks). offered: at a segment's end (handOverSoon), no look of the stall watch's: counted as none.
     * now: in the middle of a segment too (jumpTo); busy, it waits on */
    private handOverPrepared(offered?: boolean, now?: boolean): void {
        var p = this.prepared;
        if (!p || p.wait && !now && p.wait()) {
            return;
        }
        if (p.engine !== this.engine) {
            this.prepared = null;
            return;
        }
        var done = this.handOverTo(p.streams, p.why, p.soundNow, p.more);
        if (done === 'busy' && (offered || !(p.fallback && (this.aheadS() < HANDOVER_AHEAD_S || p.looks !== undefined && --p.looks <= 0)))) {
            return;
        }
        this.prepared = null;
        if (done === 'handed') {
            if (p.then) {
                p.then();
            }
        } else if (p.fallback) {
            note('handover', (this.want ? this.want.id + ': ' : '') + (done === 'busy' ? 'still busy with ' + this.aheadS().toFixed(1) + ' s ahead' : done) + ': the switch as ever');
            p.fallback();
        }
    }

    /** A test on a TV (__meetube.handOver, debug.ts): the playing engine hands its pipeline over as it plays to a new
     * engine of the account's streams, asked anew (one /player request), by the very code a guest's video is handed
     * over by (handOverTo), so that it can be measured where no guest's streams are to be had (YouTube's bot check):
     * a video played by the account's streams hands over to them again. overlap: each track's last whole segment is
     * not told, so the new engine appends it again over what is there, as after a guest's buffer that ended in the
     * middle of a segment. soundNow: handOverTo's (a sound Settings name in place of the one playing, set in memory
     * before, follows about AUDIO_SWITCH_S on as a sound the viewer asked for does: resound; else where the buffered
     * run ends). up: the format Auto starts the account's list with then follows in place (fullerInPlace), as a
     * guest's short list goes up to the account's (fullerLater): for a video started below it, Settings › Quality
     * lower in memory until just before. What came of it, in words */
    debugHandOver(overlap?: boolean, soundNow?: boolean, up?: boolean): Promise<string> {
        var want = this.want;
        if (!want || !this.engine || !this.engine.handOver) {
            return Promise.resolve('no engine that hands over');
        }
        var engine: Engine = this.engine;
        var self = this;
        return sabrStreams(want.id, '', true).then(function (fresh) {
            if (self.want !== want || self.engine !== engine) {
                return 'another video by then';
            }
            if (overlap) {
                var own = (engine.handOver as () => Handover | null).bind(engine);
                engine.handOver = function () {
                    var h = own();
                    if (h) {
                        h.tracks.forEach(function (t) { t.pieces.pop(); });
                    }
                    return h;
                };
            }
            var done = self.handOverTo(fresh, overlap ? 'a test, its last segments again' : 'a test', soundNow);
            if (overlap) {
                delete engine.handOver;
            }
            var first = up && done === 'handed' ? startFormats(fresh) : null;
            if (first) {
                self.fullerInPlace(first.video);
            }
            return done;
        });
    }

    /** The account's higher format (up) taken in place, its streams having gone on in the pipeline (handOverTo): the
     * format handed over plays on and up follows by the engine's switch, as a quality picked in the codec playing
     * does. Where that cannot be right then (a pick waiting to be played), Auto's steps take it up from the
     * account's list as they do */
    private fullerInPlace(up: Format): void {
        var now = this.format;
        if (!now || up === now) {
            return;
        }
        var done = this.switchInPlace(up, kindOf(up.mime) === kindOf(now.mime));
        note('fuller', (this.want ? this.want.id : '') + ' at ' + this.position().toFixed(1) + ': the account\'s list taken in place, ' + linesOf(now) + ' -> ' +
            linesOf(up) + (done ? '' : ' (not switched now)'));
        if (done) {
            this.onChange();
        }
    }

    /** The switch to the other way (source), once in a start, every codec open to it again; why: the switch's reason,
     * back: the way that played (load) */
    private switchWay(source: Source, why: string, back?: Source): void {
        this.tries.switched = true;
        this.kindsAnew();
        this.load(source, why, back);
    }

    /** OK on a video the player gave up on: started again where it was, as a first start (every
     * way open to it again). byItself: the player's own try before giving up (againSoon), told so in its tries */
    private tryAgain(byItself?: boolean): void {
        var want = this.want;
        if (!want) {
            return;
        }
        note('again', want.id + ' at ' + want.t.toFixed(1));
        this.stopped = false;
        this.osd.setMessage('');
        this.tries = noTries();
        this.tries.again = !!byItself;
        dropRoom();
        forgetStreams(want.id);
        this.load();
        this.onChange();
    }

    /** Release the video: stop the engine (its pipeline kept for the next, or left playing to go where the caller said
     * so before: leaveFor, leaveSoon), clear data and timers. Returns the video it played (with position and details),
     * or null. */
    private reset(keep?: boolean): Want | null {
        this.hideNotices();
        this.upcoming = null;
        this.liveWait.hide();
        clearTimeout(this.endTimer);
        this.endHeld = null;
        // (a sound choice still resting, or its answer on its way, was the video before's)
        clearTimeout(this.soundTimer);
        this.soundWas = null;
        this.soundGen++;
        // (so was a held speed key's start anew at the new pace, still resting: setSpeed. The next start sets its own
        // pace as it makes its engine; fired under it, this one changed the pace in force between that start's steps)
        clearTimeout(this.paceTimer);
        var was = this.want;
        this.keepNow();
        // Drop the primed video and the poster over it, unless it is being taken over
        if (!keep) {
            this.dropPrimed();
            this.hidePoster();
        }
        if (was) {
            was.info = this.detailsNow();
            was.t = this.position();
            was.itag = this.format ? this.format.itag : was.itag;
            was.audioId = this.audioTrack ? this.audioTrack.id : was.audioId;
            // (its subtitles are in it as its start or the viewer set them: setCaption, load; none set, the streams not
            // in yet, it comes back with those Settings name)
            was.loop = this.loop;
            was.sped = false;
            // (a guest's video played on with none of its media refused: past where this TV's was refused, that is
            // lifted)
            if (this.streams && !byAccount(this.streams) && this.tries.refusedAt < 0 && !this.tries.jumped && this.tries.from >= 0) {
                guestCutPassed(this.tries.from, was.t);
            }
            // (a guest's live stream played long with none of its media refused: their refusal is lifted)
            if (this.streams && this.streams.live && !byAccount(this.streams) && !this.tries.liveRefused && Date.now() - this.askedAt >= GUEST_LIVE_PLAYED_S * 1000) {
                guestLivePlayed();
            }
        }
        this.handing = null;
        this.prepared = null;
        this.unhide(false);
        if (this.report) {
            // The report's last time, as YouTube stores it (the element may hold Up next's video by now)
            if (was && this.watchLength > 0) {
                this.onWatched(was.id, Math.min(1, this.report.time / this.watchLength), this.report.time);
                // (Android: its card on the TV's home screen, as it was left; not a Short's)
                if (this.onLeftAt && !this.shortsOn) {
                    // (its title from its streams or its details: a video started by its id alone has none of its own)
                    var named = this.streams;
                    var info = was.info;
                    this.onLeftAt({ id: was.id, title: named && named.title || info && info.title || was.title,
                        channel: named && named.channel || info && info.channel || was.channel, t: this.report.time, whole: this.watchLength,
                        published: info && info.published || '',
                        next: this.endOffered || this.following(true) });
                }
            }
            // At the player's position (the element may hold Up next's video by now)
            this.report.stop(was ? was.t : timeOf(this.video));
            this.report = null;
            this.watchLength = 0;
        }
        this.endOffered = null;
        this.want = null;
        this.gen++;
        this.streams = null;
        this.format = null;
        this.audioTrack = null;
        this.soundKept = this.codecWas = '';
        this.infoAsked = false;
        this.infoLater = this.replaysLater = null;
        this.replaysAsked = null;
        this.textsDue = false;
        this.soonFrom = null;
        // (and their marks off the bar at once: drawn anew as the next video's length, parts and chapters come)
        this.segments = [];
        this.offeredPart = -1;
        this.osdMarks.draw([], [], 0);
        this.setReplays(null);
        this.osdSeek.set(null);
        this.chapterRow.setFrames(null);
        this.watch.seek.set(null);
        this.skipped = {};
        this.skippedFrom = -1;
        this.loadedFrom = -1;
        clearTimeout(this.skipTimer);
        this.skipTimer = 0;
        this.setCaption(null);
        clearTimeout(this.jumpTimer);
        clearTimeout(this.startTimer);
        clearTimeout(this.retryTimer);
        this.retryNow = null;
        awaitLine(false);
        this.stopped = false;
        this.played = false;
        this.outage++;
        this.restStalls();
        this.chat.stop();
        if (this.over) {
            this.over.close();
        }
        this.clearJump();
        this.jumping = false;
        // (the jump keys' run was the video before's: a key still held as the next one moves at once, taken over
        // loaded, would go on at that hold's step, or by chapters from where its first press was)
        this.presses = noPresses();
        this.land();
        // (a go-on after a drop was that video's: a request of the next one's failing late is not left to it)
        this.wentOnAt = 0;
        if (this.engine) {
            this.engine.stop();
            this.engine = null;
        }
        return was;
    }

    /** Release and hide (Back, the end, an offer of YouTube's player, the background); returns the video it played, or null */
    private close(keep?: boolean): Want | null {
        // (asked before the engine stops: the pipeline it leaves is the same one)
        var hdr = !!hdrOf(pictureKind());
        // (in HDR: left playing by the engine's stop, a paused one told to play first, and let go right after it, before
        // the screen is drawn: outOfHdr; not with the app hidden, where the background's release lets it go)
        var cut = hdr && !keep && !document.hidden;
        var unheard = cut && this.playOut();
        if (cut) {
            leaveSoon(this.video);
        }
        var was = this.reset(keep);
        unleave();
        if (cut) {
            this.outOfHdr();
            // (its sound as the player has it again, the video gone)
            if (unheard) {
                this.video.muted = this.volumeMuted;
            }
        }
        this.shortsMode(false);
        this.showMusic(null, '');
        this.listPanel.close();
        // Previews play in the same video, at normal speed; the next video opened starts at Settings' Playback speed (a
        // speed chosen carries on while the player stays open: startingSpeed)
        this.setSpeed(1);
        this.speedDefault = NaN;
        this.filling.hide();
        this.spinner.hide();
        this.upNext.hide();
        this.watch.clear();
        // (the info bar hidden, not put away as while the player is open: nothing of it kept drawn behind the screens)
        this.osd.close();
        // (Stats for nerds left on: it listens to the TV again as the next video plays)
        this.stats.idle();
        this.view(false);
        // Android: the TV's own rate again for the screens
        preferFrameRate(0);
        // (the next video's or Short's first answer fetched ahead: no start comes for it now; kept paused, the video may
        // come back within the answer's keep time, and its next with it)
        if (!keep) {
            dropFirstAhead();
        }
        if (was) {
            this.onChange();
        }
        return was;
    }

    /** The player closes on a pipeline in HDR: let go at once, in the close's own turn, before the screen under the
     * player is drawn. A TV keeps its whole picture in HDR, the screens with it, as long as an HDR pipeline lives, kept
     * paused and hidden too (seen on the LG TV, 2026-11-25: HDR-bright screens 15 s and more after Back), and leaves
     * HDR 0.07 s after the release is asked. Letting go holds the page's thread while the TV tears the pipeline down:
     * ~0.25 s for one that plays, a second for one that was paused, which is why the close leaves it playing
     * (pipeline.ts leaveSoon, playOut). Let go a frame after the screen was drawn (from 2026-11-25), the screens showed
     * in HDR ~0.15 s and the TV faded them to SDR; let go first, the TV is out of HDR 0.08 s after Back (77-93 ms) and
     * the screens come in SDR 0.30 s after it (median; 0.05 s before), the page answering keys at 0.48 s (0.40 s
     * before): on the 2017 LG, 12 Backs each way (tools/tv-bench/lab/review_hdr_out.mjs), the owner's choice of
     * 2026-12-07 ("When you leave the player, HDR should always be cut immediately"). The next start opens a fresh
     * pipeline with nothing to tear down */
    private outOfHdr(): void {
        if (letGoLeft(this.video)) {
            note('out of HDR', 'the pipeline let go as the player closed, as it played');
        } else if (!this.want && !this.peek && hdrOf(pictureKind())) {
            // (kept: it could not be left playing)
            note('out of HDR', 'the pipeline let go as the player closed');
            this.release();
        }
    }

    /** The player closes on a video in HDR that stands paused with its picture loaded: told to play, unheard, until its
     * pipeline goes (close: leaveSoon then leaves it playing, outOfHdr lets it go as it plays). The TV
     * lets a playing pipeline go in ~0.3 s and takes a second or more for a paused one, and the page stands still that
     * long under the screen just shown: on the 2017 LG the page stood 0.31-0.37 s after Back five times of five this
     * way, against 1.0-1.4 s five times of eight paused (tools/tv-bench/lab/review_hdr_out.mjs, 2026-12-07; one kept
     * and emptied has nothing to play and does not go sooner, video.ts unloadVideo). Not one hidden up to a skipped
     * part's end (its mute is the hiding's, given back by the reset: unhide), nor in Android's web view, whose
     * pipelines were not measured. True where it was told so: the close gives the sound back once it has gone */
    private playOut(): boolean {
        var v = this.video;
        if (v.paused && !v.ended && !v.seeking && v.readyState >= 3 && !this.peek && !this.hideUntil && !android()) {
            v.muted = true;
            playVideo(v);
            return true;
        }
        return false;
    }

    private view(shown: boolean): void {
        if (shown !== this.shown) {
            this.shown = shown;
            this.clock.show(shown, this.osd.shown);
            setShown(this.el, shown);
            // (a song screen moving only while the player shows, in the style Settings may have changed meanwhile)
            if (this.song && this.song.showing) {
                this.showMusic(this.streams, this.song.showing);
            }
            // (Still music videos switched on in Settings meanwhile: the playing video looked at now)
            if (shown && this.moving) {
                this.checkStill();
            }
            this.holdsScript();
            this.onShown(shown);
        }
    }

    /** YouTube's player script, for signed-in videos: kept while the player is open (without it a signed-in video
     * after one longer than a minute started in 4.3 s, with it 1.5 s: da5847ff); on a small or old TV (room.ts
     * smallTv) only while an account's video plays, so that a guest's video after one does not play beside its
     * worker (~45 MB) for as long as the player stays open. Asked as the player shows or hides and at each start
     * (playFormat), so that it follows the way the video plays; returns whether it is held. (With the player closed
     * it stays while the app is in front, but on a small TV: the constructor's keepsScript) */
    private holdsScript(): boolean {
        var on = this.shown && (!smallTv() || !!this.streams && byAccount(this.streams));
        holdScript(on);
        return on;
    }

    /** The info bar's fade as light the picture is where the bar covers it (ui/picture-light.ts: the storyboard's
     * frame at the position). Only once the picture moves: before, its storyboard's picture would be fetched beside
     * the start's first media (the bar keeps the last video's state meanwhile, set again here as it moves) */
    private lightOsd(): void {
        if (!this.moving) {
            return;
        }
        var self = this;
        var want = this.want;
        frameLight(this.streams ? this.streams.storyboard : null, this.position(), function (light) {
            if (self.want === want) {
                self.osd.setPicture(light === null ? '' : light ? 'light' : 'dark');
            }
        });
    }

    /** The current position, or where a seek waiting for its media goes (so a reload or a switch lands where the viewer
     * jumped); before the picture moves, the start position (so a switch keeps it) */
    private position(): number {
        if (this.hideUntil) {
            // (hidden up to a part's end before the place a start asked for: that place)
            return this.want ? Math.max(this.hideUntil, this.want.t) : this.hideUntil;
        }
        if (!this.moving && this.want) {
            return this.want.t;
        }
        var to = this.engine && this.engine.seekTarget ? this.engine.seekTarget() : -1;
        if (to >= 0) {
            return to;
        }
        // (paced: by the video's fitted clock, sound.ts shownTime)
        var t = shownTime(this.video);
        // (an element whose media failed has let its time go on webOS 1.x and tells 0: where the tick last saw the
        // picture. Issue #19's webOS 1.4 TV: three stops told "at 0.0", the bar at 0:01, OK starting from the beginning)
        return t > 0 || !this.timeLost() ? t : this.lastAt;
    }

    /** The element at 0 no longer tells the video's place: its media failed, or nothing is in it with no jump on its
     * way (issue #19's webOS 1.4 TV after a failure: "at 0.00 of -", no error on the element at some of them). Asked
     * only where the element tells 0 */
    private timeLost(): boolean {
        var v = this.video;
        return !v.seeking && (!!v.error || !bufferedOf(v).length);
    }

    /** Clean picture (Settings › Screens › Player): OK, Left, Right and a start leave the video as it is, no info bar for
     * them. False while the bar shows (Up brought it, or an error's text): they go on it as ever; nor on the Shorts screen */
    private clean(): boolean {
        return prefs().cleanPicture && !this.osd.shown && !this.shortsOn;
    }

    /** The info bar as a key or a jump shows it: not over the watch page, nor with Clean picture but for a jump aimed on
     * the bar itself (onIt: it may hide by itself under a finger or a pointer held still) */
    private showBar(onIt?: boolean): void {
        if (!this.watch.shown && (onIt || !this.clean())) {
            this.showOsd(false);
        }
    }

    private showOsd(withText: boolean): void {
        // (Android: the quality tag a hidden bar was not told)
        if (android()) {
            this.tagShown();
        }
        // (its time written as it shows, where the video is now: the tick writes the bar's time only while it shows, so
        // before the show it would keep where it stood as it last hid until the next time update, ~0.25 s on)
        this.osd.show(withText);
        this.tick();
        if (this.shortsOn) {
            toggleClass(this.el, 'by-player--osd', true);
            this.markPaused();
        }
        this.lightOsd();
        this.keepLoaded();
        // A jump's frames and the chapter row's pictures ready before they show (the pictures not while a jump starts:
        // its video comes first)
        this.osdSeek.prefetch(timeOf(this.video));
        // A Short's most replayed graph, once a Short, as its bar first shows (OK): not at its start, so Shorts
        // passed by Down ask no /next (the big run's SH1, 2026-12-18: one per Short)
        var want = this.want;
        if (want && want.shorts && this.streams && this.replaysAsked !== want) {
            this.replaysAsked = want;
            this.askReplays(want, this.streams);
        }
        if (this.target < 0 && !this.jumping) {
            this.chapterRow.prefetch(timeOf(this.video));
        }
        toggleClass(this.subtitleBox, 'vod-subtitles--up', true);
        // (measured only while a chat shows)
        if (this.chat.shown) {
            this.chat.lift();
        }
    }

    // ---- the watch page

    /** Whether what comes now is laid out at once: the picture moves, the start is paused, or the watch page shows
     * (not built for it); never before the start's texts are made (textsDue: they clear the page) */
    private laidOut(): boolean {
        return !this.textsDue && (this.moving || this.held || !!this.watchPage && this.watchPage.shown);
    }

    /** The playing video's details as far as they are its own (kept with it: reset, switchTo): while its start's texts
     * are due the watch page still holds the video before's (Back or Next right after OK stored those as this one's,
     * and reopened it showed that video's title and related videos, never asking its own), so only what came for this
     * one meanwhile counts */
    private detailsNow(): WatchInfo | null {
        return (this.textsDue ? null : this.watch.details) || this.infoLater;
    }

    /** Lays out what came during the start; true if that brought details (a casting phone is to be told) */
    private layLater(): boolean {
        var info = this.infoLater;
        var r = this.replaysLater;
        this.infoLater = this.replaysLater = null;
        if (r) {
            this.setReplays(r);
        }
        return !!info && this.showInfo(info);
    }

    /** The watch page details laid out, with the chapters on the bar and the live chat; else kept for later, until
     * laidOut. True if laid out (the caller tells a casting phone what Autoplay plays next) */
    private showInfo(info: WatchInfo): boolean {
        if (!this.laidOut()) {
            this.infoLater = info;
            return false;
        }
        this.watch.setInfo(info, this.moving && Date.now() - this.movedAt < PAGE_MS);
        this.drawParts();
        this.showChat();
        this.startAi();
        return true;
    }

    /** Request the watch page details once */
    private askInfo(): void {
        var want = this.want;
        // (a bare one's: its own screen asks for what it shows)
        if (!want || this.infoAsked || want.shorts) {
            return;
        }
        this.infoAsked = true;
        var self = this;
        watchInfo(want.id).then(function (info) {
            // (what this video's details brought of its queue's list: a mix's songs from this one on, list-queue.ts)
            var q = self.queue;
            if (self.want === want && want && q && q.onInfo && info.queue && q.ids[q.at] === want.id) {
                q.onInfo(info.queue);
            }
            // (a casting phone is told what Autoplay plays next)
            if (self.want === want && self.showInfo(info)) {
                self.onChange();
            }
        }, function () {
            if (self.want === want) {
                // Requested again the next time the page opens
                self.infoAsked = false;
                self.watch.setInfo(null);
            }
        });
    }

    /** A live stream's chat beside the picture, once its streams and details are known (Settings: Live chat) */
    private showChat(): void {
        var info = this.watch.details;
        var s = this.streams;
        if (prefs().liveChat && s && s.live && info && info.chat) {
            this.chat.start(info.chat);
        }
    }

    /** The chat on or off as Settings now say */
    private applyChat(): void {
        if (prefs().liveChat) {
            this.showChat();
        } else {
            this.chat.stop();
        }
    }

    /** Live chat settings over the stream (the watch page closed: the chat shows each change behind them) */
    private openChatSettings(): void {
        var self = this;
        this.over = this.chatSettings = this.chatSettings || new ChatSettings(this.el, this.chat, function () { self.applyChat(); });
        this.watch.hide();
        this.chatSettings.open();
    }

    /** A live stream's chat on or off (Settings' Live chat; the Live chat shortcut, Blue by default), said in a toast */
    private flipChat(): void {
        if (!(this.streams && this.streams.live)) {
            return;
        }
        setPref('liveChat', !prefs().liveChat);
        this.applyChat();
        toast(prefs().liveChat ? tr('Live chat on') : tr('Live chat off'), 'info');
    }

    /** The chat waits while the watch page covers it, the video is paused, or the screen is off */
    private holdChat(): void {
        this.chat.hold(!!this.watchPage && this.watchPage.shown || this.video.paused || screenIsOff());
    }

    /** The player's settings, as in YouTube's player: lists open on top (Back returns), switches toggle in place */
    private settingsPanel(): void {
        var self = this;
        var panel = this.watch.panel;
        panel.open(tr('Settings'), function () {
            var s = self.streams;
            var track = self.audioTrack;
            var lines: PanelLine[] = [];
            var opens = function (label: string, value: string, list: () => PanelLine[]): void {
                lines.push({ label: label, under: value, stay: true, action: function () { panel.push(label, list); } });
            };
            var flips = function (label: string, on: boolean, flip: () => void): void {
                lines.push({ label: label, under: on ? tr('On') : tr('Off'), stay: true, action: flip });
            };
            opens(tr('Quality'), self.format ? qualityName(self.format) : '', function () { return self.qualityLines(); });
            // (a video that has HDR this TV plays, or YouTube's upscaled copies: a switch for each, the same as in
            // Settings, the video then in what its streams keep now, the panel staying: anew. Not HDR's where a start
            // takes none of it: Android's web view player playing it, hdrStarts)
            if (s && s.hasHdr && hdrStarts(s)) {
                flips('HDR', prefs().hdr, function () {
                    setPref('hdr', !prefs().hdr);
                    self.anew();
                });
            }
            if (s && s.hasUpscaled) {
                flips(tr('Super resolution'), prefs().upscaled, function () {
                    setPref('upscaled', !prefs().upscaled);
                    self.anew();
                });
            }
            opens(tr('Subtitles'), self.caption ? self.caption.name : tr('Off'), function () { return self.subtitleLines(); });
            if (s && s.audios.length > 1) {
                opens(tr('Audio track'), track ? track.name : '', function () { return self.audioLines(); });
            }
            // (Voice boost, on the watch page's Sound panel, plays its own copy, which has no stable volume: this switch
            // is away meanwhile)
            if (track && self.soundNow().stable !== null) {
                flips(tr('Stable volume'), prefs().stableVolume, function () {
                    self.setSound('stable', !prefs().stableVolume);
                });
            }
            if (!self.shortsOn) {
                opens(tr('Zoom'), fitName(prefs().videoFit), function () {
                    return VIDEO_FITS.map(function (fit) {
                        return { label: fitName(fit), chosen: prefs().videoFit === fit, back: true, action: function () {
                            setPref('videoFit', fit);
                            self.refit();
                        } };
                    });
                });
            }
            if (self.speedWorks !== false && !self.normalOnly(s)) {
                opens(tr('Speed'), speedName(self.speed), function () { return self.speedLines(); });
            }
            // (the Android app's sound effects: the same as Settings › Playback)
            if (effectsWork()) {
                opens(tr('Equalizer'), equalizerName(prefs().equalizer), function () { return effectLines('equalizer'); });
                opens(tr('Spatial sound'), spatialName(prefs().spatial), function () { return effectLines('spatial'); });
                opens(tr('Volume boost'), boostName(prefs().volumeBoost), function () { return effectLines('volumeBoost'); });
            }
            if (pipWorks()) {
                lines.push({ label: tr('Picture in picture'), under: tr('A small window over the screen'), action: function () { enterPip(); } });
            }
            if (s && s.live) {
                flips(prefs().chatPosition === 'danmaku' && prefs().chatMode !== 'beside' ? tr('Danmaku') : tr('Live chat'),
                    prefs().liveChat, function () { self.flipChat(); });
                lines.push({ label: tr('Live chat settings'), under: prefs().liveChat ? tr('On') : tr('Off'), action: function () { self.openChatSettings(); } });
            }
            if (self.listNow) {
                opens(tr('Playlist settings'), '', function () { return self.playlistLines(); });
            }
            flips(tr('Repeat'), self.loop, function () { self.loop = !self.loop; });
            flips(tr('Autoplay'), prefs().autoplay, function () { setPref('autoplay', !prefs().autoplay); });
            flips(tr('Stats for nerds'), self.stats.shown, function () { self.stats.show(!self.stats.shown); });
            // The sound plays on (the panel closes as the screen goes)
            var only = wakeKey();
            lines.push({ label: tr('Screen off'), under: only ? tr('{1} wakes it', keyName(only)) : tr('Any button wakes it'), action: function () { screenOff(); } });
            return lines;
        }, 0);
    }

    /** The player's playlist settings: each with what it is set to, its choices in a list of their own (picked there, the
     * list stays) */
    private playlistLines(): PanelLine[] {
        var panel = this.watch.panel;
        return this.playlistSettings().map(function (s) {
            var c = s.choices;
            return { label: s.label, under: setNames(c), stay: true, action: function () {
                panel.push(s.label, function () {
                    return c.list().map(function (one) {
                        return { label: one.name, under: one.note, chosen: c.isSet(one.value), stay: true, action: function () { c.choose(one.value); } };
                    });
                });
            } };
        });
    }

    /** The playback speeds, Normal among them, each with the pace it plays this video at where that is less: the fastest
     * speed's pace (paceOf), the most any plays at (a speed over what the TV keeps up with plays at the fastest of the
     * menu's it does, the same for all of them) */
    private speedLines(): PanelLine[] {
        var self = this;
        var most = this.paceOf(SPEEDS[SPEEDS.length - 1], this.pacedOn(this.streams));
        return SPEEDS.map(function (rate) {
            var plays = Math.min(rate, most);
            return { label: speedName(rate), under: plays < rate ? tr('Plays at {1} on this video', speedName(plays)) : undefined,
                chosen: self.speed === rate, back: true, action: function () {
                    self.setSpeed(rate);
                    self.saySpeed(rate, self.keepSpeed(rate));
                } };
        });
    }

    /** The playback speed it plays at (1: normal; a live stream's) */
    get playbackSpeed(): number {
        return this.normalOnly(this.streams) ? 1 : this.speed;
    }

    /** Whether the video of streams s plays at normal speed whatever the speed: a live stream, one copy-protected on
     * webOS (atNormalSpeed), a Short (the speed is for the videos after it) */
    private normalOnly(s: Streams | null): boolean {
        return atNormalSpeed(s) || !!this.want && !!this.want.shorts;
    }

    /** The element's own rate: the speed where it works, else 1 (webOS: the pace is in the media, pace.ts) */
    private elementRate(): number {
        return rescales() ? 1 : this.playbackSpeed;
    }

    /** The pace the media of streams s is to play at (pace.ts): the speed's (paceAt) */
    private paceFor(s: Streams | null): number {
        return this.paceAt(this.speed, s, !!this.want && this.want.shorts);
    }

    /** The pace speed plays the media of streams s (a Short's: shorts) at on webOS (paceOf); 1 for one at normal speed
     * (a Short, atNormalSpeed: normalOnly), and on Android */
    private paceAt(speed: number, s: Streams | null, shorts?: boolean): number {
        return rescales() && s && !shorts && !atNormalSpeed(s) ? this.paceOf(speed, this.pacedOn(s)) : 1;
    }

    /** The pace a speed plays at on webOS in formats fit (pacedOn; null: none, the speed as it is): the speed, or the
     * fastest of the menu's below it that one of them fits (pace.ts fittingPace: its frame rate at the speed more than
     * the TV keeps up with at every size) */
    private paceOf(speed: number, fit: Format[] | null): number {
        return fit ? fittingPace(fit, speed, SPEEDS) : speed;
    }

    /** The formats of streams s a pace is played in on webOS: those that fit the screen (null: no pace there, Android
     * or a live stream; the speed is played as it is) */
    private pacedOn(s: Streams | null): Format[] | null {
        if (!rescales() || !s || s.live) {
            return null;
        }
        var lines = linesFor(s);
        return s.videos.filter(function (f) { return reachOf(f) <= lines; });
    }

    /** Sets the playback speed (a live stream keeps playing at normal speed; the speed is for the videos after it).
     * Where the element's rate works, a first speed other than 1 is checked to really change the pace, else it goes
     * back to normal and is not offered again on this device. On webOS the video playing starts anew in place at the
     * new pace (repace); held: a held key's repeat, whose start anew waits until the repeats stop. A speed off the
     * menu's (a phone's 1.37) is its nearest (nearestSpeed), so the menu shows it chosen */
    setSpeed(rate: number, held?: boolean): void {
        var v = this.video;
        clearTimeout(this.speedTimer);
        rate = this.speedWorks === false ? 1 : nearestSpeed(rate);
        this.speed = rate;
        this.speedDefault = prefs().speed;
        // (set before its streams came, a phone's or a key's: its start leaves it)
        if (this.want) {
            this.want.sped = true;
        }
        if (rescales()) {
            var self = this;
            clearTimeout(this.paceTimer);
            if (held) {
                this.paceTimer = setTimeout(function () { self.repace(); }, SPEED_REST_MS) as unknown as number;
            } else {
                this.repace();
            }
            return;
        }
        // (no video open: the speed is for the next; a tile's preview in the element plays at normal speed)
        v.defaultPlaybackRate = v.playbackRate = this.want ? this.playbackSpeed : 1;
        if (Math.abs(rate - 1) >= SPEED_CHECK_LEAST && this.speedWorks === null && this.want) {
            this.checkSpeed(rate, SPEED_TRIES);
        }
    }

    /** webOS: the video playing played anew in place at the speed's pace, as the HDR switch plays its video anew (anew:
     * playSoon, after the frame that shows the choice), in a pipeline of its own kind (pipeline.ts: paced, its sound
     * the stand-in's) and in the formats the pace takes (its quality where the decoder keeps up at it, else the highest
     * that does: pace.ts paceFits; AAC sound: api/streams.ts audioOf). The pace itself is set as that start makes its
     * engine (playFormat), so the time it starts from is read at the pace it played at. With no video playing, the
     * pace is set at once for the next */
    private repace(): boolean {
        var s = this.streams;
        var f = this.format;
        var target = this.paceFor(s);
        if (!this.engine || !this.want || !s || !f) {
            setPace(target);
            return false;
        }
        var pick = paceFits(f, target) ? f : pickFormat(pacedVideos(menuFormats(s.videos, f), target), linesFor(s), kindOf(f.mime)) || f;
        // (the pace in force may be the exact one an init's rounding made, a hair from the speed's)
        if (Math.abs(target / pace() - 1) < 0.01 && pick === f) {
            return false;
        }
        note('pace', this.want.id + ' at ' + this.position().toFixed(1) + ': ' + pace() + ' -> ' + target + (pick !== f ? ', ' + f.itag + ' -> ' + pick.itag : ''));
        this.playSoon(pick, true);
        this.onChange();
        return true;
    }

    /** Measures whether rate changes the pace: from SPEED_SETTLE_MS after it was set, over SPEED_CHECK_MS of one video
     * playing steadily at it (again later while paused, seeking, starting or live, up to tries times; then on the next
     * speed chosen). One that seems not to is measured once more before the device is said to play at normal speed only:
     * measured from the moment it was set, over 1.5 s, a speed near normal on Android's own player had come out at
     * normal, and the word was kept for good: Speed gone from a device that plays it (issue #22) */
    private checkSpeed(rate: number, tries: number, missed?: boolean): void {
        var v = this.video;
        var gen = this.gen;
        var self = this;
        var steady = function (): boolean {
            return !v.paused && !v.seeking && self.moving && self.gen === gen && self.playbackSpeed === rate;
        };
        var later = function (): void {
            if (tries > 1) {
                self.checkSpeed(rate, tries - 1, missed);
            }
        };
        this.speedTimer = setTimeout(function () {
            if (self.speed !== rate) {
                return;
            }
            if (!steady()) {
                later();
                return;
            }
            var from = timeOf(v);
            var at = Date.now();
            self.speedTimer = setTimeout(function () {
                if (self.speed !== rate) {
                    return;
                }
                if (!steady()) {
                    later();
                    return;
                }
                var pace = (timeOf(v) - from) / ((Date.now() - at) / 1000);
                var works = Math.abs(pace - rate) < Math.abs(pace - 1);
                if (!works && !missed) {
                    note('speed', rate + 'x played at ' + pace.toFixed(2) + ': measured again');
                    self.checkSpeed(rate, tries, true);
                    return;
                }
                self.speedWorks = works;
                save(SPEED_KEY, works ? true : NORMAL_ONLY);
                if (!works) {
                    note('speed', rate + 'x played at ' + pace.toFixed(2) + ' twice: normal speed only');
                    self.setSpeed(1);
                    toast(tr('This TV plays videos only at normal speed'), 'info');
                }
                self.onChange();
            }, SPEED_CHECK_MS) as unknown as number;
        }, SPEED_SETTLE_MS) as unknown as number;
    }

    /** The subtitle tracks, Off first; the chosen language turns on automatically in the next videos */
    private subtitleLines(on?: SidePanel): PanelLine[] {
        var self = this;
        var panel = on || this.watch.panel;
        var all = this.streams ? captionList(this.streams) : [];
        // Style first (a video can have twenty languages)
        var style = CAPTION_STYLES.filter(function (one) { return one.value === prefs().captionStyle; })[0];
        var lines: PanelLine[] = [{ label: tr('Style'), under: style ? style.name : '', stay: true, action: function () {
            panel.push(tr('Subtitle style'), function () { return self.styleLines(); });
        } }, { label: tr('Size'), under: prefs().captionSize + ' %', stay: true, action: function () {
            self.sizing(true);
            panel.push(tr('Subtitle size'), function () { return self.sizeLines(); }, -1, function () { self.sizing(false); });
        } }, { label: tr('Colours'), stay: true, action: function () { self.openCaptionColours(); } }];
        // (the chosen line says so where it is its channel's own choice: Subtitles per channel)
        var own = this.streams ? channelCaptions(this.streams.channelId) : null;
        [null as Caption | null].concat(all).forEach(function (c) {
            var chosen = self.caption === c;
            var mark = chosen && own === (c ? captionCode(c) : '') ? tr('remembered for this channel') : undefined;
            lines.push({ label: c ? c.name : tr('Off'), under: mark, chosen: chosen, back: true, action: function () {
                // (the subtitles showing or on their way picked again are not fetched and read a second time: on the
                // TV each such pick asked for the same file again and read it into one more track)
                if (!c || c !== self.caption || !self.track && !self.captionAsked) {
                    self.setCaption(c);
                }
                self.keepCaption(c);
            } });
        });
        if (!all.length) {
            lines.push({ label: tr('This video has none'), plain: true });
        }
        return lines;
    }

    /** Subtitle size (shared with Settings): the subtitles show the focused size at once, over the page under the video;
     * OK keeps it; the list left, the chosen one again */
    private sizeLines(): PanelLine[] {
        var self = this;
        return CAPTION_SIZES.map(function (size) {
            return { label: size + ' %', chosen: prefs().captionSize === size, back: true, focus: function () { self.subtitleView.setSize(size); },
                action: function () { setPref('captionSize', size); } };
        });
    }

    /** The subtitles' colours (shared with Settings), picked on the video's own subtitles, over the menu they were opened
     * from: it waits under the page, and the video's end with it */
    private openCaptionColours(): void {
        var self = this;
        this.over = this.captionPage = this.captionPage || new ColourPage(this.el);
        this.sizing(true, tr('This is how your subtitles look'));
        this.captionPage.open('captions', function () { self.sizing(false); }, function () { self.subtitleView.setLook(); });
    }

    /** While a subtitle size (or their colours) is being chosen (on): the page under the video steps aside for the
     * picture, its menu stays, and the subtitles show beside the menu (sample where the video shows none now); after
     * (off): as before, at the size chosen */
    private sizing(on: boolean, sample?: string): void {
        toggleClass(this.el, 'by-player--sizing', on);
        this.subtitleView.setSample(on ? sample || tr('Subtitles look like this at this size') : null);
        if (!on) {
            this.subtitleView.setSize(prefs().captionSize);
            // (sentence by sentence: as long as fit the size chosen)
            if (this.track && this.track.sized) {
                this.track.sized(this.subtitleTime());
            }
        }
    }

    /** Subtitle style (shared with Settings): redraws the current subtitles in the chosen style */
    private styleLines(): PanelLine[] {
        var self = this;
        return CAPTION_STYLES.map(function (one) {
            return { label: one.name, under: one.note, chosen: prefs().captionStyle === one.value, back: true, action: function () {
                var was = prefs().captionStyle;
                setPref('captionStyle', one.value);
                // Only when the style affects them (auto-generated subtitles; any, to or from sentences): made again
                // from the file already here, or loaded again (restyledFrom)
                if (self.caption && self.track && restyles(self.track, was, one.value)) {
                    var again = restyledFrom(self.track, one.value, !!(self.streams && self.streams.live), function () {
                        return self.subtitleTime();
                    });
                    if (again) {
                        self.restyle(again);
                    } else {
                        self.setCaption(self.caption);
                    }
                }
            } };
        });
    }

    /** One line per height and frame rate, under it the codec and bitrate of the format pickQuality plays for it
     * (issue #42: "1080p60 · VP9 · 4.2 Mbps"); before them Auto, chosen while Settings › Video quality is on it, under
     * it the quality playing */
    private qualityLines(): PanelLine[] {
        var self = this;
        var lines: PanelLine[] = [];
        var seen: { [name: string]: boolean } = {};
        var all = menuFormats(this.streams ? this.streams.videos : [], this.format);
        all.forEach(function (f) {
            var name = qualityName(f);
            if (!seen[name]) {
                seen[name] = true;
                var picked = self.format && kindOf(f.mime) !== kindOf(self.format.mime) && all.filter(function (o) {
                    return qualityName(o) === name && kindOf(o.mime) === kindOf(self.format!.mime);
                })[0] || f;
                lines.push({ label: name, under: formatLine(picked), chosen: !!prefs().quality && !!self.format && qualityName(self.format) === name, back: true,
                    action: function () { self.pickQuality(name); } });
            }
        });
        if (!lines.length) {
            return [{ label: tr('Not known yet'), plain: true }];
        }
        lines.unshift({ label: tr('Auto'), under: this.format ? qualityName(this.format) : '', chosen: !prefs().quality, back: true,
            action: function () { self.pickAuto(); } });
        return lines;
    }

    /** Quality back on Auto, for this video and those after it (Settings › Video quality): what Auto starts, of the
     * codec and range the menu lists, then its steps (autoStep). Nothing where it is on Auto already */
    private pickAuto(): void {
        var s = this.streams;
        var playing = this.format;
        if (!prefs().quality) {
            return;
        }
        setPref('quality', 0);
        if (this.want) {
            this.want.picked = undefined;
        }
        var f = s && playing && pickFormat(menuFormats(startable(s), playing), linesFor(s), kindOf(playing.mime));
        if (f && f !== playing && !this.switchInPlace(f, kindOf(f.mime) === kindOf(playing!.mime))) {
            this.playSoon(f);
        }
    }

    /** Switch quality, kept in Settings › Video quality for the videos after it (issue #64; not by the line playing
     * already picked again: a video without the quality chosen would lower it for all). In the playing codec, switch in
     * place (no stop; visible a few seconds later, as soon as the TV allows), else (another codec, SABR) restart at the current
     * position in the new format */
    private pickQuality(name: string): void {
        var playing = this.format;
        var list = menuFormats(this.streams ? this.streams.videos : [], playing).filter(function (f) { return qualityName(f) === name; });
        var same = playing ? list.filter(function (f) { return kindOf(f.mime) === kindOf(playing!.mime); })[0] : null;
        var f = same || list[0];
        if (f && (!prefs().quality || !playing || qualityName(playing) !== name)) {
            setPref('quality', settingFor(linesOf(f)));
        }
        if (f && this.want) {
            this.want.picked = f.itag;
            // (the account's fuller list waiting for a busy engine, fullerLater: not over a quality picked by hand)
            if (this.prepared && this.prepared.then) {
                this.prepared = null;
            }
        }
        if (!f || f === playing) {
            return;
        }
        // (another codec, an engine that cannot switch in place, or a pick still to be played: a start of its own,
        // after the frame that closes the list)
        if (!this.switchInPlace(f, !!same)) {
            this.playSoon(f);
        }
    }

    /** The original audio and the dubs */
    private audioLines(): PanelLine[] {
        var self = this;
        return (this.streams ? this.streams.audios : []).map(function (t) {
            return { label: t.name, chosen: t === self.audioTrack, back: true, action: function () {
                if (t !== self.audioTrack) {
                    self.pickAudio(t);
                }
            } };
        });
    }

    /** Switch the audio track (or stable volume, or Voice boost): in place if the MIME type matches (no stop; audible AUDIO_SWITCH_S
     * later), else restart at the current position. Compared with the sound that plays (played, else soundWas while
     * the Sound panel's choices wait): the format the player names follows Settings at once, and compared with it a
     * sound of another type was switched in place, which a buffer cannot take (found 2026-12-18: surround playing,
     * Voice boost turned on or stereo chosen in the Sound panel put AAC into the AC-3 buffer) */
    private pickAudio(t: AudioTrack, played?: Format | null): void {
        var was = played || this.soundWas || this.audioFormat();
        if (!t.sounds[this.soundKept]) {
            this.soundKept = '';
        }
        this.audioTrack = t;
        // (the quality tag names the new sound at the next time update)
        this.taggedHeight = 0;
        var f = this.soundIn(t);
        if (was && f.mime === was.mime && this.moving && this.engine && this.engine.switchAudio) {
            this.engine.switchAudio(f, AUDIO_SWITCH_S);
            this.soundAt = Date.now();
            if (this.soundWas) {
                this.soundWas = f;
            }
        } else if (this.format) {
            // (a sound of another type: a pipeline of its own, after the frame that closes the list)
            this.playSoon(this.format, true);
        }
        this.soundChanged();
    }

    /** The sound's settings for the watch page's Sound panel, each only where the video has it (as its signed-in
     * streams have it, once known: offered): Voice boost (also while it is on, so that it can be turned off), Stable
     * volume where the sound playing has a copy with it, and the audio codec with the video's own to choose from (none
     * where it has one alone, or while Voice boost plays its copy: that has no stable volume and comes before the
     * codec) */
    private soundNow(): SoundNow {
        var track = this.audioTrack;
        var has = track ? this.offered(track) : null;
        var kept = this.soundKept;
        var boosted = !!track && boostFor(track, kept) && prefs().voiceBoost;
        var chosen: string = prefs().sound;
        var sounds = has && !boosted ? SOUNDS.filter(function (sound) { return !!(has as AudioTrack).sounds[sound]; }) : [];
        return {
            boost: has && boostFor(has, kept) || prefs().voiceBoost ? prefs().voiceBoost : null,
            stable: track && stableFor(track, kept) && !boosted ? prefs().stableVolume : null,
            codec: sounds.indexOf(chosen) < 0 ? 'auto' : chosen,
            codecs: sounds.length < 2 ? [] : [{ value: 'auto', name: tr('Auto') }].concat(sounds.map(function (sound) { return { value: sound, name: soundName(sound) }; }))
        };
    }

    /** The audio track as the video's signed-in streams have it (more sounds, Voice boost), once they are known
     * (soundAhead); the track itself where the video plays signed in, or they are not known */
    private offered(track: AudioTrack): AudioTrack {
        var s = this.streams;
        var offer = this.soundOffer;
        if (!s || byAccount(s) || !offer || !this.want || offer.id !== this.want.id || !offer.audios.length) {
            return track;
        }
        return trackIn(offer.audios, track) as AudioTrack;
    }

    /** What the playing video's signed-in streams have for its sound, found out for the Sound panel where the video
     * came as a guest's (nothing is taken for granted of what a guest or an account gets: the panel shows what the
     * answers have): asked when the Sound panel opens, never by itself nor on a rest of the focus: for a guest's
     * video it is a signed-in player request and YouTube's player script started in its worker (~45 MB), which a
     * TV with little memory cannot take beside a guest's buffer (asked 5 s into every video from 0.1.386 to
     * 0.1.395: an LG of 2014 and one of 2017 lost the guest's playback to it, issue #21 and a viewer on Reddit).
     * One request, kept as a signed-in start's would be (a choice then made starts from it); the panel drawn anew
     * when it is in. Where it does not come (signed out, refused) it is not asked for again for a while */
    private soundAhead(): void {
        // (never on a small or old TV: its panel shows what the guest's streams have; the owner's decision of
        // 2026-12-06, issue #21)
        if (smallTv()) {
            return;
        }
        var self = this;
        var want = this.want;
        var s = this.streams;
        if (!want || !s || !moreSignedIn(s) || this.soundOffer && this.soundOffer.id === want.id || Date.now() < noOfferUntil) {
            return;
        }
        var offer = this.soundOffer = { id: want.id, audios: [] as AudioTrack[] };
        sabrStreams(want.id).then(function (signedIn) {
            offer.audios = signedIn.audios;
            if (self.soundOffer === offer) {
                self.soundChanged();
            }
        }, function () {
            noOfferUntil = Date.now() + NO_OFFER_MS;
        });
    }

    /** A guest's video whose list is short of what the video has for this TV (api/streams.ts shortList: for instance
     * 2160p in AV1 alone, which the TV does not play, 1080p its top) asks the account's list of it once its picture
     * moves, and goes up to the format Auto would start that with, where it is higher (fuller): the owner's decision
     * of 2026-12-07 (the review's finding 3): start as now, change up once the picture moves. Where that format is in
     * the codec playing (VP9 1080p up to VP9 2160p) with no start anew: the account's streams go on in the pipeline as
     * it plays (handOverTo) and the higher format follows in place (switchInPlace), the picture never standing; an
     * engine busy then is tried again at HANDOVER_BUSY_LOOKS looks (prepared), and where it stays busy, or the format is of
     * another codec (the cut-down list seen 2026-11-24 had H.264 below its AV1, the account's VP9: the TV's buffers
     * keep their codec), the video is started anew there by the account's list, as every such video was before, its
     * picture standing for a moment. No start waits for it: the account's list
     * needs YouTube's player script (~45 MB in a worker, 2.5 s to fetch and start cold), which nothing starts beside
     * a guest's video before (soundAhead). One signed-in request for such a video, once, and the script started for
     * it. Never on a
     * small or old TV (its memory: the owner's decision of 2026-12-06, issue #21), nor for a quality picked by hand, nor
     * a copy-protected list (the guest's plays on), nor where nobody is signed in (the script would be started for a
     * refusal: someoneSignedIn). Where the answer does not come it is not asked again for a while (noOfferUntil, as
     * soundAhead). Told as a start's picture moves: any other video returns at its first tests, with nothing made */
    private fullerLater(): void {
        var want = this.want;
        var s = this.streams;
        // (the cheap test first: nearly every list is whole. Not on Android until seen there: its own player's start anew
        // in the middle of a video was measured on no Android device)
        if (!want || !s || !s.short || want.picked || want.shorts || this.peek || this.fullerAsked === want.id ||
            !moreSignedIn(s) || !shortList(s) || smallTv() || android() || Date.now() < noOfferUntil) {
            return;
        }
        var self = this;
        var playing: Want = want;
        var guest: Streams = s;
        var id = want.id;
        this.fullerAsked = id;
        someoneSignedIn().then(function (someone) {
            if (!someone) {
                note('fuller', id + ': the guest\'s list is short, nobody signed in: it plays on');
                throw NOBODY;
            }
            note('fuller', id + ': the account\'s list asked (the guest\'s short, ' + (self.format ? linesOf(self.format) : 0) + ' playing)');
            return sabrStreams(id);
        }).then(function (signedIn) {
            // (another video by then, the player closed, the streams changed, or a quality picked: not asked for now;
            // nor at the video's end, Up next's video loaded paused in the element meanwhile)
            if (self.want !== playing || self.streams !== guest || playing.picked || self.video.ended || self.upNext.counting) {
                note('fuller', id + ': the account\'s list came, no longer asked for');
                return;
            }
            if (signedIn.drm) {
                note('fuller', id + ': the account\'s list is copy-protected, the guest\'s plays on');
                return;
            }
            // (what a start takes from each, as Settings keep them (the codec chosen, HDR): the account's list may have
            // more the TV plays that a start would not take, and a start anew for that would gain nothing)
            var first = startFormats(signedIn);
            var was = startFormats(guest);
            if (!first || was && reachOf(first.video) <= reachOf(was.video)) {
                note('fuller', id + ': the account\'s list has nothing higher to start (' + (first ? reachOf(first.video) : 0) + ', the guest\'s ' +
                    (was ? reachOf(was.video) : 0) + ')');
                return;
            }
            var up: Format = first.video;
            var track = self.audioTrack && trackIn(signedIn.audios, self.audioTrack) || first.track;
            // (made at once, or a look or two later for a handover that waited: not for another video, nor over a quality
            // picked since, nor at the video's end)
            var stale = function (): boolean {
                return self.want !== playing || !!playing.picked || self.video.ended || !!self.upNext.counting;
            };
            var anew = function (): void {
                if (stale()) {
                    return;
                }
                playing.t = self.position();
                note('fuller', id + ' at ' + playing.t.toFixed(1) + ': the account\'s list taken by a start anew, ' + (self.format ? linesOf(self.format) : 0) +
                    ' -> ' + linesOf(up));
                // (a pipeline of another kind left playing until the new start's replaces it, as resound does)
                if (self.format) {
                    leaveFor(self.video, [up.mime, self.soundIn(track).mime]);
                }
                // (as a start by the other method, as resound: a start anew of the picture on screen. The format a start
                // takes is Auto's from the new list, as anew's: load keeps the playing format's itag, or the one to
                // restore, where it finds them, which the account's list has too)
                self.stopForLoad();
                self.format = null;
                playing.itag = undefined;
                self.load({ sabr: true, anew: true, ask: function () { return Promise.resolve(signedIn); } });
            };
            var higher = function (): void {
                if (!stale()) {
                    self.fullerInPlace(up);
                }
            };
            var engine = self.engine;
            // (the kind playing, as a quality picked is switched in place: the TV's buffers keep theirs)
            var done: Handed = self.format && kindOf(up.mime) === kindOf(self.format.mime) ? self.handOverTo(signedIn, 'the fuller list', false, true) : 'unfit';
            if (done === 'handed') {
                higher();
            } else if (done === 'busy' && !self.rests()) {
                self.prepared = { engine: engine as Engine, streams: signedIn, why: 'the fuller list', fallback: anew, more: true, looks: HANDOVER_BUSY_LOOKS, then: higher };
            } else {
                // (not possible, or busy under a pause: no look is made then, and the start anew would come as the
                // viewer plays on; made now, as before handovers, the picture standing where it stands anyway)
                anew();
            }
        }, function (e: unknown) {
            // (nobody signed in: nothing was asked, and nothing is learned about the account's way)
            if (e !== NOBODY) {
                noOfferUntil = Date.now() + NO_OFFER_MS;
                note('fuller', id + ': the account\'s list did not come');
            }
        });
    }

    /** The Sound panel set Voice boost or Stable volume (a boolean) or chose an audio codec: kept in Settings, then
     * the playing video's sound picked anew; for a codec once the choice rests (each one stepped through would start
     * the video anew) */
    private setSound(what: string, value: boolean | string): void {
        var self = this;
        clearTimeout(this.soundTimer);
        this.soundGen++;
        // (a handover for the sound chosen before, still waiting for its engine: given up, this choice decides anew)
        if (this.prepared && this.prepared.soundNow) {
            this.prepared = null;
        }
        this.soundWas = this.soundWas || this.audioFormat();
        if (what === 'codec') {
            this.codecWas = this.codecWas || prefs().sound;
            setPref('sound', value as Prefs['sound']);
            this.soundTimer = setTimeout(function () { self.resound(what); }, SOUND_REST_MS) as unknown as number;
        } else {
            setPref(what === 'boost' ? 'voiceBoost' : 'stableVolume', !!value);
            // (Voice boost comes only with SABR's streams: said once it is turned on with Streams by SABR off)
            if (what === 'boost' && value && !prefs().sabr) {
                toast(tr('Voice boost requires SABR: while it is on, videos are fetched by SABR, which starts a bit slower'), 'info');
            }
            this.resound(what);
        }
    }

    /** Settings' sound changed while a video plays (what: 'boost', 'stable' or 'codec'): its format picked anew. Sound
     * only signed-in streams have (Voice boost, surround) on a video that came as a guest's: those streams asked for
     * while it plays on, then the account's engine goes on in the guest's pipeline as it plays (handOverTo), the new
     * sound in place about AUDIO_SWITCH_S on, nothing else changing; where that cannot be (another codec, an engine
     * that cannot hand over, or one busy for too long: prepared), the video started anew with them where it is, as
     * before. Said where the video has no Voice boost turned on, or not the codec chosen, or the streams do not come */
    private resound(what: string): void {
        var self = this;
        var want = this.want;
        var s = this.streams;
        var track = this.audioTrack;
        var was = this.soundWas;
        this.soundWas = null;
        // (a codec chosen, once it rests, is the viewer's: a sound a handover kept gives way to it, not to choices that
        // came back to the codec there was, nor before they rest. Also where Voice boost or Stable volume, set while it
        // waited, brings this resound: setSound let its wait go, and the codec is asked for as if it had rested)
        var codec = this.codecChosen();
        if (codec) {
            this.soundKept = '';
        }
        this.codecWas = '';
        // (an earlier choice still on its way is this one's to replace; one still asked of the account's streams, Voice
        // boost or a codec on a guest's video, is asked again with this one, not dropped with its answer, setSound's
        // soundGen; the answer kept, sabrStreams: no request more)
        var asked = !!want && this.soundAsked === want;
        this.soundAsked = null;
        if (!want || !s || !track) {
            return;
        }
        // (Stable volume: the playing track's own version, no other streams needed; on a small or old TV the account's
        // streams are not asked beside a guest's video, the owner's decision of 2026-12-06 (the review's finding 1):
        // Voice boost or a codec is then said not possible, as signed out)
        var stableOnly = what === 'stable' && !codec;
        if (!soundSignedIn() || !moreSignedIn(s) || stableOnly && !asked || smallTv()) {
            // (a choice the track has nothing for picks what played: nothing to do but say so)
            var now = this.soundIn(track);
            if (now !== was) {
                this.pickAudio(track, was);
            } else {
                this.soundChanged();
            }
            var chosen: string = prefs().sound;
            if (what === 'boost' ? prefs().voiceBoost && !now.boost : (what === 'codec' || codec) && chosen !== 'auto' && soundOf(now.mime, now.channels || 2) !== chosen) {
                toast(tr('Not possible on this video'), 'info');
            }
            return;
        }
        var playing: Want = want;
        // (a later change of the sound, or another video: this answer is no longer asked for)
        var gen = this.soundGen;
        var no = function (): void {
            if (self.want === playing && gen === self.soundGen) {
                self.soundAsked = null;
                toast(tr('Not possible on this video'), 'info');
                // (Stable volume set while a Voice boost or codec was still asked: the playing track's own version, as
                // the branch above, now that the ask came to nothing. Not before it: a switch in place keeps the
                // guest's engine busy for its segment, and the handover the ask brings found it so, then started anew)
                if (stableOnly && self.audioTrack === track && self.soundIn(track as AudioTrack) !== was) {
                    self.pickAudio(track as AudioTrack, was);
                }
            }
        };
        this.soundAsked = playing;
        sabrStreams(playing.id).then(function (signedIn) {
            // (streams no longer the guest's: another handover brought the sound with it, soundAsked)
            if (self.want === playing && self.streams === s && gen === self.soundGen) {
                self.resoundBy(signedIn, track as AudioTrack, what, no);
            }
        }, no);
    }

    /** resound's account's streams (signedIn) come for the sound of the guest's track (track): the account's engine
     * goes on in the guest's pipeline as it plays (handOverTo), the new sound in place about AUDIO_SWITCH_S on; where
     * the guest's engine is busy (prepared), tried again at HANDOVER_BUSY_LOOKS looks; where that cannot be, or it is
     * busy under a pause, the video started anew by them where it is (anew), as before handovers. no: says it is not
     * possible (nothing of it in them) */
    private resoundBy(signedIn: Streams, track: AudioTrack, what: string, no: () => void): void {
        var self = this;
        var playing = this.want as Want;
        var gen = this.soundGen;
        var mine = trackIn(signedIn.audios, track);
        var f = mine ? audioOf(mine) : null;
        var sound = f ? soundOf(f.mime, f.channels || 2) : '';
        if (!f || !f.boost && stereoSound(sound)) {
            no();
            return;
        }
        var why = 'the sound: ' + what;
        var engine = this.engine;
        var anew = function (): void {
            // (a later change of the sound, or another video, since a handover was waited for: theirs now)
            if (self.want !== playing || gen !== self.soundGen) {
                return;
            }
            self.soundAsked = null;
            playing.t = self.position();
            // (a pipeline of another kind left playing until the new start's replaces it, as playFormat does for a
            // start anew: pipeline.ts leaveFor)
            if (self.format) {
                leaveFor(self.video, [self.format.mime, (f as Format).mime]);
            }
            // (as a start by the other method: the old engine stopped, no picks meanwhile; a start anew of the picture
            // on screen, which stays displayed until it plays)
            self.stopForLoad();
            self.load({ sabr: true, anew: true, ask: function () { return Promise.resolve(signedIn); } });
        };
        var waiting = this.prepared;
        var done = this.handOverTo(signedIn, why, true, true);
        if (done === 'busy' && !this.rests()) {
            // (a seek or a switch has the guest's engine: tried again at the stall watch's looks, handOverPrepared;
            // what was to follow a handover already waiting for that engine, the fuller list's format, follows this one)
            this.prepared = { engine: engine as Engine, streams: signedIn, why: why, fallback: anew, soundNow: true, more: true, looks: HANDOVER_BUSY_LOOKS,
                then: waiting && waiting.engine === engine ? waiting.then : undefined };
        } else if (done !== 'handed') {
            // (not possible, or busy under a pause: no look is made then, the start anew would come as the viewer
            // plays on; made now, as before handovers)
            anew();
        }
    }

    /** The picture rests by the viewer's word (a pause): the stall watch makes no look, so a handover waiting for a
     * busy engine (prepared) would not be tried until it plays on */
    private rests(): boolean {
        return this.held || this.video.paused;
    }

    /** The sound's settings may show otherwise now: the watch page's Sound panel draws them anew if it is open */
    private soundChanged(): void {
        if (this.watchPage) {
            this.watchPage.drawSound();
        }
    }

    /** The audio format playing: the track's, the stable-volume version if on and available (a handover's kept sound
     * before them: soundIn) */
    private audioFormat(): Format | null {
        return this.audioTrack ? this.soundIn(this.audioTrack) : null;
    }

    /** The format of track to play: in the sound a handover kept (soundKept) where it has it, else in Settings' (audioOf) */
    private soundIn(track: AudioTrack): Format {
        return audioOf(track, this.soundKept);
    }

    /** Start position for t: past a skip segment containing t (e.g. an intro at 0), if the segments are known by then
     * (preloaded with the streams) */
    private pastSkipped(t: number): number {
        var at = segmentAt(this.segments, t, this.skipped);
        // (Ask first: a start in a part plays it, offered as it plays: tick)
        if (at < 0 || prefs().skipAsk) {
            return t;
        }
        return this.skipFrom(at);
    }

    /** Marks segment at skipped (with its notice) and returns where playing goes on: its end, past segments that follow
     * at once too (one jump, not one after the other) */
    private skipFrom(at: number): number {
        var list = this.segments;
        var end = list[at].end;
        toast(skippedText(list[at]), undefined, skipEdge(list[at].category));
        this.skipped[at] = true;
        this.skippedFrom = list[at].start;
        return chainEnd(list, end, this.skipped);
    }

    /** The video's real length (s) while its engine tells the TV a shorter one (a start's or a jump's window:
     * Engine.realLength), else 0 */
    private windowLength(): number {
        var e = this.engine;
        return e && e.realLength ? e.realLength() : 0;
    }

    /** engine loads past the segments still to skip (their media would be skipped), on from where they end; its jumps
     * as Settings says now (an engine kept from before may have been made under another choice) */
    private skipsFor(engine: Engine): void {
        var self = this;
        engine.quick = quickJumps();
        engine.skips = function () {
            return self.engine === engine && !prefs().skipAsk ? self.segments.filter(function (s, i) { return !self.skipped[i]; }) : [];
        };
        engine.loaded = function (bytes, ms) {
            if (self.engine === engine) {
                self.auto.loaded(bytes, ms);
            }
        };
    }

    /** Quality on Auto follows the connection (AutoQuality): one step down or up in the playing codec, in place; a step
     * down with little buffered takes the lower quality from the end of what is loaded. Not with a quality chosen in
     * Settings or the player's settings (pickQuality): that one stays, and no step changes what was chosen */
    private autoStep(): void {
        var f = this.format;
        var s = this.streams;
        var engine = this.engine;
        if (prefs().quality || !f || !s || !engine || !engine.switchVideo || this.held || this.jumpComing() || this.landing || !this.pictureUp() || this.soonFrom) {
            return;
        }
        var kind = kindOf(f.mime);
        var lines = linesFor(s);
        var list = s.videos.filter(function (v) { return kindOf(v.mime) === kind && reachOf(v) <= lines && (!engine!.switches || engine!.switches(v)) && paceFits(v); });
        var at = list.indexOf(f);
        if (at < 0) {
            return;
        }
        var down = list[at + 1] || null;
        var up = at > 0 ? list[at - 1] : null;
        var v = this.video;
        var t = timeOf(v);
        var b = bufferedOf(v);
        var ahead = bufferedEnd(b, t) - t;
        // (with what is loaded where a skip will land: a hole left for a part is no low buffer. No step up by it: the
        // switch would take that landing's media, just before the skip)
        var loaded = engine.aheadIn ? engine.aheadIn(b, t) : ahead;
        var now = Date.now();
        // (a live stream tells too little of the line's speed: auto-quality.ts BLIND_MS)
        var step = this.auto.step(now, loaded, f.bitrate, up && loaded === ahead ? up.bitrate : 0, engine.readahead, !!s.live);
        var to = step < 0 ? down : step > 0 ? up : null;
        if (!to) {
            return;
        }
        this.auto.stepped(now, step < 0);
        note('auto quality', f.height + 'p' + f.fps + ' -> ' + to.height + 'p' + to.fps + ', ahead ' + loaded.toFixed(1) + ' s');
        engine.switchVideo(to, step < 0 ? undefined : QUALITY_SWITCH_S, step > 0, step < 0 && ahead < toContent(AUTO_SWITCH_S));
        this.format = to;
    }

    /** The playing format's frame rate tried where the device's decoders do not name it for its size (rate-trial.ts
     * rateStep), a size down at once where it told so. True: it stepped down (no Auto step this second) */
    private tryRate(unsteady: boolean): boolean {
        var to = rateStep(this.rateTrial, this.format, this.streams, this.engine, this.gen, this.video, unsteady);
        if (!to) {
            return false;
        }
        this.engine!.switchVideo!(to);
        this.format = to;
        return true;
    }

    /** Draw SponsorBlock segments and chapters on both bars once the duration is known. The length is the format's:
     * a kept pipeline reports the previous video's until the new one sets its own, which drew the marks out of place */
    private drawParts(): void {
        var d = this.length();
        // (until a start's texts the watch page holds the video before: its chapters, its own bar and the chapter row
        // wait for them, drawn again after)
        var held = !!this.want && this.watch.id === this.want.id;
        var chapters = held && this.watch.details ? this.watch.details.chapters : [];
        this.osdMarks.draw(this.segments, chapters, d);
        if (held) {
            this.watch.setMarks(this.segments, d);
            this.chapterRow.set(chapters);
            this.showKeys();
        }
    }

    /** The bar's own texts for want: its channel and title, its time, loaded line and message emptied. Written with the
     * rest of a start's texts, and at once where the bar is up as a start waits a turn for them (start: the video
     * before's title and length stood there until then) */
    private barFor(want: Want): void {
        this.osd.setHead('', want.channel);
        this.osd.setTitle(dearrowTitle(want.id, want.title));
        this.osd.setDescription('');
        this.osd.setTime('', 0);
        this.clock.tell(true);
        this.setLoaded(0);
        this.osd.setMessage('');
    }

    /** The video's most replayed graph (null: none), over the info bar's progress bar */
    private setReplays(r: Replays | null): void {
        this.replays = r;
        this.osdReplays.set(r);
        toggleClass(this.el, 'by-player--replays', !!r);
    }

    /** What can be played: a live stream's window, else the video from 0 to its length (s) */
    private window(): { from: number; to: number } {
        var span = this.liveSpan();
        return span ? { from: span.from, to: span.edge } : { from: 0, to: this.length() };
    }

    /** A live stream's window (null: a video, or not known yet), and the picture's place in it (while a jump opens a
     * fresh pipeline, its playhead at 0, where the jump goes: live-engine.ts reopen) */
    private liveSpan(): LiveSpan | null {
        var e = liveOf(this.engine);
        return e && e.edge > 0 ? { at: timeOf(this.video) || this.position(), from: e.oldest, edge: e.edge, over: e.over } : null;
    }

    /** The video's length (s; 0 unknown): its format's, as a kept pipeline reports the previous video's until the new
     * one sets its own, and a start's window a shorter one until it plays */
    private length(): number {
        return this.format ? this.format.duration || lengthOf(this.video) : 0;
    }

    /** Show YouTube's paid promotion notice at the start for as long as YouTube's player does (hidden by the watch
     * page, a jump or another video: hideNotices) */
    private showPaid(): void {
        var paid = this.streams && this.streams.paid;
        if (paid) {
            clearTimeout(this.paidTimer);
            this.paidTimer = showNotice(this.paidChip, paid.text, paid.ms);
        }
    }

    /** Show YouTube's AI label as its TV app does (WatchInfo.ai): once a video, when the picture first moves with the
     * details known or when they come while it moves, for what is left of its time counted from that first moving (none
     * once that has passed), never over the watch page (it has its own) */
    private startAi(): void {
        var want = this.want;
        var info = this.detailsNow();
        if (!want || want.aiShown || !this.moving || !info) {
            return;
        }
        want.aiShown = true;
        var left = info.ai ? info.ai.ms - (Date.now() - this.movedAt) : 0;
        if (info.ai && left > 0 && !this.watch.shown) {
            clearTimeout(this.aiTimer);
            this.aiTimer = showNotice(this.aiChip, info.ai.text, left);
        }
    }

    /** Hides YouTube's notices over the picture */
    private hideNotices(): void {
        clearTimeout(this.paidTimer);
        clearTimeout(this.aiTimer);
        setNotice(this.paidChip, '');
        setNotice(this.aiChip, '');
    }

    /** Set the subtitles (null: none); fetched once the picture moves, then drawn during playback */
    private setCaption(c: Caption | null): void {
        this.caption = c;
        if (this.want) {
            this.want.caption = c ? c.name : '';
            this.want.captionLanguage = undefined;
        }
        if (this.track && this.track.stop) {
            this.track.stop();
        }
        this.track = null;
        clearTimeout(this.subtitleTimer);
        this.subtitleTimer = 0;
        if (this.even) {
            this.even.run(false);
        }
        this.evenLast = -1;
        this.captionAsked = false;
        // (the size and the colours chosen, here or in Settings)
        this.subtitleView.setLook();
        this.subtitleView.setSize(prefs().captionSize);
        this.subtitleView.setLook();
        this.subtitleView.show(null);
        this.watch.setSubtitles(!!c);
        this.loadCaption();
    }

    /** The subtitles shown, in another style: track, made from the same file (styleLines) */
    private restyle(track: Captions): void {
        if (this.track && this.track.stop) {
            this.track.stop();
        }
        clearTimeout(this.subtitleTimer);
        this.subtitleTimer = 0;
        this.showsTrack(track);
    }

    /** track is the subtitles shown from now: drawn where the video plays, and anew whenever it says what it shows
     * became another by itself (sentences made: not at the time update after) */
    private showsTrack(track: Captions): void {
        var self = this;
        this.track = track;
        track.changed = function (): void {
            if (self.track === track && self.ownTime()) {
                self.drawSubtitle(false);
            }
        };
        if (this.ownTime()) {
            this.drawSubtitle(false);
        }
    }

    /** The subtitle at the video's time now (none: nothing), and the timer for its next change (byTimer: run by it) */
    private drawSubtitle(byTimer: boolean): void {
        var track = this.track;
        this.evenRun();
        var t = this.subtitleTime();
        this.subtitleView.show(track ? track.textAt(t) : null);
        this.armSubtitle(byTimer, t);
    }

    /** Where the video plays, for its subtitles: by the even clock where it runs (evenWanted), else as shown. The
     * element's own time, taken again after it (a pause, a stall), is not gone back to by its lag behind it, nor the even
     * one by a fit moved a little (a word just shown went, and came again) */
    private subtitleTime(): number {
        var even = this.even ? this.even.time() : NaN;
        var t = even === even ? even : shownTime(this.video);
        if (t < this.evenLast && this.evenLast - t < SUBTITLE_BACK_S) {
            return this.evenLast;
        }
        if (even === even) {
            this.evenLast = even;
        }
        return t;
    }

    /** Whether the video's time is read evenly: subtitles are on whose text changes yet (nextAt), and it plays
     * on by itself at normal speed (paced, the sound's clock is the even one: shownTime; a rate of the element's
     * own is not this clock's) */
    private evenWanted(): boolean {
        var track = this.track;
        return !!track && this.runsOn() && pace() === 1 && rateOf(this.video) === 1 && track.nextAt(timeOf(this.video)) >= 0;
    }

    /** The even clock reads on while it is wanted (made the first time it is), and not otherwise */
    private evenRun(): void {
        var self = this;
        var wanted = this.evenWanted();
        if (wanted && !this.even) {
            this.even = new EvenTime(function () { return self.video.currentTime; }, function () { return self.evenWanted(); });
        }
        if (this.even) {
            this.even.run(wanted);
        }
    }

    private loadCaption(): void {
        var c = this.caption;
        if (!c || this.captionAsked || !this.moving) {
            return;
        }
        this.captionAsked = true;
        var self = this;
        var load = ++this.captionLoad;
        var still = function (): boolean { return self.caption === c && self.captionLoad === load; };
        loadCaptions(c.url, still, c.kind === 'translated', !!(this.streams && this.streams.live), function () {
            return self.subtitleTime();
        }).then(function (track) {
            if (track && still()) {
                self.showsTrack(track);
            } else if (track && track.stop) {
                // (not wanted any more: what it started, sentences in the making, ends)
                track.stop();
            }
        }, function () {
            if (!still()) {
                return;
            }
            if (c!.kind === 'translated' && translationsRefused()) {
                self.untranslated(c!);
                return;
            }
            toast(tr('The subtitles did not load.'), undefined, PROBLEM);
            self.setCaption(null);
        });
    }

    /** While YouTube refuses translations, show the source of translation c instead, with a notice (the chosen
     * language stays, so the translation returns later) */
    private untranslated(c: Caption): void {
        var from = c.source || null;
        toast(from ? tr('YouTube is not translating subtitles right now. {1} shown.', from.name) : tr('YouTube is not translating subtitles right now.'), undefined, PROBLEM);
        this.setCaption(from);
    }

    // ---- playback

    /** The loading sign with image, in its one slide (GLIDE_FILL): over what is left of the time starts of its kind
     * took lately; it fills up and goes once the video plays (step) */
    private glide(image: string, account?: boolean): void {
        var left = Math.max(GLIDE_MIN_MS, START_MS[this.signKind] - (Date.now() - this.signAt));
        this.filling.show(image, 0, account);
        this.filling.step(GLIDE_FILL, left * GLIDE_SPAN, GLIDE_EASE);
    }

    /** Loading spinner for an unknown channel: shown once its picture arrives from the video's details (not shown if the
     * start finishes first) */
    private channelLoader(want: Want): void {
        var self = this;
        channelPicture(want.id).then(function (image) {
            if (self.want === want && !self.loaderDone && image) {
                self.glide(image);
            }
        }, function () { return undefined; });
    }

    /** Record a start step's time since OK (window.__meetube.steps, like YouTube's player's); returns the ms. shown: the
     * picture is there as it plays (it played hidden), not SHOWN_MS later */
    private step(type: string, shown?: boolean): number {
        if (type === 'playing') {
            // What this start took, for the next one's sign (not one that played hidden first, nor a preview taken over)
            var st = this.streams;
            if (!this.loaderDone && !shown && st) {
                var kind = this.signKind === 'ahead' ? 'ahead' : st.live ? 'live' : st.drm ? 'drm' : st.sabr ? 'sabr' : 'guest';
                START_MS[kind] = Math.round((START_MS[kind] + Math.min(START_MOST_MS, Date.now() - this.signAt)) / 2);
                startKind = kind === 'ahead' ? startKind : kind;
            }
            this.loaderDone = true;
            // (its picture comes: no sign for a pause to hide or a resume to show)
            this.signHeld = false;
            this.filling.finish(shown ? FILL_NOW_MS : FILL_MS, shown ? 0 : SHOWN_MS - FILL_MS);
            // (a spinner: gone as the picture comes, at once where it is there already)
            this.hideSpinner(shown ? 0 : SHOWN_MS);
        }
        var steps = (window as any).__meetube.steps;
        if (this.want && steps && !steps[type]) {
            steps[type] = Date.now() - this.askedAt;
            if (type === 'playing' || type === 'moving') {
                note(type, this.want.id + ' at ' + timeOf(this.video).toFixed(2) + ', buffered ' + ranges(bufferedOf(this.video)));
            }
        }
        return steps ? steps[type] : 0;
    }

    /** The format of the picture at the playhead, as the engine loaded it there (null: it does not tell) */
    private formatShown(): Format | null {
        var engine = this.engine;
        return engine && engine.formatAt ? engine.formatAt(timeOf(this.video)) : null;
    }

    /** The quality tag drawn anew where the picture playing has another quality than it says (nothing loaded at the playhead
     * a moment: it stays as it is) */
    private tagShown(): void {
        if (!this.moving) {
            return;
        }
        var shows = this.formatShown();
        var lines = shows ? shows.height : this.taggedHeight && this.engine && this.engine.formatAt ? 0 : this.video.videoHeight;
        if (lines && lines !== this.taggedHeight) {
            this.tagQuality(lines);
        }
    }

    /** The quality tag for the picture playing, h lines high: with its format's frame rate (the format asked for if it
     * is that high, else the video's of that height in the same codec) and under that format's name (linesOf: a
     * 3840x1920 picture's is 2160p) */
    private tagQuality(h: number): void {
        this.taggedHeight = h;
        var f = this.format;
        var kind = f ? kindOf(f.mime) : '';
        var of = f && f.height === h ? f : this.streams ? this.streams.videos.filter(function (o) { return o.height === h && kindOf(o.mime) === kind; })[0] : null;
        this.osd.setQuality(of ? linesOf(of) : h, of ? of.fps : 0, f ? codecName(f.mime) : '', this.way(), !!f && !!hdrOf(f.mime), of ? formatMore(of) : '', this.soundTag());
    }

    /** The sound playing as the quality tag names it ("AAC", "Dolby Digital Plus 5.1"; '' none yet) */
    private soundTag(): string {
        var audio = this.audioFormat();
        return audio ? soundName(soundOf(audio.mime, audio.channels || 2)) : '';
    }

    /** The video plays from the signed-in streams (SABR): said in the quality tag and Stats for nerds (a live
     * stream's engine, also for one just over that came signed in, is not that). The player's own SABR engine, or the
     * Android app's video layer's engine, which says so itself */
    private bySabr(): boolean {
        return !!this.engine && this.engine.bySabr === true;
    }

    /** How the playing video's streams came, for its quality tag: copy-protected, the key system that plays them
     * ("Widevine", the TV's or Android's; "PlayReady" where a TV grants no Widevine: api/key-system.ts), "SABR" the
     * signed-in ones by SABR, '' a guest's */
    private way(): string {
        var drm = this.streams && this.streams.drm;
        return drm ? keySystemOf(drm.system).label : this.bySabr() ? 'SABR' : '';
    }

    /** The bar's time for a video (not live; its element's length: tick), as Settings › Screens › Time in the bar says
     * (osd.ts timeText), with the name of the chapter row's selected chapter, and its start for the time where it is
     * another than the one playing (the row opens on that one: its start standing there while the video played on read
     * as a time that had stuck); else where a pending jump lands, else where it plays (still starting: where it starts,
     * of its format's length; the element may hold the previous video) */
    private showTime(length: number): void {
        var chosen = this.chapterRow.selected;
        var now = this.position();
        var whole = this.moving ? length : this.format ? this.format.duration : 0;
        var at = chosen && !this.chapterRow.plays(now) ? chosen.start : this.target >= 0 ? this.target : now;
        var name = chosen ? chosen.title : this.osdMarks.nameAt(at);
        // (the rate as the chapter skip times it: content seconds per second, pace.ts rateOf; joined without an array,
        // at each time update while the bar shows)
        var time = timeText(at, whole, prefs().barTime, rateOf(this.video), Date.now());
        this.osd.setTime(name ? time + DOT + name : time, whole ? now / whole : 0);
    }

    /** The bar's time told anew where no time update comes to tell it (a paused video's: its rate changed, its end as a
     * time of day moving on); while the bar shows, for the open video's own time (not live) */
    private timeAnew(): void {
        if (this.osd.shown && this.ownTime() && !this.liveSpan()) {
            this.showTime(this.windowLength() || lengthOf(this.video));
        }
    }

    /** Whether the element's time is the open video's: one is open, and Up next's is not loaded in its place */
    private ownTime(): boolean {
        return !!this.want && !(this.primed && this.primed.kind === 'next');
    }

    /** Per time update: the bar, subtitles, report, stats, the start's last step (which starts subtitles and the
     * report) and SponsorBlock skips */
    private tick(): void {
        var v = this.video;
        var want = this.want;
        // A jump's picture moving there
        if (this.landing && !this.jumping && !v.seeking && !this.seekPending() && timeOf(v) > this.landFrom + 0.05) {
            this.land();
        }
        // Up next's video is loaded in its place: the time is not this video's
        if (!want || !this.ownTime()) {
            return;
        }
        var self = this;
        // The quality tag follows the picture playing: a switch in place shows once it takes effect, seconds after it
        // is asked (Android: only while the bar shows, else as it shows: a write to the hidden bar redraws its layer
        // beside the video's frames)
        if (this.osd.shown || !android()) {
            this.tagShown();
        }
        // (by the format playing: on a reused pipeline the element may still tell the video before's size a moment)
        if (this.moving && this.format) {
            this.fit(this.format.width, this.format.height);
        }
        // Playing with data and not seeking (not a start's seek before the picture arrives, nor one its engine has
        // still to ask: a reused pipeline stands where the last video did until then), past where a reused pipeline
        // waits (OFF_START_S)
        if (!this.moving && timeOf(v) > OFF_START_S && !v.paused && !v.seeking && v.readyState >= 3 && !this.seekPending()) {
            this.moving = true;
            if (this.osd.shown) {
                this.lightOsd();
            }
            // (what stops it from here on is told anew)
            this.played = true;
            this.movedAt = Date.now();
            this.outage++;
            // Cancel the start's watch, else a video ending soon after (with Up next's loaded in its place) would count
            // as not started and take the ladder's next step
            clearTimeout(this.startTimer);
            this.watchStalls();
            // Moving as a guest after the ladder switched methods: the guest path goes first for the next videos a
            // while; moving by the account's streams after it: counted, the second video within a while makes them
            // first (api/streams.ts switchedToSabr)
            // (nor the iOS client's: the way of a video made for kids, not of the others)
            // (not one handed over in place: the guest's start played and goes on, handOverTo)
            if (this.tries.switched && !this.tries.handedOver && this.streams && !this.streams.ios) {
                if (byAccount(this.streams)) {
                    switchedToSabr(want.id);
                } else {
                    learnMethod(false);
                }
            }
            if (this.format) {
                this.kindMoves(kindOf(this.format.mime));
            }
            if (this.tries.from < 0) {
                this.tries.from = timeOf(this.video);
                this.tries.livePlayed = !!this.streams && !!this.streams.live;
            }
            noteZap(want.id, this.step('moving'));
            this.onStarted(want.id, want.channel);
            if (want.shorts) {
                this.shorts.moved(want.id);
            }
            var short = !!want.shorts;
            this.afterMoving(FRAMES_AHEAD_MS, function () {
                // (not a Short's: it jumps only with the bar shown, whose showOsd fetches them; one sheet per
                // Short passed by Down was fetched for nothing, the big run's SH1 2026-12-18)
                if (!short) {
                    self.osdSeek.prefetch(timeOf(self.video), true);
                }
                self.flatCheck();
            });
            this.afterMoving(PAGE_MS, function () {
                if (!self.watch.shown) {
                    self.watch.ready();
                }
            });
            if (!want.paidShown) {
                want.paidShown = true;
                if (!this.watch.shown) {
                    this.showPaid();
                }
            }
            // What came during the start laid out in a task of its own (not one long block with this tick's work; the
            // phone told then, if that brought details)
            this.afterMoving(0, function () {
                if (self.layLater()) {
                    self.onChange();
                }
            });
            var wait = want.peeked && placesLate() ? BESIDE_MS : 0;
            want.peeked = false;
            this.afterMoving(wait, function () { self.beside(); });
            this.afterMoving(guestCut() - timeOf(v) < HANDOVER_ASK_S ? wait : HANDOVER_ASK_MS, function () { self.handOverAhead(want as Want); });
            // Playing now (no longer loading)
            this.onChange();
            // One report per playback (renewed URLs restart the picture, not the playback)
            if (prefs().history && !this.report && !(this.streams && this.streams.live)) {
                this.report = new WatchReport(want.id, timeOf(v), function () {
                    var audio = self.audioFormat();
                    return { video: self.format ? self.format.itag : 0, audio: audio ? audio.itag : 0 };
                });
            }
        } else if (this.report && !v.paused) {
            this.report.at(timeOf(v));
        }
        // (where the picture is: read once for the looks at the end below, and kept for once its element no longer
        // tells it, position)
        var playhead = this.moving ? timeOf(v) : 0;
        if (this.moving && (playhead > 0 || !this.timeLost())) {
            this.lastAt = playhead;
        }
        // The video's length: the element's, but while its engine tells the TV a jump's window (engine.ts WINDOW_S) the
        // engine's, as the window's end must not pass for the video's below (a part to skip that runs past it would
        // end the video)
        var length = this.windowLength() || lengthOf(v);
        if (this.report && length > 0) {
            this.watchLength = length;
        }
        // (the Shorts screen's line along the box: at this tick, as the bar's time; not while the bar shows its own)
        if (want.shorts && this.moving && length > 0 && !this.osd.shown) {
            this.shorts.progress(want.id, shownTime(v) / length);
        }
        // Stuck at the very end (the time stands): ended here
        if (this.moving && length > 0 && length - playhead < END_STUCK_S && !v.paused) {
            clearTimeout(this.endTimer);
            var stood = playhead;
            this.endTimer = setTimeout(function () {
                if (self.want === want && !v.ended && !v.paused && Math.abs(timeOf(v) - stood) < 0.05) {
                    note('end', 'stood at ' + stood.toFixed(2) + ' of ' + length.toFixed(2));
                    self.ended();
                }
            }, END_STUCK_MS) as unknown as number;
        }
        var span = this.liveSpan();
        // (a live stream has no end; a video's own length: a start's window may still be told; a Short's next is the
        // Shorts screen's: shorts.ts moved)
        var whole = this.moving && !want.shorts && !span ? this.length() : 0;
        if (whole > 0) {
            this.nearEnd(whole - playhead);
        }
        if (this.osd.shown && span) {
            // Live: LIVE, or how far behind the head (a pending jump's), on a bar over the stream's window
            this.osd.setTime(liveTime(this.target >= 0 ? this.target : span.at, span), liveShare(span.at, span));
            this.showLoaded();
        } else if (this.osd.shown) {
            this.showTime(length);
            this.showLoaded();
        }
        this.drawSubtitle(false);
        this.stats.tick();
        // A part the playhead is in (its timer missed it, or a jump landed in it), only once the picture moves: a start
        // skips segments itself, and before that the time may be stale; nor while a jump waits in the engine (it plays
        // on where it was until then: the jump is not given up for a part there). Then the timer for the next one
        var at = this.moving && !this.seekPending() ? segmentAt(this.segments, timeOf(v), this.skipped) : -1;
        if (prefs().skipAsk) {
            this.offer(at);
        } else if (at >= 0 && this.engine) {
            this.skip(at);
        }
        this.armSkip();
    }

    /** A video playing left (s) before its end: what plays at the end preloaded NEXT_AHEAD_S before it; where that
     * plays at once (no Up next wait) from its beginning, its start's first answer too FIRST_AHEAD_S before it, as the
     * next Short's. Each once a video (start resets them); none for a repeat */
    private nearEnd(left: number): void {
        if (!this.aheadTold && left < NEXT_AHEAD_S) {
            this.aheadTold = true;
            var coming = this.loop ? null : this.atEnd();
            if (coming) {
                this.onAhead(coming, true);
            }
        }
        // (not while its comments or the side panel are open: the end waits for them, the answer could go unused; again
        // after a jump back from there: the one asked is let go unused AHEAD_KEEP_MS on, or taken if still kept)
        if (!this.firstTold && left < FIRST_AHEAD_S && !(this.watchPage && this.watchPage.reading)) {
            this.firstTold = true;
            var first = this.loop || this.endWait() ? null : this.atEnd();
            if (first && !first.start) {
                this.onAhead(first, true, true);
            }
        } else if (this.firstTold && left > FIRST_AHEAD_S + 5) {
            this.firstTold = false;
        }
    }

    /** Whether the playhead runs on by itself in this video (its picture moves, not paused, no jump aimed or on its
     * way; not Up next's video in its place): where it will be can be told from where it is */
    private runsOn(): boolean {
        var v = this.video;
        return !!this.want && this.moving && !!this.engine && !(this.primed && this.primed.kind === 'next') && !v.paused && !v.seeking && !this.jumpComing() &&
            !this.seekPending();
    }

    /** A jump aimed that runs by itself (its presses' wait, a bar's release); not one waiting for OK (Jump on OK), for
     * as long as the viewer leaves it: the video plays on meanwhile, its stalls, quality steps and SponsorBlock's parts
     * as any playing video's */
    private jumpComing(): boolean {
        return this.target >= 0 && !this.okWait;
    }

    /** SponsorBlock's parts are skipped as the playhead reaches them, not at the time update after (a quarter second
     * of the part played by then): a timer for the next one's start, from where it plays and at its speed, looked at
     * anew at each time update (the playhead's own word), pause, seek and change of speed, and set anew when that
     * moves it (by SKIP_NEAR_S or more: not a new timer four times a second). Run, it skips if the playhead is there
     * (SKIP_NEAR_S), else it is set anew (the picture stood meanwhile). The time update's own check (tick) stays for a
     * part the playhead is already in */
    private armSkip(): void {
        var self = this;
        var v = this.video;
        var list = this.segments;
        var t = timeOf(v);
        var next = -1;
        var runs = this.runsOn() && !prefs().skipAsk;
        for (var i = 0; runs && i < list.length; i++) {
            if (!this.skipped[i] && list[i].start > t && (next < 0 || list[i].start < list[next].start)) {
                next = i;
            }
        }
        var due = next < 0 ? 0 : Date.now() + (list[next].start - t) * 1000 / rateOf(v);
        if (this.skipTimer && next === this.skipNext && Math.abs(due - this.skipDue) < SKIP_NEAR_S * 1000) {
            return;
        }
        clearTimeout(this.skipTimer);
        this.skipTimer = 0;
        this.skipNext = next;
        this.skipDue = due;
        if (next < 0) {
            return;
        }
        this.skipTimer = setTimeout(function () {
            self.skipTimer = 0;
            var now = timeOf(v);
            if (self.runsOn() && self.segments === list && !self.skipped[next] && now >= list[next].start - SKIP_NEAR_S && now < list[next].end) {
                self.skip(next);
            } else {
                self.armSkip();
            }
        }, due - Date.now()) as unknown as number;
    }

    /** Ask first (Settings › SponsorBlock): the part the playhead is in (at; -1 none) offered in a toast with its
     * kind's edge for as long as it plays, OK skipping it (onKey); its toast taken away as the playhead leaves it */
    private offer(at: number): void {
        if (at === this.offeredPart) {
            return;
        }
        var was = this.offeredPart;
        this.offeredPart = at;
        if (at < 0) {
            if (was >= 0) {
                toastOff();
            }
            return;
        }
        var s = this.segments[at];
        var v = this.video;
        toast(tr('{1} · OK to skip', segmentName(s)), undefined, skipEdge(s.category), Math.max(1000, (s.end - timeOf(v)) * 1000 / (rateOf(v) || 1)));
    }

    /** Subtitles that tell when their text changes next (captions.ts nextAt) show the change then,
     * not at the time update after (a quarter second late at most: a sentence shown after its first word is said). As
     * armSkip: a timer from where it plays and at its speed, set when the change is nearer than SUBTITLE_AHEAD_MS (else
     * a time update comes first and sets it), looked at anew at each time update, pause, seek and change of speed. Run
     * (byTimer), it shows the text there and sets the next; early (the picture stood meanwhile) it is set anew, at most
     * SUBTITLE_TRIES times until the next time update. Where it plays is told by the even clock (subtitleTime), read
     * while such subtitles play: the element's own time alone set a sentence 0.2 s late on the TV. at: that time, where
     * the caller has just taken it */
    private armSubtitle(byTimer: boolean, at?: number): void {
        var self = this;
        var v = this.video;
        var track = this.track;
        if (at === undefined) {
            this.evenRun();
        }
        var t = at === undefined ? this.subtitleTime() : at;
        var next = track && this.runsOn() ? track.nextAt(t) : -1;
        var wait = next >= 0 ? (next - t) * 1000 / rateOf(v) : -1;
        var due = wait >= 0 && wait < SUBTITLE_AHEAD_MS ? Date.now() + wait : 0;
        if (!byTimer) {
            this.subtitleEarly = 0;
        }
        if (this.subtitleTimer && due && Math.abs(due - this.subtitleDue) < SUBTITLE_NEAR_MS) {
            return;
        }
        clearTimeout(this.subtitleTimer);
        this.subtitleTimer = 0;
        this.subtitleDue = due;
        if (!due || byTimer && ++this.subtitleEarly > SUBTITLE_TRIES) {
            return;
        }
        this.subtitleTimer = setTimeout(function () {
            self.subtitleTimer = 0;
            if (self.track === track && self.ownTime()) {
                self.drawSubtitle(true);
            }
        }, wait + 1) as unknown as number;
    }

    /** Skips part at (SponsorBlock's) now: its notice, the parts that follow it at once with it (skipFrom), and a jump
     * past its end as any jump goes (jumpTo: with quick jumps onto the first keyframe at or after the end, so none of
     * the part plays). A part to the very end (an outro) ends the video now rather than jump to its last frame */
    private skip(at: number): void {
        var v = this.video;
        var length = this.windowLength() || lengthOf(v);
        var end = this.skipFrom(at);
        if (length > 0 && end >= length - END_SKIP_S) {
            v.pause();
            if (this.report) {
                this.report.at(length);
            }
            this.ended();
        } else {
            this.jumpTo(end, true);
        }
    }

    /** From the picture's start: a picture that keeps standing while it should play, its buffer at the playhead not
     * growing (a server or network that hangs, answers without the media it needs; not a link merely too slow for the
     * quality, whose buffer grows; not paused, not ended, not live) fails as 'stalled': reloaded at the same spot, as
     * the fallback ladder says (standing while the line is down does not count). Frozen with FROZEN_AHEAD_S buffered
     * ahead (a decoder that hangs: no matter of the connection), it is nudged on NUDGE_S first (Freezes), then fails
     * as 'frozen': the ladder's steps for a video that does not play here */
    private watchStalls(): void {
        this.restStalls();
        this.stalls.reset();
        this.freezes.reset();
        this.auto.reset(Date.now());
        this.armStalls();
    }

    /** The stall watch's timer (watchStalls), set where it is not running and a video is open (a tile's preview plays
     * in the same element, `moving` left as the closed video had it); it stops itself where nothing can stall: no video
     * open, a picture that no longer moves (a start anew, whose own watch looks at it; the video stopped) or that does
     * not play (paused, at its end), and the next 'playing' of a moving picture sets it again. A live stream is not
     * watched for standing (at its head it waits for the broadcaster's next part): of the check it gets the quality
     * on Auto alone, which follows the line as any video's (before, a stream too heavy for the line stalled on at the
     * quality it began with) */
    private armStalls(): void {
        if (this.stallTimer || !this.want) {
            return;
        }
        var self = this;
        var v = this.video;
        var last = -1;
        var loaded = -1;
        var live = !!(this.streams && this.streams.live);
        this.stallTimer = setInterval(function () {
            if (!self.want || !self.moving || self.held || v.paused || v.ended) {
                self.restStalls();
                return;
            }
            self.clock.tell();
            if (self.prepared) {
                self.handOverPrepared();
            }
            if (live) {
                // (a live picture standing, too little in: not counted)
                if (!self.tryRate(v.seeking || v.readyState < 3 || self.jumpComing() || !!self.landing)) {
                    self.autoStep();
                }
                return;
            }
            var t = timeOf(v);
            // (played: not a picture that stands, nor a jump under way)
            if (self.tries.roomAt >= 0 && t !== last && !v.seeking && v.readyState >= 3) {
                self.roomPassed();
            }
            var buffered = bufferedOf(v);
            var end = bufferedEnd(buffered, t);
            var stood = (v.seeking || v.readyState < 3 || t === last) && end <= loaded;
            // Frozen: standing with media buffered ahead, the decoder behind. This TV's Chrome tells it at readyState 3
            // and up (seen at 120 frames a second); a newer Chromium (Android TV's web view, 2026-12-08, at 1.25x and
            // up) at 2, its frame counts still for 17 s with 25 s buffered ahead, the buffer not growing. At 2 the
            // media must be there at the playhead itself (in a range, not before a hole the engine hops: hopStalled)
            // and no longer coming in (as 'stood' asks: a pipeline waiting after an underflow for more than it has,
            // on a slow line, gets it and plays on), no seek of the engine on its way and the line up; a seek's own
            // wait is 'seeking' and a jump's 'landing' at any readyState
            var ahead = v.readyState >= 3 ? end - t : 0;
            if (v.readyState === 2 && t === last && end <= loaded && !self.seekPending() && !lineDown()) {
                ahead = bufferedEnd(buffered, t, 0) - t;
            }
            var frozen = !v.seeking && t === last && ahead >= FROZEN_AHEAD_S && !self.jumpComing() && !self.landing;
            last = t;
            loaded = end;
            var freeze = self.freezes.note(frozen, Date.now());
            // Paced, the picture standing with media ahead is this TV's decoder behind at the frame rate asked of it,
            // not the line nor YouTube (seen at 120 frames a second: the picture's clock dragging, then standing):
            // what fits is taken lower from now on and the video plays on from where it is, a size or a speed down
            if (freeze && pace() !== 1) {
                strained();
                note('paced too fast', 'frozen at ' + t.toFixed(2) + ', buffered ' + ranges(bufferedOf(v)) + ': a size or a speed down');
                self.freezes.reset();
                if (self.repace()) {
                    return;
                }
            }
            if (freeze && self.endsEarly('frozen')) {
                return;
            }
            if (freeze === 'nudge') {
                note('nudged', 'frozen at ' + t.toFixed(2) + ', buffered ' + ranges(bufferedOf(v)));
                seekVideo(v, t + NUDGE_S);
            } else if (freeze === 'reload' || self.stalls.note(stood, Date.now(), lineDown())) {
                // (frozen with media buffered ahead: the decoder, no matter of the connection)
                var how = freeze === 'reload' ? 'frozen' : 'stalled';
                note(how, 'at ' + t.toFixed(1));
                self.freezes.reset();
                self.failed(how);
            } else if (!self.tryRate(v.seeking || stood || self.jumpComing() || !!self.landing)) {
                self.autoStep();
            }
        }, STALL_CHECK_MS) as unknown as number;
    }

    /** The stall watch's timer stopped (paused, at its end, no longer moving), until armStalls; a stall or a freeze
     * under way ends with the playing, not counted on through the pause */
    private restStalls(): void {
        if (!this.stallTimer) {
            return;
        }
        clearInterval(this.stallTimer);
        this.stallTimer = 0;
        this.rateTrial.trial = null;
        var now = Date.now();
        this.stalls.note(false, now);
        this.freezes.note(false, now);
    }

    /** To the background: stop the video; back: resume where it was. One that stood paused comes back paused: its
     * start is held in its own turn, before its streams can come and anything of it be played (pause: no sound, no
     * moving picture, no loading sign over it; its picture and the info bar stand and its details are laid out, as at
     * a pause in any start), and Play or OK plays it from there (resume) */
    private visibility(): void {
        var want = this.want;
        if (document.hidden) {
            this.peekStop();
            // (Settings › Playback › Background audio: a playing video plays on, the shell's player keeping it, its
            // sound alone; the next one waits for the app to come back, its start needing frames a hidden page has not)
            if (want && !this.held && prefs().backgroundAudio && effectsWork()) {
                return;
            }
            if (want) {
                // (paused by the viewer or a phone; not one at its end with the next one counting down, which comes
                // back to its countdown)
                this.awayHeld = this.held && !this.upNext.counting;
                this.away = this.close();
            }
            // Free the TV's decoder for the foreground app
            this.release();
        } else if (this.away) {
            var back = this.away;
            var held = this.awayHeld;
            this.start(back);
            if (held) {
                // (said in the play log: this start stands on purpose, with nothing after it there until Play)
                note('held', back.id + ' at ' + back.t.toFixed(1) + ': paused, as it stood when the app went away');
                this.pause();
            }
        } else if (this.shortsOn) {
            // (the sidebar's first Short, if it came while away)
            this.shorts.resume();
        }
    }
}

/** A video's streams by one method (sabr, else as a guest), and how they are asked for (load) */
interface Source {
    sabr: boolean;
    ask: (asking: Asking) => Promise<Streams>;
    /** Its start is one anew of this video's own picture, on screen and moving: the element stays displayed until the
     * new start plays (playFormat) */
    anew?: boolean;
}

/** A sound format for the Error log: its itag, and the copy it is */
function soundCopy(f: Format): string {
    return f.itag + (f.boost ? ' (Voice boost)' : f.drc ? ' (stable volume)' : '');
}

/** Whether a video's signed-in streams may have more for its sound than s: s a guest's, not live, and the other
 * method not failed for it (only) (soundAhead, resound) */
function moreSignedIn(s: Streams): boolean {
    return !byAccount(s) && !s.live && !s.only;
}

/** The sound a buffer holding held goes on with in track (a handover in place, a kept or loaded-ahead video taken):
 * sound (a kept one, '': Settings') where the format the player names by it is of held's type (none held: as it is);
 * else, with keep, held's type, kept for the rest of the video (no other codec in place: soundKept); null: neither
 * (another type only: not in place). Mime types alone, as every switch in place compares them */
function soundFit(held: Format | null | undefined, track: AudioTrack, sound: string, keep: boolean): string | null {
    if (!held || audioOf(track, sound).mime === held.mime) {
        return sound;
    }
    var kind = keep ? soundOf(held.mime, held.channels || 2) : '';
    return kind && track.sounds[kind] && audioOf(track, kind).mime === held.mime ? kind : null;
}

/** The audio format an engine's buffer holds (Engine.holding; null: not told, as by a protected or live engine) */
function heldSound(engine: Engine): Format | null {
    return engine.holding ? engine.holding()[1] || null : null;
}

/** The sound a video kept or loaded ahead is taken in (null: not taken, its buffer holds another type: soundFit). One
 * left keeps the type it played in (its kept sound) while Settings' sound is as it was left; Settings › Audio codec
 * changed since, it follows that, as a codec chosen in the Sound panel before Back does (leave). Not so, on the TV
 * 2026-12-18, stereo picked in Settings came back to the kept video in surround */
function primedSound(p: Primed): string | null {
    var left = p.kind === 'left';
    var keep = left && p.setting === prefs().sound;
    return soundFit(heldSound(p.engine), p.audio, left && !keep ? '' : p.sound || '', keep);
}

/** The track of audios that is track's, else the one a start would take (startTrack); null: none (offered, resound) */
function trackIn(audios: AudioTrack[], track: AudioTrack): AudioTrack | null {
    return audios.filter(function (t) { return t.id === track.id; })[0] || (audios.length ? startTrack(audios) : null);
}

/** Video id's streams asked anew by one method (sabr, with a reload's token if any; else as a guest, of the iOS client
 * where they came from it: ios), again while the request hangs, as long as asking says they are wanted */
function by(id: string, sabr: boolean, token: string, ios?: boolean): Source {
    return { sabr: sabr, ask: function (asking) {
        // (a video made for kids that VISIONOS refused with an account signed in, left for after the account's way:
        // here the player's own switch or renewal, past that way, so the iOS client's, and its alone from then on in
        // this source (a hang's ask again sends no known refusal first); not once the viewer has gone. A tile's
        // length lookup's refusal, left with nobody signed in, never comes here: a start that meets one asks for
        // itself, api/streams.ts keep)
        var ofIos = !!ios;
        return patient(function (fresh) {
            return streamsBy(id, sabr, token, fresh, ofIos).then(null, function (e: NoStreams) {
                if (!sabr && !ofIos && e.iosLeft && asking(false, false)) {
                    ofIos = true;
                    return streamsBy(id, false, '', true, true);
                }
                throw e;
            });
        }, function () { return asking(sabr, true); }, stuckFor(sabr));
    } };
}

/** How much media is buffered in all (s) */
function seconds(buffered: TimeRanges): number {
    var all = 0;
    for (var i = 0; i < buffered.length; i++) {
        all += buffered.end(i) - buffered.start(i);
    }
    return all;
}

/** The engine for a video's streams: a live stream's segments (by their own URLs, or the account's streams'), SABR
 * (the account's streams), else each format's own URL */
function engineFor(video: HTMLVideoElement, s: Streams | null, failed: (why: string) => void): Engine {
    var engine: Engine = nativeEngine(video, s, failed) || (s && s.live ? new LiveEngine(video, s.live, failed, s.sabr) : s && s.drm ? new DrmEngine(video, s.drm, failed) :
        s && s.sabr ? new SabrEngine(video, s.sabr, failed) : new DashEngine(video, failed));
    engine.quick = quickJumps();
    return engine;
}

/** The device's kept word on speeds (SPEED_KEY): true, false (normal only, measured twice), null (not known: measured
 * at the next speed chosen) */
export function speedsKept(): boolean | null {
    var kept = load<boolean | string>(SPEED_KEY);
    return kept === true ? true : kept === NORMAL_ONLY ? false : null;
}

/** The app's player (main.ts makes the one), for startsPaced */
var player: OwnPlayer | null = null;

/** Whether a start of video id of streams s (a Short's: shorts) plays in the formats picked now (startFormats, at the pace
 * in force: pace.ts): not one that starts at a pace of its own on webOS, its speed kept or Settings' (api/speeds.ts), whose
 * heads fetched ahead would be of formats it does not play (preload.ts) */
export function startsPaced(id: string, s: Streams, shorts?: boolean): boolean {
    return !player || player.paced(id, s, shorts);
}

/** Whether streams s play at normal speed whatever the speed chosen: a live stream's, and on webOS copy-protected ones
 * (the pace's sound is decoded in a worker, sound.ts, which encrypted sound cannot be: drm-engine.ts) */
function atNormalSpeed(s: Streams | null): boolean {
    return !!s && (!!s.live || !!s.drm && rescales());
}

/** Whether s are the account's streams: SABR's, or copy-protected ones played through the device's keys (api/streams.ts
 * Drm): a ladder's switch goes to a guest's from them, and the sound offers are a guest's alone */
function byAccount(s: Streams): boolean {
    return !!s.sabr || !!s.drm;
}

/** The engine as one playing a live stream (null: it plays a video, or there is none): the player's own, or the
 * Android app's video layer's, which says so itself */
function liveOf(e: Engine | null): LivePlays | null {
    return e && (e instanceof LiveEngine || (e as { live?: boolean }).live) ? e as LivePlays : null;
}

/** The Android app's own video layer (engine.ts NativeHook: named on the page by a script in the APK alone; webOS has
 * none): its engine for a video it plays (nativePlays), or null. The web view's own decoder is let go for it; its own
 * decoders are let go where it does not play the video (Settings › Android's video player off too) */
function nativeEngine(video: HTMLVideoElement, s: Streams | null, failed: (why: string) => void): Engine | null {
    var made = nativeHook();
    if (!made) {
        return null;
    }
    var engine = s && nativePlays(s) ? made.engine(video, s, failed, nativeLicence, readAhead()) : null;
    if (engine) {
        releasePipeline(video);
    } else {
        made.free();
    }
    return engine;
}

/** A licence for Android's layer (engine.ts Licence): its key system's request and the answer in base64 */
function nativeLicence(drm: Drm, session: string, request: string): Promise<string> {
    return licence(drm, session, base64Bytes(request)).then(base64);
}

/** Whether the Android app's own video layer plays these streams (where it is on in Settings): what the player's own
 * engines would take from a start fetched ahead is then not fetched (preload.ts) */
export function nativePlays(s: Streams): boolean {
    var made = nativeHook();
    return !!made && prefs().nativePlayer && made.plays(s);
}

/** Whether a start of s shows HDR: everywhere but on Android where its own player does not play s (Settings have it
 * off, it broke down in this run, or it declines these streams: NativeHook.plays), the web view's player showing none
 * (api/streams.ts hdrHere) */
function hdrStarts(s: Streams): boolean {
    return !android() || nativePlays(s);
}

/** The videos of s a start may take: all of them, or none in HDR where the start would show none (hdrStarts) */
function startable(s: Streams): Format[] {
    var videos = triedOut(s);
    return !s.hasHdr || hdrStarts(s) ? videos : videos.filter(function (f) { return !hdrOf(f.mime); });
}

/** Quick jumps (Settings): not on Android (LG's engine waits 3 s after a seek, Android's does not: a seek's window
 * there would only cost what it drops) */
function quickJumps(): boolean {
    return prefs().quickJumps && !android();
}

/** A choice of Zoom's by its name (VIDEO_FITS) */
function fitName(fit: string): string {
    return fit === 'fill' ? tr('Fill the screen') : fit === 'stretch' ? tr('Stretch') : fit === 'zoom' ? tr('Zoom in') : tr('Fit');
}

/** The shape of the video an element holds: its width by its height (0: none yet) */
function shapeOf(v: HTMLVideoElement): number {
    return v.videoWidth && v.videoHeight ? v.videoWidth / v.videoHeight : 0;
}

/** The look's sign when it is a spinner ('' not one) */
function spinnerSign(sign: string): string {
    return isSpinner(sign) ? sign : '';
}

/** Where a picture w by h lies in room (layout units; null: the player's whole box): the largest box of its shape, in the
 * middle; null for a picture of the room's own shape (within a hundredth: 16:9 in the whole box) */
export function pictureBox(w: number, h: number, room?: Rect | null): Rect | null {
    var r = room || WHOLE;
    if (Math.abs(w / h / (r.width / r.height) - 1) < 0.01) {
        return null;
    }
    return fitIn(r, w, h);
}

/** The player's whole box (layout units) */
var WHOLE: Rect = { left: 0, top: 0, width: LAYOUT_WIDTH, height: LAYOUT_HEIGHT };

/** Position and size el (px), rounded to whole pixels */
function box(el: HTMLElement, x: number, y: number, w: number, h: number): void {
    el.style.left = Math.round(x) + 'px';
    el.style.top = Math.round(y) + 'px';
    el.style.width = Math.round(w) + 'px';
    el.style.height = Math.round(h) + 'px';
}

/** The video format and audio track a start of s plays first: its own (a returning video's, a renewal's: itag,
 * audioId) where s has them, else what a start takes (startFormats); null each where there is none. One rule for the
 * load and for the start's look ahead at what the load will take (whether the pipeline playing can stay). */
function firstOf(s: Streams, itag: number | undefined, audioId: string | undefined): { video: Format | null; track: AudioTrack | null } {
    var fresh = startFormats(s);
    return {
        video: itag && startable(s).filter(function (f) { return f.itag === itag; })[0] || fresh && fresh.video,
        track: audioId && s.audios.filter(function (t) { return t.id === audioId; })[0] || fresh && fresh.track
    };
}

/** What asked brings, or otherwise once ms have passed */
function within<T>(asked: Promise<T>, ms: number, otherwise: T): Promise<T> {
    return new Promise<T>(function (ok, no) {
        var timer = setTimeout(function () { ok(otherwise); }, ms);
        asked.then(function (got) {
            clearTimeout(timer);
            ok(got);
        }, function (e) {
            clearTimeout(timer);
            no(e);
        });
    });
}

/** A start of video id at t as the player makes it, so preload, previews and Up next prepare what it takes: the streams
 * asked, its formats (null: none playable) and where it starts (past a skip segment containing t; SponsorBlock waited
 * for SEGMENTS_WAIT_MS at most: a start then goes on without its segments too) */
export function startOf(asked: Promise<Streams>, id: string, t: number): Promise<{ streams: Streams; formats: StartFormats | null; t: number }> {
    var parts = within(segments(id, prefs().skip), SEGMENTS_WAIT_MS, [] as Segment[]);
    return Promise.all<any>([asked, parts]).then(function (got) {
        var parts = got[1] as Segment[];
        var none = {};
        var at = prefs().skipAsk ? -1 : segmentAt(parts, t, none);
        return { streams: got[0] as Streams, formats: startFormats(got[0]), t: at < 0 ? t : chainEnd(parts, parts[at].end, none) };
    });
}

/** Where playing goes on from a part to skip ending at end: past the parts that follow at once too (within
 * SKIP_CHAIN_S), each marked in skipped (skipFrom; startOf, whose start is then where the player's own skip lands) */
function chainEnd(list: Segment[], end: number, skipped: { [index: number]: boolean }): number {
    for (var i = 0; i < list.length; i++) {
        if (!skipped[i] && list[i].start <= end + SKIP_CHAIN_S && list[i].end > end) {
            skipped[i] = true;
            end = list[i].end;
            i = -1;
        }
    }
    return end;
}

/** Subtitles for want: in the language a phone chose while its streams were away, else those chosen for it (a
 * returning video), else the last chosen language if the video has it */
function captionFor(s: Streams, want: Want): Caption | null {
    // (its channel's own with Subtitles per channel on: api/channel-captions.ts)
    var wish = captionsFor(s.channelId);
    // (none asked for: the list is not made; with a video's translations it held a start's thread 10-30 ms)
    if (want.caption === undefined && !want.captionLanguage && !wish) {
        return null;
    }
    var all = captionList(s);
    return want.captionLanguage ? captionIn(all, want.captionLanguage) :
        want.caption !== undefined ? all.filter(function (one) { return one.name === want.caption; })[0] || null : captionIn(all, wish);
}

/** The language that choosing c sets for the next videos: a translation's code as YouTube names it ("zh-Hant",
 * "pt-PT"), else the one its readers read ("en-GB" as "en", "zh-TW" as "zh-Hant") */
function captionCode(c: Caption): string {
    return c.kind === 'translated' ? c.language : readAs(c.language);
}

export interface Playing {
    id: string;
    t: number;
    duration: number;
    loaded: number;
    ended: boolean;
    waiting: boolean;
    paused: boolean;
}

/** Whether this device takes a video prepared hidden (loaded ahead paused while its tile has the focus): yes but on
 * Android where an NVIDIA device runs the app (a Shield TV 2017 showed the first frame only, 2026-11-15) or a start
 * here found it did not (checkAhead). webOS: always */
export function hiddenAheadOk(): boolean {
    var shell = android();
    if (!shell) {
        return true;
    }
    if (hiddenAhead === null) {
        hiddenAhead = aheadStrikes() < AHEAD_STRIKES && !(shell.device && /nvidia/i.test(shell.device()));
    }
    return hiddenAhead;
}

/** Starts here that found a video prepared hidden showing its first frame only (checkAhead) */
function aheadStrikes(): number {
    return load<number>(NO_HIDDEN_KEY) || 0;
}

/** Tests: hiddenAheadOk asks anew */
export function forgetHiddenAhead(): void {
    hiddenAhead = null;
}

/** Shows a notice chip with its words for ms, then hides it keeping its room (a chip beside it stays where it is);
 * returns the timer */
function showNotice(chip: HTMLElement, text: string, ms: number): number {
    setNotice(chip, text);
    return setTimeout(function () { setShown(chip, false); }, ms) as unknown as number;
}

/** Frames the video decoded so far (-1: not told here) */
function framesDecoded(v: HTMLVideoElement): number {
    var q = v.getVideoPlaybackQuality ? v.getVideoPlaybackQuality() : null;
    var n = q ? q.totalVideoFrames : (v as CountedVideo).webkitDecodedFrameCount;
    return typeof n === 'number' ? n : -1;
}

/** The formats a start plays (preloaded ahead): the Settings quality (Auto and Highest: the TV's max, 4K) in the
 * Settings codec where the video has it, and the audio track Settings › Audio language picks (api/streams.ts
 * startTrack: the original by default), its format (stable volume if on); null: none playable */
export function startFormats(s: Streams): StartFormats | null {
    // At equal height and frame rate, the kept pipeline's codec, so it is reused (player/pipeline.ts)
    // (a song's art track: no higher than its music screen needs)
    var video = pickFormat(preferred(startable(s)), linesFor(s), pictureKind());
    var track = s.audios.length ? startTrack(s.audios) : null;
    return video && track ? { video: video, audio: audioOf(track), track: track } : null;
}

/** A start's formats (startFormats): the video's, the audio track's and that track */
export interface StartFormats {
    video: Format;
    audio: Format;
    track: AudioTrack;
}

/** The formats the quality menu offers: the Settings codec's (preferred), or all when the one playing is of another
 * codec (the fallback ladder left it, or a format kept from before the setting changed); of them those in the range
 * playing (HDR or SDR; none playing: the first's, the one a start takes), so a video in HDR lists its HDR qualities
 * and no step in the menu changes the range */
export function menuFormats(videos: Format[], playing: Format | null): Format[] {
    var mine = preferred(videos);
    var list = !playing || mine.indexOf(playing) >= 0 ? mine : videos;
    var range = playing ? hdrOf(playing.mime) : list.length ? hdrOf(list[0].mime) : '';
    return list.filter(function (f) { return hdrOf(f.mime) === range; });
}

/** The screen rate (Hz) for a video's frame rate: one each frame shows evenly at (25 and 30 fps at 50 and 60 Hz, as a
 * TV's 25 or 30 Hz modes are rare) */
export function displayRate(fps: number): number {
    return fps === 25 || fps === 30 ? fps * 2 : fps;
}

/** The screen at the rate of a video of fps frames a second, as Settings > Playback > Auto frame rate says */
function matchRate(fps: number): void {
    var how = prefs().frameRate;
    preferFrameRate(how === 'off' ? 0 : displayRate(fps), how === 'on');
}

/** The equalizer's choice by name (the Android app's sound effects) */
function equalizerName(n: number): string {
    return n === EQ_BASS_BOOST ? tr('Bass boost') : n === EQ_OFF ? tr('Off') : equalizerPresets()[n] || tr('Off');
}

/** Spatial sound's choice by name */
function spatialName(n: number): string {
    return [tr('Off'), tr('Light'), tr('Wide')][n] || tr('Off');
}

/** The volume boost's choice by name */
function boostName(n: number): string {
    return n === 100 ? tr('Off') : n + ' %';
}

/** The player's panel for the equalizer, spatial sound or the volume boost: the choice is kept in Settings and heard at
 * once */
function effectLines(which: 'equalizer' | 'spatial' | 'volumeBoost'): PanelLine[] {
    var name = which === 'spatial' ? spatialName : which === 'volumeBoost' ? boostName : equalizerName;
    var choices: number[] = which === 'spatial' ? [0, 1, 2] : which === 'volumeBoost' ? BOOSTS : [EQ_OFF, EQ_BASS_BOOST].concat(equalizerPresets().map(function (name, i) { return i; }));
    return choices.map(function (value) {
        return { label: name(value), chosen: prefs()[which] === value, back: true, action: function () {
            setPref(which, value);
            applyEffects();
        } };
    });
}

/** Settings › Video quality's choice for a quality of so many lines: its own, or the next above for one between them
 * (2880p, an odd size without YouTube's name), so that it is within it */
function settingFor(lines: number): number {
    return [144, 240, 360, 480, 720, 1080, 1440, 2160].filter(function (one) { return one >= lines; })[0] || HIGHEST;
}

/** "1080p60", "2160p", "2160p60 HDR", "1080p Premium", "720p Super resolution", as YouTube names its qualities */
function qualityName(f: Format): string {
    var more = formatMore(f);
    return linesOf(f) + 'p' + (f.fps > 30 ? f.fps : '') + (hdrOf(f.mime) ? ' HDR' : '') + (more ? ' ' + more : '');
}

/** A video format's codec and bitrate as the quality list shows them under its name: "VP9 · 4.2 Mbps", "H.264 · 879 kbps"
 * (either alone where the other is not known) */
function formatLine(f: Format): string {
    var kbps = Math.round(f.bitrate / 1000);
    var rate = !kbps ? '' : kbps >= 1000 ? (kbps / 1000).toFixed(1) + ' Mbps' : kbps + ' kbps';
    return [codecName(f.mime), rate].filter(function (s) { return !!s; }).join(' · ');
}

/** What a video format is besides its size and range, as YouTube names it: its higher-bitrate copy for Premium
 * accounts, its upscaled copy; '' neither */
export function formatMore(f: Format): string {
    return f.premium ? 'Premium' : f.upscaled ? tr('Super resolution') : '';
}

/** YouTube's reason for refusing video id (e), as its player says it in the app's language, else as the request had it */
/** What a start of the app makes anew, where YouTube keeps failing a video on a line that answers (why): the hidden
 * youtube.com page and its client details, the player script, and the shell's networks passed over and connections
 * kept (Net.anew). Issue #37: the picture stood under "YouTube is not answering properly" until the app was restarted */
function runAnew(why: string): void {
    var now = Date.now();
    if (anewAt && now - anewAt < ANEW_AGAIN_MS) {
        return;
    }
    anewAt = now;
    note('anew', why + ': YouTube keeps failing on a line that answers: its page, script and connections made anew');
    restartPage();
    forgetScript();
    var shell = android();
    if (shell && shell.netAnew) {
        shell.netAnew();
    }
}

function saidReason(id: string, e: NoStreams): Promise<string> {
    return reasonInLanguage(id, e).then(function (said) {
        return said || saidBy(e);
    }, function () {
        return saidBy(e);
    });
}
