import Foundation
import KuberLekhCore

/// Swift side of the shared engine (spike). Like Android's EngineHost: every engine call runs on one
/// serial queue (`queue`); results are copied into @Published values on the main queue for SwiftUI.
/// `core` is only ever touched on `queue`.
final class AppModel: ObservableObject {
    @Published private(set) var status = "Opening the encrypted database…"
    @Published private(set) var encryption: String?
    @Published private(set) var encrypted = false
    @Published private(set) var count = 0
    @Published private(set) var monthSpent = "₹0"
    @Published private(set) var toReview = 0
    @Published private(set) var rows: [IosRow] = []
    @Published private(set) var lastAction: String?
    @Published private(set) var failure: String?

    private let queue = DispatchQueue(label: "com.chamansahu.kuberlekh.engine")
    private var core: IosCore?

    init() {
        queue.async { self.open() }
    }

    // MARK: - Spike buttons

    func addSample() {
        run("Sample data added") { core, now in core.addSample(nowMillis: now, offsetMinutes: Self.offsetMinutes) }
    }

    func addChai() {
        run("Added ₹120 chai (spent, cash)") { core, now in core.addCash(paise: 12_000, note: "Chai", received: false, nowMillis: now) }
    }

    func addReceived() {
        run("Added ₹500 from Papa (received)") { core, now in core.addCash(paise: 50_000, note: "Papa", received: true, nowMillis: now) }
    }

    /// The same kind of text a Shortcuts automation will hand over in phase 3 (an invented sample).
    func testBankSMS() {
        queue.async {
            guard let core = self.core else { return }
            let now = IosCore.companion.nowMillis()
            let result = core.logBankMessage(
                id: "spike-\(now)", sender: "AD-HDFCBK",
                text: "Spent Rs.240.00 On HDFC Bank Card 4521 At UDUPI CAFE On 2026-12-22:13:05:11. Not You? Call 18002586161",
                receivedAtMillis: now)
            self.publish(core, action: "Test bank SMS: \(result)")
        }
    }

    /// Closes and reopens the database with the Keychain key: proves the data survives and the key works.
    func reopen() {
        queue.async {
            guard let core = self.core else { return }
            do {
                let n = try core.reopen()
                self.publish(core, action: "Reopened: \(n) entries still there")
            } catch {
                self.fail("Reopen failed: \(error.localizedDescription)")
            }
        }
    }

    func deleteAll() {
        run("Everything deleted") { core, _ in core.deleteAll() }
    }

    // MARK: - Engine plumbing (on `queue` only)

    private static var offsetMinutes: Int32 { Int32(TimeZone.current.secondsFromGMT() / 60) }

    private func run(_ message: String, _ work: @escaping (IosCore, Int64) -> Void) {
        queue.async {
            guard let core = self.core else { return }
            work(core, IosCore.companion.nowMillis())
            self.publish(core, action: message)
        }
    }

    private func open() {
        do {
            let dir = try Self.databaseDirectory()
            let key = try DatabaseKey.loadOrCreate()
            let opened = try IosCore(basePath: dir.path, passphrase: key)
            core = opened
            publish(opened, action: nil)
        } catch {
            fail("Couldn't open the database: \(error.localizedDescription)")
        }
    }

    private func publish(_ core: IosCore, action: String?) {
        let now = IosCore.companion.nowMillis()
        let enc = core.cipherVersion
        let isEncrypted = core.encrypted
        let n = Int(core.count())
        let spent = core.monthSpent(nowMillis: now, offsetMinutes: Self.offsetMinutes)
        let review = Int(core.toReviewCount(nowMillis: now))
        let latest = core.rows(limit: 50)
        DispatchQueue.main.async {
            self.encryption = enc
            self.encrypted = isEncrypted
            self.count = n
            self.monthSpent = spent
            self.toReview = review
            self.rows = latest
            self.status = isEncrypted ? "Open and encrypted" : "Open but NOT encrypted"
            if let action { self.lastAction = action }
        }
    }

    private func fail(_ message: String) {
        DispatchQueue.main.async {
            self.failure = message
            self.status = "Error"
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
