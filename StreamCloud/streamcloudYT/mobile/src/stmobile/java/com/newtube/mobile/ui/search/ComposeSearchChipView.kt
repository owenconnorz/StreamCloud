package com.newtube.mobile.ui.search

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.AppFont

/** Compose text for the existing glass-backed search filter pills. */
class ComposeSearchChipView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var label by mutableStateOf("")
    private var ink by mutableIntStateOf(android.graphics.Color.WHITE)
    @get:JvmName("getComposeSelectedState")
    @set:JvmName("setComposeSelectedState")
    private var selected by mutableStateOf(false)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SearchChipText(label, selected, ink) { performClick() } }
    }

    fun setText(value: CharSequence?) {
        label = value?.toString().orEmpty()
        contentDescription = label
    }

    fun setText(resourceId: Int) {
        setText(context.getText(resourceId))
    }

    fun getText(): CharSequence = label

    fun setTextColor(color: Int) {
        ink = color
    }

    fun setSelectedState(value: Boolean) {
        isSelected = value
        selected = value
    }
}

@Composable
private fun SearchChipText(label: String, selected: Boolean, ink: Int, activate: () -> Boolean) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Text(
        text = label,
        modifier = Modifier
            .heightIn(min = 34.dp)
            .padding(horizontal = 14.dp)
            .semantics {
                contentDescription = label
                role = Role.Button
                this.selected = selected
                onClick {
                    activate()
                    true
                }
            },
        color = Color(ink),
        fontFamily = fontFamily,
        fontSize = 14.sp,
        maxLines = 1,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis,
    )
}
