package com.liskovsoft.youtubeapi.chat.gen

import com.liskovsoft.youtubeapi.common.models.gen.getText

internal fun LiveChatResult.getActions() = continuationContents?.liveChatContinuation?.actions
internal fun LiveChatResult.getContinuation() = continuationContents?.liveChatContinuation?.continuations?.getOrNull(0)
    ?.let { it.timedContinuationData ?: it.invalidationContinuationData }
internal fun LiveViewersResult.getViewers() = actions?.firstNotNullOfOrNull {
    it?.updateViewershipAction?.viewCount?.videoViewCountRenderer?.extraShortViewCount?.getText()
}
