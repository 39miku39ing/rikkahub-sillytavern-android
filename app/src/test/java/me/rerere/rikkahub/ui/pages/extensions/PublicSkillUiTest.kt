package me.rerere.rikkahub.ui.pages.extensions

import java.io.File
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.countExtensions
import me.rerere.rikkahub.data.model.selectPrompts
import me.rerere.rikkahub.data.skills.listPublicSkills
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PublicSkillUiTest {
    @get:Rule val temp = TemporaryFolder()

    private fun source(path: String): String {
        val file = File("src/main/java/me/rerere/rikkahub/ui/$path.kt")
        return (if (file.isFile) file else File("app", file.path)).readText()
    }

    @Test
    fun `extension badge counts only the enabled version of a public skill`() {
        val root = temp.newFolder("Rikkahub", "skills")
        val document = root.resolve("shared/SKILL.md")
        document.parentFile!!.mkdirs()
        document.writeText("---\nname: shared\ndescription: test\n---\noriginal")
        val skill = listPublicSkills(root).single()
        fun badge(key: String): Int {
            val assistant = Assistant(enabledSkills = setOf(key))
            val keys = listPublicSkills(root).mapTo(mutableSetOf()) { it.enableKey }
            return assistant.selectPrompts(emptyList(), emptyList()).countExtensions(assistant, emptyList(), keys).total
        }
        assertEquals(1, badge(skill.enableKey))
        assertEquals(0, badge(skill.name))
        document.appendText(" changed")
        assertEquals(0, badge(skill.enableKey))
        assertEquals(1, badge(listPublicSkills(root).single().enableKey))
        assertTrue(source("components/ai/FilesPicker").contains("skillManager.listSkills().mapTo(mutableSetOf()) { it.enableKey }"))
    }

    @Test
    fun `detail observes metadata from the IO load without scanning on recomposition`() {
        val vm = source("pages/extensions/SkillDetailVM")
        val load = vm.substringAfter("fun loadFiles()").substringBefore("fun refreshSourceStatus()")
        assertFalse(vm.contains("skillManager.listSkills()"))
        assertTrue(vm.contains("val currentSkill = _currentSkill.asStateFlow()"))
        assertTrue(load.substringAfter("launch(Dispatchers.IO)", "").contains("skillManager.findSkill("))
        assertTrue(load.substringAfter("skillManager.findSkill(", "").contains("_currentSkill.value = skill"))
        assertTrue(source("pages/extensions/SkillDetailPage").contains("vm.currentSkill.collectAsStateWithLifecycle()"))
    }
}
