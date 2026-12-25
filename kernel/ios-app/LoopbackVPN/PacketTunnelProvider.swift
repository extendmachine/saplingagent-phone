import Network
import NetworkExtension
import os
#if LOOPBACK_VPN
import SaplingClash
#endif

/// Leads the address 10.7.0.1 back to this phone, so the app reaches the phone's own control
/// services as a computer on the network would. Without a Clash profile only that address goes
/// through this VPN and nothing leaves the phone. With one, the Clash core (ClashCore/) also takes
/// all other traffic and sends it where the profile's rules say.
final class PacketTunnelProvider: NEPacketTunnelProvider {
    private var usesProxy = false
    private var monitor: NWPathMonitor?

    override func startTunnel(options: [String: NSObject]?) async throws {
        let folder = URL.applicationSupportDirectory.appending(path: "clash")
        let file = folder.appending(path: "profile.yaml")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        // The app sends the profile in use, or none. iPhone Settings sends nothing: use the last one.
        if let sent = options?["profile"] as? Data {
            if sent.isEmpty { try? FileManager.default.removeItem(at: file) } else { try sent.write(to: file) }
        }
        if let profile = try? String(contentsOf: file, encoding: .utf8) { try await startProxy(profile, home: folder) } else { try await startLoopback() }
    }

    override func stopTunnel(with reason: NEProviderStopReason) async {
        monitor?.cancel()
        #if LOOPBACK_VPN
        if usesProxy { await Self.blocking { SaplingClashStop() } }
        #endif
    }

    // MARK: Loopback only

    private func startLoopback() async throws {
        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: "10.7.0.1")
        settings.ipv4Settings = NEIPv4Settings(addresses: ["10.7.0.0"], subnetMasks: ["255.255.255.255"])
        settings.ipv4Settings?.includedRoutes = [NEIPv4Route(destinationAddress: "10.7.0.1", subnetMask: "255.255.255.255")]
        settings.mtu = 1500
        try await setTunnelNetworkSettings(settings)
        forward()
    }

    private func forward() {
        packetFlow.readPackets { [weak self] packets, protocols in
            guard let self else { return }
            packetFlow.writePackets(packets.map(Self.returned), withProtocols: protocols)
            forward()
        }
    }

    /// Swaps source and destination. The checksums add both up, so they stay valid.
    static func returned(_ packet: Data) -> Data {
        guard packet.count >= 20, packet[packet.startIndex] >> 4 == 4 else { return packet }
        let start = packet.startIndex
        var answer = packet
        answer.replaceSubrange(start + 12..<start + 16, with: packet[start + 16..<start + 20])
        answer.replaceSubrange(start + 16..<start + 20, with: packet[start + 12..<start + 16])
        return answer
    }

    // MARK: Proxy

    private func startProxy(_ profile: String, home: URL) async throws {
        #if LOOPBACK_VPN
        let request = try JSONSerialization.data(withJSONObject: ["home": home.path, "profile": profile])
        try Self.check(await Self.blocking { String(decoding: request, as: UTF8.self).withCString { Self.take(SaplingClashPrepare(UnsafeMutablePointer(mutating: $0))) } })
        // The addresses are those in ClashCore/core/clash.go. The core answers DNS at the second one.
        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: "127.0.0.1")
        settings.ipv4Settings = NEIPv4Settings(addresses: ["198.18.0.1"], subnetMasks: ["255.255.255.252"])
        settings.ipv4Settings?.includedRoutes = [.default()]
        settings.ipv6Settings = NEIPv6Settings(addresses: ["fdfe:dcba:9876::1"], networkPrefixLengths: [126])
        settings.ipv6Settings?.includedRoutes = [.default()]
        settings.dnsSettings = NEDNSSettings(servers: ["198.18.0.2"])
        settings.dnsSettings?.matchDomains = [""]
        settings.mtu = 1500
        try await setTunnelNetworkSettings(settings)
        try Self.check(await Self.blocking { Self.take(SaplingClashRun()) })
        usesProxy = true
        watchNetwork()
        #else
        throw Self.problem("This build has no Clash core.")
        #endif
    }

    /// Answers the app: {"action": "groups" | "select" | "test" | "memory", "group": …, "name": …}
    override func handleAppMessage(_ message: Data) async -> Data? {
        let request = (try? JSONSerialization.jsonObject(with: message)) as? [String: Any]
        if request?["action"] as? String == "memory" {
            return try? JSONSerialization.data(withJSONObject: ["result": Self.memory()])
        }
        #if LOOPBACK_VPN
        guard usesProxy else { return nil }
        return await Self.blocking { String(decoding: message, as: UTF8.self).withCString { Self.take(SaplingClashCall(UnsafeMutablePointer(mutating: $0))) } }
        #else
        return nil
        #endif
    }

    /// iOS ends the extension at 50 MB, so large profiles need a look at this.
    private static func memory() -> [String: Int] {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        _ = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count) }
        }
        return ["used": Int(info.phys_footprint), "peak": Int(info.ledger_phys_footprint_peak), "available": os_proc_available_memory()]
    }

    private static func problem(_ message: String) -> NSError {
        NSError(domain: "SaplingagentVPN", code: 1, userInfo: [NSLocalizedDescriptionKey: message])
    }

    #if LOOPBACK_VPN
    private func watchNetwork() {
        let monitor = NWPathMonitor()
        self.monitor = monitor
        var last: String?
        monitor.pathUpdateHandler = { path in
            guard path.status == .satisfied, let name = path.availableInterfaces.first(where: { $0.type != .other && $0.type != .loopback })?.name else { return }
            if let last, last != name { SaplingClashNetworkChanged() }
            last = name
        }
        monitor.start(queue: DispatchQueue(label: "saplingagent.vpn-network"))
    }

    private static func blocking<T>(_ work: @escaping () -> T) async -> T {
        await withCheckedContinuation { done in DispatchQueue.global().async { done.resume(returning: work()) } }
    }

    private static func take(_ text: UnsafeMutablePointer<CChar>?) -> Data {
        guard let text else { return Data() }
        defer { SaplingClashFree(text) }
        return Data(bytes: text, count: strlen(text))
    }

    private static func check(_ answer: Data) throws {
        let answer = (try? JSONSerialization.jsonObject(with: answer)) as? [String: Any]
        if let message = answer?["error"] as? String { throw problem(message) }
    }
    #endif
}
