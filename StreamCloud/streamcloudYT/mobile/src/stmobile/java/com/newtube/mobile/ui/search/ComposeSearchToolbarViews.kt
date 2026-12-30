package com.newtube.mobile.ui.search

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose icon button hosted inside the existing frosted back/filter circles. */
class ComposeSearchBackButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private var action: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SearchToolbarIconButton(
                icon = R.drawable.ic_mobile_back_arrow,
                description = stringResource(R.string.mobile_back),
                onClick = {
                    Haptics.click(this)
                    action?.run()
                },
            )
        }
    }

    fun setOnClickAction(callback: Runnable) {
        action = callback
    }
}

class ComposeSearchFilterButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private var action: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SearchToolbarIconButton(
                icon = R.drawable.ic_mobile_tune,
                description = stringResource(R.string.mobile_search_filters),
                onClick = {
                    Haptics.click(this)
                    action?.run()
                },
            )
        }
    }

    fun setOnClickAction(callback: Runnable) {
        action = callback
    }
}

/** The search pill's native edit field is hosted by Compose to retain IME and glow behavior. */
class ComposeSearchFieldView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private val input = LayoutInflater.from(context)
        .inflate(R.layout.view_mobile_search_input, null, false) as GlowEditText
    private var showClear by mutableStateOf(false)
    private var showHum by mutableStateOf(true)
    private var clearAction: Runnable? = null
    private var humAction: Runnable? = null
    private var micAction: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AndroidView(
                    factory = { input },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                if (showClear) {
                    SearchFieldIconButton(
                        icon = R.drawable.ic_sheet_close,
                        description = stringResource(R.string.mobile_search_clear),
                        onClick = {
                            Haptics.click(this@ComposeSearchFieldView)
                            clearAction?.run()
                        },
                    )
                }
                if (showHum) {
                    SearchFieldIconButton(
                        icon = R.drawable.ic_mobile_hum,
                        description = stringResource(R.string.mobile_search_hum),
                        onClick = {
                            Haptics.click(this@ComposeSearchFieldView)
                            humAction?.run()
                        },
                    )
                }
                SearchFieldIconButton(
                    icon = R.drawable.ic_mobile_mic,
                    description = stringResource(R.string.mobile_search_voice),
                    onClick = {
                        Haptics.click(this@ComposeSearchFieldView)
                        micAction?.run()
                    },
                    endButton = true,
                )
            }
        }
    }

    fun searchInput(): GlowEditText = input

    fun setClearVisible(visible: Boolean) {
        showClear = visible
    }

    fun setHumVisible(visible: Boolean) {
        showHum = visible
    }

    fun setActions(clear: Runnable, hum: Runnable, mic: Runnable) {
        clearAction = clear
        humAction = hum
        micAction = mic
    }
}

@Composable
private fun SearchToolbarIconButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = colorResource(R.color.mobile_color_on_surface),
        )
    }
}

@Composable
private fun SearchFieldIconButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    endButton: Boolean = false,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            modifier = Modifier.size(if (endButton) 22.dp else 20.dp),
            tint = colorResource(R.color.mobile_color_on_surface),
        )
    }
}
