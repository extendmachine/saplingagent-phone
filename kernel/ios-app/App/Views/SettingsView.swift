import SwiftUI

struct SettingsView: View {
    @Environment(Store.self) private var store
    @Environment(PageController.self) private var page
    @Environment(\.dismiss) private var dismiss
    @Environment(Agent.self) private var agent
    @State private var checking = false
    @State private var speakScreen = UIAccessibility.isSpeakScreenEnabled
    @AppStorage(FloatingWindow.preference) private var floatingWindow = true

    var body: some View {
        @Bindable var store = store
        NavigationStack {
            Form {
                if PhoneCore.isAvailable {
                    PhoneCoreSection(status: phone)
                } else if PhoneClient.isConfigured {
                    Section {
                        LabeledContent("Status") {
                            if checking || phone.isRestarting { ProgressView() } else { Text(phoneState) }
                        }
                        Button(phone.state == .running ? "Restart phone control" : "Turn on again") { Task { await phone.restart() } }.disabled(phone.isRestarting)
                        if phone.isRestarting { Text("Turning phone control on. Keep the phone unlocked…").font(.footnote).foregroundStyle(.secondary) }
                        else if phone.restartFailed { Text("Phone control did not start. On your Mac, run kernel/ios-app/run.sh again.").font(.footnote).foregroundStyle(.secondary) }
                        if FloatingWindow.isSupported { Toggle("Show progress in a floating window", isOn: $floatingWindow) }
                    } header: { Text("Phone control") } footer: {
                        Text("Lets the AI operate other apps while kernel/ios-app/run.sh runs on your Mac. iOS shows an “Automation Running” banner that apps cannot hide. Holding both volume buttons or closing the PhoneControl app stops phone control; turn it on again here while the Mac command is still running.")
                    }
                }
                Section {
                    ForEach(store.connections) { connection in
                        HStack {
                            Button { store.selectedConnectionID = connection.id } label: {
                                Image(systemName: connection.id == store.connection?.id ? "checkmark.circle.fill" : "circle").foregroundStyle(.tint)
                            }
                            .buttonStyle(.plain).accessibilityLabel("Use \(connection.name)")
                            NavigationLink {
                                ConnectionEditor(connection: connection, key: Keychain.read(connection.id), isNew: false)
                            } label: {
                                VStack(alignment: .leading) {
                                    Text(connection.name)
                                    Text(connection.model).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                    ForEach(Connection.presets) { preset in
                        if !store.connections.contains(where: { $0.baseURL == preset.baseURL }) {
                            NavigationLink { ConnectionEditor(connection: preset, key: "", isNew: true) } label: { Label("Add \(preset.name)", systemImage: "plus") }
                        }
                    }
                    NavigationLink { ConnectionEditor(connection: Connection(), key: "", isNew: true) } label: { Label("Add another service", systemImage: "plus") }
                } header: { Text("AI models") } footer: {
                    Text("Your messages, pictures and, while the AI operates the phone, screen contents go to the service you choose. Keys stay in this phone's keychain.")
                }
                Section {
                    Button("Reload page") { page.reload(); dismiss() }
                    NavigationLink("Page history") { HistoryView(close: { dismiss() }) }
                } header: { Text("Page") } footer: { Text("The page is saved before each change the AI makes.") }
                if PhoneClient.isConfigured, !PhoneCore.isAvailable {
                    Section {
                        LabeledContent("Speak Screen") { Text(speakScreen ? "On" : "Off") }
                        #if DEBUG
                        // Undocumented address, so only builds from run.sh have it. iOS opens the first page of Settings.
                        Button("Open iPhone Settings") { UIApplication.shared.open(URL(string: "App-prefs:")!) }
                        #endif
                    } header: { Text("Accessibility") } footer: {
                        Text("Some apps, such as those made with Flutter, only show their buttons to the AI while Speak Screen is on. Turn it on in Settings > Accessibility > Spoken Content (or Read & Speak) > Speak Screen, then close and reopen that app.")
                    }
                }
                Section {
                    Link("Source code", destination: URL(string: "https://github.com/extendmachine/saplingagent-phone")!)
                } footer: {
                    Text("Version \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")").frame(maxWidth: .infinity)
                }
            }
            .navigationTitle("Settings").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } } }
        }
        .tint(Theme.strong)
        .onAppear { if !PhoneCore.isAvailable { check() } }
        .onReceive(NotificationCenter.default.publisher(for: UIAccessibility.speakScreenStatusDidChangeNotification)) { _ in speakScreen = UIAccessibility.isSpeakScreenEnabled }
    }

    private func check() {
        checking = true
        Task { await phone.check(); checking = false }
    }

    private var phone: PhoneStatus { agent.toolbox.phoneStatus }

    private var phoneState: LocalizedStringKey {
        switch phone.state {
        case .running: "Running"
        case .stopped: "Stopped with the volume buttons"
        default: "Not running"
        }
    }
}

private struct ConnectionEditor: View {
    @State var connection: Connection
    @State var key: String
    let isNew: Bool

