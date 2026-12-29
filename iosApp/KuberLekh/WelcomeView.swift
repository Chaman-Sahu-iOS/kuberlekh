import SwiftUI

/// A few welcome pages the first time the app opens (or when replayed from Settings). Same words as
/// Android, adjusted where iPhone works differently (no automatic SMS reading).
struct WelcomeView: View {
    let done: () -> Void
    @State private var page = 0

    private struct Page { let symbol: String; let title: String; let text: String }

    private let pages = [
        Page(symbol: "₹", title: "Welcome to KuberLekh",
             text: "Apna hisaab, apne paas. Your spending in one place: cash, UPI and cards, on this iPhone only."),
        Page(symbol: "✓", title: "Quick to record",
             text: "Tap + to add a spend or money received with the keypad, or type or dictate \"120 chai\". Bank SMS can be logged through a Shortcuts automation (set up in Settings)."),
        Page(symbol: "?", title: "It asks only when unsure",
             text: "New payee? No name in the SMS? Money from someone? It asks once in Review and remembers your answer."),
        Page(symbol: "=", title: "Honest totals",
             text: "Only spends count, and only shop refunds reduce them. Money from friends, salary, your own transfers and card bills never change \"spent\"."),
        Page(symbol: "🔒", title: "Private by design",
             text: "Everything stays on this iPhone, encrypted. No internet use, no full SMS stored, no amounts in notifications."),
    ]

    var body: some View {
        let p = pages[page]
        let last = page == pages.count - 1
        VStack(spacing: 0) {
            HStack {
                Spacer()
                if !last { Button("Skip", action: done) }
            }
            .frame(height: 44)
            Spacer()
            VStack(spacing: 16) {
                Text(p.symbol)
                    .font(.system(size: 40, weight: .bold))
                    .foregroundStyle(Theme.saffron)
                    .frame(width: 96, height: 96)
                    .background(Theme.saffron.opacity(0.15), in: Circle())
                Text(p.title).font(.title2.weight(.heavy)).multilineTextAlignment(.center)
                Text(p.text).font(.body).foregroundStyle(.secondary).multilineTextAlignment(.center)
            }
            .id(page)
            .transition(.opacity)
            Spacer()
            HStack(spacing: 8) {
                ForEach(pages.indices, id: \.self) { k in
                    Capsule().fill(k == page ? Theme.saffron : Color.secondary.opacity(0.3))
                        .frame(width: k == page ? 20 : 8, height: 8)
                }
            }
            .accessibilityElement()
            .accessibilityLabel("Page \(page + 1) of \(pages.count)")
            .padding(.bottom, 20)
            HStack {
                if page > 0 { Button("Back") { withAnimation { page -= 1 } } }
                Spacer()
                Button(last ? "Start" : "Next") {
                    if last { done() } else { withAnimation { page += 1 } }
                }
                .buttonStyle(.borderedProminent)
            }
        }
        .padding(24)
        .background(Theme.page.ignoresSafeArea())
    }
}
