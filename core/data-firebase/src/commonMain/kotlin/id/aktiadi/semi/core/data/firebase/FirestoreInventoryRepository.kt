package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.BatchInput
import id.aktiadi.semi.core.domain.ComputeFefoDeductionUseCase
import id.aktiadi.semi.core.domain.ComputePriceSummaryUseCase
import id.aktiadi.semi.core.domain.ComputeRecipeNutritionUseCase
import id.aktiadi.semi.core.domain.CookRecipeInput
import id.aktiadi.semi.core.domain.CookRecipeResult
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.domain.RecipeValidation
import id.aktiadi.semi.core.domain.StapleLevelChangeResult
import id.aktiadi.semi.core.domain.UpdateIngredientInput
import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.IngredientMergeHelper
import id.aktiadi.semi.core.model.MergeIngredientPreview
import id.aktiadi.semi.core.model.MergeIngredientResult
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.PriceHistoryId
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.PurchaseLineItem
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.truncateUtf8
import id.aktiadi.semi.core.model.UnitType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

private class InventoryValidationException(val error: AppError.Validation) : Exception(error.message)

private suspend fun <T> runInventoryCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: InventoryValidationException) {
    AppResult.Failure(e.error)
} catch (e: Exception) {
    AppResult.Failure(e.toAppError())
}

class FirestoreInventoryRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val photoStorage: PhotoStorage,
    private val computeFefo: ComputeFefoDeductionUseCase = ComputeFefoDeductionUseCase(),
    private val computePriceSummary: ComputePriceSummaryUseCase = ComputePriceSummaryUseCase(),
) : InventoryRepository {

    override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> =
        ingredientsRef(householdId)
            .snapshots
            .map { snapshot ->
                snapshot.documents.mapNotNull { it.toActiveIngredientOrNull() }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observeBatches(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<StockBatch>> =
        batchesRef(householdId)
            .where { "ingredientId" equalTo ingredientId.value }
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActiveBatchOrNull() }
                    .sortedWith(compareBy(nullsLast()) { it.expiryDate })
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override suspend fun createIngredient(
        householdId: HouseholdId,
        input: CreateIngredientInput,
    ): AppResult<Ingredient> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val baseUnit = input.baseUnit.baseUnit
        val initialBatchInput = input.initialBatch
        val lowStockThreshold = input.lowStockThreshold
        val usualPackQty = input.usualPackQty
        val usualPackUnit = input.usualPackUnit
        InventoryValidation.validateLowStockThreshold(lowStockThreshold)?.let { return AppResult.Failure(it) }
        InventoryValidation.validateUsualPack(usualPackQty, usualPackUnit, baseUnit)?.let { return AppResult.Failure(it) }
        InventoryValidation.validateNutrition(input.nutritionPer100Unit)?.let { return AppResult.Failure(it) }
        val initialAllowed = input.trackingMode == TrackingMode.EXACT ||
            (input.stapleLevel ?: StapleLevel.FULL) != StapleLevel.OUT
        if (initialAllowed && initialBatchInput != null) {
            InventoryValidation.validateBatchQty(initialBatchInput.qty, allowZero = false)?.let { return AppResult.Failure(it) }
            InventoryValidation.validateUnitCompatible(initialBatchInput.unit, baseUnit)?.let { return AppResult.Failure(it) }
            InventoryValidation.validateUnitCostMinor(initialBatchInput.unitCostMinor)?.let { return AppResult.Failure(it) }
            if (input.initialBatchCount !in 1..PurchaseValidation.MAX_PACK_COUNT) {
                return AppResult.Failure(
                    AppError.Validation(
                        "Container count must be between 1 and ${PurchaseValidation.MAX_PACK_COUNT}.",
                        field = "initialBatchCount",
                    ),
                )
            }
        }

        val cleanName = input.name.trim()
        return runInventoryCall {
            val activeIngredients = fetchActiveIngredients(householdId)
            InventoryValidation.validateIngredientName(cleanName, activeIngredients.map { it.name }.toSet())?.let {
                throw InventoryValidationException(it)
            }
            input.canonicalIngredientId?.let { cid ->
                val conflict = activeIngredients.firstOrNull { it.canonicalIngredientId == cid }
                if (conflict != null) {
                    throw InventoryValidationException(
                        AppError.Validation(
                            "Already linked to \"${conflict.name}\" in your fridge.",
                            field = "canonicalIngredientId",
                        ),
                    )
                }
            }

            val ingRef = ingredientsRef(householdId).document
            val ingId = IngredientId(ingRef.id)
            val initial = if (initialAllowed) initialBatchInput else null
            val initialCount = if (initial != null) input.initialBatchCount else 0
            val perBatchBaseQty = initial?.let { UnitConverter.toBase(Quantity(it.qty, it.unit)) } ?: 0.0
            val initialBaseQty = perBatchBaseQty * initialCount
            if (initialBaseQty > MAX_RULE_QTY) {
                throw InventoryValidationException(AppError.Validation("Total initial quantity is too large.", field = "initialBatch"))
            }
            val initialStaple = if (input.trackingMode == TrackingMode.LEVEL) (input.stapleLevel ?: StapleLevel.FULL) else null

            val initialActiveCount = if (initial != null && perBatchBaseQty > 1e-9) initialCount else 0
            val ingData = mutableMapOf<String, Any>(
                "name" to cleanName,
                "category" to input.category.name,
                "form" to input.form.name,
                "trackingMode" to input.trackingMode.name,
                "baseUnit" to baseUnit.name,
                "unitFamily" to baseUnit.family.name,
                "defaultZone" to input.defaultZone.name,
                "cachedTotalQty" to initialBaseQty,
                "activeBatchCount" to initialActiveCount,
                "needsReconciliation" to false,
                "createdAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            input.canonicalIngredientId?.let { ingData["canonicalIngredientId"] = it.value }
            if (initialStaple != null) ingData["stapleLevel"] = initialStaple.name
            if (lowStockThreshold != null) ingData["lowStockThreshold"] = lowStockThreshold
            if (usualPackQty != null && usualPackUnit != null) {
                ingData["usualPackQty"] = usualPackQty
                ingData["usualPackUnit"] = usualPackUnit.name
            }
            if (initial?.expiryDate != null) {
                ingData["nearestExpiry"] = initial.expiryDate.toString()
            }
            input.nutritionPer100Unit?.toFirestoreMap()?.let { ingData["nutritionPer100Unit"] = it }

            val batch = firestore.batch()
            batch.set(ingRef, ingData)

            if (initial != null) {
                var firstBatchId: BatchId? = null
                repeat(initialCount) {
                    val batchRef = batchesRef(householdId).document
                    if (firstBatchId == null) firstBatchId = BatchId(batchRef.id)
                    batch.set(batchRef, buildBatchCreateData(ingId, initial))
                }
                val eventRef = eventsRef(householdId).document
                batch.set(
                    eventRef,
                    buildStockEventData(
                        ingredientId = ingId,
                        batchId = firstBatchId,
                        type = StockEventType.ADJUST,
                        deltaQty = initialBaseQty,
                        unit = baseUnit,
                        unitCostMinor = initial.unitCostMinor,
                        note = if (initialCount > 1) "Initial stock ($initialCount containers)" else "Initial stock",
                        createdBy = uid,
                    ),
                )
            }

            batch.commit()

            Ingredient(
                id = ingId,
                name = cleanName,
                defaultZone = input.defaultZone,
                trackingMode = input.trackingMode,
                baseUnit = baseUnit,
                category = input.category,
                canonicalIngredientId = input.canonicalIngredientId,
                form = input.form,
                cachedTotalQty = initialBaseQty,
                activeBatchCount = initialActiveCount,
                stapleLevel = initialStaple,
                lowStockThreshold = input.lowStockThreshold,
                nearestExpiry = initial?.expiryDate,
                usualPackQty = input.usualPackQty,
                usualPackUnit = input.usualPackUnit,
                nutritionPer100Unit = input.nutritionPer100Unit?.takeIf { it.hasAnyMetric },
                needsReconciliation = false,
            )
        }
    }

    override suspend fun updateIngredient(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        input: UpdateIngredientInput,
    ): AppResult<Unit> {
        if (auth.currentUser == null) {
            return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        }
        val cleanName = input.name.trim()
        InventoryValidation.validateLowStockThreshold(input.lowStockThreshold)?.let { return AppResult.Failure(it) }
        InventoryValidation.validateNutrition(input.nutritionPer100Unit)?.let { return AppResult.Failure(it) }

        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val snap = ingRef.get()
            val existing = snap.toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            InventoryValidation.validateUsualPack(input.usualPackQty, input.usualPackUnit, existing.baseUnit)?.let {
                throw InventoryValidationException(it)
            }
            val activeIngredients = fetchActiveIngredients(householdId)
            InventoryValidation.validateIngredientName(
                name = cleanName,
                existingActiveNames = activeIngredients.map { it.name }.toSet(),
                excludeNormalized = InventoryValidation.normalizeName(existing.name),
            )?.let {
                throw InventoryValidationException(it)
            }
            input.canonicalIngredientId?.let { cid ->
                val conflict = activeIngredients.firstOrNull {
                    it.id != ingredientId && it.canonicalIngredientId == cid
                }
                if (conflict != null) {
                    throw InventoryValidationException(
                        AppError.Validation(
                            "Already linked to \"${conflict.name}\" in your fridge.",
                            field = "canonicalIngredientId",
                        ),
                    )
                }
            }

            val updates = mutableMapOf<String, Any?>(
                "name" to cleanName,
                "category" to input.category.name,
                "form" to input.form.name,
                "canonicalIngredientId" to (input.canonicalIngredientId?.value ?: FieldValue.delete),
                "defaultZone" to input.defaultZone.name,
                "lowStockThreshold" to (input.lowStockThreshold ?: FieldValue.delete),
                "usualPackQty" to (input.usualPackQty ?: FieldValue.delete),
                "usualPackUnit" to (input.usualPackUnit?.name ?: FieldValue.delete),
                "nutritionPer100Unit" to (input.nutritionPer100Unit?.toFirestoreMap() ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            ingRef.update(updates)
        }
    }

    override suspend fun setStapleLevel(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        level: StapleLevel,
    ): AppResult<StapleLevelChangeResult> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            if (ingRef.get().toActiveIngredientOrNull() == null) {
                throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            }
            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val realBatches = activeBatches.filter { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }
            if (level != StapleLevel.OUT) {
                val count = realBatches.size
                val totalBase = computeTotalBaseQty(realBatches)
                ingRef.update(
                    mapOf<String, Any?>(
                        "stapleLevel" to level.name,
                        "activeBatchCount" to count,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
                return@runInventoryCall StapleLevelChangeResult(
                    appliedLevel = level,
                    openedNextBackup = false,
                    remainingBatchCount = count,
                    remainingTotalBaseQty = totalBase,
                )
            }

            if (realBatches.isEmpty()) {
                ingRef.update(
                    mapOf<String, Any?>(
                        "stapleLevel" to StapleLevel.OUT.name,
                        "cachedTotalQty" to 0.0,
                        "activeBatchCount" to 0,
                        "nearestExpiry" to FieldValue.delete,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
                return@runInventoryCall StapleLevelChangeResult(
                    appliedLevel = StapleLevel.OUT,
                    openedNextBackup = false,
                    remainingBatchCount = 0,
                    remainingTotalBaseQty = 0.0,
                )
            }

            val target = realBatches.first()
            val remainingReal = realBatches.drop(1)
            val remainingAll = activeBatches.filterNot { it.id == target.id }
            val openedNext = remainingReal.isNotEmpty()
            val nextLevel = if (openedNext) StapleLevel.FULL else StapleLevel.OUT
            val newTotalBase = computeTotalBaseQty(remainingAll)
            val newNearestExpiry = computeNearestExpiry(remainingAll)
            val nextCount = remainingReal.size
            val removedBase = UnitConverter.toBase(Quantity(target.remainingQty, target.unit))

            val wb = firestore.batch()
            val batchUpdate = mutableMapOf<String, Any?>(
                "deletedAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            // Keep remainingQty intact for exact Undo; delete unreferenced photoBlobs and clear dangling refs.
            val targetBarcode = target.barcodePhotoId
            if (targetBarcode != null && remainingAll.none { it.barcodePhotoId == targetBarcode || it.expiryPhotoId == targetBarcode }) {
                wb.delete(photoBlobsRef(householdId).document(targetBarcode.value))
                batchUpdate["barcodePhotoId"] = FieldValue.delete
            }
            val targetExpiry = target.expiryPhotoId
            if (targetExpiry != null && targetExpiry != targetBarcode &&
                remainingAll.none { it.barcodePhotoId == targetExpiry || it.expiryPhotoId == targetExpiry }
            ) {
                wb.delete(photoBlobsRef(householdId).document(targetExpiry.value))
                batchUpdate["expiryPhotoId"] = FieldValue.delete
            } else if (targetExpiry != null && targetExpiry == targetBarcode && batchUpdate.containsKey("barcodePhotoId")) {
                batchUpdate["expiryPhotoId"] = FieldValue.delete
            }
            wb.update(batchesRef(householdId).document(target.id.value), batchUpdate)

            if (removedBase > 1e-9) {
                wb.set(
                    eventsRef(householdId).document,
                    buildStockEventData(
                        ingredientId = ingredientId,
                        batchId = target.id,
                        type = StockEventType.ADJUST,
                        deltaQty = -removedBase,
                        unit = target.unit.baseUnit,
                        unitCostMinor = target.unitCostMinor,
                        note = if (openedNext) "Finished open container (opened backup)" else "Finished open container",
                        createdBy = uid,
                    ),
                )
            }
            wb.update(
                ingRef,
                mapOf<String, Any?>(
                    "stapleLevel" to nextLevel.name,
                    "cachedTotalQty" to newTotalBase,
                    "activeBatchCount" to nextCount,
                    "nearestExpiry" to (newNearestExpiry?.toString() ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            wb.commit()

            StapleLevelChangeResult(
                appliedLevel = nextLevel,
                openedNextBackup = openedNext,
                remainingBatchCount = nextCount,
                remainingTotalBaseQty = newTotalBase,
                consumedBatchId = target.id,
            )
        }
    }

    override suspend fun restoreStapleContainer(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId,
        previousLevel: StapleLevel,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            val batchRef = batchesRef(householdId).document(batchId.value)
            val batchSnap = batchRef.get()
            val deletedAt = if (batchSnap.exists) batchSnap.getOrNull<Timestamp>("deletedAt") else null
            val batchIngId = if (batchSnap.exists) batchSnap.getOrNull<String>("ingredientId") else null
            val restoredBatch = if (deletedAt != null && batchIngId == ingredientId.value) {
                batchSnap.toBatchIgnoringDeletedOrNull()
            } else {
                null
            }
            if (restoredBatch == null || restoredBatch.remainingQty <= 1e-9) {
                ingRef.update(
                    mapOf<String, Any?>(
                        "stapleLevel" to previousLevel.name,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
                return@runInventoryCall
            }
            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val allBatches = if (activeBatches.any { it.id == batchId }) activeBatches else activeBatches + restoredBatch
            val restoredBase = UnitConverter.toBase(Quantity(restoredBatch.remainingQty, restoredBatch.unit))
            val wb = firestore.batch()
            wb.update(
                batchRef,
                mapOf<String, Any?>(
                    "deletedAt" to FieldValue.delete,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            wb.set(
                eventsRef(householdId).document,
                buildStockEventData(
                    ingredientId = ingredientId,
                    batchId = batchId,
                    type = StockEventType.ADJUST,
                    deltaQty = restoredBase,
                    unit = ing.baseUnit,
                    unitCostMinor = restoredBatch.unitCostMinor,
                    note = "Undo finished container",
                    createdBy = uid,
                ),
            )
            wb.update(
                ingRef,
                mapOf<String, Any?>(
                    "stapleLevel" to previousLevel.name,
                    "cachedTotalQty" to computeTotalBaseQty(allBatches),
                    "activeBatchCount" to countActiveBatches(allBatches),
                    "nearestExpiry" to (computeNearestExpiry(allBatches)?.toString() ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            wb.commit()
        }
    }

    override suspend fun softDeleteIngredient(
        householdId: HouseholdId,
        ingredientId: IngredientId,
    ): AppResult<Unit> {
        if (auth.currentUser == null) {
            return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        }
        return runFirebaseCall {
            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val photoIdsToDelete = activeBatches.flatMap { listOfNotNull(it.barcodePhotoId, it.expiryPhotoId) }.distinct()

            // Chunk writes to stay safely under Firestore's 500-op WriteBatch cap.
            val batchOps = mutableListOf<Pair<dev.gitlive.firebase.firestore.DocumentReference, Map<String, Any?>?>>()
            for (b in activeBatches) {
                batchOps.add(
                    batchesRef(householdId).document(b.id.value) to mapOf<String, Any?>(
                        "deletedAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
            }
            for (photoId in photoIdsToDelete) {
                batchOps.add(photoBlobsRef(householdId).document(photoId.value) to null)
            }
            // Mark the ingredient deleted last so partial chunk failures leave it visible for retry.
            batchOps.add(
                ingredientsRef(householdId).document(ingredientId.value) to mapOf<String, Any?>(
                    "deletedAt" to FieldValue.serverTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            commitChunked(batchOps)
        }
    }

    override suspend fun clearAllStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        note: String?,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        InventoryValidation.validateNote(note)?.let { return AppResult.Failure(it) }

        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val alreadyEmpty = activeBatches.isEmpty() &&
                ing.cachedTotalQty <= 1e-9 &&
                (ing.trackingMode != TrackingMode.LEVEL || ing.stapleLevel == StapleLevel.OUT)
            if (alreadyEmpty) return@runInventoryCall

            val totalBase = computeTotalBaseQty(activeBatches).coerceAtMost(MAX_RULE_QTY)
            val photoIdsToDelete = activeBatches.flatMap { listOfNotNull(it.barcodePhotoId, it.expiryPhotoId) }.distinct()
            val ops = mutableListOf<MergeOp>()

            for (b in activeBatches) {
                ops.add(
                    MergeOp.UpdateDoc(
                        ref = batchesRef(householdId).document(b.id.value),
                        data = mapOf(
                            "deletedAt" to FieldValue.serverTimestamp,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    ),
                )
            }
            for (photoId in photoIdsToDelete) {
                ops.add(MergeOp.DeleteDoc(photoBlobsRef(householdId).document(photoId.value)))
            }
            if (totalBase > 1e-9) {
                ops.add(
                    MergeOp.SetDoc(
                        ref = eventsRef(householdId).document,
                        data = buildStockEventData(
                            ingredientId = ingredientId,
                            batchId = null,
                            type = StockEventType.ADJUST,
                            deltaQty = -totalBase,
                            unit = ing.baseUnit,
                            unitCostMinor = 0L,
                            note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Cleared all stock",
                            createdBy = uid,
                        ),
                    ),
                )
            }
            val ingUpdate = mutableMapOf<String, Any?>(
                "cachedTotalQty" to 0.0,
                "activeBatchCount" to 0,
                "nearestExpiry" to FieldValue.delete,
                "needsReconciliation" to false,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (ing.trackingMode == TrackingMode.LEVEL) {
                ingUpdate["stapleLevel"] = StapleLevel.OUT.name
            }
            // Update the ingredient last so partial chunk failures leave it visible for retry.
            ops.add(MergeOp.UpdateDoc(ingRef, ingUpdate))
            commitMergeOpsChunked(ops)
        }
    }

    override suspend fun addBatch(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        input: BatchInput,
    ): AppResult<StockBatch> = when (val res = addBatches(householdId, ingredientId, input, count = 1)) {
        is AppResult.Success -> AppResult.Success(res.data.first())
        is AppResult.Failure -> res
    }

    override suspend fun addBatches(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        input: BatchInput,
        count: Int,
    ): AppResult<List<StockBatch>> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (count !in 1..PurchaseValidation.MAX_PACK_COUNT) {
            return AppResult.Failure(
                AppError.Validation(
                    "Container count must be between 1 and ${PurchaseValidation.MAX_PACK_COUNT}.",
                    field = "count",
                ),
            )
        }
        InventoryValidation.validateBatchQty(input.qty, allowZero = false)?.let { return AppResult.Failure(it) }
        InventoryValidation.validateUnitCostMinor(input.unitCostMinor)?.let { return AppResult.Failure(it) }

        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            InventoryValidation.validateUnitCompatible(input.unit, ing.baseUnit)?.let {
                throw InventoryValidationException(it)
            }

            val existingBatches = fetchActiveBatches(householdId, ingredientId)
            val perBatchBaseQty = UnitConverter.toBase(Quantity(input.qty, input.unit))
            val addedBatches = mutableListOf<StockBatch>()
            val wb = firestore.batch()
            repeat(count) {
                val batchRef = batchesRef(householdId).document
                val batchId = BatchId(batchRef.id)
                wb.set(batchRef, buildBatchCreateData(ingredientId, input))
                addedBatches.add(
                    StockBatch(
                        id = batchId,
                        ingredientId = ingredientId,
                        zone = input.zone,
                        remainingQty = input.qty,
                        unit = input.unit,
                        expiryDate = input.expiryDate,
                        unitCostMinor = input.unitCostMinor,
                        barcodePhotoId = input.barcodePhotoId,
                        expiryPhotoId = input.expiryPhotoId,
                    ),
                )
            }

            val allBatches = existingBatches + addedBatches
            val newTotalBase = computeTotalBaseQty(allBatches)
            if (newTotalBase > MAX_RULE_QTY || (perBatchBaseQty * count) > MAX_RULE_QTY) {
                throw InventoryValidationException(AppError.Validation("Total stock quantity is too large.", field = "qty"))
            }
            val newNearestExpiry = computeNearestExpiry(allBatches)

            wb.set(
                eventsRef(householdId).document,
                buildStockEventData(
                    ingredientId = ingredientId,
                    batchId = addedBatches.first().id,
                    type = StockEventType.ADJUST,
                    deltaQty = perBatchBaseQty * count,
                    unit = ing.baseUnit,
                    unitCostMinor = input.unitCostMinor,
                    note = if (count > 1) "Added $count containers" else "Added batch",
                    createdBy = uid,
                ),
            )
            val addIngUpdate = mutableMapOf<String, Any?>(
                "cachedTotalQty" to newTotalBase,
                "activeBatchCount" to countActiveBatches(allBatches),
                "nearestExpiry" to (newNearestExpiry?.toString() ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (ing.trackingMode == TrackingMode.LEVEL &&
                (countActiveBatches(existingBatches) == 0 || ing.stapleLevel == null || ing.stapleLevel == StapleLevel.OUT)
            ) {
                addIngUpdate["stapleLevel"] = StapleLevel.FULL.name
            }
            wb.update(ingRef, addIngUpdate)
            wb.commit()
            addedBatches
        }
    }

    override suspend fun splitBatch(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId,
        partQuantities: List<Double>,
    ): AppResult<List<StockBatch>> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (partQuantities.size !in 2..PurchaseValidation.MAX_PACK_COUNT) {
            return AppResult.Failure(
                AppError.Validation(
                    "Split must create between 2 and ${PurchaseValidation.MAX_PACK_COUNT} containers.",
                    field = "parts",
                ),
            )
        }
        if (partQuantities.any { !it.isFinite() || it <= 1e-9 }) {
            return AppResult.Failure(AppError.Validation("Every split container must be greater than 0.", field = "parts"))
        }

        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")

            val batches = fetchActiveBatches(householdId, ingredientId)
            val oldBatch = batches.firstOrNull { it.id == batchId }
                ?: throw IllegalStateException("NOT_FOUND: batch ${batchId.value}")
            val tolerance = maxOf(1e-6, oldBatch.remainingQty * 1e-4)
            if (kotlin.math.abs(partQuantities.sum() - oldBatch.remainingQty) > tolerance) {
                throw InventoryValidationException(
                    AppError.Validation("Split amounts must add up to the original container quantity.", field = "parts"),
                )
            }

            val wb = firestore.batch()
            val updatedOld = oldBatch.copy(remainingQty = partQuantities.first())
            wb.update(
                batchesRef(householdId).document(oldBatch.id.value),
                mapOf<String, Any?>(
                    "remainingQty" to updatedOld.remainingQty,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )

            val created = mutableListOf<StockBatch>()
            for (partQty in partQuantities.drop(1)) {
                val newRef = batchesRef(householdId).document
                val newId = BatchId(newRef.id)
                val data = buildBatchCreateData(
                    ingredientId = ingredientId,
                    input = BatchInput(
                        zone = oldBatch.zone,
                        qty = partQty,
                        unit = oldBatch.unit,
                        expiryDate = oldBatch.expiryDate,
                        unitCostMinor = oldBatch.unitCostMinor,
                        barcodePhotoId = oldBatch.barcodePhotoId,
                        expiryPhotoId = oldBatch.expiryPhotoId,
                    ),
                ).toMutableMap()
                oldBatch.purchaseId?.let { data["purchaseId"] = it.value }
                wb.set(newRef, data)
                created.add(
                    oldBatch.copy(
                        id = newId,
                        remainingQty = partQty,
                    ),
                )
            }

            wb.set(
                eventsRef(householdId).document,
                buildStockEventData(
                    ingredientId = ingredientId,
                    batchId = oldBatch.id,
                    type = StockEventType.ADJUST,
                    deltaQty = 0.0,
                    unit = ing.baseUnit,
                    unitCostMinor = oldBatch.unitCostMinor,
                    note = "Split into ${partQuantities.size} containers",
                    createdBy = uid,
                ),
            )

            val nextBatches = batches.map { if (it.id == oldBatch.id) updatedOld else it } + created
            val ingUpdate = mutableMapOf<String, Any?>(
                "cachedTotalQty" to computeTotalBaseQty(nextBatches),
                "activeBatchCount" to countActiveBatches(nextBatches),
                "nearestExpiry" to (computeNearestExpiry(nextBatches)?.toString() ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (ing.trackingMode == TrackingMode.LEVEL && ing.stapleLevel == StapleLevel.OUT) {
                ingUpdate["stapleLevel"] = StapleLevel.FULL.name
            }
            wb.update(ingRef, ingUpdate)
            wb.commit()
            listOf(updatedOld) + created
        }
    }

    override suspend fun updateBatch(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId,
        input: BatchInput,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        InventoryValidation.validateBatchQty(input.qty, allowZero = true)?.let { return AppResult.Failure(it) }
        InventoryValidation.validateUnitCostMinor(input.unitCostMinor)?.let { return AppResult.Failure(it) }

        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            InventoryValidation.validateUnitCompatible(input.unit, ing.baseUnit)?.let {
                throw InventoryValidationException(it)
            }

            val batches = fetchActiveBatches(householdId, ingredientId)
            val oldBatch = batches.firstOrNull { it.id == batchId }
                ?: throw IllegalStateException("NOT_FOUND: batch ${batchId.value}")

            val oldBaseQty = UnitConverter.toBase(Quantity(oldBatch.remainingQty, oldBatch.unit))
            val newBaseQty = UnitConverter.toBase(Quantity(input.qty, input.unit))
            val deltaBase = newBaseQty - oldBaseQty

            val updatedBatch = oldBatch.copy(
                zone = input.zone,
                remainingQty = input.qty,
                unit = input.unit,
                expiryDate = input.expiryDate,
                unitCostMinor = input.unitCostMinor,
                barcodePhotoId = input.barcodePhotoId,
                expiryPhotoId = input.expiryPhotoId,
            )
            val nextBatches = batches.map { if (it.id == batchId) updatedBatch else it }
            val newTotalBase = computeTotalBaseQty(nextBatches)
            val newNearestExpiry = computeNearestExpiry(nextBatches)

            val wb = firestore.batch()
            wb.update(
                batchesRef(householdId).document(batchId.value),
                mapOf<String, Any?>(
                    "zone" to input.zone.name,
                    "remainingQty" to input.qty,
                    "unit" to input.unit.name,
                    "expiryDate" to (input.expiryDate?.toString() ?: FieldValue.delete),
                    "unitCostMinor" to input.unitCostMinor,
                    "barcodePhotoId" to (input.barcodePhotoId?.value ?: FieldValue.delete),
                    "expiryPhotoId" to (input.expiryPhotoId?.value ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            if (kotlin.math.abs(deltaBase) > 1e-9) {
                wb.set(
                    eventsRef(householdId).document,
                    buildStockEventData(
                        ingredientId = ingredientId,
                        batchId = batchId,
                        type = StockEventType.ADJUST,
                        deltaQty = deltaBase,
                        unit = ing.baseUnit,
                        unitCostMinor = input.unitCostMinor,
                        note = "Edited batch",
                        createdBy = uid,
                    ),
                )
            }
            val nextActiveCount = countActiveBatches(nextBatches)
            val updateIngPayload = mutableMapOf<String, Any?>(
                "cachedTotalQty" to newTotalBase,
                "activeBatchCount" to nextActiveCount,
                "nearestExpiry" to (newNearestExpiry?.toString() ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (ing.trackingMode == TrackingMode.LEVEL) {
                if (nextActiveCount == 0) {
                    updateIngPayload["stapleLevel"] = StapleLevel.OUT.name
                } else if (ing.stapleLevel == StapleLevel.OUT) {
                    updateIngPayload["stapleLevel"] = StapleLevel.FULL.name
                }
            }
            wb.update(ingRef, updateIngPayload)
            // Delete replaced or removed photo blobs atomically only if no sibling batch still references them.
            val stalePhotoIds = buildSet {
                oldBatch.barcodePhotoId?.takeIf { it != input.barcodePhotoId }?.let(::add)
                oldBatch.expiryPhotoId?.takeIf { it != input.expiryPhotoId }?.let(::add)
            }
            for (staleId in stalePhotoIds) {
                val stillReferenced = nextBatches.any { it.barcodePhotoId == staleId || it.expiryPhotoId == staleId }
                if (!stillReferenced) {
                    wb.delete(photoBlobsRef(householdId).document(staleId.value))
                }
            }
            wb.commit()
        }
    }

    override suspend fun adjustStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId?,
        signedDeltaQty: Double,
        unit: UnitType,
        eventType: StockEventType,
        note: String?,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (!signedDeltaQty.isFinite() || kotlin.math.abs(signedDeltaQty) <= 1e-9) {
            return AppResult.Failure(AppError.Validation("Adjustment amount must be non-zero.", field = "deltaQty"))
        }
        if ((eventType == StockEventType.WASTE || eventType == StockEventType.COOK) && signedDeltaQty > 0.0) {
            return AppResult.Failure(
                AppError.Validation("${eventType.name} adjustments must reduce stock (negative delta).", field = "deltaQty"),
            )
        }
        InventoryValidation.validateNote(note)?.let { return AppResult.Failure(it) }

        return runInventoryCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")
            InventoryValidation.validateUnitCompatible(unit, ing.baseUnit)?.let {
                throw InventoryValidationException(it)
            }

            val deltaBase = UnitConverter.toBase(Quantity(signedDeltaQty, unit))
            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val wb = firestore.batch()
            var needsReconciliation = ing.needsReconciliation
            var updatedBatches = activeBatches

            if (deltaBase > 0.0) {
                val target = if (batchId != null) {
                    activeBatches.firstOrNull { it.id == batchId }
                        ?: throw IllegalStateException("NOT_FOUND: batch ${batchId.value}")
                } else {
                    // Quick '+' adds to the newest/latest-expiring batch (or creates one if none exist).
                    activeBatches.lastOrNull()
                }
                if (target != null) {
                    val addInBatchUnit = UnitConverter.convert(deltaBase, ing.baseUnit, target.unit)
                    val newRemaining = (target.remainingQty + addInBatchUnit).coerceAtLeast(0.0)
                    wb.update(
                        batchesRef(householdId).document(target.id.value),
                        mapOf<String, Any?>(
                            "remainingQty" to newRemaining,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                    wb.set(
                        eventsRef(householdId).document,
                        buildStockEventData(
                            ingredientId = ingredientId,
                            batchId = target.id,
                            type = eventType,
                            deltaQty = deltaBase,
                            unit = ing.baseUnit,
                            unitCostMinor = target.unitCostMinor,
                            note = note,
                            createdBy = uid,
                        ),
                    )
                    updatedBatches = activeBatches.map {
                        if (it.id == target.id) it.copy(remainingQty = newRemaining) else it
                    }
                } else {
                    val newBatchRef = batchesRef(householdId).document
                    val input = BatchInput(
                        zone = ing.defaultZone,
                        qty = UnitConverter.convert(deltaBase, ing.baseUnit, ing.baseUnit),
                        unit = ing.baseUnit,
                    )
                    wb.set(newBatchRef, buildBatchCreateData(ingredientId, input))
                    wb.set(
                        eventsRef(householdId).document,
                        buildStockEventData(
                            ingredientId = ingredientId,
                            batchId = BatchId(newBatchRef.id),
                            type = eventType,
                            deltaQty = deltaBase,
                            unit = ing.baseUnit,
                            unitCostMinor = 0L,
                            note = note,
                            createdBy = uid,
                        ),
                    )
                    updatedBatches = activeBatches + StockBatch(
                        id = BatchId(newBatchRef.id),
                        ingredientId = ingredientId,
                        zone = ing.defaultZone,
                        remainingQty = input.qty,
                        unit = ing.baseUnit,
                    )
                }
            } else {
                val deductBase = -deltaBase
                val candidates = if (batchId != null) {
                    activeBatches.filter { it.id == batchId }
                } else {
                    activeBatches
                }
                val plan = computeFefo(candidates, deductBase)
                val stepById = plan.steps.associateBy { it.batch.id }

                for (step in plan.steps) {
                    val newRemaining = (step.batch.remainingQty - step.deductQty).coerceAtLeast(0.0)
                    wb.update(
                        batchesRef(householdId).document(step.batch.id.value),
                        mapOf<String, Any?>(
                            "remainingQty" to newRemaining,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                    wb.set(
                        eventsRef(householdId).document,
                        buildStockEventData(
                            ingredientId = ingredientId,
                            batchId = step.batch.id,
                            type = eventType,
                            deltaQty = -step.deductBaseQty,
                            unit = ing.baseUnit,
                            unitCostMinor = step.batch.unitCostMinor,
                            note = note,
                            createdBy = uid,
                        ),
                    )
                }
                if (plan.needsReconciliation) {
                    needsReconciliation = true
                    wb.set(
                        eventsRef(householdId).document,
                        buildStockEventData(
                            ingredientId = ingredientId,
                            batchId = batchId,
                            type = eventType,
                            deltaQty = -plan.remainingShortfallBaseQty,
                            unit = ing.baseUnit,
                            unitCostMinor = 0L,
                            note = note?.let { "$it (shortfall)" } ?: "Shortfall needs check",
                            createdBy = uid,
                        ),
                    )
                }
                updatedBatches = activeBatches.map { b ->
                    val step = stepById[b.id]
                    if (step != null) b.copy(remainingQty = (b.remainingQty - step.deductQty).coerceAtLeast(0.0)) else b
                }
            }

            val newTotalBase = computeTotalBaseQty(updatedBatches)
            val newNearestExpiry = computeNearestExpiry(updatedBatches)
            val nextActiveCount = countActiveBatches(updatedBatches)
            val adjustIngUpdate = mutableMapOf<String, Any?>(
                "cachedTotalQty" to newTotalBase,
                "activeBatchCount" to nextActiveCount,
                "nearestExpiry" to (newNearestExpiry?.toString() ?: FieldValue.delete),
                "needsReconciliation" to needsReconciliation,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (ing.trackingMode == TrackingMode.LEVEL) {
                val earliestBefore = activeBatches.firstOrNull { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }
                val earliestAfter = earliestBefore?.let { b -> updatedBatches.firstOrNull { it.id == b.id } }
                val depletedOpenContainer = deltaBase < 0.0 &&
                    earliestBefore != null &&
                    (earliestAfter == null || earliestAfter.remainingQty <= 1e-9)
                when {
                    nextActiveCount == 0 -> adjustIngUpdate["stapleLevel"] = StapleLevel.OUT.name
                    ing.stapleLevel == StapleLevel.OUT -> adjustIngUpdate["stapleLevel"] = StapleLevel.FULL.name
                    depletedOpenContainer -> adjustIngUpdate["stapleLevel"] = StapleLevel.FULL.name
                }
            }
            wb.update(ingRef, adjustIngUpdate)
            wb.commit()
        }
    }

    override suspend fun reconcileStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        confirmedTotalBaseQty: Double,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        InventoryValidation.validateBatchQty(confirmedTotalBaseQty, allowZero = true)?.let {
            return AppResult.Failure(it)
        }

        return runFirebaseCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")

            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val currentTotalBase = computeTotalBaseQty(activeBatches)
            val deltaBase = confirmedTotalBaseQty - currentTotalBase
            val wb = firestore.batch()
            var nextBatches = activeBatches

            if (deltaBase < -1e-9) {
                val plan = computeFefo(activeBatches, -deltaBase)
                val stepById = plan.steps.associateBy { it.batch.id }
                for (step in plan.steps) {
                    val newRemaining = (step.batch.remainingQty - step.deductQty).coerceAtLeast(0.0)
                    wb.update(
                        batchesRef(householdId).document(step.batch.id.value),
                        mapOf<String, Any?>(
                            "remainingQty" to newRemaining,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                }
                nextBatches = activeBatches.map { b ->
                    val step = stepById[b.id]
                    if (step != null) b.copy(remainingQty = (b.remainingQty - step.deductQty).coerceAtLeast(0.0)) else b
                }
            } else if (deltaBase > 1e-9) {
                val target = activeBatches.lastOrNull()
                if (target != null) {
                    val addInUnit = UnitConverter.convert(deltaBase, ing.baseUnit, target.unit)
                    val newRemaining = (target.remainingQty + addInUnit).coerceAtLeast(0.0)
                    wb.update(
                        batchesRef(householdId).document(target.id.value),
                        mapOf<String, Any?>(
                            "remainingQty" to newRemaining,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                    nextBatches = activeBatches.map {
                        if (it.id == target.id) it.copy(remainingQty = newRemaining) else it
                    }
                } else {
                    val newBatchRef = batchesRef(householdId).document
                    val input = BatchInput(
                        zone = ing.defaultZone,
                        qty = confirmedTotalBaseQty,
                        unit = ing.baseUnit,
                    )
                    wb.set(newBatchRef, buildBatchCreateData(ingredientId, input))
                    nextBatches = listOf(
                        StockBatch(
                            id = BatchId(newBatchRef.id),
                            ingredientId = ingredientId,
                            zone = ing.defaultZone,
                            remainingQty = confirmedTotalBaseQty,
                            unit = ing.baseUnit,
                        ),
                    )
                }
            }

            if (kotlin.math.abs(deltaBase) > 1e-9) {
                wb.set(
                    eventsRef(householdId).document,
                    buildStockEventData(
                        ingredientId = ingredientId,
                        batchId = null,
                        type = StockEventType.ADJUST,
                        deltaQty = deltaBase,
                        unit = ing.baseUnit,
                        unitCostMinor = 0L,
                        note = "Reconciled stock",
                        createdBy = uid,
                    ),
                )
            }

            wb.update(
                ingRef,
                mapOf<String, Any?>(
                    "cachedTotalQty" to computeTotalBaseQty(nextBatches),
                    "activeBatchCount" to countActiveBatches(nextBatches),
                    "nearestExpiry" to (computeNearestExpiry(nextBatches)?.toString() ?: FieldValue.delete),
                    "needsReconciliation" to false,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            wb.commit()
        }
    }

    override suspend fun deleteBatch(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runFirebaseCall {
            val ingRef = ingredientsRef(householdId).document(ingredientId.value)
            val ing = ingRef.get().toActiveIngredientOrNull()
                ?: throw IllegalStateException("NOT_FOUND: ingredient ${ingredientId.value}")

            val activeBatches = fetchActiveBatches(householdId, ingredientId)
            val target = activeBatches.firstOrNull { it.id == batchId } ?: return@runFirebaseCall
            val remainingBatches = activeBatches.filterNot { it.id == batchId }
            val removedBase = UnitConverter.toBase(Quantity(target.remainingQty, target.unit))

            val wb = firestore.batch()
            wb.update(
                batchesRef(householdId).document(batchId.value),
                mapOf<String, Any?>(
                    "remainingQty" to 0.0,
                    "deletedAt" to FieldValue.serverTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            if (removedBase > 1e-9) {
                wb.set(
                    eventsRef(householdId).document,
                    buildStockEventData(
                        ingredientId = ingredientId,
                        batchId = batchId,
                        type = StockEventType.ADJUST,
                        deltaQty = -removedBase,
                        unit = ing.baseUnit,
                        unitCostMinor = target.unitCostMinor,
                        note = "Deleted batch",
                        createdBy = uid,
                    ),
                )
            }
            val remainingActiveCount = countActiveBatches(remainingBatches)
            val delIngUpdate = mutableMapOf<String, Any?>(
                "cachedTotalQty" to computeTotalBaseQty(remainingBatches),
                "activeBatchCount" to remainingActiveCount,
                "nearestExpiry" to (computeNearestExpiry(remainingBatches)?.toString() ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (ing.trackingMode == TrackingMode.LEVEL) {
                val firstRealId = activeBatches.firstOrNull { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }?.id
                if (remainingActiveCount == 0) {
                    delIngUpdate["stapleLevel"] = StapleLevel.OUT.name
                } else if (firstRealId == batchId) {
                    delIngUpdate["stapleLevel"] = StapleLevel.FULL.name
                }
            }
            wb.update(ingRef, delIngUpdate)
            val targetPhotoIds = setOfNotNull(target.barcodePhotoId, target.expiryPhotoId)
            for (photoId in targetPhotoIds) {
                val stillReferenced = remainingBatches.any { it.barcodePhotoId == photoId || it.expiryPhotoId == photoId }
                if (!stillReferenced) {
                    wb.delete(photoBlobsRef(householdId).document(photoId.value))
                }
            }
            wb.commit()
        }
    }

    override suspend fun cookRecipe(
        householdId: HouseholdId,
        input: CookRecipeInput,
    ): AppResult<CookRecipeResult> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        RecipeValidation.validateServings(input.servings)?.let { return AppResult.Failure(it) }

        return runInventoryCall {
            val baseServings = input.recipe.servings.coerceAtLeast(1)
            val scale = input.servings.toDouble() / baseServings.toDouble()
            val activeReqs = input.recipe.ingredients.filter { req ->
                !req.isOptional ||
                    (req.ingredientId.value.isNotBlank() && req.ingredientId in input.includedOptionalIds) ||
                    req.canonicalIngredientId?.let { IngredientId("canonical:${it.value}") in input.includedOptionalIds } == true
            }
            val householdIngredients = fetchActiveIngredients(householdId)
            val householdById = householdIngredients.associateBy { it.id }
            val householdByCanonical = householdIngredients
                .filter { it.canonicalIngredientId != null }
                .groupBy { it.canonicalIngredientId!! }

            val ingMap = mutableMapOf<IngredientId, Ingredient>()
            val resolvedReqTargets = mutableListOf<Pair<id.aktiadi.semi.core.model.RecipeIngredient, Ingredient>>()
            val reconciledNames = mutableListOf<String>()
            val mismatchedIngIds = mutableSetOf<IngredientId>()
            for (req in activeReqs) {
                val matched = when {
                    req.canonicalIngredientId != null -> householdByCanonical[req.canonicalIngredientId]?.firstOrNull()
                    req.ingredientId.value.isNotBlank() -> householdById[req.ingredientId]
                    else -> null
                }
                if (matched != null) {
                    ingMap[matched.id] = matched
                    resolvedReqTargets.add(req to matched)
                } else {
                    val missingLabel = req.ingredientName.ifBlank { "Deleted ingredient" }
                    if (missingLabel !in reconciledNames) reconciledNames.add(missingLabel)
                }
            }

            // Aggregate required base qty per EXACT-tracked ingredient; flag unit-mismatched ones
            val requiredBaseByIng = mutableMapOf<IngredientId, Double>()
            for ((req, ing) in resolvedReqTargets) {
                if (ing.trackingMode != TrackingMode.EXACT) continue
                val reqBase = UnitConverter.convertOrNull(req.quantity * scale, req.unit, ing.baseUnit)
                if (reqBase == null) {
                    mismatchedIngIds.add(ing.id)
                    if (ing.name !in reconciledNames) reconciledNames.add(ing.name)
                    continue
                }
                if (reqBase.isFinite() && reqBase > 0.0) {
                    requiredBaseByIng[ing.id] = (requiredBaseByIng[ing.id] ?: 0.0) + reqBase
                }
            }

            val sets = mutableListOf<Pair<dev.gitlive.firebase.firestore.DocumentReference, Map<String, Any>>>()
            val updates = mutableListOf<Pair<dev.gitlive.firebase.firestore.DocumentReference, Map<String, Any?>>>()
            var totalCostMinor = 0L

            for (mismatchedId in mismatchedIngIds) {
                if (mismatchedId !in requiredBaseByIng) {
                    updates.add(
                        ingredientsRef(householdId).document(mismatchedId.value) to mapOf<String, Any?>(
                            "needsReconciliation" to true,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                }
            }

            for ((ingId, deductBase) in requiredBaseByIng) {
                val ing = ingMap[ingId] ?: continue
                val activeBatches = fetchActiveBatches(householdId, ingId)
                val plan = computeFefo(activeBatches, deductBase)
                val remainingMap = activeBatches.associate { it.id to it }.toMutableMap()

                for (step in plan.steps) {
                    val nextQty = (step.batch.remainingQty - step.deductQty).coerceAtLeast(0.0)
                    remainingMap[step.batch.id] = step.batch.copy(remainingQty = nextQty)
                    updates.add(
                        batchesRef(householdId).document(step.batch.id.value) to mapOf<String, Any?>(
                            "remainingQty" to nextQty,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                    val effectiveUnitPrice = step.batch.unitCostMinor.takeIf { it > 0L }
                        ?: ing.bestKnownUnitPriceMinor
                        ?: ing.latestUnitPriceMinor
                        ?: 0L
                    val stepCost = UnitPriceCalculator.estimateCostMinor(
                        baseQty = step.deductBaseQty,
                        unitPriceMinor = effectiveUnitPrice,
                        family = ing.baseUnit.family,
                    )
                    totalCostMinor = if (totalCostMinor > Long.MAX_VALUE - stepCost) Long.MAX_VALUE else totalCostMinor + stepCost

                    sets.add(
                        eventsRef(householdId).document to buildStockEventData(
                            ingredientId = ingId,
                            batchId = step.batch.id,
                            type = StockEventType.COOK,
                            deltaQty = -step.deductBaseQty,
                            unit = ing.baseUnit,
                            unitCostMinor = effectiveUnitPrice,
                            note = "Cooked ${input.recipe.title}".take(300),
                            createdBy = uid,
                        ),
                    )
                }

                // If stock fell short, estimate shortfall cost from Price Book and flag needsReconciliation
                if (plan.needsReconciliation) {
                    if (ing.name !in reconciledNames) reconciledNames.add(ing.name)
                    val fallbackUnitPrice = ing.bestKnownUnitPriceMinor ?: ing.latestUnitPriceMinor ?: 0L
                    val shortfallCost = UnitPriceCalculator.estimateCostMinor(
                        baseQty = plan.remainingShortfallBaseQty,
                        unitPriceMinor = fallbackUnitPrice,
                        family = ing.baseUnit.family,
                    )
                    totalCostMinor = if (totalCostMinor > Long.MAX_VALUE - shortfallCost) Long.MAX_VALUE else totalCostMinor + shortfallCost
                }

                val updatedBatches = remainingMap.values.toList()
                updates.add(
                    ingredientsRef(householdId).document(ingId.value) to mapOf<String, Any?>(
                        "cachedTotalQty" to computeTotalBaseQty(updatedBatches),
                        "activeBatchCount" to countActiveBatches(updatedBatches),
                        "nearestExpiry" to (computeNearestExpiry(updatedBatches)?.toString() ?: FieldValue.delete),
                        "needsReconciliation" to (ing.needsReconciliation || plan.needsReconciliation || ingId in mismatchedIngIds),
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
            }

            // Commit sets + updates in <= 450 op chunks
            val allOps = mutableListOf<Triple<dev.gitlive.firebase.firestore.DocumentReference, Map<String, Any>?, Map<String, Any?>?>>()
            sets.forEach { (ref, data) -> allOps.add(Triple(ref, data, null)) }
            updates.forEach { (ref, data) -> allOps.add(Triple(ref, null, data)) }
            for (chunk in allOps.chunked(450)) {
                val wb = firestore.batch()
                for ((ref, setData, updateData) in chunk) {
                    when {
                        setData != null -> wb.set(ref, setData)
                        updateData != null -> wb.update(ref, updateData)
                    }
                }
                wb.commit()
            }

            val costPerServing = kotlin.math.round(totalCostMinor.toDouble() / input.servings.toDouble())
                .toLong()
                .coerceAtLeast(0L)
            val nutritionEstimate = ComputeRecipeNutritionUseCase()(
                recipe = input.recipe,
                ingredientsById = ingMap,
                servings = input.servings,
                includedOptionalIds = input.includedOptionalIds,
            )

            CookRecipeResult(
                cookedServings = input.servings,
                totalCostMinor = totalCostMinor,
                costPerServingMinor = costPerServing,
                nutritionPerServing = nutritionEstimate.metrics.takeIf { it.hasAnyMetric },
                reconciledIngredientNames = reconciledNames,
            )
        }
    }

    private fun photoBlobsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("photoBlobs")

    private suspend fun commitChunked(
        updatesOrDeletes: List<Pair<dev.gitlive.firebase.firestore.DocumentReference, Map<String, Any?>?>>,
        chunkSize: Int = 450,
    ) {
        for (chunk in updatesOrDeletes.chunked(chunkSize)) {
            val wb = firestore.batch()
            for ((ref, payload) in chunk) {
                if (payload == null) wb.delete(ref) else wb.update(ref, payload)
            }
            wb.commit()
        }
    }

    private fun ingredientsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("ingredients")

    private fun batchesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("stockBatches")

    private fun eventsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("stockEvents")

    private fun priceHistoryRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("priceHistory")

    private fun purchasesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("purchases")

    private fun recipesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("recipes")

    private fun shoppingItemsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("shoppingListItems")

    private sealed interface MergeOp {
        data class SetDoc(val ref: DocumentReference, val data: Map<String, Any>) : MergeOp
        data class UpdateDoc(val ref: DocumentReference, val data: Map<String, Any?>) : MergeOp
        data class DeleteDoc(val ref: DocumentReference) : MergeOp
    }

    private suspend fun commitMergeOpsChunked(ops: List<MergeOp>, chunkSize: Int = 450) {
        for (chunk in ops.chunked(chunkSize)) {
            val wb = firestore.batch()
            for (op in chunk) {
                when (op) {
                    is MergeOp.SetDoc -> wb.set(op.ref, op.data)
                    is MergeOp.UpdateDoc -> wb.update(op.ref, op.data)
                    is MergeOp.DeleteDoc -> wb.delete(op.ref)
                }
            }
            wb.commit()
        }
    }

    private data class MergePlan(
        val target: Ingredient,
        val source: Ingredient,
        val targetBatches: List<StockBatch>,
        val sourceBatches: List<StockBatch>,
        val targetPriceDocs: List<PriceHistoryEntry>,
        val sourcePriceDocs: List<PriceHistoryEntry>,
        val sourcePriceDocIds: List<String>,
        val affectedPurchases: List<Pair<DocumentReference, List<PurchaseLineItem>>>,
        val affectedRecipes: List<Pair<DocumentReference, List<RecipeIngredient>>>,
        val targetShoppingItem: ShoppingListItem?,
        val sourceShoppingItems: List<ShoppingListItem>,
    )

    private suspend fun loadMergePlan(
        householdId: HouseholdId,
        targetId: IngredientId,
        sourceId: IngredientId,
    ): MergePlan {
        if (targetId == sourceId) {
            throw InventoryValidationException(AppError.Validation("Choose two different ingredients to merge."))
        }
        val targetSnap = ingredientsRef(householdId).document(targetId.value).get()
        val sourceSnap = ingredientsRef(householdId).document(sourceId.value).get()
        val target = targetSnap.toActiveIngredientOrNull()
            ?: throw InventoryValidationException(AppError.Validation("The kept ingredient was not found."))
        val source = sourceSnap.toActiveIngredientOrNull()
            ?: throw InventoryValidationException(AppError.Validation("The ingredient to merge was not found."))
        if (!IngredientMergeHelper.canMerge(target, source)) {
            throw InventoryValidationException(
                AppError.Validation(
                    "Ingredients must use the same unit family (${target.baseUnit.family.name.lowercase()} vs ${source.baseUnit.family.name.lowercase()}).",
                ),
            )
        }

        val targetBatches = fetchActiveBatches(householdId, targetId)
        val sourceBatches = fetchActiveBatches(householdId, sourceId)

        val targetPriceDocs = priceHistoryRef(householdId)
            .where { "ingredientId" equalTo targetId.value }
            .get()
            .documents
            .mapNotNull { it.toPriceHistoryEntryOrNull() }
        val sourcePriceSnapshots = priceHistoryRef(householdId)
            .where { "ingredientId" equalTo sourceId.value }
            .get()
            .documents
        val sourcePriceDocIds = sourcePriceSnapshots.map { it.id }
        val sourcePriceDocs = sourcePriceSnapshots.mapNotNull { it.toPriceHistoryEntryOrNull() }

        val affectedPurchases = purchasesRef(householdId).get().documents.mapNotNull { doc ->
            if (!doc.exists || doc.getOrNull<Timestamp>("deletedAt") != null) return@mapNotNull null
            val raw = try {
                doc.getOrNull<List<FirestorePurchaseLineItem>>("lineItems").orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            val parsed = raw.mapNotNull { it.toMergePurchaseLineItemOrNull() }
            if (parsed.none { it.ingredientId == sourceId }) return@mapNotNull null
            doc.reference to parsed
        }

        val affectedRecipes = recipesRef(householdId).get().documents.mapNotNull { doc ->
            if (!doc.exists || doc.getOrNull<Timestamp>("deletedAt") != null) return@mapNotNull null
            val raw = try {
                doc.getOrNull<List<FirestoreRecipeIngredient>>("ingredients").orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            val parsed = raw.mapNotNull { it.toMergeRecipeIngredientOrNull() }
            if (parsed.none { it.ingredientId == sourceId }) return@mapNotNull null
            doc.reference to parsed
        }

        val targetShoppingItem = shoppingItemsRef(householdId)
            .where { "ingredientId" equalTo targetId.value }
            .get()
            .documents
            .firstNotNullOfOrNull { it.toMergeShoppingItemOrNull() }
        val sourceShoppingItems = shoppingItemsRef(householdId)
            .where { "ingredientId" equalTo sourceId.value }
            .get()
            .documents
            .mapNotNull { it.toMergeShoppingItemOrNull() }

        return MergePlan(
            target = target,
            source = source,
            targetBatches = targetBatches,
            sourceBatches = sourceBatches,
            targetPriceDocs = targetPriceDocs,
            sourcePriceDocs = sourcePriceDocs,
            sourcePriceDocIds = sourcePriceDocIds,
            affectedPurchases = affectedPurchases,
            affectedRecipes = affectedRecipes,
            targetShoppingItem = targetShoppingItem,
            sourceShoppingItems = sourceShoppingItems,
        )
    }

    override suspend fun previewMergeIngredients(
        householdId: HouseholdId,
        targetId: IngredientId,
        sourceId: IngredientId,
    ): AppResult<MergeIngredientPreview> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runInventoryCall {
            val plan = loadMergePlan(householdId, targetId, sourceId)
            val combinedBatches = plan.targetBatches + plan.sourceBatches
            MergeIngredientPreview(
                target = plan.target,
                source = plan.source,
                batchCount = plan.sourceBatches.size,
                recipeCount = plan.affectedRecipes.size,
                priceHistoryCount = plan.sourcePriceDocIds.size,
                purchaseCount = plan.affectedPurchases.size,
                shoppingItemCount = plan.sourceShoppingItems.size,
                mergedTotalBaseQty = computeTotalBaseQty(combinedBatches),
                mergedActiveBatchCount = countActiveBatches(combinedBatches),
                trackingModeChanged = plan.target.trackingMode != plan.source.trackingMode,
            )
        }
    }

    override suspend fun mergeIngredients(
        householdId: HouseholdId,
        targetId: IngredientId,
        sourceId: IngredientId,
    ): AppResult<MergeIngredientResult> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runInventoryCall {
            val plan = loadMergePlan(householdId, targetId, sourceId)
            val target = plan.target
            val source = plan.source
            val ops = mutableListOf<MergeOp>()

            // Compute backfilled metadata upfront so rewritten recipes, shopping items, and target agree.
            val backfilledCategory = if (target.category == IngredientCategory.OTHER && source.category != IngredientCategory.OTHER) {
                source.category
            } else {
                target.category
            }
            val backfilledCanonicalId = target.canonicalIngredientId ?: source.canonicalIngredientId
            val backfilledForm = if (target.canonicalIngredientId == null && source.canonicalIngredientId != null &&
                target.form == IngredientForm.OTHER && source.form != IngredientForm.OTHER
            ) {
                source.form
            } else {
                target.form
            }
            val effectiveTarget = target.copy(
                category = backfilledCategory,
                canonicalIngredientId = backfilledCanonicalId,
                form = backfilledForm,
            )

            // 1. Re-parent stock batches (attached photos remain intact).
            for (batch in plan.sourceBatches) {
                ops.add(
                    MergeOp.UpdateDoc(
                        ref = batchesRef(householdId).document(batch.id.value),
                        data = mapOf(
                            "ingredientId" to effectiveTarget.id.value,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    ),
                )
            }

            // 2. Re-parent price history (NO updatedAt field allowed by isValidPriceHistory).
            for (priceDocId in plan.sourcePriceDocIds) {
                ops.add(
                    MergeOp.UpdateDoc(
                        ref = priceHistoryRef(householdId).document(priceDocId),
                        data = mapOf("ingredientId" to effectiveTarget.id.value),
                    ),
                )
            }

            // 3. Rewrite purchase lineItems.
            for ((purchaseRef, lines) in plan.affectedPurchases) {
                val rewritten = IngredientMergeHelper.mergePurchaseLineItems(lines, source.id, effectiveTarget)
                ops.add(
                    MergeOp.UpdateDoc(
                        ref = purchaseRef,
                        data = mapOf(
                            "lineItems" to serializeMergePurchaseLineItems(rewritten),
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    ),
                )
            }

            // 4. Rewrite household recipes only (never globalRecipes).
            for ((recipeRef, ingredients) in plan.affectedRecipes) {
                val rewritten = IngredientMergeHelper.mergeRecipeIngredients(ingredients, source.id, effectiveTarget)
                ops.add(
                    MergeOp.UpdateDoc(
                        ref = recipeRef,
                        data = mapOf(
                            "ingredients" to serializeMergeRecipeIngredients(rewritten),
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    ),
                )
            }

            // 5. Merge shopping list items.
            val shoppingMergePlan = IngredientMergeHelper.planShoppingItemMerge(
                targetItem = plan.targetShoppingItem,
                sourceItems = plan.sourceShoppingItems,
                target = effectiveTarget,
            )
            if (shoppingMergePlan != null) {
                val merged = shoppingMergePlan.targetItem
                val itemUpdate = mapOf<String, Any?>(
                    "ingredientId" to effectiveTarget.id.value,
                    "canonicalIngredientId" to (effectiveTarget.canonicalIngredientId?.value ?: FieldValue.delete),
                    "label" to effectiveTarget.name.trim(),
                    "priority" to merged.priority.name,
                    "checked" to merged.checked,
                    "deficitQty" to (merged.deficitQty?.takeIf { it.isFinite() && it >= 0.0 }?.coerceAtMost(MAX_RULE_QTY) ?: FieldValue.delete),
                    "suggestedPackCount" to (merged.suggestedPackCount?.takeIf { it >= 1 } ?: FieldValue.delete),
                    "unit" to (merged.unit?.name ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                )
                ops.add(MergeOp.UpdateDoc(shoppingItemsRef(householdId).document(merged.id.value), itemUpdate))
                for (deleteId in shoppingMergePlan.deleteIds) {
                    ops.add(MergeOp.DeleteDoc(shoppingItemsRef(householdId).document(deleteId.value)))
                }
            }

            // 6. Update kept target ingredient totals, price summary, and missing metadata backfill.
            val combinedBatches = plan.targetBatches + plan.sourceBatches
            val mergedTotalBase = computeTotalBaseQty(combinedBatches).coerceAtMost(MAX_RULE_QTY)
            val mergedActiveBatchCount = countActiveBatches(combinedBatches)
            val mergedNearestExpiry = computeNearestExpiry(combinedBatches)
            val priceSummary = computePriceSummary(plan.targetPriceDocs + plan.sourcePriceDocs)

            val targetUpdate = mutableMapOf<String, Any?>(
                "cachedTotalQty" to mergedTotalBase,
                "activeBatchCount" to mergedActiveBatchCount,
                "nearestExpiry" to (mergedNearestExpiry?.toString() ?: FieldValue.delete),
                "bestKnownStoreId" to (priceSummary.bestKnownStoreId?.value ?: FieldValue.delete),
                "bestKnownUnitPriceMinor" to (priceSummary.bestKnownUnitPriceMinor ?: FieldValue.delete),
                "latestUnitPriceMinor" to (priceSummary.latestUnitPriceMinor ?: FieldValue.delete),
                "lastPurchasedAt" to (priceSummary.lastPurchasedAtEpochMillis?.let(::epochMillisToTimestamp) ?: FieldValue.delete),
                "needsReconciliation" to (target.needsReconciliation || source.needsReconciliation),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (target.trackingMode == TrackingMode.LEVEL) {
                IngredientMergeHelper.computeMergedStapleLevel(target, source, mergedActiveBatchCount)?.let {
                    targetUpdate["stapleLevel"] = it.name
                }
            }
            if (backfilledCategory != target.category) {
                targetUpdate["category"] = backfilledCategory.name
            }
            if (target.canonicalIngredientId == null && backfilledCanonicalId != null) {
                targetUpdate["canonicalIngredientId"] = backfilledCanonicalId.value
                if (backfilledForm != target.form) {
                    targetUpdate["form"] = backfilledForm.name
                }
            }
            if (target.lowStockThreshold == null && source.lowStockThreshold != null) {
                targetUpdate["lowStockThreshold"] = source.lowStockThreshold
            }
            if (target.usualPackQty == null && source.usualPackQty != null && source.usualPackUnit != null &&
                UnitConverter.areCompatible(source.usualPackUnit!!, target.baseUnit)
            ) {
                targetUpdate["usualPackQty"] = source.usualPackQty
                targetUpdate["usualPackUnit"] = source.usualPackUnit?.name
            }
            if (target.nutritionPer100Unit == null && source.nutritionPer100Unit?.hasAnyMetric == true) {
                targetUpdate["nutritionPer100Unit"] = source.nutritionPer100Unit?.toFirestoreMap()
            }
            ops.add(MergeOp.UpdateDoc(ingredientsRef(householdId).document(target.id.value), targetUpdate))

            // 7. Audit stock event.
            ops.add(
                MergeOp.SetDoc(
                    ref = eventsRef(householdId).document,
                    data = buildStockEventData(
                        ingredientId = target.id,
                        batchId = null,
                        type = StockEventType.ADJUST,
                        deltaQty = 0.0,
                        unit = target.baseUnit,
                        unitCostMinor = 0L,
                        note = "Merged from ${source.name}",
                        createdBy = uid,
                    ),
                ),
            )

            // 8. Soft-delete source ingredient as the VERY LAST operation.
            ops.add(
                MergeOp.UpdateDoc(
                    ref = ingredientsRef(householdId).document(source.id.value),
                    data = mapOf(
                        "deletedAt" to FieldValue.serverTimestamp,
                        "cachedTotalQty" to 0.0,
                        "activeBatchCount" to 0,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                ),
            )

            commitMergeOpsChunked(ops)

            MergeIngredientResult(
                targetId = target.id,
                sourceId = source.id,
                movedBatches = plan.sourceBatches.size,
                updatedRecipes = plan.affectedRecipes.size,
                movedPriceHistory = plan.sourcePriceDocIds.size,
                updatedPurchases = plan.affectedPurchases.size,
                mergedShoppingItems = plan.sourceShoppingItems.size,
                mergedTotalBaseQty = mergedTotalBase,
                mergedActiveBatchCount = mergedActiveBatchCount,
            )
        }
    }

    private fun DocumentSnapshot.toPriceHistoryEntryOrNull(): PriceHistoryEntry? {
        if (!exists) return null
        val ingId = getOrNull<String>("ingredientId")?.takeIf { it.isNotBlank() } ?: return null
        val unitPrice = getOrNull<Long>("unitPriceMinor")?.takeIf { it >= 0L } ?: return null
        val purchasedAt = getOrNull<Timestamp>("purchasedAt")?.let {
            it.seconds * 1000L + (it.nanoseconds / 1_000_000L)
        } ?: return null
        val storeId = getOrNull<String>("storeId")?.takeIf { it.isNotBlank() }?.let(::StoreId)
        val purchaseId = getOrNull<String>("purchaseId")?.takeIf { it.isNotBlank() }?.let(::PurchaseId)
        val packQty = getOrNull<Double>("packQty")?.takeIf { it.isFinite() && it > 0.0 }
        val unit = parseUnitType(getOrNull<String>("unit"))
        return PriceHistoryEntry(
            id = PriceHistoryId(id),
            ingredientId = IngredientId(ingId),
            storeId = storeId,
            purchaseId = purchaseId,
            unitPriceMinor = unitPrice,
            packQty = packQty,
            unit = unit,
            purchasedAtEpochMillis = purchasedAt,
        )
    }

    private fun DocumentSnapshot.toMergeShoppingItemOrNull(): ShoppingListItem? {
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
        val packCount = try {
            getOrNull<Long>("suggestedPackCount")?.toInt()?.takeIf { it >= 1 }
        } catch (_: Exception) {
            try { getOrNull<Double>("suggestedPackCount")?.toInt()?.takeIf { it >= 1 } } catch (_: Exception) { null }
        }
        val packQty = getOrNull<Double>("suggestedPackQty")?.takeIf { it.isFinite() && it > 0.0 }
        val unit = parseUnitType(getOrNull<String>("unit"))
        val estCost = try { getOrNull<Long>("estCostMinor")?.takeIf { it >= 0L } } catch (_: Exception) { null }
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

    private fun FirestorePurchaseLineItem.toMergePurchaseLineItemOrNull(): PurchaseLineItem? {
        val ingId = ingredientId.takeIf { it.isNotBlank() } ?: return null
        val parsedUnit = parseUnitType(unit) ?: UnitType.GRAM
        val parsedExpiry = expiryDate?.let {
            try { LocalDate.parse(it.take(10)) } catch (_: Exception) { null }
        }
        val parsedZone = zone?.let { raw ->
            StorageZone.entries.firstOrNull { it.name == raw }
        }
        return PurchaseLineItem(
            ingredientId = IngredientId(ingId),
            totalPriceMinor = totalPriceMinor.coerceAtLeast(0L),
            quantity = quantity.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
            unit = parsedUnit,
            packCount = packCount?.takeIf { it > 0 },
            unitCostMinor = unitCostMinor.coerceAtLeast(0L),
            ingredientName = ingredientName,
            packQty = packQty?.takeIf { it.isFinite() && it > 0.0 },
            expiryDate = parsedExpiry,
            zone = parsedZone,
            splitBatches = splitBatches,
            barcodePhotoId = barcodePhotoId?.takeIf { it.isNotBlank() }?.let(::PhotoId),
            expiryPhotoId = expiryPhotoId?.takeIf { it.isNotBlank() }?.let(::PhotoId),
        )
    }

    private fun FirestoreRecipeIngredient.toMergeRecipeIngredientOrNull(): RecipeIngredient? {
        val hasLocal = ingredientId.isNotBlank()
        val hasCanonical = canonicalIngredientId.isNotBlank()
        if (!hasLocal && !hasCanonical) return null
        val safeQty = quantity.takeIf { it.isFinite() && it >= 0.0 }?.coerceAtMost(MAX_RULE_QTY) ?: return null
        val parsedUnit = parseUnitType(unit) ?: UnitType.GRAM
        val parsedForm = form.takeIf { it.isNotBlank() }?.let { raw ->
            IngredientForm.entries.firstOrNull { it.name == raw }
        }
        return RecipeIngredient(
            ingredientId = IngredientId(ingredientId),
            quantity = safeQty,
            unit = parsedUnit,
            isOptional = isOptional,
            ingredientName = ingredientName,
            canonicalIngredientId = if (hasCanonical) CanonicalIngredientId(canonicalIngredientId) else null,
            form = parsedForm,
        )
    }

    private fun serializeMergePurchaseLineItems(items: List<PurchaseLineItem>): List<Map<String, Any>> =
        items.map { item ->
            mutableMapOf<String, Any>(
                "ingredientId" to item.ingredientId.value,
                "ingredientName" to item.ingredientName,
                "totalPriceMinor" to item.totalPriceMinor,
                "quantity" to item.quantity,
                "unit" to item.unit.name,
                "unitCostMinor" to item.unitCostMinor,
                "splitBatches" to item.splitBatches,
            ).apply {
                item.packQty?.let { this["packQty"] = it }
                item.packCount?.let { this["packCount"] = it }
                item.zone?.let { this["zone"] = it.name }
                item.expiryDate?.let { this["expiryDate"] = it.toString() }
                item.barcodePhotoId?.let { this["barcodePhotoId"] = it.value }
                item.expiryPhotoId?.let { this["expiryPhotoId"] = it.value }
            }
        }

    private fun serializeMergeRecipeIngredients(ingredients: List<RecipeIngredient>): List<Map<String, Any>> =
        ingredients.map { item ->
            mutableMapOf<String, Any>(
                "ingredientId" to item.ingredientId.value,
                "quantity" to item.quantity,
                "unit" to item.unit.name,
                "isOptional" to item.isOptional,
            ).apply {
                item.ingredientName.trim().takeIf { it.isNotEmpty() }?.let {
                    this["ingredientName"] = it
                }
                item.canonicalIngredientId?.value?.takeIf { it.isNotBlank() }?.let {
                    this["canonicalIngredientId"] = it
                }
                item.form?.let { this["form"] = it.name }
            }
        }

    private fun epochMillisToTimestamp(epochMillis: Long): Timestamp {
        val rem = epochMillis % 1000L
        val seconds = if (rem < 0L) (epochMillis / 1000L) - 1L else epochMillis / 1000L
        val nanos = (if (rem < 0L) rem + 1000L else rem) * 1_000_000L
        return Timestamp(seconds, nanos.toInt())
    }

    private companion object {
        const val MAX_RULE_QTY = 1_000_000_000.0
    }

    private suspend fun fetchActiveIngredients(householdId: HouseholdId): List<Ingredient> =
        ingredientsRef(householdId).get().documents.mapNotNull { it.toActiveIngredientOrNull() }

    private suspend fun fetchActiveBatches(
        householdId: HouseholdId,
        ingredientId: IngredientId,
    ): List<StockBatch> =
        batchesRef(householdId)
            .where { "ingredientId" equalTo ingredientId.value }
            .get()
            .documents
            .mapNotNull { it.toActiveBatchOrNull() }
            .sortedWith(compareBy(nullsLast()) { it.expiryDate })

    private suspend fun bestEffortDeletePhoto(householdId: HouseholdId, photoId: PhotoId) {
        try {
            val _ = photoStorage.deletePhoto(householdId, photoId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Blob may already be deleted or offline; don't block inventory mutation.
        }
    }

    private fun buildBatchCreateData(ingredientId: IngredientId, input: BatchInput): Map<String, Any> {
        val data = mutableMapOf<String, Any>(
            "ingredientId" to ingredientId.value,
            "zone" to input.zone.name,
            "remainingQty" to input.qty,
            "initialQty" to input.qty,
            "unit" to input.unit.name,
            "unitCostMinor" to input.unitCostMinor,
            "createdAt" to FieldValue.serverTimestamp,
            "updatedAt" to FieldValue.serverTimestamp,
        )
        input.expiryDate?.let { data["expiryDate"] = it.toString() }
        input.barcodePhotoId?.let { data["barcodePhotoId"] = it.value }
        input.expiryPhotoId?.let { data["expiryPhotoId"] = it.value }
        return data
    }

    private fun buildStockEventData(
        ingredientId: IngredientId,
        batchId: BatchId?,
        type: StockEventType,
        deltaQty: Double,
        unit: UnitType,
        unitCostMinor: Long,
        note: String?,
        createdBy: String,
    ): Map<String, Any> {
        val data = mutableMapOf<String, Any>(
            "ingredientId" to ingredientId.value,
            "type" to type.name,
            "deltaQty" to deltaQty,
            "unit" to unit.name,
            "unitCostMinor" to unitCostMinor.coerceAtLeast(0L),
            "createdBy" to createdBy,
            "createdAt" to FieldValue.serverTimestamp,
        )
        batchId?.let { data["batchId"] = it.value }
        note?.trim()?.takeIf { it.isNotEmpty() }?.let { data["note"] = truncateUtf8(it, 300) }
        return data
    }

    private fun countActiveBatches(batches: List<StockBatch>): Int =
        batches.count { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }

    private fun computeTotalBaseQty(batches: List<StockBatch>): Double =
        batches
            .filter { it.remainingQty > 0.0 && it.remainingQty.isFinite() }
            .sumOf { UnitConverter.toBase(Quantity(it.remainingQty, it.unit)) }
            .coerceAtLeast(0.0)

    private fun computeNearestExpiry(batches: List<StockBatch>): LocalDate? =
        batches
            .filter { it.remainingQty > 0.0 && it.expiryDate != null }
            .mapNotNull { it.expiryDate }
            .minOrNull()

    override suspend fun bulkLinkCanonicalIngredients(
        householdId: HouseholdId,
        links: Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>>,
    ): AppResult<Int> {
        if (auth.currentUser == null) {
            return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        }
        if (links.isEmpty()) return AppResult.Success(0)
        return runFirebaseCall {
            val active = fetchActiveIngredients(householdId)
            val activeById = active.associateBy { it.id }
            val claimedCanonicalIds = active.mapNotNull { it.canonicalIngredientId }.toMutableSet()
            val ops = mutableListOf<Pair<dev.gitlive.firebase.firestore.DocumentReference, Map<String, Any?>?>>()
            for ((ingId, target) in links) {
                val (cid, form) = target
                val ing = activeById[ingId] ?: continue
                if (ing.canonicalIngredientId != null) continue
                if (!claimedCanonicalIds.add(cid)) continue
                ops.add(
                    ingredientsRef(householdId).document(ingId.value) to mapOf(
                        "canonicalIngredientId" to cid.value,
                        "form" to form.name,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
            }
            if (ops.isNotEmpty()) {
                commitChunked(ops)
            }
            ops.size
        }
    }

    private fun DocumentSnapshot.toActiveIngredientOrNull(): Ingredient? {
        if (!exists) return null
        if (getOrNull<Timestamp>("deletedAt") != null) return null
        val name = getOrNull<String>("name")?.takeIf { it.isNotBlank() } ?: return null
        val zone = getOrNull<String>("defaultZone")
            ?.let { raw -> StorageZone.entries.firstOrNull { it.name == raw } }
            ?: StorageZone.FRIDGE
        val category = getOrNull<String>("category")
            ?.let { raw -> IngredientCategory.entries.firstOrNull { it.name == raw } }
            ?: IngredientCategory.OTHER
        val canonicalId = getOrNull<String>("canonicalIngredientId")
            ?.takeIf { it.isNotBlank() }
            ?.let(::CanonicalIngredientId)
        val form = getOrNull<String>("form")
            ?.let { raw -> IngredientForm.entries.firstOrNull { it.name == raw } }
            ?: IngredientForm.OTHER
        val mode = getOrNull<String>("trackingMode")
            ?.let { raw -> TrackingMode.entries.firstOrNull { it.name == raw } }
            ?: TrackingMode.EXACT
        val baseUnit = parseUnitType(getOrNull<String>("baseUnit")) ?: UnitType.GRAM
        val stapleLevel = getOrNull<String>("stapleLevel")
            ?.let { raw -> StapleLevel.entries.firstOrNull { it.name == raw } }
        val cachedTotal = getOrNull<Double>("cachedTotalQty")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val activeBatchCount = getOrNull<Long>("activeBatchCount")?.toInt()?.coerceAtLeast(0) ?: 0
        val lowThreshold = getOrNull<Double>("lowStockThreshold")?.takeIf { it.isFinite() && it >= 0.0 }
        val nearestExpiry = parseOptionalDate(this, "nearestExpiry")
        val packQty = getOrNull<Double>("usualPackQty")?.takeIf { it.isFinite() && it > 0.0 }
        val packUnit = parseUnitType(getOrNull<String>("usualPackUnit"))
        val bestStoreId = getOrNull<String>("bestKnownStoreId")?.takeIf { it.isNotBlank() }?.let(::StoreId)
        val bestPrice = getOrNull<Long>("bestKnownUnitPriceMinor")?.takeIf { it >= 0L }
        val latestPrice = getOrNull<Long>("latestUnitPriceMinor")?.takeIf { it >= 0L }
        val lastPurchasedAt = getOrNull<Timestamp>("lastPurchasedAt")?.let {
            it.seconds * 1000L + (it.nanoseconds / 1_000_000L)
        }
        val nutrition = try {
            getOrNull<FirestoreNutritionMetrics>("nutritionPer100Unit")?.toModel()
        } catch (_: Exception) {
            null
        }
        val needsRecon = getOrNull<Boolean>("needsReconciliation") ?: false

        return Ingredient(
            id = IngredientId(id),
            name = name,
            defaultZone = zone,
            trackingMode = mode,
            baseUnit = baseUnit.baseUnit,
            category = category,
            canonicalIngredientId = canonicalId,
            form = form,
            cachedTotalQty = cachedTotal,
            activeBatchCount = activeBatchCount,
            stapleLevel = stapleLevel,
            lowStockThreshold = lowThreshold,
            nearestExpiry = nearestExpiry,
            bestKnownStoreId = bestStoreId,
            bestKnownUnitPriceMinor = bestPrice,
            latestUnitPriceMinor = latestPrice,
            lastPurchasedAtEpochMillis = lastPurchasedAt,
            usualPackQty = packQty,
            usualPackUnit = packUnit,
            nutritionPer100Unit = nutrition,
            needsReconciliation = needsRecon,
        )
    }

    private fun DocumentSnapshot.toActiveBatchOrNull(): StockBatch? {
        if (!exists) return null
        if (getOrNull<Timestamp>("deletedAt") != null) return null
        return toBatchIgnoringDeletedOrNull()
    }

    private fun DocumentSnapshot.toBatchIgnoringDeletedOrNull(): StockBatch? {
        if (!exists) return null
        val ingIdRaw = getOrNull<String>("ingredientId")?.takeIf { it.isNotBlank() } ?: return null
        val zone = getOrNull<String>("zone")
            ?.let { raw -> StorageZone.entries.firstOrNull { it.name == raw } }
            ?: StorageZone.FRIDGE
        val remaining = getOrNull<Double>("remainingQty")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val unit = parseUnitType(getOrNull<String>("unit")) ?: UnitType.GRAM
        val expiry = parseOptionalDate(this, "expiryDate")
        val cost = getOrNull<Long>("unitCostMinor")?.takeIf { it >= 0L } ?: 0L
        val purchaseId = getOrNull<String>("purchaseId")?.takeIf { it.isNotBlank() }?.let(::PurchaseId)
        val barcodeId = getOrNull<String>("barcodePhotoId")?.takeIf { it.isNotBlank() }?.let(::PhotoId)
        val expiryPhotoId = getOrNull<String>("expiryPhotoId")?.takeIf { it.isNotBlank() }?.let(::PhotoId)

        return StockBatch(
            id = BatchId(id),
            ingredientId = IngredientId(ingIdRaw),
            zone = zone,
            remainingQty = remaining,
            unit = unit,
            expiryDate = expiry,
            unitCostMinor = cost,
            purchaseId = purchaseId,
            barcodePhotoId = barcodeId,
            expiryPhotoId = expiryPhotoId,
        )
    }

    private fun parseUnitType(raw: String?): UnitType? =
        raw?.let { r -> UnitType.entries.firstOrNull { it.name == r || it.label.equals(r, ignoreCase = true) } }

    private fun parseOptionalDate(snapshot: DocumentSnapshot, field: String): LocalDate? {
        val raw = try {
            snapshot.getOrNull<String>(field)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            LocalDate.parse(raw.take(10))
        } catch (_: Exception) {
            null
        }
    }
}
