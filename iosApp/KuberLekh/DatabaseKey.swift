import Foundation
import Security

/// The database passphrase: 32 random bytes, created once, kept only in the Keychain on this device.
///
/// SECURITY: `AfterFirstUnlockThisDeviceOnly` — never synced to iCloud or restored to another phone,
/// readable in the background after the first unlock (so the SMS action can run while locked later).
enum DatabaseKey {
    private static let service = "com.chamansahu.kuberlekh.database"
    private static let account = "sqlcipher-key"

    static func loadOrCreate() throws -> String {
        if let existing = try read() { return existing }
        var bytes = [UInt8](repeating: 0, count: 32)
        guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else {
            throw KeyError.random
        }
        let hex = bytes.map { String(format: "%02x", $0) }.joined()
        bytes.resetBytes(in: 0..<bytes.count)
        let add: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            kSecValueData as String: Data(hex.utf8),
        ]
        let status = SecItemAdd(add as CFDictionary, nil)
        guard status == errSecSuccess else { throw KeyError.keychain(status) }
        return hex
    }

    private static func read() throws -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &item)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess, let data = item as? Data else { throw KeyError.keychain(status) }
        return String(data: data, encoding: .utf8)
    }

    enum KeyError: Error {
        case random
        case keychain(OSStatus)
    }
}

private extension Array where Element == UInt8 {
    mutating func resetBytes(in range: Range<Int>) { for i in range { self[i] = 0 } }
}
