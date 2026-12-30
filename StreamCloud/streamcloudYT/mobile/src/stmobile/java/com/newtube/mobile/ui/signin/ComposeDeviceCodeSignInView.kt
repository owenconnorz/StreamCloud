package com.newtube.mobile.ui.signin

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class DeviceCodeUiState(
    val screen: String = "LOADING",
    val code: String = "",
    val signInUrl: String = "",
    val errorDetail: String = "",
)

private data class DeviceCodeActions(
    val back: Runnable,
    val copyCode: Runnable,
    val continueSignIn: Runnable,
    val openManualUrl: Runnable,
    val retry: Runnable,
)

/** Compose rendering for the existing device-code sign-in flow. The presenter stays in the Activity. */
class ComposeDeviceCodeSignInView(context: Context) : MobileComposeView(context) {
    private var state by mutableStateOf(DeviceCodeUiState())
    private var actions by mutableStateOf<DeviceCodeActions?>(null)
    private var themeRevision by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            key(themeRevision) {
                DeviceCodeSignInScreen(
                    state = state,
                    onBack = { perform(actions?.back) },
                    onCopyCode = { perform(actions?.copyCode) },
                    onContinue = { perform(actions?.continueSignIn) },
                    onOpenManualUrl = { perform(actions?.openManualUrl) },
                    onRetry = { perform(actions?.retry) },
                )
            }
        }
    }

    fun setActions(
        back: Runnable,
        copyCode: Runnable,
        continueSignIn: Runnable,
        openManualUrl: Runnable,
        retry: Runnable,
    ) {
        actions = DeviceCodeActions(back, copyCode, continueSignIn, openManualUrl, retry)
    }

    fun render(screen: String, code: String?, signInUrl: String?, errorDetail: String?) {
        state = DeviceCodeUiState(
            screen = screen,
            code = code.orEmpty(),
            signInUrl = signInUrl.orEmpty(),
            errorDetail = errorDetail.orEmpty(),
        )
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
private fun DeviceCodeSignInScreen(
    state: DeviceCodeUiState,
    onBack: () -> Unit,
    onCopyCode: () -> Unit,
    onContinue: () -> Unit,
    onOpenManualUrl: () -> Unit,
    onRetry: () -> Unit,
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
                text = stringResource(R.string.mobile_signin_title),
                modifier = Modifier.padding(end = 16.dp),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = mediumFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
            )
        }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (state.screen) {
                "READY" -> ReadySignInContent(
                    state = state,
                    regularFont = regularFont,
                    mediumFont = mediumFont,
                    onCopyCode = onCopyCode,
                    onContinue = onContinue,
                    onOpenManualUrl = onOpenManualUrl,
                )
                "WAITING" -> WaitingSignInContent(
                    state = state,
                    regularFont = regularFont,
                    mediumFont = mediumFont,
                    onCopyCode = onCopyCode,
                    onContinue = onContinue,
                )
                "SUCCESS" -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_mobile_check),
                        contentDescription = stringResource(R.string.mobile_signin_success),
                        tint = colorResource(R.color.mobile_color_primary),
                        modifier = Modifier.size(72.dp),
                    )
                    Text(
                        text = stringResource(R.string.mobile_signin_success),
                        modifier = Modifier.padding(top = 16.dp),
                        color = colorResource(R.color.mobile_color_on_surface),
                        fontFamily = mediumFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                }
                "ERROR" -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.mobile_signin_error),
                        color = colorResource(R.color.mobile_color_on_surface),
                        fontFamily = regularFont,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (state.errorDetail.isNotBlank()) {
                        Text(
                            text = state.errorDetail,
                            modifier = Modifier.padding(top = 12.dp),
                            color = colorResource(R.color.mobile_color_on_surface_secondary),
                            fontFamily = regularFont,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                        )
                    }
                    SignInButton(
                        text = stringResource(R.string.mobile_signin_retry_button),
                        fontFamily = mediumFont,
                        modifier = Modifier.padding(top = 24.dp),
                        onClick = onRetry,
                    )
                }
                else -> CircularProgressIndicator(color = colorResource(R.color.mobile_color_primary))
            }
        }
    }
}

