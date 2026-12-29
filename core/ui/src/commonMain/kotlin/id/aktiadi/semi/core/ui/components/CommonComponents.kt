package id.aktiadi.semi.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.model.FoodSafetyGuidelines
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.GglBadge
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.NutritionEvaluator
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.ServingNutritionEstimate
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.ui.platform.decodeImageBitmap
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens
import kotlinx.datetime.LocalDate

@Composable
fun MoneyText(
    money: Money,
    modifier: Modifier = Modifier,
) {
    Text(
        text = money.format(),
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier,
    )
}

@Composable
fun ExpiryBadge(
    label: String,
    status: FreshnessStatus,
    modifier: Modifier = Modifier,
) {
    val semantics = SemiThemeTokens.semantics
    val color = when (status) {
        FreshnessStatus.SAFE -> semantics.freshGreen
        FreshnessStatus.EAT_TODAY -> semantics.warnAmber
        FreshnessStatus.PAST_SAFE_WINDOW -> semantics.dangerRed
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(actionLabel)
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            OutlinedButton(onClick = onSecondaryAction) {
                Text(secondaryActionLabel)
            }
        }
    }
}

@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    val danger = SemiThemeTokens.semantics.dangerRed
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(danger.copy(alpha = 0.12f))
            .padding(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = danger,
        )
    }
}

