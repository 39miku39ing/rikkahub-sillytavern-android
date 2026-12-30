package me.rerere.rikkahub.data.skills

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PublicSkillsTest {
    @get:Rule val temp = TemporaryFolder()

    private fun install(folder: String, name: String): File {
        val dir = temp.newFolder(folder)
        dir.resolve("SKILL.md").writeText(
            "---\nname: $name\ndescription: test\ntriggers: [always]\nuser-invocable: true\n---\n$folder"
        )
        return dir
    }

    @Test
    fun `missing denied hidden and malformed entries are ignored`() {
        assertTrue(listPublicSkills(null).isEmpty())
        assertTrue(listPublicSkills(temp.root.resolve("missing")).isEmpty())
        val denied = object : File(temp.root.path) {
            override fun canRead(): Boolean = throw SecurityException()
        }
        assertTrue(listPublicSkills(denied).isEmpty())
        install(".staging", "hidden")
        temp.newFolder("broken").resolve("SKILL.md").writeText("no metadata")
        temp.newFolder("empty")
        assertTrue(listPublicSkills(temp.root).isEmpty())
    }

    @Test
    fun `oversized or non UTF8 shared files do not hide a valid sibling`() {
        val valid = install("ok", "readable")
        install("large", "oversized").resolve("SKILL.md").appendText("x".repeat(1_048_576))
        install("bad", "binary").resolve("SKILL.md").appendBytes(byteArrayOf(0xFF.toByte()))
        assertEquals(valid, listPublicSkills(temp.root).single().skillDir)
    }

    @Test
    fun `public documents are passive and edits require fresh authorization`() {
        val dir = install("folder", "Display Name")
        dir.resolve("commands").mkdir()
        dir.resolve("commands/run.md").writeText("run")
        val skill = listPublicSkills(temp.root).single()
        assertEquals("Display Name", skill.name)
        assertTrue(skill.triggers.isEmpty() && skill.commands.isEmpty() && !skill.userInvocable)
        assertNotEquals(skill.name, skill.enableKey)
        assertEquals("folder", SkillFrontmatterParser.extractBody(skill.readContent()!!))
        skill.skillFile.appendText("changed")
        assertNull(skill.readContent())
        assertNotEquals(skill.enableKey, listPublicSkills(temp.root).single().enableKey)
    }

    @Test
    fun `same names use installed then builtin then stable public directory order`() {
        val second = install("z", "shared")
        val first = install("a", "shared")
        val local = SkillMetadata("shared", "app", skillDir = File("local"))
        val builtin = local.copy(skillDir = File("builtin"), builtin = true)
        fun winner(app: List<SkillMetadata>, builtins: List<SkillMetadata>) =
            mergeWithBuiltinSkills(app, builtins, listPublicSkills(temp.root)).single()
        assertEquals(local, winner(listOf(local), listOf(builtin)))
        assertEquals(builtin, winner(emptyList(), listOf(builtin)))
        val selected = winner(emptyList(), emptyList())
        assertEquals(first, selected.skillDir)
        assertTrue(deletePublicSkillDir(selected.skillDir))
        assertEquals(second, winner(emptyList(), emptyList()).skillDir)
    }

    @Test
    fun `scan and deletion do not follow links`() {
        val dir = install("real", "test")
        val other = temp.newFolder("other")
        Files.createSymbolicLink(other.resolve("SKILL.md").toPath(), dir.resolve("SKILL.md").toPath())
        Files.createSymbolicLink(dir.resolve("link").toPath(), other.toPath())
        assertEquals(dir, listPublicSkills(temp.root).single().skillDir)
        assertTrue(deletePublicSkillDir(dir))
        assertTrue(other.isDirectory)
    }
}
