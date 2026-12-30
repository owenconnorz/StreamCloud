package com.newtube.mobile.ui.streamcloudmusic;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.audiofx.AudioEffect;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.AccentCard;
import com.newtube.mobile.ui.common.GlassChipTrack;
import com.newtube.mobile.ui.common.GlassSlider;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.settings.Tiles;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.NavLens;
import com.newtube.mobile.ui.common.StreamCloudThemeAttributes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * StreamCloud Music settings and its equalizer, as pages of its own screen,
 * drawn in StreamCloud Music's settings look: the same row, header and note layouts on glass cards.
 * A page is one view that builds itself again when a value changes what it shows.
 */
final class StreamCloudMusicSettings {
    static final int SETTINGS = 1;
    static final int EQUALIZER = 2;
    static final int CUSTOMIZE = 3;
    // The top page's sections, each its own page like StreamCloud Music's settings.
    static final int SOUND = 4;
    static final int STREAMING = 6;
    static final int CANVAS = 7;
    static final int HISTORY = 8;
    static final int LIBRARY = 9;
    static final int DOWNLOADS = 10;
    static final int CAR = 11;
    static final int ADD_ONS = 12;
    static final int WIDGETS = 13;
    // Customization's own pages, grouped by topic.
    static final int CUSTOMIZE_PLAYER = 14;
    static final int CUSTOMIZE_BRAND = 15;
    static final int CUSTOMIZE_HOME = 16;
    static final int CUSTOMIZE_EFFECTS = 17;

    interface Host {
        /** Pushes the page {@code which}. */
        void open(int which);
    }

    private final Activity mActivity;
    private final Host mHost;
    private final int mWhich;
    private final LayoutInflater mInflater;
    private final LinearLayout mRoot;

    private StreamCloudMusicSettings(Activity activity, int which, Host host) {
        mActivity = activity;
        mWhich = which;
        mHost = host;
        mInflater = LayoutInflater.from(activity);
        mRoot = new LinearLayout(activity);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mRoot.setPadding(0, 0, 0, dp(24));
    }

    static View page(Activity activity, int which, Host host) {
        StreamCloudMusicSettings page = new StreamCloudMusicSettings(activity, which, host);
        page.build();
        if (which == DOWNLOADS) page.watchOfflineStatus();
        return page.mRoot;
    }

