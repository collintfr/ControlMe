package app.controlme.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The icons in the bottom menu. They match the ones in docs/mockups. */
object NavIcons {
    private val ink = SolidColor(Color.Black)

    private fun icon(name: String, build: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(build).build()

    private fun PathBuilder.rect(x: Float, y: Float, w: Float, h: Float, r: Float) {
        moveTo(x + r, y)
        horizontalLineTo(x + w - r); arcToRelative(r, r, 0f, false, true, r, r)
        verticalLineTo(y + h - r); arcToRelative(r, r, 0f, false, true, -r, r)
        horizontalLineTo(x + r); arcToRelative(r, r, 0f, false, true, -r, -r)
        verticalLineTo(y + r); arcToRelative(r, r, 0f, false, true, r, -r)
        close()
    }

    /** A ring that's part full, like the one on the Today screen. */
    val Today = icon("Today") {
        path(stroke = ink, strokeLineWidth = 2f) {
            moveTo(12f, 3.5f)
            arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, 17f)
            arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, -17f)
            close()
        }
        path(stroke = ink, strokeLineWidth = 4.5f, strokeLineCap = StrokeCap.Round) {
            moveTo(12f, 4.5f)
            arcToRelative(7.5f, 7.5f, 0f, false, true, 7.5f, 7.5f)
        }
    }

    /** A grid of apps. */
    val Apps = icon("Apps") {
        path(fill = ink) {
            for (x in listOf(3.5f, 13.5f)) for (y in listOf(3.5f, 13.5f)) rect(x, y, 7f, 7f, 2f)
        }
    }

    /** A globe. */
    val Websites = icon("Websites") {
        path(stroke = ink, strokeLineWidth = 2f) {
            moveTo(12f, 3.5f); arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, 17f); arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, -17f); close()
            moveTo(12f, 3.5f); arcToRelative(4f, 8.5f, 0f, true, true, 0f, 17f); arcToRelative(4f, 8.5f, 0f, true, true, 0f, -17f); close()
            moveTo(3.5f, 12f); horizontalLineTo(20.5f)
        }
    }

    /** Bars that step down. */
    val Plan = icon("Plan") {
        path(fill = ink) {
            rect(3.5f, 4f, 4.5f, 16f, 1.2f)
            rect(9.75f, 9f, 4.5f, 11f, 1.2f)
            rect(16f, 14f, 4.5f, 6f, 1.2f)
        }
    }

    val Settings: ImageVector get() = Icons.Filled.Settings
}
