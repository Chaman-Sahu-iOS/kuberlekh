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
            // Help first: people open Settings most often when something is wrong.
            HelpSection()
            LockSection()
            Section {
                NavigationLink(model.smsReceived == 0 ? "Set up bank SMS capture (2 min)" : "Bank SMS capture") { SmsSetupView() }
                Text(model.smsReceived == 0
                     ? "Optional. Until then, add spends with + or import a statement."
                     : "On · \(model.smsAdded) added from \(model.smsReceived) messages")
                    .font(.footnote).foregroundStyle(model.smsReceived == 0 ? Color.secondary : Theme.good)
            } header: {
                Text("Bank SMS")
            } footer: {
                Text("A Shortcuts automation hands each new bank SMS to KuberLekh. Only bank and card alerts are kept; OTPs and chats are dropped.")
            }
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
            } header: { Text("App tour") } footer: { Text("See the guided tour on Home and the tip on each screen again.") }
            StatementSection()
            BackupSection()
            AutoBackupSection()
            DataSection()
            Section {
                Text("On the Add screen, use the microphone on the keyboard to dictate. KuberLekh needs no microphone permission, never records audio and only gets the text, which you check before saving.")
                    .font(.footnote).foregroundStyle(.secondary)
            } header: { Text("Voice entry") }
            Section {
                NavigationLink("Analytics & logs") { AnalyticsView() }
                SendReportButton()
            } footer: {
                Text("What the app did, on this iPhone only: feature use, how well bank messages are read, and errors. No amounts, names or message text. Kept 3 months, then deleted. Send report shows it to you first, then attaches it to an email to the developer; nothing leaves the iPhone unless you send it.")
            }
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
    @EnvironmentObject private var model: AppModel
    @State private var message: String?

    var body: some View {
        Section {
            Toggle("App lock", isOn: Binding(get: { lock.on }, set: { want in
                Task {
                    message = await lock.set(want)
                    if message == nil { model.log("settings", want ? "lock_on" : "lock_off") }
                }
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
    @State private var recolor: UiCategory?
    @State private var used = 0

    var body: some View {
        Section {
            if model.customCategories.isEmpty {
                Text("Make your own with “+ New category” when you pick a category, or here.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            ForEach(model.customCategories, id: \.id) { c in
                HStack(spacing: 10) {
                    Dot(color: Theme.category(group: c.group, color: c.color))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(c.label)
                        Text(groupName(c.group)).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("Colour") { recolor = c }.buttonStyle(.borderless)
                    Button("Delete", role: .destructive) { ask(c) }.buttonStyle(.borderless)
                }
            }
            Button("+ New category") { creating = true }
                // Presentations sit on one row: on a Section, SwiftUI copies them onto every row,
                // and the copies fight (the sheet closed by itself).
                .sheet(isPresented: $creating) { NewCategorySheet(moneyIn: false) { _ in }.environmentObject(model) }
                .sheet(item: $recolor) { c in CategoryColorSheet(category: c).environmentObject(model) }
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
    @EnvironmentObject private var model: AppModel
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
        guard want else { on = false; Reminders.turnOff(); model.log("settings", "reminder_off"); return }
        Task {
            let ok = await Reminders.turnOn(hour: hour, minute: minute)
            on = ok
            denied = !ok
            model.log("settings", ok ? "reminder_on" : "reminder_denied")
        }
    }
}

// MARK: - Bank statement

/// Pick the account, then a CSV or Excel statement from net banking. Spends already here are matched;
/// only missing ones are added, as review cards. The file is read in memory and not kept.
private struct StatementSection: View {
    @EnvironmentObject private var model: AppModel
    @State private var account: String?     // key from knownAccounts, or "" for "Not sure"
    @State private var picking = false
    @State private var busy = false
    @State private var status: String?

    var body: some View {
        Section {
            Text("Which account is it for?").font(.subheadline)
            FlowLayout(spacing: 6) {
                ForEach(model.knownAccounts, id: \.key) { a in
                    Chip(label: a.label, selected: account == a.key) { account = a.key }
                }
                Chip(label: "Not sure", selected: account == "") { account = "" }
            }
            .padding(.vertical, 4)
            Button("Choose statement file") { picking = true }
                .disabled(account == nil || busy)
                // On this row only (a Section copies presentations onto every row).
                .fileImporter(isPresented: $picking, allowedContentTypes: [.item]) { result in
                    guard case .success(let url) = result else { return }
                    load(url)
                }
            if busy { HStack { ProgressView(); Text("Reading the statement…").font(.footnote) } }
            if let status { Text(status).font(.footnote).foregroundStyle(Theme.accent) }
        } header: {
            Text("Bank statement")
        } footer: {
            Text("Banks don't send SMS for every small payment. Once a month, import your statement (CSV or Excel from net banking): spends already here are matched, and only the missing ones are added for you to review. The file is read on this iPhone and not kept.")
        }
    }

    private func load(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        guard size <= StatementFile.maxBytes else {
            status = "This file is too large for a statement (over 10 MB)."
            return
        }
        guard let data = try? Data(contentsOf: url) else {
            status = "Couldn't open that file."
            return
        }
        let name = url.lastPathComponent, key = account ?? ""
        busy = true
        status = nil
        Task {
            status = await model.importStatement(data, name: name, account: key)
            busy = false
        }
    }
}

// MARK: - Backup & export

/// A file to hand to the Files app (backup or spreadsheet).
struct ExportFile: FileDocument {
    static var readableContentTypes: [UTType] { [.data, .plainText, .commaSeparatedText] }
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
                model.log("backup", "failed", "step=save", level: "WARN")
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
                model.log("backup", "failed", "step=restore", level: "WARN")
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
/// Automatic daily backup to a folder (same as Android): pick a folder once, set a password.
/// "Send report": shows the report first, then shares the file (usage, capture health and log; no personal data).
struct SendReportButton: View {
    @EnvironmentObject private var model: AppModel
    var label = "Send report to the developer"
    var iconOnly = false
    @State private var preview: ReportPreview?

    var body: some View {
        Button { Task { if let r = await model.report() { preview = ReportPreview(url: r.url, text: r.text) } } } label: {
            if iconOnly { Image(systemName: "envelope") } else { Label(label, systemImage: "envelope") }
        }
        .accessibilityLabel(label)
        .sheet(item: $preview) { ReportPreviewSheet(preview: $0) }
    }
}

struct ReportPreview: Identifiable {
    let id = UUID()
    let url: URL
    let text: String
}

/// "What will be sent": the whole report, readable before it goes anywhere.
private struct ReportPreviewSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let preview: ReportPreview
    @State private var share: ShareItem?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("App version, phone model, which features were used, how well bank messages were read, and errors. No amounts, names, account numbers or messages.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Text(preview.text)
                        .font(.caption2.monospaced())
                        .textSelection(.enabled)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(RoundedRectangle(cornerRadius: 10).fill(Color(.secondarySystemBackground)))
                }
                .padding()
            }
            .navigationTitle("What will be sent")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Send") { model.log("app", "report_shared"); share = ShareItem(url: preview.url) }
                }
            }
            .sheet(item: $share, onDismiss: { dismiss() }) { ShareSheet(items: [$0.url]) }
        }
    }
}

/// Settings → Help & support, in every build: quick answers (offline), a question by email, a problem report.
private struct HelpSection: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.openURL) private var openURL
    @State private var noMail = false

    var body: some View {
        Section {
            NavigationLink { QuickHelpView() } label: { Label("Quick help", systemImage: "questionmark.circle") }
            Button {
                Task {
                    guard let url = await model.questionURL() else { return }
                    openURL(url) { ok in if !ok { noMail = true } }
                }
            } label: { Label("Ask a question", systemImage: "bubble.left") }
            .alert("No email app", isPresented: $noMail) { Button("OK") {} } message: {
                Text("Write to chamansahu.dev@gmail.com from any email app.")
            }
            SendReportButton(label: "Report a problem")
        } header: {
            Text("Help & support")
        } footer: {
            Text("Quick answers work without internet. A question or report goes by your email app, only when you send it.")
        }
    }
}

