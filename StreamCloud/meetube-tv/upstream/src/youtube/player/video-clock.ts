// The time of day over a video, in the corner Settings › Screens › Clock in videos says (api/prefs.ts videoClock), in
// the screens' clock's style (ui/clock.ts), and under it when the video ends (videoClockEnds): a smaller clock in that
// style, in Normal and Time and date (whose second line is today's) among the words for it ("ends 18:03"), in the
// others, beside which words look out of place, after an arrow to a bar (Day's without the day's line, which tells of
// now). It has no timer: main.ts tells it each minute, and the end is written then and by what looks at the video anyway
// (own-player.ts: the stall watch once a second while it plays, the controls while it is paused), so that no start and
// no jump does more for it.
import { h, setClass, standsBy, toggleClass } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { android } from '../core/platform.js';
import { prefs } from '../api/prefs.js';
import { Clock } from '../ui/clock.js';
import { icon } from '../ui/icons.js';

/** The end's line while there is none to tell */
var NO_END = 'by-video-ends by-video-ends--none';
/** The clock and the end's line in one pill, the date clock's look (themes/youtube.css, ui/theme.ts) */
var PILL = 'by-video-pill by-clock--date';

export class VideoClock {
    private corner: HTMLElement;
    private clock: Clock;
    private ends: HTMLElement;
    /** The end's own clock (null: not asked for yet, nothing made for it) */
    private end: Clock | null = null;
    /** Its last style and time of day (the minute of the day; -1: none told yet) */
    private style = 'normal';
    private at = -1;
    /** It shows in a corner; only with the player's controls (videoClockBar); put away now, they being hidden (standing
     * by as they do: kept drawn, back at the next frame); with the video's end under it */
    private on = false;
    private bar = false;
    private away = false;
    private tells = false;

    /** In player (its element); endsAt: the minute of the day the open video ends at (-1: live, or its length not known) */
    constructor(private player: HTMLElement, private endsAt: () => number) {
        this.corner = player.appendChild(h('div', 'by-video-corner')) as HTMLElement;
        this.clock = new Clock(this.corner.appendChild(h('div', 'by-video-clock')) as HTMLElement, 'by-video-clock');
        this.ends = this.corner.appendChild(h('div', NO_END)) as HTMLElement;
    }

    /** The time of day hours:minutes, in style (Android: not while it is hidden, drawn as it shows: nothing drawn anew
     * beside the video's frames) */
    set(style: string, hours: number, minutes: number): void {
        this.style = style;
        this.at = hours * 60 + minutes;
        if (this.on && !this.away || !android()) {
            this.clock.draw(style, hours, minutes);
        }
        this.tell();
    }

    /** When the video ends, written where it changed; none: another video starts, nothing said until its picture moves */
    tell(none?: boolean): void {
        if (this.end && this.tells && !this.away) {
            var at = none ? -1 : this.endsAt();
            setClass(this.ends, at < 0 ? NO_END : this.style === 'normal' || this.style === 'date' ? 'by-video-ends' : 'by-video-ends by-video-ends--sign');
            toggleClass(this.corner, PILL, at >= 0);
            if (at >= 0) {
                this.end.draw(this.style === 'day' || this.style === 'date' ? 'normal' : this.style, Math.floor(at / 60), at % 60);
            }
        }
    }

    /** The player shows (shown) or hides, its controls shown (bar) or not: the clock as Settings say now; none while
     * the player is hidden, so a preview in a tile has none */
    show(shown: boolean, bar: boolean): void {
        var p = prefs();
        var corner = shown ? p.videoClock : 'off';
        this.on = corner === 'left' || corner === 'right';
        this.bar = this.on && p.videoClockBar;
        this.tells = this.on && p.videoClockEnds;
        this.away = this.bar && !bar;
        toggleClass(this.player, 'by-player--clock-bar', this.bar);
        standsBy(this.corner, this.away);
        setClass(this.ends, NO_END);
        toggleClass(this.corner, PILL, false);
        if (this.tells && !this.end) {
            // (where the time stands among the words is each language's)
            var words = tr('ends {1}', '|').split('|');
            this.ends.appendChild(icon('ends', 'by-video-sign'));
            this.ends.appendChild(h('span', 'by-video-word', words[0]));
            this.end = new Clock(this.ends.appendChild(h('span', 'by-video-end')) as HTMLElement, 'by-video-end');
            this.ends.appendChild(h('span', 'by-video-word', words[1]));
        }
        this.drawKept();
        toggleClass(this.player, 'by-player--clock-left', corner === 'left');
        toggleClass(this.player, 'by-player--clock-right', corner === 'right');
        toggleClass(this.player, 'by-player--clock-two', this.tells);
    }

    /** The controls showed (bar) or hid: a clock shown only with them comes or goes with them, put away as they are (a
     * transform, kept drawn: nothing laid out anew) */
    with(bar: boolean): void {
        if (this.bar && bar === this.away) {
            this.away = !bar;
            standsBy(this.corner, !bar);
            this.drawKept();
        }
    }

    /** As it comes into sight: written at the minute it was last told on Android (set writes none while it is hidden or
     * away), as webOS has it already; and when the video ends */
    private drawKept(): void {
        if (this.on && !this.away) {
            if (android() && this.at >= 0) {
                this.clock.draw(this.style, Math.floor(this.at / 60), this.at % 60);
            }
            this.tell();
        }
    }
}
