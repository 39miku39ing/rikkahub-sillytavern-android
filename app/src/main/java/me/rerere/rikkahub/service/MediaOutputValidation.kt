package me.rerere.rikkahub.service

import java.io.File

/** CDN 可能用 HTTP 200 返回错误页。不要信任扩展名或响应头；旧设备可能无法解码有效的媒体容器。 */
internal fun File.isMediaOutput(video: Boolean, hasDimensions: () -> Boolean): Boolean {
    if (!isFile || length() == 0L) return false
    if (hasDimensions()) return true

    // 限制读取量，不解析远端 XML 的实体。SVG 的根必须是 svg，HTML 中内嵌的 SVG 不算。
    val bytes = ByteArray(if (video) 32 else 8192)
    val count = inputStream().use { it.read(bytes) }
    if (count < 4) return false
    if (!video && bytes.decodeToString(0, count).hasSvgRoot()) return true
    if (count < 16) return false
    if (video && bytes[0] == 0x1a.toByte() && bytes[1] == 0x45.toByte() &&
        bytes[2] == 0xdf.toByte() && bytes[3] == 0xa3.toByte()
    ) return true // WebM / Matroska

    // HEIF、AVIF 和 MP4、MOV 都属于 ISO BMFF，需区分主品牌。
    if (bytes.decodeToString(4, 8) != "ftyp") return false
    val boxLength = (0..3).fold(0L) { size, i -> size * 256 + (bytes[i].toInt() and 0xff) }
    if (boxLength < 16 || boxLength + 8 > length()) return false
    val image = bytes.decodeToString(8, 12) in imageBrands
    return image != video
}

private val imageBrands = setOf(
    "avif", "avis", "heic", "heix", "heim", "heis", "hevc", "hevx", "hevm", "hevs", "mif1", "msf1", "heif",
)

private fun String.hasSvgRoot(): Boolean {
    var offset = if (startsWith('\uFEFF')) 1 else 0
    while (offset < length) {
        while (offset < length && this[offset].isWhitespace()) offset++
        val end = when {
            startsWith("<?", offset) -> "?>"
            startsWith("<!--", offset) -> "-->"
            startsWith("<!DOCTYPE svg", offset) -> ">"
            else -> {
                if (!startsWith("<svg", offset)) return false
                val next = getOrNull(offset + 4) ?: return false
                return next.isWhitespace() || next == '/' || next == '>'
            }
        }
        val close = indexOf(end, offset)
        if (close < 0) return false
        offset = close + end.length
    }
    return false
}
