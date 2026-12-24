// The media containers the engines read: an MP4's segment index (sidx) and
// boxes, a WebM's cues and start (EBML), and a live segment's start time.
// Pure functions of the bytes (tested in tests/youtube-streams and -live).

/** A segment: its times (s) and its bytes (inclusive) */
export interface Segment {
    start: number;
    end: number;
    from: number;
    to: number;
}

/** The segments of an MP4 file, from its first bytes (up to the end of its sidx box); [] without one */
export function parseSidx(data: ArrayBuffer): Segment[] {
    var view = new DataView(data);
    var box = findBox(view, 0, data.byteLength, 'sidx');
    return box ? sidxSegments(view, box.at, box.size) : [];
}

/** The MP4 box of this type among the boxes from from to to: its offset and size (null: none) */
function findBox(view: DataView, from: number, to: number, type: string): { at: number; size: number } | null {
    var at = from;
    while (at + 8 <= to) {
        var size = view.getUint32(at);
        if (size === 1 && at + 16 <= to) {
            size = u64(view, at + 8);
        }
        if (size < 8) {
            return null;
        }
        if (boxType(view, at) === type) {
            return { at: at, size: size };
        }
        at += size;
    }
    return null;
}

function u64(view: DataView, at: number): number {
    return view.getUint32(at) * 4294967296 + view.getUint32(at + 4);
}

function sidxSegments(view: DataView, box: number, size: number): Segment[] {
    var p = box + 8;
    var version = view.getUint8(p);
    p += 8;
    var timescale = view.getUint32(p);
    p += 4;
    var time = version ? u64(view, p) : view.getUint32(p);
    var first = version ? u64(view, p + 8) : view.getUint32(p + 4);
    p += version ? 16 : 8;
    var count = view.getUint16(p + 2);
    p += 4;
    // Offsets count from the first byte after the box
    var offset = box + size + first;
    var segments: Segment[] = [];
    for (var i = 0; i < count && p + 12 <= view.byteLength; i++, p += 12) {
        var bytes = view.getUint32(p) & 0x7fffffff;
        var duration = view.getUint32(p + 4);
        segments.push({ start: time / timescale, end: (time + duration) / timescale, from: offset, to: offset + bytes - 1 });
        offset += bytes;
        time += duration;
    }
    return segments;
}

/** An EBML number at at: its value and its length; an id keeps its marker bit. Null past the data. */
function vint(view: DataView, at: number, id: boolean): { value: number; length: number } | null {
    if (at >= view.byteLength) {
        return null;
    }
    var first = view.getUint8(at);
    var length = 1;
    var mask = 0x80;
    while (length <= 8 && !(first & mask)) {
        length++;
        mask >>= 1;
    }
    if (length > 8 || at + length > view.byteLength) {
        return null;
    }
    var value = id ? first : first & (mask - 1);
    var all = value === mask - 1;
    for (var i = 1; i < length; i++) {
        var b = view.getUint8(at + i);
        all = all && b === 0xff;
        value = value * 256 + b;
    }
    // All ones: unknown size (a Segment written while streaming)
    return { value: !id && all ? Infinity : value, length: length };
}

function uint(view: DataView, at: number, size: number): number {
    var value = 0;
    for (var i = 0; i < size; i++) {
        value = value * 256 + view.getUint8(at + i);
    }
    return value;
}

/** A WebM file's start (s): its first Cluster's Timecode by the TimecodeScale of its Info (a live segment, which
 * carries its own header); NaN if not found */
function webmTimecode(view: DataView): number {
    var SEGMENT = 0x18538067, INFO = 0x1549A966, SCALE = 0x2AD7B1, CLUSTER = 0x1F43B675, TIMECODE = 0xE7;
    var scale = 1000000;
    var at = 0;
    while (at < view.byteLength) {
        var id = vint(view, at, true);
        var size = id ? vint(view, at + id.length, false) : null;
        if (!id || !size) {
            return NaN;
        }
        var start = at + id.length + size.length;
        // Into these: their children follow
        if (id.value === SEGMENT || id.value === INFO || id.value === CLUSTER) {
            at = start;
            continue;
        }
        if (id.value === SCALE) {
            scale = uint(view, start, size.value);
        } else if (id.value === TIMECODE) {
            return uint(view, start, size.value) * scale / 1e9;
        }
        if (size.value === Infinity) {
            return NaN;
        }
        at = start + size.value;
    }
    return NaN;
}

/** The segments (clusters, from the Cues) of a WebM file, from its first bytes up to the end of the Cues;
 * length: the file size (end of the last cluster), duration (s): end time of the last one */
