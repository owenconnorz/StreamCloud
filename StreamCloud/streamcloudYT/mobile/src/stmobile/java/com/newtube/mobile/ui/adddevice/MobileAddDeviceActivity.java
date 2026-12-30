package com.newtube.mobile.ui.adddevice;

import android.os.Bundle;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.presenters.AddDevicePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.AddDeviceView;
import com.newtube.mobile.ui.common.MobileActivity;

/**
 * Touch companion-device / remote-control pairing screen (GAP 3).
 *
 * <p>Replaces the Leanback {@code AddDeviceActivity} (a GuidedStep) that
 * {@link com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.RemoteControlSettingsPresenter}
 * launches. The remote-control backend is reused UNCHANGED - this Activity is only the touch re-skin
 * of the {@link AddDeviceView} contract:</p>
 *
 * <ul>
 *   <li>{@link #showCode(String)} renders the pairing code (large + monospace). The code is generated
 *       by {@code AddDevicePresenter} via {@code RemoteControlService.getPairingCodeObserve()}; the
 *       user types it into the YouTube app on their phone (Settings / Watch on TV) to link this
 *       device.</li>
 *   <li>The "Done" button (and the toolbar back arrow) call {@code AddDevicePresenter.onActionClicked()}
 *       which calls back into {@link #close()} to finish.</li>
 * </ul>
 *
 * <p>Presenter wiring mirrors the TV {@code AddDeviceFragment}: {@code setView} + {@code
 * onViewInitialized} in {@link #onCreate} (the presenter subscribes and pushes the code through
 * {@link #showCode}), {@code onViewDestroyed} in {@link #onDestroy}.</p>
 */
public class MobileAddDeviceActivity extends MobileActivity implements AddDeviceView {
    private AddDevicePresenter mPresenter;
    private ComposeAddDeviceView mComposeScreen;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mComposeScreen = new ComposeAddDeviceView(this);
        mComposeScreen.setOnDone(this::onDone);
        setContentView(mComposeScreen);

        mPresenter = AddDevicePresenter.instance(this);
        mPresenter.setView(this);
        mPresenter.onViewInitialized();
    }

    private void onDone() {
        if (mPresenter != null) {
            mPresenter.onActionClicked(); // -> close()
        } else {
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
    }

    /** NEWTUBE(theme): re-coloured in place, so the pairing code and its poll survive. */
    @Override
    protected boolean onThemeChanged(int night) {
        if (mComposeScreen != null) mComposeScreen.refreshTheme();
        return recolourInPlace(night) || super.onThemeChanged(night);
    }

    @Override
    protected void onDestroy() {
        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onViewDestroyed();
        }

        super.onDestroy();
    }

    // ---------------------------------------------------------------------------------
    // AddDeviceView
    // ---------------------------------------------------------------------------------

    @Override
    public void showCode(String userCode) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || TextUtils.isEmpty(userCode)) {
                return;
            }

            mComposeScreen.showCode(userCode);
        });
    }

    @Override
    public void close() {
        runOnUiThread(this::finish);
    }
}
