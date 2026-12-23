package com.newtube.mobile.ui.settings;

import android.content.Context;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.newtube.mobile.downloads.AutoDownload;
import com.newtube.mobile.downloads.DownloadFolder;
import com.newtube.mobile.downloads.SmartOffline;
import com.newtube.mobile.ui.common.MobileSnackbar;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;

/**
 * MEETUBE(issues #202, #203): Settings > Downloads - the folder, the quality a Download tap takes
 * (Ask each time by default), and auto download from picked channels and playlists.
 */
final class DownloadPages {
    private DownloadPages() {
    }

    static SettingsPages.Page downloads(Context context) {
        List<SettingsRow> rows = new ArrayList<>();

        // MEETUBE(#353): off, new downloads stay in MeeTube, out of the gallery and the file managers.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_download_gallery),
                context.getString(R.string.mobile_settings_download_gallery_summary),
                () -> DownloadFolder.inGallery(context), on -> DownloadFolder.setInGallery(context, on)));
        if (DownloadFolder.isSupported()) { // MEETUBE(download-folder): also a long press on any Download button
            rows.add(SettingsRow.action(0, context.getString(R.string.mobile_download_folder_video),
                    () -> DownloadFolder.label(context, false),
                    page -> page.showDialog(DownloadFolder.showOptions(page.requireActivity(), false))));
            rows.add(SettingsRow.action(0, context.getString(R.string.mobile_download_folder_audio),
                    () -> DownloadFolder.label(context, true),
                    page -> page.showDialog(DownloadFolder.showOptions(page.requireActivity(), true))));
        }
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_download_cover),
                context.getString(R.string.mobile_settings_download_cover_summary),
                () -> DownloadFolder.embedsCover(context), on -> DownloadFolder.setEmbedsCover(context, on)));
        rows.add(quality(context, context.getString(R.string.mobile_settings_download_quality), true,
                AutoDownload.defaultQuality(context), q -> AutoDownload.setDefaultQuality(context, q)));
        // MEETUBE(issue #665): audio downloads as MP3 too, re-encoded on the phone.
        SettingsRow.Choice<Integer> audioFormat = SettingsRow.choice(context.getString(R.string.mobile_settings_download_audio_format));
        audioFormat.option(context.getString(R.string.mobile_settings_download_audio_m4a),
                context.getString(R.string.mobile_settings_download_audio_m4a_desc), 0);
        for (int kbps : new int[] {128, 192, 320}) {
            audioFormat.option("MP3 " + kbps + " kbps",
                    context.getString(R.string.mobile_settings_download_audio_mp3_desc), kbps);
        }
        rows.add(audioFormat.bind(() -> DownloadFolder.mp3Kbps(context), kbps -> DownloadFolder.setMp3Kbps(context, kbps)));
        // MEETUBE(issue #318): every download waits for Wi-Fi, and a running one pauses off it.
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_download_wifi),
                context.getString(R.string.mobile_settings_download_wifi_summary),
                () -> AutoDownload.wifiOnlyAll(context), on -> AutoDownload.setWifiOnlyAll(context, on)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_auto_download)));
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_auto_channels),
                () -> count(context, AutoDownload.CHANNEL),
                page -> pick(page, true, AutoDownload.sources(context, AutoDownload.CHANNEL),
                        picked -> AutoDownload.setSources(context, AutoDownload.CHANNEL, picked))));
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_auto_playlists),
                () -> count(context, AutoDownload.PLAYLIST),
                page -> pick(page, false, AutoDownload.sources(context, AutoDownload.PLAYLIST),
                        picked -> AutoDownload.setSources(context, AutoDownload.PLAYLIST, picked))));
        rows.add(quality(context, context.getString(R.string.mobile_settings_auto_quality), false,
                AutoDownload.autoQuality(context), q -> AutoDownload.setAutoQuality(context, q)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_auto_wifi),
                context.getString(R.string.mobile_settings_auto_wifi_summary),
                () -> AutoDownload.wifiOnly(context), on -> AutoDownload.setWifiOnly(context, on)));
        rows.add(SettingsRow.action(context.getString(R.string.mobile_settings_auto_now), null, page -> {
            AutoDownload.checkNow(context);
            MobileSnackbar.show(context, R.string.mobile_settings_auto_now_done);
        }));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_auto_note)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_smart_offline)));
        rows.add(SettingsRow.page(context.getString(R.string.mobile_settings_smart_offline),
                () -> context.getString(SmartOffline.enabled(context) ? R.string.mobile_settings_on : R.string.mobile_settings_off),
                SettingsPages.SMART_OFFLINE));

        return new SettingsPages.Page(context.getString(R.string.header_downloads), rows);
    }

    /** MEETUBE(issue #301): Smart Offline, a batch of Home and Shorts saved to watch without a connection. */
    static SettingsPages.Page smartOffline(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_smart_offline),
                context.getString(R.string.mobile_settings_smart_offline_summary),
                () -> SmartOffline.enabled(context), on -> SmartOffline.setEnabled(context, on)));
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_smart_batch),
                () -> batchStatus(context), page -> new MaterialAlertDialogBuilder(page.requireActivity())
                        .setTitle(R.string.mobile_settings_smart_new)
                        .setMessage(R.string.mobile_settings_smart_new_message)
                        .setPositiveButton(R.string.mobile_settings_smart_new_ok, (d, w) -> {
                            SmartOffline.fill(context, true);
                            MobileSnackbar.show(context, R.string.mobile_settings_smart_new_done);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_smart_what)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_smart_home), null,
                () -> SmartOffline.home(context), on -> SmartOffline.setHome(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_smart_shorts), null,
                () -> SmartOffline.shorts(context), on -> SmartOffline.setShorts(context, on)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_smart_subscriptions), null,
                () -> SmartOffline.subscriptions(context), on -> SmartOffline.setSubscriptions(context, on)));
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_auto_playlists),
                () -> SmartOffline.playlists(context).isEmpty() ? context.getString(R.string.mobile_settings_auto_none)
                        : android.text.TextUtils.join(", ", SmartOffline.playlists(context).values()),
                page -> pick(page, false, SmartOffline.playlists(context), picked -> SmartOffline.setPlaylists(context, picked))));
        rows.add(SettingsRow.action(0, context.getString(R.string.mobile_settings_smart_size),
                () -> String.valueOf(SmartOffline.size(context)), DownloadPages::pickSize));
        rows.add(maxQuality(context, context.getString(R.string.mobile_settings_smart_video_quality),
                SmartOffline.videoQuality(context), q -> SmartOffline.setVideoQuality(context, q)));
        rows.add(maxQuality(context, context.getString(R.string.mobile_settings_smart_shorts_quality),
                SmartOffline.shortsQuality(context), q -> SmartOffline.setShortsQuality(context, q)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_smart_storage)));
        SettingsRow.Choice<Integer> limit = SettingsRow.choice(context.getString(R.string.mobile_settings_smart_limit));
        for (int gb : SmartOffline.LIMITS_GB) {
            limit.option(gb == 0 ? context.getString(R.string.mobile_settings_smart_no_limit) : gb + " GB", gb);
        }
        rows.add(limit.bind(() -> SmartOffline.limitGb(context), gb -> SmartOffline.setLimitGb(context, gb)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_smart_mobile_data),
                context.getString(R.string.mobile_settings_smart_mobile_data_summary),
                () -> SmartOffline.mobileData(context), on -> SmartOffline.setMobileData(context, on)));

        // MEETUBE(issue #635): a new batch at night and on the charger only, for the battery.
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_smart_when)));
        SettingsRow.Choice<Boolean> when = SettingsRow.choice(context.getString(R.string.mobile_settings_smart_when_start));
        when.option(context.getString(R.string.mobile_settings_smart_when_any),
                context.getString(R.string.mobile_settings_smart_when_any_desc), false);
        when.option(context.getString(R.string.mobile_settings_smart_when_night),
                context.getString(R.string.mobile_settings_smart_when_night_desc), true);
        rows.add(when.bind(() -> SmartOffline.night(context), on -> SmartOffline.setNight(context, on)));
        rows.add(nightHour(context, R.string.mobile_settings_smart_night_from, new int[] {21, 22, 23, 0, 1, 2, 3},
                () -> SmartOffline.nightFrom(context), hour -> SmartOffline.setNightFrom(context, hour)));
        rows.add(nightHour(context, R.string.mobile_settings_smart_night_until, new int[] {4, 5, 6, 7, 8, 9},
                () -> SmartOffline.nightUntil(context), hour -> SmartOffline.setNightUntil(context, hour)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_smart_charging),
                context.getString(R.string.mobile_settings_smart_charging_summary),
                () -> SmartOffline.charging(context), on -> SmartOffline.setCharging(context, on)));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_smart_note)));
        return new SettingsPages.Page(context.getString(R.string.mobile_settings_smart_offline), rows);
    }

    /** An hour of the night, in the phone's time format; greyed out while batches start any time. */
    private static SettingsRow nightHour(Context context, int title, int[] hours, java.util.function.IntSupplier get,
                                         java.util.function.IntConsumer set) {
        int current = get.getAsInt();
        SettingsRow.Choice<Integer> choice = SettingsRow.choice(context.getString(title));
        java.text.DateFormat format = android.text.format.DateFormat.getTimeFormat(context);
        java.util.Calendar at = java.util.Calendar.getInstance();
        at.set(java.util.Calendar.MINUTE, 0);
        boolean listed = false;
        for (int hour : hours) {
            at.set(java.util.Calendar.HOUR_OF_DAY, hour);
            choice.option(format.format(at.getTime()), hour);
            listed |= hour == current;
        }
        if (!listed) {
            at.set(java.util.Calendar.HOUR_OF_DAY, current);
            choice.option(format.format(at.getTime()), current);
        }
        return choice.bind(get::getAsInt, set::accept).enabledWhen(() -> SmartOffline.night(context));
    }

    /** 50, 100, 200, 500, or a number typed in. */
    private static void pickSize(SettingsPageFragment page) {
        Context context = page.requireContext();
        int[] sizes = SmartOffline.SIZES;
        CharSequence[] labels = new CharSequence[sizes.length + 1];
        int checked = sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            labels[i] = String.valueOf(sizes[i]);
            if (sizes[i] == SmartOffline.size(context)) checked = i;
        }
        labels[sizes.length] = context.getString(R.string.mobile_settings_smart_custom);
        page.showDialog(new MaterialAlertDialogBuilder(page.requireActivity())
                .setTitle(R.string.mobile_settings_smart_size)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which < sizes.length) {
                        SmartOffline.setSize(context, sizes[which]);
                        page.rebuild();
                        return;
                    }
                    android.widget.EditText input = new android.widget.EditText(page.requireActivity());
                    input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                    input.setText(String.valueOf(SmartOffline.size(context)));
                    page.showDialog(new MaterialAlertDialogBuilder(page.requireActivity())
                            .setTitle(R.string.mobile_settings_smart_custom)
                            .setView(input)
                            .setPositiveButton(android.R.string.ok, (d, w) -> {
                                try {
                                    int n = Integer.parseInt(input.getText().toString().trim());
                                    SmartOffline.setSize(context, Math.max(1, Math.min(n, 2000)));
                                    page.rebuild();
                                } catch (NumberFormatException ignored) { // empty: keep the size
                                }
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show());
                })
                .show());
    }

    /** "12 of 50 left, 3.4 GB", and why the batch is short when the storage limit stopped it. */
    private static CharSequence batchStatus(Context context) {
        long[] status = SmartOffline.status(context);
        if (status == null) {
            return context.getString(R.string.mobile_settings_smart_none);
        }
        int[] progress = SmartOffline.progress(context);
        String text = context.getString(R.string.mobile_settings_smart_left, progress[0], progress[1],
                android.text.format.Formatter.formatShortFileSize(context, status[1]));
        return status[2] == 1 ? text + "\n" + context.getString(R.string.mobile_settings_smart_limited) : text;
    }

    /** A hard maximum: a video with nothing at or under it is skipped. */
    private static SettingsRow maxQuality(Context context, String title, int current, SettingsRow.Pick<Integer> set) {
        SettingsRow.Choice<Integer> choice = SettingsRow.choice(title);
        for (int height : AutoDownload.HEIGHTS) {
            choice.option(height + "p", height);
        }
        return choice.bind(() -> current, set);
    }

    private static SettingsRow quality(Context context, String title, boolean ask, int current,
                                       SettingsRow.Pick<Integer> set) {
        SettingsRow.Choice<Integer> choice = SettingsRow.choice(title);
        if (ask) {
            choice.option(context.getString(R.string.mobile_settings_download_ask), AutoDownload.ASK);
        }
        choice.option(context.getString(R.string.mobile_settings_download_best), AutoDownload.BEST);
        for (int height : AutoDownload.HEIGHTS) {
            choice.option(height + "p", height);
        }
        choice.option(context.getString(R.string.mobile_download_audio_only), AutoDownload.AUDIO);
        return choice.bind(() -> current, set);
    }

    private static CharSequence count(Context context, String kind) {
        Map<String, String> picked = AutoDownload.sources(context, kind);
        if (picked.isEmpty()) {
            return context.getString(R.string.mobile_settings_auto_none);
        }
        return android.text.TextUtils.join(", ", picked.values());
    }

    /** The subscribed channels, or Watch later and the account's playlists, as a list to tick. */
    private static void pick(SettingsPageFragment page, boolean channels, Map<String, String> current,
                             java.util.function.Consumer<Map<String, String>> save) {
        Context context = page.requireContext();
        Observable<MediaGroup> fetch = channels
                ? YouTubeServiceManager.instance().getContentService().getSubscribedChannelsByNameObserve()
                : YouTubeServiceManager.instance().getContentService().getPlaylistsObserve();
        fetch.observeOn(AndroidSchedulers.mainThread()).subscribe(group -> {
            if (!page.isAdded()) {
                return;
            }
            Map<String, String> offered = new LinkedHashMap<>();
            if (!channels) {
                offered.put(AutoDownload.WATCH_LATER, context.getString(R.string.mobile_settings_auto_watch_later));
            }
            List<MediaItem> items = group != null ? group.getMediaItems() : null;
            for (int i = 0; items != null && i < items.size(); i++) {
                MediaItem item = items.get(i);
                String id = channels ? item.getChannelId() : item.getPlaylistId();
                if (id != null && item.getTitle() != null && !offered.containsKey(id)) {
                    offered.put(id, item.getTitle());
                }
            }
            if (offered.isEmpty()) {
                MobileSnackbar.show(context, R.string.mobile_settings_auto_sign_in);
                return;
            }
            Map<String, String> picked = new LinkedHashMap<>(current);
            List<String> ids = new ArrayList<>(offered.keySet());
            CharSequence[] titles = offered.values().toArray(new CharSequence[0]);
            boolean[] checked = new boolean[ids.size()];
            for (int i = 0; i < ids.size(); i++) {
                checked[i] = picked.containsKey(ids.get(i));
            }
            page.showDialog(new MaterialAlertDialogBuilder(page.requireActivity(), R.style.MobileAlertDialog_GlassCheck)
                    .setTitle(channels ? R.string.mobile_settings_auto_channels : R.string.mobile_settings_auto_playlists)
                    .setMultiChoiceItems(titles, checked, (dialog, which, on) -> {
                        if (on) {
                            picked.put(ids.get(which), titles[which].toString());
                        } else {
                            picked.remove(ids.get(which));
                        }
                    })
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                        save.accept(picked);
                        page.rebuild();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show());
        }, error -> {
            if (page.isAdded()) {
                MobileSnackbar.show(context, R.string.mobile_settings_auto_sign_in);
            }
        });
    }
}