export function parseCues(data: ArrayBuffer, length: number, duration: number): Segment[] {
    var view = new DataView(data);
    var SEGMENT = 0x18538067, INFO = 0x1549A966, SCALE = 0x2AD7B1, CUES = 0x1C53BB6B, POINT = 0xBB, TIME = 0xB3,
        POSITIONS = 0xB7, CLUSTER = 0xF1;
    var scale = 1000000;
    var segmentStart = -1;
    var cues: { time: number; pos: number }[] = [];
    var at = 0;
    var end = data.byteLength;
    while (at < end) {
        var id = vint(view, at, true);
        var size = id ? vint(view, at + id.length, false) : null;
        if (!id || !size) {
            break;
        }
        var start = at + id.length + size.length;
        if (id.value === SEGMENT) {
            // Descend into the Segment: its children follow
            segmentStart = start;
            at = start;
            continue;
        }
        if (id.value === INFO || id.value === CUES || id.value === POINT || id.value === POSITIONS) {
            // Descend into these too; their children are read in turn
            if (id.value === POINT) {
                cues.push({ time: 0, pos: -1 });
            }
            at = start;
            continue;
        }
        if (start + size.value > end && id.value !== CLUSTER) {
            break;
        }
        if (id.value === SCALE) {
            scale = uint(view, start, size.value);
        } else if (id.value === TIME && cues.length) {
            cues[cues.length - 1].time = uint(view, start, size.value);
        } else if (id.value === CLUSTER && cues.length && cues[cues.length - 1].pos < 0) {
            cues[cues.length - 1].pos = uint(view, start, size.value);
        }
        at = start + size.value;
    }
    var segments: Segment[] = [];
    if (segmentStart < 0) {
        return segments;
    }
    for (var i = 0; i < cues.length; i++) {
        var next = cues[i + 1];
        segments.push({
            start: cues[i].time * scale / 1e9,
            // (the last one's no earlier than its start, whatever length is told, none: the ends stay in order,
            // which dash.ts segmentAt finds by)
            end: next ? next.time * scale / 1e9 : Math.max(duration, cues[i].time * scale / 1e9),
            from: segmentStart + cues[i].pos,
            to: (next ? segmentStart + next.pos : length) - 1
        });
    }
    return segments;
}

/** A segment's start (s): a WebM's (webmTimecode), an MP4's fragment decode time (moof > traf > tfdt) by its track's
 * timescale (moov > trak > mdia > mdhd); NaN if not found */
export function segmentStart(data: ArrayBuffer): number {
    var view = new DataView(data);
    if (data.byteLength >= 4 && view.getUint32(0) === 0x1A45DFA3) {
        return webmTimecode(view);
    }
    var scale = trackScale(new Uint8Array(data));
    var tfdt = boxPath(view, ['moof', 'traf', 'tfdt']);
    if (!scale || tfdt < 0) {
        return NaN;
    }
    // (a full box: version first)
    var time = view.getUint8(tfdt + 8) === 1 ? u64(view, tfdt + 12) : view.getUint32(tfdt + 12);
    return time / scale;
}

/** Every top-level emsg box of an MP4 segment renamed free, in place (its size and every other byte as they were):
 * how many. The parsers of webOS 1-2's browsers (WebKit of 2013-14) refuse a top-level emsg, the event box YouTube
 * puts into every live segment, and fail the whole source with element error 4 (issue #46; LG's webOS 1.2 and 2.0
 * emulators, 2026-12-21: a live segment as sent failed so, with emsg cut out or renamed free it went in); every
 * parser skips a free box. (findBox's walk: a box sized 0, to the end, ends it, as does a WebM's first word, its
 * EBML id read as a size of 440 MB) */
export function hideEvents(data: ArrayBuffer): number {
    var view = new DataView(data);
    var hidden = 0;
    for (var box = findBox(view, 0, data.byteLength, 'emsg'); box; box = findBox(view, box.at + box.size, data.byteLength, 'emsg')) {
        // ('free')
        view.setUint32(box.at + 4, 0x66726565);
        hidden++;
    }
    return hidden;
}

/** An MP4's top-level boxes as "type size, ..." (for the play log; one sized under 8 ends the list) */
export function topBoxes(data: ArrayBuffer): string {
    var view = new DataView(data);
    var boxes: string[] = [];
    for (var at = 0, size = 8; size >= 8 && at + 8 <= data.byteLength; at += size) {
        size = view.getUint32(at);
        boxes.push(boxType(view, at) + ' ' + size);
    }
    return boxes.join(', ');
}

/** Where each numbered piece of a format begins (s), from its init piece's own text, "Segment-Durations-Ms:
 * 9984(r=47),6803," (a length in ms, repeated r more times; as many as its Segment-Count says, where it says one):
 * piece n (1: the first media piece) from [n - 1] to [n], the last entry the end. Empty where the init names none, or
 * not as many as it counts */
