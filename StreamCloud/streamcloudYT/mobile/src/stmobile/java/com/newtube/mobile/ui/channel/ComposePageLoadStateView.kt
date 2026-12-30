package com.newtube.mobile.ui.channel

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class PageLoadUiState(
    val message: String = "",
    val showAction: Boolean = true,
    val showIcon: Boolean = true,
    val iconSize: Dp = 96.dp,
)

/** Compose empty/error state shared by Search and channel feeds. */
class ComposePageLoadStateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private var state by mutableStateOf(PageLoadUiState())
    private var onRetry: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            PageLoadStateContent(
                state = state,
                onRetry = {
                    Haptics.click(this)
                    onRetry?.run()
                },
            )
        }
    }

    fun setOnRetry(action: Runnable) {
        onRetry = action
    }

    fun show(message: CharSequence?, showAction: Boolean) {
        show(message, showAction, true)
    }

    fun show(message: CharSequence?, showAction: Boolean, showIcon: Boolean) {
        state = state.copy(
            message = message?.toString().orEmpty(),
            showAction = showAction,
            showIcon = showIcon,
        )
        visibility = VISIBLE
    }

    fun setMessage(message: CharSequence?) {
        state = state.copy(message = message?.toString().orEmpty())
    }

    fun setIconSizeDp(size: Float) {
        state = state.copy(iconSize = size.dp)
    }

    fun hide() {
        visibility = GONE
    }

    fun isShowing(): Boolean = visibility == VISIBLE
}

@Composable
private fun PageLoadStateContent(
    state: PageLoadUiState,
    onRetry: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (state.showIcon) {
            Image(
                painter = painterResource(R.drawable.ic_mobile_empty),
                contentDescription = null,
                modifier = Modifier
                    .size(state.iconSize)
                    .padding(bottom = 16.dp),
            )
        }
        Text(
            text = state.message,
            modifier = Modifier.semantics { contentDescription = state.message },
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
        if (state.showAction) {
            Button(
                onClick = onRetry,
                modifier = Modifier.padding(top = 16.dp),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorResource(R.color.mobile_color_primary),
                    contentColor = colorResource(R.color.mobile_color_background),
                ),
            ) {
                Text(
                    text = stringResource(R.string.mobile_signin_retry_button),
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
