import PhotosUI
import SwiftUI

struct ChatView: View {
    var collapse: () -> Void
    var openSettings: () -> Void

    @Environment(Store.self) private var store
    @Environment(Agent.self) private var agent
    @Environment(\.locale) private var locale
    @State private var renaming = false
    @State private var deleting = false
    @State private var title = ""
    @State private var draft = ""
    @State private var pictures: [UIImage] = []
    @State private var picked: [PhotosPickerItem] = []
    @State private var showsPhotos = false
    @State private var showsCamera = false
    @State private var problem: String?
    @State private var waiting: (() -> Void)?
    @FocusState private var focused: Bool

    private var messages: [Message] { store.current.messages }
    private var runsHere: Bool { agent.runningID == store.currentID }

    var body: some View {
        VStack(spacing: 0) {
            titleBar
            sessionBar
            transcript
            composer
        }
        .background(Theme.background)
        .task(id: store.connection) { await store.loadModels() }
        .photosPicker(isPresented: $showsPhotos, selection: $picked, maxSelectionCount: 4, matching: .images)
        .onChange(of: picked) { loadPicked() }
        .fullScreenCover(isPresented: $showsCamera) { CameraView { pictures.append($0) }.ignoresSafeArea() }
        .alert("Something went wrong", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {} message: { Text(problem ?? "") }
        .alert("Send your data to this AI service?", isPresented: Binding(get: { waiting != nil }, set: { if !$0 { waiting = nil } }), presenting: waiting) { action in
            Button("Allow") { store.allowConnection(); action() }
            Button("Cancel", role: .cancel) {}
        } message: { _ in Text(permissionText) }
        .alert("Rename conversation", isPresented: $renaming) {
            TextField("Title", text: $title)
            Button("Save") { store.rename(store.currentID, title.trimmingCharacters(in: .whitespacesAndNewlines)) }
            Button("Cancel", role: .cancel) {}
        }
        .confirmationDialog("Delete this conversation?", isPresented: $deleting, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { store.delete(store.currentID) }
        }
    }

    private var titleBar: some View {
        HStack(spacing: 9) {
            Image(systemName: "bubble.left").font(.system(size: 15))
            Text("AI chat").font(.system(size: 14, weight: .semibold))
            Spacer()
            Button(action: collapse) { Image(systemName: "chevron.right").font(.system(size: 15, weight: .medium)).frame(width: 44, height: 44).contentShape(.rect) }
                .accessibilityLabel(Text("Collapse chat"))
        }
        .foregroundStyle(Theme.label).padding(.leading, 20).padding(.trailing, 8).frame(height: 50)
        .overlay(alignment: .top) { Theme.line.frame(height: 1) }
        .overlay(alignment: .bottom) { Theme.line.frame(height: 1) }
    }

    private var sessionBar: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 6) {
                Text("Chat").font(.system(size: 12, weight: .semibold)).foregroundStyle(Theme.muted)
                Menu {
                    Picker("Switch conversation", selection: Bindable(store).currentID) {
                        ForEach(store.conversations.sorted { $0.updated > $1.updated }) { Text(name($0)).tag($0.id) }
                    }
                } label: { SelectLabel(text: name(store.current)) }
                    .accessibilityLabel(Text("Switch conversation")).accessibilityValue(name(store.current))
                IconButton("Rename conversation", icon: "pencil") { title = store.current.title; renaming = true }
                IconButton("Delete conversation", icon: "trash") { deleting = true }.disabled(runsHere).opacity(runsHere ? 0.4 : 1)
            }
            Button { store.newConversation() } label: { Label("New conversation", systemImage: "plus").font(.system(size: 13)).frame(height: 36).contentShape(.rect) }
                .foregroundStyle(Theme.muted)
        }
        .padding(.leading, 18).padding(.trailing, 10).padding(.top, 10)
    }

    private func name(_ conversation: Conversation) -> String {
        if conversation.messages.isEmpty && conversation.title.isEmpty { return tr("New conversation") }
        let date = conversation.updated.formatted(.dateTime.month().day().locale(locale))
        return (conversation.title.isEmpty ? tr("Untitled") : conversation.title) + " · " + date
    }

    @ViewBuilder private var transcript: some View {
        if messages.isEmpty {
            welcome.frame(maxWidth: .infinity, maxHeight: .infinity).contentShape(.rect).onTapGesture { focused = false }
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    let items = TranscriptItem.make(messages)
                    ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                        // One author line per answer, however many steps it took.
                        if !item.isPrompt, index == 0 || items[index - 1].isPrompt { AuthorLine().padding(.bottom, -8) }
                        TranscriptRow(item: item)
                    }
                    if runsHere {
                        if items.last?.isPrompt == true { AuthorLine().padding(.bottom, -8) }
                        if !agent.liveText.isEmpty { MarkdownText(text: agent.liveText) }
                    }
                    if let failure = agent.failure, failure.id == store.currentID {
                        HStack(alignment: .top, spacing: 12) {
                            Text(failure.text).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                            Button("Try again", systemImage: "arrow.counterclockwise") { withPermission { agent.retry() } }
                        }
                        .font(.system(size: 13)).foregroundStyle(Theme.warning)
                    }
                }
                .padding(20).frame(maxWidth: .infinity, alignment: .leading)
            }
            .defaultScrollAnchor(.bottom)
            .scrollDismissesKeyboard(.interactively)
            .id(store.currentID)
        }
    }

    private var welcome: some View {
        VStack(spacing: 10) {
            Text("Start with one conversation.").font(.system(size: 23, weight: .medium))
            if store.connection?.isComplete == true {
                Text("Tell Saplingagent what you want to build.").font(.system(size: 14)).foregroundStyle(Theme.muted)
            } else {
                Text("Connect an AI model to start. You need an API key from the provider.").font(.system(size: 14)).foregroundStyle(Theme.muted)
                Button("Connect a model", action: openSettings).font(.system(size: 14, weight: .medium)).foregroundStyle(.white)
                    .padding(.horizontal, 16).frame(height: 40).background(Theme.strong, in: .rect(cornerRadius: 11)).padding(.top, 6)
            }
        }
        .multilineTextAlignment(.center).padding(.horizontal, 28)
    }

    private var composer: some View {
        VStack(alignment: .leading, spacing: 10) {
            PhoneStoppedBanner(status: agent.toolbox.phoneStatus)
            modelBar
            VStack(alignment: .leading, spacing: 8) {
                if !pictures.isEmpty { attachments }
                TextField("Message", text: $draft, prompt: Text("Describe your idea…"), axis: .vertical).lineLimit(2...6).focused($focused)
                    .font(.system(size: 16)).accessibilityIdentifier("message")
                HStack {
                    Menu {
                        if UIImagePickerController.isSourceTypeAvailable(.camera) { Button("Take photo", systemImage: "camera") { showsCamera = true } }
                        Button("Choose photos", systemImage: "photo") { showsPhotos = true }
                    } label: { Image(systemName: "paperclip").font(.system(size: 17)).frame(width: 38, height: 38).contentShape(.rect) }
                        .foregroundStyle(Theme.muted).accessibilityLabel(Text("Add a picture")).padding(.leading, -8)
                    Spacer()
                    if agent.isRunning {
                        Button { agent.stop() } label: { sendIcon("stop.fill", size: 13, active: true) }.accessibilityLabel(Text("Stop"))
                    } else {
                        Button { withPermission(send) } label: { sendIcon("arrow.up", size: 17, active: canSend) }.disabled(!canSend).accessibilityLabel(Text("Send"))
                    }
                }
            }
            .padding(14).padding(.bottom, -4)
            .background(.white, in: .rect(cornerRadius: 14))
            .overlay { RoundedRectangle(cornerRadius: 14).stroke(focused ? Color(hex: 0xB4BFA9) : Theme.line) }
            HStack(spacing: 6) {
                if agent.isRunning { ProgressView().controlSize(.mini) }
                else { Circle().fill(store.connection?.isComplete == true ? Color(hex: 0x88A477) : Color(hex: 0xB5825D)).frame(width: 5, height: 5) }
                Text(status).lineLimit(1)
            }
            .font(.system(size: 12)).foregroundStyle(Theme.muted)
        }
        .padding(.horizontal, 16).padding(.top, 8).padding(.bottom, 10)
    }

    private var status: String {
        if agent.isRunning { return agent.activity.isEmpty ? tr("Thinking…") : agent.activity }
        if let connection = store.connection, connection.isComplete { return connection.model }
        return tr("No model connected")
    }

    @ViewBuilder private var modelBar: some View {
        if let connection = store.connection {
            HStack(spacing: 8) {
                Menu {
                    Picker("AI service", selection: Binding(get: { connection.id }, set: { store.selectedConnectionID = $0 })) {
                        ForEach(store.connections) { Text($0.name).tag($0.id) }
                    }
                } label: { SelectLabel(text: connection.name) }
                    .accessibilityLabel(Text("AI service")).accessibilityValue(connection.name)
                Menu {
                    Picker("AI model", selection: Binding(get: { connection.model }, set: { store.chooseModel($0) })) {
                        let models = store.modelLists[connection.id] ?? []
                        if !models.contains(connection.model) { Text(connection.model).tag(connection.model) }
                        ForEach(models, id: \.self) { Text($0).tag($0) }
                    }
                } label: { SelectLabel(text: connection.model.isEmpty ? tr("Choose a model") : connection.model) }
                    .menuOrder(.fixed).accessibilityLabel(Text("AI model")).accessibilityValue(connection.model)
            }
            .disabled(agent.isRunning).opacity(agent.isRunning ? 0.6 : 1)
        }
    }

    private func sendIcon(_ name: String, size: CGFloat, active: Bool) -> some View {
        Image(systemName: name).font(.system(size: size, weight: .medium)).foregroundStyle(active ? .white : Color(hex: 0x9CA694))
            .frame(width: 38, height: 38).background(active ? Theme.strong : Theme.faint, in: .rect(cornerRadius: 11))
    }

    private var attachments: some View {
        ScrollView(.horizontal) {
            HStack {
                ForEach(pictures.indices, id: \.self) { index in
                    Image(uiImage: pictures[index]).resizable().scaledToFill().frame(width: 56, height: 56).clipShape(.rect(cornerRadius: 8))
                        .overlay(alignment: .topTrailing) {
                            Button("Remove picture", systemImage: "xmark.circle.fill") { pictures.remove(at: index) }
                                .labelStyle(.iconOnly).foregroundStyle(.white, .black.opacity(0.6)).padding(2)
                        }
                }
            }
        }
    }

    private var canSend: Bool {
        store.connection?.isComplete == true && !(draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && pictures.isEmpty)
    }

    private var permissionText: String {
        let name = store.connection?.name ?? "", host = store.connection?.host ?? ""
        let base = tr("Your messages, the pictures you add and the files of your page go to \(name) (\(host)), a third-party AI service, to answer you.")
        return PhoneClient.isConfigured ? base + " " + tr("While the AI operates the phone, screen contents go there too.") : base
    }

    /// Asks once per service before anything is sent to it.
    private func withPermission(_ action: @escaping () -> Void) {
        if store.needsPermission { waiting = action } else { action() }
    }

    private func send() {
        do {
            let names = try pictures.map { try store.addImage($0) }
            agent.send(draft.trimmingCharacters(in: .whitespacesAndNewlines), images: names)
            draft = ""
            pictures = []
            focused = false
        } catch { problem = error.localizedDescription }
    }

    private func loadPicked() {
        let items = picked
        if items.isEmpty { return }
        picked = []
        Task {
            for item in items {
                if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) { pictures.append(image) }
                else { problem = tr("A picture could not be opened.") }
            }
        }
    }
}

