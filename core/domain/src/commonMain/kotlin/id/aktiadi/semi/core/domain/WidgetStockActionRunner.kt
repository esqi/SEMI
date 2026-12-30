package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.WidgetStockSelector
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import id.aktiadi.semi.core.model.todayLocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate

interface WidgetSnapshotStore {
    val pinnedVersion: StateFlow<Long>
    fun getPinnedIds(householdId: HouseholdId): Set<IngredientId>
    fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId>
    fun loadSnapshot(): WidgetStockSnapshot?
    fun saveSnapshot(snapshot: WidgetStockSnapshot?)
    fun clearOnSignOut()
}

object NoOpWidgetSnapshotStore : WidgetSnapshotStore {
    private val version = MutableStateFlow(0L)
    override val pinnedVersion: StateFlow<Long> = version
    override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId> = emptySet()
    override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId> = emptySet()
    override fun loadSnapshot(): WidgetStockSnapshot? = null
    override fun saveSnapshot(snapshot: WidgetStockSnapshot?) = Unit
    override fun clearOnSignOut() = Unit
}

data class WidgetActionOutcome(
    val success: Boolean,
    val message: String,
    val snapshot: WidgetStockSnapshot? = null,
)

class WidgetStockActionRunner(
    private val authRepository: AuthRepository,
    private val householdRepository: HouseholdRepository,
    private val inventoryRepository: InventoryRepository,
    private val snapshotStore: WidgetSnapshotStore,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) {
    private val actionMutex = Mutex()

    suspend fun subtract(ingredientId: String, platform: String): WidgetActionOutcome = actionMutex.withLock {
        val uid = authRepository.currentUserId.first()
            ?: return@withLock WidgetActionOutcome(false, "Sign in to SEMI to update stock.")
        val snapshot = snapshotStore.loadSnapshot() ?: refreshFromFirestore(uid)
            ?: return@withLock WidgetActionOutcome(false, "Open SEMI to load your fridge.")
        if (!snapshot.canEdit) {
            return@withLock WidgetActionOutcome(false, "Viewers cannot edit stock.", snapshot)
        }
        val target = snapshot.items.firstOrNull { it.ingredientId == ingredientId }
            ?: return@withLock WidgetActionOutcome(false, "Item not found. Refresh widget.", snapshot)
        val optimisticPair = WidgetStockSelector.applyOptimisticSubtract(snapshot, ingredientId)
            ?: return@withLock WidgetActionOutcome(false, "${target.name} is already out.", snapshot)

        val (optimistic, action) = optimisticPair
        snapshotStore.saveSnapshot(optimistic)

        val hid = HouseholdId(action.householdId)
        val iid = IngredientId(action.ingredientId)
        val res = when (action.trackingMode) {
            TrackingMode.EXACT -> inventoryRepository.adjustStock(
                householdId = hid,
                ingredientId = iid,
                batchId = null,
                signedDeltaQty = -action.subtractedQty,
                unit = action.unit,
                eventType = StockEventType.ADJUST,
                note = "Widget -",
            )
            TrackingMode.LEVEL -> {
                val nextLevel = WidgetStockSelector.nextStapleStepDown(target.stapleLevel) ?: StapleLevel.OUT
                inventoryRepository.setStapleLevel(hid, iid, nextLevel)
            }
        }

        when (res) {
            is AppResult.Success -> {
                val finalSnapshot = if (action.trackingMode == TrackingMode.LEVEL && res.data is StapleLevelChangeResult) {
                    val change = res.data
                    val updatedItems = optimistic.items.map { item ->
                        if (item.ingredientId == action.ingredientId) {
                            item.copy(
                                stapleLevel = change.appliedLevel,
                                activeBatchCount = change.remainingBatchCount,
                                cachedTotalQty = change.remainingTotalBaseQty,
                                formattedQty = WidgetStockSelector.formatStockQty(
                                    TrackingMode.LEVEL,
                                    change.remainingTotalBaseQty,
                                    item.baseUnit,
                                    change.appliedLevel,
                                    change.remainingBatchCount,
                                ),
                                stepLabel = WidgetStockSelector.formatStepLabel(
                                    TrackingMode.LEVEL,
                                    item.baseUnit,
                                    change.appliedLevel,
                                    change.remainingBatchCount,
                                ),
                            )
                        } else {
                            item
                        }
                    }
                    val updatedSummary = if (change.openedNextBackup) {
                        if (change.remainingBatchCount <= 1) {
                            "${action.ingredientName} → Opened last backup"
                        } else {
                            "${action.ingredientName} → Opened backup (${change.remainingBatchCount - 1} left)"
                        }
                    } else {
                        action.summaryLabel
                    }
                    val updatedAction = action.copy(
                        summaryLabel = updatedSummary,
                        consumedBatchId = change.consumedBatchId?.value,
                    )
                    optimistic.copy(items = updatedItems, lastAction = updatedAction).also {
                        snapshotStore.saveSnapshot(it)
                    }
                } else {
                    optimistic
                }
                val finalSummary = finalSnapshot.lastAction?.summaryLabel ?: action.summaryLabel
                analyticsTracker.logEvent(
                    "widget_quick_subtract",
                    mapOf("platform" to platform, "mode" to action.trackingMode.name),
                )
                WidgetActionOutcome(true, "Updated $finalSummary", finalSnapshot)
            }
            is AppResult.Failure -> {
                snapshotStore.saveSnapshot(snapshot)
                errorReporter.reportIfUnexpected(res.error, "widget_quick_subtract")
                WidgetActionOutcome(false, res.error.message, snapshot)
            }
        }
    }

    suspend fun undoLast(platform: String): WidgetActionOutcome = actionMutex.withLock {
        authRepository.currentUserId.first()
            ?: return@withLock WidgetActionOutcome(false, "Sign in to SEMI to undo.")
        val snapshot = snapshotStore.loadSnapshot()
            ?: return@withLock WidgetActionOutcome(false, "Nothing to undo.")
        if (!snapshot.canEdit) {
            return@withLock WidgetActionOutcome(false, "Viewers cannot edit stock.", snapshot)
        }
        val undoPair = WidgetStockSelector.applyOptimisticUndo(snapshot)
            ?: return@withLock WidgetActionOutcome(false, "Nothing to undo.", snapshot)

        val (optimistic, action) = undoPair
        snapshotStore.saveSnapshot(optimistic)

        val hid = HouseholdId(action.householdId)
        val iid = IngredientId(action.ingredientId)
        val res = when (action.trackingMode) {
            TrackingMode.EXACT -> inventoryRepository.adjustStock(
                householdId = hid,
                ingredientId = iid,
                batchId = null,
                signedDeltaQty = action.subtractedQty,
                unit = action.unit,
                eventType = StockEventType.ADJUST,
                note = "Widget undo",
            )
            TrackingMode.LEVEL -> {
                val prev = action.previousStapleLevel ?: StapleLevel.FULL
                val consumedId = action.consumedBatchId?.takeIf { it.isNotBlank() }?.let(::BatchId)
                if (consumedId != null) {
                    inventoryRepository.restoreStapleContainer(hid, iid, consumedId, prev)
                } else {
                    inventoryRepository.setStapleLevel(hid, iid, prev)
                }
            }
        }

        when (res) {
            is AppResult.Success -> {
                analyticsTracker.logEvent("widget_quick_undo", mapOf("platform" to platform))
                WidgetActionOutcome(true, "Undid ${action.summaryLabel}", optimistic)
            }
            is AppResult.Failure -> {
                snapshotStore.saveSnapshot(snapshot)
                errorReporter.reportIfUnexpected(res.error, "widget_quick_undo")
                WidgetActionOutcome(false, res.error.message, snapshot)
            }
        }
    }

    suspend fun refreshFromFirestore(
        knownUserId: UserId? = null,
        preferredHouseholdId: HouseholdId? = null,
    ): WidgetStockSnapshot? {
        val uid = knownUserId ?: try {
            authRepository.currentUserId.first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } ?: return null

        return try {
            val homesRes = householdRepository.observeHouseholdsResult(uid).first()
            val homes = when (homesRes) {
                is AppResult.Success -> homesRes.data
                is AppResult.Failure -> return snapshotStore.loadSnapshot()
            }
            if (homes.isEmpty()) {
                snapshotStore.saveSnapshot(null)
                return null
            }
            val cached = snapshotStore.loadSnapshot()
            val targetId = preferredHouseholdId ?: cached?.householdId?.let(::HouseholdId)
            val active = homes.firstOrNull { it.id == targetId } ?: homes.first()
            val members = householdRepository.observeMembers(active.id).first()
            val role = members.firstOrNull { it.userId == uid }?.role
            val canEdit = role == MemberRole.OWNER || role == MemberRole.MEMBER
            val ingredients = inventoryRepository.observeIngredients(active.id).first()
            val pinnedIds = snapshotStore.getPinnedIds(active.id)
            val items = WidgetStockSelector.selectItems(ingredients, pinnedIds, todayProvider())
            val snapshot = WidgetStockSnapshot(
                householdId = active.id.value,
                householdName = active.name,
                canEdit = canEdit,
                items = items,
                lastAction = cached?.lastAction?.takeIf { it.householdId == active.id.value },
            )
            snapshotStore.saveSnapshot(snapshot)
            snapshot
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            snapshotStore.loadSnapshot()
        }
    }
}
