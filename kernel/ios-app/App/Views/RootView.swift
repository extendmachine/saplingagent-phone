import SwiftUI

struct RootView: View {
    enum Pane: Hashable { case chat, page }
    enum Sheet: Identifiable { case conversations, settings, history; var id: Self { self } }

    @Environment(Store.self) private var store
    @Environment(PageController.self) private var page
    @Environment(\.horizontalSizeClass) private var width
    @State private var pane = Pane.chat
    @State private var sheet: Sheet?

    var body: some View {
        NavigationStack {
            Group {
                if width == .regular {
                    HStack(spacing: 0) {
                        ChatView(openSettings: { sheet = .settings }).frame(maxWidth: 440)
                        Divider()
                        PageView()
                    }
                } else {
                    // Both stay alive, so the page keeps its state and can be checked while chatting.
                    ZStack {
                        PageView().opacity(pane == .page ? 1 : 0).allowsHitTesting(pane == .page).accessibilityHidden(pane != .page)
                        ChatView(openSettings: { sheet = .settings }).background(Color(.systemBackground))
                            .opacity(pane == .chat ? 1 : 0).allowsHitTesting(pane == .chat).accessibilityHidden(pane != .chat)
                    }
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Conversations", systemImage: "list.bullet") { sheet = .conversations }
                }
                if width != .regular {
                    ToolbarItem(placement: .principal) {
                        Picker("View", selection: $pane) {
                            Text("Chat").tag(Pane.chat)
                            Text("Page").tag(Pane.page)
                        }
                        .pickerStyle(.segmented).frame(width: 170)
                    }
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    if pane == .page || width == .regular {
                        Menu("Page options", systemImage: "ellipsis.circle") {
                            Button("Reload page", systemImage: "arrow.clockwise") { page.reload() }
                            Button("History", systemImage: "clock.arrow.circlepath") { sheet = .history }
                        }
                    }
                    Button("Settings", systemImage: "gearshape") { sheet = .settings }
                }
            }
        }
        .onChange(of: pane) { UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil) }
        .sheet(item: $sheet) { sheet in
            switch sheet {
            case .conversations: ConversationsView()
            case .settings: SettingsView()
            case .history: HistoryView()
            }
        }
    }
}

struct PageView: View {
    @Environment(PageController.self) private var page

    var body: some View {
        WebViewHost(page: page)
            .ignoresSafeArea(.container, edges: .bottom)
            .overlay(alignment: .bottom) {
                if page.errorCount > 0 {
                    Label("The page has errors. Ask in Chat to fix them.", systemImage: "exclamationmark.triangle")
                        .font(.footnote).padding(10).background(.regularMaterial, in: .rect(cornerRadius: 10)).padding()
                }
            }
    }
}

private struct WebViewHost: UIViewRepresentable {
    let page: PageController
    func makeUIView(context: Context) -> UIView {
        let view = page.webView
        if view.url == nil { page.reload() }
        return view
    }
    func updateUIView(_ view: UIView, context: Context) {}
}

struct ConversationsView: View {
    @Environment(Store.self) private var store
    @Environment(Agent.self) private var agent
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(store.conversations.sorted { $0.updated > $1.updated }) { conversation in
                    Button {
                        store.currentID = conversation.id
                        dismiss()
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(conversation.title.isEmpty ? String(localized: "New conversation") : conversation.title).lineLimit(1)
                                Text(conversation.updated, format: .relative(presentation: .named)).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if conversation.id == store.currentID { Image(systemName: "checkmark").foregroundStyle(.tint) }
                        }
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .deleteDisabled(conversation.id == agent.runningID)
                    .swipeActions {
                        if conversation.id != agent.runningID {
                            Button("Delete", role: .destructive) { store.delete(conversation.id) }
                        }
                    }
                }
            }
            .navigationTitle("Conversations").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("New conversation", systemImage: "square.and.pencil") { store.newConversation(); dismiss() }
                }
            }
        }
    }
}

struct HistoryView: View {
    @Environment(PageController.self) private var page
    @Environment(Agent.self) private var agent
    @Environment(\.dismiss) private var dismiss
    @State private var versions: [ProjectFiles.Checkpoint] = []
    @State private var chosen: ProjectFiles.Checkpoint?
    @State private var problem: String?

    var body: some View {
        NavigationStack {
            List(versions) { version in
                Button { chosen = version } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Before: \(version.note)").lineLimit(2)
                        Text(version.date, format: .dateTime.month().day().hour().minute()).font(.caption).foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading).contentShape(.rect)
                }
                .buttonStyle(.plain).disabled(agent.isRunning)
            }
            .overlay {
                if versions.isEmpty {
                    ContentUnavailableView("No earlier versions", systemImage: "clock.arrow.circlepath", description: Text("The page is saved before each change the AI makes."))
                }
            }
            .navigationTitle("History").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } } }
            .confirmationDialog("Go back to this version?", isPresented: Binding(get: { chosen != nil }, set: { if !$0 { chosen = nil } }), titleVisibility: .visible, presenting: chosen) { version in
                Button("Restore") { restore(version) }
            } message: { _ in Text("The current page is saved first, so you can return to it. Data the page stored is not changed.") }
            .alert("Could not restore", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {} message: { Text(problem ?? "") }
        }
        .onAppear { versions = page.files.history() }
    }

    private func restore(_ version: ProjectFiles.Checkpoint) {
        do {
            try page.files.restore(version.id, note: String(localized: "Restoring an earlier version"))
            page.reload()
            dismiss()
        } catch { problem = error.localizedDescription }
    }
}
