import Combine
import Foundation
import WatchConnectivity

@MainActor
final class PhoneSyncStore: NSObject, ObservableObject, WCSessionDelegate {
    @Published private(set) var snapshot: WatchSyncSnapshot?
    @Published var hideChecked: Bool = false
    @Published private(set) var isSyncing: Bool = false
    @Published private(set) var statusMessage: String?
    @Published private(set) var isError: Bool = false

    private let cacheKey = "semi_watch_snapshot_v1"
    private let snapshotKey = "snapshot"
    private let commandKey = "cmd"
    private let ackKey = "ack"
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()
    private var statusTask: Task<Void, Never>?

    var visibleShoppingItems: [WatchShoppingItem] {
        let items = snapshot?.shoppingItems ?? []
        return hideChecked ? items.filter { !$0.checked } : items
    }

    var uncheckedCount: Int {
        snapshot?.shoppingItems.filter { !$0.checked }.count ?? 0
    }

    override init() {
        super.init()
        if let raw = UserDefaults.standard.string(forKey: cacheKey),
           let data = raw.data(using: .utf8),
           let decoded = try? decoder.decode(WatchSyncSnapshot.self, from: data) {
            snapshot = decoded
        }
        if WCSession.isSupported() {
            let session = WCSession.default
            session.delegate = self
            session.activate()
        }
    }

    func requestRefresh() {
        guard !isSyncing else { return }
        let command = WatchCommand(requestId: UUID().uuidString, type: .REQUEST_REFRESH)
        isSyncing = true
        statusMessage = nil
        isError = false
        sendCommand(command, rollback: nil, expectedOptimistic: nil)
    }

    func subtractStock(ingredientId: String) {
        guard !isSyncing, let current = snapshot,
              let optimistic = WatchOptimistic.applySubtract(snapshot: current, ingredientId: ingredientId) else {
            return
        }
        saveSnapshot(optimistic, checkTimestamp: false, isBackgroundContext: false)
        isSyncing = true
        statusMessage = nil
        isError = false
        let command = WatchCommand(
            requestId: UUID().uuidString,
            type: .SUBTRACT_STOCK,
            ingredientId: ingredientId
        )
        sendCommand(command, rollback: current, expectedOptimistic: optimistic)
    }

    func undoLastStock() {
        guard !isSyncing, let current = snapshot,
              let optimistic = WatchOptimistic.applyUndo(snapshot: current) else {
            return
        }
        saveSnapshot(optimistic, checkTimestamp: false, isBackgroundContext: false)
        isSyncing = true
        statusMessage = nil
        isError = false
        let command = WatchCommand(
            requestId: UUID().uuidString,
            type: .UNDO_LAST_STOCK
        )
        sendCommand(command, rollback: current, expectedOptimistic: optimistic)
    }

    func toggleShoppingItem(itemId: String, checked: Bool) {
        guard !isSyncing, let current = snapshot,
              let optimistic = WatchOptimistic.applyToggleShopping(snapshot: current, itemId: itemId, checked: checked) else {
            return
        }
        saveSnapshot(optimistic, checkTimestamp: false, isBackgroundContext: false)
        isSyncing = true
        statusMessage = nil
        isError = false
        let command = WatchCommand(
            requestId: UUID().uuidString,
            type: .TOGGLE_SHOPPING_ITEM,
            itemId: itemId,
            checked: checked
        )
        sendCommand(command, rollback: current, expectedOptimistic: optimistic)
    }

