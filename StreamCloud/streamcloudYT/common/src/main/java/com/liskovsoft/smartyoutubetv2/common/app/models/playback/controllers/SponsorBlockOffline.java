package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import android.content.Context;

import com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment;
import com.liskovsoft.sharedutils.helpers.FileHelpers;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure;
import com.liskovsoft.smartyoutubetv2.common.prefs.SponsorBlockData;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * MEETUBE(issue #366): a downloaded video's SponsorBlock segments, saved next to it so its skips
 * and seek-bar marks still work offline. Every category is saved; the user's choice applies on play.
 */
public final class SponsorBlockOffline {
    private SponsorBlockOffline() {
    }

    /** Fetches and saves {@code videoId}'s segments; blocking. Does nothing while SponsorBlock is off. */
    public static void save(Context context, String videoId) {
        SponsorBlockData data = SponsorBlockData.instance(context);
        // Offline and "no segments" both fail alike: only a working connection may save "none".
        if (videoId == null || data.getEnabledCategories().isEmpty() || !LoadFailure.hasValidatedNetwork(context)) return;
        List<SponsorSegment> segments;
        try {
            segments = YouTubeServiceManager.instance().getMediaItemService()
                    .getSponsorSegmentsObserve(videoId, data.getAllCategories())
                    .timeout(15, TimeUnit.SECONDS) // one stalled request held up the whole backfill
                    .blockingFirst(Collections.emptyList());
        } catch (RuntimeException e) {
            if (e.getCause() instanceof TimeoutException) return; // unknown: the next backfill asks again
            // A 404 (nothing to skip) arrives as an error too; the network check above makes it the likely one.
            segments = Collections.emptyList();
        }
        try {
            JSONArray array = new JSONArray();
            for (SponsorSegment segment : segments) {
                array.put(new JSONObject().put("s", segment.getStartMs()).put("e", segment.getEndMs())
                        .put("c", segment.getCategory()).put("a", segment.getAction()));
            }
            File file = file(context, videoId);
            file.getParentFile().mkdirs();
            try (FileOutputStream out = new FileOutputStream(file)) { // an empty list too: checked, nothing to skip
                out.write(array.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    public static boolean has(Context context, String videoId) {
        return file(context, videoId).exists();
    }

    /** The saved segments in {@code categories}, or null when this video has none saved. */
    static List<SponsorSegment> load(Context context, String videoId, Set<String> categories) {
        File file = file(context, videoId);
        if (!file.exists()) return null;
        try {
            JSONArray array = new JSONArray(FileHelpers.getFileContents(file));
            List<SponsorSegment> segments = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                if (categories.contains(o.getString("c"))) {
                    segments.add(new Saved(o.getLong("s"), o.getLong("e"), o.getString("c"), o.optString("a", null)));
                }
            }
            return segments;
        } catch (Exception e) {
            return null;
        }
    }

    // ponytail: files stay when a download is deleted (about 1 KB each); add cleanup if that ever matters.
    private static File file(Context context, String videoId) {
        return new File(new File(context.getFilesDir(), "sponsorblock"), videoId + ".json");
    }

    private static final class Saved implements SponsorSegment {
        private final long mStart, mEnd;
        private final String mCategory, mAction;

        Saved(long start, long end, String category, String action) {
            mStart = start;
            mEnd = end;
            mCategory = category;
            mAction = action;
        }

        @Override public long getStartMs() { return mStart; }
        @Override public long getEndMs() { return mEnd; }
        @Override public String getCategory() { return mCategory; }
        @Override public String getAction() { return mAction; }
    }
}
