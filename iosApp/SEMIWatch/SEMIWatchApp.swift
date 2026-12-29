import SwiftUI

@main
struct SEMIWatchApp: App {
    @StateObject private var store = PhoneSyncStore()

    var body: some Scene {
        WindowGroup {
            TabView {
                StockView(store: store)
                ShoppingView(store: store)
            }
            .tabViewStyle(.page)
        }
    }
}
