// The silent sound track of a picture played alone on webOS 1-2: a tile's preview without sound (own-player.ts peekStart).
// Their old player plays a muted video's sound all the same, so none of it is loaded; but a Media Source with no sound
// buffer at all made a webOS 1.4 TV load the whole app anew some 50 ms after the picture moved (issue #20,
// 2026-12-23). So the pipeline gets a sound buffer beside the picture's (pipeline.ts), and in it
// silence made here, no byte of it asked of anyone: for as far as the picture's buffer reaches, more after each append
// there. A frame of silence is 6 bytes, a second 260.

import { base64Bytes } from '../api/sabr.js';
import { dropped } from '../core/problems.js';

/** The sound's kind: AAC in MP4, as YouTube's own */
var MIME = 'audio/mp4; codecs="mp4a.40.2"';
/** Its samples a second, and a frame's */
var RATE = 44100;
var FRAME = 1024;
/** Its header (ftyp and moov: one track of AAC-LC, stereo), as ffmpeg writes it for a silent source, and a silent frame */
var HEAD = 'AAAAHGZ0eXBpc281AAACAGlzbzVpc282bXA0MQAAAlttb292AAAAbG12aGQAAAAAAAAAAAAAAAAAAAPoAAAAAAABAAABAAAAAAAAAAAAAAAAAQ' +
    'AAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACAAABv3RyYWsAAABcdGtoZAAAAAMA' +
    'AAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAAAAAQEAAAAAAQAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAV' +
    'ttZGlhAAAAIG1kaGQAAAAAAAAAAAAAAAAAAKxEAAAAAFXEAAAAAAAtaGRscgAAAAAAAAAAc291bgAAAAAAAAAAAAAAAFNvdW5kSGFuZGxlcgAA' +
    'AAEGbWluZgAAABBzbWhkAAAAAAAAAAAAAAAkZGluZgAAABxkcmVmAAAAAAAAAAEAAAAMdXJsIAAAAAEAAADKc3RibAAAAH5zdHNkAAAAAAAAAA' +
    'EAAABubXA0YQAAAAAAAAABAAAAAAAAAAAAAgAQAAAAAKxEAAAAAAA2ZXNkcwAAAAADgICAJQABAASAgIAXQBUAAAAAAH0AAAB9AAWAgIAFEhBW' +
    '5QAGgICAAQIAAAAUYnRydAAAAAAAAH0AAAB9AAAAABBzdHRzAAAAAAAAAAAAAAAQc3RzYwAAAAAAAAAAAAAAFHN0c3oAAAAAAAAAAAAAAAAAAA' +
    'AQc3RjbwAAAAAAAAAAAAAAKG12ZXgAAAAgdHJleAAAAAAAAAABAAAAAQAAAAAAAAAAAAAAAA==';
var SILENT = [0x21, 0x10, 0x04, 0x60, 0x8c, 0x1c];

/** Frames of silence from the from-th on as one fragment (moof, mdat), the track's header before it where first */
export function silence(from: number, frames: number, first: boolean): ArrayBuffer {
    var head = first ? base64Bytes(HEAD) : new Uint8Array(0);
    var bytes = frames * SILENT.length;
    var data = new Uint8Array(head.length + 100 + bytes);
    data.set(head);
    var view = new DataView(data.buffer);
    // moof (92): mfhd (16), traf (68): tfhd (24: its times by the moof's place, each frame's length and size), tfdt
    // (16), trun (20: the frames, their bytes 100 on); then mdat's own 8
    [92, 0x6d6f6f66, 16, 0x6d666864, 0, from + 1, 68, 0x74726166, 24, 0x74666864, 0x020018, 1, FRAME, SILENT.length,
        16, 0x74666474, 0, from * FRAME, 20, 0x7472756e, 1, frames, 100, 8 + bytes, 0x6d646174].forEach(function (n, i) {
        view.setUint32(head.length + 4 * i, n);
    });
    for (var k = 0; k < bytes; k++) {
        data[head.length + 100 + k] = SILENT[k % SILENT.length];
    }
    return data.buffer as ArrayBuffer;
}

/** A sound buffer added to source beside the picture's, silent for as far as that reaches */
export function silentBeside(source: MediaSource, picture: SourceBuffer): SourceBuffer {
    var sb = source.addSourceBuffer(MIME);
    // The next frame (-1: none given yet)
    var next = -1;
    var more = function (): void {
        // (closed or ended meanwhile: its buffers are gone, or whole)
        if (source.readyState !== 'open' || sb.updating) {
            return;
        }
        try {
            var b = picture.buffered;
            if (!b.length) {
                return;
            }
            var from = next < 0 ? Math.floor(b.start(0) * RATE / FRAME) : next;
            var to = Math.ceil(b.end(b.length - 1) * RATE / FRAME);
            if (to > from) {
                sb.appendBuffer(silence(from, to - from, next < 0));
                next = to;
            }
        } catch (e) {
            // (its buffer full just now: at the next append of the picture's)
            dropped('player', 'a silent preview\'s silence', e);
        }
    };
    picture.addEventListener('updateend', more);
    sb.addEventListener('updateend', more);
    return sb;
}