@Composable
fun PhotoAttachmentRow(
    label: String,
    hasPhoto: Boolean,
    isBusy: Boolean,
    canEdit: Boolean,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onViewPhoto: (() -> Unit)? = null,
    onRemovePhoto: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                text = if (hasPhoto) "Attached" else "None",
                style = MaterialTheme.typography.labelSmall,
                color = if (hasPhoto) SemiThemeTokens.semantics.freshGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canEdit) {
                OutlinedButton(onClick = onTakePhoto, enabled = !isBusy) {
                    Text("Camera")
                }
                OutlinedButton(onClick = onPickGallery, enabled = !isBusy) {
                    Text("Gallery")
                }
            }
            if (hasPhoto && onViewPhoto != null) {
                TextButton(onClick = onViewPhoto, enabled = !isBusy) {
                    Text("View")
                }
            }
            if (canEdit && hasPhoto && onRemovePhoto != null) {
                TextButton(onClick = onRemovePhoto, enabled = !isBusy) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun PhotoViewerDialog(
    title: String,
    householdId: HouseholdId,
    photoId: PhotoId,
    photoStorage: PhotoStorage,
    onDismiss: () -> Unit,
) {
    var retryKey by remember(householdId, photoId) { mutableIntStateOf(0) }
    var isLoading by remember(householdId, photoId, retryKey) { mutableStateOf(true) }
    var bitmap by remember(householdId, photoId, retryKey) { mutableStateOf<ImageBitmap?>(null) }
    var errorMessage by remember(householdId, photoId, retryKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(householdId, photoId, retryKey) {
        isLoading = true
        errorMessage = null
        when (val result = photoStorage.getPhoto(householdId, photoId)) {
            is AppResult.Success -> {
                val decoded = withContext(Dispatchers.Default) {
                    decodeImageBitmap(result.data)
                }
                if (decoded != null) {
                    bitmap = decoded
                } else {
                    errorMessage = "Could not decode photo."
                }
            }
            is AppResult.Failure -> {
                errorMessage = result.error.message
            }
        }
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 420.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isLoading -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    errorMessage != null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ErrorBanner(errorMessage!!)
                        TextButton(onClick = { retryKey++ }) {
                            Text("Retry")
                        }
                    }
                    bitmap != null -> {
                        var scale by remember(bitmap) { mutableFloatStateOf(1f) }
                        var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
                        var containerSize by remember(bitmap) { mutableStateOf(IntSize.Zero) }
                        val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                            val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale > 1f) {
                                val maxX = (containerSize.width * (nextScale - 1f)) / 2f
                                val maxY = (containerSize.height * (nextScale - 1f)) / 2f
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY),
                                )
                            } else {
                                Offset.Zero
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 160.dp, max = 380.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .onSizeChanged { containerSize = it }
                                    .pointerInput(bitmap) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (scale > 1f) {
                                                    scale = 1f
                                                    offset = Offset.Zero
                                                } else {
                                                    scale = 2.5f
                                                }
                                            },
                                        )
                                    }
                                    .transformable(state = transformState, canPan = { scale > 1f }),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = bitmap!!,
                                    contentDescription = title,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer(
                                            scaleX = scale,
                                            scaleY = scale,
                                            translationX = offset.x,
                                            translationY = offset.y,
                                        ),
                                )
                            }
                            Text(
                                text = "Pinch or double-tap to zoom",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
fun GglNutritionBadge(
    badge: GglBadge,
    modifier: Modifier = Modifier,
) {
    val semantics = SemiThemeTokens.semantics
    val (label, color) = when (badge) {
        GglBadge.GREEN -> "GGL Safe" to semantics.freshGreen
        GglBadge.YELLOW -> "GGL Moderate" to semantics.warnAmber
        GglBadge.RED -> "GGL High" to semantics.dangerRed
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
fun NutritionSummaryCard(
    estimate: ServingNutritionEstimate,
    modifier: Modifier = Modifier,
    title: String = "Nutrition per Serving",
) {
    val m = estimate.metrics
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                estimate.badge?.let { GglNutritionBadge(it) }
            }
            val primaryParts = listOfNotNull(
                m.kcal?.let { "${QuantityFormatter.formatCompactNumber(it)} kcal" },
                m.sugarGrams?.let { "Sugar ${QuantityFormatter.formatCompactNumber(it)} g" },
                m.sodiumMg?.let { "Sodium ${QuantityFormatter.formatCompactNumber(it)} mg" },
            )
            if (primaryParts.isNotEmpty()) {
                Text(
                    text = primaryParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val macroParts = listOfNotNull(
                m.fatGrams?.let { "Fat ${QuantityFormatter.formatCompactNumber(it)} g" },
                m.proteinGrams?.let { "Protein ${QuantityFormatter.formatCompactNumber(it)} g" },
                m.carbsGrams?.let { "Carbs ${QuantityFormatter.formatCompactNumber(it)} g" },
            )
            if (macroParts.isNotEmpty()) {
                Text(
                    text = macroParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = if (estimate.isPartial) {
                    "Estimated from ${estimate.coveredIngredients} of ${estimate.totalIngredients} ingredients. General guidance (Kemenkes RI G4-G1-L5 & WHO limits), not medical advice."
                } else {
                    "General guidance based on Kemenkes RI G4-G1-L5 & WHO daily limits (sugar 50g, sodium 2,000mg, fat 67g), not medical advice."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeftoverMealCard(
    meal: PreparedMeal,
    currencyCode: String,
    today: LocalDate,
    canEdit: Boolean,
    isBusy: Boolean,
    onEatOne: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val freshness = FoodSafetyGuidelines.freshnessStatus(today, meal.recommendedEatBy)
    val freshnessLabel = when (freshness) {
        FreshnessStatus.SAFE -> "Safe • by ${meal.recommendedEatBy}"
        FreshnessStatus.EAT_TODAY -> "Eat Today • ${meal.recommendedEatBy}"
        FreshnessStatus.PAST_SAFE_WINDOW -> "Past Safe Window • ${meal.recommendedEatBy}"
    }
    val zoneLabel = if (meal.zone == StorageZone.FREEZER) "Freezer" else "Fridge"
    val gglBadge = meal.nutritionPerServing?.let { NutritionEvaluator.evaluateBadge(it) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(meal.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = buildString {
                            append("${meal.servingsRemaining}/${meal.servingsInitial} servings left • $zoneLabel")
                            if (meal.costPerServingMinor > 0L) {
                                append(" • ${Money(meal.costPerServingMinor, currencyCode).format()}/srv")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                gglBadge?.let { GglNutritionBadge(it) }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ExpiryBadge(label = freshnessLabel, status = freshness)
                if (canEdit) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = onEatOne, enabled = !isBusy) {
                            Text("-1 Eaten")
                        }
                        TextButton(onClick = onDiscard, enabled = !isBusy) {
                            Text("Discard", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
