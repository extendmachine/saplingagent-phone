import Foundation
import UIKit

struct ToolOutput {
    var text: String
    var image: UIImage?
}

/// The tools the model can call: project files, page check and phone control.
@MainActor
final class Toolbox {
    let files: ProjectFiles
    let page: PageController
    let phone = PhoneClient()
    let phoneStatus = PhoneStatus()
    let window = FloatingWindow()
    /// Set once per run, before its first change.
    private var savedCheckpoint = false
    private var checkpointNote = ""
    private(set) var usedPhone = false

    init(files: ProjectFiles, page: PageController) { self.files = files; self.page = page }

    func beginRun(note: String) { savedCheckpoint = false; usedPhone = false; checkpointNote = note }

    func run(_ call: ToolCall) async throws -> ToolOutput {
        guard let input = call.input else { throw AppError("The tool arguments were not valid JSON.") }
        func string(_ key: String) throws -> String {
            guard let value = input[key] as? String else { throw AppError("Missing text argument: \(key).") }
            return value
        }
        switch call.name {
        case "list_files":
            let list = files.list()
            return ToolOutput(text: list.isEmpty ? "The project is empty." : list.map { "\($0.path)  \($0.size) bytes" }.joined(separator: "\n"))
        case "read_file":
            let lines = try files.read(string("path")).components(separatedBy: "\n")
            let start = max(1, input["start_line"] as? Int ?? 1)
            guard start <= lines.count else { throw AppError("The file has only \(lines.count) lines.") }
            var text = lines[(start - 1)...].joined(separator: "\n")
            if text.count > 60_000 {
                text = String(text.prefix(60_000))
                text += "\n[Cut here. Continue with start_line \(start + text.components(separatedBy: "\n").count - 1).]"
            }
            return ToolOutput(text: text)
        case "search_files":
            let matches = files.search(try string("query"))
            return ToolOutput(text: matches.isEmpty ? "No matches." : matches.joined(separator: "\n"))
        case "write_file":
            let path = try string("path"), content = try string("content")
            try change { try files.write(path, content) }
            return ToolOutput(text: "Wrote \(path).")
        case "edit_file":
            let path = try string("path"), old = try string("old_text"), new = try string("new_text")
            let all = input["replace_all"] as? Bool ?? false
            let count = try change { try files.edit(path, old: old, new: new, all: all) }
            return ToolOutput(text: "Replaced \(count) in \(path).")
        case "delete_file":
            let path = try string("path")
            try change { try files.delete(path) }
            return ToolOutput(text: "Deleted \(path).")
        case "check_page":
            let result = await page.check()
            return ToolOutput(text: result.text, image: result.image)
        case let name where name.hasPrefix("phone_"):
            usedPhone = true
            if !["phone_status", "phone_apps"].contains(name) { await window.show() }
            var result: [String: Any]
            let input = window.isShown ? input.merging(["window": true]) { $1 } : input
            do { result = try await phone.call(String(name.dropFirst(6)), input) }
            catch { phoneStatus.note(error); throw error }
            phoneStatus.noteRunning()
            let image = (result.removeValue(forKey: "image") as? String).flatMap { Data(base64Encoded: $0) }.flatMap(UIImage.init(data:))
            if let text = result["text"] as? String { return ToolOutput(text: text, image: image) }
            let data = try JSONSerialization.data(withJSONObject: result, options: [.sortedKeys, .withoutEscapingSlashes])
            return ToolOutput(text: String(decoding: data, as: UTF8.self), image: image)
        default: throw AppError("There is no tool named \(call.name).")
        }
    }

    /// Brings this app back after the AI worked in other apps.
    func returnToApp() async {
        guard usedPhone, let bundle = Bundle.main.bundleIdentifier else { return }
        _ = try? await phone.call("open", ["app": bundle], timeout: 20)
        PhoneCore.disconnect()
    }

    private func change<T>(_ work: () throws -> T) throws -> T {
        if !savedCheckpoint { try files.checkpoint(checkpointNote); savedCheckpoint = true }
        return try work()
    }

    // MARK: Definitions

