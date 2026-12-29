package com.newtube.mobile.ui.streamcloudmusic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import androidx.annotation.Nullable;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileSnackbar;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * A song's menu on MeeTube's frosted glass, in YouTube Music's order: Like, Dislike and Share across
 * the top, then its rows. Each action is MeeTube's own where it has one. MeeTune's lists open it from
 * a song's More; the music player opens it from its More, with its own rows added.
 */
class StreamCloudMusicSongMenuBase {
    /** A player action with an optional detail shown below its label. */
    public static final class Row {
        final int icon;
        final int label;
        @Nullable final Supplier<String> detail;
        final Runnable run;
        /** Optional: a long press runs this instead (Ambient blur's long press picks its speed). */
        @Nullable Runnable longPress;
        /** Optional: an on/off row, drawn with a switch that its tap flips in place (the menu stays). */
        @Nullable java.util.function.BooleanSupplier on;

        public Row(int icon, int label, Runnable run) {
            this(icon, label, null, run);
        }

        public Row(int icon, int label, @Nullable Supplier<String> detail, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.detail = detail;
            this.run = run;
        }

        public Row onLongPress(Runnable longPress) {
            this.longPress = longPress;
            return this;
        }

        public Row switchOn(java.util.function.BooleanSupplier on) {
            this.on = on;
            return this;
        }
    }

    protected StreamCloudMusicSongMenuBase() {
    }

    /**
     * The music player's More: the playing song's menu, {@code upgrade} (when there is one) over
     * Convert to video and {@code tail} at the bottom. Open album or artist calls {@code minimize}
     * first: MeeTune shows the page when it comes back. With an {@code anchor} (Glacier's top right
     * More) it opens under it, grown out of the button; without, at the screen's end edge.
     */
    public static void showForPlayer(Activity activity, Video video, Runnable minimize, @Nullable View anchor,
            @Nullable Row upgrade, Row... tail) {
        MusicApi.Item item = StreamCloudMusic.item(video);
        Row car = null;
        if (com.newtube.mobile.car.CarMediaService.carConnected()
                && activity instanceof com.newtube.mobile.ui.playback.MobilePlaybackActivity) {
            // issue #253: like a TV in the cast sheet, the song goes to the car only when picked
            androidx.media3.exoplayer.ExoPlayer player =
                    ((com.newtube.mobile.ui.playback.MobilePlaybackActivity) activity).getSharedPlayer();
            car = new Row(R.drawable.ic_mobile_car, R.string.streamcloud_music_connect_car,
                    () -> activity.getString(R.string.mobile_cast_car_subtitle), () -> {
                if (com.newtube.mobile.car.CarMediaService.playOnCar(video, player)) {
                    MobileSnackbar.show(activity, R.string.mobile_cast_car_playing);
                }
            });
        }
        PopupWindow popup = build(activity, item, browseId -> {
            StreamCloudMusic.openOnReturn(browseId);
            minimize.run();
            showStreamCloudMusic(activity);
        }, car, upgrade, withEqualizer(activity, tail, minimize));
        place(activity, popup, anchor, false);
    }

    /** The player's menu alone: MeeTune's Equalizer, opened in MeeTune with the song minimized. */
    private static Row[] withEqualizer(Activity activity, Row[] tail, Runnable minimize) {
        Row[] rows = new Row[tail.length + 2];
        rows[0] = new Row(R.drawable.ic_player_equalizer, R.string.streamcloud_music_equalizer, () -> {
            StreamCloudMusic.openOnReturn(StreamCloudMusic.EQUALIZER);
            minimize.run();
            showStreamCloudMusic(activity);
        });
        rows[1] = new Row(R.drawable.ic_mobile_tune, R.string.streamcloud_music_slowed, () -> activity.getString(
                StreamCloudMusicSlowed.isActive(activity) ? R.string.mobile_menu_on : R.string.mobile_menu_off),
                () -> slowedSheet(activity));
        System.arraycopy(tail, 0, rows, 2, tail.length);
        return rows;
    }

