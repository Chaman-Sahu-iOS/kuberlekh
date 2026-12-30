import AppIntents
import CryptoKit
import Foundation

/// "Log bank message": the action a Shortcuts automation runs when a bank SMS arrives. iPhone apps
/// can't read SMS, so the automation hands the message over; it then goes through the same filter,
/// templates and matching as on Android. Runs in the background without opening the app.
///
/// SECURITY: the message is used only to pull out amount, payee and date; it isn't stored. OTPs,
/// chats and promotions are dropped by the shared filter. Nothing about the message is returned.
struct LogBankMessageIntent: AppIntent {
    static var title: LocalizedStringResource = "Log bank message"
    static var description = IntentDescription(
        "Adds a bank or card SMS to KuberLekh. Use it in a Shortcuts automation for Messages.")
    static var openAppWhenRun: Bool = false

    @Parameter(title: "Message", description: "The SMS text (Shortcut Input).")
    var message: String

    @Parameter(title: "Sender", description: "Who sent it, like AD-HDFCBK (Shortcut Input → Sender).", default: "")
    var sender: String

    static var parameterSummary: some ParameterSummary {
        Summary("Log \(\.$message) from \(\.$sender)")
    }

    func perform() async throws -> some IntentResult & ReturnsValue<String> {
        let result = await AppModel.shared.logBankMessage(sender: sender, text: message)
        return .result(value: result)
    }
}

/// Makes the action easy to find in Shortcuts.
struct KuberLekhShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: LogBankMessageIntent(),
                    phrases: ["Log bank message in \(.applicationName)"],
                    shortTitle: "Log bank message",
                    systemImageName: "indianrupeesign.circle")
    }
}

/// Small, non-personal record of what the automation did, for the setup screen:
/// when the last message came and how many were added. Never the message or amount.
enum SmsLog {
    private static let d = UserDefaults.standard

    static var lastAt: Double { d.double(forKey: "smsLastAt") }
    static var added: Int { d.integer(forKey: "smsAdded") }
    static var received: Int { d.integer(forKey: "smsReceived") }

    static func record(_ result: String) {
        d.set(Date().timeIntervalSince1970 * 1000, forKey: "smsLastAt")
        d.set(received + 1, forKey: "smsReceived")
        if result == "added" { d.set(added + 1, forKey: "smsAdded") }
    }

    static func reset() {
        ["smsLastAt", "smsAdded", "smsReceived", "smsRecent"].forEach { d.removeObject(forKey: $0) }
    }

    /// The same SMS can trigger two automations ("Rs" and "INR" in one message). Keeps a one-way hash
    /// of each message for 10 minutes so a repeat is ignored. Returns true if it was seen already.
    static func seenRecently(sender: String, text: String) -> Bool {
        let hash = SHA256.hash(data: Data((sender + "\n" + text).utf8)).map { String(format: "%02x", $0) }.joined()
        let now = Date().timeIntervalSince1970
        var recent = (d.dictionary(forKey: "smsRecent") as? [String: Double] ?? [:]).filter { now - $0.value < 600 }
        let seen = recent[hash] != nil
        recent[hash] = now
        d.set(recent, forKey: "smsRecent")
        return seen
    }
}