    nonisolated private static func text(_ description: String) -> [String: Any] { ["type": "string", "description": description] }
    nonisolated private static func integer(_ description: String) -> [String: Any] { ["type": "integer", "description": description] }
    nonisolated private static func number(_ description: String) -> [String: Any] { ["type": "number", "description": description] }
    nonisolated private static func flag(_ description: String) -> [String: Any] { ["type": "boolean", "description": description] }
    nonisolated private static func choice(_ values: [String]) -> [String: Any] { ["type": "string", "enum": values] }

    nonisolated static let pageTools: [ToolDefinition] = [
        ToolDefinition(name: "list_files", description: "List the files of the user's page project."),
        ToolDefinition(name: "read_file", description: "Read a text file of the project.",
                       properties: ["path": text("Path inside the project, such as index.html"), "start_line": integer("First line to return, from 1")], required: ["path"]),
        ToolDefinition(name: "search_files", description: "Find lines containing a text in all project files.", properties: ["query": text("Text to find, ignoring case")], required: ["query"]),
        ToolDefinition(name: "write_file", description: "Create a file or replace its whole content.",
                       properties: ["path": text("Path inside the project"), "content": text("Full new content")], required: ["path", "content"]),
        ToolDefinition(name: "edit_file", description: "Replace an exact text in a file. Prefer this to write_file for changes to an existing file.",
                       properties: ["path": text("Path inside the project"), "old_text": text("Exact existing text, long enough to be unique"), "new_text": text("Replacement"), "replace_all": flag("Replace every occurrence")],
                       required: ["path", "old_text", "new_text"]),
        ToolDefinition(name: "delete_file", description: "Delete a file or folder of the project.", properties: ["path": text("Path inside the project")], required: ["path"]),
        ToolDefinition(name: "check_page", description: "Reload the page and get its console errors, visible text and a picture. Call this after changing files."),
    ]

    nonisolated static let phoneTools: [ToolDefinition] = [
        ToolDefinition(name: "phone_status", description: "Check that phone control is running and which app is in front."),
        ToolDefinition(name: "phone_screen", description: "Read the app now on the screen: visible elements with index i, type, label, value and frame [x,y,width,height] in points. Indexes stay valid until the next phone_screen.",
                       properties: ["image": flag("Also return a screenshot"), "move_window": flag("First move your progress window to the other half of the screen, when it hides what you need to see")]),
        ToolDefinition(name: "phone_screenshot", description: "Take a screenshot. Its pixels are screen points, so positions in it can be tapped directly.",
                       properties: ["move_window": flag("First move your progress window to the other half of the screen, when it hides what you need to see")]),
        ToolDefinition(name: "phone_tap", description: "Tap an element from phone_screen by index, or a position in points.",
                       properties: ["node": integer("Element index"), "x": number("Points from the left"), "y": number("Points from the top"), "long": flag("Press and hold")]),
        ToolDefinition(name: "phone_swipe", description: "Drag from one position to another, in points.",
                       properties: ["x1": number("Start x"), "y1": number("Start y"), "x2": number("End x"), "y2": number("End y")], required: ["x1", "y1", "x2", "y2"]),
        ToolDefinition(name: "phone_scroll", description: "Scroll the screen, or one element from phone_screen, to show more content in a direction.",
                       properties: ["direction": choice(["down", "up", "left", "right"]), "node": integer("Element index")], required: ["direction"]),
        ToolDefinition(name: "phone_type", description: "Type into a text field. Give its index to focus it first; otherwise the focused field is used.",
                       properties: ["text": text("Text to type"), "node": integer("Element index of the field"), "replace": flag("Clear the field first"), "enter": flag("Press return afterwards")], required: ["text"]),
        ToolDefinition(name: "phone_key", description: "Press a system control. back swipes from the left edge.",
                       properties: ["key": choice(["home", "back", "recents", "notifications", "control_center", "volume_up", "volume_down"])], required: ["key"]),
        ToolDefinition(name: "phone_open", description: "Open an app by bundle ID, or open a URL.",
                       properties: ["app": text("Bundle ID, such as com.apple.mobilesafari"), "url": text("Web address or app link")]),
        ToolDefinition(name: "phone_apps", description: "List apps with their bundle IDs. If the one you need is missing, go home and find its icon or search."),
    ]
}
