package me.rerere.rikkahub.ui.pages.onboarding

import me.rerere.ai.provider.ProviderSetting
import kotlin.uuid.Uuid

/** Retry within one onboarding session updates the draft; a new session never replaces a saved provider. */
internal class CustomProviderDrafts {
    private val ids = mutableMapOf<Pair<String, String>, Uuid>()

    fun identify(candidate: ProviderSetting.OpenAI): ProviderSetting.OpenAI {
        val key = candidate.name.trim() to candidate.baseUrl.trim().trimEnd('/')
        return candidate.copy(id = ids.getOrPut(key) { Uuid.random() })
    }
}
