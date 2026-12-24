package io.yash.meetube.tv;

import android.net.Uri;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.dash.DashSegmentIndex;
import androidx.media3.exoplayer.dash.manifest.BaseUrl;
import androidx.media3.exoplayer.dash.manifest.RangedUri;
import androidx.media3.exoplayer.dash.manifest.Representation;
import androidx.media3.exoplayer.dash.manifest.SegmentBase;
import androidx.media3.exoplayer.dash.manifest.UrlTemplate;
import androidx.media3.exoplayer.drm.ExoMediaDrm;
import androidx.media3.exoplayer.drm.MediaDrmCallback;
import androidx.media3.exoplayer.drm.MediaDrmCallbackException;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;

/** A video YouTube sends the account in copy-protected formats alone (api/streams.ts Drm), as its media server serves
 * them (the page's own engine on webOS: src/youtube/player/drm-engine.ts askPiece, whose rules these are): numbered
 * pieces, each asked by POST with its number (sq; 0 the format's init piece), answered in UMP parts whose media parts
 * hold it. A format's init piece names its pieces' lengths (Segment-Count, Segment-Durations-Ms, seen 2026-12-01), so
 * the player is told every piece's place from the start (Track) and a jump lands on the start of the piece it lies in,
 * a keyframe (the page's jumpTarget, told those starts). A playback's first requests to an address with spc are held
 * by the server for about 3 s counted from the player's reply (a 4-byte part, then nothing): an answer that brings no
 * more than HELD_BYTES in HELD_MS is held, asked again from HOLD_FROM_MS after the reply on, each HELD_MS, for
 * HOLD_MAX_MS at most. The media stay encrypted: Android's own key system (Widevine) decrypts them in the player, with
 * the licences the page asks of YouTube's licence service as the account (Licences). */
