package com.newtube.mobile.ui.signin;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Copies the selected YouTube web session into StreamCloud Music's private account store. */
public final class YouTubeMusicSessionBridge {
    private static final String MUSIC_URL = "https://music.youtube.com/";
    private static final String AUTHORITY_SUFFIX = ".youtube-auth-bridge";
    private static final String EXTRA_COOKIE = "cookie";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_AVATAR = "avatar";
    private static final String EXTRA_AUTH_USER = "auth_user";
    private static final String RESULT_OK = "ok";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private YouTubeMusicSessionBridge() {}

    public static boolean sync(Context context, int authUser, String name, String avatar) {
        try {
            String cookie = CookieManager.getInstance().getCookie(MUSIC_URL);
            if (!hasAuthCookie(cookie)) return false;

            Bundle values = new Bundle();
            values.putString(EXTRA_COOKIE, cookie);
            values.putString(EXTRA_NAME, name != null ? name : "");
            values.putString(EXTRA_AVATAR, avatar != null ? avatar : "");
            values.putInt(EXTRA_AUTH_USER, authUser);
            Bundle result = context.getContentResolver().call(
                    Uri.parse("content://" + context.getPackageName() + AUTHORITY_SUFFIX),
                    "save_youtube_music_account",
                    null,
                    values);
            return result != null && result.getBoolean(RESULT_OK, false);
        } catch (Exception ignored) {
            // The YouTube sign-in remains successful if the optional Music bridge is unavailable.
            return false;
        }
    }

    public static boolean syncSelected(Context context) {
        int slot = WebSignInState.selectedSlot(context);
        for (WebSignInState.Account account : WebSignInState.accounts(context)) {
            if (account.slot == slot) {
                return sync(context, slot, account.name, account.photo);
            }
        }
        return false;
    }

    public static void syncSelectedAsync(Context context) {
        Context appContext = context.getApplicationContext();
        WORKER.execute(() -> syncSelected(appContext));
    }

    public static void clear(Context context, int authUser) {
        try {
            Bundle values = new Bundle();
            values.putInt(EXTRA_AUTH_USER, authUser);
            context.getContentResolver().call(
                    Uri.parse("content://" + context.getPackageName() + AUTHORITY_SUFFIX),
                    "clear_youtube_music_account",
                    null,
                    values);
        } catch (Exception ignored) {
            // Keep sign-out working if the main app process is not available.
        }
    }

    public static void clearAll(Context context) {
        for (WebSignInState.Account account : WebSignInState.accounts(context)) {
            clear(context, account.slot);
        }
    }

    public static void clearAsync(Context context, int authUser) {
        Context appContext = context.getApplicationContext();
        WORKER.execute(() -> clear(appContext, authUser));
    }

    private static boolean hasAuthCookie(String cookie) {
        if (cookie == null) return false;
        for (String pair : cookie.split(";")) {
            String name = pair.substring(0, pair.indexOf('=') < 0 ? pair.length() : pair.indexOf('=')).trim();
            if ("SAPISID".equals(name) || "__Secure-3PAPISID".equals(name) || "__Secure-1PAPISID".equals(name)) {
                return true;
            }
        }
        return false;
    }
}
