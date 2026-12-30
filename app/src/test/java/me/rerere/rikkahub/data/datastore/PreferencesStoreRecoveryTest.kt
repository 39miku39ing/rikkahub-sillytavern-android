package me.rerere.rikkahub.data.datastore

import androidx.datastore.core.CorruptionException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreferencesStoreRecoveryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `reset requires a complete copy and never overwrites earlier copies`() {
        val file = folder.newFile("settings.preferences_pb")
        val original = byteArrayOf(0, -1, 7, 12)
        file.writeBytes(original)
        repeat(2) {
            assertTrue(recoverCorruptSettings(file, CorruptionException("test")).asMap().isEmpty())
        }
        val copies = folder.root.listFiles()!!.filter { it.name.startsWith("${file.name}.corrupt-") }
        assertTrue(copies.size == 2)
        copies.forEach { assertArrayEquals(original, it.readBytes()) }
        assertArrayEquals(original, file.readBytes())
    }

    @Test
    fun `failed copy propagates corruption instead of returning empty settings`() {
        val unreadable = folder.newFolder("settings.preferences_pb")
        val failure = CorruptionException("test")
        try {
            recoverCorruptSettings(unreadable, failure)
            fail("Reset must not proceed without a recovery copy")
        } catch (e: CorruptionException) {
            assertSame(failure, e)
        }
        assertTrue(unreadable.isDirectory)
        assertTrue(folder.root.listFiles()!!.size == 1)
    }
}