export function pieceTimes(init: Uint8Array): number[] {
    // (the text lies among the init's bytes: read as one-byte characters, in chunks: apply takes no long argument list
    // on old engines)
    var text = '';
    for (var at = 0; at < init.length; at += 8192) {
        text += String.fromCharCode.apply(null, init.subarray(at, at + 8192) as unknown as number[]);
    }
    var named = /Segment-Durations-Ms: ?([0-9,()r=]+)/.exec(text);
    if (!named) {
        return [];
    }
    var count = /Segment-Count: ?([0-9]+)/.exec(text);
    var most = count ? +count[1] : Infinity;
    var starts = [0];
    var ms = 0;
    var parts = named[1].split(',');
    for (var i = 0; i < parts.length && starts.length <= most; i++) {
        var one = /^([0-9]+)(?:\(r=([0-9]+)\))?$/.exec(parts[i]);
        // (the list ends where what follows it is no length)
        if (!one) {
            break;
        }
        for (var times = 1 + (+one[2] || 0); times > 0 && starts.length <= most; times--) {
            ms += +one[1];
            starts.push(ms / 1000);
        }
    }
    return starts.length < 2 || count && starts.length - 1 !== most ? [] : starts;
}

/** Whether bytes begin a WebM (its EBML header) */
export function isWebm(bytes: Uint8Array): boolean {
    return bytes.length >= 4 && bytes[0] === 0x1A && bytes[1] === 0x45 && bytes[2] === 0xDF && bytes[3] === 0xA3;
}

/** Every pssh box in an MP4 init's moov, together, as a key system's 'encrypted' event gives them (player/keys.ts;
 * null: none) */
export function psshBoxes(init: Uint8Array): Uint8Array | null {
    var view = new DataView(init.buffer, init.byteOffset, init.byteLength);
    var moov = findBox(view, 0, init.byteLength, 'moov');
    if (!moov) {
        return null;
    }
    var found: Uint8Array[] = [];
    var size = 0;
    var end = Math.min(init.byteLength, moov.at + moov.size);
    for (var box = findBox(view, moov.at + 8, end, 'pssh'); box; box = findBox(view, box.at + box.size, end, 'pssh')) {
        found.push(init.subarray(box.at, box.at + box.size));
        size += box.size;
    }
    if (!found.length) {
        return null;
    }
    var all = new Uint8Array(size);
    var to = 0;
    found.forEach(function (one) {
        all.set(one, to);
        to += one.length;
    });
    return all;
}

/** A WebM init's key ids, as a key system names the keys of its blocks: each ContentEncKeyID (EBML id 0x47E2) within a
 * ContentEncryption (0x5035) just before it */
export function webmKeyIds(init: Uint8Array): Uint8Array[] {
    var view = new DataView(init.buffer, init.byteOffset, init.byteLength);
    var ids: Uint8Array[] = [];
    var encryption = -1;
    for (var at = 0; at + 3 < init.length; at++) {
        if (init[at] === 0x50 && init[at + 1] === 0x35) {
            encryption = at;
        }
        if (init[at] !== 0x47 || init[at + 1] !== 0xE2 || encryption < 0 || at - encryption > 16) {
            continue;
        }
        var size = vint(view, at + 2, false);
        var from = size ? at + 2 + size.length : 0;
        if (size && size.value > 0 && size.value <= 64 && from + size.value <= init.length) {
            ids.push(init.subarray(from, from + size.value));
            at = from + size.value - 1;
        }
    }
    return ids;
}

/** An MP4's track timescale (moov > trak > mdia > mdhd), from its init section on (0: none, as a WebM's) */
export function trackScale(bytes: Uint8Array): number {
    var view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    var mdhd = boxPath(view, ['moov', 'trak', 'mdia', 'mdhd']);
    // Full box: version, then creation and modification times before the timescale
    return mdhd < 0 ? 0 : view.getUint8(mdhd + 8) === 1 ? view.getUint32(mdhd + 28) : view.getUint32(mdhd + 20);
}

/** The offset of the box at the end of path, each one inside the one before (-1: none) */
function boxPath(view: DataView, path: string[]): number {
    var from = 0;
    var to = view.byteLength;
    var box: { at: number; size: number } | null = null;
    for (var i = 0; i < path.length; i++) {
        box = findBox(view, from, to, path[i]);
        if (!box) {
            return -1;
        }
        from = box.at + 8;
        to = Math.min(to, box.at + box.size);
    }
    return box ? box.at : -1;
}

/** One fragment's samples (oneFragment): its sequence number and track, its tfdt box and decode time, each sample's
 * duration, size, flags and time offset, where their data starts, and their total duration and size */
interface Fragment {
    seq: number;
    track: number;
    tfdt: number;
    tfdtSize: number;
    start: number;
    signed: boolean;
    offsets: boolean;
    samples: number[][];
    data: number;
    time: number;
    bytes: number;
}

/** A live MP4 segment cut into many fragments (YouTube's low-latency streams: one per frame, each sample's size and
 * flags only as its fragment's defaults), as one fragment: one trun listing each sample's duration, size, flags and time
 * offset, one mdat with their data, as the other streams come (this TV's browser fails to decode the first frame of the
 * per-frame form). Anything else (one fragment, a WebM, a layout not known here) as it is. */
