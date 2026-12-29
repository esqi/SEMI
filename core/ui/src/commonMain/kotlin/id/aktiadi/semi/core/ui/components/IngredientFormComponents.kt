package id.aktiadi.semi.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientShelfLifeGuidelines
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.displayLabel
import kotlinx.datetime.LocalDate

data class IngredientFormValues(
    val name: String = "",
    val category: IngredientCategory = IngredientCategory.OTHER,
    val form: IngredientForm = IngredientForm.OTHER,
    val canonicalIngredientId: CanonicalIngredientId? = null,
    val canonicalLabel: String? = null,
    val defaultZone: StorageZone = StorageZone.FRIDGE,
    val trackingMode: TrackingMode = TrackingMode.EXACT,
    val baseUnit: UnitType = UnitType.GRAM,
    val lowStockThresholdText: String = "",
    val usualPackQtyText: String = "",
    val usualPackUnit: UnitType = UnitType.GRAM,
    val kcalText: String = "",
    val sugarText: String = "",
    val sodiumText: String = "",
    val fatText: String = "",
    val proteinText: String = "",
    val carbsText: String = "",
    val userPickedCategory: Boolean = false,
    val userPickedForm: Boolean = false,
    val userPickedZone: Boolean = false,
    val userPickedMode: Boolean = false,
    val userPickedUnit: Boolean = false,
    val userPickedPackUnit: Boolean = false,
) {
    fun withName(newName: String): IngredientFormValues {
        val nameChangedFromLinked = canonicalIngredientId != null &&
            CanonicalIngredientCatalog.normalizeText(newName) != CanonicalIngredientCatalog.normalizeText(name)
        var next = copy(
            name = newName,
            canonicalIngredientId = if (newName.isBlank() || nameChangedFromLinked) null else canonicalIngredientId,
            canonicalLabel = if (newName.isBlank() || nameChangedFromLinked) null else canonicalLabel,
        )
        if (!userPickedForm) {
            val detectedForm = CanonicalIngredientCatalog.detectFormFromName(newName)
            next = next.copy(form = detectedForm ?: IngredientForm.OTHER)
        }
        if (!userPickedCategory) {
            val suggested = IngredientShelfLifeGuidelines.suggestCategoryFromName(newName)
            if (suggested != null) {
                next = next.applyCategoryDefaults(category = suggested, markUserPicked = false).copy(name = newName)
            }
        }
        return next
    }

    fun withCategory(newCategory: IngredientCategory): IngredientFormValues =
        applyCategoryDefaults(category = newCategory, markUserPicked = true)

    fun withForm(newForm: IngredientForm): IngredientFormValues {
        val keepCanonical = canonicalIngredientId != null && form == newForm
        return copy(
            form = newForm,
            userPickedForm = true,
            canonicalIngredientId = if (keepCanonical) canonicalIngredientId else null,
            canonicalLabel = if (keepCanonical) canonicalLabel else null,
        )
    }

    fun withCanonical(canonical: CanonicalIngredient): IngredientFormValues {
        val nextName = name.ifBlank { canonical.canonicalName }
        val nextBaseUnit = if (userPickedUnit) baseUnit else canonical.baseUnit
        val nextPackUnit = if (userPickedPackUnit || userPickedUnit) usualPackUnit else canonical.baseUnit
        return copy(
            name = nextName,
            canonicalIngredientId = canonical.id,
            canonicalLabel = "${canonical.canonicalName} (${canonical.form.displayLabel})",
            form = canonical.form,
            userPickedForm = true,
            category = if (userPickedCategory) category else canonical.category,
            defaultZone = if (userPickedZone) defaultZone else canonical.defaultZone,
            baseUnit = nextBaseUnit,
            usualPackUnit = nextPackUnit,
        )
    }

    fun clearCanonical(): IngredientFormValues =
        copy(canonicalIngredientId = null, canonicalLabel = null)

    fun withZone(newZone: StorageZone): IngredientFormValues =
        copy(defaultZone = newZone, userPickedZone = true)

    fun withTrackingMode(newMode: TrackingMode): IngredientFormValues =
        copy(trackingMode = newMode, userPickedMode = true)

    fun withBaseUnit(newUnit: UnitType): IngredientFormValues =
        copy(baseUnit = newUnit, usualPackUnit = newUnit, userPickedUnit = true, userPickedPackUnit = false)

    fun withUsualPackUnit(newPackUnit: UnitType): IngredientFormValues =
        copy(usualPackUnit = newPackUnit, userPickedPackUnit = true)

    private fun applyCategoryDefaults(
        category: IngredientCategory,
        markUserPicked: Boolean,
    ): IngredientFormValues {
        val defaults = IngredientShelfLifeGuidelines.defaultsFor(category)
        val nextBaseUnit = if (userPickedUnit) baseUnit else defaults.baseUnit
        val nextPackUnit = if (userPickedPackUnit || userPickedUnit) usualPackUnit else defaults.baseUnit
        return copy(
            category = category,
            defaultZone = if (userPickedZone) defaultZone else defaults.defaultZone,
            trackingMode = if (userPickedMode) trackingMode else defaults.trackingMode,
            baseUnit = nextBaseUnit,
            usualPackUnit = nextPackUnit,
            userPickedCategory = markUserPicked || userPickedCategory,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IngredientFormPicker(
    selected: IngredientForm,
    onSelect: (IngredientForm) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Form", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IngredientForm.entries.forEach { form ->
                FilterChip(
                    selected = selected == form,
                    onClick = { onSelect(form) },
                    label = { Text(form.displayLabel) },
                    enabled = enabled,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CanonicalMatchSuggestions(
    query: String,
    selectedForm: IngredientForm,
    linkedLabel: String?,
    catalog: List<CanonicalIngredient>,
    enabled: Boolean,
    onLink: (CanonicalIngredient) -> Unit,
    onUnlink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (linkedLabel != null) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Global: $linkedLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onUnlink, enabled = enabled) {
                    Text("Unlink")
                }
            }
        }
        return
    }

    val matches = remember(query, selectedForm, catalog) {
        CanonicalIngredientCatalog.findMatches(
            query = query,
            preferredForm = selectedForm.takeIf { it != IngredientForm.OTHER },
            overlay = catalog,
            catalogAlreadyMerged = true,
            limit = 3,
        )
    }
    if (matches.isEmpty()) return

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Global catalog matches",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            matches.forEach { match ->
                val item = match.canonical
                val label = if (match.formMatches) {
                    "Link: ${item.canonicalName} (${item.form.displayLabel})"
                } else {
                    "Switch form: ${item.canonicalName} (${item.form.displayLabel})"
                }
                AssistChip(
                    onClick = { onLink(item) },
                    enabled = enabled,
                    label = { Text(label) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IngredientCategoryPicker(
    selected: IngredientCategory,
    onSelect: (IngredientCategory) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Category", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IngredientCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selected == cat,
                    onClick = { onSelect(cat) },
                    label = { Text(cat.displayLabel) },
                    enabled = enabled,
                )
            }
        }
    }
}

