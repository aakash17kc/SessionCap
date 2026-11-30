package com.achauhan.sessioncap.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.achauhan.sessioncap.R
import com.achauhan.sessioncap.SessionCapApp
import com.achauhan.sessioncap.data.Apps
import com.achauhan.sessioncap.data.AppLimit
import com.achauhan.sessioncap.data.Perms
import com.achauhan.sessioncap.data.Reason
import com.achauhan.sessioncap.data.Session
import com.achauhan.sessioncap.data.Store
import com.achauhan.sessioncap.data.Time
import com.achauhan.sessioncap.data.UsageReader
import com.achauhan.sessioncap.ui.BlockActivity
import com.achauhan.sessioncap.ui.MainActivity
import kotlin.math.ceil
import kotlin.math.min

/**
 * Tracks the foreground app while the screen is on and enforces limits.
 *
 * Power model: nothing runs while the screen is off. While it is on, new usage events are read
 * every [SLOW_POLL_MS] (or [FAST_POLL_MS] while some app is blocked, so reopening it is caught
 * quickly). Session/daily expiry and warnings are exact one-shot timers, not polling.
 * Time accounting uses event timestamps, so poll latency never inflates or loses usage.
 */
class MonitorService : Service() {

    private enum class Mode { IDLE, COUNTING, OVERRIDE, BLOCKED }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var usage: UsageReader

    private var polling = false
    private var lastQuery = 0L
    private var lastEventTs = 0L
    private var nextDayStart = 0L
    private val dailyDone = HashSet<String>()

    private var fgPkg: String? = null
    private var stintStart = 0L
    private var mode = Mode.IDLE
    private var deadlineAt = 0L
    private var deadlineDaily = false
    private var lastBlockAt = 0L

    private val tick = Runnable { poll() }
    private val deadline = Runnable { onDeadline() }
    private val warn = Runnable { onWarn() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> startPolling()
                Intent.ACTION_SCREEN_OFF -> stopPolling()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        usage = UsageReader(this)
        startForeground(NOTIF_STATUS, statusNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(screenReceiver, filter, RECEIVER_EXPORTED)
        nextDayStart = Time.nextMidnight(System.currentTimeMillis())
        if (getSystemService(PowerManager::class.java).isInteractive) startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Store.limits.value.isEmpty() || !Perms.hasUsageAccess(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java).notify(NOTIF_STATUS, statusNotification())
        if (polling && fgPkg != null) recheck(System.currentTimeMillis())
        return START_STICKY
    }

    override fun onDestroy() {
        closeStint(System.currentTimeMillis())
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(screenReceiver)
        super.onDestroy()
    }

    private fun startPolling() {
        if (polling) return
        polling = true
        val now = System.currentTimeMillis()
        if (lastQuery == 0L) {
            lastQuery = now
            lastEventTs = now
            usage.currentForeground(now)?.let {
                fgPkg = it
                stintStart = now
                onEnter(now)
            }
        }
        poll()
    }

    private fun stopPolling() {
        if (!polling) return
        poll()
        polling = false
        handler.removeCallbacks(tick)
        closeStint(System.currentTimeMillis())
        fgPkg = null
    }

    private fun poll() {
        handler.removeCallbacks(tick)
        val now = System.currentTimeMillis()
        var changed = false
        usage.forEach(lastQuery - OVERLAP_MS, now) { e ->
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.timeStamp > lastEventTs) {
                lastEventTs = e.timeStamp
                if (e.packageName != fgPkg) {
                    closeStint(e.timeStamp)
                    fgPkg = e.packageName
                    stintStart = e.timeStamp
                    changed = true
                }
            }
        }
        lastQuery = now

        if (now >= nextDayStart) {
            nextDayStart = Time.nextMidnight(now)
            dailyDone.clear()
            if (!changed) recheck(now)
        }

        if (changed) onEnter(now) else retryBlock(now)

        if (polling) {
            val fast = dailyDone.isNotEmpty() || Store.anyCooldown(now)
            handler.postDelayed(tick, if (fast) FAST_POLL_MS else SLOW_POLL_MS)
        }
    }

    /** A session only resets after a break at least as long as the cooldown; shorter breaks just pause it. */
    private fun onEnter(now: Long) {
        val p = fgPkg ?: return
        val limit = Store.limits.value[p]
        if (limit == null) {
            mode = Mode.IDLE
            return
        }
        val s = Store.session(p)
        val cooldownOver = s.cooldownUntil in 1..now
        val restedEnough = s.cooldownUntil == 0L && stintStart - s.lastLeftAt >= limit.cooldownMs
        if (cooldownOver || restedEnough) s.newSession()
        check(now)
    }

    /** Re-evaluates the current app mid-stint (limits edited, day rolled over, override ended). */
    private fun recheck(now: Long) {
        commit(now)
        check(now)
    }

    private fun commit(now: Long) {
        val p = fgPkg ?: return
        if (mode == Mode.COUNTING) Store.session(p).usedMs += (now - stintStart).coerceAtLeast(0)
        stintStart = now
    }

