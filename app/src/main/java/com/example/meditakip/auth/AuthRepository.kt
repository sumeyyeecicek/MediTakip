package com.example.meditakip.auth

import com.example.meditakip.model.AppUser
import com.example.meditakip.model.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val users get() = db.collection("users")

    suspend fun register(ad: String, email: String, password: String): Result<AppUser> = resultOf {
        val uid = auth.createUserWithEmailAndPassword(email, password).await().user?.uid
            ?: error("Hesap oluşturulamadı.")
        createUserDoc(uid, ad, email)
    }

    suspend fun login(email: String, password: String): Result<AppUser> = resultOf {
        val firebaseUser = auth.signInWithEmailAndPassword(email, password).await().user
            ?: error("Giriş başarısız.")
        loadOrCreateUser(firebaseUser.uid, firebaseUser.email ?: email)
    }

    suspend fun currentUser(): Result<AppUser?> = resultOf {
        val firebaseUser = auth.currentUser ?: return@resultOf null
        loadOrCreateUser(firebaseUser.uid, firebaseUser.email.orEmpty())
    }

    fun logout() = auth.signOut()

    private suspend fun loadOrCreateUser(uid: String, email: String): AppUser {
        val snap = users.document(uid).get().await()
        val user = if (snap.exists()) snap.toAppUser() else createUserDoc(uid, "", email)
        if (user.askida) {
            auth.signOut()
            throw AccountSuspendedException()
        }
        return user
    }

    private suspend fun createUserDoc(uid: String, ad: String, email: String): AppUser {
        val data = hashMapOf<String, Any>(
            "uid" to uid,
            "ad" to ad,
            "email" to email,
            "rol" to UserRole.USER.value,
            "askida" to false,
            "olusturmaTarihi" to FieldValue.serverTimestamp()
        )
        users.document(uid).set(data).await()
        return AppUser(uid = uid, ad = ad, email = email, rol = UserRole.USER, askida = false)
    }

    private fun DocumentSnapshot.toAppUser() = AppUser(
        uid = id,
        ad = getString("ad").orEmpty(),
        email = getString("email").orEmpty(),
        rol = UserRole.fromValue(getString("rol")),
        askida = getBoolean("askida") ?: false
    )

    private inline fun <T> resultOf(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
}