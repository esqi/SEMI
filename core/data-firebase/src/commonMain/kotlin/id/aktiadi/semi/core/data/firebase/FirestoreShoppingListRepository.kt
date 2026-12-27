package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.ShoppingValidation
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.ShoppingGroupBy
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.UnitType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class FirestoreShoppingListRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : ShoppingListRepository {

    override fun observeConfig(householdId: HouseholdId): Flow<ShoppingListConfig> =
        configRef(householdId)
            .snapshots
            .map { snapshot -> snapshot.toShoppingListConfig() }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(ShoppingListConfig())
            }

    override fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>> =
        itemsRef(householdId)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toShoppingListItemOrNull() }
                    .sortedWith(
                        compareBy<ShoppingListItem> { it.checked }
                            .thenBy { if (it.priority == ShoppingPriority.MUST_HAVE) 0 else 1 }
                            .thenBy { it.label.lowercase() },
                    )
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override suspend fun getConfigOnce(householdId: HouseholdId): AppResult<ShoppingListConfig> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runFirebaseCall {
            configRef(householdId).get().toShoppingListConfig()
        }
    }

    override suspend fun getItemsOnce(householdId: HouseholdId): AppResult<List<ShoppingListItem>> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runFirebaseCall {
            itemsRef(householdId).get().documents
                .mapNotNull { it.toShoppingListItemOrNull() }
                .sortedWith(
                    compareBy<ShoppingListItem> { it.checked }
                        .thenBy { if (it.priority == ShoppingPriority.MUST_HAVE) 0 else 1 }
                        .thenBy { it.label.lowercase() },
                )
        }
    }

    override suspend fun updateConfig(
        householdId: HouseholdId,
        config: ShoppingListConfig,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        ShoppingValidation.validateBudgetCap(config.budgetCapMinor)?.let { return AppResult.Failure(it) }

        return runFirebaseCall {
            val data = mutableMapOf<String, Any>(
                "priceMode" to config.priceMode.name,
                "groupBy" to config.groupBy.name,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            config.budgetCapMinor?.let { data["budgetCapMinor"] = it }
            configRef(householdId).set(data)
        }
    }

    override suspend fun upsertItem(
        householdId: HouseholdId,
        item: ShoppingListItem,
    ): AppResult<ShoppingListItem> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        ShoppingValidation.validateItem(item)?.let { return AppResult.Failure(it) }

        return runFirebaseCall {
            val isCreate = item.id.value.isBlank()
            val ref = if (isCreate) itemsRef(householdId).document else itemsRef(householdId).document(item.id.value)
            if (isCreate) {
                ref.set(buildCreateData(item))
            } else {
                ref.update(buildUpdateData(item))
            }
            item.copy(
                id = ShoppingItemId(ref.id),
                label = item.label.trim(),
                category = item.category?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }

    override suspend fun upsertItems(
        householdId: HouseholdId,
        items: List<ShoppingListItem>,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (items.isEmpty()) return AppResult.Success(Unit)
        for (item in items) {
            ShoppingValidation.validateItem(item)?.let { return AppResult.Failure(it) }
        }

        return runFirebaseCall {
            val ops = items.map { item ->
                val isCreate = item.id.value.isBlank()
                val ref = if (isCreate) itemsRef(householdId).document else itemsRef(householdId).document(item.id.value)
                Triple(ref, if (isCreate) buildCreateData(item) else null, if (isCreate) null else buildUpdateData(item))
            }
            for (chunk in ops.chunked(450)) {
                val wb = firestore.batch()
                for ((ref, setData, updateData) in chunk) {
                    when {
                        setData != null -> wb.set(ref, setData)
                        updateData != null -> wb.update(ref, updateData)
                    }
                }
                wb.commit()
            }
        }
    }

    override suspend fun toggleChecked(
        householdId: HouseholdId,
        itemId: ShoppingItemId,
        checked: Boolean,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (itemId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("Invalid item ID."))
        }
        return runFirebaseCall {
            itemsRef(householdId).document(itemId.value).update(
                mapOf<String, Any?>(
                    "checked" to checked,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
        }
    }

    override suspend fun uncheckItems(
        householdId: HouseholdId,
        itemIds: List<ShoppingItemId>,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val valid = itemIds.filter { it.value.isNotBlank() }.distinct()
        if (valid.isEmpty()) return AppResult.Success(Unit)

        return runFirebaseCall {
            val payload = mapOf<String, Any?>(
                "checked" to false,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            for (chunk in valid.chunked(450)) {
                val wb = firestore.batch()
                for (id in chunk) {
                    wb.update(itemsRef(householdId).document(id.value), payload)
                }
                wb.commit()
            }
        }
    }

    override suspend fun updatePriority(
        householdId: HouseholdId,
        itemId: ShoppingItemId,
        priority: ShoppingPriority,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (itemId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("Invalid item ID."))
        }
        return runFirebaseCall {
            itemsRef(householdId).document(itemId.value).update(
                mapOf<String, Any?>(
                    "priority" to priority.name,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
        }
    }

    override suspend fun deleteItem(
        householdId: HouseholdId,
        itemId: ShoppingItemId,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (itemId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("Invalid item ID."))
        }
        return runFirebaseCall {
            itemsRef(householdId).document(itemId.value).delete()
        }
    }

    override suspend fun deleteItems(
        householdId: HouseholdId,
        itemIds: List<ShoppingItemId>,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val valid = itemIds.filter { it.value.isNotBlank() }.distinct()
        if (valid.isEmpty()) return AppResult.Success(Unit)

        return runFirebaseCall {
            for (chunk in valid.chunked(450)) {
                val wb = firestore.batch()
                for (id in chunk) {
                    wb.delete(itemsRef(householdId).document(id.value))
                }
                wb.commit()
            }
        }
    }

    private fun configRef(householdId: HouseholdId): DocumentReference =
        firestore.collection("households").document(householdId.value)
            .collection("shoppingListConfig").document("active")

    private fun itemsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("shoppingListItems")

    private fun buildCreateData(item: ShoppingListItem): Map<String, Any> {
        val data = mutableMapOf<String, Any>(
            "label" to item.label.trim(),
            "priority" to item.priority.name,
            "checked" to item.checked,
            "createdAt" to FieldValue.serverTimestamp,
            "updatedAt" to FieldValue.serverTimestamp,
        )
        item.ingredientId?.value?.takeIf { it.isNotBlank() }?.let { data["ingredientId"] = it }
        item.canonicalIngredientId?.value?.takeIf { it.isNotBlank() }?.let { data["canonicalIngredientId"] = it }
        item.category?.trim()?.takeIf { it.isNotEmpty() }?.let { data["category"] = it }
        item.deficitQty?.takeIf { it.isFinite() && it >= 0.0 }?.let { data["deficitQty"] = it }
        item.suggestedPackCount?.takeIf { it >= 1 }?.let { data["suggestedPackCount"] = it }
        item.suggestedPackQty?.takeIf { it.isFinite() && it > 0.0 }?.let { data["suggestedPackQty"] = it }
        item.unit?.let { data["unit"] = it.name }
        item.estCostMinor?.takeIf { it >= 0L }?.let { data["estCostMinor"] = it }
        item.suggestedStoreId?.value?.takeIf { it.isNotBlank() }?.let { data["suggestedStoreId"] = it }
        item.suggestedStoreName?.trim()?.takeIf { it.isNotEmpty() }?.let { data["suggestedStoreName"] = it }
        return data
    }

    private fun buildUpdateData(item: ShoppingListItem): Map<String, Any?> = mapOf(
        "label" to item.label.trim(),
        "priority" to item.priority.name,
        "checked" to item.checked,
        "ingredientId" to (item.ingredientId?.value?.takeIf { it.isNotBlank() } ?: FieldValue.delete),
        "canonicalIngredientId" to (item.canonicalIngredientId?.value?.takeIf { it.isNotBlank() } ?: FieldValue.delete),
        "category" to (item.category?.trim()?.takeIf { it.isNotEmpty() } ?: FieldValue.delete),
        "deficitQty" to (item.deficitQty?.takeIf { it.isFinite() && it >= 0.0 } ?: FieldValue.delete),
        "suggestedPackCount" to (item.suggestedPackCount?.takeIf { it >= 1 } ?: FieldValue.delete),
        "suggestedPackQty" to (item.suggestedPackQty?.takeIf { it.isFinite() && it > 0.0 } ?: FieldValue.delete),
        "unit" to (item.unit?.name ?: FieldValue.delete),
        "estCostMinor" to (item.estCostMinor?.takeIf { it >= 0L } ?: FieldValue.delete),
        "suggestedStoreId" to (item.suggestedStoreId?.value?.takeIf { it.isNotBlank() } ?: FieldValue.delete),
        "suggestedStoreName" to (item.suggestedStoreName?.trim()?.takeIf { it.isNotEmpty() } ?: FieldValue.delete),
        "updatedAt" to FieldValue.serverTimestamp,
    )

    private fun DocumentSnapshot.toShoppingListConfig(): ShoppingListConfig {
        if (!exists) return ShoppingListConfig()
        val cap = readLongField("budgetCapMinor")?.takeIf { it >= 0L }
        val mode = getOrNull<String>("priceMode")
            ?.let { raw -> PriceMode.entries.firstOrNull { it.name == raw } }
            ?: PriceMode.LOWEST
        val groupBy = getOrNull<String>("groupBy")
            ?.let { raw -> ShoppingGroupBy.entries.firstOrNull { it.name == raw } }
            ?: ShoppingGroupBy.STORE
        return ShoppingListConfig(budgetCapMinor = cap, priceMode = mode, groupBy = groupBy)
    }

    private fun DocumentSnapshot.toShoppingListItemOrNull(): ShoppingListItem? {
        if (!exists) return null
        val label = getOrNull<String>("label")?.takeIf { it.isNotBlank() } ?: return null
        val priority = getOrNull<String>("priority")
            ?.let { raw -> ShoppingPriority.entries.firstOrNull { it.name == raw } }
            ?: ShoppingPriority.MUST_HAVE
        val checked = getOrNull<Boolean>("checked") ?: false
        val ingId = getOrNull<String>("ingredientId")?.takeIf { it.isNotBlank() }?.let(::IngredientId)
        val canonicalId = getOrNull<String>("canonicalIngredientId")?.takeIf { it.isNotBlank() }?.let(::CanonicalIngredientId)
        val category = getOrNull<String>("category")?.takeIf { it.isNotBlank() }
        val deficit = getOrNull<Double>("deficitQty")?.takeIf { it.isFinite() && it >= 0.0 }
        val packCount = readLongField("suggestedPackCount")?.toInt()?.takeIf { it >= 1 }
        val packQty = getOrNull<Double>("suggestedPackQty")?.takeIf { it.isFinite() && it > 0.0 }
        val unit = getOrNull<String>("unit")?.let { raw ->
            UnitType.entries.firstOrNull { it.name == raw || it.label.equals(raw, ignoreCase = true) }
        }
        val estCost = readLongField("estCostMinor")?.takeIf { it >= 0L }
        val storeId = getOrNull<String>("suggestedStoreId")?.takeIf { it.isNotBlank() }?.let(::StoreId)
        val storeName = getOrNull<String>("suggestedStoreName")?.takeIf { it.isNotBlank() }

        return ShoppingListItem(
            id = ShoppingItemId(id),
            ingredientId = ingId,
            canonicalIngredientId = canonicalId,
            label = label,
            deficitQty = deficit,
            suggestedPackCount = packCount,
            suggestedPackQty = packQty,
            unit = unit,
            estCostMinor = estCost,
            suggestedStoreId = storeId,
            suggestedStoreName = storeName,
            priority = priority,
            checked = checked,
            category = category,
        )
    }

    private fun DocumentSnapshot.readLongField(field: String): Long? {
        val asLong = try {
            getOrNull<Long>(field)
        } catch (_: Exception) {
            null
        }
        if (asLong != null) return asLong
        return try {
            getOrNull<Double>(field)?.toLong()
        } catch (_: Exception) {
            null
        }
    }
}
