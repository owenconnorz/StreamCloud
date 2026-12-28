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
    /** False until the StreamCloud TV account is in the engine, so content is not loaded prematurely. */
    val checked: Boolean = false,
    val accountName: String? = null,
    val accounts: List<YtAccount> = emptyList()
)

/** The signed-in YouTube account shown on the StreamCloud Music screen. */
class YouTubeAccountViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(YouTubeAccountState())
    val state: StateFlow<YouTubeAccountState> = _state.asStateFlow()

    /** The account it was opened with last */
    fun useLast() = use { YouTubeAccountScopes.last(getApplication()) }

    fun use(account: StreamCloudYouTubeAccount?) = use { account }

    private fun use(which: () -> StreamCloudYouTubeAccount?) {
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