@Composable
private fun ReadySignInContent(
    state: DeviceCodeUiState,
    regularFont: FontFamily,
    mediumFont: FontFamily,
    onCopyCode: () -> Unit,
    onContinue: () -> Unit,
    onOpenManualUrl: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 32.dp),
    ) {
        Text(
            text = stringResource(R.string.mobile_signin_lead),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 15.sp,
        )
        SignInStep(1, R.string.mobile_signin_step1_title, R.string.mobile_signin_step1_caption, 24.dp, regularFont, mediumFont)
        SignInStep(2, R.string.mobile_signin_step2_title, R.string.mobile_signin_step2_caption, 18.dp, regularFont, mediumFont)
        SignInStep(3, R.string.mobile_signin_step3_title, R.string.mobile_signin_step3_caption, 18.dp, regularFont, mediumFont)

        Text(
            text = stringResource(R.string.mobile_signin_code_label),
            modifier = Modifier.padding(top = 28.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 13.sp,
        )
        Surface(
            modifier = Modifier
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onCopyCode)
                .semantics { contentDescription = state.code },
            color = colorResource(R.color.mobile_color_placeholder),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(
                text = state.code,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = 2.sp,
            )
        }
        Text(
            text = stringResource(R.string.mobile_signin_copy_hint),
            modifier = Modifier.padding(top = 6.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 11.sp,
        )
        SignInButton(
            text = stringResource(R.string.mobile_signin_open_button),
            fontFamily = mediumFont,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp)
                .heightIn(min = 56.dp),
            onClick = onContinue,
        )
        Text(
            text = stringResource(R.string.mobile_signin_manual_hint),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            text = state.signInUrl,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onOpenManualUrl)
                .padding(8.dp),
            color = colorResource(R.color.mobile_color_link),
            fontFamily = mediumFont,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
    }
}

@Composable
private fun SignInStep(
    number: Int,
    titleResource: Int,
    captionResource: Int,
    top: androidx.compose.ui.unit.Dp,
    regularFont: FontFamily,
    mediumFont: FontFamily,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = top),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(colorResource(R.color.mobile_color_placeholder), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = mediumFont,
                fontSize = 14.sp,
            )
        }
        Column(modifier = Modifier.padding(start = 14.dp)) {
            Text(
                text = stringResource(titleResource),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = mediumFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
            Text(
                text = stringResource(captionResource),
                modifier = Modifier.padding(top = 2.dp),
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontFamily = regularFont,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun WaitingSignInContent(
    state: DeviceCodeUiState,
    regularFont: FontFamily,
    mediumFont: FontFamily,
    onCopyCode: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = colorResource(R.color.mobile_color_primary))
        Text(
            text = stringResource(R.string.mobile_signin_waiting_title),
            modifier = Modifier.padding(top = 20.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = mediumFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        )
        Text(
            text = stringResource(R.string.mobile_signin_waiting_caption),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.mobile_signin_code_label),
            modifier = Modifier.padding(top = 24.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regularFont,
            fontSize = 13.sp,
        )
        Text(
            text = state.code,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onCopyCode)
                .padding(top = 4.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            letterSpacing = 2.sp,
        )
        Button(
            onClick = onContinue,
            modifier = Modifier.padding(top = 28.dp),
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colorResource(R.color.mobile_color_placeholder),
                contentColor = colorResource(R.color.mobile_color_on_surface),
            ),
        ) {
            Text(
                text = stringResource(R.string.mobile_signin_reopen_button),
                fontFamily = mediumFont,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
private fun SignInButton(
    text: String,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colorResource(R.color.mobile_color_primary),
            contentColor = colorResource(R.color.mobile_color_background),
        ),
    ) {
        Text(text = text, fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}
