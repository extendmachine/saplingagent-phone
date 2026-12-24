import XCTest

/// Carries out one phone action at a time with public XCUITest calls.
final class PhoneActions {
    struct Failure: Error { var message: String; init(_ message: String) { self.message = message } }

    /// Returns and clears the problems XCUITest reported since the last call.
    var failures: () -> [String] = { [] }

    private let ownApp: String
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private var lastOpened: String?
    /// Frames of the elements in the latest phone_screen answer.
    private var frames: [CGRect] = []

    init(app: String) {
        ownApp = app
        PrivateXCTest.skipIdleWaiting()
        PrivateXCTest.limitLaunch(seconds: 8)
    }

    func perform(_ action: String, _ input: [String: Any]) -> [String: Any] {
        _ = failures()
        do {
            let result = try run(action, input)
            if let problem = failures().first { throw Failure(problem) }
            // Let keyboards and transitions settle, so the next reading shows final positions.
            if !["status", "screen", "screenshot", "apps"].contains(action) { RunLoop.main.run(until: Date().addingTimeInterval(0.5)) }
            return result
        } catch {
            guard canOperate() else { return ActionServer.error("Phone control was stopped with the volume buttons.", code: "STOPPED") }
            return ActionServer.error((error as? Failure)?.message ?? error.localizedDescription)
        }
    }

    /// Holding both volume buttons ends the automation session, but this process keeps running without rights.
    private func canOperate() -> Bool {
        defer { _ = failures() }
        return (try? springboard.snapshot()) != nil || (try? springboard.snapshot()) != nil
    }

    /// The runner opens in front of the app when it starts.
    func showOwnApp() {
        XCUIApplication(bundleIdentifier: ownApp).activate()
        _ = failures()
    }

    private func run(_ action: String, _ input: [String: Any]) throws -> [String: Any] {
        func number(_ key: String) -> CGFloat? { (input[key] as? NSNumber).map { CGFloat($0.doubleValue) } }
        switch action {
        case "status":
            guard canOperate() else { throw Failure("Stopped.") }
            return ["ready": true, "app": foreground().id]
        case "screen": return try screen(image: input["image"] as? Bool ?? false)
        case "screenshot": return ["ok": true, "image": screenshot()]
        case "tap":
            let point: CGPoint
            if let node = input["node"] as? Int { point = try frame(node).center }
            else if let x = number("x"), let y = number("y") { point = CGPoint(x: x, y: y) }
            else { throw Failure("Give node, or x and y.") }
            uncover(point)
            if input["long"] as? Bool == true { coordinate(point).press(forDuration: 1.2) } else { coordinate(point).tap() }
            return ["ok": true]
        case "swipe":
            guard let x1 = number("x1"), let y1 = number("y1"), let x2 = number("x2"), let y2 = number("y2") else { throw Failure("Give x1, y1, x2 and y2.") }
            drag(CGPoint(x: x1, y: y1), CGPoint(x: x2, y: y2))
            return ["ok": true]
        case "scroll":
            let area = try (input["node"] as? Int).map { try frame($0) } ?? springboard.frame.insetBy(dx: 0, dy: springboard.frame.height * 0.15)
            let dx = area.width * 0.35, dy = area.height * 0.35, center = area.center
            let offset: CGVector
            switch input["direction"] as? String {
            case "up": offset = CGVector(dx: 0, dy: dy)
            case "left": offset = CGVector(dx: dx, dy: 0)
            case "right": offset = CGVector(dx: -dx, dy: 0)
            default: offset = CGVector(dx: 0, dy: -dy)
            }
            drag(CGPoint(x: center.x - offset.dx, y: center.y - offset.dy), CGPoint(x: center.x + offset.dx, y: center.y + offset.dy))
            return ["ok": true]
        case "type": return try type(input)
        case "key": return try key(input["key"] as? String ?? "")
        case "open": return try open(input)
        case "apps": return ["apps": KnownApps.all.map { ["name": $0.name, "app": $0.id] }]
        default: throw Failure("Unknown phone action: \(action).")
        }
    }

    // MARK: Reading

