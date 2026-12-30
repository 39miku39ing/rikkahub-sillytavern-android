package me.rerere.rikkahub.data.datastore

import me.rerere.search.SearchServiceOptions
import kotlin.uuid.Uuid

// The stored selection is an index. Resolve it against the old list before changing either field.
private fun Settings.withSearchServices(services: List<SearchServiceOptions>): Settings {
    val selectedId = searchServices.getOrNull(searchServiceSelected)?.id
    val newIndex = services.indexOfFirst { it.id == selectedId }
    return copy(
        searchServices = services,
        // When the selected service was removed, use its successor or the previous last item.
        searchServiceSelected = if (newIndex >= 0) newIndex else searchServiceSelected.coerceIn(0, services.lastIndex),
    )
}

internal fun Settings.addSearchService(options: SearchServiceOptions): Settings =
    withSearchServices(listOf(options) + searchServices)

internal fun Settings.removeSearchService(id: Uuid): Settings {
    val remaining = searchServices.filterNot { it.id == id }
    if (remaining.isEmpty() || remaining.size == searchServices.size) return this
    return withSearchServices(remaining)
}

internal fun Settings.moveSearchService(fromId: Uuid, toId: Uuid): Settings {
    val from = searchServices.indexOfFirst { it.id == fromId }
    val to = searchServices.indexOfFirst { it.id == toId }
    if (from < 0 || to < 0 || from == to) return this
    return withSearchServices(searchServices.toMutableList().apply { add(to, removeAt(from)) })
}

internal fun Settings.updateSearchService(options: SearchServiceOptions): Settings {
    val index = searchServices.indexOfFirst { it.id == options.id }
    if (index < 0) return this
    return withSearchServices(searchServices.toMutableList().apply { this[index] = options })
}
