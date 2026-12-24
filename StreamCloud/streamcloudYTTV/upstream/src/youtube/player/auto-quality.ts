// Quality on Auto following the connection while a video plays: two stalls within STALLS_MS, or downloads slower than
// the playing format needs while the buffer runs low, step one quality down; CALM_MS without a stall and downloads fast
// enough for the next quality up with room to spare step one up again (the player keeps to Auto's ceiling, 4K). A
// quality the viewer chose, Highest available too, is never changed (the player does not ask then).

import { medianSpeed, SPEED_BYTES } from './engine.js';

var STALLS_MS = 60000;
var STALLS = 2;
/** After a stall or a step, this long (ms) before a step up (and before another step down for slow downloads) */
var CALM_MS = 10000;
/** The recent video downloads read for the speed (their median), those of at least SPEED_BYTES (engine.ts) */
var SPEEDS = 3;
/** Slow: downloads under this share of the playing format's bitrate, with under LOW_S buffered ahead */
var SLOW = 1;
var LOW_S = 10;
/** Fast enough for the next quality up: this many times its bitrate, with at least HIGH_S buffered ahead */
var UP = 1.5;
var HIGH_S = 15;
/** A live stream tells little of the line's speed: at its head the segments come as they are made, and a low quality's
 * are too small to tell one, or tell a fraction of it (720p: 4 Mbit/s on a line that gave 1440p 12; issue #51). So it
 * tries the next quality up after this long without a stall or a step, its buffer as full as it gets (ms), whatever
 * speed it was told; the next quality's own segments, larger, tell whether the line holds it. A try that came down
 * again within twice its wait doubles the wait for the next, up to BLIND_MOST_MS; a try made while the one before it
 * still stands, or a step down long after one, brings it back. Else a live stream that once stepped down for a
 * passing trouble stayed down for good */
var BLIND_MS = 60000;
var BLIND_MOST_MS = 600000;

export class AutoQuality {
    private stalls: number[] = [];
    private speeds: number[] = [];
    /** The last stall or step (0: none yet) */
    private calmFrom = 0;
    /** How long a live stream waits for its next try up (BLIND_MS), whether the step now due is such a
     * try, and when the last one was made (0: none since a step down) */
    private blindWait = BLIND_MS;
    private blindDue = false;
    private blindAt = 0;

    /** A stall at now (the buffer ran dry while playing) */
    stalled(now: number): void {
        this.stalls.push(now);
        this.calmFrom = now;
    }

    /** A video download done: bytes in ms */
    loaded(bytes: number, ms: number): void {
        if (ms > 0 && bytes >= SPEED_BYTES) {
            this.speeds.push(bytes * 8000 / ms);
            if (this.speeds.length > SPEEDS) {
                this.speeds.shift();
            }
        }
    }

    /** The step to take at now: -1 down, 1 up, 0 none. ahead: s buffered ahead of the playhead; bitrate: the playing
     * format's; up: the next quality up's (0: none); most: the most the engine loads ahead (s; none: as much as
     * wanted), which a buffer as full as it gets reaches less a second, and a low one does not half of; blind: a live
     * stream, whose speeds tell too little (BLIND_MS) */
    step(now: number, ahead: number, bitrate: number, up: number, most?: number, blind?: boolean): number {
        var low = most ? Math.min(LOW_S, most / 2) : LOW_S;
        var high = most ? Math.min(HIGH_S, most - 1) : HIGH_S;
        var from = now - STALLS_MS;
        this.stalls = this.stalls.filter(function (t) { return t > from; });
        var calm = now - this.calmFrom >= CALM_MS;
        var speed = this.speed();
        this.blindDue = false;
        if (this.stalls.length >= STALLS || calm && speed > 0 && speed < bitrate * SLOW && ahead < low) {
            return -1;
        }
        if (!calm || up <= 0 || ahead < high) {
            return 0;
        }
        if (speed >= up * UP) {
            return 1;
        }
        this.blindDue = !!blind && now - this.calmFrom >= this.blindWait;
        return this.blindDue ? 1 : 0;
    }

    /** A step was taken at now (down: to a lower quality): the stalls and speeds before it no longer count. A try up
     * without a speed that came down again within twice its wait has the next one wait twice as long */
    stepped(now: number, down?: boolean): void {
        if (this.blindDue) {
            // (the try before it still stands: it held)
            if (this.blindAt) {
                this.blindWait = BLIND_MS;
            }
            this.blindAt = now;
        } else {
            // (a step down soon after a try: the try's; a step up by a speed told: none of the try's any more)
            if (down) {
                this.blindWait = this.blindAt && now - this.blindAt < 2 * this.blindWait ? Math.min(BLIND_MOST_MS, this.blindWait * 2) : BLIND_MS;
            }
            this.blindAt = 0;
        }
        this.blindDue = false;
        this.stalls = [];
        this.speeds = [];
        this.calmFrom = now;
    }

    /** A new video or a jump: nothing before counts, and no step for CALM_MS */
    reset(now: number): void {
        this.stalls = [];
        this.speeds = [];
        this.calmFrom = now;
        this.blindDue = false;
        this.blindWait = BLIND_MS;
        this.blindAt = 0;
    }

    /** The median of the recent downloads' speeds (bit/s; 0: none yet) */
    private speed(): number {
        return medianSpeed(this.speeds);
    }
}
