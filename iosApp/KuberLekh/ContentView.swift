import SwiftUI
import KuberLekhCore

/// Phase 1 spike screen: the shared engine and the encrypted database working on iPhone.
struct ContentView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        NavigationStack {
            List {
                Section("Database") {
                    LabeledContent("Status", value: model.status)
                    LabeledContent("Encryption") {
                        Text(model.encryption ?? "None: SQLCipher not linked")
                            .foregroundStyle(model.encrypted ? .green : .red)
                    }
                    LabeledContent("Entries", value: "\(model.count)")
                    if let failure = model.failure {
                        Text(failure).foregroundStyle(.red).font(.footnote)
                    }
                }

                Section("Shared engine") {
                    LabeledContent("Spent this month", value: model.monthSpent)
                    LabeledContent("To review (30 days)", value: "\(model.toReview)")
                    if let last = model.lastAction {
                        Text(last).font(.footnote).foregroundStyle(.secondary)
                    }
                }

                Section("Spike checks") {
                    Button("Add sample data") { model.addSample() }
                    Button("Add ₹120 chai (spent)") { model.addChai() }
                    Button("Add ₹500 from Papa (received)") { model.addReceived() }
                    Button("Test a bank SMS through the engine") { model.testBankSMS() }
                    Button("Close and reopen the database") { model.reopen() }
                    Button("Delete everything", role: .destructive) { model.deleteAll() }
                }

                Section("Latest entries") {
                    if model.rows.isEmpty {
                        Text("No entries yet. Tap Add sample data.").foregroundStyle(.secondary)
                    }
                    ForEach(model.rows, id: \.id) { row in
                        HStack(alignment: .firstTextBaseline) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(row.title).font(.body.weight(.semibold)).lineLimit(1)
                                Text(row.subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(row.amount)
                                    .font(.body.weight(row.notCounted ? .regular : .semibold))
                                    .foregroundStyle(row.moneyIn ? .green : (row.notCounted ? .secondary : .primary))
                                if let tag = row.tag {
                                    Text(tag).font(.caption2).foregroundStyle(row.moneyIn ? .green : .secondary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("KuberLekh")
        }
        // SECURITY: hide amounts in the app switcher snapshot.
        .blur(radius: scenePhase == .active ? 0 : 20)
    }
}
