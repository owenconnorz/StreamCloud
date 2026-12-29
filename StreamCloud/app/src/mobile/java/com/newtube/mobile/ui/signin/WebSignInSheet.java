package com.newtube.mobile.ui.signin;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.youtubeapi.web.WebSession;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.newtube.mobile.ui.common.MobileSnackbar;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

/** Shared explanation for every optional web-only feature. The theme supplies the sheet surface. */
public final class WebSignInSheet {
    private WebSignInSheet() {}

    /** Signed out: explain, then open Google's page. Signed in: confirm, then sign out. */
    public static void manage(Activity activity, Runnable onSignedOut) {
        if (!WebSignInState.isSignedIn(activity)) {
            show(activity, () -> activity.startActivity(new Intent(activity, MobileWebSignInActivity.class)));
            return;
        }
        Haptics.watch(new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_web_signin_sign_out)
                .setMessage(R.string.mobile_web_signin_sign_out_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mobile_accounts_sign_out, (dialog, which) ->
                        Completable.fromAction(() -> {
                            YouTubeMusicSessionBridge.clearAll(activity);
                            WebSignInState.clearCookies();
                            WebSignInState.clear(activity);
                        }).subscribeOn(Schedulers.io())
                                .observeOn(AndroidSchedulers.mainThread())
                                .subscribe(onSignedOut::run, error -> MobileSnackbar.show(
                                        activity, R.string.mobile_web_signin_sign_out_failed)))
                .show());
    }

    /** MEETUBE(one sign-in): the web sign-in ends with the last account, no question asked. */
    public static void signOutQuietly(Activity activity) {
        Completable.fromAction(() -> {
            YouTubeMusicSessionBridge.clearAll(activity);
            WebSignInState.clearCookies();
            WebSignInState.clear(activity);
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe(() -> { }, error -> { });
    }

    /**
     * The web account picker, the one place web accounts are chosen (live chat, Accounts,
     * Settings): a frosted sheet of avatar rows (tap = the account that speaks), then Add and Sign
     * out. {@code onChanged} runs after a pick or a sign-out; {@code add} opens the add page.
     */
    public static void pickAccount(Activity activity, Runnable onChanged, Runnable add) {
        pickAccount(activity, onChanged, add, 0);
    }

    /** The same picker with a line under the title saying what the account is used for (0 = none). */
    public static void pickAccount(Activity activity, Runnable onChanged, Runnable add, int note) {
        // MEETUBE(one sign-in): the one account list, the You page's, wherever an account is picked.
        com.newtube.mobile.ui.browse.AccountsSheet.show(activity, onChanged);
    }

    /** The avatar, round; the person glyph (tinted like the sheet's icons) until there is one. */
    public static void loadAvatar(Activity activity, ImageView view, String photo) {
        if (photo != null) {
            view.clearColorFilter();
            Glide.with(activity).load(photo).circleCrop().placeholder(R.drawable.ic_mobile_account).into(view);
        } else {
            view.setImageResource(R.drawable.ic_mobile_account);
            view.setColorFilter(ContextCompat.getColor(activity, R.color.mobile_color_on_surface));
        }
    }

    /** Intent for the add-account page (keeps the accounts already signed in). */
    public static Intent addAccountIntent(Activity activity) {
        return new Intent(activity, MobileWebSignInActivity.class).putExtra(MobileWebSignInActivity.EXTRA_ADD, true);
    }

    public static void show(Activity activity, Runnable signIn) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(activity));
        View content = LayoutInflater.from(sheet.getContext()).inflate(R.layout.sheet_mobile_web_signin, null);
        content.findViewById(R.id.web_signin_continue).setOnClickListener(v -> {
            sheet.dismiss();
            signIn.run();
        });
        content.findViewById(R.id.web_signin_not_now).setOnClickListener(v -> sheet.dismiss());
        sheet.setContentView(content);
        sheet.show();
    }
}
