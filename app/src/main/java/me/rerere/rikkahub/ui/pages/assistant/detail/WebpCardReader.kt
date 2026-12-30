package me.rerere.rikkahub.ui.pages.assistant.detail

import me.rerere.rikkahub.utils.ImageUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Read only RIFF metadata; never decompress pixels or follow arbitrary TIFF directory chains. */
internal object WebpCardReader {
    private const val MAX_METADATA = 8 * 1024 * 1024
    private const val USER_COMMENT = 0x9286
    private const val IMAGE_DESCRIPTION = 0x010e
    private const val EXIF_POINTER = 0x8769

    fun matches(bytes: ByteArray): Boolean = bytes.size >= 12 &&
        String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"

    fun extract(bytes: ByteArray): String? {
        if (!matches(bytes)) return null
        val riff = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (riff.getInt(4) != bytes.size - 8) return null
        var offset = 12
        var chunks = 0
        var exif: ByteBuffer? = null
        while (offset < bytes.size) {
            if (++chunks > 4096 || bytes.size - offset < 8) return null
            val size = riff.getInt(offset + 4)
            val start = offset + 8
            if (size !in 0..(bytes.size - start)) return null
            if (riff.getInt(offset) == 0x46495845) { // EXIF, little-endian
                if (size > MAX_METADATA || exif != null) return null
                val prefix = if (size >= 6 && String(bytes, start, 6, Charsets.US_ASCII) == "Exif\u0000\u0000") 6 else 0
                exif = ByteBuffer.wrap(bytes, start + prefix, size - prefix).slice()
            }
            offset = start + size + (size and 1)
        }
        if (offset != bytes.size) return null
        return exif?.let(::readTiff)
    }

    private fun readTiff(tiff: ByteBuffer): String? {
        if (tiff.limit() < 8) return null
        when (tiff.getShort(0).toInt()) {
            0x4949 -> tiff.order(ByteOrder.LITTLE_ENDIAN)
            0x4d4d -> tiff.order(ByteOrder.BIG_ENDIAN)
            else -> return null
        }
        if (tiff.getShort(2).toInt() != 42) return null
        var directory = tiff.getInt(4)
        var description: Int? = null
        var comment: Int? = null
        // IFD0 and at most one ExifIFD. Keep one candidate per tag to bound overlapping reads.
        for (level in 0..1) {
            if (directory !in 8..(tiff.limit() - 2)) return null
            val count = tiff.getShort(directory).toInt() and 0xffff
            if (count > 1024 || count > (tiff.limit() - directory - 2) / 12) return null
            var next = 0
            for (index in 0 until count) {
                val entry = directory + 2 + index * 12
                when (tiff.getShort(entry).toInt() and 0xffff) {
                    USER_COMMENT -> comment = entry
                    IMAGE_DESCRIPTION -> description = entry
                    EXIF_POINTER -> if (level == 0 && tiff.getShort(entry + 2).toInt() == 4 && tiff.getInt(entry + 4) == 1) {
                        next = tiff.getInt(entry + 8)
                    }
                }
            }
            if (next == 0) break
            directory = next
        }
        return comment?.let { readText(tiff, it) } ?: description?.let { readText(tiff, it) }
    }

    private fun readText(tiff: ByteBuffer, entry: Int): String? {
        when (tiff.getShort(entry + 2).toInt()) {
            1, 2, 7 -> Unit // BYTE, ASCII, UNDEFINED
            else -> return null
        }
        val size = tiff.getInt(entry + 4)
        if (size !in 5..tiff.limit()) return null
        val offset = tiff.getInt(entry + 8)
        if (offset !in 8..(tiff.limit() - size)) return null
        val bytes = tiff.array()
        val start = tiff.arrayOffset() + offset
        val prefix = if (size >= 8) String(bytes, start, 8, Charsets.US_ASCII).trimEnd('\u0000') else null
        val skip = if (prefix == "ASCII" || prefix == "UNICODE" || prefix == "") 8 else 0
        val pos = start + skip
        val length = size - skip
        if (length < 2) return null
        val charset = when {
            tiff.getShort(offset + skip).toInt() in listOf(-257, -2) -> Charsets.UTF_16 // BOM
            bytes[pos] == 0.toByte() -> Charsets.UTF_16BE
            bytes[pos + 1] == 0.toByte() -> Charsets.UTF_16LE
            else -> Charsets.UTF_8
        }
        var text = String(bytes, pos, length, charset).trim { it.isWhitespace() || it == '\u0000' || it == '\uFEFF' }
        if (text.firstOrNull()?.isDigit() == true && ',' in text) text = decimalBytes(text) ?: return null
        for (key in listOf("chara", "ccv3")) {
            if (text.startsWith(key, ignoreCase = true) && text.getOrNull(key.length) in listOf(':', '=', '\u0000')) {
                text = text.substring(key.length + 1)
                break
            }
        }
        return ImageUtils.decodeCardPayloadToJson(text)
    }

    // Legacy Tavern writers stored a UTF-8 byte array as comma-separated decimal numbers.
    private fun decimalBytes(text: String): String? {
        val bytes = ByteArray(text.length / 2 + 1)
        var count = 0
        var value = -1
        for (c in text) {
            when {
                c in '0'..'9' -> {
                    value = value.coerceAtLeast(0) * 10 + (c - '0')
                    if (value > 255) return null
                }
                c == ',' && value >= 0 -> {
                    bytes[count++] = value.toByte()
                    value = -1
                }
                !c.isWhitespace() -> return null
            }
        }
        if (value < 0) return null
        bytes[count++] = value.toByte()
        return String(bytes, 0, count, Charsets.UTF_8)
    }
}
