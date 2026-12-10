package com.abroadlog.notifier

import android.Manifest
import android.animation.*
import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.content.pm.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.Editable
import android.text.GetChars
import android.text.InputType
import android.text.TextWatcher
import android.text.method.TransformationMethod
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.*
import org.json.*
import java.io.*
import java.net.*
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.*

data class FlightSchedule(val eta: Long, val dest: String, val lead: Int, val lang: String, val demo: Boolean, val source: String)

object Prefs {
    private const val CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("abroad_log_prefs", Context.MODE_PRIVATE)
    fun langMode(c: Context) = sp(c).getInt("lang_mode", 0)
    fun setLangMode(c: Context, m: Int) = sp(c).edit().putInt("lang_mode", m).apply()
    fun isEn(c: Context) = when (langMode(c)) { 1 -> false; 2 -> true; else -> !Locale.getDefault().language.lowercase().let { it == "id" || it == "in" } }
    fun themeMode(c: Context) = sp(c).getInt("theme_mode", 0)
    fun setThemeMode(c: Context, m: Int) = sp(c).edit().putInt("theme_mode", m).apply()
    fun isLight(c: Context) = when (themeMode(c)) { 1 -> false; 2 -> true; else -> (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES }
    fun isBlur(c: Context) = sp(c).getBoolean("ui_blur", true)
    fun isLan(c: Context) = sp(c).getBoolean("lan_mode", true)
    fun setLan(c: Context, on: Boolean) = sp(c).edit().putBoolean("lan_mode", on).apply()
    fun setBlur(c: Context, on: Boolean) = sp(c).edit().putBoolean("ui_blur", on).apply()
    fun tr(c: Context, id: String, en: String) = if (isEn(c)) en else id
    fun normToken(t: String?) = (t ?: "").replace(Regex("[\\s-]"), "").uppercase()
    fun fmtToken(raw: String) = raw.chunked(5).joinToString("-")
    fun getToken(c: Context): String = sp(c).getString("token", null) ?: regenToken(c)
    fun regenToken(c: Context): String {
        val r = SecureRandom()
        return buildString { repeat(20) { append(CHARS[r.nextInt(CHARS.length)]) } }.also { sp(c).edit().putString("token", it).apply() }
    }
    fun isSrvOn(c: Context) = sp(c).getBoolean("srv_on", true)
    fun setSrvOn(c: Context, on: Boolean) = sp(c).edit().putBoolean("srv_on", on).apply()
    fun lastPing(c: Context) = sp(c).getLong("last_ping", 0L)
    fun setPing(c: Context, t: Long) = sp(c).edit().putLong("last_ping", t).apply()
    fun lastBrowserSync(c: Context) = sp(c).getLong("last_bsync", 0L)
    fun setBrowserSync(c: Context, t: Long) = sp(c).edit().putLong("last_bsync", t).apply()
    fun saveSched(c: Context, s: FlightSchedule) = sp(c).edit().putLong("eta", s.eta).putString("dest", s.dest).putInt("lead", s.lead).putString("lang", s.lang).putBoolean("demo", s.demo).putString("src", s.source).apply()
    fun getSched(c: Context): FlightSchedule? {
        val p = sp(c); val eta = p.getLong("eta", 0L); if (eta <= 0L) return null
        return FlightSchedule(eta, p.getString("dest", "") ?: "", p.getInt("lead", 30), p.getString("lang", "id") ?: "id", p.getBoolean("demo", false), p.getString("src", "tampermonkey") ?: "tampermonkey")
    }
    fun clearSched(c: Context) = sp(c).edit().remove("eta").remove("dest").remove("lead").remove("lang").remove("demo").remove("src").apply()
    fun setPlayer(c: Context, kind: String, state: String, dest: String, desc: String) = sp(c).edit().putString("p_kind", kind).putString("p_state", state).putString("p_dest", dest).putString("p_desc", desc).putLong("p_at", System.currentTimeMillis() / 1000L).apply()
    fun playerKind(c: Context) = sp(c).getString("p_kind", "unk") ?: "unk"
    fun playerState(c: Context) = sp(c).getString("p_state", "-") ?: "-"
    fun playerDest(c: Context) = sp(c).getString("p_dest", "") ?: ""
    fun playerAt(c: Context) = sp(c).getLong("p_at", 0L)
    fun getRecentLogs(c: Context) = sp(c).getString("recent_logs", "[]") ?: "[]"
    fun setRecentLogs(c: Context, json: String) = sp(c).edit().putString("recent_logs", json).apply()
    fun getKey(c: Context) = sp(c).getString("api_key", "") ?: ""
    fun setKey(c: Context, k: String) = sp(c).edit().putString("api_key", k.trim()).apply()
    fun isKeyVerified(c: Context) = sp(c).getBoolean("key_verified", false)
    fun setKeyVerified(c: Context, v: Boolean) = sp(c).edit().putBoolean("key_verified", v).apply()
    fun isAuto(c: Context) = sp(c).getBoolean("auto_poll", false)
    fun setAuto(c: Context, on: Boolean) = sp(c).edit().putBoolean("auto_poll", on).apply()
    fun getData(c: Context) = sp(c).getString("last_data", "") ?: ""
    fun setData(c: Context, s: String) = sp(c).edit().putString("last_data", s).apply()
    fun seenLogs(c: Context) = sp(c).getStringSet("seen_logs", emptySet())?.toMutableSet() ?: mutableSetOf()
    fun saveLogs(c: Context, s: Set<String>) = sp(c).edit().putStringSet("seen_logs", s.toList().takeLast(200).toSet()).apply()
    fun isFirstRun(c: Context) = sp(c).getBoolean("first_run", true)
    fun setFirstRun(c: Context, f: Boolean) = sp(c).edit().putBoolean("first_run", f).apply()
    fun weatherCode(c: Context) = sp(c).getInt("w_code", 1)
    fun weatherCloud(c: Context) = sp(c).getInt("w_cloud", 30)
    fun weatherCity(c: Context) = sp(c).getString("w_city", "") ?: ""
    fun weatherAt(c: Context) = sp(c).getLong("w_at", 0L)
    fun setWeather(c: Context, code: Int, cloud: Int, city: String, at: Long) = sp(c).edit().putInt("w_code", code).putInt("w_cloud", cloud).putString("w_city", city).putLong("w_at", at).apply()
}

object WeatherClient {
    fun refreshIfNeeded(c: Context): Boolean {
        val now = System.currentTimeMillis() / 1000L
        if (now - Prefs.weatherAt(c) < 900L) return false
        return try {
            val geo = get("https://get.geojs.io/v1/ip/geo.json")
            val lat = geo.optString("latitude", "").toDoubleOrNull() ?: -6.2088
            val lon = geo.optString("longitude", "").toDoubleOrNull() ?: 106.8456
            val city = geo.optString("city", "").ifBlank { "Lokal" }
            val w = get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=weather_code,cloud_cover")
            val cur = w.optJSONObject("current") ?: return false
            val code = cur.optInt("weather_code", 1)
            val cloud = cur.optInt("cloud_cover", 35).coerceIn(0, 100)
            Prefs.setWeather(c, code, cloud, city, now)
            true
        } catch (_: Exception) { false }
    }
    fun describe(c: Context, code: Int): String = when (code) {
        0 -> Prefs.tr(c, "Cerah", "Clear")
        1, 2 -> Prefs.tr(c, "Berawan", "Partly Cloudy")
        3, 45, 48 -> Prefs.tr(c, "Mendung", "Overcast")
        in 51..67, in 80..82 -> Prefs.tr(c, "Hujan", "Rain")
        95, 96, 99 -> Prefs.tr(c, "Badai Petir", "Thunderstorm")
        else -> Prefs.tr(c, "Berawan", "Cloudy")
    }
    private fun get(u: String): JSONObject {
        val c = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 8000; setRequestProperty("Accept", "application/json") }
        return try { JSONObject(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
    }
}

object Notifier {
    const val CH_SVC = "abroad_svc"
    const val CH_LEAD = "abroad_ch_lead_v1"
    const val CH_LAND = "abroad_ch_land_v1"
    const val CH_BUY = "abroad_ch_buy_v1"
    const val CH_SELL = "abroad_ch_sell_v1"
    const val CH_ALERT = "abroad_ch_alert_v1"
    const val ID_SVC = 1001; const val ID_LEAD = 3001; const val ID_LAND = 3002

