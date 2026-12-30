package me.rerere.rikkahub.data.st.expressions

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpriteRepositoryDataUriTest {
    @Test
    fun rejectsLegacyAssetOneByteOverEightMiB() {
        // 每组 AAAA 解出 3 字节，8 MiB + 1 恰好是 3 的倍数。
        val groups = (8 * 1024 * 1024 + 1) / 3
        val uri = "data:image/png;base64," + "AAAA".repeat(groups)
        assertNull(SpriteRepository.decodeDataUri(uri))
    }

    @Test
    fun decodesWrappedPayloadAcrossChunkBoundary() {
        val uri = "DATA:IMAGE/JPEG;BASE64," + "AAAA".repeat(4096) + "\r\n AQI="
        val (bytes, ext) = requireNotNull(SpriteRepository.decodeDataUri(uri))
        assertEquals("jpg", ext)
        assertEquals(4096 * 3 + 2, bytes.size)
        assertArrayEquals(byteArrayOf(1, 2), bytes.copyOfRange(bytes.size - 2, bytes.size))
    }

    @Test
    fun keepsUnknownMimeExtensionUnset() {
        val (bytes, ext) = requireNotNull(SpriteRepository.decodeDataUri("data:application/octet-stream;base64,AQID"))
        assertArrayEquals(byteArrayOf(1, 2, 3), bytes)
        assertNull(ext)
    }

    @Test
    fun skipsMalformedOrEmptyAssets() {
        assertNull(SpriteRepository.decodeDataUri("data:image/png;base64,%%%="))
        assertNull(SpriteRepository.decodeDataUri("data:image/png;base64,"))
        assertNull(SpriteRepository.decodeDataUri("embedded://assets/smile.png"))
    }
}
