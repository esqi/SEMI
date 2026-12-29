package id.aktiadi.semi.core.ui.platform

import id.aktiadi.semi.core.domain.WatchSnapshotStore
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import kotlinx.coroutines.flow.StateFlow

expect object WatchSyncBridge : WatchSnapshotStore {
    val snapshotFlow: StateFlow<WatchSyncSnapshot?>
    override fun loadSnapshot(): WatchSyncSnapshot?
    fun loadSnapshotJson(): String?
    override fun saveSnapshot(snapshot: WatchSyncSnapshot?)
    override fun clearOnSignOut()
    fun setOnSnapshotPublished(listener: ((String) -> Unit)?)
}
