package com.example.meditakip.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.meditakip.model.AgeUtils
import com.example.meditakip.model.AppUser
import com.example.meditakip.profile.ProfileRepository
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

sealed interface SessionState {
    data object Loading : SessionState
    data object LoggedOut : SessionState
    data class LoggedIn(val user: AppUser) : SessionState
}

data class AuthUiState(
    val loading: Boolean = false,
    val error: String? = null
)

private class PassiveAccountException(
    message: String = "Hesabınız yönetici tarafından pasif duruma alınmıştır."
) : IllegalStateException(message)

class AuthViewModel(
    private val repo: AuthRepository = AuthRepository(),
    private val profileRepo: ProfileRepository = ProfileRepository(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) : ViewModel() {

    private val _session = MutableStateFlow<SessionState>(SessionState.Loading)
    val session: StateFlow<SessionState> = _session.asStateFlow()

    private val _ui = MutableStateFlow(AuthUiState())
    val ui: StateFlow<AuthUiState> = _ui.asStateFlow()

    init {
        restoreSession()
    }

    private suspend fun verifyUserActive(user: AppUser): Result<AppUser> = runCatching {
        if (user.uid.isBlank()) return@runCatching user

        val snap = firestore.collection("users")
            .document(user.uid)
            .get()
            .await()

        if (snap.exists()) {
            val activeFromBool = snap.getBoolean("isActive")
            val statusText = (snap.getString("durum") ?: snap.getString("status"))
                ?.trim()
                ?.lowercase(Locale.ROOT)
            val isActive = activeFromBool ?: (statusText != "pasif" && statusText != "inactive")

            if (!isActive) {
                throw PassiveAccountException()
            }
        }
        user
    }

    private fun restoreSession() {
        viewModelScope.launch {
            repo.currentUser()
                .mapCatching { user ->
                    if (user != null) verifyUserActive(user).getOrThrow() else null
                }
                .onSuccess { user ->
                    _session.value =
                        if (user != null) SessionState.LoggedIn(user) else SessionState.LoggedOut
                }
                .onFailure {
                    repo.logout()
                    _session.value = SessionState.LoggedOut
                }
        }
    }

    fun login(email: String, password: String) {
        val e = email.trim()
        if (e.isEmpty() || password.isEmpty()) {
            _ui.value = AuthUiState(error = "E-posta ve şifre boş olamaz.")
            return
        }
        launchAuth {
            repo.login(e, password).mapCatching { user ->
                verifyUserActive(user).getOrThrow()
            }
        }
    }

    fun register(ad: String, birthDateDisplay: String, email: String, password: String) {
        val a = ad.trim()
        val e = email.trim()
        val isoBirthDate = AgeUtils.displayToIso(birthDateDisplay)

        when {
            a.isEmpty() -> {
                _ui.value = AuthUiState(error = "Ad soyad boş olamaz.")
                return
            }
            birthDateDisplay.isBlank() || isoBirthDate == null || !AgeUtils.isValidBirthDate(isoBirthDate) -> {
                _ui.value = AuthUiState(error = "Geçerli bir doğum tarihi girin (gg.aa.yyyy).")
                return
            }
            e.isEmpty() -> {
                _ui.value = AuthUiState(error = "E-posta boş olamaz.")
                return
            }
            password.length < 6 -> {
                _ui.value = AuthUiState(error = "Şifre en az 6 karakter olmalı.")
                return
            }
        }

        launchAuth {
            repo.register(a, e, password).mapCatching { user ->
                profileRepo.ensureSelfProfile(
                    ownerUid = user.uid,
                    ad = a,
                    dogumTarihi = isoBirthDate
                ).getOrThrow()
                user
            }
        }
    }

    fun logout() {
        repo.logout()
        _session.value = SessionState.LoggedOut
    }

    fun clearError() {
        _ui.update { it.copy(error = null) }
    }

    private fun launchAuth(block: suspend () -> Result<AppUser>) {
        if (_ui.value.loading) return
        _ui.value = AuthUiState(loading = true)
        viewModelScope.launch {
            block()
                .onSuccess { user ->
                    _ui.value = AuthUiState()
                    _session.value = SessionState.LoggedIn(user)
                }
                .onFailure { t ->
                    repo.logout()
                    val msg = if (t is PassiveAccountException) {
                        t.message
                    } else {
                        t.toTurkishMessage()
                    }
                    _ui.value = AuthUiState(error = msg)
                }
        }
    }
}