    /** Slowed + reverb: its presets, then Speed, Reverb and Bass, and Keep original pitch; all live. */
    static void slowedSheet(Activity a) {
        LinearLayout content = new LinearLayout(a);
        PopupWindow popup = glassPopup(a, content, 300, 28);
        TextView title = new TextView(a);
        title.setText(R.string.streamcloud_music_slowed);
        title.setTextSize(18);
        title.setTextColor(a.getColor(R.color.mobile_color_on_surface));
        int pad = StreamCloudMusicAdapter.dp(a, 22);
        title.setPadding(pad, StreamCloudMusicAdapter.dp(a, 10), pad, StreamCloudMusicAdapter.dp(a, 4));
        content.addView(title);
        LinearLayout presets = new LinearLayout(a);
        presets.setPadding(StreamCloudMusicAdapter.dp(a, 8), 0, StreamCloudMusicAdapter.dp(a, 8), 0);
        content.addView(presets);
        android.widget.SeekBar speed = slider(content, R.string.streamcloud_music_slowed_speed, 20,
                p -> String.format(java.util.Locale.getDefault(), "%.2fx", 0.5f + p * 0.05f));
        android.widget.SeekBar reverb = slider(content, R.string.streamcloud_music_slowed_reverb, 20, p -> p * 5 + "%");
        android.widget.SeekBar bass = slider(content, R.string.streamcloud_music_slowed_bass, 20, p -> p * 5 + "%");
        boolean[] keep = {StreamCloudMusicSlowed.keepPitch(a)};
        TextView[] pitchRow = new TextView[1];
        Runnable showPitch = () -> setRowText(pitchRow[0], a.getString(R.string.streamcloud_music_slowed_keep_pitch),
                a.getString(keep[0] ? R.string.mobile_menu_on : R.string.mobile_menu_off));
        // on: what the sliders say, played now (the speed through the song's own, the pitch through the hook)
        java.util.function.Consumer<Boolean> apply = on -> {
            StreamCloudMusic.setSpeed(a, on ? 0.5f + speed.getProgress() * 0.05f : 1f);
            StreamCloudMusicSlowed.set(a, on, reverb.getProgress() * 0.05f, bass.getProgress() * 0.05f, keep[0]);
            if (a instanceof com.newtube.mobile.ui.playback.MobilePlaybackActivity) {
                com.newtube.mobile.ui.playback.MobilePlaybackActivity p = (com.newtube.mobile.ui.playback.MobilePlaybackActivity) a;
                p.setSpeed(StreamCloudMusic.speed(a));
                p.setPitch(com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(a).getPitch());
            } else if (StreamCloudMusicEq.isPlaying()) {
                androidx.media3.exoplayer.ExoPlayer player = com.newtube.mobile.ui.playback.MiniPlayerBridge.getPlayer();
                if (player != null) player.setPlaybackParameters(new androidx.media3.common.PlaybackParameters(StreamCloudMusic.speed(a),
                        StreamCloudMusicSlowed.pitch(a, com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(a).getPitch())));
            }
        };
        java.util.function.Consumer<float[]> preset = v -> {
            speed.setProgress(Math.round((v[0] - 0.5f) / 0.05f));
            reverb.setProgress(Math.round(v[1] * 20));
            bass.setProgress(Math.round(v[2] * 20));
            keep[0] = false;
            showPitch.run();
            apply.accept(true);
        };
        button(presets, R.drawable.ic_streamcloud_music_rewind, R.string.streamcloud_music_slowed_preset, () -> preset.accept(StreamCloudMusicSlowed.SLOWED));
        button(presets, R.drawable.ic_streamcloud_music_forward, R.string.streamcloud_music_slowed_nightcore, () -> preset.accept(StreamCloudMusicSlowed.NIGHTCORE));
        button(presets, R.drawable.ic_streamcloud_music_broom, R.string.mobile_menu_off, () -> {
            speed.setProgress(10);
            apply.accept(false);
        });
        pitchRow[0] = row(content, R.drawable.ic_player_speed, "", null, () -> {
            keep[0] = !keep[0];
            showPitch.run();
            apply.accept(true);
        });
        showPitch.run();
        boolean on = StreamCloudMusicSlowed.isOn(a);
        speed.setProgress(Math.round((StreamCloudMusic.speed(a) - 0.5f) / 0.05f));
        reverb.setProgress(Math.round((on ? StreamCloudMusicSlowed.reverb(a) : StreamCloudMusicSlowed.SLOWED[1]) * 20));
        bass.setProgress(Math.round((on ? StreamCloudMusicSlowed.bass(a) : StreamCloudMusicSlowed.SLOWED[2]) * 20));
        for (android.widget.SeekBar s : new android.widget.SeekBar[] {speed, reverb, bass}) {
            s.setTag(apply); // the slider's listener plays the change
        }
        place(a, popup, null, true);
    }

    /** The player styles' names, in StreamCloudMusic.STYLE_* order. */
    static final int[] STYLES = {R.string.streamcloud_music_player_style_streamcloud, R.string.streamcloud_music_player_style_glacier,
            R.string.streamcloud_music_player_style_glastic, R.string.streamcloud_music_player_style_minimal,
            R.string.streamcloud_music_player_style_classic, R.string.streamcloud_music_player_style_metro};
    /** The cover styles' names, in StreamCloudMusic.ART_* order. */
    static final int[] COVERS = {R.string.streamcloud_music_cover_immersive, R.string.streamcloud_music_cover_card,
            R.string.streamcloud_music_cover_vinyl, R.string.streamcloud_music_cover_vinyl_legacy};

    /**
     * The player's look, changed over the player itself: its style, then what that style can change. A value's
     * row opens its choices under it, the picked one checked; {@code apply} builds the page behind again. Its arrow goes {@code back} to the song's menu.
     */
    public static void appearance(Activity a, Runnable apply, Runnable back) {
        LinearLayout content = new LinearLayout(a);
        PopupWindow popup = glassPopup(a, content, 320, 28);
        appearanceRows(a, content, popup, apply, back, 0);
        place(a, popup, null, true);
    }

    private static void appearanceRows(Activity a, LinearLayout content, PopupWindow popup, Runnable apply, Runnable back, int open) {
        content.removeAllViews();
        java.util.function.IntConsumer show = row -> { // the value row (its label) whose choices are out, 0: none
            appearanceRows(a, content, popup, apply, back, row);
            fit(a, popup);
        };
        Runnable changed = () -> {
            apply.run();
            show.accept(open);
        };
        TextView title = row(content, R.drawable.ic_mobile_back_arrow, a.getString(R.string.streamcloud_music_player_appearance), null, () -> {
            popup.dismiss();
            back.run();
        });
        title.setTextSize(18);
        title.setContentDescription(a.getString(R.string.streamcloud_music_back_to_menu));
        content.addView(divider(a));
        int style = StreamCloudMusic.playerStyle(a);
        boolean minimal = style == StreamCloudMusic.STYLE_MINIMAL;
        valueRow(content, R.string.streamcloud_music_player_style, STYLES, style, open, show, next -> {
            StreamCloudMusic.setPlayerStyle(a, next);
            changed.run();
        });
        int cover = StreamCloudMusic.coverStyle(a);
        valueRow(content, R.string.streamcloud_music_cover_style, COVERS, cover, open, show, next -> {
            StreamCloudMusic.setCoverStyle(a, next);
            changed.run();
        });
        if (minimal) {
            option(a, content, R.string.streamcloud_music_min_theme, StreamCloudMusic.MIN_THEME, open, show, changed, R.string.streamcloud_music_min_default,
                    R.string.streamcloud_music_min_legacy, R.string.streamcloud_music_min_simple);
            option(a, content, R.string.streamcloud_music_min_seek, StreamCloudMusic.MIN_SEEK, open, show, changed, R.string.streamcloud_music_min_capsule, R.string.streamcloud_music_min_waveform);
        }
        content.addView(divider(a));
        if (minimal && cover == StreamCloudMusic.ART_IMMERSIVE) flag(a, content, R.string.streamcloud_music_min_tall, StreamCloudMusic.MIN_TALL, changed);
        checkRow(content, R.string.streamcloud_music_min_total, StreamCloudMusic.totalTime(a), () -> {
            StreamCloudMusic.setTotalTime(a, !StreamCloudMusic.totalTime(a));
            changed.run();
        });
        checkRow(content, R.string.streamcloud_music_min_no_volume, !StreamCloudMusic.playerVolume(a), () -> { // Customize's Volume bar, the other way round
            StreamCloudMusic.setPlayerVolume(a, !StreamCloudMusic.playerVolume(a));
            changed.run();
        });
        if (minimal) flag(a, content, R.string.streamcloud_music_min_no_handle, StreamCloudMusic.MIN_HIDE_HANDLE, changed);
    }

