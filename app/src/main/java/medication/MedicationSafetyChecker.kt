package com.example.meditakip.medication

import com.example.meditakip.model.Medication
import java.util.Locale

data class SafetyWarning(
    val title: String,
    val detail: String,
    val isCritical: Boolean
)

object MedicationSafetyChecker {

    private fun String.norm(): String =
        lowercase(Locale("tr", "TR"))
            .replace("ı", "i")
            .replace("ğ", "g")
            .replace("ü", "u")
            .replace("ş", "s")
            .replace("ö", "o")
            .replace("ç", "c")
            .trim()

    fun analyze(medications: List<Medication>): List<SafetyWarning> {
        if (medications.isEmpty()) return emptyList()
        val warnings = mutableListOf<SafetyWarning>()

        // 1. Aynı etken madde tekrarı kontrolü
        val byIngredient = medications
            .filter { it.etkenMadde.isNotBlank() }
            .groupBy { it.etkenMadde.norm() }
        byIngredient.forEach { (_, list) ->
            if (list.size > 1) {
                val names = list.joinToString(", ") { it.ad }
                warnings.add(
                    SafetyWarning(
                        title = "Aynı Etken Madde Uyarısı",
                        detail = "$names ilaçları aynı etken maddeyi (${list.first().etkenMadde}) içeriyor. Çift doz riskine karşı doktor/eczacınıza danışın.",
                        isCritical = true
                    )
                )
            }
        }

        val combinedText = medications.joinToString(" | ") { "${it.ad} ${it.etkenMadde}".norm() }

        // 2. Yaygın etkileşim kontrolleri
        val hasAspirin = combinedText.contains("aspirin") || combinedText.contains("asetilsalisilik") || combinedText.contains("coraspin")
        val hasNsaid = combinedText.contains("ibuprofen") || combinedText.contains("nurofen") ||
                combinedText.contains("advil") || combinedText.contains("arveles") ||
                combinedText.contains("majezik") || combinedText.contains("naproksen") ||
                combinedText.contains("diklofenak")

        if (hasAspirin && hasNsaid) {
            warnings.add(
                SafetyWarning(
                    title = "İlaç Etkileşimi Riski",
                    detail = "Aspirin ile ağrı kesici (NSAID) birlikte kullanımı mide kanaması riskini artırabilir. Doktor onayı olmadan birlikte almayın.",
                    isCritical = true
                )
            )
        }

        val paracetamolCount = medications.count {
            val t = "${it.ad} ${it.etkenMadde}".norm()
            t.contains("parol") || t.contains("parasetamol") || t.contains("tylol") ||
                    t.contains("aferin") || t.contains("miniset") || t.contains("calpol")
        }
        if (paracetamolCount > 1) {
            warnings.add(
                SafetyWarning(
                    title = "Yüksek Parasetamol Riski",
                    detail = "Listede birden fazla parasetamol içeren ilaç var. Günlük maksimum dozu aşmamaya dikkat edin.",
                    isCritical = true
                )
            )
        }

        // 3. Yaygın yan etki ve kullanım hatırlatmaları
        medications.forEach { med ->
            val t = "${med.ad} ${med.etkenMadde}".norm()
            when {
                t.contains("antibiyotik") || t.contains("augmentin") || t.contains("amoksisilin") || t.contains("klamoks") -> {
                    warnings.add(
                        SafetyWarning(
                            title = "${med.ad} • Kullanım & Yan Etki",
                            detail = "Mide hassasiyeti yapabilir; kutu bitene kadar düzenli saatlerde kullanılması önerilir.",
                            isCritical = false
                        )
                    )
                }
                t.contains("aspirin") || t.contains("ibuprofen") || t.contains("arveles") || t.contains("majezik") -> {
                    if (med.acTok == "Aç") {
                        warnings.add(
                            SafetyWarning(
                                title = "${med.ad} • Mide Uyarısı",
                                detail = "Bu grup ilaçlar aç karnına alındığında mide yanması yapabilir (şu an 'Aç' seçili).",
                                isCritical = false
                            )
                        )
                    }
                }
                t.contains("demir") || t.contains("ferro") || t.contains("gynoferon") -> {
                    warnings.add(
                        SafetyWarning(
                            title = "${med.ad} • Emilim Uyarısı",
                            detail = "Çay, kahve ve süt ürünleri emilimi azaltabilir; C vitamini ile alınması faydalı olabilir.",
                            isCritical = false
                        )
                    )
                }
                t.contains("alerji") || t.contains("zyrtec") || t.contains("aerius") || t.contains("setirizin") -> {
                    warnings.add(
                        SafetyWarning(
                            title = "${med.ad} • Yan Etki Bilgisi",
                            detail = "Bazı kişilerde hafif uyku hali veya dikkat dağınıklığı yapabilir.",
                            isCritical = false
                        )
                    )
                }
            }
        }

        return warnings.distinctBy { "${it.title}_${it.detail}" }
    }
}