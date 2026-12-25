import XCTest
@testable import Saplingagent

final class CoreTests: XCTestCase {
    private let anthropic = Connection(kind: .anthropic, baseURL: "https://a.example/v1", model: "m")
    private let openAI = Connection(kind: .openai, baseURL: "https://o.example/v1", model: "m")

    private func feed(_ connection: Connection, _ events: [String]) throws -> ModelReply {
        let parser = StreamParser(connection: connection)
        for event in events { try parser.consume(event) }
        XCTAssertTrue(parser.finished)
        return parser.reply()
    }

    // MARK: Streams

    func testAnthropicStream() throws {
        let reply = try feed(anthropic, [
            #"{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}"#,
            #"{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"hm"}}"#,
            #"{"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"s1"}}"#,
            #"{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"t1","name":"read_file","input":{}}}"#,
            #"{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"path\":"}}"#,
            #"{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"\"a.js\"}"}}"#,
            #"{"type":"message_delta","delta":{"stop_reason":"max_tokens"}}"#,
            #"{"type":"message_stop"}"#,
        ])
        XCTAssertTrue(reply.truncated)
        XCTAssertEqual(reply.blocks, [
            .reasoning(Reasoning(text: "hm", signature: "s1", connectionID: anthropic.id)),
            .toolCall(ToolCall(id: "t1", name: "read_file", arguments: #"{"path":"a.js"}"#)),
        ])
    }

    func testOpenAIStreamWithParallelCalls() throws {
        let reply = try feed(openAI, [
            #"{"choices":[{"delta":{"role":"assistant","content":"Hi"}}]}"#,
            #"{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"a","function":{"name":"list_files","arguments":""}}]}}]}"#,
            #"{"choices":[{"delta":{"tool_calls":[{"index":1,"id":"b","function":{"name":"read_file","arguments":"{\"path\""}}]}}]}"#,
            #"{"choices":[{"delta":{"tool_calls":[{"index":1,"function":{"arguments":":\"x\"}"}}]}}]}"#,
            #"{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}"#,
            "[DONE]",
        ])
        XCTAssertEqual(reply.blocks, [
            .text("Hi"), .toolCall(ToolCall(id: "a", name: "list_files", arguments: "")),
            .toolCall(ToolCall(id: "b", name: "read_file", arguments: #"{"path":"x"}"#)),
        ])
    }

    func testStreamErrorIsReported() {
        XCTAssertThrowsError(try StreamParser(connection: anthropic).consume(#"{"type":"error","error":{"type":"overloaded_error","message":"Busy"}}"#)) {
            XCTAssertEqual($0.localizedDescription, "Busy")
        }
    }

    // MARK: Requests

    private var toolTurn: [Message] {
        [Message(role: .user, blocks: [.text("go")]),
         Message(role: .assistant, blocks: [.reasoning(Reasoning(text: "r", signature: "s", connectionID: anthropic.id)), .toolCall(ToolCall(id: "1", name: "check_page", arguments: "{}"))]),
         Message(role: .user, blocks: [.toolResult(ToolResult(callID: "1", name: "check_page", text: "fine", image: "p.jpg"))])]
    }

    func testAnthropicRequest() throws {
        let body = RequestBuilder(connection: anthropic, loadImage: { _ in Data([1]) }).body(system: "s", messages: toolTurn, tools: Toolbox.pageTools)
        let messages = try XCTUnwrap(body["messages"] as? [[String: Any]])
        let assistant = try XCTUnwrap(messages[1]["content"] as? [[String: Any]])
        XCTAssertEqual(assistant.map { $0["type"] as? String }, ["thinking", "tool_use"])
        let result = try XCTUnwrap((messages[2]["content"] as? [[String: Any]])?.first)
        XCTAssertEqual((result["content"] as? [[String: Any]])?.map { $0["type"] as? String }, ["text", "image"])
        XCTAssertTrue(JSONSerialization.isValidJSONObject(body))
    }

    func testReasoningIsNotSentToAnotherConnection() throws {
        let other = Connection(kind: .anthropic, baseURL: "https://b.example/v1", model: "m")
        let body = RequestBuilder(connection: other, loadImage: { _ in nil }).body(system: "", messages: toolTurn, tools: [])
        let assistant = (body["messages"] as? [[String: Any]])?[1]["content"] as? [[String: Any]]
        XCTAssertEqual(assistant?.map { $0["type"] as? String }, ["tool_use"])
    }

    func testOpenAIRequestPutsToolImageInUserMessage() throws {
        let body = RequestBuilder(connection: openAI, loadImage: { _ in Data([1]) }).body(system: "s", messages: toolTurn, tools: Toolbox.phoneTools)
        let messages = try XCTUnwrap(body["messages"] as? [[String: Any]])
        XCTAssertEqual(messages.map { $0["role"] as? String }, ["system", "user", "assistant", "tool", "user"])
        XCTAssertTrue(JSONSerialization.isValidJSONObject(body))
    }

    // MARK: History

    func testInterruptedCallsGetResults() {
        let history = History.prepare([Message(role: .user, blocks: [.text("go")]), Message(role: .assistant, blocks: [.toolCall(ToolCall(id: "1", name: "x", arguments: "{}"))]), Message(role: .user, blocks: [.text("again")])])
        XCTAssertEqual(history.count, 4)
        XCTAssertEqual(history[2].blocks, [.toolResult(ToolResult(callID: "1", name: "x", text: History.interrupted, isError: true))])
    }

    func testLongHistoryDropsWholeTurns() {
        let turns = (0..<10).flatMap { [Message(role: .user, blocks: [.text("q\($0)" + String(repeating: "x", count: 100))]), Message(role: .assistant, blocks: [.text("a\($0)")])] }
        let history = History.prepare(turns, limit: 350)
        XCTAssertTrue(history[0].isPrompt)
        XCTAssertEqual(history.last?.text, "a9")
        XCTAssertEqual(history.count, 6)
    }

    // MARK: Project files

    private func project() throws -> ProjectFiles {
        let base = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        addTeardownBlock { try? FileManager.default.removeItem(at: base) }
        let root = base.appending(path: "Project")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        return ProjectFiles(root: root, checkpoints: base.appending(path: "Checkpoints"))
    }

    func testPathsStayInsideTheProject() throws {
        let files = try project()
        for path in ["../x", "/etc/hosts", "a/../../x", "", "."] { XCTAssertThrowsError(try files.write(path, "x"), path) }
        try FileManager.default.createSymbolicLink(at: files.root.appending(path: "out"), withDestinationURL: files.root.deletingLastPathComponent())
        XCTAssertThrowsError(try files.write("out/x", "x"))
        try files.write("scripts/a.js", "1")
        XCTAssertEqual(files.list().map(\.path), ["scripts/a.js"])
    }

    func testEditNeedsAUniqueMatch() throws {
        let files = try project()
        try files.write("a.txt", "one two one")
        XCTAssertThrowsError(try files.edit("a.txt", old: "one", new: "1", all: false))
        XCTAssertThrowsError(try files.edit("a.txt", old: "three", new: "1", all: false))
        XCTAssertEqual(try files.edit("a.txt", old: "one", new: "1", all: true), 2)
        XCTAssertEqual(try files.read("a.txt"), "1 two 1")
    }

    func testRestoreCanBeUndone() throws {
        let files = try project()
        try files.write("a.txt", "old")
        let first = try files.checkpoint("first")
        try files.write("a.txt", "new")
        try files.write("b.txt", "added")
        try files.restore(first, note: "restore")
        XCTAssertEqual(try files.read("a.txt"), "old")
        XCTAssertEqual(files.list().map(\.path), ["a.txt"])
        try files.restore(XCTUnwrap(files.history().first).id, note: "undo")
        XCTAssertEqual(try files.read("a.txt"), "new")
        XCTAssertEqual(files.list().count, 2)
    }

    func testOldestCheckpointCanBeRestoredWhenFull() throws {
        let files = try project()
        try files.write("a.txt", "0")
        let first = try files.checkpoint("0")
        for number in 1..<40 { try files.write("a.txt", "\(number)"); try files.checkpoint("\(number)") }
        XCTAssertEqual(files.history().count, 40)
        try files.restore(first, note: "restore")
        XCTAssertEqual(try files.read("a.txt"), "0")
        XCTAssertEqual(files.history().count, 40)
    }

    // MARK: Test connection

    @MainActor func testBuiltInConnectionIsAddedKeptAndRemoved() throws {
        let folder = URL.temporaryDirectory.appending(path: UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: folder); Keychain.delete(TestConnection.id) }
        let store = Store(folder: folder)
        let json = #"{"name":"T","kind":"openai","baseURL":"https://t.example/v1","model":"a","apiKey":"k??>>"}"#
        let value = Data(json.utf8).base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_")
        TestConnection.install(in: store, value: value)
        XCTAssertEqual(store.connections.map(\.model), ["a"])
        store.chooseModel("b")
        TestConnection.install(in: store, value: value)
        XCTAssertEqual(store.connections.map(\.model), ["b"])
        TestConnection.install(in: store, value: "")
        XCTAssertTrue(store.connections.isEmpty)
        XCTAssertEqual(Keychain.read(TestConnection.id), "")
    }

    // MARK: Transcript

    @MainActor func testTranscriptMergesStepsAndSkipsBlankText() {
        func result(_ id: String, _ name: String) -> Block { .toolResult(ToolResult(callID: id, name: name, text: "")) }
        let items = TranscriptItem.make([
            Message(role: .user, blocks: [.text("Hi")]),
            Message(role: .assistant, blocks: [.toolCall(ToolCall(id: "1", name: "write_file", arguments: "{}"))]),
            Message(role: .user, blocks: [result("1", "write_file"), result("2", "edit_file")]),
            Message(role: .assistant, blocks: [.text("\n")]),
            Message(role: .user, blocks: [result("3", "write_file"), result("4", "check_page")]),
            Message(role: .assistant, blocks: [.text("Done")]),
        ])
        XCTAssertEqual(items.map(\.isPrompt), [true, false, false, false])
        guard case .steps(_, let first) = items[1].content else { return XCTFail() }
        XCTAssertEqual(first.map(\.callID), ["1", "2", "3"])
    }

    func testThinkingTagsAreRemovedFromAnswers() {
        XCTAssertEqual(StreamParser.withoutThinking("<thinking>hm</thinking>"), "")
        XCTAssertEqual(StreamParser.withoutThinking("\n<think>a</think>\n\nHi <think>"), "Hi <think>")
        XCTAssertEqual(StreamParser.withoutThinking("<thinking>cut off"), "cut off")
        XCTAssertEqual(StreamParser.withoutThinking("<thinking>arriving", partial: true), "")
        XCTAssertEqual(StreamParser.withoutThinking("<thi", partial: true), "")
        XCTAssertEqual(StreamParser.withoutThinking("<b>x", partial: true), "<b>x")
    }

    // MARK: Clash profiles

    @MainActor func testClashProfiles() throws {
        let folder = URL.temporaryDirectory.appending(path: UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: folder) }
        let profiles = ClashProfiles(folder: folder)
        XCTAssertEqual(profiles.selectedText, Data())
        let first = Data("port: 1\nproxies:\n  - {name: A}\n".utf8), second = Data("proxy-providers: {}\n".utf8)
        let one = try profiles.add(first, name: "One")
        try profiles.add(second, name: "")
        XCTAssertEqual(profiles.selectedText, second)
        for wrong in ["", "<html>proxies: </html>", "dmxlc3M6Ly8="] { XCTAssertThrowsError(try profiles.add(Data(wrong.utf8), name: "x")) }
        profiles.select(one.id)
        let again = ClashProfiles(folder: folder)
        XCTAssertEqual(again.profiles.map(\.name), ["One", "Clash"])
        XCTAssertEqual(again.selectedText, first)
        again.delete(one.id)
        XCTAssertNil(again.selected)
        XCTAssertEqual(again.selectedText, Data())
    }
}
