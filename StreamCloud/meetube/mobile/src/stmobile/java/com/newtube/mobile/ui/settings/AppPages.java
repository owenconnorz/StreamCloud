package com.newtube.mobile.ui.settings;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.providers.ContextMenuManager;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.providers.ContextMenuProvider;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.BackupSettingsPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.LanguageSettingsPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.BackupAndRestoreManager;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.prefs.SearchData;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.internal.MediaServiceData;
import com.newtube.mobile.CardMenuMigration;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.browse.HomeLayout;
import com.newtube.mobile.ui.browse.NavTabs;
import com.newtube.mobile.ui.common.AppIcon;
import com.newtube.mobile.ui.common.CountStyle;
import com.newtube.mobile.ui.common.Loader;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.common.NavStyle;
import com.newtube.mobile.ui.common.RefreshFeedback;
import com.newtube.mobile.ui.common.ThemeMode;
import com.newtube.mobile.ui.common.WatchedBar;
import com.newtube.mobile.ui.playback.WatchLook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The app-side pages of the phone Settings: General, Feeds (tabs, hidden videos, the video menu),
 * History and privacy, Backup. Every row here was checked against what the phone actually reads
 * (the 2026-10 audit); rows that only ever did something on a TV are not offered (their stored
 * values are left alone).
 */
public final class AppPages {
    private AppPages() {
    }

    // ---------------------------------------------------------------------------------------------
    // General
    // ---------------------------------------------------------------------------------------------

