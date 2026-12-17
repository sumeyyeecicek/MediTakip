package com.example.meditakip.model

data class Medication(
    val id: String = "",
    val profileId: String = "",
    val personUid: String = "", // İlacın ait olduğu gerçek kişinin UID'si
    val ownerUid: String = "",
    val ad: String = "",
    val etkenMadde: String = "",
    val doz: String = "",
    val saat: String = "08:00",
    val acTok: String = "Farketmez",   // "Aç", "Tok", "Farketmez"
    val baslangicTarihi: String = "",  // Örn: "2026-12-17"
    val bitisTarihi: String = "",      // İsteğe bağlı: "2026-12-31"
    val aktif: Boolean = true
) {
    val saatListesi: List<String>
        get() = saat.split(",", "/", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}