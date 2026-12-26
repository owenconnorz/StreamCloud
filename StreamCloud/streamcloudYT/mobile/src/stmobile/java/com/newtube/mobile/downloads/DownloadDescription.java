package com.newtube.mobile.downloads;

import android.content.Context;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * MEETUBE(issue #371): a download keeps its video's description, so the watch page shows it
 * offline too. Saved as {@code descriptions/<videoId>.txt} in the app's files, outside the
 * registry's JSON (rewritten on every progress tick).
 */
public final class DownloadDescription {
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .callTimeout(10, TimeUnit.SECONDS)
            .build();

    private DownloadDescription() {
    }

    /** Writes it off the main thread. Best effort: a failure saves nothing. */
    public static void save(Context context, @Nullable String videoId, @Nullable String description) {
        if (videoId == null || description == null || description.isEmpty()) return;
        File file = file(context, videoId);
        new Thread(() -> {
            try {
                write(file, description);
            } catch (Exception ignored) {
                // no description for this one
            }
        }, "download-description").start();
    }

    private static void write(File file, String description) throws java.io.IOException {
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(description.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Fetches a public song description when an older download has none saved. */
    static boolean fetch(Context context, @Nullable String videoId) {
        if (videoId == null) return false;
        File file = file(context, videoId);
        if (file.isFile()) return true;
        try {
            JSONObject clientInfo = new JSONObject().put("clientName", "WEB")
                    .put("clientVersion", "2.20260901.01.00").put("hl", "en");
            String body = new JSONObject().put("videoId", videoId)
                    .put("context", new JSONObject().put("client", clientInfo)).toString();
            Request request = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("X-Goog-FieldMask", "videoDetails.videoId,videoDetails.shortDescription")
                    .post(RequestBody.create(body, MediaType.get("application/json")))
                    .build();
            try (Response response = HTTP.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) return false;
                JSONObject details = new JSONObject(response.body().string()).optJSONObject("videoDetails");
                if (details == null) return false;
                write(file, details.optString("shortDescription"));
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    /** Backfills descriptions for older downloaded MeeTune songs, on a worker thread. */
    public static synchronized int fetchMissing(Context context) {
        int fetched = 0;
        for (DownloadItem item : DownloadRegistry.instance(context).itemsNewestFirst()) {
            if (!item.song || !item.isDone() || item.videoId == null || file(context, item.videoId).isFile()) continue;
            if (!fetch(context, item.videoId)) break;
            item.tags = null;
            fetched++;
        }
        return fetched;
    }

    /** The saved description, or null. */
    @Nullable
    public static String read(Context context, @Nullable String videoId) {
        if (videoId == null) return null;
        File file = file(context, videoId);
        if (!file.isFile()) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int read = 0;
            while (read < bytes.length) {
                int n = in.read(bytes, read, bytes.length - read);
                if (n < 0) break;
                read += n;
            }
            return new String(bytes, 0, read, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    // ponytail: keyed by video like DownloadSubtitles, so deleting one of two copies drops it for both.
    public static void delete(Context context, @Nullable String videoId) {
        if (videoId != null) file(context, videoId).delete();
    }

    private static File file(Context context, String videoId) {
        return new File(new File(context.getApplicationContext().getFilesDir(), "descriptions"), videoId + ".txt");
    }
}
