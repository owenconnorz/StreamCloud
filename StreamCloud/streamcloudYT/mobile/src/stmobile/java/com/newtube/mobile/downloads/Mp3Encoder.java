package com.newtube.mobile.downloads;

import android.media.MediaCodec;
import android.media.MediaFormat;

import androidx.annotation.Nullable;

import de.sciss.jump3r.mp3.BitStream;
import de.sciss.jump3r.mp3.GainAnalysis;
import de.sciss.jump3r.mp3.ID3Tag;
import de.sciss.jump3r.mp3.Lame;
import de.sciss.jump3r.mp3.LameGlobalFlags;
import de.sciss.jump3r.mp3.Presets;
import de.sciss.jump3r.mp3.Quantize;
import de.sciss.jump3r.mp3.QuantizePVT;
import de.sciss.jump3r.mp3.Reservoir;
import de.sciss.jump3r.mp3.Takehiro;
import de.sciss.jump3r.mp3.VBRTag;
import de.sciss.jump3r.mp3.Version;
import de.sciss.jump3r.mpg.Common;
import de.sciss.jump3r.mpg.Interface;
import de.sciss.jump3r.mpg.MPGLib;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;

/**
 * MEETUBE(issue #665): an audio download saved as MP3. Android has no MP3 encoder, so the platform
 * decodes the downloaded AAC and jump3r (LAME ported to Java) encodes it. Its own wrapper needs
 * javax.sound, which Android lacks, so the encoder's modules are wired here the way it wires them.
 */
final class Mp3Encoder {
    private Mp3Encoder() {
    }

