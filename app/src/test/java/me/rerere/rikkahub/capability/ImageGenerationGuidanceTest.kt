package me.rerere.rikkahub.capability

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ImageGenerationGuidanceTest {
    @Test
    fun `chat and media directions match the visible settings labels`() {
        val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for (locale in listOf("values", "values-zh")) {
            val nodes = parser.parse(res.resolve("$locale/strings.xml")).getElementsByTagName("string")
            val strings = (0 until nodes.length).associate { index ->
                val node = nodes.item(index) as Element
                node.getAttribute("name") to node.textContent
            }
            val chatPath = listOf(
                "setting_page_default_model",
                "setting_model_page_tab_model",
                "setting_model_page_image_model",
            ).joinToString(" → ") { strings.getValue(it) }
            val mediaPath = listOf("setting_page_media", "setting_media_page_providers")
                .joinToString(" → ") { strings.getValue(it) }
            for ((key, path) in mapOf(
                "setting_media_page_chat_image_hint" to chatPath,
                "local_tool_generate_image_desc" to chatPath,
                "setting_model_page_image_model_desc" to mediaPath,
            )) {
                val hint = strings.getValue(key)
                assertTrue("$locale/$key should mention $path", path in hint)
                assertTrue("$locale/$key should identify Media Creation", strings.getValue("media_creation_title") in hint)
            }
        }
    }
}
