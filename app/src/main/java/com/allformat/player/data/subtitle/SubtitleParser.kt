package com.allformat.player.data.subtitle

import com.allformat.player.domain.model.TimedCue
import java.io.InputStream

/**
 * Parses external subtitle files.
 *  - SubRip (.srt) : "00:00:01,000 --> 00:00:04,000"
 *  - WebVTT (.vtt) : "00:00:01.000 --> 00:00:04.000"
 * ASS/SSA is NOT parsed here (see README - requires a libass-based renderer).
 */
object SubtitleParser {

    fun parse(input: InputStream): List<TimedCue> {
        val bytes = input.readBytes()
        val text = decode(bytes)
        return parseText(text)
    }

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return try {
            String(bytes, Charsets.UTF_8).also {
                if (it.contains('\uFFFD')) throw IllegalArgumentException()
            }
        } catch (_: Throwable) {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    fun parseText(text: String): List<TimedCue> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = normalized.split(Regex("\n\\s*\n"))
        val cues = ArrayList<TimedCue>(blocks.size)
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            // Skip WEBVTT header block
            if (lines.first().startsWith("WEBVTT")) continue

            val timeLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIndex == -1) continue

            val times = lines[timeLineIndex].split("-->")
            if (times.size != 2) continue
            val start = parseTimestamp(times[0].trim().substringBefore(' '))
            val end = parseTimestamp(times[1].trim().substringBefore(' ').substringBefore("NOTE"))
            if (start == null || end == null || end <= start) continue

            val content = lines.drop(timeLineIndex + 1)
                .joinToString("\n")
                .replace(Regex("<[^>]+>"), "") // strip basic inline tags
                .trim()
            if (content.isEmpty()) continue
            cues.add(TimedCue(start, end, content))
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseTimestamp(ts: String): Long? {
        // hh:mm:ss,mmm | hh:mm:ss.mmm | mm:ss,mmm
        val parts = ts.split(':')
        if (parts.size < 2) return null
        return try {
            val triple = when (parts.size) {
                3 -> Triple(parts[0].toLong(), parts[1].toLong(), parts[2])
                else -> Triple(0L, parts[0].toLong(), parts[1])
            }
            val (h, m, s) = triple
            val secPart = s.replace(',', '.')
            val sec = secPart.substringBefore('.').toLong()
            val millis = secPart.substringAfter('.', "0").take(3).padEnd(3, '0').toLong()
            ((h * 3600) + (m * 60) + sec) * 1000 + millis
        } catch (_: Throwable) {
            null
        }
    }
}
