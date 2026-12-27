package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileSnackbar;

/** A status label carried by the title during the player's minimize animation: Karaoke, else Slowed + reverb's. */
public final class KaraokeChip extends LinearLayout {
    private final Runnable listener = this::refresh;
    private TextView label;
    private android.widget.ImageView mic;
    private View progress;

    public KaraokeChip(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        label = findViewById(R.id.karaoke_chip_text);
        mic = findViewById(R.id.karaoke_chip_mic);
        progress = findViewById(R.id.karaoke_chip_progress);
        int ink = label.getCurrentTextColor();
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(MeeTuneAdapter.dp(getContext(), 22));
        pill.setColor(ColorUtils.setAlphaComponent(ink, 46));
        pill.setStroke(1, ColorUtils.setAlphaComponent(ink, 89));
        setBackground(pill);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MeeTuneKaraoke.addStateListener(listener);
        MeeTuneSlowed.addListener(listener);
        refresh();
    }

    @Override
    protected void onDetachedFromWindow() {
        MeeTuneKaraoke.removeStateListener(listener);
        MeeTuneSlowed.removeListener(listener);
        super.onDetachedFromWindow();
    }

    private void refresh() {
        if (!MeeTuneKaraoke.isOn() && MeeTuneSlowed.isActive(getContext())) {
            mic.setImageResource(R.drawable.ic_mobile_tune);
            mic.setVisibility(VISIBLE);
            progress.setVisibility(GONE);
            label.setText(MeeTuneSlowed.label(getContext()));
            setVisibility(VISIBLE);
            setOnClickListener(v -> { // a tap opens its sheet
                android.app.Activity a = activity();
                if (a != null) MeeTuneSongMenu.slowedSheet(a);
            });
            return;
        }
        setOnClickListener(v -> { // a tap asks before karaoke goes off
            android.app.Activity a = activity();
            if (a == null || !MeeTuneKaraoke.isOn()) return;
            MeeTuneSongMenu.glassConfirm(a, a.getString(R.string.meetune_karaoke_off_title),
                    a.getString(R.string.meetune_karaoke_off_message), android.R.string.cancel,
                    R.string.meetune_karaoke_off_action, () -> {
                        MeeTuneKaraoke.setOn(false);
                        MobileSnackbar.show(a, R.string.streamcloud_music_karaoke_off_snack);
                    });
        });
        boolean preparing = MeeTuneKaraoke.isPreparing();
        mic.setImageResource(R.drawable.ic_mobile_mic);
        mic.setVisibility(preparing ? GONE : VISIBLE);
        progress.setVisibility(preparing ? VISIBLE : GONE);
        label.setText(preparing ? R.string.meetune_karaoke_preparing : R.string.meetune_karaoke);
        setVisibility(MeeTuneKaraoke.isOn() ? VISIBLE : GONE);
    }

    private android.app.Activity activity() {
        Context c = getContext();
        while (c instanceof android.content.ContextWrapper && !(c instanceof android.app.Activity)) {
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return c instanceof android.app.Activity ? (android.app.Activity) c : null;
    }

    int contentWidth() {
        View icon = progress.getVisibility() == VISIBLE ? progress : mic;
        LayoutParams text = (LayoutParams) label.getLayoutParams();
        return getPaddingLeft() + getPaddingRight() + icon.getLayoutParams().width + text.getMarginStart()
                + (int) Math.ceil(label.getPaint().measureText(label.getText().toString()));
    }
}
