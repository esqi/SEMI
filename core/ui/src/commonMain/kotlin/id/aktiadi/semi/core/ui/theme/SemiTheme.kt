package id.aktiadi.semi.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LightColorScheme = lightColorScheme(
    primary = SagePrimaryLight,
    onPrimary = SageOnPrimaryLight,
    primaryContainer = SagePrimaryContainerLight,
    onPrimaryContainer = SageOnPrimaryContainerLight,
    secondary = TerracottaSecondaryLight,
    onSecondary = TerracottaOnSecondaryLight,
    secondaryContainer = TerracottaSecondaryContainerLight,
    onSecondaryContainer = TerracottaOnSecondaryContainerLight,
    background = KitchenBgLight,
    onBackground = KitchenOnSurfaceLight,
    surface = KitchenSurfaceLight,
    onSurface = KitchenOnSurfaceLight,
    surfaceVariant = KitchenSurfaceVariantLight,
    onSurfaceVariant = KitchenOnSurfaceVariantLight,
    outline = KitchenOutlineLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = SagePrimaryDark,
    onPrimary = SageOnPrimaryDark,
    primaryContainer = SagePrimaryContainerDark,
    onPrimaryContainer = SageOnPrimaryContainerDark,
    secondary = TerracottaSecondaryDark,
    onSecondary = TerracottaOnSecondaryDark,
    secondaryContainer = TerracottaSecondaryContainerDark,
    onSecondaryContainer = TerracottaOnSecondaryContainerDark,
    background = KitchenBgDark,
    onBackground = KitchenOnSurfaceDark,
    surface = KitchenSurfaceDark,
    onSurface = KitchenOnSurfaceDark,
    surfaceVariant = KitchenSurfaceVariantDark,
    onSurfaceVariant = KitchenOnSurfaceVariantDark,
    outline = KitchenOutlineDark,
)

private val SemiTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun SemiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantics = if (darkTheme) {
        SemiSemanticColors(
            freshGreen = Color(0xFF81C784),
            warnAmber = Color(0xFFFFB74D),
            dangerRed = Color(0xFFEF9A9A),
            gglGreen = Color(0xFF81C784),
            gglYellow = Color(0xFFFFD54F),
            gglRed = Color(0xFFEF9A9A),
        )
    } else {
        SemiSemanticColors()
    }
    CompositionLocalProvider(LocalSemiSemanticColors provides semantics) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SemiTypography,
            content = content,
        )
    }
}

object SemiThemeTokens {
    val semantics: SemiSemanticColors
        @Composable get() = LocalSemiSemanticColors.current
}
