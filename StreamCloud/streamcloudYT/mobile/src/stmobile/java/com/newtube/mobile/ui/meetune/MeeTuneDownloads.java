package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.downloads.DownloadItem;
import com.newtube.mobile.downloads.DownloadRegistry;
import com.newtube.mobile.downloads.SongTags;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds album, artist, and playlist groups from the songs downloaded on this device. */
final class StreamCloudMusicDownloads {
    private static final String ALBUM = StreamCloudMusic.DOWNLOADS + ":album:";
    private static final String ARTIST = StreamCloudMusic.DOWNLOADS + ":artist:";
    private static final String LIST = StreamCloudMusic.DOWNLOADS + ":list:";

    final List<List<MusicApi.Item>> cards = new ArrayList<>();
    private final Map<String, Set<String>> mSongs = new HashMap<>();

    private StreamCloudMusicDownloads() {
        for (int i = 0; i < 3; i++) cards.add(new ArrayList<>());
    }

    static boolean is(@Nullable String browseId) {
        return StreamCloudMusic.DOWNLOADS.equals(browseId) || isGroup(browseId);
    }

    static boolean isGroup(@Nullable String browseId) {
        return browseId != null && browseId.startsWith(StreamCloudMusic.DOWNLOADS + ":");
    }

    /** Reads downloaded metadata and saved playlist pages; call from a worker thread. */
    static StreamCloudMusicDownloads read(Context context) {
        StreamCloudMusicDownloads out = new StreamCloudMusicDownloads();
        Map<String, String> arts = new LinkedHashMap<>();
        Map<String, Integer> tracks = new HashMap<>();
        for (DownloadItem download : DownloadRegistry.instance(context).itemsNewestFirst()) {
            if (!download.song || download.cancelRequested || arts.containsKey(download.videoId)) continue;
            String art = download.thumbPath != null && new java.io.File(download.thumbPath).exists()
                    ? download.thumbPath : download.thumbUrl;
            arts.put(download.videoId, art);
            SongTags tags = SongTags.of(context, download);
            tracks.put(download.videoId, tags.track > 0 ? tags.track : Integer.MAX_VALUE);
            if (tags.album != null) {
                out.add(0, ALBUM + tags.album + "\u001f" + tags.albumArtist,
                        tags.album, tags.albumArtist, art, download.videoId);
            }
            for (String artist : tags.artists) {
                out.add(1, ARTIST + artist, artist, null, art, download.videoId);
            }
        }
        for (MusicApi.Item album : out.cards.get(0)) {
            List<String> songs = new ArrayList<>(out.mSongs.get(album.browseId));
            songs.sort((a, b) -> Integer.compare(tracks.get(a), tracks.get(b)));
            out.mSongs.put(album.browseId, new LinkedHashSet<>(songs));
        }
        for (MusicApi.Item card : StreamCloudMusicLibrary.shelf(context).items) {
            if (!StreamCloudMusicLibrary.isPlaylist(card.browseId)) continue;
            Set<String> songs = new LinkedHashSet<>();
            for (MusicApi.Shelf shelf : StreamCloudMusicLibrary.songs(context, card.browseId)) {
                for (MusicApi.Item song : shelf.items) songs.add(song.videoId);
            }
            out.playlist(card.browseId, card.title, card.art, songs, arts);
        }
        Set<String> library = StreamCloudMusicPages.libraryIds(context);
        for (StreamCloudMusicPages.Playlist list : StreamCloudMusicPages.playlists(context)) {
            boolean mine = library.contains(list.browseId) || StreamCloudMusicLibrary.isSaved(context, list.browseId);
            Set<String> here = new LinkedHashSet<>(list.songs);
            here.retainAll(arts.keySet());
            if (mine || here.size() * 2 > list.songs.size()) {
                out.playlist(list.browseId, list.title, list.art, list.songs, arts);
            }
        }
        for (List<MusicApi.Item> section : out.cards) {
            for (MusicApi.Item card : section) {
                int count = out.mSongs.get(card.browseId).size();
                String songs = context.getResources().getQuantityString(R.plurals.streamcloud_music_playlist_count, count, count);
                card.subtitle = card.artist != null ? card.artist + " \u2022 " + songs : songs;
            }
        }
        return out;
    }

    private void playlist(String browseId, String title, @Nullable String art,
                          Collection<String> songs, Map<String, String> arts) {
        for (String song : songs) {
            if (arts.containsKey(song)) add(2, LIST + browseId, title, null,
                    art != null ? art : arts.get(song), song);
        }
    }

    private void add(int section, String browseId, String title, @Nullable String artist,
                     @Nullable String art, String videoId) {
        Set<String> songs = mSongs.get(browseId);
        if (songs == null) {
            mSongs.put(browseId, songs = new LinkedHashSet<>());
            MusicApi.Item card = new MusicApi.Item();
            card.kind = MusicApi.CARD;
            card.browseId = browseId;
            card.title = title;
            card.artist = artist;
            card.art = art;
            cards.get(section).add(card);
        }
        songs.add(videoId);
    }

    Set<String> songs(Collection<String> picked) {
        Set<String> out = new LinkedHashSet<>();
        for (String id : picked) {
            if (!isGroup(id)) out.add(id);
            else if (mSongs.containsKey(id)) out.addAll(mSongs.get(id));
        }
        return out;
    }

    static List<MusicApi.Shelf> page(Context context, String browseId) {
        StreamCloudMusicDownloads groups = read(context);
        List<MusicApi.Shelf> out = new ArrayList<>();
        for (List<MusicApi.Item> section : groups.cards) {
            for (MusicApi.Item card : section) {
                if (!card.browseId.equals(browseId)) continue;
                Map<String, MusicApi.Item> all = new HashMap<>();
                for (MusicApi.Shelf shelf : StreamCloudMusic.downloads(context)) {
                    for (MusicApi.Item song : shelf.items) {
                        if (song.videoId != null) all.put(song.videoId, song);
                    }
                }
                MusicApi.Shelf songs = new MusicApi.Shelf();
                for (String id : groups.mSongs.get(browseId)) {
                    if (all.containsKey(id)) songs.items.add(all.get(id));
                }
                MusicApi.Shelf head = new MusicApi.Shelf();
                head.header = true;
                MusicApi.Item top = new MusicApi.Item();
                top.title = card.title;
                top.art = card.art;
                top.meta = card.subtitle;
                head.items.add(top);
                out.add(head);
                out.add(songs);
                return out;
            }
        }
        return out;
    }
}
