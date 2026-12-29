import SwiftUI
import UniformTypeIdentifiers
import KuberLekhCore

/// Settings ("Me"): app lock, bank SMS, your names, your categories, daily reminder, app tour,
/// backup & export, your data. Same choices and words as Android where the iPhone allows it.
struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var lock: AppLock
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Form {
            LockSection()
            Section {
                Text("iPhone apps can't read SMS. Next build: a Shortcuts automation hands each new bank SMS to KuberLekh, so spends are logged without opening the app. Until then, add spends with +.")
                    .font(.footnote).foregroundStyle(.secondary)
            } header: { Text("Bank SMS") }
            NamesSection()
            CategoriesSection()
            ReminderSection()
            Section {
                Button("Show the app tour again") {
                    Prefs.resetTips()
                    UserDefaults.standard.set(false, forKey: "welcomeSeen")
                    model.perform { _ in }
                    dismiss()
                }
            } header: { Text("App tour") } footer: { Text("See the welcome pages and the tip on each screen again.") }
            BackupSection()
            DataSection()
            Section {
                Text("On the Add screen, use the microphone on the keyboard to dictate. KuberLekh needs no microphone permission, never records audio and only gets the text, which you check before saving.")
                    .font(.footnote).foregroundStyle(.secondary)
            } header: { Text("Voice entry") }
            #if DEBUG
            Section { NavigationLink("Developer tools") { DeveloperView() } }
            #endif
        }
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        // Messages from Settings actions ("Backup saved", "Category deleted"…) show here too:
        // the app's own message bar is hidden behind this sheet.
        .overlay(alignment: .bottom) { NoticeBar().padding(.bottom, 16) }
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
    }
}

// MARK: - App lock

private struct LockSection: View {
    @EnvironmentObject private var lock: AppLock
    @State private var message: String?

    var body: some View {
        Section {
            Toggle("App lock", isOn: Binding(get: { lock.on }, set: { want in
                Task { message = await lock.set(want) }
            }))
            if let message { Text(message).font(.footnote).foregroundStyle(Theme.bad) }
        } footer: {
            Text("Ask for Face ID or your iPhone passcode when KuberLekh opens, and after 30 seconds away.")
        }
    }
}

// MARK: - Names

private struct NamesSection: View {
    @EnvironmentObject private var model: AppModel
    @State private var names = SecureStore.ownerNames()
    @State private var input = ""

