package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics

/** Compose radio-style option row for the Dynamic equalizer mode. */
class MeeTuneEqChoiceRowView(
    context: Context,
    label: String,
    selected: Boolean,
    onClick: Runnable,
) : ComposeView(context) {
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            EqChoiceRow(label, selected) {
                if (!selected) {
                    Haptics.click(this@MeeTuneEqChoiceRowView)
                    onClick.run()
                }
            }
        }
    }
}

@Composable
private fun EqChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = colorResource(R.color.mobile_color_on_surface),
            fontSize = 16.sp,
            fontFamily = FontFamily(AppFont.regular(context)),
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_mobile_check),
                contentDescription = null,
                tint = colorResource(R.color.mobile_color_on_surface),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