export function oneFragment(data: ArrayBuffer): ArrayBuffer {
    // (a box cut short at the end throws: as it is)
    try {
        return joined(data);
    } catch (e) {
        return data;
    }
}

function joined(data: ArrayBuffer): ArrayBuffer {
    var view = new DataView(data);
    // One fragment (the usual) before any sample is read
    var moofs = 0;
    for (var at = 0; at + 8 <= data.byteLength && view.getUint32(at) >= 8; at += view.getUint32(at)) {
        moofs += boxType(view, at) === 'moof' ? 1 : 0;
    }
    var found = moofs > 1 ? fragmentsIn(view) : null;
    var fragments = found ? found.fragments : [];
    if (fragments.length < 2 || fragments.some(function (f) { return f.track !== fragments[0].track; })) {
        return data;
    }
    // Each fragment's samples from its own decode time on: the sample before it lasts up to there (a frame left out)
    for (var i = 1; i < fragments.length; i++) {
        var before = fragments[i - 1];
        var last = before.samples[before.samples.length - 1];
        var lasts = fragments[i].start - (before.start + before.time - last[0]);
        if (lasts < 0) {
            return data;
        }
        last[0] = lasts;
    }
    // (the first fragment, a fresh parse, carries them all)
    var head = fragments[0];
    var samples: number[][] = [];
    fragments.forEach(function (f) {
        for (var k = 0; k < f.samples.length; k++) {
            samples.push(f.samples[k]);
        }
        head.signed = head.signed || f.signed;
        head.offsets = head.offsets || f.offsets;
    });
    head.samples = samples;
    return written(new Uint8Array(data), (found as { first: number }).first, head, fragments.map(function (f) { return [f.data, f.bytes]; }));
}

/** Whether the TV's browser drops an audio format's frame across an append window's end whole rather than trimming it
 * (Dolby Digital, measured, and Dolby Digital Plus, taken to be alike: frames of the same length, handed on undecoded;
 * AAC it trims): its cut segment goes in again from that frame (framesFrom across), the append window open below it */
export function wholeFrames(mime: string): boolean {
    return /^audio\/mp4; codecs="(ac|ec)-3"/.test(mime);
}

/** A one-fragment MP4 segment's samples (moof, mdat: YouTube's audio) from the first one starting at or after t on (s;
 * scale: its track's timescale), as a fragment of their own, its decode time theirs: the TV is given whole frames only
 * (none when all start before t: the last one is across t, given whole with the part before). This TV plays each audio
 * frame it is given whole, the part an append window cuts off as well, and the frame before the window's start once
 * more (Chrome's preroll): a segment cut across at t and appended again from t plays ~46 ms more sound, late against
 * the picture for the rest of the video. across: from the frame across t on instead, for a codec whose frame across an
 * append window's end the TV's browser drops whole rather than trims (Dolby Digital: else its sound ran ~28 ms early
 * after a start, one 32 ms frame missing); the earlier frames are in already. Anything else (more fragments, a layout
 * not known here, none before t) as it is. */
export function framesFrom(bytes: Uint8Array, t: number, scale: number, across?: boolean): Uint8Array {
    // (a box cut short at the end throws: as it is)
    try {
        return from(bytes, t, scale, !!across);
    } catch (e) {
        return bytes;
    }
}

/** A one-fragment MP4 segment's samples (moof, mdat: YouTube's audio) from the one across t0 to the last that begins
 * before t1 (s; scale: its track's timescale), as a fragment of their own, and their start and end (timescale units):
 * the paced sound decodes what it needs of a segment (player/sound.ts: a second at a run's start, a few frames before
 * a piece for its decoder's past) and not all of it. Null where it cannot be cut so (more fragments, a layout not
 * known here, nothing between) */
export function framesBetween(bytes: Uint8Array, t0: number, t1: number, scale: number): { bytes: Uint8Array; start: number; end: number } | null {
    try {
        var found = fragmentsIn(new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength));
        var f = found && found.fragments.length === 1 ? found.fragments[0] : null;
        if (!f || bytes[f.tfdt + 8] !== 1 && f.start + f.time > 0xffffffff) {
            return null;
        }
        var time = f.start;
        var skip = 0;
        var k = 0;
        // (the sample across t0 is in: it ends after it)
        for (; k < f.samples.length && time + f.samples[k][0] <= t0 * scale + 0.5; k++) {
            time += f.samples[k][0];
            skip += f.samples[k][1];
        }
        var first = k;
        var start = time;
        var from = skip;
        for (; k < f.samples.length && time < t1 * scale - 0.5; k++) {
            time += f.samples[k][0];
            skip += f.samples[k][1];
        }
        if (k === first) {
            return null;
        }
        f.start = start;
        f.samples = f.samples.slice(first, k);
        return { bytes: new Uint8Array(written(bytes, (found as { first: number }).first, f, [[f.data + from, skip - from]])), start: start, end: time };
    } catch (e) {
        return null;
    }
}

