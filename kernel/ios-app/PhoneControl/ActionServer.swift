import Foundation
import Network

/// A small HTTP server on 127.0.0.1. Every request needs the token that run.sh built into both apps.
final class ActionServer {
    struct Job {
        var action: String
        var input: [String: Any]
        var finish: ([String: Any]) -> Void
    }

    static let port: NWEndpoint.Port = 8123
    private static let maxRequest = 1_000_000

    private let listener: NWListener
    private let token: String
    private let queue = DispatchQueue(label: "saplingagent.phone-control")
    private let lock = NSLock()
    private var jobs: [Job] = []

    init(token: String) throws {
        self.token = token
        let parameters = NWParameters.tcp
        parameters.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: Self.port)
        parameters.allowLocalEndpointReuse = true
        listener = try NWListener(using: parameters)
        listener.stateUpdateHandler = { if case .failed(let error) = $0 { fatalError("Phone control could not listen on port \(Self.port): \(error)") } }
        listener.newConnectionHandler = { [weak self] in self?.accept($0) }
        listener.start(queue: queue)
    }

    func next() -> Job? {
        lock.withLock { jobs.isEmpty ? nil : jobs.removeFirst() }
    }

    private func accept(_ connection: NWConnection) {
        connection.start(queue: queue)
        let deadline = DispatchWorkItem { connection.cancel() }
        queue.asyncAfter(deadline: .now() + 5, execute: deadline)
        receive(connection, Data(), deadline)
    }

    private func receive(_ connection: NWConnection, _ received: Data, _ deadline: DispatchWorkItem) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] data, _, done, error in
            guard let self else { return }
            let buffer = received + (data ?? Data())
            guard let headerEnd = buffer.range(of: Data("\r\n\r\n".utf8)) else {
                if done || error != nil || buffer.count > 16_384 { connection.cancel() } else { receive(connection, buffer, deadline) }
                return
            }
            let lines = String(decoding: buffer[..<headerEnd.lowerBound], as: UTF8.self).components(separatedBy: "\r\n")
            var headers: [String: String] = [:]
            for line in lines.dropFirst() {
                let pair = line.split(separator: ":", maxSplits: 1)
                if pair.count == 2 { headers[pair[0].lowercased()] = pair[1].trimmingCharacters(in: .whitespaces) }
            }
            guard authorized(headers["authorization"] ?? "") else { return reply(connection, 401, Self.error("Not authorized."), deadline) }
            let length = Int(headers["content-length"] ?? "0") ?? -1
            guard (0...Self.maxRequest).contains(length) else { return reply(connection, 413, Self.error("The request is too large."), deadline) }
            let body = buffer[headerEnd.upperBound...]
            if body.count < length {
                if done || error != nil { connection.cancel() } else { receive(connection, buffer, deadline) }
                return
            }
            deadline.cancel()
            let request = lines[0].components(separatedBy: " ")
            guard request.count == 3, request[0] == "POST", request[1].hasPrefix("/phone/") else { return reply(connection, 404, Self.error("Not found."), deadline) }
            let input = (try? JSONSerialization.jsonObject(with: Data(body.prefix(length)))) as? [String: Any] ?? [:]
            let job = Job(action: String(request[1].dropFirst(7)), input: input) { result in self.queue.async { self.reply(connection, 200, result, deadline) } }
            lock.withLock { self.jobs.append(job) }
        }
    }

    private func authorized(_ header: String) -> Bool {
        let given = Array(header.utf8), expected = Array("Bearer \(token)".utf8)
        guard given.count == expected.count else { return false }
        return zip(given, expected).reduce(UInt8(0)) { $0 | ($1.0 ^ $1.1) } == 0
    }

    private func reply(_ connection: NWConnection, _ status: Int, _ result: [String: Any], _ deadline: DispatchWorkItem) {
        deadline.cancel()
        let body = (try? JSONSerialization.data(withJSONObject: result)) ?? Data("{}".utf8)
        let head = "HTTP/1.1 \(status) \(status == 200 ? "OK" : "Error")\r\nContent-Type: application/json\r\nContent-Length: \(body.count)\r\nConnection: close\r\n\r\n"
        connection.send(content: Data(head.utf8) + body, completion: .contentProcessed { _ in connection.cancel() })
    }

    func stop() { listener.cancel() }

    static func error(_ message: String, code: String = "FAILED") -> [String: Any] { ["error": ["message": message, "code": code]] }
}
