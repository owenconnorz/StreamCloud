package com.newtube.mobile.ui.settings

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.GlassSwitch
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class SettingsRowUiState(
    val icon: Int = 0,
    val title: String = "",
    val summary: String? = null,
    val isSwitch: Boolean = false,
    val checked: Boolean = false,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val hint: Boolean = false,
    val hintOpen: Boolean = false,
    val chevron: Boolean = false,
)

/** Compose replacement for the standard Settings row; custom setting controls remain in their own views. */
class ComposeSettingsRowView(context: Context) : MobileComposeView(context) {
    private var state by mutableStateOf(SettingsRowUiState())
    private var onClick: Runnable? = null
    private var onLongClick: Runnable? = null
    private var onHintClick: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SettingsRowContent(
                state = state,
                onClick = {
                    Haptics.click(this)
                    onClick?.run()
                },
                onLongClick = {
                    Haptics.longPress(this)
                    onLongClick?.run()
                },
                onHintClick = {
                    Haptics.click(this)
                    onHintClick?.run()
                },
            )
        }
    }

    fun bind(
        icon: Int,
        title: CharSequence?,
        summary: CharSequence?,
        isSwitch: Boolean,
        checked: Boolean,
        enabled: Boolean,
        destructive: Boolean,
        hint: Boolean,
        hintOpen: Boolean,
        chevron: Boolean,
        click: Runnable,
        longClick: Runnable?,
        hintClick: Runnable?,
    ) {
        state = SettingsRowUiState(
            icon = icon,
            title = title?.toString().orEmpty(),
            summary = summary?.toString(),
            isSwitch = isSwitch,
            checked = checked,
            enabled = enabled,
            destructive = destructive,
            hint = hint,
            hintOpen = hintOpen,
            chevron = chevron,
        )
        onClick = click
        onLongClick = longClick
        onHintClick = hintClick
    }

    fun setHintOpen(open: Boolean) {
        state = state.copy(hintOpen = open)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsRowContent(
    state: SettingsRowUiState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onHintClick: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val regularFont = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    val mediumFont = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    val summary = state.summary.orEmpty()
    val showHint = state.hint && summary.isNotBlank()
    val showSummary = summary.isNotBlank() && (!showHint || state.hintOpen)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = dimensionResource(R.dimen.mobile_settings_row_min_height))
            .alpha(if (state.enabled) 1f else 0.38f)
            .semantics {
                contentDescription = listOf(state.title, summary)
                    .filter(String::isNotBlank)
                    .joinToString(", ")
                if (state.isSwitch) {
                    role = Role.Switch
                    toggleableState = if (state.checked) ToggleableState.On else ToggleableState.Off
                    stateDescription = context.getString(
                        if (state.checked) android.R.string.yes else android.R.string.no,
                    )
                } else if (state.enabled) {
                    role = Role.Button
                }
            }
            .combinedClickable(
                enabled = state.enabled,
                onClick = onClick,
                onLongClick = if (state.enabled) onLongClick else null,
                role = if (state.isSwitch) Role.Switch else if (state.enabled) Role.Button else null,
            )
            .padding(
                horizontal = dimensionResource(R.dimen.mobile_settings_row_inset),
                vertical = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.icon != 0) {
            Image(
                painter = painterResource(state.icon),
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 16.dp)
                    .size(40.dp)
                    .padding(8.dp),
                colorFilter = if (state.icon == R.drawable.ic_settings_coffee) null
                else androidx.compose.ui.graphics.ColorFilter.tint(colorResource(R.color.mobile_color_on_surface)),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = dimensionResource(R.dimen.mobile_settings_row_padding_vertical)),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.title,
                    modifier = Modifier.weight(1f),
                    color = colorResource(
                        if (state.destructive) R.color.mobile_color_primary else R.color.mobile_color_on_surface,
                    ),
                    fontFamily = regularFont,
                    fontSize = 16.sp,
                )
                if (showHint) {
                    IconButton(
                        onClick = onHintClick,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings_info),
                            contentDescription = stringResource(R.string.settings_what_this_does),
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer {
                                    rotationZ = if (state.hintOpen) 360f else 0f
                                    scaleX = if (state.hintOpen) 1.15f else 1f
                                    scaleY = if (state.hintOpen) 1.15f else 1f
                                },
                            tint = colorResource(
                                if (state.hintOpen) R.color.mobile_color_primary
                                else R.color.mobile_color_on_surface_secondary,
                            ),
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = showSummary,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Text(
                    text = summary,
                    modifier = Modifier.padding(top = 2.dp),
                    color = colorResource(R.color.mobile_color_on_surface_secondary),
                    fontFamily = regularFont,
                    fontSize = 14.sp,
                )
            }
        }

        if (state.isSwitch) {
            AndroidView(
                factory = { viewContext ->
                    GlassSwitch(viewContext).apply {
                        isClickable = false
                        isFocusable = false
                        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                },
                update = { switch ->
                    if (switch.isChecked != state.checked) switch.isChecked = state.checked
                    switch.isEnabled = state.enabled
                },
                modifier = Modifier.padding(start = 12.dp),
            )
        } else if (state.chevron) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(20.dp),
                tint = colorResource(R.color.mobile_color_on_surface).copy(alpha = 0.7f),
            )
        }
    }
}

/** Compose note block used by Settings pages. */
class ComposeSettingsNoteView(context: Context) : MobileComposeView(context) {
    private var text by mutableStateOf("")
    private var expandedState by mutableStateOf(false)
    private var onToggle: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SettingsNoteContent(
                text = text,
                expanded = expandedState,
                onToggle = {
                    Haptics.click(this)
                    onToggle?.run()
                },
            )
        }
    }

    fun bind(value: CharSequence?, isExpanded: Boolean, toggle: Runnable) {
        text = value?.toString().orEmpty()
        expandedState = isExpanded
        onToggle = toggle
    }

    fun setExpanded(value: Boolean) {
        expandedState = value
    }
}

@Composable
private fun SettingsNoteContent(
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val regularFont = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = dimensionResource(R.dimen.mobile_settings_row_inset),
                top = 8.dp,
                end = dimensionResource(R.dimen.mobile_settings_row_inset),
                bottom = 12.dp,
            ),
    ) {
        IconButton(onClick = onToggle, modifier = Modifier.size(26.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_settings_info),
                contentDescription = stringResource(R.string.settings_what_this_does),
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        rotationZ = if (expanded) 360f else 0f
                        scaleX = if (expanded) 1.15f else 1f
                        scaleY = if (expanded) 1.15f else 1f
                    },
                tint = colorResource(
                    if (expanded) R.color.mobile_color_primary else R.color.mobile_color_on_surface_secondary,
                ),
            )
        }
        AnimatedVisibility(
            visible = expanded && text.isNotBlank(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(top = 2.dp),
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontFamily = regularFont,
                fontSize = 13.sp,
                lineHeight = 14.3.sp,
            )
        }
    }
}
