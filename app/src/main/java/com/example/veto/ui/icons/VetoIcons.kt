package com.example.veto.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Handcrafted thin-stroke Apple HIG / SF-Symbols-inspired vector icons
 * tuned to match the exact visual weight of the reference design.
 */
object VetoIcons {

    private fun strokedIcon(
        name: String,
        strokeWidth: Float = 1.75f,
        block: ImageVector.Builder.(stroke: SolidColor, w: Float) -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        block(SolidColor(Color.Black), strokeWidth)
    }.build()

    private fun ImageVector.Builder.strokePath(
        stroke: SolidColor,
        strokeWidth: Float,
        builder: PathBuilder.() -> Unit,
    ) {
        path(
            fill = null,
            stroke = stroke,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = builder,
        )
    }

    val Calendar: ImageVector by lazy {
        strokedIcon("Calendar", 1.7f) { s, w ->
            strokePath(s, w) {
                // Rounded rect body
                moveTo(5.5f, 5.5f)
                horizontalLineTo(18.5f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, 2.2f, 2.2f)
                verticalLineTo(18.3f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, -2.2f, 2.2f)
                horizontalLineTo(5.5f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, -2.2f, -2.2f)
                verticalLineTo(7.7f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, 2.2f, -2.2f)
                close()
            }
            strokePath(s, w) {
                moveTo(8f, 3.5f); verticalLineTo(6.5f)
                moveTo(16f, 3.5f); verticalLineTo(6.5f)
                moveTo(3.5f, 10f); horizontalLineTo(20.5f)
            }
            path(fill = s) {
                // Subtle date dots
                moveTo(8.5f, 13.8f); arcToRelative(1f, 1f, 0f, true, true, -2f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
                moveTo(13f, 13.8f); arcToRelative(1f, 1f, 0f, true, true, -2f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
                moveTo(17.5f, 13.8f); arcToRelative(1f, 1f, 0f, true, true, -2f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
                moveTo(8.5f, 17.2f); arcToRelative(1f, 1f, 0f, true, true, -2f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
                moveTo(13f, 17.2f); arcToRelative(1f, 1f, 0f, true, true, -2f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
            }
        }
    }

    val LightningFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LightningFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13.6f, 2.5f)
                lineTo(5.8f, 13.1f)
                curveTo(5.4f, 13.6f, 5.8f, 14.3f, 6.4f, 14.3f)
                horizontalLineTo(11.4f)
                lineTo(10.1f, 20.9f)
                curveTo(10.0f, 21.5f, 10.7f, 21.9f, 11.2f, 21.3f)
                lineTo(18.5f, 10.9f)
                curveTo(18.9f, 10.3f, 18.5f, 9.6f, 17.8f, 9.6f)
                horizontalLineTo(12.9f)
                lineTo(14.7f, 3.2f)
                curveTo(14.9f, 2.5f, 14.0f, 2.0f, 13.6f, 2.5f)
                close()
            }
        }.build()
    }

    val Plus: ImageVector by lazy {
        strokedIcon("Plus", 2.0f) { s, w ->
            strokePath(s, w) {
                moveTo(12f, 5.5f); verticalLineTo(18.5f)
                moveTo(5.5f, 12f); horizontalLineTo(18.5f)
            }
        }
    }

    val ArrowUpRight: ImageVector by lazy {
        strokedIcon("ArrowUpRight", 1.9f) { s, w ->
            strokePath(s, w) {
                moveTo(7.5f, 16.5f); lineTo(16.5f, 7.5f)
                moveTo(9.5f, 7.5f); horizontalLineTo(16.5f); verticalLineTo(14.5f)
            }
        }
    }

    val ShoppingBag: ImageVector by lazy {
        strokedIcon("ShoppingBag", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(6.2f, 8.2f)
                horizontalLineTo(17.8f)
                lineTo(18.9f, 18.5f)
                arcToRelative(2.1f, 2.1f, 0f, false, true, -2.1f, 2.3f)
                horizontalLineTo(7.2f)
                arcToRelative(2.1f, 2.1f, 0f, false, true, -2.1f, -2.3f)
                close()
            }
            strokePath(s, w) {
                moveTo(9f, 8.2f)
                verticalLineTo(6.8f)
                arcToRelative(3f, 3f, 0f, false, true, 6f, 0f)
                verticalLineTo(8.2f)
            }
        }
    }

