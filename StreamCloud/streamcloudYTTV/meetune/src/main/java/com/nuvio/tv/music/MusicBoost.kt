package com.nuvio.tv.music

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/** The usual renderers, with the volume boost in the audio chain. */
@OptIn(UnstableApi::class)
class MusicRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioProcessors(arrayOf<AudioProcessor>(MusicBoost()))
        .build()
}

/**
 * Makes every sample louder by [MusicSettings.volumeBoost], and dips the level at loud peaks so
 * nothing clips. Matches the YouTube player's bass boost effect. 16-bit only; anything else passes by.
 */
@OptIn(UnstableApi::class)
private class MusicBoost : BaseAudioProcessor() {
    private var now = 1f
    private var glide = 0f
    private var release = 0f
    private var limit = 1f
    private var hold = 0
    private var holdFrames = 0
    private var frame = FloatArray(2)

    private fun goal() = MusicSettings.volumeBoost.value / 100f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        val rate = inputAudioFormat.sampleRate
        glide = 1f - exp(-1f / (0.05f * rate))
        release = 1f - exp(-1f / (0.15f * rate))
        holdFrames = (0.03f * rate).roundToInt()
        hold = 0
        limit = 1f
        now = goal()
        frame = FloatArray(max(1, inputAudioFormat.channelCount))
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val goal = goal()
        if (goal == 1f && abs(now - 1f) < 1e-3f) {
            now = 1f
            output.put(inputBuffer)
            output.flip()
            return
        }
        while (inputBuffer.remaining() >= 2 * frame.size) {
            now += (goal - now) * glide
            var peak = 0f
            for (c in frame.indices) {
                frame[c] = inputBuffer.getShort() / 32768f * now
                peak = max(peak, abs(frame[c]))
            }
            peak *= limit
            if (peak > 0.95f) {
                limit *= 0.95f / peak
                hold = holdFrames
            } else if (hold > 0) {
                hold--
            } else {
                limit += (1f - limit) * release
            }
            for (sample in frame) {
                output.putShort(((sample * limit).coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
            }
        }
        output.flip()
    }
}
