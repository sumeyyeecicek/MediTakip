package com.example.meditakip.medication

import android.content.Context
import com.example.meditakip.alarm.DoseAlarmScheduler
import com.example.meditakip.model.Medication
import com.example.meditakip.util.resultOf
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale

class MedicationRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val context: Context? = null
) {
    private val col get() = db.collection("medications")

    /** Kişinin UID'sine bağlı tüm ilaçları canlı izler (hem kendi hem yakınının ekledikleri). */
    fun observeByPersonUid(personUid: String): Flow<List<Medication>> = callbackFlow {
        val reg = col.whereEqualTo("personUid", personUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents.orEmpty().map { it.toMedication() }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun create(med: Medication): Result<Medication> = resultOf {
        val ref = col.document()
        val item = med.copy(id = ref.id)
        ref.set(
            hashMapOf<String, Any>(
                "profileId" to item.profileId,
                "personUid" to item.personUid,
                "ownerUid" to item.ownerUid,
                "ad" to item.ad.trim(),
                "etkenMadde" to item.etkenMadde.trim(),
                "doz" to item.doz.trim(),
                "saat" to item.saat.trim(),
                "acTok" to item.acTok.ifBlank { "Farketmez" },
                "baslangicTarihi" to item.baslangicTarihi.trim(),
                "bitisTarihi" to item.bitisTarihi.trim(),
                "aktif" to item.aktif,
                "olusturmaTarihi" to FieldValue.serverTimestamp()
            )
        ).await()
        syncAlarmsForMedication(item)
        item
    }

    suspend fun update(med: Medication): Result<Unit> = resultOf {
        require(med.id.isNotBlank()) { "Güncellenecek ilaç ID'si boş." }
        col.document(med.id).update(
            mapOf(
                "ad" to med.ad.trim(),
                "etkenMadde" to med.etkenMadde.trim(),
                "doz" to med.doz.trim(),
                "saat" to med.saat.trim(),
                "acTok" to med.acTok.ifBlank { "Farketmez" },
                "baslangicTarihi" to med.baslangicTarihi.trim(),
                "bitisTarihi" to med.bitisTarihi.trim(),
                "aktif" to med.aktif
            )
        ).await()
        syncAlarmsForMedication(med)
    }

    suspend fun delete(medicationId: String, saatText: String = ""): Result<Unit> = resultOf {
        cancelAlarmsForMedication(medicationId, saatText)
        col.document(medicationId).delete().await()
    }

    fun syncAlarmsForMedication(med: Medication, appContext: Context? = context) {
        val ctx = appContext?.applicationContext ?: return
        val clocks = parseMedicationClocks(med.saat)
        if (!med.aktif) {
            clocks.forEach { (h, m) ->
                DoseAlarmScheduler.cancelDailyAlarm(ctx, buildAlarmId(med.id, h, m))
            }
            return
        }
        clocks.forEach { (h, m) ->
            val alarmId = buildAlarmId(med.id, h, m)
            DoseAlarmScheduler.scheduleDailyAlarm(
                context = ctx,
                alarmId = alarmId,
                profileName = "",
                medName = med.ad.trim().ifBlank { "İlaç" },
                dose = med.doz.trim(),
                hourOfDay = h,
                minute = m
            )
        }
    }

    fun cancelAlarmsForMedication(medicationId: String, saatText: String, appContext: Context? = context) {
        val ctx = appContext?.applicationContext ?: return
        parseMedicationClocks(saatText).forEach { (h, m) ->
            DoseAlarmScheduler.cancelDailyAlarm(ctx, buildAlarmId(medicationId, h, m))
        }
    }

    private fun parseMedicationClocks(saatText: String): List<Pair<Int, Int>> {
        return saatText.split(",", "/", ";", "\n")
            .mapNotNull { raw ->
                val parts = raw.trim().replace(".", ":").split(":")
                if (parts.size != 2) return@mapNotNull null
                val h = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
                val m = parts[1].trim().toIntOrNull() ?: return@mapNotNull null
                if (h in 0..23 && m in 0..59) h to m else null
            }
            .distinct()
    }

    private fun buildAlarmId(medicationId: String, hour: Int, minute: Int): Int {
        val key = "${medicationId}_${String.format(Locale.getDefault(), "%02d:%02d", hour, minute)}"
        return (key.hashCode() and 0x7FFFFFFF).coerceAtLeast(1000)
    }

    private fun DocumentSnapshot.toMedication() = Medication(
        id = id,
        profileId = getString("profileId").orEmpty(),
        personUid = getString("personUid").orEmpty(),
        ownerUid = getString("ownerUid").orEmpty(),
        ad = getString("ad").orEmpty(),
        etkenMadde = getString("etkenMadde").orEmpty(),
        doz = getString("doz").orEmpty(),
        saat = getString("saat").orEmpty(),
        acTok = getString("acTok").orEmpty().ifBlank { "Farketmez" },
        baslangicTarihi = getString("baslangicTarihi").orEmpty(),
        bitisTarihi = getString("bitisTarihi").orEmpty(),
        aktif = getBoolean("aktif") ?: true
    )
}
