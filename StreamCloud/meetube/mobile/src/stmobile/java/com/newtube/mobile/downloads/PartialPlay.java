package com.newtube.mobile.downloads;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.FileDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(issue #619): plays what an unfinished download already has. Its parts are the video and
 * audio streams as YouTube serves them (fragmented MP4 or WebM), filled chunk by chunk; the player
 * reads each from its start up to the last whole fragment (MP4 box, WebM cluster) before the first
 * missing chunk, so it plays to there and stops cleanly instead of reading a half fragment.
 */
public final class PartialPlay {
    private static final String SCHEME = "meetube-part:";
    /** Less than this has no fragment worth playing yet. */
    private static final long MIN_BYTES = 256 * 1024;

    private PartialPlay() {
    }

    /** The {@code Video.localUri} that plays {@code item}'s parts. */
    public static String uri(DownloadItem item) {
        return SCHEME + item.id;
    }

    public static boolean is(@Nullable String uri) {
        return uri != null && uri.startsWith(SCHEME);
    }

    /** Whether the menu offers it: an unfinished download with something to play in every stream. */
    public static boolean canPlay(Context context, DownloadItem item) {
        if (item.isDone() || item.isClip()) {
            return false;
        }
        for (File part : parts(context, item)) {
            if (contiguous(part) < MIN_BYTES) {
                return false;
            }
        }
        return true;
    }

    /** The parts of the download {@code uri} names, each cut at its last whole fragment; null when none. */
    @Nullable
    public static MediaSource source(Context context, String uri) {
        DownloadItem item = DownloadRegistry.instance(context).find(uri.substring(SCHEME.length()));
        if (item == null) {
            return null;
        }
        List<MediaSource> sources = new ArrayList<>();
        for (File part : parts(context, item)) {
            long end;
            try {
                end = wholeFragments(part, contiguous(part));
            } catch (IOException e) {
                end = 0;
            }
            sources.add(new ProgressiveMediaSource.Factory(capped(end))
                    .createMediaSource(MediaItem.fromUri(Uri.fromFile(part))));
        }
        if (sources.isEmpty()) {
            return null;
        }
        return sources.size() == 1 ? sources.get(0) : new MergingMediaSource(sources.toArray(new MediaSource[0]));
    }

    private static List<File> parts(Context context, DownloadItem item) {
        File dir = DownloadRegistry.partsDir(context);
        List<File> parts = new ArrayList<>();
        if (!item.isAudioOnly()) parts.add(new File(dir, item.id + ".video")); // the same names DownloadJob writes
        if (item.audioItag != null) parts.add(new File(dir, item.id + ".audio"));
        return parts;
    }

    /** Bytes on disk from the part's start with no missing chunk among them. */
    static long contiguous(File part) {
        if (!part.isFile()) {
            return 0;
        }
        ParallelFetch.Record record = ParallelFetch.Record.read(ParallelFetch.sidecar(part));
        if (record == null) {
            return part.length(); // fetched in order, or not started in chunks yet
        }
        int missing = record.done.nextClearBit(0);
        return missing >= record.count() ? record.total : record.start(missing);
    }

    /** Where the last whole top-level MP4 box, or the last whole element in the WebM segment, ends within {@code limit}. */
    static long wholeFragments(File part, long limit) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(part, "r")) {
            if (limit < 8) {
                return 0;
            }
            if (file.readInt() != 0x1A45DFA3) { // not the EBML magic: MP4 boxes
                long pos = 0;
                while (pos + 8 <= limit) {
                    file.seek(pos);
                    long size = file.readInt() & 0xFFFFFFFFL;
                    file.readInt(); // type
                    if (size == 1 && pos + 16 <= limit) size = file.readLong();
                    if (size < 8 || pos + size > limit) break;
                    pos += size;
                }
                return pos;
            }
            file.seek(0);
            long[] element = new long[2];
            if (!element(file, limit, element)) return 0; // EBML header
            file.seek(file.getFilePointer() + element[1]);
            if (!element(file, limit, element) || element[0] != 0x18538067L) return 0; // Segment
            long pos = file.getFilePointer();
            while (element(file, limit, element) && element[1] >= 0 && file.getFilePointer() + element[1] <= limit) {
                pos = file.getFilePointer() + element[1];
                file.seek(pos);
            }
            return pos;
        }
    }

    /** Reads an EBML element's id and size (-1 when unknown) into {@code out}; false past {@code limit} or when invalid. */
    private static boolean element(RandomAccessFile file, long limit, long[] out) throws IOException {
        long id = vint(file, limit, false);
        long size = id < 0 ? -2 : vint(file, limit, true);
        out[0] = id;
        out[1] = size;
        return id >= 0 && size >= -1;
    }

    private static long vint(RandomAccessFile file, long limit, boolean stripMarker) throws IOException {
        if (file.getFilePointer() >= limit) return -2;
        int first = file.readUnsignedByte();
        int length = Integer.numberOfLeadingZeros(first) - 23;
        if (first == 0 || length > 8 || file.getFilePointer() + length - 1 > limit) return -2;
        long value = stripMarker ? first & (0xFF >> length) : first;
        boolean allOnes = value == (0xFF >> length);
        for (int i = 1; i < length; i++) {
            int b = file.readUnsignedByte();
            allOnes &= b == 0xFF;
            value = (value << 8) | b;
        }
        return stripMarker && allOnes ? -1 : value;
    }

    /** File reads that end at {@code cap}, so the extractor meets the end of input between fragments. */
    private static DataSource.Factory capped(long cap) {
        return () -> new DataSource() {
            private final FileDataSource mFile = new FileDataSource();
            private Uri mUri;
            private long mLeft;
            private boolean mOpened;

            @Override
            public void addTransferListener(TransferListener listener) {
                mFile.addTransferListener(listener);
            }

            @Override
            public long open(DataSpec spec) throws IOException {
                mUri = spec.uri;
                long available = Math.max(0, cap - spec.position);
                mLeft = spec.length == C.LENGTH_UNSET ? available : Math.min(spec.length, available);
                mOpened = mLeft > 0;
                if (mOpened) mFile.open(spec.buildUpon().setLength(mLeft).build());
                return mLeft;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                if (mLeft <= 0) return C.RESULT_END_OF_INPUT;
                int read = mFile.read(buffer, offset, (int) Math.min(length, mLeft));
                if (read > 0) mLeft -= read;
                return read;
            }

            @Nullable
            @Override
            public Uri getUri() {
                return mUri;
            }

            @Override
            public void close() throws IOException {
                if (mOpened) mFile.close();
                mOpened = false;
            }
        };
    }
}
