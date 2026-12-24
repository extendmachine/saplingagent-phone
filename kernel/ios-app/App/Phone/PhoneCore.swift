import Foundation
import Network
import UIKit
import Vision
#if PHONE_CORE
import SaplingPhone
#endif

/// Operates this phone from the app itself, without a Mac (PhoneCore/). It needs iOS 27, a pairing
/// and a VPN app that returns packets for 10.7.0.1 to the phone. run.sh decides whether it is built in.
enum PhoneCore {
    #if PHONE_CORE
    static let isBuiltIn = true
    #else
    static let isBuiltIn = false
    #endif
    static var isAvailable: Bool { if #available(iOS 27, *) { isBuiltIn } else { false } }

    /// Blocking calls run here. Pairing waits on its own thread.
    private static let queue = DispatchQueue(label: "saplingagent.phone-core", attributes: .concurrent)

    static func call(_ action: String, _ input: [String: Any], timeout: TimeInterval, turnsOnVPN: Bool) async throws -> [String: Any] {
        var pairing = PhonePairing.importFile()
        if pairing.isEmpty { pairing = PhonePairing.stored }
        guard !pairing.isEmpty else { throw PhoneSetupNeeded.pairing }
        let width = await MainActor.run { min(UIScreen.main.bounds.width, UIScreen.main.bounds.height) }
        func attempt(_ port: UInt16) async throws -> [String: Any] {
            try await send(["action": action, "input": input, "seconds": timeout, "address": "10.7.0.1:\(port)", "pairing": pairing, "width": width])
        }
        do { return await finish(action, try await attempt(await PairingPort.shared.current())) }
        catch PhoneSetupNeeded.loopback {
            if turnsOnVPN, await LoopbackVPN.shared.resume(),
               let answer = try? await attempt(await PairingPort.shared.current()) { return await finish(action, answer) }
            // The port changes when the phone restarts.
            guard let port = await PairingPort.shared.refresh() else { throw PhoneSetupNeeded.loopback }
            return await finish(action, try await attempt(port))
        }
    }

    /// Reads text from a picture when an app describes little of its screen.
    private static func finish(_ action: String, _ answer: [String: Any]) async -> [String: Any] {
        guard action == "screen", let labelled = answer["labelled"] as? Int else { return answer }
        var answer = answer
        answer["labelled"] = nil
        guard labelled < 6 else { return answer }
        var picture = answer["image"] as? String
        if picture == nil {
            picture = try? await send(["action": "screenshot", "seconds": 15])["image"] as? String
        }
        guard let picture, let image = Data(base64Encoded: picture).flatMap(UIImage.init(data:)) else { return answer }
        let lines = await recognize(image)
        if !lines.isEmpty {
            answer["text"] = (answer["text"] as? String ?? "") + "\nText recognized in the picture; tap it by position [center x, center y]:\n" + lines.joined(separator: "\n")
        }
        return answer
    }

    static func recognize(_ image: UIImage) async -> [String] {
        guard let picture = image.cgImage else { return [] }
        return await withCheckedContinuation { done in
            queue.async {
                let request = VNRecognizeTextRequest()
                request.recognitionLanguages = ["zh-Hans", "en-US"]
                request.usesLanguageCorrection = false
                try? VNImageRequestHandler(cgImage: picture).perform([request])
                let width = Double(picture.width), height = Double(picture.height)
                done.resume(returning: (request.results ?? []).prefix(150).compactMap { found in
                    guard let text = found.topCandidates(1).first?.string else { return nil }
                    return "\"\(text)\" [\(Int(found.boundingBox.midX * width)),\(Int((1 - found.boundingBox.midY) * height))]"
                })
            }
        }
    }

    private static func send(_ request: [String: Any]) async throws -> [String: Any] {
        let data = try JSONSerialization.data(withJSONObject: request)
        let result = await withCheckedContinuation { done in
            queue.async { done.resume(returning: exchange(String(decoding: data, as: UTF8.self))) }
        }
        guard let error = result["error"] as? [String: Any] else { return result }
        let message = error["message"] as? String ?? ""
        print("Phone control: \(error["code"] ?? "") \(message)")
        switch error["code"] as? String {
        case "UNREACHABLE": throw PhoneSetupNeeded.loopback
        case "UNPAIRED": throw PhoneSetupNeeded.pairing
        default: throw AppError(message.isEmpty ? "The phone action failed." : message)
        }
    }

    static func disconnect() {
        #if PHONE_CORE
        queue.async { SaplingDisconnect() }
        #endif
    }

    // MARK: The library

    private static func exchange(_ request: String) -> [String: Any] {
        #if PHONE_CORE
        return request.withCString { take(SaplingCall(UnsafeMutablePointer(mutating: $0))) }
        #else
        return ["error": ["code": "FAILED", "message": "This build cannot operate the phone."]]
        #endif
    }

    static func startPairing(name: String) -> [String: Any] {
        #if PHONE_CORE
        return name.withCString { take(SaplingPairStart(UnsafeMutablePointer(mutating: $0))) }
        #else
        return [:]
        #endif
    }

    static func nextPairingEvent() -> [String: Any] {
        #if PHONE_CORE
        return take(SaplingPairNext())
        #else
        return ["stopped": true]
        #endif
    }

    static func stopPairing() {
        #if PHONE_CORE
        SaplingPairStop()
        #endif
    }

    #if PHONE_CORE
    private static func take(_ text: UnsafeMutablePointer<CChar>?) -> [String: Any] {
        guard let text else { return [:] }
        defer { SaplingFree(text) }
        return (try? JSONSerialization.jsonObject(with: Data(String(cString: text).utf8))) as? [String: Any] ?? [:]
    }
    #endif
}

/// What the user has to do before the app can operate the phone.
enum PhoneSetupNeeded: LocalizedError {
    case pairing, loopback

