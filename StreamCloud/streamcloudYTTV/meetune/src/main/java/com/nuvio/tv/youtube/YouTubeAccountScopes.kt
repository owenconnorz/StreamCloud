package com.nuvio.tv.youtube

import android.content.Context
import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.sharedutils.helpers.Helpers
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.liskovsoft.youtubeapi.service.internal.YouTubeAccountManager

enum class AccountScope { MUSIC }

/** The account MeeTube TV hands over as it opens MeeTune: the one in use there. */
data class MeeTubeAccount(val token: String, val page: String?, val name: String?, val picture: String?)

/**
 * The YouTube engine, with MeeTube TV's account in it: MeeTune has no sign-in of its own. The engine keeps its accounts
 * as one string in its settings; MeeTube TV's account is written there, the only one, before the engine reads it.
 */
object YouTubeAccountScopes {
    /** The engine; [scope] is always Music's. */
    fun engine(context: Context, @Suppress("UNUSED_PARAMETER") scope: AccountScope): ServiceManager {
        GlobalPreferences.instance(context.applicationContext)
        return YouTubeServiceManager.instance()
    }

    /** The account handed over last (null: none) */
    fun last(context: Context): MeeTubeAccount? =
        GlobalPreferences.instance(context.applicationContext).mediaServiceAccountData?.takeIf { it.isNotEmpty() }
            ?.let { Helpers.splitArray(it) }.orEmpty().mapNotNull { YouTubeAccount.from(it) }.firstOrNull { it.isSelected }
            ?.let { MeeTubeAccount(it.refreshToken, it.pageIdToken, it.name, it.avatarImageUrl) }

    /**
     * MeeTube TV's account in use (null: signed out there). False if Google refuses it (the sign-in was taken back): it is
     * a guest's then, since with a refused account in the engine nothing plays at all. Blocking.
     */
    @Synchronized
    fun use(context: Context, account: MeeTubeAccount?): Boolean {
        put(context, account)
        try {
            YouTubeSignInService.instance().checkAuth()
        } catch (e: Exception) {
            if (REFUSALS.any { it in e.message.orEmpty() }) {
                put(context, null)
                return false
            }
            // (no network: asked again with the first page)
        }
        return true
    }

    /** What Google says of a sign-in it no longer takes */
    private val REFUSALS = listOf("invalid_grant", "unauthorized_client")

    private fun put(context: Context, account: MeeTubeAccount?) {
        val preferences = GlobalPreferences.instance(context.applicationContext)
        // (id, name, picture, selected, token, email, has a channel, page, channel's name: YouTubeAccount.toString)
        val now = account?.let {
            YouTubeAccount.from(Helpers.mergeData(0, it.name, it.picture, true, it.token, null, true, it.page, null)).toString()
        }.orEmpty()
        val old = last(context)
        val signIn = YouTubeSignInService.instance()
        // (a process just started has the account in its settings, not in the engine yet)
        if (old?.token == account?.token && old?.page == account?.page && (account == null) == (signIn.selectedAccount == null)) {
            return
        }
        preferences.mediaServiceAccountData = now
        if (now.isEmpty()) {
            // (an empty string holds no accounts, but leaves those in memory)
            signIn.accounts.orEmpty().filterNotNull().forEach(signIn::removeAccount)
        } else {
            YouTubeAccountManager.instance(signIn).init()
        }
        signIn.invalidateCache()
        YouTubeServiceManager.instance().invalidateCache()
        Engine.resetClient()
    }

    /** (Nothing to keep: MeeTube TV hands the account over anew each time.) */
    fun save(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") scope: AccountScope) = Unit

    /** Renews the access token after account data failed to load; true if there is one now. */
    fun recover(context: Context, scope: AccountScope): Boolean {
        engine(context, scope)
        val signIn = YouTubeSignInService.instance()
        signIn.invalidateCache()
        runCatching { signIn.checkAuth() }
        return signIn.printDebugInfo().contains("header=ok")
    }
}
