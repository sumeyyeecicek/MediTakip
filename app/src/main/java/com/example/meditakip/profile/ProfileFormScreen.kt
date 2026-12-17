package com.example.meditakip.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.meditakip.model.AgeUtils
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.example.meditakip.model.Relation

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileFormScreen(
    ownerUid: String,
    vm: ProfileViewModel,
    existingProfile: Profile? = null,
    onBack: () -> Unit
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val isEdit = existingProfile != null

    DisposableEffect(Unit) {
        onDispose { vm.clearLookupState() }
    }

    val relationOptions = remember {
        Relation.entries.filter { it != Relation.SELF }
    }

    var ad by rememberSaveable(existingProfile?.id) {
        mutableStateOf(existingProfile?.ad.orEmpty())
    }
    var birthDate by rememberSaveable(existingProfile?.id) {
        mutableStateOf(
            existingProfile?.dogumTarihi?.let(AgeUtils::isoToDisplay).orEmpty()
        )
    }
    var yakinlik by rememberSaveable(existingProfile?.id) {
        mutableStateOf(
            existingProfile?.yakinlik?.takeIf { it != Relation.SELF } ?: Relation.MOTHER
        )
    }
    var selectedMode by rememberSaveable(existingProfile?.id) {
        mutableStateOf(existingProfile?.mod ?: ProfileMode.NORMAL)
    }
    var modeManuallyChosen by rememberSaveable(existingProfile?.id) {
        mutableStateOf(isEdit)
    }
    var hasAuthorityConsent by rememberSaveable(existingProfile?.id) {
        mutableStateOf(isEdit)
    }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    var relationMenuExpanded by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(birthDate) {
        val iso = AgeUtils.displayToIso(birthDate)
        if (iso != null && AgeUtils.isValidBirthDate(iso) && !modeManuallyChosen) {
            selectedMode = AgeUtils.suggestedMode(iso)
        }
    }

    if (showDeleteConfirm && existingProfile != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Profili Sil") },
            text = {
                Text("${existingProfile.ad} profilini silmek istediğinize emin misiniz?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        vm.deleteProfile(existingProfile, onSuccess = onBack)
                    }
                ) {
                    Text("Sil", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("İptal")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEdit) "Profili Düzenle" else "Yakın Ekle") },
                navigationIcon = {
                    TextButton(onClick = onBack, enabled = !ui.saving && !ui.lookupLoading) {
                        Text("Geri")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = ad,
                onValueChange = {
                    ad = it
                    localError = null
                    vm.clearLookupState()
                },
                label = { Text("Ad Soyad") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = birthDate,
                onValueChange = {
                    birthDate = it
                    modeManuallyChosen = false
                    localError = null
                    vm.clearLookupState()
                },
                label = { Text("Doğum Tarihi (gg.aa.yyyy)") },
                placeholder = { Text("Örn: 12.08.1955") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (!isEdit) {
                OutlinedButton(
                    onClick = {
                        vm.lookupRegisteredRelative(
                            ad = ad,
                            birthDateDisplay = birthDate,
                            onFound = { found ->
                                ad = found.ad
                                birthDate = AgeUtils.isoToDisplay(found.dogumTarihi)
                                selectedMode = AgeUtils.suggestedMode(found.dogumTarihi)
                                modeManuallyChosen = false
                            }
                        )
                    },
                    enabled = !ui.lookupLoading && !ui.saving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (ui.lookupLoading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Kayıtlı Kişiyi Bul ve Bilgilerini Çek")
                    }
                }

                ui.foundRegisteredProfile?.let { found ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Kayıt bulundu: ${found.ad} (${AgeUtils.isoToDisplay(found.dogumTarihi)}) — bilgileri otomatik çekildi.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                ui.notRegisteredWarning?.let { warning ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = warning,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = relationMenuExpanded,
                    onExpandedChange = {
                        if (!ui.saving && !ui.lookupLoading) {
                            relationMenuExpanded = !relationMenuExpanded
                        }
                    }
                ) {
                    OutlinedTextField(
                        value = yakinlik.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Yakınlık") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = relationMenuExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = relationMenuExpanded,
                        onDismissRequest = { relationMenuExpanded = false }
                    ) {
                        relationOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    yakinlik = option
                                    relationMenuExpanded = false
                                    localError = null
                                    vm.clearError()
                                }
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Yakınlık: ${existingProfile?.yakinlik?.label.orEmpty()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Kullanım Modu",
                style = MaterialTheme.typography.titleSmall
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val modes = listOf(
                    ProfileMode.NORMAL to "Normal",
                    ProfileMode.CHILD to "Çocuk",
                    ProfileMode.ELDERLY to "Yaşlı"
                )
                modes.forEach { (mode, label) ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = {
                            selectedMode = mode
                            modeManuallyChosen = true
                            localError = null
                            vm.clearError()
                        },
                        label = { Text(label) }
                    )
                }
            }

            if (!isEdit) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = hasAuthorityConsent,
                        onCheckedChange = {
                            hasAuthorityConsent = it
                            localError = null
                        }
                    )
                    Text(
                        text = "Bu yakınım adına ilaç takibi yapma yetkim olduğunu ve gerekli açık rızasının alındığını onaylıyorum (KVKK).",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }

            (localError ?: ui.error)?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = {
                    if (existingProfile != null) {
                        vm.updateProfile(
                            existing = existingProfile,
                            ad = ad,
                            birthDateDisplay = birthDate,
                            mod = selectedMode,
                            onSuccess = onBack
                        )
                    } else if (!hasAuthorityConsent) {
                        localError = "Devam etmek için yakınınız adına işlem yapma yetkisini onaylamalısınız."
                    } else {
                        vm.addProfile(
                            ownerUid = ownerUid,
                            ad = ad,
                            birthDateDisplay = birthDate,
                            yakinlik = yakinlik,
                            mod = selectedMode,
                            onSuccess = onBack
                        )
                    }
                },
                enabled = !ui.saving && !ui.lookupLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (ui.saving) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (isEdit) "Değişiklikleri Kaydet" else "Profili Kaydet")
                }
            }

            if (isEdit && existingProfile?.yakinlik != Relation.SELF) {

                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !ui.saving,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Profili Sil")
                }
            }
        }
    }
}