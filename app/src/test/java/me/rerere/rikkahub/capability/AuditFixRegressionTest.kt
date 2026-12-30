package me.rerere.rikkahub.capability

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.transformers.replaceRegexesForDisplay
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.sync.BackupManager
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCharxImporter
import me.rerere.rikkahub.utils.SimpleCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry

class AuditFixRegressionTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `charx commit handles missing embedded asset before ccdefault primary icon and case-insensitive lookup`() {
        val stageDir = tempFolder.newFolder("stage")
        val targetCharxDir = tempFolder.newFolder("charx")
        val targetSpriteDir = tempFolder.newFolder("sprites")

        val iconBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val iconFile = stageDir.resolve("Main.PNG").apply { writeBytes(iconBytes) }
        val bgFile = stageDir.resolve("Scene_BG.png").apply { writeBytes(iconBytes) }

        val extracted = TavernCharxImporter.ExtractedCharx(
            cardJson = "{}",
            stageDir = stageDir,
            stagedAssets = listOf(
                TavernCharxImporter.StagedCharxAsset(
                    normalizedPath = "assets/icon/images/Main.PNG",
                    stagedFile = iconFile,
                    ext = "png",
                    sizeBytes = iconBytes.size.toLong(),
                    isImage = true,
                ),
                TavernCharxImporter.StagedCharxAsset(
                    normalizedPath = "assets/other/images/Scene_BG.png",
                    stagedFile = bgFile,
                    ext = "png",
                    sizeBytes = iconBytes.size.toLong(),
                    isImage = true,
                ),
            ),
            skippedAssets = emptyList(),
        )

        // Missing embedded asset appears BEFORE the ccdefault: icon, shrinking updatedAssets relative to cardAssets
        val cardAssets = listOf(
            TavernAsset(type = "emotion", name = "missing", uri = "embeded://assets/emotion/ghost.png", ext = "png"),
            TavernAsset(type = "background", name = "bg", uri = "embeded://assets/other/images/scene_bg.png", ext = "png"),
            TavernAsset(type = "icon", name = "main", uri = "ccdefault:", ext = "png"),
        )

        val result = TavernCharxImporter.commitCharxAssetsToDirs(
            extracted = extracted,
            cardAssets = cardAssets,
            targetCharxDir = targetCharxDir,
            targetSpriteDir = targetSpriteDir,
        )

        // Missing asset dropped, case-insensitive bg resolved, and ccdefault icon resolved without IndexOutOfBoundsException
        assertEquals(2, result.assets.size)
        val resolvedBg = result.assets.first { it.type == "background" }
        assertTrue(resolvedBg.uri.startsWith("embedded://"))
        val resolvedIcon = result.assets.first { it.type == "icon" }
        assertTrue(resolvedIcon.uri.startsWith("embedded://"))
        assertFalse(resolvedIcon.uri.equals("ccdefault:", ignoreCase = true))
        assertTrue(result.skippedAssets.any { it.contains("ghost.png") })
    }

    @Test
    fun `backup restore budget enforces actual decompressed bytes even when zip entry size is unknown`() {
        val budget = BackupManager.BackupRestoreBudget(
            maxEntries = 10,
            maxEntryBytes = 1024L,
            maxTotalBytes = 1500L,
        )
        val entry = ZipEntry("upload/spoofed.bin") // entry.size == -1L
        budget.consume(entry)
        try {
            budget.copyWithLimit(
                entryName = entry.name,
                input = ByteArrayInputStream(ByteArray(2048)),
                output = ByteArrayOutputStream(),
            )
            fail("Expected BackupRestoreBudget to reject oversized stream with unknown zip header size")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("too large"))
        }
    }

    @Test
    fun `simple cache enforces maxSize cap`() {
        val cache = SimpleCache<Int, String>(
            expireAfterWriteMillis = TimeUnit.HOURS.toMillis(1),
            maxSize = 4,
        )
        for (i in 1..10) {
            cache.put(i, "v$i")
        }
        assertTrue(cache.size() <= 4)
        assertEquals("v10", cache.getIfPresent(10))
        assertNull(cache.getIfPresent(1))
    }

    @Test
    fun `skipLastAssistant preserves exact depth for historical messages while leaving streaming tail untouched`() {
        val depthZeroOnlyRule = AssistantRegex(
            id = kotlin.uuid.Uuid.random(),
            name = "only-latest",
            enabled = true,
            visualOnly = true,
            affectingScope = setOf(AssistantAffectScope.ASSISTANT),
            findRegex = "TAG",
            replaceString = "LATEST_RENDERED",
            minDepth = 0,
            maxDepth = 1,
        )
        val historyRule = AssistantRegex(
            id = kotlin.uuid.Uuid.random(),
            name = "all-history",
            enabled = true,
            visualOnly = true,
            affectingScope = setOf(AssistantAffectScope.ASSISTANT),
            findRegex = "HIST",
            replaceString = "HIST_RENDERED",
        )
        val assistant = Assistant(regexes = listOf(depthZeroOnlyRule, historyRule))
        val messages = listOf(
            UIMessage.user("hi"),
            UIMessage.assistant("old HIST TAG"),
            UIMessage.user("next"),
            UIMessage.assistant("streaming HIST TAG"),
        )

        val result = messages.replaceRegexesForDisplay(
            assistant = assistant,
            conversationId = kotlin.uuid.Uuid.random(),
            visual = true,
            skipLastAssistant = true,
        )

        // Historical assistant message (index 1 of 4 -> depth = 3) gets all-history rule, NOT depth<=1 rule
        assertEquals("old HIST_RENDERED TAG", result[1].toText())
        // Streaming tail assistant message is left untouched until generation completes
        assertEquals("streaming HIST TAG", result[3].toText())
    }
}
