import Foundation
import Observation

/// The user's Clash profiles. They hold server passwords, so they stay in the app's private folder,
/// where neither the page project nor the AI's file tools reach.
@MainActor @Observable
final class ClashProfiles {
    struct Profile: Codable, Identifiable, Equatable {
        var id = UUID()
        var name: String
        /// Set for profiles that came from a subscription link.
        var link: URL?
        var updated = Date()
    }

    private struct Index: Codable { var profiles: [Profile] = []; var selected: UUID? }

    static let shared = ClashProfiles(folder: URL.applicationSupportDirectory.appending(path: "ClashProfiles"))
    private let folder: URL
    private var index: Index { didSet { save() } }

    var profiles: [Profile] { index.profiles }
    var selected: Profile? { index.profiles.first { $0.id == index.selected } }
    /// What the VPN gets: the profile in use, or nothing for the loopback alone.
    var selectedText: Data { selected.flatMap { try? Data(contentsOf: file($0.id)) } ?? Data() }

    init(folder: URL) {
        self.folder = folder
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        index = (try? JSONDecoder().decode(Index.self, from: Data(contentsOf: folder.appending(path: "index.json")))) ?? Index()
    }

    private func save() { try? JSONEncoder().encode(index).write(to: folder.appending(path: "index.json"), options: .atomic) }
    private func file(_ id: UUID) -> URL { folder.appending(path: "\(id.uuidString).yaml") }

    func select(_ id: UUID?) { index.selected = id }

    func delete(_ id: UUID) {
        try? FileManager.default.removeItem(at: file(id))
        index.profiles.removeAll { $0.id == id }
        if index.selected == id { index.selected = nil }
    }

    /// Adds a profile and puts it to use.
    @discardableResult
    func add(_ data: Data, name: String, link: URL? = nil) throws -> Profile {
        try Self.check(data)
        let profile = Profile(name: name.isEmpty ? "Clash" : name, link: link)
        try data.write(to: file(profile.id), options: .atomic)
        index.profiles.append(profile)
        index.selected = profile.id
        return profile
    }

    func add(file url: URL) throws {
        let isScoped = url.startAccessingSecurityScopedResource()
        defer { if isScoped { url.stopAccessingSecurityScopedResource() } }
        try add(Data(contentsOf: url), name: url.deletingPathExtension().lastPathComponent)
    }

    func add(link text: String) async throws {
        guard let link = URL(string: text.trimmingCharacters(in: .whitespacesAndNewlines)), ["http", "https"].contains(link.scheme), link.host() != nil else {
            throw AppError(tr("This is not a web link."))
        }
        let (data, name) = try await Self.download(link)
        try add(data, name: name ?? link.host() ?? "", link: link)
    }

    func update(_ profile: Profile) async throws {
        guard let link = profile.link else { return }
        let (data, _) = try await Self.download(link)
        try Self.check(data)
        try data.write(to: file(profile.id), options: .atomic)
        if let at = index.profiles.firstIndex(where: { $0.id == profile.id }) { index.profiles[at].updated = Date() }
    }

    /// Services choose the format by the name of the program that asks.
    private static func download(_ link: URL) async throws -> (Data, String?) {
        var request = URLRequest(url: link, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 30)
        request.setValue("clash.meta", forHTTPHeaderField: "User-Agent")
        let (data, response) = try await URLSession(configuration: .ephemeral).data(for: request)
        if let status = (response as? HTTPURLResponse)?.statusCode, status != 200 { throw AppError(tr("The link answered with error \(status).")) }
        let name = response.suggestedFilename.map { ($0 as NSString).deletingPathExtension }
        return (data, name == "Unknown" ? nil : name)
    }

    /// The core checks the rest when the VPN starts.
    static func check(_ data: Data) throws {
        guard let text = String(data: data, encoding: .utf8),
              text.range(of: #"(?m)^\s*["']?(proxies|proxy-providers)["']?\s*:"#, options: .regularExpression) != nil
        else { throw AppError(tr("This is not a Clash profile. It needs a YAML file with proxies.")) }
        guard data.count < 4_000_000 else { throw AppError(tr("This profile is too large for an iPhone VPN.")) }
    }
}

/// A proxy group of the running profile, as ClashCore/core/clash.go describes it.
struct ClashGroup: Decodable, Identifiable {
    struct Node: Decodable, Identifiable { var name: String; var delay: Int?; var id: String { name } }
    var name: String
    var now: String
    var selectable: Bool
    var nodes: [Node]
    var id: String { name }
}
