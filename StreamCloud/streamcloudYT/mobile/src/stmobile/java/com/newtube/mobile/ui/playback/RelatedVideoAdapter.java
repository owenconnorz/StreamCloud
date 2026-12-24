package com.newtube.mobile.ui.playback;

import android.annotation.SuppressLint;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Compact single-column "up next / related" list adapter for the watch page
 * ({@link MobilePlaybackActivity}). Mirrors {@code VideoCardAdapter}'s thumbnail/badge/progress
 * binding (Glide + {@code ClickbaitRemover} + {@code MainUIData} thumb quality) but with a
 * small horizontal row layout ({@code item_mobile_related_video}) instead of a full-width card.
 *
 * <p>Tapping a row routes the tapped {@link Video} to
 * {@code PlaybackPresenter.onSuggestionItemClicked(Video)} (via the click listener) which both
 * marks queue state and loads/plays the video in the same player.</p>
 */
public class RelatedVideoAdapter extends ListAdapter<Video, RelatedVideoAdapter.RelatedViewHolder> {

    public interface OnRelatedClickListener {
        /**
         * @param thumbnail the row's picture, so the player can show it in the video box at once
         *                  (NEWTUBE(motion)); null when the row has none
         */
        void onRelatedClick(Video video, @androidx.annotation.Nullable ImageView thumbnail);
    }

    /** NEWTUBE(touch-prefetch, experiment): a finger has rested on a row, see PressIntentDetector. */
    public interface OnRelatedPressListener {
        void onRelatedPress(Video video);
    }

    private final OnRelatedClickListener mClickListener;
    @androidx.annotation.Nullable
    private final OnRelatedPressListener mPressListener;
    private final long mPressIntentMs;
    /**
     * Video id to mark as "Now playing", or null for none. Only the queue list sets this - in the
     * Up-next list the playing video isn't present at all.
     */
    private String mCurrentVideoId;
    /** MEETUBE(list layout): full-width cards (item_mobile_related_card) instead of rows. */
    private boolean mCards;

    /** Set before the list binds (Customization > Video layout: Cards). */
    public RelatedVideoAdapter setCards(boolean cards) {
        mCards = cards;
        return this;
    }

    private boolean mGrid;

    /** Issue #575: Up next as Grid, two small-text cards a row. */
    public RelatedVideoAdapter setGrid(boolean grid) {
        mGrid = grid;
        return this;
    }

    public RelatedVideoAdapter(OnRelatedClickListener clickListener) {
        this(clickListener, null, 0);
    }

    /** {@code pressListener} fires after {@code pressIntentMs} of a still finger; null/0 = off. */
    public RelatedVideoAdapter(OnRelatedClickListener clickListener,
            @androidx.annotation.Nullable OnRelatedPressListener pressListener, long pressIntentMs) {
        super(DIFF_CALLBACK);
        mClickListener = clickListener;
        mPressListener = pressIntentMs > 0 ? pressListener : null;
        mPressIntentMs = pressIntentMs;
    }

    /**
     * Repaint the rows of videos that were changed in place (DeArrow title/thumbnail, set
     * on the same {@link Video} objects this list holds). {@link #DIFF_CALLBACK} treats the same
     * instance as unchanged, so a resubmitted list never rebound them: Up next kept YouTube's
     * title and thumbnail unless a row happened to be bound after DeArrow answered.
     */
    public void refreshItems(java.util.List<Video> items) {
        java.util.List<Video> current = getCurrentList();
        for (int i = 0; i < current.size(); i++) {
            if (containsInstance(items, current.get(i))) {
                notifyItemChanged(i);
            }
        }
    }

    static boolean containsInstance(java.util.List<Video> items, Video video) {
        for (Video item : items) {
            if (item == video) {
                return true;
            }
        }
        return false;
    }

