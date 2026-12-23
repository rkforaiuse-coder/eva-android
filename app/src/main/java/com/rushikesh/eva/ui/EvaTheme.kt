package com.rushikesh.eva.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.rushikesh.eva.config.Persona

object EvaColors {
    val EvaBg = Color(0xFF0A0D1A)
    val EvaSurface = Color(0xFF13182E)
    val EvaCard = Color(0xFF1B2240)
    val EvaPrimary = Color(0xFF38BDF8)
    val EvaSecondary = Color(0xFFA78BFA)

    val GuruBg = Color(0xFF0B0E14)
    val GuruSurface = Color(0xFF141923)
    val GuruCard = Color(0xFF1D2432)
    val GuruPrimary = Color(0xFFF59E0B)
    val GuruSecondary = Color(0xFFFBBF24)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
    val Success = Color(0xFF22C55E)
    val Danger = Color(0xFFEF4444)
}

@Composable
fun EvaTheme(persona: Persona = Persona.EVA, content: @Composable () -> Unit) {
    val scheme = if (persona == Persona.GURU) {
        darkColorScheme(
            primary = EvaColors.GuruPrimary,
            secondary = EvaColors.GuruSecondary,
            background = EvaColors.GuruBg,
            surface = EvaColors.GuruSurface,
            surfaceVariant = EvaColors.GuruCard,
            onPrimary = Color.Black,
            onBackground = EvaColors.TextPrimary,
            onSurface = EvaColors.TextPrimary,
            onSurfaceVariant = EvaColors.TextMuted,
            error = EvaColors.Danger
        )
    } else {
        darkColorScheme(
            primary = EvaColors.EvaPrimary,
            secondary = EvaColors.EvaSecondary,
            background = EvaColors.EvaBg,
            surface = EvaColors.EvaSurface,
            surfaceVariant = EvaColors.EvaCard,
            onPrimary = Color.Black,
            onBackground = EvaColors.TextPrimary,
            onSurface = EvaColors.TextPrimary,
            onSurfaceVariant = EvaColors.TextMuted,
            error = EvaColors.Danger
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
