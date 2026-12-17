package com.example.meditakip.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.meditakip.model.AgeUtils
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.example.meditakip.model.Relation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val lookupLoading: Boolean = false,
    val lookupChecked: Boolean = false,
    val foundRegisteredProfile: Profile? = null,
    val notRegisteredWarning: String? = null,
    val profiles: List<Profile> = emptyList(),
    val selectedProfile: Profile? = null,
    val error: String? = null
)

class ProfileViewModel(
    private val repo: ProfileRepository = ProfileRepository()
) : ViewModel() {

    private val _ui = MutableStateFlow(ProfileUiState())
    val ui: StateFlow<ProfileUiState> = _ui.asStateFlow()

    private var observeJob: Job? = null
    private var currentOwnerUid: String? = null

    fun observe(ownerUid: String) {
        if (currentOwnerUid == ownerUid && observeJob?.isActive == true) return
        currentOwnerUid = ownerUid
        observeJob?.cancel()

        _ui.update { it.copy(loading = true, error = null) }
        observeJob = viewModelScope.launch {
            repo.observeProfiles(ownerUid)
                .catch { t ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            error = t.localizedMessage ?: "Profiller yüklenemedi."
                        )
                    }
                }
                .collect { list ->
                    _ui.update { prev ->
                        val updatedSelected = prev.selectedProfile?.let { sel ->
                            list.firstOrNull { it.id == sel.id }
                        }
                        prev.copy(
                            loading = false,
                            profiles = list,
                            selectedProfile = updatedSelected,
                            error = null
                        )
                    }
                }
        }
    }

    fun selectProfile(profile: Profile) {
        _ui.update { it.copy(selectedProfile = profile, error = null) }
    }

    fun clearLookupState() {
        _ui.update {
            it.copy(
                lookupChecked = false,
                foundRegisteredProfile = null,
                notRegisteredWarning = null,
                error = null
            )
        }
    }

    fun lookupRegisteredRelative(
        ad: String,
        birthDateDisplay: String = "",
        onFound: (Profile) -> Unit = {}
    ) {
        val trimmedName = ad.trim()
        if (trimmedName.isEmpty()) {
            _ui.update { it.copy(error = "Kayıt aramak için ad soyad girin.") }
            return
        }
        val isoDate = if (birthDateDisplay.isBlank()) null else AgeUtils.displayToIso(birthDateDisplay)
        if (birthDateDisplay.isNotBlank() && (isoDate == null || !AgeUtils.isValidBirthDate(isoDate))) {
            _ui.update { it.copy(error = "Geçerli bir doğum tarihi girin (gg.aa.yyyy).") }
            return
        }

        if (_ui.value.lookupLoading) return
        _ui.update {
            it.copy(
                lookupLoading = true,
                lookupChecked = false,
                foundRegisteredProfile = null,
                notRegisteredWarning = null,
                error = null
            )
        }

        viewModelScope.launch {
            repo.findRegisteredSelfProfile(ad = trimmedName, dogumTarihiIso = isoDate)
                .onSuccess { matched ->
                    if (matched != null) {
                        _ui.update {
                            it.copy(
                                lookupLoading = false,
                                lookupChecked = true,
                                foundRegisteredProfile = matched,
                                notRegisteredWarning = null
                            )
                        }
                        onFound(matched)
                    } else {
                        _ui.update {
                            it.copy(
                                lookupLoading = false,
                                lookupChecked = true,
                                foundRegisteredProfile = null,
                                notRegisteredWarning = "Bu kişi MediTakip'te kayıtlı görünmüyor. " +
                                        "Lütfen yakınının uygulamayı indirip kayıt olmasını sağlayın."
                            )
                        }
                    }
                }
                .onFailure { t ->
                    _ui.update {
                        it.copy(
                            lookupLoading = false,
                            error = t.localizedMessage ?: "Kayıt kontrolü yapılamadı."
                        )
                    }
                }
        }
    }

    fun addProfile(
        ownerUid: String,
        ad: String,
        birthDateDisplay: String,
        yakinlik: Relation,
        mod: ProfileMode,
        onSuccess: () -> Unit = {}
    ) {
        val trimmedName = ad.trim()
        val isoDate = AgeUtils.displayToIso(birthDateDisplay)
        when {
            trimmedName.isEmpty() -> {
                _ui.update { it.copy(error = "Ad soyad boş olamaz.") }
                return
            }
            isoDate == null || !AgeUtils.isValidBirthDate(isoDate) -> {
                _ui.update { it.copy(error = "Geçerli bir doğum tarihi girin (gg.aa.yyyy).") }
                return
            }
            yakinlik == Relation.SELF -> {
                _ui.update { it.copy(error = "Yakın profili için 'Kendim' seçilemez.") }
                return
            }
        }

        if (_ui.value.saving) return
        _ui.update { it.copy(saving = true, notRegisteredWarning = null, error = null) }

        viewModelScope.launch {
            val lookupResult = repo.findRegisteredSelfProfile(ad = trimmedName, dogumTarihiIso = isoDate)
            val registered = lookupResult.getOrElse { t ->
                _ui.update {
                    it.copy(
                        saving = false,
                        error = t.localizedMessage ?: "Kayıt kontrolü yapılamadı."
                    )
                }
                return@launch
            }

            if (registered == null) {
                _ui.update {
                    it.copy(
                        saving = false,
                        lookupChecked = true,
                        foundRegisteredProfile = null,
                        notRegisteredWarning = "Bu kişi MediTakip'te kayıtlı değil. " +
                                "Ekleyebilmek için önce uygulamayı indirip kayıt olması gerekiyor."
                    )
                }
                return@launch
            }

            repo.create(
                ownerUid = ownerUid,
                personUid = registered.personUid.ifBlank { registered.ownerUid },
                ad = registered.ad,
                dogumTarihi = registered.dogumTarihi,
                yakinlik = yakinlik,
                mod = mod
            ).onSuccess { created ->
                _ui.update {
                    it.copy(
                        saving = false,
                        selectedProfile = it.selectedProfile ?: created,
                        foundRegisteredProfile = registered,
                        notRegisteredWarning = null,
                        error = null
                    )
                }
                onSuccess()
            }.onFailure { t ->
                _ui.update {
                    it.copy(
                        saving = false,
                        error = t.localizedMessage ?: "Profil eklenemedi."
                    )
                }
            }
        }
    }

    fun updateProfile(
        existing: Profile,
        ad: String,
        birthDateDisplay: String,
        mod: ProfileMode,
        onSuccess: () -> Unit = {}
    ) {
        val trimmedName = ad.trim()
        val isoDate = AgeUtils.displayToIso(birthDateDisplay)
        when {
            trimmedName.isEmpty() -> {
                _ui.update { it.copy(error = "Ad soyad boş olamaz.") }
                return
            }
            isoDate == null || !AgeUtils.isValidBirthDate(isoDate) -> {
                _ui.update { it.copy(error = "Geçerli bir doğum tarihi girin (gg.aa.yyyy).") }
                return
            }
        }

        if (_ui.value.saving) return
        _ui.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val updated = existing.copy(
                ad = trimmedName,
                dogumTarihi = isoDate!!,
                mod = mod
            )
            repo.update(updated)
                .onSuccess {
                    _ui.update { prev ->
                        val nextSelected = if (prev.selectedProfile?.id == updated.id) {
                            updated
                        } else {
                            prev.selectedProfile
                        }
                        prev.copy(
                            saving = false,
                            selectedProfile = nextSelected,
                            error = null
                        )
                    }
                    onSuccess()
                }
                .onFailure { t ->
                    _ui.update {
                        it.copy(
                            saving = false,
                            error = t.localizedMessage ?: "Profil güncellenemedi."
                        )
                    }
                }
        }
    }

    fun deleteProfile(
        profile: Profile,
        onSuccess: () -> Unit = {}
    ) {
        if (profile.yakinlik == Relation.SELF) {
            _ui.update { it.copy(error = "'Kendim' profili silinemez.") }
            return
        }
        if (_ui.value.saving) return
        _ui.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            repo.delete(profile)
                .onSuccess {
                    _ui.update { prev ->
                        val nextSelected = if (prev.selectedProfile?.id == profile.id) {
                            null
                        } else {
                            prev.selectedProfile
                        }
                        prev.copy(
                            saving = false,
                            selectedProfile = nextSelected,
                            error = null
                        )
                    }
                    onSuccess()
                }
                .onFailure { t ->
                    _ui.update {
                        it.copy(
                            saving = false,
                            error = t.localizedMessage ?: "Profil silinemedi."
                        )
                    }
                }
        }
    }

    fun resetForLogout() {
        observeJob?.cancel()
        observeJob = null
        currentOwnerUid = null
        _ui.value = ProfileUiState()
    }

    fun clearError() {
        _ui.update { it.copy(error = null) }
    }
}