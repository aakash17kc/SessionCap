package com.achauhan.sessioncap.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class AppLimit(
    val pkg: String,
    val dailyMin: Int,
    val sessionMin: Int,
    val cooldownMin: Int,
) {
    val dailyMs get() = dailyMin * 60_000L
    val sessionMs get() = sessionMin * 60_000L
    val cooldownMs get() = cooldownMin * 60_000L
}

enum class Reason { SESSION, DAILY }

class Session(
    var usedMs: Long = 0,
    var lastLeftAt: Long = 0,
    var cooldownUntil: Long = 0,
    var overrideUntil: Long = 0,
    var warned: Boolean = false,
) {
    fun newSession() {
        usedMs = 0
        cooldownUntil = 0
        warned = false
    }
}

/** Single-process store. All access happens on the main thread (UI and service share it). */
object Store {
    private const val KEY_LIMITS = "limits"
    private const val KEY_GRACE = "grace_min"
    private const val SESSION_PREFIX = "s:"

    private lateinit var prefs: SharedPreferences
    private val sessions = HashMap<String, Session>()

    private val _limits = MutableStateFlow<Map<String, AppLimit>>(emptyMap())
    val limits: StateFlow<Map<String, AppLimit>> = _limits.asStateFlow()

    private val _graceMin = MutableStateFlow(2)
    val graceMin: StateFlow<Int> = _graceMin.asStateFlow()

    val graceMs get() = _graceMin.value * 60_000L

    fun init(context: Context) {
        prefs = context.getSharedPreferences("store", Context.MODE_PRIVATE)
        _graceMin.value = prefs.getInt(KEY_GRACE, 2)
        val arr = JSONArray(prefs.getString(KEY_LIMITS, "[]"))
        _limits.value = (0 until arr.length()).map { arr.getJSONObject(it) }.associate { o ->
            o.getString("pkg") to AppLimit(
                pkg = o.getString("pkg"),
                dailyMin = o.getInt("daily"),
                sessionMin = o.getInt("session"),
                cooldownMin = o.getInt("cooldown"),
            )
        }
    }

    fun put(limit: AppLimit) {
        _limits.value = _limits.value + (limit.pkg to limit)
        saveLimits()
    }

    fun remove(pkg: String) {
        _limits.value = _limits.value - pkg
        sessions.remove(pkg)
        prefs.edit { remove(SESSION_PREFIX + pkg) }
        saveLimits()
    }

    fun setGrace(min: Int) {
        _graceMin.value = min
        prefs.edit { putInt(KEY_GRACE, min) }
    }

    fun session(pkg: String): Session = sessions.getOrPut(pkg) {
        val parts = prefs.getString(SESSION_PREFIX + pkg, null)?.split(',')
        if (parts == null || parts.size < 5) Session()
        else Session(parts[0].toLong(), parts[1].toLong(), parts[2].toLong(), parts[3].toLong(), parts[4] == "1")
    }

    fun save(pkg: String) {
        val s = sessions[pkg] ?: return
        val v = "${s.usedMs},${s.lastLeftAt},${s.cooldownUntil},${s.overrideUntil},${if (s.warned) 1 else 0}"
        prefs.edit { putString(SESSION_PREFIX + pkg, v) }
    }

    fun anyCooldown(now: Long) = _limits.value.keys.any { session(it).cooldownUntil > now }

    private fun saveLimits() {
        val arr = JSONArray()
        _limits.value.values.forEach {
            arr.put(
                JSONObject()
                    .put("pkg", it.pkg)
                    .put("daily", it.dailyMin)
                    .put("session", it.sessionMin)
                    .put("cooldown", it.cooldownMin)
            )
        }
        prefs.edit { putString(KEY_LIMITS, arr.toString()) }
    }
}
