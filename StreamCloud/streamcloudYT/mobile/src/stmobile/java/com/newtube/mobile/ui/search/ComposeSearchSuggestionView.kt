package com.newtube.mobile.ui.search

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose search-history/suggestion row; the right action inserts without submitting. */
class ComposeSearchSuggestionView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var text by mutableStateOf("")
    private var history by mutableStateOf(false)
    private var onInsert by mutableStateOf<() -> Unit>({})

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            SearchSuggestion(text, history, onInsert, ::performClick) { performLongClick() }
        }
    }

    fun bind(value: CharSequence?, isHistory: Boolean, insert: Runnable?) {
        text = value?.toString().orEmpty()
        history = isHistory
        onInsert = { insert?.run() }
        contentDescription = text
    }
}

@Composable
private fun SearchSuggestion(
    text: String,
    history: Boolean,
    onInsert: () -> Unit,
    onRootClick: () -> Boolean,
    onRootLongClick: () -> Boolean,
) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    val insertLabel = stringResource(R.string.mobile_search_insert)
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 4.dp)
            .semantics {
                contentDescription = text
                onClick {
                    onRootClick()
                    true
                }
                onLongClick { onRootLongClick() }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(if (history) R.drawable.ic_mobile_history else R.drawable.ic_mobile_search),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(role = Role.Button, onClick = onInsert)
                .semantics { contentDescription = insertLabel },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_mobile_arrow_insert),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
