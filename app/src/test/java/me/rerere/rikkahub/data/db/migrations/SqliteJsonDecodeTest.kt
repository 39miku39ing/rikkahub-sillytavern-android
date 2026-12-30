package me.rerere.rikkahub.data.db.migrations

import java.nio.charset.CharacterCodingException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class SqliteJsonDecodeTest {
    @Test
    fun validUtf8AndEmojiDecodeCleanly() {
        val text = """["hello","中文","🎉🚀"]"""
        assertEquals(text, text.encodeToByteArray().decodeSqliteJsonStrict())
    }

    @Test
    fun legacyCesu8SurrogateDecodesLosslesslyWithoutReplacementChar() {
        val bytes = "[\"".encodeToByteArray() +
            byteArrayOf(0xed.toByte(), 0xa0.toByte(), 0x80.toByte()) +
            "\"]".encodeToByteArray()
        val decoded = bytes.decodeSqliteJsonStrict()
        assertFalse('\uFFFD' in decoded)
        assertEquals("[\"\uD800\"]", decoded)
    }

    @Test
    fun malformedNonCesu8BytesAreRejected() {
        val badSamples = listOf(
            byteArrayOf(0xff.toByte()),
            byteArrayOf(0x80.toByte()),
            byteArrayOf(0xe0.toByte(), 0x80.toByte(), 0x80.toByte()), // overlong
            byteArrayOf(0xed.toByte(), 0xa0.toByte()), // truncated surrogate
            byteArrayOf(0xf4.toByte(), 0x90.toByte(), 0x80.toByte(), 0x80.toByte()), // > U+10FFFF
        )
        for (sample in badSamples) {
            assertThrows(CharacterCodingException::class.java) {
                sample.decodeSqliteJsonStrict()
            }
        }
    }
}
