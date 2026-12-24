import SwiftUI

/// The colours of the Android edition (front/chat/chat.css), which is light only.
enum Theme {
    static let background = Color(hex: 0xFAFBF8)
    static let field = Color(hex: 0xF7F9F4)
    static let bubble = Color(hex: 0xEDF0E8)
    static let line = Color(hex: 0xDFE5D9)
    static let text = Color(hex: 0x262A25)
    static let strong = Color(hex: 0x495C3B)
    static let label = Color(hex: 0x536748)
    static let muted = Color(hex: 0x6F7A69)
    static let faint = Color(hex: 0xE4E8DF)
    static let warning = Color(hex: 0x9B5D46)
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}

/// The rounded drop-down used for conversations, services and models.
struct SelectLabel: View {
    let text: String
    var fill = Theme.field

    var body: some View {
        HStack(spacing: 6) {
            Text(text).lineLimit(1).truncationMode(.tail)
            Spacer(minLength: 0)
            Image(systemName: "chevron.down").font(.system(size: 11, weight: .medium))
        }
        .font(.system(size: 14)).foregroundStyle(Theme.label)
        .padding(.horizontal, 12).frame(height: 38)
        .background(fill, in: .rect(cornerRadius: 10))
        .overlay { RoundedRectangle(cornerRadius: 10).stroke(Theme.line) }
        .contentShape(.rect)
    }
}

struct IconButton: View {
    let title: LocalizedStringKey
    let icon: String
    let action: () -> Void

    init(_ title: LocalizedStringKey, icon: String, action: @escaping () -> Void) {
        self.title = title
        self.icon = icon
        self.action = action
    }

    var body: some View {
        Button(action: action) { Image(systemName: icon).font(.system(size: 15)).frame(width: 38, height: 38).contentShape(.rect) }
            .foregroundStyle(Theme.muted).accessibilityLabel(Text(title))
    }
}
