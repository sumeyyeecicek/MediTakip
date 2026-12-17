package com.example.meditakip.model

enum class ProfileMode(val value: String) {
    NORMAL("normal"),
    ELDERLY("yasli"),
    CHILD("cocuk");

    companion object {
        fun fromValue(v: String?): ProfileMode = entries.firstOrNull { it.value == v } ?: NORMAL
    }
}

enum class Relation(val value: String, val label: String) {
    SELF("kendim", "Kendim"),
    MOTHER("anne", "Annem"),
    FATHER("baba", "Babam"),
    CHILD("cocuk", "Çocuğum"),
    SPOUSE("es", "Eşim"),
    SIBLING("kardes", "Kardeşim"),
    OTHER("diger", "Diğer");

    companion object {
        fun fromValue(v: String?): Relation = entries.firstOrNull { it.value == v } ?: OTHER
    }
}

data class Profile(
    val id: String = "",
    val ownerUid: String = "",
    val personUid: String = "",
    val ad: String = "",
    val dogumTarihi: String = "", // "yyyy-MM-dd"
    val yakinlik: Relation = Relation.OTHER,
    val mod: ProfileMode = ProfileMode.NORMAL
) {
    val age: Int? get() = AgeUtils.ageOf(dogumTarihi)

    /** -18 veya +65 yaş: yönetici panosunda "gözetimli" rozeti alır */
    val isSupervised: Boolean get() = age?.let { it < 18 || it >= 65 } ?: false
}