    val Home: ImageVector by lazy {
        strokedIcon("Home", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(4.2f, 10.6f)
                lineTo(10.8f, 4.9f)
                arcToRelative(1.8f, 1.8f, 0f, false, true, 2.4f, 0f)
                lineTo(19.8f, 10.6f)
                verticalLineTo(18.4f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(6.2f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
                close()
            }
            strokePath(s, w) {
                moveTo(9.5f, 20.4f)
                verticalLineTo(14.8f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, -1.5f)
                horizontalLineTo(13f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, 1.5f)
                verticalLineTo(20.4f)
            }
        }
    }

    val Phone: ImageVector by lazy {
        strokedIcon("Phone", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(6.5f, 4.2f)
                horizontalLineTo(9.2f)
                arcToRelative(1f, 1f, 0f, false, true, 1f, 0.85f)
                lineTo(10.7f, 8.2f)
                arcToRelative(1f, 1f, 0f, false, true, -0.35f, 0.95f)
                lineTo(8.7f, 10.4f)
                curveTo(9.6f, 12.6f, 11.4f, 14.4f, 13.6f, 15.3f)
                lineTo(14.85f, 13.65f)
                arcToRelative(1f, 1f, 0f, false, true, 0.95f, -0.35f)
                lineTo(18.95f, 13.8f)
                arcToRelative(1f, 1f, 0f, false, true, 0.85f, 1f)
                verticalLineTo(17.5f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, -2.4f, 2.2f)
                curveTo(10.3f, 19.1f, 4.9f, 13.7f, 4.3f, 6.6f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, 2.2f, -2.4f)
                close()
            }
        }
    }

