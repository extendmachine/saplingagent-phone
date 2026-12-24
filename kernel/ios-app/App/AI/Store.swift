import Foundation
import Observation
import UIKit

/// Conversations, attachments and model connections on disk.
@MainActor @Observable
final class Store {
    private(set) var conversations: [Conversation] = []
    var currentID: UUID
    var connections: [Connection] { didSet { save(connections, "connections.json") } }
    var selectedConnectionID: UUID? { didSet { UserDefaults.standard.set(selectedConnectionID?.uuidString, forKey: "connection") } }

    @ObservationIgnored let folder: URL
    @ObservationIgnored private var chats: URL { folder.appending(path: "Chats") }
    nonisolated let attachments: URL

    init(folder: URL = .applicationSupportDirectory) {
        self.folder = folder
        attachments = folder.appending(path: "Attachments")
        connections = Self.load(folder.appending(path: "connections.json")) ?? []
        selectedConnectionID = UserDefaults.standard.string(forKey: "connection").flatMap(UUID.init)
        let chats = folder.appending(path: "Chats")
        for directory in [chats, attachments] { try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true) }
        let files = (try? FileManager.default.contentsOfDirectory(at: chats, includingPropertiesForKeys: nil)) ?? []
        let saved = files.compactMap { Self.load($0) as Conversation? }.sorted { $0.updated > $1.updated }
        let first = saved.first ?? Conversation()
        currentID = first.id
        conversations = saved.isEmpty ? [first] : saved
    }

    var connection: Connection? { connections.first { $0.id == selectedConnectionID } ?? connections.first }

    /// Services the user agreed to send their messages and pictures to.
    private(set) var allowedHosts = UserDefaults.standard.stringArray(forKey: "allowedHosts") ?? []

    var needsPermission: Bool { connection?.host.map { !allowedHosts.contains($0) } ?? false }

    func allowConnection() {
        guard let host = connection?.host, !allowedHosts.contains(host) else { return }
        allowedHosts.append(host)
        UserDefaults.standard.set(allowedHosts, forKey: "allowedHosts")
    }

    var current: Conversation { conversation(currentID) }

    func conversation(_ id: UUID) -> Conversation { conversations.first { $0.id == id } ?? Conversation(id: id) }

    func update(_ id: UUID, _ change: (inout Conversation) -> Void) {
        guard let index = conversations.firstIndex(where: { $0.id == id }) else { return }
        change(&conversations[index])
        conversations[index].updated = Date()
        save(conversations[index], "Chats/\(id.uuidString).json")
    }

    /// Model names each service reported, for the picker above the message box.
    private(set) var modelLists: [UUID: [String]] = [:]

    func loadModels() async {
        guard let connection, modelLists[connection.id] == nil, URL(string: connection.baseURL)?.host != nil else { return }
        let client = ModelClient(connection: connection, key: Keychain.read(connection.id), loadImage: { _ in nil })
        // Services list picture and video generators too, which cannot chat.
        let models = (try? await client.models())?.filter { name in !["imagine", "image", "video"].contains { name.lowercased().contains($0) } } ?? []
        if !models.isEmpty { modelLists[connection.id] = models }
    }

    func chooseModel(_ model: String) {
        guard let index = connections.firstIndex(where: { $0.id == connection?.id }) else { return }
        connections[index].model = model
    }

    func rename(_ id: UUID, _ title: String) {
        guard let index = conversations.firstIndex(where: { $0.id == id }) else { return }
        conversations[index].title = title
        save(conversations[index], "Chats/\(id.uuidString).json")
    }

    func newConversation() {
        if let empty = conversations.first(where: { $0.messages.isEmpty }) { currentID = empty.id; return }
        let conversation = Conversation()
        conversations.insert(conversation, at: 0)
        currentID = conversation.id
    }

    func delete(_ id: UUID) {
        for message in conversation(id).messages {
            for block in message.blocks {
                switch block {
                case .image(let name): try? FileManager.default.removeItem(at: attachments.appending(path: name))
                case .toolResult(let result): if let name = result.image { try? FileManager.default.removeItem(at: attachments.appending(path: name)) }
                default: break
                }
            }
        }
        conversations.removeAll { $0.id == id }
        try? FileManager.default.removeItem(at: chats.appending(path: "\(id.uuidString).json"))
        if conversations.isEmpty { conversations = [Conversation()] }
        if currentID == id { currentID = conversations[0].id }
    }

    func saveConnection(_ connection: Connection, key: String) throws {
        try Keychain.write(key, for: connection.id)
        modelLists[connection.id] = nil
        if let index = connections.firstIndex(where: { $0.id == connection.id }) { connections[index] = connection }
        else { connections.append(connection); selectedConnectionID = connection.id }
    }

    func deleteConnection(_ id: UUID) {
        connections.removeAll { $0.id == id }
        Keychain.delete(id)
        if selectedConnectionID == id { selectedConnectionID = connections.first?.id }
    }

    /// Stores a picture as JPEG, at most `side` pixels on its longer side.
    nonisolated func addImage(_ image: UIImage, side: CGFloat = 1568) throws -> String {
        let scale = min(1, side / max(image.size.width * image.scale, image.size.height * image.scale))
        let size = CGSize(width: (image.size.width * image.scale * scale).rounded(), height: (image.size.height * image.scale * scale).rounded())
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let data = UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.8) { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }
        return try addImageData(data)
    }

    nonisolated func addImageData(_ data: Data) throws -> String {
        let name = UUID().uuidString + ".jpg"
        try data.write(to: attachments.appending(path: name), options: .atomic)
        return name
    }

    nonisolated func imageData(_ name: String) -> Data? { try? Data(contentsOf: attachments.appending(path: name)) }

    private func save(_ value: some Encodable, _ name: String) {
        do { try JSONEncoder().encode(value).write(to: folder.appending(path: name), options: .atomic) }
        catch { print("Could not save \(name): \(error)") }
    }

    private static func load<T: Decodable>(_ url: URL) -> T? {
        (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode(T.self, from: $0) }
    }
}
