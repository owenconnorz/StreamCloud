package com.liskovsoft.youtubeapi.chat.impl

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.youtubeapi.chat.gen.LiveChatAction
import com.liskovsoft.youtubeapi.common.models.gen.LiveChatEmoji
import com.liskovsoft.youtubeapi.common.models.gen.TextItem
import com.liskovsoft.youtubeapi.common.models.gen.getHighResThumbnailUrl
import com.liskovsoft.youtubeapi.common.models.gen.getOptimalResThumbnailUrl
import com.liskovsoft.youtubeapi.common.models.gen.getText

internal data class ChatItemImpl(val liveChatAction: LiveChatAction): ChatItem {
    private val banner = liveChatAction.addBannerToLiveChatCommand?.bannerRenderer?.liveChatBannerRenderer
    private val ticker = liveChatAction.addLiveChatTickerItemAction?.item?.let {
        it.liveChatTickerPaidMessageItemRenderer ?: it.liveChatTickerPaidStickerItemRenderer ?: it.liveChatTickerSponsorItemRenderer
    }
    private val item = liveChatAction.addChatItemAction?.item ?: banner?.contents
        ?: ticker?.showItemEndpoint?.showLiveChatItemEndpoint?.renderer
    private val gift = item?.giftMessageViewModel
    private val giftHeader = item?.liveChatSponsorshipsGiftPurchaseAnnouncementRenderer?.header?.liveChatSponsorshipsHeaderRenderer
    // Every kind of message is the same renderer with more or fewer fields.
    private val renderer = item?.let {
        it.liveChatTextMessageRenderer ?: it.liveChatPaidMessageRenderer ?: it.liveChatPaidStickerRenderer
            ?: it.liveChatMembershipItemRenderer ?: it.liveChatSponsorshipsGiftPurchaseAnnouncementRenderer
            ?: it.liveChatSponsorshipsGiftRedemptionAnnouncementRenderer ?: it.liveChatViewerEngagementMessageRenderer
    }
    private val badges = (renderer?.authorBadges ?: giftHeader?.authorBadges)?.mapNotNull { it?.liveChatAuthorBadgeRenderer } ?: emptyList()
    private val emojiUrls: Map<String, String> = renderer?.message?.runs?.mapNotNull { it?.emoji }
        ?.filter { it.isCustomEmoji == true }
        ?.mapNotNull { emoji -> emoji.image?.getOptimalResThumbnailUrl()?.let { emoji.token() to it } }?.toMap() ?: emptyMap()

    override fun getId(): String? = when {
        liveChatAction.removeBannerForLiveChatCommand != null -> liveChatAction.removeBannerForLiveChatCommand.targetActionId
        // A banner can also be a poll or a chat summary: only a message is a pin.
        banner != null -> if (banner.contents?.liveChatTextMessageRenderer != null) banner.actionId ?: renderer?.id else null
        else -> gift?.id ?: renderer?.id
    }

    override fun getType(): Int = when {
        liveChatAction.removeBannerForLiveChatCommand != null -> ChatItem.TYPE_UNPINNED
        banner != null -> ChatItem.TYPE_PINNED
        ticker != null -> ChatItem.TYPE_TICKER
        gift != null -> ChatItem.TYPE_GIFT
        item?.liveChatPaidMessageRenderer != null -> ChatItem.TYPE_PAID
        item?.liveChatPaidStickerRenderer != null -> ChatItem.TYPE_STICKER
        item?.liveChatMembershipItemRenderer != null || giftHeader != null -> ChatItem.TYPE_MEMBER
        item?.liveChatViewerEngagementMessageRenderer != null -> ChatItem.TYPE_NOTICE
        else -> ChatItem.TYPE_TEXT
    }

    override fun getMessage(): String? = gift?.text?.getText() ?: renderer?.message?.withEmojis()

    override fun getAuthorName(): String? = (gift?.authorName ?: giftHeader?.authorName ?: renderer?.authorName)?.getText()?.trim()

    override fun getAuthorPhoto(): String? =
        (gift?.authorAvatar?.avatarViewModel?.image ?: giftHeader?.authorPhoto ?: renderer?.authorPhoto)?.getOptimalResThumbnailUrl()

    override fun getAuthorRole(): Int {
        val icons = badges.mapNotNull { it.icon?.iconType }
        return when {
            "OWNER" in icons -> ChatItem.ROLE_OWNER
            "MODERATOR" in icons -> ChatItem.ROLE_MODERATOR
            badgeUrl != null -> ChatItem.ROLE_MEMBER
            else -> ChatItem.ROLE_VIEWER
        }
    }

    override fun isAuthorVerified(): Boolean = badges.any { it.icon?.iconType == "VERIFIED" }

    override fun getBadgeUrl(): String? = badges.firstNotNullOfOrNull { it.customThumbnail?.getHighResThumbnailUrl() }

    override fun getRank(): String? = renderer?.beforeContentButtons
        ?.firstNotNullOfOrNull { button -> button?.buttonViewModel?.takeIf { it.iconName == "CROWN_FILLED" }?.title }

    override fun getEmojis(): Map<String, String> = emojiUrls

    override fun getAmount(): String? = renderer?.purchaseAmountText?.getText()

    override fun getHeader(): String? = giftHeader?.primaryText?.getText()
        ?: renderer?.headerPrimaryText?.getText() ?: renderer?.headerSubtext?.getText()

    override fun getImage(): String? = (gift?.giftImage ?: giftHeader?.image ?: renderer?.sticker)?.getOptimalResThumbnailUrl()

    override fun getHeaderColor(): Int =
        (ticker?.endBackgroundColor ?: renderer?.headerBackgroundColor ?: renderer?.moneyChipBackgroundColor)?.toInt() ?: 0

    override fun getBodyColor(): Int =
        (ticker?.startBackgroundColor ?: renderer?.bodyBackgroundColor ?: renderer?.backgroundColor)?.toInt() ?: 0

    override fun getTextColor(): Int =
        (ticker?.amountTextColor ?: renderer?.bodyTextColor ?: renderer?.moneyChipTextColor)?.toInt() ?: 0

    override fun getDurationSec(): Int = ticker?.durationSec ?: 0

    private fun LiveChatEmoji.token(): String = shortcuts?.firstOrNull() ?: emojiId ?: ""

    private fun TextItem.withEmojis(): String? = if (emojiUrls.isEmpty()) getText() else
        runs?.joinToString("") { run -> run?.text ?: run?.emoji?.let { if (it.isCustomEmoji == true) it.token() else it.getText() } ?: "" }
}
