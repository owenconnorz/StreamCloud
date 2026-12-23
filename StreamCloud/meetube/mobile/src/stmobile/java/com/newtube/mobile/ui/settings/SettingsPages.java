package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import com.liskovsoft.appupdatechecker2.AppUpdateChecker;
import com.liskovsoft.sharedutils.helpers.AppInfoHelpers;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AppUpdatePresenter;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.about.AboutShareRows;
import com.newtube.mobile.ui.common.ThemeMode;

import com.newtube.mobile.ui.common.BatterySaver;

import java.util.ArrayList;
import java.util.List;

/**
 * The phone Settings tree (issue #2), modelled on YouTube's: a top level of sections with icons,
 * each opening one short page. Pages are built on demand from the prefs classes; page ids are plain
 * strings so a recreated screen rebuilds the same pages.
 *
 * <pre>
 * Settings
 *   [ Search settings ]          (SettingsSearchFragment: every row of every page)
 *   App:    General · Customization · Feeds · History and privacy · Downloads · Notifications
 *   Video:  Playback · Video quality · Audio quality · Captions · SponsorBlock · DeArrow
 *   Other:  Backup and restore · Advanced · About
 * </pre>
 */
public final class SettingsPages {
    public static final String ROOT = "root";
    public static final String GENERAL = "general";
    public static final String CUSTOMIZE = "customize";
    public static final String CUSTOMIZE_THEME = "customize_theme";
    public static final String CUSTOMIZE_LISTS = "customize_lists";
    public static final String CUSTOMIZE_PLAYER = "customize_player";
    public static final String CUSTOMIZE_BARS = "customize_bars";
    public static final String CUSTOMIZE_NAV = "customize_nav";
    public static final String CUSTOMIZE_EFFECTS = "customize_effects";
    public static final String HAPTICS = "haptics"; // MEETUBE(issue #409)
    public static final String FEEDS = "feeds";
    public static final String FEEDS_TABS = "feeds_tabs";
    public static final String FEEDS_HIDDEN = "feeds_hidden";
    public static final String FEEDS_MENU = "feeds_menu";
    public static final String PLAYER_BUTTONS = "player_buttons";
    public static final String PLAYER_MENU = "player_menu"; // MEETUBE(issue #597)
    public static final String PRIVACY = "privacy";
    public static final String PLAYBACK = "playback";
    public static final String FULLSCREEN_INFO = "fullscreen_info"; // MEETUBE(issue #599)
    public static final String PREVIEWS = "previews";
    public static final String QUALITY = "quality";
    public static final String AUDIO = "audio";
    public static final String CAPTIONS = "captions";
    public static final String SPONSORBLOCK = "sponsorblock";
    public static final String DEARROW = "dearrow";
    public static final String DOWNLOADS = "downloads";
    public static final String SMART_OFFLINE = "smart_offline"; // MEETUBE(issue #301)
    public static final String NOTIFICATIONS = "notifications";
    public static final String DISCORD = "discord"; // MEETUBE(discord)
    public static final String BACKUP = "backup";
    public static final String STORAGE = "storage";
    public static final String BATTERY = "battery";
    public static final String ADVANCED = "advanced";
    public static final String ABOUT = "about";
    public static final String TV_INSTALL = "tv_install";
    public static final String ABOUT_REPORTERS = "about_reporters";
    public static final String ABOUT_CONTRIBUTORS = "about_contributors";

    /** A built page: its title and rows. */
    public static final class Page {
        final CharSequence title;
        final List<SettingsRow> rows;

        Page(CharSequence title, List<SettingsRow> rows) {
            this.title = title;
            this.rows = rows;
        }
    }

    private SettingsPages() {
    }

