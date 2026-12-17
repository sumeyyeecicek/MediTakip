package com.example.meditakip.model

enum class DoseStatus(val value: String, val label: String) {
    TAKEN("alindi", "İçtim"),
    SKIPPED("atlandi", "Atlandı"),
    SNOOZED("ertelendi", "Ertelendi");

    companion object {
        fun fromValue(v: String?): DoseStatus? =
            entries.firstOrNull { it.value == v }
    }
}

data class DoseLog(
    val id: String = "",
    val profileId: String = "",
    val personUid: String = "",
    val medicationId: String = "",
    val medicationName: String = "",
    val dateKey: String = "",          // "yyyy-MM-dd" (Örn: "2026-12-16")
    val scheduledTime: String = "",    // "HH:mm" (Örn: "09:00")
    val status: DoseStatus = DoseStatus.TAKEN,
    val markedByUid: String = "",
    val markedByRole: String = "user", // "user" veya "manager"
    val updatedAtMillis: Long = 0L
)