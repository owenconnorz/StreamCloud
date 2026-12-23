package com.newtube.mobile.player;

import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.ExoFormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.TrackSelectorManager;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.TrackSelectorUtil;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.track.MediaTrack;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.track.TrackFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Media3 replacement for {@code TrackSelectorManager}: translates the app's
 * {@link FormatItem} vocabulary (persisted presets, explicit picks, the quality sheet) into media3
 * {@code DefaultTrackSelector} parameters, and the current {@link Tracks} back into
 * {@link FormatItem} lists for the pickers.
 *
 * <p>Where the legacy manager had to hand-build adaptive {@code SelectionOverride}s to get ABR,
 * media3 does the right thing natively: a preset ("Auto up to 1080p60 vp9") maps to plain
 * constraints ({@code setMaxVideoSize/...FrameRate} + a soft codec preference) under which the
 * player's own {@code AdaptiveTrackSelection} adapts; an explicit rung maps to a
 * {@link TrackSelectionOverride}. Overrides bind to a concrete {@code TrackGroup} of the CURRENT
 * source, so explicit picks are re-resolved on every tracks change; the shared
 * {@code VideoStateController.restoreFormats} keeps calling {@code setFormat} on each new video,
 * exactly like on the legacy path.</p>
 */
public class Media3TrackAdapter {

    private static final String TAG = Media3TrackAdapter.class.getSimpleName();

    /** Marks YouTube's untranslated audio variant in the generated MPD's language label. */
    private static final String ORIGINAL_AUDIO_MARK = "original";

    private final DefaultTrackSelector mTrackSelector;
    /** What the app asked for, per renderer index. Never the momentary ABR rung. */
    private final FormatItem[] mTargets = new FormatItem[3];
    private Tracks mTracks = Tracks.EMPTY;
    /** NEWTUBE(mobile): default multi-audio videos to the untranslated ("original") track. */
    private boolean mPreferOriginalAudio;
    private List<String> mPreferredLanguages = new ArrayList<>();
    private boolean mAutoDubs;
    /**
     * MEETUBE(issue #85): the quality sheet's pick of a rung this phone's decoder reports it can't
     * play ({@link #getVideoFormatsBeyondDecoder}); only this exact item may pin such a track, so
     * Auto, Settings and every other pick still see supported tracks only. Static: it outlives an
     * engine restart, like the per-video pick it is (PlayerData.setVideoVideoFormat).
     */
    @Nullable
    private static volatile FormatItem sBeyondDecoderPick;

    /**
     * MEETUBE(force quality): Settings > Video quality > "Force quality". Auto and every "Up to" cap
     * then play the highest stream under the cap (1080p, or 720p on a video that tops out there)
     * instead of adapting to the measured bandwidth. Read on the next video's selection.
     */
    private static volatile boolean sForceQuality = true;
    private static final String PREFS = "meetube_player";
    private static final String KEY_FORCE_QUALITY = "force_quality";

    static void loadForceQuality(android.content.Context context) {
        sForceQuality = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getBoolean(KEY_FORCE_QUALITY, true);
    }

    public static boolean isForceQuality(android.content.Context context) {
        loadForceQuality(context);
        return sForceQuality;
    }

