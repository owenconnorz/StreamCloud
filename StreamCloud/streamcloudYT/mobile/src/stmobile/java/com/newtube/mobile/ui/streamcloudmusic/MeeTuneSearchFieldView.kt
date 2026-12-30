package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose search input with the same callbacks and focus contract used by MeeTune's Activity. */
class MeeTuneSearchFieldView(context: Context) : ComposeView(context) {
    fun interface OnTextChanged {
        fun onTextChanged(value: String)
    }

    fun interface OnFocusChanged {
        fun onFocusChanged(focused: Boolean)
    }

    fun interface OnSearch {
        fun onSearch(query: String)
    }

    private var fieldValue by mutableStateOf(TextFieldValue(""))
    private var accent by mutableIntStateOf(0)
    @get:JvmName("getComposeHumVisible")
    @set:JvmName("setComposeHumVisible")
    private var humVisible by mutableStateOf(false)
    private var focused by mutableStateOf(false)
    private var focusRequested by mutableStateOf(false)
    private var textListener: OnTextChanged? = null
    private var focusListener: OnFocusChanged? = null
    private var searchListener: OnSearch? = null
    private var clearListener: Runnable? = null
    private var humListener: Runnable? = null
    private var focusManager: FocusManager? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            val focusRequester = remember { FocusRequester() }
            val manager = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            SideEffect {
                focusManager = manager
            }
            LaunchedEffect(focusRequested) {
                if (focusRequested) {
                    focusRequester.requestFocus()
                    keyboard?.show()
                    focusRequested = false
                }
            }
            SearchField(
                value = fieldValue,
                accent = accent,
                humVisible = humVisible,
                focusRequester = focusRequester,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    focusListener?.onFocusChanged(isFocused)
                },
                onValueChanged = { next ->
                    val changed = next.text != fieldValue.text
                    fieldValue = next
                    if (changed) textListener?.onTextChanged(next.text)
                },
                onSearch = { searchListener?.onSearch(it) },
                onClear = { clearListener?.run() },
                onHum = { humListener?.run() },
            )
        }
    }

    fun setOnTextChanged(listener: OnTextChanged?) {
        textListener = listener
    }

    fun setOnFocusChanged(listener: OnFocusChanged?) {
        focusListener = listener
    }

    fun setOnSearch(listener: OnSearch?) {
        searchListener = listener
    }

    fun setOnClear(listener: Runnable?) {
        clearListener = listener
    }

    fun setOnHum(listener: Runnable?) {
        humListener = listener
    }

    fun setHumVisible(visible: Boolean) {
        humVisible = visible
    }

    fun setText(value: String?) {
        val text = value.orEmpty()
        if (fieldValue.text == text && fieldValue.selection.end == text.length) return
        fieldValue = TextFieldValue(text, selection = TextRange(text.length))
        textListener?.onTextChanged(text)
    }

    fun setSelection(index: Int) {
        val cursor = index.coerceIn(0, fieldValue.text.length)
        fieldValue = fieldValue.copy(selection = TextRange(cursor))
    }

    fun text(): String = fieldValue.text

    fun hasInputFocus(): Boolean = focused

    fun requestInputFocus() {
        focusRequested = true
    }

    fun clearInputFocus() {
        focusManager?.clearFocus(force = true)
    }

    fun setAccentColor(color: Int) {
        accent = color
    }
}

@Composable
private fun SearchField(
    value: TextFieldValue,
    accent: Int,
    humVisible: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onValueChanged: (TextFieldValue) -> Unit,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onHum: () -> Unit,
) {
    val hintColor = colorResource(R.color.mobile_color_on_surface_secondary)
    val foreground = colorResource(R.color.mobile_color_on_surface)
    val cursor = if (accent != 0) Color(accent) else foreground
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_mobile_search),
            contentDescription = null,
            tint = if (accent != 0) Color(accent) else foreground,
            modifier = Modifier.size(24.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChanged,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 10.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { onFocusChanged(it.isFocused) },
            singleLine = true,
            textStyle = TextStyle(color = foreground, fontSize = 16.sp),
            cursorBrush = SolidColor(cursor),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { onSearch(value.text.trim()) }),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.text.isEmpty()) {
                        Text(
                            text = androidx.compose.ui.res.stringResource(R.string.streamcloud_music_search_hint),
                            color = hintColor,
                            fontSize = 16.sp,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (value.text.isNotEmpty()) {
            SearchAction(
                icon = R.drawable.ic_sheet_close,
                description = androidx.compose.ui.res.stringResource(R.string.streamcloud_music_clear),
                tint = if (accent != 0) Color(accent) else foreground,
                onClick = onClear,
            )
        }
        if (humVisible) {
            SearchAction(
                icon = R.drawable.ic_mobile_hum,
                description = androidx.compose.ui.res.stringResource(R.string.mobile_search_hum),
                tint = if (accent != 0) Color(accent) else foreground,
                onClick = onHum,
            )
        }
    }
}

@Composable
private fun SearchAction(
    icon: Int,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}