    private fun planeBmp(c: Context): Bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
        val cv = Canvas(this); cv.drawColor(Color.parseColor("#181E27"))
        c.getDrawable(R.drawable.ic_plane)?.let { d -> d.setTint(Color.parseColor("#5BB6D6")); d.setBounds(24, 24, 104, 104); d.draw(cv) }
    }
    private fun makeCh(nm: NotificationManager, id: String, name: String, rawRes: Int, pkg: String) {
        if (nm.getNotificationChannel(id) != null) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        nm.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true); setSound(Uri.parse("android.resource://$pkg/$rawRes"), attrs)
        })
    }
    fun init(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CH_SVC) == null) nm.createNotificationChannel(NotificationChannel(CH_SVC, "Bridge Service", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val p = c.packageName
        makeCh(nm, CH_LEAD, "Pre-Landing Countdown", R.raw.snd_lead, p); makeCh(nm, CH_LAND, "Landing Alert", R.raw.snd_land, p)
        makeCh(nm, CH_BUY, "Abroad Purchase", R.raw.snd_buy, p); makeCh(nm, CH_SELL, "Abroad Sale", R.raw.snd_sell, p); makeCh(nm, CH_ALERT, "Abroad Warning / Hospital", R.raw.snd_alert, p)
    }
    fun canNotify(c: Context): Boolean {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    fun svcNotif(c: Context): Notification {
        init(c)
        val pi = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(c, CH_SVC).setSmallIcon(R.drawable.ic_plane).setColor(Color.parseColor("#181E27")).setLargeIcon(planeBmp(c))
            .setContentTitle(Prefs.tr(c, "Abroad Log Notifier aktif", "Abroad Log Notifier active"))
            .setContentText(Prefs.tr(c, "Bridge lokal 127.0.0.1:8765 siap", "Local bridge 127.0.0.1:8765 ready"))
            .setContentIntent(pi).setOngoing(true).build()
    }
    fun show(c: Context, id: Int, title: String, body: String, channelId: String = CH_BUY) {
        init(c); if (!canNotify(c)) return
        val pi = PendingIntent.getActivity(c, id, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.torn.com/page.php?sid=travel")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, channelId).setSmallIcon(R.drawable.ic_plane).setColor(Color.parseColor("#181E27")).setLargeIcon(planeBmp(c))
            .setContentTitle(title).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(pi).setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, n)
    }
    fun showCountdown(c: Context, eta: Long, dest: String, leftSec: Int, lang: String, demo: Boolean, silent: Boolean) {
        init(c); if (!canNotify(c)) return
        val (title, body) = AlarmReceiver.msg(false, dest, leftSec, lang, demo)
        val pi = PendingIntent.getActivity(c, ID_LEAD, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.torn.com/page.php?sid=travel")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CH_LEAD)
            .setSmallIcon(R.drawable.ic_plane).setColor(Color.parseColor("#181E27")).setLargeIcon(planeBmp(c))
            .setContentTitle(title).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
            .setWhen(eta * 1000L).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOnlyAlertOnce(silent).setContentIntent(pi).setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID_LEAD, n)
    }
    fun cancel(c: Context, id: Int) { (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id) }
}

object AlarmScheduler {
    const val ACT_LEAD = "com.abroadlog.notifier.LEAD"; const val ACT_LAND = "com.abroadlog.notifier.LAND"
    fun canExact(c: Context) = Build.VERSION.SDK_INT < 31 || (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    fun schedule(c: Context, s: FlightSchedule): Boolean {
        val now = System.currentTimeMillis() / 1000L; if (s.eta <= now) return false
        val ex = Prefs.getSched(c)
        if (!s.demo && ex != null && !ex.demo && abs(ex.eta - s.eta) <= 3 && ex.dest == s.dest && ex.lead == s.lead) return true
        cancel(c, updateWidget = false); Prefs.saveSched(c, s)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager; val exact = canExact(c)
        val tLead = (s.eta - s.lead) * 1000L; val tLand = s.eta * 1000L
        if (tLead > System.currentTimeMillis()) setAl(am, exact, tLead, pi(c, ACT_LEAD, 2001, s))
        else if (s.eta - now >= 3) { Notifier.showCountdown(c, s.eta, s.dest, (s.eta - now).toInt(), s.lang, s.demo, silent = false); BridgeService.startCountdown(c, s.eta, s.dest, s.lang, s.demo) }
        setAl(am, exact, tLand, pi(c, ACT_LAND, 2002, s))
        Thread { AbroadWidgetProvider.updateAll(c) }.start()
        return true
    }
    fun cancel(c: Context, updateWidget: Boolean = true) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pi(c, ACT_LEAD, 2001, null)); am.cancel(pi(c, ACT_LAND, 2002, null))
        Prefs.clearSched(c); Notifier.cancel(c, Notifier.ID_LEAD); BridgeService.stopCountdown(c)
        if (updateWidget) Thread { AbroadWidgetProvider.updateAll(c) }.start()
    }
    private fun setAl(am: AlarmManager, ex: Boolean, ms: Long, p: PendingIntent) = if (ex) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p)
    private fun pi(c: Context, act: String, req: Int, s: FlightSchedule?): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).apply { action = act; if (s != null) { putExtra("eta", s.eta); putExtra("dest", s.dest); putExtra("lead", s.lead); putExtra("lang", s.lang); putExtra("demo", s.demo) } }
        return PendingIntent.getBroadcast(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val land = i.action == AlarmScheduler.ACT_LAND
        val eta = i.getLongExtra("eta", 0L); val dest = i.getStringExtra("dest") ?: ""
        val lead = i.getIntExtra("lead", 30); val lang = i.getStringExtra("lang") ?: "id"; val demo = i.getBooleanExtra("demo", false)
        if (land) {
            BridgeService.stopCountdown(c); Notifier.cancel(c, Notifier.ID_LEAD)
            val (t, b) = msg(true, dest, 0, lang, demo); Notifier.show(c, Notifier.ID_LAND, t, b, Notifier.CH_LAND)
            Prefs.clearSched(c); Thread { AbroadWidgetProvider.updateAll(c) }.start()
        } else {
            val now = System.currentTimeMillis() / 1000L; val left = if (eta > now) (eta - now).toInt() else lead
            Notifier.showCountdown(c, if (eta > 0L) eta else now + left, dest, left, lang, demo, silent = false)
            if (eta > now) BridgeService.startCountdown(c, eta, dest, lang, demo)
        }
    }
    companion object {
        fun msg(land: Boolean, d: String, lead: Int, lang: String, demo: Boolean): Pair<String, String> {
            val en = lang == "en"; val p = d.ifBlank { "Torn City" }
            if (!land) {
                if (demo) return if (en) "Abroad Log test ($lead s)" to "Landing in $p in $lead seconds (test)." else "Tes Abroad Log ($lead dtk)" to "Mendarat di $p dalam $lead detik lagi (tes)."
                return if (en) "Almost landed ✈ ($lead s)" to (if (d.isNotBlank()) "Landing in $p in $lead seconds." else "Landing in $lead seconds.") else "Hampir mendarat ✈ ($lead dtk)" to (if (d.isNotBlank()) "Mendarat di $p dalam $lead detik lagi." else "Mendarat dalam $lead detik lagi.")
            }
            return if (en) "Landed ✈" to (if (d.isNotBlank()) "Your plane has landed in $p." else "Your plane has landed.") else "Sudah mendarat ✈" to (if (d.isNotBlank()) "Pesawatmu sudah mendarat di $p." else "Pesawatmu sudah mendarat.")
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED && Prefs.isSrvOn(c)) BridgeService.start(c) }
}

class AbroadWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) = updateAll(c)
    override fun onReceive(c: Context, i: Intent) {
        super.onReceive(c, i)
        if (i.action == ACT_REFRESH) {
            if (Prefs.getKey(c).isNotBlank()) { val p = goAsync(); Thread { try { TornClient.fetchNow(c) } finally { updateAll(c); p.finish() } }.start() }
            else updateAll(c)
        }
    }
    companion object {
        const val ACT_REFRESH = "com.abroadlog.notifier.WIDGET_REFRESH"
        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c); val ids = mgr.getAppWidgetIds(ComponentName(c, AbroadWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val now = System.currentTimeMillis() / 1000L; val s = Prefs.getSched(c); val kind = Prefs.playerKind(c); val dest = Prefs.playerDest(c)
            val srv = if (Prefs.isSrvOn(c)) Prefs.tr(c, "Aktif", "Active") else Prefs.tr(c, "Mati", "Off")
            val title: String; val sub: String; val col: String
            if (s != null && s.eta > now) {
                val left = s.eta - now; val clk = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(s.eta * 1000L))
                title = "✈ ${s.dest.ifBlank { Prefs.tr(c, "Terbang", "Flying") }} • ${left / 60}m ${left % 60}s"
                sub = Prefs.tr(c, "Mendarat $clk • Server $srv", "Lands $clk • Server $srv"); col = "#3DDC84"
            } else if (kind == "abroad") {
                title = "✈ ${Prefs.tr(c, "Di", "In")} ${dest.ifBlank { Prefs.tr(c, "Luar Negeri", "Abroad") }}"
                sub = "${Prefs.playerState(c)} • Server $srv"; col = "#4F9DFF"
            } else {
                title = if (kind == "home") "● ${Prefs.tr(c, "Di Torn City", "In Torn City")} (${Prefs.playerState(c)})" else "Abroad Log Notifier"
                sub = Prefs.tr(c, "Server $srv • Ketuk untuk buka", "Server $srv • Tap to open"); col = "#5BB6D6"
            }
            val rv = RemoteViews(c.packageName, R.layout.abroad_widget)
            rv.setTextViewText(R.id.widget_title, title); rv.setTextViewText(R.id.widget_sub, sub)
            rv.setInt(R.id.widget_icon, "setColorFilter", Color.parseColor(col))
            rv.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(c, 5001, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            rv.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(c, 5002, Intent(c, AbroadWidgetProvider::class.java).apply { action = ACT_REFRESH }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            mgr.updateAppWidget(ids, rv)
        }
    }
}

