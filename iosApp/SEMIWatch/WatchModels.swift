import Foundation

enum WatchCommandType: String, Codable {
    case SUBTRACT_STOCK
    case UNDO_LAST_STOCK
    case TOGGLE_SHOPPING_ITEM
    case REQUEST_REFRESH
}

struct WatchCommand: Codable {
    let requestId: String
    let type: WatchCommandType
    var ingredientId: String? = nil
    var itemId: String? = nil
    var checked: Bool? = nil
    var schemaVersion: Int = 1
}

struct WatchStockItem: Codable, Identifiable, Equatable {
    var id: String { ingredientId }
    let ingredientId: String
    let name: String
    let trackingMode: String
    var cachedTotalQty: Double
    let baseUnit: String
    var stapleLevel: String?
    let isPinned: Bool
    let isExpiringSoon: Bool
    var formattedQty: String
    var stepLabel: String

    var isOut: Bool {
        if trackingMode == "LEVEL" {
            return stapleLevel == nil || stapleLevel == "OUT"
        }
        return cachedTotalQty <= 1e-9
    }
}

struct WatchLastAction: Codable, Equatable {
    let householdId: String
    let ingredientId: String
    let ingredientName: String
    let trackingMode: String
    let unit: String
    var subtractedQty: Double = 0.0
    var previousStapleLevel: String? = nil
    let summaryLabel: String

    init(
        householdId: String,
        ingredientId: String,
        ingredientName: String,
        trackingMode: String,
        unit: String,
        subtractedQty: Double = 0.0,
        previousStapleLevel: String? = nil,
        summaryLabel: String
    ) {
        self.householdId = householdId
        self.ingredientId = ingredientId
        self.ingredientName = ingredientName
        self.trackingMode = trackingMode
        self.unit = unit
        self.subtractedQty = subtractedQty
        self.previousStapleLevel = previousStapleLevel
        self.summaryLabel = summaryLabel
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        householdId = try c.decode(String.self, forKey: .householdId)
        ingredientId = try c.decode(String.self, forKey: .ingredientId)
        ingredientName = try c.decode(String.self, forKey: .ingredientName)
        trackingMode = try c.decode(String.self, forKey: .trackingMode)
        unit = try c.decode(String.self, forKey: .unit)
        subtractedQty = try c.decodeIfPresent(Double.self, forKey: .subtractedQty) ?? 0.0
        previousStapleLevel = try c.decodeIfPresent(String.self, forKey: .previousStapleLevel)
        summaryLabel = try c.decode(String.self, forKey: .summaryLabel)
    }
}

struct WatchShoppingItem: Codable, Identifiable, Equatable {
    var id: String { itemId }
    let itemId: String
    let label: String
    let subtitle: String?
    var checked: Bool
    let priority: String
}

struct WatchSyncSnapshot: Codable, Equatable {
    var signedIn: Bool = false
    var householdId: String = ""
    var householdName: String = ""
    var canEdit: Bool = false
    var updatedAtEpochMillis: Int64 = 0
    var stockItems: [WatchStockItem] = []
    var lastStockAction: WatchLastAction? = nil
    var shoppingItems: [WatchShoppingItem] = []
    var schemaVersion: Int = 1

    init(
        signedIn: Bool = false,
        householdId: String = "",
        householdName: String = "",
        canEdit: Bool = false,
        updatedAtEpochMillis: Int64 = 0,
        stockItems: [WatchStockItem] = [],
        lastStockAction: WatchLastAction? = nil,
        shoppingItems: [WatchShoppingItem] = [],
        schemaVersion: Int = 1
    ) {
        self.signedIn = signedIn
        self.householdId = householdId
        self.householdName = householdName
        self.canEdit = canEdit
        self.updatedAtEpochMillis = updatedAtEpochMillis
        self.stockItems = stockItems
        self.lastStockAction = lastStockAction
        self.shoppingItems = shoppingItems
        self.schemaVersion = schemaVersion
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        signedIn = try c.decodeIfPresent(Bool.self, forKey: .signedIn) ?? false
        householdId = try c.decodeIfPresent(String.self, forKey: .householdId) ?? ""
        householdName = try c.decodeIfPresent(String.self, forKey: .householdName) ?? ""
        canEdit = try c.decodeIfPresent(Bool.self, forKey: .canEdit) ?? false
        updatedAtEpochMillis = try c.decodeIfPresent(Int64.self, forKey: .updatedAtEpochMillis) ?? 0
        stockItems = try c.decodeIfPresent([WatchStockItem].self, forKey: .stockItems) ?? []
        lastStockAction = try c.decodeIfPresent(WatchLastAction.self, forKey: .lastStockAction)
        shoppingItems = try c.decodeIfPresent([WatchShoppingItem].self, forKey: .shoppingItems) ?? []
        schemaVersion = try c.decodeIfPresent(Int.self, forKey: .schemaVersion) ?? 1
    }
}

