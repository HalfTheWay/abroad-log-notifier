package com.abroadlog.notifier

import android.Manifest
import android.animation.LayoutTransition
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.content.pm.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.*
import org.json.*
import java.io.*
import java.net.*
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

data class FlightSchedule(val eta: Long, val dest: String, val lead: Int, val lang: String, val demo: Boolean, val source: String)

object Prefs {
    private const val CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("abroad_log_prefs", Context.MODE_PRIVATE)
    fun isEn(c: Context) = sp(c).getBoolean("lang_en", false)
    fun setEn(c: Context, en: Boolean) = sp(c).edit().putBoolean("lang_en", en).apply()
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
    fun isAuto(c: Context) = sp(c).getBoolean("auto_poll", false)
    fun setAuto(c: Context, on: Boolean) = sp(c).edit().putBoolean("auto_poll", on).apply()
    fun getData(c: Context) = sp(c).getString("last_data", "") ?: ""
    fun setData(c: Context, s: String) = sp(c).edit().putString("last_data", s).apply()
    fun seenLogs(c: Context) = sp(c).getStringSet("seen_logs", emptySet())?.toMutableSet() ?: mutableSetOf()
    fun saveLogs(c: Context, s: Set<String>) = sp(c).edit().putStringSet("seen_logs", s.toList().takeLast(200).toSet()).apply()
    fun isFirstRun(c: Context) = sp(c).getBoolean("first_run", true)
    fun setFirstRun(c: Context, f: Boolean) = sp(c).edit().putBoolean("first_run", f).apply()
}

