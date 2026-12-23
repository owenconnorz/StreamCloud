package com.newtube.mobile.ui.settings;

import com.newtube.mobile.ui.playback.AmbientGlow;
import com.newtube.mobile.ui.playback.InfoPill;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.VideoPreset;
import com.liskovsoft.smartyoutubetv2.common.misc.AppDataSourceManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.prefs.DeArrowData;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.prefs.NetworkData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.common.prefs.SponsorBlockData;
import com.liskovsoft.smartyoutubetv2.common.proxy.WebProxyDialog;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.internal.MediaServiceData;
import com.newtube.mobile.player.SabrSourcePreference;
import com.newtube.mobile.player.AudioPreferences;
import com.newtube.mobile.ui.playback.PlayerGesturePrefs;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.signin.WebSignInSheet;
import com.newtube.mobile.ui.signin.WebSignInState;


import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The video-side pages of the phone Settings: Playback, Video quality, Captions, SponsorBlock,
 * DeArrow and Advanced. Only settings the phone player reads are offered (2026-10 audit); the
 * TV-only knobs (remote keys, seek confirmation, pixel ratio, chipset fixes...) are left out with
 * their stored values untouched.
 */
public final class PlayerPages {
    /** SponsorBlock's highlight is a point, not a segment: nothing to skip or paint on the phone. */
    private static final String SEGMENT_HIGHLIGHT = "poi_highlight";

    private PlayerPages() {
    }

    // ---------------------------------------------------------------------------------------------
    // Playback
    // ---------------------------------------------------------------------------------------------

