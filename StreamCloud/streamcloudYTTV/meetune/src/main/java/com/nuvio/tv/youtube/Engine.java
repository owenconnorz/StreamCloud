package com.nuvio.tv.youtube;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.youtubeapi.browse.v2.BrowseService2;
import com.liskovsoft.youtubeapi.service.internal.FormatInfoWrapper;

/** What Legacy mode's engine keeps to itself (Kotlin's internal, which Java can still call) */
public final class Engine {
    private Engine() {
    }

    /** A playlist's page by its id. Blocking. */
    public static MediaGroup playlist(String id) {
        return new BrowseService2().getGridChannel("VL" + id, null);
    }

    /** The links kept for the last videos are dropped */
    public static void forgetLinks() {
        FormatInfoWrapper.INSTANCE.invalidateCache();
    }

    /** The next link is asked as another kind of device */
    public static void resetClient() {
        FormatInfoWrapper.INSTANCE.resetClient();
    }
}
