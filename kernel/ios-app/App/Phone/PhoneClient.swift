import Foundation
import Observation

/// Operates the phone: from the app itself (PhoneCore), or through the runner that a Mac started
/// on this phone (the PhoneControl target).
struct PhoneClient {
    static let port = 8123
    static let token = Bundle.main.object(forInfoDictionaryKey: "SaplingBridgeToken") as? String ?? ""

    /// Only builds from run.sh have either way. Others, such as TestFlight builds, hide phone control.
    static var isConfigured: Bool { PhoneCore.isAvailable || !token.isEmpty }

    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.connectionProxyDictionary = [:]
        return URLSession(configuration: configuration)
    }()

    /// `turnsOnVPN` allows turning the built-in loopback VPN on, which turns off another VPN.
    func call(_ action: String, _ input: [String: Any] = [:], timeout: TimeInterval = 90, turnsOnVPN: Bool = true) async throws -> [String: Any] {
        if PhoneCore.isAvailable { return try await PhoneCore.call(action, input, timeout: timeout, turnsOnVPN: turnsOnVPN) }
        guard !Self.token.isEmpty else { throw PhoneUnreachable() }
        var request = URLRequest(url: URL(string: "http://127.0.0.1:\(Self.port)/phone/\(action)")!, timeoutInterval: timeout)
        request.httpMethod = "POST"
        request.setValue("Bearer " + Self.token, forHTTPHeaderField: "Authorization")
        request.httpBody = try JSONSerialization.data(withJSONObject: input)
        let data: Data
        do { (data, _) = try await Self.session.data(for: request) }
        catch let error as URLError where error.code == .timedOut { throw AppError("The phone action timed out. Read the screen before trying again.") }
        catch let error as URLError where error.code != .cancelled { throw PhoneUnreachable() }
        guard let result = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { throw AppError("Phone control sent an unexpected answer.") }
        if let error = result["error"] as? [String: Any], error["code"] as? String == "STOPPED" { throw PhoneStopped() }
        if let error = result["error"] as? [String: Any] { throw AppError(error["message"] as? String ?? "The phone action failed.") }
        return result
    }
}

struct PhoneUnreachable: LocalizedError {
    var errorDescription: String? { "Phone control is not running. Do not try again now. Tell the user to tap \"\(tr("Turn on again"))\" above the message box while kernel/ios-app/run.sh runs on their Mac with the phone connected, and then repeat the request." }
}

/// The user ended the session by holding both volume buttons, as the iOS automation banner suggests.
struct PhoneStopped: LocalizedError {
    var errorDescription: String? { "The user stopped phone control with the volume buttons. Do not try again now. Tell them to tap \"\(tr("Turn on again"))\" above the message box and then repeat the request." }
}

/// What the chat and settings show about phone control.
@MainActor @Observable
final class PhoneStatus {
    enum State { case unknown, running, stopped, unreachable, unpaired, loopbackOff }
    private(set) var state = State.unknown
    private(set) var isRestarting = false
    private(set) var restartFailed = false

    /// `quietly` leaves people alone who have not used phone control since the app started.
    func check(quietly: Bool = false) async {
        guard PhoneClient.isConfigured, !(quietly && (state == .unknown || isRestarting)) else { return }
        // The end of a task closes the connection, which may break a check that runs just then.
        for last in PhoneCore.isAvailable ? [false, true] : [true] {
            do { _ = try await PhoneClient().call("status", timeout: PhoneCore.isAvailable ? 25 : 5, turnsOnVPN: false); state = .running; restartFailed = false; return }
            catch {
                if let known = Self.state(for: error) { state = known; return }
                if last { state = .unreachable }
            }
        }
    }

    func noteRunning() { if state != .running { state = .running } }

    func note(_ error: Error) {
        if let new = Self.state(for: error) { state = new }
    }

    private static func state(for error: Error) -> State? {
        switch error {
        case is PhoneStopped: .stopped
        case is PhoneUnreachable: .unreachable
        case PhoneSetupNeeded.pairing: .unpaired
        case PhoneSetupNeeded.loopback: .loopbackOff
        default: nil
        }
    }

    /// Asks the runner to quit. run.sh on the Mac then starts it with new rights, as it also does
    /// by itself when the runner was closed, so there is nothing to ask if it cannot be reached.
    func restart() async {
        guard !isRestarting else { return }
        isRestarting = true
        restartFailed = false
        defer { isRestarting = false }
        if PhoneCore.isAvailable { PhoneCore.disconnect(); await check(); return }
        _ = try? await PhoneClient().call("restart", timeout: 10)
        // Counted, not timed: iOS suspends this app while the runner is in front.
        for _ in 0..<60 {
            try? await Task.sleep(for: .seconds(1))
            await check()
            if state == .running { return }
        }
        restartFailed = true
    }
}