final class Otf {
    static final long HELD_MS = 500;
    static final long HOLD_FROM_MS = 3000;
    static final long HOLD_MAX_MS = 15000;
    static final int HELD_BYTES = 64;
    /** A piece request's body, as YouTube's TV app sends it */
    private static final byte[] BODY = { 0x78, 0 };
    private static final Pattern COUNT = Pattern.compile("Segment-Count: ?([0-9]+)");
    private static final Pattern DURATIONS = Pattern.compile("Segment-Durations-Ms: ?([0-9,()r=]+)");
    /** Looks HELD_MS after each request is sent whether it is held */
    private static final ScheduledExecutorService WATCH = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "meetube-otf-watch");
        t.setDaemon(true);
        return t;
    });

    private final String agent;
    /** What every piece's request names after the format's address: the playback's id and the client version */
    private final String asks;
    /** When the player's reply came (SystemClock.elapsedRealtime, ms) */
    private final long replyAt;
    private final AtomicInteger rn = new AtomicInteger();
    private final Map<Sent, Index> indexes = new ConcurrentHashMap<>();
    /** The video was let go: nothing more is asked for it */
    private volatile boolean closed;

    /** drm: the page's (native.ts): the playback's id (cpn), the client version it asks with (cver), and how long ago
     * the player's reply came (ago, ms) */
    Otf(String agent, JSONObject drm) throws JSONException {
        this.agent = agent;
        asks = "&alr=yes&cpn=" + drm.getString("cpn") + "&cver=" + Uri.encode(drm.getString("cver"));
        replyAt = SystemClock.elapsedRealtime() - Math.max(0, drm.optLong("ago"));
    }

    void close() {
        closed = true;
    }

    /** A format's init piece and its pieces' starts (us), the format's end after the last */
    static final class Index {
        final byte[] init;
        final long[] startsUs;

        Index(byte[] init, long[] startsUs) {
            this.init = init;
            this.startsUs = startsUs;
        }

        int count() {
            return startsUs.length - 1;
        }

        long endUs() {
            return startsUs[startsUs.length - 1];
        }

        /** The piece at us (the first or last where it lies before or past them) */
        int pieceAt(long us) {
            int low = 0;
            int high = count() - 1;
            while (low < high) {
                int mid = (low + high + 1) >>> 1;
                if (startsUs[mid] <= us) {
                    low = mid;
                } else {
                    high = mid - 1;
                }
            }
            return low;
        }

        /** The pieces' starts alone (the keyframes the page lands a jump on) */
        long[] starts() {
            long[] out = new long[count()];
            System.arraycopy(startsUs, 0, out, 0, out.length);
            return out;
        }
    }

    /** f's index as read (null: not yet) */
    Index indexed(Sent f) {
        return indexes.get(f);
    }

    /** f's index, its init piece asked for it once */
    Index index(Sent f) throws IOException {
        Index had = indexes.get(f);
        if (had != null) {
            return had;
        }
        Piece piece = open(f, 0, null);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = piece.read(buffer, 0, buffer.length)) > 0) {
                all.write(buffer, 0, read);
            }
        } finally {
            piece.close();
        }
        byte[] init = all.toByteArray();
        Index made = new Index(init, startsOf(init));
        indexes.put(f, made);
        return made;
    }

    /** An init piece that names no pieces as they are read here: a file the player cannot read */
    static final class Unreadable extends IOException {
        Unreadable(String why) {
            super(why);
        }
    }

    /** The pieces' starts (us) an init piece names: "Segment-Durations-Ms: 9984(r=47),6803," (a length repeated r more
     * times), as many as its Segment-Count says where it says one */
    static long[] startsOf(byte[] init) throws IOException {
        String text = new String(init, StandardCharsets.ISO_8859_1);
        Matcher durations = DURATIONS.matcher(text);
        if (!durations.find()) {
            throw new Unreadable("a protected format's init piece names no piece lengths");
        }
        Matcher count = COUNT.matcher(text);
        int most = count.find() ? Integer.parseInt(count.group(1)) : Integer.MAX_VALUE;
        List<Long> lengths = new ArrayList<>();
        for (String part : durations.group(1).split(",")) {
            if (part.isEmpty() || lengths.size() >= most) {
                continue;
            }
            int r = part.indexOf("(r=");
            try {
                long ms = Long.parseLong(r < 0 ? part : part.substring(0, r));
                int times = r < 0 ? 1 : 1 + Integer.parseInt(part.substring(r + 3, part.indexOf(')', r)));
                for (int i = 0; i < times && lengths.size() < most; i++) {
                    lengths.add(ms);
                }
            } catch (RuntimeException e) {
                // (the list ends where what follows it is no length)
                break;
            }
        }
        if (lengths.isEmpty() || most != Integer.MAX_VALUE && lengths.size() != most) {
            throw new Unreadable("a protected format's init piece names " + lengths.size() + " piece lengths of " + most);
        }
        long[] starts = new long[lengths.size() + 1];
        for (int i = 0; i < lengths.size(); i++) {
            starts[i + 1] = starts[i] + lengths.get(i) * 1000;
        }
        return starts;
    }

    /** A request's answer: waited for, its media come, or held */
    private static final int WAITING = 0;
    private static final int CAME = 1;
    private static final int HELD = 2;

    /** A request held by the server (asked again) */
    private static final class Held extends IOException {
        Held() {
            super("held");
        }
    }

    /** A piece on its way: its answer read up to its media, which read() gives on (the parts after it too) */
    static final class Piece {
        private final Net.Http http;
        private final InputStream in;
        private final byte[] scratch = new byte[8192];
        /** What is left of the media part being read (bytes) */
        private long left;
        private boolean ended;

        Piece(Net.Http http, InputStream in) {
            this.http = http;
            this.in = in;
        }

        /** Reads up to the next media part's bytes (false: the answer ended first) */
        boolean next() throws IOException {
            for (;;) {
                long type = Wire.number(in);
                if (type < 0) {
                    ended = true;
                    return false;
                }
                long size = Wire.number(in);
                if (size < 0) {
                    throw new Wire.Ended("answer cut in a part's size");
                }
                // (media: its first byte the header's id, then the piece's bytes)
                if (type == Wire.MEDIA && size > 1) {
                    // (the header's id)
                    if (in.read() < 0) {
                        throw new Wire.Ended("answer cut in a part");
                    }
                    left = size - 1;
                    return true;
                }
                Wire.skip(in, size, scratch);
            }
        }

        /** Reads past the piece's next n bytes (a load resumed within it) */
        void skip(long n) throws IOException {
            while (n > 0) {
                int read = read(scratch, 0, (int) Math.min(scratch.length, n));
                if (read < 0) {
                    return;
                }
                n -= read;
            }
        }

        /** The piece's next bytes (-1: all read) */
        int read(byte[] buffer, int offset, int length) throws IOException {
            while (left == 0) {
                if (ended || !next()) {
                    return -1;
                }
            }
            int read = in.read(buffer, offset, (int) Math.min(length, left));
            if (read < 0) {
                throw new Wire.Ended("answer cut in a part");
            }
            left -= read;
            return read;
        }

        void close() {
            Net.end(http);
        }
    }

    /** Piece sq of f (0: its init piece), read up to its first media; asked again while the server holds it. by: the
     * source asking (let go: asked no more) */
    Piece open(Sent f, int sq, Source by) throws IOException {
        long first = SystemClock.elapsedRealtime();
        for (;;) {
            try {
                return once(f, sq, by);
            } catch (Held held) {
                long now = SystemClock.elapsedRealtime();
                if (now - first >= HOLD_MAX_MS) {
                    throw new IOException("a protected piece held for " + HOLD_MAX_MS + " ms");
                }
                // (asked again once the hold may be over: from HOLD_FROM_MS after the reply, then each HELD_MS)
                long wait = replyAt + HOLD_FROM_MS - now;
                if (wait > 0) {
                    try {
                        Thread.sleep(wait);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new InterruptedIOException("let go");
                    }
                }
            }
        }
    }

    /** Whether the video or the source asking was let go: nothing more is asked for it */
    private boolean letGo(Source by) {
        return closed || by != null && by.cut;
    }

    private Piece once(Sent f, int sq, Source by) throws IOException {
        for (;;) {
            if (letGo(by)) {
                throw new InterruptedIOException("let go");
            }
            String asked = Net.on(f.url);
            Net.Http http = Net.to(asked + asks + "&sq=" + sq + "&rn=" + rn.incrementAndGet() + "&rbuf=0&ump=1&srfvp=1", agent, false);
            http.post(BODY);
            // (named before it is sent, and looked at again after: a cut meanwhile found the one before, or none)
            if (by != null) {
                by.http = http;
                if (letGo(by)) {
                    Net.end(http);
                    throw new InterruptedIOException("let go");
                }
            }
            // (held: some bytes and no media within HELD_MS; decided once, by the look or by the media's coming)
            AtomicLong got = new AtomicLong();
            AtomicInteger state = new AtomicInteger(WAITING);
            ScheduledFuture<?> watch = WATCH.schedule(() -> {
                long n = got.get();
                if (n > 0 && n <= HELD_BYTES && state.compareAndSet(WAITING, HELD)) {
                    Net.cut(http, false);
                }
            }, HELD_MS, TimeUnit.MILLISECONDS);
            boolean kept = false;
            try {
                int status = http.status();
                if (status < 200 || status >= 300) {
                    throw new HttpDataSource.InvalidResponseCodeException(status, http.message(), null, http.headers(),
                            new DataSpec(Uri.parse(asked)), new byte[0]);
                }
                Piece piece = new Piece(http, counted(http.body(), got));
                if (!piece.next()) {
                    throw new IOException("protected piece " + sq + ": no media in the answer");
                }
                if (!state.compareAndSet(WAITING, CAME)) {
                    throw new Held();
                }
                kept = true;
                return piece;
            } catch (IOException e) {
                if (state.get() == HELD) {
                    throw new Held();
                }
                if (letGo(by)) {
                    throw new InterruptedIOException("let go");
                }
                IOException told = Net.failed(asked, e, true);
                if (!(told instanceof Net.Moved)) {
                    throw told;
                }
                // (its network passed over: asked of the next at once)
            } finally {
                watch.cancel(false);
                if (!kept) {
                    Net.end(http);
                }
            }
        }
    }

    /** in, counting what is read of it into got */
    private static InputStream counted(InputStream in, AtomicLong got) {
        return new FilterInputStream(in) {
            @Override
            public int read() throws IOException {
                int b = super.read();
                if (b >= 0) {
                    got.incrementAndGet();
                }
                return b;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                int n = super.read(buffer, offset, length);
                if (n > 0) {
                    got.addAndGet(n);
                }
                return n;
            }
        };
    }

    /** The player's reader of the pieces: by the format's name and the piece's number (Track's addresses); an init
     * piece from its index, read already */
    static final class Source extends BaseDataSource {
        private final Otf otf;
        private final Ranged.Table table;
        private Uri address;
        private boolean video;
        private byte[] init;
        private int at;
        private Piece piece;
        private long since;
        private long bytes;
        private boolean started;
        volatile Net.Http http;
        /** Let go from another thread: asked no more */
        volatile boolean cut;

        Source(Otf otf, Ranged.Table table) {
            super(true);
            this.otf = otf;
            this.table = table;
        }

        @Override
        public long open(DataSpec spec) throws IOException {
            address = spec.uri;
            Sent format = table.of(spec.uri);
            if (format == null) {
                throw new IOException("no format " + spec.uri);
            }
            video = format.video;
            cut = false;
            init = null;
            piece = null;
            transferInitializing(spec);
            int sq = (int) Sent.segmentOf(spec.uri);
            since = SystemClock.elapsedRealtime();
            bytes = 0;
            if (sq == 0) {
                init = otf.index(format).init;
                at = (int) Math.min(init.length, spec.position);
            } else {
                piece = otf.open(format, sq, this);
                piece.skip(spec.position);
            }
            started = true;
            transferStarted(spec);
            return C.LENGTH_UNSET;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            int read;
            if (init != null) {
                read = Math.min(length, init.length - at);
                if (read <= 0) {
                    return C.RESULT_END_OF_INPUT;
                }
                System.arraycopy(init, at, buffer, offset, read);
                at += read;
            } else {
                read = piece.read(buffer, offset, length);
                if (read < 0) {
                    return C.RESULT_END_OF_INPUT;
                }
            }
            bytes += read;
            bytesTransferred(read);
            return read;
        }

        @Override
        public Uri getUri() {
            return address;
        }

        @Override
        public void close() {
            cut = true;
            Net.cut(http, false);
            if (piece != null) {
                piece.close();
                piece = null;
                if (video) {
                    table.loaded(bytes, SystemClock.elapsedRealtime() - since);
                }
            }
            init = null;
            http = null;
            if (started) {
                started = false;
                transferEnded();
            }
        }
    }

    /** f as the player takes it: its init piece, then its pieces at the places its index names (as Numbered's
     * Moving: the index is the representation's own) */
    Representation track(Format format, Sent f) {
        return new Track(format, f, indexes.get(f));
    }

    private static final class Track extends Representation.MultiSegmentRepresentation {
        private final Sent sent;
        private final Index index;

        Track(Format format, Sent sent, Index index) {
            // (a segment base whose only use is the init piece's name: the index is this one's)
            super(0, format, Collections.singletonList(new BaseUrl(sent.address())), new SegmentBase.SegmentTemplate(
                    new RangedUri(sent.address(0), 0, C.LENGTH_UNSET), 1, 0, 0, C.INDEX_UNSET, 1, null, 0, null, UrlTemplate.compile("x"), 0, 0),
                    null, Collections.emptyList(), Collections.emptyList());
            this.sent = sent;
            this.index = index;
        }

        @Override
        public RangedUri getIndexUri() {
            return null;
        }

        @Override
        public DashSegmentIndex getIndex() {
            return this;
        }

        @Override
        public String getCacheKey() {
            return null;
        }

        /** (piece m is sq m + 1: 0 is the init piece) */
        @Override
        public RangedUri getSegmentUrl(long m) {
            return new RangedUri(sent.address(m + 1), 0, C.LENGTH_UNSET);
        }

        @Override
        public long getSegmentNum(long timeUs, long periodUs) {
            return index.pieceAt(timeUs);
        }

        @Override
        public long getTimeUs(long m) {
            return index.startsUs[(int) m];
        }

        @Override
        public long getDurationUs(long m, long periodUs) {
            return index.startsUs[(int) m + 1] - index.startsUs[(int) m];
        }

        @Override
        public long getFirstSegmentNum() {
            return 0;
        }

        @Override
        public long getFirstAvailableSegmentNum(long periodUs, long nowUs) {
            return 0;
        }

        @Override
        public long getSegmentCount(long periodUs) {
            return index.count();
        }

        @Override
        public long getAvailableSegmentCount(long periodUs, long nowUs) {
            return index.count();
        }

        @Override
        public long getNextSegmentAvailableTimeUs(long periodUs, long nowUs) {
            return C.TIME_UNSET;
        }

        @Override
        public boolean isExplicit() {
            return true;
        }
    }

    /** No licence: YouTube's licence service refused it (refused: never asked again), or it did not come (the service
     * not answering or failing with its own trouble, the page not answering: the line's or YouTube's, asked again,
     * told to the page as the network's: NativeVideo.why) */
    static final class NoLicence extends IOException {
        final boolean refused;

        NoLicence(boolean refused, String why) {
            super(why);
            this.refused = refused;
        }
    }

    /** Asks the page for a licence (or the key system's request for its service certificate): the request's bytes,
     * the answer's (the page asks YouTube's licence service as the account: native.ts licence) */
    interface Asker {
        byte[] ask(byte[] request) throws IOException;
    }

    /** The key system's requests: licences through the page (Asker); the device's own provisioning, where the key
     * system asks for it (a device that has not been provisioned yet: an emulator), of Google's provisioning server
     * at the address the key system names, as Media3's own callback asks it */
    static final class Licences implements MediaDrmCallback {
        private final Asker asker;

        Licences(Asker asker) {
            this.asker = asker;
        }

        /** (as Chrome asks it: an empty JSON POST, named as Widevine's own; the web view's name and a body of another
         * type are answered HTTP 400, seen 2026-12-01 on the emulator) */
        @Override
        public MediaDrmCallback.Response executeProvisionRequest(UUID uuid, ExoMediaDrm.ProvisionRequest request) throws MediaDrmCallbackException {
            String url = request.getDefaultUrl() + "&signedRequest=" + Util.fromUtf8Bytes(request.getData());
            Request asked = new Request.Builder().url(url).header("User-Agent", "Widevine CDM v1.0")
                    .post(RequestBody.create(new byte[0], MediaType.get("application/json"))).build();
            try (okhttp3.Response answer = Net.client().newCall(asked).execute()) {
                if (!answer.isSuccessful()) {
                    throw new IOException("provisioning answered HTTP " + answer.code());
                }
                return new MediaDrmCallback.Response(answer.body().bytes());
            } catch (IOException e) {
                throw new MediaDrmCallbackException(new DataSpec(Uri.parse(url)), Uri.parse(url), Collections.emptyMap(), 0, e);
            }
        }

        @Override
        public MediaDrmCallback.Response executeKeyRequest(UUID uuid, ExoMediaDrm.KeyRequest request) throws MediaDrmCallbackException {
            try {
                return new MediaDrmCallback.Response(asker.ask(request.getData()));
            } catch (IOException e) {
                Uri none = Uri.parse("meetube://licence");
                throw new MediaDrmCallbackException(new DataSpec(none), none, Collections.emptyMap(), 0, e);
            }
        }
    }
}
