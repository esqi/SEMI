package id.aktiadi.semi.core.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object SemiIcons {
    val Fridge: ImageVector by lazy {
        ImageVector.Builder(
            name = "SemiFridge",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 2f)
                lineTo(17f, 2f)
                arcTo(2f, 2f, 0f, false, true, 19f, 4f)
                lineTo(19f, 20f)
                arcTo(2f, 2f, 0f, false, true, 17f, 22f)
                lineTo(7f, 22f)
                arcTo(2f, 2f, 0f, false, true, 5f, 20f)
                lineTo(5f, 4f)
                arcTo(2f, 2f, 0f, false, true, 7f, 2f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(5f, 10f)
                lineTo(19f, 10f)
                moveTo(8.5f, 6f)
                lineTo(8.5f, 7.8f)
                moveTo(8.5f, 13.5f)
                lineTo(8.5f, 16.5f)
            }
        }.build()
    }

    val Recipes: ImageVector by lazy {
        ImageVector.Builder(
            name = "SemiRecipes",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 5.5f)
                curveTo(3f, 4.7f, 3.7f, 4f, 4.5f, 4f)
                lineTo(8.5f, 4f)
                curveTo(10.4f, 4f, 12f, 5.3f, 12f, 7f)
                lineTo(12f, 20f)
                curveTo(11f, 18.9f, 9.7f, 18.3f, 8.2f, 18.3f)
                lineTo(4.5f, 18.3f)
                curveTo(3.7f, 18.3f, 3f, 17.6f, 3f, 16.8f)
                close()
                moveTo(21f, 5.5f)
                curveTo(21f, 4.7f, 20.3f, 4f, 19.5f, 4f)
                lineTo(15.5f, 4f)
                curveTo(13.6f, 4f, 12f, 5.3f, 12f, 7f)
                lineTo(12f, 20f)
                curveTo(13f, 18.9f, 14.3f, 18.3f, 15.8f, 18.3f)
                lineTo(19.5f, 18.3f)
                curveTo(20.3f, 18.3f, 21f, 17.6f, 21f, 16.8f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(6f, 9f)
                lineTo(9.2f, 9f)
                moveTo(6f, 12.5f)
                lineTo(9.2f, 12.5f)
                moveTo(14.8f, 9f)
                lineTo(18f, 9f)
                moveTo(14.8f, 12.5f)
                lineTo(18f, 12.5f)
            }
        }.build()
    }

    val Visibility: ImageVector by lazy {
        ImageVector.Builder(
            name = "SemiVisibility",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2f, 12f)
                curveTo(4.2f, 7.8f, 7.9f, 5.5f, 12f, 5.5f)
                curveTo(16.1f, 5.5f, 19.8f, 7.8f, 22f, 12f)
                curveTo(19.8f, 16.2f, 16.1f, 18.5f, 12f, 18.5f)
                curveTo(7.9f, 18.5f, 4.2f, 16.2f, 2f, 12f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
            ) {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12f)
                close()
            }
        }.build()
    }

    val VisibilityOff: ImageVector by lazy {
        ImageVector.Builder(
            name = "SemiVisibilityOff",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2f, 12f)
                curveTo(4.2f, 7.8f, 7.9f, 5.5f, 12f, 5.5f)
                curveTo(16.1f, 5.5f, 19.8f, 7.8f, 22f, 12f)
                curveTo(19.8f, 16.2f, 16.1f, 18.5f, 12f, 18.5f)
                curveTo(7.9f, 18.5f, 4.2f, 16.2f, 2f, 12f)
                close()
                moveTo(4f, 4f)
                lineTo(20f, 20f)
            }
        }.build()
    }

    val Merge: ImageVector by lazy {
        ImageVector.Builder(
            name = "SemiMerge",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 20f)
                lineTo(7f, 14f)
                curveTo(7f, 11.5f, 9f, 10f, 12f, 10f)
                moveTo(17f, 20f)
                lineTo(17f, 14f)
                curveTo(17f, 11.5f, 15f, 10f, 12f, 10f)
                moveTo(12f, 10f)
                lineTo(12f, 4f)
                moveTo(8.5f, 7.5f)
                lineTo(12f, 4f)
                lineTo(15.5f, 7.5f)
            }
        }.build()
    }
}
