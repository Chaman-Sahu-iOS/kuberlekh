import Foundation
import Security

/// Personal settings that must stay private (names on your bank accounts), kept in the Keychain on this
/// device only: never synced to iCloud or restored to another phone. Small flags live in `Prefs`.
enum SecureStore {
    private static let service = "com.chamansahu.kuberlekh.settings"
    private static let namesAccount = "owner-names"

    static func ownerNames() -> [String] {
        guard let data = read(namesAccount),
              let names = try? JSONDecoder().decode([String].self, from: data) else { return [] }
        return names
    }

    static func setOwnerNames(_ names: [String]) {
        guard let data = try? JSONEncoder().encode(names) else { return }
        write(namesAccount, data)
    }

    // MARK: - Keychain

    private static func base(_ account: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: account]
    }

    private static func read(_ account: String) -> Data? {
        var q = base(account)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &item) == errSecSuccess else { return nil }
        return item as? Data
    }

    private static func write(_ account: String, _ data: Data) {
        let q = base(account)
        let update: [String: Any] = [kSecValueData as String: data]
        if SecItemUpdate(q as CFDictionary, update as CFDictionary) == errSecItemNotFound {
            var add = q
            add[kSecValueData as String] = data
            add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            SecItemAdd(add as CFDictionary, nil)
        }
    }
}
