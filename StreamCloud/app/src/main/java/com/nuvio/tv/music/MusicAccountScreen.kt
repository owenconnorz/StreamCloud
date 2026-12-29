package com.nuvio.tv.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Logout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.YouTubeAccountScopes
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.streamcloud.app.R
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.youtube.YouTubeAccountState

/** The signed-in YouTube account shown in StreamCloud Music. */
@Composable
internal fun MusicAccountScreen(
    account: YouTubeAccountState,
    onClose: () -> Unit,
    onReturnToYouTube: () -> Unit,
    onSignedIn: () -> Unit = {},
    onSignOut: () -> Unit = {}
) {
    BackHandler(onBack = onClose)

    val alone = BuildConfig.STANDALONE
    val firstActionFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(account.signedIn) {
        withFrameNanos { }
        runCatching { (if (alone && !account.signedIn) closeFocus else firstActionFocus).requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .musicPage()
            .padding(horizontal = 40.dp, vertical = 20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AccountCloseButton(
                focus = closeFocus,
                onClick = onClose,
                onDown = { runCatching { firstActionFocus.requestFocus() } }
            )
            Column {
                Text(
                    text = stringResource(R.string.music_account_title),
                    color = MusicPalette.text,
                    fontFamily = MusicDisplay,
                    fontSize = 34.sp,
                    lineHeight = 37.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (account.signedIn) {
                        account.accountName ?: stringResource(R.string.music_account_fallback)
                    } else {
                        stringResource(R.string.music_account_not_signed_in)
                    },
                    color = MusicPalette.textMuted,
                    fontSize = 13.sp
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        when {
            alone && account.signedIn -> AccountAction(
                icon = Icons.Default.Logout,
                label = stringResource(R.string.music_account_sign_out),
                firstFocus = firstActionFocus,
                onClick = onSignOut
            )
            alone -> SignInCode(onSignedIn)
            else -> {
                Text(
                    text = stringResource(
                        if (account.signedIn) R.string.streamcloud_music_account_in_youtube else R.string.streamcloud_music_sign_in_in_youtube
                    ),
                    color = MusicPalette.textSecondary,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(14.dp))
                AccountAction(
                    icon = Icons.Default.AccountCircle,
                    label = stringResource(R.string.streamcloud_music_return_to_streamcloud),
                    firstFocus = firstActionFocus,
                    onClick = onReturnToYouTube
                )
            }
        }
    }
}

/** YouTube's TV sign-in: a code to enter at youtube.com/activate; the engine keeps the account once it is approved. */
@Composable
private fun SignInCode(onSignedIn: () -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf<String?>(null) }
    // (a code runs out after some minutes, or no network: a new one is asked for a moment later; the engine's message is not for the screen)
    var attempt by remember { mutableStateOf(0) }
    DisposableEffect(attempt) {
        YouTubeAccountScopes.engine(context, AccountScope.MUSIC)
        val again = Runnable { attempt++ }
        val asking = YouTubeSignInService.instance().signInObserve()
            .subscribe({ code = it }, { code = null; handler.postDelayed(again, 5000) }, onSignedIn)
        onDispose {
            handler.removeCallbacks(again)
            asking.dispose()
        }
    }
    val qr = remember { runCatching { QrCodeGenerator.generate(ACTIVATE, 340, 2) }.getOrNull() }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        qr?.let {
            Image(
                it.asImageBitmap(), contentDescription = stringResource(R.string.music_account_qr),
                Modifier.size(170.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp)
            )
        }
        Column {
            Text(stringResource(R.string.music_account_scan_or_go, "youtube.com/activate"), color = MusicPalette.textSecondary, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                code ?: "...",
                color = MusicPalette.text,
                fontFamily = MusicDisplay,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.music_account_waiting_approval), color = MusicPalette.textMuted, fontSize = 13.sp)
        }
    }
}

private const val ACTIVATE = "https://www.youtube.com/activate"
private val handler = android.os.Handler(android.os.Looper.getMainLooper())

/**
 * One focus target for a menu action. Up/Down are handled explicitly so the panel works on
 * Fire TV even though it lives inside a scroll container.
 */
@Composable
private fun AccountAction(
    icon: ImageVector,
    label: String,
    detail: String? = null,
    selected: Boolean = false,
    firstFocus: FocusRequester? = null,
    onClick: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) MusicPalette.surfaceRaised else Color.Transparent)
            .border(
                2.dp,
                when {
                    focused -> MusicPalette.text
                    selected -> MusicPalette.accent
                    else -> Color.Transparent
                },
                RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> {
                        onClick()
                        true
                    }
                    Key.DirectionUp -> {
                        focusManager.moveFocus(FocusDirection.Up)
                        true
                    }
                    Key.DirectionDown -> {
                        focusManager.moveFocus(FocusDirection.Down)
                        true
                    }
                    else -> false
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected && !focused) MusicPalette.accent else MusicPalette.textSecondary,
            modifier = Modifier.size(24.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = MusicPalette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            detail?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    color = MusicPalette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Text(
                text = stringResource(R.string.music_account_current),
                color = MusicPalette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AccountCloseButton(focus: FocusRequester, onClick: () -> Unit, onDown: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .focusRequester(focus)
            .size(42.dp)
            .clip(CircleShape)
            .background(if (focused) MusicPalette.ink else MusicPalette.ink.copy(alpha = 0.2f))
            .border(
                2.dp,
                if (focused) MusicPalette.ink else Color.Transparent,
                CircleShape
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> {
                        onDown()
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        onClick()
                        true
                    }
                    else -> false
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.KeyboardArrowDown,
            contentDescription = stringResource(R.string.music_account_close),
            tint = if (focused) MusicPalette.background else MusicPalette.ink,
            modifier = Modifier.size(26.dp)
        )
    }
}
