package com.newtube.mobile.ui.browse;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.signin.WebSignInSheet;
import com.newtube.mobile.ui.signin.OneAccount;
import com.newtube.mobile.ui.signin.YouTubeMusicSessionBridge;
import com.newtube.mobile.ui.signin.WebSignInState;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.List;

/**
 * Accounts bottom sheet - the touch replacement for the TV {@code AccountSettingsPresenter}
 * AppDialog on the You tab's account row (user feedback: "very complex" - a radio group with a
 * cryptic "None" entry plus a remove flow driven by checkboxes acting as buttons).
 *
 * <p>One flat Material sheet instead: every stored account as an avatar row (tap = switch,
 * check = active), a "Use without account" row (the old "None": browse signed-out while keeping
 * the tokens stored), then plain actions - Add account (device-code sign-in), Sign out of the
 * active account behind a real confirm dialog ({@code removeAccount} deletes the stored token).
 * The TV's "Account settings" toggles are gone (2026-10-02): "separate settings per account" is in
 * Settings &gt; Advanced, and the password lock and the picker on start are kept off
 * ({@code PhoneOnlyPrefs}).
 *
 * <p>Switch/sign-out propagate through the same backend calls the old dialog used, so the
 * account-change listener chain (Home refresh etc.) is untouched.
 */
public final class AccountsSheet {

    private AccountsSheet() {
    }