private struct QuickHelpView: View {
    @EnvironmentObject private var model: AppModel
    @State private var items: [UiHelpItem] = []

    var body: some View {
        List {
            Section {
                ForEach(items, id: \.question) { item in
                    DisclosureGroup {
                        Text(item.answer).font(.callout).padding(.vertical, 4)
                    } label: {
                        Text(item.question).font(.subheadline.weight(.semibold))
                    }
                }
            } footer: {
                Text("Still stuck? Go back and tap Ask a question, or write to chamansahu.dev@gmail.com.")
            }
        }
        .navigationTitle("Quick help")
        .task {
            items = await model.read { $0.helpItems() } ?? []
            model.log("screen", "help_opened")
        }
    }
}

private struct AutoBackupSection: View {
    @EnvironmentObject private var model: AppModel
    @State private var on = AutoBackup.isOn
    @State private var every = AutoBackup.everyDays
    @State private var picking = false
    @State private var folder: URL?
    @State private var problem: String?

    var body: some View {
        Section {
            Toggle("Automatic backup", isOn: Binding(get: { on }, set: { want in
                if want { picking = true } else { AutoBackup.turnOff(); on = false; model.log("backup", "auto_off") }
            }))
            // Presentations on this one row (a Section would copy them onto every row).
            .fileImporter(isPresented: $picking, allowedContentTypes: [.folder]) { result in
                if case .success(let url) = result { folder = url }
            }
            .sheet(item: Binding(get: { folder.map(PickedFolder.init) }, set: { if $0 == nil { folder = nil } })) { picked in
                BackupPasswordSheet(confirmTwice: true, restore: false, auto: true) { pw in
                    problem = AutoBackup.turnOn(folder: picked.url, password: pw)
                    folder = nil
                    on = AutoBackup.isOn
                    if on {
                        model.log("backup", "auto_on")
                        model.autoBackupIfDue(force: true)
                    }
                }
                .environmentObject(model)
            }
            .alert("Couldn't turn it on", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {
                Button("OK", role: .cancel) { problem = nil }
            } message: { Text(problem ?? "") }
            if on {
                Picker("How often", selection: Binding(get: { every }, set: { every = $0; AutoBackup.everyDays = $0; model.log("settings", "auto_backup_every", "days=\($0)") })) {
                    Text("Daily").tag(1)
                    Text("Every 3 days").tag(3)
                    Text("Weekly").tag(7)
                }
                if let name = AutoBackup.folderName { LabeledContent("Folder", value: name).font(.footnote) }
                Button("Back up now") { model.autoBackupIfDue(force: true) }
            }
        } footer: {
            Text("When you open the app (daily, every 3 days or weekly), a locked backup is saved to the folder you pick (iCloud Drive, On My iPhone or a USB drive). Two files take turns, and a backup is never replaced by one with far fewer entries.")
        }
    }

    private struct PickedFolder: Identifiable {
        let url: URL
        var id: String { url.path }
    }
}

private struct BackupPasswordSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let confirmTwice: Bool
    let restore: Bool
    /// For the automatic daily backup: the password is kept in the Keychain.
    var auto = false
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
                             : auto
                             ? "Kept in this iPhone's Keychain so the daily backup can run. You'll need it to restore on another phone: write it down somewhere safe."
                             : "You'll need it to restore. It isn't saved anywhere, so if you forget it the backup can't be opened.")
                        if confirmTwice && !password.isEmpty && !problem.isEmpty { Text(problem).foregroundStyle(Theme.bad) }
                        if confirmTwice && !again.isEmpty && again != password { Text("Passwords don't match").foregroundStyle(Theme.bad) }
                    }
                }
            }
            .navigationTitle(restore ? "Restore backup?" : auto ? "Password for daily backups" : "Password for this backup")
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
            Section {
                Button("Reset bank SMS status (to test “Did it work?”)") { SmsLog.reset(); model.refreshSmsLog() }
            }
        }
        .navigationTitle("Developer tools")
    }
}
