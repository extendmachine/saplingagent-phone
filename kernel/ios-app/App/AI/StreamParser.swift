import Foundation

struct ModelReply {
    var blocks: [Block]
    /// The model ran out of output tokens, so the last block may be incomplete.
    var truncated = false
}

/// Collects one streamed reply. Feed it each `data:` payload in order.
final class StreamParser {
    private struct Part {
        enum Kind { case text, reasoning, tool }
        var kind: Kind
        var text = ""
        var id = ""
        var name = ""
        var signature: String?
        var redacted: String?
    }

    private let connection: Connection
    private var parts: [Part] = []
    /// Maps the provider's block or tool index to a position in `parts`.
    private var positions: [Int: Int] = [:]
    private var truncated = false
    private(set) var finished = false

    init(connection: Connection) { self.connection = connection }

    var hasOutput: Bool { !parts.isEmpty }

    /// The visible answer so far.
    var visibleText: String { Self.withoutThinking(parts.filter { $0.kind == .text }.map(\.text).joined(separator: "\n"), partial: true) }
    /// Name of the tool the model is writing a call for.
    var pendingTool: String? { parts.last.flatMap { $0.kind == .tool ? $0.name : nil } }
    var isReasoning: Bool { parts.last?.kind == .reasoning }

    func consume(_ payload: String) throws {
        if payload == "[DONE]" { finished = true; return }
        guard let json = (try? JSONSerialization.jsonObject(with: Data(payload.utf8))) as? [String: Any] else { return }
        if let error = json["error"], !(error is NSNull) { throw AppError(Self.errorMessage(json) ?? "The model service reported an error.") }
        switch connection.kind {
        case .anthropic: consumeAnthropic(json)
        case .openai: consumeOpenAI(json)
        }
    }

    private func consumeAnthropic(_ json: [String: Any]) {
        let index = json["index"] as? Int ?? 0
        switch json["type"] as? String {
        case "content_block_start":
            guard let block = json["content_block"] as? [String: Any] else { return }
            var part: Part
            switch block["type"] as? String {
            case "text": part = Part(kind: .text, text: block["text"] as? String ?? "")
            case "thinking": part = Part(kind: .reasoning, text: block["thinking"] as? String ?? "", signature: block["signature"] as? String)
            case "redacted_thinking": part = Part(kind: .reasoning, redacted: block["data"] as? String)
            case "tool_use":
                part = Part(kind: .tool, id: block["id"] as? String ?? UUID().uuidString, name: block["name"] as? String ?? "")
                if let input = block["input"] as? [String: Any], !input.isEmpty,
                   let data = try? JSONSerialization.data(withJSONObject: input) { part.text = String(decoding: data, as: UTF8.self) }
            default: return
            }
            positions[index] = parts.count
            parts.append(part)
        case "content_block_delta":
            guard let position = positions[index], let delta = json["delta"] as? [String: Any] else { return }
            switch delta["type"] as? String {
            case "text_delta": parts[position].text += delta["text"] as? String ?? ""
            case "thinking_delta": parts[position].text += delta["thinking"] as? String ?? ""
            case "signature_delta": parts[position].signature = (parts[position].signature ?? "") + (delta["signature"] as? String ?? "")
            case "input_json_delta": parts[position].text += delta["partial_json"] as? String ?? ""
            default: break
            }
        case "message_delta":
            if (json["delta"] as? [String: Any])?["stop_reason"] as? String == "max_tokens" { truncated = true }
        case "message_stop": finished = true
        default: break
        }
    }

    private func consumeOpenAI(_ json: [String: Any]) {
        guard let choice = (json["choices"] as? [[String: Any]])?.first else { return }
        if let delta = choice["delta"] as? [String: Any] {
            if let text = (delta["reasoning_content"] ?? delta["reasoning"]) as? String, !text.isEmpty { append(text, to: .reasoning) }
            if let text = delta["content"] as? String, !text.isEmpty { append(text, to: .text) }
            for call in delta["tool_calls"] as? [[String: Any]] ?? [] {
                let index = call["index"] as? Int ?? 0
                let function = call["function"] as? [String: Any]
                if positions[index] == nil {
                    positions[index] = parts.count
                    parts.append(Part(kind: .tool))
                }
                let position = positions[index]!
                if let id = call["id"] as? String, !id.isEmpty { parts[position].id = id }
                if let name = function?["name"] as? String, !name.isEmpty { parts[position].name = name }
                parts[position].text += function?["arguments"] as? String ?? ""
            }
        }
        if let reason = choice["finish_reason"] as? String {
            finished = true
            if reason == "length" { truncated = true }
        }
    }

    private func append(_ text: String, to kind: Part.Kind) {
        if parts.last?.kind == kind { parts[parts.count - 1].text += text } else { parts.append(Part(kind: kind, text: text)) }
    }

    func reply() -> ModelReply {
        ModelReply(blocks: parts.compactMap { part in
            switch part.kind {
            case .text:
                let text = Self.withoutThinking(part.text)
                return text.isEmpty ? nil : .text(text)
            case .reasoning:
                return .reasoning(Reasoning(text: part.text, signature: part.signature, redacted: part.redacted, connectionID: connection.id))
            case .tool:
                return .toolCall(ToolCall(id: part.id.isEmpty ? UUID().uuidString : part.id, name: part.name, arguments: part.text))
            }
        }, truncated: truncated)
    }

    /// Some services (Grok behind a relay, for one) put reasoning at the start of the answer in
    /// <think> or <thinking> tags. `partial` is for text still arriving: an open tag hides the rest.
    static func withoutThinking(_ text: String, partial: Bool = false) -> String {
        var rest = text[...]
        while true {
            let start = rest.drop(while: \.isWhitespace)
            guard let tag = ["<think>", "<thinking>"].first(where: start.hasPrefix) else {
                let arriving = partial && !start.isEmpty && ("<thinking>".hasPrefix(start) || "<think>".hasPrefix(start))
                return arriving ? "" : String(rest)
            }
            let inner = start.dropFirst(tag.count)
            guard let end = inner.range(of: "</" + tag.dropFirst()) else { return partial ? "" : String(inner) }
            rest = inner[end.upperBound...].drop(while: \.isWhitespace)
        }
    }

    static func errorMessage(_ json: [String: Any]) -> String? {
        if let error = json["error"] as? [String: Any] { return error["message"] as? String ?? error["type"] as? String }
        return json["error"] as? String ?? json["message"] as? String
    }
}
