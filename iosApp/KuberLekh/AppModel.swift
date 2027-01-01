import Foundation
import SwiftUI
import UIKit
import KuberLekhCore

enum AppTab: Hashable { case home, activity, add, split, insights }

/// Swift side of the shared engine, like Android's EngineHost + AppState.
///
/// Every engine call runs on one serial queue (`queue`); `core` is only touched there. After each
/// change the screens' data is rebuilt there and published on the main queue for SwiftUI.
///
/// `@unchecked Sendable`: the compiler can't see that discipline, but it is what keeps the class
/// safe to hand to the engine queue from `async` calls (`read`, `change`).
final class AppModel: ObservableObject, @unchecked Sendable {
    // Opening
    @Published private(set) var ready = false
    @Published private(set) var failure: String?
    @Published private(set) var encryption: String?
    @Published private(set) var encrypted = false

    // Screens
    @Published private(set) var home: UiHome?
    @Published private(set) var activity: UiActivity?
    @Published private(set) var reviewCount = 0
    /// Payments that may be a settle-up (badge on Split).
    @Published private(set) var settleQuestions = 0
    @Published private(set) var count = 0
    /// Bumped after every change, so open pages (details, search) reload.
    @Published private(set) var version = 0

    // Pickers (change only when you add a category)
    @Published private(set) var spendCategories: [UiCategory] = []
    @Published private(set) var moneyInCategories: [UiCategory] = []
    @Published private(set) var frequentCategories: [UiCategory] = []
    @Published private(set) var categoryGroups: [UiOption] = []
    @Published private(set) var groupOptions: [UiOption] = []
    @Published private(set) var modeOptions: [UiOption] = []
    @Published private(set) var monthOptions: [UiOption] = []
    @Published private(set) var customCategories: [UiCategory] = []
    @Published private(set) var knownAccounts: [UiOption] = []
    /// Bank SMS handed over by the Shortcuts automation (counts and time only, never content).
    @Published private(set) var smsReceived = SmsLog.received
    @Published private(set) var smsAdded = SmsLog.added
    @Published private(set) var smsLastAt = SmsLog.lastAt

    // Bottom message ("Deleted · Undo")
    @Published private(set) var notice: UiNotice?
    private var noticeToken = UUID()

    @Published var tab: AppTab = .home
    @Published var showSettings = false
    /// Opens the one file picker for a friend's split update (on the Split tab), from any split screen.
    @Published var splitImportRequested = false
    /// Paired friends a split change just affected: RootView offers "Send update" at once.
    @Published var splitSendPrompt: [UiOption] = []

    /// One model for the whole app process: the screens and the "Log bank message" action (which can
    /// run in the background without the screens) share the same engine and queue.
    static let shared = AppModel()

    private let queue = DispatchQueue(label: "com.chamansahu.kuberlekh.engine")
    private var core: IosCore?

    init() {
        queue.async { self.open() }
    }

    static var now: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    static var offsetMinutes: Int32 { Int32(TimeZone.current.secondsFromGMT() / 60) }

    // MARK: - Calls from the screens

    /// Runs a change on the engine queue, then refreshes every screen and shows its message.
    func perform(_ work: @escaping (UiCore) -> Void) {
        queue.async {
            guard let core = self.core else { return }
            core.ui.offsetMinutes = Self.offsetMinutes
            work(core.ui)
            self.publish(core)
        }
    }

    /// Reads something for one page (details, search) without changing anything.
    func read<T>(_ work: @escaping (UiCore) -> T) async -> T? {
        await withCheckedContinuation { cont in
            queue.async {
                guard let core = self.core else { cont.resume(returning: nil); return }
                cont.resume(returning: work(core.ui))
            }
        }
    }

    /// Like [perform], for a change whose result the screen needs (e.g. the new category's id).
    func change<T>(_ work: @escaping (UiCore) -> T) async -> T? {
        await withCheckedContinuation { cont in
            queue.async {
                guard let core = self.core else { cont.resume(returning: nil); return }
                let result = work(core.ui)
                self.publish(core)
                cont.resume(returning: result)
            }
        }
    }

