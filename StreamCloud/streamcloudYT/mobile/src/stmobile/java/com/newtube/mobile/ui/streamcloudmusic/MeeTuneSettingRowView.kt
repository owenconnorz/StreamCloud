package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.GlassSwitch
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.settings.Tiles

/** Compose settings row; the existing glass switch remains the native switch control. */
class MeeTuneSettingRowView @JvmOverloads constructor(
    context: Context,
    icon: Int,
    title: String,
    summary: String?,
    checked: Boolean?,
    chevron: Boolean,
    onClick: View.OnClickListener,
    hint: String? = null,
) : ComposeView(context) {
    private val pictureIcon = ImageView(context).apply {
        id = R.id.settings_row_icon
        contentDescription = null
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = ViewGroup.MarginLayoutParams(dp(40), dp(40))
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }
    private var pictureVisible by mutableStateOf(false)
    private var pictureWidthPx by mutableStateOf(dp(40))
    private var pictureHeightPx by mutableStateOf(dp(40))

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
                hint = hint,
                pictureIcon = pictureIcon,
                pictureVisible = pictureVisible,
                pictureWidthPx = pictureWidthPx,
                pictureHeightPx = pictureHeightPx,
                anchor = this@MeeTuneSettingRowView,
                onClick = {
                    Haptics.click(this@MeeTuneSettingRowView)
                    if (checked != null) isChecked = !isChecked
                    onClick.onClick(this@MeeTuneSettingRowView)
                    (getTag(R.id.settings_row_icon) as? Runnable)?.run()
                },
            )
        }
    }

    fun showPicture(picture: Int, on: Boolean) {
        Tiles.preview(pictureIcon, picture, on)
        pictureWidthPx = pictureIcon.layoutParams.width
        pictureHeightPx = pictureIcon.layoutParams.height
        pictureVisible = true
    }

    fun flipPicture(on: Boolean) {
        Tiles.flip(pictureIcon, on)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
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
    hint: String?,
    pictureIcon: ImageView,
    pictureVisible: Boolean,
    pictureWidthPx: Int,
    pictureHeightPx: Int,
    anchor: View,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val hintText = hint.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pictureVisible) {
            AndroidView(
                factory = { pictureIcon },
                modifier = Modifier
                    .padding(end = 16.dp)
                    .width(with(density) { pictureWidthPx.toDp() })
                    .height(with(density) { pictureHeightPx.toDp() }),
            )
        } else if (icon != 0) {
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
        val titleAndHint: @Composable () -> Unit = {
            if (hint.isNullOrEmpty()) {
                Text(
                    text = title,
                    color = colorResource(R.color.mobile_color_on_surface),
                    fontSize = 16.sp,
                    fontFamily = fontFamily,
                )
            } else {
                var hintOpen by remember { mutableStateOf(false) }
                var pulseKey by remember { mutableIntStateOf(0) }
                val glow = remember { Animatable(0f) }
                val accent = colorResource(R.color.streamcloud_accent)
                LaunchedEffect(pulseKey) {
                    if (pulseKey > 0) {
                        glow.snapTo(0f)
                        glow.animateTo(1f, tween(180))
                        glow.animateTo(0f, tween(440))
                    }
                }
                val rotation by animateFloatAsState(
                    targetValue = if (hintOpen) 360f else 0f,
                    animationSpec = tween(480),
                    label = "settings_hint_rotation",
                )
                val scale by animateFloatAsState(
                    targetValue = if (hintOpen) 1.15f else 1f,
                    animationSpec = tween(480),
                    label = "settings_hint_scale",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f),
                        color = colorResource(R.color.mobile_color_on_surface),
                        fontSize = 16.sp,
                        fontFamily = fontFamily,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_streamcloud_music_info),
                        contentDescription = stringResource(R.string.streamcloud_music_hints),
                        tint = colorResource(
                            if (hintOpen) R.color.streamcloud_accent
                            else R.color.mobile_color_on_surface_secondary,
                        ),
                        modifier = Modifier
                            .size(26.dp)
                            .drawBehind {
                                if (glow.value > 0f) {
                                    val radius = size.maxDimension * 0.72f
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(accent.copy(alpha = glow.value * 0.35f), Color.Transparent),
                                            center = center,
                                            radius = radius,
                                        ),
                                        radius = radius,
                                    )
                                }
                            }
                            .clickable {
                                Haptics.click(anchor)
                                hintOpen = !hintOpen
                                pulseKey++
                            }
                            .graphicsLayer {
                                rotationZ = rotation
                                scaleX = scale
                                scaleY = scale
                            }
                            .padding(5.dp),
                    )
                }
                AnimatedVisibility(
                    visible = hintOpen,
                    enter = fadeIn(tween(300, delayMillis = 90)) +
                        slideInVertically(tween(300, delayMillis = 90)) { -with(density) { 10.dp.roundToPx() } } +
                        expandVertically(tween(300)),
                    exit = fadeOut(tween(140)) +
                        slideOutVertically(tween(140)) { -with(density) { 6.dp.roundToPx() } } +
                        shrinkVertically(tween(300)),
                ) {
                    Text(
                        text = hintText,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = colorResource(R.color.mobile_color_on_surface_secondary),
                        fontSize = 14.sp,
                        fontFamily = fontFamily,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            titleAndHint()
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
