package com.liskovsoft.mediaserviceinterfaces.data;

import java.util.Collections;
import java.util.Map;

public interface ChatItem {
    int TYPE_TEXT = 0;
    /** A Super Chat: {@link #getAmount()} and the colors. */
    int TYPE_PAID = 1;
    /** A Super Sticker: as a Super Chat, with {@link #getImage()} instead of a message. */
    int TYPE_STICKER = 2;
    /** A new member, a milestone, or gifted memberships: {@link #getHeader()}. */
    int TYPE_MEMBER = 3;
    /** A gift (YouTube's Jewels): the message says what was sent, {@link #getImage()} shows it. */
    int TYPE_GIFT = 4;
    /** A line from YouTube itself (subscribers-only mode, slow mode...): no author. */
    int TYPE_NOTICE = 5;
    /** The message pinned over the chat; its id is the pin's. */
    int TYPE_PINNED = 6;
    /** The pin with this id is gone. */
    int TYPE_UNPINNED = 7;
    /** A Super Chat's chip over the chat, for {@link #getDurationSec()}. */
    int TYPE_TICKER = 8;

    int ROLE_VIEWER = 0;
    int ROLE_MEMBER = 1;
    int ROLE_MODERATOR = 2;
    int ROLE_OWNER = 3;

    String getId();
    /** Custom emoji are in the text as their shortcuts, the keys of {@link #getEmojis()}. */
    String getMessage();
    String getAuthorName();
    String getAuthorPhoto();

    default int getType() {
        return TYPE_TEXT;
    }

    default int getAuthorRole() {
        return ROLE_VIEWER;
    }

    default boolean isAuthorVerified() {
        return false;
    }

    /** The member badge's picture, or null. */
    default String getBadgeUrl() {
        return null;
    }

    /** "#1" for one of the stream's top viewers, or null. */
    default String getRank() {
        return null;
    }

    /** Custom emoji in the message: shortcut to picture. */
    default Map<String, String> getEmojis() {
        return Collections.emptyMap();
    }

    default String getAmount() {
        return null;
    }

    default String getHeader() {
        return null;
    }

    default String getImage() {
        return null;
    }

    /** ARGB; 0 when YouTube gave none. */
    default int getHeaderColor() {
        return 0;
    }

    default int getBodyColor() {
        return 0;
    }

    default int getTextColor() {
        return 0;
    }

    default int getDurationSec() {
        return 0;
    }
}
