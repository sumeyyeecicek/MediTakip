package com.example.meditakip.model

data class AppUser(
    val uid: String = "",
    val ad: String = "",
    val email: String = "",
    val rol: UserRole = UserRole.USER,
    val askida: Boolean = false
)