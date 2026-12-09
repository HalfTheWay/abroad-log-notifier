package com.abroadlog.notifier

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

object Notifier {
    const val CH_SERVICE = "abroad_bridge_service"
    const val CH_ALERTS = "abroad_landing_alerts"
    const val ID_SERVICE = 1001

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CH_SERVICE) == null) {
            val svc = NotificationChannel(
                CH_SERVICE,
                "Bridge Service (127.0.0.1:8765)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga koneksi lokal dengan TamperMonkey tetap aktif"
                setShowBadge(false)
            }
            nm.createNotificationChannel(svc)
        }
        if (nm.getNotificationChannel(CH_ALERTS) == null) {
            val alert = NotificationChannel(
                CH_ALERTS,
                "Notifikasi TORN & Pendaratan",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alarm sebelum mendarat, saat mendarat, dan data transaksi baru"
                enableVibration(true)
            }
            nm.createNotificationChannel(alert)
        }
    }

    fun areNotificationsEnabled(ctx: Context): Boolean {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return false
            }
        }
        return true
    }

    fun buildServiceNotification(ctx: Context): Notification {
        ensureChannels(ctx)
        val openApp = PendingIntent.getActivity(
            ctx,
            0,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_plane)
            .setContentTitle("Abroad Log Notifier aktif")
            .setContentText("Siap menerima jadwal dari TamperMonkey (127.0.0.1:8765)")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    fun showAlert(ctx: Context, id: Int, title: String, body: String, openTornTravel: Boolean = true) {
        ensureChannels(ctx)
        if (!areNotificationsEnabled(ctx)) return

        val intent = if (openTornTravel) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.torn.com/page.php?sid=travel"))
        } else {
            Intent(ctx, MainActivity::class.java)
        }

        val pi = PendingIntent.getActivity(
            ctx,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = Notification.Builder(ctx, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_plane)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notif)
    }
}
