package com.rushikesh.eva.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.rushikesh.eva.BuildConfig
import com.rushikesh.eva.config.DefaultPersona
import com.rushikesh.eva.config.Persona

object EvaColors {
    val EvaBg = Color(0xFF131314)
    val EvaSurface = Color(0xFF1E1F20)
    val EvaCard = Color(0xFF282A2C)
    val EvaElevated = Color(0xFF2E3033)
    val EvaPrimary = if (BuildConfig.IS_GURU) Color(0xFF22D3EE) else Color(0xFF8AB4F8)
    val EvaSecondary = if (BuildConfig.IS_GURU) Color(0xFFF59E0B) else Color(0xFFA78BFA)
    val EvaGlowEnd = if (BuildConfig.IS_GURU) Color(0xFFF59E0B) else Color(0xFFD96570)

    val UserBubble = Color(0xFF282A2C)
    val BorderSubtle = Color(0xFF333538)
    val CodeBg = Color(0xFF1B1D22)

    val TextPrimary = Color(0xFFE3E3E3)
    val TextSecondary = Color(0xFFC4C7C5)
    val TextMuted = Color(0xFF8E918F)
    val Success = Color(0xFF34A853)
    val Danger = Color(0xFFEA4335)

    val AuroraColors = if (BuildConfig.IS_GURU) listOf(Color(0xFF22D3EE), Color(0xFF38BDF8), Color(0xFFF59E0B)) else listOf(Color(0xFF4C8DF6), Color(0xFF9B72CB), Color(0xFFD96570))
    val GeminiBrush = Brush.horizontalGradient(AuroraColors)
}

@Composable
fun EvaTheme(persona: Persona = DefaultPersona, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = EvaColors.EvaPrimary,
        secondary = EvaColors.EvaSecondary,
        tertiary = EvaColors.EvaGlowEnd,
        background = EvaColors.EvaBg,
        surface = EvaColors.EvaSurface,
        surfaceVariant = EvaColors.EvaCard,
        onPrimary = Color(0xFF0A0F1A),
        onBackground = EvaColors.TextPrimary,
        onSurface = EvaColors.TextPrimary,
        onSurfaceVariant = EvaColors.TextMuted,
        outline = EvaColors.BorderSubtle,
        error = EvaColors.Danger
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
