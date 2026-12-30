import SwiftUI
import LocalAuthentication

/// Face ID / Touch ID / passcode lock, like Android's app lock: asked when the app opens and after
/// 30 seconds away. Off by default; turning it on or off needs Face ID or the passcode first.
@MainActor
final class AppLock: ObservableObject {
    static let grace: TimeInterval = 30

    @Published private(set) var locked: Bool
    @Published var on: Bool { didSet { UserDefaults.standard.set(on, forKey: "lockOn") } }
    private var backgroundedAt: Date?

    init() {
        let on = UserDefaults.standard.bool(forKey: "lockOn")
        self.on = on
        self.locked = on
    }

    /// Why the lock can't be used on this iPhone, or nil.
    var unavailableReason: String? {
        var error: NSError?
        if LAContext().canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) { return nil }
        return "Set a passcode on this iPhone first (Settings → Face ID & Passcode)."
    }

    func scene(_ phase: ScenePhase) {
        switch phase {
        case .background:
            if backgroundedAt == nil { backgroundedAt = Date() }
        case .active:
            if on, let at = backgroundedAt, Date().timeIntervalSince(at) > Self.grace { locked = true }
            backgroundedAt = nil
        default:
            break
        }
    }

    func unlock() {
        Task {
            if await Self.authenticate("Unlock KuberLekh") { locked = false }
        }
    }

    /// Prove it's you before turning the lock on or off. Returns a message when it didn't work.
    func set(_ want: Bool) async -> String? {
        if want, let reason = unavailableReason { return reason }
        guard await Self.authenticate(want ? "Turn on app lock" : "Turn off app lock") else {
            return "Not changed: Face ID or passcode wasn't confirmed."
        }
        on = want
        locked = false
        return nil
    }

    static func authenticate(_ reason: String) async -> Bool {
        let context = LAContext()
        return (try? await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)) ?? false
    }
}

/// Shown over everything while locked.
struct LockView: View {
    @EnvironmentObject private var lock: AppLock

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "lock.fill").font(.system(size: 44)).foregroundStyle(Theme.accent)
            Text("KuberLekh is locked").font(.title3.weight(.bold))
            Button("Unlock") { lock.unlock() }.buttonStyle(.borderedProminent)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.page.ignoresSafeArea())
        .onAppear { lock.unlock() }
    }
}
