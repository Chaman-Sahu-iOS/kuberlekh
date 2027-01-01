import SwiftUI
import UIKit

/// The app tour: when you first reach Home, the screen dims and a bubble points at each part in turn
/// (your month, the tabs, "Me"…). Next / Skip, or tap anywhere for the next one. Same steps and
/// words as Android. Replayed from Settings → "Show the app tour again". Only a "seen" flag is stored.
final class CoachTargets: ObservableObject {
    /// Where each part is on screen (global coordinates), filled by `.coachTarget`.
    @Published var rects: [String: CGRect] = [:]
}

extension View {
    /// Marks a part of the screen the tour can point at.
    func coachTarget(_ id: String, _ targets: CoachTargets) -> some View {
        background(GeometryReader { g in
            Color.clear
                .onAppear { targets.rects[id] = g.frame(in: .global) }
                .onChange(of: g.frame(in: .global)) { _, f in targets.rects[id] = f }
        })
    }
}

struct CoachStep {
    let target: String
    let title: String
    let text: String

    static let home: [CoachStep] = [
        CoachStep(target: "home.total", title: "Your month so far",
                  text: "What you've spent this month, against the same days last month. Tap it to open Insights."),
        CoachStep(target: "home.bars", title: "Day by day", text: "One bar per day of the month; today is the dark one."),
        CoachStep(target: "home.review", title: "To review",
                  text: "The app asks only when it isn't sure: a new payee, no name in the SMS, money from someone. Answer once and it remembers."),
        CoachStep(target: "tab.activity", title: "Activity",
                  text: "Every entry by day, with search and filters. Review cards sit on top. Tap any entry to fix it."),
        CoachStep(target: "tab.add", title: "Add",
                  text: "Cash or money received: type the amount, or type or dictate “120 chai”. Pick Yesterday for older ones."),
        CoachStep(target: "tab.split", title: "Split",
                  text: "Split a bill with friends: tap \"Split this spend\" on any spend, only your share counts. Settle up, send a summary, or sync with their KuberLekh, no internet needed."),
        CoachStep(target: "tab.insights", title: "Insights", text: "Where your money went: categories, payees, how you paid, month by month."),
        CoachStep(target: "home.me", title: "Me", text: "Settings: bank SMS, backups, app lock, daily reminder, your categories and analytics."),
    ]
}

/// The dimmed screen with a cut-out around the current part and a bubble next to it.
struct CoachOverlay: View {
    @ObservedObject var targets: CoachTargets
    let done: () -> Void
    @State private var index = 0

    var body: some View {
        GeometryReader { geo in
            let rects = allRects(size: geo.size)
            let steps = CoachStep.home.filter { s in rects[s.target].map { $0.width > 0 && $0.height > 0 } ?? false }
            if !steps.isEmpty {
                let i = min(index, steps.count - 1)
                let step = steps[i]
                let r = rects[step.target]!.insetBy(dx: -8, dy: -8)
                let last = i == steps.count - 1
                ZStack(alignment: .topLeading) {
                    dim(r)
                    RoundedRectangle(cornerRadius: 16)
                        .stroke(Theme.saffron, lineWidth: 2.5)
                        .frame(width: r.width, height: r.height)
                        .position(x: r.midX, y: r.midY)
                    bubble(step, index: i, count: steps.count, last: last)
                        .frame(maxWidth: 420)
                        .padding(.horizontal, 16)
                        .frame(width: geo.size.width)
                        .position(x: geo.size.width / 2, y: bubbleY(r: r, height: geo.size.height))
                }
                .contentShape(Rectangle())
                .onTapGesture { next(last) }
            }
        }
        .ignoresSafeArea()
        .transition(.opacity)
    }

    private func dim(_ r: CGRect) -> some View {
        ZStack {
            Color.black.opacity(0.62)
            RoundedRectangle(cornerRadius: 16)
                .frame(width: r.width, height: r.height)
                .position(x: r.midX, y: r.midY)
                .blendMode(.destinationOut)
        }
        .compositingGroup()
    }

    /// Below the part when it's in the top half of the screen, above it otherwise (about 170 pt tall).
    private func bubbleY(r: CGRect, height: CGFloat) -> CGFloat {
        let half: CGFloat = 85
        return r.midY < height / 2 ? r.maxY + 14 + half : r.minY - 14 - half
    }

    private func bubble(_ step: CoachStep, index: Int, count: Int, last: Bool) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(step.title).font(.headline).foregroundStyle(Theme.saffron)
            Text(step.text).font(.subheadline).fixedSize(horizontal: false, vertical: true)
            HStack {
                Text("\(index + 1) of \(count)").font(.caption).foregroundStyle(.secondary)
                Spacer()
                if !last { Button("Skip", action: done) }
                Button(last ? "Got it" : "Next") { next(last) }.buttonStyle(.borderedProminent)
            }
        }
        .padding(16)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .shadow(radius: 8)
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
    }

    private func next(_ last: Bool) {
        if last { done() } else { withAnimation(.easeInOut(duration: 0.2)) { index += 1 } }
    }

    /// The marked parts, plus the tab bar items (the tab bar can't be marked from SwiftUI, so its five
    /// equal items are worked out from the screen size).
    private func allRects(size: CGSize) -> [String: CGRect] {
        var r = targets.rects
        let bottom = UIApplication.shared.connectedScenes
            .compactMap { ($0 as? UIWindowScene)?.keyWindow?.safeAreaInsets.bottom }.first ?? 0
        let w = size.width / 5
        let y = size.height - bottom - 49
        for (i, id) in [(1, "tab.activity"), (2, "tab.add"), (3, "tab.split"), (4, "tab.insights")] {
            r[id] = CGRect(x: w * CGFloat(i) + 6, y: y + 2, width: w - 12, height: 45)
        }
        return r
    }
}
