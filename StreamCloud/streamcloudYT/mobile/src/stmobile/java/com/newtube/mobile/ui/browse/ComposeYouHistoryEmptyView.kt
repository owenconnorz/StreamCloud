package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose copy shown when the You panel's History row has no videos. */
class ComposeYouHistoryEmptyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            YouHistoryEmptyMessage(context.getString(R.string.mobile_you_history_empty))
        }
    }
}

@Composable
private fun YouHistoryEmptyMessage(message: String) {
    val context = LocalContext.current
    Text(
        text = message,
        modifier = Modifier
            .alpha(0.45f)
            .padding(start = 16.dp, bottom = 8.dp, end = 16.dp),
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = FontFamily(AppFont.regular(context)),
        fontSize = 14.sp,
    )
}
