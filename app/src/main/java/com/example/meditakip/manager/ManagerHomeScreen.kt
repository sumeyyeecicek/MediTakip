package com.example.meditakip.manager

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import com.example.meditakip.medication.DoseLogRepository
import com.example.meditakip.medication.MedicationRepository
import com.example.meditakip.model.AppUser
import com.example.meditakip.model.DoseLog
import com.example.meditakip.model.DoseStatus
import com.example.meditakip.model.Medication
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.example.meditakip.model.Relation
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class ManagerFilter(val label: String) {
    ALL("Tümü"),
    MISSED("Kaçırılan Doz"),
    SUPERVISED("Gözetimli (-18/+65)")
}

private data class ManagerAnnouncement(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val createdByUid: String = "",
    val createdAtMillis: Long = 0L
)

private data class ManagerWarningItem(
    val id: String = "",
    val targetProfileName: String = "",
    val title: String = "",
    val message: String = "",
    val createdAtMillis: Long = 0L
)

private data class GroupedProfileItem(
    val groupKey: String,
    val displayName: String,
    val primaryProfile: Profile,
    val records: List<Profile>,
    val missedLabels: List<String>,
    val totalMissed: Int,
    val isSupervised: Boolean
)

private fun normalizePersonKey(name: String, fallbackId: String): String {
    val clean = name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    return clean.ifBlank { fallbackId }
}

private fun managerTodayKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

private fun formatManagerTime(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))
}

private fun resolveDoseStatus(raw: String): DoseStatus {
    val clean = raw.trim().lowercase(Locale.ROOT)
    val entries = DoseStatus.entries
    fun findStatus(vararg keys: String): DoseStatus? =
        entries.firstOrNull { entry ->
            val n = entry.name.lowercase(Locale.ROOT)
            keys.any { k -> n.contains(k) }
        }
    return when {
        clean.contains("alindi") || clean.contains("taken") ->
            findStatus("taken", "alindi") ?: entries.first()
        clean.contains("ertel") || clean.contains("snooze") ->
            findStatus("snooze", "ertel") ?: entries.first()
        clean.contains("atla") || clean.contains("skip") ->
            findStatus("skip", "atla") ?: entries.first()
        else ->
            findStatus("miss", "kacir") ?: entries.last()
    }
}

private fun doseStatusLabelTr(status: DoseStatus): String {
    val n = status.name.lowercase(Locale.ROOT)
    return when {
        n.contains("taken") || n.contains("alindi") -> "Alındı"
        n.contains("snooze") || n.contains("ertel") -> "Ertelendi"
        n.contains("skip") || n.contains("atla") -> "Atlandı"
        else -> "Kaçırıldı"
    }
}

private fun parseDoseLogSafe(docId: String, data: Map<String, Any?>): DoseLog {
    val rawStatus = (data["status"] as? String).orEmpty()
    return DoseLog(
        id = docId,
        profileId = (data["profileId"] as? String).orEmpty(),
        personUid = (data["personUid"] as? String).orEmpty(),
        medicationId = (data["medicationId"] as? String).orEmpty(),
        medicationName = (data["medicationName"] as? String).orEmpty(),
        dateKey = (data["dateKey"] as? String).orEmpty(),
        scheduledTime = (data["scheduledTime"] as? String).orEmpty(),
        status = resolveDoseStatus(rawStatus)
    )
}

private fun parseProfileSafe(doc: DocumentSnapshot): Profile? {
    val data = doc.data ?: return null
    val ad = (data["ad"] as? String).orEmpty().trim()
    val modRaw = (data["mod"] as? String)?.trim()?.lowercase(Locale.ROOT)
    val yakinlikRaw = (data["yakinlik"] as? String)?.trim()?.lowercase(Locale.ROOT)

    return Profile(
        id = doc.id,
        ownerUid = (data["ownerUid"] as? String).orEmpty(),
        personUid = (data["personUid"] as? String).orEmpty(),
        ad = ad,
        dogumTarihi = (data["dogumTarihi"] as? String).orEmpty(),
        yakinlik = Relation.fromValue(yakinlikRaw),
        mod = ProfileMode.fromValue(modRaw)
    )
}

