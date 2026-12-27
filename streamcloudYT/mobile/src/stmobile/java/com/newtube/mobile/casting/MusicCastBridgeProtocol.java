package com.newtube.mobile.casting;

/** Same-app protocol between MeeTube's Music device picker and StreamCloud's cast transport. */
public final class MusicCastBridgeProtocol {
    public static final String SERVICE_CLASS =
            "com.streamcloud.app.cast.StreamCloudMusicCastBridgeService";

    public static final int MSG_REGISTER = 201;
    public static final int MSG_UNREGISTER = 202;
    public static final int MSG_CONNECT_GOOGLE = 203;
    public static final int MSG_SELECT_BLUETOOTH = 204;
    public static final int MSG_TOGGLE_PLAYBACK = 205;
    public static final int MSG_DISCONNECT = 206;
    public static final int MSG_STATE = 207;
    public static final int MSG_REFRESH_ROUTES = 208;

    public static final String KEY_ROUTE_ID = "music_cast_route_id";
    public static final String KEY_ROUTES = "music_cast_routes";
    public static final String KEY_ROUTE_NAME = "music_cast_route_name";
    public static final String KEY_ROUTE_BLUETOOTH = "music_cast_route_bluetooth";
    public static final String KEY_ROUTE_SELECTED = "music_cast_route_selected";
    public static final String KEY_STATUS = "music_cast_status";
    public static final String KEY_NAME = "music_cast_name";
    public static final String KEY_TITLE = "music_cast_title";
    public static final String KEY_ERROR = "music_cast_error";
    public static final String KEY_PLAYING = "music_cast_playing";

    private MusicCastBridgeProtocol() {
    }
}
