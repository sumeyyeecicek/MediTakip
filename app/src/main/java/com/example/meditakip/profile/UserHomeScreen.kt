package com.example.meditakip.profile

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.meditakip.alarm.DoseAlarmScheduler
import com.example.meditakip.medication.DoseLogRepository
import com.example.meditakip.medication.MedicationRepository
import com.example.meditakip.medication.MedicationSafetySection
import com.example.meditakip.medication.MedicationSideEffectDialog
import com.example.meditakip.medication.NearbyPharmacyButtons
import com.example.meditakip.model.AppUser
import com.example.meditakip.model.DoseLog
import com.example.meditakip.model.DoseStatus
import com.example.meditakip.model.Medication
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.example.meditakip.widget.MediTakipWidgetProvider
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun parseClockTimes(raw: String): List<Pair<Int, Int>>? {
    val tokens = raw.split(",", "/", ";", "\n")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null

    val result = mutableListOf<Pair<Int, Int>>()
    for (token in tokens) {
        val normalized = token.replace(".", ":")
        val parts = normalized.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].trim().toIntOrNull() ?: return null
        val minute = parts[1].trim().toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        result.add(hour to minute)
    }
    return result.distinct()
}

private data class TodayDoseItem(
    val medication: Medication,
    val scheduledTime: String,
    val hour: Int,
    val minute: Int,
    val log: DoseLog?,
    val isMissed: Boolean
)

private fun todayDateKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

private fun isDoseMissed(hour: Int, minute: Int, thresholdMinutes: Int = 60): Boolean {
    val now = Calendar.getInstance()
    val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val scheduledMinutes = hour * 60 + minute
    return nowMinutes > scheduledMinutes + thresholdMinutes
}

