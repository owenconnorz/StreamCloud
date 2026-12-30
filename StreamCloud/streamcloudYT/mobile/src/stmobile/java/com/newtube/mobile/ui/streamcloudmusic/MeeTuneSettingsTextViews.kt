package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.util.TypedValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics

/** Settings section heading with its optional explanatory hint. */
class MeeTuneSettingsHeaderView(
    context: Context,
    title: String,
) : ComposeView(context) {
    @get:JvmName("getComposeHint")
    @set:JvmName("setComposeHint")
    private var hint by mutableStateOf<String?>(null)
    private val accentColor: Int = TypedValue().let {
        context.theme.resolveAttribute(android.R.attr.colorAccent, it, true)
        it.data
    }

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            var expanded by remember { mutableStateOf(false) }
            SettingsHeader(title, hint, accentColor, expanded) {
                Haptics.click(this@MeeTuneSettingsHeaderView)
                expanded = !expanded
            }
        }
    }

    fun setHint(value: String) {
        hint = value
    }

}

@Composable
private fun SettingsHeader(
    title: String,
    hint: String?,
    accentColor: Int,
    expanded: Boolean,
    onHintClick: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val titleFont = remember(context) { FontFamily(AppFont.medium(context)) }
    val bodyFont = remember(context) { FontFamily(AppFont.regular(context)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = 26.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 14.sp,
                letterSpacing = 0.28.sp,
                fontFamily = titleFont,
            )
            if (hint != null) {
                Icon(
                    painter = painterResource(R.drawable.ic_streamcloud_music_info),
                    contentDescription = context.getString(R.string.streamcloud_music_hints),
                    tint = Color(if (expanded) accentColor else
                        androidx.core.content.ContextCompat.getColor(
                            context,
                            R.color.mobile_color_on_surface_secondary,
                        )),
                    modifier = Modifier
                        .size(26.dp)
                        .alpha(0.95f)
                        .clickable(onClick = onHintClick),
                )
            }
        }
        if (hint != null && expanded) {
            Text(
                text = hint,
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 13.sp,
                fontFamily = bodyFont,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Inline explanatory note used on the equalizer and other settings pages. */
class MeeTuneSettingsNoteView(
    context: Context,
    note: String,
) : ComposeView(context) {
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            Text(
                text = note,
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 13.sp,
                lineHeight = 14.3.sp,
                fontFamily = FontFamily(AppFont.regular(context)),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
}
