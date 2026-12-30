import SwiftUI

/// A short, illustrated walkthrough for the Shortcuts automations that hand each new bank SMS to
/// KuberLekh, with a live "Did it work?" check that turns green when the first message arrives.
/// Optional: the app works fully without it (add spends with +, import statements).
struct SmsSetupView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.scenePhase) private var scenePhase
    @State private var page = 0

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                intro
                CheckCard()
                steps
                Button {
                    if let url = URL(string: "shortcuts://") { UIApplication.shared.open(url) }
                } label: {
                    Label("Open Shortcuts", systemImage: "arrow.up.forward.app")
                        .font(.headline).frame(maxWidth: .infinity).frame(height: 34)
                }
                .buttonStyle(.borderedProminent)
                SmallHint(text: "Only new messages are captured, from the day you set this up. For older history, restore a backup from your Android phone or import a bank statement. Messages are read on this iPhone and never leave it; only amount, payee and date are saved.")
            }
            .padding(16)
        }
        .pageBackground()
        .navigationTitle("Bank SMS")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { model.refreshSmsLog() }
        .onChange(of: scenePhase) { _, p in if p == .active { model.refreshSmsLog() } }
    }

    private var intro: some View {
        Card {
            HStack(spacing: 8) {
                Image(systemName: "bolt.fill").foregroundStyle(Theme.saffron)
                Text("Log bank SMS automatically").font(.headline)
            }
            Text("iPhone apps can't read your messages. A Shortcuts automation can hand each new money message to KuberLekh in the background, without opening the app. KuberLekh keeps only bank and card alerts and drops OTPs, chats and offers.")
                .font(.footnote).foregroundStyle(.secondary)
            Text("Takes about 2 minutes, once.").font(.footnote.weight(.semibold))
        }
    }

    private var steps: some View {
        VStack(spacing: 8) {
            TabView(selection: $page) {
                ForEach(SetupStep.all) { s in
                    StepCard(step: s).tag(s.id).padding(.horizontal, 2)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 470)
            HStack {
                Button { withAnimation { page = max(0, page - 1) } } label: { Image(systemName: "chevron.left") }
                    .disabled(page == 0)
                    .accessibilityLabel("Previous step")
                Spacer()
                Text("Step \(page + 1) of \(SetupStep.all.count)").font(.footnote).foregroundStyle(.secondary)
                Spacer()
                Button { withAnimation { page = min(SetupStep.all.count - 1, page + 1) } } label: { Image(systemName: "chevron.right") }
                    .disabled(page == SetupStep.all.count - 1)
                    .accessibilityLabel("Next step")
            }
            .padding(.horizontal, 8)
        }
    }
}

// MARK: - "Did it work?"

/// Waiting (saffron) until the first bank SMS arrives through the automation, then green.
private struct CheckCard: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        let working = model.smsReceived > 0
        Card(fill: (working ? Theme.good : Theme.saffron).opacity(0.12)) {
            HStack(spacing: 10) {
                Image(systemName: working ? "checkmark.circle.fill" : "clock")
                    .font(.title2)
                    .foregroundStyle(working ? Theme.good : Theme.saffron)
                    .symbolEffect(.bounce, value: working)
                VStack(alignment: .leading, spacing: 2) {
                    Text(working ? "It works!" : "Did it work?").font(.headline)
                    Text(working ? detail : "Waiting for your next bank SMS. To check now, make a small UPI payment (₹1 to yourself or a friend), then come back here.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            if working && model.smsAdded == 0 {
                Text("Messages are arriving, but none were bank alerts yet (OTPs and chats are skipped). Wait for a payment alert.")
                    .font(.footnote)
            }
        }
        .animation(.easeInOut, value: working)
        .sensoryFeedback(.success, trigger: working)
        .accessibilityElement(children: .combine)
    }

    private var detail: String {
        let d = Date(timeIntervalSince1970: model.smsLastAt / 1000)
        let when = d.formatted(.dateTime.day().month(.abbreviated).hour().minute())
        return "Last message \(when) · \(model.smsReceived) handed over · \(model.smsAdded) added as entries."
    }
}