function from(bytes: Uint8Array, t: number, scale: number, across: boolean): Uint8Array {
    var found = fragmentsIn(new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength));
    var f = found && found.fragments.length === 1 ? found.fragments[0] : null;
    if (!f) {
        return bytes;
    }
    // The first sample at or after t (half a tick early: t as the time it came from)
    var time = f.start;
    var skip = 0;
    var k = 0;
    for (; k < f.samples.length && time < t * scale - 0.5; k++) {
        time += f.samples[k][0];
        skip += f.samples[k][1];
    }
    // (the one before, if it is across t)
    if (across && k && time > t * scale + 0.5) {
        k--;
        time -= f.samples[k][0];
        skip -= f.samples[k][1];
    }
    if (!k || bytes[f.tfdt + 8] !== 1 && time > 0xffffffff) {
        return bytes;
    }
    if (k === f.samples.length) {
        return new Uint8Array(0);
    }
    f.start = time;
    f.samples = f.samples.slice(k);
    return new Uint8Array(written(bytes, (found as { first: number }).first, f, [[f.data + skip, f.bytes - skip]]));
}

/** The fragments of an MP4 segment (each moof followed by its mdat, its samples within it, nothing else among them)
 * and where the first begins (boxes before it are kept as they are); null when laid out otherwise */
function fragmentsIn(view: DataView): { first: number; fragments: Fragment[] } | null {
    var fragments: Fragment[] = [];
    var first = -1;
    var open: Fragment | null = null;
    for (var at = 0; at + 8 <= view.byteLength; at += size) {
        var size = view.getUint32(at);
        var type = boxType(view, at);
        if (size < 8 || at + size > view.byteLength) {
            return null;
        }
        if (type === 'moof') {
            open = open ? null : fragmentOf(view, at, size);
            if (!open) {
                return null;
            }
            first = first < 0 ? at : first;
        } else if (type === 'mdat' && open) {
            if (open.data < at + 8 || open.data + open.bytes > at + size) {
                return null;
            }
            fragments.push(open);
            open = null;
        } else if (first >= 0) {
            // Another box among the fragments
            return null;
        }
    }
    return open || !fragments.length ? null : { first: first, fragments: fragments };
}

/** One fragment: the boxes before it in src (prefix bytes), a moof of one traf (head's sequence number and track; the
 * moof as the data's base; head's tfdt box with head's decode time; a trun of head's samples' durations, sizes, flags
 * and time offsets), then an mdat of src's data runs ([at, length]) */
function written(src: Uint8Array, prefix: number, head: Fragment, runs: number[][]): ArrayBuffer {
    var start = head.start;
    var samples = head.samples;
    var signed = head.signed;
    var offsets = head.offsets;
    var bytes = 0;
    runs.forEach(function (r) {
        bytes += r[1];
    });
    var count = samples.length;
    var entry = offsets ? 16 : 12;
    var trun = 20 + count * entry;
    var traf = 8 + 16 + head.tfdtSize + trun;
    var moof = 8 + 16 + traf;
    var out = new ArrayBuffer(prefix + moof + 8 + bytes);
    var w = new DataView(out);
    var b = new Uint8Array(out);
    b.set(src.subarray(0, prefix));
    var p = prefix;
    var box = function (length: number, name: string, versionFlags?: number): void {
        w.setUint32(p, length);
        for (var i = 0; i < 4; i++) {
            w.setUint8(p + 4 + i, name.charCodeAt(i));
        }
        p += 8;
        if (versionFlags !== undefined) {
            w.setUint32(p, versionFlags);
            p += 4;
        }
    };
    box(moof, 'moof');
    box(16, 'mfhd', 0);
    w.setUint32(p, head.seq);
    p += 4;
    box(traf, 'traf');
    // (default-base-is-moof: the data offset counts from the moof)
    box(16, 'tfhd', 0x020000);
    w.setUint32(p, head.track);
    p += 4;
    b.set(src.subarray(head.tfdt, head.tfdt + head.tfdtSize), p);
    if (src[head.tfdt + 8] === 1) {
        w.setUint32(p + 12, Math.floor(start / 4294967296));
        w.setUint32(p + 16, start % 4294967296);
    } else {
        w.setUint32(p + 12, start);
    }
    p += head.tfdtSize;
    box(trun, 'trun', (signed ? 0x01000000 : 0) | 0x701 | (offsets ? 0x800 : 0));
    w.setUint32(p, count);
    w.setUint32(p + 4, moof + 8);
    p += 8;
    samples.forEach(function (s) {
        w.setUint32(p, s[0]);
        w.setUint32(p + 4, s[1]);
        w.setUint32(p + 8, s[2]);
        if (offsets) {
            w.setInt32(p + 12, s[3]);
        }
        p += entry;
    });
    box(8 + bytes, 'mdat');
    runs.forEach(function (r) {
        b.set(src.subarray(r[0], r[0] + r[1]), p);
        p += r[1];
    });
    return out;
}