    /// The app in front. The public API can only be asked about apps by name.
    private func foreground() -> (app: XCUIApplication, id: String) {
        // While its floating window is open, this app counts as running in front of every other app,
        // so the others are asked first.
        let active = PrivateXCTest.activeBundleIDs()
        var candidates = (active + [lastOpened].compactMap { $0 }).filter { $0 != ownApp }
        if active.contains(ownApp) { candidates.append(ownApp) }
        candidates += KnownApps.all.map(\.id) + [ownApp]
        for id in candidates where !id.isEmpty && id != "com.apple.springboard" {
            let app = XCUIApplication(bundleIdentifier: id)
            if app.state == .runningForeground { return (app, id) }
        }
        return (springboard, "com.apple.springboard")
    }

    private func screen(image: Bool) throws -> [String: Any] {
        let front = foreground()
        let bounds = springboard.frame
        var lines: [String] = []
        frames = []
        // System alerts belong to the home screen process and cover the app in front.
        if front.id != "com.apple.springboard" {
            let alert = springboard.alerts.firstMatch
            if alert.exists, let snapshot = try? alert.snapshot() {
                lines.append("System alert:")
                collect(snapshot, bounds, &lines)
            }
        }
        collect(try front.app.snapshot(), bounds, &lines)
        let keyboard = front.app.keyboards.firstMatch.exists
        var text = "App: \(front.id)\nScreen: \(Int(bounds.width))x\(Int(bounds.height)) points\nKeyboard: \(keyboard ? "open" : "closed")\n"
        text += lines.isEmpty ? "No readable elements. Use phone_screenshot." : lines.joined(separator: "\n")
        var result: [String: Any] = ["text": text]
        if image { result["image"] = screenshot() }
        return result
    }

    private func collect(_ element: XCUIElementSnapshot, _ bounds: CGRect, _ lines: inout [String]) {
        // Single keys only add noise; phone_type enters text.
        if element.elementType == .keyboard || frames.count >= 400 { return }
        let visible = element.frame.intersection(bounds)
        if !visible.isNull, visible.width > 1, visible.height > 1 {
            let label = element.label.trimmingCharacters(in: .whitespacesAndNewlines)
            let value = (element.value as? String ?? (element.value as? NSNumber)?.stringValue ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let isControl = Self.controls[element.elementType] != nil
            let repeatsParent = element.elementType == .staticText && lines.last?.contains("\"\(label.prefix(300))\"") == true
            if isControl || (!repeatsParent && !(label.isEmpty && value.isEmpty) && element.elementType != .application && element.elementType != .window) {
                var line = "[\(frames.count)] \(Self.controls[element.elementType] ?? Self.texts[element.elementType] ?? "item")"
                if !label.isEmpty { line += " \"\(label.prefix(300))\"" }
                if !value.isEmpty, value != label { line += " value=\"\(value.prefix(300))\"" }
                if let hint = element.placeholderValue, !hint.isEmpty, hint != label, hint != value { line += " placeholder=\"\(hint.prefix(100))\"" }
                if !element.isEnabled { line += " disabled" }
                if element.isSelected { line += " selected" }
                line += " [\(Int(visible.minX)),\(Int(visible.minY)),\(Int(visible.width)),\(Int(visible.height))]"
                frames.append(visible)
                lines.append(line)
            }
        }
        for child in element.children { collect(child, bounds, &lines) }
    }

    private static let controls: [XCUIElement.ElementType: String] = [
        .button: "button", .textField: "text field", .secureTextField: "password field", .searchField: "search field", .textView: "text area",
        .switch: "switch", .toggle: "switch", .slider: "slider", .link: "link", .cell: "cell", .icon: "app icon", .tab: "tab",
        .segmentedControl: "segments", .picker: "picker", .pickerWheel: "picker wheel", .stepper: "stepper", .checkBox: "checkbox",
        .radioButton: "option", .menuItem: "menu item", .scrollView: "scroll area", .table: "list", .collectionView: "list", .webView: "web page",
    ]
    private static let texts: [XCUIElement.ElementType: String] = [.staticText: "text", .image: "image", .navigationBar: "title bar", .alert: "alert"]

    private func screenshot() -> String {
        // One pixel per point, so a position in the picture can be tapped as it is.
        let image = XCUIScreen.main.screenshot().image
        let size = springboard.frame.size
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.7) { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }.base64EncodedString()
    }

    // MARK: Acting

    private func frame(_ node: Int) throws -> CGRect {
        guard frames.indices.contains(node) else { throw Failure("There is no element \(node). Call phone_screen again.") }
        return frames[node]
    }

