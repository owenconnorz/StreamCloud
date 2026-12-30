package com.newtube.mobile.ui.browse

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.BrandLabel
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose back-and-title content for Browse sections opened from the You page. */
class ComposeBrowseSubscreenHeaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var title by mutableStateOf("")
    private var subScreen by mutableStateOf(false)
    private var youtubeStyle by mutableStateOf(false)
    private var backAction: (() -> Unit)? = null

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            if (subScreen) {
                BrowseSubscreenHeader(
                    title = title,
                    youtubeStyle = youtubeStyle,
                    onBack = { backAction?.invoke() },
                )
            }
        }
    }

    fun showSubScreen(show: Boolean, value: CharSequence?) {
        subScreen = show
        title = value?.toString().orEmpty()
        visibility = if (show) VISIBLE else GONE
        contentDescription = if (show) context.getString(R.string.mobile_dialog_back) else null
    }

    fun setBackAction(action: Runnable?) {
        backAction = action?.let { callback -> { callback.run() } }
    }

    fun setYouTubeStyle(enabled: Boolean) {
        youtubeStyle = enabled
    }
}

@Composable
private fun BrowseSubscreenHeader(
    title: String,
    youtubeStyle: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context, youtubeStyle) {
        FontFamily(
            if (youtubeStyle) {
                AppFont.system("sans-serif-condensed", Typeface.BOLD)
            } else {
                AppFont.medium(context)
            },
        )
    }
    val titleSize = if (youtubeStyle) {
        21.sp
    } else {
        (15f - (title.length.coerceAtMost(BrandLabel.MAX) - 10).coerceAtLeast(0) * 0.6f).sp
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BrowseBackButton(onClick = onBack)
        if (title.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = title,
                modifier = Modifier.widthIn(max = 200.dp),
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = fontFamily,
                fontSize = titleSize,
                fontWeight = FontWeight.Normal,
                letterSpacing = if (youtubeStyle) (-0.02).em else 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BrowseBackButton(onClick: () -> Unit) {
    val description = stringResource(R.string.mobile_dialog_back)
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_mobile_back_arrow),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface),
            modifier = Modifier.size(22.dp),
        )
    }
}
