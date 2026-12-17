package com.example.meditakip.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.example.meditakip.model.Relation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilePickerScreen(
    ownerUid: String,
    vm: ProfileViewModel,
    onProfileSelected: (Profile) -> Unit,
    onAddRelative: () -> Unit,
    onEditRelative: (Profile) -> Unit,
    onLogout: () -> Unit
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var profileToDelete by remember { mutableStateOf<Profile?>(null) }

    LaunchedEffect(ownerUid) {
        vm.observe(ownerUid)
    }

    profileToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { profileToDelete = null },
            title = { Text("Profili Sil") },
            text = { Text("${target.ad} profilini silmek istediğinize emin misiniz?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        profileToDelete = null
                        vm.deleteProfile(target)
                    }
                ) {
                    Text("Sil", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { profileToDelete = null }) {
                    Text("İptal")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kimin için devam ediyorsunuz?") },
                actions = {
                    TextButton(onClick = onLogout) {
                        Text("Çıkış")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddRelative) {
                Text("+", style = MaterialTheme.typography.titleLarge)
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                ui.loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                ui.error != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = ui.error.orEmpty(),
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { vm.observe(ownerUid) }) {
                            Text("Tekrar Dene")
                        }
                    }
                }
                ui.profiles.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Henüz profil bulunmuyor.")
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onAddRelative) {
                            Text("Profil Ekle")
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(ui.profiles, key = { it.id }) { profile ->
                            ProfileCard(
                                profile = profile,
                                onSelect = {
                                    vm.selectProfile(profile)
                                    onProfileSelected(profile)
                                },
                                onEdit = {
                                    vm.selectProfile(profile)
                                    onEditRelative(profile)
                                },
                                onDelete = {
                                    profileToDelete = profile
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(
    profile: Profile,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val modeLabel = when (profile.mod) {
        ProfileMode.NORMAL -> "Normal Mod"
        ProfileMode.ELDERLY -> "Yaşlı Modu"
        ProfileMode.CHILD -> "Çocuk Modu"
    }
    val ageText = profile.age?.let { "$it yaş" }.orEmpty()
    val canDelete = profile.yakinlik != Relation.SELF

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = profile.ad,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = listOfNotNull(
                            profile.yakinlik.label,
                            ageText.ifEmpty { null }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onEdit) {
                    Text("Düzenle")
                }
                if (canDelete) {
                    TextButton(onClick = onDelete) {
                        Text("Sil", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}