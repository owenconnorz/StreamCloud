package com.liskovsoft.youtubeapi.chat.gen

import com.liskovsoft.youtubeapi.common.models.gen.TextItem

internal data class LiveViewersResult(val actions: List<Action?>?) {
    data class Action(val updateViewershipAction: UpdateViewership?)
    data class UpdateViewership(val viewCount: ViewCount?)
    data class ViewCount(val videoViewCountRenderer: ViewCountRenderer?)
    data class ViewCountRenderer(val extraShortViewCount: TextItem?)
}