fun localLanIps(): List<String> {
    val out = mutableListOf<String>()
    try { val en = NetworkInterface.getNetworkInterfaces() ?: return out; while (en.hasMoreElements()) { val i = en.nextElement(); if (!i.isUp || i.isLoopback) continue; val aa = i.inetAddresses; while (aa.hasMoreElements()) { val a = aa.nextElement(); if (a is Inet4Address) { val h = a.hostAddress ?: continue; if (h.startsWith("192.168.") || h.startsWith("10.") || h.startsWith("172.") || h.startsWith("100.")) out.add(h) } } } } catch (_: Exception) {}
    return out
}
class HttpServer(private val ctx: Context) {
    @Volatile private var run = false
    private var ss: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    fun start() {
        if (run) return; run = true
        Thread {
            try {
                ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByName(if (Prefs.isLan(ctx)) "0.0.0.0" else "127.0.0.1"), 8765), 50) }
                while (run) { val s = ss?.accept() ?: break; pool.execute { handle(s) } }
            } catch (_: Exception) { run = false }
        }.start()
    }
    fun stop() { run = false; try { ss?.close() } catch (_: Exception) {}; ss = null }
    private fun handle(sock: Socket) = sock.use { s ->
        s.soTimeout = 5000; val inp = BufferedInputStream(s.getInputStream())
        val req = readLine(inp)?.split(" ") ?: return; if (req.size < 2) return
        val method = req[0].uppercase(); val path = req[1].substringBefore("?")
        val hdr = mutableMapOf<String, String>()
        while (true) { val l = readLine(inp) ?: break; if (l.isEmpty()) break; val i = l.indexOf(':'); if (i > 0) hdr[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim() }
        if (method == "OPTIONS") { reply(s, 204, ""); return }
        val len = hdr["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
        val body = if (len > 0) { val b = ByteArray(len); var r = 0; while (r < len) { val n = inp.read(b, r, len - r); if (n <= 0) break; r += n }; String(b, 0, r, StandardCharsets.UTF_8) } else ""
        if (Prefs.normToken(hdr["x-abroad-token"]).let { it.isEmpty() || it != Prefs.normToken(Prefs.getToken(ctx)) }) { replyJson(s, 401, JSONObject().put("ok", false).put("error", "bad_token")); return }
        val now = System.currentTimeMillis() / 1000L; Prefs.setPing(ctx, now)
        when {
            method == "GET" && path == "/v1/ping" -> replyJson(s, 200, JSONObject().put("ok", true).put("version", 2).put("exactAlarm", AlarmScheduler.canExact(ctx)).put("notifications", Notifier.canNotify(ctx)))
            method == "POST" && path == "/v1/schedule" -> {
                Prefs.setBrowserSync(ctx, now)
                val j = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
                val ok = AlarmScheduler.schedule(ctx, FlightSchedule(j.optLong("eta", 0L), j.optString("dest", ""), j.optInt("lead", 30).coerceAtLeast(1), j.optString("lang", "id"), j.optBoolean("demo", false), "tampermonkey"))
                if (!ok) replyJson(s, 400, JSONObject().put("ok", false).put("error", "eta_in_past"))
                else replyJson(s, 200, JSONObject().put("ok", true).put("exact", AlarmScheduler.canExact(ctx)).put("notifications", Notifier.canNotify(ctx)))
            }
            method == "POST" && path == "/v1/cancel" -> { Prefs.setBrowserSync(ctx, now); AlarmScheduler.cancel(ctx); replyJson(s, 200, JSONObject().put("ok", true)) }
            method == "POST" && path == "/v1/sync-state" -> {
                Prefs.setBrowserSync(ctx, now)
                val j = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
                Prefs.setPlayer(ctx, j.optString("kind", "unk"), j.optString("state", "-"), j.optString("dest", ""), j.optString("desc", ""))
                j.optJSONArray("recentLogs")?.let { if (it.length() > 0) Prefs.setRecentLogs(ctx, it.toString()) }
                replyJson(s, 200, JSONObject().put("ok", true))
                pool.execute { AbroadWidgetProvider.updateAll(ctx) }
            }
            method == "POST" && path == "/v1/notify" -> {
                Prefs.setBrowserSync(ctx, now)
                val j = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
                val id = j.optString("id", "").trim()
                val title = j.optString("title", "Abroad Log"); val msgBody = j.optString("body", "")
                val seen = Prefs.seenLogs(ctx)
                if (id.isNotEmpty() && !seen.add("n:$id")) { replyJson(s, 200, JSONObject().put("ok", true).put("dedup", true)); return }
                if (id.isNotEmpty()) Prefs.saveLogs(ctx, seen)
                val ch = when {
                    id.startsWith("hosp-") || title.contains("Hospital", true) || title.contains("Rumah Sakit", true) -> Notifier.CH_ALERT
                    title.contains("Jual", true) || title.contains("Sale", true) -> Notifier.CH_SELL
                    else -> Notifier.CH_BUY
                }
                replyJson(s, 200, JSONObject().put("ok", true))
                pool.execute { Notifier.show(ctx, (System.currentTimeMillis() % 80000).toInt() + 6000, title, msgBody, ch) }
            }
            else -> replyJson(s, 404, JSONObject().put("ok", false).put("error", "not_found"))
        }
    }
    private fun readLine(i: BufferedInputStream): String? {
        val o = ByteArrayOutputStream(); var b = i.read(); if (b == -1) return null
        while (b != -1 && b != '\n'.code) { if (b != '\r'.code) o.write(b); b = i.read() }
        return String(o.toByteArray(), StandardCharsets.US_ASCII)
    }
    private fun replyJson(s: Socket, st: Int, j: JSONObject) = reply(s, st, j.toString(), "application/json; charset=utf-8")
    private fun reply(s: Socket, st: Int, body: String, ct: String = "text/plain") {
        val b = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (st) { 200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 401 -> "Unauthorized"; else -> "Not Found" }
        val h = "HTTP/1.1 $st $reason\r\nContent-Type: $ct\r\nContent-Length: ${b.size}\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nConnection: close\r\n\r\n"
        s.getOutputStream().apply { write(h.toByteArray(StandardCharsets.US_ASCII)); if (b.isNotEmpty()) write(b); flush() }
    }
}

object TornClient {
    fun verifyKey(c: Context, rawKey: String): Pair<Boolean, String> {
        val key = rawKey.trim()
        if (!key.matches(Regex("^[A-Za-z0-9]{16}$"))) return false to Prefs.tr(c, "Format key harus tepat 16 huruf/angka.", "Key must be exactly 16 letters/digits.")
        return try {
            val res = get("https://api.torn.com/v2/user/basic?key=${URLEncoder.encode(key, "UTF-8")}&comment=AbroadLogVerify")
            val err = res.optJSONObject("error")
            if (err != null) return false to "Torn API ${err.optInt("code")}: ${err.optString("error")}"
            val name = res.optJSONObject("profile")?.optString("name", "") ?: ""
            true to if (name.isNotBlank()) Prefs.tr(c, "Terverifikasi ($name)", "Verified ($name)") else Prefs.tr(c, "API Key valid!", "API Key valid!")
        } catch (e: Exception) { false to Prefs.tr(c, "Gagal menghubungi Torn: ${e.message}", "Failed contacting Torn: ${e.message}") }
    }
    fun fetchNow(c: Context): String {
        val key = Prefs.getKey(c); if (key.isBlank()) return Prefs.tr(c, "API Key Torn belum diisi.", "Torn API Key is empty.")
        return try {
            val enc = URLEncoder.encode(key, "UTF-8")
            val basic = get("https://api.torn.com/v2/user/basic?key=$enc&comment=AbroadLogApp")
            val travel = get("https://api.torn.com/v2/user/travel?key=$enc&comment=AbroadLogApp")
            val log = get("https://api.torn.com/v2/user/log?log=4201,4211&limit=10&sort=desc&key=$enc&comment=AbroadLogApp")
            for (r in listOf(basic, travel, log)) r.optJSONObject("error")?.let {
                if (it.optInt("code") in listOf(1, 2, 10, 18)) { Prefs.setAuto(c, false); Prefs.setKeyVerified(c, false) }
                return "Torn API Error ${it.optInt("code")}: ${it.optString("error")}".also { m -> Prefs.setData(c, m) }
            }
            val now = System.currentTimeMillis() / 1000L
            val st = basic.optJSONObject("profile")?.optJSONObject("status")
            val state = st?.optString("state", "-") ?: "-"; val desc = st?.optString("description", "") ?: ""
            val tr = travel.optJSONObject("travel"); val dest = tr?.optString("destination", "") ?: ""
            val eta = tr?.optLong("arrival_at", 0L)?.takeIf { it > 0 } ?: tr?.optLong("time_left", 0L)?.takeIf { it > 0 }?.plus(now) ?: (st?.optLong("until", 0L) ?: 0L)
            val kind = when { state.equals("traveling", true) -> "fly"; state.equals("abroad", true) || (dest.isNotBlank() && !dest.equals("Torn", true) && eta <= now) -> "abroad"; else -> "home" }
            Prefs.setPlayer(c, kind, state, dest, desc)
            val lang = if (Prefs.isEn(c)) "en" else "id"
            if (kind == "fly" && eta > now) AlarmScheduler.schedule(c, FlightSchedule(eta, dest, 30, lang, false, "torn-api"))
            if (kind == "abroad" && state.equals("hospital", true)) {
                val hKey = "h:${dest}:${now / 1800}"; val seenH = Prefs.seenLogs(c)
                if (seenH.add(hKey)) { Prefs.saveLogs(c, seenH); Notifier.show(c, 4500, Prefs.tr(c, "TORN: Rumah Sakit Luar Negeri", "TORN: Hospital Abroad"), "$dest • $desc", Notifier.CH_ALERT) }
            }
            val seen = Prefs.seenLogs(c); val first = Prefs.isFirstRun(c); var baru = 0
            val raw = log.opt("log"); val list = mutableListOf<JSONObject>()
            if (raw is JSONArray) for (i in 0 until raw.length()) raw.optJSONObject(i)?.let { list.add(it) }
            else if (raw is JSONObject) raw.keys().forEach { k -> raw.optJSONObject(k)?.let { if (!it.has("id")) it.put("id", k); list.add(it) } }
            val recent = JSONArray()
            for (e in list) {
                val ts = e.optLong("timestamp", 0L); val id = e.optString("id", "").ifBlank { "$ts-${e.optJSONObject("data")}" }
                val sell = e.optJSONObject("details")?.optInt("id") == 4211; val d = e.optJSONObject("data")
                val qty = d?.optInt("quantity", d.optInt("qty", 0)) ?: 0; val tot = d?.optLong("cost_total", d.optLong("total", -1L)) ?: -1L
                val verb = if (sell) Prefs.tr(c, "Jual", "Sell") else Prefs.tr(c, "Beli", "Buy")
                if (recent.length() < 5) recent.put(JSONObject().put("t", ts).put("k", if (sell) "s" else "b").put("text", "$verb${if (qty > 0) " ${qty}x" else ""}").put("total", tot))
                if (seen.add(id) && !first) {
                    baru++
                    val ttl = if (sell) Prefs.tr(c, "TORN: Penjualan Luar Negeri", "TORN: Abroad Sale") else Prefs.tr(c, "TORN: Pembelian Luar Negeri", "TORN: Abroad Purchase")
                    val body = "${Prefs.tr(c, "Transaksi baru", "New transaction")}${if (qty > 0) " (${qty}x)" else ""}${if (tot >= 0) " • $${String.format(Locale.US, "%,d", tot)}" else ""}"
                    Notifier.show(c, (System.currentTimeMillis() % 90000).toInt() + 4000, ttl, body, if (sell) Notifier.CH_SELL else Notifier.CH_BUY)
                }
            }
            if (recent.length() > 0) Prefs.setRecentLogs(c, recent.toString())
            Prefs.saveLogs(c, seen); if (first) Prefs.setFirstRun(c, false); AbroadWidgetProvider.updateAll(c)
            val clk = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            "${Prefs.tr(c, "Sinkron", "Synced")} $clk • $state${if (dest.isNotBlank()) " ($dest)" else ""}${if (baru > 0) " • $baru ${Prefs.tr(c, "transaksi baru!", "new!")}" else ""}".also { Prefs.setData(c, it) }
        } catch (e: Exception) { "${Prefs.tr(c, "Gagal", "Failed")}: ${e.message}".also { Prefs.setData(c, it) } }
    }
    private fun get(u: String): JSONObject {
        val c = (URL(u).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 15000; setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
        }
        return try {
            val code = c.responseCode; val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }?.trim().orEmpty()
            if (text.startsWith("{")) JSONObject(text) else JSONObject().put("error", JSONObject().put("code", code).put("error", "HTTP $code ${text.take(60)}".trim()))
        } finally { c.disconnect() }
    }
}

