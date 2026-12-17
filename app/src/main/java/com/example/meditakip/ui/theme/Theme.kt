package com.example.meditakip.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF00796B),            // Medikal Turkuaz (Ana butonlar, başlıklar)
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB2DFDB),   // Yumuşak Nane (Özet kartları)
    onPrimaryContainer = Color(0xFF003D33),

    secondary = Color(0xFF2E7D32),          // Sağlık Yeşili (Alındı / İçtim vurgusu)
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC8E6C9), // Açık Yeşil (Tamamlanan doz kartları)
    onSecondaryContainer = Color(0xFF0D3B12),

    tertiary = Color(0xFFEF6C00),           // Sıcak Turuncu (Mod & ödül vurgusu)
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE0B2),
    onTertiaryContainer = Color(0xFF4E2600),

    background = Color(0xFFF4F9F8),         // Çok hafif ferah arka plan
    onBackground = Color(0xFF12201E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF12201E),
    surfaceVariant = Color(0xFFE6F0EE),     // Bekleyen doz kartları
    onSurfaceVariant = Color(0xFF3E524F),

    error = Color(0xFFC62828),              // Net Kırmızı (Kaçırılan dozlar)
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DB6AC),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005047),
    onPrimaryContainer = Color(0xFFB2DFDB),

    secondary = Color(0xFF81C784),
    onSecondary = Color(0xFF0A3910),
    secondaryContainer = Color(0xFF1B5E20),
    onSecondaryContainer = Color(0xFFC8E6C9),

    tertiary = Color(0xFFFFB74D),
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF6B3B00),
    onTertiaryContainer = Color(0xFFFFE0B2),

    background = Color(0xFF0F1716),
    onBackground = Color(0xFFE0ECEA),
    surface = Color(0xFF15201E),
    onSurface = Color(0xFFE0ECEA),
    surfaceVariant = Color(0xFF21302E),
    onSurfaceVariant = Color(0xFFB6C9C6),

    error = Color(0xFFEF9A9A),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun MediTakipTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}