    /**
     * The current ID lives outside the {@link Video} objects, so {@link #DIFF_CALLBACK}
     * misses the change. Rebind to repaint both the previous and current rows.
     */
    public void setCurrentVideoId(String videoId) {
        if (android.text.TextUtils.equals(mCurrentVideoId, videoId)) {
            return;
        }

        mCurrentVideoId = videoId;
        notifyDataSetChanged();
    }

    private static final DiffUtil.ItemCallback<Video> DIFF_CALLBACK = new DiffUtil.ItemCallback<Video>() {
        @Override
        public boolean areItemsTheSame(@NonNull Video oldItem, @NonNull Video newItem) {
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

    /** The layout switches at runtime (tablet side column vs under the video): no reusing the other one's rows. */
    @Override
    public int getItemViewType(int position) {
        return mCards ? (mGrid ? 2 : 1) : 0;
    }

    @NonNull
    @Override
    public RelatedViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(mCards ? R.layout.item_mobile_related_card : R.layout.item_mobile_related_video, parent, false);
        RelatedViewHolder holder = new RelatedViewHolder(view, mClickListener, mPressListener, mPressIntentMs);
        if (viewType == 2) {
            com.newtube.mobile.ui.browse.VideoCardAdapter.compactForGrid(holder.mTitle, holder.mSubtitle, holder.mAvatar, null);
        }
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull RelatedViewHolder holder, int position) {
        Video video = getItem(position);
        boolean isCurrent = mCurrentVideoId != null && video != null
                && mCurrentVideoId.equals(video.videoId);
        holder.bind(video, isCurrent);
    }

    @Override
    public void onViewRecycled(@NonNull RelatedViewHolder holder) {
        super.onViewRecycled(holder);
        holder.unbind();
    }

    static class RelatedViewHolder extends RecyclerView.ViewHolder {
        private final ImageView mThumbnail;
        private final TextView mBadge;
        private final ProgressBar mWatchProgress;
        private final TextView mTitle;
        private final TextView mSubtitle;
        private final ImageView mAvatar; // cards only
        private Video mVideo;

        @SuppressLint("ClickableViewAccessibility") // observes only; the row's click still runs
        RelatedViewHolder(@NonNull View itemView, OnRelatedClickListener clickListener,
                @androidx.annotation.Nullable OnRelatedPressListener pressListener, long pressIntentMs) {
            super(itemView);

            mThumbnail = itemView.findViewById(R.id.related_thumbnail);
            // MEETUBE(issue #477): Customization's Video corners, when picked (the card clips the glass).
            if (itemView.findViewById(R.id.related_thumbnail_glass).getParent()
                    instanceof com.google.android.material.card.MaterialCardView) {
                com.google.android.material.card.MaterialCardView card = (com.google.android.material.card.MaterialCardView)
                        itemView.findViewById(R.id.related_thumbnail_glass).getParent();
                card.setRadius(com.newtube.mobile.ui.common.YouTubeMode.cornerPx(itemView.getContext(), false, card.getRadius()));
            }
            mBadge = itemView.findViewById(R.id.related_badge);
            // MEETUBE(up next scroll): the duration pill keeps its plain dark chip (bg_video_badge), no frost.
            // A frosted pill is a blur layer, and under the playing video HWUI re-rendered every visible one
            // on every frame: GPU 11 ms a frame while scrolling vs 2-9 ms without, on a 120 Hz phone.
            mWatchProgress = itemView.findViewById(R.id.related_watch_progress);
            mTitle = itemView.findViewById(R.id.related_title);
            mSubtitle = itemView.findViewById(R.id.related_subtitle);
            mAvatar = itemView.findViewById(R.id.related_avatar);
            if (mAvatar != null) {
                mAvatar.setOnClickListener(v -> {
                    if (mVideo != null && com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter.canOpenChannel(mVideo)) {
                        com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager.chooseChannelPresenter(
                                v.getContext(), mVideo);
                    }
                });
            }

            itemView.setOnClickListener(v -> {
                if (mVideo != null && clickListener != null) {
                    clickListener.onRelatedClick(mVideo, mThumbnail);
                }
            });
            // MEETUBE(issue #66): a hold opens the video's menu, the feeds' (queue, playlist, share...).
            itemView.setOnLongClickListener(v -> {
                if (mVideo == null) {
                    return false;
                }
                com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter
                        .instance(v.getContext()).showMenu(mVideo);
                return true;
            });
            // Issue #131: the list rows' overflow button; the card layout has none.
            View overflow = itemView.findViewById(R.id.related_overflow);
            if (overflow != null) {
                overflow.setOnClickListener(v -> {
                    if (mVideo != null) {
                        com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter
                                .instance(v.getContext()).showMenu(mVideo);
                    }
                });
            }

            if (pressListener != null) {
                PressIntentDetector detector = new PressIntentDetector(
                        android.view.ViewConfiguration.get(itemView.getContext()).getScaledTouchSlop(),
                        pressIntentMs,
                        new PressIntentDetector.Scheduler() {
                            @Override
                            public void postDelayed(Runnable task, long delayMs) {
                                itemView.postDelayed(task, delayMs);
                            }

                            @Override
                            public void remove(Runnable task) {
                                itemView.removeCallbacks(task);
                            }
                        },
                        () -> {
                            if (mVideo != null) {
                                pressListener.onRelatedPress(mVideo);
                            }
                        });
                itemView.setOnTouchListener((v, event) -> detector.onTouch(event));
            }
        }

        void bind(Video video, boolean isCurrent) {
            mVideo = video;
            Context context = itemView.getContext();

            mTitle.setText(video.getTitle());

            // Single subtitle line = "Channel • views • date" (Video.getSecondTitle()). Previously the
            // channel showed twice - once as its own byline (getAuthor(), which is just the channel token
            // extracted from the very same secondTitle) and again at the head of this metadata line, so
            // the two lines were identical whenever views/date were absent. Fall back to the bare channel
            // name when no secondTitle is available.
            CharSequence subtitle = video.getSecondTitle();
            if (subtitle == null || subtitle.length() == 0) {
                subtitle = video.getAuthor();
            }
            if (subtitle != null && subtitle.length() > 0) {
                mSubtitle.setText(subtitle);
                mSubtitle.setVisibility(View.VISIBLE);
            } else {
                mSubtitle.setVisibility(View.GONE);
            }

            bindBadge(video, isCurrent);
            bindProgress(video);
            bindThumbnail(context, video);
            bindAvatar(context, video);
        }

        /** As the feeds' cards (VideoCardAdapter.loadAvatar): the cached picture, else a letter until found. */
        private void bindAvatar(Context context, Video video) {
            if (mAvatar == null) {
                return;
            }
            boolean show = video.videoId != null && !video.isMix() && video.getAuthor() != null;
            mAvatar.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show) {
                return;
            }
            String name = com.newtube.mobile.ui.browse.VideoCardAdapter.VideoViewHolder.leadName(video.getAuthor());
            mAvatar.setContentDescription(video.getAuthor());
            android.graphics.drawable.Drawable letter = com.newtube.mobile.ui.common.ChannelAvatars.placeholder(name);
            String url = com.newtube.mobile.ui.common.ChannelAvatars.get(context, video.channelId, name);
            if (url != null) {
                Glide.with(context).load(url).circleCrop().placeholder(letter).error(letter)
                        .transition(com.newtube.mobile.ui.common.ChannelAvatars.FADE).into(mAvatar);
                return;
            }
            Glide.with(context.getApplicationContext()).clear(mAvatar);
            mAvatar.setImageDrawable(letter);
            com.newtube.mobile.ui.common.ChannelAvatars.fetch(context, video.channelId, name, video.videoId,
                    () -> mVideo == video, found -> {
                if (mVideo == video) {
                    Glide.with(itemView.getContext()).load(found).circleCrop().placeholder(letter)
                            .transition(com.newtube.mobile.ui.common.ChannelAvatars.FADE).into(mAvatar);
                }
            }, false);
        }

        private void bindBadge(Video video, boolean isCurrent) {
            // The playing row takes over the badge slot: in a queue the duration matters far less
            // than knowing where you are, and this needs no extra view in the row layout.
            if (isCurrent) {
                mBadge.setText(R.string.mobile_watch_queue_now_playing);
                com.newtube.mobile.ui.browse.VideoCardAdapter.VideoViewHolder.badgeIcon(mBadge, null);
                mBadge.setVisibility(View.VISIBLE);
                return;
            }

            String badgeText;
            if (video.isLive) {
                badgeText = itemView.getContext().getString(R.string.badge_live);
            } else {
                badgeText = video.badge;
            }

            if (badgeText == null || badgeText.isEmpty()) {
                mBadge.setVisibility(View.GONE);
            } else {
                mBadge.setText(badgeText);
                com.newtube.mobile.ui.browse.VideoCardAdapter.VideoViewHolder.badgeIcon(mBadge, badgeText.equals(video.badge) ? video : null);
                mBadge.setVisibility(View.VISIBLE);
            }
        }

        private void bindProgress(Video video) {
            int progress = video.percentWatched > 0 && video.percentWatched < 1 ? 1 : Math.round(video.percentWatched);

            if (progress > 0 && progress <= 100 && com.newtube.mobile.ui.common.WatchedBar.isShown(itemView.getContext())) {
                mWatchProgress.setProgress(progress);
                mWatchProgress.setVisibility(View.VISIBLE);
            } else {
                mWatchProgress.setVisibility(View.GONE);
            }
        }

        private void bindThumbnail(Context context, Video video) {
            int thumbQuality = MainUIData.instance(context).getThumbQuality();
            String thumbnailUrl = ClickbaitRemover.updateThumbnail(video, thumbQuality);

            // NEWTUBE(net): downsampling happens on the DEVICE, so a 640px sddefault still crosses the
            // wire in full before Glide throws most of it away. Ask the CDN for the row's actual size
            // instead: 12 of these bind at once and the difference is ~1.3 MB vs ~300 KB per open.
            // MEETUBE(up next): a full-width card takes the sharp one Home does; 320-480 px looked blurry on it.
            thumbnailUrl = getItemViewType() == 1
                    ? com.newtube.mobile.ui.browse.VideoCardAdapter.VideoViewHolder.sharp(context, thumbnailUrl)
                    : ClickbaitRemover.fitThumbnail(thumbnailUrl, relatedThumbWidthPx(context));

            // SCROLL-JANK FIX: opaque JPEG thumbs -> RGB_565 halves decode + GPU upload. The thumb view
            // is fixed-dp-sized, so Glide already downsamples to it (no override needed). Only build the
            // fallback request when its URL can actually differ from the primary (never at default quality).
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> request = Glide.with(context)
                    .load(thumbnailUrl)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565)
                    .centerCrop()
                    // Fade network loads in over the placeholder; cache hits skip the transition.
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150));

            String fallbackUrl = video.getCardImageUrl();
            if (fallbackUrl != null && !fallbackUrl.equals(thumbnailUrl)) {
                request = request.error(Glide.with(context)
                        .load(fallbackUrl)
                        .format(DecodeFormat.PREFER_RGB_565)
                        .centerCrop());
            }

            request.into(mThumbnail);
        }

        /** Row thumb width in real pixels, so the CDN rendition is chosen for THIS screen's density. */
        private int relatedThumbWidthPx(Context context) {
            return context.getResources().getDimensionPixelSize(
                    R.dimen.mobile_watch_related_thumb_width);
        }

        void unbind() {
            mVideo = null;
            Glide.with(itemView.getContext().getApplicationContext()).clear(mThumbnail);
            if (mAvatar != null) {
                Glide.with(itemView.getContext().getApplicationContext()).clear(mAvatar);
            }
        }
    }
}
