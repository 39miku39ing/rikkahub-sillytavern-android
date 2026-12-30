package me.rerere.rikkahub.ui.pages.favorite

import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.NodeFavoriteTarget
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.FavoriteRepository
import me.rerere.rikkahub.service.ChatService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

class FavoriteVMTest {
    @Test
    fun deletionAndUndoUpdateOnlyTheLiveFavoriteFlagAndPreserveTheOriginalRow() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val chat = KoinJavaComponent.get<ChatService>(ChatService::class.java)
        val name = "favorite-${Uuid.random()}.db"
        val db = AppDatabaseFactory.create(context, name)
        val repository = FavoriteRepository(db.favoriteDao())
        val vm = FavoriteVM(repository, chat)
        val id = Uuid.random()
        chat.addConversationReference(id)
        try {
            val node = UIMessage.user("favorite").toMessageNode().copy(isFavorite = true)
            val original = repository.addNodeFavorite(NodeFavoriteTarget(id, "title", node.id, node))
            val session = checkNotNull(chat.existingSession(id))
            val tail = UIMessage.assistant("streaming draft").toMessageNode()
            session.initialize { Conversation.ofId(id, messages = listOf(node)) }
            session.updateDraftState { it.copy(messageNodes = it.messageNodes + tail) }

            vm.removeFavorite(original.refKey)
            assertNull(vm.getEntityByRefKey(original.refKey))
            assertSame(session, chat.existingSession(id))
            assertEquals(listOf(node.copy(isFavorite = false), tail), session.state.value.messageNodes)

            vm.restoreFavorite(original)
            assertEquals(original, vm.getEntityByRefKey(original.refKey))
            assertEquals(listOf(node, tail), session.state.value.messageNodes)

            val coldId = Uuid.random()
            val cold = repository.addNodeFavorite(NodeFavoriteTarget(coldId, "cold", node.id, node))
            vm.removeFavorite(cold.refKey)
            vm.restoreFavorite(cold)
            assertNull(chat.existingSession(coldId))
        } finally {
            chat.removeConversationReference(id)
            vm.viewModelScope.cancel()
            db.close()
            context.deleteDatabase(name)
        }
    }
}
