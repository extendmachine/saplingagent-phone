import NetworkExtension
import Observation

/// The app's own loopback VPN (the LoopbackVPN extension). Apple allows VPN extensions only with a
/// paid developer account, so run.sh leaves it out of other builds; a VPN app such as Clash Mi does
/// the same there, and for people who need their proxy at the same time.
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
        if !isOn { try manager.connection.startVPNTunnel() }
        for _ in 0..<50 {
            try await Task.sleep(for: .milliseconds(200))
            update()
            if status == .connected { return }
            if status == .disconnected, manager.connection.status == .disconnected { break }
        }
        throw AppError(tr("The VPN did not start."))
    }
}
