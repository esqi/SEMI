package id.aktiadi.semi.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import id.aktiadi.semi.core.model.WatchActionAck
import id.aktiadi.semi.core.model.WatchCommand
import id.aktiadi.semi.core.model.WatchCommandType
import id.aktiadi.semi.core.model.WatchShoppingItem
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncPaths
import id.aktiadi.semi.core.model.WatchSyncSelector
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class WearUiState(
    val snapshot: WatchSyncSnapshot? = null,
    val hideChecked: Boolean = false,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false,
) {
    val visibleShoppingItems: List<WatchShoppingItem>
        get() {
            val all = snapshot?.shoppingItems.orEmpty()
            return if (hideChecked) all.filterNot { it.checked } else all
        }

    val uncheckedCount: Int
        get() = snapshot?.shoppingItems?.count { !it.checked } ?: 0
}

object WearStateReducer {
    fun withSnapshot(state: WearUiState, snapshot: WatchSyncSnapshot?): WearUiState =
        state.copy(snapshot = snapshot)

    fun toggleHideChecked(state: WearUiState): WearUiState =
        state.copy(hideChecked = !state.hideChecked)

    fun applyOptimisticSubtract(state: WearUiState, ingredientId: String): Pair<WearUiState, WatchSyncSnapshot?> {
        val current = state.snapshot ?: return state to null
        val (next, _) = WatchSyncSelector.applyOptimisticSubtract(current, ingredientId) ?: return state to null
        return state.copy(snapshot = next, isSyncing = true, statusMessage = null, isError = false) to current
    }

    fun applyOptimisticUndo(state: WearUiState): Pair<WearUiState, WatchSyncSnapshot?> {
        val current = state.snapshot ?: return state to null
        val (next, _) = WatchSyncSelector.applyOptimisticUndo(current) ?: return state to null
        return state.copy(snapshot = next, isSyncing = true, statusMessage = null, isError = false) to current
    }

    fun applyOptimisticToggleShopping(
        state: WearUiState,
        itemId: String,
        checked: Boolean,
    ): Pair<WearUiState, WatchSyncSnapshot?> {
        val current = state.snapshot ?: return state to null
        val next = WatchSyncSelector.applyOptimisticToggleShopping(current, itemId, checked) ?: return state to null
        return state.copy(snapshot = next, isSyncing = true, statusMessage = null, isError = false) to current
    }

    fun applyAck(state: WearUiState, ack: WatchActionAck, rollback: WatchSyncSnapshot?): WearUiState = state.copy(
        snapshot = ack.snapshot ?: if (ack.success) state.snapshot else rollback ?: state.snapshot,
        isSyncing = false,
        statusMessage = ack.message.takeIf { it.isNotBlank() },
        isError = !ack.success,
    )

    fun applyFailure(state: WearUiState, message: String, rollback: WatchSyncSnapshot?): WearUiState = state.copy(
        snapshot = rollback ?: state.snapshot,
        isSyncing = false,
        statusMessage = message,
        isError = true,
    )
}