struct WatchActionAck: Codable {
    let requestId: String
    let success: Bool
    let message: String
    let snapshot: WatchSyncSnapshot?
}

enum WatchOptimistic {
    private static let epsilon = 1e-9

    static func quickAdjustStep(for unit: String) -> Double {
        switch unit {
        case "GRAM", "KILOGRAM", "MILLILITER", "LITER", "TEASPOON", "TABLESPOON", "CUP":
            return 100.0
        default:
            return 1.0
        }
    }

    static func nextStapleStepDown(from current: String?) -> String? {
        switch current {
        case "FULL": return "LOW"
        case "LOW": return "OUT"
        case "OUT": return nil
        default: return "LOW"
        }
    }

    static func formatStepLabel(trackingMode: String, unit: String, stapleLevel: String?) -> String {
        if trackingMode == "LEVEL" {
            switch nextStapleStepDown(from: stapleLevel) {
            case "LOW": return "→ Low"
            case "OUT": return "→ Out"
            case "FULL": return "→ Full"
            default: return "Out"
            }
        }
        return "−\(compactNumber(quickAdjustStep(for: unit))) \(unitLabel(unit))"
    }

    static func formatPretty(qty: Double, unit: String) -> String {
        guard qty.isFinite else { return "0 \(unitLabel(unit))" }
        let safe = max(0.0, qty)
        switch unit {
        case "GRAM":
            if safe >= 1000.0 {
                return "\(compactNumber(safe / 1000.0)) kg"
            }
            return "\(compactNumber(safe)) g"
        case "MILLILITER":
            if safe >= 1000.0 {
                return "\(compactNumber(safe / 1000.0)) L"
            }
            return "\(compactNumber(safe)) mL"
        default:
            return "\(compactNumber(safe)) \(unitLabel(unit))"
        }
    }

    private static func unitLabel(_ unit: String) -> String {
        switch unit {
        case "GRAM": return "g"
        case "KILOGRAM": return "kg"
        case "MILLILITER": return "mL"
        case "LITER": return "L"
        case "TEASPOON": return "tsp"
        case "TABLESPOON": return "tbsp"
        case "CUP": return "cup"
        default: return "pcs"
        }
    }

    private static func levelLabel(_ level: String?) -> String {
        switch level {
        case "FULL": return "Full"
        case "LOW": return "Low"
        case "OUT": return "Out"
        default: return "Unknown"
        }
    }

    private static func compactNumber(_ value: Double) -> String {
        guard value.isFinite else { return "0" }
        let scaled = (value * 100.0).rounded()
        guard scaled.isFinite, scaled >= Double(Int64.min), scaled <= Double(Int64.max) else {
            return String(value)
        }
        let hundredths = Int64(scaled)
        if hundredths % 100 == 0 {
            return String(hundredths / 100)
        }
        let absH = hundredths < 0 ? -hundredths : hundredths
        let sign = hundredths < 0 ? "-" : ""
        let whole = absH / 100
        let frac = absH % 100
        if frac % 10 == 0 {
            return "\(sign)\(whole).\(frac / 10)"
        }
        return String(format: "%@%lld.%02lld", sign, whole, frac)
    }

