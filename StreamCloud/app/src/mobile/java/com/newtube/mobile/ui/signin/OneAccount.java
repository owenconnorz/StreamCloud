package com.newtube.mobile.ui.signin;

import android.content.Context;

import androidx.annotation.Nullable;

import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;

import java.util.List;
import java.util.Locale;

/**
 * MEETUBE(one sign-in): one account everywhere. Every sign-in signs in both ways at once (the
 * account sign-in for videos, and Google's web sign-in for live chat, comments, posts and
 * MeeTune), and the web sign-in follows the account picked: the web account of the same name.
 */
public final class OneAccount {
    private OneAccount() {}

    /** The web sign-in switches to the selected account's, when it has one. */
    public static void follow(Context context) {
        for (Account account : accounts()) {
            if (account.isSelected()) {
                follow(context, account);
                return;
            }
        }
    }

    public static void follow(Context context, @Nullable Account account) {
        WebSignInState.Account web = webFor(context, account);
        if (web != null && web.slot != WebSignInState.selectedSlot(context)) {
            WebSignInState.select(context, web.slot);
        }
        if (web != null) {
            YouTubeMusicSessionBridge.syncSelectedAsync(context);
        }
    }

    /** Select the same web account from a Music account row. */
    public static boolean selectWebAccount(android.app.Activity activity, int slot) {
        WebSignInState.Account web = null;
        for (WebSignInState.Account candidate : WebSignInState.accounts(activity)) {
            if (candidate.slot == slot) {
                web = candidate;
                break;
            }
        }
        if (web == null) return false;

        for (Account account : accounts()) {
            WebSignInState.Account linked = webFor(activity, account);
            if (linked != null && linked.slot == slot) {
                AccountSelectionPresenter.instance(activity).selectAccount(account);
                WebSignInState.select(activity, slot);
                YouTubeMusicSessionBridge.syncSelectedAsync(activity);
                return true;
            }
        }

        WebSignInState.select(activity, slot);
        YouTubeMusicSessionBridge.syncSelectedAsync(activity);
        return true;
    }

    @Nullable
    public static WebSignInState.Account webFor(Context context, @Nullable Account account) {
        WebSignInState.Account web = webNamed(context, account != null ? account.getName() : null);
        // #600: a brand account carries its channel's name; the web sign-in is its owner's, the
        // account that came in with the same sign-in (same refresh token, no page id).
        if (web == null && account instanceof YouTubeAccount && ((YouTubeAccount) account).getPageIdToken() != null) {
            List<Account> storedAccounts = accounts();
            YouTubeAccount brand = (YouTubeAccount) account;
            // #668: startup storage sync can discover a brand channel without its owner's refresh
            // token. Recover it only from a matching owner email or one unambiguous owner token.
            recoverMissingBrandRefreshToken(brand, storedAccounts);
            String token = brand.getRefreshToken();
            for (Account owner : storedAccounts) {
                if (owner instanceof YouTubeAccount && ((YouTubeAccount) owner).getPageIdToken() == null
                        && token != null && token.equals(((YouTubeAccount) owner).getRefreshToken())) {
                    return webNamed(context, owner.getName());
                }
            }
        }
        return web;
    }

    /**
     * Repairs a brand profile discovered by YouTubeAccountManager.syncStorage(). That path can
     * create a YouTubeAccount from AccountInt without assigning the selected owner's refresh
     * token; the account then survives in memory but cannot be mapped back to its web sign-in.
     *
     * Prefer a matching owner email. When the email is unavailable (or no owner exposes it), only
     * accept a token if every token-bearing owner profile resolves to the same value. Never guess
     * between multiple Google accounts. The normal account-selection path persists this repair.
     */
    static void recoverMissingBrandRefreshToken(YouTubeAccount brand, List<Account> storedAccounts) {
        if (brand == null || brand.getPageIdToken() == null || hasText(brand.getRefreshToken())
                || storedAccounts == null || storedAccounts.isEmpty()) {
            return;
        }

        String brandEmail = normalizeEmail(brand.getEmail());
        String matchingOwnerToken = null;
        boolean matchingOwnerFound = false;
        boolean matchingOwnerAmbiguous = false;

        if (brandEmail != null) {
            for (Account candidate : storedAccounts) {
                if (!(candidate instanceof YouTubeAccount)) continue;
                YouTubeAccount owner = (YouTubeAccount) candidate;
                if (owner.getPageIdToken() != null || !brandEmail.equals(normalizeEmail(owner.getEmail()))) continue;

                matchingOwnerFound = true;
                String token = owner.getRefreshToken();
                if (!hasText(token)) continue;
                if (matchingOwnerToken == null) {
                    matchingOwnerToken = token;
                } else if (!matchingOwnerToken.equals(token)) {
                    matchingOwnerAmbiguous = true;
                    break;
                }
            }

            if (matchingOwnerFound) {
                if (!matchingOwnerAmbiguous && hasText(matchingOwnerToken)) {
                    brand.setRefreshToken(matchingOwnerToken);
                }
                return;
            }
        }

        String onlyOwnerToken = null;
        int ownerProfiles = 0;
        for (Account candidate : storedAccounts) {
            if (!(candidate instanceof YouTubeAccount)) continue;
            YouTubeAccount owner = (YouTubeAccount) candidate;
            if (owner.getPageIdToken() != null) continue;
            ownerProfiles++;
            String token = owner.getRefreshToken();
            if (hasText(token)) {
                if (onlyOwnerToken == null) {
                    onlyOwnerToken = token;
                } else if (!onlyOwnerToken.equals(token)) {
                    return;
                }
            }
        }

        // A single token among several owner profiles is not proof: another owner may itself be
        // missing its token. Without an email match, recover only when there is exactly one owner.
        if (ownerProfiles == 1 && hasText(onlyOwnerToken)) {
            brand.setRefreshToken(onlyOwnerToken);
        }
    }