    static SettingsPages.Page general(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        GeneralData generalData = GeneralData.instance(context);
        SearchData searchData = SearchData.instance(context);

        LanguageSettingsPresenter language = LanguageSettingsPresenter.instance(context);
        rows.add(SettingsRow.fromRadio(language.createLanguageCategory(),
                context.getString(R.string.mobile_settings_language)).needsRestart());
        rows.add(SettingsRow.fromRadio(language.createCountryCategory(),
                context.getString(R.string.mobile_settings_country)).needsRestart());

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_voice_search),
                context.getString(R.string.mobile_settings_voice_search_summary),
                searchData::isInstantVoiceSearchEnabled, searchData::setInstantVoiceSearchEnabled));

        // MEETUBE(issue #637): the music note in Search; off, MeeTube never opens the mic.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_hum_search),
                context.getString(R.string.mobile_settings_hum_search_summary),
                () -> com.newtube.mobile.ui.search.HumSearch.isEnabled(context),
                on -> com.newtube.mobile.ui.search.HumSearch.setEnabled(context, on)));

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_24_hour),
                context.getString(R.string.mobile_settings_24_hour_summary),
                generalData::is24HourLocaleEnabled, generalData::set24HourLocaleEnabled).needsRestart());

        // MEETUBE(counts): K and M by default; lakh and crore, as YouTube writes them for India, here.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_indian_counts),
                context.getString(R.string.mobile_settings_indian_counts_summary),
                () -> CountStyle.isIndian(context), on -> CountStyle.setIndian(context, on)).needsRestart());

        // MEETUBE(issue #426): the pill that confirms a like, a save, a download.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_message_pills),
                context.getString(R.string.mobile_settings_message_pills_summary),
                () -> com.newtube.mobile.ui.common.MobileSnackbar.isEnabled(context),
                on -> com.newtube.mobile.ui.common.MobileSnackbar.setEnabled(context, on)));

        // MEETUBE(performance): every screen at the display's top refresh rate.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_performance)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_high_refresh),
                context.getString(R.string.mobile_settings_high_refresh_summary,
                        com.newtube.mobile.ui.common.HighRefresh.topRate(context)),
                () -> com.newtube.mobile.ui.common.HighRefresh.isEnabled(context), on -> {
                    com.newtube.mobile.ui.common.HighRefresh.setEnabled(context, on);
                    if (context instanceof android.app.Activity) {
                        com.newtube.mobile.ui.common.HighRefresh.apply((android.app.Activity) context);
                    }
                }));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_general), rows);
    }

    // ---------------------------------------------------------------------------------------------
    // Customization: how the app looks and what it shows where
    // ---------------------------------------------------------------------------------------------

    /**
     * MEETUBE(customize): five pages by topic, so a setting is where its name says (it was one
     * page of 40 rows). The pickers are tiles, a picture per option, and every switch has a
     * picture of what it turns on (Tiles).
     */
    static SettingsPages.Page customize(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_customize_theme),
                () -> context.getString(R.string.mobile_settings_customize_theme_summary), SettingsPages.CUSTOMIZE_THEME));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_customize_lists),
                () -> context.getString(R.string.mobile_settings_customize_lists_summary), SettingsPages.CUSTOMIZE_LISTS));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_customize_player),
                () -> context.getString(R.string.mobile_settings_customize_player_summary), SettingsPages.CUSTOMIZE_PLAYER));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_customize_nav),
                () -> context.getString(R.string.mobile_settings_customize_nav_summary), SettingsPages.CUSTOMIZE_NAV));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_customize_bars),
                () -> context.getString(R.string.mobile_settings_customize_bars_summary), SettingsPages.CUSTOMIZE_BARS));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_customize_effects),
                () -> context.getString(R.string.mobile_settings_customize_effects_summary), SettingsPages.CUSTOMIZE_EFFECTS));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize), rows);
    }

    /** Customize > Theme and colours: how the whole app looks. */
    static SettingsPages.Page customizeTheme(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        MainUIData mainUIData = MainUIData.instance(context);

        // MEETUBE(youtube mode): square video cards and the bottom bar docked flat, frosted.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_youtube_mode),
                context.getString(R.string.mobile_settings_youtube_mode_summary),
                () -> com.newtube.mobile.ui.common.YouTubeMode.isOn(context),
                on -> com.newtube.mobile.ui.common.YouTubeMode.setOn(context, on)).needsRestart(), Tiles.YOUTUBE_MODE));

        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_theme))
                .option(context.getString(R.string.mobile_theme_system), ThemeMode.SYSTEM)
                .option(context.getString(R.string.mobile_theme_light), ThemeMode.LIGHT)
                .option(context.getString(R.string.mobile_theme_dark), ThemeMode.DARK)
                .bind(ThemeMode::get, mode -> ThemeMode.set(context, mode)),
                132, Tiles.THEME_SYSTEM, Tiles.THEME_LIGHT, Tiles.THEME_DARK));

        // MEETUBE(accent): the accent colour palette, and the Player and Shorts progress lines, in one sheet.
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_progress_color),
                () -> ProgressColorSheet.summary(context), ProgressColorSheet::show));

        // MEETUBE(app icon): the launcher may take a few seconds to redraw it.
        rows.add(Tiles.ofFirst(SettingsRow.<String>choice(context.getString(R.string.mobile_settings_app_icon))
                .option(context.getString(R.string.mobile_app_icon_default), R.drawable.ic_meetube_mark_default,
                        com.newtube.mobile.ui.common.AppIcon.DEFAULT)
                .option(context.getString(R.string.mobile_app_icon_classic), R.drawable.ic_meetube_mark_classic,
                        com.newtube.mobile.ui.common.AppIcon.CLASSIC)
                .option(context.getString(R.string.mobile_app_icon_fantasy), R.drawable.ic_meetube_mark_art,
                        com.newtube.mobile.ui.common.AppIcon.FANTASY)
                .option(context.getString(R.string.mobile_app_icon_glass_heart), R.drawable.ic_meetube_mark_glass_heart,
                        com.newtube.mobile.ui.common.AppIcon.GLASS_HEART)
                .option(context.getString(R.string.mobile_app_icon_ruby), R.drawable.ic_meetube_mark_ruby, AppIcon.RUBY)
                .option(context.getString(R.string.mobile_app_icon_play), R.drawable.ic_meetube_mark_play, AppIcon.PLAY)
                .option(context.getString(R.string.mobile_app_icon_play_dark), R.drawable.ic_meetube_mark_play_dark, AppIcon.PLAY_DARK)
                .option(context.getString(R.string.mobile_app_icon_blaze), R.drawable.ic_meetube_mark_blaze, AppIcon.BLAZE)
                .option(context.getString(R.string.mobile_app_icon_red_crt), R.mipmap.app_icon_red_crt, AppIcon.RED_CRT)
                .option(context.getString(R.string.mobile_app_icon_chrome), R.mipmap.app_icon_chrome, AppIcon.CHROME)
                .option(context.getString(R.string.mobile_app_icon_pixel_play), R.mipmap.app_icon_pixel_play, AppIcon.PIXEL_PLAY)
                .option(context.getString(R.string.mobile_app_icon_starry_night), R.mipmap.app_icon_starry_night,
                        AppIcon.STARRY_NIGHT)
                .option(context.getString(R.string.mobile_app_icon_gta_vi), R.mipmap.app_icon_gta_vi, AppIcon.VICE_CITY)
                .bind(() -> AppIcon.current(context), icon -> AppIcon.set(context, icon)),
                88, 8,
                Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON,
                Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON, Tiles.ICON));

        // MEETUBE(app icon): the plate behind the floating icons (some launchers fill a missing one with black).
        // Hidden for the full-picture icons, which have no plate.
        if (AppIcon.hasBackground(context)) rows.add(SettingsRow.<String>choice(context.getString(R.string.mobile_settings_icon_background))
                .option(context.getString(R.string.mobile_icon_background_black), R.mipmap.app_icon, AppIcon.BACKGROUNDS[0])
                .option(context.getString(R.string.mobile_icon_background_white), R.mipmap.app_icon_white, AppIcon.BACKGROUNDS[1])
                .option(context.getString(R.string.mobile_icon_background_red), R.mipmap.app_icon_red, AppIcon.BACKGROUNDS[2])
                .option(context.getString(R.string.mobile_icon_background_glass), R.mipmap.app_icon_glass, AppIcon.BACKGROUNDS[3])
                .bind(() -> AppIcon.background(context), bg -> AppIcon.setBackground(context, bg)));

        // MEETUBE(loader): every spinner in the app, from this list; each tile spins its own.
        rows.add(Tiles.of(SettingsRow.<String>choice(context.getString(R.string.mobile_settings_loader))
                .option(context.getString(R.string.mobile_loader_neon), Loader.drawable(Loader.NEON), Loader.NEON)
                .option(context.getString(R.string.mobile_loader_frosted), Loader.drawable(Loader.FROSTED), Loader.FROSTED)
                .option(context.getString(R.string.mobile_loader_cookie), Loader.drawable(Loader.COOKIE), Loader.COOKIE)
                .option(context.getString(R.string.mobile_loader_frosted_cookie), Loader.drawable(Loader.FROSTED_COOKIE),
                        Loader.FROSTED_COOKIE)
                .option(context.getString(R.string.mobile_loader_liquid_ring), Loader.drawable(Loader.LIQUID_RING),
                        Loader.LIQUID_RING)
                .option(context.getString(R.string.mobile_loader_glass_orb), Loader.drawable(Loader.GLASS_ORB), Loader.GLASS_ORB)
                .option(context.getString(R.string.mobile_loader_morphing_blob), Loader.drawable(Loader.MORPHING_BLOB),
                        Loader.MORPHING_BLOB)
                .option(context.getString(R.string.mobile_loader_glass_orbit), Loader.drawable(Loader.GLASS_ORBIT),
                        Loader.GLASS_ORBIT)
                .bind(() -> Loader.current(context), loader -> Loader.set(context, loader)),
                80, Tiles.LOADER, Tiles.LOADER, Tiles.LOADER, Tiles.LOADER,
                Tiles.LOADER, Tiles.LOADER, Tiles.LOADER, Tiles.LOADER));

        // MEETUBE(font): every screen's text, MeeTube's and MeeTune's (AppFont; Android 8+).
        if (com.newtube.mobile.ui.common.AppFont.isSupported()) {
            SettingsRow.Choice<String> fonts = SettingsRow.<String>choice(context.getString(R.string.mobile_settings_font))
                    .option(AppFont.preview(context, AppFont.SYSTEM, context.getString(R.string.mobile_theme_system)), AppFont.SYSTEM);
            for (int i = 0; i < com.newtube.mobile.ui.common.AppFont.IDS.length; i++) {
                fonts.option(AppFont.preview(context, AppFont.IDS[i], AppFont.NAMES[i]), AppFont.IDS[i]);
            }
            rows.add(fonts.option(AppFont.preview(context, AppFont.CUSTOM, context.getString(R.string.mobile_settings_font_file)),
                            customFontHint(context), com.newtube.mobile.ui.common.AppFont.CUSTOM)
                    .bind(() -> com.newtube.mobile.ui.common.AppFont.current(context),
                            font -> com.newtube.mobile.ui.common.AppFont.set(context, font))
                    .needsRestart());
        }
        // MEETUBE(emoji, #486): an emoji font file under every font (AppFont; Android 12+).
        if (com.newtube.mobile.ui.common.AppFont.isEmojiSupported()) {
            String emojiName = com.newtube.mobile.ui.common.AppFont.emojiName(context);
            rows.add(SettingsRow.<String>choice(context.getString(R.string.mobile_settings_emoji))
                    .option(context.getString(R.string.mobile_theme_system), com.newtube.mobile.ui.common.AppFont.SYSTEM)
                    .option(context.getString(R.string.mobile_settings_emoji_file),
                            emojiName != null ? emojiName : context.getString(R.string.mobile_settings_emoji_file_hint),
                            com.newtube.mobile.ui.common.AppFont.EMOJI_FILE)
                    .bind(() -> com.newtube.mobile.ui.common.AppFont.currentEmoji(context),
                            emoji -> com.newtube.mobile.ui.common.AppFont.setEmoji(context, emoji))
                    .needsRestart());
        }

        rows.add(Tiles.slider(interfaceSize(context, mainUIData), mainUIData));

        // MEETUBE(card style): the glass cards Settings' groups and the You page's tiles sit on.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_card_style))
                .option(context.getString(R.string.mobile_card_style_plain), context.getString(R.string.mobile_card_style_plain_desc), com.newtube.mobile.ui.common.AccentCard.PLAIN)
                .option(context.getString(R.string.mobile_card_style_minimal),context.getString(R.string.mobile_card_style_minimal_desc), com.newtube.mobile.ui.common.AccentCard.MINIMAL)
                .option(context.getString(R.string.mobile_card_style_ember), context.getString(R.string.mobile_card_style_ember_desc), com.newtube.mobile.ui.common.AccentCard.CORNER_EMBER)
                .option(context.getString(R.string.mobile_card_style_frosted), context.getString(R.string.mobile_card_style_frosted_desc), com.newtube.mobile.ui.common.AccentCard.FROSTED_GLASS)
                .option(context.getString(R.string.mobile_card_style_mist), context.getString(R.string.mobile_card_style_mist_desc), com.newtube.mobile.ui.common.AccentCard.ACCENT_MIST)
                .option(context.getString(R.string.mobile_card_style_rim), context.getString(R.string.mobile_card_style_rim_desc), com.newtube.mobile.ui.common.AccentCard.LIT_RIM)
                .option(context.getString(R.string.mobile_card_style_dual), context.getString(R.string.mobile_card_style_dual_desc), com.newtube.mobile.ui.common.AccentCard.DUAL_LIGHT)
                .bind(() -> com.newtube.mobile.ui.common.AccentCard.style(context),
                        style -> com.newtube.mobile.ui.common.AccentCard.setStyle(context, style)));

        rows.add(cornersRow(context));

        rows.add(widgetGlass(context));

        // MEETUBE(launch): the animation played as the app opens.
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_launch_animation))
                .option(context.getString(R.string.mobile_launch_glass_tile), context.getString(R.string.mobile_launch_glass_tile_desc), R.drawable.avd_splash_glass, com.newtube.mobile.ui.common.LaunchSplash.GLASS_TILE)
                .option(context.getString(R.string.mobile_launch_glass_shadow), context.getString(R.string.mobile_launch_glass_shadow_desc), R.drawable.avd_splash_shadow, com.newtube.mobile.ui.common.LaunchSplash.GLASS_SHADOW)
                .option(context.getString(R.string.mobile_launch_trace), context.getString(R.string.mobile_launch_trace_desc), R.drawable.avd_splash_trace, com.newtube.mobile.ui.common.LaunchSplash.TRACE)
                .option(context.getString(R.string.mobile_launch_pill), context.getString(R.string.mobile_launch_pill_desc), R.drawable.avd_splash_pill, com.newtube.mobile.ui.common.LaunchSplash.PILL)
                .option(context.getString(R.string.mobile_launch_ripple), context.getString(R.string.mobile_launch_ripple_desc), R.drawable.avd_splash_ripple, com.newtube.mobile.ui.common.LaunchSplash.RIPPLE)
                .option(context.getString(R.string.mobile_launch_off), context.getString(R.string.mobile_launch_off_desc), R.drawable.ic_nav_home_outline, com.newtube.mobile.ui.common.LaunchSplash.OFF)
                .bind(() -> com.newtube.mobile.ui.common.LaunchSplash.style(context),
                        style -> com.newtube.mobile.ui.common.LaunchSplash.setStyle(context, style)),
                96, Tiles.SPLASH, Tiles.SPLASH, Tiles.SPLASH, Tiles.SPLASH, Tiles.SPLASH, Tiles.SPLASH));

        // MEETUBE(rgb glow): the light in the You page's top left, the accent's by default.
        rows.add(Tiles.of(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_you_glow))
                .option(context.getString(R.string.mobile_settings_tab_glow_accent),
                        context.getString(R.string.mobile_settings_you_glow_accent_desc), false)
                .option(context.getString(R.string.mobile_settings_you_glow_rgb),
                        context.getString(R.string.mobile_settings_you_glow_rgb_desc), true)
                .bind(() -> com.newtube.mobile.ui.common.RgbGlow.isRgb(context),
                        rgb -> com.newtube.mobile.ui.common.RgbGlow.setRgb(context, rgb)),
                88, Tiles.YOU_GLOW_ACCENT, Tiles.YOU_GLOW_RGB));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize_theme), rows);
    }

    /** MEETUBE(widget): how see-through the home screen widgets are, 0% clear to 100% solid. */
    private static SettingsRow widgetGlass(Context context) {
        String title = context.getString(R.string.mobile_settings_widget_glass);
        return SettingsRow.custom(title, (parent, page) -> {
            android.widget.LinearLayout root = Tiles.column(parent.getContext());
            android.widget.TextView summary = Tiles.heading(root, title);
            summary.setVisibility(android.view.View.VISIBLE);
            com.newtube.mobile.ui.common.GlassSlider slider = new com.newtube.mobile.ui.common.GlassSlider(parent.getContext());
            slider.setMax(100);
            slider.setProgress(com.newtube.mobile.ui.common.WidgetGlass.opacity(context));
            slider.setContentDescription(title);
            // The real Quick actions widget on a wallpaper-like backdrop, its glass following the slider.
            Context ui = parent.getContext();
            float dp = ui.getResources().getDisplayMetrics().density;
            android.widget.FrameLayout preview = new android.widget.FrameLayout(ui);
            android.graphics.drawable.GradientDrawable wallpaper = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    new int[] {0xFF0B2A5B, 0xFF2F6FB5, 0xFF8FC3E8, 0xFFE07A5F});
            wallpaper.setCornerRadius(20 * dp);
            preview.setBackground(wallpaper);
            preview.setClipToOutline(true);
            int pad = Math.round(14 * dp);
            preview.setPadding(pad, pad, pad, pad);
            android.view.View widget = android.view.LayoutInflater.from(ui).inflate(R.layout.widget_quick_actions, preview, false);
            ((android.widget.ImageView) widget.findViewById(R.id.widget_logo))
                    .setImageResource(com.newtube.mobile.ui.common.AppIcon.mark(context));
            android.widget.ImageView glass = widget.findViewById(R.id.widget_glass);
            preview.addView(widget, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, Math.round(140 * dp)));
            android.widget.LinearLayout.LayoutParams previewParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            previewParams.topMargin = Math.round(8 * dp);
            previewParams.bottomMargin = Math.round(4 * dp);
            root.addView(preview, previewParams);
            root.addView(slider, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            glass.setImageAlpha(Math.round(slider.getProgress() * 2.55f));
            // Shown as transparency: 100% opacity reads 0%.
            Runnable show = () -> summary.setText(String.format(Locale.US, "%d%%", 100 - slider.getProgress()));
            show.run();
            slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(android.widget.SeekBar s, int progress, boolean fromUser) {
                    if (fromUser) {
                        if (progress % 5 == 0) com.newtube.mobile.ui.common.Haptics.tick(s);
                        show.run();
                        glass.setImageAlpha(Math.round(progress * 2.55f));
                    }
                }

                @Override
                public void onStartTrackingTouch(android.widget.SeekBar s) {
                }

                @Override
                public void onStopTrackingTouch(android.widget.SeekBar s) {
                    com.newtube.mobile.ui.common.WidgetGlass.setOpacity(context, s.getProgress());
                }
            });
            return root;
        });
    }

    /**
     * MEETUBE(nav style): the bar's style, size and spacing over a live preview of it; a tap on the
     * preview's tabs plays the style's switch. MeeTune's bar takes the same settings.
     */
    private static SettingsRow navStyle(Context context) {
        String title = context.getString(R.string.mobile_settings_nav_style);
        return SettingsRow.custom(title, (parent, page) -> {
            Context ui = parent.getContext();
            float dp = ui.getResources().getDisplayMetrics().density;
            android.widget.LinearLayout root = Tiles.column(ui);
            android.widget.TextView summary = Tiles.heading(root, title);
            summary.setText(R.string.mobile_settings_nav_style_summary);
            summary.setVisibility(android.view.View.VISIBLE);

            NavStyle.Preview preview = new NavStyle.Preview(ui);
            android.widget.LinearLayout.LayoutParams previewParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            previewParams.topMargin = Math.round(10 * dp);
            root.addView(preview, previewParams);

            // The three styles as pills; the picked one is filled.
            android.widget.LinearLayout styles = new android.widget.LinearLayout(ui);
            android.widget.LinearLayout lensSection = new android.widget.LinearLayout(ui);
            lensSection.setOrientation(android.widget.LinearLayout.VERTICAL);
            int[] names = {R.string.mobile_settings_nav_style_meetube, R.string.mobile_settings_nav_style_glassy,
                    R.string.mobile_settings_nav_style_jelly};
            int[] values = {NavStyle.MEETUBE, NavStyle.GLASSY, NavStyle.JELLY};
            android.widget.TextView[] pills = new android.widget.TextView[names.length];
            int accent = ContextCompat.getColor(ui, R.color.mobile_color_primary);
            int onSurface = ContextCompat.getColor(ui, R.color.mobile_color_on_surface);
            Runnable light = () -> {
                int picked = NavStyle.pickedStyle(context);
                lensSection.setVisibility(picked == NavStyle.JELLY ? android.view.View.GONE : android.view.View.VISIBLE);
                for (int i = 0; i < pills.length; i++) {
                    boolean on = values[i] == picked;
                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setCornerRadius(999 * dp);
                    bg.setColor(on ? accent : 0);
                    bg.setStroke(Math.round(dp), on ? accent : (onSurface & 0x00FFFFFF) | 0x40000000);
                    pills[i].setBackground(bg);
                    pills[i].setTextColor(on ? 0xFFFFFFFF : onSurface);
                    pills[i].setSelected(on);
                }
            };
            for (int i = 0; i < names.length; i++) {
                android.widget.TextView pill = new android.widget.TextView(ui);
                pill.setText(names[i]);
                pill.setGravity(android.view.Gravity.CENTER);
                pill.setTextSize(13);
                pill.setSingleLine(true);
                pill.setEllipsize(android.text.TextUtils.TruncateAt.END);
                pill.setPadding(Math.round(8 * dp), 0, Math.round(8 * dp), 0);
                android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(0, Math.round(40 * dp), 1f);
                if (i > 0) lp.setMarginStart(Math.round(8 * dp));
                styles.addView(pill, lp);
                pills[i] = pill;
            }
            light.run();
            android.widget.LinearLayout.LayoutParams stylesParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            stylesParams.topMargin = Math.round(12 * dp);
            root.addView(styles, stylesParams);

            navSlider(root, context.getString(R.string.mobile_settings_nav_size),
                    NavStyle.SIZE_MIN, NavStyle.SIZE_MAX, NavStyle.size(context), "%d%%", value -> {
                        NavStyle.setSize(context, value);
                        preview.sync();
                    });
            navSlider(root, context.getString(R.string.mobile_settings_nav_spacing), 0,
                    NavStyle.SPACING_MAX, NavStyle.spacing(context), "%d dp", value -> {
                        NavStyle.setSpacing(context, value);
                        preview.sync();
                    });
            IntConsumer clearShown = navSlider(root, context.getString(R.string.mobile_settings_nav_clear), 0,
                    NavStyle.CLEAR_MAX, NavStyle.clear(context), "%d%%", value -> {
                        NavStyle.setClear(context, value);
                        preview.sync();
                    });
            IntConsumer blurShown = navSlider(root, context.getString(R.string.mobile_settings_nav_blur), 0,
                    NavStyle.BLUR_MAX, NavStyle.blur(context), "%d dp", value -> NavStyle.setBlur(context, value));

            root.addView(lensSection);
            android.widget.TextView lensTitle = new android.widget.TextView(ui);
            lensTitle.setText(R.string.mobile_settings_nav_lens);
            lensTitle.setTextColor(onSurface);
            lensTitle.setTextSize(14);
            lensTitle.setTypeface(lensTitle.getTypeface(), android.graphics.Typeface.BOLD);
            android.widget.LinearLayout.LayoutParams lensTitleParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            lensTitleParams.topMargin = Math.round(20 * dp);
            lensSection.addView(lensTitle, lensTitleParams);
            IntConsumer lensSizeShown = navSlider(lensSection, context.getString(R.string.mobile_settings_nav_lens_size),
                    NavStyle.LENS_SIZE_MIN, NavStyle.LENS_SIZE_MAX, NavStyle.lensSize(context), "%d%%",
                    value -> { NavStyle.setLensSize(context, value); preview.showLens(); });
            IntConsumer lensZoomShown = navSlider(lensSection, context.getString(R.string.mobile_settings_nav_lens_zoom),
                    NavStyle.LENS_ZOOM_MIN, NavStyle.LENS_ZOOM_MAX, NavStyle.lensZoom(context), "%d%%",
                    value -> { NavStyle.setLensZoom(context, value); preview.showLens(); });
            IntConsumer lensRefractionShown = navSlider(lensSection, context.getString(R.string.mobile_settings_nav_lens_refraction),
                    0, NavStyle.LENS_REFRACTION_MAX, NavStyle.lensRefraction(context), "%d dp",
                    value -> { NavStyle.setLensRefraction(context, value); preview.showLens(); });
            IntConsumer lensFrostShown = navSlider(lensSection, context.getString(R.string.mobile_settings_nav_lens_frost),
                    0, NavStyle.LENS_FROST_MAX, NavStyle.lensFrost(context), "%d%%",
                    value -> { NavStyle.setLensFrost(context, value); preview.showLens(); });
            IntConsumer lensClearShown = navSlider(lensSection, context.getString(R.string.mobile_settings_nav_lens_clear),
                    0, NavStyle.CLEAR_MAX, NavStyle.lensClear(context), "%d%%",
                    value -> { NavStyle.setLensClear(context, value); preview.showLens(); });

            for (int i = 0; i < pills.length; i++) {
                int value = values[i];
                pills[i].setOnClickListener(v -> {
                    NavStyle.setStyle(context, value);
                    light.run();
                    preview.sync();
                    clearShown.accept(NavStyle.clear(context));
                    blurShown.accept(NavStyle.blur(context));
                    lensSizeShown.accept(NavStyle.lensSize(context));
                    lensZoomShown.accept(NavStyle.lensZoom(context));
                    lensRefractionShown.accept(NavStyle.lensRefraction(context));
                    lensFrostShown.accept(NavStyle.lensFrost(context));
                    lensClearShown.accept(NavStyle.lensClear(context));
                });
            }
            return root;
        });
    }

    /**
     * MEETUBE(issue #528): the Default mini player's look: a page of the feed with the card in its
     * corner, drawn at the screen's proportions, following the Corners and Size sliders as they move.
     */
    private static SettingsRow miniLookRow(Context context) {
        String title = context.getString(R.string.mobile_settings_mini_look);
        return SettingsRow.custom(title, (parent, page) -> {
            Context ui = parent.getContext();
            float dp = ui.getResources().getDisplayMetrics().density;
            android.widget.LinearLayout root = Tiles.column(ui);
            android.widget.TextView summary = Tiles.heading(root, title);
            summary.setText(R.string.mobile_settings_mini_look_summary);
            summary.setVisibility(android.view.View.VISIBLE);

            android.widget.FrameLayout screen = new android.widget.FrameLayout(ui);
            android.graphics.drawable.GradientDrawable screenBg = new android.graphics.drawable.GradientDrawable();
            screenBg.setColor(ContextCompat.getColor(ui, R.color.mobile_color_background));
            screenBg.setStroke(Math.round(dp), ContextCompat.getColor(ui, R.color.mobile_color_divider));
            screenBg.setCornerRadius(18 * dp);
            screen.setBackground(screenBg);
            screen.setClipToOutline(true);
            // The feed under the card: a thumbnail and its title lines, in the theme's placeholder grey.
            int placeholder = ContextCompat.getColor(ui, R.color.mobile_color_placeholder);
            int[][] blocks = {{12, 12, 12, 104}, {12, 126, 120, 10}, {12, 142, 180, 8}};
            for (int[] b : blocks) {
                android.view.View block = new android.view.View(ui);
                android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
                shape.setColor(placeholder);
                shape.setCornerRadius((b == blocks[0] ? 10 : 4) * dp);
                block.setBackground(shape);
                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                        b == blocks[0] ? android.view.ViewGroup.LayoutParams.MATCH_PARENT : Math.round(b[2] * dp),
                        Math.round(b[3] * dp));
                lp.setMargins(Math.round(b[0] * dp), Math.round(b[1] * dp), Math.round(12 * dp), 0);
                screen.addView(block, lp);
            }
            // The card: a video's dark frame with the red progress line, as on the real one.
            com.google.android.material.card.MaterialCardView card = new com.google.android.material.card.MaterialCardView(ui);
            card.setCardBackgroundColor(android.graphics.Color.BLACK);
            card.setStrokeWidth(0);
            card.setPreventCornerOverlap(false);
            android.view.View frame = new android.view.View(ui);
            frame.setBackground(new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] {0xFF44506E, 0xFF1B1D26}));
            card.addView(frame, new android.widget.FrameLayout.LayoutParams(-1, -1));
            android.view.View progress = new android.view.View(ui);
            progress.setBackgroundColor(0xFFFF0000);
            card.addView(progress, new android.widget.FrameLayout.LayoutParams(-1, Math.max(1, Math.round(2 * dp)),
                    android.view.Gravity.BOTTOM));
            android.widget.FrameLayout.LayoutParams cardParams = new android.widget.FrameLayout.LayoutParams(0, 0,
                    android.view.Gravity.BOTTOM | android.view.Gravity.END);
            screen.addView(card, cardParams);

            int[] look = {com.newtube.mobile.ui.playback.MiniSize.cornerDp(context),
                    com.newtube.mobile.ui.playback.MiniSize.percent(context)};
            float screenWidth = ui.getResources().getDisplayMetrics().widthPixels;
            Runnable place = () -> {
                int w = screen.getWidth();
                if (w <= 0) {
                    return;
                }
                float scale = w / screenWidth; // the preview is the phone's screen, a little smaller
                int cw = Math.round(w * com.newtube.mobile.ui.playback.MiniSize.widthFraction(context, look[1]));
                cardParams.width = cw;
                cardParams.height = Math.round(cw * 9f / 16f);
                int margin = Math.round(8 * dp * scale);
                cardParams.setMargins(margin, margin, margin, margin);
                card.setLayoutParams(cardParams);
                card.setRadius(look[0] * dp * scale);
                card.setCardElevation(com.newtube.mobile.ui.playback.MiniSize.shadow(context) ? 8 * dp * scale : 0);
            };
            screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l != or - ol) {
                    v.post(place);
                }
            });
            android.widget.LinearLayout.LayoutParams screenParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, Math.round(230 * dp));
            screenParams.topMargin = Math.round(14 * dp);
            root.addView(screen, screenParams);

            String square = context.getString(R.string.mobile_settings_mini_corners_square);
            navSlider(root, context.getString(R.string.mobile_settings_mini_corners), 0, 32, look[0],
                    v -> v == 0 ? square : v + " dp", value -> {
                        look[0] = value;
                        com.newtube.mobile.ui.playback.MiniSize.setCornerDp(context, value);
                        place.run();
                    });
            int min = com.newtube.mobile.ui.playback.MiniSize.minPercent();
            int max = com.newtube.mobile.ui.playback.MiniSize.maxPercent(context);
            navSlider(root, context.getString(R.string.mobile_settings_mini_size), min, max,
                    Math.max(min, Math.min(max, look[1])), "%d%%", value -> {
                        look[1] = value;
                        com.newtube.mobile.ui.playback.MiniSize.setPercent(context, value);
                        place.run();
                    });
            return root;
        });
    }

    /** MEETUBE(issue #477): how round video cards and Shorts are, each its own slider. */
    private static SettingsRow cornersRow(Context context) {
        String title = context.getString(R.string.mobile_settings_corners);
        return SettingsRow.custom(title, (parent, page) -> {
            Context ui = parent.getContext();
            android.widget.LinearLayout root = Tiles.column(ui);
            android.widget.TextView summary = Tiles.heading(root, title);
            summary.setText(R.string.mobile_settings_corners_summary);
            summary.setVisibility(android.view.View.VISIBLE);
            // Before one is picked, the slider shows the theme's card corner (20 dp, 0 in OG Mode).
            android.util.TypedValue themed = new android.util.TypedValue();
            ui.getTheme().resolveAttribute(R.attr.meetubeCardCorner, themed, true);
            int themeDp = Math.round(themed.getDimension(ui.getResources().getDisplayMetrics())
                    / ui.getResources().getDisplayMetrics().density);
            // A video card and a Short side by side, their corners following the sliders.
            float dp = ui.getResources().getDisplayMetrics().density;
            android.widget.LinearLayout preview = new android.widget.LinearLayout(ui);
            preview.setGravity(android.view.Gravity.CENTER);
            com.google.android.material.card.MaterialCardView[] cards = new com.google.android.material.card.MaterialCardView[2];
            for (int i = 0; i < 2; i++) {
                com.google.android.material.card.MaterialCardView card = new com.google.android.material.card.MaterialCardView(ui);
                card.setCardBackgroundColor(ContextCompat.getColor(ui, R.color.mobile_color_placeholder));
                card.setCardElevation(0);
                card.setStrokeWidth(0);
                android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                        Math.round((i == 0 ? 171 : 68) * dp), Math.round((i == 0 ? 96 : 120) * dp));
                if (i > 0) lp.setMarginStart(Math.round(16 * dp));
                preview.addView(card, lp);
                cards[i] = card;
            }
            android.widget.LinearLayout.LayoutParams previewParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            previewParams.topMargin = Math.round(12 * dp);
            root.addView(preview, previewParams);
            for (boolean shorts : new boolean[] {false, true}) {
                com.google.android.material.card.MaterialCardView card = cards[shorts ? 1 : 0];
                int picked = com.newtube.mobile.ui.common.YouTubeMode.corner(context, shorts);
                card.setRadius((picked < 0 ? themeDp : picked) * dp);
                navSlider(root, context.getString(shorts ? R.string.mobile_settings_short_corners
                                : R.string.mobile_settings_video_corners), 0, 32, picked < 0 ? themeDp : picked, "%d dp",
                        value -> {
                            com.newtube.mobile.ui.common.YouTubeMode.setCorner(context, shorts, value);
                            card.setRadius(value * dp);
                        });
            }
            return root;
        });
    }

    /**
     * A labelled slider from {@code min} to {@code max} under the nav bar preview, saved as it moves;
     * returns what moves it to a new value without saving.
     */
    static IntConsumer navSlider(android.widget.LinearLayout root, String label, int min, int max, int value,
            String format, IntConsumer onChange) {
        return navSlider(root, label, min, max, value, v -> String.format(Locale.US, format, v), onChange);
    }

    private static IntConsumer navSlider(android.widget.LinearLayout root, String label, int min, int max, int value,
            java.util.function.IntFunction<String> format, IntConsumer onChange) {
        Context ui = root.getContext();
        float dp = ui.getResources().getDisplayMetrics().density;
        android.widget.TextView name = new android.widget.TextView(ui);
        name.setTextColor(ContextCompat.getColor(ui, R.color.mobile_color_on_surface));
        name.setTextSize(14);
        android.widget.LinearLayout.LayoutParams nameParams = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = Math.round(14 * dp);
        root.addView(name, nameParams);
        com.newtube.mobile.ui.common.GlassSlider slider = new com.newtube.mobile.ui.common.GlassSlider(ui);
        slider.setMax(max - min);
        slider.setProgress(value - min);
        slider.setContentDescription(label);
        Runnable show = () -> name.setText(label + "  ·  " + format.apply(slider.getProgress() + min));
        show.run();
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar s, int progress, boolean fromUser) {
                if (fromUser) {
                    if (progress % 5 == 0) com.newtube.mobile.ui.common.Haptics.tick(s);
                    show.run();
                    onChange.accept(progress + min);
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar s) {
            }
        });
        root.addView(slider, new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        return v -> {
            slider.setProgress(v - min);
            show.run();
        };
    }

    /** Customize > Home and video lists: how Home and every list of videos is laid out. */
    static SettingsPages.Page customizeLists(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        MainUIData mainUIData = MainUIData.instance(context);

        // MEETUBE(home-rows, issue #4): Home as one feed, or as SmartTube's rows of shelves.
        rows.add(Tiles.of(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_home_layout))
                .option(context.getString(R.string.mobile_settings_home_layout_feed),
                        context.getString(R.string.mobile_settings_home_layout_feed_desc), false)
                .option(context.getString(R.string.mobile_settings_home_layout_rows),
                        context.getString(R.string.mobile_settings_home_layout_rows_desc), true)
                .bind(() -> com.newtube.mobile.ui.browse.HomeLayout.isRows(context),
                        rowsOn -> com.newtube.mobile.ui.browse.HomeLayout.setRows(context, rowsOn)),
                132, Tiles.FEED, Tiles.SHELVES));

        // MEETUBE(issue #43): Home's Shorts rows as a sideways shelf, or left out as before.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_shorts),
                context.getString(R.string.mobile_settings_home_shorts_summary),
                () -> com.newtube.mobile.ui.browse.HomeLayout.isShortsShelf(context),
                on -> com.newtube.mobile.ui.browse.HomeLayout.setShortsShelf(context, on)), Tiles.FX_SHORTS));

        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_thumbnails))
                .option(context.getString(R.string.mobile_settings_thumbnails_default_short),
                        context.getString(R.string.mobile_settings_thumbnails_default), ClickbaitRemover.THUMB_QUALITY_DEFAULT)
                .option(context.getString(R.string.mobile_settings_thumbnails_start_short),
                        context.getString(R.string.mobile_settings_thumbnails_start), ClickbaitRemover.THUMB_QUALITY_START)
                .option(context.getString(R.string.mobile_settings_thumbnails_middle_short),
                        context.getString(R.string.mobile_settings_thumbnails_middle), ClickbaitRemover.THUMB_QUALITY_MIDDLE)
                .option(context.getString(R.string.mobile_settings_thumbnails_end_short),
                        context.getString(R.string.mobile_settings_thumbnails_end), ClickbaitRemover.THUMB_QUALITY_END)
                .bind(mainUIData::getThumbQuality, mainUIData::setThumbQuality),
                64, Tiles.THUMB_DEFAULT, Tiles.THUMB_START, Tiles.THUMB_MIDDLE, Tiles.THUMB_END));

        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_playlists_style))
                .option(context.getString(R.string.mobile_settings_playlists_style_grid_short),
                        context.getString(R.string.mobile_settings_playlists_style_grid), MainUIData.PLAYLISTS_STYLE_GRID)
                .option(context.getString(R.string.mobile_settings_playlists_style_rows_short),
                        context.getString(R.string.mobile_settings_playlists_style_rows), MainUIData.PLAYLISTS_STYLE_ROWS)
                .bind(mainUIData::getPlaylistsStyle, style -> {
                    mainUIData.setPlaylistsStyle(style);
                    BrowsePresenter.instance(context).updatePlaylistsStyle();
                }),
                132, Tiles.GRID, Tiles.LIST));

        // MEETUBE(issue #582): the ring around a channel with new videos, on Subscriptions.
        rows.add(Tiles.of(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_new_ring))
                .option(context.getString(R.string.mobile_settings_new_ring_accent), false)
                .option(context.getString(R.string.mobile_settings_new_ring_google), true)
                .bind(() -> com.newtube.mobile.ui.common.NewUploads.isRainbow(context),
                        rainbow -> com.newtube.mobile.ui.common.NewUploads.setRainbow(context, rainbow)),
                72, Tiles.NEW_RING_ACCENT, Tiles.NEW_RING_RAINBOW));

        // MEETUBE(list layout, issue #82): feeds, channels, playlists and search as cards or as rows;
        // issue #92: then a page at a time, each following this one until set.
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_video_layout_all))
                .option(context.getString(R.string.mobile_settings_video_layout_cards),
                        context.getString(R.string.mobile_settings_video_layout_cards_desc), HomeLayout.CARDS)
                .option(context.getString(R.string.mobile_settings_video_layout_list),
                        context.getString(R.string.mobile_settings_video_layout_list_desc), HomeLayout.LIST)
                .option(context.getString(R.string.mobile_settings_video_layout_grid),
                        context.getString(R.string.mobile_settings_video_layout_grid_desc), HomeLayout.GRID)
                .bind(() -> HomeLayout.videoLayout(context), layout -> HomeLayout.setVideoLayout(context, layout)),
                132, Tiles.FEED, Tiles.LIST, Tiles.GRID));
        videoLayoutPerPage(context, rows); // issue #92
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_video_menu),
                () -> context.getString(R.string.mobile_settings_video_menu_summary), SettingsPages.FEEDS_MENU));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize_lists), rows);
    }

    /** Issue #92: Cards or List for one page, or the same as All pages. */
    private static void videoLayoutPerPage(Context context, List<SettingsRow> rows) {
        String[] pages = {HomeLayout.PAGE_HOME, HomeLayout.PAGE_SUBSCRIPTIONS, HomeLayout.PAGE_LIBRARY,
                HomeLayout.PAGE_PLAYLISTS, HomeLayout.PAGE_CHANNELS, HomeLayout.PAGE_SEARCH, HomeLayout.PAGE_UP_NEXT};
        int[] titles = {R.string.mobile_settings_video_layout_home, R.string.mobile_settings_video_layout_subscriptions,
                R.string.mobile_settings_video_layout_library, R.string.mobile_settings_video_layout_playlists,
                R.string.mobile_settings_video_layout_channels, R.string.mobile_settings_video_layout_search,
                R.string.mobile_settings_video_layout_up_next};
        for (int i = 0; i < pages.length; i++) {
            String page = pages[i];
            rows.add(SettingsRow.<Integer>choice(context.getString(titles[i]))
                    .option(context.getString(R.string.mobile_settings_video_layout_follow), HomeLayout.FOLLOW)
                    .option(context.getString(R.string.mobile_settings_video_layout_cards), HomeLayout.CARDS)
                    .option(context.getString(R.string.mobile_settings_video_layout_list), HomeLayout.LIST)
                    .option(context.getString(R.string.mobile_settings_video_layout_grid), HomeLayout.GRID)
                    .bind(() -> HomeLayout.videoLayout(context, page), layout -> HomeLayout.setVideoLayout(context, page, layout)));
        }
    }

    /** Customize > Watch page and player. */
    static SettingsPages.Page customizePlayer(Context context) {
        List<SettingsRow> rows = new ArrayList<>();

        // MEETUBE(watch-look): the watch page compact (default) or as it was, and the player's buttons.
        rows.add(Tiles.of(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_watch_style))
                .option(context.getString(R.string.mobile_settings_watch_style_compact),
                        context.getString(R.string.mobile_settings_watch_style_compact_desc), false)
                .option(context.getString(R.string.mobile_settings_watch_style_classic),
                        context.getString(R.string.mobile_settings_watch_style_classic_desc), true)
                .bind(() -> WatchLook.isClassic(context), classic -> WatchLook.setClassic(context, classic))
                .needsRestart(), 132, Tiles.WATCH_COMPACT, Tiles.WATCH_CLASSIC));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_player_buttons),
                () -> context.getString(R.string.mobile_settings_player_buttons_summary), SettingsPages.PLAYER_BUTTONS));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_player_menu),
                () -> context.getString(R.string.mobile_settings_player_menu_summary), SettingsPages.PLAYER_MENU));

        // MEETUBE(issue #303): the landscape controls at the screen corners, over the black bars.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_controls_corners),
                context.getString(R.string.mobile_settings_controls_corners_summary),
                () -> com.newtube.mobile.ui.playback.MobilePlaybackActivity.cornerControls(context),
                on -> com.newtube.mobile.ui.playback.MobilePlaybackActivity.setCornerControls(context, on)),
                Tiles.BUTTONS_SEE_THROUGH));

        // MEETUBE(seek thumb): the player seek bar's dot, or a picture the user picks.
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_seek_thumb))
                .option(context.getString(R.string.mobile_settings_seek_thumb_dot), null,
                        com.newtube.mobile.ui.playback.SeekThumb.DOT)
                .option(context.getString(R.string.mobile_settings_seek_thumb_picture),
                        context.getString(R.string.mobile_settings_seek_thumb_picture_desc),
                        com.newtube.mobile.ui.playback.SeekThumb.PICTURE)
                .bind(() -> com.newtube.mobile.ui.playback.SeekThumb.type(context),
                        v -> com.newtube.mobile.ui.playback.SeekThumb.setType(context, v)),
                72, Tiles.SEEK_DOT, Tiles.SEEK_PICTURE));

        // MEETUBE(issue #200): the seek bar's line on the video's bottom edge while the controls hide.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_seek_line),
                context.getString(R.string.mobile_settings_seek_line_summary),
                () -> com.newtube.mobile.ui.playback.PlayerTimeBar.isLineOn(context),
                on -> com.newtube.mobile.ui.playback.PlayerTimeBar.setLineOn(context, on)), Tiles.FX_SEEK_LINE));
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_seek_tap),
                context.getString(R.string.mobile_settings_seek_tap_summary),
                () -> com.newtube.mobile.ui.playback.PlayerTimeBar.isTapSeekOn(context),
                on -> com.newtube.mobile.ui.playback.PlayerTimeBar.setTapSeekOn(context, on)), Tiles.FX_SEEK_TAP));

        // MEETUBE(most replayed): YouTube's graph of the most watched parts, over the dragged seek bar.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_most_replayed),
                context.getString(R.string.mobile_settings_most_replayed_summary),
                () -> com.newtube.mobile.ui.playback.MostReplayed.isOn(context),
                on -> com.newtube.mobile.ui.playback.MostReplayed.setOn(context, on)), Tiles.FX_HEATMAP));

        // MEETUBE(seek pill): off brings back the original double-tap ripple.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_seek_pill),
                context.getString(R.string.mobile_settings_seek_pill_summary),
                () -> com.newtube.mobile.ui.common.SeekStyle.isPill(context),
                on -> com.newtube.mobile.ui.common.SeekStyle.setPill(context, on)), Tiles.FX_SEEK_PILL));

        // MEETUBE(issue #188): the floating mini player's type (a pinch on the Default card sizes it).
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_mini_type))
                .option(context.getString(R.string.mobile_settings_mini_type_default),
                        context.getString(R.string.mobile_settings_mini_type_default_desc),
                        com.newtube.mobile.ui.playback.MiniSize.DEFAULT)
                .option(context.getString(R.string.mobile_settings_mini_type_pill),
                        context.getString(R.string.mobile_settings_mini_type_pill_desc),
                        com.newtube.mobile.ui.playback.MiniSize.PILL) // MEETUBE(issue #543)
                .option(context.getString(R.string.mobile_settings_mini_type_minimal), null,
                        com.newtube.mobile.ui.playback.MiniSize.MINIMAL)
                .option(context.getString(R.string.mobile_settings_mini_type_minimal2), null,
                        com.newtube.mobile.ui.playback.MiniSize.MINIMAL2)
                .option(context.getString(R.string.mobile_settings_mini_type_disabled),
                        context.getString(R.string.mobile_settings_mini_type_disabled_desc),
                        com.newtube.mobile.ui.playback.MiniSize.DISABLED)
                .bind(() -> com.newtube.mobile.ui.playback.MiniSize.type(context),
                        v -> com.newtube.mobile.ui.playback.MiniSize.setType(context, v)),
                72, Tiles.MINI_DEFAULT, Tiles.MINI_PILL, Tiles.MINI_MINIMAL, Tiles.MINI_MINIMAL2, Tiles.MINI_OFF));

        // MEETUBE(issue #528): the Default card's corners, size and shadow; the other types are
        // bars with a fixed shape, so these show only for Default.
        if (com.newtube.mobile.ui.playback.MiniSize.type(context) == com.newtube.mobile.ui.playback.MiniSize.DEFAULT) {
            rows.add(miniLookRow(context));
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_mini_shadow),
                    context.getString(R.string.mobile_settings_mini_shadow_summary),
                    () -> com.newtube.mobile.ui.playback.MiniSize.shadow(context),
                    on -> com.newtube.mobile.ui.playback.MiniSize.setShadow(context, on)));
            rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_mini_reset),
                    context.getString(R.string.mobile_settings_mini_reset_summary), page -> {
                        com.newtube.mobile.ui.playback.MiniSize.resetLook(context);
                        page.rebuild();
                    }));
        }

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize_player), rows);
    }

    /** Customize > Tabs and bars: the bottom tabs, the top bar and the menus. */
    static SettingsPages.Page customizeBars(Context context) {
        List<SettingsRow> rows = new ArrayList<>();

        // MEETUBE(home bar): the topic chips under Home's top bar. Its Cast and Notifications
        // buttons are in Tabs' top bar section (BarEditor, issue #326).
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_chips),
                context.getString(R.string.mobile_settings_home_chips_summary),
                () -> com.newtube.mobile.ui.common.HomeBar.chipsShown(context),
                on -> com.newtube.mobile.ui.common.HomeBar.setChipsShown(context, on)), Tiles.FX_TOP_BAR));

        // MEETUBE(fixed bars): the top bar and the nav bar stay put while a list scrolls.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_fixed_top),
                context.getString(R.string.mobile_settings_fixed_top_summary),
                () -> com.newtube.mobile.ui.common.NavHider.isFixed(context, true),
                on -> com.newtube.mobile.ui.common.NavHider.setFixed(context, true, on)), Tiles.FX_TOP_BAR));

        // MEETUBE(glass segmented): Home's topic chips and the search filters.
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_chip_style))
                .option(context.getString(R.string.mobile_settings_chip_style_segment),
                        context.getString(R.string.mobile_settings_chip_style_segment_desc),
                        com.newtube.mobile.ui.common.Glass.CHIPS_SEGMENT)
                .option(context.getString(R.string.mobile_settings_chip_style_pills),
                        context.getString(R.string.mobile_settings_chip_style_pills_desc),
                        com.newtube.mobile.ui.common.Glass.CHIPS_PILLS)
                .bind(() -> com.newtube.mobile.ui.common.Glass.chipStyle(context),
                        style -> com.newtube.mobile.ui.common.Glass.setChipStyle(context, style)),
                56, Tiles.CHIPS_SEGMENT, Tiles.CHIPS_PILLS));

        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_brand_name),
                context.getString(R.string.mobile_settings_brand_name_summary),
                () -> NavTabs.showBrandName(context), on -> NavTabs.setShowBrandName(context, on)), Tiles.FX_BRAND_NAME));

        // MEETUBE(app label): the brand pill's name, up to 10 characters.
        rows.add(SettingsRow.action(R.drawable.ic_menu_edit, context.getString(R.string.mobile_settings_brand_label),
                () -> com.newtube.mobile.ui.common.BrandLabel.summary(context, NavTabs.brandLabel(context)),
                page -> page.showDialog(com.newtube.mobile.ui.common.BrandLabel.ask(page.requireContext(),
                        NavTabs.brandLabel(context), context.getString(R.string.app_name), label -> {
                            NavTabs.setBrandLabel(context, label);
                            page.rebuild();
                        }))));
        rows.add(SettingsRow.custom(context.getString(R.string.mobile_settings_brand_font), (parent, page) ->
                com.newtube.mobile.ui.common.BrandLabel.preview(parent.getContext(), "meetube",
                        NavTabs.brandLabel(context), R.drawable.ic_meetube_mark_default)));
        rows.add(SettingsRow.action(R.drawable.ic_settings_font, context.getString(R.string.mobile_settings_brand_font),
                () -> com.newtube.mobile.ui.common.BrandLabel.fontName(context, "meetube"),
                page -> page.showDialog(com.newtube.mobile.ui.common.BrandLabel.askFont(page.requireContext(),
                        "meetube", page::rebuild))));
        rows.add(SettingsRow.action(R.drawable.ic_settings_font, context.getString(R.string.mobile_settings_brand_opacity),
                () -> com.newtube.mobile.ui.common.BrandLabel.opacityName(context, "meetube"),
                page -> page.showDialog(com.newtube.mobile.ui.common.BrandLabel.askOpacity(page.requireContext(),
                        "meetube", page::rebuild))));

        // MEETUBE(issue #181): off by default - the top pills slide away with the bottom bar.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_top_bar),
                context.getString(R.string.mobile_settings_top_bar_summary),
                () -> NavTabs.topBarAlwaysShown(context), on -> NavTabs.setTopBarAlwaysShown(context, on)), Tiles.FX_TOP_BAR));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize_bars), rows);
    }

    /**
     * MEETUBE(nav style): Customize > Nav bar styling: everything about the bottom bar in one place,
     * its style, size, glass, tab switch, glow and labels, and how it hides on a scroll.
     */
    static SettingsPages.Page customizeNav(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        // MEETUBE(youtube mode): its docked bar ignores the style, the lens and the Search bubble (it has
        // no Search tab to fold into); the glow, names and hiding still apply. A switch restarts the app.
        java.util.function.BooleanSupplier notOg = () -> !com.newtube.mobile.ui.common.YouTubeMode.isOn(context);
        if (!notOg.getAsBoolean()) { // a note's look, in sight (a note row waits behind its i)
            String note = context.getString(R.string.mobile_settings_nav_og_note);
            rows.add(SettingsRow.custom(note, (parent, page) -> {
                android.widget.TextView text = (android.widget.TextView) android.view.LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_mobile_settings_note, parent, false);
                text.setText(note);
                return text;
            }));
        }

        // MEETUBE(nav style): MeeTube, Glassy glass or Minimal jelly, its size and its side gap.
        rows.add(navStyle(context).enabledWhen(notOg));

        // MEETUBE(nav lens): the tab switch's lens and wiggle; off by default on a low-end phone.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_tab_motion),
                context.getString(R.string.mobile_settings_tab_motion_summary),
                () -> com.newtube.mobile.ui.common.NavLens.enabled(context),
                on -> com.newtube.mobile.ui.common.NavLens.setEnabled(context, on)), Tiles.FX_MOTION).enabledWhen(notOg));

        // MEETUBE(stretch, #489): pulled past its ends or up and down, the bar stretches (Android 10+).
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_bar_stretch),
                    context.getString(R.string.mobile_settings_bar_stretch_summary),
                    () -> com.newtube.mobile.ui.common.Stretch.barOn(context),
                    on -> com.newtube.mobile.ui.common.Stretch.setBarOn(context, on)).enabledWhen(notOg));
        }

        // MEETUBE(nav bloom, issue #47): a glow behind the lit tab, with or without Liquid glass.
        // The plain glow is grey on a light page: named for what it shows there.
        boolean light = com.newtube.mobile.ui.common.ThemeMode.isLight(context);
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_tab_glow))
                .option(context.getString(light ? R.string.mobile_settings_tab_glow_grey : R.string.mobile_settings_tab_glow_white),
                        context.getString(light ? R.string.mobile_settings_tab_glow_grey_desc : R.string.mobile_settings_tab_glow_white_desc),
                        com.newtube.mobile.ui.browse.NavBloom.MODE_WHITE)
                .option(context.getString(R.string.mobile_settings_tab_glow_tabs),
                        context.getString(R.string.mobile_settings_tab_glow_tabs_desc), com.newtube.mobile.ui.browse.NavBloom.MODE_TABS)
                .option(context.getString(R.string.mobile_settings_tab_glow_accent),
                        context.getString(R.string.mobile_settings_tab_glow_accent_desc), com.newtube.mobile.ui.browse.NavBloom.MODE_ACCENT)
                .option(context.getString(R.string.mobile_settings_tab_glow_off), null, com.newtube.mobile.ui.browse.NavBloom.MODE_OFF)
                .bind(() -> com.newtube.mobile.ui.browse.NavBloom.mode(context), mode -> com.newtube.mobile.ui.browse.NavBloom.setMode(context, mode)),
                56, Tiles.GLOW_WHITE, Tiles.GLOW_TABS, Tiles.GLOW_ACCENT, Tiles.GLOW_OFF));

        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_nav_labels),
                context.getString(R.string.mobile_settings_nav_labels_summary),
                () -> NavTabs.showLabels(context), on -> NavTabs.setShowLabels(context, on)), Tiles.FX_LABELS));

        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_fixed_nav),
                context.getString(R.string.mobile_settings_fixed_nav_summary),
                () -> com.newtube.mobile.ui.common.NavHider.isFixed(context, false),
                on -> com.newtube.mobile.ui.common.NavHider.setFixed(context, false, on)), Tiles.FX_MOTION));

        // MEETUBE(shorts nav): off, a short fills the whole screen and the bar slides away, as before.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_shorts_nav),
                context.getString(R.string.mobile_settings_shorts_nav_summary),
                () -> NavTabs.shortsNav(context), on -> NavTabs.setShortsNav(context, on)), Tiles.FX_MOTION));

        // MEETUBE(issue #511): what a scroll down folds the bar into: Search, the open tab and Search, or the tab.
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_scroll_circles))
                .option(context.getString(R.string.mobile_settings_scroll_circles_search),
                        context.getString(R.string.mobile_settings_scroll_circles_search_desc), NavTabs.CIRCLES_SEARCH)
                .option(context.getString(R.string.mobile_settings_scroll_circles_both),
                        context.getString(R.string.mobile_settings_scroll_circles_both_desc), NavTabs.CIRCLES_BOTH)
                .option(context.getString(R.string.mobile_settings_scroll_circles_tab),
                        context.getString(R.string.mobile_settings_scroll_circles_tab_desc), NavTabs.CIRCLES_TAB)
                .bind(() -> NavTabs.scrollCircles(context), circles -> NavTabs.setScrollCircles(context, circles))
                .enabledWhen(notOg));

        // MEETUBE(search fab): the corner Search floats to while a scroll has the bar slid away.
        rows.add(Tiles.of(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_search_fab))
                .option(context.getString(R.string.mobile_settings_search_fab_right), false)
                .option(context.getString(R.string.mobile_settings_search_fab_left), true)
                .bind(() -> NavTabs.searchFabLeft(context), left -> NavTabs.setSearchFabLeft(context, left)),
                132, Tiles.FAB_RIGHT, Tiles.FAB_LEFT).enabledWhen(notOg));

        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_tabs),
                () -> context.getString(R.string.mobile_settings_tabs_summary), SettingsPages.FEEDS_TABS));

        // MEETUBE(nav reset): the bar as older versions had it, every size at its default.
        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_nav_reset),
                context.getString(R.string.mobile_settings_nav_reset_summary), page -> {
                    NavStyle.reset(context);
                    page.rebuild();
                }));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize_nav), rows);
    }

    /** Customize > Effects: glass, glows, sounds and vibration. */
    static SettingsPages.Page customizeEffects(Context context) {
        List<SettingsRow> rows = new ArrayList<>();

        // MEETUBE(glass): the lens shader runs every frame something scrolls under the glass.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_liquid_glass),
                context.getString(R.string.mobile_settings_liquid_glass_summary),
                () -> com.newtube.mobile.ui.common.Glass.isLiquid(context),
                on -> com.newtube.mobile.ui.common.Glass.setLiquid(context, on)).needsRestart(), Tiles.FX_GLASS));

        // MEETUBE(progress glow): the light at the head of the seek bar and the cards' watched line.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_progress_glow),
                context.getString(R.string.mobile_settings_progress_glow_summary),
                () -> com.newtube.mobile.ui.common.GlowProgressBar.enabled(context),
                on -> com.newtube.mobile.ui.common.GlowProgressBar.setEnabled(context, on)), Tiles.FX_PROGRESS));

        // MEETUBE(search glow): the screen's edges when Search opens, and the query while typing.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_search_glow),
                context.getString(R.string.mobile_settings_search_glow_summary),
                () -> com.newtube.mobile.ui.search.SiriGlow.enabled(context),
                on -> com.newtube.mobile.ui.search.SiriGlow.setEnabled(context, on)), Tiles.FX_SEARCH));
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_typing_glow),
                context.getString(R.string.mobile_settings_typing_glow_summary),
                () -> com.newtube.mobile.ui.search.GlowEditText.enabled(context),
                on -> com.newtube.mobile.ui.search.GlowEditText.setEnabled(context, on)), Tiles.FX_TYPING));

        // MEETUBE(issue #132): the red watched line on thumbnails, which YouTube keeps sending even
        // with watch history paused.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_watched_bar),
                context.getString(R.string.mobile_settings_watched_bar_summary),
                () -> WatchedBar.isShown(context), on -> WatchedBar.setShown(context, on)).needsRestart(), Tiles.FX_WATCHED));

        // MEETUBE(badge icons): the waves before "Mix" and the note before a music video's time.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_badge_icons),
                context.getString(R.string.mobile_settings_badge_icons_summary),
                () -> com.newtube.mobile.ui.common.BadgeIcons.isShown(context),
                on -> com.newtube.mobile.ui.common.BadgeIcons.setShown(context, on)).needsRestart(), Tiles.FX_BADGES));

        rows.add(SettingsRow.divider());
        // MEETUBE(issue #120): the pop when a pull-to-refresh lets go; off by default.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_refresh_sound),
                context.getString(R.string.mobile_settings_refresh_sound_summary),
                () -> RefreshFeedback.isSoundOn(context), on -> RefreshFeedback.setSoundOn(context, on)), Tiles.FX_REFRESH));

        // MEETUBE(issue #409): the app's vibration has a page of its own - on/off and how strong.
        rows.add(Tiles.link(SettingsRow.page(context.getString(R.string.mobile_settings_haptics),
                () -> com.newtube.mobile.ui.common.Haptics.isOn(context)
                        ? strengthLabel(context, com.newtube.mobile.ui.common.Haptics.strength(context))
                        : context.getString(R.string.mobile_menu_off), SettingsPages.HAPTICS),
                Tiles.HAPTIC_MEDIUM, () -> com.newtube.mobile.ui.common.Haptics.isOn(context)));

        rows.add(SettingsRow.divider());
        // Sheets, side panels, menus and dialogs: frosted glass (default), AMOLED or Mist.
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_sheet_style))
                .option(context.getString(R.string.mobile_settings_sheet_glass),
                        context.getString(R.string.mobile_settings_sheet_glass_desc), com.newtube.mobile.ui.common.SheetGlass.STYLE_GLASS)
                .option(context.getString(R.string.mobile_settings_sheet_amoled),
                        context.getString(R.string.mobile_settings_sheet_amoled_desc), com.newtube.mobile.ui.common.SheetGlass.STYLE_AMOLED)
                .option(context.getString(R.string.mobile_settings_sheet_mist),
                        context.getString(R.string.mobile_settings_sheet_mist_desc), com.newtube.mobile.ui.common.SheetGlass.STYLE_MIST)
                .bind(() -> com.newtube.mobile.ui.common.SheetGlass.style(context),
                        style -> com.newtube.mobile.ui.common.SheetGlass.setStyle(context, style)),
                72, Tiles.SHEET_GLASS, Tiles.SHEET_AMOLED, Tiles.SHEET_MIST));

        rows.add(SettingsRow.divider());
        // MEETUBE(issue #471): snow, sakura or stars behind Home's cards, MeeTube's and MeeTune's.
        rows.add(Tiles.homeEffect(context));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_effect_home_only),
                context.getString(R.string.mobile_settings_home_effect_home_only_summary),
                () -> com.newtube.mobile.ui.common.HomeEffect.homeOnly(context),
                on -> com.newtube.mobile.ui.common.HomeEffect.setHomeOnly(context, on)));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_home_effect_note)));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_customize_effects), rows);
    }

    /** MEETUBE(issue #409): Haptics - the switch, and a strength that buzzes once as it is picked. */
    static SettingsPages.Page haptics(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        // MEETUBE(haptics): the app's vibration on taps, drags and holds; on by default.
        rows.add(Tiles.toggle(SettingsRow.toggle(context.getString(R.string.mobile_settings_haptics),
                context.getString(R.string.mobile_settings_haptics_summary),
                () -> com.newtube.mobile.ui.common.Haptics.isOn(context),
                on -> com.newtube.mobile.ui.common.Haptics.setOn(context, on)), Tiles.HAPTIC_MEDIUM));
        SettingsRow.Choice<Integer> strength = SettingsRow.choice(context.getString(R.string.mobile_settings_haptics_strength));
        for (int level : new int[] {com.newtube.mobile.ui.common.Haptics.LIGHT,
                com.newtube.mobile.ui.common.Haptics.MEDIUM, com.newtube.mobile.ui.common.Haptics.STRONG}) {
            strength.option(strengthLabel(context, level), level);
        }
        rows.add(Tiles.of(strength.bind(() -> com.newtube.mobile.ui.common.Haptics.strength(context), level -> {
            com.newtube.mobile.ui.common.Haptics.setStrength(context, level);
            com.newtube.mobile.ui.common.Haptics.preview(context);
        }), 72, Tiles.HAPTIC_LIGHT, Tiles.HAPTIC_MEDIUM, Tiles.HAPTIC_STRONG));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_haptics_shorts),
                context.getString(R.string.mobile_settings_haptics_shorts_summary),
                () -> com.newtube.mobile.ui.common.Haptics.shortsSwipe(context),
                on -> com.newtube.mobile.ui.common.Haptics.setShortsSwipe(context, on)));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_haptics), rows);
    }

    private static String strengthLabel(Context context, int level) {
        return context.getString(level == com.newtube.mobile.ui.common.Haptics.LIGHT ? R.string.mobile_settings_haptics_light
                : level == com.newtube.mobile.ui.common.Haptics.MEDIUM ? R.string.mobile_settings_haptics_medium
                : R.string.mobile_settings_haptics_strong);
    }

    /** MEETUBE(watch-look): which buttons the player shows (PlayerButton hides the rest). */
    static SettingsPages.Page playerButtons(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(ButtonsPreview.row(context)); // the player, edited in place
        // MEETUBE(glass, minimal buttons): the discs under the player's, Shorts' and the mini player's
        // buttons - see-through (default) or a frost of the video; none is each page's Glass circles switch.
        rows.add(Tiles.of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_player_buttons_look))
                .option(context.getString(R.string.mobile_settings_player_buttons_see_through),
                        context.getString(R.string.mobile_settings_player_buttons_see_through_desc),
                        com.newtube.mobile.ui.common.Glass.BUTTONS_SEE_THROUGH)
                .option(context.getString(R.string.mobile_settings_player_buttons_frosted),
                        context.getString(R.string.mobile_settings_player_buttons_frosted_desc),
                        com.newtube.mobile.ui.common.Glass.BUTTONS_FROSTED)
                .bind(() -> com.newtube.mobile.ui.common.Glass.playerButtons(context),
                        style -> com.newtube.mobile.ui.common.Glass.setPlayerButtons(context, style))
                .needsRestart(), 72, Tiles.BUTTONS_SEE_THROUGH, Tiles.FX_FROST));
        // the speed, quality and audio track buttons by the seek bar: "1x" text pills or round icons
        rows.add(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_player_pills_look))
                .option(context.getString(R.string.mobile_settings_player_pills_text),
                        context.getString(R.string.mobile_settings_player_pills_text_desc), false)
                .option(context.getString(R.string.mobile_settings_player_pills_icons),
                        context.getString(R.string.mobile_settings_player_pills_icons_desc), true)
                .bind(() -> com.newtube.mobile.ui.playback.WatchLook.iconPills(context),
                        icons -> com.newtube.mobile.ui.playback.WatchLook.setIconPills(context, icons)));
        // a speed button in the spot of Cast, Subtitles or Audio only (PlayerButton, placeSpeedButton)
        rows.add(SettingsRow.<String>choice(context.getString(R.string.mobile_settings_speed_button))
                .option(context.getString(R.string.mobile_settings_speed_button_off), "")
                .option(context.getString(R.string.mobile_settings_speed_button_instead,
                        context.getString(R.string.mobile_cast_button)), "mobile_player_cast")
                .option(context.getString(R.string.mobile_settings_speed_button_instead,
                        context.getString(R.string.mobile_player_subtitles)), "mobile_player_subtitles")
                .option(context.getString(R.string.mobile_settings_speed_button_instead,
                        context.getString(R.string.mobile_player_audio_only)), "mobile_player_audio")
                .bind(() -> com.newtube.mobile.ui.playback.WatchLook.speedReplaces(context),
                        key -> com.newtube.mobile.ui.playback.WatchLook.setSpeedReplaces(context, key)));
        // the order lists (#393) sit in ButtonsPreview, under the picture of their own tab
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_player_buttons_note)));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_player_buttons), rows);
    }

    /** The tab NewTube opens on: the enabled sections, then pinned channels and playlists. */
    private static SettingsRow startScreen(Context context) {
        SidebarService sidebar = SidebarService.instance(context);
        SettingsRow.Choice<Integer> choice = SettingsRow.choice(context.getString(R.string.mobile_settings_start_screen));
        // MEETUBE(issue #213): a removed Home is not offered; a start screen still set to it opens
        // the tab that took Home's place (MobileBrowseActivity), so that is what the row shows.
        boolean home = NavTabs.showHome(context);
        int landing = NavTabs.landingSectionId(context);
        Supplier<Integer> current = () -> {
            int boot = sidebar.getBootSectionId();
            return boot == MediaGroup.TYPE_HOME && !home && landing != NavTabs.NONE ? landing : boot;
        };
        int shown = current.get();
        for (Map.Entry<Integer, Integer> section : sidebar.getDefaultSections().entrySet()) {
            int sectionId = section.getValue();
            if (sectionId == MediaGroup.TYPE_SHORTS || sectionId == MediaGroup.TYPE_SETTINGS
                    || (sectionId == MediaGroup.TYPE_HOME && !home)
                    || (sectionId == MediaGroup.TYPE_CHANNEL_UPLOADS && sectionId != shown) // Subscriptions again
                    || (sectionId != shown && !sidebar.isSectionPinned(sectionId))) {
                continue;
            }
            choice.option(context.getString(sectionTitle(section.getKey())), sectionId);
        }
        for (Video item : sidebar.getPinnedItems()) {
            if (item != null && item.getTitle() != null) {
                choice.option(item.getTitle(), item.getId());
            }
        }
        return choice.bind(current, sidebar::setBootSectionId);
    }

    /**
     * UI scale. The TV list ran from 0.4x; on a phone the useful range is a step or two either way
     * of 1x (a value stored from the old list stays listed so the row still shows it).
     */
    /** MEETUBE(font): the loaded file's name, or how to load one; picking the option always opens the picker. */
    private static CharSequence customFontHint(Context context) {
        String name = com.newtube.mobile.ui.common.AppFont.customName(context);
        return name != null ? name : context.getString(R.string.mobile_settings_font_file_hint);
    }

    private static SettingsRow interfaceSize(Context context, MainUIData mainUIData) {
        List<Float> scales = new ArrayList<>();
        for (float scale : new float[] {0.8f, 0.85f, 0.9f, 0.95f, 1.0f, 1.05f, 1.1f, 1.15f, 1.2f, 1.25f, 1.3f}) {
            scales.add(scale);
        }
        float current = mainUIData.getUIScale();
        boolean listed = false;
        for (float scale : scales) {
            listed |= Math.abs(scale - current) < 0.001f;
        }
        if (!listed) {
            scales.add(current);
            Collections.sort(scales);
        }
        SettingsRow.Choice<Float> choice = SettingsRow.choice(context.getString(R.string.mobile_settings_interface_size));
        for (float scale : scales) {
            String label = String.format(Locale.US, "%d%%", Math.round(scale * 100));
            choice.option(Math.abs(scale - 1.0f) < 0.001f
                    ? context.getString(R.string.mobile_settings_default_value, label) : label, scale);
        }
        // Equality on the rounded percentage: the stored float may not be bit-identical.
        return choice.bind(() -> nearest(scales, mainUIData.getUIScale()), mainUIData::setUIScale).needsRestart();
    }

    private static Float nearest(List<Float> values, float value) {
        for (Float candidate : values) {
            if (Math.abs(candidate - value) < 0.001f) {
                return candidate;
            }
        }
        return value;
    }

    /** The section list keys Live by the upper-case badge string; the phone says "Live". */
    static int sectionTitle(int resId) {
        return resId == R.string.badge_live ? R.string.header_live : resId;
    }

    // ---------------------------------------------------------------------------------------------
    // Feeds
    // ---------------------------------------------------------------------------------------------

    static SettingsPages.Page feeds(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        MainUIData mainUIData = MainUIData.instance(context);

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_feed),
                context.getString(R.string.mobile_settings_home_feed_summary),
                () -> homeFeed(context), on -> setHomeFeed(context, on)));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_hidden),
                () -> hiddenSummary(context), SettingsPages.FEEDS_HIDDEN).summary(() -> hiddenSummary(context))); // a count: stays in sight

        rows.add(SettingsRow.divider());

        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_original_titles),
                context.getString(R.string.mobile_settings_original_titles_summary),
                // NEWTUBE(#45): no longer turns DeArrow titles off - both can be on; DeArrow's
                // crowd title wins and the original title is the fallback (Video.getTitle()).
                mainUIData::isUnlocalizedTitlesEnabled, mainUIData::setUnlocalizedTitlesEnabled));

        // On the phone these change what the feed holds, not its layout (both work): kept as choices.
        rows.add(SettingsRow.<Boolean>choice(context.getString(R.string.mobile_settings_pinned_channels))
                .option(context.getString(R.string.mobile_settings_pinned_channels_all), true)
                .option(context.getString(R.string.mobile_settings_pinned_channels_uploads), false)
                .bind(mainUIData::isPinnedChannelRowsEnabled, mainUIData::setPinnedChannelRowsEnabled)
                .needsRestart());

        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_channels_order))
                .option(context.getString(R.string.mobile_settings_channels_order_recent), MainUIData.CHANNEL_SORTING_LAST_VIEWED)
                .option(context.getString(R.string.mobile_settings_channels_order_name), MainUIData.CHANNEL_SORTING_NAME)
                .option(context.getString(R.string.mobile_settings_channels_order_new), MainUIData.CHANNEL_SORTING_NEW_CONTENT)
                .bind(mainUIData::getChannelCategorySorting, sorting -> {
                    mainUIData.setChannelCategorySorting(sorting);
                    BrowsePresenter.instance(context).updateChannelSorting();
                }));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_feeds), rows);
    }

    /** MEETUBE(issue #545): off, Home opens empty, with its chips. On by default. */
    @SuppressWarnings("deprecation")
    public static boolean homeFeed(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean("home_feed", true);
    }

    @SuppressWarnings("deprecation")
    private static void setHomeFeed(Context context, boolean on) {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit().putBoolean("home_feed", on).apply();
        BrowsePresenter.setHomeFeedOff(!on);
        if (BrowsePresenter.instance(context).isHomeSection()) {
            BrowsePresenter.instance(context).refresh(false);
        }
    }

    /** Which feeds exist, grouped the way the app shows them: bottom bar, You, Explore. */
    static SettingsPages.Page tabs(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        SidebarService sidebar = SidebarService.instance(context);

        rows.add(BarEditor.row(context)); // MEETUBE(bar editor): the bars as a stack to drag
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_tabs_bar_note)));
        // MEETUBE(bar reset): Home, Shorts, Search, Subs, You - Search in the bar, not on top.
        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_tabs_reset),
                context.getString(R.string.mobile_settings_tabs_reset_summary), page -> {
                    NavTabs.setLayout(context, MediaGroup.TYPE_SHORTS, MediaGroup.TYPE_SUBSCRIPTIONS, 1, false);
                    page.rebuild();
                }));
        rows.add(startScreen(context)); // MEETUBE(start screen): next to the bar it opens on
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_tabs_you)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_you_hide_email),
                context.getString(R.string.mobile_settings_you_hide_email_summary),
                () -> com.newtube.mobile.ui.browse.MobileBrowseActivity.isYouEmailHidden(context),
                on -> com.newtube.mobile.ui.browse.MobileBrowseActivity.setYouEmailHidden(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_you_nav_avatar),
                context.getString(R.string.mobile_settings_you_nav_avatar_summary),
                () -> com.newtube.mobile.ui.browse.MobileBrowseActivity.isYouAvatarShown(context),
                on -> com.newtube.mobile.ui.browse.MobileBrowseActivity.setYouAvatarShown(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.header_history), null,
                () -> sidebar.isSectionPinned(MediaGroup.TYPE_HISTORY),
                on -> BrowsePresenter.instance(context).enableSection(MediaGroup.TYPE_HISTORY, on)));
        rows.add(SettingsRow.header(context.getString(R.string.mobile_you_library)));
        rows.add(YouSectionEditor.row(context, true)); // MEETUBE(you order): save each group's order on drop
        rows.add(SettingsRow.header(context.getString(R.string.mobile_you_explore)));
        rows.add(YouSectionEditor.row(context, false));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_tabs_note)));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_tabs), rows);
    }

    /** "Upcoming on Home" / "3 kinds of videos" / "Nothing hidden". */
    private static CharSequence hiddenSummary(Context context) {
        MediaServiceData data = MediaServiceData.instance();
        int count = 0;
        for (int flag : HIDDEN_FLAGS) {
            if (data.isContentHidden(flag)) {
                count++;
            }
        }
        return count == 0 ? context.getString(R.string.mobile_settings_hidden_none)
                : context.getResources().getQuantityString(R.plurals.mobile_settings_hidden_count, count, count);
    }

    private static final int[] HIDDEN_FLAGS = {
            MediaServiceData.CONTENT_WATCHED_HOME,
            MediaServiceData.CONTENT_WATCHED_SUBSCRIPTIONS,
            MediaServiceData.CONTENT_UPCOMING_HOME,
            MediaServiceData.CONTENT_UPCOMING_SUBSCRIPTIONS,
            MediaServiceData.CONTENT_UPCOMING_CHANNEL,
            MediaServiceData.CONTENT_STREAMS_SUBSCRIPTIONS,
            MediaServiceData.CONTENT_WATCHED_WATCH_LATER,
    };

    static SettingsPages.Page hidden(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        MediaServiceData data = MediaServiceData.instance();

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_hidden_watched)));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_watched_home, 0, MediaServiceData.CONTENT_WATCHED_HOME));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_watched_subscriptions, 0, MediaServiceData.CONTENT_WATCHED_SUBSCRIPTIONS));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_watched_later,
                R.string.mobile_settings_hidden_watched_later_summary, MediaServiceData.CONTENT_WATCHED_WATCH_LATER));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_hidden_watched_note)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_hidden_upcoming)));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_upcoming_home, 0, MediaServiceData.CONTENT_UPCOMING_HOME));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_upcoming_subscriptions, 0, MediaServiceData.CONTENT_UPCOMING_SUBSCRIPTIONS));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_upcoming_channels, 0, MediaServiceData.CONTENT_UPCOMING_CHANNEL));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_hidden_live)));
        rows.add(hiddenToggle(context, data, R.string.mobile_settings_hidden_live_subscriptions, 0, MediaServiceData.CONTENT_STREAMS_SUBSCRIPTIONS));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_hidden), rows);
    }

    private static SettingsRow hiddenToggle(Context context, MediaServiceData data, int titleRes, int summaryRes, int flag) {
        return SettingsRow.toggle(context.getString(titleRes), summaryRes != 0 ? context.getString(summaryRes) : null,
                () -> data.isContentHidden(flag), on -> data.setContentHidden(flag, on));
    }

    /** MEETUBE(issue #597): the player's gear menu, one switch per row, for videos and for Shorts each. */
    static SettingsPages.Page playerMenu(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_player_menu_note)));
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_videos)));
        playerMenuRows(context, rows, false, WatchLook.VIDEO_MENU);
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_shorts)));
        playerMenuRows(context, rows, true, WatchLook.VIDEO_MENU);
        playerMenuRows(context, rows, true, WatchLook.SHORTS_MENU);
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_player_menu), rows);
    }

    private static void playerMenuRows(Context context, List<SettingsRow> rows, boolean shorts, int[] labels) {
        for (int label : labels) {
            String key = WatchLook.menuKey(context, shorts, label);
            rows.add(SettingsRow.toggle(context.getString(label), null,
                    () -> WatchLook.isShown(context, key), on -> WatchLook.setShown(context, key, on)));
        }
    }

    /**
     * The "⋮" menu on videos and the long-press menu on tabs: one switch per item, grouped by what
     * it does instead of the menu's order. Left out: items whose switch the phone ignores (Return to
     * background video and Open playlist always show when they apply; Move section up follows Move
     * section down), and the ones PhoneOnlyPrefs keeps off: two broken there (Open comments, Pause
     * history) and three from the TV (QR code, the TV's account picker, Check for updates, in About).
     * No per-item position picker: "Usual order" puts back the phone's order.
     */
    static SettingsPages.Page videoMenu(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        MainUIData data = MainUIData.instance(context);

        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_video_menu_note)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_menu_play)));
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_PLAY_NEXT, R.string.play_next);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_ADD_TO_QUEUE, R.string.mobile_settings_menu_queue_add);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_SHOW_QUEUE, R.string.action_playback_queue);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_PLAY_VIDEO_INCOGNITO, R.string.play_video_incognito);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_PLAY_FROM_START, R.string.play_from_start);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_PLAY_VIDEO, R.string.play_video);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_STREAM_REMINDER, R.string.set_stream_reminder);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_menu_save)));
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_ADD_TO_WATCH_LATER, R.string.add_video_to_watch_later);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_ADD_TO_PLAYLIST, R.string.dialog_add_to_playlist);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_RECENT_PLAYLIST, R.string.mobile_settings_menu_recent_playlist);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_ADD_TO_NEW_PLAYLIST, R.string.add_video_to_new_playlist);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_DOWNLOAD, R.string.dialog_download);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_MARK_AS_WATCHED, R.string.mark_as_watched);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_REMOVE_FROM_HISTORY, R.string.remove_from_history);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_menu_channel)));
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_OPEN_CHANNEL, R.string.open_channel);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_SUBSCRIBE, R.string.subscribe_to_channel);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_PIN_TO_SIDEBAR, R.string.pin_unpin_from_sidebar);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_NOT_INTERESTED, R.string.not_interested);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_NOT_RECOMMEND_CHANNEL, R.string.not_recommend_channel);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_REMOVE_FROM_SUBSCRIPTIONS, R.string.mobile_settings_menu_hide_subscriptions);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_BLOCK_CHANNEL, R.string.dialog_block_channel);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_EXCLUDE_FROM_CONTENT_BLOCK, R.string.content_block_exclude_channel);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_menu_share)));
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_SHARE_LINK, R.string.share_link);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_SHARE_EMBED_LINK, R.string.share_embed_link);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_OPEN_DESCRIPTION, R.string.action_video_info);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_menu_playlists)));
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_SAVE_REMOVE_PLAYLIST, R.string.mobile_settings_menu_save_playlist);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_CREATE_PLAYLIST, R.string.create_playlist);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_RENAME_PLAYLIST, R.string.rename_playlist);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_PLAYLIST_ORDER, R.string.playlist_order);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_menu_tabs)));
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_MOVE_SECTION_DOWN, R.string.mobile_settings_menu_move_section);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_RENAME_SECTION, R.string.rename_section);
        menuToggle(context, rows, data, MainUIData.MENU_ITEM_CLEAR_HISTORY, R.string.clear_history);
        for (ContextMenuProvider provider : new ContextMenuManager(context).getProviders()) {
            menuToggle(context, rows, data, provider.getId(), provider.getTitleResId());
        }

        // Shown only to people whose menu was reordered (by the old per-item picker).
        List<Long> stock = data.getDefaultMenuItemsOrder();
        List<Long> usual = CardMenuMigration.phoneOrder(stock);
        List<Long> current = data.getMenuItemsOrdered();
        if (current.size() < usual.size() || !current.subList(0, usual.size()).equals(usual)) {
            rows.add(SettingsRow.divider());
            rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_menu_usual_order),
                    context.getString(R.string.mobile_settings_menu_usual_order_summary),
                    page -> {
                        data.setMenuItemsOrder(usual);
                        page.rebuild();
                        MobileSnackbar.show(context, R.string.mobile_settings_menu_usual_order_done);
                    }));
        }

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_video_menu), rows);
    }

    private static void menuToggle(Context context, List<SettingsRow> rows, MainUIData data, long item, int titleRes) {
        rows.add(SettingsRow.toggle(context.getString(titleRes), null,
                () -> data.isMenuItemEnabled(item),
                on -> {
                    if (on) {
                        data.setMenuItemEnabled(item);
                    } else {
                        data.setMenuItemDisabled(item);
                    }
                }));
    }

    // ---------------------------------------------------------------------------------------------
    // History and privacy
    // ---------------------------------------------------------------------------------------------

    static SettingsPages.Page privacy(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        GeneralData generalData = GeneralData.instance(context);
        SearchData searchData = SearchData.instance(context);
        boolean signedIn = MediaServiceManager.instance().getSelectedAccount() != null;

        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_watch_history))
                .option(context.getString(R.string.mobile_settings_watch_history_auto),
                        context.getString(R.string.mobile_settings_watch_history_auto_desc), GeneralData.HISTORY_AUTO)
                .option(context.getString(R.string.mobile_settings_watch_history_on),
                        context.getString(R.string.mobile_settings_watch_history_on_desc), GeneralData.HISTORY_ENABLED)
                .option(context.getString(R.string.mobile_settings_watch_history_off),
                        context.getString(R.string.mobile_settings_watch_history_off_desc), GeneralData.HISTORY_DISABLED)
                .option(context.getString(R.string.mobile_settings_watch_history_off_shown),
                        context.getString(R.string.mobile_settings_watch_history_off_shown_desc), GeneralData.HISTORY_DISABLED_SHOWN)
                .bind(generalData::getHistoryState, state -> {
                    generalData.setHistoryState(state);
                    MediaServiceManager.instance().enableHistory(state == GeneralData.HISTORY_AUTO || state == GeneralData.HISTORY_ENABLED);
                }));

        // The TV's "Hide Shorts from history", as the phone's own row (PhoneOnlyPrefs keeps it).
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_history_hide_shorts),
                context.getString(R.string.mobile_settings_history_hide_shorts_summary),
                () -> com.newtube.mobile.PhoneOnlyPrefs.hidesHistoryShorts(context),
                hide -> com.newtube.mobile.PhoneOnlyPrefs.setHidesHistoryShorts(context, hide)));
        if (signedIn) {
            rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_clear_watch_history),
                    context.getString(R.string.mobile_settings_clear_watch_history_summary),
                    page -> confirm(page, R.string.mobile_settings_clear_watch_history_confirm,
                            R.string.mobile_settings_clear_watch_history_body, R.string.mobile_settings_clear,
                            () -> MediaServiceManager.instance().clearHistory(context, () ->
                                    MobileSnackbar.show(context, R.string.mobile_settings_cleared)))));
        }

        rows.add(SettingsRow.divider());

        // The searches NewTube keeps on the phone (signed in or not); Search also clears them
        // whenever it closes while this is on, as the old dialog did when it closed.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_search_history_off),
                context.getString(R.string.mobile_settings_search_history_off_summary),
                searchData::isSearchHistoryDisabled, off -> {
                    searchData.setSearchHistoryDisabled(off);
                    if (off) {
                        MediaServiceManager.instance().clearSearchHistory();
                        SettingsSearch.forgetAll(context);
                    }
                }));

        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_clear_search_history),
                context.getString(R.string.mobile_settings_clear_search_history_summary),
                page -> confirm(page, R.string.mobile_settings_clear_search_history_confirm,
                        R.string.mobile_settings_clear_search_history_body, R.string.mobile_settings_clear,
                        () -> {
                            MediaServiceManager.instance().clearSearchHistory();
                            SettingsSearch.forgetAll(context);
                            MobileSnackbar.show(context, R.string.mobile_settings_cleared);
                        })));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_privacy), rows);
    }

    /** A confirmation whose button repeats the verb ("Clear"), red because it deletes something. */
    static void confirm(@NonNull SettingsPageFragment page, int titleRes, int bodyRes, int buttonRes, Runnable onConfirm) {
        page.showDialog(new MaterialAlertDialogBuilder(page.requireContext(), R.style.MobileAlertDialog)
                .setTitle(titleRes)
                .setMessage(bodyRes)
                .setPositiveButton(buttonRes, (dialog, which) -> onConfirm.run())
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }

    // ---------------------------------------------------------------------------------------------
    // Backup
    // ---------------------------------------------------------------------------------------------

    static SettingsPages.Page backup(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        GeneralData generalData = GeneralData.instance(context);
        // Read without BackupSettingsPresenter: while that exists the auto-backup worker only
        // retries (the TV dialog released it on close), so it is created for an action and let go.
        BackupAndRestoreManager paths = new BackupAndRestoreManager(context);
        String backupPath = paths.getBackupRootPath();
        String restorePath = paths.getRestoreRootPath();

        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_backup_now),
                backupPath != null ? context.getString(R.string.mobile_settings_backup_now_summary, shortPath(backupPath)) : null,
                page -> {
                    BackupSettingsPresenter.instance(page.requireContext()).backupLocal();
                    BackupSettingsPresenter.unhold();
                    MobileSnackbar.show(context, R.string.mobile_settings_backup_done);
                }));

        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_restore),
                restorePath != null ? context.getString(R.string.mobile_settings_restore_summary, shortPath(restorePath)) : null,
                page -> {
                    BackupSettingsPresenter.instance(page.requireContext()).restoreLocal();
                    BackupSettingsPresenter.unhold();
                }));

        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_auto_backup))
                .option(context.getString(R.string.mobile_settings_auto_backup_off), -1)
                .option(context.getString(R.string.once_a_day), 1)
                .option(context.getString(R.string.once_a_week), 7)
                .option(context.getString(R.string.once_a_month), 30)
                .bind(generalData::getLocalDriveBackupFreqDays,
                        days -> {
                            BackupSettingsPresenter.instance(context).setAutoBackupDays(days);
                            BackupSettingsPresenter.unhold();
                        }));

        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_backup_note)));

        // MEETUBE(settings-transfer): settings only, as a file to keep, send a friend, or load.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_transfer)));
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_transfer_include))
                .option(context.getString(R.string.mobile_settings_transfer_meetube), SettingsTransferActivity.SCOPE_MEETUBE)
                .option(context.getString(R.string.mobile_settings_transfer_meetune), SettingsTransferActivity.SCOPE_MEETUNE)
                .option(context.getString(R.string.mobile_settings_transfer_both), SettingsTransferActivity.SCOPE_BOTH)
                .bind(() -> SettingsTransferActivity.scope(context), scope -> SettingsTransferActivity.setScope(context, scope)));
        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_transfer_export),
                context.getString(R.string.mobile_settings_transfer_export_summary),
                page -> SettingsTransferActivity.export(page.requireContext())));
        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_transfer_share),
                context.getString(R.string.mobile_settings_transfer_share_summary),
                page -> SettingsTransferActivity.share(page.requireContext())));
        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_transfer_import),
                context.getString(R.string.mobile_settings_transfer_import_summary),
                page -> confirm(page, R.string.mobile_settings_transfer_import, R.string.mobile_settings_transfer_import_confirm,
                        R.string.mobile_settings_transfer_import_button,
                        () -> SettingsTransferActivity.importFile(page.requireContext()))));

        return new SettingsPages.Page(context.getString(R.string.mobile_settings_backup), rows);
    }

    /**
     * "/storage/emulated/0/Documents/SmartTubeBackup/<pkg>_<date>.zip" -> "Documents/SmartTubeBackup":
     * the folder to look in, not the file name of the next backup.
     */
    private static String shortPath(String path) {
        if (path.endsWith(".zip") && path.lastIndexOf('/') > 0) {
            path = path.substring(0, path.lastIndexOf('/'));
        }
        String prefix = "/storage/emulated/0/";
        return path.startsWith(prefix) ? path.substring(prefix.length()) : path;
    }
}