/// Appears when phone control stopped, and turns it on again.
private struct PhoneStoppedBanner: View {
    let status: PhoneStatus
    @Environment(\.scenePhase) private var phase

    var body: some View {
        content.onChange(of: phase) { if phase == .active { Task { await status.check(quietly: true) } } }
    }

    private func turnOnVPN() {
        guard LoopbackVPN.isPreferred else { UIApplication.shared.open(URL(string: "clashmi://connect")!); return }
        Task { await LoopbackVPN.shared.turnOn(); await status.check() }
    }

    @ViewBuilder private var content: some View {
        if ![.unknown, .running].contains(status.state) || status.isRestarting || status.restartFailed {
            HStack(spacing: 12) {
                Text(status.isRestarting ? "Turning phone control on. Keep the phone unlocked…"
                     : status.restartFailed ? "Phone control did not start. On your Mac, run kernel/ios-app/run.sh again."
                     : status.state == .unpaired ? "Phone control needs a pairing. Open Settings > Phone control > Pair this iPhone."
                     : status.state == .loopbackOff ? "Phone control needs the loopback VPN."
                     : status.state == .stopped ? "Phone control was stopped with the volume buttons."
                     : "Phone control is not running.")
                    .frame(maxWidth: .infinity, alignment: .leading)
                if status.isRestarting { ProgressView().controlSize(.small) }
                else if status.state == .loopbackOff { Button("Turn on") { turnOnVPN() }.fontWeight(.semibold).foregroundStyle(Theme.strong) }
                else if status.state != .unpaired { Button("Turn on again") { Task { await status.restart() } }.fontWeight(.semibold).foregroundStyle(Theme.strong) }
            }
            .font(.system(size: 13)).padding(12).background(Theme.bubble, in: .rect(cornerRadius: 11))
        }
    }
}

