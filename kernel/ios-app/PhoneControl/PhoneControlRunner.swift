import XCTest

/// A UI test that never finishes: it serves phone actions to the Saplingagent app on this phone.
/// UI tests are the one way iOS lets a developer-signed program read and operate other apps.
final class PhoneControlRunner: XCTestCase {
    func testServe() throws {
        continueAfterFailure = true
        let info = Bundle(for: Self.self).infoDictionary ?? [:]
        let token = info["SaplingBridgeToken"] as? String ?? ""
        try XCTSkipIf(token.count < 32, "Start phone control with kernel/ios-app/run.sh, which creates the access token.")
        let server = try ActionServer(token: token)
        let phone = PhoneActions(app: info["SaplingAppBundleID"] as? String ?? "")
        phone.failures = { [weak self] in self?.takeFailures() ?? [] }
        print("SAPLING_PHONE_CONTROL_READY")
        phone.showOwnApp()
        // XCUITest must be called on the main thread, so requests wait in a queue for this loop.
        while true {
            RunLoop.main.run(until: Date().addingTimeInterval(0.03))
            guard let job = server.next() else { continue }
            if job.action == "restart" {
                // iOS never gives a stopped session its rights back. run.sh starts a new one when it sees this line.
                job.finish(["ok": true])
                RunLoop.main.run(until: Date().addingTimeInterval(0.5))
                server.stop()
                print("SAPLING_PHONE_CONTROL_RESTART")
                return
            }
            autoreleasepool { job.finish(phone.perform(job.action, job.input)) }
        }
    }

    private var messages: [String] = []

    /// XCUITest reports problems as test failures. Pass them to the caller and keep serving.
    /// Warnings from inside the operated app also arrive here; they do not mean an action failed.
    override func record(_ issue: XCTIssue) {
        if let file = issue.sourceCodeContext.location?.fileURL.lastPathComponent, !file.hasPrefix("Phone") { return }
        messages.append(issue.compactDescription)
    }

    private func takeFailures() -> [String] {
        defer { messages = [] }
        return messages
    }
}
