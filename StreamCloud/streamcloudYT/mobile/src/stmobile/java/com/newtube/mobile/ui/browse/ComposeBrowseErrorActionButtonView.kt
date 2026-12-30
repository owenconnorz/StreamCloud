package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose pill action for retry and sign-in actions in Browse's empty/error state. */
class ComposeBrowseErrorActionButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var label by mutableStateOf("")

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            ErrorActionButton(
                label = label,
                onClick = { performClick() },
            )
        }
    }

    fun setText(value: CharSequence?) {
        label = value?.toString().orEmpty()
    }

    fun setText(resourceId: Int) {
        setText(context.getText(resourceId))
    }
}

@Composable
private fun ErrorActionButton(
    label: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .background(
                    colorResource(R.color.mobile_color_inverse_surface),
                    RoundedCornerShape(22.dp),
                )
                .padding(horizontal = 20.dp, vertical = 8.dp),
            color = colorResource(R.color.mobile_color_on_inverse_surface),
            fontFamily = FontFamily(AppFont.medium(context)),
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}
