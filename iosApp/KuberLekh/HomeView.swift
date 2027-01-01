import SwiftUI
import KuberLekhCore

/// Month total, daily bars, cards that need you, top categories and recent entries.
struct HomeView: View {
    @EnvironmentObject private var model: AppModel
    @State private var showHelp = false
    @EnvironmentObject private var coach: CoachTargets
    @AppStorage("welcomeSeen") private var welcomeSeen = false
    @AppStorage("reminderOn") private var reminderOn = false
    @AppStorage("reminderSuggestDismissed") private var suggestDismissed = false
    @AppStorage("smsSetupCardDismissed") private var smsCardDismissed = false

    var body: some View {
        ScrollView {
            if let s = model.home {
                LazyVStack(alignment: .leading, spacing: 12) {
                    header(s)
                    DailyBars(bars: s.bars.map { $0.doubleValue }).coachTarget("home.bars", coach)
                    if welcomeSeen { TipCard(.home) }
                    if s.toReviewCount > 0 { reviewBanner(Int(s.toReviewCount)).coachTarget("home.review", coach) }
                    if !s.gaps.isEmpty { gaps(s) }
                    if !s.refunds.isEmpty { refunds(s) }
                    if let nudge = s.backupNudge {
                        Card {
                            CardTitle(text: "Back up your data")
                            Hint(text: nudge)
                            Button("Back up now in Settings") { model.showSettings = true }.font(.subheadline.weight(.semibold))
                        }
                    }
                    // No bank SMS automation yet: offer the 2-minute setup, and a daily reminder.
                    if model.smsReceived == 0 && !smsCardDismissed { smsSetupCard }
                    if !reminderOn && !suggestDismissed && model.smsReceived == 0 { reminderSuggestion }
                    if !s.topGroups.isEmpty {
                        Card {
                            CardTitle(text: "Top categories")
                            ForEach(s.topGroups, id: \.group) { g in
                                HStack(spacing: 10) {
                                    Dot(color: Theme.group(g.group))
                                    Text(g.name).font(.subheadline)
                                    Spacer()
                                    Text(g.total).font(.subheadline.weight(.semibold))
                                }
                            }
                        }
                    }
                    if s.isEmpty {
                        Card {
                            CardTitle(text: "No spends yet")
                            Hint(text: "Tap Me → Bank SMS to log bank and card spends automatically with Shortcuts, or tap + to add cash by keypad or dictation.")
                        }
                    } else {
                        Card {
                            CardTitle(text: "Recent")
                            ForEach(s.recent, id: \.id) { t in
                                NavigationLink(value: t.id) { TxnRow(row: t) }.buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding(16)
            }
        }
        .pageBackground()
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .navigationBar)
        .navigationDestination(for: String.self) { DetailView(id: $0) }
    }

    private func header(_ s: UiHome) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .top) {
                Button { model.tab = .insights } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.monthLabel).font(.subheadline).foregroundStyle(.secondary)
                        Text(s.total).font(.system(size: 36, weight: .heavy)).foregroundStyle(.primary)
                            .minimumScaleFactor(0.6).lineLimit(1)
                    }
                }
                .buttonStyle(.plain)
                .coachTarget("home.total", coach)
                Spacer()
                Button { showHelp = true } label: {
                    Text("?").font(.headline.weight(.bold))
                        .foregroundStyle(.primary)
                        .frame(width: 36, height: 36)
                        .overlay(Circle().stroke(Color.secondary.opacity(0.6), lineWidth: 1.5))
                }
                .accessibilityLabel("Quick help")
                .padding(.trailing, 4)
                .sheet(isPresented: $showHelp) {
                    NavigationStack {
                        QuickHelpView()
                            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showHelp = false } } }
                    }
                    .environmentObject(model)
                }
                Button { model.showSettings = true } label: {
                    Text("Me").font(.caption.weight(.semibold))
                        .foregroundStyle(Color(uiColor: .systemBackground))
                        .frame(width: 36, height: 36)
                        .background(Color.primary, in: Circle())
                }
                .accessibilityLabel("Open settings")
                .coachTarget("home.me", coach)
            }
            HStack(spacing: 8) {
                let chip = s.compareGood ? Theme.good : Theme.bad
                Text(s.compareText)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(chip)
                    .padding(.horizontal, 10).padding(.vertical, 3)
                    .background(chip.opacity(0.12), in: Capsule())
                Text(s.daysText).font(.caption).foregroundStyle(.secondary)
            }
        }
        .padding(.top, 8)
    }

    private var smsSetupCard: some View {
        Card {
            HStack(spacing: 8) {
                Image(systemName: "bolt.fill").foregroundStyle(Theme.saffron)
                CardTitle(text: "Log bank SMS automatically")
            }
            Hint(text: "A 2-minute Shortcuts setup, once. Then bank and card spends appear by themselves.")
            HStack(spacing: 16) {
                NavigationLink("Show me how") { SmsSetupView() }
                Button("Not now") { smsCardDismissed = true }
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(.borderless)
        }
    }

    private var reminderSuggestion: some View {
        Card {
            CardTitle(text: "Adding spends by hand?")
            Hint(text: "Turn on a daily reminder so nothing is missed.")
            HStack(spacing: 16) {
                Button("Set a reminder in Settings") { model.showSettings = true }
                Button("No thanks") { suggestDismissed = true }
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(.borderless)
        }
    }

    private func reviewBanner(_ count: Int) -> some View {
        Button { model.tab = .activity } label: {
            Card(fill: Theme.saffronSoft) {
                HStack {
                    Text("\(count) to review").font(.subheadline.weight(.bold)).foregroundStyle(Theme.onSaffronSoft)
                    Spacer()
                    Text("Review →").font(.subheadline.weight(.bold)).foregroundStyle(Theme.saffron)
                }
            }
        }
        .buttonStyle(.plain)
    }

    /// The balance in a bank SMS fell by more than the recorded spends: money left with no message.
    private func gaps(_ s: UiHome) -> some View {
        Card {
            CardTitle(text: s.gapsTitle)
            Hint(text: "Your bank's balance dropped by more than the spends recorded. Banks don't send SMS for every small payment.")
            ForEach(s.gaps, id: \.id) { g in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(g.account).font(.subheadline.weight(.semibold)).lineLimit(1)
                        Text(g.between).font(.caption2).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text(g.amount).font(.subheadline.weight(.semibold))
                }
                .padding(.top, 6)
                HStack(spacing: 16) {
                    Button("Add as spend") { model.perform { $0.addGap(id: g.id) } }
                    Button("Ignore") { model.perform { $0.ignoreGap(id: g.id) } }
                }
                .font(.subheadline.weight(.semibold))
                .buttonStyle(.borderless)
            }
        }
    }

    /// Shop said a refund is on its way; it counts only when the bank or card credit arrives.
    private func refunds(_ s: UiHome) -> some View {
        Card {
            CardTitle(text: s.refundsTitle)
            Hint(text: "Not counted yet. Each one reduces your spending when the money reaches your bank or card.")
            ForEach(s.refunds, id: \.id) { r in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(r.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                        Text(r.waiting).font(.caption2).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text(r.amount).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.good)
                }
                .padding(.top, 6)
                HStack(spacing: 16) {
                    if let txn = r.transactionId {
                        NavigationLink("Open order", value: txn)
                    }
                    Button("Not coming") { model.perform { $0.dismissRefund(id: r.id) } }
                }
                .font(.subheadline.weight(.semibold))
                .buttonStyle(.borderless)
            }
        }
    }
}

/// One bar per day this month; today is the solid one.
struct DailyBars: View {
    let bars: [Double]

    var body: some View {
        Card {
            HStack(alignment: .bottom, spacing: 3) {
                ForEach(Array(bars.enumerated()), id: \.offset) { i, f in
                    UnevenRoundedRectangle(topLeadingRadius: 3, topTrailingRadius: 3)
                        .fill(Theme.accent.opacity(i == bars.count - 1 ? 1 : 0.28))
                        .frame(maxWidth: .infinity)
                        .frame(height: max(3, 64 * f))
                }
            }
            .frame(height: 64, alignment: .bottom)
            .accessibilityElement()
            .accessibilityLabel("Daily spend this month, \(bars.count) days")
        }
    }
}