    static func applySubtract(snapshot: WatchSyncSnapshot, ingredientId: String) -> WatchSyncSnapshot? {
        guard snapshot.signedIn, snapshot.canEdit,
              let idx = snapshot.stockItems.firstIndex(where: { $0.ingredientId == ingredientId }) else {
            return nil
        }
        var updated = snapshot
        var item = updated.stockItems[idx]
        if item.trackingMode == "LEVEL" {
            guard let nextLevel = nextStapleStepDown(from: item.stapleLevel) else { return nil }
            let action = WatchLastAction(
                householdId: snapshot.householdId,
                ingredientId: item.ingredientId,
                ingredientName: item.name,
                trackingMode: "LEVEL",
                unit: item.baseUnit,
                subtractedQty: 0.0,
                previousStapleLevel: item.stapleLevel ?? "FULL",
                summaryLabel: "\(item.name) → \(levelLabel(nextLevel))"
            )
            item.stapleLevel = nextLevel
            item.formattedQty = levelLabel(nextLevel)
            item.stepLabel = formatStepLabel(trackingMode: "LEVEL", unit: item.baseUnit, stapleLevel: nextLevel)
            updated.stockItems[idx] = item
            updated.lastStockAction = action
            return updated
        } else {
            guard item.cachedTotalQty > epsilon else { return nil }
            let step = quickAdjustStep(for: item.baseUnit)
            let nextQty = max(0.0, item.cachedTotalQty - step)
            let actual = item.cachedTotalQty - nextQty
            guard actual > epsilon else { return nil }
            let action = WatchLastAction(
                householdId: snapshot.householdId,
                ingredientId: item.ingredientId,
                ingredientName: item.name,
                trackingMode: "EXACT",
                unit: item.baseUnit,
                subtractedQty: actual,
                previousStapleLevel: nil,
                summaryLabel: "\(item.name) −\(compactNumber(actual)) \(unitLabel(item.baseUnit))"
            )
            item.cachedTotalQty = nextQty
            item.formattedQty = formatPretty(qty: nextQty, unit: item.baseUnit)
            updated.stockItems[idx] = item
            updated.lastStockAction = action
            return updated
        }
    }

    static func applyUndo(snapshot: WatchSyncSnapshot) -> WatchSyncSnapshot? {
        guard snapshot.signedIn, snapshot.canEdit,
              let action = snapshot.lastStockAction,
              action.householdId == snapshot.householdId else {
            return nil
        }
        var updated = snapshot
        if let idx = updated.stockItems.firstIndex(where: { $0.ingredientId == action.ingredientId }) {
            var item = updated.stockItems[idx]
            if action.trackingMode == "LEVEL" {
                let prev = action.previousStapleLevel ?? "FULL"
                item.stapleLevel = prev
                item.formattedQty = levelLabel(prev)
                item.stepLabel = formatStepLabel(trackingMode: "LEVEL", unit: item.baseUnit, stapleLevel: prev)
            } else {
                let restored = max(0.0, item.cachedTotalQty + action.subtractedQty)
                item.cachedTotalQty = restored
                item.formattedQty = formatPretty(qty: restored, unit: item.baseUnit)
            }
            updated.stockItems[idx] = item
        }
        updated.lastStockAction = nil
        return updated
    }

    static func sortShopping(_ items: [WatchShoppingItem]) -> [WatchShoppingItem] {
        items.sorted { lhs, rhs in
            if lhs.checked != rhs.checked { return !lhs.checked }
            let lMust = lhs.priority == "MUST_HAVE"
            let rMust = rhs.priority == "MUST_HAVE"
            if lMust != rMust { return lMust }
            let cmp = lhs.label.localizedCaseInsensitiveCompare(rhs.label)
            if cmp != .orderedSame { return cmp == .orderedAscending }
            return lhs.itemId < rhs.itemId
        }
    }

    static func applyToggleShopping(snapshot: WatchSyncSnapshot, itemId: String, checked: Bool) -> WatchSyncSnapshot? {
        guard snapshot.signedIn, snapshot.canEdit,
              let idx = snapshot.shoppingItems.firstIndex(where: { $0.itemId == itemId }) else {
            return nil
        }
        var updated = snapshot
        updated.shoppingItems[idx].checked = checked
        updated.shoppingItems = sortShopping(updated.shoppingItems)
        return updated
    }
}
