package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.ComputePriceSummaryUseCase
import id.aktiadi.semi.core.domain.CreateStoreInput
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.LogPurchaseInput
import id.aktiadi.semi.core.domain.LogPurchaseLineInput
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.PriceHistoryId
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.PurchaseLineItem
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
internal data class FirestorePurchaseLineItem(
    val ingredientId: String = "",
    val ingredientName: String = "",
    val totalPriceMinor: Long = 0L,
    val quantity: Double = 0.0,
    val unit: String = "",
    val packQty: Double? = null,
    val packCount: Int? = null,
    val unitCostMinor: Long = 0L,
    val zone: String? = null,
    val expiryDate: String? = null,
    val splitBatches: Boolean = false,
    val barcodePhotoId: String? = null,
    val expiryPhotoId: String? = null,
)

private class PurchaseValidationException(val error: AppError.Validation) : Exception(error.message)

private sealed interface BatchOp {
    data class SetDoc(val ref: DocumentReference, val data: Map<String, Any>) : BatchOp
    data class UpdateDoc(val ref: DocumentReference, val data: Map<String, Any?>) : BatchOp
    data class DeleteDoc(val ref: DocumentReference) : BatchOp
}

private suspend fun <T> runPurchaseCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: PurchaseValidationException) {
    AppResult.Failure(e.error)
} catch (e: Exception) {
    AppResult.Failure(e.toAppError())
}

class FirestorePurchaseRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val computePriceSummary: ComputePriceSummaryUseCase = ComputePriceSummaryUseCase(),
) : PurchaseRepository {

    override fun observeStores(householdId: HouseholdId): Flow<List<Store>> =
        storesRef(householdId)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActiveStoreOrNull() }
                    .sortedBy { it.name.lowercase() }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override suspend fun createStore(
        householdId: HouseholdId,
        input: CreateStoreInput,
    ): AppResult<Store> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val cleanName = input.name.trim()
        val cleanAddress = input.address?.trim()?.takeIf { it.isNotEmpty() }
        PurchaseValidation.validateStoreName(cleanName)?.let { return AppResult.Failure(it) }
        PurchaseValidation.validateStoreAddress(cleanAddress)?.let { return AppResult.Failure(it) }

        return runPurchaseCall {
            val existingNames = storesRef(householdId).get().documents
                .mapNotNull { it.toActiveStoreOrNull()?.name }
                .toSet()
            PurchaseValidation.validateStoreName(cleanName, existingNames)?.let {
                throw PurchaseValidationException(it)
            }
            val ref = storesRef(householdId).document
            val data = mutableMapOf<String, Any>(
                "name" to cleanName,
                "createdAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            cleanAddress?.let { data["address"] = it }
            ref.set(data)
            Store(id = StoreId(ref.id), name = cleanName, address = cleanAddress)
        }
    }

    override fun observePurchases(householdId: HouseholdId): Flow<List<Purchase>> =
        purchasesRef(householdId)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActivePurchaseOrNull() }
                    .sortedByDescending { it.purchasedAtEpochMillis }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observePurchase(householdId: HouseholdId, purchaseId: PurchaseId): Flow<Purchase?> =
        purchasesRef(householdId)
            .document(purchaseId.value)
            .snapshots
            .map { it.toActivePurchaseOrNull() }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(null)
            }

    override fun observePriceHistory(
        householdId: HouseholdId,
        ingredientId: IngredientId,
    ): Flow<List<PriceHistoryEntry>> =
        priceHistoryRef(householdId)
            .where { "ingredientId" equalTo ingredientId.value }
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toPriceHistoryOrNull() }
                    .sortedWith(
                        compareByDescending<PriceHistoryEntry> { it.purchasedAtEpochMillis }
                            .thenByDescending { it.id.value },
                    )
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override suspend fun logPurchase(
        householdId: HouseholdId,
        input: LogPurchaseInput,
    ): AppResult<Purchase> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        PurchaseValidation.validatePurchaseLines(input.lineItems)?.let { return AppResult.Failure(it) }
        PurchaseValidation.validateReceiptPhotos(input.receiptPhotoIds)?.let { return AppResult.Failure(it) }
        val cleanStoreName = input.storeName.trim()
        if (cleanStoreName.isNotEmpty()) {
            PurchaseValidation.validateStoreName(cleanStoreName)?.let { return AppResult.Failure(it) }
        }
        val currencyCode = input.currencyCode.trim().uppercase()
        if (!Regex("^[A-Z]{3}$").matches(currencyCode)) {
            return AppResult.Failure(AppError.Validation("Invalid currency code.", field = "currencyCode"))
        }
        val cleanStoreId = input.storeId?.value?.takeIf { it.isNotBlank() }?.let(::StoreId)

        return runPurchaseCall {
            val purchasedAtTs = epochMillisToTimestamp(input.purchasedAtEpochMillis)
            val distinctIngIds = input.lineItems.map { it.ingredientId }.distinct()

            val ingSnapshots = mutableMapOf<IngredientId, IngredientMeta>()
            val existingBatchesByIng = mutableMapOf<IngredientId, List<StockBatch>>()
            val existingHistoryByIng = mutableMapOf<IngredientId, List<PriceHistoryEntry>>()

            for (ingId in distinctIngIds) {
                val snap = ingredientsRef(householdId).document(ingId.value).get()
                val meta = snap.toIngredientMetaOrNull()
                    ?: throw PurchaseValidationException(
                        AppError.Validation("One of the selected ingredients no longer exists.", field = "lineItems"),
                    )
                ingSnapshots[ingId] = meta
                existingBatchesByIng[ingId] = fetchActiveBatches(householdId, ingId)
                existingHistoryByIng[ingId] = fetchPriceHistory(householdId, ingId)
            }

            // Validate unit compatibility against each ingredient's baseUnit.
            for (line in input.lineItems) {
                val meta = ingSnapshots[line.ingredientId]!!
                InventoryValidation.validateUnitCompatible(line.unit, meta.baseUnit)?.let {
                    throw PurchaseValidationException(it)
                }
            }

            val purchaseRef = purchasesRef(householdId).document
            val purchaseId = PurchaseId(purchaseRef.id)
            val ops = mutableListOf<BatchOp>()

            val serializedLines = mutableListOf<Map<String, Any>>()
            val modelLines = mutableListOf<PurchaseLineItem>()
            val addedBatchesByIng = mutableMapOf<IngredientId, MutableList<StockBatch>>()
            val addedHistoryByIng = mutableMapOf<IngredientId, MutableList<PriceHistoryEntry>>()
            val lastPackByIng = mutableMapOf<IngredientId, Pair<Double, UnitType>>()
            var totalPurchaseMinor = 0L

            for (line in input.lineItems) {
                val meta = ingSnapshots[line.ingredientId]!!
                val totalQty = line.packQty * line.packCount
                val totalBaseQty = UnitConverter.toBase(Quantity(totalQty, line.unit))
                val unitPriceMinor = UnitPriceCalculator.computeUnitPriceMinor(
                    totalPriceMinor = line.totalPriceMinor,
                    totalBaseQty = totalBaseQty,
                    family = line.unit.family,
                )
                val zone = line.zone ?: meta.defaultZone
                totalPurchaseMinor = saturatingAdd(totalPurchaseMinor, line.totalPriceMinor)
                val displayName = line.ingredientName.trim().ifEmpty { meta.name }

                val isSplit = (line.splitBatches || meta.trackingMode == TrackingMode.LEVEL) && line.packCount > 1
                modelLines.add(
                    PurchaseLineItem(
                        ingredientId = line.ingredientId,
                        totalPriceMinor = line.totalPriceMinor,
                        quantity = totalQty,
                        unit = line.unit,
                        packCount = line.packCount,
                        unitCostMinor = unitPriceMinor,
                        ingredientName = displayName,
                        packQty = line.packQty,
                        expiryDate = line.expiryDate,
                        zone = zone,
                        splitBatches = isSplit,
                        barcodePhotoId = line.barcodePhotoId,
                        expiryPhotoId = line.expiryPhotoId,
                    ),
                )

                val lineMap = mutableMapOf<String, Any>(
                    "ingredientId" to line.ingredientId.value,
                    "ingredientName" to displayName,
                    "totalPriceMinor" to line.totalPriceMinor,
                    "quantity" to totalQty,
                    "unit" to line.unit.name,
                    "packQty" to line.packQty,
                    "packCount" to line.packCount,
                    "unitCostMinor" to unitPriceMinor,
                    "zone" to zone.name,
                    "splitBatches" to isSplit,
                )
                line.expiryDate?.let { lineMap["expiryDate"] = it.toString() }
                line.barcodePhotoId?.let { lineMap["barcodePhotoId"] = it.value }
                line.expiryPhotoId?.let { lineMap["expiryPhotoId"] = it.value }
                serializedLines.add(lineMap)

                // Create combined or separate batches (LEVEL staples always store one batch per pack as backup containers).
                val batchCount = if (isSplit) line.packCount else 1
                val perBatchQty = if (batchCount == 1) totalQty else line.packQty
                var firstBatchId: BatchId? = null
                repeat(batchCount) {
                    val bRef = batchesRef(householdId).document
                    val bId = BatchId(bRef.id)
                    if (firstBatchId == null) firstBatchId = bId
                    val batchData = mutableMapOf<String, Any>(
                        "ingredientId" to line.ingredientId.value,
                        "zone" to zone.name,
                        "remainingQty" to perBatchQty,
                        "initialQty" to perBatchQty,
                        "unit" to line.unit.name,
                        "unitCostMinor" to unitPriceMinor,
                        "purchaseId" to purchaseId.value,
                        "createdAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    )
                    line.expiryDate?.let { batchData["expiryDate"] = it.toString() }
                    line.barcodePhotoId?.let { batchData["barcodePhotoId"] = it.value }
                    line.expiryPhotoId?.let { batchData["expiryPhotoId"] = it.value }
                    ops.add(BatchOp.SetDoc(bRef, batchData))
                    addedBatchesByIng.getOrPut(line.ingredientId) { mutableListOf() }.add(
                        StockBatch(
                            id = bId,
                            ingredientId = line.ingredientId,
                            zone = zone,
                            remainingQty = perBatchQty,
                            unit = line.unit,
                            expiryDate = line.expiryDate,
                            unitCostMinor = unitPriceMinor,
                            barcodePhotoId = line.barcodePhotoId,
                            expiryPhotoId = line.expiryPhotoId,
                            purchaseId = purchaseId,
                        ),
                    )
                }

                // Append +BUY stock event
                val eventRef = eventsRef(householdId).document
                val eventData = mutableMapOf<String, Any>(
                    "ingredientId" to line.ingredientId.value,
                    "type" to StockEventType.BUY.name,
                    "deltaQty" to totalBaseQty,
                    "unit" to meta.baseUnit.name,
                    "unitCostMinor" to unitPriceMinor,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp,
                )
                firstBatchId?.let { eventData["batchId"] = it.value }
                if (cleanStoreName.isNotEmpty()) {
                    eventData["note"] = "Bought at ${cleanStoreName.take(280)}"
                }
                ops.add(BatchOp.SetDoc(eventRef, eventData))

                // Record priceHistory entry
                val phRef = priceHistoryRef(householdId).document
                val phData = mutableMapOf<String, Any>(
                    "ingredientId" to line.ingredientId.value,
                    "purchaseId" to purchaseId.value,
                    "unitPriceMinor" to unitPriceMinor,
                    "packQty" to line.packQty,
                    "unit" to line.unit.name,
                    "purchasedAt" to purchasedAtTs,
                    "createdAt" to FieldValue.serverTimestamp,
                )
                input.storeId?.value?.takeIf { it.isNotBlank() }?.let { phData["storeId"] = it }
                ops.add(BatchOp.SetDoc(phRef, phData))

                addedHistoryByIng.getOrPut(line.ingredientId) { mutableListOf() }.add(
                    PriceHistoryEntry(
                        id = PriceHistoryId(phRef.id),
                        ingredientId = line.ingredientId,
                        storeId = cleanStoreId,
                        purchaseId = purchaseId,
                        unitPriceMinor = unitPriceMinor,
                        packQty = line.packQty,
                        unit = line.unit,
                        purchasedAtEpochMillis = input.purchasedAtEpochMillis,
                    ),
                )
                lastPackByIng[line.ingredientId] = line.packQty to line.unit
            }

            // Build purchase document
            val purchaseData = mutableMapOf<String, Any>(
                "purchasedAt" to purchasedAtTs,
                "totalMinor" to totalPurchaseMinor,
                "currencyCode" to currencyCode,
                "lineItems" to serializedLines,
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            cleanStoreId?.let { purchaseData["storeId"] = it.value }
            if (cleanStoreName.isNotEmpty()) purchaseData["storeName"] = cleanStoreName
            if (input.receiptPhotoIds.isNotEmpty()) {
                purchaseData["receiptPhotoIds"] = input.receiptPhotoIds.map { it.value }
            }
            ops.add(0, BatchOp.SetDoc(purchaseRef, purchaseData))

            // Update each affected ingredient
            for (ingId in distinctIngIds) {
                val meta = ingSnapshots[ingId]!!
                val allBatches = existingBatchesByIng[ingId].orEmpty() + addedBatchesByIng[ingId].orEmpty()
                val newTotalBase = computeTotalBaseQty(allBatches)
                val newNearestExpiry = computeNearestExpiry(allBatches)
                val allHistory = existingHistoryByIng[ingId].orEmpty() + addedHistoryByIng[ingId].orEmpty()
                val summary = computePriceSummary(allHistory)

                val updateData = mutableMapOf<String, Any?>(
                    "cachedTotalQty" to newTotalBase,
                    "activeBatchCount" to countActiveBatches(allBatches),
                    "nearestExpiry" to (newNearestExpiry?.toString() ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                    "bestKnownStoreId" to (summary.bestKnownStoreId?.value ?: FieldValue.delete),
                    "bestKnownUnitPriceMinor" to (summary.bestKnownUnitPriceMinor ?: FieldValue.delete),
                    "latestUnitPriceMinor" to (summary.latestUnitPriceMinor ?: FieldValue.delete),
                    "lastPurchasedAt" to (summary.lastPurchasedAtEpochMillis?.let(::epochMillisToTimestamp) ?: FieldValue.delete),
                )
                val existingForIng = existingBatchesByIng[ingId].orEmpty()
                if (meta.trackingMode == TrackingMode.LEVEL &&
                    (countActiveBatches(existingForIng) == 0 || meta.stapleLevel == null || meta.stapleLevel == StapleLevel.OUT)
                ) {
                    updateData["stapleLevel"] = StapleLevel.FULL.name
                }
                lastPackByIng[ingId]?.let { (pQty, pUnit) ->
                    updateData["usualPackQty"] = pQty
                    updateData["usualPackUnit"] = pUnit.name
                }
                ops.add(BatchOp.UpdateDoc(ingredientsRef(householdId).document(ingId.value), updateData))
            }

            if (ops.size > PurchaseValidation.MAX_ATOMIC_BATCH_OPS) {
                throw PurchaseValidationException(
                    AppError.Validation(
                        "Too many containers in a single purchase. Split into two trips and try again.",
                        field = "lineItems",
                    ),
                )
            }
            // Single atomic WriteBatch guaranteed by PurchaseValidation.MAX_ATOMIC_BATCH_OPS (<= 450).
            commitOpsAtomic(ops)

            Purchase(
                id = purchaseId,
                storeId = cleanStoreId,
                storeName = cleanStoreName,
                purchasedAtEpochMillis = input.purchasedAtEpochMillis,
                totalMinor = totalPurchaseMinor,
                currencyCode = currencyCode,
                lineItems = modelLines,
                receiptPhotoIds = input.receiptPhotoIds,
                createdBy = UserId(uid),
            )
        }
    }

    override suspend fun updatePurchase(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        input: LogPurchaseInput,
        syncLinkedBatches: Boolean,
    ): AppResult<Purchase> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        PurchaseValidation.validatePurchaseLines(input.lineItems)?.let { return AppResult.Failure(it) }
        PurchaseValidation.validateReceiptPhotos(input.receiptPhotoIds)?.let { return AppResult.Failure(it) }
        val cleanStoreName = input.storeName.trim()
        if (cleanStoreName.isNotEmpty()) {
            PurchaseValidation.validateStoreName(cleanStoreName)?.let { return AppResult.Failure(it) }
        }
        val currencyCode = input.currencyCode.trim().uppercase()
        if (!Regex("^[A-Z]{3}$").matches(currencyCode)) {
            return AppResult.Failure(AppError.Validation("Invalid currency code.", field = "currencyCode"))
        }
        val cleanStoreId = input.storeId?.value?.takeIf { it.isNotBlank() }?.let(::StoreId)

        return runPurchaseCall {
            val purchasedAtTs = epochMillisToTimestamp(input.purchasedAtEpochMillis)
            val purchaseRef = purchasesRef(householdId).document(purchaseId.value)
            val oldPurchase = purchaseRef.get().toActivePurchaseOrNull()
                ?: throw IllegalStateException("NOT_FOUND: purchase ${purchaseId.value}")

            val linkedPriceDocs = priceHistoryRef(householdId)
                .where { "purchaseId" equalTo purchaseId.value }
                .get()
                .documents
            val linkedPriceIds = linkedPriceDocs.map { it.id }.toSet()

            val activeLinkedBatches = if (syncLinkedBatches) {
                batchesRef(householdId)
                    .where { "purchaseId" equalTo purchaseId.value }
                    .get()
                    .documents
                    .mapNotNull { it.toActiveBatchOrNull() }
            } else {
                emptyList()
            }
            val removedBatchIds = activeLinkedBatches.map { it.id }.toSet()

            val newIngIds = input.lineItems.map { it.ingredientId }.distinct()
            val newIngIdSet = newIngIds.toSet()
            val affectedIngIds = buildSet {
                oldPurchase.lineItems.forEach { add(it.ingredientId) }
                linkedPriceDocs.mapNotNull { it.toPriceHistoryOrNull()?.ingredientId }.forEach { add(it) }
                activeLinkedBatches.forEach { add(it.ingredientId) }
                addAll(newIngIds)
            }

            val ingSnapshots = mutableMapOf<IngredientId, IngredientMeta>()
            val existingBatchesByIng = mutableMapOf<IngredientId, List<StockBatch>>()
            val existingHistoryByIng = mutableMapOf<IngredientId, List<PriceHistoryEntry>>()
            for (ingId in affectedIngIds) {
                val snap = ingredientsRef(householdId).document(ingId.value).get()
                val meta = snap.toIngredientMetaOrNull()
                if (meta == null) {
                    if (syncLinkedBatches && ingId in newIngIdSet) {
                        throw PurchaseValidationException(
                            AppError.Validation(
                                "One of the selected ingredients no longer exists. Remove it or uncheck 'Update linked fridge stock batches'.",
                                field = "lineItems",
                            ),
                        )
                    }
                    continue
                }
                ingSnapshots[ingId] = meta
                existingHistoryByIng[ingId] = fetchPriceHistory(householdId, ingId)
                    .filterNot { it.id.value in linkedPriceIds }
                if (syncLinkedBatches) {
                    existingBatchesByIng[ingId] = fetchActiveBatches(householdId, ingId)
                }
            }

            for (line in input.lineItems) {
                val meta = ingSnapshots[line.ingredientId] ?: continue
                InventoryValidation.validateUnitCompatible(line.unit, meta.baseUnit)?.let {
                    throw PurchaseValidationException(it)
                }
            }

            val ops = mutableListOf<BatchOp>()
            for (doc in linkedPriceDocs) {
                ops.add(BatchOp.DeleteDoc(doc.reference))
            }
            if (syncLinkedBatches) {
                appendSoftDeleteBatchesOps(householdId, uid, activeLinkedBatches, "Purchase edited", ops)
            }

            val serializedLines = mutableListOf<Map<String, Any>>()
            val modelLines = mutableListOf<PurchaseLineItem>()
            val addedBatchesByIng = mutableMapOf<IngredientId, MutableList<StockBatch>>()
            val addedHistoryByIng = mutableMapOf<IngredientId, MutableList<PriceHistoryEntry>>()
            val lastPackByIng = mutableMapOf<IngredientId, Pair<Double, UnitType>>()
            var totalPurchaseMinor = 0L

            for (line in input.lineItems) {
                val meta = ingSnapshots[line.ingredientId]
                val totalQty = line.packQty * line.packCount
                val totalBaseQty = UnitConverter.toBase(Quantity(totalQty, line.unit))
                val unitPriceMinor = UnitPriceCalculator.computeUnitPriceMinor(
                    totalPriceMinor = line.totalPriceMinor,
                    totalBaseQty = totalBaseQty,
                    family = line.unit.family,
                )
                val zone = line.zone ?: meta?.defaultZone ?: StorageZone.FRIDGE
                val displayName = line.ingredientName.trim().ifEmpty { meta?.name.orEmpty() }
                val isSplit = (line.splitBatches || meta?.trackingMode == TrackingMode.LEVEL) && line.packCount > 1
                totalPurchaseMinor = saturatingAdd(totalPurchaseMinor, line.totalPriceMinor)

                modelLines.add(
                    PurchaseLineItem(
                        ingredientId = line.ingredientId,
                        totalPriceMinor = line.totalPriceMinor,
                        quantity = totalQty,
                        unit = line.unit,
                        packCount = line.packCount,
                        unitCostMinor = unitPriceMinor,
                        ingredientName = displayName,
                        packQty = line.packQty,
                        expiryDate = line.expiryDate,
                        zone = zone,
                        splitBatches = isSplit,
                        barcodePhotoId = line.barcodePhotoId,
                        expiryPhotoId = line.expiryPhotoId,
                    ),
                )
                val lineMap = mutableMapOf<String, Any>(
                    "ingredientId" to line.ingredientId.value,
                    "ingredientName" to displayName,
                    "totalPriceMinor" to line.totalPriceMinor,
                    "quantity" to totalQty,
                    "unit" to line.unit.name,
                    "packQty" to line.packQty,
                    "packCount" to line.packCount,
                    "unitCostMinor" to unitPriceMinor,
                    "zone" to zone.name,
                    "splitBatches" to isSplit,
                )
                line.expiryDate?.let { lineMap["expiryDate"] = it.toString() }
                line.barcodePhotoId?.let { lineMap["barcodePhotoId"] = it.value }
                line.expiryPhotoId?.let { lineMap["expiryPhotoId"] = it.value }
                serializedLines.add(lineMap)

                if (syncLinkedBatches && meta != null) {
                    val created = appendLineBatchAndBuyOps(
                        householdId = householdId,
                        purchaseId = purchaseId,
                        uid = uid,
                        cleanStoreName = cleanStoreName,
                        line = line,
                        zone = zone,
                        meta = meta,
                        totalQty = totalQty,
                        totalBaseQty = totalBaseQty,
                        unitPriceMinor = unitPriceMinor,
                        ops = ops,
                    )
                    addedBatchesByIng.getOrPut(line.ingredientId) { mutableListOf() }.addAll(created)
                }

                val phRef = priceHistoryRef(householdId).document
                val phData = mutableMapOf<String, Any>(
                    "ingredientId" to line.ingredientId.value,
                    "purchaseId" to purchaseId.value,
                    "unitPriceMinor" to unitPriceMinor,
                    "packQty" to line.packQty,
                    "unit" to line.unit.name,
                    "purchasedAt" to purchasedAtTs,
                    "createdAt" to FieldValue.serverTimestamp,
                )
                cleanStoreId?.let { phData["storeId"] = it.value }
                ops.add(BatchOp.SetDoc(phRef, phData))
                addedHistoryByIng.getOrPut(line.ingredientId) { mutableListOf() }.add(
                    PriceHistoryEntry(
                        id = PriceHistoryId(phRef.id),
                        ingredientId = line.ingredientId,
                        storeId = cleanStoreId,
                        purchaseId = purchaseId,
                        unitPriceMinor = unitPriceMinor,
                        packQty = line.packQty,
                        unit = line.unit,
                        purchasedAtEpochMillis = input.purchasedAtEpochMillis,
                    ),
                )
                lastPackByIng[line.ingredientId] = line.packQty to line.unit
            }

            // Use UpdateDoc so immutable fields createdBy and createdAt remain unchanged.
            val purchaseUpdate = mutableMapOf<String, Any?>(
                "storeId" to (cleanStoreId?.value ?: FieldValue.delete),
                "storeName" to (cleanStoreName.ifEmpty { null } ?: FieldValue.delete),
                "purchasedAt" to purchasedAtTs,
                "totalMinor" to totalPurchaseMinor,
                "currencyCode" to currencyCode,
                "lineItems" to serializedLines,
                "receiptPhotoIds" to (input.receiptPhotoIds.map { it.value }.ifEmpty { null } ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            ops.add(0, BatchOp.UpdateDoc(purchaseRef, purchaseUpdate))

            val photoDeletes = collectObsoletePhotoDeletes(
                oldPurchase = oldPurchase,
                input = input,
                syncLinkedBatches = syncLinkedBatches,
                activeLinkedBatches = activeLinkedBatches,
                existingBatchesByIng = existingBatchesByIng,
                removedBatchIds = removedBatchIds,
            )
            for (photoId in photoDeletes) {
                ops.add(BatchOp.DeleteDoc(photoBlobsRef(householdId).document(photoId.value)))
            }

            for ((ingId, meta) in ingSnapshots) {
                val allHistory = existingHistoryByIng[ingId].orEmpty() + addedHistoryByIng[ingId].orEmpty()
                val summary = computePriceSummary(allHistory)
                val updateData = mutableMapOf<String, Any?>(
                    "bestKnownStoreId" to (summary.bestKnownStoreId?.value ?: FieldValue.delete),
                    "bestKnownUnitPriceMinor" to (summary.bestKnownUnitPriceMinor ?: FieldValue.delete),
                    "latestUnitPriceMinor" to (summary.latestUnitPriceMinor ?: FieldValue.delete),
                    "lastPurchasedAt" to (summary.lastPurchasedAtEpochMillis?.let(::epochMillisToTimestamp) ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                )
                if (syncLinkedBatches) {
                    val remaining = existingBatchesByIng[ingId].orEmpty().filterNot { it.id in removedBatchIds }
                    val nextBatches = remaining + addedBatchesByIng[ingId].orEmpty()
                    val nextCount = countActiveBatches(nextBatches)
                    updateData["cachedTotalQty"] = computeTotalBaseQty(nextBatches)
                    updateData["activeBatchCount"] = nextCount
                    updateData["nearestExpiry"] = computeNearestExpiry(nextBatches)?.toString() ?: FieldValue.delete
                    val wasInOldPurchase = oldPurchase.lineItems.any { it.ingredientId == ingId }
                    if (meta.trackingMode == TrackingMode.LEVEL) {
                        if (nextCount == 0) {
                            updateData["stapleLevel"] = StapleLevel.OUT.name
                        } else if (meta.stapleLevel == null ||
                            meta.stapleLevel == StapleLevel.OUT ||
                            (ingId in newIngIdSet && !wasInOldPurchase && countActiveBatches(remaining) == 0)
                        ) {
                            updateData["stapleLevel"] = StapleLevel.FULL.name
                        }
                    }
                    val lastPurchasedAt = summary.lastPurchasedAtEpochMillis
                    val isLatestPurchase = lastPurchasedAt == null ||
                        input.purchasedAtEpochMillis >= lastPurchasedAt
                    if (isLatestPurchase) {
                        lastPackByIng[ingId]?.let { (pQty, pUnit) ->
                            updateData["usualPackQty"] = pQty
                            updateData["usualPackUnit"] = pUnit.name
                        }
                    }
                }
                ops.add(BatchOp.UpdateDoc(ingredientsRef(householdId).document(ingId.value), updateData))
            }

            if (ops.size > PurchaseValidation.MAX_ATOMIC_BATCH_OPS) {
                throw PurchaseValidationException(
                    AppError.Validation(
                        "This edit makes too many stock updates at once. Uncheck 'Replace linked fridge stock batches' or disable separate batches and try again.",
                        field = "lineItems",
                    ),
                )
            }
            commitOpsAtomic(ops)

            Purchase(
                id = purchaseId,
                storeId = cleanStoreId,
                storeName = cleanStoreName,
                purchasedAtEpochMillis = input.purchasedAtEpochMillis,
                totalMinor = totalPurchaseMinor,
                currencyCode = currencyCode,
                lineItems = modelLines,
                receiptPhotoIds = input.receiptPhotoIds,
                linkedTxId = oldPurchase.linkedTxId,
                createdBy = oldPurchase.createdBy ?: UserId(uid),
            )
        }
    }

    private fun appendSoftDeleteBatchesOps(
        householdId: HouseholdId,
        uid: String,
        batches: List<StockBatch>,
        note: String,
        ops: MutableList<BatchOp>,
    ) {
        for (batch in batches) {
            ops.add(
                BatchOp.UpdateDoc(
                    batchesRef(householdId).document(batch.id.value),
                    mapOf<String, Any?>(
                        "remainingQty" to 0.0,
                        "deletedAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                ),
            )
            val remBase = UnitConverter.toBase(Quantity(batch.remainingQty, batch.unit))
            if (remBase <= 1e-9) continue
            ops.add(
                BatchOp.SetDoc(
                    eventsRef(householdId).document,
                    mapOf<String, Any>(
                        "ingredientId" to batch.ingredientId.value,
                        "batchId" to batch.id.value,
                        "type" to StockEventType.ADJUST.name,
                        "deltaQty" to -remBase,
                        "unit" to batch.unit.baseUnit.name,
                        "unitCostMinor" to batch.unitCostMinor.coerceAtLeast(0L),
                        "note" to note,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp,
                    ),
                ),
            )
        }
    }

    private fun appendLineBatchAndBuyOps(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        uid: String,
        cleanStoreName: String,
        line: LogPurchaseLineInput,
        zone: StorageZone,
        meta: IngredientMeta,
        totalQty: Double,
        totalBaseQty: Double,
        unitPriceMinor: Long,
        ops: MutableList<BatchOp>,
    ): List<StockBatch> {
        val batchCount = if ((line.splitBatches || meta.trackingMode == TrackingMode.LEVEL) && line.packCount > 1) {
            line.packCount
        } else {
            1
        }
        val perBatchQty = if (batchCount == 1) totalQty else line.packQty
        val created = mutableListOf<StockBatch>()
        repeat(batchCount) {
            val bRef = batchesRef(householdId).document
            val bId = BatchId(bRef.id)
            val batchData = mutableMapOf<String, Any>(
                "ingredientId" to line.ingredientId.value,
                "zone" to zone.name,
                "remainingQty" to perBatchQty,
                "initialQty" to perBatchQty,
                "unit" to line.unit.name,
                "unitCostMinor" to unitPriceMinor,
                "purchaseId" to purchaseId.value,
                "createdAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            line.expiryDate?.let { batchData["expiryDate"] = it.toString() }
            line.barcodePhotoId?.let { batchData["barcodePhotoId"] = it.value }
            line.expiryPhotoId?.let { batchData["expiryPhotoId"] = it.value }
            ops.add(BatchOp.SetDoc(bRef, batchData))
            created.add(
                StockBatch(
                    id = bId,
                    ingredientId = line.ingredientId,
                    zone = zone,
                    remainingQty = perBatchQty,
                    unit = line.unit,
                    expiryDate = line.expiryDate,
                    unitCostMinor = unitPriceMinor,
                    barcodePhotoId = line.barcodePhotoId,
                    expiryPhotoId = line.expiryPhotoId,
                    purchaseId = purchaseId,
                ),
            )
        }
        val eventData = mutableMapOf<String, Any>(
            "ingredientId" to line.ingredientId.value,
            "type" to StockEventType.BUY.name,
            "deltaQty" to totalBaseQty,
            "unit" to meta.baseUnit.name,
            "unitCostMinor" to unitPriceMinor,
            "createdBy" to uid,
            "createdAt" to FieldValue.serverTimestamp,
        )
        created.firstOrNull()?.let { eventData["batchId"] = it.id.value }
        if (cleanStoreName.isNotEmpty()) {
            eventData["note"] = "Bought at ${cleanStoreName.take(280)}"
        }
        ops.add(BatchOp.SetDoc(eventsRef(householdId).document, eventData))
        return created
    }

    private fun collectObsoletePhotoDeletes(
        oldPurchase: Purchase,
        input: LogPurchaseInput,
        syncLinkedBatches: Boolean,
        activeLinkedBatches: List<StockBatch>,
        existingBatchesByIng: Map<IngredientId, List<StockBatch>>,
        removedBatchIds: Set<BatchId>,
    ): Set<PhotoId> {
        val retainedPhotoIds = buildSet {
            addAll(input.receiptPhotoIds)
            input.lineItems.forEach { line ->
                line.barcodePhotoId?.let(::add)
                line.expiryPhotoId?.let(::add)
            }
        }
        val candidates = mutableSetOf<PhotoId>()
        oldPurchase.receiptPhotoIds.filterNot { it in retainedPhotoIds }.forEach { candidates.add(it) }
        if (syncLinkedBatches) {
            val remainingOtherBatches = existingBatchesByIng.values.flatten()
                .filterNot { it.id in removedBatchIds }
            val stillReferenced = buildSet {
                remainingOtherBatches.forEach { b ->
                    b.barcodePhotoId?.let(::add)
                    b.expiryPhotoId?.let(::add)
                }
            }
            activeLinkedBatches.forEach { b ->
                listOfNotNull(b.barcodePhotoId, b.expiryPhotoId)
                    .filterNot { it in retainedPhotoIds || it in stillReferenced }
                    .forEach { candidates.add(it) }
            }
        }
        return candidates
    }

    override suspend fun deletePurchase(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        removeLinkedBatches: Boolean,
    ): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))

        return runPurchaseCall {
            val purchaseRef = purchasesRef(householdId).document(purchaseId.value)
            val purchase = purchaseRef.get().toActivePurchaseOrNull()
                ?: throw IllegalStateException("NOT_FOUND: purchase ${purchaseId.value}")

            val linkedPriceDocs = priceHistoryRef(householdId)
                .where { "purchaseId" equalTo purchaseId.value }
                .get()
                .documents
            val linkedPriceIds = linkedPriceDocs.map { it.id }.toSet()

            val linkedBatchDocs = if (removeLinkedBatches) {
                batchesRef(householdId)
                    .where { "purchaseId" equalTo purchaseId.value }
                    .get()
                    .documents
            } else {
                emptyList()
            }
            val activeLinkedBatches = linkedBatchDocs.mapNotNull { it.toActiveBatchOrNull() }
            val removedBatchIds = activeLinkedBatches.map { it.id }.toSet()

            val affectedIngIds = buildSet {
                purchase.lineItems.forEach { add(it.ingredientId) }
                linkedPriceDocs.mapNotNull { it.toPriceHistoryOrNull()?.ingredientId }.forEach { add(it) }
                activeLinkedBatches.forEach { add(it.ingredientId) }
            }

            val ops = mutableListOf<BatchOp>()
            ops.add(
                BatchOp.UpdateDoc(
                    purchaseRef,
                    mapOf<String, Any?>(
                        "deletedAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                ),
            )

            val photoIdsToDelete = mutableSetOf<PhotoId>()
            photoIdsToDelete.addAll(purchase.receiptPhotoIds)

            // Delete linked priceHistory docs
            for (doc in linkedPriceDocs) {
                ops.add(BatchOp.DeleteDoc(doc.reference))
            }

            // Optionally soft-delete linked stockBatches and append -ADJUST events
            if (removeLinkedBatches) {
                for (batch in activeLinkedBatches) {
                    ops.add(
                        BatchOp.UpdateDoc(
                            batchesRef(householdId).document(batch.id.value),
                            mapOf<String, Any?>(
                                "remainingQty" to 0.0,
                                "deletedAt" to FieldValue.serverTimestamp,
                                "updatedAt" to FieldValue.serverTimestamp,
                            ),
                        ),
                    )
                    val remBase = UnitConverter.toBase(Quantity(batch.remainingQty, batch.unit))
                    if (remBase > 1e-9) {
                        ops.add(
                            BatchOp.SetDoc(
                                eventsRef(householdId).document,
                                mapOf<String, Any>(
                                    "ingredientId" to batch.ingredientId.value,
                                    "batchId" to batch.id.value,
                                    "type" to StockEventType.ADJUST.name,
                                    "deltaQty" to -remBase,
                                    "unit" to batch.unit.baseUnit.name,
                                    "unitCostMinor" to batch.unitCostMinor.coerceAtLeast(0L),
                                    "note" to "Purchase deleted",
                                    "createdBy" to uid,
                                    "createdAt" to FieldValue.serverTimestamp,
                                ),
                            ),
                        )
                    }
                    batch.barcodePhotoId?.let { photoIdsToDelete.add(it) }
                    batch.expiryPhotoId?.let { photoIdsToDelete.add(it) }
                }
            }

            // Delete receipt and linked batch photoBlobs atomically (deduplicated for split batches)
            for (photoId in photoIdsToDelete) {
                ops.add(BatchOp.DeleteDoc(photoBlobsRef(householdId).document(photoId.value)))
            }

            // Recompute price summary (and stock totals if batches were removed) on each affected ingredient
            for (ingId in affectedIngIds) {
                val ingRef = ingredientsRef(householdId).document(ingId.value)
                val ingSnap = ingRef.get()
                if (!ingSnap.exists || ingSnap.getOrNull<Timestamp>("deletedAt") != null) continue

                val remainingHistory = fetchPriceHistory(householdId, ingId)
                    .filterNot { it.id.value in linkedPriceIds }
                val summary = computePriceSummary(remainingHistory)

                val ingUpdate = mutableMapOf<String, Any?>(
                    "bestKnownStoreId" to (summary.bestKnownStoreId?.value ?: FieldValue.delete),
                    "bestKnownUnitPriceMinor" to (summary.bestKnownUnitPriceMinor ?: FieldValue.delete),
                    "latestUnitPriceMinor" to (summary.latestUnitPriceMinor ?: FieldValue.delete),
                    "lastPurchasedAt" to (summary.lastPurchasedAtEpochMillis?.let(::epochMillisToTimestamp) ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                )

                if (removeLinkedBatches) {
                    val remainingBatches = fetchActiveBatches(householdId, ingId)
                        .filterNot { it.id in removedBatchIds }
                    val remainingCount = countActiveBatches(remainingBatches)
                    ingUpdate["cachedTotalQty"] = computeTotalBaseQty(remainingBatches)
                    ingUpdate["activeBatchCount"] = remainingCount
                    ingUpdate["nearestExpiry"] = computeNearestExpiry(remainingBatches)?.toString() ?: FieldValue.delete
                    val mode = ingSnap.getOrNull<String>("trackingMode")
                    if (mode == TrackingMode.LEVEL.name && remainingCount == 0) {
                        ingUpdate["stapleLevel"] = StapleLevel.OUT.name
                    }
                }

                ops.add(BatchOp.UpdateDoc(ingRef, ingUpdate))
            }

            commitOpsChunked(ops)
        }
    }

    private suspend fun commitOpsAtomic(ops: List<BatchOp>) {
        val wb = firestore.batch()
        for (op in ops) {
            when (op) {
                is BatchOp.SetDoc -> wb.set(op.ref, op.data)
                is BatchOp.UpdateDoc -> wb.update(op.ref, op.data)
                is BatchOp.DeleteDoc -> wb.delete(op.ref)
            }
        }
        wb.commit()
    }

    private suspend fun commitOpsChunked(ops: List<BatchOp>, chunkSize: Int = 450) {
        for (chunk in ops.chunked(chunkSize)) {
            val wb = firestore.batch()
            for (op in chunk) {
                when (op) {
                    is BatchOp.SetDoc -> wb.set(op.ref, op.data)
                    is BatchOp.UpdateDoc -> wb.update(op.ref, op.data)
                    is BatchOp.DeleteDoc -> wb.delete(op.ref)
                }
            }
            wb.commit()
        }
    }

    private fun storesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("stores")

    private fun purchasesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("purchases")

    private fun priceHistoryRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("priceHistory")

    private fun ingredientsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("ingredients")

    private fun batchesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("stockBatches")

    private fun eventsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("stockEvents")

    private fun photoBlobsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("photoBlobs")

    private suspend fun fetchActiveBatches(householdId: HouseholdId, ingredientId: IngredientId): List<StockBatch> =
        batchesRef(householdId)
            .where { "ingredientId" equalTo ingredientId.value }
            .get()
            .documents
            .mapNotNull { it.toActiveBatchOrNull() }

    private suspend fun fetchPriceHistory(
        householdId: HouseholdId,
        ingredientId: IngredientId,
    ): List<PriceHistoryEntry> =
        priceHistoryRef(householdId)
            .where { "ingredientId" equalTo ingredientId.value }
            .get()
            .documents
            .mapNotNull { it.toPriceHistoryOrNull() }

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

    private fun DocumentSnapshot.toActiveStoreOrNull(): Store? {
        if (!exists || getOrNull<Timestamp>("deletedAt") != null) return null
        val name = getOrNull<String>("name")?.takeIf { it.isNotBlank() } ?: return null
        val address = getOrNull<String>("address")?.takeIf { it.isNotBlank() }
        return Store(id = StoreId(id), name = name, address = address)
    }

    private fun DocumentSnapshot.toActivePurchaseOrNull(): Purchase? {
        if (!exists || getOrNull<Timestamp>("deletedAt") != null) return null
        val purchasedAt = getOrNull<Timestamp>("purchasedAt")?.toEpochMillis() ?: return null
        val totalMinor = getOrNull<Long>("totalMinor")?.takeIf { it >= 0L } ?: 0L
        val storeId = getOrNull<String>("storeId")?.takeIf { it.isNotBlank() }?.let(::StoreId)
        val storeName = getOrNull<String>("storeName").orEmpty()
        val currencyCode = getOrNull<String>("currencyCode")?.takeIf { it.isNotBlank() }
        val receiptIds = try {
            getOrNull<List<String>>("receiptPhotoIds").orEmpty()
                .filter { it.isNotBlank() }
                .map(::PhotoId)
        } catch (_: Exception) {
            emptyList()
        }
        val rawLines = try {
            getOrNull<List<FirestorePurchaseLineItem>>("lineItems").orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val lines = rawLines.mapNotNull { it.toPurchaseLineItemOrNull() }
        val createdBy = getOrNull<String>("createdBy")?.takeIf { it.isNotBlank() }
            ?.let(::UserId)
        val linkedTxId = getOrNull<String>("linkedTxId")?.takeIf { it.isNotBlank() }

        return Purchase(
            id = PurchaseId(id),
            storeId = storeId,
            storeName = storeName,
            purchasedAtEpochMillis = purchasedAt,
            totalMinor = totalMinor,
            currencyCode = currencyCode,
            lineItems = lines,
            receiptPhotoIds = receiptIds,
            linkedTxId = linkedTxId,
            createdBy = createdBy,
        )
    }

    private fun FirestorePurchaseLineItem.toPurchaseLineItemOrNull(): PurchaseLineItem? {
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

    private fun DocumentSnapshot.toPriceHistoryOrNull(): PriceHistoryEntry? {
        if (!exists) return null
        val ingId = getOrNull<String>("ingredientId")?.takeIf { it.isNotBlank() } ?: return null
        val unitPrice = getOrNull<Long>("unitPriceMinor")?.takeIf { it >= 0L } ?: return null
        val purchasedAt = getOrNull<Timestamp>("purchasedAt")?.toEpochMillis() ?: return null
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

    private fun countActiveBatches(batches: List<StockBatch>): Int =
        batches.count { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }

    private data class IngredientMeta(
        val id: IngredientId,
        val name: String,
        val baseUnit: UnitType,
        val defaultZone: StorageZone,
        val trackingMode: TrackingMode,
        val stapleLevel: StapleLevel? = null,
    )

    private fun DocumentSnapshot.toIngredientMetaOrNull(): IngredientMeta? {
        if (!exists || getOrNull<Timestamp>("deletedAt") != null) return null
        val name = getOrNull<String>("name")?.takeIf { it.isNotBlank() } ?: return null
        val baseUnit = (parseUnitType(getOrNull<String>("baseUnit")) ?: UnitType.GRAM).baseUnit
        val zone = getOrNull<String>("defaultZone")
            ?.let { raw -> StorageZone.entries.firstOrNull { it.name == raw } }
            ?: StorageZone.FRIDGE
        val mode = getOrNull<String>("trackingMode")
            ?.let { raw -> TrackingMode.entries.firstOrNull { it.name == raw } }
            ?: TrackingMode.EXACT
        val level = getOrNull<String>("stapleLevel")
            ?.let { raw -> StapleLevel.entries.firstOrNull { it.name == raw } }
        return IngredientMeta(IngredientId(id), name, baseUnit, zone, mode, level)
    }

    private fun DocumentSnapshot.toActiveBatchOrNull(): StockBatch? {
        if (!exists || getOrNull<Timestamp>("deletedAt") != null) return null
        val ingId = getOrNull<String>("ingredientId")?.takeIf { it.isNotBlank() } ?: return null
        val zone = getOrNull<String>("zone")
            ?.let { raw -> StorageZone.entries.firstOrNull { it.name == raw } }
            ?: StorageZone.FRIDGE
        val remaining = getOrNull<Double>("remainingQty")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val unit = parseUnitType(getOrNull<String>("unit")) ?: UnitType.GRAM
        val expiry = try {
            getOrNull<String>("expiryDate")?.let { LocalDate.parse(it.take(10)) }
        } catch (_: Exception) {
            null
        }
        val cost = getOrNull<Long>("unitCostMinor")?.takeIf { it >= 0L } ?: 0L
        val purchaseId = getOrNull<String>("purchaseId")?.takeIf { it.isNotBlank() }?.let(::PurchaseId)
        val barcodeId = getOrNull<String>("barcodePhotoId")?.takeIf { it.isNotBlank() }?.let(::PhotoId)
        val expiryPhotoId = getOrNull<String>("expiryPhotoId")?.takeIf { it.isNotBlank() }?.let(::PhotoId)
        return StockBatch(
            id = BatchId(id),
            ingredientId = IngredientId(ingId),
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

    private fun Timestamp.toEpochMillis(): Long =
        seconds * 1000L + (nanoseconds / 1_000_000L)

    private fun epochMillisToTimestamp(epochMillis: Long): Timestamp {
        val rem = epochMillis % 1000L
        val seconds = if (rem < 0L) (epochMillis / 1000L) - 1L else epochMillis / 1000L
        val nanos = (if (rem < 0L) rem + 1000L else rem) * 1_000_000L
        return Timestamp(seconds, nanos.toInt())
    }

    private fun saturatingAdd(a: Long, b: Long): Long =
        if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
}