    @NonNull
    static Page build(@NonNull Context context, @NonNull String id) {
        switch (id) {
            case GENERAL:
                return AppPages.general(context);
            case CUSTOMIZE:
                return AppPages.customize(context);
            case CUSTOMIZE_THEME:
                return AppPages.customizeTheme(context);
            case CUSTOMIZE_LISTS:
                return AppPages.customizeLists(context);
            case CUSTOMIZE_PLAYER:
                return AppPages.customizePlayer(context);
            case CUSTOMIZE_BARS:
                return AppPages.customizeBars(context);
            case CUSTOMIZE_NAV:
                return AppPages.customizeNav(context);
            case CUSTOMIZE_EFFECTS:
                return AppPages.customizeEffects(context);
            case HAPTICS:
                return AppPages.haptics(context);
            case FEEDS:
                return AppPages.feeds(context);
            case FEEDS_TABS:
                return AppPages.tabs(context);
            case FEEDS_HIDDEN:
                return AppPages.hidden(context);
            case FEEDS_MENU:
                return AppPages.videoMenu(context);
            case PLAYER_BUTTONS:
                return AppPages.playerButtons(context);
            case PLAYER_MENU:
                return AppPages.playerMenu(context);
            case PRIVACY:
                return AppPages.privacy(context);
            case PLAYBACK:
                return PlayerPages.playback(context);
            case FULLSCREEN_INFO:
                return PlayerPages.fullscreenInfo(context);
            case PREVIEWS:
                return PlayerPages.previews(context);
            case QUALITY:
                return PlayerPages.quality(context);
            case AUDIO:
                return PlayerPages.audio(context);
            case CAPTIONS:
                return PlayerPages.captions(context);
            case SPONSORBLOCK:
                return PlayerPages.sponsorBlock(context);
            case DEARROW:
                return PlayerPages.deArrow(context);
            case DOWNLOADS:
                return DownloadPages.downloads(context);
            case SMART_OFFLINE:
                return DownloadPages.smartOffline(context);
            case NOTIFICATIONS:
                return NotificationPages.notifications(context);
            case DISCORD:
                return DiscordPages.discord(context);
            case BACKUP:
                return AppPages.backup(context);
            case STORAGE:
                return StoragePage.page(context);
            case BATTERY:
                return BatteryPage.page(context);
            case ADVANCED:
                return PlayerPages.advanced(context);
            case ABOUT:
                return about(context);
            case TV_INSTALL:
                return Build.VERSION.SDK_INT >= 26 ? TvInstall.page(context) : root(context);
            case ABOUT_REPORTERS:
                return AboutPeople.reporters(context);
            case ABOUT_CONTRIBUTORS:
                return AboutPeople.contributors(context);
            case ROOT:
            default:
                return root(context);
        }
    }

