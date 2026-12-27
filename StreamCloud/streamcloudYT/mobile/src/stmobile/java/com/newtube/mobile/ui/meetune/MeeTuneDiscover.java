package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.ForwardingSimpleBasePlayer;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.HomePreviewPlayer;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.playback.StreamCloudMusicPlayerSkin;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

/**
 * MEETUNE (issue #410): Explore's Discover feed. One song a screen, swiped up for the next and down for
 * the one before; the song on screen plays right here (Home's preview player, sound on), so nothing opens.
 * Heart likes it on YouTube Music, + adds it to a playlist, the arrow opens it in MeeTune's player from
 * where it got to with the rest of the feed queued after it.
 *
 * <p>The songs: YouTube Music's radio around a song played lately (or one of Explore's), the ones already
 * played left out; near the end, the radio of the song on screen joins, so the feed follows the taste.
 * A media surface like the player: dark over the cover in both themes.
 */
class StreamCloudMusicDiscoverBase extends MobileActivity implements HomePreviewPlayer.Callback {
    /** Explore's Discover card. */
    static final String PAGE = "streamcloud:discover";

    static void open(Context context) {
        context.startActivity(new Intent(context, StreamCloudMusicDiscover.class));
    }

    /** Explore's first row: the Discover card, a song played lately as its cover. */
    static MusicApi.Shelf card(Context context) {
        MusicApi.Item card = new MusicApi.Item();
        card.kind = MusicApi.CARD;
        card.title = context.getString(R.string.streamcloud_music_discover);
        card.subtitle = context.getString(R.string.streamcloud_music_discover_summary);
        card.browseId = PAGE;
        List<MusicApi.Shelf> played = StreamCloudMusic.history(context);
        card.art = played.isEmpty() ? null : played.get(0).items.get(0).art;
        if (card.art == null) card.icon = R.drawable.ic_streamcloud_music_explore;
        MusicApi.Shelf shelf = new MusicApi.Shelf();
        shelf.items.add(card);
        return shelf;
    }

