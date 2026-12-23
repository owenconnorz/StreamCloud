package com.newtube.mobile.downloads;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMuxer;
import android.net.ConnectivityManager;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SponsorBlockOffline;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.youtubeapi.service.YouTubeMediaItemService;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.Media3SourceFactory;
import com.newtube.mobile.player.MediaHttpClient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLongArray;

import okhttp3.OkHttpClient;
import okhttp3.Protocol;

/**
 * Runs one {@link DownloadItem} to completion on the service's worker thread: fetch the parts,
 * fetch the thumbnail, mux, publish. Progress lands on the item and goes out through the
 * registry; the service turns it into the notification.
 */
public final class DownloadJob {
    private static final String TAG = DownloadJob.class.getSimpleName();

    interface Listener {
        void onProgress(DownloadItem item);
    }

    private final Context mContext;
    private final DownloadItem mItem;
    private final DownloadRegistry mRegistry;
    private final DownloadStorage mStorage;
    private final StreamFetcher mFetcher;
    private final Listener mListener;
    private long mLastNotifyMs;
    /** Where a part download's files start in their streams (issue #241), for the mux. */
    private long mVideoPartStartMs;
    private long mAudioPartStartMs;

    DownloadJob(Context context, DownloadItem item, DownloadRegistry registry, Listener listener) {
        mContext = context.getApplicationContext();
        mItem = item;
        mRegistry = registry;
        mStorage = new DownloadStorage(mContext);
        mFetcher = new StreamFetcher(downloadClient(), Media3SourceFactory.MEDIA_USER_AGENT);
        mFetcher.setMaxWorkers(maxWorkers(mContext));
        mListener = listener;
    }

    /**
     * The media client on HTTP/1.1: over HTTP/2 OkHttp puts every parallel range on ONE socket,
     * which shares one congestion window and gains little on a lossy link. Its own Address, so
     * the player's pooled connections are untouched.
     */
    private static OkHttpClient downloadClient() {
        return MediaHttpClient.create(OkHttpManager.instance().getClient()).newBuilder()
                .protocols(Collections.singletonList(Protocol.HTTP_1_1))
                .build();
    }

    /** Connections per stream: fewer on a metered network, a low-RAM phone or in battery saver. */
    static int maxWorkers(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if ((am != null && am.isLowRamDevice()) || (pm != null && pm.isPowerSaveMode())) {
            return 2;
        }
        return cm != null && cm.isActiveNetworkMetered() ? 4 : 6;
    }

    void run() {
        mItem.state = DownloadItem.STATE_DOWNLOADING;
        mItem.error = null;
        mRegistry.notifyChanged();

        File videoPart = mItem.isAudioOnly() ? null : new File(DownloadRegistry.partsDir(mContext), mItem.id + ".video");
        File audioPart = mItem.audioItag != null ? new File(DownloadRegistry.partsDir(mContext), mItem.id + ".audio") : null;

        long startMs = SystemClock.elapsedRealtime();
        long fetchedMs = startMs;
        // Off the critical path: the card can show the thumbnail a moment later, the bytes can't wait.
        Future<?> thumbnail = ParallelFetch.POOL.submit(this::fetchThumbnail);
        if (!mItem.isAudioOnly()) { // issue #366: its SponsorBlock skips, for playing it offline
            ParallelFetch.POOL.submit(() -> SponsorBlockOffline.save(mContext, mItem.videoId));
        }
        try {
            fetchParts(videoPart, audioPart);
            if (mItem.cancelRequested) {
                throw new StreamFetcher.CancelledException();
            }
            fetchedMs = SystemClock.elapsedRealtime();
            if (mItem.isAudioOnly() && DownloadFolder.embedsCover(mContext)) {
                await(thumbnail); // it goes into the file
            }
            publish(videoPart, audioPart);
            long doneMs = SystemClock.elapsedRealtime();
            NetPath.log("download timing video=" + mItem.videoId + " fetch=" + (fetchedMs - startMs)
                    + "ms mux=" + (doneMs - fetchedMs) + "ms total=" + (doneMs - startMs)
                    + "ms bytes=" + mItem.bytesTotal + " workers=" + maxWorkers(mContext));
            mItem.state = DownloadItem.STATE_DONE;
            mItem.error = null;
            retirePreviousCopies();
            deleteParts(videoPart, audioPart);
        } catch (StreamFetcher.CancelledException e) {
            if (mItem.cancelRequested) {
                deleteParts(videoPart, audioPart);
                mRegistry.remove(mItem);
                return;
            }
            // Paused: the parts stay, and Resume appends to them.
            mItem.state = DownloadItem.STATE_PAUSED;
        } catch (StreamFetcher.UrlRefusedException e) {
            Log.w(TAG, "download refused: " + e);
            fail(mContext.getString(R.string.mobile_download_error_link));
        } catch (IOException e) {
            Log.w(TAG, "download failed: " + e);
            fail(reason(e));
        } catch (RuntimeException e) {
            Log.e(TAG, "download crashed", e);
            fail(reason(e));
        }

        await(thumbnail); // thumbPath lands before the final save
        mRegistry.notifyChanged();
    }

