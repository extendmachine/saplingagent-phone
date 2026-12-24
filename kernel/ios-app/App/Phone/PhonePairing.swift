import Foundation
import Observation
import UserNotifications
import dnssd

/// Pairs the app with the phone it runs on. The pairing lets its holder operate the phone, so it is
/// kept in the keychain of this device only.
@MainActor @Observable
final class PhonePairing {
    enum Step: Equatable { case idle, waiting, code(String), wrongCode, failed(String), paired }
    private(set) var step = Step.idle
    @ObservationIgnored private var service: DNSServiceRef?
    @ObservationIgnored private var run = 0

    nonisolated private static let account = UUID(uuidString: "5A9B1C7E-0000-4000-8000-706169726564")!
    nonisolated static var stored: String { Keychain.read(account) }
    nonisolated static func forget() { Keychain.delete(account); PhoneCore.disconnect() }

    /// run.sh can pair over USB and leaves the pairing here. It is moved to the keychain at once.
    nonisolated static func importFile() -> String {
        let file = URL.libraryDirectory.appending(path: "phone-pairing.plist")
        guard let data = try? Data(contentsOf: file) else { return "" }
        let pairing = data.base64EncodedString()
        guard (try? Keychain.write(pairing, for: account)) != nil else { return "" }
        try? FileManager.default.removeItem(at: file)
        return pairing
    }

    func start() {
        stop()
        let offer = PhoneCore.startPairing(name: "Saplingagent")
        guard let port = offer["port"] as? Int, let name = offer["name"] as? String, let details = offer["txt"] as? [String: String],
              advertise(name, port: UInt16(port), details) else {
            PhoneCore.stopPairing()
            step = .failed(tr("Pairing could not start. Turn on Wi-Fi and try again."))
            return
        }
        // The user is in Settings when the code appears, so it also comes as a notification.
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        step = .waiting
        let current = run
        Thread.detachNewThread { [weak self] in
            while true {
                let event = PhoneCore.nextPairingEvent()
                let pairing = event["pairing"] as? String, code = event["code"] as? String
                let wrong = event["wrongCode"] as? Bool ?? false, problem = event["problem"] as? String
                Task { @MainActor in self?.handle(current, pairing: pairing, code: code, wrong: wrong, problem: problem) }
                if pairing != nil || event["stopped"] != nil || event.isEmpty { return }
            }
        }
    }

    func stop() {
        run += 1
        if let service { DNSServiceRefDeallocate(service) }
        service = nil
        PhoneCore.stopPairing()
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: ["pairing"])
        if step != .paired { step = .idle }
    }

    private func handle(_ attempt: Int, pairing: String?, code: String?, wrong: Bool, problem: String?) {
        guard attempt == run else { return }
        if let pairing {
            do { try Keychain.write(pairing, for: Self.account); step = .paired; stop() } catch { step = .failed(error.localizedDescription) }
        } else if let code {
            step = .code(code)
            let note = UNMutableNotificationContent()
            note.title = tr("Pairing code")
            note.body = code
            note.sound = .default
            UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "pairing", content: note, trigger: nil))
        } else if wrong { step = .wrongCode
        } else if let problem { print("Pairing: \(problem)"); step = .waiting }
    }

    private func advertise(_ name: String, port: UInt16, _ details: [String: String]) -> Bool {
        var record = Data()
        for (key, value) in details {
            let entry = Data("\(key)=\(value)".utf8)
            guard entry.count < 256 else { return false }
            record.append(UInt8(entry.count))
            record.append(entry)
        }
        return record.withUnsafeBytes {
            DNSServiceRegister(&service, 0, 0, name, "_remotepairing-pairable-host._tcp", nil, nil, port.bigEndian, UInt16($0.count), $0.baseAddress, nil, nil)
        } == kDNSServiceErr_NoError
    }
}