/** The fragment of the moof at at (one traf of tfhd, tfdt and trun, its data from the moof); null if laid out otherwise */
function fragmentOf(view: DataView, at: number, size: number): Fragment | null {
    var mfhd = findBox(view, at + 8, at + size, 'mfhd');
    var traf = findBox(view, at + 8, at + size, 'traf');
    if (!mfhd || !traf || at + 8 + mfhd.size + traf.size !== at + size) {
        return null;
    }
    var f: Fragment = { seq: view.getUint32(mfhd.at + 12), track: 0, tfdt: -1, tfdtSize: 0, start: 0, signed: false, offsets: false, samples: [], data: -1,
        time: 0, bytes: 0 };
    var defaults: number[] = [];
    var p = traf.at + 8;
    var end = traf.at + traf.size;
    var seen = '';
    while (p + 8 <= end) {
        var length = view.getUint32(p);
        var type = boxType(view, p);
        if (length < 8 || p + length > end) {
            return null;
        }
        seen += type + ' ';
        var flags = view.getUint32(p + 8) & 0xffffff;
        if (type === 'tfhd') {
            // Not a base data offset of its own (0x1), the moof as the base (0x20000)
            if (flags & 1 || !(flags & 0x20000)) {
                return null;
            }
            f.track = view.getUint32(p + 12);
            var q = p + 16 + (flags & 2 ? 4 : 0);
            defaults = [flags & 8 ? view.getUint32(q) : -1, -1, -1];
            q += flags & 8 ? 4 : 0;
            defaults[1] = flags & 16 ? view.getUint32(q) : -1;
            q += flags & 16 ? 4 : 0;
            defaults[2] = flags & 32 ? view.getUint32(q) : -1;
        } else if (type === 'tfdt') {
            f.tfdt = p;
            f.tfdtSize = length;
            f.start = view.getUint8(p + 8) === 1 ? u64(view, p + 12) : view.getUint32(p + 12);
        } else if (type === 'trun') {
            if (!(flags & 1) || !defaults.length) {
                return null;
            }
            f.signed = view.getUint8(p + 8) === 1;
            f.offsets = !!(flags & 0x800);
            var samples = view.getUint32(p + 12);
            f.data = at + view.getInt32(p + 16);
            var r = p + 20;
            var firstFlags = flags & 4 ? view.getUint32(r) : -1;
            r += flags & 4 ? 4 : 0;
            for (var i = 0; i < samples; i++) {
                var s = [flags & 0x100 ? view.getUint32(r) : defaults[0], -1, -1, 0];
                r += flags & 0x100 ? 4 : 0;
                s[1] = flags & 0x200 ? view.getUint32(r) : defaults[1];
                r += flags & 0x200 ? 4 : 0;
                s[2] = flags & 0x400 ? view.getUint32(r) : i === 0 && firstFlags >= 0 ? firstFlags : defaults[2];
                r += flags & 0x400 ? 4 : 0;
                s[3] = flags & 0x800 ? (f.signed ? view.getInt32(r) : view.getUint32(r)) : 0;
                r += flags & 0x800 ? 4 : 0;
                // (a default only the moov's trex holds: not known here)
                if (s[0] < 0 || s[1] < 0 || s[2] < 0 || r > p + length) {
                    return null;
                }
                f.samples.push(s);
                f.time += s[0];
                f.bytes += s[1];
            }
        }
        p += length;
    }
    return seen === 'tfhd tfdt trun ' && f.samples.length ? f : null;
}

function boxType(view: DataView, at: number): string {
    return String.fromCharCode(view.getUint8(at + 4), view.getUint8(at + 5), view.getUint8(at + 6), view.getUint8(at + 7));
}

/** An init section rescaled for playback at s times the pace (player/pace.ts): an MP4's media timescale (moov > trak >
 * mdia > mdhd) and movie timescale (mvhd) times s, in place; a WebM's TimecodeScale (Segment > Info) over s, and its
 * tracks' DefaultDuration (nanoseconds, not the scale's ticks) over s. Every time in it and in the segments after it
 * (decode times, durations, the edit list, a cluster's timecode, a block's offset and its frame's length) then counts
 * 1/s as many seconds, and the TV's Media Source, which plays only at 1x, plays the content s times as fast. A frame's
 * length not scaled with its time leaves the frames apart below 1x (on the TV at 0.5x: VP9 buffered as 16 ms slivers
 * apart, the picture standing) and overlapping above it. The new scale is a whole number, so the factor it makes is s
 * only to its rounding: that exact factor is returned (the media timescale's new over its old, a WebM's old scale over
 * its new) and is the one every time told to or read from the element is converted by; factor 0: not an init (a media
 * segment, the usual) or nothing found to scale, the bytes untouched. bytes: the init rescaled, the same array changed
 * unless a WebM's number needed more bytes than it had (then a copy, the sizes of the elements around it grown with
 * it). The init begins the bytes (an append may carry a segment behind it). */