    private static void await(Future<?> task) {
        try {
            task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException ignored) {
        }
    }

    /**
     * Issue #317: what went wrong, not only that it did - full storage says so, and anything else
     * carries its cause in brackets, so a screenshot is enough to tell why.
     */
    private String reason(Throwable e) {
        Throwable root = e;
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = String.valueOf(t.getMessage());
            if (m.contains("ENOSPC") || m.contains("No space left")) {
                return mContext.getString(R.string.mobile_download_error_space);
            }
            root = t;
        }
        String detail = root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
        if (detail.length() > 80) detail = detail.substring(0, 80) + "…";
        return mContext.getString(mItem.state == DownloadItem.STATE_PROCESSING
                ? R.string.mobile_download_error_save : R.string.mobile_download_error_detail, detail);
    }

    private void fail(String message) {
        mItem.state = DownloadItem.STATE_FAILED;
        mItem.error = message;
    }

    // ---------------------------------------------------------------------------------
    // Fetch
    // ---------------------------------------------------------------------------------

    private void fetchThumbnail() {
        if (mItem.thumbPath != null && new File(mItem.thumbPath).exists()) {
            return;
        }
        if (mItem.thumbUrl == null) {
            return;
        }
        if ((mItem.song || mItem.isAudioOnly()) && fetchBigCover(mFetcher, mContext, mItem)) return;
        File thumb = new File(DownloadRegistry.dir(mContext), mItem.id + ".jpg");
        if (mFetcher.fetchSmall(mItem.thumbUrl, thumb) != null) {
            mItem.thumbPath = thumb.getAbsolutePath();
        }
    }

    /**
     * A song's cover fills the player's width, so it is kept big: the card's 480x360 thumbnail, cropped
     * to a square, was 270 pixels stretched over the screen and looked blurred offline. Any audio
     * file's too: it goes into the file ({@link #tags}).
     */
    private static boolean fetchBigCover(StreamFetcher fetcher, Context context, DownloadItem item) {
        String url = item.thumbUrl;
        if (url == null) return false;
        File thumb = new File(DownloadRegistry.dir(context), item.id + "-big.jpg");
        boolean got;
        if (url.contains("i.ytimg.com/vi/") && item.videoId != null) { // many songs have no maxresdefault
            String base = "https://i.ytimg.com/vi/" + item.videoId + "/";
            got = fetcher.fetchSmall(base + "maxresdefault.jpg", thumb) != null
                    || fetcher.fetchSmall(base + "sddefault.jpg", thumb) != null;
        } else {
            String big = url.replaceAll("=w\\d+-h\\d+", "=w1200-h1200");
            got = !big.equals(url) && fetcher.fetchSmall(big, thumb) != null;
        }
        if (!got) return false;
        String old = item.thumbPath;
        item.thumbPath = thumb.getAbsolutePath();
        //noinspection ResultOfMethodCallIgnored
        if (old != null && !old.equals(item.thumbPath)) new File(old).delete();
        return true;
    }

    /** A song downloaded before covers were kept big gets its big one, once, in the background. */
    public static void upgradeCover(Context context, DownloadItem item) {
        if (!item.song || item.thumbPath == null || item.thumbPath.endsWith("-big.jpg") || !UPGRADING.add(item.id)) return;
        Context app = context.getApplicationContext();
        ParallelFetch.POOL.submit(() -> {
            if (fetchBigCover(new StreamFetcher(downloadClient(), Media3SourceFactory.MEDIA_USER_AGENT), app, item)) {
                DownloadRegistry.instance(app).notifyChanged();
            }
        });
    }

    private static final java.util.Set<String> UPGRADING = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Client routes to walk when googlevideo refuses the links, like the player's remint loop. */
    private static final int MAX_ROUTE_ATTEMPTS = 4;

    private void fetchParts(@Nullable File videoPart, @Nullable File audioPart) throws IOException {
        // The URLs from the enqueue moment serve a fresh job; a Retry (or a link the server
        // meanwhile refused) resolves the same itags again from a fresh format info.
        if (mItem.videoUrl == null && mItem.audioUrl == null) {
            resolveUrls(videoPart, audioPart);
        } else if (mItem.audioUrl != null) {
            NetPath.log("download audio enqueue video=" + mItem.videoId + " itag=" + mItem.audioItag
                    + " track=" + mItem.audioTrack);
        }

        for (int attempt = 1; ; attempt++) {
            try {
                fetchPartsOnce(videoPart, audioPart);
                return;
            } catch (StreamFetcher.UrlRefusedException refused) {
                if (attempt >= MAX_ROUTE_ATTEMPTS) {
                    throw refused;
                }
                // A media 403 is the ordinary fate of one /player client's links (the TV routes
                // without a PO token, measured on the Pixel: the player itself gets it and
                // recovers). Do exactly what ErrorFixerController does: quarantine the route,
                // rotate the client, mint fresh links for the same itags.
                Log.w(TAG, "links refused (route " + attempt + "/" + MAX_ROUTE_ATTEMPTS + "), rotating client: " + refused);
                NetPath.log("download route-refused attempt=" + attempt + " video=" + mItem.videoId);
                // Blame the client that served THIS item's links, not whatever the player or a
                // preload resolved last (netbench audit C-12). One job at a time: anchor and mark
                // must not interleave with another running download's.
                synchronized (DownloadJob.class) {
                    VideoInfoService.instance().anchorRouteToVideo(mItem.videoId);
                    VideoInfoService.instance().markCurrentPlaybackRouteForbidden();
                    YouTubeServiceManager.instance().applyNoPlaybackFix();
                }
                resolveUrls(videoPart, audioPart);
            }
        }
    }

    private void fetchPartsOnce(@Nullable File videoPart, @Nullable File audioPart) throws IOException {
        // Issue #241: a part of the video fetches only the fragments that cover it.
        ClipRanges.Plan videoPlan = videoPart != null
                ? clipPlan(mItem.videoUrl, mItem.videoInit, mItem.videoIndex, mItem.clipStartMs, mItem.clipEndMs) : null;
        // The audio covers the video's fragments, not just the part: the cut starts on a keyframe up
        // to a fragment early, and audio fragments start elsewhere, so a narrower plan began after it.
        ClipRanges.Plan audioPlan = audioPart != null ? clipPlan(mItem.audioUrl, mItem.audioInit, mItem.audioIndex,
                videoPlan != null ? videoPlan.startMs : mItem.clipStartMs,
                videoPlan != null ? videoPlan.endMs : mItem.clipEndMs) : null;
        mVideoPartStartMs = videoPlan != null ? videoPlan.startMs : 0;
        mAudioPartStartMs = audioPlan != null ? audioPlan.startMs : 0;
        long videoLen = videoPlan != null ? videoPlan.fileLength() : mItem.videoLength;
        long audioLen = audioPlan != null ? audioPlan.fileLength() : mItem.audioLength;
        long total = videoLen > 0 && (audioPart == null || audioLen > 0) ? videoLen + Math.max(0, audioLen) : -1;
        if (total > 0) {
            mItem.bytesTotal = total;
        }

        if (videoPart != null && mItem.videoUrl == null) {
            throw new IOException("no video link");
        }
        if (audioPart != null && mItem.audioUrl == null) {
            throw new IOException("no audio link");
        }

        // Video and audio at the same time: the job takes as long as the bigger one, not both.
        // Either failing stops the other at its next progress tick (stop), and the real cause wins
        // over the other's CancelledException.
        AtomicLongArray done = new AtomicLongArray(2);
        AtomicBoolean stop = new AtomicBoolean();
        Future<?> audioTask = null;
        if (audioPart != null) {
            String audioUrl = mItem.audioUrl;
            long audioShift = startPart(audioPart, audioPlan);
            Callable<Void> fetchAudio = () -> {
                try {
                    // Synced before any byte: what the part holds must survive a process death.
                    DownloadOptions.writeAudioPartTrack(audioPart, mItem.audioTrack);
                    mFetcher.fetch(audioUrl, audioPart, audioLen, audioShift, (fileBytes, streamTotal) -> {
                        done.set(1, fileBytes);
                        return !stop.get() && report(done.get(0) + done.get(1));
                    });
                    done.set(1, audioPart.length());
                    return null;
                } catch (IOException | RuntimeException e) {
                    stop.set(true);
                    throw e;
                }
            };
            if (videoPart != null) {
                audioTask = ParallelFetch.POOL.submit(fetchAudio);
            } else {
                runInline(fetchAudio);
            }
        }
        IOException failure = null;
        if (videoPart != null) {
            try {
                mFetcher.fetch(mItem.videoUrl, videoPart, videoLen, startPart(videoPart, videoPlan), (fileBytes, streamTotal) -> {
                    done.set(0, fileBytes);
                    return !stop.get() && report(done.get(0) + done.get(1));
                });
                done.set(0, videoPart.length());
            } catch (IOException | RuntimeException e) {
                // Never leave before the audio task ends: a retry must not race it on the same file.
                stop.set(true);
                failure = e instanceof IOException ? (IOException) e : new IOException("video fetch crashed", e);
            }
        }
        if (audioTask != null) {
            try {
                audioTask.get();
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (failure == null || failure instanceof StreamFetcher.CancelledException) {
                    failure = cause instanceof IOException ? (IOException) cause : new IOException(cause);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stop.set(true);
                if (failure == null) failure = new StreamFetcher.CancelledException();
            }
        }
        if (failure != null) {
            throw failure;
        }
        report(done.get(0) + done.get(1));
    }

    private static void runInline(Callable<Void> task) throws IOException {
        try {
            task.call();
        } catch (IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    /**
     * The fragments of a part download, or null to fetch the stream whole: not a part, a WebM or
     * progressive stream (no sidx), or an index that does not read.
     */
    @Nullable
    private ClipRanges.Plan clipPlan(@Nullable String url, @Nullable String init, @Nullable String index,
                                     long startMs, long endMs) throws IOException {
        long[] initRange = ClipRanges.range(init);
        long[] indexRange = ClipRanges.range(index);
        if (!mItem.isClip() || url == null || initRange == null || indexRange == null
                || initRange[0] != 0 || indexRange[1] > 1024 * 1024) {
            return null;
        }
        byte[] head = mFetcher.fetchBytes(url, 0, indexRange[1]);
        ClipRanges.Plan plan = ClipRanges.plan(head, (int) initRange[1], (int) indexRange[0], startMs, endMs);
        NetPath.log("download part-plan video=" + mItem.videoId + " ok=" + (plan != null)
                + (plan != null ? " bytes=" + plan.fileLength() : ""));
        return plan;
    }

    /** Writes a part plan's header unless the file already holds it; the shift for the rest. */
    private static long startPart(File part, @Nullable ClipRanges.Plan plan) throws IOException {
        if (plan == null) {
            return 0;
        }
        ParallelFetch.dropIfStale(part, plan.fileLength()); // chunks recorded for another plan: start over
        if (!part.exists() || part.length() < plan.header.length || part.length() > plan.fileLength()) {
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(part, false)) {
                out.write(plan.header);
            }
        }
        return plan.from - plan.header.length;
    }

    private synchronized boolean report(long bytesDone) {
        mItem.bytesDone = bytesDone;
        long now = System.currentTimeMillis();
        mItem.sampleSpeed(now);
        if (now - mLastNotifyMs >= 500) {
            mLastNotifyMs = now;
            mRegistry.notifyChanged();
            mListener.onProgress(mItem);
        }
        return !mItem.cancelRequested && !mItem.pauseRequested;
    }

    /**
     * Fresh links for the itags this item was created with. A part file kept from an earlier
     * attempt is only resumed when it provably holds a prefix of the stream just resolved:
     * {@link StreamFetcher#fetch} appends from the file's length, so bytes of another language
     * variant (an item saved before the track was recorded, or a variant that vanished and fell
     * back to the original) would be spliced with the new stream, or skip the fetch outright
     * when the stale part is already longer.
     */
    private void resolveUrls(@Nullable File videoPart, @Nullable File audioPart) throws IOException {
        MediaItemFormatInfo info;
        try {
            info = YouTubeMediaItemService.instance()
                    .getFormatInfoObserve(mItem.videoId).blockingFirst();
        } catch (RuntimeException e) {
            throw new IOException("format info unavailable: " + e.getMessage(), e);
        }
        if (info == null || info.isUnplayable()) {
            throw new IOException("video unavailable");
        }

        MediaFormat video = mItem.videoItag != null ? findByItag(info.getAdaptiveFormats(), mItem.videoItag) : null;
        if (video == null && mItem.videoItag != null) {
            video = findByItag(info.getUrlFormats(), mItem.videoItag);
        }
        // Not findByItag: every language variant of a dubbed video shares the audio itag, and
        // the first one listed is often an auto-dub (issue #29). Same language as the picker chose.
        MediaFormat audio = mItem.audioItag != null
                ? DownloadOptions.pickAudio(info.getAdaptiveFormats(), mItem.audioItag, mItem.audioTrack) : null;

        if (mItem.videoItag != null && video == null) {
            throw new StreamFetcher.UrlRefusedException(0);
        }
        if (mItem.audioItag != null && audio == null) {
            throw new StreamFetcher.UrlRefusedException(0);
        }

        mItem.videoUrl = video != null ? video.getUrl() : null;
        mItem.audioUrl = audio != null ? audio.getUrl() : null;
        long videoLength = DownloadOptions.lengthOf(video);
        long audioLength = DownloadOptions.lengthOf(audio);
        String resolvedTrack = DownloadOptions.audioTrackKey(audio);

        if (videoPart != null && DownloadOptions.mustRestartPart(lengthOfPart(videoPart), videoLength)) {
            NetPath.log("download part-reset video=" + mItem.videoId + " part=video bytes=" + videoPart.length());
            deletePart(videoPart);
        }
        // The part's identity is its sidecar (written by fetchPartsOnce), not mItem.audioTrack:
        // the registry write is async and may not land before a process death.
        if (audioPart != null && audio != null
                && DownloadOptions.mustRestartAudioPart(audioPart, resolvedTrack, audioLength)) {
            NetPath.log("download part-reset video=" + mItem.videoId + " part=audio bytes=" + audioPart.length()
                    + " stored=" + DownloadOptions.readAudioPartTrack(audioPart) + " resolved=" + resolvedTrack);
            deletePart(audioPart);
        }
        if (resolvedTrack != null && !resolvedTrack.equals(mItem.audioTrack)) {
            mItem.audioTrack = resolvedTrack;
            mRegistry.notifyChanged();
        }
        if (audio != null) {
            MediaFormat firstByItag = findByItag(info.getAdaptiveFormats(), mItem.audioItag);
            NetPath.log("download audio resolve video=" + mItem.videoId + " itag=" + audio.getITag()
                    + " lang=" + audio.getLanguage() + " track=" + audio.getAudioTrackId()
                    + " wanted=" + mItem.audioTrack
                    + " firstByItag=" + (firstByItag != null ? firstByItag.getLanguage() : null));
        }
        mItem.videoLength = videoLength;
        mItem.audioLength = audioLength;
        mItem.setRanges(video, audio);
    }

    private static long lengthOfPart(File part) {
        return part.exists() ? part.length() : 0;
    }

    private static void deletePart(File part) {
        ParallelFetch.reset(part);
        //noinspection ResultOfMethodCallIgnored
        DownloadOptions.audioIdFile(part).delete();
    }

    @Nullable
    private static MediaFormat findByItag(@Nullable List<MediaFormat> formats, String itag) {
        if (formats == null) {
            return null;
        }
        for (MediaFormat format : formats) {
            if (itag.equals(format.getITag()) && format.getUrl() != null) {
                return format;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------
    // Publish
    // ---------------------------------------------------------------------------------

    private void publish(@Nullable File videoPart, @Nullable File audioPart) throws IOException {
        mItem.state = DownloadItem.STATE_PROCESSING;
        mRegistry.notifyChanged();
        mListener.onProgress(mItem);

        // Issue #317: the finished file is about the parts' size; without room for it the muxer
        // fails late with nothing to show for it, so say so before it starts.
        long needed = (videoPart != null ? videoPart.length() : 0) + (audioPart != null ? audioPart.length() : 0);
        if (DownloadFolder.get(mContext, mItem.isAudioOnly()) == null
                && DownloadRegistry.partsDir(mContext).getUsableSpace() < needed + (16L << 20)) {
            throw new IOException("ENOSPC: " + needed + " bytes needed");
        }

        // MEETUBE(4k-download): VP9 + Opus parts (1440p and up) can only go into WebM.
        boolean webm = DownloadOptions.isWebmFile(videoPart);
        // MEETUBE(issue #665): MeeTube's audio downloads in MP3 when Settings ask for it; MeeTune's songs stay M4A.
        int mp3Kbps = mItem.isAudioOnly() && !mItem.song && audioPart != null ? DownloadFolder.mp3Kbps(mContext) : 0;
        String fileName = DownloadOptions.fileNameFor(mItem.isClip() ? mItem.title + " ("
                        + DownloadOptions.clipLabel(mItem.clipStartMs, mItem.clipEndMs).replace(':', '.') + ")"
                        : mItem.title, mItem.videoId,
                mp3Kbps > 0 ? "mp3" : mItem.isAudioOnly() ? "m4a" : webm ? "webm" : "mp4");
        DownloadStorage.Target target = mStorage.create(fileName, mItem.isAudioOnly(), mimeOf(fileName));
        MediaMuxer muxer = null;
        try {
            long durationMs = mp3Kbps > 0 ? mp3(audioPart, mp3Kbps, target) : fastJoin(videoPart, audioPart, webm, target);
            if (durationMs < 0) {
                muxer = mStorage.openMuxer(target, webm);
                durationMs = MediaMuxHelper.mux(videoPart, audioPart, muxer,
                        mItem.clipStartMs * 1000, mItem.clipEndMs * 1000, mVideoPartStartMs * 1000, mAudioPartStartMs * 1000,
                        (timeUs, durationUs) -> !mItem.cancelRequested);
                muxer.release();
                muxer = null;
            }
            mStorage.commit(target);
            mItem.durationMs = durationMs;
            mItem.outputUri = target.uri.toString();
            mItem.fileName = fileName;
            long size = mStorage.sizeOf(mItem.outputUri);
            if (size > 0) {
                mItem.bytesTotal = size;
                mItem.bytesDone = size;
            }
        } catch (IOException | RuntimeException e) {
            if (muxer != null) {
                try {
                    muxer.release();
                } catch (RuntimeException ignored) {
                }
            }
            mStorage.abandon(target);
            if (mItem.cancelRequested) {
                throw new StreamFetcher.CancelledException();
            }
            throw e instanceof IOException ? (IOException) e : new IOException("mux failed", e);
        }
    }

    /** MEETUBE(issue #556): the title, artist and cover an audio file carries; null when switched off or a video. */
    @Nullable
    private byte[] tags() {
        if (!mItem.isAudioOnly() || !DownloadFolder.embedsCover(mContext)) {
            return null;
        }
        String artist = mItem.author != null ? mItem.author.replaceFirst(" - Topic$", "") : null;
        return FastJoin.tags(mItem.title, artist, cover(mItem.thumbPath,
                mItem.song || mItem.author != null && mItem.author.endsWith(" - Topic")));
    }

    /**
     * The saved thumbnail as a JPEG without YouTube's black bars (a 4:3 one always has them), and for
     * a song the square in its middle: its cover sits there between blurred sides.
     */
    @Nullable
    private static byte[] cover(@Nullable String path, boolean square) {
        Bitmap all = path != null ? BitmapFactory.decodeFile(path) : null; // may be a WebP, which players don't read here
        if (all == null) {
            return null;
        }
        try {
            int w = all.getWidth();
            int h = w * 3 == all.getHeight() * 4 ? w * 9 / 16 : all.getHeight();
            if (square) {
                w = h = Math.min(w, h);
            }
            java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
            Bitmap cropped = Bitmap.createBitmap(all, (all.getWidth() - w) / 2, (all.getHeight() - h) / 2, w, h);
            try {
                cropped.compress(Bitmap.CompressFormat.JPEG, 90, jpeg);
            } finally {
                if (cropped != all) { // a full-size crop may be the source bitmap itself
                    cropped.recycle();
                }
            }
            return jpeg.toByteArray();
        } finally {
            all.recycle();
        }
    }

    /** The audio part re-encoded as MP3 into the target, with the tags {@link #tags()} would give an M4A. */
    private long mp3(File audioPart, int kbps, DownloadStorage.Target target) throws IOException {
        // Not closed for a descriptor: the stream does not own it, commit() closes the pfd.
        FileOutputStream stream = target.pfd != null
                ? new FileOutputStream(target.pfd.getFileDescriptor()) : new FileOutputStream(target.file);
        try {
            java.io.BufferedOutputStream out = new java.io.BufferedOutputStream(stream, 64 * 1024);
            boolean tags = DownloadFolder.embedsCover(mContext);
            String artist = mItem.author != null ? mItem.author.replaceFirst(" - Topic$", "") : null;
            long durationMs = Mp3Encoder.encode(audioPart, mItem.clipStartMs * 1000, mItem.clipEndMs * 1000,
                    mAudioPartStartMs * 1000, kbps, tags ? mItem.title : null, tags ? artist : null,
                    tags ? cover(mItem.thumbPath, mItem.author != null && mItem.author.endsWith(" - Topic")) : null,
                    out, (timeUs, durationUs) -> !mItem.cancelRequested);
            stream.getChannel().force(false);
            return durationMs;
        } finally {
            if (target.pfd == null) {
                stream.close();
            }
        }
    }

    /** {@link FastJoin} into the target; -1, with nothing written, when the parts need the muxer. */
    private long fastJoin(@Nullable File videoPart, @Nullable File audioPart, boolean webm,
                          DownloadStorage.Target target) throws IOException {
        // Not closed for a descriptor: the stream does not own it, commit() closes the pfd.
        FileOutputStream stream = target.pfd != null
                ? new FileOutputStream(target.pfd.getFileDescriptor()) : new FileOutputStream(target.file);
        try {
            FileChannel out = stream.getChannel();
            long durationMs = FastJoin.join(videoPart, audioPart, webm, mItem.clipStartMs * 1000, mItem.clipEndMs * 1000,
                    tags(), out, (bytes, total) -> !mItem.cancelRequested);
            out.force(false);
            return durationMs;
        } catch (FastJoin.Unsupported e) {
            Log.w(TAG, "join by copy refused (" + e.getMessage() + "), muxing " + mItem.videoId);
            return -1;
        } finally {
            if (target.pfd == null) {
                stream.close();
            }
        }
    }

    static String mimeOf(@Nullable String fileName) {
        if (fileName != null && fileName.endsWith(".webm")) {
            return "video/webm";
        }
        if (fileName != null && fileName.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        return fileName != null && fileName.endsWith(".m4a") ? "audio/mp4" : "video/mp4";
    }

    /** One copy per video, kind and part: a re-download replaces the earlier file. */
    private void retirePreviousCopies() {
        for (DownloadItem other : mRegistry.items()) {
            if (other != mItem && other.isDone() && other.videoId.equals(mItem.videoId) && other.kind == mItem.kind
                    && other.clipStartMs == mItem.clipStartMs && other.clipEndMs == mItem.clipEndMs) {
                mStorage.delete(other.outputUri);
                if (other.thumbPath != null) {
                    //noinspection ResultOfMethodCallIgnored
                    new File(other.thumbPath).delete();
                }
                mRegistry.remove(other);
            }
        }
    }

    private static void deleteParts(@Nullable File videoPart, @Nullable File audioPart) {
        if (videoPart != null) {
            deletePart(videoPart);
        }
        if (audioPart != null) {
            deletePart(audioPart);
        }
    }
}