    private static Page root(Context context) {
        List<SettingsRow> rows = new ArrayList<>();

        // MEETUBE: no account or coffee rows here - the You tab switches accounts, About thanks.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_app)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_general, context.getString(R.string.mobile_settings_general),
                context.getString(R.string.mobile_settings_general_summary), GENERAL));
        rows.add(SettingsRow.page(R.drawable.ic_settings_customize, context.getString(R.string.mobile_settings_customize),
                context.getString(R.string.mobile_settings_customize_summary), CUSTOMIZE)
                .summary(() -> customizeSummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_feeds, context.getString(R.string.mobile_settings_feeds),
                context.getString(R.string.mobile_settings_feeds_summary), FEEDS));
        rows.add(SettingsRow.page(R.drawable.ic_settings_privacy, context.getString(R.string.mobile_settings_privacy),
                context.getString(R.string.mobile_settings_privacy_summary), PRIVACY));
        rows.add(SettingsRow.page(R.drawable.ic_nav_downloads_outline, context.getString(R.string.header_downloads),
                context.getString(R.string.mobile_settings_downloads_summary), DOWNLOADS));
        rows.add(SettingsRow.page(R.drawable.ic_about_notifications, context.getString(R.string.mobile_settings_notifications),
                null, NOTIFICATIONS).summary(() -> NotificationPages.summary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_meetune_addon, context.getString(R.string.discord_status), null, DISCORD));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_video)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_playback, context.getString(R.string.mobile_settings_playback),
                context.getString(R.string.mobile_settings_playback_summary), PLAYBACK));
        rows.add(SettingsRow.page(R.drawable.ic_player_autoplay, context.getString(R.string.mobile_settings_previews),
                context.getString(R.string.mobile_settings_previews_summary), PREVIEWS));
        rows.add(SettingsRow.page(R.drawable.ic_settings_quality, context.getString(R.string.mobile_settings_quality),
                null, QUALITY).summary(() -> PlayerPages.qualitySummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_audio, context.getString(R.string.mobile_settings_audio_quality),
                context.getString(R.string.mobile_settings_audio_quality_summary), AUDIO));
        rows.add(SettingsRow.page(R.drawable.ic_settings_captions, context.getString(R.string.mobile_settings_captions),
                context.getString(R.string.mobile_settings_captions_summary), CAPTIONS));
        rows.add(SettingsRow.page(R.drawable.ic_settings_sponsorblock, context.getString(R.string.content_block_provider),
                null, SPONSORBLOCK).summary(() -> PlayerPages.sponsorBlockSummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_dearrow, context.getString(R.string.dearrow_provider),
                null, DEARROW).summary(() -> PlayerPages.deArrowSummary(context)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_other)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_backup, context.getString(R.string.mobile_settings_backup),
                context.getString(R.string.mobile_settings_backup_summary), BACKUP));
        rows.add(SettingsRow.page(R.drawable.ic_settings_storage, context.getString(R.string.mobile_settings_storage),
                context.getString(R.string.mobile_settings_storage_summary), STORAGE));
        rows.add(SettingsRow.page(R.drawable.ic_settings_battery, context.getString(R.string.mobile_settings_battery),
                null, BATTERY).summary(() -> context.getString(BatterySaver.isManual(context)
                ? R.string.mobile_settings_battery_manual_on : BatterySaver.mode(context) == BatterySaver.LIGHT
                ? R.string.mobile_settings_battery_light : R.string.mobile_settings_battery_keep)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_advanced, context.getString(R.string.mobile_settings_advanced),
                context.getString(R.string.mobile_settings_advanced_summary), ADVANCED));
        rows.add(SettingsRow.page(R.drawable.ic_settings_about, context.getString(R.string.mobile_settings_about),
                versionLine(context), ABOUT));
        // Install on TV lives in About. MEETUNE: the foot of the page switches to MeeTune.
        for (SettingsRow row : rows) { // the top list stays minimal: names only, what is inside shows on the page
            row.summary = null;
        }
        if (!com.newtube.mobile.ui.meetune.MeeTune.off(context)) rows.add(SettingsRow.custom(context.getString(R.string.meetune_link_meetune), (parent, page) -> {
            Context c = parent.getContext();
            while (!(c instanceof android.app.Activity) && c instanceof android.content.ContextWrapper) {
                c = ((android.content.ContextWrapper) c).getBaseContext();
            }
            android.app.Activity activity = (android.app.Activity) c;
            return com.newtube.mobile.ui.meetune.MeeTune.switchLink(activity,
                    activity.getString(R.string.meetune_link_meetune),
                    v -> com.newtube.mobile.ui.meetune.MeeTune.open(activity));
        }));

        return new Page(context.getString(R.string.header_settings), rows);
    }

    /** "Dark theme, tabs, ...": the theme is what people open Customization for most. */
    private static CharSequence customizeSummary(Context context) {
        int theme = ThemeMode.get();
        String themeLabel = context.getString(theme == ThemeMode.LIGHT ? R.string.mobile_settings_theme_light_short
                : theme == ThemeMode.DARK ? R.string.mobile_settings_theme_dark_short : R.string.mobile_settings_theme_system_short);
        return context.getString(R.string.mobile_settings_customize_summary_value, themeLabel);
    }

    private static String versionLine(Context context) {
        return context.getString(R.string.app_name) + " " + AppInfoHelpers.getAppVersionName(context);
    }

    private static Page about(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(SettingsRow.header(context.getString(R.string.mobile_about_creator)));
        rows.add(SettingsRow.custom(context.getString(R.string.mobile_about_dev_name), SettingsPages::aboutCard));

        if (AppUpdatePresenter.isInAppUpdatesDisabled()) {
            // Store build (-Pfdroid): the version stays, the update row and switch go.
            rows.add(icon(R.drawable.ic_mobile_update,
                    SettingsRow.action(context.getString(R.string.mobile_settings_version), versionLine(context), page -> { })));
        } else {
            rows.add(icon(R.drawable.ic_mobile_update, SettingsRow.action(context.getString(R.string.check_for_updates),
                    versionLine(context), page -> AppUpdatePresenter.instance(page.requireContext()).start(true))));
            AppUpdateChecker checker = new AppUpdateChecker(context, null);
            rows.add(icon(R.drawable.ic_about_notifications, SettingsRow.toggle(context.getString(R.string.check_updates_auto),
                    context.getString(R.string.mobile_settings_update_notify_summary),
                    checker::isUpdateCheckEnabled, on -> {
                        checker.setUpdateCheckEnabled(on);
                        // MEETUBE(update notify): the background check follows this switch
                        com.newtube.mobile.update.UpdateNotifyWorker.schedule(context);
                    })));
            // MEETUBE(update pop-up): "Don't ask again" on the pop-up turns this off.
            com.newtube.mobile.update.AppUpdates updates = com.newtube.mobile.update.AppUpdates.instance(context);
            rows.add(icon(R.drawable.ic_about_campaign, SettingsRow.toggle(context.getString(R.string.mobile_settings_update_prompt),
                    context.getString(R.string.mobile_settings_update_prompt_summary),
                    () -> !updates.isPromptOff(), on -> updates.setPromptOff(!on))));
        }

        rows.add(SettingsRow.divider());
        rows.add(SettingsRow.page(R.drawable.ic_about_groups, context.getString(R.string.mobile_about_reporters),
                context.getString(R.string.mobile_about_reporters_summary), ABOUT_REPORTERS));
        rows.add(SettingsRow.page(R.drawable.ic_about_handshake, context.getString(R.string.mobile_about_contributors),
                context.getString(R.string.mobile_about_contributors_summary), ABOUT_CONTRIBUTORS));
        rows.add(icon(R.drawable.ic_about_code, SettingsRow.action(context.getString(R.string.about_source_code),
                context.getString(R.string.about_source_code_url).replace("https://", ""),
                page -> Utils.openLinkExt(page.requireContext(), context.getString(R.string.about_source_code_url)))));
        rows.add(icon(R.drawable.ic_about_gavel, SettingsRow.action(context.getString(R.string.about_license),
                context.getString(R.string.about_license_name),
                page -> Utils.openLinkExt(page.requireContext(), context.getString(R.string.about_license_url)))));
        rows.add(SettingsRow.custom(context.getString(R.string.mobile_about_tv_title), SettingsPages::tvTeaser));

        return new Page(context.getString(R.string.about_app, context.getString(R.string.app_name)), rows);
    }

    /**
     * MEETUBE(about): a look at MeeTube TV at the bottom of About. The card leans with the phone and the
     * screenshot, a little zoomed, pans inside its rounded window. The button opens Install on TV.
     */
    private static android.view.View tvTeaser(@NonNull android.view.ViewGroup parent, @NonNull SettingsAdapter.Listener page) {
        Context context = parent.getContext();
        android.view.View card = android.view.LayoutInflater.from(context).inflate(R.layout.item_mobile_about_tv, parent, false);
        card.findViewById(R.id.about_tv_window).setClipToOutline(true);
        card.findViewById(R.id.about_tv_install).setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 26 && page instanceof SettingsPageFragment) {
                ((SettingsPageFragment) page).openPage(TV_INSTALL);
            } else {
                Utils.openLinkExt(context, "https://github.com/yashoncode/meetube-tv");
            }
        });
        card.findViewById(R.id.about_tv_repo).setOnClickListener(v ->
                Utils.openLinkExt(context, "https://github.com/yashoncode/meetube-tv"));
        TiltParallax.attach((android.view.ViewGroup) card, 0.6f, card.findViewById(R.id.about_tv_shot));
        return card;
    }

    /** MEETUBE(about): an About row's icon, in the same glass bead as the top level's. */
    private static SettingsRow icon(@androidx.annotation.DrawableRes int icon, SettingsRow row) {
        row.icon = icon;
        return row;
    }

    /**
     * MEETUBE(about): who makes MeeTube - the GitHub photo, name and handle (each opens the profile),
     * the coffee pill, and Star, Share and Send log as glass buttons.
     */
    private static android.view.View aboutCard(@NonNull android.view.ViewGroup parent, @NonNull SettingsAdapter.Listener page) {
        Context context = parent.getContext();
        android.view.View card = android.view.LayoutInflater.from(context)
                .inflate(R.layout.item_mobile_about_header, parent, false);
        android.view.View.OnClickListener profile = v -> Utils.openLinkExt(context, context.getString(R.string.mobile_about_dev_url));
        for (int id : new int[] {R.id.about_avatar, R.id.about_name, R.id.about_handle}) {
            card.findViewById(id).setOnClickListener(profile);
        }
        card.findViewById(R.id.about_avatar).setContentDescription(context.getString(R.string.mobile_about_made_by,
                context.getString(R.string.mobile_about_dev_name)));
        card.findViewById(R.id.about_coffee).setOnClickListener(v -> CoffeeSheet.show(context));
        card.findViewById(R.id.about_star).setOnClickListener(v -> AboutShareRows.star(context));
        card.findViewById(R.id.about_share).setOnClickListener(v -> AboutShareRows.share(context));
        card.findViewById(R.id.about_log).setOnClickListener(v -> com.newtube.mobile.ui.common.ReportForm.show(context));
        ((android.widget.TextView) card.findViewById(R.id.about_terminal)).setText(androidx.core.text.HtmlCompat.fromHtml(
                context.getString(R.string.mobile_about_coffee_note), androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY));
        // A view animation, not an animator: it only runs while the card is drawn.
        android.view.animation.AlphaAnimation blink = new android.view.animation.AlphaAnimation(1f, 0f);
        blink.setDuration(1060);
        blink.setRepeatCount(android.view.animation.Animation.INFINITE);
        blink.setInterpolator(t -> t < 0.5f ? 0f : 1f);
        card.findViewById(R.id.about_cursor).startAnimation(blink);
        TiltParallax.attach((android.view.ViewGroup) card, card.findViewById(R.id.about_avatar), card.findViewById(R.id.about_name),
                card.findViewById(R.id.about_handle), card.findViewById(R.id.about_terminal_box),
                card.findViewById(R.id.about_coffee), card.findViewById(R.id.about_buttons));
        return card;
    }
}
