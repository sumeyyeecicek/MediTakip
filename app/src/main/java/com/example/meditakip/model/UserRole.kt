package com.example.meditakip.model
enum class UserRole(val value: String) {
    USER("user"),
    MANAGER("manager"),
    ADMIN("admin");

    companion object {
        fun fromValue(v: String?): UserRole = entries.firstOrNull { it.value == v } ?: USER
    }
}
