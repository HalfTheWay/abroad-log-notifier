package com.abroadlog.notifier

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val dest = intent.getStringExtra("dest") ?: ""
        val lead = intent.getIntExtra("lead", 30)
        val lang = intent.getStringExtra("lang") ?: "id"
        val demo = intent.getBooleanExtra("demo", false)

        val isLand = action == AlarmScheduler.ACTION_LAND
        val (title, body) = buildMessage(isLand, dest, lead, lang, demo)
        val notifId = if (isLand) 3002 else 3001

        Notifier.showAlert(context, notifId, title, body)
        if (isLand) {
            Prefs.clearSchedule(context)
        }
    }

    companion object {
        fun buildMessage(isLand: Boolean, dest: String, lead: Int, lang: String, demo: Boolean): Pair<String, String> {
            val isEn = lang == "en"
            val place = dest.ifBlank { "Torn City" }

            if (!isLand) {
                if (demo) {
                    return if (isEn) {
                        "Abroad Log test" to "Landing in $place in about $lead seconds (test)."
                    } else {
                        "Tes Abroad Log" to "Mendarat di $place sekitar $lead detik lagi (tes)."
                    }
                }
                return if (isEn) {
                    "Almost landed ✈" to if (dest.isNotBlank()) "Landing in $place in about $lead seconds." else "Landing in about $lead seconds."
                } else {
                    "Hampir mendarat ✈" to if (dest.isNotBlank()) "Mendarat di $place sekitar $lead detik lagi." else "Mendarat sekitar $lead detik lagi."
                }
            }

            return if (isEn) {
                "Landed ✈" to if (dest.isNotBlank()) "Your plane has landed in $place." else "Your plane has landed."
            } else {
                "Sudah mendarat ✈" to if (dest.isNotBlank()) "Pesawatmu sudah mendarat di $place." else "Pesawatmu sudah mendarat."
            }
        }
    }
}
