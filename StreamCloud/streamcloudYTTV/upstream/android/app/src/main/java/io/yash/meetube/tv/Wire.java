package io.yash.meetube.tv;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** YouTube's SABR protocol as bytes, as the page's own codec has it (src/youtube/api/sabr.ts): the request (protocol
 * buffers), and the answer's parts (UMP: each a type and a size in UMP's numbers, then its bytes). The request follows
 * the page's field for field (tests/youtube-android-sabr-fields.test.mjs), the next request's policy is read as the
 * page reads it, and tests/youtube-android-native.test.mjs holds the two together byte for byte. Plain Java, nothing
 * of Android's or the player's: a test compiles it alone. */
final class Wire {
    /** Part types (the page's names) */
    static final int MEDIA_HEADER = 20;
    static final int MEDIA = 21;
    static final int MEDIA_END = 22;
    static final int LIVE_METADATA = 31;
    static final int NEXT_REQUEST_POLICY = 35;
    static final int FORMAT_INITIALIZATION_METADATA = 42;
    static final int SABR_REDIRECT = 43;
    static final int SABR_ERROR = 44;
    static final int RELOAD_PLAYER_RESPONSE = 46;
    static final int SABR_CONTEXT_UPDATE = 57;
    static final int STREAM_PROTECTION_STATUS = 58;
    static final int SABR_CONTEXT_SENDING_POLICY = 59;
    static final int CUEPOINT_LIST = 69;
    /** A cue point's event that ends its break (Cuepoint.CuepointEvent STOP) */
    static final int CUE_STOP = 3;

    private Wire() {
    }

    /** A format as SABR names it */
    static final class Id {
        final int itag;
        final long lmt;
        final String xtags;

        Id(int itag, long lmt, String xtags) {
            this.itag = itag;
            this.lmt = lmt;
            this.xtags = xtags == null ? "" : xtags;
        }
    }

    /** A run of a format's segments the player holds: the first and last (SABR's numbers) and their time span */
    static final class Run {
        final Id format;
        final long startMs;
        final long durationMs;
        final int first;
        final int last;

        Run(Id format, long startMs, long durationMs, int first, int last) {
            this.format = format;
            this.startMs = startMs;
            this.durationMs = durationMs;
            this.first = first;
            this.last = last;
        }
    }

    /** An ad break in a live stream (the page's SabrAd): its id, start and length in the stream's time (ms) */
    static final class Ad {
        final String id;
        final long startMs;
        final long durationMs;

        Ad(String id, long startMs, long durationMs) {
            this.id = id;
            this.startMs = startMs;
            this.durationMs = durationMs;
        }
    }

    /** A live stream's head as a request's place (the page's SABR_HEAD) */
    static final long HEAD = 9007199254740991L;

    /** What a request says (the page's SabrAsk) */
    static final class Ask {
        long playerMs;
        /** 0 both, 1 audio only, 2 video only */
        int tracks;
        Id video;
        Id audio;
        int height;
        /** The rate it plays at (1: normal, not written); how long the player has been at this video, and since its
         * last jump (ms); the speed its video answers came at (bytes/s; 0: none measured yet, not written). The
         * server's read-ahead grows with the times: about 15 s while they are 0 (the page's) */
        float rate = 1;
        long elapsedMs;
        long sinceSeekMs;
        long bandwidth;
        String audioTrack = "";
        boolean drc;
        final List<Id> initialized = new ArrayList<>();
        final List<Run> buffered = new ArrayList<>();
        byte[] config;
        String hl = "";
        String make = "";
        String model = "";
        String version = "";
        String osName = "";
        String osVersion = "";
        /** The last answer's (null: none yet) */
        byte[] cookie;
        /** The contexts sent back, in the order of their types, and the types known and not sent */
        final List<Integer> contextTypes = new ArrayList<>();
        final List<byte[]> contextValues = new ArrayList<>();
        final List<Integer> unsent = new ArrayList<>();
        /** A live stream's ad breaks no ad is played for */
        final List<Ad> ads = new ArrayList<>();
    }

    /** Protocol buffers written */
    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Writer varint(int field, long n) {
            number(field * 8L);
            number(n);
            return this;
        }

        Writer data(int field, byte[] data) {
            number(field * 8L + 2);
            number(data.length);
            out.write(data, 0, data.length);
            return this;
        }