    private func coordinate(_ point: CGPoint) -> XCUICoordinate {
        springboard.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: point.x, dy: point.y))
    }

    /// Moves a Picture in Picture window, such as this app's progress window, to the other half of
    /// the screen when it lies over the point about to be touched.
    private func uncover(_ point: CGPoint) {
        let window = springboard.windows.matching(NSPredicate(format: "identifier BEGINSWITH 'PIP-'")).firstMatch
        guard window.exists else { return }
        let frame = window.frame, screen = springboard.frame
        guard frame.insetBy(dx: -6, dy: -6).contains(point) else { return }
        coordinate(frame.center).press(forDuration: 0.05, thenDragTo: coordinate(CGPoint(x: frame.midX, y: screen.height - frame.midY)), withVelocity: .default, thenHoldForDuration: 0.1)
        RunLoop.main.run(until: Date().addingTimeInterval(0.6))
    }

    private func drag(_ from: CGPoint, _ to: CGPoint) {
        uncover(from)
        coordinate(from).press(forDuration: 0.05, thenDragTo: coordinate(to), withVelocity: .default, thenHoldForDuration: 0.1)
    }

    private func type(_ input: [String: Any]) throws -> [String: Any] {
        guard let text = input["text"] as? String else { throw Failure("Give text.") }
        if let node = input["node"] as? Int { let point = try frame(node).center; uncover(point); coordinate(point).tap() }
        let app = foreground().app
        let focused = app.descendants(matching: .any).matching(NSPredicate(format: "hasKeyboardFocus == true")).firstMatch
        guard focused.waitForExistence(timeout: 3) else { throw Failure("No text field is focused. Give the index of a text field.") }
        if input["replace"] as? Bool == true, let old = focused.value as? String, !old.isEmpty, old != focused.placeholderValue {
            // Put the cursor at the end, then delete backwards.
            focused.coordinate(withNormalizedOffset: CGVector(dx: 0.97, dy: 0.9)).tap()
            focused.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: min(old.count, 2000)))
        }
        if !text.isEmpty { focused.typeText(text) }
        if input["enter"] as? Bool == true { focused.typeText("\n") }
        return ["ok": true]
    }

    private func key(_ key: String) throws -> [String: Any] {
        let size = springboard.frame.size
        switch key {
        case "home": XCUIDevice.shared.press(.home)
        case "back": drag(CGPoint(x: 1, y: size.height / 2), CGPoint(x: size.width * 0.8, y: size.height / 2))
        case "recents":
            coordinate(CGPoint(x: size.width / 2, y: size.height - 2)).press(forDuration: 0.05, thenDragTo: coordinate(CGPoint(x: size.width / 2, y: size.height * 0.5)), withVelocity: .slow, thenHoldForDuration: 1)
        case "notifications": drag(CGPoint(x: size.width * 0.3, y: 2), CGPoint(x: size.width * 0.3, y: size.height * 0.8))
        case "control_center": drag(CGPoint(x: size.width - 10, y: 2), CGPoint(x: size.width - 10, y: size.height * 0.6))
        #if !targetEnvironment(simulator)
        case "volume_up": XCUIDevice.shared.press(.volumeUp)
        case "volume_down": XCUIDevice.shared.press(.volumeDown)
        #endif
        default: throw Failure("This key is not available: \(key).")
        }
        return ["ok": true]
    }

    private func open(_ input: [String: Any]) throws -> [String: Any] {
        if let address = input["url"] as? String {
            guard let url = URL(string: address), url.scheme != nil else { throw Failure("The address is not valid.") }
            XCUIDevice.shared.system.open(url)
        } else if let id = input["app"] as? String, !id.isEmpty {
            let app = XCUIApplication(bundleIdentifier: id)
            app.activate()
            guard app.wait(for: .runningForeground, timeout: 3) else { throw Failure("\(id) did not open. It may not be installed.") }
            lastOpened = id
            return ["ok": true, "app": id]
        } else { throw Failure("Give app or url.") }
        RunLoop.main.run(until: Date().addingTimeInterval(1))
        return ["ok": true, "app": foreground().id]
    }
}

private extension CGRect {
    var center: CGPoint { CGPoint(x: midX, y: midY) }
}
