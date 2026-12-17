package com.example.meditakip.medication

import com.example.meditakip.model.DoseLog
import com.example.meditakip.model.DoseStatus
import com.example.meditakip.util.resultOf
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class DoseLogRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val col get() = db.collection("doseLogs")

    /** Kişinin tüm doz kayıtlarını canlı izler (Bugün + Geçmiş + Uyum Yüzdesi için). */
    fun observeByPersonUid(personUid: String): Flow<List<DoseLog>> = callbackFlow {
        val reg = col.whereEqualTo("personUid", personUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents.orEmpty().map { it.toDoseLog() }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Aynı gün ve aynı saatteki doz için tek belge oluşturur/günceller. */
    suspend fun markDose(
        profileId: String,
        personUid: String,
        medicationId: String,
        medicationName: String,
        dateKey: String,
        scheduledTime: String,
        status: DoseStatus,
        markedByUid: String,
        markedByRole: String = "user"
    ): Result<Unit> = resultOf {
        val docId = "${personUid}_${medicationId}_${dateKey}_${scheduledTime.replace(":", "")}"
        col.document(docId).set(
            hashMapOf<String, Any>(
                "profileId" to profileId,
                "personUid" to personUid,
                "medicationId" to medicationId,
                "medicationName" to medicationName,
                "dateKey" to dateKey,
                "scheduledTime" to scheduledTime,
                "status" to status.value,
                "markedByUid" to markedByUid,
                "markedByRole" to markedByRole,
                "updatedAtMillis" to System.currentTimeMillis()
            )
        ).await()
    }

    private fun DocumentSnapshot.toDoseLog() = DoseLog(
        id = id,
        profileId = getString("profileId").orEmpty(),
        personUid = getString("personUid").orEmpty(),
        medicationId = getString("medicationId").orEmpty(),
        medicationName = getString("medicationName").orEmpty(),
        dateKey = getString("dateKey").orEmpty(),
        scheduledTime = getString("scheduledTime").orEmpty(),
        status = DoseStatus.fromValue(getString("status")) ?: DoseStatus.TAKEN,
        markedByUid = getString("markedByUid").orEmpty(),
        markedByRole = getString("markedByRole") ?: "user",
        updatedAtMillis = getLong("updatedAtMillis") ?: 0L
    )
}