private fun isUnder18OrOver65(profile: Profile): Boolean {
    if (profile.isSupervised || profile.mod == ProfileMode.ELDERLY || profile.mod == ProfileMode.CHILD) {
        return true
    }
    val ageValue = profile.age
    return ageValue != null && (ageValue < 18 || ageValue > 65)
}

private fun docMatchesManager(doc: DocumentSnapshot, managerUid: String): Boolean {
    if (managerUid.isBlank()) return true
    val keys = listOf("ownerUid", "userUid", "uid", "personUid", "managerUid")
    return keys.any { key -> doc.getString(key)?.trim() == managerUid }
}

private fun collectMissedDoseLabelsForProfile(
    profile: Profile,
    medications: List<Medication>,
    todayLogs: List<DoseLog>
): List<String> {
    val personUid = profile.personUid.ifBlank { profile.id }
    val profMeds = medications.filter {
        it.profileId == profile.id || (personUid.isNotBlank() && it.personUid == personUid)
    }
    if (profMeds.isEmpty()) return emptyList()

    val now = Calendar.getInstance()
    val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val logMap = todayLogs
        .filter { it.profileId == profile.id || it.personUid == personUid }
        .associateBy { "${it.medicationId}_${it.scheduledTime}" }

    val missedLabels = mutableListOf<String>()
    for (med in profMeds) {
        val medTitle = med.ad.ifBlank { "İlaç" }
        val times = med.saat.split(",", "/", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        for (rawTime in times) {
            val parts = rawTime.replace(".", ":").split(":")
            if (parts.size != 2) continue
            val h = parts[0].trim().toIntOrNull() ?: continue
            val m = parts[1].trim().toIntOrNull() ?: continue
            if (h !in 0..23 || m !in 0..59) continue
            val formatted = String.format(Locale.getDefault(), "%02d:%02d", h, m)
            val log = logMap["${med.id}_$formatted"]
            if (log == null && nowMinutes > h * 60 + m + 60) {
                missedLabels.add("$medTitle ($formatted)")
            }
        }
    }
    return missedLabels.distinct()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagerHomeScreen(
    user: AppUser,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firestore = remember { FirebaseFirestore.getInstance() }
    val medRepo = remember { MedicationRepository() }
    val doseLogRepo = remember { DoseLogRepository() }
    val todayKey = remember { managerTodayKey() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var profiles by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var medications by remember { mutableStateOf<List<Medication>>(emptyList()) }
    var allDoseLogs by remember { mutableStateOf<List<DoseLog>>(emptyList()) }
    var warnings by remember { mutableStateOf<List<ManagerWarningItem>>(emptyList()) }
    var announcements by remember { mutableStateOf<List<ManagerAnnouncement>>(emptyList()) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(ManagerFilter.ALL) }
    var openedGroupKey by remember { mutableStateOf<String?>(null) }

    var quickMedName by remember { mutableStateOf("") }
    var quickMedDose by remember { mutableStateOf("") }
    var quickMedTime by remember { mutableStateOf("09:00, 21:00") }
    var isMedSaving by remember { mutableStateOf(false) }

    var warningTargetQuery by remember { mutableStateOf("") }
    var selectedWarningGroupKey by remember { mutableStateOf<String?>(null) }
    var warningTitle by remember { mutableStateOf("") }
    var warningBody by remember { mutableStateOf("") }
    var isWarningSending by remember { mutableStateOf(false) }

    var editingAnnouncementId by remember { mutableStateOf<String?>(null) }
    var announcementTitle by remember { mutableStateOf("") }
    var announcementMessage by remember { mutableStateOf("") }
    var isAnnouncementSaving by remember { mutableStateOf(false) }

    LaunchedEffect(user.uid) {
        firestore.collection("profiles")
            .whereEqualTo("ownerUid", user.uid)
            .addSnapshotListener { snap, _ ->
                if (snap != null && !snap.isEmpty) {
                    profiles = snap.documents.mapNotNull { parseProfileSafe(it) }
                } else {
                    firestore.collection("profiles")
                        .addSnapshotListener { allSnap, _ ->
                            if (allSnap != null) {
                                val matched = allSnap.documents
                                    .filter { docMatchesManager(it, user.uid) }
                                    .mapNotNull { parseProfileSafe(it) }
                                profiles = matched.ifEmpty {
                                    allSnap.documents.mapNotNull { parseProfileSafe(it) }
                                }
                            }
                        }
                }
            }

        firestore.collection("medications")
            .whereEqualTo("ownerUid", user.uid)
            .addSnapshotListener { snap, _ ->
                if (snap != null && !snap.isEmpty) {
                    medications = snap.documents.mapNotNull { doc ->
                        runCatching { doc.toObject(Medication::class.java)?.copy(id = doc.id) }.getOrNull()
                    }
                } else {
                    firestore.collection("medications")
                        .addSnapshotListener { allSnap, _ ->
                            if (allSnap != null) {
                                val matched = allSnap.documents
                                    .filter { docMatchesManager(it, user.uid) }
                                    .mapNotNull { doc ->
                                        runCatching { doc.toObject(Medication::class.java)?.copy(id = doc.id) }.getOrNull()
                                    }
                                medications = matched.ifEmpty {
                                    allSnap.documents.mapNotNull { doc ->
                                        runCatching { doc.toObject(Medication::class.java)?.copy(id = doc.id) }.getOrNull()
                                    }
                                }
                            }
                        }
                }
            }

        firestore.collection("doseLogs")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    allDoseLogs = snap.documents.map { doc ->
                        parseDoseLogSafe(doc.id, doc.data.orEmpty())
                    }
                }
            }

        firestore.collection("manager_warnings")
            .orderBy("createdAtMillis", Query.Direction.DESCENDING)
            .limit(20)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    warnings = snap.documents.map { doc ->
                        ManagerWarningItem(
                            id = doc.id,
                            targetProfileName = doc.getString("targetProfileName").orEmpty().ifBlank { "Profil" },
                            title = doc.getString("title").orEmpty(),
                            message = doc.getString("message").orEmpty(),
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
                        ManagerAnnouncement(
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

    val todayLogs = remember(allDoseLogs, todayKey) {
        allDoseLogs.filter { it.dateKey == todayKey }
    }

    val groupedProfiles = remember(profiles, medications, todayLogs) {
        profiles
            .groupBy { normalizePersonKey(it.ad, it.id) }
            .map { (key, list) ->
                val primary = list.first()
                val labels = list
                    .flatMap { collectMissedDoseLabelsForProfile(it, medications, todayLogs) }
                    .distinct()
                val supervisedAny = list.any { isUnder18OrOver65(it) }
                GroupedProfileItem(
                    groupKey = key,
                    displayName = primary.ad.ifBlank { "İsimsiz Profil" },
                    primaryProfile = primary,
                    records = list,
                    missedLabels = labels,
                    totalMissed = labels.size,
                    isSupervised = supervisedAny
                )
            }
            .sortedBy { it.displayName.lowercase(Locale.ROOT) }
    }

    val filteredGroups = remember(groupedProfiles, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        groupedProfiles.filter { grp ->
            val matchesFilter = when (selectedFilter) {
                ManagerFilter.ALL -> true
                ManagerFilter.MISSED -> grp.totalMissed > 0
                ManagerFilter.SUPERVISED -> grp.isSupervised
            }
            val matchesQuery = q.isEmpty() ||
                    grp.displayName.lowercase(Locale.ROOT).contains(q) ||
                    grp.missedLabels.any { it.lowercase(Locale.ROOT).contains(q) }
            matchesFilter && matchesQuery
        }
    }

    val selectedGroup = remember(groupedProfiles, openedGroupKey) {
        groupedProfiles.firstOrNull { it.groupKey == openedGroupKey }
    }

    val totalMissedToday = remember(groupedProfiles) {
        groupedProfiles.sumOf { it.totalMissed }
    }

    val takenStatus = remember {
        DoseStatus.entries.firstOrNull {
            val n = it.name.lowercase(Locale.ROOT)
            n.contains("taken") || n.contains("alindi")
        } ?: DoseStatus.entries.first()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val heading = when (selectedTab) {
                        0 -> selectedGroup?.displayName ?: "Yönetici Pano"
                        1 -> "Uyarı Gönder"
                        else -> "Duyurular"
                    }
                    Text(
                        text = "${user.ad} • $heading",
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
                    icon = { Text("📊", fontSize = 17.sp) },
                    label = { Text("Pano", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("🚨", fontSize = 17.sp) },
                    label = { Text("Uyarı", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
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
                0 -> {
                    val detailGroup = selectedGroup
                    if (detailGroup == null) {
                        LazyColumn(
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
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Tekil Kişi Kartı: ${groupedProfiles.size}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp
                                            )
                                            Text(
                                                text = "Gözetimli (-18/+65): ${groupedProfiles.count { it.isSupervised }}",
                                                fontSize = 13.sp
                                            )
                                        }
                                        Text(
                                            text = "$totalMissedToday kaçırılan doz",
                                            fontWeight = FontWeight.Bold,
                                            color = if (totalMissedToday > 0) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            }
                                        )
                                    }
                                }
                            }

                            item {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    label = { Text("Kişi veya ilaç ara") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ManagerFilter.entries.forEach { filter ->
                                        FilterChip(
                                            selected = selectedFilter == filter,
                                            onClick = { selectedFilter = filter },
                                            label = { Text(filter.label, maxLines = 1) }
                                        )
                                    }
                                }
                            }

                            items(filteredGroups, key = { it.groupKey }) { grp ->
                                val p = grp.primaryProfile
                                val ageStr = p.age?.let { "$it yaş" }.orEmpty()
                                val subText = listOfNotNull(
                                    ageStr.takeIf { it.isNotBlank() },
                                    if (grp.records.size > 1) "${grp.records.size} profil kaydı" else p.yakinlik.label,
                                    "Kaçırılan: ${grp.totalMissed}"
                                ).joinToString(" • ")

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { openedGroupKey = grp.groupKey },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val tag = if (grp.isSupervised) " • Gözetimli" else ""
                                            Text(
                                                text = "${grp.displayName}$tag",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp
                                            )
                                            Text(text = subText, fontSize = 13.sp)
                                            if (grp.missedLabels.isNotEmpty()) {
                                                Text(
                                                    text = "Kaçırılan ilaçlar: ${grp.missedLabels.joinToString(", ")}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                        Button(onClick = { openedGroupKey = grp.groupKey }) {
                                            Text("Aç")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val targetProf = detailGroup.primaryProfile
                        val groupProfileIds = detailGroup.records.map { it.id }.toSet()
                        val groupPersonUids = detailGroup.records
                            .map { it.personUid.ifBlank { it.id } }
                            .filter { it.isNotBlank() }
                            .toSet()

                        val groupMeds = medications.filter { med ->
                            groupProfileIds.contains(med.profileId) ||
                                    (med.personUid.isNotBlank() && groupPersonUids.contains(med.personUid))
                        }
                        val groupMedIds = groupMeds.map { it.id }.toSet()
                        val groupHistoryLogs = allDoseLogs
                            .filter { log ->
                                groupProfileIds.contains(log.profileId) ||
                                        (log.personUid.isNotBlank() && groupPersonUids.contains(log.personUid)) ||
                                        groupMedIds.contains(log.medicationId)
                            }
                            .sortedByDescending { "${it.dateKey} ${it.scheduledTime}" }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(onClick = { openedGroupKey = null }) {
                                        Text("← Listeye Dön")
                                    }
                                    Text(
                                        text = "Kaçırılan: ${detailGroup.totalMissed}",
                                        fontWeight = FontWeight.Bold,
                                        color = if (detailGroup.totalMissed > 0) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }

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
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Profil Detayı • ${detailGroup.displayName}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp
                                        )
                                        detailGroup.records.forEach { rec ->
                                            val agePart = rec.age?.let { "$it yaş" } ?: "Yaş bilgisi yok"
                                            Text(
                                                text = "• ${rec.yakinlik.label} • $agePart • Mod: ${rec.mod.value}",
                                                fontSize = 13.sp
                                            )
                                        }
                                        if (detailGroup.missedLabels.isNotEmpty()) {
                                            Text(
                                                text = "Kaçırılan İlaçlar: ${detailGroup.missedLabels.joinToString(", ")}",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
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
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "İlaç Planı & Yeni İlaç Ekle",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        )

                                        OutlinedTextField(
                                            value = quickMedName,
                                            onValueChange = { quickMedName = it },
                                            label = { Text("İlaç Adı") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = quickMedDose,
                                            onValueChange = { quickMedDose = it },
                                            label = { Text("Doz (Örn: 1 tablet)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = quickMedTime,
                                            onValueChange = { quickMedTime = it },
                                            label = { Text("Saatler (Örn: 09:00, 21:00)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            enabled = !isMedSaving,
                                            onClick = {
                                                if (quickMedName.isBlank() || quickMedTime.isBlank()) {
                                                    Toast.makeText(
                                                        context,
                                                        "İlaç adı ve saat girin.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                    return@Button
                                                }
                                                scope.launch {
                                                    isMedSaving = true
                                                    medRepo.create(
                                                        Medication(
                                                            profileId = targetProf.id,
                                                            personUid = targetProf.personUid.ifBlank { targetProf.id },
                                                            ownerUid = targetProf.ownerUid.ifBlank { user.uid },
                                                            ad = quickMedName.trim(),
                                                            doz = quickMedDose.trim(),
                                                            saat = quickMedTime.trim(),
                                                            baslangicTarihi = todayKey
                                                        )
                                                    ).onSuccess {
                                                        quickMedName = ""
                                                        quickMedDose = ""
                                                        Toast.makeText(
                                                            context,
                                                            "İlaç planı eklendi.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }.onFailure { e ->
                                                        Toast.makeText(
                                                            context,
                                                            e.localizedMessage ?: "Eklenemedi.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                    isMedSaving = false
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("İlaç Ekle")
                                        }

                                        if (groupMeds.isNotEmpty()) {
                                            groupMeds.forEach { med ->
                                                val firstClock = med.saat.split(",", "/", ";", "\n")
                                                    .map { it.trim() }
                                                    .firstOrNull { it.isNotEmpty() }
                                                    .orEmpty()
                                                Card(modifier = Modifier.fillMaxWidth()) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(12.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(med.ad, fontWeight = FontWeight.SemiBold)
                                                            Text(
                                                                text = "Saat: ${med.saat}" + if (med.doz.isNotBlank()) " • ${med.doz}" else "",
                                                                fontSize = 12.sp
                                                            )
                                                        }
                                                        if (firstClock.isNotBlank()) {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    scope.launch {
                                                                        doseLogRepo.markDose(
                                                                            profileId = targetProf.id,
                                                                            personUid = targetProf.personUid.ifBlank { targetProf.id },
                                                                            medicationId = med.id,
                                                                            medicationName = med.ad,
                                                                            dateKey = todayKey,
                                                                            scheduledTime = firstClock,
                                                                            status = takenStatus,
                                                                            markedByUid = user.uid
                                                                        ).onSuccess {
                                                                            Toast.makeText(
                                                                                context,
                                                                                "${med.ad} alındı olarak işaretlendi.",
                                                                                Toast.LENGTH_SHORT
                                                                            ).show()
                                                                        }
                                                                    }
                                                                }
                                                            ) {
                                                                Text("Alındı")
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Text(
                                    text = "Doz Geçmişi (${groupHistoryLogs.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }

                            if (groupHistoryLogs.isEmpty()) {
                                item {
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Bu kişi için doz geçmişi kaydı bulunmuyor.",
                                            modifier = Modifier.padding(14.dp),
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            } else {
                                items(groupHistoryLogs, key = { it.id }) { log ->
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = log.medicationName.ifBlank { "İlaç" },
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${log.dateKey} • ${log.scheduledTime}",
                                                    fontSize = 12.sp
                                                )
                                            }
                                            Text(
                                                text = doseStatusLabelTr(log.status),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val candidateGroups = remember(groupedProfiles, warningTargetQuery) {
                        val q = warningTargetQuery.trim().lowercase(Locale.ROOT)
                        if (q.isEmpty()) groupedProfiles
                        else groupedProfiles.filter {
                            it.displayName.lowercase(Locale.ROOT).contains(q)
                        }
                    }
                    val chosenTarget = remember(groupedProfiles, candidateGroups, selectedWarningGroupKey) {
                        groupedProfiles.firstOrNull { it.groupKey == selectedWarningGroupKey }
                            ?: candidateGroups.firstOrNull()
                    }

                    LazyColumn(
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
                                        text = "Hedef Kişi Seç & Filtrele",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )

                                    OutlinedTextField(
                                        value = warningTargetQuery,
                                        onValueChange = { warningTargetQuery = it },
                                        label = { Text("Kişi ara...") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(candidateGroups, key = { it.groupKey }) { grp ->
                                            FilterChip(
                                                selected = chosenTarget?.groupKey == grp.groupKey,
                                                onClick = { selectedWarningGroupKey = grp.groupKey },
                                                label = { Text(grp.displayName, maxLines = 1) }
                                            )
                                        }
                                    }

                                    Text(
                                        text = "Seçili Hedef: ${chosenTarget?.displayName ?: "Seçilmedi"}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )

                                    OutlinedTextField(
                                        value = warningTitle,
                                        onValueChange = { warningTitle = it },
                                        label = { Text("Uyarı Başlığı") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    OutlinedTextField(
                                        value = warningBody,
                                        onValueChange = { warningBody = it },
                                        label = { Text("Uyarı Mesajı") },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Button(
                                        enabled = !isWarningSending && chosenTarget != null,
                                        onClick = {
                                            val target = chosenTarget ?: return@Button
                                            if (warningTitle.isBlank() || warningBody.isBlank()) {
                                                Toast.makeText(
                                                    context,
                                                    "Uyarı başlığı ve mesajı girin.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@Button
                                            }
                                            val primary = target.primaryProfile
                                            scope.launch {
                                                isWarningSending = true
                                                runCatching {
                                                    firestore.collection("manager_warnings")
                                                        .add(
                                                            mapOf(
                                                                "managerUid" to user.uid,
                                                                "targetProfileId" to primary.id,
                                                                "targetPersonUid" to primary.personUid.ifBlank { primary.id },
                                                                "targetProfileName" to target.displayName,
                                                                "title" to warningTitle.trim(),
                                                                "message" to warningBody.trim(),
                                                                "createdAtMillis" to System.currentTimeMillis()
                                                            )
                                                        )
                                                        .await()
                                                }.onSuccess {
                                                    warningTitle = ""
                                                    warningBody = ""
                                                    Toast.makeText(
                                                        context,
                                                        "${target.displayName} için uyarı gönderildi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }.onFailure { e ->
                                                    Toast.makeText(
                                                        context,
                                                        e.localizedMessage ?: "Uyarı gönderilemedi.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                                isWarningSending = false
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Uyarı Gönder")
                                    }
                                }
                            }
                        }

                        items(warnings, key = { it.id }) { warn ->
                            val timeStr = formatManagerTime(warn.createdAtMillis)
                            Card(modifier = Modifier.fillMaxWidth()) {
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
                                            text = "${warn.targetProfileName} • ${warn.title}",
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (timeStr.isNotBlank()) {
                                            Text(text = timeStr, fontSize = 11.sp)
                                        }
                                    }
                                    Text(text = warn.message, fontSize = 13.sp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(
                                            onClick = {
                                                if (warn.id.isBlank()) {
                                                    Toast.makeText(
                                                        context,
                                                        "Uyarı kimliği bulunamadı.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                    return@TextButton
                                                }
                                                scope.launch {
                                                    runCatching {
                                                        firestore.collection("manager_warnings")
                                                            .document(warn.id)
                                                            .delete()
                                                            .await()
                                                    }.onSuccess {
                                                        Toast.makeText(
                                                            context,
                                                            "Uyarı silindi.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }.onFailure { e ->
                                                        Toast.makeText(
                                                            context,
                                                            e.localizedMessage ?: "Uyarı silinemedi.",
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
                                        enabled = !isAnnouncementSaving,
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
                                                isAnnouncementSaving = true
                                                val editId = editingAnnouncementId
                                                val res = runCatching {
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
                                                res.onSuccess {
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
                                                isAnnouncementSaving = false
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
                        val timeStr = formatManagerTime(ann.createdAtMillis)
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = ann.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (timeStr.isNotBlank()) {
                                        Text(text = timeStr, fontSize = 11.sp)
                                    }
                                }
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