    private static void option(Activity a, ViewGroup parent, int label, String option, int open,
                               java.util.function.IntConsumer show, Runnable changed, int... values) {
        valueRow(parent, label, values, StreamCloudMusic.minimal(a, option), open, show, next -> {
            StreamCloudMusic.setMinimal(a, option, next);
            changed.run();
        });
    }

    private static void flag(Activity a, ViewGroup parent, int label, String option, Runnable changed) {
        boolean on = StreamCloudMusic.minimal(a, option) == 1;
        checkRow(parent, label, on, () -> {
            StreamCloudMusic.setMinimal(a, option, on ? 0 : 1);
            changed.run();
        });
    }

    /** A row with its value at the end, in the accent colour; a tap opens its choices under it, or folds them back. */
    private static void valueRow(ViewGroup parent, int label, int[] values, int picked, int open,
                                 java.util.function.IntConsumer show, java.util.function.IntConsumer pick) {
        android.content.Context c = parent.getContext();
        int now = Math.max(0, Math.min(values.length - 1, picked));
        boolean out = open == label;
        LinearLayout row = endRow(parent, label, () -> show.accept(out ? 0 : label));
        TextView value = new TextView(c);
        value.setText(values[now]);
        value.setTextSize(15);
        value.setGravity(Gravity.END);
        value.setTextColor(c.getColor(R.color.mobile_color_primary));
        row.addView(value);
        android.widget.ImageView arrow = new android.widget.ImageView(c);
        arrow.setImageResource(R.drawable.ic_watch_expand);
        arrow.setImageTintList(android.content.res.ColorStateList.valueOf(c.getColor(R.color.mobile_color_on_surface_secondary)));
        arrow.setRotation(out ? 180f : 0f);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(StreamCloudMusicAdapter.dp(c, 20), StreamCloudMusicAdapter.dp(c, 20));
        arrowParams.setMarginStart(StreamCloudMusicAdapter.dp(c, 6));
        row.addView(arrow, arrowParams);
        for (int i = 0; out && i < values.length; i++) {
            int index = i;
            LinearLayout choice = checkRow(parent, values[i], i == now, () -> {
                if (index != now) pick.accept(index);
            });
            choice.setPaddingRelative(StreamCloudMusicAdapter.dp(c, 38), 0, choice.getPaddingEnd(), 0);
        }
    }