    /** Smart Offline's sync runs in the background: show its result once it lands. */
    private void watchOfflineStatus() {
        android.content.SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
            if ("offline_status".equals(key)) mRoot.post(this::rebuild);
        };
        mRoot.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                StreamCloudMusic.prefs(mActivity).registerOnSharedPreferenceChangeListener(listener);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                StreamCloudMusic.prefs(mActivity).unregisterOnSharedPreferenceChangeListener(listener);
            }
        });
    }

    static String title(Context context, int which) {
        switch (which) {
            case EQUALIZER: return context.getString(R.string.streamcloud_music_equalizer);
            case CUSTOMIZE: return context.getString(R.string.streamcloud_music_set_customize);
            case SOUND: return context.getString(R.string.streamcloud_music_set_sound_playback);
            case STREAMING: return context.getString(R.string.streamcloud_music_set_stream);
            case CANVAS: return context.getString(R.string.streamcloud_music_set_canvas);
            case HISTORY: return context.getString(R.string.streamcloud_music_history);
            case LIBRARY: return context.getString(R.string.streamcloud_music_set_library);
            case DOWNLOADS: return context.getString(R.string.header_downloads);
            case CAR: return context.getString(R.string.streamcloud_music_set_car);
            case ADD_ONS: return context.getString(R.string.streamcloud_music_set_addons);
            case WIDGETS: return context.getString(R.string.streamcloud_music_set_widgets);
            case CUSTOMIZE_PLAYER: return context.getString(R.string.streamcloud_music_cust_player);
            case CUSTOMIZE_BRAND: return context.getString(R.string.streamcloud_music_cust_brand);
            case CUSTOMIZE_HOME: return context.getString(R.string.streamcloud_music_cust_home);
            case CUSTOMIZE_EFFECTS: return context.getString(R.string.streamcloud_music_cust_effects);
            default: return context.getString(R.string.streamcloud_music_settings_label);
        }
    }

    private void rebuild() {
        mRoot.removeAllViews();
        mLastHeader = null;
        build();
    }

    private void build() {
        switch (mWhich) {
            case EQUALIZER: equalizer(); break;
            case CUSTOMIZE: customize(); break;
            case SOUND: sound(); break;
            case STREAMING: streaming(); break;
            case CANVAS: canvas(); break;
            case HISTORY: history(); break;
            case LIBRARY: library(); break;
            case DOWNLOADS: downloads(); break;
            case CAR: car(); break;
            case ADD_ONS: addOns(); break;
            case WIDGETS: widgets(); break;
            case CUSTOMIZE_PLAYER: customizePlayer(); break;
            case CUSTOMIZE_BRAND: customizeBrand(); break;
            case CUSTOMIZE_HOME: customizeHome(); break;
            case CUSTOMIZE_EFFECTS: customizeEffects(); break;
            default: settings(); break;
        }
    }

    // ------------------------------------------------------------------------------ pages

    /** The top page: a row per section (names only), each opening its own page. */
    private void settings() {
        // Accounts live in Home's corner menu.
        header(R.string.mobile_settings_group_app);
        LinearLayout card = card();
        section(card, R.drawable.ic_settings_customize, CUSTOMIZE);
        section(card, R.drawable.ic_streamcloud_music_history, HISTORY);
        if (mActivity instanceof StreamCloudMusicActivity) section(card, R.drawable.ic_settings_backup, LIBRARY);
        section(card, R.drawable.ic_nav_downloads_outline, DOWNLOADS);
        section(card, R.drawable.ic_settings_customize, WIDGETS);

        header(R.string.streamcloud_music_set_group_music);
        card = card();
        section(card, R.drawable.ic_settings_audio, SOUND);
        section(card, R.drawable.ic_settings_quality, STREAMING);
        section(card, R.drawable.ic_streamcloud_music_video, CANVAS);

        header(R.string.mobile_settings_group_other);
        card = card();
        section(card, R.drawable.ic_mobile_car, CAR);
        section(card, R.drawable.ic_streamcloud_music_addon, ADD_ONS);

        // The way back to YouTube, as its settings end with "Music →".
        mRoot.addView(StreamCloudMusic.switchLink(mActivity, getString(R.string.streamcloud_music_link_streamcloud),
                v -> StreamCloudMusic.leave(mActivity)));
    }

    /**
     * STREAMCLOUD MUSIC(widgets): how see-through the Music widgets are, on the real pill over a wallpaper-like
     * backdrop that follows the slider; saved (and the placed widgets redrawn) on release.
     */
    private void widgets() {
        header(R.string.mobile_settings_widget_glass);
        LinearLayout card = card();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        TextView value = text(17, R.color.mobile_color_on_surface_secondary);
        card.addView(value);
        android.widget.FrameLayout preview = new android.widget.FrameLayout(mActivity);
        android.graphics.drawable.GradientDrawable wallpaper = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF0B2A5B, 0xFF2F6FB5, 0xFF8FC3E8, 0xFFE07A5F});
        wallpaper.setCornerRadius(dp(20));
        preview.setBackground(wallpaper);
        preview.setClipToOutline(true);
        preview.setPadding(dp(14), dp(14), dp(14), dp(14));
        View pill = mInflater.inflate(R.layout.widget_streamcloud_music_pill, preview, false);
        org.json.JSONObject saved = StreamCloudMusic.resumeState(mActivity);
        ((TextView) pill.findViewById(R.id.streamcloud_music_widget_title)).setText(saved != null ? saved.optString("t")
                : getString(R.string.streamcloud_music_name));
        ((android.widget.ImageView) pill.findViewById(R.id.streamcloud_music_widget_art)).setImageResource(R.drawable.bg_streamcloud_music_widget_art);
        ((android.widget.ImageView) pill.findViewById(R.id.streamcloud_music_widget_shuffle)).setColorFilter(
                androidx.core.content.ContextCompat.getColor(mActivity, StreamCloudMusic.shuffle(mActivity)
                        ? R.color.mobile_color_link : R.color.mobile_color_on_surface));
        android.widget.ImageView glass = pill.findViewById(R.id.streamcloud_music_widget_glass);
        preview.addView(pill, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        previewParams.topMargin = dp(8);
        card.addView(preview, previewParams);
        GlassSlider slider = new GlassSlider(mActivity);
        slider.setMax(100);
        slider.setProgress(StreamCloudMusicWidget.glass(mActivity));
        slider.setContentDescription(getString(R.string.mobile_settings_widget_glass));
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sliderParams.topMargin = dp(6);
        card.addView(slider, sliderParams);
        // Shown as transparency: 100% solid reads 0%.
        Runnable show = () -> {
            value.setText(String.format(Locale.US, "%d%%", 100 - slider.getProgress()));
            glass.setImageAlpha(Math.round(slider.getProgress() * 2.55f));
        };
        show.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser) return;
                if (progress % 5 == 0) Haptics.tick(s);
                show.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                StreamCloudMusicWidget.setGlass(mActivity, s.getProgress());
            }
        });
        note(R.string.streamcloud_music_widgets_note);
    }

    private void section(LinearLayout card, int icon, int which) {
        if (card.getChildCount() > 0) card.addView(divider());
        row(card, icon, title(mActivity, which), null, null, true, v -> mHost.open(which));
    }

    /** Sound, then Playback (crossfade, Automix, volume), then Karaoke when the phone can run it. */
    private void sound() {
        header(R.string.streamcloud_music_eq_sound);
        LinearLayout card = card();
        row(card, R.drawable.ic_player_equalizer, getString(R.string.streamcloud_music_equalizer), summary(), null, true,
                v -> mHost.open(EQUALIZER));
        // STREAMCLOUD MUSIC(issue #262): Spatial sound, for headphones.
        String[] spatial = {getString(R.string.mobile_menu_off), getString(R.string.streamcloud_music_spatial_light),
                getString(R.string.streamcloud_music_spatial_strong), getString(R.string.streamcloud_music_spatial_cinema),
                getString(R.string.streamcloud_music_spatial_wide)};
        String[] spatialNotes = {getString(R.string.streamcloud_music_spatial_off_summary), getString(R.string.streamcloud_music_spatial_light_summary),
                getString(R.string.streamcloud_music_spatial_strong_summary), getString(R.string.streamcloud_music_spatial_cinema_summary),
                getString(R.string.streamcloud_music_spatial_wide_summary)};
        int spatialLevel = StreamCloudMusicSpatial.level(mActivity);
        card.addView(divider());
        row(card, R.drawable.ic_player_volume_up, getString(R.string.streamcloud_music_spatial_sound), spatial[spatialLevel], null, true,
                v -> choose(getString(R.string.streamcloud_music_spatial_sound), spatial, spatialNotes, spatialLevel,
                        picked -> StreamCloudMusicSpatial.setLevel(mActivity, picked)));
        // STREAMCLOUD MUSIC(issue #262): Head tracking, by the phone's own spatial audio (Android 13+).
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            card.addView(divider());
            tip(card, R.drawable.ic_player_headphones, getString(R.string.streamcloud_music_head_tracking),
                    getString(StreamCloudMusicSpatial.systemSpatializes(mActivity, 48_000)
                            ? R.string.streamcloud_music_head_tracking_summary : R.string.streamcloud_music_head_tracking_summary_none),
                    StreamCloudMusicSpatial.headTracking(mActivity), false,
                    v -> StreamCloudMusicSpatial.setHeadTracking(mActivity, !StreamCloudMusicSpatial.headTracking(mActivity)));
        }
        // StreamCloud Music's headphone correction (AutoEq): one pick for both, it already runs on songs.
        card.addView(divider());
        String headphone = com.newtube.mobile.player.HeadphoneEq.name(mActivity);
        if (headphone.isEmpty()) {
            tip(card, R.drawable.ic_player_headphones, getString(R.string.mobile_settings_autoeq),
                    getString(R.string.mobile_settings_autoeq_summary), null, true,
                    v -> com.newtube.mobile.ui.settings.HeadphonePicker.show(mActivity, this::rebuild));
        } else {
            row(card, R.drawable.ic_player_headphones, getString(R.string.mobile_settings_autoeq), headphone, null, true,
                    v -> com.newtube.mobile.ui.settings.HeadphonePicker.show(mActivity, this::rebuild));
        }
        // No Dolby row (like Prism): YouTube Music songs are stereo only, so the phone's own Dolby engine
        // does it, on the session AudioEffects announces. The YouTube tab's Dolby-track switch stays in video settings.
        // Bit-perfect USB DAC output: Android 14+ only, greyed out below.
        card.addView(divider());
        boolean bitPerfect = StreamCloudMusicBitPerfect.supported();
        View usb = tip(card, R.drawable.ic_player_headphones, getString(R.string.streamcloud_music_bit_perfect),
                getString(bitPerfect ? R.string.streamcloud_music_bit_perfect_summary : R.string.streamcloud_music_bit_perfect_summary_none),
                StreamCloudMusicBitPerfect.isEnabled(mActivity), false,
                v -> StreamCloudMusicBitPerfect.setEnabled(mActivity, !StreamCloudMusicBitPerfect.isEnabled(mActivity)));
        if (!bitPerfect) {
            usb.setEnabled(false);
            usb.setClickable(false);
            usb.setAlpha(0.38f);
            usb.findViewById(R.id.settings_row_switch).setEnabled(false);
        }
        // Loudness: songs levelled by YouTube's value, or left as recorded. Applies from the next song.
        card.addView(divider());
        tip(card, R.drawable.ic_player_volume_up, getString(R.string.streamcloud_music_loudness),
                getString(R.string.streamcloud_music_loudness_summary), StreamCloudMusic.loudness(mActivity), false,
                v -> StreamCloudMusic.setLoudness(mActivity, !StreamCloudMusic.loudness(mActivity)));
        header(R.string.streamcloud_music_set_playback);
        LinearLayout playback = card();
        tip(playback, R.drawable.ic_player_volume_up, getString(R.string.streamcloud_music_smooth_switch),
                getString(R.string.streamcloud_music_smooth_switch_summary), StreamCloudMusic.smoothSwitch(mActivity), false,
                v -> StreamCloudMusic.setSmoothSwitch(mActivity, !StreamCloudMusic.smoothSwitch(mActivity)));
        playback.addView(divider());
        tip(playback, R.drawable.ic_player_replay, getString(R.string.streamcloud_music_start_over),
                getString(R.string.streamcloud_music_start_over_summary), StreamCloudMusic.startOver(mActivity), false,
                v -> StreamCloudMusic.setStartOver(mActivity, !StreamCloudMusic.startOver(mActivity)));
        playback.addView(divider());
        tip(playback, R.drawable.ic_streamcloud_music_lyrics, getString(R.string.streamcloud_music_word_lyrics),
                getString(R.string.streamcloud_music_word_lyrics_summary), StreamCloudMusic.wordLyrics(mActivity), false,
                v -> StreamCloudMusic.setWordLyrics(mActivity, !StreamCloudMusic.wordLyrics(mActivity)));
        if (android.os.Build.VERSION.SDK_INT >= 29) { // STREAMCLOUD MUSIC(issue #587): Android's own converter, from 10 on
            playback.addView(divider());
            tip(playback, R.drawable.ic_settings_font, getString(R.string.mobile_settings_romanized_lyrics),
                    getString(R.string.mobile_settings_romanized_lyrics_summary), StreamCloudMusic.romanizedLyrics(mActivity), false,
                    v -> StreamCloudMusic.setRomanizedLyrics(mActivity, !StreamCloudMusic.romanizedLyrics(mActivity)));
        }
        // STREAMCLOUD MUSIC(issue #441): the lyrics' font and how the sung line lights.
        String[] fonts = mActivity.getResources().getStringArray(R.array.streamcloud_music_lyrics_fonts);
        int font = Math.min(StreamCloudMusic.lyricsFont(mActivity), fonts.length - 1);
        playback.addView(divider());
        row(playback, R.drawable.ic_settings_font, getString(R.string.streamcloud_music_lyrics_font), fonts[font], null, true,
                v -> choose(getString(R.string.streamcloud_music_lyrics_font), fonts, null, font,
                        picked -> StreamCloudMusic.setLyricsFont(mActivity, picked)));
        String[] motions = mActivity.getResources().getStringArray(R.array.streamcloud_music_lyrics_motions);
        String[] motionNotes = mActivity.getResources().getStringArray(R.array.streamcloud_music_lyrics_motion_notes);
        int motion = Math.min(StreamCloudMusic.lyricsMotion(mActivity), motions.length - 1);
        playback.addView(divider());
        row(playback, R.drawable.ic_streamcloud_music_lyrics, getString(R.string.streamcloud_music_lyrics_motion), motions[motion], null, true,
                v -> choose(getString(R.string.streamcloud_music_lyrics_motion), motions, motionNotes, motion,
                        picked -> StreamCloudMusic.setLyricsMotion(mActivity, picked)));
        crossfade();
        karaoke();
    }

    /** A ceiling per network: Wi-Fi, and mobile data (any metered network, a hotspot too). */
    private void streaming() {
        String[] streams = {getString(R.string.streamcloud_music_stream_high), getString(R.string.streamcloud_music_stream_normal),
                getString(R.string.streamcloud_music_stream_low)};
        String[] streamNotes = {getString(R.string.streamcloud_music_stream_high_summary),
                getString(R.string.streamcloud_music_stream_normal_summary), getString(R.string.streamcloud_music_stream_low_summary)};
        LinearLayout card = card();
        int stream = StreamCloudMusic.streamQuality(mActivity);
        row(card, R.drawable.ic_mobile_tune, getString(R.string.streamcloud_music_stream_wifi), streams[stream], null, true,
                v -> choose(getString(R.string.streamcloud_music_set_stream_wifi), streams, streamNotes, stream, picked -> {
                    StreamCloudMusic.setStreamQuality(mActivity, picked);
                    com.newtube.mobile.ui.playback.MiniPlayerBridge.applyMusicQuality(); // the playing song too
                }));
        int mobileStream = StreamCloudMusic.mobileStreamQuality(mActivity);
        card.addView(divider());
        row(card, R.drawable.ic_mobile_tune, getString(R.string.streamcloud_music_stream_mobile), streams[mobileStream], null, true,
                v -> choose(getString(R.string.streamcloud_music_set_stream_mobile), streams, streamNotes, mobileStream, picked -> {
                    StreamCloudMusic.setMobileStreamQuality(mActivity, picked);
                    com.newtube.mobile.ui.playback.MiniPlayerBridge.applyMusicQuality();
                }));
        note(R.string.streamcloud_music_stream_note);
    }

    /** Issue #305: History shared with YouTube Music (both ways) while signed in, or kept on the phone. */
    private void history() {
        LinearLayout card = card();
        tip(card, R.drawable.ic_streamcloud_music_history, getString(R.string.streamcloud_music_history_sync),
                getString(R.string.streamcloud_music_history_sync_summary), StreamCloudMusic.historySync(mActivity), false,
                v -> StreamCloudMusic.setHistorySync(mActivity, !StreamCloudMusic.historySync(mActivity)));
    }

    /** The library on this phone (no account): out to a file and back. */
    private void library() {
        if (!(mActivity instanceof StreamCloudMusicActivity)) return;
        StreamCloudMusicActivity screen = (StreamCloudMusicActivity) mActivity;
        LinearLayout card = card();
        tip(card, R.drawable.ic_streamcloud_music_share, getString(R.string.streamcloud_music_export),
                getString(R.string.streamcloud_music_export_summary), null, true, v -> screen.exportLibrary());
        card.addView(divider());
        tip(card, R.drawable.ic_streamcloud_music_download, getString(R.string.streamcloud_music_import),
                getString(R.string.streamcloud_music_import_summary), null, true, v -> screen.importLibrary());
        card.addView(divider());
        tip(card, R.drawable.ic_streamcloud_music_card_local, getString(R.string.streamcloud_music_local_folders),
                getString(R.string.streamcloud_music_local_folders_summary), null, true, v -> StreamCloudMusicLocal.pickFolders(mActivity, null));
        note(R.string.streamcloud_music_library_note);
    }

    /** StreamCloud Music's download folder and qualities; a song's own default. */
    private void downloads() {
        LinearLayout card = card();
        if (com.newtube.mobile.downloads.DownloadFolder.isSupported()) {
            row(card, R.drawable.ic_watch_download, getString(R.string.mobile_download_folder_audio),
                    com.newtube.mobile.downloads.DownloadFolder.label(mActivity, true).toString(), null, true, v -> {
                        android.app.Dialog dialog = com.newtube.mobile.downloads.DownloadFolder.showOptions(mActivity, true);
                        if (dialog != null) dialog.setOnDismissListener(d -> mRoot.postDelayed(this::rebuild, 300));
                    });
            card.addView(divider());
        }
        // Songs download as sound only: the two AAC qualities YouTube has for a song.
        int[] values = {com.newtube.mobile.downloads.AutoDownload.AUDIO, com.newtube.mobile.downloads.DownloadPicker.AUDIO_LOW};
        String[] qualityLabels = {getString(R.string.streamcloud_music_stream_high), getString(R.string.streamcloud_music_stream_low)};
        String[] qualityNotes = {getString(R.string.streamcloud_music_download_high_summary), getString(R.string.streamcloud_music_download_low_summary)};
        int quality = StreamCloudMusic.downloadQuality(mActivity) == values[1] ? 1 : 0;
        row(card, R.drawable.ic_mobile_tune, getString(R.string.mobile_settings_download_quality), qualityLabels[quality],
                null, true, v -> choose(getString(R.string.mobile_settings_download_quality), qualityLabels, qualityNotes,
                        quality, picked -> StreamCloudMusic.setDownloadQuality(mActivity, values[picked])));
        card.addView(divider());
        tip(card, R.drawable.ic_streamcloud_music_lyrics, getString(R.string.streamcloud_music_download_lyrics),
                getString(R.string.streamcloud_music_download_lyrics_summary), StreamCloudMusic.downloadLyrics(mActivity), false,
                v -> StreamCloudMusic.setDownloadLyrics(mActivity, !StreamCloudMusic.downloadLyrics(mActivity)));
        note(R.string.streamcloud_music_downloads_note);
        smartOffline();
    }

    /** STREAMCLOUD MUSIC(issue #301): Liked Music and picked playlists and albums, kept downloaded. */
    private void smartOffline() {
        header(R.string.mobile_settings_smart_offline);
        LinearLayout card = card();
        tip(card, R.drawable.ic_nav_downloads_outline, getString(R.string.mobile_settings_smart_offline),
                getString(R.string.streamcloud_music_offline_summary), StreamCloudMusicOffline.enabled(mActivity), false,
                v -> StreamCloudMusicOffline.setEnabled(mActivity, !StreamCloudMusicOffline.enabled(mActivity)));
        card.addView(divider());
        row(card, R.drawable.ic_streamcloud_music_history, getString(R.string.streamcloud_music_liked), null,
                StreamCloudMusicOffline.liked(mActivity), false, v -> StreamCloudMusicOffline.setLiked(mActivity, !StreamCloudMusicOffline.liked(mActivity)));
        card.addView(divider());
        java.util.Map<String, String> sources = StreamCloudMusicOffline.sources(mActivity);
        row(card, R.drawable.ic_settings_backup, getString(R.string.streamcloud_music_offline_sources),
                sources.isEmpty() ? getString(R.string.mobile_settings_auto_none) : android.text.TextUtils.join(", ", sources.values()),
                null, true, v -> pickOfflineSources());
        card.addView(divider());
        int[] limits = StreamCloudMusicOffline.LIMITS_GB;
        String[] limitLabels = new String[limits.length];
        int limit = 0;
        for (int i = 0; i < limits.length; i++) {
            limitLabels[i] = limits[i] == 0 ? getString(R.string.mobile_settings_smart_no_limit) : limits[i] + " GB";
            if (limits[i] == StreamCloudMusicOffline.limitGb(mActivity)) limit = i;
        }
        int current = limit;
        row(card, R.drawable.ic_settings_quality, getString(R.string.mobile_settings_smart_limit), limitLabels[limit], null, true,
                v -> choose(getString(R.string.mobile_settings_smart_limit), limitLabels, null, current, picked -> {
                    StreamCloudMusicOffline.setLimitGb(mActivity, limits[picked]);
                    rebuild();
                }));
        card.addView(divider());
        tip(card, R.drawable.ic_settings_quality, getString(R.string.mobile_settings_smart_mobile_data),
                getString(R.string.mobile_settings_smart_mobile_data_summary), StreamCloudMusicOffline.mobileData(mActivity), false,
                v -> StreamCloudMusicOffline.setMobileData(mActivity, !StreamCloudMusicOffline.mobileData(mActivity)));
        card.addView(divider());
        long[] status = StreamCloudMusicOffline.status(mActivity);
        String kept = status == null ? getString(R.string.streamcloud_music_offline_none)
                : mActivity.getResources().getQuantityString(R.plurals.streamcloud_music_offline_kept, (int) status[0], (int) status[0],
                android.text.format.Formatter.formatShortFileSize(mActivity, status[1]))
                + (status[2] == 1 ? "\n" + getString(R.string.mobile_settings_smart_limited) : "");
        row(card, R.drawable.ic_watch_download, getString(R.string.streamcloud_music_offline_sync), kept, null, false, v -> {
            StreamCloudMusicOffline.sync(mActivity);
            MobileSnackbar.show(mActivity, R.string.streamcloud_music_offline_syncing);
        });
        note(R.string.streamcloud_music_offline_note);
    }

    /** The account's library playlists and albums, and the phone's playlists, as a list to tick. */
    private void pickOfflineSources() {
        android.content.Context app = mActivity.getApplicationContext();
        new Thread(() -> {
            java.util.Map<String, String> offered = new java.util.LinkedHashMap<>();
            java.util.List<MusicApi.Shelf> shelves = new java.util.ArrayList<>();
            try {
                if (MusicApi.signedIn(app)) shelves.addAll(MusicApi.browse(app, "FEmusic_library_landing", null));
            } catch (Exception e) {
                android.util.Log.w("StreamCloudMusic", "offline sources: " + e);
            }
            shelves.add(StreamCloudMusicLibrary.shelf(app));
            for (MusicApi.Shelf shelf : shelves) {
                for (MusicApi.Item item : shelf.items) {
                    String id = item.browseId;
                    if (id != null && item.title != null && !"VLLM".equals(id)
                            && (id.startsWith("VL") || id.startsWith("MPRE") || StreamCloudMusicLibrary.isPlaylist(id))) {
                        offered.put(id, item.title);
                    }
                }
            }
            mActivity.runOnUiThread(() -> {
                if (mActivity.isFinishing()) return;
                if (offered.isEmpty()) {
                    MobileSnackbar.show(mActivity, R.string.mobile_settings_auto_sign_in);
                    return;
                }
                java.util.Map<String, String> picked = new java.util.LinkedHashMap<>(StreamCloudMusicOffline.sources(mActivity));
                java.util.List<String> ids = new java.util.ArrayList<>(offered.keySet());
                CharSequence[] titles = offered.values().toArray(new CharSequence[0]);
                boolean[] checked = new boolean[ids.size()];
                for (int i = 0; i < ids.size(); i++) checked[i] = picked.containsKey(ids.get(i));
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(mActivity, R.style.MobileAlertDialog_GlassCheck)
                        .setTitle(R.string.streamcloud_music_offline_sources)
                        .setMultiChoiceItems(titles, checked, (dialog, which, on) -> {
                            if (on) picked.put(ids.get(which), titles[which].toString());
                            else picked.remove(ids.get(which));
                        })
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                            StreamCloudMusicOffline.setSources(mActivity, picked);
                            rebuild();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        }, "StreamCloudMusicOffline").start();
    }

    /** Android Auto's own settings; where it's only the system stub (not set up), its Play Store page. */
    private void openAndroidAuto() {
        String aa = "com.google.android.projection.gearhead";
        Intent[] tries = {
                new Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(aa),
                new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + aa)),
                new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + aa))};
        for (Intent intent : tries) {
            try {
                mActivity.startActivity(intent);
                return;
            } catch (android.content.ActivityNotFoundException ignored) {
            }
        }
    }

    /** STREAMCLOUD MUSIC(legacy Android Auto, issue #253): previous car playback settings. */
    private void car() {
        // Sideloaded apps only show in Android Auto once its developer setting "Unknown sources" is on.
        tip(card(), R.drawable.ic_mobile_car, getString(R.string.streamcloud_music_car_show),
                getString(R.string.streamcloud_music_car_show_summary), null, true, v -> openAndroidAuto());
        LinearLayout card = card();
        tip(card, R.drawable.ic_streamcloud_music_autoplay, getString(R.string.streamcloud_music_car_autoplay),
                getString(R.string.streamcloud_music_car_autoplay_summary), CarMusic.autoplay(mActivity), false,
                v -> CarMusic.setAutoplay(mActivity, !CarMusic.autoplay(mActivity)));
        card.addView(divider());
        tip(card, R.drawable.ic_streamcloud_music_lyrics, getString(R.string.streamcloud_music_car_lyrics),
                getString(R.string.streamcloud_music_car_lyrics_summary), CarMusic.lyrics(mActivity), false,
                v -> CarMusic.setLyrics(mActivity, !CarMusic.lyrics(mActivity)));
        note(R.string.streamcloud_music_car_note);
    }

    /** The player's canvas: its sources, and when music-video loops may be fetched (Spotify's is an add-on). */
    private void canvas() {
        LinearLayout card = card();
        tip(card, R.drawable.ic_streamcloud_music_album, getString(R.string.streamcloud_music_canvas_covers),
                getString(R.string.streamcloud_music_canvas_covers_summary), StreamCloudMusicCanvas.covers(mActivity), false,
                v -> StreamCloudMusicCanvas.setCovers(mActivity, !StreamCloudMusicCanvas.covers(mActivity)));
        card.addView(divider());
        boolean loops = StreamCloudMusicCanvas.videoLoops(mActivity);
        tip(card, R.drawable.ic_streamcloud_music_video, getString(R.string.streamcloud_music_canvas_video),
                getString(R.string.streamcloud_music_canvas_video_summary), loops, false, v -> {
                    StreamCloudMusicCanvas.setVideoLoops(mActivity, !loops);
                    rebuild(); // its two rows below come and go with it
                });
        if (loops) {
            card.addView(divider());
            tip(card, R.drawable.ic_mobile_tune, getString(R.string.streamcloud_music_canvas_mobile),
                    getString(R.string.streamcloud_music_canvas_mobile_summary), StreamCloudMusicCanvas.loopsOnMobile(mActivity), false,
                    v -> StreamCloudMusicCanvas.setLoopsOnMobile(mActivity, !StreamCloudMusicCanvas.loopsOnMobile(mActivity)));
            card.addView(divider());
            tip(card, R.drawable.ic_mobile_tune, getString(R.string.streamcloud_music_canvas_light),
                    getString(R.string.streamcloud_music_canvas_light_summary), StreamCloudMusicCanvas.lighter(mActivity), false,
                    v -> StreamCloudMusicCanvas.setLighter(mActivity, !StreamCloudMusicCanvas.lighter(mActivity)));
        }
        card.addView(divider());
        String[] strengths = {getString(R.string.streamcloud_music_pulse_soft), getString(R.string.streamcloud_music_pulse_medium),
                getString(R.string.streamcloud_music_pulse_strong)};
        int strength = StreamCloudMusic.pulseStrength(mActivity);
        row(card, R.drawable.ic_streamcloud_music_pulse, getString(R.string.streamcloud_music_pulse_strength), strengths[strength], null, true,
                v -> choose(getString(R.string.streamcloud_music_pulse_strength), strengths, null, strength,
                        picked -> StreamCloudMusic.setPulseStrength(mActivity, picked)));
        card.addView(divider());
        String[] speeds = {getString(R.string.streamcloud_music_ambient_instant), getString(R.string.streamcloud_music_ambient_fast),
                getString(R.string.streamcloud_music_ambient_normal), getString(R.string.streamcloud_music_ambient_slow)};
        int speed = StreamCloudMusic.ambientSpeed(mActivity);
        row(card, R.drawable.ic_streamcloud_music_ambient, getString(R.string.streamcloud_music_ambient_speed), speeds[speed], null, true,
                v -> choose(getString(R.string.streamcloud_music_ambient_speed), speeds, null, speed,
                        picked -> StreamCloudMusic.setAmbientSpeed(mActivity, picked)));
        note(R.string.streamcloud_music_canvas_note);
    }

    /** Optional services and downloads for StreamCloud Music. */
    private void addOns() {
        LinearLayout card = card();
        boolean signedIn = StreamCloudMusicSpotify.signedIn();
        row(card, R.drawable.ic_streamcloud_music_addon, getString(R.string.streamcloud_music_spotify),
                getString(signedIn ? R.string.streamcloud_music_spotify_linked : R.string.streamcloud_music_spotify_not_linked), null, !signedIn, v -> {
                    if (signedIn) {
                        StreamCloudMusicSpotify.signOut();
                        StreamCloudMusicCanvas.setSpotifyFirst(mActivity, false);
                        rebuild();
                    } else {
                        StreamCloudMusicSpotify.signIn(mActivity, this::rebuild);
                    }
                });
        card.addView(divider());
        boolean spotifyOn = StreamCloudMusicCanvas.spotifyFirst(mActivity) && signedIn;
        tip(card, R.drawable.ic_streamcloud_music_video, getString(R.string.streamcloud_music_canvas_spotify),
                getString(R.string.streamcloud_music_canvas_spotify_summary), spotifyOn, false, v -> {
                    if (spotifyOn) {
                        StreamCloudMusicCanvas.setSpotifyFirst(mActivity, false);
                    } else if (signedIn) {
                        StreamCloudMusicCanvas.setSpotifyFirst(mActivity, true);
                    } else { // on once signed in; backed out of, the switch goes back off
                        StreamCloudMusicSpotify.signIn(mActivity, () -> {
                            StreamCloudMusicCanvas.setSpotifyFirst(mActivity, StreamCloudMusicSpotify.signedIn());
                            rebuild();
                        });
                    }
                });
        card.addView(divider());
        tip(card, R.drawable.ic_player_queue, getString(R.string.streamcloud_music_spotify_import),
                getString(R.string.streamcloud_music_spotify_import_summary), null, true, v -> StreamCloudMusicLibrary.importSpotify(mActivity));
        card.addView(divider());
        // The same Settings page as YouTube's; songs show as "Listening to StreamCloud Music".
        tip(card, R.drawable.ic_streamcloud_music_addon, getString(R.string.discord_status), getString(R.string.discord_show_music_summary),
                null, true, v -> mActivity.startActivity(com.newtube.mobile.ui.settings.MobileSettingsActivity.intent(mActivity,
                        com.newtube.mobile.ui.settings.SettingsPages.DISCORD)));
        note(R.string.streamcloud_music_addons_note);
        sources();
    }

    // StreamCloud Music source add-ons, listed in the order they are used.
    private void sources() {
        header(R.string.streamcloud_music_sources);
        LinearLayout card = card();
        for (StreamCloudMusicAddons.Addon addon : StreamCloudMusicAddons.list(mActivity)) {
            row(card, R.drawable.ic_streamcloud_music_addon, addon.name, sourceSummary(addon), null, true, v -> sourceMenu(v, addon));
            card.addView(divider());
        }
        row(card, R.drawable.ic_mobile_add, getString(R.string.streamcloud_music_source_add),
                getString(R.string.streamcloud_music_source_add_summary), null, true, v -> StreamCloudMusicLibrary.askText(mActivity,
                        getString(R.string.streamcloud_music_source_add), getString(R.string.streamcloud_music_source_hint), null, R.string.streamcloud_music_source_add_button,
                        link -> checkSource(link, null)));
        note(R.string.streamcloud_music_sources_note);
    }

    /** "On", what it gives, and where it is. */
    private String sourceSummary(StreamCloudMusicAddons.Addon addon) {
        List<String> gives = new ArrayList<>();
        if (addon.plays()) gives.add(getString(R.string.streamcloud_music_source_songs));
        if (addon.has("lyrics")) gives.add(getString(R.string.streamcloud_music_source_lyrics));
        if (addon.has("metadata")) gives.add(getString(R.string.streamcloud_music_song_info));
        return getString(addon.on ? R.string.streamcloud_music_source_on : R.string.streamcloud_music_source_off) + " \u2022 "
                + android.text.TextUtils.join(", ", gives) + " \u2022 " + addon.host();
    }

    /** One of the add-on's own settings, as it declares it: a list, a switch, or a box to type in. */
    private void sourceSetting(LinearLayout content, android.widget.PopupWindow popup, List<StreamCloudMusicAddons.Addon> all,
                               StreamCloudMusicAddons.Addon addon, org.json.JSONObject setting) {
        String label = setting.optString("label", setting.optString("key"));
        String value = StreamCloudMusicAddons.value(addon, setting);
        int type = StreamCloudMusicAddons.type(setting);
        Map<String, String> options = StreamCloudMusicAddons.options(setting, "label");
        boolean on = value.matches("(?i)true|1|on|yes");
        String shown = type == StreamCloudMusicAddons.TOGGLE ? getString(on ? R.string.streamcloud_music_source_on : R.string.streamcloud_music_source_off)
                : options.containsKey(value) ? options.get(value) : value;
        java.util.function.Consumer<String> pick = picked -> {
            StreamCloudMusicAddons.pick(addon, setting, picked);
            saveSources(all);
        };
        StreamCloudMusicSongMenu.row(content, R.drawable.ic_mobile_tune, label, shown, () -> {
            popup.dismiss();
            if (type == StreamCloudMusicAddons.TOGGLE) {
                // said back in the words of its own default: 1/0 for an add-on that counts, else true/false
                boolean digits = setting.optString("default").matches("[01]");
                pick.accept(digits ? (on ? "0" : "1") : String.valueOf(!on));
            } else if (type == StreamCloudMusicAddons.SELECT) {
                List<String> values = new ArrayList<>(options.keySet());
                Map<String, String> about = StreamCloudMusicAddons.options(setting, "description");
                boolean described = !new ArrayList<>(about.values()).equals(values); // none given: the values themselves
                choose(label, options.values().toArray(new String[0]), described ? about.values().toArray(new String[0]) : null,
                        values.indexOf(value), picked -> pick.accept(values.get(picked)));
            } else {
                StreamCloudMusicLibrary.askText(mActivity, label, setting.optString("hint", setting.optString("description")), value,
                        R.string.streamcloud_music_source_save, pick);
            }
        });
    }

    private void sourceMenu(View anchor, StreamCloudMusicAddons.Addon addon) {
        List<StreamCloudMusicAddons.Addon> all = new ArrayList<>(StreamCloudMusicAddons.list(mActivity));
        LinearLayout content = new LinearLayout(mActivity);
        android.widget.PopupWindow popup = StreamCloudMusicSongMenu.glassPopup(mActivity, content, 250, 28);
        StreamCloudMusicSongMenu.row(content, R.drawable.ic_streamcloud_music_addon, getString(addon.on ? R.string.streamcloud_music_source_turn_off
                : R.string.streamcloud_music_source_turn_on), null, () -> {
            popup.dismiss();
            addon.on = !addon.on;
            saveSources(all);
        });
        Map<String, String> qualities = StreamCloudMusicAddons.qualities(addon);
        if (qualities.size() > 1) {
            List<String> values = new ArrayList<>(qualities.keySet());
            StreamCloudMusicSongMenu.row(content, R.drawable.ic_player_quality, getString(R.string.streamcloud_music_source_quality), null, () -> {
                popup.dismiss();
                choose(getString(R.string.streamcloud_music_source_quality), qualities.values().toArray(new String[0]), null,
                        Math.max(0, values.indexOf(addon.quality)), picked -> {
                            addon.quality = values.get(picked);
                            StreamCloudMusicAddons.save(mActivity, all);
                        });
            });
        }
        for (org.json.JSONObject setting : StreamCloudMusicAddons.settings(addon)) sourceSetting(content, popup, all, addon, setting);
        if (all.indexOf(addon) > 0) {
            StreamCloudMusicSongMenu.row(content, R.drawable.ic_menu_arrow_up, getString(R.string.streamcloud_music_source_first), null, () -> {
                popup.dismiss();
                all.remove(addon);
                all.add(0, addon);
                saveSources(all);
            });
        }
        StreamCloudMusicSongMenu.row(content, R.drawable.ic_menu_refresh, getString(R.string.streamcloud_music_source_check), null, () -> {
            popup.dismiss();
            checkSource(addon.url, addon);
        });
        StreamCloudMusicSongMenu.row(content, R.drawable.ic_streamcloud_music_delete, getString(R.string.streamcloud_music_source_remove), null, () -> {
            popup.dismiss();
            all.remove(addon);
            saveSources(all);
        });
        StreamCloudMusicSongMenu.place(mActivity, popup, anchor, false);
    }

    private void saveSources(List<StreamCloudMusicAddons.Addon> all) {
        StreamCloudMusicAddons.save(mActivity, all);
        rebuild();
    }

    /** Adds the add-on behind {@code link}, or reads {@code known}'s name and qualities again. */
    private void checkSource(String link, @Nullable StreamCloudMusicAddons.Addon known) {
        MobileSnackbar.show(mActivity, R.string.streamcloud_music_source_checking);
        StreamCloudMusic.run(mActivity, () -> StreamCloudMusicAddons.identify(link), (found, error) -> {
            if (found == null) {
                MobileSnackbar.show(mActivity, error instanceof StreamCloudMusicAddons.Refused
                        ? ((StreamCloudMusicAddons.Refused) error).message : R.string.streamcloud_music_source_unreachable);
                return;
            }
            List<StreamCloudMusicAddons.Addon> all = new ArrayList<>(StreamCloudMusicAddons.list(mActivity));
            StreamCloudMusicAddons.Addon same = known;
            for (StreamCloudMusicAddons.Addon addon : all) if (addon.key.equals(found.key)) same = addon;
            if (same != null) {
                same.name = found.name;
                same.settings = found.settings;
                same.resources = found.resources;
                same.downloads = found.downloads;
            } else {
                all.add(found);
            }
            saveSources(all);
            MobileSnackbar.show(mActivity, same != null ? R.string.streamcloud_music_source_works : R.string.streamcloud_music_source_added);
        });
    }

    private void karaoke() {
        if (KaraokePack.abi(mActivity) == null) return;
        header(R.string.streamcloud_music_karaoke_beta);
        LinearLayout card = card();
        TextView value = new TextView(mActivity);
        View item = tip(card, R.drawable.ic_mobile_mic, getString(R.string.streamcloud_music_karaoke_model),
                getString(R.string.streamcloud_music_karaoke_model_hint), null, false, v -> {
                    switch (KaraokePack.state(mActivity)) {
                        case NOT_DOWNLOADED:
                            StreamCloudMusicSongMenu.downloadKaraoke(mActivity, false);
                            break;
                        case DOWNLOADING:
                            MobileSnackbar.show(mActivity, R.string.streamcloud_music_karaoke_still_downloading);
                            break;
                    }
                });
        // Keep the current value in the usual summary position, with the expandable hint below it.
        TextView hint = item.findViewById(R.id.settings_row_summary);
        LinearLayout labels = (LinearLayout) hint.getParent();
        value.setTextColor(hint.getTextColors());
        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, hint.getTextSize());
        labels.addView(value, labels.indexOfChild(hint),
                new LinearLayout.LayoutParams((LinearLayout.LayoutParams) hint.getLayoutParams()));
        ImageView delete = item.findViewById(R.id.settings_row_chevron);
        delete.setImageResource(R.drawable.ic_streamcloud_music_delete);
        delete.setContentDescription(getString(R.string.streamcloud_music_karaoke_delete_label));
        delete.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        delete.getLayoutParams().width = delete.getLayoutParams().height = dp(48);
        delete.setPadding(dp(14), dp(14), dp(14), dp(14));
        delete.setOnClickListener(v -> StreamCloudMusicSongMenu.glassConfirm(mActivity, null,
                getString(R.string.streamcloud_music_karaoke_delete_message), android.R.string.cancel, R.string.mobile_comments_delete,
                () -> KaraokePack.WORKER.execute(() -> {
                    if (!KaraokePack.delete(mActivity)) karaokeError(R.string.streamcloud_music_karaoke_delete_failed);
                })));
        observeKaraoke(item, () -> refreshKaraokeValue(value, delete));
        note(R.string.streamcloud_music_karaoke_note);
    }

    private void observeKaraoke(View target, Runnable refresh) {
        target.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                KaraokePack.addListener(refresh);
                refresh.run();
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                KaraokePack.removeListener(refresh);
            }
        });
        if (target.isAttachedToWindow()) {
            KaraokePack.addListener(refresh);
            refresh.run();
        }
    }

    private void refreshKaraokeValue(TextView value, View delete) {
        // The transfer may have started in the player or on a previous visit to settings.
        KaraokePack.State state = KaraokePack.state(mActivity);
        delete.setVisibility(state == KaraokePack.State.READY ? View.VISIBLE : View.GONE);
        switch (state) {
            case DOWNLOADING:
                value.setText(mActivity.getString(R.string.streamcloud_music_downloading, KaraokePack.percent()));
                break;
            case READY:
                value.setText(R.string.streamcloud_music_karaoke_downloaded);
                break;
            case NOT_DOWNLOADED:
                value.setText(mActivity.getString(R.string.streamcloud_music_karaoke_not_downloaded,
                        StreamCloudMusicSongMenu.karaokeMb(mActivity)));
                break;
        }
    }

    private void karaokeError(int error) {
        mActivity.runOnUiThread(() -> {
            if (mActivity.isFinishing() || mActivity.isDestroyed()) return;
            MobileSnackbar.show(mActivity, error);
        });
    }

    // ------------------------------------------------------------------------------ hints

    /** The last group header added: a note under its group puts its i there. */
    @Nullable
    private com.newtube.mobile.ui.streamcloudmusic.MeeTuneSettingsHeaderView mLastHeader;

    /** A row whose summary explains it (not a value): the explanation waits behind a small i after its name. */
    private View tip(LinearLayout card, int icon, String title, String hint, @Nullable Boolean checked,
                     boolean chevron, View.OnClickListener onClick) {
        View row = rowNative(card, icon, title, hint, checked, chevron, onClick);
        View summary = row.findViewById(R.id.settings_row_summary);
        summary.setVisibility(View.GONE);
        TextView name = row.findViewById(R.id.settings_row_title);
        name.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        withInfo(name, summary, Gravity.CENTER_VERTICAL, 0);
        return row;
    }

    /**
     * Puts {@code label} in a line with a small i after it; the i opens and closes {@code hint}. The label
     * keeps its place in its parent.
     */
    private void withInfo(TextView label, View hint, int gravity, int bottomMargin) {
        ViewGroup parent = (ViewGroup) label.getParent();
        int index = parent.indexOfChild(label);
        ViewGroup.LayoutParams old = label.getLayoutParams();
        parent.removeView(label);
        LinearLayout line = new LinearLayout(mActivity);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(gravity);
        // Weighted in a line that wraps its content: the label only ever shrinks (wrapping to two lines) when
        // the name is too long, so the i keeps its whole size right after the text.
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        line.addView(label, labelLp);
        ImageView info = new ImageView(mActivity);
        info.setImageResource(R.drawable.ic_streamcloud_music_info);
        info.setContentDescription(getString(R.string.streamcloud_music_hints));
        info.setPadding(dp(5), dp(5), dp(5), dp(5));
        info.setMinimumWidth(dp(26));
        tintInfo(mActivity, info, false);
        glow(info, false, false);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        infoLp.setMarginStart(dp(4));
        infoLp.bottomMargin = bottomMargin;
        line.addView(info, infoLp);
        info.setOnClickListener(v -> toggleHint(info, hint));
        parent.addView(line, index, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (old instanceof LinearLayout.LayoutParams && ((LinearLayout.LayoutParams) old).weight > 0) {
            // the label filled its row (Volume: the face and the % at the end): a spacer keeps them there
            parent.addView(new View(mActivity), index + 1, new LinearLayout.LayoutParams(0, 1, ((LinearLayout.LayoutParams) old).weight));
        }
    }

    /** The i in the accent while its hint shows, plain otherwise. */
    static void tintInfo(Activity a, ImageView info, boolean on) {
        TypedValue accent = new TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.colorAccent, accent, true);
        info.setImageTintList(android.content.res.ColorStateList.valueOf(on ? accent.data
                : ContextCompat.getColor(a, R.color.mobile_color_on_surface_secondary)));
    }

    /**
     * The i's glass glow: a soft accent light inside a faint glass ring, in place of a press ripple.
     * {@code pulse} (a tap) flares it and lets it fade out.
     */
    static void glow(ImageView info, boolean on, boolean pulse) {
        android.content.Context c = info.getContext();
        android.graphics.drawable.GradientDrawable glow;
        if (info.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
            glow = (android.graphics.drawable.GradientDrawable) info.getBackground();
        } else {
            TypedValue accent = new TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.colorAccent, accent, true);
            int a = accent.data & 0xFFFFFF;
            float density = c.getResources().getDisplayMetrics().density;
            glow = new android.graphics.drawable.GradientDrawable();
            glow.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            glow.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
            glow.setGradientRadius(13 * density);
            glow.setColors(new int[] {0x66000000 | a, 0x2E000000 | a, 0x00000000 | a}); // fades to nothing: no edge to cut
            glow.setAlpha(0);
            info.setBackground(glow);
        }
        Object old = info.getTag(R.id.settings_row_icon);
        if (old instanceof android.animation.ValueAnimator) {
            ((android.animation.ValueAnimator) old).cancel();
        }
        int rest = 0; // a flash on tap only: the open i shows by its colour
        if (!pulse) {
            glow.setAlpha(rest);
            return;
        }
        android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofInt(glow.getAlpha(), 255, rest);
        anim.setDuration(620);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        anim.addUpdateListener(v -> glow.setAlpha((int) v.getAnimatedValue()));
        info.setTag(R.id.settings_row_icon, anim);
        anim.start();
    }

    /**
     * One hint in or out: the i spins over and takes the accent, its card makes room smoothly and the
     * hint drops in from just above (out: it fades up, then the card closes).
     */
    private void toggleHint(ImageView info, View hint) {
        boolean on = hint.getVisibility() != View.VISIBLE;
        Haptics.click(info);
        info.animate().rotationBy(on ? 360f : -360f).scaleX(on ? 1.15f : 1f).scaleY(on ? 1.15f : 1f).setDuration(480)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
        tintInfo(mActivity, info, on);
        glow(info, on, true);
        android.transition.ChangeBounds bounds = new android.transition.ChangeBounds();
        bounds.setDuration(300);
        bounds.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        if (on) {
            android.transition.TransitionManager.beginDelayedTransition(mRoot, bounds);
            hint.setVisibility(View.VISIBLE);
            hint.setAlpha(0f);
            hint.setTranslationY(-dp(10));
            hint.animate().alpha(1f).translationY(0f).setStartDelay(90).setDuration(300)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        } else {
            hint.animate().alpha(0f).translationY(-dp(6)).setStartDelay(0).setDuration(140).withEndAction(() -> {
                android.transition.TransitionManager.beginDelayedTransition(mRoot, bounds);
                hint.setVisibility(View.GONE);
                hint.setTranslationY(0f);
            }).start();
        }
    }

    /** StreamCloud Music's choice sheet (a radio list in a frosted bottom sheet); a pick rebuilds the page. */
    private void choose(String title, String[] labels, @Nullable String[] notes, int current,
                        java.util.function.IntConsumer onPick) {
        com.google.android.material.bottomsheet.BottomSheetDialog sheet = Haptics.watch(
                new com.google.android.material.bottomsheet.BottomSheetDialog(mActivity));
        View content = mInflater.inflate(R.layout.sheet_mobile_speed, null);
        ((TextView) content.findViewById(R.id.speed_sheet_title)).setText(title);
        content.findViewById(R.id.speed_sheet_more).setVisibility(View.GONE);
        ViewGroup list = content.findViewById(R.id.speed_sheet_list);
        for (int i = 0; i < labels.length; i++) {
            View view = mInflater.inflate(R.layout.item_mobile_settings_choice, list, false);
            ((android.widget.RadioButton) view.findViewById(R.id.settings_choice_radio)).setChecked(i == current);
            ((TextView) view.findViewById(R.id.settings_choice_label)).setText(labels[i]);
            TextView description = view.findViewById(R.id.settings_choice_description);
            description.setText(notes != null ? notes[i] : null);
            description.setVisibility(notes != null ? View.VISIBLE : View.GONE);
            view.findViewById(R.id.settings_choice_icon).setVisibility(View.GONE);
            int which = i;
            view.setOnClickListener(v -> {
                sheet.dismiss();
                if (which == current) return;
                onPick.accept(which);
                rebuild();
            });
            list.addView(view);
        }
        sheet.setContentView(content);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    /**
     * Customization is split into one page per topic instead of one long list, each a row
     * with what it holds under its name.
     */
    private void customize() {
        LinearLayout card = card();
        topic(card, R.drawable.ic_streamcloud_music_play, CUSTOMIZE_PLAYER, R.string.streamcloud_music_cust_player_summary);
        topic(card, R.drawable.ic_settings_font, CUSTOMIZE_BRAND, R.string.streamcloud_music_cust_brand_summary);
        topic(card, R.drawable.ic_nav_home_outline, CUSTOMIZE_HOME, R.string.streamcloud_music_cust_home_summary);
        topic(card, R.drawable.ic_settings_customize, CUSTOMIZE_EFFECTS, R.string.streamcloud_music_cust_effects_summary);
    }

    private void topic(LinearLayout card, int icon, int which, int summary) {
        if (card.getChildCount() > 0) card.addView(divider());
        row(card, icon, title(mActivity, which), getString(summary), null, true, v -> mHost.open(which));
    }

    /** The player: its style (a picture of each), then what it shows. */
    private void customizePlayer() {
        header(R.string.streamcloud_music_player_style);
        playerStyle();
        header(R.string.streamcloud_music_cust_player_shows);
        LinearLayout card = card();
        pictured(Tiles.MT_BEST_PART, rowNative(card, 0, getString(R.string.streamcloud_music_best_part_pill), getString(R.string.streamcloud_music_best_part_pill_summary),
                StreamCloudMusic.bestPart(mActivity), false, v -> StreamCloudMusic.setBestPart(mActivity, !StreamCloudMusic.bestPart(mActivity))),
                () -> StreamCloudMusic.bestPart(mActivity));
        pictured(Tiles.MT_LYRICS_LINE, rowNative(card, 0, getString(R.string.streamcloud_music_lyrics_line), getString(R.string.streamcloud_music_lyrics_line_summary),
                StreamCloudMusic.lyricsLine(mActivity), false, v -> StreamCloudMusic.setLyricsLine(mActivity, !StreamCloudMusic.lyricsLine(mActivity))),
                () -> StreamCloudMusic.lyricsLine(mActivity));
        pictured(Tiles.MT_LYRICS_HINT, rowNative(card, 0, getString(R.string.streamcloud_music_lyrics_hint), getString(R.string.streamcloud_music_lyrics_hint_summary),
                StreamCloudMusic.lyricsHint(mActivity), false, v -> StreamCloudMusic.setLyricsHint(mActivity, !StreamCloudMusic.lyricsHint(mActivity))),
                () -> StreamCloudMusic.lyricsHint(mActivity));
        // STREAMCLOUD MUSIC(issue #402): the player's volume and audio quality pill, off for good.
        pictured(Tiles.MT_VOLUME, rowNative(card, 0, getString(R.string.streamcloud_music_player_volume), getString(R.string.streamcloud_music_player_volume_summary),
                StreamCloudMusic.playerVolume(mActivity), false, v -> StreamCloudMusic.setPlayerVolume(mActivity, !StreamCloudMusic.playerVolume(mActivity))),
                () -> StreamCloudMusic.playerVolume(mActivity));
        pictured(Tiles.MT_FORMAT, rowNative(card, 0, getString(R.string.streamcloud_music_player_format), getString(R.string.streamcloud_music_player_format_summary),
                StreamCloudMusic.playerFormat(mActivity), false, v -> StreamCloudMusic.setPlayerFormat(mActivity, !StreamCloudMusic.playerFormat(mActivity))),
                () -> StreamCloudMusic.playerFormat(mActivity));
        pictured(Tiles.MT_COMMENTS, rowNative(card, 0, getString(R.string.streamcloud_music_player_comments), getString(R.string.streamcloud_music_player_comments_summary),
                StreamCloudMusic.playerComments(mActivity), false,
                v -> StreamCloudMusic.setPlayerComments(mActivity, !StreamCloudMusic.playerComments(mActivity))),
                () -> StreamCloudMusic.playerComments(mActivity));
        seekThumb(card);
        LinearLayout minimizeCard = card();
        row(minimizeCard, R.drawable.ic_player_minimize,
                getString(R.string.streamcloud_music_swipe_down_anywhere),
                getString(R.string.streamcloud_music_swipe_down_anywhere_summary),
                StreamCloudMusic.swipeDownAnywhereToMinimize(mActivity), false,
                v -> StreamCloudMusic.setSwipeDownAnywhereToMinimize(mActivity,
                        !StreamCloudMusic.swipeDownAnywhereToMinimize(mActivity)));
        // The bottom row's buttons, a switch each; the picture lights the one it is.
        header(R.string.streamcloud_music_cust_player_buttons);
        card = card();
        int[] buttonTitles = {R.string.streamcloud_music_button_mode, R.string.streamcloud_music_button_lyrics, R.string.streamcloud_music_button_cast,
                R.string.streamcloud_music_button_queue, R.string.streamcloud_music_button_comments};
        for (int i = 0; i < StreamCloudMusic.PLAYER_BUTTONS.length; i++) {
            String name = StreamCloudMusic.PLAYER_BUTTONS[i];
            pictured(Tiles.MT_BUTTON_MODE + i, rowNative(card, 0, getString(buttonTitles[i]),
                    i == 4 ? getString(R.string.streamcloud_music_player_comments_button_summary) : getString(R.string.streamcloud_music_button_summary),
                    StreamCloudMusic.playerButton(mActivity, name), false,
                    v -> StreamCloudMusic.setPlayerButton(mActivity, name, !StreamCloudMusic.playerButton(mActivity, name))),
                    () -> StreamCloudMusic.playerButton(mActivity, name));
        }
    }

    /** STREAMCLOUD MUSIC(seek thumb): the song bar's dot, or a picture picked for Music alone. */
    private void seekThumb(LinearLayout card) {
        java.util.function.BooleanSupplier on = () -> com.newtube.mobile.ui.playback.SeekThumb.type(mActivity, true)
                == com.newtube.mobile.ui.playback.SeekThumb.PICTURE;
        View row = rowNative(card, 0, getString(R.string.mobile_settings_seek_thumb),
                getString(R.string.mobile_settings_seek_thumb_picture_desc), on.getAsBoolean(), false,
                v -> com.newtube.mobile.ui.playback.SeekThumb.setType(mActivity, on.getAsBoolean()
                        ? com.newtube.mobile.ui.playback.SeekThumb.DOT : com.newtube.mobile.ui.playback.SeekThumb.PICTURE, true));
        pictured(Tiles.SEEK_PICTURE, row, on);
        // The picker is a screen of its own: back from it, picked or cancelled, the switch says what the bar has.
        android.view.ViewTreeObserver.OnWindowFocusChangeListener back = focus -> {
            if (!focus) return;
            ((CompoundButton) row.findViewById(R.id.settings_row_switch)).setChecked(on.getAsBoolean());
            ((Runnable) row.getTag(R.id.settings_row_icon)).run();
        };
        row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnWindowFocusChangeListener(back);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnWindowFocusChangeListener(back);
            }
        });
    }

    /** StreamCloud Music's name on Home: shown or not, its label, font and opacity; then the app's font. */
    private void customizeBrand() {
        LinearLayout card = card();
        pictured(Tiles.BRAND_NAME, rowNative(card, 0, getString(R.string.streamcloud_music_set_brand_name), getString(R.string.streamcloud_music_set_brand_name_summary),
                StreamCloudMusic.brandName(mActivity), false, v -> StreamCloudMusic.setBrandName(mActivity, !StreamCloudMusic.brandName(mActivity))),
                () -> StreamCloudMusic.brandName(mActivity));
        row(card, R.drawable.ic_menu_edit, getString(R.string.mobile_settings_brand_label),
                com.newtube.mobile.ui.common.BrandLabel.summary(mActivity, StreamCloudMusic.brandLabel(mActivity)), null, true,
                v -> com.newtube.mobile.ui.common.BrandLabel.ask(mActivity, StreamCloudMusic.brandLabel(mActivity),
                        getString(R.string.streamcloud_music_name), label -> {
                            StreamCloudMusic.setBrandLabel(mActivity, label);
                            rebuild();
                        }));
        card.addView(com.newtube.mobile.ui.common.BrandLabel.preview(mActivity, "streamcloud_music",
                StreamCloudMusic.brandLabel(mActivity), R.drawable.ic_streamcloud_music));
        row(card, R.drawable.ic_settings_font, getString(R.string.mobile_settings_brand_font),
                com.newtube.mobile.ui.common.BrandLabel.fontName(mActivity, "streamcloud_music"), null, true,
                v -> com.newtube.mobile.ui.common.BrandLabel.askFont(mActivity, "streamcloud_music", this::rebuild));
        row(card, R.drawable.ic_settings_font, getString(R.string.mobile_settings_brand_opacity),
                com.newtube.mobile.ui.common.BrandLabel.opacityName(mActivity, "streamcloud_music"), null, true,
                v -> com.newtube.mobile.ui.common.BrandLabel.askOpacity(mActivity, "streamcloud_music", this::rebuild));
        if (com.newtube.mobile.ui.common.AppFont.isSupported()) {
            header(R.string.mobile_settings_font);
            fonts();
        }
    }

    /** Home's Speed dial, StreamCloud Music's own home screen icon, and the song bar's heart. */
    private void customizeHome() {
        LinearLayout card = card();
        // STREAMCLOUD MUSIC(issue #264): Home's "Listen again" as Speed dial; off keeps Home as it was.
        pictured(Tiles.MT_SPEED_DIAL, rowNative(card, 0, getString(R.string.streamcloud_music_speed_dial), getString(R.string.streamcloud_music_speed_dial_summary),
                StreamCloudMusic.speedDial(mActivity), false, v -> StreamCloudMusic.setSpeedDial(mActivity, !StreamCloudMusic.speedDial(mActivity))),
                () -> StreamCloudMusic.speedDial(mActivity));
        row(card, R.drawable.ic_streamcloud_music_history,
                getString(R.string.streamcloud_music_forgotten_favourites),
                getString(R.string.streamcloud_music_forgotten_favourites_summary),
                StreamCloudMusic.forgottenFavourites(mActivity), false,
                v -> StreamCloudMusic.setForgottenFavourites(mActivity,
                        !StreamCloudMusic.forgottenFavourites(mActivity)));
        pictured(Tiles.MT_MINI_LIKE, rowNative(card, 0, getString(R.string.streamcloud_music_mini_like), getString(R.string.streamcloud_music_mini_like_summary),
                StreamCloudMusic.miniLike(mActivity), false, v -> StreamCloudMusic.setMiniLike(mActivity, !StreamCloudMusic.miniLike(mActivity))),
                () -> StreamCloudMusic.miniLike(mActivity));
        // What a scroll down folds the bar into: both circles (as before), or the tab's or Search's alone.
        String[] folds = {getString(R.string.streamcloud_music_fold_both), getString(R.string.streamcloud_music_fold_tab),
                getString(R.string.streamcloud_music_fold_search)};
        int fold = StreamCloudMusic.foldCircles(mActivity);
        row(card, 0, getString(R.string.streamcloud_music_fold), folds[fold], null, true,
                v -> choose(getString(R.string.streamcloud_music_fold), folds, null, fold,
                        picked -> StreamCloudMusic.setFoldCircles(mActivity, picked)));
        // STREAMCLOUD MUSIC(issue #378): Music's own icon on the home screen.
        tip(card, 0, getString(R.string.streamcloud_music_home_shortcut),
                getString(R.string.streamcloud_music_home_shortcut_summary), null, true, v -> StreamCloudMusic.pinShortcut(mActivity));
        // STREAMCLOUD MUSIC(issue #471): the Music Home effect, also available in Customization.
        card.addView(Tiles.homeEffectPicker(card));
        row(card, R.drawable.ic_settings_customize,
                getString(R.string.mobile_settings_music_glass),
                getString(R.string.mobile_settings_music_glass_summary),
                com.newtube.mobile.ui.common.Glass.isAppGlassEnabled(mActivity, true), false, v -> {
                    com.newtube.mobile.ui.common.Glass.setAppGlassEnabled(mActivity, true,
                            !com.newtube.mobile.ui.common.Glass.isAppGlassEnabled(mActivity, true));
                    com.newtube.mobile.ui.common.Glass.refreshAppViews(mActivity.getWindow().getDecorView());
                });
        row(card, R.drawable.ic_settings_customize,
                getString(R.string.mobile_settings_music_dynamic_theme),
                getString(R.string.mobile_settings_music_dynamic_theme_summary),
                MusicDynamicTheme.enabled(mActivity), false, v -> {
                    MusicDynamicTheme.setEnabled(mActivity, !MusicDynamicTheme.enabled(mActivity));
                    if (mActivity instanceof StreamCloudMusicActivityBase) {
                        ((StreamCloudMusicActivityBase) mActivity).refreshDynamicTheme();
                    }
                });
        row(card, 0, getString(R.string.mobile_settings_home_effect_home_only),
                getString(R.string.mobile_settings_home_effect_home_only_summary),
                com.newtube.mobile.ui.common.HomeEffect.homeOnly(mActivity), false,
                v -> com.newtube.mobile.ui.common.HomeEffect.setHomeOnly(mActivity,
                        !com.newtube.mobile.ui.common.HomeEffect.homeOnly(mActivity)));
    }

    /** The glows (shared switches for search and typing) and High performance mode. */
    private void customizeEffects() {
        LinearLayout card = card();
        // STREAMCLOUD MUSIC(issue #471): it rests while a Home effect runs (CoverGlow), and says so.
        pictured(Tiles.MT_COVER_GLOW, rowNative(card, 0, getString(R.string.streamcloud_music_cover_glow),
                getString(com.newtube.mobile.ui.common.HomeEffect.running(mActivity)
                        ? R.string.mobile_settings_home_effect_glow_rest : R.string.streamcloud_music_cover_glow_summary),
                StreamCloudMusic.coverGlow(mActivity), false, v -> StreamCloudMusic.setCoverGlow(mActivity, !StreamCloudMusic.coverGlow(mActivity))),
                () -> StreamCloudMusic.coverGlow(mActivity));
        pictured(Tiles.SEARCH_GLOW, rowNative(card, 0, getString(R.string.mobile_settings_search_glow), getString(R.string.mobile_settings_search_glow_summary),
                com.newtube.mobile.ui.search.SiriGlow.enabled(mActivity), false,
                v -> com.newtube.mobile.ui.search.SiriGlow.setEnabled(mActivity,
                        !com.newtube.mobile.ui.search.SiriGlow.enabled(mActivity))),
                () -> com.newtube.mobile.ui.search.SiriGlow.enabled(mActivity));
        pictured(Tiles.TYPING_GLOW, rowNative(card, 0, getString(R.string.mobile_settings_typing_glow), getString(R.string.mobile_settings_typing_glow_summary),
                com.newtube.mobile.ui.search.GlowEditText.enabled(mActivity), false,
                v -> com.newtube.mobile.ui.search.GlowEditText.setEnabled(mActivity,
                        !com.newtube.mobile.ui.search.GlowEditText.enabled(mActivity))),
                () -> com.newtube.mobile.ui.search.GlowEditText.enabled(mActivity));
        // StreamCloud's High performance mode (one setting for both): the display's top refresh rate.
        pictured(Tiles.MT_HIGH_REFRESH, rowNative(card, 0, getString(R.string.mobile_settings_high_refresh),
                mActivity.getString(R.string.mobile_settings_high_refresh_summary,
                        com.newtube.mobile.ui.common.HighRefresh.topRate(mActivity)),
                com.newtube.mobile.ui.common.HighRefresh.isEnabled(mActivity), false, v -> {
                    com.newtube.mobile.ui.common.HighRefresh.setEnabled(mActivity,
                            !com.newtube.mobile.ui.common.HighRefresh.isEnabled(mActivity));
                    com.newtube.mobile.ui.common.HighRefresh.apply(mActivity);
                }), () -> com.newtube.mobile.ui.common.HighRefresh.isEnabled(mActivity));
    }

    /**
     * STREAMCLOUD MUSIC(player style): a picture of each style, as Customization tiles: a tap picks it
     * with a bounce and the check moves. The open player takes it when it comes back (the activity
     * builds its page again). Under them the Cover styles, the picked player style's own.
     */
    private void playerStyle() {
        android.graphics.drawable.Drawable[] looks = new android.graphics.drawable.Drawable[StreamCloudMusicSongMenu.STYLES.length];
        for (int i = 0; i < looks.length; i++) looks[i] = new StylePicture(mActivity, i);
        android.graphics.drawable.Drawable[] covers = new android.graphics.drawable.Drawable[StreamCloudMusicSongMenu.COVERS.length];
        for (int i = 0; i < covers.length; i++) covers[i] = new CoverPicture(mActivity, i);
        java.util.function.IntConsumer[] cover = new java.util.function.IntConsumer[1];
        tiles(StreamCloudMusicSongMenu.STYLES, looks, STYLE_TILE, 236, StreamCloudMusic.playerStyle(mActivity), style -> {
            StreamCloudMusic.setPlayerStyle(mActivity, style);
            cover[0].accept(StreamCloudMusic.coverStyle(mActivity));
        });
        header(R.string.streamcloud_music_cover_style);
        cover[0] = tiles(StreamCloudMusicSongMenu.COVERS, covers, COVER_TILE, 116, StreamCloudMusic.coverStyle(mActivity),
                art -> StreamCloudMusic.setCoverStyle(mActivity, art));
    }

    /** A sideways row of pictures, one checked; what it returns moves the check without picking. */
    private java.util.function.IntConsumer tiles(int[] labels, android.graphics.drawable.Drawable[] pictures, int width, int height,
            int picked, java.util.function.IntConsumer pick) {
        LinearLayout strip = new LinearLayout(mActivity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(16), dp(4), dp(16), dp(8));
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        View[] checks = new View[labels.length];
        int[] now = {picked};
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            LinearLayout tile = new LinearLayout(mActivity);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setContentDescription(getString(labels[i]));
            FrameLayout frame = new FrameLayout(mActivity);
            android.widget.ImageView picture = new android.widget.ImageView(mActivity);
            picture.setImageDrawable(pictures[i]);
            picture.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            frame.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            android.widget.ImageView check = new android.widget.ImageView(mActivity);
            check.setImageResource(R.drawable.ic_mobile_check);
            check.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            check.setPadding(dp(3), dp(3), dp(3), dp(3));
            android.graphics.drawable.GradientDrawable badge = new android.graphics.drawable.GradientDrawable();
            badge.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            badge.setColor(ContextCompat.getColor(mActivity, R.color.mobile_color_primary));
            check.setBackground(badge);
            FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END);
            checkParams.setMargins(0, dp(8), dp(8), 0);
            frame.addView(check, checkParams);
            checks[i] = check;
            check.setVisibility(i == picked ? View.VISIBLE : View.INVISIBLE);
            tile.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(height)));
            TextView label = text(14, R.color.mobile_color_on_surface);
            label.setText(labels[i]);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setMaxLines(2); // Glastic Glacier Style wraps
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.topMargin = dp(8);
            tile.addView(label, labelParams);
            LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(dp(width), ViewGroup.LayoutParams.WRAP_CONTENT);
            tileParams.setMarginEnd(i == labels.length - 1 ? 0 : dp(8));
            strip.addView(tile, tileParams);
            tile.setOnClickListener(v -> {
                Motion.pop(frame);
                if (index == now[0]) {
                    Haptics.tick(v);
                    return;
                }
                Haptics.click(v);
                now[0] = index;
                for (int j = 0; j < checks.length; j++) checks[j].setVisibility(j == index ? View.VISIBLE : View.INVISIBLE);
                Motion.pop(checks[index]);
                pick.accept(index);
            });
        }
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(mActivity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(strip);
        mRoot.addView(scroll);
        if (picked == labels.length - 1) scroll.post(() -> scroll.fullScroll(View.FOCUS_RIGHT));
        return next -> {
            now[0] = next;
            for (int j = 0; j < checks.length; j++) checks[j].setVisibility(j == next ? View.VISIBLE : View.INVISIBLE);
        };
    }

    /** A style's tile, dp wide: three whole ones across, the fourth peeking in at the edge of any phone. */
    private static final int STYLE_TILE = 100;
    /** A cover's: all four across. */
    private static final int COVER_TILE = 84;

    /** STREAMCLOUD(font): the app's font (AppFont); it lands after a restart. */
    private void fonts() {
        String customName = com.newtube.mobile.ui.common.AppFont.customName(mActivity);
        java.util.List<String> ids = new java.util.ArrayList<>(Arrays.asList(com.newtube.mobile.ui.common.AppFont.IDS));
        ids.add(0, com.newtube.mobile.ui.common.AppFont.SYSTEM);
        ids.add(com.newtube.mobile.ui.common.AppFont.CUSTOM);
        String[] fonts = ids.toArray(new String[0]);
        java.util.List<CharSequence> names = new java.util.ArrayList<>(Arrays.asList(com.newtube.mobile.ui.common.AppFont.NAMES));
        names.add(0, getString(R.string.mobile_theme_system));
        names.add(customName != null ? customName : getString(R.string.mobile_settings_font_file));
        for (int i = 0; i < fonts.length; i++) {
            names.set(i, com.newtube.mobile.ui.common.AppFont.preview(mActivity, fonts[i], names.get(i)));
        }
        FrameLayout frame = new FrameLayout(mActivity);
        frame.setPadding(dp(14), dp(4), dp(14), dp(8));
        frame.setClipToPadding(false);
        GlassChipTrack track = new GlassChipTrack(mActivity);
        track.setGlassSource(null);
        track.setChips(names);
        track.setSelected(Math.max(0, Arrays.asList(fonts).indexOf(com.newtube.mobile.ui.common.AppFont.current(mActivity))));
        track.setOnPicked(index -> {
            if (fonts[index].equals(com.newtube.mobile.ui.common.AppFont.current(mActivity))) {
                return;
            }
            Haptics.click(track);
            if (com.newtube.mobile.ui.common.AppFont.CUSTOM.equals(fonts[index])) {
                // The file picker sets the font and offers the restart itself; until then the pill stays put.
                track.setSelected(Math.max(0, Arrays.asList(fonts).indexOf(com.newtube.mobile.ui.common.AppFont.current(mActivity))));
                com.newtube.mobile.ui.common.AppFont.set(mActivity, fonts[index]);
                return;
            }
            com.newtube.mobile.ui.common.AppFont.set(mActivity, fonts[index]);
            android.content.Context app = mActivity.getApplicationContext();
            MobileSnackbar.show(mActivity, getString(R.string.mobile_settings_restart_needed),
                    getString(R.string.mobile_settings_restart),
                    () -> com.liskovsoft.smartyoutubetv2.common.utils.Utils.restartTheApp(app));
        });
        frame.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        mRoot.addView(frame);
    }

    /** "Off", "Dynamic", or the Manual preset's name. */
    private String summary() {
        if (!StreamCloudMusicEq.isEnabled(mActivity)) {
            return getString(R.string.streamcloud_music_eq_off);
        }
        return StreamCloudMusicEq.mode(mActivity) == StreamCloudMusicEq.DYNAMIC ? getString(R.string.streamcloud_music_eq_dynamic) : presetName();
    }

    private String presetName() {
        int preset = StreamCloudMusicEq.preset(mActivity);
        String[] names = mActivity.getResources().getStringArray(R.array.streamcloud_music_eq_presets);
        return preset >= 0 && preset < names.length ? names[preset] : getString(R.string.streamcloud_music_eq_custom);
    }

    private void equalizer() {
        LinearLayout card = card();
        row(card, R.drawable.ic_player_equalizer, getString(R.string.streamcloud_music_equalizer), null,
                StreamCloudMusicEq.isEnabled(mActivity), false, v -> StreamCloudMusicEq.setEnabled(mActivity, !StreamCloudMusicEq.isEnabled(mActivity)));
        note(R.string.streamcloud_music_eq_note);
        modes();

        if (StreamCloudMusicEq.mode(mActivity) == StreamCloudMusicEq.DYNAMIC) {
            header(R.string.streamcloud_music_eq_tone);
            tone();
            note(StreamCloudMusicEq.isFocused(mActivity) ? R.string.streamcloud_music_eq_tone_note_focused : R.string.streamcloud_music_eq_tone_note_broad);
        } else {
            header(R.string.streamcloud_music_eq_preset);
        com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView presets = presets();
            header(R.string.streamcloud_music_eq_bands);
            com.newtube.mobile.ui.streamcloudmusic.MeeTuneBandSlidersView sliders = bands(presets);
            mPresetsPicked = index -> {
                String[] names = mActivity.getResources().getStringArray(R.array.streamcloud_music_eq_presets);
                if (index < names.length) {
                    StreamCloudMusicEq.setPreset(mActivity, index);
                } else {
                    StreamCloudMusicEq.setBands(mActivity, StreamCloudMusicEq.bands(mActivity));
                }
                sliders.show(StreamCloudMusicEq.bands(mActivity));
            };
            note(R.string.streamcloud_music_eq_bands_note);
        }

        header(R.string.streamcloud_music_eq_balance);
        balance();
        note(R.string.streamcloud_music_eq_balance_note);

        card = card();
        row(card, R.drawable.ic_player_equalizer, getString(R.string.streamcloud_music_eq_system),
                getString(R.string.streamcloud_music_eq_system_summary), null, true, v -> {
                    try {
                        mActivity.startActivity(new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, mActivity.getPackageName())
                                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC));
                    } catch (RuntimeException e) {
                        MobileSnackbar.show(mActivity, R.string.streamcloud_music_eq_system_none);
                    }
                });
        note(R.string.streamcloud_music_eq_system_note);
    }

    // ------------------------------------------------------------------------------ controls

    /** Dynamic | Manual, a glass segmented control; the page changes once the pill has slid. */
    private void modes() {
        com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView selector =
                new com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView(
                        mActivity,
                        Arrays.asList(getString(R.string.streamcloud_music_eq_dynamic),
                                getString(R.string.streamcloud_music_eq_manual)),
                        StreamCloudMusicEq.mode(mActivity),
                        true);
        selector.setOnPicked(index -> {
            if (index == StreamCloudMusicEq.mode(mActivity)) {
                return;
            }
            StreamCloudMusicEq.setMode(mActivity, index);
            selector.postDelayed(this::rebuild, 240);
        });
        mRoot.addView(selector);
    }

    @Nullable
    private GlassChipTrack.Picked mPresetsPicked;

    /** The presets as a sideways row of glass pills, Custom last: a tap sets the bands under it at once. */
    private com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView presets() {
        String[] names = mActivity.getResources().getStringArray(R.array.streamcloud_music_eq_presets);
        java.util.List<String> labels = new java.util.ArrayList<>(Arrays.asList(names));
        labels.add(getString(R.string.streamcloud_music_eq_custom));
        int preset = StreamCloudMusicEq.preset(mActivity);
        com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView selector =
                new com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView(
                        mActivity,
                        labels,
                        preset == StreamCloudMusicEq.CUSTOM ? names.length : preset,
                        false);
        selector.setOnPicked(index -> {
            if (mPresetsPicked != null) {
                mPresetsPicked.onPicked(index);
            }
        });
        mRoot.addView(selector);
        return selector;
    }

    private void tone() {
        LinearLayout card = card();
        card.setPadding(0, 0, 0, 0);
        int toneX = StreamCloudMusicEq.toneX(mActivity);
        int toneY = StreamCloudMusicEq.toneY(mActivity);
        com.newtube.mobile.ui.streamcloudmusic.MeeTuneTonePadView pad =
                new com.newtube.mobile.ui.streamcloudmusic.MeeTuneTonePadView(mActivity, toneX, toneY);
        LinearLayout.LayoutParams padParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(270));
        padParams.setMargins(dp(16), dp(16), dp(16), 0);
        card.addView(pad, padParams);

        TextView readout = text(15, R.color.mobile_color_on_surface);
        readout.setGravity(Gravity.CENTER);
        readout.setPadding(0, dp(6), 0, dp(14));
        card.addView(readout);
        readout.setText(mActivity.getString(R.string.streamcloud_music_eq_tone_readout, signed(toneX), signed(toneY)));
        pad.setOnChanged((x, y) -> {
            StreamCloudMusicEq.setTone(mActivity, x, y);
            readout.setText(mActivity.getString(R.string.streamcloud_music_eq_tone_readout, signed(x), signed(y)));
        });

        // Broad / Focused, ticked like a choice dialog's rows, inside the pad's card.
        boolean focused = StreamCloudMusicEq.isFocused(mActivity);
        int[] labels = {R.string.streamcloud_music_eq_broad, R.string.streamcloud_music_eq_focused};
        for (int i = 0; i < 2; i++) {
            card.addView(divider());
            boolean value = i == 1;
            LinearLayout option = new LinearLayout(mActivity);
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setMinimumHeight(dp(54));
            option.setPadding(dp(20), 0, dp(20), 0);
            option.setBackgroundResource(selectable());
            TextView label = text(16, R.color.mobile_color_on_surface);
            label.setText(labels[i]);
            option.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView check = new ImageView(mActivity);
            check.setImageResource(R.drawable.ic_mobile_check);
            check.setImageTintList(ContextCompat.getColorStateList(mActivity, R.color.mobile_color_on_surface));
            check.setVisibility(value == focused ? View.VISIBLE : View.INVISIBLE);
            option.addView(check, new LinearLayout.LayoutParams(dp(22), dp(22)));
            option.setOnClickListener(v -> {
                if (StreamCloudMusicEq.isFocused(mActivity) == value) {
                    return;
                }
                Haptics.click(v);
                StreamCloudMusicEq.setFocused(mActivity, value);
                rebuild(); // the ticks, and the note under the card says what it does
            });
            card.addView(option);
        }
    }

    private com.newtube.mobile.ui.streamcloudmusic.MeeTuneBandSlidersView bands(
            com.newtube.mobile.ui.streamcloudmusic.MeeTuneEqSelectorView presets) {
        LinearLayout card = card();
        card.setPadding(0, 0, 0, 0);
        com.newtube.mobile.ui.streamcloudmusic.MeeTuneBandSlidersView sliders =
                new com.newtube.mobile.ui.streamcloudmusic.MeeTuneBandSlidersView(
                        mActivity, StreamCloudMusicEq.bands(mActivity));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(270));
        params.setMargins(dp(8), dp(12), dp(8), dp(8));
        card.addView(sliders, params);
        sliders.setOnChanged((gains, done) -> {
            StreamCloudMusicEq.setBands(mActivity, gains);
            if (done) {
                presets.setSelected(StreamCloudMusicEq.PRESETS.length);
            }
        });

        card.addView(divider());
        TextView reset = text(16, R.color.mobile_color_on_surface);
        reset.setText(R.string.streamcloud_music_eq_reset);
        reset.setGravity(Gravity.CENTER);
        reset.setMinHeight(dp(54));
        reset.setBackgroundResource(selectable());
        reset.setOnClickListener(v -> {
            Haptics.click(v);
            StreamCloudMusicEq.setPreset(mActivity, 0);
            presets.setSelected(0);
            sliders.show(StreamCloudMusicEq.bands(mActivity));
        });
        card.addView(reset);
        return sliders;
    }

    /** STREAMCLOUD MUSIC: Crossfade, Off (gapless: each song plays to its end) to 12 s, on a slider. */
    private void crossfade() {
        LinearLayout card = card();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout top = new LinearLayout(mActivity);
        top.setPadding(dp(8), 0, dp(8), 0);
        TextView title = text(17, R.color.mobile_color_on_surface);
        title.setText(R.string.streamcloud_music_crossfade);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = text(17, R.color.mobile_color_on_surface_secondary);
        top.addView(value);
        card.addView(top);
        CrossfadeFace face = new CrossfadeFace(mActivity);
        LinearLayout.LayoutParams faceParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        faceParams.setMargins(dp(8), dp(12), dp(8), 0);
        card.addView(face, faceParams);
        GlassSlider slider = new GlassSlider(mActivity);
        slider.setMax(12);
        slider.setProgress(StreamCloudMusic.crossfadeSeconds(mActivity));
        slider.setContentDescription(getString(R.string.streamcloud_music_crossfade));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(6);
        card.addView(slider, params);
        Runnable show = () -> value.setText(slider.getProgress() == 0 ? getString(R.string.streamcloud_music_crossfade_off)
                : mActivity.getString(R.string.streamcloud_music_crossfade_seconds, slider.getProgress()));
        show.run();
        face.set(slider.getProgress(), false);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser) return;
                Haptics.tick(s);
                show.run();
                face.set(progress, true);
                StreamCloudMusic.setCrossfadeSeconds(mActivity, progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                face.release();
            }
        });
        note(R.string.streamcloud_music_crossfade_note);
        LinearLayout mix = card();
        tip(mix, R.drawable.ic_badge_mix, getString(R.string.streamcloud_music_automix), getString(R.string.streamcloud_music_automix_summary),
                StreamCloudMusic.automix(mActivity), false, v -> StreamCloudMusic.setAutomix(mActivity, !StreamCloudMusic.automix(mActivity)));
    }

    private void balance() {
        LinearLayout card = card();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout labels = new LinearLayout(mActivity);
        labels.setPadding(dp(8), 0, dp(8), 0);
        TextView left = text(17, R.color.mobile_color_on_surface);
        left.setText(R.string.streamcloud_music_eq_left);
        TextView value = text(17, R.color.mobile_color_on_surface_secondary);
        value.setGravity(Gravity.CENTER);
        TextView right = text(17, R.color.mobile_color_on_surface);
        right.setText(R.string.streamcloud_music_eq_right);
        labels.addView(left);
        labels.addView(value, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        labels.addView(right);
        card.addView(labels);

        GlassSlider slider = new GlassSlider(mActivity);
        slider.setMax(200);
        slider.setProgress(Math.round((StreamCloudMusicEq.balance(mActivity) + 1) * 100));
        slider.setContentDescription(getString(R.string.streamcloud_music_eq_balance));
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sliderParams.topMargin = dp(6);
        card.addView(slider, sliderParams);
        Runnable show = () -> value.setText(String.format(Locale.US, "%.2f", (slider.getProgress() - 100) / 100f));
        show.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                if (progress != 100 && Math.abs(progress - 100) <= 3) { // the centre holds the thumb a little
                    s.setProgress(100);
                    Haptics.tick(s);
                }
                show.run();
                StreamCloudMusicEq.setBalance(mActivity, (s.getProgress() - 100) / 100f);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
    }

    // ------------------------------------------------------------------------------ StreamCloud Music settings look

    /** A run of rows on a StreamCloud Music glass card, inset and rounded as its cards are. */
    private LinearLayout card() {
        LinearLayout card = new LinearLayout(mActivity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new AccentCard(mActivity));
        card.setPadding(0, dp(6), 0, dp(6));
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(26));
            }
        });
        card.setClipToOutline(true); // the rows' press ripple stays inside the rounded corners
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(14), dp(6), dp(14), dp(6));
        mRoot.addView(card, params);
        return card;
    }

    /**
     * STREAMCLOUD MUSIC(customize): a switch row with a little picture of what it does in front, as
     * Customization (Tiles): in colour when on, grey when off, and it flips with the switch.
     */
    private void pictured(int picture, View row, java.util.function.BooleanSupplier on) {
        ImageView icon = row.findViewById(R.id.settings_row_icon);
        Tiles.preview(icon, picture, on.getAsBoolean());
        row.setTag(R.id.settings_row_icon, (Runnable) () -> Tiles.flip(icon, on.getAsBoolean()));
    }

    /** A settings row: icon, title, summary, then a switch ({@code checked} not null) or a chevron. */
    private View row(LinearLayout card, int icon, String title, @Nullable String summary, @Nullable Boolean checked,
                     boolean chevron, View.OnClickListener onClick) {
        View row = new com.newtube.mobile.ui.streamcloudmusic.MeeTuneSettingRowView(
                mActivity, icon, title, summary, checked, chevron, onClick);
        card.addView(row);
        return row;
    }

    /** The native version remains for rows with the custom animated tile and hint interactions. */
    private View rowNative(LinearLayout card, int icon, String title, @Nullable String summary, @Nullable Boolean checked,
                           boolean chevron, View.OnClickListener onClick) {
        View row = mInflater.inflate(R.layout.item_mobile_settings_row, card, false);
        ImageView iconView = row.findViewById(R.id.settings_row_icon);
        if (icon != 0) {
            iconView.setImageResource(icon);
            iconView.setVisibility(View.VISIBLE);
        }
        ((TextView) row.findViewById(R.id.settings_row_title)).setText(title);
        TextView summaryView = row.findViewById(R.id.settings_row_summary);
        summaryView.setText(summary);
        summaryView.setVisibility(summary != null ? View.VISIBLE : View.GONE);
        row.findViewById(R.id.settings_row_chevron).setVisibility(chevron ? View.VISIBLE : View.GONE);
        CompoundButton toggle = row.findViewById(R.id.settings_row_switch);
        if (checked != null) {
            toggle.setVisibility(View.VISIBLE);
            toggle.setChecked(checked);
        }
        row.setOnClickListener(v -> {
            Haptics.click(v);
            if (checked != null) {
                toggle.toggle();
            }
            onClick.onClick(v);
            if (row.getTag(R.id.settings_row_icon) instanceof Runnable) {
                ((Runnable) row.getTag(R.id.settings_row_icon)).run(); // pictured(): its picture flips too
            }
        });
        card.addView(row);
        return row;
    }

    private void header(int text) {
        com.newtube.mobile.ui.streamcloudmusic.MeeTuneSettingsHeaderView header =
                new com.newtube.mobile.ui.streamcloudmusic.MeeTuneSettingsHeaderView(mActivity, getString(text));
        mRoot.addView(header);
        mLastHeader = header;
    }

    private void note(int text) {
        // On section pages the note stays behind the heading's info control; equalizer notes stay inline.
        if (mWhich != EQUALIZER && mLastHeader != null) {
            mLastHeader.setHint(getString(text));
            mLastHeader = null; // one note per header
        } else {
            mRoot.addView(new com.newtube.mobile.ui.streamcloudmusic.MeeTuneSettingsNoteView(
                    mActivity, getString(text)));
        }
    }

    private View divider() {
        View line = new View(mActivity);
        line.setBackgroundColor(ContextCompat.getColor(mActivity, R.color.mobile_color_divider));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
        params.setMarginStart(dp(20));
        line.setLayoutParams(params);
        return line;
    }

    private TextView text(int sp, int color) {
        TextView text = new TextView(mActivity);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setTextColor(ContextCompat.getColor(mActivity, color));
        return text;
    }

    private int selectable() {
        TypedValue value = new TypedValue();
        mActivity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    private String getString(int res) {
        return mActivity.getString(res);
    }

    private int dp(float dp) {
        return Math.round(dp * mActivity.getResources().getDisplayMetrics().density);
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }

    private static String signed(float db) {
        String number = db == Math.round(db) ? String.valueOf(Math.round(db)) : String.format(Locale.US, "%.1f", db);
        return db > 0 ? "+" + number : number;
    }

    private static int ink(Context context, int color, int alpha) {
        return (ContextCompat.getColor(context, color) & 0x00FFFFFF) | (alpha << 24);
    }

    /**
     * A round glass knob, drawn like StreamCloud Music's sliders: white with a soft shadow at rest;
     * held ({@code lift} 1), a clear lens with a bright rim and a glint, what's under it showing through.
     */
    private static void glassKnob(Canvas canvas, Paint paint, Paint shadow, RectF oval, float cx, float cy,
                                  float radius, float lift, float dp) {
        float glass = Math.max(0f, Math.min(1f, lift));
        shadow.setStyle(Paint.Style.FILL);
        shadow.setColor(Color.TRANSPARENT);
        shadow.setShadowLayer((3 + 5 * glass) * dp, 0, (1 + 2 * glass) * dp,
                Color.argb(Math.round(255 * (0.18f + 0.08f * glass)), 0, 0, 0));
        canvas.drawCircle(cx, cy, radius, shadow);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(Math.round(255 - 215 * glass), 255, 255, 255));
        canvas.drawCircle(cx, cy, radius, paint);
        if (glass > 0f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.9f * dp);
            paint.setColor(Color.argb(Math.round(235 * glass), 255, 255, 255));
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setStrokeWidth(1.6f * dp);
            paint.setColor(Color.argb(Math.round(110 * glass), 255, 255, 255));
            oval.set(cx - radius + 3 * dp, cy - radius + 3 * dp, cx + radius - 3 * dp, cy + radius - 3 * dp);
            canvas.drawArc(oval, 200, 80, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    /** The knob lifting into glass under a finger (to 1) and settling back to white (to 0). */
    private static ValueAnimator lift(float from, float to, ValueAnimator.AnimatorUpdateListener update) {
        ValueAnimator animator = ValueAnimator.ofFloat(from, to).setDuration(to > from ? 220 : 260);
        animator.setInterpolator(to > from ? new android.view.animation.OvershootInterpolator(1.6f) : Motion.STANDARD_DECELERATE);
        animator.addUpdateListener(update);
        animator.start();
        return animator;
    }

    // ------------------------------------------------------------------------------ views

    /**
     * Dynamic's pad: a grid of dots, -5..5 each way, the centre row and column a shade brighter, and a
     * round puck that follows the finger and settles on the nearest dot. A tick per dot crossed.
     */
    private static final class TonePad extends View {
        private static final int DOTS = StreamCloudMusicEq.TONE_STEPS * 2 + 1;
        int mX;
        int mY;
        Runnable mMoved;
        private float mPuckX = Float.NaN;
        private float mPuckY = Float.NaN;
        private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mPuck = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mOval = new RectF();
        private final int mFaint;
        private final int mStrong;
        private final float mDp;
        private ValueAnimator mSettle;
        private ValueAnimator mLiftAnimator;
        private float mLift;

        TonePad(Context context) {
            super(context);
            mDp = context.getResources().getDisplayMetrics().density;
            mFaint = ink(context, R.color.mobile_color_on_surface, 0x40);
            mStrong = ink(context, R.color.mobile_color_on_surface, 0x99);
            setFocusable(true);
        }

        private void lift(float to) {
            if (mLiftAnimator != null) {
                mLiftAnimator.cancel();
            }
            mLiftAnimator = StreamCloudMusicSettings.lift(mLift, to, a -> {
                mLift = (float) a.getAnimatedValue();
                invalidate();
            });
        }

        void set(int x, int y) {
            mX = x;
            mY = y;
            mPuckX = Float.NaN;
            invalidate();
        }

        /** Room round the grid for the knob at its biggest, shadow and all: it never meets the edge. */
        private float inset() {
            return 32 * mDp;
        }

        private float cellX() {
            return (getWidth() - 2 * inset()) / (DOTS - 1);
        }

        private float cellY() {
            return (getHeight() - 2 * inset()) / (DOTS - 1);
        }

        private float dotX(int step) {
            return inset() + (step + StreamCloudMusicEq.TONE_STEPS) * cellX();
        }

        private float dotY(int step) {
            return inset() + (StreamCloudMusicEq.TONE_STEPS - step) * cellY();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            for (int x = -StreamCloudMusicEq.TONE_STEPS; x <= StreamCloudMusicEq.TONE_STEPS; x++) {
                for (int y = -StreamCloudMusicEq.TONE_STEPS; y <= StreamCloudMusicEq.TONE_STEPS; y++) {
                    mDot.setColor(x == 0 || y == 0 ? mStrong : mFaint);
                    canvas.drawCircle(dotX(x), dotY(y), 2.2f * mDp, mDot);
                }
            }
            float px = Float.isNaN(mPuckX) ? dotX(mX) : mPuckX;
            float py = Float.isNaN(mPuckY) ? dotY(mY) : mPuckY;
            glassKnob(canvas, mPuck, mShadow, mOval, px, py, (16 + 6 * mLift) * mDp, mLift, mDp);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (mSettle != null) {
                        mSettle.cancel();
                    }
                    lift(1f);
                    // fall through
                case MotionEvent.ACTION_MOVE: {
                    mPuckX = Math.max(inset(), Math.min(getWidth() - inset(), event.getX()));
                    mPuckY = Math.max(inset(), Math.min(getHeight() - inset(), event.getY()));
                    int x = Math.round((mPuckX - inset()) / cellX()) - StreamCloudMusicEq.TONE_STEPS;
                    int y = StreamCloudMusicEq.TONE_STEPS - Math.round((mPuckY - inset()) / cellY());
                    if (x != mX || y != mY) {
                        mX = x;
                        mY = y;
                        Haptics.tick(this);
                        if (mMoved != null) {
                            mMoved.run();
                        }
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    lift(0f);
                    settle();
                    return true;
                default:
                    return true;
            }
        }

        /** The puck glides onto its dot. */
        private void settle() {
            float fromX = mPuckX;
            float fromY = mPuckY;
            if (Float.isNaN(fromX)) {
                return;
            }
            mSettle = ValueAnimator.ofFloat(0f, 1f).setDuration(180);
            mSettle.setInterpolator(Motion.STANDARD_DECELERATE);
            mSettle.addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                mPuckX = fromX + (dotX(mX) - fromX) * f;
                mPuckY = fromY + (dotY(mY) - fromY) * f;
                if (f >= 1f) {
                    mPuckX = Float.NaN;
                    mPuckY = Float.NaN;
                }
                invalidate();
            });
            mSettle.start();
        }
    }

    /** Manual's seven bands as upright sliders: the gain above each, its frequency below. */
    private static final class BandSliders extends View {
        interface Changed {
            void changed(boolean done);
        }

        final float[] mGains;
        Changed mChanged;
        private int mBand = -1;
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mKnob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mOval = new RectF();
        /** The band whose knob is lifted into glass (it settles back after the finger leaves). */
        private int mLiftBand = -1;
        private float mLift;
        private ValueAnimator mLiftAnimator;
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mPrimary;
        private final int mSecondary;
        private final float mDp;

        BandSliders(Context context, float[] gains) {
            super(context);
            mGains = gains;
            mDp = context.getResources().getDisplayMetrics().density;
            mPrimary = ContextCompat.getColor(context, R.color.mobile_color_on_surface);
            mSecondary = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary);
            mTrack.setColor(ink(context, R.color.mobile_color_on_surface, 0x26));
            mTrack.setStrokeCap(Paint.Cap.ROUND);
            mTrack.setStrokeWidth(5 * mDp);
            mFill.setColor(mPrimary);
            mFill.setStrokeCap(Paint.Cap.ROUND);
            mFill.setStrokeWidth(5 * mDp);
            mText.setTextAlign(Paint.Align.CENTER);
            mText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, context.getResources().getDisplayMetrics()));
            describe();
        }

        /** New gains (a preset picked): the knobs jump there. */
        void show(float[] gains) {
            System.arraycopy(gains, 0, mGains, 0, mGains.length);
            describe();
            invalidate();
        }

        private float top() {
            return 44 * mDp;
        }

        private float bottom() {
            return getHeight() - 44 * mDp;
        }

        private void lift(float to) {
            if (mLiftAnimator != null) {
                mLiftAnimator.cancel();
            }
            mLiftAnimator = StreamCloudMusicSettings.lift(mLift, to, a -> {
                mLift = (float) a.getAnimatedValue();
                invalidate();
            });
        }

        private float zero() {
            return (top() + bottom()) / 2;
        }

        private float y(float db) {
            return zero() - db / StreamCloudMusicEq.MAX_DB * (bottom() - top()) / 2;
        }

        private float x(int band) {
            return getWidth() * (band + 0.5f) / mGains.length;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            for (int i = 0; i < mGains.length; i++) {
                float x = x(i);
                canvas.drawLine(x, top(), x, bottom(), mTrack);
                float knob = y(mGains[i]);
                if (mGains[i] != 0) {
                    canvas.drawLine(x, zero(), x, knob, mFill);
                }
                float lift = i == mLiftBand ? mLift : 0f;
                glassKnob(canvas, mKnob, mShadow, mOval, x, knob, (12 + 4 * lift) * mDp, lift, mDp);
                boolean set = mGains[i] != 0;
                mText.setColor(set ? mPrimary : mSecondary);
                mText.setTypeface(set ? com.newtube.mobile.ui.common.AppFont.bold(getContext()) : com.newtube.mobile.ui.common.AppFont.regular(getContext()));
                canvas.drawText(signed(mGains[i]), x, top() - 18 * mDp, mText);
                mText.setColor(mSecondary);
                mText.setTypeface(com.newtube.mobile.ui.common.AppFont.regular(getContext()));
                canvas.drawText(StreamCloudMusicEq.LABELS[i], x, bottom() + 30 * mDp, mText);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    mBand = Math.max(0, Math.min(mGains.length - 1, (int) (event.getX() / getWidth() * mGains.length)));
                    if (mLiftBand != mBand) {
                        mLift = 0f;
                    }
                    mLiftBand = mBand;
                    lift(1f);
                    // fall through
                case MotionEvent.ACTION_MOVE: {
                    if (mBand < 0) {
                        return true;
                    }
                    float db = (zero() - event.getY()) / ((bottom() - top()) / 2) * StreamCloudMusicEq.MAX_DB;
                    db = Math.max(-StreamCloudMusicEq.MAX_DB, Math.min(StreamCloudMusicEq.MAX_DB, Math.round(db * 2) / 2f));
                    if (db != mGains[mBand]) {
                        if (Math.floor(db) != Math.floor(mGains[mBand])) {
                            Haptics.tick(this);
                        }
                        mGains[mBand] = db;
                        describe();
                        if (mChanged != null) {
                            mChanged.changed(false);
                        }
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (mBand >= 0) {
                        mBand = -1;
                        lift(0f);
                        if (mChanged != null) {
                            mChanged.changed(true);
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }

        private void describe() {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < mGains.length; i++) {
                text.append(StreamCloudMusicEq.LABELS[i]).append(": ").append(signed(mGains[i])).append(" dB. ");
            }
            setContentDescription(text);
        }
    }

    /**
     * STREAMCLOUD MUSIC: the crossfade, drawn. Two songs as waveforms, the one ending in the theme's ink and
     * the next in the accent; over the crossfade the first fades out as the second fades in (equal
     * power, as the player blends them), a stretch that springs wider with the seconds (12 s: half
     * the width). Off, they meet edge to edge at a seam. While the slider is dragged both play.
     */
    private static final class CrossfadeFace extends View {
        private static final float MAX_SHARE = 0.5f;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mInk;
        private final int mAccent;
        private final float mDp;
        private final boolean mMotion;
        private final FloatValueHolder mShare = new FloatValueHolder(0f);
        private final SpringAnimation mSpring;
        /** How much the bars play, 0..1, eased toward 1 while dragged and back to 0 after. */
        private float mEnergy;
        private boolean mPlaying;
        private boolean mRunning;
        private boolean mPlaced;

        CrossfadeFace(Context context) {
            super(context);
            mDp = context.getResources().getDisplayMetrics().density;
            mInk = ContextCompat.getColor(context, R.color.mobile_color_on_surface);
            TypedValue accent = new TypedValue();
            mAccent = context.getTheme().resolveAttribute(StreamCloudThemeAttributes.ACCENT, accent, true) ? accent.data : mInk;
            mMotion = com.newtube.mobile.ui.common.BatterySaver.animationsEnabled(context) && !NavLens.lowEnd(context);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mSpring = new SpringAnimation(mShare);
            mSpring.setSpring(new SpringForce(0f).setStiffness(SpringForce.STIFFNESS_LOW).setDampingRatio(0.55f));
            mSpring.setMinimumVisibleChange(0.001f);
            mSpring.addUpdateListener((a, value, velocity) -> invalidate());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the slider speaks the seconds
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), Math.round(56 * mDp));
        }

        /** The crossfade now, 0..12 s; {@code fromUser} springs there and plays, otherwise set at once. */
        void set(int seconds, boolean fromUser) {
            float share = seconds / 12f;
            if (!fromUser || !mPlaced || !mMotion) {
                mPlaced = true;
                mSpring.cancel();
                mShare.setValue(share);
                invalidate();
                return;
            }
            mSpring.animateToFinalPosition(share);
            mPlaying = true;
            if (!mRunning) {
                mRunning = true;
                postOnAnimation(mFrame);
            }
        }

        void release() {
            mPlaying = false;
        }

        private final Runnable mFrame = new Runnable() {
            @Override
            public void run() {
                mEnergy += ((mPlaying ? 1f : 0f) - mEnergy) * 0.12f;
                invalidate();
                if ((mPlaying || mEnergy > 0.01f) && isAttachedToWindow()) {
                    postOnAnimation(this);
                } else {
                    mEnergy = 0f;
                    mRunning = false;
                }
            }
        };

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            removeCallbacks(mFrame);
            mSpring.cancel();
            mRunning = false;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth();
            float cy = getHeight() / 2f;
            float half = cy - 2 * mDp;
            float step = 5 * mDp;
            float overlap = w * MAX_SHARE * Math.max(0f, mShare.getValue());
            float start = (w - overlap) / 2f;
            float time = SystemClock.uptimeMillis() / 1000f;
            mPaint.setStrokeWidth(2.6f * mDp);
            int bars = (int) (w / step);
            for (int i = 0; i < bars; i++) {
                for (int song = 0; song < 2; song++) {
                    float x = (i + 0.25f + 0.5f * song) * step; // the two songs' bars interleave
                    float f = overlap < 1f ? (x < w / 2f ? 0f : 1f) : Math.max(0f, Math.min(1f, (x - start) / overlap));
                    float gain = (float) (song == 0 ? Math.cos(f * Math.PI / 2) : Math.sin(f * Math.PI / 2));
                    if (gain < 0.03f) continue;
                    // A music-like waveform: a slow phrase plus a fixed per-bar grain; dancing while dragged.
                    double grain = Math.abs(Math.sin(i * 12.9898 + song * 78.233) * 43758.5453) % 1;
                    float amp = (float) (0.42 + 0.3 * Math.sin(i * 0.33 + song * 2.1) + 0.28 * grain);
                    amp *= 1f - 0.4f * mEnergy + 0.4f * mEnergy * (float) (0.5 + 0.5 * Math.sin(time * 11 + i * 0.9 + song * 3));
                    float h = Math.max(1.3f * mDp, half * gain * amp);
                    mPaint.setColor(song == 0 ? mInk : mAccent);
                    mPaint.setAlpha(Math.round(255 * (0.3f + 0.7f * gain)));
                    canvas.drawLine(x, cy - h, x, cy + h, mPaint);
                }
            }
            float seam = 1f - Math.min(1f, overlap / (8 * mDp)); // Off: a seam where the songs meet
            if (seam > 0f) {
                mPaint.setStrokeWidth(1.2f * mDp);
                mPaint.setColor(mInk);
                mPaint.setAlpha(Math.round(120 * seam));
                canvas.drawLine(w / 2f, 0, w / 2f, getHeight(), mPaint);
            }
        }
    }

    /** A picture of a Cover style: the top of a player, the cover on it (its colours the same in either theme). */
    private static final class CoverPicture extends android.graphics.drawable.Drawable {
        private final int mArt;
        private final float mDp;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();

        CoverPicture(Context context, int art) {
            mArt = art;
            mDp = context.getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height(), cx = b.exactCenterX(), round = 14 * mDp;
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom, 0xFF6B3F86, 0xFF140F1C,
                    android.graphics.Shader.TileMode.CLAMP));
            mRect.set(b);
            canvas.drawRoundRect(mRect, round, round, mPaint);
            float side = w * 0.74f, top = b.top + h * 0.1f, r = side / 2f, cy = top + r;
            mRect.set(cx - r, top, cx + r, top + side);
            if (mArt == StreamCloudMusic.ART_IMMERSIVE) {
                mRect.set(b);
                mPaint.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.top + h * 0.78f,
                        new int[] {0xFFFF8A65, 0xFFB03A8C, 0x00B03A8C}, new float[] {0f, 0.6f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                canvas.drawRoundRect(mRect, round, round, mPaint);
            } else {
                mPaint.setShader(new android.graphics.LinearGradient(mRect.left, mRect.top, mRect.right, mRect.bottom,
                        0xFFFF8A65, 0xFFB03A8C, android.graphics.Shader.TileMode.CLAMP));
                float corner = mArt == StreamCloudMusic.ART_CARD ? 8 * mDp : r;
                canvas.drawRoundRect(mRect, corner, corner, mPaint);
            }
            mPaint.setShader(null);
            if (mArt == StreamCloudMusic.ART_VINYL) {
                dot(canvas, cx, cy, r * 0.13f, 0xFF140F1C);
            } else if (mArt == StreamCloudMusic.ART_VINYL_LEGACY) {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(r * 0.2f);
                mPaint.setColor(0xFF141418);
                canvas.drawCircle(cx, cy, r * 0.9f, mPaint);
                mPaint.setStrokeWidth(0.75f * mDp);
                mPaint.setColor(0x40FFFFFF);
                canvas.drawCircle(cx, cy, r * 0.9f, mPaint);
                mPaint.setStyle(Paint.Style.FILL);
                dot(canvas, cx, cy, r * 0.2f, 0x66FFFFFF);
                dot(canvas, cx, cy, r * 0.12f, 0xFF0A0A0D);
            }
            float y = b.top + h * 0.84f, left = b.left + w * 0.13f; // the song's name and artist
            line(canvas, left, y, left + w * 0.5f, 4 * mDp, 0xFFFFFFFF);
            line(canvas, left, y + 8 * mDp, left + w * 0.3f, 3 * mDp, 0x99FFFFFF);
        }

        private void dot(Canvas canvas, float cx, float cy, float r, int color) {
            mPaint.setColor(color);
            canvas.drawCircle(cx, cy, r, mPaint);
        }

        private void line(Canvas canvas, float left, float top, float right, float tall, int color) {
            mPaint.setColor(color);
            mRect.set(left, top, right, top + tall);
            canvas.drawRoundRect(mRect, tall / 2, tall / 2, mPaint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * A sketch of the player in one style, for the Player page's tiles: the cover, the words as bars,
     * the seek bar, the transport and the bottom row, each where that style puts it. The player always
     * sits on its cover's dark colours, so the sketch's own colours stay the same in either theme.
     */
    static final class StylePicture extends android.graphics.drawable.Drawable {
        private final boolean mGlacier;
        /** Glastic Glacier: the same picture, its buttons see-through glass with a light rim. */
        private final boolean mGlastic;
        private final boolean mMinimal;
        private final boolean mClassic;
        private final boolean mMetro;
        private final float mDp;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final android.graphics.Path mPath = new android.graphics.Path();

        StylePicture(Context context, int style) {
            mGlacier = style == StreamCloudMusic.STYLE_GLACIER || style == StreamCloudMusic.STYLE_GLASTIC;
            mMinimal = style == StreamCloudMusic.STYLE_MINIMAL;
            mGlastic = style == StreamCloudMusic.STYLE_GLASTIC;
            mClassic = style == StreamCloudMusic.STYLE_CLASSIC;
            mMetro = style == StreamCloudMusic.STYLE_METRO;
            mDp = context.getResources().getDisplayMetrics().density;
        }

        /** Glastic's light rim round a glass circle. */
        private void rimCircle(Canvas canvas, float cx, float cy, float r, float u) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(0.6f * u);
            mPaint.setColor(0x80FFFFFF);
            canvas.drawCircle(cx, cy, r, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }

        /** Glastic's light rim round {@code mRect}. */
        private void rimRect(Canvas canvas, float corner, float u) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(0.6f * u);
            mPaint.setColor(0x80FFFFFF);
            canvas.drawRoundRect(mRect, corner, corner, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float h = b.height() - 2 * mDp, w = Math.min(b.width() - 2 * mDp, h * 0.5f);
            float l = b.centerX() - w / 2, t = b.top + mDp, u = w / 100f; // u: a hundredth of the screen's width
            canvas.save();
            canvas.translate(l, t);
            // The screen: the cover's colour fading to near black.
            mRect.set(0, 0, w, h);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setShader(mMetro
                    ? new android.graphics.LinearGradient(0, 0, 0, h,
                            new int[] {0xFFB79B69, 0xFF4B3D25, 0xFF100D08}, null, android.graphics.Shader.TileMode.CLAMP)
                    : new android.graphics.LinearGradient(0, 0, 0, h, 0xFF6B3F86, 0xFF140F1C,
                            android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(mRect, 14 * u, 14 * u, mPaint);
            mPaint.setShader(null);
            if (mClassic) {
                drawClassic(canvas, w, h, u);
                canvas.restore();
                return;
            }
            if (mMetro) {
                drawMetro(canvas, w, h, u);
                canvas.restore();
                return;
            }
            if (mMinimal) {
                drawMinimal(canvas, w, h, u);
                canvas.restore();
                return;
            }
            float y = 8 * u;
            if (mGlacier) {
                fill(0x33FFFFFF);
                canvas.drawCircle(13 * u, y + 5 * u, 6 * u, mPaint);
                chevron(canvas, 13 * u, y + 5 * u, 2.4f * u);
                fill(0x33FFFFFF);
                canvas.drawCircle(87 * u, y + 5 * u, 6 * u, mPaint);
                fill(0xFFFFFFFF);
                for (int i = -1; i <= 1; i++) canvas.drawCircle(87 * u + i * 2 * u, y + 5 * u, 0.7f * u, mPaint);
            } else {
                fill(0x66FFFFFF);
                bar(canvas, 42 * u, y + 2 * u, 58 * u, y + 4 * u);
            }
            // The cover.
            y += mGlacier ? 16 * u : 10 * u;
            float cover = mGlacier ? 68 * u : 76 * u; // Glacier's taller stack: a smaller cover keeps play off the bar
            mRect.set(50 * u - cover / 2, y, 50 * u + cover / 2, y + cover);
            fill(0xFFFFFFFF); // the handle's alpha dimmed it
            mPaint.setShader(new android.graphics.LinearGradient(mRect.left, mRect.top, mRect.right, mRect.bottom,
                    0xFFFF8A65, 0xFFB03A8C, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(mRect, 6 * u, 6 * u, mPaint);
            mPaint.setShader(null);
            y = mRect.bottom + 12 * u;
            int soft = 0xFFD9B8F0;
            if (mGlacier) {
                // The sung line centred above a big bold title, the heart in a white circle.
                fill(0x99FFFFFF);
                bar(canvas, 26 * u, y, 74 * u, y + 3 * u);
                y += 9 * u;
                fill(0xFFFFFFFF);
                bar(canvas, 10 * u, y, 62 * u, y + 7 * u);
                fill(0x99FFFFFF);
                bar(canvas, 10 * u, y + 11 * u, 42 * u, y + 15 * u);
                fill(mGlastic ? 0x38FFFFFF : 0xFFF2F2F2);
                canvas.drawCircle(85 * u, y + 7 * u, 7 * u, mPaint);
                if (mGlastic) rimCircle(canvas, 85 * u, y + 7 * u, 7 * u, u);
                fill(0xFFFF4D85);
                canvas.drawCircle(85 * u, y + 7 * u, 2.8f * u, mPaint);
                y += 27 * u;
                // The wavy bar up to a round thumb, then a faint straight line.
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeCap(Paint.Cap.ROUND);
                mPaint.setStrokeWidth(2 * u);
                mPaint.setColor(soft);
                mPath.reset();
                for (float x = 10 * u; x <= 52 * u; x += u) {
                    float wy = y + (float) Math.sin((x - 10 * u) / (8 * u) * Math.PI * 2) * 2 * u;
                    if (x == 10 * u) mPath.moveTo(x, wy); else mPath.lineTo(x, wy);
                }
                canvas.drawPath(mPath, mPaint);
                mPaint.setColor(0x40FFFFFF);
                canvas.drawLine(56 * u, y, 90 * u, y, mPaint);
                fill(0xFFFFFFFF);
                canvas.drawCircle(53 * u, y, 4 * u, mPaint);
                y += 18 * u;
                // Round tonal prev and next, a big pill in the cover's colour to play.
                fill(soft & 0x33FFFFFF);
                canvas.drawCircle(18 * u, y, 9 * u, mPaint);
                canvas.drawCircle(82 * u, y, 9 * u, mPaint);
                if (mGlastic) {
                    rimCircle(canvas, 18 * u, y, 9 * u, u);
                    rimCircle(canvas, 82 * u, y, 9 * u, u);
                }
                fill(mGlastic ? soft & 0x73FFFFFF : soft);
                mRect.set(32 * u, y - 11 * u, 68 * u, y + 11 * u);
                canvas.drawRoundRect(mRect, 8 * u, 8 * u, mPaint);
                if (mGlastic) rimRect(canvas, 8 * u, u);
                fill(mGlastic ? 0xFFFFFFFF : 0xFF2A1638);
                play(canvas, 50 * u, y, 4.5f * u);
                fill(0xFFFFFFFF);
                skip(canvas, 18 * u, y, 2.6f * u, -1);
                skip(canvas, 82 * u, y, 2.6f * u, 1);
                // The dark segmented bottom bar.
                y = h - 16 * u;
                fill(mGlastic ? 0x1FFFFFFF : 0x59000000);
                mRect.set(8 * u, y - 8 * u, 92 * u, y + 8 * u);
                canvas.drawRoundRect(mRect, 8 * u, 8 * u, mPaint);
                if (mGlastic) rimRect(canvas, 8 * u, u);
                fill(mGlastic ? 0xFFFFFFFF : 0x1AFFFFFF); // Glastic: bare icons on the glass bar
                for (int i = 0; i < 4 && mGlastic; i++) canvas.drawCircle(20 * u + i * 20 * u, y, 1.6f * u, mPaint);
                for (int i = 0; i < 4 && !mGlastic; i++) {
                    float x = 10 * u + i * 20.5f * u;
                    mRect.set(x, y - 6 * u, x + 19 * u, y + 6 * u);
                    canvas.drawRoundRect(mRect, 6 * u, 6 * u, mPaint);
                }
            } else {
                // The title and artist to the left, like and more in glass circles to the right.
                fill(0xFFFFFFFF);
                bar(canvas, 12 * u, y, 58 * u, y + 5 * u);
                fill(0x99FFFFFF);
                bar(canvas, 12 * u, y + 9 * u, 40 * u, y + 12 * u);
                fill(0x33FFFFFF);
                canvas.drawCircle(70 * u, y + 6 * u, 6 * u, mPaint);
                canvas.drawCircle(84 * u, y + 6 * u, 6 * u, mPaint);
                fill(0xFFFFFFFF);
                canvas.drawCircle(70 * u, y + 6 * u, 2 * u, mPaint);
                for (int i = -1; i <= 1; i++) canvas.drawCircle(84 * u + i * 2 * u, y + 6 * u, 0.7f * u, mPaint);
                y += 24 * u;
                // The straight glowing bar.
                fill(0x40FFFFFF);
                bar(canvas, 12 * u, y - u, 88 * u, y + u);
                fill(0xFFFFFFFF);
                bar(canvas, 12 * u, y - u, 50 * u, y + u);
                mPaint.setShadowLayer(3 * u, 0, 0, 0xCCFFFFFF);
                canvas.drawCircle(50 * u, y, 2.5f * u, mPaint);
                mPaint.clearShadowLayer();
                y += 22 * u;
                // Plain prev and next around a round glass play.
                fill(0x33FFFFFF);
                canvas.drawCircle(50 * u, y, 12 * u, mPaint);
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(0.6f * u);
                mPaint.setColor(0x4DFFFFFF);
                canvas.drawCircle(50 * u, y, 12 * u, mPaint);
                fill(0xFFFFFFFF);
                play(canvas, 50 * u, y, 5 * u);
                skip(canvas, 22 * u, y, 3.5f * u, -1);
                skip(canvas, 78 * u, y, 3.5f * u, 1);
                // The bottom row: a glass circle each.
                y = h - 16 * u;
                fill(0x26FFFFFF);
                for (int i = 0; i < 5; i++) canvas.drawCircle(18 * u + i * 16 * u, y, 5.5f * u, mPaint);
            }
            canvas.restore();
        }

        /** Classic: the former Now Playing screen's centered square cover and compact control stack. */
        private void drawClassic(Canvas canvas, float w, float h, float u) {
            float y = 7 * u;
            fill(0x33FFFFFF);
            canvas.drawCircle(13 * u, y + 5 * u, 6 * u, mPaint);
            chevron(canvas, 13 * u, y + 5 * u, 2.4f * u);
            fill(0xFFFFFFFF);
            bar(canvas, 37 * u, y + 2 * u, 63 * u, y + 4 * u);
            fill(0x99FFFFFF);
            bar(canvas, 31 * u, y + 7 * u, 69 * u, y + 9 * u);

            float cover = 80 * u;
            y = 20 * u;
            mRect.set((w - cover) / 2f, y, (w + cover) / 2f, y + cover);
            mPaint.setShader(new android.graphics.LinearGradient(mRect.left, mRect.top, mRect.right, mRect.bottom,
                    0xFFFF8A65, 0xFFB03A8C, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(mRect, 7 * u, 7 * u, mPaint);
            mPaint.setShader(null);

            y += cover + 10 * u;
            fill(0xFFFFFFFF);
            bar(canvas, 10 * u, y, 66 * u, y + 6 * u);
            fill(0x99FFFFFF);
            bar(canvas, 10 * u, y + 9 * u, 48 * u, y + 13 * u);
            fill(0x33FFFFFF);
            canvas.drawCircle(81 * u, y + 5 * u, 5 * u, mPaint);
            canvas.drawCircle(92 * u, y + 5 * u, 5 * u, mPaint);
            y += 25 * u;

            fill(0x40FFFFFF);
            bar(canvas, 10 * u, y, 90 * u, y + 2 * u);
            fill(0xFFFFFFFF);
            bar(canvas, 10 * u, y, 52 * u, y + 2 * u);
            canvas.drawCircle(52 * u, y + u, 2.5f * u, mPaint);
            y += 6 * u;
            fill(0x80FFFFFF);
            bar(canvas, 10 * u, y, 24 * u, y + 2 * u);
            bar(canvas, 76 * u, y, 90 * u, y + 2 * u);
            y += 15 * u;

            fill(0x33FFFFFF);
            canvas.drawCircle(22 * u, y, 8 * u, mPaint);
            canvas.drawCircle(78 * u, y, 8 * u, mPaint);
            fill(0xFFFFD2E5);
            canvas.drawCircle(50 * u, y, 11 * u, mPaint);
            fill(0xFF321528);
            play(canvas, 50 * u, y, 4.5f * u);
            skip(canvas, 22 * u, y, 2.5f * u, -1);
            skip(canvas, 78 * u, y, 2.5f * u, 1);

            y = h - 16 * u;
            fill(0x40FFFFFF);
            mRect.set(8 * u, y - 8 * u, 92 * u, y + 8 * u);
            canvas.drawRoundRect(mRect, 8 * u, 8 * u, mPaint);
            fill(0xFFFFFFFF);
            for (int i = 0; i < 5; i++) canvas.drawCircle(18 * u + i * 16 * u, y, 1.7f * u, mPaint);
        }

        /** Metro: square cover, warm album-colour wash, side actions, capsule play and compact tools. */
        private void drawMetro(Canvas canvas, float w, float h, float u) {
            float y = 8 * u;
            fill(0x38FFFFFF);
            canvas.drawCircle(13 * u, y + 5 * u, 6 * u, mPaint);
            chevron(canvas, 13 * u, y + 5 * u, 2.4f * u);
            mRect.set(37 * u, y, 63 * u, y + 10 * u);
            canvas.drawRoundRect(mRect, 5 * u, 5 * u, mPaint);
            fill(0xFFFFFFFF);
            canvas.drawCircle(87 * u, y + 5 * u, 6 * u, mPaint);
            skip(canvas, 87 * u, y + 5 * u, 2.2f * u, 1);

            float cover = Math.min(82 * u, h * 0.38f);
            y = 25 * u;
            mRect.set((w - cover) / 2f, y, (w + cover) / 2f, y + cover);
            mPaint.setShader(new android.graphics.LinearGradient(mRect.left, mRect.top, mRect.right, mRect.bottom,
                    0xFFFFC889, 0xFFD78368, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(mRect, 4 * u, 4 * u, mPaint);
            mPaint.setShader(null);
            y = mRect.bottom + 12 * u;

            fill(0xFFFFFFFF);
            bar(canvas, 8 * u, y, 63 * u, y + 6 * u);
            fill(0xCFFFFFFF);
            bar(canvas, 8 * u, y + 9 * u, 40 * u, y + 13 * u);
            fill(0x35FFFFFF);
            canvas.drawCircle(77 * u, y + 5 * u, 6 * u, mPaint);
            canvas.drawCircle(91 * u, y + 5 * u, 6 * u, mPaint);
            fill(0xFFFFFFFF);
            canvas.drawCircle(77 * u, y + 5 * u, 2.1f * u, mPaint);
            canvas.drawCircle(91 * u, y + 5 * u, 2.1f * u, mPaint);
            y += 23 * u;

            fill(0x40FFFFFF);
            bar(canvas, 8 * u, y, 92 * u, y + 2.5f * u);
            fill(0xFFFFD08A);
            bar(canvas, 8 * u, y, 24 * u, y + 2.5f * u);
            mRect.set(17 * u, y - 5 * u, 18 * u, y + 5 * u);
            canvas.drawRoundRect(mRect, 0.5f * u, 0.5f * u, mPaint);
            y += 12 * u;
            fill(0xBFFFFFFF);
            bar(canvas, 8 * u, y, 18 * u, y + 2 * u);
            bar(canvas, 82 * u, y, 92 * u, y + 2 * u);
            y += 14 * u;

            fill(0x33000000);
            canvas.drawCircle(18 * u, y, 9 * u, mPaint);
            canvas.drawCircle(82 * u, y, 9 * u, mPaint);
            fill(0xFFFFD08A);
            mRect.set(29 * u, y - 10 * u, 71 * u, y + 10 * u);
            canvas.drawRoundRect(mRect, 10 * u, 10 * u, mPaint);
            fill(0xFF45331C);
            play(canvas, 50 * u, y, 4 * u);
            fill(0xFFF5E7C9);
            skip(canvas, 18 * u, y, 2.5f * u, -1);
            skip(canvas, 82 * u, y, 2.5f * u, 1);

            y = h - 14 * u;
            fill(0x55130F09);
            mRect.set(6 * u, y - 8 * u, 94 * u, y + 8 * u);
            canvas.drawRoundRect(mRect, 6 * u, 6 * u, mPaint);
            fill(0xFFFFE6BB);
            for (int i = 0; i < 5; i++) {
                float x = 17 * u + i * 18 * u;
                mRect.set(x - 4.5f * u, y - 4 * u, x + 4.5f * u, y + 4 * u);
                canvas.drawRoundRect(mRect, 2.4f * u, 2.4f * u, mPaint);
            }
        }

        /** Minimal: the cover from edge to edge melting into the page, a bold name, a capsule bar, bare icons. */
        private void drawMinimal(Canvas canvas, float w, float h, float u) {
            mPath.reset();
            mRect.set(0, 0, w, h);
            mPath.addRoundRect(mRect, 14 * u, 14 * u, android.graphics.Path.Direction.CW);
            canvas.save();
            canvas.clipPath(mPath);
            mPaint.setShader(new android.graphics.LinearGradient(0, 0, 0, 108 * u,
                    new int[] {0xFFFF8A65, 0xFFB03A8C, 0x00B03A8C}, new float[] {0f, 0.6f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, 108 * u, mPaint);
            mPaint.setShader(null);
            canvas.restore();
            fill(0x99FFFFFF);
            bar(canvas, 42 * u, 10 * u, 58 * u, 12 * u);
            float y = h - 100 * u;
            fill(0xFFFFFFFF);
            bar(canvas, 10 * u, y, 62 * u, y + 7 * u);
            canvas.drawCircle(75 * u, y + 6 * u, 2.6f * u, mPaint);
            for (int i = -1; i <= 1; i++) canvas.drawCircle(87 * u + i * 2.4f * u, y + 6 * u, 0.9f * u, mPaint);
            fill(0x99FFFFFF);
            bar(canvas, 10 * u, y + 11 * u, 40 * u, y + 14 * u);
            y += 28 * u;
            fill(0x47FFFFFF);
            bar(canvas, 10 * u, y - 1.5f * u, 90 * u, y + 1.5f * u);
            fill(0xFFFFFFFF);
            bar(canvas, 10 * u, y - 1.5f * u, 46 * u, y + 1.5f * u);
            y += 26 * u;
            play(canvas, 50 * u, y, 8 * u);
            skip(canvas, 22 * u, y, 4.5f * u, -1);
            skip(canvas, 78 * u, y, 4.5f * u, 1);
            fill(0xCCFFFFFF);
            for (int i = 0; i < 4; i++) canvas.drawCircle(17 * u + i * 22 * u, h - 14 * u, 2.2f * u, mPaint);
        }

        private void fill(int color) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(color);
        }

        private void bar(Canvas canvas, float l, float t, float r, float b) {
            mRect.set(l, t, r, b);
            canvas.drawRoundRect(mRect, (b - t) / 2, (b - t) / 2, mPaint);
        }

        private void play(Canvas canvas, float cx, float cy, float r) {
            mPath.reset();
            mPath.moveTo(cx - r * 0.7f, cy - r);
            mPath.lineTo(cx + r, cy);
            mPath.lineTo(cx - r * 0.7f, cy + r);
            mPath.close();
            canvas.drawPath(mPath, mPaint);
        }

        /** A skip arrow: a triangle toward {@code direction} and a bar at its tip. */
        private void skip(Canvas canvas, float cx, float cy, float r, int direction) {
            mPath.reset();
            mPath.moveTo(cx - direction * r, cy - r);
            mPath.lineTo(cx + direction * r * 0.6f, cy);
            mPath.lineTo(cx - direction * r, cy + r);
            mPath.close();
            canvas.drawPath(mPath, mPaint);
            float x = cx + direction * r * 0.8f;
            mRect.set(Math.min(x, x + direction * r * 0.35f), cy - r, Math.max(x, x + direction * r * 0.35f), cy + r);
            canvas.drawRect(mRect, mPaint);
        }

        private void chevron(Canvas canvas, float cx, float cy, float r) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setStrokeWidth(r * 0.55f);
            mPaint.setColor(0xFFFFFFFF);
            canvas.drawLine(cx - r, cy - r * 0.4f, cx, cy + r * 0.5f, mPaint);
            canvas.drawLine(cx, cy + r * 0.5f, cx + r, cy - r * 0.4f, mPaint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
