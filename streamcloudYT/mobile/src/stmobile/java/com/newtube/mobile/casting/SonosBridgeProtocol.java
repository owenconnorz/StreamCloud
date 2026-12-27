package com.newtube.mobile.casting;

/** Private same-app Messenger protocol between MeeTube's cast picker and StreamCloud Music's Sonos service. */
public final class SonosBridgeProtocol {
    public static final String SERVICE_CLASS =
            "com.streamcloud.app.data.sonos.StreamCloudMusicSonosBridgeService";

    public static final int MSG_REGISTER = 1;
    public static final int MSG_UNREGISTER = 2;
    public static final int MSG_DISCOVER = 3;
    public static final int MSG_CONNECT = 4;
    public static final int MSG_TOGGLE_PLAYBACK = 5;
    public static final int MSG_DISCONNECT = 6;
    public static final int MSG_CANCEL_CONNECTION = 7;
    public static final int MSG_STATE = 100;

    public static final String KEY_STATUS = "sonos_status";
    public static final String KEY_TARGETS = "sonos_targets";
    public static final String KEY_UDN = "sonos_udn";
    public static final String KEY_NAME = "sonos_name";
    public static final String KEY_HOST = "sonos_host";
    public static final String KEY_PORT = "sonos_port";
    public static final String KEY_DISPLAY_NAME = "sonos_display_name";
    public static final String KEY_TITLE = "sonos_title";
    public static final String KEY_PLAYING = "sonos_playing";
    public static final String KEY_WARNING = "sonos_warning";
    public static final String KEY_ERROR = "sonos_error";
    public static final String KEY_REFRESHING = "sonos_refreshing";

    private SonosBridgeProtocol() {
    }
}
