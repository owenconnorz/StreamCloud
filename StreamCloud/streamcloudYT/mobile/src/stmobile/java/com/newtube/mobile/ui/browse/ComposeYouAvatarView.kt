package com.newtube.mobile.ui.browse

import android.content.Context
import android.graphics.Bitmap
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose-rendered account avatar; Glide continues to resolve and cache remote account artwork. */
class ComposeYouAvatarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var image by mutableStateOf<ImageBitmap?>(null)
    private var imageUrl = ""
    private var request: CustomTarget<Bitmap>? = null

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { YouAvatar(image) }
    }

    fun setImageUrl(url: String?) {
        val next = url.orEmpty()
        if (imageUrl == next) {
            if (next.isNotEmpty() && image == null && request == null && isAttachedToWindow) {
                load()
            }
            return
        }
        imageUrl = next
        clearRequest()
        image = null
        if (next.isNotEmpty() && isAttachedToWindow) {
            load()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        load()
    }

    override fun onDetachedFromWindow() {
        clearRequest()
        image = null
        super.onDetachedFromWindow()
    }

    private fun load() {
        if (imageUrl.isEmpty() || request != null || !isAttachedToWindow) return
        val requestedUrl = imageUrl
        val sizePx = (80 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val target = object : CustomTarget<Bitmap>(sizePx, sizePx) {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (requestedUrl != imageUrl) return
                image = resource.asImageBitmap()
            }

            override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                if (requestedUrl == imageUrl) image = null
            }

            override fun onLoadFailed(errorDrawable: android.graphics.drawable.Drawable?) {
                if (requestedUrl != imageUrl) return
                image = null
                request = null
            }
        }
        request = target
        Glide.with(context.applicationContext)
            .asBitmap()
            .load(requestedUrl)
            .override(sizePx, sizePx)
            .centerCrop()
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .into(target)
    }

    private fun clearRequest() {
        request?.let { Glide.with(context.applicationContext).clear(it) }
        request = null
    }
}

@Composable
private fun YouAvatar(image: ImageBitmap?) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.ic_you_avatar),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(colorResource(R.color.mobile_color_on_surface)),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
