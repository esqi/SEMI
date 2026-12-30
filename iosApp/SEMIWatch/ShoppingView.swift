import SwiftUI

struct ShoppingView: View {
    @ObservedObject var store: PhoneSyncStore

    private var hasHousehold: Bool {
        guard let snapshot = store.snapshot, snapshot.signedIn else { return false }
        return !snapshot.householdId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        NavigationStack {
            List {
                if let msg = store.statusMessage {
                    Text(msg)
                        .font(.caption2)
                        .foregroundStyle(store.isError ? .red : .green)
                        .frame(maxWidth: .infinity, alignment: .center)
                }

                if let snapshot = store.snapshot, snapshot.signedIn, !snapshot.householdId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    HStack {
                        Button(store.hideChecked ? "Show done" : "Hide done") {
                            store.hideChecked.toggle()
                        }
                        Button(store.isSyncing ? "..." : "Sync") {
                            store.requestRefresh()
                        }
                        .disabled(store.isSyncing)
                    }
                    .buttonStyle(.bordered)

                    let visible = store.visibleShoppingItems
                    if visible.isEmpty {
                        Text(snapshot.shoppingItems.isEmpty ? "Shopping list is empty." : "All items checked!")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(visible) { item in
                            Button {
                                store.toggleShoppingItem(itemId: item.itemId, checked: !item.checked)
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: item.checked ? "checkmark.circle.fill" : "circle")
                                        .foregroundStyle(item.checked ? .green : .secondary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.label)
                                            .strikethrough(item.checked)
                                            .foregroundStyle(item.checked ? .secondary : .primary)
                                            .lineLimit(1)
                                        if let subtitle = item.subtitle, !subtitle.isEmpty {
                                            Text(subtitle)
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                    }
                                    Spacer()
                                }
                            }
                            .disabled(!snapshot.canEdit || store.isSyncing)
                        }
                    }
                } else if let snapshot = store.snapshot, snapshot.signedIn {
                    VStack(spacing: 6) {
                        Text("No home yet")
                            .font(.headline)
                        Text("Open SEMI on your iPhone to create or join a home.")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                        Button("Refresh") { store.requestRefresh() }
                            .disabled(store.isSyncing)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                } else {
                    VStack(spacing: 6) {
                        Text(store.snapshot == nil ? "Waiting for iPhone" : "Sign in on iPhone")
                            .font(.headline)
                        Text("Open SEMI on your iPhone to sync your list.")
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
            .navigationTitle(hasHousehold ? "Shopping (\(store.uncheckedCount))" : "Shopping")
        }
    }
}
