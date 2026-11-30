package com.achauhan.sessioncap.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

class UsageReader(context: Context) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    private val event = UsageEvents.Event()

    fun forEach(from: Long, to: Long, block: (UsageEvents.Event) -> Unit) {
        val events = usm.queryEvents(from, to) ?: return
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            block(event)
        }
    }

    fun todayMs(pkg: String, now: Long): Long =
        usageSince(setOf(pkg), Time.todayStart(now), now)[pkg] ?: 0L

    /** Foreground time per package, reconstructed from activity resume/pause and screen-off events. */
    fun usageSince(targets: Set<String>, from: Long, now: Long): Map<String, Long> {
        val totals = HashMap<String, Long>()
        if (targets.isEmpty()) return totals
        var cur: String? = null
        var curClass: String? = null
        var start = 0L
        fun close(t: Long) {
            cur?.let { totals[it] = (totals[it] ?: 0L) + (t - start).coerceAtLeast(0) }
            cur = null
        }
        forEach(from, now) { e ->
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (e.packageName != cur) {
                        close(e.timeStamp)
                        if (e.packageName in targets) {
                            cur = e.packageName
                            start = e.timeStamp
                        }
                    }
                    curClass = e.className
                }
                UsageEvents.Event.ACTIVITY_PAUSED ->
                    if (e.packageName == cur && e.className == curClass) close(e.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> close(e.timeStamp)
            }
        }
        close(now)
        return totals
    }

    /** The package currently in the foreground, if it can be determined from recent events. */
    fun currentForeground(now: Long): String? {
        var pkg: String? = null
        var cls: String? = null
        forEach(now - 30 * 60_000L, now) { e ->
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> { pkg = e.packageName; cls = e.className }
                UsageEvents.Event.ACTIVITY_PAUSED -> if (e.packageName == pkg && e.className == cls) pkg = null
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> pkg = null
            }
        }
        return pkg
    }
}
