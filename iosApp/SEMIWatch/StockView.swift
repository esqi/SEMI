import SwiftUI

struct StockView: View {
    @ObservedObject var store: PhoneSyncStore

    var body: some View {
        NavigationStack {
            List {
                if let msg = store.statusMessage {
                    Text(msg)
                        .font(.caption2)
                        .foregroundStyle(store.isError ? .red : .green)
                        .frame(maxWidth: .infinity, alignment: .center)
                }

                if let snapshot = store.snapshot, snapshot.signedIn {
                    HStack {
                        Button(store.isSyncing ? "..." : "Sync") {
                            store.requestRefresh()
                        }
                        .disabled(store.isSyncing)
                        if snapshot.lastStockAction != nil && snapshot.canEdit {
                            Button("Undo") {
                                store.undoLastStock()
                            }
                            .disabled(store.isSyncing)
                        }
                    }
                    .buttonStyle(.bordered)

                    if !snapshot.canEdit {
                        Text("View only")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }

                    if snapshot.stockItems.isEmpty {
                        Text("No stock items yet.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(snapshot.stockItems) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.name)
                                        .font(.body)
                                        .lineLimit(1)
                                    Text(item.isExpiringSoon ? "\(item.formattedQty) • Soon" : item.formattedQty)
                                        .font(.caption2)
                                        .foregroundStyle(item.isExpiringSoon ? .red : .secondary)
                                        .lineLimit(1)
                                }
                                Spacer()
                                Button {
                                    store.subtractStock(ingredientId: item.ingredientId)
                                } label: {
                                    Text("−")
                                        .font(.headline)
                                        .frame(width: 28, height: 28)
                                }
                                .buttonStyle(.borderedProminent)
                                .disabled(!snapshot.canEdit || item.isOut || store.isSyncing)
                            }
                        }
                    }
                } else {
                    VStack(spacing: 6) {
                        Text(store.snapshot == nil ? "Waiting for iPhone" : "Sign in on iPhone")
                            .font(.headline)
                        Text("Open SEMI on your iPhone to sync your kitchen.")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                        Button("Refresh") { store.requestRefresh() }
                            .disabled(store.isSyncing)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
            }
            .navigationTitle(
                store.snapshot?.signedIn == true && store.snapshot?.householdName.isEmpty == false
                    ? (store.snapshot?.householdName ?? "Stock")
                    : "Stock"
            )
        }
    }
}
