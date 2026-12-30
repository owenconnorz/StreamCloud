package com.newtube.mobile.ui.notifications

import android.content.Context
import android.util.AttributeSet
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class NotificationsToolbarState(
    val titleResource: Int = R.string.mobile_notifications_title,
    val showHistory: Boolean = true,
    val showAccount: Boolean = true,
    val showClear: Boolean = false,
)

/** Compose toolbar for the notifications inbox and its local upload-history page. */
class ComposeNotificationsToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private var state by mutableStateOf(NotificationsToolbarState())
    private var onBack: Runnable? = null
    private var onAccount: Runnable? = null
    private var onClear: Runnable? = null
    private val accountImage = ImageView(context).apply {
        val inset = (10 * resources.displayMetrics.density).toInt()
        setPadding(inset, inset, inset, inset)
        contentDescription = context.getString(R.string.mobile_web_signin_choose)
        importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            NotificationsToolbar(
                state = state,
                accountImage = accountImage,
                onBack = { perform(onBack) },
                onAccount = { perform(onAccount) },
                onClear = { perform(onClear) },
            )
        }
    }

    fun setActions(back: Runnable, account: Runnable, clear: Runnable) {
        onBack = back
        onAccount = account
        onClear = clear
    }

    fun setTitleResource(resourceId: Int) {
        state = state.copy(titleResource = resourceId)
    }

    fun setHistoryVisible(visible: Boolean) {
        state = state.copy(showHistory = visible)
    }

    fun setAccountVisible(visible: Boolean) {
        state = state.copy(showAccount = visible)
    }

    fun setClearVisible(visible: Boolean) {
        state = state.copy(showClear = visible)
    }

    fun accountImage(): ImageView = accountImage

    private fun perform(action: Runnable?) {
        Haptics.click(this)
        action?.run()
    }
}

@Composable
private fun NotificationsToolbar(
    state: NotificationsToolbarState,
    accountImage: ImageView,
    onBack: () -> Unit,
    onAccount: () -> Unit,
    onClear: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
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
            text = stringResource(state.titleResource),
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.showHistory) {
            Row(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colorResource(R.color.mobile_color_pill))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_nav_subscriptions_outline),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.mobile_notifications_new_videos),
                    modifier = Modifier.padding(start = 6.dp),
                    color = colorResource(R.color.mobile_color_on_surface),
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                )
            }
        }
        if (state.showClear) {
            IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_menu_delete),
                    contentDescription = stringResource(R.string.mobile_notifications_history_clear),
                    tint = colorResource(R.color.mobile_color_on_surface),
                )
            }
        }
        if (state.showAccount) {
            AndroidView(
                factory = { accountImage },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onAccount)
                    .semantics {
                        contentDescription = context.getString(R.string.mobile_web_signin_choose)
                        role = Role.Button
                    },
            )
        }
    }
}
