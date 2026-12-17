package com.example.meditakip.profile

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.meditakip.widget.MediTakipWidgetProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SupportTicket(
    val id: String = "",
    val userUid: String = "",
    val userName: String = "",
    val type: String = "Destek Talebi",
    val subject: String = "",
    val message: String = "",
    val status: String = "Yeni",
    val adminReply: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class IncomingManagerWarning(
    val id: String = "",
    val targetProfileId: String = "",
    val targetPersonUid: String = "",
    val targetProfileName: String = "",
    val title: String = "",
    val message: String = "",
    val createdAtMillis: Long = 0L
)

data class UserAnnouncementItem(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val createdAtMillis: Long = 0L
)

private fun normalizeSupportText(value: String): String =
    value.trim()
        .lowercase(Locale("tr", "TR"))
        .replace('ı', 'i')
        .replace('ğ', 'g')
        .replace('ü', 'u')
        .replace('ş', 's')
        .replace('ö', 'o')
        .replace('ç', 'c')
        .replace(Regex("\\s+"), " ")

private fun formatWarningTime(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))
}

private class SupportFeedbackRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val collection = firestore.collection("support_tickets")
    private val warningsCollection = firestore.collection("manager_warnings")
    private val announcementsCollection = firestore.collection("announcements")

    fun observeByUser(userUid: String): Flow<List<SupportTicket>> = callbackFlow {
        val listener = collection
            .whereEqualTo("userUid", userUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val items = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(SupportTicket::class.java)?.copy(id = doc.id)
                }?.sortedByDescending { it.createdAtMillis } ?: emptyList()
                trySend(items)
            }
        awaitClose { listener.remove() }
    }

    fun observeAnnouncements(): Flow<List<UserAnnouncementItem>> = callbackFlow {
        val listener = announcementsCollection
            .orderBy("createdAtMillis", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val items = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data.orEmpty()
                    val createdMillis = when (val raw = data["createdAtMillis"]) {
                        is Number -> raw.toLong()
                        is com.google.firebase.Timestamp -> raw.toDate().time
                        else -> 0L
                    }
                    UserAnnouncementItem(
                        id = doc.id,
                        title = (data["title"] as? String).orEmpty().ifBlank { "Duyuru" },
                        message = (data["message"] as? String).orEmpty(),
                        createdAtMillis = createdMillis
                    )
                } ?: emptyList()
                trySend(items)
            }
        awaitClose { listener.remove() }
    }

    fun observeWarningsForUser(userUid: String, userName: String): Flow<List<IncomingManagerWarning>> = callbackFlow {
        val cleanUid = userUid.trim()
        val cleanName = normalizeSupportText(userName)

        val warningListener = warningsCollection.addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val filtered = snapshot?.documents?.mapNotNull { doc ->
                val data = doc.data.orEmpty()
                val targetProfileId = (data["targetProfileId"] as? String).orEmpty().trim()
                val targetPersonUid = (data["targetPersonUid"] as? String).orEmpty().trim()
                val targetUserUid = (data["userUid"] as? String).orEmpty().trim()
                val targetProfileName = (
                        (data["targetProfileName"] as? String)
                            ?: (data["targetName"] as? String)
                            ?: (data["ad"] as? String)
                        ).orEmpty().trim()

                val cleanTargetName = normalizeSupportText(targetProfileName)

                val matchesId = cleanUid.isNotEmpty() && (
                        cleanUid == targetPersonUid ||
                                cleanUid == targetProfileId ||
                                cleanUid == targetUserUid
                        )
                val matchesName = cleanName.isNotEmpty() &&
                        cleanTargetName.isNotEmpty() &&
                        cleanTargetName == cleanName

                if (!matchesId && !matchesName) return@mapNotNull null

                val createdMillis = when (val raw = data["createdAtMillis"]) {
                    is Number -> raw.toLong()
                    is com.google.firebase.Timestamp -> raw.toDate().time
                    else -> 0L
                }

                IncomingManagerWarning(
                    id = doc.id,
                    targetProfileId = targetProfileId,
                    targetPersonUid = targetPersonUid,
                    targetProfileName = targetProfileName,
                    title = ((data["title"] as? String) ?: (data["baslik"] as? String)).orEmpty(),
                    message = ((data["message"] as? String) ?: (data["mesaj"] as? String)).orEmpty(),
                    createdAtMillis = createdMillis
                )
            }?.sortedByDescending { it.createdAtMillis } ?: emptyList()

            trySend(filtered)
        }

        awaitClose {
            warningListener.remove()
        }
    }

    suspend fun createTicket(ticket: SupportTicket): Result<Unit> = runCatching {
        val docRef = collection.document()
        docRef.set(ticket.copy(id = docRef.id, status = "Yeni")).await()
    }

    suspend fun updateTicket(ticketId: String, type: String, subject: String, message: String): Result<Unit> =
        runCatching {
            collection.document(ticketId).update(
                mapOf(
                    "type" to type,
                    "subject" to subject,
                    "message" to message
                )
            ).await()
        }

    suspend fun deleteTicket(ticketId: String): Result<Unit> = runCatching {
        collection.document(ticketId).delete().await()
    }
}

