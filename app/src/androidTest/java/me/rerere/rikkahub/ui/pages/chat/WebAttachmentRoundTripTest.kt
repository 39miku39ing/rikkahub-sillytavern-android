package me.rerere.rikkahub.ui.pages.chat

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.localFileOrNull
import me.rerere.ui.webview.WEB_VIEW_BASE_URL
import me.rerere.ui.webview.WebViewLocalAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class WebAttachmentRoundTripTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun firstSerializationAndNativeActionsKeepLiteralPercentEscapes() {
        val dir = context.filesDir.resolve("web-test-${UUID.randomUUID()}")
        check(dir.mkdir())
        try {
            val file = dir.resolve("图%20片 #1.png").apply { writeText("literal") }
            dir.resolve("图 片 #1.png").writeText("space")
            val source = Uri.fromFile(file).toString()
            WebViewLocalAssets.registerFilesDir(context.filesDir)
            val url = source.toWebImageUrl()
            assertTrue(url.startsWith("$WEB_VIEW_BASE_URL/local-files/"))
            assertTrue(url.contains("%2520"))
            assertEquals(url, file.absolutePath.toWebImageUrl())
            val response = requireNotNull(WebViewLocalAssets.intercept(context, Uri.parse(url)))
            assertEquals("literal", response.data.bufferedReader().use { it.readText() })

            val images = listOf(UIMessage.user("").copy(parts = listOf(UIMessagePart.Image(source))))
            val docs = listOf(UIMessage.user("").copy(parts = listOf(
                UIMessagePart.Document(file.absolutePath, file.name, "image/png"),
            )))
            val preview = requireNotNull(resolveWebAttachment(context, images, url, image = true))
            assertEquals(file.canonicalFile, localFileOrNull(preview.uri))
            val document = requireNotNull(resolveWebAttachment(context, docs, url, image = false))
            assertEquals(preview.uri, document.uri)
            assertEquals("image/png", document.mime)
            assertNull(resolveWebAttachment(context, docs, url, image = true))
            assertNull(resolveWebAttachment(context, images, url, image = false))
            assertNull(resolveWebAttachment(context, emptyList(), url, image = true))
            assertNull(resolveWebAttachment(context, images, url.replace("https:", "http:"), true))
            assertNull(resolveWebAttachment(context, images, url.replace("rikkahub.local", "other.invalid"), true))
            assertNull(WebViewLocalAssets.toLocalFileUrl(context, dir.absolutePath))
            assertTrue(file.delete())
            assertNull(WebViewLocalAssets.intercept(context, Uri.parse(url)))
            assertNull(resolveWebAttachment(context, images, url, image = true))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun outsideFilesDirRemainsUnavailable() {
        val file = java.io.File.createTempFile("web-test-", ".png", context.cacheDir)
        try {
            val uri = Uri.parse("$WEB_VIEW_BASE_URL/local-files/../cache/${file.name}")
            assertNull(WebViewLocalAssets.toLocalFileUrl(context, file.absolutePath))
            assertNull(WebViewLocalAssets.resolveLocalFile(context, uri))
            assertNull(WebViewLocalAssets.intercept(context, uri))
        } finally {
            file.delete()
        }
    }
}
