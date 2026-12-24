import Foundation

struct ModelClient {
    struct HTTPError: LocalizedError {
        var status: Int
        var detail: String
        var errorDescription: String? { "HTTP \(status): \(detail)" }
        var canRetry: Bool { status == 429 || status >= 500 }
    }

    var connection: Connection
    var key: String
    var loadImage: (String) -> Data?

    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 180
        configuration.timeoutIntervalForResource = 1800
        return URLSession(configuration: configuration)
    }()

    private func request(_ path: String) throws -> URLRequest {
        let base = connection.baseURL.trimmingCharacters(in: CharacterSet(charactersIn: "/ \n"))
        guard let url = URL(string: base + path), url.host != nil else { throw AppError(String(localized: "The service address is not valid.")) }
        var request = URLRequest(url: url)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if connection.kind == .anthropic { request.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version") }
        if !key.isEmpty {
            if connection.kind == .anthropic { request.setValue(key, forHTTPHeaderField: "x-api-key") }
            else { request.setValue("Bearer " + key, forHTTPHeaderField: "Authorization") }
        }
        return request
    }

    func models() async throws -> [String] {
        let (data, response) = try await Self.session.data(for: request("/models"))
        try Self.check(response, data)
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        return (json?["data"] as? [[String: Any]] ?? []).compactMap { $0["id"] as? String }.sorted()
    }

    /// Streams one reply. Retries only while nothing has been received yet.
    func reply(system: String, messages: [Message], tools: [ToolDefinition],
               onUpdate: @escaping @MainActor (StreamParser) -> Void) async throws -> ModelReply {
        var request = try request(connection.kind == .anthropic ? "/messages" : "/chat/completions")
        request.httpMethod = "POST"
        let builder = RequestBuilder(connection: connection, loadImage: loadImage)
        request.httpBody = try JSONSerialization.data(withJSONObject: builder.body(system: system, messages: messages, tools: tools))
        var attempt = 0
        while true {
            let parser = StreamParser(connection: connection)
            do {
                try await stream(request, into: parser, onUpdate: onUpdate)
                return parser.reply()
            } catch {
                try Task.checkCancellation()
                attempt += 1
                let retry = (error as? HTTPError)?.canRetry ?? (error is URLError)
                guard retry, !parser.hasOutput, attempt < 3 else { throw error }
                try await Task.sleep(for: .seconds(attempt * 2))
            }
        }
    }

    private func stream(_ request: URLRequest, into parser: StreamParser, onUpdate: @escaping @MainActor (StreamParser) -> Void) async throws {
        let (bytes, response) = try await Self.session.bytes(for: request)
        if let http = response as? HTTPURLResponse, http.statusCode != 200 {
            var data = Data()
            for try await byte in bytes { data.append(byte); if data.count > 20_000 { break } }
            try Self.check(response, data)
        }
        var lastUpdate = Date.distantPast
        for try await line in bytes.lines {
            guard line.hasPrefix("data:") else { continue }
            try parser.consume(line.dropFirst(5).trimmingCharacters(in: .whitespaces))
            // The answer is redrawn as it grows, so limit how often that happens.
            if Date().timeIntervalSince(lastUpdate) > 0.06 { lastUpdate = Date(); await onUpdate(parser) }
        }
        try Task.checkCancellation()
        await onUpdate(parser)
        guard parser.finished else { throw URLError(.networkConnectionLost) }
        guard parser.hasOutput else { throw AppError(String(localized: "The model returned an empty reply.")) }
    }

    private static func check(_ response: URLResponse, _ data: Data) throws {
        guard let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) else { return }
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        let detail = json.flatMap(StreamParser.errorMessage) ?? String(decoding: data.prefix(300), as: UTF8.self)
        throw HTTPError(status: http.statusCode, detail: detail)
    }
}
