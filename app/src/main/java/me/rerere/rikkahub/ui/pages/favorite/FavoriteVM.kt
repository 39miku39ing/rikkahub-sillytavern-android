package me.rerere.rikkahub.ui.pages.favorite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.db.entity.FavoriteEntity
import me.rerere.rikkahub.data.model.FavoriteType
import me.rerere.rikkahub.data.repository.FavoriteRepository
import me.rerere.rikkahub.data.repository.NodeFavoriteAdapter
import me.rerere.rikkahub.service.ChatService
import kotlin.uuid.Uuid

data class NodeFavoriteListItem(
    val id: String,
    val refKey: String,
    val conversationId: Uuid,
    val nodeId: Uuid,
    val conversationTitle: String,
    val preview: String,
    val createdAt: Long,
)

class FavoriteVM(
    private val favoriteRepository: FavoriteRepository,
    private val chatService: ChatService,
) : ViewModel() {
    val nodeFavorites = favoriteRepository
        .listByType(FavoriteType.NODE)
        .map { favorites ->
            favorites.mapNotNull { entity ->
                val ref = NodeFavoriteAdapter.decodeRef(entity) ?: return@mapNotNull null
                val meta = NodeFavoriteAdapter.decodeMeta(entity)

                NodeFavoriteListItem(
                    id = entity.id,
                    refKey = entity.refKey,
                    conversationId = ref.conversationId,
                    nodeId = ref.nodeId,
                    conversationTitle = meta?.title.orEmpty(),
                    preview = meta?.previewText ?: "",
                    createdAt = entity.createdAt,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun removeFavorite(refKey: String) {
        val entity = favoriteRepository.getByRefKey(refKey) ?: return
        setFavorite(entity, favorite = false)
    }

    suspend fun getEntityByRefKey(refKey: String): FavoriteEntity? {
        return favoriteRepository.getByRefKey(refKey)
    }

    suspend fun restoreFavorite(entity: FavoriteEntity) = setFavorite(entity, favorite = true)

    private suspend fun setFavorite(entity: FavoriteEntity, favorite: Boolean) {
        val ref = NodeFavoriteAdapter.decodeRef(entity) ?: return
        // Finish both steps if navigation cancels the snackbar coroutine after the Room write.
        withContext(NonCancellable) {
            if (favorite) favoriteRepository.upsert(entity) else favoriteRepository.deleteByRefKey(entity.refKey)
            chatService.syncExistingMessageFavorite(ref.conversationId, ref.nodeId, favorite)
        }
    }
}