    @Nullable
    private static String normalizeEmail(@Nullable String email) {
        if (!hasText(email)) return null;
        return email.trim().toLowerCase(Locale.US);
    }

    private static boolean hasText(@Nullable String value) {
        return value != null && !value.trim().isEmpty();
    }

    @Nullable
    private static WebSignInState.Account webNamed(Context context, @Nullable String name) {
        if (name == null) return null;
        for (WebSignInState.Account web : WebSignInState.accounts(context)) {
            if (web.name != null && web.name.trim().equalsIgnoreCase(name.trim())) return web;
        }
        return null;
    }

    /** Set when the web sign-in just finished: the approval page that follows needs no second sign-in. */
    static boolean sWebJustSignedIn;

    /** After a web-only sign-in: the account sign-in too, unless that account has it already. */
    static void finishEverywhere(android.app.Activity activity, @Nullable String webName) {
        for (Account account : accounts()) {
            if (webName != null && account.getName() != null && account.getName().trim().equalsIgnoreCase(webName.trim())) {
                return;
            }
        }
        sWebJustSignedIn = true;
        com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter.instance(activity).start();
    }

    /** An account from before one sign-in has no web sign-in: say so and open Google's page for it. */
    public static void signInFirst(android.app.Activity activity, Account account) {
        String name = account.getName() != null ? account.getName() : account.getEmail();
        android.widget.Toast.makeText(activity, activity.getString(
                com.liskovsoft.smartyoutubetv2.tv.R.string.mobile_accounts_sign_in_first, name), android.widget.Toast.LENGTH_LONG).show();
        activity.startActivity(WebSignInSheet.addAccountIntent(activity));
    }

    /**
     * Once ever: the account in use was signed in before one sign-in (no web sign-in), so say why
     * and offer to sign in again. Close counts down and closes the message after 5 seconds.
     */
    public static void askToSignInAgainOnce(android.app.Activity activity) {
        android.content.SharedPreferences prefs = activity.getSharedPreferences("one_account", Context.MODE_PRIVATE);
        if (activity.isFinishing() || prefs.getBoolean("sign_in_again_asked", false)) return;
        java.util.List<Account> accounts = accounts();
        if (accounts.isEmpty()) return; // not loaded yet on a cold start (or signed out): ask on a later resume
        Account selected = null;
        for (Account a : accounts) if (a.isSelected()) selected = a;
        prefs.edit().putBoolean("sign_in_again_asked", true).apply(); // only once, shown or not
        if (selected == null || webFor(activity, selected) != null) return;
        Account account = selected;
        // Watched before it shows, so it frosts like every other card dialog.
        androidx.appcompat.app.AlertDialog dialog = com.newtube.mobile.ui.common.Haptics.watch(new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                activity, com.liskovsoft.smartyoutubetv2.tv.R.style.MobileAlertDialog)
                .setTitle(com.liskovsoft.smartyoutubetv2.tv.R.string.mobile_accounts_sign_in_again_title)
                .setMessage(com.liskovsoft.smartyoutubetv2.tv.R.string.mobile_accounts_sign_in_again_why)
                .setPositiveButton(com.liskovsoft.smartyoutubetv2.tv.R.string.mobile_accounts_sign_in_again_button,
                        (d, w) -> signInFirst(activity, account))
                .setNegativeButton(" ", null)
                .create());
        dialog.show();
        android.widget.Button close = dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE);
        Runnable[] tick = new Runnable[1];
        int[] left = {5};
        tick[0] = () -> {
            if (!dialog.isShowing()) return;
            if (left[0] == 0) { dialog.dismiss(); return; }
            close.setText(activity.getString(com.liskovsoft.smartyoutubetv2.tv.R.string.mobile_accounts_close_in, left[0]--));
            close.postDelayed(tick[0], 1000);
        };
        tick[0].run();
    }

    public static java.util.List<Account> accounts() {
        java.util.List<Account> list = new java.util.ArrayList<>();
        MediaServiceManager.instance().loadAccounts(accounts -> { if (accounts != null) list.addAll(accounts); });
        return list;
    }
}
