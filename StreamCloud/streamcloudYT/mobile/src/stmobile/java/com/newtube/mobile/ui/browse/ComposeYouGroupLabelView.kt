package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose section heading for the dynamic groups on the You page. */
class ComposeYouGroupLabelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var value by mutableStateOf("")

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { YouGroupLabel(value) }
    }

    fun setText(text: CharSequence?) {
        value = text?.toString().orEmpty()
    }
}

@Composable
private fun YouGroupLabel(text: String) {
    val context = LocalContext.current
    Text(
        text = text,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 10.dp),
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = FontFamily(AppFont.bold(context)),
        fontSize = 24.sp,
    )
}
