package id.aktiadi.semi.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Fresh Kitchen Palette — Warm Sage / Forest Green + Terracotta / Warm Amber
val SagePrimaryLight = Color(0xFF2E6F4E)
val SageOnPrimaryLight = Color(0xFFFFFFFF)
val SagePrimaryContainerLight = Color(0xFFCDE9D7)
val SageOnPrimaryContainerLight = Color(0xFF0A2E1C)

val TerracottaSecondaryLight = Color(0xFFC86D3B)
val TerracottaOnSecondaryLight = Color(0xFFFFFFFF)
val TerracottaSecondaryContainerLight = Color(0xFFFFDBC9)
val TerracottaOnSecondaryContainerLight = Color(0xFF3E1803)

val KitchenBgLight = Color(0xFFF8F7F2)
val KitchenSurfaceLight = Color(0xFFFFFFFF)
val KitchenSurfaceVariantLight = Color(0xFFECEAE1)
val KitchenOnSurfaceLight = Color(0xFF1A1E1B)
val KitchenOnSurfaceVariantLight = Color(0xFF4D554F)
val KitchenOutlineLight = Color(0xFFC4C8C2)

val SagePrimaryDark = Color(0xFF7CC49B)
val SageOnPrimaryDark = Color(0xFF053821)
val SagePrimaryContainerDark = Color(0xFF1B5336)
val SageOnPrimaryContainerDark = Color(0xFFCDE9D7)

val TerracottaSecondaryDark = Color(0xFFEE9E72)
val TerracottaOnSecondaryDark = Color(0xFF4F2007)
val TerracottaSecondaryContainerDark = Color(0xFF703414)
val TerracottaOnSecondaryContainerDark = Color(0xFFFFDBC9)

val KitchenBgDark = Color(0xFF121614)
val KitchenSurfaceDark = Color(0xFF1B211E)
val KitchenSurfaceVariantDark = Color(0xFF252C28)
val KitchenOnSurfaceDark = Color(0xFFE5EAE6)
val KitchenOnSurfaceVariantDark = Color(0xFFB3BCB5)
val KitchenOutlineDark = Color(0xFF3E4640)

@Immutable
data class SemiSemanticColors(
    val freshGreen: Color = Color(0xFF2E7D32),
    val warnAmber: Color = Color(0xFFEF6C00),
    val dangerRed: Color = Color(0xFFC62828),
    val gglGreen: Color = Color(0xFF2E7D32),
    val gglYellow: Color = Color(0xFFF9A825),
    val gglRed: Color = Color(0xFFC62828),
)

val LocalSemiSemanticColors = staticCompositionLocalOf { SemiSemanticColors() }
