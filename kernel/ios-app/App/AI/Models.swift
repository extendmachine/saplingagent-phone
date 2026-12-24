import Foundation

struct ToolCall: Codable, Equatable {
    var id: String
    var name: String
    var arguments: String

    /// The parsed arguments, or nil when the model sent text that is not a JSON object.
    var input: [String: Any]? {
        if arguments.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return [:] }
        return (try? JSONSerialization.jsonObject(with: Data(arguments.utf8))) as? [String: Any]
    }
}

struct ToolResult: Codable, Equatable {
    var callID: String
    var name: String
    var text: String
    /// File name in the attachments folder.
    var image: String?
    var isError = false
}

/// Model reasoning. Providers that return it during tool use expect it back unchanged,
/// but only the connection that produced it may receive it.
struct Reasoning: Codable, Equatable {
    var text: String
    var signature: String?
    var redacted: String?
    var connectionID: UUID?
}

enum Block: Codable, Equatable {
    case text(String)
    case image(String)
    case reasoning(Reasoning)
    case toolCall(ToolCall)
    case toolResult(ToolResult)
}

struct Message: Codable, Identifiable, Equatable {
    enum Role: String, Codable { case user, assistant }
    var id = UUID()
    var role: Role
    var blocks: [Block]
    var date = Date()

    var text: String {
        blocks.compactMap { if case .text(let text) = $0 { return text } else { return nil } }.joined(separator: "\n")
    }
    var toolCalls: [ToolCall] {
        blocks.compactMap { if case .toolCall(let call) = $0 { return call } else { return nil } }
    }
    /// A message the user wrote, as opposed to tool results sent on the user's side.
    var isPrompt: Bool {
        role == .user && !blocks.contains { if case .toolResult = $0 { return true } else { return false } }
    }
}

struct Conversation: Codable, Identifiable, Equatable {
    var id = UUID()
    var title = ""
    var updated = Date()
    var messages: [Message] = []
}

struct Connection: Codable, Identifiable, Equatable {
    enum Kind: String, Codable, CaseIterable, Identifiable {
        case anthropic, openai
        var id: String { rawValue }
    }
    var id = UUID()
    var name = ""
    var kind: Kind = .openai
    var baseURL = ""
    var model = ""
    var supportsImages = true
    /// Used by the Anthropic protocol, which requires a limit.
    var maxOutput = 16000

    var host: String? { URL(string: baseURL)?.host }
    var isComplete: Bool { !model.isEmpty && host != nil }

    static let presets: [Connection] = [
        Connection(name: "Anthropic", kind: .anthropic, baseURL: "https://api.anthropic.com/v1"),
        Connection(name: "OpenAI", kind: .openai, baseURL: "https://api.openai.com/v1"),
        Connection(name: "MiniMax", kind: .anthropic, baseURL: "https://api.minimaxi.com/anthropic/v1", model: "MiniMax-M3"),
        Connection(name: "OpenRouter", kind: .openai, baseURL: "https://openrouter.ai/api/v1"),
    ]
}

struct ToolDefinition {
    var name: String
    var description: String
    var properties: [String: Any] = [:]
    var required: [String] = []

    var schema: [String: Any] { ["type": "object", "properties": properties, "required": required] }
}

struct AppError: LocalizedError {
    var message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}