    var body: some View {
        Section {
            if names.isEmpty { Text("No names yet").foregroundStyle(.secondary) }
            ForEach(names, id: \.self) { n in
                HStack {
                    Text(n)
                    Spacer()
                    Button("Remove") { save(names.filter { $0 != n }) }.buttonStyle(.borderless)
                }
            }
            HStack {
                TextField("e.g. Ravi Kumar", text: $input)
                    .textInputAutocapitalization(.words)
                    .submitLabel(.done)
                    .onSubmit(add)
                    .onChange(of: input) { _, v in if v.count > 60 { input = String(v.prefix(60)) } }
                Button("Add", action: add).disabled(input.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        } header: {
            Text("Names on your bank accounts")
        } footer: {
            Text("Money sent to or received from these names is a transfer between your own accounts, so it doesn't count as spending or income. Add your name as banks print it (for example on UPI and IMPS alerts), and family members whose accounts you track. Stored only on this iPhone, in the Keychain. Never uploaded.")
        }
    }

    private func add() {
        let n = input.trimmingCharacters(in: .whitespaces)
        guard !n.isEmpty else { return }
        input = ""
        save(names + [n])
    }

    private func save(_ list: [String]) {
        Task { names = await model.saveOwnerNames(list) }
    }
}

// MARK: - Your categories

private struct CategoriesSection: View {
    @EnvironmentObject private var model: AppModel
    @State private var creating = false
    @State private var deleting: UiCategory?
    @State private var used = 0

    var body: some View {
        Section {
            if model.customCategories.isEmpty {
                Text("Make your own with “+ New category” when you pick a category, or here.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            ForEach(model.customCategories, id: \.id) { c in
                HStack(spacing: 10) {
                    Dot(color: Theme.group(c.group))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(c.label)
                        Text(groupName(c.group)).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("Delete", role: .destructive) { ask(c) }.buttonStyle(.borderless)
                }
            }
            Button("+ New category") { creating = true }
                // Presentations sit on one row: on a Section, SwiftUI copies them onto every row,
                // and the copies fight (the sheet closed by itself).
                .sheet(isPresented: $creating) { NewCategorySheet(moneyIn: false) { _ in }.environmentObject(model) }
                .alert("Delete “\(deleting?.label ?? "")”?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } })) {
                    Button("Delete", role: .destructive) {
                        if let id = deleting?.id { model.perform { $0.deleteCategory(id: id) } }
                        deleting = nil
                    }
                    Button("Cancel", role: .cancel) { deleting = nil }
                } message: {
                    Text(used == 0 ? "No spends use it." : "\(used) spends use it. They'll become Uncategorised and payees will no longer be filed under it.")
                }
        } header: { Text("Your categories") }
    }

    private func groupName(_ key: String) -> String {
        model.categoryGroups.first { $0.key == key }?.label ?? "Other"
    }

    private func ask(_ c: UiCategory) {
        let id = c.id
        Task {
            used = Int(await model.read { $0.categoryUseCount(id: id) } ?? 0)
            deleting = c
        }
    }
}

// MARK: - Daily reminder

private struct ReminderSection: View {
    @AppStorage("reminderOn") private var on = false
    @AppStorage("reminderHour") private var hour = 21
    @AppStorage("reminderMinute") private var minute = 0
    @State private var denied = false

    private var time: Binding<Date> {
        Binding(
            get: { Calendar.current.date(bySettingHour: hour, minute: minute, second: 0, of: Date()) ?? Date() },
            set: { d in
                let c = Calendar.current.dateComponents([.hour, .minute], from: d)
                hour = c.hour ?? 21
                minute = c.minute ?? 0
                if on { Reminders.schedule(hour: hour, minute: minute) }
            })
    }

    var body: some View {
        Section {
            Toggle("Daily reminder", isOn: Binding(get: { on }, set: turn))
            if on { DatePicker("Every day at", selection: time, displayedComponents: .hourAndMinute) }
            if denied {
                Text("Notifications are off for KuberLekh. Allow them in the iPhone's Settings → Notifications → KuberLekh.")
                    .font(.footnote).foregroundStyle(Theme.bad)
            }
        } footer: {
            Text("A short nudge to add cash spends and check To review. No amounts or names are shown on the lock screen.")
        }
    }

    private func turn(_ want: Bool) {
        guard want else { on = false; Reminders.turnOff(); return }
        Task {
            let ok = await Reminders.turnOn(hour: hour, minute: minute)
            on = ok
            denied = !ok
        }
    }
}

// MARK: - Backup & export

/// A file to hand to the Files app (backup or spreadsheet).
struct ExportFile: FileDocument {
    static var readableContentTypes: [UTType] { [.data] }
    var data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}

private struct BackupSection: View {
    @EnvironmentObject private var model: AppModel
    @State private var asking: PasswordAsk?
    @State private var busy: String?
    @State private var error: String?
    @State private var csvWarning = false
    @State private var picking = false
    @State private var pickedFile: Data?
    // One exporter for both files.
    @State private var exporting = false
    @State private var exportFile: ExportFile?
    @State private var exportType: UTType = .data
    @State private var exportName = ""
    @State private var exportIsBackup = false
    @State private var restored: String?
    @AppStorage("lastBackupAt") private var lastBackupAt: Double = 0

    enum PasswordAsk: Identifiable { case save, restore; var id: Int { self == .save ? 0 : 1 } }

    private var today: String { Date().formatted(.iso8601.year().month().day()) }

    var body: some View {
        Section {
            Button("Save backup") { asking = .save }
                .disabled(busy != nil)
                // Presentations sit on one row: on a Section, SwiftUI copies them onto every row,
                // and the copies fight (the sheet closed by itself).
                .sheet(item: $asking) { ask in
                    BackupPasswordSheet(confirmTwice: ask == .save, restore: ask == .restore) { pw in
                        asking = nil
                        if ask == .save { save(pw) } else { restore(pw) }
                    }
                    .environmentObject(model)
                }
                .fileExporter(isPresented: $exporting, document: exportFile, contentType: exportType, defaultFilename: exportName) { result in
                    if case .success = result, exportIsBackup { model.backupSaved() }
                    exportFile = nil
                }
                .alert("Export spreadsheet?", isPresented: $csvWarning) {
                    Button("Export") { exportCsv() }
                    Button("Cancel", role: .cancel) {}
                } message: {
                    Text("The spreadsheet is not locked: anyone who gets the file can read your payments. For moving phones, use Save backup instead.")
                }
                .alert("Couldn't finish", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                    Button("OK", role: .cancel) { error = nil }
                } message: { Text(error ?? "") }
                .alert("Backup restored", isPresented: Binding(get: { restored != nil }, set: { if !$0 { restored = nil } })) {
                    Button("OK", role: .cancel) { restored = nil }
                } message: { Text(restored ?? "") }
            Button("Restore from backup") { picking = true }
                .disabled(busy != nil)
                // Kept on this button: a file importer and exporter on the same view can clash.
                // Any file: iOS doesn't know ".klbackup", so a data-only filter hides it. The core
                // checks the file is a real backup (header, password, tag) before anything changes.
                .fileImporter(isPresented: $picking, allowedContentTypes: [.item]) { result in
                    guard case .success(let url) = result else { return }
                    if let data = readPicked(url) { pickedFile = data; asking = .restore }
                }
            Button("Export spreadsheet (CSV)") { csvWarning = true }.disabled(busy != nil)
            Text(lastBackupText).font(.footnote).foregroundStyle(backupDue ? Theme.bad : .secondary)
            if let busy { HStack { ProgressView(); Text(busy).font(.footnote) } }
        } header: {
            Text("Backup & export")
        } footer: {
            Text("Your data lives only on this iPhone. Save a backup to iCloud Drive, Files or a computer so you don't lose it, and to move to a new phone (Android or iPhone). Backups are locked with a password you choose.")
        }
    }

    private var backupDue: Bool { lastBackupAt <= 0 || Double(AppModel.now) - lastBackupAt > 30 * 86_400_000 }

    private var lastBackupText: String {
        guard lastBackupAt > 0 else { return "Last backup: never" }
        let d = Date(timeIntervalSince1970: lastBackupAt / 1000)
        return "Last backup: " + d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
    }

    private func save(_ password: String) {
        busy = "Saving backup…"
        Task {
            defer { busy = nil }
            do {
                let data = try await model.backupFile(password: password)
                exportFile = ExportFile(data: data)
                exportType = .data
                exportName = "KuberLekh-\(today).klbackup"
                exportIsBackup = true
                exporting = true
            } catch {
                self.error = error.localizedDescription
            }
        }
    }

    private func restore(_ password: String) {
        guard let file = pickedFile else { return }
        pickedFile = nil
        busy = "Restoring…"
        Task {
            defer { busy = nil }
            do {
                let n = try await model.restore(file, password: password)
                restored = "Restored \(n) \(n == 1 ? "transaction" : "transactions"), with your learned payees, your categories and your names."
            } catch {
                self.error = error.localizedDescription
            }
        }
    }

    private func exportCsv() {
        Task {
            exportFile = ExportFile(data: await model.csvFile())
            exportType = .commaSeparatedText
            exportName = "KuberLekh-spends-\(today).csv"
            exportIsBackup = false
            exporting = true
        }
    }

    /// Reads a picked file (up to 64 MB) from Files / iCloud Drive.
    private func readPicked(_ url: URL) -> Data? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        guard size <= 64 * 1024 * 1024 else {
            error = "This file is too large to be a KuberLekh backup."
            return nil
        }
        guard let data = try? Data(contentsOf: url) else {
            error = "Couldn't read this file."
            return nil
        }
        return data
    }
}

/// Asks for the backup password (twice when saving). The password is never stored.
private struct BackupPasswordSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let confirmTwice: Bool
    let restore: Bool
    let done: (String) -> Void

    @State private var password = ""
    @State private var again = ""
    @State private var problem = ""

    private var ok: Bool {
        !password.isEmpty && (!confirmTwice || (problem.isEmpty && again == password))
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    SecureField("Backup password", text: $password)
                        .textContentType(confirmTwice ? .newPassword : .password)
                    if confirmTwice {
                        SecureField("Type it again", text: $again).textContentType(.newPassword)
                    }
                } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(restore
                             ? "Everything on this iPhone (transactions, learned payees, your categories and names) will be replaced by the backup. This can't be undone."
                             : "You'll need it to restore. It isn't saved anywhere, so if you forget it the backup can't be opened.")
                        if confirmTwice && !password.isEmpty && !problem.isEmpty { Text(problem).foregroundStyle(Theme.bad) }
                        if confirmTwice && !again.isEmpty && again != password { Text("Passwords don't match").foregroundStyle(Theme.bad) }
                    }
                }
            }
            .navigationTitle(restore ? "Restore backup?" : "Password for this backup")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(restore ? "Restore" : "Save") { done(password) }.disabled(!ok)
                }
            }
            .task(id: password) {
                let p = password
                problem = await model.read { $0.backupPasswordProblem(password: p) } ?? ""
            }
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Your data

private struct DataSection: View {
    @EnvironmentObject private var model: AppModel
    @State private var confirm = false

    private var storage: String {
        guard model.encrypted else { return "NOT encrypted" }
        return model.encryption ?? "encrypted"
    }

    var body: some View {
        Section {
            #if DEBUG
            Button("Add sample data (testing)") { model.perform { $0.addSampleData(nowMillis: AppModel.now) } }
            #endif
            Button("Delete all data", role: .destructive) { confirm = true }
                .alert("Delete all data?", isPresented: $confirm) {
                    Button("Delete", role: .destructive) { model.perform { $0.deleteAllData() } }
                    Button("Cancel", role: .cancel) {}
                } message: {
                    Text("Every transaction, learned payee and your own categories on this iPhone will be deleted. This can't be undone. Your names in Settings are kept.")
                }
        } header: {
            Text("Your data")
        } footer: {
            Text("Transactions are kept only on this iPhone, in a database encrypted with a key held in the Keychain (" + storage + ").")
        }
    }
}

/// The phase 1 spike checks, kept for testing on the phone (debug builds only).
struct DeveloperView: View {
    @EnvironmentObject private var model: AppModel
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
        }
        .navigationTitle("Developer tools")
    }
}
