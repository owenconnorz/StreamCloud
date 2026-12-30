package com.newtube.mobile.ui.search

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose label/value row used by the search filters sheet. */
class ComposeSearchFilterRowView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var label by mutableStateOf("")
    private var value by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            SearchFilterRow(label, value) { performClick() }
        }
    }

    fun setLabel(resourceId: Int) {
        label = context.getText(resourceId).toString()
    }

    fun setValue(resourceId: Int) {
        value = context.getText(resourceId).toString()
    }
}

@Composable
private fun SearchFilterRow(label: String, value: String, activate: () -> Unit) {
    val context = LocalContext.current
    val regular = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    val bold = androidx.compose.runtime.remember(context) { FontFamily(AppFont.bold(context)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = activate)
            .semantics {
                contentDescription = "$label: $value"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(96.dp),
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = regular,
            fontSize = 15.sp,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = bold,
            fontSize = 16.sp,
            fontWeight = FontWeight.Normal,
        )
        Spacer(Modifier.width(8.dp))
        Image(
            painter = painterResource(R.drawable.ic_watch_expand),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                colorResource(R.color.mobile_color_on_surface_secondary),
            ),
        )
    }
}