    func undo() {
        notice = nil
        perform { $0.undo() }
    }

    func dismissNotice() {
        notice = nil
        queue.async { self.core?.ui.noticeDismissed() }
    }

    // MARK: - Settings

    /// Saves the names on your bank accounts (Keychain) and re-marks drafts; returns the cleaned list.
    func saveOwnerNames(_ names: [String]) async -> [String] {
        await change { ui -> [String] in
            let clean = ui.cleanNames(names: names)
            SecureStore.setOwnerNames(clean)
            _ = ui.setOwnerNames(names: clean, announce: true)
            ui.logEvent(level: "INFO", feature: "settings", name: "names_saved", detail: "count=\(clean.count)")
            return clean
        } ?? names
    }

    /// The locked backup file. Throws with a message to show.
    func backupFile(password: String) async throws -> Data {
        let names = SecureStore.ownerNames()
        let result: Result<Data, Error>? = await read { ui in
            Result { try IosBackup.shared.save(ui: ui, password: password, ownerNames: names, nowMillis: Self.now, crypto: IosBackupCrypto()) }
        }
        guard let result else { throw BackupError.notOpen }
        return try result.get()
    }

    /// Replaces everything with the backup; returns how many transactions came back.
    /// Throws with a message to show (wrong password…).
    func restore(_ file: Data, password: String) async throws -> Int {
        let result: Result<Int, Error>? = await change { ui in
            Result {
                let r = try IosBackup.shared.restore(ui: ui, file: file, password: password, crypto: IosBackupCrypto())
                SecureStore.setOwnerNames(r.ownerNames)
                return Int(r.count)
            }
        }
        guard let result else { throw BackupError.notOpen }
        return try result.get()
    }

    func csvFile() async -> Data {
        log("backup", "csv")
        return await read { IosBackup.shared.csv(ui: $0) } ?? Data()
    }

    // MARK: - Send report

    /// "0.1.1 (2)".
    static var appVersion: String {
        let info = Bundle.main.infoDictionary
        return "\(info?["CFBundleShortVersionString"] as? String ?? "?") (\(info?["CFBundleVersion"] as? String ?? "?"))"
    }

    /// A text file with usage, capture health and the log (no personal data) to share with the developer.
    /// "iOS 18.2 · iPhone15,2": phone model and system only, nothing personal.
    static var deviceLine: String {
        var sys = utsname(); uname(&sys)
        let model = withUnsafeBytes(of: &sys.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
        return "iOS \(UIDevice.current.systemVersion) · \(model)"
    }

    /// The report text (shown to the user first) and the file that gets shared. No personal data.
    func report() async -> (url: URL, text: String)? {
        let app = "\(Self.appVersion) iPhone"
        let device = Self.deviceLine
        let now = Self.now
        guard let text = await read({ $0.logReport(nowMillis: now, app: app, device: device) }) else { return nil }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("reports", isDirectory: true)
        try? FileManager.default.removeItem(at: dir) // only older reports live here
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let url = dir.appendingPathComponent("kuberlekh-report.txt")
            try Data(text.utf8).write(to: url, options: [.atomic, .completeFileProtection])
            return (url, text)
        } catch {
            return nil
        }
    }

    /// "Ask a question": a mailto link with the support address; the body holds only app version and phone model.
    func questionURL() async -> URL? {
        let app = "\(Self.appVersion) iPhone"
        let device = Self.deviceLine
        guard let body = await read({ $0.questionBody(app: app, device: device) }) else { return nil }
        var parts = URLComponents()
        parts.scheme = "mailto"
        parts.path = "chamansahu.dev@gmail.com"
        parts.queryItems = [URLQueryItem(name: "subject", value: "KuberLekh question"), URLQueryItem(name: "body", value: body)]
        log("app", "question_opened")
        return parts.url
    }

    // MARK: - Automatic daily backup (AutoBackup.swift)

