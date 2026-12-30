package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose account name in the You panel's existing title/Recap row. */
class ComposeYouAccountTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var value by mutableStateOf("")

    init {
        isClickable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            AccountTitle(
                value = value,
                onClick = { performClick() },
            )
        }
    }

    fun setText(text: CharSequence?) {
        value = text?.toString().orEmpty()
    }

    fun setText(resourceId: Int) {
        setText(context.getText(resourceId))
    }
}

/** Compose email subtitle in the You panel; visibility remains controlled by the Activity. */
class ComposeYouAccountSubtitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var value by mutableStateOf("")

    init {
        isClickable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            AccountSubtitle(
                value = value,
                onClick = { performClick() },
            )
        }
    }

    fun setText(text: CharSequence?) {
        value = text?.toString().orEmpty()
    }
}

@Composable
private fun AccountTitle(
    value: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Text(
        text = value,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = FontFamily(AppFont.bold(context)),
        fontSize = 26.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AccountSubtitle(
    value: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Text(
        text = value,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        color = colorResource(R.color.mobile_color_on_surface_secondary),
        fontFamily = FontFamily(AppFont.regular(context)),
        fontSize = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
