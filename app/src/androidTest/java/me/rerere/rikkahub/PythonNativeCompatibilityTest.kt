package me.rerere.rikkahub

import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import com.chaquo.python.PyException
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.ai.tools.pythonForTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class PythonNativeCompatibilityTest {
    @Test fun executorReportsUnavailableModulesAndKeepsRunning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val py = runBlocking { pythonForTools(context) }
        val executor = py.getModule("executor")
        fun execute(code: String) = JSONObject(executor.callAttr("execute", code, context.cacheDir.absolutePath).toString())
        val result = execute("import numpy as np\nprint(int(np.sum([2, 3, 4])))")
        if (Os.sysconf(OsConstants._SC_PAGESIZE) >= 16384L) {
            assertTrue(result.optString("error").contains("16 KB"))
        } else {
            assertEquals("9", result.getString("stdout").trim())
        }
        assertEquals("42", execute("print(6 * 7)").getString("stdout").trim())
    }

    @Test fun incompatibleImportsFailSafelyAndStandardLibraryRemainsAvailable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val py = runBlocking { pythonForTools(context) }
        val largePages = Os.sysconf(OsConstants._SC_PAGESIZE) >= 16384L
        for (module in listOf("numpy", "lxml.etree", "PIL._imagingft", "pandas", "cryptography.hazmat.bindings._rust", "regex")) {
            try {
                py.getModule(module)
                check(!largePages) { "Expected compatibility guard for $module" }
            } catch (e: PyException) {
                if (!largePages || e.message?.contains("16 KB") != true) throw e
            }
        }
        assertEquals(6, py.getModule("builtins").callAttr("sum", intArrayOf(1, 2, 3)).toInt())
    }
}
