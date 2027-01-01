import SwiftUI
import KuberLekhCore

/// Tab bar like Android: Home · Activity · + · Split · Insights. Settings opens from "Me" on Home.
struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var lock: AppLock
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("welcomeSeen") private var welcomeSeen = false
    @StateObject private var coach = CoachTargets()
    @State private var shareUpdate: ShareItem?
    /// A split update opened from WhatsApp / Files / AirDrop; imported once the app is open and unlocked.
    @State private var openedFile: URL?

    var body: some View {
        Group {
            if lock.locked {
                LockView()
            } else if let failure = model.failure {
                ContentUnavailableView("Couldn't open your data", systemImage: "lock.trianglebadge.exclamationmark",
                                       description: Text(failure))
            } else if !model.ready {
                ProgressView("Opening…")
            } else {
                tabs
            }
        }
        .tint(Theme.accent)
        // SECURITY: hide amounts in the app switcher snapshot.
        .blur(radius: scenePhase == .active ? 0 : 24)
        .onChange(of: scenePhase) { _, phase in
            lock.scene(phase)
            if phase == .active { model.retryOpenIfNeeded(); model.autoBackupIfDue() }
        }
        // "Open in KuberLekh" for a .klsplit file (WhatsApp, Files, AirDrop).
        .onOpenURL { url in
            guard url.pathExtension.lowercased() == "klsplit" else { return }
            openedFile = url
            importOpenedFile()
        }
        .onChange(of: model.ready) { _, _ in importOpenedFile() }
        .onChange(of: lock.locked) { _, _ in importOpenedFile() }
        // Which screens are used (analytics, on this phone only).
        .onChange(of: model.tab) { _, t in model.log("screen", "\(t)") }
        // Daily automatic backup also runs once the data has opened after launch.
        .onChange(of: model.ready) { _, ready in if ready { model.autoBackupIfDue() } }
        .onChange(of: model.showSettings) { _, open in if open { model.log("screen", "settings") } }
        // The daily reminder was tapped: open Add.
        .onReceive(NotificationCenter.default.publisher(for: Reminders.openAdd)) { _ in
            model.showSettings = false
            model.tab = .add
        }
    }

    private var tabs: some View {
        TabView(selection: $model.tab) {
            NavigationStack { HomeView() }
                .tabItem { Label("Home", systemImage: "house") }
                .tag(AppTab.home)
            NavigationStack { ActivityView() }
                .tabItem { Label("Activity", systemImage: "list.bullet.rectangle") }
                .badge(model.reviewCount)
                .tag(AppTab.activity)
            NavigationStack { AddView() }
                .tabItem { Label("Add", systemImage: "plus.circle.fill") }
                .tag(AppTab.add)
            NavigationStack { SplitView() }
                .tabItem { Label("Split", systemImage: "person.2") }
                .badge(model.settleQuestions)
                .tag(AppTab.split)
            NavigationStack { InsightsView() }
                .tabItem { Label("Insights", systemImage: "chart.pie") }
                .tag(AppTab.insights)
        }
        .overlay(alignment: .bottom) { NoticeBar().padding(.bottom, 58) }
        // First time on Home (or replayed from Settings): bubbles point at each part of the screen.
        .overlay {
            if !welcomeSeen && model.tab == .home && !model.showSettings {
                CoachOverlay(targets: coach) { finishTour() }
            }
        }
        .environmentObject(coach)
        .onAppear { if !welcomeSeen { model.tab = .home } }
        .onChange(of: welcomeSeen) { _, seen in if !seen { model.tab = .home } }
        .sheet(isPresented: $model.showSettings) {
            NavigationStack { SettingsView() }.environmentObject(model).environmentObject(lock)
        }
        // After a split or settle-up with a paired friend: send the update now (one tap).
        .alert("Send update?", isPresented: Binding(get: { !model.splitSendPrompt.isEmpty }, set: { if !$0 { model.splitSendPrompt = [] } })) {
            ForEach(model.splitSendPrompt, id: \.key) { p in
                Button(model.splitSendPrompt.count == 1 ? "Send" : "Send to \(p.label)") { send(p.key) }
            }
            Button("Later", role: .cancel) { model.splitSendPrompt = [] }
        } message: {
            Text("So \(model.splitSendPrompt.map(\.label).joined(separator: " and "))'s phone shows the same hisaab. You pick AirDrop, WhatsApp or Quick Share.")
        }
        .sheet(item: $shareUpdate) { ShareSheet(items: [$0.url]) }
    }

    private func send(_ personId: String) {
        Task {
            if let url = await model.splitUpdateFile(personId) { shareUpdate = ShareItem(url: url) }
        }
    }
}

extension RootView {
    /// Imports an opened update only when the data is open and the app is unlocked.
    func importOpenedFile() {
        guard let url = openedFile, model.ready, !lock.locked else { return }
        openedFile = nil
        model.importSplitUpdate(url)
    }

    func finishTour() {
        withAnimation { welcomeSeen = true }
        Prefs.setTipSeen(.home) // the Home tip says the same as the tour
        model.log("app", "tour_done")
    }
}

/// "Deleted · Undo" and other messages, at the bottom of whichever screen is open.
struct NoticeBar: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        if let n = model.notice {
            HStack(spacing: 12) {
                Text(n.text).font(.subheadline).foregroundStyle(.white)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)
                if n.canUndo {
                    Button("Undo") { model.undo() }.font(.subheadline.weight(.bold)).foregroundStyle(Theme.saffron)
                } else {
                    Button { model.dismissNotice() } label: { Image(systemName: "xmark") }
                        .foregroundStyle(.white.opacity(0.8))
                        .accessibilityLabel("Dismiss")
                }
            }
            .padding(14)
            .background(Color(white: 0.15), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .padding(.horizontal, 12)
            .transition(.move(edge: .bottom).combined(with: .opacity))
            .animation(.easeOut(duration: 0.2), value: n.text)
        }
    }
}
