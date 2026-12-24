// The video's clock as the paced sound sets itself by it (sound.ts). webOS 3.9's video.currentTime moves only every
// ~200 ms (160-250), its values off a straight line through them by -53 to +79 ms (sd 24; read every 40 ms on the 2017
// TV, 2026-11-27): one reading cannot be held against the AudioContext's clock. So the moments the value changes are
// kept (a change happened between the reading before it and this one: the midpoint of the two is its time), those of
// the last SPAN_S, and the line through them is the video's clock: the media time at a moment is that moment plus their
// offset, the mean of those near their median (a stray one does not pull it). Only a change between readings less than
// SHORT_S apart is kept: in a longer gap two changes may lie, the value the later one's, the midpoint before it. The
// moments are the page's fine clock's (performance.now, sound.ts), not the AudioContext's time, which the page reads in
// steps of 42.7 or 85.3 ms on the TV (2048 frames at 48 kHz, often two at once); ContextTime takes one to the other.
// Its slope is taken as 1: the element plays its media at 1x (the pace is in the media's timeline, pace.ts), and a
// slope fitted over a few seconds of points this noisy would add more error at the line's end than it takes out.
// Readings come at random moments 50-150 ms apart (READ_MS: not at the time updates, whose beat with the
// changes stood the fit off), none per frame. After a start (a play, a jump, a speed picked) the TV's element runs its
// time ahead of the picture (~0.25 s at 1.25x to ~0.32 at 2x, changing every 40 ms, then falling in a step or two)
// until ~0.3 s after its playing event, then steps on the picture's line: what it says in its first WARM_S is not
// taken. Readings start at that event (sound.ts anchor).

/** Change points kept (s), how many make a fit, and the longest gap between readings a change is taken from (s: the
 * TV's element changes its time every 160 ms at least). On the TV's own readings (2026-11-27, 1.5x) 95 % of the fits
 * over 5 s within ~20 ms of its clock, over 10 s ~15 (its clock against the context's 30-70 ppm apart: under 1 ms in a
 * span); a fit after a start has fewer points, until it has 10 s */
var SPAN_S = 10;
var MIN_POINTS = 3;
var SHORT_S = 0.15;
/** A start's readings not taken (s from its first). On the TV (2026-11-27, 46 starts: speeds picked at 1.25-2x and
 * jumps), the last change point ahead of the line came at most 0.29 s after the playing event, the first on it 0.36-0.59
 * s after; in a model of the clock read from those starts, the first fit came 1.10 s after the playing event with 0.45
 * (1.41 with 0.8, as it was), as near the line */
var WARM_S = 0.45;
/** Points this far from the median (s, or 5 times their own scatter where more: on a clock noisier than this TV's,
 * whose spread is lopsided, nearer cut one side of it) are left out of the mean, once there are KNOWN_POINTS (the
 * scatter of fewer tells little: a stray among 3 or 5 widens it to take itself in, a band of its own cuts a noisy
 * clock's; a start's strays are its first WARM_S's, not taken) */
var NEAR_S = 0.15;
var KNOWN_POINTS = 10;
/** A change point this far off the line (s, or 3 times the points' own scatter where more: a clock noisier than this
 * TV's) moved the clock if the next is as far and with it: the points before go. Before the line has KNOWN_POINTS, a
 * point LEAP_S off (a jump with no seek: a pipeline handed on) */
var JUMP_S = 0.15;
var LEAP_S = 0.5;
/** ContextTime's readings kept (s): ~20 at the sound's 10 a second, one of them as a rule within ~10 ms after a step of
 * the context's time; a step back of its clock (the audio thread late) followed within this. A time that has not
 * changed for STOOD_S (two of the context's steps are 0.17 s) stands (sound.ts WAKE); when it goes on more than FELL_S
 * behind the readings kept (a time that stopped is behind by as long as it stood, at least STOOD_S less a step or two
 * of 43 ms; one a step late, the audio thread busy, catches up) they go */
var LEAD_SPAN_S = 2;
var STOOD_S = 0.2;
var FELL_S = 0.1;

/** The video's clock is read at random moments this far apart (ms: at least, and spread; ~10 a second while it is
 * read: the paced sound, sound.ts, and EvenTime), not at the time updates: those come every 250 ms to the ms and the
 * element's time changes every 200, so where a change lies between two readings repeats every second and drifts as the
 * two timers slide. On the TV (2026-11-27, 1.5x, 75 s) the fit by time updates alone read the video 21-26 ms on, -5 to
 * +54 by the 3 s, the sound that much early (at times seen at the mouth); in a model of its clock by random moments,
 * -2 to +2 ms, 95 % within 7-14 */
export var READ_MS = 50;
export var READ_SPREAD_MS = 100;
/** A video's time read evenly at normal speed (EvenTime). An element's time unchanged for EVEN_STOOD_S stands (s: the
 * TV's changes every 0.16-0.28 s): its fit goes; unchanged for EVEN_IDLE_S (a stall, an end the element does not
 * tell) it is not read any more until it is run again */
