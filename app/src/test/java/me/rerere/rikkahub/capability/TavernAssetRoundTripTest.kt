package me.rerere.rikkahub.capability

import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCardAssetOffloader
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCharxImporter
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import me.rerere.rikkahub.utils.CardExporter
import me.rerere.rikkahub.utils.ImageUtils
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TavernAssetRoundTripTest {
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    )

    private fun withDirs(block: (File, File, File) -> Unit) {
        val root = Files.createTempDirectory("card-assets").toFile()
        try {
            block(root.resolve("stage"), root.resolve("assets"), root.resolve("sprites"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun smallMainImagesAreUsableEvenWithoutAnyLargeDataUri() = withDirs { stage, assets, sprites ->
        val uri = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
        val input = listOf("icon", "background").flatMap { type ->
            listOf("alternate", "main").map { name -> TavernAsset(type, name, uri, "png") }
        }
        var icon: ByteArray? = null
        val result = TavernCardAssetOffloader.offloadDataUriAssetsToDirs(
            input, stage, assets, sprites, imageBoundsChecker = { _, _ -> true },
            onMainIconBytes = { bytes, _ -> icon = bytes },
        )
        assertArrayEquals(png, icon)
        assertEquals(listOf(uri, "embedded://assets/main.png", uri, "embedded://assets/main_1.png"),
            result.assets.map { it.uri })
        assertArrayEquals(png, assets.resolve("main_1.png").readBytes())
    }

    @Test fun charxUserIconIsNeverInferredAsCharacterAndMissingMediaIsReported() = withDirs { stage, assets, sprites ->
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, payload) in listOf("card.json" to "{}".toByteArray(),
                "assets/icon/images/main.png" to png, "assets/icon/images/portrait.png" to png)) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(payload)
                zip.closeEntry()
            }
        }
        val extracted = TavernCharxImporter.extractCharxToStage(bytes.toByteArray().inputStream(), stage,
            imageBoundsChecker = { _, _ -> true })
        val result = TavernCharxImporter.commitCharxAssetsToDirs(extracted, listOf(
            TavernAsset("user_icon", "user", "embeded://assets/icon/images/main.png", "png"),
            TavernAsset("audio", "theme", "embeded://assets/theme.ogg", "ogg"),
        ), assets, sprites)
        assertEquals("portrait.png", result.mainIconFile?.name)
        assertEquals("embedded://assets/portrait.png", result.assets.single { it.type == "icon" }.uri)
        assertEquals(listOf("assets/theme.ogg"), result.skippedAssets)
    }

    @Test fun missingCharxPathsAreReportedAndSurvivorsRoundTripThroughJsonAndPng() = withDirs { stage, assets, sprites ->
        val inline = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
        val json = """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"test","assets":[
            {"type":"icon","name":"main","uri":"./assets/lost%20icon.png?v=2"},
            {"type":"background","name":"scene","uri":"assets/scene.png"},
            {"type":"audio","name":"song","uri":"embedded://audio/song.ogg"},
            {"type":"other","name":"unsafe","uri":"../outside.png"},
            {"type":"other","name":"local","uri":"./assets/photo.png"},
            {"type":"other","name":"remote","uri":"https://example.org/a.png"},
            {"type":"other","name":"inline","uri":"$inline"},
            {"type":"other","name":"default","uri":"ccdefault:"}
        ]}}"""
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, payload) in listOf("card.json" to json.toByteArray(), "assets/photo.png" to png, "icon/main.png" to png)) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(payload)
                zip.closeEntry()
            }
        }
        val extracted = TavernCharxImporter.extractCharxToStage(
            bytes.toByteArray().inputStream(), stage, imageBoundsChecker = { _, _ -> true },
        )
        val imported = parseTavernCardJson(extracted.cardJson).first
        val data = imported.tavernData!!
        val result = TavernCharxImporter.commitCharxAssetsToDirs(extracted, data.assets, assets, sprites)
        assertEquals(listOf("assets/lost icon.png", "assets/scene.png", "audio/song.ogg", "../outside.png"), result.skippedAssets)
        assertFalse(result.hasExplicitBackground)
        val exported = CardExporter.buildV3CardJsonFromDir(imported.copy(tavernData = data.copy(assets = result.assets)), assets)
        val embedded = ImageUtils.extractTavernCharacterJsonFromBytes(CardExporter.replaceCardChunks(png, exported)).getOrThrow()
        for (payload in listOf(exported, embedded)) {
            val restored = parseTavernCardJson(payload).first.tavernData!!.assets
            assertEquals(listOf("local", "remote", "inline", "default", "main"), restored.map { it.name })
            assertEquals(listOf(inline, "https://example.org/a.png", inline, "ccdefault:", inline), restored.map { it.uri })
        }
    }

    @Test fun duplicateMediaInUnknownExtensionsSurvivesV3Export() {
        val bytes = ByteArray(52000) { it.toByte() }
        val uri = "data:application/octet-stream;base64," + Base64.getEncoder().encodeToString(bytes)
        val raw = """{"vendor":{"items":[true,42,"$uri"]}}"""
        val source = Assistant(tavernData = TavernCharacterData(name = "test", extensionsRaw = raw,
            extensions = mapOf("vendor" to Json.parseToJsonElement(raw).jsonObject.getValue("vendor").toString())))
        val slim = TavernCardAssetOffloader.slimDuplicateAssistantExtensions(source,
            setOf(TavernCardAssetOffloader.sha256Hex(bytes)))
        assertFalse(slim.tavernData!!.extensions.getValue("vendor").contains(uri))
        val data = Json.parseToJsonElement(CardExporter.buildV3CardJson(slim)).jsonObject.getValue("data").jsonObject
        assertEquals(Json.parseToJsonElement(raw), data["extensions"])
    }

    private fun card(assets: List<TavernAsset>) = Assistant(tavernData = TavernCharacterData(name = "test", assets = assets))

    @Test fun missingAudioNeverUsesAnImageWithTheSameStem() = withDirs { _, assets, _ ->
        assets.mkdirs()
        assets.resolve("joy.png").writeBytes(png)
        for (prefix in listOf("embeded://assets/", "embedded://assets/", "assets/")) {
            val missing = TavernAsset("audio", "joy", "${prefix}joy.mp3", "mp3")
            assertThrows(IllegalStateException::class.java) {
                CardExporter.buildV3CardJsonFromDir(card(listOf(missing)), assets)
            }
        }
        val audio = byteArrayOf(73, 68, 51, 1, 2, 3)
        assets.resolve("joy#%20.mp3").writeBytes(audio)
        val exact = TavernAsset("audio", "joy", "embedded://assets/joy#%20.mp3", "mp3")
        val json = CardExporter.buildV3CardJsonFromDir(card(listOf(exact)), assets)
        assertEquals("data:audio/mpeg;base64," + Base64.getEncoder().encodeToString(audio),
            parseTavernCardJson(json).first.tavernData!!.assets.single().uri)
    }

    @Test fun inferredSpriteSurvivesCharxToJsonAndBackWithoutDuplicatingDeclaredSprites() = withDirs { stage, assets, sprites ->
        stage.mkdirs()
        val staged = listOf("joy", "anger").map { name ->
            val file = stage.resolve("$name.png").apply { writeBytes(png) }
            TavernCharxImporter.StagedCharxAsset("assets/emotions/$name.png", file, "png", file.length(), true)
        }
        val extracted = TavernCharxImporter.ExtractedCharx("{}", staged, emptyList(), stage)
        val declared = TavernAsset("emotion", "anger", "embeded://assets/emotions/anger.png", "png")
        val committed = TavernCharxImporter.commitCharxAssetsToDirs(extracted, listOf(declared), assets, sprites)
        val json = CardExporter.buildV3CardJsonFromDir(card(committed.assets), assets)
        val restored = parseTavernCardJson(json).first.tavernData!!.assets
        assertEquals(listOf("anger", "joy"), restored.map { it.name })
        val newSprites = sprites.resolve("restored")
        TavernCardAssetOffloader.offloadDataUriAssetsToDirs(restored, stage, assets.resolve("restored"), newSprites,
            imageBoundsChecker = { _, _ -> true })
        assertArrayEquals(png, newSprites.resolve("joy.png").readBytes())
    }

    @Test fun exportCountsSmallMainImagesAfterLocalBackfill() = withDirs { _, assets, _ ->
        assets.mkdirs()
        assets.resolve("main.png").writeBytes(png)
        val tiny = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
        val large = "data:application/octet-stream;base64," + Base64.getEncoder().encodeToString(ByteArray(4096))
        val others = List(63) { TavernAsset("other", "asset$it", large, "bin") }
        val images = listOf(TavernAsset("icon", "alternate", tiny, "png"),
            TavernAsset("icon", "main", "embedded://assets/main.png", "png"))
        val atLimit = others + images
        val json = CardExporter.buildV3CardJsonFromDir(card(atLimit), assets)
        val parsed = parseTavernCardJson(json).first.tavernData!!.assets
        val plan = TavernCardAssetOffloader.InlineAssetPlan(parsed)
        assertEquals(64, parsed.indices.count { plan.needsFile(it) })
        assertThrows(IllegalArgumentException::class.java) {
            CardExporter.buildV3CardJsonFromDir(card(atLimit + TavernAsset("background", "main", tiny, "png")), assets)
        }
    }

    @Test fun embeddedEntriesUseSillyTavernArrayAndRetainUniqueIds() {
        val book = TavernEmbeddedBook(entries = listOf(TavernBookEntry(id = 0),
            TavernBookEntry(id = 0, disable = true), TavernBookEntry(id = 1)))
        val json = CardExporter.buildV3CardJson(Assistant(tavernData = TavernCharacterData(name = "test", embeddedBook = book)))
        val data = Json.parseToJsonElement(json).jsonObject.getValue("data").jsonObject
        val embedded = data.getValue("character_book").jsonObject
        assertEquals(JsonObject(emptyMap()), data["extensions"])
        assertEquals(JsonObject(emptyMap()), embedded["extensions"])
        val entries = embedded.getValue("entries").jsonArray
        assertEquals(listOf(0, 2, 1), entries.map { it.jsonObject.getValue("id").jsonPrimitive.int })
        assertEquals(listOf(true, false, true), entries.map { it.jsonObject.getValue("enabled").jsonPrimitive.boolean })
    }
}
