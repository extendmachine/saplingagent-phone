import Foundation

/// Turns the provider-neutral history into the JSON each protocol expects.
struct RequestBuilder {
    var connection: Connection
    /// Returns JPEG data for an attachment file name.
    var loadImage: (String) -> Data?

    private static let imageOmitted = "[An image was here. This model connection does not accept images.]"

    func body(system: String, messages: [Message], tools: [ToolDefinition]) -> [String: Any] {
        switch connection.kind {
        case .anthropic: return anthropic(system: system, messages: messages, tools: tools)
        case .openai: return openAI(system: system, messages: messages, tools: tools)
        }
    }

    // MARK: Anthropic Messages

    private func anthropic(system: String, messages: [Message], tools: [ToolDefinition]) -> [String: Any] {
        var body: [String: Any] = [
            "model": connection.model, "max_tokens": connection.maxOutput, "stream": true, "system": system,
            "messages": messages.compactMap { message -> [String: Any]? in
                let content = message.blocks.compactMap(anthropicBlock)
                return content.isEmpty ? nil : ["role": message.role.rawValue, "content": content]
            },
        ]
        if !tools.isEmpty {
            body["tools"] = tools.map { ["name": $0.name, "description": $0.description, "input_schema": $0.schema] }
        }
        return body
    }

    private func anthropicBlock(_ block: Block) -> [String: Any]? {
        switch block {
        case .text(let text):
            return text.isEmpty ? nil : ["type": "text", "text": text]
        case .image(let name):
            return anthropicImage(name)
        case .reasoning(let reasoning):
            guard reasoning.connectionID == connection.id else { return nil }
            if let redacted = reasoning.redacted { return ["type": "redacted_thinking", "data": redacted] }
            guard let signature = reasoning.signature else { return nil }
            return ["type": "thinking", "thinking": reasoning.text, "signature": signature]
        case .toolCall(let call):
            return ["type": "tool_use", "id": call.id, "name": call.name, "input": call.input ?? [:]]
        case .toolResult(let result):
            var content: [[String: Any]] = [["type": "text", "text": result.text.isEmpty ? "(empty)" : result.text]]
            if let image = result.image, let block = anthropicImage(image) { content.append(block) }
            return ["type": "tool_result", "tool_use_id": result.callID, "content": content, "is_error": result.isError]
        }
    }

    private func anthropicImage(_ name: String) -> [String: Any]? {
        guard connection.supportsImages, let data = loadImage(name) else { return ["type": "text", "text": Self.imageOmitted] }
        return ["type": "image", "source": ["type": "base64", "media_type": "image/jpeg", "data": data.base64EncodedString()]]
    }

    // MARK: OpenAI Chat Completions

    private func openAI(system: String, messages: [Message], tools: [ToolDefinition]) -> [String: Any] {
        var output: [[String: Any]] = [["role": "system", "content": system]]
        for message in messages {
            switch message.role {
            case .assistant:
                var item: [String: Any] = ["role": "assistant", "content": message.text]
                let calls = message.toolCalls
                if !calls.isEmpty {
                    item["tool_calls"] = calls.map { call in
                        ["id": call.id, "type": "function",
                         "function": ["name": call.name, "arguments": call.input == nil || call.arguments.isEmpty ? "{}" : call.arguments]] as [String: Any]
                    }
                }
                let reasoning = message.blocks.compactMap { block -> String? in
                    if case .reasoning(let value) = block, value.connectionID == connection.id, !value.text.isEmpty { return value.text }
                    return nil
                }.joined()
                if !reasoning.isEmpty { item["reasoning_content"] = reasoning }
                if message.text.isEmpty && calls.isEmpty { continue }
                output.append(item)
            case .user:
                var parts: [[String: Any]] = []
                for block in message.blocks {
                    switch block {
                    case .text(let text): parts.append(["type": "text", "text": text])
                    case .image(let name): parts.append(openAIImage(name))
                    case .toolResult(let result):
                        output.append(["role": "tool", "tool_call_id": result.callID, "content": (result.isError ? "Error: " : "") + result.text])
                        // Tool messages carry text only, so the picture follows in a user message.
                        if let image = result.image {
                            parts.append(["type": "text", "text": "Image returned by \(result.name):"])
                            parts.append(openAIImage(image))
                        }
                    default: break
                    }
                }
                if parts.isEmpty { continue }
                if parts.count == 1, let text = parts[0]["text"] { output.append(["role": "user", "content": text]) }
                else { output.append(["role": "user", "content": parts]) }
            }
        }
        var body: [String: Any] = ["model": connection.model, "stream": true, "messages": output]
        if !tools.isEmpty {
            body["tools"] = tools.map {
                ["type": "function", "function": ["name": $0.name, "description": $0.description, "parameters": $0.schema]] as [String: Any]
            }
        }
        return body
    }

    private func openAIImage(_ name: String) -> [String: Any] {
        guard connection.supportsImages, let data = loadImage(name) else { return ["type": "text", "text": Self.imageOmitted] }
        return ["type": "image_url", "image_url": ["url": "data:image/jpeg;base64," + data.base64EncodedString()]]
    }
}
