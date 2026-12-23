package com.newtube.mobile.ui.browse;

import android.annotation.SuppressLint;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.newtube.mobile.ui.playback.PlayerTransitionBridge;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Touch video card adapter (port of the gist of
 * {@code com.liskovsoft.smartyoutubetv2.tv.presenter.VideoCardPresenter}, minus
 * focus-scale/d-pad concerns; ripple/elevation instead via the card's own foreground
 * and {@code MaterialCardView} elevation).
 */
public class VideoCardAdapter extends ListAdapter<Video, RecyclerView.ViewHolder> {
    /** Regular video card (full-width thumbnail + title/meta). */
    private static final int VIEW_TYPE_VIDEO = 0;
    /** Channel result row (round avatar + name + subs) — e.g. channels in search results. */
    private static final int VIEW_TYPE_CHANNEL = 1;
    /** MEETUBE(shorts): a channel Shorts tab's tile (item_mobile_shorts_tile), see {@link #shortsTiles}. */
    private static final int VIEW_TYPE_SHORT_TILE = 2;
    /** MEETUBE(list layout, issue #82): a video as a compact row (item_video_row), see {@link #setListRows}. */
    private static final int VIEW_TYPE_VIDEO_ROW = 3;
    /** MEETUBE(issue #43): Home's Shorts row, one card of sideways tiles ({@link Video#shortsShelf}). */
    private static final int VIEW_TYPE_SHORTS_SHELF = 4;
    /** Issue #575: a half-width Grid card, item_video_card with small text ({@link #compactForGrid}). */
    private static final int VIEW_TYPE_VIDEO_GRID = 5;
    /** A shelf tile's width: two and a bit show on a phone, so the row reads as one to swipe. */
    static final int SHELF_TILE_WIDTH_DP = 156;

    public interface OnVideoClickListener {
        void onVideoClick(Video video);
    }

    /** Long-press = the touch equivalent of the TV D-pad OK-long-press context-menu shortcut
     *  (ARCHITECTURE.md section 3's input contract: {@code onVideoItemLongClicked}). Routes to
     *  {@code BrowsePresenter.onVideoItemLongClicked()}, which builds an OptionCategory menu via
     *  {@code VideoMenuPresenter}/{@code AppDialogPresenter} and shows it through the Wave 3
     *  {@code MobileAppDialogActivity} renderer. */
    public interface OnVideoLongClickListener {
        boolean onVideoLongClick(Video video);
    }

    private final OnVideoClickListener mClickListener;
    private final OnVideoLongClickListener mLongClickListener;
    private boolean mShowAvatars;

    /**
     * MEETUBE(card avatars, issue #6): a round channel avatar beside each card's title, and the
     * avatar or the channel name in the meta line opens the channel. Off on a channel's own page.
     */
    public boolean showsAvatars() {
        return mShowAvatars;
    }

    public VideoCardAdapter showAvatars() {
        mShowAvatars = true;
        return this;
    }

    private boolean mShortsTiles;

    /** MEETUBE(shorts): Shorts as YouTube's channel Shorts tab draws them, not as search's cards. */
    public VideoCardAdapter shortsTiles() {
        mShortsTiles = true;
        return this;
    }

    private boolean mStrip;

    /** MEETUBE(issue #43): cards in one sideways row - a Short spaced evenly, not as half of a two-up row. */
    public VideoCardAdapter strip() {
        mStrip = true;
        return this;
    }

    private boolean mListRows;

    /** MEETUBE(list layout, issue #82): videos as rows, not cards (Settings > Video layout); Shorts stay tiles. */
    public VideoCardAdapter setListRows(boolean listRows) {
        if (mListRows != listRows) {
            mListRows = listRows;
            notifyDataSetChanged();
        }
        return this;
    }

    private boolean mGridCards;

    /** Issue #575: Grid layout's two cards a row; their text shrinks so it all fits. */
    public VideoCardAdapter setGridCards(boolean gridCards) {
        if (mGridCards != gridCards) {
            mGridCards = gridCards;
            notifyDataSetChanged();
        }
        return this;
    }