    /// Writes the automatic backup when a day has passed (the app came to the front), or now if [force].
    /// Never runs while saved data couldn't be opened, and never replaces a much bigger backup.
    func autoBackupIfDue(force: Bool = false) {
        let now = Self.now
        guard AutoBackup.isOn, force || AutoBackup.due(now: now), ready, failure == nil,
              let password = SecureStore.autoBackupPassword() else { return }
        let names = SecureStore.ownerNames()
        Task {
            let made: Result<(Data, Int), Error>? = await read { ui in
                Result {
                    let count = Int(ui.count())
                    if let reason = AutoBackup.pauseReason(count: count, force: force) { throw AutoBackupPause(message: reason) }
                    if count == 0 && !force { throw AutoBackupPause(message: "") } // nothing to protect yet
                    let data = try IosBackup.shared.save(ui: ui, password: password, ownerNames: names, nowMillis: now, crypto: IosBackupCrypto())
                    return (data, count)
                }
            }
            switch made {
            case .success(let (data, count)):
                do {
                    try AutoBackup.write(data)
                    AutoBackup.markDone(now: now, count: count)
                    Prefs.lastBackupAt = now
                    log("backup", "auto_saved")
                    if force { perform { $0.say(text: "Backup saved to your folder.") } }
                } catch {
                    log("backup", "auto_failed", "step=write", level: "WARN")
                    let text = (error as? LocalizedError)?.errorDescription ?? "Automatic backup didn't finish. It will try again next time."
                    perform { $0.say(text: text) }
                }
            case .failure(let error as AutoBackupPause):
                if !error.message.isEmpty {
                    log("backup", "auto_paused", level: "WARN")
                    perform { $0.say(text: error.message) }
                }
            case .failure:
                log("backup", "auto_failed", "step=seal", level: "WARN")
            case nil:
                break
            }
        }
    }

    // MARK: - Split sync with a friend's phone (no internet)

    /// A new pairing code to show; nothing is kept until `splitEnterCode`.
    func splitNewCode() async -> String {
        await read { IosSplit.shared.newPairCode(ui: $0, crypto: IosBackupCrypto()) } ?? ""
    }

    /// Keeps a pairing code (shown here and scanned by the friend, or scanned/typed from theirs). "" or the problem.
    func splitEnterCode(_ personId: String, _ code: String) async -> String {
        await change { IosSplit.shared.enterPairCode(ui: $0, personId: personId, code: code, crypto: IosBackupCrypto()) } ?? "Couldn't pair. Try again."
    }