// MARK: - Steps with simple pictures of the Shortcuts screens

private struct SetupStep: Identifiable {
    let id: Int
    let title: String
    let text: String
    let picture: Picture

    enum Picture { case automationTab, pickMessage, trigger, addAction, fillIn, repeatThree }

    static let all: [SetupStep] = [
        SetupStep(id: 0, title: "Open Shortcuts → Automation",
                  text: "At the bottom, tap Automation, then tap + (or New Automation).", picture: .automationTab),
        SetupStep(id: 1, title: "Choose Message",
                  text: "Scroll the list and tap Message.", picture: .pickMessage),
        SetupStep(id: 2, title: "Message Contains: Rs",
                  text: "Leave Sender as Any. Type Rs in Message Contains. Choose Run Immediately and turn off Notify When Run. Tap Next.", picture: .trigger),
        SetupStep(id: 3, title: "Add “Log bank message”",
                  text: "Tap New Blank Automation, then Add Action. Search KuberLekh and tap Log bank message.", picture: .addAction),
        SetupStep(id: 4, title: "Fill in Message and Sender",
                  text: "Tap Message → Shortcut Input. Tap Sender → Shortcut Input, tap it again and pick Sender. Tap Done.", picture: .fillIn),
        SetupStep(id: 5, title: "Repeat for INR and ₹",
                  text: "Make two more automations the same way, with INR and ₹, so every bank's format is caught. A message caught twice is counted once.", picture: .repeatThree),
    ]
}

private struct StepCard: View {
    let step: SetupStep

    var body: some View {
        Card {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text("\(step.id + 1)")
                    .font(.subheadline.weight(.bold)).foregroundStyle(.white)
                    .frame(width: 24, height: 24)
                    .background(Theme.accent, in: Circle())
                Text(step.title).font(.headline)
            }
            Text(step.text).font(.subheadline).fixedSize(horizontal: false, vertical: true)
            MiniPhone { picture }
                .frame(maxWidth: .infinity)
                .accessibilityHidden(true)
            Spacer(minLength: 0)
        }
    }

    @ViewBuilder private var picture: some View {
        switch step.picture {
        case .automationTab: AutomationTabPicture()
        case .pickMessage: PickMessagePicture()
        case .trigger: TriggerPicture()
        case .addAction: AddActionPicture()
        case .fillIn: FillInPicture()
        case .repeatThree: RepeatPicture()
        }
    }
}

/// A small phone outline that holds a simplified drawing of one Shortcuts screen.
private struct MiniPhone<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(spacing: 0) { content }
            .frame(width: 220, height: 280, alignment: .top)
            .background(Color(uiColor: .systemBackground))
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Color.secondary.opacity(0.35), lineWidth: 2))
    }
}

/// The part to tap, outlined in saffron with a finger.
private struct Tap: ViewModifier {
    func body(content: Content) -> some View {
        content
            .padding(4)
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(Theme.saffron, lineWidth: 2.5))
            .overlay(alignment: .bottomTrailing) {
                Image(systemName: "hand.tap.fill").font(.title3).foregroundStyle(Theme.saffron).offset(x: 10, y: 14)
            }
    }
}

private extension View {
    func tapHere() -> some View { modifier(Tap()) }
}

private struct ScreenTitle: View {
    let text: String
    var body: some View {
        Text(text).font(.system(size: 17, weight: .bold))
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14).padding(.top, 18).padding(.bottom, 8)
    }
}

private struct Row: View {
    let text: String
    var trailing: String = ""
    var body: some View {
        HStack {
            Text(text).font(.system(size: 12))
            Spacer()
            Text(trailing).font(.system(size: 12)).foregroundStyle(.secondary)
        }
        .padding(.horizontal, 10).padding(.vertical, 7)
        .background(Theme.field, in: RoundedRectangle(cornerRadius: 6))
        .padding(.horizontal, 12)
    }
}

