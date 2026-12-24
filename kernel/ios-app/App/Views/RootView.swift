import SwiftUI

/// Same layout as the Android edition: a header, the user's page, and a chat panel over it
/// that collapses to a tab on the right edge.
struct RootView: View {
    @Environment(Language.self) private var language
    @Environment(Agent.self) private var agent
    @Environment(\.horizontalSizeClass) private var width
    @State private var chatOpen = true
    @State private var showsSettings = false

    var body: some View {
        VStack(spacing: 0) {
            header
            GeometryReader { area in
                let panel = width == .regular ? min(440, area.size.width) : area.size.width
                // The page stays alive under the chat, so it keeps its state and can be checked while chatting.
                PageView()
                    .accessibilityHidden(chatOpen && width != .regular)
                    .padding(.trailing, chatOpen && width == .regular ? panel : 0)
                    .overlay(alignment: .trailing) {
                        ChatView(collapse: { setChat(false) }, openSettings: { showsSettings = true })
                            .frame(width: panel)
                            .overlay(alignment: .leading) { if width == .regular { Theme.line.frame(width: 1).ignoresSafeArea() } }
                            .offset(x: chatOpen ? 0 : panel + area.safeAreaInsets.trailing)
                            .opacity(chatOpen ? 1 : 0).allowsHitTesting(chatOpen).accessibilityHidden(!chatOpen)
                    }
                    .overlay(alignment: .topTrailing) { if !chatOpen { ChatLauncher(height: area.size.height) { setChat(true) } } }
            }
        }
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
        .sheet(isPresented: $showsSettings) { SettingsView() }
    }

    private var header: some View {
        HStack(spacing: 8) {
            (Text(verbatim: "Sapling").fontWeight(.semibold).foregroundStyle(Theme.strong) + Text(verbatim: "agent"))
                .font(.system(size: 20)).tracking(-0.8).accessibilityElement(children: .combine).accessibilityAddTraits(.isHeader)
            Spacer(minLength: 8)
            Menu {
                Picker("Language", selection: Bindable(language).code) { ForEach(Language.all, id: \.0) { Text(verbatim: $0.1).tag($0.0) } }
            } label: { SelectLabel(text: Language.all.first { $0.0 == language.code }?.1 ?? "", fill: .white).fixedSize(horizontal: true, vertical: false) }
                .accessibilityLabel(Text("Language"))
            Button { showsSettings = true } label: {
                Label("Settings", systemImage: "gearshape").font(.system(size: 14)).foregroundStyle(Theme.label)
                    .padding(.horizontal, 12).frame(height: 38).background(.white, in: .rect(cornerRadius: 10))
                    .overlay { RoundedRectangle(cornerRadius: 10).stroke(Theme.line) }
            }
        }
        .padding(.leading, 20).padding(.trailing, 12).frame(height: 56)
        .background { FloatingWindowSource(window: agent.toolbox.window).accessibilityHidden(true) }
    }

    private func setChat(_ open: Bool) {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        withAnimation(.snappy(duration: 0.25)) { chatOpen = open }
    }
}

/// The tab that reopens the chat. Drag it up or down when it covers something on the page.
private struct ChatLauncher: View {
    let height: CGFloat
    let open: () -> Void
    @AppStorage("launcherPosition") private var position = 0.45
    @State private var drag: CGFloat = 0
    private let size: CGFloat = 116

    private var top: CGFloat { min(max(0, height * position + drag), max(0, height - size)) }

    var body: some View {
        VStack(spacing: 8) {
            Image(systemName: "bubble.left").font(.system(size: 15))
            VerticalText(text: tr("AI chat"))
            Image(systemName: "chevron.left").font(.system(size: 11, weight: .semibold))
        }
        .foregroundStyle(Theme.label).frame(width: 42, height: size)
        .background(.white, in: .rect(topLeadingRadius: 12, bottomLeadingRadius: 12))
        .overlay { UnevenRoundedRectangle(topLeadingRadius: 12, bottomLeadingRadius: 12).stroke(Theme.line) }
        .shadow(color: Theme.strong.opacity(0.08), radius: 10, x: -3, y: 3)
        .contentShape(.rect)
        .onTapGesture(perform: open)
        .gesture(DragGesture(minimumDistance: 4).onChanged { drag = $0.translation.height }.onEnded { _ in
            position = height > 0 ? top / height : 0.45
            drag = 0
        })
        .offset(y: top)
        .accessibilityElement(children: .ignore).accessibilityLabel(Text("Open AI chat")).accessibilityAddTraits(.isButton)
        .accessibilityAction(.default, open)
    }
}

/// Top-to-bottom text: Latin runs are turned sideways, Chinese characters stay upright.
private struct VerticalText: View {
    let text: String

    private var runs: [String] {
        text.reduce(into: [String]()) { runs, character in
            if character.isASCII, let last = runs.last, last.allSatisfy(\.isASCII) { runs[runs.count - 1].append(character) } else { runs.append(String(character)) }
        }
        .map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    var body: some View {
        VStack(spacing: 1) {
            ForEach(Array(runs.enumerated()), id: \.offset) { _, run in
                if run.allSatisfy(\.isASCII) { QuarterTurn { Text(run).fixedSize().rotationEffect(.degrees(90)) } } else { Text(run) }
            }
        }
        .font(.system(size: 12, weight: .semibold))
    }

    private struct QuarterTurn: Layout {
        func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
            let size = subviews[0].sizeThatFits(.unspecified)
            return CGSize(width: size.height, height: size.width)
        }
        func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
            subviews[0].place(at: CGPoint(x: bounds.midX, y: bounds.midY), anchor: .center, proposal: .unspecified)
        }
    }
}

struct PageView: View {
    @Environment(PageController.self) private var page

    var body: some View {
        WebViewHost(page: page)
            .ignoresSafeArea(.container, edges: .bottom).background(Theme.background)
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

struct HistoryView: View {
    var close: () -> Void
    @Environment(PageController.self) private var page
    @Environment(Agent.self) private var agent
    @State private var versions: [ProjectFiles.Checkpoint] = []
    @State private var chosen: ProjectFiles.Checkpoint?
    @State private var problem: String?

    var body: some View {
        Group {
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
            .navigationTitle("Page history").navigationBarTitleDisplayMode(.inline)
            .confirmationDialog("Go back to this version?", isPresented: Binding(get: { chosen != nil }, set: { if !$0 { chosen = nil } }), titleVisibility: .visible, presenting: chosen) { version in
                Button("Restore") { restore(version) }
            } message: { _ in Text("The current page is saved first, so you can return to it. Data the page stored is not changed.") }
            .alert("Could not restore", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {} message: { Text(problem ?? "") }
        }
        .onAppear { versions = page.files.history() }
    }

    private func restore(_ version: ProjectFiles.Checkpoint) {
        do {
            try page.files.restore(version.id, note: tr("Restoring an earlier version"))
            page.reload()
            close()
        } catch { problem = error.localizedDescription }
    }
}
