package com.newtube.mobile.ui.search;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.search.MediaServiceSearchTagProvider;
import com.liskovsoft.smartyoutubetv2.common.app.models.search.vineyard.Tag;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.browse.VideoCardAdapter;
import com.newtube.mobile.ui.common.FilteredPageTopUp;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.ShortsFilter;
import com.newtube.mobile.ui.common.SkeletonReveal;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;
import com.newtube.mobile.ui.playback.MobileMiniPlayerController;

import java.util.ArrayList;
import java.util.List;

/**
 * Touch Search screen (Wave 4b).
 *
 * <p>The touch replacement for the Leanback {@code SearchTagsFragment}/{@code
 * SearchTagsActivity}. Drives the unchanged {@link SearchPresenter} through the standard MVP
 * seam (setView/onViewInitialized + the {@code VideoGroupPresenter} input contract), and
 * renders with ordinary touch widgets instead of the Leanback search fragment:</p>
 *
 * <ul>
 *   <li>A toolbar text {@link EditText} (IME action = search) feeds typed text to the
 *       presenter-supplied {@link MediaServiceSearchTagProvider} to fetch tag SUGGESTIONS,
 *       shown as a full-height vertical list ({@link SearchTagAdapter}) OVER the results
 *       while the field is focused — history rows (clock icon) for an empty query, live
 *       suggestion rows (magnifier) once typing; the trailing NW arrow refines the query
 *       without submitting. Submitting (keyboard action) or tapping a row runs the real
 *       search via {@link SearchPresenter#onSearch(String)}.</li>
 *   <li>Results render in a single Material RecyclerView GRID reusing {@link VideoCardAdapter}
 *       (same runtime span-count math + {@code onScrollEnd} pagination as the Home/Channel
 *       grids). {@link #updateSearch(VideoGroup)} applies per-{@code VideoGroup} actions.</li>
 *   <li>Tap a result -> {@link SearchPresenter#onVideoItemClicked} -> {@code
 *       VideoActionPresenter.apply()} -> normal routing (video plays via {@code
 *       MobilePlaybackActivity}; channel/playlist opens {@code MobileChannel(Uploads)}).
 *       Long-press -> {@link SearchPresenter#onVideoItemLongClicked} -> the {@code
 *       VideoMenuPresenter}/{@code AppDialogPresenter} context menu (rendered by {@code
 *       MobileAppDialogActivity}).</li>
 *   <li>The mic button runs {@link RecognizerIntent#ACTION_RECOGNIZE_SPEECH} via
 *       {@code startActivityForResult}; the recognized text is dropped into the field and
 *       searched. If voice is unavailable (e.g. emulator) it simply falls back to text input
 *       without crashing.</li>
 * </ul>
 */
