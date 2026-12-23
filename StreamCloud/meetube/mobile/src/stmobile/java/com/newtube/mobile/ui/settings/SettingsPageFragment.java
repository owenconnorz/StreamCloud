package com.newtube.mobile.ui.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileSnackbar;

import java.util.List;

/**
 * One page of the phone Settings tree: a top bar with the page's title and a list of
 * {@link SettingsRow}s from {@link SettingsPages}. The rows are built again whenever the page comes
 * back to the front (a sheet or another page may have changed a value), and their values are read
 * again after every change on the page.
 */
public final class SettingsPageFragment extends Fragment implements SettingsAdapter.Listener {
    private static final String ARG_PAGE = "page";
    /** A search result opened this page: scroll to this row and make it glow once. */
    private static final String ARG_HIGHLIGHT = "highlight";
    /** After the page's slide-in, so the glow is seen. */
    private static final long HIGHLIGHT_DELAY_MS = 350;

    private String mPageId;
    private SettingsAdapter mAdapter;
    private RecyclerView mList;
    private TextView mTitle;
    @Nullable private Dialog mDialog;
    /** The row's title and path. */
    @Nullable private String[] mHighlight;

    public static SettingsPageFragment newInstance(@NonNull String pageId) {
        return newInstance(pageId, null);
    }

    static SettingsPageFragment newInstance(@NonNull String pageId, @Nullable SettingsSearch.Entry highlight) {
        SettingsPageFragment fragment = new SettingsPageFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PAGE, pageId);
        if (highlight != null) {
            args.putStringArray(ARG_HIGHLIGHT, new String[] {String.valueOf(highlight.title), highlight.path});
        }
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    public String getPageId() {
        return mPageId;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mPageId = requireArguments().getString(ARG_PAGE, SettingsPages.ROOT);
        mHighlight = requireArguments().getStringArray(ARG_HIGHLIGHT);
        // Once: coming back to this page later (or after a recreation) shouldn't glow again.
        requireArguments().remove(ARG_HIGHLIGHT);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_mobile_settings_page, container, false);
        mTitle = view.findViewById(R.id.settings_title);
        mList = view.findViewById(R.id.settings_list);
        // MEETUBE(settings back): a beat for the button's press (animator/press_3d) to show before the page goes.
        view.findViewById(R.id.settings_back).setOnClickListener(v -> v.postDelayed(() -> {
            if (isResumed()) {
                requireActivity().getOnBackPressedDispatcher().onBackPressed();
            }
        }, 140));

