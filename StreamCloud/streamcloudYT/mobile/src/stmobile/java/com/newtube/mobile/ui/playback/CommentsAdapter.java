package com.newtube.mobile.ui.playback;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MetaSeparator;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * NEWTUBE(comments-panel): the rows of one page of {@link CommentsPanel} - the comments list, or a
 * replies page. In order: the comment a replies page is about and its "N replies" line (replies
 * page only), loading skeletons while the first page is on its way, the comments, and a footer
 * (two skeletons while the next page loads, or a retry row when it failed).
 *
 * <p>Rows have stable ids, and a like updates only its own row's like views (a payload), so no
 * avatar reloads and nothing else moves. "Read more" is the text view's own business
 * ({@link CommentTextView}); the entry just remembers it.</p>
 *
 * <p>NEWTUBE(write-comments): an "Add a comment…" / "Add a reply…" row heads each page (after the
 * replies page's comment and label), every comment but the replies page's own has a Reply
 * button, and a ⋮ that on the person's own comments has Edit and Delete.</p>
 */
final class CommentsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface Listener {
        void onLikeClicked(Entry entry);
        void onDislikeClicked(Entry entry);
        /** The avatar: the commenter's channel. */
        void onAuthorClicked(Entry entry);
        void onRepliesClicked(Entry entry);
        void onLinkClicked(CommentItem.Span span);
        void onCopy(Entry entry);
        void onRetry();

        // NEWTUBE(write-comments)
        void onReplyClicked(Entry entry);
        void onMoreClicked(Entry entry, View anchor);
        void onDeleteClicked(Entry entry);
        /** MEETUBE(issue #139): "Translate to …" / "See original" under the comment. */
        void onTranslateClicked(Entry entry);
        /** Find out, off the main thread, whether {@link Entry#foreign}; rebind with PAYLOAD_TRANSLATE if so. */
        void onDetectLanguage(Entry entry);
        /** The signed-in person wrote it: its ⋮ has Edit and Delete. */
        boolean isOwnComment(Entry entry);
    }

    /** One comment and what the person did to it here (their like, whether it is unfolded). */
    static final class Entry {
        private static long sNextId = 1;

        final long id = sNextId++;
        /** MEETUBE(issue #483): swapped for the edited text after an edit ({@link #edited}). */
        CommentItem item;
        final boolean isReply;
        boolean liked;
        boolean disliked;
        @Nullable
        String likeCount;
        boolean expanded;
        /**
         * NEWTUBE(write-comments): replies the person posted to it here, newest first. The panel
         * shares one list among every entry of the same comment (Top and Newest each have theirs).
         */
        List<Entry> postedReplies = new ArrayList<>();
        /** MEETUBE(issue #139): the comment in the app's language, once fetched; shown while {@link #translated}. */
        @Nullable
        String translation;
        boolean translated;
        /** Written in another language than the app's (it gets "Translate to …"); null = not asked yet. */
        @Nullable
        Boolean foreign;
        @Nullable
        private CharSequence mText;

        Entry(CommentItem item, boolean isReply) {
            this.item = item;
            this.isReply = isReply;
            this.liked = item.isLiked();
            this.disliked = item.isDisliked();
            this.likeCount = item.getLikeCount();
        }

        boolean hasReplies() {
            return !isReply && item.getNestedCommentsKey() != null
                    && (hasCountedReplies() || !postedReplies.isEmpty());
        }

        /** "12 replies" as YouTube counts them, or the ones posted here on a comment that had none. */
        @Nullable
        CharSequence replyLabel(Context context) {
            if (hasCountedReplies()) {
                return item.getReplyCount();
            }
            int posted = postedReplies.size();
            return posted == 0 ? null
                    : context.getResources().getQuantityString(R.plurals.mobile_comments_replies, posted, posted);
        }

        private boolean hasCountedReplies() {
            String count = item.getReplyCount();
            return !TextUtils.isEmpty(count) && !"0".equals(count.trim());
        }

        /** MEETUBE(issue #483): the person edited it: its text from now on, the rest as it was. */
        void edited(CommentItem now) {
            item = now;
            mText = null;
            translation = null;
            translated = false;
            foreign = null;
        }

        /** NEWTUBE(theme): the styled text carries the link colour; build it again on next bind. */
        void forgetStyledText() {
            mText = null;
        }
    }

    static final int FOOTER_NONE = 0;
    static final int FOOTER_LOADING = 1;
    static final int FOOTER_RETRY = 2;

    private static final int TYPE_COMMENT = 0;
    private static final int TYPE_PARENT = 1;
    private static final int TYPE_LABEL = 2;
    private static final int TYPE_SKELETON = 3;
    private static final int TYPE_RETRY = 4;

    static final Object PAYLOAD_LIKE = new Object();
    /** MEETUBE(issue #139): the text and its "Translate to …" line only. */
    static final Object PAYLOAD_TRANSLATE = new Object();
    private static final int FOOTER_SKELETONS = 2;
    private static final long ID_LABEL = -2;
    private static final long ID_RETRY = -3;
    private static final long ID_SKELETON_BASE = -100;

    private final Listener mListener;
    @Nullable
    private Entry mParent;
    @Nullable
    private CharSequence mParentLabel;
    private int mSkeletons;
    private final List<Entry> mItems = new ArrayList<>();
    /** MEETUBE(threads): the rows as they came; {@link #mItems} is them in thread order. */
    private final List<Entry> mSource = new ArrayList<>();
    private int[] mDepths = new int[0];
    private boolean[] mRootsAfter = new boolean[0];
    private boolean[] mBranchGoesOn = new boolean[0];
    private boolean mThreaded;
    private int mFooter = FOOTER_NONE;
    @Nullable
    private String mCreatorHandle;

    CommentsAdapter(Listener listener) {
        mListener = listener;
        setHasStableIds(true);
    }

    // ---------------------------------------------------------------------------------
    // Content
    // ---------------------------------------------------------------------------------

    /** Replace everything: a sort switch, a replies page opening, a reset. */
    void setContent(@Nullable Entry parent, @Nullable CharSequence parentLabel, List<Entry> items,
                    int skeletons, int footer) {
        mParent = parent;
        mParentLabel = parentLabel;
        mSource.clear();
        mSource.addAll(items);
        mItems.clear();
        mItems.addAll(thread());
        mSkeletons = items.isEmpty() ? skeletons : 0;
        mFooter = footer;
        notifyDataSetChanged();
    }

    /** The first page landed: the skeletons leave and the comments fade in where they were. */
    void showFirstPage(List<Entry> items, int footer) {
        int start = headerCount();
        if (mSkeletons > 0) {
            int skeletons = mSkeletons;
            mSkeletons = 0;
            notifyItemRangeRemoved(start, skeletons);
        }
        int oldItems = mItems.size();
        if (oldItems > 0) {
            mItems.clear();
            notifyItemRangeRemoved(start, oldItems);
        }
        mSource.clear();
        mSource.addAll(items);
        mItems.addAll(thread());
        notifyItemRangeInserted(start, items.size());
        setFooter(footer);
    }

    /** MEETUBE(timed): the rows in a new order, a page merged in by time. Ids are stable. */
    void replaceAll(List<Entry> items, int footer) {
        mSource.clear();
        mSource.addAll(items);
        mItems.clear();
        mItems.addAll(thread());
        mSkeletons = 0;
        mFooter = footer;
        notifyDataSetChanged();
    }

    /** A further page: rows go on after the last one. */
    void append(List<Entry> more, int footer) {
        int start = headerCount() + mSkeletons + mItems.size();
        mSource.addAll(more);
        List<Entry> now = thread();
        if (!now.subList(0, mItems.size()).equals(mItems)) {
            // MEETUBE(threads): a new reply answers one higher up and goes under it.
            mItems.clear();
            mItems.addAll(now);
            mFooter = footer;
            notifyDataSetChanged();
            return;
        }
        mItems.clear();
        mItems.addAll(now);
        // The footer is replaced first, so the new rows arrive where the loading rows were.
        int oldFooter = footerCount();
        mFooter = FOOTER_NONE;
        if (oldFooter > 0) {
            notifyItemRangeRemoved(start, oldFooter);
        }
        notifyItemRangeInserted(start, more.size());
        setFooter(footer);
    }

    void setFooter(int footer) {
        if (mFooter == footer) {
            return;
        }
        int start = headerCount() + mSkeletons + mItems.size();
        int old = footerCount();
        mFooter = footer;
        int now = footerCount();
        if (old > 0) {
            notifyItemRangeRemoved(start, old);
        }
        if (now > 0) {
            notifyItemRangeInserted(start, now);
        }
    }

    int getFooter() {
        return mFooter;
    }

    /** The replies page's "N replies" line (a reply posted to a comment that had none). */
    void setParentLabel(@Nullable CharSequence label) {
        mParentLabel = label;
        if (mParent != null) {
            notifyItemChanged(1);
        }
    }

    /** Every row showing this comment (the replies page's own included) binds again. */
    void notifyComment(@Nullable String commentId) {
        if (commentId == null) {
            return;
        }
        if (mParent != null && commentId.equals(mParent.item.getId())) {
            notifyItemChanged(0);
        }
        for (int i = 0; i < mItems.size(); i++) {
            if (commentId.equals(mItems.get(i).item.getId())) {
                notifyItemChanged(headerCount() + mSkeletons + i);
            }
        }
    }

    /** A comment the person just posted: first, under the header rows. */
    void insertAtTop(Entry entry) {
        mSource.add(0, entry);
        List<Entry> now = thread();
        boolean onTop = now.get(0) == entry && now.subList(1, now.size()).equals(mItems);
        mItems.clear();
        mItems.addAll(now);
        if (onTop) {
            notifyItemInserted(headerCount() + mSkeletons);
        } else {
            notifyDataSetChanged();
        }
    }

    /** A deleted comment leaves (every row showing it: the same comment may be two entries). */
    void removeComment(@Nullable String commentId) {
        if (commentId == null) {
            return;
        }
        for (int i = mItems.size() - 1; i >= 0; i--) {
            if (commentId.equals(mItems.get(i).item.getId())) {
                mItems.remove(i);
                notifyItemRemoved(headerCount() + mSkeletons + i);
            }
        }
        for (int i = mSource.size() - 1; i >= 0; i--) {
            if (commentId.equals(mSource.get(i).item.getId())) {
                mSource.remove(i);
            }
        }
        List<Entry> now = thread();
        if (!now.equals(mItems)) { // its answers move up a level
            mItems.clear();
            mItems.addAll(now);
            notifyDataSetChanged();
        }
    }

    // ---------------------------------------------------------------------------------
    // MEETUBE(threads): who answers whom on a replies page
    // ---------------------------------------------------------------------------------

    private static final Pattern MENTION = Pattern.compile("^@([\\p{L}\\p{N}._-]+)");

    /**
     * The rows in thread order, and each one's depth: on a replies page a reply that opens with
     * the "@handle" of someone who replied before it goes under that reply (one level: an answer
     * to an answer joins the same branch); every other reply hangs off the page's own comment.
     * Elsewhere the rows stay as they came, at depth 0.
     */
    private List<Entry> thread() {
        int count = mSource.size();
        mDepths = new int[count];
        mRootsAfter = new boolean[count];
        mBranchGoesOn = new boolean[count];
        if (mParent == null || !mThreaded) {
            return new ArrayList<>(mSource);
        }
        String op = handle(mParent.item.getAuthorName());
        List<Entry> roots = new ArrayList<>();
        java.util.Map<Entry, List<Entry>> answers = new java.util.HashMap<>();
        java.util.Map<String, Entry> branchOf = new java.util.HashMap<>();
        for (Entry entry : mSource) {
            String message = entry.item.getMessage();
            Matcher mention = MENTION.matcher(message != null ? message.trim() : "");
            String to = mention.find() ? mention.group(1).toLowerCase(java.util.Locale.ROOT) : null;
            Entry root = to != null && !to.equals(op) ? branchOf.get(to) : null;
            if (root == null) {
                roots.add(entry);
                answers.put(entry, new ArrayList<>());
            } else {
                answers.get(root).add(entry);
            }
            String author = handle(entry.item.getAuthorName());
            if (author != null) {
                branchOf.put(author, root != null ? root : entry);
            }
        }
        List<Entry> ordered = new ArrayList<>(count);
        for (Entry root : roots) {
            mDepths[ordered.size()] = 1;
            ordered.add(root);
            for (Entry answer : answers.get(root)) {
                mDepths[ordered.size()] = 2;
                ordered.add(answer);
            }
        }
        boolean rootLater = false;
        for (int i = count - 1; i >= 0; i--) {
            mRootsAfter[i] = rootLater;
            rootLater |= mDepths[i] == 1;
            mBranchGoesOn[i] = i + 1 < count && mDepths[i + 1] == 2;
        }
        return ordered;
    }

    @Nullable
    private static String handle(@Nullable String author) {
        if (author == null) {
            return null;
        }
        String name = author.trim();
        while (name.startsWith("@")) {
            name = name.substring(1);
        }
        return name.isEmpty() ? null : name.toLowerCase(java.util.Locale.ROOT);
    }

    /** Settings' "Thread lines in replies"; read as a replies page opens. */
    void setThreaded(boolean threaded) {
        mThreaded = threaded;
    }

    /** 0 off a replies page or on a row that is not a reply; 1 a reply; 2 an answer to one. */
    int threadDepth(int position) {
        int index = position - headerCount() - mSkeletons;
        return mParent != null && mThreaded && index >= 0 && index < mDepths.length ? mDepths[index] : 0;
    }

    /** Another reply (depth 1) comes below this row: the page comment's line runs on through it. */
    boolean threadRootsAfter(int position) {
        int index = position - headerCount() - mSkeletons;
        if (mParent == null || !mThreaded || index >= mDepths.length) {
            return false;
        }
        return index < 0 ? mDepths.length > 0 : mRootsAfter[index];
    }

    /** The next row answers this branch: a line runs on down from this row. */
    boolean threadBranchGoesOn(int position) {
        int index = position - headerCount() - mSkeletons;
        return mParent != null && mThreaded && index >= 0 && index < mDepths.length && mBranchGoesOn[index];
    }

    void setCreatorHandle(@Nullable String handle) {
        if (!Objects.equals(mCreatorHandle, handle)) {
            mCreatorHandle = handle;
            notifyItemRangeChanged(0, getItemCount());
        }
    }

    void notifyEntry(Entry entry, @Nullable Object payload) {
        if (entry == mParent) {
            notifyItemChanged(0, payload);
            return;
        }
        int index = mItems.indexOf(entry);
        if (index >= 0) {
            notifyItemChanged(headerCount() + mSkeletons + index, payload);
        }
    }

    /** Adapter position of this comment's row (the same object, as the watch page's card holds), or -1. */
    int positionOf(CommentItem item) {
        for (int i = 0; i < mItems.size(); i++) {
            if (mItems.get(i).item == item) {
                return headerCount() + mSkeletons + i;
            }
        }
        return -1;
    }

    /** Adapter position of the last comment (not a skeleton or footer), or -1. */
    int lastCommentPosition() {
        return mItems.isEmpty() ? -1 : headerCount() + mSkeletons + mItems.size() - 1;
    }

    private int headerCount() {
        return mParent != null ? 2 : 0;
    }

    private int footerCount() {
        switch (mFooter) {
            case FOOTER_LOADING:
                return FOOTER_SKELETONS;
            case FOOTER_RETRY:
                return 1;
            default:
                return 0;
        }
    }

    // ---------------------------------------------------------------------------------
    // Adapter
    // ---------------------------------------------------------------------------------

    @Override
    public int getItemCount() {
        return headerCount() + mSkeletons + mItems.size() + footerCount();
    }

    @Override
    public int getItemViewType(int position) {
        int header = headerCount();
        if (position < header) {
            return position == 0 ? TYPE_PARENT : TYPE_LABEL;
        }
        position -= header;
        if (position < mSkeletons) {
            return TYPE_SKELETON;
        }
        position -= mSkeletons;
        if (position < mItems.size()) {
            return TYPE_COMMENT;
        }
        return mFooter == FOOTER_RETRY ? TYPE_RETRY : TYPE_SKELETON;
    }

    @Override
    public long getItemId(int position) {
        int header = headerCount();
        if (position < header) {
            return position == 0 ? mParent.id : ID_LABEL;
        }
        position -= header;
        if (position < mSkeletons) {
            return ID_SKELETON_BASE - position;
        }
        position -= mSkeletons;
        if (position < mItems.size()) {
            return mItems.get(position).id;
        }
        position -= mItems.size();
        return mFooter == FOOTER_RETRY ? ID_RETRY : ID_SKELETON_BASE - 50 - position;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case TYPE_LABEL:
                return new SimpleVH(inflater.inflate(R.layout.item_mobile_comment_label, parent, false));
            case TYPE_SKELETON:
                return new SkeletonVH(inflater.inflate(R.layout.item_mobile_comment_skeleton, parent, false));
            case TYPE_RETRY: {
                SimpleVH holder = new SimpleVH(inflater.inflate(R.layout.item_mobile_comment_retry, parent, false));
                holder.itemView.findViewById(R.id.comment_retry).setOnClickListener(v -> mListener.onRetry());
                return holder;
            }
            default:
                return new CommentVH(inflater.inflate(R.layout.item_mobile_comment, parent, false),
                        viewType == TYPE_PARENT, mListener);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        onBindViewHolder(holder, position, java.util.Collections.emptyList());
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (holder instanceof CommentVH) {
            Entry entry = position == 0 && mParent != null ? mParent : mItems.get(position - headerCount() - mSkeletons);
            CommentVH comment = (CommentVH) holder;
            if (payloads.contains(PAYLOAD_LIKE)) {
                comment.bindLike(true);
            } else if (payloads.contains(PAYLOAD_TRANSLATE)) {
                comment.bindMessage();
            } else {
                comment.bind(entry, mCreatorHandle);
            }
            if (position > 0 || mParent == null) {
                // MEETUBE(threads): replies step in under the line that joins them (ThreadLines).
                View row = holder.itemView;
                int start = dp(row.getContext(), 12 + ThreadLines.INDENT_DP * threadDepth(position));
                if (row.getPaddingStart() != start) {
                    row.setPaddingRelative(start, row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
                }
            }
        } else if (getItemViewType(position) == TYPE_LABEL) {
            ((TextView) holder.itemView).setText(mParentLabel);
        } else if (getItemViewType(position) == TYPE_RETRY) {
            // A replies page whose first page failed has nothing to be "more" than.
            ((TextView) holder.itemView.findViewById(R.id.comment_retry_message)).setText(
                    mParent != null && mItems.isEmpty()
                            ? R.string.mobile_comments_replies_load_error : R.string.mobile_load_more_error);
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof CommentVH) {
            ((CommentVH) holder).recycle();
        }
    }

    // ---------------------------------------------------------------------------------
    // Rows
    // ---------------------------------------------------------------------------------

    private static final class SimpleVH extends RecyclerView.ViewHolder {
        SimpleVH(@NonNull View itemView) {
            super(itemView);
        }
    }

    /** MEETUBE(bidi): Unicode first-strong isolate and its end. */
    private static final String FSI = "⁨";
    private static final String PDI = "⁩";

    /**
     * MEETUBE(bidi): a comment reads in the direction of its first letter. Invisible direction marks
     * (LRM/RLM/ALM) are skipped: an "RLM 0:16" reply right-aligned itself though it has no letters.
     * No letter at all: the app language's direction.
     */
    static int textDirection(@Nullable CharSequence text) {
        int length = text != null ? text.length() : 0;
        for (int i = 0; i < length; ) {
            int cp = Character.codePointAt(text, i);
            i += Character.charCount(cp);
            if (cp == 0x200E || cp == 0x200F || cp == 0x061C) {
                continue;
            }
            byte dir = Character.getDirectionality(cp);
            if (dir == Character.DIRECTIONALITY_LEFT_TO_RIGHT) {
                return View.TEXT_DIRECTION_LTR;
            }
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) {
                return View.TEXT_DIRECTION_RTL;
            }
        }
        return View.TEXT_DIRECTION_LOCALE;
    }

    /** A round avatar near its drawn size, or the placeholder. */
    static void loadAvatar(ImageView view, @Nullable String url, int sizePx) {
        Context context = view.getContext();
        if (TextUtils.isEmpty(url)) {
            Glide.with(context).clear(view);
            view.setImageResource(R.drawable.ic_watch_channel_placeholder);
            return;
        }
        Glide.with(context)
                .load(url)
                .override(sizePx)
                .circleCrop()
                .placeholder(R.drawable.ic_watch_channel_placeholder)
                .error(R.drawable.ic_watch_channel_placeholder)
                .into(view);
    }

    /** A comment-shaped loading row; its root shimmers itself (ShimmerLinearLayout). */
    private static final class SkeletonVH extends RecyclerView.ViewHolder {
        SkeletonVH(@NonNull View itemView) {
            super(itemView);
        }
    }

    static final class CommentVH extends RecyclerView.ViewHolder implements CommentTextView.Listener {
        private static final Pattern AVATAR_SIZE = Pattern.compile("=s\\d+-");
        private static final long LIKE_POP_MS = 260;
        private static final long COUNT_ROLL_MS = 200;

        private final boolean mIsParent;
        private final Listener mListener;
        private final ImageView mAvatar;
        private final View mPinned;
        private final TextView mPinnedLabel;
        private final TextView mMeta;
        private final CommentTextView mMessage;
        private final ImageView mImage;
        private final View mLike;
        private final ImageView mLikeIcon;
        private final View mLikeCountBox;
        private final TextView mLikeCount;
        private final TextView mLikeCountNext;
        private final View mDislike;
        private final ImageView mDislikeIcon;
        private final View mReplies;
        private final TextView mRepliesLabel;
        private final View mReply;
        private final View mMore;
        private final TextView mTranslate;
        private final int mAvatarPx;
        private final int mHandleColor;
        private final int mCreatorPill;
        private final int mLinkColor;
        @Nullable
        private Entry mEntry;
        @Nullable
        private Animator mLikeAnimator;

        CommentVH(@NonNull View itemView, boolean isParent, Listener listener) {
            super(itemView);
            mIsParent = isParent;
            mListener = listener;
            Context context = itemView.getContext();
            mAvatar = itemView.findViewById(R.id.comment_avatar);
            mPinned = itemView.findViewById(R.id.comment_pinned);
            mPinnedLabel = itemView.findViewById(R.id.comment_pinned_label);
            mMeta = itemView.findViewById(R.id.comment_meta);
            mMessage = itemView.findViewById(R.id.comment_message);
            mImage = itemView.findViewById(R.id.comment_image);
            mImage.setClipToOutline(true); // the rounded block behind it
            mLike = itemView.findViewById(R.id.comment_like);
            mLikeIcon = itemView.findViewById(R.id.comment_like_icon);
            mLikeCountBox = itemView.findViewById(R.id.comment_like_count_box);
            mLikeCount = itemView.findViewById(R.id.comment_like_count);
            mLikeCountNext = itemView.findViewById(R.id.comment_like_count_next);
            mDislike = itemView.findViewById(R.id.comment_dislike);
            mDislikeIcon = itemView.findViewById(R.id.comment_dislike_icon);
            mReplies = itemView.findViewById(R.id.comment_replies);
            mRepliesLabel = itemView.findViewById(R.id.comment_replies_label);
            mReply = itemView.findViewById(R.id.comment_reply);
            mMore = itemView.findViewById(R.id.comment_more);
            mTranslate = itemView.findViewById(R.id.comment_translate);
            mTranslate.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onTranslateClicked(mEntry);
                }
            });
            mAvatarPx = context.getResources().getDimensionPixelSize(R.dimen.mobile_comment_avatar);
            mHandleColor = ContextCompat.getColor(context, R.color.mobile_color_comment_handle);
            mCreatorPill = ContextCompat.getColor(context, R.color.mobile_color_comment_creator_pill);
            mLinkColor = ContextCompat.getColor(context, R.color.mobile_color_link);

            if (isParent) {
                int ground = ContextCompat.getColor(context, R.color.mobile_color_comment_parent);
                itemView.setBackgroundColor(ground);
                itemView.setPadding(itemView.getPaddingLeft(), itemView.getPaddingTop(),
                        itemView.getPaddingRight(), itemView.getPaddingBottom() + dp(context, 6));
                mMessage.setFoldable(false);
            }
            mMessage.setListener(this);
            mLike.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onLikeClicked(mEntry);
                }
            });
            mDislike.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onDislikeClicked(mEntry);
                }
            });
            mAvatar.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onAuthorClicked(mEntry);
                }
            });
            mReplies.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onRepliesClicked(mEntry);
                }
            });
            // The replies page's own comment is answered from its "Add a reply…" row.
            mReply.setVisibility(isParent ? View.GONE : View.VISIBLE);
            mReply.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onReplyClicked(mEntry);
                }
            });
            mMore.setOnClickListener(v -> {
                if (mEntry != null) {
                    mListener.onMoreClicked(mEntry, v);
                }
            });
            itemView.setOnLongClickListener(v -> {
                if (mEntry != null) {
                    mListener.onCopy(mEntry);
                    return true;
                }
                return false;
            });
            // MEETUBE(issue #78): like YouTube - a tap opens the replies, a double tap likes.
            android.view.GestureDetector rowGestures = new android.view.GestureDetector(context,
                    new android.view.GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onSingleTapConfirmed(@NonNull android.view.MotionEvent e) {
                            onRowTapped();
                            return true;
                        }

                        @Override
                        public boolean onDoubleTap(@NonNull android.view.MotionEvent e) {
                            onRowDoubleTapped();
                            return true;
                        }
                    });
            itemView.setOnTouchListener((v, e) -> {
                rowGestures.onTouchEvent(e);
                return false; // the row's own long press (copy) still runs
            });
            // TalkBack reads a comment as one item and offers its actions there; the like and
            // replies buttons stay reachable on their own too.
            ViewCompat.setScreenReaderFocusable(itemView, true);
            ViewCompat.setAccessibilityDelegate(itemView, new RowAccessibility());
        }

        void bind(Entry entry, @Nullable String creatorHandle) {
            if (mEntry != entry) {
                cancelLikeAnimation();
            }
            mEntry = entry;
            Context context = itemView.getContext();
            CommentItem item = entry.item;

            String pinned = item.getPinnedLabel();
            mPinned.setVisibility(TextUtils.isEmpty(pinned) ? View.GONE : View.VISIBLE);
            mPinnedLabel.setText(pinned);

            mMeta.setText(buildMeta(item, creatorHandle));

            if (entry.mText == null) {
                entry.mText = buildText(item, mListener, mLinkColor);
            }
            bindMessage();
            mMessage.setExpanded(mIsParent || entry.expanded, false);
            bindImage(item);

            bindLike(false);

            boolean replies = !mIsParent && entry.hasReplies();
            mReplies.setVisibility(replies ? View.VISIBLE : View.GONE);
            if (replies) {
                mRepliesLabel.setText(entry.replyLabel(context));
            }

            loadAvatar(mAvatar, avatarUrl(item.getAuthorPhoto()), mAvatarPx);
        }

        /**
         * MEETUBE(issue #139): the comment, or its translation; under it YouTube's "Translate to
         * English" once the comment reads as another language, "See original" after.
         */
        void bindMessage() {
            Entry entry = mEntry;
            if (entry == null) {
                return;
            }
            CharSequence text = entry.translated && entry.translation != null ? entry.translation : entry.mText;
            mMessage.setText(text);
            mMessage.setTextDirection(textDirection(text));
            mMessage.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
            if (entry.foreign == null && !TextUtils.isEmpty(entry.mText)) {
                mListener.onDetectLanguage(entry);
            }
            boolean offer = entry.translated || Boolean.TRUE.equals(entry.foreign);
            mTranslate.setVisibility(offer ? View.VISIBLE : View.GONE);
            if (offer) {
                Context context = itemView.getContext();
                mTranslate.setText(entry.translated ? context.getString(R.string.mobile_comments_show_original)
                        : context.getString(R.string.mobile_comments_translate_to, CommentTranslator.targetName(context)));
            }
        }

        /**
         * MEETUBE(issue #190): the GIF posted in the comment, at most 240 x 180dp at its own aspect
         * ratio; sized before it loads so the row doesn't jump.
         */
        private void bindImage(CommentItem item) {
            String url = item.getImageUrl();
            if (TextUtils.isEmpty(url)) {
                Glide.with(itemView.getContext()).clear(mImage);
                mImage.setVisibility(View.GONE);
                return;
            }
            Context context = itemView.getContext();
            float ratio = item.getImageAspectRatio() > 0f ? item.getImageAspectRatio() : 1f;
            int width = Math.min(dp(context, 240), Math.round(dp(context, 180) * ratio));
            ViewGroup.LayoutParams params = mImage.getLayoutParams();
            params.width = width;
            params.height = Math.round(width / ratio);
            mImage.setLayoutParams(params);
            mImage.setVisibility(View.VISIBLE);
            Glide.with(context).load(url).into(mImage);
        }

        /** Like state; {@code animate} = the person just tapped it (pop the thumb, roll the count). */
        void bindLike(boolean animate) {
            Entry entry = mEntry;
            if (entry == null) {
                return;
            }
            Context context = itemView.getContext();
            mLikeIcon.setImageResource(entry.liked ? R.drawable.ic_watch_thumb_up : R.drawable.ic_watch_thumb_up_outline);
            mLikeIcon.setColorFilter(ContextCompat.getColor(context,
                    entry.liked ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
            mDislikeIcon.setImageResource(entry.disliked
                    ? R.drawable.ic_watch_thumb_down : R.drawable.ic_watch_thumb_down_outline);
            mDislikeIcon.setColorFilter(ContextCompat.getColor(context,
                    entry.disliked ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
            mDislike.setSelected(entry.disliked);
            int countColor = ContextCompat.getColor(context,
                    entry.liked ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary);
            mLikeCount.setTextColor(countColor);
            mLikeCountNext.setTextColor(countColor);

            String count = entry.likeCount;
            mLike.setSelected(entry.liked);
            mLike.setContentDescription(TextUtils.isEmpty(count)
                    ? context.getString(R.string.mobile_comments_like)
                    : context.getString(R.string.mobile_comment_likes, count));
            ViewCompat.setStateDescription(mLike, entry.liked ? context.getString(R.string.mobile_comments_liked) : null);

            CharSequence shown = mLikeCount.getText();
            if (!animate || TextUtils.equals(shown, count == null ? "" : count)) {
                cancelLikeAnimation();
                mLikeCount.setText(count);
                mLikeCountBox.setVisibility(TextUtils.isEmpty(count) ? View.GONE : View.VISIBLE);
                if (animate) {
                    popThumb();
                }
                return;
            }
            popThumb();
            rollCount(count == null ? "" : count, entry.liked);
        }

        private void popThumb() {
            Keyframe k0 = Keyframe.ofFloat(0f, 1f);
            Keyframe k1 = Keyframe.ofFloat(0.35f, 0.78f);
            Keyframe k2 = Keyframe.ofFloat(0.75f, 1.12f);
            Keyframe k3 = Keyframe.ofFloat(1f, 1f);
            ObjectAnimator pop = ObjectAnimator.ofPropertyValuesHolder(mLikeIcon,
                    PropertyValuesHolder.ofKeyframe(View.SCALE_X, k0, k1, k2, k3),
                    PropertyValuesHolder.ofKeyframe(View.SCALE_Y, k0, k1, k2, k3));
            pop.setDuration(LIKE_POP_MS);
            pop.setInterpolator(CommentsPanelLayout.STANDARD);
            pop.start();
        }

        /** The count rolls: up to a higher number, down to a lower one. */
        private void rollCount(String next, boolean up) {
            cancelLikeAnimation();
            float distance = mLikeCountBox.getHeight() > 0 ? mLikeCountBox.getHeight() : dp(itemView.getContext(), 16);
            mLikeCountBox.setVisibility(View.VISIBLE);
            mLikeCountNext.setText(next);
            mLikeCountNext.setTranslationY(up ? distance : -distance);
            mLikeCountNext.setAlpha(0f);
            android.animation.AnimatorSet set = new android.animation.AnimatorSet();
            set.playTogether(
                    ObjectAnimator.ofFloat(mLikeCount, View.TRANSLATION_Y, 0f, up ? -distance : distance),
                    ObjectAnimator.ofFloat(mLikeCount, View.ALPHA, 1f, 0f),
                    ObjectAnimator.ofFloat(mLikeCountNext, View.TRANSLATION_Y, mLikeCountNext.getTranslationY(), 0f),
                    ObjectAnimator.ofFloat(mLikeCountNext, View.ALPHA, 0f, 1f));
            set.setDuration(COUNT_ROLL_MS);
            set.setInterpolator(CommentsPanelLayout.STANDARD);
            set.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    settleCount(next);
                }
            });
            mLikeAnimator = set;
            set.start();
        }

        private void settleCount(String count) {
            mLikeAnimator = null;
            mLikeCount.setText(count);
            mLikeCount.setTranslationY(0f);
            mLikeCount.setAlpha(1f);
            mLikeCountNext.setText(null);
            mLikeCountNext.setTranslationY(0f);
            mLikeCountNext.setAlpha(0f);
            mLikeCountBox.setVisibility(TextUtils.isEmpty(count) ? View.GONE : View.VISIBLE);
        }

        private void cancelLikeAnimation() {
            if (mLikeAnimator != null) {
                Animator animator = mLikeAnimator;
                mLikeAnimator = null;
                animator.removeAllListeners();
                animator.cancel();
                mLikeCount.setTranslationY(0f);
                mLikeCount.setAlpha(1f);
                mLikeCountNext.setAlpha(0f);
                mLikeCountNext.setTranslationY(0f);
            }
        }

        void recycle() {
            cancelLikeAnimation();
            mMessage.finishFold();
            mLikeIcon.setScaleX(1f);
            mLikeIcon.setScaleY(1f);
            Glide.with(itemView.getContext()).clear(mAvatar);
            Glide.with(itemView.getContext()).clear(mImage);
            mEntry = null;
        }

        // CommentTextView.Listener

        @Override
        public void onFoldToggled(CommentTextView view, boolean expanded) {
            if (mEntry != null) {
                mEntry.expanded = expanded;
            }
        }

        @Override
        public void onTextLongPressed(CommentTextView view) {
            if (mEntry != null) {
                mListener.onCopy(mEntry);
            }
        }

        @Override
        public void onTextTapped(CommentTextView view) {
            onRowTapped();
        }

        @Override
        public void onTextDoubleTapped(CommentTextView view) {
            onRowDoubleTapped();
        }

        private void onRowTapped() {
            if (mEntry != null && !mIsParent && mEntry.hasReplies()) {
                mListener.onRepliesClicked(mEntry);
            }
        }

        /** Likes, never unlikes (YouTube's double tap); an already liked comment just pops its thumb. */
        private void onRowDoubleTapped() {
            if (mEntry == null) {
                return;
            }
            if (mEntry.liked) {
                popThumb();
            } else {
                mListener.onLikeClicked(mEntry);
            }
        }

        /**
         * "@handle • 2 days ago"; the video's creator gets their handle on a quiet pill.
         * MEETUBE(bidi): the handle is a Unicode isolate (FSI...PDI), so a right-to-left name keeps to
         * itself - it no longer drags the date's number across it ("days ago 4 •").
         */
        private CharSequence buildMeta(CommentItem item, @Nullable String creatorHandle) {
            String handle = item.getAuthorName() != null ? item.getAuthorName() : "";
            String date = item.getPublishedDate();
            // A comment posted a moment ago comes back as "0 seconds ago", and stays that way.
            if (date != null && date.matches("(.*\\D)?0(\\D.*)?")) {
                date = itemView.getContext().getString(R.string.mobile_comments_just_now);
            }
            SpannableStringBuilder meta = new SpannableStringBuilder();
            if (!handle.isEmpty()) {
                meta.append(FSI).append(handle).append(PDI);
                int start = FSI.length();
                int end = start + handle.length();
                if (handle.equals(creatorHandle)) {
                    meta.setSpan(new CreatorPillSpan(itemView.getContext(), mCreatorPill), start, end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    meta.setSpan(new ForegroundColorSpan(mHandleColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    meta.setSpan(new TypefaceSpan("sans-serif-medium"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            if (!TextUtils.isEmpty(date)) {
                if (meta.length() > 0) {
                    meta.append(MetaSeparator.DOT);
                }
                meta.append(date);
            }
            return meta;
        }

        /** Asks for the avatar near its drawn size (YouTube serves 48/88/176px of the same image). */
        @Nullable
        private String avatarUrl(@Nullable String url) {
            if (TextUtils.isEmpty(url)) {
                return null;
            }
            int size = mAvatarPx <= 48 ? 48 : mAvatarPx <= 88 ? 88 : 176;
            Matcher matcher = AVATAR_SIZE.matcher(url);
            return matcher.find() ? matcher.replaceFirst("=s" + size + "-") : url;
        }

        /** TalkBack: one comment, read whole, with its like / replies / fold / copy as actions. */
        private final class RowAccessibility extends AccessibilityDelegateCompat {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                Entry entry = mEntry;
                if (entry == null) {
                    return;
                }
                Context context = host.getContext();
                info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_like,
                        context.getString(entry.liked ? R.string.mobile_comments_unlike : R.string.mobile_comments_like)));
                info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_dislike,
                        context.getString(R.string.action_dislike)));
                info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_avatar,
                        context.getString(R.string.open_channel)));
                if (!mIsParent) {
                    info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_reply,
                            context.getString(R.string.mobile_comments_reply)));
                }
                if (!mIsParent && entry.hasReplies()) {
                    info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_replies,
                            context.getString(R.string.mobile_comments_open_replies)));
                }
                if (mTranslate.getVisibility() == View.VISIBLE) {
                    info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_translate,
                            mTranslate.getText()));
                }
                if (mListener.isOwnComment(entry)) {
                    info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_more,
                            context.getString(R.string.mobile_comments_delete)));
                }
                if (mMessage.canFold()) {
                    info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_message,
                            context.getString(mMessage.isExpanded()
                                    ? R.string.mobile_comments_show_less : R.string.mobile_comments_read_more)));
                }
                info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.comment_root,
                        context.getString(R.string.mobile_comments_copy)));
            }

            @Override
            public boolean performAccessibilityAction(@NonNull View host, int action, @Nullable Bundle args) {
                Entry entry = mEntry;
                if (entry != null) {
                    if (action == R.id.comment_like) {
                        mListener.onLikeClicked(entry);
                        return true;
                    } else if (action == R.id.comment_dislike) {
                        mListener.onDislikeClicked(entry);
                        return true;
                    } else if (action == R.id.comment_avatar) {
                        mListener.onAuthorClicked(entry);
                        return true;
                    } else if (action == R.id.comment_replies) {
                        mListener.onRepliesClicked(entry);
                        return true;
                    } else if (action == R.id.comment_reply) {
                        mListener.onReplyClicked(entry);
                        return true;
                    } else if (action == R.id.comment_more) {
                        mListener.onDeleteClicked(entry);
                        return true;
                    } else if (action == R.id.comment_translate) {
                        mListener.onTranslateClicked(entry);
                        return true;
                    } else if (action == R.id.comment_message) {
                        boolean expanded = !mMessage.isExpanded();
                        mMessage.setExpanded(expanded, true);
                        entry.expanded = expanded;
                        return true;
                    } else if (action == R.id.comment_root) {
                        mListener.onCopy(entry);
                        return true;
                    }
                }
                return super.performAccessibilityAction(host, action, args);
            }
        }
    }

    /** The comment text with YouTube's bold stretches and links (timestamps included) in place. */
    static CharSequence buildText(CommentItem item, Listener listener, int linkColor) {
        String message = item.getMessage();
        if (TextUtils.isEmpty(message)) {
            return "";
        }
        // Trailing blank lines would only fold into a "Read more" that reveals nothing.
        int length = message.length();
        while (length > 0 && Character.isWhitespace(message.charAt(length - 1))) {
            length--;
        }
        message = message.substring(0, length);
        List<CommentItem.Span> spans = item.getMessageSpans();
        if (spans == null || spans.isEmpty()) {
            return message;
        }
        SpannableString text = new SpannableString(message);
        for (CommentItem.Span span : spans) {
            if (span.start < 0 || span.start >= Math.min(span.end, length)) {
                continue;
            }
            int end = Math.min(span.end, length);
            if (span.bold) {
                text.setSpan(new StyleSpan(Typeface.BOLD), span.start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (span.isLink()) {
                text.setSpan(new LinkSpan(span, listener, linkColor), span.start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return text;
    }

    /** A link or timestamp in a comment: the app's link blue, no underline, handled by the panel. */
    private static final class LinkSpan extends ClickableSpan {
        private final CommentItem.Span mSpan;
        private final Listener mListener;
        private final int mColor;

        LinkSpan(CommentItem.Span span, Listener listener, int color) {
            mSpan = span;
            mListener = listener;
            mColor = color;
        }

        @Override
        public void onClick(@NonNull View widget) {
            mListener.onLinkClicked(mSpan);
        }

        @Override
        public void updateDrawState(@NonNull TextPaint paint) {
            paint.setColor(mColor);
            paint.setUnderlineText(false);
        }
    }

    /**
     * The video creator's handle on their own comment: the handle in 11sp medium on a quiet pill,
     * vertically centred on the meta line (the creator is known from "Pinned by @handle").
     */
    static final class CreatorPillSpan extends ReplacementSpan {
        private final float mTextSize;
        private final float mPadding;
        private final float mHeight;
        private final int mFill;
        private final int mTextColor;
        private final Typeface mTypeface;
        private final RectF mRect = new RectF();

        CreatorPillSpan(Context context, int fill) {
            this(context, fill, ContextCompat.getColor(context, R.color.mobile_color_on_surface));
        }

        CreatorPillSpan(Context context, int fill, int textColor) {
            float density = context.getResources().getDisplayMetrics().density;
            mTextSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11,
                    context.getResources().getDisplayMetrics());
            mPadding = 6 * density;
            mHeight = 14 * density;
            mFill = fill;
            mTextColor = textColor;
            mTypeface = com.newtube.mobile.ui.common.AppFont.medium(context);
        }

        private TextPaint pillPaint(Paint base) {
            TextPaint paint = new TextPaint(base);
            paint.setTextSize(mTextSize);
            paint.setTypeface(mTypeface);
            return paint;
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
            return Math.round(pillPaint(paint).measureText(text, start, end) + 2 * mPadding);
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                         int bottom, @NonNull Paint paint) {
            TextPaint pill = pillPaint(paint);
            float width = pill.measureText(text, start, end) + 2 * mPadding;
            Paint.FontMetrics lineMetrics = paint.getFontMetrics();
            float centre = y + (lineMetrics.ascent + lineMetrics.descent) / 2f;
            mRect.set(x, centre - mHeight / 2f, x + width, centre + mHeight / 2f);
            int color = pill.getColor();
            pill.setColor(mFill);
            canvas.drawRoundRect(mRect, mHeight / 2f, mHeight / 2f, pill);
            Paint.FontMetrics metrics = pill.getFontMetrics();
            pill.setColor(mTextColor);
            canvas.drawText(text, start, end, x + mPadding, centre - (metrics.ascent + metrics.descent) / 2f, pill);
            pill.setColor(color);
        }
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
