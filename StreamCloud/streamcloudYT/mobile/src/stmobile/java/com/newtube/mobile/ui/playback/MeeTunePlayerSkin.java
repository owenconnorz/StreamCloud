package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.media.AudioManager;
import android.os.Build;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.GlassView;
import com.newtube.mobile.ui.common.GlowProgressBar;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic;
import com.newtube.mobile.ui.streamcloudmusic.games.GamesPage;

import java.util.List;
import java.util.Locale;

/**
 * MEETUNE: the music look of {@link MobilePlaybackActivity}. The activity keeps owning the player
 * (so a song gets the video path's source planning and 403 recovery); this view only covers the
 * watch page while a MeeTune song plays and drives the player through {@link Controls}.
 */
class StreamCloudMusicPlayerSkinBase {
    interface Controls {
        long position();

        long duration();

        boolean playing();

        /** A live stream (a 24/7 station): its seekable window grows while it plays, so no fixed length. */
        boolean live();

        void playPause();

        void seek(long positionMs);

        void previous();

        void next();

        void minimize();

        void cast();

        /** The song's comments are there to open (its comments key came in). */
        boolean hasComments();

        void comments();

        /** YouTube's suggestions: the queue page's list until the radio is in. */
        java.util.List<Video> related();

        /** A song tapped on the queue page plays now. */
        void play(Video video);

        void like();

        boolean liked();

        void more();

        @Nullable
        Format audioFormat();

        /** MEETUNE(video song): the player, for its picture in the cover's place. */
        @Nullable
        androidx.media3.exoplayer.ExoPlayer player();

        /** MEETUNE(video song): the picture goes back to the video player's own view. */
        void videoBack();
    }

    private static final long TICK_MS = 250; // the sung line keeps up