    @Environment(Store.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var models: [String] = []
    @State private var loading = false
    @State private var problem: String?

    var body: some View {
        Form {
            Section {
                TextField("Name", text: $connection.name)
                Picker("Protocol", selection: $connection.kind) {
                    Text(verbatim: "OpenAI Chat Completions").tag(Connection.Kind.openai)
                    Text(verbatim: "Anthropic Messages").tag(Connection.Kind.anthropic)
                }
                TextField("Service address", text: $connection.baseURL, prompt: Text(verbatim: "https://api.example.com/v1"))
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                SecureField("API key", text: $key)
            }
            Section {
                TextField("Model", text: $connection.model).textInputAutocapitalization(.never).autocorrectionDisabled()
                Button { load() } label: {
                    HStack { Text("Get models from the service"); if loading { Spacer(); ProgressView() } }
                }
                .disabled(loading || connection.baseURL.isEmpty)
                if !models.isEmpty {
                    Picker("Available models", selection: $connection.model) {
                        if !models.contains(connection.model) { Text(connection.model).tag(connection.model) }
                        ForEach(models, id: \.self) { Text($0).tag($0) }
                    }
                    .pickerStyle(.navigationLink)
                }
                Toggle("Model can see pictures", isOn: $connection.supportsImages)
                if connection.kind == .anthropic {
                    LabeledContent("Output limit (tokens)") {
                        TextField("Output limit (tokens)", value: $connection.maxOutput, format: .number.grouping(.never)).keyboardType(.numberPad).multilineTextAlignment(.trailing)
                    }
                }
            } footer: { if let problem { Text(problem).foregroundStyle(.red) } }
            if !isNew {
                Section { Button("Delete connection", role: .destructive) { store.deleteConnection(connection.id); dismiss() } }
            }
        }
        .navigationTitle(connection.name.isEmpty ? tr("New connection") : connection.name).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Save", action: save).disabled(!connection.isComplete) } }
    }

    private func load() {
        problem = nil
        loading = true
        Task {
            defer { loading = false }
            do {
                models = try await ModelClient(connection: connection, key: trimmedKey, loadImage: { _ in nil }).models()
                if models.isEmpty { problem = tr("The service did not return a list. Enter the model name yourself.") }
            } catch { problem = error.localizedDescription }
        }
    }

    private var trimmedKey: String { key.trimmingCharacters(in: .whitespacesAndNewlines) }

    private func save() {
        connection.baseURL = connection.baseURL.trimmingCharacters(in: .whitespacesAndNewlines)
        connection.model = connection.model.trimmingCharacters(in: .whitespacesAndNewlines)
        connection.maxOutput = max(1000, connection.maxOutput)
        if connection.name.isEmpty { connection.name = URL(string: connection.baseURL)?.host ?? connection.model }
        do { try store.saveConnection(connection, key: trimmedKey); dismiss() } catch { problem = error.localizedDescription }
    }
}
