import Foundation
import Security

/// API keys, one per connection. They never leave this device and are not in backups to other devices.
enum Keychain {
    private static func query(_ account: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "saplingagent.api-key", kSecAttrAccount as String: account]
    }

    static func read(_ id: UUID) -> String {
        var query = query(id.uuidString)
        query[kSecReturnData as String] = true
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess, let data = result as? Data else { return "" }
        return String(decoding: data, as: UTF8.self)
    }

    static func write(_ value: String, for id: UUID) throws {
        delete(id)
        if value.isEmpty { return }
        var item = query(id.uuidString)
        item[kSecValueData as String] = Data(value.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(item as CFDictionary, nil)
        guard status == errSecSuccess else { throw AppError(String(localized: "The key could not be saved (\(Int(status))).")) }
    }

    static func delete(_ id: UUID) { SecItemDelete(query(id.uuidString) as CFDictionary) }
}
