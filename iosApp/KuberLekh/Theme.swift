import SwiftUI
import UIKit

/// The KuberLekh palette (same as Android): cobalt accent, saffron for "you act" moments.
enum Theme {
    static let accent = dynamic(light: 0x2756E0, dark: 0x7598FF)
    static let saffron = dynamic(light: 0xD9831F, dark: 0xEFA650)
    static let saffronSoft = dynamic(light: 0xFBEEDC, dark: 0x3A2913)
    static let onSaffronSoft = dynamic(light: 0x7A4A10, dark: 0xFBE3C4)
    static let good = Color(hex: 0x17865A)
    static let bad = Color(hex: 0xC8423A)

    static let page = Color(uiColor: .systemGroupedBackground)
    static let card = Color(uiColor: .secondarySystemGroupedBackground)
    static let field = Color(uiColor: .tertiarySystemFill)

    /// One colour per category group, used for dots, avatars and bars.
    static func group(_ group: String) -> Color {
        switch group {
        case "food": return Color(hex: 0xD9831F)
        case "groceries": return Color(hex: 0x17865A)
        case "shopping": return Color(hex: 0x7A5AD8)
        case "transport": return Color(hex: 0x2A8BC9)
        case "bills": return Color(hex: 0xC8423A)
        case "entertainment": return Color(hex: 0xB0478F)
        case "health": return Color(hex: 0x0E9AA7)
        case "home": return Color(hex: 0x8A6A3B)
        case "personal": return Color(hex: 0xD8578A)
        case "gifts": return Color(hex: 0xB8860B)
        case "money": return Color(hex: 0x4A6FA5)
        case "education": return Color(hex: 0x6B8E23)
        case "travel": return Color(hex: 0x1E88A8)
        case "income": return Color(hex: 0x17865A) // money in: same green as "+"
        default: return Color(hex: 0x8891A5)
        }
    }

    /// A category's colour: the user's own colour ("#7A5AD8") when set, else its group's.
    static func category(group: String, color: String) -> Color {
        guard color.hasPrefix("#"), let v = UInt32(color.dropFirst(), radix: 16) else { return self.group(group) }
        return Color(hex: v)
    }

    /// Spends plain, money in green, not counted grey.
    static func tone(_ tone: String) -> Color {
        switch tone {
        case "in": return good
        case "muted": return .secondary
        default: return .primary
        }
    }

    private static func dynamic(light: UInt32, dark: UInt32) -> Color {
        Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(hex: dark) : UIColor(hex: light) })
    }
}

extension UIColor {
    convenience init(hex: UInt32) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                  blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
    }
}

extension Color {
    init(hex: UInt32) { self.init(uiColor: UIColor(hex: hex)) }
}
