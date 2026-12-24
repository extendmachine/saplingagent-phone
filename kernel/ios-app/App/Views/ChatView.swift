import PhotosUI
import SwiftUI

struct ChatView: View {
    var openSettings: () -> Void

    @Environment(Store.self) private var store
    @Environment(Agent.self) private var agent
    @State private var draft = ""
    @State private var pictures: [UIImage] = []
    @State private var picked: [PhotosPickerItem] = []
    @State private var showsPhotos = false
    @State private var showsCamera = false
    @State private var problem: String?
    @FocusState private var focused: Bool

    private var messages: [Message] { store.current.messages }
    private var runsHere: Bool { agent.runningID == store.currentID }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if messages.isEmpty { empty }
                ForEach(messages.filter(\.hasVisibleContent)) { MessageRow(message: $0) }
                if runsHere {
                    if !agent.liveText.isEmpty { MarkdownText(text: agent.liveText) }
                    HStack(spacing: 8) { ProgressView(); Text(agent.activity).foregroundStyle(.secondary) }.font(.subheadline)
                }
                if let failure = agent.failure, failure.id == store.currentID {
                    VStack(alignment: .leading, spacing: 8) {
                        Label(failure.text, systemImage: "exclamationmark.triangle").textSelection(.enabled)
                        Button("Try again") { agent.retry() }.buttonStyle(.bordered)
                    }
                    .font(.subheadline).foregroundStyle(.red)
                }
            }
            .padding().frame(maxWidth: .infinity, alignment: .leading)
        }
        .defaultScrollAnchor(messages.isEmpty ? .top : .bottom)
        .scrollDismissesKeyboard(.interactively)
        .id(store.currentID)
        .safeAreaInset(edge: .bottom) { composer }
        .photosPicker(isPresented: $showsPhotos, selection: $picked, maxSelectionCount: 4, matching: .images)
        .onChange(of: picked) { loadPicked() }
        .fullScreenCover(isPresented: $showsCamera) { CameraView { pictures.append($0) }.ignoresSafeArea() }
        .alert("Something went wrong", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {} message: { Text(problem ?? "") }
    }

    @ViewBuilder private var empty: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("What should your app do?").font(.title2.bold())
            if store.connection?.isComplete == true {
                Text("Describe a page to build or change, or something to do in another app.").foregroundStyle(.secondary)
                ForEach([String(localized: "Turn the page into a shopping list I can check off"),
                         String(localized: "Make a page that counts the calories in a photo of my meal"),
                         String(localized: "Open Settings on my phone and tell me the iOS version")], id: \.self) { example in
                    Button { draft = example; focused = true } label: { Text(example).multilineTextAlignment(.leading) }.buttonStyle(.bordered)
                }
            } else {
                Text("Connect an AI model to start. You need an API key from the provider.").foregroundStyle(.secondary)
                Button("Connect a model", action: openSettings).buttonStyle(.borderedProminent)
            }
        }
        .padding(.top, 40)
    }

    private var composer: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !pictures.isEmpty {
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
            HStack(alignment: .bottom, spacing: 10) {
                Menu("Add a picture", systemImage: "plus") {
                    if UIImagePickerController.isSourceTypeAvailable(.camera) { Button("Take photo", systemImage: "camera") { showsCamera = true } }
                    Button("Choose photos", systemImage: "photo") { showsPhotos = true }
                }
                .labelStyle(.iconOnly).font(.title3).frame(width: 36, height: 36)
                TextField("Message", text: $draft, axis: .vertical).lineLimit(1...6).focused($focused)
                    .padding(.horizontal, 12).padding(.vertical, 8).background(Color(.secondarySystemBackground), in: .rect(cornerRadius: 18))
                    .accessibilityIdentifier("message")
                if agent.isRunning {
                    Button("Stop", systemImage: "stop.circle.fill") { agent.stop() }.labelStyle(.iconOnly).font(.system(size: 32))
                } else {
                    Button("Send", systemImage: "arrow.up.circle.fill", action: send).labelStyle(.iconOnly).font(.system(size: 32)).disabled(!canSend)
                }
            }
        }
        .padding(.horizontal).padding(.vertical, 8).background(.bar)
    }

    private var canSend: Bool {
        store.connection?.isComplete == true && !(draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && pictures.isEmpty)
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
                else { problem = String(localized: "A picture could not be opened.") }
            }
        }
    }
}

private extension Message {
    /// Replies that only call tools show nothing themselves; the tool results follow.
    var hasVisibleContent: Bool {
        blocks.contains {
            switch $0 {
            case .text, .image, .toolResult: return true
            case .reasoning, .toolCall: return false
            }
        }
    }
}

struct MessageRow: View {
    let message: Message
    @Environment(Store.self) private var store

    var body: some View {
        if message.isPrompt {
            VStack(alignment: .trailing, spacing: 6) {
                ForEach(images, id: \.self) { AttachmentImage(name: $0) }
                if !message.text.isEmpty {
                    Text(message.text).textSelection(.enabled).padding(.horizontal, 14).padding(.vertical, 9)
                        .background(Color.accentColor.opacity(0.18), in: .rect(cornerRadius: 18))
                }
            }
            .frame(maxWidth: .infinity, alignment: .trailing).padding(.leading, 40)
        } else {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(message.blocks.indices, id: \.self) { index in
                    switch message.blocks[index] {
                    case .text(let text): MarkdownText(text: text)
                    case .toolResult(let result): ToolRow(result: result)
                    default: EmptyView()
                    }
                }
            }
        }
    }

    private var images: [String] { message.blocks.compactMap { if case .image(let name) = $0 { return name } else { return nil } } }
}

private struct ToolRow: View {
    let result: ToolResult

    var body: some View {
        DisclosureGroup {
            VStack(alignment: .leading, spacing: 8) {
                if let image = result.image { AttachmentImage(name: image) }
                Text(result.text.prefix(4000)).font(.caption.monospaced()).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.top, 6)
        } label: {
            Label(Agent.label(result.name), systemImage: result.isError ? "exclamationmark.circle" : "checkmark.circle").font(.footnote)
        }
        .tint(.secondary).foregroundStyle(.secondary)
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
                    if !trimmed.isEmpty { Text(Self.styled(trimmed)).textSelection(.enabled) }
                } else {
                    ScrollView(.horizontal) {
                        Text(part.drop { $0 != "\n" }.trimmingCharacters(in: .newlines)).font(.footnote.monospaced()).textSelection(.enabled).padding(10)
                    }
                    .background(Color(.secondarySystemBackground), in: .rect(cornerRadius: 8))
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