    private final List<MusicApi.Item> mSongs = new ArrayList<>();
    private final Set<String> mSeen = new HashSet<>();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private RecyclerView mPager;
    private LinearLayoutManager mLayout;
    private HomePreviewPlayer mPreview;
    private StreamCloudMusicPlayerSkin.GlowIcon mPlay;
    /** The song on screen's lyrics, for its flipped cover: null lines while asked, or when there are none. */
    @Nullable private String mLyricsId;
    @Nullable private List<CharSequence> mLyricLines;
    @Nullable private long[] mLyricTimes;
    private boolean mLyricsAsked;
    private int mLyricLit = -1;
    private ImageView mLike;
    private StreamCloudMusicPlayerSkin.GlowSeek mSeek;
    private TextView mElapsed;
    private TextView mRemaining;
    private ImageView mBackdrop;
    private boolean mSeeking;
    private View mLoading;
    private TextView mEmpty;
    private int mCurrent = -1;
    private boolean mPaused;
    /** The song would not play here: the play button opens it in the player instead. */
    private boolean mFailed;
    private boolean mLoadingMore;
    /** Opened in the player: back here it waits, paused, for a tap. */
    private boolean mHandedOff;
    private float mDp;
    /** On screen: off it (the app in the background) songs still change, without scrolling or haptics. */
    private boolean mStarted;
    @Nullable private MediaSession mSession;
    @Nullable private SongPlayer mSongPlayer;

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mSeeking) mSeek.setProgress(Math.round(mPreview.progress() * 1000));
            long at = mPreview.positionMs();
            long left = mPreview.remainingMs();
            mElapsed.setText(time(at));
            mRemaining.setText(left < 0 ? "" : "-" + time(left));
            followLyrics(at);
            mMain.postDelayed(this, 250);
        }
    };

    /** Over MeeTune, out of the back stack: with no parent there, closing it read as leaving the app. */
    @Override
    protected boolean isBackStackScreen() {
        return false;
    }

    @Override
    protected boolean shouldInsetContentForSystemBars() {
        return false; // the covers run under the bars; the controls take the insets themselves
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDp = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        TextureView sound = new TextureView(this); // the preview wants a surface; the song's picture is the cover
        root.addView(sound, new FrameLayout.LayoutParams(1, 1));
        sound.setAlpha(0f);
        mPreview = new HomePreviewPlayer(this, sound, this);
        mPreview.setMuted(false);
        startSession(mPreview.player());

        // One backdrop for the feed (the song on screen's cover at a few pixels, scaled up: soft light),
        // under the pages, so the cover glow the list draws under its pages shows.
        mBackdrop = new ImageView(this);
        mBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mBackdrop.setAlpha(0.7f);
        root.addView(mBackdrop, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x66000000, 0x80000000, 0xE6000000}));
        root.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        mPager = new RecyclerView(this);
        mLayout = new LinearLayoutManager(this, RecyclerView.VERTICAL, false);
        mPager.setLayoutManager(mLayout);
        mPager.setAdapter(new Pages());
        new PagerSnapHelper().attachToRecyclerView(mPager);
        CoverGlow.attach(mPager); // the covers' own-colour glow, as on MeeTune's lists
        mPager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
                if (state != RecyclerView.SCROLL_STATE_IDLE) return;
                int at = mLayout.findFirstCompletelyVisibleItemPosition();
                if (at >= 0 && at != mCurrent) select(at);
            }
        });
        root.addView(mPager, new FrameLayout.LayoutParams(-1, -1));

        mLoading = new ProgressBar(this);
        root.addView(mLoading, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        mEmpty = text(15, 0xB3FFFFFF, false);
        mEmpty.setGravity(Gravity.CENTER);
        mEmpty.setText(R.string.streamcloud_music_discover_empty);
        mEmpty.setVisibility(View.GONE);
        FrameLayout.LayoutParams emptyLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        emptyLp.setMargins(dp(32), 0, dp(32), 0);
        root.addView(mEmpty, emptyLp);

        View top = topBar();
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        View bottom = controls();
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            top.setPadding(dp(8), bars.top + dp(4), dp(8), dp(4));
            bottom.setPadding(dp(20), dp(8), dp(20), bars.bottom + dp(20));
            return insets;
        });
        setContentView(root);
        quietOthers();
        load(null);
    }

    private View topBar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x99000000, 0x00000000}));
        ImageView close = button(R.drawable.ic_sheet_close, 44, 24);
        close.setContentDescription(getString(R.string.streamcloud_music_back));
        close.setOnClickListener(v -> finish());
        bar.addView(close, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView title = text(17, 0xFFFFFFFF, true);
        title.setText(R.string.streamcloud_music_discover);
        bar.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        // Lyrics: the close's mirror; flips the cover over to the song's words (a sideways swipe on it too).
        ImageView lyrics = button(R.drawable.ic_streamcloud_music_lyrics, 44, 24);
        lyrics.setContentDescription(getString(R.string.streamcloud_music_lyrics));
        lyrics.setOnClickListener(v -> {
            Card card = card();
            if (card != null) flip(card, !card.flipped, 1);
        });
        bar.addView(lyrics, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END | Gravity.CENTER_VERTICAL));
        return bar;
    }

    private View controls() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false); // the bar's glow reaches past its ends
        box.setClipToPadding(false);
        mSeek = new StreamCloudMusicPlayerSkin.GlowSeek(this, null);
        mSeek.setPictureThumb(true);
        mSeek.setBackground(null);
        mSeek.setProgressDrawable(getDrawable(R.drawable.streamcloud_music_seek));
        mSeek.setThumb(new android.graphics.drawable.ColorDrawable(0));
        mSeek.setSplitTrack(false);
        mSeek.setPadding(0, 0, 0, 0);
        mSeek.setMax(1000);
        mSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                mSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                mSeeking = false;
                mPreview.seekTo(bar.getProgress() / 1000f);
            }
        });
        box.addView(mSeek, new LinearLayout.LayoutParams(-1, dp(28)));
        LinearLayout times = new LinearLayout(this);
        mElapsed = text(13, 0xB3FFFFFF, false);
        mRemaining = text(13, 0xB3FFFFFF, false);
        mRemaining.setGravity(Gravity.END);
        for (TextView t : new TextView[] {mElapsed, mRemaining}) {
            t.setFontFeatureSettings("tnum");
            times.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        box.addView(times, new LinearLayout.LayoutParams(-1, -2));

        // Play alone, a bare icon over the bar's glow: songs change by swiping, as a feed does.
        mPlay = glowIcon(R.drawable.ic_streamcloud_music_pause, 20);
        mPlay.setContentDescription(getString(R.string.streamcloud_music_play_pause));
        mPlay.setOnClickListener(v -> togglePlay());
        box.addView(wrap(mPlay, dp(112)), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        mLike = button(R.drawable.ic_streamcloud_music_heart, 48, 24);
        mLike.setContentDescription(getString(R.string.streamcloud_music_like));
        mLike.setOnClickListener(v -> {
            MusicApi.Item song = current();
            if (song != null) StreamCloudMusic.toggleLike(this, song, this::bindControls);
        });
        ImageView add = button(R.drawable.ic_player_playlist_add, 48, 24);
        add.setContentDescription(getString(R.string.mobile_menu_playlist_add));
        add.setOnClickListener(v -> {
            MusicApi.Item song = current();
            if (song != null) StreamCloudMusicLibrary.addSheet(this, song);
        });
        ImageView full = button(R.drawable.ic_streamcloud_music_mark, 48, 24); // StreamCloud Music mark, white like the rest: its player
        full.setContentDescription(getString(R.string.streamcloud_music_discover_open));
        full.setOnClickListener(v -> openInPlayer());
        for (View b : new View[] {mLike, add, full}) {
            row.addView(wrap(b, dp(48)), new LinearLayout.LayoutParams(0, dp(48), 1f));
        }
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    /** A button centred in its share of the row, at its own size. */
    private View wrap(View b, int side) {
        FrameLayout cell = new FrameLayout(this);
        cell.addView(b, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
        return cell;
    }

    private ImageView button(int icon, int sideDp, int iconDp) {
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setColorFilter(0xFFFFFFFF);
        int pad = dp((sideDp - iconDp) / 2f);
        b.setPadding(pad, pad, pad, pad);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        android.util.TypedValue ripple = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        b.setForeground(getDrawable(ripple.resourceId));
        b.setClickable(true);
        return b;
    }

    private StreamCloudMusicPlayerSkin.GlowIcon glowIcon(int icon, int padDp) {
        StreamCloudMusicPlayerSkin.GlowIcon b = new StreamCloudMusicPlayerSkin.GlowIcon(this, null);
        b.setImageResource(icon);
        b.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp));
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        android.util.TypedValue ripple = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        b.setBackgroundResource(ripple.resourceId);
        b.setClickable(true);
        return b;
    }

    private static String time(long ms) {
        long seconds = Math.max(0, ms) / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(AppFont.medium(this));
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    // ------------------------------------------------------------------ songs

    /** {@code seed} null: the first batch, around a song played lately. Else more, around {@code seed}. */
    private void load(@Nullable MusicApi.Item seed) {
        mLoadingMore = true;
        StreamCloudMusic.run(this, () -> {
            List<MusicApi.Item> played = new ArrayList<>();
            for (MusicApi.Shelf shelf : StreamCloudMusic.history(this)) played.addAll(shelf.items);
            MusicApi.Item from = seed;
            if (from == null && !played.isEmpty()) { // one of the last ten, so each visit starts elsewhere
                from = played.get(new java.util.Random().nextInt(Math.min(10, played.size())));
            }
            if (from == null) { // nothing played yet: a song from Explore
                for (MusicApi.Shelf shelf : MusicApi.browse(this, "FEmusic_explore", null)) {
                    for (MusicApi.Item item : shelf.items) {
                        if (from == null && item.kind == MusicApi.SONG && item.playable()) from = item;
                    }
                }
            }
            if (from == null) return new ArrayList<MusicApi.Item>();
            List<MusicApi.Item> radio = MusicApi.radio(this, from.videoId, "RDAMVM" + from.videoId);
            Set<String> heard = new HashSet<>();
            for (MusicApi.Item item : played) heard.add(item.videoId);
            List<MusicApi.Item> fresh = new ArrayList<>();
            for (MusicApi.Item item : radio) if (!heard.contains(item.videoId)) fresh.add(item);
            return fresh.size() >= 5 ? fresh : radio; // a small history's radio is mostly heard: keep it whole
        }, (songs, error) -> {
            mLoadingMore = false;
            mLoading.setVisibility(View.GONE);
            int before = mSongs.size();
            if (songs != null) {
                for (MusicApi.Item song : songs) {
                    if (song.videoId != null && mSeen.add(song.videoId)) mSongs.add(song);
                }
            }
            if (mSongs.size() > before) mPager.getAdapter().notifyItemRangeInserted(before, mSongs.size() - before);
            if (mSongs.isEmpty()) {
                mEmpty.setVisibility(View.VISIBLE);
            } else if (mCurrent < 0) {
                select(0);
                if (mSongs.size() > 1) mMain.postDelayed(this::swipeHint, 900);
            }
        });
    }

    /**
     * The first visit only, as Reels does: the page peeks up at the next song twice (the snap pulls it
     * back) under a pill saying so. Gone at the first touch.
     */
    private void swipeHint() {
        android.content.SharedPreferences prefs = StreamCloudMusic.prefs(this);
        if (isFinishing() || prefs.getBoolean("discover_swipe_hint", false)) return;
        prefs.edit().putBoolean("discover_swipe_hint", true).apply();
        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), dp(10), dp(18), dp(10));
        GradientDrawable glass = new GradientDrawable();
        glass.setCornerRadius(dp(999));
        glass.setColor(0x33FFFFFF);
        glass.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        pill.setBackground(glass);
        ImageView up = new ImageView(this);
        up.setImageResource(R.drawable.ic_chevron_right);
        up.setColorFilter(0xFFFFFFFF);
        up.setRotation(-90);
        pill.addView(up, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView words = text(14, 0xFFFFFFFF, true);
        words.setText(R.string.streamcloud_music_discover_swipe_hint);
        LinearLayout.LayoutParams wordsLp = new LinearLayout.LayoutParams(-2, -2);
        wordsLp.setMarginStart(dp(8));
        pill.addView(words, wordsLp);
        FrameLayout root = (FrameLayout) mPager.getParent();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        lp.topMargin = Math.round(root.getHeight() * 0.62f);
        root.addView(pill, lp);
        pill.setAlpha(0f);
        pill.setTranslationY(dp(12));
        pill.animate().alpha(1f).translationY(0).setDuration(260).start();
        up.animate().translationY(-dp(5)).setDuration(450).withEndAction(new Runnable() {
            @Override
            public void run() { // the chevron bobs while the pill shows
                if (!pill.isAttachedToWindow()) return;
                up.animate().translationY(up.getTranslationY() < 0 ? 0 : -dp(5)).setDuration(450).withEndAction(this).start();
            }
        }).start();
        Runnable peek = () -> mPager.smoothScrollBy(0, dp(150)); // the snap brings it back
        mMain.post(peek);
        mMain.postDelayed(peek, 1500);
        Runnable gone = () -> pill.animate().alpha(0f).setDuration(220).withEndAction(() -> root.removeView(pill)).start();
        mMain.postDelayed(gone, 4200);
        mPager.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView view, @NonNull android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    mMain.removeCallbacks(peek);
                    mMain.removeCallbacks(gone);
                    gone.run();
                    view.removeOnItemTouchListener(this);
                }
                return false;
            }
        });
    }

    @Nullable
    private MusicApi.Item current() {
        return mCurrent >= 0 && mCurrent < mSongs.size() ? mSongs.get(mCurrent) : null;
    }

    private void select(int at) {
        mCurrent = at;
        mFailed = false;
        mHandedOff = false;
        MusicApi.Item song = mSongs.get(at);
        quietOthers();
        mPaused = false;
        mPreview.setPaused(false);
        mPreview.play(song.videoId);
        mSeek.setProgress(0);
        mElapsed.setText("");
        mRemaining.setText("");
        askLyrics(song);
        com.bumptech.glide.Glide.with(this).load(song.art).override(24, 24)
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(400))
                .into(mBackdrop);
        StreamCloudMusic.checkLike(this, song.videoId, this::bindControls);
        bindControls();
        if (mSongPlayer != null) mSongPlayer.refresh(); // the notification's title and cover
        if (mStarted) Haptics.tick(mPager);
        for (int i = 0; i < mPager.getChildCount(); i++) { // the song left keeps its cover face up
            RecyclerView.ViewHolder other = mPager.getChildViewHolder(mPager.getChildAt(i));
            if (other instanceof Card && other.getBindingAdapterPosition() != at) faceUp((Card) other);
        }
        RecyclerView.ViewHolder holder = mPager.findViewHolderForAdapterPosition(at);
        if (holder != null) { // the cover settles in
            View cover = holder.itemView.findViewById(R.id.streamcloud_music_art_card);
            cover.setScaleX(0.92f);
            cover.setScaleY(0.92f);
            cover.animate().scaleX(1f).scaleY(1f).setDuration(320)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        }
        if (!mLoadingMore && at >= mSongs.size() - 4) load(song);
    }

    private void bindControls() {
        MusicApi.Item song = current();
        boolean liked = song != null && StreamCloudMusic.liked(song.videoId);
        mLike.setImageResource(liked ? R.drawable.ic_streamcloud_music_heart_filled : R.drawable.ic_streamcloud_music_heart);
        boolean showPlay = mPaused || mFailed;
        mPlay.setImageResource(showPlay ? R.drawable.ic_streamcloud_music_play : R.drawable.ic_streamcloud_music_pause);
    }

    private void togglePlay() {
        Haptics.click(mPlay);
        if (current() == null) return;
        if (mFailed) { // it would not play here: the player has its own ways to get it
            openInPlayer();
            return;
        }
        if (mHandedOff) { // back from the player: this song again, the player's song paused
            select(mCurrent);
            return;
        }
        mPaused = !mPaused;
        if (!mPaused) quietOthers();
        mPreview.setPaused(mPaused);
        bindControls();
    }

    /** Opens the song in MeeTune's player where it got to here, the rest of the feed after it; Reels closes. */
    private void openInPlayer() {
        MusicApi.Item song = current();
        if (song == null) return;
        long at = mFailed ? 0 : mPreview.positionMs();
        mPreview.stop();
        mHandedOff = true;
        mPaused = true;
        bindControls();
        StreamCloudMusic.play(this, song, at, new ArrayList<>(mSongs.subList(mCurrent + 1, mSongs.size())));
        // The feed lives on as the player's queue. Its Back goes to MeeTune (its parent screen), which left this
        // screen buried under the docked player: it closes once the player is over it.
        mMain.postDelayed(this::finish, 700);
    }

    /** The feed's song is the one heard: MeeTune's (or a video's) playback pauses. */
    private static void quietOthers() {
        androidx.media3.exoplayer.ExoPlayer player = MiniPlayerBridge.getPlayer();
        if (player != null && player.getPlayWhenReady()) player.pause();
    }

    // ------------------------------------------------------------------ HomePreviewPlayer.Callback

    @Override
    public void onFrame() {
    }

    @Override
    public void onCues(@NonNull CharSequence text) {
    }

    @Override
    public void onCaptionsAvailable(boolean available) {
    }

    @Override
    public void onEnded() {
        if (mPreview.videoId() == null) { // would not play (the preview's player gives up on its own)
            mFailed = true;
            bindControls();
            return;
        }
        step(1); // on to the next, as a feed does
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onStart() {
        super.onStart();
        mStarted = true;
        mMain.post(mTick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        mStarted = false; // MEETUBE(issue #432): the song plays on in the background, as MeeTune's player does
        mMain.removeCallbacks(mTick);
    }

    @Override
    protected void onDestroy() {
        mMain.removeCallbacksAndMessages(null);
        stopSession();
        mPreview.release();
        super.onDestroy();
    }

    /** The next ({@code by} 1) or previous (-1) song: scrolled to on screen, straight to it off screen. */
    private void step(int by) {
        int to = mCurrent + by;
        if (to < 0 || to >= mSongs.size()) return;
        if (mStarted) {
            mPager.smoothScrollToPosition(to);
        } else { // no frames in the background: a smooth scroll would never settle and select
            mPager.scrollToPosition(to);
            select(to);
        }
    }

    // ------------------------------------------------------------------ MEETUBE(issue #432) background play

    /**
     * The feed's player as a media session, served by {@link StreamCloudMusicDiscoverService}: the media
     * notification, the foreground that keeps it playing with the app in the background, and a tap that
     * comes back here at the song playing. It takes audio focus as music does, and its pauses (a call,
     * headphones out, the notification) show on the play button.
     */
    private void startSession(ExoPlayer player) {
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true);
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                if (mPaused == playWhenReady && !mHandedOff) {
                    mPaused = !playWhenReady;
                    bindControls();
                }
            }
        });
        mSongPlayer = new SongPlayer(player);
        PendingIntent back = PendingIntent.getActivity(this, 0, new Intent(this, StreamCloudMusicDiscover.class)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            mSession = new MediaSession.Builder(this, mSongPlayer)
                    .setId("meetune-discover-" + System.identityHashCode(this))
                    .setSessionActivity(back)
                    .build();
            StreamCloudMusicDiscoverService.sSession = mSession;
            startService(new Intent(this, StreamCloudMusicDiscoverService.class));
            com.newtube.mobile.ui.playback.MobilePlaybackService.refreshNotification(); // its tap opens the reel now
        } catch (RuntimeException e) { // no session: the feed still plays on screen
            android.util.Log.w("StreamCloudMusicDiscover", "No background session: " + e);
            stopSession();
        }
    }

    private void stopSession() {
        if (mSession == null) return;
        if (StreamCloudMusicDiscoverService.sSession == mSession) {
            StreamCloudMusicDiscoverService.sSession = null;
            stopService(new Intent(this, StreamCloudMusicDiscoverService.class));
            com.newtube.mobile.ui.playback.MobilePlaybackService.refreshNotification(); // and its own player again
        }
        mSession.release();
        mSession = null;
    }

    /** The preview's player as the session shows it: the feed's song, and next and previous through the feed. */
    private final class SongPlayer extends ForwardingSimpleBasePlayer {
        SongPlayer(Player player) {
            super(player);
        }

        void refresh() {
            invalidateState();
        }

        @NonNull
        @Override
        protected State getState() {
            State state = super.getState();
            State.Builder shown = state.buildUpon().setAvailableCommands(state.availableCommands.buildUpon()
                    .addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS).build());
            MusicApi.Item song = current();
            if (song != null) {
                MediaMetadata.Builder metadata = state.currentMetadata.buildUpon()
                        .setTitle(song.title).setDisplayTitle(song.title).setArtist(song.subtitle);
                if (song.art != null) metadata.setArtworkUri(Uri.parse(song.art));
                shown.setPlaylist(state.timeline, state.currentTracks, metadata.build());
            }
            return shown.build();
        }

        @NonNull
        @Override
        protected ListenableFuture<?> handleSeek(int mediaItemIndex, long positionMs, int seekCommand) {
            if (seekCommand == COMMAND_SEEK_TO_NEXT || seekCommand == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) {
                step(1);
                return Futures.immediateVoidFuture();
            }
            if (seekCommand == COMMAND_SEEK_TO_PREVIOUS || seekCommand == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
                step(-1);
                return Futures.immediateVoidFuture();
            }
            return super.handleSeek(mediaItemIndex, positionMs, seekCommand);
        }
    }

    private int dp(float v) {
        return Math.round(v * mDp);
    }

    // ------------------------------------------------------------------ lyrics on the cover's back

    /** The song on screen's page, or null while none is. */
    @Nullable
    private Card card() {
        RecyclerView.ViewHolder holder = mCurrent >= 0 ? mPager.findViewHolderForAdapterPosition(mCurrent) : null;
        return holder instanceof Card ? (Card) holder : null;
    }

    private void askLyrics(MusicApi.Item song) {
        String id = song.videoId;
        mLyricsId = id;
        mLyricLines = null;
        mLyricTimes = null;
        mLyricsAsked = false;
        mLyricLit = -1;
        if (id == null) return;
        StreamCloudMusicPlayerSkin.findLyrics(this, id, song.title, song.artist != null ? song.artist : song.subtitle, (lines, times) -> {
            if (!id.equals(mLyricsId) || isDestroyed()) return; // an answer for a song swiped past
            mLyricsAsked = true;
            mLyricLines = lines;
            mLyricTimes = times;
            mLyricLit = -1;
            Card card = card();
            if (card != null && card.flipped) fillLyrics(card);
        });
    }

    /**
     * Turns {@code card} over, about its upright axis, the way {@code direction} (1 right, -1 left)
     * points: a quick half turn to edge-on, the faces swap there, then it eases flat the rest of the way.
     */
    private void flip(Card card, boolean toBack, int direction) {
        if (card.flipped == toBack) return;
        card.flipped = toBack;
        Haptics.click(card.card);
        View face = card.card;
        face.setCameraDistance(12000 * mDp);
        face.animate().cancel();
        face.animate().rotationY(direction * 90f).setDuration(170)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f))
                .withEndAction(() -> {
                    showFace(card, toBack);
                    face.setRotationY(-direction * 90f);
                    face.animate().rotationY(0f).setDuration(320)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f))
                            .withEndAction(null).start();
                }).start();
    }

    /** Straight back to the cover, no turn (the song swiped away). */
    private void faceUp(Card card) {
        if (!card.flipped) return;
        card.flipped = false;
        card.card.animate().cancel();
        card.card.setRotationY(0f);
        showFace(card, false);
    }

    private void showFace(Card card, boolean back) {
        card.back.setVisibility(back ? View.VISIBLE : View.GONE);
        if (android.os.Build.VERSION.SDK_INT >= 31) { // the cover blurred under the words
            card.art.setRenderEffect(back ? android.graphics.RenderEffect.createBlurEffect(
                    24 * mDp, 24 * mDp, android.graphics.Shader.TileMode.CLAMP) : null);
        }
        if (back) fillLyrics(card);
    }

    /** The back's words: timed lines dim but the sung one, untimed all bright; either scrolls under a finger. */
    private void fillLyrics(Card card) {
        card.lines.removeAllViews();
        card.scroll.scrollTo(0, 0);
        mLyricLit = -1;
        List<CharSequence> lines = mLyricLines;
        if (lines == null) {
            TextView note = lyricLine(getString(mLyricsAsked ? R.string.streamcloud_music_lyrics_none : R.string.streamcloud_music_lyrics_finding));
            note.setTextColor(0xB3FFFFFF);
            card.lines.addView(note);
            card.scroll.setTag(null);
            return;
        }
        boolean timed = mLyricTimes != null;
        for (CharSequence line : lines) {
            TextView row = lyricLine(line.toString().trim().isEmpty() ? (timed ? "♪" : "") : line);
            row.setTextColor(timed ? 0x59FFFFFF : 0xE6FFFFFF);
            card.lines.addView(row);
        }
        card.scroll.setTag(timed ? Boolean.TRUE : null); // timed: followLyrics keeps the sung line in view
        if (timed) followLyrics(mPreview.positionMs());
    }

    private TextView lyricLine(CharSequence text) {
        TextView line = new TextView(this);
        line.setText(text);
        line.setTextSize(19);
        line.setTypeface(AppFont.medium(this));
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, dp(6), 0, dp(6));
        line.setLineSpacing(0, 1.1f);
        return line;
    }

    /** Timed lyrics on a flipped cover: the line being sung lit and eased to the middle. */
    private void followLyrics(long positionMs) {
        Card card = card();
        long[] times = mLyricTimes;
        if (card == null || !card.flipped || times == null || card.scroll.getTag() == null) return;
        int lit = -1;
        for (int i = 0; i < times.length && i < card.lines.getChildCount() && times[i] <= positionMs; i++) lit = i;
        if (lit == mLyricLit) return;
        if (mLyricLit >= 0 && mLyricLit < card.lines.getChildCount()) {
            ((TextView) card.lines.getChildAt(mLyricLit)).setTextColor(0x59FFFFFF);
        }
        mLyricLit = lit;
        if (lit < 0) return;
        TextView line = (TextView) card.lines.getChildAt(lit);
        line.setTextColor(0xFFFFFFFF);
        if (android.os.SystemClock.uptimeMillis() - card.touchedAt < 3000) return; // a finger is reading ahead
        int y = line.getTop() + line.getHeight() / 2 - card.scroll.getHeight() / 2;
        card.scroll.smoothScrollTo(0, Math.max(0, y));
    }

    // ------------------------------------------------------------------ pages

    /** A song's page: its cover card, whose back holds the lyrics. */
    private final class Card extends RecyclerView.ViewHolder {
        MaterialCardView card;
        ImageView art;
        View back;
        android.widget.ScrollView scroll;
        LinearLayout lines;
        boolean flipped;
        /** When a finger was last on the back: the sung line waits a moment before taking the view back. */
        long touchedAt;

        Card(View page) {
            super(page);
        }
    }

    private final class Pages extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FrameLayout page = new FrameLayout(parent.getContext());
            page.setLayoutParams(new RecyclerView.LayoutParams(-1, -1));
            Card holder = new Card(page);

            LinearLayout column = new LinearLayout(parent.getContext());
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            int side = Math.min(Math.round(parent.getWidth() * 0.78f), Math.round(parent.getHeight() * 0.38f));
            // A sideways swipe on the cover turns it over; a tap still plays and pauses. The pager is asked to
            // keep out as soon as a drag goes more sideways than up (a swipe drifts a little, and the feed took
            // that drift for its own). On the back the words scroll under the finger, so the feed waits there too.
            int slop = android.view.ViewConfiguration.get(parent.getContext()).getScaledTouchSlop();
            float[] down = new float[2];
            MaterialCardView card = new MaterialCardView(parent.getContext()) {
                private boolean mSideways;

                @Override
                public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                    float dx = event.getRawX() - down[0], dy = event.getRawY() - down[1];
                    switch (event.getActionMasked()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            down[0] = event.getRawX();
                            down[1] = event.getRawY();
                            mSideways = false;
                            if (holder.flipped) getParent().requestDisallowInterceptTouchEvent(true);
                            break;
                        case android.view.MotionEvent.ACTION_MOVE:
                            if (!mSideways && Math.abs(dx) > slop / 2f && Math.abs(dx) > Math.abs(dy)) {
                                mSideways = true;
                                getParent().requestDisallowInterceptTouchEvent(true);
                            }
                            break;
                        case android.view.MotionEvent.ACTION_UP:
                            if (mSideways && Math.abs(dx) > dp(40) && Math.abs(dx) > Math.abs(dy)) {
                                flip(holder, !holder.flipped, dx > 0 ? 1 : -1);
                                event.setAction(android.view.MotionEvent.ACTION_CANCEL); // the swipe was no tap
                            }
                            break;
                        default:
                            break;
                    }
                    if (holder.flipped) holder.touchedAt = android.os.SystemClock.uptimeMillis();
                    return super.dispatchTouchEvent(event);
                }
            };
            card.setId(R.id.streamcloud_music_art_card);
            card.setRadius(dp(20));
            card.setCardElevation(0); // the cover glow is its light
            card.setStrokeWidth(0);
            card.setCardBackgroundColor(0xFF1A1A1A);
            ImageView art = new ImageView(parent.getContext());
            art.setId(R.id.streamcloud_music_art);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(art, new FrameLayout.LayoutParams(-1, -1));
            // The back: the blurred cover darkened, the words over it.
            FrameLayout back = new FrameLayout(parent.getContext());
            back.setBackgroundColor(0xA6000000);
            back.setVisibility(View.GONE);
            android.widget.ScrollView scroll = new android.widget.ScrollView(parent.getContext());
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setFadingEdgeLength(dp(28));
            scroll.setVerticalFadingEdgeEnabled(true);
            LinearLayout lines = new LinearLayout(parent.getContext());
            lines.setOrientation(LinearLayout.VERTICAL);
            lines.setPadding(dp(18), dp(24), dp(18), dp(24)); // inside the scroll: the fade sits at the card's edge
            scroll.addView(lines, new FrameLayout.LayoutParams(-1, -2));
            back.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
            card.addView(back, new FrameLayout.LayoutParams(-1, -1));
            card.setOnClickListener(v -> togglePlay());
            holder.card = card;
            holder.art = art;
            holder.back = back;
            holder.scroll = scroll;
            holder.lines = lines;
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(side, side);
            cardLp.bottomMargin = dp(28);
            column.addView(card, cardLp);
            TextView title = text(24, 0xFFFFFFFF, true);
            title.setId(R.id.streamcloud_music_title);
            title.setGravity(Gravity.CENTER);
            column.addView(title, new LinearLayout.LayoutParams(-1, -2));
            TextView artist = text(16, 0xB3FFFFFF, false);
            artist.setId(R.id.streamcloud_music_subtitle);
            artist.setGravity(Gravity.CENTER);
            artist.setMaxLines(1);
            LinearLayout.LayoutParams artistLp = new LinearLayout.LayoutParams(-1, -2);
            artistLp.topMargin = dp(6);
            column.addView(artist, artistLp);
            FrameLayout.LayoutParams columnLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
            // Centred between the top bar and the controls: a FrameLayout shifts a centred child by its whole
            // bottom margin, so half the controls' extra height over the bar's.
            columnLp.setMargins(dp(28), 0, dp(28), dp(80));
            page.addView(column, columnLp);
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            MusicApi.Item song = mSongs.get(position);
            View page = holder.itemView;
            faceUp((Card) holder); // a reused page comes cover up
            ((TextView) page.findViewById(R.id.streamcloud_music_title)).setText(song.title);
            ((TextView) page.findViewById(R.id.streamcloud_music_subtitle)).setText(song.artist != null ? song.artist : song.subtitle);
            ImageView art = page.findViewById(R.id.streamcloud_music_art);
            String big = song.art != null ? MusicApi.sized(song.art, 544) : null;
            Glide.with(art).load(big).placeholder(new StreamCloudMusicCover(song.title)).into(art);
        }

        @Override
        public int getItemCount() {
            return mSongs.size();
        }
    }
}
