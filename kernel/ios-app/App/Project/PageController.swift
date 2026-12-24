import Observation
import UIKit
import UniformTypeIdentifiers
import WebKit

/// Owns the web view that shows the user's page, serves its files and records its errors.
@MainActor @Observable
final class PageController: NSObject {
    static let origin = "sapling://app"

    private(set) var errorCount = 0
    @ObservationIgnored private(set) var logs: [String] = []
    @ObservationIgnored let files: ProjectFiles
    /// Answers `sapling.ai()` calls from the page: prompt and optional JPEG in, text out.
    @ObservationIgnored var askModel: ((String, Data?) async throws -> String)?
    @ObservationIgnored private var loading: CheckedContinuation<Void, Never>?

    @ObservationIgnored private(set) lazy var webView: WKWebView = {
        let configuration = WKWebViewConfiguration()
        configuration.setURLSchemeHandler(PageFileHandler(files: files), forURLScheme: "sapling")
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []
        let content = configuration.userContentController
        content.addUserScript(WKUserScript(source: Self.bridge, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        content.addScriptMessageHandler(WeakReplyHandler(self), contentWorld: .page, name: "sapling")
        let view = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 700), configuration: configuration)
        view.navigationDelegate = self
        view.uiDelegate = self
        view.isInspectable = true
        view.isOpaque = false
        view.backgroundColor = .systemBackground
        view.accessibilityIdentifier = "page"
        return view
    }()

    init(files: ProjectFiles) {
        self.files = files
        super.init()
    }

    func reload() {
        logs = []
        errorCount = 0
        webView.load(URLRequest(url: URL(string: Self.origin + "/index.html")!, cachePolicy: .reloadIgnoringLocalCacheData))
    }

    /// Reloads the page and reports what happened, with a picture when the page is on screen.
    func check() async -> (text: String, image: UIImage?) {
        finishLoading()
        await withCheckedContinuation { continuation in
            loading = continuation
            reload()
            Task { try? await Task.sleep(for: .seconds(10)); self.finishLoading() }
        }
        try? await Task.sleep(for: .milliseconds(900))
        let title = (try? await webView.evaluateJavaScript("document.title")) as? String ?? ""
        let body = (try? await webView.evaluateJavaScript("(document.body?.innerText || '').slice(0, 3000)")) as? String ?? ""
        let image = webView.window == nil || UIApplication.shared.applicationState == .background ? nil : try? await webView.takeSnapshot(configuration: nil)
        let console = logs.isEmpty ? "No errors or console messages." : logs.joined(separator: "\n")
        return ("Title: \(title)\n\nConsole:\n\(console)\n\nVisible text:\n\(body)", image)
    }

    private func finishLoading() {
        loading?.resume()
        loading = nil
    }

    fileprivate func record(_ level: String, _ text: String) {
        if level == "error" { errorCount += 1 }
        if logs.count < 60 { logs.append("[\(level)] \(text.prefix(800))") }
    }

    fileprivate func handle(_ body: [String: Any]) async throws -> Any? {
        switch body["action"] as? String {
        case "log":
            record(body["level"] as? String ?? "log", body["text"] as? String ?? "")
            return nil
        case "ai":
            guard let prompt = body["prompt"] as? String, !prompt.isEmpty else { throw AppError("sapling.ai needs a prompt.") }
            guard let askModel else { throw AppError("No model is connected.") }
            var picture: Data?
            if let source = body["image"] as? String {
                guard let image = Self.decode(source).flatMap(UIImage.init(data:)) else { throw AppError("sapling.ai: image must be a data URL.") }
                picture = image.preparingThumbnail(of: Self.fit(image.size))?.jpegData(compressionQuality: 0.8)
            }
            return try await askModel(prompt, picture)
        case "share":
            var items: [Any] = []
            if let text = body["text"] as? String, !text.isEmpty { items.append(text) }
            if let source = body["image"] as? String, let image = Self.decode(source).flatMap(UIImage.init(data:)) { items.append(image) }
            guard !items.isEmpty else { throw AppError("sapling.share needs text or an image data URL.") }
            present(UIActivityViewController(activityItems: items, applicationActivities: nil))
            return nil
        default: throw AppError("Unknown request.")
        }
    }

    private static func decode(_ dataURL: String) -> Data? {
        guard dataURL.hasPrefix("data:"), let comma = dataURL.firstIndex(of: ",") else { return nil }
        return Data(base64Encoded: String(dataURL[dataURL.index(after: comma)...]))
    }

    private static func fit(_ size: CGSize) -> CGSize {
        let scale = min(1, 1568 / max(size.width, size.height, 1))
        return CGSize(width: max(1, size.width * scale), height: max(1, size.height * scale))
    }

    fileprivate func present(_ controller: UIViewController) {
        guard var top = webView.window?.rootViewController else { return }
        while let next = top.presentedViewController { top = next }
        controller.popoverPresentationController?.sourceView = webView
        controller.popoverPresentationController?.sourceRect = CGRect(x: webView.bounds.midX, y: webView.bounds.midY, width: 1, height: 1)
        top.present(controller, animated: true)
    }

