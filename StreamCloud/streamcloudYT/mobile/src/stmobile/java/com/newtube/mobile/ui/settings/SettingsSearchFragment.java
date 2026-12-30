package com.newtube.mobile.ui.settings;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.KeyboardRide;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Search across the phone Settings, like Android's own: the top level's "Search settings" bar opens
 * this page (the same slide as any other page), with the field at the bottom, on top of the keyboard.
 * The empty field shows past searches and suggested settings. Results update as you type, and a result opens its page with the row lit up. Back from that page comes
 * back here with the same query and results; Back from here returns to the top level.
 */
public final class SettingsSearchFragment extends Fragment {
    private static final String STATE_QUERY = "query";
    private static final String STATE_KEYBOARD_SHOWN = "keyboard_shown";

    private EditText mInput;
    private View mClear;
    private RecyclerView mResults;
    private TextView mEmpty;
    private ResultsAdapter mAdapter;
    @Nullable private SettingsSearch mSearch;
    private String mQuery = "";
    /** The keyboard comes up when the page opens, not again when coming back from a result. */
    private boolean mKeyboardShown;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            mQuery = savedInstanceState.getString(STATE_QUERY, "");
            mKeyboardShown = savedInstanceState.getBoolean(STATE_KEYBOARD_SHOWN);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_mobile_settings_search, container, false);
        // MEETUBE(status bar): the activity no longer pads for it; this page, whose results have no
        // frosted bar to blend, keeps clear of it itself.
        View status = view.findViewById(R.id.settings_search_status);
        View pill = view.findViewById(R.id.settings_search_glass);
        View results = view.findViewById(R.id.settings_search_results);
        View empty = view.findViewById(R.id.settings_search_empty);
        int[] base = {results.getPaddingTop(), results.getPaddingBottom(), empty.getPaddingTop()};
        KeyboardRide.attach(pill);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            int top = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top;
            float dp = getResources().getDisplayMetrics().density;
            status.getLayoutParams().height = top + Math.round(12 * dp);
            status.requestLayout();
            // Edge to edge, the window doesn't shrink for the keyboard: the last results end above the field.
            results.setPadding(results.getPaddingLeft(), base[0] + top, results.getPaddingRight(),
                    base[1] + KeyboardRide.bottom(insets));
            empty.setPadding(empty.getPaddingLeft(), base[2] + top, empty.getPaddingRight(), empty.getPaddingBottom());
            return insets;
        });
        mInput = view.findViewById(R.id.settings_search_input);
        mClear = view.findViewById(R.id.settings_search_clear);
        mResults = view.findViewById(R.id.settings_search_results);
        mEmpty = view.findViewById(R.id.settings_search_empty);
        com.newtube.mobile.ui.common.Glass.blur(view.findViewById(R.id.settings_search_status),
                view.findViewById(R.id.settings_search_blur_target));
        com.newtube.mobile.ui.common.Glass.blur(view.findViewById(R.id.settings_search_glass),
                view.findViewById(R.id.settings_search_blur_target)); // MEETUBE(glass)

        view.findViewById(R.id.settings_search_back).setOnClickListener(v -> {
            hideKeyboard();
            requireActivity().getOnBackPressedDispatcher().onBackPressed();
        });
        mClear.setOnClickListener(v -> {
            mInput.setText("");
            mInput.requestFocus();
            showKeyboard();
        });

        mAdapter = new ResultsAdapter(this::open, query -> { // a past search again
            mInput.setText(query);
            mInput.setSelection(mInput.length());
            hideKeyboard(); // to read its results
        }, query -> {
            SettingsSearch.forget(requireContext(), query);
            update(false);
        });
        // After a recreation the results come with the index, a moment later: a layout with no
        // rows would throw the saved scroll position away.
        mAdapter.setStateRestorationPolicy(RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        mResults.setLayoutManager(new LinearLayoutManager(requireContext()));
        mResults.setAdapter(mAdapter);
        mResults.setItemAnimator(null);
        mResults.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    hideKeyboard(); // reading the results, not typing
                }
            }
        });

        // Built each time the page is shown (the rows, and which exist, follow the current settings),
        // off the main thread; what was typed meanwhile is searched as soon as it lands.
        SettingsSearch.buildAsync(requireContext(), search -> {
            if (getView() == null) {
                return; // the page was left before the index was ready
            }
            mSearch = search;
            update(false);
        });

        mInput.setText(mQuery);
        mInput.setSelection(mInput.length());
        mInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.toString().equals(mQuery)) {
                    return; // the field restoring its text (Back from a result), not typing
                }
                mQuery = s.toString();
                update(true);
            }
        });
        mInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(); // the results are already there
                if (mSearch != null && !mSearch.find(mQuery).isEmpty()) {
                    SettingsSearch.remember(requireContext(), mQuery);
                }
                return true;
            }
            return false;
        });

        update(false);
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ViewCompat.requestApplyInsets(view);
        if (!mKeyboardShown) {
            mKeyboardShown = true;
            mInput.requestFocus();
            showKeyboard();
        }
    }

    @Override
    public void onPause() {
        hideKeyboard(); // leaving for a result or going back: never carry the keyboard along
        super.onPause();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_QUERY, mQuery);
        outState.putBoolean(STATE_KEYBOARD_SHOWN, mKeyboardShown);
    }

    private void update(boolean typed) {
        String trimmed = mQuery.trim();
        if (mSearch == null && !trimmed.isEmpty()) {
            return;
        }
        List<Object> hits = new ArrayList<>(trimmed.isEmpty() ? start() : mSearch.find(mQuery));
        mAdapter.submit(hits, mQuery);
        if (typed) {
            mResults.scrollToPosition(0);
        }
        mClear.setVisibility(mQuery.isEmpty() ? View.GONE : View.VISIBLE);
        mEmpty.setVisibility(!trimmed.isEmpty() && hits.isEmpty() ? View.VISIBLE : View.GONE);
        if (!trimmed.isEmpty()) {
            mEmpty.setText(getString(R.string.mobile_settings_search_none, trimmed));
        }
    }

    /** Before anything is typed: the past searches, then the suggested settings once the index is there. */
    private List<Object> start() {
        List<Object> items = new ArrayList<>(SettingsSearch.recent(requireContext()));
        if (!items.isEmpty()) {
            items.add(0, R.string.mobile_settings_search_recent);
        }
        if (mSearch != null) {
            items.add(R.string.mobile_settings_search_suggested);
            items.addAll(mSearch.suggested(requireContext()));
        }
        return items;
    }

    private void open(@NonNull SettingsSearch.Entry entry) {
        hideKeyboard();
        SettingsSearch.remember(requireContext(), mQuery);
        if (getActivity() instanceof MobileSettingsActivity) {
            ((MobileSettingsActivity) getActivity()).openResult(this, entry);
        }
    }

    private void showKeyboard() {
        if (getActivity() == null) {
            return;
        }
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getActivity().getWindow(), mInput);
        mInput.post(() -> controller.show(WindowInsetsCompat.Type.ime()));
    }

    private void hideKeyboard() {
        if (getActivity() == null || mInput == null) {
            return;
        }
        WindowCompat.getInsetsController(getActivity().getWindow(), mInput).hide(WindowInsetsCompat.Type.ime());
    }

    /**
     * The results: section icon, title with the matched words in bold, where the row is. The empty
     * field's list too: an Integer is a group title, a String a past search.
     */
    private static final class ResultsAdapter extends RecyclerView.Adapter<ResultsAdapter.Holder> {
        interface OnOpen {
            void open(@NonNull SettingsSearch.Entry entry);
        }

        private static final int RESULT = 0;
        private static final int RECENT = 1;
        private static final int HEADER = 2;

        private final OnOpen mOnOpen;
        private final Consumer<String> mOnRecent;
        private final Consumer<String> mOnForget;
        private List<Object> mItems = new ArrayList<>();
        private String mQuery = "";

        ResultsAdapter(OnOpen onOpen, Consumer<String> onRecent, Consumer<String> onForget) {
            mOnOpen = onOpen;
            mOnRecent = onRecent;
            mOnForget = onForget;
        }

        void submit(List<Object> items, String query) {
            mItems = items;
            mQuery = query;
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        @Override
        public int getItemViewType(int position) {
            Object item = mItems.get(position);
            return item instanceof Integer ? HEADER : item instanceof String ? RECENT : RESULT;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Holder holder = new Holder(LayoutInflater.from(parent.getContext()).inflate(viewType == HEADER
                    ? R.layout.item_mobile_settings_header : R.layout.item_mobile_settings_search_result, parent, false));
            if (viewType == RECENT) {
                holder.icon.setImageResource(R.drawable.ic_mobile_history);
                holder.path.setVisibility(View.GONE);
                holder.forget.setVisibility(View.VISIBLE);
                holder.itemView.setMinimumHeight(Math.round(52 * parent.getResources().getDisplayMetrics().density));
            }
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Object item = mItems.get(position);
            if (item instanceof Integer) {
                ((ComposeSettingsHeaderView) holder.itemView).setTextResource((Integer) item);
                return;
            }
            if (item instanceof String) {
                String query = (String) item;
                holder.title.setText(query);
                holder.itemView.setOnClickListener(v -> mOnRecent.accept(query));
                holder.forget.setOnClickListener(v -> mOnForget.accept(query));
                return;
            }
            SettingsSearch.Entry entry = (SettingsSearch.Entry) item;
            if (entry.icon != 0) {
                holder.icon.setImageResource(entry.icon);
                holder.icon.setVisibility(View.VISIBLE);
            } else {
                holder.icon.clearIcon();
                holder.icon.setVisibility(View.INVISIBLE); // keep the titles in one column
            }
            holder.title.setText(SettingsSearch.highlight(entry.title, mQuery));
            holder.path.setText(entry.path);
            holder.itemView.setOnClickListener(v -> mOnOpen.open(entry));
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ComposeSettingsSearchIconView icon;
            final ComposeSettingsSearchTitleView title;
            final ComposeSettingsSearchPathView path;
            final ComposeSettingsSearchForgetView forget;

            Holder(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.settings_result_icon);
                title = itemView.findViewById(R.id.settings_result_title);
                path = itemView.findViewById(R.id.settings_result_path);
                forget = itemView.findViewById(R.id.settings_result_forget);
            }
        }
    }
}
