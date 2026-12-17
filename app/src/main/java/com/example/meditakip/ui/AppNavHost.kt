package com.example.meditakip.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.meditakip.admin.AdminHomeScreen
import com.example.meditakip.auth.AuthViewModel
import com.example.meditakip.auth.LoginScreen
import com.example.meditakip.auth.RegisterScreen
import com.example.meditakip.auth.SessionState
import com.example.meditakip.manager.ManagerHomeScreen
import com.example.meditakip.medication.MedicationRepository
import com.example.meditakip.model.Medication
import com.example.meditakip.profile.ProfileFormScreen
import com.example.meditakip.profile.ProfilePickerScreen
import com.example.meditakip.profile.ProfileViewModel
import com.example.meditakip.profile.UserHomeScreen
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

private object ProfileRoutes {
    const val ADD_RELATIVE = "profile_add"
    const val EDIT_RELATIVE = "profile_edit"
}

@Composable
fun AppNavHost(
    authVm: AuthViewModel = viewModel(),
    profileVm: ProfileViewModel = viewModel()
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val medRepo = remember(appContext) { MedicationRepository(context = appContext) }
    val firestore = remember { FirebaseFirestore.getInstance() }

    val nav = rememberNavController()
    val session by authVm.session.collectAsStateWithLifecycle()
    val profileUi by profileVm.ui.collectAsStateWithLifecycle()
    val loggedInUser = (session as? SessionState.LoggedIn)?.user
    var showHomeAfterPick by remember { mutableStateOf(false) }

    val handleLogout: () -> Unit = {
        showHomeAfterPick = false
        profileVm.resetForLogout()
        authVm.logout()
    }

    LaunchedEffect(loggedInUser?.uid) {
        val uid = loggedInUser?.uid.orEmpty()
        if (uid.isBlank()) return@LaunchedEffect

        val userReg = firestore.collection("users")
            .document(uid)
            .addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    val activeBool = snap.getBoolean("isActive")
                    val statusStr = (snap.getString("durum") ?: snap.getString("status"))
                        ?.trim()
                        ?.lowercase(Locale.ROOT)
                    val isActive = activeBool ?: (statusStr != "pasif" && statusStr != "inactive")
                    if (!isActive) {
                        handleLogout()
                    }
                }
            }

        val medReg = firestore.collection("medications")
            .whereEqualTo("personUid", uid)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    snap.documents.forEach { doc ->
                        val med = Medication(
                            id = doc.id,
                            profileId = doc.getString("profileId").orEmpty(),
                            personUid = doc.getString("personUid").orEmpty(),
                            ownerUid = doc.getString("ownerUid").orEmpty(),
                            ad = doc.getString("ad").orEmpty(),
                            etkenMadde = doc.getString("etkenMadde").orEmpty(),
                            doz = doc.getString("doz").orEmpty(),
                            saat = doc.getString("saat").orEmpty(),
                            acTok = doc.getString("acTok").orEmpty().ifBlank { "Farketmez" },
                            baslangicTarihi = doc.getString("baslangicTarihi").orEmpty(),
                            bitisTarihi = doc.getString("bitisTarihi").orEmpty(),
                            aktif = doc.getBoolean("aktif") ?: true
                        )
                        medRepo.syncAlarmsForMedication(med, appContext)
                    }
                }
            }

        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            userReg.remove()
            medReg.remove()
        }
    }

    NavHost(navController = nav, startDestination = Routes.LOADING) {
        composable(Routes.LOADING) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        composable(Routes.LOGIN) {
            LoginScreen(vm = authVm, onGoRegister = { nav.navigate(Routes.REGISTER) })
        }
        composable(Routes.REGISTER) {
            RegisterScreen(vm = authVm, onBack = { nav.popBackStack() })
        }
        composable(Routes.USER_HOME) {
            loggedInUser?.let { user ->
                if (!showHomeAfterPick) {
                    ProfilePickerScreen(
                        ownerUid = user.uid,
                        vm = profileVm,
                        onProfileSelected = {
                            showHomeAfterPick = true
                        },
                        onAddRelative = {
                            nav.navigate(ProfileRoutes.ADD_RELATIVE)
                        },
                        onEditRelative = {
                            nav.navigate(ProfileRoutes.EDIT_RELATIVE)
                        },
                        onLogout = handleLogout
                    )
                } else {
                    UserHomeScreen(
                        user = user,
                        selectedProfile = profileUi.selectedProfile,
                        onChangeProfile = {
                            showHomeAfterPick = false
                        },
                        onLogout = handleLogout
                    )
                }
            }
        }
        composable(ProfileRoutes.ADD_RELATIVE) {
            loggedInUser?.let { user ->
                ProfileFormScreen(
                    ownerUid = user.uid,
                    vm = profileVm,
                    existingProfile = null,
                    onBack = { nav.popBackStack() }
                )
            }
        }
        composable(ProfileRoutes.EDIT_RELATIVE) {
            loggedInUser?.let { user ->
                ProfileFormScreen(
                    ownerUid = user.uid,
                    vm = profileVm,
                    existingProfile = profileUi.selectedProfile,
                    onBack = { nav.popBackStack() }
                )
            }
        }
        composable(Routes.MANAGER_HOME) {
            loggedInUser?.let {
                ManagerHomeScreen(
                    user = it,
                    onLogout = handleLogout
                )
            }
        }
        composable(Routes.ADMIN_HOME) {
            loggedInUser?.let {
                AdminHomeScreen(
                    user = it,
                    onLogout = handleLogout
                )
            }
        }
    }

    LaunchedEffect(session) {
        when (val s = session) {
            SessionState.Loading -> Unit
            SessionState.LoggedOut -> {
                showHomeAfterPick = false
                profileVm.resetForLogout()
                nav.navigate(Routes.LOGIN) {
                    popUpTo(nav.graph.id) { inclusive = true }
                }
            }
            is SessionState.LoggedIn -> {
                showHomeAfterPick = false
                nav.navigate(homeRouteFor(s.user.rol)) {
                    popUpTo(nav.graph.id) { inclusive = true }
                }
            }
        }
    }
}
