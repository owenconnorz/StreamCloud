package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons as MaterialIcons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcloud.app.data.ytmusic.YouTubeComment
import com.streamcloud.app.data.ytmusic.YouTubeCommentsPage
import com.streamcloud.app.data.ytmusic.YouTubeCommentsRepository
import com.streamcloud.app.ui.haptics.performSystemClickHaptic
import com.streamcloud.app.ui.icons.AppIcons as Icons
import kotlinx.coroutines.launch

private val CommentsSheetBackground = Color(0xFF17191C)
private val CommentsSheetText = Color(0xFFF1F3F4)
private val CommentsSheetMuted = Color(0xFFADB3B8)
private val CommentsSheetAccent = Color(0xFF3EA6FF)
private val CommentsSheetInput = Color(0xFF282B2F)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingCommentsSheet(
    videoId: String,
    cookie: String,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hapticView = LocalView.current
    var page by remember(videoId) { mutableStateOf(YouTubeCommentsPage()) }
    var isLoading by remember(videoId) { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var actionInFlight by remember { mutableStateOf(false) }
    var draft by remember(videoId) { mutableStateOf("") }
    var replyTarget by remember(videoId) { mutableStateOf<YouTubeComment?>(null) }
    var replyDraft by remember(videoId) { mutableStateOf("") }
    var message by remember(videoId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(videoId) { mutableStateOf(0) }

    suspend fun loadFirstPage() {
        isLoading = true
        message = null
        page = YouTubeCommentsRepository.load(videoId, cookie)
        isLoading = false
    }

    LaunchedEffect(videoId, cookie, reloadKey) {
        loadFirstPage()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CommentsSheetBackground,
        contentColor = CommentsSheetText,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 34.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(CommentsSheetMuted.copy(alpha = 0.55f)),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .imePadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 8.dp, top = 6.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Comments",
                    color = CommentsSheetText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (page.countLabel.isNotBlank()) {
                    Text(
                        " ${page.countLabel}",
                        color = CommentsSheetMuted,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        hapticView.performSystemClickHaptic()
                        onDismiss()
                    },
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close comments", tint = CommentsSheetText)
                }
            }
            HorizontalDivider(color = CommentsSheetMuted.copy(alpha = 0.22f))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                when {
                    isLoading && page.comments.isEmpty() -> item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 34.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = CommentsSheetAccent, strokeWidth = 2.dp)
                        }
                    }
                    page.comments.isNotEmpty() -> items(page.comments, key = YouTubeComment::id) { comment ->
                        NowPlayingCommentRow(
                            comment = comment,
                            canInteract = cookie.isNotBlank(),
                            actionInFlight = actionInFlight,
                            onLike = {
                                hapticView.performSystemClickHaptic()
                                val params = if (comment.isLiked) {
                                    comment.unlikeActionParams
                                } else {
                                    comment.likeActionParams
                                }
                                if (cookie.isBlank()) {
                                    message = "Sign in to react to comments."
                                } else if (params.isNullOrBlank()) {
                                    message = "YouTube didn't provide a reaction for this comment."
                                } else if (!actionInFlight) {
                                    scope.launch {
                                        actionInFlight = true
                                        val result = YouTubeCommentsRepository.toggleCommentReaction(cookie, params)
                                        if (result.success) {
                                            page = page.copy(
                                                comments = page.comments.map {
                                                    if (it.id == comment.id) it.copy(isLiked = !it.isLiked) else it
                                                },
                                            )
                                        } else {
                                            message = result.message
                                        }
                                        actionInFlight = false
                                    }
                                }
                            },
                            onReply = {
                                hapticView.performSystemClickHaptic()
                                if (cookie.isBlank()) {
                                    message = "Sign in to reply to comments."
                                } else {
                                    replyTarget = comment
                                    replyDraft = ""
                                }
                            },
                        )
                    }
                    page.failureReason != null -> item {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                page.failureReason.orEmpty(),
                                color = CommentsSheetMuted,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(
                                onClick = {
                                    hapticView.performSystemClickHaptic()
                                    reloadKey++
                                },
                                enabled = !isLoading,
                            ) {
                                Text("Retry", color = CommentsSheetAccent)
                            }
                        }
                    }
                    else -> item {
                        Text(
                            "No comments are available for this video.",
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            color = CommentsSheetMuted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                if (page.continuation != null) {
                    item {
                        TextButton(
                            onClick = {
                                hapticView.performSystemClickHaptic()
                                if (!isLoadingMore) {
                                    scope.launch {
                                        isLoadingMore = true
                                        val next = YouTubeCommentsRepository.load(
                                            videoId,
                                            cookie,
                                            page.continuation,
                                            page.visitorData,
                                        )
                                        page = page.copy(
                                            comments = (page.comments + next.comments)
                                                .distinctBy(YouTubeComment::id),
                                            continuation = next.continuation,
                                            visitorData = next.visitorData ?: page.visitorData,
                                            failureReason = next.failureReason,
                                        )
                                        isLoadingMore = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isLoadingMore,
                        ) {
                            if (isLoadingMore) {
                                CircularProgressIndicator(
                                    Modifier.size(17.dp),
                                    color = CommentsSheetAccent,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text("Load more comments", color = CommentsSheetAccent)
                            }
                        }
                    }
                }
            }

            message?.let {
                Text(
                    it,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
                    color = CommentsSheetMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            HorizontalDivider(color = CommentsSheetMuted.copy(alpha = 0.2f))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(CommentsSheetAccent.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = CommentsSheetAccent)
                }
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(26.dp))
                        .background(CommentsSheetInput)
                        .padding(horizontal = 17.dp, vertical = 12.dp),
                    enabled = cookie.isNotBlank() && !actionInFlight,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = CommentsSheetText),
                    cursorBrush = SolidColor(CommentsSheetAccent),
                    decorationBox = { innerTextField ->
                        Box {
                            if (draft.isBlank()) {
                                Text(
                                    if (cookie.isBlank()) "Sign in to comment…" else "Add a comment…",
                                    color = CommentsSheetMuted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                IconButton(
                    onClick = {
                        hapticView.performSystemClickHaptic()
                        if (draft.isNotBlank() && cookie.isNotBlank() && !actionInFlight) {
                            scope.launch {
                                actionInFlight = true
                                val result = YouTubeCommentsRepository.createComment(
                                    videoId = videoId,
                                    cookie = cookie,
                                    text = draft,
                                    createParams = page.createCommentParams,
                                )
                                if (result.success) {
                                    draft = ""
                                    reloadKey++
                                    message = "Comment posted."
                                } else {
                                    message = result.message
                                }
                                actionInFlight = false
                            }
                        }
                    },
                    enabled = draft.isNotBlank() && cookie.isNotBlank() && !actionInFlight,
                ) {
                    Icon(
                        Icons.Default.Send,
                        contentDescription = "Post comment",
                        tint = if (draft.isNotBlank() && cookie.isNotBlank()) {
                            CommentsSheetAccent
                        } else {
                            CommentsSheetMuted
                        },
                    )
                }
            }
        }
    }

    val target = replyTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = {
                if (!actionInFlight) {
                    hapticView.performSystemClickHaptic()
                    replyTarget = null
                }
            },
            title = { Text("Reply to ${target.author}") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    enabled = !actionInFlight,
                    placeholder = { Text("Write a reply…") },
                    maxLines = 4,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        hapticView.performSystemClickHaptic()
                        if (replyDraft.isNotBlank() && !actionInFlight) {
                            scope.launch {
                                actionInFlight = true
                                val result = YouTubeCommentsRepository.replyToComment(
                                    videoId = videoId,
                                    parentCommentId = target.id,
                                    cookie = cookie,
                                    text = replyDraft,
                                    replyParams = target.replyParams,
                                )
                                if (result.success) {
                                    replyTarget = null
                                    replyDraft = ""
                                    reloadKey++
                                    message = "Reply posted."
                                } else {
                                    message = result.message
                                }
                                actionInFlight = false
                            }
                        }
                    },
                    enabled = replyDraft.isNotBlank() && !actionInFlight,
                ) {
                    Text(if (actionInFlight) "Sending…" else "Reply")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        hapticView.performSystemClickHaptic()
                        replyTarget = null
                    },
                    enabled = !actionInFlight,
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun NowPlayingCommentRow(
    comment: YouTubeComment,
    canInteract: Boolean,
    actionInFlight: Boolean,
    onLike: () -> Unit,
    onReply: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top) {
        if (!comment.avatar.isNullOrBlank()) {
            AsyncImage(
                model = comment.avatar,
                contentDescription = null,
                modifier = Modifier.size(42.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF806E66)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    comment.author.take(1).uppercase(),
                    color = CommentsSheetText,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        Column(
            Modifier.weight(1f).padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    comment.author,
                    color = CommentsSheetText,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.publishedLabel.isNotBlank()) {
                    Text(
                        " · ${comment.publishedLabel}",
                        color = CommentsSheetMuted,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
            Text(
                comment.text,
                color = CommentsSheetText,
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onLike,
                    enabled = canInteract && !actionInFlight,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        MaterialIcons.Filled.ThumbUp,
                        contentDescription = if (comment.isLiked) "Unlike comment" else "Like comment",
                        modifier = Modifier.size(17.dp),
                        tint = if (comment.isLiked) CommentsSheetAccent else CommentsSheetMuted,
                    )
                }
                if (comment.likeLabel.isNotBlank()) {
                    Text(
                        comment.likeLabel,
                        color = CommentsSheetMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                TextButton(onClick = onReply, enabled = canInteract && !actionInFlight) {
                    Text(
                        "Reply",
                        color = if (canInteract) CommentsSheetMuted else CommentsSheetMuted.copy(alpha = 0.6f),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