    public static void setForceQuality(android.content.Context context, boolean force) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_FORCE_QUALITY, force).apply();
        sForceQuality = force;
    }

    /**
     * MEETUBE(#596): Settings > Captions > Caption language. When captions are on they are always
     * in this language: the video's own track, else its auto-generated one, else YouTube's
     * translation; none at all rather than another language. "" follows the last pick instead.
     */
    private static volatile String sCaptionLanguage = "";
    private static final String KEY_CAPTION_LANGUAGE = "caption_language";
    private static final String KEY_SHORTS_CAPTIONS = "shorts_captions";

    public static String captionLanguage(android.content.Context context) {
        sCaptionLanguage = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getString(KEY_CAPTION_LANGUAGE, "");
        return sCaptionLanguage;
    }

    /** A track picked by hand in the captions sheet: shown as picked until the next video. */
    private static volatile FormatItem sManualCaption;

    public static void noteManualCaption(FormatItem item) {
        sManualCaption = item;
    }

    /** MEETUBE(issue #625): the CC button's track: the setting's language first, else this one, never off. */
    private static volatile FormatItem sTappedCaption;

    public static void noteTappedCaption(FormatItem item) {
        sTappedCaption = item;
    }

    public static void setCaptionLanguage(android.content.Context context, String code) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
                .putString(KEY_CAPTION_LANGUAGE, code).apply();
        sCaptionLanguage = code;
    }

    /** MEETUBE(#596): Settings > Captions > Captions on Shorts. Off, a Short never shows them. */
    public static boolean isShortsCaptions(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getBoolean(KEY_SHORTS_CAPTIONS, true);
    }

    public static void setShortsCaptions(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_SHORTS_CAPTIONS, on).apply();
    }

    Media3TrackAdapter(DefaultTrackSelector trackSelector) {
        mTrackSelector = trackSelector;
    }

    void setPreferOriginalAudio(boolean prefer) {
        mPreferOriginalAudio = prefer;
    }

    /**
     * MEETUBE(issue #256): with no pick, a dubbed video starts on the first of these languages
     * ("pt-BR", most wanted first) it has, before falling back to the original. AI dubs
     * ("dubbed-auto") count only with {@code autoDubs}. Empty: always the original.
     */
    void setPreferredAudioLanguages(List<String> languages, boolean autoDubs) {
        mPreferredLanguages = languages;
        mAutoDubs = autoDubs;
    }

    /** New source opened: stale (group-bound) overrides can't apply to the next video. */
    void onSourceChanged() {
        holdVideoQuality(0); // a drag's cap never carries into the next video
        sManualCaption = null;
        sTappedCaption = null;
        mTracks = Tracks.EMPTY;
        mTrackSelector.setParameters(mTrackSelector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT));
    }

    /**
     * NEWTUBE(bg-audio): drop the whole video renderer for true background audio-only playback
     * (no PiP, no in-app mini-player) so VIDEO stops both downloading and decoding; re-enable on
     * foreground return. Single owner for the flag: composes with the CURRENT parameters (never a
     * snapshot), so the quality/audio/subtitle writes elsewhere neither clear it nor are cleared by
     * it, and {@link #onSourceChanged} only drops group-bound overrides - so the flag survives an
     * autoplay-advance on the reused selector.
     */
    /** MEETUNE: a song's Streaming quality, the most its sound may take ({@code Integer.MAX_VALUE}: no cap). */
    void setMaxAudioBitrate(int bitsPerSecond) {
        if (mTrackSelector.getParameters().maxAudioBitrate != bitsPerSecond) {
            mTrackSelector.setParameters(mTrackSelector.buildUponParameters().setMaxAudioBitrate(bitsPerSecond));
        }
    }

    void setVideoTrackDisabled(boolean disabled) {
        mTrackSelector.setParameters(mTrackSelector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled));
    }

    /** MEETUBE(issue #491): the parameters before a seek bar drag capped the video; null when none is held. */
    private DefaultTrackSelector.Parameters mHeldParameters;

    /**
     * MEETUBE(issue #491): during a seek bar drag the video loads the best stream up to
     * {@code height}; 0 puts the parameters from before the drag back. Re-resolving targets waits
     * meanwhile, or the cap's own track change would undo it at once.
     */
    void holdVideoQuality(int height) {
        if (height > 0 && mHeldParameters == null) {
            mHeldParameters = mTrackSelector.getParameters();
            int side = VideoRung.ceilingSide(height);
            mTrackSelector.setParameters(mHeldParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setMaxVideoSize(side, side)
                    .setForceHighestSupportedBitrate(true));
        } else if (height <= 0 && mHeldParameters != null) {
            DefaultTrackSelector.Parameters held = mHeldParameters;
            mHeldParameters = null;
            mTrackSelector.setParameters(held);
        }
    }

    /** Fresh tracks from the player: re-resolve every explicit target against the new groups. */
    void onTracksChanged(Tracks tracks) {
        mTracks = tracks;
        if (mHeldParameters != null) {
            return; // a drag's cap; the targets apply again when it lets go
        }

        for (FormatItem target : mTargets) {
            if (target != null) {
                applyTarget(target);
            }
        }

        // No explicit audio pick anywhere: steer media3's default to the untranslated track
        // (YouTube auto-dubs put the dubbed language first otherwise).
        if (mPreferOriginalAudio && mTargets[FormatItem.TYPE_AUDIO] == null) {
            applyOriginalAudioDefault();
        }
        preferPremiumAac(tracks);
    }

    /**
     * MEETUBE(aac-256): Premium accounts can get itag 141 (AAC 256 kbps). media3 ranks audio by
     * sample rate before bitrate, so Opus 251 (48 kHz, ~160 kbps) beat it every time. When 141 is
     * here, add AAC to the preferred types (after Dolby's, which still win). A preference, not an
     * override: the AAC set still adapts down to 140 on a weak signal.
     */
    private void preferPremiumAac(Tracks tracks) {
        boolean premiumAac = false;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                String id = group.getTrackFormat(i).id;
                premiumAac |= group.isTrackSupported(i) && id != null && (id.equals("141") || id.startsWith("141-"));
            }
        }
        List<String> mimes = new ArrayList<>(mTrackSelector.getParameters().preferredAudioMimeTypes);
        boolean had = mimes.remove(androidx.media3.common.MimeTypes.AUDIO_AAC);
        if (premiumAac == had) {
            return; // already right; also keeps the reselection this triggers from looping
        }
        if (premiumAac) {
            mimes.add(androidx.media3.common.MimeTypes.AUDIO_AAC);
        }
        Log.d(TAG, "aac-256 prefer=%s", premiumAac);
        mTrackSelector.setParameters(mTrackSelector.buildUponParameters()
                .setPreferredAudioMimeTypes(mimes.toArray(new String[0])));
    }

    void selectFormat(FormatItem formatItem) {
        if (formatItem == null) {
            return;
        }

        int type = formatItem.getType();
        if (type < 0 || type >= mTargets.length) {
            return;
        }

        mTargets[type] = formatItem;
        applyTarget(formatItem);
    }

    @Nullable
    FormatItem getSelectedFormat(int rendererIndex) {
        FormatItem target = rendererIndex >= 0 && rendererIndex < mTargets.length ? mTargets[rendererIndex] : null;
        if (target != null) {
            return target;
        }

        // Fall back to what is actually playing.
        for (Tracks.Group group : mTracks.getGroups()) {
            if (Media3FormatConverter.rendererIndexForTrackType(group.getType()) != rendererIndex) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i)) {
                    return toFormatItem(rendererIndex, group, i, true);
                }
            }
        }

        return null;
    }

    List<FormatItem> getFormats(int rendererIndex) {
        List<FormatItem> result = new ArrayList<>();

        for (Tracks.Group group : mTracks.getGroups()) {
            if (Media3FormatConverter.rendererIndexForTrackType(group.getType()) != rendererIndex) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) {
                    continue;
                }
                result.add(toFormatItem(rendererIndex, group, i, group.isTrackSelected(i)));
            }
        }

        if (rendererIndex == TrackSelectorManager.RENDERER_INDEX_VIDEO) {
            sortVideoFormats(result);
        }

        return result;
    }

    /**
     * MEETUBE(issue #85): the video tracks {@link #getFormats} leaves out because the decoder
     * reports their size or frame rate beyond it (a 2160p60 on a 2K30 decoder) - not those of a
     * codec it has no decoder for. YouTube offers these anyway, and many decoders understate
     * themselves; a pick of one goes through {@link #allowBeyondDecoder}. Same order as getFormats.
     */
    List<FormatItem> getVideoFormatsBeyondDecoder() {
        List<FormatItem> result = new ArrayList<>();
        for (Tracks.Group group : mTracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_VIDEO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (group.getTrackSupport(i) == C.FORMAT_EXCEEDS_CAPABILITIES) {
                    result.add(toFormatItem(TrackSelectorManager.RENDERER_INDEX_VIDEO, group, i,
                            group.isTrackSelected(i)));
                }
            }
        }
        sortVideoFormats(result);
        return result;
    }

    /** The next {@link #selectFormat} of exactly this item may pin a track beyond the decoder. */
    static void allowBeyondDecoder(FormatItem item) {
        sBeyondDecoderPick = item;
    }

    /**
     * The pickers expect quality-descending order ("first of each rung is its best variant").
     * Rungs by class, not height: a vertical video's 608x1080 is a 480p stream.
     */
    private static void sortVideoFormats(List<FormatItem> formats) {
        Collections.sort(formats, (item1, item2) -> {
            int rung1 = VideoRung.classHeight(item1.getWidth(), item1.getHeight());
            int rung2 = VideoRung.classHeight(item2.getWidth(), item2.getHeight());
            if (rung2 != rung1) {
                return rung2 - rung1;
            }
            if (item2.getFrameRate() != item1.getFrameRate()) {
                return Float.compare(item2.getFrameRate(), item1.getFrameRate());
            }
            MediaTrack track1 = item1.getTrack();
            MediaTrack track2 = item2.getTrack();
            int codec = Integer.compare(codecWeight(track2), codecWeight(track1));
            if (codec != 0) {
                return codec;
            }
            int bitrate1 = track1 != null && track1.format != null ? track1.format.bitrate : -1;
            int bitrate2 = track2 != null && track2.format != null ? track2.format.bitrate : -1;
            return bitrate2 - bitrate1;
        });
    }

    private static int codecWeight(MediaTrack track) {
        return track != null && track.format != null ? VideoCodec.weight(track.format.codecs) : 0;
    }

    // ---------------------------------------------------------------------------------
    // FormatItem -> selector parameters
    // ---------------------------------------------------------------------------------

    private void applyTarget(FormatItem item) {
        switch (item.getType()) {
            case FormatItem.TYPE_VIDEO:
                applyVideoTarget(item);
                break;
            case FormatItem.TYPE_AUDIO:
                applyAudioTarget(item);
                break;
            case FormatItem.TYPE_SUBTITLE:
                applySubtitleTarget(item);
                break;
        }
    }

    /**
     * "Auto" = a ceiling preset, not a concrete stream. Same rule as the legacy selector
     * (which detected presets by a missing format id).
     */
    private static boolean isAutoTarget(FormatItem item) {
        if (item.isPreset()) {
            return true;
        }
        MediaTrack track = item.getTrack();
        return track == null || track.format == null || track.format.id == null;
    }

    private void applyVideoTarget(FormatItem item) {
        DefaultTrackSelector.Parameters.Builder builder = mTrackSelector.buildUponParameters();

        if (isAutoTarget(item)) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO);
            // A square ceiling: the preset's class in either orientation (see VideoRung).
            int ceiling = VideoRung.ceilingSide(VideoRung.classHeight(item.getWidth(), item.getHeight()));
            builder.setMaxVideoSize(ceiling, ceiling);
            builder.setMaxVideoFrameRate(item.getFrameRate() > 0 ? Math.round(item.getFrameRate()) + 1 : Integer.MAX_VALUE);
            // Soft preference; media3 falls back to whatever the stream actually has.
            MediaTrack track = item.getTrack();
            String codec = track != null && track.format != null ? track.format.codecs : null;
            // MEETUBE(issue #501): the Preferred codec setting over the preset's own.
            String preferred = VideoCodec.mime(VideoCodec.sCodec);
            builder.setPreferredVideoMimeTypes(preferred != null ? new String[]{preferred} : mimeTypesForCodec(codec));
            // Fixed on the best track under the ceiling, no adapting (and so no viewport cap either).
            builder.setForceHighestSupportedBitrate(sForceQuality);
            TrackSelectionOverride hdr = hdrOverride(ceiling);
            if (hdr != null) {
                builder.setOverrideForType(hdr);
            }
        } else {
            TrackLocation location = findTrack(TrackSelectorManager.RENDERER_INDEX_VIDEO, item);
            if (location != null) {
                // Lift the Auto ceiling out of the way: the override itself pins the track.
                builder.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE);
                builder.setMaxVideoFrameRate(Integer.MAX_VALUE);
                builder.setPreferredVideoMimeTypes();
                builder.setForceHighestSupportedBitrate(false);
                builder.setOverrideForType(
                        new TrackSelectionOverride(location.group.getMediaTrackGroup(), location.trackIndex));
            } else if (!mTracks.getGroups().isEmpty()) {
                Log.d(TAG, "applyVideoTarget: no track matches %s, leaving Auto in place", item);
            } // else: tracks not known yet - re-resolved in onTracksChanged
        }

        mTrackSelector.setParameters(builder);
    }

    private void applyAudioTarget(FormatItem item) {
        DefaultTrackSelector.Parameters.Builder builder = mTrackSelector.buildUponParameters();

        if (isAutoTarget(item)) {
            builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO);
            mTrackSelector.setParameters(builder);
            if (mPreferOriginalAudio) {
                applyOriginalAudioDefault();
            }
            return;
        }

        TrackLocation location = findTrack(TrackSelectorManager.RENDERER_INDEX_AUDIO, item);
        if (location != null) {
            builder.setOverrideForType(
                    new TrackSelectionOverride(location.group.getMediaTrackGroup(), location.trackIndex));
            mTrackSelector.setParameters(builder);
        } else {
            mTrackSelector.setParameters(builder);
            // The persisted variant doesn't exist on this video at all: fall back to the
            // untranslated track rather than whatever adaptation set the manifest lists first.
            if (mPreferOriginalAudio) {
                applyOriginalAudioDefault();
            }
        }
    }

    private void applySubtitleTarget(FormatItem item) {
        DefaultTrackSelector.Parameters.Builder builder = mTrackSelector.buildUponParameters();

        if (item.isDefault() || item.getLanguage() == null) {
            // The "None" entry.
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT);
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false);
            String wanted = item == sManualCaption ? "" : sCaptionLanguage;
            TrackLocation location = wanted.isEmpty()
                    ? findTrack(TrackSelectorManager.RENDERER_INDEX_SUBTITLE, item) : captionTrackIn(wanted);
            if (location == null && item == sTappedCaption) {
                location = findTrack(TrackSelectorManager.RENDERER_INDEX_SUBTITLE, item);
            }
            if (location != null) {
                builder.setOverrideForType(
                        new TrackSelectionOverride(location.group.getMediaTrackGroup(), location.trackIndex));
            } else if (!wanted.isEmpty()) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true); // never another language
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT);
            } else {
                builder.setPreferredTextLanguage(item.getLanguage());
            }
        }

        mTrackSelector.setParameters(builder);
    }

    /**
     * MEETUBE(#596): the caption track in {@code code}: the video's own, then auto-generated, then a
     * translation. A track is that language by its code (the SABR route sets it) or by its name,
     * which starts with the language's name in YouTube's hl ("English (auto-generated)*", "English*").
     */
    @Nullable
    private TrackLocation captionTrackIn(String code) {
        String want = languageAndRegion(code)[0];
        String hl = com.liskovsoft.googlecommon.common.locale.LocaleManager.instance().getLanguage();
        String name = java.util.Locale.forLanguageTag(code)
                .getDisplayLanguage(java.util.Locale.forLanguageTag(hl != null ? hl : "en"))
                .toLowerCase(java.util.Locale.ROOT);
        TrackLocation best = null;
        int bestRank = Integer.MAX_VALUE;
        for (Tracks.Group group : mTracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                androidx.media3.common.Format format = group.getTrackFormat(i);
                String label = Media3FormatConverter.pickLanguage(format);
                String text = label != null ? label.toLowerCase(java.util.Locale.ROOT) : "";
                boolean byCode = format.language != null && languageAndRegion(format.language)[0].equals(want);
                if (!byCode && (name.isEmpty() || !text.startsWith(name))) continue;
                int rank = captionRank(format.id, format.language, text);
                if (rank < bestRank) {
                    best = new TrackLocation(group, i);
                    bestRank = rank;
                }
            }
        }
        return best;
    }

    /**
     * 0 the video's own track, 1 auto-generated, 2 a translation. A translation keeps its source's
     * vssId (".en", "a.en"), so a track whose id names another language is one; with no vssId (the
     * MPD route numbers them) a marked name ("*") is auto-generated or translated: 1.
     */
    static int captionRank(@Nullable String id, @Nullable String language, String label) {
        if (id != null && id.contains(".") && language != null) {
            String own = id.substring(id.indexOf('.') + 1);
            int dot = own.indexOf('.');
            if (dot >= 0) own = own.substring(0, dot);
            if (!languageAndRegion(own)[0].equals(languageAndRegion(language)[0])) return 2;
            return id.startsWith("a.") ? 1 : 0;
        }
        return label.endsWith("*") ? 1 : 0;
    }

    /**
     * No pick at all: default the audio to a preferred language's variant (issue #256), else to
     * YouTube's untranslated ("original") one.
     */
    private void applyOriginalAudioDefault() {
        TrackLocation best = null;
        int bestBitrate = -1;
        boolean multipleLanguages = false;
        boolean seenAny = false;
        String firstLanguage = null;

        for (Tracks.Group group : mTracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) {
                    continue;
                }
                String language = Media3FormatConverter.pickLanguage(group.getTrackFormat(i));
                if (!seenAny) {
                    // A plain null-check can't track the first language: the original often has
                    // no xtags (language == null), and it must still count as a distinct variant.
                    seenAny = true;
                    firstLanguage = language;
                } else if (!TextUtils.equals(firstLanguage, language)) {
                    multipleLanguages = true;
                }
                if (isOriginalAudio(group.getTrackFormat(i))) {
                    int bitrate = group.getTrackFormat(i).bitrate;
                    if (bitrate > bestBitrate) {
                        bestBitrate = bitrate;
                        best = new TrackLocation(group, i);
                    }
                }
            }
        }

        // Single-language videos: media3's own default is already right; don't pin anything.
        if (multipleLanguages) {
            TrackLocation preferred = preferredLanguageTrack();
            if (preferred != null) {
                best = preferred;
            }
        }
        if (best != null && multipleLanguages) {
            mTrackSelector.setParameters(mTrackSelector.buildUponParameters()
                    .setOverrideForType(
                            new TrackSelectionOverride(best.group.getMediaTrackGroup(), best.trackIndex)));
        }
    }

    /**
     * MEETUBE(issue #256): the track in the most wanted preferred language the video has: same
     * region first ("pt-BR" plays "pt-br" over "pt-pt"; a track or preference without a region
     * matches any), then the language in another region, then the next language. Within one,
     * the original beats a human dub beats an AI dub, then the highest bitrate. Audio description
     * and "secondary" tracks never count. Null: none of the languages, play the original.
     */
    @Nullable
    private TrackLocation preferredLanguageTrack() {
        if (mPreferredLanguages.isEmpty()) {
            return null;
        }
        TrackLocation best = null;
        int bestRank = Integer.MAX_VALUE;
        int bestKind = Integer.MAX_VALUE;
        int bestBitrate = Integer.MIN_VALUE;
        for (Tracks.Group group : mTracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) {
                    continue;
                }
                androidx.media3.common.Format format = group.getTrackFormat(i);
                String label = Media3FormatConverter.pickLanguage(format);
                int kind = audioKind(label, format);
                if (label == null || kind < 0 || (kind == KIND_AUTO_DUB && !mAutoDubs)) {
                    continue;
                }
                int rank = languageRank(mPreferredLanguages, label);
                if (rank < 0) {
                    continue;
                }
                if (rank < bestRank || (rank == bestRank && (kind < bestKind
                        || (kind == bestKind && format.bitrate > bestBitrate)))) {
                    best = new TrackLocation(group, i);
                    bestRank = rank;
                    bestKind = kind;
                    bestBitrate = format.bitrate;
                }
            }
        }
        return best;
    }

    private static final int KIND_ORIGINAL = 0;
    private static final int KIND_DUB = 1;
    private static final int KIND_AUTO_DUB = 2;

    /** "en (original)" -> original, "es (dubbed)" -> dub, "fr (dubbed-auto)" -> AI dub; -1: never auto-picked. */
    static int audioKind(@Nullable String label, androidx.media3.common.Format format) {
        if (isOriginalAudio(format)) {
            return KIND_ORIGINAL;
        }
        int open = label != null ? label.indexOf('(') : -1;
        int close = label != null ? label.lastIndexOf(')') : -1;
        String kind = open >= 0 && close > open ? label.substring(open + 1, close).trim() : "";
        switch (kind) {
            case "":
            case "dubbed":
                return KIND_DUB;
            case "dubbed-auto":
                return KIND_AUTO_DUB;
            default: // descriptive, secondary
                return -1;
        }
    }

    /**
     * Where {@code label} ("pt‐br (dubbed)") sits in {@code preferred} ("pt-BR", "en"): 2 * the
     * index, + 1 when only the language matches, not the region; -1 when no language matches.
     */
    static int languageRank(List<String> preferred, String label) {
        String[] track = languageAndRegion(label);
        if (track[0].isEmpty()) {
            return -1;
        }
        for (int i = 0; i < preferred.size(); i++) {
            String[] wanted = languageAndRegion(preferred.get(i));
            if (wanted[0].equals(track[0])) {
                boolean sameRegion = wanted[1].isEmpty() || track[1].isEmpty() || wanted[1].equals(track[1]);
                return 2 * i + (sameRegion ? 0 : 1);
            }
        }
        return -1;
    }

    /** "pt‐br (dubbed)" or "pt-BR" -> {"pt", "br"}; "en (original)" -> {"en", ""}. Any hyphen. */
    static String[] languageAndRegion(String tag) {
        String head = tag.trim();
        int space = head.indexOf(' ');
        if (space >= 0) {
            head = head.substring(0, space);
        }
        String[] parts = head.toLowerCase(java.util.Locale.ROOT).split("[^a-z0-9]+");
        String language = parts.length > 0 ? parts[0] : "";
        // Java's old codes for Hebrew, Indonesian and Yiddish; YouTube tags the new ones.
        language = language.equals("iw") ? "he" : language.equals("in") ? "id" : language.equals("ji") ? "yi" : language;
        return new String[]{language, parts.length > 1 ? parts[1] : ""};
    }

    /**
     * MEETUBE(issue #35): HDR streams are in the manifest only with the HDR setting on, so Auto plays
     * them when this device can: the HDR set with the tallest playable rung within the preset's
     * size ceiling (VP9 on a tie), adapting inside it. The preset's frame rate and codec are left
     * out - YouTube's HDR is 60 fps VP9.2 or AV1, so a "30fps avc" preset would always rule it out -
     * and media3 can't prefer HDR itself: it knows a track is HDR only from colour info, which
     * DASH doesn't carry. Null: no playable HDR, plain Auto.
     */
    @Nullable
    private TrackSelectionOverride hdrOverride(int ceiling) {
        TrackSelectionOverride best = null;
        int bestHeight = 0;
        boolean bestVp9 = false;
        for (Tracks.Group group : mTracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_VIDEO) {
                continue;
            }
            List<Integer> tracks = new ArrayList<>();
            int height = 0;
            boolean vp9 = false;
            for (int i = 0; i < group.length; i++) {
                androidx.media3.common.Format format = group.getTrackFormat(i);
                if (group.isTrackSupported(i) && TrackSelectorUtil.isHdrFormat(format.id, format.codecs)
                        && Math.max(format.width, format.height) <= ceiling) {
                    tracks.add(i);
                    height = Math.max(height, Math.min(format.width, format.height));
                    vp9 = androidx.media3.common.MimeTypes.VIDEO_VP9.equals(format.sampleMimeType);
                }
            }
            if (!tracks.isEmpty() && (height > bestHeight || (height == bestHeight && vp9 && !bestVp9))) {
                best = new TrackSelectionOverride(group.getMediaTrackGroup(), tracks);
                bestHeight = height;
                bestVp9 = vp9;
            }
        }
        return best;
    }

    /** Preset codec ("vp9"/"avc"...) -> soft media3 mime preference; unknown -> no preference. */
    private static String[] mimeTypesForCodec(@Nullable String codec) {
        if (codec == null) {
            return new String[0];
        }
        String lower = codec.toLowerCase();
        if (lower.contains("vp9") || lower.contains("vp09")) {
            return new String[]{androidx.media3.common.MimeTypes.VIDEO_VP9};
        }
        if (lower.contains("avc")) {
            return new String[]{androidx.media3.common.MimeTypes.VIDEO_H264};
        }
        if (lower.contains("av01")) {
            return new String[]{androidx.media3.common.MimeTypes.VIDEO_AV1};
        }
        return new String[0];
    }

    // ---------------------------------------------------------------------------------
    // Matching
    // ---------------------------------------------------------------------------------

    private static class TrackLocation {
        final Tracks.Group group;
        final int trackIndex;

        TrackLocation(Tracks.Group group, int trackIndex) {
            this.group = group;
            this.trackIndex = trackIndex;
        }
    }

    /**
     * Locates the media3 track a {@link FormatItem} means. Exact format-id (itag) match first -
     * ids are stable across sessions - then the legacy fallback chain (same rung + codec family
     * for video, same language for subtitles). Audio itags are NOT unique on multi-language
     * videos (every dub carries its own "251"; a persisted "en-us (original)" 251 once pinned a
     * pt-br auto-dub on a Spanish video), so audio ranks by language first:
     * {@link #findAudioTrack}.
     */
    @Nullable
    private TrackLocation findTrack(int rendererIndex, FormatItem item) {
        if (rendererIndex == TrackSelectorManager.RENDERER_INDEX_AUDIO) {
            return findAudioTrack(item);
        }
        String targetId = item.getFormatId();
        TrackLocation fallback = null;
        TrackLocation partialIdMatch = null;
        boolean video = rendererIndex == TrackSelectorManager.RENDERER_INDEX_VIDEO;
        int targetClass = video ? VideoRung.classHeight(item.getWidth(), item.getHeight()) : 0;
        TrackLocation nearest = null;
        androidx.media3.common.Format nearestFormat = null;

        for (Tracks.Group group : mTracks.getGroups()) {
            if (Media3FormatConverter.rendererIndexForTrackType(group.getType()) != rendererIndex) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                // MEETUBE(issue #85): a track beyond the decoder only for the sheet's pick of it,
                // and only by its exact id - never as a fallback or nearest rung.
                boolean beyond = !group.isTrackSupported(i);
                if (beyond && !(video && item == sBeyondDecoderPick
                        && group.getTrackSupport(i) == C.FORMAT_EXCEEDS_CAPABILITIES)) {
                    continue;
                }
                androidx.media3.common.Format format = group.getTrackFormat(i);

                boolean loose = matchesLoosely(rendererIndex, item, format);
                // An id is a video's itag only on DASH: dash-mpd+hls gives every HLS variant the
                // same "1:", so the id alone matched the group's first variant (240p for a 1080p pick).
                // MEETUBE(#596): nor is a caption id a language. The MPD route numbers its tracks and
                // a translation keeps its source's vssId, so the id alone put the next video's
                // captions in another language.
                boolean subtitle = rendererIndex == TrackSelectorManager.RENDERER_INDEX_SUBTITLE;
                if (targetId != null && targetId.equals(format.id) && (!video && !subtitle || loose)) {
                    return new TrackLocation(group, i);
                }
                // An HLS variant can arrive without its size, frame rate or codec, which no loose
                // match accepts. Its id still counts unless a known attribute disagrees, and a fully
                // described variant with that id wins over one still missing metadata.
                if (video && targetId != null && targetId.equals(format.id)
                        && compatibleVideoId(item.getTrack() != null ? item.getTrack().format : null, format)) {
                    if (format.height > 0 && format.width > 0 && format.frameRate > 0
                            && !TextUtils.isEmpty(format.codecs)) {
                        return new TrackLocation(group, i);
                    }
                    if (partialIdMatch == null) {
                        partialIdMatch = new TrackLocation(group, i);
                    }
                }
                if (beyond) {
                    continue;
                }

                if (fallback == null && loose) {
                    fallback = new TrackLocation(group, i);
                }

                if (targetClass > 0 && VideoRung.classHeight(format.width, format.height) <= targetClass
                        && (nearestFormat == null || isNearer(item, format, nearestFormat))) {
                    nearest = new TrackLocation(group, i);
                    nearestFormat = format;
                }
            }
        }

        // MEETUBE(issue #58): a pick carried to a video without that stream (another codec or
        // frame rate, or no such rung) plays the nearest rung at or below it. Leaving Auto in
        // place opened at 240p while the Quality row kept reading the pick.
        if (partialIdMatch != null) {
            return partialIdMatch;
        }
        return fallback != null ? fallback : nearest;
    }

    /** An id names this track unless the two disagree on a known rung, frame rate band or codec family. */
    private static boolean compatibleVideoId(@Nullable TrackFormat target, androidx.media3.common.Format format) {
        if (target == null) {
            return false;
        }
        if (target.height > 0 && format.height > 0) {
            boolean sameRung = target.width > 0 && format.width > 0
                    ? VideoRung.classHeight(target.width, target.height) == VideoRung.classHeight(format.width, format.height)
                    : target.height == format.height;
            if (!sameRung) {
                return false;
            }
        }
        // The picker groups 25 and 30 fps together. Read the raw rate: the item shows an unknown
        // rate as 30 fps.
        return (target.frameRate <= 0 || format.frameRate <= 0 || (target.frameRate > 40) == (format.frameRate > 40))
                && (TextUtils.isEmpty(target.codecs) || TextUtils.isEmpty(format.codecs)
                        || codecFamilyEquals(target.codecs, format.codecs));
    }

    /** Whether {@code candidate} is closer to the picked rung than {@code best}: class, frame rate, codec, bitrate. */
    private static boolean isNearer(FormatItem item, androidx.media3.common.Format candidate,
            androidx.media3.common.Format best) {
        int classDiff = VideoRung.classHeight(candidate.width, candidate.height)
                - VideoRung.classHeight(best.width, best.height);
        if (classDiff != 0) {
            return classDiff > 0;
        }
        float fpsDiff = Math.abs(best.frameRate - item.getFrameRate()) - Math.abs(candidate.frameRate - item.getFrameRate());
        if (fpsDiff != 0) {
            return fpsDiff > 0;
        }
        int codecDiff = Integer.compare(VideoCodec.weight(candidate.codecs), VideoCodec.weight(best.codecs));
        if (codecDiff != 0) {
            return codecDiff > 0;
        }
        return candidate.bitrate > best.bitrate;
    }

    /**
     * NEWTUBE(audio-track): the track a stored audio pick means on the current video - the
     * language variant first, the itag last, because every variant repeats the same itags.
     * <ol>
     *   <li>the same variant and itag (exact);</li>
     *   <li>the same variant (identical label) in the same codec family, then in any codec (a
     *       Spanish Opus 251 pick plays Spanish AAC where the video has no Spanish Opus - not
     *       English 251);</li>
     *   <li>the same language (primary subtag: "en" = "en-US", never "en" = "ben") with
     *       another variant tag, same codec family first;</li>
     *   <li>otherwise the original: its track with the same itag, then the same codec family,
     *       then its best one (a stored untagged 251 plays an AAC-only original - not a dub's
     *       251);</li>
     *   <li>only on a video with no original marked, the same itag in any variant.</li>
     * </ol>
     * An item without a language (a single-language video's track, the sheet's "Default" row)
     * is its own variant: it matches untagged tracks only.
     */
    @Nullable
    private TrackLocation findAudioTrack(FormatItem item) {
        String targetId = item.getFormatId();
        String language = item.getLanguage();
        String codec = codecOf(item);

        TrackLocation exactSameCodec = null;
        TrackLocation exactBest = null;
        int exactBitrate = Integer.MIN_VALUE;
        TrackLocation sameLanguageSameCodec = null;
        TrackLocation sameLanguage = null;
        int sameLanguageBitrate = Integer.MIN_VALUE;
        TrackLocation originalSameId = null;
        TrackLocation originalSameCodec = null;
        TrackLocation originalBest = null;
        int originalBestBitrate = Integer.MIN_VALUE;
        TrackLocation sameId = null;

        for (Tracks.Group group : mTracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) {
                    continue;
                }
                androidx.media3.common.Format format = group.getTrackFormat(i);
                boolean idEquals = targetId != null && targetId.equals(format.id);
                String trackLanguage = Media3FormatConverter.pickLanguage(format);

                if (sameVariant(language, trackLanguage)) {
                    if (idEquals) {
                        return new TrackLocation(group, i);
                    }
                    if (exactSameCodec == null && codecFamilyEquals(codec, format.codecs)) {
                        exactSameCodec = new TrackLocation(group, i);
                    }
                    if (format.bitrate > exactBitrate) {
                        exactBitrate = format.bitrate;
                        exactBest = new TrackLocation(group, i);
                    }
                    continue;
                }

                if (audioLanguageEquals(language, trackLanguage)) {
                    if (sameLanguageSameCodec == null && codecFamilyEquals(codec, format.codecs)) {
                        sameLanguageSameCodec = new TrackLocation(group, i);
                    }
                    if (format.bitrate > sameLanguageBitrate) {
                        sameLanguageBitrate = format.bitrate;
                        sameLanguage = new TrackLocation(group, i);
                    }
                    continue;
                }

                if (isOriginalAudio(format)) {
                    if (idEquals && originalSameId == null) {
                        originalSameId = new TrackLocation(group, i);
                    }
                    if (originalSameCodec == null && codecFamilyEquals(codec, format.codecs)) {
                        originalSameCodec = new TrackLocation(group, i);
                    }
                    if (format.bitrate > originalBestBitrate) {
                        originalBestBitrate = format.bitrate;
                        originalBest = new TrackLocation(group, i);
                    }
                }
                if (idEquals && sameId == null) {
                    sameId = new TrackLocation(group, i);
                }
            }
        }

        TrackLocation[] ranked = {exactSameCodec, exactBest, sameLanguageSameCodec, sameLanguage,
                originalSameId, originalSameCodec, originalBest, sameId};
        for (TrackLocation location : ranked) {
            if (location != null) {
                return location;
            }
        }
        return null;
    }

    /** The untranslated variant: Role=main in our generated MPDs, "(original)" in the label. */
    private static boolean isOriginalAudio(androidx.media3.common.Format format) {
        return (format.roleFlags & C.ROLE_FLAG_MAIN) != 0
                || containsIgnoreCase(Media3FormatConverter.pickLanguage(format), ORIGINAL_AUDIO_MARK);
    }

    private static boolean matchesLoosely(int rendererIndex, FormatItem item, androidx.media3.common.Format format) {
        switch (rendererIndex) {
            case TrackSelectorManager.RENDERER_INDEX_VIDEO:
                // Same class, not same height: a 1080p pick carried from a landscape video to a
                // vertical one means 1080x1920, not the 608x1080 (480p) that shares its height.
                // A pick stored without its width can only be matched by height, as before.
                return (item.getWidth() > 0
                                ? VideoRung.classHeight(item.getWidth(), item.getHeight())
                                        == VideoRung.classHeight(format.width, format.height)
                                : item.getHeight() == format.height)
                        && Math.abs(item.getFrameRate() - format.frameRate) <= 2
                        && codecFamilyEquals(codecOf(item), format.codecs);
            case TrackSelectorManager.RENDERER_INDEX_AUDIO:
                return audioLanguageEquals(item.getLanguage(), Media3FormatConverter.pickLanguage(format))
                        && codecFamilyEquals(codecOf(item), format.codecs);
            case TrackSelectorManager.RENDERER_INDEX_SUBTITLE:
                return languageEquals(item.getLanguage(), Media3FormatConverter.pickLanguage(format));
            default:
                return false;
        }
    }

    @Nullable
    private static String codecOf(FormatItem item) {
        MediaTrack track = item.getTrack();
        return track != null && track.format != null ? track.format.codecs : null;
    }

    private static boolean codecFamilyEquals(@Nullable String codecs1, @Nullable String codecs2) {
        if (codecs1 == null || codecs2 == null) {
            return codecs1 == null && codecs2 == null;
        }
        return Helpers.equals(TrackSelectorUtil.codecNameShort(codecs1), TrackSelectorUtil.codecNameShort(codecs2));
    }

    /** The same audio variant: the identical label ("es (dubbed)"), or both untagged. */
    private static boolean sameVariant(@Nullable String language1, @Nullable String language2) {
        if (language1 == null || language2 == null) {
            return language1 == null && language2 == null;
        }
        return language1.equalsIgnoreCase(language2);
    }

    /**
     * NEWTUBE(issues #52/#53): audio languages are equal when their primary language subtags are
     * ("en" = "en-US" = "en (original)", "es" = "es-419"; never "en" = "ben").
     * The old substring test matched "en" inside "ben (dubbed)" or "de" inside "(dubbed)".
     */
    static boolean audioLanguageEquals(@Nullable String language1, @Nullable String language2) {
        if (language1 == null || language2 == null) {
            return language1 == null && language2 == null;
        }
        String primary1 = primaryLanguage(language1);
        return !primary1.isEmpty() && primary1.equals(primaryLanguage(language2));
    }

    /** "en-US (original)" -> "en": the leading letters, lower-cased. */
    static String primaryLanguage(String language) {
        int end = 0;
        String trimmed = language.trim();
        while (end < trimmed.length() && Character.isLetter(trimmed.charAt(end))) {
            end++;
        }
        return trimmed.substring(0, end).toLowerCase(java.util.Locale.ROOT);
    }

    /** Subtitles keep the legacy loose comparison (stored names vs codes; not part of #52). */
    private static boolean languageEquals(@Nullable String language1, @Nullable String language2) {
        if (language1 == null || language2 == null) {
            return language1 == null && language2 == null;
        }
        return language1.equalsIgnoreCase(language2)
                || containsIgnoreCase(language1, language2)
                || containsIgnoreCase(language2, language1);
    }

    private static boolean containsIgnoreCase(@Nullable String haystack, @Nullable String needle) {
        if (haystack == null || needle == null) {
            return false;
        }
        return haystack.toLowerCase().contains(needle.toLowerCase());
    }

    // ---------------------------------------------------------------------------------
    // media3 track -> FormatItem
    // ---------------------------------------------------------------------------------

    private static FormatItem toFormatItem(int rendererIndex, Tracks.Group group, int trackIndex, boolean selected) {
        MediaTrack mediaTrack = Media3FormatConverter.toMediaTrack(rendererIndex, group.getTrackFormat(trackIndex));
        if (mediaTrack != null) {
            mediaTrack.isSelected = selected;
        }
        return ExoFormatItem.from(mediaTrack);
    }
}
