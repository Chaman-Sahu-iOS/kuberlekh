import Foundation
import SwiftUI
import KuberLekhCore

enum AppTab: Hashable { case home, activity, add, split, insights }

/// Swift side of the shared engine, like Android's EngineHost + AppState.
///
/// Every engine call runs on one serial queue (`queue`); `core` is only touched there. After each
/// change the screens' data is rebuilt there and published on the main queue for SwiftUI.
final class AppModel: ObservableObject {
    // Opening
    @Published private(set) var ready = false
    @Published private(set) var failure: String?
    @Published private(set) var encryption: String?
    @Published private(set) var encrypted = false

    // Screens
    @Published private(set) var home: UiHome?
    @Published private(set) var activity: UiActivity?
    @Published private(set) var reviewCount = 0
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

    // Bottom message ("Deleted · Undo")
    @Published private(set) var notice: UiNotice?
    private var noticeToken = UUID()

    @Published var tab: AppTab = .home
    @Published var showSettings = false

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

    /// Developer tools (the old spike screen) need the raw core.
    func withCore(_ work: @escaping (IosCore) -> Void) {
        queue.async {
            guard let core = self.core else { return }
            work(core)
            self.publish(core)
        }
    }

    // MARK: - Engine plumbing (on `queue` only)

    private func open() {
        do {
            let dir = try Self.databaseDirectory()
            let key = try DatabaseKey.loadOrCreate()
            let opened = try IosCore(basePath: dir.path, passphrase: key, offsetMinutes: Self.offsetMinutes)
            core = opened
            publish(opened)
        } catch {
            DispatchQueue.main.async {
                self.failure = "Couldn't open the database: \(error.localizedDescription)"
            }
        }
    }

    private func publish(_ core: IosCore) {
        let ui = core.ui
        let now = Self.now
        let home = ui.home(nowMillis: now, lastBackupMillis: Prefs.lastBackupAt)
        let activity = ui.activity(nowMillis: now)
        let n = Int(ui.count())
        let notice = ui.takeNotice()
        let spend = ui.spendCategories()
        let moneyIn = ui.moneyInCategories()
        let frequent = ui.frequent()
        let groups = ui.categoryGroups()
        let groupOptions = ui.groupOptions()
        let modes = ui.modeOptions()
        let months = ui.monthOptions(nowMillis: now)
        let enc = core.cipherVersion
        let isEncrypted = core.encrypted
        DispatchQueue.main.async {
            self.home = home
            self.activity = activity
            self.reviewCount = Int(activity.reviewCount)
            self.count = n
            self.spendCategories = spend
            self.moneyInCategories = moneyIn
            self.frequentCategories = frequent
            self.categoryGroups = groups
            self.groupOptions = groupOptions
            self.modeOptions = modes
            self.monthOptions = months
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
