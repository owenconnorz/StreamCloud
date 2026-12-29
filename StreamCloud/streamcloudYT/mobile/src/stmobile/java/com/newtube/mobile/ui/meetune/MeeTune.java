package com.newtube.mobile.ui.streamcloudmusic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import android.view.View;

import androidx.annotation.Nullable;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * StreamCloud Music's worker and music session. Its legacy settings store is preserved for upgrades.
 * A song played from StreamCloud Music carries a playlist id (the album's,
 * or YouTube Music's radio "RDAMVM" + id), and every video of that playlist - the radio's next
 * songs too - opens in the music player instead of the video one.
 */
class StreamCloudMusicCore {
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(3);
    /**
     * Home's side rows (Find your mood, Because you played) on their own threads: queued on WORKER
     * behind the Home load that waits for them, two of them only started once others gave up, and
     * Home took up to half a minute to show.
     */
    private static final ExecutorService HOME_EXTRAS = Executors.newCachedThreadPool();
    /** How long, from the start of a Home load, its side rows may hold it back; late ones are left out. */
    private static final long HOME_EXTRAS_WAIT_MS = 1_500;
    /** Songs StreamCloud Music handed the player as its radio's next, even without a shared playlist. */
    private static final java.util.Set<String> RADIO_NEXT = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private static final java.util.regex.Pattern MUSIC_LINK = java.util.regex.Pattern.compile("https?://music\\.youtube\\.com/\\S*");

    /**
     * A music.youtube.com link, opened or shared to the app: a song plays in StreamCloud Music (with its playlist
     * or album when the link has one), a playlist, album or artist opens as its Music page, anything
     * else opens StreamCloud Music. False for any other link.
     */
    public static boolean openLink(Context context, @Nullable Intent intent) {
        if (intent == null || off(context)) return false; // off: the link plays in YouTube
        android.net.Uri uri = intent.getData();
        if (uri == null && intent.getStringExtra(Intent.EXTRA_TEXT) != null) {
            java.util.regex.Matcher m = MUSIC_LINK.matcher(intent.getStringExtra(Intent.EXTRA_TEXT));
            if (m.find()) uri = android.net.Uri.parse(m.group());
        }
        if (uri == null || !"music.youtube.com".equalsIgnoreCase(uri.getHost())) return false;
        String path = uri.getPath() != null ? uri.getPath() : "";
        String list = uri.getQueryParameter("list");
        String videoId = path.startsWith("/watch") ? uri.getQueryParameter("v") : null;
        Intent launch = StreamCloudMusicActivity.musicHomeIntent(context);
        if (path.startsWith("/playlist") && list != null) {
            launch.putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_BROWSE_ID, "VL" + list)
                    .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_BROWSE_TYPE, "PLAYLIST");
        } else if (path.startsWith("/browse/") || path.startsWith("/channel/")) {
            String browseId = uri.getLastPathSegment();
            if (browseId != null) {
                launch.putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_BROWSE_ID, browseId)
                        .putExtra(
                                StreamCloudMusicActivity.EXTRA_MUSIC_BROWSE_TYPE,
                                path.startsWith("/channel/") || browseId.startsWith("UC") ? "ARTIST" : "PLAYLIST"
                        );
            }
        }
        if (videoId != null) {
            launch.putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_VIDEO_ID, videoId);
        }
        context.startActivity(launch);
        return true;
    }

    static { // a song never lands in YouTube History, only in StreamCloud Music's History
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController.sOwnHistory = StreamCloudMusic::isMusic;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController.sStartOver =
                video -> appContext() != null && isMusic(video) && startOver(appContext());
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController.sOwnVolume =
                (context, video) -> isMusic(video) && StreamCloudMusicBitPerfect.isActive(context) ? 1f : null; // untouched, no boost
        // Automix analyzes the next song's opening before the blend: fetch it a minute ahead, not 20 s.
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoLoaderController.sPrefetchLeadMs =
                (context, video) -> context != null && isMusic(video) && automix(context) ? 60_000 : 0;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController.sMusicNext = (playing, usual) -> {
            if (!isMusic(playing)) return usual; // a YouTube video: nothing changes
            Context app = appContext();
            if (app != null) {
                boolean offline = !com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure.hasValidatedNetwork(app);
                // #484: a downloaded song goes on with downloaded songs only; the listener's own queue still comes first
                boolean downloads = !offline && (usual == null || !usual.fromQueue) && downloaded(app, playing.videoId);
                if (offline || downloads) return offlineNext(app, playing, usual, downloads); // #353: offline, only what the phone holds
            }
            Video next = usual;
            if (usual == null || !usual.fromQueue) { // the listener's own queue first, then the radio
                List<Video> radio = upNext(playing);
                if (!radio.isEmpty()) next = radio.get(0);
            }
            if (next != null && next.videoId != null) RADIO_NEXT.add(next.videoId); // it plays as a song too
            return next;
        };
    }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** The app, for the next song's pick (it has no context of its own); set by every song played. */
    @Nullable
    private static Context sApp;

    @Nullable
    private static Context appContext() {
        return sApp;
    }

    /**
     * Offline: the queue's next song if the phone holds it, else the radio's next it holds, else
     * the next of Library's downloaded or cached songs. Null: nothing left to play offline.
     * {@code downloadsOnly} (#484): downloaded songs only, no cached ones.
     */
    @Nullable
    private static Video offlineNext(Context app, Video playing, @Nullable Video usual, boolean downloadsOnly) {
        if (usual != null && usual.fromQueue) {
            offline(app, usual);
            if (usual.isLocal()) return usual;
        }
        for (Video v : upNext(playing)) {
            offline(app, v);
            if (v.isLocal() && (!downloadsOnly || downloaded(app, v.videoId))) {
                RADIO_NEXT.add(v.videoId);
                return v;
            }
        }
        List<MusicApi.Item> held = new java.util.ArrayList<>();
        List<MusicApi.Shelf> shelves = new java.util.ArrayList<>(downloads(app));
        if (!downloadsOnly) shelves.addAll(StreamCloudMusicSongCache.songs(app));
        for (MusicApi.Shelf shelf : shelves) {
            for (MusicApi.Item item : shelf.items) if (!shelf.header && item.videoId != null) held.add(item);
        }
        int at = -1;
        for (int i = 0; i < held.size(); i++) if (held.get(i).videoId.equals(playing.videoId)) at = i;
        Video again = null; // every song held was played already: round again in order, not silence (#526)
        for (int i = 1; i <= held.size(); i++) {
            MusicApi.Item item = held.get((at + i) % held.size());
            if (item.videoId.equals(playing.videoId)) continue;
            boolean played = wasPlayed(item.videoId);
            if (played && again != null) continue;
            ITEMS.put(item.videoId, item);
            Video v = video(item);
            offline(app, v);
            if (!v.isLocal()) continue;
            if (played) {
                again = v;
                continue;
            }
            RADIO_NEXT.add(v.videoId);
            return v;
        }
        if (again != null) RADIO_NEXT.add(again.videoId);
        return again;
    }
    /** Square art of songs shown in StreamCloud Music, by video id; the player's cover. */
    private static final Map<String, String> ART = new HashMap<>();
    /** Songs StreamCloud Music started or queued, by video id: the player's menu (album, artist). */
    private static final Map<String, MusicApi.Item> ITEMS = new HashMap<>();
    /** A page requested by the music player's menu, opened when StreamCloud Music returns. */
    @Nullable
    private static String sOpenOnReturn;
    @Nullable
    private static String sPlaylistId;
    /** Songs put in the queue from StreamCloud Music's menu: they play as Music tracks too. */
    private static final java.util.Set<String> QUEUED = new java.util.HashSet<>();
    /**
     * Every song StreamCloud Music played this run. Keep the prior song in Music history and the
     * mini player when the next song starts.
     */
    private static final java.util.Set<String> SONGS = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    @Nullable
    private static String sVideoId;

    interface Result<T> {
        void done(@Nullable T value, @Nullable Exception error);
    }

    interface Task<T> {
        T run() throws Exception;
    }

    protected StreamCloudMusicCore() {
    }

    /** Settings' Add to Home screen: the launcher asks the user to place StreamCloud Music's icon. */
    static void pinShortcut(Activity activity) {
        if (!com.newtube.mobile.ui.common.AppShortcuts.pinStreamCloudMusic(activity)) {
            // a launcher that can't pin one: the icon's own menu still has it
            com.newtube.mobile.ui.common.MobileSnackbar.show(activity, R.string.streamcloud_music_home_shortcut_summary);
        }
    }

    /** StreamCloud Music's home screen icon opens directly over Home. */
    public static void openFromShortcut(Activity home) {
        if (off(home)) return;
        prefetch(home);
        pausePlaying(false);
        home.startActivity(musicHomeIntent(home));
        home.overridePendingTransition(0, 0);
    }

    /** Switch from YouTube to StreamCloud Music with the shared blur transition. */
    public static void open(Activity from) {
        if (off(from)) return;
        closeHomeHint(from); // switched once: the "tap the icon" hint has done its job
        prefetch(from); // Home loads while the YouTube screen blurs away
        pausePlaying(false); // a YouTube video does not continue into Music
        blurAway(from, () -> {
            from.startActivity(musicHomeIntent(from));
            from.overridePendingTransition(R.anim.streamcloud_music_switch_enter, R.anim.mobile_stay);
        });
    }

    private static Intent musicHomeIntent(Context context) {
        return StreamCloudMusicActivity.musicHomeIntent(context);
    }

    /** StreamCloud Music back to YouTube, with the same blur handoff in reverse. */
    static void leave(Activity music) {
        // a playing song plays on into YouTube, in its StreamCloud Music pill (StreamCloudMusicSongPill from MiniPlayerBridge.claim)
        closeStreamCloudMusicHint(music); // switched back once: the hint has done its job
        blurAway(music, () -> {
            // Like the way back to Browse: the expanded player sits between Browse and Music, and a
            // bare finish() could put the full player over the YouTube screen.
            music.startActivity(new Intent(music, com.newtube.mobile.ui.browse.MobileBrowseActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            music.finish();
            music.overridePendingTransition(0, R.anim.mobile_fade_out);
        });
    }

    /** Pauses the minimized player when it plays the other side's: a Music song or a YouTube video. Its card stays, to resume. */
    private static void pausePlaying(boolean music) {
        Video playing = com.newtube.mobile.ui.playback.MiniPlayerBridge.getVideo();
        androidx.media3.exoplayer.ExoPlayer player = com.newtube.mobile.ui.playback.MiniPlayerBridge.getPlayer();
        if (playing != null && player != null && isMusic(playing) == music) {
            player.pause();
        }
    }

    /** The screen being left blurs and dims to its ground, then {@code then}; when it shows again it frosts back in. */
    private static void blurAway(Activity from, Runnable then) {
        View content = from.findViewById(android.R.id.content);
        if (content.getTag(R.id.streamcloud_music_switching) != null) return; // a second tap mid-switch
        content.setTag(R.id.streamcloud_music_switching, true);
        float radius = 22 * content.getResources().getDisplayMetrics().density;
        ValueAnimator away = ValueAnimator.ofFloat(0f, 1f).setDuration(190);
        away.setInterpolator(Motion.EMPHASIZED_ACCELERATE);
        away.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            content.setAlpha(1f - 0.75f * f);
            if (Build.VERSION.SDK_INT >= 31 && f > 0.01f) {
                content.setRenderEffect(RenderEffect.createBlurEffect(radius * f, radius * f, Shader.TileMode.CLAMP));
            }
        });
        away.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                then.run();
            }
        });
        // Coming back to YouTube after Music, the blurred screen comes into focus again.
        ((LifecycleOwner) from).getLifecycle().addObserver(new DefaultLifecycleObserver() {
            private boolean mLeft;

            @Override
            public void onStop(LifecycleOwner owner) {
                mLeft = true;
            }

            @Override
            public void onResume(LifecycleOwner owner) {
                if (!mLeft) return; // the catch-up call when added
                owner.getLifecycle().removeObserver(this);
                content.setTag(R.id.streamcloud_music_switching, null);
                Motion.frostIn(content);
            }
        });
        away.start();
    }

    // ----------------------------------------------------------------------------- Home, ready before it opens

    /**
     * Home, kept while the app runs: switching between YouTube and Music finds it as it was. Only a pull
     * to refresh or another account asks YouTube Music for a new one.
     */
    @Nullable
    private static List<StreamCloudMusicAdapter.Row> sHome;
    private static String sHomeAccount = "";
    private static boolean sHomeLoading;
    private static final List<Runnable> sHomeWaiting = new ArrayList<>();

    /** The account Home is for: the web sign-in's slot, or "" signed out (or without an account). */
    static String account(Context context) {
        return signedIn(context)
                ? String.valueOf(slot(context)) : "";
    }

    /**
     * The web account StreamCloud Music uses (its X-Goog-AuthUser): the one picked in Music's own
     * account menu, so switching YouTube's account leaves it alone; YouTube's until one is picked
     * (or when the picked one is gone).
     */
    static int slot(Context context) {
        int own = prefs(context).getInt("slot", -1);
        for (com.newtube.mobile.ui.signin.WebSignInState.Account web
                : com.newtube.mobile.ui.signin.WebSignInState.accounts(context)) {
            if (web.slot == own) return own;
        }
        return com.newtube.mobile.ui.signin.WebSignInState.selectedSlot(context);
    }

    /** {@code slot}: Music's own account from now on; -1 follows YouTube's again. */
    static void setSlot(Context context, int slot) {
        prefs(context).edit().putInt("slot", slot).apply();
    }

    /** Music account avatar URL, or null. */
    @Nullable
    static String photo(Context context) {
        int slot = slot(context);
        for (com.newtube.mobile.ui.signin.WebSignInState.Account web
                : com.newtube.mobile.ui.signin.WebSignInState.accounts(context)) {
            if (web.slot == slot) return web.photo;
        }
        return null;
    }

    /** Music uses the selected account unless its tick was turned off. */
    static boolean signedIn(Context context) {
        return com.newtube.mobile.ui.signin.WebSignInState.isSignedIn(context) && !noAccount(context);
    }

    /** Music can run signed out while YouTube keeps its own account. */
    static boolean noAccount(Context context) {
        return prefs(context).getBoolean("no_account", false);
    }

    static void setNoAccount(Context context, boolean on) {
        prefs(context).edit().putBoolean("no_account", on).apply();
    }

    /**
     * Starts loading Home unless this account's is here or already on its way: at the tap that opens
     * Music, so it loads while the YouTube screen blurs away. Main thread.
     */
    public static void prefetch(Context context) {
        Context app = context.getApplicationContext();
        String account = account(app);
        if (sHomeLoading || sHome != null && account.equals(sHomeAccount)) return;
        sHomeLoading = true;
        WORKER.execute(() -> {
            List<StreamCloudMusicAdapter.Row> rows = null;
            MusicApi.HomePage[] first = {null};
            try {
                rows = StreamCloudMusicAdapter.rows(home(app, first), false, true);
            } catch (Exception ignored) {
                // the page shows its retry
            }
            List<StreamCloudMusicAdapter.Row> loaded = rows;
            MAIN.post(() -> {
                sHomeLoading = false;
                if (loaded != null) {
                    sHome = loaded;
                    sHomeAccount = account;
                    sHomeChips = first[0].chips;
                }
                List<Runnable> waiting = new ArrayList<>(sHomeWaiting);
                sHomeWaiting.clear();
                for (Runnable then : waiting) then.run();
                if (loaded != null) more(app, loaded, first[0].next);
            });
        });
    }

    /** Home's top chips (Podcasts, Relax, Feel good...), from the last Home loaded. */
    static List<MusicApi.Item> sHomeChips = new ArrayList<>();
    /** Music screen, handed Home's later shelves as they land. */
    @Nullable
    static java.util.function.Consumer<List<StreamCloudMusicAdapter.Row>> sHomeMore;
    /** How many of Home's later pages load: YouTube Music's own Home runs about this long. */
    private static final int HOME_PAGES = 6;

    /**
     * Issue #304: YouTube Music sends Home a few shelves at a time (Quick picks, Listen again...), the
     * rest (Trending, New releases, Mixed for you, Forgotten favorites...) page by page. They load
     * behind the first page, which shows at once, and join {@code home} unless a new Home replaced it.
     */
    private static void more(Context app, List<StreamCloudMusicAdapter.Row> home, @Nullable String token) {
        if (token == null) return;
        WORKER.execute(() -> {
            String next = token;
            for (int i = 0; i < HOME_PAGES && next != null && sHome == home; i++) {
                List<StreamCloudMusicAdapter.Row> rows;
                try {
                    MusicApi.HomePage page = MusicApi.home(app, null, next);
                    shuffle(page.shelves);
                    rows = StreamCloudMusicAdapter.rows(page.shelves, false, false);
                    next = page.next;
                } catch (Exception e) {
                    return; // Home keeps what it has
                }
                MAIN.post(() -> {
                    if (sHome != home || rows.isEmpty()) return;
                    home.addAll(rows);
                    if (sHomeMore != null) sHomeMore.accept(homeRows(app, rows));
                });
            }
        });
    }

    private static void shuffle(List<MusicApi.Shelf> shelves) {
        // YouTube Music answers much the same Home each time: each row's picks come in a new order,
        // so every visit and every refresh looks new.
        for (MusicApi.Shelf shelf : shelves) {
            if (shelf.items != null && shelf.items.size() > 2) java.util.Collections.shuffle(shelf.items);
        }
    }

    /**
     * Home's rows for {@code then}: at once when YouTube already has them for this account, else when
     * the load in flight lands (null: it failed).
     * {@code force}: a retry or an account switch, never the copy.
     */
    static void home(Activity owner, boolean force, java.util.function.Consumer<List<StreamCloudMusicAdapter.Row>> then) {
        String account = account(owner);
        if (force) {
            sHome = null;
        } else if (sHome != null && account.equals(sHomeAccount)) {
            then.accept(sHome);
            return;
        }
        prefetch(owner);
        sHomeWaiting.add(() -> {
            if (owner.isFinishing() || owner.isDestroyed()) return;
            if (sHome != null && !account.equals(sHomeAccount)) {
                home(owner, true, then); // a load for the account before the switch landed
                return;
            }
            prefs(owner).edit().putBoolean("used", true).apply();
            then.accept(sHome);
        });
    }

    /**
     * YouTube Home has its feed: Music Home loads behind it, so Music opens on it at once. Never
     * before YouTube's own feed, which it would slow, and only for someone who has opened StreamCloud Music.
     */
    public static void warmUp(Context context) {
        if (sHome == null && !off(context) && prefs(context).getBoolean("used", false)) prefetch(context);
    }

    /** YouTube Music's Home, then a "Find Your Mood" row from its moods page, both asked at once. */
    private static List<MusicApi.Shelf> home(Context context, MusicApi.HomePage[] first) throws Exception {
        long deadline = System.currentTimeMillis() + HOME_EXTRAS_WAIT_MS;
        java.util.concurrent.Future<List<MusicApi.Shelf>> moods =
                HOME_EXTRAS.submit(() -> MusicApi.browse(context, "FEmusic_moods_and_genres", null));
        List<java.util.concurrent.Future<MusicApi.Shelf>> because = becauseYouPlayed(context);
        first[0] = MusicApi.home(context, null, null);
        List<MusicApi.Shelf> shelves = first[0].shelves;
        try {
            for (MusicApi.Shelf shelf : moods.get(left(deadline), java.util.concurrent.TimeUnit.MILLISECONDS)) {
                if (shelf.allMoods()) {
                    shelf.title = context.getString(R.string.streamcloud_music_mood);
                    shelf.moreBrowseId = "FEmusic_moods_and_genres";
                    shelf.moreParams = null;
                    shelves.add(shelf);
                    break;
                }
            }
        } catch (Exception ignored) {
            moods.cancel(true); // Home stands without its moods row.
        }
        shuffle(shelves);
        // Under YouTube Music's own rows, over Find Your Mood.
        int at = !shelves.isEmpty() && shelves.get(shelves.size() - 1).allMoods() ? shelves.size() - 1 : shelves.size();
        for (java.util.concurrent.Future<MusicApi.Shelf> row : because) {
            try {
                MusicApi.Shelf shelf = row.get(left(deadline), java.util.concurrent.TimeUnit.MILLISECONDS);
                if (shelf != null) shelves.add(at++, shelf);
            } catch (Exception ignored) {
                row.cancel(true); // Home stands without that row.
            }
        }
        return shelves;
    }

    private static long left(long deadline) {
        return Math.max(0, deadline - System.currentTimeMillis());
    }

    /**
     * Rows from Music History, no account needed: the radio of the last few songs
     * played (one per artist), the songs already in History left out. Asked at once, read after Home.
     */
    private static List<java.util.concurrent.Future<MusicApi.Shelf>> becauseYouPlayed(Context context) {
        List<java.util.concurrent.Future<MusicApi.Shelf>> rows = new ArrayList<>();
        List<MusicApi.Shelf> history = history(context);
        if (history.isEmpty()) return rows;
        List<MusicApi.Item> played = history.get(0).items;
        java.util.Set<String> heard = new java.util.HashSet<>();
        for (MusicApi.Item item : played) heard.add(item.videoId);
        java.util.Set<String> artists = new java.util.HashSet<>();
        for (int i = 0; i < played.size() && i < 20 && rows.size() < 3; i++) {
            MusicApi.Item seed = played.get(i);
            if (seed.title == null || StreamCloudMusicLocal.is(seed.videoId)) continue;
            if (!artists.add(seed.artist != null ? seed.artist.toLowerCase(java.util.Locale.ROOT) : seed.videoId)) continue;
            rows.add(HOME_EXTRAS.submit(() -> {
                MusicApi.Shelf shelf = new MusicApi.Shelf();
                shelf.strapline = context.getString(R.string.streamcloud_music_because_played);
                shelf.title = songName(seed.title);
                for (MusicApi.Item item : MusicApi.radio(context, seed.videoId, "RDAMVM" + seed.videoId)) {
                    if (!heard.contains(item.videoId) && shelf.items.size() < 12) shelf.items.add(item);
                }
                return shelf.items.size() >= 4 ? shelf : null;
            }));
        }
        return rows;
    }

    /** "The Weeknd - Blinding Lights (Official Video)" -> "Blinding Lights": a row title that fits. */
    static String songName(String title) {
        String name = title.replaceAll("\\s*[(\\[][^)\\]]*[)\\]]", "").trim();
        int dash = name.indexOf(" - ");
        if (dash > 0 && dash + 3 < name.length()) name = name.substring(dash + 3).trim();
        return name.isEmpty() ? title : name;
    }

    /** Home filtered by one of its top chips: its first pages, all at once (a chip's Home is short). */
    static List<StreamCloudMusicAdapter.Row> homeChip(Context context, String params) throws Exception {
        MusicApi.HomePage page = MusicApi.home(context, params, null);
        List<MusicApi.Shelf> shelves = new ArrayList<>(page.shelves);
        for (int i = 0; i < 2 && page.next != null; i++) { // ponytail: 2 more pages up front, no paging on scroll
            page = MusicApi.home(context, null, page.next);
            shelves.addAll(page.shelves);
        }
        shuffle(shelves);
        return StreamCloudMusicAdapter.rows(shelves, false, true);
    }

    static <T> void run(Activity owner, Task<T> task, Result<T> result) {
        WORKER.execute(() -> {
            T value = null;
            Exception error = null;
            try {
                value = task.run();
            } catch (Exception e) {
                error = e;
            }
            T finalValue = value;
            Exception finalError = error;
            MAIN.post(() -> {
                if (!owner.isFinishing() && !owner.isDestroyed()) result.done(finalValue, finalError);
            });
        });
    }

    static void play(Context context, MusicApi.Item item) {
        play(context, item, 0);
    }

    /** YouTube's Open in Music action: a song plays from {@code positionMs}. */
    public static void continueAsSong(Context context, Video video, long positionMs) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            MusicApi.Item song = new MusicApi.Item();
            song.kind = MusicApi.SONG;
            song.videoId = video.videoId;
            song.title = video.getTitle();
            song.subtitle = video.getAuthor();
            long at = Math.max(0, positionMs);
            try { // a music video plays on as its song, the audio YouTube Music pairs with it, not the video again
                String[] twin = MusicApi.songOf(app, video.videoId);
                if (twin != null) {
                    song.videoId = twin[0];
                    long ms = StreamCloudMusicCanvas.durationMs(twin[1]);
                    // the video's intro or outro moves the song: its spot only carries over when the two are as long
                    long length = video.getDurationMs();
                    if (ms <= 0 || length <= 0 || Math.abs(ms - length) > 5000) at = 0;
                }
            } catch (Exception e) {
                android.util.Log.w("StreamCloudMusic", "continueAsSong: no song for " + video.videoId + ": " + e);
            }
            long from = at;
            MAIN.post(() -> {
                Intent launch = StreamCloudMusicActivity.musicHomeIntent(app)
                        .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_VIDEO_ID, song.videoId)
                        .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_POSITION_MS, from)
                        .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_TITLE, song.title)
                        .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_SUBTITLE, song.subtitle);
                app.startActivity(launch);
            }); // app, not the Activity: it may be gone by now
        });
    }

    /** Plays {@code item} from {@code positionMs} (0: its start, or where YouTube last left it). */
    static void play(Context context, MusicApi.Item item, long positionMs) {
        play(context, item, positionMs, null);
    }

    /**
     * Plays {@code item} with {@code then} queued after it (a page's songs: Downloads, Cached, Phone music).
     * The queue is built before the open: songs queued after it went in ahead of the opened one, which then
     * joined at the end, so nothing came next (and offline the radio has nothing either).
     * A non-null {@code then}, even empty, is a tap on a Music page: the queue is that page's songs now and
     * the radio starts from {@code item} (#518: a song already in the old queue went on with that queue).
     * Shuffle on: {@code then} in a new order.
     */
    static void play(Context context, MusicApi.Item item, long positionMs, @Nullable List<MusicApi.Item> then) {
        if (item.videoId == null) return;
        ITEMS.put(item.videoId, item);
        if (item.art != null) ART.put(item.videoId, item.art);
        Video video = video(item);
        offline(context, video);
        if (video.localUri == null) StreamCloudMusicAddons.warm(context, item);
        sPlaylistId = video.playlistId;
        sVideoId = item.videoId;
        SONGS.add(item.videoId);
        video.pendingPosMs = positionMs;
        if (then != null) {
            com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist playlist =
                    com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance();
            playlist.clear();
            playlist.setCurrent(video);
            List<MusicApi.Item> songs = new ArrayList<>(then);
            if (shuffle(context)) java.util.Collections.shuffle(songs);
            for (MusicApi.Item song : songs) queue(context, song, false);
            video.fromQueue = true; // already the queue's current: the open doesn't add it again
            sFreshRadio = item.videoId;
        }
        PlaybackPresenter.instance(context).openVideo(video);
    }

    // ------------------------------------------------------------------ StreamCloud Music video-song behavior
    // Play video song: its picture replaces the cover in the Music player (Convert to video returns to YouTube).

    /** Ids playing as video songs. */
    private static final java.util.Set<String> VIDEO_SONGS = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** A video song is being found or opened: the Music player sweeps light along its seek bar meanwhile. */
    public static volatile boolean sVideoSongLoading;
    private static long sVideoSongLoadingAt;

    public static boolean videoSongLoading() {
        return sVideoSongLoading && android.os.SystemClock.elapsedRealtime() - sVideoSongLoadingAt < 20_000;
    }

    /** Where the playing song is now, from the media session (its last position plus the time since, when playing). */
    private static long playingAt() {
        android.support.v4.media.session.MediaSessionCompat session = com.newtube.mobile.ui.playback.NowPlayingWidget.session();
        android.support.v4.media.session.PlaybackStateCompat state = session != null ? session.getController().getPlaybackState() : null;
        if (state == null) return 0;
        long at = state.getPosition();
        if (state.getState() == android.support.v4.media.session.PlaybackStateCompat.STATE_PLAYING) {
            at += (long) ((android.os.SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime()) * state.getPlaybackSpeed());
        }
        return Math.max(0, at);
    }

    /** "Artist • 1.2M views • 3:45" -> 1200000; 0 when it says none. */
    static double views(@Nullable String subtitle) {
        if (subtitle == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([\\d.,]+)\\s*([KMB]?)\\s+views?", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(subtitle);
        if (!m.find()) return 0;
        double n;
        try {
            n = Double.parseDouble(m.group(1).replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
        switch (m.group(2).toUpperCase(java.util.Locale.US)) {
            case "K": return n * 1e3;
            case "M": return n * 1e6;
            case "B": return n * 1e9;
            default: return n;
        }
    }

    public static boolean isVideoSong(@Nullable Video video) {
        return video != null && VIDEO_SONGS.contains(video.videoId);
    }

    /** Each video song's song, for Hide video song. */
    private static final java.util.Map<String, MusicApi.Item> VIDEO_SONG_OF =
            java.util.Collections.synchronizedMap(new java.util.HashMap<>());

    /** {@code videoId} plays now as a video song (the menu then offers Hide video song). */
    static boolean playingVideoSong(@Nullable String videoId) {
        return videoId != null && videoId.equals(sVideoId) && VIDEO_SONGS.contains(videoId);
    }

    /** Back to the song as it was (its cover or canvas), from where the video is. */
    static void hideVideoSong(Activity activity, MusicApi.Item item) {
        MusicApi.Item song = VIDEO_SONG_OF.remove(item.videoId);
        VIDEO_SONGS.remove(item.videoId);
        play(activity, song != null ? song : item, playingAt());
    }

    /** The official music video when YouTube Music pairs one, else the first video a search for it finds. */
    static void playVideoSong(Activity activity, MusicApi.Item item) {
        if (item.videoId == null) return;
        sVideoSongLoading = true;
        sVideoSongLoadingAt = android.os.SystemClock.elapsedRealtime();
        run(activity, () -> {
            String id = MusicApi.musicVideo(activity, item.videoId);
            if (id != null) return id;
            String artist = item.artist != null ? item.artist : artist(item.subtitle);
            // The most watched of the first few results named like the song: the first alone was a 12-view re-upload.
            String want = StreamCloudMusicCanvas.normal(item.title.replaceFirst("\\s*[(\\[].*$", ""));
            String best = null;
            double most = -1;
            int seen = 0;
            for (MusicApi.Shelf shelf : MusicApi.search(activity, item.title + (artist != null ? " " + artist : ""),
                    MusicApi.FILTERS[2])) {
                for (MusicApi.Item found : shelf.items) {
                    if (found.videoId == null || seen++ >= 6) continue;
                    if (!want.isEmpty() && !StreamCloudMusicCanvas.words(StreamCloudMusicCanvas.normal(found.title), want)) continue;
                    double views = views(found.subtitle);
                    if (views > most) {
                        most = views;
                        best = found.videoId;
                    }
                }
            }
            return best;
        }, (id, error) -> {
            if (id == null) {
                sVideoSongLoading = false;
                com.newtube.mobile.ui.common.MobileSnackbar.show(activity, R.string.streamcloud_music_video_song_none);
                return;
            }
            MusicApi.Item song = new MusicApi.Item();
            song.title = item.title;
            song.subtitle = item.subtitle;
            song.artist = item.artist;
            song.artistId = item.artistId;
            song.album = item.album;
            song.albumId = item.albumId;
            song.art = item.art;
            song.videoId = id;
            if (VIDEO_SONGS.contains(id) && id.equals(sVideoId)) sVideoSongLoading = false; // already on: no new first frame
            VIDEO_SONGS.add(id);
            VIDEO_SONG_OF.put(id, item);
            play(activity, song, item.videoId.equals(sVideoId) ? playingAt() : 0);
        });
    }

    // ------------------------------------------------------------------ StreamCloud Music resume state
    // The last song and position, kept when Music closes and across restarts: the Music pill
    // and its widgets show it paused, and play goes on from there.

    @Nullable
    private static String sResumeSaved;
    private static long sResumeAt;

    /** From the player's session sync: a song changing or pausing is saved at once, a playing one every 10 s. */
    public static void saveResume(Context context, Video video, long positionMs, long durationMs, boolean playing) {
        if (video == null || video.videoId == null || video.isLive) return;
        if (video.videoId.equals(sForgotten) && !playing) return; // a dismissed song's last pause, on its way out
        sForgotten = null;
        long now = android.os.SystemClock.elapsedRealtime();
        if (video.videoId.equals(sResumeSaved) && playing && now - sResumeAt < 10_000) return;
        sResumeSaved = video.videoId;
        sResumeAt = now;
        // At its end: the next time it starts over, not on its last second.
        long at = durationMs > 0 && positionMs > durationMs - 3_000 ? 0 : Math.max(0, positionMs);
        try {
            prefs(context).edit().putString("resume", new org.json.JSONObject()
                    .put("v", video.videoId).put("t", video.title).put("a", video.author).put("art", art(video))
                    .put("pos", at).put("dur", Math.max(0, durationMs)).toString()).apply();
        } catch (org.json.JSONException ignored) {
        }
    }

    @Nullable
    private static String sForgotten;

    /** The mini player was dragged away (issue #533): the song isn't offered again until it plays again. */
    static void forgetResume(Context context, @Nullable String videoId) {
        sForgotten = videoId;
        sResumeSaved = null;
        prefs(context).edit().remove("resume").apply();
        StreamCloudMusicWidget.idle(context);
    }

    /** The saved song ({@code v, t, a, art, pos, dur}), or null. */
    @Nullable
    static org.json.JSONObject resumeState(Context context) {
        try {
            String saved = prefs(context).getString("resume", null);
            return saved != null ? new org.json.JSONObject(saved) : null;
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /** The saved song as a video, its cover known to {@link #art}. */
    static Video resumeVideo(org.json.JSONObject state) {
        Video video = Video.from(state.optString("v"));
        video.title = state.optString("t");
        video.author = state.optString("a");
        String art = state.optString("art", null);
        if (art != null) ART.put(video.videoId, art);
        return video;
    }

    /** Plays the saved song from where it was. */
    public static void resume(Context context) {
        org.json.JSONObject state = resumeState(context);
        if (state == null) return;
        MusicApi.Item item = new MusicApi.Item();
        item.videoId = state.optString("v");
        item.title = state.optString("t");
        item.subtitle = state.optString("a");
        item.art = state.optString("art", null);
        play(context, item, state.optLong("pos"));
    }

    /** Start radio: the song plays with its own radio as Up next, even when it is the song playing now. */
    static void startRadio(Activity activity, MusicApi.Item item) {
        if (item.videoId == null) return;
        sFreshRadio = item.videoId;
        boolean playing = item.videoId.equals(sVideoId);
        play(activity, item);
        if (playing) learn(activity, video(item)); // the player asks only when the song changes
    }

    /** The song menu's Play next or Add to queue: YouTube's queue in the Music look. */
    static void queue(Context context, MusicApi.Item item, boolean next) {
        if (item.videoId == null) return;
        ITEMS.put(item.videoId, item);
        if (item.art != null) ART.put(item.videoId, item.art);
        Video video = video(item);
        offline(context, video);
        video.fromQueue = true;
        QUEUED.add(item.videoId);
        com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist playlist =
                com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance();
        if (next) playlist.next(video); else playlist.add(video);
    }

    private static boolean downloaded(Context context, @Nullable String videoId) {
        return videoId != null && com.newtube.mobile.downloads.DownloadsBridge.instance(context).localSongUri(videoId) != null;
    }

    /** A song downloaded on this phone plays from its file: offline too, and with no data used. */
    private static void offline(Context context, Video video) {
        if (VIDEO_SONGS.contains(video.videoId)) { // the file is its sound alone: a video song streams
            video.localUri = null;
            return;
        }
        if (StreamCloudMusicLocal.is(video.videoId)) {
            video.localUri = StreamCloudMusicLocal.uri(video.videoId);
            return;
        }
        video.localUri = com.newtube.mobile.downloads.DownloadsBridge.instance(context).localSongUri(video.videoId);
        // Else a song whole in the cache (Library's Cached songs) plays from it: no network needed.
        // With an add-on on, only when offline: the cached sound is YouTube Music's.
        if (video.localUri == null && !(StreamCloudMusicAddons.on(context)
                && com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure.hasValidatedNetwork(context))) video.localUri = StreamCloudMusicSongCache.cachedUri(context, video.videoId);
    }

    /** What Music knows about a song (title, artist, cover), or null. */
    @Nullable
    static MusicApi.Item known(String videoId) {
        return ITEMS.get(videoId);
    }

    /** Songs already met in a YouTube Music queue fetched for the player (their art and links are known). */
    private static final java.util.Set<String> RADIO = new java.util.HashSet<>();
    /** The song Start radio was picked on, until its radio is fetched. */
    @Nullable private static String sFreshRadio;
    /** The last queue fetched, in order. */
    private static final List<String> sBatch = new java.util.ArrayList<>();
    /** Songs played lately (newest last): never picked as next again, so a radio can't bounce A, B, A, B. */
    private static final java.util.LinkedHashSet<String> PLAYED = new java.util.LinkedHashSet<>();

    private static void played(String id) {
        synchronized (PLAYED) {
            PLAYED.remove(id);
            PLAYED.add(id);
            if (PLAYED.size() > 200) PLAYED.remove(PLAYED.iterator().next());
        }
    }

    private static boolean wasPlayed(String id) {
        synchronized (PLAYED) {
            return PLAYED.contains(id);
        }
    }

    /**
     * Issue #372: songs a radio should not bring back, kept across launches: the last songs in
     * History and the songs skipped in their first 30 s. The radio's own picks lean on what the
     * account played, so without this a fresh launch replays yesterday's songs first.
     */
    private static final java.util.Set<String> AVOID = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private static boolean sAvoidLoaded;
    private static final int AVOID_HISTORY = 30;
    private static final int SKIPS_MAX = 100;
    @Nullable private static String sPlayingId;
    private static long sPlayingSince;

    private static void loadAvoid(Context context) {
        if (sAvoidLoaded) return;
        sAvoidLoaded = true;
        try {
            org.json.JSONArray history = new org.json.JSONArray(prefs(context).getString("history", "[]"));
            for (int i = 0; i < history.length() && i < AVOID_HISTORY; i++) {
                org.json.JSONObject o = history.optJSONObject(i);
                if (o != null) AVOID.add(o.optString("v"));
            }
            org.json.JSONArray skips = new org.json.JSONArray(prefs(context).getString("skips", "[]"));
            for (int i = 0; i < skips.length(); i++) AVOID.add(skips.optString(i));
        } catch (org.json.JSONException ignored) {
        }
    }

    /** {@code id} starts playing: the song before it, left within 30 s, counts as skipped. */
    private static void noteSkip(Context context, String id) {
        if (id.equals(sPlayingId)) return;
        String before = sPlayingId;
        long heard = android.os.SystemClock.elapsedRealtime() - sPlayingSince;
        sPlayingId = id;
        sPlayingSince = android.os.SystemClock.elapsedRealtime();
        if (before == null || heard >= 30_000 || StreamCloudMusicLocal.is(before)) return;
        AVOID.add(before);
        try {
            org.json.JSONArray old = new org.json.JSONArray(prefs(context).getString("skips", "[]"));
            org.json.JSONArray now = new org.json.JSONArray().put(before);
            for (int i = 0; i < old.length() && now.length() < SKIPS_MAX; i++) {
                if (!before.equals(old.optString(i))) now.put(old.optString(i));
            }
            prefs(context).edit().putString("skips", now.toString()).apply();
        } catch (org.json.JSONException ignored) {
        }
    }

    /**
     * The YouTube Music radio's songs after {@code current} (its Up next, and what plays next), the
     * video twin of a song left out; empty for a YouTube video or before the radio is in. Songs
     * played lately or skipped are left out, unless that leaves nothing.
     */
    public static List<Video> upNext(@Nullable Video current) {
        List<Video> out = upNext(current, true);
        return out.isEmpty() ? upNext(current, false) : out;
    }

    private static List<Video> upNext(@Nullable Video current, boolean avoid) {
        List<Video> out = new java.util.ArrayList<>();
        if (!isMusic(current)) return out;
        int at = sBatch.indexOf(current.videoId);
        if (at < 0) return out;
        MusicApi.Item playing = ITEMS.get(current.videoId);
        String last = playing != null ? playing.title : current.title;
        for (int i = at + 1; i < sBatch.size(); i++) {
            MusicApi.Item item = ITEMS.get(sBatch.get(i));
            if (item == null || item.videoId == null || (last != null && last.equals(item.title))
                    || wasPlayed(item.videoId) || (avoid && AVOID.contains(item.videoId))) continue;
            last = item.title;
            out.add(video(item));
        }
        return out;
    }

    /** The queue page's remove on an AutoPlay song: it leaves the radio's Up next. */
    public static void dropUpNext(String videoId) {
        sBatch.remove(videoId);
    }

    /** The queue page's drag: the AutoPlay songs {@code videoIds} take their old places in this new order. */
    public static void reorderUpNext(List<String> videoIds) {
        int[] slots = new int[videoIds.size()];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = sBatch.indexOf(videoIds.get(i));
            if (slots[i] < 0) return; // a new batch came in meanwhile
        }
        java.util.Arrays.sort(slots);
        for (int i = 0; i < slots.length; i++) sBatch.set(slots[i], videoIds.get(i));
    }

    /** Shuffle: the radio's songs after {@code id} in a new order (Up next shows it, and plays it). */
    private static void shuffleAfter(String id) {
        int at = sBatch.indexOf(id);
        if (at >= 0 && at + 2 < sBatch.size()) java.util.Collections.shuffle(sBatch.subList(at + 1, sBatch.size()));
    }

    /**
     * Shuffle (#518): the listener's queue after the playing song (an album's or playlist's songs, Add
     * to queue) in a new order too; the queue plays before the radio, so shuffling the radio alone
     * left an album in order. ponytail: turning Shuffle off keeps the new order, as the radio's does.
     */
    private static void shuffleQueue() {
        com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist playlist =
                com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance();
        Video current = playlist.getCurrent();
        List<Video> after = current != null && isMusic(current) ? playlist.getAllAfterCurrent() : null;
        if (after != null && after.size() > 1) java.util.Collections.shuffle(after);
    }

    /** Not in the last queue, or among its last three: time to ask for the songs after it. */
    private static boolean lastOfBatch(String id) {
        int at = sBatch.indexOf(id);
        return at < 0 || at >= sBatch.size() - 3;
    }

    /**
     * The playing song's album and artist (the player's menu's Open album and Open artist), and the
     * queue YouTube Music builds around it: each song's square art, title and links, so a radio's
     * next songs show their album covers, not their videos' stills, as soon as they play. Asked once
     * per batch: a song from the last queue fetched asks nothing more until the queue runs past it.
     */
    public static void learn(Activity activity, Video video) {
        if (video == null || video.videoId == null) return;
        sApp = activity.getApplicationContext();
        String id = video.videoId;
        loadAvoid(activity);
        noteSkip(activity, id);
        played(id);
        if (StreamCloudMusicLocal.is(id)) return;
        MusicApi.Item known = ITEMS.get(id);
        boolean knowsSong = known != null && known.albumId != null && known.artistId != null;
        // A new queue only when this one runs out: another fetched mid-queue (for a song's album) is
        // that song's own radio, which leads back to the song before it.
        boolean fresh = id.equals(sFreshRadio); // Start radio: the song's own radio, wherever the queue was
        if (fresh) sFreshRadio = null;
        boolean refill = fresh || lastOfBatch(id) || upNext(video, true).isEmpty(); // or all that is left has played or was skipped
        if (!fresh && knowsSong && RADIO.contains(id) && !refill) return;
        String playlistId = video.playlistId;
        run(activity, () -> MusicApi.radio(activity, id, playlistId), (queue, error) -> {
            if (queue == null || queue.isEmpty()) return;
            MusicApi.Item found = null;
            if (refill) sBatch.clear();
            for (MusicApi.Item song : queue) {
                RADIO.add(song.videoId);
                if (refill) sBatch.add(song.videoId);
                if (song.videoId.equals(id)) {
                    if (found == null) found = song;
                    continue;
                }
                if (!ITEMS.containsKey(song.videoId)) ITEMS.put(song.videoId, song);
                if (song.art != null && !ART.containsKey(song.videoId)) ART.put(song.videoId, song.art);
            }
            if (refill && playMode(activity) == PLAY_MODES[1]) shuffleAfter(id);
            // The next songs' covers onto the phone now: a skip, however quick, finds its cover there.
            int ahead = 0;
            for (Video next : upNext(video)) {
                if (ahead++ == 6) break;
                com.bumptech.glide.Glide.with(activity.getApplicationContext()).downloadOnly().load(art(next)).preload();
            }
            if (found == null) return;
            MusicApi.Item item = ITEMS.get(id);
            if (item == null) {
                item = item(video);
                ITEMS.put(id, item);
            }
            if (item.albumId == null) {
                item.albumId = found.albumId;
                item.album = found.album;
            }
            if (item.artistId == null) item.artistId = found.artistId;
            if (item.artist == null) item.artist = found.artist;
        });
    }

    /** Convert to video: the song's video in YouTube's player; it plays as a video now. */
    static void watch(Context context, MusicApi.Item item) {
        if (item.videoId == null) return;
        QUEUED.remove(item.videoId);
        RADIO_NEXT.remove(item.videoId);
        SONGS.remove(item.videoId);
        if (item.videoId.equals(sVideoId)) sVideoId = null;
        Video video = Video.from(item.videoId);
        video.title = item.title;
        video.author = artist(item.subtitle);
        PlaybackPresenter.instance(context).openVideo(video);
        StreamCloudMusicActivity.closeUnderPlayer();
    }

    /** Remove from cache: the song's streams the player kept on disk; how many it found (0: none cached). */
    static int uncache(Context context, String videoId) {
        com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo info =
                com.liskovsoft.youtubeapi.service.YouTubeMediaItemService.instance().getFormatInfoObserve(videoId).blockingFirst();
        List<String> urls = new java.util.ArrayList<>();
        if (info != null && info.getAdaptiveFormats() != null) {
            for (com.liskovsoft.mediaserviceinterfaces.data.MediaFormat format : info.getAdaptiveFormats()) urls.add(format.getUrl());
        }
        return com.newtube.mobile.player.Media3PlayerCache.remove(context, urls);
    }

    /** A song as a YouTube video: what plays it and what Add to playlist saves. */
    static Video video(MusicApi.Item item) {
        Video video = Video.from(item.videoId);
        video.title = item.title;
        video.author = artist(item.subtitle);
        com.newtube.mobile.downloads.SongTags.know(item.videoId, item.album, item.albumArtist, item.number);
        video.cardImageUrl = item.art;
        video.playlistId = item.playlistId != null ? item.playlistId
                : StreamCloudMusicLocal.is(item.videoId) ? null : "RDAMVM" + item.videoId;
        return video;
    }

    /** "Artist • Album • 3:21" -> "Artist". */
    static String artist(@Nullable String subtitle) {
        if (subtitle == null) return null;
        int dot = subtitle.indexOf(" • ");
        return dot > 0 ? subtitle.substring(0, dot) : subtitle;
    }

    /** The Library's Downloads card and page: not a YouTube Music page, read off this phone's downloads. */
    static final String DOWNLOADS = "streamcloud:downloads";
    /** The Library's Cached songs card and page: songs stored in the player's cache. */
    static final String CACHED = "streamcloud:cached";

    /** The song's Music download (complete, active, or failed), or null when it has none. */
    @androidx.annotation.Nullable
    static com.newtube.mobile.downloads.DownloadItem songDownload(Context context, String videoId) {
        for (com.newtube.mobile.downloads.DownloadItem download
                : com.newtube.mobile.downloads.DownloadRegistry.instance(context).items()) {
            if (download.song && download.videoId != null && download.videoId.equals(videoId)) return download;
        }
        return null;
    }

    /** A download's state on its song: the subtitle, and for the cover how far it is and how fast. */
    static void fillDownload(Context context, MusicApi.Item item, com.newtube.mobile.downloads.DownloadItem download) {
        boolean coming = !download.isDone() && !download.isFailed();
        int percent = Math.max(0, download.progressPercent());
        boolean moving = download.state == com.newtube.mobile.downloads.DownloadItem.STATE_DOWNLOADING
                && download.bytesPerSec >= 1f;
        String state = download.isFailed() ? context.getString(R.string.streamcloud_music_download_failed)
                : !coming ? null : context.getString(R.string.streamcloud_music_downloading, percent);
        long left = moving ? download.secondsLeft() : -1;
        if (left >= 0) {
            state += " • " + context.getString(R.string.mobile_download_time_left,
                    left >= 3600 ? left / 3600 + ":" + String.format(java.util.Locale.ROOT, "%02d:%02d", left / 60 % 60, left % 60)
                            : left / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", left % 60));
        }
        com.newtube.mobile.downloads.SongTags tags = com.newtube.mobile.downloads.SongTags.ready(context, download);
        item.artist = tags != null && tags.artist() != null ? tags.artist() : download.author;
        item.subtitle = state == null ? item.artist
                : item.artist != null ? item.artist + " • " + state : state;
        item.downloadPercent = coming ? percent : -1;
        item.downloadSpeed = moving
                ? com.newtube.mobile.downloads.DownloadOptions.formatBytes(Math.round(download.bytesPerSec)) + "/s" : null;
    }

    /**
     * The downloaded songs to queue after {@code videoId} when it is one of them: those after it on the
     * Downloads page, then those before it. Empty when it is not downloaded.
     */
    static List<MusicApi.Item> downloadsAfter(Context context, @Nullable String videoId) {
        List<MusicApi.Item> done = new java.util.ArrayList<>();
        com.newtube.mobile.downloads.DownloadsBridge bridge = com.newtube.mobile.downloads.DownloadsBridge.instance(context);
        for (MusicApi.Shelf shelf : downloads(context)) {
            if (shelf.header) continue;
            for (MusicApi.Item item : shelf.items) {
                if (item.videoId != null && bridge.localSongUri(item.videoId) != null) done.add(item);
            }
        }
        int at = -1;
        for (int i = 0; i < done.size(); i++) if (done.get(i).videoId.equals(videoId)) at = i;
        List<MusicApi.Item> then = new java.util.ArrayList<>();
        if (at < 0) return then;
        for (int i = 1; i < done.size(); i++) then.add(done.get((at + i) % done.size()));
        return then;
    }

    /** Music downloads, newest first, with progress for active tracks. */
    static List<MusicApi.Shelf> downloads(Context context) {
        MusicApi.Shelf shelf = new MusicApi.Shelf();
        for (com.newtube.mobile.downloads.DownloadItem download
                : com.newtube.mobile.downloads.DownloadRegistry.instance(context).itemsNewestFirst()) {
            if (!download.song) continue;
            MusicApi.Item item = new MusicApi.Item();
            item.kind = MusicApi.SONG;
            item.videoId = download.videoId;
            item.title = download.title;
            item.artist = download.author;
            fillDownload(context, item, download);
            item.art = download.thumbPath != null && new java.io.File(download.thumbPath).exists()
                    ? download.thumbPath : download.thumbUrl;
            if (com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure.hasValidatedNetwork(context)) {
                com.newtube.mobile.downloads.DownloadJob.upgradeCover(context, download);
            }
            if (download.durationMs > 0) {
                long s = download.durationMs / 1000;
                item.duration = s / 60 + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
            }
            shelf.items.add(item);
        }
        List<MusicApi.Shelf> shelves = new java.util.ArrayList<>();
        if (!shelf.items.isEmpty()) {
            // A playlist's head: Play, Shuffle and its menu (Select, Cancel all), the cover the newest song's.
            MusicApi.Shelf head = new MusicApi.Shelf();
            head.header = true;
            MusicApi.Item top = new MusicApi.Item();
            top.title = context.getString(R.string.streamcloud_music_downloads);
            top.meta = context.getString(R.string.streamcloud_music_car_songs, shelf.items.size());
            head.items.add(top);
            shelves.add(head);
            shelves.add(shelf);
        }
        return shelves;
    }

    /** The Library History card and page: songs played in Music on this phone. */
    static final String HISTORY = "streamcloud:history";
    private static final int HISTORY_MAX = 200;

    /** The music player opened {@code video}: it goes to the top of Music History. */
    /** The Music screen refreshes when a song lands in History. */
    @Nullable
    static Runnable sHistoryChanged;
    @Nullable
    private static String sLastRemembered;

    public static void remember(Context context, Video video) {
        if (video == null || video.videoId == null || video.videoId.equals(sLastRemembered)) return;
        MusicApi.Item item = item(video);
        remember(context, video.videoId, item.title, item.artist != null ? item.artist : artist(item.subtitle), art(video));
    }

    /** A song played in Music (on the phone or in the car) goes to the top of History. Main thread. */
    static void remember(Context context, String videoId, @Nullable String title, @Nullable String artist,
                         @Nullable String art) {
        if (videoId.equals(sLastRemembered)) return;
        sLastRemembered = videoId;
        // Issue #340: YouTube Music's History is the account's YouTube History, so Settings' "Don't save" stops it too.
        if (!StreamCloudMusicLocal.is(videoId) && syncingHistory(context) && com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData.instance(context).isHistorySaved()) {
            Context app = context.getApplicationContext();
            WORKER.execute(() -> {
                try {
                    MusicApi.addToHistory(app, videoId);
                    android.util.Log.d("StreamCloudMusic", "History synced: " + videoId);
                } catch (Exception e) {
                    android.util.Log.w("StreamCloudMusic", "History sync failed: " + e.getMessage());
                }
            });
        }
        try {
            org.json.JSONArray old = new org.json.JSONArray(prefs(context).getString("history", "[]"));
            org.json.JSONArray now = new org.json.JSONArray();
            now.put(new org.json.JSONObject().put("v", videoId).put("t", title).put("a", artist).put("art", art));
            for (int i = 0; i < old.length() && now.length() < HISTORY_MAX; i++) {
                org.json.JSONObject o = old.optJSONObject(i);
                if (o != null && !videoId.equals(o.optString("v"))) now.put(o);
            }
            prefs(context).edit().putString("history", now.toString()).apply();
            Runnable changed = sHistoryChanged;
            if (changed != null) MAIN.post(changed);
        } catch (org.json.JSONException ignored) {
        }
    }

    static List<MusicApi.Shelf> history(Context context) {
        MusicApi.Shelf shelf = new MusicApi.Shelf();
        try {
            org.json.JSONArray saved = new org.json.JSONArray(prefs(context).getString("history", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                org.json.JSONObject o = saved.getJSONObject(i);
                MusicApi.Item item = new MusicApi.Item();
                item.kind = MusicApi.SONG;
                item.videoId = o.optString("v");
                item.title = o.optString("t", null);
                item.artist = o.optString("a", null);
                item.subtitle = item.artist;
                item.art = o.optString("art", null);
                shelf.items.add(item);
            }
        } catch (org.json.JSONException ignored) {
        }
        List<MusicApi.Shelf> shelves = new java.util.ArrayList<>();
        if (!shelf.items.isEmpty()) shelves.add(shelf);
        return shelves;
    }

    /** The playing song as Music knows it; a radio's next song only by title, artist, and cover. */
    static MusicApi.Item item(Video video) {
        MusicApi.Item known = ITEMS.get(video.videoId);
        if (known != null) return known;
        MusicApi.Item item = new MusicApi.Item();
        item.videoId = video.videoId;
        item.title = video.getTitle();
        item.subtitle = video.getAuthor();
        item.art = art(video);
        item.playlistId = video.playlistId;
        return item;
    }

    /** Not a browse id: the music player's Equalizer row, opened when Music returns. */
    static final String EQUALIZER = "streamcloud:equalizer";

    /** Upgrades page identifiers persisted by older app versions without breaking old saved routes. */
    static String normalizePageId(@Nullable String id) {
        return id != null && id.startsWith("meetune:")
                ? "streamcloud:" + id.substring("meetune:".length())
                : id;
    }

    /** Songs liked from the music player this run (YouTube Music's like, or signed out the phone's Liked music). */
    private static final java.util.Set<String> LIKED = new java.util.HashSet<>();

    /** The song just opened: whether the account likes it on YouTube Music, signed out the phone's Liked music. */
    public static void checkLike(Activity a, @Nullable String videoId, Runnable changed) {
        if (videoId == null) return;
        run(a, () -> CarMusic.liked(a, videoId), (liked, error) -> {
            if (liked == null) return;
            if (liked) LIKED.add(videoId); else LIKED.remove(videoId);
            changed.run();
        });
    }

    public static boolean liked(@Nullable String videoId) {
        return videoId != null && LIKED.contains(videoId);
    }

    public static void toggleLike(Activity a, @Nullable Video video, Runnable changed) {
        if (video != null) toggleLike(a, item(video), changed);
    }

    /**
     * The music player's heart: likes the song, or takes the like back. Signed in on YouTube Music;
     * signed out in the phone's Liked music playlist (the car's same one).
     */
    static void toggleLike(Activity a, @Nullable MusicApi.Item song, Runnable changed) {
        if (song == null || song.videoId == null) return;
        String videoId = song.videoId;
        boolean like = !LIKED.contains(videoId);
        if (like) LIKED.add(videoId); else LIKED.remove(videoId);
        changed.run();
        run(a, () -> {
            CarMusic.like(a, videoId, song.title, song.artist != null ? song.artist : artist(song.subtitle), song.art, like);
            return true;
        }, (ok, error) -> {
            if (ok == null) { // back as it was
                if (like) LIKED.remove(videoId); else LIKED.add(videoId);
                changed.run();
            }
            com.newtube.mobile.ui.common.MobileSnackbar.show(a, ok == null ? R.string.streamcloud_music_rate_failed
                    : like ? R.string.streamcloud_music_liked_done : R.string.streamcloud_music_unliked);
        });
    }

    static void openOnReturn(String browseId) {
        sOpenOnReturn = browseId;
    }

    @Nullable
    static String takeOpenOnReturn() {
        String browseId = sOpenOnReturn;
        sOpenOnReturn = null;
        return browseId;
    }

    /** A song picked from the music player's Up next stays in the music look. */
    public static void keep(Video video) {
        if (video != null) {
            sVideoId = video.videoId;
            SONGS.add(video.videoId);
        }
    }

    /** True while {@code video} is a song started by Music (or its radio's next one). */
    public static boolean isMusic(@Nullable Video video) {
        if (video == null) return false;
        return SONGS.contains(video.videoId) || QUEUED.contains(video.videoId) || RADIO_NEXT.contains(video.videoId)
                || (sVideoId != null && sVideoId.equals(video.videoId))
                || (sPlaylistId != null && sPlaylistId.equals(video.playlistId));
    }

    /** The player's cover: Music's square art when available, else the video's own still. */
    public static String art(Video video) {
        String art = ART.get(video.videoId);
        return art != null ? art : "https://i.ytimg.com/vi/" + video.videoId + "/maxresdefault.jpg";
    }

    @Nullable
    private static java.lang.ref.WeakReference<StreamCloudMusicMiniPillBase> sPill;
    private static final android.graphics.Rect sPillArt = new android.graphics.Rect();
    private static final android.graphics.Rect sPillText = new android.graphics.Rect();

    @Nullable
    private static StreamCloudMusicMiniPillBase pill() {
        StreamCloudMusicMiniPillBase pill = sPill != null ? sPill.get() : null;
        // only when the music player minimizes into Music, not a YouTube screen over it
        return pill != null && com.newtube.mobile.ui.playback.MiniPlayerBridge.getMiniHost() instanceof StreamCloudMusicActivity
                ? pill : null;
    }

    /** Where the Music pill shows its cover when the player minimizes into it, else null. */
    @Nullable
    public static android.graphics.Rect pillArt() {
        return pill() != null && !sPillArt.isEmpty() ? sPillArt : null;
    }

    /** Where the pill's title and artist sit (screen pixels); valid with {@link #pillArt()}. */
    public static android.graphics.Rect pillText() {
        return sPillText;
    }

    static void setPill(@Nullable StreamCloudMusicMiniPillBase pill, @Nullable android.graphics.Rect art, @Nullable android.graphics.Rect text) {
        sPill = pill != null ? new java.lang.ref.WeakReference<>(pill) : null;
        if (art != null) sPillArt.set(art); else sPillArt.setEmpty();
        if (text != null) sPillText.set(text); else sPillText.setEmpty();
    }

    /**
     * The music player minimizing at {@code f} (0: back up or handed off, 1: landed). The Music pill
     * comes up after the finger; {@code carried}: the player flies its own cover and name onto it,
     * so the pill's own stay hidden until it lands.
     */
    /** How far the pill's own cover and name have taken over from the player's at flight fraction {@code f}. */
    public static float handoff(float f) {
        return Math.max(0f, Math.min(1f, (f - 0.8f) / 0.2f));
    }

    public static void flyToPill(float f, @Nullable Video video, boolean playing, boolean carried) {
        StreamCloudMusicMiniPillBase pill = sPill != null ? sPill.get() : null;
        if (pill != null && (f <= 0f || pill() != null)) pill.fly(f, video, playing, carried);
    }

    // ----------------------------------------------------------------------------- settings

    private static final String PREFS_NAME = "streamcloud_music";
    private static final String LEGACY_PREFS_NAME = "meetune";
    private static volatile boolean sPrefsMigrated;

    /** StreamCloud Music's settings, copied forward once from the previous preference file. */
    public static SharedPreferences prefs(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences current = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!sPrefsMigrated) {
            synchronized (StreamCloudMusic.class) {
                if (!sPrefsMigrated) {
                    SharedPreferences legacy = app.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE);
                    java.util.Map<String, ?> oldValues = legacy.getAll();
                    if (!oldValues.isEmpty()) {
                        SharedPreferences.Editor editor = current.edit();
                        java.util.Map<String, ?> currentValues = current.getAll();
                        for (java.util.Map.Entry<String, ?> entry : oldValues.entrySet()) {
                            if (!currentValues.containsKey(entry.getKey())) {
                                copyPreference(editor, entry.getKey(), entry.getValue());
                            }
                        }
                        editor.apply();
                    }
                    sPrefsMigrated = true;
                }
            }
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static void copyPreference(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof String) editor.putString(key, (String) value);
        else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof Long) editor.putLong(key, (Long) value);
        else if (value instanceof Float) editor.putFloat(key, (Float) value);
        else if (value instanceof java.util.Set<?>) editor.putStringSet(key, (java.util.Set<String>) value);
    }

    /** Music play mode: Autoplay, Shuffle, Repeat this song, or stop. */
    public static final int[] PLAY_MODES = {
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ALL,
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_SHUFFLE,
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ONE,
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_PAUSE};

    public static int playMode(Context context) {
        return prefs(context).getInt("play_mode", PLAY_MODES[0]);
    }

    public static boolean shuffle(Context context) {
        return playMode(context) == PLAY_MODES[1];
    }

    /** The widget's shuffle: Shuffle on, or back to Autoplay. */
    public static void setShuffle(Context context, boolean on) {
        prefs(context).edit().putInt("play_mode", on ? PLAY_MODES[1] : PLAY_MODES[0]).apply();
        if (on && sVideoId != null) shuffleAfter(sVideoId);
        if (on) shuffleQueue();
    }

    /** The next mode in {@link #PLAY_MODES}, saved separately from YouTube Autoplay. */
    public static int nextPlayMode(Context context) {
        int current = playMode(context);
        int next = PLAY_MODES[0];
        for (int i = 0; i < PLAY_MODES.length; i++) {
            if (PLAY_MODES[i] == current) next = PLAY_MODES[(i + 1) % PLAY_MODES.length];
        }
        prefs(context).edit().putInt("play_mode", next).apply();
        if (next == PLAY_MODES[1] && sVideoId != null) shuffleAfter(sVideoId);
        if (next == PLAY_MODES[1]) shuffleQueue();
        return next;
    }

    /** The player's blurred cover behind everything (its menu's Ambient blur), on unless switched off. */
    public static boolean ambient(Context context) {
        return prefs(context).getBoolean("ambient", true);
    }

    /** A cover-only song's blurred backdrop pulses with the bass: off unless turned on. */
    public static boolean beatPulse(Context context) {
        return prefs(context).getBoolean("beat_pulse", false);
    }

    public static void setBeatPulse(Context context, boolean on) {
        prefs(context).edit().putBoolean("beat_pulse", on).apply();
    }

    /** How hard the beat pulse hits: 0 soft (default), 1 medium, 2 strong. */
    public static int pulseStrength(Context context) {
        return prefs(context).getInt("pulse_strength", 0);
    }

    public static void setPulseStrength(Context context, int level) {
        prefs(context).edit().putInt("pulse_strength", level).apply();
    }

    /** How often a song's video refreshes the ambient (issue #367): 0 Instant, 1 Fast, 2 Normal (default), 3 Slow. */
    public static int ambientSpeed(Context context) {
        int speed = prefs(context).getInt("ambient_speed", 2);
        return speed >= 0 && speed < 4 ? speed : 2;
    }

    public static void setAmbientSpeed(Context context, int speed) {
        prefs(context).edit().putInt("ambient_speed", speed).apply();
    }

    public static void setAmbient(Context context, boolean on) {
        prefs(context).edit().putBoolean("ambient", on).apply();
    }

    /** Music playback speed, 1x unless picked; a video's speed never changes it. */
    public static float speed(Context context) {
        float speed = prefs(context).getFloat("speed", 1f);
        return speed > 0f ? speed : 1f;
    }

    public static void setSpeed(Context context, float speed) {
        prefs(context).edit().putFloat("speed", speed).apply();
    }

    /** Songs play as sound only (the video track off), as YouTube Music does. Always, since its switch went. */
    public static boolean audioOnly(Context context) {
        return true;
    }

    /** Songs always open in the Music player. */
    public static boolean musicPlayer(Context context) {
        return true;
    }

    /**
     * Home's "tap the icon to switch to StreamCloud Music" hint, and the Music screen's twin back to YouTube: each
     * shows until its X closes it or the user first switches that way ({@link #open} / {@link #leave}).
     */
    public static boolean homeHint(Context context) {
        return !off(context) && !prefs(context).getBoolean("home_hint_closed", false);
    }

    /** Settings > Advanced can hide StreamCloud Music; otherwise the YouTube icon switches into Music. */
    public static boolean off(Context context) {
        return prefs(context).getBoolean("off", false);
    }

    public static void setOff(Context context, boolean off) {
        prefs(context).edit().putBoolean("off", off).apply();
        com.newtube.mobile.ui.common.AppShortcuts.publish(context); // the app icon's menu loses or gets it back
    }

    public static void closeHomeHint(Context context) {
        prefs(context).edit().putBoolean("home_hint_closed", true).apply();
    }

    static boolean streamCloudMusicHint(Context context) {
        return !prefs(context).getBoolean("streamcloud_music_hint_closed",
                prefs(context).getBoolean("meetube_hint_closed", false));
    }

    static void closeStreamCloudMusicHint(Context context) {
        prefs(context).edit()
                .putBoolean("streamcloud_music_hint_closed", true)
                .putBoolean("meetube_hint_closed", true) // keep the old key for downgrade compatibility
                .apply();
    }

    /**
     * Pops a switch hint in under its brand pill and keeps it riding there (the pill moves with its
     * bar). A tap on the hint switches ({@code onTap}); its X closes it for good ({@code onClose}).
     */
    public static void showSwitchHint(Activity activity, android.view.View hint, android.view.View brand,
                                      android.view.View blurSource, int closeId, Runnable onTap, Runnable onClose) {
        if (hint.getVisibility() == android.view.View.VISIBLE) return;
        hint.setOnClickListener(v -> {
            hint.setVisibility(android.view.View.GONE);
            onTap.run();
        });
        hint.findViewById(closeId).setOnClickListener(v -> {
            com.newtube.mobile.ui.common.Haptics.click(v);
            onClose.run();
            hint.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(150)
                    .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD)
                    .withEndAction(() -> hint.setVisibility(android.view.View.GONE)).start();
        });
        com.newtube.mobile.ui.common.Glass.blur(hint, blurSource);
        float gap = 8 * activity.getResources().getDisplayMetrics().density;
        int[] at = new int[2];
        int[] home = new int[2];
        hint.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (hint.getVisibility() != android.view.View.VISIBLE) {
                    hint.getViewTreeObserver().removeOnPreDrawListener(this);
                    return true;
                }
                brand.getLocationInWindow(at);
                ((android.view.View) hint.getParent()).getLocationInWindow(home);
                float x = at[0] - home[0] - hint.getLeft();
                float y = at[1] - home[1] + brand.getHeight() * brand.getScaleY() + gap - hint.getTop();
                if (hint.getTranslationX() != x || hint.getTranslationY() != y) {
                    hint.setTranslationX(x);
                    hint.setTranslationY(y);
                }
                return true;
            }
        });
        hint.setPivotX(0);
        hint.setPivotY(0);
        hint.setAlpha(0f);
        hint.setScaleX(0.8f);
        hint.setScaleY(0.8f);
        hint.setVisibility(android.view.View.VISIBLE);
        hint.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(400).setDuration(260)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f)).start();
    }

    /**
     * The glowing Music / YouTube link at the foot of either side's settings: centred bold
     * text with a soft halo.
     */
    public static android.widget.TextView switchLink(Context context, CharSequence text,
                                                     View.OnClickListener onClick) {
        android.widget.TextView link = new android.widget.TextView(context);
        float dp = context.getResources().getDisplayMetrics().density;
        // White on the dark theme (black on the light one, where white would vanish), glowing its own colour.
        int color = androidx.core.content.ContextCompat.getColor(context, R.color.mobile_color_on_surface);
        link.setText(text);
        link.setTextSize(14);
        link.setTypeface(com.newtube.mobile.ui.common.AppFont.bold(link.getContext()));
        link.setLetterSpacing(0.04f);
        link.setTextColor(color);
        link.setShadowLayer(8 * dp, 0, 0, (color & 0x00FFFFFF) | 0xCC000000);
        link.setGravity(android.view.Gravity.CENTER);
        int pad = Math.round(14 * dp);
        link.setPadding(pad, pad, pad, pad);
        link.setOnClickListener(v -> {
            com.newtube.mobile.ui.common.Haptics.click(v);
            Motion.nudge(v);
            onClick.onClick(v);
        });
        return link;
    }

    /** "StreamCloud Music" beside the heart on Home's brand pill; off, the heart alone. */
    static boolean brandName(Context context) {
        return prefs(context).getBoolean("brand_name", true);
    }

    static void setBrandName(Context context, boolean on) {
        prefs(context).edit().putBoolean("brand_name", on).apply();
    }

    /** The name beside the heart, up to 10 characters (Customization); unset, StreamCloud's default name. */
    static String brandLabel(Context context) {
        return com.newtube.mobile.ui.common.BrandLabel.or(prefs(context).getString("brand_label", null),
                context.getString(R.string.streamcloud_music_name));
    }

    static void setBrandLabel(Context context, String label) {
        prefs(context).edit().putString("brand_label", label).apply();
    }

    /** Streaming quality, YouTube Music's three: High (the best sound), Normal, Low. */
    static final int STREAM_HIGH = 0;
    static final int STREAM_NORMAL = 1;
    static final int STREAM_LOW = 2;

    static int streamQuality(Context context) {
        return prefs(context).getInt("stream_quality", STREAM_HIGH);
    }

    static void setStreamQuality(Context context, int quality) {
        prefs(context).edit().putInt("stream_quality", quality).apply();
        StreamCloudMusicAddons.forget();
    }

    /** Crossfade between songs, 0 (off: gapless, each song to its end) to 12 seconds. */
    public static int crossfadeSeconds(Context context) {
        return Math.max(0, Math.min(12, prefs(context).getInt("crossfade_s", 0)));
    }

    static void setCrossfadeSeconds(Context context, int seconds) {
        prefs(context).edit().putInt("crossfade_s", Math.max(0, Math.min(12, seconds))).apply();
    }

    /** Automix (Beta): crossfades on the beat, the next song's tempo matched to the playing one's. */
    public static boolean automix(Context context) {
        return prefs(context).getBoolean("automix", false);
    }

    static void setAutomix(Context context, boolean on) {
        prefs(context).edit().putBoolean("automix", on).apply();
    }

    /** Issue #497: a song played again starts from the beginning, not where it was left (off by default). */
    public static boolean startOver(Context context) {
        return prefs(context).getBoolean("start_over", false);
    }

    static void setStartOver(Context context, boolean on) {
        prefs(context).edit().putBoolean("start_over", on).apply();
    }

    /** Changing song by hand eases the old one out and the new one in (on by default). */
    public static boolean smoothSwitch(Context context) {
        return prefs(context).getBoolean("smooth_switch", true);
    }

    static void setSmoothSwitch(Context context, boolean on) {
        prefs(context).edit().putBoolean("smooth_switch", on).apply();
    }

    /** #590: the sung line over the song bar; off, the lyrics are only behind the Lyrics button. */
    public static boolean lyricsLine(Context context) {
        return prefs(context).getBoolean("lyrics_line", true);
    }

    static void setLyricsLine(Context context, boolean on) {
        prefs(context).edit().putBoolean("lyrics_line", on).apply();
    }

    /** Lyrics with word timing light word by word; off, line by line. */
    public static boolean wordLyrics(Context context) {
        return prefs(context).getBoolean("word_lyrics", true);
    }

    static void setWordLyrics(Context context, boolean on) {
        prefs(context).edit().putBoolean("word_lyrics", on).apply();
    }

    /**
     * Lyrics of another script with the same words in Latin letters under each line. Off by default.
     */
    public static boolean romanizedLyrics(Context context) {
        return prefs(context).getBoolean("romanized_lyrics", false);
    }

    public static void setRomanizedLyrics(Context context, boolean on) {
        prefs(context).edit().putBoolean("romanized_lyrics", on).apply();
    }

    /** How the sung line lights (Customize's Lyrics animation, issue #441). */
    public static final int LYRICS_CLASSIC = 0, LYRICS_FADE = 1, LYRICS_GROW = 2, LYRICS_GLOW = 3, LYRICS_FOCUS = 4;

    public static int lyricsMotion(Context context) {
        return prefs(context).getInt("lyrics_motion", LYRICS_CLASSIC);
    }

    static void setLyricsMotion(Context context, int motion) {
        prefs(context).edit().putInt("lyrics_motion", motion).apply();
    }

    /** The lyrics' font (issue #441): 0 the app's, then serif, condensed, monospace, handwritten. */
    public static int lyricsFont(Context context) {
        return prefs(context).getInt("lyrics_font", 0);
    }

    static void setLyricsFont(Context context, int font) {
        prefs(context).edit().putInt("lyrics_font", font).apply();
    }

    private static final String[] LYRICS_FAMILIES = {null, "serif", "sans-serif-condensed", "monospace", "cursive"};

    public static android.graphics.Typeface lyricsTypeface(Context context) {
        int font = lyricsFont(context);
        if (font <= 0 || font >= LYRICS_FAMILIES.length) return com.newtube.mobile.ui.common.AppFont.bold(context);
        return com.newtube.mobile.ui.common.AppFont.system(LYRICS_FAMILIES[font], android.graphics.Typeface.BOLD);
    }

    /** After the first eased skip, the player shows where to turn it off, until its X closes that. */
    public static void smoothSwitchHint(Context context) {
        if (!prefs(context).getBoolean("smooth_hint_due", false)) prefs(context).edit().putBoolean("smooth_hint_due", true).apply();
    }

    public static boolean showSmoothHint(Context context) {
        return smoothSwitch(context) && prefs(context).getBoolean("smooth_hint_due", false)
                && !prefs(context).getBoolean("smooth_hint_closed", false);
    }

    public static void closeSmoothHint(Context context) {
        prefs(context).edit().putBoolean("smooth_hint_closed", true).apply();
    }

    /** The soft glow behind covers; off spares each frame the glow, for smoother scrolling. */
    /** Comments in the player's More menu. */
    public static boolean playerComments(Context context) {
        return prefs(context).getBoolean("player_comments", true);
    }

    static void setPlayerComments(Context context, boolean on) {
        prefs(context).edit().putBoolean("player_comments", on).apply();
    }

    /** Let a downward swipe minimize StreamCloud Music from anywhere on its player page. */
    public static boolean swipeDownAnywhereToMinimize(Context context) {
        return prefs(context).getBoolean("player_swipe_down_anywhere", true);
    }

    static void setSwipeDownAnywhereToMinimize(Context context, boolean on) {
        prefs(context).edit().putBoolean("player_swipe_down_anywhere", on).apply();
    }

    /** The player's Best part pill. */
    public static boolean bestPart(Context context) {
        return prefs(context).getBoolean("best_part", true);
    }

    static void setBestPart(Context context, boolean on) {
        prefs(context).edit().putBoolean("best_part", on).apply();
    }

    /** The player's "Lyrics available" hint on songs with only unsynced lyrics (5 s a song); on by default. */
    public static boolean lyricsHint(Context context) {
        return prefs(context).getBoolean("lyrics_hint", true);
    }

    static void setLyricsHint(Context context, boolean on) {
        prefs(context).edit().putBoolean("lyrics_hint", on).apply();
    }

    /** The player's bottom row buttons, each on unless Customize took it away: mode, lyrics, cast, queue, comments. */
    public static final String[] PLAYER_BUTTONS = {"mode", "lyrics", "cast", "queue", "comments"};

    public static boolean playerButton(Context context, String name) {
        return prefs(context).getBoolean("player_button_" + name, true);
    }

    static void setPlayerButton(Context context, String name, boolean on) {
        prefs(context).edit().putBoolean("player_button_" + name, on).apply();
    }

    /** The player's volume slider (issue #402). */
    public static boolean playerVolume(Context context) {
        return prefs(context).getBoolean("player_volume", true);
    }

    static void setPlayerVolume(Context context, boolean on) {
        prefs(context).edit().putBoolean("player_volume", on).apply();
    }

    /** The player's audio quality pill under the volume (issue #402). */
    public static boolean playerFormat(Context context) {
        return prefs(context).getBoolean("player_format", true);
    }

    static void setPlayerFormat(Context context, boolean on) {
        prefs(context).edit().putBoolean("player_format", on).apply();
    }

    /** Player styles: StreamCloud, Glacier, Glastic Glacier, Minimal, Classic, or Metro. */
    public static final int STYLE_STREAMCLOUD = 0, STYLE_GLACIER = 1, STYLE_GLASTIC = 2,
            STYLE_MINIMAL = 3, STYLE_CLASSIC = 4, STYLE_METRO = 5;
    /** Saved player settings from older installs still use this constant's numeric value. */
    @Deprecated public static final int STYLE_MEETUNE = STYLE_STREAMCLOUD;
    /** Minimal's options (the player menu's Player appearance), each 0 until picked. */
    public static final String MIN_THEME = "theme", MIN_SEEK = "seek", MIN_TALL = "tall", MIN_HIDE_HANDLE = "no_handle";
    /** MIN_THEME: the cover's colours carried on down the page, its blur behind it all, or drifting blobs. */
    public static final int THEME_DEFAULT = 0, THEME_LEGACY = 1, THEME_SIMPLE = 2;
    /** Cover style: edge to edge, a rounded card with its glow, or a spinning record (plain or with a black rim). */
    public static final int ART_IMMERSIVE = 0, ART_CARD = 1, ART_VINYL = 2, ART_VINYL_LEGACY = 3;
    public static final int SEEK_CAPSULE = 0, SEEK_WAVEFORM = 1;

    public static int minimal(Context context, String option) {
        return prefs(context).getInt("minimal_" + option, 0);
    }

    static void setMinimal(Context context, String option, int value) {
        prefs(context).edit().putInt("minimal_" + option, value).apply();
    }

    /** The player shows the song's length where it counts down, in every style. */
    public static boolean totalTime(Context context) {
        return prefs(context).getBoolean("player_total_time", false);
    }

    static void setTotalTime(Context context, boolean on) {
        prefs(context).edit().putBoolean("player_total_time", on).apply();
    }

    /** All the player page is built from, in one string: another one, and the page is built again. */
    public static String playerLook(Context context) {
        int style = playerStyle(context);
        StringBuilder look = new StringBuilder().append(style).append(totalTime(context)).append(playerVolume(context))
                .append(coverStyle(context));
        if (style == STYLE_MINIMAL) {
            for (String option : new String[] {MIN_THEME, MIN_SEEK, MIN_TALL, MIN_HIDE_HANDLE}) look.append(minimal(context, option));
        }
        return look.toString();
    }

    public static int playerStyle(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs.getInt("player_style", prefs.getBoolean("player_glacier", false) ? STYLE_GLACIER : STYLE_STREAMCLOUD);
    }

    static void setPlayerStyle(Context context, int style) {
        prefs(context).edit().putInt("player_style", style).apply();
    }

    /** Glacier's layout, solid or in glass. */
    public static boolean glacierPlayer(Context context) {
        int style = playerStyle(context);
        return style == STYLE_GLACIER || style == STYLE_GLASTIC;
    }

    /** The heart beside pause on the mini player; off leaves pause alone. */
    static boolean miniLike(Context context) {
        return prefs(context).getBoolean("mini_like", true);
    }

    static void setMiniLike(Context context, boolean on) {
        prefs(context).edit().putBoolean("mini_like", on).apply();
    }

    /** What a scroll down folds the bar into: the open tab's circle and Search's, or one of them. */
    static final int FOLD_BOTH = 0;
    static final int FOLD_TAB = 1;
    static final int FOLD_SEARCH = 2;

    static int foldCircles(Context context) {
        return prefs(context).getInt("fold_circles", FOLD_BOTH);
    }

    static void setFoldCircles(Context context, int circles) {
        prefs(context).edit().putInt("fold_circles", circles).apply();
    }

    public static boolean coverGlow(Context context) {
        return prefs(context).getBoolean("cover_glow", true);
    }

    /** The cover's ART_*, each player style its own: Glacier, Classic, and Metro start as cards. */
    public static int coverStyle(Context context) {
        SharedPreferences prefs = prefs(context);
        boolean card = (glacierPlayer(context) && prefs.getBoolean("glacier_card", true))
                || playerStyle(context) == STYLE_CLASSIC || playerStyle(context) == STYLE_METRO;
        return prefs.getInt("cover_style_" + playerStyle(context), card ? ART_CARD : ART_IMMERSIVE);
    }

    static void setCoverStyle(Context context, int art) {
        prefs(context).edit().putInt("cover_style_" + playerStyle(context), art).apply();
    }

    static void setCoverGlow(Context context, boolean on) {
        prefs(context).edit().putBoolean("cover_glow", on).apply();
    }

    /** Songs levelled to the same loudness by YouTube's own value (on by default); off leaves them as recorded. */
    public static boolean loudness(Context context) {
        return prefs(context).getBoolean("loudness", true);
    }

    static void setLoudness(Context context, boolean on) {
        prefs(context).edit().putBoolean("loudness", on).apply();
    }

    /** Home's "Listen again" as Speed dial, pages of 3x3 square tiles as YT Music has it (issue #264). Off: Home as it was. */
    static boolean speedDial(Context context) {
        return prefs(context).getBoolean("speed_dial", false);
    }

    static void setSpeedDial(Context context, boolean on) {
        prefs(context).edit().putBoolean("speed_dial", on).apply();
    }

    static boolean forgottenFavourites(Context context) {
        return prefs(context).getBoolean("forgotten_favourites", true);
    }

    static void setForgottenFavourites(Context context, boolean on) {
        prefs(context).edit().putBoolean("forgotten_favourites", on).apply();
    }

    static boolean isForgottenFavouritesShelf(@Nullable String title) {
        if (title == null) return false;
        String normalized = title.toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("forgotten")
                && (normalized.contains("favourit") || normalized.contains("favorit"));
    }

    /** Hide the Home-only personalized shelf without mutating the cached Home rows. */
    static List<StreamCloudMusicAdapter.Row> homeRows(Context context, List<StreamCloudMusicAdapter.Row> rows) {
        if (forgottenFavourites(context)) return rows;
        List<StreamCloudMusicAdapter.Row> visible = new ArrayList<>(rows.size());
        for (StreamCloudMusicAdapter.Row row : rows) {
            if (row.shelf == null || !isForgottenFavouritesShelf(row.shelf.title)) visible.add(row);
        }
        return visible;
    }

    /** Streaming quality on mobile data; until picked, the same as on Wi-Fi (what one setting did). */
    static int mobileStreamQuality(Context context) {
        return prefs(context).getInt("stream_quality_mobile", streamQuality(context));
    }

    static void setMobileStreamQuality(Context context, int quality) {
        prefs(context).edit().putInt("stream_quality_mobile", quality).apply();
    }

    /** The phone is on mobile data (or any network it counts by the byte, such as a hotspot). */
    static boolean onMeteredNetwork(Context context) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        return cm != null && cm.isActiveNetworkMetered();
    }

    /**
     * The most a song's sound may take, in bits a second, for the network it streams on now (read at
     * each song's start): Normal stops at AAC's 128k, Low at Opus' 70k.
     */
    public static int maxAudioBitrate(Context context) {
        int quality = onMeteredNetwork(context) ? mobileStreamQuality(context) : streamQuality(context);
        switch (quality) {
            case STREAM_NORMAL: return 135_000;
            case STREAM_LOW: return 72_000;
            default: return Integer.MAX_VALUE;
        }
    }

    /** What a song's Download takes, always sound only: High (AAC 128 kbps) or Low (AAC 48 kbps). */
    static int downloadQuality(Context context) {
        return prefs(context).getInt("download_quality", 0) == com.newtube.mobile.downloads.DownloadPicker.AUDIO_LOW
                ? com.newtube.mobile.downloads.DownloadPicker.AUDIO_LOW : com.newtube.mobile.downloads.AutoDownload.AUDIO;
    }

    static void setDownloadQuality(Context context, int quality) {
        prefs(context).edit().putInt("download_quality", quality).apply();
    }

    /** Whether a song's Download also saves its lyrics, so they show with no internet. */
    static boolean downloadLyrics(Context context) {
        return prefs(context).getBoolean("download_lyrics", true);
    }

    static void setDownloadLyrics(Context context, boolean on) {
        prefs(context).edit().putBoolean("download_lyrics", on).apply();
    }

    /** Issue #305: History is the account's YouTube Music history (read and written), not only the phone's. */
    static boolean historySync(Context context) {
        return prefs(context).getBoolean("history_sync", true);
    }

    static void setHistorySync(Context context, boolean on) {
        prefs(context).edit().putBoolean("history_sync", on).apply();
    }

    /** History syncs now: switched on, and signed in. */
    static boolean syncingHistory(Context context) {
        return historySync(context) && MusicApi.signedIn(context);
    }
}
