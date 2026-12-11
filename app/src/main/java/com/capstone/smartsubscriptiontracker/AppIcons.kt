package com.capstone.smartsubscriptiontracker

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// One consistent outline style for every icon: 24x24 grid, round caps and joins.
private fun outlineIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).path(
        fill = null,
        stroke = SolidColor(Color.Black), // real colour is applied by Icon(tint = ...)
        strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block
    ).build()

object AppIcons {

    val Home: ImageVector by lazy {
        outlineIcon("Home") {
            moveTo(3.5f, 10.5f); lineTo(12f, 3.5f); lineTo(20.5f, 10.5f)
            lineTo(20.5f, 20.5f); lineTo(3.5f, 20.5f); close()
            moveTo(9.5f, 20.5f); lineTo(9.5f, 14f); lineTo(14.5f, 14f); lineTo(14.5f, 20.5f)
        }
    }

    val Add: ImageVector by lazy {
        outlineIcon("Add") {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    val Analytics: ImageVector by lazy {
        outlineIcon("Analytics") {
            moveTo(4f, 12f); lineTo(8f, 12f); lineTo(8f, 20f); lineTo(4f, 20f); close()
            moveTo(10f, 5f); lineTo(14f, 5f); lineTo(14f, 20f); lineTo(10f, 20f); close()
            moveTo(16f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(16f, 20f); close()
        }
    }

    val Search: ImageVector by lazy {
        outlineIcon("Search") {
            moveTo(17f, 10.5f)
            arcTo(6.5f, 6.5f, 0f, true, true, 4f, 10.5f)
            arcTo(6.5f, 6.5f, 0f, true, true, 17f, 10.5f)
            close()
            moveTo(15.5f, 15.5f); lineTo(20.5f, 20.5f)
        }
    }

    val Close: ImageVector by lazy {
        outlineIcon("Close") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }

    val Edit: ImageVector by lazy {
        outlineIcon("Edit") {
            moveTo(4f, 20f); lineTo(8f, 19.2f); lineTo(19.5f, 7.7f)
            lineTo(16.3f, 4.5f); lineTo(4.8f, 16f); close()
            moveTo(14f, 6.8f); lineTo(17.2f, 10f)
        }
    }

    // Two sliders
    val Settings: ImageVector by lazy {
        outlineIcon("Settings") {
            moveTo(4f, 7f); lineTo(8.5f, 7f)
            moveTo(15.5f, 7f); lineTo(20f, 7f)
            moveTo(15.5f, 7f)
            arcTo(3.5f, 3.5f, 0f, true, true, 8.5f, 7f)
            arcTo(3.5f, 3.5f, 0f, true, true, 15.5f, 7f)
            close()
            moveTo(4f, 17f); lineTo(13f, 17f)
            moveTo(20f, 17f)
            moveTo(20f, 17f)
            arcTo(3.5f, 3.5f, 0f, true, true, 13f, 17f)
            arcTo(3.5f, 3.5f, 0f, true, true, 20f, 17f)
            close()
        }
    }

    val SignOut: ImageVector by lazy {
        outlineIcon("SignOut") {
            moveTo(9f, 4f); lineTo(5f, 4f); lineTo(5f, 20f); lineTo(9f, 20f)
            moveTo(15f, 8f); lineTo(19f, 12f); lineTo(15f, 16f)
            moveTo(19f, 12f); lineTo(9f, 12f)
        }
    }

    // Receipt, used for the empty state
    val Receipt: ImageVector by lazy {
        outlineIcon("Receipt") {
            moveTo(6f, 3.5f); lineTo(18f, 3.5f); lineTo(18f, 20.5f)
            lineTo(15f, 18.5f); lineTo(12f, 20.5f); lineTo(9f, 18.5f)
            lineTo(6f, 20.5f); close()
            moveTo(9.5f, 8.5f); lineTo(14.5f, 8.5f)
            moveTo(9.5f, 12.5f); lineTo(14.5f, 12.5f)
        }
    }

    val Check: ImageVector by lazy {
        outlineIcon("Check") {
            moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f)
        }
    }

    val Delete: ImageVector by lazy {
        outlineIcon("Delete") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(9f, 7f); lineTo(9f, 4.5f); lineTo(15f, 4.5f); lineTo(15f, 7f)
            moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
            moveTo(10f, 11f); lineTo(10f, 16f)
            moveTo(14f, 11f); lineTo(14f, 16f)
        }
    }
    // Box with a lid, used for archived subscriptions
    val Archive: ImageVector by lazy {
        outlineIcon("Archive") {
            moveTo(4f, 8f); lineTo(20f, 8f)
            moveTo(5f, 8f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 8f)
            moveTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 8f); lineTo(9f, 8f); close()
            moveTo(10f, 13f); lineTo(14f, 13f)
        }
    }

