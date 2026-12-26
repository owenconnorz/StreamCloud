package com.nuvio.tv.youtube

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class YtAccount(val id: Int, val name: String, val avatar: String?, val selected: Boolean)

data class YouTubeAccountState(
    val signedIn: Boolean = false,
    /** False until MeeTube TV's account is in the engine, so nothing is loaded for nobody first. */
    val checked: Boolean = false,
    val accountName: String? = null,
    val accounts: List<YtAccount> = emptyList()
)

/** MeeTube TV's account, as the screens show it. */
class YouTubeAccountViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(YouTubeAccountState())
    val state: StateFlow<YouTubeAccountState> = _state.asStateFlow()

    /** The account it was opened with last */
    fun useLast() = use { YouTubeAccountScopes.last(getApplication()) }

    fun use(account: MeeTubeAccount?) = use { account }

    private fun use(which: () -> MeeTubeAccount?) {
        viewModelScope.launch(Dispatchers.IO) {
            val account = which().takeIf { YouTubeAccountScopes.use(getApplication(), it) }
            _state.value = YouTubeAccountState(
                signedIn = account != null,
                checked = true,
                accountName = account?.name,
                accounts = listOfNotNull(account?.let {
                    YtAccount("${it.token}|${it.page}".hashCode(), it.name.orEmpty(), it.picture, true)
                })
            )
        }
    }
}
