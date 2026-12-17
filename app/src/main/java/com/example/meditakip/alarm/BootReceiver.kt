package com.example.meditakip.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val appContext = context.applicationContext
        DoseAlarmScheduler.ensureChannel(appContext)

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance()
            .collection("medications")
            .whereEqualTo("personUid", uid)
            .whereEqualTo("aktif", true)
            .get()
            .addOnSuccessListener { snap ->
                snap.documents.forEach { doc ->
                    val medId = doc.id
                    val medName = doc.getString("ad").orEmpty().ifBlank { "İlaç" }
                    val dose = doc.getString("doz").orEmpty()
                    val saatText = doc.getString("saat").orEmpty()

                    saatText.split(",", "/", ";", "\n")
                        .mapNotNull { raw ->
                            val parts = raw.trim().replace(".", ":").split(":")
                            if (parts.size != 2) return@mapNotNull null
                            val h = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
                            val m = parts[1].trim().toIntOrNull() ?: return@mapNotNull null
                            if (h in 0..23 && m in 0..59) h to m else null
                        }
                        .distinct()
                        .forEach { (h, m) ->
                            val alarmId = ("${medId}_${String.format(Locale.getDefault(), "%02d:%02d", h, m)}"
                                .hashCode() and 0x7FFFFFFF).coerceAtLeast(1000)
                            DoseAlarmScheduler.scheduleDailyAlarm(
                                context = appContext,
                                alarmId = alarmId,
                                profileName = "",
                                medName = medName,
                                dose = dose,
                                hourOfDay = h,
                                minute = m
                            )
                        }
                }
            }
    }
}