object Notifier {
    const val CH_SVC = "abroad_svc"; const val CH_ALT = "abroad_alt"; const val ID_SVC = 1001
    private fun planeBmp(c: Context): Bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
        val cv = Canvas(this); cv.drawColor(Color.parseColor("#181E27"))
        c.getDrawable(R.drawable.ic_plane)?.let { d -> d.setTint(Color.parseColor("#5BB6D6")); d.setBounds(24, 24, 104, 104); d.draw(cv) }
    }
    fun init(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CH_SVC) == null) nm.createNotificationChannel(NotificationChannel(CH_SVC, "Bridge Service", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        if (nm.getNotificationChannel(CH_ALT) == null) nm.createNotificationChannel(NotificationChannel(CH_ALT, "TORN Alerts", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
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
    fun show(c: Context, id: Int, title: String, body: String) {
        init(c); if (!canNotify(c)) return
        val pi = PendingIntent.getActivity(c, id, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.torn.com/page.php?sid=travel")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CH_ALT).setSmallIcon(R.drawable.ic_plane).setColor(Color.parseColor("#181E27")).setLargeIcon(planeBmp(c))
            .setContentTitle(title).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(pi).setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, n)
    }
}

object AlarmScheduler {
    const val ACT_LEAD = "com.abroadlog.notifier.LEAD"; const val ACT_LAND = "com.abroadlog.notifier.LAND"
    fun canExact(c: Context) = Build.VERSION.SDK_INT < 31 || (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    fun schedule(c: Context, s: FlightSchedule): Boolean {
        val now = System.currentTimeMillis() / 1000L; if (s.eta <= now) return false
        val ex = Prefs.getSched(c)
        if (!s.demo && ex != null && !ex.demo && kotlin.math.abs(ex.eta - s.eta) <= 3 && ex.dest == s.dest && ex.lead == s.lead) return true
        cancel(c, updateWidget = false); Prefs.saveSched(c, s)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager; val exact = canExact(c)
        val tLead = (s.eta - s.lead) * 1000L; val tLand = s.eta * 1000L
        if (tLead > System.currentTimeMillis()) setAl(am, exact, tLead, pi(c, ACT_LEAD, 2001, s))
        else if (s.eta - now >= 3) { val m = AlarmReceiver.msg(false, s.dest, (s.eta - now).toInt(), s.lang, s.demo); Notifier.show(c, 3001, m.first, m.second) }
        setAl(am, exact, tLand, pi(c, ACT_LAND, 2002, s))
        Thread { AbroadWidgetProvider.updateAll(c) }.start()
        return true
    }
    fun cancel(c: Context, updateWidget: Boolean = true) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pi(c, ACT_LEAD, 2001, null)); am.cancel(pi(c, ACT_LAND, 2002, null)); Prefs.clearSched(c)
        if (updateWidget) Thread { AbroadWidgetProvider.updateAll(c) }.start()
    }
    private fun setAl(am: AlarmManager, ex: Boolean, ms: Long, p: PendingIntent) = if (ex) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p)
    private fun pi(c: Context, act: String, req: Int, s: FlightSchedule?): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).apply { action = act; if (s != null) { putExtra("dest", s.dest); putExtra("lead", s.lead); putExtra("lang", s.lang); putExtra("demo", s.demo) } }
        return PendingIntent.getBroadcast(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val land = i.action == AlarmScheduler.ACT_LAND
        val (t, b) = msg(land, i.getStringExtra("dest") ?: "", i.getIntExtra("lead", 30), i.getStringExtra("lang") ?: "id", i.getBooleanExtra("demo", false))
        Notifier.show(c, if (land) 3002 else 3001, t, b)
        if (land) { Prefs.clearSched(c); Thread { AbroadWidgetProvider.updateAll(c) }.start() }
    }
    companion object {
        fun msg(land: Boolean, d: String, lead: Int, lang: String, demo: Boolean): Pair<String, String> {
            val en = lang == "en"; val p = d.ifBlank { "Torn City" }
            if (!land) {
                if (demo) return if (en) "Abroad Log test" to "Landing in $p in about $lead seconds (test)." else "Tes Abroad Log" to "Mendarat di $p sekitar $lead detik lagi (tes)."
                return if (en) "Almost landed ✈" to (if (d.isNotBlank()) "Landing in $p in about $lead seconds." else "Landing in about $lead seconds.") else "Hampir mendarat ✈" to (if (d.isNotBlank()) "Mendarat di $p sekitar $lead detik lagi." else "Mendarat sekitar $lead detik lagi.")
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
            if (Prefs.getKey(c).isNotBlank()) {
                val p = goAsync()
                Thread { try { TornClient.fetchNow(c) } finally { updateAll(c); p.finish() } }.start()
            } else updateAll(c)
        }
    }
    companion object {
        const val ACT_REFRESH = "com.abroadlog.notifier.WIDGET_REFRESH"
        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, AbroadWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val now = System.currentTimeMillis() / 1000L
            val s = Prefs.getSched(c); val kind = Prefs.playerKind(c); val dest = Prefs.playerDest(c)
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
            rv.setTextViewText(R.id.widget_title, title)
            rv.setTextViewText(R.id.widget_sub, sub)
            rv.setInt(R.id.widget_icon, "setColorFilter", Color.parseColor(col))
            val openPi = PendingIntent.getActivity(c, 5001, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val refPi = PendingIntent.getBroadcast(c, 5002, Intent(c, AbroadWidgetProvider::class.java).apply { action = ACT_REFRESH }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            rv.setOnClickPendingIntent(R.id.widget_root, openPi)
            rv.setOnClickPendingIntent(R.id.widget_refresh, refPi)
            mgr.updateAppWidget(ids, rv)
        }
    }
}

class HttpServer(private val ctx: Context) {
    @Volatile private var run = false
    private var ss: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    fun start() {
        if (run) return; run = true
        Thread {
            try {
                ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 8765), 50) }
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
                val seen = Prefs.seenLogs(ctx)
                if (id.isNotEmpty() && !seen.add("n:$id")) { replyJson(s, 200, JSONObject().put("ok", true).put("dedup", true)); return }
                if (id.isNotEmpty()) Prefs.saveLogs(ctx, seen)
                replyJson(s, 200, JSONObject().put("ok", true))
                pool.execute { Notifier.show(ctx, (System.currentTimeMillis() % 80000).toInt() + 6000, j.optString("title", "Abroad Log"), j.optString("body", "")) }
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
    fun fetchNow(c: Context): String {
        val key = Prefs.getKey(c); if (key.isBlank()) return Prefs.tr(c, "API Key Torn belum diisi.", "Torn API Key is empty.")
        return try {
            val enc = URLEncoder.encode(key, "UTF-8")
            val basic = get("https://api.torn.com/v2/user/basic?key=$enc&comment=AbroadLogApp")
            val travel = get("https://api.torn.com/v2/user/travel?key=$enc&comment=AbroadLogApp")
            val log = get("https://api.torn.com/v2/user/log?log=4201,4211&limit=10&sort=desc&key=$enc&comment=AbroadLogApp")
            for (r in listOf(basic, travel, log)) r.optJSONObject("error")?.let {
                if (it.optInt("code") in listOf(1, 2, 10, 18)) Prefs.setAuto(c, false)
                return "Torn API Error ${it.optInt("code")}: ${it.optString("error")}".also { m -> Prefs.setData(c, m) }
            }
            val now = System.currentTimeMillis() / 1000L
            val st = basic.optJSONObject("profile")?.optJSONObject("status")
            val state = st?.optString("state", "-") ?: "-"; val desc = st?.optString("description", "") ?: ""
            val tr = travel.optJSONObject("travel"); val dest = tr?.optString("destination", "") ?: ""
            val eta = tr?.optLong("arrival_at", 0L)?.takeIf { it > 0 } ?: tr?.optLong("time_left", 0L)?.takeIf { it > 0 }?.plus(now) ?: (st?.optLong("until", 0L) ?: 0L)
            val kind = when {
                state.equals("traveling", true) -> "fly"
                state.equals("abroad", true) || (dest.isNotBlank() && !dest.equals("Torn", true) && eta <= now) -> "abroad"
                else -> "home"
            }
            Prefs.setPlayer(c, kind, state, dest, desc)
            val lang = if (Prefs.isEn(c)) "en" else "id"
            if (kind == "fly" && eta > now) AlarmScheduler.schedule(c, FlightSchedule(eta, dest, 30, lang, false, "torn-api"))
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
                    Notifier.show(c, (System.currentTimeMillis() % 90000).toInt() + 4000, ttl, body)
                }
            }
            if (recent.length() > 0) Prefs.setRecentLogs(c, recent.toString())
            Prefs.saveLogs(c, seen); if (first) Prefs.setFirstRun(c, false)
            AbroadWidgetProvider.updateAll(c)
            val clk = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            "${Prefs.tr(c, "Sinkron", "Synced")} $clk • $state${if (dest.isNotBlank()) " ($dest)" else ""}${if (baru > 0) " • $baru ${Prefs.tr(c, "transaksi baru!", "new!")}" else ""}".also { Prefs.setData(c, it) }
        } catch (e: Exception) { "${Prefs.tr(c, "Gagal", "Failed")}: ${e.message}".also { Prefs.setData(c, it) } }
    }
    private fun get(u: String): JSONObject {
        val c = (URL(u).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
        }
        return try {
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }?.trim().orEmpty()
            if (text.startsWith("{")) JSONObject(text)
            else JSONObject().put("error", JSONObject().put("code", code).put("error", "HTTP $code ${text.take(60)}".trim()))
        } finally { c.disconnect() }
    }
}