class BridgeService : Service() {
    private var srv: HttpServer? = null; private val h = Handler(Looper.getMainLooper()); private val ex = Executors.newSingleThreadExecutor()
    private var cdEta = 0L; private var cdDest = ""; private var cdLang = "id"; private var cdDemo = false
    private val task = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis() / 1000L; AbroadWidgetProvider.updateAll(this@BridgeService)
            if (Prefs.isAuto(this@BridgeService) && Prefs.getKey(this@BridgeService).isNotBlank()) {
                if (now - Prefs.lastBrowserSync(this@BridgeService) >= 180L) ex.execute { TornClient.fetchNow(this@BridgeService) }
                else Prefs.setData(this@BridgeService, Prefs.tr(this@BridgeService, "Mode hemat API: disuplai oleh TamperMonkey browser", "API saver mode: synced from browser script"))
            }
            h.postDelayed(this, 60000L)
        }
    }
    private val cdTask = object : Runnable {
        override fun run() {
            val left = (cdEta - System.currentTimeMillis() / 1000L).toInt()
            if (left > 0) { Notifier.showCountdown(this@BridgeService, cdEta, cdDest, left, cdLang, cdDemo, silent = true); h.postDelayed(this, 1000L) } else cdEta = 0L
        }
    }
    override fun onCreate() {
        super.onCreate(); val n = Notifier.svcNotif(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notifier.ID_SVC, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(Notifier.ID_SVC, n)
        srv = HttpServer(this).apply { start() }; h.postDelayed(task, 3000L)
    }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == ACT_CD_START) {
            cdEta = i.getLongExtra("eta", 0L); cdDest = i.getStringExtra("dest") ?: ""; cdLang = i.getStringExtra("lang") ?: "id"; cdDemo = i.getBooleanExtra("demo", false)
            h.removeCallbacks(cdTask); if (cdEta > System.currentTimeMillis() / 1000L) h.postDelayed(cdTask, 1000L)
        } else if (i?.action == ACT_CD_STOP) { h.removeCallbacks(cdTask); cdEta = 0L } else if (i?.action == ACT_RESTART) { srv?.stop(); srv = HttpServer(this).apply { start() } }
        return START_STICKY
    }
    override fun onDestroy() { h.removeCallbacks(task); h.removeCallbacks(cdTask); srv?.stop(); ex.shutdownNow(); super.onDestroy() }
    override fun onBind(i: Intent?): IBinder? = null
    companion object {
        const val ACT_CD_START = "com.abroadlog.notifier.CD_START"; const val ACT_CD_STOP = "com.abroadlog.notifier.CD_STOP"; const val ACT_RESTART = "com.abroadlog.notifier.RESTART_SRV"
        fun restartSrv(c: Context) { if (Prefs.isSrvOn(c)) try { c.startService(Intent(c, BridgeService::class.java).apply { action = ACT_RESTART }) } catch (_: Exception) {} }
        fun start(c: Context) = c.startForegroundService(Intent(c, BridgeService::class.java))
        fun stop(c: Context) = c.stopService(Intent(c, BridgeService::class.java))
        fun startCountdown(c: Context, eta: Long, dest: String, lang: String, demo: Boolean) { try { c.startForegroundService(Intent(c, BridgeService::class.java).apply { action = ACT_CD_START; putExtra("eta", eta); putExtra("dest", dest); putExtra("lang", lang); putExtra("demo", demo) }) } catch (_: Exception) {} }
        fun stopCountdown(c: Context) { try { c.startService(Intent(c, BridgeService::class.java).apply { action = ACT_CD_STOP }) } catch (_: Exception) {} }
    }
}

class PartialMaskMethod : TransformationMethod {
    override fun getTransformation(source: CharSequence, view: View): CharSequence = object : CharSequence, GetChars {
        override val length: Int get() = source.length
        override fun get(index: Int): Char = if (index < 3) source[index] else '•'
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = StringBuilder(endIndex - startIndex).apply { for (i in startIndex until endIndex) append(get(i)) }
        override fun getChars(start: Int, end: Int, dest: CharArray, destoff: Int) { for (i in start until end) dest[destoff + (i - start)] = get(i) }
        override fun toString(): String = subSequence(0, length).toString()
    }
    override fun onFocusChanged(v: View?, s: CharSequence?, f: Boolean, d: Int, r: Rect?) {}
}

class GoogleSpinnerView(c: Context) : View(c) {
    private val colors = intArrayOf(0xFF4285F4.toInt(), 0xFFEA4335.toInt(), 0xFFFBBC05.toInt(), 0xFF34A853.toInt())
    private var cIdx = 0; private var phase = 0f; private var baseRot = 0f
    private val rect = RectF(); private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1333L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
        addListener(object : AnimatorListenerAdapter() { override fun onAnimationRepeat(a: Animator) { cIdx = (cIdx + 1) % 4; baseRot = (baseRot + 216f) % 360f } })
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!anim.isStarted) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(cv: Canvas) {
        val stroke = resources.displayMetrics.density * 4f; paint.strokeWidth = stroke; paint.color = colors[cIdx]
        rect.set(stroke, stroke, width - stroke, height - stroke)
        val head = if (phase < 0.5f) DecelerateInterpolator().getInterpolation(phase * 2f) * 265f else 265f
        val tail = if (phase >= 0.5f) DecelerateInterpolator().getInterpolation((phase - 0.5f) * 2f) * 265f else 0f
        cv.drawArc(rect, baseRot + phase * 360f + tail, (head - tail).coerceAtLeast(18f), false, paint)
    }
}

