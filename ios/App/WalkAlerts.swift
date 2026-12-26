import AudioToolbox
import UserNotifications

/// Sayaç durumu; süreler milisaniye (sayfadaki değerlerle aynı).
struct Walk: Codable, Equatable {
    var state = "idle"
    var elapsed = 0.0
    var sets = 5
    var startedAt = 0.0
}

extension Walk {
    init?(_ body: [String: Any]) {
        guard let state = body["state"] as? String,
              ["idle", "running", "paused"].contains(state),
              let elapsed = body["elapsed"] as? Double,
              let sets = body["sets"] as? Int, (1...20).contains(sets),
              let startedAt = body["startedAt"] as? Double else { return nil }
        self.init(state: state, elapsed: elapsed, sets: sets, startedAt: startedAt)
    }

    var json: String {
        (try? JSONEncoder().encode(self)).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
    }
}

/// Bütün tempo uyarılarını iOS'a önceden zamanlar; uygulama askıda veya kapalıyken de gelirler.
@MainActor
final class WalkAlerts: NSObject, UNUserNotificationCenterDelegate {
    static let phaseSeconds: Double = {
        #if DEBUG
        if let test = ProcessInfo.processInfo.environment["PHASE_SECONDS"].flatMap(Double.init) { return test }
        #endif
        return 180
    }()

    private static let key = "walk"
    private let center = UNUserNotificationCenter.current()
    private(set) var walk = Walk()

    override init() {
        super.init()
        center.delegate = self
        if let data = UserDefaults.standard.data(forKey: Self.key),
           let saved = try? JSONDecoder().decode(Walk.self, from: data) {
            walk = saved
        }
    }

    func update(_ next: Walk) {
        walk = next
        UserDefaults.standard.set(try? JSONEncoder().encode(next), forKey: Self.key)
        center.removeAllPendingNotificationRequests()
        if next.state == "idle" { center.removeAllDeliveredNotifications() }
        guard next.state == "running" else { return }
        Task {
            // İzin penceresi açıkken duraklatılmış veya sıfırlanmış olabilir.
            if await authorize(), walk == next { schedule(next) }
        }
    }

    func authorize() async -> Bool {
        (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
    }

    func send(title: String, body: String) {
        add(id: "test", title: title, body: body, sound: "hafif", after: 0.1)
    }

    private func schedule(_ walk: Walk) {
        let last = walk.sets * 2 // en çok 40; iOS sınırı 64
        let start = (walk.startedAt - walk.elapsed) / 1000
        for phase in 1...last {
            let wait = start + Double(phase) * Self.phaseSeconds - Date().timeIntervalSince1970
            guard wait > 0 else { continue }
            if phase == last {
                add(id: "walk-\(phase)", title: "Egzersiz Tamamlandı", body: "Tebrikler!", sound: "bitti", after: wait)
            } else {
                let brisk = phase % 2 == 0
                add(id: "walk-\(phase)", title: brisk ? "Tempolu Yürü" : "Hafif Yürü", body: "3 dakika",
                    sound: brisk ? "tempolu" : "hafif", after: wait)
            }
        }
    }

    private func add(id: String, title: String, body: String, sound: String, after: Double) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = UNNotificationSound(named: UNNotificationSoundName("\(sound).wav"))
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(after, 0.1), repeats: false)
        center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
    }

    /// Uygulama ekrandayken bip sesini sayfa çalar; burada bildirim gösterilir ve telefon titretilir.
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter,
                                            willPresent notification: UNNotification,
                                            withCompletionHandler done: @escaping (UNNotificationPresentationOptions) -> Void) {
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        done(notification.request.identifier == "test" ? [.banner, .list, .sound] : [.banner, .list])
    }
}
