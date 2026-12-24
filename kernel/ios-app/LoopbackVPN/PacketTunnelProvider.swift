import NetworkExtension

/// Leads the address 10.7.0.1 back to this phone, so the app reaches the phone's own control
/// services as a computer on the network would. Only that address goes through this VPN; nothing
/// leaves the phone and other traffic is not touched.
final class PacketTunnelProvider: NEPacketTunnelProvider {
    override func startTunnel(options: [String: NSObject]?) async throws {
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
}
