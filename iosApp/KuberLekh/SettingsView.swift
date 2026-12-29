import SwiftUI
import KuberLekhCore

/// Settings ("Me"). Batch 3 adds backup, Face ID lock, reminders, your names and SMS setup.
struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Form {
            Section("Privacy") {
                LabeledContent("Storage") {
                    Text(model.encrypted ? "Encrypted · \(model.encryption ?? "")" : "NOT encrypted")
                        .foregroundStyle(model.encrypted ? Theme.good : Theme.bad)
                }
                LabeledContent("Entries", value: "\(model.count)")
                Text("Everything stays on this iPhone. No internet use, no full SMS stored.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            Section("App tour") {
                Button("Show the tips again") { Prefs.resetTips(); model.perform { _ in } }
            }
            Section {
                NavigationLink("Developer tools") { DeveloperView() }
            } footer: {
                Text("Backup, Face ID lock, daily reminder, your names and bank SMS setup come in the next build.")
            }
        }
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
    }
}

/// The phase 1 spike checks, kept for testing on the phone.
struct DeveloperView: View {
    @EnvironmentObject private var model: AppModel
    @State private var confirmWipe = false
    @State private var last: String?

    var body: some View {
        Form {
            Section("Encrypted database") {
                LabeledContent("Encryption") {
                    Text(model.encryption ?? "None: SQLCipher not linked").foregroundStyle(model.encrypted ? .green : .red)
                }
                LabeledContent("Entries", value: "\(model.count)")
                Button("Close and reopen the database") {
                    model.withCore { core in
                        let n = (try? core.reopen()).map { Int($0) }
                        DispatchQueue.main.async { last = n.map { "Reopened: \($0) entries still there" } ?? "Reopen failed" }
                    }
                }
            }
            Section("Test data") {
                Button("Add sample data") {
                    model.withCore { $0.addSample(nowMillis: AppModel.now, offsetMinutes: AppModel.offsetMinutes) }
                }
                Button("Test a bank SMS through the engine") {
                    model.withCore { core in
                        let now = AppModel.now
                        // An invented sample in a real bank format.
                        let r = core.logBankMessage(
                            id: "dev-\(now)", sender: "AD-HDFCBK",
                            text: "Spent Rs.240.00 On HDFC Bank Card 4521 At UDUPI CAFE On 2026-12-22:13:05:11. Not You? Call 18002586161",
                            receivedAtMillis: now)
                        DispatchQueue.main.async { last = "Test bank SMS: \(r)" }
                    }
                }
                if let last { Text(last).font(.footnote).foregroundStyle(.secondary) }
            }
            Section {
                Button("Delete everything", role: .destructive) { confirmWipe = true }
            }
        }
        .navigationTitle("Developer tools")
        .alert("Delete all data on this iPhone?", isPresented: $confirmWipe) {
            Button("Delete everything", role: .destructive) { model.withCore { $0.deleteAll() } }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Every entry, learned payee and your categories. This can't be undone.") }
    }
}
