import Foundation
import Observation

/// The interface language chosen in the header. Views read it through the locale environment;
/// other code uses `tr`.
@MainActor @Observable
final class Language {
    static let all = [("en", "English"), ("zh-Hans", "中文")]
    nonisolated(unsafe) fileprivate static var bundle = Bundle.main

    var code: String { didSet { apply() } }

    init() {
        code = Bundle.main.preferredLocalizations.first?.hasPrefix("zh") == true ? "zh-Hans" : "en"
        Self.bundle = Self.bundle(for: code)
    }

    private func apply() {
        Self.bundle = Self.bundle(for: code)
        // System screens and the user's page follow after the next launch.
        UserDefaults.standard.set([code], forKey: "AppleLanguages")
    }

    private static func bundle(for code: String) -> Bundle {
        Bundle.main.path(forResource: code, ofType: "lproj").flatMap(Bundle.init(path:)) ?? .main
    }
}

func tr(_ key: String.LocalizationValue) -> String { String(localized: key, bundle: Language.bundle) }
