package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.WatchActionAck
import id.aktiadi.semi.core.model.WatchCommand
import id.aktiadi.semi.core.model.WatchCommandType
import id.aktiadi.semi.core.model.WatchSyncSelector
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import id.aktiadi.semi.core.model.WidgetStockSelector
import id.aktiadi.semi.core.model.todayLocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

interface WatchSnapshotStore {
    fun loadSnapshot(): WatchSyncSnapshot?
    fun saveSnapshot(snapshot: WatchSyncSnapshot?)
    fun clearOnSignOut()
}

object NoOpWatchSnapshotStore : WatchSnapshotStore {
    override fun loadSnapshot(): WatchSyncSnapshot? = null
    override fun saveSnapshot(snapshot: WatchSyncSnapshot?) = Unit
    override fun clearOnSignOut() = Unit
}

@OptIn(ExperimentalTime::class)
class WatchActionRunner(
    private val authRepository: AuthRepository,
    private val householdRepository: HouseholdRepository,
    private val inventoryRepository: InventoryRepository,
    private val shoppingListRepository: ShoppingListRepository,
    private val purchaseRepository: PurchaseRepository,
    private val widgetSnapshotStore: WidgetSnapshotStore,
    private val watchSnapshotStore: WatchSnapshotStore,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
    private val clockMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val actionMutex = Mutex()

    suspend fun handleCommand(command: WatchCommand, platform: String): WatchActionAck = actionMutex.withLock {
        val uid = try {
            authRepository.currentUserId.first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (uid == null) {
            watchSnapshotStore.clearOnSignOut()
            return@withLock WatchActionAck(
                requestId = command.requestId,
                success = false,
                message = "Sign in to SEMI on your phone.",
                snapshot = WatchSyncSnapshot(signedIn = false, updatedAtEpochMillis = clockMillis()),
            )
        }

        return@withLock when (command.type) {
            WatchCommandType.REQUEST_REFRESH -> handleRefresh(command.requestId, uid, platform)
            WatchCommandType.SUBTRACT_STOCK -> handleSubtract(command, uid, platform)
            WatchCommandType.UNDO_LAST_STOCK -> handleUndo(command.requestId, uid, platform)
            WatchCommandType.TOGGLE_SHOPPING_ITEM -> handleToggleShopping(command, uid, platform)
        }
    }

    private suspend fun handleRefresh(requestId: String, uid: UserId, platform: String): WatchActionAck {
        val refreshed = refreshFromFirestore(knownUserId = uid)
            ?: return WatchActionAck(
                requestId = requestId,
                success = false,
                message = "Open SEMI on your phone to set up a home.",
                snapshot = watchSnapshotStore.loadSnapshot(),
            )
        analyticsTracker.logEvent("watch_sync_refresh", mapOf("platform" to platform))
        return WatchActionAck(
            requestId = requestId,
            success = true,
            message = "Synced",
            snapshot = refreshed,
        )
    }

    private suspend fun handleSubtract(command: WatchCommand, uid: UserId, platform: String): WatchActionAck {
        val ingredientId = command.ingredientId?.takeIf { it.isNotBlank() }
            ?: return WatchActionAck(command.requestId, false, "Missing ingredient.", watchSnapshotStore.loadSnapshot())
        val snapshot = watchSnapshotStore.loadSnapshot()?.takeIf { it.signedIn }
            ?: refreshFromFirestore(knownUserId = uid)
            ?: return WatchActionAck(command.requestId, false, "Open SEMI to load your fridge.")
        if (!snapshot.canEdit) {
            return WatchActionAck(command.requestId, false, "Viewers cannot edit stock.", snapshot)
        }
        val target = snapshot.stockItems.firstOrNull { it.ingredientId == ingredientId }
            ?: return WatchActionAck(command.requestId, false, "Item not found. Refresh watch.", snapshot)
        val optimisticPair = WatchSyncSelector.applyOptimisticSubtract(snapshot, ingredientId)
            ?: return WatchActionAck(command.requestId, false, "${target.name} is already out.", snapshot)

        val (optimisticRaw, action) = optimisticPair
        val optimistic = optimisticRaw.copy(updatedAtEpochMillis = clockMillis())
        watchSnapshotStore.saveSnapshot(optimistic)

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
                note = "Watch -",
            )
            TrackingMode.LEVEL -> {
                val nextLevel = WidgetStockSelector.nextStapleStepDown(target.stapleLevel) ?: StapleLevel.OUT
                inventoryRepository.setStapleLevel(hid, iid, nextLevel)
            }
        }

        return when (res) {
            is AppResult.Success -> {
                val finalSnapshot = if (action.trackingMode == TrackingMode.LEVEL && res.data is StapleLevelChangeResult) {
                    val change = res.data
                    val updatedItems = optimistic.stockItems.map { item ->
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
                    optimistic.copy(
                        stockItems = updatedItems,
                        lastStockAction = updatedAction,
                        updatedAtEpochMillis = clockMillis(),
                    ).also { watchSnapshotStore.saveSnapshot(it) }
                } else {
                    optimistic
                }
                val finalSummary = finalSnapshot.lastStockAction?.summaryLabel ?: action.summaryLabel
                analyticsTracker.logEvent(
                    "watch_stock_subtract",
                    mapOf("platform" to platform, "mode" to action.trackingMode.name),
                )
                WatchActionAck(command.requestId, true, "Updated $finalSummary", finalSnapshot)
            }
            is AppResult.Failure -> {
                val rolledBack = snapshot.copy(updatedAtEpochMillis = clockMillis())
                watchSnapshotStore.saveSnapshot(rolledBack)
                errorReporter.reportIfUnexpected(res.error, "watch_stock_subtract")
                WatchActionAck(command.requestId, false, res.error.message, rolledBack)
            }
        }
    }

    private suspend fun handleUndo(requestId: String, uid: UserId, platform: String): WatchActionAck {
        val snapshot = watchSnapshotStore.loadSnapshot()?.takeIf { it.signedIn }
            ?: refreshFromFirestore(knownUserId = uid)
            ?: return WatchActionAck(requestId, false, "Nothing to undo.")
        if (!snapshot.canEdit) {
            return WatchActionAck(requestId, false, "Viewers cannot edit stock.", snapshot)
        }
        val undoPair = WatchSyncSelector.applyOptimisticUndo(snapshot)
            ?: return WatchActionAck(requestId, false, "Nothing to undo.", snapshot)

        val (optimisticRaw, action) = undoPair
        val optimistic = optimisticRaw.copy(updatedAtEpochMillis = clockMillis())
        watchSnapshotStore.saveSnapshot(optimistic)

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
                note = "Watch undo",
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

        return when (res) {
            is AppResult.Success -> {
                analyticsTracker.logEvent("watch_stock_undo", mapOf("platform" to platform))
                WatchActionAck(requestId, true, "Undid ${action.summaryLabel}", optimistic)
            }
            is AppResult.Failure -> {
                val rolledBack = snapshot.copy(updatedAtEpochMillis = clockMillis())
                watchSnapshotStore.saveSnapshot(rolledBack)
                errorReporter.reportIfUnexpected(res.error, "watch_stock_undo")
                WatchActionAck(requestId, false, res.error.message, rolledBack)
            }
        }
    }

    private suspend fun handleToggleShopping(command: WatchCommand, uid: UserId, platform: String): WatchActionAck {
        val itemId = command.itemId?.takeIf { it.isNotBlank() }
            ?: return WatchActionAck(command.requestId, false, "Missing shopping item.", watchSnapshotStore.loadSnapshot())
        val checked = command.checked
            ?: return WatchActionAck(command.requestId, false, "Missing checked state.", watchSnapshotStore.loadSnapshot())
        val snapshot = watchSnapshotStore.loadSnapshot()?.takeIf { it.signedIn }
            ?: refreshFromFirestore(knownUserId = uid)
            ?: return WatchActionAck(command.requestId, false, "Open SEMI to load your shopping list.")
        if (!snapshot.canEdit) {
            return WatchActionAck(command.requestId, false, "Viewers cannot edit shopping list.", snapshot)
        }
        val target = snapshot.shoppingItems.firstOrNull { it.itemId == itemId }
            ?: return WatchActionAck(command.requestId, false, "Item not found. Refresh watch.", snapshot)
        val optimistic = WatchSyncSelector.applyOptimisticToggleShopping(snapshot, itemId, checked)
            ?.copy(updatedAtEpochMillis = clockMillis())
            ?: return WatchActionAck(command.requestId, false, "Could not update item.", snapshot)

        watchSnapshotStore.saveSnapshot(optimistic)

        val res = shoppingListRepository.toggleChecked(
            householdId = HouseholdId(snapshot.householdId),
            itemId = ShoppingItemId(itemId),
            checked = checked,
        )
        return when (res) {
            is AppResult.Success -> {
                analyticsTracker.logEvent(
                    "watch_shopping_toggle",
                    mapOf("platform" to platform, "checked" to checked.toString()),
                )
                val verb = if (checked) "Checked" else "Unchecked"
                WatchActionAck(command.requestId, true, "$verb ${target.label}", optimistic)
            }
            is AppResult.Failure -> {
                val rolledBack = snapshot.copy(updatedAtEpochMillis = clockMillis())
                watchSnapshotStore.saveSnapshot(rolledBack)
                errorReporter.reportIfUnexpected(res.error, "watch_shopping_toggle")
                WatchActionAck(command.requestId, false, res.error.message, rolledBack)
            }
        }
    }

    suspend fun refreshFromFirestore(
        knownUserId: UserId? = null,
        preferredHouseholdId: HouseholdId? = null,
    ): WatchSyncSnapshot? {
        val uid = knownUserId ?: try {
            authRepository.currentUserId.first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } ?: return null

        return try {
            val outcome = withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
                val homesRes = householdRepository.observeHouseholdsResult(uid).first()
                val homes = when (homesRes) {
                    is AppResult.Success -> homesRes.data
                    is AppResult.Failure -> return@withTimeoutOrNull RefreshOutcome.Failed
                }
                if (homes.isEmpty()) return@withTimeoutOrNull RefreshOutcome.NoHouseholds
                val cached = watchSnapshotStore.loadSnapshot()
                val targetId = preferredHouseholdId ?: cached?.householdId?.takeIf { it.isNotBlank() }?.let(::HouseholdId)
                val active = homes.firstOrNull { it.id == targetId } ?: homes.first()
                val members = householdRepository.observeMembers(active.id).first()
                val role = members.firstOrNull { it.userId == uid }?.role
                val canEdit = role == MemberRole.OWNER || role == MemberRole.MEMBER
                val ingredients = inventoryRepository.observeIngredients(active.id).first()
                val shoppingItems = shoppingListRepository.observeItems(active.id).first()
                val stores = purchaseRepository.observeStores(active.id).first()
                val pinnedIds = widgetSnapshotStore.getPinnedIds(active.id)
                val snapshot = WatchSyncSelector.buildSnapshot(
                    household = active,
                    canEdit = canEdit,
                    ingredients = ingredients,
                    pinnedIds = pinnedIds,
                    shoppingItems = shoppingItems,
                    stores = stores,
                    previousSnapshot = cached,
                    today = todayProvider(),
                    updatedAtEpochMillis = clockMillis(),
                )
                RefreshOutcome.Loaded(snapshot)
            } ?: RefreshOutcome.TimedOut

            when (outcome) {
                is RefreshOutcome.Loaded -> {
                    watchSnapshotStore.saveSnapshot(outcome.snapshot)
                    outcome.snapshot
                }
                RefreshOutcome.NoHouseholds -> {
                    val emptyHome = WatchSyncSnapshot(
                        signedIn = true,
                        householdId = "",
                        householdName = "",
                        canEdit = false,
                        updatedAtEpochMillis = clockMillis(),
                    )
                    watchSnapshotStore.saveSnapshot(emptyHome)
                    emptyHome
                }
                RefreshOutcome.Failed, RefreshOutcome.TimedOut -> watchSnapshotStore.loadSnapshot()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            watchSnapshotStore.loadSnapshot()
        }
    }

    private sealed interface RefreshOutcome {
        data class Loaded(val snapshot: WatchSyncSnapshot) : RefreshOutcome
        data object NoHouseholds : RefreshOutcome
        data object Failed : RefreshOutcome
        data object TimedOut : RefreshOutcome
    }

    private companion object {
        const val REFRESH_TIMEOUT_MS = 8_000L
    }
}
