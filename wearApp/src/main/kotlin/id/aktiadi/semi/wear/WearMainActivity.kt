package id.aktiadi.semi.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class WearMainActivity : ComponentActivity() {
    private lateinit var syncRepository: WearSyncRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearSnapshotCache.init(applicationContext)
        syncRepository = WearSyncRepository(applicationContext)
        setContent {
            val state by syncRepository.uiState.collectAsState()
            SemiWearApp(
                state = state,
                onRefresh = syncRepository::requestRefresh,
                onSubtract = syncRepository::subtractStock,
                onUndo = syncRepository::undoLastStock,
                onToggleShopping = syncRepository::toggleShoppingItem,
                onToggleHideChecked = syncRepository::toggleHideChecked,
                onClearStatus = syncRepository::clearStatus,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        syncRepository.startListening()
    }

    override fun onPause() {
        syncRepository.stopListening()
        super.onPause()
    }

    override fun onDestroy() {
        syncRepository.clear()
        super.onDestroy()
    }
}
