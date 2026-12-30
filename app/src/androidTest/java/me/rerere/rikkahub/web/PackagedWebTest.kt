package me.rerere.rikkahub.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class PackagedWebTest {
    @Test fun rootServesTheBundledPageAndItsScript() = runBlocking(Dispatchers.IO) {
        val server = startWebServer(port = 0, host = "127.0.0.1") {}.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().single().port
            val root = URL("http://127.0.0.1:$port/")
            fun read(url: URL): String {
                require(url.host == root.host && url.port == port && url.protocol == root.protocol)
                val request = url.openConnection() as HttpURLConnection
                return try {
                    request.instanceFollowRedirects = false
                    request.connectTimeout = 5000
                    request.readTimeout = 10000
                    assertEquals(200, request.responseCode)
                    request.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    request.disconnect()
                }
            }
            val page = read(root)
            assertTrue(page.contains("<html", ignoreCase = true))
            val scripts = Regex("""(?:src|href)="(/assets/[^" ]+\.js)"""").findAll(page).map { it.groupValues[1] }.toSet()
            assertTrue(scripts.any { it.contains("entry.client") })
            scripts.forEach { script ->
                val js = read(URL(root, script))
                assertTrue(script, js.isNotBlank() && !js.trimStart().startsWith("<"))
            }
        } finally {
            server.stop(100, 1000)
        }
    }
}
