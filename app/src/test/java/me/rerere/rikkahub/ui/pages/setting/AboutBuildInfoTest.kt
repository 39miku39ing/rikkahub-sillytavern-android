package me.rerere.rikkahub.ui.pages.setting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutBuildInfoTest {
    @Test
    fun glassBuildsShowDistinctTypesWithTheSameInstalledId() {
        for (type in listOf("debug", "glassRelease")) {
            val info = AboutBuildInfo(type, "example.huadeng.debug")
            assertTrue(info.isGlassBuild)
            assertEquals("BuildType: $type\napplicationId: example.huadeng.debug", info.details)
        }
    }

    @Test
    fun releaseShowsActualIdWithoutGlassNotice() {
        val info = AboutBuildInfo("release", "example.huadeng")
        assertFalse(info.isGlassBuild)
        assertEquals("BuildType: release\napplicationId: example.huadeng", info.details)
    }

    @Test
    fun packageSuffixAloneDoesNotIdentifyGlassBuilds() {
        assertFalse(AboutBuildInfo("preview", "example.debug").isGlassBuild)
    }
}