var EVEN_STOOD_S = 0.6;
var EVEN_IDLE_S = 2;
/** A fit this far from the element's own time is not taken (s: the TV's own lies up to ~0.3 s behind its fit) */
var EVEN_FAR_S = 0.5;
/** The element's time moves in steps (so a fit through them tells more than a reading) where at least one reading in
 * this many found it as the one before did: on the TV about every second one does. Where none does, it moves on by
 * itself (Android's web view, a newer engine), is right as read, and a fit through the midpoints between its readings
 * would run ahead of it by half the time between two: known after twice as many readings, it is not read any more */
var EVEN_STEPS = 16;

/** The page's fine clock (s): a video's clock is read against it, not the AudioContext's time */
export function fine(): number {
    return performance.now() / 1000;
}

function ascending(a: number, b: number): number {
    return a - b;
}

export class MediaClock {
    private at: number[] = [];
    private value: number[] = [];
    /** The last reading's value (NaN: none since the reset), its fine clock's time, the first reading's since then */
    private last = NaN;
    private lastAt = 0;
    private firstAt = NaN;
    /** A change point held off the line (add; heldAt 0: none) */
    private heldAt = 0;
    private heldValue = 0;
    /** The points' offset (NaN: none) and how far one lies off it before it is a jump, as of the points now; and the
     * arrays they are worked out in (kept: nothing made at each) */
    private centre = NaN;
    private far = JUMP_S;
    private sorted: number[] = [];
    private apart: number[] = [];

    /** A reading: the element's media time at the fine clock's time now (s) */
    see(media: number, now: number): void {
        if (this.firstAt !== this.firstAt) {
            this.firstAt = now;
        }
        if (media !== this.last) {
            // (a forward step after a reading less than SHORT_S before: its moment lies between the two; the first
            // after a reset has no reading before it)
            if (this.last === this.last && media > this.last && now > this.lastAt && now - this.lastAt < SHORT_S &&
                now - this.firstAt >= WARM_S) {
                this.add((this.lastAt + now) / 2, media);
            }
            this.last = media;
        }
        this.lastAt = now;
        var gone = false;
        while (this.at.length && this.at[0] < now - SPAN_S) {
            this.at.shift();
            this.value.shift();
            gone = true;
        }
        if (gone) {
            this.refit();
        }
    }

    /** A change point, unless it lies far off the line of those kept: then held, and if the next lies as far off and
     * with it, the clock moved (the points before go, those two kept); if it lies on the line, dropped */
    private add(at: number, value: number): void {
        if (this.at.length >= 2) {
            var off = value - at;
            var far = this.at.length >= KNOWN_POINTS ? this.far : LEAP_S;
            if (Math.abs(off - this.centre) >= far) {
                if (this.heldAt > 0 && Math.abs(off - (this.heldValue - this.heldAt)) < far) {
                    this.at = [this.heldAt, at];
                    this.value = [this.heldValue, value];
                    this.heldAt = 0;
                    this.refit();
                } else {
                    this.heldAt = at;
                    this.heldValue = value;
                }
                return;
            }
        }
        this.heldAt = 0;
        this.at.push(at);
        this.value.push(value);
        this.refit();
    }

    /** The points' offset: their median, then the mean of those near it; their scatter (1.48 times the median distance
     * from it: the sd of a normal spread) for how far is a jump */
    private refit(): void {
        var n = this.at.length;
        var sorted = this.sorted;
        var apart = this.apart;
        sorted.length = n;
        apart.length = n;
        if (!n) {
            this.centre = NaN;
            this.far = JUMP_S;
            return;
        }
        for (var i = 0; i < n; i++) {
            sorted[i] = this.value[i] - this.at[i];
        }
        sorted.sort(ascending);
        var median = n % 2 ? sorted[(n - 1) / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2;
        for (var j = 0; j < n; j++) {
            apart[j] = Math.abs(sorted[j] - median);
        }
        apart.sort(ascending);
        var known = n >= KNOWN_POINTS;
        var scatter = known ? 1.48 * apart[(n - 1) >> 1] : 0;
        var near = known ? Math.max(NEAR_S, 5 * scatter) : Infinity;
        var sum = 0;
        var count = 0;
        for (var k = 0; k < n; k++) {
            if (Math.abs(sorted[k] - median) <= near) {
                sum += sorted[k];
                count++;
            }
        }
        this.centre = sum / count;
        this.far = Math.max(JUMP_S, 3 * scatter);
    }

    /** The clock jumped or stopped (a seek, a stall, a pause): its points go */
    reset(): void {
        this.at.length = 0;
        this.value.length = 0;
        this.last = NaN;
        this.firstAt = NaN;
        this.heldAt = 0;
        this.refit();
    }

    /** Change points the fit has now */
    points(): number {
        return this.at.length;
    }

    /** The media time less the fine clock's (s), by the fit; NaN: fewer than MIN_POINTS yet */
    offset(): number {
        return this.at.length >= MIN_POINTS ? this.centre : NaN;
    }
}

/** The AudioContext's time against the page's fine clock: the context's time as the page reads it stands between the
 * audio thread's steps (42.7 or 85.3 ms on the TV), so it is the most it has been ahead of the fine clock in the last
 * LEAD_SPAN_S, read just after a step; since its time last went on behind them, if it did (STOOD_S, FELL_S) */
export class ContextTime {
    private at: number[] = [];
    private ahead: number[] = [];
    private most = NaN;
    /** The last time read, the fine clock's time it was first read at, and whether it stands */
    private time = NaN;
    private since = 0;
    private stands = false;

