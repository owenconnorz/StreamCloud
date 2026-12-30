package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

open class MeeTunePlayerTimeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    private val alignEnd: Boolean = false,
) : ComposeView(context, attrs) {
    private var text by mutableStateOf("")
    private var onTimeClick by mutableStateOf<(() -> Unit)?>(null)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            PlayerTimeText(
                text = text,
                alignEnd = alignEnd,
                onClick = onTimeClick,
            )
        }
    }

    fun setText(value: CharSequence?) {
        text = value?.toString().orEmpty()
    }

    fun setText(resourceId: Int) {
        text = if (resourceId == 0) "" else resources.getText(resourceId).toString()
    }

    fun setOnTimeClickListener(action: Runnable?) {
        onTimeClick = action?.let { callback -> { callback.run() } }
    }
}

class MeeTunePlayerRemainingTimeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerTimeView(context, attrs, true)

@Composable
private fun PlayerTimeText(
    text: String,
    alignEnd: Boolean,
    onClick: (() -> Unit)?,
) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() },
        style = TextStyle(
            color = Color(0xB3FFFFFF),
            fontSize = 13.sp,
            fontFeatureSettings = "tnum",
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        ),
        maxLines = 1,
    )
}
