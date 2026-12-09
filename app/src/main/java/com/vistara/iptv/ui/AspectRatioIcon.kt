package com.vistara.iptv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Material "aspect ratio" glyph, drawn locally so we do not pull in material-icons-extended. */
val AspectRatioIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AspectRatio",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(19f, 12f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(3f)
            horizontalLineToRelative(-3f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(5f)
            verticalLineToRelative(-5f)
            close()
            moveTo(7f, 9f)
            horizontalLineToRelative(3f)
            verticalLineTo(7f)
            horizontalLineTo(5f)
            verticalLineToRelative(5f)
            horizontalLineToRelative(2f)
            verticalLineTo(9f)
            close()
            moveTo(21f, 3f)
            horizontalLineTo(3f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            verticalLineToRelative(14f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(18f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(5f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            close()
            moveTo(21f, 19.01f)
            horizontalLineTo(3f)
            verticalLineTo(4.99f)
            horizontalLineToRelative(18f)
            verticalLineToRelative(14.02f)
            close()
        }
    }.build()
}