private fun resolveSnoozeDoseStatus(): DoseStatus =
    DoseStatus.entries.firstOrNull { entry ->
        val n = entry.name.lowercase(Locale.ROOT)
        n.contains("snooze") || n.contains("ertel") || n.contains("delay")
    } ?: DoseStatus.entries.first()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserHomeScreen(
    user: AppUser,
    selectedProfile: Profile?,
    onChangeProfile: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val medRepo = remember { MedicationRepository() }
    val doseLogRepo = remember { DoseLogRepository() }

    val activeProfileId = selectedProfile?.id ?: "${user.uid}_self"
    val activePersonUid = selectedProfile?.personUid?.ifBlank { user.uid } ?: user.uid
    val initialProfileName = selectedProfile?.ad?.ifBlank { user.ad } ?: user.ad
    val initialMode = selectedProfile?.mod ?: ProfileMode.NORMAL

    var currentProfileName by remember(selectedProfile?.id, initialProfileName) {
        mutableStateOf(initialProfileName)
    }
    var currentMode by remember(selectedProfile?.id, initialMode) {
        mutableStateOf(initialMode)
    }
    var themeMode by remember {
        mutableStateOf(ThemePreferenceStore.loadThemeMode(context))
    }

    val isElderly = currentMode == ProfileMode.ELDERLY
    val isChild = currentMode == ProfileMode.CHILD

    val todayKey = remember { todayDateKey() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Bugün, 1: İlaçlarım, 2: Aile, 3: Geçmiş, 4: Destek, 5: Ayarlar
    var medications by remember { mutableStateOf<List<Medication>>(emptyList()) }
    var doseLogs by remember { mutableStateOf<List<DoseLog>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAddForm by remember { mutableStateOf(false) }
    var editingMed by remember { mutableStateOf<Medication?>(null) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var sideEffectMedName by remember { mutableStateOf<String?>(null) }

    val runWithPinIfChild: (() -> Unit) -> Unit = { action ->
        if (isChild) {
            pendingPinAction = action
        } else {
            action()
        }
    }

    var medName by remember { mutableStateOf("") }
    var activeIngredient by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("09:00, 14:00, 21:00") }
    var acTok by remember { mutableStateOf("Farketmez") }
    var startDate by remember { mutableStateOf(todayKey) }
    var endDate by remember { mutableStateOf("") }

    val openAddForm = {
        errorMsg = null
        editingMed = null
        medName = ""
        activeIngredient = ""
        dose = ""
        time = "09:00, 14:00, 21:00"
        acTok = "Farketmez"
        startDate = todayKey
        endDate = ""
        showAddForm = true
        selectedTab = 1
    }

    val openEditForm: (Medication) -> Unit = { med ->
        errorMsg = null
        editingMed = med
        medName = med.ad
        activeIngredient = med.etkenMadde
        dose = med.doz
        time = med.saat
        acTok = med.acTok.ifBlank { "Farketmez" }
        startDate = med.baslangicTarihi.ifBlank { todayKey }
        endDate = med.bitisTarihi
        showAddForm = true
        selectedTab = 1
    }

    if (pendingPinAction != null) {
        ParentalPinDialog(
            onSuccess = {
                val action = pendingPinAction
                pendingPinAction = null
                action?.invoke()
            },
            onDismiss = { pendingPinAction = null }
        )
    }

    sideEffectMedName?.let { name ->
        MedicationSideEffectDialog(
            medicationName = name,
            isElderly = isElderly,
            onDismiss = { sideEffectMedName = null }
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(activePersonUid) {
        medRepo.observeByPersonUid(activePersonUid).collect { list ->
            medications = list
        }
    }

    LaunchedEffect(activePersonUid) {
        doseLogRepo.observeByPersonUid(activePersonUid).collect { logs ->
            doseLogs = logs
        }
    }

    val todayLogsMap = remember(doseLogs, todayKey) {
        doseLogs
            .filter { it.dateKey == todayKey }
            .associateBy { "${it.medicationId}_${it.scheduledTime}" }
    }

    val todayItems = remember(medications, todayLogsMap) {
        medications.flatMap { med ->
            val times = parseClockTimes(med.saat).orEmpty()
            times.map { (h, m) ->
                val formatted = String.format(Locale.getDefault(), "%02d:%02d", h, m)
                val log = todayLogsMap["${med.id}_$formatted"]
                val missed = log == null && isDoseMissed(h, m)
                TodayDoseItem(
                    medication = med,
                    scheduledTime = formatted,
                    hour = h,
                    minute = m,
                    log = log,
                    isMissed = missed
                )
            }
        }.sortedWith(compareBy({ it.hour }, { it.minute }))
    }

    LaunchedEffect(todayItems, currentProfileName) {
        val total = todayItems.size
        val taken = todayItems.count { it.log?.status == DoseStatus.TAKEN }
        val summary = if (total == 0) {
            "Bugün planlanmış doz yok."
        } else {
            "Bugün: $taken / $total doz alındı"
        }
        val upcoming = todayItems
            .filter { it.log?.status != DoseStatus.TAKEN }
            .take(3)
            .joinToString("\n") { item ->
                val icon = if (item.isMissed) "🔴" else "⏰"
                "$icon ${item.scheduledTime} • ${item.medication.ad}"
            }
            .ifBlank { if (total > 0) "✅ Bugünkü tüm dozlar tamamlandı!" else "" }

        MediTakipWidgetProvider.saveAndRefresh(
            context = context,
            profileName = currentProfileName,
            summary = summary,
            dosesText = upcoming
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val tabTitle = when (selectedTab) {
                        0 -> "Bugün"
                        1 -> "İlaçlarım"
                        2 -> "Aile"
                        3 -> "Geçmiş"
                        4 -> "Destek"
                        else -> "Ayarlar"
                    }
                    val prefix = if (isChild) "🌟 " else ""
                    Text(
                        text = "$prefix$currentProfileName • $tabTitle",
                        fontSize = if (isElderly) 22.sp else 18.sp,
                        fontWeight = if (isElderly) FontWeight.Bold else FontWeight.SemiBold
                    )
                },
                actions = {
                    TextButton(onClick = { runWithPinIfChild(onChangeProfile) }) {
                        Text(
                            text = "Profil",
                            fontSize = if (isElderly) 16.sp else 14.sp
                        )
                    }
                    TextButton(onClick = { runWithPinIfChild(onLogout) }) {
                        Text(
                            text = "Çıkış",
                            fontSize = if (isElderly) 16.sp else 14.sp
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                val navFontSize = if (isElderly) 12.sp else 10.sp
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text(if (isChild) "⭐" else "✓", fontSize = if (isElderly) 20.sp else 16.sp) },
                    label = { Text("Bugün", fontSize = navFontSize, maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { runWithPinIfChild { selectedTab = 1 } },
                    icon = { Text("💊", fontSize = if (isElderly) 20.sp else 16.sp) },
                    label = { Text("İlaçlar", fontSize = navFontSize, maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { runWithPinIfChild { selectedTab = 2 } },
                    icon = { Text("👪", fontSize = if (isElderly) 20.sp else 16.sp) },
                    label = { Text("Aile", fontSize = navFontSize, maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Text(if (isChild) "🏆" else "📅", fontSize = if (isElderly) 20.sp else 16.sp) },
                    label = { Text("Geçmiş", fontSize = navFontSize, maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { runWithPinIfChild { selectedTab = 4 } },
                    icon = { Text("💬", fontSize = if (isElderly) 20.sp else 16.sp) },
                    label = { Text("Destek", fontSize = navFontSize, maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 5,
                    onClick = { runWithPinIfChild { selectedTab = 5 } },
                    icon = { Text("⚙️", fontSize = if (isElderly) 20.sp else 16.sp) },
                    label = { Text("Ayarlar", fontSize = navFontSize, maxLines = 1) }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == 1 && !showAddForm) {
                FloatingActionButton(onClick = openAddForm) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            errorMsg?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            when (selectedTab) {
                0 -> TodayTabContent(
                    todayItems = todayItems,
                    isElderly = isElderly,
                    isChild = isChild,
                    onMarkDose = { item, status ->
                        scope.launch {
                            doseLogRepo.markDose(
                                profileId = activeProfileId,
                                personUid = activePersonUid,
                                medicationId = item.medication.id,
                                medicationName = item.medication.ad,
                                dateKey = todayKey,
                                scheduledTime = item.scheduledTime,
                                status = status,
                                markedByUid = user.uid
                            ).onSuccess {
                                val toastText = if (isChild && status == DoseStatus.TAKEN) {
                                    "Harikasın! ⭐ 1 Yıldız kazandın!"
                                } else {
                                    "${item.medication.ad} (${item.scheduledTime}): ${status.label}"
                                }
                                Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                            }.onFailure { e ->
                                errorMsg = e.localizedMessage
                            }
                        }
                    },
                    onGoToAddMed = { runWithPinIfChild(openAddForm) }
                )

                1 -> MedicationsTabContent(
                    activeProfileName = currentProfileName,
                    isElderly = isElderly,
                    isEditing = editingMed != null,
                    showAddForm = showAddForm,
                    medName = medName,
                    onMedNameChange = { medName = it },
                    activeIngredient = activeIngredient,
                    onActiveIngredientChange = { activeIngredient = it },
                    dose = dose,
                    onDoseChange = { dose = it },
                    time = time,
                    onTimeChange = { time = it },
                    acTok = acTok,
                    onAcTokChange = { acTok = it },
                    startDate = startDate,
                    onStartDateChange = { startDate = it },
                    endDate = endDate,
                    onEndDateChange = { endDate = it },
                    medications = medications,
                    onOpenAddForm = openAddForm,
                    onEditMedication = openEditForm,
                    onShowSideEffects = { med -> sideEffectMedName = med.ad },
                    onCancelAddForm = {
                        showAddForm = false
                        editingMed = null
                    },
                    onSaveMedication = {
                        val parsedTimes = parseClockTimes(time)
                        if (medName.isBlank() || parsedTimes == null) {
                            Toast.makeText(
                                context,
                                "İlaç adı ve geçerli saat(ler) girin (Örn: 09:00, 14:00, 21:00).",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@MedicationsTabContent
                        }

                        val formattedTimes = parsedTimes.joinToString(", ") { (h, m) ->
                            String.format(Locale.getDefault(), "%02d:%02d", h, m)
                        }

                        val currentEdit = editingMed
                        scope.launch {
                            if (currentEdit != null) {
                                val updated = currentEdit.copy(
                                    ad = medName,
                                    etkenMadde = activeIngredient,
                                    doz = dose,
                                    saat = formattedTimes,
                                    acTok = acTok,
                                    baslangicTarihi = startDate,
                                    bitisTarihi = endDate
                                )
                                medRepo.update(updated).onSuccess {
                                    parsedTimes.forEachIndexed { index, (hour, minute) ->
                                        val alarmKey = "${updated.id}_${hour}_${minute}_$index".hashCode()
                                        DoseAlarmScheduler.scheduleDailyAlarm(
                                            context = context,
                                            alarmId = alarmKey,
                                            profileName = currentProfileName,
                                            medName = updated.ad,
                                            dose = updated.doz,
                                            hourOfDay = hour,
                                            minute = minute
                                        )
                                    }
                                    Toast.makeText(
                                        context,
                                        "İlaç güncellendi.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    showAddForm = false
                                    editingMed = null
                                }.onFailure { e ->
                                    errorMsg = e.localizedMessage
                                }
                            } else {
                                medRepo.create(
                                    Medication(
                                        profileId = activeProfileId,
                                        personUid = activePersonUid,
                                        ownerUid = user.uid,
                                        ad = medName,
                                        etkenMadde = activeIngredient,
                                        doz = dose,
                                        saat = formattedTimes,
                                        acTok = acTok,
                                        baslangicTarihi = startDate,
                                        bitisTarihi = endDate
                                    )
                                ).onSuccess { created ->
                                    parsedTimes.forEachIndexed { index, (hour, minute) ->
                                        val alarmKey = "${created.id}_${hour}_${minute}_$index".hashCode()
                                        DoseAlarmScheduler.scheduleDailyAlarm(
                                            context = context,
                                            alarmId = alarmKey,
                                            profileName = currentProfileName,
                                            medName = created.ad,
                                            dose = created.doz,
                                            hourOfDay = hour,
                                            minute = minute
                                        )
                                    }
                                    Toast.makeText(
                                        context,
                                        "İlaç kaydedildi ve ${parsedTimes.size} saat için alarm kuruldu.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    showAddForm = false
                                }.onFailure { e ->
                                    errorMsg = e.localizedMessage
                                }
                            }
                        }
                    },
                    onDeleteMedication = { med ->
                        scope.launch { medRepo.delete(med.id) }
                    }
                )

                2 -> FamilyTabContent(ownerUid = user.uid)

                3 -> HistoryTabContent(
                    doseLogs = doseLogs,
                    isElderly = isElderly,
                    isChild = isChild
                )

                4 -> SupportFeedbackSection(
                    userUid = activePersonUid.ifBlank { user.uid },
                    userName = currentProfileName.ifBlank { user.ad },
                    isElderly = isElderly
                )

                else -> UserSettingsSection(
                    selectedProfile = selectedProfile,
                    activeProfileName = currentProfileName,
                    activeMode = currentMode,
                    currentThemeMode = themeMode,
                    onThemeModeChange = { themeMode = it },
                    onChangeProfile = onChangeProfile,
                    onProfileUpdated = { newMode, newName ->
                        currentMode = newMode
                        currentProfileName = newName
                    }
                )
            }
        }
    }
}

@Composable
private fun TodayTabContent(
    todayItems: List<TodayDoseItem>,
    isElderly: Boolean,
    isChild: Boolean,
    onMarkDose: (TodayDoseItem, DoseStatus) -> Unit,
    onGoToAddMed: () -> Unit
) {
    if (todayItems.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isChild) "🎈 Bugün için görev yok, oyuna devam!" else "Bugün için planlanmış doz yok.",
                fontSize = if (isElderly) 20.sp else 16.sp
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onGoToAddMed) {
                Text("İlaç Ekle", fontSize = if (isElderly) 18.sp else 14.sp)
            }
        }
        return
    }

    val takenCount = todayItems.count { it.log?.status == DoseStatus.TAKEN }
    val missedCount = todayItems.count { it.isMissed }
    val compliancePercent = (takenCount * 100) / todayItems.size
    val snoozeStatus = remember { resolveSnoozeDoseStatus() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isElderly) 16.dp else 12.dp)
    ) {
        if (isChild) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFFECB3)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "⭐ Bugün $takenCount / ${todayItems.size} Yıldız Topladın!",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF5D4037)
                        )
                        Text(
                            text = if (takenCount == todayItems.size) {
                                "Tebrikler süper kahraman, tüm görevler tamam! 🎉"
                            } else {
                                "Her ilacını içtiğinde yeni bir yıldız kazanırsın 🚀"
                            },
                            fontSize = 14.sp,
                            color = Color(0xFF6D4C41)
                        )
                    }
                }
            }
        } else {
            if (isElderly) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        )
                    ) {
                        Text(
                            text = "Yaşlı Modu Aktif • Büyük yazı ve kolay butonlar",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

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
                            .padding(if (isElderly) 20.dp else 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Bugünkü Uyum: %$compliancePercent",
                                fontSize = if (isElderly) 22.sp else 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$takenCount / ${todayItems.size} doz alındı",
                                fontSize = if (isElderly) 18.sp else 14.sp
                            )
                        }
                        if (missedCount > 0) {
                            Text(
                                text = "$missedCount kaçırıldı",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = if (isElderly) 18.sp else 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        items(todayItems, key = { "${it.medication.id}_${it.scheduledTime}" }) { item ->
            val cardColor = if (isChild) {
                when {
                    item.log?.status == DoseStatus.TAKEN -> Color(0xFFC8E6C9)
                    item.isMissed -> Color(0xFFFFCDD2)
                    else -> Color(0xFFE1F5FE)
                }
            } else {
                when {
                    item.log?.status == DoseStatus.TAKEN -> MaterialTheme.colorScheme.secondaryContainer
                    item.isMissed -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardColor)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(if (isElderly) 20.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isElderly) 12.dp else 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val titlePrefix = if (isChild) {
                                if (item.log?.status == DoseStatus.TAKEN) "⭐ " else "💊 "
                            } else ""
                            Text(
                                text = "$titlePrefix${item.scheduledTime} • ${item.medication.ad}",
                                fontSize = if (isElderly) 22.sp else if (isChild) 18.sp else 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val detailParts = buildList {
                                if (item.medication.doz.isNotBlank()) add("Doz: ${item.medication.doz}")
                                if (item.medication.acTok.isNotBlank()) add(item.medication.acTok)
                            }
                            if (detailParts.isNotEmpty()) {
                                Text(
                                    text = detailParts.joinToString(" • "),
                                    fontSize = if (isElderly) 17.sp else 13.sp
                                )
                            }
                        }

                        val statusText = when {
                            item.log != null -> item.log.status.label
                            item.isMissed -> "Kaçırıldı"
                            else -> "Bekliyor"
                        }
                        Text(
                            text = statusText,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isElderly) 17.sp else 13.sp,
                            color = if (item.isMissed && item.log == null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onMarkDose(item, DoseStatus.TAKEN) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isChild) "Aldım ⭐" else "Alındı")
                        }
                        OutlinedButton(
                            onClick = { onMarkDose(item, snoozeStatus) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Ertele")
                        }
                        OutlinedButton(
                            onClick = { onMarkDose(item, DoseStatus.SKIPPED) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Atla")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MedicationsTabContent(
    activeProfileName: String,
    isElderly: Boolean,
    isEditing: Boolean,
    showAddForm: Boolean,
    medName: String,
    onMedNameChange: (String) -> Unit,
    activeIngredient: String,
    onActiveIngredientChange: (String) -> Unit,
    dose: String,
    onDoseChange: (String) -> Unit,
    time: String,
    onTimeChange: (String) -> Unit,
    acTok: String,
    onAcTokChange: (String) -> Unit,
    startDate: String,
    onStartDateChange: (String) -> Unit,
    endDate: String,
    onEndDateChange: (String) -> Unit,
    medications: List<Medication>,
    onOpenAddForm: () -> Unit,
    onEditMedication: (Medication) -> Unit,
    onShowSideEffects: (Medication) -> Unit,
    onCancelAddForm: () -> Unit,
    onSaveMedication: () -> Unit,
    onDeleteMedication: (Medication) -> Unit
) {
    if (showAddForm) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isEditing) "İlacı Düzenle ($activeProfileName)" else "Yeni İlaç Ekle ($activeProfileName)",
                fontSize = if (isElderly) 20.sp else 17.sp,
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = medName,
                onValueChange = onMedNameChange,
                label = { Text("İlaç Adı") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = activeIngredient,
                onValueChange = onActiveIngredientChange,
                label = { Text("Etken Madde (İsteğe bağlı)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = dose,
                onValueChange = onDoseChange,
                label = { Text("Doz (Örn: 1 tablet)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = time,
                onValueChange = onTimeChange,
                label = { Text("Saatler (Örn: 09:00, 14:00, 21:00)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = acTok,
                onValueChange = onAcTokChange,
                label = { Text("Aç / Tok Bilgisi") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = startDate,
                onValueChange = onStartDateChange,
                label = { Text("Başlangıç Tarihi (YYYY-AA-GG)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = endDate,
                onValueChange = onEndDateChange,
                label = { Text("Bitiş Tarihi (İsteğe bağlı)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            MedicationSafetySection(
                medications = medications,
                isElderly = isElderly
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCancelAddForm,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("İptal")
                }
                Button(
                    onClick = onSaveMedication,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isEditing) "Güncelle" else "Kaydet")
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            NearbyPharmacyButtons(isElderly = isElderly)
        }

        if (medications.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Henüz kayıtlı ilaç planı yok.")
                        Button(onClick = onOpenAddForm) {
                            Text("İlk İlacı Ekle")
                        }
                    }
                }
            }
        } else {
            items(medications, key = { it.id }) { med ->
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
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = med.ad,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isElderly) 20.sp else 16.sp
                        )
                        Text(
                            text = "Saatler: ${med.saat}" + if (med.doz.isNotBlank()) " • Doz: ${med.doz}" else "",
                            fontSize = if (isElderly) 16.sp else 13.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(onClick = { onShowSideEffects(med) }) {
                                Text("Yan Etkiler")
                            }
                            TextButton(onClick = { onEditMedication(med) }) {
                                Text("Düzenle")
                            }
                            TextButton(
                                onClick = { onDeleteMedication(med) },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Text("Sil")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTabContent(
    doseLogs: List<DoseLog>,
    isElderly: Boolean,
    isChild: Boolean
) {
    if (doseLogs.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isChild) "🏆 Henüz yıldız geçmişi kaydı yok." else "Henüz doz geçmişi kaydı yok.",
                fontSize = if (isElderly) 19.sp else 15.sp
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(doseLogs, key = { it.id }) { log ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.medicationName.ifBlank { "İlaç" },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (isElderly) 18.sp else 15.sp
                        )
                        Text(
                            text = "${log.dateKey} • ${log.scheduledTime}",
                            fontSize = if (isElderly) 15.sp else 12.sp
                        )
                    }
                    Text(
                        text = log.status.label,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
