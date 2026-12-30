import Foundation
import CryptoKit
import CommonCrypto
import Security
import KuberLekhCore

/// The `.klbackup` crypto on iPhone, same algorithms as Android so backups move both ways:
/// PBKDF2-HMAC-SHA256 (CommonCrypto) → 256-bit key, AES-256-GCM (CryptoKit), random bytes from the
/// system's secure generator. The file layout itself is written once, in the shared core.
final class IosBackupCrypto: NSObject, NativeBackupCrypto {
    func randomBytes(count: Int32) -> Data? {
        var bytes = [UInt8](repeating: 0, count: Int(count))
        guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else { return nil }
        return Data(bytes)
    }

    func deriveKey(password: String, salt: Data, rounds: Int32) -> Data? {
        let pw = Array(password.utf8)
        guard !pw.isEmpty else { return nil }
        let keyLength = 32
        var key = [UInt8](repeating: 0, count: keyLength)
        let status = salt.withUnsafeBytes { s -> Int32 in
            pw.withUnsafeBufferPointer { p -> Int32 in
                p.baseAddress!.withMemoryRebound(to: Int8.self, capacity: pw.count) { pp in
                    CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), pp, pw.count,
                                         s.bindMemory(to: UInt8.self).baseAddress, salt.count,
                                         CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), UInt32(rounds),
                                         &key, keyLength)
                }
            }
        }
        guard status == kCCSuccess else { return nil }
        return Data(key)
    }

    func seal(key: Data, iv: Data, plaintext: Data, associatedData: Data) -> Data? {
        guard let nonce = try? AES.GCM.Nonce(data: iv),
              let box = try? AES.GCM.seal(plaintext, using: SymmetricKey(data: key), nonce: nonce, authenticating: associatedData)
        else { return nil }
        return box.ciphertext + box.tag
    }

    func unseal(key: Data, iv: Data, ciphertext: Data, aad: Data) -> Data? {
        guard ciphertext.count >= 16, let nonce = try? AES.GCM.Nonce(data: iv) else { return nil }
        let body = ciphertext.prefix(ciphertext.count - 16)
        let tag = ciphertext.suffix(16)
        guard let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: body, tag: tag),
              let plain = try? AES.GCM.open(box, using: SymmetricKey(data: key), authenticating: aad)
        else { return nil }
        return plain
    }
}
