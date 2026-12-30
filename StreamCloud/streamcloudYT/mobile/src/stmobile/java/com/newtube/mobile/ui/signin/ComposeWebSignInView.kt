package com.newtube.mobile.ui.signin

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class WebSignInStatus(
    val message: String,
    val failed: Boolean,
)

private data class WebSignInActions(
    val close: Runnable,
    val retry: Runnable,
)

/** Compose sign-in shell; Google's WebView remains an AndroidView because it owns the web session. */
class ComposeWebSignInView(context: Context) : MobileComposeView(context) {
    private val pageContainer = FrameLayout(context)
    private var status by mutableStateOf<WebSignInStatus?>(null)
    private var actions by mutableStateOf<WebSignInActions?>(null)
    private var themeRevision by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            key(themeRevision) {
                WebSignInScreen(
                    status = status,
                    onClose = { perform(actions?.close) },
                    onRetry = { perform(actions?.retry) },
                    pageContainer = pageContainer,
                )
            }
        }
    }

    fun setActions(close: Runnable, retry: Runnable) {
        actions = WebSignInActions(close, retry)
    }

    fun pageContainer(): FrameLayout = pageContainer

    fun showStatus(message: String, failed: Boolean) {
        status = WebSignInStatus(message, failed)
    }

    fun hideStatus() {
        status = null
    }

    fun refreshTheme() {
        themeRevision++
    }

    private fun perform(action: Runnable?) {
        Haptics.click(this)
        action?.run()
    }
}

@Composable
private fun WebSignInScreen(
    status: WebSignInStatus?,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    pageContainer: FrameLayout,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val regularFont = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    val mediumFont = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorResource(R.color.mobile_color_background)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(dimensionResource(R.dimen.mobile_title_bar_height)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_sheet_close),
                    contentDescription = stringResource(R.string.mobile_sheet_close),
                    tint = colorResource(R.color.mobile_color_on_surface),
                )
            }
            Text(
                text = stringResource(R.string.mobile_web_signin_title),
                modifier = Modifier.padding(end = 16.dp),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = mediumFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        }
        Text(
            text = stringResource(R.string.mobile_web_signin_privacy),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .padding(bottom = 8.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 13.sp,
        )
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { pageContainer },
                modifier = Modifier.fillMaxSize(),
            )
            status?.let { current ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colorResource(R.color.mobile_color_background))
                        .clickable(onClick = {})
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (!current.failed) {
                        CircularProgressIndicator(color = colorResource(R.color.mobile_color_primary))
                    }
                    Text(
                        text = current.message,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        color = colorResource(R.color.mobile_color_on_surface),
                        fontFamily = regularFont,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (current.failed) {
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorResource(R.color.mobile_color_primary),
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.mobile_web_signin_retry),
                                color = colorResource(R.color.mobile_color_background),
                                fontFamily = mediumFont,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Button(
                            onClick = onClose,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = colorResource(R.color.mobile_color_on_surface),
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.mobile_sheet_close),
                                fontFamily = mediumFont,
                            )
                        }
                    }
                }
            }
        }
    }
}