    private func sendCommand(
        _ command: WatchCommand,
        rollback: WatchSyncSnapshot?,
        expectedOptimistic: WatchSyncSnapshot?
    ) {
        guard WCSession.isSupported() else {
            restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
            showStatus("Watch sync unavailable.", isError: true)
            isSyncing = false
            return
        }
        let session = WCSession.default
        guard session.activationState == .activated else {
            restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
            showStatus("Connecting to iPhone...", isError: true)
            isSyncing = false
            return
        }
        guard session.isReachable else {
            restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
            showStatus("iPhone not reachable.", isError: true)
            isSyncing = false
            return
        }
        guard let data = try? encoder.encode(command),
              let commandJson = String(data: data, encoding: .utf8) else {
            restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
            showStatus("Could not encode command.", isError: true)
            isSyncing = false
            return
        }

        let ackKeyLocal = ackKey
        session.sendMessage(
            [commandKey: commandJson],
            replyHandler: { [weak self] reply in
                let ackJson = reply[ackKeyLocal] as? String
                Task { @MainActor in
                    guard let self else { return }
                    self.isSyncing = false
                    guard let ackJson,
                          let ackData = ackJson.data(using: .utf8),
                          let ack = try? self.decoder.decode(WatchActionAck.self, from: ackData) else {
                        self.restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
                        self.showStatus("Invalid phone reply.", isError: true)
                        return
                    }
                    if let snap = ack.snapshot {
                        self.saveSnapshot(snap, checkTimestamp: true, isBackgroundContext: false)
                    } else if !ack.success {
                        self.restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
                    }
                    if !ack.message.isEmpty {
                        self.showStatus(ack.message, isError: !ack.success)
                    }
                }
            },
            errorHandler: { [weak self] _ in
                Task { @MainActor in
                    guard let self else { return }
                    self.isSyncing = false
                    self.restoreIfMatches(expectedOptimistic: expectedOptimistic, rollback: rollback)
                    self.showStatus("Sync failed. Try again.", isError: true)
                }
            }
        )
    }

    private func saveSnapshot(
        _ next: WatchSyncSnapshot,
        checkTimestamp: Bool,
        isBackgroundContext: Bool
    ) {
        if let current = snapshot {
            if checkTimestamp && current.updatedAtEpochMillis > 0 {
                if isBackgroundContext && isSyncing && next.updatedAtEpochMillis <= current.updatedAtEpochMillis {
                    return
                }
                if current.updatedAtEpochMillis > next.updatedAtEpochMillis {
                    return
                }
            }
            if current.signedIn && !next.signedIn {
                hideChecked = false
            }
        }
        snapshot = next
        if let data = try? encoder.encode(next),
           let raw = String(data: data, encoding: .utf8) {
            UserDefaults.standard.set(raw, forKey: cacheKey)
        }
    }

    private func restoreIfMatches(expectedOptimistic: WatchSyncSnapshot?, rollback: WatchSyncSnapshot?) {
        guard let expectedOptimistic, let rollback, snapshot == expectedOptimistic else { return }
        saveSnapshot(rollback, checkTimestamp: false, isBackgroundContext: false)
    }

    private func applySnapshotJson(_ json: String, isBackgroundContext: Bool) {
        guard let data = json.data(using: .utf8),
              let decoded = try? decoder.decode(WatchSyncSnapshot.self, from: data) else {
            return
        }
        saveSnapshot(decoded, checkTimestamp: true, isBackgroundContext: isBackgroundContext)
    }

    private func showStatus(_ message: String, isError: Bool) {
        statusTask?.cancel()
        self.statusMessage = message
        self.isError = isError
        statusTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled, let self else { return }
            self.statusMessage = nil
            self.isError = false
        }
    }

    nonisolated func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        guard activationState == .activated, error == nil else { return }
        if let raw = session.receivedApplicationContext[snapshotKey] as? String {
            Task { @MainActor in
                self.applySnapshotJson(raw, isBackgroundContext: true)
            }
        }
    }

    nonisolated func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        guard let raw = applicationContext[snapshotKey] as? String else { return }
        Task { @MainActor in
            self.applySnapshotJson(raw, isBackgroundContext: true)
        }
    }

    nonisolated func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        guard let raw = userInfo[snapshotKey] as? String else { return }
        Task { @MainActor in
            self.applySnapshotJson(raw, isBackgroundContext: true)
        }
    }
}