/// What the chat shows: prompts, answer text, and tool steps with neighbours of the same kind merged.
struct TranscriptItem: Identifiable {
    enum Content { case prompt(Message), text(String), steps(String, [ToolResult]) }
    var id: String
    var content: Content

    var isPrompt: Bool { if case .prompt = content { return true } else { return false } }

    @MainActor static func make(_ messages: [Message]) -> [TranscriptItem] {
        var items: [TranscriptItem] = []
        for message in messages {
            if message.isPrompt { items.append(TranscriptItem(id: message.id.uuidString, content: .prompt(message))); continue }
            for (index, block) in message.blocks.enumerated() {
                let id = "\(message.id)-\(index)"
                switch block {
                case .text(let text) where !text.allSatisfy(\.isWhitespace): items.append(TranscriptItem(id: id, content: .text(text)))
                case .toolResult(let result):
                    let label = Agent.label(result.name)
                    if case .steps(label, let earlier)? = items.last?.content { items[items.count - 1].content = .steps(label, earlier + [result]) }
                    else { items.append(TranscriptItem(id: id, content: .steps(label, [result]))) }
                default: break
                }
            }
        }
        return items
    }
}

private struct AuthorLine: View {
    var body: some View { Text(verbatim: "Saplingagent").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.label) }
}

