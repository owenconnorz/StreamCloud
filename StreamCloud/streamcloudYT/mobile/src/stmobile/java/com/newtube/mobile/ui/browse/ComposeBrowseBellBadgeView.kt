package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose count badge over Browse's Notifications action. */
class ComposeBrowseBellBadgeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var count by mutableStateOf("")

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            if (count.isNotEmpty()) {
                BellBadge(count)
            }
        }
    }

    fun setText(value: CharSequence?) {
        count = value?.toString().orEmpty()
    }
}

@Composable
private fun BellBadge(count: String) {
    Text(
        text = count,
        modifier = Modifier
            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
            .background(Color(0xFFE60023), RoundedCornerShape(8.dp))
            .padding(horizontal = 4.dp),
        color = Color.White,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 10.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}
