package com.newtube.mobile.ui.adddevice

import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class AddDeviceState(val code: String? = null)

/** Compose rendering for the companion-device pairing page. */
class ComposeAddDeviceView(context: Context) : MobileComposeView(context) {
    private var state by mutableStateOf(AddDeviceState())
    private var onDone: Runnable? = null
    private var themeRevision by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            key(themeRevision) {
                AddDeviceScreen(
                    state = state,
                    onBack = { performDone() },
                    onDone = { performDone() },
                )
            }
        }
    }

    fun setOnDone(action: Runnable) {
        onDone = action
    }

    fun showCode(code: String) {
        state = AddDeviceState(code)
    }

    fun refreshTheme() {
        themeRevision++
    }

    private fun performDone() {
        Haptics.click(this)
        onDone?.run()
    }
}

@Composable
private fun AddDeviceScreen(
    state: AddDeviceState,
    onBack: () -> Unit,
    onDone: () -> Unit,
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
            IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_mobile_back_arrow),
                    contentDescription = stringResource(R.string.mobile_back),
                    tint = colorResource(R.color.mobile_color_on_surface),
                )
            }
            Text(
                text = stringResource(R.string.mobile_add_device_title),
                modifier = Modifier.padding(end = 16.dp),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = mediumFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val code = state.code
            if (code == null) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(top = 40.dp),
                    color = colorResource(R.color.mobile_color_primary),
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top,
                ) {
                    Text(
                        text = stringResource(R.string.add_device_view_description),
                        color = colorResource(R.color.mobile_color_on_surface_secondary),
                        fontFamily = regularFont,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                    Surface(
                        modifier = Modifier.padding(top = 24.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = colorResource(R.color.mobile_color_placeholder),
                    ) {
                        Text(
                            text = code,
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
                            color = colorResource(R.color.mobile_color_on_surface),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 34.sp,
                            letterSpacing = 5.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Button(
                        onClick = onDone,
                        modifier = Modifier.padding(top = 32.dp),
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorResource(R.color.mobile_color_primary),
                            contentColor = colorResource(R.color.mobile_color_background),
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.mobile_add_device_done),
                            fontFamily = mediumFont,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
