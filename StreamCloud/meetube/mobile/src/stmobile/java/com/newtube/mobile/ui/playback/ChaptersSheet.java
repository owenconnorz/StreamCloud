package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

import java.util.ArrayList;
import java.util.List;

/**
 * NEWTUBE(chapters, issue #13): the Chapters list, opened from the current-chapter button above
 * the seek bar. Chapters arrive as the {@code VideoGroup#isChapters()} suggestions group
 * ({@code Video.isChapter} items: {@code title}, {@code startTimeMs}, the start time preformatted
 * in {@code badge}, a frame in {@code cardImageUrl}). A tap hands the chapter to the caller, which
 * seeks; the list stays open for the next one (issue #538).
 *
 * <p>A plain {@link BottomSheetDialog}, built here and shown by the player (showPlayerSheet keeps
 * it expanded and the fullscreen system bars hidden). The list lives in the player's memory and
 * never needs to survive recreation: the player handles rotation itself.</p>
 */
final class ChaptersSheet {

    interface Listener {
        void onChapterClicked(Video chapter);
    }

    private ChaptersSheet() {
    }

    /**
     * The sheet for {@code chapters}, the one at {@code currentIndex} highlighted and scrolled into
     * view. {@code maxHeightPx} caps the sheet (0 = no cap).
     */
    static BottomSheetDialog create(@NonNull Activity activity, @NonNull List<Video> chapters, int currentIndex,
                                    int maxHeightPx, @NonNull Listener listener) {
        BottomSheetDialog dialog = Haptics.watch(new BottomSheetDialog(activity));
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_chapters, null);
        dialog.setContentView(content);

        if (maxHeightPx > 0) {
            dialog.getBehavior().setMaxHeight(maxHeightPx);
        }

        bindList(content, chapters, currentIndex, listener);
        return dialog;
    }

    /**
     * MEETUBE(issue #238): upright, the list in the panel under the video (as the transcript), so
     * the video above takes taps and its seek dot draws over the edge. Returns what clears the rows.
     */
    static Runnable bindPanel(@NonNull CommentsPanelLayout panel, @NonNull List<Video> chapters, int currentIndex,
                              @NonNull Listener listener) {
        View sheet = panel.getSheet();
        sheet.findViewById(R.id.chapters_panel_close).setOnClickListener(v -> panel.close());
        RecyclerView list = bindList(sheet, chapters, currentIndex, listener);
        return () -> list.setAdapter(null); // its rows' frames go with it
    }

    /**
     * Moves the highlight to the chapter now playing: the player calls this while the list is open,
     * so the filled row follows playback instead of staying where it was when the list opened.
     */
    static void setCurrent(@androidx.annotation.Nullable RecyclerView list, int currentIndex) {
        if (list != null && list.getAdapter() instanceof ChapterAdapter) {
            ((ChapterAdapter) list.getAdapter()).setCurrent(currentIndex);
        }
    }

    private static RecyclerView bindList(View content, List<Video> chapters, int currentIndex,
                                         Listener listener) {
        RecyclerView list = content.findViewById(R.id.chapters_sheet_list);
        LinearLayoutManager layoutManager = new LinearLayoutManager(content.getContext());
        list.setLayoutManager(layoutManager);
        list.setAdapter(new ChapterAdapter(new ArrayList<>(chapters), currentIndex, listener));
        if (currentIndex > 0) {
            // The playing chapter second from the top: the one before it stays in view for context.
            layoutManager.scrollToPositionWithOffset(currentIndex - 1, 0);
        }
        return list;
    }

    private static class ChapterAdapter extends RecyclerView.Adapter<ChapterHolder> {
        private final List<Video> mChapters;
        private int mCurrentIndex;
        private final Listener mListener;

        ChapterAdapter(List<Video> chapters, int currentIndex, Listener listener) {
            mChapters = chapters;
            mCurrentIndex = currentIndex;
            mListener = listener;
        }

        void setCurrent(int index) {
            if (index == mCurrentIndex) {
                return;
            }
            int old = mCurrentIndex;
            mCurrentIndex = index;
            if (old >= 0 && old < mChapters.size()) {
                notifyItemChanged(old);
            }
            if (index >= 0 && index < mChapters.size()) {
                notifyItemChanged(index);
            }
        }

        @NonNull
        @Override
        public ChapterHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mobile_chapter, parent, false);
            return new ChapterHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ChapterHolder holder, int position) {
            holder.bind(mChapters.get(position), position == mCurrentIndex, mListener);
        }

        @Override
        public void onViewRecycled(@NonNull ChapterHolder holder) {
            holder.unbind();
        }

        @Override
        public int getItemCount() {
            return mChapters.size();
        }
    }

    private static class ChapterHolder extends RecyclerView.ViewHolder {
        private final ImageView mThumbnail;
        private final TextView mTitle;
        private final TextView mTime;

        ChapterHolder(@NonNull View itemView) {
            super(itemView);
            mThumbnail = itemView.findViewById(R.id.chapter_thumbnail);
            mTitle = itemView.findViewById(R.id.chapter_title);
            mTime = itemView.findViewById(R.id.chapter_time);
        }

        void bind(Video chapter, boolean isCurrent, Listener listener) {
            Context context = itemView.getContext();
            mTitle.setText(chapter.title);
            mTime.setText(chapter.badge);
            // The playing chapter: a filled row, as YouTube marks it (no accent color, no bold).
            itemView.setBackgroundColor(isCurrent
                    ? ContextCompat.getColor(context, R.color.mobile_color_pill) : 0);
            itemView.setOnClickListener(v -> listener.onChapterClicked(chapter));

            if (chapter.cardImageUrl != null) {
                // Ahead of the queue: the watch page binds every related thumbnail at once, and
                // with Glide's two source threads the sheet's frames waited seconds behind them.
                Glide.with(context)
                        .load(chapter.cardImageUrl)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .format(DecodeFormat.PREFER_RGB_565)
                        .priority(Priority.IMMEDIATE)
                        .centerCrop()
                        .into(mThumbnail);
            } else {
                unbind();
            }
        }

        void unbind() {
            Glide.with(itemView.getContext().getApplicationContext()).clear(mThumbnail);
            mThumbnail.setImageDrawable(null);
        }
    }
}
