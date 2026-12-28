import Foundation
import UserNotifications
import WidgetKit

@main
struct Bridge {
    static func main() async throws {
        switch CommandLine.arguments.last {
        case "widget":
            let group = "G5K3D2J5Y9.at.quickme.takt"
            guard let url = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else {
                throw CocoaError(.fileNoSuchFile)
            }
            let lines = (0..<4).map { _ in readLine() ?? "" }
            try JSONEncoder().encode(lines).write(to: url.appendingPathComponent("step.json"), options: .atomic)
            WidgetCenter.shared.reloadTimelines(ofKind: "TaktStep")
        case "authorize":
            let center = UNUserNotificationCenter.current()
            _ = try await center.requestAuthorization(options: [.alert, .sound])
        case "notify":
            let center = UNUserNotificationCenter.current()
            guard await center.notificationSettings().authorizationStatus == .authorized else { return }
            let content = UNMutableNotificationContent()
            content.title = "Takt"
            content.body = readLine() ?? "Dein Plan ist bereit."
            content.sound = .default
            try await center.add(UNNotificationRequest(identifier: "next", content: content, trigger: nil))
        default: break
        }
    }
}
