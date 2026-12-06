package com.streamcloud.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.text.HtmlCompat
import coil.compose.AsyncImage
import com.streamcloud.app.data.newpipe.StreamMeta
import java.util.Locale

private val DescriptionSheetBackground = Color(0xFF1B1B1B)
private val DescriptionCardRed = Color(0xFF790000)
private val DescriptionText = Color(0xFFF1F1F1)
private val DescriptionMuted = Color(0xFFBDBDBD)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YouTubeDescriptionSheet(
    title: String,
    metadata: StreamMeta?,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val context = LocalContext.current
    val description = metadata?.description.orEmpty()
    var descriptionExpanded by remember(description) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = DescriptionSheetBackground,
        contentColor = DescriptionText,
        scrimColor = Color.Black.copy(alpha = 0.64f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Description",
                    modifier = Modifier.weight(1f),
                    color = DescriptionText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(
                    onClick = {
                        val plainText = HtmlCompat.fromHtml(
                            description,
                            HtmlCompat.FROM_HTML_MODE_COMPACT,
                        )
                            .toString()
                            .trim()
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("YouTube description", plainText))
                        Toast.makeText(context, "Description copied", Toast.LENGTH_SHORT).show()
                    },
                    enabled = description.isNotBlank(),
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy description",
                        tint = DescriptionText,
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = "Share video", tint = DescriptionText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close description", tint = DescriptionText)
                }
            }

            Text(
                title,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                color = DescriptionText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            metadata?.let { meta ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DescriptionMetric(
                        value = meta.likeCount.takeIf { it > 0 }?.let(::formatWatchCount) ?: "—",
                        label = "Likes",
                        modifier = Modifier.weight(1f),
                    )
                    DescriptionMetric(
                        value = meta.viewCount.takeIf { it > 0 }?.let(::formatWatchCount) ?: "—",
                        label = "Views",
                        modifier = Modifier.weight(1f),
                    )
                    DescriptionMetric(
                        value = formatUploadDate(meta.uploadDate),
                        label = "Uploaded",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                color = DescriptionCardRed,
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    if (description.isBlank()) {
                        Text(
                            "No description is available for this video.",
                            color = DescriptionText,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    } else {
                        YouTubeDescriptionText(
                            html = description,
                            expanded = descriptionExpanded,
                            collapsedMaxLines = 7,
                            style = MaterialTheme.typography.bodyLarge,
                            color = DescriptionText,
                            onOpenLink = onOpenLink,
                        )
                        TextButton(
                            onClick = { descriptionExpanded = !descriptionExpanded },
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(
                                if (descriptionExpanded) "Show less" else "See more",
                                color = DescriptionText,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            metadata?.let { meta ->
                val creator = meta.uploaderName.takeIf(String::isNotBlank)
                if (creator != null || !meta.uploaderAvatarUrl.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !meta.uploaderUrl.isNullOrBlank()) {
                                meta.uploaderUrl?.takeIf(String::isNotBlank)?.let(onOpenChannel)
                            },
                        color = DescriptionCardRed,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!meta.uploaderAvatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = meta.uploaderAvatarUrl,
                                    contentDescription = null,
                                    modifier = Modifier.size(42.dp).clip(CircleShape),
                                )
                            }
                            Column(
                                Modifier
                                    .weight(1f)
                                    .padding(start = if (meta.uploaderAvatarUrl.isNullOrBlank()) 0.dp else 12.dp),
                            ) {
                                Text(
                                    creator ?: "YouTube channel",
                                    color = DescriptionText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                meta.uploaderSubscriberCount.takeIf { it > 0 }?.let {
                                    Text(
                                        "${formatWatchCount(it)} subscribers",
                                        color = DescriptionMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DescriptionMetric(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = DescriptionCardRed,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                value,
                color = DescriptionText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                fontSize = 14.sp,
            )
            Text(
                label,
                color = DescriptionMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
    }
}

private fun formatUploadDate(value: String?): String {
    val date = value?.take(10) ?: return "—"
    val parts = date.split("-")
    if (parts.size != 3) return date
    val monthIndex = parts[1].toIntOrNull()?.minus(1) ?: return date
    val month = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    ).getOrNull(monthIndex) ?: return date
    val day = parts[2].toIntOrNull()?.toString() ?: parts[2]
    return String.format(Locale.getDefault(), "%s %s, %s", month, day, parts[0])
}