        /** A float (wire type 5: four bytes, little-endian) */
        Writer float32(int field, float n) {
            number(field * 8L + 5);
            int bits = Float.floatToIntBits(n);
            for (int i = 0; i < 4; i++) {
                out.write(bits >>> (8 * i) & 0xff);
            }
            return this;
        }

        Writer string(int field, String s) {
            return data(field, s.getBytes(StandardCharsets.UTF_8));
        }

        Writer message(int field, Writer m) {
            return data(field, m.bytes());
        }

        byte[] bytes() {
            return out.toByteArray();
        }

        private void number(long n) {
            while (n >= 128) {
                out.write((int) (n % 128 + 128));
                n /= 128;
            }
            out.write((int) n);
        }
    }

    private static Writer formatId(Id id) {
        Writer w = new Writer().varint(1, id.itag).varint(2, id.lmt);
        return id.xtags.isEmpty() ? w : w.string(3, id.xtags);
    }

    /** The request's body */
    static byte[] request(Ask ask) {
        // (as the page's: 23 bandwidth_estimate, 29 time_since_last_seek, 35 playback_rate, 36 elapsed_wall_time_ms,
        // 39 time_since_last_action_ms, LuanRT/googlevideo's client_abr_state.proto)
        long sinceSeek = Math.max(0, ask.sinceSeekMs);
        Writer abr = new Writer().varint(16, ask.height).varint(21, ask.height);
        if (ask.bandwidth > 0) {
            abr.varint(23, ask.bandwidth);
        }
        abr.varint(28, Math.max(0, ask.playerMs)).varint(29, sinceSeek).varint(34, 2);
        if (ask.rate != 0 && ask.rate != 1) {
            abr.float32(35, ask.rate);
        }
        abr.varint(36, Math.max(0, ask.elapsedMs)).varint(39, sinceSeek).varint(40, ask.tracks).varint(46, ask.drc ? 1 : 0).varint(71, 1).varint(85, 0);
        if (!ask.audioTrack.isEmpty()) {
            abr.string(69, ask.audioTrack);
        }
        Writer info = new Writer().string(1, ask.hl).string(12, ask.make).string(13, ask.model).varint(16, 7).string(17, ask.version)
                .string(18, ask.osName).string(19, ask.osVersion);
        Writer streamer = new Writer().message(1, info);
        if (ask.cookie != null) {
            streamer.data(3, ask.cookie);
        }
        for (int i = 0; i < ask.contextTypes.size(); i++) {
            streamer.message(5, new Writer().varint(1, ask.contextTypes.get(i)).data(2, ask.contextValues.get(i)));
        }
        for (int type : ask.unsent) {
            streamer.varint(6, type);
        }
        Writer req = new Writer().message(1, abr);
        for (Id id : ask.initialized) {
            req.message(2, formatId(id));
        }
        for (Run b : ask.buffered) {
            req.message(3, new Writer().message(1, formatId(b.format)).varint(2, b.startMs).varint(3, b.durationMs).varint(4, b.first)
                    .varint(5, b.last).message(6, new Writer().varint(1, b.startMs).varint(2, b.durationMs).varint(3, 1000)));
        }
        req.data(5, ask.config).message(16, formatId(ask.audio)).message(17, formatId(ask.video)).message(19, streamer);
        // (ssap_playback_infos: each break's state 11, RATECONTROL_CLIENT: the client asks for no ad)
        for (Ad ad : ask.ads) {
            req.message(24, new Writer().string(7, ad.id).varint(8, 11).varint(10, Math.max(0, ad.startMs)).varint(11, Math.max(0, ad.durationMs)));
        }
        return req.bytes();
    }

    /** A message's fields read: each value a number, or bytes at their place in the message */
    static final class Fields {
        private final byte[] p;
        /** Each value: its field, 0 for a number (then the number), 1 for bytes (then where they begin and end) or 2
         * for a 64-bit float (then its bits) */
        private final List<long[]> values = new ArrayList<>();

        Fields(byte[] message) {
            p = message == null ? new byte[0] : message;
            int[] at = { 0 };
            while (at[0] < p.length) {
                long key = varint(at);
                int field = (int) (key / 8);
                int type = (int) (key % 8);
                if (type == 0) {
                    values.add(new long[] { field, 0, varint(at), 0 });
                } else if (type == 2) {
                    int length = (int) Math.min(varint(at), p.length - at[0]);
                    values.add(new long[] { field, 1, at[0], at[0] + length });
                    at[0] += length;
                } else if (type == 1) {
                    long bits = 0;
                    for (int i = 7; i >= 0 && at[0] + 8 <= p.length; i--) {
                        bits = bits << 8 | (p[at[0] + i] & 0xff);
                    }
                    values.add(new long[] { field, 2, bits, 0 });
                    at[0] += 8;
                } else if (type == 5) {
                    at[0] += 4;
                } else {
                    break;
                }
            }
        }

        private long varint(int[] at) {
            long n = 0;
            long scale = 1;
            int c;
            if (at[0] >= p.length) {
                return 0;
            }
            do {
                c = p[at[0]++] & 0xff;
                n += (c & 127) * scale;
                scale *= 128;
            } while ((c & 128) != 0 && at[0] < p.length);
            return n;
        }

        private long[] first(int field) {
            for (long[] v : values) {
                if (v[0] == field) {
                    return v;
                }
            }
            return null;
        }

        /** The field's first value where it is a number (0: none) */
        long num(int field) {
            long[] v = first(field);
            return v != null && v[1] == 0 ? v[2] : 0;
        }

        /** The field's first value where it is a 64-bit float (0: none) */
        double real(int field) {
            long[] v = first(field);
            return v != null && v[1] == 2 ? Double.longBitsToDouble(v[2]) : 0;
        }

        private byte[] cut(long[] v) {
            byte[] out = new byte[(int) (v[3] - v[2])];
            System.arraycopy(p, (int) v[2], out, 0, out.length);
            return out;
        }

        /** The field's first value where it is bytes (null: none) */
        byte[] bytes(int field) {
            long[] v = first(field);
            return v == null || v[1] != 1 ? null : cut(v);
        }

        /** Every value of a repeated field that is bytes */
        List<byte[]> all(int field) {
            List<byte[]> out = new ArrayList<>();
            for (long[] v : values) {
                if (v[0] == field && v[1] == 1) {
                    out.add(cut(v));
                }
            }
            return out;
        }

        String text(int field) {
            byte[] b = bytes(field);
            return b == null ? "" : new String(b, StandardCharsets.UTF_8);
        }

        /** Every number of a repeated field, packed or not */
        List<Integer> ints(int field) {
            List<Integer> out = new ArrayList<>();
            for (long[] v : values) {
                if (v[0] != field || v[1] == 2) {
                    continue;
                }
                if (v[1] == 0) {
                    out.add((int) v[2]);
                    continue;
                }
                int[] at = { (int) v[2] };
                while (at[0] < v[3]) {
                    out.add((int) varint(at));
                }
            }
            return out;
        }
    }

    /** A segment's header in an answer: the id its media parts carry, its format's itag, whether it is the format's
     * init segment, else its number and times, and its media's length (0: not told) */
    static final class Header {
        final int id;
        final int itag;
        final boolean init;
        final int number;
        final long startMs;
        final long durationMs;
        final long length;

        Header(byte[] part) {
            Fields f = new Fields(part);
            id = (int) f.num(1);
            itag = (int) f.num(3);
            init = f.num(8) != 0;
            number = (int) f.num(9);
            startMs = f.num(11);
            durationMs = f.num(12);
            length = f.num(14);
        }
    }

    /** The next request's policy: how long to wait before it (ms), how far ahead of the playhead the server means to
     * send the video (ms; 0: not told), and the cookie to send back (null: the last one still) */
    static final class Policy {
        final long backoffMs;
        final long readaheadMs;
        final byte[] cookie;

        Policy(byte[] part) {
            Fields f = new Fields(part);
            backoffMs = f.num(4);
            readaheadMs = f.num(2);
            cookie = f.bytes(7);
        }
    }

    /** A context the server gives to keep: its type, its value, and whether it is sent back from now on */
    static final class Context {
        final int type;
        final byte[] value;
        final boolean byDefault;

        Context(byte[] part) {
            Fields f = new Fields(part);
            type = (int) f.num(1);
            byte[] given = f.bytes(3);
            value = given == null ? new byte[0] : given;
            byDefault = f.num(4) != 0;
        }
    }

    /** Which contexts (by type) to start sending back, stop sending, and forget */
    static final class Sending {
        final List<Integer> start;
        final List<Integer> stop;
        final List<Integer> discard;

        Sending(byte[] part) {
            Fields f = new Fields(part);
            start = f.ints(1);
            stop = f.ints(2);
            discard = f.ints(3);
        }
    }

    /** A live stream's head as an answer names it: its latest segment's number and start (ms, the stream's own time) */
    static final class Live {
        final int head;
        final long headMs;
        /** Where what the server serves of the stream starts and where a player's time in it ends (its seekable
         * window's start and end, ms; -1: not told) */
        final double fromMs;
        final double toMs;

        Live(byte[] part) {
            Fields f = new Fields(part);
            head = (int) f.num(3);
            headMs = f.num(4);
            // (min_seekable_time's ticks at its timescale: a stream with no rewind serves from two segments behind
            // the head on, whatever its formats' window says; the page's api/sabr.ts)
            long scale = f.num(13);
            fromMs = scale > 0 ? f.num(12) * 1000.0 / scale : -1;
            long toScale = f.num(15);
            toMs = toScale > 0 ? f.num(14) * 1000.0 / toScale : -1;
        }
    }

    /** A live stream's ad breaks as an answer names them (the page's reader, api/sabr.ts): each track's cue point of a
     * break (CuepointInfo: the Cuepoint, and the time range it starts at): the break began its playhead_time_sec before
     * that and lasts total_duration_sec; over: the ids of those it says have ended */
    static void cues(byte[] part, List<Ad> breaks, List<String> over) {
        for (byte[] info : new Fields(part).all(1)) {
            Fields i = new Fields(info);
            Fields cue = new Fields(i.bytes(1));
            String id = cue.text(6);
            if (id.isEmpty()) {
                continue;
            }
            if (cue.num(2) == CUE_STOP) {
                over.add(id);
                continue;
            }
            boolean known = false;
            for (Ad ad : breaks) {
                known = known || ad.id.equals(id);
            }
            if (!known) {
                Fields range = new Fields(i.bytes(4));
                long scale = range.num(3) != 0 ? range.num(3) : 1000;
                breaks.add(new Ad(id, (long) Math.floor(range.num(1) * 1000.0 / scale - cue.real(4) * 1000), Math.round(cue.real(3) * 1000)));
            }
        }
    }

    /** The stream protection status (0 not given, 1 ok, 2 pending, 3 refused) */
    static int protection(byte[] part) {
        return (int) new Fields(part).num(1);
    }

    /** The address to ask at from now on ('': none named) */
    static String redirect(byte[] part) {
        return new Fields(part).text(1);
    }

    /** The server's error, as the page words it */
    static String error(byte[] part) {
        Fields f = new Fields(part);
        String text = f.text(1);
        return (text.isEmpty() ? "error" : text) + ' ' + f.num(2);
    }

    /** The token a request for the streams anew comes with ('': none) */
    static String reloadToken(byte[] part) {
        return new Fields(new Fields(part).bytes(1)).text(1);
    }

    /** The answer's body ended in the middle of a part: the server ended it so (its stream said so), which is no
     * line failing */
    static final class Ended extends EOFException {
        Ended(String what) {
            super(what);
        }
    }

    /** The UMP number at in (-1: the answer ended before it) */
    static long number(InputStream in) throws IOException {
        int first = in.read();
        if (first < 0) {
            return -1;
        }
        int n = first < 128 ? 1 : first < 192 ? 2 : first < 224 ? 3 : first < 240 ? 4 : 5;
        long b1 = n > 1 ? more(in) : 0;
        long b2 = n > 2 ? more(in) : 0;
        long b3 = n > 3 ? more(in) : 0;
        long b4 = n > 4 ? more(in) : 0;
        return n == 1 ? first : n == 2 ? (first & 0x3f) + b1 * 64 : n == 3 ? (first & 0x1f) + b1 * 32 + b2 * 8192
                : n == 4 ? (first & 0x0f) + b1 * 16 + b2 * 4096 + b3 * 1048576 : b1 + b2 * 256 + b3 * 65536 + b4 * 16777216;
    }

    private static int more(InputStream in) throws IOException {
        int b = in.read();
        if (b < 0) {
            throw new Ended("answer cut in a number");
        }
        return b;
    }

    /** The next n bytes of in */
    static byte[] bytes(InputStream in, int n) throws IOException {
        byte[] out = new byte[n];
        int at = 0;
        while (at < n) {
            int read = in.read(out, at, n - at);
            if (read < 0) {
                throw new Ended("answer cut in a part");
            }
            at += read;
        }
        return out;
    }

    /** Reads past the next n bytes of in */
    static void skip(InputStream in, long n, byte[] scratch) throws IOException {
        while (n > 0) {
            int read = in.read(scratch, 0, (int) Math.min(n, scratch.length));
            if (read < 0) {
                throw new Ended("answer cut in a part");
            }
            n -= read;
        }
    }
}
