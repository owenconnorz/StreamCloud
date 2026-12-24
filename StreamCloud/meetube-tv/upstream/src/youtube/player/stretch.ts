// The sound's time stretch while the pace is other than normal (pace.ts, sound.ts): WSOLA, which plays the sound s
// times as fast with its pitch kept. The output is made of overlapping frames (FRAME_S long, half a frame apart, a
// Hann window each, which sum to one), each taken from the input near where the pace puts it (s times as far along),
// within SEEK_S either side at the place whose start looks most like how the frame before goes on: so the waves
// join without a click and voices keep their pitch.
//
// It runs in a worker of its own (sound.ts starts it from this code's text: stretchKit and stretchWorker are whole in
// themselves, nothing from outside), as its work would take the page's thread: a plain search there (every second
// offset, every 4th sample) cost the 2017 TV ~190 ms per second of output. This one searches coarse to fine on the
// first channel: every COARSE-th offset with every COARSE_STEP-th sample, then each offset within FINE of the best with
// every FINE_STEP-th sample, normalised by the candidate's energy (loud parts not favoured). Measured on the TV's
// worker with a mono mix and a search of every 8th offset by every 16th sample: 48-61 ms per second of output (2-2.5 ms
// in node on a PC); the mix, a pass over all the input (4 s of it a second at 4x), was half the cost at high speeds,
// and the coarser search a quarter of the rest: in node 1.0-1.2 ms now (tests/youtube-pace.test.mjs prints it).

/** The stretch's parts (one object of functions: its text is the worker's) */
export interface StretchKit {
    /** A run of sound at rate (Hz) in channels, played s times as fast; each run begins with a frame of its own */
    make(rate: number, s: number, channels: number): Stretch;
    /** Takes input (one array per channel, the run's next samples); returns the output finished so far */
    push(run: Stretch, input: Float32Array[]): Float32Array[];
}

/** A run's state (stretchKit's alone) */
export interface Stretch {
    s: number;
    n: number;
    hop: number;
    seek: number;
    window: Float32Array;
    ins: Float32Array[];
    /** Samples held in ins (from the run's sample `base` on) */
    held: number;
    base: number;
    /** Frames made, and where the last was taken from (run's samples) */
    frames: number;
    from: number;
    outs: Float32Array[];
    /** Output samples given so far */
    made: number;
}