@Composable
fun SupportFeedbackSection(
    userUid: String,
    userName: String,
    isElderly: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { SupportFeedbackRepository() }

    val types = listOf("Destek Talebi", "Öneri", "Hata Bildirimi")

    var announcements by remember { mutableStateOf<List<UserAnnouncementItem>>(emptyList()) }
    var incomingWarnings by remember { mutableStateOf<List<IncomingManagerWarning>>(emptyList()) }
    var tickets by remember { mutableStateOf<List<SupportTicket>>(emptyList()) }
    var selectedType by remember { mutableStateOf("Destek Talebi") }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var editingTicket by remember { mutableStateOf<SupportTicket?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        repo.observeAnnouncements().collect { list ->
            announcements = list
        }
    }

    LaunchedEffect(userUid, userName) {
        repo.observeWarningsForUser(userUid, userName).collect { list ->
            incomingWarnings = list
            val latest = list.firstOrNull()
            if (latest != null) {
                MediTakipWidgetProvider.updateWarningAndRefresh(
                    context = context,
                    title = latest.title,
                    message = latest.message
                )
            }
        }
    }

    LaunchedEffect(userUid) {
        repo.observeByUser(userUid).collect { list ->
            tickets = list
        }
    }

    val titleSize = if (isElderly) 20.sp else 16.sp
    val bodySize = if (isElderly) 17.sp else 14.sp

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (announcements.isNotEmpty()) {
            item(key = "announcements_header") {
                Text(
                    text = "Duyurular (${announcements.size})",
                    fontSize = titleSize,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            items(announcements, key = { "ann_${it.id}" }) { ann ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ann.title,
                                fontSize = titleSize,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            val timeStr = formatWarningTime(ann.createdAtMillis)
                            if (timeStr.isNotBlank()) {
                                Text(
                                    text = timeStr,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        if (ann.message.isNotBlank()) {
                            Text(
                                text = ann.message,
                                fontSize = bodySize,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        if (incomingWarnings.isNotEmpty()) {
            item(key = "warnings_header") {
                Text(
                    text = "Yöneticiden Gelen Uyarılar (${incomingWarnings.size})",
                    fontSize = titleSize,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }

            items(incomingWarnings, key = { "warn_${it.id}" }) { warn ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = warn.title.ifBlank { "Yönetici Uyarısı" },
                                fontSize = titleSize,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            val timeStr = formatWarningTime(warn.createdAtMillis)
                            if (timeStr.isNotBlank()) {
                                Text(
                                    text = timeStr,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                        Text(
                            text = warn.message,
                            fontSize = bodySize,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        item(key = "support_form") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (editingTicket != null) "Kaydı Güncelle" else "Destek / Öneri / Hata Bildirimi",
                        fontSize = titleSize,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        types.forEach { t ->
                            FilterChip(
                                selected = selectedType == t,
                                onClick = { selectedType = t },
                                label = { Text(t, fontSize = if (isElderly) 14.sp else 12.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = { Text("Konu", fontSize = bodySize) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Mesajınız", fontSize = bodySize) },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (editingTicket != null) {
                            TextButton(
                                onClick = {
                                    editingTicket = null
                                    subject = ""
                                    message = ""
                                    selectedType = "Destek Talebi"
                                }
                            ) {
                                Text("İptal", fontSize = bodySize)
                            }
                        }

                        Button(
                            enabled = !isSaving,
                            onClick = {
                                if (subject.isBlank() || message.isBlank()) {
                                    Toast.makeText(
                                        context,
                                        "Lütfen tür, konu ve mesaj alanlarını doldurun.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                scope.launch {
                                    isSaving = true
                                    val currentEdit = editingTicket
                                    if (currentEdit != null) {
                                        repo.updateTicket(
                                            ticketId = currentEdit.id,
                                            type = selectedType,
                                            subject = subject.trim(),
                                            message = message.trim()
                                        ).onSuccess {
                                            Toast.makeText(context, "Kayıt güncellendi.", Toast.LENGTH_SHORT).show()
                                            editingTicket = null
                                            subject = ""
                                            message = ""
                                        }.onFailure { e ->
                                            Toast.makeText(context, e.localizedMessage ?: "Hata oluştu.", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        repo.createTicket(
                                            SupportTicket(
                                                userUid = userUid,
                                                userName = userName,
                                                type = selectedType,
                                                subject = subject.trim(),
                                                message = message.trim()
                                            )
                                        ).onSuccess {
                                            Toast.makeText(context, "Talebiniz iletildi.", Toast.LENGTH_SHORT).show()
                                            subject = ""
                                            message = ""
                                        }.onFailure { e ->
                                            Toast.makeText(context, e.localizedMessage ?: "Hata oluştu.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    isSaving = false
                                }
                            }
                        ) {
                            Text(
                                text = if (editingTicket != null) "Güncelle" else "Gönder",
                                fontSize = bodySize
                            )
                        }
                    }
                }
            }
        }

        item(key = "tickets_header") {
            Text(
                text = "Gönderdiğim Kayıtlar (${tickets.size})",
                fontSize = titleSize,
                fontWeight = FontWeight.Bold
            )
        }

        if (tickets.isEmpty()) {
            item(key = "tickets_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Henüz destek talebi, öneri veya hata bildirimi göndermediniz.",
                        fontSize = bodySize,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(tickets, key = { it.id }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${item.type} • ${item.subject}",
                                fontSize = titleSize,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = item.status,
                                fontSize = bodySize,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Text(text = item.message, fontSize = bodySize)

                        if (item.adminReply.isNotBlank()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                            ) {
                                Text(
                                    text = "Admin Yanıtı: ${item.adminReply}",
                                    fontSize = bodySize,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = {
                                    editingTicket = item
                                    selectedType = item.type
                                    subject = item.subject
                                    message = item.message
                                },
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Text("Düzenle", fontSize = bodySize)
                            }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        repo.deleteTicket(item.id)
                                            .onSuccess {
                                                Toast.makeText(context, "Kayıt silindi.", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                }
                            ) {
                                Text("Sil", color = MaterialTheme.colorScheme.error, fontSize = bodySize)
                            }
                        }
                    }
                }
            }
        }
    }
}