@Composable
fun SuggestedExpiryChip(
    baseDate: LocalDate,
    category: IngredientCategory,
    zone: StorageZone,
    currentExpiryText: String,
    enabled: Boolean,
    onApply: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = IngredientShelfLifeGuidelines.suggestedShelfLifeDays(category, zone) ?: return
    val suggested = IngredientShelfLifeGuidelines.suggestedExpiryDate(baseDate, category, zone) ?: return
    val iso = suggested.toString()
    if (currentExpiryText.trim() == iso) return
    AssistChip(
        onClick = { onApply(iso) },
        enabled = enabled,
        label = { Text("Suggested: $iso (+${days}d)") },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IngredientFormFields(
    values: IngredientFormValues,
    onValuesChange: (IngredientFormValues) -> Unit,
    enabled: Boolean,
    moreDetailsInitiallyExpanded: Boolean = false,
    onBaseUnitSelected: ((UnitType) -> Unit)? = null,
    canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    modifier: Modifier = Modifier,
) {
    var showMoreDetails by rememberSaveable { mutableStateOf(moreDetailsInitiallyExpanded) }
    var showNutrition by rememberSaveable { mutableStateOf(false) }

    val compatibleUnits = remember(values.baseUnit) {
        UnitType.entries.filter { it.family == values.baseUnit.family }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = values.name,
            onValueChange = { onValuesChange(values.withName(it)) },
            label = { Text("Ingredient name (e.g. Milk, Bawang putih)") },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )

        CanonicalMatchSuggestions(
            query = values.name,
            selectedForm = values.form,
            linkedLabel = values.canonicalLabel,
            catalog = canonicalCatalog,
            enabled = enabled,
            onLink = { canonical ->
                val next = values.withCanonical(canonical)
                onValuesChange(next)
                if (next.baseUnit != values.baseUnit) {
                    onBaseUnitSelected?.invoke(next.baseUnit)
                }
            },
            onUnlink = { onValuesChange(values.clearCanonical()) },
        )

        IngredientCategoryPicker(
            selected = values.category,
            onSelect = { onValuesChange(values.withCategory(it)) },
            enabled = enabled,
        )

        IngredientFormPicker(
            selected = values.form,
            onSelect = { onValuesChange(values.withForm(it)) },
            enabled = enabled,
        )

        Text("Default storage zone", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StorageZone.entries.forEach { z ->
                FilterChip(
                    selected = values.defaultZone == z,
                    onClick = { onValuesChange(values.withZone(z)) },
                    label = { Text(z.name.lowercase().replaceFirstChar(Char::uppercase)) },
                    enabled = enabled,
                )
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            TrackingMode.entries.forEachIndexed { idx, m ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(idx, TrackingMode.entries.size),
                    selected = values.trackingMode == m,
                    enabled = enabled,
                    onClick = { onValuesChange(values.withTrackingMode(m)) },
                ) {
                    Text(if (m == TrackingMode.EXACT) "Exact (Qty)" else "Level (Staple)")
                }
            }
        }

        if (values.trackingMode == TrackingMode.EXACT) {
            Text("Base unit", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(UnitType.GRAM, UnitType.MILLILITER, UnitType.PIECE).forEach { u ->
                    FilterChip(
                        selected = values.baseUnit == u,
                        onClick = {
                            onValuesChange(values.withBaseUnit(u))
                            onBaseUnitSelected?.invoke(u)
                        },
                        label = { Text(u.label) },
                        enabled = enabled,
                    )
                }
            }
        }

        TextButton(
            onClick = { showMoreDetails = !showMoreDetails },
            enabled = enabled,
        ) {
            Text(
                if (showMoreDetails) "Hide more details"
                else "+ More details (optional)",
            )
        }

        if (showMoreDetails) {
            if (values.trackingMode == TrackingMode.EXACT) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = values.lowStockThresholdText,
                        onValueChange = { onValuesChange(values.copy(lowStockThresholdText = it)) },
                        label = { Text("Low alert (${values.baseUnit.label}, opt.)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = values.usualPackQtyText,
                        onValueChange = { onValuesChange(values.copy(usualPackQtyText = it)) },
                        label = { Text("Usual pack (opt.)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (values.usualPackQtyText.isNotBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        compatibleUnits.forEach { u ->
                            FilterChip(
                                selected = values.usualPackUnit == u,
                                onClick = { onValuesChange(values.withUsualPackUnit(u)) },
                                label = { Text(u.label) },
                                enabled = enabled,
                            )
                        }
                    }
                }
            }
            OptionalNutritionFields(
                baseUnit = values.baseUnit,
                expanded = showNutrition,
                onToggleExpanded = { showNutrition = !showNutrition },
                kcalText = values.kcalText,
                onKcalChange = { onValuesChange(values.copy(kcalText = it)) },
                sugarText = values.sugarText,
                onSugarChange = { onValuesChange(values.copy(sugarText = it)) },
                sodiumText = values.sodiumText,
                onSodiumChange = { onValuesChange(values.copy(sodiumText = it)) },
                fatText = values.fatText,
                onFatChange = { onValuesChange(values.copy(fatText = it)) },
                proteinText = values.proteinText,
                onProteinChange = { onValuesChange(values.copy(proteinText = it)) },
                carbsText = values.carbsText,
                onCarbsChange = { onValuesChange(values.copy(carbsText = it)) },
                enabled = enabled,
            )
        }
    }
}

@Composable
fun OptionalNutritionFields(
    baseUnit: UnitType,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    kcalText: String,
    onKcalChange: (String) -> Unit,
    sugarText: String,
    onSugarChange: (String) -> Unit,
    sodiumText: String,
    onSodiumChange: (String) -> Unit,
    fatText: String,
    onFatChange: (String) -> Unit,
    proteinText: String,
    onProteinChange: (String) -> Unit,
    carbsText: String,
    onCarbsChange: (String) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val refAmount = if (baseUnit == UnitType.PIECE) "1" else "100"
        TextButton(onClick = onToggleExpanded, enabled = enabled) {
            Text(
                if (expanded) "Hide nutrition per $refAmount ${baseUnit.label}"
                else "+ Nutrition per $refAmount ${baseUnit.label} (optional)",
            )
        }
        if (expanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = kcalText,
                    onValueChange = onKcalChange,
                    label = { Text("kcal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = sugarText,
                    onValueChange = onSugarChange,
                    label = { Text("Sugar (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sodiumText,
                    onValueChange = onSodiumChange,
                    label = { Text("Sodium (mg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = fatText,
                    onValueChange = onFatChange,
                    label = { Text("Fat (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = proteinText,
                    onValueChange = onProteinChange,
                    label = { Text("Protein (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = carbsText,
                    onValueChange = onCarbsChange,
                    label = { Text("Carbs (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
