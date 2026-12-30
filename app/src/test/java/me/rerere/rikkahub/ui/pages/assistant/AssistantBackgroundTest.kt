package me.rerere.rikkahub.ui.pages.assistant

import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class AssistantBackgroundTest {
    private val background = "file:///files/upload/shared%20image.jpg"
    private val source = Assistant(background = background)
    private val settings = Settings(assistants = listOf(source))

    @Test
    fun removingOrReplacingEitherSharedBackgroundWaitsForLastReference() {
        val clone = settings.withAssistantClone(source.id, Uuid.random()).assistants.last()
        assertEquals(background, clone.background)
        for ((removed, kept) in listOf(clone to source, source to clone)) {
            assertTrue(removed.unreferencedFiles(listOf(kept)).isEmpty())
            val changed = removed.copy(background = "file:///files/upload/new.jpg")
            assertTrue(removed.unreferencedFiles(listOf(kept, changed)).isEmpty())
            assertEquals(listOf(background), kept.unreferencedFiles(listOf(changed)))
        }
    }

    @Test
    fun cloneUsesCurrentSourceAndSkipsDeletedSource() {
        val current = source.copy(background = "file:///files/upload/latest.jpg", avatar = Avatar.Image(background))
        val updated = settings.copy(assistants = listOf(current))
        val clone = updated.withAssistantClone(source.id, Uuid.random()).assistants.last()
        assertEquals(current.background, clone.background)
        assertEquals(Avatar.Dummy, clone.avatar)
        val deleted = settings.copy(assistants = emptyList())
        assertSame(deleted, deleted.withAssistantClone(source.id, Uuid.random()))
    }

    @Test
    fun avatarAndBackgroundReferencesUseResolvedPathsAndIgnoreExternalUris() {
        val other = Assistant(avatar = Avatar.Image("/files/upload/shared image.jpg"))
        assertTrue(source.unreferencedFiles(listOf(other)).isEmpty())
        assertTrue(other.copy(avatar = Avatar.Image(background)).unreferencedFiles(listOf(source)).isEmpty())
        val external = source.copy(background = "content://images/item", avatar = Avatar.Image("https://host/image"))
        assertTrue(external.unreferencedFiles(emptyList()).isEmpty())
    }
}