class WearSyncRepository(context: Context) :
    DataClient.OnDataChangedListener,
    MessageClient.OnMessageReceivedListener {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataClient = Wearable.getDataClient(appContext)
    private val messageClient = Wearable.getMessageClient(appContext)
    private val nodeClient = Wearable.getNodeClient(appContext)
    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<WatchActionAck>>()
    private val commandMutex = Mutex()

    private val _uiState = MutableStateFlow(WearUiState(snapshot = WearSnapshotCache.snapshot.value))
    val uiState: StateFlow<WearUiState> = _uiState.asStateFlow()

    init {
        WearSnapshotCache.init(appContext)
        _uiState.update { WearStateReducer.withSnapshot(it, WearSnapshotCache.snapshot.value) }
        scope.launch {
            WearSnapshotCache.snapshot.collect { snap ->
                _uiState.update { WearStateReducer.withSnapshot(it, snap) }
            }
        }
    }

    fun startListening() {
        dataClient.addListener(this)
        messageClient.addListener(this)
        scope.launch {
            loadInitialDataItem()
        }
    }

    fun stopListening() {
        dataClient.removeListener(this)
        messageClient.removeListener(this)
    }

    fun clear() {
        stopListening()
        scope.cancel()
    }

    fun toggleHideChecked() {
        _uiState.update { WearStateReducer.toggleHideChecked(it) }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null, isError = false) }
    }

    fun requestRefresh() {
        if (_uiState.value.isSyncing) return
        _uiState.update { it.copy(isSyncing = true, statusMessage = null, isError = false) }
        val command = WatchCommand(requestId = UUID.randomUUID().toString(), type = WatchCommandType.REQUEST_REFRESH)
        sendCommand(command, rollback = null)
    }

    fun subtractStock(ingredientId: String) {
        if (_uiState.value.isSyncing) return
        var rollback: WatchSyncSnapshot? = null
        var optimistic: WatchSyncSnapshot? = null
        _uiState.update { state ->
            val (next, prev) = WearStateReducer.applyOptimisticSubtract(state, ingredientId)
            rollback = prev
            optimistic = if (prev != null) next.snapshot else null
            next
        }
        if (rollback == null) return
        val command = WatchCommand(
            requestId = UUID.randomUUID().toString(),
            type = WatchCommandType.SUBTRACT_STOCK,
            ingredientId = ingredientId,
        )
        sendCommand(command, rollback = rollback, expectedOptimistic = optimistic)
    }

    fun undoLastStock() {
        if (_uiState.value.isSyncing) return
        var rollback: WatchSyncSnapshot? = null
        var optimistic: WatchSyncSnapshot? = null
        _uiState.update { state ->
            val (next, prev) = WearStateReducer.applyOptimisticUndo(state)
            rollback = prev
            optimistic = if (prev != null) next.snapshot else null
            next
        }
        if (rollback == null) return
        val command = WatchCommand(
            requestId = UUID.randomUUID().toString(),
            type = WatchCommandType.UNDO_LAST_STOCK,
        )
        sendCommand(command, rollback = rollback, expectedOptimistic = optimistic)
    }

    fun toggleShoppingItem(itemId: String, checked: Boolean) {
        if (_uiState.value.isSyncing) return
        var rollback: WatchSyncSnapshot? = null
        var optimistic: WatchSyncSnapshot? = null
        _uiState.update { state ->
            val (next, prev) = WearStateReducer.applyOptimisticToggleShopping(state, itemId, checked)
            rollback = prev
            optimistic = if (prev != null) next.snapshot else null
            next
        }
        if (rollback == null) return
        val command = WatchCommand(
            requestId = UUID.randomUUID().toString(),
            type = WatchCommandType.TOGGLE_SHOPPING_ITEM,
            itemId = itemId,
            checked = checked,
        )
        sendCommand(command, rollback = rollback, expectedOptimistic = optimistic)
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == WatchSyncPaths.SNAPSHOT_PATH) {
                val json = DataMapItem.fromDataItem(event.dataItem).dataMap.getString(WatchSyncPaths.SNAPSHOT_KEY)
                if (!json.isNullOrBlank()) {
                    WearSnapshotCache.saveJson(json)
                }
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WatchSyncPaths.ACK_PATH) return
        val ack = WatchSyncCodec.decodeAck(String(messageEvent.data, Charsets.UTF_8)) ?: return
        ack.snapshot?.let { WearSnapshotCache.save(it) }
        pendingAcks.remove(ack.requestId)?.complete(ack)
    }

    private suspend fun loadInitialDataItem() {
        try {
            val uri = Uri.Builder()
                .scheme("wear")
                .authority("*")
                .path(WatchSyncPaths.SNAPSHOT_PATH)
                .build()
            val items = dataClient.getDataItems(uri).await()
            try {
                for (item in items) {
                    val json = DataMapItem.fromDataItem(item).dataMap.getString(WatchSyncPaths.SNAPSHOT_KEY)
                    if (!json.isNullOrBlank()) {
                        WearSnapshotCache.saveJson(json)
                    }
                }
            } finally {
                items.release()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep cached snapshot if phone data item isn't available yet.
        }
    }

    private fun sendCommand(
        command: WatchCommand,
        rollback: WatchSyncSnapshot?,
        expectedOptimistic: WatchSyncSnapshot? = null,
    ) {
        scope.launch {
            commandMutex.withLock {
                val deferred = CompletableDeferred<WatchActionAck>()
                pendingAcks[command.requestId] = deferred
                try {
                    val nodes = nodeClient.connectedNodes.await()
                    val phoneNode = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
                    if (phoneNode == null) {
                        pendingAcks.remove(command.requestId)
                        rollback?.let { WearSnapshotCache.restoreIfMatches(expectedOptimistic, it) }
                        _uiState.update { WearStateReducer.applyFailure(it, "Phone not connected.", rollback) }
                        return@withLock
                    }
                    val bytes = WatchSyncCodec.encodeCommand(command).toByteArray(Charsets.UTF_8)
                    messageClient.sendMessage(phoneNode.id, WatchSyncPaths.COMMAND_PATH, bytes).await()

                    val ack = withTimeoutOrNull(ACK_TIMEOUT_MS) { deferred.await() }
                    if (ack == null) {
                        pendingAcks.remove(command.requestId)
                        rollback?.let { WearSnapshotCache.restoreIfMatches(expectedOptimistic, it) }
                        _uiState.update { WearStateReducer.applyFailure(it, "Phone didn't respond. Try again.", rollback) }
                    } else {
                        val ackSnapshot = ack.snapshot
                        if (ackSnapshot != null) {
                            WearSnapshotCache.save(ackSnapshot)
                        } else if (!ack.success && rollback != null) {
                            WearSnapshotCache.restoreIfMatches(expectedOptimistic, rollback)
                        }
                        _uiState.update { WearStateReducer.applyAck(it, ack, rollback) }
                    }
                } catch (e: CancellationException) {
                    pendingAcks.remove(command.requestId)
                    throw e
                } catch (_: Exception) {
                    pendingAcks.remove(command.requestId)
                    rollback?.let { WearSnapshotCache.restoreIfMatches(expectedOptimistic, it) }
                    _uiState.update { WearStateReducer.applyFailure(it, "Sync failed.", rollback) }
                }
            }
        }
    }

    private companion object {
        const val ACK_TIMEOUT_MS = 10_000L
    }
}