    private final View mRoot;
    private final Controls mControls;
    private final ImageView mBg;
    private final StreamCloudMusicPulse mPulse;
    private final ImageView mArt;
    private final TextView mFormat;
    private final TextView mTitle;
    private final TextView mArtist;
    private final ImageView mLike;
    private final SeekBar mSeek;
    private final TextView mElapsed;
    private final TextView mRemaining;
    private final ImageView mPlay;
    private final SeekBar mVolume;
    private final AudioManager mAudio;
    private boolean mSeeking;
    private static final int NORMAL = 0;
    private static final int LYRICS = 1; // the lyrics over the controls
    private static final int FULL = 2; // the lyrics, the whole page
    private static final int QUEUE = 3; // what plays now and next, over the bar
    private static final int GAMES = 4;
    @Nullable private GamesPage mGamesPage;
    private final OnBackPressedCallback mGamesBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            backFromGames();
        }
    };
    private static final long LEAD_MS = 120; // a line lights as it starts (switched on time, not on the tick)
    private static final long HANDS_OFF_MS = 4_000;
    private int mMode = NORMAL;
    private final View mPage;
    private final View mControlsColumn;
    private final View mTitleRow;
    private final View mLineRow;
    private final TextView mLine;
    private final ScrollView mLyricsScroll;
    private final LinearLayout mLyricLines;
    private final ImageView mHeadLike;
    private final ImageView mHeadMore;
    private final ImageView mLyricsButton;
    private android.graphics.drawable.Drawable mLyricsButtonBg;
    /** Customize's Glacier player style: the same page restyled once, at build (applyGlacier). */
    private final boolean mGlacier;
    /** Glastic Glacier: Glacier's layout with see-through glass in place of its solid fills. */
    private final boolean mGlastic;
    /** Classic: the former Now Playing composition, rendered with MeeTune's current playback controls. */
    private final boolean mClassic;
    /** Metro: a square cover and the warm, album-colour player shown in the supplied reference. */
    private final boolean mMetro;
    /** The cover a rounded card (Customize's Cover as a card, or Minimal's Plain) or a record, not edge to edge. */
    private final boolean mCard;
    /** Minimal: the cover full screen wide, plain icons with no glass, its own Player appearance options. */
    private final boolean mMinimal;
    /** The Cover style (StreamCloudMusic.ART_*), and Minimal's Player theme (StreamCloudMusic.THEME_*). */
    private final int mArtStyle, mTheme;
    /** Minimal's 4:3 cover art: the full-screen cover taller than wide. */
    private final boolean mTall;
    /** Show total duration: the song's length in the countdown's place. */
    private final boolean mTotalRest;
    /** Minimal's Legacy theme: slow blobs in the cover's colours behind the page. */
    @Nullable private Blobs mBlobs;
    /** What the page was built from (StreamCloudMusic.playerLook). */
    private final String mLook;
    /** The card's glow in its cover's colour (Cover glow on), behind it in the glass source. */
    @Nullable private CardGlow mCardGlow;
    private final int mStyle;
    @Nullable private android.graphics.drawable.GradientDrawable mLyricsOn;
    @Nullable
    private Lyrics mLyrics;
    @Nullable private LinearLayout mClassicHeader;
    @Nullable private TextView mClassicTrackTitle;
    @Nullable private View mMetroBackdrop;
    @Nullable private android.graphics.drawable.GradientDrawable mMetroGradient;
    @Nullable private android.graphics.drawable.GradientDrawable mMetroPlayFill;
    @Nullable private View mMetroTopCenter;
    @Nullable private View mMetroCast;
    /** The menu's Lyrics offset, this song's: a positive one lights each line sooner. */
    private long mLyricsOffset;
    private boolean mLyricsAsked;
    private int mSung = -2;
    private long mTouchedAt = -HANDS_OFF_MS;
    @Nullable
    private String mVideoId;
    private boolean mNextArtFetched;
    /** The play state the last update saw (null before the first): a change pops the title. */
    @Nullable private Boolean mWasPlaying;

    /**
     * Play: the title swells a little and springs back with a soft bounce. Pause: it dips a little and
     * settles the same way. Scaled from its left edge, where the text starts, so it never shifts.
     */
    private void popTitle(boolean playing) {
        mTitle.setPivotX(0);
        mTitle.setPivotY(mTitle.getHeight() / 2f);
        float to = playing ? 1.08f : 0.94f;
        mTitle.animate().cancel();
        mTitle.animate().scaleX(to).scaleY(to).setDuration(140)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> mTitle.animate().scaleX(1f).scaleY(1f).setDuration(420)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.6f)).start())
                .start();
    }
    /** Songs whose maxresdefault the next-song fetch found missing (a failed load isn't cached). */
    private static final java.util.Set<String> NO_MAXRES = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            // Issue #488: under a menu or sheet the player rests; each tick redrew it (glass and all)
            // and the menu's scrolling hitched once a second. Split screen still shows it unfocused.
            android.content.Context c = mRoot.getContext();
            if (!mRoot.hasWindowFocus() && !(Build.VERSION.SDK_INT >= 24 && c instanceof android.app.Activity
                    && ((android.app.Activity) c).isInMultiWindowMode())) {
                mPulse.setRunning(false);
                mRoot.postDelayed(this, TICK_MS);
                return;
            }
            update();
            sweep(StreamCloudMusic.videoSongLoading());
            boolean moving = mVideoSong || (mCanvasClip != null && mCanvasLevel > 0f);
            // A cover-only song: its blurred cover breathes with the bass.
            mPulse.setRunning(!moving && mCanvasClip == null && mControls.playing() && !MiniPlayerBridge.isActive()
                    && StreamCloudMusic.ambient(mRoot.getContext()) && StreamCloudMusic.beatPulse(mRoot.getContext()));
            if (moving && !MiniPlayerBridge.isActive()) { // the ambient follows a moving picture
                if (mVideoSong) holdVideo();
                int speed = StreamCloudMusic.ambientSpeed(mRoot.getContext());
                if (++mVideoTicks % AMBIENT_TICKS[speed] == 0) videoAmbient(AMBIENT_MELT_MS[speed]);
            }
            mRoot.postDelayed(this, TICK_MS);
        }
    };

    StreamCloudMusicPlayerSkinBase(ViewGroup parent, Controls controls) {
        mControls = controls;
        Context context = parent.getContext();
        mStyle = StreamCloudMusic.playerStyle(context);
        mLook = StreamCloudMusic.playerLook(context);
        mMinimal = mStyle == StreamCloudMusic.STYLE_MINIMAL;
        mClassic = mStyle == StreamCloudMusic.STYLE_CLASSIC;
        mMetro = mStyle == StreamCloudMusic.STYLE_METRO;
        mGlacier = StreamCloudMusic.glacierPlayer(context);
        mGlastic = mStyle == StreamCloudMusic.STYLE_GLASTIC;
        mArtStyle = StreamCloudMusic.coverStyle(context);
        mTheme = mMinimal ? StreamCloudMusic.minimal(context, StreamCloudMusic.MIN_THEME) : StreamCloudMusic.THEME_SIMPLE;
        mCard = mArtStyle != StreamCloudMusic.ART_IMMERSIVE;
        mTall = mMinimal && !mCard && StreamCloudMusic.minimal(context, StreamCloudMusic.MIN_TALL) == 1;
        mTotalRest = StreamCloudMusic.totalTime(context);
        mTotalShown = mTotalRest;
        mRoot = LayoutInflater.from(context).inflate(R.layout.streamcloud_music_player, parent, false);
        parent.addView(mRoot);
        mRoot.setElevation(100f); // over the watch page and its controls
        mBg = mRoot.findViewById(R.id.streamcloud_music_player_bg);
        mPulse = new StreamCloudMusicPulse(mBg);
        mArt = mRoot.findViewById(R.id.streamcloud_music_player_art);
        mFormat = mRoot.findViewById(R.id.streamcloud_music_player_format);
        mTitle = mRoot.findViewById(R.id.streamcloud_music_player_title);
        // Issue #488: the title's marquee redrew the whole player every frame under the menus, so their
        // scrolling stuttered: it rests while a menu or sheet has the focus, and runs on after.
        mTitle.getViewTreeObserver().addOnWindowFocusChangeListener(focus -> mTitle.setSelected(focus && !mFlying));
        mArtist = mRoot.findViewById(R.id.streamcloud_music_player_artist);
        mLike = mRoot.findViewById(R.id.streamcloud_music_player_like);
        mSeek = mRoot.findViewById(R.id.streamcloud_music_player_seek);
        ((GlowSeek) mSeek).setPictureThumb(true); // MeeTune's own seek bar picture, when one is picked
        mElapsed = mRoot.findViewById(R.id.streamcloud_music_player_elapsed);
        mRemaining = mRoot.findViewById(R.id.streamcloud_music_player_remaining);
        mPlay = mRoot.findViewById(R.id.streamcloud_music_player_play);
        mVolume = mRoot.findViewById(R.id.streamcloud_music_player_volume);
        mAudio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        mPage = mRoot.findViewById(R.id.streamcloud_music_player_lyrics_page);
        mControlsColumn = mRoot.findViewById(R.id.streamcloud_music_player_controls);
        mTitleRow = mRoot.findViewById(R.id.streamcloud_music_player_title_row);
        mLineRow = mRoot.findViewById(R.id.streamcloud_music_player_line_row);
        mLineRipple = mLineRow.getBackground();
        mLine = mRoot.findViewById(R.id.streamcloud_music_player_line);
        mLyricsScroll = mRoot.findViewById(R.id.streamcloud_music_player_lyrics_scroll);
        mLyricLines = mRoot.findViewById(R.id.streamcloud_music_player_lyrics_lines);
        mHeadLike = mRoot.findViewById(R.id.streamcloud_music_player_head_like);
        mHeadMore = mRoot.findViewById(R.id.streamcloud_music_player_head_more);
        mLyricsButton = mRoot.findViewById(R.id.streamcloud_music_player_lyrics);
        mLyricsButtonBg = mLyricsButton.getBackground();
        mQueuePage = mRoot.findViewById(R.id.streamcloud_music_player_queue_page);
        mQueueClose = mRoot.findViewById(R.id.streamcloud_music_player_queue_close);
        mQueueSearch = mRoot.findViewById(R.id.streamcloud_music_player_queue_search);
        mQueueList = mRoot.findViewById(R.id.streamcloud_music_player_queue_list);
        mQueueList.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(context));
        mQueueList.setAdapter(mQueue);
        mQueueList.setItemAnimator(null); // the dragged row moves by itself; a refresh never cross-fades
        mQueueDrag.attachToRecyclerView(mQueueList);
        mQueueClose.setOnClickListener(v -> {
            if (mMode == GAMES) backFromGames();
            else setMode(NORMAL);
        });
        mQueueSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override public void afterTextChanged(android.text.Editable s) {
                refreshQueue();
            }
        });

        mBg.setScaleX(1.3f);
        mBg.setScaleY(1.3f);
        // The cover centres in the space above the controls: fitted again whenever they are laid out, not
        // only when the cover comes in. In the layout, never posted: by then a fold's transition (setFocus)
        // has put the column back at its old place to animate it, and the cover stayed up there. Here it
        // glides with the fold.
        mRoot.findViewById(R.id.streamcloud_music_player_controls).addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> fitArt());
        applyAmbient();
        mArt.setOutlineProvider(new android.view.ViewOutlineProvider() { // round as it lands on the pill
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                float half = view.getHeight() / 2f; // a record: round, until it flies and firms up into the pill's tile
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        disc() ? mArtCorner > 0f ? mArtCorner : half : Math.max(mArtCorner, mArtRest));
            }
        });
        mArt.setClipToOutline(true);
        ((FadeImage) mArt).setFeather(!mCard && !mMinimal);
        ((FadeImage) mArt).setDisc(disc() ? mArtStyle : 0);
        if (mCard) {
            ((FadeImage) mArt).setFade(0f);
            mArtRest = 20 * mRoot.getResources().getDisplayMetrics().density;
            if (!mMinimal && StreamCloudMusic.coverGlow(context)) {
                mCardGlow = new CardGlow(context);
                ViewGroup source = (ViewGroup) mArt.getParent();
                source.addView(mCardGlow, source.indexOfChild(mArt), new ViewGroup.LayoutParams(0, 0));
                mArt.getViewTreeObserver().addOnPreDrawListener(() -> {
                    followGlow();
                    return true;
                });
            }
        }
        // The art at the top, full width, as tall as its own shape: a square cover square, a wide
        // video still whole (never cropped to its middle).
        mArt.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitArt());
        frostButtons(mRoot.findViewById(R.id.streamcloud_music_player_controls), mRoot.findViewById(R.id.streamcloud_music_player_source));
        frostButtons(mRoot.findViewById(R.id.streamcloud_music_player_head), mRoot.findViewById(R.id.streamcloud_music_player_source));
        // The name's box clips again: unclipped, the scrolling title ran out past its left edge.
        ((ViewGroup) mTitle.getParent()).setClipChildren(true);
        View handle = mRoot.findViewById(R.id.streamcloud_music_player_handle);
        View controlsColumn = mRoot.findViewById(R.id.streamcloud_music_player_controls);
        int pad = controlsColumn.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(mRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            controlsColumn.setPadding(controlsColumn.getPaddingLeft(), controlsColumn.getPaddingTop(),
                    controlsColumn.getPaddingRight(), pad + bars.bottom);
            return insets;
        });
        // The handle sits just under the status bar: the page may already start below it (it did,
        // and the handle came a whole status bar lower on the art).
        mRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            android.view.WindowInsets window = mRoot.getRootWindowInsets();
            // The bar's height even while it is hidden (back from the video's full screen it was, and the
            // handle rose into the camera hole), and never above the cutout.
            WindowInsetsCompat compat = window == null ? null : WindowInsetsCompat.toWindowInsetsCompat(window);
            int top = compat == null ? 0 : Math.max(
                    compat.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top,
                    compat.getInsets(WindowInsetsCompat.Type.displayCutout()).top);
            int[] at = new int[2];
            mRoot.getLocationOnScreen(at);
            int below = Math.max(0, top - (at[1] - Math.round(mRoot.getTranslationY())));
            handle.setTranslationY(below);
            if (mClassicHeader != null) mClassicHeader.setTranslationY(below);
            if (mMetroTopCenter != null) mMetroTopCenter.setTranslationY(below);
            if (mMetroCast != null) mMetroCast.setTranslationY(below);
            View bestPart = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
            if (mCard && mGlacier) bestPart.setTranslationY(below); // beside it
            mQueueClose.setTranslationY(below);
            padPageTop();
        });
        mControlsColumn.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            padPage();
            fitLandColumn();
        });
        mButtonRow = (View) mRoot.findViewById(R.id.streamcloud_music_player_queue).getParent().getParent().getParent();
        mRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            applyLand();
            if (mLand) mRoot.post(this::fitArt); // the handle may have moved (status bar): the card stays under it
            else if (mCard) fitArt();
        });
        mRoot.getViewTreeObserver().addOnPreDrawListener(() -> {
            footLyrics();
            return true;
        });

        handle.setOnClickListener(v -> mControls.minimize());
        // MEETUBE(issue #380): a double tap on the cover's left or right side seeks back or forward,
        // as on a video. The page takes every touch (clickable), so it sees the taps the buttons don't;
        // the swipe down still minimizes (the container intercepts drags).
        android.view.GestureDetector taps = new android.view.GestureDetector(mRoot.getContext(),
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(android.view.MotionEvent e) {
                        return seekFromCover(e.getRawX(), e.getRawY());
                    }

                    @Override
                    public void onLongPress(@androidx.annotation.NonNull android.view.MotionEvent e) {
                        if (!onCover(e.getRawX(), e.getRawY()) || mVideo == null) return;
                        mSwipeDown = null; // the info sheet took this touch: its release is no swipe
                        Context host = mRoot.getContext();
                        while (host instanceof android.content.ContextWrapper && !(host instanceof android.app.Activity)) {
                            host = ((android.content.ContextWrapper) host).getBaseContext();
                        }
                        if (!(host instanceof android.app.Activity)) return;
                        Haptics.longPress(mRoot);
                        CharSequence sub = ((TextView) mRoot.findViewById(R.id.streamcloud_music_player_format_sub)).getText();
                        String audio = android.text.TextUtils.isEmpty(mFormat.getText()) ? null
                                : mFormat.getText() + (android.text.TextUtils.isEmpty(sub) ? "" : "  ·  " + sub);
                        com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicSongMenu.songInfoForPlayer((android.app.Activity) host, mVideo, audio);
                    }
                });
        mRoot.setOnTouchListener((v, event) -> {
            taps.onTouchEvent(event);
            swipeCover(event);
            return false; // the page still takes the touch itself
        });
        bounce(mPlay, () -> {
            mControls.playPause();
            mPlay.postDelayed(this::update, 100);
        });
        bounce(mRoot.findViewById(R.id.streamcloud_music_player_previous), this::playPrevious);
        bounce(mRoot.findViewById(R.id.streamcloud_music_player_next), this::playNext);
        glassPress(mPlay);
        for (int id : new int[] {R.id.streamcloud_music_player_previous, R.id.streamcloud_music_player_next}) {
            mRoot.findViewById(id).setBackground(null); // no splash: their arrows' slide is the feedback
        }
        bounce(mLike, this::like);
        bounce(mRoot.findViewById(R.id.streamcloud_music_player_more), mControls::more);
        bounce(mLyricsButton, () -> setMode(mMode == NORMAL ? LYRICS : NORMAL));
        bounce(mHeadLike, this::like);
        bounce(mHeadMore, () -> {
            if (mMode == FULL) {
                share();
            } else {
                mControls.more();
            }
        });
        mRoot.findViewById(R.id.streamcloud_music_player_plain_hint_close).setOnClickListener(v -> endPlainHint());
        mRoot.findViewById(R.id.streamcloud_music_player_plain_hint).setOnClickListener(v -> openPlainLyrics());
        mLineRow.setOnClickListener(v -> {
            if (!mGamesHint) {
                endPlainHint();
                setMode(LYRICS);
                return;
            }
            endGamesHint();
            Context host = v.getContext();
            while (host instanceof android.content.ContextWrapper && !(host instanceof ComponentActivity)) {
                host = ((android.content.ContextWrapper) host).getBaseContext();
            }
            if (host instanceof ComponentActivity) openGames((ComponentActivity) host);
        });
        mRoot.findViewById(R.id.streamcloud_music_player_focus).setOnClickListener(v -> setFocus(!mFocus));
        mLyricLines.setOnClickListener(v -> setMode(mMode == FULL ? LYRICS : FULL)); // a tap: the whole page, and back
        mLyricsScroll.setOnTouchListener((v, event) -> {
            mTouchedAt = android.os.SystemClock.uptimeMillis(); // reading ahead: the sung line waits
            return false;
        });
        bounce(mRoot.findViewById(R.id.streamcloud_music_player_cast), mControls::cast);
        bounce(mRoot.findViewById(R.id.streamcloud_music_player_comments), mControls::comments);
        bounce(mRoot.findViewById(R.id.streamcloud_music_player_queue), () -> setMode(mMode == QUEUE ? NORMAL : QUEUE));
        android.widget.ImageView mode = mRoot.findViewById(R.id.streamcloud_music_player_mode);
        showPlayMode(mode, com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.playMode(mRoot.getContext()));
        bounce(mode, () -> {
            int next = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.nextPlayMode(mode.getContext());
            // No message: the old icon spins away and the new one springs in, turning on the way.
            mode.animate().cancel();
            mode.animate().scaleX(0f).scaleY(0f).rotation(-120f).setDuration(140)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        showPlayMode(mode, next);
                        mode.announceForAccessibility(mode.getContentDescription());
                        mode.setRotation(120f);
                        mode.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(420)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f))
                                .withEndAction(null).start();
                    }).start();
        });

        mRemaining.setOnClickListener(v -> { // the song's whole length for 10 s; a tap while it shows: the countdown
            long now = android.os.SystemClock.uptimeMillis();
            mShowTotalUntil = now < mShowTotalUntil ? 0 : now + 10_000;
            showTimes(mControls.position(), mControls.duration());
        });
        mSeek.setMax(1000);
        mSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) showTimes(progress * mControls.duration() / 1000, mControls.duration());
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                mSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                mSeeking = false;
                long duration = mControls.duration();
                if (duration > 0) mControls.seek(bar.getProgress() * duration / 1000);
            }
        });
        if (mAudio != null) {
            // Fine-grained under the finger; the phone's volume only moves when a whole step is crossed.
            mVolume.setMax(mAudio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * VOLUME_FINE);
            mVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    int step = Math.round((float) progress / VOLUME_FINE);
                    if (fromUser && step != mAudio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                        mAudio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0);
                    }
                    // A light tick at each of the phone's volume steps: the drag slides over detents.
                    if (fromUser && step != mFeltVolume) Haptics.tick(bar);
                    mFeltVolume = step;
                }

                @Override public void onStartTrackingTouch(SeekBar bar) { }

                @Override public void onStopTrackingTouch(SeekBar bar) { }
            });
        }
        initCanvas();
        showOutput();
        mRoot.findViewById(R.id.streamcloud_music_player_info).setOnClickListener(v ->
                showDevice(mRoot.findViewById(R.id.streamcloud_music_player_device).getVisibility() != View.VISIBLE));
        if (mAudio != null) { // a speaker or headset connecting or leaving renames the line at once
            android.media.AudioDeviceCallback devices = new android.media.AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added) {
                    showOutput();
                }

                @Override
                public void onAudioDevicesRemoved(android.media.AudioDeviceInfo[] removed) {
                    showOutput();
                }
            };
            mRoot.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    mAudio.registerAudioDeviceCallback(devices, new android.os.Handler(android.os.Looper.getMainLooper()));
                    showOutput();
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    mAudio.unregisterAudioDeviceCallback(devices);
                }
            });
            if (mRoot.isAttachedToWindow()) {
                mAudio.registerAudioDeviceCallback(devices, new android.os.Handler(android.os.Looper.getMainLooper()));
            }
        }
        if (mGlacier) applyGlacier();
        if (mMinimal) applyMinimal();
        if (mClassic) applyClassic();
        if (mMetro) applyMetro();
    }

    /** The cover is a record now: one of the Vinyl cover styles, unless the song's own video plays in its place. */
    private boolean disc() {
        return !mVideoSong && (mArtStyle == StreamCloudMusic.ART_VINYL || mArtStyle == StreamCloudMusic.ART_VINYL_LEGACY);
    }

    /** The showing art's height over its width: never taller than square, but for Minimal's 4:3. */
    private float artShape(int w, int h) {
        if (mVideoSong || disc()) return 1f;
        if (mMinimal && !mCard) return mTall ? 4f / 3f : 1f; // full screen wide, a wide thumbnail cropped to its middle
        return w > 0 && h > 0 ? Math.min(1f, h / (float) w) : 1f;
    }

    // ----------------------------------------------------------------------------- moving cover

    private View mCanvas;
    private View mCanvasScrim;
    private androidx.media3.ui.PlayerView mCanvasVideo;
    @Nullable private androidx.media3.exoplayer.ExoPlayer mCanvasPlayer;
    /** The song's clip, kept while the player is hidden so it plays again when shown. */
    @Nullable private com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicClip mCanvasClip;
    /** 0: hidden, 1: shown (times the still cover's own alpha, which it follows). */
    private float mCanvasLevel;

    private void initCanvas() {
        mCanvas = mRoot.findViewById(R.id.streamcloud_music_player_canvas);
        mCanvasScrim = mRoot.findViewById(R.id.streamcloud_music_player_canvas_scrim);
        ((FadeFrame) mCanvas).plain = mCard;
        mCanvasVideo = mRoot.findViewById(R.id.streamcloud_music_player_canvas_video);
        mCanvas.setOutlineProvider(mArt.getOutlineProvider());
        mCanvas.setClipToOutline(true);
        // The clip rides on the still cover: its place, size, swing and fade, every frame.
        mArt.getViewTreeObserver().addOnPreDrawListener(() -> {
            followArt();
            return true;
        });
        mCanvas.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (mCanvasPlayer != null) {
                    mCanvasVideo.setPlayer(null);
                    mCanvasPlayer.release();
                    mCanvasPlayer = null;
                }
            }
        });
    }

    private void followArt() {
        if (mCanvas.getVisibility() != View.VISIBLE) return;
        if (!mVideoSong && mCanvasClip != null) {
            ((FadeFrame) mCanvas).plain = true;
            ViewGroup.LayoutParams params = mCanvas.getLayoutParams();
            if (params.width != ViewGroup.LayoutParams.MATCH_PARENT
                    || params.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                params.width = ViewGroup.LayoutParams.MATCH_PARENT;
                params.height = ViewGroup.LayoutParams.MATCH_PARENT;
                mCanvas.setLayoutParams(params);
            }
            mCanvas.setTranslationX(0f);
            mCanvas.setTranslationY(0f);
            mCanvas.setPivotX(mCanvas.getWidth() / 2f);
            mCanvas.setPivotY(mCanvas.getHeight() / 2f);
            mCanvas.setScaleX(1f);
            mCanvas.setScaleY(1f);
            mCanvas.setRotation(0f);
            mCanvas.setRotationY(0f);
            mCanvas.setClipToOutline(false);
            mCanvas.setAlpha(mCanvasLevel);
            mCanvasScrim.setAlpha(mCanvasLevel);
            mArt.setImageAlpha(Math.round(255 * (1f - mCanvasLevel)));
            return;
        }
        ((FadeFrame) mCanvas).plain = mCard;
        ViewGroup.LayoutParams params = mCanvas.getLayoutParams();
        if (params.width != mArt.getWidth() || params.height != mArt.getHeight()) {
            params.width = mArt.getWidth();
            params.height = mArt.getHeight();
            mCanvas.setLayoutParams(params);
        }
        mCanvas.setTranslationX(mArt.getLeft() + mArt.getTranslationX()); // both in the glass source
        mCanvas.setTranslationY(mArt.getTop() + mArt.getTranslationY());
        mCanvas.setPivotX(mArt.getPivotX());
        mCanvas.setPivotY(mArt.getPivotY());
        mCanvas.setScaleX(mArt.getScaleX());
        mCanvas.setScaleY(mArt.getScaleY());
        mCanvas.setRotation(mArt.getRotation());
        mCanvas.setRotationY(mArt.getRotationY());
        mCanvas.setCameraDistance(mArt.getCameraDistance());
        // Landing on the pill (its corners rounding) the still cover goes alone, as a tile.
        boolean resting = (mArtCorner == 0f || mVideoSong) && mArt.getVisibility() == View.VISIBLE;
        mCanvas.setAlpha(resting ? mArt.getAlpha() * mCanvasLevel : 0f);
        // Round a whole moving cover the blurred backdrop shows, not the cover (back as a tile on the pill).
        if (!mVideoSong) mArt.setImageAlpha(resting ? Math.round(255 * (1f - mCanvasLevel)) : 255);
        else placeVideo();
    }

    /** Play {@code clip} muted and looping over the cover; it fades in with its first frame. */
    private void startCanvas(com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicClip clip) {
        if (disc() && !mMetro) return; // other styles keep a vinyl record still; Metro can layer Canvas on it
        mCanvasClip = clip;
        // Battery saver, a hot phone or Reduce motion: the still cover (asked again with the next song or show).
        if (!com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicCanvas.mayMove(mRoot.getContext())) return;
        if (mCanvasPlayer == null) {
            Context context = mRoot.getContext().getApplicationContext();
            // A plain HTTP stack (not the InnerTube client), the clip kept in the media cache so a loop or replay is free;
            // a music-video loop is a file already on the phone.
            androidx.media3.datasource.DataSource.Factory http = new androidx.media3.datasource.DefaultHttpDataSource.Factory();
            androidx.media3.datasource.cache.Cache cache = com.newtube.mobile.player.Media3PlayerCache.get(context);
            androidx.media3.datasource.DataSource.Factory data = new androidx.media3.datasource.DefaultDataSource.Factory(context,
                    cache == null ? http : new androidx.media3.datasource.cache.CacheDataSource.Factory().setCache(cache)
                    .setUpstreamDataSourceFactory(http)
                    .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR));
            mCanvasPlayer = new androidx.media3.exoplayer.ExoPlayer.Builder(context)
                    .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(data))
                    .build();
            mCanvasPlayer.setVolume(0f);
            mCanvasPlayer.setTrackSelectionParameters(mCanvasPlayer.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build());
            mCanvasPlayer.setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ONE);
            mCanvasPlayer.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onRenderedFirstFrame() {
                    fadeCanvas(1f, 500);
                }

                @Override
                public void onVideoSizeChanged(@androidx.annotation.NonNull androidx.media3.common.VideoSize size) {
                    if (!mVideoSong) canvasShape();
                }

                @Override
                public void onPlayerError(@androidx.annotation.NonNull androidx.media3.common.PlaybackException error) {
                    stopCanvas(); // no clip: the still cover, as for most songs
                }
            });
            mCanvasVideo.setPlayer(mCanvasPlayer);
        }
        androidx.media3.common.MediaItem.Builder item = new androidx.media3.common.MediaItem.Builder().setUri(clip.uri);
        if (clip.endMs > 0) { // a loop cut from a music video: just its seconds, round and round
            item.setClippingConfiguration(new androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startMs).setEndPositionMs(clip.endMs).build());
        }
        mCanvasPlayer.setMediaItem(item.build());
        mCanvasPlayer.prepare();
        mCanvasPlayer.setPlayWhenReady(mControls.playing());
        canvasShape();
        mCanvas.setVisibility(View.VISIBLE);
        mCanvasScrim.setVisibility(View.VISIBLE);
        fitArt();
        followArt();
    }

    // ----------------------------------------------------------------------------- video song

    /** The song's own video shows in the cover's place (MeeTune's Play video song). */
    private boolean mVideoSong;

    private void startVideoSong() {
        androidx.media3.exoplayer.ExoPlayer player = mControls.player();
        if (player == null) return;
        stopCanvas();
        mVideoSong = true;
        ((FadeImage) mArt).setDisc(0);
        mArt.invalidateOutline();
        mCanvasVideo.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        mCanvasVideo.setPlayer(player);
        fitVideo(player);
        player.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onRenderedFirstFrame() { // the picture is in: the seek bar's sweep ends
                StreamCloudMusic.sVideoSongLoading = false;
                fitVideo(player);
                player.removeListener(this);
            }

            @Override
            public void onPlayerError(@androidx.annotation.NonNull androidx.media3.common.PlaybackException error) {
                StreamCloudMusic.sVideoSongLoading = false;
                player.removeListener(this);
            }
        });
        mArt.setImageAlpha(0); // the blurred backdrop shows round the picture, not the cover
        mCanvasLevel = 1f;
        mCanvas.setVisibility(View.VISIBLE);
        mArtShape = 1f;
        fitArt();
        followArt();
    }

    /** A 16:9 card in the cover's square (PlayerView only learns the shape from a change, missed when it was known). */
    private void fitVideo(androidx.media3.exoplayer.ExoPlayer player) {
        androidx.media3.common.VideoSize size = player.getVideoSize();
        androidx.media3.ui.AspectRatioFrameLayout frame = mCanvasVideo.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if (frame != null && size.width > 0 && size.height > 0) {
            frame.setAspectRatio(size.width * size.pixelWidthHeightRatio / size.height);
        }
        videoAtFoot(true);
        if (mCard || mLand) fitArt(); // the card takes the video's shape
    }

    /** The video song's picture sits at the square's foot, just over the song's name (a loop: centred). */
    private void videoAtFoot(boolean foot) {
        if (mCard || mLand) foot = false; // the card holds it, centred (sideways there is no name under it)
        boolean round = foot || mVideoSong;
        View frame = mCanvasVideo.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if (frame == null || !(frame.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams)) return;
        android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
        int gravity = foot ? android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL : android.view.Gravity.CENTER;
        if (!foot) frame.setTranslationY(0f);
        if (round && !frame.getClipToOutline()) { // a card, its corners rounded
            float radius = 16 * mRoot.getResources().getDisplayMetrics().density;
            frame.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
        }
        frame.setClipToOutline(round);
        if (params.gravity != gravity) {
            params.gravity = gravity;
            frame.setLayoutParams(params);
        }
    }

    /**
     * Up from the square's foot (which reaches behind the name) to just over the Best part pill and the name,
     * every frame (followArt): turned back upright, the name and the cover settle in later passes. Whole pixels, so it rests. */
    private void placeVideo() {
        View frame = mCanvasVideo.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        View title = mRoot.findViewById(R.id.streamcloud_music_player_title_row);
        if (!mVideoSong || mCard || mLand || frame == null || title == null || frame.getHeight() == 0) return;
        if (mCanvas.getTranslationY() != 0f || mCanvas.getScaleY() != 1f) return; // mid-flight: placed at rest
        int[] at = new int[2], name = new int[2];
        frame.getLocationInWindow(at);
        title.getLocationInWindow(name);
        float density = mRoot.getResources().getDisplayMetrics().density;
        float foot = at[1] - frame.getTranslationY() + frame.getHeight(); // its untranslated foot
        float room = mCanvasVideo.getHeight() - frame.getHeight();
        float shift = name[1] - 44 * density - foot; // the pill (28dp + 10dp) and a 6dp gap over the name
        frame.setTranslationY(Math.round(Math.max(-room, Math.min(0f, shift))));
    }

    /** Back on screen (from MeeTune's pill, which showed the picture meanwhile): the picture comes back here. */
    void regrabVideo() {
        if (!mVideoSong) return;
        androidx.media3.exoplayer.ExoPlayer player = mControls.player();
        if (player == null) return;
        mCanvasVideo.setPlayer(null);
        mCanvasVideo.setPlayer(player);
        fitVideo(player);
    }

    private int mVideoTicks;
    /** Ambient speed: ticks between video frames (0.25 s, 0.5 s, 2 s, 4 s) and how long each melts in. */
    private static final int[] AMBIENT_TICKS = {1, 2, 8, 16};
    private static final int[] AMBIENT_MELT_MS = {150, 400, 1200, 2000};

    /**
     * The card's picture back if another view took it (MeeTune's pill): ExoPlayer drops its listener
     * from a texture it no longer draws to, so a card without one shows a frozen frame.
     */
    private void holdVideo() {
        View surface = mCanvasVideo.getVideoSurfaceView();
        if (surface instanceof android.view.TextureView
                && ((android.view.TextureView) surface).getSurfaceTextureListener() == null) {
            regrabVideo();
        }
    }

    @Nullable private android.graphics.Bitmap mLastAmbientFrame;

    /** The ambient follows the video: a tiny frame of it, blurred and melted in like a new cover's. */
    private void videoAmbient(int meltMs) {
        if (!StreamCloudMusic.ambient(mRoot.getContext())) return;
        View surface = mCanvasVideo.getVideoSurfaceView();
        if (!(surface instanceof android.view.TextureView) || !((android.view.TextureView) surface).isAvailable()) return;
        android.graphics.Bitmap frame = ((android.view.TextureView) surface).getBitmap(64, 36);
        if (frame == null) return;
        // Paused, the same frame comes back every tick: melting it into itself blinked the ambient.
        if (mLastAmbientFrame != null && frame.sameAs(mLastAmbientFrame)) {
            frame.recycle();
            return;
        }
        if (mLastAmbientFrame != null) mLastAmbientFrame.recycle();
        mLastAmbientFrame = frame;
        ambient(new android.graphics.drawable.BitmapDrawable(mRoot.getResources(), frame), meltMs); // ambient draws its own copy
    }

    /** Back to the cover, and the picture back to the video player (a song, or a MeeTube video). */
    void dropVideo() {
        if (!mVideoSong) return;
        mVideoSong = false;
        ((FadeImage) mArt).setDisc(disc() ? mArtStyle : 0);
        mArt.invalidateOutline();
        mCanvasVideo.setPlayer(mCanvasPlayer); // lets go of the main player's picture
        mCanvasVideo.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        videoAtFoot(false);
        mArt.setImageAlpha(255);
        android.graphics.drawable.Drawable art = mArt.getDrawable(); // the cover's own shape again (video: a square)
        if (art != null && art.getIntrinsicWidth() > 0 && art.getIntrinsicHeight() > 0) {
            mArtShape = artShape(art.getIntrinsicWidth(), art.getIntrinsicHeight());
            fitArt();
        }
        mControls.videoBack();
        stopCanvas();
    }

    @Nullable private android.animation.ValueAnimator mSweep;

    /** A soft light running along the seek bar's track, round and round, while a video song loads. */
    private void sweep(boolean on) {
        if (on == (mSweep != null)) return;
        if (!on) {
            mSweep.cancel();
            mSweep = null;
            mSeek.getOverlay().clear();
            return;
        }
        float density = mSeek.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable light = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {0x00FFFFFF, 0x66FFFFFF, 0xE6FFFFFF, 0x66FFFFFF, 0x00FFFFFF});
        // Drawn only inside the track's rounded bar: the light never leaves the seek bar.
        android.graphics.Path track = new android.graphics.Path();
        android.graphics.drawable.Drawable clipped = new android.graphics.drawable.Drawable() {
            @Override
            public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
                canvas.save();
                canvas.clipPath(track);
                light.draw(canvas);
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(@Nullable android.graphics.ColorFilter filter) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
        mSeek.getOverlay().add(clipped);
        mSweep = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(1300);
        mSweep.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        mSweep.setRepeatMode(android.animation.ValueAnimator.REVERSE); // glides there and back, no jump
        mSweep.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        mSweep.addUpdateListener(a -> {
            int w = mSeek.getWidth(), band = Math.max(1, w * 2 / 5);
            int h = Math.round(8 * density), top = (mSeek.getHeight() - h) / 2;
            int left = Math.round(-band + (w + band) * (float) a.getAnimatedValue());
            track.reset();
            track.addRoundRect(0, top, w, top + h, h / 2f, h / 2f, android.graphics.Path.Direction.CW);
            clipped.setBounds(0, top, w, top + h);
            light.setBounds(left, top, left + band, top + h);
            clipped.invalidateSelf();
        });
        mSweep.start();
    }

    /** YouTube's most replayed moment, when the video has the graph: the Best part pill seeks there. */
    private void loadBestPart(String videoId) {
        View pill = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
        mBestPartReady = false;
        pill.setVisibility(pillAway());
        if (!com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.bestPart(mRoot.getContext())) return;
        com.newtube.mobile.ui.playback.MostReplayed.fetch(videoId, scores -> mRoot.post(() -> {
            if (scores == null || !videoId.equals(mVideoId)) return;
            mBestPartReady = true;
            if (mMode == NORMAL) {
                pill.setVisibility(View.VISIBLE);
                blurIn(pill); // out of blur, not a blink
            }
            pill.setOnClickListener(v -> {
                long length = mControls.duration();
                if (length <= 0) return;
                com.newtube.mobile.ui.common.Haptics.click(v);
                mControls.seek(com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicCanvas.partStart(scores, length, 0));
                if (!mControls.playing()) mControls.playPause();
                mBestPartReady = false;
                v.animate().alpha(0f).setDuration(200).withEndAction(() -> { // done its job: away
                    v.setVisibility(pillAway());
                    v.setAlpha(1f);
                }).start();
            });
        }));
    }

    /**
     * The Best part pill with nothing to show: gone, but in the bare layout and Focus its room stays, since there
     * the column has a fixed height and the title under the pill would move with every song.
     */
    /**
     * A pill comes in slowly out of a deep blur, growing a little as it clears: softer than frostIn,
     * which is quick enough for a page but read as a blink on a small pill.
     */
    private static void blurIn(View view) {
        view.animate().cancel();
        Object old = view.getTag(R.id.streamcloud_music_player_best_part);
        if (old instanceof android.animation.Animator) ((android.animation.Animator) old).cancel();
        float radius = 18 * view.getResources().getDisplayMetrics().density;
        boolean blur = android.os.Build.VERSION.SDK_INT >= 31;
        android.animation.ValueAnimator in = android.animation.ValueAnimator.ofFloat(0f, 1f);
        in.setDuration(720);
        in.setInterpolator(com.newtube.mobile.ui.common.Motion.EMPHASIZED_DECELERATE);
        in.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            view.setAlpha(Math.min(1f, f * 1.6f));
            view.setScaleX(0.9f + 0.1f * f);
            view.setScaleY(0.9f + 0.1f * f);
            float r = (1f - f) * radius;
            if (blur) view.setRenderEffect(r < 0.5f ? null
                    : android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.DECAL));
        });
        in.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) { // also after cancel()
                view.setAlpha(1f);
                view.setScaleX(1f);
                view.setScaleY(1f);
                if (blur) view.setRenderEffect(null);
            }
        });
        view.setTag(R.id.streamcloud_music_player_best_part, in);
        view.setAlpha(0f);
        in.start();
    }

    /** This song's Best part is known (and not used yet): the pill shows whenever the player page does. */
    private boolean mBestPartReady;

    private int pillAway() {
        boolean pinned = mBare || mFocus && mMode == NORMAL; // Focus pins the column's height as bare does
        return pinned && com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.bestPart(mRoot.getContext()) ? View.INVISIBLE : View.GONE;
    }

    /** The canvas was asked for before the song had a name (a music.youtube.com link): no lookup could match it. */
    private boolean mCanvasNoName;

    /** A music-video loop shows now (not a cover, not Spotify's canvas). */
    boolean canvasIsLoop() {
        return mCanvasClip != null && mCanvasClip.endMs > 0;
    }

    /** The song's canvas asked for again (a new song, or the menu's Canvas changed what it shows). */
    void reloadCanvas(Video video) {
        stopCanvas();
        mCanvasNoName = video.getTitle() == null;
        String canvasFor = video.videoId;
        com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicCanvas.find(mRoot.getContext(), video, clip -> {
            // A live station is no album song: a matched album's moving cover was cropped over its own
            // wide frame and kept swapping with it, the cover looking stretched now and then.
            if (clip != null && canvasFor.equals(mVideoId) && !video.isLive && !mControls.live()) startCanvas(clip);
        });
    }

    /** Canvas artwork fills the whole player, behind the overlaid controls. */
    private boolean canvasTall() {
        if (mCanvasClip == null || mCanvasPlayer == null) return false;
        androidx.media3.common.VideoSize size = mCanvasPlayer.getVideoSize();
        return size.height > size.width;
    }

    /** Crop any canvas shape to fill the screen instead of leaving it inside the album-art card. */
    private void canvasShape() {
        mCanvasVideo.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        videoAtFoot(false);
        mArtGlide = true;
        fitArt();
    }

    /** Back to the still cover (a new song, or a clip that would not play). */
    private void stopCanvas() {
        mCanvasClip = null;
        if (mCanvasPlayer != null) mCanvasPlayer.stop();
        mCanvasLevel = 0f;
        mCanvas.setAlpha(0f);
        mCanvas.setVisibility(View.GONE);
        mCanvasScrim.setAlpha(0f);
        mCanvasScrim.setVisibility(View.GONE);
        if (!mVideoSong) {
            mCanvasVideo.setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
            videoAtFoot(false);
            mArt.setImageAlpha(255);
        }
        mArtGlide = true;
        fitArt();
    }

    private void fadeCanvas(float to, long ms) {
        android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofFloat(mCanvasLevel, to).setDuration(ms);
        fade.addUpdateListener(a -> {
            mCanvasLevel = (float) a.getAnimatedValue();
            followArt();
        });
        fade.start();
    }

    /** Where the song plays: the Bluetooth speaker's or headset's own name, else the phone's. */
    private void showOutput() {
        Context context = mRoot.getContext();
        android.media.AudioDeviceInfo out = output();
        CharSequence name = out != null ? out.getProductName() : null;
        if (name == null || name.length() == 0) {
            name = Settings.Global.getString(context.getContentResolver(), "device_name");
        }
        ((TextView) mRoot.findViewById(R.id.streamcloud_music_player_device)).setText(
                name != null && name.length() > 0 ? name : context.getString(R.string.streamcloud_music_this_phone));
        mRoot.findViewById(R.id.streamcloud_music_player_headset).setVisibility(out != null ? View.VISIBLE : View.GONE);
    }

    private final Runnable mShowFormat = () -> showDevice(false);

    /** The pill's tap: where the song plays, for 10 s; a second tap (or the 10 s) brings the format back. */
    private void showDevice(boolean device) {
        View format = mRoot.findViewById(R.id.streamcloud_music_player_format_block);
        View name = mRoot.findViewById(R.id.streamcloud_music_player_device);
        mRoot.removeCallbacks(mShowFormat);
        View in = device ? name : format, out = device ? format : name;
        out.animate().cancel();
        out.animate().alpha(0f).translationY(-6 * out.getResources().getDisplayMetrics().density).setDuration(160)
                .withEndAction(() -> out.setVisibility(View.INVISIBLE)).start();
        in.animate().cancel();
        in.setVisibility(View.VISIBLE);
        in.setAlpha(0f);
        in.setTranslationY(6 * in.getResources().getDisplayMetrics().density);
        in.animate().alpha(1f).translationY(0f).setDuration(220).setStartDelay(80).start();
        if (device) mRoot.postDelayed(mShowFormat, 10_000);
    }

    private boolean mFormatPending;
    @Nullable
    private Format mShownFormat;
    private boolean mFormatLeaving;

    /** A new song: the pill's content blurs and fades off, keeping its size until the new format lands. */
    private void swapFormat() {
        mFormatPending = true;
        if (mFormat.length() == 0) { // the first song: a blurred stand-in (its size) until the format lands
            mFormat.setText("AUDIO");
            ((TextView) mRoot.findViewById(R.id.streamcloud_music_player_format_sub)).setText("160 kbps  ·  48 kHz  ·  Stereo");
            mShownFormat = null;
            blurPill(true, 0);
            return;
        }
        mFormatLeaving = true;
        blurPill(true, 220);
    }

    /** Blur off (out) or on (in): the pill's content through a 0 to 14 px blur, fading and settling. */
    private void blurPill(boolean out) {
        blurPill(out, out ? 220 : 380);
    }

    private void blurPill(boolean out, long ms) {
        View content = ((ViewGroup) mRoot.findViewById(R.id.streamcloud_music_player_info)).getChildAt(0);
        float dp = content.getResources().getDisplayMetrics().density;
        android.animation.ValueAnimator blur = android.animation.ValueAnimator.ofFloat(out ? 0f : 1f, out ? 1f : 0f);
        blur.setDuration(ms);
        blur.setInterpolator(out ? new android.view.animation.AccelerateInterpolator()
                : new android.view.animation.DecelerateInterpolator(1.6f));
        blur.addUpdateListener(a -> {
            float v = (float) a.getAnimatedValue();
            content.setAlpha(1f - 0.85f * v);
            content.setScaleX(1f - 0.06f * v);
            content.setScaleY(1f - 0.06f * v);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                float r = 14 * dp * v;
                content.setRenderEffect(r < 0.5f ? null : android.graphics.RenderEffect.createBlurEffect(r, r,
                        android.graphics.Shader.TileMode.DECAL));
            }
        });
        if (out) {
            blur.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    mFormatLeaving = false;
                }
            });
        }
        blur.start();
    }

    /** An "OPUS" badge, then "147 kbps · 48 kHz · Stereo" (and "On phone" for a downloaded song). */
    private void showFormat(@Nullable Format format) {
        TextView sub = mRoot.findViewById(R.id.streamcloud_music_player_format_sub);
        if (format == null) {
            mFormat.setText(null);
            sub.setText(null);
            return;
        }
        String mime = format.sampleMimeType != null ? format.sampleMimeType : format.codecs;
        // Issue #284: Atmos is the decoder's own verdict (the track's dec3 box says JOC), not the setting.
        String codec = MimeTypes.AUDIO_OPUS.equals(mime) ? "OPUS"
                : MimeTypes.AUDIO_E_AC3_JOC.equals(mime) ? "DOLBY ATMOS"
                : MimeTypes.AUDIO_E_AC3.equals(mime) || MimeTypes.AUDIO_AC3.equals(mime) ? "DOLBY"
                : MimeTypes.AUDIO_AAC.equals(mime) || (mime != null && mime.startsWith("mp4a")) ? "AAC"
                : mime != null ? mime.replace("audio/", "").toUpperCase(Locale.US) : "AUDIO";
        mFormat.setText(codec);
        mShownFormat = format;
        java.util.List<String> specs = new java.util.ArrayList<>();
        if (format.bitrate > 0) specs.add(Math.round(format.bitrate / 1000f) + " kbps");
        if (format.sampleRate > 0) {
            float khz = format.sampleRate / 1000f;
            specs.add((khz == Math.round(khz) ? String.valueOf(Math.round(khz)) : String.format(Locale.US, "%.1f", khz)) + " kHz");
        }
        if (format.channelCount == 1) specs.add("Mono");
        else if (format.channelCount == 2) specs.add("Stereo");
        else if (format.channelCount > 2) specs.add(format.channelCount == 6 ? "5.1" : format.channelCount == 8 ? "7.1" : format.channelCount + " ch");
        if (mVideo != null && mVideo.localUri != null && !mVideoSong
                && !com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.is(mVideo.localUri)) specs.add("On phone");
        sub.setText(android.text.TextUtils.join("  ·  ", specs));
    }

    /**
     * The cover's own colour for the pill's bars and glass: the hue that covers the most of it (each
     * coloured pixel of a 24x24 copy votes for one of 12 hues, by saturation weighted by brightness),
     * averaged and lifted bright enough to glow on the dark glass. A small vivid detail on a grey
     * cover (red lettering on a black poster) no longer wins: a cover with little colour gets soft
     * white bars.
     */
    public static int accent(android.graphics.drawable.Drawable art) {
        android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(small);
        android.graphics.Rect bounds = art.copyBounds();
        art.setBounds(0, 0, 24, 24);
        art.draw(canvas);
        art.setBounds(bounds);
        int[] pixels = new int[24 * 24];
        small.getPixels(pixels, 0, 24, 0, 0, 24, 24);
        small.recycle();
        return accent(pixels);
    }

    /** {@link #accent(android.graphics.drawable.Drawable)} on a cover's pixels. */
    static int accent(int[] pixels) {
        float[] weight = new float[12], sat = new float[12], val = new float[12];
        float[] x = new float[12], y = new float[12]; // hue as a vector, so 355 and 5 average to 0
        float[] hsv = new float[3];
        for (int pixel : pixels) {
            android.graphics.Color.colorToHSV(pixel, hsv);
            float score = hsv[1] * (0.3f + hsv[2]);
            if (score < 0.12f) continue; // grey, black or white: no vote
            int b = Math.min(11, (int) (hsv[0] / 30f));
            weight[b] += score;
            sat[b] += hsv[1] * score;
            val[b] += hsv[2] * score;
            x[b] += (float) Math.cos(Math.toRadians(hsv[0])) * score;
            y[b] += (float) Math.sin(Math.toRadians(hsv[0])) * score;
        }
        int best = 0;
        for (int b = 1; b < 12; b++) if (weight[b] > weight[best]) best = b;
        if (weight[best] < pixels.length * MIN_COLOUR_SHARE) return 0xFFF2F2F2;
        float hue = (float) Math.toDegrees(Math.atan2(y[best], x[best]));
        float[] out = {hue < 0 ? hue + 360 : hue,
                Math.min(sat[best] / weight[best], 0.75f), // vivid, never neon
                Math.max(val[best] / weight[best], 0.95f)}; // bright enough to glow
        return android.graphics.Color.HSVToColor(out);
    }

    /** How much of a cover one hue must colour (in votes per pixel) to be its accent. */
    static final float MIN_COLOUR_SHARE = 0.06f;

    /** Five bars glowing in the cover's colour, moving to the song's own sound, resting low while it is paused. */
    public static final class EqBars extends View {
        private final com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicBars mBars = new com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicBars(5);
        private static final float[] REST = {0.3f, 0.55f, 0.8f, 0.55f, 0.3f};
        private final Paint mBar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF mRect = new android.graphics.RectF();
        private boolean mPlaying;
        private float mMotion; // 0 resting .. 1 dancing, eased between

        public EqBars(Context context, AttributeSet attrs) {
            super(context, attrs);
            mBar.setColor(0xFF5BE38A);
            mBar.setShadowLayer(6 * getResources().getDisplayMetrics().density, 0, 0, 0xCC5BE38A); // the glow
            // A shadow on shapes needs software before Android 9; after, a software layer redrawn every
            // frame cost the whole player a frame's worth of GPU, menu pop-ins included.
            if (Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            super.onWindowFocusChanged(hasFocus);
            invalidate(); // a menu took the focus (the bars rest under it) or gave it back
        }

        /** The bars and their glow take {@code color}, easing over from the old one. */
        void setColor(int color) {
            int from = mBar.getColor();
            if (from == color) return;
            if (!isAttachedToWindow()) { // not shown yet: nothing to ease from
                mBar.setColor(color);
                mBar.setShadowLayer(6 * getResources().getDisplayMetrics().density, 0, 0, (color & 0x00FFFFFF) | 0xCC000000);
                return;
            }
            android.animation.ValueAnimator shift = android.animation.ValueAnimator.ofArgb(from, color).setDuration(600);
            shift.addUpdateListener(a -> {
                int c = (int) a.getAnimatedValue();
                mBar.setColor(c);
                mBar.setShadowLayer(6 * getResources().getDisplayMetrics().density, 0, 0, (c & 0x00FFFFFF) | 0xCC000000);
                invalidate();
            });
            shift.start();
        }

        void setPlaying(boolean playing) {
            if (playing == mPlaying) return;
            mPlaying = playing;
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            // Under a menu or sheet the bars rest, so the player stops redrawing while it pops in.
            boolean moving = mPlaying && hasWindowFocus();
            mMotion = Math.max(0f, Math.min(1f, mMotion + (moving ? 0.08f : -0.06f)));
            // MEETUNE: drawn inside the padding, which holds the glow; at the edge it was cut square.
            canvas.save();
            canvas.translate(getPaddingLeft(), getPaddingTop());
            float w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom();
            float bar = w / 9f, gap = (w - 5 * bar) / 4f;
            if (moving) mBars.update();
            for (int i = 0; i < 5; i++) {
                float dance = 0.15f + 0.85f * mBars.level[i];
                float level = REST[i] + (dance - REST[i]) * mMotion;
                float tall = Math.max(bar, h * 0.8f * level);
                float left = i * (bar + gap);
                mRect.set(left, (h - tall) / 2, left + bar, (h + tall) / 2);
                canvas.drawRoundRect(mRect, bar / 2, bar / 2, mBar);
            }
            canvas.restore();
            if (moving || mMotion > 0f) postInvalidateOnAnimation();
        }
    }

    /** The output media plays on, if it is not the phone's own speaker; null for the phone. */
    @Nullable
    private android.media.AudioDeviceInfo output() {
        if (mAudio == null) return null;
        java.util.List<android.media.AudioDeviceInfo> routed = null;
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            routed = mAudio.getAudioDevicesForAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
        }
        if (routed == null || routed.isEmpty()) { // older Android: the likeliest route, as it picks
            routed = java.util.Arrays.asList(mAudio.getDevices(AudioManager.GET_DEVICES_OUTPUTS));
        }
        int[] order = {android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE_HEADSET */, 27 /* BLE_SPEAKER */,
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_DEVICE};
        for (int type : order) {
            for (android.media.AudioDeviceInfo device : routed) {
                if (device.getType() == type) return device;
            }
        }
        return null;
    }

    /** The volume bar's positions per volume step, so a drag glides instead of jumping step to step. */
    private static final int VOLUME_FINE = 100;

    /** The volume step the drag last ticked at. */
    private int mFeltVolume = -1;

    /**
     * Every button is glass frosting the art behind it, with a soft white glow around it (a white
     * elevation shadow, API 28+). Nothing in the controls clips, so the glow reaches past its cell.
     */
    private static void frostButtons(View view, View source) {
        if (view instanceof GlassView) {
            Glass.blur(view, source); // frosted, no glow: only the seek and volume bars glow
            view.setElevation(0f);
            view.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f); // round, or a pill
                }
            });
            view.setClipToOutline(true);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            group.setClipChildren(false);
            group.setClipToPadding(false);
            for (int i = 0; i < group.getChildCount(); i++) {
                frostButtons(group.getChildAt(i), source);
            }
        }
    }

    @Nullable
    private Video mVideo;

    /** Each swinging view's running animator and where it is (0 at rest, -1 / 1 off to a side). */
    private static final java.util.Map<Object, android.animation.ValueAnimator> SWINGS = new java.util.WeakHashMap<>();
    private static final java.util.Map<Object, Float> SWUNG = new java.util.WeakHashMap<>();
    /** Each swinging view's blur radius now, so a frame at the same radius keeps its blurred layer. */
    private static final java.util.Map<Object, Float> BLURRED = new java.util.WeakHashMap<>();
    /** Which way the songs move: 1 forward (next, or the next song by itself), -1 back (previous). */
    private int mDir = 1;
    @Nullable
    private android.graphics.drawable.Drawable mPendingArt;
    private boolean mArtLeaving;

    /** Puts {@code view} at {@code p} at once (see {@link #swing}). */
    private static void place(View view, float p, float dist, float turn) {
        SWUNG.put(view, p);
        float a = Math.min(1f, Math.abs(p));
        view.setTranslationX(p * dist);
        view.setRotationY(-p * turn);
        view.setScaleX(1f - 0.16f * a);
        view.setScaleY(1f - 0.16f * a);
        view.setAlpha(1f - a);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // MEETUBE(#550): in 2dp steps, and only when the step changes. A new effect every frame
            // (each move of a dragged cover) made the GPU blur the whole cover again each time.
            float step = 2 * view.getResources().getDisplayMetrics().density;
            float blur = Math.round(16 * a) * step;
            Float had = BLURRED.put(view, blur);
            if (blur == 0f || had == null || had != blur) {
                view.setRenderEffect(blur == 0f ? null : RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
            }
        }
    }

    /**
     * The song change as a card swipe: {@code view} slides {@code dist} to a side, turning
     * {@code turn} degrees away, shrinking, fading and blurring out ({@code to} -1 or 1), or comes
     * back to rest from where it is ({@code to} 0, on a spring that settles just past it).
     */
    private static void swing(View view, float to, long ms, float dist, float turn, @Nullable Runnable end) {
        android.animation.ValueAnimator running = SWINGS.remove(view);
        if (running != null) running.cancel();
        Float now = SWUNG.get(view);
        float from = now != null ? now : 0f;
        android.animation.ValueAnimator swing = android.animation.ValueAnimator.ofFloat(from, to);
        swing.setDuration(ms);
        swing.setInterpolator(to == 0f ? new android.view.animation.OvershootInterpolator(1.1f)
                : new android.view.animation.AccelerateInterpolator(1.4f));
        swing.addUpdateListener(a -> place(view, (float) a.getAnimatedValue(), dist, turn));
        swing.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (SWINGS.get(view) == animation) SWINGS.remove(view);
                if (!mCancelled && to == 0f) {
                    place(view, 0f, dist, turn);
                    SWUNG.remove(view);
                }
                if (!mCancelled && end != null) end.run();
            }
        });
        SWINGS.put(view, swing);
        swing.start();
    }

    private float artDist() {
        return mArt.getWidth() * 0.62f;
    }

    /** The view's picture drawn into a bitmap Glide doesn't own (at most 512px a side), or null. */
    @Nullable
    private static android.graphics.drawable.Drawable ownCopy(ImageView view) {
        android.graphics.drawable.Drawable d = view.getDrawable();
        int w = d == null ? 0 : d.getIntrinsicWidth(), h = d == null ? 0 : d.getIntrinsicHeight();
        if (w <= 0 || h <= 0) return d; // no bitmap behind it (a colour, a drawn cover): nothing to lose
        if (d instanceof android.graphics.drawable.BitmapDrawable) { // a plain copy, not a software redraw
            android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
            if (b != null && !b.isRecycled() && b.getConfig() != null && (android.os.Build.VERSION.SDK_INT < 26 // #419: HARDWARE is Android 8+
                    || b.getConfig() != android.graphics.Bitmap.Config.HARDWARE)) {
                // MEETUBE(#550): capped like the redraw below. A full maxres copy on the main thread,
                // as the swiped song changed, cost frames of the swing.
                float bs = Math.min(1f, 512f / Math.max(b.getWidth(), b.getHeight()));
                return new android.graphics.drawable.BitmapDrawable(view.getResources(), bs < 1f
                        ? android.graphics.Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * bs)),
                                Math.max(1, Math.round(b.getHeight() * bs)), true)
                        : b.copy(b.getConfig(), false));
            }
        }
        float s = Math.min(1f, 512f / Math.max(w, h));
        android.graphics.Bitmap copy = android.graphics.Bitmap.createBitmap(
                Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(copy);
        android.graphics.Rect bounds = d.copyBounds();
        d.setBounds(0, 0, copy.getWidth(), copy.getHeight());
        d.draw(canvas);
        d.setBounds(bounds);
        return new android.graphics.drawable.BitmapDrawable(view.getResources(), copy);
    }

    /**
     * The ambient behind the player is the cover itself, melting from the old song's colours to the
     * new one's. It had a load of its own, which could end empty while the cover showed: a black player.
     */
    private void ambient(android.graphics.drawable.Drawable art) {
        ambient(art, 700);
    }

    private void ambient(android.graphics.drawable.Drawable art, int meltMs) {
        // Blurred once, small, here: a live blur on the view cost the GPU 10 to 20 ms a frame while the
        // player flew to the pill, and the scaled-up tiny bitmap looks the same.
        int iw = art.getIntrinsicWidth(), ih = art.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) return;
        // Always the backdrop's own shape, the cover cropped into it: a wide cover melting from a square
        // one was stretched to the square (a melt draws both at the larger size).
        int w = 72, h = mBg.getWidth() > 0 ? Math.max(1, Math.round(72f * mBg.getHeight() / mBg.getWidth())) : 156;
        android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Rect bounds = art.copyBounds();
        float fill = Math.max((float) w / iw, (float) h / ih);
        int dw = Math.round(iw * fill), dh = Math.round(ih * fill);
        art.setBounds((w - dw) / 2, (h - dh) / 2, (w - dw) / 2 + dw, (h - dh) / 2 + dh);
        Canvas canvas = new Canvas(small);
        art.draw(canvas);
        if (mTheme == StreamCloudMusic.THEME_DEFAULT && !mVideoSong && mCanvasClip == null && !mLand) carryOn(art, canvas, w, h);
        art.setBounds(bounds);
        com.newtube.mobile.ui.common.SheetGlass.blur(small, 5);
        android.graphics.drawable.Drawable bg = new android.graphics.drawable.BitmapDrawable(mBg.getResources(), small);
        android.graphics.drawable.Drawable old = mBg.getDrawable();
        if (old instanceof android.graphics.drawable.TransitionDrawable) { // melt from the last, not a chain of melts
            old = ((android.graphics.drawable.TransitionDrawable) old).getDrawable(1);
        }
        if (old == null) {
            mBg.setImageDrawable(bg);
            return;
        }
        android.graphics.drawable.TransitionDrawable melt =
                new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[] {old, bg});
        melt.setCrossFadeEnabled(true);
        mBg.setImageDrawable(melt);
        melt.startTransition(meltMs);
    }

    /**
     * Minimal's Default theme: the cover where it sits at the top, then its own reflection on down the page, so
     * under the blur its foot's colours simply carry on, darker toward the buttons.
     */
    private void carryOn(android.graphics.drawable.Drawable art, Canvas canvas, int w, int h) {
        float zoom = 1.3f; // the backdrop's own scale: this maps the screen onto what shows of it
        float cw = w / zoom, left = (w - cw) / 2f, top = (h - h / zoom) / 2f;
        float ch = cw * artShape(art.getIntrinsicWidth(), art.getIntrinsicHeight());
        float fill = Math.max(cw / art.getIntrinsicWidth(), ch / art.getIntrinsicHeight());
        int dw = Math.round(art.getIntrinsicWidth() * fill), dh = Math.round(art.getIntrinsicHeight() * fill);
        art.setBounds(-dw / 2, -dh / 2, dw - dw / 2, dh - dh / 2);
        boolean flip = false;
        for (float y = top; y < h; y += ch, flip = !flip) {
            int save = canvas.save();
            canvas.clipRect(0, y, w, y + ch);
            canvas.translate(left + cw / 2f, y + ch / 2f);
            if (flip) canvas.scale(1f, -1f);
            art.draw(canvas);
            canvas.restoreToCount(save);
        }
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(0, top + ch * 0.8f, 0, h, 0, 0x99000000, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, shade);
    }

    /** The showing art's height over its width (1: square). */
    private float mArtShape = 1f;

    private void fitArt() {
        if (mLand) {
            fitLandArt();
            return;
        }
        if (mCard) {
            fitCardArt();
            return;
        }
        int width = mArt.getWidth();
        if (width == 0) return;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mArt.getLayoutParams();
        int height = Math.round(width * mArtShape);
        // A wide cover (a video's 16:9 frame) no longer hugs the top under the status bar: it sits in
        // the middle of the space above the song's name. A square one still fills it from the top.
        View controls = mRoot.findViewById(R.id.streamcloud_music_player_controls);
        int top = height < width && controls.getTop() > height ? (controls.getTop() - height) / 2 : 0;
        if ((height < width || mCanvasClip != null) && !mVideoSong) {
            // No gap over the pill: a moving cover gets all the room down to it (shown whole, at its foot),
            // a wide still one sits on it.
            View pill = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
            View name = pill.getVisibility() != View.GONE ? pill : mRoot.findViewById(R.id.streamcloud_music_player_title_row);
            int foot = controls.getTop() + name.getTop() - Math.round(6 * mRoot.getResources().getDisplayMetrics().density);
            int under = bars().top + Math.round(28 * mRoot.getResources().getDisplayMetrics().density); // clear of the bar and the handle
            if (canvasTall() && mRoot.getHeight() > 0) { // full screen
                height = mRoot.getHeight();
                top = 0;
            } else if (mCanvasClip != null && foot > under) {
                height = foot - under;
                top = under;
            } else if (foot > height) {
                top = foot - height;
            }
        }
        boolean glide = mArtGlide;
        mArtGlide = false;
        if (mArtFit != null) {
            if (mArtFitTo[0] == height && mArtFitTo[1] == top) return; // already on its way there
            mArtFit.cancel();
            mArtFit = null;
        }
        if (params.height == height && params.topMargin == top) return;
        if (glide && mArt.isShown() && mArt.getHeight() > 0 && mMode == NORMAL) {
            // A canvas found its shape (a 9:16 one fills the player): the cover grows there, the clip riding on it.
            int fromHeight = params.height > 0 ? params.height : mArt.getHeight(), fromTop = params.topMargin;
            mArtFitTo[0] = height;
            mArtFitTo[1] = top;
            mArtFit = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(400);
            mArtFit.setInterpolator(com.newtube.mobile.ui.common.Motion.EMPHASIZED);
            mArtFit.addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                params.height = Math.round(fromHeight + (mArtFitTo[0] - fromHeight) * f);
                params.topMargin = Math.round(fromTop + (mArtFitTo[1] - fromTop) * f);
                mArt.setLayoutParams(params);
            });
            mArtFit.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    if (mArtFit == animation) mArtFit = null;
                }
            });
            mArtFit.start();
            return;
        }
        params.height = height;
        params.topMargin = top;
        mArt.setLayoutParams(params);
    }

    /** The next fitArt animates (the canvas changed shape); a running one, and where it goes. */
    private boolean mArtGlide;
    @Nullable private android.animation.ValueAnimator mArtFit;
    private final int[] mArtFitTo = new int[2];

    // ----------------------------------------------------------------------------- landscape

    /** Turned sideways: the cover a card on the left, the song, its controls and lyrics, cast and queue on the right. */
    private boolean mLand;
    private int mLandWidth;
    private float mArtRest;
    private View mButtonRow;

    private void applyLand() {
        boolean land = mRoot.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int width = mRoot.getWidth();
        if (width == 0 || (land == mLand && (!land || width == mLandWidth))) return;
        boolean turned = land != mLand;
        mLand = land;
        mLandWidth = width;
        float dp = mRoot.getResources().getDisplayMetrics().density;
        Insets bars = bars();
        int half = width / 2;
        if (turned) {
            int gone = land ? View.GONE : View.VISIBLE;
            ((View) mRoot.findViewById(R.id.streamcloud_music_player_mode).getParent().getParent()).setVisibility(gone);
            showExtras();
            mRoot.findViewById(R.id.streamcloud_music_player_format_space).setVisibility(land || mMode != NORMAL ? View.GONE : View.INVISIBLE);
            // smaller transport, so the column fits the short side
            sizeView(mRoot.findViewById(R.id.streamcloud_music_player_previous), Math.round((land ? 64 : 96) * dp));
            sizeView(mRoot.findViewById(R.id.streamcloud_music_player_next), Math.round((land ? 64 : 96) * dp));
            sizeView(mPlay, Math.round((land ? 84 : 124) * dp));
            for (int i = 0; i < ((ViewGroup) mButtonRow).getChildCount(); i++) { // the glass buttons a little smaller
                sizeView(((ViewGroup) ((ViewGroup) mButtonRow).getChildAt(i)).getChildAt(0), Math.round((land ? 40 : 48) * dp));
            }
            // under the volume, spread across the right half; a little closer to it so a phone's short side holds it all
            ((ViewGroup.MarginLayoutParams) mButtonRow.getLayoutParams()).topMargin = Math.round((land ? 10 : 16) * dp);
            if (mGlacier) sizeGlacier(land);
            mButtonRow.requestLayout();
            ((FadeImage) mArt).setFeather(!land && !mCard && !mMinimal);
            ((FadeImage) mArt).setFade(land || mCard ? 0f : 1f);
            ((FadeFrame) mCanvas).plain = land || mCard; // a card sideways: nothing fades into the page
            mCanvas.invalidate();
            if (mVideoSong || mCanvasClip != null) videoAtFoot(!canvasTall());
            mArtRest = land || mCard ? 20 * dp : 0f;
            mArt.invalidateOutline();
            if (!land) {
                mRoot.findViewById(R.id.streamcloud_music_player_handle).setTranslationX(0f);
                mRoot.findViewById(R.id.streamcloud_music_player_best_part).setTranslationX(0f);
                if (mGlacier) ((View) mRoot.findViewById(R.id.streamcloud_music_player_more).getParent()).setTranslationX(0f);
                ViewGroup.MarginLayoutParams art = (ViewGroup.MarginLayoutParams) mArt.getLayoutParams();
                art.width = ViewGroup.LayoutParams.MATCH_PARENT;
                art.leftMargin = 0;
                mArt.setLayoutParams(art);
            }
        }
        android.widget.FrameLayout.LayoutParams column = (android.widget.FrameLayout.LayoutParams) mControlsColumn.getLayoutParams();
        column.width = land ? width - half - bars.right : ViewGroup.LayoutParams.MATCH_PARENT;
        column.gravity = land ? android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL : android.view.Gravity.BOTTOM;
        column.rightMargin = land ? bars.right : 0;
        mControlsColumn.setLayoutParams(column);
        android.widget.FrameLayout.LayoutParams page = (android.widget.FrameLayout.LayoutParams) mPage.getLayoutParams();
        page.width = land ? half : ViewGroup.LayoutParams.MATCH_PARENT;
        page.gravity = android.view.Gravity.START;
        page.leftMargin = land ? bars.left : 0;
        mPage.setLayoutParams(page);
        mRoot.post(this::fitArt);
        padPage();
    }

    /**
     * Issue #610: on a short landscape screen (or a big display size) the column was taller than the
     * screen and its bottom row, the tools, sat off it. It shrinks to fit instead, around its middle.
     */
    private void fitLandColumn() {
        int height = mControlsColumn.getHeight();
        Insets bars = bars();
        // 8dp off the screen's top and foot: the Best part pill touched the edge
        int room = mRoot.getHeight() - bars.top - bars.bottom - Math.round(16 * mRoot.getResources().getDisplayMetrics().density);
        float scale = mLand && height > room && room > 0 ? (float) room / height : 1f;
        mControlsColumn.setPivotX(mControlsColumn.getWidth() / 2f);
        mControlsColumn.setPivotY(height / 2f);
        mControlsColumn.setScaleX(scale);
        mControlsColumn.setScaleY(scale);
    }

    private static void sizeView(View view, int size) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.width = size;
        params.height = size;
        view.setLayoutParams(params);
    }

    private Insets bars() {
        android.view.WindowInsets window = mRoot.getRootWindowInsets();
        if (window == null) return Insets.NONE;
        WindowInsetsCompat compat = WindowInsetsCompat.toWindowInsetsCompat(window);
        return Insets.max(compat.getInsets(WindowInsetsCompat.Type.systemBars()),
                compat.getInsets(WindowInsetsCompat.Type.displayCutout()));
    }

    /** The card's height over its width: the video song's or the moving cover's own shape while one plays, so all of it shows, else the cover's. */
    private float cardShape() {
        if (!mVideoSong && (mCanvasClip == null || disc())) return mArtShape;
        androidx.media3.exoplayer.ExoPlayer player = mVideoSong ? mControls.player() : mCanvasPlayer;
        androidx.media3.common.VideoSize size = player == null ? androidx.media3.common.VideoSize.UNKNOWN : player.getVideoSize();
        if (size.width > 0 && size.height > 0) return size.height / (size.width * size.pixelWidthHeightRatio);
        return mVideoSong ? 9f / 16f : mArtShape; // until its first frame
    }

    /** Portrait, a card or a record: the cover in the middle of the room between the top's buttons and the song's name. */
    private void fitCardArt() {
        int width = mRoot.getWidth();
        View controls = mRoot.findViewById(R.id.streamcloud_music_player_controls);
        if (width == 0 || controls.getTop() == 0) return;
        float dp = mRoot.getResources().getDisplayMetrics().density;
        // Midway between the round buttons and the song's name, which stays put (the column grows up from the
        // bottom). The gap on both sides always holds the sung line or the Lyrics pill (46dp): their coming and
        // going between songs doesn't move the card.
        View minimize = mRoot.findViewById(R.id.streamcloud_music_player_handle);
        int gap = Math.round(50 * dp);
        int under = Math.round(minimize.getBottom() + minimize.getTranslationY()) + gap;
        int foot = controls.getTop() + mTitleRow.getTop() - gap;
        // Focus (or the bare page): the sung line's row is weighted and grows up into that gap and past it,
        // big; the card ends over the row, not over the title, or the words land on the cover.
        if (mLineRow.getVisibility() != View.GONE && ((android.widget.LinearLayout.LayoutParams) mLineRow.getLayoutParams()).weight > 0) {
            foot = Math.min(foot, controls.getTop() + mLineRow.getTop());
        }
        int room = foot - under;
        if (room <= 0) return;
        float shape = cardShape();
        int side = Math.min(Math.round(width * 0.84f), Math.round(room / shape)); // a wide video still whole, a tall clip too
        int artHeight = Math.round(side * shape);
        ViewGroup.MarginLayoutParams art = (ViewGroup.MarginLayoutParams) mArt.getLayoutParams();
        int x = (width - side) / 2, y = under + (room - artHeight) / 2;
        if (art.width != side || art.height != artHeight || art.leftMargin != x || art.topMargin != y) {
            art.width = side;
            art.height = artHeight;
            art.leftMargin = x;
            art.topMargin = y;
            mArt.setLayoutParams(art);
        }
    }

    /** The glow rides on the card: its place, size, swing and fade, every frame. */
    private void followGlow() {
        CardGlow glow = mCardGlow;
        if (glow == null) return;
        int pad = glow.pad;
        ViewGroup.LayoutParams params = glow.getLayoutParams();
        if (params.width != mArt.getWidth() + 2 * pad || params.height != mArt.getHeight() + 2 * pad) {
            params.width = mArt.getWidth() + 2 * pad;
            params.height = mArt.getHeight() + 2 * pad;
            glow.setLayoutParams(params);
        }
        glow.setVisibility(mArt.getVisibility());
        glow.setRound(disc());
        glow.setTranslationX(mArt.getLeft() + mArt.getTranslationX() - pad);
        glow.setTranslationY(mArt.getTop() + mArt.getTranslationY() - pad);
        glow.setPivotX(pad + mArt.getPivotX());
        glow.setPivotY(pad + mArt.getPivotY());
        glow.setScaleX(mArt.getScaleX());
        glow.setScaleY(mArt.getScaleY());
        glow.setRotation(mArt.getRotation());
        glow.setRotationY(mArt.getRotationY());
        glow.setCameraDistance(mArt.getCameraDistance());
        glow.setAlpha(mArt.getAlpha());
    }

    /** A soft glow in the cover's colour under a card, peeking out at its sides and foot (as Reels' covers glow). */
    private static final class CardGlow extends View {
        final int pad;
        private final float mBlur;
        private final float mRadius;
        private boolean mRound; // under a record
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        @Nullable private android.graphics.Bitmap mMask;

        CardGlow(Context context) {
            super(context);
            float dp = context.getResources().getDisplayMetrics().density;
            mBlur = 26 * dp;
            mRadius = 20 * dp;
            pad = (int) Math.ceil(2 * mBlur);
            setColor(0xFFF2F2F2);
        }

        void setRound(boolean round) {
            if (round == mRound) return;
            mRound = round;
            mMask = null;
            invalidate();
        }

        void setColor(int accent) {
            boolean grey = accent == 0xFFF2F2F2;
            if (!grey) { // over the cover's own blurred colour: lit up, or it melts into the page
                float[] hsv = new float[3];
                Color.colorToHSV(accent, hsv);
                hsv[1] = Math.min(1f, hsv[1] * 1.25f + 0.1f);
                hsv[2] = Math.max(hsv[2], 0.95f);
                accent = Color.HSVToColor(hsv);
            }
            mPaint.setColor(accent);
            mPaint.setAlpha(grey ? 0x80 : 0xD9); // grey covers: a softer white glow
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
            if (w <= 0 || h <= 0) return;
            float inset = Math.min(w, h) * 0.04f; // it peeks out round the sides, most at the foot
            int gw = Math.round(w - 2 * inset), gh = Math.round(h - inset);
            if (mMask == null || mMask.getWidth() != gw + 2 * pad || mMask.getHeight() != gh + 2 * pad) {
                // blurred once per size, as an alpha mask the paint colours
                mMask = android.graphics.Bitmap.createBitmap(gw + 2 * pad, gh + 2 * pad, android.graphics.Bitmap.Config.ALPHA_8);
                Paint blur = new Paint(Paint.ANTI_ALIAS_FLAG);
                blur.setMaskFilter(new BlurMaskFilter(mBlur, BlurMaskFilter.Blur.NORMAL));
                float radius = mRound ? Math.min(gw, gh) / 2f : mRadius;
                new Canvas(mMask).drawRoundRect(pad, pad, pad + gw, pad + gh, radius, radius, blur);
            }
            canvas.drawBitmap(mMask, inset, inset * 2f, mPaint);
        }
    }

    /** The card in the middle of the left half. */
    private void fitLandArt() {
        int width = mRoot.getWidth();
        int height = mRoot.getHeight();
        if (width == 0 || height == 0) return;
        float dp = mRoot.getResources().getDisplayMetrics().density;
        Insets bars = bars();
        int left = bars.left;
        int half = width / 2 - left;
        // The handle over the card, not the screen's middle (it ran into the title on the right); the card under it.
        View handle = mRoot.findViewById(R.id.streamcloud_music_player_handle);
        int top = handle.getTop() + Math.round(handle.getTranslationY()) + handle.getHeight() + Math.round(14 * dp);
        int bottom = bars.bottom + Math.round(12 * dp);
        int box = Math.max(0, Math.min(height - top - bottom, half - Math.round(56 * dp)));
        float shape = cardShape();
        int side = Math.round(box / Math.max(1f, shape)), artHeight = Math.round(box * Math.min(1f, shape)); // whole, wide or tall
        int y = top + Math.max(0, (height - top - bottom - artHeight) / 2);
        int x = left + (half - side) / 2, boxX = left + (half - box) / 2; // the buttons keep the square's width
        if (mGlacier) { // Minimize, Best part and More over the cover as upright: at the screen's end More met the heart
            View more = (View) mRoot.findViewById(R.id.streamcloud_music_player_more).getParent();
            handle.setTranslationX(boxX - handle.getLeft());
            more.setTranslationX(boxX + box - more.getRight());
            if (mCard) mRoot.findViewById(R.id.streamcloud_music_player_best_part).setTranslationX(x + side / 2f - width / 2f);
        } else {
            handle.setTranslationX(x + side / 2f - (handle.getLeft() + handle.getWidth() / 2f));
        }
        ViewGroup.MarginLayoutParams art = (ViewGroup.MarginLayoutParams) mArt.getLayoutParams();
        if (art.width != side || art.height != artHeight || art.leftMargin != x || art.topMargin != y) {
            art.width = side;
            art.height = artHeight;
            art.leftMargin = x;
            art.topMargin = y;
            mArt.setLayoutParams(art);
        }
    }

    /**
     * The song's pill is glass in its cover's colour: the accent over the frost, light enough that the
     * white text stays clear, easing over from the last song's like the bars.
     */
    private void tintInfoPill(int accent) {
        com.newtube.mobile.ui.common.GlassView pill = mRoot.findViewById(R.id.streamcloud_music_player_info);
        int to = accent == 0xFFF2F2F2 ? 0x17FFFFFF : (accent & 0x00FFFFFF) | 0x26000000; // faint: the pill stays in the background
        float dp = mRoot.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable badge = new android.graphics.drawable.GradientDrawable();
        badge.setCornerRadius(8 * dp);
        badge.setColor((accent & 0x00FFFFFF) | 0x2E000000);
        badge.setStroke(Math.max(1, Math.round(0.75f * dp)), (accent & 0x00FFFFFF) | 0x80000000);
        mFormat.setBackground(badge);
        int from = pill.getTint();
        if (from == to) return;
        android.animation.ValueAnimator shift = android.animation.ValueAnimator.ofArgb(from, to).setDuration(600);
        shift.addUpdateListener(a -> pill.setTint((int) a.getAnimatedValue()));
        shift.start();
    }

    /**
     * A bright cover (white, pastel) blurred behind the controls washed out the white icons and their
     * light glass (#323): the scrim darkens it until the backdrop is no brighter than about 45%.
     */
    /** The scrim's resting alpha for this cover: the minimize flight hands back this, not 1 (a black player). */
    private float mDim = 0.25f;

    /** Ambient blur on or off (the menu's switch): off, the player's plain background shows. */
    public void applyAmbient() {
        int shown = StreamCloudMusic.ambient(mRoot.getContext()) ? View.VISIBLE : View.INVISIBLE;
        mBg.setVisibility(shown);
        if (mBlobs != null) mBlobs.setVisibility(shown);
        if (mMetroBackdrop != null) mMetroBackdrop.setVisibility(shown);
        mRoot.findViewById(R.id.streamcloud_music_player_scrim).setVisibility(shown);
    }

    private void dimForCover(android.graphics.drawable.Drawable art) {
        android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Rect bounds = art.copyBounds();
        art.setBounds(0, 0, 16, 16);
        art.draw(new android.graphics.Canvas(small));
        art.setBounds(bounds);
        float sum = 0f;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int p = small.getPixel(x, y);
            sum += (0.2126f * android.graphics.Color.red(p) + 0.7152f * android.graphics.Color.green(p)
                    + 0.0722f * android.graphics.Color.blue(p)) / 255f;
        }
        small.recycle();
        float lum = sum / 256f;
        float dim = lum > 0.6f ? Math.min(0.6f, 1f - 0.45f / lum) : 0.25f;
        mDim = Math.max(0.25f, dim);
        mRoot.findViewById(R.id.streamcloud_music_player_scrim).animate().alpha(mDim).setDuration(700).start();
    }

    /** The new cover is here: in from the side the songs move from, unless it is the first one. */
    private void showArt(@Nullable android.graphics.drawable.Drawable art) {
        if (art == null) return;
        int w = art.getIntrinsicWidth(), h = art.getIntrinsicHeight();
        // taller than square: a square, cropped a little. A video song: always the square, its picture
        // centred in it (a wide thumbnail's short box pinned the video to the top).
        mArtShape = artShape(w, h);
        mArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mArt.setImageDrawable(art);
        fitArt();
        ambient(art);
        int accent = accent(art);
        dimForCover(art);
        ((EqBars) mRoot.findViewById(R.id.streamcloud_music_player_eq)).setColor(accent);
        mAccent = accent;
        if (mQueueBars != null) mQueueBars.setColor(accent);
        if (mGamesPage != null) mGamesPage.setAccent(accent);
        tintInfoPill(accent);
        if (mGlacier) tintGlacier(accent);
        if (mMetro) tintMetro(accent);
        if (mBlobs != null) mBlobs.setCover(art, accent);
        if (mCardGlow != null) mCardGlow.setColor(accent);
        Float at = SWUNG.get(mArt);
        if (at != null && Math.abs(at) >= 0.99f) { // it left: come in from the other side
            place(mArt, mDir, artDist(), 24f);
            swing(mArt, 0f, 440, artDist(), 24f, null);
        }
    }

    /**
     * The app's image loader, not the player activity's: the activity holds its images while a song
     * opens until the first video frame, and a song shows none, so the cover waited for the hold's
     * 6 s timeout on every switch.
     */
    private com.bumptech.glide.RequestManager images() {
        return Glide.with(mArt.getContext().getApplicationContext());
    }

    void bind(@Nullable Video video) {
        if (video == null) return;
        mVideo = video;
        boolean switching = mVideoId != null && video.videoId != null && !video.videoId.equals(mVideoId);
        View smoothHint = mRoot.findViewById(R.id.streamcloud_music_player_smooth_hint);
        smoothHint.setVisibility(StreamCloudMusic.showSmoothHint(mRoot.getContext()) ? View.VISIBLE : View.GONE);
        mRoot.findViewById(R.id.streamcloud_music_player_smooth_hint_close).setOnClickListener(v -> {
            StreamCloudMusic.closeSmoothHint(v.getContext());
            smoothHint.setVisibility(View.GONE);
        });
        Runnable names = () -> showNames(video);
        View nameBlock = (View) mTitle.getParent();
        if (switching && mFrom == null) { // the old song swipes away, the new one comes in behind it (out of a card the cover grows in instead: openFrom)
            int dir = mDir;
            mDir = 1;
            float nameDist = mRoot.getWidth() * 0.3f;
            swing(nameBlock, -dir, 200, nameDist, 0f, () -> {
                names.run();
                place(nameBlock, dir, nameDist, 0f);
                swing(nameBlock, 0f, 560, nameDist, 0f, null);
            });
            mArt.setCameraDistance(9000 * mArt.getResources().getDisplayMetrics().density);
            mArtLeaving = true;
            mPendingArt = null;
            mDir = dir; // showArt reads it until the cover is in
            Float gone = SWUNG.get(mArt); // a swiped cover is already on its way out: no second wait
            swing(mArt, -dir, gone != null && Math.abs(gone) >= 0.99f ? 16 : 240, artDist(), 24f, () -> {
                mArtLeaving = false;
                ((FadeImage) mArt).rewind(); // a new record from its start
                android.graphics.drawable.Drawable art = mPendingArt;
                mPendingArt = null;
                showArt(art);
                mDir = 1;
            });
        } else if (!SWINGS.containsKey(nameBlock)) {
            names.run();
        }
        // MEETUNE(video song): a song that is itself a video turns into its video song, same id.
        if (video.videoId != null && video.videoId.equals(mVideoId) && !mVideoSong && StreamCloudMusic.isVideoSong(video)) {
            startVideoSong();
            swapFormat(); // now streamed: the cached file's format line goes
        } else if (video.videoId != null && video.videoId.equals(mVideoId) && mVideoSong && !StreamCloudMusic.isVideoSong(video)) {
            dropVideo(); // Hide video song on a song that is itself the video: its cover and canvas again
            reloadCanvas(video);
            swapFormat();
        }
        if (mCanvasNoName && video.videoId != null && video.videoId.equals(mVideoId) && !mVideoSong
                && video.getTitle() != null) {
            reloadCanvas(video); // the name came in after the song started: ask with it
        }
        if (video.videoId != null && !video.videoId.equals(mVideoId)) {
            mVideoId = video.videoId;
            mNextArtFetched = false;
            images().load(StreamCloudMusic.art(video)).into((ImageView) mRoot.findViewById(R.id.streamcloud_music_player_head_art));
            fetchLyrics(video);
            if (StreamCloudMusic.isVideoSong(video)) startVideoSong();
            else {
                dropVideo();
                reloadCanvas(video);
            }
            loadBestPart(video.videoId);
            if (mRoot.getContext() instanceof android.app.Activity) {
                StreamCloudMusic.learn((android.app.Activity) mRoot.getContext(), video); // the menu's Open album, Open artist
                StreamCloudMusic.checkLike((android.app.Activity) mRoot.getContext(), video.videoId, this::update);
                StreamCloudMusic.remember(mRoot.getContext(), video);
            }
            swapFormat(); // the old song's format blurs away; the new one blurs in once it plays
            // A new load hands the old song's bitmaps back to Glide, which may recycle them while the
            // old cover still swings out and the backdrop still fades from it: keep our own copies.
            mArt.setImageDrawable(ownCopy(mArt));
            mBg.setImageDrawable(ownCopy(mBg));
            String art = NO_MAXRES.contains(video.videoId) // known missing: straight to the fallback
                    ? "https://i.ytimg.com/vi/" + video.videoId + "/hqdefault.jpg" : StreamCloudMusic.art(video);
            String fallback = "https://i.ytimg.com/vi/" + video.videoId + "/hqdefault.jpg";
            com.bumptech.glide.RequestManager images = images();
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> cover = images.load(art)
                    .error(images.load(fallback));
            if (art.startsWith("https://i.ytimg.com/")) { // a video's big thumbnail: its small one first, quick
                cover = cover.thumbnail(images.load("https://i.ytimg.com/vi/" + video.videoId + "/mqdefault.jpg"));
            }
            // The cover fills the square at the top; a wide thumbnail (a song with no album art) is cropped
            // to its middle, where a Topic song keeps its album art.
            cover.into(new com.bumptech.glide.request.target.CustomViewTarget<ImageView, android.graphics.drawable.Drawable>(mArt) {
                @Override
                protected void onResourceCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                }

                @Override
                public void onLoadFailed(@Nullable android.graphics.drawable.Drawable error) {
                    if (mArtLeaving) mPendingArt = mArt.getDrawable(); // nothing new: the old cover comes back
                    else showArt(mArt.getDrawable());
                }

                @Override
                public void onResourceReady(@androidx.annotation.NonNull android.graphics.drawable.Drawable art,
                                            @Nullable com.bumptech.glide.request.transition.Transition<? super android.graphics.drawable.Drawable> t) {
                    if (mArtLeaving) mPendingArt = art; // in once the old one is out
                    else showArt(art);
                }
            });
        }
    }

    // ----------------------------------------------------------------------------- lyrics

    private void fetchLyrics(Video video) {
        String id = video.videoId;
        // The song before's line leaves with it, and none is picked until the player is on this song:
        // its position is still the old song's for a moment, which lit a line from this song's middle.
        mLine.animate().cancel();
        mLine.setText(null);
        mLine.setAlpha(0f);
        ((ViewGroup) mLineRow).getChildAt(1).setAlpha(0f);
        mGamesHint = false;
        endPlainHint();
        mLyricsHeld = true;
        mLyricsHeldAt = android.os.SystemClock.uptimeMillis();
        mLyrics = null;
        mLyricsAsked = false;
        mLyricsOffset = 0;
        Lyrics kept = keptLyrics(mRoot.getContext(), video);
        if (kept != null) { // saved with the song's download: no internet needed
            mLyricsAsked = true;
            mLyrics = kept;
            showLyrics();
            return;
        }
        showLyrics();
        fetchLyrics(mRoot.getContext(), id, video.getTitle(), video.getAuthor(), lyrics -> {
            if (!id.equals(mVideoId)) return; // an answer for the song before
            mLyricsAsked = true;
            mLyrics = lyrics;
            showLyrics();
        });
    }

    /** MEETUNE(add-ons): the song's lyrics from an add-on that has them, else from the usual sources; null: none. */
    private static void fetchLyrics(Context context, String id, @Nullable String name, @Nullable String author,
                                    androidx.core.util.Consumer<Lyrics> result) {
        Context app = context.getApplicationContext();
        String title = name != null ? name : "", artist = author != null ? author : "";
        Runnable usual = () -> Lyrics.fetch(id, title, artist,
                song -> result.accept(song != null ? song.lyrics(song.shown) : null));
        if (!com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.hasLyrics(app)) {
            usual.run();
            return;
        }
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        Lyrics.POOL.execute(() -> {
            String[] sent = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.lyrics(app, id, title, artist);
            Lyrics found = null;
            if (sent != null) {
                found = Lyrics.parseLrc(sent[0], title, artist, sent[1]);
                if (found.lines.isEmpty()) { // no times in it: the words alone
                    found = new Lyrics(title, artist, java.util.Arrays.asList(sent[0].trim().split("\\r?\\n")), null, sent[1]);
                }
            }
            Lyrics lyrics = found;
            main.post(() -> {
                if (lyrics != null) result.accept(lyrics); else usual.run();
            });
        });
    }

    /** A song's lyrics for MeeTune Reels' flipped cover: its lines (null: none found) and, when timed, their starts. */
    public interface LyricsResult {
        void accept(@Nullable java.util.List<CharSequence> lines, @Nullable long[] times);
    }

    /** The player's own lyrics search (same sources and cache), answered on the main thread. */
    public static void findLyrics(Context context, String videoId, @Nullable String title, @Nullable String artist, LyricsResult result) {
        fetchLyrics(context, videoId, title, artist, lyrics -> {
            boolean any = lyrics != null && !lyrics.lines.isEmpty();
            java.util.List<CharSequence> lines = new java.util.ArrayList<>();
            for (int i = 0; any && i < lyrics.lines.size(); i++) lines.add(lyrics.text(i, StreamCloudMusic.romanizedLyrics(context)));
            result.accept(any ? lines : null, any ? lyrics.times : null);
        });
    }

    private static java.io.File lyricsFile(Context context, String videoId) {
        return new java.io.File(context.getFilesDir(), "streamcloud_music_lyrics/" + videoId + ".lrc");
    }

    @Nullable
    private static java.io.File legacyLyricsFile(Context context, String videoId) {
        java.io.File legacy = new java.io.File(context.getFilesDir(), "meetune_lyrics/" + videoId + ".lrc");
        return legacy.isFile() ? legacy : null;
    }

    /**
     * Saves a downloaded song's lyrics on the phone, for the player to show offline. The file's first
     * line is T (timed) or U, then the source; the rest is LRC or plain lines.
     */
    public static void keepLyrics(Context context, Video video) {
        if (video == null || video.videoId == null) return;
        java.io.File file = lyricsFile(context.getApplicationContext(), video.videoId);
        fetchLyrics(context, video.videoId, video.getTitle(), video.getAuthor(), lyrics -> {
                    if (lyrics == null || lyrics.lines.isEmpty()) return;
                    StringBuilder out = new StringBuilder(lyrics.times != null ? "T" : "U")
                            .append(lyrics.source != null ? lyrics.source : "").append('\n');
                    for (int i = 0; i < lyrics.lines.size(); i++) {
                        if (lyrics.times != null) {
                            long t = lyrics.times[i];
                            out.append(String.format(Locale.ROOT, "[%02d:%02d.%03d]", t / 60_000, t / 1000 % 60, t % 1000));
                        }
                        out.append(lyrics.lines.get(i).replace('\n', ' ')).append('\n');
                    }
                    Lyrics.POOL.execute(() -> {
                        file.getParentFile().mkdirs();
                        try (java.io.FileOutputStream stream = new java.io.FileOutputStream(file)) {
                            stream.write(out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        } catch (java.io.IOException ignored) {
                            // no space: the player asks online as before
                        }
                    });
                });
    }

    /** Drops a song's saved lyrics with its download. */
    public static void forgetLyrics(Context context, String videoId) {
        //noinspection ResultOfMethodCallIgnored
        lyricsFile(context.getApplicationContext(), videoId).delete();
        java.io.File legacy = legacyLyricsFile(context.getApplicationContext(), videoId);
        if (legacy != null) legacy.delete();
    }

    @Nullable
    private static Lyrics keptLyrics(Context context, Video video) {
        java.io.File file = lyricsFile(context, video.videoId);
        if (!file.isFile()) file = legacyLyricsFile(context, video.videoId);
        if (file == null || !file.isFile()) return null;
        try (java.util.Scanner in = new java.util.Scanner(file, "UTF-8")) {
            String text = in.useDelimiter("\\A").hasNext() ? in.next() : "";
            int cut = text.indexOf('\n');
            if (cut < 1) return null;
            String source = text.substring(1, cut);
            String body = text.substring(cut + 1);
            String title = video.getTitle() != null ? video.getTitle() : "";
            String artist = video.getAuthor() != null ? video.getAuthor() : "";
            return text.charAt(0) == 'T' ? Lyrics.parseLrc(body, title, artist, source)
                    : new Lyrics(title, artist, java.util.Arrays.asList(body.split("\n")), null, source);
        } catch (Exception e) {
            return null;
        }
    }

    /** The lines into the lyrics page; the line over the bar shows only for timed lyrics. */
    private void showLyrics() {
        Context context = mRoot.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        mLyricLines.removeAllViews();
        mSung = -2;
        mInBreak = false;
        mWordLyrics = StreamCloudMusic.wordLyrics(context);
        mLyricsFont = StreamCloudMusic.lyricsFont(context);
        mLine.setTypeface(StreamCloudMusic.lyricsTypeface(context));
        mLyricsMotion = StreamCloudMusic.lyricsMotion(context);
        mRomanized = StreamCloudMusic.romanizedLyrics(context);
        if (mLyrics == null || mLyrics.lines.isEmpty()) {
            mLyricLines.addView(lyricLine(context.getString(mLyricsAsked
                    ? R.string.streamcloud_music_lyrics_none : R.string.streamcloud_music_lyrics_finding), 22, 0x99FFFFFF));
        } else if (mLyrics.times == null) {
            TextView text = lyricLine(mLyrics.text(mRomanized), 22, 0xE6FFFFFF);
            text.setLineSpacing(0, 1.25f);
            mLyricLines.addView(text);
        } else {
            for (int i = 0; i < mLyrics.lines.size(); i++) {
                TextView line = lyricLine(mLyrics.text(i, mRomanized), 30, 0x59FFFFFF);
                line.setPadding(0, 0, 0, Math.round(20 * density));
                long at = Math.max(0, mLyrics.times[i] - mLyricsOffset);
                line.setOnClickListener(v -> { // like Spotify: a tapped line plays from there
                    mControls.seek(at);
                    if (!mControls.playing()) mControls.playPause();
                    mTouchedAt = -HANDS_OFF_MS; // the tapped line is the sung one now: no reading-ahead wait
                    followLyrics(at);
                });
                mLyricLines.addView(line);
            }
        }
        if (mLyrics != null && mLyrics.source != null && !mLyrics.source.isEmpty()) {
            TextView source = lyricLine(context.getString(R.string.mobile_lyrics_source, mLyrics.source), 14, 0x99FFFFFF);
            source.setTypeface(com.newtube.mobile.ui.common.AppFont.regular(source.getContext()));
            source.setPadding(0, Math.round(12 * density), 0, 0);
            mLyricLines.addView(source);
        }
        mLineRow.setVisibility(lineRowVisibility(mMode));
        // While they load, the line over the bar says so; then the sung line takes over (or it goes).
        if (lyricsLoading()) showLine(context.getString(R.string.streamcloud_music_lyrics_coming));
        else showLine(""); // the sung line (if timed) comes in on the next follow
        followLyrics(mControls.position());
        if (mLyricsAsked && (mLyrics == null || mLyrics.lines.isEmpty()) && mMode == NORMAL) offerGames();
        else if (mLyrics != null && mLyrics.times == null && !mLyrics.lines.isEmpty() && mMode == NORMAL) offerPlainLyrics();
    }

    private boolean mPlainHint;
    @Nullable private android.graphics.drawable.Drawable mLineRipple;
    @Nullable private String mPlainHintFor;

    /** Lyrics, but none timed: no line to sing over the bar, so its room says they are there (once a song, 5 s). */
    private void offerPlainLyrics() {
        String id = mVideoId;
        if (mPlainHint || id == null || id.equals(mPlainHintFor) || !StreamCloudMusic.lyricsHint(mRoot.getContext())) return;
        mPlainHintFor = id;
        mPlainHint = true;
        mLineRow.setVisibility(View.VISIBLE);
        lineHolds(true);
        ((ViewGroup) mLineRow).getChildAt(1).setVisibility(View.GONE);
        View hint = mRoot.findViewById(R.id.streamcloud_music_player_plain_hint);
        hint.setVisibility(View.VISIBLE);
        blurIn(hint);
        mLineRow.postDelayed(() -> { // gone after 5 s, unless it was tapped open to read
            if (mPlainHint && mPlainScroll == null && id.equals(mVideoId)) endPlainHint();
        }, 5000);
    }

    @Nullable private android.widget.ScrollView mPlainScroll;

    /** The sung line hidden but holding the row's height (two lines, whatever the layout), with no width. */
    private void lineHolds(boolean on) {
        android.widget.LinearLayout.LayoutParams params = (android.widget.LinearLayout.LayoutParams) mLine.getLayoutParams();
        params.width = on ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
        params.weight = on ? 0 : 1;
        mLine.setLayoutParams(params);
        mLine.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
    }

    /** The open words fill the row: all of it in Focus's layout (weighted), else the sung line's two lines. */
    private void sizePlain() {
        if (mPlainScroll == null) return;
        boolean big = ((android.widget.LinearLayout.LayoutParams) mLineRow.getLayoutParams()).weight > 0;
        ViewGroup.LayoutParams params = mPlainScroll.getLayoutParams();
        params.height = big ? ViewGroup.LayoutParams.MATCH_PARENT
                : mLine.getLineHeight() * 2 + mLine.getPaddingTop() + mLine.getPaddingBottom();
        mPlainScroll.setLayoutParams(params);
        ((TextView) mPlainScroll.getChildAt(0)).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, mLine.getTextSize());
    }

    /** The hint tapped: the words themselves, scrolling in the sung line's room (a tap on them: the lyrics page). */
    private void openPlainLyrics() {
        if (!mPlainHint || mLyrics == null || mPlainScroll != null) return;
        android.content.Context context = mRoot.getContext();
        View hint = mRoot.findViewById(R.id.streamcloud_music_player_plain_hint);
        hint.setVisibility(View.GONE);
        TextView words = new TextView(context);
        words.setText(mLyrics.text(StreamCloudMusic.romanizedLyrics(context)));
        words.setTextColor(0xD9FFFFFF);
        words.setTypeface(mLine.getTypeface());
        words.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, mLine.getTextSize());
        words.setLineSpacing(0f, 1.15f);
        words.setOnClickListener(v -> {
            endPlainHint();
            setMode(LYRICS);
        });
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        // The row lets its children draw past it (frostButtons, for the glass), so the words clip themselves.
        scroll.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        scroll.setClipToOutline(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(Math.round(12 * context.getResources().getDisplayMetrics().density));
        scroll.setOnTouchListener((v, event) -> { // its own drags: the page under it does not slide away
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        scroll.addView(words);
        ((ViewGroup) mLineRow).addView(scroll, new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mPlainScroll = scroll;
        sizePlain();
        blurIn(scroll);
    }

    private void endPlainHint() {
        if (!mPlainHint) return;
        mPlainHint = false;
        if (mPlainScroll != null) {
            ((ViewGroup) mLineRow).removeView(mPlainScroll);
            mPlainScroll = null;
        }
        mRoot.findViewById(R.id.streamcloud_music_player_plain_hint).setVisibility(View.GONE);
        lineHolds(false);
        ((ViewGroup) mLineRow).getChildAt(1).setVisibility(View.VISIBLE);
        mLineRow.setVisibility(lineRowVisibility(mMode));
    }

    private boolean mGamesHint;
    @Nullable private String mGamesHintFor;

    /** No lyrics to read: for 6 s the line over the bar offers the games instead (once a song). */
    private void offerGames() {
        String id = mVideoId;
        if (id == null || id.equals(mGamesHintFor)) return;
        mGamesHintFor = id;
        mGamesHint = true;
        mLineRow.setVisibility(View.VISIBLE);
        showLine(mRoot.getContext().getString(R.string.streamcloud_music_games_offer));
        mLineRow.postDelayed(() -> {
            if (mGamesHint && id.equals(mVideoId)) endGamesHint();
        }, 6000);
    }

    private void endGamesHint() {
        if (!mGamesHint) return;
        mGamesHint = false;
        showLine(""); // fades out; the empty row stays, as INVISIBLE would, so nothing moves
    }

    private boolean lyricsLoading() {
        return !mLyricsAsked && mLyrics == null;
    }

    /** The sung line's row keeps its room on the normal page, lyrics or not, so the title and bar never move. */
    private int lineRowVisibility(int mode) {
        // #590: Customize took the sung line away; its room stays, as for a song without lyrics.
        if (!mPlainHint && !mGamesHint && !StreamCloudMusic.lyricsLine(mRoot.getContext())) {
            return mode == NORMAL || mode == GAMES ? View.INVISIBLE : View.GONE;
        }
        // Games: its room always (two lines, fixed), so the board is one size whatever the song is.
        if (mode == GAMES) return timed() ? View.VISIBLE : View.INVISIBLE;
        if (mode == QUEUE) return timed() ? View.VISIBLE : View.GONE;
        return mode != NORMAL ? View.GONE : timed() || lyricsLoading() || mPlainHint ? View.VISIBLE : View.INVISIBLE;
    }

    private TextView lyricLine(CharSequence text, int sp, int color) {
        TextView line = new TextView(mRoot.getContext());
        line.setText(text);
        line.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        line.setTextColor(color);
        line.setTypeface(StreamCloudMusic.lyricsTypeface(line.getContext()));
        LyricsLayout.matchParentWidth(line);
        return line;
    }

    /** Customize's Lyrics font and animation as they were when these lyrics were shown (issue #441). */
    private int mLyricsFont;
    private int mLyricsMotion;
    /** The Romanized lyrics setting, the same way (issue #587). */
    private boolean mRomanized;

    /** Back from Customize with another font or animation: these lyrics take them at the next line. */
    private void lyricsLook() {
        Context context = mRoot.getContext();
        int motion = StreamCloudMusic.lyricsMotion(context);
        if (motion != mLyricsMotion) {
            for (int i = 0; i < mLyricLines.getChildCount(); i++) {
                if (i != mSung) dimLine(i);
                mLyricLines.getChildAt(i).setAlpha(1f);
            }
            mLyricsMotion = motion;
        }
        if (mRomanized != StreamCloudMusic.romanizedLyrics(context)) {
            mRomanized = !mRomanized;
            for (int i = 0; i < mLyrics.lines.size(); i++) ((TextView) mLyricLines.getChildAt(i)).setText(mLyrics.text(i, mRomanized));
        }
        int font = StreamCloudMusic.lyricsFont(context);
        if (font == mLyricsFont) return;
        mLyricsFont = font;
        android.graphics.Typeface face = StreamCloudMusic.lyricsTypeface(context);
        mLine.setTypeface(face);
        int lines = mLyrics != null ? mLyrics.lines.size() : 0; // not the source line under them
        for (int i = 0; i < Math.min(lines, mLyricLines.getChildCount()); i++) ((TextView) mLyricLines.getChildAt(i)).setTypeface(face);
    }

    /** Line {@code index} is being sung: lit the way the Lyrics animation says. */
    private void lightLine(int index, boolean color) {
        TextView line = (TextView) mLyricLines.getChildAt(index);
        float dp = mRoot.getResources().getDisplayMetrics().density;
        if (mLyricsMotion == StreamCloudMusic.LYRICS_FADE && color) fadeLine(line, 0xFFFFFFFF);
        else if (color) line.setTextColor(0xFFFFFFFF);
        if (mLyricsMotion == StreamCloudMusic.LYRICS_GROW) {
            line.setPivotX(0f);
            line.setPivotY((line.getHeight() - line.getPaddingBottom()) / 2f);
            line.animate().scaleX(1.07f).scaleY(1.07f).setDuration(320)
                    .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD).start();
        } else if (mLyricsMotion == StreamCloudMusic.LYRICS_GLOW) {
            line.setShadowLayer(16 * dp, 0f, 0f, (mAccent & 0x00FFFFFF) | 0xE6000000);
        }
        if (mLyricsMotion == StreamCloudMusic.LYRICS_FOCUS) {
            int lines = mLyrics != null ? Math.min(mLyrics.lines.size(), mLyricLines.getChildCount()) : 0;
            for (int i = 0; i < lines; i++) {
                float alpha = Math.max(0.25f, 1f - 0.3f * Math.abs(i - index));
                View other = mLyricLines.getChildAt(i);
                if (other.getAlpha() != alpha) other.animate().alpha(alpha).setDuration(400).start();
            }
        }
    }

    /** The line's colour eased to {@code to} (the Fade animation). */
    private static void fadeLine(TextView line, int to) {
        Object running = line.getTag();
        if (running instanceof android.animation.ValueAnimator) ((android.animation.ValueAnimator) running).cancel();
        android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofArgb(line.getCurrentTextColor(), to).setDuration(420);
        fade.addUpdateListener(a -> line.setTextColor((int) a.getAnimatedValue()));
        line.setTag(fade);
        fade.start();
    }

    public long lyricsOffset() {
        return mLyricsOffset;
    }

    public void setLyricsOffset(long offsetMs) {
        mLyricsOffset = offsetMs;
    }

    private boolean timed() {
        return mLyrics != null && mLyrics.times != null && !mLyrics.lines.isEmpty();
    }

    /** Lights the sung line, keeps it a third of the way down, and puts it over the bar. */
    private boolean mLyricsHeld;
    private long mLyricsHeldAt;

    private void followLyrics(long position) {
        if (!timed()) return;
        if (mLyricsHeld) { // the new song's start (or 4 s, for a song resumed midway) lets them follow
            if (position >= 1500 && android.os.SystemClock.uptimeMillis() - mLyricsHeldAt < 4000) return;
            mLyricsHeld = false;
        }
        long[] times = mLyrics.times;
        long now = position + mLyricsOffset; // words light on their own time, lines a little ahead
        long at = now + LEAD_MS;
        int sung = -1;
        while (sung + 1 < times.length && times[sung + 1] <= at) sung++;
        // The next line, or word, lights on its own time, not up to a tick late.
        mRoot.removeCallbacks(mFollowNow);
        long next = sung + 1 < times.length ? times[sung + 1] - at : -1;
        long word = mWordLyrics ? mLyrics.nextWordIn(sung, now) : -1;
        if (word >= 0 && (next < 0 || word < next)) next = word;
        if (next >= 0 && mControls.playing() && next <= TICK_MS) {
            mRoot.postDelayed(mFollowNow, Math.max(0, next));
        }
        float rest = breakFill(sung, at);
        if (rest >= 0f) { // an instrumental break: dots fill in turn till the singing comes back
            dimLine(mSung);
            CharSequence dots = dots(rest);
            if (mInBreak && mLine.length() > 0) mLine.setText(dots);
            else showLine(dots);
            mInBreak = true;
            mSung = sung;
            return;
        }
        CharSequence karaoke = mWordLyrics && sung < mLyricLines.getChildCount() ? mLyrics.sung(sung, now, 0xFFFFFFFF, mRomanized) : null;
        if (karaoke != null) ((TextView) mLyricLines.getChildAt(sung)).setText(karaoke);
        if (sung == mSung && !mInBreak) return;
        lyricsLook();
        mInBreak = false;
        dimLine(mSung);
        mSung = sung;
        showLine(sung < 0 ? "" : mLyrics.lines.get(sung).replace("\u266A", "").trim());
        if (sung < 0 || sung >= mLyricLines.getChildCount()) return;
        View line = mLyricLines.getChildAt(sung);
        lightLine(sung, karaoke == null); // without word timing the whole line lights, else its words one by one
        if ((mMode == LYRICS || mMode == FULL) && android.os.SystemClock.uptimeMillis() - mTouchedAt > HANDS_OFF_MS) {
            mLyricsScroll.post(() -> mLyricsScroll.smoothScrollTo(0,
                    Math.max(0, mLyricLines.getTop() + line.getTop() - ((LyricsScroll) mLyricsScroll).room() / 3)));
        }
    }

    /** Line {@code index} back to unsung, its lit words with it. */
    private void dimLine(int index) {
        if (index < 0 || index >= mLyricLines.getChildCount()) return;
        TextView line = (TextView) mLyricLines.getChildAt(index);
        if (mLyricsMotion == StreamCloudMusic.LYRICS_FADE) {
            fadeLine(line, 0x59FFFFFF);
        } else {
            if (line.getTag() instanceof android.animation.ValueAnimator) ((android.animation.ValueAnimator) line.getTag()).cancel();
            line.setTextColor(0x59FFFFFF);
        }
        if (line.getScaleX() != 1f) line.animate().scaleX(1f).scaleY(1f).setDuration(320).start();
        if (line.getShadowRadius() > 0f) line.setShadowLayer(0f, 0f, 0f, 0);
        if (mLyrics != null && mLyrics.words != null && index < mLyrics.lines.size()) line.setText(mLyrics.text(index, mRomanized));
    }

    private boolean mInBreak;
    /** The Word-by-word lyrics setting, as it was when these lyrics were shown. */
    private boolean mWordLyrics = true;
    private final Runnable mFollowNow = new Runnable() {
        @Override
        public void run() {
            followLyrics(mControls.position());
        }
    };

    /**
     * How far through an instrumental break the song is at {@code at} (0..1), or -1 when a line is
     * being sung. A break is the intro before the first line, a pause the source marks, or, where it
     * marks none, a long wait for the next line once this one has surely been sung; and the outro.
     */
    private float breakFill(int sung, long at) {
        long[] times = mLyrics.times;
        if (times.length == 0) return -1f;
        if (sung < 0) {
            return times[0] >= 5000 && times[0] - at > 700 ? Math.min(1f, at / (float) times[0]) : -1f;
        }
        long sungFor = lineMs(sung);
        if (sung + 1 >= times.length) return at - times[sung] > sungFor + 4000 ? 0f : -1f; // the outro
        long next = times[sung + 1];
        long from = -1;
        for (long mark : mLyrics.breaks) {
            if (mark > times[sung] && mark < next && next - mark >= 3000) from = from < 0 ? mark : Math.min(from, mark);
        }
        if (from < 0 && next - times[sung] > 10_000) from = times[sung] + sungFor;
        if (from < 0 || at < from || next - at < 600) return -1f;
        return Math.min(1f, (at - from) / (float) Math.max(1, next - from));
    }

    /** About how long a line takes to sing: its words at a steady pace, 3.5 to 7 seconds. */
    private long lineMs(int line) {
        int words = mLyrics.lines.get(line).trim().split("\s+").length;
        return Math.max(3500, Math.min(7000, words * 600L));
    }

    /** Three dots, lit in turn as the break runs down. */
    private static CharSequence dots(float fill) {
        android.text.SpannableString dots = new android.text.SpannableString("\u25CF  \u25CF  \u25CF");
        for (int i = 0; i < 3; i++) {
            float lit = Math.max(0f, Math.min(1f, fill * 3f - i));
            int alpha = Math.round(255 * (0.3f + 0.7f * lit));
            dots.setSpan(new android.text.style.ForegroundColorSpan(android.graphics.Color.argb(alpha, 255, 255, 255)),
                    i * 3, i * 3 + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return dots;
    }

    /**
     * The line over the bar: shows only while a line is sung (not before the first, nor through
     * instrumental breaks); each next line slides up in as the last slides up out.
     */
    private void showLine(CharSequence words) {
        View chevron = ((ViewGroup) mLineRow).getChildAt(1);
        float shift = 10 * mRoot.getResources().getDisplayMetrics().density;
        boolean lit = mLine.getAlpha() > 0f && mLine.length() > 0;
        boolean tappable = words.length() != 0;
        mLineRow.setClickable(tappable);
        // Not tappable, it takes the page's pressed state: its splash lit up as a grey box under the
        // Lyrics available pill at the start of every swipe down.
        mLineRow.setBackground(tappable ? mLineRipple : null);
        if (lit && android.text.TextUtils.equals(words, mLine.getText())) return;
        mLine.animate().cancel();
        chevron.animate().alpha((words.length() == 0) ? 0f : 1f).setDuration(200).start();
        Runnable in = () -> {
            if ((words.length() == 0)) {
                mLine.setText(null);
                return;
            }
            mLine.setText(words);
            mLine.setTranslationY(shift);
            mLine.setAlpha(0f);
            mLine.animate().alpha(1f).translationY(0f).setDuration(340)
                    .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD).start();
        };
        if (lit) {
            mLine.animate().alpha(0f).translationY(-shift).setDuration(170)
                    .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD).withEndAction(in).start();
        } else {
            in.run();
        }
    }

    void openGames(ComponentActivity activity) {
        if (!isShown()) return;
        if (mGamesPage == null) {
            android.view.ViewStub stub = mRoot.findViewById(R.id.streamcloud_music_player_games_stub);
            mGamesPage = (GamesPage) stub.inflate();
            mGamesPage.setAccent(mAccent);
            mGamesPage.setOnSelectionChanged(this::updateCloseLabel);
            mGamesPage.setOnBack(this::backFromGames);
            activity.getOnBackPressedDispatcher().addCallback(activity, mGamesBack);
            activity.getLifecycle().addObserver(new DefaultLifecycleObserver() {
                @Override public void onPause(LifecycleOwner owner) {
                    mGamesPage.pauseGame();
                }
            });
        }
        setMode(GAMES);
    }

    private void backFromGames() {
        if (mGamesPage.hasGame()) mGamesPage.closeGame();
        else setMode(NORMAL);
    }

    private void updateCloseLabel() {
        int label = mMode != GAMES ? R.string.streamcloud_music_queue_close : mGamesPage.hasGame()
                ? R.string.streamcloud_music_games_return_picker : R.string.streamcloud_music_games_return_song;
        mQueueClose.setContentDescription(mRoot.getResources().getString(label));
    }

    private void padPageTop() {
        int height = mMode == QUEUE || mMode == GAMES ? 46 : mGlacier || mMetro ? 60 : 36; // round top controls
        int top = Math.round(mQueueClose.getTranslationY() + height * mRoot.getResources().getDisplayMetrics().density);
        if (mPage.getPaddingTop() != top) mPage.setPadding(0, top, 0, mPage.getPaddingBottom());
    }

    /**
     * NORMAL: the big art and the song over the controls. LYRICS: the song moves up small with its
     * star and More, the lines between it and the controls. FULL: the lines take the whole page
     * (the controls go), and More becomes Share.
     */
    private void setMode(int mode) {
        if (mode == mMode) return;
        int from = mMode;
        boolean queue = mode == QUEUE;
        boolean games = mode == GAMES;
        boolean subpage = queue || games;
        boolean wasSubpage = from == QUEUE || from == GAMES;
        if ((mode != NORMAL) != (from != NORMAL) || subpage != wasSubpage) {
            setFocus(false); // each page's focus lays out differently: undo it in the old one
        }
        mMode = mode;
        if (mClassicHeader != null) mClassicHeader.setVisibility(mode == NORMAL ? View.VISIBLE : View.GONE);
        if (mMetroTopCenter != null) mMetroTopCenter.setVisibility(mode == NORMAL ? View.VISIBLE : View.GONE);
        if (mMetroCast != null) mMetroCast.setVisibility(mode == NORMAL ? View.VISIBLE : View.GONE);
        if (mode != NORMAL && mRomanized != StreamCloudMusic.romanizedLyrics(mRoot.getContext())) showLyrics();
        setBare(false); // Focus's layout is the player page's alone
        if (mode == NORMAL) mControlsColumn.post(this::showExtras); // back there: bare again if both are off
        View bestPart = mRoot.findViewById(R.id.streamcloud_music_player_best_part); // the player page's alone too
        if (mode == NORMAL && mBestPartReady) {
            if (bestPart.getVisibility() != View.VISIBLE) {
                bestPart.setVisibility(View.VISIBLE);
                blurIn(bestPart);
            }
        } else {
            bestPart.setVisibility(pillAway());
        }
        mGamesBack.setEnabled(games);
        if (from == GAMES) mGamesPage.closeGame();
        boolean lyrics = mode != NORMAL;
        if (lyrics != (from != NORMAL)) {
            fade(mArt, !lyrics);
            fade(mPage, lyrics);
            mTitleRow.setVisibility(lyrics ? View.GONE : View.VISIBLE);
            mRoot.findViewById(R.id.streamcloud_music_player_format_space).setVisibility(lyrics || mLand ? View.GONE : View.INVISIBLE); // the title row's spacer
        }
        int pad = mLyricsButton.getPaddingLeft(); // setBackground swaps in the drawable's padding: keep the icon's 12dp
        mLyricsButton.setBackground(lyrics && !subpage
                ? mLyricsOn != null ? mLyricsOn : androidx.core.content.ContextCompat.getDrawable(mRoot.getContext(), R.drawable.streamcloud_music_lyrics_on)
                : mLyricsButtonBg);
        mLyricsButton.setPadding(pad, pad, pad, pad);
        if (subpage || wasSubpage || from == NORMAL) {
            mLyricsScroll.setVisibility(subpage ? View.GONE : View.VISIBLE);
            mQueuePage.setVisibility(queue ? View.VISIBLE : View.GONE);
            if (mGamesPage != null) mGamesPage.setVisibility(games ? View.VISIBLE : View.GONE);
            mRoot.findViewById(R.id.streamcloud_music_player_handle).setVisibility(subpage ? View.GONE : View.VISIBLE);
            mQueueClose.setVisibility(subpage ? View.VISIBLE : View.GONE);
            updateCloseLabel();
            // Games keep the whole controls, volume and pill, and no toggle: the board is one size
            // throughout, ending right at them (hidden volume left a gap, shown it shrank the board).
            setFocus(queue);
            if (queue) {
                mQueueKey = null;
                refreshQueue();
                mQueueList.scrollToPosition(0);
            } else if (mQueueSearch.length() > 0 || mQueueSearch.hasFocus()) {
                mQueueSearch.setText(null);
                mQueueSearch.clearFocus();
                android.view.inputmethod.InputMethodManager keyboard = (android.view.inputmethod.InputMethodManager)
                        mRoot.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.hideSoftInputFromWindow(mQueueSearch.getWindowToken(), 0);
            }
            if (lyrics) com.newtube.mobile.ui.common.Motion.frostIn(games ? mGamesPage : queue ? mQueuePage : mLyricsScroll);
            padPageTop();
        }
        mLineRow.setVisibility(lineRowVisibility(mode));
        boolean full = mode == FULL;
        mHeadMore.setImageResource(full ? R.drawable.ic_watch_share : R.drawable.ic_streamcloud_music_more);
        mHeadMore.setContentDescription(mRoot.getContext().getString(full ? R.string.streamcloud_music_share : R.string.streamcloud_music_more));
        mControlsColumn.animate().cancel();
        mControlsColumn.setClickable(lyrics); // the lines run under it now: a tap between buttons is not a tap on them
        if (full) {
            mControlsColumn.animate().alpha(0f).translationY(48 * mRoot.getResources().getDisplayMetrics().density)
                    .setDuration(220).setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD)
                    .withEndAction(() -> mControlsColumn.setVisibility(View.INVISIBLE)).start();
        } else {
            mControlsColumn.setVisibility(View.VISIBLE);
            mControlsColumn.animate().alpha(1f).translationY(0f).setDuration(260)
                    .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD).start();
        }
        padPage();
        mSung = -2; // scroll to the sung line in the new room
        mTouchedAt = -HANDS_OFF_MS;
        mRoot.post(() -> followLyrics(mControls.position()));
    }

    // ----------------------------------------------------------------------------- queue

    private static final int ROW_LABEL = 0;
    private static final int ROW_AUTOPLAY = 1; // AutoPlay's own header, its icon and a line under it
    private static final int ROW_NOW = 2;
    private static final int ROW_QUEUED = 3; // the listener's Play next / Add to queue
    private static final int ROW_RADIO = 4; // AutoPlay: the YouTube Music radio's songs
    private static final int ROW_SUGGESTED = 5; // YouTube's suggestions, until the radio is in: not editable

    private static final class QueueRow {
        final int kind;
        @Nullable final Video video;
        final int label;

        QueueRow(int kind, @Nullable Video video, int label) {
            this.kind = kind;
            this.video = video;
            this.label = label;
        }
    }

    private final View mQueuePage;
    private final View mQueueClose;
    private final android.widget.EditText mQueueSearch;
    private final androidx.recyclerview.widget.RecyclerView mQueueList;
    private final List<QueueRow> mQueueRows = new java.util.ArrayList<>();
    /** What the list shows (kinds, ids, the search): a tick that finds the same rebinds nothing. */
    @Nullable private String mQueueKey;
    private boolean mQueueDragging;
    @Nullable private EqBars mQueueBars;
    /** The cover's accent, for the queue's bars too. */
    private int mAccent = Color.WHITE;

    private void refreshQueue() {
        if (mVideo == null || mVideo.videoId == null) return;
        String query = mQueueSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<QueueRow> rows = new java.util.ArrayList<>();
        rows.add(new QueueRow(ROW_LABEL, null, R.string.mobile_watch_queue_now_playing));
        rows.add(new QueueRow(ROW_NOW, mVideo, 0));
        List<QueueRow> queued = new java.util.ArrayList<>();
        List<Video> after = com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance().getAllAfterCurrent();
        if (after != null) {
            for (Video video : after) {
                if (video.fromQueue && !mVideo.videoId.equals(video.videoId) && matches(video, query)) {
                    queued.add(new QueueRow(ROW_QUEUED, video, 0));
                }
            }
        }
        if (!queued.isEmpty()) {
            rows.add(new QueueRow(ROW_LABEL, null, R.string.streamcloud_music_queue_playing_next));
            rows.addAll(queued);
        }
        List<Video> next = StreamCloudMusic.upNext(mVideo);
        int kind = ROW_RADIO;
        if (next.isEmpty()) {
            next = mControls.related();
            kind = ROW_SUGGESTED;
        }
        List<QueueRow> radio = new java.util.ArrayList<>();
        for (Video video : next) {
            if (video.videoId != null && !mVideo.videoId.equals(video.videoId) && matches(video, query)) {
                radio.add(new QueueRow(kind, video, 0));
            }
        }
        if (!radio.isEmpty() || query.isEmpty()) {
            rows.add(new QueueRow(ROW_AUTOPLAY, null, 0));
            rows.addAll(radio);
        }
        StringBuilder key = new StringBuilder(query);
        for (QueueRow row : rows) key.append('|').append(row.kind).append(row.video != null ? row.video.videoId : "");
        if (key.toString().equals(mQueueKey)) return;
        mQueueKey = key.toString();
        mQueueRows.clear();
        mQueueRows.addAll(rows);
        mQueue.notifyDataSetChanged();
    }

    private static boolean matches(Video video, String query) {
        if (query.isEmpty()) return true;
        String title = video.getTitle(), artist = video.getAuthor();
        return (title != null && title.toLowerCase(Locale.ROOT).contains(query))
                || (artist != null && artist.toLowerCase(Locale.ROOT).contains(query));
    }

    /** The X: the playing song skips, a queued one leaves the queue, an AutoPlay one leaves the radio. */
    private void removeFromQueue(QueueRow row) {
        if (row.video == null) return;
        if (row.kind == ROW_NOW) {
            mControls.next();
            return;
        }
        if (row.kind == ROW_QUEUED) {
            com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance().remove(row.video);
        } else if (row.kind == ROW_RADIO) {
            StreamCloudMusic.dropUpNext(row.video.videoId);
        }
        refreshQueue();
    }

    /** A dropped row: its section's new order goes to the playlist (queued) or the radio (AutoPlay). */
    private void commitQueueOrder(int kind) {
        List<Video> order = new java.util.ArrayList<>();
        for (QueueRow row : mQueueRows) if (row.kind == kind) order.add(row.video);
        if (kind == ROW_QUEUED) { // each in turn to just after the playing song, last first
            com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist playlist =
                    com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance();
            for (int i = order.size() - 1; i >= 0; i--) playlist.next(order.get(i));
        } else if (kind == ROW_RADIO) {
            List<String> ids = new java.util.ArrayList<>();
            for (Video video : order) ids.add(video.videoId);
            StreamCloudMusic.reorderUpNext(ids);
        }
        mQueueKey = null;
        refreshQueue();
    }

    private static boolean editable(int kind) {
        return kind == ROW_QUEUED || kind == ROW_RADIO;
    }

    private final androidx.recyclerview.widget.ItemTouchHelper mQueueDrag = new androidx.recyclerview.widget.ItemTouchHelper(
            new androidx.recyclerview.widget.ItemTouchHelper.Callback() {
                private int mDragged = -1;

                @Override
                public int getMovementFlags(@androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView list,
                                            @androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder holder) {
                    int at = holder.getBindingAdapterPosition();
                    boolean drags = at >= 0 && at < mQueueRows.size() && editable(mQueueRows.get(at).kind)
                            && mQueueSearch.length() == 0; // a filtered list has no places to move between
                    return drags ? makeMovementFlags(androidx.recyclerview.widget.ItemTouchHelper.UP
                            | androidx.recyclerview.widget.ItemTouchHelper.DOWN, 0) : 0;
                }

                @Override
                public boolean onMove(@androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView list,
                                      @androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder holder,
                                      @androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder target) {
                    int from = holder.getBindingAdapterPosition(), to = target.getBindingAdapterPosition();
                    if (from < 0 || to < 0 || mQueueRows.get(from).kind != mQueueRows.get(to).kind) return false; // within its section
                    java.util.Collections.swap(mQueueRows, from, to);
                    mQueue.notifyItemMoved(from, to);
                    mDragged = mQueueRows.get(to).kind;
                    return true;
                }

                @Override
                public void onSwiped(@androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder holder, int direction) {
                }

                @Override
                public void onSelectedChanged(@Nullable androidx.recyclerview.widget.RecyclerView.ViewHolder holder, int state) {
                    super.onSelectedChanged(holder, state);
                    if (state == androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG) {
                        mQueueDragging = true;
                        if (holder != null) holder.itemView.setBackgroundColor(0x26FFFFFF);
                    }
                }

                @Override
                public void clearView(@androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView list,
                                      @androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder holder) {
                    super.clearView(list, holder);
                    holder.itemView.setBackground(rowBackground(holder.itemView.getContext()));
                    mQueueDragging = false;
                    if (mDragged >= 0) commitQueueOrder(mDragged);
                    mDragged = -1;
                }
            });

    private static android.graphics.drawable.Drawable rowBackground(Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return androidx.core.content.ContextCompat.getDrawable(context, value.resourceId);
    }

    private final androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder> mQueue =
            new androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                @Override
                public int getItemCount() {
                    return mQueueRows.size();
                }

                @Override
                public int getItemViewType(int position) {
                    int kind = mQueueRows.get(position).kind;
                    return kind == ROW_LABEL || kind == ROW_AUTOPLAY ? kind : ROW_NOW; // every song shares one row
                }

                @androidx.annotation.NonNull
                @Override
                public androidx.recyclerview.widget.RecyclerView.ViewHolder onCreateViewHolder(
                        @androidx.annotation.NonNull ViewGroup parent, int type) {
                    Context context = parent.getContext();
                    float density = context.getResources().getDisplayMetrics().density;
                    View view;
                    if (type == ROW_LABEL) {
                        TextView label = new TextView(context);
                        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19);
                        label.setTextColor(0xB3FFFFFF);
                        label.setTypeface(com.newtube.mobile.ui.common.AppFont.bold(context));
                        label.setPadding(Math.round(22 * density), Math.round(20 * density), Math.round(22 * density), Math.round(6 * density));
                        view = label;
                    } else if (type == ROW_AUTOPLAY) {
                        LinearLayout header = new LinearLayout(context);
                        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
                        header.setPadding(Math.round(22 * density), Math.round(18 * density), Math.round(22 * density), Math.round(8 * density));
                        ImageView icon = new ImageView(context);
                        icon.setImageResource(R.drawable.ic_streamcloud_music_autoplay);
                        header.addView(icon, new LinearLayout.LayoutParams(Math.round(26 * density), Math.round(26 * density)));
                        LinearLayout names = new LinearLayout(context);
                        names.setOrientation(LinearLayout.VERTICAL);
                        names.setPaddingRelative(Math.round(14 * density), 0, 0, 0);
                        TextView title = new TextView(context);
                        title.setText(R.string.streamcloud_music_queue_autoplay);
                        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
                        title.setTextColor(Color.WHITE);
                        title.setTypeface(com.newtube.mobile.ui.common.AppFont.bold(context));
                        TextView summary = new TextView(context);
                        summary.setText(R.string.streamcloud_music_queue_autoplay_summary);
                        summary.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
                        summary.setTextColor(0xB3FFFFFF);
                        names.addView(title);
                        names.addView(summary);
                        header.addView(names);
                        view = header;
                    } else {
                        view = LayoutInflater.from(context).inflate(R.layout.streamcloud_music_queue_row, parent, false);
                    }
                    if (view.getLayoutParams() == null) {
                        view.setLayoutParams(new androidx.recyclerview.widget.RecyclerView.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    }
                    androidx.recyclerview.widget.RecyclerView.ViewHolder holder =
                            new androidx.recyclerview.widget.RecyclerView.ViewHolder(view) { };
                    if (type == ROW_NOW) {
                        view.findViewById(R.id.streamcloud_music_queue_grip).setOnTouchListener((v, event) -> {
                            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) mQueueDrag.startDrag(holder);
                            return false;
                        });
                    }
                    return holder;
                }

                @Override
                public void onBindViewHolder(@androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder holder,
                                             int position) {
                    QueueRow row = mQueueRows.get(position);
                    View view = holder.itemView;
                    if (row.kind == ROW_LABEL) {
                        ((TextView) view).setText(row.label);
                        return;
                    }
                    if (row.video == null) return; // AutoPlay's header: nothing of its own
                    boolean now = row.kind == ROW_NOW;
                    ((TextView) view.findViewById(R.id.streamcloud_music_queue_title)).setText(row.video.getTitle());
                    ((TextView) view.findViewById(R.id.streamcloud_music_queue_artist)).setText(row.video.getAuthor());
                    images().load(StreamCloudMusic.art(row.video)).into((ImageView) view.findViewById(R.id.streamcloud_music_queue_art));
                    view.findViewById(R.id.streamcloud_music_queue_grip).setVisibility(editable(row.kind) ? View.VISIBLE : now ? View.GONE : View.INVISIBLE);
                    view.findViewById(R.id.streamcloud_music_queue_remove).setVisibility(now || editable(row.kind) ? View.VISIBLE : View.GONE);
                    view.findViewById(R.id.streamcloud_music_queue_remove).setOnClickListener(v -> removeFromQueue(row));
                    EqBars bars = view.findViewById(R.id.streamcloud_music_queue_bars);
                    bars.setVisibility(now ? View.VISIBLE : View.GONE);
                    if (now) {
                        mQueueBars = bars;
                        bars.setColor(mAccent); // the cover's colour, as the pill's bars
                        bars.setPlaying(mControls.playing());
                    } else if (mQueueBars == bars) {
                        mQueueBars = null;
                    }
                    view.setOnClickListener(now ? null : v -> mControls.play(row.video));
                    view.setClickable(!now);
                }
            };

    private boolean mFocus;

    /**
     * The volume and the song's pill: gone in Focus, the pill in landscape too, and either one for good
     * when Customize turned it off (issue #402). Both off: Focus has nothing to hide, so no arrow.
     */
    private void showExtras() {
        android.content.Context context = mRoot.getContext();
        boolean volume = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.playerVolume(context);
        boolean format = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.playerFormat(context);
        if (mFocus && !volume && !format) {
            setFocus(false); // it comes back here
            return;
        }
        mRoot.findViewById(R.id.streamcloud_music_player_volume_row).setVisibility(mFocus || !volume ? View.GONE : View.VISIBLE);
        mRoot.findViewById(R.id.streamcloud_music_player_info).setVisibility(mFocus || mLand || !format ? View.GONE : View.VISIBLE);
        mRoot.findViewById(R.id.streamcloud_music_player_focus).setVisibility(mLand || !(volume || format) ? View.GONE : View.VISIBLE);
        setBare(!volume && !format && !mLand && mMode == NORMAL);
        commentsChanged();
    }

    private static final int[] BUTTONS = {R.id.streamcloud_music_player_mode, R.id.streamcloud_music_player_lyrics, R.id.streamcloud_music_player_cast,
        R.id.streamcloud_music_player_queue, R.id.streamcloud_music_player_comments};

    /**
     * The bottom row as Customize has it. Comments keeps its place for a song without them (or not known
     * yet), dimmed: dropping it re-spaced the whole row on every song switch.
     */
    void commentsChanged() {
        android.content.Context context = mRoot.getContext();
        for (int i = 0; i < BUTTONS.length; i++) {
            boolean on = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.playerButton(context,
                    com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.PLAYER_BUTTONS[i]);
            ((View) mRoot.findViewById(BUTTONS[i]).getParent().getParent()).setVisibility(on ? View.VISIBLE : View.GONE);
        }
        View comments = mRoot.findViewById(R.id.streamcloud_music_player_comments);
        boolean has = mControls.hasComments();
        comments.setEnabled(has);
        ((View) comments.getParent()).animate().alpha(has ? 1f : 0.4f).setDuration(200).start();
    }

    /** Both off for good: the page as in Focus, for good (its title where it always is, the sung line big). */
    private boolean mBare;

    private void setBare(boolean on) {
        if (on == mBare) return;
        if (on && mControlsColumn.getWidth() == 0) { // not laid out yet
            mControlsColumn.post(this::showExtras);
            return;
        }
        mBare = on;
        View pill = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
        if (pill.getVisibility() != View.VISIBLE) pill.setVisibility(pillAway());
        int height = ViewGroup.LayoutParams.WRAP_CONTENT;
        if (on) { // the column's height with the volume and the pill in it, so nothing above it moves
            View volume = mRoot.findViewById(R.id.streamcloud_music_player_volume_row);
            View info = mRoot.findViewById(R.id.streamcloud_music_player_info);
            View arrow = mRoot.findViewById(R.id.streamcloud_music_player_focus); // gone too, but there in the full page
            volume.setVisibility(View.VISIBLE);
            info.setVisibility(View.VISIBLE);
            arrow.setVisibility(View.VISIBLE);
            mControlsColumn.measure(View.MeasureSpec.makeMeasureSpec(mControlsColumn.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            height = mControlsColumn.getMeasuredHeight();
            volume.setVisibility(View.GONE);
            info.setVisibility(View.GONE);
            arrow.setVisibility(View.GONE);
        }
        lineLayout(on, height);
    }

    /**
     * Focus: the volume and the song's pill go, the controls settle lower, and the sung line over
     * the bar grows big, as on the lyrics page but one line at a time.
     */
    private void setFocus(boolean on) {
        if (on == mFocus) return;
        mFocus = on;
        android.transition.TransitionManager.beginDelayedTransition((ViewGroup) mRoot,
                new android.transition.AutoTransition().setOrdering(android.transition.TransitionSet.ORDERING_TOGETHER)
                        .setDuration(360).setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD));
        showExtras();
        mRoot.findViewById(R.id.streamcloud_music_player_focus).animate().rotation(on ? 180f : 0f).setDuration(360)
                .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD).start();
        // On the lyrics page that is all: the column shrinks and the lines take its room (padPage).
        if (mMode != NORMAL) return;
        View bestPart = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
        if (bestPart.getVisibility() != View.VISIBLE) bestPart.setVisibility(pillAway()); // its room kept while pinned
        float from = mLine.getTextSize();
        if (on || !mBare) {
            lineLayout(on, on ? mControlsColumn.getHeight() : ViewGroup.LayoutParams.WRAP_CONTENT);
        } else { // out of Focus into the bare page (both turned off while in Focus): its layout, not the plain one
            mBare = false;
            setBare(true);
        }
        // The new size lays out at once; the words grow (or shrink) into it.
        float scale = from / mLine.getTextSize();
        mLine.setPivotX(mLine.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? mLine.getWidth() : 0);
        mLine.setPivotY(0);
        android.animation.ObjectAnimator.ofPropertyValuesHolder(mLine,
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, scale, 1f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, scale, 1f))
                .setDuration(360).start();
    }

    /**
     * Focus's layout ({@code on}): the column keeps {@code height}, so the title stays put; the sung
     * line's row takes the room the volume and the pill leave, big, and the controls settle to the foot.
     */
    private void lineLayout(boolean on, int height) {
        ViewGroup.LayoutParams column = mControlsColumn.getLayoutParams();
        column.height = height;
        mControlsColumn.setLayoutParams(column);
        android.widget.LinearLayout.LayoutParams row = (android.widget.LinearLayout.LayoutParams) mLineRow.getLayoutParams();
        row.height = on ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
        row.weight = on ? 1 : 0;
        mLineRow.setLayoutParams(row);
        float from = mLine.getTextSize();
        android.util.DisplayMetrics metrics = mRoot.getResources().getDisplayMetrics();
        float size = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, on ? 26 : 14, metrics);
        if (on) { // three lines in the room left: with the volume or the pill off for good it is less (#402)
            float small = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14, metrics);
            size = Math.max(small, Math.min(size, lineRoom(height) / (3f * mLine.getLineHeight() / from)));
        }
        mLine.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        mLine.setMaxLines(on ? 3 : 2);
        sizePlain(); // open plain lyrics grow and shrink with the room
    }

    /** The sung line's room in Focus: the column's pinned {@code height} less every child still shown (old layout). */
    private int lineRoom(int height) {
        int room = height - mControlsColumn.getPaddingTop() - mControlsColumn.getPaddingBottom();
        for (int i = 0; i < ((ViewGroup) mControlsColumn).getChildCount(); i++) {
            View child = ((ViewGroup) mControlsColumn).getChildAt(i);
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
            if (child == mLineRow) room -= params.topMargin + params.bottomMargin;
            else if (child.getVisibility() != View.GONE) room -= child.getHeight() + params.topMargin + params.bottomMargin;
        }
        return room;
    }

    /**
     * The lines run down to the page's foot, under the controls (faded out at their top, footLyrics),
     * and can scroll up clear of them.
     */
    @Nullable private android.animation.ValueAnimator mGamesPad;
    private int mGamesPadTo;

    private void padPage() {
        int bottom = mControlsColumn.getPaddingBottom();
        int under = mMode == FULL || mLand ? 0 : mControlsColumn.getHeight() - bottom; // landscape: the controls are beside the lines
        int lines = Math.round(28 * mRoot.getResources().getDisplayMetrics().density) + under;
        // Read now, in the layout: by the post a focus transition has put the column back at its old
        // bounds to animate them, and the board kept that stale height (the seek bar sat on it).
        int column = mControlsColumn.getHeight();
        mPage.post(() -> {
            // Games need the whole board in reach, above the controls; it grows into the room the
            // folded volume leaves, sliding with the column (setFocus). The scrolling pages fade under them.
            int pageBottom = mLand ? bars().bottom : mMode == GAMES ? column : bottom;
            boolean sliding = mGamesPad != null && mGamesPad.isRunning();
            if (sliding && mGamesPadTo == pageBottom) {
                // its own frames lay out again; let it run
            } else if (mPage.getPaddingBottom() != pageBottom) {
                if (sliding) mGamesPad.cancel();
                if (mMode == GAMES && mPage.isShown()) {
                    mGamesPadTo = pageBottom;
                    mGamesPad = android.animation.ValueAnimator.ofInt(mPage.getPaddingBottom(), pageBottom).setDuration(360);
                    mGamesPad.setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD);
                    mGamesPad.addUpdateListener(a -> mPage.setPadding(0, mPage.getPaddingTop(), 0, (int) a.getAnimatedValue()));
                    mGamesPad.start();
                } else {
                    mPage.setPadding(0, mPage.getPaddingTop(), 0, pageBottom);
                }
            }
            if (mQueueList.getPaddingBottom() != lines) { // the list runs under the controls too, faded at their top
                mQueueList.setPadding(0, mQueueList.getPaddingTop(), 0, lines);
            }
            if (mLyricLines.getPaddingBottom() != lines) {
                mLyricLines.setPadding(mLyricLines.getPaddingLeft(), mLyricLines.getPaddingTop(), mLyricLines.getPaddingRight(), lines);
            }
        });
    }

    /** Every frame: the lines fade out where the controls' top is now, even mid-slide. */
    private void footLyrics() {
        if (mPage.getVisibility() != View.VISIBLE) return;
        if (mLand) { // the controls are beside the lines, not over them
            ((LyricsScroll) mLyricsScroll).setFoot(-1);
            ((QueueList) mQueueList).setFoot(-1);
            return;
        }
        int foot =mMode == FULL ? -1 : mControlsColumn.getTop() + Math.round(mControlsColumn.getTranslationY())
                - mPage.getTop() - mLyricsScroll.getTop();
        ((LyricsScroll) mLyricsScroll).setFoot(foot);
        ((QueueList) mQueueList).setFoot(mMode == FULL ? -1 : mControlsColumn.getTop() + Math.round(mControlsColumn.getTranslationY())
                - mPage.getTop() - mQueuePage.getTop() - mQueueList.getTop());
    }

    private static void fade(View view, boolean in) {
        view.animate().cancel();
        if (in) {
            view.setVisibility(View.VISIBLE);
            view.animate().alpha(1f).setDuration(260).start();
        } else {
            view.animate().alpha(0f).setDuration(200).withEndAction(() -> view.setVisibility(View.INVISIBLE)).start();
        }
    }

    private void share() {
        if (mVideoId == null) return;
        android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=" + mVideoId);
        mRoot.getContext().startActivity(android.content.Intent.createChooser(send, null));
    }

    /** A button that bounces (pops with its glass) as it acts. */
    /**
     * Play, previous and next press like glass: a frosted bubble wells up under the finger as the
     * icon sinks in, and on release the icon springs back past its size while the bubble swells
     * and melts away.
     */
    private static void glassPress(View button) {
        android.graphics.drawable.GradientDrawable bubble = new android.graphics.drawable.GradientDrawable();
        bubble.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bubble.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        bubble.setColors(new int[] {0x40FFFFFF, 0x1AFFFFFF});
        bubble.setGradientRadius(button.getLayoutParams().width * 0.55f);
        bubble.setStroke(Math.max(1, Math.round(button.getResources().getDisplayMetrics().density)), 0x59FFFFFF);
        bubble.setAlpha(0);
        button.setBackground(bubble);
        android.animation.ValueAnimator[] fade = {null};
        java.util.function.BiConsumer<Integer, Long> fadeTo = (to, ms) -> {
            if (fade[0] != null) fade[0].cancel();
            fade[0] = android.animation.ValueAnimator.ofInt(bubble.getAlpha(), to);
            fade[0].setDuration(ms);
            fade[0].addUpdateListener(a -> bubble.setAlpha((int) a.getAnimatedValue()));
            fade[0].start();
        };
        button.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.86f).scaleY(0.86f).setDuration(160)
                            .setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD).start();
                    fadeTo.accept(255, 160L);
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(460)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
                    fadeTo.accept(0, 520L);
                    break;
                default:
                    break;
            }
            return false; // the click still happens
        });
    }

    /** MEETUNE(play mode): the button's icon for {@code mode}; stopping after the song dims Autoplay's. */
    private static void showPlayMode(android.widget.ImageView button, int mode) {
        int icon = R.drawable.ic_streamcloud_music_autoplay;
        int label = R.string.streamcloud_music_mode_autoplay;
        if (mode == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_SHUFFLE) {
            icon = R.drawable.ic_streamcloud_music_shuffle;
            label = R.string.streamcloud_music_mode_shuffle;
        } else if (mode == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ONE) {
            icon = R.drawable.ic_streamcloud_music_repeat_one;
            label = R.string.streamcloud_music_mode_repeat_one;
        } else if (mode == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_PAUSE) {
            label = R.string.streamcloud_music_mode_off;
        }
        button.setImageResource(icon);
        button.setImageAlpha(label == R.string.streamcloud_music_mode_off ? 0x66 : 0xFF);
        button.setContentDescription(button.getContext().getString(label));
    }

    private static void bounce(View button, Runnable action) {
        button.setOnClickListener(v -> {
            Haptics.click(v);
            if (!(v.getBackground() instanceof android.graphics.drawable.GradientDrawable) // glassPress animates its own
                    && !(v instanceof GlowIcon && v.getBackground() == null)) { // Next, Previous: their slide
                com.newtube.mobile.ui.common.Motion.pop(v.getParent() instanceof GlassView ? (View) v.getParent() : v);
            }
            action.run();
        });
    }

    // ----------------------------------------------------------------------------- Glacier style

    /** Built Glacier: the activity builds the page again when Customize's Player style changed. */
    boolean glacier() {
        return mGlacier;
    }

    /** The player style it was built in (StreamCloudMusic.STYLE_*): rebuilt when Customize's differs. */
    /** Customize changed the player's style or its card since this page was built: build it again. */
    boolean stale(Context context) {
        return !mLook.equals(StreamCloudMusic.playerLook(context));
    }

    /** Off the screen for good (the style changed): the video song's picture back, the clip let go. */
    void release() {
        dropVideo();
        hide();
        ((ViewGroup) mRoot.getParent()).removeView(mRoot); // detached: the clip's player is released
    }

    /**
     * MEETUNE(player style): Minimal. The cover full screen wide from the very top (or a card, or a record),
     * a bold name, and every button a plain icon: no glass, no circles, no glow.
     */
    private void applyMinimal() {
        Context context = mRoot.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        mTitle.setTextSize(25);
        mTitle.setTypeface(mTitle.getTypeface(), android.graphics.Typeface.BOLD);
        mArtist.setTextSize(17);
        plainGlass(mControlsColumn);
        plainGlass(mRoot.findViewById(R.id.streamcloud_music_player_head));
        for (int id : new int[] {R.id.streamcloud_music_player_best_part, R.id.streamcloud_music_player_plain_hint}) { // words need an edge to tap
            mRoot.findViewById(id).setBackground(rounded(0x26FFFFFF, 999 * dp));
        }
        // Like and More: bigger without their circles, the end one level with the bar's end.
        for (View button : new View[] {mLike, mRoot.findViewById(R.id.streamcloud_music_player_more)}) {
            View cell = (View) button.getParent();
            sizeView(cell, Math.round(42 * dp));
            ((ViewGroup.MarginLayoutParams) cell.getLayoutParams()).setMarginStart(Math.round(4 * dp));
        }
        ((ViewGroup.MarginLayoutParams) mTitleRow.getLayoutParams()).setMarginEnd(-Math.round(9 * dp));
        for (int id : new int[] {R.id.streamcloud_music_player_previous, R.id.streamcloud_music_player_next, R.id.streamcloud_music_player_play}) {
            ((GlowIcon) mRoot.findViewById(id)).setPlain(true);
        }
        ((GlowSeek) mSeek).setBar(StreamCloudMusic.minimal(context, StreamCloudMusic.MIN_SEEK) == StreamCloudMusic.SEEK_WAVEFORM
                ? GlowSeek.WAVEFORM : GlowSeek.CAPSULE);
        mLyricsOn = rounded(0x33FFFFFF, 999 * dp);
        if (StreamCloudMusic.minimal(context, StreamCloudMusic.MIN_HIDE_HANDLE) == 1) {
            mRoot.findViewById(R.id.streamcloud_music_player_handle).setBackground(null); // swipe down and Back still minimize
        }
        if (mTheme == StreamCloudMusic.THEME_LEGACY) {
            mBlobs = new Blobs(context);
            ViewGroup source = (ViewGroup) mBg.getParent();
            source.addView(mBlobs, source.indexOfChild(mBg) + 1, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            applyAmbient();
        }
    }

    /** Classic: the former Music screen's square-cover composition, using MeeTune's current controls. */
    private void applyClassic() {
        Context context = mRoot.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        View handle = mRoot.findViewById(R.id.streamcloud_music_player_handle);
        android.widget.FrameLayout.LayoutParams handleParams =
                (android.widget.FrameLayout.LayoutParams) handle.getLayoutParams();
        handleParams.width = Math.round(46 * density);
        handleParams.height = handleParams.width;
        handleParams.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        handleParams.setMarginStart(Math.round(16 * density));
        handleParams.topMargin = Math.round(6 * density);
        handle.setLayoutParams(handleParams);
        android.graphics.drawable.Drawable chevron = context.getDrawable(R.drawable.ic_chips_expand);
        handle.setBackground(ripple(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                fill(0x33FFFFFF, 0x2EFFFFFF, 23 * density, density),
                new android.graphics.drawable.InsetDrawable(chevron, Math.round(11 * density))})));
        handle.setContentDescription(context.getString(R.string.streamcloud_music_minimize));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(android.view.Gravity.CENTER);
        header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView label = new TextView(context);
        label.setText(R.string.mobile_watch_queue_now_playing);
        label.setTextColor(0xFFFFFFFF);
        label.setTextSize(17);
        label.setTypeface(label.getTypeface(), android.graphics.Typeface.BOLD);
        label.setGravity(android.view.Gravity.CENTER);
        TextView track = new TextView(context);
        track.setTextColor(0xBFFFFFFF);
        track.setTextSize(13);
        track.setSingleLine(true);
        track.setEllipsize(android.text.TextUtils.TruncateAt.END);
        track.setGravity(android.view.Gravity.CENTER);
        header.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        header.addView(track, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.FrameLayout.LayoutParams headerParams = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        int sideInset = Math.round(78 * density);
        headerParams.setMargins(sideInset, Math.round(7 * density), sideInset, 0);
        ((ViewGroup) mRoot).addView(header, headerParams);
        header.setTranslationY(handle.getTranslationY());
        mClassicHeader = header;
        mClassicTrackTitle = track;

        mTitle.setTextSize(24);
        mTitle.setTypeface(mTitle.getTypeface(), android.graphics.Typeface.BOLD);
        mTitle.setFadingEdgeLength(Math.round(30 * density));
        mArtist.setTextSize(17);
        mArtist.setTextColor(0xBFFFFFFF);
        mArt.setElevation(12 * density);
    }

    /**
     * Metro: square cover over a warm album-colour gradient, with output/focus and Cast above it,
     * a compact title row, a wide play pill and the existing player actions below. Canvas remains
     * the independent video layer which follows {@code mArt}; the wash is behind both still and video.
     */
    private void applyMetro() {
        Context context = mRoot.getContext();
        float dp = context.getResources().getDisplayMetrics().density;

        ViewGroup source = (ViewGroup) mBg.getParent();
        mMetroBackdrop = new View(context);
        mMetroBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mMetroGradient = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFFB79B69, 0xFF4B3D25, 0xFF100D08});
        mMetroBackdrop.setBackground(mMetroGradient);
        mMetroBackdrop.setAlpha(0.84f);
        source.addView(mMetroBackdrop, source.indexOfChild(mBg) + 1,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mMetroBackdrop.setVisibility(StreamCloudMusic.ambient(context) ? View.VISIBLE : View.INVISIBLE);

        View handle = mRoot.findViewById(R.id.streamcloud_music_player_handle);
        android.widget.FrameLayout.LayoutParams handleParams =
                (android.widget.FrameLayout.LayoutParams) handle.getLayoutParams();
        handleParams.width = Math.round(44 * dp);
        handleParams.height = handleParams.width;
        handleParams.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        handleParams.setMarginStart(Math.round(16 * dp));
        handleParams.topMargin = Math.round(6 * dp);
        handle.setLayoutParams(handleParams);
        android.graphics.drawable.Drawable chevron = context.getDrawable(R.drawable.ic_chips_expand);
        handle.setBackground(ripple(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                rounded(0x2EFFFFFF, 999 * dp),
                new android.graphics.drawable.InsetDrawable(chevron, Math.round(10 * dp))})));
        handle.setContentDescription(context.getString(R.string.streamcloud_music_minimize));

        // Put the existing output and focus actions in the centered top control group.
        LinearLayout topCenter = new LinearLayout(context);
        topCenter.setOrientation(LinearLayout.HORIZONTAL);
        topCenter.setGravity(android.view.Gravity.CENTER);
        topCenter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        android.widget.FrameLayout.LayoutParams centerParams = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(44 * dp),
                android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        centerParams.topMargin = Math.round(7 * dp);
        ((ViewGroup) mRoot).addView(topCenter, centerParams);
        mMetroTopCenter = topCenter;

        GlassView output = mRoot.findViewById(R.id.streamcloud_music_player_info);
        ((ViewGroup) output.getParent()).removeView(output);
        output.setGlassShown(false);
        output.setBackground(rounded(0x2EFFFFFF, 999 * dp));
        topCenter.addView(output, new LinearLayout.LayoutParams(Math.round(52 * dp), Math.round(40 * dp)));

        ImageView focus = mRoot.findViewById(R.id.streamcloud_music_player_focus);
        ((ViewGroup) focus.getParent()).removeView(focus);
        focus.setBackground(ripple(rounded(0x2EFFFFFF, 999 * dp)));
        focus.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFF6E6C8));
        LinearLayout.LayoutParams focusParams = new LinearLayout.LayoutParams(Math.round(42 * dp), Math.round(40 * dp));
        focusParams.setMarginStart(Math.round(4 * dp));
        topCenter.addView(focus, focusParams);

        // Cast is in the same top row as the reference and keeps its normal Cast action.
        ImageView cast = mRoot.findViewById(R.id.streamcloud_music_player_cast);
        GlassView castGlass = (GlassView) cast.getParent();
        ViewGroup castCell = (ViewGroup) castGlass.getParent();
        ViewGroup castRow = (ViewGroup) castCell.getParent();
        castRow.removeView(castCell);
        castCell.removeView(castGlass);
        castGlass.setGlassShown(false);
        castGlass.setBackground(ripple(rounded(0x2EFFFFFF, 999 * dp)));
        sizeView(castGlass, Math.round(44 * dp));
        android.widget.FrameLayout.LayoutParams castParams = new android.widget.FrameLayout.LayoutParams(
                Math.round(44 * dp), Math.round(44 * dp), android.view.Gravity.TOP | android.view.Gravity.END);
        castParams.setMarginEnd(Math.round(16 * dp));
        castParams.topMargin = Math.round(7 * dp);
        FrameLayout castSlot = new FrameLayout(context);
        castSlot.addView(castGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ((ViewGroup) mRoot).addView(castSlot, castParams);
        mMetroCast = castSlot;

        // Share and Like sit beside the song title; More remains available as a bottom action.
        ImageView more = mRoot.findViewById(R.id.streamcloud_music_player_more);
        GlassView moreGlass = (GlassView) more.getParent();
        ((ViewGroup) moreGlass.getParent()).removeView(moreGlass);
        LinearLayout buttons = (LinearLayout) mButtonRow;
        FrameLayout moreCell = new FrameLayout(context);
        buttons.addView(moreCell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        moreGlass.setGlassShown(false);
        moreGlass.setBackground(rounded(0x24FFFFFF, 12 * dp));
        sizeView(moreGlass, Math.round(44 * dp));
        more.setPadding(Math.round(12 * dp), Math.round(12 * dp), Math.round(12 * dp), Math.round(12 * dp));
        moreCell.addView(moreGlass, new FrameLayout.LayoutParams(Math.round(44 * dp), Math.round(44 * dp),
                android.view.Gravity.CENTER));

        GlassView shareGlass = new GlassView(context);
        shareGlass.setGlassShown(false);
        shareGlass.setBackground(ripple(rounded(0x2EFFFFFF, 999 * dp)));
        ImageView share = new ImageView(context);
        share.setImageResource(R.drawable.ic_meetune_share);
        share.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFF6E6C8));
        share.setContentDescription(context.getString(R.string.streamcloud_music_share));
        int sharePad = Math.round(13 * dp);
        share.setPadding(sharePad, sharePad, sharePad, sharePad);
        shareGlass.addView(share, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(Math.round(44 * dp), Math.round(44 * dp));
        shareParams.setMarginStart(Math.round(5 * dp));
        ((LinearLayout) mTitleRow).addView(shareGlass, 1, shareParams);
        bounce(share, this::share);

        GlassView likeGlass = (GlassView) mLike.getParent();
        likeGlass.setGlassShown(false);
        likeGlass.setBackground(ripple(rounded(0x2EFFFFFF, 999 * dp)));
        sizeView(likeGlass, Math.round(44 * dp));
        int likePad = Math.round(12 * dp);
        mLike.setPadding(likePad, likePad, likePad, likePad);
        mLike.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFF6E6C8));
        ((ViewGroup.MarginLayoutParams) likeGlass.getLayoutParams()).setMarginStart(Math.round(5 * dp));

        // Keep every configured bottom action, including comments when a song has them.
        for (int i = 0; i < buttons.getChildCount(); i++) {
            View cell = buttons.getChildAt(i);
            if (!(cell instanceof ViewGroup) || ((ViewGroup) cell).getChildCount() == 0) continue;
            View inner = ((ViewGroup) cell).getChildAt(0);
            if (!(inner instanceof GlassView)) continue;
            GlassView glass = (GlassView) inner;
            glass.setGlassShown(false);
            glass.setBackground(ripple(rounded(0x1FFFFFFF, 12 * dp)));
            sizeView(glass, Math.round(42 * dp));
            View icon = glass.getChildAt(0);
            if (icon instanceof ImageView) ((ImageView) icon).setImageTintList(
                    android.content.res.ColorStateList.valueOf(0xFFF6E6C8));
        }

        mArtRest = 12 * dp;
        mArt.invalidateOutline();
        mTitle.setTextSize(25);
        mTitle.setTypeface(mTitle.getTypeface(), android.graphics.Typeface.BOLD);
        mTitle.setFadingEdgeLength(Math.round(30 * dp));
        mArtist.setTextSize(17);
        mArtist.setTextColor(0xD9F6E6C8);
        ((ViewGroup.MarginLayoutParams) mSeek.getLayoutParams()).topMargin = Math.round(16 * dp);
        ((GlowSeek) mSeek).setBar(GlowSeek.CAPSULE);
        ((GlowSeek) mSeek).setWavy(false);
        int thumb = Math.round(GlowSeek.THUMB_DP * dp);
        mSeek.setPadding(thumb, 0, thumb, 0);

        GlowIcon previous = mRoot.findViewById(R.id.streamcloud_music_player_previous);
        GlowIcon next = mRoot.findViewById(R.id.streamcloud_music_player_next);
        previous.setPlain(true);
        next.setPlain(true);
        previous.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFF6E6C8));
        next.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFF6E6C8));
        previous.setBackground(ripple(rounded(0x30000000, 999 * dp)));
        next.setBackground(ripple(rounded(0x30000000, 999 * dp)));
        sizeView(previous, Math.round(68 * dp));
        sizeView(next, Math.round(68 * dp));

        ((GlowIcon) mPlay).setPlain(true);
        mMetroPlayFill = rounded(0xFFFFD08A, 999 * dp);
        mPlay.setBackground(ripple(mMetroPlayFill));
        mPlay.setImageTintList(android.content.res.ColorStateList.valueOf(0xFF493319));
        View playCell = (View) mPlay.getParent();
        View previousCell = (View) previous.getParent();
        View nextCell = (View) next.getParent();
        ((LinearLayout.LayoutParams) previousCell.getLayoutParams()).weight = 0.9f;
        ((LinearLayout.LayoutParams) playCell.getLayoutParams()).weight = 2.2f;
        ((LinearLayout.LayoutParams) nextCell.getLayoutParams()).weight = 0.9f;
        android.widget.FrameLayout.LayoutParams playParams = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(70 * dp), android.view.Gravity.CENTER);
        playParams.setMargins(Math.round(4 * dp), 0, Math.round(4 * dp), 0);
        mPlay.setLayoutParams(playParams);
        mPlay.setPadding(Math.round(24 * dp), Math.round(18 * dp), Math.round(24 * dp), Math.round(18 * dp));
        tintMetro(mAccent);
    }

    /** Keep Metro's album-colour backdrop and play pill synchronized with the current cover. */
    private void tintMetro(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        if (hsv[1] < 0.08f) Color.colorToHSV(0xFFC8AC78, hsv);
        hsv[1] = Math.max(0.2f, Math.min(0.68f, hsv[1] * 0.78f));
        hsv[2] = Math.max(0.38f, Math.min(0.82f, hsv[2] * 0.92f));
        int top = Color.HSVToColor(hsv);
        int mid = Color.rgb(Math.round(Color.red(top) * 0.38f),
                Math.round(Color.green(top) * 0.38f), Math.round(Color.blue(top) * 0.38f));
        if (mMetroGradient != null) mMetroGradient.setColors(new int[] {top, mid, 0xFF100D08});

        hsv[1] *= 0.46f;
        hsv[2] = Math.max(hsv[2], 0.86f);
        int soft = Color.HSVToColor(hsv);
        hsv[2] = 0.24f;
        int deep = Color.HSVToColor(hsv);
        if (mMetroPlayFill != null) mMetroPlayFill.setColor(soft);
        mPlay.setImageTintList(android.content.res.ColorStateList.valueOf(deep));
        ((GlowSeek) mSeek).setWaveColor(soft);
    }

    /** Every glass under {@code view} without its glass: the icon or words alone. */
    private static void plainGlass(View view) {
        if (view instanceof GlassView) ((GlassView) view).setGlassShown(false);
        if (!(view instanceof ViewGroup)) return;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) plainGlass(((ViewGroup) view).getChildAt(i));
    }

    /** Minimal's Legacy theme: four soft blobs in the cover's colours, drifting slowly while the song plays. */
    private static final class Blobs extends View {
        private static final float[][] REST = {{0.2f, 0.2f}, {0.85f, 0.3f}, {0.25f, 0.75f}, {0.8f, 0.85f}};
        private final int[] mColors = new int[4];
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Shader[] mShaders = new Shader[4];
        private final android.graphics.Matrix mAt = new android.graphics.Matrix();
        private boolean mMoving;
        private float mTime; // seconds drifted
        private long mLast;

        Blobs(Context context) {
            super(context);
        }

        /** Its corners' colours, livened up; a grey cover stays grey. */
        void setCover(android.graphics.drawable.Drawable art, int accent) {
            android.graphics.Bitmap tiny = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Rect bounds = art.copyBounds();
            art.setBounds(0, 0, 16, 16);
            art.draw(new Canvas(tiny));
            art.setBounds(bounds);
            float[] hsv = new float[3];
            for (int i = 0; i < 4; i++) {
                long red = 0, green = 0, blue = 0;
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                    int p = tiny.getPixel(x + (i % 2) * 8, y + (i / 2) * 8);
                    red += Color.red(p);
                    green += Color.green(p);
                    blue += Color.blue(p);
                }
                Color.RGBToHSV((int) (red / 64), (int) (green / 64), (int) (blue / 64), hsv);
                if (hsv[1] > 0.1f) hsv[1] = Math.min(1f, hsv[1] * 1.5f);
                hsv[2] = Math.max(0.35f, Math.min(0.75f, hsv[2] * 1.2f));
                mColors[i] = Color.HSVToColor(hsv);
            }
            tiny.recycle();
            if (accent != 0xFFF2F2F2) mColors[1] = accent;
            for (int i = 0; i < 4; i++) {
                mShaders[i] = new android.graphics.RadialGradient(0, 0, 1f, mColors[i], mColors[i] & 0x00FFFFFF, Shader.TileMode.CLAMP);
            }
            invalidate();
        }

        void setMoving(boolean moving) {
            if (moving == mMoving) return;
            mMoving = moving;
            mLast = 0;
            invalidate();
        }

        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            super.onWindowFocusChanged(hasFocus);
            invalidate(); // a menu closed: they drift on
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mShaders[0] == null) return;
            if (mMoving && hasWindowFocus()) {
                long now = android.os.SystemClock.uptimeMillis();
                if (mLast != 0) mTime += Math.min(100, now - mLast) / 1000f;
                mLast = now;
                postInvalidateDelayed(33); // slow colours: 30 frames a second are plenty
            } else {
                mLast = 0;
            }
            int w = getWidth(), h = getHeight();
            canvas.drawColor(0xFF101014);
            float r = Math.max(w, h) * 0.55f;
            for (int i = 0; i < 4; i++) {
                float x = w * (REST[i][0] + 0.22f * (float) Math.sin(mTime * (0.17f + 0.04f * i) + i * 1.7f));
                float y = h * (REST[i][1] + 0.14f * (float) Math.cos(mTime * (0.13f + 0.03f * i) + i * 2.3f));
                mAt.setScale(r, r);
                mAt.postTranslate(x, y);
                mShaders[i].setLocalMatrix(mAt);
                mPaint.setShader(mShaders[i]);
                canvas.drawRect(0, 0, w, h, mPaint);
            }
        }
    }

    /**
     * MEETUNE(player style): Glacier. The same views, restyled once, so every page and gesture works
     * as in MeeTune's: a round Minimize where the handle was, the sung line over a big bold name, the
     * heart on glass, a wavy bar, round back and next around a wide glass play pill, and the bottom
     * buttons as one dark segmented bar. tintGlacier colours it from each cover.
     */
    private void applyGlacier() {
        Context context = mRoot.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        // Minimize: the handle itself, round (its click, its place under the status bar, its fade).
        View handle = mRoot.findViewById(R.id.streamcloud_music_player_handle);
        android.widget.FrameLayout.LayoutParams hp = (android.widget.FrameLayout.LayoutParams) handle.getLayoutParams();
        hp.width = Math.round(44 * dp);
        hp.height = hp.width;
        hp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        hp.setMarginStart(Math.round(16 * dp));
        hp.topMargin = Math.round(6 * dp);
        handle.setLayoutParams(hp);
        android.graphics.drawable.Drawable chevron = context.getDrawable(R.drawable.ic_chips_expand);
        handle.setBackground(ripple(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                fill(0x33FFFFFF, 0x2EFFFFFF, 22 * dp, dp), new android.graphics.drawable.InsetDrawable(chevron, Math.round(10 * dp))})));
        handle.setContentDescription(context.getString(R.string.streamcloud_music_minimize));
        // The sung line over the name, centred.
        ViewGroup column = (ViewGroup) mControlsColumn;
        column.removeView(mLineRow);
        column.addView(mLineRow, column.indexOfChild(mTitleRow));
        LinearLayout.LayoutParams line = (LinearLayout.LayoutParams) mLineRow.getLayoutParams();
        line.topMargin = 0;
        line.bottomMargin = Math.round(12 * dp);
        mLineRow.setLayoutParams(line);
        mLine.setGravity(android.view.Gravity.CENTER);
        // The name big and bold, the artist bold and fainter under it.
        mTitle.setTextSize(30);
        mTitle.setTypeface(mTitle.getTypeface(), android.graphics.Typeface.BOLD);
        // Its marquee's fade grown with it: MeeTune's 20dp, made for 22sp, sliced the big letters at the edges.
        mTitle.setFadingEdgeLength(Math.round(36 * dp));
        mArtist.setTextSize(19);
        mArtist.setTypeface(mArtist.getTypeface(), android.graphics.Typeface.BOLD);
        mArtist.setTextColor(0x99FFFFFF);
        // The heart in a white circle (Glastic: a glass one), last on the name's row.
        GlassView likeGlass = (GlassView) mLike.getParent();
        likeGlass.setGlassShown(false);
        sizeView(likeGlass, Math.round(50 * dp));
        int likePad = Math.round(13 * dp);
        mLike.setPadding(likePad, likePad, likePad, likePad);
        mLike.setBackground(ripple(fill(0xFFFFFFFF, 0x38FFFFFF, 25 * dp, dp)));
        mLike.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFE8336B));
        // More: top right, Minimize's mirror (its size, its circle, its margins). It follows the
        // handle's lift under the status bar, its fade; the other pages have their own, by the song's name.
        ImageView more = mRoot.findViewById(R.id.streamcloud_music_player_more);
        GlassView moreGlass = (GlassView) more.getParent();
        moreGlass.setGlassShown(false);
        ((ViewGroup) moreGlass.getParent()).removeView(moreGlass);
        android.widget.FrameLayout.LayoutParams mp = new android.widget.FrameLayout.LayoutParams(hp.width, hp.height,
                android.view.Gravity.TOP | android.view.Gravity.END);
        mp.setMarginEnd(hp.getMarginStart());
        mp.topMargin = hp.topMargin;
        ((ViewGroup) handle.getParent()).addView(moreGlass, mp);
        int morePad = Math.round(10 * dp);
        more.setPadding(morePad, morePad, morePad, morePad);
        more.setBackground(ripple(fill(0x33FFFFFF, 0x2EFFFFFF, 22 * dp, dp)));
        more.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        mRoot.getViewTreeObserver().addOnPreDrawListener(() -> {
            moreGlass.setTranslationY(handle.getTranslationY());
            moreGlass.setAlpha(handle.getAlpha());
            moreGlass.setVisibility(mMode == NORMAL ? handle.getVisibility() : View.GONE);
            return true;
        });
        // Best part: a pill like the other buttons here.
        GlassView bestPart = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
        bestPart.setGlassShown(false);
        bestPart.getChildAt(0).setBackground(ripple(fill(0x33FFFFFF, 0x2EFFFFFF, 999 * dp, dp)));
        if (mCard) { // between the two round buttons: over the name it lay on the centred cover's foot
            ((ViewGroup) bestPart.getParent()).removeView(bestPart);
            android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
            bp.topMargin = Math.round(14 * dp); // 28dp tall, level with the 44dp buttons at 6dp
            ((ViewGroup) handle.getParent()).addView(bestPart, bp);
        }
        // The lyrics hint and the song's pill (format, device) look the same. Their glass's own
        // background, not their content's: the song's pill blurs its content when it changes.
        for (int id : new int[] {R.id.streamcloud_music_player_plain_hint, R.id.streamcloud_music_player_info}) {
            GlassView pill = mRoot.findViewById(id);
            pill.setGlassShown(false);
            pill.setBackground(fill(0x33FFFFFF, 0x2EFFFFFF, 999 * dp, dp));
        }
        // The bar: a wave up to a round thumb; padded by the thumb so a drag lands where it is drawn.
        int thumb = Math.round(GlowSeek.THUMB_DP * dp);
        mSeek.setPadding(thumb, 0, thumb, 0);
        ((GlowSeek) mSeek).setWavy(true);
        // Back and next round, play a wide pill in the cover's colour (plain drawables:
        // bounce leaves back and next to their arrows' slide and play to its press).
        for (int id : new int[] {R.id.streamcloud_music_player_previous, R.id.streamcloud_music_player_next}) {
            GlowIcon side = mRoot.findViewById(id);
            side.setPlain(true);
            side.setBackground(fill(0x33FFFFFF, 0x2EFFFFFF, 999 * dp, dp));
            int pad = Math.round(18 * dp);
            side.setPadding(pad, pad, pad, pad);
        }
        ((GlowIcon) mPlay).setPlain(true);
        mPlay.setBackground(fill(0xFFF2F2F2, 0x73F2F2F2, 28 * dp, dp));
        ((LinearLayout.LayoutParams) ((View) mPlay.getParent()).getLayoutParams()).weight = 1.5f; // room for the pill
        int pad = Math.round(22 * dp);
        mPlay.setPadding(pad, pad, pad, pad);
        // The focus arrow a little lower, clear of the pill.
        ((ViewGroup.MarginLayoutParams) mRoot.findViewById(R.id.streamcloud_music_player_focus).getLayoutParams()).topMargin =
                Math.round(14 * dp);
        // The bottom buttons: one dark bar of rounded segments (Glastic: one glass bar, its buttons bare
        // on it), Lyrics lit in the cover's colour while open.
        mButtonRow.setBackground(fill(0x59000000, 0x1FFFFFFF, 32 * dp, dp));
        int barPad = Math.round(6 * dp);
        mButtonRow.setPadding(barPad, barPad, barPad, barPad);
        for (int i = 0; i < ((ViewGroup) mButtonRow).getChildCount(); i++) {
            GlassView glass = (GlassView) ((ViewGroup) ((ViewGroup) mButtonRow).getChildAt(i)).getChildAt(0);
            glass.setGlassShown(false);
            glass.getChildAt(0).setBackground(mGlastic ? new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, rounded(0xFFFFFFFF, 26 * dp))
                    : ripple(rounded(0x1AFFFFFF, 26 * dp)));
        }
        mLyricsButtonBg = mLyricsButton.getBackground();
        mLyricsOn = rounded(0x66FFFFFF, 26 * dp);
        sizeGlacier(false);
        tintGlacier(0xFFF2F2F2); // until the cover's colour is known
    }

    /** Glacier's transport and bottom bar at their size, smaller sideways (applyLand sizes MeeTune's). */
    private void sizeGlacier(boolean land) {
        float dp = mRoot.getResources().getDisplayMetrics().density;
        int side = Math.round((land ? 52 : 64) * dp);
        sizeView(mRoot.findViewById(R.id.streamcloud_music_player_previous), side);
        sizeView(mRoot.findViewById(R.id.streamcloud_music_player_next), side);
        ViewGroup.LayoutParams play = mPlay.getLayoutParams();
        play.width = Math.round((land ? 100 : 128) * dp);
        play.height = Math.round((land ? 60 : 80) * dp);
        mPlay.setLayoutParams(play);
        int cell = Math.round((land ? 44 : 52) * dp), gap = Math.round(3 * dp);
        for (int i = 0; i < ((ViewGroup) mButtonRow).getChildCount(); i++) {
            View glass = ((ViewGroup) ((ViewGroup) mButtonRow).getChildAt(i)).getChildAt(0);
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) glass.getLayoutParams();
            params.width = ViewGroup.LayoutParams.MATCH_PARENT;
            params.height = cell;
            params.leftMargin = gap;
            params.rightMargin = gap;
            glass.setLayoutParams(params);
        }
    }

    /** The cover's colour, softened: play's pill and the wave in it, back and next faintly, play's icon deep (Glastic: white). */
    private void tintGlacier(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        hsv[1] *= 0.45f;
        hsv[2] = Math.max(hsv[2], 0.9f);
        int soft = Color.HSVToColor(hsv);
        hsv[1] = Math.min(1f, hsv[1] * 2f);
        hsv[2] = 0.2f;
        int deep = Color.HSVToColor(hsv);
        refill(mPlay.getBackground(), mGlastic ? (soft & 0x00FFFFFF) | 0x73000000 : soft);
        mPlay.setImageTintList(android.content.res.ColorStateList.valueOf(mGlastic ? 0xFFFFFFFF : deep));
        ((GlowSeek) mSeek).setWaveColor(soft);
        for (int id : new int[] {R.id.streamcloud_music_player_previous, R.id.streamcloud_music_player_next}) {
            refill(mRoot.findViewById(id).getBackground(), (soft & 0x00FFFFFF) | 0x33000000);
        }
        if (mLyricsOn != null) mLyricsOn.setColor((soft & 0x00FFFFFF) | 0x66000000);
    }

    private static android.graphics.drawable.GradientDrawable rounded(int color, float radius) {
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        return shape;
    }

    /**
     * Glacier's glass in place of Material's flat tonal fill: see-through, lighter at the top where
     * the light falls, with the frosted controls' specular rim. No live blur (that costs frames).
     */
    private static android.graphics.drawable.LayerDrawable glass(int fill, float radius, float dp) {
        android.graphics.drawable.GradientDrawable body = rounded(fill, radius);
        body.setColors(sheen(fill));
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                body, GlassView.rim(radius, dp)});
    }

    /** Glacier's solid {@code solid}, or Glastic's {@link #glass} of {@code glassy}. */
    private android.graphics.drawable.Drawable fill(int solid, int glassy, float radius, float dp) {
        return mGlastic ? glass(glassy, radius, dp) : rounded(solid, radius);
    }

    /** A {@link #fill} recoloured. */
    private static void refill(android.graphics.drawable.Drawable fill, int color) {
        if (fill instanceof android.graphics.drawable.LayerDrawable) {
            ((android.graphics.drawable.GradientDrawable) ((android.graphics.drawable.LayerDrawable) fill).getDrawable(0))
                    .setColors(sheen(color));
        } else {
            ((android.graphics.drawable.GradientDrawable) fill).setColor(color);
        }
    }

    /** {@code fill} brighter at the top, fainter at the bottom (top to bottom). */
    private static int[] sheen(int fill) {
        int a = fill >>> 24, rgb = fill & 0x00FFFFFF;
        return new int[] {Math.min(255, a * 3 / 2) << 24 | rgb, (a * 2 / 3) << 24 | rgb};
    }

    private static android.graphics.drawable.RippleDrawable ripple(android.graphics.drawable.Drawable content) {
        // Its own mask, the content's rounded shape: unmasked, a ripple draws its content into a software
        // bitmap for the shape, and Glastic's rim (a RuntimeShader from Android 13) throws there.
        android.graphics.drawable.Drawable shape = content;
        while (shape instanceof android.graphics.drawable.LayerDrawable) {
            shape = ((android.graphics.drawable.LayerDrawable) shape).getDrawable(0);
        }
        android.graphics.drawable.Drawable mask = shape instanceof android.graphics.drawable.GradientDrawable
                ? rounded(0xFFFFFFFF, ((android.graphics.drawable.GradientDrawable) shape).getCornerRadius()) : null;
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), content, mask);
    }

    // ----------------------------------------------------------------------------- minimize

    private boolean mFlying;
    private final android.graphics.Rect mArtFrom = new android.graphics.Rect();
    private final android.graphics.Rect mTextFrom = new android.graphics.Rect();
    private float mArtCorner;
    private final android.graphics.Rect mTextClip = new android.graphics.Rect();

    /**
     * The minimize drag (or Back) at fraction {@code f}. Into MeeTune's pill, the cover and the
     * song's name shrink and fly onto the pill's own (MeeTune#pillArt says where it docks) while the
     * rest of the page fades off; the pill then shows in that very place. Anywhere else (the lyrics
     * up, no pill to land on) the page slides down after the finger.
     */
    void follow(float f) {
        if (f <= 0f) mFrom = null; // opened: the next minimize goes to the pill again
        android.graphics.Rect to = mFrom != null ? mFrom : StreamCloudMusic.pillArt();
        boolean fly = f > 0f && mMode == NORMAL && to != null && mArt.getWidth() != 0;
        StreamCloudMusic.flyToPill(f, mVideo, mControls.playing(), fly && mFrom == null);
        if (!fly) {
            land();
            slide(f);
            return;
        }
        View text = (View) mTitle.getParent();
        if (!mFlying) {
            mFlying = true;
            // The name flies out of its column (landscape: the right half), which cut it off at the middle.
            ((ViewGroup) mRoot).setClipChildren(false);
            slide(0f);
            screenRect(mArt, mArtFrom);
            screenRect(text, mTextFrom);
            mTitle.setSelected(false); // the marquee back at the start, as the pill shows it
        }
        float density = mRoot.getResources().getDisplayMetrics().density;
        float clamped = Math.min(1f, f);
        // the cover onto the pill's
        float scale = 1f + ((float) to.width() / mArtFrom.width() - 1f) * f;
        mArt.setPivotX(0f);
        mArt.setPivotY(0f);
        mArt.setScaleX(scale);
        mArt.setScaleY(scale);
        mArt.setTranslationX((to.left - mArtFrom.left) * f);
        mArt.setTranslationY((to.top - mArtFrom.top) * f);
        // Card corners at once (a quarter of the way), easing to the pill's 8dp as it lands.
        float corner = clamped < 0.25f ? 20 * clamped / 0.25f : 20 - 12 * (clamped - 0.25f) / 0.75f;
        mArtCorner = corner * density / scale;
        if (disc()) mArtCorner = mArt.getHeight() / 2f * (1f - clamped) + 8 * density / scale * clamped;
        ((FadeImage) mArt).straighten(clamped); // a record turns upright on its way
        mArt.invalidateOutline();
        ((FadeImage) mArt).setFade(mLand || mCard ? 0f : 1f - clamped); // its melting foot firms up into a tile
        if (mFrom != null) { // out of a card: the cover grows from it, the name fades in with the page
            mArt.setAlpha(1f);
            text.setAlpha(Math.max(0f, 1f - 2.5f * f));
            fadeAllBut(f, density);
            return;
        }
        float handoff = StreamCloudMusic.handoff(clamped);
        mArt.setAlpha(1f - handoff);
        text.setAlpha(1f - handoff);
        // the name beside it, at the pill's text size
        android.graphics.Rect box = StreamCloudMusic.pillText();
        float small = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14,
                mRoot.getResources().getDisplayMetrics()) / mTitle.getTextSize(); // the pill's 14sp, whatever the style's title
        float textScale = 1f + (small - 1f) * f;
        float textY = box.centerY() - mTextFrom.height() * small / 2f;
        text.setPivotX(0f);
        text.setPivotY(0f);
        text.setScaleX(textScale);
        text.setScaleY(textScale);
        text.setTranslationX((box.left - mTextFrom.left) * f);
        text.setTranslationY((textY - mTextFrom.top) * f);
        // cut at the pill's text box: no running on over its play and next
        float wide = mTextFrom.width() + (box.width() / small - mTextFrom.width()) * clamped;
        mTextClip.set(0, 0, Math.max(0, Math.round(wide)), mTextFrom.height());
        text.setClipBounds(mTextClip);
        // everything else goes
        fadeAllBut(f, density);
    }

    private void fadeAllBut(float f, float density) {
        float gone = Math.max(0f, 1f - 2.5f * f);
        View text = (View) mTitle.getParent();
        ViewGroup column = (ViewGroup) mControlsColumn;
        for (int i = 0; i < column.getChildCount(); i++) {
            View child = column.getChildAt(i);
            if (child == mTitleRow) continue;
            child.setAlpha(gone);
            child.setTranslationY(48 * density * f);
        }
        for (int i = 0; i < ((ViewGroup) mTitleRow).getChildCount(); i++) {
            View child = ((ViewGroup) mTitleRow).getChildAt(i);
            if (child == text) continue;
            child.setAlpha(gone); // like and the menu slide off to the right as they fade
            child.setTranslationX(72 * density * (1f - gone));
        }
        mRoot.findViewById(R.id.streamcloud_music_player_handle).setAlpha(gone);
        View bestPart = mRoot.findViewById(R.id.streamcloud_music_player_best_part);
        if (mCard && mGlacier) bestPart.setAlpha(gone);
        ground(Math.max(0f, 1f - 1.5f * f));
    }

    /** The page's backdrop (its colour and the blurred cover) at {@code ground}, 1 resting. */
    private void ground(float ground) {
        mRoot.getBackground().mutate().setAlpha(Math.round(255 * ground));
        ViewGroup source = mRoot.findViewById(R.id.streamcloud_music_player_source);
        for (int i = 0; i < source.getChildCount(); i++) {
            View child = source.getChildAt(i);
            if (child != mArt && child != mCanvas) child.setAlpha(base(child) * ground); // the canvas follows the art (followArt)
        }
    }

    /** A view's resting alpha (the blurred art is fainter where Android can't blur it). */
    private float base(View view) {
        if (view.getId() == R.id.streamcloud_music_player_scrim) return mDim;
        return 1f;
    }

    /** Everything back where it rests. */
    private void land() {
        if (!mFlying) return;
        mFlying = false;
        ((ViewGroup) mRoot).setClipChildren(true);
        mArt.setScaleX(1f);
        mArt.setScaleY(1f);
        mArt.setTranslationX(0f);
        mArt.setTranslationY(0f);
        mArtCorner = 0f;
        mArt.invalidateOutline();
        ((FadeImage) mArt).setFade(mLand || mCard ? 0f : 1f);
        ((FadeImage) mArt).straighten(0f);
        mArt.setAlpha(1f);
        View text = (View) mTitle.getParent();
        text.setAlpha(1f);
        text.setScaleX(1f);
        text.setScaleY(1f);
        text.setTranslationX(0f);
        text.setTranslationY(0f);
        text.setClipBounds(null);
        mTitle.setSelected(true);
        fadeAllBut(0f, 0f);
    }

    /** Where a view rests on screen, whatever its own scale and translation are just now. */
    private static void screenRect(View view, android.graphics.Rect out) {
        int[] at = new int[2];
        ((View) view.getParent()).getLocationOnScreen(at);
        int x = at[0] + view.getLeft();
        int y = at[1] + view.getTop();
        out.set(x, y, x + view.getWidth(), y + view.getHeight());
    }

    /** MEETUBE(issue #391): what the song's comments slide up over. */
    ViewGroup root() {
        return (ViewGroup) mRoot;
    }

    boolean isShown() {
        return mRoot.getVisibility() == View.VISIBLE;
    }

    @Nullable
    private TextView mSeekLabel;
    private int mSeekSign;
    private long mSeekTotalS;
    private final Runnable mHideSeekLabel = () -> {
        mSeekSign = 0;
        if (mSeekLabel != null) mSeekLabel.animate().alpha(0f).setDuration(200).start();
    };

    private void playPrevious() {
        ((GlowIcon) mRoot.findViewById(R.id.streamcloud_music_player_previous)).dash(-1);
        mDir = -1; // the songs move back (Previous only restarting the song: forward again soon)
        mRoot.postDelayed(() -> mDir = 1, 3000);
        mControls.previous();
    }

    private void playNext() {
        ((GlowIcon) mRoot.findViewById(R.id.streamcloud_music_player_next)).dash(1);
        mControls.next();
    }

    /**
     * (rawX, rawY) on the cover, on the main page (not lyrics or the queue). Where the cover rests,
     * not where a song change's swing has it: the swing moves it aside for most of a second, and a
     * quick second swipe used to land beside it and do nothing.
     */
    private boolean onCover(float rawX, float rawY) {
        if (mMode != NORMAL || mArt.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2];
        ((View) mArt.getParent()).getLocationOnScreen(at);
        float left = at[0] + mArt.getLeft();
        float top = at[1] + mArt.getTop();
        return rawX >= left && rawX <= left + mArt.getWidth() && rawY >= top && rawY <= top + mArt.getHeight();
    }

    /** Where a touch that began on the cover went down (raw px), or null. */
    @Nullable private float[] mSwipeDown;
    @Nullable private android.view.VelocityTracker mSwipeVelocity;
    /** The cover is following the finger (a sideways drag that began on it at rest). */
    private boolean mCoverDragging;

    /**
     * MEETUBE(issue #413): a swipe across the cover changes the song. Sideways drags reach the page:
     * the music look's container only takes down. Judged on the release, not only a fling's: a slow
     * drag let go also counts, and the direction is the whole drag's, not the last few ms, where a
     * thumb's arc turns downward and a fling's speed rule threw the swipe away.
     */
    private void swipeCover(android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                mSwipeDown = onCover(event.getRawX(), event.getRawY())
                        ? new float[] {event.getRawX(), event.getRawY()} : null;
                if (mSwipeVelocity != null) mSwipeVelocity.clear();
                else mSwipeVelocity = android.view.VelocityTracker.obtain();
                mSwipeVelocity.addMovement(event);
                break;
            case android.view.MotionEvent.ACTION_MOVE:
                if (mSwipeDown == null || mSwipeVelocity == null) break;
                mSwipeVelocity.addMovement(event);
                float dx = event.getRawX() - mSwipeDown[0];
                if (!mCoverDragging && Math.abs(dx) > android.view.ViewConfiguration.get(mRoot.getContext()).getScaledTouchSlop()
                        && Math.abs(dx) > Math.abs(event.getRawY() - mSwipeDown[1]) * 1.5f
                        && !mArtLeaving && SWINGS.get(mArt) == null) {
                    mCoverDragging = true; // not while a song change swings it: that swing owns it
                }
                // The cover rides the finger the way a song change swings it: turning, shrinking and
                // fading as it goes, so letting go just carries on the same motion.
                if (mCoverDragging) place(mArt, Math.max(-1f, Math.min(1f, dx / artDist())), artDist(), 24f);
                break;
            case android.view.MotionEvent.ACTION_POINTER_DOWN:
            case android.view.MotionEvent.ACTION_CANCEL:
                mSwipeDown = null; // a pinch, or the container took the drag down to minimize
                settleCover(0);
                break;
            case android.view.MotionEvent.ACTION_UP:
                float[] down = mSwipeDown;
                mSwipeDown = null;
                if (down == null || mSwipeVelocity == null) break;
                mSwipeVelocity.addMovement(event);
                mSwipeVelocity.computeCurrentVelocity(1000);
                int swipe = coverSwipe(event.getRawX() - down[0], event.getRawY() - down[1],
                        mSwipeVelocity.getXVelocity(), mArt.getWidth(), mRoot.getResources().getDisplayMetrics().density);
                settleCover(swipe);
                if (swipe == 0) break;
                Haptics.nav(mRoot, 22, 255); // a firm buzz the song changed (the platform click went unfelt)
                if (swipe < 0) playNext();
                else playPrevious();
                break;
        }
    }

    /**
     * A dragged cover let go: back to rest on its spring (no swipe), or on out to the side it was
     * pulled to; the song change then carries it from there. A song that never changes (no next
     * one) brings it back.
     */
    private void settleCover(int swipe) {
        if (!mCoverDragging) return;
        mCoverDragging = false;
        if (swipe == 0) {
            swing(mArt, 0f, 320, artDist(), 24f, null);
            return;
        }
        String id = mVideoId;
        swing(mArt, swipe, 200, artDist(), 24f, null);
        mRoot.postDelayed(() -> {
            if (java.util.Objects.equals(id, mVideoId) && !mArtLeaving && SWINGS.get(mArt) == null) {
                swing(mArt, 0f, 440, artDist(), 24f, null);
            }
        }, 1500);
    }

    /**
     * A cover swipe's verdict: -1 for the next song (leftward), 1 for the previous, 0 for none. A drag
     * of a fifth of the cover counts at any speed; a shorter one only as a quick flick its own way.
     * A drag flung back toward its start was changed mind.
     */
    static int coverSwipe(float dx, float dy, float vx, float width, float density) {
        float ax = Math.abs(dx);
        if (ax < Math.abs(dy) * 1.5f) return 0; // the same rule as the container's for a sideways drag
        boolean quick = Math.abs(vx) >= 600 * density;
        boolean along = Math.signum(vx) == Math.signum(dx);
        if (quick && !along) return 0;
        if (ax < width * 0.2f && !(quick && ax >= 32 * density)) return 0;
        return dx < 0 ? -1 : 1;
    }

    /** A double tap at (rawX, rawY): on the cover's left third back, right third forward. */
    private boolean seekFromCover(float rawX, float rawY) {
        if (mMode != NORMAL || mArt.getVisibility() != View.VISIBLE || mControls.live()) return false;
        int[] at = new int[2];
        mArt.getLocationOnScreen(at);
        float x = rawX - at[0];
        float y = rawY - at[1];
        int width = mArt.getWidth();
        if (y < 0 || y > mArt.getHeight() || width == 0) return false;
        int sign = x < width * 0.35f ? -1 : x > width * 0.65f ? 1 : 0;
        if (sign == 0) return false;
        long step = Math.max(1000, com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(mRoot.getContext()).getSeekIncrementMs());
        long duration = mControls.duration();
        long to = Math.max(0, mControls.position() + sign * step);
        if (duration > 0) to = Math.min(to, duration - 500);
        mControls.seek(to);
        Haptics.click(mRoot);
        mSeekTotalS = (sign == mSeekSign ? mSeekTotalS : 0) + step / 1000;
        mSeekSign = sign;
        showSeekLabel(sign, at, width);
        mRoot.postDelayed(this::update, 100);
        return true;
    }

    /** "10 seconds" on the tapped side of the cover, adding up while the taps go on. */
    private void showSeekLabel(int sign, int[] artAt, int artWidth) {
        if (mSeekLabel == null) {
            float dp = mRoot.getResources().getDisplayMetrics().density;
            mSeekLabel = new TextView(mRoot.getContext());
            mSeekLabel.setTextColor(0xFFFFFFFF);
            mSeekLabel.setTextSize(14);
            mSeekLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setColor(0x73000000);
            pill.setCornerRadius(100 * dp);
            mSeekLabel.setBackground(pill);
            mSeekLabel.setPadding(Math.round(14 * dp), Math.round(7 * dp), Math.round(14 * dp), Math.round(7 * dp));
            mSeekLabel.setAlpha(0f);
            ((ViewGroup) mRoot).addView(mSeekLabel, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        int n = (int) mSeekTotalS;
        mSeekLabel.setText((sign < 0 ? "« " : "") + mRoot.getResources().getQuantityString(R.plurals.seconds, n, String.valueOf(n))
                + (sign > 0 ? " »" : ""));
        mSeekLabel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] root = new int[2];
        mRoot.getLocationOnScreen(root);
        float centreX = artAt[0] - root[0] + artWidth * (sign < 0 ? 0.18f : 0.82f);
        float centreY = artAt[1] - root[1] + mArt.getHeight() * 0.5f;
        mSeekLabel.setTranslationX(centreX - mSeekLabel.getMeasuredWidth() / 2f);
        mSeekLabel.setTranslationY(centreY - mSeekLabel.getMeasuredHeight() / 2f);
        mSeekLabel.bringToFront();
        mSeekLabel.animate().cancel();
        mSeekLabel.setAlpha(1f);
        mRoot.removeCallbacks(mHideSeekLabel);
        mRoot.postDelayed(mHideSeekLabel, 700);
    }

    /** The queue scrolled down: a swipe down scrolls it back, it doesn't minimize the player. */
    /** A swipe from (rawX, rawY) is the page's own: a game's board plays swipes, a scrolled queue scrolls back. */
    boolean holdsSwipeDown(float rawX, float rawY) {
        if (mMode == GAMES) {
            if (mGamesPage == null || !mGamesPage.hasGame()) return false;
            View field = mGamesPage.findViewById(R.id.game_field);
            int[] at = new int[2];
            field.getLocationOnScreen(at);
            return rawX >= at[0] && rawX < at[0] + field.getWidth() && rawY >= at[1] && rawY < at[1] + field.getHeight();
        }
        return mMode == QUEUE && mQueueList.canScrollVertically(-1);
    }

    /** The tapped card's cover on screen: the opening page grows its own out of it (follow, 1 to 0). */
    void openFrom(android.graphics.Rect card, @Nullable android.graphics.Bitmap cover) {
        mFrom = new android.graphics.Rect(card);
        // The cover is seen from the first frame: no frost over the page (show) hiding it.
        mRoot.animate().cancel();
        com.newtube.mobile.ui.common.Motion.stopFrost(mRoot);
        mRoot.setAlpha(1f);
        // Nor a song change's sideways swing (bind): the new song's cover and name are just there.
        View names = (View) mTitle.getParent();
        for (View view : new View[] {mArt, names}) {
            android.animation.ValueAnimator swing = SWINGS.remove(view);
            if (swing != null) swing.cancel();
            place(view, 0f, 0f, 0f);
            SWUNG.remove(view);
        }
        mArtLeaving = false;
        mPendingArt = null;
        mDir = 1;
        if (mVideo != null) showNames(mVideo);
        // The card's own picture, until this song's cover loads (it is seldom in yet): it flies, and
        // the page takes its colours.
        if (cover != null && !cover.isRecycled()) {
            showArt(new android.graphics.drawable.BitmapDrawable(mRoot.getResources(),
                    cover.copy(android.graphics.Bitmap.Config.ARGB_8888, false)));
        }
    }

    private void showNames(Video video) {
        mTitle.setText(video.getTitle());
        mTitle.setSelected(true); // marquee
        mArtist.setText(video.getAuthor());
        ((TextView) mRoot.findViewById(R.id.streamcloud_music_player_head_title)).setText(video.getTitle());
        ((TextView) mRoot.findViewById(R.id.streamcloud_music_player_head_artist)).setText(video.getAuthor());
        if (mClassicTrackTitle != null) mClassicTrackTitle.setText(video.getTitle());
    }

    @Nullable private android.graphics.Rect mFrom;

    void show() {
        if (isShown()) return;
        mRoot.setTranslationY(0f);
        showExtras();
        mRoot.setVisibility(View.VISIBLE);
        com.newtube.mobile.ui.common.Motion.frostIn(mRoot); // out of blur, as MeeTube's pages come in
        mRoot.removeCallbacks(mTick);
        mRoot.post(mTick);
        if (mCanvasClip != null) startCanvas(mCanvasClip);
    }

    void hide() {
        if (mMode == GAMES) setMode(NORMAL);
        mRoot.removeCallbacks(mTick);
        mPulse.setRunning(false);
        sweep(false); // unseen: no animation; the tick starts it again when shown
        // Reset the hidden player's transforms so its lyrics layer cannot leak through a mini host.
        land();
        slide(0f);
        mRoot.animate().cancel();
        mRoot.setAlpha(1f);
        mRoot.setScaleX(1f);
        mRoot.setScaleY(1f);
        mRoot.setTranslationY(0f);
        mRoot.setClipToOutline(false);
        mRoot.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        ground(1f);
        // Unseen: the clip lets its video decoder go (phones have few; MeeTube's player may need one).
        if (!mVideoSong && mCanvasPlayer != null && mCanvas.getVisibility() == View.VISIBLE) {
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicClip clip = mCanvasClip;
            stopCanvas();
            mCanvasClip = clip; // back on screen: it plays again
        }
        mWasPlaying = null; // shown again: no title pop for the state it comes back in
        mRoot.setVisibility(View.GONE);
    }

    /** Back from the pill: the page that slid away comes back out of blur (any other resume: nothing). */
    void restore() {
        if (isShown()) { // back from Customize: its switches show at once
            showExtras();
            mLineRow.setVisibility(lineRowVisibility(mMode));
        }
        if (!isShown() || mRoot.getTranslationY() == 0f) return;
        slide(0f);
        com.newtube.mobile.ui.common.Motion.frostIn(mRoot);
    }

    private boolean mSliding;
    private float mSlideCorner;

    /**
     * Off the song's own page (lyrics, queue, games) there is no cover to fly: the page goes down
     * after the finger, shrinking a little and fading, so it melts into the pill, not a slab sliding off.
     */
    private void slide(float f) {
        if (f <= 0f) {
            if (!mSliding) return;
            mSliding = false;
            mRoot.setTranslationY(0f);
            mRoot.setScaleX(1f);
            mRoot.setScaleY(1f);
            mRoot.setAlpha(1f);
            ground(1f);
            mRoot.setClipToOutline(false);
            mRoot.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            return;
        }
        if (!mSliding) {
            mRoot.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mSlideCorner);
                }
            });
            mRoot.setClipToOutline(true);
        }
        mSliding = true;
        // A card's rounded top as it goes, full in the first quarter.
        mSlideCorner = 28 * mRoot.getResources().getDisplayMetrics().density * Math.min(1f, 4f * f);
        mRoot.invalidateOutline();
        ground(Math.max(0f, 1f - 3f * Math.min(1f, f))); // the backdrop first: no slab of it going down
        float g = Math.min(1f, f);
        mRoot.setPivotX(mRoot.getWidth() / 2f);
        mRoot.setPivotY(0f);
        mRoot.setTranslationY(f * mRoot.getHeight() * 0.6f);
        mRoot.setScaleX(1f - 0.08f * g);
        mRoot.setScaleY(1f - 0.08f * g);
        mRoot.setAlpha(Math.max(0f, 1f - 1.4f * g));
    }

    /** The heart is YouTube Music's like (MeeTube's video like never takes for a song). */
    private void like() {
        if (mVideo != null && mRoot.getContext() instanceof android.app.Activity) {
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.toggleLike((android.app.Activity) mRoot.getContext(), mVideo, this::update);
        }
    }

    private boolean liked() {
        return mVideo != null && com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.liked(mVideo.videoId);
    }

    private void update() {
        long duration = mControls.duration();
        long position = mControls.position();
        boolean live = mControls.live();
        mSeek.setEnabled(!live);
        if (live) { // its window grows 5 s at a time: a bar against it would keep jumping back
            mSeek.setProgress(1000);
            mElapsed.setText(R.string.mobile_player_live);
            mRemaining.setText("");
        } else if (!mSeeking) {
            mSeek.setProgress(duration > 0 ? (int) (position * 1000 / duration) : 0);
            showTimes(position, duration);
        }
        boolean playing = mControls.playing();
        mPlay.setImageResource(playing ? R.drawable.ic_streamcloud_music_pause : R.drawable.ic_streamcloud_music_play);
        if (mGlacier) ((GlowSeek) mSeek).setMoving(playing);
        ((GlowSeek) mSeek).setPicturePlaying(playing);
        ((FadeImage) mArt).setSpinning(playing && disc());
        if (mBlobs != null) mBlobs.setMoving(playing);
        if (mWasPlaying != null && mWasPlaying != playing) popTitle(playing);
        mWasPlaying = playing;
        if (mCanvasPlayer != null && mCanvasPlayer.getPlayWhenReady() != playing) {
            mCanvasPlayer.setPlayWhenReady(playing); // the moving cover rests while the song does
        }
        int star = liked() ? R.drawable.ic_streamcloud_music_heart_filled : R.drawable.ic_streamcloud_music_heart;
        mLike.setImageResource(star);
        mHeadLike.setImageResource(star);
        followLyrics(position);
        if (mAudio != null && !mVolume.isPressed()) { // the keys moved it, or the drag ended between steps
            int step = mAudio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (Math.round((float) mVolume.getProgress() / VOLUME_FINE) != step) mVolume.setProgress(step * VOLUME_FINE);
        }
        if ((mFormat.length() == 0 || mFormatPending) && !mFormatLeaving) {
            Format format = mControls.audioFormat();
            if (format != null && !(mFormatPending && format == mShownFormat)) { // the same object: still the old song's track
                mFormatPending = false;
                showFormat(format);
                blurPill(false); // from blurred (pending) or empty: either way it blurs in
            }
        }
        ((EqBars) mRoot.findViewById(R.id.streamcloud_music_player_eq)).setPlaying(playing);
        if (mMode == QUEUE) {
            if (!mQueueDragging) refreshQueue(); // the radio came in, a song moved on: the list follows
            if (mQueueBars != null) mQueueBars.setPlaying(playing);
        }
        if (!mNextArtFetched && position > 3000) { // the next song is known by now (queue or suggestions)
            mNextArtFetched = true;
            fetchNextArt();
        }
        if (position > 3000 && mControls.playing() && mVideo != null && mVideo.localUri == null) {
            androidx.media3.common.Format heard = mControls.audioFormat(); // Library's Cached songs lists it once whole
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicSongCache.remember(mRoot.getContext(), mVideoId, heard != null ? heard.id : null);
        }
        if (position > 8000 && mControls.playing()) { // the next song, whole, into the disk cache (once per song)
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController suggestions =
                    com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(mRoot.getContext())
                            .getController(com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController.class);
            Video next = suggestions != null ? suggestions.getNext() : null;
            androidx.media3.common.Format format = mControls.audioFormat();
            if (next != null && next.videoId != null && !next.videoId.equals(mVideoId)) {
                com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicSongCache.fetch(mRoot.getContext(), next.videoId, format != null ? format.id : null);
            }
        }
    }

    /**
     * The next song's cover is decoded now, at the cover's size, into Glide's memory cache: the switch
     * finds it at once, where a disk-only fetch still left the spot empty while it decoded.
     */
    private void fetchNextArt() {
        android.content.Context context = mRoot.getContext().getApplicationContext();
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController suggestions =
                com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(context).getController(
                        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController.class);
        Video next = suggestions != null ? suggestions.getNext() : null;
        if (next == null || next.videoId == null) return;
        String art = StreamCloudMusic.art(next);
        String id = next.videoId;
        int w = mArt.getWidth(), h = mArt.getHeight();
        if (w <= 0 || h <= 0) return;
        String hq = "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg";
        Glide.with(context).load(NO_MAXRES.contains(id) ? hq : art).listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
            @Override
            public boolean onLoadFailed(@Nullable com.bumptech.glide.load.engine.GlideException e, Object model,
                                        @androidx.annotation.NonNull com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, boolean first) {
                if (art.endsWith("/maxresdefault.jpg") && NO_MAXRES.add(id)) {
                    Glide.with(context).load(hq).preload(w, h); // the cover it will show instead
                }
                return false;
            }

            @Override
            public boolean onResourceReady(@androidx.annotation.NonNull android.graphics.drawable.Drawable d, @androidx.annotation.NonNull Object model,
                                           com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                                           @androidx.annotation.NonNull com.bumptech.glide.load.DataSource source, boolean first) {
                return false;
            }
        }).preload(w, h);
        // The fallback too: many songs have no maxresdefault, and a failed load isn't cached, so
        // without it every switch to such a song waited for the 404 and then for hqdefault.
        Glide.with(context).downloadOnly().load("https://i.ytimg.com/vi/" + next.videoId + "/hqdefault.jpg").preload();
        if (art.startsWith("https://i.ytimg.com/")) { // the quick small one the cover shows first
            Glide.with(context).downloadOnly().load("https://i.ytimg.com/vi/" + next.videoId + "/mqdefault.jpg").preload();
        }
    }

    private long mShowTotalUntil;
    private boolean mTotalShown;
    private boolean mTotalSwapping;

    private void showTimes(long position, long duration) {
        mElapsed.setText(time(Math.max(0, position)));
        boolean total = android.os.SystemClock.uptimeMillis() < mShowTotalUntil != mTotalRest; // a tap shows the other one
        String text = duration <= 0 ? "" : total ? time(duration) : "-" + time(Math.max(0, duration - position));
        if (total != mTotalShown) { // countdown <-> whole length: the old one rolls up and out, the new one in
            mTotalShown = total;
            mTotalSwapping = true;
            float rise = 8 * mRemaining.getResources().getDisplayMetrics().density;
            mRemaining.animate().cancel();
            mRemaining.animate().alpha(0f).translationY(-rise).setDuration(110)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        mTotalSwapping = false;
                        showTimes(mControls.position(), mControls.duration());
                        mRemaining.setTranslationY(rise);
                        mRemaining.animate().alpha(1f).translationY(0f).setDuration(200)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    }).start();
            return;
        }
        if (!mTotalSwapping) mRemaining.setText(text);
    }

    private static String time(long ms) {
        long seconds = ms / 1000;
        return seconds >= 3600
                ? String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** The art with its lower 45% fading to transparent (an alpha mask, not a dark overlay). */
    /** The moving cover's frame: its foot fades out like {@link FadeImage}'s, into the blur under the controls. */
    public static final class FadeFrame extends android.widget.FrameLayout {
        private final Paint mMask = new Paint();
        /** A card's canvas: no fades, its whole picture in the card's corners. */
        boolean plain;

        public FadeFrame(Context context, AttributeSet attrs) {
            super(context, attrs);
            mMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (h == 0) return;
            // Its top fades in too, the foot fades out as before (0.55h down: 0.35, 0.75 of the rest).
            mMask.setShader(new LinearGradient(0, 0, 0, h, new int[] {0, 0xFF000000, 0xFF000000, 0xB3000000, 0x40000000, 0},
                    new float[] {0f, 0.14f, 0.55f, 0.7075f, 0.8875f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void dispatchDraw(android.graphics.Canvas canvas) {
            if (plain) {
                super.dispatchDraw(canvas);
                return;
            }
            int save = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
            super.dispatchDraw(canvas);
            canvas.drawRect(0, 0, getWidth(), getHeight(), mMask);
            canvas.restoreToCount(save);
        }
    }

    /**
     * The lyrics run on under the controls, faded out at their top edge ({@link #setFoot}), so as the
     * controls slide down the lines below are already there and come into view.
     */
    public static final class LyricsScroll extends ScrollView {
        private final Paint mMask = new Paint();
        private int mFoot = -1; // y in this view where the lines end; -1: the whole view

        public LyricsScroll(Context context, AttributeSet attrs) {
            super(context, attrs);
            mMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        void setFoot(int foot) {
            if (foot >= getHeight()) foot = -1;
            if (foot == mFoot) return;
            mFoot = foot;
            if (foot >= 0) {
                float fade = 64 * getResources().getDisplayMetrics().density;
                mMask.setShader(new LinearGradient(0, foot - fade, 0, foot, 0xFF000000, 0, Shader.TileMode.CLAMP));
            }
            invalidate();
        }

        /** The height the lines show in. */
        int room() {
            return mFoot >= 0 ? mFoot : getHeight();
        }

        @Override
        public void draw(Canvas canvas) {
            if (mFoot < 0) {
                super.draw(canvas);
                return;
            }
            int y = getScrollY();
            int layer = canvas.saveLayer(0, y, getWidth(), y + getHeight(), null);
            super.draw(canvas);
            canvas.translate(0, y);
            canvas.drawRect(0, 0, getWidth(), getHeight(), mMask);
            canvas.restoreToCount(layer);
        }
    }

    /** The queue's list, faded out at the controls' top as the lyrics are (LyricsScroll). */
    public static final class QueueList extends androidx.recyclerview.widget.RecyclerView {
        private final Paint mMask = new Paint();
        private int mFoot = -1;

        public QueueList(Context context, AttributeSet attrs) {
            super(context, attrs);
            mMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        void setFoot(int foot) {
            if (foot >= getHeight()) foot = -1;
            if (foot == mFoot) return;
            mFoot = foot;
            if (foot >= 0) {
                float fade = 64 * getResources().getDisplayMetrics().density;
                mMask.setShader(new LinearGradient(0, foot - fade, 0, foot, 0xFF000000, 0, Shader.TileMode.CLAMP));
            }
            invalidate();
        }

        @Override
        protected float getBottomFadingEdgeStrength() {
            return 0f; // the foot's mask fades the bottom; the edge fade stays at the top, under the search
        }

        @Override
        public void draw(Canvas canvas) {
            if (mFoot < 0) {
                super.draw(canvas);
                return;
            }
            int layer = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
            super.draw(canvas);
            canvas.drawRect(0, 0, getWidth(), getHeight(), mMask);
            canvas.restoreToCount(layer);
        }
    }

    public static final class FadeImage extends ImageView {
        private final Paint mMask = new Paint();

        public FadeImage(Context context, AttributeSet attrs) {
            super(context, attrs);
            mMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        private float mFade = 1f;

        /** 1: the foot fades out; 0: none (the cover landing on the pill as a plain tile). */
        void setFade(float fade) {
            if (fade == mFade) return;
            mFade = fade;
            shade(getWidth(), getHeight());
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            shade(w, h);
        }

        private void shade(int w, int h) {
            if (h == 0) return;
            int[] alphas = {0xFF, 0xB3, 0x40, 0x00};
            int[] colors = new int[4];
            for (int i = 0; i < 4; i++) {
                colors[i] = Math.round(0xFF - (0xFF - alphas[i]) * mFade) << 24;
            }
            mMask.setShader(new LinearGradient(0, h * 0.55f, 0, h, colors,
                    new float[] {0f, 0.35f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        }

        private boolean mFeather;
        private final Paint mEdge = new Paint();
        private final android.graphics.RectF mDrawn = new android.graphics.RectF();
        private final android.graphics.RectF mEdged = new android.graphics.RectF();
        private float mEdgedFade = -1f;
        private final Shader[] mEdges = new Shader[4];

        /** The music player's cover: every edge of the picture melts into the ambient, never a hard line. */
        public void setFeather(boolean feather) {
            mFeather = feather;
            mEdge.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            invalidate();
        }

        /** A turn of the record, in ms: slow enough to look at the cover. */
        private static final float TURN_MS = 20_000f;
        private int mDisc; // StreamCloudMusic.ART_VINYL, ART_VINYL_LEGACY, or 0: no record
        private boolean mSpinning;
        private float mAngle;
        private float mStraight; // 1: upright, whatever the angle
        private long mSpunAt;
        private final Paint mRecord = new Paint(Paint.ANTI_ALIAS_FLAG);

        void setDisc(int disc) {
            mDisc = disc;
            invalidate();
        }

        /** The cover turns inside its round outline; each drawn frame asks for the next, so unseen it costs nothing. */
        void setSpinning(boolean spinning) {
            if (spinning == mSpinning) return;
            mSpinning = spinning;
            mSpunAt = 0;
            invalidate();
        }

        void rewind() {
            mAngle = 0f;
            invalidate();
        }

        void straighten(float straight) {
            if (straight == mStraight) return;
            mStraight = straight;
            invalidate();
        }

        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            super.onWindowFocusChanged(hasFocus);
            if (mDisc != 0) invalidate(); // a menu closed: it turns on
        }

        private void drawDisc(Canvas canvas) {
            if (mSpinning && hasWindowFocus() && mStraight == 0f) {
                long now = android.os.SystemClock.uptimeMillis();
                if (mSpunAt != 0) mAngle = (mAngle + (now - mSpunAt) * 360f / TURN_MS) % 360f;
                mSpunAt = now;
                postInvalidateOnAnimation();
            } else {
                mSpunAt = 0;
            }
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy);
            float angle = mAngle > 180f ? mAngle - 360f : mAngle; // upright again the short way round
            int save = canvas.save();
            canvas.rotate(angle * Math.max(0f, 1f - 2f * mStraight), cx, cy);
            super.onDraw(canvas);
            canvas.restoreToCount(save);
            if (getImageAlpha() == 0) return;
            int shown = Math.round(255 * Math.max(0f, 1f - 2f * mStraight)); // the record's own parts go as it lands
            float dp = getResources().getDisplayMetrics().density;
            if (mDisc == StreamCloudMusic.ART_VINYL) {
                ring(canvas, cx, cy, r - 0.75f * dp, 1.5f * dp, 0x29FFFFFF, shown);
                ring(canvas, cx, cy, r * 0.065f / 2f, r * 0.065f, 0xE60A0A0D, shown);
                return;
            }
            ring(canvas, cx, cy, r * 0.9f, r * 0.2f, 0xE0141418, shown); // the black rim, its grooves
            for (float groove = 0.83f; groove < 0.99f; groove += 0.045f) ring(canvas, cx, cy, r * groove, 0.75f * dp, 0x1FFFFFFF, shown);
            ring(canvas, cx, cy, r * 0.135f / 2f, r * 0.135f, 0x42FFFFFF, shown); // the collar, the spindle's hole
            ring(canvas, cx, cy, r * 0.085f / 2f, r * 0.085f, 0xFF0A0A0D, shown);
        }

        /** A circle line {@code wide} across; wide as twice its radius, a filled circle. */
        private void ring(Canvas canvas, float cx, float cy, float r, float wide, int color, int alpha) {
            mRecord.setStyle(Paint.Style.STROKE);
            mRecord.setStrokeWidth(wide);
            mRecord.setColor(color);
            mRecord.setAlpha((color >>> 24) * alpha / 255);
            canvas.drawCircle(cx, cy, r, mRecord);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mDisc != 0) {
                drawDisc(canvas);
                return;
            }
            int layer = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
            super.onDraw(canvas);
            canvas.drawRect(0, 0, getWidth(), getHeight(), mMask);
            if (mFeather && getDrawable() != null && mFade > 0f) feather(canvas);
            canvas.restoreToCount(layer);
        }

        /** Fades the drawn picture (on screen, so a cropped cover's view edges) in from each side. */
        private void feather(Canvas canvas) {
            android.graphics.drawable.Drawable art = getDrawable();
            mDrawn.set(0, 0, art.getIntrinsicWidth(), art.getIntrinsicHeight());
            getImageMatrix().mapRect(mDrawn);
            mDrawn.offset(getPaddingLeft(), getPaddingTop());
            if (!mDrawn.intersect(0, 0, getWidth(), getHeight())) return;
            if (!mDrawn.equals(mEdged) || mEdgedFade != mFade) {
                mEdged.set(mDrawn);
                mEdgedFade = mFade;
                int clear = Math.round(0xFF * (1f - mFade)) << 24;
                int[] in = {clear, 0xFF000000};
                float v = mDrawn.height() * 0.22f;
                float h = mDrawn.width() * 0.14f;
                mEdges[0] = new LinearGradient(0, mDrawn.top, 0, mDrawn.top + v, in, null, Shader.TileMode.CLAMP);
                mEdges[1] = new LinearGradient(0, mDrawn.bottom, 0, mDrawn.bottom - v, in, null, Shader.TileMode.CLAMP);
                mEdges[2] = new LinearGradient(mDrawn.left, 0, mDrawn.left + h, 0, in, null, Shader.TileMode.CLAMP);
                mEdges[3] = new LinearGradient(mDrawn.right, 0, mDrawn.right - h, 0, in, null, Shader.TileMode.CLAMP);
            }
            for (Shader edge : mEdges) {
                mEdge.setShader(edge);
                canvas.drawRect(0, 0, getWidth(), getHeight(), mEdge);
            }
        }
    }

    /**
     * The song's bar, glowing: a soft light along the played part (API 28+, where the blur draws
     * on the GPU) and MeeTube's progress glow at its head. Settings > Customization > Progress glow
     * turns both off, as it does every other bar's.
     */
    public static final class GlowSeek extends SeekBar {
        private final GlowProgressBar.Head mHead = new GlowProgressBar.Head();
        private final Paint mHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float mDensity;
        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            super.onWindowFocusChanged(hasFocus);
            invalidate(); // the menu closed: the wave flows on
        }

        public GlowSeek(Context context, AttributeSet attrs) {
            super(context, attrs);
            mDensity = getResources().getDisplayMetrics().density;
            mFill.setColor(0xF2FFFFFF);
            mHalo.setColor(0x73FFFFFF);
            mHalo.setMaskFilter(new BlurMaskFilter(7 * mDensity, BlurMaskFilter.Blur.NORMAL));
        }

        /** The song's bar only (not the volume): the picture picked in MeeTune's Settings, in place of the dot. */
        private boolean mPictureOn;
        @Nullable private android.graphics.drawable.Drawable mPicture;

        public void setPictureThumb(boolean on) {
            mPictureOn = on;
            if (isAttachedToWindow()) {
                dropPicture();
                loadPicture();
            }
        }

        private void loadPicture() {
            mPicture = mPictureOn ? SeekThumb.load(getContext(), true) : null; // picked up again each time the player opens
            if (mPicture != null) mPicture.setCallback(this);
            SeekThumb.setMoving(mPicture, mPicturePlaying);
            invalidate();
        }

        private boolean mPicturePlaying = true;

        /** The picture follows play and pause (a GIF stands still while paused). */
        void setPicturePlaying(boolean playing) {
            mPicturePlaying = playing;
            SeekThumb.setMoving(mPicture, playing);
        }

        private void dropPicture() {
            if (mPicture == null) return;
            mPicture.setCallback(null);
            if (mPicture instanceof android.graphics.drawable.Animatable) {
                ((android.graphics.drawable.Animatable) mPicture).stop();
            }
            mPicture = null;
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE) return;
            dropPicture(); // the player stays alive under the mini player: a picture picked meanwhile shows on return
            loadPicture();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            dropPicture();
        }

        @Override
        protected boolean verifyDrawable(@androidx.annotation.NonNull android.graphics.drawable.Drawable who) {
            return who == mPicture || super.verifyDrawable(who);
        }

        /** The picture centred on the played part's end, kept whole inside the bar; a bit bigger while held. */
        private void drawPicture(Canvas canvas, float x, float cy) {
            // ponytail: square, the size of Glacier's thumb; a wide picture is squeezed into it.
            int half = Math.round(THUMB_DP * mDensity * (1f + 0.2f * mPop));
            int cx = Math.round(Math.max(half, Math.min(getWidth() - half, x)));
            mPicture.setBounds(cx - half, Math.round(cy) - half, cx + half, Math.round(cy) + half);
            mPicture.draw(canvas);
        }

        /** 0 at rest, 1 held: the played part swells and its glow grows under the finger, springing in. */
        private float mPop;
        @Nullable private android.animation.ValueAnimator mPopAnim;

        @Override
        public boolean onTouchEvent(android.view.MotionEvent event) {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                pop(1f, 420, new android.view.animation.OvershootInterpolator(3f));
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                pop(0f, 320, com.newtube.mobile.ui.common.Motion.STANDARD);
            }
            return super.onTouchEvent(event);
        }

        private void pop(float to, long ms, android.animation.TimeInterpolator interpolator) {
            if (mPopAnim != null) mPopAnim.cancel();
            mPopAnim = android.animation.ValueAnimator.ofFloat(mPop, to).setDuration(ms);
            mPopAnim.setInterpolator(interpolator);
            mPopAnim.addUpdateListener(a -> {
                mPop = (float) a.getAnimatedValue();
                invalidate();
            });
            mPopAnim.start();
        }

        /** Glacier's thumb radius; the bar is padded by it, so the drag maps where it is drawn. */
        static final float THUMB_DP = 11;
        /** The wave's flow: radians a millisecond, one wavelength in 1.5 s, toward the thumb. */
        private static final float WAVE_SPEED = (float) (2 * Math.PI / 1500);
        private boolean mWavy;
        private int mWaveColor = 0xFFF2F2F2;
        private final android.graphics.Path mWave = new android.graphics.Path();

        /** Glacier: the played part a wave up to a round thumb, the rest a faint straight line. */
        public void setWavy(boolean on) {
            mWavy = on;
            invalidate();
        }

        public void setWaveColor(int color) {
            mWaveColor = color;
            invalidate();
        }

        private boolean mMoving;
        private float mPhase; // radians the wave has travelled
        private long mPhaseAt;

        /**
         * Glacier: the wave flows while the song plays and holds still on pause. Each drawn frame asks
         * for the next, so it stops by itself while the bar is off screen (nothing draws).
         */
        public void setMoving(boolean moving) {
            if (mMoving == moving) return;
            mMoving = moving;
            mPhaseAt = 0;
            postInvalidateOnAnimation();
        }

        private void drawWave(Canvas canvas) {
            int range = getMax();
            float p = range > 0 ? Math.min(1f, (float) getProgress() / range) : 0f;
            float stroke = 4 * mDensity, gap = 4 * mDensity, cy = getHeight() / 2f;
            float r = THUMB_DP * mDensity * (1f + 0.2f * mPop);
            float x = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) * p;
            float start = stroke / 2f, end = getWidth() - stroke / 2f;
            mFill.setStyle(Paint.Style.STROKE);
            mFill.setStrokeWidth(stroke);
            mFill.setStrokeCap(Paint.Cap.ROUND);
            mFill.setColor(0x40FFFFFF);
            if (x + r + gap < end) canvas.drawLine(x + r + gap, cy, end, cy, mFill);
            float played = x - r - gap;
            if (mMoving) {
                long now = android.os.SystemClock.uptimeMillis();
                if (mPhaseAt != 0) mPhase = (mPhase + (now - mPhaseAt) * WAVE_SPEED) % (float) (2 * Math.PI);
                mPhaseAt = now;
                if (hasWindowFocus()) postInvalidateOnAnimation(); // under a menu the wave holds (issue #488)
            } else {
                mPhaseAt = 0;
            }
            if (played > start) {
                float amp = 3 * mDensity * (1f - mPop), wave = 32 * mDensity; // flat under the finger
                mWave.rewind();
                mWave.moveTo(start, cy + amp * (float) Math.sin(-mPhase));
                for (float t = start + mDensity; t < played; t += mDensity) {
                    mWave.lineTo(t, cy + amp * (float) Math.sin(2 * Math.PI * (t - start) / wave - mPhase));
                }
                mWave.lineTo(played, cy + amp * (float) Math.sin(2 * Math.PI * (played - start) / wave - mPhase));
                mFill.setColor(mWaveColor);
                canvas.drawPath(mWave, mFill);
            }
            mFill.setStyle(Paint.Style.FILL);
            if (mPicture != null) {
                drawPicture(canvas, x, cy);
                return;
            }
            mFill.setColor(0xFFFFFFFF);
            canvas.drawCircle(x, cy, r, mFill);
            mFill.setColor(mWaveColor);
            canvas.drawCircle(x, cy, r - 3.5f * mDensity, mFill);
        }

        /** Minimal's bars: a thick capsule with no knob, or the song as a row of sound bars. */
        static final int CAPSULE = 1, WAVEFORM = 2;
        private int mBar;
        private final android.graphics.Path mCapsule = new android.graphics.Path();

        void setBar(int bar) {
            mBar = bar;
            invalidate();
        }

        private void drawBar(Canvas canvas) {
            float w = getWidth(), cy = getHeight() / 2f;
            float x = getMax() > 0 ? w * getProgress() / getMax() : 0f;
            mFill.setStyle(Paint.Style.FILL);
            if (mBar == CAPSULE) {
                float half = 3.5f * mDensity * (1f + 0.7f * mPop);
                mCapsule.rewind(); // the played part ends straight inside the rounded track
                mCapsule.addRoundRect(0, cy - half, w, cy + half, half, half, android.graphics.Path.Direction.CW);
                int save = canvas.save();
                canvas.clipPath(mCapsule);
                mFill.setColor(0x47FFFFFF);
                canvas.drawRect(0, cy - half, w, cy + half, mFill);
                mFill.setColor(0xF2FFFFFF);
                canvas.drawRect(0, cy - half, x, cy + half, mFill);
                canvas.restoreToCount(save);
            } else {
                // ponytail: a drawn pattern, the same for every song: YouTube gives no waveform to show.
                float bar = 3 * mDensity, step = 5.5f * mDensity;
                int count = (int) ((w + step - bar) / step);
                float lead = (w - (count * step - (step - bar))) / 2f;
                for (int i = 0; i < count; i++) {
                    float left = lead + i * step;
                    double level = 0.5 + 0.28 * Math.sin(i * 0.55) + 0.22 * Math.sin(i * 1.9 + 1);
                    float half = (float) (2 + 9 * level) * mDensity * (1f + 0.15f * mPop);
                    mFill.setColor(0x47FFFFFF);
                    canvas.drawRoundRect(left, cy - half, left + bar, cy + half, bar / 2f, bar / 2f, mFill);
                    float done = Math.max(0f, Math.min(1f, (x - left) / bar)); // the bar being played fills up
                    if (done > 0f) {
                        mFill.setColor(Math.round(0xF2 * done) << 24 | 0x00FFFFFF);
                        canvas.drawRoundRect(left, cy - half, left + bar, cy + half, bar / 2f, bar / 2f, mFill);
                    }
                }
            }
            if (mPicture != null) drawPicture(canvas, x, cy);
        }

        @Override
        protected synchronized void onDraw(Canvas canvas) {
            if (mBar != 0) {
                drawBar(canvas);
                return;
            }
            if (mWavy) {
                drawWave(canvas);
                return;
            }
            int range = getMax();
            int progress = getProgress();
            // the line's own height (meetune_seek's 8dp, the volume's thin 4dp), fatter while held
            float line = getProgressDrawable() != null && getProgressDrawable().getIntrinsicHeight() > 0
                    ? getProgressDrawable().getIntrinsicHeight() : 8 * mDensity;
            float half = line / 2f * (1f + 0.6f * mPop);
            boolean thin = line < 6 * mDensity; // the volume: softer white, a smaller glow
            mFill.setColor(thin ? 0x99FFFFFF : 0xF2FFFFFF);
            mHalo.setColor(thin ? 0x33FFFFFF : 0x73FFFFFF);
            if (range > 0 && progress > 0 && GlowProgressBar.enabled(getContext())) {
                int left = getPaddingLeft();
                float x = left + (getWidth() - left - getPaddingRight()) * (float) progress / range;
                float cy = getHeight() / 2f;
                if (Build.VERSION.SDK_INT >= 28) {
                    canvas.drawRoundRect(left, cy - half, x, cy + half, half, half, mHalo);
                }
                if (progress < range) {
                    mHead.draw(getContext(), canvas, x, cy, (thin ? 12 : 20) * mDensity * (1f + 0.5f * mPop),
                            thin ? 0x80FFFFFF : 0xFFFFFFFF);
                }
            }
            super.onDraw(canvas);
            if (range > 0 && progress > 0) {
                // The played part as a pill, round from the first second (meetune_seek leaves it clear).
                int left = getPaddingLeft();
                float x = left + (getWidth() - left - getPaddingRight()) * (float) progress / range;
                float cy = getHeight() / 2f;
                canvas.drawRoundRect(left, cy - half, Math.max(x, left + 2 * half), cy + half, half, half, mFill);
            }
            if (mPicture != null && range > 0) {
                int left = getPaddingLeft();
                drawPicture(canvas, left + (getWidth() - left - getPaddingRight()) * (float) progress / range, getHeight() / 2f);
            }
        }
    }

    /** Back, play and next: a bare icon with the bar's head glow behind it, soft white (off with the bar's glow). */
    public static final class GlowIcon extends ImageView {
        private final GlowProgressBar.Head mHead = new GlowProgressBar.Head();

        public GlowIcon(Context context, AttributeSet attrs) {
            super(context, attrs);
        }

        /** Glacier: no glow behind, its button's own shape instead. */
        private boolean mPlain;

        public void setPlain(boolean plain) {
            mPlain = plain;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            if (!mPlain) {
                int save = canvas.save();
                canvas.scale(1f, 1f / 0.6f, cx, cy); // the head's glow is flattened for a line: round again
                mHead.draw(getContext(), canvas, cx, cy, Math.min(cx, cy), 0x66FFFFFF);
                canvas.restoreToCount(save);
            }
            if (mDash <= 0f || mDash >= 1f) {
                super.onDraw(canvas);
                return;
            }
            // Each arrow on its own: the leading one nudges the way the songs go and springs back,
            // the other follows a beat later. The arrows overlap by their rounded stroke, so each is
            // its own drawable, not a clip.
            float shift = getWidth() * 0.09f;
            boolean next = mDashDir > 0;
            for (int i = 0; i < 2; i++) {
                boolean leading = i == 0;
                float t = Math.max(0f, Math.min(1f, (mDash - (leading ? 0f : STAGGER)) / (1f - STAGGER)));
                boolean right = leading == next; // Next leads with the right arrow, Previous with the left
                android.graphics.drawable.Drawable arrow = getContext().getDrawable(next
                        ? (right ? R.drawable.ic_streamcloud_music_forward_b : R.drawable.ic_streamcloud_music_forward_a)
                        : (right ? R.drawable.ic_streamcloud_music_rewind_b : R.drawable.ic_streamcloud_music_rewind_a));
                drawAt(canvas, arrow, mDashDir * shift * (float) Math.sin(Math.PI * t), 1f);
            }
        }

        private static final float STAGGER = 0.25f;

        private float mDash;
        private int mDashDir = 1;
        @Nullable private android.animation.ValueAnimator mDashAnim;

        /** Next ({@code dir} 1) or Previous (-1): each arrow nudges that way and back, one after the other. */
        public void dash(int dir) {
            mDashDir = dir;
            if (mDashAnim != null) mDashAnim.cancel();
            mDashAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            mDashAnim.setDuration(380);
            mDashAnim.addUpdateListener(a -> {
                mDash = (float) a.getAnimatedValue();
                invalidate();
            });
            mDashAnim.start();
        }

        /** One arrow placed like the icon, moved by {@code dx} and faded to {@code alpha}. */
        private void drawAt(Canvas canvas, android.graphics.drawable.Drawable arrow, float dx, float alpha) {
            if (alpha <= 0.01f || arrow == null) return;
            int save = canvas.save();
            canvas.translate(getPaddingLeft() + dx, getPaddingTop());
            canvas.concat(getImageMatrix());
            arrow.setBounds(0, 0, arrow.getIntrinsicWidth(), arrow.getIntrinsicHeight());
            arrow.setAlpha(Math.round(255 * Math.min(1f, alpha)));
            arrow.draw(canvas);
            canvas.restoreToCount(save);
        }
    }
}