public class MobileSearchActivity extends MobileActivity
        implements SearchView, MiniPlayerBridge.MiniHost {
    private static final int SCROLL_END_THRESHOLD_ITEMS = 20; // asked early, as Home (16 + a screen): the next page is in before you get there
    private static final int REQUEST_VOICE = 5001;
    private static final int REQUEST_HUM = 5002;
    /** Pause after the last keystroke before hitting the suggest endpoint. */
    private static final long SUGGEST_DEBOUNCE_MS = 200;

    private SearchPresenter mPresenter;

    /** Docks the live player card when a video opened from these results is minimized. */
    private MobileMiniPlayerController mMiniPlayer;

    private EditText mSearchInput;
    /**
     * MEETUBE(playlist page): the playlist page's + opens search to add videos (YouTube's Watch later
     * +). While set, a tapped video goes into that playlist instead of playing. Ends with the screen.
     */
    @Nullable private static String sAddPlaylistId;
    @Nullable private static String sAddPlaylistTitle;
    @Nullable private static String sAddedTo;

    public static void startAddingTo(String playlistId, String title) {
        sAddPlaylistId = playlistId;
        sAddPlaylistTitle = title;
    }

    /** True once after videos were added to {@code playlistId}, so its page reloads. */
    public static boolean consumeAdded(String playlistId) {
        boolean added = playlistId.equals(sAddedTo);
        if (added) {
            sAddedTo = null;
        }
        return added;
    }
    private ImageButton mBackButton;
    private ImageButton mClearButton;
    private ImageButton mMicButton;
    private RecyclerView mSuggestions;
    private SearchTagAdapter mTagAdapter;
    private RecyclerView mGrid;
    /** MEETUBE(feed autoplay): the centred result plays muted, by Settings > Playback > Autoplay elsewhere. */
    private com.newtube.mobile.ui.browse.HomePreview mPreview;
    private GridLayoutManager mLayoutManager;
    private VideoCardAdapter mAdapter;
    private View mSkeleton;
    /** The presenter's loading state (showProgressBar), for a clear that lands mid-load. */
    private boolean mLoading;
    private View mSearchMessage;
    private SearchLoadState mLoadState;
    /** LoadFailure state of the search in flight, set by showLoadFailure; -1 = none reported. */
    private int mPendingFailure = -1;

    private MediaServiceSearchTagProvider mTagsProvider;

    private final List<Video> mVideos = new ArrayList<>();
    /** MEETUBE(shorts): every short this search has received, by id, in arrival order. */
    private final java.util.LinkedHashMap<String, Video> mSearchShorts = new java.util.LinkedHashMap<>();
    /** MEETUBE(shorts): shorts shown per result group - two rows of two, like YouTube's app. */
    private static final int SHORTS_PER_BLOCK = 4;
    private int mLastPaginationTriggerCount = -1;
    /**
     * NEWTUBE(shorts): this search's result groups in arrival order (the first is the main list),
     * for {@link #topUpIfShort}: with its Shorts dropped a page can be too short to scroll.
     */
    private final List<VideoGroup> mResultGroups = new ArrayList<>();
    private final FilteredPageTopUp mTopUp = new FilteredPageTopUp();
    /** Which query a result group belongs to: a late page of an old query is dropped. */
    private final FilteredPageTopUp.Generations<VideoGroup> mGenerations = new FilteredPageTopUp.Generations<>();
    /** onDestroy has begun: the presenter's teardown must not start another page. */
    private boolean mTornDown;
    /** Guards against the TextWatcher reacting to programmatic field changes. */
    private boolean mSuppressTextWatcher;
    /** Debounced suggest reload for the CURRENT field text (one per keystroke burst). */
    private final Runnable mSuggestReload = () -> loadSearchTags(getSearchText());
    /**
     * Suggest responses arrive out of order on slow networks ("ab" landing after the user
     * backspaced to "a"). Each request takes a ticket; only the latest may render.
     */
    private int mSuggestGeneration;
    /** Last query handed to the presenter - the tap-to-retry target for the empty state. */
    private String mSubmittedQuery;
    /** Prevent an IME that emits both editor-action and raw-key callbacks from searching twice. */
    private long mLastSubmitAtMs;
    private String mLastSubmitText;
    private int mSubmitSequence;
    private int mBuzzedSequence;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_mobile_search);

        registerBackHandler(this::handleBack, () -> !coversResults());

        bindViews();
        mMiniPlayer = new MobileMiniPlayerController(this);
        setupSuggestions();
        setupGrid();
        setupSearchInput();

        mBackButton.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        mMicButton.setOnClickListener(v -> startVoiceRecognition());
        setupHumButton();
        // MEETUBE(search filters, #11): YouTube's own filter dialog.
        findViewById(R.id.mobile_search_filters).setOnClickListener(v -> SearchFiltersDialog.show(this,
                mPresenter.getSearchOptions(), options -> {
                    mPresenter.setSearchOptions(options);
                    syncChips();
                }));
        setupChips();
        if (savedInstanceState == null) {
            getWindow().getDecorView().post(() -> SiriGlow.play(this)); // MEETUBE(search glow)
        }
        // Clear the query, keep editing: focus stays, history rows replace the suggestions.
        mClearButton.setOnClickListener(v -> {
            sKeptQuery = null; // cleared by hand: the next Search opens empty
            setQueryText("");
            showKeyboard();
            loadSearchTags("");
        });

        mPresenter = SearchPresenter.instance(this);
        mPresenter.setView(this);
        mPresenter.onViewInitialized();
    }

    private void bindViews() {
        mSearchInput = findViewById(R.id.mobile_search_input);
        mBackButton = findViewById(R.id.mobile_search_back);
        mClearButton = findViewById(R.id.mobile_search_clear);
        mMicButton = findViewById(R.id.mobile_search_mic);
        mSuggestions = findViewById(R.id.mobile_search_suggestions);
        mGrid = findViewById(R.id.mobile_search_grid);
        setupNavPill(); // before the mini inset, which keeps the grid's bottom padding as its base
        // NEWTUBE(mini-inset): the last row can scroll clear of the docked mini-player card.
        com.newtube.mobile.ui.playback.MiniPlayerListInset.attach(findViewById(R.id.mobile_mini_player), mGrid);
        mSkeleton = findViewById(R.id.mobile_feed_skeleton);
        installImeInsets((View) mGrid.getParent());
        mSearchMessage = findViewById(R.id.mobile_search_message);
        mLoadState = new SearchLoadState(mSearchMessage, () -> {
            if (mSubmittedQuery != null) {
                submitSearch(mSubmittedQuery);
            }
        });
    }

    /**
     * MEETUBE(search nav): Browse's floating tab bar over the results (Search lit), sliding away as
     * they scroll down like Browse's. None when no Browse is open to copy the tabs from.
     */
    private void setupNavPill() {
        View pill = findViewById(R.id.mobile_nav_glass);
        View bar = findViewById(R.id.mobile_bottom_nav);
        if (!com.newtube.mobile.ui.browse.MobileBrowseActivity.copyNavTabs(this,
                (com.google.android.material.bottomnavigation.BottomNavigationView) bar,
                () -> mGrid.smoothScrollToPosition(0))) {
            return;
        }
        mNavPill = pill;
        com.newtube.mobile.ui.common.Glass.blur(pill, findViewById(R.id.mobile_search_glass_source));
        // The pill floats above the system bar already: the bar must not pad itself by it too.
        ViewCompat.setOnApplyWindowInsetsListener(bar, (v, insets) -> insets);
        int clearance = getResources().getDimensionPixelSize(R.dimen.meetube_nav_clearance);
        mGrid.setPadding(mGrid.getPaddingLeft(), mGrid.getPaddingTop(), mGrid.getPaddingRight(), clearance);
        ((android.view.ViewGroup.MarginLayoutParams) findViewById(R.id.mobile_mini_player).getLayoutParams())
                .bottomMargin = clearance;
        if (com.newtube.mobile.ui.common.YouTubeMode.isOn(this)) {
            // MEETUBE(youtube mode): docked to the bottom edge; the results end above it.
            mNavDocked = true;
            refreshContentInsets();
            int gap = Math.round(10 * getResources().getDisplayMetrics().density);
            com.newtube.mobile.ui.common.YouTubeMode.dockBar(pill, height -> {
                com.newtube.mobile.ui.common.YouTubeMode.padBottom(mGrid, height);
                com.newtube.mobile.ui.common.YouTubeMode.marginBottom(findViewById(R.id.mobile_mini_player), height + gap);
            });
        }
        com.newtube.mobile.ui.common.NavHider navHider = new com.newtube.mobile.ui.common.NavHider(pill);
        // MEETUBE(issue #511): it folds into Home's and Search's bubbles, as Browse's.
        View searchFab = findViewById(R.id.mobile_search_fab);
        View tabFab = findViewById(R.id.mobile_tab_fab);
        com.newtube.mobile.ui.common.Glass.blur(searchFab, findViewById(R.id.mobile_search_glass_source));
        com.newtube.mobile.ui.common.Glass.blur(tabFab, findViewById(R.id.mobile_search_glass_source));
        com.google.android.material.bottomnavigation.BottomNavigationView tabs =
                (com.google.android.material.bottomnavigation.BottomNavigationView) bar;
        mNavFold = new com.newtube.mobile.ui.browse.NavFold(navHider,
                (com.newtube.mobile.ui.common.GlassView) pill, tabs, searchFab, tabFab,
                () -> tabs.setSelectedItemId(com.newtube.mobile.ui.browse.MobileBrowseActivity.SEARCH_ITEM_ID),
                navHider::show, () -> pill.getVisibility() != View.VISIBLE, () -> { });
        navHider.setOnSlide(navY -> { // MEETUBE(issue #125): the mini card rides the nav bar, as on Home
            if (mMiniPlayer != null) { // made after this pill on Search
                mMiniPlayer.followNav(mNavFold, navY);
            }
        });
        mGrid.addOnScrollListener(navHider);
        showNavPill();
    }

    /** The bar is the results' only: typing has the suggestions and the keyboard there. */
    private void showNavPill() {
        if (mNavPill != null) {
            mNavPill.setVisibility(mSearchInput.hasFocus() ? View.GONE : View.VISIBLE);
        }
        if (mNavFold != null && mSearchInput.hasFocus()) {
            mNavFold.drop(); // typing: the bubbles go with the bar
        }
    }

    private View mNavPill;
    @Nullable
    private com.newtube.mobile.ui.browse.NavFold mNavFold; // MEETUBE(issue #511)
    /** MEETUBE(youtube mode): the docked tab bar, there only when Search came from Browse. */
    private boolean mNavDocked;

    /**
     * MEETUBE(glass): the top frost starts at the status bar, the results scrolling under both. The
     * content keeps no top inset; the screen moves its own top views down by it instead.
     */
    @Override
    protected androidx.core.graphics.Insets contentInsets(WindowInsetsCompat windowInsets) {
        androidx.core.graphics.Insets insets = super.contentInsets(windowInsets);
        shiftForStatusBar(insets.top);
        return androidx.core.graphics.Insets.of(insets.left, 0, insets.right, insets.bottom);
    }

    private int mStatusTop;

    private void shiftForStatusBar(int top) {
        int delta = top - mStatusTop;
        if (delta == 0) return;
        mStatusTop = top;
        for (int id : new int[] {R.id.mobile_search_grid, R.id.mobile_search_suggestions}) {
            View v = findViewById(id);
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop() + delta, v.getPaddingRight(), v.getPaddingBottom());
        }
        for (int id : new int[] {R.id.mobile_feed_skeleton, R.id.mobile_search_message, R.id.mobile_search_chip_track,
                R.id.mobile_search_chips_scroll, R.id.mobile_search_toolbar}) {
            View v = findViewById(id);
            ((android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams()).topMargin += delta;
            v.requestLayout();
        }
        View frost = findViewById(R.id.mobile_search_frost); // solid behind the status bar, fading below the chips
        frost.getLayoutParams().height += delta;
        frost.requestLayout();
    }

    /** The results run under the gesture bar as on Home; the floating bar and the lists lift by it instead. */
    @Override
    protected boolean shouldInsetContentForNavigationBar() {
        return false;
    }

    @Override
    protected void onDrawUnderNavigationBar(int px) {
        if (mNavDocked) {
            return; // MEETUBE(youtube mode): the docked bar pads for it itself
        }
        liftBottom(findViewById(R.id.mobile_nav_glass), px, true);
        liftBottom(findViewById(R.id.mobile_search_fab), px, true); // MEETUBE(issue #511): the bubbles with it
        liftBottom(findViewById(R.id.mobile_tab_fab), px, true);
        liftBottom(findViewById(R.id.mobile_mini_player), px, true);
        liftBottom(mGrid, px, false);
    }

    /**
     * NEWTUBE(motion): the results area ends at the keyboard's top edge and follows it frame by
     * frame as it slides. Under enforced edge-to-edge (Android 15+ for this target) adjustResize no
     * longer resizes the window, so the keyboard simply covered the lower suggestions and results.
     * From Android 11 the window is edge to edge and not resized either (issue #144, #402). The
     * suggestions keep drawing behind the keyboard, for a see-through one to show, and only their
     * scroll room grows. The content container already keeps clear of the navigation bar, which the
     * keyboard's inset includes.
     */
    private boolean mImeAnimating;

    private void installImeInsets(View area) {
        ViewCompat.setOnApplyWindowInsetsListener(area, (v, insets) -> {
            if (!mImeAnimating) {
                applyImePadding(v, insets);
            }
            return insets;
        });
        ViewCompat.setWindowInsetsAnimationCallback(area,
                new WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_STOP) {
                    @Override
                    public void onPrepare(@NonNull WindowInsetsAnimationCompat animation) {
                        if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) {
                            mImeAnimating = true;
                        }
                    }

                    @NonNull
                    @Override
                    public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat insets,
                            @NonNull java.util.List<WindowInsetsAnimationCompat> running) {
                        if (mImeAnimating) {
                            applyImePadding(area, insets);
                        }
                        return insets;
                    }

                    @Override
                    public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
                        if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) {
                            mImeAnimating = false;
                            ViewCompat.requestApplyInsets(area);
                        }
                    }
                });
    }

    private void applyImePadding(View area, WindowInsetsCompat insets) {
        int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
        // The content reaches the bottom edge, bars and all (onDrawUnderNavigationBar).
        int bottom = Math.max(0, ime);
        if (area.getPaddingBottom() != bottom) {
            area.setPadding(area.getPaddingLeft(), area.getPaddingTop(), area.getPaddingRight(), bottom);
        }
        if (mSuggestions.getPaddingBottom() != bottom) {
            mSuggestions.setPadding(mSuggestions.getPaddingLeft(), mSuggestions.getPaddingTop(),
                    mSuggestions.getPaddingRight(), bottom);
        }
    }

    /** MEETUBE(search chips): {label, filter flag}; All is no flag. */
    private static final int[][] CHIPS = {
            {R.string.mobile_search_filter_all, 0},
            {R.string.mobile_search_filter_videos, SearchOptions.TYPE_VIDEO},
            {R.string.mobile_search_filter_shorts, SearchOptions.TYPE_SHORTS},
            {R.string.mobile_search_filter_live, SearchOptions.FEATURE_LIVE},
            {R.string.mobile_search_filter_recent, SearchOptions.UPLOAD_DATE_THIS_WEEK}};
    /** The flags a chip replaces with its own: every type, Live and every upload date. */
    private static final int CHIP_FLAGS = SearchOptions.TYPE_VIDEO | SearchOptions.TYPE_SHORTS
            | SearchOptions.TYPE_CHANNEL | SearchOptions.TYPE_PLAYLIST | SearchOptions.TYPE_MOVIE
            | SearchOptions.FEATURE_LIVE | SearchOptions.UPLOAD_DATE_TODAY | SearchOptions.UPLOAD_DATE_THIS_WEEK
            | SearchOptions.UPLOAD_DATE_THIS_MONTH | SearchOptions.UPLOAD_DATE_THIS_YEAR;
    private android.widget.LinearLayout mChips;
    /** {@link #CHIPS}, less Shorts when Settings > Advanced turned Shorts off. */
    private int[][] mChipSet = CHIPS;
    private com.newtube.mobile.ui.common.GlassChipTrack mChipTrack;

    private boolean segmentChips() {
        return com.newtube.mobile.ui.common.Glass.chipStyle(this) == com.newtube.mobile.ui.common.Glass.CHIPS_SEGMENT;
    }

    private void pickChip(int flag) {
        int options = (mPresenter.getSearchOptions() & ~CHIP_FLAGS) | flag;
        if (options != mPresenter.getSearchOptions()) {
            mPresenter.setSearchOptions(options);
        }
        syncChips();
    }

    /**
     * MEETUBE(search chips): YouTube's chip row over the results. A chip is a one-tap filter: it
     * searches again with its flag in place of the other chips' (Duration, Prioritize and Features
     * from the dialog stay). Picked in the dialog, a mix no chip names leaves none picked.
     */
    private void setupChips() {
        mChips = findViewById(R.id.mobile_search_chips);
        com.newtube.mobile.ui.common.GlassSource results = findViewById(R.id.mobile_search_chips_source);
        // MEETUBE(glass segmented): the same filters as one glass segment (Settings > Customization > Chips style).
        mChipTrack = findViewById(R.id.mobile_search_chip_track);
        mChipTrack.setGlassSource(results);
        com.newtube.mobile.ui.common.GlassView frost = findViewById(R.id.mobile_search_frost);
        // A progressive blur from the status bar down: one light blur pass (the pills no longer blur
        // on their own), a thin tint so the blur shows, and a page-colour fade (dark or light) that is
        // strongest under the status bar and gone below the chips. The glass fades out at its bottom.
        int page = androidx.core.content.ContextCompat.getColor(this,
                com.liskovsoft.smartyoutubetv2.tv.R.color.mobile_color_background) & 0xFFFFFF;
        frost.setTint(page | 0x33000000);
        frost.setBlur(16f);
        frost.setForeground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {page | 0xD9000000, page | 0x66000000, page}));
        com.newtube.mobile.ui.common.Glass.blur(frost, results);
        if (ShortsFilter.off(this)) {
            java.util.List<int[]> kept = new java.util.ArrayList<>();
            for (int[] entry : CHIPS) {
                if (entry[1] != SearchOptions.TYPE_SHORTS) kept.add(entry);
            }
            mChipSet = kept.toArray(new int[0][]);
        }
        java.util.List<CharSequence> labels = new java.util.ArrayList<>();
        for (int[] entry : mChipSet) {
            labels.add(getString(entry[0]));
        }
        mChipTrack.setChips(labels);
        mChipTrack.setOnPicked(index -> pickChip(mChipSet[index][1]));
        for (int[] entry : mChipSet) {
            ComposeSearchChipView chip = (ComposeSearchChipView)
                    getLayoutInflater().inflate(R.layout.mobile_search_chip, mChips, false);
            chip.setText(entry[0]);
            // MEETUBE(glass): frosted results under each chip, as the Home feed strip's pills.
            com.newtube.mobile.ui.common.GlassDrawable.applyPage(chip, results, 0);
            chip.setTag(R.id.mobile_search_chips, chip.getBackground());
            int flag = entry[1];
            chip.setOnClickListener(v -> pickChip(flag));
            mChips.addView(chip);
        }
    }

    private void syncChips() {
        int picked = mPresenter.getSearchOptions() & CHIP_FLAGS;
        int pickedIndex = -1;
        for (int i = 0; i < mChipSet.length; i++) {
            if (mChipSet[i][1] == picked) {
                pickedIndex = i;
            }
        }
        mChipTrack.setSelected(pickedIndex);
        boolean segment = segmentChips();
        View pills = (View) mChips.getParent();
        if (pills.getVisibility() == View.VISIBLE || mChipTrack.getVisibility() == View.VISIBLE) {
            pills.setVisibility(segment ? View.GONE : View.VISIBLE);
            mChipTrack.setVisibility(segment ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < mChipSet.length; i++) {
            // The picked chip is a solid light pill (FeedStrip's), the rest are glass.
            ComposeSearchChipView chip = (ComposeSearchChipView) mChips.getChildAt(i);
            boolean selected = mChipSet[i][1] == picked;
            chip.setSelectedState(selected);
            if (selected) {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(18 * getResources().getDisplayMetrics().density);
                bg.setColor(com.newtube.mobile.ui.common.GlassDrawable.pickedPill(this));
                chip.setBackground(bg);
            } else {
                chip.setBackground((android.graphics.drawable.Drawable) chip.getTag(R.id.mobile_search_chips));
            }
            chip.setTextColor(selected ? com.newtube.mobile.ui.common.GlassDrawable.pickedInk(this)
                    : com.newtube.mobile.ui.common.GlassDrawable.pageInk(this));
        }
    }

    private void setupSuggestions() {
        mTagAdapter = new SearchTagAdapter(this::onTagClicked, this::onTagLongClicked, this::onTagInserted);
        mSuggestions.setAdapter(mTagAdapter);
    }

    private void setupGrid() {
        mLayoutManager = new GridLayoutManager(this, computeSpanCount());
        mAdapter = new VideoCardAdapter(this::onVideoClicked, this::onVideoLongClicked).showAvatars()
                .setListRows(com.newtube.mobile.ui.browse.HomeLayout.isVideoList(this, com.newtube.mobile.ui.browse.HomeLayout.PAGE_SEARCH))
                .setGridCards(com.newtube.mobile.ui.browse.HomeLayout.layoutOf(this, com.newtube.mobile.ui.browse.HomeLayout.PAGE_SEARCH) == com.newtube.mobile.ui.browse.HomeLayout.GRID);

        // Channel results render as full-width rows even when landscape/tablet uses 2+ columns.
        // MEETUBE(shorts): every column is two spans wide, so Shorts sit two to a column.
        mLayoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                if (mAdapter.isFullSpan(position)) {
                    return mLayoutManager.getSpanCount();
                }
                return mAdapter.isShort(position) ? mGridFactor : 2;
            }
        });

        mGrid.setHasFixedSize(true);
        mGrid.setItemViewCacheSize(8);
        mGrid.setLayoutManager(mLayoutManager);
        mGrid.setAdapter(mAdapter);
        View mini = findViewById(R.id.mobile_mini_player);
        mPreview = com.newtube.mobile.ui.browse.HomePreview.attach(mGrid,
                () -> com.newtube.mobile.ui.browse.HomePreview.feedMode(this),
                () -> getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                        && mGrid.getVisibility() == View.VISIBLE
                        && (mSuggestions == null || mSuggestions.getVisibility() != View.VISIBLE)
                        && (mini == null || mini.getVisibility() != View.VISIBLE));
        // Next cards' thumbnails decoded before they scroll in (no grey card + fade on a fling).
        com.newtube.mobile.ui.common.FeedThumbnailPreloader.attach(mGrid, mAdapter);
        mGrid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // dy == 0: a layout pass changed the visible range, not the user.
                maybeTriggerPagination(dy != 0);
                showMoreSpinner();
            }
        });
    }

    private void setupSearchInput() {
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                syncClearButton();
                if (!mSuppressTextWatcher) {
                    // NEWTUBE(page-load-errors): the "No results for ..." / offline state speaks for
                    // the SUBMITTED query; once the text is edited it would be about the wrong one
                    // (and it showed through an empty suggestion list).
                    mSearchMessage.setVisibility(View.GONE);
                    // Debounce typed text (one suggest call per keystroke burst, not per key);
                    // an emptied field switches to history immediately - that transition is
                    // the visible one, and stale in-flight suggestions are generation-gated.
                    mSearchInput.removeCallbacks(mSuggestReload);
                    if (TextUtils.isEmpty(s)) {
                        loadSearchTags("");
                    } else {
                        mSearchInput.postDelayed(mSuggestReload, SUGGEST_DEBOUNCE_MS);
                    }
                }
            }
        });

        mSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            int keyCode = event != null ? event.getKeyCode() : KeyEvent.KEYCODE_UNKNOWN;
            int keyAction = event != null ? event.getAction() : -1;
            if (isSearchSubmission(actionId, keyCode, keyAction)) {
                submitSearch(mSearchInput.getText().toString(),
                        actionId == EditorInfo.IME_ACTION_SEARCH ? "ime-search" : "editor-enter");
                return true;
            }
            return false;
        });

        // Some hardware keyboards and Android/ADB input paths deliver Enter only through OnKey
        // (IME action is NULL); consume ACTION_UP so a DOWN+UP pair cannot submit twice.
        mSearchInput.setOnKeyListener((v, keyCode, event) -> {
            if (isSearchSubmission(EditorInfo.IME_NULL, keyCode, event.getAction())) {
                submitSearch(mSearchInput.getText().toString(), "raw-enter");
                return true;
            }
            return false;
        });

        // Tapping back into the field re-opens the suggestion overlay: history when the
        // field is empty, live suggestions for the current text otherwise (YouTube-style).
        mSearchInput.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                loadSearchTags(getSearchText());
            }
            showNavPill();
        });
    }

    // ---------------------------------------------------------------------------------
    // Tag suggestions
    // ---------------------------------------------------------------------------------

    private void loadSearchTags(String query) {
        if (mTagsProvider == null) {
            return;
        }

        // Empty query → the suggest endpoint returns the user's search HISTORY (clock rows);
        // typed query → live suggestions (magnifier rows). The Tag model has no origin flag,
        // so the mode is decided by what we asked for.
        final boolean historyMode = TextUtils.isEmpty(query);
        final int generation = ++mSuggestGeneration;

        mTagsProvider.search(query, results -> runOnUiThread(() -> {
            if (generation != mSuggestGeneration) {
                return; // a newer request is in flight/rendered - this response is stale
            }
            mTagAdapter.setHistoryMode(historyMode);
            mTagAdapter.setTags(results);
            // Only surface the overlay while the user is actually editing the query — a slow
            // suggest response must not cover results that were submitted in the meantime.
            mSuggestions.setVisibility(mTagAdapter.isEmpty() || !mSearchInput.hasFocus()
                    ? View.GONE : View.VISIBLE);
        }));
    }

    private void onTagClicked(Tag tag) {
        if (tag == null || tag.tag == null) {
            return;
        }
        setQueryText(tag.tag);
        submitSearch(tag.tag);
    }

    /** NW arrow on a row: put the text into the field for refinement, don't search yet. */
    private void onTagInserted(Tag tag) {
        if (tag == null || tag.tag == null) {
            return;
        }
        setQueryText(tag.tag);
        loadSearchTags(tag.tag); // setQueryText suppresses the watcher; refresh suggestions manually
    }

    private boolean onTagLongClicked(Tag tag) {
        if (mPresenter == null || tag == null) {
            return false;
        }
        mPresenter.onTagLongClicked(tag);
        return true;
    }

    // ---------------------------------------------------------------------------------
    // Search submission
    // ---------------------------------------------------------------------------------

    /** Sets the field text without re-triggering the tag suggestion query. */
    private void setQueryText(String text) {
        mSuppressTextWatcher = true;
        mSearchInput.setText(text);
        if (text != null) {
            mSearchInput.setSelection(text.length());
        }
        mSuppressTextWatcher = false;
        // The watcher still ran (suppressed branch skips only the tag reload) but keep this
        // explicit: the clear button mirrors "field has text".
        syncClearButton();
    }

    private void syncClearButton() {
        if (mClearButton != null) {
            mClearButton.setVisibility(TextUtils.isEmpty(mSearchInput.getText()) ? View.GONE : View.VISIBLE);
        }
    }

    /** A video, playlist or channel link on a host the link router takes, with or without its https://; else null. */
    @Nullable
    static android.net.Uri youTubeLink(String text) {
        if (text.contains(" ")) return null;
        android.net.Uri uri = android.net.Uri.parse(text.contains("://") ? text : "https://" + text);
        String host = uri.getHost() != null ? uri.getHost().toLowerCase(java.util.Locale.ROOT) : "";
        boolean youTube = host.equals("youtu.be") || host.equals("youtube.com") || host.equals("www.youtube.com")
                || host.equals("m.youtube.com") || host.equals("music.youtube.com");
        String path = uri.getPath();
        return youTube && path != null && path.length() > 1 ? uri.buildUpon().scheme("https").authority(host).build() : null;
    }

    private void submitSearch(String query) {
        submitSearch(query, "ui");
    }

    private void submitSearch(String query, String source) {
        String normalized = query != null ? query.trim() : "";
        if (mPresenter == null || TextUtils.isEmpty(normalized)) {
            NetPath.log("search-submit ignored source=" + source + " reason="
                    + (mPresenter == null ? "presenter-null" : "empty"));
            return;
        }

        // MEETUBE(issue #425): a pasted YouTube link opens what it points to, the way a shared link does
        android.net.Uri link = youTubeLink(normalized);
        if (link != null) {
            NetPath.log("search-submit link source=" + source);
            hideKeyboard();
            startActivity(new Intent(Intent.ACTION_VIEW, link)
                    .setComponent(new android.content.ComponentName(this, "com.liskovsoft.smartyoutubetv2.tv.ui.main.IntentRouterActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }

        long now = android.os.SystemClock.uptimeMillis();
        if (normalized.equals(mLastSubmitText) && now - mLastSubmitAtMs < 750) {
            NetPath.log("search-submit deduped source=" + source
                    + " chars=" + normalized.length());
            return;
        }
        mLastSubmitAtMs = now;
        mLastSubmitText = normalized;
        int sequence = ++mSubmitSequence;
        NetPath.log("search-submit sid=" + sequence + " source=" + source
                + " chars=" + normalized.length()
                + " hadFocus=" + (mSearchInput.hasFocus() ? "y" : "n"));

        mSubmittedQuery = normalized;
        sKeptQuery = normalized;
        mPendingFailure = -1;
        mSearchMessage.setVisibility(View.GONE);
        dismissSuggestions();
        mTagAdapter.clearTags();
        (segmentChips() ? mChipTrack : (View) mChips.getParent()).setVisibility(View.VISIBLE);
        syncChips();
        mPresenter.onSearch(normalized);
    }

    /** Pure submission predicate kept package-visible for the hardware/IME regression test. */
    static boolean isSearchSubmission(int actionId, int keyCode, int keyAction) {
        boolean imeAction = actionId == EditorInfo.IME_ACTION_SEARCH
                || actionId == EditorInfo.IME_ACTION_DONE
                || actionId == EditorInfo.IME_ACTION_GO
                || actionId == EditorInfo.IME_ACTION_SEND;
        boolean enterReleased = keyCode == KeyEvent.KEYCODE_ENTER
                && keyAction == KeyEvent.ACTION_UP;
        return imeAction || enterReleased;
    }

    // ---------------------------------------------------------------------------------
    // Results grid callbacks
    // ---------------------------------------------------------------------------------

    private void onVideoClicked(Video video) {
        if (mPresenter == null) {
            return;
        }
        if (sAddPlaylistId != null && video.hasVideo()) {
            addToPlaylist(video);
            return;
        }
        mPresenter.onVideoItemSelected(video);
        if (video.belongsToShorts()) {
            queueShorts(video);
        }
        if (mPreview != null) {
            mPreview.continueInto(video);
        }
        mPresenter.onVideoItemClicked(video);
    }

    /**
     * MEETUBE(shorts): a short opens the vertical player with every short this search has
     * received as its queue - the grid shows only a few - so a swipe walks on through them.
     */
    private void queueShorts(Video tapped) {
        ShortsFilter.queueAround(new ArrayList<>(mSearchShorts.values()), tapped);
    }

    /** MEETUBE(shorts): new results' shorts join the end of this search's Shorts queue, if it plays. */
    private void extendShortsQueue(List<Video> added) {
        List<Video> queue = Playlist.instance().getAll();
        if (added.isEmpty() || queue.isEmpty() || !mSearchShorts.containsValue(queue.get(queue.size() - 1))) {
            return;
        }
        List<Video> more = new ArrayList<>(added);
        more.removeAll(queue);
        Playlist.instance().addAll(more);
    }

    /**
     * MEETUBE(shorts, #11): Shorts in search results, the way YouTube's app lays them out: a group's
     * shorts gather into one block of two-column tall cards where its first short was, at most
     * {@link #SHORTS_PER_BLOCK} of them (all of them when the Shorts type filter is on). Every
     * short is kept for the player's queue. A tile that only opens a Shorts tab is still dropped.
     */
    private List<Video> withShortsBlock(List<Video> videos) {
        if (videos == null) {
            return null;
        }
        boolean shortsOnly = mPresenter != null
                && (mPresenter.getSearchOptions() & SearchOptions.TYPE_SHORTS) != 0;
        List<Video> result = new ArrayList<>(videos.size());
        List<Video> shorts = new ArrayList<>();
        List<Video> added = new ArrayList<>();
        int blockAt = -1;
        for (Video video : videos) {
            if (ShortsFilter.off(this) && ShortsFilter.isShort(video)) {
                continue; // MEETUBE(shorts off)
            }
            if (video.isMusic && com.newtube.mobile.PhoneOnlyPrefs.hidesMusic(this)) {
                continue; // MEETUBE(issue #482): Music videos off
            }
            if (video.isShorts && video.hasVideo()) {
                video.markShorts();
                if (mSearchShorts.putIfAbsent(video.videoId, video) == null) {
                    added.add(video);
                }
                if (blockAt < 0) {
                    blockAt = result.size();
                }
                shorts.add(video);
            } else if (!ShortsFilter.isShort(video)) {
                result.add(video);
            }
        }
        int shown = shortsOnly ? shorts.size() : Math.min(SHORTS_PER_BLOCK, shorts.size() / 2 * 2);
        if (shown > 0) {
            result.addAll(blockAt, shorts.subList(0, shown));
        }
        extendShortsQueue(added);
        return result;
    }

    private boolean onVideoLongClicked(Video video) {
        if (mPresenter == null) {
            return false;
        }
        mPresenter.onVideoItemLongClicked(video);
        return true;
    }

    /** The next page still loading once the results are scrolled to their end: a spinner there, as nothing else moves. */
    private void showMoreSpinner() {
        boolean atEnd = mLoading && !mVideos.isEmpty() && !mGrid.canScrollVertically(1);
        findViewById(R.id.mobile_search_more_progress).setVisibility(atEnd ? View.VISIBLE : View.GONE);
    }

    private void maybeTriggerPagination(boolean userScroll) {
        if (mVideos.isEmpty() || mPresenter == null) {
            return;
        }

        int lastVisible = mLayoutManager.findLastVisibleItemPosition();
        int itemCount = mAdapter.getItemCount();

        if (lastVisible == RecyclerView.NO_POSITION || itemCount == 0) {
            return;
        }

        if (lastVisible >= itemCount - SCROLL_END_THRESHOLD_ITEMS && itemCount != mLastPaginationTriggerCount) {
            // NEWTUBE(search-more): continue the main results, not the group of the last card.
            // The last cards usually belong to a trailing shelf ("Over 20 minutes", 9 videos, no
            // next page), and asking for ITS next page failed, so search never loaded more.
            VideoGroup more = firstGroupWithMore();
            if (more == null) {
                return; // the results have ended
            }
            if (userScroll) {
                mTopUp.onUserAction(mVideos.size()); // NEWTUBE(shorts): the user asked for more
            } else if (!mTopUp.takeAutomatic(true)) {
                return; // a layout pass, not the user: only within the top-up budget
            }
            mLastPaginationTriggerCount = itemCount;
            mPresenter.onScrollEnd(lastOf(more));
        }
    }

    /** The first result group that still has a next page - the main results come first. */
    private VideoGroup firstGroupWithMore() {
        for (VideoGroup group : mResultGroups) {
            if (group.getNextPageKey() != null && !group.isEmpty()) {
                return group;
            }
        }
        return null;
    }

    private static Video lastOf(VideoGroup group) {
        List<Video> videos = group.getVideos();
        return videos.get(videos.size() - 1);
    }

    /**
     * NEWTUBE(shorts): called when loading stops (the spinner goes off). With its Shorts dropped
     * the list may be too short to scroll, and then nothing would ever ask for the next page
     * ("shorts funny" kept 1 video of 135): fetch it now - only right after a page of this query
     * landed (not after a cancel or a failure) and within {@link FilteredPageTopUp}'s budget.
     * Returns whether a page was asked for.
     */
    private boolean topUpIfShort() {
        if (mPresenter == null || mTornDown || isFinishing() || isDestroyed()) {
            return false;
        }

        VideoGroup next = firstGroupWithMore();
        if (!mTopUp.take(mVideos.size(), next != null)) {
            return false;
        }

        NetPath.log("search-topup sid=" + mSubmitSequence + " page=" + mTopUp.pages()
                + " results=" + mVideos.size() + " group=" + mResultGroups.indexOf(next));
        mPresenter.onScrollEnd(lastOf(next));
        return true;
    }

    private static boolean containsSame(List<VideoGroup> groups, VideoGroup group) {
        for (VideoGroup item : groups) {
            if (item == group) {
                return true;
            }
        }
        return false;
    }

    /** Issue #575: Grid doubles the spans; a short keeps its size, a video card halves. */
    private int mGridFactor = 1;

    private int computeSpanCount() {
        mGridFactor = com.newtube.mobile.ui.browse.HomeLayout.gridFactor(this, com.newtube.mobile.ui.browse.HomeLayout.PAGE_SEARCH);
        return 2 * mGridFactor * com.newtube.mobile.ui.common.MobileGrid.computeSpanCount(this);
    }

    // ---------------------------------------------------------------------------------
    // Keyboard helpers
    // ---------------------------------------------------------------------------------

    private void showKeyboard() {
        mSearchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(mSearchInput, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(mSearchInput.getWindowToken(), 0);
        }
    }

    // ---------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        // MEETUBE(issue #471): the background effect behind the results, unless it's on Home only.
        boolean effect = !com.newtube.mobile.ui.common.HomeEffect.homeOnly(this)
                && com.newtube.mobile.ui.common.HomeEffect.running(this);
        ((com.newtube.mobile.ui.common.GlassSource) findViewById(R.id.mobile_search_chips_source)).setSeeThrough(effect);
        ((com.newtube.mobile.ui.common.HomeEffect) findViewById(R.id.mobile_search_effect)).setHome(effect);

        if (mPresenter != null) {
            mPresenter.onViewResumed();
        }
        if (mSearchInput != null) { // MEETUBE(playlist page): say which playlist a tap adds to
            mSearchInput.setHint(sAddPlaylistId != null
                    ? getString(R.string.mobile_playlist_add_hint, sAddPlaylistTitle) : getString(R.string.mobile_search_hint));
        }
        // Last-resumed host wins: a video opened from these results minimizes back onto them.
        MiniPlayerBridge.registerMiniHost(this);
        if (mMiniPlayer != null) {
            mMiniPlayer.sync(false);
        }
        if (mPreview != null) {
            mPreview.schedule();
        }
    }

    private void addToPlaylist(Video video) {
        String playlistId = sAddPlaylistId;
        String title = sAddPlaylistTitle;
        com.liskovsoft.sharedutils.rx.RxHelper.execute(
                com.liskovsoft.youtubeapi.service.YouTubeMediaItemService.instance().addToPlaylistObserve(playlistId, video.videoId),
                error -> com.newtube.mobile.ui.common.MobileSnackbar.show(this, R.string.feedback_failed),
                () -> {
                    sAddedTo = playlistId;
                    com.newtube.mobile.ui.common.MobileSnackbar.show(this, getString(R.string.added_to, title));
                });
    }

    @Override
    protected void onPause() {
        if (isFinishing()) {
            sAddPlaylistId = null; // add mode lasts as long as this search screen
            sAddPlaylistTitle = null;
        }
        // Free the mini bar's video surface whenever this screen leaves the foreground - the
        // playback activity may be about to re-claim it (expand / new video).
        // NEWTUBE(motion): a docked card stays up frozen until the player covers it.
        if (mMiniPlayer != null) {
            mMiniPlayer.onHostPause();
        }
        if (mPreview != null) {
            mPreview.stop();
        }
        super.onPause();

        if (mPresenter != null) {
            mPresenter.onViewPaused();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mMiniPlayer != null) {
            mMiniPlayer.onHostStop();
        }
    }

    @Override
    protected void onDestroy() {
        MiniPlayerBridge.unregisterMiniHost(this);
        mTornDown = true; // NEWTUBE(shorts): the teardown's spinner-off must not page on
        if (mPreview != null) {
            mPreview.release();
        }

        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onViewDestroyed();
        }
        sKeptPage = sKeptQuery != null && sKeptQuery.equals(mSubmittedQuery) && !mVideos.isEmpty()
                ? new Object[] {sKeptQuery, new ArrayList<>(mVideos), new ArrayList<>(mResultGroups),
                        new java.util.LinkedHashMap<>(mSearchShorts), mLayoutManager.onSaveInstanceState()}
                : null;

        super.onDestroy();
    }

    @Override
    public boolean prepareMiniPlayerForHandoff(Runnable onDrawn) {
        return mMiniPlayer != null && mMiniPlayer.prepareForHandoff(onDrawn);
    }

    @Override
    public void syncMiniCard() {
        if (mMiniPlayer != null) mMiniPlayer.sync(false);
    }

    @Override
    public Class<?> getMiniHostViewClass() {
        return SearchView.class;
    }

    @Override
    public int getMiniCardBottomOffsetPx() {
        // Overlay card (mobile_mini_player_overlay.xml): its 12dp margin, the morph's own, or clear of
        // the nav pill (setupNavPill). Flush, the swipe-down aimed the video under the pill and it
        // jumped up on landing.
        View card = findViewById(R.id.mobile_mini_player);
        int margin = ((android.view.ViewGroup.MarginLayoutParams) card.getLayoutParams()).bottomMargin;
        // MEETUBE(issue #125): lower by the card's home offset while a scroll has the nav away.
        float homeY = mMiniPlayer != null ? mMiniPlayer.homeY() : 0f;
        return Math.max(0, margin - Math.round(12 * getResources().getDisplayMetrics().density + homeY));
    }

    // NOTE: back normally flows OnBackPressedDispatcher -> MobileActivity.finish() ->
    // finishReally() below, which is the single place SearchPresenter.onFinish() is invoked.
    // (Previously it was also called here on back, so onFinish() ran twice per back press.)
    // The only local back handling: when the suggestion overlay covers existing RESULTS,
    // the first back dismisses the overlay instead of leaving the screen (YouTube-style).
    /** The suggestions are over a search's results: Back puts them away first. */
    private boolean coversResults() {
        return mSuggestions.getVisibility() == View.VISIBLE && !mVideos.isEmpty();
    }

    private void handleBack() {
        if (coversResults()) {
            dismissSuggestions();
            return;
        }
        sKeptQuery = null; // closed by hand
        finish();
    }

    private void dismissSuggestions() {
        mSearchInput.removeCallbacks(mSuggestReload); // a pending suggest reload is moot now
        mSuggestGeneration++;                         // and any in-flight response is stale
        hideKeyboard();
        clearSearchFocus(mSearchInput, findViewById(R.id.mobile_search_root));
        mSuggestions.setVisibility(View.GONE);
    }

    static void clearSearchFocus(EditText input, View root) {
        // Before Android 9, clearFocus in touch mode may refocus the first eligible view (this
        // input) right away, which asks for fresh suggestions over the results.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && input.isInTouchMode() && input.hasFocus()) {
            root.setFocusableInTouchMode(true);
            if (root.requestFocus()) {
                return;
            }
        }
        input.clearFocus();
    }

    /**
     * MEETUBE(search kept): the last search, until it is closed by hand (Back, or the clear
     * button) or the app's process ends. Leaving Search through the nav bar keeps it, and Search
     * opened again without a query of its own runs it again.
     */
    @Nullable
    private static String sKeptQuery;
    /** The kept search's pages and scroll spot, so it comes back as it was left instead of loading again. */
    @Nullable
    private static Object[] sKeptPage;

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (mLayoutManager != null) {
            mLayoutManager.setSpanCount(
                    2 * mGridFactor * com.newtube.mobile.ui.common.MobileGrid.computeSpanCount(newConfig));
            if (mAdapter != null && !mVideos.isEmpty()) {
                mAdapter.submitList(gridItems()); // one column: two-up blocks; wider: Shorts rows
            }
        }
    }

    /**
     * MEETUBE(issue #265): what the grid shows. In one column a block of shorts sits two to a row;
     * in a wider grid (sideways, tablets) the half-column tiles fell in beside videos, one video and
     * two shorts to a row, so there each run of shorts becomes one full-width Shorts row (Home's
     * shelf). With the Shorts filter on, everything is a short: the plain grid stays.
     */
    private List<Video> gridItems() {
        List<Video> items = new ArrayList<>(mVideos);
        boolean shortsOnly = mPresenter != null
                && (mPresenter.getSearchOptions() & SearchOptions.TYPE_SHORTS) != 0;
        if (mLayoutManager == null || mLayoutManager.getSpanCount() <= 2 * mGridFactor || shortsOnly) {
            return items;
        }
        List<Video> result = new ArrayList<>(items.size());
        List<Video> run = new ArrayList<>();
        for (int i = 0; i <= items.size(); i++) {
            Video video = i < items.size() ? items.get(i) : null;
            if (video != null && video.belongsToShorts() && video.shortsShelf == null) {
                run.add(video);
                continue;
            }
            if (!run.isEmpty()) {
                Video shelf = run.get(0).copy(); // equal to its first short, so a new page keeps the row
                shelf.isShorts = true;
                shelf.shortsShelf = new ArrayList<>(run);
                result.add(shelf);
                run.clear();
            }
            if (video != null) {
                result.add(video);
            }
        }
        return result;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_VOICE && resultCode == RESULT_OK && data != null) {
            List<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                String spoken = results.get(0);
                setQueryText(spoken);
                submitSearch(spoken);
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // SearchView
    // ---------------------------------------------------------------------------------

    @Override
    public void updateSearch(VideoGroup group) {
        if (group == null) {
            return;
        }

        runOnUiThread(() -> {
            if (mFrostOut != null) {
                mFrostOut.end(); // results came before the old ones finished leaving: they go now
            }
            int incoming = group.getVideos() != null ? group.getVideos().size() : 0;
            if (isHistoryShelf(group)) {
                NetPath.log("search-results sid=" + mSubmitSequence + " history shelf dropped in=" + incoming);
                return;
            }
            List<Video> shown = withShortsBlock(group.getVideos()); // MEETUBE(shorts)
            int shortsHidden = incoming - (shown != null ? shown.size() : 0);
            if (group.getAction() != VideoGroup.ACTION_REMOVE && group.getAction() != VideoGroup.ACTION_SYNC) {
                if (!mGenerations.accept(group)) {
                    // NEWTUBE(shorts): a page of an earlier query, landing after this one began.
                    NetPath.log("search-results sid=" + mSubmitSequence + " stale page dropped");
                    return;
                }
                if (group.getAction() == VideoGroup.ACTION_REPLACE) {
                    mResultGroups.clear();
                }
                if (!containsSame(mResultGroups, group)) {
                    mResultGroups.add(group);
                }
                mTopUp.onPageLanded(shortsHidden);
            }
            switch (group.getAction()) {
                case VideoGroup.ACTION_REPLACE:
                    mVideos.clear();
                    mVideos.addAll(hoistChannels(shown));
                    break;
                case VideoGroup.ACTION_PREPEND:
                    mVideos.addAll(0, shown);
                    break;
                case VideoGroup.ACTION_REMOVE:
                    mVideos.removeAll(group.getVideos());
                    break;
                case VideoGroup.ACTION_SYNC:
                    syncVideos(group.getVideos());
                    // NEWTUBE(#45): a SYNC item was mutated in place (Original titles, DeArrow),
                    // so submitList() sees the same objects and never rebinds - rebind it here.
                    mAdapter.refreshItems(group.getVideos());
                    break;
                case VideoGroup.ACTION_APPEND:
                default:
                    // The FIRST page after clearSearch() arrives as a plain APPEND — that's
                    // where the channel top-pick lives, so hoist there too. Continuation
                    // pages (mVideos non-empty) keep API order.
                    appendNew(mVideos.isEmpty() ? hoistChannels(shown) : shown);
                    break;
            }

            mLastPaginationTriggerCount = -1; // allow pagination to fire again at the new size
            mAdapter.submitList(gridItems());
            NetPath.log("search-results sid=" + mSubmitSequence
                    + " action=" + group.getAction() + " incoming=" + incoming
                    + " shortsHidden=" + shortsHidden + " total=" + mVideos.size());
            if (!mVideos.isEmpty()) {
                mSearchMessage.setVisibility(View.GONE);
                setSkeletonVisible(false);
                if (mBuzzedSequence != mSubmitSequence) {
                    mBuzzedSequence = mSubmitSequence; // once per search, not per page scrolled in
                    com.newtube.mobile.ui.common.Haptics.loaded(mSkeleton);
                }
            }
        });
    }

    /**
     * MEETUBE(issue #644): signed in, results come with a "Previously watched" shelf: the account's
     * history, most of it nothing to do with the query (Rick Astley under "arijit singh"). The TV
     * shows it as its own titled row; the phone's one list made it look like results. Known by every
     * card being watched (its title is translated); the results shelf before it is never all watched.
     */
    private boolean isHistoryShelf(VideoGroup group) {
        if (group.getAction() == VideoGroup.ACTION_REMOVE || group.getAction() == VideoGroup.ACTION_SYNC
                || mVideos.isEmpty() || group.getVideos() == null || group.getVideos().isEmpty()) {
            return false;
        }
        for (Video video : group.getVideos()) {
            if (video.percentWatched <= 0) {
                return false;
            }
        }
        return true;
    }

    private void appendNew(List<Video> videos) {
        for (Video video : videos) {
            if (!mVideos.contains(video)) {
                mVideos.add(video);
            }
        }
    }

    /**
     * YouTube pins the matching channel above the videos when a query clearly names a
     * channel; the API expresses that by ranking a channel item near the top of the FIRST
     * results page. Honor it: channel rows found in the page's top slice move to the very
     * top (stable order otherwise). Channels ranked deep in the page stay inline — that's
     * the API saying the match wasn't clear.
     */
    private static List<Video> hoistChannels(List<Video> videos) {
        final int topSlice = 10;

        List<Video> channels = new ArrayList<>(2);
        List<Video> rest = new ArrayList<>(videos.size());
        int index = 0;
        for (Video video : videos) {
            // isPlaylistAsChannel: playlist results share the channel item shape (null videoId
            // + browse channelId) but must stay inline as cards, never hoisted as a channel pick.
            if (video != null && video.isChannel() && !video.isPlaylistAsChannel() && index < topSlice) {
                channels.add(video);
            } else {
                rest.add(video);
            }
            index++;
        }

        if (channels.isEmpty()) {
            return videos;
        }

        channels.addAll(rest);
        return channels;
    }

    private void syncVideos(List<Video> videos) {
        for (Video video : videos) {
            int idx = mVideos.indexOf(video);
            if (idx >= 0) {
                mVideos.set(idx, video);
            }
        }
    }

    /**
     * NEWTUBE(motion): the results' loading state - card ghosts under a shimmer where a spinner
     * used to sit, only while the list is empty (a next page loads silently below the rows). They
     * fade out over the first results, and go at once when none come (the message takes over).
     */
    private void setSkeletonVisible(boolean visible) {
        if (visible) {
            mSkeletonShows++;
            mSkeleton.animate().cancel();
            mSkeleton.setAlpha(1f);
            mSkeleton.setVisibility(View.VISIBLE);
            return;
        }
        if (mSkeleton.getVisibility() != View.VISIBLE) {
            mGrid.setAlpha(1f); // no reveal to bring back a grid left at 0 by frostOutResults
            return;
        }
        mSkeleton.animate().cancel();
        if (mVideos.isEmpty()) {
            mSkeleton.setVisibility(View.GONE);
            return;
        }
        int shows = mSkeletonShows;
        if (mRevealedShow == shows) {
            return; // results come in several pages; a later one restarted the rise mid-way (a blink)
        }
        mRevealedShow = shows;
        SkeletonReveal.fadeOverCards(mSkeleton, mGrid, () -> shows == mSkeletonShows, () -> {
            mSkeleton.setVisibility(View.GONE);
            mSkeleton.setAlpha(1f);
        });
    }

    @androidx.annotation.Nullable
    private android.animation.ValueAnimator mFrostOut;

    /**
     * The results a pill or a new query replaces blur and fade out (Android 12+; a cut before), the
     * skeleton fading in over them; emptied at once, they vanished under it in one frame. The grid is
     * left at alpha 0 for the next results' reveal, which brings it back.
     */
    private void frostOutResults() {
        if (mFrostOut != null) {
            mFrostOut.end();
        }
        if (android.os.Build.VERSION.SDK_INT < 31 || mGrid.getChildCount() == 0 || !mGrid.isShown()) {
            mAdapter.submitList(new ArrayList<>());
            return;
        }
        float radius = 12 * getResources().getDisplayMetrics().density;
        android.animation.ValueAnimator out = android.animation.ValueAnimator.ofFloat(0f, 1f);
        out.setDuration(200);
        out.setInterpolator(com.newtube.mobile.ui.common.Motion.STANDARD);
        out.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            float r = f * radius;
            mGrid.setAlpha(1f - f);
            mGrid.setRenderEffect(r < 0.5f ? null : android.graphics.RenderEffect.createBlurEffect(
                    r, r, android.graphics.Shader.TileMode.DECAL));
            if (mSkeleton.getVisibility() == View.VISIBLE) {
                mSkeleton.setAlpha(f);
            }
        });
        out.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (mFrostOut != animation) {
                    return;
                }
                mFrostOut = null;
                mGrid.setAlpha(0f);
                mGrid.setRenderEffect(null);
                if (mSkeleton.getVisibility() == View.VISIBLE) {
                    mSkeleton.setAlpha(1f);
                }
                mAdapter.submitList(new ArrayList<>());
            }
        });
        mFrostOut = out;
        out.start();
    }

    /** Counts skeleton shows, so a reveal waiting for its results yields to a newer search. */
    private int mSkeletonShows;
    /** The skeleton show whose cards already started rising, so it reveals once. */
    private int mRevealedShow = -1;

    @Override
    public void clearSearch() {
        runOnUiThread(() -> {
            mVideos.clear();
            mSearchShorts.clear();
            mLastPaginationTriggerCount = -1;
            mResultGroups.clear();
            mTopUp.clear();
            mGenerations.next();
            frostOutResults();
            if (mLoading) {
                setSkeletonVisible(true); // the load began over the previous results
                if (mFrostOut != null) {
                    mSkeleton.setAlpha(0f); // it fades in as they blur away
                }
            }
            NetPath.log("search-results sid=" + mSubmitSequence + " cleared");
        });
    }

    @Override
    public void clearSearchTags() {
        runOnUiThread(() -> {
            mTagAdapter.clearTags();
            mSuggestions.setVisibility(View.GONE);
        });
    }

    @Override
    public void removeSearchTag(Tag tag) {
        runOnUiThread(() -> {
            mTagAdapter.removeTag(tag);
            if (mTagAdapter.isEmpty()) {
                mSuggestions.setVisibility(View.GONE);
            }
        });
    }

    @Override
    public void showLoadFailure(int state) {
        runOnUiThread(() -> mPendingFailure = state);
    }

    @Override
    public void setTagsProvider(MediaServiceSearchTagProvider provider) {
        mTagsProvider = provider;
    }

    @Override
    public void showProgressBar(boolean show) {
        runOnUiThread(() -> {
            if (!show && topUpIfShort()) {
                return; // NEWTUBE(shorts): another page is on its way - still loading
            }
            mLoading = show;
            showMoreSpinner();
            if (show || mSkeleton.getVisibility() != View.VISIBLE) {
                setSkeletonVisible(show && mVideos.isEmpty());
            } else {
                // NEWTUBE(motion): results handed over right after "done" fade the skeleton out
                // over themselves; decided once they are in.
                mSkeleton.post(() -> {
                    if (!mLoading) {
                        setSkeletonVisible(false);
                    }
                });
            }
            NetPath.log("search-progress sid=" + mSubmitSequence
                    + " visible=" + (show ? "y" : "n")
                    + " results=" + mVideos.size());
            if (show) {
                mSearchMessage.setVisibility(View.GONE);
            } else if (mVideos.isEmpty() && mSubmittedQuery != null
                    && mSuggestions.getVisibility() != View.VISIBLE) {
                // A failed load and a zero-result search both end exactly here (spinner off,
                // grid empty); showLoadFailure, when the presenter reported an error, tells
                // them apart. Without one the device's network decides: offline, or no results.
                // Retry stays unless the search positively came back empty: a request that failed
                // into a cause-free error (a 503 surfaces that way) classifies as EMPTY too.
                boolean failed = mPendingFailure >= 0;
                mLoadState.show(failed ? mPendingFailure
                        : com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure.classify(this, null),
                        mSubmittedQuery, !failed);
            }
        });
    }

    @Override
    public void startSearch(String searchText) {
        runOnUiThread(() -> {
            String text = TextUtils.isEmpty(searchText) ? sKeptQuery : searchText;
            Object[] kept = sKeptPage;
            sKeptPage = null;
            if (kept != null && TextUtils.isEmpty(searchText) && kept[0].equals(text)) {
                restoreKept(kept);
            } else if (TextUtils.isEmpty(text)) {
                // Opened fresh (no query): clear the field, focus it, surface the keyboard,
                // and show the user's search history right away (the focus listener only
                // fires on focus CHANGES, so ask explicitly too — the load is deduped by
                // the suggest endpoint being idempotent for the same query).
                setQueryText("");
                showKeyboard();
                loadSearchTags("");
            } else {
                setQueryText(text);
                submitSearch(text);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private void restoreKept(Object[] kept) {
        String query = (String) kept[0];
        setQueryText(query);
        mSubmittedQuery = query;
        mVideos.addAll((List<Video>) kept[1]);
        for (VideoGroup group : (List<VideoGroup>) kept[2]) {
            mGenerations.accept(group); // a next page of these still lands
            mResultGroups.add(group);
        }
        mSearchShorts.putAll((java.util.Map<String, Video>) kept[3]);
        dismissSuggestions();
        mSearchMessage.setVisibility(View.GONE);
        setSkeletonVisible(false);
        mAdapter.submitList(gridItems(), () -> mLayoutManager.onRestoreInstanceState((android.os.Parcelable) kept[4]));
        NetPath.log("search-results restored total=" + mVideos.size());
    }

    @Override
    public String getSearchText() {
        return mSearchInput.getText().toString();
    }

    @Override
    public void startVoiceRecognition() {
        runOnUiThread(this::launchVoiceRecognition);
    }

    /** Issue #637: hum to search, in app (HumSearch). The mic is asked for on the first tap only. */
    private void setupHumButton() {
        View hum = findViewById(R.id.mobile_search_hum);
        if (!HumSearch.isEnabled(this)) {
            hum.setVisibility(View.GONE); // Settings > General > Hum to search
            return;
        }
        hum.setOnClickListener(v -> {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                startHumSearch();
            } else {
                requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQUEST_HUM);
            }
        });
    }

    private void startHumSearch() {
        hideKeyboard(); // the dialog sits over the list, not half under the keyboard
        HumSearch.start(this, song -> {
            setQueryText(song);
            submitSearch(song);
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_HUM) {
            if (grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                startHumSearch();
            } else {
                android.widget.Toast.makeText(this, R.string.mobile_search_hum_mic, android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    private void launchVoiceRecognition() {
        // Issue #558: no SpeechRecognizer gate. Phones without Google (HONOR, China) can have
        // a voice input activity but no RecognitionService, and the gate sent them to the keyboard.
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.mobile_search_hint));

        try {
            startActivityForResult(intent, REQUEST_VOICE);
        } catch (ActivityNotFoundException e) {
            // No voice activity to handle the intent: say so, fall back to text input.
            android.widget.Toast.makeText(this, R.string.mobile_search_no_voice, android.widget.Toast.LENGTH_LONG).show();
            showKeyboard();
        }
    }

    @Override
    public void finishReally() {
        // Single call site for SearchPresenter.onFinish() (see the onBackPressed note above).
        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onFinish();
        }
        super.finishReally();
    }
}
