import NetworkExtension
import Observation

/// The app's own VPN (the LoopbackVPN extension): the loopback, and the user's Clash profile if one
/// is in use. Apple allows VPN extensions only with a paid developer account, so run.sh leaves it
/// out of other builds; a VPN app such as Clash Mi does the same there.
@MainActor @Observable
final class LoopbackVPN {
    static let shared = LoopbackVPN()
    #if LOOPBACK_VPN
    static let isBuiltIn = true
    #else
    static let isBuiltIn = false
    #endif
    /// The user turned it on here. iOS turns it off when another VPN starts; the app turns it on
    /// again when the AI needs it.
    private static let preference = "loopbackVPN"

    /// Whether to offer this VPN rather than a VPN app: yes, until the user turns it off.
    static var isPreferred: Bool { isBuiltIn && UserDefaults.standard.object(forKey: preference) as? Bool != false }

    private(set) var status = NEVPNStatus.invalid
    private(set) var problem: String?
    private var manager: NETunnelProviderManager?
    var isOn: Bool { [.connected, .connecting, .reasserting].contains(status) }

    private init() {
        guard Self.isBuiltIn else { return }
        NotificationCenter.default.addObserver(forName: .NEVPNStatusDidChange, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.update() }
        }
    }

    private func update() { status = manager?.connection.status ?? .invalid }

    func load() async {
        guard Self.isBuiltIn else { return }
        if manager == nil { manager = try? await NETunnelProviderManager.loadAllFromPreferences().first }
        update()
    }

    /// The first time, iOS asks for permission and the passcode.
    func turnOn() async {
        problem = nil
        do {
            try await start()
            UserDefaults.standard.set(true, forKey: Self.preference)
        } catch { problem = error.localizedDescription }
        update()
    }

    func turnOff() {
        UserDefaults.standard.set(false, forKey: Self.preference)
        manager?.connection.stopVPNTunnel()
    }

    /// Puts another profile, or a newer version of it, to use. Also when the VPN should be on but is
    /// not, because the profile before had a mistake.
    func profileChanged() async {
        problem = nil
        await load()
        guard isOn || UserDefaults.standard.bool(forKey: Self.preference) else { return }
        manager?.connection.stopVPNTunnel()
        for _ in 0..<50 where status != .disconnected {
            try? await Task.sleep(for: .milliseconds(100))
            update()
        }
        await turnOn()
    }

    /// Asks the running VPN; see PacketTunnelProvider.handleAppMessage.
    func ask<T: Decodable>(_ action: String, group: String = "", name: String = "", as type: T.Type) async throws -> T? {
        guard let session = manager?.connection as? NETunnelProviderSession, status == .connected else { throw AppError(tr("The VPN is off.")) }
        let message = try JSONEncoder().encode(["action": action, "group": group, "name": name])
        let data: Data? = try await withCheckedThrowingContinuation { done in
            do { try session.sendProviderMessage(message) { done.resume(returning: $0) } } catch { done.resume(throwing: error) }
        }
        guard let data else { throw AppError(tr("The VPN did not answer.")) }
        let answer = try JSONDecoder().decode(VPNAnswer<T>.self, from: data)
        if let error = answer.error { throw AppError(error) }
        return answer.result
    }

    /// Turns it on again for the AI if the user chose it. Returns whether that changed anything.
    func resume() async -> Bool {
        guard Self.isBuiltIn, UserDefaults.standard.bool(forKey: Self.preference) else { return false }
        await load()
        guard manager != nil, status != .connected else { return false }
        do { try await start() } catch { return false }
        return status == .connected
    }

    private func start() async throws {
        await load()
        let manager = self.manager ?? NETunnelProviderManager()
        if self.manager == nil || !manager.isEnabled {
            let settings = NETunnelProviderProtocol()
            settings.providerBundleIdentifier = (Bundle.main.bundleIdentifier ?? "") + ".vpn"
            settings.serverAddress = "10.7.0.1"
            manager.protocolConfiguration = settings
            manager.localizedDescription = "Saplingagent"
            manager.isEnabled = true
            try await manager.saveToPreferences()
            // Without loading it again, the first start fails.
            try await manager.loadFromPreferences()
            self.manager = manager
        }
        update()
        if !isOn { try manager.connection.startVPNTunnel(options: ["profile": ClashProfiles.shared.selectedText as NSData]) }
        for _ in 0..<100 {
            try await Task.sleep(for: .milliseconds(200))
            update()
            if status == .connected { return }
            if status == .disconnected {
                do { try await manager.connection.fetchLastDisconnectError() }
                catch { throw AppError(tr("The VPN did not start.") + " " + error.localizedDescription) }
                break
            }
        }
        throw AppError(tr("The VPN did not start."))
    }
}

private struct VPNAnswer<T: Decodable>: Decodable { var result: T?; var error: String? }
