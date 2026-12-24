package com.liskovsoft.youtubeapi.chat.gen

import com.liskovsoft.youtubeapi.common.models.gen.IconItem
import com.liskovsoft.youtubeapi.common.models.gen.TextItem
import com.liskovsoft.youtubeapi.common.models.gen.ThumbnailItem

internal data class LiveChatAction(
    val addBannerToLiveChatCommand: AddBannerToLiveChatCommand?,
    val addChatItemAction: AddChatItemAction?,
    val addLiveChatTickerItemAction: AddChatItemAction? = null,
    val removeBannerForLiveChatCommand: RemoveBanner? = null
)

internal data class RemoveBanner(
    val targetActionId: String?
)

internal data class AddBannerToLiveChatCommand(
    val bannerRenderer: BannerRenderer?
)

internal data class AddChatItemAction(
    val item: LiveChatTextMessageRendererItem?
)

internal data class LiveChatTextMessageRendererItem(
    val liveChatTextMessageRenderer: LiveChatTextMessageRenderer?,
    val liveChatPaidMessageRenderer: LiveChatTextMessageRenderer? = null,
    val liveChatPaidStickerRenderer: LiveChatTextMessageRenderer? = null,
    val liveChatMembershipItemRenderer: LiveChatTextMessageRenderer? = null,
    val liveChatSponsorshipsGiftPurchaseAnnouncementRenderer: LiveChatTextMessageRenderer? = null,
    val liveChatSponsorshipsGiftRedemptionAnnouncementRenderer: LiveChatTextMessageRenderer? = null,
    val liveChatViewerEngagementMessageRenderer: LiveChatTextMessageRenderer? = null,
    val giftMessageViewModel: GiftMessageViewModel? = null,
    val liveChatTickerPaidMessageItemRenderer: LiveChatTicker? = null,
    val liveChatTickerPaidStickerItemRenderer: LiveChatTicker? = null,
    val liveChatTickerSponsorItemRenderer: LiveChatTicker? = null
)

/** A paid message's chip over the chat; the message itself is inside. */
internal data class LiveChatTicker(
    val startBackgroundColor: Long?,
    val endBackgroundColor: Long?,
    val amountTextColor: Long?,
    val durationSec: Int?,
    val showItemEndpoint: ShowItemEndpoint?
) {
    data class ShowItemEndpoint(val showLiveChatItemEndpoint: ShowLiveChatItemEndpoint?)
    data class ShowLiveChatItemEndpoint(val renderer: LiveChatTextMessageRendererItem?)
}

internal data class GiftMessageViewModel(
    val id: String?,
    val text: TextItem?,
    val authorName: TextItem?,
    val authorAvatar: AuthorAvatar?,
    val giftImage: ThumbnailItem?
) {
    data class AuthorAvatar(val avatarViewModel: AvatarViewModel?)
    data class AvatarViewModel(val image: ThumbnailItem?)
}

internal data class LiveChatTextMessageRenderer(
    val message: TextItem?,
    val authorName: TextItem?,
    val authorPhoto: ThumbnailItem?,
    val id: String?,
    val authorExternalChannelId: String?,
    val authorBadges: List<AuthorBadge?>? = null,
    val beforeContentButtons: List<RankButton?>? = null,
    // Super Chat, Super Sticker
    val purchaseAmountText: TextItem? = null,
    val headerBackgroundColor: Long? = null,
    val bodyBackgroundColor: Long? = null,
    val bodyTextColor: Long? = null,
    val sticker: ThumbnailItem? = null,
    val backgroundColor: Long? = null,
    val moneyChipBackgroundColor: Long? = null,
    val moneyChipTextColor: Long? = null,
    // Membership
    val headerPrimaryText: TextItem? = null,
    val headerSubtext: TextItem? = null,
    val header: GiftPurchaseHeader? = null
) {
    data class AuthorBadge(val liveChatAuthorBadgeRenderer: AuthorBadgeRenderer?)
    data class AuthorBadgeRenderer(val icon: IconItem?, val customThumbnail: ThumbnailItem?)
    data class RankButton(val buttonViewModel: RankButtonViewModel?)
    data class RankButtonViewModel(val iconName: String?, val title: String?)
    data class GiftPurchaseHeader(val liveChatSponsorshipsHeaderRenderer: GiftPurchaseHeaderRenderer?)
    data class GiftPurchaseHeaderRenderer(
        val authorName: TextItem?,
        val authorPhoto: ThumbnailItem?,
        val primaryText: TextItem?,
        val authorBadges: List<AuthorBadge?>?,
        val image: ThumbnailItem?
    )
}

internal data class LiveChatBannerHeaderRendererItem(
    val liveChatBannerHeaderRenderer: LiveChatBannerHeaderRenderer?
)

internal data class LiveChatBannerHeaderRenderer(
    val text: TextItem?
)

internal data class BannerRenderer(
    val liveChatBannerRenderer: LiveChatBannerRenderer?
)

internal data class LiveChatBannerRenderer(
    val actionId: String? = null,
    val header: LiveChatBannerHeaderRendererItem?,
    val contents: LiveChatTextMessageRendererItem?
)