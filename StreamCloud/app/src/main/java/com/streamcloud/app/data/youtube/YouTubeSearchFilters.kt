package com.streamcloud.app.data.youtube

import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Filters supported by YouTube's regular video search.
 *
 * The `sp` value is YouTube's small protobuf search-filter message. Field mappings follow the
 * public WEB search-filter values used by MeeTube's MediaServiceCore (MIT; see
 * StreamCloud/THIRD_PARTY_NOTICES.md).
 */
data class YouTubeSearchFilters(
    val type: Type = Type.All,
    val duration: Duration = Duration.Any,
    val uploadDate: UploadDate = UploadDate.Any,
    val sortByViews: Boolean = false,
    val live: Boolean = false,
    val hd: Boolean = false,
    val subtitles: Boolean = false,
    val creativeCommons: Boolean = false,
    val threeD: Boolean = false,
    val purchased: Boolean = false,
    val fourK: Boolean = false,
    val threeSixty: Boolean = false,
    val location: Boolean = false,
    val hdr: Boolean = false,
    val vr180: Boolean = false,
) {
    enum class Type { All, Videos, Channels, Playlists, Movies, Shorts }
    enum class Duration { Any, UnderThreeMinutes, ThreeToTwentyMinutes, OverTwentyMinutes }
    enum class UploadDate { Any, Today, ThisWeek, ThisMonth, ThisYear }

    fun toParams(): String? {
        val filters = ByteArrayOutputStream()
        uploadDate.protoValue()?.let { writeField(filters, 1, it) }
        when (type) {
            Type.All -> Unit
            Type.Videos -> writeField(filters, 2, 1)
            Type.Channels -> writeField(filters, 2, 2)
            Type.Playlists -> writeField(filters, 2, 3)
            Type.Movies -> writeField(filters, 2, 4)
            Type.Shorts -> writeField(filters, 2, 9)
        }
        when (duration) {
            Duration.Any -> Unit
            Duration.UnderThreeMinutes -> writeField(filters, 3, 4)
            Duration.ThreeToTwentyMinutes -> writeField(filters, 3, 5)
            Duration.OverTwentyMinutes -> writeField(filters, 3, 2)
        }
        if (hd) writeField(filters, 4, 1)
        if (subtitles) writeField(filters, 5, 1)
        if (creativeCommons) writeField(filters, 6, 1)
        if (threeD) writeField(filters, 7, 1)
        if (live) writeField(filters, 8, 1)
        if (purchased) writeField(filters, 9, 1)
        if (fourK) writeField(filters, 14, 1)
        if (threeSixty) writeField(filters, 15, 1)
        if (location) writeField(filters, 23, 1)
        if (hdr) writeField(filters, 25, 1)
        if (vr180) writeField(filters, 26, 1)

        if (filters.size() == 0 && !sortByViews) return null

        val message = ByteArrayOutputStream()
        if (sortByViews) writeField(message, 1, 3)
        if (filters.size() > 0) {
            writeVarint(message, (2 shl 3) or 2)
            writeVarint(message, filters.size())
            message.write(filters.toByteArray())
        }
        val encoded = encodeBase64(message.toByteArray())
        return URLEncoder.encode(encoded, StandardCharsets.UTF_8.name())
    }

    fun quickFilterLabel(): String? {
        if (
            duration != Duration.Any || sortByViews || hd || subtitles || creativeCommons ||
            threeD || purchased || fourK || threeSixty || location || hdr || vr180
        ) {
            return null
        }
        if (uploadDate == UploadDate.ThisWeek && type == Type.All && !live) return "Recently uploaded"
        if (uploadDate != UploadDate.Any) return null
        return when {
            live && type == Type.All -> "Live"
            type == Type.All && !live -> "All"
            type == Type.Videos && !live -> "Videos"
            type == Type.Channels && !live -> "Channels"
            type == Type.Playlists && !live -> "Playlists"
            type == Type.Movies && !live -> "Movies"
            type == Type.Shorts && !live -> "Shorts"
            else -> null
        }
    }

    companion object {
        fun quickFilter(label: String): YouTubeSearchFilters = when (label) {
            "Videos" -> YouTubeSearchFilters(type = Type.Videos)
            "Channels" -> YouTubeSearchFilters(type = Type.Channels)
            "Playlists" -> YouTubeSearchFilters(type = Type.Playlists)
            "Movies" -> YouTubeSearchFilters(type = Type.Movies)
            "Shorts" -> YouTubeSearchFilters(type = Type.Shorts)
            "Live" -> YouTubeSearchFilters(live = true)
            "Recently uploaded" -> YouTubeSearchFilters(uploadDate = UploadDate.ThisWeek)
            else -> YouTubeSearchFilters()
        }

        private fun UploadDate.protoValue(): Int? =
            when (this) {
                UploadDate.Any -> null
                UploadDate.Today -> 2
                UploadDate.ThisWeek -> 3
                UploadDate.ThisMonth -> 4
                UploadDate.ThisYear -> 5
            }

        private fun writeField(output: ByteArrayOutputStream, number: Int, value: Int) {
            writeVarint(output, number shl 3)
            writeVarint(output, value)
        }

        private fun writeVarint(output: ByteArrayOutputStream, value: Int) {
            var remaining = value
            while ((remaining and -128) != 0) {
                output.write((remaining and 0x7F) or 0x80)
                remaining = remaining ushr 7
            }
            output.write(remaining)
        }

        private fun encodeBase64(bytes: ByteArray): String {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            return buildString(((bytes.size + 2) / 3) * 4) {
                var index = 0
                while (index < bytes.size) {
                    val first = bytes[index].toInt() and 0xFF
                    val hasSecond = index + 1 < bytes.size
                    val hasThird = index + 2 < bytes.size
                    val second = if (hasSecond) bytes[index + 1].toInt() and 0xFF else 0
                    val third = if (hasThird) bytes[index + 2].toInt() and 0xFF else 0
                    append(alphabet[first ushr 2])
                    append(alphabet[((first and 0x03) shl 4) or (second ushr 4)])
                    append(if (hasSecond) alphabet[((second and 0x0F) shl 2) or (third ushr 6)] else '=')
                    append(if (hasThird) alphabet[third and 0x3F] else '=')
                    index += 3
                }
            }
        }
    }
}
