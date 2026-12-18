package com.example.veto.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VetoColors {
    val Canvas = Color(0xFFF1F0ED)
    val CardSurface = Color(0xFFFFFFFF)
    val CardSurfaceWarm = Color(0xFFFAF9F6)
    val CardBorder = Color(0xFFE7E5DF)
    val InkPrimary = Color(0xFF171719)
    val InkSecondary = Color(0xFF8B8A87)
    val InkMuted = Color(0xFF636260)
    val InkSubtle = Color(0xFFA2A19E)

    val OrangeAccent = Color(0xFFFD581A)
    val OrangeBright = Color(0xFFFF6D33)
    val OrangeDeep = Color(0xFFDC460E)
    val OrangeGlowCore = Color(0x40FF7236)
    val OrangeGlowMid = Color(0x1EFF8A52)
    val OrangeDiscTint = Color(0xFFFFF6F1)

    val PillInactive = Color(0xFFE5E4E1)
    val SoftChipBg = Color(0xFFF2F1EE)
    val ActionCircleBg = Color(0xFFE4E3E0)
    val MoveBarBg = Color(0xFFEAE9E6)
    val TrackGray = Color(0xFFE1E0DD)
    val DividerHairline = Color(0xFFE9E8E5)

    val SuccessGreen = Color(0xFF3E9C5C)
    val ProgressGreenStart = Color(0xFF62A052)
    val ProgressGreenEnd = Color(0xFF79BA63)

    val InStockBg = Color(0xFFF3E8D5)
    val InStockText = Color(0xFF9A723D)
    val WarmAmber = Color(0xFFC47B2B)
    val WarmAmberLight = Color(0xFFDEA052)
    val DangerRed = Color(0xFFD84A4A)
    val DangerSoftBg = Color(0xFFFBEAEA)
    val SuccessSoftBg = Color(0xFFE7F4EC)
    // Frozen/Halted vault state stays strictly inside Veto's warm sand + bronze-amber palette
    val FrozenAccent = Color(0xFF9A723D)
    val FrozenSoftBg = Color(0xFFF3E8D5)
    val AlertTintBg = Color(0xFFFFF4EE)
    val AlertBorder = Color(0x38FD581A)

    val FrostedBadgeDark = Color(0x883A332D)
    val FrostedBarDark = Color(0xAA534334)
    val FrostedPillWarm = Color(0xAA6A5B4D)
    val FrostedPillDeep = Color(0xB84D3D30)
    val FrostedCircleLight = Color(0xD8FFFFFF)

    // Motion & data visualization tokens (100% warm Veto brand palette, WCAG AA compliant)
    val MorphStart = Color(0xFFFD581A)
    val MorphSuccess = Color(0xFF3E9C5C)
    val DangerInkAA = Color(0xFFB53636)
    val SuccessInkAA = Color(0xFF287240)
    val DisabledButtonBg = Color(0xFF6B6A67)
    val RingOrange = Color(0xFFFD581A)
    val RingAmber = Color(0xFFC47B2B)
    val RingSage = Color(0xFF3E9C5C)
    val RingTrack = Color(0xFFEAE8E3)

    // Activity Calendar Dot Grid intensity ramp
    val HeatDot0 = Color(0xFFE7E6E3)
    val HeatDot1 = Color(0xFFFFD8C4)
    val HeatDot2 = Color(0xFFFFA377)
    val HeatDot3 = Color(0xFFFD581A)
    val HeatDot4 = Color(0xFF171719)
}

object VetoText {
    val Tabular = "tnum"

    val GreetingTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 23.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp,
        color = VetoColors.InkPrimary,
    )

    val ScreenTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.3).sp,
        color = VetoColors.InkPrimary,
    )

    val DisplayAmount = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = Tabular,
        color = VetoColors.InkPrimary,
    )

    val GaugeCounter = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1.4).sp,
        fontFeatureSettings = Tabular,
        color = VetoColors.InkPrimary,
    )

    val CardTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.25).sp,
        color = VetoColors.InkPrimary,
    )

    val SectionTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.25).sp,
        color = VetoColors.InkPrimary,
    )

    val BodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp,
        color = VetoColors.InkPrimary,
    )

    val Caption = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = VetoColors.InkSecondary,
    )

    val Micro = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 10.5.sp,
        lineHeight = 13.sp,
        color = VetoColors.InkSecondary,
    )
}

private val VetoLightScheme = lightColorScheme(
    primary = VetoColors.OrangeAccent,
    onPrimary = Color.White,
    secondary = VetoColors.InkPrimary,
    onSecondary = Color.White,
    background = VetoColors.Canvas,
    onBackground = VetoColors.InkPrimary,
    surface = VetoColors.CardSurface,
    onSurface = VetoColors.InkPrimary,
    surfaceVariant = VetoColors.SoftChipBg,
    onSurfaceVariant = VetoColors.InkSecondary,
    error = VetoColors.DangerRed,
)

@Composable
fun VetoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = VetoLightScheme) {
        CompositionLocalProvider(
            LocalContentColor provides VetoColors.InkPrimary,
            LocalTextStyle provides VetoText.BodyMedium,
            content = content,
        )
    }
}
