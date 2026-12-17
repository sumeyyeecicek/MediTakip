package com.example.meditakip.medication

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class SideEffectInfo(
    val category: String,
    val commonEffects: List<String>,
    val warnings: String
)

object MedicationSideEffectRepository {
    fun getInfo(medicationName: String): SideEffectInfo {
        val name = medicationName.lowercase()
        return when {
            "aspirin" in name || "coraspin" in name || "ecopirin" in name -> SideEffectInfo(
                category = "Kan Sulandırıcı / Ağrı Kesici",
                commonEffects = listOf(
                    "Mide yanması veya hazımsızlık",
                    "Hafif mide bulantısı",
                    "Kolay morarma veya kanama eğilimi"
                ),
                warnings = "Mide rahatsızlığınız varsa tok karnına alın. Şiddetli karın ağrısı veya siyah dışkı durumunda doktorunuza başvurun."
            )
            "parol" in name || "parasetamol" in name || "minose" in name -> SideEffectInfo(
                category = "Ağrı Kesici / Ateş Düşürücü",
                commonEffects = listOf(
                    "Nadiren hafif mide bulantısı",
                    "Ciltte döküntü veya kaşıntı (alerjik durumlarda)"
                ),
                warnings = "Günlük maksimum dozu aşmayın. Alkol ile birlikte kullanımı karaciğeri zorlayabilir."
            )
            "ibuprofen" in name || "nurofen" in name || "dolorex" in name || "majezik" in name || "arveles" in name -> SideEffectInfo(
                category = "NSAİİ Ağrı Kesici / İltihap Giderici",
                commonEffects = listOf(
                    "Mide ağrısı veya ekşime",
                    "Baş dönmesi veya hafif uyku hali",
                    "Tansiyon yükselmesi"
                ),
                warnings = "Mutlaka tok karnına alın. Başka bir ağrı kesici veya kan sulandırıcı ile birlikte kullanmadan önce doktora danışın."
            )
            "vitamin" in name || "b12" in name || "d3" in name || "demir" in name || "magnezyum" in name -> SideEffectInfo(
                category = "Vitamin / Mineral Takviyesi",
                commonEffects = listOf(
                    "Hafif mide bulantısı (aç karnına alındığında)",
                    "Demir takviyelerinde kabızlık veya dışkı renginde koyulaşma",
                    "Magnezyumda bağırsak hareketlerinde artış"
                ),
                warnings = "Önerilen günlük dozu aşmayın. Emilim için genellikle yemeklerle birlikte alınması önerilir."
            )
            "augmentin" in name || "amoksisilin" in name || "antibiyotik" in name || "klamoks" in name -> SideEffectInfo(
                category = "Antibiyotik",
                commonEffects = listOf(
                    "İshal veya karın krampları",
                    "Mide bulantısı",
                    "Ağızda tat değişikliği"
                ),
                warnings = "Kendinizi iyi hissetseniz bile doktorun belirttiği gün boyunca kutuyu bitirin. Şiddetli döküntü veya nefes darlığında acile başvurun."
            )
            "lansor" in name || "nexium" in name || "pantpas" in name || "mide" in name -> SideEffectInfo(
                category = "Mide Koruyucu",
                commonEffects = listOf(
                    "Baş ağrısı",
                    "Hafif kabızlık veya gaz",
                    "Ağız kuruluğu"
                ),
                warnings = "Genellikle sabah kahvaltıdan 30 dakika önce aç karnına alınması etkiyi artırır."
            )
            else -> SideEffectInfo(
                category = "Genel İlaç Bilgisi",
                commonEffects = listOf(
                    "Mide bulantısı veya hazımsızlık",
                    "Baş ağrısı veya hafif baş dönmesi",
                    "Halsizlik veya uyku hali"
                ),
                warnings = "Bu ilaç için özel prospektüs kaydı bulunamadı. Beklenmeyen bir etki veya alerjik reaksiyon (döküntü, şişlik, nefes darlığı) görürseniz doktorunuza veya eczacınıza danışın."
            )
        }
    }
}

@Composable
fun MedicationSideEffectDialog(
    medicationName: String,
    isElderly: Boolean,
    onDismiss: () -> Unit
) {
    val info = MedicationSideEffectRepository.getInfo(medicationName)
    val bodySize = if (isElderly) 16.sp else 14.sp

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "ℹ️ $medicationName • Yan Etkiler",
                fontWeight = FontWeight.Bold,
                fontSize = if (isElderly) 20.sp else 17.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Grup: ${info.category}",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = bodySize
                )

                HorizontalDivider()

                Text(
                    text = "Olası Yaygın Yan Etkiler:",
                    fontWeight = FontWeight.Bold,
                    fontSize = bodySize
                )
                info.commonEffects.forEach { effect ->
                    Text(
                        text = "• $effect",
                        fontSize = bodySize
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "⚠️ Kullanım Uyarısı:",
                    fontWeight = FontWeight.Bold,
                    fontSize = bodySize
                )
                Text(
                    text = info.warnings,
                    fontSize = bodySize
                )

                Text(
                    text = "Not: Bu bilgiler genel bilgilendirme amaçlıdır, tıbbi tavsiye yerine geçmez.",
                    fontSize = if (isElderly) 13.sp else 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Kapat", fontSize = if (isElderly) 16.sp else 14.sp)
            }
        }
    )
}