private struct TranscriptRow: View {
    let item: TranscriptItem

    var body: some View {
        switch item.content {
        case .prompt(let message): PromptRow(message: message)
        case .text(let text): MarkdownText(text: text)
        case .steps(let label, let results): StepsRow(label: label, results: results).padding(.vertical, -5)
        }
    }
}

private struct PromptRow: View {
    let message: Message

    var body: some View {
        VStack(alignment: .trailing, spacing: 6) {
            ForEach(images, id: \.self) { AttachmentImage(name: $0) }
            if !message.text.isEmpty {
                Text(message.text).textSelection(.enabled).font(.system(size: 15)).lineSpacing(4).padding(.horizontal, 16).padding(.vertical, 11)
                    .background(Theme.bubble, in: .rect(topLeadingRadius: 16, bottomLeadingRadius: 16, bottomTrailingRadius: 4, topTrailingRadius: 16))
            }
        }
        .frame(maxWidth: .infinity, alignment: .trailing).padding(.leading, 40)
    }

    private var images: [String] { message.blocks.compactMap { if case .image(let name) = $0 { return name } else { return nil } } }
}

/// One quiet line per kind of step. Tap it to see what the tools returned.
private struct StepsRow: View {
    let label: String
    let results: [ToolResult]
    @State private var expanded = false