    private static let bridge = """
    (() => {
      const post = message => window.webkit.messageHandlers.sapling.postMessage(message);
      const show = value => { if (value instanceof Error) return value.stack || String(value); if (typeof value === 'object') { try { return JSON.stringify(value) } catch {} } return String(value) };
      const log = (level, text) => post({ action: 'log', level, text }).catch(() => {});
      for (const level of ['error', 'warn', 'log']) {
        const original = console[level].bind(console);
        console[level] = (...values) => { original(...values); log(level, values.map(show).join(' ')); };
      }
      addEventListener('error', event => {
        if (event.target && event.target !== window) log('error', 'Could not load ' + (event.target.src || event.target.href || event.target.tagName));
        else log('error', event.message + ' (' + (event.filename || '').replace('sapling://app/', '') + ':' + event.lineno + ')');
      }, true);
      addEventListener('unhandledrejection', event => log('error', 'Unhandled rejection: ' + show(event.reason)));
      window.sapling = Object.freeze({
        ai: options => post({ action: 'ai', ...(typeof options === 'string' ? { prompt: options } : { prompt: options.prompt, image: options.image }) }),
        share: options => post({ action: 'share', text: options.text, image: options.image }),
      });
    })();
    """
}

extension PageController: WKNavigationDelegate, WKUIDelegate {
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { finishLoading() }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { finishLoading() }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        record("error", "The page could not be opened: \(error.localizedDescription)")
        finishLoading()
    }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { reload() }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction) async -> WKNavigationActionPolicy {
        guard let url = action.request.url else { return .cancel }
        // Only the project itself opens here. Links to other sites open in the browser.
        if url.scheme == "sapling" || action.targetFrame?.isMainFrame == false { return .allow }
        if ["http", "https", "mailto", "tel"].contains(url.scheme ?? ""), action.navigationType == .linkActivated || action.targetFrame == nil { await UIApplication.shared.open(url) }
        return .cancel
    }

    func webView(_ webView: WKWebView, decideMediaCapturePermissionsFor origin: WKSecurityOrigin, initiatedBy frame: WKFrameInfo, type: WKMediaCaptureType) async -> WKPermissionDecision {
        origin.protocol == "sapling" && frame.isMainFrame ? .grant : .deny
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo) async {
        _ = await ask(message, cancel: false)
    }
    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo) async -> Bool {
        await ask(message, cancel: true) != nil
    }
    func webView(_ webView: WKWebView, runJavaScriptTextInputPanelWithPrompt prompt: String, defaultText: String?, initiatedByFrame frame: WKFrameInfo) async -> String? {
        await ask(prompt, cancel: true, field: defaultText ?? "")
    }

    private func ask(_ message: String, cancel: Bool, field: String? = nil) async -> String? {
        guard webView.window != nil, UIApplication.shared.applicationState != .background else { return nil }
        return await withCheckedContinuation { continuation in
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            if let field { alert.addTextField { $0.text = field } }
            if cancel { alert.addAction(UIAlertAction(title: String(localized: "Cancel"), style: .cancel) { _ in continuation.resume(returning: nil) }) }
            alert.addAction(UIAlertAction(title: String(localized: "OK"), style: .default) { [weak alert] _ in continuation.resume(returning: alert?.textFields?.first?.text ?? "") })
            present(alert)
        }
    }
}

private final class WeakReplyHandler: NSObject, WKScriptMessageHandlerWithReply {
    weak var page: PageController?
    init(_ page: PageController) { self.page = page }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) async -> (Any?, String?) {
        // Embedded sites must not reach the model connection.
        guard let page, message.frameInfo.isMainFrame, message.frameInfo.securityOrigin.protocol == "sapling",
              let body = message.body as? [String: Any] else { return (nil, "Not allowed.") }
        do { return (try await page.handle(body) ?? NSNull(), nil) } catch { return (nil, error.localizedDescription) }
    }
}

/// Serves project files as sapling://app/<path>.
private final class PageFileHandler: NSObject, WKURLSchemeHandler {
    let files: ProjectFiles
    init(files: ProjectFiles) { self.files = files }

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url else { return }
        var path = String(url.path(percentEncoded: false).drop { $0 == "/" })
        if path.isEmpty || path.hasSuffix("/") { path += "index.html" }
        let data = (try? files.url(path)).flatMap { try? Data(contentsOf: $0) }
        let type = UTType(filenameExtension: (path as NSString).pathExtension)?.preferredMIMEType ?? "application/octet-stream"
        let headers = ["Content-Type": data == nil || type.hasPrefix("text/") ? "\(data == nil ? "text/plain" : type); charset=utf-8" : type,
                       "Cache-Control": "no-store"]
        task.didReceive(HTTPURLResponse(url: url, statusCode: data == nil ? 404 : 200, httpVersion: "HTTP/1.1", headerFields: headers)!)
        task.didReceive(data ?? Data("Not found: \(path)".utf8))
        task.didFinish()
    }

    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {}
}
