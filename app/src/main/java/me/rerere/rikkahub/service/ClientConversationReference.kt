package me.rerere.rikkahub.service

import kotlin.uuid.Uuid

// The client's lifetime must encompass initialization, including its temporary reference.
internal inline fun <T> ChatService.withClientReference(id: Uuid, block: () -> T): T =
    withClientReference(id, ::addConversationReference, ::removeConversationReference, block)

internal inline fun <T> withClientReference(
    id: Uuid,
    acquire: (Uuid) -> Unit,
    release: (Uuid) -> Unit,
    block: () -> T,
): T {
    acquire(id)
    try {
        return block()
    } finally {
        release(id)
    }
}
