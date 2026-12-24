import Foundation

/// Talks to the phone-control runner (the PhoneControl target) on this phone.
struct PhoneClient {
    static let port = 8123
    static let token = Bundle.main.object(forInfoDictionaryKey: "SaplingBridgeToken") as? String ?? ""

    /// Only builds from run.sh have a token. Others, such as TestFlight builds, hide phone control.
    static var isConfigured: Bool { !token.isEmpty }

    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.connectionProxyDictionary = [:]
        return URLSession(configuration: configuration)
    }()

    static let unavailable = "Phone control is not running. Tell the user to connect the phone to their Mac and run kernel/ios-app/run.sh, then try again."

    func call(_ action: String, _ input: [String: Any] = [:], timeout: TimeInterval = 90) async throws -> [String: Any] {
        guard !Self.token.isEmpty else { throw AppError(Self.unavailable) }
        var request = URLRequest(url: URL(string: "http://127.0.0.1:\(Self.port)/phone/\(action)")!, timeoutInterval: timeout)
        request.httpMethod = "POST"
        request.setValue("Bearer " + Self.token, forHTTPHeaderField: "Authorization")
        request.httpBody = try JSONSerialization.data(withJSONObject: input)
        let data: Data
        do { (data, _) = try await Self.session.data(for: request) }
        catch let error as URLError where error.code == .timedOut { throw AppError("The phone action timed out. Read the screen before trying again.") }
        catch let error as URLError where error.code != .cancelled { throw AppError(Self.unavailable) }
        guard let result = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { throw AppError("Phone control sent an unexpected answer.") }
        if let error = result["error"] as? [String: Any] { throw AppError(error["message"] as? String ?? "The phone action failed.") }
        return result
    }

    func isRunning() async -> Bool { (try? await call("status", timeout: 3)) != nil }
}
