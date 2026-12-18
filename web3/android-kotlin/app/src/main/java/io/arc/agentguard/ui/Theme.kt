package io.arc.agentguard.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Ink {
    val Black = Color(0xFF0A0A0A)
    val Card = Color(0xFF141414)
    val Line = Color(0xFF262626)
    val Paper = Color(0xFFF5F5F2)
    val Muted = Color(0xFF8A8A85)
    val Kill = Color(0xFFFF4500)      // KILL SWITCH / limit pulse
    val Live = Color(0xFF30D158)
    val Frozen = Color(0xFF5AC8FA)
}

val Mono = FontFamily.Monospace

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 40.sp, letterSpacing = (-1).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = Mono, fontSize = 11.sp, letterSpacing = 0.4.sp),
)

@Composable
fun AgentGuardTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (dark) darkColorScheme(
        background = Ink.Black, surface = Ink.Card, onBackground = Ink.Paper, onSurface = Ink.Paper,
        primary = Ink.Kill, secondary = Ink.Live,
    ) else lightColorScheme(
        background = Ink.Paper, surface = Color.White, onBackground = Ink.Black, onSurface = Ink.Black,
        primary = Ink.Kill, secondary = Ink.Live,
    )
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
