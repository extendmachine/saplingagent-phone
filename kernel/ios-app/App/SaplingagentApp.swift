import SwiftUI

@main
struct SaplingagentApp: App {
    @State private var store: Store
    @State private var page: PageController
    @State private var agent: Agent

    init() {
        let files = ProjectFiles()
        do { try files.prepare() } catch { print("The starter page could not be copied: \(error)") }
        let store = Store()
        let page = PageController(files: files)
        _store = State(initialValue: store)
        _page = State(initialValue: page)
        _agent = State(initialValue: Agent(store: store, toolbox: Toolbox(files: files, page: page)))
    }

    var body: some Scene {
        WindowGroup {
            RootView().environment(store).environment(page).environment(agent)
        }
    }
}