    /**
     * Entry point: always the sheet, even when browsing signed-out, so a stored account is always
     * re-selectable.
     */
    public static void show(Activity activity, Runnable onAccountsChanged) {
        MediaServiceManager.instance().loadAccounts(accounts -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }

            buildAndShow(activity, accounts != null ? accounts : java.util.Collections.emptyList(), onAccountsChanged);
        });
    }

    private static void buildAndShow(Activity activity, List<Account> accounts, Runnable onAccountsChanged) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(activity));
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_accounts, null);
        LinearLayout list = content.findViewById(R.id.accounts_sheet_list);
        LinearLayout actions = content.findViewById(R.id.accounts_sheet_actions);

        Account selected = null;

        for (Account account : accounts) {
            if (account.isSelected()) {
                selected = account;
            }

            // Signed in before one sign-in: no web sign-in, so live chat and MeeTune can't follow it.
            boolean signInAgain = OneAccount.webFor(activity, account) == null;
            addAccountRow(activity, list, account, signInAgain, () -> {
                sheet.dismiss();
                if (signInAgain) { // signed in before one sign-in: not usable until it signs in again
                    OneAccount.signInFirst(activity, account);
                    return;
                }
                AccountSelectionPresenter.instance(activity).selectAccount(account);
                OneAccount.follow(activity, account); // live chat, comments and MeeTune too
                onAccountsChanged.run();
            });
        }

        addSignedOutRow(activity, list, selected == null, () -> {
            sheet.dismiss();
            AccountSelectionPresenter.instance(activity).selectAccount(null);
            onAccountsChanged.run();
        });

        addActionRow(activity, actions, R.drawable.ic_mobile_add, R.string.mobile_accounts_add, () -> {
            sheet.dismiss();
            YTSignInPresenter.instance(activity).start();
        });

        if (selected != null) {
            Account selectedAccount = selected;
            addActionRow(activity, actions, R.drawable.ic_mobile_logout, R.string.mobile_accounts_sign_out,
                    () -> confirmSignOut(activity, sheet, selectedAccount, accounts.size() == 1, onAccountsChanged));
        }

        sheet.setContentView(content);
        sheet.show();
    }

    private static void addAccountRow(Activity activity, LinearLayout parent, Account account, boolean signInAgain,
                                      Runnable onClick) {
        View row = inflateAccountRow(activity, parent);

        String name = account.getName() != null ? account.getName() : account.getEmail();
        String email = account.getEmail();
        boolean showEmail = email != null && !email.equals(name);

        ComposeAccountRowTextView nameView = row.findViewById(R.id.mobile_account_row_name);
        ComposeAccountRowTextView emailView = row.findViewById(R.id.mobile_account_row_email);
        ImageView avatarView = row.findViewById(R.id.mobile_account_row_avatar);

        nameView.setText(name);
        emailView.setSecondaryStyle(true);
        emailView.setText(showEmail ? email : null);
        emailView.setVisibility(showEmail ? View.VISIBLE : View.GONE);
        if (signInAgain) {
            emailView.setTextResource(R.string.mobile_accounts_sign_in_again);
            emailView.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                    emailView, androidx.appcompat.R.attr.colorPrimary));
            emailView.setVisibility(View.VISIBLE);
        }

        String avatarUrl = account.getAvatarImageUrl();
        if (avatarUrl != null && !avatarUrl.isEmpty()) {
            Glide.with(activity).load(avatarUrl).circleCrop()
                    .placeholder(R.drawable.ic_mobile_account).into(avatarView);
        } else {
            avatarView.setImageResource(R.drawable.ic_mobile_account);
            tintLikeIcon(activity, avatarView);
        }

        row.findViewById(R.id.mobile_account_row_check)
                .setVisibility(account.isSelected() ? View.VISIBLE : View.INVISIBLE);
        row.setOnClickListener(v -> onClick.run());
    }

    /** The old radio "None", spelled out: keep the stored accounts but browse signed-out. */
    private static void addSignedOutRow(Activity activity, LinearLayout parent, boolean checked, Runnable onClick) {
        View row = inflateAccountRow(activity, parent);

        ImageView avatarView = row.findViewById(R.id.mobile_account_row_avatar);
        avatarView.setImageResource(R.drawable.ic_mobile_account);
        tintLikeIcon(activity, avatarView);

        ComposeAccountRowTextView nameView = row.findViewById(R.id.mobile_account_row_name);
        nameView.setTextResource(R.string.mobile_accounts_signed_out);
        row.findViewById(R.id.mobile_account_row_email).setVisibility(View.GONE);

        row.findViewById(R.id.mobile_account_row_check)
                .setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
        row.setOnClickListener(v -> onClick.run());
    }

    private static void addActionRow(Activity activity, LinearLayout parent, int iconRes, int labelRes, Runnable onClick) {
        View row = LayoutInflater.from(activity).inflate(R.layout.item_mobile_you_row, parent, false);
        ((ImageView) row.findViewById(R.id.mobile_you_row_icon)).setImageResource(iconRes);
        row.findViewById(R.id.mobile_you_row_glass).setWillNotDraw(true); // the You page's bubble, not the sheet's
        ComposeYouRowLabelView label = row.findViewById(R.id.mobile_you_row_label);
        label.setActionStyle(true);
        label.setText(activity.getText(labelRes));
        row.setOnClickListener(v -> onClick.run());
        parent.addView(row);
    }

    private static View inflateAccountRow(Activity activity, LinearLayout parent) {
        View row = LayoutInflater.from(activity).inflate(R.layout.item_mobile_account_row, parent, false);
        parent.addView(row);
        return row;
    }

    /** Placeholder person glyph rows: tint like every other sheet icon (real avatars stay untinted). */
    private static void tintLikeIcon(Activity activity, ImageView view) {
        view.setColorFilter(ContextCompat.getColor(activity, R.color.mobile_color_on_surface));
    }

    private static void confirmSignOut(Activity activity, BottomSheetDialog sheet, Account account, boolean last,
                                       Runnable onAccountsChanged) {
        String who = account.getEmail() != null ? account.getEmail() :
                account.getName() != null ? account.getName() : "";
        WebSignInState.Account webAccount = OneAccount.webFor(activity, account);
        int removedAuthUser = webAccount != null ? webAccount.slot : -1;

        Haptics.watch(new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_accounts_sign_out_title)
                .setMessage(activity.getString(R.string.mobile_accounts_sign_out_confirm, who))
                .setPositiveButton(R.string.mobile_accounts_sign_out, (dialog, which) -> {
                    sheet.dismiss();
                    // Same backend path as the old dialog: delete the stored token, refresh Browse.
                    YouTubeServiceManager.instance().getSignInService().removeAccount(account);
                    if (last) {
                        WebSignInSheet.signOutQuietly(activity); // no account left anywhere
                    } else {
                        if (removedAuthUser >= 0) {
                            YouTubeMusicSessionBridge.clearAsync(activity, removedAuthUser);
                        }
                        OneAccount.follow(activity); // update Music to the remaining selected account
                    }
                    BrowsePresenter.instance(activity).refresh(false);
                    onAccountsChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }
}