    /** A reading of the context's time, then the fine clock's (in that order: a wait between them reads the context
     * behind, never ahead) */
    see(context: number, fine: number): void {
        if (context !== this.time) {
            if (this.stands && context - fine < this.most - FELL_S) {
                this.at.length = 0;
                this.ahead.length = 0;
            }
            this.time = context;
            this.since = fine;
            this.stands = false;
        } else if (fine - this.since > STOOD_S) {
            this.stands = true;
        }
        this.at.push(fine);
        this.ahead.push(context - fine);
        while (this.at[0] < fine - LEAD_SPAN_S) {
            this.at.shift();
            this.ahead.shift();
        }
        var most = this.ahead[0];
        for (var i = 1; i < this.ahead.length; i++) {
            if (this.ahead[i] > most) {
                most = this.ahead[i];
            }
        }
        this.most = most;
    }

    /** The context's time less the fine clock's (s; NaN: no reading yet) */
    lead(): number {
        return this.most;
    }

    /** Whether its time stands (unchanged for STOOD_S as last read) */
    stood(): boolean {
        return this.stands;
    }
}

/** A video's time at normal speed, read evenly: for what is shown at a time of its own and not at the element's next
 * time update (subtitles, own-player.ts armSubtitle). On the TV the element's time steps every
 * ~0.2 s and lies up to ~0.3 s behind (2026-12-15: a sentence set by it showed 0.2-0.23 s after its first word, at the
 * median); a MediaClock read while on gives the time between the steps. While the video is paced the sound's clock
 * does (sound.ts shownTime), and this one is off */
export class EvenTime {
    private clock = new MediaClock();
    private on = false;
    private timer = 0;
    private readNext: () => void;
    /** Readings since the reset, and those that found the time as the one before did */
    private readings = 0;
    private same = 0;
    /** The last reading (NaN: none), and the fine clock's time of the last that differed from the one before */
    private last = NaN;
    private changedAt = 0;
    /** The element's time moves on by itself (EVEN_STEPS), found once: never read again */
    private smooth = false;

    /** read: the element's time now (s); wanted: whether it is still read by (asked before each reading: one that
     * nobody turned off ends by itself) */
    constructor(private read: () => number, private wanted: () => boolean) {
        var self = this;
        this.readNext = function (): void {
            self.timer = 0;
            if (self.on && self.wanted() && self.see()) {
                self.wait();
            } else {
                self.run(false);
            }
        };
    }

    /** Reads on while on (the video plays at normal speed, and something is shown by its time); off, its fit goes */
    run(on: boolean): void {
        on = on && !this.smooth;
        if (on === this.on) {
            return;
        }
        this.on = on;
        if (on) {
            this.see();
            this.wait();
        } else {
            clearTimeout(this.timer);
            this.timer = 0;
            this.reset();
        }
    }

    /** The video's clock jumped or stopped (a seek, a stall, a pause): its fit starts afresh */
    reset(): void {
        this.clock.reset();
        this.readings = 0;
        this.same = 0;
        this.last = NaN;
    }

    /** The video's time now (s). NaN: not reading, no fit yet (about a second after a start), the element's time
     * stands (see) or lies far from the fit, or it moves on by itself (EVEN_STEPS): then the element's own is the one.
     * That it stands is known from the readings alone, not from how long ago the last one was: a page held up while
     * the video played on (the TV's own collections, 0.3-0.4 s) still has its fit after */
    time(): number {
        var fit = this.clock.offset();
        if (!this.on || fit !== fit || this.same * EVEN_STEPS < this.readings) {
            return NaN;
        }
        var t = fine() + fit;
        return Math.abs(t - this.read()) < EVEN_FAR_S ? t : NaN;
    }

    /** A reading. false: the last one (the element's time stands for long, or moves on by itself) */
    private see(): boolean {
        var now = fine();
        var media = this.read();
        this.readings++;
        if (media === this.last) {
            this.same++;
            var stood = now - this.changedAt;
            if (stood > EVEN_IDLE_S) {
                return false;
            }
            if (stood > EVEN_STOOD_S) {
                // The video stands (a stall no event told of): its fit goes, and what is counted with it; since when
                // it stands is kept, so that looks at the time meanwhile do not put the reading's end off
                this.reset();
                this.last = media;
                return true;
            }
        } else {
            this.last = media;
            this.changedAt = now;
        }
        if (this.readings >= 2 * EVEN_STEPS && this.same * EVEN_STEPS < this.readings) {
            this.smooth = true;
            return false;
        }
        this.clock.see(media, now);
        return true;
    }

    private wait(): void {
        this.timer = setTimeout(this.readNext, READ_MS + Math.random() * READ_SPREAD_MS) as unknown as number;
    }
}
