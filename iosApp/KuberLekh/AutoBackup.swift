import Foundation
import KuberLekhCore

/// Automatic daily backup, same as Android: a locked `.klbackup` written about once a day (when the app
/// comes to the front) into a folder picked once (iCloud Drive, On My iPhone, a USB drive). Two files
/// take turns (…-auto-1 and …-auto-2), so the older one is replaced and a good copy always remains.
///
/// SAFETY: it never replaces a backup with a much smaller one. If this iPhone suddenly has far fewer
/// entries than the last backup (data lost, or a bug), it stops and says so. The password lives in the
/// Keychain (this device only); the folder is a security-scoped bookmark in UserDefaults.
enum AutoBackup {
    static let names = ["KuberLekh-auto-1.klbackup", "KuberLekh-auto-2.klbackup"]
    /// A few hours' slack, so "daily" still runs if the app is opened a bit earlier than yesterday.
    private static let slack: Int64 = 4 * 3_600_000

    /// How often: 1 (daily), 3 or 7 days.
    static var everyDays: Int {
        get { let v = d.integer(forKey: "autoBackupEveryDays"); return [1, 3, 7].contains(v) ? v : 1 }
        set { d.set(newValue, forKey: "autoBackupEveryDays") }
    }
    private static let d = UserDefaults.standard

    static var isOn: Bool { d.data(forKey: "autoBackupFolder") != nil && SecureStore.autoBackupPassword() != nil }

    static var lastAt: Int64 { Int64(d.double(forKey: "autoBackupLastAt")) }
    static var lastCount: Int { d.integer(forKey: "autoBackupLastCount") }

    static func due(now: Int64) -> Bool { isOn && now - lastAt >= Int64(everyDays) * 86_400_000 - slack }

    /// The picked folder's name, for Settings.
    static var folderName: String? { folderURL()?.lastPathComponent }

    /// Turns it on: remembers the folder (picked in Files) and the password. Returns a problem, or nil.
    static func turnOn(folder: URL, password: String) -> String? {
        let scoped = folder.startAccessingSecurityScopedResource()
        defer { if scoped { folder.stopAccessingSecurityScopedResource() } }
        guard let bookmark = try? folder.bookmarkData() else { return "Couldn't keep access to that folder. Pick another one." }
        d.set(bookmark, forKey: "autoBackupFolder")
        SecureStore.setAutoBackupPassword(password)
        d.set(0.0, forKey: "autoBackupLastAt") // back up at once
        return nil
    }

    static func turnOff() {
        d.removeObject(forKey: "autoBackupFolder")
        SecureStore.setAutoBackupPassword(nil)
    }

    static func markDone(now: Int64, count: Int) {
        d.set(Double(now), forKey: "autoBackupLastAt")
        d.set(count, forKey: "autoBackupLastCount")
    }

    /// Why this backup must not replace the last one, or nil. [force]: the user tapped Back up now.
    static func pauseReason(count: Int, force: Bool) -> String? {
        let last = lastCount
        guard !force, last >= 20, count < last / 2 else { return nil }
        return "Automatic backup paused: this iPhone has \(count) entries but the last backup had \(last). It won't replace that backup. If the drop is expected, tap Back up now."
    }

    /// Writes [data] over the older of the two files in the folder (or creates one).
    static func write(_ data: Data) throws {
        guard let folder = folderURL() else { throw AutoBackupError.noFolder }
        let scoped = folder.startAccessingSecurityScopedResource()
        defer { if scoped { folder.stopAccessingSecurityScopedResource() } }
        func modified(_ name: String) -> Date? {
            (try? folder.appendingPathComponent(name).resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate
        }
        let target = names.first { modified($0) == nil }
            ?? names.min { (modified($0) ?? .distantPast) < (modified($1) ?? .distantPast) }!
        var coordError: NSError?
        var writeError: Error?
        NSFileCoordinator().coordinate(writingItemAt: folder.appendingPathComponent(target), options: .forReplacing, error: &coordError) { url in
            do { try data.write(to: url, options: .atomic) } catch { writeError = error }
        }
        if let e = coordError { throw e }
        if let e = writeError { throw e }
    }

    private static func folderURL() -> URL? {
        guard let bookmark = d.data(forKey: "autoBackupFolder") else { return nil }
        var stale = false
        guard let url = try? URL(resolvingBookmarkData: bookmark, bookmarkDataIsStale: &stale) else { return nil }
        if stale, let fresh = try? url.bookmarkData() { d.set(fresh, forKey: "autoBackupFolder") }
        return url
    }
}

enum AutoBackupError: LocalizedError {
    case noFolder
    var errorDescription: String? { "Automatic backup can't reach its folder any more. Turn it off and on to pick the folder again." }
}
