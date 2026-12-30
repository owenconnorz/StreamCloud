package com.newtube.mobile.ui.channel;

import android.view.View;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * NEWTUBE(page-load-errors): the first-page failure state of the channel and uploads/playlist
 * pages ({@code mobile_page_load_state.xml}) - the Home feed's empty state, same icon, type and
 * Try again button.
 *
 * <p>The button is shown for {@link LoadFailure#EMPTY} too: at this seam an empty destination and a
 * failure the service swallowed into {@code null} look identical (see {@link LoadFailure}), so the
 * wording stays neutral but the way out stays on screen.</p>
 */
final class PageLoadState {
    private final ComposePageLoadStateView mView;

    PageLoadState(View container, Runnable onRetry) {
        mView = (ComposePageLoadStateView) container;
        mView.setOnRetry(onRetry);
    }

    void show(int state) {
        show(state, mView.getContext().getString(messageFor(state)));
    }

    void show(int state, CharSequence message) {
        mView.show(message, true);
    }

    void hide() {
        mView.hide();
    }

    boolean isShowing() {
        return mView.isShowing();
    }

    /** First-page wording; also the snackbar wording when a refresh fails over kept rows. */
    static int messageFor(int state) {
        switch (state) {
            case LoadFailure.NO_CONNECTION:
                return R.string.mobile_empty_no_connection;
            case LoadFailure.ERROR:
                return R.string.mobile_page_load_error;
            case LoadFailure.EMPTY:
            default:
                return R.string.mobile_empty_generic;
        }
    }
}
