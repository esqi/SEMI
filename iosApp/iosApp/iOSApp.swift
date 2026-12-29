import SwiftUI
import FirebaseCore
import ComposeApp
#if canImport(AppIntents)
import AppIntents
#endif

@main
struct iOSApp: App {
    init() {
        FirebaseApp.configure()
        MainViewControllerKt.doInitSemiIos()
        WatchSessionManager.shared.activate()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in
                    MainViewControllerKt.onDeepLink(url: url.absoluteString)
                }
        }
    }
}

#if canImport(AppIntents)
private struct DecodedWidgetSnapshot: Decodable {
    let items: [DecodedWidgetItem]
}

private struct DecodedWidgetItem: Decodable {
    let ingredientId: String
    let name: String
    let formattedQty: String
}

private func loadCachedWidgetItems() -> [DecodedWidgetItem] {
    guard let raw = MainViewControllerKt.getWidgetStockSnapshotJson(),
          let data = raw.data(using: .utf8),
          let decoded = try? JSONDecoder().decode(DecodedWidgetSnapshot.self, from: data) else {
        return []
    }
    return decoded.items
}

@available(iOS 16.0, *)
struct SemiWidgetIngredientEntity: AppEntity {
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Kitchen Ingredient"
    static var defaultQuery = SemiWidgetIngredientQuery()

    var id: String
    var name: String
    var stockSummary: String

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(
            title: "\(name)",
            subtitle: "\(stockSummary)"
        )
    }
}

@available(iOS 16.0, *)
struct SemiWidgetIngredientQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [SemiWidgetIngredientEntity] {
        let lookup = Set(identifiers)
        return loadCachedWidgetItems()
            .filter { lookup.contains($0.ingredientId) }
            .map { SemiWidgetIngredientEntity(id: $0.ingredientId, name: $0.name, stockSummary: $0.formattedQty) }
    }

    func suggestedEntities() async throws -> [SemiWidgetIngredientEntity] {
        loadCachedWidgetItems()
            .map { SemiWidgetIngredientEntity(id: $0.ingredientId, name: $0.name, stockSummary: $0.formattedQty) }
    }
}

@available(iOS 16.0, *)
struct QuickSubtractStockIntent: AppIntent {
    static var title: LocalizedStringResource = "Subtract Stock"
    static var description = IntentDescription("Subtract one quick step or step down a staple level in SEMI.")
    static var openAppWhenRun: Bool = false

    @Parameter(title: "Ingredient")
    var ingredient: SemiWidgetIngredientEntity

    func perform() async throws -> some IntentResult & ProvidesDialog {
        let message: String = await withCheckedContinuation { continuation in
            DispatchQueue.main.async {
                if FirebaseApp.app() == nil { FirebaseApp.configure() }
                MainViewControllerKt.quickSubtractFromIosIntent(ingredientId: ingredient.id) { _, msg in
                    continuation.resume(returning: msg)
                }
            }
        }
        return .result(dialog: IntentDialog(stringLiteral: message))
    }
}

@available(iOS 16.0, *)
struct UndoLastStockSubtractIntent: AppIntent {
    static var title: LocalizedStringResource = "Undo Last Stock Subtract"
    static var description = IntentDescription("Undo the most recent quick stock update made from Shortcuts or Siri.")
    static var openAppWhenRun: Bool = false

    func perform() async throws -> some IntentResult & ProvidesDialog {
        let message: String = await withCheckedContinuation { continuation in
            DispatchQueue.main.async {
                if FirebaseApp.app() == nil { FirebaseApp.configure() }
                MainViewControllerKt.undoWidgetSubtractFromIosIntent { _, msg in
                    continuation.resume(returning: msg)
                }
            }
        }
        return .result(dialog: IntentDialog(stringLiteral: message))
    }
}

@available(iOS 16.0, *)
struct SemiAppShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: QuickSubtractStockIntent(),
            phrases: ["Subtract stock in \(.applicationName)"],
            shortTitle: "Subtract Stock",
            systemImageName: "minus.circle"
        )
        AppShortcut(
            intent: UndoLastStockSubtractIntent(),
            phrases: ["Undo stock subtract in \(.applicationName)"],
            shortTitle: "Undo Subtract",
            systemImageName: "arrow.uturn.backward.circle"
        )
    }
}
#endif
