package com.abroadlog.notifier

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object AlarmScheduler {
    const val ACTION_LEAD = "com.abroadlog.notifier.ACTION_LEAD"
    const val ACTION_LAND = "com.abroadlog.notifier.ACTION_LAND"
    private const val REQ_LEAD = 2001
    private const val REQ_LAND = 2002

    fun canScheduleExact(ctx: Context): Boolean {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun schedule(ctx: Context, s: FlightSchedule): Boolean {
        val now = System.currentTimeMillis() / 1000L
        if (s.eta <= now) return false

        val existing = Prefs.getSchedule(ctx)
        if (!s.demo && existing != null && !existing.demo &&
            kotlin.math.abs(existing.eta - s.eta) <= 3 && existing.dest == s.dest
        ) {
            return true
        }

        cancel(ctx)
        Prefs.saveSchedule(ctx, s)

        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exact = canScheduleExact(ctx)

        val leadTriggerAt = (s.eta - s.lead) * 1000L
        val landTriggerAt = s.eta * 1000L
        val nowMs = System.currentTimeMillis()

        if (leadTriggerAt > nowMs) {
            setAlarm(am, exact, leadTriggerAt, pendingIntent(ctx, ACTION_LEAD, REQ_LEAD, s))
        } else if (s.eta - now >= 3) {
            val rem = (s.eta - now).toInt()
            val msg = AlarmReceiver.buildMessage(isLand = false, dest = s.dest, lead = rem, lang = s.lang, demo = s.demo)
            Notifier.showAlert(ctx, 3001, msg.first, msg.second)
        }

        setAlarm(am, exact, landTriggerAt, pendingIntent(ctx, ACTION_LAND, REQ_LAND, s))
        return true
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(ctx, ACTION_LEAD, REQ_LEAD, null))
        am.cancel(pendingIntent(ctx, ACTION_LAND, REQ_LAND, null))
        Prefs.clearSchedule(ctx)
    }

    private fun setAlarm(am: AlarmManager, exact: Boolean, triggerAtMillis: Long, pi: PendingIntent) {
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun pendingIntent(ctx: Context, action: String, reqCode: Int, s: FlightSchedule?): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java).apply {
            this.action = action
            if (s != null) {
                putExtra("dest", s.dest)
                putExtra("lead", s.lead)
                putExtra("lang", s.lang)
                putExtra("demo", s.demo)
            }
        }
        return PendingIntent.getBroadcast(
            ctx,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
