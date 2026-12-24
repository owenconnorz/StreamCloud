package io.yash.meetube.tv;

/** StreamCloud-specific build values for the embedded TV client. */
final class BuildConfig {
    static final boolean DEBUG = com.streamcloud.app.BuildConfig.DEBUG;
    static final String EXTRA = "io.yash.meetube.tv.NativeVideo";
    static final String SPEECH_LANGUAGE = "";
    static final String SPEECH_PROMPT = "Search YouTube";
    static final String USER_AGENT = null;
    static final boolean LEGACY = false;

    private BuildConfig() {
    }
}
