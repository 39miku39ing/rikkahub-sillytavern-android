package me.rerere.rikkahub.ui.components.ui

import me.rerere.rikkahub.data.datastore.BackupReminderConfig
import java.util.concurrent.TimeUnit

private const val BACKUP_REMINDER_LAUNCH_INTERVAL = 15

internal fun BackupReminderConfig.isBackupDue(now: Long = System.currentTimeMillis()): Boolean =
    enabled && (lastBackupTime == 0L || now - lastBackupTime >= TimeUnit.DAYS.toMillis(intervalDays.toLong()))

internal fun BackupReminderConfig.shouldShowLaunchReminder(
    launchCount: Int,
    disabled: Boolean,
    now: Long = System.currentTimeMillis(),
): Boolean = !disabled && launchCount > 0 && launchCount % BACKUP_REMINDER_LAUNCH_INTERVAL == 0 && isBackupDue(now)
