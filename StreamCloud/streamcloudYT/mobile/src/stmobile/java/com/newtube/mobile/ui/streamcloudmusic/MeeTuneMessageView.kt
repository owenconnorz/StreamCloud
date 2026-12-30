package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose empty/error state used when MeeTune has no rows to show. */
class MeeTuneMessageView(context: Context) : ComposeView(context) {
    private var message by mutableStateOf("")
    private var actionLabel by mutableStateOf<String?>(null)
    private var action by mutableStateOf<Runnable?>(null)
    private var accent by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            val containerColor = if (accent != 0) Color(accent) else colorResource(R.color.streamcloud_music_accent)
            Column(
                modifier = Modifier.fillMaxWidth().wrapContentHeight().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = message,
                    color = colorResource(R.color.mobile_color_on_surface_secondary),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                )
                actionLabel?.let { label ->
                    Button(
                        onClick = { action?.run() },
                        modifier = Modifier.padding(top = 12.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = containerColor,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(text = label, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    fun setMessage(text: String, label: String?, onAction: Runnable?) {
        message = text
        actionLabel = label
        action = onAction
    }

    fun setActionAccent(color: Int) {
        accent = color
    }
}