export function rescaleInit(bytes: Uint8Array, s: number): { bytes: Uint8Array; factor: number } {
    var none = { bytes: bytes, factor: 0 };
    if (bytes.length < 8) {
        return none;
    }
    var view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    try {
        return view.getUint32(0) === 0x1A45DFA3 ? rescaleWebm(bytes, s) : { bytes: bytes, factor: rescaleMp4(view, s) };
    } catch (e) {
        // (a box cut short: not one to scale)
        return none;
    }
}

function rescaleMp4(view: DataView, s: number): number {
    var first = boxType(view, 0);
    if (first !== 'ftyp' && first !== 'moov') {
        return 0;
    }
    var moov = findBox(view, 0, view.byteLength, 'moov');
    if (!moov || moov.at + moov.size > view.byteLength) {
        return 0;
    }
    var mdhd = boxPath(view, ['moov', 'trak', 'mdia', 'mdhd']);
    if (mdhd < 0) {
        return 0;
    }
    var exact = scaleAt(view, mdhd, s);
    // (the movie's timescale, which the edit list's and the fragments' total durations count in, alike)
    var mvhd = findBox(view, moov.at + 8, moov.at + moov.size, 'mvhd');
    if (exact && mvhd) {
        scaleAt(view, mvhd.at, s);
    }
    return exact;
}

/** A full box's timescale (mdhd, mvhd: after its creation and modification times) times s, rounded; the factor that
 * made (0: none) */
function scaleAt(view: DataView, box: number, s: number): number {
    var at = box + (view.getUint8(box + 8) === 1 ? 28 : 20);
    var was = view.getUint32(at);
    var now = Math.round(was * s);
    if (!was || now < 1 || now > 0xffffffff) {
        return 0;
    }
    view.setUint32(at, now);
    return now / was;
}

/** A WebM number to write: where its value lies and in how many bytes, the new value, and where its own size and its
 * parents' sizes are written ([offset, length, value]; value Infinity: a size not known, as a streamed Segment's) */
interface EbmlEdit {
    at: number;
    length: number;
    value: number;
    sizes: number[][];
}

function rescaleWebm(bytes: Uint8Array, s: number): { bytes: Uint8Array; factor: number } {
    var SEGMENT = 0x18538067, INFO = 0x1549A966, TRACKS = 0x1654AE6B, ENTRY = 0xAE, SCALE = 0x2AD7B1, FRAME = 0x23E383, CLUSTER = 0x1F43B675;
    var view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    var edits: EbmlEdit[] = [];
    var factor = 0;
    // (down the elements to the numbers, each with its parents' sizes; a Cluster ends the init)
    var walk = function (from: number, to: number, sizes: number[][]): boolean {
        for (var at = from; at < to;) {
            var id = vint(view, at, true);
            var size = id ? vint(view, at + id.length, false) : null;
            if (!id || !size || id.value === CLUSTER) {
                return false;
            }
            var start = at + id.length + size.length;
            var mine = sizes.concat([[at + id.length, size.length, size.value]]);
            if (id.value === SEGMENT || id.value === INFO || id.value === TRACKS || id.value === ENTRY) {
                if (!walk(start, size.value === Infinity ? to : Math.min(to, start + size.value), mine) || size.value === Infinity) {
                    return false;
                }
            } else if (id.value === SCALE || id.value === FRAME) {
                var was = uint(view, start, size.value);
                var now = Math.round(was / s);
                if (was && now >= 1) {
                    factor = id.value === SCALE ? was / now : factor;
                    edits.push({ at: start, length: size.value, value: now, sizes: mine });
                }
            }
            if (size.value === Infinity) {
                return false;
            }
            at = start + size.value;
        }
        return true;
    };
    walk(0, bytes.length, []);
    if (!factor) {
        return { bytes: bytes, factor: 0 };
    }
    // Last first: a number grown moves what lies after it, not those before nor the sizes around it
    var out = bytes;
    for (var k = edits.length - 1; k >= 0; k--) {
        var edit = edits[k];
        var need = 1;
        while (edit.value >= Math.pow(256, need)) {
            need++;
        }
        var more = Math.max(0, need - edit.length);
        // (each size around it grown by as much, in the bytes it has; one that cannot be leaves the number as it was:
        // YouTube's 60 fps DefaultDuration, 16683333 in 3 bytes, takes 4 below 1x)
        var grows = more ? edit.sizes.map(function (z) { return z[2] === Infinity ? Infinity : sizeAt(out, z[0], z[1]) + more; }) : [];
        if (grows.some(function (n, i) { return n !== Infinity && n >= Math.pow(2, 7 * edit.sizes[i][1]) - 1; })) {
            continue;
        }
        if (more) {
            var grown = new Uint8Array(out.length + more);
            grown.set(out.subarray(0, edit.at));
            grown.set(out.subarray(edit.at + edit.length), edit.at + edit.length + more);
            out = grown;
            grows.forEach(function (n, i) {
                if (n !== Infinity) {
                    writeSize(out, edit.sizes[i][0], edit.sizes[i][1], n);
                }
            });
        }
        for (var i = edit.length + more - 1, v = edit.value; i >= 0; i--, v = Math.floor(v / 256)) {
            out[edit.at + i] = v % 256;
        }
    }
    return { bytes: out, factor: factor };
}