    val ChatBubble: ImageVector by lazy {
        strokedIcon("ChatBubble", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(12f, 4.2f)
                curveTo(16.6f, 4.2f, 20.2f, 7.5f, 20.2f, 11.6f)
                curveTo(20.2f, 15.7f, 16.6f, 19f, 12f, 19f)
                curveTo(10.7f, 19f, 9.4f, 18.7f, 8.3f, 18.2f)
                lineTo(4.4f, 19.6f)
                lineTo(5.6f, 16.1f)
                curveTo(4.5f, 14.8f, 3.8f, 13.3f, 3.8f, 11.6f)
                curveTo(3.8f, 7.5f, 7.4f, 4.2f, 12f, 4.2f)
                close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokedIcon("Settings", 1.65f) { s, w ->
            strokePath(s, w) {
                // Center circle
                moveTo(14.8f, 12f)
                arcToRelative(2.8f, 2.8f, 0f, true, true, -5.6f, 0f)
                arcToRelative(2.8f, 2.8f, 0f, true, true, 5.6f, 0f)
                close()
            }
            strokePath(s, w) {
                moveTo(12f, 3.5f)
                lineTo(13.2f, 5.5f)
                lineTo(15.5f, 5.1f)
                lineTo(16.2f, 7.3f)
                lineTo(18.5f, 8.1f)
                lineTo(18.1f, 10.4f)
                lineTo(20.1f, 11.8f)
                lineTo(18.5f, 13.6f)
                lineTo(19f, 15.9f)
                lineTo(16.8f, 16.6f)
                lineTo(16f, 18.9f)
                lineTo(13.7f, 18.5f)
                lineTo(12.2f, 20.5f)
                lineTo(10.5f, 18.8f)
                lineTo(8.2f, 19.2f)
                lineTo(7.5f, 17f)
                lineTo(5.2f, 16.2f)
                lineTo(5.6f, 13.9f)
                lineTo(3.7f, 12.4f)
                lineTo(5.4f, 10.6f)
                lineTo(4.9f, 8.3f)
                lineTo(7.1f, 7.6f)
                lineTo(7.9f, 5.3f)
                lineTo(10.2f, 5.7f)
                close()
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        strokedIcon("ChevronLeft", 2.0f) { s, w ->
            strokePath(s, w) {
                moveTo(14.8f, 6.2f)
                lineTo(9f, 12f)
                lineTo(14.8f, 17.8f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokedIcon("ChevronRight", 2.0f) { s, w ->
            strokePath(s, w) {
                moveTo(9.4f, 6.2f)
                lineTo(15.2f, 12f)
                lineTo(9.4f, 17.8f)
            }
        }
    }

    val MoreVertical: ImageVector by lazy {
        ImageVector.Builder(
            name = "MoreVertical",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            val fill = SolidColor(Color.Black)
            path(fill = fill) {
                moveTo(13.3f, 6.5f); arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f); arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
                moveTo(13.3f, 12f); arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f); arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
                moveTo(13.3f, 17.5f); arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f); arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        strokedIcon("Check", 2.3f) { s, w ->
            strokePath(s, w) {
                moveTo(5.8f, 12.4f)
                lineTo(10.1f, 16.7f)
                lineTo(18.5f, 7.6f)
            }
        }
    }

    val Bell: ImageVector by lazy {
        strokedIcon("Bell", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(6.2f, 15.8f)
                horizontalLineTo(17.8f)
                curveTo(18.7f, 15.8f, 19.1f, 14.7f, 18.5f, 14f)
                lineTo(17.4f, 12.8f)
                verticalLineTo(9.8f)
                arcToRelative(5.4f, 5.4f, 0f, false, false, -10.8f, 0f)
                verticalLineTo(12.8f)
                lineTo(5.5f, 14f)
                curveTo(4.9f, 14.7f, 5.3f, 15.8f, 6.2f, 15.8f)
                close()
            }
            strokePath(s, w) {
                moveTo(9.8f, 18.5f)
                arcToRelative(2.3f, 2.3f, 0f, false, false, 4.4f, 0f)
            }
        }
    }

    val HoldPause: ImageVector by lazy {
        strokedIcon("HoldPause", 1.75f) { s, w ->
            strokePath(s, w) {
                // Two sleek pill bars
                moveTo(8.6f, 6.5f)
                horizontalLineTo(9.4f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, 1.1f, 1.1f)
                verticalLineTo(16.4f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, -1.1f, 1.1f)
                horizontalLineTo(8.6f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, -1.1f, -1.1f)
                verticalLineTo(7.6f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, 1.1f, -1.1f)
                close()
                moveTo(14.6f, 6.5f)
                horizontalLineTo(15.4f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, 1.1f, 1.1f)
                verticalLineTo(16.4f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, -1.1f, 1.1f)
                horizontalLineTo(14.6f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, -1.1f, -1.1f)
                verticalLineTo(7.6f)
                arcToRelative(1.1f, 1.1f, 0f, false, true, 1.1f, -1.1f)
                close()
            }
        }
    }

    val Flag: ImageVector by lazy {
        strokedIcon("Flag", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(6.5f, 4.5f)
                verticalLineTo(19.5f)
            }
            strokePath(s, w) {
                moveTo(6.5f, 5.5f)
                curveTo(9.8f, 4.4f, 13.8f, 6.6f, 17.5f, 5.5f)
                verticalLineTo(13.3f)
                curveTo(13.8f, 14.4f, 9.8f, 12.2f, 6.5f, 13.3f)
            }
        }
    }

    val Prohibited: ImageVector by lazy {
        strokedIcon("Prohibited", 1.8f) { s, w ->
            strokePath(s, w) {
                moveTo(20f, 12f)
                arcToRelative(8f, 8f, 0f, true, true, -16f, 0f)
                arcToRelative(8f, 8f, 0f, true, true, 16f, 0f)
                close()
                moveTo(6.4f, 6.4f)
                lineTo(17.6f, 17.6f)
            }
        }
    }

    val CancelCircle: ImageVector by lazy {
        strokedIcon("CancelCircle", 1.8f) { s, w ->
            strokePath(s, w) {
                moveTo(20f, 12f)
                arcToRelative(8f, 8f, 0f, true, true, -16f, 0f)
                arcToRelative(8f, 8f, 0f, true, true, 16f, 0f)
                close()
                moveTo(9.2f, 9.2f); lineTo(14.8f, 14.8f)
                moveTo(14.8f, 9.2f); lineTo(9.2f, 14.8f)
            }
        }
    }

    val Truck: ImageVector by lazy {
        strokedIcon("Truck", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(3f, 7.2f)
                horizontalLineTo(14.2f)
                verticalLineTo(15.5f)
                horizontalLineTo(3f)
                close()
                moveTo(14.2f, 9.5f)
                horizontalLineTo(17.8f)
                lineTo(20.6f, 12.5f)
                verticalLineTo(15.5f)
                horizontalLineTo(14.2f)
            }
            strokePath(s, w) {
                moveTo(8.4f, 17.2f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
                close()
                moveTo(18.6f, 17.2f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
                close()
            }
        }
    }

    val DollarCircle: ImageVector by lazy {
        strokedIcon("DollarCircle", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(12f, 5.8f); verticalLineTo(18.2f)
                moveTo(15.2f, 8.8f)
                curveTo(15.2f, 7.5f, 13.8f, 6.8f, 12f, 6.8f)
                curveTo(10.2f, 6.8f, 8.8f, 7.6f, 8.8f, 9.1f)
                curveTo(8.8f, 10.6f, 10.2f, 11.2f, 12f, 11.7f)
                curveTo(13.8f, 12.2f, 15.3f, 12.9f, 15.3f, 14.6f)
                curveTo(15.3f, 16.3f, 13.8f, 17.2f, 12f, 17.2f)
                curveTo(10.1f, 17.2f, 8.8f, 16.3f, 8.6f, 15f)
            }
        }
    }

    val ShoppingCart: ImageVector by lazy {
        strokedIcon("ShoppingCart", 1.85f) { s, w ->
            strokePath(s, w) {
                moveTo(3.5f, 5.2f)
                horizontalLineTo(5.8f)
                lineTo(7.9f, 14.5f)
                horizontalLineTo(17.5f)
                lineTo(19.6f, 8.1f)
                horizontalLineTo(6.7f)
            }
            path(fill = s) {
                moveTo(10.2f, 18.2f); arcToRelative(1.2f, 1.2f, 0f, true, true, -2.4f, 0f); arcToRelative(1.2f, 1.2f, 0f, true, true, 2.4f, 0f)
                moveTo(17.4f, 18.2f); arcToRelative(1.2f, 1.2f, 0f, true, true, -2.4f, 0f); arcToRelative(1.2f, 1.2f, 0f, true, true, 2.4f, 0f)
            }
        }
    }

    val Clock: ImageVector by lazy {
        strokedIcon("Clock", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(20f, 12f)
                arcToRelative(8f, 8f, 0f, true, true, -16f, 0f)
                arcToRelative(8f, 8f, 0f, true, true, 16f, 0f)
                close()
                moveTo(12f, 7.8f); verticalLineTo(12f); lineTo(15.1f, 13.8f)
            }
        }
    }

    val ReceiptList: ImageVector by lazy {
        strokedIcon("ReceiptList", 1.8f) { s, w ->
            strokePath(s, w) {
                moveTo(6.5f, 4.5f)
                horizontalLineTo(17.5f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, 1.5f)
                verticalLineTo(18f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, 1.5f)
                horizontalLineTo(6.5f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, -1.5f)
                verticalLineTo(6f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, -1.5f)
                close()
                moveTo(8.5f, 9f); horizontalLineTo(15.5f)
                moveTo(8.5f, 12.5f); horizontalLineTo(15.5f)
                moveTo(8.5f, 16f); horizontalLineTo(12.5f)
            }
        }
    }

    val PulseActivity: ImageVector by lazy {
        strokedIcon("PulseActivity", 1.85f) { s, w ->
            strokePath(s, w) {
                moveTo(3.2f, 12.5f)
                horizontalLineTo(6.8f)
                lineTo(9.4f, 6.2f)
                lineTo(13.2f, 18.0f)
                lineTo(16.1f, 10.6f)
                lineTo(17.8f, 12.5f)
                horizontalLineTo(20.8f)
            }
        }
    }

    val AgentsFleet: ImageVector by lazy {
        strokedIcon("AgentsFleet", 1.7f) { s, w ->
            strokePath(s, w) {
                // Rounded AI compute module chip
                moveTo(8.2f, 6.2f)
                horizontalLineTo(15.8f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
                verticalLineTo(15.8f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(8.2f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
                verticalLineTo(8.2f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
                close()
            }
            strokePath(s, w) {
                moveTo(10f, 3.5f); verticalLineTo(6.2f)
                moveTo(14f, 3.5f); verticalLineTo(6.2f)
                moveTo(10f, 17.8f); verticalLineTo(20.5f)
                moveTo(14f, 17.8f); verticalLineTo(20.5f)
                moveTo(3.5f, 10f); horizontalLineTo(6.2f)
                moveTo(3.5f, 14f); horizontalLineTo(6.2f)
                moveTo(17.8f, 10f); horizontalLineTo(20.5f)
                moveTo(17.8f, 14f); horizontalLineTo(20.5f)
            }
            path(fill = s) {
                moveTo(13.5f, 12f)
                arcToRelative(1.5f, 1.5f, 0f, true, true, -3f, 0f)
                arcToRelative(1.5f, 1.5f, 0f, true, true, 3f, 0f)
                close()
            }
        }
    }

    val ShieldRules: ImageVector by lazy {
        strokedIcon("ShieldRules", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(12f, 3.6f)
                lineTo(18.6f, 6.2f)
                verticalLineTo(11.6f)
                curveTo(18.6f, 15.9f, 15.7f, 19.1f, 12f, 20.6f)
                curveTo(8.3f, 19.1f, 5.4f, 15.9f, 5.4f, 11.6f)
                verticalLineTo(6.2f)
                close()
            }
            strokePath(s, w) {
                moveTo(9.4f, 12.1f)
                lineTo(11.2f, 13.9f)
                lineTo(14.9f, 10.1f)
            }
        }
    }

    val VaultWallet: ImageVector by lazy {
        strokedIcon("VaultWallet", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(5.2f, 6.2f)
                horizontalLineTo(17.6f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, 2.2f, 2.2f)
                verticalLineTo(16.6f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, -2.2f, 2.2f)
                horizontalLineTo(5.2f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, -2.2f, -2.2f)
                verticalLineTo(8.4f)
                arcToRelative(2.2f, 2.2f, 0f, false, true, 2.2f, -2.2f)
                close()
            }
            strokePath(s, w) {
                moveTo(15.2f, 10.5f)
                horizontalLineTo(19.8f)
                verticalLineTo(14.5f)
                horizontalLineTo(15.2f)
                arcToRelative(2f, 2f, 0f, false, true, 0f, -4f)
                close()
            }
            path(fill = s) {
                moveTo(16.2f, 12.5f)
                arcToRelative(0.9f, 0.9f, 0f, true, true, -1.8f, 0f)
                arcToRelative(0.9f, 0.9f, 0f, true, true, 1.8f, 0f)
                close()
            }
        }
    }

    val UserProfile: ImageVector by lazy {
        strokedIcon("UserProfile", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(15.4f, 8.2f)
                arcToRelative(3.4f, 3.4f, 0f, true, true, -6.8f, 0f)
                arcToRelative(3.4f, 3.4f, 0f, true, true, 6.8f, 0f)
                close()
            }
            strokePath(s, w) {
                moveTo(5.2f, 19.2f)
                curveTo(5.8f, 15.8f, 8.5f, 14.2f, 12f, 14.2f)
                curveTo(15.5f, 14.2f, 18.2f, 15.8f, 18.8f, 19.2f)
            }
        }
    }

    val PowerKill: ImageVector by lazy {
        strokedIcon("PowerKill", 1.95f) { s, w ->
            strokePath(s, w) {
                moveTo(12f, 4.2f)
                verticalLineTo(11.4f)
            }
            strokePath(s, w) {
                moveTo(7.4f, 7.1f)
                arcToRelative(7.2f, 7.2f, 0f, true, false, 9.2f, 0f)
            }
        }
    }

    val Snowflake: ImageVector by lazy {
        strokedIcon("Snowflake", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(12f, 4f); verticalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(20f)
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }
    }

    val Globe: ImageVector by lazy {
        strokedIcon("Globe", 1.65f) { s, w ->
            strokePath(s, w) {
                moveTo(20f, 12f)
                arcToRelative(8f, 8f, 0f, true, true, -16f, 0f)
                arcToRelative(8f, 8f, 0f, true, true, 16f, 0f)
                close()
                moveTo(4.5f, 12f); horizontalLineTo(19.5f)
                moveTo(12f, 4f)
                curveTo(14.6f, 6.5f, 14.6f, 17.5f, 12f, 20f)
                moveTo(12f, 4f)
                curveTo(9.4f, 6.5f, 9.4f, 17.5f, 12f, 20f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        strokedIcon("Copy", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(9.2f, 8.2f)
                horizontalLineTo(17.5f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, 1.5f)
                verticalLineTo(18f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, 1.5f)
                horizontalLineTo(9.2f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, -1.5f)
                verticalLineTo(9.7f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, -1.5f)
                close()
            }
            strokePath(s, w) {
                moveTo(15.2f, 8.2f)
                verticalLineTo(6.2f)
                arcToRelative(1.5f, 1.5f, 0f, false, false, -1.5f, -1.5f)
                horizontalLineTo(6.5f)
                arcToRelative(1.5f, 1.5f, 0f, false, false, -1.5f, 1.5f)
                verticalLineTo(14.5f)
                arcToRelative(1.5f, 1.5f, 0f, false, false, 1.5f, 1.5f)
                horizontalLineTo(7.7f)
            }
        }
    }

    val RefreshSync: ImageVector by lazy {
        strokedIcon("RefreshSync", 1.8f) { s, w ->
            strokePath(s, w) {
                moveTo(18.6f, 9.2f)
                arcToRelative(7.2f, 7.2f, 0f, false, false, -12.8f, -1.2f)
                moveTo(18.8f, 4.8f); verticalLineTo(9.4f); horizontalLineTo(14.2f)
            }
            strokePath(s, w) {
                moveTo(5.4f, 14.8f)
                arcToRelative(7.2f, 7.2f, 0f, false, false, 12.8f, 1.2f)
                moveTo(5.2f, 19.2f); verticalLineTo(14.6f); horizontalLineTo(9.8f)
            }
        }
    }

    val Fingerprint: ImageVector by lazy {
        strokedIcon("Fingerprint", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(6.8f, 9.5f)
                arcToRelative(5.4f, 5.4f, 0f, false, true, 10.4f, 0f)
                verticalLineTo(13.5f)
                moveTo(9.2f, 10.5f)
                arcToRelative(2.9f, 2.9f, 0f, false, true, 5.6f, 0f)
                verticalLineTo(15.5f)
                moveTo(12f, 11.4f)
                verticalLineTo(18.5f)
                moveTo(7.8f, 14.5f)
                curveTo(7.8f, 16.5f, 8.6f, 18.2f, 10f, 19.3f)
            }
        }
    }

    val Terminal: ImageVector by lazy {
        strokedIcon("Terminal", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(5.5f, 5.5f)
                horizontalLineTo(18.5f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
                verticalLineTo(16.5f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(5.5f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
                verticalLineTo(7.5f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
                close()
                moveTo(7.5f, 10f); lineTo(10.2f, 12.2f); lineTo(7.5f, 14.4f)
                moveTo(12f, 14.4f); horizontalLineTo(16.2f)
            }
        }
    }

    val QrCode: ImageVector by lazy {
        strokedIcon("QrCode", 1.7f) { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 4.5f); horizontalLineTo(9.5f); verticalLineTo(9.5f); horizontalLineTo(4.5f); close()
                moveTo(14.5f, 4.5f); horizontalLineTo(19.5f); verticalLineTo(9.5f); horizontalLineTo(14.5f); close()
                moveTo(4.5f, 14.5f); horizontalLineTo(9.5f); verticalLineTo(19.5f); horizontalLineTo(4.5f); close()
                moveTo(14.5f, 14.5f); horizontalLineTo(17f); verticalLineTo(17f)
                moveTo(19.5f, 14.5f); verticalLineTo(19.5f); horizontalLineTo(14.5f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        strokedIcon("Sliders", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 7.5f); horizontalLineTo(19.5f)
                moveTo(4.5f, 12f); horizontalLineTo(19.5f)
                moveTo(4.5f, 16.5f); horizontalLineTo(19.5f)
            }
            path(fill = s) {
                moveTo(10.5f, 7.5f); arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f); arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
                moveTo(16.8f, 12f); arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f); arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
                moveTo(11.5f, 16.5f); arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f); arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
            }
        }
    }

    val EditPencil: ImageVector by lazy {
        strokedIcon("EditPencil", 1.75f) { s, w ->
            strokePath(s, w) {
                moveTo(15.6f, 5.2f)
                lineTo(18.8f, 8.4f)
                lineTo(8.7f, 18.5f)
                lineTo(4.6f, 19.4f)
                lineTo(5.5f, 15.3f)
                close()
                moveTo(13.6f, 7.2f)
                lineTo(16.8f, 10.4f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokedIcon("ChevronDown", 2.0f) { s, w ->
            strokePath(s, w) {
                moveTo(6.2f, 9.4f)
                lineTo(12f, 15.2f)
                lineTo(17.8f, 9.4f)
            }
        }
    }
}
