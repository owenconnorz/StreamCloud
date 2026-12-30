package com.newtube.mobile.ui.notifications

import android.content.Context
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.liskovsoft.smartyoutubetv2.tv.R

private data class NotificationRowState(
    val item: MobileNotificationsActivity.Item,
    val showAvatar: Boolean,
    val clickable: Boolean,
    val onClick: () -> Unit,
)

/** Compose notification row; AndroidView is retained only for the existing Glide image requests. */
class ComposeNotificationRowView(context: Context) : ComposeView(context) {
    private var state by mutableStateOf<NotificationRowState?>(null)
    private var avatarView: ImageView? = null
    private var thumbView: ImageView? = null

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            state?.let { row ->
                NotificationRow(
                    state = row,
                    onAvatarCreated = { avatarView = it },
                    onThumbnailCreated = { thumbView = it },
                )
            }
        }
    }

    fun bind(item: Any, showAvatar: Boolean, clickable: Boolean, onClick: Runnable) {
        val notification = item as MobileNotificationsActivity.Item
        if (!showAvatar) {
            avatarView?.let { Glide.with(it.context.applicationContext).clear(it) }
            avatarView = null
        }
        if (notification.thumb == null) {
            thumbView?.let { Glide.with(it.context.applicationContext).clear(it) }
            thumbView = null
        }
        state = NotificationRowState(notification, showAvatar, clickable, onClick::run)
    }

    fun thumbnailView(): ImageView? = thumbView

    fun unbind() {
        state = null
        avatarView?.let { Glide.with(it.context.applicationContext).clear(it) }
        thumbView?.let { Glide.with(it.context.applicationContext).clear(it) }
        avatarView = null
        thumbView = null
    }
}

/** Group header used by the notifications list's existing Today / This week / Older grouping. */
class ComposeNotificationHeaderView(context: Context) : ComposeView(context) {
    private var titleResource by mutableIntStateOf(R.string.mobile_notifications_today)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            Text(
                text = stringResource(titleResource),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 6.dp),
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    fun bind(resourceId: Int) {
        titleResource = resourceId
    }
}

@Composable
private fun NotificationRow(
    state: NotificationRowState,
    onAvatarCreated: (ImageView) -> Unit,
    onThumbnailCreated: (ImageView) -> Unit,
) {
    val item = state.item
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 88.dp)
        .semantics {
            contentDescription = listOfNotNull(item.text, item.time)
                .filter(String::isNotBlank)
                .joinToString(", ")
            if (state.clickable) role = Role.Button
        }
        .then(if (state.clickable) Modifier.clickable(onClick = state.onClick) else Modifier)
        .padding(end = 16.dp, top = 10.dp, bottom = 10.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(5.dp))
        Spacer(
            Modifier
                .size(6.dp)
                .background(
                    colorResource(R.color.mobile_color_link).copy(
                        alpha = if (item.unread) 1f else 0f,
                    ),
                    CircleShape,
                ),
        )
        Spacer(Modifier.width(5.dp))
        if (state.showAvatar) {
            NotificationAvatar(
                url = item.avatar,
                onCreated = onAvatarCreated,
                modifier = Modifier
                    .align(Alignment.Top)
                    .padding(top = 2.dp)
                    .size(44.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = item.text.orEmpty(),
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 15.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.time.orEmpty(),
                modifier = Modifier.padding(top = 4.dp),
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 13.sp,
            )
        }
        item.thumb?.let { url ->
            NotificationThumbnail(
                url = url,
                onCreated = onThumbnailCreated,
                modifier = Modifier
                    .size(width = 112.dp, height = 63.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
        }
    }
}

@Composable
private fun NotificationAvatar(
    url: String?,
    onCreated: (ImageView) -> Unit,
    modifier: Modifier,
) {
    AndroidView(
        modifier = modifier.clip(CircleShape),
        factory = { context ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                onCreated(this)
            }
        },
        update = { image ->
            Glide.with(image)
                .load(url)
                .circleCrop()
                .placeholder(R.drawable.bg_notification_avatar)
                .into(image)
        },
    )
}

@Composable
private fun NotificationThumbnail(
    url: String,
    onCreated: (ImageView) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    AndroidView(
        modifier = modifier
            .background(colorResource(R.color.mobile_color_placeholder), RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp)),
        factory = { context ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                onCreated(this)
            }
        },
        update = { image ->
            val corner = (10 * context.resources.displayMetrics.density).toInt()
            Glide.with(image)
                .load(url)
                .transform(CenterCrop(), RoundedCorners(corner))
                .into(image)
        },
    )
}
