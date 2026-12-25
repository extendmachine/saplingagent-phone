import SwiftUI
import UniformTypeIdentifiers

/// The user's Clash profiles for the built-in VPN.
struct ProxySection: View {
    @Binding var working: Bool
    var changed: () -> Void
    @State private var isImporting = false
    @State private var isAddingLink = false
    @State private var link = ""
    @State private var problem: String?
    private var profiles: ClashProfiles { .shared }
    private var vpn: LoopbackVPN { .shared }

    var body: some View {
        Section {
            choice(Text("No proxy, only the loopback"), id: nil)
            ForEach(profiles.profiles) { profile in
                HStack {
                    choice(Text(verbatim: profile.name), id: profile.id)
                    if profile.link != nil {
                        Button { run(ifSelected: profile.id) { try await profiles.update(profile) } } label: { Image(systemName: "arrow.clockwise") }
                            .buttonStyle(.borderless).accessibilityLabel("Update \(profile.name)")
                    }
                }
                .swipeActions {
                    Button("Delete", role: .destructive) { run(ifSelected: profile.id) { profiles.delete(profile.id) } }
                }
            }
            Button("Import a profile file") { isImporting = true }
            Button("Add a subscription link") { link = ""; isAddingLink = true }
            if vpn.status == .connected, profiles.selected != nil { NavigationLink("Choose servers") { ServersView() } }
            if let problem { Text(problem).foregroundStyle(.red) }
        } header: { Text("Proxy (Clash profile)") } footer: {
            Text("With a profile, all traffic of this phone goes where the profile's rules say, and the AI can operate the phone at the same time. Profiles stay on this phone and the AI cannot read them.")
        }
        .disabled(working)
        .fileImporter(isPresented: $isImporting, allowedContentTypes: [.yaml, .text, .data]) { result in
            run { try profiles.add(file: result.get()) }
        }
        .alert("Add a subscription link", isPresented: $isAddingLink) {
            TextField("https://", text: $link).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            Button("Add") { run { try await profiles.add(link: link) } }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func choice(_ name: Text, id: UUID?) -> some View {
        Button { run { profiles.select(id) } } label: {
            HStack {
                Image(systemName: profiles.selected?.id == id ? "checkmark.circle.fill" : "circle").foregroundStyle(.tint)
                name.foregroundStyle(Color.primary)
                Spacer()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(profiles.selected?.id == id ? .isSelected : [])
    }

    /// Changes the profiles and starts the VPN again if that touches the one in use.
    private func run(ifSelected id: UUID? = nil, _ change: @escaping () async throws -> Void) {
        working = true
        problem = nil
        Task {
            let old = profiles.selected?.id
            do {
                try await change()
                if profiles.selected?.id != old || (id != nil && id == old) { await vpn.profileChanged(); changed() }
            } catch { problem = error.localizedDescription }
            working = false
        }
    }
}

/// The proxy groups of the running profile.
private struct ServersView: View {
    @State private var groups: [ClashGroup] = []
    @State private var memory: [String: Int] = [:]
    @State private var problem: String?

    var body: some View {
        Form {
            Section {
                ForEach(groups) { group in
                    NavigationLink { GroupView(name: group.name, groups: $groups) } label: { LabeledContent(group.name) { Text(group.now).lineLimit(1) } }
                }
                if let problem { Text(problem).foregroundStyle(.red) }
            } footer: {
                if let used = memory["used"], let free = memory["available"] {
                    Text("The VPN uses \(used >> 20) of \((used + free) >> 20) MB of memory. iOS turns it off when it uses more; then choose a smaller profile.")
                }
            }
        }
        .navigationTitle("Choose servers").navigationBarTitleDisplayMode(.inline)
        .task {
            do {
                groups = try await LoopbackVPN.shared.ask("groups", as: [ClashGroup].self) ?? []
                memory = try await LoopbackVPN.shared.ask("memory", as: [String: Int].self) ?? [:]
            } catch { problem = error.localizedDescription }
        }
    }
}

private struct GroupView: View {
    let name: String
    @Binding var groups: [ClashGroup]
    @State private var testing = false
    @State private var problem: String?
    private var group: ClashGroup? { groups.first { $0.name == name } }

    var body: some View {
        Form {
            Section {
                ForEach(group?.nodes ?? []) { node in
                    Button { act("select", node.name) } label: {
                        HStack {
                            Image(systemName: node.name == group?.now ? "checkmark.circle.fill" : "circle").foregroundStyle(.tint)
                            Text(node.name).foregroundStyle(Color.primary)
                            Spacer()
                            if let delay = node.delay { Text(verbatim: "\(delay) ms").foregroundStyle(.secondary) }
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).disabled(group?.selectable != true)
                    .accessibilityAddTraits(node.name == group?.now ? .isSelected : [])
                }
                if let problem { Text(problem).foregroundStyle(.red) }
            } footer: { if group?.selectable == false { Text("This group chooses its server by itself.") } }
        }
        .navigationTitle(name).navigationBarTitleDisplayMode(.inline)
        .toolbar {
            Button { testing = true; act("test") } label: { if testing { ProgressView() } else { Text("Test speed") } }.disabled(testing)
        }
    }

    private func act(_ action: String, _ node: String = "") {
        problem = nil
        Task {
            do { _ = try await LoopbackVPN.shared.ask(action, group: name, name: node, as: Bool.self) } catch { problem = error.localizedDescription }
            if let new = try? await LoopbackVPN.shared.ask("groups", as: [ClashGroup].self) { groups = new }
            testing = false
        }
    }
}
