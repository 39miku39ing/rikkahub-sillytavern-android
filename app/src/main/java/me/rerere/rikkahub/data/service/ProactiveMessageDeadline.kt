package me.rerere.rikkahub.data.service

import java.util.concurrent.TimeUnit

internal object ProactiveMessageDeadline {
    /** 冷启动沿用本轮截止时间。已过期的任务立即补跑；异常远的时间戳按当前设置重建。 */
    fun resolve(now: Long, saved: Long?, maxMinutes: Int, drawMinutes: () -> Int): Long {
        if (saved != null && saved > 0 && saved - now <= TimeUnit.MINUTES.toMillis(maxMinutes.toLong())) {
            return saved
        }
        return now + TimeUnit.MINUTES.toMillis(drawMinutes().toLong())
    }

    fun remainingMillis(deadline: Long, now: Long): Long = (deadline - now).coerceAtLeast(0L)

    /** 重置计时或另一通道已完成后，旧任务不能提前触发新一轮。 */
    fun isDue(deadline: Long?, now: Long): Boolean = deadline != null && deadline <= now
}
