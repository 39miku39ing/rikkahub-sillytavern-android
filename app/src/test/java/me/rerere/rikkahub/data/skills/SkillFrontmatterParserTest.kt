package me.rerere.rikkahub.data.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillFrontmatterParserTest {
    @Test
    fun parsesYamlListTriggersAndBooleanUserInvocable() {
        val raw = """
            ---
            name: yaml-list-skill
            description: Skill with YAML list triggers
            triggers: [magic_yaml_trigger, star_trigger]
            allowed-tools: [bash, read_file]
            user-invocable: true
            disable-model-invocation: false
            ---
            YAML_LIST_SKILL_BODY_MARKER
        """.trimIndent()

        val fm = SkillFrontmatterParser.parse(raw)
        assertEquals(listOf("magic_yaml_trigger", "star_trigger"), fm.getStringList("triggers"))
        assertEquals(listOf("bash", "read_file"), fm.getStringList("allowed-tools"))
        assertEquals(true, fm.getBoolean("user-invocable"))
        assertEquals(false, fm.getBoolean("disable-model-invocation"))
        assertTrue(SkillFrontmatterParser.extractBody(raw).contains("YAML_LIST_SKILL_BODY_MARKER"))
    }

    @Test
    fun parsesCommaSeparatedStringTriggersAndStringBoolean() {
        val raw = """
            ---
            name: string-skill
            description: Skill with string triggers
            triggers: alpha, beta
            user-invocable: "true"
            ---
            BODY
        """.trimIndent()

        val fm = SkillFrontmatterParser.parse(raw)
        assertEquals(listOf("alpha", "beta"), fm.getStringList("triggers"))
        assertEquals(true, fm.getBoolean("user-invocable"))
    }
}
