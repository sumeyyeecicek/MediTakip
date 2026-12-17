package com.example.meditakip.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.meditakip.model.DoseStatus
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class FamilyProfileSummary(
    val profileId: String,
    val name: String,
    val relation: String,
    val totalToday: Int,
    val takenToday: Int,
    val missedToday: Int
)

private fun parseTimesSimple(raw: String): List<Pair<Int, Int>> {
    return raw.split(",", "/", ";", "\n")
        .map { it.trim().replace(".", ":") }
        .mapNotNull { token ->
            val p = token.split(":")
            if (p.size != 2) return@mapNotNull null
            val h = p[0].trim().toIntOrNull() ?: return@mapNotNull null
            val m = p[1].trim().toIntOrNull() ?: return@mapNotNull null
            if (h in 0..23 && m in 0..59) h to m else null
        }
        .distinct()
}

private fun isMissedNow(hour: Int, minute: Int, thresholdMinutes: Int = 60): Boolean {
    val now = Calendar.getInstance()
    val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    return nowMin > (hour * 60 + minute) + thresholdMinutes
}

@Composable
fun FamilyTabContent(ownerUid: String) {
    val db = remember { FirebaseFirestore.getInstance() }
    val todayKey = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    var loading by remember { mutableStateOf(true) }
    var summaries by remember { mutableStateOf<List<FamilyProfileSummary>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(ownerUid) {
        loading = true
        errorMsg = null
        try {
            val profileDocs = db.collection("profiles")
                .whereEqualTo("ownerUid", ownerUid)
                .get()
                .await()
                .documents

            val list = mutableListOf<FamilyProfileSummary>()

            for (doc in profileDocs) {
                val pId = doc.id
                val name = doc.getString("ad").orEmpty().ifBlank { "Profil" }
                val relation = doc.getString("yakinlik").orEmpty()
                val personUid = doc.getString("personUid").orEmpty().ifBlank { ownerUid }

                val meds = db.collection("medications")
                    .whereEqualTo("personUid", personUid)
                    .get()
                    .await()
                    .documents

                val logs = db.collection("doseLogs")
                    .whereEqualTo("personUid", personUid)
                    .whereEqualTo("dateKey", todayKey)
                    .get()
                    .await()
                    .documents

                val logMap = logs.associateBy {
                    "${it.getString("medicationId")}_${it.getString("scheduledTime")}"
                }

                var total = 0
                var taken = 0
                var missed = 0

                for (med in meds) {
                    val medId = med.id
                    val times = parseTimesSimple(med.getString("saat").orEmpty())
                    for ((h, m) in times) {
                        total++
                        val formatted = String.format(Locale.getDefault(), "%02d:%02d", h, m)
                        val logDoc = logMap["${medId}_$formatted"]
                        val status = DoseStatus.fromValue(logDoc?.getString("status"))
                        when {
                            status == DoseStatus.TAKEN -> taken++
                            status == null && isMissedNow(h, m) -> missed++
                        }
                    }
                }

                list.add(
                    FamilyProfileSummary(
                        profileId = pId,
                        name = name,
                        relation = relation,
                        totalToday = total,
                        takenToday = taken,
                        missedToday = missed
                    )
                )
            }

            // Kaçırılan dozu olanlar en üstte görünsün
            summaries = list.sortedByDescending { it.missedToday }
        } catch (e: Exception) {
            errorMsg = e.localizedMessage ?: "Aile verileri yüklenemedi."
        } finally {
            loading = false
        }
    }

    when {
        loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        errorMsg != null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = errorMsg!!, color = MaterialTheme.colorScheme.error)
            }
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "Aile Bugünkü Durum ($todayKey)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(summaries, key = { it.profileId }) { item ->
                    val hasMissed = item.missedToday > 0
                    val percent = if (item.totalToday > 0) {
                        (item.takenToday * 100) / item.totalToday
                    } else 100

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (hasMissed) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${item.relation.replaceFirstChar { it.uppercase() }} • ${item.takenToday}/${item.totalToday} doz alındı (%$percent)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            Text(
                                text = when {
                                    item.totalToday == 0 -> "İlaç yok"
                                    hasMissed -> "${item.missedToday} kaçırıldı"
                                    item.takenToday == item.totalToday -> "Tamamlandı"
                                    else -> "Takipte"
                                },
                                fontWeight = FontWeight.Bold,
                                color = if (hasMissed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Text(
                            text = "Bilgilendirme: MediTakip yalnızca hatırlatma ve takip amaçlıdır; doktor veya eczacı tavsiyesi yerine geçmez.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}