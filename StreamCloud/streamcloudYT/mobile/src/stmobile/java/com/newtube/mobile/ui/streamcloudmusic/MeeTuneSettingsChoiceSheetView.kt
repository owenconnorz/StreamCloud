package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import java.util.function.IntConsumer

/** Compose content for MeeTune's frosted, single-choice settings sheet. */
class MeeTuneSettingsChoiceSheetView(
    context: Context,
    title: String,
    labels: Array<String>,
    notes: Array<String>?,
    current: Int,
    onPick: IntConsumer,
) : ComposeView(context) {
    init {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        setBackgroundResource(R.drawable.bg_mobile_sheet)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            ChoiceSheetContent(
                title = title,
                labels = labels.toList(),
                notes = notes?.toList(),
                current = current,
                onPick = { onPick.accept(it) },
            )
        }
    }
}

@Composable
private fun ChoiceSheetContent(
    title: String,
    labels: List<String>,
    notes: List<String>?,
    current: Int,
    onPick: (Int) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val font = remember(context) { FontFamily(AppFont.regular(context)) }
    val selectedRadioColor = colorResource(R.color.streamcloud_accent)
    val unselectedRadioColor = colorResource(R.color.mobile_color_on_surface_secondary)
    val titleColor = colorResource(R.color.mobile_color_on_surface)
    val secondaryColor = colorResource(R.color.mobile_color_on_surface_secondary)
    val dividerColor = colorResource(R.color.mobile_color_divider)
    val maxListHeight = (configuration.screenHeightDp - 180).coerceAtLeast(180).dp

    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        Spacer(
            modifier = Modifier
                .padding(top = 8.dp)
                .width(36.dp)
                .height(4.dp)
                .align(Alignment.CenterHorizontally)
                .background(dividerColor, RoundedCornerShape(3.dp)),
        )
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 12.dp),
            color = titleColor,
            fontSize = 16.sp,
            fontFamily = font,
        )
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor),
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxListHeight)
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            itemsIndexed(labels) { index, label ->
                ChoiceItem(
                    label = label,
                    note = notes?.getOrNull(index),
                    selected = index == current,
                    font = font,
                    titleColor = titleColor,
                    secondaryColor = secondaryColor,
                    selectedRadioColor = selectedRadioColor,
                    unselectedRadioColor = unselectedRadioColor,
                    onClick = { onPick(index) },
                )
            }
        }
        Spacer(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(1.dp)
                .background(dividerColor),
        )
    }
}

@Composable
private fun ChoiceItem(
    label: String,
    note: String?,
    selected: Boolean,
    font: FontFamily,
    titleColor: androidx.compose.ui.graphics.Color,
    secondaryColor: androidx.compose.ui.graphics.Color,
    selectedRadioColor: androidx.compose.ui.graphics.Color,
    unselectedRadioColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.size(48.dp),
            colors = RadioButtonDefaults.colors(
                selectedColor = selectedRadioColor,
                unselectedColor = unselectedRadioColor,
            ),
        )
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = label, color = titleColor, fontSize = 16.sp, fontFamily = font)
            if (!note.isNullOrEmpty()) {
                Text(
                    text = note,
                    modifier = Modifier.padding(top = 2.dp),
                    color = secondaryColor,
                    fontSize = 13.sp,
                    fontFamily = font,
                )
            }
        }
    }
}
