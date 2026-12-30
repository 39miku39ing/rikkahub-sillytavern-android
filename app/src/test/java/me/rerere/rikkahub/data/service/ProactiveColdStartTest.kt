package me.rerere.rikkahub.data.service

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source wiring check: both Android entry points must wait for the real settings. */
class ProactiveColdStartTest {
    private fun checkEntry(file: String, entry: String) {
        val path = "src/main/java/me/rerere/rikkahub/data/service/$file.kt"
        val source = listOf(File(path), File("app/$path")).first { it.isFile }.readText()
        val body = source.substringAfter(entry, "")
        val load = body.indexOf("settingsStore.awaitLoaded()")
        assertTrue(file, load >= 0 && load < body.indexOf("proactiveSetting.enabled"))
        assertFalse(file, body.contains("settingsStore.settingsFlow.first()"))
    }

    @Test fun workerWaitsForSettings() = checkEntry("ProactiveMessageWorker", "override suspend fun doWork()")
    @Test fun bootReceiverWaitsForSettings() = checkEntry("ProactiveMessageService", "Intent.ACTION_BOOT_COMPLETED")
}