class BridgeService : Service() {
    private var srv: HttpServer? = null; private val h = Handler(Looper.getMainLooper()); private val ex = Executors.newSingleThreadExecutor()
    private val task = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis() / 1000L
            AbroadWidgetProvider.updateAll(this@BridgeService)
            if (Prefs.isAuto(this@BridgeService) && Prefs.getKey(this@BridgeService).isNotBlank()) {
                if (now - Prefs.lastBrowserSync(this@BridgeService) >= 180L) ex.execute { TornClient.fetchNow(this@BridgeService) }
                else Prefs.setData(this@BridgeService, Prefs.tr(this@BridgeService, "Mode hemat API: disuplai oleh TamperMonkey browser", "API saver mode: synced from browser script"))
            }
            h.postDelayed(this, 60000L)
        }
    }
    override fun onCreate() {
        super.onCreate(); val n = Notifier.svcNotif(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notifier.ID_SVC, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(Notifier.ID_SVC, n)
        srv = HttpServer(this).apply { start() }; h.postDelayed(task, 3000L)
    }
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY
    override fun onDestroy() { h.removeCallbacks(task); srv?.stop(); ex.shutdownNow(); super.onDestroy() }
    override fun onBind(i: Intent?): IBinder? = null
    companion object { fun start(c: Context) = c.startForegroundService(Intent(c, BridgeService::class.java)); fun stop(c: Context) = c.stopService(Intent(c, BridgeService::class.java)) }
}

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper()); private val ex = Executors.newSingleThreadExecutor()
    private var pulseAnim: ObjectAnimator? = null
    private lateinit var tvPill: TextView; private lateinit var tvSch: TextView; private lateinit var tvPerm: TextView
    private lateinit var tvTok: TextView; private lateinit var tvSrv: TextView; private lateinit var tvData: TextView; private lateinit var tvDash: TextView
    private lateinit var c1Card: LinearLayout; private lateinit var bSrv: Button; private lateinit var bNotif: Button; private lateinit var bExact: Button; private lateinit var etKey: EditText
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000L) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Notifier.init(this)
        window.statusBarColor = Color.parseColor("#12161D"); window.navigationBarColor = Color.parseColor("#12161D")
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        if (Prefs.isSrvOn(this)) BridgeService.start(this)

        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val box = { bg: String, st: String, r: Int -> GradientDrawable().apply { setColor(Color.parseColor(bg)); setStroke(dp(1), Color.parseColor(st)); cornerRadius = dp(r).toFloat() } }
        val press = { v: View ->
            v.setOnTouchListener { view, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.85f).setDuration(80L).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(140L).start()
                }
                false
            }
        }
        val animIn = { v: View, d: Long -> v.alpha = 0f; v.translationY = dp(16).toFloat(); v.animate().alpha(1f).translationY(0f).setDuration(300L).setStartDelay(d).setInterpolator(DecelerateInterpolator()).start() }
        val card = { delay: Long -> LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box("#181E27", "#2C3645", 16); layoutTransition = LayoutTransition(); setPadding(dp(15), dp(13), dp(15), dp(13)); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(11) }; animIn(this, delay) } }
        val btn = { t: String, pri: Boolean -> Button(this).apply { text = t; isAllCaps = false; textSize = 13f; setTextColor(Color.parseColor(if (pri) "#0C1A21" else "#E8EBF0")); background = box(if (pri) "#5BB6D6" else "#1F2733", if (pri) "#5BB6D6" else "#2C3645", 10); setPadding(dp(14), dp(8), dp(14), dp(8)); minHeight = dp(38); press(this) } }
        val ttl = { t: String -> TextView(this).apply { text = t; textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#E8EBF0")); setPadding(0, 0, 0, dp(6)) } }
        val t = { id: String, en: String -> Prefs.tr(this, id, en) }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(22)) }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(12)); animIn(this, 0L) }
        hdr.addView(TextView(this).apply { text = "✈ Abroad Log"; textSize = 19.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#5BB6D6")); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        val tvLang = TextView(this).apply {
            text = if (Prefs.isEn(this@MainActivity)) "EN" else "ID"
            textSize = 11.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#5BB6D6"))
            background = box("#181E27", "#2C3645", 99); setPadding(dp(11), dp(5), dp(11), dp(5))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
            press(this)
            setOnClickListener { Prefs.setEn(this@MainActivity, !Prefs.isEn(this@MainActivity)); Thread { AbroadWidgetProvider.updateAll(this@MainActivity) }.start(); recreate() }
        }
        hdr.addView(tvLang)
        tvPill = TextView(this).apply { textSize = 11.5f; setTypeface(null, Typeface.BOLD); setPadding(dp(11), dp(5), dp(11), dp(5)) }
        hdr.addView(tvPill); root.addView(hdr)

        c1Card = card(50L).apply {
            addView(ttl(t("Status Penerbangan & Izin", "Flight Status & Permissions")))
            tvSch = TextView(this@MainActivity).apply { textSize = 14.5f; setTypeface(null, Typeface.BOLD); setPadding(0, 0, 0, dp(6)) }; addView(tvSch)
            tvPerm = TextView(this@MainActivity).apply { textSize = 12f }; addView(tvPerm)
            bNotif = btn(t("Izin Notifikasi", "Allow Notifications"), false).apply { setOnClickListener { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } }
            bExact = btn(t("Izin Alarm Tepat", "Allow Exact Alarms"), false).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) } }
            addView(LinearLayout(this@MainActivity).apply { setPadding(0, dp(6), 0, 0); addView(bNotif); addView(bExact) })
        }
        root.addView(c1Card)

        val c2 = card(100L).apply {
            addView(ttl(t("Koneksi TamperMonkey (127.0.0.1:8765)", "TamperMonkey Bridge (127.0.0.1:8765)")))
            tvTok = TextView(this@MainActivity).apply { textSize = 14.5f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#3DDC84")); background = box("#12161D", "#2C3645", 10); setPadding(dp(11), dp(10), dp(11), dp(10)) }; addView(tvTok)
            addView(LinearLayout(this@MainActivity).apply {
                setPadding(0, dp(8), 0, dp(6))
                addView(btn(t("Salin Token", "Copy Token"), true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f); setOnClickListener { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Token", Prefs.fmtToken(Prefs.getToken(this@MainActivity)))); Toast.makeText(this@MainActivity, t("Token disalin!", "Token copied!"), Toast.LENGTH_SHORT).show() } })
                addView(btn(t("Ganti", "Reset"), false).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { Prefs.regenToken(this@MainActivity); refresh() } })
                bSrv = btn(t("Matikan", "Stop"), false).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { val n = !Prefs.isSrvOn(this@MainActivity); Prefs.setSrvOn(this@MainActivity, n); if (n) BridgeService.start(this@MainActivity) else BridgeService.stop(this@MainActivity); Thread { AbroadWidgetProvider.updateAll(this@MainActivity) }.start(); refresh() } }
                addView(bSrv)
            })
            tvSrv = TextView(this@MainActivity).apply { textSize = 12f; setTextColor(Color.parseColor("#93A0B3")) }; addView(tvSrv)
        }
        root.addView(c2)

        val c3 = card(150L).apply {
            addView(ttl(t("Panggil Data Baru (Torn API v2)", "Fetch New Data (Torn API v2)")))
            etKey = EditText(this@MainActivity).apply { hint = t("Torn API Key (opsional)", "Torn API Key (optional)"); setHintTextColor(Color.parseColor("#6F7B8D")); setTextColor(Color.parseColor("#E8EBF0")); textSize = 14f; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(Prefs.getKey(this@MainActivity)); background = box("#12161D", "#2C3645", 10); setPadding(dp(11), dp(10), dp(11), dp(10)) }; addView(etKey)
            addView(CheckBox(this@MainActivity).apply { text = t("Auto-cek 60 dtk (jeda otomatis saat browser aktif)", "Auto-check 60s (pauses when browser active)"); textSize = 12.5f; setTextColor(Color.parseColor("#C4CDDA")); isChecked = Prefs.isAuto(this@MainActivity); setOnCheckedChangeListener { _, on -> Prefs.setAuto(this@MainActivity, on) } })
            addView(LinearLayout(this@MainActivity).apply {
                setPadding(0, dp(4), 0, dp(6))
                addView(btn(t("Simpan Key", "Save Key"), false).apply { setOnClickListener { Prefs.setKey(this@MainActivity, etKey.text.toString()); Prefs.setFirstRun(this@MainActivity, true); Toast.makeText(this@MainActivity, t("Tersimpan", "Saved"), Toast.LENGTH_SHORT).show() } })
                addView(btn(t("Ambil Data Baru", "Fetch New Data"), true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) }; setOnClickListener { Prefs.setKey(this@MainActivity, etKey.text.toString()); tvData.text = t("Memanggil Torn API...", "Calling Torn API..."); ex.execute { val r = TornClient.fetchNow(this@MainActivity); h.post { tvData.text = r; refresh() } } } })
            })
            tvData = TextView(this@MainActivity).apply { textSize = 12f; setTextColor(Color.parseColor("#93A0B3")) }; addView(tvData)
        }
        root.addView(c3)

        val c4 = card(200L).apply {
            addView(ttl(t("Dashboard & Info Terbaru", "Dashboard & Latest Info")))
            tvDash = TextView(this@MainActivity).apply { textSize = 12.5f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#C4CDDA")); background = box("#12161D", "#2C3645", 10); setPadding(dp(11), dp(10), dp(11), dp(10)); setLineSpacing(0f, 1.28f) }
            addView(tvDash)
        }
        root.addView(c4)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#12161D")); isFillViewport = true; addView(root)
            setOnApplyWindowInsetsListener { v, ins ->
                if (Build.VERSION.SDK_INT >= 30) { val b2 = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()); v.setPadding(b2.left, b2.top, b2.right, b2.bottom) }
                else { @Suppress("DEPRECATION") v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom) }
                ins
            }
        }
        setContentView(scroll)
        scroll.post { try { if (Build.VERSION.SDK_INT >= 30) window.insetsController?.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) } catch (_: Exception) {} }
        refresh()
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }
    override fun onDestroy() { pulseAnim?.cancel(); super.onDestroy() }

    private fun fmtAgo(now: Long, t: Long) = if (t <= 0L) Prefs.tr(this, "belum pernah", "never") else "${(now - t).coerceAtLeast(0)} ${Prefs.tr(this, "dtk lalu", "s ago")}"
    private fun refresh() {
        val now = System.currentTimeMillis() / 1000L; val on = Prefs.isSrvOn(this)
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        tvPill.text = if (on) Prefs.tr(this, "● AKTIF", "● ACTIVE") else Prefs.tr(this, "○ MATI", "○ OFF")
        tvPill.setTextColor(Color.parseColor(if (on) "#3DDC84" else "#E57373"))
        tvPill.background = GradientDrawable().apply { setColor(Color.parseColor(if (on) "#173126" else "#331D22")); cornerRadius = dp(99).toFloat() }
        if (on && pulseAnim == null) { pulseAnim = ObjectAnimator.ofFloat(tvPill, "alpha", 1f, 0.55f).apply { duration = 1100L; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start() } }
        else if (!on) { pulseAnim?.cancel(); pulseAnim = null; tvPill.alpha = 1f }
        bSrv.text = if (on) Prefs.tr(this, "Matikan", "Stop") else Prefs.tr(this, "Nyalakan", "Start")
        tvTok.text = Prefs.fmtToken(Prefs.getToken(this))
        tvSrv.text = "${Prefs.tr(this, "Ping script", "Script ping")}: ${fmtAgo(now, Prefs.lastPing(this))} • ${Prefs.tr(this, "Sinkron", "Sync")}: ${fmtAgo(now, Prefs.lastBrowserSync(this))}"
        val nOk = Notifier.canNotify(this); val eOk = AlarmScheduler.canExact(this)
        tvPerm.text = "${Prefs.tr(this, "Notifikasi", "Notifications")}: ${if (nOk) "OK" else Prefs.tr(this, "Belum", "Off")} • ${Prefs.tr(this, "Alarm Tepat", "Exact Alarm")}: ${if (eOk) "OK" else Prefs.tr(this, "Belum", "Off")}"
        tvPerm.setTextColor(Color.parseColor(if (nOk && eOk) "#7BC47F" else "#E5B45A"))
        bNotif.visibility = if (nOk) View.GONE else View.VISIBLE
        bExact.visibility = if (eOk || Build.VERSION.SDK_INT < 31) View.GONE else View.VISIBLE
        val s = Prefs.getSched(this)
        val borderCol = when {
            s != null && s.eta > now -> "#275E46"
            Prefs.playerKind(this) == "abroad" -> "#2A4D82"
            else -> "#2C3645"
        }
        (c1Card.background as? GradientDrawable)?.setStroke(dp(1), Color.parseColor(borderCol))
        if (s != null && s.eta > now) {
            val left = s.eta - now; val clk = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(s.eta * 1000L))
            tvSch.text = "✈ ${Prefs.tr(this, "Terbang ke", "Flying to")} ${s.dest.ifBlank { Prefs.tr(this, "Tujuan", "Dest") }} • ${left / 60}m ${left % 60}s (${Prefs.tr(this, "tiba $clk, -${s.lead}s", "ETA $clk, -${s.lead}s")})"
            tvSch.setTextColor(Color.parseColor("#3DDC84"))
        } else {
            val k = Prefs.playerKind(this); val st = Prefs.playerState(this); val d = Prefs.playerDest(this)
            tvSch.text = if (k == "abroad") "✈ ${Prefs.tr(this, "Di", "In")} ${d.ifBlank { Prefs.tr(this, "Luar Negeri", "Abroad") }} ($st)" else if (k == "home") "● ${Prefs.tr(this, "Di Torn City", "In Torn City")} ($st)" else Prefs.tr(this, "Belum ada jadwal penerbangan aktif.", "No active flight schedule.")
            tvSch.setTextColor(Color.parseColor(if (k == "abroad") "#4F9DFF" else "#C4CDDA"))
        }
        val ld = Prefs.getData(this); val loadingTxt = Prefs.tr(this, "Memanggil Torn API...", "Calling Torn API...")
        if (ld.isNotBlank() && tvData.text != loadingTxt) tvData.text = ld else if (ld.isBlank()) tvData.text = Prefs.tr(this, "Belum ada data API ditarik.", "No API data fetched yet.")
        tvDash.text = buildString {
            append("${Prefs.tr(this@MainActivity, "Versi", "Version")}: v2.1.0 • Port: 127.0.0.1:8765\n")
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