    /** A row with a check at its end while {@code on}. */
    private static LinearLayout checkRow(ViewGroup parent, int label, boolean on, Runnable toggle) {
        android.content.Context c = parent.getContext();
        LinearLayout row = endRow(parent, label, toggle);
        android.widget.ImageView check = new android.widget.ImageView(c);
        check.setImageResource(R.drawable.ic_mobile_check);
        check.setImageTintList(android.content.res.ColorStateList.valueOf(c.getColor(R.color.mobile_color_primary)));
        check.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        row.addView(check, new LinearLayout.LayoutParams(StreamCloudMusicAdapter.dp(c, 22), StreamCloudMusicAdapter.dp(c, 22)));
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCheckable(true);
                info.setChecked(on);
            }
        });
        return row;
    }

    private static LinearLayout endRow(ViewGroup parent, int label, Runnable onClick) {
        android.content.Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(StreamCloudMusicAdapter.dp(c, 48));
        int h = StreamCloudMusicAdapter.dp(c, 22), v = StreamCloudMusicAdapter.dp(c, 8);
        row.setPadding(h, v, h, v);
        android.util.TypedValue ripple = new android.util.TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        TextView name = new TextView(c);
        name.setText(label);
        name.setTextSize(16);
        name.setTextColor(c.getColor(R.color.mobile_color_on_surface));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wide.setMarginEnd(StreamCloudMusicAdapter.dp(c, 12));
        row.addView(name, wide);
        row.setOnClickListener(x -> {
            Haptics.click(x);
            onClick.run();
        });
        parent.addView(row, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        return row;
    }

    /** An open centred popup whose rows changed: as tall as they need, still in the middle. */
    private static void fit(Activity a, PopupWindow popup) {
        View glass = popup.getContentView();
        glass.measure(View.MeasureSpec.makeMeasureSpec(popup.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        View decor = a.getWindow().getDecorView();
        android.view.WindowInsets insets = decor.getRootWindowInsets();
        int margin = StreamCloudMusicAdapter.dp(a, 12);
        int top = (insets != null ? insets.getSystemWindowInsetTop() : 0) + margin;
        int bottom = decor.getHeight() - (insets != null ? insets.getSystemWindowInsetBottom() : 0) - margin;
        int height = Math.min(glass.getMeasuredHeight(), bottom - top);
        popup.update((decor.getWidth() - popup.getWidth()) / 2, top + (bottom - top - height) / 2, popup.getWidth(), height);
    }

    /** A labelled glass slider, its value at the label's end; a drag plays the sheet's settings ({@code apply} in the tag). */
    @SuppressWarnings("unchecked")
    private static android.widget.SeekBar slider(LinearLayout parent, int label, int max,
                                                 java.util.function.IntFunction<String> value) {
        android.content.Context c = parent.getContext();
        LinearLayout top = new LinearLayout(c);
        int pad = StreamCloudMusicAdapter.dp(c, 22);
        top.setPadding(pad, StreamCloudMusicAdapter.dp(c, 10), pad, 0);
        TextView name = new TextView(c);
        name.setText(label);
        name.setTextSize(15);
        name.setTextColor(c.getColor(R.color.mobile_color_on_surface));
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView shown = new TextView(c);
        shown.setTextSize(15);
        shown.setTextColor(c.getColor(R.color.mobile_color_on_surface_secondary));
        top.addView(shown);
        parent.addView(top);
        com.newtube.mobile.ui.common.GlassSlider slider = new com.newtube.mobile.ui.common.GlassSlider(c);
        slider.setMax(max);
        slider.setContentDescription(c.getString(label));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(StreamCloudMusicAdapter.dp(c, 8));
        params.setMarginEnd(StreamCloudMusicAdapter.dp(c, 8));
        parent.addView(slider, params);
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar s, int progress, boolean fromUser) {
                shown.setText(value.apply(progress));
                if (!fromUser) return;
                Haptics.tick(s);
                ((Consumer<Boolean>) s.getTag()).accept(true);
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar s) {
            }
        });
        shown.setText(value.apply(0));
        return slider;
    }

    /**
     * The player minimized may land on YouTube (a song started from YouTube search, a link, the
     * notification), where the page waited until MeeTune was next opened: bring MeeTune up, its
     * onResume opens it. Over MeeTune this only reorders the instance already there.
     */
    private static void showStreamCloudMusic(Activity activity) {
        Intent launch = StreamCloudMusicActivity.musicHomeIntent(activity);
        Video playing = com.newtube.mobile.ui.playback.MiniPlayerBridge.getVideo();
        androidx.media3.exoplayer.ExoPlayer player =
                com.newtube.mobile.ui.playback.MiniPlayerBridge.getPlayer();
        if (playing != null && StreamCloudMusic.isMusic(playing)) {
            if (player != null) player.pause();
            launch.putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_VIDEO_ID, playing.videoId)
                    .putExtra(
                            StreamCloudMusicActivity.EXTRA_MUSIC_POSITION_MS,
                            player == null ? 0L : player.getCurrentPosition(),
                    )
                    .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_TITLE, playing.getTitle())
                    .putExtra(StreamCloudMusicActivity.EXTRA_MUSIC_SUBTITLE, playing.getAuthor())
                    .putExtra(
                            StreamCloudMusicActivity.EXTRA_MUSIC_THUMBNAIL,
                            playing.getThumbnailUrl(),
                    );
        }
        activity.startActivity(launch);
    }

    static void show(Activity activity, View anchor, MusicApi.Item item, Consumer<String> openBrowse, Row... tail) {
        place(activity, build(activity, item, openBrowse, null, null, tail), anchor, false);
    }

    private static PopupWindow build(Activity a, MusicApi.Item item, Consumer<String> openBrowse,
                                     @Nullable Row car, @Nullable Row upgrade, Row... tail) {
        LinearLayout content = new LinearLayout(a);
        boolean switches = false;
        for (Row r : tail) switches |= r != null && r.on != null;
        // a switch takes 58dp of the row: wider, "Pulse to the beat" still fits beside it
        PopupWindow popup = glassPopup(a, content, switches ? 280 : 264, 28);
        LinearLayout top = new LinearLayout(a);
        top.setPadding(StreamCloudMusicAdapter.dp(a, 8), StreamCloudMusicAdapter.dp(a, 6), StreamCloudMusicAdapter.dp(a, 8), StreamCloudMusicAdapter.dp(a, 2));
        content.addView(top);
        button(top, R.drawable.ic_streamcloud_music_heart, R.string.streamcloud_music_like, () -> {
            popup.dismiss();
            rate(a, item, "like", R.string.streamcloud_music_liked_done);
        });
        button(top, R.drawable.ic_streamcloud_music_heart_broken, R.string.streamcloud_music_dislike, () -> {
            popup.dismiss();
            rate(a, item, "dislike", R.string.streamcloud_music_disliked);
        });
        button(top, R.drawable.ic_streamcloud_music_share, R.string.mobile_watch_share, () -> {
            popup.dismiss();
            a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, Uri.parse(MusicApi.ORIGIN + "/watch?v=" + item.videoId).toString()), null));
        });
        content.addView(divider(a));
        for (Row first : new Row[] {car, upgrade}) {
            if (first != null) {
                row(content, first.icon, a.getString(first.label), first.detail != null ? first.detail.get() : null, () -> {
                    popup.dismiss();
                    first.run.run();
                });
            }
        }
        row(content, R.drawable.ic_streamcloud_music_video, a.getString(R.string.streamcloud_music_convert_video), null, () -> {
            popup.dismiss();
            StreamCloudMusic.watch(a, item);
        });
        boolean videoSong = StreamCloudMusic.playingVideoSong(item.videoId);
        row(content, R.drawable.ic_streamcloud_music_video_song, a.getString(videoSong
                ? R.string.streamcloud_music_hide_video_song : R.string.streamcloud_music_play_video_song), null, () -> {
            popup.dismiss();
            if (videoSong) StreamCloudMusic.hideVideoSong(a, item);
            else StreamCloudMusic.playVideoSong(a, item);
        });
        content.addView(divider(a));
        row(content, R.drawable.ic_player_playlist_add, a.getString(R.string.dialog_add_to_playlist), null, () -> {
            popup.dismiss();
            StreamCloudMusicLibrary.addSheet(a, item);
        });
        content.addView(divider(a));
        row(content, R.drawable.ic_streamcloud_music_radio, a.getString(R.string.streamcloud_music_start_radio), null, () -> {
            popup.dismiss();
            MusicApi.Item radio = copy(item);
            radio.playlistId = null; // StreamCloudMusic.video makes it the song's own radio (RDAMVM)
            StreamCloudMusic.startRadio(a, radio);
        });
        row(content, R.drawable.ic_streamcloud_music_play_next, a.getString(R.string.streamcloud_music_play_next), null, () -> {
            popup.dismiss();
            StreamCloudMusic.queue(a, item, true);
            MobileSnackbar.show(a, R.string.streamcloud_music_queued_next);
        });
        row(content, R.drawable.ic_player_queue, a.getString(R.string.streamcloud_music_add_queue), null, () -> {
            popup.dismiss();
            StreamCloudMusic.queue(a, item, false);
            MobileSnackbar.show(a, R.string.streamcloud_music_queued);
        });
        com.newtube.mobile.downloads.DownloadItem saved = StreamCloudMusic.songDownload(a, item.videoId);
        if (saved != null) { // already on the phone (or coming): its Delete instead of a second Download
            row(content, R.drawable.ic_streamcloud_music_delete, a.getString(R.string.mobile_download_delete), null, () -> {
                popup.dismiss();
                com.newtube.mobile.downloads.DownloadMenu.delete(a, saved);
                com.newtube.mobile.ui.playback.StreamCloudMusicPlayerSkin.forgetLyrics(a, saved.videoId);
                MobileSnackbar.show(a, R.string.streamcloud_music_download_deleted);
                if (a instanceof StreamCloudMusicActivity) ((StreamCloudMusicActivity) a).downloadsChanged();
            });
        } else if (!StreamCloudMusicAddons.is(item.videoId) || StreamCloudMusicAddons.keeps(a, item.videoId)) row(content, R.drawable.ic_streamcloud_music_download, a.getString(R.string.streamcloud_music_download), null, () -> {
            popup.dismiss();
            if (StreamCloudMusicAddons.is(item.videoId)) {
                downloadAddon(a, item);
                return;
            }
            com.newtube.mobile.downloads.DownloadPicker.show(a, StreamCloudMusic.video(item), StreamCloudMusic.downloadQuality(a));
            if (StreamCloudMusic.downloadLyrics(a)) {
                com.newtube.mobile.ui.playback.StreamCloudMusicPlayerSkin.keepLyrics(a, StreamCloudMusic.video(item));
            }
        });
        row(content, R.drawable.ic_streamcloud_music_broom, a.getString(R.string.streamcloud_music_uncache), null, () -> {
            popup.dismiss();
            String id = item.videoId;
            StreamCloudMusic.run(a, () -> StreamCloudMusic.uncache(a, id), (removed, error) ->
                    MobileSnackbar.show(a, removed != null && removed > 0
                            ? R.string.streamcloud_music_uncached : R.string.streamcloud_music_uncache_none));
        });
        content.addView(divider(a));
        if (item.albumId != null) {
            row(content, R.drawable.ic_streamcloud_music_album, a.getString(R.string.streamcloud_music_open_album), item.album, () -> {
                popup.dismiss();
                openBrowse.accept(item.albumId);
            });
        }
        if (item.artistId != null) {
            row(content, R.drawable.ic_streamcloud_music_artist, a.getString(R.string.streamcloud_music_open_artist), item.artist, () -> {
                popup.dismiss();
                openBrowse.accept(item.artistId);
            });
        }
        row(content, R.drawable.ic_streamcloud_music_info, a.getString(R.string.streamcloud_music_song_info), null, () -> {
            popup.dismiss();
            songInfo(a, item, null);
        });
        if (tail.length > 0) {
            content.addView(divider(a));
            for (Row extra : tail) {
                if (extra == null) continue;
                if (extra.on != null) {
                    switchRow(content, popup, extra);
                    continue;
                }
                String label = a.getString(extra.label);
                String detail = extra.detail != null ? extra.detail.get() : null;
                TextView view = row(content, extra.icon, label, detail, () -> {
                    popup.dismiss();
                    extra.run.run();
                });
                if (extra.detail != null) refreshDetail(popup, view, label, extra.detail, detail);
                if (extra.longPress != null) {
                    view.setOnLongClickListener(x -> {
                        Haptics.longPress(x);
                        popup.dismiss();
                        extra.longPress.run();
                        return true;
                    });
                }
            }
        }
        return popup;
    }

    /** An on/off row: its name, and the switch at the end where the menu's padding ends. */
    private static void switchRow(ViewGroup parent, PopupWindow popup, Row r) {
        android.content.Context c = parent.getContext();
        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(line, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        TextView text = row(line, r.icon, c.getString(r.label), null, () -> { });
        text.setClickable(false);
        text.setBackground(null);
        text.setMaxLines(2); // a long translation wraps rather than losing its end to the switch
        android.graphics.drawable.Drawable icon = text.getCompoundDrawablesRelative()[0];
        int size = StreamCloudMusicAdapter.dp(c, 24); // the other rows' icon size, whatever the drawable's own
        icon.setBounds(0, 0, size, size);
        text.setCompoundDrawablesRelative(icon, null, null, null);
        text.setPaddingRelative(text.getPaddingStart(), text.getPaddingTop(), 0, text.getPaddingBottom());
        text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        com.newtube.mobile.ui.common.GlassSwitch knob = com.newtube.mobile.ui.common.GlassSwitch.addToRow(
                line, r.on.getAsBoolean(), StreamCloudMusicAdapter.dp(c, 22));
        android.util.TypedValue ripple = new android.util.TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        line.setBackgroundResource(ripple.resourceId);
        line.setOnClickListener(x -> {
            Haptics.click(x);
            r.run.run();
            knob.setChecked(r.on.getAsBoolean());
        });
        if (r.longPress != null) {
            line.setOnLongClickListener(x -> {
                Haptics.longPress(x);
                popup.dismiss();
                r.longPress.run();
                return true;
            });
        }
    }

    private static void refreshDetail(PopupWindow popup, TextView view, String label,
                                      Supplier<String> detail, String previous) {
        view.postDelayed(() -> {
            if (!popup.isShowing()) return;
            String current = detail.get();
            if (!TextUtils.equals(current, previous)) setRowText(view, label, current);
            refreshDetail(popup, view, label, detail, current);
        }, 500);
    }

    @Nullable
    public static Row karaoke(Activity activity) {
        if (KaraokePack.abi(activity) == null) return null;
        return new Row(R.drawable.ic_mobile_mic, R.string.streamcloud_music_karaoke_name,
                () -> karaokeDetail(activity), () -> {
                    switch (KaraokePack.state(activity)) {
                        case NOT_DOWNLOADED:
                            downloadKaraoke(activity, true);
                            break;
                        case DOWNLOADING:
                            MobileSnackbar.show(activity, R.string.streamcloud_music_karaoke_still_downloading);
                            break;
                        case READY:
                            if (StreamCloudMusicKaraoke.isOn()) {
                                StreamCloudMusicKaraoke.setOn(false);
                                MobileSnackbar.show(activity, R.string.streamcloud_music_karaoke_off_snack);
                            } else {
                                enableKaraoke(activity);
                            }
                            break;
                    }
                });
    }

    private static String karaokeDetail(Context context) {
        String detail;
        switch (KaraokePack.state(context)) {
            case DOWNLOADING:
                detail = context.getString(R.string.streamcloud_music_downloading, KaraokePack.percent());
                break;
            case READY:
                if (StreamCloudMusicKaraoke.isOn()) return context.getString(R.string.mobile_menu_on);
                detail = context.getString(R.string.mobile_menu_off);
                break;
            case NOT_DOWNLOADED:
                detail = context.getString(R.string.streamcloud_music_karaoke_download, karaokeMb(context));
                break;
            default:
                return "";
        }
        return context.getString(R.string.streamcloud_music_karaoke_beta_detail, detail);
    }

    /** The engine comes with the first download and goes with the model, so it is nearly always both. */
    static int karaokeMb(Context context) {
        return KaraokePack.runtimeReady(context) ? 28 : 39;
    }

    /** Asks before the one-time download. From the player, karaoke turns on when it finishes. */
    static void downloadKaraoke(Activity activity, boolean enableWhenReady) {
        glassConfirm(activity, activity.getString(R.string.streamcloud_music_karaoke_beta),
                activity.getString(R.string.streamcloud_music_karaoke_download_message, karaokeMb(activity)),
                android.R.string.cancel, R.string.streamcloud_music_download,
                () -> startKaraokeDownload(activity, enableWhenReady));
    }

    private static void startKaraokeDownload(Activity activity, boolean enableWhenReady) {
        Context app = activity.getApplicationContext();
        boolean started = KaraokePack.download(app, success -> {
            if (!success) MobileSnackbar.show(app, R.string.streamcloud_music_karaoke_download_failed);
            else if (enableWhenReady) enableKaraoke(activity);
        });
        MobileSnackbar.show(activity, started ? R.string.streamcloud_music_karaoke_downloading_snack
                : R.string.streamcloud_music_karaoke_still_downloading);
    }

    private static void enableKaraoke(Activity activity) {
        Context app = activity.getApplicationContext();
        StreamCloudMusic.run(activity, () -> KaraokePack.enable(app), (loaded, error) -> MobileSnackbar.show(activity,
                Boolean.TRUE.equals(loaded) ? R.string.streamcloud_music_karaoke_on_snack : R.string.streamcloud_music_karaoke_load_failed));
    }

    static void glassConfirm(Activity a, @Nullable String title, String message, int cancelLabel,
                             int actionLabel, Runnable action) {
        LinearLayout content = new LinearLayout(a);
        PopupWindow popup = glassPrompt(a, content, title, message, cancelLabel);
        TextView confirm = content.findViewById(android.R.id.button1);
        confirm.setText(actionLabel);
        confirm.setVisibility(View.VISIBLE);
        confirm.setOnClickListener(v -> dismissPrompt(popup, action));
        place(a, popup, null, true);
    }

    static PopupWindow glassPrompt(Activity a, LinearLayout content, @Nullable String title,
                                   @Nullable String message, int cancelLabel) {
        a.getLayoutInflater().inflate(R.layout.streamcloud_music_glass_prompt, content);
        PopupWindow popup = glassPopup(a, content, 320, 28);
        TextView heading = content.findViewById(android.R.id.title);
        heading.setText(title);
        heading.setVisibility(title == null ? View.GONE : View.VISIBLE);
        TextView body = content.findViewById(android.R.id.message);
        body.setText(message);
        body.setVisibility(message == null ? View.GONE : View.VISIBLE);
        TextView cancel = content.findViewById(android.R.id.button2);
        cancel.setText(cancelLabel);
        cancel.setOnClickListener(v -> dismissPrompt(popup, null));
        return popup;
    }

    static void dismissPrompt(PopupWindow popup, @Nullable Runnable action) {
        // The glass remains visible during its closing animation. Accept only the first tap.
        if (!popup.isTouchable()) return;
        popup.setTouchable(false);
        popup.dismiss();
        if (action != null) action.run();
    }

    /** Lyrics offset: earlier or later by half a second, or back to none; the menu stays while it's tuned. */
    public static void lyricsOffset(Activity a, LongSupplier get, LongConsumer set) {
        LinearLayout content = new LinearLayout(a);
        PopupWindow popup = glassPopup(a, content, 280, 28);
        TextView value = new TextView(a);
        value.setTextSize(17);
        value.setGravity(Gravity.CENTER);
        value.setTextColor(a.getColor(R.color.mobile_color_on_surface));
        int pad = StreamCloudMusicAdapter.dp(a, 14);
        value.setPadding(pad, pad, pad, StreamCloudMusicAdapter.dp(a, 4));
        Runnable show = () -> value.setText(a.getString(R.string.streamcloud_music_lyrics_offset_value,
                (get.getAsLong() > 0 ? "+" : "") + String.format(java.util.Locale.getDefault(), "%.1f", get.getAsLong() / 1000f)));
        show.run();
        content.addView(value);
        LinearLayout buttons = new LinearLayout(a);
        content.addView(buttons);
        button(buttons, R.drawable.ic_streamcloud_music_rewind, R.string.streamcloud_music_lyrics_later, () -> {
            set.accept(get.getAsLong() - 500);
            show.run();
        });
        button(buttons, R.drawable.ic_mobile_tune, R.string.streamcloud_music_lyrics_reset, () -> {
            set.accept(0);
            show.run();
        });
        button(buttons, R.drawable.ic_streamcloud_music_forward, R.string.streamcloud_music_lyrics_sooner, () -> {
            set.accept(get.getAsLong() + 500);
            show.run();
        });
        place(a, popup, null, true);
    }

    /**
     * The playing song's canvas: on or off for this song, and with a music-video loop, another part of
     * it or not this video. {@code loop}: a music-video loop is what shows now. {@code reload} asks for
     * the song's canvas again after a pick.
     */
    public static void canvas(Activity a, Video video, boolean loop, Runnable reload) {
        String id = video.videoId;
        if (id == null) return;
        LinearLayout content = new LinearLayout(a);
        PopupWindow popup = glassPopup(a, content, 264, 28);
        boolean off = StreamCloudMusicCanvas.isOff(a, id);
        row(content, R.drawable.ic_streamcloud_music_video, a.getString(off ? R.string.streamcloud_music_canvas_song_on : R.string.streamcloud_music_canvas_song_off), null, () -> {
            popup.dismiss();
            StreamCloudMusicCanvas.setOff(a, id, !off);
            reload.run();
        });
        if (!off && StreamCloudMusicCanvas.videoLoops(a) && StreamCloudMusicCanvas.hasVideo(id)) {
            boolean notVideo = StreamCloudMusicCanvas.isNotVideo(a, id);
            if (loop && !notVideo) {
                row(content, R.drawable.ic_streamcloud_music_forward, a.getString(R.string.streamcloud_music_canvas_next_part), null, () -> {
                    popup.dismiss();
                    StreamCloudMusicCanvas.nextPart(a, id);
                    reload.run();
                });
            }
            if (loop || notVideo) row(content, R.drawable.ic_streamcloud_music_video, a.getString(notVideo ? R.string.streamcloud_music_canvas_use_video
                    : R.string.streamcloud_music_canvas_not_video), null, () -> {
                popup.dismiss();
                StreamCloudMusicCanvas.setNotVideo(a, id, !notVideo);
                reload.run();
            });
        }
        place(a, popup, null, true);
    }

    /** A frosted popup like MeeTube's: the page copied as it opens, blurred inside its corners; scrolls when taller than the screen. */
    static PopupWindow glassPopup(Activity a, LinearLayout content, int widthDp, int cornerDp) {
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = StreamCloudMusicAdapter.dp(a, 6);
        content.setPadding(0, pad, 0, pad);
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        // No fading edges (issue #488): the fade is an offscreen layer redrawn every scroll frame, half
        // the menu's slow frames on a mid-range phone.
        scroll.addView(content);
        // The glass (its rim is an overlay) on a frame around the list: on the ScrollView itself the rim
        // scrolled with the items, and a tall menu showed its rounded edge cutting through them.
        android.widget.FrameLayout glass = new android.widget.FrameLayout(a);
        glass.addView(scroll);
        float corner = StreamCloudMusicAdapter.dp(a, cornerDp);
        glass.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        glass.setClipToOutline(true);
        com.newtube.mobile.ui.common.SheetGlass.frost(glass, a.getWindow(), corner);
        PopupWindow popup = new PopupWindow(glass, StreamCloudMusicAdapter.dp(a, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT, true) {
            private boolean mClosing;

            /** Shrinks back into where it popped from (place's pivot), then closes. */
            @Override
            public void dismiss() {
                if (mClosing) return;
                if (!isShowing() || !glass.isAttachedToWindow()) {
                    super.dismiss();
                    return;
                }
                mClosing = true;
                glass.animate().cancel();
                glass.animate().setUpdateListener(null).scaleX(0.15f).scaleY(0.15f).alpha(0f).setDuration(220)
                        .setInterpolator(new android.view.animation.AnticipateInterpolator(0.8f))
                        .withEndAction(super::dismiss).start();
            }
        };
        popup.setElevation(StreamCloudMusicAdapter.dp(a, 12));
        Haptics.watch(popup);
        return popup;
    }

    /**
     * Shows {@code popup} whole on screen and pops it open. Beside {@code anchor} (below it, or above
     * when there is no room below, slid up to fit); with no anchor, at the screen's end edge or centre.
     * Only a menu taller than the space between the bars scrolls.
     */
    static void place(Activity a, PopupWindow popup, @Nullable View anchor, boolean center) {
        View decor = a.getWindow().getDecorView();
        View glass = popup.getContentView();
        int width = popup.getWidth();
        glass.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        android.view.WindowInsets insets = decor.getRootWindowInsets();
        int barTop = insets != null ? insets.getSystemWindowInsetTop() : 0;
        int barBottom = insets != null ? insets.getSystemWindowInsetBottom() : 0;
        int margin = StreamCloudMusicAdapter.dp(a, 12);
        int screenW = decor.getWidth();
        int screenH = decor.getHeight();
        int minY = barTop + margin;
        int maxBottom = screenH - barBottom - margin;
        int height = Math.min(glass.getMeasuredHeight(), maxBottom - minY);
        popup.setHeight(height);
        int x;
        int y;
        float pivotX;
        float pivotY;
        if (anchor != null) {
            int[] at = new int[2];
            anchor.getLocationInWindow(at);
            x = Math.max(margin, Math.min(at[0] + anchor.getWidth() - width, screenW - width - margin));
            y = at[1] + anchor.getHeight();
            if (y + height > maxBottom) y = at[1] - height; // no room below: open upwards
            y = Math.max(minY, Math.min(y, maxBottom - height));
            pivotX = at[0] + anchor.getWidth() / 2f - x;
            pivotY = at[1] + anchor.getHeight() / 2f - y;
        } else {
            x = center ? (screenW - width) / 2 : screenW - width - StreamCloudMusicAdapter.dp(a, 16);
            y = minY + (maxBottom - minY - height) / 2;
            pivotX = center ? width / 2f : width;
            pivotY = height / 2f;
        }
        popup.setAnimationStyle(0); // the pop below instead of the window's fade
        popup.showAtLocation(decor, Gravity.TOP | Gravity.START, x, y);
        glass.setPivotX(Math.max(0, Math.min(pivotX, width)));
        glass.setPivotY(Math.max(0, Math.min(pivotY, height)));
        // a bubble blown out of where it was asked for: from a dot, a soft overshoot, settles
        glass.setScaleX(0.15f);
        glass.setScaleY(0.15f);
        glass.setAlpha(0f);
        glass.animate().scaleX(1f).scaleY(1f).setDuration(460)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.0f))
                .setUpdateListener(v -> glass.setAlpha(Math.min(1f, v.getAnimatedFraction() * 3f))).start();
    }

    /** A song's thumbs up or down on YouTube Music; signed out a like goes in the phone's Liked music. */
    private static void rate(Activity a, MusicApi.Item item, String action, int done) {
        if (!MusicApi.signedIn(a) && "like".equals(action)) {
            StreamCloudMusic.run(a, () -> {
                CarMusic.like(a, item.videoId, item.title, item.artist != null ? item.artist : StreamCloudMusic.artist(item.subtitle), item.art, true);
                return true;
            }, (ok, error) -> MobileSnackbar.show(a, ok != null ? done : R.string.streamcloud_music_rate_failed));
            return;
        }
        if (!MusicApi.signedIn(a)) {
            MobileSnackbar.show(a, R.string.streamcloud_music_rate_sign_in);
            return;
        }
        StreamCloudMusic.run(a, () -> MusicApi.rate(a, item.videoId, action), (ok, error) ->
                MobileSnackbar.show(a, ok != null ? done : R.string.streamcloud_music_rate_failed));
    }

    private static MusicApi.Item copy(MusicApi.Item item) {
        MusicApi.Item copy = new MusicApi.Item();
        copy.title = item.title;
        copy.subtitle = item.subtitle;
        copy.art = item.art;
        copy.videoId = item.videoId;
        copy.playlistId = item.playlistId;
        copy.kind = item.kind;
        copy.artist = item.artist;
        return copy;
    }

    /** MEETUBE(issue #413): a long press on the music player's cover, with what is playing ("OPUS · 147 kbps"). */
    public static void songInfoForPlayer(Activity a, Video video, @Nullable String audio) {
        songInfo(a, StreamCloudMusic.item(video), audio);
    }

    /** MEETUNE(add-ons): a song only an add-on has, kept in the phone's Music folder (Phone music lists it). */
    static void downloadAddon(Activity a, MusicApi.Item item) {
        String write = android.Manifest.permission.WRITE_EXTERNAL_STORAGE;
        if (android.os.Build.VERSION.SDK_INT < 29
                && a.checkSelfPermission(write) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{write}, 0); // Android 9 and older: allowed, the next tap saves it
            return;
        }
        StreamCloudMusic.run(a, () -> {
            StreamCloudMusicAddons.download(a.getApplicationContext(), item);
            return true;
        }, (ok, error) -> MobileSnackbar.show(a, ok != null ? R.string.streamcloud_music_source_downloading
                : error instanceof StreamCloudMusicAddons.Refused ? ((StreamCloudMusicAddons.Refused) error).message : R.string.streamcloud_music_source_unreachable));
    }

    /** Song info: its title, artist, album and length (and audio, from the player) on the same frosted glass. */
    private static void songInfo(Activity a, MusicApi.Item item, @Nullable String audio) {
        LinearLayout content = new LinearLayout(a);
        PopupWindow popup = glassPopup(a, content, 300, 28);
        infoLine(content, R.string.streamcloud_music_info_title, item.title);
        infoLine(content, R.string.streamcloud_music_info_artist, item.artist != null ? item.artist : StreamCloudMusic.artist(item.subtitle));
        infoLine(content, R.string.streamcloud_music_info_album, item.album);
        infoLine(content, R.string.streamcloud_music_info_length, item.duration);
        infoLine(content, R.string.streamcloud_music_info_audio, audio);
        place(a, popup, null, true);
        if (!StreamCloudMusicAddons.hasInfo(a)) return;
        StreamCloudMusic.run(a, () -> StreamCloudMusicAddons.info(a, item), (more, error) -> {
            if (more == null || more.isEmpty() || !popup.isShowing()) return;
            for (java.util.Map.Entry<Integer, String> line : more.entrySet()) infoLine(content, line.getKey(), line.getValue());
            View glass = popup.getContentView(), decor = a.getWindow().getDecorView();
            glass.measure(View.MeasureSpec.makeMeasureSpec(popup.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int height = Math.min(glass.getMeasuredHeight(), decor.getHeight() - StreamCloudMusicAdapter.dp(a, 120)); // clear of the bars
            popup.update((decor.getWidth() - popup.getWidth()) / 2, (decor.getHeight() - height) / 2, popup.getWidth(), height);
        });
    }

    private static void infoLine(ViewGroup parent, int label, @Nullable String value) {
        if (value == null || value.isEmpty()) return;
        android.content.Context c = parent.getContext();
        TextView line = new TextView(c);
        int h = StreamCloudMusicAdapter.dp(c, 20);
        int v = StreamCloudMusicAdapter.dp(c, 10);
        line.setPadding(h, v, h, v);
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(c.getString(label));
        text.setSpan(new android.text.style.ForegroundColorSpan(c.getColor(R.color.mobile_color_on_surface_secondary)),
                0, text.length(), 0);
        text.setSpan(new android.text.style.RelativeSizeSpan(0.85f), 0, text.length(), 0);
        text.append('\n').append(value);
        line.setText(text);
        line.setTextSize(16);
        line.setTextColor(c.getColor(R.color.mobile_color_on_surface));
        line.setTextIsSelectable(true);
        parent.addView(line, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** One of the menu's top three: its icon over its name. */
    private static void button(ViewGroup parent, int icon, int label, Runnable onClick) {
        android.content.Context c = parent.getContext();
        TextView button = new TextView(c);
        button.setText(label);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(c.getColor(R.color.mobile_color_on_surface));
        android.graphics.drawable.Drawable drawable = c.getDrawable(icon).mutate();
        drawable.setTint(c.getColor(R.color.mobile_color_on_surface));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, drawable, null, null);
        button.setCompoundDrawablePadding(StreamCloudMusicAdapter.dp(c, 6));
        int v = StreamCloudMusicAdapter.dp(c, 10);
        button.setPadding(0, v, 0, v);
        android.util.TypedValue ripple = new android.util.TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        button.setBackgroundResource(ripple.resourceId);
        button.setOnClickListener(x -> {
            Haptics.click(x);
            onClick.run();
        });
        parent.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    /** A menu row with its icon, and a second line under the name when there is one (the album, the artist). */
    static TextView row(ViewGroup parent, int icon, String label, @Nullable String detail, Runnable onClick) {
        android.content.Context c = parent.getContext();
        TextView row = new TextView(c);
        setRowText(row, label, detail);
        row.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.setTextSize(16);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setTextColor(c.getColor(R.color.mobile_color_on_surface));
        android.graphics.drawable.Drawable drawable = c.getDrawable(icon).mutate();
        drawable.setTint(c.getColor(R.color.mobile_color_on_surface));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null);
        row.setCompoundDrawablePadding(StreamCloudMusicAdapter.dp(c, 20));
        int h = StreamCloudMusicAdapter.dp(c, 22);
        int v = StreamCloudMusicAdapter.dp(c, 10);
        row.setPadding(h, v, h, v);
        android.util.TypedValue ripple = new android.util.TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        row.setOnClickListener(x -> {
            Haptics.click(x);
            onClick.run();
        });
        parent.addView(row, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        return row;
    }

    private static void setRowText(TextView row, String label, @Nullable String detail) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(label);
        if (!TextUtils.isEmpty(detail)) {
            int start = text.length() + 1;
            text.append('\n').append(detail);
            text.setSpan(new android.text.style.ForegroundColorSpan(row.getContext().getColor(R.color.mobile_color_on_surface_secondary)),
                    start, text.length(), 0);
            text.setSpan(new android.text.style.RelativeSizeSpan(0.82f), start, text.length(), 0);
        }
        row.setText(text);
        row.setMaxLines(detail != null ? 2 : 1);
    }

    static View divider(Activity a) {
        View line = new View(a);
        line.setBackgroundColor(a.getColor(R.color.mobile_color_divider));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, StreamCloudMusicAdapter.dp(a, 1) / 2));
        params.setMargins(StreamCloudMusicAdapter.dp(a, 20), StreamCloudMusicAdapter.dp(a, 4), StreamCloudMusicAdapter.dp(a, 20),
                StreamCloudMusicAdapter.dp(a, 4));
        line.setLayoutParams(params);
        return line;
    }
}
