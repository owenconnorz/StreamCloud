// The segments of a live track its TV's buffer took and does not hold (issue #50, a webOS 1.4 TV: after a jump back its
// buffer lost the second one; nothing it held lay ahead of the playhead then, and the picture's segments were fetched one
// after another without end, the picture still). What each track was given is remembered (LiveTrack.lost), and looked
// through only as its next segment is due (live-engine.ts pump).

import { bufferedEnd } from './engine.js';
import { LiveTrack } from './live-engine.js';
import { note } from './play-log.js';

/** How often a segment is asked again at the most */
var TRIES = 3;

export class Lost {
    /** The segments given since the last jump or switch, from where the picture is on: its number, its start (s, on the
     * playhead's scale) and how often it was asked again */
    private given: { sq: number; at: number; again: number }[] = [];
    /** The segment the track goes on with once the one asked again is in (0: none is asked again) */
    next = 0;
    /** Where the hole in what was given lies that nothing more comes for (s; -1: none): the picture goes on past it,
     * however long, as it stands there */
    hole = -1;

    /** The segment that was the track's first waiting, starting at `at`, was given to the buffer. from: where the
     * picture is, or where a jump on its way lands (the playhead stands where it was until then) */
    gave(t: LiveTrack, at: number, from: number): void {
        if (this.next) {
            t.sq = this.next;
            this.next = 0;
            return;
        }
        this.given.push({ sq: t.sq - t.waiting.length - 1, at: at, again: 0 });
        while (this.given.length > 1 && this.given[1].at <= from) {
            this.given.shift();
        }
    }

    /** Whether the track asks for its next segment now: the first one lost and not asked TRIES times yet comes in its
     * place, the track going on after it where it was. Not with a hole left and `ahead` seconds given past `from` (as
     * gave has it). segment: how long one lasts (s); whole: none comes after the newest given (a stream that is over),
     * which is else looked at only once the next one is given */
    due(t: LiveTrack, from: number, segment: number, ahead: number, whole: boolean): boolean {
        var given = this.given;
        var last = given[given.length - 1];
        if (!last || !t.sb || t.sb.updating) {
            return !this.next;
        }
        // (one asked again that failed: on from where the track was, or that one once more below; its failures are none
        // of the next one's)
        if (this.next) {
            t.sq = this.next;
            t.failures = this.next = 0;
        }
        var b = t.sb.buffered;
        var end = bufferedEnd(b, from, segment / 4);
        this.hole = -1;
        if (!(last.at > end + segment / 4) && !(whole && end <= last.at + 0.05)) {
            return true;
        }
        for (var i = 0; i < given.length - (whole ? 0 : 1); i++) {
            var g = given[i];
            // (by its middle, its end being the next one's start: a gap in the stream's own times, or a segment cut short
            // at an ad break, is none lost, and the sound's lie some hundredths off the picture's; the newest, which may
            // be short: 0.1 s in)
            var middle = g.at + Math.min(segment, g === last ? 0.2 : given[i + 1].at - g.at) / 2;
            if (g.again < TRIES && middle > from && !(bufferedEnd(b, middle, 0) > middle)) {
                g.again++;
                note('live', g.sq + ' not in the buffer it was given to: asked again');
                this.next = t.sq;
                t.sq = g.sq;
                return true;
            }
        }
        this.hole = end;
        return last.at + segment - from < ahead;
    }
}
