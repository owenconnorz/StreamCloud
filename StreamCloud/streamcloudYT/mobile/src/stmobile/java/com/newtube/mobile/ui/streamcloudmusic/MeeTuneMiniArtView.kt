package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

/** Compose-rendered music mini-player cover; the player video stays on its native TextureView layer. */
class MeeTuneMiniArtView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var image by mutableStateOf<ImageBitmap?>(null)
    private var imageUrl: String = ""
    private var coverDrawable: Drawable? = null
    private var request: CustomTarget<Bitmap>? = null
    private var imageLoadedListener: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent { MiniArt(image) }
    }

    fun setImageUrl(url: String?) {
        val next = url.orEmpty()
        if (imageUrl == next) return
        imageUrl = next
        clearRequest()
        image = null
        coverDrawable = null
        if (isAttachedToWindow) load()
    }

    fun getDrawable(): Drawable? = coverDrawable

    fun setOnImageLoadedListener(listener: Runnable?) {
        imageLoadedListener = listener
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        load()
    }

    override fun onDetachedFromWindow() {
        clearRequest()
        image = null
        coverDrawable = null
        super.onDetachedFromWindow()
    }

    private fun load() {
        if (imageUrl.isEmpty() || request != null || !isAttachedToWindow) return
        val requestedUrl = imageUrl
        val sizePx = (40 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val target = object : CustomTarget<Bitmap>(sizePx, sizePx) {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (requestedUrl != imageUrl) return
                image = resource.asImageBitmap()
                coverDrawable = BitmapDrawable(resources, resource)
                imageLoadedListener?.run()
            }

            override fun onLoadCleared(placeholder: Drawable?) {
                if (requestedUrl != imageUrl) return
                image = null
                coverDrawable = placeholder
            }

            override fun onLoadFailed(errorDrawable: Drawable?) {
                if (requestedUrl != imageUrl) return
                image = null
                coverDrawable = errorDrawable
                request = null
                imageLoadedListener?.run()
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
private fun MiniArt(image: ImageBitmap?) {
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}
