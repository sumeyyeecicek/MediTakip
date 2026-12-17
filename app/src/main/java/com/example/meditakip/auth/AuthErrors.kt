package com.example.meditakip.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException

class AccountSuspendedException :
    Exception("Hesabınız askıya alınmıştır. Lütfen yönetici ile iletişime geçin.")

fun Throwable.toTurkishMessage(): String = when (this) {
    is AccountSuspendedException -> message ?: "Hesabınız askıya alınmıştır."
    is FirebaseAuthWeakPasswordException -> "Şifre en az 6 karakter olmalı."
    is FirebaseAuthUserCollisionException -> "Bu e-posta ile zaten bir hesap var."
    is FirebaseAuthInvalidUserException -> "Bu e-postaya ait bir hesap bulunamadı."
    is FirebaseAuthInvalidCredentialsException -> "E-posta veya şifre hatalı."
    is FirebaseNetworkException -> "İnternet bağlantısı yok. Bağlantınızı kontrol edin."
    is FirebaseFirestoreException ->
        if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
            "Yetki hatası: Firestore kuralları yayınlandı mı?"
        else "Veritabanı hatası: ${message.orEmpty()}"
    else -> "Bir hata oluştu: ${message ?: "bilinmeyen hata"}"
}