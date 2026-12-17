package com.example.meditakip.admin

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.meditakip.model.AppUser
import com.example.meditakip.model.DoseLog
import com.example.meditakip.model.DoseStatus
import com.example.meditakip.model.Medication
import com.example.meditakip.model.Profile
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class AdminRoleFilter(val label: String) {
    ALL("Tümü"),
    ADMIN("Admin"),
    MANAGER("Yönetici"),
    USER("Kullanıcı")
}

private enum class AdminTicketFilter(val label: String) {
    ALL("Tümü"),
    PENDING("Bekleyen"),
    REPLIED("Yanıtlandı")
}

private data class AdminUserRecord(
    val uid: String = "",
    val ad: String = "",
    val email: String = "",
    val rol: String = "USER",
    val isActive: Boolean = true
)

private data class AdminSupportTicket(
    val id: String = "",
    val senderName: String = "",
    val subject: String = "",
    val message: String = "",
    val status: String = "OPEN",
    val adminReply: String = "",
    val createdAtMillis: Long = 0L
)

private data class AdminAnnouncementItem(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val createdByUid: String = "",
    val createdAtMillis: Long = 0L
)

private data class AdminNextRoleOption(
    val firestoreValue: String,
    val buttonLabelTr: String
)

private fun adminTodayKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

private fun resolveAdminDoseStatus(raw: String): DoseStatus {
    val clean = raw.trim().lowercase(Locale.ROOT)
    val entries = DoseStatus.entries
    fun findByKey(vararg keys: String): DoseStatus? =
        entries.firstOrNull { entry ->
            val n = entry.name.lowercase(Locale.ROOT)
            keys.any { k -> n.contains(k) }
        }
    return when {
        clean.contains("alindi") || clean.contains("taken") ->
            findByKey("taken", "alindi") ?: entries.first()
        clean.contains("ertel") || clean.contains("snooze") ->
            findByKey("snooze", "ertel") ?: entries.first()
        clean.contains("atla") || clean.contains("skip") ->
            findByKey("skip", "atla") ?: entries.first()
        else ->
            findByKey("miss", "kacir") ?: entries.last()
    }
}

private fun parseAdminDoseLogSafe(docId: String, data: Map<String, Any?>): DoseLog {
    val rawStatus = (data["status"] as? String).orEmpty()
    return DoseLog(
        id = docId,
        profileId = (data["profileId"] as? String).orEmpty(),
        personUid = (data["personUid"] as? String).orEmpty(),
        medicationId = (data["medicationId"] as? String).orEmpty(),
        medicationName = (data["medicationName"] as? String).orEmpty(),
        dateKey = (data["dateKey"] as? String).orEmpty(),
        scheduledTime = (data["scheduledTime"] as? String).orEmpty(),
        status = resolveAdminDoseStatus(rawStatus)
    )
}

