import SwiftUI
import UserNotifications

/// Daily reminder: off by default; notification permission is asked only when you turn it on. The text
/// is generic (no amounts or names on the lock screen). Tapping it opens the Add screen.
enum Reminders {
    static let id = "daily-reminder"
    static let openAdd = Notification.Name("kuberlekh.openAdd")

    /// Turns the reminder on (asking for permission if needed). Returns false if notifications are off.
    static func turnOn(hour: Int, minute: Int) async -> Bool {
        let center = UNUserNotificationCenter.current()
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
        guard granted else { return false }
        schedule(hour: hour, minute: minute)
        return true
    }

    static func schedule(hour: Int, minute: Int) {
        let content = UNMutableNotificationContent()
        content.title = "KuberLekh"
        content.body = "Any cash spends today? Tap to add."
        var when = DateComponents()
        when.hour = hour
        when.minute = minute
        let request = UNNotificationRequest(identifier: id, content: content,
                                            trigger: UNCalendarNotificationTrigger(dateMatching: when, repeats: true))
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [id])
        center.add(request)
    }

    static func turnOff() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [id])
    }

    /// "9:00 PM"
    static func label(hour: Int, minute: Int) -> String {
        let h12 = hour % 12 == 0 ? 12 : hour % 12
        return "\(h12):" + String(format: "%02d", minute) + (hour < 12 ? " AM" : " PM")
    }
}

/// Opens the Add screen when the reminder is tapped, and shows it even while the app is open.
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        if response.notification.request.identifier == Reminders.id {
            await MainActor.run { NotificationCenter.default.post(name: Reminders.openAdd, object: nil) }
        }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner]
    }
}
