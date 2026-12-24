import AVKit
import SwiftUI

/// Shows what the AI is doing in a small window over other apps. iOS allows this only as
/// Picture in Picture; the video-call variant accepts ordinary views instead of a video.
@MainActor
final class FloatingWindow: NSObject, AVPictureInPictureControllerDelegate {
    static let preference = "floatingWindow"

    static var isSupported: Bool { PhoneClient.isConfigured && AVPictureInPictureController.isPictureInPictureSupported() }
    private(set) var isShown = false
    /// iOS animates the window out of this view, which has to be on screen.
    let source = UIView()
    private var controller: AVPictureInPictureController?
    private var closedByUser = false

    /// Prepares the window for one run. It then also opens when the user leaves the app.
    func begin(_ content: some View) {
        closedByUser = false
        guard Self.isSupported, UserDefaults.standard.object(forKey: Self.preference) as? Bool ?? true else { return }
        let host = UIHostingController(rootView: content)
        host.view.backgroundColor = .clear
        let window = AVPictureInPictureVideoCallViewController()
        window.preferredContentSize = CGSize(width: 340, height: 150)
        window.view.backgroundColor = .clear
        window.addChild(host)
        host.view.frame = window.view.bounds
        host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        window.view.addSubview(host.view)
        host.didMove(toParent: window)
        let controller = AVPictureInPictureController(contentSource: .init(activeVideoCallSourceView: source, contentViewController: window))
        controller.canStartPictureInPictureAutomaticallyFromInline = true
        controller.delegate = self
        self.controller = controller
    }

    /// Opens the window before the AI moves to another app. iOS allows that only from the foreground.
    func show() async {
        guard let controller, !isShown, !closedByUser, UIApplication.shared.applicationState == .active else { return }
        for _ in 0..<10 where !controller.isPictureInPicturePossible { try? await Task.sleep(for: .milliseconds(100)) }
        controller.startPictureInPicture()
        for _ in 0..<15 where !isShown { try? await Task.sleep(for: .milliseconds(100)) }
    }

    func end() {
        guard let controller else { return }
        controller.canStartPictureInPictureAutomaticallyFromInline = false
        self.controller = nil
        guard isShown else { return }
        // iOS ignores the request while the app is still on its way back to the front.
        Task {
            for _ in 0..<20 where controller.isPictureInPictureActive {
                if UIApplication.shared.applicationState == .active { controller.stopPictureInPicture() }
                try? await Task.sleep(for: .milliseconds(300))
            }
            if controller.isPictureInPictureActive { controller.stopPictureInPicture() }
        }
    }

    nonisolated func pictureInPictureControllerDidStartPictureInPicture(_ controller: AVPictureInPictureController) {
        MainActor.assumeIsolated { isShown = true }
    }

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ controller: AVPictureInPictureController) {
        MainActor.assumeIsolated {
            isShown = false
            if self.controller != nil, UIApplication.shared.applicationState != .active { closedByUser = true }
        }
    }

    nonisolated func pictureInPictureController(_ controller: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) {
        print("The floating window could not open: \(error)")
    }

    nonisolated func pictureInPictureController(_ controller: AVPictureInPictureController, restoreUserInterfaceForPictureInPictureStopWithCompletionHandler done: @escaping (Bool) -> Void) { done(true) }
}

struct FloatingWindowSource: UIViewRepresentable {
    let window: FloatingWindow
    func makeUIView(context: Context) -> UIView { window.source }
    func updateUIView(_ view: UIView, context: Context) {}
}

/// The window's content: the current step, and the end of the conversation above it.
struct FloatingWindowView: View {
    let agent: Agent

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            // An overlay, so long text is cut at the top instead of pushing the current step out.
            Color.clear.overlay(alignment: .bottomLeading) {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                        Text(MarkdownText.styled(line.text)).font(.system(size: 13, weight: line.isStep ? .regular : .medium)).opacity(line.isStep ? 0.65 : 1)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
            .clipped()
            HStack(spacing: 6) {
                if agent.isRunning { ProgressView().controlSize(.mini).tint(.white) } else { Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)) }
                Text(agent.isRunning ? agent.activity : tr("Finished")).font(.system(size: 13, weight: .semibold)).lineLimit(1)
            }
        }
        .foregroundStyle(.white).padding(12)
        .background(Color(hex: 0x1B1F19)) // PhoneCore/actions/window.go finds the window by this colour.
    }

    private var lines: [(text: String, isStep: Bool)] {
        let id = agent.runningID ?? agent.store.currentID
        var lines: [(text: String, isStep: Bool)] = TranscriptItem.make(agent.store.conversation(id).messages).suffix(5).map { item in
            switch item.content {
            case .prompt(let message): return ("“" + message.text + "”", true)
            case .text(let text): return (text, false)
            case .steps(let label, let results): return ("✓ " + label + (results.count > 1 ? " ×\(results.count)" : ""), true)
            }
        }
        if !agent.liveText.isEmpty { lines.append((agent.liveText, false)) }
        return lines
    }
}
