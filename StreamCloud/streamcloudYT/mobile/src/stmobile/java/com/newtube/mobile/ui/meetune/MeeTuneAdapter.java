package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.streamcloudmusic.MeeTuneComposeRowView;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts MusicApi shelves into reusable rows and hosts their Compose presentation.
 * The Activity continues to own data loading and actions through {@link Host}.
 */
class StreamCloudMusicAdapterBase extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    interface Host {
        void open(MusicApi.Item item, List<MusicApi.Item> siblings);

        void showAll(MusicApi.Shelf shelf);

        void playAll(List<MusicApi.Item> songs);

        void songMenu(View anchor, MusicApi.Item item);

        void save(MusicApi.Item head, android.widget.ImageView icon);

        void pageMenu(View anchor, MusicApi.Item head, List<MusicApi.Item> songs);

        void find(String query);

        void addToPlaylist(MusicApi.Item item);

        void cardMenu(View anchor, MusicApi.Item card);
    }

    static final int TITLE = 0;
    static final int CAROUSEL = 1;
    static final int SONG = 2;
    static final int HEADER = 3;
    /** Settings and equalizer are independent screens hosted as one row. */
    static final int VIEW = 4;
    static final int TOP = 5;

    static final int BIG = 0;
    static final int TILE = 1;
    static final int MOODS = 2;
    static final int COLUMNS = 3;
    static final int GRID = 4;
    static final int WIDE = 6;
    static final int SHORTCUTS = 7;
    static final Object PROGRESS = new Object();

    private static final int COMPOSE_ROW = 9;

    static final class Row {
        final int type;
        MusicApi.Shelf shelf;
        MusicApi.Item item;
        List<MusicApi.Item> siblings;
        int style;
        View view;

        Row(int type) {
            this.type = type;
        }
    }

    private final Host mHost;
    private final List<Row> mRows = new ArrayList<>();
    @Nullable private RecyclerView mList;
    private int mDynamicAccent;

    StreamCloudMusicAdapterBase(Host host) {
        mHost = host;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView list) {
        mList = list;
        CoverGlow.attach(list);
        list.setClipChildren(false);
    }

    void setDynamicAccent(int color) {
        if (mDynamicAccent == color) return;
        mDynamicAccent = color;
        if (!mRows.isEmpty()) notifyItemRangeChanged(0, mRows.size());
    }

    void append(List<Row> rows) {
        int at = mRows.size();
        mRows.addAll(rows);
        notifyItemRangeInserted(at, rows.size());
    }

    void setRows(List<Row> rows) {
        mRows.clear();
        mRows.addAll(rows);
        notifyDataSetChanged();
    }

    void setTail(List<Row> rows) {
        int old = mRows.size();
        mRows.clear();
        mRows.addAll(rows);
        if (old > 1) notifyItemRangeRemoved(1, old - 1);
        if (rows.size() > 1) notifyItemRangeInserted(1, rows.size() - 1);
    }

    RecyclerView.ItemDecoration dividers(Context context) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(androidx.core.content.ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary));
        paint.setAlpha(0x2E);
        paint.setStrokeWidth(Math.max(1, dp(context, 1) / 2));
        int end = dp(context, 20);
        return new RecyclerView.ItemDecoration() {
            @Override
            public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View child = parent.getChildAt(i);
                    int at = parent.getChildAdapterPosition(child);
                    if (at == RecyclerView.NO_POSITION || at + 1 >= mRows.size()
                            || mRows.get(at).type != SONG || mRows.get(at + 1).type != SONG) continue;
                    View subtitle = child.findViewById(R.id.streamcloud_music_subtitle);
                    int start = subtitle != null
                            ? child.getLeft() + ((View) subtitle.getParent()).getLeft()
                            : child.getLeft() + dp(parent.getContext(),
                                    mRows.get(at).item != null && mRows.get(at).item.number > 0 ? 62 : 80);
                    float y = child.getBottom() + child.getTranslationY();
                    canvas.drawLine(start, y, child.getRight() - end, y, paint);
                }
            }
        };
    }

    static List<Row> rows(List<MusicApi.Shelf> shelves, boolean vertical, boolean bigFirst) {
        List<Row> rows = new ArrayList<>();
        List<MusicApi.Item> pageSongs = new ArrayList<>();
        for (MusicApi.Shelf shelf : shelves) {
            if (shelf.header) continue;
            for (MusicApi.Item item : shelf.items) {
                if (item.kind == MusicApi.SONG) pageSongs.add(item);
            }
        }

        String headArt = null;
        for (MusicApi.Shelf shelf : shelves) {
            if (shelf.header && !shelf.items.isEmpty()) headArt = shelf.items.get(0).art;
        }
        int number = 0;
        for (MusicApi.Item song : pageSongs) {
            if (song.art == null) {
                song.art = headArt;
                song.number = ++number;
            }
        }

        String pageArt = null;
        for (MusicApi.Item song : pageSongs) if (pageArt == null) pageArt = song.art;
        for (MusicApi.Shelf shelf : shelves) {
            if (shelf.header) continue;
            for (MusicApi.Item item : shelf.items) if (pageArt == null) pageArt = item.art;
        }
        for (MusicApi.Shelf shelf : shelves) {
            if (shelf.header && !shelf.items.isEmpty() && shelf.items.get(0).art == null) {
                shelf.items.get(0).art = pageArt;
            }
        }

        boolean bigUsed = !bigFirst;
        for (MusicApi.Shelf shelf : shelves) {
            if (shelf.header) {
                Row row = new Row(HEADER);
                row.item = shelf.items.get(0);
                row.siblings = pageSongs;
                rows.add(row);
                continue;
            }
            if (shelf.title != null && !shelf.title.isEmpty()) {
                Row title = new Row(TITLE);
                title.shelf = shelf;
                rows.add(title);
            }
            if (vertical && shelf.allSongs()) {
                for (MusicApi.Item item : shelf.items) {
                    Row row = new Row(SONG);
                    row.item = item;
                    row.siblings = shelf.items;
                    rows.add(row);
                }
                continue;
            }
            Row row = new Row(CAROUSEL);
            row.shelf = shelf;
            if (shelf.allMoods()) {
                row.style = MOODS;
            } else if (shelf.allSongs()) {
                row.style = COLUMNS;
            } else if (shelf.items.size() == 1) {
                row.style = WIDE;
            } else if (!bigUsed) {
                row.style = BIG;
                bigUsed = true;
            } else {
                row.style = TILE;
            }
            rows.add(row);
        }
        if (bigFirst) {
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.type == CAROUSEL && row.style == BIG) {
                    int from = i > 0 && rows.get(i - 1).type == TITLE && rows.get(i - 1).shelf == row.shelf
                            ? i - 1 : i;
                    List<Row> lead = new ArrayList<>(rows.subList(from, i + 1));
                    rows.subList(from, i + 1).clear();
                    rows.addAll(0, lead);
                    break;
                }
            }
        }
        return rows;
    }

    /**
     * Kept for callers from older mobile source branches; all rows now use Compose, so the old
     * per-Home title opt-in no longer changes the generated row model.
     */
    static List<Row> rows(List<MusicApi.Shelf> shelves, boolean vertical, boolean bigFirst, boolean ignoredComposeTitles) {
        return rows(shelves, vertical, bigFirst);
    }

    static List<Row> searchRows(List<MusicApi.Shelf> shelves) {
        List<Row> rows = new ArrayList<>();
        for (MusicApi.Shelf shelf : shelves) {
            List<MusicApi.Item> playable = new ArrayList<>();
            for (MusicApi.Item item : shelf.items) {
                if (!item.playable()) continue;
                if (item.artist != null) item.subtitle = item.artist;
                playable.add(item);
            }
            if (shelf.title != null && !shelf.title.isEmpty()) {
                Row title = new Row(TITLE);
                title.shelf = shelf;
                rows.add(title);
            }
            for (int i = 0; i < shelf.items.size(); i++) {
                Row row = new Row(shelf.top && i == 0 ? TOP : SONG);
                row.item = shelf.items.get(i);
                row.siblings = playable;
                rows.add(row);
            }
        }
        return rows;
    }

    static Row viewRow(View view) {
        Row row = new Row(VIEW);
        row.view = view;
        return row;
    }

    @Override
    public int getItemViewType(int position) {
        return mRows.get(position).type == VIEW ? VIEW : COMPOSE_ROW;
    }

    @Override
    public int getItemCount() {
        return mRows.size();
    }

    @Nullable
    MusicApi.Item songAt(int position) {
        return position >= 0 && position < mRows.size() && mRows.get(position).type == SONG
                ? mRows.get(position).item : null;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        View view = type == VIEW
                ? new FrameLayout(parent.getContext())
                : new MeeTuneComposeRowView(parent.getContext());
        view.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new RecyclerView.ViewHolder(view) { };
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = mRows.get(position);
        View view = holder.itemView;
        if (row.type != VIEW) {
            RecyclerView.LayoutParams params = (RecyclerView.LayoutParams) view.getLayoutParams();
            params.topMargin = row.type == HEADER && mList != null ? -mList.getPaddingTop() : 0;
            view.setLayoutParams(params);
            ((MeeTuneComposeRowView) view).bind(row, mHost, mDynamicAccent);
            return;
        }
        ViewGroup viewHost = (ViewGroup) view;
        if (row.view != null && row.view.getParent() != viewHost) {
            if (row.view.getParent() != null) ((ViewGroup) row.view.getParent()).removeView(row.view);
            viewHost.removeAllViews();
            viewHost.addView(row.view);
        }
    }

    @Override
    public void onBindViewHolder(
            @NonNull RecyclerView.ViewHolder holder,
            int position,
            @NonNull List<Object> payloads
    ) {
        onBindViewHolder(holder, position);
    }

    static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    @Nullable
    Row rowAt(int position) {
        return position >= 0 && position < mRows.size() ? mRows.get(position) : null;
    }
}
