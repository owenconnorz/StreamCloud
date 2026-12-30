package com.newtube.mobile.ui.browse

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose layout for the You page's section tiles and pills. */
class ComposeYouSectionRowContentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var label by mutableStateOf("")
    private var tile by mutableStateOf(false)
    private var iconResourceState by mutableIntStateOf(0)
    private var avatarUrl by mutableStateOf<String?>(null)
    private var avatar by mutableStateOf(false)
    private var iconBitmap by mutableStateOf<ImageBitmap?>(null)
    private var iconSizeDp by mutableIntStateOf(26)
    private var maxLinesState by mutableIntStateOf(1)
    private var fallbackBitmap: ImageBitmap? = null
    private var request: CustomTarget<Bitmap>? = null

    init {
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            YouSectionRowContent(
                label = label,
                tile = tile,
                iconBitmap = iconBitmap,
                avatar = avatar,
                iconSizeDp = iconSizeDp,
                maxLines = maxLinesState,
            )
        }
    }

    fun setText(value: CharSequence?) {
        label = value?.toString().orEmpty()
    }

    fun setTileStyle(value: Boolean) {
        if (tile == value) return
        tile = value
        val nextSize = if (value) 24 else 26
        if (iconSizeDp != nextSize) {
            iconSizeDp = nextSize
            fallbackBitmap = drawableBitmap(iconResourceState, tint = avatarUrl == null)
            iconBitmap = fallbackBitmap
            if (avatarUrl != null) {
                clearRequest()
                loadAvatar()
            }
        }
    }

    fun setIconResource(resourceId: Int) {
        avatarUrl = null
        avatar = false
        clearRequest()
        iconResourceState = resourceId
        fallbackBitmap = drawableBitmap(resourceId, tint = true)
        iconBitmap = fallbackBitmap
    }

    fun setAvatar(url: String, placeholderResource: Int, sizeDp: Int) {
        clearRequest()
        iconResourceState = placeholderResource
        avatarUrl = url
        avatar = true
        iconSizeDp = sizeDp
        fallbackBitmap = drawableBitmap(placeholderResource, tint = false)
        iconBitmap = fallbackBitmap
        loadAvatar()
    }

    fun setMaxLines(value: Int) {
        maxLinesState = value.coerceAtLeast(1)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadAvatar()
    }

    override fun onDetachedFromWindow() {
        clearRequest()
        iconBitmap = fallbackBitmap
        super.onDetachedFromWindow()
    }

    private fun loadAvatar() {
        val url = avatarUrl ?: return
        if (!isAttachedToWindow || request != null || url.isEmpty()) return
        val sizePx = (iconSizeDp * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val target = object : CustomTarget<Bitmap>(sizePx, sizePx) {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (url != avatarUrl) return
                val safeBitmap = resource.copy(Bitmap.Config.ARGB_8888, false) ?: resource
                iconBitmap = safeBitmap.asImageBitmap()
            }

            override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                if (url == avatarUrl) iconBitmap = fallbackBitmap
            }

            override fun onLoadFailed(errorDrawable: android.graphics.drawable.Drawable?) {
                if (url != avatarUrl) return
                iconBitmap = fallbackBitmap
                request = null
            }
        }
        request = target
        Glide.with(context.applicationContext)
            .asBitmap()
            .load(url)
            .override(sizePx, sizePx)
            .circleCrop()
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .into(target)
    }

    private fun clearRequest() {
        request?.let { Glide.with(context.applicationContext).clear(it) }
        request = null
    }

    private fun drawableBitmap(resourceId: Int, tint: Boolean): ImageBitmap? {
        if (resourceId <= 0) return null
        val sizePx = (iconSizeDp * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val drawable = ContextCompat.getDrawable(context, resourceId)?.mutate() ?: return null
        if (tint) {
            drawable.setTint(ContextCompat.getColor(context, R.color.mobile_color_on_surface))
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(Canvas(bitmap))
        return bitmap.asImageBitmap()
    }
}

@Composable
private fun YouSectionRowContent(
    label: String,
    tile: Boolean,
    iconBitmap: ImageBitmap?,
    avatar: Boolean,
    iconSizeDp: Int,
    maxLines: Int,
) {
    val iconTint = colorResource(R.color.mobile_color_on_surface)
    if (tile) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            YouSectionIcon(iconBitmap, avatar, iconSizeDp)
            Spacer(Modifier.height(8.dp))
            YouRowLabel(label, tile = true, action = false, maxLines = maxLines)
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 22.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            YouSectionIcon(iconBitmap, avatar, iconSizeDp)
            Spacer(Modifier.width(22.dp))
            YouRowLabel(
                label,
                tile = false,
                action = false,
                maxLines = maxLines,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun YouSectionIcon(
    image: ImageBitmap?,
    avatar: Boolean,
    sizeDp: Int,
) {
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = if (avatar) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier
                .size(sizeDp.dp)
                .then(if (avatar) Modifier.clip(CircleShape) else Modifier),
        )
    }
}
