package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose text and icon content for Browse's floating navigation guidance hints. */
class ComposeBrowseHintContentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var title by mutableStateOf("")
    private var secondaryTitle by mutableStateOf("")
    private var iconResourceState by mutableIntStateOf(0)
    private var titleColor by mutableStateOf<Color?>(null)
    private var iconTint by mutableStateOf<Color?>(null)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            BrowseHintContent(
                title = title,
                secondaryTitle = secondaryTitle,
                iconResource = iconResourceState,
                titleColor = titleColor,
                iconTint = iconTint,
            )
        }
    }

    fun setTitle(value: CharSequence?) {
        title = value?.toString().orEmpty()
    }

    fun setSecondaryTitle(value: CharSequence?) {
        secondaryTitle = value?.toString().orEmpty()
    }

    fun setIconResource(resource: Int) {
        iconResourceState = resource
    }

    fun setTitleColor(color: Int?) {
        titleColor = color?.let { Color(it) }
    }

    fun setIconTint(color: Int?) {
        iconTint = color?.let { Color(it) }
    }
}

@Composable
private fun BrowseHintContent(
    title: String,
    secondaryTitle: String,
    iconResource: Int,
    titleColor: Color?,
    iconTint: Color?,
) {
    Row(
        modifier = Modifier.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconResource != 0) {
            Icon(
                painter = painterResource(iconResource),
                contentDescription = null,
                tint = iconTint ?: Color.Unspecified,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title,
            color = titleColor ?: colorResource(R.color.mobile_color_on_surface),
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (secondaryTitle.isNotEmpty()) {
            Spacer(Modifier.width(20.dp))
            Text(
                text = secondaryTitle,
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
