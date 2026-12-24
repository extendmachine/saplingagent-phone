import AVFoundation
import UIKit

/// Keeps the app running while the AI works in another app. iOS suspends a background app within
/// seconds unless it plays audio, so this plays silence that mixes with other sound.
final class BackgroundKeeper: @unchecked Sendable {
    /// Switching audio on can block, so it stays off the main thread. Only this queue uses `player`.
    private let queue = DispatchQueue(label: "saplingagent.background-keeper")
    private var player: AVAudioPlayer?

    @MainActor func start() {
        UIApplication.shared.isIdleTimerDisabled = true
        guard PhoneClient.isConfigured else { return }
        queue.async { [self] in
            guard player == nil else { return }
            do {
                try AVAudioSession.sharedInstance().setCategory(.playback, options: .mixWithOthers)
                try AVAudioSession.sharedInstance().setActive(true)
                let player = try AVAudioPlayer(data: Self.silence)
                player.numberOfLoops = -1
                player.play()
                self.player = player
            } catch { print("Background audio could not start: \(error)") }
        }
    }

    @MainActor func stop() {
        UIApplication.shared.isIdleTimerDisabled = false
        guard PhoneClient.isConfigured else { return }
        queue.async { [self] in
            player?.stop()
            player = nil
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }

    /// One second of silence as an 8 kHz mono WAV file.
    static let silence: Data = {
        let samples: UInt32 = 8000
        var data = Data()
        func add<T: FixedWidthInteger>(_ value: T) { withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) } }
        data.append(contentsOf: "RIFF".utf8); add(36 + samples * 2); data.append(contentsOf: "WAVEfmt ".utf8)
        add(UInt32(16)); add(UInt16(1)); add(UInt16(1)); add(samples); add(samples * 2); add(UInt16(2)); add(UInt16(16))
        data.append(contentsOf: "data".utf8); add(samples * 2)
        data.append(Data(count: Int(samples) * 2))
        return data
    }()
}