    // Arrow out of a tray, used for restore
    val Restore: ImageVector by lazy {
        outlineIcon("Restore") {
            moveTo(4f, 14f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 14f)
            moveTo(12f, 16f); lineTo(12f, 5f)
            moveTo(7f, 10f); lineTo(12f, 5f); lineTo(17f, 10f)
        }
    }

    val Calendar: ImageVector by lazy {
        outlineIcon("Calendar") {
            moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(4f, 10.5f); lineTo(20f, 10.5f)
            moveTo(8f, 3.5f); lineTo(8f, 7.5f)
            moveTo(16f, 3.5f); lineTo(16f, 7.5f)
        }
    }

    val Back: ImageVector by lazy {
        outlineIcon("Back") {
            moveTo(19f, 12f); lineTo(5f, 12f)
            moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
        }
    }

    val Camera: ImageVector by lazy {
        outlineIcon("Camera") {
            moveTo(4f, 8f); lineTo(8f, 8f); lineTo(9.5f, 5.5f); lineTo(14.5f, 5.5f)
            lineTo(16f, 8f); lineTo(20f, 8f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(15.2f, 13.2f)
            arcTo(3.2f, 3.2f, 0f, true, true, 8.8f, 13.2f)
            arcTo(3.2f, 3.2f, 0f, true, true, 15.2f, 13.2f)
            close()
        }
    }

    val Sun: ImageVector by lazy {
        outlineIcon("Sun") {
            moveTo(16f, 12f)
            arcTo(4f, 4f, 0f, true, true, 8f, 12f)
            arcTo(4f, 4f, 0f, true, true, 16f, 12f)
            close()
            moveTo(12f, 2.5f); lineTo(12f, 5f)
            moveTo(12f, 19f); lineTo(12f, 21.5f)
            moveTo(2.5f, 12f); lineTo(5f, 12f)
            moveTo(19f, 12f); lineTo(21.5f, 12f)
            moveTo(5.3f, 5.3f); lineTo(7.1f, 7.1f)
            moveTo(16.9f, 16.9f); lineTo(18.7f, 18.7f)
            moveTo(5.3f, 18.7f); lineTo(7.1f, 16.9f)
            moveTo(16.9f, 7.1f); lineTo(18.7f, 5.3f)
        }
    }

    val Moon: ImageVector by lazy {
        outlineIcon("Moon") {
            moveTo(20f, 14.2f)
            arcTo(8.5f, 8.5f, 0f, true, true, 9.8f, 4f)
            arcTo(7.5f, 7.5f, 0f, false, false, 20f, 14.2f)
            close()
        }
    }

    val Bell: ImageVector by lazy {
        outlineIcon("Bell") {
            moveTo(6f, 17f); lineTo(6f, 11f)
            arcTo(6f, 6f, 0f, false, true, 18f, 11f)
            lineTo(18f, 17f); lineTo(19.5f, 18.5f); lineTo(4.5f, 18.5f); close()
            moveTo(10f, 21f)
            arcTo(2f, 2f, 0f, false, false, 14f, 21f)
        }
    }

    val Download: ImageVector by lazy {
        outlineIcon("Download") {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
            moveTo(5f, 19.5f); lineTo(19f, 19.5f)
        }
    }

    val Document: ImageVector by lazy {
        outlineIcon("Document") {
            moveTo(7f, 3.5f); lineTo(14f, 3.5f); lineTo(18.5f, 8f)
            lineTo(18.5f, 20.5f); lineTo(7f, 20.5f); close()
            moveTo(14f, 3.5f); lineTo(14f, 8f); lineTo(18.5f, 8f)
            moveTo(9.5f, 12.5f); lineTo(16f, 12.5f)
            moveTo(9.5f, 16f); lineTo(16f, 16f)
        }
    }

    val Info: ImageVector by lazy {
        outlineIcon("Info") {
            moveTo(21f, 12f)
            arcTo(9f, 9f, 0f, true, true, 3f, 12f)
            arcTo(9f, 9f, 0f, true, true, 21f, 12f)
            close()
            moveTo(12f, 11f); lineTo(12f, 16.5f)
            moveTo(12f, 7.8f); lineTo(12f, 7.9f)
        }
    }

    val Chevron: ImageVector by lazy {
        outlineIcon("Chevron") {
            moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f)
        }
    }

    val Mic: ImageVector by lazy {
        outlineIcon("Mic") {
            moveTo(9.25f, 6.25f)
            arcTo(2.75f, 2.75f, 0f, false, true, 14.75f, 6.25f)   // top cap of the mic body
            lineTo(14.75f, 11f)
            arcTo(2.75f, 2.75f, 0f, false, true, 9.25f, 11f)      // bottom cap
            close()
            moveTo(6f, 11.5f)
            arcTo(6f, 6f, 0f, false, false, 18f, 11.5f)           // holder, bows downward
            moveTo(12f, 17.5f); lineTo(12f, 20.5f)                // stem
            moveTo(9f, 20.5f); lineTo(15f, 20.5f)                 // base
        }
    }
}