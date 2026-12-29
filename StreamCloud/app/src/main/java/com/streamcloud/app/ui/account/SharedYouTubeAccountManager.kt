package com.streamcloud.app.ui.account

import android.content.Context
import android.content.Intent
import com.streamcloud.app.BuildConfig

/** Open the embedded YouTube account manager on phones so Music sign-out affects both screens. */
fun openSharedYouTubeAccountManager(context: Context): Boolean {
    if (BuildConfig.TV_BUILD) return false
    return runCatching {
        context.startActivity(
            Intent().setClassName(
                context.packageName,
                "com.newtube.mobile.ui.signin.SharedYouTubeAccountActivity",
            ),
        )
        true
    }.getOrDefault(false)
}

/** Keep the embedded YouTube account picker aligned with a selected Music account. */
fun selectSharedYouTubeAccount(context: Context, authUser: Int): Boolean {
    if (BuildConfig.TV_BUILD || authUser < 0) return false
    return runCatching {
        context.startActivity(
            Intent().setClassName(
                context.packageName,
                "com.newtube.mobile.ui.signin.SharedYouTubeAccountActivity",
            ).putExtra("select_auth_user", authUser),
        )
        true
    }.getOrDefault(false)
}
