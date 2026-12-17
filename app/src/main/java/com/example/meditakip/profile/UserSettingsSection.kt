package com.example.meditakip.profile

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class AppThemeMode(val label: String) {
    SYSTEM("Sistem"),
    LIGHT("Açık"),
    DARK("Koyu");

    companion object {
        fun fromName(value: String?): AppThemeMode =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

object ThemePreferenceStore {
    private const val PREFS_NAME = "meditakip_prefs"
    private const val KEY_THEME_MODE = "app_theme_mode"

    private val _themeModeFlow = MutableStateFlow(AppThemeMode.SYSTEM)
    val themeModeFlow: StateFlow<AppThemeMode> = _themeModeFlow

    fun loadThemeMode(context: Context): AppThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val loaded = AppThemeMode.fromName(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name))
        _themeModeFlow.value = loaded
        return loaded
    }

    fun saveThemeMode(context: Context, mode: AppThemeMode) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeModeFlow.value = mode
    }
}

@Composable
fun UserSettingsSection(
    selectedProfile: Profile?,
    activeProfileName: String,
    activeMode: ProfileMode,
    currentThemeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onChangeProfile: () -> Unit,
    onProfileUpdated: (ProfileMode, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firestore = remember { FirebaseFirestore.getInstance() }

    var editableName by remember(selectedProfile?.id, activeProfileName) {
        mutableStateOf(selectedProfile?.ad ?: activeProfileName)
    }
    var selectedMode by remember(selectedProfile?.id, activeMode) {
        mutableStateOf(activeMode)
    }
    var isSaving by remember { mutableStateOf(false) }

    val isElderly = activeMode == ProfileMode.ELDERLY
    val titleSize = if (isElderly) 20.sp else 16.sp
    val bodySize = if (isElderly) 17.sp else 14.sp

    val modeOptions = listOf(
        ProfileMode.NORMAL to "Normal Mod",
        ProfileMode.ELDERLY to "Yaşlı Modu",
        ProfileMode.CHILD to "Çocuk Modu"
    )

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
                        text = "🎨 Tema Ayarı",
                        fontSize = titleSize,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Uygulama görünüm tercihini seçin.",
                        fontSize = bodySize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = currentThemeMode == mode,
                                onClick = {
                                    ThemePreferenceStore.saveThemeMode(context, mode)
                                    onThemeModeChange(mode)
                                    Toast.makeText(
                                        context,
                                        "Tema: ${mode.label}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                label = { Text(mode.label, fontSize = bodySize) }
                            )
                        }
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
                        text = "⚙️ Mod ve Profil Yönetimi",
                        fontSize = titleSize,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = editableName,
                        onValueChange = { editableName = it },
                        label = { Text("Aktif Profil Adı", fontSize = bodySize) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Kullanım Modu",
                        fontSize = bodySize,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        modeOptions.forEach { (mode, label) ->
                            FilterChip(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                label = { Text(label, fontSize = if (isElderly) 14.sp else 12.sp) }
                            )
                        }
                    }

                    val firestoreModValue = when (selectedMode) {
                        ProfileMode.ELDERLY -> "yasli"
                        ProfileMode.CHILD -> "cocuk"
                        ProfileMode.NORMAL -> "normal"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onChangeProfile,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Profil Değiştir", fontSize = bodySize)
                        }

                        Button(
                            enabled = !isSaving,
                            onClick = {
                                val trimmedName = editableName.trim()
                                if (trimmedName.isEmpty()) {
                                    Toast.makeText(
                                        context,
                                        "Profil adı boş olamaz.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }

                                val profileId = selectedProfile?.id
                                if (profileId.isNullOrBlank()) {
                                    onProfileUpdated(selectedMode, trimmedName)
                                    Toast.makeText(
                                        context,
                                        "Mod güncellendi.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }

                                scope.launch {
                                    isSaving = true
                                    runCatching {
                                        firestore.collection("profiles")
                                            .document(profileId)
                                            .update(
                                                mapOf(
                                                    "ad" to trimmedName,
                                                    "mod" to firestoreModValue
                                                )
                                            )
                                            .await()
                                    }.onSuccess {
                                        onProfileUpdated(selectedMode, trimmedName)
                                        Toast.makeText(
                                            context,
                                            "Profil ve mod kaydedildi.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { e ->
                                        Toast.makeText(
                                            context,
                                            e.localizedMessage ?: "Güncelleme başarısız.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    isSaving = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Kaydet", fontSize = bodySize)
                        }
                    }
                }
            }
        }
    }
}