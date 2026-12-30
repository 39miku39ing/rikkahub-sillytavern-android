package me.rerere.rikkahub.capability

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.data.model.SelectiveLogic
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.st.preset.StCardParseCompat
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCardAssetOffloader
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCharxImporter
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernImportTransaction
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import me.rerere.rikkahub.utils.ImageUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TavernCardImportHardeningTest {

    private val pngSig = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    private fun buildChunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size + 12)
        val len = data.size
        out.write((len ushr 24) and 0xFF)
        out.write((len ushr 16) and 0xFF)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
        val typeBytes = type.toByteArray(StandardCharsets.US_ASCII)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value
        out.write(((crc ushr 24) and 0xFF).toInt())
        out.write(((crc ushr 16) and 0xFF).toInt())
        out.write(((crc ushr 8) and 0xFF).toInt())
        out.write((crc and 0xFF).toInt())
        return out.toByteArray()
    }

    private fun buildPng(vararg chunks: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(pngSig)
        for ((t, d) in chunks) {
            out.write(buildChunk(t, d))
        }
        out.write(buildChunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    private fun deflate(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun textPayload(keyword: String, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(text.toByteArray(StandardCharsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun ztxtPayload(keyword: String, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(0) // deflate
        out.write(deflate(text.toByteArray(StandardCharsets.ISO_8859_1)))
        return out.toByteArray()
    }

    private fun itxtPayload(keyword: String, text: String, compressed: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(if (compressed) 1 else 0)
        out.write(0) // deflate
        out.write(0) // empty languageTag
        out.write(0) // empty translatedKeyword
        val payloadBytes = text.toByteArray(StandardCharsets.UTF_8)
        out.write(if (compressed) deflate(payloadBytes) else payloadBytes)
        return out.toByteArray()
    }

    @Test
    fun `v1 png without spec field is accepted and ccv3 overrides chara`() {
        val v1Json = """{"name":"ClassicV1","description":"Old school","first_mes":"Hello!"}"""
        val v1B64 = Base64.getEncoder().encodeToString(v1Json.toByteArray(StandardCharsets.UTF_8))
        val v1Png = buildPng("IDAT" to ByteArray(64), "tEXt" to textPayload("chara", v1B64))
        val extractedV1 = ImageUtils.extractTavernCharacterJsonFromBytes(v1Png).getOrThrow()
        assertTrue(extractedV1.contains("ClassicV1"))

        val v3Json = """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"ModernV3","first_mes":"Hi!"}}"""
        val v3B64 = Base64.getUrlEncoder().withoutPadding().encodeToString(v3Json.toByteArray(StandardCharsets.UTF_8))
        val dualPng = buildPng(
            "tEXt" to textPayload("chara", v1B64),
            "tEXt" to textPayload("ccv3", "\n  $v3B64  \n"),
        )
        val extractedV3 = ImageUtils.extractTavernCharacterJsonFromBytes(dualPng).getOrThrow()
        assertTrue("ccv3 must take precedence over chara", extractedV3.contains("ModernV3"))
    }

    @Test
    fun `zTXt and iTXt compressed and uncompressed chunks parse cleanly`() {
        val json = """{"spec":"chara_card_v2","data":{"name":"ZtxtCard","first_mes":"Hey"}}"""
        val b64 = Base64.getEncoder().encodeToString(json.toByteArray(StandardCharsets.UTF_8))

        val ztxtPng = buildPng("zTXt" to ztxtPayload("chara", b64))
        assertTrue(ImageUtils.extractTavernCharacterJsonFromBytes(ztxtPng).getOrThrow().contains("ZtxtCard"))

        val itxtUncompressed = buildPng("iTXt" to itxtPayload("ccv3", b64, compressed = false))
        assertTrue(ImageUtils.extractTavernCharacterJsonFromBytes(itxtUncompressed).getOrThrow().contains("ZtxtCard"))

        val itxtCompressed = buildPng("iTXt" to itxtPayload("ccv3", b64, compressed = true))
        assertTrue(ImageUtils.extractTavernCharacterJsonFromBytes(itxtCompressed).getOrThrow().contains("ZtxtCard"))
    }

    @Test
    fun `corrupt chunk before valid ccv3 and negative uint32 length do not crash or hang`() {
        val validJson = """{"spec":"chara_card_v3","data":{"name":"Survivor"}}"""
        val validB64 = Base64.getEncoder().encodeToString(validJson.toByteArray(StandardCharsets.UTF_8))
        val mixedPng = buildPng(
            "tEXt" to textPayload("chara", "!!!not-valid-base64!!!"),
            "tEXt" to textPayload("ccv3", validB64),
        )
        assertTrue(ImageUtils.extractTavernCharacterJsonFromBytes(mixedPng).getOrThrow().contains("Survivor"))

        // Chunk with length = 0xFFFFFFF4 (-12 in signed Int) must terminate immediately without infinite loop
        val evil = ByteArrayOutputStream().apply {
            write(pngSig)
            write(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xF4.toByte()))
            write("tEXt".toByteArray(StandardCharsets.US_ASCII))
            write(ByteArray(16))
        }.toByteArray()
        assertTrue(ImageUtils.extractTavernCharacterJsonFromBytes(evil).isFailure)
    }

    @Test
    fun `v3 card with null assets extensions dates and rich worldbook parses safely`() {
        val raw = "\uFEFF" + """
        {
          "spec": "chara_card_v3",
          "spec_version": "3.0",
          "data": {
            "name": "",
            "nickname": "Aoi",
            "description": "Heroine",
            "first_mes": "Welcome",
            "assets": null,
            "extensions": null,
            "creator_notes_multilingual": null,
            "creation_date": null,
            "modification_date": null,
            "character_book": {
              "name": "Lore",
              "description": null,
              "entries": [
                {
                  "uid": 7,
                  "keys": "sword, shield",
                  "keysecondary": ["magic", "rune"],
                  "comment": "Weapon",
                  "content": "Ancient blade",
                  "selective": "true",
                  "selectiveLogic": 3,
                  "use_regex": "1",
                  "case_sensitive": true,
                  "match_whole_words": true,
                  "depth": 4.0,
                  "priority": 120.0,
                  "extensions": {
                    "position": 7,
                    "outlet_name": "weapon_slot",
                    "exclude_recursion": true,
                    "prevent_recursion": true,
                    "delay_until_recursion": 2,
                    "ignore_budget": true
                  }
                }
              ]
            }
          }
        }
        """.trimIndent()

        val (assistant, lorebooks) = parseTavernCardJson(raw, fallbackName = "FallbackCard")
        assertEquals("Aoi", assistant.name)
        val tav = assistant.tavernData
        assertNotNull(tav)
        assertEquals("", tav!!.extensionsRaw)
        assertEquals("", tav.creationDate)
        assertEquals("", tav.modificationDate)
        assertEquals("", tav.creatorNotesMultilingual)
        assertTrue(tav.assets.isEmpty())

        assertEquals(1, lorebooks.size)
        val entry = lorebooks.first().entries.first()
        assertFalse("Imported worldbook entries stay disabled by default", entry.enabled)
        assertEquals(listOf("sword", "shield"), entry.keywords)
        assertEquals(listOf("magic", "rune"), entry.secondaryKeys)
        assertTrue(entry.selective)
        assertEquals(SelectiveLogic.AND_ALL, entry.selectiveLogic)
        assertTrue(entry.useRegex)
        assertTrue(entry.caseSensitive)
        assertTrue(entry.matchWholeWords)
        assertEquals(InjectionPosition.OUTLET, entry.position)
        assertEquals("weapon_slot", entry.outletName)
        assertTrue(entry.excludeRecursion)
        assertTrue(entry.preventRecursion)
        assertEquals(2, entry.delayUntilRecursion)
        assertTrue(entry.ignoreBudget)
        assertEquals(4, entry.injectDepth)
        assertEquals(120, entry.priority)
    }

    @Test
    fun `empty name falls back to filename when nickname also blank`() {
        val raw = """{"spec":"chara_card_v2","data":{"name":"   ","first_mes":"Hi"}}"""
        val (assistant, _) = parseTavernCardJson(raw, fallbackName = "MyCardFile")
        assertEquals("MyCardFile", assistant.name)
    }

    @Test
    fun `filename cannot turn empty JSON or CHARX data into a card`() {
        for (raw in listOf(
            """{"data":{}}""", """{"spec":"chara_card_v1"}""",
            """{"spec":"chara_card_v2","data":{"name":" ","description":null}}""",
            """{"spec":"chara_card_v3","data":{"character_book":{"entries":[]}}}""",
        )) {
            assertTrue(raw, runCatching { parseTavernCardJson(raw, fallbackName = "Alice") }.isFailure)
        }
        val flat = parseTavernCardJson("""{"description":"body","data":{}}""", fallbackName = "Alice").first
        assertEquals("body", flat.tavernData?.description)
    }

    @Test
    fun `root name does not displace nested legacy body`() {
        val mixed = """{"spec":"chara_card_v1","name":"Alice","data":{"description":"body"}}"""
        val assistant = parseTavernCardJson(mixed, fallbackName = "file").first
        assertEquals("Alice", assistant.name)
        assertEquals("body", assistant.tavernData?.description)
    }

    @Test
    fun `nested V1 PNG candidate keeps its body after selection`() {
        val nested = """{"spec":"chara_card_v1","data":{"name":"Alice","description":"body"}}"""
        val png = buildPng(
            "tEXt" to textPayload("chara", """{"name":"fallback"}"""),
            "tEXt" to textPayload("ccv3", Base64.getEncoder().encodeToString(nested.toByteArray())),
        )
        val raw = ImageUtils.extractTavernCharacterJsonFromBytes(png).getOrThrow()
        val assistant = parseTavernCardJson(raw, fallbackName = "file").first
        assertEquals("Alice", assistant.name)
        assertEquals("body", assistant.tavernData?.description)
    }

    @Test
    fun `corrupt ccv3 json does not preempt valid chara and truncated ztxt fails`() {
        val validV2 = """{"spec":"chara_card_v2","data":{"name":"ValidChara"}}"""
        val validB64 = Base64.getEncoder().encodeToString(validV2.toByteArray(StandardCharsets.UTF_8))
        val brokenV3 = """{"spec":"chara_card_v3","data":{"name":"Broken""" // invalid JSON syntax
        val brokenB64 = Base64.getEncoder().encodeToString(brokenV3.toByteArray(StandardCharsets.UTF_8))

        val png = buildPng(
            "tEXt" to textPayload("chara", validB64),
            "tEXt" to textPayload("ccv3", brokenB64),
        )
        val extracted = ImageUtils.extractTavernCharacterJsonFromBytes(png).getOrThrow()
        assertTrue("Valid chara must survive broken ccv3", extracted.contains("ValidChara"))

        // Empty shell {"data":{}} or unknown {"spec":"foo"} in ccv3 must NOT preempt valid chara
        val emptyDataB64 = Base64.getEncoder().encodeToString("""{"data":{}}""".toByteArray(StandardCharsets.UTF_8))
        val bogusSpecB64 = Base64.getEncoder().encodeToString("""{"spec":"foo","data":{"name":"Bogus"}}""".toByteArray(StandardCharsets.UTF_8))
        val shellPng = buildPng(
            "tEXt" to textPayload("chara", validB64),
            "tEXt" to textPayload("ccv3", emptyDataB64),
            "tEXt" to textPayload("ccv3", bogusSpecB64),
        )
        assertTrue(
            "Empty/bogus ccv3 shell must not preempt valid chara",
            ImageUtils.extractTavernCharacterJsonFromBytes(shellPng).getOrThrow().contains("ValidChara"),
        )

        // Truncated deflate payload must not be accepted as valid zTXt
        val compressed = deflate(validB64.toByteArray(StandardCharsets.ISO_8859_1))
        val truncatedZtxt = ByteArrayOutputStream().apply {
            write("chara".toByteArray(StandardCharsets.ISO_8859_1))
            write(0)
            write(0)
            write(compressed, 0, compressed.size / 2)
        }.toByteArray()
        assertTrue(ImageUtils.extractTavernCharacterJsonFromBytes(buildPng("zTXt" to truncatedZtxt)).isFailure)
    }

    @Test
    fun `arbitrary non-card json is rejected even with fallbackName`() {
        var threwEmpty = false
        try {
            parseTavernCardJson("{}", fallbackName = "SomeFile")
        } catch (_: Exception) {
            threwEmpty = true
        }
        assertTrue("Empty JSON object must not import as a card", threwEmpty)

        var threwRandom = false
        try {
            parseTavernCardJson("""{"foo":"bar","count":42}""", fallbackName = "SomeFile")
        } catch (_: Exception) {
            threwRandom = true
        }
        assertTrue("Arbitrary JSON must not import as a card", threwRandom)
    }

    @Test
    fun `worldbook top-level fields without extensions and explicit false prevent_recursion override work`() {
        val raw = """
        {
          "spec": "chara_card_v2",
          "data": {
            "name": "RuleCard",
            "character_book": {
              "entries": [
                {
                  "id": 1,
                  "keys": ["alpha"],
                  "content": "Entry A",
                  "ignore_budget": true,
                  "outlet_name": "top_outlet",
                  "triggers": ["normal", "continue"]
                },
                {
                  "id": 2,
                  "keys": ["beta"],
                  "content": "Entry B",
                  "preventRecursion": true,
                  "extensions": {
                    "prevent_recursion": false
                  }
                }
              ]
            }
          }
        }
        """.trimIndent()
        val (_, books) = parseTavernCardJson(raw)
        val entries = books.first().entries
        assertEquals(2, entries.size)
        assertTrue(entries[0].ignoreBudget)
        assertEquals("top_outlet", entries[0].outletName)
        assertEquals(listOf("normal", "continue"), entries[0].triggers)
        assertFalse("extensions.prevent_recursion=false must override top-level true", entries[1].preventRecursion)
    }

    @Test
    fun `st card parse compat zip stream extracts card json safely`() {
        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zout ->
                zout.putNextEntry(ZipEntry("assets/icon.png"))
                zout.write(ByteArray(32))
                zout.closeEntry()
                zout.putNextEntry(ZipEntry("card.json"))
                zout.write("""{"spec":"chara_card_v3","data":{"name":"ZipHero"}}""".toByteArray(StandardCharsets.UTF_8))
                zout.closeEntry()
            }
        }.toByteArray()

        val extracted = StCardParseCompat.extractZipCardTextFromStream(ByteArrayInputStream(zipBytes))
        assertNotNull(extracted)
        assertTrue(extracted!!.contains("ZipHero"))

        val badZip = StCardParseCompat.extractZipCardTextFromStream(ByteArrayInputStream(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertNull(badZip)
    }

    @Test
    fun `v3 large data uri assets offload with rollback duplicate dedup and unique extension preservation`() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val rawPayload = ByteArray(50_000) { idx ->
            if (idx < pngHeader.size) pngHeader[idx] else ((idx % 251).toByte())
        }
        val bigDataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(rawPayload)
        val uniquePayload = ByteArray(50_000) { idx -> ((idx * 7 + 3) % 251).toByte() }
        val uniqueExtDataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(uniquePayload)
        val tinyDataUri = "data:image/png;base64,AAEC"

        // Exact-limit decode boundary test
        val exact3 = TavernCardAssetOffloader.decodeBoundedDataUri("data:application/octet-stream;base64,AQID", maxBytes = 3)
        assertNotNull(exact3)
        assertEquals(3, exact3!!.bytes.size)
        assertNull(TavernCardAssetOffloader.decodeBoundedDataUri("data:application/octet-stream;base64,AQID", maxBytes = 2))

        val assets = listOf(
            TavernAsset(type = "icon", name = "main", uri = bigDataUri, ext = "png"),
            TavernAsset(type = "emotion", name = "joy", uri = bigDataUri, ext = "png"),
            TavernAsset(type = "emotion", name = "joy", uri = bigDataUri, ext = "png"), // duplicate name
            TavernAsset(type = "x_tiny", name = "tiny", uri = tinyDataUri, ext = "png"),
            TavernAsset(type = "emotion", name = "broken", uri = "data:image/png;base64," + "!".repeat(5000), ext = "png"),
        )

        val rootTmp = java.nio.file.Files.createTempDirectory("card_offload_test").toFile()
        try {
            val stageDir = java.io.File(rootTmp, "stage")
            val charxDir = java.io.File(rootTmp, "charx").apply { mkdirs() }
            val spriteDir = java.io.File(rootTmp, "sprites").apply { mkdirs() }
            // Pre-existing file with same name must not be clobbered
            java.io.File(charxDir, "main.png").writeBytes(byteArrayOf(1, 2, 3))
            var capturedIconBytes: ByteArray? = null

            val result = TavernCardAssetOffloader.offloadDataUriAssetsToDirs(
                assets = assets,
                stageDir = stageDir,
                targetCharxDir = charxDir,
                targetSpriteDir = spriteDir,
                imageBoundsChecker = { _, _ -> true },
                onMainIconBytes = { bytes, _ -> capturedIconBytes = bytes },
            )

            assertFalse("Stage directory must be cleaned up", stageDir.exists())
            assertEquals("embedded://assets/main_1.png", result.assets[0].uri)
            assertEquals("embedded://assets/joy.png", result.assets[1].uri)
            assertEquals("embedded://assets/joy_1.png", result.assets[2].uri)
            assertEquals("Small data URI stays inline", tinyDataUri, result.assets[3].uri)
            assertEquals("Broken data URI omitted and reported", 4, result.assets.size)
            assertEquals(listOf("broken"), result.skippedAssets)
            assertNotNull("Main icon bytes captured", capturedIconBytes)
            assertEquals(rawPayload.size, capturedIconBytes!!.size)
            assertEquals(3L, java.io.File(charxDir, "main.png").length()) // existing untouched
            assertTrue(java.io.File(charxDir, "main_1.png").isFile)
            assertTrue(java.io.File(charxDir, "joy.png").isFile)
            assertTrue(java.io.File(charxDir, "joy_1.png").isFile)
            assertTrue(java.io.File(spriteDir, "joy.png").isFile)
            assertTrue(java.io.File(spriteDir, "joy_1.png").isFile)

            // Duplicate base64 in extensions is stripped while unique extension base64 is preserved!
            val extCardJson = """
            {
              "spec": "chara_card_v3",
              "data": {
                "name": "ExtCard",
                "extensions": {
                  "chub": {"id": 123, "full_path": "author/card"},
                  "dup_blob": "$bigDataUri",
                  "unique_blob": "$uniqueExtDataUri"
                }
              }
            }
            """.trimIndent()
            val (assistant, _) = parseTavernCardJson(extCardJson)
            val slimmed = TavernCardAssetOffloader.slimDuplicateAssistantExtensions(
                assistant = assistant,
                offloadedDigests = result.offloadedDigests,
            )
            val tav = slimmed.tavernData!!
            assertTrue("Normal chub metadata stays lossless", tav.extensionsRaw.contains("\"full_path\":\"author/card\""))
            assertEquals("Duplicate blob stripped", "", tav.extensions["dup_blob"])
            assertEquals("Unique extension blob preserved", uniqueExtDataUri, tav.extensions["unique_blob"])

            // Commit interruption rollback test: fail on 2nd move -> 1st moved file must be rolled back!
            val rbCharx = java.io.File(rootTmp, "rb_charx").apply { mkdirs() }
            val rbSprite = java.io.File(rootTmp, "rb_sprite").apply { mkdirs() }
            val rbStage = java.io.File(rootTmp, "rb_stage")
            var moveCalls = 0
            var threwRollback = false
            try {
                TavernCardAssetOffloader.offloadDataUriAssetsToDirs(
                    assets = assets.take(2),
                    stageDir = rbStage,
                    targetCharxDir = rbCharx,
                    targetSpriteDir = rbSprite,
                    imageBoundsChecker = { _, _ -> true },
                    moveFile = { src, dest ->
                        moveCalls++
                        if (moveCalls == 2) throw java.io.IOException("Simulated disk full")
                        src.copyTo(dest, overwrite = true)
                    },
                )
            } catch (_: java.io.IOException) {
                threwRollback = true
            }
            assertTrue("Commit failure must propagate", threwRollback)
            assertFalse("Stage dir cleaned up on failure", rbStage.exists())
            assertTrue("Committed files rolled back on failure", rbCharx.list().orEmpty().isEmpty())
            assertTrue("Sprite files rolled back on failure", rbSprite.list().orEmpty().isEmpty())
        } finally {
            rootTmp.deleteRecursively()
        }
    }

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zout ->
            for ((name, bytes) in entries) {
                zout.putNextEntry(ZipEntry(name))
                if (bytes.isNotEmpty()) zout.write(bytes)
                zout.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `charx extracts card json maps embedded assets picks main icon skips disguised zip and rolls back on failure`() {
        val pngPayload = ByteArray(64) { idx -> if (idx < pngSig.size) pngSig[idx] else (idx and 0xFF).toByte() }
        val innerZipBytes = buildZip(listOf("inner.txt" to "nested".toByteArray(StandardCharsets.UTF_8)))
        val cardJson = """
        {
          "spec": "chara_card_v3",
          "spec_version": "3.0",
          "data": {
            "name": "CharxHero",
            "first_mes": "Hello from CHARX!",
            "assets": [
              {"type": "icon", "name": "main", "uri": "embeded://assets/icon/images/main.png", "ext": "png"},
              {"type": "icon", "name": "main_alias", "uri": "embedded://assets/icon/images/main.png", "ext": "png"},
              {"type": "emotion", "name": "joy", "uri": "assets/emotion/images/joy.png", "ext": "png"},
              {"type": "x_remote", "name": "remote", "uri": "https://example.com/a.png", "ext": "png"}
            ]
          }
        }
        """.trimIndent()

        val charxBytes = buildZip(
            listOf(
                "card.json" to cardJson.toByteArray(StandardCharsets.UTF_8),
                "assets/icon/images/main.png" to pngPayload,
                "assets/emotion/images/joy.png" to pngPayload,
                "assets/emotion/images/sad.png" to pngPayload, // unreferenced in card.json but valid sprite
                "nested.zip" to innerZipBytes, // non-whitelist nested archive must not be extracted
                "assets/fake.png" to innerZipBytes, // PK archive disguised as PNG must be skipped
            )
        )

        val rootTmp = java.nio.file.Files.createTempDirectory("charx_import_test").toFile()
        try {
            val stageDir = java.io.File(rootTmp, "stage")
            val charxDir = java.io.File(rootTmp, "charx").apply { mkdirs() }
            val spriteDir = java.io.File(rootTmp, "sprites").apply { mkdirs() }
            // Pre-existing file with same name must not be clobbered
            java.io.File(charxDir, "main.png").writeBytes(byteArrayOf(9, 9, 9))

            val extracted = TavernCharxImporter.extractCharxToStage(
                rawInput = ByteArrayInputStream(charxBytes),
                stageDir = stageDir,
                imageBoundsChecker = { _, _ -> true },
            )
            assertEquals(3, extracted.stagedAssets.size)
            assertEquals(listOf("assets/fake.png"), extracted.skippedAssets)

            val (assistant, _) = parseTavernCardJson(extracted.cardJson)
            val committed = TavernCharxImporter.commitCharxAssetsToDirs(
                extracted = extracted,
                cardAssets = assistant.tavernData!!.assets,
                targetCharxDir = charxDir,
                targetSpriteDir = spriteDir,
            )

            assertEquals("embedded://assets/main_1.png", committed.assets[0].uri)
            assertEquals("Duplicate reference to same zip entry must reuse file", "embedded://assets/main_1.png", committed.assets[1].uri)
            assertEquals("embedded://assets/joy.png", committed.assets[2].uri)
            assertEquals("External URL untouched", "https://example.com/a.png", committed.assets[3].uri)
            assertNotNull("Main icon selected", committed.mainIconFile)
            assertEquals("main_1.png", committed.mainIconFile!!.name)
            assertEquals("png", committed.mainIconExt)
            assertEquals(3L, java.io.File(charxDir, "main.png").length()) // existing untouched
            assertTrue(java.io.File(charxDir, "main_1.png").isFile)
            assertTrue(java.io.File(charxDir, "joy.png").isFile)
            assertTrue(java.io.File(charxDir, "sad.png").isFile)
            // Only emotion assets are copied into sprites/; icons must NOT pollute sprites/
            assertFalse("Main icon must not be copied into sprites/", java.io.File(spriteDir, "main_1.png").exists())
            assertFalse("Main icon must not be copied into sprites/", java.io.File(spriteDir, "main.png").exists())
            assertTrue(java.io.File(spriteDir, "joy.png").isFile)
            assertTrue(java.io.File(spriteDir, "sad.png").isFile)
            assertFalse(java.io.File(charxDir, "nested.zip").exists())
            assertFalse(java.io.File(charxDir, "fake.png").exists())

            // Rollback on commit failure
            val rbStage = java.io.File(rootTmp, "rb_stage")
            val rbCharx = java.io.File(rootTmp, "rb_charx").apply { mkdirs() }
            val rbSprite = java.io.File(rootTmp, "rb_sprite").apply { mkdirs() }
            val extracted2 = TavernCharxImporter.extractCharxToStage(
                rawInput = ByteArrayInputStream(charxBytes),
                stageDir = rbStage,
                imageBoundsChecker = { _, _ -> true },
            )
            var moveCalls = 0
            assertThrows(IOException::class.java) {
                TavernCharxImporter.commitCharxAssetsToDirs(
                    extracted = extracted2,
                    cardAssets = assistant.tavernData.assets,
                    targetCharxDir = rbCharx,
                    targetSpriteDir = rbSprite,
                    moveFile = { src, dest ->
                        moveCalls++
                        if (moveCalls == 2) throw IOException("Simulated IO failure")
                        TavernCardAssetOffloader.atomicMoveOrCopy(src, dest)
                    },
                )
            }
            assertTrue("All committed charx files rolled back", rbCharx.list().orEmpty().isEmpty())
            assertTrue("All committed sprite files rolled back", rbSprite.list().orEmpty().isEmpty())
        } finally {
            rootTmp.deleteRecursively()
        }
    }

    @Test
    fun `charx preserves plus sign and unicode surrogate pairs prioritizes explicit icon and blocks role override`() {
        val pngPayload = ByteArray(64) { idx -> if (idx < pngSig.size) pngSig[idx] else (idx and 0xFF).toByte() }
        // Direct RFC 3986 path decoding test including emoji (UTF-16 surrogate pair), '+', and '%20'
        assertEquals(
            "assets/😀 happy+v2.png",
            TavernCharxImporter.percentDecodePath("assets/😀%20happy+v2.png"),
        )
        val cardJson = """
        {
          "spec": "chara_card_v3",
          "spec_version": "3.0",
          "data": {
            "name": "PriorityHero",
            "assets": [
              {"type": "other", "name": "main", "uri": "embeded://assets/icon/main.png", "ext": "png"},
              {"type": "icon", "name": "portrait", "uri": "embeded://assets/😀%20portrait+v2.png", "ext": "png"},
              {"type": "background", "name": "castle", "uri": "embedded://assets/emotion/castle.png", "ext": "png"},
              {"type": "background", "name": "icon_bg", "uri": "embedded://assets/icon/bg.png", "ext": "png"},
              {"type": "emotion", "name": "smile+1", "uri": "embedded://assets/emotion/smile+1.png", "ext": "png"}
            ]
          }
        }
        """.trimIndent()
        val charxBytes = buildZip(
            listOf(
                "card.json" to cardJson.toByteArray(StandardCharsets.UTF_8),
                // type=other under icon/main.png must NOT preempt explicit type=icon asset
                "assets/icon/main.png" to pngPayload,
                "assets/😀 portrait+v2.png" to pngPayload,
                // type=background placed inside emotion/ and icon/ must NOT be overridden on second pass
                "assets/emotion/castle.png" to pngPayload,
                "assets/icon/bg.png" to pngPayload,
                "assets/emotion/smile+1.png" to pngPayload,
            )
        )

        val rootTmp = java.nio.file.Files.createTempDirectory("charx_priority_test").toFile()
        try {
            val stageDir = java.io.File(rootTmp, "stage")
            val charxDir = java.io.File(rootTmp, "charx").apply { mkdirs() }
            val spriteDir = java.io.File(rootTmp, "sprites").apply { mkdirs() }

            val extracted = TavernCharxImporter.extractCharxToStage(
                rawInput = ByteArrayInputStream(charxBytes),
                stageDir = stageDir,
                imageBoundsChecker = { _, _ -> true },
            )
            val (assistant, _) = parseTavernCardJson(extracted.cardJson)
            val committed = TavernCharxImporter.commitCharxAssetsToDirs(
                extracted = extracted,
                cardAssets = assistant.tavernData!!.assets,
                targetCharxDir = charxDir,
                targetSpriteDir = spriteDir,
            )

            assertEquals("Explicit type=icon must beat type=other at icon/main.png", "portrait.png", committed.mainIconFile?.name)
            assertTrue("Explicit background flag must be detected", committed.hasExplicitBackground)
            assertEquals("embedded://assets/portrait.png", committed.assets[1].uri)
            assertEquals("embedded://assets/castle.png", committed.assets[2].uri)
            assertEquals("embedded://assets/smile+1.png", committed.assets[4].uri)
            assertTrue("Emotion asset copied to sprites/", java.io.File(spriteDir, "smile+1.png").isFile)
            assertFalse("Explicit background under emotion/ must NOT be copied to sprites/", java.io.File(spriteDir, "castle.png").exists())
            assertFalse("Icon asset must NOT be copied to sprites/", java.io.File(spriteDir, "portrait.png").exists())

            // Isolated regression test: explicit type=background stored at assets/icon/main.png with NO other icon candidates
            // must NOT be inferred as mainIconFile or copied into sprites/
            val bgOnlyCard = """
            {
              "spec": "chara_card_v3",
              "spec_version": "3.0",
              "data": {
                "name": "BgOnlyHero",
                "assets": [
                  {"type": "background", "name": "castle", "uri": "embedded://assets/icon/main.png", "ext": "png"}
                ]
              }
            }
            """.trimIndent()
            val bgOnlyZip = buildZip(
                listOf(
                    "card.json" to bgOnlyCard.toByteArray(StandardCharsets.UTF_8),
                    "assets/icon/main.png" to pngPayload,
                )
            )
            val bgStage = java.io.File(rootTmp, "bg_stage")
            val bgCharx = java.io.File(rootTmp, "bg_charx").apply { mkdirs() }
            val bgSprite = java.io.File(rootTmp, "bg_sprites").apply { mkdirs() }
            val bgExtracted = TavernCharxImporter.extractCharxToStage(
                rawInput = ByteArrayInputStream(bgOnlyZip),
                stageDir = bgStage,
                imageBoundsChecker = { _, _ -> true },
            )
            val (bgAssistant, _) = parseTavernCardJson(bgExtracted.cardJson)
            val bgCommitted = TavernCharxImporter.commitCharxAssetsToDirs(
                extracted = bgExtracted,
                cardAssets = bgAssistant.tavernData!!.assets,
                targetCharxDir = bgCharx,
                targetSpriteDir = bgSprite,
            )
            assertTrue(bgCommitted.hasExplicitBackground)
            assertNull("Explicit background under icon/main.png must never be inferred as mainIconFile", bgCommitted.mainIconFile)
            assertNull(bgCommitted.mainIconExt)
            assertTrue("Explicit background under icon/main.png must not populate sprites/", bgSprite.list().orEmpty().isEmpty())
            assertTrue("Explicit background asset must still be published to charxDir", java.io.File(bgCharx, "castle.png").isFile)
        } finally {
            rootTmp.deleteRecursively()
        }
    }

    @Test
    fun `shared import transaction rolls back across dispatchers under cancellation preserving original error and suppressed`() = runBlocking {
        val rootTmp = java.nio.file.Files.createTempDirectory("shared_tx_test").toFile()
        val callerDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val ioDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        try {
            // 1. Prove Commit C + Commit B sharing one TavernImportTransaction rolls back BOTH stages when Commit B fails
            val pngPayload = ByteArray(5000) { idx -> if (idx < pngSig.size) pngSig[idx] else (idx % 251).toByte() }
            val bigDataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(pngPayload)
            val cardJson = """
            {
              "spec": "chara_card_v3",
              "spec_version": "3.0",
              "data": {
                "name": "MixedCard",
                "assets": [
                  {"type": "icon", "name": "main", "uri": "embeded://assets/icon/main.png", "ext": "png"},
                  {"type": "emotion", "name": "joy", "uri": "$bigDataUri", "ext": "png"},
                  {"type": "emotion", "name": "sad", "uri": "$bigDataUri", "ext": "png"}
                ]
              }
            }
            """.trimIndent()
            val charxBytes = buildZip(
                listOf(
                    "card.json" to cardJson.toByteArray(StandardCharsets.UTF_8),
                    "assets/icon/main.png" to pngPayload,
                )
            )
            val charxDir = java.io.File(rootTmp, "mixed_charx").apply { mkdirs() }
            val spriteDir = java.io.File(rootTmp, "mixed_sprites").apply { mkdirs() }
            val stageC = java.io.File(rootTmp, "stage_c")
            val stageB = java.io.File(rootTmp, "stage_b")
            val sharedTx = TavernImportTransaction()

            val extracted = TavernCharxImporter.extractCharxToStage(
                rawInput = ByteArrayInputStream(charxBytes),
                stageDir = stageC,
                imageBoundsChecker = { _, _ -> true },
            )
            val (assistant, _) = parseTavernCardJson(extracted.cardJson)
            val commitC = TavernCharxImporter.commitCharxAssetsToDirs(
                extracted = extracted,
                cardAssets = assistant.tavernData!!.assets,
                targetCharxDir = charxDir,
                targetSpriteDir = spriteDir,
                transaction = sharedTx,
            )
            assertTrue("Commit C file exists before Commit B runs", java.io.File(charxDir, "main.png").isFile)

            var moveCount = 0
            val commitBError = assertThrows(IOException::class.java) {
                TavernCardAssetOffloader.offloadDataUriAssetsToDirs(
                    assets = commitC.assets,
                    stageDir = stageB,
                    targetCharxDir = charxDir,
                    targetSpriteDir = spriteDir,
                    transaction = sharedTx,
                    imageBoundsChecker = { _, _ -> true },
                    moveFile = { src, dest ->
                        moveCount++
                        if (moveCount == 2) throw IOException("Disk full during Commit B")
                        TavernCardAssetOffloader.atomicMoveOrCopy(src, dest)
                    },
                )
            }
            sharedTx.rollback(primaryError = commitBError, ioDispatcher = ioDispatcher)
            assertTrue("Both Commit C and Commit B files rolled back in charxDir", charxDir.list().orEmpty().isEmpty())
            assertTrue("Both Commit C and Commit B files rolled back in spriteDir", spriteDir.list().orEmpty().isEmpty())
            assertFalse("Commit B stageDir cleaned", stageB.exists())

            // 2. Prove cross-dispatcher rollback (callerDispatcher -> ioDispatcher -> callerDispatcher) under cancellation:
            //    - rollback() completes and returns without throwing prompt CancellationException
            //    - original IOException instance is preserved (NOT overwritten by CancellationException)
            //    - delete failures are recorded as suppressed exceptions on the original IOException
            val f1 = java.io.File(rootTmp, "c_asset_1.png").apply { writeBytes(byteArrayOf(1)) }
            val f2 = java.io.File(rootTmp, "b_inline_2.png").apply { writeBytes(byteArrayOf(2)) }
            val cancelTx = TavernImportTransaction()
            cancelTx.registerFile(f1)
            cancelTx.registerFile(f2)

            val deletionOrder = ArrayList<String>()
            val originalIoError = IOException("Simulated downstream delivery failure")
            var rollbackReturnedNormally = false
            var observedThrown: Throwable? = null
            val scopeJob = kotlinx.coroutines.Job()
            val worker = kotlinx.coroutines.CoroutineScope(callerDispatcher + scopeJob).launch {
                try {
                    try {
                        throw originalIoError
                    } catch (t: Throwable) {
                        // Cancel parent right before rollback across different dispatchers
                        scopeJob.cancel(CancellationException("Parent cancelled during rollback"))
                        cancelTx.rollback(
                            primaryError = t,
                            deleteFile = { file ->
                                deletionOrder.add(file.name)
                                if (file.name == "c_asset_1.png") false else file.delete()
                            },
                            ioDispatcher = ioDispatcher,
                        )
                        rollbackReturnedNormally = true
                        throw t
                    }
                } catch (caught: Throwable) {
                    observedThrown = caught
                }
            }
            worker.join()

            assertTrue("withCleanupIo rollback must return normally to caller dispatcher", rollbackReturnedNormally)
            assertTrue("Original IOException instance must be preserved", observedThrown === originalIoError)
            assertEquals("Rollback must execute in reverse creation order", listOf("b_inline_2.png", "c_asset_1.png"), deletionOrder)
            assertFalse("Second file deleted under cancellation", f2.exists())
            assertTrue("Delete failure must be attached as suppressed exception", originalIoError.suppressedExceptions.isNotEmpty())

            // 3. Committed transaction becomes a no-op on rollback
            val f3 = java.io.File(rootTmp, "committed.png").apply { writeBytes(byteArrayOf(3)) }
            val committedTx = TavernImportTransaction()
            committedTx.registerFile(f3)
            committedTx.commit()
            committedTx.rollback(ioDispatcher = ioDispatcher)
            assertTrue("Committed files must not be rolled back", f3.exists())
        } finally {
            callerDispatcher.close()
            ioDispatcher.close()
            rootTmp.deleteRecursively()
        }
    }

    @Test
    fun `charx rejects path traversal absolute paths duplicates missing root card json and budget overflow`() {
        val validCard = """{"spec":"chara_card_v3","data":{"name":"Test"}}""".toByteArray(StandardCharsets.UTF_8)
        val rootTmp = java.nio.file.Files.createTempDirectory("charx_security_test").toFile()

        fun assertRejected(label: String, zipBytes: ByteArray, maxEntries: Int = 512, maxUncompressed: Long = 128L * 1024 * 1024) {
            val stageDir = java.io.File(rootTmp, "st_${label.hashCode()}")
            assertThrows("Expected IOException for: $label", IOException::class.java) {
                TavernCharxImporter.extractCharxToStage(
                    rawInput = ByteArrayInputStream(zipBytes),
                    stageDir = stageDir,
                    maxEntries = maxEntries,
                    maxTotalUncompressedBytes = maxUncompressed,
                    imageBoundsChecker = { _, _ -> true },
                )
            }
            assertFalse("Stage dir must be cleaned on failure for: $label", stageDir.exists())
        }

        try {
            assertRejected("parent traversal", buildZip(listOf("card.json" to validCard, "../evil.png" to pngSig)))
            assertRejected("nested traversal", buildZip(listOf("card.json" to validCard, "assets/../../evil.png" to pngSig)))
            assertRejected("absolute unix path", buildZip(listOf("card.json" to validCard, "/etc/passwd" to ByteArray(4))))
            assertRejected("windows drive path", buildZip(listOf("card.json" to validCard, "C:\\evil.png" to pngSig)))
            assertRejected("control char path", buildZip(listOf("card.json" to validCard, "assets/a\u0000b.png" to pngSig)))
            assertRejected(
                "case-insensitive duplicate path",
                buildZip(listOf("card.json" to validCard, "assets/Joy.png" to pngSig, "assets/joy.png" to pngSig)),
            )
            assertRejected(
                "dot-slash duplicate card json",
                buildZip(listOf("card.json" to validCard, "./card.json" to validCard)),
            )
            assertRejected(
                "missing root card.json (only subdir)",
                buildZip(listOf("sub/card.json" to validCard)),
            )
            assertRejected(
                "byaf manifest without root card.json",
                buildZip(listOf("manifest.json" to """{"version":1}""".toByteArray(StandardCharsets.UTF_8))),
            )
            assertRejected(
                "entry count overflow",
                buildZip(listOf("card.json" to validCard, "a.txt" to ByteArray(1), "b.txt" to ByteArray(1))),
                maxEntries = 2,
            )
            assertRejected(
                "uncompressed budget overflow on skipped entry",
                buildZip(listOf("card.json" to validCard, "blob.bin" to ByteArray(2048))),
                maxUncompressed = 1024L,
            )
        } finally {
            rootTmp.deleteRecursively()
        }
    }
}