    private fun check(now: Long) {
        cancelTimers()
        val p = fgPkg
        val limit = p?.let { Store.limits.value[it] }
        if (p == null || limit == null) {
            mode = Mode.IDLE
            return
        }
        val s = Store.session(p)

        if (s.overrideUntil > now) {
            mode = Mode.OVERRIDE
            handler.postDelayed(deadline, s.overrideUntil - now)
            return
        }
        s.overrideUntil = 0

        if (s.cooldownUntil > now) {
            block(p, Reason.SESSION, s.cooldownUntil, now)
            return
        }
        if (s.cooldownUntil != 0L) s.newSession()

        val dailyLeft = limit.dailyMs - usage.todayMs(p, now)
        if (dailyLeft <= 0) {
            dailyDone += p
            block(p, Reason.DAILY, nextDayStart, now)
            return
        }
        val sessionLeft = limit.sessionMs - s.usedMs - (now - stintStart)
        if (sessionLeft <= 0) {
            endSession(p, s, limit, now)
            return
        }

        mode = Mode.COUNTING
        val left = min(dailyLeft, sessionLeft)
        deadlineDaily = dailyLeft < sessionLeft
        deadlineAt = now + left
        handler.postDelayed(deadline, left)
        if (left > WARN_MS) {
            handler.postDelayed(warn, left - WARN_MS)
        } else if (!s.warned && (deadlineDaily || limit.sessionMs > WARN_MS)) {
            onWarn()
        }
        Store.save(p)
    }

    private fun onDeadline() {
        poll()
        val p = fgPkg ?: return
        val now = System.currentTimeMillis()
        when (mode) {
            Mode.OVERRIDE -> {
                stintStart = now
                check(now)
            }
            Mode.COUNTING -> {
                commit(now)
                val limit = Store.limits.value[p] ?: return check(now)
                val s = Store.session(p)
                when {
                    usage.todayMs(p, now) >= limit.dailyMs - SLACK_MS -> {
                        dailyDone += p
                        Store.save(p)
                        kick(p, Reason.DAILY, nextDayStart, now)
                    }
                    s.usedMs >= limit.sessionMs - SLACK_MS -> endSession(p, s, limit, now)
                    else -> check(now)
                }
            }
            else -> Unit
        }
    }

    private fun onWarn() {
        val p = fgPkg ?: return
        if (mode != Mode.COUNTING) return
        val s = Store.session(p)
        s.warned = true
        Store.save(p)
        val mins = ceil((deadlineAt - System.currentTimeMillis()) / 60_000.0).toInt().coerceAtLeast(1)
        val text = if (deadlineDaily) "$mins min left today" else "$mins min left in this session"
        alert(Apps.label(this, p), text, WARN_MS)
    }

    private fun endSession(p: String, s: Session, limit: AppLimit, now: Long) {
        s.usedMs = 0
        s.warned = false
        s.cooldownUntil = now + limit.cooldownMs.coerceAtLeast(1)
        Store.save(p)
        kick(p, Reason.SESSION, s.cooldownUntil, now)
    }

    private fun closeStint(end: Long) {
        val p = fgPkg ?: return
        cancelTimers()
        if (Store.limits.value.containsKey(p)) {
            val s = Store.session(p)
            if (mode == Mode.COUNTING) s.usedMs += (end - stintStart).coerceAtLeast(0)
            s.lastLeftAt = end
            Store.save(p)
        }
        mode = Mode.IDLE
    }

    private fun cancelTimers() {
        handler.removeCallbacks(deadline)
        handler.removeCallbacks(warn)
    }

    /** Background activity starts can be dropped silently; keep re-blocking while the app stays on top. */
    private fun retryBlock(now: Long) {
        if (mode == Mode.BLOCKED && now - lastBlockAt >= RETRY_MS) check(now)
    }

    private fun block(p: String, reason: Reason, until: Long, now: Long) {
        mode = Mode.BLOCKED
        lastBlockAt = now
        try {
            startActivity(BlockActivity.intent(this, p, reason, until))
        } catch (_: RuntimeException) {
        }
    }

    private fun kick(p: String, reason: Reason, until: Long, now: Long) {
        mode = Mode.BLOCKED
        lastBlockAt = now
        try {
            startActivity(homeIntent())
        } catch (_: RuntimeException) {
        }
        val label = Apps.label(this, p)
        val limit = Store.limits.value[p]
        when (reason) {
            Reason.DAILY -> alert("$label: daily limit reached", "Back tomorrow", 30 * 60_000L)
            Reason.SESSION -> alert(
                "$label: session over",
                if (limit != null && limit.cooldownMin > 0) "Back at ${Time.clock(this, until)}" else "Take a breather",
                30 * 60_000L,
            )
        }
    }

    private fun alert(title: String, text: String, timeoutMs: Long) {
        val n = Notification.Builder(this, SessionCapApp.CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(timeoutMs)
            .setContentIntent(mainIntent())
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_ALERT, n)
    }

    private fun statusNotification(): Notification {
        val n = Store.limits.value.size
        return Notification.Builder(this, SessionCapApp.CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (n == 1) "Limiting 1 app" else "Limiting $n apps")
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(mainIntent())
            .build()
    }

    private fun mainIntent() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        private const val NOTIF_STATUS = 1
        private const val NOTIF_ALERT = 2
        private const val SLOW_POLL_MS = 3_000L
        private const val FAST_POLL_MS = 1_000L
        private const val OVERLAP_MS = 2_000L
        private const val RETRY_MS = 3_000L
        private const val SLACK_MS = 1_000L
        private const val WARN_MS = 5 * 60_000L

        fun homeIntent() = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun sync(context: Context) {
            val intent = Intent(context, MonitorService::class.java)
            try {
                if (Store.limits.value.isNotEmpty() && Perms.hasUsageAccess(context)) {
                    context.startForegroundService(intent)
                } else {
                    context.stopService(intent)
                }
            } catch (_: IllegalStateException) {
            }
        }
    }
}