    /** MEETUBE(autoplay previews): Home's and the feeds' muted card previews, on their own page, with their quality. */
    static SettingsPages.Page previews(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        // MEETUBE(home autoplay): the centred Home card plays muted, as on YouTube. Off by default.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_home_autoplay))
                .option(context.getString(R.string.mobile_settings_home_autoplay_off),
                        context.getString(R.string.mobile_settings_home_autoplay_off_desc),
                        com.newtube.mobile.ui.browse.HomePreview.OFF)
                .option(context.getString(R.string.mobile_settings_home_autoplay_wifi),
                        context.getString(R.string.mobile_settings_home_autoplay_wifi_desc),
                        com.newtube.mobile.ui.browse.HomePreview.WIFI)
                .option(context.getString(R.string.mobile_settings_home_autoplay_always),
                        context.getString(R.string.mobile_settings_home_autoplay_always_desc),
                        com.newtube.mobile.ui.browse.HomePreview.ALWAYS)
                .bind(() -> com.newtube.mobile.ui.browse.HomePreview.mode(context),
                        mode -> com.newtube.mobile.ui.browse.HomePreview.setMode(context, mode)));
        // MEETUBE(feed autoplay): the same, on Search, Subscriptions and channel pages. Its own choice, off by default.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_feed_autoplay))
                .option(context.getString(R.string.mobile_settings_home_autoplay_off),
                        context.getString(R.string.mobile_settings_feed_autoplay_off_desc),
                        com.newtube.mobile.ui.browse.HomePreview.OFF)
                .option(context.getString(R.string.mobile_settings_home_autoplay_wifi),
                        context.getString(R.string.mobile_settings_feed_autoplay_wifi_desc),
                        com.newtube.mobile.ui.browse.HomePreview.WIFI)
                .option(context.getString(R.string.mobile_settings_home_autoplay_always),
                        context.getString(R.string.mobile_settings_home_autoplay_always_desc),
                        com.newtube.mobile.ui.browse.HomePreview.ALWAYS)
                .bind(() -> com.newtube.mobile.ui.browse.HomePreview.feedMode(context),
                        mode -> com.newtube.mobile.ui.browse.HomePreview.setFeedMode(context, mode)));
        // How long a card waits, once the feed stops, before its preview plays.
        SettingsRow.Choice<Integer> delay = SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_preview_delay))
                .option(context.getString(R.string.mobile_settings_preview_delay_now),
                        com.newtube.mobile.ui.browse.HomePreview.SETTLE_MS);
        for (int seconds : new int[] {1, 2, 3, 5}) {
            delay.option(context.getResources().getQuantityString(R.plurals.mobile_settings_preview_delay_seconds, seconds, seconds),
                    seconds * 1000);
        }
        rows.add(delay.bind(() -> com.newtube.mobile.ui.browse.HomePreview.delayMs(context),
                ms -> com.newtube.mobile.ui.browse.HomePreview.setDelayMs(context, ms)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_preview_continue),
                context.getString(R.string.mobile_settings_home_preview_continue_summary),
                () -> com.newtube.mobile.ui.browse.HomePreview.continues(context),
                on -> com.newtube.mobile.ui.browse.HomePreview.setContinues(context, on)));

        // Up to 4K; 480p stays the default (the cap the preview always had).
        String[] heights = {"360p", "480p", "720p", "1080p", "1440p", "4K"};
        int[] values = {360, 480, 720, 1080, 1440, 2160};
        SettingsRow.Choice<Integer> quality = SettingsRow.choice(context.getString(R.string.mobile_settings_preview_quality));
        for (int i = 0; i < values.length; i++) {
            quality.option(heights[i], values[i] == 480 ? context.getString(R.string.mobile_settings_preview_quality_480_desc)
                    : values[i] == 2160 ? context.getString(R.string.mobile_settings_preview_quality_4k_desc) : null, values[i]);
        }
        rows.add(quality.bind(() -> com.newtube.mobile.ui.browse.HomePreview.quality(context),
                height -> com.newtube.mobile.ui.browse.HomePreview.setQuality(context, height)));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_previews), rows);
    }

    static SettingsPages.Page playback(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        PlayerData playerData = PlayerData.instance(context);
        PlayerTweaksData tweaks = PlayerTweaksData.instance(context);

        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_video_ends))
                .option(context.getString(R.string.mobile_settings_video_ends_next), PlayerConstants.PLAYBACK_MODE_ALL)
                .option(context.getString(R.string.mobile_settings_video_ends_repeat), PlayerConstants.PLAYBACK_MODE_ONE)
                .option(context.getString(R.string.mobile_settings_video_ends_shuffle), PlayerConstants.PLAYBACK_MODE_SHUFFLE)
                .option(context.getString(R.string.mobile_settings_video_ends_list), PlayerConstants.PLAYBACK_MODE_LIST)
                .option(context.getString(R.string.mobile_settings_video_ends_reverse), PlayerConstants.PLAYBACK_MODE_REVERSE_LIST)
                .option(context.getString(R.string.mobile_settings_video_ends_pause), PlayerConstants.PLAYBACK_MODE_PAUSE)
                .option(context.getString(R.string.mobile_settings_video_ends_close), PlayerConstants.PLAYBACK_MODE_CLOSE)
                .bind(playerData::getPlaybackMode, playerData::setPlaybackMode));

        // MEETUBE(issue #134): Shorts loop or scroll on by themselves, apart from the mode above.
        rows.add(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_short_ends))
                .option(context.getString(R.string.mobile_settings_short_ends_loop), true)
                .option(context.getString(R.string.mobile_settings_short_ends_next), false)
                .bind(tweaks::isLoopShortsEnabled, tweaks::setLoopShortsEnabled));

        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_remember_speed))
                .option(context.getString(R.string.mobile_settings_remember_speed_channel), SPEED_PER_CHANNEL)
                .option(context.getString(R.string.mobile_settings_remember_speed_video), SPEED_PER_VIDEO)
                .option(context.getString(R.string.mobile_settings_remember_speed_all), SPEED_ALL)
                .option(context.getString(R.string.mobile_settings_remember_speed_none),
                        context.getString(R.string.mobile_settings_remember_speed_none_desc), SPEED_NONE)
                .bind(() -> playerData.isSpeedPerChannelEnabled() ? SPEED_PER_CHANNEL
                                : playerData.isAllSpeedEnabled() ? SPEED_ALL
                                : playerData.isSpeedPerVideoEnabled() ? SPEED_PER_VIDEO : SPEED_NONE,
                        mode -> {
                            switch (mode) {
                                case SPEED_PER_CHANNEL:
                                    playerData.setSpeedPerChannelEnabled(true);
                                    break;
                                case SPEED_PER_VIDEO:
                                    playerData.setSpeedPerVideoEnabled(true);
                                    break;
                                case SPEED_ALL:
                                    playerData.setAllSpeedEnabled(true);
                                    break;
                                default:
                                    playerData.setAllSpeedEnabled(false); // clears all three
                                    break;
                            }
                        }));

        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_speed_list))
                .option(context.getString(R.string.mobile_settings_speed_list_basic), 0)
                .option(context.getString(R.string.mobile_settings_speed_list_fine), 1)
                .option(context.getString(R.string.mobile_settings_speed_list_finest), 2)
                .bind(() -> tweaks.isExtraLongSpeedListEnabled() ? 2 : tweaks.isLongSpeedListEnabled() ? 1 : 0,
                        steps -> {
                            if (steps == 2) {
                                tweaks.setExtraLongSpeedListEnabled(true);
                            } else if (steps == 1) {
                                tweaks.setLongSpeedListEnabled(true);
                            } else {
                                tweaks.setLongSpeedListEnabled(false);
                                tweaks.setExtraLongSpeedListEnabled(false);
                            }
                        }));

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_natural_voice),
                context.getString(R.string.mobile_settings_natural_voice_summary),
                tweaks::isAudioTimeStretchingEnabled, tweaks::setAudioTimeStretchingEnabled));

        rows.add(sleepTimer(context, playerData));
        rows.add(pauseDim(context));
        // MEETUBE(background): OEM battery managers kill an optimized app's screen-off audio.
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_screen_off),
                () -> context.getString(com.newtube.mobile.ui.playback.BackgroundPlay.isExempt(context)
                        ? R.string.mobile_settings_screen_off_on : R.string.mobile_settings_screen_off_off),
                page -> com.newtube.mobile.ui.playback.BackgroundPlay.request(page.requireActivity())));

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_audio_focus),
                context.getString(R.string.mobile_settings_audio_focus_summary),
                tweaks::isAudioFocusEnabled, tweaks::setAudioFocusEnabled));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_fullscreen_info),
                () -> context.getString(R.string.mobile_settings_fullscreen_info_summary), SettingsPages.FULLSCREEN_INFO));

        // MEETUBE(issue #499): PiP and Background play, for videos and for Shorts each.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_videos)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_auto_pip),
                context.getString(R.string.mobile_settings_auto_pip_summary),
                () -> com.newtube.mobile.ui.playback.MiniPip.isAutoEnabled(context),
                on -> com.newtube.mobile.ui.playback.MiniPip.setAutoEnabled(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_background_play),
                context.getString(R.string.mobile_settings_background_play_summary),
                () -> backgroundPlay(context), on -> setBackgroundPlay(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_seek_keep_playing),
                context.getString(R.string.mobile_settings_seek_keep_playing_summary),
                () -> keepPlayingWhileSeeking(context), on -> setKeepPlayingWhileSeeking(context, on)));
        rows.add(seekPreviewRow(context, false));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_shorts)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_shorts_smooth),
                context.getString(R.string.mobile_settings_shorts_smooth_summary),
                () -> smoothShorts(context), on -> setSmoothShorts(context, on)));
        // MEETUBE(issue #672): a tall short cropped to fill the whole screen, under the status bar too.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_shorts_edge),
                context.getString(R.string.mobile_settings_shorts_edge_summary),
                () -> shortsEdgeToEdge(context), on -> setShortsEdgeToEdge(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_shorts_pip),
                context.getString(R.string.mobile_settings_shorts_pip_summary),
                () -> shortsPip(context), on -> setShortsPip(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_shorts_background),
                context.getString(R.string.mobile_settings_shorts_background_summary),
                () -> shortsBackground(context), on -> setShortsBackground(context, on)));
        rows.add(seekPreviewRow(context, true));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_resume)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_resume_short),
                context.getString(R.string.mobile_settings_resume_short_summary),
                tweaks::isRememberPositionOfShortVideosEnabled, tweaks::setRememberPositionOfShortVideosEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_resume_live),
                context.getString(R.string.mobile_settings_resume_live_summary),
                tweaks::isRememberPositionOfLiveVideosEnabled, tweaks::setRememberPositionOfLiveVideosEnabled));

        // NEWTUBE(gestures): the optional player swipes (#12), on by default (PlayerGesturePrefs);
        // the fullscreen and minimize swipes are always on.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_gestures)));
        // MEETUBE(issue #333): brightness and volume each on their own.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_gesture_brightness),
                context.getString(R.string.mobile_settings_gesture_brightness_summary),
                () -> PlayerGesturePrefs.isBrightnessSwipeOn(context),
                on -> PlayerGesturePrefs.setBrightnessSwipeOn(context, on)));
        // MEETUBE(issue #420): the swiped brightness on every video, after a restart too.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_gesture_remember_brightness),
                context.getString(R.string.mobile_settings_gesture_remember_brightness_summary),
                () -> PlayerGesturePrefs.isRememberBrightnessOn(context),
                on -> PlayerGesturePrefs.setRememberBrightnessOn(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_gesture_volume),
                context.getString(R.string.mobile_settings_gesture_volume_summary),
                () -> PlayerGesturePrefs.isVolumeSwipeOn(context),
                on -> PlayerGesturePrefs.setVolumeSwipeOn(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_gesture_seek),
                context.getString(R.string.mobile_settings_gesture_seek_summary),
                () -> PlayerGesturePrefs.isSeekSwipeOn(context),
                on -> PlayerGesturePrefs.setSeekSwipeOn(context, on)));
        // MEETUBE(double-tap seek, issue #6): how far a double tap jumps; 10 s stays the default.
        SettingsRow.Choice<Integer> doubleTap = SettingsRow.choice(
                context.getString(R.string.mobile_settings_double_tap_seek));
        for (int seconds : new int[] {3, 5, 10, 15, 30}) {
            doubleTap.option(context.getString(R.string.seek_interval_sec, String.valueOf(seconds)), seconds * 1000);
        }
        rows.add(doubleTap.bind(playerData::getSeekIncrementMs, playerData::setSeekIncrementMs));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_gesture_hold_speed),
                context.getString(R.string.mobile_settings_gesture_hold_speed_summary),
                () -> PlayerGesturePrefs.isHoldSpeedOn(context),
                on -> PlayerGesturePrefs.setHoldSpeedOn(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_auto_fullscreen),
                context.getString(R.string.mobile_settings_auto_fullscreen_summary),
                () -> PlayerGesturePrefs.isAutoFullscreenOn(context),
                on -> PlayerGesturePrefs.setAutoFullscreenOn(context, on)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_watch_page)));
        // MEETUBE(threads): the lines that show who answers whom on a replies page.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_thread_lines),
                context.getString(R.string.mobile_settings_thread_lines_summary),
                () -> com.newtube.mobile.ui.playback.ThreadLines.isOn(context),
                on -> com.newtube.mobile.ui.playback.ThreadLines.setOn(context, on)));
        if (android.os.Build.VERSION.SDK_INT >= 29) { // MEETUBE(issue #587): Android's own converter, from 10 on
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_romanized_lyrics),
                    context.getString(R.string.mobile_settings_romanized_lyrics_summary),
                    () -> com.newtube.mobile.ui.meetune.MeeTune.romanizedLyrics(context),
                    on -> com.newtube.mobile.ui.meetune.MeeTune.setRomanizedLyrics(context, on)));
        }
        // MEETUBE(ambient): on by default in the dark theme, off in the light one.
        SettingsRow ambient = SettingsRow.toggle(context.getString(R.string.mobile_settings_ambient),
                context.getString(R.string.mobile_settings_ambient_summary),
                () -> com.newtube.mobile.ui.playback.AmbientGlow.isOn(context),
                on -> com.newtube.mobile.ui.playback.AmbientGlow.setOn(context, on));
        rows.add(ambient);
        SettingsRow.Choice<Integer> glowSpeed = SettingsRow.choice(context.getString(R.string.mobile_settings_ambient_speed));
        int[] speeds = {R.string.mobile_settings_ambient_instant, R.string.mobile_settings_ambient_fast,
                R.string.mobile_settings_ambient_normal, R.string.mobile_settings_ambient_slow};
        for (int i = 0; i < speeds.length; i++) {
            glowSpeed.option(context.getString(speeds[i]), i);
        }
        SettingsRow speedRow = glowSpeed.bind(() -> com.newtube.mobile.ui.playback.AmbientGlow.speed(context),
                speed -> com.newtube.mobile.ui.playback.AmbientGlow.setSpeed(context, speed));
        rows.add(speedRow);
        ambient.longPress(speedRow);
        // MEETUBE(issue #516): the video's colours, its cover's, or one steady colour.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_ambient_color))
                .option(context.getString(R.string.mobile_settings_ambient_color_video),
                        context.getString(R.string.mobile_settings_ambient_color_video_desc), AmbientGlow.COLOR_VIDEO)
                .option(context.getString(R.string.mobile_settings_ambient_color_cover),
                        context.getString(R.string.mobile_settings_ambient_color_cover_desc), AmbientGlow.COLOR_COVER)
                .option(context.getString(R.string.mobile_settings_ambient_color_accent),
                        context.getString(R.string.mobile_settings_ambient_color_accent_desc), AmbientGlow.COLOR_ACCENT)
                .option(context.getString(R.string.mobile_settings_ambient_color_custom),
                        context.getString(R.string.mobile_settings_ambient_color_custom_desc), AmbientGlow.COLOR_CUSTOM)
                .bind(() -> AmbientGlow.colorMode(context), mode -> {
                    AmbientGlow.setColorMode(context, mode);
                    if (mode == AmbientGlow.COLOR_CUSTOM) { // custom: pick the colour now, again on each pick
                        ColorPickerSheet.show(context, AmbientGlow.customColor(context),
                                color -> AmbientGlow.setCustomColor(context, color));
                    }
                }));
        // MEETUBE(issue #446): Shorts' own switch, following the one above until set.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_ambient_shorts),
                context.getString(R.string.mobile_settings_ambient_shorts_summary),
                () -> com.newtube.mobile.ui.playback.AmbientGlow.isOnShorts(context),
                on -> com.newtube.mobile.ui.playback.AmbientGlow.setOnShorts(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_shorts_sharp_ends),
                context.getString(R.string.mobile_settings_shorts_sharp_ends_summary),
                () -> com.newtube.mobile.ui.playback.AmbientGlow.isShortsSharpEnds(context),
                on -> com.newtube.mobile.ui.playback.AmbientGlow.setShortsSharpEnds(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_hide_related),
                context.getString(R.string.mobile_settings_hide_related_summary),
                tweaks::isSuggestionsDisabled, tweaks::setSuggestionsDisabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_dislikes),
                context.getString(R.string.mobile_settings_dislikes_summary),
                tweaks::isReturnYouTubeDislikeEnabled, tweaks::setReturnYouTubeDislikeEnabled));
        SponsorBlockData sponsorBlock = SponsorBlockData.instance(context);
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_paid_promotion),
                context.getString(R.string.mobile_settings_paid_promotion_summary),
                sponsorBlock::isPaidContentNotificationEnabled, sponsorBlock::setPaidContentNotificationEnabled));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_playback), rows);
    }

    private static final int SPEED_PER_CHANNEL = 0;
    private static final int SPEED_PER_VIDEO = 1;
    private static final int SPEED_ALL = 2;
    private static final int SPEED_NONE = 3;

    /**
     * Pauses playback this long after the player opened (the TV's "no key pressed" half has no
     * phone equivalent). Half-hour steps up to two hours, then whole ones; a stored value from the
     * old 0.5-10 h list stays listed.
     */
    private static SettingsRow sleepTimer(Context context, PlayerData playerData) {
        List<Float> hours = new ArrayList<>();
        for (float value : new float[] {0f, 0.5f, 1f, 1.5f, 2f, 3f, 4f, 6f, 8f}) {
            hours.add(value);
        }
        float stored = playerData.getSleepTimerHours();
        if (!containsFloat(hours, stored)) {
            hours.add(stored);
            Collections.sort(hours);
        }
        SettingsRow.Choice<Float> choice = SettingsRow.choice(context.getString(R.string.mobile_settings_sleep_timer));
        for (float value : hours) {
            choice.option(sleepLabel(context, value), value);
        }
        return choice.bind(() -> nearest(hours, playerData.getSleepTimerHours()), playerData::setSleepTimerHours)
                .summary(() -> {
                    float value = playerData.getSleepTimerHours();
                    return value <= 0 ? context.getString(R.string.mobile_settings_off)
                            : context.getString(R.string.mobile_settings_sleep_timer_summary, sleepLabel(context, value));
                });
    }

    private static final String KEY_PAUSE_DIM = "pause_dim_minutes";

    /** MEETUBE(issue #641): minutes paused before the player dims the screen; 0 never. */
    @SuppressWarnings("deprecation")
    public static int pauseDimMinutes(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getInt(KEY_PAUSE_DIM, 0);
    }

    @SuppressWarnings("deprecation")
    private static SettingsRow pauseDim(Context context) {
        SettingsRow.Choice<Integer> choice = SettingsRow.choice(context.getString(R.string.mobile_settings_pause_dim));
        for (int minutes : new int[] {0, 1, 3, 5, 10, 15}) {
            choice.option(minutes == 0 ? context.getString(R.string.mobile_settings_off)
                    : context.getResources().getQuantityString(R.plurals.mobile_settings_minutes, minutes, minutes), minutes);
        }
        return choice.bind(() -> pauseDimMinutes(context), minutes -> android.preference.PreferenceManager
                .getDefaultSharedPreferences(context.getApplicationContext()).edit().putInt(KEY_PAUSE_DIM, minutes).apply());
    }

    private static String sleepLabel(Context context, float hours) {
        if (hours <= 0) {
            return context.getString(R.string.mobile_settings_off);
        }
        int minutes = Math.round(hours * 60);
        if (minutes < 60) {
            return context.getResources().getQuantityString(R.plurals.mobile_settings_minutes, minutes, minutes);
        }
        if (minutes % 60 == 0) {
            int whole = minutes / 60;
            return context.getResources().getQuantityString(R.plurals.mobile_settings_hours, whole, whole);
        }
        return context.getString(R.string.mobile_settings_hours_minutes, minutes / 60, minutes % 60);
    }

    private static boolean containsFloat(List<Float> values, float value) {
        for (Float candidate : values) {
            if (Math.abs(candidate - value) < 0.001f) {
                return true;
            }
        }
        return false;
    }

    private static Float nearest(List<Float> values, float value) {
        for (Float candidate : values) {
            if (Math.abs(candidate - value) < 0.001f) {
                return candidate;
            }
        }
        return value;
    }

    // ---------------------------------------------------------------------------------------------
    // Video quality (+ audio)
    // ---------------------------------------------------------------------------------------------

    private static final String KEY_CHANNEL_TABS = "youtube_channel_tabs";

    /** MEETUBE(issue #470): channel pages show YouTube's tabs, not the TV app's shelves. Off by default. */
    @SuppressWarnings("deprecation")
    public static boolean youTubeChannelTabs(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_CHANNEL_TABS, false);
    }

    @SuppressWarnings("deprecation")
    private static void setYouTubeChannelTabs(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_CHANNEL_TABS, on).apply();
        com.liskovsoft.youtubeapi.browse.v2.BrowseServiceGates.setYouTubeChannelTabs(on);
    }

    private static final String KEY_WEB_HOME = "web_home";

    /** MEETUBE(web-home): signed-in Home from YouTube's web feed (on, the default) or the TV app's shelves. */
    @SuppressWarnings("deprecation")
    public static boolean webHome(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_WEB_HOME, true);
    }

    @SuppressWarnings("deprecation")
    private static void setWebHome(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_WEB_HOME, on).apply();
        com.liskovsoft.youtubeapi.browse.v2.BrowseServiceGates.setWebHome(on);
    }

    private static final String KEY_BACKGROUND_PLAY = "background_play";

    /** MEETUBE(issue #469): leaving the app (or swiping it away) keeps the sound going. On by default. */
    @SuppressWarnings("deprecation")
    public static boolean backgroundPlay(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_BACKGROUND_PLAY, true);
    }

    @SuppressWarnings("deprecation")
    private static void setBackgroundPlay(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_BACKGROUND_PLAY, on).apply();
    }

    /**
     * MEETUBE(smooth shorts): one switch for Shorts' lightest look. It turns off what redraws work on
     * every frame of a short - Ambient mode on Shorts (copies and blurs video frames), the glass behind
     * its buttons (blurs the moving video under each one) and the faded top and bottom (one more pass
     * over the whole picture: Sharp top and bottom instead). Off puts back what those were before.
     */
    private static final String SMOOTH_PREFS = "meetube_shorts_smooth";

    static boolean smoothShorts(Context context) {
        return context.getSharedPreferences(SMOOTH_PREFS, Context.MODE_PRIVATE).getBoolean("on", false);
    }

    static void setSmoothShorts(Context context, boolean on) {
        android.content.SharedPreferences saved = context.getSharedPreferences(SMOOTH_PREFS, Context.MODE_PRIVATE);
        if (on == saved.getBoolean("on", false)) {
            return;
        }
        if (on) {
            android.content.SharedPreferences.Editor edit = saved.edit().clear().putBoolean("on", true)
                    .putBoolean("ambient", AmbientGlow.isOnShorts(context))
                    .putBoolean("sharp_ends", AmbientGlow.isShortsSharpEnds(context));
            for (java.util.Map.Entry<String, Boolean> glass
                    : com.newtube.mobile.ui.common.Glass.shortsGlass(context).entrySet()) {
                edit.putBoolean("glass:" + glass.getKey(), glass.getValue());
            }
            edit.apply();
            AmbientGlow.setOnShorts(context, false);
            AmbientGlow.setShortsSharpEnds(context, true);
            com.newtube.mobile.ui.common.Glass.setAllBubbles(context, true, false);
        } else {
            AmbientGlow.setOnShorts(context, saved.getBoolean("ambient", AmbientGlow.isOnShorts(context)));
            AmbientGlow.setShortsSharpEnds(context, saved.getBoolean("sharp_ends", false));
            java.util.Map<String, Boolean> glass = new java.util.HashMap<>();
            for (java.util.Map.Entry<String, ?> entry : saved.getAll().entrySet()) {
                if (entry.getKey().startsWith("glass:") && entry.getValue() instanceof Boolean) {
                    glass.put(entry.getKey().substring(6), (Boolean) entry.getValue());
                }
            }
            com.newtube.mobile.ui.common.Glass.setShortsGlass(context, glass);
            saved.edit().clear().apply();
        }
    }

    /** The key from #438's one switch, PiP and background together: its value is Shorts' PiP now. */
    private static final String KEY_SHORTS_PIP = "shorts_pip_background";
    private static final String KEY_SHORTS_BACKGROUND = "shorts_background";

    /** MEETUBE(issue #438): Shorts may float in PiP. On by default. */
    @SuppressWarnings("deprecation")
    private static final String KEY_SHORTS_EDGE = "shorts_edge_to_edge";

    public static boolean shortsEdgeToEdge(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_SHORTS_EDGE, false);
    }

    private static void setShortsEdgeToEdge(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_SHORTS_EDGE, on).apply();
    }

    public static boolean shortsPip(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_SHORTS_PIP, true);
    }

    @SuppressWarnings("deprecation")
    private static void setShortsPip(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_SHORTS_PIP, on).apply();
    }

    /**
     * MEETUBE(issue #499): Shorts' own background play: leaving or locking keeps the sound, and the
     * headphones' Audio only carries into Shorts. Off by default: a short pauses, as it always did.
     */
    @SuppressWarnings("deprecation")
    public static boolean shortsBackground(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_SHORTS_BACKGROUND, false);
    }

    @SuppressWarnings("deprecation")
    private static void setShortsBackground(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_SHORTS_BACKGROUND, on).apply();
    }

    private static final String KEY_SEEK_KEEP_PLAYING = "seek_keep_playing";

    /** MEETUBE(issue #439): dragging the seek bar keeps the video playing; it jumps on release. Off by default. */
    @SuppressWarnings("deprecation")
    public static boolean keepPlayingWhileSeeking(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_SEEK_KEEP_PLAYING, false);
    }

    @SuppressWarnings("deprecation")
    private static void setKeepPlayingWhileSeeking(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_SEEK_KEEP_PLAYING, on).apply();
    }

    /** MEETUBE(issue #599): what the fullscreen info shows, its look, and its place on a small video. */
    static SettingsPages.Page fullscreenInfo(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(infoToggle(context, R.string.mobile_settings_fullscreen_info,
                context.getString(R.string.mobile_settings_fullscreen_info_summary), InfoPill.ON));
        rows.add(whenInfo(context, SettingsRow.custom(context.getString(R.string.mobile_settings_info_place),
                (parent, page) -> InfoPill.preview(parent.getContext()))));
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_segment_show)));
        rows.add(whenInfo(context, infoToggle(context, R.string.mobile_settings_info_time, null, InfoPill.TIME)));
        rows.add(whenInfo(context, infoToggle(context, R.string.mobile_settings_info_battery, null, InfoPill.BATTERY)));
        rows.add(whenInfo(context, infoToggle(context, R.string.mobile_settings_info_clock, null, InfoPill.CLOCK)));
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_customize_look)));
        rows.add(whenInfo(context, infoToggle(context, R.string.mobile_settings_info_icons, null, InfoPill.ICONS)));
        rows.add(whenInfo(context, infoToggle(context, R.string.mobile_settings_info_background, null, InfoPill.BACKGROUND)));
        rows.add(whenInfo(context, infoToggle(context, R.string.mobile_settings_info_stacked, null, InfoPill.STACKED)));
        SettingsRow.Choice<Integer> size = SettingsRow.choice(context.getString(R.string.mobile_settings_caption_size));
        for (int percent : new int[] {75, 100, 125, 150, 200}) {
            size.option(percent + "%", percent);
        }
        rows.add(whenInfo(context, size.bind(() -> InfoPill.size(context), percent -> InfoPill.setSize(context, percent))));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_fullscreen_info), rows);
    }

    private static SettingsRow infoToggle(Context context, int title, @Nullable CharSequence summary, String key) {
        return SettingsRow.toggle(context.getString(title), summary,
                () -> InfoPill.is(context, key), on -> InfoPill.set(context, key, on));
    }

    private static SettingsRow whenInfo(Context context, SettingsRow row) {
        return row.enabledWhen(() -> InfoPill.is(context, InfoPill.ON));
    }

    private static final String KEY_SEEK_PREVIEW_QUALITY = "seek_preview_quality";
    private static final String KEY_SEEK_PREVIEW_QUALITY_SHORTS = "seek_preview_quality_shorts";

    /**
     * MEETUBE(issue #491): the drag's frames load at this height (0 = the video's own quality). 720p
     * by default; Shorts have their own, the Short's quality: most of it is loaded already.
     */
    @SuppressWarnings("deprecation")
    public static int seekPreviewQuality(Context context, boolean shorts) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getInt(shorts ? KEY_SEEK_PREVIEW_QUALITY_SHORTS : KEY_SEEK_PREVIEW_QUALITY, shorts ? 0 : 720);
    }

    @SuppressWarnings("deprecation")
    private static void setSeekPreviewQuality(Context context, boolean shorts, int height) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putInt(shorts ? KEY_SEEK_PREVIEW_QUALITY_SHORTS : KEY_SEEK_PREVIEW_QUALITY, height).apply();
    }

    private static SettingsRow seekPreviewRow(Context context, boolean shorts) {
        String usual = context.getString(R.string.mobile_settings_seek_preview_quality_default);
        return SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_seek_preview_quality))
                .option("360p", 360)
                .option("480p", 480)
                .option("720p", shorts ? null : usual, 720)
                .option("1080p", 1080)
                .option(context.getString(R.string.mobile_settings_seek_preview_quality_same), shorts ? usual : null, 0)
                .bind(() -> seekPreviewQuality(context, shorts), height -> setSeekPreviewQuality(context, shorts, height));
    }

    private static final String KEY_FORMAT_INFO = "quality_format_info";

    /** MEETUBE(issue #455): the Quality menu shows each rung's codec and bitrate. Off by default. */
    @SuppressWarnings("deprecation")
    public static boolean showFormatInfo(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_FORMAT_INFO, false);
    }

    @SuppressWarnings("deprecation")
    private static void setShowFormatInfo(Context context, boolean show) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean(KEY_FORMAT_INFO, show).apply();
    }

    static SettingsPages.Page quality(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        PlayerTweaksData tweaks = PlayerTweaksData.instance(context);

        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_quality_intro)));
        rows.add(defaultQuality(context, QUALITY_WIFI));
        rows.add(defaultQuality(context, QUALITY_MOBILE));
        rows.add(defaultQuality(context, QUALITY_SHORTS));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_force_quality),
                context.getString(R.string.mobile_settings_force_quality_summary),
                () -> com.newtube.mobile.player.Media3TrackAdapter.isForceQuality(context),
                force -> com.newtube.mobile.player.Media3TrackAdapter.setForceQuality(context, force)));
        // MEETUBE(issue #501): for playing and for downloads.
        SettingsRow.Choice<Integer> codec = SettingsRow.choice(context.getString(R.string.mobile_settings_codec));
        codec.option(context.getString(R.string.mobile_settings_codec_auto), context.getString(R.string.mobile_settings_codec_auto_desc), com.newtube.mobile.player.VideoCodec.AUTO);
        codec.option("AV1", context.getString(R.string.mobile_settings_codec_av1_desc), com.newtube.mobile.player.VideoCodec.AV1);
        codec.option("VP9", context.getString(R.string.mobile_settings_codec_vp9_desc), com.newtube.mobile.player.VideoCodec.VP9);
        codec.option("H.264", context.getString(R.string.mobile_settings_codec_h264_desc), com.newtube.mobile.player.VideoCodec.H264);
        rows.add(codec.bind(() -> com.newtube.mobile.player.VideoCodec.get(context),
                value -> com.newtube.mobile.player.VideoCodec.set(context, value)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_format_info),
                context.getString(R.string.mobile_settings_format_info_summary),
                () -> showFormatInfo(context), show -> setShowFormatInfo(context, show)));
        // MEETUBE(issue #35): only where the screen can show it.
        if (com.newtube.mobile.player.Media3PlayerController.isHdrDisplay(context)) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_hdr),
                    context.getString(R.string.mobile_settings_hdr_summary),
                    tweaks::isHdrEnabled, enabled -> {
                        tweaks.setHdrEnabled(enabled);
                        com.newtube.mobile.player.Media3PlayerController.applyHdrSetting(context);
                    }));
        }

        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_quality_data_saver_note)));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_quality), rows);
    }

    // MEETUBE(issue #177): the audio rows have their own page next to Video quality.
    static SettingsPages.Page audio(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        PlayerTweaksData tweaks = PlayerTweaksData.instance(context);

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_loudness),
                context.getString(R.string.mobile_settings_loudness_summary),
                tweaks::isPlayerAutoVolumeEnabled, tweaks::setPlayerAutoVolumeEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_volume_boost),
                context.getString(R.string.mobile_settings_volume_boost_summary),
                () -> AudioPreferences.isVolumeBoostEnabled(context),
                enabled -> AudioPreferences.setVolumeBoostEnabled(context, enabled)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_stable_volume),
                context.getString(R.string.mobile_settings_stable_volume_summary),
                () -> AudioPreferences.isStableVolumeEnabled(context),
                enabled -> AudioPreferences.setStableVolumeEnabled(context, enabled)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_dolby),
                context.getString(AudioPreferences.decodesDolby() ? R.string.mobile_settings_dolby_summary
                        : R.string.mobile_settings_dolby_summary_none),
                () -> AudioPreferences.decodesDolby() && AudioPreferences.isDolbyEnabled(context),
                enabled -> AudioPreferences.setDolbyEnabled(context, enabled))
                .enabledWhen(AudioPreferences::decodesDolby)); // greyed out: this phone has no Dolby decoder
        // Spatial sound on videos, the same sound MeeTune's songs get, with its own pick.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.meetune_spatial))
                .option(context.getString(R.string.mobile_menu_off),
                        context.getString(R.string.mobile_settings_spatial_off_desc), com.newtube.mobile.ui.meetune.MeeTuneSpatial.OFF)
                .option(context.getString(R.string.meetune_spatial_light),
                        context.getString(R.string.meetune_spatial_light_summary), com.newtube.mobile.ui.meetune.MeeTuneSpatial.LIGHT)
                .option(context.getString(R.string.meetune_spatial_strong),
                        context.getString(R.string.meetune_spatial_strong_summary), com.newtube.mobile.ui.meetune.MeeTuneSpatial.STRONG)
                .option(context.getString(R.string.meetune_spatial_cinema),
                        context.getString(R.string.meetune_spatial_cinema_summary), com.newtube.mobile.ui.meetune.MeeTuneSpatial.CINEMA)
                .option(context.getString(R.string.meetune_spatial_wide),
                        context.getString(R.string.meetune_spatial_wide_summary), com.newtube.mobile.ui.meetune.MeeTuneSpatial.WIDE)
                .bind(() -> AudioPreferences.getSpatialLevel(context),
                        level -> AudioPreferences.setSpatialLevel(context, level)));
        // MEETUBE(issue #256): which track a dubbed video starts on; a pick in the player still wins.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_audio_language))
                .option(context.getString(R.string.mobile_settings_audio_language_original),
                        context.getString(R.string.mobile_settings_audio_language_original_desc),
                        AudioPreferences.LANGUAGE_ORIGINAL)
                .option(context.getString(R.string.mobile_settings_audio_language_app),
                        context.getString(R.string.mobile_settings_audio_language_app_desc),
                        AudioPreferences.LANGUAGE_APP)
                .option(context.getString(R.string.mobile_settings_audio_language_system),
                        context.getString(R.string.mobile_settings_audio_language_system_desc),
                        AudioPreferences.LANGUAGE_SYSTEM)
                .bind(() -> AudioPreferences.getAudioLanguageMode(context),
                        mode -> AudioPreferences.setAudioLanguageMode(context, mode)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_auto_dubs),
                context.getString(R.string.mobile_settings_auto_dubs_summary),
                () -> AudioPreferences.isAutoDubAllowed(context),
                allowed -> AudioPreferences.setAutoDubAllowed(context, allowed))
                .enabledWhen(() -> AudioPreferences.getAudioLanguageMode(context) != AudioPreferences.LANGUAGE_ORIGINAL));
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_equalizer),
                () -> EqualizerSheet.summary(context), EqualizerSheet::show));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_audio_quality), rows);
    }

    /** "Auto (up to 1080p)" or the cap the user picked, for the Video quality row on the top level. */
    static CharSequence qualitySummary(Context context) {
        CharSequence wifi = defaultQuality(context, QUALITY_WIFI).summaryText();
        if (PlayerData.instance(context).getCellularVideoFormat() == null) {
            return wifi != null ? wifi : "";
        }
        return context.getString(R.string.mobile_settings_quality_both, wifi,
                defaultQuality(context, QUALITY_MOBILE).summaryText());
    }

    private static final String QUALITY_AUTO = "auto";
    private static final String QUALITY_OTHER = "other";
    private static final String QUALITY_SAME = "same";
    /** Which default a quality row sets. */
    private static final int QUALITY_WIFI = 0;
    private static final int QUALITY_MOBILE = 1;
    private static final int QUALITY_SHORTS = 2;

    /**
     * YouTube-style quality choice: Auto plus one cap per resolution. Each cap is a preset (a
     * ceiling the automatic selection stays under, 60 fps where the phone decodes it); the exact
     * codec presets are the player quality sheet's full list. A preset picked there shows
     * here under its own name.
     */
    private static SettingsRow defaultQuality(Context context, int which) {
        PlayerData playerData = PlayerData.instance(context);
        // MEETUBE(quality-network): one row for Wi-Fi, one for mobile data ("Same as Wi-Fi" = none),
        // MEETUBE(shorts-quality): and one for Shorts, Auto (up to 1080p) at first (issue #26).
        FormatItem current = which == QUALITY_MOBILE ? playerData.getCellularVideoFormat()
                : which == QUALITY_SHORTS ? playerData.getShortsVideoFormat() : playerData.getWifiVideoFormat();
        SettingsRow.Pick<FormatItem> store = format -> {
            if (playerData.isLegacyCodecsForced()) {
                playerData.setLegacyCodecsForced(false); // same as setFormat below
            }
            if (which == QUALITY_MOBILE) {
                playerData.setCellularVideoFormat(format);
            } else if (which == QUALITY_SHORTS) {
                playerData.setShortsVideoFormat(format);
            } else {
                playerData.setWifiVideoFormat(format);
            }
        };
        FormatItem auto = playerData.getDefaultVideoFormat();
        int autoHeight = auto != null && auto.getHeight() > 0 ? auto.getHeight() : 1080;

        List<VideoPreset> caps = new ArrayList<>();
        for (int height : new int[] {2160, 1440, 1080, 720, 480, 360, 240, 144}) {
            if (height == autoHeight) {
                continue; // Auto is that cap already
            }
            VideoPreset preset = bestPreset(height);
            if (preset != null) {
                caps.add(preset);
            }
        }

        SettingsRow.Choice<String> choice = SettingsRow.choice(context.getString(
                which == QUALITY_MOBILE ? R.string.mobile_settings_quality_mobile
                        : which == QUALITY_SHORTS ? R.string.mobile_settings_quality_shorts
                        : R.string.mobile_settings_quality_wifi));
        String currentKey;
        if (which == QUALITY_MOBILE) {
            choice.option(context.getString(R.string.mobile_settings_quality_same), QUALITY_SAME);
        }
        choice.option(context.getString(R.string.mobile_settings_quality_auto, autoHeight),
                context.getString(R.string.mobile_settings_quality_auto_desc), QUALITY_AUTO);
        if (which == QUALITY_MOBILE && current == null) {
            currentKey = QUALITY_SAME;
        } else {
            currentKey = current == null || !current.isPreset() ? QUALITY_AUTO : null;
        }
        for (VideoPreset preset : caps) {
            int height = preset.getHeight();
            String description = height > autoHeight ? context.getString(R.string.mobile_settings_quality_more_data)
                    : height <= 480 ? context.getString(R.string.mobile_settings_quality_data_saver)
                    : context.getString(R.string.mobile_settings_quality_less_data);
            choice.option(context.getString(R.string.mobile_settings_quality_up_to, resolutionName(height)), description, preset.name);
            if (currentKey == null && preset.format.equals(current)) {
                currentKey = preset.name;
            }
        }
        if (currentKey == null) {
            // A preset chosen in the player's full list (another codec or frame rate): show it by name.
            choice.option(presetLabel(presetName(current)), QUALITY_OTHER);
            currentKey = QUALITY_OTHER;
        }
        String selected = currentKey;
        return choice.bind(() -> selected, key -> {
            if (QUALITY_SAME.equals(key)) {
                playerData.setCellularVideoFormat(null);
            } else if (QUALITY_AUTO.equals(key)) {
                store.pick(playerData.getDefaultVideoFormat());
            } else if (!QUALITY_OTHER.equals(key)) {
                for (VideoPreset preset : caps) {
                    if (preset.name.equals(key)) {
                        store.pick(preset.format);
                    }
                }
            }
        });
    }

    /** The phone's best preset at a height: 60 fps first, then VP9 > AV1 > AVC, SDR only. */
    private static VideoPreset bestPreset(int height) {
        VideoPreset best = null;
        int bestScore = -1;
        for (VideoPreset preset : AppDataSourceManager.instance().getVideoPresets()) {
            if (preset.getHeight() != height || preset.name.contains("hdr") || !Utils.isPresetSupported(preset)) {
                continue;
            }
            int score = (preset.name.contains("60fps") ? 10 : 0)
                    + (preset.isVP9Preset() ? 3 : preset.isAV1Preset() ? 2 : 1);
            if (score > bestScore) {
                bestScore = score;
                best = preset;
            }
        }
        return best;
    }

    private static String resolutionName(int height) {
        return height == 2160 ? "4K (2160p)" : height == 1440 ? "1440p" : height + "p";
    }

    private static String presetName(FormatItem format) {
        if (format != null) {
            for (VideoPreset preset : AppDataSourceManager.instance().getVideoPresets()) {
                if (preset.format.equals(format)) {
                    return preset.name;
                }
            }
        }
        return format != null ? format.getHeight() + "p" : "";
    }

    /** "(4K) 2160p    60fps    vp9+hdr" -> "2160p60 · VP9 HDR". */
    static String presetLabel(String name) {
        String resolution = "";
        String fps = "";
        String codec = "";
        for (String token : name.trim().split("\\s+")) {
            if (token.endsWith("p") && Character.isDigit(token.charAt(0))) {
                resolution = token;
            } else if (token.endsWith("fps")) {
                fps = token.substring(0, token.length() - 3);
            } else if (!token.startsWith("(")) {
                codec = token;
            }
        }
        String codecLabel = codec.replace("av01", "AV1").replace("vp9", "VP9").replace("avc", "H.264").replace("+hdr", " HDR");
        return String.format(Locale.US, "%s%s · %s", resolution, fps, codecLabel);
    }

    // ---------------------------------------------------------------------------------------------
    // Captions
    // ---------------------------------------------------------------------------------------------

    /** MEETUBE(dual captions): YouTube's translation of the captions as a second line, to learn by. */
    private static SettingsRow dualCaptions(Context context) {
        return languageChoice(context, R.string.mobile_settings_caption_second, R.string.mobile_settings_caption_second_off)
                .bind(() -> com.newtube.mobile.ui.playback.DualCaptions.language(context),
                        code -> com.newtube.mobile.ui.playback.DualCaptions.setLanguage(context, code));
    }

    /** MEETUBE(#596): captions always in one language, whatever the video's default. */
    private static SettingsRow captionLanguage(Context context) {
        return languageChoice(context, R.string.mobile_settings_caption_language, R.string.mobile_settings_caption_language_last)
                .bind(() -> com.newtube.mobile.player.Media3TrackAdapter.captionLanguage(context),
                        code -> com.newtube.mobile.player.Media3TrackAdapter.setCaptionLanguage(context, code));
    }

    /** A caption language picker: "" first (titled {@code none}), then the languages A to Z. */
    private static SettingsRow.Choice<String> languageChoice(Context context, int title, int none) {
        SettingsRow.Choice<String> choice = SettingsRow.<String>choice(context.getString(title))
                .option(context.getString(none), "");
        java.util.List<String[]> languages = new java.util.ArrayList<>();
        for (String code : new String[] {"en", "hi", "te", "ta", "kn", "ml", "mr", "bn", "gu", "pa", "ur", "ar",
                "es", "fr", "de", "it", "pt", "ru", "uk", "pl", "nl", "ro", "tr", "fa", "iw", "ja", "ko",
                "zh-Hans", "zh-Hant", "vi", "id", "th"}) {
            java.util.Locale locale = java.util.Locale.forLanguageTag(code);
            String name = locale.getDisplayName();
            String own = locale.getDisplayName(locale);
            languages.add(new String[] {name.substring(0, 1).toUpperCase() + name.substring(1),
                    own.equalsIgnoreCase(name) ? null : own, code});
        }
        java.util.Collections.sort(languages, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        for (String[] language : languages) {
            choice.option(language[0], language[1], language[2]);
        }
        return choice;
    }

    static SettingsPages.Page captions(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        PlayerData playerData = PlayerData.instance(context);

        rows.add(SettingsRow.fromRadio(AppDialogUtil.createSubtitleStylesCategory(context),
                context.getString(R.string.mobile_settings_caption_style)));
        rows.add(SettingsRow.fromRadio(AppDialogUtil.createSubtitleSizeCategory(context),
                context.getString(R.string.mobile_settings_caption_size)));
        rows.add(SettingsRow.fromRadio(AppDialogUtil.createSubtitlePositionCategory(context),
                context.getString(R.string.mobile_settings_caption_position)));
        rows.add(captionLanguage(context));
        rows.add(dualCaptions(context));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_caption_shorts),
                context.getString(R.string.mobile_settings_caption_shorts_summary),
                () -> com.newtube.mobile.player.Media3TrackAdapter.isShortsCaptions(context),
                on -> com.newtube.mobile.player.Media3TrackAdapter.setShortsCaptions(context, on)));

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_caption_per_channel),
                context.getString(R.string.mobile_settings_caption_per_channel_summary),
                playerData::isSubtitlesPerChannelEnabled, playerData::setSubtitlesPerChannelEnabled));

        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_caption_system),
                context.getString(R.string.mobile_settings_caption_system_summary),
                page -> {
                    try {
                        page.startActivity(new Intent(Settings.ACTION_CAPTIONING_SETTINGS));
                    } catch (RuntimeException e) {
                        MobileSnackbar.show(context, R.string.mobile_settings_unavailable);
                    }
                }));

        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_captions_note)));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_captions), rows);
    }

    // ---------------------------------------------------------------------------------------------
    // SponsorBlock
    // ---------------------------------------------------------------------------------------------

    static SettingsPages.Page sponsorBlock(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        SponsorBlockData data = SponsorBlockData.instance(context);

        rows.add(SettingsRow.toggle(context.getString(R.string.content_block_provider),
                context.getString(R.string.mobile_settings_sponsorblock_summary),
                data::isSponsorBlockEnabled, data::setSponsorBlockEnabled));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_sponsorblock_segments)));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_segment_modes_note)));
        for (String category : data.getAllCategories()) {
            if (SEGMENT_HIGHLIGHT.equals(category)) {
                continue;
            }
            rows.add(segmentModes(context, data, category).enabledWhen(data::isSponsorBlockEnabled));
        }

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_more)));
        rows.add(SettingsRow.fromRadio(AppDialogUtil.createIgnoreShortSegmentsCategory(context),
                context.getString(R.string.mobile_settings_segment_min)).enabledWhen(data::isSponsorBlockEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_segment_once),
                context.getString(R.string.mobile_settings_segment_once_summary),
                data::isDontSkipSegmentAgainEnabled, data::setDontSkipSegmentAgainEnabled).enabledWhen(data::isSponsorBlockEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_segment_alt_server),
                context.getString(R.string.mobile_settings_segment_alt_server_summary),
                data::isAltServerEnabled, data::enableAltServer).enabledWhen(data::isSponsorBlockEnabled));
        rows.add(link(context, R.string.content_block_status, R.string.content_block_status_url));
        rows.add(link(context, R.string.about_sponsorblock, R.string.content_block_provider_url));

        return new SettingsPages.Page(context.getString(R.string.content_block_provider), rows);
    }

    static CharSequence sponsorBlockSummary(Context context) {
        return context.getString(SponsorBlockData.instance(context).isSponsorBlockEnabled()
                ? R.string.mobile_settings_sponsorblock_on : R.string.mobile_settings_off);
    }

    /**
     * MEETUBE(sponsorblock modes): one row per kind of part - its name, then Skip / Ask / Show / Off
     * side by side. Show = only its mark on the seek bar; Off = no mark, no skip. Skip and Ask mark it
     * too. Picking Skip keeps a "skip without a word" choice made before (the old list had both).
     */
    private static SettingsRow segmentModes(Context context, SponsorBlockData data, String category) {
        CharSequence title = segmentTitle(context, data, category);
        return SettingsRow.custom(title, (parent, page) -> {
            LinearLayout root = Tiles.column(parent.getContext());
            Tiles.heading(root, title);
            LinearLayout modes = new LinearLayout(parent.getContext());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(context, 8);
            root.addView(modes, params);
            int[] labels = {R.string.mobile_settings_segment_skip, R.string.mobile_settings_segment_ask_short,
                    R.string.mobile_settings_segment_show, R.string.mobile_settings_off};
            for (int i = 0; i < labels.length; i++) {
                TextView mode = new TextView(parent.getContext());
                mode.setText(labels[i]);
                mode.setGravity(Gravity.CENTER);
                mode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                mode.setPadding(0, dp(context, 8), 0, dp(context, 8));
                int index = i;
                mode.setOnClickListener(v -> {
                    setSegmentMode(data, category, index);
                    paintModes(modes, index);
                });
                modes.addView(mode, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            paintModes(modes, segmentMode(data, category));
            return root;
        });
    }

    private static int segmentMode(SponsorBlockData data, String category) {
        int action = data.getAction(category);
        if (action == SponsorBlockData.ACTION_SKIP_ONLY || action == SponsorBlockData.ACTION_SKIP_WITH_TOAST) {
            return 0;
        }
        if (action == SponsorBlockData.ACTION_SHOW_DIALOG) {
            return 1;
        }
        return data.isColorMarkerEnabled(category) ? 2 : 3;
    }

    private static void setSegmentMode(SponsorBlockData data, String category, int mode) {
        int action = data.getAction(category);
        boolean skipping = action == SponsorBlockData.ACTION_SKIP_ONLY || action == SponsorBlockData.ACTION_SKIP_WITH_TOAST;
        data.setAction(category, mode == 0 ? (skipping ? action : SponsorBlockData.ACTION_SKIP_WITH_TOAST)
                : mode == 1 ? SponsorBlockData.ACTION_SHOW_DIALOG : SponsorBlockData.ACTION_DO_NOTHING);
        if (mode == 3) {
            data.disableColorMarker(category);
        } else {
            data.enableColorMarker(category);
        }
    }

    /** The picked mode on a rounded pill, full colour; the rest quieter. */
    private static void paintModes(LinearLayout modes, int picked) {
        Context context = modes.getContext();
        for (int i = 0; i < modes.getChildCount(); i++) {
            TextView mode = (TextView) modes.getChildAt(i);
            boolean on = i == picked;
            mode.setSelected(on);
            mode.setTextColor(ContextCompat.getColor(context,
                    on ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
            if (on) {
                android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
                pill.setCornerRadius(dp(context, 12));
                pill.setColor(ContextCompat.getColor(context, R.color.mobile_color_pill));
                mode.setBackground(pill);
            } else {
                mode.setBackground(null);
            }
        }
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** "● Sponsor", the dot in the segment's seek-bar colour. */
    private static CharSequence segmentTitle(Context context, SponsorBlockData data, String category) {
        SpannableStringBuilder title = new SpannableStringBuilder("●  ");
        title.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, data.getColorRes(category))),
                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.append(context.getString(data.getLocalizedRes(category)));
        return title;
    }

    private static SettingsRow link(Context context, int titleRes, int urlRes) {
        String url = context.getString(urlRes);
        return SettingsRow.action(context.getString(titleRes), url.replace("https://", ""),
                page -> Utils.openLinkExt(page.requireContext(), url));
    }

    // ---------------------------------------------------------------------------------------------
    // DeArrow
    // ---------------------------------------------------------------------------------------------

    static SettingsPages.Page deArrow(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        DeArrowData data = DeArrowData.instance(context);

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_dearrow_titles),
                context.getString(R.string.mobile_settings_dearrow_titles_summary),
                // NEWTUBE(#45): no longer turns Original titles off - both can be on; DeArrow's
                // title wins and the original title covers videos DeArrow has none for.
                data::isReplaceTitlesEnabled, data::setReplaceTitlesEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_dearrow_thumbnails),
                context.getString(R.string.mobile_settings_dearrow_thumbnails_summary),
                data::isReplaceThumbnailsEnabled, data::setReplaceThumbnailsEnabled));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_dearrow_note)));
        rows.add(link(context, R.string.content_block_status, R.string.content_block_status_url));
        rows.add(link(context, R.string.about_dearrow, R.string.dearrow_provider_url));

        return new SettingsPages.Page(context.getString(R.string.dearrow_provider), rows);
    }

    static CharSequence deArrowSummary(Context context) {
        DeArrowData data = DeArrowData.instance(context);
        boolean titles = data.isReplaceTitlesEnabled();
        boolean thumbnails = data.isReplaceThumbnailsEnabled();
        return context.getString(titles && thumbnails ? R.string.mobile_settings_dearrow_both
                : titles ? R.string.mobile_settings_dearrow_titles_only
                : thumbnails ? R.string.mobile_settings_dearrow_thumbnails_only
                : R.string.mobile_settings_off);
    }

    // ---------------------------------------------------------------------------------------------
    // Advanced
    // ---------------------------------------------------------------------------------------------

    private static void editGeminiKey(SettingsPageFragment page) {
        Context context = page.requireContext();
        android.widget.EditText field = new android.widget.EditText(context);
        field.setSingleLine(true);
        field.setHint(R.string.mobile_ask_key_hint);
        field.setText(com.newtube.mobile.ui.playback.AskSheet.key(context));
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        android.widget.FrameLayout box = new android.widget.FrameLayout(context);
        int pad = Math.round(20 * context.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(field);
        page.showDialog(new com.google.android.material.dialog.MaterialAlertDialogBuilder(page.requireActivity(), R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_settings_gemini_key)
                .setView(box)
                .setPositiveButton(R.string.mobile_settings_gemini_key_save, (d, w) -> {
                    com.newtube.mobile.ui.playback.AskSheet.setKey(context, field.getText().toString());
                    if (page.isAdded()) page.rebuild();
                })
                .setNeutralButton(R.string.mobile_settings_gemini_key_clear, (d, w) -> {
                    com.newtube.mobile.ui.playback.AskSheet.setKey(context, "");
                    if (page.isAdded()) page.rebuild();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }

    static SettingsPages.Page advanced(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        PlayerData playerData = PlayerData.instance(context);
        PlayerTweaksData tweaks = PlayerTweaksData.instance(context);
        GeneralData generalData = GeneralData.instance(context);
        NetworkData networkData = NetworkData.instance(context);
        MediaServiceData serviceData = MediaServiceData.instance();

        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_advanced_note)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_streaming)));
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_buffer))
                .option(context.getString(R.string.video_buffer_size_low), context.getString(R.string.mobile_settings_buffer_low_desc), PlayerData.BUFFER_LOW)
                .option(context.getString(R.string.video_buffer_size_med), context.getString(R.string.mobile_settings_buffer_med_desc), PlayerData.BUFFER_MEDIUM)
                .option(context.getString(R.string.video_buffer_size_high), context.getString(R.string.mobile_settings_buffer_high_desc), PlayerData.BUFFER_HIGH)
                .option(context.getString(R.string.video_buffer_size_highest), context.getString(R.string.mobile_settings_buffer_highest_desc), PlayerData.BUFFER_HIGHEST)
                .bind(playerData::getVideoBufferType, type -> playerData.setVideoBufferTypeByUser(context, type)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_stall_quality),
                context.getString(R.string.mobile_settings_stall_quality_summary),
                () -> !tweaks.isNetworkErrorFixingDisabled(), on -> tweaks.setNetworkErrorFixingDisabled(!on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_high_bitrate),
                context.getString(R.string.mobile_settings_high_bitrate_summary),
                tweaks::isHighBitrateFormatsEnabled, tweaks::setHighBitrateFormatsEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_sabr),
                context.getString(R.string.mobile_settings_sabr_summary),
                () -> SabrSourcePreference.isPreferred(context), on -> SabrSourcePreference.setPreferred(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_legacy_codecs),
                context.getString(R.string.mobile_settings_legacy_codecs_summary),
                playerData::isLegacyCodecsForced, playerData::setLegacyCodecsForced));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_live)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_live_edge),
                context.getString(R.string.mobile_settings_live_edge_summary),
                tweaks::isBufferOnStreamsDisabled, tweaks::setBufferOnStreamsDisabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_live_hls),
                context.getString(R.string.mobile_settings_live_hls_summary),
                tweaks::isHlsStreamsForced, tweaks::setHlsStreamsForced));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_player)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_controls_on_next),
                context.getString(R.string.mobile_settings_controls_on_next_summary),
                tweaks::isPlayerUiOnNextEnabled, tweaks::setPlayerUiOnNextEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_list_queue),
                context.getString(R.string.mobile_settings_list_queue_summary),
                tweaks::isSectionPlaylistEnabled, tweaks::setSectionPlaylistEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_queue_mode),
                context.getString(R.string.mobile_settings_queue_mode_summary),
                tweaks::isQueueRespectsPlaybackMode, tweaks::setQueueRespectsPlaybackMode));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_chapter_popup),
                context.getString(R.string.mobile_settings_chapter_popup_summary),
                tweaks::isChapterNotificationEnabled, tweaks::setChapterNotificationEnabled));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_network)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_proxy),
                context.getString(R.string.mobile_settings_proxy_summary),
                generalData::isProxyEnabled, on -> {
                    // Proxy with authentication is supported only by OkHttp (as in General settings).
                    tweaks.setPlayerDataSource(on ? PlayerTweaksData.PLAYER_DATA_SOURCE_OKHTTP : PlayerTweaksData.PLAYER_DATA_SOURCE_CRONET);
                    generalData.setProxyEnabled(on);
                    new WebProxyDialog(context).enable(on);
                    OkHttpManager.unhold();
                }));
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_dns))
                .option(context.getString(R.string.mobile_settings_dns_ipv4), context.getString(R.string.mobile_settings_dns_ipv4_desc), PlayerTweaksData.DNS_TYPE_IPV4)
                .option(context.getString(R.string.mobile_settings_dns_system), PlayerTweaksData.DNS_TYPE_SYSTEM)
                .option(context.getString(R.string.mobile_settings_dns_google), PlayerTweaksData.DNS_TYPE_GOOGLE)
                .option(context.getString(R.string.mobile_settings_dns_cloudflare), PlayerTweaksData.DNS_TYPE_CLOUDFLARE)
                .option(context.getString(R.string.mobile_settings_dns_quad9), PlayerTweaksData.DNS_TYPE_QUAD9)
                .bind(tweaks::getPreferredDnsType, tweaks::setPreferredDnsType).needsRestart());
        // Upstream's "Internet censorship" switch (ByeByeDPI and the like): not a TV leftover.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_conscrypt),
                context.getString(R.string.mobile_settings_conscrypt_summary),
                networkData::isConscryptEnabled, networkData::setConscryptEnabled).needsRestart());

        // From the TV's Account settings dialog, the one of its three rows the phone has a use for.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_accounts)));
        rows.add(SettingsRow.action(context.getString(R.string.mobile_web_signin_setting), null,
                page -> {
                    android.app.Activity activity = page.requireActivity();
                    if (WebSignInState.isSignedIn(activity)) {
                        WebSignInSheet.pickAccount(activity, page::rebuild,
                                () -> activity.startActivity(WebSignInSheet.addAccountIntent(activity)));
                    } else {
                        WebSignInSheet.manage(activity, page::rebuild);
                    }
                }).summary(() -> WebSignInState.isSignedIn(context)
                ? context.getString(R.string.mobile_web_signin_signed_as,
                        WebSignInState.accountName(context))
                : context.getString(R.string.mobile_web_signin_optional)));
        AppPrefs prefs = AppPrefs.instance(context);
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_multi_profiles),
                context.getString(R.string.mobile_settings_multi_profiles_summary),
                prefs::isMultiProfilesEnabled, on -> {
                    prefs.enableMultiProfiles(on);
                    BrowsePresenter.instance(context).updateSections();
                }).needsRestart());

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_feeds)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_legacy_feeds),
                context.getString(R.string.mobile_settings_legacy_feeds_summary),
                serviceData::isLegacyUIEnabled, serviceData::setLegacyUIEnabled));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_channel_tabs),
                context.getString(R.string.mobile_settings_channel_tabs_summary),
                () -> youTubeChannelTabs(context), on -> setYouTubeChannelTabs(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_web_home),
                context.getString(R.string.mobile_settings_web_home_summary),
                () -> webHome(context), on -> setWebHome(context, on)).needsRestart());

        // MEETUBE(ask): the key Ask about this video sends to Gemini.
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_gemini_key),
                () -> context.getString(com.newtube.mobile.ui.playback.AskSheet.key(context).isEmpty()
                        ? R.string.mobile_settings_gemini_key_unset : R.string.mobile_settings_gemini_key_set),
                PlayerPages::editGeminiKey));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_shake_report),
                context.getString(R.string.mobile_settings_shake_report_summary),
                () -> com.newtube.mobile.ui.common.ShakeReport.isOn(context),
                on -> com.newtube.mobile.ui.common.ShakeReport.setOn(context, on)));

        // MEETUBE(parts off): MeeTune and Shorts can each go away entirely.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_parts)));
        rows.add(SettingsRow.toggle(context.getString(R.string.meetune_name),
                context.getString(R.string.mobile_settings_meetune_on_summary),
                () -> !com.newtube.mobile.ui.meetune.MeeTune.off(context),
                on -> com.newtube.mobile.ui.meetune.MeeTune.setOff(context, !on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.header_shorts),
                context.getString(R.string.mobile_settings_shorts_on_summary),
                () -> !com.newtube.mobile.ui.common.ShortsFilter.off(context),
                on -> com.newtube.mobile.ui.common.ShortsFilter.setOff(context, !on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_music_videos), // issue #482
                context.getString(R.string.mobile_settings_music_videos_on_summary),
                () -> !com.newtube.mobile.PhoneOnlyPrefs.hidesMusic(context),
                on -> com.newtube.mobile.PhoneOnlyPrefs.setHidesMusic(context, !on)));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_advanced), rows);
    }
}
