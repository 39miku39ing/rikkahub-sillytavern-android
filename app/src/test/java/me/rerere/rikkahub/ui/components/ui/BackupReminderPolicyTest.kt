package me.rerere.rikkahub.ui.components.ui

import me.rerere.rikkahub.data.datastore.BackupReminderConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class BackupReminderPolicyTest {
    private val config = BackupReminderConfig(enabled = true, intervalDays = 3, lastBackupTime = 1000L)
    private val dueAt = config.lastBackupTime + TimeUnit.DAYS.toMillis(3)

    @Test
    fun bothWaitForConfiguredInterval() {
        assertFalse(config.isBackupDue(dueAt - 1))
        assertFalse(config.shouldShowLaunchReminder(15, false, dueAt - 1))
        assertTrue(config.isBackupDue(dueAt))
        assertTrue(config.shouldShowLaunchReminder(15, false, dueAt))
        val backedUp = config.copy(lastBackupTime = dueAt)
        assertFalse(backedUp.isBackupDue(dueAt))
        assertFalse(backedUp.shouldShowLaunchReminder(15, false, dueAt))
    }

    @Test
    fun disablingRemindersSuppressesBothEvenWithoutBackup() {
        val disabled = config.copy(enabled = false, lastBackupTime = 0L)
        assertFalse(disabled.isBackupDue(dueAt))
        assertFalse(disabled.shouldShowLaunchReminder(30, false, dueAt))
    }

    @Test
    fun launchFrequencyAndOptOutOnlyRestrictDialog() {
        val never = config.copy(lastBackupTime = 0L)
        assertTrue(never.isBackupDue(1000L))
        assertFalse(never.shouldShowLaunchReminder(0, false, 1000L))
        assertFalse(never.shouldShowLaunchReminder(14, false, 1000L))
        assertTrue(never.shouldShowLaunchReminder(30, false, 1000L))
        assertFalse(never.shouldShowLaunchReminder(30, true, 1000L))
    }
}