private fun estimateMissedDosesAdmin(
    profiles: List<Profile>,
    medications: List<Medication>,
    todayLogs: List<DoseLog>
): Int {
    val now = Calendar.getInstance()
    val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val loggedKeys = todayLogs.map { "${it.medicationId}_${it.scheduledTime}" }.toSet()

    var missed = 0
    val activeProfileIds = profiles.map { it.id }.toSet()
    val targetMeds = if (activeProfileIds.isEmpty()) medications else medications.filter {
        it.profileId.isBlank() || activeProfileIds.contains(it.profileId)
    }

    for (med in targetMeds) {
        val clocks = med.saat.split(",", "/", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        for (rawClock in clocks) {
            val parts = rawClock.replace(".", ":").split(":")
            if (parts.size != 2) continue
            val h = parts[0].trim().toIntOrNull() ?: continue
            val m = parts[1].trim().toIntOrNull() ?: continue
            if (h !in 0..23 || m !in 0..59) continue
            val formatted = String.format(Locale.getDefault(), "%02d:%02d", h, m)
            if (!loggedKeys.contains("${med.id}_$formatted") && nowMinutes > h * 60 + m + 60) {
                missed++
            }
        }
    }
    return missed
}

private fun adminRoleLabelTr(rawRole: String): String {
    val upper = rawRole.trim().uppercase(Locale.ROOT)
    return when {
        upper.contains("ADMIN") -> "Admin"
        upper.contains("MANAGER") || upper.contains("YONET") || upper.contains("YÖNET") -> "Yönetici"
        else -> "Kullanıcı"
    }
}

private fun nextRoleOptionTr(current: String): AdminNextRoleOption {
    val upper = current.trim().uppercase(Locale.ROOT)
    return when {
        upper.contains("ADMIN") -> AdminNextRoleOption("user", "Kullanıcı Yap")
        upper.contains("MANAGER") || upper.contains("YONET") || upper.contains("YÖNET") ->
            AdminNextRoleOption("admin", "Admin Yap")
        else -> AdminNextRoleOption("manager", "Yönetici Yap")
    }
}

@Composable
private fun AdminStatCard(
    title: String,
    value: String,
    subtitle: String,
    isAlert: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isAlert) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isAlert) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = value,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAlert) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = if (isAlert) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHomeScreen(
    user: AppUser,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firestore = remember { FirebaseFirestore.getInstance() }
    val todayKey = remember { adminTodayKey() }

    // 0: Pano, 1: Kullanıcılar, 2: Destek, 3: Duyuru
    var selectedTab by remember { mutableIntStateOf(0) }
    var roleFilter by remember { mutableStateOf(AdminRoleFilter.ALL) }
    var ticketFilter by remember { mutableStateOf(AdminTicketFilter.ALL) }

    var usersList by remember { mutableStateOf(listOf<AdminUserRecord>()) }
    var profilesList by remember { mutableStateOf(listOf<Profile>()) }
    var medicationsList by remember { mutableStateOf(listOf<Medication>()) }
    var todayLogs by remember { mutableStateOf(listOf<DoseLog>()) }
    var tickets by remember { mutableStateOf(listOf<AdminSupportTicket>()) }
    var announcements by remember { mutableStateOf(listOf<AdminAnnouncementItem>()) }

    var replyDrafts by remember { mutableStateOf(mapOf<String, String>()) }

    var editingAnnouncementId by remember { mutableStateOf<String?>(null) }
    var announcementTitle by remember { mutableStateOf("") }
    var announcementMessage by remember { mutableStateOf("") }
    var isSavingAnnouncement by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        firestore.collection("users")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    usersList = snap.documents.map { doc ->
                        val rawRole = (doc.getString("rol") ?: doc.getString("role") ?: "USER")
                            .trim()
                            .uppercase(Locale.ROOT)
                        val activeVal = doc.getBoolean("isActive")
                            ?: ((doc.getString("durum") ?: doc.getString("status"))
                                ?.lowercase(Locale.ROOT) != "pasif")
                        AdminUserRecord(
                            uid = doc.getString("uid").orEmpty().ifBlank { doc.id },
                            ad = doc.getString("ad").orEmpty().ifBlank {
                                doc.getString("name").orEmpty().ifBlank { "İsimsiz Kullanıcı" }
                            },
                            email = doc.getString("email").orEmpty(),
                            rol = rawRole,
                            isActive = activeVal
                        )
                    }
                }
            }

        firestore.collection("profiles")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    profilesList = snap.documents.mapNotNull { doc ->
                        runCatching { doc.toObject(Profile::class.java)?.copy(id = doc.id) }.getOrNull()
                    }
                }
            }

        firestore.collection("medications")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    medicationsList = snap.documents.mapNotNull { doc ->
                        runCatching { doc.toObject(Medication::class.java)?.copy(id = doc.id) }.getOrNull()
                    }
                }
            }

        firestore.collection("doseLogs")
            .whereEqualTo("dateKey", todayKey)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    todayLogs = snap.documents.map { doc ->
                        parseAdminDoseLogSafe(doc.id, doc.data.orEmpty())
                    }
                }
            }

        firestore.collection("support_tickets")
            .orderBy("createdAtMillis", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    tickets = snap.documents.map { doc ->
                        val sender = (doc.getString("senderName") ?: doc.getString("userName"))
                            .orEmpty()
                            .ifBlank { "Kullanıcı" }
                        AdminSupportTicket(
                            id = doc.id,
                            senderName = sender,
                            subject = doc.getString("subject").orEmpty().ifBlank { "Destek Talebi" },
                            message = doc.getString("message").orEmpty(),
                            status = doc.getString("status").orEmpty().ifBlank { "OPEN" },
                            adminReply = doc.getString("adminReply").orEmpty(),
                            createdAtMillis = doc.getLong("createdAtMillis") ?: 0L
                        )
                    }
                }
            }

        firestore.collection("announcements")
            .orderBy("createdAtMillis", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    announcements = snap.documents.mapNotNull { doc ->
                        AdminAnnouncementItem(
                            id = doc.id,
                            title = doc.getString("title").orEmpty(),
                            message = doc.getString("message").orEmpty(),
                            createdByUid = doc.getString("createdByUid").orEmpty(),
                            createdAtMillis = doc.getLong("createdAtMillis") ?: 0L
                        )
                    }
                }
            }
    }

    val missedDoseCount = remember(profilesList, medicationsList, todayLogs) {
        estimateMissedDosesAdmin(profilesList, medicationsList, todayLogs)
    }

    val takenLogsCount = remember(todayLogs) {
        todayLogs.count { it.status == DoseStatus.TAKEN }
    }

    val complianceRatio = remember(takenLogsCount, todayLogs.size, missedDoseCount) {
        val denom = todayLogs.size + missedDoseCount
        if (denom <= 0) 1f else (takenLogsCount.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
    }

    val activeUsersCount = remember(usersList) {
        usersList.count { it.isActive }
    }

    val openTicketsCount = remember(tickets) {
        tickets.count { it.adminReply.isBlank() }
    }

    val filteredUsers = remember(usersList, roleFilter) {
        when (roleFilter) {
            AdminRoleFilter.ALL -> usersList
            AdminRoleFilter.ADMIN -> usersList.filter { it.rol.contains("ADMIN") }
            AdminRoleFilter.MANAGER -> usersList.filter {
                it.rol.contains("MANAGER") || it.rol.contains("YONET") || it.rol.contains("YÖNET")
            }
            AdminRoleFilter.USER -> usersList.filter {
                !it.rol.contains("ADMIN") &&
                        !it.rol.contains("MANAGER") &&
                        !it.rol.contains("YONET") &&
                        !it.rol.contains("YÖNET")
            }
        }
    }

    val filteredTickets = remember(tickets, ticketFilter) {
        when (ticketFilter) {
            AdminTicketFilter.ALL -> tickets
            AdminTicketFilter.PENDING -> tickets.filter { it.adminReply.isBlank() }
            AdminTicketFilter.REPLIED -> tickets.filter { it.adminReply.isNotBlank() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val titleText = when (selectedTab) {
                        0 -> "Admin Pano"
                        1 -> "Kullanıcı & Rol"
                        2 -> "Destek"
                        else -> "Duyurular"
                    }
                    Text(
                        text = "${user.ad} • $titleText",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                actions = {
                    TextButton(onClick = onLogout) {
                        Text("Çıkış")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text("🛡️", fontSize = 17.sp) },
                    label = { Text("Pano", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("👥", fontSize = 17.sp) },
                    label = { Text("Roller", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Text("📋", fontSize = 17.sp) },
                    label = { Text("Destek", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Text("📢", fontSize = 17.sp) },
                    label = { Text("Duyuru", maxLines = 1) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            when (selectedTab) {
                0 -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Sistem Genel Durumu",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp
                                    )
                                    Text(
                                        text = todayKey,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = "Bugünkü Alınan Doz Oranı: %${(complianceRatio * 100).toInt()} ($takenLogsCount alındı / ${todayLogs.size} kayıt)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                LinearProgressIndicator(
                                    progress = { complianceRatio },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AdminStatCard(
                                title = "KULLANICILAR",
                                value = usersList.size.toString(),
                                subtitle = "$activeUsersCount aktif • ${profilesList.size} profil",
                                modifier = Modifier.weight(1f),
                                onClick = { selectedTab = 1 }
                            )
                            AdminStatCard(
                                title = "KAÇIRILAN DOZ",
                                value = missedDoseCount.toString(),
                                subtitle = "${medicationsList.size} kayıtlı ilaç",
                                isAlert = missedDoseCount > 0,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedTab = 2 }
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AdminStatCard(
                                title = "DESTEK TALEBİ",
                                value = tickets.size.toString(),
                                subtitle = "$openTicketsCount bekleyen talep",
                                isAlert = openTicketsCount > 0,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedTab = 2 }
                            )
                            AdminStatCard(
                                title = "DUYURULAR",
                                value = announcements.size.toString(),
                                subtitle = "Yayınlanan duyuru",
                                modifier = Modifier.weight(1f),
                                onClick = { selectedTab = 3 }
                            )
                        }
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Hızlı İşlemler",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { selectedTab = 1 },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Rol Yönet", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Talepler", maxLines = 1)
                                    }
                                    Button(
                                        onClick = { selectedTab = 3 },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Duyuru At", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AdminRoleFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = roleFilter == f,
                                    onClick = { roleFilter = f },
                                    label = { Text(f.label, maxLines = 1) }
                                )
                            }
                        }
                    }

                    items(filteredUsers, key = { it.uid }) { u ->
                        val roleTr = adminRoleLabelTr(u.rol)
                        val nextRole = nextRoleOptionTr(u.rol)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "${u.ad} • $roleTr",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        if (u.email.isNotBlank()) {
                                            Text(
                                                text = u.email,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = if (u.isActive) "Hesap Durumu: Aktif" else "Hesap Durumu: Pasif",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (u.isActive) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val nextActive = !u.isActive
                                            scope.launch {
                                                runCatching {
                                                    firestore.collection("users")
                                                        .document(u.uid)
                                                        .update("isActive", nextActive)
                                                        .await()
                                                }.onSuccess {
                                                    Toast.makeText(
                                                        context,
                                                        if (nextActive) {
                                                            "${u.ad} hesabı aktif edildi."
                                                        } else {
                                                            "${u.ad} hesabı pasif yapıldı."
                                                        },
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }.onFailure { e ->
                                                    Toast.makeText(
                                                        context,
                                                        e.localizedMessage ?: "Durum güncellenemedi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    ) {
                                        Text(if (u.isActive) "Pasif Yap" else "Aktif Yap")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                runCatching {
                                                    firestore.collection("users")
                                                        .document(u.uid)
                                                        .update("rol", nextRole.firestoreValue)
                                                        .await()
                                                }.onSuccess {
                                                    val updatedRoleTr = adminRoleLabelTr(nextRole.firestoreValue)
                                                    Toast.makeText(
                                                        context,
                                                        "${u.ad} kullanıcısının rolü $updatedRoleTr olarak güncellendi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }.onFailure { e ->
                                                    Toast.makeText(
                                                        context,
                                                        e.localizedMessage ?: "Rol güncellenemedi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    ) {
                                        Text(nextRole.buttonLabelTr)
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AdminTicketFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = ticketFilter == f,
                                    onClick = { ticketFilter = f },
                                    label = { Text(f.label, maxLines = 1) }
                                )
                            }
                        }
                    }

                    if (filteredTickets.isEmpty()) {
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Bu filtreye uygun destek talebi bulunmuyor.",
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredTickets, key = { it.id }) { t ->
                            val isReplied = t.adminReply.isNotBlank()
                            val currentReply = replyDrafts[t.id] ?: t.adminReply
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${t.subject} • ${t.senderName}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (isReplied) "Yanıtlandı" else "Bekliyor",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isReplied) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    }

                                    if (t.message.isNotBlank()) {
                                        Text(text = t.message, fontSize = 13.sp)
                                    }

                                    OutlinedTextField(
                                        value = currentReply,
                                        onValueChange = { updatedText ->
                                            val nextMap = replyDrafts.toMutableMap()
                                            nextMap[t.id] = updatedText
                                            replyDrafts = nextMap
                                        },
                                        label = { Text("Yanıtınız") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Button(
                                            onClick = {
                                                val replyToSave = currentReply.trim()
                                                if (replyToSave.isBlank()) {
                                                    Toast.makeText(
                                                        context,
                                                        "Lütfen bir yanıt yazın.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                    return@Button
                                                }
                                                scope.launch {
                                                    runCatching {
                                                        firestore.collection("support_tickets")
                                                            .document(t.id)
                                                            .update(
                                                                mapOf(
                                                                    "status" to "Yanıtlandı",
                                                                    "adminReply" to replyToSave
                                                                )
                                                            )
                                                            .await()
                                                    }.onSuccess {
                                                        Toast.makeText(
                                                            context,
                                                            if (isReplied) "Yanıt güncellendi." else "Yanıt gönderildi.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }.onFailure { e ->
                                                        Toast.makeText(
                                                            context,
                                                            e.localizedMessage ?: "Yanıt gönderilemedi.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            }
                                        ) {
                                            Text(if (isReplied) "Güncelle" else "Yanıtla")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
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
                                    text = if (editingAnnouncementId != null) "Duyuru Düzenle" else "Yeni Duyuru Yayınla",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                OutlinedTextField(
                                    value = announcementTitle,
                                    onValueChange = { announcementTitle = it },
                                    label = { Text("Başlık") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = announcementMessage,
                                    onValueChange = { announcementMessage = it },
                                    label = { Text("Mesaj") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (editingAnnouncementId != null) {
                                        OutlinedButton(
                                            onClick = {
                                                editingAnnouncementId = null
                                                announcementTitle = ""
                                                announcementMessage = ""
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("İptal")
                                        }
                                    }
                                    Button(
                                        enabled = !isSavingAnnouncement,
                                        onClick = {
                                            if (announcementTitle.isBlank() || announcementMessage.isBlank()) {
                                                Toast.makeText(
                                                    context,
                                                    "Başlık ve mesaj girin.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@Button
                                            }
                                            scope.launch {
                                                isSavingAnnouncement = true
                                                val editId = editingAnnouncementId
                                                val result = runCatching {
                                                    if (editId != null) {
                                                        firestore.collection("announcements")
                                                            .document(editId)
                                                            .update(
                                                                mapOf(
                                                                    "title" to announcementTitle.trim(),
                                                                    "message" to announcementMessage.trim()
                                                                )
                                                            )
                                                            .await()
                                                    } else {
                                                        firestore.collection("announcements")
                                                            .add(
                                                                mapOf(
                                                                    "title" to announcementTitle.trim(),
                                                                    "message" to announcementMessage.trim(),
                                                                    "createdByUid" to user.uid,
                                                                    "createdAtMillis" to System.currentTimeMillis()
                                                                )
                                                            )
                                                            .await()
                                                    }
                                                }
                                                result.onSuccess {
                                                    editingAnnouncementId = null
                                                    announcementTitle = ""
                                                    announcementMessage = ""
                                                    Toast.makeText(
                                                        context,
                                                        if (editId != null) "Duyuru güncellendi." else "Duyuru eklendi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }.onFailure { e ->
                                                    Toast.makeText(
                                                        context,
                                                        e.localizedMessage ?: "İşlem başarısız.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                                isSavingAnnouncement = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (editingAnnouncementId != null) "Güncelle" else "Yayınla")
                                    }
                                }
                            }
                        }
                    }

                    items(announcements, key = { it.id }) { ann ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = ann.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(text = ann.message, fontSize = 14.sp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            editingAnnouncementId = ann.id
                                            announcementTitle = ann.title
                                            announcementMessage = ann.message
                                        }
                                    ) {
                                        Text("Düzenle")
                                    }
                                    TextButton(
                                        onClick = {
                                            if (ann.id.isBlank()) {
                                                Toast.makeText(
                                                    context,
                                                    "Duyuru kimliği bulunamadı.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@TextButton
                                            }
                                            scope.launch {
                                                runCatching {
                                                    firestore.collection("announcements")
                                                        .document(ann.id)
                                                        .delete()
                                                        .await()
                                                }.onSuccess {
                                                    if (editingAnnouncementId == ann.id) {
                                                        editingAnnouncementId = null
                                                        announcementTitle = ""
                                                        announcementMessage = ""
                                                    }
                                                    Toast.makeText(
                                                        context,
                                                        "Duyuru silindi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }.onFailure { e ->
                                                    Toast.makeText(
                                                        context,
                                                        e.localizedMessage ?: "Duyuru silinemedi.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }
                                    ) {
                                        Text("Sil", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
