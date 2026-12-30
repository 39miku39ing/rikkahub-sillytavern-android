package me.rerere.rikkahub

import android.content.pm.ShortcutManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StaticShortcutsDeviceTest {
    @Test
    fun manifestShortcutsTargetInstalledPackageAndUseDataRescueAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = checkNotNull(context.getSystemService(ShortcutManager::class.java))
        val shortcuts = manager.manifestShortcuts
        val expectedIds = listOf("camera", "data_rescue", "media_creation", "translator")
        assertEquals(expectedIds, shortcuts.map { it.id }.sorted())

        for (shortcut in shortcuts) {
            assertEquals(
                "Target package for ${shortcut.id}",
                context.packageName,
                shortcut.intent?.component?.packageName,
            )
        }

        val rescue = shortcuts.single { it.id == "data_rescue" }
        assertEquals("me.rerere.rikkahub.action.DATA_RESCUE", rescue.intent?.action)
    }
}
