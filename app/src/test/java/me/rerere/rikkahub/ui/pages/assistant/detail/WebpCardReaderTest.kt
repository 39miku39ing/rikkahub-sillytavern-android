package me.rerere.rikkahub.ui.pages.assistant.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class WebpCardReaderTest {
    private val json = """{"name":"灯🌸","first_mes":"你好"}"""

    @Test
    fun readsUserCommentInExifSubdirectory() {
        val payload = "ASCII\u0000\u0000\u0000$json\u0000".toByteArray()
        assertEquals(json, WebpCardReader.extract(webp(payload)))
        val decimal = json.toByteArray().joinToString(",") { (it.toInt() and 255).toString() }
        assertEquals(json, WebpCardReader.extract(webp(decimal.toByteArray())))
    }

    @Test
    fun nestedLegacyCardSurvivesWebpImport() {
        val nested = """{"spec":"chara_card","data":$json}"""
        val card = WebpCardReader.extract(webp(nested.toByteArray()))!!
        val assistant = parseTavernCardJson(card, fallbackName = "file").first
        assertEquals("灯🌸", assistant.name)
        assertEquals("你好", assistant.tavernData?.firstMessage)
    }

    @Test
    fun readsBigEndianTiffAndUnicodeWithOrWithoutBom() {
        for (charset in listOf(Charsets.UTF_16, Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val payload = "UNICODE\u0000".toByteArray() + json.toByteArray(charset)
            assertEquals(json, WebpCardReader.extract(webp(payload, ByteOrder.BIG_ENDIAN, prefix = false)))
        }
    }

    @Test
    fun readsBase64DescriptionInRoot() {
        val text = "chara:" + Base64.getEncoder().encodeToString(json.toByteArray())
        assertEquals(json, WebpCardReader.extract(webp(text.toByteArray(), description = true)))
    }

    @Test
    fun rejectsNonCardsAndMalformedOffsets() {
        assertNull(WebpCardReader.extract(webp("""{"camera":"phone"}""".toByteArray())))
        assertNull(WebpCardReader.extract(webp("123,256,125".toByteArray())))
        val valid = webp(json.toByteArray())
        assertNull(WebpCardReader.extract(valid.copyOf(valid.size - 1)))
        // RIFF length, EXIF chunk length, root offset, ExifIFD pointer, comment count and value offset.
        for (offset in listOf(4, 26, 40, 54, 68, 72)) {
            val damaged = valid.copyOf()
            ByteBuffer.wrap(damaged).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, Int.MAX_VALUE)
            assertNull("offset=$offset", WebpCardReader.extract(damaged))
        }
    }

    @Test
    fun rejectsExcessiveMetadata() {
        assertNull(WebpCardReader.extract(webp(ByteArray(8 * 1024 * 1024))))
    }

    private fun webp(
        payload: ByteArray,
        order: ByteOrder = ByteOrder.LITTLE_ENDIAN,
        prefix: Boolean = true,
        description: Boolean = false,
    ): ByteArray {
        val header = if (prefix) "Exif\u0000\u0000".toByteArray() else byteArrayOf()
        val dataOffset = if (description) 26 else 44
        val size = header.size + dataOffset + payload.size
        val out = ByteBuffer.allocate(30 + size + (size and 1)).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(out.capacity() - 8).put("WEBP".toByteArray())
        out.put("JUNK".toByteArray()).putInt(1).putShort(0) // odd chunk plus pad
        out.put("EXIF".toByteArray()).putInt(size).put(header).order(order)
        out.putShort(if (order == ByteOrder.LITTLE_ENDIAN) 0x4949 else 0x4d4d).putShort(42).putInt(8)
        if (!description) {
            out.putShort(1).putShort(0x8769.toShort()).putShort(4).putInt(1).putInt(26).putInt(0)
        }
        out.putShort(1).putShort(if (description) 0x010e else 0x9286.toShort())
        out.putShort(if (description) 2 else 7).putInt(payload.size).putInt(dataOffset).putInt(0)
        return out.put(payload).array()
    }
}
