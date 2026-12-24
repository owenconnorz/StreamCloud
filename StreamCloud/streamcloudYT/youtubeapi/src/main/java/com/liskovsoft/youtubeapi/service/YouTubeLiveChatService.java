package com.liskovsoft.youtubeapi.service;

import com.liskovsoft.mediaserviceinterfaces.LiveChatService;
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import com.liskovsoft.mediaserviceinterfaces.data.LiveChatMessageResult;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.youtubeapi.chat.LiveChatServiceInt;
import com.liskovsoft.youtubeapi.chat.LiveChatMessageSender;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.concurrent.TimeUnit;

class YouTubeLiveChatService implements LiveChatService {
    private static YouTubeLiveChatService sInstance;
    private final LiveChatServiceInt mLiveChatServiceInt;

    private YouTubeLiveChatService() {
        mLiveChatServiceInt = LiveChatServiceInt.INSTANCE;
    }

    public static YouTubeLiveChatService instance() {
        if (sInstance == null) {
            sInstance = new YouTubeLiveChatService();
        }

        return sInstance;
    }

    @Override
    public Observable<LiveChatMessageResult> sendLiveChatMessageObserve(
            String videoId, String channelId, String text) {
        return RxHelper.create(emitter -> {
            emitter.onNext(LiveChatMessageSender.send(videoId, channelId, text));
            emitter.onComplete();
        });
    }

    @Override
    public Observable<ChatItem> openLiveChatObserve(String chatKey) {
        return openLiveChatObserve(chatKey, true);
    }

    @Override
    public Observable<String> viewersObserve(String videoId) {
        return Observable.interval(0, 30, TimeUnit.SECONDS, Schedulers.io())
                .concatMapMaybe(tick -> Maybe.fromCallable(() -> mLiveChatServiceInt.getViewers(videoId))
                        .onErrorComplete());
    }

    @Override
    public Observable<ChatItem> openLiveChatObserve(String chatKey, boolean allMessages) {
        return RxHelper.createLong(emitter -> {
            // NEWTUBE(chat-backoff): the poll loop never ends on its own, so hand it the subscriber's
            // disposed state - disposal used to leave it polling (the interrupted read came back
            // wrapped in IllegalStateException and was retried like any other error).
            mLiveChatServiceInt.openLiveChat(
                    chatKey, emitter::onNext, emitter::isDisposed, allMessages
            );

            emitter.onComplete();
        });
    }
}
