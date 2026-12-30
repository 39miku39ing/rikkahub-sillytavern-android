package me.rerere.rikkahub.capability

import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCardAssetOffloader
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import me.rerere.rikkahub.utils.CardExporter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TavernInlineAssetLimitTest {
    @get:Rule val root = TemporaryFolder()

    @Test
    fun skippedAssetsAreReportedAndSurvivorsCanBeExportedAgain() {
        val png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        val background = TavernAsset("background", "main", png, "png")
        val sprites = List(TavernCardAssetOffloader.MAX_INLINE_DATA_ASSETS - 1) {
            TavernAsset("emotion", "sprite$it", png, "png")
        }
        val remote = TavernAsset("audio", "theme", "https://example.org/theme.ogg", "ogg")
        val assets = root.newFolder("assets")
        val result = TavernCardAssetOffloader.offloadDataUriAssetsToDirs(
            assets = listOf(
                TavernAsset("emotion", "broken", "data:image/png;base64,!!!", "png"),
                TavernAsset("emotion", "unsafe", "data:image/png;base64,AA==", "png"),
                background,
            ) + sprites + sprites.first().copy(name = "excess") + remote,
            stageDir = root.newFolder("stage"),
            targetCharxDir = assets,
            targetSpriteDir = root.newFolder("sprites"),
            imageBoundsChecker = { bytes, _ -> bytes.size > 1 },
        )

        assertEquals(listOf("broken", "unsafe", "excess"), result.skippedAssets)
        assertEquals(TavernCardAssetOffloader.MAX_INLINE_DATA_ASSETS, assets.listFiles()!!.size)
        val assistant = Assistant(tavernData = TavernCharacterData(name = "test", assets = result.assets))
        val json = CardExporter.buildV3CardJsonFromDir(assistant, assets)
        assertEquals(listOf(background) + sprites + remote, parseTavernCardJson(json).first.tavernData!!.assets)
    }
}
