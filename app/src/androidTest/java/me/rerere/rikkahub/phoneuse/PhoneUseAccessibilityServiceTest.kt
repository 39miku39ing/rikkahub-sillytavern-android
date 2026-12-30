package me.rerere.rikkahub.phoneuse

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhoneUseAccessibilityServiceTest {
    @Test
    fun serviceAndToolRequireAndroid11() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val service = context.packageManager.getServiceInfo(
            ComponentName(context, PhoneUseAccessibilityService::class.java),
            PackageManager.MATCH_DISABLED_COMPONENTS,
        )
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        assertEquals(supported, service.enabled)
        assertEquals(supported, PhoneUseManager.isSupported)
        assertEquals(android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE, service.permission)
    }
}
