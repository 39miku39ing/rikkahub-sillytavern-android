package me.rerere.rikkahub.ui.pages.memory

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CompletableDeferred
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.db.dao.MemoryDAO
import me.rerere.rikkahub.data.db.entity.MemoryFileEntity
import me.rerere.rikkahub.data.model.MemoryFile
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.ui.toast.rememberToasterState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class MemoryFileEditorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var exits = 0
    private val releaseWrite = CompletableDeferred<Unit>()
    private var saved: MemoryFileEntity? = null
    private val storage = object : MemoryDAO by NoStorage {
        override suspend fun getFile(assistantId: String, path: String) = saved?.takeIf { it.path == path }

        override suspend fun upsertFile(file: MemoryFileEntity) {
            releaseWrite.await()
            saved = file
        }
    }
    private val dependencies = koinApplication {
        modules(module {
            factory { MemoryFileVM("synthetic-e05", null, MemoryRepository(storage)) }
        })
    }

    @Before
    fun openNewFile() {
        val navigator = Navigator(mutableListOf()) { exits++ }
        val display = DisplaySetting(materialMode = DisplayMaterialMode.FLAT)
        compose.setContent {
            KoinIsolatedContext(dependencies) {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalDisplaySettings provides display,
                        LocalMaterialMode provides display.materialMode,
                        LocalNavController provides navigator,
                        LocalToaster provides rememberToasterState(),
                    ) {
                        MemoryFilePage(memoryId = "synthetic-e05", path = null)
                    }
                }
            }
        }
        // 新建表单依次为路径、标题、摘要、待添加别名、正文。
        fields.assertCountEquals(5)
    }

    @After
    fun closeDependencies() = dependencies.close()

    private val fields get() = compose.onAllNodes(hasSetTextAction())
    private val save get() = compose.onNodeWithText(compose.activity.getString(R.string.assistant_page_save))

    @Test
    fun typingDuringCreateKeepsLaterDraftVisibleAndAllowsSecondSave() {
        fields[0].performTextReplacement("/synthetic.md")
        fields[4].performTextReplacement("first")
        save.performClick()
        save.assertIsNotEnabled()
        fields[4].performTextReplacement("later")
        fields[3].performTextReplacement("pending")
        compose.runOnIdle { releaseWrite.complete(Unit) }
        save.assertIsEnabled()
        assertEquals("later", editableText(4))
        assertEquals("pending", editableText(3))
        compose.runOnIdle {
            assertEquals(0, exits)
            val file = requireNotNull(saved).let { MemoryFile(it.path, it.content, it.updatedAt) }
            assertEquals("first", file.body.trim())
            assertEquals(emptyList<String>(), file.aliases)
        }
        save.performClick()
        compose.runOnIdle {
            assertEquals(1, exits)
            val file = requireNotNull(saved).let { MemoryFile(it.path, it.content, it.updatedAt) }
            assertEquals("later", file.body.trim())
            assertEquals(listOf("pending"), file.aliases)
        }
    }

    @Test
    fun oneByteOverLimitKeepsDraftUntilReducedToExactly48KiB() {
        val path = "/synthetic.md"
        val file = MemoryFile(path, "", 0)
        // 用非空正文计算前置元数据和换行的开销。
        val overhead = file.contentWith("", "", emptyList(), "a").encodeToByteArray().size - 1
        val budget = 48 * 1024 - overhead
        val full = "中".repeat(budget / 3) + "a".repeat(budget % 3)
        val oversized = "$full!"
        fields[0].performTextReplacement(path)
        save.assertIsEnabled()
        fields[4].performTextReplacement(oversized)
        save.assertIsNotEnabled()
        val warning = compose.onNodeWithText("超过 48 KiB，请缩减内容后再保存。", substring = true)
        warning.assertIsDisplayed()

        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithText("放弃未保存的修改？").assertIsDisplayed()
        compose.onNodeWithText("继续编辑").performClick()
        compose.runOnIdle { assertEquals(0, exits) }
        assertEquals(path, editableText(0))
        assertEquals(oversized, editableText(4))
        save.assertIsNotEnabled()

        fields[4].performTextReplacement(full)
        warning.assertDoesNotExist()
        compose.onNodeWithText("文件 49152 字节", substring = true).assertIsDisplayed()
        save.assertIsEnabled()
    }

    @Test
    fun pendingAliasAloneRequiresExplicitDiscardOnSystemBack() {
        fields[3].performTextReplacement("临时别名")
        save.assertIsNotEnabled()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("继续编辑").performClick()
        assertEquals("临时别名", editableText(3))
        compose.runOnIdle {
            assertEquals(0, exits)
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithText("放弃修改").performClick()
        compose.runOnIdle { assertEquals(1, exits) }
    }

    private fun editableText(index: Int) =
        fields[index].fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private object NoStorage : MemoryDAO {
        override fun getFilesOfAssistantFlow(assistantId: String): Nothing = error("Unexpected observation")
        override suspend fun getFilesOfAssistant(assistantId: String): Nothing = error("Unexpected read")
        override suspend fun getFile(assistantId: String, path: String): Nothing = error("Unexpected read")
        override suspend fun upsertFile(file: MemoryFileEntity): Nothing = error("Unexpected write")
        override suspend fun upsertFiles(files: List<MemoryFileEntity>): Nothing = error("Unexpected write")
        override suspend fun deleteFile(assistantId: String, path: String): Nothing = error("Unexpected delete")
        override suspend fun deleteFilesOfAssistant(assistantId: String): Nothing = error("Unexpected delete")
    }
}
