package com.newtube.mobile.ui.browse;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.newtube.mobile.ui.common.GlassDrawable;
import com.newtube.mobile.ui.common.GlassSource;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(feed-strip, 2.9.8): the horizontal strip at the top of a browse feed, YouTube-style. Home
 * shows topic chips (issue #4: All / Music / Gaming / ...), Subscriptions shows the subscribed
 * channels' avatars (issue #2: All first, a tap filters the feed to that channel). The avatars are
 * the grid's first row (a ConcatAdapter header, full span) and scroll away with the feed; the chips
 * float over the feed instead ({@link #items()} in the activity's chip row), each a liquid-glass pill
 * frosting the page under it - inside the page they would have to sample themselves.
 */
final class FeedStrip extends RecyclerView.Adapter<FeedStrip.Holder> {
    static final int MODE_NONE = 0;
    static final int MODE_CHIPS = 1;
    static final int MODE_AVATARS = 2;

    static final class Item {
        final long id;
        final CharSequence label;
        @Nullable final String imageUrl;
        @Nullable final Object data;

        Item(long id, CharSequence label, @Nullable String imageUrl, @Nullable Object data) {
            this.id = id;
            this.label = label;
            this.imageUrl = imageUrl;
            this.data = data;
        }
    }

    interface Listener {
        void onPicked(Item item);
    }

    private final Listener mListener;
    @Nullable private final GlassSource mGlass;
    private final ItemAdapter mItems = new ItemAdapter();
    @Nullable private com.newtube.mobile.ui.common.GlassChipTrack mTrack;
    private int mMode = MODE_NONE;
    private long mSelected;
    /** The new-upload ring as last drawn: Google's colours, or the accent. */
    private boolean mRainbow;
    /** MEETUBE(all subscriptions): long-press on the avatars' "All". */
    @Nullable private Runnable mOnAllLongPressed;
    // MEETUBE(issue #87): a channel avatar opens its own menu.
    @Nullable private Listener mOnAvatarLongPressed;

    FeedStrip(Listener listener, @Nullable GlassSource glass) {
        mListener = listener;
        mGlass = glass;
    }

    /** The items themselves, for the floating chip row. */
    RecyclerView.Adapter<?> items() {
        return mItems;
    }

    int mode() {
        return mMode;
    }

    /** Shows the strip (or hides it with MODE_NONE / no items); the selected item gets the mark. */
    void show(int mode, List<Item> items, long selected) {
        boolean wasShown = getItemCount() > 0;
        int oldMode = mMode;
        mMode = items == null || items.isEmpty() ? MODE_NONE : mode;
        if (oldMode != mMode) {
            mItems.mList = new ArrayList<>(); // another kind of cell: rebuild, not rebind
            mItems.notifyDataSetChanged();
        }
        mSelected = selected;
        // Always the new items: a refresh brings YouTube's chips back with the same ids but new feeds,
        // and the old ones kept here opened an empty page.
        mItems.mList = items != null ? new ArrayList<>(items) : new ArrayList<>();
        mItems.notifyDataSetChanged();
        boolean shown = getItemCount() > 0;
        if (wasShown && !shown) {
            notifyItemRemoved(0);
        } else if (!wasShown && shown) {
            notifyItemInserted(0);
        }
        syncTrack();
    }

    /** The segment style of the chips (Settings > Customization > Chips style): fed the same items. */
    void setTrack(com.newtube.mobile.ui.common.GlassChipTrack track) {
        mTrack = track;
        track.setOnPicked(index -> {
            if (index < mItems.mList.size() && mItems.mList.get(index).id != mSelected) {
                mListener.onPicked(mItems.mList.get(index));
            }
        });
        syncTrack();
    }

    private void syncTrack() {
        if (mTrack == null) {
            return;
        }
        List<CharSequence> labels = new ArrayList<>();
        int selected = -1;
        if (mMode == MODE_CHIPS) {
            for (int i = 0; i < mItems.mList.size(); i++) {
                labels.add(mItems.mList.get(i).label);
                if (mItems.mList.get(i).id == mSelected) {
                    selected = i;
                }
            }
        }
        mTrack.setChips(labels);
        mTrack.setSelected(selected);
    }

    void setOnAllLongPressed(@Nullable Runnable onAllLongPressed) {
        mOnAllLongPressed = onAllLongPressed;
    }

    void setOnAvatarLongPressed(@Nullable Listener onAvatarLongPressed) {
        mOnAvatarLongPressed = onAvatarLongPressed;
    }

    /** Back on screen: Customize may have changed the new-upload ring. */
    void syncRing(Context context) {
        if (mMode == MODE_AVATARS && mRainbow != com.newtube.mobile.ui.common.NewUploads.isRainbow(context)) {
            mItems.notifyDataSetChanged();
        }
    }

    void select(long selected) {
        mSelected = selected;
        mItems.notifyDataSetChanged();
        syncTrack();
    }

    long selected() {
        return mSelected;
    }

    @Override
    public int getItemCount() {
        return mMode == MODE_AVATARS ? 1 : 0; // chips float (items()), only avatars sit in the grid
    }

    @Override
    public int getItemViewType(int position) {
        return R.id.mobile_feed_strip; // its own type: never confused with a card in the ConcatAdapter
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        RecyclerView row = new RecyclerView(parent.getContext());
        row.setId(R.id.mobile_feed_strip);
        row.setLayoutManager(new LinearLayoutManager(parent.getContext(), RecyclerView.HORIZONTAL, false));
        row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        int pad = dp(parent.getContext(), 12);
        // 16dp gutter like the cards; each chip carries an 8dp right margin, so the end pad is 8
        row.setPadding(dp(parent.getContext(), 16), dp(parent.getContext(), 4), dp(parent.getContext(), 8), dp(parent.getContext(), 8));
        row.setClipToPadding(false);
        row.setItemAnimator(null);
        // The feed scrolls vertically; a sideways drag on the strip is the strip's.
        row.setNestedScrollingEnabled(false);
        return new Holder(row);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        RecyclerView row = (RecyclerView) holder.itemView;
        if (row.getAdapter() != mItems) {
            row.setAdapter(mItems);
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        Holder(@NonNull View itemView) {
            super(itemView);
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private boolean channelPicked() {
        for (Item item : mItems.mList) {
            if (item.id == mSelected) {
                return item.data instanceof com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
            }
        }
        return false;
    }

    private final class ItemAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        List<Item> mList = new ArrayList<>();

        @Override
        public int getItemCount() {
            return mList.size();
        }

        @Override
        public int getItemViewType(int position) {
            return mMode;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();
            View view;
            if (viewType == MODE_AVATARS) {
                LinearLayout cell = new LinearLayout(context);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setLayoutParams(new RecyclerView.LayoutParams(dp(context, 72), ViewGroup.LayoutParams.WRAP_CONTENT));
                cell.setPadding(0, dp(context, 4), 0, 0);
                ImageView avatar = new ImageView(context);
                avatar.setId(android.R.id.icon);
                avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
                // MEETUBE(issue #73): a channel seen live gets the glowing red ring over its avatar.
                android.widget.FrameLayout avatarBox = new android.widget.FrameLayout(context);
                avatarBox.addView(avatar, new android.widget.FrameLayout.LayoutParams(dp(context, 56), dp(context, 56)));
                com.newtube.mobile.ui.common.LiveRingView ring = new com.newtube.mobile.ui.common.LiveRingView(context, null);
                ring.setId(android.R.id.icon2);
                ring.setVisibility(View.GONE);
                avatarBox.addView(ring, new android.widget.FrameLayout.LayoutParams(dp(context, 56), dp(context, 56)));
                // MEETUBE(issue #582): how many new uploads the channel has.
                TextView badge = new TextView(context);
                badge.setId(android.R.id.text2);
                badge.setGravity(Gravity.CENTER);
                badge.setIncludeFontPadding(false);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11); // the badge doesn't grow with the font
                badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                int accent = ContextCompat.getColor(context, R.color.meetube_accent);
                badge.setTextColor(androidx.core.graphics.ColorUtils.calculateContrast(0xFFFFFFFF, accent | 0xFF000000) >= 3
                        ? 0xFFFFFFFF : 0xFF000000); // light accents (Honey, Pearl) take a dark number
                badge.setMinWidth(dp(context, 20));
                badge.setPadding(dp(context, 5), 0, dp(context, 5), 0);
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(dp(context, 10));
                pill.setColor(accent);
                pill.setStroke(dp(context, 2), ContextCompat.getColor(context, R.color.mobile_color_background));
                badge.setBackground(pill);
                avatarBox.addView(badge, new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 20), Gravity.TOP | Gravity.END));
                cell.addView(avatarBox, new LinearLayout.LayoutParams(dp(context, 56), dp(context, 56)));
                TextView name = new TextView(context);
                name.setId(android.R.id.text1);
                name.setSingleLine();
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setGravity(Gravity.CENTER_HORIZONTAL);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nameLp.topMargin = dp(context, 6);
                nameLp.leftMargin = nameLp.rightMargin = dp(context, 2);
                cell.addView(name, nameLp);
                view = cell;
            } else {
                TextView chip = new TextView(context);
                chip.setId(android.R.id.text1);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(dp(context, 34));
                chip.setPadding(dp(context, 14), 0, dp(context, 14), 0);
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 36));
                lp.rightMargin = dp(context, 8);
                chip.setLayoutParams(lp);
                chip.setElevation(dp(context, 4));
                // MEETUBE(glass): frosted, saturated feed under each pill (liquid: grain + rim too);
                // made once per cell - apply() hooks a pre-draw listener.
                GlassDrawable.applyPage(chip, mGlass, 0);
                chip.setTag(R.id.mobile_feed_strip, chip.getBackground());
                view = chip;
            }
            view.setClickable(true);
            view.setFocusable(true);
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Item item = mList.get(position);
            Context context = holder.itemView.getContext();
            boolean selected = item.id == mSelected;
            TextView label = holder.itemView.findViewById(android.R.id.text1);
            label.setText(item.label);
            if (mMode == MODE_AVATARS) {
                // YouTube: picking one channel fades the others; "All" keeps every avatar lit.
                boolean dim = channelPicked() && !selected;
                holder.itemView.setAlpha(dim ? 0.45f : 1f);
                label.setTextColor(ContextCompat.getColor(context, selected
                        ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
                ImageView avatar = holder.itemView.findViewById(android.R.id.icon);
                boolean isChannel = item.data instanceof com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
                if (isChannel) {
                    avatar.setBackground(null);
                    avatar.setImageDrawable(null);
                    Glide.with(context).load(item.imageUrl).circleCrop()
                            .placeholder(R.drawable.ic_watch_channel_placeholder)
                            .error(R.drawable.ic_watch_channel_placeholder).into(avatar);
                } else {
                    // "All" and "On this phone": a plain disc with a glyph, the item's own or the grid.
                    Glide.with(context).clear(avatar);
                    GradientDrawable disc = new GradientDrawable();
                    disc.setShape(GradientDrawable.OVAL);
                    disc.setColor(ContextCompat.getColor(context, R.color.mobile_color_pill));
                    avatar.setBackground(disc);
                    avatar.setScaleType(ImageView.ScaleType.CENTER);
                    avatar.setImageResource(item.data instanceof Integer
                            ? (Integer) item.data : R.drawable.ic_nav_subscriptions_outline);
                    avatar.setColorFilter(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
                }
                if (isChannel) {
                    avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    avatar.clearColorFilter();
                }
                com.liskovsoft.smartyoutubetv2.common.app.models.data.Video channel =
                        item.data instanceof com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
                                ? (com.liskovsoft.smartyoutubetv2.common.app.models.data.Video) item.data : null;
                boolean live = channel != null && com.newtube.mobile.ui.common.LiveRingView.isLive(channel.channelId);
                int fresh = channel != null ? com.newtube.mobile.ui.common.NewUploads.count(context, channel) : 0;
                if (fresh != 0 && !live) {
                    mRainbow = com.newtube.mobile.ui.common.NewUploads.isRainbow(context);
                    avatar.setBackground(com.newtube.mobile.ui.common.NewUploads.ring(context, mRainbow, dp(context, 2)));
                }
                com.newtube.mobile.ui.common.LiveRingView.bind(holder.itemView.findViewById(android.R.id.icon2), avatar,
                        live, fresh != 0 ? dp(context, 4) : 0);
                TextView badge = holder.itemView.findViewById(android.R.id.text2);
                badge.setVisibility(fresh > 0 ? View.VISIBLE : View.GONE);
                badge.setText(fresh > 9 ? "9+" : String.valueOf(fresh));
                badge.setContentDescription(context.getString(R.string.mobile_feed_new_uploads, fresh));
            } else {
                // The picked chip is a solid light pill on the glass row, the rest are glass.
                if (selected) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(dp(context, 18));
                    bg.setColor(GlassDrawable.pickedPill(context));
                    label.setBackground(bg);
                } else {
                    label.setBackground((android.graphics.drawable.Drawable) label.getTag(R.id.mobile_feed_strip));
                }
                label.setTextColor(selected ? GlassDrawable.pickedInk(context) : GlassDrawable.pageInk(context));
            }
            holder.itemView.setOnClickListener(v -> {
                // MEETUBE(issue #87): a picked avatar can widen the feed to All.
                if (item.id != mSelected || (mMode == MODE_AVATARS && item.data != null)) {
                    mListener.onPicked(item);
                }
            });
            boolean allAvatar = mMode == MODE_AVATARS && item.data == null && mOnAllLongPressed != null;
            boolean channelAvatar = mMode == MODE_AVATARS && item.data != null && mOnAvatarLongPressed != null;
            holder.itemView.setOnLongClickListener(allAvatar || channelAvatar ? v -> {
                if (allAvatar) {
                    mOnAllLongPressed.run();
                } else {
                    mOnAvatarLongPressed.onPicked(item);
                }
                return true;
            } : null);
            holder.itemView.setLongClickable(allAvatar || channelAvatar);
        }
    }
}
