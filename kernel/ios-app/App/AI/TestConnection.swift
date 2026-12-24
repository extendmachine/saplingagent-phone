import Foundation

/// The model connection that run.sh builds into local test apps from
/// local-secrets/api-keys/ios-test-ai.json. Builds without that file have none,
/// and remove one that an earlier test build added.
struct TestConnection: Decodable {
    static let id = UUID(uuidString: "5A911A6E-0000-4000-8000-000000000001")!

    var name: String
    var kind: Connection.Kind
    var baseURL: String
    var model: String
    var apiKey: String

    /// URL-safe Base64, because "//" would start a comment in an .xcconfig file.
    static func decode(_ value: String) -> TestConnection? {
        Data(base64Encoded: value.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")).flatMap { try? JSONDecoder().decode(TestConnection.self, from: $0) }
    }

    @MainActor static func install(in store: Store, value: String = Bundle.main.object(forInfoDictionaryKey: "SaplingTestAI") as? String ?? "") {
        let existing = store.connections.first { $0.id == id }
        guard let test = decode(value) else {
            if existing != nil { store.deleteConnection(id) }
            return
        }
        // Keep a model the user picked in the app.
        let model = existing?.baseURL == test.baseURL ? existing!.model : test.model
        do { try store.saveConnection(Connection(id: id, name: test.name, kind: test.kind, baseURL: test.baseURL, model: model), key: test.apiKey) }
        catch { print("The test connection could not be saved: \(error)") }
    }
}
