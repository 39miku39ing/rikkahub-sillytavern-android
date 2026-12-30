package me.rerere.rikkahub.plugin

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.plugin.loader.PluginLoader
import me.rerere.rikkahub.plugin.manager.refreshRevision
import me.rerere.rikkahub.plugin.scanner.PluginScanner
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class PluginScriptReloadInstrumentedTest {
    @Test
    fun sameManifestExportsNewValuesAfterRefreshAndTargetedWrite() = runBlocking {
        // 不委托给应用 Context，禁止插件意外访问真实偏好设置或文件。
        val isolatedContext = ContextWrapper(null)
        val scanner = PluginScanner(isolatedContext)
        val client = OkHttpClient.Builder()
            .addInterceptor { error("Unexpected plugin network request") }
            .build()
        val loader = PluginLoader(isolatedContext, client)
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val dir = Files.createTempDirectory(cache.toPath(), "plugin-reload-").toFile()
        try {
            val id = "test.synthetic.reload"
            dir.resolve(PluginScanner.MANIFEST_FILE).writeText(
                """{"id":"$id","name":"Probe","description":"","version":"1","author":"test","icon":"","entry":"index.js"}"""
            )
            val entry = dir.resolve("index.js")
            fun writeScript(value: Int) = entry.writeText("exports.probe = function() { return $value; };")
            suspend fun probe() = loader.callExport(id, "probe", JsonObject(emptyMap())).getOrThrow()

            // 只解析指定临时目录；全量扫描会读取公共存储。
            writeScript(1)
            val original = requireNotNull(scanner.loadPluginInfo(dir))
            assertNull(original.loadError)
            loader.loadPlugin(original.copy(fileRevision = 1L)).getOrThrow()
            assertEquals(JsonPrimitive(1), probe())

            suspend fun verifyChange(value: Int, forceAll: Boolean, changedId: String?) {
                val previous = requireNotNull(loader.getLoadedPlugin(id)).info
                writeScript(value)
                assertEquals(JsonPrimitive(value - 1), probe())
                val scanned = requireNotNull(scanner.loadPluginInfo(dir))
                assertEquals(original, scanned)
                val next = previous.fileRevision + 1
                val revision = scanned.refreshRevision(previous, next, forceAll, changedId)
                assertEquals(next, revision)
                loader.reloadPlugin(scanned.copy(fileRevision = revision)).getOrThrow()
                assertEquals(JsonPrimitive(value), probe())
            }

            verifyChange(2, forceAll = true, changedId = null)
            verifyChange(3, forceAll = false, changedId = id)
        } finally {
            try {
                loader.unloadAll()
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