private struct AutomationTabPicture: View {
    var body: some View {
        VStack(spacing: 8) {
            HStack {
                ScreenTitle(text: "Automation")
                Image(systemName: "plus").font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.accent)
                    .tapHere().padding(.trailing, 16).padding(.top, 10)
            }
            Row(text: "No automations yet")
            Spacer()
            HStack {
                ForEach(["Shortcuts", "Automation", "Gallery"], id: \.self) { t in
                    Text(t).font(.system(size: 10, weight: t == "Automation" ? .bold : .regular))
                        .foregroundStyle(t == "Automation" ? Theme.accent : .secondary)
                        .frame(maxWidth: .infinity)
                }
            }
            .padding(.vertical, 10)
            .background(Theme.field)
        }
    }
}

private struct PickMessagePicture: View {
    var body: some View {
        VStack(spacing: 6) {
            ScreenTitle(text: "New Automation")
            Row(text: "Time of Day")
            Row(text: "Alarm")
            Row(text: "Email")
            Row(text: "Message").tapHere().padding(.horizontal, 4)
            Row(text: "App")
            Spacer()
        }
    }
}

private struct TriggerPicture: View {
    var body: some View {
        VStack(spacing: 6) {
            ScreenTitle(text: "When I get a message")
            Row(text: "Sender", trailing: "Any")
            Row(text: "Message Contains", trailing: "Rs").tapHere().padding(.horizontal, 4)
            Row(text: "Run Immediately", trailing: "✓")
            Row(text: "Notify When Run", trailing: "Off")
            Spacer()
            Text("Next").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.accent)
                .frame(maxWidth: .infinity, alignment: .trailing).padding(14)
        }
    }
}

private struct AddActionPicture: View {
    var body: some View {
        VStack(spacing: 8) {
            ScreenTitle(text: "Add Action")
            HStack(spacing: 6) {
                Image(systemName: "magnifyingglass").font(.system(size: 11))
                Text("KuberLekh").font(.system(size: 12))
                Spacer()
            }
            .padding(8).background(Theme.field, in: RoundedRectangle(cornerRadius: 8)).padding(.horizontal, 12)
            HStack(spacing: 8) {
                Image(systemName: "indianrupeesign.circle.fill").foregroundStyle(Theme.accent)
                Text("Log bank message").font(.system(size: 12, weight: .semibold))
                Spacer()
            }
            .padding(8).tapHere().padding(.horizontal, 12)
            Spacer()
        }
    }
}

private struct FillInPicture: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ScreenTitle(text: "Do")
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 4) {
                    Image(systemName: "indianrupeesign.circle.fill").foregroundStyle(Theme.accent)
                    Text("Log").font(.system(size: 12))
                    Pill(text: "Shortcut Input")
                }
                HStack(spacing: 4) {
                    Text("from").font(.system(size: 12))
                    Pill(text: "Sender")
                }
            }
            .padding(10)
            .background(Theme.field, in: RoundedRectangle(cornerRadius: 10))
            .tapHere()
            .padding(.horizontal, 12)
            Spacer()
            Text("Done").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.accent)
                .frame(maxWidth: .infinity, alignment: .trailing).padding(14)
        }
    }
}

private struct Pill: View {
    let text: String
    var body: some View {
        Text(text).font(.system(size: 11, weight: .semibold)).foregroundStyle(.white)
            .padding(.horizontal, 6).padding(.vertical, 3)
            .background(Theme.accent, in: RoundedRectangle(cornerRadius: 5))
    }
}

private struct RepeatPicture: View {
    var body: some View {
        VStack(spacing: 8) {
            ScreenTitle(text: "Automation")
            ForEach(["Rs", "INR", "₹"], id: \.self) { word in
                HStack {
                    Image(systemName: "message.fill").foregroundStyle(.green)
                    Text("When I get a message containing \(word)").font(.system(size: 11)).lineLimit(2)
                    Spacer()
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.good)
                }
                .padding(8).background(Theme.field, in: RoundedRectangle(cornerRadius: 8)).padding(.horizontal, 12)
            }
            Spacer()
        }
    }
}