    /// The encrypted update for this friend, written to a temporary file to share; nil if not paired.
    func splitUpdateFile(_ personId: String) async -> URL? {
        let now = Self.now
        guard let data = await change({ IosSplit.shared.exportFile(ui: $0, personId: personId, nowMillis: now, crypto: IosBackupCrypto()) }),
              !data.isEmpty else { return nil }
        let name = await read { $0.split.exportFileName(nowMillis: now) } ?? "kuberlekh-update.klsplit"
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("split", isDirectory: true)
        try? FileManager.default.removeItem(at: dir) // only older update files live here
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let url = dir.appendingPathComponent(name)
            try data.write(to: url, options: [.atomic, .completeFileProtection])
            return url
        } catch {
            return nil
        }
    }

    /// After a split, settle-up or "paid for me": offer to send the update to paired friends (fewer taps).
    /// Waits a moment so the sheet that made the change has closed.
    func offerSend(_ personIds: [String]) {
        Task {
            let paired = await read { $0.split.pairedAmong(personIds: personIds) } ?? []
            guard !paired.isEmpty else { return }
            try? await Task.sleep(nanoseconds: 700_000_000)
            await MainActor.run { self.splitSendPrompt = paired }
        }
    }

    /// Imports a friend's update picked in Files; the notice says what changed (or what's wrong).
    func importSplitUpdate(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        guard size <= 5 * 1024 * 1024, let data = try? Data(contentsOf: url) else {
            perform { $0.say(text: "Couldn't read that file.") }
            return
        }
        perform { _ = IosSplit.shared.importFile(ui: $0, file: data, nowMillis: Self.now, crypto: IosBackupCrypto()) }
    }

    /// After the backup file was saved where you chose.
    func backupSaved() {
        Prefs.lastBackupAt = Self.now
        log("backup", "saved")
        perform { $0.say(text: "Backup saved. Keep the password safe: it can't be recovered.") }
    }

    enum BackupError: LocalizedError {
        case notOpen
        var errorDescription: String? { "Your data isn't open yet. Try again in a moment." }
    }

    // MARK: - Bank statement

    /// Reads a statement file (CSV or .xlsx) off the main thread and adds what the app missed.
    /// [account] is a key from `knownAccounts` ("1234|SBI"), or "" when not sure. Returns the line to show.
    func importStatement(_ data: Data, name: String, account: String) async -> String {
        let content = await Task.detached(priority: .userInitiated) { StatementFile.read(data, name: name) }.value
        switch content {
        case .unsupported(let why):
            return why
        case .csv(let text):
            return await change { $0.importStatementCsv(text: text, account: account) } ?? BackupError.notOpen.localizedDescription
        case .rows(let rows):
            return await change { $0.importStatementRows(rows: rows, account: account) } ?? BackupError.notOpen.localizedDescription
        }
    }

    // MARK: - Bank SMS from Shortcuts

    /// A bank SMS from the Shortcuts automation. Returns "added", "matched", "skipped", "unknown",
    /// "held", "repeat" (same message within 10 minutes) or "not ready".
    func logBankMessage(sender: String, text: String) async -> String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "skipped" }
        if SmsLog.seenRecently(sender: sender, text: trimmed) {
            log("capture", "repeat", "source=SMS")
            return "repeat"
        }
        let id = "ios-" + UUID().uuidString
        let result = await change { $0.logBankMessage(id: id, sender: sender, text: trimmed, receivedAtMillis: Self.now) } ?? "not ready"
        SmsLog.record(result)
        await MainActor.run { refreshSmsLog() }
        return result
    }

    /// Re-reads the automation's counts (also when the app comes back to the front).
    func refreshSmsLog() {
        smsReceived = SmsLog.received
        smsAdded = SmsLog.added
        smsLastAt = SmsLog.lastAt
    }

    /// Developer tools (the old spike screen) need the raw core.
    func withCore(_ work: @escaping (IosCore) -> Void) {
        queue.async {
            guard let core = self.core else { return }
            work(core)
            self.publish(core)
        }
    }

    // MARK: - Engine plumbing (on `queue` only)

    /// If opening failed (e.g. a Shortcuts action ran before the iPhone was first unlocked after a
    /// restart, when the key and file are still locked), try again when the app comes to the front.
    /// Never deletes anything: a failure only shows an error.
    func retryOpenIfNeeded() {
        queue.async {
            guard self.core == nil else { return }
            DispatchQueue.main.async { self.failure = nil }
            self.open()
        }
    }

    private func open() {
        do {
            let dir = try Self.databaseDirectory()
            let key = try DatabaseKey.loadOrCreate()
            let opened = try IosCore(basePath: dir.path, passphrase: key, offsetMinutes: Self.offsetMinutes)
            _ = opened.ui.setOwnerNames(names: SecureStore.ownerNames(), announce: false)
            attachLog(opened, dir: dir)
            core = opened
            // An earlier attempt failed (e.g. before first unlock): note it now that the log is open.
            if let cause = UserDefaults.standard.string(forKey: "pendingOpenFailure") {
                opened.ui.logEvent(level: "ERROR", feature: "data", name: "open_failed", detail: "cause=\(cause)")
                UserDefaults.standard.removeObject(forKey: "pendingOpenFailure")
            }
            opened.ui.logEvent(level: "INFO", feature: "app", name: "start", detail: "")
            publish(opened)
        } catch {
            let e = error as NSError
            UserDefaults.standard.set("\(e.domain)-\(e.code)".replacingOccurrences(of: " ", with: "_"), forKey: "pendingOpenFailure")
            DispatchQueue.main.async {
                self.failure = "Couldn't open the database: \(error.localizedDescription)"
            }
        }
    }

    // MARK: - Analytics and logs (on this iPhone only, no personal data)

    /// Records an app event. Runs on the engine queue like everything else that touches the core.
    func log(_ feature: String, _ name: String, _ detail: String = "", level: String = "INFO") {
        queue.async { self.core?.ui.logEvent(level: level, feature: feature, name: name, detail: detail) }
    }

    /// Loads the saved log and keeps the file in step: one line appended per event; rewritten when
    /// old events are dropped. Same file protection as the database folder.
    private func attachLog(_ core: IosCore, dir: URL) {
        let url = dir.appendingPathComponent("events.log")
        if let text = try? String(contentsOf: url, encoding: .utf8) {
            core.log.load(lines: text.split(separator: "\n").map(String.init))
        }
        let book = core.log
        book.onRecord = { e in Self.append(LogBook.companion.encode(e: e) + "\n", to: url) }
        book.onCompact = {
            let text = book.lines().joined(separator: "\n") + "\n"
            try? text.write(to: url, atomically: true, encoding: .utf8)
        }
    }

    private static func append(_ line: String, to url: URL) {
        let data = Data(line.utf8)
        if let h = try? FileHandle(forWritingTo: url) {
            defer { try? h.close() }
            _ = try? h.seekToEnd()
            try? h.write(contentsOf: data)
        } else {
            try? data.write(to: url)
        }
    }

    private func publish(_ core: IosCore) {
        let ui = core.ui
        let now = Self.now
        let home = ui.home(nowMillis: now, lastBackupMillis: Prefs.lastBackupAt)
        let activity = ui.activity(nowMillis: now)
        let settle = Int(ui.split.questionCount(nowMillis: now))
        let n = Int(ui.count())
        let notice = ui.takeNotice()
        let spend = ui.spendCategories()
        let moneyIn = ui.moneyInCategories()
        let frequent = ui.frequent()
        let groups = ui.categoryGroups()
        let groupOptions = ui.groupOptions()
        let modes = ui.modeOptions()
        let months = ui.monthOptions(nowMillis: now)
        let custom = ui.customCategories()
        let accounts = ui.knownAccounts()
        let enc = core.cipherVersion
        let isEncrypted = core.encrypted
        DispatchQueue.main.async {
            self.home = home
            self.activity = activity
            self.reviewCount = Int(activity.reviewCount)
            self.settleQuestions = settle
            self.count = n
            self.spendCategories = spend
            self.moneyInCategories = moneyIn
            self.frequentCategories = frequent
            self.categoryGroups = groups
            self.groupOptions = groupOptions
            self.modeOptions = modes
            self.monthOptions = months
            self.customCategories = custom
            self.knownAccounts = accounts
            self.encryption = enc
            self.encrypted = isEncrypted
            self.version += 1
            self.ready = true
            if let notice { self.show(notice) }
        }
    }

    private func show(_ n: UiNotice) {
        notice = n
        let token = UUID()
        noticeToken = token
        let seconds: UInt64 = n.canUndo ? 6 : 4
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: seconds * 1_000_000_000)
            if self.noticeToken == token { self.dismissNotice() }
        }
    }

    /// Application Support/KuberLekh: app-private, excluded from iCloud/computer backups (the app has
    /// its own password-locked backup), files protected until the phone is first unlocked after a restart.
    private static func databaseDirectory() throws -> URL {
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        var dir = base.appendingPathComponent("KuberLekh", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true,
                attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try dir.setResourceValues(values)
        return dir
    }
}

/// Small, non-personal settings (seen-tips flags, last backup time). No amounts, names or messages.
/// A reason the automatic backup didn't run (shown when not empty).
struct AutoBackupPause: Error { let message: String }

enum Prefs {
    private static let d = UserDefaults.standard

    static var lastBackupAt: Int64 {
        get { Int64(d.double(forKey: "lastBackupAt")) }
        set { d.set(Double(newValue), forKey: "lastBackupAt") }
    }

    static func tipSeen(_ tip: Tip) -> Bool { d.bool(forKey: "tip_\(tip.rawValue)") }
    static func setTipSeen(_ tip: Tip) { d.set(true, forKey: "tip_\(tip.rawValue)") }
    static func resetTips() { Tip.allCases.forEach { d.removeObject(forKey: "tip_\($0.rawValue)") } }
}