class BackdropView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val moonOut = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private val planePath = Path(); private val boltPath = Path()
    private val stars = Array(20) { i -> floatArrayOf(((i * 37 + 13) % 97) / 100f, ((i * 53 + 7) % 44) / 100f, 1.4f + (i % 3) * 0.7f, (i * 0.9f)) }
    private val clouds = arrayOf(floatArrayOf(0.10f, 0.14f, 1.15f, 0.011f), floatArrayOf(0.55f, 0.22f, 1.35f, 0.008f), floatArrayOf(0.85f, 0.11f, 0.95f, 0.014f), floatArrayOf(0.28f, 0.34f, 1.25f, 0.009f), floatArrayOf(0.72f, 0.42f, 1.05f, 0.012f))
    private var themeT = if (Prefs.isLight(c)) 1f else 0f
    private var tgtCloud = 0.35f; private var tgtRain = 0f; private var tgtStorm = 0f
    private var curCloud = 0.35f; private var curRain = 0f; private var curStorm = 0f
    private var themeAnim: ValueAnimator? = null; private var running = false; private var t0 = SystemClock.uptimeMillis()

    init { syncWeather() }
    fun syncWeather() {
        val code = Prefs.weatherCode(context); val cc = (Prefs.weatherCloud(context) / 100f).coerceIn(0f, 1f)
        tgtStorm = if (code in listOf(95, 96, 99)) 1f else 0f
        tgtRain = when { code in listOf(95, 96, 99) -> 1f; code in 51..67 || code in 80..82 -> 0.85f; else -> 0f }
        tgtCloud = if (tgtRain > 0f || code in listOf(3, 45, 48)) max(cc, 0.85f) else if (code == 0) min(cc, 0.15f) else max(cc, 0.3f)
    }
    fun setThemeInstant(light: Boolean) { themeAnim?.cancel(); themeT = if (light) 1f else 0f; invalidate() }
    fun animateThemeTo(light: Boolean) {
        themeAnim?.cancel()
        themeAnim = ValueAnimator.ofFloat(themeT, if (light) 1f else 0f).apply {
            duration = 600L; interpolator = DecelerateInterpolator(); addUpdateListener { themeT = it.animatedValue as Float; invalidate() }; start()
        }
    }
    fun startAnim() { if (!running) { running = true; invalidate() } }
    fun stopAnim() { running = false }
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun lerpCol(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.argb((Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * k).toInt(), (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt(), (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt(), (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt())
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
        val dp = resources.displayMetrics.density; val sec = (SystemClock.uptimeMillis() - t0) / 1000f; val tt = themeT
        curCloud += (tgtCloud - curCloud) * 0.04f; curRain += (tgtRain - curRain) * 0.04f; curStorm += (tgtStorm - curStorm) * 0.04f
        val fp = if (curStorm > 0.3f) (sec % 3.4f) else 9f
        val flash = when { fp < 0.08f -> (1f - fp / 0.08f) * curStorm; fp in 0.14f..0.28f -> (1f - (fp - 0.14f) / 0.14f) * 0.72f * curStorm; else -> 0f }

        val topSky = lerpCol(lerpCol(0xFF0A0F18.toInt(), 0xFFBBD7F4.toInt(), tt), 0xFF475569.toInt(), curStorm * 0.45f)
        val botSky = lerpCol(lerpCol(0xFF162233.toInt(), 0xFFF1F5F9.toInt(), tt), 0xFF334155.toInt(), curStorm * 0.35f)
        p.shader = LinearGradient(0f, 0f, 0f, h, lerpCol(topSky, 0xFFE2E8F0.toInt(), flash * 0.45f), lerpCol(botSky, 0xFF94A3B8.toInt(), flash * 0.25f), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p); p.shader = null

        val nightA = (1f - tt) * (1f - curStorm * 0.6f)
        if (nightA > 0.02f) for (st in stars) {
            p.color = Color.argb((nightA * (0.45f + 0.55f * sin(sec * 1.8f + st[3])) * 210).toInt().coerceIn(0, 255), 226, 232, 240)
            cv.drawCircle(st[0] * w, st[1] * h, st[2] * dp * 0.5f, p)
        }
        val cx = w * 0.80f; val baseCy = h * 0.14f
        if (tt < 0.98f) {
            val mY = baseCy + tt * dp * 70f; val mR = dp * 21f; val mA = ((1f - tt) * (1f - curStorm * 0.35f) * 245).toInt().coerceIn(0, 255)
            p.shader = RadialGradient(cx, mY, mR * 2.6f, Color.argb((mA * 0.28f).toInt(), 186, 230, 253), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            cv.drawCircle(cx, mY, mR * 2.6f, p); p.shader = null
            val sc = cv.saveLayer(cx - mR * 1.4f, mY - mR * 1.4f, cx + mR * 1.4f, mY + mR * 1.4f, null)
            p.color = Color.argb(mA, 248, 250, 252); cv.drawCircle(cx, mY, mR, p)
            p.xfermode = moonOut; cv.drawCircle(cx + mR * 0.42f, mY - mR * 0.26f, mR * 0.86f, p); p.xfermode = null
            cv.restoreToCount(sc)
        }
        if (tt > 0.02f) {
            val sY = baseCy + (1f - tt) * dp * 70f; val sR = dp * 22f; val sA = (tt * (1f - curStorm * 0.5f) * 255).toInt().coerceIn(0, 255)
            p.shader = RadialGradient(cx, sY, sR * 3.2f, Color.argb((sA * 0.45f).toInt(), 253, 224, 71), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            cv.drawCircle(cx, sY, sR * 3.2f, p); p.shader = null
            p.color = Color.argb(sA, 251, 191, 36); cv.drawCircle(cx, sY, sR, p)
        }
        val pProg = (sec * 0.045f) % 1.35f - 0.15f; val px = pProg * w; val py = h * 0.27f - pProg * h * 0.08f
        p.color = Color.argb((lerp(90f, 110f, tt)).toInt(), if (tt > 0.5f) 2 else 91, if (tt > 0.5f) 132 else 182, if (tt > 0.5f) 199 else 214)
        p.strokeWidth = dp * 1.5f; cv.drawLine(px - dp * 55f, py + dp * 13f, px - dp * 6f, py + dp * 1.5f, p)
        cv.save(); cv.translate(px, py); cv.rotate(76f); val ps = dp * 0.9f; planePath.reset()
        planePath.moveTo(0f, -12f * ps); planePath.lineTo(2.4f * ps, -3f * ps); planePath.lineTo(12f * ps, 2f * ps); planePath.lineTo(12f * ps, 4.5f * ps)
        planePath.lineTo(2.4f * ps, 2f * ps); planePath.lineTo(2.2f * ps, 8.5f * ps); planePath.lineTo(5.5f * ps, 11f * ps); planePath.lineTo(5.5f * ps, 12.5f * ps)
        planePath.lineTo(0f, 11f * ps); planePath.lineTo(-5.5f * ps, 12.5f * ps); planePath.lineTo(-5.5f * ps, 11f * ps); planePath.lineTo(-2.2f * ps, 8.5f * ps)
        planePath.lineTo(-2.4f * ps, 2f * ps); planePath.lineTo(-12f * ps, 4.5f * ps); planePath.lineTo(-12f * ps, 2f * ps); planePath.lineTo(-2.4f * ps, -3f * ps)
        planePath.close(); cv.drawPath(planePath, p)
        if (((sec * 2f).toInt() % 3) == 0) { p.color = Color.argb(200, 61, 220, 132); cv.drawCircle(0f, -11f * ps, dp * 2.2f, p) }
        cv.restore()

        if (curRain > 0.08f) {
            rainPaint.color = Color.argb((curRain * lerp(80f, 100f, tt)).toInt(), 186, 230, 253); rainPaint.strokeWidth = dp * 1.1f
            for (r in 0 until 28) { val rx = ((r * 73 + sec * 60f) % (w + 40f)) - 20f; val ry = ((r * 137 + sec * 520f) % (h + 60f)) - 30f; cv.drawLine(rx, ry, rx - dp * 5f, ry + dp * 18f, rainPaint) }
        }
        if (flash > 0.08f) {
            val bx = w * (if ((sec.toInt() % 2) == 0) 0.30f else 0.68f); val by = h * 0.22f
            boltPath.reset(); boltPath.moveTo(bx, by); boltPath.lineTo(bx - dp * 14f, by + dp * 38f); boltPath.lineTo(bx + dp * 8f, by + dp * 52f); boltPath.lineTo(bx - dp * 18f, by + dp * 105f); boltPath.lineTo(bx + dp * 2f, by + dp * 116f); boltPath.lineTo(bx - dp * 20f, by + dp * 175f)
            boltPaint.color = Color.argb((flash * 140).toInt().coerceIn(0, 255), 147, 197, 253); boltPaint.strokeWidth = dp * 7f; cv.drawPath(boltPath, boltPaint)
            boltPaint.color = Color.argb((flash * 255).toInt().coerceIn(0, 255), 255, 255, 255); boltPaint.strokeWidth = dp * 2.4f; cv.drawPath(boltPath, boltPaint)
        }
        val nClouds = (curCloud * 5f).roundToInt().coerceIn(1, 5)
        val cloudCol = lerpCol(lerpCol(lerpCol(0xB8243347.toInt(), 0xDCFFFFFF.toInt(), tt), lerpCol(0xEC16202E.toInt(), 0xEB64748B.toInt(), tt), max(curRain, curStorm)), 0xFFF8FAFC.toInt(), flash * 0.55f)
        val cloudHi = lerpCol(cloudCol, 0xFFFFFFFF.toInt(), 0.22f + flash * 0.45f)
        for (idx in 0 until nClouds) {
            val cl = clouds[idx]; val cx2 = (((cl[0] + sec * cl[3]) % 1.35f) - 0.18f) * w; val cy2 = cl[1] * h; val sc2 = cl[2] * dp * (0.9f + curCloud * 0.25f)
            p.color = cloudCol; cv.drawCircle(cx2, cy2, 26f * sc2, p); cv.drawCircle(cx2 - 28f * sc2, cy2 + 8f * sc2, 20f * sc2, p); cv.drawCircle(cx2 + 30f * sc2, cy2 + 7f * sc2, 21f * sc2, p); cv.drawCircle(cx2 + 12f * sc2, cy2 - 8f * sc2, 22f * sc2, p)
            p.color = cloudHi; cv.drawCircle(cx2 - 8f * sc2, cy2 - 11f * sc2, 18f * sc2, p)
        }
        if (running) postInvalidateOnAnimation()
    }
}

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper()); private val ex = Executors.newSingleThreadExecutor()
    private var pulseAnim: ObjectAnimator? = null; private var verifyingKey = false
    private lateinit var backdrop: BackdropView; private lateinit var scroll: ScrollView
    private lateinit var loadingOverlay: FrameLayout; private lateinit var loadCard: LinearLayout; private lateinit var tvLoadMsg: TextView
    private lateinit var tvHdrTitle: TextView; private lateinit var tvThemeBtn: TextView; private lateinit var tvLangBtn: TextView; private lateinit var tvPill: TextView
    private lateinit var c1Card: LinearLayout; private lateinit var c2Card: LinearLayout; private lateinit var c3Card: LinearLayout; private lateinit var c4Card: LinearLayout
    private lateinit var t1: TextView; private lateinit var t2: TextView; private lateinit var t3: TextView; private lateinit var t4: TextView
    private lateinit var tvSch: TextView; private lateinit var tvPerm: TextView; private lateinit var tvTok: TextView; private lateinit var tvSrv: TextView; private lateinit var tvLanUrl: TextView; private lateinit var cbLan: CheckBox
    private lateinit var tvKeyHint: TextView; private lateinit var tvData: TextView; private lateinit var tvDash: TextView
    private lateinit var bCopy: Button; private lateinit var bReset: Button; private lateinit var bSrv: Button
    private lateinit var bNotif: Button; private lateinit var bExact: Button; private lateinit var bSaveKey: Button; private lateinit var bFetch: Button
    private lateinit var etKey: EditText; private lateinit var cbAuto: CheckBox; private lateinit var cbBlur: CheckBox
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000L) } }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(bg: String, st: String, r: Int) = GradientDrawable().apply { setColor(Color.parseColor(bg)); setStroke(dp(1), Color.parseColor(st)); cornerRadius = dp(r).toFloat() }
    private fun press(v: View) {
        v.setOnTouchListener { view, ev ->
            if (view.isEnabled) when (ev.action) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.85f).setDuration(80L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(140L).start()
            }
            false
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Notifier.init(this)
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        if (Prefs.isSrvOn(this)) BridgeService.start(this)

        val animIn = { v: View, d: Long -> v.alpha = 0f; v.translationY = dp(16).toFloat(); v.animate().alpha(1f).translationY(0f).setDuration(320L).setStartDelay(d).setInterpolator(DecelerateInterpolator()).start() }
        val card = { delay: Long -> LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutTransition = LayoutTransition(); setPadding(dp(15), dp(13), dp(15), dp(13)); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(11) }; animIn(this, delay) } }
        val btn = { Button(this).apply { isAllCaps = false; textSize = 13f; setPadding(dp(14), dp(8), dp(14), dp(8)); minHeight = dp(38); press(this) } }
        val ttl = { TextView(this).apply { textSize = 14f; setTypeface(null, Typeface.BOLD); setPadding(0, 0, 0, dp(6)) } }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(22)) }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(12)); animIn(this, 0L) }
        tvHdrTitle = TextView(this).apply { text = "✈ Abroad Log"; textSize = 19.5f; setTypeface(null, Typeface.BOLD); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        hdr.addView(tvHdrTitle)

        tvThemeBtn = TextView(this).apply { textSize = 12f; setTypeface(null, Typeface.BOLD); setPadding(dp(10), dp(5), dp(10), dp(5)); layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }; press(this); setOnClickListener { Prefs.setThemeMode(this@MainActivity, (Prefs.themeMode(this@MainActivity) + 1) % 3); val next = Prefs.isLight(this@MainActivity); backdrop.animateThemeTo(next); applyTheme(animate = true) } }
        tvLangBtn = TextView(this).apply { textSize = 11.5f; setTypeface(null, Typeface.BOLD); setPadding(dp(10), dp(5), dp(10), dp(5)); layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }; press(this); setOnClickListener { Prefs.setLangMode(this@MainActivity, (Prefs.langMode(this@MainActivity) + 1) % 3); Thread { AbroadWidgetProvider.updateAll(this@MainActivity) }.start(); applyTexts(); refresh() } }
        tvPill = TextView(this).apply { textSize = 11.5f; setTypeface(null, Typeface.BOLD); setPadding(dp(10), dp(5), dp(10), dp(5)) }
        hdr.addView(tvThemeBtn); hdr.addView(tvLangBtn); hdr.addView(tvPill); root.addView(hdr)

        c1Card = card(50L).apply {
            t1 = ttl(); addView(t1)
            tvSch = TextView(this@MainActivity).apply { textSize = 14.5f; setTypeface(null, Typeface.BOLD); setPadding(0, 0, 0, dp(6)) }; addView(tvSch)
            tvPerm = TextView(this@MainActivity).apply { textSize = 12f }; addView(tvPerm)
            bNotif = btn().apply { setOnClickListener { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } }
            bExact = btn().apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) } }
            addView(LinearLayout(this@MainActivity).apply { setPadding(0, dp(6), 0, 0); addView(bNotif); addView(bExact) })
        }
        root.addView(c1Card)

        c2Card = card(100L).apply {
            t2 = ttl(); addView(t2)
            tvTok = TextView(this@MainActivity).apply { textSize = 14.5f; typeface = Typeface.MONOSPACE; setPadding(dp(11), dp(10), dp(11), dp(10)) }; addView(tvTok)
            addView(LinearLayout(this@MainActivity).apply {
                setPadding(0, dp(8), 0, dp(6))
                bCopy = btn().apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f); setOnClickListener { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Token", Prefs.fmtToken(Prefs.getToken(this@MainActivity)))); Toast.makeText(this@MainActivity, Prefs.tr(this@MainActivity, "Token disalin!", "Token copied!"), Toast.LENGTH_SHORT).show() } }
                bReset = btn().apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { Prefs.regenToken(this@MainActivity); refresh() } }
                bSrv = btn().apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { val n = !Prefs.isSrvOn(this@MainActivity); Prefs.setSrvOn(this@MainActivity, n); if (n) BridgeService.start(this@MainActivity) else BridgeService.stop(this@MainActivity); Thread { AbroadWidgetProvider.updateAll(this@MainActivity) }.start(); refresh() } }
                addView(bCopy); addView(bReset); addView(bSrv)
            })
            tvSrv = TextView(this@MainActivity).apply { textSize = 12f }; addView(tvSrv)
            cbLan = CheckBox(this@MainActivity).apply { textSize = 12.5f; isChecked = Prefs.isLan(this@MainActivity); setOnCheckedChangeListener { _, on -> Prefs.setLan(this@MainActivity, on); BridgeService.restartSrv(this@MainActivity); refresh() } }; addView(cbLan)
            tvLanUrl = TextView(this@MainActivity).apply { textSize = 12f; typeface = Typeface.MONOSPACE; setPadding(0, dp(2), 0, 0); setOnClickListener { val ip = localLanIps().firstOrNull() ?: return@setOnClickListener; val u = "http://$ip:8765"; (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Bridge URL", u)); Toast.makeText(this@MainActivity, Prefs.tr(this@MainActivity, "Alamat disalin: $u", "Copied: $u"), Toast.LENGTH_SHORT).show() } }; addView(tvLanUrl)
        }
        root.addView(c2Card)

        c3Card = card(150L).apply {
            t3 = ttl(); addView(t3)
            etKey = EditText(this@MainActivity).apply {
                textSize = 14f; isSingleLine = true; privateImeOptions = "nm"; isSaveEnabled = false
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                if (Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                transformationMethod = PartialMaskMethod(); setText(Prefs.getKey(this@MainActivity)); setPadding(dp(11), dp(10), dp(11), dp(10))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: Editable?) { validateKeyInput() }
                })
            }
            addView(etKey)
            tvKeyHint = TextView(this@MainActivity).apply { textSize = 11.5f; setPadding(dp(2), dp(5), dp(2), dp(4)) }; addView(tvKeyHint)
            cbAuto = CheckBox(this@MainActivity).apply { textSize = 12.5f; isChecked = Prefs.isAuto(this@MainActivity); setOnCheckedChangeListener { _, on -> Prefs.setAuto(this@MainActivity, on) } }; addView(cbAuto)
            addView(LinearLayout(this@MainActivity).apply {
                setPadding(0, dp(4), 0, dp(6))
                bSaveKey = btn().apply {
                    setOnClickListener {
                        val cand = etKey.text.toString().trim()
                        if (!cand.matches(Regex("^[A-Za-z0-9]{16}$")) || verifyingKey) return@setOnClickListener
                        verifyingKey = true; validateKeyInput()
                        setLoading(true, Prefs.tr(this@MainActivity, "Memverifikasi API Key...", "Verifying API Key..."))
                        ex.execute {
                            val (ok, msg) = TornClient.verifyKey(this@MainActivity, cand)
                            h.post {
                                verifyingKey = false; setLoading(false)
                                if (ok) { Prefs.setKey(this@MainActivity, cand); Prefs.setKeyVerified(this@MainActivity, true); Prefs.setFirstRun(this@MainActivity, true); Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show() }
                                else Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                                validateKeyInput(if (!ok) msg else null)
                            }
                        }
                    }
                }
                bFetch = btn().apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) }
                    setOnClickListener {
                        val cur = etKey.text.toString().trim(); val saved = Prefs.getKey(this@MainActivity)
                        if (cur.isNotEmpty() && cur != saved) {
                            if (!cur.matches(Regex("^[A-Za-z0-9]{16}$"))) { Toast.makeText(this@MainActivity, Prefs.tr(this@MainActivity, "API Key harus tepat 16 huruf/angka.", "API Key must be 16 letters/digits."), Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                            setLoading(true, Prefs.tr(this@MainActivity, "Memverifikasi & mengambil data...", "Verifying & fetching data..."))
                            ex.execute {
                                val (ok, vMsg) = TornClient.verifyKey(this@MainActivity, cur)
                                val res = if (ok) { Prefs.setKey(this@MainActivity, cur); Prefs.setKeyVerified(this@MainActivity, true); TornClient.fetchNow(this@MainActivity) } else vMsg
                                h.post { setLoading(false); tvData.text = res; validateKeyInput(if (!ok) vMsg else null); refresh() }
                            }
                        } else if (saved.isBlank()) Toast.makeText(this@MainActivity, Prefs.tr(this@MainActivity, "Isi dan verifikasi API Key dulu.", "Enter and verify API Key first."), Toast.LENGTH_SHORT).show()
                        else { setLoading(true, Prefs.tr(this@MainActivity, "Memanggil Torn API...", "Fetching Torn API...")); ex.execute { val r = TornClient.fetchNow(this@MainActivity); h.post { setLoading(false); tvData.text = r; refresh() } } }
                    }
                }
                addView(bSaveKey); addView(bFetch)
            })
            tvData = TextView(this@MainActivity).apply { textSize = 12f }; addView(tvData)
        }
        root.addView(c3Card)

        c4Card = card(200L).apply {
            t4 = ttl(); addView(t4)
            cbBlur = CheckBox(this@MainActivity).apply { textSize = 12.5f; isChecked = Prefs.isBlur(this@MainActivity); setOnCheckedChangeListener { _, on -> Prefs.setBlur(this@MainActivity, on); backdrop.invalidate(); applyTheme(animate = false) } }; addView(cbBlur)
            tvDash = TextView(this@MainActivity).apply { textSize = 12.5f; typeface = Typeface.MONOSPACE; setPadding(dp(11), dp(10), dp(11), dp(10)); setLineSpacing(0f, 1.28f) }; addView(tvDash)
        }
        root.addView(c4Card)

        scroll = ScrollView(this).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
            addView(root)
            setOnApplyWindowInsetsListener { v, ins ->
                if (Build.VERSION.SDK_INT >= 30) { val b2 = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()); v.setPadding(b2.left, b2.top, b2.right, b2.bottom) }
                else { @Suppress("DEPRECATION") v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom) }
                ins
            }
        }
        loadCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; minimumWidth = dp(220); setPadding(dp(26), dp(22), dp(26), dp(20))
            layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)
            addView(GoogleSpinnerView(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)) })
            tvLoadMsg = TextView(this@MainActivity).apply { textSize = 13.5f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER; maxLines = 2; layoutParams = LinearLayout.LayoutParams(-2, -2); setPadding(0, dp(12), 0, 0) }
            addView(tvLoadMsg)
        }
        loadingOverlay = FrameLayout(this).apply { visibility = View.GONE; isClickable = true; isFocusable = true; addView(loadCard) }
        backdrop = BackdropView(this)
        setContentView(FrameLayout(this).apply { addView(backdrop, FrameLayout.LayoutParams(-1, -1)); addView(scroll, FrameLayout.LayoutParams(-1, -1)); addView(loadingOverlay, FrameLayout.LayoutParams(-1, -1)) })
        applyTexts(); applyTheme(animate = false); refresh()
    }

    private fun validateKeyInput(serverError: String? = null) {
        val light = Prefs.isLight(this); val inputHex = if (light) "#EBF2FA" else "#111720"; val defStroke = if (light) "#B8CBE0" else "#2C3848"; val textSec = if (light) "#475569" else "#93A0B3"
        val raw = etKey.text.toString(); val txt = raw.trim(); val saved = Prefs.getKey(this); val okChars = txt.all { it.isLetterOrDigit() }
        if (serverError != null) {
            etKey.background = box(inputHex, "#E57373", 10); tvKeyHint.text = "✕ $serverError"; tvKeyHint.setTextColor(Color.parseColor("#E57373"))
            bSaveKey.isEnabled = !verifyingKey && txt.length == 16 && okChars; bSaveKey.alpha = if (bSaveKey.isEnabled) 1f else 0.45f; return
        }
        when {
            txt.isEmpty() -> { etKey.background = box(inputHex, defStroke, 10); tvKeyHint.text = Prefs.tr(this, "Isi tepat 16 karakter huruf/angka Torn API Key", "Enter exact 16-char alphanumeric Torn API Key"); tvKeyHint.setTextColor(Color.parseColor(textSec)); bSaveKey.isEnabled = false }
            !okChars || raw != txt -> { etKey.background = box(inputHex, "#E57373", 10); tvKeyHint.text = Prefs.tr(this, "Format salah: hanya huruf & angka tanpa spasi/simbol", "Invalid format: letters & digits only"); tvKeyHint.setTextColor(Color.parseColor("#E57373")); bSaveKey.isEnabled = false }
            txt.length < 16 -> { etKey.background = box(inputHex, "#D97706", 10); tvKeyHint.text = Prefs.tr(this, "Kurang ${16 - txt.length} karakter lagi (${txt.length}/16)", "Need ${16 - txt.length} more chars (${txt.length}/16)"); tvKeyHint.setTextColor(Color.parseColor("#D97706")); bSaveKey.isEnabled = false }
            txt.length > 16 -> { etKey.background = box(inputHex, "#E57373", 10); tvKeyHint.text = Prefs.tr(this, "Kelebihan karakter: maksimal 16 (${txt.length}/16)", "Too long: max 16 chars (${txt.length}/16)"); tvKeyHint.setTextColor(Color.parseColor("#E57373")); bSaveKey.isEnabled = false }
            txt == saved && Prefs.isKeyVerified(this) -> { etKey.background = box(inputHex, if (light) "#059669" else "#3DDC84", 10); tvKeyHint.text = Prefs.tr(this, "✓ Key aktif & terverifikasi (16/16)", "✓ Key active & verified (16/16)"); tvKeyHint.setTextColor(Color.parseColor(if (light) "#059669" else "#3DDC84")); bSaveKey.isEnabled = false }
            else -> { etKey.background = box(inputHex, if (light) "#0284C7" else "#5BB6D6", 10); tvKeyHint.text = Prefs.tr(this, "✓ Format 16/16 valid — ketuk Simpan Key untuk verifikasi", "✓ Valid 16/16 format — tap Save Key to verify"); tvKeyHint.setTextColor(Color.parseColor(if (light) "#0284C7" else "#5BB6D6")); bSaveKey.isEnabled = !verifyingKey }
        }
        bSaveKey.alpha = if (bSaveKey.isEnabled) 1f else 0.45f
    }

    private fun applyTexts() {
        val t = { id: String, en: String -> Prefs.tr(this, id, en) }
        tvLangBtn.text = when (Prefs.langMode(this)) { 1 -> "ID"; 2 -> "EN"; else -> if (Prefs.isEn(this)) "A·EN" else "A·ID" }
        t1.text = t("Status Penerbangan & Izin", "Flight Status & Permissions")
        bNotif.text = t("Izin Notifikasi", "Allow Notifications"); bExact.text = t("Izin Alarm Tepat", "Allow Exact Alarms")
        t2.text = t("Koneksi TamperMonkey (127.0.0.1:8765)", "TamperMonkey Bridge (127.0.0.1:8765)")
        bCopy.text = t("Salin Token", "Copy Token"); bReset.text = t("Ganti", "Reset"); cbLan.text = t("Izinkan lintas device (Wi-Fi / Hotspot)", "Allow cross-device (Wi-Fi / Hotspot)")
        t3.text = t("Panggil Data Baru (Torn API v2)", "Fetch New Data (Torn API v2)")
        etKey.hint = t("Torn API Key (16 karakter)", "Torn API Key (16 chars)")
        cbAuto.text = t("Auto-cek 60 dtk (jeda saat browser aktif)", "Auto-check 60s (pauses when browser active)")
        bSaveKey.text = t("Simpan Key", "Save Key"); bFetch.text = t("Ambil Data Baru", "Fetch New Data")
        t4.text = t("Dashboard & Tampilan", "Dashboard & Appearance")
        cbBlur.text = t("Efek Blur & Latar Animasi", "Blur Effect & Animated Sky")
        tvLoadMsg.text = t("Memanggil Torn API...", "Fetching Torn API...")
        validateKeyInput()
    }

    private fun applyTheme(animate: Boolean, lightOverride: Boolean? = null) {
        val light = lightOverride ?: Prefs.isLight(this); val blur = Prefs.isBlur(this)
        val bgHex = if (light) "#DCE9F8" else "#0B1018"; val cardHex = if (light) (if (blur) "#CCFFFFFF" else "#FFFFFF") else (if (blur) "#C8161E29" else "#181E27")
        val strokeHex = if (light) "#B8CBE0" else "#2C3848"; val inputHex = if (light) "#EBF2FA" else "#111720"
        val textPri = if (light) "#0F172A" else "#E8EBF0"; val textSec = if (light) "#475569" else "#93A0B3"; val accentHex = if (light) "#0284C7" else "#5BB6D6"
        val secBtnBg = if (light) "#E2E8F0" else "#1F2733"

        tvThemeBtn.text = when (Prefs.themeMode(this)) { 1 -> "🌙"; 2 -> "☀"; else -> if (light) "A☀" else "A🌙" }
        tvHdrTitle.setTextColor(Color.parseColor(accentHex))
        listOf(tvThemeBtn, tvLangBtn).forEach { it.setTextColor(Color.parseColor(accentHex)); it.background = box(cardHex, strokeHex, 99) }
        listOf(c1Card, c2Card, c3Card, c4Card).forEach { it.background = box(cardHex, strokeHex, 16) }
        loadCard.background = box(if (light) "#F8FAFC" else "#181E27", strokeHex, 20); tvLoadMsg.setTextColor(Color.parseColor(textPri))
        loadingOverlay.setBackgroundColor(Color.parseColor(if (light) "#550F172A" else "#77000000"))
        listOf(t1, t2, t3, t4).forEach { it.setTextColor(Color.parseColor(textPri)) }
        listOf(bCopy, bFetch).forEach { it.setTextColor(Color.WHITE); it.background = box(accentHex, accentHex, 10) }
        listOf(bReset, bSrv, bNotif, bExact, bSaveKey).forEach { it.setTextColor(Color.parseColor(textPri)); it.background = box(secBtnBg, strokeHex, 10) }
        tvTok.setTextColor(Color.parseColor(if (light) "#059669" else "#3DDC84")); tvTok.background = box(inputHex, strokeHex, 10)
        etKey.setTextColor(Color.parseColor(textPri)); etKey.setHintTextColor(Color.parseColor(textSec))
        tvDash.setTextColor(Color.parseColor(textPri)); tvDash.background = box(inputHex, strokeHex, 10)
        tvSrv.setTextColor(Color.parseColor(textSec)); tvData.setTextColor(Color.parseColor(textSec)); cbLan.setTextColor(Color.parseColor(textPri)); tvLanUrl.setTextColor(Color.parseColor(accentHex))
        cbAuto.setTextColor(Color.parseColor(textPri)); cbBlur.setTextColor(Color.parseColor(textPri))
        validateKeyInput()
        window.statusBarColor = Color.parseColor(bgHex); window.navigationBarColor = Color.parseColor(bgHex)
        scroll.post { try { if (Build.VERSION.SDK_INT >= 30) { val fl = if (light) (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) else 0; window.insetsController?.setSystemBarsAppearance(fl, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) } } catch (_: Exception) {} }
        if (animate) listOf(c1Card, c2Card, c3Card, c4Card).forEach { it.animate().alpha(0.92f).setDuration(120L).withEndAction { it.animate().alpha(1f).setDuration(240L).start() }.start() }
        refresh()
    }

    private fun setLoading(show: Boolean, msg: String = Prefs.tr(this, "Memanggil Torn API...", "Fetching Torn API...")) {
        if (Build.VERSION.SDK_INT >= 31) scroll.setRenderEffect(if (show && Prefs.isBlur(this)) RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP) else null)
        if (show) { tvLoadMsg.text = msg; loadCard.requestLayout(); loadingOverlay.alpha = 0f; loadingOverlay.visibility = View.VISIBLE; loadingOverlay.animate().alpha(1f).setDuration(180L).start() }
        else loadingOverlay.animate().alpha(0f).setDuration(160L).withEndAction { loadingOverlay.visibility = View.GONE }.start()
    }

    override fun onResume() {
        super.onResume(); backdrop.setThemeInstant(Prefs.isLight(this)); applyTexts(); applyTheme(false); backdrop.startAnim(); h.post(tick)
        ex.execute { if (WeatherClient.refreshIfNeeded(this@MainActivity)) h.post { backdrop.syncWeather(); refresh() } }
    }
    override fun onPause() { super.onPause(); backdrop.stopAnim(); h.removeCallbacks(tick) }
    override fun onDestroy() { pulseAnim?.cancel(); super.onDestroy() }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val l = if (Prefs.themeMode(this) == 0) (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES else Prefs.isLight(this)
        backdrop.animateThemeTo(l); applyTexts(); applyTheme(true, l); Thread { AbroadWidgetProvider.updateAll(this@MainActivity) }.start()
    }

    private fun fmtAgo(now: Long, t: Long) = if (t <= 0L) Prefs.tr(this, "belum pernah", "never") else "${(now - t).coerceAtLeast(0)} ${Prefs.tr(this, "dtk lalu", "s ago")}"
    private fun refresh() {
        val now = System.currentTimeMillis() / 1000L; val on = Prefs.isSrvOn(this); val light = Prefs.isLight(this)
        tvPill.text = if (on) Prefs.tr(this, "● AKTIF", "● ACTIVE") else Prefs.tr(this, "○ MATI", "○ OFF")
        tvPill.setTextColor(Color.parseColor(if (on) (if (light) "#059669" else "#3DDC84") else "#E57373"))
        tvPill.background = GradientDrawable().apply { setColor(Color.parseColor(if (on) (if (light) "#D1FAE5" else "#173126") else (if (light) "#FEE2E2" else "#331D22"))); cornerRadius = dp(99).toFloat() }
        if (on && pulseAnim == null) { pulseAnim = ObjectAnimator.ofFloat(tvPill, "alpha", 1f, 0.55f).apply { duration = 1100L; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start() } }
        else if (!on) { pulseAnim?.cancel(); pulseAnim = null; tvPill.alpha = 1f }
        bSrv.text = if (on) Prefs.tr(this, "Matikan", "Stop") else Prefs.tr(this, "Nyalakan", "Start")
        tvTok.text = Prefs.fmtToken(Prefs.getToken(this))
        val ips = localLanIps(); tvLanUrl.text = if (!Prefs.isLan(this)) Prefs.tr(this, "Mode lokal saja (127.0.0.1:8765)", "Local only (127.0.0.1:8765)") else if (ips.isEmpty()) Prefs.tr(this, "Lintas device aktif • Hubungkan Wi-Fi/Hotspot", "Cross-device on • Connect Wi-Fi/Hotspot") else Prefs.tr(this, "Alamat lintas device: http://${ips.first()}:8765 (tap salin)", "Cross-device URL: http://${ips.first()}:8765 (tap to copy)"); tvSrv.text = "${Prefs.tr(this, "Ping script", "Script ping")}: ${fmtAgo(now, Prefs.lastPing(this))} • ${Prefs.tr(this, "Sinkron", "Sync")}: ${fmtAgo(now, Prefs.lastBrowserSync(this))}"
        val nOk = Notifier.canNotify(this); val eOk = AlarmScheduler.canExact(this)
        tvPerm.text = "${Prefs.tr(this, "Notifikasi", "Notifications")}: ${if (nOk) "OK" else Prefs.tr(this, "Belum", "Off")} • ${Prefs.tr(this, "Alarm Tepat", "Exact Alarm")}: ${if (eOk) "OK" else Prefs.tr(this, "Belum", "Off")}"
        tvPerm.setTextColor(Color.parseColor(if (nOk && eOk) (if (light) "#059669" else "#7BC47F") else "#D97706"))
        bNotif.visibility = if (nOk) View.GONE else View.VISIBLE; bExact.visibility = if (eOk || Build.VERSION.SDK_INT < 31) View.GONE else View.VISIBLE
        val s = Prefs.getSched(this)
        val borderCol = when { s != null && s.eta > now -> if (light) "#10B981" else "#275E46"; Prefs.playerKind(this) == "abroad" -> if (light) "#0284C7" else "#2A4D82"; else -> if (light) "#B8CBE0" else "#2C3848" }
        (c1Card.background as? GradientDrawable)?.setStroke(dp(1), Color.parseColor(borderCol))
        if (s != null && s.eta > now) {
            val left = s.eta - now; val clk = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(s.eta * 1000L))
            tvSch.text = "✈ ${Prefs.tr(this, "Terbang ke", "Flying to")} ${s.dest.ifBlank { Prefs.tr(this, "Tujuan", "Dest") }} • ${left / 60}m ${left % 60}s (${Prefs.tr(this, "tiba $clk, -${s.lead}s", "ETA $clk, -${s.lead}s")})"
            tvSch.setTextColor(Color.parseColor(if (light) "#059669" else "#3DDC84"))
        } else {
            val k = Prefs.playerKind(this); val st = Prefs.playerState(this); val d = Prefs.playerDest(this)
            tvSch.text = if (k == "abroad") "✈ ${Prefs.tr(this, "Di", "In")} ${d.ifBlank { Prefs.tr(this, "Luar Negeri", "Abroad") }} ($st)" else if (k == "home") "● ${Prefs.tr(this, "Di Torn City", "In Torn City")} ($st)" else Prefs.tr(this, "Belum ada jadwal penerbangan aktif.", "No active flight schedule.")
            tvSch.setTextColor(Color.parseColor(if (k == "abroad") (if (light) "#0284C7" else "#4F9DFF") else (if (light) "#334155" else "#C4CDDA")))
        }
        val ld = Prefs.getData(this); tvData.text = if (ld.isNotBlank()) ld else Prefs.tr(this, "Belum ada data API ditarik.", "No API data fetched yet.")
        val wCity = Prefs.weatherCity(this); val wDesc = WeatherClient.describe(this, Prefs.weatherCode(this)); val wCc = Prefs.weatherCloud(this)
        tvDash.text = buildString {
            append("${Prefs.tr(this@MainActivity, "Versi", "Version")}: v2.6.0 • Port: 127.0.0.1:8765\n")
            if (wCity.isNotBlank()) append("${Prefs.tr(this@MainActivity, "Cuaca", "Weather")}: $wCity • $wDesc ($wCc%)\n")
            val modeTxt = if (now - Prefs.lastBrowserSync(this@MainActivity) < 180) Prefs.tr(this@MainActivity, "Browser Aktif (API Hemat)", "Browser Active (API Saver)") else "Standby"
            append("Mode : $modeTxt\n")
            if (Prefs.playerAt(this@MainActivity) > 0) append("TORN : ${Prefs.playerState(this@MainActivity)} ${Prefs.playerDest(this@MainActivity)}\n")
            append("\n${Prefs.tr(this@MainActivity, "Transaksi Abroad Terbaru:", "Latest Abroad Transactions:")}\n")
            val arr = try { JSONArray(Prefs.getRecentLogs(this@MainActivity)) } catch (_: Exception) { JSONArray() }
            if (arr.length() == 0) append("- ${Prefs.tr(this@MainActivity, "Belum ada transaksi", "No transactions yet")}\n")
            else for (i in 0 until arr.length().coerceAtMost(5)) {
                val o = arr.optJSONObject(i) ?: continue
                val tStr = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(o.optLong("t", 0L) * 1000L))
                val tot = o.optLong("total", -1L)
                append("• $tStr ${o.optString("text", "")}${if (tot >= 0) " ($${String.format(Locale.US, "%,d", tot)})" else ""}\n")
            }
        }.trimEnd()
    }
}
