import SwiftUI
import KuberLekhCore

/// A rounded card on the grouped page background.
struct Card<Content: View>: View {
    var fill: Color = Theme.card
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) { content }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(fill, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

struct CardTitle: View {
    let text: String
    var body: some View { Text(text).font(.subheadline.weight(.bold)) }
}

struct Hint: View {
    let text: String
    var color: Color = .secondary
    var body: some View { Text(text).font(.footnote).foregroundStyle(color).fixedSize(horizontal: false, vertical: true) }
}

/// Coloured square with the payee's first letter.
struct Avatar: View {
    let letter: String
    let group: String
    var size: CGFloat = 36
    /// The category's own colour ("#7A5AD8") or "" for the group's.
    var color: String = ""

    var body: some View {
        Text(letter)
            .font(.system(size: size * 0.42, weight: .bold))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(Theme.category(group: group, color: color), in: RoundedRectangle(cornerRadius: size * 0.28, style: .continuous))
            .accessibilityHidden(true)
    }
}

struct Dot: View {
    let color: Color
    var body: some View { Circle().fill(color).frame(width: 10, height: 10) }
}

/// One transaction: who, where from, amount (green "+" for money in, grey when not counted).
struct TxnRow: View {
    let row: UiTxn
    /// What goes under the name: source + time on Home, day + source in search.
    var subtitle: String? = nil

    var body: some View {
        HStack(spacing: 12) {
            Avatar(letter: row.letter, group: row.group, color: row.color)
            VStack(alignment: .leading, spacing: 2) {
                Text(row.title).font(.body.weight(.semibold)).lineLimit(1)
                Text(subtitle ?? "\(row.source) · \(row.time)")
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text(row.amount)
                    .font(.body.weight(row.tone == "muted" ? .regular : .semibold))
                    .foregroundStyle(Theme.tone(row.tone))
                if let tag = row.tag {
                    Text(tag).font(.caption2).foregroundStyle(Theme.tone(row.tone)).lineLimit(1)
                }
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// A selectable pill, like Android's filter chips.
struct Chip: View {
    let label: String
    var selected = false
    var dot: Color? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let dot { Dot(color: dot) }
                Text(label).font(.subheadline).lineLimit(1)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .foregroundStyle(selected ? Theme.accent : .primary)
            .background(selected ? Theme.accent.opacity(0.15) : Theme.field, in: Capsule())
            .overlay(Capsule().stroke(selected ? Theme.accent : .clear, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// A row of chips that scrolls sideways.
struct ChipRow<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) { content }.padding(.vertical, 1)
        }
    }
}

/// Lays children left to right and wraps to new lines (category pickers).
struct FlowLayout: Layout {
    var spacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? .infinity
        var x: CGFloat = 0, y: CGFloat = 0, line: CGFloat = 0, widest: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x > 0 && x + s.width > width { x = 0; y += line + spacing; line = 0 }
            x += s.width + spacing
            line = max(line, s.height)
            widest = max(widest, x - spacing)
        }
        return CGSize(width: proposal.width ?? widest, height: y + line)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, line: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x > bounds.minX && x + s.width > bounds.maxX { x = bounds.minX; y += line + spacing; line = 0 }
            v.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(s))
            x += s.width + spacing
            line = max(line, s.height)
        }
    }
}

/// The one-time tip at the top of each main screen (same words as Android).
enum Tip: String, CaseIterable {
    case home = "HOME", activity = "ACTIVITY", add = "ADD", insights = "INSIGHTS", detail = "DETAIL", split = "SPLIT"

    var title: String {
        switch self {
        case .home: return "Your month at a glance"
        case .activity: return "Review takes a minute"
        case .add: return "Cash and money in hand"
        case .insights: return "See where it went"
        case .detail: return "Fix anything here"
        case .split: return "Split in three steps"
        }
    }

    var text: String {
        switch self {
        case .home: return "Spent this month vs the same days last month. Cards appear only when something needs you: review, a refund on the way, or a backup nudge. Tap any entry for details."
        case .activity: return "The app asks only when it isn't sure. Pick a category or Keep / Delete once and it handles that payee by itself next time. Use search and filters to find anything."
        case .add: return "Choose − Spent or + Received and type the amount. Or type or dictate (the mic on the keyboard) \"120 chai\" or \"500 mila Papa se\" in the top box. Pick Yesterday or a date for older ones."
        case .insights: return "Move between months with ‹ ›. Tap a day, a donut slice, a category or a payee to see the entries behind it. Money received is shown but never lowers spending."
        case .detail: return "Rename the payee for all payments, change the category, add a note, mark it Not a spend, or delete it (Undo appears right after). The app learns from each change."
        case .split: return "1. Add the people you share costs with. 2. Open any spend → Split this spend (only your share counts). 3. When they pay back by UPI, tap their name on the question here. Friend has KuberLekh? Pair once and send updates by AirDrop, WhatsApp or Quick Share."
        }
    }
}

struct TipCard: View {
    let tip: Tip
    @State private var hidden = false

    init(_ tip: Tip) { self.tip = tip }

    var body: some View {
        if !hidden && !Prefs.tipSeen(tip) {
            Card(fill: Theme.saffron.opacity(0.12)) {
                Text("Tip · \(tip.title)").font(.subheadline.weight(.bold))
                Text(tip.text).font(.footnote).fixedSize(horizontal: false, vertical: true)
                HStack {
                    Spacer()
                    Button("Got it") { Prefs.setTipSeen(tip); withAnimation { hidden = true } }
                        .font(.subheadline.weight(.semibold))
                }
            }
        }
    }
}

extension View {
    /// The grouped page background used by the main screens.
    func pageBackground() -> some View { background(Theme.page.ignoresSafeArea()) }
}

// MARK: - Sharing files

struct ShareItem: Identifiable {
    let url: URL
    var id: String { url.path }
}

/// The system share sheet for a file (AirDrop, WhatsApp, Files…).
struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