/** The stretch (whole in itself: its text starts the worker) */
export function stretchKit(): StretchKit {
    var FRAME_S = 0.03;
    var SEEK_S = 0.01;
    var COARSE = 12;
    var COARSE_STEP = 24;
    var FINE = 6;
    var FINE_STEP = 6;

    function make(rate: number, s: number, channels: number): Stretch {
        var n = 2 * Math.round(rate * FRAME_S / 2);
        var w = new Float32Array(n);
        for (var i = 0; i < n; i++) {
            w[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n);
        }
        var ins: Float32Array[] = [];
        var outs: Float32Array[] = [];
        for (var c = 0; c < channels; c++) {
            ins.push(new Float32Array(4 * n));
            outs.push(new Float32Array(n));
        }
        return { s: s, n: n, hop: n / 2, seek: Math.round(rate * SEEK_S), window: w, ins: ins, held: 0, base: 0, frames: 0,
            from: 0, outs: outs, made: 0 };
    }

    /** Room for more samples in the input buffers, dropping what no frame needs any more */
    function room(r: Stretch, more: number): void {
        // (the next frame searches from its place less the seek, and compares with how the last one goes on)
        var drop = Math.max(0, Math.min(Math.round(r.frames * r.hop * r.s) - r.seek, r.from + r.hop) - r.base);
        drop = Math.min(drop, r.held);
        var c;
        if (drop > 0) {
            for (c = 0; c < r.ins.length; c++) {
                r.ins[c].set(r.ins[c].subarray(drop, r.held));
            }
            r.held -= drop;
            r.base += drop;
        }
        if (r.held + more > r.ins[0].length) {
            var size = 2 * (r.held + more);
            for (c = 0; c < r.ins.length; c++) {
                var bigger = new Float32Array(size);
                bigger.set(r.ins[c].subarray(0, r.held));
                r.ins[c] = bigger;
            }
        }
    }

    /** Where in the held input the frame best taken near at goes on from the template at like (both held indexes) */
    function best(r: Stretch, at: number, like: number): number {
        // (the first channel: the joins the search finds there are the other's too, and mixing them was a pass over
        // all the input)
        var m = r.ins[0];
        var len = r.hop;
        var lo = Math.max(0, at - r.seek);
        var hi = Math.min(r.held - r.n, at + r.seek);
        var top = -Infinity;
        var pick = Math.max(lo, Math.min(hi, at));
        var step = COARSE_STEP;
        // Coarse, then fine around the coarse best
        for (var round = 0; round < 2; round++) {
            var from = round ? Math.max(lo, pick - FINE) : lo;
            var to = round ? Math.min(hi, pick + FINE) : hi;
            var by = round ? 1 : COARSE;
            for (var d = from; d <= to; d += by) {
                var xy = 0;
                var yy = 1e-9;
                for (var i = 0; i < len; i += step) {
                    var y = m[d + i];
                    xy += m[like + i] * y;
                    yy += y * y;
                }
                var score = xy / Math.sqrt(yy);
                if (score > top) {
                    top = score;
                    pick = d;
                }
            }
            step = FINE_STEP;
            top = -Infinity;
        }
        return pick;
    }

    /** Frames made while the input holds them, into one array per channel: their finished part (the last frame's
     * second half kept for the next, r.outs) */
    function frames(r: Stretch): Float32Array[] {
        var n = r.n;
        var hop = r.hop;
        var channels = r.ins.length;
        // How many frames the input holds: each wants its search's room past its place (how the last one goes on lies
        // within it)
        var count = 0;
        while (Math.round((r.frames + count) * hop * r.s) - r.base + r.seek + n <= r.held) {
            count++;
        }
        // (the arrays given away: one per channel per call, the only ones made; the frames add into r.outs)
        var done: Float32Array[] = [];
        var c;
        for (c = 0; c < channels; c++) {
            done.push(new Float32Array(count * hop));
        }
        var w = r.window;
        for (var k = 0; k < count; k++) {
            var at = Math.round(r.frames * hop * r.s) - r.base;
            var like = r.from + hop - r.base;
            var src = r.frames && at + r.seek + n <= r.held && like + hop <= r.held ? best(r, at, like) : Math.max(0, Math.min(at, r.held - 1));
            var upto = Math.min(n, r.held - src);
            for (c = 0; c < channels; c++) {
                var x = r.ins[c];
                var o = r.outs[c];
                for (var i = 0; i < upto; i++) {
                    o[i] += w[i] * x[src + i];
                }
                done[c].set(o.subarray(0, hop), k * hop);
                // (loops: Chrome 38's typed arrays have no fill)
                o.set(o.subarray(hop));
                for (i = hop; i < n; i++) {
                    o[i] = 0;
                }
            }
            r.from = src + r.base;
            r.frames++;
        }
        r.made += done[0].length;
        return done;
    }

    function push(r: Stretch, input: Float32Array[]): Float32Array[] {
        var more = input[0].length;
        room(r, more);
        var c;
        for (c = 0; c < r.ins.length; c++) {
            r.ins[c].set(input[Math.min(c, input.length - 1)], r.held);
        }
        r.held += more;
        return frames(r);
    }

    return { make: make, push: push };
}

/** The worker's own part (whole in itself; kit: stretchKit's, made in the worker). A message { run, rate, s, input,
 * length } stretches the run's next length samples of input (one array per channel; a new run number starts a
 * run afresh), a second of input at a time: each second's output is answered as it is
 * made, { run, at, output, ms } (where in the run's output it begins, in samples; its arrays handed over, not
 * copied), so the first sound after a jump comes after a second's work, not a whole segment's. Then the input's
 * arrays go back, { spent }, for the next input to be read into (none made per segment on the page's side). */
export function stretchWorker(kit: StretchKit, scope: { onmessage: ((e: MessageEvent) => void) | null; postMessage: (m: unknown, transfer?: unknown[]) => void }): void {
    var run = -1;
    var state: Stretch | null = null;
    var give = function (out: Float32Array[], at: number, t0: number): void {
        if (out.length && out[0].length) {
            scope.postMessage({ run: run, at: at, output: out, ms: Date.now() - t0 }, out.map(function (o) { return o.buffer; }));
        }
    };
    scope.onmessage = function (e: MessageEvent): void {
        var m = e.data;
        var input: Float32Array[] = m.input;
        if (m.run !== run || !state) {
            run = m.run;
            state = kit.make(m.rate, m.s, input.length);
        }
        var step = Math.round(m.rate);
        for (var from = 0; from < m.length; from += step) {
            var t0 = Date.now();
            var at = state.made;
            var to = Math.min(m.length, from + step);
            give(kit.push(state, input.map(function (x) { return x.subarray(from, to); })), at, t0);
        }
        scope.postMessage({ spent: input }, input.map(function (x) { return x.buffer; }));
    };
}

/** The worker's script: the kit and the worker's part, from their own text */
export function stretchScript(): string {
    return 'var kit=(' + stretchKit.toString() + ')();(' + stretchWorker.toString() + ')(kit,self);';
}
