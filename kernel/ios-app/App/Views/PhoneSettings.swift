import SwiftUI

/// Settings for operating the phone without a Mac: pairing, the loopback VPN and the state.
struct PhoneCoreSection: View {
    let status: PhoneStatus
    @State private var checking = false
    @Environment(\.scenePhase) private var phase
    @AppStorage(FloatingWindow.preference) private var floatingWindow = true

    var body: some View {
        Section {
            LabeledContent("Status") {
                if checking || status.isRestarting { ProgressView() } else { Text(state) }
            }
            Button("Connect again") { check() }.disabled(checking)
            NavigationLink("Pair this iPhone") { PairingView(paired: { check() }) }
            NavigationLink("Set up the loopback VPN") { LoopbackView(changed: { check() }) }
            if FloatingWindow.isSupported { Toggle("Show progress in a floating window", isOn: $floatingWindow) }
            if let licenses = Self.licenses { NavigationLink("Open-source licenses") { LicensesView(file: licenses) } }
        } header: { Text("Phone control") } footer: {
            Text("Lets the AI operate other apps without a Mac. It needs Developer Mode, a pairing with this phone, Wi-Fi, and a loopback VPN that leads the app back to this phone.")
        }
        .onAppear { check() }
        .onChange(of: phase) { if phase == .active { check() } }
    }

    /// publish.sh adds this file to builds that others receive.
    private static let licenses = Bundle.main.url(forResource: "Licenses", withExtension: "txt")

    private func check() {
        guard !checking else { return }
        checking = true
        Task { await status.restart(); checking = false }
    }

    private var state: LocalizedStringKey {
        switch status.state {
        case .running: "Ready"
        case .unpaired: "Not paired"
        case .loopbackOff: "Loopback VPN is off"
        default: "Not connected"
        }
    }
}

struct PairingView: View {
    var paired: () -> Void
    @State private var pairing = PhonePairing()
    @State private var isPaired = !PhonePairing.stored.isEmpty

    var body: some View {
        Form {
            Section {
                Text("1. Tap Start below.")
                Text("2. Open iPhone Settings > Privacy & Security > Developer Mode.")
                Text("3. Under the pairing option there, choose Saplingagent and enter the code shown here. It also comes as a notification.")
            } footer: { Text("Pairing lets this app operate your phone. It is kept in this phone's keychain only. Pair again after changing the passcode.") }
            Section {
                switch pairing.step {
                case .idle: Button(isPaired ? "Pair again" : "Start") { pairing.start() }
                case .waiting: HStack { Text("Waiting for iPhone Settings…"); Spacer(); ProgressView() }
                case .code(let code): LabeledContent("Pairing code") { Text(code).font(.title2.monospacedDigit().bold()).textSelection(.enabled) }
                case .wrongCode: Text("The code was wrong. Choose Saplingagent in iPhone Settings again.")
                case .failed(let problem): Text(problem); Button("Start") { pairing.start() }
                case .paired: Label("Paired", systemImage: "checkmark.circle.fill")
                }
                if isPaired, pairing.step == .idle {
                    Button("Remove pairing", role: .destructive) { PhonePairing.forget(); isPaired = false }
                }
            }
        }
        .navigationTitle("Pair this iPhone").navigationBarTitleDisplayMode(.inline)
        .onChange(of: pairing.step) { if pairing.step == .paired { isPaired = true; paired() } }
        .onDisappear { pairing.stop() }
    }
}

private struct LoopbackView: View {
    var changed: () -> Void
    /// Merged into the profile in use, so its proxies and rules stay.
    static let override = "tun:\n  enable: true\n  loopback-address:\n    - 10.7.0.1\n"
    @State private var saved = false
    @State private var working = false
    private var vpn: LoopbackVPN { .shared }

    var body: some View {
        Form {
            if LoopbackVPN.isBuiltIn {
                Section {
                    Toggle(isOn: Binding(get: { vpn.isOn }, set: { on in
                        working = true
                        Task {
                            if on { await vpn.turnOn() } else { vpn.turnOff() }
                            working = false
                            changed()
                        }
                    })) { HStack { Text("Built-in VPN"); if working { ProgressView() } } }.disabled(working)
                    if let problem = vpn.problem { Text(problem).foregroundStyle(.red) }
                } header: { Text("Built-in (recommended)") } footer: {
                    Text("Leads this app back to this phone, so the AI can operate it. Without a proxy profile, your other traffic does not go through it. iOS runs one VPN at a time, so turning it on turns off other VPN apps. The first time, iOS asks for permission. If another VPN replaced it, it turns on again when the AI needs it.")
                }
                ProxySection(working: $working, changed: changed)
            }
            Section {
                Text("1. Install Clash Mi from the App Store. A profile you already use there keeps its proxies and rules.")
                Text("2. Save the override file below. In Clash Mi, open Core Settings > Overwrite, choose Add > Import Profile File, pick saplingagent-loopback.yaml from the Saplingagent folder, save it and select it.")
                Button(saved ? "Saved" : "Save the override file") {
                    let file = URL.documentsDirectory.appending(path: "saplingagent-loopback.yaml")
                    saved = (try? Data(Self.override.utf8).write(to: file)) != nil
                }
                Text("3. Turn on the VPN in Clash Mi.")
                Button("Turn on the VPN in Clash Mi") { UIApplication.shared.open(URL(string: "clashmi://connect")!) }
            } header: { Text(LoopbackVPN.isBuiltIn ? "Or with Clash Mi" : "With Clash Mi") } footer: {
                Text("iOS only opens its control services to a paired computer. The loopback leads the address 10.7.0.1 back to this phone, so this app can take that place. iOS runs one VPN at a time.")
            }
        }
        .task { await vpn.load() }
        .navigationTitle("Set up the loopback VPN").navigationBarTitleDisplayMode(.inline)
    }
}

private struct LicensesView: View {
    let file: URL

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading) {
                ForEach(Array(((try? String(contentsOf: file, encoding: .utf8)) ?? "").components(separatedBy: "\n\n").enumerated()), id: \.offset) { Text($1).padding(.bottom, 8) }
            }
            .font(.caption).padding()
        }
        .navigationTitle("Open-source licenses").navigationBarTitleDisplayMode(.inline)
    }
}