    /** Issue #575: a Grid card's title, channel, views and age, small enough to read whole. */
    public static void compactForGrid(TextView title, TextView meta, @Nullable View avatar, @Nullable View overflow) {
        float d = title.getResources().getDisplayMetrics().density;
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        title.setMaxLines(3);
        title.setLineSpacing(0, 1f);
        meta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        meta.setMaxLines(2);
        for (View text : new View[] {title, meta}) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) text.getLayoutParams();
            if (lp.getMarginStart() > 0) {
                lp.setMarginStart(Math.round(6 * d));
            }
        }
        if (avatar != null) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) avatar.getLayoutParams();
            lp.width = lp.height = Math.round(24 * d);
            if (lp.getMarginEnd() > 0) {
                lp.setMarginEnd(Math.round(6 * d));
            }
            avatar.setLayoutParams(lp);
        }
        if (overflow != null) {
            ViewGroup.LayoutParams lp = overflow.getLayoutParams();
            lp.width = lp.height = Math.round(28 * d);
            int pad = Math.round(4 * d);
            overflow.setPadding(pad, pad, pad, pad);
            overflow.setLayoutParams(lp);
        }
    }

    public VideoCardAdapter(OnVideoClickListener clickListener) {
        this(clickListener, null);
    }

    public VideoCardAdapter(OnVideoClickListener clickListener, OnVideoLongClickListener longClickListener) {
        super(DIFF_CALLBACK);
        mClickListener = clickListener;
        mLongClickListener = longClickListener;
    }

    private static final DiffUtil.ItemCallback<Video> DIFF_CALLBACK = new DiffUtil.ItemCallback<Video>() {
        @Override
        public boolean areItemsTheSame(@NonNull Video oldItem, @NonNull Video newItem) {
            // Video#equals/hashCode are content-based (videoId/playlistId/channelId/...).
            return oldItem.equals(newItem);
        }

        @Override
        @SuppressLint("DiffUtilEquals")
        public boolean areContentsTheSame(@NonNull Video oldItem, @NonNull Video newItem) {
            // Video.equals() is identity-like (IDs only). A new instance with the same ID can
            // carry refreshed metadata and must be rebound; the same instance needs no rebind.
            return oldItem == newItem;
        }
    };

    @Override
    public int getItemViewType(int position) {
        // isChannel() alone also matches playlists delivered in the playlist-as-channel shape
        // (videoId/playlistId null + a VL... channelId — the standard shape of the user
        // Playlists section): those must stay thumbnail cards, not round-avatar channel rows.
        Video item = getItem(position);
        if (item.shortsShelf != null) {
            return VIEW_TYPE_SHORTS_SHELF;
        }
        if (mShortsTiles && item.belongsToShorts()) {
            return VIEW_TYPE_SHORT_TILE;
        }
        // MEETUBE(channels): the Channels section's entries (no video behind them) are channel cards too.
        if ((item.isChannel() && !item.isPlaylistAsChannel()) || (item.belongsToChannelUploads() && item.videoId == null)) {
            return VIEW_TYPE_CHANNEL;
        }
        if (item.belongsToShorts()) {
            return VIEW_TYPE_VIDEO;
        }
        return mListRows ? VIEW_TYPE_VIDEO_ROW : mGridCards ? VIEW_TYPE_VIDEO_GRID : VIEW_TYPE_VIDEO;
    }

    /** Full-span rows (channel results) for the grid's SpanSizeLookup in multi-column layouts. */
    public boolean isFullSpan(int position) {
        if (position < 0 || position >= getItemCount()) {
            return false;
        }
        int type = getItemViewType(position);
        return type == VIEW_TYPE_CHANNEL || type == VIEW_TYPE_SHORTS_SHELF;
    }

    /**
     * MEETUBE(shorts): which of a two-up Shorts row this card is in (0 left, 1 right), counted along
     * its run of shorts, or -1 for any other card.
     * ponytail: assumes two shorts per row (portrait phone); a wider grid gets the same margins.
     */
    private int shortsColumn(int position) {
        if (!isShort(position)) {
            return -1;
        }
        if (mStrip) {
            return 2;
        }
        int run = 0;
        while (isShort(position - 1 - run)) {
            run++;
        }
        return run % 2;
    }

    /** MEETUBE(shorts): a tall Shorts card, half a column wide in the search grid. */
    public boolean isShort(int position) {
        return position >= 0 && position < getItemCount() && getItem(position).belongsToShorts();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_CHANNEL) {
            return new ChannelViewHolder(inflater.inflate(R.layout.item_mobile_channel_card, parent, false), mClickListener);
        }
        if (viewType == VIEW_TYPE_SHORT_TILE) {
            return new ShortTileHolder(inflater.inflate(R.layout.item_mobile_shorts_tile, parent, false),
                    mClickListener, mLongClickListener);
        }
        if (viewType == VIEW_TYPE_SHORTS_SHELF) {
            return new ShortsShelfHolder(parent.getContext(), mClickListener, mLongClickListener, shelfTilePool());
        }
        VideoViewHolder holder = new VideoViewHolder(inflater.inflate(viewType == VIEW_TYPE_VIDEO_ROW
                ? R.layout.item_video_row : R.layout.item_video_card, parent, false), mClickListener);
        holder.mShowAvatar = mShowAvatars;
        if (viewType == VIEW_TYPE_VIDEO_GRID) {
            holder.compactForGrid();
        }
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof ChannelViewHolder) {
            ((ChannelViewHolder) holder).bind(getItem(position), mLongClickListener);
        } else if (holder instanceof ShortTileHolder) {
            ((ShortTileHolder) holder).bind(getItem(position));
        } else if (holder instanceof ShortsShelfHolder) {
            ((ShortsShelfHolder) holder).bind(getItem(position));
        } else {
            ((VideoViewHolder) holder).bind(getItem(position), mLongClickListener);
            ((VideoViewHolder) holder).bindShortsColumn(shortsColumn(position));
            ((VideoViewHolder) holder).bindRank(mRanked ? position + 1 : 0);
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof VideoViewHolder) {
            ((VideoViewHolder) holder).unbind();
        } else if (holder instanceof ChannelViewHolder) {
            ((ChannelViewHolder) holder).unbind();
        } else if (holder instanceof ShortTileHolder) {
            ((ShortTileHolder) holder).unbind();
        }
    }

    @Nullable private RecyclerView.RecycledViewPool mShelfTilePool;

    /**
     * MEETUBE(subs shorts): one pool for every shelf's tiles. A grid of Shorts is a row of three
     * per shelf, each its own RecyclerView: with a pool each, every row scrolled in inflated three
     * new tiles on the UI thread (61 ms frames on a cold scroll).
     */
    private RecyclerView.RecycledViewPool shelfTilePool() {
        if (mShelfTilePool == null) {
            mShelfTilePool = new RecyclerView.RecycledViewPool();
            mShelfTilePool.setMaxRecycledViews(VIEW_TYPE_VIDEO, 15); // a screenful of rows of three
        }
        return mShelfTilePool;
    }

    /** MEETUBE(issue #43): the shelf's title over a sideways strip of Shorts tiles. */
    static class ShortsShelfHolder extends RecyclerView.ViewHolder {
        private final TextView mTitle;
        private final VideoCardAdapter mTiles;
        private final int[] mTileWidth;
        private final int mEdge;

        ShortsShelfHolder(Context context, OnVideoClickListener clickListener,
                @Nullable OnVideoLongClickListener longClickListener, RecyclerView.RecycledViewPool pool) {
            super(new android.widget.LinearLayout(context));
            float density = context.getResources().getDisplayMetrics().density;
            android.widget.LinearLayout root = (android.widget.LinearLayout) itemView;
            root.setOrientation(android.widget.LinearLayout.VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            root.setPadding(0, Math.round(8 * density), 0, Math.round(16 * density));

            mTitle = new TextView(context);
            mTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
            mTitle.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
            mTitle.setTypeface(mTitle.getTypeface(), android.graphics.Typeface.BOLD);
            mTitle.setSingleLine();
            int side = Math.round(16 * density);
            mTitle.setPadding(side, 0, side, Math.round(8 * density));
            // MEETUBE(shorts): the red Shorts mark before the title, as on YouTube.
            mTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_shorts_logo, 0, 0, 0);
            mTitle.setCompoundDrawablePadding(Math.round(10 * density));
            root.addView(mTitle);

            int[] tileWidth = {Math.round(SHELF_TILE_WIDTH_DP * density)};
            mTileWidth = tileWidth;
            // Search's Shorts card (rounded, title and views under it), not the Shorts tab's tile.
            mTiles = new VideoCardAdapter(clickListener, longClickListener) {
                @NonNull
                @Override
                public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    RecyclerView.ViewHolder tile = super.onCreateViewHolder(parent, viewType);
                    tile.itemView.getLayoutParams().width = tileWidth[0];
                    return tile;
                }

                @Override
                public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position,
                        @NonNull java.util.List<Object> payloads) {
                    holder.itemView.getLayoutParams().width = tileWidth[0]; // the shelf's own width (a reused holder)
                    super.onBindViewHolder(holder, position, payloads);
                }
            }.strip();
            RecyclerView strip = new RecyclerView(context);
            strip.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(context, RecyclerView.HORIZONTAL, false));
            strip.setNestedScrollingEnabled(false);
            strip.setClipToPadding(false);
            // A row scrolled away hands its tiles back to the shared pool for the next row.
            ((androidx.recyclerview.widget.LinearLayoutManager) strip.getLayoutManager()).setRecycleChildrenOnDetach(true);
            strip.setRecycledViewPool(pool);
            // ...which also empties it when the whole feed leaves the window (opening an Explore
            // page from You). Put back without a new layout, it kept its height with no tiles: a
            // blank block under the shelf's title. Back in the window, it lays its tiles out again.
            strip.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {
                    strip.post(() -> {
                        if (strip.getChildCount() == 0 && strip.getAdapter() != null && strip.getAdapter().getItemCount() > 0) {
                            strip.requestLayout();
                        }
                    });
                }

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                }
            });
            int edge = Math.round(13 * density); // + a card's 3dp margin: in line with the title
            mEdge = edge;
            strip.setPadding(edge, 0, edge, 0);
            strip.setAdapter(mTiles);
            root.addView(strip, new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void bind(Video shelf) {
            Context context = itemView.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            // MEETUBE(downloads): three to a row, edge to edge; Home's keep their fixed width.
            View parent = itemView.getParent() instanceof View ? (View) itemView.getParent() : null;
            int row = parent != null && parent.getWidth() > 0
                    ? parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight()
                    : context.getResources().getDisplayMetrics().widthPixels;
            // Each card keeps a 3dp margin on both sides: without them three overflowed the row,
            // which then scrolled, flush left with the third tile clipped.
            mTileWidth[0] = shelf.shelfOfThree ? (row - 2 * mEdge - 6 * Math.round(3 * density)) / 3
                    : Math.round(SHELF_TILE_WIDTH_DP * density);
            mTitle.setVisibility(shelf.shelfGridRow ? View.GONE : View.VISIBLE);
            itemView.setPadding(0, shelf.shelfGridRow ? 0 : Math.round(8 * density), 0,
                    Math.round((shelf.shelfGridRow ? 4 : 16) * density));
            String title = shelf.shelfOfThree ? null : shelf.getGroupTitle();
            mTitle.setText(title != null && !title.trim().isEmpty() ? title : context.getString(R.string.header_shorts));
            mTiles.submitList(new java.util.ArrayList<>(shelf.shortsShelf));
        }
    }

    /** MEETUBE(shorts): see item_mobile_shorts_tile. Tap plays, the corner menu is the long-press menu. */
    static class ShortTileHolder extends RecyclerView.ViewHolder {
        private final ImageView mThumbnail;
        private final TextView mViews;
        private Video mVideo;

        ShortTileHolder(@NonNull View itemView, OnVideoClickListener clickListener,
                @Nullable OnVideoLongClickListener longClickListener) {
            super(itemView);
            itemView.setClipToOutline(true); // the rounded background (the XML attribute is API 31+)
            // MEETUBE(issue #477): Customization's Shorts corners, when picked.
            if (com.newtube.mobile.ui.common.YouTubeMode.corner(itemView.getContext(), true) >= 0
                    && itemView.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
                android.graphics.drawable.GradientDrawable block =
                        (android.graphics.drawable.GradientDrawable) itemView.getBackground().mutate();
                block.setCornerRadius(com.newtube.mobile.ui.common.YouTubeMode.cornerPx(itemView.getContext(), true, 0));
            }
            mThumbnail = itemView.findViewById(R.id.shorts_tile_thumbnail);
            mViews = itemView.findViewById(R.id.shorts_tile_views);
            itemView.setOnClickListener(v -> {
                if (mVideo != null && clickListener != null) {
                    PlayerTransitionBridge.clear();
                    clickListener.onVideoClick(mVideo);
                }
            });
            View more = itemView.findViewById(R.id.shorts_tile_more);
            more.setVisibility(longClickListener == null ? View.GONE : View.VISIBLE);
            View.OnLongClickListener menu = v -> mVideo != null && longClickListener != null
                    && longClickListener.onVideoLongClick(mVideo);
            itemView.setOnLongClickListener(menu);
            more.setOnClickListener(menu::onLongClick);
        }

        void bind(Video video) {
            mVideo = video;
            itemView.setContentDescription(video.getTitle());
            mViews.setText(viewsOf(video.getSecondTitle()));
            Context context = itemView.getContext();
            // The creator's portrait thumbnail, decoded at tile size, then shortsFallback.
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> fallback =
                    VideoViewHolder.shortsFallback(context, video.videoId, TILE_W, TILE_H);
            Glide.with(context)
                    .load(VideoViewHolder.thumbnailUrl(context, video))
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565)
                    .override(TILE_W, TILE_H)
                    .centerCrop()
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150))
                    .error(fallback)
                    .into(mThumbnail);
        }

        void unbind() {
            mVideo = null;
            Glide.with(itemView.getContext().getApplicationContext()).clear(mThumbnail);
        }

        private static final int TILE_W = 360;
        private static final int TILE_H = 640;

        /**
         * "1.2M views" out of the info line ("Channel · 1.2M views · 3 days ago"): its first part
         * with a digit that isn't the @handle (the TV Shorts tile's whole line), else nothing.
         */
        static CharSequence viewsOf(@Nullable CharSequence info) {
            if (info == null) {
                return null;
            }
            for (String part : info.toString().split("[•·]")) {
                String trimmed = part.trim();
                if (!trimmed.startsWith("@") && trimmed.matches(".*\\d.*")) {
                    return trimmed;
                }
            }
            return null;
        }
    }

    /**
     * Force a re-bind of the given items in place.
     *
     * Needed for {@code VideoGroup.ACTION_SYNC} (e.g. DeArrow / unlocalized-title overrides):
     * those processors MUTATE the existing {@link Video} instances in place
     * ({@code video.deArrowTitle} / {@code video.altCardImageUrl}) rather than emitting new
     * ones, so {@code submitList()} can't detect the change - {@link #DIFF_CALLBACK}'s
     * {@code areContentsTheSame} sees the same object reference on both sides and skips the
     * bind. We locate each item by content identity ({@link Video#equals}) in the currently
     * displayed list and rebind that row so the crowd-sourced title/thumbnail actually shows.
     */
    public void refreshItems(java.util.List<Video> items) {
        java.util.List<Video> current = getCurrentList();
        for (Video item : items) {
            for (int i = 0; i < current.size(); i++) {
                if (current.get(i).equals(item)) {
                    // Payloaded change: RecyclerView reuses the bound holder (no change-animation
                    // cross-fade of the whole card) and the partial bind below skips the Glide
                    // reload unless the thumbnail URL actually changed. A bare notifyItemChanged
                    // here made the just-watched card visibly blink on every Browse resume (the
                    // resume sync only carries a percentWatched update).
                    notifyItemChanged(i, PAYLOAD_SYNC);
                }
            }
        }
    }

    /** Marker payload for in-place item mutations (watch progress, DeArrow overrides). */
    private static final Object PAYLOAD_SYNC = new Object();
    /** MEETUBE(hyped): only the rank moved (a list change shifted the cards). */
    private static final Object PAYLOAD_RANK = new Object();
    private boolean mRanked;

    /** MEETUBE(hyped): a chart: each card wears its place (1, 2, 3...) on the thumbnail. */
    public void setRanked(boolean ranked) {
        if (ranked != mRanked) {
            mRanked = ranked;
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_RANK);
        }
    }

    @Override
    public void onCurrentListChanged(@NonNull java.util.List<Video> previous, @NonNull java.util.List<Video> current) {
        if (mRanked) { // a moved card is not rebound: its number would be the old one
            notifyItemRangeChanged(0, current.size(), PAYLOAD_RANK);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position,
            @NonNull java.util.List<Object> payloads) {
        if (!payloads.isEmpty() && holder instanceof VideoViewHolder) {
            ((VideoViewHolder) holder).bindRank(mRanked ? position + 1 : 0);
            if (payloads.size() > 1 || payloads.get(0) != PAYLOAD_RANK) {
                ((VideoViewHolder) holder).bindPartial(getItem(position));
            }
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    /**
     * Public for reuse by other screens that render the standard video card (kept public
     * after the channel page's old heterogeneous adapter was replaced by tabs, 2026-07-09).
     */
    public static class VideoViewHolder extends RecyclerView.ViewHolder {
        private final ImageView mThumbnail;
        private final View mThumbnailFrame;
        private final float mCardRadius; // the layout's own corner, until one is picked in Customization (#477)
        private final TextView mBadge;
        @Nullable private final TextView mRank;
        @Nullable private final TextView mDownloadProgress;
        private final android.graphics.drawable.Drawable mBadgeGlass;
        private final ProgressBar mWatchProgress;
        private final TextView mTitle;
        private final TextView mMeta;
        private final View mOverflow;
        private final ImageView mAvatar;
        private final ImageView mAvatar2;
        private final TextView mShortTitle;
        @Nullable private final com.newtube.mobile.ui.common.LiveRingView mLiveRing;
        private Video mVideo;
        private String mBoundThumbUrl;
        boolean mShowAvatar;
        /** Where the last touch landed in the meta line: on the channel name or not. */
        private boolean mMetaTouchOnChannel;

        Video video() { return mVideo; }
        View thumbnailFrame() { return mThumbnailFrame; }
        TextView badge() { return mBadge; }

        void compactForGrid() {
            VideoCardAdapter.compactForGrid(mTitle, mMeta, mAvatar, mOverflow);
            float d = itemView.getResources().getDisplayMetrics().density;
            if (mLiveRing != null) { // the ring sits over the avatar, its size
                ViewGroup.LayoutParams lp = mLiveRing.getLayoutParams();
                lp.width = lp.height = Math.round(24 * d);
                mLiveRing.setLayoutParams(lp);
            }
            if (mAvatar2 != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) mAvatar2.getLayoutParams();
                lp.width = lp.height = Math.round(18 * d);
                lp.setMarginStart(Math.round(8 * d));
                lp.topMargin = Math.round(8 * d);
                mAvatar2.setLayoutParams(lp);
            }
        }
        public VideoViewHolder(@NonNull View itemView, OnVideoClickListener clickListener) {
            super(itemView);

            mThumbnail = itemView.findViewById(R.id.video_thumbnail);
            mThumbnailFrame = itemView.findViewById(R.id.video_thumbnail_frame);
            mCardRadius = ((com.google.android.material.card.MaterialCardView) mThumbnailFrame).getRadius();
            mBadge = itemView.findViewById(R.id.video_badge);
            mRank = itemView.findViewById(R.id.video_rank);
            mDownloadProgress = itemView.findViewById(R.id.video_download_progress);
            // MEETUBE(nav smooth): the plain dark chip (bg_video_badge), no frost. Each frosted pill
            // re-blurred its thumbnail on every frame the window drew; dropping it cut the janky frames
            // of tab switches and Home scrolls by ~30% on a Snapdragon 7 Gen 3.
            mBadgeGlass = mBadge.getBackground();
            mWatchProgress = itemView.findViewById(R.id.video_watch_progress);
            mTitle = itemView.findViewById(R.id.video_title);
            mMeta = itemView.findViewById(R.id.video_meta);
            mOverflow = itemView.findViewById(R.id.video_overflow);
            mAvatar = itemView.findViewById(R.id.video_avatar);
            mShortTitle = itemView.findViewById(R.id.video_short_title);
            mAvatar2 = itemView.findViewById(R.id.video_avatar_2);
            mLiveRing = itemView.findViewById(R.id.video_avatar_live);

            if (mAvatar != null) {
                mAvatar.setOnClickListener(v -> openChannel());
            }
            // MEETUBE(issue #6): the channel name at the start of the meta line opens the channel;
            // the rest of the line (views, age) still opens the video.
            mMeta.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    int offset = mMeta.getOffsetForPosition(event.getX(), event.getY());
                    mMetaTouchOnChannel = mShowAvatar && offset >= 0 && offset < channelNameLength();
                }
                return false;
            });
            mMeta.setOnClickListener(v -> {
                if (mMetaTouchOnChannel) {
                    openChannel();
                } else {
                    itemView.performClick();
                }
            });
            mMeta.setOnLongClickListener(v -> itemView.performLongClick());

            itemView.setOnClickListener(v -> {
                if (mVideo != null && clickListener != null) {
                    if (mVideo.videoId != null) {
                        PlayerTransitionBridge.prepare(mThumbnailFrame, mBadge, mWatchProgress);
                    } else {
                        PlayerTransitionBridge.clear();
                    }
                    clickListener.onVideoClick(mVideo);
                }
            });
        }

        /** Length of the channel name that leads the meta line, or 0 when it doesn't lead it. */
        private int channelNameLength() {
            CharSequence text = mMeta.getText();
            String author = mVideo != null ? mVideo.getAuthor() : null;
            return author != null && !author.isEmpty() && text != null
                    && text.toString().startsWith(author) ? author.length() : 0;
        }

        private void openChannel() {
            if (mVideo != null && com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter.canOpenChannel(mVideo)) {
                PlayerTransitionBridge.clear();
                com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager.chooseChannelPresenter(
                        itemView.getContext(), mVideo);
            }
        }

        private void bindAvatar(Context context, Video video) {
            if (mAvatar == null) {
                return;
            }
            // Not for mixes and playlists: YouTube shows none there either (many channels, no one).
            boolean show = mShowAvatar && video.videoId != null && !video.isMix()
                    && !video.belongsToShorts() && video.getAuthor() != null;
            mAvatar.setVisibility(show ? View.VISIBLE : View.GONE);
            String[] collab = show ? collabNames(video.getAuthor()) : null;
            bindCollab(collab != null);
            // MEETUBE(issue #73): live now - the glowing red ring around the channel.
            if (video.isLive) {
                com.newtube.mobile.ui.common.LiveRingView.markLive(video.channelId);
            }
            com.newtube.mobile.ui.common.LiveRingView.bind(mLiveRing, mAvatar, show && collab == null && video.isLive, 0);
            if (!show) {
                return;
            }
            mAvatar.setContentDescription(video.getAuthor());
            if (collab == null) {
                loadAvatar(context, video, mAvatar, video.channelId, leadName(video.getAuthor()), video.videoId);
            } else {
                // The TV tile's channel id is the first collaborator's; the second is known by name.
                // Issue #508: either one missing, the watch page's Collaborators list has both.
                boolean byPage = video.videoId != null
                        && (com.newtube.mobile.ui.common.ChannelAvatars.get(context, video.channelId, collab[0]) == null
                        || com.newtube.mobile.ui.common.ChannelAvatars.get(context, null, collab[1]) == null);
                loadAvatar(context, video, mAvatar, video.channelId, collab[0], null, !byPage);
                loadAvatar(context, video, mAvatar2, null, collab[1], null, !byPage);
                if (byPage) {
                    com.newtube.mobile.ui.common.ChannelAvatars.fetchCollab(context, video.videoId, collab,
                            () -> mVideo == video, (at, found) -> {
                        ImageView view = at == 0 ? mAvatar : mAvatar2;
                        if (mVideo == video && view.getVisibility() == View.VISIBLE) {
                            Glide.with(itemView.getContext()).load(found).circleCrop()
                                    .placeholder(com.newtube.mobile.ui.common.ChannelAvatars.placeholder(collab[at]))
                                    .transition(com.newtube.mobile.ui.common.ChannelAvatars.FADE).into(view);
                        }
                    });
                }
            }
        }

        private void loadAvatar(Context context, Video video, ImageView view, @Nullable String channelId, String name,
                                @Nullable String videoId) {
            loadAvatar(context, video, view, channelId, name, videoId, true);
        }

        /** {@code lookUp}: false when the caller looks the avatar up itself (a collab's). */
        private void loadAvatar(Context context, Video video, ImageView view, @Nullable String channelId, String name,
                                @Nullable String videoId, boolean lookUp) {
            android.graphics.drawable.Drawable letter = com.newtube.mobile.ui.common.ChannelAvatars.placeholder(name);
            String url = com.newtube.mobile.ui.common.ChannelAvatars.get(context, channelId, name);
            if (url == null) {
                Glide.with(context.getApplicationContext()).clear(view);
                view.setImageDrawable(letter);
                if (!lookUp) {
                    return;
                }
                com.newtube.mobile.ui.common.ChannelAvatars.fetch(context, channelId, name, videoId,
                        () -> mVideo == video, found -> {
                    if (mVideo == video && view.getVisibility() == View.VISIBLE) {
                        Glide.with(itemView.getContext()).load(found).circleCrop().placeholder(letter)
                                .transition(com.newtube.mobile.ui.common.ChannelAvatars.FADE).into(view);
                    }
                }, false);
            } else {
                Glide.with(context).load(url).circleCrop().placeholder(letter).error(letter)
                        .transition(com.newtube.mobile.ui.common.ChannelAvatars.FADE).into(view);
            }
        }

        /**
         * MEETUBE(card avatars): look up and decode the avatar(s) of a card about to scroll in, so
         * it arrives with them (FeedThumbnailPreloader). Same request shape as the bind's.
         */
        public static void prefetchAvatars(Context context, Video video) {
            if (video.videoId == null || video.isMix() || video.belongsToShorts() || video.getAuthor() == null) {
                return;
            }
            String[] collab = collabNames(video.getAuthor());
            if (collab == null) {
                prefetchAvatar(context, video.channelId, leadName(video.getAuthor()), video.videoId);
            } else {
                int size = Math.round(36 * context.getResources().getDisplayMetrics().density);
                Context app = context.getApplicationContext();
                String first = com.newtube.mobile.ui.common.ChannelAvatars.get(context, video.channelId, collab[0]);
                String second = com.newtube.mobile.ui.common.ChannelAvatars.get(context, null, collab[1]);
                if (first == null || second == null) { // issue #508: both from the watch page
                    com.newtube.mobile.ui.common.ChannelAvatars.fetchCollab(context, video.videoId, collab, () -> true,
                            (at, found) -> Glide.with(app).load(found).circleCrop().preload(size, size));
                } else {
                    prefetchAvatar(context, video.channelId, collab[0], null);
                    prefetchAvatar(context, null, collab[1], null);
                }
            }
        }

        private static void prefetchAvatar(Context context, @Nullable String channelId, String name, @Nullable String videoId) {
            int size = Math.round(36 * context.getResources().getDisplayMetrics().density);
            Context app = context.getApplicationContext();
            String url = com.newtube.mobile.ui.common.ChannelAvatars.get(context, channelId, name);
            if (url != null) {
                Glide.with(app).load(url).circleCrop().preload(size, size);
            } else {
                com.newtube.mobile.ui.common.ChannelAvatars.fetch(context, channelId, name, videoId, () -> true,
                        found -> Glide.with(app).load(found).circleCrop().preload(size, size), false);
            }
        }

        /** MEETUBE(collab avatars): two overlapping circles, the first shrunk to the top-left. */
        private void bindCollab(boolean collab) {
            if (mAvatar2 == null) {
                return;
            }
            mAvatar2.setVisibility(collab ? View.VISIBLE : View.GONE);
            if (!collab) {
                Glide.with(itemView.getContext().getApplicationContext()).clear(mAvatar2);
            }
            float scale = collab ? 26f / 36f : 1f;
            mAvatar.setPivotX(0f);
            mAvatar.setPivotY(0f);
            mAvatar.setScaleX(scale);
            mAvatar.setScaleY(scale);
        }

        /**
         * MEETUBE(collab avatars): a two-channel collab's byline, "A and B" (YouTube's form), split
         * into the two names, or null for one channel (or for "A and 2 more").
         * ponytail: English "and" only, and a channel whose own name has " and " in it reads as a
         * collab - its second "avatar" then stays a placeholder unless a channel has that exact name.
         */
        @Nullable
        static String[] collabNames(String author) {
            int at = author.indexOf(" and ");
            if (at <= 0 || author.indexOf(" and ", at + 1) >= 0 || author.endsWith(" more")) {
                return null;
            }
            return new String[] {author.substring(0, at), author.substring(at + 5)};
        }

        /** "KSI and 2 more" is KSI's avatar: no channel is named the whole byline. */
        public static String leadName(String author) {
            int at = author.indexOf(" and ");
            return at > 0 && author.endsWith(" more") ? author.substring(0, at) : author;
        }

        /** MEETUBE(hyped): the card's place in a chart; 0 = none. */
        void bindRank(int rank) {
            if (mRank != null) {
                mRank.setVisibility(rank > 0 ? View.VISIBLE : View.GONE);
                mRank.setText(rank > 0 ? String.valueOf(rank) : null);
            }
        }

        public void bind(Video video, OnVideoLongClickListener longClickListener) {
            mVideo = video;
            Context context = itemView.getContext();
            if (android.text.TextUtils.isEmpty(video.getTitle())) {
                // MEETUBE(issue #41): a bare video id from the feed - its title and channel are asked for.
                com.newtube.mobile.ui.common.MissingTitles.fill(video, () -> {
                    if (mVideo == video) {
                        bindAvatar(itemView.getContext(), video);
                        bindPartial(video);
                    }
                });
            }
            bindAvatar(context, video);

            itemView.setOnLongClickListener(v ->
                    mVideo != null && longClickListener != null && longClickListener.onVideoLongClick(mVideo));

            // ⋮ = the exact long-press context menu, just discoverable (Not interested, Open
            // channel, playlists...). Hidden when the host screen has no menu wired.
            if (mOverflow != null) {
                mOverflow.setVisibility(longClickListener == null ? View.GONE : View.VISIBLE);
                mOverflow.setOnClickListener(v -> {
                    if (mVideo != null && longClickListener != null) {
                        longClickListener.onVideoLongClick(mVideo);
                    }
                });
                // NEWTUBE(a11y): one of 40 identical "More options" otherwise.
                mOverflow.setContentDescription(video.getTitle() != null
                        ? context.getString(R.string.mobile_more_options_for, video.getTitle())
                        : context.getString(R.string.mobile_player_more));
            }

            mTitle.setText(video.getTitle());

            // "Channel · 1.2M views · 3 weeks ago" like YouTube; author-only when the
            // service didn't build the info line (e.g. some playlist rows).
            CharSequence meta = video.getSecondTitle();
            mMeta.setText(meta == null || meta.length() == 0 ? video.getAuthor() : meta);

            bindBadge(context, video);
            bindProgress(video);
            bindReadiness(video);
            bindShape(video);
            bindThumbnail(context, video);
        }

        /**
         * MEETUBE(shorts): a Short in the search grid is compact like YouTube's - title on the
         * thumbnail, one meta line under it, narrow gutters (column 0/1; -1 = a normal card).
         * The ⋮ menu stays on long-press.
         */
        void bindShortsColumn(int column) {
            boolean shortCard = column >= 0;
            mShortTitle.setVisibility(shortCard ? View.VISIBLE : View.GONE);
            mShortTitle.setText(shortCard ? mVideo.getTitle() : null);
            mTitle.setVisibility(shortCard ? View.GONE : View.VISIBLE);
            if (shortCard && mOverflow != null) {
                mOverflow.setVisibility(View.GONE);
            }
            float dp = itemView.getResources().getDisplayMetrics().density;
            int edge = itemView.getResources().getDimensionPixelSize(R.dimen.mobile_card_spacing);
            int inner = Math.round(3 * dp);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) itemView.getLayoutParams();
            // left/right, not start/end: RecyclerView lays out with the resolved margins.
            int left = !shortCard ? edge : column == 0 ? edge : inner;
            int right = !shortCard ? edge : column == 1 ? edge : inner; // 2: in a sideways strip
            int vertical = shortCard ? Math.round(4 * dp) : edge;
            if (lp.leftMargin != left || lp.rightMargin != right || lp.topMargin != vertical) {
                lp.setMargins(left, vertical, right, vertical);
                itemView.setLayoutParams(lp);
            }
        }

        /** MEETUBE(shorts): Shorts-tab cards are tall (9:16), everything else 16:9. */
        private void bindShape(Video video) {
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams lp =
                    (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) mThumbnailFrame.getLayoutParams();
            String ratio = video.belongsToShorts() ? "9:16" : "16:9";
            // MEETUBE(issue #477): Customization's Video / Shorts corners. Both cards clip: the frame
            // and the outer card (the click container) round it alike.
            float radius = com.newtube.mobile.ui.common.YouTubeMode.cornerPx(itemView.getContext(),
                    video.belongsToShorts(), mCardRadius);
            ((com.google.android.material.card.MaterialCardView) mThumbnailFrame).setRadius(radius);
            if (itemView instanceof com.google.android.material.card.MaterialCardView) {
                ((com.google.android.material.card.MaterialCardView) itemView).setRadius(radius);
            }
            // MEETUBE(mix stack): a Mix or playlist shows two cards behind it; the thumbnail drops below them.
            View back = itemView.findViewById(R.id.video_stack_back);
            boolean stack = back != null && !video.belongsToShorts() && (video.isMix() || video.isPlaylistCard());
            int top = stack ? Math.round(10 * itemView.getResources().getDisplayMetrics().density) : 0;
            if (back != null) {
                back.setVisibility(stack ? View.VISIBLE : View.GONE);
                itemView.findViewById(R.id.video_stack_mid).setVisibility(stack ? View.VISIBLE : View.GONE);
            }
            if (!ratio.equals(lp.dimensionRatio) || lp.topMargin != top) {
                lp.dimensionRatio = ratio;
                lp.topMargin = top;
                mThumbnailFrame.setLayoutParams(lp);
            }
        }

        /**
         * Sync rebind for an item mutated in place (ACTION_SYNC): refresh the text/progress
         * views and only touch the thumbnail if its resolved URL changed (DeArrow override
         * arriving). Keeping the ImageView untouched for a same-URL sync is what stops the
         * just-watched card from blinking when Browse resumes after playback.
         */
        void bindPartial(Video video) {
            mVideo = video;
            Context context = itemView.getContext();

            mTitle.setText(video.getTitle());
            CharSequence meta = video.getSecondTitle();
            mMeta.setText(meta == null || meta.length() == 0 ? video.getAuthor() : meta);

            bindBadge(context, video);
            bindProgress(video);
            bindReadiness(video);

            String thumbnailUrl = thumbnailUrl(context, video);
            if (thumbnailUrl == null ? mBoundThumbUrl != null : !thumbnailUrl.equals(mBoundThumbUrl)) {
                bindThumbnail(context, video);
            }
        }

        /** MEETUBE(badge icons): radio waves before "Mix", a note before a music video's time. */
        public static void badgeIcon(android.widget.TextView badge, Video video) {
            int icon = video == null || video.isLive
                    || !com.newtube.mobile.ui.common.BadgeIcons.isShown(badge.getContext()) ? 0 : video.isMix() ? R.drawable.ic_badge_mix
                    : video.isMusic ? R.drawable.ic_badge_music : 0;
            badge.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
            badge.setCompoundDrawablePadding(icon == 0 ? 0 : Math.round(3 * badge.getResources().getDisplayMetrics().density));
        }

        private void bindBadge(Context context, Video video) {
            String badgeText;
            if (video.hasNewContent) {
                badgeText = context.getString(R.string.badge_new_content);
            } else if (video.isLive) {
                badgeText = context.getString(R.string.badge_live);
            } else if (video.isShorts && !video.belongsToShorts()) { // the Shorts tab needs no label
                badgeText = context.getString(R.string.header_shorts).toUpperCase();
            } else {
                badgeText = video.badge;
            }

            if (badgeText == null || badgeText.isEmpty()) {
                mBadge.setVisibility(View.GONE);
            } else {
                mBadge.setText(badgeText);
                badgeIcon(mBadge, badgeText.equals(video.badge) ? video : null);
                // a live / upcoming badge stays a solid red pill; everything else is the glass
                if (video.isLive || video.isUpcoming) {
                    android.graphics.drawable.GradientDrawable live = (android.graphics.drawable.GradientDrawable)
                            ContextCompat.getDrawable(context, R.drawable.bg_video_badge).mutate();
                    live.setColor(ContextCompat.getColor(context, R.color.mobile_color_badge_live_bg));
                    mBadge.setBackground(live);
                } else if (mBadge.getBackground() != mBadgeGlass) {
                    mBadge.setBackground(mBadgeGlass);
                }
                mBadge.setVisibility(View.VISIBLE);
            }
        }

        /**
         * NEWTUBE(downloads): a download that is not playable yet (queued, fetching, finishing,
         * failed) keeps its thumbnail dimmed so it never reads as a ready video - the badge and
         * the meta line say what it is doing.
         */
        private void bindReadiness(Video video) {
            // MEETUBE(downloads): one coming shows how far and how fast on its frosted (blurred)
            // thumbnail; the meta line's speed was cut off on most cards.
            com.newtube.mobile.downloads.DownloadItem item = video.isPendingDownload() && mDownloadProgress != null
                    ? com.newtube.mobile.downloads.DownloadRegistry.instance(itemView.getContext()).find(video.downloadId) : null;
            boolean coming = item != null && !item.isFailed() && !item.isDone();
            boolean frost = coming && android.os.Build.VERSION.SDK_INT >= 31;
            mThumbnail.setAlpha(video.isPendingDownload() && !frost ? 0.4f : 1f);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                float r = 12 * itemView.getResources().getDisplayMetrics().density;
                mThumbnail.setRenderEffect(frost ? android.graphics.RenderEffect.createBlurEffect(r, r,
                        android.graphics.Shader.TileMode.CLAMP) : null);
            }
            if (mDownloadProgress == null) return;
            mDownloadProgress.setVisibility(coming ? View.VISIBLE : View.GONE);
            if (!coming) return;
            mBadge.setVisibility(View.GONE); // its % is the big one now
            int percent = Math.max(0, item.progressPercent());
            String head = item.isPaused() ? itemView.getContext().getString(R.string.mobile_download_badge_paused)
                    : percent + "%";
            float rate = item.bytesPerSec;
            String speed = item.state == com.newtube.mobile.downloads.DownloadItem.STATE_DOWNLOADING && rate >= 1f
                    ? com.newtube.mobile.downloads.DownloadOptions.formatBytes(Math.round(rate)) + "/s" : null;
            android.text.SpannableString text = new android.text.SpannableString(speed == null ? head : head + "\n" + speed);
            if (speed != null) {
                text.setSpan(new android.text.style.RelativeSizeSpan(0.6f), head.length(), text.length(), 0);
            }
            mDownloadProgress.setText(text);
        }

        private void bindProgress(Video video) {
            // Count progress that's very close to zero (e.g. user closed the video immediately).
            int progress = video.percentWatched > 0 && video.percentWatched < 1 ? 1 : Math.round(video.percentWatched);

            if (progress > 0 && progress <= 100 && com.newtube.mobile.ui.common.WatchedBar.isShown(itemView.getContext())) {
                mWatchProgress.setProgress(progress);
                mWatchProgress.setVisibility(View.VISIBLE);
            } else {
                mWatchProgress.setVisibility(View.GONE);
            }
        }

        /**
         * SCROLL-JANK FIX: decode thumbnails downsampled to the card's real display size (not the
         * layout-determined size Glide would otherwise wait a measure pass for) and in RGB_565.
         * Thumbnails are opaque JPEGs, so 565 halves both decode work and the GPU texture upload
         * per card - the biggest per-frame cost while fling-scrolling the grid. Sized for the
         * portrait single-column feed (the largest card = full screen width); landscape splits
         * the wider dimension across 2+ columns, so this stays a correct downsample bound there.
         */
        private static int sThumbW;
        private static int sThumbH;

        private static int thumbWidth(Context context) {
            if (sThumbW == 0) {
                android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
                sThumbW = Math.min(dm.widthPixels, dm.heightPixels);
                sThumbH = sThumbW * 9 / 16;
            }
            return sThumbW;
        }

        /**
         * The card's primary thumbnail request, without its view-only options (transition, error
         * fallback). NEWTUBE(scroll): shared with {@link com.newtube.mobile.ui.common.FeedThumbnailPreloader}
         * so a preloaded image has exactly the memory-cache key the bind will ask for (same URL,
         * size, transformation and decode format) and the card binds it with no network wait and
         * no fade.
         */
        public static com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> thumbnailRequest(
                com.bumptech.glide.RequestManager glide, Context context, Video video) {
            int[] size = thumbSize(context, video);
            return glide
                    .load(thumbnailUrl(context, video))
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565)
                    .override(size[0], size[1])
                    .centerCrop();
        }

        /**
         * The decode size: 16:9 at card width, or for a short its 9:16 tile at half width (two
         * per row). A short cropped to 16:9 here and back to 9:16 by the view kept only a zoomed
         * middle strip.
         */
        static int[] thumbSize(Context context, Video video) {
            int w = thumbWidth(context);
            return video.belongsToShorts() ? new int[] {w / 2, w * 8 / 9} : new int[] {w, sThumbH};
        }

        public static String thumbnailUrl(Context context, Video video) {
            // NEWTUBE(ux): entries saved without an image (local history, link opens) get the
            // i.ytimg.com fallback here, so the preloader and the bind ask for the same URL.
            com.newtube.mobile.ui.common.LocalThumbnails.fill(video);
            // A download's own saved image: it shows offline, where the Shorts URL below can't load.
            String saved = video.getCardImageUrl();
            if (saved != null && saved.startsWith("file:")) {
                return saved;
            }
            // MEETUBE(shorts): the feed's own Shorts images are tiny. oardefault is the portrait
            // thumbnail the creator picked; oar1/2/3 are frames from the video (the fallback).
            if (video.belongsToShorts() && video.videoId != null) {
                return "https://i.ytimg.com/vi/" + video.videoId + "/oardefault.jpg";
            }
            return sharp(context, ClickbaitRemover.updateThumbnail(video, MainUIData.instance(context).getThumbQuality()));
        }

        /** A feed rendition on i.ytimg.com: the video's folder, then hqdefault, sddefault, mqdefault or hq720. */
        private static final java.util.regex.Pattern FEED_THUMB = java.util.regex.Pattern.compile(
                "^(https://i\\.ytimg\\.com/vi/[^/]+)/(?:hqdefault|sddefault|mqdefault|hq720)\\.jpg(?:\\?.*)?$");

        /**
         * Issue #452: the TV feed hands 480-640 px renditions; stretched about 2x on a full-width card they
         * looked blurry next to the YouTube app's. A wide card asks for hq720 whole (1280x720, the app's
         * own); a video without one 404s and the bind's error fallback loads the feed's URL instead.
         */
        public static String sharp(Context context, String url) {
            if (url == null || thumbWidth(context) <= 640) return url;
            java.util.regex.Matcher m = FEED_THUMB.matcher(url);
            return m.matches() ? m.group(1) + "/hq720.jpg" : url;
        }

        /**
         * MEETUBE(shorts): a short without oardefault gets oar2 (a portrait frame); a square or
         * landscape short has neither (both 404), so last comes hqdefault - the picked thumbnail,
         * letterboxed - shown whole: cropped into the 9:16 card it was a blurry sliver.
         */
        static com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> shortsFallback(
                Context context, String videoId, int w, int h) {
            String base = "https://i.ytimg.com/vi/" + videoId + "/";
            return Glide.with(context)
                    .load(base + "oar2.jpg")
                    .format(DecodeFormat.PREFER_RGB_565).override(w, h).centerCrop()
                    .error(Glide.with(context)
                            .load(base + "hqdefault.jpg")
                            .format(DecodeFormat.PREFER_RGB_565).override(w, h).transform(new FitOnBlack()));
        }

        /** The image whole, centered on black at the requested size, so a centerCrop view keeps it. */
        static final class FitOnBlack extends com.bumptech.glide.load.resource.bitmap.BitmapTransformation {
            private static final byte[] ID = "meetube.FitOnBlack".getBytes(java.nio.charset.StandardCharsets.UTF_8);

            @Override
            protected android.graphics.Bitmap transform(@androidx.annotation.NonNull com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool pool,
                    @androidx.annotation.NonNull android.graphics.Bitmap src, int w, int h) {
                android.graphics.Bitmap out = pool.get(w, h, android.graphics.Bitmap.Config.RGB_565);
                android.graphics.Canvas canvas = new android.graphics.Canvas(out);
                canvas.drawColor(android.graphics.Color.BLACK);
                float scale = Math.min(w / (float) src.getWidth(), h / (float) src.getHeight());
                float dw = src.getWidth() * scale, dh = src.getHeight() * scale;
                android.graphics.RectF dst = new android.graphics.RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2);
                canvas.drawBitmap(src, null, dst, new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                return out;
            }

            @Override
            public void updateDiskCacheKey(@androidx.annotation.NonNull java.security.MessageDigest digest) {
                digest.update(ID);
            }

            @Override
            public boolean equals(Object o) {
                return o instanceof FitOnBlack;
            }

            @Override
            public int hashCode() {
                return java.util.Arrays.hashCode(ID);
            }
        }

        private void bindThumbnail(Context context, Video video) {
            String thumbnailUrl = thumbnailUrl(context, video);
            mBoundThumbUrl = thumbnailUrl;

            int w = thumbWidth(context);
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> request =
                    thumbnailRequest(Glide.with(context), context, video)
                    // Network loads fade in over the placeholder-colored card instead of popping;
                    // memory-cache hits skip the transition entirely, so scrolling stays crisp.
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150));

            // NEWTUBE(startup): release-visible "first thumbnail on screen" milestone. The listener
            // is attached only until it has fired once per process.
            if (com.newtube.mobile.LaunchMilestones.wantsFirstThumb()) {
                request = request.addListener(FIRST_THUMB_LISTENER);
            }

            // At the default thumb quality the primary URL IS the card URL, so a fallback request
            // would be identical - only pay the second RequestBuilder when it can actually differ.
            String fallbackUrl = video.getCardImageUrl();
            if (video.belongsToShorts() && video.videoId != null) {
                int[] size = thumbSize(context, video);
                request = request.error(shortsFallback(context, video.videoId, size[0], size[1]));
            } else if (fallbackUrl != null && !fallbackUrl.equals(thumbnailUrl)) {
                request = request.error(Glide.with(context)
                        .load(fallbackUrl)
                        .format(DecodeFormat.PREFER_RGB_565)
                        .override(w, sThumbH)
                        .centerCrop());
            }

            request.into(mThumbnail);
        }

        private static final com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> FIRST_THUMB_LISTENER =
                new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                    @Override
                    public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model,
                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                            boolean isFirstResource) {
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(android.graphics.drawable.Drawable resource, Object model,
                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                            com.bumptech.glide.load.DataSource dataSource, boolean isFirstResource) {
                        com.newtube.mobile.LaunchMilestones.onFirstThumb(dataSource);
                        return false;
                    }
                };

        public void unbind() {
            mVideo = null;
            mBoundThumbUrl = null;
            Glide.with(itemView.getContext().getApplicationContext()).clear(mThumbnail);
        }
    }

    /**
     * Channel result row: round avatar (the channel item's cardImageUrl IS the avatar) +
     * name + "subscribers · N videos". Tap routes through the same click listener — the
     * presenters' onVideoItemClicked already opens the mobile channel screen for
     * {@code Video.isChannel()} items; long-press/⋮-less row keeps the context menu too.
     */
    static class ChannelViewHolder extends RecyclerView.ViewHolder {
        private final ImageView mAvatar;
        private final TextView mName;
        private final TextView mMeta;
        @Nullable private final com.newtube.mobile.ui.common.LiveRingView mLiveRing;
        private Video mVideo;

        ChannelViewHolder(@NonNull View itemView, OnVideoClickListener clickListener) {
            super(itemView);

            mAvatar = itemView.findViewById(R.id.channel_avatar);
            mName = itemView.findViewById(R.id.channel_name);
            mMeta = itemView.findViewById(R.id.channel_meta);
            mLiveRing = itemView.findViewById(R.id.channel_avatar_live);

            itemView.setOnClickListener(v -> {
                if (mVideo != null && clickListener != null) {
                    PlayerTransitionBridge.clear();
                    clickListener.onVideoClick(mVideo);
                }
            });
        }

        void bind(Video video, OnVideoLongClickListener longClickListener) {
            mVideo = video;

            itemView.setOnLongClickListener(v ->
                    mVideo != null && longClickListener != null && longClickListener.onVideoLongClick(mVideo));

            mName.setText(video.getTitle());

            // secondTitle = subscriber count, badge = "N videos" (see MediaItemImpl mapping).
            CharSequence subs = video.getSecondTitle();
            String videosCount = video.badge;
            StringBuilder meta = new StringBuilder();
            if (subs != null && subs.length() > 0) {
                meta.append(subs);
            }
            if (videosCount != null && !videosCount.isEmpty()) {
                if (meta.length() > 0) {
                    meta.append(com.newtube.mobile.ui.common.MetaSeparator.DOT);
                }
                meta.append(videosCount);
            }
            mMeta.setText(meta);
            mMeta.setVisibility(meta.length() == 0 ? View.GONE : View.VISIBLE);

            com.newtube.mobile.ui.common.ChannelAvatars.put(itemView.getContext(), video.channelId,
                    video.getTitle(), video.getCardImageUrl()); // MEETUBE(card avatars)
            Glide.with(itemView.getContext())
                    .load(video.getCardImageUrl())
                    .circleCrop()
                    .placeholder(R.drawable.ic_watch_channel_placeholder)
                    .error(R.drawable.ic_watch_channel_placeholder)
                    .into(mAvatar);
            com.newtube.mobile.ui.common.LiveRingView.bind(mLiveRing, mAvatar,
                    com.newtube.mobile.ui.common.LiveRingView.isLive(video.channelId), 0); // MEETUBE(issue #73)
        }

        void unbind() {
            mVideo = null;
            Glide.with(itemView.getContext().getApplicationContext()).clear(mAvatar);
        }
    }
}
