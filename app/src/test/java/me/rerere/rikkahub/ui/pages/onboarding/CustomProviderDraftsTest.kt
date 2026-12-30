package me.rerere.rikkahub.ui.pages.onboarding

import me.rerere.ai.provider.ProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CustomProviderDraftsTest {
    @Test
    fun retryKeepsDraftAndNewEndpointsOrSessionsAreIndependent() {
        val drafts = CustomProviderDrafts()
        val a = ProviderSetting.OpenAI(name = "A", baseUrl = "https://example.org/v1")
        val first = drafts.identify(a)
        val retry = drafts.identify(a.copy(apiKey = "test", baseUrl = a.baseUrl + "/"))
        assertEquals(first.id, retry.id)
        assertEquals("test", retry.apiKey)
        assertNotEquals(first.id, drafts.identify(a.copy(name = "B")).id)
        assertNotEquals(first.id, drafts.identify(a.copy(baseUrl = "https://example.org/v2")).id)
        assertNotEquals(first.id, CustomProviderDrafts().identify(a).id)
    }
}
