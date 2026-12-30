import SwiftUI
import KuberLekhCore

/// Tab bar like Android: Home · Activity · + · Split · Insights. Settings opens from "Me" on Home.
struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var lock: AppLock
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("welcomeSeen") private var welcomeSeen = false
    @StateObject private var coach = CoachTargets()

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
            if phase == .active { model.retryOpenIfNeeded() }
        }
        // Which screens are used (analytics, on this phone only).
        .onChange(of: model.tab) { _, t in model.log("screen", "\(t)") }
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
    }
}

extension RootView {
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

/// Reserved slot for split-with-friends (same as Android).
struct SplitView: View {
    var body: some View {
        VStack(spacing: 12) {
            Text("Split with friends").font(.title2.weight(.heavy))
            Text("Coming soon: split any spend the app captured, see who owes whom, and settle up over UPI.")
                .multilineTextAlignment(.center).foregroundStyle(.secondary)
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .pageBackground()
    }
}
