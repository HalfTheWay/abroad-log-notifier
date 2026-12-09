package com.abroadlog.notifier

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

data class FlightSchedule(
    val eta: Long,
    val dest: String,
    val lead: Int,
    val lang: String,
    val demo: Boolean,
    val source: String
)

object Prefs {
    private const val NAME = "abroad_log_prefs"
    private const val CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun normalizeToken(t: String?): String =
        (t ?: "").replace(Regex("[\\s-]"), "").uppercase()

    fun formatToken(raw: String): String =
        raw.chunked(5).joinToString("-")

    fun getToken(ctx: Context): String {
        val prefs = sp(ctx)
        var tok = prefs.getString("token", null)
        if (tok.isNullOrBlank()) {
            tok = generateToken()
            prefs.edit().putString("token", tok).apply()
        }
        return tok
    }

    fun regenerateToken(ctx: Context): String {
        val tok = generateToken()
        sp(ctx).edit().putString("token", tok).apply()
        return tok
    }

    private fun generateToken(): String {
        val rnd = SecureRandom()
        return buildString {
            repeat(20) { append(CHARS[rnd.nextInt(CHARS.length)]) }
        }
    }

    fun isServerEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("server_enabled", true)
    fun setServerEnabled(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("server_enabled", on).apply()

    fun getLastPing(ctx: Context): Long = sp(ctx).getLong("last_ping", 0L)
    fun setLastPing(ctx: Context, ts: Long) = sp(ctx).edit().putLong("last_ping", ts).apply()

    fun saveSchedule(ctx: Context, s: FlightSchedule) {
        sp(ctx).edit()
            .putLong("sched_eta", s.eta)
            .putString("sched_dest", s.dest)
            .putInt("sched_lead", s.lead)
            .putString("sched_lang", s.lang)
            .putBoolean("sched_demo", s.demo)
            .putString("sched_source", s.source)
            .apply()
    }

    fun getSchedule(ctx: Context): FlightSchedule? {
        val prefs = sp(ctx)
        val eta = prefs.getLong("sched_eta", 0L)
        if (eta <= 0L) return null
        return FlightSchedule(
            eta = eta,
            dest = prefs.getString("sched_dest", "") ?: "",
            lead = prefs.getInt("sched_lead", 30),
            lang = prefs.getString("sched_lang", "id") ?: "id",
            demo = prefs.getBoolean("sched_demo", false),
            source = prefs.getString("sched_source", "tampermonkey") ?: "tampermonkey"
        )
    }

    fun clearSchedule(ctx: Context) {
        sp(ctx).edit()
            .remove("sched_eta")
            .remove("sched_dest")
            .remove("sched_lead")
            .remove("sched_lang")
            .remove("sched_demo")
            .remove("sched_source")
            .apply()
    }

    fun getApiKey(ctx: Context): String = sp(ctx).getString("api_key", "") ?: ""
    fun setApiKey(ctx: Context, key: String) = sp(ctx).edit().putString("api_key", key.trim()).apply()

    fun isAutoPoll(ctx: Context): Boolean = sp(ctx).getBoolean("auto_poll", false)
    fun setAutoPoll(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("auto_poll", on).apply()

    fun getPollSeconds(ctx: Context): Int = sp(ctx).getInt("poll_sec", 60).coerceAtLeast(30)
    fun setPollSeconds(ctx: Context, sec: Int) = sp(ctx).edit().putInt("poll_sec", sec.coerceAtLeast(30)).apply()

    fun getLastData(ctx: Context): String = sp(ctx).getString("last_data", "") ?: ""
    fun setLastData(ctx: Context, text: String) = sp(ctx).edit().putString("last_data", text).apply()

    fun getSeenLogIds(ctx: Context): MutableSet<String> =
        sp(ctx).getStringSet("seen_logs", emptySet())?.toMutableSet() ?: mutableSetOf()

    fun saveSeenLogIds(ctx: Context, ids: Set<String>) {
        val trimmed = ids.toList().takeLast(200).toSet()
        sp(ctx).edit().putStringSet("seen_logs", trimmed).apply()
    }

    fun isFirstApiRun(ctx: Context): Boolean = sp(ctx).getBoolean("first_api_run", true)
    fun setFirstApiRun(ctx: Context, first: Boolean) = sp(ctx).edit().putBoolean("first_api_run", first).apply()
}