    var body: some View {
        let failed = results.contains(where: \.isError)
        VStack(alignment: .leading, spacing: 8) {
            Button { expanded.toggle() } label: {
                HStack(spacing: 6) {
                    Image(systemName: failed ? "exclamationmark.circle" : "checkmark").font(.system(size: 11, weight: .semibold)).accessibilityHidden(true)
                    Text(label)
                    if results.count > 1 { Text(verbatim: "×\(results.count)").monospacedDigit() }
                    Image(systemName: expanded ? "chevron.down" : "chevron.right").font(.system(size: 9, weight: .semibold)).accessibilityHidden(true)
                }
                .font(.system(size: 12)).foregroundStyle(failed ? Theme.warning : Theme.muted).frame(minHeight: 24).contentShape(.rect)
            }
            .buttonStyle(.plain).accessibilityElement(children: .combine)
            if expanded {
                ForEach(results, id: \.callID) { result in
                    VStack(alignment: .leading, spacing: 8) {
                        if let image = result.image { AttachmentImage(name: image) }
                        Text(result.text.prefix(4000)).font(.caption.monospaced()).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(10).background(Color(hex: 0xEFF2EA), in: .rect(cornerRadius: 10))
                }
            }
        }
    }
}

private struct AttachmentImage: View {
    let name: String
    @Environment(Store.self) private var store
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image { Image(uiImage: image).resizable().scaledToFit() } else { Color(.secondarySystemBackground) }
        }
        .frame(maxWidth: 220, maxHeight: 280).clipShape(.rect(cornerRadius: 12))
        .task(id: name) { image = store.imageData(name).flatMap(UIImage.init(data:)) }
    }
}

/// Shows headings, lists, inline styles and code blocks. Everything else appears as plain text.
struct MarkdownText: View {
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(Array(text.components(separatedBy: "```").enumerated()), id: \.offset) { index, part in
                if index.isMultiple(of: 2) {
                    let trimmed = part.trimmingCharacters(in: .newlines)
                    if !trimmed.isEmpty { Text(Self.styled(trimmed)).font(.system(size: 15)).lineSpacing(5).textSelection(.enabled) }
                } else {
                    ScrollView(.horizontal) {
                        Text(part.drop { $0 != "\n" }.trimmingCharacters(in: .newlines)).font(.footnote.monospaced()).textSelection(.enabled).padding(10)
                    }
                    .background(Color(hex: 0xEFF2EA), in: .rect(cornerRadius: 12))
                }
            }
        }
    }

    static func styled(_ text: String) -> AttributedString {
        var output = AttributedString()
        for (index, line) in text.components(separatedBy: "\n").enumerated() {
            if index > 0 { output += AttributedString("\n") }
            var content = line[...]
            let hashes = line.prefix { $0 == "#" }.count
            let isHeading = (1...6).contains(hashes) && line.dropFirst(hashes).hasPrefix(" ")
            if isHeading { content = line.dropFirst(hashes + 1) }
            let indent = content.prefix { $0 == " " }
            if content.dropFirst(indent.count).hasPrefix("- ") || content.dropFirst(indent.count).hasPrefix("* ") {
                content = indent + "• " + content.dropFirst(indent.count + 2)
            }
            var part = (try? AttributedString(markdown: String(content), options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace))) ?? AttributedString(content)
            for run in part.runs where run.inlinePresentationIntent?.contains(.code) == true { part[run.range].backgroundColor = Theme.bubble }
            if isHeading { part.font = .headline }
            output += part
        }
        return output
    }
}

private struct CameraView: UIViewControllerRepresentable {
    var onPhoto: (UIImage) -> Void
    @Environment(\.dismiss) private var dismiss

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ controller: UIImagePickerController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(self) }

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let parent: CameraView
        init(_ parent: CameraView) { self.parent = parent }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            if let image = info[.originalImage] as? UIImage { parent.onPhoto(image) }
            parent.dismiss()
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { parent.dismiss() }
    }
}
