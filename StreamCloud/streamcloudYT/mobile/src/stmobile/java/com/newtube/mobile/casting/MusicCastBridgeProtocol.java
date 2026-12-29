package com.newtube.mobile.casting;

/** Same-app protocol between StreamCloud Music's device picker and its cast transport. */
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
    public static final int MSG_SEEK_TO = 209;
    public static final int MSG_NEXT = 210;
    public static final int MSG_PREVIOUS = 211;
    public static final int MSG_CONNECT_DLNA = 212;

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
    public static final String KEY_POSITION_MS = "music_cast_position_ms";
    public static final String KEY_DURATION_MS = "music_cast_duration_ms";
    public static final String KEY_DESTINATION = "music_cast_destination";
    public static final String KEY_DLNA_DEVICES = "music_cast_dlna_devices";
    public static final String KEY_DEVICE_UDN = "music_cast_device_udn";
    public static final String KEY_DEVICE_NAME = "music_cast_device_name";
    public static final String KEY_DEVICE_HOST = "music_cast_device_host";
    public static final String KEY_DEVICE_PORT = "music_cast_device_port";
    public static final String KEY_DEVICE_CONTROL_PATH = "music_cast_device_control_path";
    public static final String KEY_SEEK_POSITION_MS = "music_cast_seek_position_ms";

    private MusicCastBridgeProtocol() {
    }
}
