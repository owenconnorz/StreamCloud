package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.GlassSwitch
import com.newtube.mobile.ui.common.Haptics

/** Compose settings row; the existing glass switch remains the native switch control. */
class MeeTuneSettingRowView(
    context: Context,
    icon: Int,
    title: String,
    summary: String?,
    checked: Boolean?,
    chevron: Boolean,
    onClick: View.OnClickListener,
) : ComposeView(context) {
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            var isChecked by remember { mutableStateOf(checked == true) }
            val fontFamily = remember(context) { FontFamily(AppFont.regular(context)) }
            SettingRow(
                icon = icon,
                title = title,
                summary = summary,
                fontFamily = fontFamily,
                checked = checked != null,
                isChecked = isChecked,
                chevron = chevron,
                onClick = {
                    Haptics.click(this@MeeTuneSettingRowView)
                    if (checked != null) isChecked = !isChecked
                    onClick.onClick(this@MeeTuneSettingRowView)
                },
            )
        }
    }
}

@Composable
private fun SettingRow(
    icon: Int,
    title: String,
    summary: String?,
    fontFamily: FontFamily,
    checked: Boolean,
    isChecked: Boolean,
    chevron: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != 0) {
            Box(
                modifier = Modifier.padding(end = 16.dp).size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = colorResource(R.color.mobile_color_on_surface),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 16.sp,
                fontFamily = fontFamily,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    color = colorResource(R.color.mobile_color_on_surface_secondary),
                    fontSize = 14.sp,
                    fontFamily = fontFamily,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (checked) {
            Spacer(Modifier.width(16.dp))
            AndroidView(
                factory = {
                    GlassSwitch(it).apply {
                        isClickable = false
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                },
                update = { it.isChecked = isChecked },
            )
        }
        if (chevron) {
            Spacer(Modifier.width(12.dp))
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = colorResource(R.color.mobile_color_on_surface),
                modifier = Modifier.size(20.dp).alpha(0.7f),
            )
        }
    }
}
