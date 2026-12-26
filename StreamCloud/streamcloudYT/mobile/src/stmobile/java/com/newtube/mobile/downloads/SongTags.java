package com.newtube.mobile.downloads;

import android.content.Context;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the music metadata YouTube includes in official song descriptions and album pages. */
public final class SongTags {
    private static final String PROVIDED = "Provided to YouTube by ";
    private static final Pattern YEAR = Pattern.compile("\\b(?:19|20)\\d{2}\\b");

    @Nullable public String title;
    public final List<String> artists = new ArrayList<>();
    @Nullable public String albumArtist;
    @Nullable public String album;
    @Nullable public String label;
    @Nullable public String copyright;
    @Nullable public String year;
    public int track;

    private static final Map<String, SongTags> KNOWN = new ConcurrentHashMap<>();

    private SongTags() {
    }

    public static void know(@Nullable String videoId, @Nullable String album, @Nullable String albumArtist, int track) {
        if (videoId == null || album == null || album.isEmpty()) return;
        SongTags tags = new SongTags();
        tags.album = album;
        tags.albumArtist = albumArtist;
        tags.track = track;
        KNOWN.put(videoId, tags);
    }

    static void fill(DownloadItem item) {
        SongTags known = KNOWN.get(item.videoId);
        if (known == null) return;
        item.album = known.album;
        item.albumArtist = known.albumArtist;
        item.track = known.track;
    }

    public static SongTags of(Context context, DownloadItem item) {
        SongTags tags = item.tags;
        if (tags != null) return tags;
        String description = item.isAudioOnly() ? DownloadDescription.read(context, item.videoId) : null;
        tags = of(item, description);
        if (description != null || !item.isActive()) item.tags = tags;
        return tags;
    }

    @Nullable
    public static SongTags ready(Context context, DownloadItem item) {
        return item.tags != null || android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
                ? item.tags : of(context, item);
    }

    private static SongTags of(DownloadItem item, @Nullable String description) {
        SongTags tags = parse(description);
        tags.title = item.title;
        if (tags.artists.isEmpty() && item.author != null && !item.author.isEmpty()) {
            String author = item.song ? item.author.split(" \u2022 ", 2)[0] : item.author;
            tags.artists.add(author.replaceFirst(" - Topic$", ""));
        }
        if (item.album != null) tags.album = item.album;
        if (item.albumArtist != null) tags.albumArtist = item.albumArtist;
        else if (tags.album != null && !tags.artists.isEmpty()) tags.albumArtist = tags.artists.get(0);
        tags.track = item.track;
        return tags;
    }

    @Nullable
    public String artist() {
        return artists.isEmpty() ? null : String.join(", ", artists);
    }

    static SongTags parse(@Nullable String description) {
        SongTags tags = new SongTags();
        if (description == null || !description.trim().startsWith(PROVIDED)) return tags;
        List<String> lines = new ArrayList<>();
        for (String line : description.split("\\r?\\n")) if (!line.trim().isEmpty()) lines.add(line.trim());
        tags.label = lines.get(0).substring(PROVIDED.length()).trim();
        if (lines.size() > 1) {
            String[] parts = lines.get(1).split(" \u00b7 ");
            for (int i = 1; i < parts.length; i++) {
                if (!parts[i].trim().isEmpty()) tags.artists.add(parts[i].trim());
            }
        }
        if (lines.size() > 2 && !lines.get(2).startsWith("\u2117") && !lines.get(2).startsWith("Released on:")
                && !lines.get(2).startsWith("Auto-generated")) {
            tags.album = lines.get(2);
        }
        for (String line : lines) {
            boolean rights = line.startsWith("\u2117");
            if (rights && tags.copyright == null) tags.copyright = line;
            if (!rights && !line.startsWith("Released on:")) continue;
            Matcher year = YEAR.matcher(line);
            if (year.find()) tags.year = year.group();
        }
        return tags;
    }
}
