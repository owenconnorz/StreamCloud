// webOS TV 1.x (2014) runs apps in a WebKit whose Media Source is the early draft: WebKitMediaSource with
// 'webkitsourceopen', and source buffers that only append (at once) and abort, with no appendBuffer, updating, events,
// remove or append window. The player is written for the standard one, so its `new MediaSource()` failed there and no
// video started. index.html loads this only where there is no MediaSource and there is a WebKitMediaSource; it gives
// the draft the standard's shape as the player uses it:
// - MediaSource: a draft one (so the video takes its address), its events by the standard names, and its source
//   buffers given the parts below; isTypeSupported says yes to H.264 and AAC in MP4 (what these TVs play; the draft's
//   own answer is no even to those) and asks the draft for anything else.
// - A source buffer: appendBuffer appends at once and is `updating` until its updateend, in a timer as the standard's
//   is; remove removes nothing (the draft cannot: the TV frees what it needs) and ends the same way; abort stops one
//   under way, and the header goes in again before the next piece; the append window is kept but not applied.
// Measured in LG's webOS 1.2 emulator, 2026-12-21 (issue #46: no live stream started on a webOS 1.4 TV): the draft
// applies timestampOffset; its parser refuses a top-level emsg box (YouTube's live segments each carry one) and ends
// the source with element error 4, a buffer read then throwing InvalidStateError. live-engine.ts hides that box.
// Measured there 2026-12-23 (issues #19, #21), and read in LG's own library:
// - An abort makes the draft forget the header (ftyp, moov): the next piece fails its decoder (error 3), whole or not.
//   The player aborts at a start's widening, at jumps and switches, as the standard allows. The header is kept here.
// - Once told the stream ends (endOfStream), it refuses every later append for good with SyntaxError 12, the element
//   without an error: engine.ts endFar tells it only as the end is near.
// - It holds about 15 MB of picture and 2 MB of sound and lets the oldest go by itself past that; it never refuses an
//   append for being full.
(function (g) {
    var Draft = g.WebKitMediaSource;
    if (g.MediaSource || !Draft) {
        return;
    }
    var NAMES = { sourceopen: 'webkitsourceopen', sourceended: 'webkitsourceended', sourceclose: 'webkitsourceclose' };
    var PLAYED = /^(video|audio)\/mp4\s*;\s*codecs="(avc1|mp4a)[.\w]*"/;

    function invalid() {
        var e = new Error('The source buffer is busy');
        e.name = 'InvalidStateError';
        return e;
    }

    // How far an MP4's header reaches (ftyp to the end of moov) where the bytes begin with one, whole; else 0
    function headerEnd(bytes) {
        var at = 0;
        while (at + 8 <= bytes.length) {
            var type = String.fromCharCode(bytes[at + 4], bytes[at + 5], bytes[at + 6], bytes[at + 7]);
            if (!at && type !== 'ftyp' && type !== 'moov') {
                return 0;
            }
            at += (bytes[at] << 24 | bytes[at + 1] << 16 | bytes[at + 2] << 8 | bytes[at + 3]) >>> 0 || bytes.length;
            if (type === 'moov') {
                return at <= bytes.length ? at : 0;
            }
        }
        return 0;
    }

    // The standard's parts on a draft source buffer (on the object itself: the draft's prototype is not reachable)
    function buffer(sb) {
        var append = sb.append;
        var abort = sb.abort;
        var listeners = {};
        var timer = 0;
        // The last header put in, and whether an abort has made the draft forget it
        var header = null;
        var forgotten = false;
        var fire = function (type) {
            var all = (listeners[type] || []).slice();
            var e = { type: type, target: sb };
            for (var i = 0; i < all.length; i++) {
                all[i].call(sb, e);
            }
        };
        // The end of an update, after the caller's turn, as the standard's comes
        var update = function () {
            sb.updating = true;
            timer = setTimeout(function () {
                timer = 0;
                sb.updating = false;
                fire('update');
                fire('updateend');
            }, 0);
        };
        sb.updating = false;
        sb.appendWindowStart = 0;
        sb.appendWindowEnd = Infinity;
        sb.addEventListener = function (type, f) {
            var all = listeners[type] || (listeners[type] = []);
            if (all.indexOf(f) < 0) {
                all.push(f);
            }
        };
        sb.removeEventListener = function (type, f) {
            var all = listeners[type];
            var i = all ? all.indexOf(f) : -1;
            if (i >= 0) {
                all.splice(i, 1);
            }
        };
        sb.appendBuffer = function (data) {
            if (sb.updating) {
                throw invalid();
            }
            var bytes = data instanceof Uint8Array ? data : data.buffer ? new Uint8Array(data.buffer, data.byteOffset, data.byteLength) : new Uint8Array(data);
            var end = headerEnd(bytes);
            if (end) {
                header = new Uint8Array(bytes.subarray(0, end));
            } else if (forgotten && header) {
                append.call(sb, header);
            }
            forgotten = false;
            append.call(sb, bytes);
            update();
        };
        sb.remove = function () {
            if (sb.updating) {
                throw invalid();
            }
            update();
        };
        sb.abort = function () {
            var was = sb.updating;
            clearTimeout(timer);
            timer = 0;
            sb.updating = false;
            abort.call(sb);
            forgotten = true;
            if (was) {
                fire('abort');
                fire('updateend');
            }
        };
        return sb;
    }

    // A draft Media Source with the standard's names (the object itself: the video takes only a draft one's address)
    function MediaSource() {
        var ms = new Draft();
        var add = ms.addEventListener;
        var drop = ms.removeEventListener;
        var addBuffer = ms.addSourceBuffer;
        ms.addEventListener = function (type, f, capture) {
            add.call(ms, NAMES[type] || type, f, capture);
        };
        ms.removeEventListener = function (type, f, capture) {
            drop.call(ms, NAMES[type] || type, f, capture);
        };
        ms.addSourceBuffer = function (type) {
            return buffer(addBuffer.call(ms, type));
        };
        return ms;
    }
    MediaSource.isTypeSupported = function (type) {
        return PLAYED.test(type) || !!Draft.isTypeSupported && Draft.isTypeSupported(type);
    };
    g.MediaSource = MediaSource;
})(window);
