import Foundation

/// The user's page project: plain web files in Documents/Project, also visible in the Files app.
struct ProjectFiles {
    struct Checkpoint: Identifiable, Equatable {
        var id: String
        var date: Date
        var note: String
    }

    static let maxTextSize = 2_000_000
    private static let keptCheckpoints = 40

    let root: URL
    let checkpoints: URL
    private var manager: FileManager { .default }

    init(root: URL = .documentsDirectory.appending(path: "Project"),
         checkpoints: URL = .applicationSupportDirectory.appending(path: "Checkpoints")) {
        self.root = root.resolvingSymlinksInPath()
        self.checkpoints = checkpoints
    }

    /// Copies the starter page on the first launch.
    func prepare() throws {
        if manager.fileExists(atPath: root.path) { return }
        try manager.createDirectory(at: root.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let starter = Bundle.main.url(forResource: "Starter", withExtension: nil) { try manager.copyItem(at: starter, to: root) }
        else { try manager.createDirectory(at: root, withIntermediateDirectories: true) }
    }

    /// Resolves a project path and refuses anything outside the project folder.
    func url(_ path: String) throws -> URL {
        let trimmed = path.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = trimmed.split(separator: "/").filter { $0 != "." }
        guard !trimmed.hasPrefix("/"), !parts.isEmpty, !parts.contains("..") else { throw AppError("Use a path inside the project, such as index.html or scripts/app.js.") }
        let url = parts.reduce(root) { $0.appending(path: String($1)) }
        // Links are only resolved for existing paths, so check the nearest folder that exists.
        var existing = url
        while !manager.fileExists(atPath: existing.path), existing.pathComponents.count > root.pathComponents.count { existing.deleteLastPathComponent() }
        guard (existing.resolvingSymlinksInPath().path + "/").hasPrefix(root.path + "/") else { throw AppError("This path leaves the project folder.") }
        return url
    }

    func list() -> [(path: String, size: Int)] {
        guard let walker = manager.enumerator(at: root, includingPropertiesForKeys: [.isRegularFileKey, .fileSizeKey], options: [.skipsHiddenFiles]) else { return [] }
        var files: [(String, Int)] = []
        for case let url as URL in walker {
            guard let values = try? url.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey]), values.isRegularFile == true else { continue }
            files.append((relative(url), values.fileSize ?? 0))
        }
        return files.sorted { $0.0 < $1.0 }
    }

    private func relative(_ url: URL) -> String { String(url.resolvingSymlinksInPath().path.dropFirst(root.path.count + 1)) }

    func read(_ path: String) throws -> String {
        let url = try url(path)
        guard manager.fileExists(atPath: url.path) else { throw AppError("There is no file at \(path).") }
        let data = try Data(contentsOf: url)
        guard data.count <= Self.maxTextSize, let text = String(data: data, encoding: .utf8) else { throw AppError("\(path) is not a text file or is too large.") }
        return text
    }

    func write(_ path: String, _ content: String) throws {
        let url = try url(path)
        try manager.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data(content.utf8).write(to: url, options: .atomic)
    }

    func edit(_ path: String, old: String, new: String, all: Bool) throws -> Int {
        guard !old.isEmpty else { throw AppError("old_text is empty. Use write_file to replace a whole file.") }
        let text = try read(path)
        let count = text.components(separatedBy: old).count - 1
        if count == 0 { throw AppError("old_text was not found in \(path). Read the file again and copy the text exactly.") }
        if count > 1 && !all { throw AppError("old_text appears \(count) times in \(path). Include more surrounding text, or set replace_all.") }
        try write(path, text.replacingOccurrences(of: old, with: new))
        return count
    }

    func delete(_ path: String) throws {
        let url = try url(path)
        guard manager.fileExists(atPath: url.path) else { throw AppError("There is no file at \(path).") }
        try manager.removeItem(at: url)
    }

    func search(_ query: String) -> [String] {
        var matches: [String] = []
        for file in list() {
            guard let text = try? read(file.path) else { continue }
            for (number, line) in text.components(separatedBy: "\n").enumerated() where line.localizedCaseInsensitiveContains(query) {
                matches.append("\(file.path):\(number + 1): \(line.trimmingCharacters(in: .whitespaces).prefix(200))")
                if matches.count == 100 { return matches }
            }
        }
        return matches
    }

    // MARK: Checkpoints

    /// Saves the whole project. Called before the first change of each AI run.
    @discardableResult
    func checkpoint(_ note: String) throws -> String {
        let id = "\(Int(Date().timeIntervalSince1970 * 1000))-\(UUID().uuidString.prefix(6))"
        let folder = checkpoints.appending(path: id)
        try manager.createDirectory(at: folder, withIntermediateDirectories: true)
        try manager.copyItem(at: root, to: folder.appending(path: "files"))
        try Data(note.prefix(200).utf8).write(to: folder.appending(path: "note.txt"))
        for old in history().dropFirst(Self.keptCheckpoints) { try? manager.removeItem(at: checkpoints.appending(path: old.id)) }
        return id
    }

    /// Newest first.
    func history() -> [Checkpoint] {
        let names = (try? manager.contentsOfDirectory(atPath: checkpoints.path)) ?? []
        return names.compactMap { name -> Checkpoint? in
            guard let milliseconds = name.split(separator: "-").first.flatMap({ Double($0) }),
                  let note = try? String(contentsOf: checkpoints.appending(path: name).appending(path: "note.txt"), encoding: .utf8) else { return nil }
            return Checkpoint(id: name, date: Date(timeIntervalSince1970: milliseconds / 1000), note: note)
        }.sorted { $0.id > $1.id }
    }

    /// Puts a saved version back. The current state is saved first, so this can be undone too.
    func restore(_ id: String, note: String) throws {
        let source = checkpoints.appending(path: id).appending(path: "files")
        guard manager.fileExists(atPath: source.path) else { throw AppError(String(localized: "This version no longer exists.")) }
        // Copy before saving: saving may remove the oldest version, which can be this one.
        let staged = root.deletingLastPathComponent().appending(path: ".restore-\(UUID().uuidString)")
        try manager.copyItem(at: source, to: staged)
        defer { try? manager.removeItem(at: staged) }
        try checkpoint(note)
        _ = try manager.replaceItemAt(root, withItemAt: staged)
    }
}
