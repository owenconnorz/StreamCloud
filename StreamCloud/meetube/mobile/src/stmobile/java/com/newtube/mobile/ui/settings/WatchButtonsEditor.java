package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.playback.WatchLook;

import java.util.List;

/**
 * Settings > Player buttons: the buttons under the video (#393), or a group of the Shorts player's
 * buttons, dragged into any order. YouSectionEditor's cards; the Shorts ones also switch on and off.
 */
final class WatchButtonsEditor extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final Context mContext;
    private final List<String> mItems;
    private final String mKey;
    private final String[] mButtons;
    // the preview above moves buttons too: follow the saved order (held here, prefs keep listeners weakly)
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mSync = this::sync;

    private void sync(android.content.SharedPreferences prefs, String changed) {
        if (mKey.equals(changed)) {
            List<String> now = WatchLook.order(mContext, mKey, mButtons);
            if (!now.equals(mItems)) {
                mItems.clear();
                mItems.addAll(now);
                notifyDataSetChanged();
            }
        }
    }

    private final boolean mToggles;
    private final ItemTouchHelper mTouchHelper = new ItemTouchHelper(new Drag());

    static SettingsRow row(Context context) {
        return row(context, R.string.mobile_settings_watch_buttons_order, WatchLook.KEY_ORDER, WatchLook.WATCH_BUTTONS, false);
    }

    static SettingsRow shortsRow(Context context, int title, String key, String[] buttons) {
        return row(context, title, key, buttons, true);
    }

    private static SettingsRow row(Context context, int title, String key, String[] buttons, boolean toggles) {
        return SettingsRow.custom(context.getString(title), (parent, page) -> {
            RecyclerView list = new RecyclerView(parent.getContext());
            list.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            list.setLayoutManager(new LinearLayoutManager(parent.getContext()));
            list.setNestedScrollingEnabled(false);
            list.setOverScrollMode(View.OVER_SCROLL_NEVER);
            WatchButtonsEditor editor = new WatchButtonsEditor(parent.getContext(), key, buttons, toggles);
            list.setAdapter(editor);
            editor.mTouchHelper.attachToRecyclerView(list);
            android.content.SharedPreferences prefs =
                    parent.getContext().getSharedPreferences("meetube_ui", Context.MODE_PRIVATE); // WatchLook's
            list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {
                    prefs.registerOnSharedPreferenceChangeListener(editor.mSync);
                    editor.mSync.onSharedPreferenceChanged(prefs, key);
                }

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    prefs.unregisterOnSharedPreferenceChangeListener(editor.mSync);
                }
            });
            return list;
        });
    }

    private WatchButtonsEditor(Context context, String key, String[] buttons, boolean toggles) {
        mContext = context;
        mKey = key;
        mToggles = toggles;
        mButtons = buttons;
        mItems = WatchLook.order(context, key, buttons);
    }

    private String title(String button) {
        switch (button) {
            case "mobile_watch_like":
                return mContext.getString(R.string.mobile_watch_like) + " / " + mContext.getString(R.string.mobile_watch_dislike);
            case "mobile_watch_save": return mContext.getString(R.string.mobile_watch_save);
            case "mobile_watch_share": return mContext.getString(R.string.mobile_watch_share);
            case "mobile_watch_ask": return mContext.getString(R.string.mobile_ask);
            case "mobile_watch_music": return mContext.getString(R.string.mobile_lyrics);
            case "mobile_shorts_like": return mContext.getString(R.string.mobile_watch_like);
            case "mobile_shorts_dislike": return mContext.getString(R.string.mobile_watch_dislike);
            case "mobile_shorts_comments": return mContext.getString(R.string.mobile_comments_title);
            case "mobile_shorts_share": return mContext.getString(R.string.mobile_watch_share);
            case "mobile_shorts_save": return mContext.getString(R.string.mobile_watch_save);
            case "mobile_shorts_more": return mContext.getString(R.string.mobile_menu_more);
            case "mobile_shorts_mute": return mContext.getString(R.string.mobile_shorts_mute);
            case "mobile_shorts_search": return mContext.getString(R.string.mobile_search_button);
            default: return mContext.getString(R.string.dialog_download);
        }
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mobile_you_section_editor, parent, false);
        view.findViewById(R.id.settings_row_switch).setVisibility(mToggles ? View.VISIBLE : View.GONE);
        return new RecyclerView.ViewHolder(view) {};
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        String title = title(mItems.get(position));
        ((TextView) holder.itemView.findViewById(R.id.settings_row_title)).setText(title);
        holder.itemView.setContentDescription(title);
        if (mToggles) {
            String button = mItems.get(position);
            CompoundButton toggle = holder.itemView.findViewById(R.id.settings_row_switch);
            toggle.setChecked(WatchLook.isShown(mContext, button));
            holder.itemView.setAccessibilityDelegate(SettingsAdapter.SwitchRole.INSTANCE);
            holder.itemView.setOnClickListener(v -> {
                WatchLook.setShown(mContext, button, !WatchLook.isShown(mContext, button));
                toggle.setChecked(WatchLook.isShown(mContext, button));
            });
        }
        holder.itemView.findViewById(R.id.you_section_grip).setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    && holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                mTouchHelper.startDrag(holder);
            }
            return true;
        });
    }

    private final class Drag extends ItemTouchHelper.SimpleCallback {
        Drag() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder,
                              @NonNull RecyclerView.ViewHolder target) {
            int from = holder.getBindingAdapterPosition(), to = target.getBindingAdapterPosition();
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) return false;
            mItems.add(to, mItems.remove(from));
            notifyItemMoved(from, to);
            Haptics.tick(list);
            WatchLook.setOrder(mContext, mKey, mItems);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        }
    }
}
