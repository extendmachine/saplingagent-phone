import Foundation

/// Prepares the saved history for one request.
enum History {
    static let interrupted = "Stopped before this tool finished."

    /// Keeps the newest turns within `limit` characters, shortens older tool output, keeps only the
    /// newest pictures, and makes sure every tool call has a result.
    static func prepare(_ messages: [Message], limit: Int = 400_000, images: Int = 6) -> [Message] {
        var output = pair(messages)
        var remainingImages = images
        for index in output.indices.reversed() {
            let recent = index >= output.count - 12
            for position in output[index].blocks.indices.reversed() {
                switch output[index].blocks[position] {
                case .image where remainingImages > 0: remainingImages -= 1
                case .image: output[index].blocks[position] = .text("[An older image was removed to save space.]")
                case .toolResult(var result):
                    if result.image != nil {
                        if remainingImages > 0 { remainingImages -= 1 } else { result.image = nil; result.text += "\n[Older image removed.]" }
                    }
                    if !recent, result.text.count > 2_000 { result.text = result.text.prefix(2_000) + "\n[Older output shortened. Run the tool again if needed.]" }
                    output[index].blocks[position] = .toolResult(result)
                default: break
                }
            }
        }
        // Drop whole turns from the start, never the latest one.
        var size = output.reduce(0) { $0 + self.size($1) }
        while size > limit, let next = output.indices.dropFirst().first(where: { output[$0].isPrompt }) {
            size -= output[..<next].reduce(0) { $0 + self.size($1) }
            output.removeFirst(next)
        }
        return output
    }

    private static func pair(_ messages: [Message]) -> [Message] {
        var output: [Message] = []
        for (index, message) in messages.enumerated() {
            output.append(message)
            let calls = message.toolCalls
            if calls.isEmpty { continue }
            let next = index + 1 < messages.count ? messages[index + 1] : nil
            let answered = Set((next?.blocks ?? []).compactMap { if case .toolResult(let result) = $0 { return result.callID } else { return nil } })
            let missing = calls.filter { !answered.contains($0.id) }
            if missing.isEmpty { continue }
            let results = missing.map { Block.toolResult(ToolResult(callID: $0.id, name: $0.name, text: interrupted, isError: true)) }
            output.append(Message(role: .user, blocks: results))
        }
        return output
    }

    private static func size(_ message: Message) -> Int {
        message.blocks.reduce(0) { total, block in
            switch block {
            case .text(let text): return total + text.count
            case .image: return total + 4_000
            case .reasoning(let value): return total + value.text.count
            case .toolCall(let call): return total + call.arguments.count
            case .toolResult(let result): return total + result.text.count + (result.image == nil ? 0 : 4_000)
            }
        }
    }
}