    var errorDescription: String? {
        switch self {
        case .pairing: "This app is not paired with the phone yet. Do not try again now. Tell the user to open Settings > \(tr("Phone control")) > \(tr("Pair this iPhone")) in this app, and then repeat the request."
        case .loopback: "The app cannot reach the phone's own services. Do not try again now. Tell the user to turn on the loopback VPN under Settings > \(tr("Phone control")) > \(tr("Set up the loopback VPN")) in this app, keep Wi-Fi on, and then repeat the request."
        }
    }
}

/// Finds the port on which the phone takes RemotePairing connections from itself. The phone
/// advertises it on its loopback interface. The method follows Pinky's PairingPort.swift (Apache-2.0).
actor PairingPort {
    static let shared = PairingPort()
    private static let key = "phonePairingPort"

    func current() async -> UInt16 {
        if let saved = UInt16(exactly: UserDefaults.standard.integer(forKey: Self.key)), saved != 0 { return saved }
        return await refresh() ?? 49152
    }

    func refresh() async -> UInt16? {
        guard let port = await PortSearch.run() else { return nil }
        UserDefaults.standard.set(Int(port), forKey: Self.key)
        return port
    }
}

private final class PortSearch: @unchecked Sendable {
    /// Everything below runs on this queue.
    private let queue = DispatchQueue(label: "saplingagent.pairing-port")
    private var browser: NWBrowser?
    private var connections: [String: NWConnection] = [:]
    private var other: UInt16?
    private var done: CheckedContinuation<UInt16?, Never>?

    static func run(seconds: Double = 8) async -> UInt16? {
        let search = PortSearch()
        return await withCheckedContinuation { done in
            search.queue.async {
                search.done = done
                search.start()
                search.queue.asyncAfter(deadline: .now() + seconds) { search.finish(search.other) }
            }
        }
    }

    private static var parameters: NWParameters {
        let parameters = NWParameters.tcp
        parameters.includePeerToPeer = true
        return parameters
    }

    private func start() {
        let browser = NWBrowser(for: .bonjour(type: "_remotepairing._tcp", domain: "local."), using: Self.parameters)
        self.browser = browser
        browser.browseResultsChangedHandler = { [weak self] results, _ in results.forEach { self?.resolve($0) } }
        browser.start(queue: queue)
    }

    private func resolve(_ result: NWBrowser.Result) {
        let names = result.interfaces.map(\.name), key = "\(result.endpoint) \(names)"
        guard done != nil, connections[key] == nil else { return }
        let parameters = Self.parameters
        parameters.requiredInterface = result.interfaces.first
        let connection = NWConnection(to: result.endpoint, using: parameters)
        connections[key] = connection
        connection.stateUpdateHandler = { [weak self, weak connection] state in
            guard let self, let connection else { return }
            switch state {
            case .ready, .waiting:
                guard case .hostPort(_, let port) = connection.currentPath?.remoteEndpoint, port.rawValue != 0 else { return }
                if names.contains(where: { $0.hasPrefix("lo") }) { finish(port.rawValue) } else { other = other ?? port.rawValue }
                connection.cancel()
            default: break
            }
        }
        connection.start(queue: queue)
    }

    private func finish(_ port: UInt16?) {
        guard let done else { return }
        self.done = nil
        browser?.cancel()
        connections.values.forEach { $0.cancel() }
        done.resume(returning: port)
    }
}
