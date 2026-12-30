package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose layout and copy for the You page's update action row. */
class ComposeYouUpdateRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var title by mutableStateOf("")
    private var subtitle by mutableStateOf("")

    init {
        isClickable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            YouUpdateRow(
                title = title,
                subtitle = subtitle,
                onClick = { performClick() },
            )
        }
    }

    fun bind(titleValue: CharSequence?, subtitleValue: CharSequence?) {
        title = titleValue?.toString().orEmpty()
        subtitle = subtitleValue?.toString().orEmpty()
    }
}

@Composable
private fun YouUpdateRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val font = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_mobile_update),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface),
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colorResource(R.color.mobile_color_on_surface),
                fontFamily = font,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontFamily = font,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