        mAdapter = new SettingsAdapter(this);
        mList.setLayoutManager(new LinearLayoutManager(requireContext()));
        mList.addItemDecoration(new SettingsCards(requireContext())); // MEETUBE(settings cards)
        mList.setAdapter(mAdapter);
        // Rows are rebound in place when a value changes: no cross-fade on every tap. Rows a pick
        // adds or removes (Mini player look, issue #528) fade, and the rows below slide over.
        androidx.recyclerview.widget.DefaultItemAnimator animator = new androidx.recyclerview.widget.DefaultItemAnimator();
        animator.setSupportsChangeAnimations(false);
        animator.setRemoveDuration(180);
        animator.setMoveDuration(320);
        animator.setAddDuration(240);
        mList.setItemAnimator(animator);
        com.newtube.mobile.ui.common.BounceOverscroll.edgeHaptics(mList, () -> true); // MEETUBE(edge haptics)
        // The rows go in before the first layout: the list's saved position (coming back from a
        // page opened over this one, or after a recreation) is dropped by a layout with no items.
        rebuild();
        if (mHighlight != null) {
            int index = mAdapter.indexOf(mHighlight[0], mHighlight[1]);
            if (index > 2) {
                // Before the first layout, like the rows: the row lands a third of the way down.
                ((LinearLayoutManager) mList.getLayoutManager()).scrollToPositionWithOffset(index,
                        getResources().getDisplayMetrics().heightPixels / 4);
            }
        }
        return view;
    }

    /**
     * MEETUBE(status bar): the activity no longer pads for the status bar, so the page grows its top
     * bar by that height (the frost runs up through it, the title stays where it was) and pushes
     * the rows down the same amount. The search pill keeps clear of the gesture bar.
     */
    private void blendIntoStatusBar(View root) {
        View bar = root.findViewById(R.id.settings_bar);
        View search = root.findViewById(R.id.settings_search_field);
        int[] base = new int[4];
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int top = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top;
            ViewGroup.LayoutParams barParams = bar.getLayoutParams();
            ViewGroup.MarginLayoutParams searchParams = (ViewGroup.MarginLayoutParams) search.getLayoutParams();
            if (base[0] == 0) {
                base[0] = barParams.height;
                base[1] = mList.getPaddingTop();
                base[3] = mList.getPaddingBottom();
                base[2] = searchParams.bottomMargin;
            }
            barParams.height = base[0] + top;
            bar.setLayoutParams(barParams);
            ViewGroup.MarginLayoutParams row = (ViewGroup.MarginLayoutParams) ((ViewGroup) bar).getChildAt(0).getLayoutParams();
            row.topMargin = top;
            ((ViewGroup) bar).getChildAt(0).setLayoutParams(row);
            // Edge to edge: the rows run under the gesture bar and the last one scrolls clear of it.
            int navBar = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            mList.setPadding(mList.getPaddingLeft(), base[1] + top, mList.getPaddingRight(), base[3] + navBar);
            searchParams.bottomMargin = base[2] + navBar;
            search.setLayoutParams(searchParams);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(root);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // MEETUBE(glass): the top bar frosts the rows scrolling under it.
        com.newtube.mobile.ui.common.Glass.blur(view.findViewById(R.id.settings_bar), view.findViewById(R.id.settings_blur_target));
        blendIntoStatusBar(view);
        if (SettingsPages.ROOT.equals(mPageId)) {
            View search = view.findViewById(R.id.settings_search_field);
            search.setVisibility(View.VISIBLE);
            // MEETUBE(glass): frosted over the page; the rows scroll under it and end above it.
            com.newtube.mobile.ui.common.Glass.blur(search, view.findViewById(R.id.settings_blur_target));
            mList.setPadding(mList.getPaddingLeft(), mList.getPaddingTop(), mList.getPaddingRight(),
                    mList.getPaddingBottom() + getResources().getDimensionPixelSize(R.dimen.mobile_settings_search_room));
            search.setOnClickListener(v -> {
                if (getActivity() instanceof MobileSettingsActivity) {
                    ((MobileSettingsActivity) getActivity()).openSearch(this);
                }
            });
        }
        if (mHighlight != null) {
            String[] row = mHighlight;
            mHighlight = null;
            mList.postDelayed(() -> glow(row), HIGHLIGHT_DELAY_MS);
        }
    }

    /** Android Settings' way of showing where a search result is: the row lights up, then fades. */
    private void glow(@NonNull String[] row) {
        if (getContext() == null || mList == null) {
            return;
        }
        RecyclerView.ViewHolder holder = mList.findViewHolderForAdapterPosition(mAdapter.indexOf(row[0], row[1]));
        if (holder == null) {
            return;
        }
        View view = holder.itemView;
        ColorDrawable light = new ColorDrawable(ContextCompat.getColor(requireContext(), R.color.mobile_settings_search_highlight));
        light.setAlpha(0);
        view.setForeground(light);
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(light, PropertyValuesHolder.ofKeyframe("alpha",
                Keyframe.ofInt(0f, 0), Keyframe.ofInt(0.15f, 255), Keyframe.ofInt(0.6f, 255), Keyframe.ofInt(1f, 0)));
        animator.setDuration(1600);
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (view.getForeground() == light) {
                    view.setForeground(null);
                }
            }
        });
        animator.start();
    }

    @Override
    public void onResume() {
        super.onResume();
        // A sheet or another page may have changed a value; same rows, so they rebind in place.
        rebuild();
        if (SettingsPages.SMART_OFFLINE.equals(mPageId)) { // MEETUBE(issue #301): the batch line follows the queue
            com.newtube.mobile.downloads.DownloadRegistry.instance(requireContext()).addListener(mDownloadsChanged);
        }
    }

    private final com.newtube.mobile.downloads.DownloadRegistry.Listener mDownloadsChanged = this::rebuild;

    @Override
    public void onPause() {
        com.newtube.mobile.downloads.DownloadRegistry.instance(requireContext()).removeListener(mDownloadsChanged);
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        if (mDialog != null) {
            mDialog.dismiss();
            mDialog = null;
        }
        super.onDestroyView();
    }

    /** Builds the page again: its rows, and which of them exist, may depend on other values. */
    public void rebuild() {
        if (getContext() == null || mAdapter == null) {
            return;
        }
        SettingsPages.Page page = SettingsPages.build(requireContext(), mPageId);
        mTitle.setText(page.title);
        mAdapter.submit(page.rows);
    }

    /** Opens another page of the tree on top of this one. */
    public void openPage(@NonNull String pageId) {
        if (getActivity() instanceof MobileSettingsActivity) {
            ((MobileSettingsActivity) getActivity()).openPage(this, pageId);
        }
    }

    @Override
    public void onRowClicked(@NonNull SettingsRow row) {
        switch (row.kind) {
            case SettingsRow.KIND_LINK:
                if (row.page != null) {
                    openPage(row.page);
                } else if (row.action != null) {
                    row.action.run(this);
                }
                break;
            case SettingsRow.KIND_SWITCH:
                if (row.checked != null && row.toggle != null) {
                    row.toggle.set(!row.checked.getAsBoolean());
                    applied(row);
                }
                break;
            case SettingsRow.KIND_CHOICE:
                showChoiceDialog(row);
                break;
            default:
                break;
        }
    }

    private void applied(SettingsRow row) {
        rebuild();
        if (row.restart) {
            offerRestart();
        }
    }

    /** A change that lands after a restart says so, and offers to do it now. */
    public void offerRestart() {
        // The snackbar outlives this page (it sits on the activity): its action can't ask the
        // fragment for a context after Back took the page away.
        Context app = requireContext().getApplicationContext();
        MobileSnackbar.show(requireContext(), getString(R.string.mobile_settings_restart_needed),
                getString(R.string.mobile_settings_restart), () -> Utils.restartTheApp(app));
    }

    /**
     * The choice sheet (MEETUBE: was a centred dialog): the options as a radio list, the current one
     * marked, in the app's frosted bottom sheet; a tap applies that option and closes the sheet.
     */
    private void showChoiceDialog(SettingsRow row) {
        if (row.options == null || row.pick == null) {
            return;
        }
        List<SettingsRow.Option> options = row.options;
        int current = row.currentIndex();

        BottomSheetDialog sheet = com.newtube.mobile.ui.common.Haptics.watch(new BottomSheetDialog(requireContext())); // MEETUBE(glass): frosted
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View content = inflater.inflate(R.layout.sheet_mobile_speed, null);
        ((TextView) content.findViewById(R.id.speed_sheet_title)).setText(row.title);
        content.findViewById(R.id.speed_sheet_more).setVisibility(View.GONE);
        ViewGroup list = content.findViewById(R.id.speed_sheet_list);
        for (int i = 0; i < options.size(); i++) {
            SettingsRow.Option option = options.get(i);
            View view = inflater.inflate(R.layout.item_mobile_settings_choice, list, false);
            ((RadioButton) view.findViewById(R.id.settings_choice_radio)).setChecked(i == current);
            ((TextView) view.findViewById(R.id.settings_choice_label)).setText(option.label);
            TextView description = view.findViewById(R.id.settings_choice_description);
            description.setText(option.description);
            description.setVisibility(option.description != null ? View.VISIBLE : View.GONE);
            ImageView icon = view.findViewById(R.id.settings_choice_icon);
            icon.setImageResource(option.icon);
            icon.setVisibility(option.icon != 0 ? View.VISIBLE : View.GONE);
            int which = i;
            view.setOnClickListener(v -> {
                sheet.dismiss();
                if (which != current) {
                    row.pick.pick(option.value);
                    applied(row);
                }
            });
            list.addView(view);
        }
        sheet.setContentView(content);
        com.newtube.mobile.ui.common.FocusRing.install(sheet.getWindow()); // MEETUBE(tv)
        com.newtube.mobile.ui.common.FocusRing.focusFirstRow(sheet.getWindow());
        // A long list (UI scale, quality) opens whole rather than half-peeked.
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        showDialog(sheet);
        sheet.show();
    }

    /** For rows whose action opens their own dialog. */
    public void showDialog(@NonNull Dialog dialog) {
        if (mDialog != null && mDialog.isShowing()) {
            mDialog.dismiss();
        }
        mDialog = Haptics.watch(dialog);
    }
}