/** An EBML size of length bytes at at */
function sizeAt(b: Uint8Array, at: number, length: number): number {
    var value = b[at] & ((0x80 >> (length - 1)) - 1);
    for (var i = 1; i < length; i++) {
        value = value * 256 + b[at + i];
    }
    return value;
}

/** An EBML size written in length bytes (its length's marker in the first) */
function writeSize(b: Uint8Array, at: number, length: number, value: number): void {
    for (var i = length - 1, v = value; i >= 0; i--, v = Math.floor(v / 256)) {
        b[at + i] = v % 256;
    }
    b[at] |= 0x80 >> (length - 1);
}

/** A sound's MP4 boxes as they come (player/sound.ts): the init (ftyp, moov) and its fragments (a moof with its
 * mdat), each whole */
export interface SoundBox {
    init: boolean;
    bytes: Uint8Array;
}

/** The whole boxes at the start of bytes (an init: ftyp with its moov; a fragment: a moof with its mdat, any styp,
 * sidx or emsg before it kept with it) and how many bytes they took; a box not whole yet ends the list (its bytes wait
 * for the rest) */
export function soundBoxes(bytes: Uint8Array): { boxes: SoundBox[]; used: number } {
    var view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    var boxes: SoundBox[] = [];
    var from = 0;
    var moof = -1;
    for (var at = 0; at + 8 <= bytes.length; at += size) {
        var size = view.getUint32(at);
        if (size === 1 && at + 16 <= bytes.length) {
            size = u64(view, at + 8);
        }
        if (size < 8 || at + size > bytes.length) {
            break;
        }
        var type = boxType(view, at);
        if (type === 'moov') {
            boxes.push({ init: true, bytes: bytes.subarray(from, at + size) });
            from = at + size;
        } else if (type === 'moof') {
            moof = at;
        } else if (type === 'mdat' && moof >= 0) {
            boxes.push({ init: false, bytes: bytes.subarray(from, at + size) });
            from = at + size;
            moof = -1;
        }
    }
    return { boxes: boxes, used: from };
}

/** A fragment's (soundBoxes) decode time and duration in its track's timescale: its tfdt, and its trun's durations,
 * else its count times the tfhd's default, else the init's (trex) */
export function fragmentTimes(bytes: Uint8Array, trex: number): number[] {
    var view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    var moof = findBox(view, 0, bytes.length, 'moof');
    return moof ? fragmentSpan(view, moof.at, trex) : [0, 0];
}

/** A moof's decode time and duration (timescale units) */
function fragmentSpan(view: DataView, moof: number, trex: number): number[] {
    var traf = findBox(view, moof + 8, moof + view.getUint32(moof), 'traf');
    if (!traf) {
        return [0, 0];
    }
    var end = traf.at + traf.size;
    var start = 0;
    var time = 0;
    var dflt = trex;
    for (var p = traf.at + 8; p + 8 <= end && view.getUint32(p) >= 8; p += view.getUint32(p)) {
        var type = boxType(view, p);
        var flags = view.getUint32(p + 8) & 0xffffff;
        if (type === 'tfhd' && flags & 8) {
            dflt = view.getUint32(p + 16 + (flags & 1 ? 8 : 0) + (flags & 2 ? 4 : 0));
        } else if (type === 'tfdt') {
            start = view.getUint8(p + 8) === 1 ? u64(view, p + 12) : view.getUint32(p + 12);
        } else if (type === 'trun') {
            var count = view.getUint32(p + 12);
            if (!(flags & 0x100)) {
                time += count * dflt;
                continue;
            }
            var entry = 4 * (1 + (flags & 0x200 ? 1 : 0) + (flags & 0x400 ? 1 : 0) + (flags & 0x800 ? 1 : 0));
            var r = p + 16 + (flags & 1 ? 4 : 0) + (flags & 4 ? 4 : 0);
            for (var i = 0; i < count; i++, r += entry) {
                time += view.getUint32(r);
            }
        }
    }
    return [start, time];
}

/** An MP4 init's track timescale and default sample duration (moov > mvex > trex; 0: none) */
export function soundScale(init: Uint8Array): { scale: number; trex: number } {
    var view = new DataView(init.buffer, init.byteOffset, init.byteLength);
    var trex = boxPath(view, ['moov', 'mvex', 'trex']);
    return { scale: trackScale(init), trex: trex < 0 ? 0 : view.getUint32(trex + 20) };
}
