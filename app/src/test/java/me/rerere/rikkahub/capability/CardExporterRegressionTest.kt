package me.rerere.rikkahub.capability

import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.utils.CardExporter
import me.rerere.rikkahub.utils.ImageUtils
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.CRC32

class CardExporterRegressionTest {
    private val signature = byteArrayOf(0x89.toByte(), 80, 78, 71, 13, 10, 26, 10)
    private fun chunk(type: String, text: String = ""): ByteArray {
        val body = (type + text).toByteArray()
        val crc = CRC32().apply { update(body) }
        return ByteBuffer.allocate(body.size + 8).putInt(body.size - 4).put(body).putInt(crc.value.toInt()).array()
    }

    private val png = signature + chunk("tEXt", "Comment\u0000keep") + chunk("IEND")
    private fun card(name: String) = """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"$name"}}"""

    @Test fun repeatExportReplacesEveryOldKeywordAndPreservesOtherChunks() {
        val old = Base64.getEncoder().encodeToString(card("old").toByteArray())
        val dirty = signature + chunk("tEXt", "CCV3\u0000$old") + chunk("zTXt", "Chara\u0000old") +
            chunk("iTXt", "ccv3\u0000old") + png.copyOfRange(8, png.size)
        val first = CardExporter.replaceCardChunks(dirty, card("first"))
        val second = CardExporter.replaceCardChunks(first, card("新"))
        assertArrayEquals(CardExporter.replaceCardChunks(png, card("新")), second)
        assertEquals(card("新"), ImageUtils.extractTavernCharacterJsonFromBytes(second).getOrThrow())
        val raw = String(second, Charsets.ISO_8859_1)
        assertTrue(raw.contains("Comment\u0000keep"))
        assertTrue(raw.contains("tEXtchara\u0000"))
    }

    @Test fun largeAssetIsReadInFullAndCarriedOnlyOnce() {
        val file = File.createTempFile("card-export", ".bin")
        try {
            val bytes = ByteArray(2 * 1024 * 1024 + 1) { it.toByte() }
            file.writeBytes(bytes)
            assertArrayEquals(bytes, CardExporter.readExportAsset(file, bytes.size))
            assertNull(CardExporter.readExportAsset(file, bytes.size - 1))
            val uri = "data:application/octet-stream;base64," + Base64.getEncoder().encodeToString(bytes)
            val source = assistant(uri)
            val extension = """{"images":["data:image/png;base64,${"A".repeat(8192)}"],"keep":true}"""
            val json = CardExporter.buildV3CardJson(source.copy(tavernData = source.tavernData!!.copy(extensionsRaw = extension)))
            val result = CardExporter.replaceCardChunks(png, json)
            // 仅保留第一个角色块，模拟只支持 chara 的读取端。
            val start = png.size - 12
            val length = ByteBuffer.wrap(result).getInt(start)
            assertTrue(length in 1..4096)
            val legacy = result.copyOf(start + 12 + length) + chunk("IEND")
            val v2 = Json.parseToJsonElement(ImageUtils.extractTavernCharacterJsonFromBytes(legacy).getOrThrow()).jsonObject
            assertEquals("chara_card_v2", v2.getValue("spec").jsonPrimitive.content)
            assertEquals("test", v2.getValue("data").jsonObject.getValue("name").jsonPrimitive.content)
            assertFalse("assets" in v2.getValue("data").jsonObject)
            assertEquals(JsonPrimitive(true), v2.getValue("data").jsonObject.getValue("extensions").jsonObject["keep"])
            assertTrue(json.contains(extension))
            assertTrue(json.contains(uri))
            assertEquals(json, ImageUtils.extractTavernCharacterJsonFromBytes(result).getOrThrow())
            RandomAccessFile(file, "rw").use { it.setLength(8L * 1024 * 1024 + 1) }
            assertNull(CardExporter.readExportAsset(file, Int.MAX_VALUE))
        } finally {
            file.delete()
        }
    }

    private fun assistant(uri: String) = Assistant(tavernData = TavernCharacterData(
        name = "test", assets = listOf(TavernAsset(type = "other", name = "item", uri = uri)),
    ))

    @Test fun oldExtensionAliasesCannotUndoWorldInfoEdits() {
        val entry = TavernBookEntry(id = 1, content = "test", useProbability = false, probability = 0,
            selectiveLogic = 3, useRegex = false, outletName = "",
            extensionsRaw = """{"use_probability":true,"selective_logic":1,"use_regex":true,"outletName":"old"}""")
        val data = TavernCharacterData(name = "test", embeddedBook = TavernEmbeddedBook(entries = listOf(entry)))
        val json = CardExporter.buildV3CardJson(Assistant(tavernData = data))
        val restored = parseTavernCardJson(json).first.tavernData!!.embeddedBook!!.entries.single()
        assertFalse(restored.useProbability)
        assertFalse(restored.useRegex)
        assertEquals(3, restored.selectiveLogic)
        assertEquals("", restored.outletName)
    }

    @Test fun duplicateIdsDoNotOverwriteEntriesOrStealLaterIds() {
        val first = TavernBookEntry(id = 0, content = "first", position = 7, outletName = "new",
            extensionsRaw = """{"outlet_name":"old","custom":42}""")
        val book = TavernEmbeddedBook(entries = listOf(
            first, first.copy(content = "second", useRegex = true, outletName = ""),
            TavernBookEntry(id = 1, content = "third"),
        ))
        val json = CardExporter.buildV3CardJson(Assistant(tavernData = TavernCharacterData(name = "test", embeddedBook = book)))
        val entries = Json.parseToJsonElement(json).jsonObject.getValue("data").jsonObject
            .getValue("character_book").jsonObject.getValue("entries").jsonArray
        assertEquals(listOf(0, 2, 1), entries.map { it.jsonObject.getValue("id").jsonPrimitive.int })
        val original = entries[0].jsonObject
        val duplicate = entries[1].jsonObject
        assertEquals(JsonPrimitive(false), original["use_regex"])
        assertEquals(JsonPrimitive(true), duplicate["use_regex"])
        assertEquals(JsonPrimitive("new"), original["outlet_name"])
        assertEquals(JsonPrimitive("new"), original.getValue("extensions").jsonObject["outlet_name"])
        assertEquals(JsonPrimitive(42), original.getValue("extensions").jsonObject["custom"])
        assertFalse("outlet_name" in duplicate.getValue("extensions").jsonObject)
        val restored = parseTavernCardJson(json).first.tavernData!!.embeddedBook!!.entries.associateBy { it.id }
        assertEquals(mapOf(0 to "first", 2 to "second", 1 to "third"), restored.mapValues { it.value.content })
        assertEquals("new", restored.getValue(0).outletName)
        assertEquals(7, restored.getValue(0).position)
        assertEquals("", restored.getValue(2).outletName)
        assertFalse(restored.getValue(0).useRegex)
        assertTrue(restored.getValue(2).useRegex)
    }

    @Test fun missingLocalAssetCannotEscapeIntoExport() {
        assertThrows(IllegalStateException::class.java) {
            CardExporter.buildV3CardJson(assistant("embedded://assets/missing.png"))
        }
    }

    @Test fun rejectsTruncatedPngAndOversizedEncodedChunk() {
        assertThrows(IllegalArgumentException::class.java) {
            CardExporter.replaceCardChunks(signature + chunk("IEND").apply { this[0] = -1 }, card("test"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CardExporter.replaceCardChunks(png, card("a".repeat(12 * 1024 * 1024)))
        }
    }
}
