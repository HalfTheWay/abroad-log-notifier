package com.abroadlog.notifier

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.*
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
    fun saveSched(c: Context, s: FlightSchedule) = sp(c).edit().putLong("eta", s.eta).putString("dest", s.dest).putInt("lead", s.lead).putString("lang", s.lang).putBoolean("demo", s.demo).putString("src", s.source).apply()
    fun getSched(c: Context): FlightSchedule? {
        val p = sp(c); val eta = p.getLong("eta", 0L); if (eta <= 0L) return null
        return FlightSchedule(eta, p.getString("dest", "") ?: "", p.getInt("lead", 30), p.getString("lang", "id") ?: "id", p.getBoolean("demo", false), p.getString("src", "tampermonkey") ?: "tampermonkey")
    }
    fun clearSched(c: Context) = sp(c).edit().remove("eta").remove("dest").remove("lead").remove("lang").remove("demo").remove("src").apply()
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
    fun init(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CH_SVC) == null) nm.createNotificationChannel(NotificationChannel(CH_SVC, "Bridge Service", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        if (nm.getNotificationChannel(CH_ALT) == null) nm.createNotificationChannel(NotificationChannel(CH_ALT, "Notifikasi TORN", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
    }
    fun canNotify(c: Context): Boolean {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    fun svcNotif(c: Context): Notification {
        init(c)
        val pi = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(c, CH_SVC).setSmallIcon(R.drawable.ic_plane).setColor(Color.parseColor("#181E27")).setLargeIcon(Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888).apply{val cv=Canvas(this);cv.drawColor(Color.parseColor("#181E27"));c.getDrawable(R.drawable.ic_plane)?.let{d->d.setTint(Color.parseColor("#5BB6D6"));d.setBounds(24,24,104,104);d.draw(cv)}}).setContentTitle("Abroad Log Notifier aktif").setContentText("Bridge lokal 127.0.0.1:8765 siap").setContentIntent(pi).setOngoing(true).build()
    }
    fun show(c: Context, id: Int, title: String, body: String) {
        init(c); if (!canNotify(c)) return
        val pi = PendingIntent.getActivity(c, id, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.torn.com/page.php?sid=travel")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CH_ALT).setSmallIcon(R.drawable.ic_plane).setColor(Color.parseColor("#181E27")).setLargeIcon(Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888).apply{val cv=Canvas(this);cv.drawColor(Color.parseColor("#181E27"));c.getDrawable(R.drawable.ic_plane)?.let{d->d.setTint(Color.parseColor("#5BB6D6"));d.setBounds(24,24,104,104);d.draw(cv)}}).setContentTitle(title).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(pi).setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, n)
    }
}

object AlarmScheduler {
    const val ACT_LEAD = "com.abroadlog.notifier.LEAD"; const val ACT_LAND = "com.abroadlog.notifier.LAND"
    fun canExact(c: Context) = Build.VERSION.SDK_INT < 31 || (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    fun schedule(c: Context, s: FlightSchedule): Boolean {
        val now = System.currentTimeMillis() / 1000L; if (s.eta <= now) return false
        val ex = Prefs.getSched(c)
        if (!s.demo && ex != null && !ex.demo && kotlin.math.abs(ex.eta - s.eta) <= 3 && ex.dest == s.dest) return true
        cancel(c); Prefs.saveSched(c, s)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager; val exact = canExact(c)
        val tLead = (s.eta - s.lead) * 1000L; val tLand = s.eta * 1000L
        if (tLead > System.currentTimeMillis()) setAl(am, exact, tLead, pi(c, ACT_LEAD, 2001, s))
        else if (s.eta - now >= 3) { val m = AlarmReceiver.msg(false, s.dest, (s.eta - now).toInt(), s.lang, s.demo); Notifier.show(c, 3001, m.first, m.second) }
        setAl(am, exact, tLand, pi(c, ACT_LAND, 2002, s))
        return true
    }
    fun cancel(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pi(c, ACT_LEAD, 2001, null)); am.cancel(pi(c, ACT_LAND, 2002, null)); Prefs.clearSched(c)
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
        if (land) Prefs.clearSched(c)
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
        Prefs.setPing(ctx, System.currentTimeMillis() / 1000L)
        when {
            method == "GET" && path == "/v1/ping" -> replyJson(s, 200, JSONObject().put("ok", true).put("exactAlarm", AlarmScheduler.canExact(ctx)).put("notifications", Notifier.canNotify(ctx)))
            method == "POST" && path == "/v1/schedule" -> {
                val j = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
                val ok = AlarmScheduler.schedule(ctx, FlightSchedule(j.optLong("eta", 0L), j.optString("dest", ""), j.optInt("lead", 30).coerceAtLeast(1), j.optString("lang", "id"), j.optBoolean("demo", false), "tampermonkey"))
                if (!ok) replyJson(s, 400, JSONObject().put("ok", false).put("error", "eta_in_past"))
                else replyJson(s, 200, JSONObject().put("ok", true).put("exact", AlarmScheduler.canExact(ctx)))
            }
            method == "POST" && path == "/v1/cancel" -> { AlarmScheduler.cancel(ctx); replyJson(s, 200, JSONObject().put("ok", true)) }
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
        val h = "HTTP/1.1 $st OK\r\nContent-Type: $ct\r\nContent-Length: ${b.size}\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nConnection: close\r\n\r\n"
        s.getOutputStream().apply { write(h.toByteArray(StandardCharsets.US_ASCII)); if (b.isNotEmpty()) write(b); flush() }
    }
}

object TornClient {
    fun fetchNow(c: Context): String {
        val key = Prefs.getKey(c); if (key.isBlank()) return "API Key Torn belum diisi."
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
            val state = st?.optString("state", "-") ?: "-"
            val tr = travel.optJSONObject("travel"); val dest = tr?.optString("destination", "") ?: ""
            val eta = tr?.optLong("arrival_at", 0L)?.takeIf { it > 0 } ?: tr?.optLong("time_left", 0L)?.takeIf { it > 0 }?.plus(now) ?: (st?.optLong("until", 0L) ?: 0L)
            if (state.equals("traveling", true) && eta > now) AlarmScheduler.schedule(c, FlightSchedule(eta, dest, 30, "id", false, "torn-api"))
            val seen = Prefs.seenLogs(c); val first = Prefs.isFirstRun(c); var baru = 0
            val raw = log.opt("log"); val list = mutableListOf<JSONObject>()
            if (raw is JSONArray) for (i in 0 until raw.length()) raw.optJSONObject(i)?.let { list.add(it) }
            else if (raw is JSONObject) raw.keys().forEach { k -> raw.optJSONObject(k)?.let { if (!it.has("id")) it.put("id", k); list.add(it) } }
            for (e in list) {
                val id = e.optString("id", "").ifBlank { "${e.optLong("timestamp")}-${e.optJSONObject("data")}" }
                if (seen.add(id) && !first) {
                    baru++; val sell = e.optJSONObject("details")?.optInt("id") == 4211; val d = e.optJSONObject("data")
                    val qty = d?.optInt("quantity", d.optInt("qty", 0)) ?: 0; val tot = d?.optLong("cost_total", d.optLong("total", -1L)) ?: -1L
                    Notifier.show(c, (System.currentTimeMillis() % 90000).toInt() + 4000, if (sell) "TORN: Penjualan Luar Negeri" else "TORN: Pembelian Luar Negeri", "Transaksi baru${if (qty > 0) " (${qty}x)" else ""}${if (tot >= 0) " • $${String.format(Locale.US, "%,d", tot)}" else ""}")
                }
            }
            Prefs.saveLogs(c, seen); if (first) Prefs.setFirstRun(c, false)
            val clk = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            "Update $clk | Status: $state${if (dest.isNotBlank() && state.equals("traveling", true)) "\nTujuan: $dest (${eta - now} dtk)" else ""}\nLog abroad: ${list.size} entri${if (baru > 0) " ($baru baru!)" else ""}".also { Prefs.setData(c, it) }
        } catch (e: Exception) { "Gagal: ${e.message}".also { Prefs.setData(c, it) } }
    }
    private fun get(u: String): JSONObject {
        val c = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 12000; readTimeout = 15000 }
        return try { JSONObject((if (c.responseCode in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}") } finally { c.disconnect() }
    }
}

class BridgeService : Service() {
    private var srv: HttpServer? = null; private val h = Handler(Looper.getMainLooper()); private val ex = Executors.newSingleThreadExecutor()
    private val task = object : Runnable { override fun run() { if (Prefs.isAuto(this@BridgeService) && Prefs.getKey(this@BridgeService).isNotBlank()) ex.execute { TornClient.fetchNow(this@BridgeService) }; h.postDelayed(this, 60000L) } }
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
    private lateinit var tvTok: TextView; private lateinit var tvSrv: TextView; private lateinit var tvPerm: TextView; private lateinit var tvSch: TextView; private lateinit var tvData: TextView
    private lateinit var bSrv: Button; private lateinit var bNotif: Button; private lateinit var bExact: Button; private lateinit var etKey: EditText
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000L) } }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Notifier.init(this)
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        if (Prefs.isSrvOn(this)) BridgeService.start(this)
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val box = { bg: String, st: String -> GradientDrawable().apply { setColor(Color.parseColor(bg)); setStroke(dp(1), Color.parseColor(st)); cornerRadius = dp(10).toFloat() } }
        val card = { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box("#181E27", "#2C3645"); setPadding(dp(14), dp(14), dp(14), dp(14)); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) } } }
        val btn = { t: String, pri: Boolean -> Button(this).apply { text = t; isAllCaps = false; textSize = 13f; setTextColor(Color.parseColor(if (pri) "#0C1A21" else "#E8EBF0")); background = box(if (pri) "#5BB6D6" else "#1F2733", if (pri) "#5BB6D6" else "#2C3645"); setPadding(dp(12), dp(8), dp(12), dp(8)) } }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(16), dp(14), dp(24)) }
        root.addView(TextView(this).apply { text = "Abroad Log Notifier"; textSize = 20f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#5BB6D6")); setPadding(0, 0, 0, dp(10)) })
        val c1 = card()
        c1.addView(TextView(this).apply { text = "1. Token Bridge (127.0.0.1:8765)"; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#E8EBF0")) })
        tvTok = TextView(this).apply { textSize = 15f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#3DDC84")); background = box("#12161D", "#2C3645"); setPadding(dp(10), dp(10), dp(10), dp(10)) }
        c1.addView(tvTok)
        c1.addView(LinearLayout(this).apply {
            setPadding(0, dp(8), 0, dp(6))
            addView(btn("Salin Token", true).apply { setOnClickListener { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Token", Prefs.fmtToken(Prefs.getToken(this@MainActivity)))); Toast.makeText(this@MainActivity, "Token disalin!", Toast.LENGTH_SHORT).show() } })
            addView(btn("Ganti Token", false).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { Prefs.regenToken(this@MainActivity); refresh() } })
        })
        tvSrv = TextView(this).apply { textSize = 12.5f; setPadding(0, dp(2), 0, dp(6)) }; c1.addView(tvSrv)
        bSrv = btn("Matikan Server", false).apply { setOnClickListener { val n = !Prefs.isSrvOn(this@MainActivity); Prefs.setSrvOn(this@MainActivity, n); if (n) BridgeService.start(this@MainActivity) else BridgeService.stop(this@MainActivity); refresh() } }
        c1.addView(bSrv); root.addView(c1)
        val c2 = card()
        c2.addView(TextView(this).apply { text = "2. Izin & Jadwal Mendarat"; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#E8EBF0")) })
        tvPerm = TextView(this).apply { textSize = 12.5f; setPadding(0, dp(6), 0, dp(6)) }; c2.addView(tvPerm)
        bNotif = btn("Izin Notifikasi", false).apply { setOnClickListener { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } }
        bExact = btn("Izin Alarm Tepat", false).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) } }
        c2.addView(LinearLayout(this).apply { addView(bNotif); addView(bExact) })
        tvSch = TextView(this).apply { textSize = 13f; setPadding(0, dp(8), 0, 0) }; c2.addView(tvSch); root.addView(c2)
        val c3 = card()
        c3.addView(TextView(this).apply { text = "3. Panggil Data Baru (Torn API v2)"; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#E8EBF0")) })
        etKey = EditText(this).apply { hint = "Torn API Key (opsional)"; setHintTextColor(Color.parseColor("#6F7B8D")); setTextColor(Color.parseColor("#E8EBF0")); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(Prefs.getKey(this@MainActivity)); background = box("#12161D", "#2C3645"); setPadding(dp(10), dp(10), dp(10), dp(10)) }
        c3.addView(etKey)
        c3.addView(CheckBox(this).apply { text = "Auto-cek data baru tiap 60 detik"; setTextColor(Color.parseColor("#E8EBF0")); isChecked = Prefs.isAuto(this@MainActivity); setOnCheckedChangeListener { _, on -> Prefs.setAuto(this@MainActivity, on) } })
        c3.addView(LinearLayout(this).apply {
            setPadding(0, dp(4), 0, dp(8))
            addView(btn("Simpan Key", false).apply { setOnClickListener { Prefs.setKey(this@MainActivity, etKey.text.toString()); Prefs.setFirstRun(this@MainActivity, true); Toast.makeText(this@MainActivity, "Tersimpan", Toast.LENGTH_SHORT).show() } })
            addView(btn("Ambil Data Baru", true).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }; setOnClickListener { Prefs.setKey(this@MainActivity, etKey.text.toString()); tvData.text = "Memanggil Torn API..."; ex.execute { val r = TornClient.fetchNow(this@MainActivity); h.post { tvData.text = r } } } })
        })
        tvData = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#C4CDDA")); background = box("#12161D", "#2C3645"); setPadding(dp(10), dp(10), dp(10), dp(10)) }
        c3.addView(tvData); root.addView(c3)
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#12161D")); isFillViewport = true; addView(root) })
        refresh()
    }
    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }
    private fun refresh() {
        val now = System.currentTimeMillis() / 1000L; val on = Prefs.isSrvOn(this); val ping = Prefs.lastPing(this)
        tvTok.text = Prefs.fmtToken(Prefs.getToken(this))
        bSrv.text = if (on) "Matikan Server" else "Nyalakan Server"
        tvSrv.text = (if (on) "● Server Aktif (127.0.0.1:8765)" else "○ Server Mati") + (if (ping > 0) " • Ping ${now - ping}d lalu" else "")
        tvSrv.setTextColor(Color.parseColor(if (on) "#3DDC84" else "#E57373"))
        val nOk = Notifier.canNotify(this); val eOk = AlarmScheduler.canExact(this)
        tvPerm.text = "Notifikasi: ${if (nOk) "OK" else "Belum"} • Alarm Tepat: ${if (eOk) "OK" else "Belum"}"
        tvPerm.setTextColor(Color.parseColor(if (nOk && eOk) "#7BC47F" else "#E5B45A"))
        bNotif.visibility = if (nOk) View.GONE else View.VISIBLE
        bExact.visibility = if (eOk || Build.VERSION.SDK_INT < 31) View.GONE else View.VISIBLE
        val s = Prefs.getSched(this)
        tvSch.text = if (s != null && s.eta > now) "✈ Jadwal (${s.source}): ${s.dest.ifBlank { "Tujuan" }} • ${(s.eta - now) / 60}m ${(s.eta - now) % 60}s" else "Belum ada jadwal aktif."
        tvSch.setTextColor(Color.parseColor(if (s != null && s.eta > now) "#3DDC84" else "#93A0B3"))
        val d = Prefs.getData(this); if (d.isNotBlank() && tvData.text != "Memanggil Torn API...") tvData.text = d else if (d.isBlank()) tvData.text = "Belum ada data."
    }
}
