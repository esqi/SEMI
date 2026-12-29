import Foundation
import FirebaseCore
import ComposeApp
#if canImport(WatchConnectivity)
import WatchConnectivity
#endif

#if canImport(WatchConnectivity)
final class WatchSessionManager: NSObject, WCSessionDelegate {
    static let shared = WatchSessionManager()

    private let snapshotKey = "snapshot"
    private let commandKey = "cmd"
    private let ackKey = "ack"
    private let maxCommandBytes = 16 * 1024
    private let maxSnapshotBytes = 60 * 1024
    private var isActivated = false

    private override init() {
        super.init()
    }

    func activate() {
        guard !isActivated else { return }
        isActivated = true
        guard WCSession.isSupported() else { return }
        let session = WCSession.default
        session.delegate = self
        session.activate()
        MainViewControllerKt.registerWatchSnapshotListener { [weak self] snapshotJson in
            self?.pushSnapshot(snapshotJson)
        }
    }

    func pushSnapshot(_ snapshotJson: String) {
        guard WCSession.isSupported() else { return }
        let session = WCSession.default
        guard session.activationState == .activated,
              session.isPaired,
              session.isWatchAppInstalled else { return }
        guard snapshotJson.utf8.count <= maxSnapshotBytes else {
            #if DEBUG
            print("[SEMI Watch] Skipping applicationContext update: payload exceeds \(maxSnapshotBytes) bytes")
            #endif
            return
        }
        try? session.updateApplicationContext([snapshotKey: snapshotJson])
    }

    func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        guard activationState == .activated, error == nil else { return }
        DispatchQueue.main.async { [weak self] in
            if let json = MainViewControllerKt.getWatchSyncSnapshotJson() {
                self?.pushSnapshot(json)
            }
        }
    }

    func sessionDidBecomeInactive(_ session: WCSession) {}

    func sessionDidDeactivate(_ session: WCSession) {
        session.activate()
    }

    func session(
        _ session: WCSession,
        didReceiveMessage message: [String: Any],
        replyHandler: @escaping ([String: Any]) -> Void
    ) {
        guard let commandJson = message[commandKey] as? String else {
            replyHandler([ackKey: #"{"requestId":"","success":false,"message":"Invalid command."}"#])
            return
        }
        guard commandJson.utf8.count <= maxCommandBytes else {
            replyHandler([ackKey: #"{"requestId":"","success":false,"message":"Command too large."}"#])
            return
        }
        let ackKeyLocal = ackKey
        DispatchQueue.main.async {
            if FirebaseApp.app() == nil {
                FirebaseApp.configure()
            }
            MainViewControllerKt.handleWatchCommandJson(commandJson: commandJson) { ackJson in
                replyHandler([ackKeyLocal: ackJson])
            }
        }
    }

    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        guard let commandJson = userInfo[commandKey] as? String,
              commandJson.utf8.count <= maxCommandBytes else { return }
        DispatchQueue.main.async {
            if FirebaseApp.app() == nil {
                FirebaseApp.configure()
            }
            MainViewControllerKt.handleWatchCommandJson(commandJson: commandJson) { _ in }
        }
    }
}
#else
final class WatchSessionManager {
    static let shared = WatchSessionManager()
    func activate() {}
}
#endif