    /** @return the file's duration in ms */
    static long encode(File audioPart, long clipStartUs, long clipEndUs, long partStartUs, int kbps,
                       @Nullable String title, @Nullable String artist, @Nullable byte[] jpeg,
                       OutputStream out, MediaMuxHelper.Progress progress) throws IOException {
        MediaMuxHelper.Track track = MediaMuxHelper.Track.open(audioPart, "audio/", 1 << 20);
        MediaCodec codec = null;
        Lame lame = null;
        LameGlobalFlags gfp = null;
        try {
            track.placeAt(partStartUs);
            boolean clip = clipEndUs > clipStartUs;
            long baseUs = clip ? clipStartUs : 0;
            long endUs = clip ? clipEndUs : Long.MAX_VALUE;
            long durationUs = clip ? clipEndUs - clipStartUs : track.durationUs();
            if (clip) {
                track.seekTo(clipStartUs);
            }
            codec = MediaCodec.createDecoderByType(track.format.getString(MediaFormat.KEY_MIME));
            codec.configure(track.format, null, null, 0);
            codec.start();
            out.write(id3(title, artist, jpeg));

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] mp3 = new byte[16 * 1024];
            int[] left = new int[0];
            int[] right = new int[0];
            int channels = 0;
            boolean inputDone = false;
            long lastUs = baseUs;
            long lastReportUs = -1;
            while (true) {
                if (!inputDone) {
                    int in = codec.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        ByteBuffer buffer = codec.getInputBuffer(in);
                        int size = track.extractor.readSampleData(buffer, 0);
                        long timeUs = track.time();
                        if (size < 0 || timeUs >= endUs) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(in, 0, size, timeUs, 0);
                            track.extractor.advance();
                        }
                    }
                }
                int outIndex = codec.dequeueOutputBuffer(info, 10_000);
                if (outIndex < 0) {
                    continue;
                }
                long timeUs = info.presentationTimeUs;
                if (info.size > 0 && timeUs >= baseUs && timeUs < endUs) {
                    if (gfp == null) {
                        MediaFormat format = codec.getOutputFormat();
                        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        lame = new Lame();
                        gfp = init(lame, Math.min(channels, 2), format.getInteger(MediaFormat.KEY_SAMPLE_RATE), kbps);
                    }
                    ByteBuffer pcm = codec.getOutputBuffer(outIndex);
                    pcm.position(info.offset).limit(info.offset + info.size);
                    ShortBuffer samples = pcm.order(ByteOrder.nativeOrder()).asShortBuffer();
                    int frames = samples.remaining() / channels;
                    if (left.length < frames) {
                        left = new int[frames];
                        right = new int[frames];
                    }
                    for (int i = 0; i < frames; i++) { // a surround track keeps its front pair
                        left[i] = samples.get(i * channels) << 16;
                        right[i] = channels > 1 ? samples.get(i * channels + 1) << 16 : left[i];
                    }
                    int need = frames * 5 / 4 + 7200; // LAME's worst case for a buffer
                    if (mp3.length < need) {
                        mp3 = new byte[need];
                    }
                    int bytes = lame.lame_encode_buffer_int(gfp, left, right, frames, mp3, 0, mp3.length);
                    if (bytes < 0) {
                        throw new IOException("mp3 encode failed: " + bytes);
                    }
                    out.write(mp3, 0, bytes);
                    lastUs = timeUs;
                    if (lastReportUs < 0 || timeUs - lastReportUs >= 2_000_000) {
                        lastReportUs = timeUs;
                        if (!progress.onProgress(timeUs - baseUs, durationUs)) {
                            throw new IOException("cancelled");
                        }
                    }
                }
                codec.releaseOutputBuffer(outIndex, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            }
            if (gfp == null) {
                throw new IOException("no audio decoded");
            }
            int bytes = lame.lame_encode_flush(gfp, mp3, 0, mp3.length);
            if (bytes > 0) {
                out.write(mp3, 0, bytes);
            }
            out.flush();
            return (durationUs > 0 ? durationUs : lastUs - baseUs) / 1000;
        } finally {
            if (gfp != null) {
                lame.lame_close(gfp);
            }
            if (codec != null) {
                try {
                    codec.stop();
                } catch (RuntimeException ignored) {
                }
                codec.release();
            }
            track.release();
        }
    }

    /** jump3r's LameEncoder.nInitParams without javax.sound: constant bitrate, no tags of its own. */
    private static LameGlobalFlags init(Lame lame, int channels, int sampleRate, int kbps) throws IOException {
        GainAnalysis ga = new GainAnalysis();
        BitStream bs = new BitStream();
        Presets p = new Presets();
        QuantizePVT qupvt = new QuantizePVT();
        Quantize qu = new Quantize();
        VBRTag vbr = new VBRTag();
        Version ver = new Version();
        ID3Tag id3 = new ID3Tag();
        Reservoir rv = new Reservoir();
        Takehiro tak = new Takehiro();
        MPGLib mpg = new MPGLib();
        Interface intf = new Interface();
        Common common = new Common();
        lame.setModules(ga, bs, p, qupvt, qu, vbr, ver, id3, mpg);
        bs.setModules(ga, mpg, ver, vbr);
        id3.setModules(bs, ver);
        p.setModules(lame);
        qu.setModules(bs, rv, qupvt, tak);
        qupvt.setModules(tak, rv, lame.enc.psy);
        rv.setModules(bs);
        tak.setModules(qupvt);
        vbr.setModules(lame, bs, ver);
        mpg.setModules(intf, common);
        intf.setModules(vbr, common);

        LameGlobalFlags gfp = lame.lame_init();
        gfp.num_channels = channels;
        gfp.in_samplerate = sampleRate;
        gfp.brate = kbps;
        gfp.quality = 5; // LAME's default: good, and the encode stays a few times faster than playback
        gfp.bWriteVbrTag = false; // its Info frame would be left empty: the stream isn't rewound to fill it
        id3.id3tag_init(gfp);
        gfp.write_id3tag_automatic = false; // ours goes in front, in UTF-16; LAME writes Latin-1 only
        if (lame.lame_init_params(gfp) < 0) {
            throw new IOException("mp3 encoder refused " + channels + "ch " + sampleRate + "Hz " + kbps + "kbps");
        }
        return gfp;
    }

    /** An ID3v2.3 tag (the version every player reads) with the title, artist and cover; empty when none. */
    static byte[] id3(@Nullable String title, @Nullable String artist, @Nullable byte[] jpeg) {
        ByteArrayOutputStream frames = new ByteArrayOutputStream();
        text(frames, "TIT2", title);
        text(frames, "TPE1", artist);
        if (jpeg != null) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.write(0); // Latin-1 description
            body.write("image/jpeg".getBytes(StandardCharsets.ISO_8859_1), 0, 10);
            body.write(0);
            body.write(3); // front cover
            body.write(0); // empty description
            body.write(jpeg, 0, jpeg.length);
            frame(frames, "APIC", body.toByteArray());
        }
        if (frames.size() == 0) {
            return new byte[0];
        }
        int size = frames.size();
        ByteArrayOutputStream tag = new ByteArrayOutputStream();
        tag.write(new byte[] {'I', 'D', '3', 3, 0, 0,
                (byte) (size >> 21 & 0x7f), (byte) (size >> 14 & 0x7f), (byte) (size >> 7 & 0x7f), (byte) (size & 0x7f)}, 0, 10);
        tag.write(frames.toByteArray(), 0, size);
        return tag.toByteArray();
    }

    private static void text(ByteArrayOutputStream frames, String id, @Nullable String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        byte[] utf16 = value.getBytes(StandardCharsets.UTF_16); // big-endian with its BOM
        byte[] body = new byte[utf16.length + 1];
        body[0] = 1; // UTF-16
        System.arraycopy(utf16, 0, body, 1, utf16.length);
        frame(frames, id, body);
    }

    private static void frame(ByteArrayOutputStream frames, String id, byte[] body) {
        int n = body.length;
        frames.write(id.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        frames.write(new byte[] {(byte) (n >> 24), (byte) (n >> 16), (byte) (n >> 8), (byte) n, 0, 0}, 0, 6);
        frames.write(body, 0, n);
    }
}
