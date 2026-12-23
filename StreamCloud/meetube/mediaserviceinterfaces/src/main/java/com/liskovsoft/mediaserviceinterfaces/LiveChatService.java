package com.liskovsoft.mediaserviceinterfaces;

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import com.liskovsoft.mediaserviceinterfaces.data.LiveChatMessageResult;
import io.reactivex.rxjava3.core.Observable;

public interface LiveChatService {
    Observable<ChatItem> openLiveChatObserve(String chatKey);
    /** @param allMessages every message, or only YouTube's "Top chat" pick */
    Observable<ChatItem> openLiveChatObserve(String chatKey, boolean allMessages);
    /** How many are watching, as YouTube writes it ("29K"), refreshed until disposed. */
    Observable<String> viewersObserve(String videoId);
    Observable<LiveChatMessageResult> sendLiveChatMessageObserve(
            String videoId, String channelId, String text);
}
